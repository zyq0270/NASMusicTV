package com.nasmusic.tv.backend.local

import com.nasmusic.tv.data.model.Artist
import com.nasmusic.tv.data.model.ArtistCoverTier
import com.nasmusic.tv.data.model.Song
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 艺人头像优先级链的**顺序与短路**覆盖（m8）。
 *
 * 此前 [ArtistCoverResolverPriorityTest] 四个用例全带 `enableOnlineSources = false`
 * ⇒ 网易云分支从不执行 ⇒「网易云优先于 NAS 后端」零覆盖，被改回去 CI 也是绿的。
 *
 * 这里补两类：
 * 1. **注入链**（经构造参数 `coverChainOverride`）：用假链验证链消费器的语义 ——
 *    按表序短路（先命中者胜、其后元素不再调用）与未命中回落；
 * 2. **生产链**（不注入）：网易云的 HTTP 应答用 OkHttp 拦截器伪造（零真实网络），
 *    锁死已上线的真实顺序「网易云 → NAS 后端直取」，单曲路径与批量路径各两条。
 *
 * ⚠️ 单测不依赖任何第三方端点的联通性：拦截器对非 163 域名一律回 500。
 * ⚠️ 构造 resolver 一律注入 `throttleDelayMs = { 0L }`（CoverResolveScope 是真实 IO
 * 线程池，runTest 虚拟时间盖不住，注入 0 避免真睡）。
 */
@RunWith(RobolectricTestRunner::class)
class ArtistCoverChainInjectionTest {

    private fun songWithCover(artist: String, cover: String) = Song(
        id = "s1",
        title = "t",
        artist = artist,
        album = "al",
        durationMs = 1_000,
        coverUrl = cover
    )

    /** 网易云「命中」应答：result.artists[0].img1v1Url（http 会被转 https）。 */
    private val neteaseHitBody =
        """{"code":200,"result":{"artists":[{"name":"x","img1v1Url":"http://p1.music.126.net/x.jpg"}]}}"""

    /** 网易云「无结果」应答：没有 result 对象 ⇒ 解析器返回 null。 */
    private val neteaseMissBody = """{"code":200}"""

    /** 只伪造 music.163.com 的应答；其余主机一律 500（保证测试零真实网络）。 */
    private fun neteaseFakeClient(neteaseBody: String, neteaseRequested: AtomicBoolean): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                if (request.url.host.endsWith("music.163.com")) {
                    neteaseRequested.set(true)
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(neteaseBody.toResponseBody("application/json".toMediaType()))
                        .build()
                } else {
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(500)
                        .message("offline-fake")
                        .body("".toResponseBody())
                        .build()
                }
            }
            .build()

    // ------------------------------------------------------------------
    // 一、注入链：链消费器的短路 / 回落语义（coverChainOverride）
    // ------------------------------------------------------------------

    /** 注入链第 1 个元素（网易云）命中后，第 2 个元素（NAS 后端）**不得再被调用**。 */
    @Test
    fun `注入链 网易云命中后不再调后端`() = runBlocking {
        val calls = CopyOnWriteArrayList<String>()
        val netease: suspend (String) -> String? = { _ ->
            calls.add("netease"); "https://netease.fake/cover.jpg"
        }
        val backend: suspend (String) -> String? = { _ ->
            calls.add("backend"); "https://nas.fake/portrait.jpg"
        }
        val resolver = ArtistCoverResolver(
            client = OkHttpClient(),
            coverChainOverride = listOf(netease, backend),
            throttleDelayMs = { 0L }
        )

        val resolved = resolver.resolveArtistCover("周杰伦", artistId = "nas-1")

        assertEquals("https://netease.fake/cover.jpg", resolved?.url)
        assertEquals("命中后必须短路：只调了网易云一个元素", listOf("netease"), calls)
        // 注入元素来源不明 ⇒ 一律 SONG_COVER（isPortrait = false ⇒ 不会被当真头像落盘）
        assertEquals(ArtistCoverTier.SONG_COVER, resolved?.tier)
    }

    /** 注入链第 1 个元素返回 null ⇒ 必须回落到第 2 个元素（NAS 后端）。 */
    @Test
    fun `注入链 网易云未命中回落后端`() = runBlocking {
        val calls = CopyOnWriteArrayList<String>()
        val netease: suspend (String) -> String? = { _ -> calls.add("netease"); null }
        val backend: suspend (String) -> String? = { _ ->
            calls.add("backend"); "https://nas.fake/portrait.jpg"
        }
        val resolver = ArtistCoverResolver(
            client = OkHttpClient(),
            coverChainOverride = listOf(netease, backend),
            throttleDelayMs = { 0L }
        )

        val resolved = resolver.resolveArtistCover("周杰伦", artistId = "nas-1")

        assertEquals("https://nas.fake/portrait.jpg", resolved?.url)
        assertEquals("未命中必须按表序回落", listOf("netease", "backend"), calls)
    }

    // ------------------------------------------------------------------
    // 二、生产链（不注入）：锁死已上线的真实顺序「网易云 → NAS 后端直取」
    // ------------------------------------------------------------------

    /** 单曲路径：网易云命中 ⇒ 返回 NETEASE 档，且**不再**问 NAS 后端。 */
    @Test
    fun `生产单曲链 网易云命中短路后端`() = runBlocking {
        val neteaseRequested = AtomicBoolean(false)
        var backendCalled = false
        val resolver = ArtistCoverResolver(
            client = neteaseFakeClient(neteaseHitBody, neteaseRequested),
            portraitLookup = { _, _ -> backendCalled = true; "https://nas.fake/portrait.jpg" },
            throttleDelayMs = { 0L }
        )

        val resolved = resolver.resolveArtistCover("周杰伦", artistId = "nas-1")

        assertEquals("https://p1.music.126.net/x.jpg", resolved?.url)
        assertEquals(ArtistCoverTier.NETEASE, resolved?.tier)
        assertTrue("网易云必须真的被请求（经拦截器伪造应答）", neteaseRequested.get())
        assertFalse("网易云命中后 NAS 后端不得被调用", backendCalled)
    }

    /** 单曲路径：网易云无结果 ⇒ 回落到 NAS 后端直取，档位 BACKEND。 */
    @Test
    fun `生产单曲链 网易云无结果回落后端`() = runBlocking {
        val neteaseRequested = AtomicBoolean(false)
        val resolver = ArtistCoverResolver(
            client = neteaseFakeClient(neteaseMissBody, neteaseRequested),
            portraitLookup = { _, _ -> "https://nas.fake/portrait.jpg" },
            throttleDelayMs = { 0L }
        )

        val resolved = resolver.resolveArtistCover("周杰伦", artistId = "nas-1")

        assertEquals("https://nas.fake/portrait.jpg", resolved?.url)
        assertEquals(ArtistCoverTier.BACKEND, resolved?.tier)
        assertTrue(neteaseRequested.get())
    }

    /** 批量路径（resolveCovers）：网易云（P0）命中 ⇒ NETEASE 档，且 P0.5 后端级不执行。 */
    @Test
    fun `生产批量链 网易云命中短路后端`() = runBlocking {
        val neteaseRequested = AtomicBoolean(false)
        var backendCalled = false
        val resolver = ArtistCoverResolver(
            client = neteaseFakeClient(neteaseHitBody, neteaseRequested),
            enableOnlineSources = true,
            portraitLookup = { _, _ -> backendCalled = true; "https://nas.fake/portrait.jpg" },
            throttleDelayMs = { 0L }
        )

        var result: List<Artist> = emptyList()
        resolver.resolveCovers(listOf(Artist(id = "nas-1", name = "周杰伦")), emptyList()) {
            result = it
        }

        assertEquals("https://p1.music.126.net/x.jpg", result.single().coverUrl)
        assertEquals(ArtistCoverTier.NETEASE, result.single().coverTier)
        assertTrue(neteaseRequested.get())
        assertFalse("网易云命中后 NAS 后端级不得被调用", backendCalled)
    }

    /** 批量路径：网易云无结果 ⇒ 回落到 P0.5 NAS 后端直取，档位 BACKEND。 */
    @Test
    fun `生产批量链 网易云无结果回落后端`() = runBlocking {
        val neteaseRequested = AtomicBoolean(false)
        val resolver = ArtistCoverResolver(
            client = neteaseFakeClient(neteaseMissBody, neteaseRequested),
            enableOnlineSources = true,
            portraitLookup = { _, _ -> "https://nas.fake/portrait.jpg" },
            throttleDelayMs = { 0L }
        )

        var result: List<Artist> = emptyList()
        resolver.resolveCovers(
            listOf(Artist(id = "nas-1", name = "周杰伦")),
            listOf(songWithCover("周杰伦", "https://cdn/song.jpg"))
        ) {
            result = it
        }

        assertEquals("网易云未命中时后端头像优先于歌曲封面兜底", "https://nas.fake/portrait.jpg", result.single().coverUrl)
        assertEquals(ArtistCoverTier.BACKEND, result.single().coverTier)
        assertTrue(neteaseRequested.get())
    }
}
