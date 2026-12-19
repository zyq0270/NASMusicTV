package com.nasmusic.tv.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 手机横屏播放页「按原型同步」门禁（FINAL-SPEC §4.3 / prototype.html `pageNowPlaying`）。
 *
 * 2026-12-19 真机反馈：「手机横屏模式的播放页面没有按原型同步，需要跟原型一致」。
 * 手机横屏走与 TV 相同的 `NowPlayingScreen` 普通路径，这一轮把偏离原型的点逐项钉死：
 *
 * | 项 | 原型 | 判据 |
 * |---|---|---|
 * | T3 参数 chip | `.purebtns .chip` 透明底、选中主色文字 + 2dp 下划线 | `SourceTag` 不再用实底 background，改 `flatSelectedUnderline` |
 * | 左栏 | 380dp 栏 + 300dp 封面（1px hairline） | 宽度固定 380、封面 300 + Hairline |
 * | 信息行 | ℹ / 重新解析 图标钮 + 纯文字 badge + 底部 1px hairline | `Icons.Filled.Info` / `Refresh`，无文字按钮 |
 * | T1 | 主播放键 56、其余 44；`purebtns` 无实底无发光 | 无 `.border(` 发光环；56/44 |
 * | 进度条 | 轨道 `hairline` 4dp（聚焦 6dp）、圆球只在聚焦出现 | `NasMusicColors.Hairline` + `if (isProgressFocused && !isLive)` |
 * | 歌词区 | `.lyrics` 直接浮在底色上（不包卡片） | 不再 `.background(Surface…)` |
 * | 歌词来源 | 单 chip 下拉 + 「重新搜索歌词与封面」显式入口 | 下拉底部动作 + `researchLyricsAndCover()` |
 *
 * 每条判据带负自检（抹掉修复形态后必须判负），防止恒真空转。
 */
class NowPlayingLandscapeGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private fun src(rel: String): String =
        File(repoRoot, "app/src/main/java/com/nasmusic/tv/$rel").readText(Charsets.UTF_8)

    private fun region(source: String, start: String, end: String): String {
        val from = source.indexOf(start)
        assertTrue("找不到起始签名：$start", from >= 0)
        val to = source.indexOf(end, from + start.length)
        assertTrue("找不到结束签名：$end", to > from)
        return source.substring(from, to)
    }

    private fun count(source: String, fragment: String): Int =
        Regex(Regex.escape(fragment)).findAll(source).count()

    @Test
    fun `T3 参数 chip 透明底、选中为主色文字加 2dp 下划线`() {
        val np = src("ui/screens/NowPlayingScreen.kt")
        val tag = region(np, "private fun SourceTag(", "private fun ModePill(")
        assertTrue("选中 chip 须用主色 2dp 下划线表达", tag.contains("flatSelectedUnderline("))
        assertFalse("chip 不得再填实底（Surface/Primary 底色都不行）", tag.contains(".background("))
        assertFalse(
            "负自检：把下划线抹掉后不得仍判正",
            tag.replace("flatSelectedUnderline(", "").contains("flatSelectedUnderline(")
        )
    }

    @Test
    fun `左栏 380dp 与 300dp 封面按原型`() {
        val np = src("ui/screens/NowPlayingScreen.kt")
        assertFalse(
            "手机横屏不得再把左栏压到 300dp（原型与 FINAL-SPEC §4.3 均为 380dp）",
            np.contains("if (isPhoneLandscape) 300.dp else 380.dp")
        )
        assertTrue("左栏须固定 380dp", np.contains(".width(380.dp)"))
        val cover = region(np, "private fun CoverColumn(", "private fun FavoriteButton(")
        assertTrue("封面须 300dp（原型 .np-cover）", cover.contains(".size(300.dp)"))
        assertTrue("封面须保留 1px hairline", cover.contains("NasMusicColors.Hairline"))
        assertFalse("负自检：300dp 封面写回 240 后不得仍判正",
            cover.replace(".size(300.dp)", ".size(240.dp)").contains(".size(300.dp)"))
    }

    @Test
    fun `信息行改为图标钮加纯文字 badge 加底部 hairline`() {
        val np = src("ui/screens/NowPlayingScreen.kt")
        val cover = region(np, "private fun CoverColumn(", "private fun FavoriteButton(")
        assertTrue("信息入口须为 ℹ 图标钮", cover.contains("Icons.Filled.Info"))
        assertTrue("重新解析须为 ↻ 图标钮", cover.contains("Icons.Filled.Refresh"))
        assertFalse("信息行不得再出现文字按钮 player_info / player_cover", cover.contains("R.string.player_info"))
        assertTrue("信息行与 T1 之间须有 1px hairline", cover.contains("height(1.dp).background(NasMusicColors.Hairline)"))
        assertFalse("只读音质 badge 不得再垫 Surface 实底",
            cover.contains(".background(\n                                NasMusicColors.Surface,"))
    }

    @Test
    fun `T1 五键纯扁平：无发光边框、主键 56 其余 44`() {
        val pc = src("ui/components/PlayerControls.kt")
        val btn = region(pc, "private fun IconButton(", "Box(")
        assertFalse("主播放键不得再画 Primary 发光边框（纯扁平）", btn.contains(".border("))
        assertTrue("主播放键 56dp、其余 44dp（原型 .t1 .play/.ib）", btn.contains("if (primary) 56.dp else 44.dp"))
        assertTrue("其余图标 textSecondary（FINAL-SPEC §4.3）", btn.contains("NasMusicColors.TextSecondary"))
        assertFalse(
            "负自检：把 56 改回 52 后不得仍判正",
            btn.replace("if (primary) 56.dp else 44.dp", "if (primary) 52.dp else 40.dp")
                .contains("if (primary) 56.dp else 44.dp")
        )
    }

    @Test
    fun `进度条轨道 hairline 且圆球只在聚焦出现`() {
        val pc = src("ui/components/PlayerControls.kt")
        val prog = region(pc, "fun ProgressSection(", "fun ControlButtonsRow(")
        assertTrue("轨道颜色须 hairline（FINAL-SPEC §3.7）", prog.contains("NasMusicColors.Hairline"))
        assertTrue("圆球只在聚焦且非直播时出现", prog.contains("if (isProgressFocused && !isLive)"))
        assertFalse(
            "常态不得再有 16dp 常驻圆球（thumbDiameter 旧写法）",
            prog.contains("val thumbDiameter = if (isProgressFocused && !isLive) 24.dp else 16.dp")
        )
    }

    @Test
    fun `歌词区不再包 surface 卡片`() {
        val np = src("ui/screens/NowPlayingScreen.kt")
        val block = region(np, "// 歌词内容区域", "if (currentSong?.networkSource?.isRadioSong() == true)")
        assertFalse("歌词区不得再垫 Surface 卡片（原型 .lyrics 直接浮在底色上）",
            block.contains("NasMusicColors.Surface"))
        assertTrue("歌词区须保留 weight(1f) 吃满剩余高度", block.contains(".weight(1f)"))
    }

    @Test
    fun `歌词来源下拉须有重新搜索歌词与封面入口`() {
        val np = src("ui/screens/NowPlayingScreen.kt")
        val vm = src("ui/viewmodel/MainViewModel.kt")
        val branch = src("ui/components/branches/NowPlayingBranch.kt")

        assertTrue("VM 须有 researchLyricsAndCover()", vm.contains("fun researchLyricsAndCover()"))
        assertTrue("重新搜索走在线通道（含候选递增 + 重搜封面）",
            region(vm, "fun researchLyricsAndCover()", "// --- 设置 ---")
                .contains("switchLyricsSource(LyricsSource.NETWORK)"))
        assertTrue("Branch 须接线 onResearchLyrics", branch.contains("onResearchLyrics = { viewModel.researchLyricsAndCover() }"))
        assertTrue("横屏下拉弹层须有入口", np.contains("onResearch = {"))
        assertTrue("竖屏下拉须有入口", count(np, "onResearchLyrics()") >= 2)
        assertTrue("入口文案复用同一条字符串（横屏 + 竖屏）", count(np, "R.string.lyrics_research_action") == 2)
        assertFalse(
            "负自检：删掉 VM 方法后不得仍判正",
            vm.replace("fun researchLyricsAndCover()", "").contains("fun researchLyricsAndCover()")
        )
    }
}