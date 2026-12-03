package com.nasmusic.tv.backend.karaoke

/**
 * K歌页面背景候选图。
 *
 * 与 [com.nasmusic.tv.data.model.Song.coverUrl] 的区别：一首歌可能有多张图，
 * 且「歌手照片 / 该歌手其他专辑封面」与当前歌曲本身无关，因此单独建模，
 * ⛔ 不往 Song / Artist / NetworkArtistInfo 里加字段，避免影响既有搜索与排序门禁。
 */
enum class BackdropSource {
    /** 当前歌曲自身的封面（内嵌 / 旁路 / 网络图），永远排第一位 */
    SONG_COVER,
    /** 用户自有媒体服务器的艺人图（Jellyfin Images / Subsonic coverArt） */
    LIBRARY_ARTIST,
    /** 用户自有媒体服务器的艺人专辑封面 */
    LIBRARY_ALBUM,
    /** 本地曲库里该艺人其他歌曲的封面（零网络请求） */
    LOCAL_SONG_COVER,
    NETEASE_ARTIST,
    NETEASE_ALBUM,
    DEEZER_ARTIST,
    DEEZER_ALBUM,
}

data class KaraokeBackdrop(
    val url: String,
    val source: BackdropSource,
    /** ArtistSplitter.normalizeKey 后的艺人标识；当前歌曲封面为空串 */
    val artistKey: String = "",
    val artistName: String = "",
    /** 可选角标文案（专辑名 / "艺人照"） */
    val caption: String? = null,
    /** 同一艺人内部的优先级，数值越小越靠前 */
    val priority: Int = 0,
)
