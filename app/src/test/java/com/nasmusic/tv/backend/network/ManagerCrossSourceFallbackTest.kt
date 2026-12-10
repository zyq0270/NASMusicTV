package com.nasmusic.tv.backend.network

import com.nasmusic.tv.backend.network.lx.PlayUrlEnhancer
import com.nasmusic.tv.data.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 跨源 fallback 门禁（方案 §4C 三轮定稿 + code review 二轮 F1/F2/F3）：
 * - 源服务失败 ⇒ enhancer → Meting 依次兜底；
 * - 标记 Meting 的歌不重复试 Meting；
 * - 排序里双源都启用时 lx_http 恒先（F2，所有者裁决「双开优先 LX」，与默认源/
 *   providesCatalog 解耦），meting 只作回退；
 * - F1：home 源被关闭（未注册）时回退链照常可达，关源不读/写该源的缓存；
 * - F3：enhancer 只对平台原生 id 语义的源（meting / lx_http）生效，
 *   Jamendo / 网盘等整数 id 源不得经过。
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
        val primary = FakeService(NetworkSongId.HTTP_API_SOURCE) // result 默认失败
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
        val primary = FakeService(NetworkSongId.HTTP_API_SOURCE)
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
        val lx = FakeService(NetworkSongId.HTTP_API_SOURCE).apply { searchHit = song(NetworkSongId.HTTP_API_SOURCE) }
        val meting = FakeService(NetworkSongId.METING_SOURCE).apply { searchHit = song(NetworkSongId.METING_SOURCE) }
        val manager = NetworkMusicManager(
            services = mapOf(meting.sourceId to meting, lx.sourceId to lx),
            defaultSourceProvider = { NetworkSongId.METING_SOURCE }, // 用户显式选 meting
        )
        // F2（所有者裁决「双开优先 LX」）：双源都启用 ⇒ lx_http 先被搜；命中即停，
        // meting 只作回退位（不被搜）。搜索优先级与 providesCatalog 解耦——
        // lx_http 无目录能力当不了默认源，靠「默认源在前」排序得到的是与口径相反的次序。
        manager.search("晴天")
        assertEquals(1, lx.searchCalls)
        assertEquals(0, meting.searchCalls)
    }

    // ── F1：home 源被关闭时回退链必须可达 ──────────────────

    @Test
    fun disabledHomeSourceStillResolvesViaMetingFallback() = runBlocking {
        // lx_http 未注册 = 用户已关闭该源；它的歌单里的歌仍要能由 Meting 兜底解析。
        val meting = FakeService(NetworkSongId.METING_SOURCE).apply {
            result = ResolveResult("https://cdn.example.com/meting.mp3", 0)
        }
        val manager = NetworkMusicManager(
            services = mapOf(meting.sourceId to meting),
            defaultSourceProvider = { meting.sourceId },
        )
        val result = manager.resolvePlayUrlDetailed(song(NetworkSongId.HTTP_API_SOURCE), 0)
        assertEquals("关掉的源不能中止整条回退链（原实现在 services 守卫处直接失败）", "https://cdn.example.com/meting.mp3", result.url)
        assertEquals(1, meting.calls)
    }

    @Test
    fun disabledHomeSourceDoesNotReadOrWriteItsCache() = runBlocking {
        val meting = FakeService(NetworkSongId.METING_SOURCE).apply {
            result = ResolveResult("https://cdn.example.com/meting.mp3", 0)
        }
        val manager = NetworkMusicManager(
            services = mapOf(meting.sourceId to meting),
            defaultSourceProvider = { meting.sourceId },
        )
        val lxSong = song(NetworkSongId.HTTP_API_SOURCE)
        assertEquals("https://cdn.example.com/meting.mp3", manager.resolvePlayUrlDetailed(lxSong, 0).url)
        // 关源后不写该源的 key（F1 语义边界：回退结果不得缓存到已关闭源名下，
        // 否则重开源后 5 分钟内命中的是别的源解析出的旧直链）⇒ 两次解析都真实走到 Meting。
        manager.resolvePlayUrlDetailed(lxSong, 0)
        assertEquals(2, meting.calls)
    }

    // ── F3：enhancer 按源门控 ──────────────────────────────

    @Test
    fun enhancerNotConsultedForNonPlatformIdSources() = runBlocking {
        // Jamendo 的 networkId 是小整数 trackId，不是网易云 songmid——
        // 喂给 enhancer 会按全局平台解析出**另一首歌**并缓存播放（静默错歌）。
        val jamendo = FakeService("jamendo")
        var enhancerCalls = 0
        val enhancer = object : PlayUrlEnhancer {
            override suspend fun tryResolve(s: Song, q: Int): ResolveResult {
                enhancerCalls++
                return ResolveResult("https://cdn.example.com/wrong.mp3", q)
            }
        }
        val manager = NetworkMusicManager(
            services = mapOf(jamendo.sourceId to jamendo),
            defaultSourceProvider = { jamendo.sourceId },
            enhancer = enhancer,
        )
        val result = manager.resolvePlayUrlDetailed(song("jamendo"), 0)
        assertNull(result.url)
        assertEquals("整数 id 源不得经过 enhancer（F3，判据是源类型不是 id 形态）", 0, enhancerCalls)
    }

    @Test
    fun enhancerStillConsultedForMetingSong() = runBlocking {
        // 门控的正向自证：meting 源（platform id 语义）失败时 enhancer 照常兜底，
        // 证明 F3 的闸门没有把合法源一并拦掉。
        val meting = FakeService(NetworkSongId.METING_SOURCE)
        var enhancerCalls = 0
        val enhancer = object : PlayUrlEnhancer {
            override suspend fun tryResolve(s: Song, q: Int): ResolveResult {
                enhancerCalls++
                return ResolveResult("https://cdn.example.com/lx.mp3", q)
            }
        }
        val manager = NetworkMusicManager(
            services = mapOf(meting.sourceId to meting),
            defaultSourceProvider = { meting.sourceId },
            enhancer = enhancer,
        )
        val result = manager.resolvePlayUrlDetailed(song(NetworkSongId.METING_SOURCE), 0)
        assertEquals("https://cdn.example.com/lx.mp3", result.url)
        assertEquals(1, enhancerCalls)
    }
}
