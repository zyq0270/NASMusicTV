package com.nasmusic.tv.backend.network.httpapi

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.nasmusic.tv.backend.BackendRegistry
import com.nasmusic.tv.backend.network.NetworkSongId
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.util.NetAddressGuard
import com.nasmusic.tv.util.readBodyLimited
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Satania Meting 后端（`mt.satania.work/api`，2026-12-25 增补）。
 *
 * ## 为什么新增
 *
 * 原四个内置后端（GD / 煎饼搜 / 小白 / TuneHub）在 2026-12-25 集体不可用：
 * GD 端点 HTTP 521、煎饼搜证书链 TV 不授信、小白 DNS 解析失败、TuneHub 不覆盖 netease。
 * 本后端复用实测可用的 Meting 302 协议端点，作为 `lx_http` 通道内的**第 5 个**后端，
 * 保留原有四个不删（用户既有选择/收藏与设置页排序语义不变）。
 *
 * ## 协议（与 [com.nasmusic.tv.backend.network.MetingApiService] 同口径）
 * - 搜索：`?server=<platform>&type=search&id=<kw>&limit=<n>` → JSON 数组
 *   元素 `{title, author, url, pic, lrc}`；从 `url` 的 query 提取 `id` 作为**平台原生 ID**
 *   （方案 §9.4 红线：`networkId` 必须是平台原生 ID，不能是 lx_http 编码 ID）。
 * - 取链：`?server=<platform>&type=url&id=<netId>` → **302 Location** 即直链
 *   （不跟随重定向，Location 过 [NetAddressGuard.rejectReasonForPlayback] 守卫）。
 *
 * 节流 / 熔断 / 健康复用 [HttpApiThrottle] + [BackendHealth]，与其它后端同语义。
 */
class SataniaBackend(
    private val baseUrl: String = DEFAULT_BASE_URL,
    protected val client: OkHttpClient = defaultHttpClient(),
    protected val clock: () -> Long = System::currentTimeMillis,
) : HttpApiBackend {

    override val name: String = NAME

    private val throttle = HttpApiThrottle(clock = clock)
    private val health = BackendHealth(clock = clock)
    private val noRedirectClient: OkHttpClient by lazy {
        client.newBuilder().followRedirects(false).build()
    }
    private val gson = Gson()

    override suspend fun search(keyword: String, limit: Int, platform: String): List<Song> =
        withContext(Dispatchers.IO) {
            if (keyword.isBlank() || !throttle.admitSearch()) return@withContext emptyList()
            val params = "server=${enc(platform)}&type=search&id=${enc(keyword)}" +
                (if (limit > 0) "&limit=$limit" else "")
            val body = get("$baseUrl?$params") ?: return@withContext emptyList()
            val songs = parseSearch(body, platform)
            if (songs.isNotEmpty()) health.markSuccess() else health.markFailure()
            songs
        }

    override suspend fun resolvePlayUrl(song: Song): String? = withContext(Dispatchers.IO) {
        val netId = song.networkId ?: return@withContext null
        if (!throttle.beginResolve("${song.title}|${song.artist}")) return@withContext null
        val platform = song.networkPlatform ?: "netease"
        val requestUrl = "$baseUrl?server=${enc(platform)}&type=url&id=${enc(netId)}"
        val location = getRedirectLocation(requestUrl) ?: run {
            health.markFailure()
            return@withContext null
        }
        val safe = guardPlayUrl(location)
        if (safe != null) health.markSuccess() else health.markFailure()
        safe
    }

    override fun healthStatus(): HttpApiBackend.Status = health.status()

    // ── 内部 ──

    private fun get(url: String): String? = try {
        client.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
            when {
                response.code == 429 -> {
                    throttle.onTooManyRequests()
                    health.markUnavailable()
                    AppLog.w(TAG, "命中 429，熔断 5 分钟")
                    null
                }
                response.code !in 200..299 -> {
                    AppLog.w(TAG, "HTTP ${response.code}，本次失败")
                    null
                }
                else -> response.body?.source()
                    ?.let { readBodyLimited(it, MAX_BODY_BYTES) }
                    ?.takeIf { it.isNotBlank() }
            }
        }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        AppLog.w(TAG, "请求失败：${e.message}")
        null
    }

    /** 取 302 Location（不跟随重定向）；200 JSON 形态也兼容。 */
    private fun getRedirectLocation(url: String): String? = try {
        noRedirectClient.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
            when (response.code) {
                429 -> {
                    throttle.onTooManyRequests()
                    health.markUnavailable()
                    AppLog.w(TAG, "命中 429，熔断 5 分钟")
                    null
                }
                302 -> response.header("Location")?.takeIf { it.isNotBlank() }
                in 300..399 -> response.header("Location")?.let { loc ->
                    url.toHttpUrlOrNull()?.resolve(loc)?.toString()
                }
                200 -> response.body?.source()
                    ?.let { readBodyLimited(it, MAX_BODY_BYTES) }
                    ?.let { parsePlayUrlJson(it) }
                else -> {
                    AppLog.w(TAG, "HTTP ${response.code}，本次失败")
                    null
                }
            }
        }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        AppLog.w(TAG, "请求失败：${e.message}")
        null
    }

    private fun parsePlayUrlJson(body: String): String? = try {
        val obj = gson.fromJson(body, JsonObject::class.java)
        obj?.get("url")?.takeUnless { it.isJsonNull }?.asString
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        AppLog.w(TAG, "parsePlayUrlJson error: ${e.message}")
        null
    }

    private fun parseSearch(body: String, platform: String): List<Song> = try {
        val root = gson.fromJson(body, JsonArray::class.java) ?: return emptyList()
        (0 until root.size()).mapNotNull { i ->
            try {
                val obj = root[i].asJsonObject
                val title = obj.str("title") ?: return@mapNotNull null
                val artist = obj.str("author").orEmpty()
                val nativeId = obj.str("url")?.toHttpUrlOrNull()
                    ?.queryParameter("id") ?: return@mapNotNull null
                Song(
                    id = NetworkSongId.forNetworkSong(NetworkSongId.HTTP_API_SOURCE, nativeId),
                    title = title,
                    artist = artist,
                    coverUrl = obj.str("pic"),
                    isNetworkSong = true,
                    networkSource = NetworkSongId.HTTP_API_SOURCE,
                    networkId = nativeId,
                    // 必须写平台快照：enhancer 据此按原平台取链，收藏回放不串台
                    networkPlatform = platform,
                )
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                AppLog.d(TAG, "parseSearch[$i] skip: ${e.message}")
                null
            }
        }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        AppLog.w(TAG, "parseSearch error: ${e.message}")
        emptyList()
    }

    /** 播放直链出站守卫（与 [GdBackend.guardPlayUrl] 同口径）。 */
    protected fun guardPlayUrl(url: String): String? {
        val reason = NetAddressGuard.rejectReasonForPlayback(url) ?: return url
        AppLog.w(TAG, "resolvePlayUrl: 拒绝放行播放直链 ($reason)")
        return null
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun JsonObject.str(key: String): String? =
        this.get(key)?.takeUnless { it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }

    companion object {
        private const val TAG = "SataniaBackend"
        const val NAME = "satania"
        const val DEFAULT_BASE_URL = "https://mt.satania.work/api"

        /** 搜索响应上限（防第三方回超大正文 OOM），与其它后端同口径。 */
        private const val MAX_BODY_BYTES = 1L * 1024 * 1024

        fun defaultHttpClient(): OkHttpClient = com.nasmusic.tv.util.LegacyTlsTrust.newBuilder()
            .dispatcher(BackendRegistry.sharedDispatcher)
            .connectionPool(BackendRegistry.sharedConnectionPool)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
