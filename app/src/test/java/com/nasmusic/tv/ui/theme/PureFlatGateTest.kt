package com.nasmusic.tv.ui.theme

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 控件纯扁平门禁（FINAL-SPEC §2.7 / §3 / §8）。
 *
 * v1.12 / E70：
 * - 控件默认透明底、无边框：`FocusableSurface` 调用点不得再传 `containerColor = …`；
 * - 焦点不变色、不填底：不得出现 `focusedContainerColor =` / `focusedContentColor =`；
 * - Badge 纯文字：`QualityBadge` / `SourceBadge` 不得再画背景/圆角/胶囊 padding。
 */
class PureFlatGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private val uiRel = "app/src/main/java/com/nasmusic/tv/ui"
    private val surfaceRel = "$uiRel/components/FocusableSurface.kt"

    private fun codePart(line: String): String = line.substringBefore("//")

    private fun stripBlockComments(text: String): String = text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")

    @Test
    fun `控件不得传 containerColor 或显式焦点色`() {
        val root = File(repoRoot, uiRel)
        assertTrue("扫描根不存在：${root.absolutePath}", root.isDirectory)
        val hits = mutableListOf<String>()
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }.forEach { f ->
            val rel = f.relativeTo(repoRoot).path.replace('\\', '/')
            if (rel == surfaceRel) return@forEach
            val lines = stripBlockComments(f.readText(Charsets.UTF_8)).lines()
            lines.forEachIndexed { i, raw ->
                val code = codePart(raw)
                if (Regex("""\bcontainerColor\s*=""").containsMatchIn(code) ||
                    Regex("""\bfocusedContainerColor\s*=""").containsMatchIn(code) ||
                    Regex("""\bfocusedContentColor\s*=""").containsMatchIn(code)
                ) {
                    hits += "$rel:${i + 1} ${raw.trim().take(120)}"
                }
            }
        }
        assertTrue("控件仍有背景/焦点色传参（v1.12 纯扁平要求删除）：\n${hits.take(20).joinToString("\n")}", hits.isEmpty())
    }

    @Test
    fun `Badge 必须是纯文字`() {
        for (rel in listOf(
            "$uiRel/components/QualityBadge.kt",
            "$uiRel/components/common/SourceBadge.kt",
        )) {
            val f = File(repoRoot, rel)
            assertTrue("找不到 $rel", f.isFile)
            val text = stripBlockComments(f.readText(Charsets.UTF_8))
            assertTrue("$rel 仍画背景/圆角/胶囊 padding", !text.contains(".background(") && !text.contains(".border(") && !text.contains(".clip("))
            assertTrue("$rel 必须使用纯文字 Badge 样式（TextSecondary）", text.contains("NasMusicColors.TextSecondary"))
        }
    }

    @Test
    fun `判据必须对注入回归生效`() {
        val bad = "FocusableSurface(onClick = {}, containerColor = NasMusicColors.Surface) {}"
        assertTrue("护栏空转：注入 containerColor 未命中", Regex("""\bcontainerColor\s*=""").containsMatchIn(bad))
        val ok = "FocusableSurface(onClick = {}) {}"
        assertTrue("误报：无参数调用被命中", !Regex("""\bcontainerColor\s*=""").containsMatchIn(ok))
    }
}
