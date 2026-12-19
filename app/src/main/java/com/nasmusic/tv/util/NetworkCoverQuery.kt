package com.nasmusic.tv.util

/**
 * 网络封面搜索的关键词变体（2026-12-19 真机反馈修复提取的纯函数）。
 *
 * 输入：歌曲的原始标题与歌手名；输出：按优先级排列的 (标题, 歌手) 查询对（去重保序）：
 * 1. 原样：title + artist
 * 2. 主艺人：[ArtistSplitter] 拆分后只取第一个（"张惠妹 / 某人" → "张惠妹"）
 * 3. 标题去掉**尾部**括号备注（"听海 (Live)" → "听海"）再试
 *
 * ⛔ 空标题、非空歌手时仍保留「只有歌手」的查询（`MetingApiService.searchCoverUrl`
 * 的既定语义：只判两者都空才短路）；两者都空返回空表。
 */
fun networkCoverQueryVariants(title: String, artist: String): List<Pair<String, String>> {
    val rawTitle = title.trim()
    val rawArtist = artist.trim()
    if (rawTitle.isBlank() && rawArtist.isBlank()) return emptyList()
    val leadArtist = ArtistSplitter.split(rawArtist).firstOrNull()?.trim().orEmpty()
    val cleanTitle = stripTrailingBracketNotes(rawTitle).ifBlank { rawTitle }

    val queries = LinkedHashSet<Pair<String, String>>()
    queries += rawTitle to rawArtist
    if (leadArtist.isNotBlank() && leadArtist != rawArtist) queries += rawTitle to leadArtist
    if (cleanTitle != rawTitle) {
        queries += cleanTitle to rawArtist
        if (leadArtist.isNotBlank() && leadArtist != rawArtist) queries += cleanTitle to leadArtist
    }
    return queries.toList()
}

/** 尾部括号备注（半角/全角各自配对，不混配）；只匹配紧贴字符串末尾的一组，不处理嵌套/不配对括号。 */
private val TRAILING_HALF_BRACKET_NOTE = Regex("\\s*\\([^()（）]*\\)\\s*$")
private val TRAILING_FULL_BRACKET_NOTE = Regex("\\s*（[^()（）]*）\\s*$")

/**
 * 审查 L3：只剥**尾部**有界括号备注（"听海 (Live)" / "也许明天（现场版）"），
 * 不再全局删除标题中间的括号（如 "A (B) C" 保留原样）；不配对/混配括号（"(Live" / "(Live）"）
 * 也不动。多段连续尾部备注循环剥除；剥空时由调用方回退原题。
 */
internal fun stripTrailingBracketNotes(title: String): String {
    var cur = title.trim()
    while (true) {
        val next = cur.replace(TRAILING_HALF_BRACKET_NOTE, "")
            .replace(TRAILING_FULL_BRACKET_NOTE, "")
            .trim()
        if (next == cur || next.isBlank()) break
        cur = next
    }
    return cur
}
