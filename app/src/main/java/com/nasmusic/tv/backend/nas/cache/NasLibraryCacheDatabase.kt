package com.nasmusic.tv.backend.nas.cache

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * NAS 曲库列表缓存库（歌曲 + 专辑 + 元数据）。
 *
 * 单例持有。schema 参照 [com.nasmusic.tv.backend.local.db.LocalMusicDatabase] 的既有模式：
 * 缓存可由后端重建 ⇒ 升级时回退破坏性迁移（重建），不做 Migration 类。
 * ⛔ 本库**不含**用户数据（收藏/队列等），仅列表元数据，重建代价 = 下次连接重新缓存。
 */
@Database(
    entities = [NasCachedSongEntity::class, NasCachedAlbumEntity::class, NasCacheMetaEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class NasLibraryCacheDatabase : RoomDatabase() {

    abstract fun nasLibraryDao(): NasLibraryDao

    companion object {
        @Volatile private var INSTANCE: NasLibraryCacheDatabase? = null

        fun get(context: Context): NasLibraryCacheDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NasLibraryCacheDatabase::class.java,
                    "nas_library_cache.db"
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
