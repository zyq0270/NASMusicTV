package com.nasmusic.tv.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * K歌 / MTV 手机遥控二维码显隐门禁。
 *
 * 所有者 2026-12-20 裁决：二维码**不得常驻** —— 播放页 5 秒无操作后随控制条一起隐藏
 * （`controlsVisible = false` ⇒ alpha 0），操作遥控器时重新显示；常驻会遮挡画面、影响观感。
 * 本门禁守住二维码 alpha 必须绑定 `controlsVisible`，防止再被改成常驻显示。
 */
class RemoteControlQrVisibilityGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private fun src(rel: String): String =
        File(repoRoot, "app/src/main/java/com/nasmusic/tv/$rel").readText(Charsets.UTF_8)

    /** 二维码块谓词：alpha 绑定 controlsVisible（空闲隐藏、操作显示），不常驻。 */
    private fun qrHiddenWithControls(block: String, labelRes: String): Boolean =
        block.contains("R.string.$labelRes") &&
            block.contains(".alpha(if (controlsVisible) 1f else 0f)")

    @Test
    fun `K歌页遥控二维码随控制条隐藏`() {
        val s = src("ui/components/KaraokePlaybackScreen.kt")
        val block = s.substringAfter("val qr = qrBitmap").substringBefore("// ── 高质量分离中浮层提示")
        assertTrue("K歌二维码块为空（定位串失效）", block.isNotBlank())
        assertTrue("K歌遥控二维码必须随 controlsVisible 隐藏（不得常驻）", qrHiddenWithControls(block, "karaoke_scan_remote"))
        // 负向自证：与正向喂同一份谓词（去掉 alpha 绑定 ⇒ 常驻显示应判负）
        val broken = block.replace(".alpha(if (controlsVisible) 1f else 0f)", "")
        assertFalse("护栏空转：常驻显示的二维码未被检出", qrHiddenWithControls(broken, "karaoke_scan_remote"))
    }

    @Test
    fun `MTV 页遥控二维码随控制条隐藏`() {
        val s = src("ui/components/MvPlaybackScreen.kt")
        val block = s.substringAfter("val qr = qrBitmap").substringBefore("// ── 歌词浮层")
        assertTrue("MTV 二维码块为空（定位串失效）", block.isNotBlank())
        assertTrue("MTV 遥控二维码必须随 controlsVisible 隐藏（不得常驻）", qrHiddenWithControls(block, "mv_scan_remote"))
        val broken = block.replace(".alpha(if (controlsVisible) 1f else 0f)", "")
        assertFalse("护栏空转：常驻显示的二维码未被检出", qrHiddenWithControls(broken, "mv_scan_remote"))
    }
}
