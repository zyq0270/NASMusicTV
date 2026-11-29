package com.nasmusic.tv.ui.viewmodel

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 门禁：ViewModel 的 `init` 块不得排在它所读写的状态字段声明之前。
 *
 * 背景（v2.39.30 崩溃根因）：Kotlin 按**声明顺序**初始化字段与 init 块，
 * 而 `viewModelScope` 用的是 `Dispatchers.Main.immediate` ⇒ 主线程构造 ViewModel 时，
 * init 块里的 `launch` **同步**执行，收集 Flow 时立刻拿到当前值。
 * 若 init 块排在自己的 `MutableStateFlow` 字段之前 ⇒ 字段此刻仍是 null ⇒
 * `.value` 对 null 求值 ⇒ NPE（生产日志：`Attempt to invoke virtual method
 * 'java.lang.Object ...getValue()' on a null object reference`）。
 *
 * 之所以要门禁而不是只修一处：同一个坑可以在任意 ViewModel 复发，
 * 且只有「init 块先于字段声明」这一种写法会触发，靠人眼 review 极易漏。
 */
class ViewModelInitOrderGateTest {

    @Test
    fun `init 块必须排在它引用的状态字段声明之后`() {
        val dir = viewModelDir()
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".kt") }.orEmpty().sortedBy { it.name }
        assertTrue("找不到 ViewModel 源文件目录：${dir.absolutePath}", files.isNotEmpty())

        val violations = files.flatMap { scan(it) }
        assertTrue(
            "ViewModel 的 init 块必须排在状态字段声明之后（Kotlin 按声明顺序初始化）：\n" +
                violations.joinToString("\n"),
            violations.isEmpty(),
        )
    }

    /** 单个文件里所有「init 块读到了后声明字段」的违规点。 */
    private fun scan(file: File): List<String> {
        val lines = file.readLines(Charsets.UTF_8)
        val violations = mutableListOf<String>()

        // 顶层类起始行（0 缩进的 class 声明）——用于确定 init 块归属哪个类
        val classStarts = lines.withIndex()
            .filter { (_, line) -> TOP_LEVEL_CLASS.matches(line) }
            .map { (idx, line) -> idx to CLASS_NAME.find(line)!!.groupValues[1] }
            .toList()

        lines.forEachIndexed { initIdx, line ->
            if (line.indexOf("init {") != 4) return@forEachIndexed

            val owner = classStarts.lastOrNull { it.first < initIdx } ?: return@forEachIndexed
            val classEnd = classStarts.firstOrNull { it.first > owner.first }?.first ?: lines.size

            // init 块体：从下一行到第一个 4 缩进的右花括号
            val bodyEnd = (initIdx + 1 until lines.size)
                .firstOrNull { lines[it].startsWith("    }") } ?: (classEnd - 1)
            val body = lines.subList(initIdx + 1, bodyEnd.coerceAtLeast(initIdx + 1)).joinToString("\n")

            // 本类成员里声明的 `_xxx` 字段 → 行号
            val decls = mutableMapOf<String, Int>()
            for (i in owner.first until classEnd) {
                val m = MEMBER_DECL.find(lines[i].trim()) ?: continue
                if (!decls.containsKey(m.groupValues[1])) decls[m.groupValues[1]] = i
            }

            val refs = FIELD_REF.findAll(body).map { it.value }.toSet()
            refs.forEach { field ->
                val declIdx = decls[field] ?: return@forEach
                if (declIdx > initIdx) {
                    violations += "${file.name}:${initIdx + 1} 的 init 块用到了后声明的字段 $field" +
                        "（声明在第 ${declIdx + 1} 行）"
                }
            }
        }
        return violations
    }

    private fun viewModelDir(): File {
        val candidates = listOf(
            File("src/main/java/com/nasmusic/tv/ui/viewmodel"),
            File("app/src/main/java/com/nasmusic/tv/ui/viewmodel"),
            File("../app/src/main/java/com/nasmusic/tv/ui/viewmodel"),
        )
        val dir = candidates.firstOrNull { it.isDirectory }
        assertTrue("找不到 ui/viewmodel 源文件目录", dir != null)
        return dir!!
    }

    private companion object {
        val TOP_LEVEL_CLASS = Regex("^(?:(?:public|internal|private|open|abstract|sealed|data|value|annotation)\\s+)*class\\s+\\w+.*$")
        val CLASS_NAME = Regex("class\\s+(\\w+)")
        val MEMBER_DECL = Regex("^(?:(?:public|internal|private|protected)\\s+)?(?:lateinit\\s+)?(?:val|var)\\s+(_[A-Za-z][A-Za-z0-9_]*)\\b")
        val FIELD_REF = Regex("\\b_[A-Za-z][A-Za-z0-9_]*")
    }
}
