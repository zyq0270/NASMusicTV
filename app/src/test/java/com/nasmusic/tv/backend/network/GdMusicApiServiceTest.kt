package com.nasmusic.tv.backend.network

import com.nasmusic.tv.data.model.Song
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
    }
}
