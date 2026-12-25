package com.nasmusic.tv.backend.network.httpapi

import com.nasmusic.tv.backend.network.NetworkMusicService
import com.nasmusic.tv.backend.network.NetworkSongId
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.util.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * 【HTTP API】通道服务（方案 §9.1）：`sourceId = lx_http` 的**单一身份**内部
 * 串行回退多个后端适配器（GD / 煎饼搜 / 小白 / TuneHub）。
 *
 * ⛔ 不新增 sourceId：来源身份三件套（`SearchAggregator` 过滤集合 / `SourceVisibility`
 * OR 判定 / `NetworkSongId`）与设置页开关语义全部零改动（方案 §9.4 踩坑预警第 1 条）。
 *
 * 调度语义对齐 Meting 端点链（§4B 已验证的模式，方案 §9.1）：
 * - **用户选的默认后端始终第一**（显示序与尝试序都如此），其余按健康降序；
 * - 搜索与取链各自**串行**尝试，命中即返回（不并行，避免时延叠加）；
 * - 冷却中的后端（429 熔断 / 连败 3 次）不再尝试，但**不**被移出列表
 *   （冷却到期自动回到链里，与 Meting 端点健康语义一致）。
 *
 * 节流 / 熔断 / 健康全部按后端独立（各持一份 [HttpApiThrottle] + [BackendHealth]）。
 */
class HttpApiMusicService(
    /** 平台兜底（`Song.networkPlatform` 缺失时的搜索平台）。 */
    private val platformProvider: () -> String = { "netease" },
    /** 后端列表（生产 = 四个内置后端；测试注入假后端）。 */
    private val backends: () -> List<HttpApiBackend> = { defaultBackends() },
    /** 默认后端名（DataStore `http_api_default_backend`；缺省 "gd" ⇒ 老用户零感知）。 */
    private val defaultBackendProvider: () -> String = { GdBackend.NAME },
) : NetworkMusicService {

    /** H1：实例缓存——默认 lambda 只构造一次，节流/熔断/健康/cookie 状态在 service 生命周期内共享。 */
    private val backendInstances: List<HttpApiBackend> by lazy { backends() }

    override val sourceId: String = NetworkSongId.HTTP_API_SOURCE

    companion object {
        private const val TAG = "HttpApiMusicService"

        /**
         * 生产环境的内置后端（方案 §9.1 架构图 + 2026-12-25 增补）。
         *
         * Satania 前置：原四个后端集体失效（GD 521 / 煎饼搜证书 / 小白 DNS /
         * TuneHub 不覆盖 netease），新后端必须排在默认与 fallback 首位才能在
         * 冷启动首次搜索/取链就命中，旧四个保留不删（用户既有选择不失效）。
         */
        fun defaultBackends(httpClient: OkHttpClient = GdBackend.defaultHttpClient()): List<HttpApiBackend> =
            // N10（2026-12-12 审查）：四个旧后端共用同一个 OkHttpClient，
            // 避免多套常驻 Dispatcher/连接池在电视端压垮 WiFi 栈。
            listOf(
                SataniaBackend(),
                GdBackend(client = httpClient),
                JbsouBackend(client = httpClient),
                XiaoBaiBackend(client = httpClient),
                TuneHubBackend(client = httpClient),
            )
    }

    override suspend fun search(keyword: String, limit: Int): List<Song> = withContext(Dispatchers.IO) {
        for (backend in orderedBackends()) {
            if (backend.healthStatus() == HttpApiBackend.Status.COOLDOWN) continue
            try {
                val songs = backend.search(keyword, limit, platformProvider())
                if (songs.isNotEmpty()) {
                    AppLog.d(TAG, "search 命中后端 ${backend.name}")
                    return@withContext songs
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                AppLog.w(TAG, "backend ${backend.name} search failed: ${e.message}")
            }
        }
        emptyList()
    }

    override suspend fun resolvePlayUrl(song: Song): String? = withContext(Dispatchers.IO) {
        for (backend in orderedBackends()) {
            if (backend.healthStatus() == HttpApiBackend.Status.COOLDOWN) continue
            try {
                val url = backend.resolvePlayUrl(song)
                if (url != null) {
                    AppLog.d(TAG, "resolve 命中后端 ${backend.name}")
                    return@withContext url
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                AppLog.w(TAG, "backend ${backend.name} resolve failed: ${e.message}")
            }
        }
        null
    }

    // ── 接口义务：getPlaylist / resolveLyrics 无默认，显式返回空（与 JamendoService 同写法） ──
    override suspend fun getPlaylist(playlistId: String): List<Song> = emptyList()
    override suspend fun resolveLyrics(song: Song): String? = null

    // ── 设置页（方案 §9.3 阶段三） ──

    /** 后端名册（设置页行渲染用；顺序 = 默认第一 + 健康降序）。 */
    fun backendCatalog(): List<HttpApiBackend> = orderedBackends()

    /** 当前默认后端名（设置页「✓」标记用）。 */
    fun defaultBackendName(): String = resolveDefaultName(backendInstances.map { it.name })

    /** 指定后端的健康徽标快照（设置页用；未知名返回 null）。 */
    fun healthStatus(name: String): HttpApiBackend.Status? =
        backendInstances.firstOrNull { it.name == name }?.healthStatus()

    // ── 内部 ──

    /**
     * 尝试序 = 默认后端第一 + 其余按健康降序（HEALTHY → DEGRADED → COOLDOWN，稳定排序）。
     *
     * ⚠️ 默认后端不在列表里（用户手改成未知名）时回退首个 —— ⛔ 不要让整通道
     * 因为一个坏值全灭（`AppPreferences.normalizeHttpApiBackend` 已做写盘归一化，
     * 这里是运行期第二道）。
     */
    private fun orderedBackends(): List<HttpApiBackend> {
        val all = backendInstances
        if (all.isEmpty()) return emptyList()
        val default = resolveDefaultName(all.map { it.name })
        return buildList {
            all.firstOrNull { it.name == default }?.let { add(it) }
            all.filter { it.name != default }
                .sortedBy { it.healthStatus().ordinal }
                .forEach { add(it) }
        }
    }

    private fun resolveDefaultName(names: List<String>): String {
        val wanted = defaultBackendProvider()
        return if (wanted in names) wanted else names.first()
    }
}
