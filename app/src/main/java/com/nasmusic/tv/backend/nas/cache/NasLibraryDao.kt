package com.nasmusic.tv.backend.nas.cache

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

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
