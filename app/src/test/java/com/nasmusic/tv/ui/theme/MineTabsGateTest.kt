package com.nasmusic.tv.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 「我的」3 tab 门禁（FINAL-SPEC §4.5 / §6.6 / §8：MineTabsGateTest）。
 */
class MineTabsGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private fun src(rel: String): String = File(repoRoot, "app/src/main/java/com/nasmusic/tv/$rel").readText(Charsets.UTF_8)

    @Test
    fun `我的页必须有 3 个 tab 与对应工具行`() {
        val mine = src("ui/screens/MineScreen.kt")
        assertTrue("缺 MineTab 三态枚举",
            Regex("""enum class MineTab\s*\{\s*FAVORITES,\s*PLAYLISTS,\s*DOWNLOADS\s*}""").containsMatchIn(mine))
        for (key in listOf("mine_favorites_count", "mine_playlists_count", "mine_downloads_count", "mine_manage_playlists")) {
            assertTrue("工具行缺 $key", mine.contains("R.string.$key"))
        }
        assertTrue("收藏/下载 tab 必须要有播放全部", mine.contains("R.string.common_play_all"))
        assertTrue("歌单 tab 必须有管理歌单入口", mine.contains("onOpenPlaylistManagement"))
        assertTrue(
            "下载 tab 必须有下载数据源",
            mine.contains("downloadsTabContent") ||
                (mine.contains("DownloadsTabContent(") && mine.contains("downloadedSongs"))
        )
    }

    @Test
    fun `头部旧快捷链接已删除且下载数据来自既有仓库`() {
        val mine = src("ui/screens/MineScreen.kt")
        assertTrue("头部不得再调用 MineQuickLink(stringResource…)", !mine.contains("MineQuickLink(stringResource"))
        val branch = src("ui/components/branches/MineBranch.kt")
        assertTrue("MineBranch 必须透传 downloadedSongs", branch.contains("downloadedSongs = downloadedSongs"))
        assertTrue("MineBranch 必须接管理歌单导航", branch.contains("onOpenPlaylistManagement"))
        assertTrue("下载列表必须来自 DownloadRepository.getCompleted() 派生的状态", src("ui/viewmodel/DownloadViewModel.kt").contains("repo.getCompleted()"))
    }

    @Test
    fun `负向自证 缺下载 tab 必须判负`() {
        val broken = "enum class MineTab { FAVORITES, PLAYLISTS }"
        assertFalse("护栏空转：两 tab 样本未被检出",
            Regex("""enum class MineTab\s*\{\s*FAVORITES,\s*PLAYLISTS,\s*DOWNLOADS\s*}""").containsMatchIn(broken))
    }
}
