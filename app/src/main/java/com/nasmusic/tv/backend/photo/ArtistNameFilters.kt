package com.nasmusic.tv.backend.photo

import com.nasmusic.tv.util.ArtistSplitter

/**
 * 「集合名」过滤表：这些署名不是具体某一位艺人（合辑 / 群星 / Various Artists）。
 *
 * 迁出源：原 `KaraokeBackdropResolver.SET_ARTIST_NAMES` —— 集合内容**逐字保留**，
 * K 歌链改为引用本对象（行为不变），写真链与 K 歌链从此共用同一份口径，避免两处漂移。
 *
 * ⚠️ 元素一律写成 [ArtistSplitter.normalizeKey] **之后**的形态（NFKC + 折叠空白 + 小写）：
 * 两个调用点都是先归一化、再拿归一化键查表。
 */
object ArtistNameFilters {

    /** 集合名集合（归一化键口径）。 */
    val SET_ARTIST_NAMES: Set<String> = setOf(
        "群星", "various artists", "various", "合辑", "众艺人", "群星合集"
    )

    /** 该艺人名是否属于「集合名」；内部先归一化，可直接传原始展示名。 */
    fun isSetArtist(artistName: String): Boolean =
        artistName.isNotBlank() && ArtistSplitter.normalizeKey(artistName) in SET_ARTIST_NAMES
}
