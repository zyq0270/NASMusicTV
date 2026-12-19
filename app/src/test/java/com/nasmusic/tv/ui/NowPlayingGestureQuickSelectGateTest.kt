package com.nasmusic.tv.ui

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 横屏歌词手势 + 竖屏快选拨盘门禁（2026-12-19 真机反馈）。
 *
 * 1. 手机横屏歌词：与竖屏一致，长按才 seek，直接滑动只浏览 ⇒ 横屏 LyricsView 必须
 *    `longPressSeekEnabled = true`；
 * 2. 手机竖屏播放页底栏首键：点击打开队列半圆快选拨盘，不再跳队列页；拨盘状态由
 *    AppRoot 持有（QueueDialState），横屏/竖屏两处按钮共用。
 */
class NowPlayingGestureQuickSelectGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private fun src(rel: String): String =
        SourceText.stripComments(File(repoRoot, "app/src/main/java/com/nasmusic/tv/$rel").readText(Charsets.UTF_8))

    private fun flatten(text: String): String = text.replace(Regex("\\s+"), " ")

    /** 横屏普通/沉浸歌词调用是否开启了长按 seek。 */
    private fun landscapeLyricsLongPress(np: String): Boolean {
        val flat = flatten(np)
        val call = flat.substringAfter("onSeekToLine = onSeek,").substringBefore("fadeMaskColor = if (isImmersiveMode)")
        return call.isNotEmpty() && call.contains("longPressSeekEnabled = true")
    }

    /** 竖屏底栏首键是否走拨盘状态而非跳队列页。 */
    private fun portraitBarOpensDial(root: String): Boolean {
        val flat = flatten(root)
        val call = flat.substringAfter("PortraitNowPlayingBar(").substringBefore("onPrev =")
        return call.contains("queueDialState.open(") && !call.contains("navigateTo(Screen.Queue)")
    }

    @Test
    fun `横屏歌词必须开启长按 seek`() {
        val np = src("ui/screens/NowPlayingScreen.kt")
        assertTrue("横屏 LyricsView 未开启 longPressSeekEnabled", landscapeLyricsLongPress(np))
        // 负自检：去掉该参数后同一判据必须判负
        val sabotaged = np.replace("longPressSeekEnabled = true,", "")
        assertFalse("护栏空转：去掉 longPressSeekEnabled 后仍判正", landscapeLyricsLongPress(sabotaged))
    }

    @Test
    fun `竖屏播放底栏首键打开队列快选拨盘而非跳队列页`() {
        val root = src("ui/components/AppRoot.kt")
        val branch = src("ui/components/branches/NowPlayingBranch.kt")
        val np = src("ui/screens/NowPlayingScreen.kt")

        assertTrue("AppRoot 竖屏底栏首键须打开共享拨盘", portraitBarOpensDial(root))
        assertTrue("AppRoot 须持有 QueueDialState", flatten(root).contains("val queueDialState = remember { QueueDialState() }"))
        assertTrue("NowPlayingBranch 须接收共享 queueDialState",
            flatten(branch).contains("queueDialState: QueueDialState"))
        assertTrue("NowPlayingBranch 拨盘须读共享状态",
            flatten(branch).contains("queueDialState.visible && playerState.queue.isNotEmpty()"))
        assertTrue("PortraitNowPlayingBar 首键须走 onQuickSelect",
            flatten(np).contains("onQuickSelect: () -> Unit") && flatten(np).contains("onClick = onQuickSelect"))

        // 负自检：把竖屏底栏改回跳队列页后同一判据必须判负
        val sabotaged = root.replace(
            "onQuickSelect = { queueDialState.open(viewModel.playerVM.playerState.value.currentIndex) }",
            "onQueue = { viewModel.navVM.navigateTo(Screen.Queue) }",
        )
        assertFalse("护栏空转：跳队列页写法仍判正", portraitBarOpensDial(sabotaged))
    }
}
