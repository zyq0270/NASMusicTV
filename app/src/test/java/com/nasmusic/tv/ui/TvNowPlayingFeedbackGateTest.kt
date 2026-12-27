package com.nasmusic.tv.ui

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 电视实测反馈门禁（2026-12-19，v2.40.3 同版本内修复）。
 *
 * 1. T2 pill（频谱 / K歌 / MTV）焦点外框偏下 —— FocusableSurface 内层 Box 默认 TopStart，
 *    未填满高度的 Row 贴在顶边 ⇒ 文字/图标不垂直居中。修法：Row `fillMaxHeight()`。
 * 2. 封面焦点框右侧/下侧多出一块 —— 旧外框 = 300+40dp（内层 Box 又被 TopStart 摆到左上）
 *    ⇒ 环画在 340 框上、比 300 封面大一圈。修法：外框 = 300dp（与封面同尺寸），环向内 3dp。
 * 3. 沉浸页背景虚化在电视（API 22）无效 —— `Modifier.blur` 在 API < 31 是 no-op。
 *    修法：API < 31 走 `rememberBlurredCoverBitmap`（小图解码 + 软件盒式模糊）。
 */
class TvNowPlayingFeedbackGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    /** 剥注释后再扫描（审查 M14）。 */
    private fun src(rel: String): String =
        SourceText.stripComments(File(repoRoot, "app/src/main/java/com/nasmusic/tv/$rel").readText(Charsets.UTF_8))
            .replace(Regex("\\s+"), " ")

    private fun region(source: String, start: String, end: String): String {
        val from = source.indexOf(start)
        assertTrue("找不到起始签名：$start", from >= 0)
        val to = source.indexOf(end, from + start.length)
        assertTrue("找不到结束签名：$end", to > from)
        return source.substring(from, to)
    }

    @Test
    fun `T2 pill 内容必须垂直居中于 44dp 胶囊`() {
        val np = src("ui/screens/NowPlayingScreen.kt")
        val pill = region(np, "private fun ModePill(", "private fun SleepTimerPickerDialog(")
        assertTrue("ModePill 的 Row 须 fillMaxHeight 才能在 44dp 框内垂直居中",
            pill.contains("Modifier.fillMaxHeight().padding(horizontal = FlatSpace.s4)"))
        assertTrue("Row 须 verticalAlignment CenterVertically",
            pill.contains("verticalAlignment = Alignment.CenterVertically"))
        val hasPillCenter = { src: String -> src.contains("Modifier.fillMaxHeight().padding(horizontal = FlatSpace.s4)") }
        assertTrue("判据须命中当前源码", hasPillCenter(pill))
        assertFalse("负自检：去掉 fillMaxHeight 后同一判据必须判负", hasPillCenter(pill.replace("fillMaxHeight()", "")))
    }

    @Test
    fun `封面焦点框与封面同尺寸正好圈住`() {
        val np = src("ui/screens/NowPlayingScreen.kt")
        assertFalse("外框不得再是 300+40dp（焦点环会比封面大一圈）",
            np.contains(".size(300.dp + 40.dp)"))
        // ⚠️ src() 先剥注释，起始签名必须是剥后仍在的代码：onClick = onToggleImmersive
        val cover = region(np, "onClick = onToggleImmersive,", "Spacer(modifier = Modifier.height(12.dp))")
        assertTrue("可聚焦外框须与封面同尺寸 300dp",
            cover.contains("modifier = Modifier.size(300.dp),"))
        assertTrue("内层容器须 fillMaxSize 铺满外框（不再用 Center 居中造成偏移）",
            cover.contains("Box(modifier = Modifier.fillMaxSize())"))
        val hasCover300 = { src: String -> src.contains("modifier = Modifier.size(300.dp),") }
        val mutatedCover = cover.replace("Modifier.size(300.dp)", "Modifier.size(300.dp + 40.dp)")
        assertTrue("判据须命中当前源码", hasCover300(cover))
        assertFalse("负自检：塞回 300+40 后同一判据必须判负", hasCover300(mutatedCover))
    }

    @Test
    fun `顶栏播放胶囊的歌曲名须做总长限制`() {
        val root = src("ui/components/AppRoot.kt")
        val hasCapsuleTruncation = { src: String -> src.contains("shortTitleForCapsule(it)") }
        assertTrue("胶囊文本须走 shortTitleForCapsule 截断（超过 6 字取前 6 + 省略号）",
            hasCapsuleTruncation(root))
        assertFalse("负自检：去掉截断调用后同一判据必须判负",
            hasCapsuleTruncation(root.replace("shortTitleForCapsule(it)", "")))
    }

    @Test
    fun `沉浸页背景在 API 小于31 走软件模糊回退`() {
        val vinyl = src("ui/components/VinylCover.kt")
        val backdrop = region(vinyl, "fun ImmersiveCoverBackdrop(", "internal fun rememberImmersiveBackdropData(")
        assertTrue("region 不得把后面的采样 Composable 包进来", !backdrop.contains("rememberImmersiveBackdropData("))
        assertTrue("须按 SDK 版本分支（API 31+ 才可用 Modifier.blur）",
            backdrop.contains("Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S"))
        val hasSoftBlurFallback = { src: String -> src.contains("rememberBlurredCoverBitmap(") }
        assertTrue("API < 31 须走软件模糊位图回退", hasSoftBlurFallback(backdrop))
        assertFalse("负自检：删掉回退调用后同一判据必须判负",
            hasSoftBlurFallback(backdrop.replace("rememberBlurredCoverBitmap(", "")))
        val blurFile = File(repoRoot, "app/src/main/java/com/nasmusic/tv/ui/components/CoverBackdropBlur.kt")
        assertTrue("软件模糊纯函数文件须存在", blurFile.isFile)
        assertTrue("须用 Coil 解码小图后做盒式模糊",
            src("ui/components/CoverBackdropBlurImage.kt").contains("CoverBackdropBlur.boxBlurArgb("))
    }
}