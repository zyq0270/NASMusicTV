package com.nasmusic.tv.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 写真档「逐字歌词被逐行」修复门禁（2026-12-19 真机反馈）。
 *
 * 真机反馈原话：「点击封面进入的封面写真模式，发现歌词没有按外面选择的逐字模式显示，
 * 总是逐行显示」。
 *
 * 根因：`PhotoLyricsTheme` 把子树调色板的 `primary` 与 `karaokeHighlight` 都换成
 * 同一个 accent（暖橙）。逐字模式下 `LyricsView` 的当前行底色读 `primary`、
 * 已唱覆盖层读 `karaokeHighlight` ⇒ 两色完全相同 ⇒ 逐字推进看不见，退化成整行变色。
 *
 * 判据：
 * 1. 已唱色 `photoSungColor(accent)` 必须 ≠ 当前行色 `accent`；
 * 2. `PhotoLyricsTheme` 的 `karaokeHighlight` 必须用 `photoSungColor(...)`，不得直接写 `accent`；
 * 3. 两处写真歌词接线点（横屏 `PhotoImmersiveScreen` / 竖屏 `PortraitImmersiveLyrics`）必须把
 *    `highlightMode` 一路透传给 `LyricsView`；
 * 4. 负自检：把旧写法（`karaokeHighlight = accent`）喂给同一条判据必须被判负。
 */
class PhotoLyricsWordGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private fun src(rel: String): String =
        File(repoRoot, "app/src/main/java/com/nasmusic/tv/$rel").readText(Charsets.UTF_8)

    private fun flatten(text: String): String = text.replace(Regex("\\s+"), " ")

    private val paletteCopyLine = Regex(
        """palette\.copy\(\s*primary\s*=\s*accent\s*,\s*karaokeHighlight\s*=\s*([^)]+)\)"""
    )

    @Test
    fun `已唱色必须与当前行色可区分`() {
        val accent = PhotoAccent
        val sung = photoSungColor(accent)
        assertNotEquals("已唱色不能等于当前行色（否则逐字看不见）", accent, sung)
        assertTrue("已唱色须比当前行色更亮（向白提亮）", sung.red >= accent.red && sung.green >= accent.green && sung.blue >= accent.blue)
        assertNotEquals("默认参数的已唱色与 PhotoAccent 也须可区分", accent, photoSungColor())
    }

    @Test
    fun `PhotoLyricsTheme 的 karaokeHighlight 不得直接等于 accent`() {
        val stage = flatten(src("ui/components/PhotoPortraitStage.kt"))
        val m = paletteCopyLine.find(stage)
        assertTrue("找不到 PhotoLyricsTheme 的调色板覆盖行（palette.copy(...)）", m != null)
        val highlightExpr = m!!.groupValues[1].trim()
        assertTrue(
            "karaokeHighlight 须取 photoSungColor(...)，实际是：$highlightExpr",
            highlightExpr.startsWith("photoSungColor("),
        )
        // 负自检：旧写法必须被判负
        val bad = "val lyricsPalette = remember(palette, accent) { palette.copy(primary = accent, karaokeHighlight = accent) }"
        val badMatch = paletteCopyLine.find(bad)
        assertTrue("护栏空转：旧写法未命中", badMatch != null)
        assertFalse(
            "负自检失败：旧写法被误判为合规",
            badMatch!!.groupValues[1].trim().startsWith("photoSungColor("),
        )
    }

    @Test
    fun `两处写真歌词接线点都透传 highlightMode`() {
        val np = flatten(src("ui/screens/NowPlayingScreen.kt"))
        assertTrue("横屏写真页须存在", np.contains("private fun PhotoImmersiveScreen("))
        assertTrue("竖屏沉浸歌词须存在", np.contains("private fun PortraitImmersiveLyrics("))
        val passCount = Regex("highlightMode\\s*=\\s*highlightMode").findAll(np).count()
        assertTrue("highlightMode = highlightMode 透传点不足（实际 $passCount，至少 2）", passCount >= 2)
    }
}