package com.nasmusic.tv.ui.theme

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertEquals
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
 * 1. 已唱色 `photoSungColor(accent)` 必须 ≠ 当前行色 `accent`，且对比度 ≥ 3:1（审查 M13）；
 * 2. `PhotoLyricsTheme` 的 `karaokeHighlight` 必须用 `photoSungColor(...)`，不得直接写 `accent`；
 * 3. 两处写真歌词接线点（横屏 `PhotoImmersiveScreen` / 竖屏 `PortraitImmersiveLyrics`）必须把
 *    `highlightMode` 一路透传给 `LyricsView`；
 * 4. 负自检：把旧写法（`karaokeHighlight = accent`）喂给**同一条判据**必须被判负。
 */
class PhotoLyricsWordGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    /** 剥注释后再扫描（审查 M14：注释里的旧片段不得造成假红/假绿）。 */
    private fun src(rel: String): String =
        SourceText.stripComments(File(repoRoot, "app/src/main/java/com/nasmusic/tv/$rel").readText(Charsets.UTF_8))

    private fun flatten(text: String): String = text.replace(Regex("\\s+"), " ")

    private val paletteCopyLine = Regex(
        """palette\.copy\(\s*primary\s*=\s*accent\s*,\s*karaokeHighlight\s*=\s*([^)]+)\)"""
    )

    /** 判据：karaokeHighlight 表达式是否走 photoSungColor(...)（正/负自检共用）。 */
    private fun highlightUsesSungColor(source: String): Boolean {
        val m = paletteCopyLine.find(source) ?: return false
        return m.groupValues[1].trim().startsWith("photoSungColor(")
    }

    /** 判据：highlightMode 透传点数量是否 ≥ 2（正/负自检共用）。 */
    private fun highlightPassCount(source: String): Int =
        Regex("highlightMode\\s*=\\s*highlightMode").findAll(source).count()

    @Test
    fun `已唱色必须与当前行色可区分且对比度达标`() {
        val accent = PhotoAccent
        val sung = photoSungColor(accent)
        assertNotEquals("已唱色不能等于当前行色（否则逐字看不见）", accent, sung)
        assertTrue("已唱色须比当前行色更亮（向白提亮）",
            sung.red >= accent.red && sung.green >= accent.green && sung.blue >= accent.blue)
        assertNotEquals("默认参数的已唱色与 PhotoAccent 也须可区分", accent, photoSungColor())
        val ratio = contrastRatio(accent, sung)
        assertTrue("已唱/未唱对比度须 ≥ 3:1（实际 $ratio）", ratio >= 3f)
        // 负自检：旧提亮比例（0.45）必须被同一条对比度判据判负
        val oldSung = androidx.compose.ui.graphics.Color(
            red = accent.red + (1f - accent.red) * 0.45f,
            green = accent.green + (1f - accent.green) * 0.45f,
            blue = accent.blue + (1f - accent.blue) * 0.45f,
            alpha = accent.alpha,
        )
        assertFalse("护栏空转：旧提亮色对比度也应 < 3", contrastRatio(accent, oldSung) >= 3f)
        // alpha 不得被丢弃。Compose Color 把分量量化到 8bit（0.5*255=127.5→128/255≈0.50196），
        // 故容差须覆盖 1/255，不能用 1e-4 的精确比较。
        assertEquals(0.5f, photoSungColor(accent.copy(alpha = 0.5f)).alpha, 1f / 255f)
    }

    @Test
    fun `PhotoLyricsTheme 的 karaokeHighlight 不得直接等于 accent`() {
        val stage = flatten(src("ui/components/PhotoPortraitStage.kt"))
        assertTrue("找不到 PhotoLyricsTheme 的调色板覆盖行（palette.copy(...)）", paletteCopyLine.containsMatchIn(stage))
        assertTrue("karaokeHighlight 须取 photoSungColor(...)", highlightUsesSungColor(stage))
        // 负自检：旧写法必须被**同一条**判据判负
        val bad = "val lyricsPalette = remember(palette, accent) { palette.copy(primary = accent, karaokeHighlight = accent) }"
        assertTrue("护栏空转：旧写法未命中正则", paletteCopyLine.containsMatchIn(bad))
        assertFalse("负自检失败：旧写法被误判为合规", highlightUsesSungColor(bad))
    }

    @Test
    fun `两处写真歌词接线点都透传 highlightMode`() {
        val np = flatten(src("ui/screens/NowPlayingScreen.kt"))
        assertTrue("横屏写真页须存在", np.contains("private fun PhotoImmersiveScreen("))
        assertTrue("竖屏沉浸歌词须存在", np.contains("private fun PortraitImmersiveLyrics("))
        assertTrue("highlightMode = highlightMode 透传点不足（实际 ${highlightPassCount(np)}，至少 2）",
            highlightPassCount(np) >= 2)
        // 负自检：把透传点全部去掉后同一判据必须判负。
        // ⚠️ 不能只 replaceFirst —— 当前源码有多处（横屏/竖屏/各分支）命中，
        //    去掉一处还剩若干处，判据仍 ≥ 2 就会误报「护栏空转」。
        val mutated = np.replace(Regex("highlightMode\\s*=\\s*highlightMode"), "highlightMode = mode")
        assertEquals("负向样本仍残留透传点", 0, highlightPassCount(mutated))
        assertFalse("护栏空转：去掉透传后仍判正", highlightPassCount(mutated) >= 2)
    }
}
