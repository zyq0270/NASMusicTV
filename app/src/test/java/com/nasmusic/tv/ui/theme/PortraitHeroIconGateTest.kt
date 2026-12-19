package com.nasmusic.tv.ui.theme

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 竖屏首页 Hero 播放按钮「只留图标」门禁（2026-12-19 真机反馈）。
 *
 * 真机反馈原话：「手机竖屏模式下，首页上方的显示的当前播放内容块中，播放和播放队列按钮，
 * 应该把文字去掉，文字折叠换行了，只保留图标，其他模式可以不用改」。
 * 之后又确认「队列按钮从 Hero 块移除」（队列入口已在顶栏与底部迷你条存在）。
 *
 * 判据：
 * 1. `HomeHeroSection` 里按 `PhonePortrait` 分支：竖屏走 `HeroIconAction(`（图标 + contentDescription，无文字）；
 * 2. 非竖屏分支保持原样（图标 + 文字，`R.string.player_play` 的 Text 仍在）；
 * 3. Hero 块内不得再出现队列按钮（无 `nav_queue` / `QueueMusic` / `onQueue`）；
 * 4. 图标按钮触摸目标按 §2.7 用 `portraitTouchTarget(...)`；
 * 5. 分支谓词必须是 `PhonePortrait`（B1 硬规则：TV / 手机横屏不受影响）；
 * 6. 负自检：删掉竖屏分支后判据必须判负。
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

    /** Hero 块（`HomeHeroSection` 到 `HeroIconAction` 之间）不得残留队列按钮。 */
    private fun heroHasQueueButton(source: String): Boolean {
        val heroRegion = flatten(source)
            .substringAfter("private fun HomeHeroSection(")
            .substringBefore("private fun HeroIconAction(")
        return heroRegion.contains("nav_queue") ||
            heroRegion.contains("Icons.Filled.QueueMusic") ||
            heroRegion.contains("onQueue")
    }

    @Test
    fun `竖屏 Hero 播放按钮只留图标`() {
        val flat = flatten(home)
        assertTrue("HomeHeroSection 须按 PhonePortrait 分支", hasPortraitIconBranch(home))
        assertTrue("竖屏图标按钮须有 contentDescription 语义（player_play）", flat.contains("contentDescription = stringResource(R.string.player_play)"))
        assertTrue("图标按钮触摸目标须走 portraitTouchTarget", flat.contains("portraitTouchTarget("))
    }

    @Test
    fun `非竖屏形态保持图标加文字不变`() {
        val heroRegion = flatten(home).substringAfter("private fun HomeHeroSection(").substringBefore("private fun HeroIconAction(")
        assertTrue("TV/横屏 仍须渲染 播放 文字", heroRegion.contains("text = stringResource(R.string.player_play)"))
    }

    @Test
    fun `Hero 块已移除队列按钮`() {
        assertFalse("Hero 块不得残留队列按钮（队列入口在顶栏/迷你条）", heroHasQueueButton(home))
        // 负自检：塞回队列按钮后同一判据必须判正（即被测到）
        val sabotaged = home.replace("onPlay: () -> Unit,", "onPlay: () -> Unit,\n    onQueue: () -> Unit,")
        assertTrue("护栏空转：塞回 onQueue 后仍判无队列按钮", heroHasQueueButton(sabotaged))
    }

    @Test
    fun `负自检 去掉竖屏分支必须判负`() {
        val mutated = home.replace("if (isPhonePortrait) {", "if (false) {")
        assertFalse("护栏空转：去掉竖屏图标分支后仍判正", hasPortraitIconBranch(mutated))
    }
}
