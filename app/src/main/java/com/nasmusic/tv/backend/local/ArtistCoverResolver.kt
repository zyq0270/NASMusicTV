package com.nasmusic.tv.backend.local

import com.nasmusic.tv.data.model.Artist
import com.nasmusic.tv.data.model.ArtistCoverTier
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.util.ArtistSplitter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * 艺术家封面异步解析器
 *
 * 为缺少封面的艺术家按完整优先级链解析头像：
 *
 * **Jellyfin 层**（由 [com.nasmusic.tv.backend.impl.JellyfinAdapter.getArtists] 构造）：
 * 0a. Jellyfin Primary 图片 tag → 带 tag 的精确 URL
 * 0b. Jellyfin Backdrop 图片 → Backdrop URL
 * 0c. 以上均无 → coverUrl = null，交给本解析器
 *
 * **解析链**（本解析器）：
 * 1. 网易云音乐 API — 按 artist 搜歌手头像（华语歌手覆盖率最高；用户指定顺序第 1 位）
 * 2. **NAS 后端直取艺人头像** —— [portraitLookup]，Jellyfin `/Items/{id}/Images` 的
 *    Primary、Subsonic/Navidrome 的 `getArtistInfo2.largeImageUrl` / `artistImageUrl`。
 *    只在后端已连接时可用；未连接或取不到则自动落到下一级。
 * 3. 酷狗音乐 API — 按 artist 搜歌手头像
 * 4. iTunes — 按 artist 搜艺术家图片（欧美歌手命中率高）
 * 5. 该艺术家名下第一首有封面的歌曲封面（预构建索引 O(1) 查找）—— 兜底
 *
 * **P4 补充通道**（[resolveSongCoversOnly]）：
 * 当在线源尝试次数耗尽后，每次歌曲库更新仍会重新用 P4 匹配新加载的歌曲封面。
 *
 * **UI 层**：以上均未命中时显示首字母占位。
 *
 * 只处理 coverUrl 为 null 的艺术家；已有封面的跳过。
 * 解析结果通过回调更新到 artist 列表。
 *
 * @param portraitLookup 后端直取艺人头像（artistId, artistName）→ URL；
 *        后端未连接或该艺人无头像时返回 null。默认 null = 不启用这一级。
 * @param coverChainOverride 覆盖优先级链（单测注入用）；默认 null = 生产链
 *        （网易云 → NAS 后端直取 → 酷狗 → iTunes），行为完全不变。
 */
class ArtistCoverResolver(
    private val client: OkHttpClient,
    /**
     * 是否启用在线源（网易云/酷狗/iTunes）。
     *
     * 生产恒为 true。单测置 false 可验证「NAS 后端级」的短路/降级语义，
     * ⛔ 单测不依赖任何第三方端点的联通性（公共接口随时可能不可达）。
     */
    private val enableOnlineSources: Boolean = true,
    /**
     * 后端直取艺人头像（artistId, artistName）→ URL；未注入 = 不启用这一级。
     */
    private val portraitLookup: (suspend (artistId: String, artistName: String) -> String?)? = null,
    /**
     * 逐 artist 节流间隔（ms）：只在本次**确要**对在线源/后端发请求前调用
     * （被熔断跳过、将走本地 P4 兜底的条目不再白等）。缺省 2s + [0,3s) 随机；
     * 单测注入 0 避免真睡（CoverResolveScope 是真实 IO 线程池，runTest 虚拟时间盖不住）。
     */
    private val throttleDelayMs: () -> Long = { Random.nextInt(2000, 5001).toLong() },
    /**
     * 艺人头像优先级链覆盖（m8 可注入）：有序列表，元素逐个尝试，先返回非空 URL 的
     * 元素胜出、其后元素**不再调用**（短路）。默认 `null` = 生产链
     * （网易云 → NAS 后端直取 → 酷狗 → iTunes，见 [resolveArtistCover]），行为完全不变。
     * ⚠️ Kotlin 构造参数默认值引用不到实例成员（生产链依赖 client / portraitLookup），
     * 故以 null 作「用生产链」的缺省哨兵 —— 既有调用点零改动。
     *
     * 元素签名只带 artistName（网易云/酷狗/iTunes 都按名搜）⇒ 只作用于单曲解析
     * [resolveArtistCover]；注入元素来源不明，命中一律按 [ArtistCoverTier.SONG_COVER] 档
     * （isPortrait = false ⇒ 下游不会把它当真头像落盘）。
     * ⛔ 批量 [resolveCovers] **不**消费本参数：它带逐源熔断计数与在线源开关门控，
     * 抽成通用链会实质改变行为（保持内联实现）。
     */
    private val coverChainOverride: List<suspend (artistName: String) -> String?>? = null,
) {
    companion object {
        private const val TAG = "ArtistCoverResolver"
        /** 网易云音乐搜索 API（歌手：type=100） */
        private const val NETEASE_SEARCH_URL = "https://music.163.com/api/search/get/web"
        /** 酷狗音乐歌手搜索 API */
        private const val KUGOU_SEARCH_URL = "https://msearch.kugou.com/api/v3/search/singer"
        /** iTunes Search API 端点 */
        private const val ITUNES_SEARCH_URL = "https://itunes.apple.com/search"
        /** 并发解析上限（避免请求过猛） */
        // v2.39.47（所有者指定）：CPU/耗电治理 —— 并发降为 1（串行），
        // **每解析一个艺术家前等 2~5 秒**（原 5 并发 + 150ms 错峰 = 首刷风暴，
        // 1299 艺术家 × 4 次 HTTP 连发 → GC churn + 238% CPU）。解析是持续工作，降到低频。
        private const val MAX_CONCURRENT = 1

    /** UI 批次回调大小（每解析满 N 个回调一次；与并发数解耦） */
    private const val CALLBACK_BATCH = 5

    /** 单源连续无命中熔断阈值：达到后本轮跳过该源（防被限流的第三方连坐轰炸） */
    private const val SOURCE_FAIL_LIMIT = 8
    }

    /**
     * 单曲级艺术家封面 URL 解析（暴露现有私有的网易/酷狗/iTunes 链）。
     *
     * 用于下载流程的 [com.nasmusic.tv.backend.download.CoverFileWriter.writeArtistCover]：
     * 在不调用批量 [resolveCovers] 的前提下获取单歌手的封面 URL。
     *
     * 优先级链与 [resolveCovers] 一致：网易云 → NAS 后端头像 → 酷狗 → iTunes
     *（不含 P4 歌曲兜底，因为单曲流程下游会自己用 song.coverUrl 兜底）。
     *
     * @param artistId 后端 artist id；为空则跳过「NAS 后端直取」这一级
     */
    suspend fun resolveArtistCoverUrl(name: String, artistId: String = ""): String? =
        resolveArtistCover(name, artistId)?.url

    /** [resolveArtistCoverUrl] 的带等级版本：调用方据此判断能否写持久缓存。 */
    suspend fun resolveArtistCover(name: String, artistId: String = ""): ResolvedArtistCover? =
        withContext(CoverResolveScope.dispatcher) {
            if (name.isBlank()) return@withContext null
            // m8：注入链（单测用）优先 —— 注入元素来源不明，命中一律按 SONG_COVER 档
            //（isPortrait = false ⇒ 下游不会把注入源的结果当真头像落盘）。
            coverChainOverride?.let { chain ->
                return@withContext firstChainHit(name, chain) { ArtistCoverTier.SONG_COVER }
            }
            // 生产链：与 [resolveCovers] 的 P0→P0.5→P1→P2 同序（不含 P4 歌曲兜底）。
            // 单曲链此前无节流，ArtistList 每张可见卡都会在串行 worker 上 0 间隔连发网络请求。
            // 只在生产链（注入链已在上方提前返回、生产 enableOnlineSources 恒 true）首个网络解析前等一次；
            // 测试走注入链或注入 throttleDelayMs = { 0L } 时不会真睡。
            if (enableOnlineSources) {
                delay(throttleDelayMs())
            }
            firstChainHit(name, productionCoverChain(artistId)) { index ->
                when (index) {
                    0 -> ArtistCoverTier.NETEASE
                    1 -> ArtistCoverTier.BACKEND
                    2 -> ArtistCoverTier.KUGOU
                    else -> ArtistCoverTier.ITUNES
                }
            }
        }

    /**
     * 生产优先级链（单曲路径）：网易云 → NAS 后端直取 → 酷狗 → iTunes。
     *
     * 与 [resolveCovers] 的 P0→P0.5→P1→P2 同序（顺序的唯一事实源就在这张表里）；
     * 「NAS 后端直取」按调用点传入的 artistId 闭包（其余三级都按名搜，无需 id）。
     */
    private fun productionCoverChain(artistId: String): List<suspend (artistName: String) -> String?> =
        listOf(
            { artistName -> resolveNeteaseArtistCover(artistName) },
            { artistName -> resolveBackendPortrait(artistId, artistName) },
            { artistName -> resolveKugouArtistCover(artistName) },
            { artistName -> resolveItunesArtistCover(artistName) }
        )

    /**
     * 逐元素短路尝试链：先返回非空 URL 的元素胜出，其后元素**不再调用**。
     *
     * 异常一律吞掉（与生产各源「故障不阻断头像解析」口径一致）；
     * 命中的等级由 [tierAt] 按元素下标给出（生产链下标 ↔ 等级一一对应）。
     */
    private suspend fun firstChainHit(
        name: String,
        chain: List<suspend (artistName: String) -> String?>,
        tierAt: (Int) -> ArtistCoverTier
    ): ResolvedArtistCover? {
        for ((index, element) in chain.withIndex()) {
            val url = try {
                element(name)?.takeIf { it.isNotBlank() }
            } catch (e: Exception) {
                AppLog.w(TAG, "coverChain element #$index failed for '$name': ${e.message?.take(50)}")
                null
            }
            if (url != null) {
                return ResolvedArtistCover(url, tierAt(index))
            }
        }
        return null
    }

    /** 解析结果 + 来源等级（等级决定能否写持久缓存，见 [ArtistCoverTier.isPortrait]）。 */
    data class ResolvedArtistCover(val url: String, val tier: ArtistCoverTier)

    /**
     * 第二级：NAS 后端直取艺人头像（排在网易云之后的第 2 位；生产链见 [productionCoverChain]）。
     *
     * 后端未连接 / [portraitLookup] 未注入 / 该艺人后端无头像时返回 null，
     * 由调用方落到下一级酷狗。异常一律吞掉 —— 后端故障不该阻断头像解析。
     */
    private suspend fun resolveBackendPortrait(artistId: String, artistName: String): String? {
        val lookup = portraitLookup ?: return null
        if (artistId.isBlank()) return null
        return try {
            lookup(artistId, artistName)?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            AppLog.w(TAG, "resolveBackendPortrait failed for '$artistName': ${e.message?.take(50)}")
            null
        }
    }

    /**
     * 批量解析艺术家封面，对缺少封面的艺术家按优先级链尝试解析。
     *
     * 优先级链：网易云音乐 → NAS 后端直取 → 酷狗音乐 → iTunes → 该艺术家歌曲封面 → 首字母占位（UI 层）。
     *
     * @param artists 当前艺术家列表
     * @param allSongs 全量歌曲列表（NAS + 本地 + 百度），用于 P4 歌曲封面兜底
     * @param onUpdated 每次解析到一个更好的封面时回调，参数为更新后的完整艺术家列表
     */
    suspend fun resolveCovers(
        artists: List<Artist>,
        allSongs: List<Song>,
        onUpdated: (List<Artist>) -> Unit
    ) = withContext(CoverResolveScope.dispatcher) {
        // P2 修复（2026-09-22 审查）：原实现逐个艺术家串行发最多 3 个阻塞 HTTP 请求
        //（MAX_CONCURRENT=5 实为回调批次大小而非并发，命名误导）——大曲库首刷可达
        // 上千次串行第三方请求，分钟级且易触发限流。改为：
        //   并发池（MAX_CONCURRENT 并发）+ 每槽 150ms 起步节流 + 单源连续 8 次无命中
        //   熔断冷却 + 批次回调语义保留（满 CALLBACK_BATCH 回调一次 + 最终回调）。
        var updatedArtists = artists
        var processed = 0

        // 预构建 P4 索引：normalizeKey(artistName) → 第一首有封面歌曲的 coverUrl
        // O(songs) 构建一次，后续每个艺术家 O(1) 查找（旧实现 O(artists × songs) 遍历）
        val songCoverByArtist = buildSongCoverIndex(allSongs)

        val pending = artists.filter {
            it.coverUrl == null && !it.id.startsWith("local_") && it.name.isNotBlank()
        }
        val neteaseFails = AtomicInteger(0)
        val kugouFails = AtomicInteger(0)
        val itunesFails = AtomicInteger(0)
        // NAS 后端头像级同样做熔断：后端未连接 / 不支持时不必对每个艺人白发请求
        val portraitFails = AtomicInteger(0)
        val updateMutex = Mutex()
        val permits = Semaphore(MAX_CONCURRENT)
        val totalPending = pending.size

        coroutineScope {
            for (artist in pending) {
                launch {
                    permits.withPermit {
                        val artistName = artist.name.trim()

                        // 节流只在本次确要对在线源/后端发请求时才等：全部被熔断跳过
                        // （将落到 P4 歌曲封面本地兜底）的条目不再空转等 2~5 秒。
                        // 时长口径不变 —— 只是挪到「是否真打网络」判定之后（条件与下方各级一致）。
                        val willHitNetwork =
                            (enableOnlineSources && neteaseFails.get() < SOURCE_FAIL_LIMIT) ||
                                portraitFails.get() < SOURCE_FAIL_LIMIT ||
                                (enableOnlineSources && kugouFails.get() < SOURCE_FAIL_LIMIT) ||
                                (enableOnlineSources && itunesFails.get() < SOURCE_FAIL_LIMIT)
                        if (willHitNetwork) {
                            // v2.39.47：每个艺术家解析前等 2~5 秒（串行池下即逐 artist 间隔）
                            delay(throttleDelayMs())
                        }

                        // P0 网易云 → P0.5 NAS 后端直取 → P1 酷狗 → P2 iTunes：单源连续
                        // SOURCE_FAIL_LIMIT 次无命中则本轮熔断（不再对被限流的源连坐轰炸）
                        var resolvedUrl: String? = null
                        var resolvedTier: ArtistCoverTier = ArtistCoverTier.SONG_COVER
                        if (enableOnlineSources && neteaseFails.get() < SOURCE_FAIL_LIMIT) {
                            resolvedUrl = resolveNeteaseArtistCover(artistName)
                            if (resolvedUrl == null) {
                                neteaseFails.incrementAndGet()
                            } else {
                                neteaseFails.set(0)
                                resolvedTier = ArtistCoverTier.NETEASE
                            }
                        }
                        if (resolvedUrl == null && portraitFails.get() < SOURCE_FAIL_LIMIT) {
                            resolvedUrl = resolveBackendPortrait(artist.id, artistName)
                            if (resolvedUrl == null) {
                                portraitFails.incrementAndGet()
                            } else {
                                portraitFails.set(0)
                                resolvedTier = ArtistCoverTier.BACKEND
                            }
                        }
                        if (resolvedUrl == null && enableOnlineSources && kugouFails.get() < SOURCE_FAIL_LIMIT) {
                            resolvedUrl = resolveKugouArtistCover(artistName)
                            if (resolvedUrl == null) {
                                kugouFails.incrementAndGet()
                            } else {
                                kugouFails.set(0)
                                resolvedTier = ArtistCoverTier.KUGOU
                            }
                        }
                        if (resolvedUrl == null && enableOnlineSources && itunesFails.get() < SOURCE_FAIL_LIMIT) {
                            resolvedUrl = resolveItunesArtistCover(artistName)
                            if (resolvedUrl == null) {
                                itunesFails.incrementAndGet()
                            } else {
                                itunesFails.set(0)
                                resolvedTier = ArtistCoverTier.ITUNES
                            }
                        }
                        // P4: 该艺术家名下第一首有封面的歌曲封面（O(1) 查找预构建索引）
                        if (resolvedUrl == null) {
                            resolvedUrl = songCoverByArtist[ArtistSplitter.normalizeKey(artistName)]
                            resolvedTier = ArtistCoverTier.SONG_COVER
                        }

                        if (resolvedUrl != null) {
                            val url = resolvedUrl
                            val tier = resolvedTier
                            updateMutex.withLock {
                                val idx = updatedArtists.indexOfFirst { it.id == artist.id }
                                if (idx >= 0) {
                                    updatedArtists = updatedArtists.toMutableList().apply {
                                        this[idx] = artist.copy(coverUrl = url, coverTier = tier)
                                    }
                                    processed++
                                    // 每 CALLBACK_BATCH 个回调一次，避免频繁更新 UI
                                    if (processed % CALLBACK_BATCH == 0) {
                                        onUpdated(updatedArtists)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 最终回调
        if (processed > 0) {
            onUpdated(updatedArtists)
        }

        AppLog.d(TAG, "resolveCovers: processed=$processed/$totalPending, songCoverMap=${songCoverByArtist.size}")
    }

    /**
     * 仅用 P4 歌曲封面兜底（不调在线源），用于在线源已耗尽但歌曲库有新数据时的补充解析。
     *
     * 当 [resolveCovers] 因 [com.nasmusic.tv.ui.viewmodel.MainViewModel.artistCoverMaxAttempts]
     * 限制不再对某艺术家调用在线源时，此方法在每次歌曲库更新后重新扫描，确保 P4 能命中
     * 新加载的歌曲封面。不消耗在线源尝试次数。
     */
    suspend fun resolveSongCoversOnly(
        artists: List<Artist>,
        allSongs: List<Song>,
        onUpdated: (List<Artist>) -> Unit
    ) = withContext(CoverResolveScope.dispatcher) {
        if (allSongs.isEmpty()) return@withContext

        val songCoverByArtist = buildSongCoverIndex(allSongs)
        var updatedArtists = artists
        var processed = 0

        for (artist in artists) {
            if (artist.coverUrl != null) continue
            if (artist.id.startsWith("local_")) continue

            val key = ArtistSplitter.normalizeKey(artist.name.trim())
            val resolvedUrl = songCoverByArtist[key]

            if (resolvedUrl != null) {
                val idx = updatedArtists.indexOfFirst { it.id == artist.id }
                if (idx >= 0) {
                    updatedArtists = updatedArtists.toMutableList().apply {
                        this[idx] = artist.copy(coverUrl = resolvedUrl)
                    }
                    processed++
                    if (processed % CALLBACK_BATCH == 0) {
                        onUpdated(updatedArtists)
                    }
                }
            }
        }

        if (processed > 0) {
            onUpdated(updatedArtists)
        }

        AppLog.d(TAG, "resolveSongCoversOnly: processed=$processed, songCoverMap=${songCoverByArtist.size}")
    }

    /**
     * 从全量歌曲构建 P4 索引：normalizeKey(artistName) → 第一首有封面歌曲的 coverUrl。
     * 只保留每个艺术家名下第一首有封面的歌曲，避免重复。
     */
    private fun buildSongCoverIndex(allSongs: List<Song>): Map<String, String> {
        val map = mutableMapOf<String, String>()
        for (song in allSongs) {
            if (song.coverUrl == null || song.artist.isBlank()) continue
            val key = ArtistSplitter.normalizeKey(song.artist)
            if (key.isNotBlank() && key !in map) {
                map[key] = song.coverUrl
            }
        }
        return map
    }

    /**
     * P3: iTunes Search API 在线艺术家封面（欧美歌手命中率高，中文歌手低）
     *
     * 请求：GET https://itunes.apple.com/search?term={artist}&entity=musicArtist&limit=1
     * 响应：JSON，results[0].artistLinkUrl 为艺术家页面 URL
     *       可从 artistLinkUrl 提取艺术家 ID，再获取图片
     *       或直接用 artworkUrl100（如果有）
     */
    private fun resolveItunesArtistCover(artistName: String): String? {
        if (artistName.isBlank()) return null
        return try {
            val query = java.net.URLEncoder.encode(artistName, "UTF-8")
            val url = "$ITUNES_SEARCH_URL?term=$query&entity=musicArtist&limit=1"
            val request = Request.Builder().url(url)
                .header("User-Agent", "NASMusicTV/1.0")
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val json = JSONObject(body)
                val results = json.optJSONArray("results") ?: return null
                if (results.length() == 0) return null
                val first = results.getJSONObject(0)
                // iTunes 音乐艺术家搜索结果中可能没有 artworkUrl100
                // 尝试从 artistLinkUrl 提取艺术家 ID，再获取图片
                val artworkUrl = first.optString("artworkUrl100", null)
                if (!artworkUrl.isNullOrBlank()) {
                    // 替换为更高分辨率
                    return artworkUrl.replace("100x100", "600x600")
                }
                // 尝试从 artistLinkUrl 提取艺术家 ID
                val artistLinkUrl = first.optString("artistLinkUrl", null)
                if (!artistLinkUrl.isNullOrBlank()) {
                    // 从 URL 提取艺术家 ID（格式：https://music.apple.com/us/artist/.../id123456）
                    val idMatch = Regex("/id(\\d+)").find(artistLinkUrl)
                    if (idMatch != null) {
                        val artistId = idMatch.groupValues[1]
                        // 获取艺术家详情（包含图片）
                        return getItunesArtistImage(artistId)
                    }
                }
                null
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "resolveItunesArtistCover failed for '$artistName': ${e.message?.take(50)}")
            null
        }
    }

    /**
     * 通过 iTunes 艺术家 ID 获取图片
     */
    private fun getItunesArtistImage(artistId: String): String? {
        return try {
            val url = "https://itunes.apple.com/lookup?id=$artistId&entity=musicArtist"
            val request = Request.Builder().url(url)
                .header("User-Agent", "NASMusicTV/1.0")
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val json = JSONObject(body)
                val results = json.optJSONArray("results") ?: return null
                if (results.length() == 0) return null
                val first = results.getJSONObject(0)
                val artworkUrl = first.optString("artworkUrl100", null) ?: return null
                // 替换为更高分辨率
                artworkUrl.replace("100x100", "600x600")
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "getItunesArtistImage failed for ID=$artistId: ${e.message?.take(50)}")
            null
        }
    }

    /**
     * P1: 网易云音乐搜索歌手头像（华语歌手覆盖率最高）。
     *
     * 请求：GET https://music.163.com/api/search/get/web?csrf_token=&s={artist}&type=100&offset=0&limit=10
     * 响应：JSON，result.artists[0].img1v1Url 为歌手头像（p1/p2/p3.music.126.net 域名）。
     */
    private fun resolveNeteaseArtistCover(artistName: String): String? {
        if (artistName.isBlank()) return null
        return try {
            val query = java.net.URLEncoder.encode(artistName, "UTF-8")
            val url = "$NETEASE_SEARCH_URL?csrf_token=&s=$query&type=100&offset=0&limit=10"
            val request = Request.Builder().url(url)
                .header("User-Agent", "NASMusicTV/1.0")
                .header("Referer", "https://music.163.com/")
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val json = JSONObject(body)
                val result = json.optJSONObject("result") ?: return null
                val artists = result.optJSONArray("artists") ?: return null
                if (artists.length() == 0) return null
                val first = artists.getJSONObject(0)
                // img1v1Url 为歌手头像（或 artist 名下的专辑封面）
                val avatar = first.optString("img1v1Url", null)
                if (avatar.isNullOrBlank()) return null
                // 网易云头像 URL 为 http://p1.music.126.net/...，转 https
                if (avatar.startsWith("http://")) avatar.replace("http://", "https://") else avatar
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "resolveNeteaseArtistCover failed for '$artistName': ${e.message?.take(50)}")
            null
        }
    }

    /**
     * P2: 酷狗音乐搜索歌手头像。
     *
     * `internal`（原 private）：沉浸页写真链复用同一条解析（`ArtistPhotoResolver.kugouImage`），
     * 避免第二份酷狗协议实现。⚠️ 阻塞调用，⛔ 只能在 IO 线程上调用。
     *
     * 请求：GET https://msearch.kugou.com/api/v3/search/singer?keyword={artist}&page=1&pagesize=10
     * 响应：JSON，data.info[0].img 为歌手头像。
     */
    internal fun resolveKugouArtistCover(artistName: String): String? {
        if (artistName.isBlank()) return null
        return try {
            val query = java.net.URLEncoder.encode(artistName, "UTF-8")
            val url = "$KUGOU_SEARCH_URL?keyword=$query&page=1&pagesize=10"
            val request = Request.Builder().url(url)
                .header("User-Agent", "NASMusicTV/1.0")
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val json = JSONObject(body)
                val data = json.optJSONObject("data") ?: return null
                val info = data.optJSONArray("info") ?: return null
                if (info.length() == 0) return null
                val first = info.getJSONObject(0)
                // B1-07：`optString(name, null)` 对 JSON null 返回字符串 "null"
                // （JSON.toString(JSONObject.NULL)），既让 `?:` 兜底永不执行，又会把
                // "null" 当成封面 URL 且挡住后续「用歌曲封面兜底」。
                fun str(key: String): String? =
                    if (first.has(key) && !first.isNull(key)) {
                        first.optString(key, "").takeIf { it.isNotBlank() && it != "null" }
                    } else null
                val avatar = str("img") ?: str("singer_img")
                if (avatar.isNullOrBlank()) return null
                // 确保 HTTPS
                if (avatar.startsWith("http://")) avatar.replace("http://", "https://") else avatar
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "resolveKugouArtistCover failed for '$artistName': ${e.message?.take(50)}")
            null
        }
    }

    /**
     * P4: 该艺术家名下第一首有封面的歌曲封面（兜底）。
     *
     * 在线源（网易云/酷狗/iTunes）全失败时，从全量歌曲里找该艺术家的第一首有封面歌曲。
     * 用 ArtistSplitter.normalizeKey 归一化匹配，兼容 "古天乐" 与 "古天乐 " 这类差异。
     *
     * 注意：[resolveCovers] 已改为使用预构建的 [buildSongCoverIndex] 进行 O(1) 查找，
     * 此方法保留供 [resolveArtistCoverUrl] 单曲流程或其他场景使用。
     *
     * @param allSongs 全量歌曲（NAS + 本地 + 百度）
     */
    private fun findArtistSongCover(artistName: String, allSongs: List<Song>): String? {
        if (artistName.isBlank() || allSongs.isEmpty()) return null
        val targetKey = ArtistSplitter.normalizeKey(artistName)
        if (targetKey.isBlank()) return null
        return allSongs.firstOrNull { song ->
            song.coverUrl != null &&
                song.artist.isNotBlank() &&
                ArtistSplitter.normalizeKey(song.artist) == targetKey
        }?.coverUrl
    }
}
