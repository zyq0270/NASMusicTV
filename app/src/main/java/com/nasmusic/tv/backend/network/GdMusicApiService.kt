package com.nasmusic.tv.backend.network

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.util.NetAddressGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * 【LX HTTP API】通道的首个后端实现：GD Music API（music-api.gdstudio.xyz）。
 *
 * 协议（官方 plain HTTP JSON）：
 * - 搜索 `?types=search&source=<平台>&name=<关键词>&count=<n>`
 * - 取链 `?types=url&source=<平台>&id=<id>&quality=<档位>`
 *
 * 合规：CC BY-NC 4.0，仅非商业使用；App 是调用方不分发其代码，README/文档署名。
 * ⛔ 不传任何卡密 / apikey（不接入需他人凭据的端点）。
 *
 * 三处防御（方案 §4C 二轮订正数值）：
 * 1. 5 分钟滚动窗口总请求 ≤45（上游限流 50，留 5 次余量）；
 * 2. 同一「曲名+歌手」命中后 30s 内不重复取链；
 * 3. 429 ⇒ 熔断该端点 5 分钟，冷却期直接返回 null（上层回退 Meting）。
 *
 * ⚠️ 搜索结果必须写 [Song.networkPlatform]：洛雪 enhancer 按平台快照取链，
 * 否则收藏回放会按全局平台串台（`LxPlayUrlEnhancer.kt:46`）。
 */
class GdMusicApiService(
    private val platformProvider: () -> String = { "netease" },
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val client: OkHttpClient = defaultHttpClient(),
    private val clock: () -> Long = System::currentTimeMillis,
) : NetworkMusicService {

    override val sourceId: String = NetworkSongId.LX_HTTP_SOURCE

    private val gson = Gson()

    companion object {
        private const val TAG = "GdMusicApi"
        const val DEFAULT_BASE_URL = "https://music-api.gdstudio.xyz/api.php"

        /** 单请求超时（方案 §4C 数值定稿：新层独立 2s） */
        private const val REQUEST_TIMEOUT_MS = 2_000L

        private const val WINDOW_MS = 5 * 60 * 1000L
        private const val MAX_REQUESTS_PER_WINDOW = 45
        private const val SONG_DEDUPE_MS = 30 * 1000L
        private const val CIRCUIT_BREAK_MS = 5 * 60 * 1000L

        /** `lastPlayAttempt` 硬上限（去重窗口只有 30s，正常远达不到；只防「放过的歌无限累积」） */
        private const val MAX_DEDUPE_ENTRIES = 512

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .callTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
    }

    /**
     * 本地状态锁：串行化 [requestTimes] / [lastPlayAttempt] 的**全部**读写。
     *
     * ⚠️ 为什么必须有：本服务会被**并行 prefetch** 同时调用（多个协程各解析一首），
     * 上面两个容器都是非线程安全的 `ArrayDeque` / `LinkedHashMap`
     * ⇒ 无锁时既会丢更新（窗口计数偏少 ⇒ 绕过限流），也会在并发迭代时抛
     * `ConcurrentModificationException`。⛔ 不要用 `synchronized`：锁内要跨挂起点
     * （`admitRequest` 是 suspend）且它是阻塞语义。⚠️ [Mutex] **不可重入**
     * ⇒ 需要嵌套的场景一律走 `xxxLocked` 形式（调用方已持锁）。
     */
    private val stateMutex = Mutex()

    /** 滚动窗口内的请求时间戳。⚠️ 该字段的所有访问点必须持 [stateMutex]（见 `admitRequestLocked`） */
    private val requestTimes = ArrayDeque<Long>()

    /** 最近一次取链的「曲名+歌手」 → 时间。⚠️ 该字段的所有访问点必须持 [stateMutex]（见 `beginResolveAttempt`） */
    private val lastPlayAttempt = LinkedHashMap<String, Long>()

    /** 429 熔断到期时间（0 = 未熔断）。单字段单次读写，`@Volatile` 足够，不必进 [stateMutex] */
    @Volatile
    private var circuitBreakUntil = 0L

    override suspend fun search(keyword: String, limit: Int): List<Song> = withContext(Dispatchers.IO) {
        if (keyword.isBlank() || !admitRequest()) return@withContext emptyList()
        val platform = platformProvider()
        val params = "types=search&source=${enc(platform)}&name=${enc(keyword)}" +
            (if (limit > 0) "&count=$limit" else "")
        val body = get(params) ?: return@withContext emptyList()
        parseSearch(body, platform)
    }

    override suspend fun resolvePlayUrl(song: Song): String? = withContext(Dispatchers.IO) {
        val netId = song.networkId ?: return@withContext null
        // 去重判定 + 窗口配额预留必须**在同一次持锁**里完成：拆成两步时两个并行 prefetch
        // 会同时读到「未取过链」而双双放行（丢更新），进而重复取链 / 突破 45 次上限。
        if (!beginResolveAttempt("${song.title}|${song.artist}")) return@withContext null

        val platform = song.networkPlatform ?: platformProvider()
        val params = "types=url&source=${enc(platform)}&id=${enc(netId)}&quality=320"
        val body = get(params) ?: return@withContext null
        val url = parsePlayUrl(body) ?: return@withContext null
        guardPlayUrl(url)
    }

    // ── 接口义务：getPlaylist / resolveLyrics 无默认，显式返回空 ──
    override suspend fun getPlaylist(playlistId: String): List<Song> = emptyList()
    override suspend fun resolveLyrics(song: Song): String? = null

    // ── 内部 ──

    /**
     * 搜索侧的配额判定：[admitRequestLocked] 的自持锁入口，同样受 [stateMutex] 保护。
     */
    private suspend fun admitRequest(): Boolean = stateMutex.withLock { admitRequestLocked(clock()) }

    /**
     * 「同曲 30s 去重」+「窗口配额预留」**原子完成**。
     *
     * 成功时已把本次尝试记入 [lastPlayAttempt] 并在 [requestTimes] 占位（与改造前同序：
     * 去重在配额之前判定、配额失败**不**落去重时间戳）。
     *
     * @return true = 允许发请求；false = 去重命中或配额已满
     */
    private suspend fun beginResolveAttempt(dedupeKey: String): Boolean = stateMutex.withLock {
        val now = clock()
        val last = lastPlayAttempt[dedupeKey]
        if (last != null && now - last < SONG_DEDUPE_MS) return@withLock false
        if (!admitRequestLocked(now)) return@withLock false
        // 先 remove 再 put：LinkedHashMap 对**已存在**的 key 执行 put **不改变插入顺序**，
        // 只有这样才能保证「插入顺序 == 最近一次取链时间顺序」⇒ [pruneLocked] 的年龄裁剪
        // 才是从头开始的一段前缀。
        lastPlayAttempt.remove(dedupeKey)
        lastPlayAttempt[dedupeKey] = now
        pruneLocked(now)
        true
    }

    /**
     * 全局节流 + 429 熔断，二者都是本地状态，不依赖外部探测。
     *
     * ⚠️ **调用方必须已持 [stateMutex]**（[Mutex] 不可重入）：它直接读写 [requestTimes]。
     */
    private fun admitRequestLocked(now: Long): Boolean {
        if (now < circuitBreakUntil) return false
        // 滑动窗口淘汰也在锁内（原实现是裸 `while` + `removeFirst()`，并发下会与迭代打架）
        while (requestTimes.isNotEmpty() && now - requestTimes.first() >= WINDOW_MS) {
            requestTimes.removeFirst()
        }
        if (requestTimes.size >= MAX_REQUESTS_PER_WINDOW) {
            AppLog.w(TAG, "本地节流：5 分钟窗口已达 $MAX_REQUESTS_PER_WINDOW 次上限")
            return false
        }
        requestTimes.addLast(now)
        return true
    }

    /**
     * [lastPlayAttempt] 的容量 / 时效裁剪（LRU 语义，淘汰顺序 = 插入顺序）。
     *
     * ⚠️ **调用方必须已持 [stateMutex]**。去重窗口只有 [SONG_DEDUPE_MS]，更早的条目已无意义；
     * 无上限时这张表会被「每首放过的歌」无限撑大。
     */
    private fun pruneLocked(now: Long) {
        val it = lastPlayAttempt.entries.iterator()
        while (it.hasNext()) {
            if (now - it.next().value >= SONG_DEDUPE_MS) it.remove() else break
        }
        while (lastPlayAttempt.size > MAX_DEDUPE_ENTRIES) {
            val oldest = lastPlayAttempt.keys.firstOrNull() ?: break
            lastPlayAttempt.remove(oldest)
        }
    }

    /**
     * F6：播放直链出站前的统一地址守卫（新源是唯一不走 [NetAddressGuard] 的 URL 生产者）。
     *
     * 端点被投毒即可把 `url` 指向 `127.0.0.1` / 链路本地（`169.254.169.254` 云元数据）/
     * 组播 ⇒ 借 App 的网络身份做内网探测。命中即**按解析失败处理**（返回 null，上层回退），
     * ⛔ 绝不静默把内网 URL 交给 ExoPlayer。
     *
     * ⚠️ 用 [NetAddressGuard.rejectReasonForPlayback]（与 `MetingApiService.guardPlayUrl` 同口径）：
     * 它放行 RFC1918 私网 / `nas.local`（用户自己的 NAS 是正当媒体源），只拦回环 / 链路本地 /
     * 云元数据 / 组播 / 非 http(s)；用严格版 `rejectReason` 会误杀 NAS 直链。
     */
    private fun guardPlayUrl(url: String): String? {
        val reason = NetAddressGuard.rejectReasonForPlayback(url) ?: return url
        AppLog.w(TAG, "resolvePlayUrl: 拒绝放行播放直链 ($reason)")
        return null
    }

    private fun get(params: String): String? {
        return try {
            client.newCall(Request.Builder().url("$baseUrl?$params").get().build()).execute().use { response ->
                when (response.code) {
                    429 -> {
                        circuitBreakUntil = clock() + CIRCUIT_BREAK_MS
                        AppLog.w(TAG, "命中 429，熔断 5 分钟")
                        null
                    }
                    !in 200..299 -> {
                        AppLog.w(TAG, "HTTP ${response.code}，本次失败")
                        null
                    }
                    else -> response.body?.string()?.takeIf { it.isNotBlank() }
                }
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "请求失败：${e.message}")
            null
        }
    }

    private fun parseSearch(body: String, platform: String): List<Song> = try {
        val root = gson.fromJson(body, JsonArray::class.java) ?: return emptyList()
        (0 until root.size()).mapNotNull { i ->
            try {
                val obj = root[i].asJsonObject
                val id = obj.str("id") ?: obj.str("url_id") ?: return@mapNotNull null
                val title = obj.str("name") ?: return@mapNotNull null
                val artist = obj.getAsJsonArray("artist")
                    ?.takeIf { it.size() > 0 }
                    ?.let { it[0].asString }
                    .orEmpty()
                Song(
                    id = NetworkSongId.forNetworkSong(sourceId, id),
                    title = title,
                    artist = artist,
                    album = obj.str("album").orEmpty(),
                    coverUrl = obj.str("pic_id")?.let { picUrl(it) },
                    isNetworkSong = true,
                    networkSource = sourceId,
                    networkId = id,
                    // ⚠️ 必须写平台快照：enhancer 据此按原平台取链，收藏回放不串台
                    networkPlatform = obj.str("source") ?: platform,
                )
            } catch (e: Exception) {
                AppLog.d(TAG, "parseSearch[$i] skip: ${e.message}")
                null
            }
        }
    } catch (e: Exception) {
        AppLog.w(TAG, "parseSearch error: ${e.message}")
        emptyList()
    }

    private fun parsePlayUrl(body: String): String? = try {
        val obj = gson.fromJson(body, JsonObject::class.java) ?: return null
        obj.str("url")?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    } catch (e: Exception) {
        AppLog.w(TAG, "parsePlayUrl error: ${e.message}")
        null
    }

    private fun picUrl(picId: String): String =
        "https://music-api.gdstudio.xyz/api.php?types=pic&source=netease&id=${enc(picId)}"

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun JsonObject.str(key: String): String? =
        this.get(key)?.takeUnless { it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }
}
