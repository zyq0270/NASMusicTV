package com.nasmusic.tv.backend.photo

import com.nasmusic.tv.backend.BackendAdapter
import com.nasmusic.tv.backend.network.DeezerBackdropService
import com.nasmusic.tv.backend.network.netease.NeteaseOpenApi
import com.nasmusic.tv.data.model.ArtistCoverTier
import com.nasmusic.tv.data.model.ArtistGroup
import com.nasmusic.tv.data.model.ArtistPhoto
import com.nasmusic.tv.data.model.ArtistPhotoSource
import com.nasmusic.tv.data.model.ArtistPortraitRef
import com.nasmusic.tv.data.model.BackendArtistPhoto
import com.nasmusic.tv.data.model.PhotoCarouselPolicy
import com.nasmusic.tv.data.model.PhotoQuality
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.util.ArtistSplitter
import com.nasmusic.tv.util.rethrowIfCancellation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 写真模式专用候选链（开发方案 §4.3 / §12.3）。
 *
 * 与「头像链」（`ArtistCoverResolver`）**刻意分开**：头像链的目标是「覆盖率」（网易方图排第一），
 * 写真链的目标是「人像 + 大图优先」，排序与阈值完全不同，复用它等于把 512 的小图挡在大图前面。
 *
 * 链路口径（按级收集、**不短路**，§13.2 A21）：
 * ```
 * ① 后端多图端点 quality=HIGH（Jellyfin Primary 1280）          → HIGH
 * ② Deezer artistImageUrl（picture_xl，只走 search→artist）    → HIGH
 * ③ 后端 MEDIUM（Jellyfin Backdrop / Subsonic 大图 / 已解析头像 512）→ MEDIUM
 * ④ 网易 img1v1Url / 酷狗歌手图                                 → LOW
 * ⑤ 专辑封面 / 歌曲封面 / iTunes                                → ALBUM（不进写真，直接丢弃）
 * ```
 * 每位艺人收集到的候选按 `(quality.rank, sourceRank, 收集顺序)` 稳定排序后取前
 * [PhotoCarouselPolicy.MAX_PER_ARTIST] 张 —— 命中不短路，是为了让「单人多图轮播」与
 * 「合唱穿插」都有素材（§6.6 / §9.1）。
 *
 * 并发 ≤ [CONCURRENCY]、单源 [SOURCE_TIMEOUT_MS] 超时、按艺人内存缓存
 * （[CACHE_CAPACITY] 位，key = normalizeKey），失败 URL 连续 [FAIL_LIMIT] 次进黑名单。
 * 所有外部源都是「尽力而为」：失败只丢该源，⛔ 绝不抛到播放／歌词链。
 *
 * @param backendProvider 当前后端（未连接返回 null）
 * @param portraitLookup 已解析头像快查（[ArtistPortraitRef] 带来源等级，写真链按等级映射质量）
 * @param neteaseProvider 网易云免鉴权客户端（未初始化返回 null）
 * @param kugouImage 酷狗歌手图（复用 `ArtistCoverResolver` 的同一条解析）
 * @param deezer Deezer 艺人图（写真链只取 `artistImageUrl`）
 */
class ArtistPhotoResolver(
    private val backendProvider: () -> BackendAdapter?,
    private val portraitLookup: (artistKey: String, artistId: String?) -> ArtistPortraitRef?,
    private val neteaseProvider: () -> NeteaseOpenApi?,
    private val kugouImage: suspend (String) -> String?,
    private val deezer: DeezerBackdropService,
) {
    companion object {
        private const val TAG = "PhotoResolver"

        /** 单源超时：Deezer 自身 2.5s，写真链这一跳同样按 2.5s 计（§12.3 S2）。 */
        private const val SOURCE_TIMEOUT_MS = 2_500L

        /** 同一 URL 连续失败多少次后本次进程内不再使用。 */
        private const val FAIL_LIMIT = 3

        /** 内存缓存位上限（按艺人）。 */
        private const val CACHE_CAPACITY = 32

        /** 合唱逐艺人并发上限。 */
        private const val CONCURRENCY = 2

        /**
         * 单源内部的稳定排序次级键（同质量档内先信后端、再信 Deezer、再信小图）。
         * 只在「质量档相同」时起作用，不改变质量优先的总序。
         */
        private fun sourceRank(source: ArtistPhotoSource): Int = when (source) {
            ArtistPhotoSource.BACKEND_PRIMARY -> 0
            ArtistPhotoSource.DEEZER_ARTIST -> 1
            ArtistPhotoSource.BACKEND_PORTRAIT -> 2
            ArtistPhotoSource.BACKEND_BACKDROP -> 3
            ArtistPhotoSource.NETEASE_AVATAR -> 4
            ArtistPhotoSource.KUGOU_AVATAR -> 5
            ArtistPhotoSource.ALBUM_COVER -> 6
        }
    }

    /** key = normalizeKey(艺人)，value = 已排序裁剪的候选（非空才入缓存）。 */
    private val cache = PhotoLruCache(CACHE_CAPACITY)

    /** URL → 连续失败次数；达到 [FAIL_LIMIT] 后本次进程内跳过（§4.6 黑名单）。 */
    private val failureCounts = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /**
     * 按歌曲解析写真候选：每位艺人一组，组内已排序、已去重、≤ MAX_PER_ARTIST 张。
     *
     * 群星 / 合辑署名被过滤；全部艺人无图 ⇒ 返回 `emptyList()`（UI 显示「暂无写真」占位）。
     */
    suspend fun resolve(song: Song): List<ArtistGroup> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val artists = candidateArtists(song.artist)
        if (artists.isEmpty()) {
            AppLog.i(TAG, "song=${song.id} artists=[] skipped=no-candidate ms=0")
            return@withContext emptyList()
        }
        // artistId 只在「整串就是一位艺人」时才可信（见 trustedArtistId）
        val artistId = trustedArtistId(song)
        val permits = Semaphore(CONCURRENCY)
        val groups = coroutineScope {
            artists.map { (key, name) ->
                async {
                    permits.withPermit {
                        // 单个艺人的意外故障不得连累其它艺人（也不许打断播放/歌词链）
                        try {
                            resolveArtist(key, name, artistId)
                        } catch (e: Exception) {
                            e.rethrowIfCancellation()
                            AppLog.w(TAG, "artist=$name failed: ${e.message?.take(60)}")
                            null
                        }
                    }
                }
            }.awaitAll()
        }.filterNotNull()

        AppLog.i(
            TAG,
            "song=${song.id} artists=${groups.map { it.artistKey }} " +
                "counts=${groups.map { it.photos.size }} " +
                "hit=${groups.flatMap { group -> group.photos.map { it.source } }.distinct()} " +
                "ms=${System.currentTimeMillis() - startedAt}"
        )
        groups
    }

    /** 清空按艺人的内存缓存（切换后端 / 换账号时调用）。 */
    fun clearCache() = cache.clear()

    /**
     * 上报「这张图加载失败」（UI 侧 Coil 失败时调用）。
     *
     * 同一 URL 连续 [FAIL_LIMIT] 次失败后，本次进程内不再把它排进候选，避免轮播反复闪图。
     */
    fun reportFailedUrl(url: String) {
        if (url.isBlank()) return
        val count = failureCounts.merge(url, 1) { previous, one -> previous + one } ?: 1
        if (count >= FAIL_LIMIT) {
            AppLog.w(TAG, "url blacklisted after $count failures: ${url.take(80)}")
        }
    }

    /** 该 URL 是否已进黑名单（单测与诊断用）。 */
    internal fun isBlacklisted(url: String): Boolean = (failureCounts[url] ?: 0) >= FAIL_LIMIT

    /**
     * 拆名 → 去掉集合名 → normalizeKey 去重 → 截断到 [PhotoCarouselPolicy.MAX_ARTISTS]，保持 split 原顺序。
     *
     * 返回 `(归一化键, 展示名)`；展示名保留 split 后的原始大小写，供 UI 与日志使用。
     */
    internal fun candidateArtists(artist: String): List<Pair<String, String>> {
        // split 为空（artist 字段本身为空/全空白）时退化为原始串，仍为空则无候选
        val raw = ArtistSplitter.split(artist).ifEmpty { listOf(artist) }
        val seen = LinkedHashSet<String>()
        val out = mutableListOf<Pair<String, String>>()
        for (part in raw) {
            val name = part.trim()
            if (name.isBlank()) continue
            val key = ArtistSplitter.normalizeKey(name)
            if (key.isBlank() || key in ArtistNameFilters.SET_ARTIST_NAMES) continue
            if (!seen.add(key)) continue
            out.add(key to name)
            if (out.size >= PhotoCarouselPolicy.MAX_ARTISTS) break
        }
        return out
    }

    /**
     * artistId 规则（§12.3）：**只有整串就是一位艺人**、且 id 不含 `|` 时才可交给后端 id 端点。
     *
     * 合唱拆分后的 id 历史上是 `id|名字`，配到别的艺人名上会取错人的图 ——
     * ⛔ 绝不把 A 的 id 配 B 的名字；这类歌曲只走名字缓存与在线源。
     */
    internal fun trustedArtistId(song: Song): String? {
        val raw = song.artistId?.trim().orEmpty()
        if (raw.isBlank()) return null
        // 半角与全角竖线都视为「复合 id」标记
        if ('|' in raw || '\uFF5C' in raw) return null
        if (ArtistSplitter.split(song.artist).size != 1) return null
        return raw
    }

    /** 单艺人：按级收集 → 排序 → 去重 → 裁剪；无图返回 null（该艺人不进池）。 */
    private suspend fun resolveArtist(
        artistKey: String,
        artistName: String,
        artistId: String?,
    ): ArtistGroup? {
        cache.get(artistKey)?.takeIf { it.isNotEmpty() }?.let { cached ->
            return ArtistGroup(artistKey, artistName, cached)
        }

        val collected = mutableListOf<ArtistPhoto>()
        fun add(url: String?, source: ArtistPhotoSource, quality: PhotoQuality) {
            val clean = url?.trim().orEmpty()
            // B1-07 教训：JSON null 会被拼成字符串 "null"，不能当成有效 URL
            if (clean.isBlank() || clean == "null") return
            if (isBlacklisted(clean)) {
                AppLog.d(TAG, "skip blacklisted url source=$source artist=$artistName")
                return
            }
            collected += ArtistPhoto(
                artistKey = artistKey,
                artistName = artistName,
                url = clean,
                source = source,
                quality = quality,
            )
        }

        // ① 后端多图端点：HIGH（Jellyfin Primary 1280）/ MEDIUM（Backdrop / Subsonic 大图）
        val adapter = backendProvider()
        if (adapter != null) {
            val backendPhotos: List<BackendArtistPhoto> =
                attempt(artistName, "backend") {
                    adapter.getArtistPhotoUrls(artistId, artistName)
                } ?: emptyList()
            backendPhotos.forEach { photo ->
                val source = when (photo.quality) {
                    PhotoQuality.HIGH -> ArtistPhotoSource.BACKEND_PRIMARY
                    // BackendArtistPhoto 只带 quality（§12.1），MEDIUM 档统一记为「头像」；
                    // Jellyfin 的 Backdrop 也在这一档，两者同质量、排序无差别。
                    PhotoQuality.MEDIUM -> ArtistPhotoSource.BACKEND_PORTRAIT
                    PhotoQuality.LOW -> ArtistPhotoSource.BACKEND_PORTRAIT
                    PhotoQuality.ALBUM -> ArtistPhotoSource.ALBUM_COVER
                }
                add(photo.url, source, photo.quality)
            }
        }

        // ② Deezer：picture_xl → HIGH（只走 search→artist 精简路径，不拉 albums）
        add(
            attempt(artistName, "deezer") { deezer.artistImageUrl(artistName) },
            ArtistPhotoSource.DEEZER_ARTIST,
            PhotoQuality.HIGH,
        )

        // ③ 已解析头像（后端 512 → MEDIUM；网易/酷狗 → LOW；iTunes/歌曲封面 → ALBUM）
        val portrait = attempt(artistName, "portrait-cache") {
            portraitLookup(artistKey, artistId)
        }
        if (portrait != null) {
            val source = when (portrait.tier) {
                ArtistCoverTier.BACKEND -> ArtistPhotoSource.BACKEND_PORTRAIT
                ArtistCoverTier.NETEASE -> ArtistPhotoSource.NETEASE_AVATAR
                ArtistCoverTier.KUGOU -> ArtistPhotoSource.KUGOU_AVATAR
                // 人像属性不稳定 / 明确不是艺人照片 ⇒ ALBUM 档，末尾会被丢弃
                ArtistCoverTier.ITUNES -> ArtistPhotoSource.ALBUM_COVER
                ArtistCoverTier.SONG_COVER -> ArtistPhotoSource.ALBUM_COVER
            }
            val quality = when (portrait.tier) {
                ArtistCoverTier.BACKEND -> PhotoQuality.MEDIUM
                ArtistCoverTier.NETEASE, ArtistCoverTier.KUGOU -> PhotoQuality.LOW
                ArtistCoverTier.ITUNES, ArtistCoverTier.SONG_COVER -> PhotoQuality.ALBUM
            }
            add(portrait.url, source, quality)
        }

        // ④ 网易 / 酷狗：方形小图 → LOW（只用于 PHOTO_CARD，不放大满屏）
        add(
            attempt(artistName, "netease") { neteaseProvider()?.artistImageUrl(artistName) },
            ArtistPhotoSource.NETEASE_AVATAR,
            PhotoQuality.LOW,
        )
        add(
            attempt(artistName, "kugou") { kugouImage(artistName) },
            ArtistPhotoSource.KUGOU_AVATAR,
            PhotoQuality.LOW,
        )

        val photos = collected
            // ⑤ ALBUM 档永远不进写真（只有真实人像才配满屏/卡片）
            .filter { it.quality != PhotoQuality.ALBUM }
            .mapIndexed { index, photo -> index to photo }
            .sortedWith(
                compareBy(
                    { it.second.quality.rank },
                    { sourceRank(it.second.source) },
                    { it.first },
                )
            )
            .map { it.second }
            // 同一张图的不同尺寸（如 Jellyfin Primary 1280 / 512）只留排序更优的那张
            .distinctBy { it.url.substringBefore('?') }
            .take(PhotoCarouselPolicy.MAX_PER_ARTIST)

        if (photos.isEmpty()) {
            AppLog.d(TAG, "artist=$artistName no portrait resolved (sources tried: backend/deezer/netease/kugou)")
            return null
        }
        cache.put(artistKey, photos)
        return ArtistGroup(artistKey, artistName, photos)
    }

    /**
     * 单源尝试：吞异常、按 [SOURCE_TIMEOUT_MS] 超时。
     *
     * ⚠️ 只吞「源故障」；[kotlinx.coroutines.CancellationException]（切歌取消）必须继续上抛。
     */
    private suspend fun <T> attempt(
        artistName: String,
        source: String,
        block: suspend () -> T?,
    ): T? = try {
        withTimeoutOrNull(SOURCE_TIMEOUT_MS) { block() }
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        AppLog.w(TAG, "source=$source artist=$artistName failed: ${e.message?.take(60)}")
        null
    }

    /**
     * 纯 JVM 的按艺人 LRU（[PhotoLruCache] 的容量由 [CACHE_CAPACITY] 给定）。
     *
     * ⚠️ 不用 `android.util.LruCache`：写真解析器的单测要求「纯 JVM、无 Android 依赖」（§12.9），
     * 而 Android 的 LruCache 在普通 JUnit 下只是一个返回默认值的桩（缓存被静默关掉，
     * 缓存 bug 永远测不出来）。语义仍是「访问顺序淘汰、容量 32」。
     */
    private class PhotoLruCache(capacity: Int) {
        private val map = object : LinkedHashMap<String, List<ArtistPhoto>>(capacity, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, List<ArtistPhoto>>?,
            ): Boolean = size > capacity
        }

        @Synchronized
        fun get(key: String): List<ArtistPhoto>? = map[key]

        @Synchronized
        fun put(key: String, value: List<ArtistPhoto>) {
            map[key] = value
        }

        @Synchronized
        fun clear() = map.clear()
    }
}
