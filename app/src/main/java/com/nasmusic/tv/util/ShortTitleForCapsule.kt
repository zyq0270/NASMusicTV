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

/** Hangul 组合类型：0 非韩文，1 L（初声），2 V（中声），3 T（终声）。 */
private fun hangulKind(cp: Int): Int = when {
    cp in 0x1100..0x115F || cp in 0xA960..0xA97C -> 1
    cp in 0x1160..0x11A7 || cp in 0xD7B0..0xD7C6 -> 2
    cp in 0x11A8..0x11FF || cp in 0xD7CB..0xD7FB -> 3
    else -> 0
}

/** GB6/GB7/GB8 简化：L×V、L×T、V×T、T×T（终声叠写也不拆开）。 */
private fun canJoinHangul(prev: Int, cur: Int): Boolean = when (prev) {
    1 -> cur in 1..3
    2 -> cur == 2 || cur == 3
    3 -> cur == 3
    else -> false
}

/**
 * UAX #29 简化的字素簇**结束边界**列表（每个元素 = 一个簇的 exclusive end，UTF-16 index）。
 *
 * 规则（覆盖胶囊标题实际会遇到的字符，且不依赖 JVM ICU 版本）：
 * 1. 一个 code point（含 surrogate pair）起一个簇；
 * 2. 组合音标 / 变体选择符 / keycap / 肤色修饰并入当前簇；
 * 3. ZWJ（U+200D）连同其后一个 code point 并入当前簇 ⇒ 家庭 emoji 整串不被切开；
 *    ZWJ 后恰为国旗时把**整面**国旗并入（M5：否则第二个 RI 自成新簇，截断会拆裂国旗）；
 * 4. regional indicator 两两配对成一个国旗簇（簇内已有一个 RI 时才并下一个）；
 * 5. Hangul 初声/中声/终声按 GB6–GB8 合并（M5：`가` 复合字母序列不拆成两簇）。
 *
 * ⚠️ 仍不是完整 UAX #29：Hangul 音节块（U+AC00..U+D7A3）与印度文 virama 链不纳入；
 *    胶囊标题场景无需这些规则，需要时按实测补充并加参数化单测。
 */
internal fun graphemeClusterEnds(text: String): IntArray {
    val out = mutableListOf<Int>()
    var i = 0
    while (i < text.length) {
        val first = text.codePointAt(i)
        var j = i + Character.charCount(first)
        var riCount = if (isRegionalIndicator(first)) 1 else 0
        var hangul = hangulKind(first)
        while (j < text.length) {
            val cp = text.codePointAt(j)
            val cc = Character.charCount(cp)
            val hk = hangulKind(cp)
            when {
                isGraphemeExtend(cp) -> j += cc
                cp == 0x200D -> {
                    j += 1 // 吃掉 ZWJ
                    if (j < text.length) {
                        val zwjTarget = text.codePointAt(j)
                        j += Character.charCount(zwjTarget)
                        // M5：ZWJ 后恰为国旗（RI）时把整面国旗并入当前簇——
                        // 否则第二个 RI 会自成新簇，截断时把国旗拆成两半。
                        if (isRegionalIndicator(zwjTarget) && j < text.length) {
                            val partner = text.codePointAt(j)
                            if (isRegionalIndicator(partner)) j += Character.charCount(partner)
                        }
                        // ZWJ 序列内的 RI 不参与后续国旗配对，避免吞掉下一面国旗的首个 RI。
                        riCount = 0
                        hangul = 0
                    }
                }
                hk != 0 && canJoinHangul(hangul, hk) -> {
                    j += cc
                    hangul = hk
                }
                isRegionalIndicator(cp) && riCount % 2 == 1 -> {
                    j += cc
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