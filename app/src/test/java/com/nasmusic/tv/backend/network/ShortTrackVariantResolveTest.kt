package com.nasmusic.tv.backend.network

import com.nasmusic.tv.data.model.Song
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 短曲重解析「查询与判据解耦」的行为门（评估文档 D2 / 订正 2、4，P0-1、P0-2、P0-3）。
 *
 * 用手写 Fake（`NetworkMusicService` 含 suspend fun，Mockito 处理不了 Continuation，
 * 沿用同目录 `NetworkMusicManagerTest` 的做法）。钉住：
 * 1. 身份可疑的网盘歌曲：**每源只发 1 次查询**，⛔ 不逐变体放大（撞限流）；
 * 2. 变体命中同一首歌时策略不得被误标 EXTENDED（提示文案 P0-1）；
 * 3. 非可疑身份走原路径，查询串与判据与改造前一致（D1 隔离）；
 * 4. 探测按 URL 指纹缓存、总数受限；单源搜索超时按无候选处理。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShortTrackVariantResolveTest {

    private class FakeService(
        override val sourceId: String,
        private val results: List<Song> = emptyList(),
        private val url: String? = "https://cdn.example.com/x.mp3?id=1",
        private val searchDelayMs: Long = 0L
    ) : NetworkMusicService {
        val queries = mutableListOf<String>()
        var replacementQueries = 0
            private set
        var plainQueries = 0
            private set

        override suspend fun search(keyword: String, limit: Int): List<Song> {
            plainQueries++
            queries += keyword
            if (searchDelayMs > 0) delay(searchDelayMs)
            return results
        }

        override suspend fun searchForReplacement(
            keyword: String,
            variants: List<String>,
            dirHint: String?,
            limit: Int
        ): List<Song> {
            replacementQueries++
            queries += keyword
            if (searchDelayMs > 0) delay(searchDelayMs)
            return results
        }

        override suspend fun resolvePlayUrl(song: Song): String? = url
        override suspend fun resolveLyrics(song: Song): String? = null
        override suspend fun getPlaylist(playlistId: String): List<Song> = emptyList()
    }

    private fun baiduSong(path: String, title: String, artist: String = "") = Song(
        id = "ntwk_baidu_1", title = title, artist = artist,
        isNetworkSong = true, networkSource = "baidu", networkId = "1", path = path
    )

    private fun candidate(id: String, title: String, artist: String, path: String? = null) = Song(
        id = id, title = title, artist = artist,
        isNetworkSong = true, networkSource = "baidu", networkId = id, path = path
    )

    private fun managerOf(vararg services: NetworkMusicService) = NetworkMusicManager(
        services = services.associateBy { it.sourceId },
        defaultSourceProvider = { services.first().sourceId }
    )

    @Test
    fun `裸连字符原曲_变体命中且每源只查一次`() = runBlocking {
        val hit = candidate("ntwk_baidu_9", "晴天", "周杰伦", "/other/晴天.mp3")
        val svc = FakeService("baidu", listOf(hit))
        val mgr = managerOf(svc)
        val original = baiduSong("/music/周杰伦/周杰伦-晴天.mp3", "周杰伦-晴天")

        val r = mgr.resolveSameSourceReplacementWithExclusions(original, emptySet(), emptySet(), extended = false)
        assertNotNull("变体身份应能命中干净候选", r)
        assertEquals("晴天", r!!.replacement.title)
        assertEquals(1, svc.replacementQueries)
        assertEquals(0, svc.plainQueries)
        assertEquals("每源只允许 1 次查询", 1, svc.queries.size)
        // 查询串用评分最高的身份构造，而不是脏 title
        assertEquals("晴天 周杰伦", svc.queries.single())
        assertNotNull("命中身份必须回传，供提示策略判等", r.matchedIdentity)
        Unit
    }

    @Test
    fun `反向命名原曲_变体命中`() = runBlocking {
        val hit = candidate("ntwk_baidu_9", "晴天", "周杰伦")
        val svc = FakeService("baidu", listOf(hit))
        val original = baiduSong("/music/晴天 - 周杰伦.mp3", "周杰伦", "晴天")
        val r = managerOf(svc).resolveSameSourceReplacementWithExclusions(original, emptySet(), emptySet(), false)
        assertNotNull(r)
        assertEquals(1, svc.queries.size)
        Unit
    }

    @Test
    fun `候选也是脏文件名时靠剥离核对命中`() = runBlocking {
        val dirty = candidate("ntwk_baidu_9", "晴天-周杰伦", "", "/other/晴天-周杰伦.mp3")
        val svc = FakeService("baidu", listOf(dirty))
        val original = baiduSong("/music/周杰伦/周杰伦-晴天.mp3", "周杰伦-晴天")
        val r = managerOf(svc).resolveSameSourceReplacementWithExclusions(original, emptySet(), emptySet(), false)
        assertNotNull("候选侧原始文件名分段剥离后应命中", r)
        Unit
    }

    @Test
    fun `另一首歌不被误收`() = runBlocking {
        val other = candidate("ntwk_baidu_9", "告白气球", "周杰伦", "/other/告白气球.mp3")
        val svc = FakeService("baidu", listOf(other))
        val original = baiduSong("/music/周杰伦/周杰伦-晴天.mp3", "周杰伦-晴天")
        assertNull(managerOf(svc).resolveSameSourceReplacementWithExclusions(original, emptySet(), emptySet(), false))
        Unit
    }

    @Test
    fun `非可疑身份走原路径_查询串与改造前一致`() = runBlocking {
        val hit = candidate("ntwk_baidu_9", "晴天", "周杰伦")
        val svc = FakeService("baidu", listOf(hit))
        // 纯歌名、无分隔符、重解析一致 ⇒ 不生成变体
        val original = baiduSong("/music/晴天.mp3", "晴天")
        val r = managerOf(svc).resolveSameSourceReplacementWithExclusions(original, emptySet(), emptySet(), false)
        assertNotNull(r)
        assertEquals(1, svc.plainQueries)
        assertEquals(0, svc.replacementQueries)
        assertEquals("晴天", svc.queries.single())
        assertNull("非变体命中不带身份，策略判等回退原曲", r!!.matchedIdentity)
        Unit
    }

    @Test
    fun `非网盘源不生成变体`() = runBlocking {
        val hit = candidate("ntwk_meting_9", "晴天", "周杰伦").copy(networkSource = "meting")
        val svc = FakeService("meting", listOf(hit))
        val original = baiduSong("/music/周杰伦-晴天.mp3", "周杰伦-晴天").copy(networkSource = "meting")
        managerOf(svc).resolveSameSourceReplacementWithExclusions(original, emptySet(), emptySet(), false)
        assertEquals(0, svc.replacementQueries)
        assertEquals(1, svc.plainQueries)
        Unit
    }

    @Test
    fun `候选上限沿用MAX_CANDIDATES`() = runBlocking {
        val pool = (1..8).map { candidate("ntwk_baidu_$it", "告白气球$it", "林俊杰") }
        val svc = FakeService("baidu", pool)
        val original = baiduSong("/music/周杰伦/周杰伦-晴天.mp3", "周杰伦-晴天")
        assertNull(managerOf(svc).resolveSameSourceReplacementWithExclusions(original, emptySet(), emptySet(), false))
        assertEquals(3, CandidatePicker.MAX_CANDIDATES)
        Unit
    }

    @Test
    fun `探测按指纹缓存_同链接只探一次`() = runBlocking {
        val hit = candidate("ntwk_baidu_9", "晴天", "周杰伦")
        val svc = FakeService("baidu", listOf(hit))
        val mgr = managerOf(svc)
        var probes = 0
        mgr.streamDurationProbe = { _, _ -> probes++; 240_000L }
        val budget = ReplacementBudget()
        val original = baiduSong("/music/周杰伦/周杰伦-晴天.mp3", "周杰伦-晴天")
        val r = mgr.resolveSameSourceReplacementWithExclusions(original, emptySet(), emptySet(), false, budget)
        assertNotNull(r)
        assertEquals(1, probes)
        assertEquals(1, budget.probeCount())
        // resolver 层用同一预算 ⇒ 命中缓存，不再探测
        assertNotNull(budget.cachedDuration(r!!.playUrl))
        Unit
    }

    @Test
    fun `探测配额用尽后按未知放行而不是判死`() = runBlocking {
        val hit = candidate("ntwk_baidu_9", "晴天", "周杰伦")
        val svc = FakeService("baidu", listOf(hit))
        val mgr = managerOf(svc)
        var probes = 0
        mgr.streamDurationProbe = { _, _ -> probes++; 240_000L }
        val budget = ReplacementBudget()
        // 先占满 3 次配额（其他链接）
        listOf("a", "b", "c").forEach { budget.recordProbe("https://cdn.example.com/$it.mp3?id=1", 1000L) }
        val original = baiduSong("/music/周杰伦/周杰伦-晴天.mp3", "周杰伦-晴天")
        val r = mgr.resolveSameSourceReplacementWithExclusions(original, emptySet(), emptySet(), false, budget)
        assertNotNull("配额用尽应按未知放行，不得把候选判死", r)
        assertEquals(0, probes)
        assertEquals(3, budget.probeCount())
        Unit
    }

    @Test
    fun `单源搜索超时按无候选处理`() = runBlocking {
        val hit = candidate("ntwk_baidu_9", "晴天", "周杰伦")
        val slow = FakeService("baidu", listOf(hit), searchDelayMs = BaiduFilenameIdentity.SEARCH_TIMEOUT_MS + 500)
        val original = baiduSong("/music/周杰伦/周杰伦-晴天.mp3", "周杰伦-晴天")
        val r = managerOf(slow).resolveSameSourceReplacementWithExclusions(original, emptySet(), emptySet(), false)
        assertNull("超时应按该源无候选处理", r)
        Unit
    }

    @Test
    fun `预算已过期时不再查任何源`() = runBlocking {
        val hit = candidate("ntwk_baidu_9", "晴天", "周杰伦")
        val svc = FakeService("baidu", listOf(hit))
        var now = 0L
        val budget = ReplacementBudget(nowMs = { now }, budgetMs = 1_000L)
        now = 5_000L
        val original = baiduSong("/music/周杰伦/周杰伦-晴天.mp3", "周杰伦-晴天")
        assertNull(managerOf(svc).resolveSameSourceReplacementWithExclusions(original, emptySet(), emptySet(), false, budget))
        assertTrue(svc.queries.isEmpty())
        Unit
    }

    @Test
    fun `变体命中同一首歌时策略不标EXTENDED`() = runBlocking {
        val hit = candidate("ntwk_baidu_9", "晴天", "周杰伦")
        val svc = FakeService("baidu", listOf(hit))
        val mgr = managerOf(svc)
        val original = baiduSong("/music/周杰伦/周杰伦-晴天.mp3", "周杰伦-晴天")
        val cross = mgr.resolveSameSourceReplacementWithExclusions(original, emptySet(), emptySet(), false)!!
        val resolver = FullSongResolver(
            forceRefresh = { _, _, _ -> ResolveResult.failure(QualityTiers.STANDARD) },
            sameSource = { _, _, _, _, _ -> cross },
            crossSource = { _, _, _, _, _ -> null }
        )
        val result = resolver.resolve(original, QualityTiers.STANDARD, ReloadSession("k", mutableSetOf(), mutableSetOf()))
        assertNotNull(result)
        assertEquals(
            "变体命中同一首歌不得提示「歌手或版本与原曲不同」",
            FullSongResolver.Strategy.SAME_SOURCE, result!!.strategy
        )
        Unit
    }

    @Test
    fun `变体命中live版仍标EXTENDED`() = runBlocking {
        val live = candidate("ntwk_baidu_9", "晴天 Live", "周杰伦")
        val svc = FakeService("baidu", listOf(live))
        val mgr = managerOf(svc)
        val original = baiduSong("/music/周杰伦/周杰伦-晴天.mp3", "周杰伦-晴天")
        val cross = mgr.resolveSameSourceReplacementWithExclusions(original, emptySet(), emptySet(), true)
        assertNotNull(cross)
        val resolver = FullSongResolver(
            forceRefresh = { _, _, _ -> ResolveResult.failure(QualityTiers.STANDARD) },
            sameSource = { _, _, _, _, _ -> cross },
            crossSource = { _, _, _, _, _ -> null }
        )
        val result = resolver.resolve(
            original, QualityTiers.STANDARD, ReloadSession("k", mutableSetOf(), mutableSetOf()), extendedEnabled = true
        )
        assertEquals(FullSongResolver.Strategy.EXTENDED, result?.strategy)
        Unit
    }
}