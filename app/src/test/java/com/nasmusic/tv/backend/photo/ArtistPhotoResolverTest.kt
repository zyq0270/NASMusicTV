package com.nasmusic.tv.backend.photo

import com.nasmusic.tv.backend.BackendAdapter
import com.nasmusic.tv.backend.network.DeezerBackdropService
import com.nasmusic.tv.backend.network.netease.NeteaseOpenApi
import com.nasmusic.tv.data.model.Album
import com.nasmusic.tv.data.model.Artist
import com.nasmusic.tv.data.model.ArtistCoverTier
import com.nasmusic.tv.data.model.ArtistPhotoSource
import com.nasmusic.tv.data.model.ArtistPortraitRef
import com.nasmusic.tv.data.model.BackendArtistPhoto
import com.nasmusic.tv.data.model.PhotoQuality
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.VersionInfo
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 写真解析器单测（开发方案 §12.9 的 U11–U15）。
 *
 * 全部外部源都换成本地桩：**不访问任何真实端点**。
 * - 后端：手写 [FakeAdapter]（可控返回 / 可控抛错 / 记录调用参数）
 * - 网易 / Deezer：真正的 `NeteaseOpenApi` / `DeezerBackdropService` 实例，但基址被
 *   [MockWebServer] 与 URL 改写拦截器指到 localhost ⇒ 顺带覆盖了它们各自的解析函数
 * - 酷狗：lambda 计数
 *
 * ⚠️ U11 的原文是「后端 HIGH 命中 ⇒ 不发 Deezer/网易」，与 §13.2 A21「按级收集、
 * 不短路」（`§4.3` / `§12.3` 步骤 4）互斥 —— 后者是 B1 阻断项的正式裁决，
 * 故本测试按 A21 断言：HIGH 保首位 + 低优先级源仍被尝试。
 */
class ArtistPhotoResolverTest {

    private val server = MockWebServer()
    private lateinit var router: RoutingDispatcher

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    // ---------- 依赖桩 ----------

    /** 按路径分流的本地桩；路径全部记为 hit，供「有没有请求这个源」的断言使用。 */
    private class RoutingDispatcher(
        private val neteaseAvatar: String?,
        private val deezerImage: String?,
    ) : Dispatcher() {
        private val hitsInternal = java.util.Collections.synchronizedList(mutableListOf<String>())

        val hits: List<String> get() = synchronized(hitsInternal) { hitsInternal.toList() }

        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path.orEmpty()
            hitsInternal.add(path)
            return when {
                path.startsWith("/api/search/get") -> if (neteaseAvatar == null) {
                    MockResponse().setResponseCode(500)
                } else {
                    MockResponse().setBody(
                        """{"result":{"artists":[{"img1v1Url":"$neteaseAvatar"}]}}"""
                    )
                }
                path.startsWith("/search/artist") -> if (deezerImage == null) {
                    MockResponse().setResponseCode(500)
                } else {
                    MockResponse().setBody("""{"data":[{"id":7}]}""")
                }
                path.startsWith("/artist/") -> if (deezerImage == null) {
                    MockResponse().setResponseCode(500)
                } else {
                    MockResponse().setBody("""{"picture_xl":"$deezerImage"}""")
                }
                else -> MockResponse().setResponseCode(404)
            }
        }
    }

    /** Deezer 把 `api.deezer.com` 写死在 URL 里 ⇒ 用拦截器改写到本地桩。 */
    private fun deezerAgainstLocal(): DeezerBackdropService {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val path = request.url.encodedPath +
                    (request.url.encodedQuery?.let { "?$it" } ?: "")
                chain.proceed(request.newBuilder().url(server.url(path)).build())
            }
            .build()
        return DeezerBackdropService(client)
    }

    private fun neteaseAgainstLocal(): NeteaseOpenApi =
        NeteaseOpenApi(baseUrlProvider = { server.url("/").toString() })

    private fun newResolver(
        backend: BackendAdapter? = null,
        portrait: (String, String?) -> ArtistPortraitRef? = { _, _ -> null },
        kugou: (String) -> String? = { null },
        kugouCalls: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf()),
        neteaseAvatar: String? = null,
        deezerImage: String? = null,
    ): ArtistPhotoResolver {
        router = RoutingDispatcher(neteaseAvatar, deezerImage)
        server.dispatcher = router
        return ArtistPhotoResolver(
            backendProvider = { backend },
            portraitLookup = portrait,
            neteaseProvider = { neteaseAgainstLocal() },
            kugouImage = { name ->
                kugouCalls.add(name)
                kugou(name)
            },
            deezer = deezerAgainstLocal(),
        )
    }

    private fun song(artist: String, artistId: String? = null) =
        Song(id = "song-1", title = "t", artist = artist, artistId = artistId)

    // ---------- U11 ----------

    @Test
    fun `U11 backend HIGH wins the first slot and lower sources are still tried`() = runTest {
        val adapter = FakeAdapter(
            photos = listOf(BackendArtistPhoto("https://nas.example/primary1280.jpg", PhotoQuality.HIGH))
        )
        val kugouCalls = mutableListOf<String>()
        val resolver = newResolver(
            backend = adapter,
            kugou = { "https://kugou.example/singer.jpg" },
            kugouCalls = kugouCalls,
            neteaseAvatar = "https://p1.example/netease.jpg",
            deezerImage = "https://cdn.example/deezer_xl.jpg",
        )

        val groups = resolver.resolve(song("周杰伦", artistId = "jellyfin-id"))

        assertEquals(1, groups.size)
        val photos = groups.single().photos
        // 排序：(quality.rank, sourceRank, 收集顺序) ⇒ HIGH 的后端 Primary 一定第一
        assertEquals(3, photos.size)
        assertEquals(ArtistPhotoSource.BACKEND_PRIMARY, photos[0].source)
        assertEquals(PhotoQuality.HIGH, photos[0].quality)
        assertEquals(ArtistPhotoSource.DEEZER_ARTIST, photos[1].source)
        assertEquals(PhotoQuality.HIGH, photos[1].quality)
        assertEquals(ArtistPhotoSource.NETEASE_AVATAR, photos[2].source)
        assertEquals(PhotoQuality.LOW, photos[2].quality)
        // 不短路：Deezer 与网易都真的被打了（U11 原口径已被 §13.2 A21 取代）
        assertTrue(router.hits.any { it.startsWith("/search/artist") })
        assertTrue(router.hits.any { it.startsWith("/api/search/get") })
        // 单艺人 ⇒ artistId 可信、原样传给后端
        assertEquals(listOf("jellyfin-id" to "周杰伦"), adapter.photoCalls)
    }

    // ---------- U12 ----------

    @Test
    fun `U12 backend failure falls back to Deezer with HIGH quality`() = runTest {
        val resolver = newResolver(
            backend = FakeAdapter(throwOnPhotos = true),
            deezerImage = "https://cdn.example/deezer_xl.jpg",
        )

        val groups = resolver.resolve(song("Adele"))

        val photos = groups.single().photos
        assertEquals(1, photos.size)
        assertEquals("https://cdn.example/deezer_xl.jpg", photos.single().url)
        assertEquals(PhotoQuality.HIGH, photos.single().quality)
        assertEquals(ArtistPhotoSource.DEEZER_ARTIST, photos.single().source)
    }

    // ---------- U13 ----------

    @Test
    fun `U13 every source failing drops the group`() = runTest {
        val resolver = newResolver(
            backend = FakeAdapter(throwOnPhotos = true),
            // 网易 500 / Deezer 500 / 酷狗 null / 头像缓存无命中
            neteaseAvatar = null,
            deezerImage = null,
        )

        assertTrue(resolver.resolve(song("Nobody")).isEmpty())
    }

    @Test
    fun `album-only portrait is dropped because it is not a real artist photo`() = runTest {
        val resolver = newResolver(
            portrait = { _, _ ->
                ArtistPortraitRef("https://nas.example/song-cover.jpg", ArtistCoverTier.SONG_COVER)
            },
        )

        assertTrue(resolver.resolve(song("周杰伦")).isEmpty())
    }

    // ---------- U14 ----------

    @Test
    fun `U14 compilation artist returns no group and never hits the backend`() = runTest {
        val adapter = FakeAdapter(
            photos = listOf(BackendArtistPhoto("https://nas.example/x.jpg", PhotoQuality.HIGH))
        )
        val resolver = newResolver(backend = adapter, deezerImage = "https://cdn.example/x.jpg")

        assertTrue(resolver.resolve(song("群星")).isEmpty())
        assertTrue(resolver.resolve(song("Various Artists")).isEmpty())
        assertTrue(adapter.photoCalls.isEmpty())
    }

    @Test
    fun `U14 duet with a compilation credit keeps only the real artist`() = runTest {
        val resolver = newResolver(
            portrait = { _, _ ->
                ArtistPortraitRef("https://p1.example/jay.jpg", ArtistCoverTier.NETEASE)
            },
        )

        val groups = resolver.resolve(song("周杰伦 & 群星"))

        assertEquals(listOf("周杰伦"), groups.map { it.artistName })
        assertEquals(PhotoQuality.LOW, groups.single().photos.single().quality)
    }

    // ---------- U15 ----------

    @Test
    fun `U15 composite artistId from a duet is never passed to the backend id endpoint`() = runTest {
        val adapter = FakeAdapter(
            photos = listOf(BackendArtistPhoto("https://nas.example/duet.jpg", PhotoQuality.HIGH))
        )
        val resolver = newResolver(backend = adapter)

        val groups = resolver.resolve(song("周杰伦 & 杨瑞代", artistId = "jay-id|周杰伦"))

        assertEquals(listOf("周杰伦", "杨瑞代"), groups.map { it.artistName })
        // ⛔ 绝不把 A 的 id 配 B 的名字
        assertEquals(2, adapter.photoCalls.size)
        assertTrue(adapter.photoCalls.all { it.first == null })
        // 两位艺人是并发解析的（Dispatchers.IO + 真实 HTTP 桩）⇒ 后端调用先后顺序不确定，
        // 这里只断言「调用了哪两个名字」（集合口径），顺序由上面 groups 的 awaitAll 保序断言守。
        assertEquals(setOf("周杰伦", "杨瑞代"), adapter.photoCalls.map { it.second }.toSet())
    }

    @Test
    fun `U15 full-width pipe is treated as a composite id too`() = runTest {
        val adapter = FakeAdapter()
        val resolver = newResolver(backend = adapter)

        resolver.resolve(song("周杰伦", artistId = "jay-id\uFF5C周杰伦"))

        assertTrue(adapter.photoCalls.all { it.first == null })
    }

    // ---------- 拆分规则 ----------

    @Test
    fun `candidate artists skip compilation names, dedupe by key and cap at four`() = runTest {
        val resolver = newResolver()

        assertEquals(
            listOf("周杰伦", "杨瑞代"),
            resolver.candidateArtists("周杰伦 feat. 杨瑞代 & 群星").map { it.second }
        )
        assertEquals(
            listOf("A", "B", "C", "D"),
            resolver.candidateArtists("A & B & C & D & E").map { it.second }
        )
        // 归一化后同名（全角空格 / 大小写）只留首次写法
        assertEquals(
            listOf("Adele"),
            resolver.candidateArtists("Adele & adele").map { it.second }
        )
    }

    @Test
    fun `one URL from two sizes keeps only the higher quality copy`() = runTest {
        val adapter = FakeAdapter(
            photos = listOf(BackendArtistPhoto("https://nas.example/p.jpg?maxWidth=1280", PhotoQuality.HIGH))
        )
        val resolver = newResolver(
            backend = adapter,
            // 头像缓存给的是同一张图的 512 版本
            portrait = { _, _ ->
                ArtistPortraitRef("https://nas.example/p.jpg?maxWidth=512", ArtistCoverTier.BACKEND)
            },
        )

        val photos = resolver.resolve(song("周杰伦")).single().photos

        assertEquals(1, photos.size)
        assertEquals(PhotoQuality.HIGH, photos.single().quality)
    }

    // ---------- 缓存 / 黑名单 ----------

    @Test
    fun `second resolve for the same artist is served from the in-memory cache`() = runTest {
        val adapter = FakeAdapter(
            photos = listOf(BackendArtistPhoto("https://nas.example/p.jpg", PhotoQuality.HIGH))
        )
        val resolver = newResolver(backend = adapter)

        resolver.resolve(song("周杰伦"))
        resolver.resolve(song("周杰伦"))

        assertEquals(1, adapter.photoCalls.size)
    }

    @Test
    fun `a URL that failed three times is skipped`() = runTest {
        val adapter = FakeAdapter(
            photos = listOf(BackendArtistPhoto("https://nas.example/broken.jpg", PhotoQuality.HIGH))
        )
        val resolver = newResolver(backend = adapter)

        repeat(3) { resolver.reportFailedUrl("https://nas.example/broken.jpg") }

        assertTrue(resolver.isBlacklisted("https://nas.example/broken.jpg"))
        assertTrue(resolver.resolve(song("周杰伦")).isEmpty())
    }

    // ---------- 假后端 ----------

    private class FakeAdapter(
        private val photos: List<BackendArtistPhoto> = emptyList(),
        private val throwOnPhotos: Boolean = false,
    ) : BackendAdapter {

        /**
         * 每次写真端点调用的 (artistId, artistName)，用于断言「id 有没有配错人」。
         *
         * ⚠️ 必须是**线程安全**列表：合唱 / 多艺人曲目走并发解析（Dispatchers.IO），
         * 普通 ArrayList 的 `add` 是「读-改-写」，两个线程同时追加会**丢更新**
         * ⇒ `assertEquals(2, photoCalls.size)` 偶发实际只有 1（2026-12-21 全量跑命中一次，
         * 单跑三次全绿 ⇒ 负载相关的 flaky，不是产品代码问题）。
         */
        val photoCalls = java.util.Collections.synchronizedList(mutableListOf<Pair<String?, String>>())

        override val backendType: String get() = "fake"
        override val serverName: String get() = "fake"

        override suspend fun getApiVersion(): VersionInfo = VersionInfo.Disconnected("fake")
        override suspend fun initialize(
            baseUrl: String,
            apiToken: String,
            username: String,
            password: String,
        ): Boolean = true

        override suspend fun testConnection(): Boolean = true
        override suspend fun getAlbums(): List<Album> = emptyList()
        override suspend fun getAlbumSongs(albumId: String): List<Song> = emptyList()
        override suspend fun getArtists(): List<Artist> = emptyList()
        override suspend fun getArtistSongs(artistId: String, artistName: String?): List<Song> = emptyList()
        override suspend fun getSongs(limit: Int, offset: Int): List<Song> = emptyList()
        override suspend fun searchSongs(query: String): List<Song> = emptyList()
        override suspend fun getRecentSongs(): List<Song> = emptyList()
        override fun getStreamUrl(songId: String): String = ""
        override fun getCoverUrl(songId: String): String = ""
        override suspend fun getLyrics(songId: String): String? = null

        override suspend fun getArtistPhotoUrls(
            artistId: String?,
            artistName: String,
        ): List<BackendArtistPhoto> {
            photoCalls.add(artistId to artistName)
            if (throwOnPhotos) throw IllegalStateException("backend down")
            return photos
        }
    }
}
