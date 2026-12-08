package com.nasmusic.tv.backend.nas.cache

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * NAS（Jellyfin/Navidrome 等）后端歌曲的持久缓存行。
 *
 * ⚠️ 仅缓存**列表元数据**（不含音频流）。缓存读取受 [com.nasmusic.tv.backend.SourceVisibility]
 * 的 NAS 开关门控：开关关 ⇒ 合并侧过滤、本表数据保留（不主动清空）。
 */
@Entity(
    tableName = "nas_cached_songs",
    indices = [Index(value = ["id"], unique = true)],
)
data class NasCachedSongEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val artistId: String?,
    val album: String,
    val albumId: String?,
    val coverUrl: String?,
    val durationMs: Long,
    val trackNumber: Int,
    val year: Int?,
    val genre: String?,
)

/** NAS 后端专辑的持久缓存行（字段与 `JellyfinAdapter.getAlbums` 解析产物一一对应）。 */
@Entity(
    tableName = "nas_cached_albums",
    indices = [Index(value = ["id"], unique = true)],
)
data class NasCachedAlbumEntity(
    @PrimaryKey val id: String,
    val name: String,
    val artist: String,
    val coverUrl: String?,
    val year: Int?,
    val songCount: Int,
    val durationMs: Long,
)

/** 缓存元数据：serverKey 换服务器即整表作废；syncedAt 供 UI 展示缓存时间。 */
@Entity(tableName = "nas_cache_meta")
data class NasCacheMetaEntity(
    @PrimaryKey val id: Int = 1,
    val serverKey: String,
    val syncedAt: Long,
    val songCount: Int,
    val albumCount: Int,
)
