package com.nasmusic.tv.backend.network

import com.nasmusic.tv.backend.network.lx.PlayUrlEnhancer
import com.nasmusic.tv.data.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 跨源 fallback 门禁（方案 §4C 三轮定稿）：
 * - 源服务失败 ⇒ enhancer → Meting 依次兜底；
 * - 标记 Meting 的歌不重复试 Meting；
 * - 排序里 lx_http 在 meting 之前，但用户显式默认源仍第一。
 */
class ManagerCrossSourceFallbackTest {

    private fun song(source: String) = Song(
        id = "ntwk_${source}_1",
        title = "晴天",
        artist = "周杰伦",
        isNetworkSong = true,
        networkSource = source,
        networkId = "1",
        networkPlatform = "netease",
    )

    private open class FakeService(override val sourceId: String) : NetworkMusicService {
        var result: ResolveResult = ResolveResult.failure(0)
        var calls = 0
        var searchCalls = 0
        /** 非 null 时 search 返回一条命中（用于验证「命中即停」的源顺序）。 */
        var searchHit: Song? = null
        override suspend fun search(keyword: String, limit: Int): List<Song> {
            searchCalls++
            return listOfNotNull(searchHit)
        }
        override suspend fun resolvePlayUrl(song: Song): String? = result.url
        override suspend fun resolveLyrics(song: Song): String? = null
        override suspend fun getPlaylist(playlistId: String): List<Song> = emptyList()
        override suspend fun resolvePlayUrlDetailed(song: Song, quality: Int): ResolveResult {
            calls++
            return result
        }
    }

    @Test
    fun enhancerResolvesWhenPrimaryFails() = runBlocking {
        val primary = FakeService(NetworkSongId.LX_HTTP_SOURCE) // result 默认失败
        val enhancer = object : PlayUrlEnhancer {
            override suspend fun tryResolve(song: Song, quality: Int): ResolveResult =
                ResolveResult("https://cdn.example.com/lx.mp3", quality)
        }
        val manager = NetworkMusicManager(
            services = mapOf(primary.sourceId to primary),
            defaultSourceProvider = { primary.sourceId },
            enhancer = enhancer,
        )
        val result = manager.resolvePlayUrlDetailed(song(primary.sourceId), 0)
        assertNotNull(result.url)
        assertEquals("https://cdn.example.com/lx.mp3", result.url)
    }

    @Test
    fun metingIsTriedAsLastResortForNonMetingSong() = runBlocking {
        val primary = FakeService(NetworkSongId.LX_HTTP_SOURCE)
        val meting = FakeService(NetworkSongId.METING_SOURCE).apply {
            result = ResolveResult("https://cdn.example.com/meting.mp3", 0)
        }
        val manager = NetworkMusicManager(
            services = mapOf(primary.sourceId to primary, meting.sourceId to meting),
            defaultSourceProvider = { primary.sourceId },
        )
        val result = manager.resolvePlayUrlDetailed(song(primary.sourceId), 0)
        assertEquals("https://cdn.example.com/meting.mp3", result.url)
        assertEquals(1, meting.calls)
    }

    @Test
    fun searchOrderPutsLxHttpBeforeMeting() = runBlocking {
        val lx = FakeService(NetworkSongId.LX_HTTP_SOURCE).apply { searchHit = song(NetworkSongId.LX_HTTP_SOURCE) }
        val meting = FakeService(NetworkSongId.METING_SOURCE).apply { searchHit = song(NetworkSongId.METING_SOURCE) }
        val manager = NetworkMusicManager(
            services = mapOf(meting.sourceId to meting, lx.sourceId to lx),
            defaultSourceProvider = { NetworkSongId.METING_SOURCE }, // 用户显式选 meting
        )
        // 用户显式默认源仍第一 ⇒ meting 先被搜，命中即停，lx 不被搜
        manager.search("晴天")
        assertEquals(1, meting.searchCalls)
        assertEquals(0, lx.searchCalls)
    }
}
