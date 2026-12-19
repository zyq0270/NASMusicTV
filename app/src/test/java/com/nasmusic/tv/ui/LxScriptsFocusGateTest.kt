package com.nasmusic.tv.ui

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 洛雪脚本子块门禁（2026-12-19 真机反馈）：
 * 1. 脚本条目是「洛雪脚本」的下一级（LxScriptsChildList 再缩进一级）；
 * 2. 「启用洛雪取链」总开关关闭时，行内验证按钮/开关禁用并置灰（scriptsEnabled 含 state.lxEnabled）；
 * 3. 电视焦点可见：不得再用 showFocusBorder = false 把焦点环藏掉。
 */
class LxScriptsFocusGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private val source: String =
        SourceText.stripComments(
            File(repoRoot, "app/src/main/java/com/nasmusic/tv/ui/screens/settings/LxScriptsSubBlock.kt")
                .readText(Charsets.UTF_8)
        )

    private fun flatten(text: String): String = text.replace(Regex("\\s+"), " ")

    private fun masterGatesScripts(src: String): Boolean {
        val flat = flatten(src)
        return flat.contains("val scriptsEnabled = engineOk && state.lxEnabled && state.metingEnabled") &&
            flat.contains("scriptsEnabled = scriptsEnabled") &&
            flat.contains("val rowEnabled = enabled && !view.running") &&
            flat.contains("LxSmallButton( label = verifyLabel(view), enabled = rowEnabled,") &&
            flat.contains("LxSmallSwitch( label = view.entry.name, checked = view.entry.enabled, enabled = rowEnabled,")
    }

    private fun hasChildList(src: String): Boolean {
        val flat = flatten(src)
        val body = flat.substringAfter("private fun LxScriptsChildList(").substringBefore("private fun LxScriptRow(")
        return body.isNotEmpty() &&
            body.contains(".padding(start = FlatSpace.s4)") &&
            body.contains(".alpha(if (scriptsEnabled) 1f else 0.6f)") &&
            body.contains("scripts.forEach") &&
            body.contains("LxScriptRow(") &&
            flat.contains("LxScriptsChildList( scripts = state.scripts,")
    }

    @Test
    fun `总开关关闭时脚本开关与验证按钮禁用并置灰`() {
        assertTrue("scriptsEnabled 未联动 state.lxEnabled / 行内未用 rowEnabled", masterGatesScripts(source))
        val sabotaged = source.replace("engineOk && state.lxEnabled && state.metingEnabled", "engineOk && state.metingEnabled")
        assertFalse("护栏空转：去掉 lxEnabled 后仍判正", masterGatesScripts(sabotaged))
    }

    @Test
    fun `脚本列表作为洛雪脚本的下一级`() {
        assertTrue("缺少下一级子列表容器", hasChildList(source))
        val sabotaged = source.replace("LxScriptsChildList", "LxScriptsFlatList")
        assertFalse("护栏空转：去掉子列表容器后仍判正", hasChildList(sabotaged))
    }

    @Test
    fun `电视焦点环不得被 showFocusBorder false 隐藏`() {
        assertFalse("LxScriptsSubBlock 不得再出现 showFocusBorder = false", source.contains("showFocusBorder = false"))
        assertTrue("负自检样本未命中", ("fun x() { FocusableSurface(showFocusBorder = false) {} }").contains("showFocusBorder = false"))
    }
}
