package com.nasmusic.tv.ui.theme

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 竖屏首页 Hero 播放/队列按钮「只留图标」门禁（2026-12-19 真机反馈）。
 *
 * 真机反馈原话：「手机竖屏模式下，首页上方的显示的当前播放内容块中，播放和播放队列按钮，
 * 应该把文字去掉，文字折叠换行了，只保留图标，其他模式可以不用改」。
 *
 * 判据：
 * 1. `HomeHeroSection` 里按 `PhonePortrait` 分支：竖屏走 `HeroIconAction(`（图标 + contentDescription，无文字）；
 * 2. 非竖屏分支保持原样（图标 + 文字，`R.string.player_play` / `R.string.nav_queue` 的 Text 仍在）；
 * 3. 图标按钮触摸目标按 §2.7 用 `portraitTouchTarget(...)`；
 * 4. 分支谓词必须是 `PhonePortrait`（B1 硬规则：TV / 手机横屏不受影响）；
 * 5. 负自检：删掉竖屏分支后判据必须判负。
 */
class PortraitHeroIconGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    /** 剥注释后再扫描（审查 M14）。 */
    private val home: String =
        SourceText.stripComments(File(repoRoot, "app/src/main/java/com/nasmusic/tv/ui/screens/HomeScreen.kt").readText(Charsets.UTF_8))

    private fun flatten(text: String): String = text.replace(Regex("\\s+"), " ")

    /** 竖屏分支的存在判据：Hero 区按 PhonePortrait 走图标按钮。 */
    private fun hasPortraitIconBranch(source: String): Boolean {
        val flat = flatten(source)
        return flat.contains("LocalUiMode.current == UiMode.PhonePortrait") &&
            flat.contains("HeroIconAction(") &&
            flat.contains("if (isPhonePortrait)")
    }

    @Test
    fun `竖屏 Hero 播放与队列按钮只留图标`() {
        val flat = flatten(home)
        assertTrue("HomeHeroSection 须按 PhonePortrait 分支", hasPortraitIconBranch(home))
        assertTrue("竖屏图标按钮须有 contentDescription 语义（player_play）", flat.contains("contentDescription = stringResource(R.string.player_play)"))
        assertTrue("竖屏图标按钮须有 contentDescription 语义（nav_queue）", flat.contains("contentDescription = stringResource(R.string.nav_queue)"))
        assertTrue("图标按钮触摸目标须走 portraitTouchTarget", flat.contains("portraitTouchTarget("))
    }

    @Test
    fun `非竖屏形态保持图标加文字不变`() {
        val heroRegion = flatten(home).substringAfter("private fun HomeHeroSection(").substringBefore("private fun HeroIconAction(")
        assertTrue("TV/横屏 仍须渲染 播放 文字", heroRegion.contains("text = stringResource(R.string.player_play)"))
        assertTrue("TV/横屏 仍须渲染 队列 文字", heroRegion.contains("text = stringResource(R.string.nav_queue)"))
    }

    @Test
    fun `负自检 去掉竖屏分支必须判负`() {
        val mutated = home.replace("if (isPhonePortrait) {", "if (false) {")
        assertFalse("护栏空转：去掉竖屏图标分支后仍判正", hasPortraitIconBranch(mutated))
    }
}