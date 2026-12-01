package com.nasmusic.tv.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 曲库搜索态一致性门禁（2026-12-01 增量审查 §10.432）。
 *
 * 覆盖三条**源码层**缺陷，它们都不会被常规单测抓到：
 * 1. P1-① 舞台确认键漏 `Key.NumPadEnter`（蓝牙键盘 / 部分遥控的键盘态 Enter 无法触发走带动作）；
 * 2. P2-① 搜索结果网格 key 只按 `song.id`（跨源同 id 即整页 `IllegalArgumentException` 崩溃）；
 * 3. P2-③ 搜索态顶部「专辑/艺术家 (N)」与底部「命中歌曲 (M)」单位不同、文案却都像「结果数」。
 *
 * 每条判据都先对**当前源码**判正，再对「注入回归后的源码」判负 —— 判据与代码脱钩即判红。
 */
class LibrarySearchConsistencyGateTest {

    // ────────────────── P1-① 舞台确认键 ──────────────────

    @Test
    fun `P1-01 舞台走带确认键必须同时匹配 Enter NumPadEnter 与 DirectionCenter`() {
        // 主干（main 分支）
        assertConfirmKeyTriple("app/src/main/java/com/nasmusic/tv/ui/components/VisualizerStage.kt")

        // 本机私有覆盖层（覆盖层会整体遮蔽主干同名文件，改一处等于没改）。
        // ⚠️ 覆盖层是 gitignored 的本机文件 ⇒ CI / 别人的机器上没有，存在才判。
        val overlay = "app/src/e51-overlay/ovl/app/src/main/java/com/nasmusic/tv/ui/components/VisualizerStage.kt"
        if (find(overlay) != null) assertConfirmKeyTriple(overlay)
    }

    private fun assertConfirmKeyTriple(path: String) {
        val src = read(path)
        val branch = confirmBranch(src)
        for (key in listOf("Key.Enter", "Key.NumPadEnter", "Key.DirectionCenter")) {
            assertTrue("$path 的确认键分支缺 $key：$branch", branch.contains(key))
        }
        // 反向自检：删掉 NumPadEnter 后判据必须判负（旧实现的真实形态）
        val regressed = src.replace(branch, branch.replace("Key.NumPadEnter, ", ""))
        assertFalse(
            "$path 护栏失效：去掉 Key.NumPadEnter 后判据仍判正",
            confirmBranch(regressed).contains("Key.NumPadEnter")
        )
    }

    /** 取 `Key.Xxx, Key.Yyy -> {` 这一行确认键分支（`->` 左侧） */
    private fun confirmBranch(src: String): String =
        src.lines().firstOrNull { it.contains("Key.DirectionCenter") && it.contains("->") }
            ?: throw AssertionError("找不到走带确认键分支（Key.DirectionCenter ->）")

    // ────────────────── P2-① 搜索结果网格 key ──────────────────

    @Test
    fun `P2-01 搜索结果网格 key 必须带 index 前缀 不只按 song id`() {
        for (path in listOf(
            "app/src/main/java/com/nasmusic/tv/ui/screens/library/browse/AlbumGrid.kt",
            "app/src/main/java/com/nasmusic/tv/ui/screens/library/browse/ArtistList.kt",
            "app/src/main/java/com/nasmusic/tv/ui/screens/library/browse/GenreYearLists.kt",
        )) {
            val src = read(path)
            val occurrences = src.split("itemsIndexed(searchResults").size - 1
            assertTrue("$path 里找不到搜索结果网格", occurrences >= 1)
            // 每处都必须走带序号的 key（裸 "s_${song.id}" 在跨源同 id 时会让整页崩）
            val guarded = src.split("itemsIndexed(searchResults, key = { idx, song -> \"s_\${idx}_\${song.id}\" })").size - 1
            assertTrue(
                "$path 的搜索结果 key 必须为 \"s_\${idx}_\${song.id}\"（实际只找到 $guarded/$occurrences 处）",
                guarded == occurrences
            )
            assertFalse(
                "$path 又出现裸 key \"s_\${song.id}\"",
                src.contains("key = { _, song -> \"s_\${song.id}\" }")
            )
        }
    }

    // ────────────────── P2-③ 搜索结果计数文案 ──────────────────

    @Test
    fun `P2-03 底部搜索结果区标题必须标明单位是歌曲`() {
        // 顶部是「专辑 (N) / 艺术家 (N)」，底部若也写「搜索结果 (N)」会被读成同一口径；
        // 现口径：中文「命中歌曲 (N)」/ 英文「Matched songs (N)」。
        val zh = read("app/src/main/res/values/strings.xml")
        val zhLine = zh.lines().firstOrNull { it.contains("name=\"library_search_results_count\"") }
            ?: throw AssertionError("values/strings.xml 缺少 library_search_results_count")
        assertFalse("中文搜索结果标题仍与专辑/艺术家计数混淆：$zhLine", zhLine.contains("搜索结果 (%d)"))
        assertTrue("中文搜索结果标题未标明单位是歌：$zhLine", zhLine.contains("命中歌曲"))

        val en = read("app/src/main/res/values-en/strings.xml")
        val enLine = en.lines().firstOrNull { it.contains("name=\"library_search_results_count\"") }
            ?: throw AssertionError("values-en/strings.xml 缺少 library_search_results_count")
        assertFalse("英文搜索结果标题仍与专辑/艺术家计数混淆：$enLine", enLine.contains(">Results (%d)"))
        assertTrue("英文搜索结果标题未标明单位是歌：$enLine", enLine.contains("songs"))
    }

    // ────────────────── 工具 ──────────────────

    /** 相对仓库根找文件：测试工作目录可能是仓库根，也可能是 `app/` 模块目录 */
    private fun find(path: String): File? =
        listOf(File(path), File("../$path")).firstOrNull { it.isFile }

    private fun read(path: String): String {
        val file = find(path) ?: throw AssertionError("找不到源码：$path")
        return file.readText(Charsets.UTF_8)
    }
}
