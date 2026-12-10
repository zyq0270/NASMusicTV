package com.nasmusic.tv.backend.network.httpapi

import com.nasmusic.tv.data.model.Song
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 三个新后端的解析门禁（方案 §9.3 阶段四第 10 条）：
 * 煎饼搜 / 小白 / TuneHub —— **假 HTTP 响应 fixtures，不打真实公网**
 * （对齐 `MetingResolveTest` 的既有口径，用 MockWebServer）。
 *
 * 钉住的协议事实（方案 §9.2）：
 * - 煎饼搜 / 小白：POST form `input/filter/type/page`；`songid` 即平台原生 ID；
 *   **`url` 是相对路径** ⇒ 必须 `urljoin` 成绝对 URL + HEAD 跟随重定向；
 * - 煎饼搜 `mk_visit` cookie 预热是硬依赖，失败降级为「该后端不可用」；
 * - TuneHub kuwo 的 `MUSICRID` 剥 `MUSIC_` 前缀；qq 走 musicu.fcg；
 *   取链响应 `data.data[0].url`；netease 分支不实现。
 */
class HttpApiBackendTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    // ── 煎饼搜 ──

    @Test
    fun jbsouWarmUpCapturesCookieAndSearchHits() = runBlocking {
        val base = server.url("/").toString()
        // 预热：两次 GET 主页（mk_visit cookie）
        server.enqueue(MockResponse().setHeader("Set-Cookie", "mk_visit=abc123; Path=/"))
        server.enqueue(MockResponse().setHeader("Set-Cookie", "mk_visit=abc123; Path=/"))
        // 搜索 POST + 取链时的第二次搜索 POST
        val searchBody = "[{\"songid\":\"777\",\"name\":\"晴天\",\"artist\":\"周杰伦\",\"url\":\"/cdn/a.mp3\"}]"
        server.enqueue(MockResponse().setBody(searchBody))
        server.enqueue(MockResponse().setBody(searchBody))
        // HEAD 跟随重定向（相对路径 → 绝对 URL）
        server.enqueue(MockResponse().setBody(""))

        val backend = JbsouBackend(baseUrl = base)
        val songs = backend.search("晴天", 10, "netease")
        assertEquals(1, songs.size)
        assertEquals("777", songs[0].networkId)
        assertEquals("晴天", songs[0].title)
        assertEquals("netease", songs[0].networkPlatform)
        assertEquals("lx_http", songs[0].networkSource)

        val song = songs[0]
        val url = backend.resolvePlayUrl(song)
        assertNotNull(url)
        assertTrue("直链必须 urljoin 成绝对 URL", url!!.startsWith("http://"))
        assertEquals(server.url("/cdn/a.mp3").toString(), url)

        // cookie 预热必须注入搜索请求（前两条是预热的 GET，第三条才是搜索 POST）
        server.takeRequest() // GET 主页 1
        server.takeRequest() // GET 主页 2
        val searchRequest = server.takeRequest()
        assertEquals("mk_visit=abc123", searchRequest.getHeader("Cookie"))
        assertEquals("POST", searchRequest.method)
        val body = searchRequest.body.readUtf8()
        // FormBody 的值是 URL 编码的（晴天 ⇒ %E6%99%B4%E5%A4%A9）⇒ 先解码再断言
        val decoded = java.net.URLDecoder.decode(body, "UTF-8")
        assertTrue("form 须含 input/filter/type/page", decoded.contains("input=晴天") && decoded.contains("filter=name") && decoded.contains("type=netease") && decoded.contains("page=1"))
    }

    @Test
    fun jbsouWarmUpFailureDegradesBackendToUnavailable() = runBlocking {
        val base = server.url("/").toString()
        // 主页不返回 mk_visit cookie ⇒ 预热失败
        server.enqueue(MockResponse().setBody("<html>site改版</html>"))
        server.enqueue(MockResponse().setBody("<html>site改版</html>"))

        val backend = JbsouBackend(baseUrl = base)
        val songs = backend.search("晴天", 10, "netease")
        assertTrue("预热失败 ⇒ 该后端不可用（搜索返回空，不崩溃）", songs.isEmpty())
        assertEquals("预热失败必须记 COOLDOWN", HttpApiBackend.Status.COOLDOWN, backend.healthStatus())
        assertNull("不可用后端不得取链", backend.resolvePlayUrl(testSong()))
    }

    // ── 小白音乐 ──

    @Test
    fun xiaobaiSendsOriginAndRequestedWithHeaders() = runBlocking {
        val base = server.url("/").toString()
        val searchBody = "[{\"songid\":\"888\",\"name\":\"晴天\",\"artist\":\"周杰伦\",\"url\":\"/m/a.mp3\"}]"
        server.enqueue(MockResponse().setBody(searchBody))
        server.enqueue(MockResponse().setBody(searchBody))
        server.enqueue(MockResponse().setBody(""))

        val backend = XiaoBaiBackend(baseUrl = base)
        val songs = backend.search("晴天", 10, "qq")
        assertEquals(1, songs.size)
        assertEquals("qq", songs[0].networkPlatform)

        val request = server.takeRequest()
        assertEquals(base, request.getHeader("origin"))
        assertEquals("music", request.getHeader("x-requested-with"))
        assertEquals("POST", request.method)
    }

    @Test
    fun xiaobaiResolveUrlJoinsRelativePath() = runBlocking {
        val base = server.url("/").toString()
        val searchBody = "[{\"songid\":\"888\",\"name\":\"晴天\",\"artist\":\"周杰伦\",\"url\":\"/m/a.mp3\"}]"
        server.enqueue(MockResponse().setBody(searchBody))
        server.enqueue(MockResponse().setBody(searchBody))
        server.enqueue(MockResponse().setBody(""))

        val backend = XiaoBaiBackend(baseUrl = base)
        val url = backend.resolvePlayUrl(testSong(id = "888"))
        assertNotNull(url)
        assertEquals(server.url("/m/a.mp3").toString(), url)
    }

    // ── TuneHub ──

    @Test
    fun tuneHubKuwoStripsMusicPrefix() = runBlocking {
        val kuwoSearchUrl = server.url("/r.s").toString()
        server.enqueue(
            MockResponse().setBody(
                """{"abslist":[{"MUSICRID":"MUSIC_12345","NAME":"晴天","ARTIST":"周杰伦","ALBUM":"叶惠美"}]}"""
            )
        )
        val backend = TuneHubBackend(kuwoSearchUrl = kuwoSearchUrl)
        val songs = backend.search("晴天", 10, "kuwo")
        assertEquals(1, songs.size)
        assertEquals("12345", songs[0].networkId)
        assertEquals("kuwo", songs[0].networkPlatform)
        assertEquals("晴天", songs[0].title)
    }

    @Test
    fun tuneHubQqParsesMusicuFcg() = runBlocking {
        val qqSearchUrl = server.url("/musicu.fcg").toString()
        server.enqueue(
            MockResponse().setBody(
                """{"req":{"data":{"body":{"song":{"list":[{"songmid":"001abc","songname":"晴天","singer":[{"name":"周杰伦"}],"albumname":"叶惠美"}]}},"code":0}}}"""
            )
        )
        val backend = TuneHubBackend(qqSearchUrl = qqSearchUrl)
        val songs = backend.search("晴天", 10, "qq")
        assertEquals(1, songs.size)
        assertEquals("001abc", songs[0].networkId)
        assertEquals("周杰伦", songs[0].artist)
        assertEquals("qq", songs[0].networkPlatform)
    }

    @Test
    fun tuneHubParseExtractsDataUrl() = runBlocking {
        val parseUrl = server.url("/api/v1/parse").toString()
        server.enqueue(
            MockResponse().setBody("""{"data":{"data":[{"url":"/cdn/xyz.mp3"}]}}""")
        )
        val backend = TuneHubBackend(parseUrl = parseUrl)
        val url = backend.resolvePlayUrl(testSong(platform = "kuwo"))
        assertNotNull(url)
        assertEquals(server.url("/cdn/xyz.mp3").toString(), url)
    }

    @Test
    fun tuneHubNeteaseBranchNotImplemented() = runBlocking {
        val backend = TuneHubBackend(
            parseUrl = server.url("/parse").toString(),
            kuwoSearchUrl = server.url("/r.s").toString(),
            qqSearchUrl = server.url("/musicu.fcg").toString(),
        )
        val songs = backend.search("晴天", 10, "netease")
        assertTrue("netease = qijieya 套壳，Meting 已有 ⇒ 本后端不实现（方案 §9.4）", songs.isEmpty())
        assertNull(backend.resolvePlayUrl(testSong(platform = "netease")))
    }

    // ── 辅助 ──

    private fun testSong(id: String = "123", platform: String? = "kuwo") = Song(
        id = "ntwk_lx_http_$id",
        title = "晴天",
        artist = "周杰伦",
        isNetworkSong = true,
        networkSource = "lx_http",
        networkId = id,
        networkPlatform = platform,
    )
}
