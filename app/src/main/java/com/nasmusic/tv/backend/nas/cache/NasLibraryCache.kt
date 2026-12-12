package com.nasmusic.tv.backend.nas.cache

import android.content.Context
import androidx.room.withTransaction
import com.nasmusic.tv.data.model.Album
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.util.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * NAS 曲库列表缓存的读写门面。
 *
 * 语义（所有者 2026-12-08 指定）：
 * - 读取受 NAS 源开关门控（调用方 = [com.nasmusic.tv.ui.viewmodel.MainViewModel.loadLibrary]，
 *   关源短路 ⇒ 本类不读）；开关关时**不主动清空**缓存（表数据保留，重开即用）。
 * - serverKey = `backendType|baseUrl`：换服务器 / 换后端类型即整表作废（读返回空）。
 * - 手动重新缓存 = clearAll + 调用方重拉重写。
 * - ⭐ 写入一律是**替换型**（clear + upsert + meta，同一事务内）：缓存永远只代表「一次完整拉取的结果」，
 *   不做增量 merge，否则服务端删掉的曲目会成为永久僵尸行（BLOCKER B2）。
 * - ⛔ 读侧**永不抛**：任何 Room 异常都退化成 miss（回落到网络拉取）。损坏的 DB 若在这里抛出，
 *   会砸进 `loadLibrary` 的 `viewModelScope.launch` ⇒ 每次启动崩溃循环，而救命 UI（清除缓存）进不去。
 */
class NasLibraryCache(
    context: Context,
    dao: NasLibraryDao? = null,
    database: NasLibraryCacheDatabase? = null,
) {

    private val db: NasLibraryCacheDatabase = database ?: NasLibraryCacheDatabase.get(context)
    private val dao: NasLibraryDao = dao ?: db.nasLibraryDao()

    /** 当前连接对应的缓存键；null = 未连接（读缓存必然 miss）。 */
    fun serverKeyOf(backendType: String, baseUrl: String): String = "$backendType|$baseUrl"

    /**
     * 读缓存的歌曲（未命中与「命中但 0 行」都返回空表）。
     *
     * ⛔ **不要用本方法的返回值判断是否命中缓存**：空表既可能是「没有缓存」，也可能是
     * 「有缓存但确实 0 首歌」，两者不可区分 —— 这正是曲库缓存 BLOCKER B2 的成因。
     * 需要「是否命中」的判据请用 [cachedSongsOrNull]。
     */
    suspend fun cachedSongs(serverKey: String): List<Song> =
        cachedSongsOrNull(serverKey) ?: emptyList()

    /**
     * 命中 ⇒ 非空列表；无缓存 / serverKey 不匹配 / 表为空 ⇒ null（调用方必须回落到网络拉取）。
     */
    suspend fun cachedSongsOrNull(serverKey: String): List<Song>? {
        val meta = readMeta("cachedSongsOrNull") ?: return null
        if (meta.serverKey != serverKey) return null
        val rows = try {
            dao.songs()
        } catch (e: Exception) {
            // 读失败 ⇒ 退化为网络拉取，不得抛到调用方
            AppLog.e(TAG, "cachedSongsOrNull: songs read failed, treat as miss", e)
            return null
        }
        if (rows.isEmpty()) return null
        // Room 只把 SQL 挪到 IO；continuation 会回到调用方（Main）线程 ⇒ 3~5 万行的 map
        // 是启动瞬间的一次主线程突发。只把「实体 → 模型」的映射挪到 Default，SQL 仍由 Room 负责。
        return withContext(Dispatchers.Default) { rows.map { it.toSong() } }
    }

    /**
     * 读缓存的专辑（未命中与「命中但 0 行」都返回空表）。
     *
     * ⛔ 同 [cachedSongs]：返回空表**不能**当作「未命中」的判据，需要判据请用 [cachedAlbumsOrNull]。
     */
    suspend fun cachedAlbums(serverKey: String): List<Album> =
        cachedAlbumsOrNull(serverKey) ?: emptyList()

    /**
     * 命中 ⇒ 非空列表；无缓存 / serverKey 不匹配 / 表为空 ⇒ null（调用方必须回落到网络拉取）。
     */
    suspend fun cachedAlbumsOrNull(serverKey: String): List<Album>? {
        val meta = readMeta("cachedAlbumsOrNull") ?: return null
        if (meta.serverKey != serverKey) return null
        val rows = try {
            dao.albums()
        } catch (e: Exception) {
            // 读失败 ⇒ 退化为网络拉取，不得抛到调用方
            AppLog.e(TAG, "cachedAlbumsOrNull: albums read failed, treat as miss", e)
            return null
        }
        if (rows.isEmpty()) return null
        return withContext(Dispatchers.Default) { rows.map { it.toAlbum() } }
    }

    /** 缓存时间戳（0 = 无缓存），供 UI 展示。 */
    suspend fun syncedAt(serverKey: String): Long =
        readMeta("syncedAt")?.takeIf { it.serverKey == serverKey }?.syncedAt ?: 0L

    /** 缓存概况快照（syncedAt=0 / null = 无缓存或 serverKey 不匹配）。 */
    suspend fun snapshot(serverKey: String): NasCacheSnapshot? {
        val meta = readMeta("snapshot") ?: return null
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
            val songEntities = songs.map { it.toEntity() }
            val albumEntities = albums.map { it.toEntity() }
            // 清表 + 写入 + 写 meta 必须在同一事务内：中途异常不能留下「表已清空、meta 还是旧的」的半状态。
            db.withTransaction {
                dao.clearSongs()
                dao.clearAlbums()
                if (songEntities.isNotEmpty()) dao.upsertSongs(songEntities)
                if (albumEntities.isNotEmpty()) dao.upsertAlbums(albumEntities)
                // ⛔ 两边都空 ⇒ 不写 meta：否则一次空响应（鉴权失败/解析异常）会把「0 首」固化成
                //    有效缓存，loadLibrary 就此跳过全量拉取。snapshot 保持 null ⇒ 照旧走网络。
                if (songEntities.isNotEmpty() || albumEntities.isNotEmpty()) {
                    dao.upsertMeta(
                        NasCacheMetaEntity(
                            serverKey = serverKey,
                            syncedAt = System.currentTimeMillis(),
                            songCount = songs.size,
                            albumCount = albums.size,
                        )
                    )
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLog.e(TAG, "saveSync failed", e)
        }
    }

    /**
     * 专辑拉取完成后**整体替换**专辑表（不碰歌曲表 —— 唯一例外：serverKey 变了 ⇒ 旧服务器的行一并清掉；
     * 正常情况下 meta 的 songCount 保留现值）。
     *
     * ⛔ 空入参 ⇒ **完整 no-op**（不清表、不写 meta）。理由：适配器在 HTTP / 解析失败时返回
     * `emptyList()` 而不是抛异常（如 `JellyfinAdapter.getAlbums`）⇒ 一次瞬时空响应若被当成
     * 「服务端确实没有专辑」，就会把一份好缓存删掉（M5）。因此空结果的判据必须放在 clear **之前**。
     */
    suspend fun saveAlbums(serverKey: String, albums: List<Album>) {
        if (albums.isEmpty()) return
        try {
            val entities = albums.map { it.toEntity() }
            db.withTransaction {
                val meta = dao.meta()
                val sameServer = meta != null && meta.serverKey == serverKey
                // 换服务器 / 换后端类型 ⇒ 旧键下的数据整表作废（读侧也按 serverKey 判 miss，
                // 这里顺手清干净，避免「meta 已指向新服务器、表里还留着旧服务器的行」）。
                if (meta != null && !sameServer) dao.clearSongs()
                val prevSongCount = if (sameServer) (meta?.songCount ?: 0) else 0
                dao.clearAlbums()
                dao.upsertAlbums(entities)
                dao.upsertMeta(
                    NasCacheMetaEntity(
                        serverKey = serverKey,
                        syncedAt = System.currentTimeMillis(),
                        songCount = prevSongCount,
                        albumCount = albums.size,
                    )
                )
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLog.e(TAG, "saveAlbums failed", e)
        }
    }

    /**
     * 歌曲全量拉取完成后**整体替换**歌曲表（不碰专辑表 —— 唯一例外：serverKey 变了 ⇒ 旧服务器的行一并清掉；
     * 正常情况下 meta 的 albumCount 保留现值）。
     *
     * BLOCKER B2：旧实现只做 REPLACE（按 id 覆盖）而从不 clear ⇒ ① 换服务器后
     * 「A 库 5000 首 + B 库 100 首」变成 5100 首的混合库（meta 却指向 B）；
     * ② 服务端已删除的曲目成为任何路径都清不掉的僵尸行。
     * 现在 = 同一事务内 clear + upsert + 写 meta ⇒ 缓存恒等于「最近一次完整拉取的结果」。
     *
     * ⛔ 空入参 ⇒ **完整 no-op**（不清表、不写 meta）：适配器在 HTTP / 解析失败时返回空表
     * 而不是抛异常 ⇒ 空结果不能当成「服务端确实没有歌」去毁掉好缓存（M5，与 [saveAlbums] 同一判据）。
     */
    suspend fun saveSongs(serverKey: String, songs: List<Song>) {
        if (songs.isEmpty()) return
        try {
            val entities = songs.map { it.toEntity() }
            db.withTransaction {
                val meta = dao.meta()
                val sameServer = meta != null && meta.serverKey == serverKey
                if (meta != null && !sameServer) dao.clearAlbums()
                val prevAlbumCount = if (sameServer) (meta?.albumCount ?: 0) else 0
                dao.clearSongs()
                dao.upsertSongs(entities)
                dao.upsertMeta(
                    NasCacheMetaEntity(
                        serverKey = serverKey,
                        syncedAt = System.currentTimeMillis(),
                        songCount = songs.size,
                        albumCount = prevAlbumCount,
                    )
                )
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLog.e(TAG, "saveSongs failed", e)
        }
    }

    /** 增量追加一页歌曲（后台全量加载用；不刷 meta 的 syncedAt）。 */
    suspend fun appendSongs(songs: List<Song>) {
        if (songs.isEmpty()) return
        try {
            dao.upsertSongs(songs.map { it.toEntity() })
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLog.e(TAG, "appendSongs failed", e)
        }
    }

    /** 手动重新缓存：清空全部（元数据一并清 ⇒ 下次读必 miss）；三步在同一事务内。 */
    suspend fun clearAll() {
        try {
            db.withTransaction {
                dao.clearSongs()
                dao.clearAlbums()
                dao.clearMeta()
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLog.e(TAG, "clearAll failed", e)
        }
    }

    /** meta 读取的**唯一**入口：异常一律吞成 null（读失败 ⇒ 退化为网络拉取，不得抛到调用方）。 */
    private suspend fun readMeta(tag: String): NasCacheMetaEntity? = try {
        dao.meta()
    } catch (e: Exception) {
        AppLog.e(TAG, "$tag: meta read failed, treat as miss (退化为网络拉取)", e)
        null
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
