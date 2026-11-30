package com.nasmusic.tv.ui.viewmodel

import androidx.test.core.app.ApplicationProvider
import com.nasmusic.tv.NasMusicApp
import com.nasmusic.tv.backend.SearchAggregator
import com.nasmusic.tv.backend.network.ArtistSongsPage
import com.nasmusic.tv.backend.network.NetworkArtistInfo
import com.nasmusic.tv.backend.network.NetworkMusicService
import com.nasmusic.tv.backend.network.NetworkSongId
import com.nasmusic.tv.backend.network.baidu.BaiduNetdiskService
import com.nasmusic.tv.data.model.AppSettings
import com.nasmusic.tv.data.model.CloudDriveConfig
import com.nasmusic.tv.data.model.CloudDriveType
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.UiState
import com.nasmusic.tv.data.prefs.AppPreferences
import com.nasmusic.tv.data.prefs.BaiduPrefs
import com.nasmusic.tv.data.prefs.HistoryPrefs
import com.nasmusic.tv.data.prefs.NetworkMusicPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 曲库顶部共享搜索框的回归门。
 *
 * 输入框占位文案承诺「搜索歌曲、专辑、歌手…」，因此**歌名命中**的行在任何子 Tab 下
 * 都必须出现在结果里。旧实现把搜索结果维度绑在当前子 Tab 上（专辑页 = 专辑∨歌手、
 * 艺术家页 = 仅歌手），歌名命中被聚合器 PRECISE 阶段静默滤掉 —— 用户看到的现象是
 * 「搜索只能列出歌手，列不出包含关键词的歌曲名」。
 *
 * 夹具与 `ArtistExpansionGenerationGateTest` 同形：真实 `SearchAggregator` + 假的
 * `NetworkMusicService`（只走网络支路，NAS / 百度 / Jamendo / 本地天然空转）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = NasMusicApp::class)
class LibrarySearchDimensionTest {

    private lateinit var service: FakeMetingService
    private lateinit var vm: SearchViewModel
    private lateinit var prefs: AppPreferences
    private val baiduConfig = MutableStateFlow(CloudDriveConfig(type = CloudDriveType.BAIDU))

    @OptIn(ExperimentalCoroutinesApi::class)
    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        prefs = mock(AppPreferences::class.java)
        val baiduPrefs = mock(BaiduPrefs::class.java)
        val networkPrefs = mock(NetworkMusicPrefs::class.java)
        val history = mock(HistoryPrefs::class.java)
        doReturn(flowOf(AppSettings())).`when`(prefs).appSettings
        doReturn(baiduPrefs).`when`(prefs).baidu
        doReturn(baiduConfig).`when`(baiduPrefs).baiduConfigFlow
        doReturn(networkPrefs).`when`(prefs).network
        doReturn(flowOf("")).`when`(networkPrefs).jamendoClientIdFlow
        doReturn(history).`when`(prefs).history
        doReturn(Unit).`when`(history).recordSearch(anyString())

        service = FakeMetingService()
        app().networkMusicManager.registerService(service)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @After
    fun tearDown() {
        Dispatchers.resetMain()
        app().networkMusicManager.unregisterService(METING)
    }

    /** 回归本体：歌名命中、歌手与专辑都不含关键词 ⇒ 仍必须列出这首歌。 */
    @Test
    fun `song matched only by title is listed`() = runBlocking {
        service.rowsByKeyword["晴天"] = listOf(song("sunny", title = "晴天", artist = "周杰伦", album = "叶惠美"))
        vm = newVm()

        vm.searchSongsOnServer("晴天")
        awaitUntil("歌名命中的行已发布") { results().isNotEmpty() }

        assertEquals(listOf("晴天"), titles())
    }

    /** LIBRARY 维度必须包含旧的「仅歌名」口径（歌手不含关键词）。 */
    @Test
    fun `song matched only by artist is listed`() = runBlocking {
        service.rowsByKeyword["周杰伦"] = listOf(song("jay-1", title = "稻香", artist = "周杰伦", album = "魔杰座"))
        vm = newVm()

        vm.searchSongsOnServer("周杰伦")
        awaitUntil("歌手命中的行已发布") { results().isNotEmpty() }

        assertEquals(listOf("稻香"), titles())
    }

    /** LIBRARY 维度必须包含旧「专辑页」口径（专辑名命中）。 */
    @Test
    fun `song matched only by album is listed`() = runBlocking {
        service.rowsByKeyword["叶惠美"] = listOf(song("sunny", title = "晴天", artist = "周杰伦", album = "叶惠美"))
        vm = newVm()

        vm.searchSongsOnServer("叶惠美")
        awaitUntil("专辑命中的行已发布") { results().isNotEmpty() }

        assertEquals(listOf("晴天"), titles())
    }

    /** 文件名（path）命中口径不能因统一维度而丢失。 */
    @Test
    fun `song matched only by path is listed`() = runBlocking {
        service.rowsByKeyword["spring"] = listOf(
            song("sunny", title = "晴天", artist = "周杰伦", album = "叶惠美").copy(path = "/music/spring/晴天.flac")
        )
        vm = newVm()

        vm.searchSongsOnServer("spring")
        awaitUntil("路径命中的行已发布") { results().isNotEmpty() }

        assertEquals(listOf("晴天"), titles())
    }

    // ───────────────────────── 夹具 ─────────────────────────

    private class FakeMetingService : NetworkMusicService {
        override val sourceId = METING
        var rowsByKeyword = mutableMapOf<String, List<Song>>()

        override suspend fun search(keyword: String, limit: Int): List<Song> =
            rowsByKeyword[keyword.substringBefore(' ').trim()] ?: emptyList()

        override suspend fun searchNativeFirst(keyword: String, limit: Int): List<Song> =
            search(keyword)

        override suspend fun findArtist(name: String): NetworkArtistInfo? = null

        override suspend fun getArtistSongs(artistId: String, offset: Int, limit: Int): ArtistSongsPage? = null

        override suspend fun resolvePlayUrl(song: Song): String? = null
        override suspend fun resolveLyrics(song: Song): String? = null
        override suspend fun getPlaylist(playlistId: String): List<Song> = emptyList()
    }

    private fun song(netId: String, title: String, artist: String, album: String) = Song(
        id = NetworkSongId.forNetworkSong(METING, netId),
        title = title,
        artist = artist,
        album = album,
        isNetworkSong = true,
        networkSource = METING,
        networkId = netId
    )

    private fun realAggregator(): SearchAggregator = SearchAggregator(
        backendRegistry = null,
        networkMusicManager = app().networkMusicManager,
        baiduService = null as BaiduNetdiskService?,
        jamendoService = null,
        localMusicRepository = null,
        isTVDevice = false
    )

    private fun newVm(): SearchViewModel = SearchViewModel(
        app(), app().backendRegistry, realAggregator(), prefs
    )

    private fun app(): NasMusicApp = ApplicationProvider.getApplicationContext()

    private suspend fun awaitUntil(what: String, cond: () -> Boolean) {
        withTimeout(10_000) {
            while (!cond()) delay(10)
        }
        assertTrue("等待超时：$what", cond())
    }

    private fun results(): List<Song> = (vm.searchResults.value as? UiState.Success)?.data ?: emptyList()
    private fun titles(): List<String> = results().map { it.title }

    private companion object {
        const val METING = "meting"
    }
}
