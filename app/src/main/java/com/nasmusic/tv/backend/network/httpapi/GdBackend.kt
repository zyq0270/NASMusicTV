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
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * GD Music API 后端（`music-api.gdstudio.xyz`，CC BY-NC 4.0 仅非商业）。
 *
 * 从 `GdMusicApiService` **原样提取**（方案 §9.3 阶段一第 2 条：行为逐字符不变）——
 * 搜索 / 取链 / 节流 / 429 熔断 / 地址守卫全部与提取前一致，只是从「整个服务」
 * 变成「通道内的一个后端」。
 *
 * 协议（官方 plain HTTP JSON）：
 * - 搜索 `?types=search&source=<平台>&name=<关键词>&count=<n>`
 * - 取链 `?types=url&source=<平台>&id=<id>&quality=320`
 *
 * 合规：App 是调用方不分发其代码，README/文档署名。⛔ 不传任何卡密 / apikey。
 */
class GdBackend(
    /** 平台兜底（song.networkPlatform 缺失时用；搜索结果一律以响应 source 字段为准）。 */
    private val platformProvider: () -> String = { "netease" },
    private val baseUrl: String = DEFAULT_BASE_URL,
    protected val client: OkHttpClient = defaultHttpClient(),
    protected val clock: () -> Long = System::currentTimeMillis,
) : HttpApiBackend {

    override val name: String = NAME

    private val throttle = HttpApiThrottle(clock = clock)
    private val gson = Gson()

    override suspend fun search(keyword: String, limit: Int, platform: String): List<Song> =
        withContext(Dispatchers.IO) {
            if (keyword.isBlank() || !throttle.admitSearch()) return@withContext emptyList()
            val params = "types=search&source=${enc(platform)}&name=${enc(keyword)}" +
                (if (limit > 0) "&count=$limit" else "")
            val body = get(params) ?: return@withContext emptyList()
            parseSearch(body, platform)
        }

    override suspend fun resolvePlayUrl(song: Song): String? = withContext(Dispatchers.IO) {
        val netId = song.networkId ?: return@withContext null
        // 去重判定 + 窗口配额预留必须**在同一次持锁**里完成：拆成两步时两个并行 prefetch
        // 会同时读到「未取过链」而双双放行（丢更新），进而重复取链 / 突破 45 次上限。
        if (!throttle.beginResolve("${song.title}|${song.artist}")) return@withContext null

        val platform = song.networkPlatform ?: platformProvider()
        val params = "types=url&source=${enc(platform)}&id=${enc(netId)}&quality=320"
        val body = get(params) ?: return@withContext null
        val url = parsePlayUrl(body) ?: return@withContext null
        guardPlayUrl(url)
    }

    override fun healthStatus(): HttpApiBackend.Status =
        if (throttle.isCircuitBroken()) HttpApiBackend.Status.COOLDOWN else HttpApiBackend.Status.HEALTHY

    // ── 内部（提取自 GdMusicApiService，注释逐字保留） ──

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
    protected fun guardPlayUrl(url: String): String? {
        val reason = NetAddressGuard.rejectReasonForPlayback(url) ?: return url
        AppLog.w(TAG, "resolvePlayUrl: 拒绝放行播放直链 ($reason)")
        return null
    }

    private fun get(params: String): String? = try {
        client.newCall(Request.Builder().url("$baseUrl?$params").get().build()).execute().use { response ->
            when (response.code) {
                429 -> {
                    throttle.onTooManyRequests()
                    AppLog.w(TAG, "命中 429，熔断 5 分钟")
                    null
                }
                !in 200..299 -> {
                    AppLog.w(TAG, "HTTP ${response.code}，本次失败")
                    null
                }
                else -> response.body?.source()
                    ?.let { readBodyLimited(it, 1L * 1024 * 1024) }
                    ?.takeIf { it.isNotBlank() }
            }
        }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        AppLog.w(TAG, "请求失败：${e.message}")
        null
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
                    id = NetworkSongId.forNetworkSong(NetworkSongId.HTTP_API_SOURCE, id),
                    title = title,
                    artist = artist,
                    album = obj.str("album").orEmpty(),
                    coverUrl = obj.str("pic_id")?.let { picUrl(it, obj.str("source") ?: platform) },
                    isNetworkSong = true,
                    networkSource = NetworkSongId.HTTP_API_SOURCE,
                    networkId = id,
                    // ⚠️ 必须写平台快照：enhancer 据此按原平台取链，收藏回放不串台
                    networkPlatform = obj.str("source") ?: platform,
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

    private fun parsePlayUrl(body: String): String? = try {
        val obj = gson.fromJson(body, JsonObject::class.java) ?: return null
        obj.str("url")?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        AppLog.w(TAG, "parsePlayUrl error: ${e.message}")
        null
    }

    /** LOW-3：封面 source 以响应 obj.source 为准（缺省回退到请求平台），不再硬编码 netease。 */
    private fun picUrl(picId: String, source: String): String =
        "https://music-api.gdstudio.xyz/api.php?types=pic&source=${enc(source)}&id=${enc(picId)}"

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun JsonObject.str(key: String): String? =
        this.get(key)?.takeUnless { it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }

    companion object {
        private const val TAG = "GdMusicApi"
        const val NAME = "gd"
        const val DEFAULT_BASE_URL = "https://music-api.gdstudio.xyz/api.php"

        fun defaultHttpClient(): OkHttpClient = com.nasmusic.tv.util.LegacyTlsTrust.newBuilder()
            .connectTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .callTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()

        /** 单请求超时（方案 §4C 数值定稿：新层独立 2s） */
        private const val REQUEST_TIMEOUT_MS = 2_000L
    }
}
