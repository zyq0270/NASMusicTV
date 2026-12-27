package com.nasmusic.tv.ui.theme

import androidx.compose.ui.graphics.Color
import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * 写真档「逐字歌词被逐行」修复门禁（2026-12-19 真机反馈，2026-12-27 按对比度自适应方案重写契约）。
 *
 * 旧 P0 调色板覆盖已删，现由 [LyricResolution] 直接给 5 个角色色。
 *
 * 判据：
 * 1. 默认设计对已唱色 `photoSungColor(PhotoAccent)` 与 `PhotoAccent` 对比度 ≥ 3:1 且 ≠；
 * 2. `PhotoLyricsTheme` 消费 `LyricResolution`（函数区间含 `resolution.colors.`、不含 `palette.copy(` 与
 *    `LocalNasPalette provides`）；
 * 3. resolver 输出的 `current` / `sung` 满足 `≠` 且对比度 ≥ 3.0（含黑/白背景）；
 * 4. 两处写真歌词接线点透传 `highlightMode = highlightMode`（计数 ≥ 2）。
 */
@RunWith(RobolectricTestRunner::class)
class PhotoLyricsWordGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private fun src(rel: String): String =
        SourceText.stripComments(File(repoRoot, "app/src/main/java/com/nasmusic/tv/$rel").readText(Charsets.UTF_8))

    private fun flatten(text: String): String = text.replace(Regex("\\s+"), " ")

    /** 判据：highlightMode 透传点数量是否 ≥ 2（正/负自检共用）。 */
    private fun highlightPassCount(source: String): Int =
        Regex("highlightMode\\s*=\\s*highlightMode").findAll(source).count()

    private fun safeRegion(s: String, a: String, b: String): String {
        val i = s.indexOf(a)
        if (i < 0) return ""
        val j = s.indexOf(b, i + a.length)
        return if (j > i) s.substring(i, j) else ""
    }

    private fun photoThemeConsumesResolution(flat: String): Boolean {
        val body = safeRegion(flat, "fun PhotoLyricsTheme(", "fun PhotoPortraitStage(")
        val params = safeRegion(flat, "fun PhotoLyricsTheme(", "content:")
        return params.contains("resolution: LyricResolution") &&
            body.contains("resolution.colors.") &&
            !body.contains("palette.copy(") &&
            !body.contains("LocalNasPalette provides")
    }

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
        val oldSung = Color(
            red = accent.red + (1f - accent.red) * 0.45f,
            green = accent.green + (1f - accent.green) * 0.45f,
            blue = accent.blue + (1f - accent.blue) * 0.45f,
            alpha = accent.alpha,
        )
        assertFalse("护栏空转：旧提亮色对比度也应 < 3", contrastRatio(accent, oldSung) >= 3f)
        assertEquals(0.5f, photoSungColor(accent.copy(alpha = 0.5f)).alpha, 1f / 255f)
    }

    @Test
    fun `PhotoLyricsTheme 消费 LyricResolution 且无调色板覆盖`() {
        val flatStage = flatten(src("ui/components/PhotoPortraitStage.kt"))
        assertTrue("PhotoLyricsTheme 契约不满足", photoThemeConsumesResolution(flatStage))

        // 负自检：在 PhotoLyricsTheme 函数区间内塞回旧的调色板覆盖写法必须判负
        val badSnippet = "val lyricsPalette = remember(palette, accent) { palette.copy(primary = accent, karaokeHighlight = accent) }"
        val mutatedClean = flatStage.replace(
            "CompositionLocalProvider(LocalLyricsTheme provides theme)",
            "$badSnippet; CompositionLocalProvider(LocalLyricsTheme provides theme)",
        )
        assertTrue("负自检样本应确实发生替换", mutatedClean != flatStage)
        assertFalse("护栏空转：旧调色板覆盖未被检出", photoThemeConsumesResolution(mutatedClean))

        // 运行时契约：黑底 PHOTO 解析结果可辨 ≥ 3 且 ≠；黑白两底均 current != sung
        val blackR = LyricsColorResolver.resolveWithScrim(
            BackgroundStats.singleColor(Color.Black, null),
            NasPalettes.Dark,
            LyricsPageKind.PHOTO,
        )
        assertNotEquals(blackR.colors.current, blackR.colors.sung)
        assertTrue(contrastRatio(blackR.colors.current, blackR.colors.sung) >= 3.0f)
        for (bg in listOf(Color.Black, Color.White)) {
            val r = LyricsColorResolver.resolveWithScrim(
                BackgroundStats.singleColor(bg, null),
                NasPalettes.Dark,
                LyricsPageKind.PHOTO,
            )
            assertNotEquals("bg=$bg 时 current 与 sung 不得同色", r.colors.current, r.colors.sung)
        }
    }

    @Test
    fun `两处写真歌词接线点都透传 highlightMode`() {
        val np = flatten(src("ui/screens/NowPlayingScreen.kt"))
        assertTrue("横屏写真页须存在", np.contains("private fun PhotoImmersiveScreen("))
        assertTrue("竖屏沉浸歌词须存在", np.contains("private fun PortraitImmersiveLyrics("))
        assertTrue("highlightMode = highlightMode 透传点不足（实际 ${highlightPassCount(np)}，至少 2）",
            highlightPassCount(np) >= 2)
        val mutated = np.replace(Regex("highlightMode\\s*=\\s*highlightMode"), "highlightMode = mode")
        assertEquals("负向样本仍残留透传点", 0, highlightPassCount(mutated))
        assertFalse("护栏空转：去掉透传后仍判正", highlightPassCount(mutated) >= 2)
    }
}
