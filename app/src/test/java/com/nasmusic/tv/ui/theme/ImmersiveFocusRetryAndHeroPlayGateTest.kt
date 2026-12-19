package com.nasmusic.tv.ui.theme

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 沉浸舞台焦点重试 + 首页 Hero 播放门禁（2026-12-19 真机反馈）。
 *
 * 问题一：持久化恢复为 PHOTO 档后首次进入沉浸页，D-Pad 上下键无法切回 COVER/VINYL。
 * 根因是舞台只在 `LaunchedEffect(Unit)` 里请求一次焦点（首帧节点未 attach，异常被吞）。
 * 判据：`PhotoPortraitStage` / `VinylCoverStage` 都经 [RequestFocusOnLaunchWithRetry]
 * 逐帧重试直到真的拿到焦点（`onFocusChanged` 驱动 `isFocused`），并且不再自己调一次
 * `requestFocus()` 就完事。
 *
 * 问题二：首页 Hero 的播放按钮应「进播放页并开播」（不替换队列、不把正在播的暂停掉）；
 * 队列按钮已从 Hero 块移除。
 */
class ImmersiveFocusRetryAndHeroPlayGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private fun src(relativePath: String): String =
        SourceText.stripComments(File(repoRoot, "app/src/main/java/com/nasmusic/tv/$relativePath").readText(Charsets.UTF_8))

    private fun flatten(text: String): String = text.replace(Regex("\\s+"), " ")

    /** 重试体必须：逐帧重试、以 isFocused 作为终止条件、捕获异常后等一帧再试。 */
    private fun retryLoopIsBoundedByFocus(source: String): Boolean {
        val flat = flatten(source)
        return flat.contains("while (attempt < maxAttempts && !focused())") &&
            flat.contains("focusRequester.requestFocus()") &&
            flat.contains("withFrameNanos") &&
            flat.contains("rememberUpdatedState(isFocused)")
    }

    private fun stageRetriesFocus(source: String, isFocusedExpr: String): Boolean {
        val flat = flatten(source)
        return flat.contains("RequestFocusOnLaunchWithRetry(") &&
            flat.contains(isFocusedExpr) &&
            flat.contains(".onFocusChanged { stageFocused = it.isFocused }")
    }

    @Test
    fun `共享焦点重试助手逐帧重试并以已聚焦作为终止条件`() {
        val helper = src("ui/components/FocusRetry.kt")
        assertTrue("焦点重试助手形态不符", retryLoopIsBoundedByFocus(helper))
        // 负自检：去掉终止条件（无限重试/抢焦点）后同一判据必须判负
        val sabotaged = helper.replace("!focused()", "true")
        assertFalse("护栏空转：无终止条件的重试仍判正", retryLoopIsBoundedByFocus(sabotaged))
    }

    @Test
    fun `写真舞台与黑胶封面舞台都走焦点重试`() {
        val photo = src("ui/components/PhotoPortraitStage.kt")
        val vinyl = src("ui/components/VinylCover.kt")
        assertTrue("PhotoPortraitStage 须用焦点重试", stageRetriesFocus(photo, "isFocused = { stageFocused }"))
        assertFalse("PhotoPortraitStage 不得保留一次性 requestFocus()", photo.contains("focusRequester.requestFocus()"))
        assertTrue("VinylCoverStage 须用焦点重试（随 requestFocusOnLaunch）",
            stageRetriesFocus(vinyl, "enabled = requestFocusOnLaunch,"))
        assertFalse("VinylCoverStage 不得保留一次性 requestFocus()", vinyl.contains("activeFocusRequester.requestFocus()"))
    }

    /** ensurePlaying 的正文判据：不是 playPause 切换；暂停态 resume；空 URL / 未激活重新解析起播。 */
    private fun ensurePlayingBodyOk(source: String): Boolean {
        val vm = flatten(source)
        val body = vm.substringAfter("fun ensurePlaying() {").substringBefore("fun pause()", "")
        return body.isNotEmpty() &&
            !body.contains("playerManager.playPause()") &&
            body.contains("playerManager.wantsToPlay.value") &&
            body.contains("playerManager.resume()") &&
            body.contains("resolveAndPlayCurrentSong(song)") &&
            body.contains("playerManager.isPlayerInactive()")
    }

    @Test
    fun `Hero 播放经 ensurePlaying 不替换队列也不误暂停`() {
        val branch = flatten(src("ui/components/branches/HomeBranch.kt"))
        val ensureAt = branch.indexOf("viewModel.playerVM.ensurePlaying()")
        val navAt = branch.indexOf("viewModel.navVM.navigateTo(Screen.NowPlaying)", ensureAt + 1)
        assertTrue("HomeBranch 的 Hero 播放须先 ensurePlaying", ensureAt >= 0)
        assertTrue("HomeBranch 的 Hero 播放须在 ensurePlaying 之后进入播放页", navAt > ensureAt)

        val home = flatten(src("ui/screens/HomeScreen.kt"))
        assertTrue("Hero onPlay 须分派到 onPlayCurrent",
            home.contains("if (currentSong != null) onPlayCurrent() else onNavigateToNowPlaying()"))

        val vm = src("ui/viewmodel/PlayerViewModel.kt")
        assertTrue("ensurePlaying 正文不符", ensurePlayingBodyOk(vm))
        // 负自检：把 ensurePlaying 换成暂停切换（playPause）后同一判据必须判负
        val sabotaged = vm.replace("fun ensurePlaying() {", "fun ensurePlaying() { playerManager.playPause()")
        assertFalse("护栏空转：playPause 切换写法仍判正", ensurePlayingBodyOk(sabotaged))
    }
}
