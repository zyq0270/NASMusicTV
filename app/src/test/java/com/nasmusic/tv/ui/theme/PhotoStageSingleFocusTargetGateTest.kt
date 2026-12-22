package com.nasmusic.tv.ui.theme

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 沉浸写真舞台**单一焦点目标**门禁（2026-12-22 电视真机反馈）。
 *
 * 现象：电视上沉浸页切到写真档（PHOTO）后，遥控器上下键再也切不回封面 / 黑胶；
 * 手机端正常（手指上下滑）。
 *
 * 根因：`PhotoPortraitStage` 的舞台 Modifier 链写了 `.focusable()` **又**接了 `.clickable(...)`。
 * Compose 1.6 的 `clickable` 在**非触控模式**（电视 / 遥控器）自带一个焦点目标
 * （`focusableInNonTouchMode`）与 KeyInput；`focusRequester` 取链上**第一个**焦点目标
 * （就是那个显式 `.focusable()`），而挂在 `clickable` 之后的 `onPreviewKeyEvent` 属于
 * `clickable` 的焦点目标 ⇒ 电视上方向键到不了舞台（落到焦点移动上）；手机上触控模式
 * `clickable` 不建焦点目标，只剩 `.focusable()` 一个 ⇒ 一直能滑、掩盖了问题。
 *
 * 判据：舞台文件（剥掉注释后）**不得出现 `.focusable(`**，且 `.clickable(` →
 * `.onPreviewKeyEvent` 都在（与 `VinylCoverStage` 一致：单一焦点目标）。
 */
class PhotoStageSingleFocusTargetGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private fun src(relativePath: String): String =
        SourceText.stripComments(
            File(repoRoot, "app/src/main/java/com/nasmusic/tv/$relativePath").readText(Charsets.UTF_8)
        )

    private fun flatten(text: String): String = text.replace(Regex("\\s+"), " ")

    private fun singleFocusTargetChain(source: String): Boolean {
        val flat = flatten(source)
        return flat.contains(".clickable(") &&
            flat.contains(".onPreviewKeyEvent {") &&
            !flat.contains(".focusable(")
    }

    @Test
    fun `写真舞台只保留 clickable 一个焦点目标`() {
        val photo = src("ui/components/PhotoPortraitStage.kt")
        assertTrue("写真舞台必须是 clickable+onPreviewKeyEvent 且无显式 focusable()", singleFocusTargetChain(photo))

        // 负自检：在 clickable 前塞回 .focusable() 后同一判据必须判负
        val sabotaged = photo.replaceFirst(".clickable(", ".focusable().clickable(")
        assertTrue("负面样本未构造成功", sabotaged != photo)
        assertFalse("护栏空转：双焦点目标写法仍判正", singleFocusTargetChain(sabotaged))
    }

    @Test
    fun `黑胶封面舞台同口径且写真舞台的按键处理仍在`() {
        val vinyl = src("ui/components/VinylCover.kt")
        assertTrue("VinylCoverStage 亦须单一焦点目标", singleFocusTargetChain(vinyl))

        val photo = flatten(src("ui/components/PhotoPortraitStage.kt"))
        assertTrue("方向键上 → previous", photo.contains("Key.DirectionUp -> { onSwitchStyle(currentStyle.previous())"))
        assertTrue("方向键下 → next", photo.contains("Key.DirectionDown -> { onSwitchStyle(currentStyle.next())"))
    }
}