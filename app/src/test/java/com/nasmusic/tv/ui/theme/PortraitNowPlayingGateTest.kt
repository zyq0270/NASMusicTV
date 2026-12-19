package com.nasmusic.tv.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 竖屏播放底栏门禁（FINAL-SPEC §4.4 / §5.5 / §6.6 / §8：PortraitNowPlayingGateTest）。
 */
class PortraitNowPlayingGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private fun src(rel: String): String = File(repoRoot, "app/src/main/java/com/nasmusic/tv/$rel").readText(Charsets.UTF_8)

    @Test
    fun `竖屏播放页不渲染 MiniPlayer 并显示五键底栏`() {
        val root = src("ui/components/AppRoot.kt")
        assertTrue("AppRoot 必须在 NowPlaying 竖屏分支渲染 PortraitNowPlayingBar",
            root.contains("if (currentScreen == Screen.NowPlaying)") && root.contains("PortraitNowPlayingBar("))
        assertTrue("MiniPlayer 只能在非 NowPlaying 页渲染",
            root.contains("if (currentScreen != Screen.NowPlaying && miniPlayerSong != null)"))
        assertTrue("竖屏播放底栏在底部导航之前（上方）", root.indexOf("PortraitNowPlayingBar(") < root.indexOf("PhoneNavBar("))
    }

    @Test
    fun `PortraitNowPlayingBar 五键且高 64dp`() {
        val np = src("ui/screens/NowPlayingScreen.kt")
        assertTrue("缺 PortraitNowPlayingBar 声明", np.contains("fun PortraitNowPlayingBar("))
        val block = np.substringAfter("fun PortraitNowPlayingBar(").substringBefore("\n}\n")
        assertTrue("底栏高度必须 64dp", block.contains("height(64.dp)"))
        val calls = Regex("""PortraitBarButton\(""").findAll(block).count()
        assertTrue("必须正好 5 个按键（当前 $calls）", calls == 5)
        for (icon in listOf("QueueMusic", "SkipPrevious", "PlayArrow", "SkipNext", "Repeat")) {
            assertTrue("底栏缺图标 $icon", block.contains("Icons.Filled.$icon"))
        }
    }

    @Test
    fun `竖屏播放进度条仍在内容底部可见`() {
        val np = src("ui/screens/NowPlayingScreen.kt")
        assertTrue("竖屏进度条组件缺失", np.contains("PortraitThinProgress("))
    }

    @Test
    fun `负向自证 四键底栏必须判负`() {
        val broken = "fun PortraitNowPlayingBar() { PortraitBarButton(); PortraitBarButton(); PortraitBarButton(); PortraitBarButton() }"
        assertFalse("护栏空转：四键样本未被检出", Regex("""PortraitBarButton\(""").findAll(broken).count() == 5)
    }
}
