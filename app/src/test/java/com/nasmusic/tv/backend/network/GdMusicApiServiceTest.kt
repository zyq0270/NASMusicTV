package com.nasmusic.tv.backend.network

import com.nasmusic.tv.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * 【LX HTTP API】后端门禁（方案 §4C）：
 * - 搜索解析写 networkSource / networkPlatform；
 * - 2s 独立超时（client callTimeout）；
 * - 5 窗口限流 45 / 429 熔断 5 分钟 / 同曲 30s 去重。
 *
 * ⚠️ 不打真实网络：用假 OkHttpClient interceptor 返回固定响应。
 */
class GdMusicApiServiceTest {

    private var now = 1_000_000L
    private val responses = ArrayDeque<Pair<Int, String>>()
    private val requested = mutableListOf<String>()

    private val fakeClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            requested += chain.request().url.toString()
            val (code, body) = if (responses.isNotEmpty()) responses.removeFirst() else 200 to "[]"
            okhttp3.Response.Builder()
                .request(chain.request())
                .protocol(okhttp3.Protocol.HTTP_1_1)
                .code(code)
                .message("test")
                .body(okhttp3.ResponseBody.create("application/json".toMediaType(), body))
                .build()
        }
        .build()

    private fun service(platform: String = "netease") = GdMusicApiService(
        platformProvider = { platform },
        client = fakeClient,
        clock = { now },
    )

    @Test
    fun searchParsesPlatformSnapshot() = runBlocking {
        responses.addLast(200 to SEARCH_BODY)
        val songs = service("kugou").search("晴天", 10)
        assertEquals(1, songs.size)
        assertEquals(NetworkSongId.LX_HTTP_SOURCE, songs[0].networkSource)
        // 响应里的 source 字段优先于 provider（收藏回放不串台）
        assertEquals("netease", songs[0].networkPlatform)
    }

    @Test
    fun platformComesFromSongWhenProvided() = runBlocking {
        responses.addLast(200 to URL_BODY)
        val song = testSong(platform = "kugou")
        val url = service("netease").resolvePlayUrl(song)
        assertNotNull(url)
        assertTrue("请求须用 song 的平台快照", requested.last().contains("source=kugou"))
    }

    @Test
    fun sameSongNotRefetchedWithin30s() = runBlocking {
        responses.addLast(200 to URL_BODY)
        val svc = service()
        val song = testSong()
        assertNotNull(svc.resolvePlayUrl(song))
        val sizeAfterFirst = requested.size
        now += 10_000L
        assertNull("30s 内同曲不得重复取链", svc.resolvePlayUrl(song))
        assertEquals(sizeAfterFirst, requested.size)
    }

    @Test
    fun circuitBreakOn429() = runBlocking {
        responses.addLast(429 to "")
        val svc = service()
        assertNull(svc.resolvePlayUrl(testSong()))
        now += 60_000L
        assertTrue("熔断期内不得再请求（搜索返回空列表）", svc.search("晴天").isEmpty())
        assertEquals(1, requested.size)
    }

    @Test
    fun localThrottleAt45PerWindow() = runBlocking {
        val svc = service()
        repeat(45) { index -> svc.search("k$index") }
        val size = requested.size
        svc.search("overflow")
        assertEquals("超 45 次须被本地节流", size, requested.size)
    }

    @Test
    fun getPlaylistAndLyricsReturnEmpty() = runBlocking {
        val svc = service()
        assertTrue(svc.getPlaylist("x").isEmpty())
        assertNull(svc.resolveLyrics(testSong()))
    }

    // ── F4：并行 prefetch 下的共享可变状态 ──

    /**
     * 并行搜索时窗口配额不能被丢更新：200 个并发请求必须**恰好**放行 45 个。
     *
     * 无锁实现里 `ArrayDeque` 的「淘汰 → 判长 → 入队」是读-改-写竞态，计数会偏少
     * ⇒ 实际发出去的请求突破上限（上游限流 50 就会开始 429）。
     */
    @Test
    fun parallelSearchDoesNotLoseWindowQuota() = runBlocking {
        val counter = AtomicInteger()
        val countingClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                counter.incrementAndGet()
                okhttp3.Response.Builder()
                    .request(chain.request())
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("test")
                    .body(okhttp3.ResponseBody.create("application/json".toMediaType(), "[]"))
                    .build()
            }
            .build()
        val svc = GdMusicApiService(
            platformProvider = { "netease" },
            client = countingClient,
            clock = { now },
        )
        coroutineScope {
            (0 until 200).map { index ->
                async(Dispatchers.IO) { svc.search("k$index", 1) }
            }.awaitAll()
        }
        assertEquals("窗口上限 45 在并发下必须严格生效", 45, counter.get())
    }

    /**
     * 同一首歌的并行取链只能发**一次**请求：去重判定与配额预留若不在同一次持锁内，
     * 两个协程会同时读到「未取过链」而双双放行。
     */
    @Test
    fun parallelResolveOfSameSongFetchesOnce() = runBlocking {
        val counter = AtomicInteger()
        val countingClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                counter.incrementAndGet()
                okhttp3.Response.Builder()
                    .request(chain.request())
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("test")
                    .body(okhttp3.ResponseBody.create("application/json".toMediaType(), "{\"url\":\"$SAFE_URL\"}"))
                    .build()
            }
            .build()
        val svc = GdMusicApiService(
            platformProvider = { "netease" },
            client = countingClient,
            clock = { now },
        )
        val song = testSong()
        coroutineScope {
            (0 until 8).map { async(Dispatchers.IO) { svc.resolvePlayUrl(song) } }.awaitAll()
        }
        assertEquals("同曲并行取链必须只发 1 次", 1, counter.get())
    }

    // ── F6：播放直链地址守卫 ──

    @Test
    fun playUrlPointingToLoopbackIsRejected() = runBlocking {
        responses.addLast(200 to "{\"url\":\"http://127.0.0.1:8080/a.mp3\"}")
        assertNull("回环地址必须按解析失败处理", service().resolvePlayUrl(testSong()))
    }

    @Test
    fun playUrlPointingToCloudMetadataIsRejected() = runBlocking {
        responses.addLast(200 to "{\"url\":\"http://169.254.169.254/latest/meta-data/\"}")
        assertNull("链路本地/云元数据必须拒绝", service().resolvePlayUrl(testSong()))
    }

    @Test
    fun playUrlOnPrivateNasIsStillAllowed() = runBlocking {
        // 用户在自家 NAS 上手搓的直链是正当媒体源 ⇒ 守卫必须放行 RFC1918
        responses.addLast(200 to "{\"url\":\"http://192.168.1.10:4533/music/a.mp3\"}")
        assertEquals(
            "http://192.168.1.10:4533/music/a.mp3",
            service().resolvePlayUrl(testSong()),
        )
    }

    private fun testSong(platform: String? = "netease") = Song(
        id = "ntwk_lx_http_123",
        title = "晴天",
        artist = "周杰伦",
        isNetworkSong = true,
        networkSource = NetworkSongId.LX_HTTP_SOURCE,
        networkId = "123",
        networkPlatform = platform,
    )

    private companion object {
        const val SEARCH_BODY = "[{\"id\":\"123\",\"name\":\"晴天\",\"artist\":[\"周杰伦\"],\"album\":\"叶惠美\",\"source\":\"netease\"}]"
        const val URL_BODY = "{\"url\":\"https://cdn.example.com/a.mp3\"}"
        const val SAFE_URL = "https://cdn.example.com/a.mp3"
    }
}
