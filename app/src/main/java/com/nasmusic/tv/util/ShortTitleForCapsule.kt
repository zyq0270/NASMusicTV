package com.nasmusic.tv.util

/**
 * 顶栏播放胶囊的歌曲名总长限制（2026-12-19 用户反馈）。
 *
 * 「主界面的右上方，显示歌曲名的地方，应该做总长限制，过长的歌曲名截取前面 5-6 个文字，
 *  后面用...」⇒ 超过 [maxChars] 个字符时只保留前 [maxChars] 个 + `…`。
 *
 * - 按 Unicode code point 计数/截断（`offsetByCodePoints`），避免把 emoji / 增补平面字截半；
 * - 空白标题原样返回（空串）；不超过上限的标题原样返回，不加省略号。
 */
fun shortTitleForCapsule(title: String, maxChars: Int = DEFAULT_MAX_CHARS): String {
    if (maxChars <= 0) return title
    val codePoints = title.codePointCount(0, title.length)
    if (codePoints <= maxChars) return title
    val end = title.offsetByCodePoints(0, maxChars)
    return title.substring(0, end) + "…"
}

/** 顶栏胶囊歌曲名的默认最多显示字符数（5–6 字：取 6）。 */
const val DEFAULT_MAX_CHARS: Int = 6