package com.nasmusic.tv.backend.network

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.util.AppLog
import kotlinx.coroutines.Dispatchers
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

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .callTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
    }

    /** 滚动窗口内的请求时间戳 */
    private val requestTimes = ArrayDeque<Long>()
    /** 最近一次取链的「曲名+歌手」 → 时间 */
    private val lastPlayAttempt = LinkedHashMap<String, Long>()
    /** 429 熔断到期时间（0 = 未熔断） */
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
        val dedupeKey = "${song.title}|${song.artist}"
        val now = clock()
        val last = lastPlayAttempt[dedupeKey]
        if (last != null && now - last < SONG_DEDUPE_MS) return@withContext null
        if (!admitRequest()) return@withContext null
        lastPlayAttempt[dedupeKey] = now

        val platform = song.networkPlatform ?: platformProvider()
        val params = "types=url&source=${enc(platform)}&id=${enc(netId)}&quality=320"
        val body = get(params) ?: return@withContext null
        parsePlayUrl(body)
    }

    // ── 接口义务：getPlaylist / resolveLyrics 无默认，显式返回空 ──
    override suspend fun getPlaylist(playlistId: String): List<Song> = emptyList()
    override suspend fun resolveLyrics(song: Song): String? = null

    // ── 内部 ──

    /** 全局节流 + 429 熔断，二者都是本地状态，不依赖外部探测 */
    private fun admitRequest(): Boolean {
        val now = clock()
        if (now < circuitBreakUntil) return false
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
