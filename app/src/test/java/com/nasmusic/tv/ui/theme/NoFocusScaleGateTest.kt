package com.nasmusic.tv.ui.theme

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 无焦点缩放门禁（FINAL-SPEC §8 第 4 行 / §6.3）。
 *
 * v1.12 纯扁平：焦点固定 3dp 描边，**不缩放、不变色、不填底**。
 * 扫 `app/src/main/java/com/nasmusic/tv/ui/**/*.kt`（`FocusableSurface.kt` 声明自身除外）：
 *  - `.scale(`（Modifier.scale 焦点缩放）
 *  - `focusedScale = <非 1f>`
 *  - `focusedContainerColor =` / `focusedContentColor =`
 *
 * 预处理：先剥注释（行注释 + 块注释，保留字符串）再匹配（审查 M8）。
 */
class NoFocusScaleGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private val uiRel = "app/src/main/java/com/nasmusic/tv/ui"
    private val declarationRel = "$uiRel/components/FocusableSurface.kt"

    private companion object {
        val RULES: Map<String, Regex> = linkedMapOf(
            "modifierScale" to Regex("""\.scale\s*\("""),
            "focusedScale" to Regex("""focusedScale\s*=\s*(?!1(?:\.0+)?f?(?:\s|,|\)|$))[\d.]+f?"""),
            "focusedContainerColor" to Regex("""focusedContainerColor\s*="""),
            "focusedContentColor" to Regex("""focusedContentColor\s*="""),
        )

        /** 单行判据（输入为已剥注释的代码行）；正/负自检与扫描共用。 */
        fun matchesRule(name: String, code: String): Boolean = RULES.getValue(name).containsMatchIn(code)
    }

    private fun scan(fileRel: String, lines: List<String>): List<String> {
        if (fileRel == declarationRel) return emptyList()
        val code = SourceText.stripComments(lines.joinToString("\n")).split("\n")
        val out = mutableListOf<String>()
        lines.forEachIndexed { i, raw ->
            val codeLine = code.getOrElse(i) { "" }
            for (name in RULES.keys) {
                if (matchesRule(name, codeLine)) out += "$fileRel:${i + 1} [$name] ${raw.trim().take(120)}"
            }
        }
        return out
    }

    @Test
    fun `ui 目录不得出现焦点缩放或显式焦点色参数`() {
        val root = File(repoRoot, uiRel)
        assertTrue("扫描根不存在：${root.absolutePath}", root.isDirectory)
        val hits = mutableListOf<String>()
        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.path }
            .forEach { f ->
                val rel = f.relativeTo(repoRoot).path.replace('\\', '/')
                hits += scan(rel, f.readLines(Charsets.UTF_8))
            }
        assertTrue(
            "仍有 ${hits.size} 处焦点缩放 / 显式焦点色（v1.12 纯扁平要求全部删除）：\n" +
                hits.take(20).joinToString("\n"),
            hits.isEmpty(),
        )
    }

    @Test
    fun `判据必须对注入回归生效`() {
        val sample = listOf(
            "Modifier.scale(animScale.value)",
            "focusedScale = 1.08f,",
            "focusedContainerColor = NasMusicColors.Primary.copy(alpha = 0.2f),",
            "focusedContentColor = NasMusicColors.Primary,",
        )
        assertTrue(
            "护栏空转：注入样例未被全部命中",
            sample.all { line -> RULES.keys.any { name -> matchesRule(name, line) } },
        )
        // 默认值 1f 不算违规
        assertFalse(
            "误报：focusedScale = 1f 是允许的默认值",
            RULES.keys.any { name -> matchesRule(name, "focusedScale = 1f,") },
        )
        // 剥注释（审查 M8）：行注释 / 块注释里的示例不得命中
        assertTrue(
            "误报：行注释里的 .scale( 被命中",
            scan("x.kt", listOf("// Modifier.scale(animScale.value)")).isEmpty(),
        )
        assertTrue(
            "误报：块注释里的 focusedScale 被命中",
            scan("x.kt", listOf("/*", "focusedScale = 1.08f,", "*/")).isEmpty(),
        )
    }
}
