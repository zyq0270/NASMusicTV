package com.nasmusic.tv.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 中英 strings 键集与占位符对齐门禁（FINAL-SPEC §8 字符串行 / IMPLEMENTATION §10.4）。
 *
 * 缺一侧是**运行期** `getString` 抛 `IllegalArgumentException`（编译不报错），
 * 所以新增文案 / `contentDescription` 必须同步 `values/strings.xml` 与 `values-en/strings.xml`。
 *
 * 审查 L5：先剥 XML 注释再解析；除键集外还比较**按位置参数**的占位符数量与类型
 * （`%1$s` / `%2$d` / `%.1f` / `%d` 等；`%%` 转义百分号不计）。
 */
class StringsKeyParityTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/res").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    /** 剥 XML 注释（`<!-- ... -->`，可跨行）。 */
    private fun stripXmlComments(src: String): String =
        Regex("<!--[\\s\\S]*?-->").replace(src, "")

    /** 占位符：`%[<pos>$][flags][width][.precision]<type>`；返回按位置排序的 (位置, 类型) 列表。 */
    private fun placeholders(value: String): List<Pair<Int, String>> {
        val out = mutableListOf<Pair<Int, String>>()
        var auto = 1
        for (m in PLACEHOLDER.findAll(value)) {
            val explicit = m.groupValues[1].removeSuffix("$").toIntOrNull()
            val pos = explicit ?: auto
            auto = pos + 1
            out += pos to m.groupValues[3].lowercase()
        }
        return out.sortedWith(compareBy({ it.first }, { it.second }))
    }

    /** 解析 `<string name="...">value</string>` 为 key → value（已剥注释）。 */
    private fun entries(path: String): Map<String, String> {
        val f = File(repoRoot, path)
        assertTrue("找不到资源文件：${f.absolutePath}", f.isFile)
        val body = stripXmlComments(f.readText(Charsets.UTF_8))
        val out = linkedMapOf<String, String>()
        for (m in STRING_ENTRY.findAll(body)) {
            out[m.groupValues[1]] = m.groupValues[2]
        }
        return out
    }

    @Test
    fun `中英 strings 键集与占位符必须一致`() {
        val zh = entries("app/src/main/res/values/strings.xml")
        val en = entries("app/src/main/res/values-en/strings.xml")
        assertTrue("zh strings 为空，扫描口径失效", zh.size > 1000)
        assertEquals("zh-only: ${zh.keys - en.keys}", emptySet<String>(), zh.keys - en.keys)
        assertEquals("en-only: ${en.keys - zh.keys}", emptySet<String>(), en.keys - zh.keys)
        val mismatched = zh.keys.filter { zh[it]?.let(::placeholders) != en[it]?.let(::placeholders) }
        assertTrue(
            "占位符不一致（按位置参数比较数量/类型）：\n" + mismatched.take(20).joinToString("\n") {
                "$it: zh=${placeholders(zh.getValue(it))} en=${placeholders(en.getValue(it))}"
            },
            mismatched.isEmpty()
        )
    }

    @Test
    fun `占位符解析与注释剥离必须对注入回归生效`() {
        // 按位置参数：显式位置优先，无位置参数按出现顺序递增；类型区分 s/d/f
        assertEquals(listOf(1 to "s", 2 to "d"), placeholders("%1\$s 共 %2\$d 项"))
        assertEquals(listOf(1 to "s", 2 to "d"), placeholders("%s 共 %d 项"))
        assertEquals(listOf(1 to "f"), placeholders("%.1fMB"))
        assertEquals(listOf(1 to "d"), placeholders("%1\$d%%"))
        // 负向自证：类型不同 / 数量不同必须判为不一致
        assertNotEquals(placeholders("%1\$s"), placeholders("%1\$d"))
        assertNotEquals(placeholders("%1\$s %2\$d"), placeholders("%1\$s"))
        // 剥注释：注释里的 string 条目不得被解析
        val stripped = stripXmlComments("<!-- <string name=\"ghost\">x</string> --><string name=\"a\">y</string>")
        assertEquals(listOf("a"), STRING_ENTRY.findAll(stripped).map { it.groupValues[1] }.toList())
    }

    private companion object {
        val STRING_ENTRY = Regex("<string\\s+name=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</string>")
        val PLACEHOLDER = Regex("%(\\d+\\$)?([-+0#]*\\d*(?:\\.\\d+)?([a-zA-Z]))")
    }
}
