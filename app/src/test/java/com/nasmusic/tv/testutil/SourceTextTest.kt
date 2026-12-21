package com.nasmusic.tv.testutil

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S6（2026-12-21 复审）：源码扫描门禁的共用预处理必须是**字符串安全**的。
 *
 * 全仓 250+ 处门禁调用 [SourceText.stripComments]。它一旦把字符串里的 `//` 当注释剥掉，
 * 依赖它的门禁就「看不见」那段代码 ⇒ 假通过。本测试逐形态钉住边界。
 */
class SourceTextTest {

    /** 三引号（用拼接避免测试文件自身出现嵌套原始串） */
    private val q3 = "\"" + "\"" + "\""

    @Test
    fun 剥行注释与块注释() {
        val src = "val a = 1 // http://example.com 注释里的 URL\n" +
            "/* 块注释\n   http://example.com 也在注释里 */\n" +
            "val b = 2\n"
        val out = SourceText.stripComments(src)
        assertFalse("注释里的 URL 未被剥掉", out.contains("example.com"))
        assertTrue("代码本体被误剥", out.contains("val a = 1") && out.contains("val b = 2"))
    }

    @Test
    fun 普通字符串里的双斜杠必须保留() {
        val src = "val url = \"http://127.0.0.1:18080/?t=x\" // 尾部注释"
        val out = SourceText.stripComments(src)
        assertTrue("普通字符串里的 http:// 被误剥", out.contains("http://127.0.0.1:18080"))
        assertFalse("行注释未被剥掉", out.contains("尾部注释"))
    }

    @Test
    fun 三引号原始字符串里的引号与双斜杠必须保留() {
        // 本仓扫码页 HTML 的真实形态：原始串内层还有 " 与 http://
        val src = "val html = $q3<input placeholder=\"http://192.168.1.10:8096\">" +
            "<script>fetch('/api/x')</script>$q3 // 串外注释 http://x"
        val out = SourceText.stripComments(src)
        assertTrue("原始字符串里的 URL 被误剥（S6 事故形态）", out.contains("http://192.168.1.10:8096"))
        assertTrue("原始字符串里的 fetch 被误剥", out.contains("fetch('/api/x')"))
        assertFalse("原始字符串外的行注释未被剥掉", out.contains("串外注释"))
    }

    @Test
    fun 字符字面量不干扰注释判定() {
        val src = "val tab = '\\t' // 注释\nval slash = '/'\n"
        val out = SourceText.stripComments(src)
        assertTrue("字符字面量被误剥", out.contains("'\\t'"))
        assertTrue("字符字面量 '/' 被误剥", out.contains("val slash = '/'"))
        assertFalse("行注释未被剥掉", out.contains("注释"))
    }

    /** 反向自证：剥注释不得改变门禁谓词的计数（除了注释里那些） */
    @Test
    fun 剥注释不改变门禁谓词计数() {
        val src = "val html = $q3<script>fetch('/submit',{method:'POST'})</script>$q3\n" +
            "// fetch('/dead') 这行是注释，应当被剥\n"
        val out = SourceText.stripComments(src)
        val predicate = Regex("""fetch\(\s*['"]""")
        assertEquals(
            "门禁谓词计数被剥错（真实代码必须留下 1 处、注释里那处必须消失）",
            1,
            predicate.findAll(out).count(),
        )
        assertTrue("原始串里的 fetch 必须仍然可见", out.contains("fetch('/submit'"))
        assertFalse("注释里的 fetch 必须不可见", out.contains("fetch('/dead'"))
    }
}
