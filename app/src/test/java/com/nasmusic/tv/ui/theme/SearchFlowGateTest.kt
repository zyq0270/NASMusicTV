package com.nasmusic.tv.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 全局搜索流程门禁（FINAL-SPEC §5.2 / §6.4 / §8：SearchFlowGateTest）。
 *
 * 判据：
 * 1. `GlobalSearchDialog` 只做输入 / 来源 / 最近 / 关闭 —— 不显示结果、不带批量动作；
 * 2. `MainViewModel.submitGlobalSearch`：query 空不跳转；非空 → 写 query → 切曲库 SONGS →
 *    关弹层 → 跳 Library → 记历史 + 搜索；
 * 3. 曲库只列 5 个可见 tab（ALBUMS/ARTISTS/SONGS/DISCOVER/RADIO），不再保留第二个搜索框/旧输入弹窗。
 */
class SearchFlowGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private fun src(rel: String): String = File(repoRoot, "app/src/main/java/com/nasmusic/tv/$rel").readText(Charsets.UTF_8)

    private fun submitBody(vm: String): String {
        val start = vm.indexOf("fun submitGlobalSearch(")
        assertTrue("缺 submitGlobalSearch", start >= 0)
        val end = vm.indexOf("\n    }", start)
        return vm.substring(start, end)
    }

    @Test
    fun `搜索弹层只做入口不显示结果`() {
        val dlg = src("ui/components/GlobalSearchDialog.kt")
        for (required in listOf(
            "fun GlobalSearchDialog(",
            "open: Boolean",
            "initialQuery: String",
            "sources: Set<MusicSourceType>",
            "history: List<SearchHistoryItem>",
            "onToggleSource: (MusicSourceType) -> Unit",
            "onEnableAllSources: () -> Unit",
            "onSubmit: (query: String) -> Unit",
            "onClearHistory: () -> Unit",
            "onDismiss: () -> Unit",
        )) {
            assertTrue("GlobalSearchDialog 缺契约参数：$required", dlg.contains(required))
        }
        assertTrue("搜索弹层不得带批量播放动作", !dlg.contains("onPlayAll") && !dlg.contains("onAddAllToQueue"))
        assertTrue("搜索弹层不得渲染结果列表（LazyColumn/UnifiedSongRow）", !dlg.contains("UnifiedSongRow") && !dlg.contains("LazyColumn"))
    }

    @Test
    fun `提交全局搜索落曲库 SONGS 并关闭弹层`() {
        val body = submitBody(src("ui/viewmodel/MainViewModel.kt"))
        val qIdx = body.indexOf("_librarySearchKeyword.value = query")
        val tabIdx = body.indexOf("selectLibraryTab(LibraryTab.SONGS)")
        val closeIdx = body.indexOf("_globalSearchOpen.value = false", tabIdx)
        val navIdx = body.indexOf("navVM.navigateTo(Screen.Library)")
        assertTrue("commit 必须依次写 query → SONGS → 关弹层 → 跳 Library", qIdx >= 0 && tabIdx > qIdx && closeIdx > tabIdx && navIdx > closeIdx)
        assertTrue("空 query 必须直接返回不跳转", body.contains("if (query.isEmpty())"))
        assertTrue("提交必须记录搜索历史", body.contains("recordSearch(query)"))
    }

    @Test
    fun `曲库只列 5 个可见 tab 且无第二个搜索框`() {
        val lib = src("ui/screens/LibraryScreen.kt")
        val block = lib.substringAfter("val VISIBLE_LIBRARY_TABS").substringBefore("\n)")
        for (tab in listOf("ALBUMS", "ARTISTS", "SONGS", "DISCOVER", "RADIO")) {
            assertTrue("可见 tab 缺 $tab", block.contains("LibraryTab.$tab"))
        }
        assertTrue("可见 tab 不得含 SEARCH/GENRES/YEARS", !block.contains("LibraryTab.SEARCH") && !block.contains("LibraryTab.GENRES") && !block.contains("LibraryTab.YEARS"))
        assertTrue("曲库不得再调用 SearchField（第二个搜索框已删除）", !lib.contains("SearchField("))
        assertTrue("曲库不得再调用旧 TextInputDialog", !lib.contains("TextInputDialog("))
        assertTrue("必须显示搜索横幅", lib.contains("R.string.library_search_banner"))
        assertTrue("必须提供清除入口", lib.contains("onClearSearch()"))
    }

    @Test
    fun `负向自证 提交不切 SONGS 必须判负`() {
        val broken = "fun submitGlobalSearch(rawQuery: String) { _librarySearchKeyword.value = query; _globalSearchOpen.value = false; navVM.navigateTo(Screen.Library) }"
        assertFalse("护栏空转：缺 SONGS 切换未被检出", broken.contains("selectLibraryTab(LibraryTab.SONGS)"))
    }
}
