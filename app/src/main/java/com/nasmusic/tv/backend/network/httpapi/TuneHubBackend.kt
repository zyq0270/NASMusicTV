package com.nasmusic.tv.backend.network.httpapi

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.nasmusic.tv.backend.network.NetworkSongId
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.util.readBodyLimited
import com.nasmusic.tv.util.NetAddressGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import java.net.URLEncoder
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * TuneHub（tunehub.sayqz.com）后端（方案 §9.2）。
 *
 * 平台：kuwo / qq（**netease 分支不实现** —— 它是 qijieya meting 套壳，
 * Meting 端点清单已覆盖；实现它等于把 Meting 端点清单复制进本通道，方案 §9.4）。
 *
 * - kuwo 搜索：GET `search.kuwo.cn/r.s`（`MUSICRID` 剥 `MUSIC_` 前缀得平台原生 ID）；
 * - qq 搜索：POST `u.y.qq.com/cgi-bin/musicu.fcg`（`req.data.body.song.list`）；
 * - 取链：POST `tunehub.sayqz.com/api/v1/parse?`，响应 `data.data[0].url`
 *   （相对路径需 `urljoin` 成绝对 URL）。
 *
 * ⚠️ 协议事实源自 musicdl 源码逆向（方案 §9.2），上游随时可能改版
 * ⇒ 由 [BackendHealth] + 熔断 + 每季度复核兜底（方案 §9.6）。
 */
class TuneHubBackend(
    private val parseUrl: String = DEFAULT_PARSE_URL,
    private val kuwoSearchUrl: String = KUWO_SEARCH_URL,
    private val qqSearchUrl: String = QQ_SEARCH_URL,
    protected val client: OkHttpClient = defaultHttpClient(),
    protected val clock: () -> Long = System::currentTimeMillis,
) : HttpApiBackend {

    override val name: String = NAME

    private val throttle = HttpApiThrottle(clock = clock)
    private val health = BackendHealth(clock = clock)
    private val gson = Gson()

    override suspend fun search(keyword: String, limit: Int, platform: String): List<Song> =
        withContext(Dispatchers.IO) {
            if (keyword.isBlank()) return@withContext emptyList()
            // netease 分支不实现（qijieya 套壳，Meting 已有）—— 明确跳过而不是打一次必然失败的请求
            if (platform == NeteasePlatform) {
                AppLog.d(TAG, "$name netease 平台由 Meting 端点链覆盖，本后端不实现")
                return@withContext emptyList()
            }
            if (!throttle.admitSearch()) return@withContext emptyList()
            try {
                val songs = when (platform) {
                    KuwoPlatform -> searchKuwo(keyword, limit)
                    QqPlatform -> searchQq(keyword, limit)
                    // MED-4：不支持的平台直接跳过，不记失败（避免误降级健康徽标）
                    else -> return@withContext emptyList()
                }
                if (songs.isNotEmpty()) health.markSuccess() else health.markFailure()
                songs
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                AppLog.w(TAG, "$name search error: ${e.message}")
                emptyList()
            }
        }

    override suspend fun resolvePlayUrl(song: Song): String? = withContext(Dispatchers.IO) {
        val netId = song.networkId ?: return@withContext null
        val platform = song.networkPlatform ?: return@withContext null
        if (platform == NeteasePlatform) return@withContext null
        if (!throttle.beginResolve("${song.title}|${song.artist}")) return@withContext null
        try {
            val body = postParseForm(netId, platform) ?: return@withContext null
            val direct = parsePlayUrl(body) ?: run {
                health.markFailure()
                return@withContext null
            }
            val absolute = absoluteUrl(direct) ?: run {
                health.markFailure()
                return@withContext null
            }
            guardPlayUrl(absolute) ?: run {
                health.markFailure()
                return@withContext null
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLog.w(TAG, "$name resolve error: ${e.message}")
            null
        }
    }

    override fun healthStatus(): HttpApiBackend.Status = health.status()

    // ── 各平台搜索 ──

    /** kuwo：GET `search.kuwo.cn/r.s`；`MUSICRID` 剥 `MUSIC_` 前缀得平台原生 ID。 */
    private fun searchKuwo(keyword: String, limit: Int): List<Song> {
        val url = kuwoSearchUrl +
            "?all=${enc(keyword)}&ft=music&itemset=web_2013&client=kt" +
            "&pn=1&rn=${limit.coerceAtLeast(1)}&rformat=json&encoding=utf8"
        val body = get(url) ?: return emptyList()
        return try {
            val root = gson.fromJson(body, JsonObject::class.java) ?: return emptyList()
            val abslist = root.getAsJsonArray("abslist") ?: return emptyList()
            (0 until abslist.size()).mapNotNull { i ->
                try {
                    val obj = abslist[i].asJsonObject
                    // ⛔ MUSICRID 必须剥前缀（方案 §9.4 红线：networkId 平台原生）
                    val rawId = obj.str("MUSICRID") ?: return@mapNotNull null
                    val id = rawId.removePrefix(MUSIC_PREFIX)
                    if (id.isBlank()) return@mapNotNull null
                    val title = obj.str("NAME") ?: return@mapNotNull null
                    Song(
                        id = NetworkSongId.forNetworkSong(NetworkSongId.HTTP_API_SOURCE, id),
                        title = title,
                        artist = obj.str("ARTIST").orEmpty(),
                        album = obj.str("ALBUM").orEmpty(),
                        isNetworkSong = true,
                        networkSource = NetworkSongId.HTTP_API_SOURCE,
                        networkId = id,
                        networkPlatform = KuwoPlatform,
                    )
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    AppLog.d(TAG, "searchKuwo[$i] skip: ${e.message}")
                    null
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLog.w(TAG, "$name searchKuwo error: ${e.message}")
            emptyList()
        }
    }

    /** qq：POST `u.y.qq.com/cgi-bin/musicu.fcg`；`req.data.body.song.list`。 */
    private fun searchQq(keyword: String, limit: Int): List<Song> {
        val payload = JsonObject().apply {
            add("comm", JsonObject().apply {
                addProperty("ct", "24")
                addProperty("cv", "0")
            })
            add("req", JsonObject().apply {
                addProperty("module", "music.search.SearchCgiService")
                addProperty("method", "DoSearchForCgi")
                add("param", JsonObject().apply {
                    addProperty("query", keyword)
                    addProperty("category", "15")
                    addProperty("page", 1)
                    addProperty("pagesize", limit.coerceAtLeast(1))
                    addProperty("ga", 1)
                })
            })
        }
        val body = postJson(qqSearchUrl, gson.toJson(payload)) ?: return emptyList()
        return try {
            val root = gson.fromJson(body, JsonObject::class.java) ?: return emptyList()
            val req = root.getAsJsonObject("req") ?: return emptyList()
            val data = req.getAsJsonObject("data") ?: return emptyList()
            val songList = data
                .getAsJsonObject("body")
                ?.getAsJsonObject("song")
                ?.getAsJsonArray("list") ?: return emptyList()
            (0 until songList.size()).mapNotNull { i ->
                try {
                    val obj = songList[i].asJsonObject
                    val mid = obj.str("songmid") ?: return@mapNotNull null
                    val title = obj.str("songname") ?: return@mapNotNull null
                    val artist = obj.getAsJsonArray("singer")
                        ?.takeIf { it.size() > 0 }
                        ?.let { it[0].asJsonObject }
                        ?.str("name")
                        .orEmpty()
                    Song(
                        id = NetworkSongId.forNetworkSong(NetworkSongId.HTTP_API_SOURCE, mid),
                        title = title,
                        artist = artist,
                        album = obj.str("albumname").orEmpty(),
                        isNetworkSong = true,
                        networkSource = NetworkSongId.HTTP_API_SOURCE,
                        networkId = mid,
                        networkPlatform = QqPlatform,
                    )
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    AppLog.d(TAG, "searchQq[$i] skip: ${e.message}")
                    null
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLog.w(TAG, "$name searchQq error: ${e.message}")
            emptyList()
        }
    }

    // ── 取链 ──

    /** POST parse 端点（form `id/platform/quality`）；响应 `data.data[0].url`。 */
    private fun postParseForm(netId: String, platform: String): String? {
        val form = okhttp3.FormBody.Builder()
            .add("id", netId)
            .add("platform", platform)
            .add("quality", "320")
            .build()
        return executeText(Request.Builder().url(parseUrl).post(form).build())
    }

    private fun parsePlayUrl(body: String): String? = try {
        val root = gson.fromJson(body, JsonObject::class.java) ?: return null
        root.getAsJsonObject("data")
            ?.getAsJsonArray("data")
            ?.firstOrNull()
            ?.asJsonObject
            ?.str("url")
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        AppLog.w(TAG, "$name parsePlayUrl error: ${e.message}")
        null
    }

    /** 相对路径 → 绝对 URL（基准 = parse 端点，方案 §9.2 共性约束）。 */
    private fun absoluteUrl(relative: String): String? = try {
        URL(URL(parseUrl), relative).toString()
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        AppLog.w(TAG, "$name urljoin failed: $relative")
        null
    }

    /**
     * F6：播放直链出站前的统一地址守卫（与 GdBackend / MetingApiService 同口径）。
     * 命中内网 / 回环 / 云元数据 ⇒ 按解析失败处理。
     */
    protected fun guardPlayUrl(url: String): String? {
        val reason = NetAddressGuard.rejectReasonForPlayback(url) ?: return url
        AppLog.w(TAG, "$name resolvePlayUrl: 拒绝放行播放直链 ($reason)")
        return null
    }

    // ── 低层 ──

    private fun get(url: String): String? = executeText(Request.Builder().url(url).get().build())

    private fun postJson(url: String, json: String): String? =
        executeText(
            Request.Builder()
                .url(url)
                .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
        )

    private fun executeText(request: Request): String? = try {
        client.newCall(request).execute().use { response ->
            when (response.code) {
                429 -> {
                    throttle.onTooManyRequests()
                    health.markUnavailable()
                    AppLog.w(TAG, "$name 命中 429，熔断 5 分钟")
                    null
                }
                !in 200..299 -> {
                    health.markFailure()
                    AppLog.w(TAG, "$name HTTP ${response.code}，本次失败")
                    null
                }
                else -> response.body?.source()
                    ?.let { readBodyLimited(it, 1L * 1024 * 1024) }
                    ?.takeIf { it.isNotBlank() }
            }
        }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        AppLog.w(TAG, "$name 请求失败：${e.message}")
        null
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun JsonObject.str(key: String): String? =
        this.get(key)?.takeUnless { it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }

    companion object {
        private const val TAG = "TuneHub"
        const val NAME = "tunehub"
        const val DEFAULT_PARSE_URL = "https://tunehub.sayqz.com/api/v1/parse?"

        const val KuwoPlatform = "kuwo"
        const val QqPlatform = "qq"
        const val NeteasePlatform = "netease"
        const val MUSIC_PREFIX = "MUSIC_"

        const val KUWO_SEARCH_URL = "http://search.kuwo.cn/r.s"
        const val QQ_SEARCH_URL = "https://u.y.qq.com/cgi-bin/musicu.fcg"

        fun defaultHttpClient(): OkHttpClient = com.nasmusic.tv.util.LegacyTlsTrust.newBuilder()
            .connectTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .callTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .build()

        /** 单请求超时（方案 §4C 数值定稿：新层独立 2s） */
        private const val REQUEST_TIMEOUT_MS = 2_000L
    }
}
