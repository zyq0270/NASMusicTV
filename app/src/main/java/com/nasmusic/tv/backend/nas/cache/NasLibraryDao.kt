package com.nasmusic.tv.backend.nas.cache

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/**
 * NAS 曲库缓存的原始 DAO。
 *
 * ⛔ 本 DAO **刻意不含**任何「多步写入」的组合方法：删除 + 插入 + 写 meta 必须原子，
 * 事务由 [NasLibraryCache] 用 `androidx.room.withTransaction` 包住（那边的 DAO 是私有字段）。
 * ⛔ `upsertSongs` / `upsertAlbums` 只做按 id REPLACE，**不 clear** ⇒ 直接调用会留下
 * 「旧行 + 新行」的混合表（BLOCKER B2），只能作为替换写入的一步使用。
 */
@Dao
interface NasLibraryDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSongs(songs: List<NasCachedSongEntity>)

    @Query("SELECT * FROM nas_cached_songs ORDER BY title")
    suspend fun songs(): List<NasCachedSongEntity>

    @Query("SELECT COUNT(*) FROM nas_cached_songs")
    suspend fun songCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAlbums(albums: List<NasCachedAlbumEntity>)

    @Query("SELECT * FROM nas_cached_albums ORDER BY name")
    suspend fun albums(): List<NasCachedAlbumEntity>

    @Query("SELECT COUNT(*) FROM nas_cached_albums")
    suspend fun albumCount(): Int

    @Query("DELETE FROM nas_cached_songs")
    suspend fun clearSongs()

    @Query("DELETE FROM nas_cached_albums")
    suspend fun clearAlbums()

    /** 元数据行（单行表）：serverKey 校验 + 同步时间。 */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMeta(meta: NasCacheMetaEntity)

    @Query("SELECT * FROM nas_cache_meta LIMIT 1")
    suspend fun meta(): NasCacheMetaEntity?

    @Query("DELETE FROM nas_cache_meta")
    suspend fun clearMeta()
}
