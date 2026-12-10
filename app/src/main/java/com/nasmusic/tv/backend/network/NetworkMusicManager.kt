package com.nasmusic.tv.backend.network

import com.nasmusic.tv.data.cache.CacheLimits
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.player.PlayUrlPrefetchScheduler
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.util.ArtistSplitter
import com.nasmusic.tv.util.rethrowIfCancellation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/** 纯预刷结果；失败时 [url] 可能仍保留未过期旧值，绝不表示已切换播放。 */
data class PrefetchResult(
    val status: PrefetchStatus,
    val url: String? = null,
)

enum class PrefetchStatus {
    UPDATED,
    ALREADY_FRESH,
    FAILED_RETRYABLE_OFFLINE,
    EXPIRED_URL,
    NOT_NETWORK_SONG,
    SERVICE_UNAVAILABLE,
}

/**
 * 网络音乐管理器
 *
 * 多源路由层：管理多个 [NetworkMusicService] 实现，按默认源路由请求。
 *
 * 设计要点：
 * - search 采用 fallback 策略：默认源失败时依次尝试其他源（双源都启用时 lx_http 恒先，
 *   见 [orderedServices] —— 所有者 2026-12 裁决「双开优先 LX」，搜索优先级与
 *   `providesCatalog` 解耦）
 * - resolvePlayUrl/resolveLyrics/resolveCoverUrl 不 fallback，按 song.networkSource 精确路由；
 *   取链失败时的跨源回退链（enhancer → Meting）只遍历**其余已启用**的兼容源，
 *   home 源被关闭不会中止回退（code review 二轮 F1）
 * - 默认源可通过 [setDefaultSource] 动态切换，由设置页面驱动
 *
 * v2.2.0 适配：手动 DI（在 NasMusicApp.onCreate 初始化），不使用 getInstance()
 */
class NetworkMusicManager(
    services: Map<String, NetworkMusicService>,
    private val defaultSourceProvider: () -> String,
    /**
     * 全局默认音质档位（同步读取）。由 NasMusicApp 注入
     * `{ appPreferences.getQualityTierSync() }`，与既有 provider 注入风格一致。
     */
    private val qualityTierProvider: () -> Int = { QualityTiers.AUTO },
    /**
     * 单曲音质覆盖查询（多码率方案 §2.3 两级模型）。
     * 返回 null 表示该曲无覆盖、回退全局默认。由 NasMusicApp 注入，
     * 避免 backend/network 反向依赖 data/prefs（见方案 §6.3）。
     */
    private val songQualityOverrideProvider: ((String, String) -> Int?)? = null,
    /** 可注入时钟用于 TTL 与旧 URL 保留测试；生产默认墙钟。 */
    private val nowMs: () -> Long = System::currentTimeMillis,
    /**
     * 三轮订正：洛雪取链增强层（方案 §4C 回退链 ②）。
     * 默认 null ⇒ 既有单测零改动；`NasMusicApp` 把同一个 `LxPlayUrlEnhancer`
     * 同时注入本 manager 与 `MetingApiService`。
     */
    private val enhancer: com.nasmusic.tv.backend.network.lx.PlayUrlEnhancer? = null,
) {

    companion object {
        private const val TAG = "NetworkMusicManager"
        /** 播放链接缓存过期时间（毫秒），5 分钟 */
        private const val PLAY_URL_CACHE_TTL_MS = 5 * 60 * 1000L
        // 艺人全量方案 §3.8 第 1 步：确认过的"假 302"负面判定，与直链缓存同 TTL（避免同一首反复探测）
        private const val DEAD_PROBE_TTL_MS = PLAY_URL_CACHE_TTL_MS

        /**
         * 跨源 fallback 的**稳定**尝试顺序。
         *
         * 只影响 `search` / `searchCoverUrl` / 跨源替换的尝试次序，不改变
         * `resolvePlayUrl` 按 `networkSource` 的精确路由。
         * ⚠️ 值必须与各服务的 `sourceId` 一致（`NetworkSongId.METING_SOURCE` /
         * `BaiduNetdiskService.sourceId` / `JamendoService.sourceId`）；
         * 未列出的新源排在最后并按 sourceId 字典序，保证顺序确定。
         * ⚠️ F2（code review 二轮）：lx_http 与 meting 同时启用时的先后不在本表决定，
         * 见 [orderedServices]（lx_http 恒先，与默认源无关）。
         */
        private val FALLBACK_SOURCE_ORDER = listOf(
            NetworkSongId.HTTP_API_SOURCE,
            NetworkSongId.METING_SOURCE,
            "baidu",
            "jamendo"
        )

        /**
         * F3（code review 二轮）：`networkId` 语义确为 **Meting 平台原生 id** 的源集合
         * （网易云 songmid / 酷狗 hash / migu copyrightId ……，见 `LxPlatformMap.MAP`）。
         *
         * 只有这些源的 id 才允许交给洛雪 enhancer / Meting 按 id 兜底解析：
         * Jamendo（trackId）/ 百度网盘（fsId）等整数 id 与平台 id 是两个命名空间，
         * 混用会把别人的 id 当 songmid 取链，解析出**另一首歌**并缓存播放（静默错歌）。
         * ⛔ 判据是**源类型**，不是 id 位数/形态猜测；新增平台 id 语义的源时在此登记。
         */
        private val PLATFORM_ID_SOURCES = setOf(
            NetworkSongId.HTTP_API_SOURCE,
            NetworkSongId.METING_SOURCE,
        )
    }

    /**
     * 内部可变 services Map（支持运行时注册/注销，例如百度网盘开关切换）。
     * 构造时拷贝传入的不可变 Map。
     */
    // 修复：原为普通 HashMap，主线程 register/unregister 与 IO 线程 resolvePlayUrl/search
    // 并发读写可能抛 ConcurrentModificationException。改用 ConcurrentHashMap。
    private val services: MutableMap<String, NetworkMusicService> =
        java.util.concurrent.ConcurrentHashMap(services)

    /**
     * 播放链接缓存条目
     * @param url 播放链接
     * @param timestamp 缓存时间戳（毫秒）
     */
    private data class CachedPlayUrl(
        val url: String,
        val timestamp: Long,
        /** 实际命中档位（降级时 ≠ 请求档位），随缓存一起复用避免重复降级探测 */
        val actualQuality: Int = QualityTiers.AUTO
    )

    /** 播放链接内存缓存：cacheKey → CachedPlayUrl（线程安全，resolvePlayUrl 在 IO 线程并发访问） */
    private val playUrlCache = ConcurrentHashMap<String, CachedPlayUrl>()

    /**
     * 负面探测缓存：cacheKey → 判定时间戳（§3.8 第 1 步）。
     * key 与 [playUrlKey] 同构（含档位）→ **切档位必然重探**，对齐验收 13。
     */
    private val deadProbeCache = ConcurrentHashMap<String, Long>()

    /** 每 cacheKey 一个在途标记；等待者复用同一次请求，tick 不会重叠。 */
    private val prefetchInFlight = ConcurrentHashMap<String, CompletableDeferred<PrefetchResult>>()

    /**
     * 播放直链缓存 key：`networkSource:networkPlatform:networkId:quality`。
     *
     * 音质参与缓存键，切档位不会串用旧直链（修 G1）。
     * ⚠️ G3-02：**平台也必须参与** —— 同一 `networkSource=meting` 下各平台的 networkId
     * 是平台自己的数字 id，netease/kuwo/migu 撞号即会命中同一条缓存（播放成另一首），
     * 负面探测也会串台把歌判死。取链本身已按 `song.networkPlatform` 快照（:517）。
     * 注意此处用冒号分隔，与下载主键 `ntwk_<source>_<id>:q<quality>`
     * （下划线 + 后缀）属于两个独立命名空间，不要试图统一。
     */
    private fun playUrlKey(song: Song, quality: Int): String =
        "${song.networkSource}:${song.networkPlatform ?: "-"}:${song.networkId}:$quality"

    /**
     * 有效档位解析（两级模型）：单曲覆盖优先，回退全局默认。
     */
    /**
     * 有效档位解析（两级模型）：单曲覆盖优先，回退全局默认。
     *
     * 供播放链路（PlayerViewModel §3.6）与下载面板查询"当前该曲用哪个档"。
     */
    fun effectiveQualityOf(song: Song): Int = effectiveQuality(song)

    private fun effectiveQuality(song: Song): Int {
        val src = song.networkSource ?: return qualityTierProvider()
        val id = song.networkId ?: return qualityTierProvider()
        val override = songQualityOverrideProvider?.invoke(src, id)
        return override ?: qualityTierProvider()
    }

    /**
     * 短曲重解析：按 URL 指纹删除该歌所有档位的缓存直链与负面判定。
     * 否则被拒的试听链接仍会从 playUrlCache 捞回普通播放路径。
     */
    fun invalidatePlayUrl(song: Song, url: String?) {
        val fp = PlayUrlFingerprint.of(url) ?: return
        val removed = playUrlCache.entries.removeAll { (_, v) -> PlayUrlFingerprint.of(v.url) == fp }
        val prefix = "${song.networkSource}:${song.networkPlatform ?: "-"}:${song.networkId}:"
        deadProbeCache.keys.removeAll { it.startsWith(prefix) }
        if (removed) AppLog.d(TAG, "invalidatePlayUrl: removed cached url with fp=${fp.take(8)}")
    }

    /** 清空全部播放直链缓存（含负面探测缓存）。档位变化时由 AppPreferences.setQualityTier() 调用（修 G5）。 */
    fun clearPlayUrlCache() {
        val size = playUrlCache.size
        val deadSize = deadProbeCache.size
        playUrlCache.clear()
        deadProbeCache.clear()
        if (size > 0 || deadSize > 0) AppLog.d(TAG, "clearPlayUrlCache: cleared $size url + $deadSize dead entries")
    }

    /** 设置变更/显式维护时收敛；播放 URL 与负面探测共享同一数量预算。 */
    fun maintainPlayUrlCache() {
        maintainPlayUrlCache(nowMs())
    }

    private fun maintainPlayUrlCache(now: Long) {
        playUrlCache.entries.removeAll { (_, v) -> now - v.timestamp >= PLAY_URL_CACHE_TTL_MS }
        deadProbeCache.entries.removeAll { (_, ts) -> now - ts >= DEAD_PROBE_TTL_MS }
        val maxEntries = CacheLimits.current().playUrlMaxEntries
        val overflow = playUrlCache.size + deadProbeCache.size - maxEntries
        if (overflow <= 0) return
        val oldest = playUrlCache.entries.map { Triple(it.key, it.value.timestamp, 0) } +
            deadProbeCache.entries.map { Triple(it.key, it.value, 1) }
        oldest.sortedWith(compareBy<Triple<String, Long, Int>> { it.second }.thenBy { it.first }.thenBy { it.third })
            .take(overflow)
            .forEach { (key, _, kind) ->
                if (kind == 0) playUrlCache.remove(key) else deadProbeCache.remove(key)
            }
    }

    /**
     * 该曲是否被负面探测缓存钉住（判据确认的假 302）。只读，⛔ 不写、不清。
     *
     * key 计算必须与 [resolvePlayUrlDetailed] 用同一条 `playUrlKey(song, effectiveQuality(song))` 路径，
     * 手拼字符串会让调用方永远读不到判定（静默失效）。
     * 非网络歌曲一律 false——`imported_` stub 补全前 isNetworkSong 为 false，不得因此跳过重试。
     */
    fun isProbedDead(song: Song): Boolean =
        song.isNetworkSong && deadProbeCache.containsKey(playUrlKey(song, effectiveQuality(song)))

    /**
     * 获取当前默认源 ID。
     *
     * ⚠️ **这里才是「默认源指向不存在的源」的修复点**（方案 §7.5）：
     * `AppPreferences` 只存字符串，它不知道运行时注册了哪些源 —— 老用户 DataStore 里的
     * `"alapi"` / `"jiosaavn"`（枚举时代留下的 key）会原样流到这里。
     * 原样透传的后果是 `services[defaultSource]` 为 null ⇒ `getPlaylist` / `findArtist`
     * 全返回 null，而搜索照常（只是退化成 Map 迭代顺序）—— 「搜索能用但歌单页空白」。
     *
     * ⛔ 不能简单回退 `"meting"`：meting 也可能被用户关掉（那时它不在 `services` 里）。
     * ⛔ 也不要把它挪进 `AppPreferences`：那是把「运行时注册表」的知识泄漏进持久化层。
     */
    val defaultSource: String
        get() {
            val raw = defaultSourceProvider()
            return if (services.containsKey(raw)) raw
            else services.keys.firstOrNull() ?: raw
        }

    /**
     * 搜索歌曲
     *
     * 策略：先查默认源；若默认源返回空或异常，依次尝试其他源（fallback）。
     * 任一源返回非空结果即返回，不再尝试后续源。
     *
     * @param nativeFirst Q2 的「网易优先」，**只有统一搜索入口**传 true（其余调用点必须保持端点语义）
     */
    suspend fun search(keyword: String, nativeFirst: Boolean = false): List<Song> = withContext(Dispatchers.IO) {
        val currentDefault = defaultSource
        AppLog.d("MetingDiag", "=== NetworkMusicManager.search === keyword='$keyword' defaultSource='$currentDefault'")
        if (keyword.isBlank()) return@withContext emptyList()

        val ordered = orderedServices()
        AppLog.d("MetingDiag", "search: orderedServices=${ordered.map { it.sourceId }}")
        for (svc in ordered) {
            try {
                AppLog.d("MetingDiag", "search: trying source=${svc.sourceId}")
                val results = if (nativeFirst) svc.searchNativeFirst(keyword) else svc.search(keyword)
                if (results.isNotEmpty()) {
                    AppLog.d("MetingDiag", "search '$keyword' hit source=${svc.sourceId} count=${results.size}")
                    return@withContext results
                }
                AppLog.d("MetingDiag", "search '$keyword' empty on source=${svc.sourceId}, trying next")
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.d("MetingDiag", "search '$keyword' error on source=${svc.sourceId}: ${e.message}", e)
            }
        }
        AppLog.wThrottled("MetingDiag", "search '$keyword' no results from any source")
        emptyList()
    }

    /**
     * 解析播放链接
     *
     * 按 song.networkSource 精确路由，不 fallback。
     * 网络歌曲的 streamUrl 不持久化，每次播放实时解析。
     *
     * 缓存策略：同一歌曲 5 分钟内复用缓存的播放链接，避免重复网络请求。
     * 播放链接有时效性，缓存过期后重新解析。
     *
     * @param forceRefresh 为 true 时强制绕过缓存、走完整降级链重新解析。
     *        播放失败重试路径必须传 true——否则会命中「已过期但仍未到 5 分钟 TTL」
     *        的旧缓存，导致重试永远拿到失效链接、连锁跳过后续歌曲。
     */
    /** 运行时查询某源是否已注册（供播放前自愈判断） */
    fun isServiceRegistered(sourceId: String): Boolean = services.containsKey(sourceId)

    suspend fun resolvePlayUrl(song: Song, forceRefresh: Boolean = false): String? {
        if (!song.isNetworkSong) return song.streamUrl
        return resolvePlayUrlDetailed(song, effectiveQuality(song), forceRefresh).url
    }

    /**
     * 解析播放链接（指定档位 + 降级信号）。
     *
     * 按 song.networkSource 精确路由，不 fallback。
     * 网络歌曲的 streamUrl 不持久化，每次播放实时解析。
     *
     * 缓存策略：同一歌曲 × 同一档位 5 分钟内复用缓存，避免重复网络请求。
     * 切档位时 key 不同，因此不会命中旧档位直链（修 G1）。
     *
     * @param quality 音质档位（[QualityTiers] 常量）
     * @param forceRefresh 为 true 时强制绕过缓存、走完整降级链重新解析。
     *        播放失败重试路径、档位切换路径必须传 true。
     * @return [ResolveResult]，url 为 null 表示无源可降；
     *         actualQuality ≠ quality 表示发生了静默降级
     */
    suspend fun resolvePlayUrlDetailed(
        song: Song,
        quality: Int,
        forceRefresh: Boolean = false
    ): ResolveResult = resolvePlayUrlDetailedWithExclusions(song, quality, forceRefresh, emptySet())

    /**
     * 短曲重解析专用：带已拒 URL 指纹的取链。
     *
     * ⛔ 老方法 `resolvePlayUrlDetailed(song, quality, forceRefresh)` 原样保留签名并委托本方法——
     * 它带 `forceRefresh = false` 默认值且全仓有 60+ 处 2 参调用，
     * 加带默认值的同名参数会让那些调用点静默丢失排除集。
     */
    suspend fun resolvePlayUrlDetailedWithExclusions(
        song: Song,
        quality: Int,
        forceRefresh: Boolean,
        rejectedUrls: Set<String>
    ): ResolveResult {
        if (!song.isNetworkSong) return ResolveResult(song.streamUrl, quality)
        val src = song.networkSource ?: run {
            AppLog.e(TAG, "resolvePlayUrl: networkSource 为 null（song id=${song.id} title=${song.title}），无法路由")
            return ResolveResult.failure(quality)
        }
        if (services.containsKey(src)) {
            AppLog.d(TAG, "resolvePlayUrl: 路由到 source=$src (song id=${song.id} networkId=${song.networkId}) quality=$quality forceRefresh=$forceRefresh")
        } else {
            // F1（code review 二轮）：源被关闭 = 不作为**提供方**被请求，但⛔不能中止整条回退链——
            // 关闭 lx_http 后其歌单的歌仍要能由 Meting 等其余已启用源兜底解析；
            // 原实现在这里直接 return failure ⇒ 回退链不可达 ⇒ 该源所有歌永久不可播。
            // 该源自身的缓存/负面判定照旧不读不写（关源不读该源数据，见 resolvePlayUrlInternal）。
            AppLog.wThrottled(
                TAG,
                "resolvePlayUrl: 源已关闭 source=$src（song id=${song.id}），改走其余已启用源回退；已注册源=${services.keys}"
            )
        }

        return resolvePlayUrlInternal(song, quality, forceRefresh, preserveOldUrl = false, rejectedUrls = rejectedUrls)
    }

    /**
     * 纯预刷：只解析并更新 URL 缓存，不修改 Song、队列、播放器或播放状态。
     *
     * 与 [forceRefresh] 播放重试不同，这里在请求完成前不删除旧值；失败且旧值未过期
     * 时返回旧值供现有播放入口继续使用。每个 key 的真实网络请求 single-flight。
     */
    suspend fun prefetchPlayUrl(song: Song): PrefetchResult {
        if (!song.isNetworkSong) return PrefetchResult(PrefetchStatus.NOT_NETWORK_SONG, song.streamUrl)
        val src = song.networkSource
            ?: return PrefetchResult(PrefetchStatus.SERVICE_UNAVAILABLE)
        if (!services.containsKey(src)) return PrefetchResult(PrefetchStatus.SERVICE_UNAVAILABLE)
        val quality = effectiveQuality(song)
        val cacheKey = playUrlKey(song, quality)

        while (true) {
            var created = false
            val gate = synchronized(prefetchInFlight) {
                prefetchInFlight[cacheKey] ?: CompletableDeferred<PrefetchResult>().also {
                    prefetchInFlight[cacheKey] = it
                    created = true
                }
            }
            if (!created) return gate.await()

            var outcome = PrefetchResult(PrefetchStatus.FAILED_RETRYABLE_OFFLINE)
            return try {
                val before = playUrlCache[cacheKey]
                val now = nowMs()
                if (before != null && !PlayUrlPrefetchScheduler.shouldRefresh(before.timestamp, now)) {
                    PrefetchResult(PrefetchStatus.ALREADY_FRESH, before.url)
                } else {
                    val result = resolvePlayUrlInternal(song, quality, forceRefresh = true, preserveOldUrl = true, rejectedUrls = emptySet())
                    val after = playUrlCache[cacheKey]
                    val refreshed = result.isSuccess && after != null && after.timestamp != before?.timestamp
                    val completedAt = nowMs()
                    when {
                        refreshed -> PrefetchResult(PrefetchStatus.UPDATED, result.url)
                        before != null && completedAt - before.timestamp < PLAY_URL_CACHE_TTL_MS ->
                            PrefetchResult(PrefetchStatus.FAILED_RETRYABLE_OFFLINE, before.url)
                        before != null -> PrefetchResult(PrefetchStatus.EXPIRED_URL)
                        else -> PrefetchResult(PrefetchStatus.FAILED_RETRYABLE_OFFLINE)
                    }
                }.also { outcome = it }
            } finally {
                gate.complete(outcome)
                synchronized(prefetchInFlight) { prefetchInFlight.remove(cacheKey) }
            }
        }
    }

    private suspend fun resolvePlayUrlInternal(
        song: Song,
        quality: Int,
        forceRefresh: Boolean,
        preserveOldUrl: Boolean,
        rejectedUrls: Set<String>,
    ): ResolveResult {
        val src = song.networkSource ?: return ResolveResult.failure(quality)
        // F1（code review 二轮）：home 源可能已被用户关闭（不在 services 里）。
        // 此时该源**不作为提供方被请求**，它的缓存与负面判定也**不读不写**
        // （关源不读该源缓存/数据的既有门控；`unregisterService` 侧的清理保持不变），
        // 但解析要继续走下方其余已启用源的回退链——只有所有已启用源都解不出才算失败。
        val svc = services[src]
        val cacheKey = playUrlKey(song, quality)
        val now = nowMs()
        maintainPlayUrlCache(now)
        val cached = svc?.let {
            playUrlCache[cacheKey]?.takeUnless { c -> PlayUrlFingerprint.isRejected(c.url, rejectedUrls) }
        }

        if (svc != null) {
            if (!forceRefresh) {
                if (cached != null && now - cached.timestamp < PLAY_URL_CACHE_TTL_MS) {
                    return ResolveResult(cached.url, cached.actualQuality)
                }
                if (deadProbeCache.containsKey(cacheKey)) {
                    return ResolveResult.failure(quality, probedDead = true)
                }
            } else if (!preserveOldUrl) {
                // 播放重试保持原语义：先删旧值与负面判定，确保完整重探。
                playUrlCache.remove(cacheKey)
                deadProbeCache.remove(cacheKey)
            }
        }

        return try {
            var result = svc?.let { s ->
                if (rejectedUrls.isEmpty()) s.resolvePlayUrlDetailed(song, quality)
                else s.resolvePlayUrlDetailedWithExclusions(song, quality, rejectedUrls)
            } ?: ResolveResult.failure(quality)
            // M4：被拒指纹的 "success" 必须归一化为失败，才能进入下方 enhancer / Meting
            // 跨源回退链；否则 home 源回一个已拒 URL 会被当成成功直接返回 / 写缓存。
            if (result.isSuccess && PlayUrlFingerprint.isRejected(result.url, rejectedUrls)) {
                AppLog.d(TAG, "resolvePlayUrl: home 源返回已拒指纹，归一化失败以进入跨源回退 key=$cacheKey")
                result = ResolveResult.failure(quality, probedDead = false)
            }
            // 三轮订正：源服务失败后按 §4C 层界显式跨源 fallback：
            // ① 洛雪脚本 enhancer（只对该 Song 的平台快照有效）→ ② Meting 端点链。
            // ⛔ 仅当当前源不是 Meting 时才试 Meting，避免同源重复请求。
            // F3（code review 二轮）：两条回退都要求 home 源的 networkId 语义确为
            // Meting 平台原生 id（[PLATFORM_ID_SOURCES]）——Jamendo trackId / 网盘 fsId
            // 不是 songmid，喂给 enhancer / Meting 会取到**另一首歌**并缓存播放。
            if (!result.isSuccess && src in PLATFORM_ID_SOURCES) {
                // M5：取消是协作信号，enhancer 内部吞 Throwable 也不能吞掉它。
                val enhanced = try {
                    enhancer?.tryResolve(song, quality)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                }
                if (enhanced?.url != null &&
                    !PlayUrlFingerprint.isRejected(enhanced.url, rejectedUrls)
                ) {
                    AppLog.d(TAG, "resolvePlayUrl: LX enhancer 跨源命中 source=$src")
                    result = enhanced
                }
            }
            if (!result.isSuccess && src in PLATFORM_ID_SOURCES && src != NetworkSongId.METING_SOURCE) {
                val meting = services[NetworkSongId.METING_SOURCE]
                if (meting != null) {
                    val fallback = if (rejectedUrls.isEmpty()) meting.resolvePlayUrlDetailed(song, quality)
                        else meting.resolvePlayUrlDetailedWithExclusions(song, quality, rejectedUrls)
                    if (fallback.isSuccess &&
                        fallback.url?.let { !PlayUrlFingerprint.isRejected(it, rejectedUrls) } == true
                    ) {
                        AppLog.d(TAG, "resolvePlayUrl: Meting 跨源兜底命中 source=$src")
                        result = fallback
                    }
                }
            }
            val completedAt = nowMs()
            // F1：home 源已关闭时不得把回退结果写进它的 key（重开后 5 分钟内会命中
            // 别的源解析出的旧直链），负面判定同理不写；`null === null` 恒真，
            // ⛔ 不能沿用 `services[src] === svc` 原式。
            val homeStillAvailable = svc != null && services[src] === svc
            if (result.isSuccess) {
                if (PlayUrlFingerprint.isRejected(result.url, rejectedUrls)) {
                    AppLog.d(TAG, "resolvePlayUrl: 已拒指纹，不写缓存 key=$cacheKey")
                    return ResolveResult.failure(quality, probedDead = false)
                }
                if (homeStillAvailable) {
                    playUrlCache[cacheKey] = CachedPlayUrl(result.url!!, completedAt, result.actualQuality)
                    maintainPlayUrlCache(completedAt)
                    AppLog.d(TAG, "resolvePlayUrl: cached new url for key=$cacheKey actual=${result.actualQuality}")
                }
            } else if (preserveOldUrl && cached != null && completedAt - cached.timestamp < PLAY_URL_CACHE_TTL_MS) {
                // 纯预刷失败不得销毁仍可播放的旧 URL。
                return ResolveResult(cached.url, cached.actualQuality)
            } else {
                playUrlCache.remove(cacheKey)
                if (result.probedDead && homeStillAvailable) {
                    deadProbeCache[cacheKey] = completedAt
                    maintainPlayUrlCache(completedAt)
                }
            }
            result
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.w(TAG, "resolvePlayUrl error: ${e.message}", e)
            if (preserveOldUrl && cached != null && nowMs() - cached.timestamp < PLAY_URL_CACHE_TTL_MS) {
                ResolveResult(cached.url, cached.actualQuality)
            } else {
                playUrlCache.remove(cacheKey)
                ResolveResult.failure(quality)
            }
        }
    }

    /**
     * 获取歌词
     *
     * 按 song.networkSource 精确路由，不 fallback。
     */
    suspend fun resolveLyrics(song: Song): String? {
        if (!song.isNetworkSong) return null
        val src = song.networkSource ?: return null
        val svc = services[src] ?: return null
        return try {
            svc.resolveLyrics(song)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.w(TAG, "resolveLyrics error: ${e.message}", e)
            null
        }
    }

    /**
     * 获取封面 URL
     *
     * 按 song.networkSource 精确路由。
     * 若服务返回 null，调用方应使用 song.coverUrl。
     */
    suspend fun resolveCoverUrl(song: Song): String? {
        if (!song.isNetworkSong) return null  // consistent with resolveLyrics; caller falls back to song.coverUrl
        val src = song.networkSource ?: return null
        val svc = services[src] ?: return null
        return try {
            svc.resolveCoverUrl(song)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.w(TAG, "resolveCoverUrl error: ${e.message}", e)
            null
        }
    }

    /**
     * 按标题+艺术家搜索网络封面 URL。
     * 用于 NAS 歌曲切换到"在线歌词"来源时，联动获取网络封面加入轮播候选列表。
     * 仅 MetingApiService 实现该方法；返回 null 表示未找到。
     */
    suspend fun searchCoverUrl(title: String, artist: String): String? {
        // 依次尝试各服务，第一个返回非 null 即采用
        for (svc in orderedServices()) {
            val url = try {
                svc.searchCoverUrl(title, artist)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.w(TAG, "searchCoverUrl error: ${e.message}", e)
                null
            }
            if (url != null) return url
        }
        return null
    }

    /**
     * 获取播放列表歌曲列表。
     *
     * 按默认源路由，不 fallback — 播放列表 ID 是来源特定的（如网易云歌单）。
     */
    suspend fun getPlaylist(playlistId: String): List<Song> {
        val svc = services[defaultSource] ?: run {
            AppLog.w(TAG, "getPlaylist: no service for defaultSource=$defaultSource")
            return emptyList()
        }
        return try {
            svc.getPlaylist(playlistId)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.w(TAG, "getPlaylist error: ${e.message}", e)
            emptyList()
        }
    }

    /**
     * 艺人发现：按**默认源**路由，不 fallback。
     *
     * 与 resolvePlayUrl/resolveLyrics 同语义（fallback 只属于 [search]）：
     * 艺人 id 是来源特定的，拿 plain 源的搜索结果去补一个网易 artistId 会串人。
     */
    suspend fun findArtist(name: String): NetworkArtistInfo? {
        if (name.isBlank()) return null
        val svc = services[defaultSource] ?: return null
        return try {
            svc.findArtist(name)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.e(TAG, "findArtist error: ${e.message}", e)
            null
        }
    }

    /** 艺人作品分页：按默认源路由，不 fallback */
    suspend fun getArtistSongs(artistId: String, offset: Int, limit: Int = 100): ArtistSongsPage? {
        val svc = services[defaultSource] ?: return null
        return try {
            svc.getArtistSongs(artistId, offset, limit)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.e(TAG, "getArtistSongs error: ${e.message}", e)
            null
        }
    }

    /**
     * 通过组合关键词搜索（用于多维度浏览）。
     *
     * 将非空的多个关键词用空格拼接后调用 [search]。
     * 若关键词列表为空，返回空列表。
     */
    suspend fun searchByKeywords(keywords: List<String>): List<Song> {
        val query = keywords.filter { it.isNotBlank() }
            .joinToString(separator = " ")
            .trim()
        if (query.isBlank()) return emptyList()
        AppLog.d("MetingDiag", "searchByKeywords: combined='$query'")
        return search(query)
    }

    /**
     * 获取所有已注册源 ID（用于设置页面展示可选项）
     */
    fun availableSources(): List<String> = services.keys.toList()

    /**
     * 运行时注册网络音乐源（如百度网盘开关开启后）。
     * 已存在同 sourceId 则覆盖。
     */
    fun registerService(service: NetworkMusicService) {
        services[service.sourceId] = service
        AppLog.d(TAG, "registerService: ${service.sourceId} (total=${services.size})")
    }

    /**
     * 运行时注销网络音乐源（如百度网盘开关关闭后）。
     */
    fun unregisterService(sourceId: String) {
        services.remove(sourceId)
        // 清理该源相关的播放缓存。修复（2026-09-22 审查）：playUrlCache 的 key 由
        // playUrlKey() 生成为 "<networkSource>:<networkId>:<quality>"，原过滤串
        // "ntwk_<sourceId>_" 是歌曲 id 的格式，永远匹配不上（注销后旧直链残留至 TTL）。
        playUrlCache.entries.removeAll { it.key.startsWith("${sourceId}:") }
        // M21：deadProbeCache 的 key 同口径（playUrlKey），必须一起清 ——
        // 否则重新注册同一个源之后，残留的 DEAD 判定（TTL 5 分钟）会把本可播的歌
        // 静默判死，取消再打开开关也不恢复。
        val deadCleared = deadProbeCache.keys.count { it.startsWith("${sourceId}:") }
        deadProbeCache.keys.removeAll { it.startsWith("${sourceId}:") }
        AppLog.d(TAG, "unregisterService: $sourceId (total=${services.size}, deadCleared=$deadCleared)")
    }

    /**
     * 构造按优先级排序的服务列表。
     *
     * F2（code review 二轮，所有者裁决「双源都开时 LX HTTP API 优先」）：
     * **lx_http 与 meting 同时启用时 lx_http 恒第一**，与用户默认源无关——
     * 「搜索优先级」与 `providesCatalog`（能否做目录/浏览源 ⇒ 能否当默认源）**解耦**：
     * lx_http 无目录能力、永远当不了默认源，靠「默认源在前」排序会让 meting 恒先，
     * 与「lx_http 先搜索/解析，零结果或失败再回退 Meting」的产品口径相反。
     * 其余情况：修复后的默认源在前，再按 [FALLBACK_SOURCE_ORDER]（Meting → 百度 → Jamendo）
     * 稳定排序，未列出的源按 sourceId 字典序排在最后。
     *
     * ⚠️ 必须用 [defaultSource] 而不是原始 `defaultSourceProvider()`：
     * 持久化值可能指向已关闭 / 已删除的源，用原值会让 `defSvc == null`，
     * 退化回 `ConcurrentHashMap` 的迭代顺序（非确定），与 `getPlaylist` /
     * `findArtist` 使用的修复值不一致——同一会话里两条链路可能选中不同源。
     */
    private fun orderedServices(): List<NetworkMusicService> {
        if (services.isEmpty()) return emptyList()
        val def = defaultSource
        val orderedKeys = ArrayList<String>(services.size)
        // F2：双源都启用 ⇒ lx_http 先（不论用户默认源是不是 meting）。
        if (services.containsKey(NetworkSongId.HTTP_API_SOURCE) &&
            services.containsKey(NetworkSongId.METING_SOURCE)
        ) {
            orderedKeys.add(NetworkSongId.HTTP_API_SOURCE)
        }
        if (!orderedKeys.contains(def)) orderedKeys.add(def)
        FALLBACK_SOURCE_ORDER.forEach { key ->
            if (!orderedKeys.contains(key) && services.containsKey(key)) orderedKeys.add(key)
        }
        services.keys
            .filter { !orderedKeys.contains(it) }
            .sorted()
            .forEach { orderedKeys.add(it) }
        return orderedKeys.mapNotNull { services[it] }
    }

    /**
     * 跨源降级解析结果。
     *
     * @param replacement 替代歌曲（来自其他网络源，带已解析的 playUrl）
     * @param playUrl 可直接播放的链接
     * @param sourceId 命中源 ID（用于日志/提示）
     * @param matchedIdentity 命中的**变体身份**（网盘文件名解析扩展）。null = 走原曲身份判等，
     *   行为与改造前一致；非 null 时 [FullSongResolver.strategyOf] 用它判等，
     *   避免「变体命中同一首歌」被误标 EXTENDED、提示成「歌手或版本与原曲不同」（P0-1）。
     */
    data class CrossSourceResult(
        val replacement: Song,
        val playUrl: String,
        val sourceId: String,
        val matchedIdentity: BaiduFilenameIdentity.Identity? = null
    )

    /**
     * 带跨源降级的播放链接解析。
     *
     * 策略（从轻到重）：
     * 1. 先按原源精确路由解析（含 forceRefresh 语义）。
     * 2. 原源解析失败时，按 [orderedServices] 顺序遍历**排除原源之外**的其他已注册源，
     *    用 `title + artist` 重新搜索，并对候选结果逐个做可播校验
     *    （`resolvePlayUrl` 非空才算可播，避免「搜到但依然播不了」），
     *    取第一个可播的替代曲返回。
     * 3. 全部源失败返回 null（由调用方决定跳下一首）。
     *
     * @param song 原歌曲（networkSource 即其来源）
     * @param forceRefresh 原源解析时是否强制绕过缓存
     * @return 跨源替代结果；无需降级或降级失败返回 null
     */
    suspend fun resolvePlayUrlWithCrossSourceFallback(
        song: Song,
        forceRefresh: Boolean = false
    ): CrossSourceResult? {
        if (!song.isNetworkSong) return null
        val src = song.networkSource ?: return null

        // 原源解析
        val originalUrl = resolvePlayUrl(song, forceRefresh)
        if (!originalUrl.isNullOrBlank()) return null  // 原源可播，无需降级

        AppLog.d(TAG, "cross-source: 原源 source=$src 解析失败，尝试其他源重搜 title='${song.title}' artist='${song.artist}'")

        // 用 title+artist 构造搜索关键词（artist 为空时仅用 title）
        val keywords = listOf(song.title, song.artist).filter { it.isNotBlank() }
        if (keywords.isEmpty()) {
            AppLog.d(TAG, "cross-source: title 与 artist 均为空，无法重搜")
            return null
        }
        val query = keywords.joinToString(" ").trim()

        // 按优先级顺序尝试其他源（排除原源）
        for (svc in orderedServices()) {
            if (svc.sourceId == src) continue  // 跳过原源
            if (!services.containsKey(svc.sourceId)) continue
            AppLog.d(TAG, "cross-source: 尝试候选源 ${svc.sourceId} 搜索 '$query'")
            val candidates = try {
                svc.search(query)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.d(TAG, "cross-source: ${svc.sourceId} 搜索失败: ${e.message}")
                emptyList()
            }
            if (candidates.isEmpty()) {
                AppLog.d(TAG, "cross-source: ${svc.sourceId} 无搜索结果")
                continue
            }

            // 相关性闸门（修复「跨源兜底播成无关歌」）：
            // 原实现直接取“第一个能解析出 URL 的搜索结果”，而公共端点的模糊搜索
            // 很容易把无关歌曲排在前面——自动替换并播放就是事故。
            // 只接受标题匹配的候选（复用 CandidatePicker.titleMatches：归一化全等，
            // 或“晴天MV / 晴天2”这类拉丁/数字版本后缀）；歌手不设硬闸门
            // （跨源本来就是“同名另一演唱者”的兜底），但同歌手候选优先。
            val relevant = candidates.filter { candidate ->
                candidate.id != song.id && CandidatePicker.titleMatches(candidate.title, song.title)
            }
            if (relevant.isEmpty()) {
                AppLog.d(TAG, "cross-source: ${svc.sourceId} 无标题匹配候选（raw=${candidates.size}）")
                continue
            }
            val originalArtist = ArtistSplitter.normalizeKey(song.artist)
            val orderedCandidates = relevant.sortedByDescending { candidate ->
                originalArtist.isNotEmpty() &&
                    ArtistSplitter.normalizeKey(candidate.artist) == originalArtist
            }

            // 对候选逐个做可播校验，取第一个可播的
            for (candidate in orderedCandidates) {
                val candidateUrl = try {
                    svc.resolvePlayUrl(candidate)
                } catch (e: Exception) {
                    e.rethrowIfCancellation()
                    AppLog.d(TAG, "cross-source: ${svc.sourceId} 候选 ${candidate.title} 解析异常: ${e.message}")
                    null
                }
                if (!candidateUrl.isNullOrBlank()) {
                    // 把解析好的 URL 写回替代曲，保证替换即可播
                    val replacement = candidate.copy(streamUrl = candidateUrl)
                    AppLog.d(TAG, "cross-source: 命中源 ${svc.sourceId} 替代 '${candidate.title}' -> $candidateUrl")
                    return CrossSourceResult(replacement, candidateUrl, svc.sourceId)
                }
            }
            AppLog.d(TAG, "cross-source: ${svc.sourceId} 候选均不可播")
        }

        AppLog.w(TAG, "cross-source: 所有源均无可播替代曲")
        return null
    }

    /**
     * 同源重搜替换（艺人全量方案 §3.8 第 2 步）。
     *
     * 与 [resolvePlayUrlWithCrossSourceFallback] 的区别是方向：这里**只在原注册源内**取候选
     * （`services[networkSource]`，不走 [orderedServices] 的 fallback），语义是
     * "同一首歌的另一个版本"，而不是"另一位演唱者的同名歌"。
     *
     * 请求量：1 次搜索 + ≤3 次解析（§6 验收 16 ③），解析全部 `forceRefresh=true`
     * ——Task 5 的负面缓存会把原曲钉成 DEAD，候选若不强制刷新就可能整批复用旧判定。
     *
     * @return 替代曲与已解析直链；无可播替代 / 未注册源返回 null
     */
    suspend fun resolveSameSourceReplacement(song: Song): CandidatePicker.Replacement? {
        if (!song.isNetworkSong) return null
        val src = song.networkSource ?: return null
        val svc = services[src] ?: return null
        val quality = effectiveQuality(song)
        return CandidatePicker(
            search = { query -> svc.search(query) },
            resolve = { candidate -> resolvePlayUrlDetailed(candidate, quality, forceRefresh = true) }
        ).pick(title = song.title, artist = song.artist, excludeId = song.id)
    }

    /**
     * 本地音频文件丢失 / 原源不可播时的**跨源重搜兜底**（2026-12-03）。
     *
     * 与 [resolveSameSourceReplacement] / [resolvePlayUrlWithCrossSourceFallback] 的区别：
     * 那两个都以「原歌是网络歌、原源还在」为前提；本方法**不要求 `isNetworkSong`**，
     * 只要歌名不为空就用 `title + artist` 去所有已注册网络源重搜同名歌，
     * 经 [CandidatePicker] 的相关性闸门（归一化全等 / 版本后缀）与逐个可播校验后返回替代曲。
     *
     * 典型场景：歌单导入的本地文件条目（`networkSource` 是 `nasmusic-playlist-source-v1:LOCAL|...`
     * 伪源，指向已丢失的 `file://` 路径）——本地文件没了、又没有真在线源，
     * 但网上可能仍有这首歌，重搜命中即可继续播放，而不是只能提示重下。
     *
     * ⛔ 与 R8 一致：返回的替代曲只用于当前播放，不写回收藏 / 下载库。
     *
     * @return 可播替代（已带直链）；无可用替代返回 null（调用方走「提示重下 + 跳下一首」）
     */
    /**
     * 短曲重解析的候选搜索（v2.39.42 同版本内第 3 轮修订）：
     * - **同源优先**，同源没有才扩展多源（[orderedServices] 顺序遍历其余已注册源）；
     * - 两层各自按「扩展重解析范围」开关二选一：
     *   - 关：关键词「歌名 + 歌手」，只收**同名同歌手**；
     *   - 开：**仅按歌名**搜，收歌手未标注 / 与原歌手一致，标题全等或版本变体（live / 现场版 …）。
     * ⛔ live / 歌手「-」/ 同歌手同名不做优先级排序：按搜索结果与源顺序，先找到可用者即用。
     * ⛔ 另一位具名歌手的同名曲（翻唱）不收。
     *
     * 每条候选解析出直链后都过已拒指纹闸门与真实时长把关（[isStillTrial]：仍是试听版则
     * 丢弃并继续下一个候选 / 下一个源，⛔ 不会因为第一个候选是短曲就整层结束）。
     *
     * @param includeOriginalSource true = 同源层（只看原注册源）；false = 多源层（排除原源）
     */
    suspend fun resolveReplacementFromSources(
        song: Song,
        rejectedUrls: Set<String>,
        rejectedIds: Set<String>,
        extended: Boolean,
        includeOriginalSource: Boolean,
        budget: ReplacementBudget? = null
    ): CrossSourceResult? {
        if (!song.isNetworkSong || song.title.isBlank()) return null
        val src = song.networkSource
        val quality = effectiveQuality(song)

        // 网盘文件名身份扩展（评估文档 D2）：只有「身份可疑」的百度歌曲才枚举变体，
        // 其余一律走原路径，行为与现状完全一致（D1 隔离边界）。
        val identities = if (BaiduFilenameIdentity.isSuspicious(song)) {
            BaiduFilenameIdentity.identities(song.path)
        } else emptyList()
        // ⭐ 查询与判据解耦：**每源只发 1 次查询**（评分最高的身份），
        // 候选侧再按身份优先级逐个核对。⛔ 不逐变体打远端（订正 2 / 4）。
        val best = identities.firstOrNull()
        val query = best?.query(extended)?.ifBlank { null }
            ?: if (extended) song.title.trim()
            else listOf(song.title, song.artist).filter { it.isNotBlank() }.joinToString(" ").trim()
        if (query.isEmpty()) return null
        val variants = if (best == null) emptyList() else variantStrings(song.path)
        val dirHint = song.path?.replace('\\', '/')?.substringBeforeLast('/', "")?.substringAfterLast('/')
        val targets = if (includeOriginalSource) {
            listOfNotNull(src?.let { services[it] })
        } else {
            orderedServices().filter { it.sourceId != src && services.containsKey(it.sourceId) }
        }
        val tier = if (includeOriginalSource) "same" else "cross"
        for (svc in targets) {
            if (budget?.expired() == true) {
                AppLog.e(TAG, "$tier: 单次 resolve 预算用尽，停止尝试后续源")
                break
            }
            val candidates = try {
                // 单源搜索超时 ≤3s：超时按该源无候选处理，保证整体预算闭合
                withTimeoutOrNull(BaiduFilenameIdentity.SEARCH_TIMEOUT_MS) {
                    if (best == null) svc.search(query)
                    else svc.searchForReplacement(query, variants, dirHint)
                } ?: run {
                    AppLog.e(TAG, "$tier: 源 ${svc.sourceId} 搜索超时（${BaiduFilenameIdentity.SEARCH_TIMEOUT_MS}ms），按无候选处理")
                    emptyList()
                }
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                emptyList()
            }
            // 留痕用 e：release 下 d/i/w 会被 R8 折掉
            AppLog.e(TAG, "$tier: 源 ${svc.sourceId} pool=${candidates.size} extended=$extended query='$query' identities=${identities.size}")
            val pool = candidates
                .filter { c ->
                    c.id != song.id && c.id !in rejectedIds &&
                        candidateMatches(c, song, extended, identities)
                }
                .distinctBy { it.id }
                .take(CandidatePicker.MAX_CANDIDATES)
            for (candidate in pool) {
                val url = try {
                    if (svc.sourceId == src) {
                        // 原源走带回执的解析接口：只有成功且带链接才算
                        resolvePlayUrlDetailedWithExclusions(candidate, quality, true, rejectedUrls)
                            .takeIf { it.isSuccess }?.url
                    } else {
                        svc.resolvePlayUrl(candidate)
                    }
                } catch (e: Exception) {
                    e.rethrowIfCancellation()
                    null
                }
                if (url.isNullOrBlank() || PlayUrlFingerprint.isRejected(url, rejectedUrls)) continue
                if (budget?.expired() == true) {
                    AppLog.e(TAG, "$tier: 预算用尽，停止候选探测")
                    break
                }
                if (isStillTrial(candidate, url, budget)) continue
                val matched = identities.firstOrNull { id ->
                    candidateMatchesIdentity(candidate, id, extended)
                }
                AppLog.e(TAG, "$tier: 命中源 ${svc.sourceId} '${candidate.title}' / '${candidate.artist}' extended=$extended identity='${matched?.title ?: song.title}'")
                return CrossSourceResult(candidate.copy(streamUrl = url), url, svc.sourceId, matched)
            }
            AppLog.e(TAG, "$tier: 源 ${svc.sourceId} 的 ${pool.size} 个候选均不可播或仍是短曲")
        }
        return null
    }

    /**
     * 原曲文件名的两种顺序整串（本地 token-AND 排序佐证用，评估文档订正 11）。
     * 存库 title 保留连字符，整串子串可命中 ⇒ 比逐词命中更强的证据。
     */
    private fun variantStrings(path: String?): List<String> {
        val segs = BaiduFilenameIdentity.segments(BaiduFilenameIdentity.baseName(path))
        if (segs.size < 2) return emptyList()
        val a = segs[0]
        val b = segs.drop(1).joinToString(" ")
        return listOf("$a-$b", "$b-$a").distinct()
    }

    /**
     * 候选判据（查询与判据解耦的「判据」一半）。
     *
     * 无变体身份时**原样**走既有判据（行为零变化）；有变体身份时按身份优先级逐个核对：
     * 1. 原样判等（候选 title/artist 已是干净元数据的情况）；
     * 2. 候选侧「剥离并核对」——在**候选原始文件名的分隔段**上剥离，两种顺序都试（订正 5）。
     * 任一身份命中即收。
     */
    private fun candidateMatches(
        candidate: Song,
        song: Song,
        extended: Boolean,
        identities: List<BaiduFilenameIdentity.Identity>
    ): Boolean {
        if (identities.isEmpty()) {
            return if (extended) {
                ExtendedCandidateMatcher.isAcceptable(candidate.title, candidate.artist, song.title, song.artist)
            } else {
                ExtendedCandidateMatcher.isSameNameSameArtist(candidate.title, candidate.artist, song.title, song.artist)
            }
        }
        // 按身份优先级逐个核对，任一命中即收（candidateMatchesIdentity 内含剥离核对）
        return identities.any { id -> candidateMatchesIdentity(candidate, id, extended) }
    }

    /**
     * 单个身份与候选的判等（沿用既有精确/扩展两套口径，只是把「原曲身份」换成变体身份）。
     *
     * 候选标题本身也是脏文件名时（网盘候选同样由文件名解析而来，失败点 3），
     * 再走一次「剥离并核对」：在**候选原始文件名的分隔段**上剥离，两种顺序都试（订正 5）。
     * ⛔ 不无条件拆候选标题——`告白气球` 不会因为「拆出来像晴天」被收成晴天。
     */
    private fun candidateMatchesIdentity(
        candidate: Song,
        id: BaiduFilenameIdentity.Identity,
        extended: Boolean
    ): Boolean {
        if (extended) {
            if (ExtendedCandidateMatcher.isAcceptable(candidate.title, candidate.artist, id.title, id.artist)) return true
        } else if (ExtendedCandidateMatcher.isSameNameSameArtist(candidate.title, candidate.artist, id.title, id.artist)) {
            return true
        }
        return BaiduFilenameIdentity.stripMatch(
            candidate.title, candidate.artist, candidate.path, listOf(id)
        ) != null
    }

    /** 短曲重解析 S1：同源层（优先）。[extended] 关 = 只收同名同歌手；开 = 扩展收 live / 歌手「-」等。 */
    suspend fun resolveSameSourceReplacementWithExclusions(
        song: Song,
        rejectedUrls: Set<String>,
        rejectedIds: Set<String>,
        extended: Boolean = false,
        budget: ReplacementBudget? = null
    ): CrossSourceResult? =
        resolveReplacementFromSources(song, rejectedUrls, rejectedIds, extended, includeOriginalSource = true, budget = budget)

    /**
     * 短曲重解析用的真实时长探测：由 NasMusicApp 注入 `PlayerManager.probeDuration`；
     * 未注入（普通播放链路、单测）时不把关。
     */
    var streamDurationProbe: (suspend (Song, String) -> Long)? = null

    /**
     * 候选直链实测仍是 ≤60s ⇒ 视为同一首试听版，调用方丢弃并继续下一个候选。
     * 网易云这类源每次返回的直链路径都带新的日期 / 签名段，URL 指纹每次不同，
     * 但内容仍是试听版——只按指纹去重会「换了个链接还是 30 秒」。
     */
    private suspend fun isStillTrial(song: Song, url: String, budget: ReplacementBudget? = null): Boolean {
        val probe = streamDurationProbe ?: return false
        // 会话内缓存：同一条链接 manager 层与 resolver 层原本各探一次（P0-3）
        budget?.cachedDuration(url)?.let { cached ->
            return cached > 0 && cached <= ShortTrackPolicy.SHORT_TRACK_THRESHOLD_MS
        }
        // 探测配额用尽 ⇒ 按「时长未知」放行，⛔ 不把候选判死（与探测失败 -1 同口径）
        if (budget != null && !budget.canProbe(url)) {
            AppLog.e(TAG, "探测配额用尽（${budget.probeCount()}），按时长未知放行 title='${song.title}'")
            return false
        }
        val durationMs = try {
            probe(song, url)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            -1L
        }
        budget?.recordProbe(url, durationMs)
        val trial = durationMs > 0 && durationMs <= ShortTrackPolicy.SHORT_TRACK_THRESHOLD_MS
        if (trial) {
            AppLog.e(TAG, "候选实测 ${durationMs}ms 仍是短曲，跳过 title='${song.title}' artist='${song.artist}'")
        }
        return trial
    }

    /** 短曲重解析 S2：多源层（同源没有才走）。开关规则与 S1 相同。 */
    suspend fun resolveCrossSourceWithExclusions(
        song: Song,
        rejectedUrls: Set<String>,
        rejectedIds: Set<String>,
        extended: Boolean = false,
        budget: ReplacementBudget? = null
    ): CrossSourceResult? =
        resolveReplacementFromSources(song, rejectedUrls, rejectedIds, extended, includeOriginalSource = false, budget = budget)

    suspend fun resolveNetworkReplacementForLocalLoss(song: Song): CandidatePicker.Replacement? {
        if (song.title.isBlank()) return null
        // 按优先级逐个网络源尝试；每个源内用 CandidatePicker 做「搜索 → 标题闸门 → 可播校验」
        for (svc in orderedServices()) {
            if (!services.containsKey(svc.sourceId)) continue
            val hit = try {
                CandidatePicker(
                    search = { query -> svc.search(query) },
                    resolve = { candidate -> resolvePlayUrlDetailed(candidate, effectiveQuality(candidate), forceRefresh = true) }
                ).pick(title = song.title, artist = song.artist, excludeId = song.id)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.w(TAG, "localLoss: 源 ${svc.sourceId} 重搜异常: ${e.message}")
                null
            }
            if (hit != null) {
                AppLog.e(TAG, "localLoss: 命中源 ${svc.sourceId} 替代 '${hit.song.title}'（原 '${song.title}'）")
                return hit
            }
        }
        AppLog.e(TAG, "localLoss: 所有网络源均无同名可播替代 title='${song.title}'")
        return null
    }
}
