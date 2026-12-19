package com.nasmusic.tv.util

/**
 * 顶栏播放胶囊歌曲名总长限制（2026-12-19 用户反馈）。
 *
 * 「主界面的右上方，显示歌曲名的地方，应该做总长限制，过长的歌曲名截取前面 5-6 个文字，
 *  后面用...」⇒ 超过 [maxChars] 个字符时只保留前 [maxChars] 个 + `…`。
 *
 * - 按**字素簇**计数/截断：不把 emoji / 增补平面字截半，也不把 ZWJ 组合 emoji
 *   （👨‍👩‍👧‍👦）、国旗（🇨🇳）、组合音标从中间切裂；
 * - ⚠️ 不再用 `BreakIterator`：它对 ZWJ / regional indicator 的识别取决于 JVM 的 ICU
 *   版本（老 JBR / 电视 API22 上会把家庭 emoji 拆成多个簇），单测与真机行为分叉。
 *   改为自实现的 UAX #29 简化簇边界（见 [graphemeClusterEnds]），任何 JVM 行为一致；
 * - 空白标题原样返回（空串）；不超过上限的标题原样返回，不加省略号；
 * - `maxChars <= 0` 返回空串（不再静默返回全文绕过上限）。
 */
fun shortTitleForCapsule(title: String, maxChars: Int = DEFAULT_MAX_CHARS): String {
    if (maxChars <= 0) return ""
    if (title.isEmpty()) return title
    val ends = graphemeClusterEnds(title)
    if (ends.size <= maxChars) return title
    return title.substring(0, ends[maxChars - 1]) + "…"
}

/** 顶栏胶囊歌曲名的默认最多显示字符数（5–6 字：取 6）。 */
const val DEFAULT_MAX_CHARS: Int = 6

/** regional indicator（国旗字母）：U+1F1E6..U+1F1FF。 */
private fun isRegionalIndicator(cp: Int): Boolean = cp in 0x1F1E6..0x1F1FF

/** 扩展字符：组合音标 / 变体选择符 / keycap / 肤色修饰——并入前一个字素簇。 */
private fun isGraphemeExtend(cp: Int): Boolean {
    // ⚠️ Character.getType() 返回 Int，但 Java 的 NON_SPACING_MARK 等常量是 byte，
    //    在 Kotlin 里是 Byte ⇒ 必须 .toInt() 才能和 Int 的 when 主体比较（无隐式拓宽）。
    val type = Character.getType(cp)
    val nonSpacingMark = Character.NON_SPACING_MARK.toInt()
    val combiningSpacingMark = Character.COMBINING_SPACING_MARK.toInt()
    val enclosingMark = Character.ENCLOSING_MARK.toInt()
    if (type == nonSpacingMark || type == combiningSpacingMark || type == enclosingMark) return true
    return cp in 0xFE00..0xFE0F ||          // VS15..VS16
        cp in 0xE0100..0xE01EF ||           // variation selectors supplement
        cp == 0x20E3 ||                     // keycap
        cp in 0x1F3FB..0x1F3FF              // emoji 肤色修饰
}

/**
 * UAX #29 简化的字素簇**结束边界**列表（每个元素 = 一个簇的 exclusive end，UTF-16 index）。
 *
 * 规则（够覆盖胶囊标题实际会遇到的字符，且不依赖 JVM ICU 版本）：
 * 1. 一个 code point（含 surrogate pair）起一个簇；
 * 2. 组合音标 / 变体选择符 / keycap / 肤色修饰并入当前簇；
 * 3. ZWJ（U+200D）连同其后一个 code point 并入当前簇 ⇒ 家庭 emoji 整串不被切开；
 * 4. regional indicator 两两配对成一个国旗簇（簇内已有一个 RI 时才并下一个）。
 */
internal fun graphemeClusterEnds(text: String): IntArray {
    val out = mutableListOf<Int>()
    var i = 0
    while (i < text.length) {
        val first = text.codePointAt(i)
        var j = i + Character.charCount(first)
        var riCount = if (isRegionalIndicator(first)) 1 else 0
        while (j < text.length) {
            val cp = text.codePointAt(j)
            when {
                isGraphemeExtend(cp) -> j += Character.charCount(cp)
                cp == 0x200D -> {
                    j += 1 // 吃掉 ZWJ
                    if (j < text.length) {
                        val zwjTarget = text.codePointAt(j)
                        j += Character.charCount(zwjTarget)
                        if (isRegionalIndicator(zwjTarget)) riCount++
                    }
                }
                isRegionalIndicator(cp) && riCount % 2 == 1 -> {
                    j += Character.charCount(cp)
                    riCount++
                }
                else -> break
            }
        }
        out.add(j)
        i = j
    }
    return out.toIntArray()
}
