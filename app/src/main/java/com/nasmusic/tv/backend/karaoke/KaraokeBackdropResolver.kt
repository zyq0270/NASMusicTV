package com.nasmusic.tv.backend.karaoke

import android.util.LruCache
import com.nasmusic.tv.backend.BackendAdapter
import com.nasmusic.tv.backend.network.ArtistSongsPage
import com.nasmusic.tv.backend.network.DeezerBackdropService
import com.nasmusic.tv.backend.network.NetworkArtistInfo
import com.nasmusic.tv.backend.network.netease.NeteaseOpenApi
import com.nasmusic.tv.backend.photo.ArtistNameFilters
import com.nasmusic.tv.data.model.Artist
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.util.ArtistSplitter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * K歌页面背景图聚合器。
 *
 * 覆盖全部歌曲来源：
 * - NAS 歌曲 → [BackendAdapter] 的艺人图片端点 + 本地曲库同艺人歌曲封面；
 * - 本地歌曲 → 本地曲库同艺人歌曲封面 + 外部源；
 * - 网络歌曲 → 网易 / Deezer 艺人图 + 同艺人其他歌曲封面。
 *
 * ⚠️ 所有外部源都是「尽力而为」：单个源失败只跳过，绝不影响播放与歌词。
 */
class KaraokeBackdropResolver(
    private val backendProvider: () -> BackendAdapter?,
    private val artistsProvider: () -> List<Artist>,
    private val allSongsProvider: () -> List<Song>,
    private val neteaseProvider: () -> NeteaseOpenApi?,
    private val networkArtistFinder: suspend (String) -> NetworkArtistInfo?,
    private val networkArtistSongs: suspend (String) -> ArtistSongsPage?,
    private val deezer: DeezerBackdropService,
) {
    companion object {
        private const val TAG = "KaraokeBackdrop"
        private const val MAX_ARTISTS = 3
        private const val MAX_EXTERNAL_ARTISTS = 2
        private const val MAX_PER_ARTIST = 4
        private const val TOTAL_MAX = 12
        /** 外部源默认开启——所有者要求「无论什么来源的歌曲都能拿到更多图片」 */
        private const val EXTERNAL_ENABLED = true
        /** 集合名过滤表：已迁至 [ArtistNameFilters]（写真链共用），集合内容逐字不变。 */
        private val SET_ARTIST_NAMES = ArtistNameFilters.SET_ARTIST_NAMES
    }

    /** ⚠️ 结果只依赖 song.id + 艺人 + 基础封面，切歌/改配置后由调用方清缓存 */
    private val cache = LruCache<String, List<KaraokeBackdrop>>(32)

    suspend fun resolve(song: Song, baseCandidates: List<String>): List<KaraokeBackdrop> =
        withContext(Dispatchers.IO) {
            val keys = names(song.artist)
            val cacheKey = "${song.id}|${keys.joinToString(",")}|${baseCandidates.take(3).joinToString(",")}"
            cache.get(cacheKey)?.let { return@withContext it }

            val songCovers = baseCandidates.mapIndexed { index, url ->
                KaraokeBackdrop(url, BackdropSource.SONG_COVER, priority = index)
            }
            val localIndex = buildLocalIndex(allSongsProvider())
            val artistIndex = artistsProvider().associateBy { ArtistSplitter.normalizeKey(it.name) }
            val byArtist = LinkedHashMap<String, List<KaraokeBackdrop>>()

            for ((index, name) in keys.withIndex()) {
                val key = ArtistSplitter.normalizeKey(name)
                val items = mutableListOf<KaraokeBackdrop>()

                // 1) 自有媒体服务器：艺人图（Jellyfin 多类型 / Subsonic coverArt）
                val adapter = backendProvider()
                val backendId = artistIndex[key]?.id
                    ?: if (index == 0 && !song.isNetworkSong) song.artistId?.takeIf { !it.isNullOrBlank() } else null
                if (adapter != null && !backendId.isNullOrBlank()) {
                    runCatching { adapter.getArtistBackdropUrls(backendId, name) }
                        .onFailure { AppLog.w(TAG, "backend images failed: ${it.message?.take(60)}") }
                        .getOrNull()
                        .orEmpty()
                        .take(4)
                        .forEach { url ->
                            items.add(
                                KaraokeBackdrop(
                                    url = url, source = BackdropSource.LIBRARY_ARTIST,
                                    artistKey = key, artistName = name, caption = "艺人图", priority = items.size
                                )
                            )
                        }
                }

                // 2) 本地曲库：该艺人其他歌曲封面（零网络）
                localIndex[key].orEmpty().take(4).forEach { (url, album) ->
                    items.add(
                        KaraokeBackdrop(
                            url = url, source = BackdropSource.LOCAL_SONG_COVER,
                            artistKey = key, artistName = name, caption = album, priority = items.size
                        )
                    )
                }

                // 3) 外部源：只在自有图不足时补，且最多两位艺人，控制请求量
                if (EXTERNAL_ENABLED && index < MAX_EXTERNAL_ARTISTS && items.size < 2) {
                    neteaseProvider()?.let { netease ->
                        runCatching { netease.artistImageUrl(name) }
                            .onFailure { AppLog.w(TAG, "netease artist image failed: ${it.message?.take(60)}") }
                            .getOrNull()
                            ?.let { url ->
                                items.add(
                                    KaraokeBackdrop(
                                        url = url, source = BackdropSource.NETEASE_ARTIST,
                                        artistKey = key, artistName = name, caption = "艺人头像", priority = items.size
                                    )
                                )
                            }
                        val neteaseId = runCatching { networkArtistFinder(name) }.getOrNull()?.id
                        if (!neteaseId.isNullOrBlank()) {
                            runCatching { networkArtistSongs(neteaseId) }
                                .getOrNull()
                                ?.let { page: ArtistSongsPage -> page.songs }
                                .orEmpty()
                                .mapNotNull { it.coverUrl }
                                .distinct()
                                .take(2)
                                .forEach { url ->
                                    items.add(
                                        KaraokeBackdrop(
                                            url = url, source = BackdropSource.NETEASE_ALBUM,
                                            artistKey = key, artistName = name, caption = "专辑封面", priority = items.size
                                        )
                                    )
                                }
                        }
                    }
                    runCatching { deezer.resolve(name) }
                        .onFailure { AppLog.w(TAG, "deezer failed: ${it.message?.take(60)}") }
                        .getOrNull()
                        ?.let { result ->
                            result.artistImageUrl?.let { url ->
                                items.add(
                                    KaraokeBackdrop(
                                        url = url, source = BackdropSource.DEEZER_ARTIST,
                                        artistKey = key, artistName = name, caption = "艺人照", priority = items.size
                                    )
                                )
                            }
                            result.albumCovers.take(2).forEach { url ->
                                items.add(
                                    KaraokeBackdrop(
                                        url = url, source = BackdropSource.DEEZER_ALBUM,
                                        artistKey = key, artistName = name, caption = "专辑封面", priority = items.size
                                    )
                                )
                            }
                        }
                }
                byArtist[key] = items
            }

            val result = KaraokeBackdropMerger.merge(songCovers, byArtist, MAX_PER_ARTIST, TOTAL_MAX)
            cache.put(cacheKey, result)
            result
        }

    fun clearCache() = cache.evictAll()

    /** 拆名 + 归一化去重 + 跳过集合名，最多 MAX_ARTISTS 位 */
    internal fun names(artist: String): List<String> = ArtistSplitter.split(artist)
        .map { it.trim() }
        .filter { it.isNotBlank() && ArtistSplitter.normalizeKey(it) !in SET_ARTIST_NAMES }
        .distinctBy { ArtistSplitter.normalizeKey(it) }
        .take(MAX_ARTISTS)

    /** normalizeKey(艺人名) → [(封面URL, 专辑名)]，每人最多 8 张不同图 */
    internal fun buildLocalIndex(songs: List<Song>): Map<String, List<Pair<String, String?>>> {
        val map = LinkedHashMap<String, MutableList<Pair<String, String?>>>()
        for (song in songs) {
            val url = song.coverUrl ?: continue
            val keys = names(song.artist)
            for (key in keys) {
                val list = map.getOrPut(key) { mutableListOf() }
                if (list.any { it.first.substringBefore('?') == url.substringBefore('?') }) continue
                if (list.size < 8) list.add(url to song.album.takeIf { it.isNotBlank() })
            }
        }
        return map
    }
}
