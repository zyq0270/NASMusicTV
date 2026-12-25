package com.nasmusic.tv.backend.network.httpapi

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.nasmusic.tv.backend.network.NetworkSongId
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.util.NetAddressGuard
import com.nasmusic.tv.util.readBodyLimited
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * 聚合 form 后端的抽象基类（方案 §9.2：煎饼搜 / 小白音乐**同源克隆、协议一致**，
 * 一个适配器覆盖两者）。子类只填：根路径 URL、header 差异、cookie 预热钩子。
 *
 * 共性协议（两个后端全部命中）：
 * - 搜索：POST 根路径，form `input=<kw>&filter=name&type=<platform>&page=1`；
 * - 响应结构 `{songid, name, url, cover, lrc}`，**`songid` 即平台原生 ID**
 *   （天然满足 `networkId` 平台原生约束，方案 §9.4 红线）；
 * - **`url` 字段是相对路径** —— `resolvePlayUrl` 必须 `urljoin` 成绝对 URL
 *   才能交给 ExoPlayer，⛔ 不能把相对路径直接当 streamUrl；
 * - 直链时效短 —— 取链以播放时重新搜索解析为准（沿用「网络歌曲 streamUrl
 *   不持久化、每次播放实时解析」模式）。
 *
 * 节流 / 熔断 / 健康：每个后端各持一份 [HttpApiThrottle] + [BackendHealth]，
 * ⛔ 不要提到通道级共享（方案 §9.3 阶段二第 6 条：各后端独立限流）。
 */
abstract class AggregatorFormBackend(
    /** 站点根路径（如 `https://www.jbsou.cn`）—— 相对路径直链的拼接基准。 */
    protected val baseUrl: String,
    protected val client: OkHttpClient = defaultHttpClient(),
    protected val clock: () -> Long = System::currentTimeMillis,
) : HttpApiBackend {

    abstract override val name: String

    /** 子类的 header 差异（煎饼搜无特殊头；小白带 origin / x-requested-with）。 */
    protected abstract fun requestHeaders(): Map<String, String>

    /**
     * cookie 预热钩子（煎饼搜独有：两次 GET 主页拿 `mk_visit` cookie）。
     * 基类空实现 ⇒ 小白等无预热需求的后端零改动。
     *
     * ⚠️ 失败要降级为「该后端不可用」（方案 §9.4 踩坑预警第 4 条）：
     * 抛异常 ⇒ 记 COOLDOWN 并短路本后端，⛔ 不要让整通道崩掉。
     */
    protected open suspend fun warmUp(): Boolean = true

    private val throttle = HttpApiThrottle(clock = clock)
    private val health = BackendHealth(clock = clock)

    /** 预热一次性（成功后不再重复；失败进冷却，冷却结束后允许重试）。 */
    @Volatile
    private var warmedUp = false

    private val gson = Gson()

    override suspend fun search(keyword: String, limit: Int, platform: String): List<Song> =
        withContext(Dispatchers.IO) {
            if (keyword.isBlank()) return@withContext emptyList()
            if (!ensureReady()) return@withContext emptyList()
            if (!throttle.admitSearch()) return@withContext emptyList()
            try {
                val body = postSearchForm(keyword, platform)
                val songs = parseSearch(body, platform)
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
        if (!ensureReady()) return@withContext null
        // 去重判定 + 窗口配额预留必须**在同一次持锁**里完成（同 Gd 提取前口径）：
        // 拆成两步时两个并行 prefetch 会同时读到「未取过链」而双双放行。
        if (!throttle.beginResolve("${song.title}|${song.artist}")) return@withContext null
        try {
            // N01（2026-12-12 审查）：原实现只按 title 搜、匹配不到退回首条 ⇒ 点 A 歌听到 B 歌。
            // 改为 title+artist 联合搜，且只认精确 songid；匹配失败返回 null 交上层回退 Meting。
            val query = if (song.artist.isBlank()) song.title else "${song.title} ${song.artist}"
            val body = postSearchForm(query, platform)
            val direct = pickDirectUrl(body, netId) ?: run {
                health.markFailure()
                return@withContext null
            }
            val absolute = absoluteUrl(direct) ?: run {
                health.markFailure()
                return@withContext null
            }
            val guarded = guardPlayUrl(absolute) ?: run {
                health.markFailure()
                return@withContext null
            }
            val finalUrl = followToFinal(guarded)
            if (finalUrl != null) health.markSuccess()
            finalUrl
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLog.w(TAG, "$name resolve error: ${e.message}")
            null
        }
    }

    override fun healthStatus(): HttpApiBackend.Status = health.status()

    // ── 内部 ──

    /**
     * 预热（必要时）+ 就绪判定。失败 ⇒ 记 COOLDOWN 并返回 false（该后端不可用）。
     *
     * ⚠️ 冷却到期后 [warmedUp] 仍是 false（预热失败没成功过）⇒ 允许重试预热。
     */
    private suspend fun ensureReady(): Boolean {
        if (warmedUp) return true
        return try {
            if (warmUp()) {
                warmedUp = true
                true
            } else {
                health.markUnavailable()
                false
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLog.w(TAG, "$name warm up failed: ${e.message}")
            health.markUnavailable()
            false
        }
    }

    /** POST 搜索 form（`input/filter/type/page`）。 */
    private suspend fun postSearchForm(keyword: String, platform: String): String {
        val form = FormBody.Builder()
            .add("input", keyword)
            .add("filter", "name")
            .add("type", platform)
            .add("page", "1")
            .build()
        val builder = Request.Builder()
            .url(baseUrl)
            .post(form)
        requestHeaders().forEach { (k, v) -> builder.header(k, v) }
        return executeText(builder.build()) ?: throw IllegalStateException("$name search returned empty")
    }

    protected fun parseSearch(body: String, platform: String): List<Song> = try {
        val root = gson.fromJson(body, JsonArray::class.java) ?: return emptyList()
        (0 until root.size()).mapNotNull { i ->
            try {
                val obj = root[i].asJsonObject
                val id = obj.str("songid") ?: return@mapNotNull null
                val title = obj.str("name") ?: return@mapNotNull null
                val artist = obj.str("artist").orEmpty()
                Song(
                    id = NetworkSongId.forNetworkSong(NetworkSongId.HTTP_API_SOURCE, id),
                    title = title,
                    artist = artist,
                    album = obj.str("album").orEmpty(),
                    coverUrl = obj.str("cover"),
                    isNetworkSong = true,
                    networkSource = NetworkSongId.HTTP_API_SOURCE,
                    networkId = id,
                    // ⚠️ 必须写平台快照：enhancer 据此按原平台取链，收藏回放不串台
                    networkPlatform = obj.str("source") ?: platform,
                )
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                AppLog.d(TAG, "$name parseSearch[$i] skip: ${e.message}")
                null
            }
        }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        AppLog.w(TAG, "$name parseSearch error: ${e.message}")
        emptyList()
    }

    /** 在搜索响应里取指定 songid 的直链（相对路径）；无精确匹配时退回首条。 */
    protected fun pickDirectUrl(body: String, netId: String): String? = try {
        val root = gson.fromJson(body, JsonArray::class.java) ?: return null
        (0 until root.size()).mapNotNull { i ->
            val obj = root[i].asJsonObject
            obj.str("songid")?.let { it to obj.str("url") }
        }.firstOrNull { (id, _) -> id == netId }?.second
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        AppLog.w(TAG, "$name pickDirectUrl error: ${e.message}")
        null
    }

    /** 相对路径 → 绝对 URL（方案 §9.2 共性约束：⛔ 不能把相对路径直接播）。 */
    protected fun absoluteUrl(relative: String): String? = try {
        URL(URL(baseUrl), relative).toString()
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        AppLog.w(TAG, "$name urljoin failed: $relative")
        null
    }

    /**
     * F6：播放直链出站前的统一地址守卫（与 GdBackend / MetingApiService 同口径）。
     * 端点被投毒即可把 `url` 指向回环 / 链路本地 / 云元数据 ⇒ 命中即按解析失败处理。
     */
    protected fun guardPlayUrl(url: String): String? {
        val reason = NetAddressGuard.rejectReasonForPlayback(url) ?: return url
        AppLog.w(TAG, "$name resolvePlayUrl: 拒绝放行播放直链 ($reason)")
        return null
    }

    /**
     * HEAD 手动跟随重定向拿最终绝对 URL（方案 §9.2 · H2 加固）。
     *
     * ⚠️ 不依赖 OkHttp 自动跟随：这里用 newBuilder().followRedirects(false) 独立关闭，
     * 不改全局 client（其它后端 POST 仍依赖 302）。每一跳（含首跳与最终 URL）都过 [guardPlayUrl]；被投毒的
     * Location 指向回环 / 链路本地 / 云元数据时立即返回 null，绝不把终址交给上层。
     */
    private fun followToFinal(url: String): String? {
        val noRedirectClient = client.newBuilder().followRedirects(false).build()
        var current = url
        var remaining = MAX_REDIRECT_HOPS
        var result: String? = null
        var done = false
        try {
            while (!done) {
                current = guardPlayUrl(current) ?: break
                noRedirectClient.newCall(Request.Builder().url(current).head().build())
                    .execute().use { response ->
                        when (response.code) {
                            in 300..399 -> {
                                val location = response.header("Location")
                                if (location == null || remaining <= 0) {
                                    if (remaining <= 0) AppLog.w(TAG, "$name HEAD redirect 超过 $MAX_REDIRECT_HOPS 跳")
                                    done = true
                                } else {
                                    remaining--
                                    current = URL(URL(current), location).toString()
                                }
                            }
                            in 200..299 -> {
                                result = guardPlayUrl(response.request.url.toString())
                                done = true
                            }
                            else -> {
                                // N09（2026-12-12 审查）：部分 CDN 对 HEAD 返回 405/403 但 GET 可用，
                                // 回退返回首跳已守卫的 URL，不丢弃可用直链。
                                result = guardPlayUrl(url)
                                done = true
                            }
                        }
                    }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLog.w(TAG, "$name HEAD follow failed: ${e.message}")
            return null
        }
        return result
    }

    protected fun executeText(request: Request): String? = try {
        client.newCall(request).execute().use { response ->
            when (response.code) {
                429 -> {
                    throttle.onTooManyRequests()
                    health.markUnavailable()
                    // N07（2026-12-12 审查）：cookie/预热态失效必须允许本进程重新预热，
                    // 否则冷却到期后仍用旧 cookie 永久循环失败。
                    warmedUp = false
                    AppLog.w(TAG, "$name 命中 429，熔断 5 分钟")
                    null
                }
                !in 200..299 -> {
                    health.markFailure()
                    warmedUp = false
                    AppLog.w(TAG, "$name HTTP ${response.code}，本次失败")
                    null
                }
                else -> response.body?.source()
                    ?.let { readBodyLimited(it, MAX_RESPONSE_BYTES) }
                    ?.takeIf { it.isNotBlank() }
            }
        }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        AppLog.w(TAG, "$name 请求失败：${e.message}")
        null
    }

    companion object {
        private const val TAG = "HttpApiBackend"

        fun defaultHttpClient(): OkHttpClient = com.nasmusic.tv.util.LegacyTlsTrust.newBuilder()
            .connectTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .callTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            // H2：全局 client 保持自动跟随（Jbsou/XiaoBai 共用，POST 搜索依赖 302）。
            // 仅 followToFinal 用 newBuilder().followRedirects(false) 独立逐跳守卫。
            .followRedirects(true)
            .build()

        /** 单请求超时（方案 §4C 数值定稿：新层独立 2s） */
        private const val REQUEST_TIMEOUT_MS = 2_000L

        /** N08（2026-12-12 审查）：httpapi 响应体上限，防第三方回超大正文 OOM。 */
        private const val MAX_RESPONSE_BYTES = 1L * 1024 * 1024

        /** H2：HEAD 手动重定向最大跳数（防环）。 */
        private const val MAX_REDIRECT_HOPS = 5

        private fun JsonObject.str(key: String): String? =
            this.get(key)?.takeUnless { it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }

        private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
    }
}
