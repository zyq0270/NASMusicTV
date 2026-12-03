package com.nasmusic.tv.data.model

/**
 * 艺术家头像的来源等级 —— 决定这张图「是不是真的艺人头像」。
 *
 * 所有者 2026-12-03 指定的取图顺序：`BACKEND` → `NETEASE`（→ 酷狗 → iTunes）→ `SONG_COVER`。
 * 分级的意义在**持久化**上：只有真头像才值得写盘长期复用；
 * [SONG_COVER] 是歌曲/专辑封面冒充的兜底图，本地 O(1) 就能重算，
 * 一旦落盘反而会让艺术家永远停在最低一级、再也拿不到真头像。
 */
enum class ArtistCoverTier {
    /** NAS 后端直取：Jellyfin `/Items/{id}/Images` 的 Primary、Subsonic `getArtistInfo2.largeImageUrl`。 */
    BACKEND,

    /** 网易云 `img1v1Url`（华语覆盖率最高）。 */
    NETEASE,

    /** 酷狗歌手图（华语第二源）。 */
    KUGOU,

    /** iTunes `artworkUrl100`（欧美命中率较高）。 */
    ITUNES,

    /** 兜底：该艺术家名下第一首有封面的歌曲封面。⛔ 不是艺人本身照片。 */
    SONG_COVER;

    /** 是否为「艺人本身的头像」（可长期缓存）；`false` 表示兜底图。 */
    val isPortrait: Boolean get() = this != SONG_COVER
}

/**
 * 歌手
 *
 * @param coverTier 当前 [coverUrl] 的来源等级；`null` = 未知（后端列表直接给出的封面）
 */
data class Artist(
    val id: String,
    val name: String,
    val coverUrl: String? = null,
    val albumCount: Int = 0,
    val songCount: Int = 0,
    val coverTier: ArtistCoverTier? = null
)