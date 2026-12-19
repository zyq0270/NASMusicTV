package com.nasmusic.tv.util

import java.text.BreakIterator
import java.util.Locale

/**
 * 顶栏播放胶囊的歌曲名总长限制（2026-12-19 用户反馈）。
 *
 * 「主界面的右上方，显示歌曲名的地方，应该做总长限制，过长的歌曲名截取前面 5-6 个文字，
 *  后面用...」⇒ 超过 [maxChars] 个字符时只保留前 [maxChars] 个 + `…`。
 *
 * - 按**字素簇**计数/截断（`BreakIterator`，审查 L2）：不把 emoji / 增补平面字截半，
 *   也不把 ZWJ 组合 emoji（👨‍👩‍👧‍👦）、国旗（🇨🇳）或组合音标从中间切裂；
 * - 空白标题原样返回（空串）；不超过上限的标题原样返回，不加省略号；
 * - `maxChars <= 0` 返回空串（不再静默返回全文绕过上限）。
 */
fun shortTitleForCapsule(title: String, maxChars: Int = DEFAULT_MAX_CHARS): String {
    if (maxChars <= 0) return ""
    if (title.isEmpty()) return title
    val it = BreakIterator.getCharacterInstance(Locale.ROOT)
    it.setText(title)
    var end = it.first()
    var count = 0
    while (true) {
        val next = it.next()
        if (next == BreakIterator.DONE) return title
        count++
        end = next
        if (count == maxChars) {
            // 刚好截到最后一个字素簇：没有剩余内容 ⇒ 原样返回（不加省略号）
            return if (it.next() == BreakIterator.DONE) title else title.substring(0, end) + "…"
        }
    }
}

/** 顶栏胶囊歌曲名的默认最多显示字符数（5–6 字：取 6）。 */
const val DEFAULT_MAX_CHARS: Int = 6
