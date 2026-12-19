package com.nasmusic.tv.util

/**
 * 网络封面搜索的关键词变体（2026-12-19 真机反馈修复提取的纯函数）。
 *
 * 输入：歌曲的原始标题与歌手名；输出：按优先级排列的 (标题, 歌手) 查询对（去重保序）：
 * 1. 原样：title + artist
 * 2. 主艺人：[ArtistSplitter] 拆分后只取第一个（"张惠妹 / 某人" → "张惠妹"）
 * 3. 标题去掉括号备注（"听海 (Live)" → "听海"）再试
 *
 * ⛔ 空标题、非空歌手时仍保留「只有歌手」的查询（`MetingApiService.searchCoverUrl`
 * 的既定语义：只判两者都空才短路）；两者都空返回空表。
 */
fun networkCoverQueryVariants(title: String, artist: String): List<Pair<String, String>> {
    val rawTitle = title.trim()
    val rawArtist = artist.trim()
    if (rawTitle.isBlank() && rawArtist.isBlank()) return emptyList()
    val leadArtist = ArtistSplitter.split(rawArtist).firstOrNull()?.trim().orEmpty()
    val cleanTitle = rawTitle.replace(Regex("[（(][^）)]*[）)]"), "").trim().ifBlank { rawTitle }

    val queries = LinkedHashSet<Pair<String, String>>()
    queries += rawTitle to rawArtist
    if (leadArtist.isNotBlank() && leadArtist != rawArtist) queries += rawTitle to leadArtist
    if (cleanTitle != rawTitle) {
        queries += cleanTitle to rawArtist
        if (leadArtist.isNotBlank() && leadArtist != rawArtist) queries += cleanTitle to leadArtist
    }
    return queries.toList()
}