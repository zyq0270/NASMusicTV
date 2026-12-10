package com.nasmusic.tv.backend.network.httpapi

import com.nasmusic.tv.data.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * 【HTTP API】通道多后端调度门禁（方案 §9.3 阶段四第 11 条）：
 * - 回退链：默认后端失败 → 次选命中（搜索与取链各自串行）；
 * - 健康降序：用户选的默认后端始终第一，其余按健康降序；
 * - 429 / 连败熔断的后端 5 分钟内不再试，且不影响其他后端；
 * - 单一身份：sourceId 恒为 `lx_http`（方案 §9.1：不新增 sourceId）。
 *
 * ⚠️ 不打真实网络：全部用假后端（fake [HttpApiBackend]）。
 */
class HttpApiMusicServiceTest {

    /** 可翻转健康态的假后端（记录调用次数便于断言回退链）。 */
    private class FakeBackend(
        override val name: String,
        private val searchResult: List<Song> = emptyList(),
        private val resolveResult: String? = null,
    ) : HttpApiBackend {
        var status: HttpApiBackend.Status = HttpApiBackend.Status.HEALTHY
        val searchCalls = AtomicInteger()
        val resolveCalls = AtomicInteger()

        override suspend fun search(keyword: String, limit: Int, platform: String): List<Song> {
            searchCalls.incrementAndGet()
            return searchResult
        }

        override suspend fun resolvePlayUrl(song: Song): String? {
            resolveCalls.incrementAndGet()
            return resolveResult
        }

        override fun healthStatus(): HttpApiBackend.Status = status
    }

    private fun service(
        backends: List<HttpApiBackend>,
        defaultBackend: String = "gd",
    ) = HttpApiMusicService(
        platformProvider = { "netease" },
        backends = { backends },
        defaultBackendProvider = { defaultBackend },
    )

    @Test
    fun sourceIdStaysSingleIdentityLxHttp() {
        // 方案 §9.1：通道更名只改符号名，持久化值保留 "lx_http"（方案 §9.7 零数据迁移）
        assertEquals("lx_http", HttpApiMusicService().sourceId)
    }

    @Test
    fun getPlaylistAndLyricsReturnEmpty() = runBlocking {
        val svc = service(emptyList())
        assertTrue(svc.getPlaylist("x").isEmpty())
        assertNull(svc.resolveLyrics(Song(id = "x", title = "x")))
    }

    @Test
    fun defaultBackendFailureFallsBackToSecond() = runBlocking {
        val degraded = FakeBackend("gd") // 默认但搜索恒空（健康默认 HEALTHY）
        val hit = FakeBackend(
            "jbsou",
            searchResult = listOf(testSong()),
            resolveResult = "https://cdn.example.com/a.mp3",
        )
        val svc = service(listOf(degraded, hit))

        val songs = svc.search("晴天")
        assertEquals(1, songs.size)
        assertEquals("默认后端失败必须落到次选", 1, degraded.searchCalls.get())
        assertEquals("次选命中即停（不再试第三个）", 1, hit.searchCalls.get())

        val url = svc.resolvePlayUrl(songs[0])
        assertNotNull(url)
        assertEquals(1, degraded.resolveCalls.get())
        assertEquals(1, hit.resolveCalls.get())
    }

    @Test
    fun defaultBackendIsAlwaysFirstEvenIfUnhealthy() = runBlocking {
        val degraded = FakeBackend("gd").apply { status = HttpApiBackend.Status.DEGRADED }
        val healthy = FakeBackend("jbsou")
        val cooling = FakeBackend("tunehub").apply { status = HttpApiBackend.Status.COOLDOWN }
        val svc = service(listOf(cooling, healthy, degraded), defaultBackend = "gd")

        // 显示序 / 尝试序：默认第一（即使降级），其余健康降序（健康 → 降级 → 冷却）
        assertEquals(listOf("gd", "jbsou", "tunehub"), svc.backendCatalog().map { it.name })
    }

    @Test
    fun cooldownBackendIsSkippedButOthersStillTried() = runBlocking {
        val cooling = FakeBackend("gd").apply { status = HttpApiBackend.Status.COOLDOWN }
        val hit = FakeBackend(
            "jbsou",
            searchResult = listOf(testSong()),
        )
        val svc = service(listOf(cooling, hit), defaultBackend = "gd")

        val songs = svc.search("晴天")
        assertEquals(1, songs.size)
        assertEquals("429/连败熔断的后端 5 分钟内不再试", 0, cooling.searchCalls.get())
        assertEquals(1, hit.searchCalls.get())
    }

    @Test
    fun unknownDefaultBackendFallsBackToFirstWithoutCrashing() = runBlocking {
        val hit = FakeBackend("gd", searchResult = listOf(testSong()))
        // 坏值（用户手改 DataStore / 异常备份）⇒ 回退首个，⛔ 不让整通道全灭
        val svc = service(listOf(hit), defaultBackend = "nonexistent")
        assertEquals(1, svc.search("晴天").size)
        assertEquals("gd", svc.defaultBackendName())
    }

    @Test
    fun allBackendsFailingReturnsEmpty() = runBlocking {
        val svc = service(listOf(FakeBackend("gd"), FakeBackend("jbsou")))
        assertTrue(svc.search("晴天").isEmpty())
        assertNull(svc.resolvePlayUrl(testSong()))
    }

    private fun testSong() = Song(
        id = "ntwk_lx_http_123",
        title = "晴天",
        artist = "周杰伦",
        isNetworkSong = true,
        networkSource = "lx_http",
        networkId = "123",
        networkPlatform = "netease",
    )
}
