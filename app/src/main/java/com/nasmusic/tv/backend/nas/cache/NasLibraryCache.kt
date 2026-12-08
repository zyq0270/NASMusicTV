package com.nasmusic.tv.backend.nas.cache

import android.content.Context
import com.nasmusic.tv.data.model.Album
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.util.AppLog

/**
 * NAS 曲库列表缓存的读写门面。
 *
 * 语义（所有者 2026-12-08 指定）：
 * - 读取受 NAS 源开关门控（调用方 = [com.nasmusic.tv.ui.viewmodel.MainViewModel.loadLibrary]，
 *   关源短路 ⇒ 本类不读）；开关关时**不主动清空**缓存（表数据保留，重开即用）。
 * - serverKey = `backendType|baseUrl`：换服务器 / 换后端类型即整表作废（读返回空）。
 * - 手动重新缓存 = clearAll + 调用方重拉重写。
 */
class NasLibraryCache(context: Context, dao: NasLibraryDao? = null) {

    private val dao: NasLibraryDao = dao ?: NasLibraryCacheDatabase.get(context).nasLibraryDao()

    /** 当前连接对应的缓存键；null = 未连接（读缓存必然 miss）。 */
    fun serverKeyOf(backendType: String, baseUrl: String): String = "$backendType|$baseUrl"

    /** 读缓存的歌曲（无缓存 / serverKey 不匹配 ⇒ 空表）。 */
    suspend fun cachedSongs(serverKey: String): List<Song> {
        val meta = dao.meta() ?: return emptyList()
        if (meta.serverKey != serverKey) return emptyList()
        return dao.songs().map { it.toSong() }
    }

    /** 读缓存的专辑。 */
    suspend fun cachedAlbums(serverKey: String): List<Album> {
        val meta = dao.meta() ?: return emptyList()
        if (meta.serverKey != serverKey) return emptyList()
        return dao.albums().map { it.toAlbum() }
    }

    /** 缓存时间戳（0 = 无缓存），供 UI 展示。 */
    suspend fun syncedAt(serverKey: String): Long =
        dao.meta()?.takeIf { it.serverKey == serverKey }?.syncedAt ?: 0L

    /** 缓存概况快照（syncedAt=0 / null = 无缓存或 serverKey 不匹配）。 */
    suspend fun snapshot(serverKey: String): NasCacheSnapshot? {
        val meta = dao.meta() ?: return null
        if (meta.serverKey != serverKey) return null
        return NasCacheSnapshot(meta.syncedAt, meta.songCount, meta.albumCount)
    }

    /** 缓存概况（syncedAt=0 表示无缓存）。 */
    data class NasCacheSnapshot(val syncedAt: Long, val songCount: Int, val albumCount: Int)

    /** 写入一次全量同步结果（歌曲 + 专辑 + 元数据；清表后整体重写，手动重新缓存用）。 */
    suspend fun saveSync(
        serverKey: String,
        songs: List<Song>,
        albums: List<Album>,
    ) {
        try {
            dao.clearSongs()
            dao.clearAlbums()
            if (songs.isNotEmpty()) dao.upsertSongs(songs.map { it.toEntity() })
            if (albums.isNotEmpty()) dao.upsertAlbums(albums.map { it.toEntity() })
            // ⛔ 两边都空 ⇒ 不写 meta：否则一次空响应（鉴权失败/解析异常）会把「0 首」固化成
            //    有效缓存，loadLibrary 就此跳过全量拉取。snapshot 保持 null ⇒ 照旧走网络。
            if (songs.isNotEmpty() || albums.isNotEmpty()) {
                dao.upsertMeta(NasCacheMetaEntity(serverKey = serverKey, syncedAt = System.currentTimeMillis(), songCount = songs.size, albumCount = albums.size))
            }
        } catch (e: Exception) {
            AppLog.e(TAG, "saveSync failed", e)
        }
    }

    /** 专辑拉取完成后增量写（不碰歌曲表；meta 的 songCount 保留现值）。 */
    suspend fun saveAlbums(serverKey: String, albums: List<Album>) {
        try {
            dao.clearAlbums()
            if (albums.isNotEmpty()) dao.upsertAlbums(albums.map { it.toEntity() })
            // ⛔ 空结果不写 meta（同 saveSync 判据）
            if (albums.isNotEmpty()) {
                val prevSongCount = dao.meta()?.songCount ?: 0
                dao.upsertMeta(NasCacheMetaEntity(serverKey = serverKey, syncedAt = System.currentTimeMillis(), songCount = prevSongCount, albumCount = albums.size))
            }
        } catch (e: Exception) {
            AppLog.e(TAG, "saveAlbums failed", e)
        }
    }

    /** 歌曲全量拉取完成后增量写（REPLACE 幂等；meta 的 albumCount 保留现值）。 */
    suspend fun saveSongs(serverKey: String, songs: List<Song>) {
        try {
            if (songs.isNotEmpty()) dao.upsertSongs(songs.map { it.toEntity() })
            // ⛔ 空结果不写 meta（同 saveSync 判据：防把「0 首」固化成有效缓存）
            if (songs.isNotEmpty()) {
                val prevAlbumCount = dao.meta()?.albumCount ?: 0
                dao.upsertMeta(NasCacheMetaEntity(serverKey = serverKey, syncedAt = System.currentTimeMillis(), songCount = songs.size, albumCount = prevAlbumCount))
            }
        } catch (e: Exception) {
            AppLog.e(TAG, "saveSongs failed", e)
        }
    }

    /** 增量追加一页歌曲（后台全量加载用；不刷 meta 的 syncedAt）。 */
    suspend fun appendSongs(songs: List<Song>) {
        if (songs.isEmpty()) return
        try {
            dao.upsertSongs(songs.map { it.toEntity() })
        } catch (e: Exception) {
            AppLog.e(TAG, "appendSongs failed", e)
        }
    }

    /** 手动重新缓存：清空全部（元数据一并清 ⇒ 下次读必 miss）。 */
    suspend fun clearAll() {
        try {
            dao.clearSongs()
            dao.clearAlbums()
            dao.clearMeta()
        } catch (e: Exception) {
            AppLog.e(TAG, "clearAll failed", e)
        }
    }

    private fun NasCachedSongEntity.toSong() = Song(
        id = id,
        title = title,
        artist = artist,
        artistId = artistId,
        album = album,
        albumId = albumId,
        coverUrl = coverUrl,
        durationMs = durationMs,
        trackNumber = trackNumber,
        year = year,
        genre = genre,
    )

    private fun Song.toEntity() = NasCachedSongEntity(
        id = id,
        title = title,
        artist = artist,
        artistId = artistId,
        album = album,
        albumId = albumId,
        coverUrl = coverUrl,
        durationMs = durationMs,
        trackNumber = trackNumber,
        year = year,
        genre = genre,
    )

    private fun NasCachedAlbumEntity.toAlbum() = Album(
        id = id,
        name = name,
        artist = artist,
        coverUrl = coverUrl,
        year = year,
        songCount = songCount,
        durationMs = durationMs,
    )

    private fun Album.toEntity() = NasCachedAlbumEntity(
        id = id,
        name = name,
        artist = artist,
        coverUrl = coverUrl,
        year = year,
        songCount = songCount,
        durationMs = durationMs,
    )

    companion object {
        private const val TAG = "NasLibraryCache"
    }
}
