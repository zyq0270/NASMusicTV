package com.nasmusic.tv.testutil

/**
 * 源码扫描型门禁的共用预处理（审查 M8 / M14 / L7）。
 *
 * 所有「扫源码找违规」的测试都必须先调用 [stripComments]，否则注释里的示例文案
 * 会被当成真实代码（假红），或者作者为了绕开假红去改注释/白名单。
 *
 * 实现要点：逐字符扫描，**保留字符串字面量内容**（含 `//` 的 URL 不被误当注释），
 * 只剥离字符串之外的 `//` 行注释与 `/* */` 块注释；换行保留（行号不变）。
 *
 * S6（2026-12-21 复审）：旧实现只认 `"..."`，**不认三引号原始字符串与字符字面量**。
 * 本仓的扫码页 HTML/JS 全在 `"""…"""` 里，内层只要有 `"`（如
 * `placeholder="http://192.168.1.10:8096"`）扫描器就会错判「字符串已结束」，
 * 于是那个 `//` 被当行注释剥掉，后面的真实代码在迳移后从门禁眼里消失
 * → **假通过隐患**。现在原始字符串与字符字面量都单独进入状态机。
 */
object SourceText {

    private const val TRIPLE = "\"\"\""

    fun stripComments(src: String): String {
        val sb = StringBuilder(src.length)
        var i = 0
        var inStr = false
        var inRaw = false
        var inChar = false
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
                // 三引号原始字符串：`\` 不是转义符，只认结束的三个引号
                inRaw -> {
                    if (c == '"' && i + 2 < src.length && src[i + 1] == '"' && src[i + 2] == '"') {
                        sb.append(TRIPLE)
                        inRaw = false
                        i += 3
                    } else {
                        sb.append(c)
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
                inChar -> {
                    sb.append(c)
                    if (c == '\\' && i + 1 < src.length) {
                        sb.append(n)
                        i += 2
                    } else {
                        if (c == '\'') inChar = false
                        i++
                    }
                }
                c == '"' && n == '"' && i + 2 < src.length && src[i + 2] == '"' -> {
                    sb.append(TRIPLE)
                    inRaw = true
                    i += 3
                }
                c == '"' -> {
                    inStr = true
                    sb.append(c)
                    i++
                }
                // 字符字面量：`'x'` 与 `'\''`；其他单引号（文案里不会出现，注释已被上面分支处理）不进入状态
                c == '\'' && i + 2 < src.length && src[i + 2] == '\'' -> {
                    inChar = true
                    sb.append(c)
                    i++
                }
                c == '\'' && i + 3 < src.length && src[i + 1] == '\\' && src[i + 3] == '\'' -> {
                    inChar = true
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
