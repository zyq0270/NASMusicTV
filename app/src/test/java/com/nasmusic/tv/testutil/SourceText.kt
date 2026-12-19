package com.nasmusic.tv.testutil

/**
 * 源码扫描型门禁的共用预处理（审查 M8 / M14 / L7）。
 *
 * 所有「扫源码找违规」的测试都必须先调用 [stripComments]，否则注释里的示例文案
 * 会被当成真实代码（假红），或者作者为了绕开假红去改注释/白名单。
 *
 * 实现要点：逐字符扫描，**保留字符串字面量内容**（含 `//` 的 URL 不被误当注释），
 * 只剥离字符串之外的 `//` 行注释与 `/* */` 块注释；换行保留（行号不变）。
 */
object SourceText {

    fun stripComments(src: String): String {
        val sb = StringBuilder(src.length)
        var i = 0
        var inStr = false
        var inLine = false
        var inBlock = false
        while (i < src.length) {
            val c = src[i]
            val n = if (i + 1 < src.length) src[i + 1] else '\u0000'
            when {
                inLine -> {
                    if (c == '\n') {
                        inLine = false
                        sb.append(c)
                    }
                    i++
                }
                inBlock -> {
                    if (c == '*' && n == '/') {
                        inBlock = false
                        i += 2
                    } else {
                        if (c == '\n') sb.append(c)
                        i++
                    }
                }
                inStr -> {
                    sb.append(c)
                    if (c == '\\' && i + 1 < src.length) {
                        sb.append(n)
                        i += 2
                    } else {
                        if (c == '"') inStr = false
                        i++
                    }
                }
                c == '"' -> {
                    inStr = true
                    sb.append(c)
                    i++
                }
                c == '/' && n == '/' -> {
                    inLine = true
                    i += 2
                }
                c == '/' && n == '*' -> {
                    inBlock = true
                    i += 2
                }
                else -> {
                    sb.append(c)
                    i++
                }
            }
        }
        return sb.toString()
    }
}
