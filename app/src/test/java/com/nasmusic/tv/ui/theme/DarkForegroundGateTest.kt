package com.nasmusic.tv.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 深色模式前景色门禁（2026-12-19 真机反馈）。
 *
 * 扁平化把主/次按钮改成「透明底 + 文字色」后，`FocusableSurface` 的 `contentColor`
 * 就是文字 / 图标的最终颜色。此时若继续拿「XX 实底上的前景色」当前景
 * （`OnPrimary` / `OnDanger` / `OnWarning`，深色下都是 `#0C1222` 近黑），
 * 透明底 + 近黑字 ⇒ 深色模式看不清。
 *
 * 真机反馈原话：「深色模式下，文字应该是亮色，现在连接服务器的提示窗口中，
 * 确认按钮文字颜色是暗的，看不清楚。其他选中按钮的图标和文字也是暗色的」。
 *
 * 判据：
 * 1. 全 UI 不得出现 `contentColor = …On( Primary | Danger | Warning )` —— 透明底前景
 *    应直接用 `Primary` / `Danger` / `Warning` 本身（深色下是亮色）；
 * 2. `color =` 用 `OnPrimary` 只允许出现在「文字压在 Primary 实底上」的白名单站点（4 处，与原型 `--onpri on --pri` 一致）；
 * 3. 负自检：把一行违规样本喂给同一条正则必须命中。
 */
class DarkForegroundGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private val uiRoot: File get() = File(repoRoot, "app/src/main/java/com/nasmusic/tv/ui")

    private fun stripBlockComments(text: String): String =
        text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")

    private fun codeLines(f: File): List<Pair<Int, String>> =
        stripBlockComments(f.readText(Charsets.UTF_8)).lines().mapIndexed { i, raw ->
            (i + 1) to raw.substringBefore("//")
        }

    private fun uiFiles(): List<File> =
        uiRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }.toList()

    private val onForegroundContentColor = Regex(
        """\bcontents?Color\s*=\s*[^\n]*\bOn(Primary|Danger|Warning)\b"""
    )

    private val onForegroundPaint = Regex(
        """\b(color|tint)\s*=\s*[^\n]*\bOn(Primary|Danger|Warning)\b"""
    )

    /** 文字压在主色实底上的合法站点（相对 `ui/` 路径 → 该文件里 On* 作前景的预期条数） */
    private val onPrimaryOnSolidFill = mapOf(
        "components/AppRoot.kt" to 1,                          // TV 顶栏品牌 ♪ 方块（Primary 底）
        "components/PhoneTopBar.kt" to 1,                       // 竖屏顶栏品牌 ♪ 方块（Primary 底）
        "screens/HomeScreen.kt" to 1,                           // 首页（旧）品牌方块
        "components/playlist/UnifiedPlaylistCard.kt" to 1,      // 歌单卡数量角标（Primary 0.95 底）
        "screens/library/browse/BrowseComponents.kt" to 1,      // 封面角标 CoverCountBadge（Primary 0.95 底）
        "screens/ServerConnectScreen.kt" to 1,                  // 连接页服务器图标（72dp Primary 底）
        "screens/SettingsScreen.kt" to 1,                        // 设置侧栏头部齿轮（32dp Primary 底）
        "screens/settings/SettingsSectionList.kt" to 1,          // 设置侧栏头部齿轮（竖屏分支）
    )

    /** 主色实底上的图标 / 文字：不得用 TextPrimary / TextSecondary（深色下 #E8EDF5 压 #2DD4BF ≈ 1.5:1） */
    @Test
    fun `主色实底上的图标与文字须用 OnPrimary`() {
        for (rel in listOf(
            "components/AppRoot.kt",
            "components/PhoneTopBar.kt",
            "screens/HomeScreen.kt",
            "screens/ServerConnectScreen.kt",
            "screens/SettingsScreen.kt",
            "screens/settings/SettingsSectionList.kt",
        )) {
            val text = File(uiRoot, rel).readText(Charsets.UTF_8)
            assertTrue("$rel 主色实底上的 ♪/图标须用 OnPrimary（不是 TextPrimary）", text.contains("OnPrimary"))
        }
    }

    @Test
    fun `透明底按钮不得用 On 系列作前景色`() {
        val hits = mutableListOf<String>()
        for (f in uiFiles()) {
            val rel = f.relativeTo(uiRoot).path.replace('\\', '/')
            if (rel == "theme/Theme.kt") continue
            for ((lineNo, code) in codeLines(f)) {
                if (onForegroundContentColor.containsMatchIn(code)) {
                    hits += "ui/$rel:$lineNo ${code.trim().take(120)}"
                }
            }
        }
        assertTrue(
            "深色模式下这些按钮的前景是近黑色（On* 是实底上的前景色，不能当透明底文字色）：\n" +
                hits.take(20).joinToString("\n"),
            hits.isEmpty(),
        )
    }

    @Test
    fun `On 系列作颜色只允许压在 Primary 实底的站点`() {
        val counts = mutableMapOf<String, Int>()
        for (f in uiFiles()) {
            val rel = f.relativeTo(uiRoot).path.replace('\\', '/')
            if (rel == "theme/Theme.kt") continue
            for ((_, code) in codeLines(f)) {
                if (onForegroundPaint.containsMatchIn(code)) {
                    counts[rel] = (counts[rel] ?: 0) + 1
                }
            }
        }
        assertTrue("On* 前景站点与白名单不符：实际 $counts 期望 $onPrimaryOnSolidFill", counts == onPrimaryOnSolidFill)
        // 白名单站点必须真的有 Primary 实底托着（否则就是透明底黑字）
        for (rel in onPrimaryOnSolidFill.keys) {
            val text = File(uiRoot, rel).readText(Charsets.UTF_8)
            assertTrue("$rel 缺 Primary 实底 → OnPrimary 前景不成立", text.contains("NasMusicColors.Primary"))
        }
    }

    @Test
    fun `连接页断开与删除备份按钮用亮色前景`() {
        val server = File(uiRoot, "screens/ServerConnectScreen.kt").readText(Charsets.UTF_8)
        assertTrue("连接页断开按钮须用 Danger 作前景", server.contains("contentColor = NasMusicColors.Danger,"))
        val settings = File(uiRoot, "screens/SettingsScreen.kt").readText(Charsets.UTF_8)
        assertTrue("删除备份确认按钮须用 Warning 作前景", settings.contains("color = NasMusicColors.Warning,"))
    }

    @Test
    fun `负自检 违规样本必须被命中`() {
        val bad = "FocusableSurface(onClick = {}, contentColor = NasMusicColors.OnDanger) {}"
        assertTrue("护栏空转：违规样本未命中", onForegroundContentColor.containsMatchIn(bad))
        val ok = "FocusableSurface(onClick = {}, contentColor = NasMusicColors.TextPrimary) {}"
        assertFalse("误报：正常样本被命中", onForegroundContentColor.containsMatchIn(ok))
        val ok2 = "Text(color = NasMusicColors.OnPrimary)"
        assertTrue(onForegroundPaint.containsMatchIn(ok2))
    }
}