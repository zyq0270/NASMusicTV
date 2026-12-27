package com.nasmusic.tv.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File
import java.util.Locale
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.nasmusic.tv.backend.network.MetingApiService
import com.nasmusic.tv.backend.network.NetworkSongId
import com.nasmusic.tv.backend.network.mv.BilibiliMvService
import com.nasmusic.tv.backend.photo.PhotoScaleMode
import com.nasmusic.tv.backend.playlist.PlaylistParsers
import com.nasmusic.tv.player.SeparationMode
import com.nasmusic.tv.data.model.AppSettings
import com.nasmusic.tv.data.model.BaiduTokens
import com.nasmusic.tv.data.model.CloudDriveConfig
import com.nasmusic.tv.data.model.CloudDriveType
import com.nasmusic.tv.data.model.EqualizerPreset
import com.nasmusic.tv.data.model.LocalPlaylist
import com.nasmusic.tv.data.model.NetworkFavoriteItem
import com.nasmusic.tv.data.model.PlayMode
import com.nasmusic.tv.data.model.PlaylistSongRef
import com.nasmusic.tv.data.model.QuickPickStat
import com.nasmusic.tv.data.model.SearchHistoryItem
import com.nasmusic.tv.data.model.ServerConfig
import com.nasmusic.tv.data.model.VisualizerTheme
import com.nasmusic.tv.data.model.VisualQuality
import com.nasmusic.tv.data.model.VolumeBalance
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.ThemeMode
import com.nasmusic.tv.data.model.resolveThemeMode
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.util.CryptoUtils
import com.nasmusic.tv.util.LogStore
import com.nasmusic.tv.visualizer.photo.PhotoTransitionId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * 应用偏好存储
 * 使用 DataStore 持久化服务器配置与通用设置
 *
 * 构造期为 `internal`：生产代码一律走 [getInstance] 单例（DataStore 要求同一文件
 * 只能有一个实例）；单元测试通过 internal 构造器为每个用例构造独立实例，避免
 * 单例跨用例串扰（Robolectric 每个用例有独立 dataDir，共享单例会导致 DataStore
 * 文件锁冲突与标记位污染）。
 */
class AppPreferences internal constructor(private val context: Context) {

    // =====================================================================
    // R-4 门面子域（键不迁移只搬访问器，DataStore 单例不变；调用方渐进迁移，
    // 旧 API 保留至全部调用点迁移后再 @Deprecated）
    // =====================================================================
    val server: ServerPrefs by lazy { ServerPrefs(this) }
    val player: PlayerPrefs by lazy { PlayerPrefs(this) }
    val lyrics: LyricsPrefs by lazy { LyricsPrefs(this) }
    val network: NetworkMusicPrefs by lazy { NetworkMusicPrefs(this) }

    /** 洛雪音源域（方案 §8：`settings_lx_enabled` + `settings_lx_sources`） */
    val lx: LxPrefs by lazy { LxPrefs(this) }
    val baidu: BaiduPrefs by lazy { BaiduPrefs(this) }
    val download: DownloadPrefs by lazy { DownloadPrefs(this) }
    val weather: WeatherPrefs by lazy { WeatherPrefs(this) }
    val visualizer: VisualizerPrefs by lazy { VisualizerPrefs(this) }
    val history: HistoryPrefs by lazy { HistoryPrefs(this) }
    val playlist: PlaylistPrefs by lazy { PlaylistPrefs(this) }
    val queue: QueuePrefs by lazy { QueuePrefs(this) }
    val languagePrefs: LanguagePrefs by lazy { LanguagePrefs(this) }
    val backup: BackupPrefs by lazy { BackupPrefs(this) }
    /** 显示域（屏幕方向等**设备本地**偏好；不进 AppSettings 备份 JSON，见 §5.3） */
    val display: DisplayPrefs by lazy { DisplayPrefs(this) }
    /** 照片墙域（§7.3，17 个字段；进 AppSettings 备份 JSON） */
    val photoWall: PhotoWallPrefs by lazy { PhotoWallPrefs(this) }

    companion object {
        private const val TAG = "AppPreferences"

        /** F2-6：音质档位常量（Meting br 值；AUTO 由 BandwidthEstimator 决策） */
        const val QUALITY_TIER_AUTO = 0
        const val QUALITY_TIER_LOSSLESS = 999
        const val QUALITY_TIER_HIGH = 320
        /** v2.35.0 多码率：补齐 192 档 */
        const val QUALITY_TIER_GOOD = 192
        const val QUALITY_TIER_STANDARD = 128

        /** 歌单导入历史最大保留条数（超出按 importedAt 淘汰最旧） */
        const val playlistImportHistoryMaxSize = 20

        /** 「从本地文件导入」挑过的备份文件最大登记条数（超出淘汰最旧） */
        const val importedBackupsMaxSize = 20

        /** 照片墙转场时长范围（ms，§7.3：300–2000） */
        val PHOTO_WALL_TRANSITION_MS_RANGE = 300..2000

        /** 照片墙停留时长范围（ms，§7.3：3000–30000；默认 8000） */
        val PHOTO_WALL_HOLD_MS_RANGE = 3_000..30_000

        /** URL 可达性持久化判定窗口（24h）：窗口内的「不可达」标记重启后不重测 */
        const val songReachabilityWindowMs = 24 * 60 * 60 * 1000L

        // ── 网络音乐源总开关的 key（= `NetworkMusicManager.services` 的 key，方案 §7.5）──
        /** 百度网盘源：开关**复用** `CloudDriveConfig.isActive`，不另存布尔 */
        const val SOURCE_BAIDU = "baidu"
        /** NAS 服务器作为音乐源（v2.39.8；不是 `NetworkMusicManager` 的 service，走 `backendRegistry`） */
        const val SOURCE_NAS = "nas"
        /** Jamendo 源 */
        const val SOURCE_JAMENDO = "jamendo"
        /** 洛雪取链通道：**不是 service**，是 Meting 的增强层（§7.5 / §8） */
        const val SOURCE_LX = "lx"
        /** 【HTTP API】默认后端（方案 §9.3 阶段三；缺省 "gd" ⇒ 老用户零感知） */
        // 2026-12-25：旧默认 gd 已失效（521/超时），切到实测可用的 Satania；
        // 旧四个后端仍全在 normalizeHttpApiBackend 白名单里，用户既有选择不失效。
        const val DEFAULT_HTTP_API_BACKEND = "satania"

        /**
         * 写真轮播间隔的合法档位（秒）：15 / 30 / 60，`0` = 关闭（写真方案 §6.6）。
         * ⚠️ 档位是 UI 要给用户排的固定几档，不是连续范围 ⇒ 用成员判定，不用 `coerceIn`。
         */
        val PHOTO_CAROUSEL_INTERVAL_SEC_OPTIONS: List<Int> = listOf(15, 30, 60, 0)

        /** 写真轮播间隔默认值（秒，写真方案 §6.6） */
        const val DEFAULT_PHOTO_CAROUSEL_INTERVAL_SEC = 30

        /**
         * 「默认源」的偏好顺序：默认源被关掉时，按此顺序取第一个已注册的源顶替。
         * ⛔ 不要依赖 `services` 的迭代顺序（`ConcurrentHashMap` 无序，重启后可能变）。
         */
        val NETWORK_SOURCE_PRIORITY: List<String> =
            listOf(NetworkSongId.METING_SOURCE, SOURCE_BAIDU, SOURCE_JAMENDO)

        /** 屏幕方向 SharedPreferences 镜像键（v2.36.0） */
        internal const val KEY_ORIENTATION_MIRROR = "screen_orientation"

        /** 主题模式 SharedPreferences 镜像键（冷启动窗口底色） */
        internal const val KEY_THEME_MODE_MIRROR = "theme_mode"

        @Volatile
        private var INSTANCE: AppPreferences? = null

        fun getInstance(context: Context): AppPreferences {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppPreferences(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val dataStore: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences> by lazy {
        // G5-02：必须给 corruptionHandler。默认行为是读到损坏的 preferences_pb 就抛
        // CorruptionException，而启动路径（NasMusicApp.readBootSnapshot）一旦抛出
        // 就会每次启动都崩，用户只能清应用数据（连接、收藏、设置全丢）。
        // ReplaceFileCorruptionHandler 会丢弃损坏文件并用空设置继续启动（自愈）。
        PreferenceDataStoreFactory.create(
            corruptionHandler = androidx.datastore.core.handlers.ReplaceFileCorruptionHandler {
                androidx.datastore.preferences.core.emptyPreferences()
            }
        ) {
            File(context.filesDir, "datastore/nas_music_tv.preferences_pb")
        }
    }

    // F2-1：月度播放统计仓库（依赖本类 dataStore/gson，recordPlayWithSong 原子联动写入）
    internal val playStatsRepo by lazy { com.nasmusic.tv.data.stats.PlayStatsRepository(this) }

    /** F2-1：供 PlayStatsRepository 读取的 DataStore 数据流（包内可见） */
    internal fun dataStoreData() = dataStore.data

    /** F2-1：供 PlayStatsRepository 复用的 Gson 实例（包内可见） */
    internal fun gson(): Gson = gson

    /**
     * 本机是否为电视 —— 决定「外接存储」开关的**平台相关默认值**（§6.8：电视 `true` / 手机 `false`）。
     *
     * ⚠️ 与 `NasMusicApp` 的 `isTVDevice` / `ui/components/FocusableSurface.isTVDevice()`
     * 用**同一套判据**（`android.software.leanback` / `android.hardware.type.television`），
     * 这里只是不需要 Composable 与 Activity Context 而已。三处判据必须一致，
     * 否则会出现「按电视给的默认值、按手机渲染的设置页」这类错位。
     *
     * ⚠️ `by lazy`：`hasSystemFeature` 在 API 22 上可能是一次 binder 调用，
     * 而本判定在 `appSettings` 每次发射时都会被读到（设备类型进程内不变，缓存安全）。
     */
    private val isTelevisionDevice: Boolean by lazy {
        context.packageManager.run {
            hasSystemFeature("android.software.leanback") ||
                hasSystemFeature("android.hardware.type.television")
        }
    }

    // =====================================================================
    // R-7（方案 2026-09）：
    // 1. 语言键双写（SharedPreferences 镜像 + DataStore 事实源）——
    //    attachBaseContext 只读镜像，零 IO、无 runBlocking（第一类修复）。
    // 2. provider 类键的 @Volatile 内存镜像（DataStore Flow 常驻收集更新）——
    //    get*Sync 读镜像，调用点零改动（第三类修复，路 A）。
    // =====================================================================

    /** 语言镜像（只服务冷启动 attachBaseContext，其余设置项不搞双写） */
    private val mirrorPrefs = context.getSharedPreferences("language_mirror", Context.MODE_PRIVATE)

    /**
     * 显示域镜像（只服务冷启动 `MainActivity.onCreate` 同步读屏幕方向）。
     *
     * 与 [mirrorPrefs] 同构：`@Volatile` 内存镜像 + SharedPreferences 落盘，
     * 冷启动（进程重启、Flow 尚未发射）也能拿到上次的方向，零 IO、零 `runBlocking`。
     */
    private val displayMirrorPrefs = context.getSharedPreferences("display_mirror", Context.MODE_PRIVATE)

    // ---- provider 键内存镜像（Application scope 常驻收集更新）----
    @Volatile private var cachedMusicSource: String = com.nasmusic.tv.data.model.MusicSource.DEFAULT_API_KEY
    @Volatile private var cachedDefaultNetworkSource: String = NetworkSongId.METING_SOURCE
    /** 网络源总开关镜像（§7.5；`isSourceEnabledSync` 读它） */
    @Volatile private var cachedMetingEnabled: Boolean = true
    /** 【HTTP API】源开关镜像（§4C；2026-12-09 更名，与 Meting 各自独立，默认关） */
    @Volatile private var cachedHttpApiEnabled: Boolean = false
    /** 【HTTP API】默认后端镜像（方案 §9.3 阶段三；缺省 "gd"） */
    @Volatile private var cachedHttpApiDefaultBackend: String = DEFAULT_HTTP_API_BACKEND
    @Volatile private var cachedNasMusicEnabled: Boolean = true
    @Volatile private var cachedJamendoEnabled: Boolean = true
    /** 洛雪取链通道总开关（§8，默认关；阶段 3 才接 UI） */
    @Volatile private var cachedLxEnabled: Boolean = false
    /** 百度网盘是否「启用且已登录」（= `CloudDriveConfig.isActive`，不落第二个布尔） */
    @Volatile private var cachedBaiduActive: Boolean = false
    /** F2-6：音质档位镜像（默认 AUTO） */
    @Volatile private var cachedQualityTier: Int = QUALITY_TIER_AUTO
    @Volatile private var cachedJamendoClientId: String = ""
    @Volatile private var cachedMetingApiBaseUrl: String = MetingApiService.DEFAULT_BASE_URL
    @Volatile private var cachedMvApiBaseUrl: String = BilibiliMvService.DEFAULT_BASE_URL
    /** 高质量分离模型自定义下载 URL 镜像（空=用内置默认候选列表） */
    @Volatile private var cachedModelDownloadUrl: String = ""
    @Volatile private var cachedLyricsKugouBaseUrl: String = com.nasmusic.tv.lyrics.LyricsNetworkProvider.DEFAULT_KUGOU_BASE_URL
    @Volatile private var cachedLyricsNeteaseBaseUrl: String = com.nasmusic.tv.lyrics.LyricsNetworkProvider.DEFAULT_NETEASE_BASE_URL
    /** 日志页级别过滤（设备本地偏好，默认「全部」） */
    @Volatile private var cachedLogsMinLevel: String = LogStore.LEVEL_DEBUG
    /** 下载位置镜像（INTERNAL/CUSTOM）：下载根解析在 IO 路径上同步读，不能 runBlocking */
    @Volatile private var cachedDownloadLocation: String = "INTERNAL"
    @Volatile private var cachedWeatherApiKey: String = ""
    /** 腾讯位置服务 WebService key（IP 定位首选链路，可留空） */
    @Volatile private var cachedTencentMapKey: String = ""

    /** 屏幕方向镜像（v2.36.0：冷启动首帧方向，默认 auto） */
    @Volatile private var cachedScreenOrientation: String =
        displayMirrorPrefs.getString(KEY_ORIENTATION_MIRROR, null) ?: "auto"

    /** 主题模式镜像（冷启动首帧窗口背景，默认跟随系统） */
    @Volatile private var cachedThemeMode: String =
        displayMirrorPrefs.getString(KEY_THEME_MODE_MIRROR, null) ?: ThemeMode.SYSTEM.key

    /** 镜像已启动收集标志（ensureMirrorScopeLoaded 只执行一次） */
    @Volatile private var mirrorStarted = false
    private val mirrorLock = Any()

    /**
     * 启动 provider 键镜像收集（由 NasMusicApp.onCreate 注入 applicationScope 调用，仅一次）。
     * 设置页改动 → DataStore 写入 → Flow 发射 → @Volatile 镜像更新 → get*Sync 立即生效。
     */
    fun startProviderMirrors(scope: kotlinx.coroutines.CoroutineScope) {
        synchronized(mirrorLock) {
            if (mirrorStarted) return
            mirrorStarted = true
        }
        // F-7：先做天气 Key 明文→加密一次性迁移（幂等），镜像再从加密键读
        scope.launch { migrateWeatherApiKeyIfNeeded() }
        scope.launch { migrateVolumeBalanceIfNeeded() }
        scope.launch {
            dataStore.data.map { prefs ->
                val enc = prefs[keyWeatherApiKeyEnc]
                if (!enc.isNullOrBlank()) {
                    try { com.nasmusic.tv.util.CryptoUtils.decrypt(enc) } catch (e: Exception) { "" }
                } else ""
            }.distinctUntilChanged().collect { cachedWeatherApiKey = it }
        }
        scope.launch {
            dataStore.data.map { it[keyDownloadLocation] ?: "INTERNAL" }
                .distinctUntilChanged().collect { cachedDownloadLocation = it }
        }
        scope.launch {
            dataStore.data.map { prefs ->
                val enc = prefs[keyTencentMapKeyEnc]
                if (!enc.isNullOrBlank()) {
                    try { com.nasmusic.tv.util.CryptoUtils.decrypt(enc) } catch (e: Exception) { "" }
                } else ""
            }.distinctUntilChanged().collect { cachedTencentMapKey = it }
        }
        scope.launch {
            dataStore.data.map { it[keyMusicSource] ?: com.nasmusic.tv.data.model.MusicSource.DEFAULT_API_KEY }
                .distinctUntilChanged().collect { cachedMusicSource = it }
        }
        scope.launch {
            dataStore.data.map { normalizeNetworkSourceKey(it[keyDefaultNetworkSource]) }
                .distinctUntilChanged().collect { cachedDefaultNetworkSource = it }
        }
        // 网络源总开关（方案 §7.5）：Meting / Jamendo / 洛雪各一个布尔；百度复用 baiduConfig.isActive
        scope.launch {
            dataStore.data.map { it[keyMetingEnabled] ?: true }
                .distinctUntilChanged().collect { cachedMetingEnabled = it }
        }
        scope.launch {
            // 【HTTP API】新键优先、旧键只读回退（方案 §9.7 迁移义务 2：老用户开关不丢）
            dataStore.data.map { it[keyHttpApiEnabled] ?: it[keyLxHttpEnabled] ?: false }
                .distinctUntilChanged().collect { cachedHttpApiEnabled = it }
        }
        scope.launch {
            dataStore.data.map { it[keyHttpApiDefaultBackend] ?: DEFAULT_HTTP_API_BACKEND }
                .distinctUntilChanged().collect { cachedHttpApiDefaultBackend = it }
        }
        scope.launch {
            dataStore.data.map { it[keyNasMusicEnabled] ?: true }
                .distinctUntilChanged().collect { cachedNasMusicEnabled = it }
        }
        scope.launch {
            dataStore.data.map { it[keyJamendoEnabled] ?: true }
                .distinctUntilChanged().collect { cachedJamendoEnabled = it }
        }
        scope.launch {
            dataStore.data.map { it[keyLxEnabled] ?: false }
                .distinctUntilChanged().collect { cachedLxEnabled = it }
        }
        scope.launch {
            dataStore.data.map { prefs ->
                loadCloudDriveConfigs(prefs[keyCloudDriveConfig] ?: "{}")[CloudDriveType.BAIDU.key]?.isActive ?: false
            }.distinctUntilChanged().collect { cachedBaiduActive = it }
        }
        // F2-6：音质档位镜像（qualityTierProvider 同步读，注册进 MetingApiService）
        scope.launch {
            dataStore.data.map { it[keyQualityTier] ?: QUALITY_TIER_AUTO }
                .distinctUntilChanged().collect { cachedQualityTier = it }
        }
        scope.launch {
            dataStore.data.map { it[keyJamendoClientId] ?: "" }
                .distinctUntilChanged().collect { cachedJamendoClientId = it }
        }
        scope.launch {
            dataStore.data.map { endpointOrDefault(it[keyMetingApiBaseUrl], MetingApiService.DEFAULT_BASE_URL) }
                .distinctUntilChanged().collect { cachedMetingApiBaseUrl = it }
        }
        scope.launch {
            dataStore.data.map { endpointOrDefault(it[keyMvApiBaseUrl], BilibiliMvService.DEFAULT_BASE_URL) }
                .distinctUntilChanged().collect { cachedMvApiBaseUrl = it }
        }
        scope.launch {
            dataStore.data.map { it[keyLyricsKugouBaseUrl] ?: com.nasmusic.tv.lyrics.LyricsNetworkProvider.DEFAULT_KUGOU_BASE_URL }
                .distinctUntilChanged().collect { cachedLyricsKugouBaseUrl = it }
        }
        scope.launch {
            dataStore.data.map { it[keyLyricsNeteaseBaseUrl] ?: com.nasmusic.tv.lyrics.LyricsNetworkProvider.DEFAULT_NETEASE_BASE_URL }
                .distinctUntilChanged().collect { cachedLyricsNeteaseBaseUrl = it }
        }
        scope.launch {
            dataStore.data.map { LogStore.normalizeLevel(it[keyLogsMinLevel] ?: LogStore.LEVEL_DEBUG) }
                .distinctUntilChanged().collect { cachedLogsMinLevel = it }
        }
        scope.launch {
            dataStore.data.map { it[keyModelDownloadUrl] ?: "" }
                .distinctUntilChanged().collect { cachedModelDownloadUrl = it }
        }
        // v2.36.0：屏幕方向镜像（MainActivity.onCreate 同步读，注册进 requestedOrientation 首帧）
        scope.launch {
            dataStore.data.map { it[keyScreenOrientation] ?: "auto" }
                .distinctUntilChanged().collect {
                    cachedScreenOrientation = it
                    displayMirrorPrefs.edit().putString(KEY_ORIENTATION_MIRROR, it).apply()
                }
        }
        // 主题模式镜像（MainActivity.onCreate 同步读，决定冷启动窗口底色）
        // ⚠️ 迁移必须走 resolveThemeMode：老用户只有 settings_dark_theme，
        //    直接 fromKey(null) 会回落 SYSTEM 并丢掉「显式选过浅色」。
        scope.launch {
            dataStore.data.map { prefs ->
                resolveThemeMode(
                    stored = prefs[keyThemeMode]?.let { ThemeMode.fromKey(it) },
                    legacyDark = prefs[keyDarkTheme]
                )
            }.distinctUntilChanged().collect {
                cachedThemeMode = it.key
                displayMirrorPrefs.edit().putString(KEY_THEME_MODE_MIRROR, it.key).apply()
            }
        }
        // （F-7：weather 镜像改读加密键，见上方 migrateWeatherApiKeyIfNeeded 后的收集块）
    }


    // --- 服务器配置 ---
    private val keyBackendType = stringPreferencesKey("server_backend_type")
    private val keyBaseUrl = stringPreferencesKey("server_base_url")
    private val keyApiToken = stringPreferencesKey("server_api_token")
    private val keyUsername = stringPreferencesKey("server_username")
    private val keyPassword = stringPreferencesKey("server_password")
    /**
     * 访问码 / 安全码（飞牛 fnOS 外网访问码）。**加密存储**——它与密码同级，
     * 明文落盘等于把访问凭证写进 prefs 文件。
     */
    private val keyAccessCode = stringPreferencesKey("server_access_code")
    private val keyServerConnected = booleanPreferencesKey("server_connected")
    private val keyServerDisplayName = stringPreferencesKey("server_display_name")

    // --- 通用设置 ---
    /** 旧布尔键：保留用于迁移与降级兼容，写入 [setThemeMode] 时同步维护 */
    private val keyDarkTheme = booleanPreferencesKey("settings_dark_theme")
    /** 三态主题模式："system" / "dark" / "light" */
    private val keyThemeMode = stringPreferencesKey("settings_theme_mode")
    private val keyAutoPlayNext = booleanPreferencesKey("settings_auto_play_next")
    private val keyAutoReplaceShortTrack = booleanPreferencesKey("settings_auto_replace_short_track")
    private val keyExtendedReloadScope = booleanPreferencesKey("settings_extended_reload_scope")
    private val keyPlayMode = intPreferencesKey("settings_play_mode")
    private val keyCacheLyrics = booleanPreferencesKey("settings_cache_lyrics")
    private val keyCacheCover = booleanPreferencesKey("settings_cache_cover")
    private val keyDefaultNetworkSource = stringPreferencesKey("settings_default_network_source")
    private val keyMetingApiBaseUrl = stringPreferencesKey("settings_meting_api_base_url")
    private val keyMvApiBaseUrl = stringPreferencesKey("settings_mv_api_base_url")
    private val keyModelDownloadUrl = stringPreferencesKey("settings_model_download_url")
    private val keyLyricsKugouBaseUrl = stringPreferencesKey("settings_lyrics_kugou_base_url")
    private val keyLyricsNeteaseBaseUrl = stringPreferencesKey("settings_lyrics_netease_base_url")
    private val keyJamendoClientId = stringPreferencesKey("settings_jamendo_client_id")
    /**
     * 网络源总开关（方案 §7.5 / §8）。默认值分别是 true / true / false ⇒
     * **升级后行为与旧版逐字节一致**（新增开关默认全开，洛雪是唯一例外）。
     */
    private val keyMetingEnabled = booleanPreferencesKey("settings_meting_enabled")
    /**
     * 【HTTP API】源开关（2026-12-09 由 settings_lx_http_enabled 更名，方案 §9.7）。
     * 旧键 [keyLxHttpEnabled] 保留做迁移读取：新键缺失时回退旧键值，老用户开关状态不丢。
     */
    private val keyHttpApiEnabled = booleanPreferencesKey("settings_http_api_enabled")
    /** 旧布尔键：只读迁移用（方案 §9.7 迁移义务 2），写入一律走 [keyHttpApiEnabled] */
    private val keyLxHttpEnabled = booleanPreferencesKey("settings_lx_http_enabled")
    /** 【HTTP API】默认后端（方案 §9.3 阶段三；缺省 "gd"，老用户零感知） */
    private val keyHttpApiDefaultBackend = stringPreferencesKey("http_api_default_backend")
    /** NAS 音乐源开关（v2.39.8，默认 true ⇒ 升级后行为不变） */
    private val keyNasMusicEnabled = booleanPreferencesKey("settings_nas_music_enabled")
    private val keyJamendoEnabled = booleanPreferencesKey("settings_jamendo_enabled")
    private val keyLxEnabled = booleanPreferencesKey("settings_lx_enabled")

    /** 洛雪脚本列表（JSON 数组，方案 §8；正文不入 DataStore） */
    private val keyLxSourcesJson = stringPreferencesKey("settings_lx_sources")

    // --- B-2 最近播放 & 播放次数（序列化为 JSON）---
    private val keyRecentSongs = stringPreferencesKey("recent_songs")
    private val keyRecentSongObjects = stringPreferencesKey("recent_song_objects")
    private val keyPlayCounts = stringPreferencesKey("play_counts")

    // --- 网络歌曲收藏（序列化为 JSON）---
    private val keyNetworkFavorites = stringPreferencesKey("network_favorites")

    // --- 本地歌单（序列化为 JSON，独立于 NAS 后端歌单）---
    private val keyLocalPlaylists = stringPreferencesKey("local_playlists")

    // --- 歌单导入（R：playlist-import-feature-plan）---
    private val keyPlaylistImportHistory = stringPreferencesKey("playlist_import_history")

    /**
     * 「从本地文件导入」挑过并恢复成功的备份文件登记（v2.39.4）。
     * 只登记 SAF 授权、换设备无意义，因此**不进备份导出内容**。
     */
    private val keyImportedBackups = stringPreferencesKey("imported_backup_files")
    /** songId → ReachabilityEntry（Map<String, {result, checkedAt}>，仅记录非 REACHABLE 判定） */
    private val keySongReachability = stringPreferencesKey("song_reachability")

    // --- 上次播放队列（序列化为 JSON，streamUrl 置空不持久化）---
    private val keyLastQueue = stringPreferencesKey("last_queue")

    // --- 天气电台设置 ---
    private val keyWeatherApiKey = stringPreferencesKey("weather_openweathermap_api_key")
    /**
     * F-7：加密存储键（OpenWeatherMap key 属付费资源凭证，泄露可被刷量；
     * 与服务器密码/百度 token 一致走 CryptoUtils AES-GCM。旧明文键保留做一次性迁移读取）。
     */
    private val keyWeatherApiKeyEnc = stringPreferencesKey("weather_openweathermap_api_key_enc")
    /** 腾讯位置服务 WebService key（同为付费资源凭证，走同一套 AES-GCM 加密存储） */
    private val keyTencentMapKeyEnc = stringPreferencesKey("weather_tencent_map_key_enc")

    // --- 封面滤镜设置（Phase 5） ---
    private val keyCoverFilterEnabled = booleanPreferencesKey("cover_filter_enabled")
    private val keyCoverFilterBlurRadius = doublePreferencesKey("cover_filter_blur_radius")
    private val keyCoverFilterDarkOverlay = doublePreferencesKey("cover_filter_dark_overlay")

    // --- 频谱显示设置 ---
    private val keyVisualizerTheme = stringPreferencesKey("settings_visualizer_theme")
    private val keyVisualizerQuality = stringPreferencesKey("visualizer_quality")

    /**
     * E50「千里江山」三版设色（0 = V-A / 1 = V-B / 2 = V-C；默认 2 = V-C）。
     *
     * ⛔ **不进 `AppSettings` 备份 JSON**：它是「这台设备上想看哪版设色」的**显示偏好**，
     * 与「屏幕方向 / 焦点高亮」同类（设备本地偏好）⇒ 从手机备份恢复到电视时
     * 不该改写电视上用户已经选好的设色版。
     */
    private val keyQianliColorVersion = intPreferencesKey("visualizer_qianli_color_version")

    /**
     * E53「歌词舞台」子模式序号（0..4；默认 0 = 歌词点阵）。
     *
     * ⛔ **不进 `AppSettings` 备份 JSON**：与 [keyQianliColorVersion] 同理 ——
     * 它是「这台设备上想看哪个歌词子模式」的**显示偏好**（设备本地），
     * 从手机备份恢复到电视时不该改写电视上用户已经选好的子模式。
     */
    private val keyLyricsStageMode = intPreferencesKey("visualizer_lyrics_stage_mode")

    /**
     * 沉浸页左侧封面样式（写真方案 §6.2 / §12.8）：存样式序号（= 枚举的 `ordinal`，
     * 取值契约见 [ImmersiveCoverStyleContract]），默认 0 = 封面。
     *
     * ⛔ **不进 `AppSettings` 备份 JSON**：与 [keyLyricsStageMode] 同理 ——
     * 它是「这台设备上想看哪种沉浸样式」的**显示偏好**（设备本地），
     * 从手机备份恢复到电视时不该改写电视上用户已经选好的样式。
     *
     * ⛔ 新样式**必须追加在枚举末尾**：这里存的是 `ordinal`，插在中间会让旧版本
     * 存下的值串档（旧 `1` = 黑胶会被读成新样式）。
     */
    private val keyImmersiveCoverStyleOrdinal = intPreferencesKey("immersive_cover_style_ordinal")

    /**
     * 写真轮播间隔（秒，写真方案 §6.6 / §12.8）：合法档位见
     * [PHOTO_CAROUSEL_INTERVAL_SEC_OPTIONS]，默认 [DEFAULT_PHOTO_CAROUSEL_INTERVAL_SEC]（30）；
     * `0` = 关闭轮播。
     */
    private val keyPhotoCarouselIntervalSec = intPreferencesKey("photo_carousel_interval_sec")

    // --- 照片墙（§7.3，17 个字段）---
    private val keyPhotoWallGalleryEnabled = booleanPreferencesKey("photo_wall_gallery_enabled")
    private val keyPhotoWallExternalEnabled = booleanPreferencesKey("photo_wall_external_enabled")
    private val keyPhotoWallJellyfinEnabled = booleanPreferencesKey("photo_wall_jellyfin_enabled")
    private val keyPhotoWallSourceBalance = booleanPreferencesKey("photo_wall_source_balance")
    private val keyPhotoWallDirUri = stringPreferencesKey("photo_wall_dir_uri")
    private val keyPhotoWallCommonDirsOnly = booleanPreferencesKey("photo_wall_common_dirs_only")
    private val keyPhotoWallFacesOnly = booleanPreferencesKey("photo_wall_faces_only")
    private val keyPhotoWallFaceScanDone = booleanPreferencesKey("photo_wall_face_scan_done")
    private val keyPhotoWallRandomTransition = booleanPreferencesKey("photo_wall_random_transition")
    private val keyPhotoWallFixedTransition = stringPreferencesKey("photo_wall_fixed_transition")
    private val keyPhotoWallTransitionMs = intPreferencesKey("photo_wall_transition_ms")
    private val keyPhotoWallHoldMs = intPreferencesKey("photo_wall_hold_ms")
    private val keyPhotoWallScaleMode = stringPreferencesKey("photo_wall_scale_mode")
    private val keyPhotoWallKenBurns = booleanPreferencesKey("photo_wall_ken_burns")
    private val keyPhotoWallAudioReactive = booleanPreferencesKey("photo_wall_audio_reactive")
    private val keyPhotoWallPulseZoom = booleanPreferencesKey("photo_wall_pulse_zoom")
    private val keyPhotoWallBreathe = booleanPreferencesKey("photo_wall_breathe")

    // --- 全局字体字号调整 ---
    private val keyFontAdjustment = intPreferencesKey("settings_font_adjustment")

    // --- 离线下载（需求 6/7/8/9）---
    private val keyDownloadEnabled = booleanPreferencesKey("settings_download_enabled")
    private val keyAutoDownloadOnPlay = booleanPreferencesKey("settings_auto_download_on_play")

    // --- 本地音乐总开关（§五，权限瘦身方案；关⇒不扫描/不进搜索源/曲库隐藏）---
    private val keyLocalMusicEnabled = booleanPreferencesKey("local_music_enabled")
    private val keyAutoDownloadLimit = intPreferencesKey("settings_auto_download_limit")
    private val keyDownloadLocation = stringPreferencesKey("settings_download_location")

    // --- 导出到外接设备：SAF 授权持久化 ---
    private val keyExportTreeUri = stringPreferencesKey("export_tree_uri")
    private val keyExportVolumeId = stringPreferencesKey("export_volume_id")

    // --- 首次曲库快捷键提示 ---
    private val keyShowLibraryShortcutHint = booleanPreferencesKey("show_library_shortcut_hint")

    // --- 网络音乐平台来源 ---
    private val keyMusicSource = stringPreferencesKey("music_source")

    // --- B-4 均衡器 ---
    private val keyEqualizerPreset = intPreferencesKey("equalizer_preset")
    private val keyEqualizerBands = stringPreferencesKey("equalizer_bands")

    // --- 语言设置 ---
    private val keyLanguage = stringPreferencesKey("settings_language")

    // --- 语言设置 Flow ---
    val language: Flow<String> = dataStore.data.map { it[keyLanguage] ?: "system" }

    // =====================================================================
    // v2.36.0 显示域：屏幕方向（设备本地偏好，**不进 AppSettings 备份 JSON**）
    //
    // ⚠️ 为什么不放进 AppSettings：`AppSettings` 会被 Gson 序列化进备份 JSON，
    // 屏幕方向属设备本地偏好 —— 从手机备份恢复到电视上会把电视锁成竖屏。
    // =====================================================================

    private val keyScreenOrientation = stringPreferencesKey("display_screen_orientation")

    /** 屏幕方向："auto"（跟随传感器 + 尊重系统旋转锁）/ "portrait" / "landscape" */
    val screenOrientation: Flow<String> = dataStore.data.map { it[keyScreenOrientation] ?: "auto" }

    suspend fun setScreenOrientation(value: String) {
        dataStore.edit { it[keyScreenOrientation] = value }
        displayMirrorPrefs.edit().putString(KEY_ORIENTATION_MIRROR, value).apply()
    }

    /**
     * 冷启动同步读屏幕方向（零 IO、零 `runBlocking`）。
     *
     * R-7 第三类修复（路 A）范式：读 `@Volatile` 内存镜像，镜像由
     * [startProviderMirrors] 里的常驻收集刷新。仅供 `MainActivity.onCreate`
     * 首帧设置 `requestedOrientation` 使用（避免闪一帧 manifest 默认值）。
     */
    fun getScreenOrientationSync(): String = cachedScreenOrientation

    // =====================================================================
    // v2.39.4 运行日志：级别过滤（设备本地偏好，**不进 AppSettings 备份 JSON**）
    // 与屏幕方向同理：这是「这台设备上想看到多少日志」的查看偏好，
    // 恢复到别的设备上没有意义。取值见 LogStore.LEVEL_*，默认 D（全部）。
    // =====================================================================
    private val keyLogsMinLevel = stringPreferencesKey("settings_logs_min_level")

    /** 日志页级别过滤（响应式；供 MainViewModel 在冷启动时补齐镜像尚未发射的窗口）。 */
    val logsMinLevel: Flow<String> = dataStore.data.map {
        LogStore.normalizeLevel(it[keyLogsMinLevel] ?: LogStore.LEVEL_DEBUG)
    }

    /** 同步读日志页级别过滤（LOGS 分区渲染时用，读 @Volatile 镜像）。 */
    fun getLogsMinLevelSync(): String = cachedLogsMinLevel

    suspend fun setLogsMinLevel(level: String) {
        dataStore.edit { it[keyLogsMinLevel] = LogStore.normalizeLevel(level) }
    }

    // --- 首次曲库快捷键提示 Flow ---
    val showLibraryShortcutHint: Flow<Boolean> = dataStore.data.map { it[keyShowLibraryShortcutHint] ?: true }

    suspend fun setShowLibraryShortcutHint(show: Boolean) {
        dataStore.edit { it[keyShowLibraryShortcutHint] = show }
    }

    /**
     * 同步获取当前语言设置。
     *
     * R-7 第一类修复：attachBaseContext 无法挂起，改读 SharedPreferences 镜像
     * （[setLanguage] 双写保证一致；镜像未命中时回退默认值并打点）。
     */
    fun getLanguageSync(): String {
        val mirrored = mirrorPrefs.getString("language", null)
        return mirrored ?: "system"
    }

    /** 语言双写：DataStore 事实源 + SharedPreferences 镜像（只服务冷启动） */
    suspend fun setLanguage(lang: String) {
        dataStore.edit { it[keyLanguage] = lang }
        mirrorPrefs.edit().putString("language", lang).apply()
    }

    /**
     * R-7（第一类）：老版本升级迁移——DataStore 已有语言值但镜像为空时补写镜像。
     * 由 NasMusicApp.onCreate 在首次读取镜像前调用（一次性，幂等）。
     */
    fun migrateLanguageMirrorIfNeeded() {
        if (mirrorPrefs.contains("language")) return
        try {
            val stored = runBlocking(Dispatchers.IO) {
                dataStore.data.first()[keyLanguage] ?: "system"
            }
            mirrorPrefs.edit().putString("language", stored).apply()
        } catch (e: Exception) {
            AppLog.w(TAG, "migrateLanguageMirrorIfNeeded failed", e)
        }
    }

    // --- K 歌模式：升降调 & 变速（全局记忆）---
    private val keyPitchSemitones = intPreferencesKey("k_pitch_semitones")
    private val keyPlaybackSpeed = doublePreferencesKey("k_playback_speed")

    val pitchSemitones: Flow<Int> = dataStore.data.map { it[keyPitchSemitones] ?: 0 }
    val playbackSpeed: Flow<Double> = dataStore.data.map { it[keyPlaybackSpeed] ?: 1.0 }

    suspend fun setPitchSemitones(semitones: Int) {
        dataStore.edit { it[keyPitchSemitones] = semitones }
    }

    suspend fun setPlaybackSpeed(speed: Double) {
        dataStore.edit { it[keyPlaybackSpeed] = speed }
    }

    // --- K 歌页面默认模式（true=进入K歌默认伴唱，false=默认原唱；默认 true）---
    private val keyKaraokeDefaultVocalRemoval = booleanPreferencesKey("k_karaoke_default_vocal_removal")

    val karaokeDefaultVocalRemoval: Flow<Boolean> = dataStore.data.map { it[keyKaraokeDefaultVocalRemoval] ?: true }

    suspend fun setKaraokeDefaultVocalRemoval(enabled: Boolean) {
        dataStore.edit { it[keyKaraokeDefaultVocalRemoval] = enabled }
    }

    // --- 伴奏分离模式（快速/高质量）---
    private val keySeparationMode = stringPreferencesKey("k_separation_mode")

    // 分离模式枚举在 player 层顶层（R-5 上提）。2026-10-06 删除此处兼容 typealias：
    // lint 的 K2 分析器在 CI 上对 member typealias 稳定崩溃（Inconsistency in the cache），
    // 消费方已全部直连 com.nasmusic.tv.player.SeparationMode。

    val separationMode: Flow<SeparationMode> = dataStore.data.map { prefs ->
        val value = prefs[keySeparationMode] ?: SeparationMode.FAST.value
        SeparationMode.entries.find { it.value == value } ?: SeparationMode.FAST
    }

    suspend fun setSeparationMode(mode: SeparationMode) {
        dataStore.edit { it[keySeparationMode] = mode.value }
    }

    // --- 播放统计 ---
    private val keyPlayRecords = stringPreferencesKey("play_records")

    // --- 搜索历史（序列化为 JSON，30 天 TTL + 上限 200 条）---
    private val keySearchHistory = stringPreferencesKey("search_history")

    // --- 快捷选择统计（JSON，按 类别+内容值 累计次数，上限裁剪，无 TTL）---
    private val keyQuickPickStats = stringPreferencesKey("quick_pick_stats")

    // --- 网盘配置（按 CloudDriveType 存取，JSON 序列化 CloudDriveConfig；token 字段加密）---
    private val keyCloudDriveConfig = stringPreferencesKey("cloud_drive_configs")

    private val gson = Gson()
    private val recentSongsMaxSize = 50
    private val networkFavoritesMaxSize = 500
    private val searchHistoryMaxSize = 200
    private val searchHistoryTtlMs = 30L * 24 * 60 * 60 * 1000  // 30 天
    private val quickPickStatsMaxSize = 300

    /**
     * 安全解析 JSON 偏好：解析失败时记录告警并返回 null（调用方应跳过回写，保留原数据），
     * 而非返回空集合后被无条件回写覆盖 —— 后者会把用户积累的数据（播放记录/收藏/歌单等）
     * 一次 JSON 异常（写入截断/字段变更）后抹成空。
     *
     * @param keyName 偏好键名（仅用于日志定位）
     * @param json 原始 JSON 字符串
     * @param parse 解析 lambda
     * @return 解析结果；解析失败返回 null
     */
    private inline fun <T> safeParseJson(keyName: String, json: String, parse: () -> T): T? {
        return try {
            parse()
        } catch (e: Exception) {
            AppLog.w(TAG, "JSON 解析失败，跳过回写以保留原数据 [$keyName]: ${e.message?.take(80)}")
            null
        }
    }


    // --- ServerConfig Flow ---
    val serverConfig: Flow<ServerConfig> = dataStore.data.map { prefs ->
        ServerConfig(
            backendType = prefs[keyBackendType] ?: ServerConfig.TYPE_JELLYFIN,
            baseUrl = prefs[keyBaseUrl] ?: "",
            apiToken = CryptoUtils.decrypt(prefs[keyApiToken] ?: ""),
            username = prefs[keyUsername] ?: "",
            password = CryptoUtils.decrypt(prefs[keyPassword] ?: ""),
            accessCode = CryptoUtils.decrypt(prefs[keyAccessCode] ?: ""),
            isConnected = prefs[keyServerConnected] ?: false,
            displayName = prefs[keyServerDisplayName] ?: ""
        )
    }

    suspend fun saveServerConfig(config: ServerConfig) {
        dataStore.edit { prefs ->
            prefs[keyBackendType] = config.backendType
            prefs[keyBaseUrl] = config.baseUrl
            prefs[keyApiToken] = CryptoUtils.encrypt(config.apiToken)
            prefs[keyUsername] = config.username
            prefs[keyPassword] = CryptoUtils.encrypt(config.password)
            // 访问码是凭据：绝不明文落盘（与 password / apiToken 同等对待）
            prefs[keyAccessCode] = CryptoUtils.encrypt(config.accessCode)
            prefs[keyServerConnected] = config.isConnected
            prefs[keyServerDisplayName] = config.displayName
        }
    }

    suspend fun setServerConnected(connected: Boolean, displayName: String = "") {
        dataStore.edit { prefs ->
            prefs[keyServerConnected] = connected
            if (displayName.isNotBlank()) {
                prefs[keyServerDisplayName] = displayName
            }
        }
    }

    suspend fun clearServerConfig() {
        dataStore.edit { prefs ->
            prefs.remove(keyBackendType)
            prefs.remove(keyBaseUrl)
            prefs.remove(keyApiToken)
            prefs.remove(keyUsername)
            prefs.remove(keyPassword)
            prefs.remove(keyAccessCode)
            prefs[keyServerConnected] = false
            prefs.remove(keyServerDisplayName)
        }
    }

    // --- B-2 最近播放 Flow ---
    val recentSongIds: Flow<List<String>> = dataStore.data.map { prefs ->
        val json = prefs[keyRecentSongs] ?: "[]"
        try {
            gson.fromJson<List<String>>(json, object : TypeToken<List<String>>() {}.type)
        } catch (e: Exception) { emptyList() }
    }

    // --- B-2 播放次数 Flow ---
    val playCounts: Flow<Map<String, Int>> = dataStore.data.map { prefs ->
        val json = prefs[keyPlayCounts] ?: "{}"
        try {
            gson.fromJson<Map<String, Int>>(json, object : TypeToken<Map<String, Int>>() {}.type)
        } catch (e: Exception) { emptyMap() }
    }

    /**
     * 获取最近播放 ID 列表（一次性读取，调用方需在协程中）
     */
    suspend fun getRecentSongIds(): List<String> {
        return try {
            dataStore.data.first().let { prefs ->
                val recentJson = prefs[keyRecentSongs] ?: "[]"
                gson.fromJson<List<String>>(recentJson, object : TypeToken<List<String>>() {}.type) ?: emptyList()
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * 记录一次播放（B-2）
     * 1. 添加到最近播放列表（去重 + LRU，最多 50 条）
     * 2. 播放次数 +1
     */
    suspend fun recordPlay(songId: String) {
        dataStore.edit { prefs ->
            // 更新最近播放
            val recentJson = prefs[keyRecentSongs] ?: "[]"
            val recentList = safeParseJson("recent_songs", recentJson) {
                gson.fromJson<MutableList<String>>(recentJson, object : TypeToken<MutableList<String>>() {}.type)
            }
            if (recentList != null) {
                val mutableRecent = recentList.toMutableList()
                mutableRecent.remove(songId) // 去重
                mutableRecent.add(0, songId)  // 最新放最前面
                if (mutableRecent.size > recentSongsMaxSize) {
                    mutableRecent.removeAt(mutableRecent.lastIndex)
                }
                prefs[keyRecentSongs] = gson.toJson(mutableRecent)
            }

            // 更新播放次数
            val countsJson = prefs[keyPlayCounts] ?: "{}"
            val counts = safeParseJson("play_counts", countsJson) {
                gson.fromJson<MutableMap<String, Int>>(countsJson, object : TypeToken<MutableMap<String, Int>>() {}.type)
            }
            if (counts != null) {
                counts[songId] = (counts[songId] ?: 0) + 1
                prefs[keyPlayCounts] = gson.toJson(counts)
            }
        }
    }

    // --- B-2b 最近播放完整歌曲对象（含网络歌曲，供"最近播放"区展示/播放）---
    private data class RecentSongObjectsData(val songs: List<Song> = emptyList())

    /** 最近播放区最大保留歌曲数 */
    private val recentSongsObjectsMaxSize = 50

    /**
     * 持久化前的 streamUrl 清理（修复：已下载/本地歌曲恢复后无法播放）：
     * 仅网络歌曲置空（直链有时效，播放时需重新解析）；
     * 本地歌曲（含已下载入库，isLocalSong=true）的 file:// URI 永久有效，必须保留，
     * 否则重启恢复队列 / 最近播放 / 本地歌单场景下无法回放。
     */
    private fun Song.stripVolatileStreamUrl(): Song =
        // 2026-09-25 审查修复（凭据明文落盘）：NAS 歌曲 streamUrl 含长期凭据
        // （Jellyfin api_key / Navidrome·Subsonic t=md5(password+salt) / 道理鱼 JWT），
        // 此前仅 isNetworkSong 置空，NAS 凭据 URL 随队列恢复/最近播放/本地歌单明文写入 DataStore。
        // 现改为仅本地歌曲保留 file:// URI（恢复播放经 adapter.getSongsByIds 重建）。
        // 例外：imported_ 前缀（m3u/json 歌单导入的 URL 直链 stub）——其 streamUrl 是
        // 永久直链、不含凭据，是唯一播放来源（PlaylistImporter.toBareSong 直接落地），
        // 置空会导致导入歌单无法播放（PlaylistImporterTest 已覆盖）。
        if (!isLocalSong && !id.startsWith(PlaylistParsers.IMPORTED_ID_PREFIX)) copy(streamUrl = null) else this

    /**
     * 记录一次最近播放的完整歌曲对象（网络歌曲 streamUrl 置空）。
     * 与 recordPlay 的 id 列表互补：这里存完整元数据，支持网络歌曲/未连 NAS 时展示。
     */
    suspend fun recordRecentSongObject(song: Song) {
        dataStore.edit { prefs ->
            val json = prefs[keyRecentSongObjects] ?: "{\"songs\":[]}"
            val data = safeParseJson("recent_song_objects", json) {
                gson.fromJson<RecentSongObjectsData>(json, RecentSongObjectsData::class.java)
            } ?: return@edit
            val list = data.songs.toMutableList()
            list.removeAll { it.id == song.id } // 去重（保留最新一条）
            // 网络歌曲 streamUrl 置空（直链有时效）；本地歌曲保留 file:// URI
            list.add(0, song.stripVolatileStreamUrl())
            if (list.size > recentSongsObjectsMaxSize) {
                list.removeAt(list.lastIndex)
            }
            prefs[keyRecentSongObjects] = gson.toJson(RecentSongObjectsData(list))
        }
    }

    /**
     * 合并记录播放：单次 DataStore edit 同时更新 id 列表 + 播放次数 + 完整歌曲对象。
     * 替代分别调用 [recordPlay] + [recordRecentSongObject]（两次 DataStore 写）。
     */
    suspend fun recordPlayWithSong(song: Song) {
        dataStore.edit { prefs ->
            val songId = song.id

            // 1. 更新最近播放 id 列表（去重 + LRU，最多 50 条）
            val recentJson = prefs[keyRecentSongs] ?: "[]"
            val recentList = safeParseJson("recent_songs", recentJson) {
                gson.fromJson<MutableList<String>>(recentJson, object : TypeToken<MutableList<String>>() {}.type)
            }
            if (recentList != null) {
                recentList.remove(songId)
                recentList.add(0, songId)
                if (recentList.size > recentSongsMaxSize) {
                    recentList.removeAt(recentList.lastIndex)
                }
                prefs[keyRecentSongs] = gson.toJson(recentList)
            }

            // 2. 更新播放次数
            val countsJson = prefs[keyPlayCounts] ?: "{}"
            val counts = safeParseJson("play_counts", countsJson) {
                gson.fromJson<MutableMap<String, Int>>(countsJson, object : TypeToken<MutableMap<String, Int>>() {}.type)
            }
            if (counts != null) {
                counts[songId] = (counts[songId] ?: 0) + 1
                prefs[keyPlayCounts] = gson.toJson(counts)
            }

            // 3. 更新完整歌曲对象（含网络歌曲，streamUrl 置空）
            val objJson = prefs[keyRecentSongObjects] ?: "{\"songs\":[]}"
            val objData = safeParseJson("recent_song_objects", objJson) {
                gson.fromJson<RecentSongObjectsData>(objJson, RecentSongObjectsData::class.java)
            }
            if (objData != null) {
                val objList = objData.songs.toMutableList()
                objList.removeAll { it.id == songId }
                objList.add(0, song.stripVolatileStreamUrl())
                if (objList.size > recentSongsObjectsMaxSize) {
                    objList.removeAt(objList.lastIndex)
                }
                prefs[keyRecentSongObjects] = gson.toJson(RecentSongObjectsData(objList))
            }

            // 4. 月度统计（F2-1）：与上述键同一次 edit 原子写入
            val now = System.currentTimeMillis()
            playStatsRepo.appendMonthlyPlayInEdit(prefs, songId, now)
            // 5. 按天统计（F2-5 热力图）：同一次 edit，保证与月度口径一致
            playStatsRepo.appendDailyPlayInEdit(prefs, now)
        }
    }

    /**
     * 一次性把 play_records 回填进按天统计（F2-5 热力图）。
     *
     * 幂等且零日常开销：标记已置位时**直接返回，不进入 edit**。
     * 由统计页首次加载时触发（见 PlayStatsViewModel.loadStats）。
     */
    suspend fun backfillDailyStatsOnce() {
        if (dataStore.data.first()[playStatsRepo.keyDailyBackfilled] == true) return
        dataStore.edit { prefs ->
            val json = prefs[keyPlayRecords] ?: return@edit
            val data = safeParseJson("play_records", json) {
                gson.fromJson<PlayRecordsData>(json, PlayRecordsData::class.java)
            } ?: return@edit
            playStatsRepo.backfillDailyInEdit(prefs, data.records)
        }
    }

    /**
     * 获取最近播放歌曲对象（最新在前，streamUrl 为空需播放时重新解析）
     */
    suspend fun getRecentSongObjects(): List<Song> {
        return try {
            dataStore.data.first().let { prefs ->
                val json = prefs[keyRecentSongObjects] ?: "{\"songs\":[]}"
                val data = gson.fromJson<RecentSongObjectsData>(json, RecentSongObjectsData::class.java)
                data.songs
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "Failed to read recent song objects", e)
            emptyList()
        }
    }

    // --- B-4 均衡器 ---
    val equalizerPreset: Flow<EqualizerPreset> = dataStore.data.map { prefs ->
        val ordinal = prefs[keyEqualizerPreset] ?: 0
        EqualizerPreset.entries.getOrElse(ordinal) { EqualizerPreset.NORMAL }
    }

    suspend fun setEqualizerPreset(preset: EqualizerPreset) {
        dataStore.edit { it[keyEqualizerPreset] = preset.ordinal }
    }

    val equalizerBands: Flow<List<Float>> = dataStore.data.map { prefs ->
        val json = prefs[keyEqualizerBands] ?: "[]"
        try {
            gson.fromJson<List<Float>>(json, object : TypeToken<List<Float>>() {}.type)
        } catch (e: Exception) { emptyList() }
    }

    suspend fun setEqualizerBands(bands: List<Float>) {
        dataStore.edit { it[keyEqualizerBands] = gson.toJson(bands) }
    }

    suspend fun setEqualizerBand(index: Int, value: Float) {
        dataStore.edit { prefs ->
            val json = prefs[keyEqualizerBands] ?: "[]"
            val bands = safeParseJson("equalizer_bands", json) {
                gson.fromJson<List<Float>>(json, object : TypeToken<List<Float>>() {}.type)
                    .toMutableList()
            } ?: return@edit
            while (bands.size <= index) bands.add(0f)
            bands[index] = value
            prefs[keyEqualizerBands] = gson.toJson(bands)
        }
    }

    // --- AppSettings Flow ---
    val appSettings: Flow<AppSettings> = dataStore.data.map { prefs ->
        // 新键缺失 ⇒ 走旧布尔迁移（true=深色 / false=浅色）；两者都缺失 ⇒ 跟随系统
        val themeMode = resolveThemeMode(
            stored = prefs[keyThemeMode]?.let { ThemeMode.fromKey(it) },
            legacyDark = prefs[keyDarkTheme]
        )
        AppSettings(
            darkTheme = themeMode != ThemeMode.LIGHT,
            themeMode = themeMode,
            autoPlayNext = prefs[keyAutoPlayNext] ?: true,
            autoReplaceShortTrack = prefs[keyAutoReplaceShortTrack] ?: false,
            extendedReloadScope = prefs[keyExtendedReloadScope] ?: false,
            defaultPlayMode = PlayMode.fromOrdinal(prefs[keyPlayMode] ?: 0),
            cacheLyrics = prefs[keyCacheLyrics] ?: true,
            cacheCover = prefs[keyCacheCover] ?: true,
            defaultNetworkSource = normalizeNetworkSourceKey(prefs[keyDefaultNetworkSource]),
            metingEnabled = prefs[keyMetingEnabled] ?: true,
            nasMusicEnabled = prefs[keyNasMusicEnabled] ?: true,
            jamendoEnabled = prefs[keyJamendoEnabled] ?: true,
            httpApiEnabled = prefs[keyHttpApiEnabled] ?: prefs[keyLxHttpEnabled] ?: false,
            lxEnabled = prefs[keyLxEnabled] ?: false,
            metingApiBaseUrl = endpointOrDefault(prefs[keyMetingApiBaseUrl], MetingApiService.DEFAULT_BASE_URL),
            mvApiBaseUrl = endpointOrDefault(prefs[keyMvApiBaseUrl], BilibiliMvService.DEFAULT_BASE_URL),
            lyricsKugouBaseUrl = endpointOrDefault(prefs[keyLyricsKugouBaseUrl], com.nasmusic.tv.lyrics.LyricsNetworkProvider.DEFAULT_KUGOU_BASE_URL),
            lyricsNeteaseBaseUrl = endpointOrDefault(prefs[keyLyricsNeteaseBaseUrl], com.nasmusic.tv.lyrics.LyricsNetworkProvider.DEFAULT_NETEASE_BASE_URL),
            visualizerTheme = VisualizerTheme.fromKey(prefs[keyVisualizerTheme]),
            visualizerQuality = VisualQuality.fromKey(prefs[keyVisualizerQuality]),
            fontAdjustment = prefs[keyFontAdjustment] ?: 0,
            modelDownloadUrl = prefs[keyModelDownloadUrl] ?: "",
            language = prefs[keyLanguage] ?: "system",
            downloadEnabled = prefs[keyDownloadEnabled] ?: true,
            autoDownloadOnPlay = prefs[keyAutoDownloadOnPlay] ?: false,
            autoDownloadLimit = prefs[keyAutoDownloadLimit] ?: 50,
            downloadLocation = prefs[keyDownloadLocation] ?: "INTERNAL",
            localMusicEnabled = prefs[keyLocalMusicEnabled] ?: true,
            // ── 照片墙（§7.3）──
            // ⚠️ 「外接存储」默认值**按平台**：电视 true / 手机 false（§6.8）。
            //   其余字段的平台默认值相同，直接写字面量。
            photoWallGalleryEnabled = prefs[keyPhotoWallGalleryEnabled] ?: false,
            photoWallExternalEnabled = prefs[keyPhotoWallExternalEnabled] ?: isTelevisionDevice,
            photoWallJellyfinEnabled = prefs[keyPhotoWallJellyfinEnabled] ?: false,
            photoWallSourceBalance = prefs[keyPhotoWallSourceBalance] ?: false,
            photoWallDirUri = prefs[keyPhotoWallDirUri] ?: "",
            photoWallCommonDirsOnly = prefs[keyPhotoWallCommonDirsOnly] ?: true,
            photoWallFacesOnly = prefs[keyPhotoWallFacesOnly] ?: false,
            photoWallFaceScanDone = prefs[keyPhotoWallFaceScanDone] ?: false,
            photoWallRandomTransition = prefs[keyPhotoWallRandomTransition] ?: true,
            // 两个枚举都走各自 fromKey()（**永不返回 null**，见 §10.172 的 Gson 枚举坑）
            photoWallFixedTransition = PhotoTransitionId.fromKey(prefs[keyPhotoWallFixedTransition]),
            photoWallTransitionMs = prefs[keyPhotoWallTransitionMs] ?: 700,
            photoWallHoldMs = prefs[keyPhotoWallHoldMs] ?: 8000,
            photoWallScaleMode = PhotoScaleMode.fromKey(prefs[keyPhotoWallScaleMode]),
            photoWallKenBurns = prefs[keyPhotoWallKenBurns] ?: true,
            photoWallAudioReactive = prefs[keyPhotoWallAudioReactive] ?: false,
            photoWallPulseZoom = prefs[keyPhotoWallPulseZoom] ?: true,
            photoWallBreathe = prefs[keyPhotoWallBreathe] ?: true
        )
    }

    /**
     * 冷启动一次合并读取（v2.39.23）：音源注册必须读 DataStore 事实源而非异步 @Volatile 镜像，
     * 但三次独立 `runBlocking { ...first() }` 会让主线程串行等三次 DataStore 磁盘读。
     * 这里让三条 Flow 共用同一次 DataStore 发射，调用方只阻塞一次。
     * ⚠️ 仍是同步读：把「启动期异步注册全部音源」是架构级改动，不属本轮范围。
     */
    data class BootSnapshot(
        val settings: AppSettings,
        val jamendoClientId: String,
        val baiduActive: Boolean,
    )

    suspend fun readBootSnapshot(): BootSnapshot = kotlinx.coroutines.flow.combine(
        appSettings,
        jamendoClientIdFlow,
        baiduConfigFlow,
    ) { settings, jamendoId, baiduConfig ->
        BootSnapshot(settings, jamendoId, baiduConfig.isActive)
    }.first()

    // --- 全局字体字号调整 ---
    suspend fun setFontAdjustment(adjustment: Int) =
        dataStore.edit { it[keyFontAdjustment] = adjustment }

    /**
     * 写主题模式：新键为准，**同步维护旧布尔键**（`SYSTEM` 落 true）。
     *
     * 旧键是降级安装旧 APK 时的唯一真相 —— 不同步会让用户回退版本后主题突变。
     */
    suspend fun setThemeMode(mode: ThemeMode) = dataStore.edit {
        it[keyThemeMode] = mode.key
        it[keyDarkTheme] = mode != ThemeMode.LIGHT
    }

    /** 冷启动同步读（@Volatile 镜像，零 IO）；仅供 `MainActivity.onCreate` 使用 */
    fun getThemeModeSync(): ThemeMode = ThemeMode.fromKey(cachedThemeMode)

    suspend fun setDownloadEnabled(v: Boolean) = dataStore.edit { it[keyDownloadEnabled] = v }
    suspend fun setAutoDownloadOnPlay(v: Boolean) = dataStore.edit { it[keyAutoDownloadOnPlay] = v }
    suspend fun setAutoDownloadLimit(v: Int) = dataStore.edit { it[keyAutoDownloadLimit] = v.coerceIn(1, 5000) }
    suspend fun setDownloadLocation(v: String) = dataStore.edit { it[keyDownloadLocation] = v }

    /** §10.411：下载根解析在 IO 路径上同步读；镜像由 startProviderMirrors 维护。 */
    fun getDownloadLocationSync(): String = cachedDownloadLocation

    /**
     * 本地音乐总开关（§五）。
     *
     * ⚠️ **写 `true` 不等于授权**：设置页的开关回调走 `MainViewModel.setLocalMusicEnabled`
     * （先判权限、未授权先拉起系统对话框），**不走这个裸 setter**——直接写 true 会留下
     * 「开关开着但扫不到数据」的静默坏状态。本 setter 供 MainViewModel 在权限确认后落盘。
     */
    suspend fun setLocalMusicEnabled(v: Boolean) = dataStore.edit { it[keyLocalMusicEnabled] = v }

    // --- 导出 SAF 授权持久化 ---
    val exportTreeUri: Flow<String?> = dataStore.data.map { it[keyExportTreeUri] }
    val exportVolumeId: Flow<String?> = dataStore.data.map { it[keyExportVolumeId] }
    suspend fun setExportTreeUri(uri: String?) = dataStore.edit { if (uri == null) it.remove(keyExportTreeUri) else it[keyExportTreeUri] = uri }
    suspend fun setExportVolumeId(id: String?) = dataStore.edit { if (id == null) it.remove(keyExportVolumeId) else it[keyExportVolumeId] = id }

    suspend fun setAutoPlayNext(enabled: Boolean) = dataStore.edit { it[keyAutoPlayNext] = enabled }

    suspend fun setAutoReplaceShortTrack(enabled: Boolean) = dataStore.edit { it[keyAutoReplaceShortTrack] = enabled }
    suspend fun setExtendedReloadScope(enabled: Boolean) = dataStore.edit { it[keyExtendedReloadScope] = enabled }

    suspend fun setDefaultPlayMode(mode: PlayMode) = dataStore.edit { it[keyPlayMode] = mode.ordinal }

    suspend fun setCacheLyrics(enabled: Boolean) = dataStore.edit { it[keyCacheLyrics] = enabled }

    suspend fun setCacheCover(enabled: Boolean) = dataStore.edit { it[keyCacheCover] = enabled }

    // --- 歌词显示设置 ---
    private val keyLyricsFontScale = doublePreferencesKey("lyrics_font_scale")

    val lyricsFontScale: Flow<Float> = dataStore.data.map { prefs ->
        (prefs[keyLyricsFontScale] ?: 1.0).toFloat()
    }

    suspend fun setLyricsFontScale(scale: Float) {
        dataStore.edit { it[keyLyricsFontScale] = scale.coerceIn(0.7f, 1.6f).toDouble() }
    }

    suspend fun setDefaultNetworkSource(source: String) =
        dataStore.edit { it[keyDefaultNetworkSource] = source }

    /** 网络源总开关（方案 §7.5）。⛔ 只落盘；注册/注销由 `MainViewModel.setSourceEnabled` 负责。 */
    suspend fun setMetingEnabled(enabled: Boolean) = dataStore.edit { it[keyMetingEnabled] = enabled }

    /** 【HTTP API】独立源开关（方案 §4C / §9；2026-12-09 更名） */
    suspend fun setHttpApiEnabled(enabled: Boolean) = dataStore.edit { it[keyHttpApiEnabled] = enabled }

    /** 【HTTP API】默认后端（方案 §9.3 阶段三；非法值归一到 "gd"） */
    suspend fun setHttpApiDefaultBackend(name: String) = dataStore.edit {
        it[keyHttpApiDefaultBackend] = normalizeHttpApiBackend(name)
    }

    /** NAS 音乐源开关（v2.39.8）。⛔ 只落盘；不清连接、不清凭据。 */
    suspend fun setNasMusicEnabled(enabled: Boolean) = dataStore.edit { it[keyNasMusicEnabled] = enabled }

    suspend fun setJamendoEnabled(enabled: Boolean) = dataStore.edit { it[keyJamendoEnabled] = enabled }

    /** 洛雪取链通道总开关（§8）。⛔ 切换后必须清直链缓存，见 `MainViewModel.setLxEnabled`。 */
    suspend fun setLxEnabled(enabled: Boolean) = dataStore.edit { it[keyLxEnabled] = enabled }

    /**
     * 洛雪脚本元数据（JSON 数组；正文存 `filesDir/lx_sources/<id>.js`，见 `LxScriptRepo`）。
     *
     * `null` = 从没写过 ⇒ 由 `LxSourceEntry.parseList` 回退到出厂默认两条（墨澜 + 星海）。
     */
    val lxSourcesJsonFlow: Flow<String?> = dataStore.data.map { it[keyLxSourcesJson] }

    suspend fun setLxSourcesJson(json: String) = dataStore.edit { it[keyLxSourcesJson] = json }

    suspend fun setVisualizerTheme(theme: VisualizerTheme) =
        dataStore.edit { it[keyVisualizerTheme] = theme.name }

    suspend fun setVisualizerQuality(quality: VisualQuality) =
        dataStore.edit { it[keyVisualizerQuality] = quality.name }

    /**
     * E50「千里江山」当前设色版（Flow）。
     *
     * ⚠️ **读出来一律先过 [QianliColorVersion.normalize]**：越界值（< 0 或 > 2）
     * 回落默认版 V-C（= 2）—— 偏好值可能来自旧版本或手改的 prefs 文件，
     * 绝不把非法值喂给渲染器。
     */
    val qianliColorVersion: Flow<Int> = dataStore.data.map { prefs ->
        QianliColorVersion.normalize(prefs[keyQianliColorVersion] ?: QianliColorVersion.DEFAULT)
    }

    /**
     * 写 E50「千里江山」的设色版（0/1/2）。
     *
     * ⚠️ **写入侧也钳制**（与照片墙数值字段的既有写法一致）：非法值在落盘前
     * 就被换成默认版 ⇒ 磁盘上永远只有合法值。
     */
    suspend fun setQianliColorVersion(version: Int) {
        dataStore.edit { it[keyQianliColorVersion] = QianliColorVersion.normalize(version) }
    }

    /**
     * 读 E53「歌词舞台」的子模式序号（0..4；默认 0 = 歌词点阵）。
     *
     * 读取侧钳制 —— 偏好值可能来自旧版本或手改的 prefs 文件，
     * 绝不把非法值喂给渲染器。
     */
    val lyricsStageMode: Flow<Int> = dataStore.data.map { prefs ->
        LyricsStageModeContract.normalize(prefs[keyLyricsStageMode] ?: LyricsStageModeContract.DEFAULT)
    }

    /**
     * 写 E53「歌词舞台」的子模式序号（0..4）。
     *
     * ⚠️ **写入侧也钳制**（与 [setQianliColorVersion] 既有写法一致）：非法值在落盘前
     * 就被换成默认值 ⇒ 磁盘上永远只有合法值。
     */
    suspend fun setLyricsStageMode(mode: Int) {
        dataStore.edit { it[keyLyricsStageMode] = LyricsStageModeContract.normalize(mode) }
    }

    /**
     * 读沉浸页封面样式序号（0..2；默认 0 = 封面；写真方案 §6.2）。
     *
     * 读取侧归一化 —— 偏好值可能来自旧版本（枚举项更少时）或手改的 prefs 文件，
     * 绝不把越界序号喂给渲染分支的 `when`。
     */
    val immersiveCoverStyleOrdinal: Flow<Int> = dataStore.data.map { prefs ->
        ImmersiveCoverStyleContract.normalize(
            prefs[keyImmersiveCoverStyleOrdinal] ?: ImmersiveCoverStyleContract.DEFAULT
        )
    }

    /**
     * 写沉浸页封面样式序号（写真方案 §6.2）。
     *
     * ⚠️ **写入侧也归一化**（与 [setLyricsStageMode] 既有写法一致）：非法序号在落盘前
     * 就被换成默认值（封面）⇒ 磁盘上永远只有合法值。
     * ⚠️ 只有「用户显式切换」才调它；默认值不写盘（接线见 `MainActivity`）。
     */
    suspend fun setImmersiveCoverStyleOrdinal(ordinal: Int) {
        dataStore.edit {
            it[keyImmersiveCoverStyleOrdinal] = ImmersiveCoverStyleContract.normalize(ordinal)
        }
    }

    /**
     * 读写真轮播间隔（秒；15 / 30 / 60，`0` = 关闭；默认 30；写真方案 §6.6）。
     *
     * 读取侧归一化 —— 档位是**离散**的，越界值不能「钳到最近的档」（45 秒会变成 60 秒，
     * 等于替用户改选择）⇒ 一律回落默认 30。
     */
    val photoCarouselIntervalSec: Flow<Int> = dataStore.data.map { prefs ->
        normalizePhotoCarouselIntervalSec(prefs[keyPhotoCarouselIntervalSec])
    }

    /** 写写真轮播间隔（秒）。只认 15 / 30 / 60 / 0，其余在落盘前换成默认 30。 */
    suspend fun setPhotoCarouselIntervalSec(seconds: Int) {
        dataStore.edit {
            it[keyPhotoCarouselIntervalSec] = normalizePhotoCarouselIntervalSec(seconds)
        }
    }

    // --- 照片墙（§7.3，17 个 setter）---
    //
    // ⚠️ 两个**数值**字段在这里就做范围钳制（与 `setAutoDownloadLimit` 的既有写法一致）：
    //   范围来自 §7.3「转场时长 300–2000 ms」「停留时长 3000–30000 ms」。
    //   在写入侧钳制 ⇒ 无论是设置页的 `+/-` 还是**备份导入**都不会写进越界值。
    suspend fun setPhotoWallGalleryEnabled(v: Boolean) =
        dataStore.edit { it[keyPhotoWallGalleryEnabled] = v }

    suspend fun setPhotoWallExternalEnabled(v: Boolean) =
        dataStore.edit { it[keyPhotoWallExternalEnabled] = v }

    suspend fun setPhotoWallJellyfinEnabled(v: Boolean) =
        dataStore.edit { it[keyPhotoWallJellyfinEnabled] = v }

    suspend fun setPhotoWallSourceBalance(v: Boolean) =
        dataStore.edit { it[keyPhotoWallSourceBalance] = v }

    suspend fun setPhotoWallDirUri(v: String) =
        dataStore.edit { it[keyPhotoWallDirUri] = v }

    suspend fun setPhotoWallCommonDirsOnly(v: Boolean) =
        dataStore.edit { it[keyPhotoWallCommonDirsOnly] = v }

    suspend fun setPhotoWallFacesOnly(v: Boolean) =
        dataStore.edit { it[keyPhotoWallFacesOnly] = v }

    suspend fun setPhotoWallFaceScanDone(v: Boolean) =
        dataStore.edit { it[keyPhotoWallFaceScanDone] = v }

    suspend fun setPhotoWallRandomTransition(v: Boolean) =
        dataStore.edit { it[keyPhotoWallRandomTransition] = v }

    suspend fun setPhotoWallFixedTransition(v: PhotoTransitionId) =
        dataStore.edit { it[keyPhotoWallFixedTransition] = v.name }

    suspend fun setPhotoWallTransitionMs(v: Int) =
        dataStore.edit { it[keyPhotoWallTransitionMs] = v.coerceIn(PHOTO_WALL_TRANSITION_MS_RANGE) }

    suspend fun setPhotoWallHoldMs(v: Int) =
        dataStore.edit { it[keyPhotoWallHoldMs] = v.coerceIn(PHOTO_WALL_HOLD_MS_RANGE) }

    suspend fun setPhotoWallScaleMode(v: PhotoScaleMode) =
        dataStore.edit { it[keyPhotoWallScaleMode] = v.name }

    suspend fun setPhotoWallKenBurns(v: Boolean) =
        dataStore.edit { it[keyPhotoWallKenBurns] = v }

    suspend fun setPhotoWallAudioReactive(v: Boolean) =
        dataStore.edit { it[keyPhotoWallAudioReactive] = v }

    suspend fun setPhotoWallPulseZoom(v: Boolean) =
        dataStore.edit { it[keyPhotoWallPulseZoom] = v }

    suspend fun setPhotoWallBreathe(v: Boolean) =
        dataStore.edit { it[keyPhotoWallBreathe] = v }

    /**
     * P2 修复（2026-09-22 审查）：网络端点校验。返回 null = 非空白但非法
     * （scheme 非 http/https、无 host、超长）；空串 = 输入本身为空白。
     * 非法值由调用方决定回退（设置页保持旧值 / 备份恢复回落默认），杜绝
     * 任意字符串直接成为请求端点（网络功能静默瘫痪 / 备份重定向流量）。
     */
    private fun normalizeEndpointUrl(raw: String): String? {
        val u = raw.trim().trim('`', '\'', '"').trim()
        if (u.isEmpty()) return ""
        val hostPart = u.removePrefix("https://").removePrefix("http://").substringBefore('/')
        val valid = (u.startsWith("http://") || u.startsWith("https://")) &&
            u.length <= 500 &&
            hostPart.isNotBlank() &&
            (hostPart.contains('.') || hostPart.contains(':') || hostPart == "localhost")
        return if (valid) u else null
    }

    /**
     * 端点配置的**有效值**：空串/空白/非法存值一律回落 [default]。
     *
     * ⚠️ 空串在 DataStore 里表示「未定制」，不是端点本身。直接当端点用会拼出相对
     * 路径（`Expected URL scheme 'http' or 'https'`）——备份导入的空字段踩过这个坑
     * （v2.39.4 真机日志：BilibiliMvService 的 `/x/web-interface/nav` 没有 host）。
     * 读取端做兜底而不是只堵写入端：历史上已写进去的空值也要能自愈。
     */
    private fun endpointOrDefault(stored: String?, default: String): String {
        val normalized = stored?.let { normalizeEndpointUrl(it) }
        return if (normalized.isNullOrEmpty()) default else normalized
    }

    suspend fun setMetingApiBaseUrl(url: String) {
        val normalized = normalizeEndpointUrl(url)
        if (url.isNotBlank() && normalized == null) {
            AppLog.w(TAG, "setMetingApiBaseUrl rejected invalid url: " + url.take(80))
            return
        }
        dataStore.edit {
            if (normalized.isNullOrEmpty()) it.remove(keyMetingApiBaseUrl)
            else it[keyMetingApiBaseUrl] = normalized
        }
        // 换端点＝换可播性判据的来源：被拒绝的写入走上面的 return，绝不进这里（终审 B3）
        runCatching { onPlayUrlCacheInvalidated?.invoke() }
            .onFailure { AppLog.w(TAG, "onPlayUrlCacheInvalidated failed: ${it.message}") }
    }

    suspend fun setMvApiBaseUrl(url: String) {
        val normalized = normalizeEndpointUrl(url)
        if (url.isNotBlank() && normalized == null) {
            AppLog.w(TAG, "setMvApiBaseUrl rejected invalid url: " + url.take(80))
            return
        }
        dataStore.edit {
            if (normalized.isNullOrEmpty()) it.remove(keyMvApiBaseUrl)
            else it[keyMvApiBaseUrl] = normalized
        }
    }

    // --- 网络音乐平台来源 ---

    /**
     * 同步获取当前音乐平台来源（用于 MetingApiService 的 serverProvider）
     * 在每次请求时同步读取，支持运行时切换平台。
     *
     * R-7 第三类修复（路 A）：读 @Volatile 内存镜像，无 IO 无阻塞。
     */
    fun getMusicSourceSync(): String = cachedMusicSource

    suspend fun setMusicSource(sourceKey: String) {
        dataStore.edit { it[keyMusicSource] = sourceKey }
        // 平台换了同一个 networkId 指的是另一首歌，旧判定必须随之消失（终审 B3）
        runCatching { onPlayUrlCacheInvalidated?.invoke() }
            .onFailure { AppLog.w(TAG, "onPlayUrlCacheInvalidated failed: ${it.message}") }
    }

    // --- Jamendo（CC 独立音乐）设置 ---
    suspend fun setJamendoClientId(id: String) {
        dataStore.edit { it[keyJamendoClientId] = id.trim() }
    }

    /**
     * 同步读取 Jamendo Client ID（用于 JamendoService 每次请求时读取）。
     * R-7 第三类修复（路 A）：读 @Volatile 内存镜像。
     */
    fun getJamendoClientIdSync(): String = cachedJamendoClientId

    /**
     * OpenWeatherMap API Key
     * 当 Open-Meteo 不可用时的备选天气数据源
     * F-7：读加密键（AES-GCM 解密）；解密失败回退空串
     */
    val weatherApiKey: Flow<String> = dataStore.data.map { prefs ->
        val enc = prefs[keyWeatherApiKeyEnc]
        if (!enc.isNullOrBlank()) {
            try { com.nasmusic.tv.util.CryptoUtils.decrypt(enc) } catch (e: Exception) { "" }
        } else ""
    }

    /**
     * R-7 第二类修复：天气 API Key 同步读改 @Volatile 内存镜像。
     * 调用点 WeatherRadioViewModel.fetchWeather 在 Main 协程内——原先此处
     * runBlocking 会冻住主线程触发 ANR。
     */
    fun getWeatherApiKeySync(): String = cachedWeatherApiKey

    /** F-7：写入加密键（同时清除旧明文键） */
    suspend fun setWeatherApiKey(key: String) {
        val trimmed = key.trim()
        dataStore.edit { prefs ->
            prefs[keyWeatherApiKeyEnc] = com.nasmusic.tv.util.CryptoUtils.encrypt(trimmed)
            prefs.remove(keyWeatherApiKey)  // 迁移后清除明文
        }
    }

    /**
     * F-7：一次性迁移——旧明文键有值且加密键为空时，加密搬移。
     * 幂等；由 startProviderMirrors 前（NasMusicApp.onCreate）调用。
     */
    private suspend fun migrateWeatherApiKeyIfNeeded() {
        val prefs = dataStore.data.first()
        val legacy = prefs[keyWeatherApiKey]
        if (!legacy.isNullOrBlank() && prefs[keyWeatherApiKeyEnc].isNullOrBlank()) {
            setWeatherApiKey(legacy)
            AppLog.i(TAG, "weather API key migrated to encrypted storage")
        }
    }

    /**
     * v2.40.7 一次性迁移（Q1）：旧「响度归一」ON ⇒ 音量平衡 ON + 目标 -18 LUFS（旧 RG 参考口径）。
     * 旧键在 roadmap DataStore（RoadmapPreferences），新键在本 DataStore ⇒ 跨库读；幂等（migrate 标记同事务写）。
     */
    suspend fun migrateVolumeBalanceIfNeeded() {
        val legacyOn = RoadmapPreferences.getInstance(context).replayGainEnabledFlow().first()
        dataStore.edit { prefs ->
            if (prefs[keyVolumeBalanceMigrated] == true) return@edit
            // 「从未写过」必须用 contains 判 —— 不能用 ?: false 读默认值代替（分不清「写过 false」与「没写过」）
            if (legacyOn && !prefs.contains(keyVolumeBalanceEnabled)) {
                prefs[keyVolumeBalanceEnabled] = true
                prefs[keyVolumeBalanceTargetLufs] = VolumeBalance.RG_REF_LUFS.toInt() // -18
                prefs[keyVolumeBalanceMaxBoostDb] = VolumeBalance.MAX_BOOST_LIMIT   // 24
            }
            prefs[keyVolumeBalanceMigrated] = true
        }
    }

    // --- 腾讯位置服务 key（IP 定位，§10.409）---

    val tencentMapKey: Flow<String> = dataStore.data.map { prefs ->
        val enc = prefs[keyTencentMapKeyEnc]
        if (!enc.isNullOrBlank()) {
            try { com.nasmusic.tv.util.CryptoUtils.decrypt(enc) } catch (e: Exception) { "" }
        } else ""
    }

    /** 与 [getWeatherApiKeySync] 同理：调用方在协程里同步读，不能 runBlocking。 */
    fun getTencentMapKeySync(): String = cachedTencentMapKey

    /** 留空即删除键：未配置时直接走 ip.sb，不发无效请求。 */
    suspend fun setTencentMapKey(key: String) {
        val trimmed = key.trim()
        dataStore.edit { prefs ->
            if (trimmed.isEmpty()) {
                prefs.remove(keyTencentMapKeyEnc)
            } else {
                prefs[keyTencentMapKeyEnc] = com.nasmusic.tv.util.CryptoUtils.encrypt(trimmed)
            }
        }
    }

    // --- 封面滤镜设置 ---

    val coverFilterEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[keyCoverFilterEnabled] ?: false
    }

    suspend fun setCoverFilterEnabled(enabled: Boolean) {
        dataStore.edit { it[keyCoverFilterEnabled] = enabled }
    }

    val coverFilterBlurRadius: Flow<Float> = dataStore.data.map { prefs ->
        (prefs[keyCoverFilterBlurRadius] ?: 8.0).toFloat()
    }

    suspend fun setCoverFilterBlurRadius(radius: Float) {
        dataStore.edit { it[keyCoverFilterBlurRadius] = radius.toDouble() }
    }

    val coverFilterDarkOverlay: Flow<Float> = dataStore.data.map { prefs ->
        (prefs[keyCoverFilterDarkOverlay] ?: 0.3).toFloat()
    }

    suspend fun setCoverFilterDarkOverlay(overlay: Float) {
        dataStore.edit { it[keyCoverFilterDarkOverlay] = overlay.toDouble() }
    }

    // --- F2-5 跨曲交叉淡入淡出 ---
    private val keyCrossfadeEnabled = booleanPreferencesKey("settings_crossfade_enabled")
    private val keyCrossfadeDurationSec = intPreferencesKey("settings_crossfade_duration_sec")

    // --- F2-6 音质分级 ---
    /** 音质档位：AUTO(0，按带宽) / LOSSLESS(999) / HIGH(320) / STANDARD(128) */
    private val keyQualityTier = intPreferencesKey("settings_quality_tier")

    val crossfadeEnabled: Flow<Boolean> = dataStore.data.map { it[keyCrossfadeEnabled] ?: false }
    val crossfadeDurationSec: Flow<Int> = dataStore.data.map { it[keyCrossfadeDurationSec] ?: 4 }

    suspend fun setCrossfadeEnabled(enabled: Boolean) {
        dataStore.edit { it[keyCrossfadeEnabled] = enabled }
    }

    suspend fun setCrossfadeDurationSec(sec: Int) {
        dataStore.edit { it[keyCrossfadeDurationSec] = sec.coerceIn(1, 12) }
    }

    // --- 应用内音量（0.0–1.0，独立于系统音量，DataStore 持久化） ---
    private val keyAppVolume = floatPreferencesKey("settings_app_volume")

    val appVolume: Flow<Float> = dataStore.data.map { it[keyAppVolume] ?: 1f }

    suspend fun setAppVolume(volume: Float) {
        dataStore.edit { it[keyAppVolume] = volume.coerceIn(0f, 1f) }
    }

    // --- 音量平衡（v2.40.7，方案 docs/archive/volume-balance-dev-plan.md §12）---
    private val keyVolumeBalanceEnabled = booleanPreferencesKey("settings_volume_balance_enabled")
    private val keyVolumeBalanceTargetLufs = intPreferencesKey("settings_volume_balance_target_lufs")
    private val keyVolumeBalanceMaxBoostDb = intPreferencesKey("settings_volume_balance_max_boost_db")
    private val keyVolumeBalanceMigrated = booleanPreferencesKey("settings_volume_balance_migrated")

    val volumeBalanceEnabled: Flow<Boolean> = dataStore.data.map { it[keyVolumeBalanceEnabled] ?: false }

    val volumeBalanceTargetLufs: Flow<Int> = dataStore.data.map {
        VolumeBalance.clampTarget(it[keyVolumeBalanceTargetLufs] ?: VolumeBalance.TARGET_DEFAULT_LUFS)
    }

    val volumeBalanceMaxBoostDb: Flow<Int> = dataStore.data.map {
        (it[keyVolumeBalanceMaxBoostDb] ?: VolumeBalance.MAX_BOOST_LIMIT).coerceIn(0, VolumeBalance.MAX_BOOST_LIMIT)
    }

    suspend fun setVolumeBalanceEnabled(enabled: Boolean) {
        dataStore.edit { it[keyVolumeBalanceEnabled] = enabled }
    }

    suspend fun setVolumeBalanceTargetLufs(lufs: Int) {
        dataStore.edit { it[keyVolumeBalanceTargetLufs] = VolumeBalance.clampTarget(lufs) }
    }

    suspend fun setVolumeBalanceMaxBoostDb(db: Int) {
        dataStore.edit { it[keyVolumeBalanceMaxBoostDb] = db.coerceIn(0, VolumeBalance.MAX_BOOST_LIMIT) }
    }

    /** F2-6：音质档位（Meting br 参数；AUTO 时不传由 BandwidthEstimator 决策） */
    val qualityTier: Flow<Int> = dataStore.data.map { it[keyQualityTier] ?: QUALITY_TIER_AUTO }

    /**
     * v2.35.0 多码率：档位变化后的缓存失效回调（修 G5）。
     *
     * 由 NasMusicApp 注册为 `{ networkMusicManager.clearPlayUrlCache() }`。
     * 用回调而非直接引用 NetworkMusicManager，避免 data/prefs 反向依赖 backend/network
     * （与项目既有 provider 注入风格一致）。
     */
    @Volatile
    private var onQualityTierChanged: (() -> Unit)? = null

    /** 注册档位变化回调（仅 NasMusicApp 调用一次） */
    fun setOnQualityTierChanged(cb: () -> Unit) {
        onQualityTierChanged = cb
    }

    suspend fun setQualityTier(tier: Int) {
        dataStore.edit { it[keyQualityTier] = tier }
        // 直链是"音源 × 歌曲 × 码率"三元组绑定的时效性资源，档位一变旧链接语义全失效。
        // 缓存上限仅 500 条，全量清除代价可忽略（方案 §2.4）。
        runCatching { onQualityTierChanged?.invoke() }
            .onFailure { AppLog.w(TAG, "onQualityTierChanged failed: ${it.message}") }
    }

    /**
     * 终审 B3：直链缓存失效回调（正面直链 + 负面探测判定一起清）。
     *
     * 缓存 key 是 `networkSource:networkId:quality`，**不认识端点与平台**：
     * Meting 端点换掉、或平台从 netease 切到 qq 后，旧 key 上的 DEAD 判定会在 TTL 内
     * 套到新端点/新平台的另一首歌上（§4 的「换自建端点」补救最长 5 分钟无效）。
     * 与 [onQualityTierChanged] 同一去处，由 NasMusicApp 注册为
     * `{ networkMusicManager.clearPlayUrlCache() }`；同样用回调避免 data/prefs 反向依赖 backend/network。
     */
    @Volatile
    private var onPlayUrlCacheInvalidated: (() -> Unit)? = null

    /** 注册直链缓存失效回调（仅 NasMusicApp 调用一次） */
    fun setOnPlayUrlCacheInvalidated(cb: () -> Unit) {
        onPlayUrlCacheInvalidated = cb
    }

    /**
     * 同步获取当前默认网络源（用于 NetworkMusicManager 的 defaultSourceProvider）。
     * R-7 第三类修复（路 A）：读 @Volatile 内存镜像。
     */
    fun getDefaultNetworkSourceSync(): String = cachedDefaultNetworkSource

    /**
     * 网络源总开关的**同步快照**（`@Volatile` 镜像，方案 §7.5 S1）。
     *
     * 百度走 `CloudDriveConfig.isActive`（= 启用 **且** 已登录），洛雪走 `settings_lx_enabled`。
     * ⚠️ 只回答「用户把这个源开着吗」；**不回答**「它能不能用」—— 那是
     * `NetworkMusicManager.services` 的事，别在这里判。
     */
    fun isSourceEnabledSync(key: String): Boolean = when (key) {
        NetworkSongId.METING_SOURCE -> getMetingEnabledSync()
        NetworkSongId.HTTP_API_SOURCE -> getHttpApiEnabledSync()
        SOURCE_NAS -> getNasMusicEnabledSync()
        SOURCE_BAIDU -> getBaiduActiveSync()
        SOURCE_JAMENDO -> getJamendoEnabledSync()
        SOURCE_LX -> getLxEnabledSync()
        else -> false
    }

    fun getMetingEnabledSync(): Boolean = cachedMetingEnabled
    fun getHttpApiEnabledSync(): Boolean = cachedHttpApiEnabled

    /**
     * 主题 E / L3：启动期一次性播种网络源开关的同步镜像。
     *
     * 只写 Meting / HTTP API 两个开关的同步内存镜像（`@Volatile` 字段），
     * ⛔ 不碰 DataStore、不触发任何写入；供 `NasMusicApp.onCreate` 在读到 boot 快照后
     * 立即补齐 Flow collector 首轮发射前的窗口（`isSourceEnabledSync` 冷启动可见性）。
     * 运行期这两个镜像的唯一写入者仍是 [startProviderMirrors] 里的常驻 collector，
     * 本方法只在启动序列中调用一次，不参与运行期开关更新。
     */
    fun seedNetworkSwitchCache(metingEnabled: Boolean, httpApiEnabled: Boolean) {
        cachedMetingEnabled = metingEnabled
        cachedHttpApiEnabled = httpApiEnabled
    }
    /** 【HTTP API】默认后端（方案 §9.3；同步读缓存镜像，写入走 [setHttpApiDefaultBackend]） */
    fun getHttpApiDefaultBackendSync(): String = cachedHttpApiDefaultBackend
    fun getNasMusicEnabledSync(): Boolean = cachedNasMusicEnabled
    fun getJamendoEnabledSync(): Boolean = cachedJamendoEnabled
    fun getLxEnabledSync(): Boolean = cachedLxEnabled
    fun getBaiduActiveSync(): Boolean = cachedBaiduActive

    /** F2-6：同步读取音质档位（MetingApiService qualityTierProvider 用） */
    fun getQualityTierSync(): Int = cachedQualityTier

    /**
     * 同步获取 Meting-API 端点 URL（用于 MetingApiService 的 baseUrlProvider）。
     * R-7 第三类修复（路 A）：读 @Volatile 内存镜像。
     */
    fun getMetingApiBaseUrlSync(): String = cachedMetingApiBaseUrl

    /**
     * 同步获取 MTV 视频搜索端点 URL（用于 BilibiliMvService 的 baseUrlProvider）。
     * R-7 第三类修复（路 A）：读 @Volatile 内存镜像。
     */
    fun getMvApiBaseUrlSync(): String = cachedMvApiBaseUrl

    /**
     * 同步获取高质量分离模型自定义下载 URL（用于 ModelDownloadManager 的 customUrlProvider）。
     * 空串表示使用内置默认候选列表（hf-mirror → huggingface）。
     */
    fun getModelDownloadUrlSync(): String = cachedModelDownloadUrl

    /** 设置模型自定义下载 URL（空串=恢复默认候选列表） */
    suspend fun setModelDownloadUrl(url: String) {
        val normalized = normalizeEndpointUrl(url)
        if (url.isNotBlank() && normalized == null) {
            AppLog.w(TAG, "setModelDownloadUrl rejected invalid url: " + url.take(80))
            return
        }
        dataStore.edit { it[keyModelDownloadUrl] = normalized.orEmpty() }
    }

    // --- 网络歌词端点（Kugou / Netease）---
    /** R-7 第三类修复（路 A）：读 @Volatile 内存镜像（原主线程急切求值 runBlocking） */
    fun getLyricsKugouBaseUrlSync(): String = cachedLyricsKugouBaseUrl

    /** R-7 第三类修复（路 A）：读 @Volatile 内存镜像（原主线程急切求值 runBlocking） */
    fun getLyricsNeteaseBaseUrlSync(): String = cachedLyricsNeteaseBaseUrl

    suspend fun setLyricsKugouBaseUrl(url: String) {
        val normalized = normalizeEndpointUrl(url)
        if (url.isNotBlank() && normalized == null) {
            AppLog.w(TAG, "setLyricsKugouBaseUrl rejected invalid url: " + url.take(80))
            return
        }
        dataStore.edit { it[keyLyricsKugouBaseUrl] = normalized.orEmpty() }
    }

    suspend fun setLyricsNeteaseBaseUrl(url: String) {
        val normalized = normalizeEndpointUrl(url)
        if (url.isNotBlank() && normalized == null) {
            AppLog.w(TAG, "setLyricsNeteaseBaseUrl rejected invalid url: " + url.take(80))
            return
        }
        dataStore.edit { it[keyLyricsNeteaseBaseUrl] = normalized.orEmpty() }
    }

    // --- 网络歌曲收藏 ---

    /**
     * 网络收藏列表 Flow（响应式，收藏变化时自动更新）
     */
    val networkFavorites: Flow<List<NetworkFavoriteItem>> = dataStore.data.map { prefs ->
        val json = prefs[keyNetworkFavorites] ?: "[]"
        try {
            gson.fromJson<List<NetworkFavoriteItem>>(json, object : TypeToken<List<NetworkFavoriteItem>>() {}.type)
        } catch (e: Exception) { emptyList() }
    }

    /**
     * 同步获取网络收藏列表（用于 isFavorite 判断，非 Flow）
     */
    suspend fun getNetworkFavorites(): List<NetworkFavoriteItem> {
        return try {
            dataStore.data.first().let { prefs ->
                val json = prefs[keyNetworkFavorites] ?: "[]"
                gson.fromJson<List<NetworkFavoriteItem>>(json, object : TypeToken<List<NetworkFavoriteItem>>() {}.type) ?: emptyList()
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * 切换网络收藏状态（已收藏则取消，未收藏则添加）
     * 新收藏的歌曲添加到列表头部（最新在前）
     * 超过 networkFavoritesMaxSize（500 条）时自动清理最旧的收藏
     */
    suspend fun toggleNetworkFavorite(item: NetworkFavoriteItem): Boolean? {
        var toggled: Boolean? = null
        dataStore.edit { prefs ->
            val json = prefs[keyNetworkFavorites] ?: "[]"
            val list = safeParseJson("network_favorites", json) {
                gson.fromJson<MutableList<NetworkFavoriteItem>>(json, object : TypeToken<MutableList<NetworkFavoriteItem>>() {}.type)
            } ?: return@edit  // 解析失败：跳过回写，保留原数据

            val mutable = list.toMutableList()
            val existing = mutable.indexOfFirst { it.songId == item.songId }
            toggled = existing < 0
            if (existing >= 0) {
                mutable.removeAt(existing)  // 取消收藏
            } else {
                mutable.add(0, item)  // 添加收藏（最新在前）
                // LRU 上限：超过 500 条时移除最旧的（列表末尾）
                while (mutable.size > networkFavoritesMaxSize) {
                    mutable.removeAt(mutable.size - 1)
                }
            }
            prefs[keyNetworkFavorites] = gson.toJson(mutable)
        }
        return toggled
    }

    // --- 本地歌单（DataStore JSON，独立于 NAS 后端歌单）---

    /**
     * 本地歌单列表 Flow（响应式，歌单变化时自动更新）
     */
    val localPlaylists: Flow<List<LocalPlaylist>> = dataStore.data.map { prefs ->
        val json = prefs[keyLocalPlaylists] ?: "[]"
        try {
            gson.fromJson<List<LocalPlaylist>>(json, object : TypeToken<List<LocalPlaylist>>() {}.type)
        } catch (e: Exception) { emptyList() }
    }

    /**
     * 一次性读取本地歌单列表
     */
    suspend fun getLocalPlaylists(): List<LocalPlaylist> {
        return try {
            dataStore.data.first().let { prefs ->
                val json = prefs[keyLocalPlaylists] ?: "[]"
                gson.fromJson<List<LocalPlaylist>>(json, object : TypeToken<List<LocalPlaylist>>() {}.type) ?: emptyList()
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * 创建本地歌单（最新创建的放最前）
     */
    suspend fun createLocalPlaylist(name: String): LocalPlaylist {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Playlist name must not be empty" }
        lateinit var created: LocalPlaylist
        dataStore.edit { prefs ->
            val json = prefs[keyLocalPlaylists] ?: "[]"
            val list = safeParseJson("local_playlists", json) {
                gson.fromJson<MutableList<LocalPlaylist>>(json, object : TypeToken<MutableList<LocalPlaylist>>() {}.type)
            } ?: mutableListOf()  // 歌单数据损坏时仍可创建新歌单（原数据保留，本函数不覆盖）

            val playlist = LocalPlaylist(
                id = java.util.UUID.randomUUID().toString(),
                name = trimmed,
                createdAt = System.currentTimeMillis()
            )
            val mutable = list.toMutableList()
            mutable.add(0, playlist)
            prefs[keyLocalPlaylists] = gson.toJson(mutable)
            created = playlist
        }
        return created
    }

    /**
     * 原子创建带歌曲的本地歌单（歌单导入 / NAS 拉取）。
     *
     * 解析、冲突命名和完整歌曲列表在同一个 DataStore edit 内完成，观察者不会看到空歌单。
     * 与普通创建不同，已有 JSON 损坏时抛异常并保留原文，不能把损坏误当成空列表覆盖。
     */
    suspend fun createLocalPlaylistWithSongs(
        name: String,
        songs: List<Song>,
        renameOnConflict: Boolean = false,
    ): LocalPlaylist {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Playlist name must not be empty" }
        require(songs.all { it.id.isNotBlank() && it.title.isNotBlank() }) { "Invalid playlist song" }
        require(songs.map(::playlistSongKey).distinct().size == songs.size) { "Duplicate playlist song" }
        val storedSongs = songs.map { it.stripVolatileStreamUrl() }
        lateinit var created: LocalPlaylist
        dataStore.edit { stored ->
            val json = stored[keyLocalPlaylists] ?: "[]"
            val list = gson.fromJson<MutableList<LocalPlaylist>>(
                json,
                object : TypeToken<MutableList<LocalPlaylist>>() {}.type,
            ) ?: throw IllegalStateException("Invalid local playlist data")
            val existingNames = list.map { it.name.lowercase(Locale.ROOT) }.toSet()
            val resolvedName = if (renameOnConflict) {
                uniqueImportedPlaylistName(trimmed, existingNames)
            } else trimmed
            created = LocalPlaylist(
                id = java.util.UUID.randomUUID().toString(),
                name = resolvedName,
                createdAt = System.currentTimeMillis(),
                songs = storedSongs,
            )
            stored[keyLocalPlaylists] = gson.toJson(listOf(created) + list)
        }
        return created
    }

    private fun uniqueImportedPlaylistName(base: String, existingNames: Set<String>): String {
        if (base.lowercase(Locale.ROOT) !in existingNames) return base
        val date = java.text.SimpleDateFormat("yyyyMMdd", Locale.US).format(java.util.Date())
        val first = "$base (导入 $date)"
        if (first.lowercase(Locale.ROOT) !in existingNames) return first
        var suffix = 2
        while ("$first $suffix".lowercase(Locale.ROOT) in existingNames) suffix++
        return "$first $suffix"
    }

    /**
     * 重命名本地歌单
     */
    suspend fun renameLocalPlaylist(id: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        dataStore.edit { prefs ->
            val json = prefs[keyLocalPlaylists] ?: "[]"
            val list = safeParseJson("local_playlists", json) {
                gson.fromJson<MutableList<LocalPlaylist>>(json, object : TypeToken<MutableList<LocalPlaylist>>() {}.type)
            } ?: return@edit

            val mutable = list.toMutableList()
            val idx = mutable.indexOfFirst { it.id == id }
            if (idx >= 0) {
                mutable[idx] = mutable[idx].copy(name = trimmed)
                prefs[keyLocalPlaylists] = gson.toJson(mutable)
            }
        }
    }

    /**
     * 删除本地歌单
     */
    suspend fun deleteLocalPlaylist(id: String) {
        dataStore.edit { prefs ->
            val json = prefs[keyLocalPlaylists] ?: "[]"
            val list = safeParseJson("local_playlists", json) {
                gson.fromJson<MutableList<LocalPlaylist>>(json, object : TypeToken<MutableList<LocalPlaylist>>() {}.type)
            } ?: return@edit

            val mutable = list.toMutableList()
            if (mutable.removeAll { it.id == id }) {
                prefs[keyLocalPlaylists] = gson.toJson(mutable)
            }
        }
    }

    /**
     * 添加歌曲到本地歌单（按稳定来源 key 去重；仅网络歌曲 streamUrl 置空不持久化）
     * @return true 添加成功；false 歌单不存在或歌曲已在歌单中
     */
    suspend fun addSongToPlaylist(playlistId: String, song: Song): Boolean {
        val songKey = playlistSongKey(song)
        var added = false
        dataStore.edit { prefs ->
            val json = prefs[keyLocalPlaylists] ?: "[]"
            val list = safeParseJson("local_playlists", json) {
                gson.fromJson<MutableList<LocalPlaylist>>(json, object : TypeToken<MutableList<LocalPlaylist>>() {}.type)
            } ?: return@edit

            val mutable = list.toMutableList()
            val idx = mutable.indexOfFirst { it.id == playlistId }
            if (idx < 0) {
                added = false
            } else {
                val current = mutable[idx]
                if (current.songs.any { playlistSongKey(it) == songKey }) {
                    added = false
                } else {
                    mutable[idx] = current.copy(songs = current.songs + song.stripVolatileStreamUrl())
                    prefs[keyLocalPlaylists] = gson.toJson(mutable)
                    added = true
                }
            }
        }
        return added
    }

    private fun playlistSongKey(song: Song): String =
        PlaylistSongRef.fromSong(song)?.stableKey?.takeIf { it.isNotBlank() }
            ?: "legacy:${song.id}"

    /**
     * 从本地歌单移除歌曲
     */
    suspend fun removeSongFromPlaylist(playlistId: String, songId: String) {
        dataStore.edit { prefs ->
            val json = prefs[keyLocalPlaylists] ?: "[]"
            val list = safeParseJson("local_playlists", json) {
                gson.fromJson<MutableList<LocalPlaylist>>(json, object : TypeToken<MutableList<LocalPlaylist>>() {}.type)
            } ?: return@edit

            val mutable = list.toMutableList()
            val idx = mutable.indexOfFirst { it.id == playlistId }
            if (idx >= 0) {
                val current = mutable[idx]
                mutable[idx] = current.copy(songs = current.songs.filterNot { it.id == songId })
                prefs[keyLocalPlaylists] = gson.toJson(mutable)
            }
        }
    }

    /**
     * 用 newSong 替换歌单中的旧歌曲（补全命中后写回）。
     * oldSongId 不存在则忽略（并发补全时目标可能已被替换）。
     */
    suspend fun replaceSongInPlaylist(playlistId: String, oldSongId: String, newSong: Song) {
        dataStore.edit { prefs ->
            val json = prefs[keyLocalPlaylists] ?: "[]"
            val list = safeParseJson("local_playlists", json) {
                gson.fromJson<MutableList<LocalPlaylist>>(json, object : TypeToken<MutableList<LocalPlaylist>>() {}.type)
            } ?: return@edit

            val mutable = list.toMutableList()
            val idx = mutable.indexOfFirst { it.id == playlistId }
            if (idx < 0) return@edit
            val current = mutable[idx]
            val songIdx = current.songs.indexOfFirst { it.id == oldSongId }
            if (songIdx < 0) return@edit
            val updatedSongs = current.songs.toMutableList().apply {
                this[songIdx] = newSong.stripVolatileStreamUrl()
            }
            mutable[idx] = current.copy(songs = updatedSongs)
            prefs[keyLocalPlaylists] = gson.toJson(mutable)
        }
    }

    // --- 歌单导入历史（最近 20 条；删除歌单时联动清理）---

    val playlistImportHistory: Flow<List<com.nasmusic.tv.data.model.PlaylistImportHistoryItem>> =
        dataStore.data.map { prefs ->
            val json = prefs[keyPlaylistImportHistory] ?: "[]"
            try {
                gson.fromJson<List<com.nasmusic.tv.data.model.PlaylistImportHistoryItem>>(
                    json,
                    object : TypeToken<List<com.nasmusic.tv.data.model.PlaylistImportHistoryItem>>() {}.type
                ) ?: emptyList()
            } catch (e: Exception) { emptyList() }
        }

    suspend fun recordPlaylistImport(item: com.nasmusic.tv.data.model.PlaylistImportHistoryItem) {
        dataStore.edit { prefs ->
            val json = prefs[keyPlaylistImportHistory] ?: "[]"
            val list = safeParseJson("playlist_import_history", json) {
                gson.fromJson<MutableList<com.nasmusic.tv.data.model.PlaylistImportHistoryItem>>(
                    json,
                    object : TypeToken<MutableList<com.nasmusic.tv.data.model.PlaylistImportHistoryItem>>() {}.type
                )
            } ?: mutableListOf()
            val mutable = list.toMutableList()
            mutable.removeAll { it.playlistId == item.playlistId }
            mutable.add(0, item)
            while (mutable.size > playlistImportHistoryMaxSize) {
                mutable.removeAt(mutable.size - 1)
            }
            prefs[keyPlaylistImportHistory] = gson.toJson(mutable)
        }
    }

    /** 删除歌单时联动清理导入历史（无单独删除入口，UI 侧由 consumeHistoryIfDeleted 调用） */
    suspend fun deletePlaylistImportHistory(playlistId: String) {
        dataStore.edit { prefs ->
            val json = prefs[keyPlaylistImportHistory] ?: "[]"
            val list = safeParseJson("playlist_import_history", json) {
                gson.fromJson<MutableList<com.nasmusic.tv.data.model.PlaylistImportHistoryItem>>(
                    json,
                    object : TypeToken<MutableList<com.nasmusic.tv.data.model.PlaylistImportHistoryItem>>() {}.type
                )
            } ?: return@edit
            val mutable = list.toMutableList()
            if (mutable.removeAll { it.playlistId == playlistId }) {
                prefs[keyPlaylistImportHistory] = gson.toJson(mutable)
            }
        }
    }

    // --- 「从本地文件导入」挑过的备份文件（最近 20 条，按显示名去重）---

    val importedBackups: Flow<List<com.nasmusic.tv.data.model.ImportedBackupRecord>> =
        dataStore.data.map { prefs ->
            val json = prefs[keyImportedBackups] ?: "[]"
            try {
                gson.fromJson<List<com.nasmusic.tv.data.model.ImportedBackupRecord>>(
                    json,
                    object : TypeToken<List<com.nasmusic.tv.data.model.ImportedBackupRecord>>() {}.type
                ) ?: emptyList()
            } catch (e: Exception) { emptyList() }
        }

    /** 一次性读取（备份列表刷新是同步调用链，不为它开订阅） */
    suspend fun getImportedBackups(): List<com.nasmusic.tv.data.model.ImportedBackupRecord> =
        importedBackups.first()

    /**
     * 登记一个「用户在选择器里挑过并恢复成功」的备份文件。
     *
     * 为什么必须由调用方显式登记：这类文件不归本 app 所有（`owner_package_name` 是 shell/下载器），
     * `MediaStore.Downloads` 查询对本 app 不可见 ⇒ 不登记就永远不会出现在备份列表里。
     */
    suspend fun recordImportedBackup(item: com.nasmusic.tv.data.model.ImportedBackupRecord) {
        dataStore.edit { prefs ->
            val json = prefs[keyImportedBackups] ?: "[]"
            val list = safeParseJson("imported_backup_files", json) {
                gson.fromJson<MutableList<com.nasmusic.tv.data.model.ImportedBackupRecord>>(
                    json,
                    object : TypeToken<MutableList<com.nasmusic.tv.data.model.ImportedBackupRecord>>() {}.type
                )
            } ?: mutableListOf()
            val mutable = list.toMutableList()
            mutable.removeAll { it.displayName == item.displayName }
            mutable.add(0, item)
            while (mutable.size > importedBackupsMaxSize) {
                mutable.removeAt(mutable.size - 1)
            }
            prefs[keyImportedBackups] = gson.toJson(mutable)
        }
    }

    /** 删除备份文件时联动清理登记（否则列表里残留一条读不到的死行） */
    suspend fun removeImportedBackup(uri: String) {
        dataStore.edit { prefs ->
            val json = prefs[keyImportedBackups] ?: "[]"
            val list = safeParseJson("imported_backup_files", json) {
                gson.fromJson<MutableList<com.nasmusic.tv.data.model.ImportedBackupRecord>>(
                    json,
                    object : TypeToken<MutableList<com.nasmusic.tv.data.model.ImportedBackupRecord>>() {}.type
                )
            } ?: return@edit
            val mutable = list.toMutableList()
            if (mutable.removeAll { it.uri == uri }) {
                prefs[keyImportedBackups] = gson.toJson(mutable)
            }
        }
    }

    // --- URL 可达性持久化（旁路状态，与 Song 解耦；只记录非 REACHABLE 判定）---
    // 内存 5 分钟缓存为运行时权威（UrlReachabilityChecker 内部）；本层仅在启动时
    // 初始化（24h 判定窗口内不重测）与 MARK/CLEAR 两处写时机落库。

    data class ReachabilityEntry(val result: String, val checkedAt: Long)

    /** 当前已知不可达的 URL 直链判定（songId → 判定），供 UI 显示「🔗 URL 已失效」 */
    val songReachability: Flow<Map<String, ReachabilityEntry>> = dataStore.data.map { prefs ->
        val json = prefs[keySongReachability] ?: "{}"
        try {
            gson.fromJson<Map<String, ReachabilityEntry>>(json, object : TypeToken<Map<String, ReachabilityEntry>>() {}.type)
                ?: emptyMap()
        } catch (e: Exception) { emptyMap() }
    }

    suspend fun getSongReachability(): Map<String, ReachabilityEntry> {
        return try {
            dataStore.data.first().let { prefs ->
                val json = prefs[keySongReachability] ?: "{}"
                gson.fromJson<Map<String, ReachabilityEntry>>(json, object : TypeToken<Map<String, ReachabilityEntry>>() {}.type)
                    ?: emptyMap()
            }
        } catch (e: Exception) { emptyMap() }
    }

    /** 标记歌曲 URL 不可达（UI 显示「🔗 URL 已失效」；不修改 songs 列表） */
    suspend fun markSongUnreachable(songId: String, result: String = "NOT_REACHABLE") {
        dataStore.edit { prefs ->
            val json = prefs[keySongReachability] ?: "{}"
            val map = safeParseJson("song_reachability", json) {
                gson.fromJson<MutableMap<String, ReachabilityEntry>>(json, object : TypeToken<MutableMap<String, ReachabilityEntry>>() {}.type)
            } ?: mutableMapOf()
            map[songId] = ReachabilityEntry(result = result, checkedAt = System.currentTimeMillis())
            prefs[keySongReachability] = gson.toJson(map)
        }
    }

    /** 清除歌曲 URL 不可达标记（补全成功替换后调用，避免旧标记残留） */
    suspend fun clearSongUnreachable(songId: String) {
        dataStore.edit { prefs ->
            val json = prefs[keySongReachability] ?: "{}"
            val map = safeParseJson("song_reachability", json) {
                gson.fromJson<MutableMap<String, ReachabilityEntry>>(json, object : TypeToken<MutableMap<String, ReachabilityEntry>>() {}.type)
            } ?: return@edit
            if (map.remove(songId) != null) {
                prefs[keySongReachability] = gson.toJson(map)
            }
        }
    }

    // --- 上次播放队列持久化 ---

    /**
     * 上次播放队列的持久化数据结构
     * @param songs 队列歌曲列表（streamUrl 置空，播放时重新解析）
     * @param currentIndex 当前播放索引
     */
    data class LastQueueData(
        val songs: List<Song>,
        val currentIndex: Int
    )

    /**
     * 保存上次播放队列
     * 仅网络歌曲 streamUrl 置空后序列化（直链有时效）；本地歌曲保留 file:// URI
     */
    suspend fun saveLastQueue(songs: List<Song>, currentIndex: Int) {
        dataStore.edit { prefs ->
            val songsToSave = songs.map { it.stripVolatileStreamUrl() }
            val data = LastQueueData(songsToSave, currentIndex)
            prefs[keyLastQueue] = gson.toJson(data)
        }
    }

    /**
     * 读取上次播放队列（用于应用启动时恢复，调用方需在协程中）
     */
    suspend fun getLastQueue(): LastQueueData? {
        return try {
            dataStore.data.first().let { prefs ->
                val json = prefs[keyLastQueue] ?: return@let null
                gson.fromJson<LastQueueData>(json, LastQueueData::class.java)
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * 清除上次播放队列（用户主动清空队列时调用）
     */
    suspend fun clearLastQueue() {
        dataStore.edit { prefs ->
            prefs.remove(keyLastQueue)
        }
    }

    // ========== 播放统计 ==========

    private data class PlayRecordsData(
        val records: List<com.nasmusic.tv.data.model.PlayRecord> = emptyList()
    )

    /**
     * 记录一次播放
     */
    suspend fun addPlayRecord(record: com.nasmusic.tv.data.model.PlayRecord) {
        dataStore.edit { prefs ->
            val json = prefs[keyPlayRecords] ?: "{\"records\":[]}"
            val data = safeParseJson("play_records", json) {
                gson.fromJson<PlayRecordsData>(json, PlayRecordsData::class.java)
            } ?: return@edit  // 解析失败：跳过回写，保留原数据
            // 最多保留 500 条记录
            val updated = PlayRecordsData(
                records = (listOf(record) + data.records).take(500)
            )
            prefs[keyPlayRecords] = gson.toJson(updated)
        }
    }

    /**
     * 获取所有播放记录
     */
    suspend fun getPlayRecords(): List<com.nasmusic.tv.data.model.PlayRecord> {
        return try {
            dataStore.data.first().let { prefs ->
                val json = prefs[keyPlayRecords] ?: return emptyList()
                val data = gson.fromJson<PlayRecordsData>(json, PlayRecordsData::class.java)
                data.records
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "Failed to read play records", e)
            emptyList()
        }
    }

    /**
     * 清除所有播放记录
     */
    suspend fun clearPlayRecords() {
        dataStore.edit { prefs ->
            prefs.remove(keyPlayRecords)
        }
    }

    // ========== 搜索历史 ==========

    /**
     * 搜索历史列表 Flow（响应式）
     * 列表按 lastSearchedAt 降序（最新在前）
     */
    val searchHistory: Flow<List<SearchHistoryItem>> = dataStore.data.map { prefs ->
        val json = prefs[keySearchHistory] ?: "[]"
        try {
            gson.fromJson<List<SearchHistoryItem>>(json, object : TypeToken<List<SearchHistoryItem>>() {}.type)
        } catch (e: Exception) { emptyList() }
    }

    /**
     * 一次性读取搜索历史
     */
    suspend fun getSearchHistory(): List<SearchHistoryItem> {
        return try {
            dataStore.data.first().let { prefs ->
                val json = prefs[keySearchHistory] ?: "[]"
                gson.fromJson<List<SearchHistoryItem>>(json, object : TypeToken<List<SearchHistoryItem>>() {}.type) ?: emptyList()
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * 记录一次搜索
     * 1. 同名 query 合并：count+1、lastSearchedAt 更新为当前时间、移到列表头部
     * 2. 清理超过 30 天的条目
     * 3. 超过 200 条上限时裁剪尾部
     */
    suspend fun recordSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val now = System.currentTimeMillis()
        dataStore.edit { prefs ->
            val json = prefs[keySearchHistory] ?: "[]"
            val list = safeParseJson("search_history", json) {
                gson.fromJson<MutableList<SearchHistoryItem>>(json, object : TypeToken<MutableList<SearchHistoryItem>>() {}.type)
            } ?: return@edit

            val mutable = list.toMutableList()
            // 合并同名条目
            val existingIdx = mutable.indexOfFirst { it.query == trimmed }
            if (existingIdx >= 0) {
                val existing = mutable.removeAt(existingIdx)
                mutable.add(0, existing.copy(lastSearchedAt = now, count = existing.count + 1))
            } else {
                mutable.add(0, SearchHistoryItem(query = trimmed, lastSearchedAt = now, count = 1))
            }
            // 30 天 TTL 清理
            val cutoff = now - searchHistoryTtlMs
            mutable.removeAll { it.lastSearchedAt < cutoff }
            // 数量上限裁剪
            if (mutable.size > searchHistoryMaxSize) {
                mutable.subList(searchHistoryMaxSize, mutable.size).clear()
            }
            prefs[keySearchHistory] = gson.toJson(mutable)
        }
    }

    /** 清空全部搜索历史（全局搜索弹层「清除」）。 */
    suspend fun clearSearchHistory() {
        dataStore.edit { prefs -> prefs.remove(keySearchHistory) }
    }

    /**
     * 清理超过 30 天的搜索历史条目
     * 在应用启动时调用一次
     */
    suspend fun purgeExpiredSearchHistory() {
        val now = System.currentTimeMillis()
        val cutoff = now - searchHistoryTtlMs
        dataStore.edit { prefs ->
            val json = prefs[keySearchHistory] ?: return@edit
            val list = safeParseJson("search_history", json) {
                gson.fromJson<MutableList<SearchHistoryItem>>(json, object : TypeToken<MutableList<SearchHistoryItem>>() {}.type)
            } ?: return@edit

            val mutable = list.toMutableList()
            val beforeSize = mutable.size
            mutable.removeAll { it.lastSearchedAt < cutoff }
            if (mutable.size != beforeSize) {
                prefs[keySearchHistory] = gson.toJson(mutable)
            }
        }
    }

    // --- 快捷选择统计（Quick Dial）---

    /** 快捷选择统计列表 Flow（响应式；顺序为最近选中在前） */
    val quickPickStats: Flow<List<QuickPickStat>> = dataStore.data.map { prefs ->
        val json = prefs[keyQuickPickStats] ?: "[]"
        try {
            gson.fromJson<List<QuickPickStat>>(json, object : TypeToken<List<QuickPickStat>>() {}.type)
                ?: emptyList()
        } catch (e: Exception) { emptyList() }
    }

    suspend fun getQuickPickStats(): List<QuickPickStat> {
        return try {
            dataStore.data.first().let { prefs ->
                val json = prefs[keyQuickPickStats] ?: "[]"
                gson.fromJson<List<QuickPickStat>>(json, object : TypeToken<List<QuickPickStat>>() {}.type)
                    ?: emptyList()
            }
        } catch (e: Exception) { emptyList() }
    }

    suspend fun getQuickPickStats(category: String): List<QuickPickStat> =
        getQuickPickStats().filter { it.category == category }

    /**
     * 记录一次快捷选择：同 category+value 合并 count+1、移到头部、超限裁剪。
     * category 为空或 value 为空白时忽略。
     */
    suspend fun recordQuickPick(category: String, value: String) {
        val cat = category.trim()
        val trimmed = value.trim()
        if (cat.isEmpty() || trimmed.isEmpty()) return
        val now = System.currentTimeMillis()
        dataStore.edit { prefs ->
            val json = prefs[keyQuickPickStats] ?: "[]"
            val list = safeParseJson("quick_pick_stats", json) {
                gson.fromJson<MutableList<QuickPickStat>>(json, object : TypeToken<MutableList<QuickPickStat>>() {}.type)
            } ?: return@edit
            val mutable = list.toMutableList()
            val idx = mutable.indexOfFirst { it.category == cat && it.value == trimmed }
            if (idx >= 0) {
                val existing = mutable.removeAt(idx)
                mutable.add(0, existing.copy(lastPickedAt = now, count = existing.count + 1))
            } else {
                mutable.add(0, QuickPickStat(category = cat, value = trimmed, count = 1, lastPickedAt = now))
            }
            if (mutable.size > quickPickStatsMaxSize) {
                mutable.subList(quickPickStatsMaxSize, mutable.size).clear()
            }
            prefs[keyQuickPickStats] = gson.toJson(mutable)
        }
    }

    /** 清除快捷选择统计：category 为 null 时清空全部，否则只清该类别 */
    suspend fun clearQuickPickStats(category: String? = null) {
        dataStore.edit { prefs ->
            if (category == null) {
                prefs.remove(keyQuickPickStats)
            } else {
                val json = prefs[keyQuickPickStats] ?: return@edit
                val list = safeParseJson("quick_pick_stats", json) {
                    gson.fromJson<MutableList<QuickPickStat>>(json, object : TypeToken<MutableList<QuickPickStat>>() {}.type)
                } ?: return@edit
                val kept = list.filterNot { it.category == category }
                if (kept.isEmpty()) prefs.remove(keyQuickPickStats)
                else prefs[keyQuickPickStats] = gson.toJson(kept)
            }
        }
    }

    // ========== 数据备份 ==========

    /**
     * 备份文件数据结构
     *
     * 注意：不包含敏感字段 —— 密码、API Token、天气 API Key 一律不导出。
     * 恢复后服务器需重新输入密码连接（isConnected=false）。
     */
    // ===================== 网盘配置（CloudDriveConfig，按 CloudDriveType 存取）=====================
    // 存储：keyCloudDriveConfig 存 JSON Map<type.key, CloudDriveConfigJson>，其中 tokens 的 accessToken/refreshToken 用 CryptoUtils 加密。

    /**
     * 同步读取某网盘配置。
     *
     * R-7 第四类：保留 runBlocking（通用同步入口，供非协程上下文兜底；禁止主线程协程内调用）。
     * T2（2026-09-14）第一批：外部 UI/App 调用点迁移到 baiduConfigFlow.first()；
     * 第二批：百度 token/配置便捷方法全部改为 suspend + baiduConfigFlow.first()，
     * BaiduOAuthClient/BaiduNetdiskService/BaiduMvFileService 调用方已同步迁移，本入口仅作通用兜底。
     */
    @androidx.annotation.WorkerThread
    fun getCloudDriveConfigSync(type: CloudDriveType): CloudDriveConfig? {
        return try {
            runBlocking(Dispatchers.IO) {
                val json = dataStore.data.first()[keyCloudDriveConfig] ?: return@runBlocking null
                loadCloudDriveConfigs(json)[type.key]
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "getCloudDriveConfigSync error", e)
            null
        }
    }

    /** 百度配置 Flow（修复 H-3：UI 订阅用，替代组合内 runBlocking 同步读） */
    val baiduConfigFlow: Flow<CloudDriveConfig> = dataStore.data.map { prefs ->
        loadCloudDriveConfigs(prefs[keyCloudDriveConfig] ?: "{}")[CloudDriveType.BAIDU.key]
            ?: CloudDriveConfig(CloudDriveType.BAIDU)
    }

    /** Jamendo Client ID Flow（修复 H-3：同上） */
    val jamendoClientIdFlow: Flow<String> = dataStore.data.map { prefs ->
        prefs[keyJamendoClientId] ?: ""
    }

    /**
     * 当前音乐平台（Meting 的 `server` 参数，如 `netease`）。
     * 设置页卡④ 的 Meting 行要用它显示「当前平台：酷狗 · 端点 qijieya」（方案 §7.8 结论 2）。
     */
    val musicSourceFlow: Flow<String> = dataStore.data.map { prefs ->
        prefs[keyMusicSource] ?: com.nasmusic.tv.data.model.MusicSource.DEFAULT_API_KEY
    }

    /** 异步保存某网盘配置（增量合并到现有 Map） */
    suspend fun saveCloudDriveConfig(config: CloudDriveConfig) {
        dataStore.edit { prefs ->
            val json = prefs[keyCloudDriveConfig] ?: "{}"
            val map = loadCloudDriveConfigs(json).toMutableMap()
            map[config.type.key] = config
            prefs[keyCloudDriveConfig] = saveCloudDriveConfigs(map)
        }
    }

    /** 同步保存（OAuth 客户端在非协程上下文调用；R-7 第四类：保留 runBlocking，禁止主线程协程内调用） */
    @androidx.annotation.WorkerThread
    fun saveCloudDriveConfigSync(config: CloudDriveConfig) {
        runBlocking(Dispatchers.IO) { saveCloudDriveConfig(config) }
    }

    // ---- 百度 token 便捷读写（加解密 accessToken/refreshToken；T2 第二批：suspend + baiduConfigFlow.first()）----

    /** 异步读取百度 token（解密） */
    suspend fun getBaiduTokens(): BaiduTokens? {
        val cfg = baiduConfigFlow.first()
        val t = cfg.tokens ?: return null
        return try {
            val decAt = CryptoUtils.decrypt(t.accessToken).ifBlank { return null }
            val decRt = CryptoUtils.decrypt(t.refreshToken).ifBlank { return null }
            AppLog.d(TAG, "getBaiduTokens: token decrypted (len=${decAt.length}), expiresAt=${t.expiresAt}")
            t.copy(accessToken = decAt, refreshToken = decRt)
        } catch (e: Exception) {
            AppLog.w(TAG, "getBaiduTokens decrypt error", e)
            null
        }
    }

    /** 异步保存百度 token（加密） */
    suspend fun saveBaiduTokens(tokens: BaiduTokens) {
        val cfg = baiduConfigFlow.first().copy(
            tokens = tokens.copy(
                accessToken = CryptoUtils.encrypt(tokens.accessToken),
                refreshToken = CryptoUtils.encrypt(tokens.refreshToken)
            )
        )
        saveCloudDriveConfig(cfg)
    }

    /** 清除百度 token（登出/刷新失败降级用） */
    suspend fun clearBaiduTokens() {
        val cfg = baiduConfigFlow.first().copy(tokens = null)
        saveCloudDriveConfig(cfg)
    }

    // ---- 百度配置项便捷存取 ----

    suspend fun getBaiduEnabled(): Boolean = baiduConfigFlow.first().enabled
    suspend fun setBaiduEnabled(enabled: Boolean) =
        saveCloudDriveConfig(baiduConfigFlow.first().copy(enabled = enabled))
    suspend fun getBaiduMusicRootDir(): String {
        val saved = baiduConfigFlow.first().musicRootDir
        val appDir = com.nasmusic.tv.backend.network.baidu.BaiduNetdiskConfig.APP_DIR
        // 空白或不在沙盒 /apps/NASMusicTV 下的旧路径，自动纠正为沙盒目录
        val corrected = saved.ifBlank { appDir }
        if (corrected != appDir && !corrected.startsWith(appDir)) {
            com.nasmusic.tv.util.AppLog.w("AppPreferences", "musicRootDir='$corrected' outside sandbox, resetting to $appDir")
            setBaiduMusicRootDir(appDir)
            return appDir
        }
        return corrected
    }
    suspend fun setBaiduMusicRootDir(dir: String) =
        saveCloudDriveConfig(baiduConfigFlow.first().copy(musicRootDir = dir))
    suspend fun getBaiduMvDir(): String? {
        val saved = baiduConfigFlow.first().mvDir
        val appDir = com.nasmusic.tv.backend.network.baidu.BaiduNetdiskConfig.APP_DIR
        // MV 目录不在沙盒下则视为无效，返回 null（调用方会 fallback 到 musicRootDir）
        if (saved != null && saved.isNotBlank() && !saved.startsWith(appDir)) {
            com.nasmusic.tv.util.AppLog.w("AppPreferences", "mvDir='$saved' outside sandbox, clearing")
            setBaiduMvDir(null)
            return null
        }
        return saved
    }
    suspend fun setBaiduMvDir(dir: String?) =
        saveCloudDriveConfig(baiduConfigFlow.first().copy(mvDir = dir))

    // ---- 内部：CloudDriveConfig Map <-> JSON（tokens 加密）----

    private fun loadCloudDriveConfigs(json: String): Map<String, CloudDriveConfig> {
        return try {
            val type = object : TypeToken<Map<String, CloudDriveConfig>>() {}.type
            val raw: Map<String, CloudDriveConfig> = gson.fromJson(json, type) ?: emptyMap()
            raw
        } catch (e: Exception) {
            AppLog.w(TAG, "loadCloudDriveConfigs parse error", e)
            emptyMap()
        }
    }

    private fun saveCloudDriveConfigs(map: Map<String, CloudDriveConfig>): String =
        try { gson.toJson(map) } catch (e: Exception) { "{}" }

    data class BackupData(
        val version: Int = 1,
        val exportedAt: Long = System.currentTimeMillis(),
        val serverConfig: ServerConfig? = null,
        val appSettings: AppSettings? = null,
        val networkFavorites: List<NetworkFavoriteItem> = emptyList(),
        val localPlaylists: List<LocalPlaylist> = emptyList(),
        // v3: 歌单导入历史与 URL 可达性状态（旧备份文件恢复时用默认值）
        val playlistImportHistory: List<com.nasmusic.tv.data.model.PlaylistImportHistoryItem> = emptyList(),
        val songReachability: Map<String, ReachabilityEntry> = emptyMap(),
        val lastQueue: LastQueueData? = null,
        val recentSongIds: List<String> = emptyList(),
        val recentSongObjects: List<Song> = emptyList(),
        val playCounts: Map<String, Int> = emptyMap(),
        val playRecords: List<com.nasmusic.tv.data.model.PlayRecord> = emptyList(),
        val searchHistory: List<SearchHistoryItem> = emptyList(),
        val quickPickStats: List<QuickPickStat> = emptyList(),
        val equalizerPreset: EqualizerPreset? = null,
        val equalizerBands: List<Float> = emptyList(),
        // v2: 新增备份项（旧备份文件恢复时用默认值）
        val mvCacheEntries: List<com.nasmusic.tv.data.model.MvCacheEntry> = emptyList(),
        val coverFilterEnabled: Boolean = false,
        val coverFilterBlurRadius: Double = 8.0,
        val coverFilterDarkOverlay: Double = 0.3,
        val musicSource: String = "",
        val lyricsFontScale: Double = 1.0,
        // F8：HTTP API 源开关（2026-12-09 由 lxHttpEnabled 更名，方案 §9.7）。
        // ⚠️ 可空 + 默认 null：旧版备份没有该字段 ⇒ Gson 反序列化留 null ⇒ 恢复时
        // **不动本机**（不失败、也不会把用户已打开的开关清回默认 false）；
        // 新版备份始终携带真实值，原样恢复。
        val httpApiEnabled: Boolean? = null,
        // 主题 E / H7：v2.39.46 及更早备份里的旧字段名，仅用于反序列化兼容；
        // 新备份导出时保持 null（Gson 默认跳过 null，不会把旧键写出来）。
        val lxHttpEnabled: Boolean? = null,
        // 【HTTP API】默认后端（方案 §9.3 阶段三；旧备份缺字段 ⇒ null ⇒ 不动本机）
        val httpApiDefaultBackend: String? = null,
        // v2.40.7 音量平衡（可空：旧备份缺字段 ⇒ 导入不动本机）
        val volumeBalanceEnabled: Boolean? = null,
        val volumeBalanceTargetLufs: Int? = null,
        val volumeBalanceMaxBoostDb: Int? = null
    )

    /**
     * 导出备份数据（敏感字段已排除：密码、API Token、访问码/安全码、天气 API Key）
     */
    suspend fun exportBackupData(): BackupData {
        val config = serverConfig.first()
        val ds = dataStore.data.first()
        return BackupData(
            // accessCode 是凭据（飞牛访问码），与密码/token 一并剔除，不进备份文件
            serverConfig = if (config.baseUrl.isNotBlank()) {
                config.copy(apiToken = "", password = "", accessCode = "", isConnected = false)
            } else null,
            appSettings = appSettings.first(),
            networkFavorites = getNetworkFavorites(),
            localPlaylists = getLocalPlaylists(),
            playlistImportHistory = runCatching {
                dataStore.data.first().let { prefs ->
                    gson.fromJson<List<com.nasmusic.tv.data.model.PlaylistImportHistoryItem>>(
                        prefs[keyPlaylistImportHistory] ?: "[]",
                        object : TypeToken<List<com.nasmusic.tv.data.model.PlaylistImportHistoryItem>>() {}.type
                    ) ?: emptyList()
                }
            }.getOrDefault(emptyList()),
            songReachability = getSongReachability().filterValues { entry ->
                System.currentTimeMillis() - entry.checkedAt < songReachabilityWindowMs
            },
            lastQueue = getLastQueue(),
            recentSongIds = getRecentSongIds(),
            recentSongObjects = getRecentSongObjects(),
            playCounts = playCounts.first(),
            playRecords = getPlayRecords(),
            searchHistory = getSearchHistory(),
            quickPickStats = getQuickPickStats(),
            equalizerPreset = equalizerPreset.first(),
            equalizerBands = equalizerBands.first(),
            // v2: 补全之前遗漏的设置项
            coverFilterEnabled = ds[keyCoverFilterEnabled] ?: false,
            coverFilterBlurRadius = ds[keyCoverFilterBlurRadius] ?: 8.0,
            coverFilterDarkOverlay = ds[keyCoverFilterDarkOverlay] ?: 0.3,
            musicSource = ds[keyMusicSource] ?: "",
            lyricsFontScale = ds[keyLyricsFontScale] ?: 1.0,
            // F8：HTTP API 源开关（2026-12-09 更名；新键优先、旧键兜底 ⇒ 旧备份也能带出开关状态）
            httpApiEnabled = ds[keyHttpApiEnabled] ?: ds[keyLxHttpEnabled],
            // 【HTTP API】默认后端（方案 §9.3 阶段三）
            httpApiDefaultBackend = ds[keyHttpApiDefaultBackend],
            // v2.40.7 音量平衡（导出总写有效值，不写 null）
            volumeBalanceEnabled = ds[keyVolumeBalanceEnabled] ?: false,
            volumeBalanceTargetLufs = ds[keyVolumeBalanceTargetLufs] ?: VolumeBalance.TARGET_DEFAULT_LUFS,
            volumeBalanceMaxBoostDb = ds[keyVolumeBalanceMaxBoostDb] ?: VolumeBalance.MAX_BOOST_LIMIT
        )
    }

    /**
     * 导入备份数据并恢复至 DataStore
     * 服务器密码/API Token 不在备份中，恢复后 isConnected=false，需重新输入密码连接
     */
    suspend fun importBackupData(data: BackupData) {
        data.serverConfig?.let { config ->
            // 访问码与密码/token 同理：备份里不带凭据（防止外部备份文件注入访问码）
            saveServerConfig(
                config.copy(apiToken = "", password = "", accessCode = "", isConnected = false)
            )
        }
        data.appSettings?.let { settings ->
            dataStore.edit { prefs ->
                // ⚠️ themeMode 必须可空解析、禁止直接 `.name`：老备份没有该字段，
                //    Gson 会把非空字段写成 null（`BackupGson.kt` 记录过整份导入失败的 NPE）；
                //    缺失/为 null 时用旧布尔迁移，显式选过的深/浅色不能丢。
                val restoredMode = resolveThemeMode(settings.themeMode, settings.darkTheme)
                prefs[keyThemeMode] = restoredMode.key
                prefs[keyDarkTheme] = restoredMode != ThemeMode.LIGHT
                prefs[keyAutoPlayNext] = settings.autoPlayNext
                prefs[keyAutoReplaceShortTrack] = settings.autoReplaceShortTrack
                prefs[keyExtendedReloadScope] = settings.extendedReloadScope
                prefs[keyPlayMode] = settings.defaultPlayMode.ordinalOrDefault()
                prefs[keyCacheLyrics] = settings.cacheLyrics
                prefs[keyCacheCover] = settings.cacheCover
                prefs[keyDefaultNetworkSource] = normalizeNetworkSourceKey(settings.defaultNetworkSource)
                // 网络源总开关（§7.5）：老备份没有这两个字段 → Gson 无参构造器给默认 true，
                // 与旧版行为一致（⛔ 不要在这里把缺失当 false）。
                prefs[keyMetingEnabled] = settings.metingEnabled
                prefs[keyNasMusicEnabled] = settings.nasMusicEnabled
                prefs[keyJamendoEnabled] = settings.jamendoEnabled
                // P2 修复（2026-09-22 审查）：恢复路径同样过端点校验——恶意/异常
                // 备份不能把请求流量重定向到任意字符串端点；非法值回落默认。
                // ⚠️ 空串同样回落默认（[endpointOrDefault]）：备份里未定制字段就是空串，
                //    原样写入会让服务端拼出相对 URL（v2.39.4 真机日志的 MV 空端点）。
                prefs[keyMetingApiBaseUrl] =
                    endpointOrDefault(settings.metingApiBaseUrl, MetingApiService.DEFAULT_BASE_URL)
                prefs[keyMvApiBaseUrl] =
                    endpointOrDefault(settings.mvApiBaseUrl, BilibiliMvService.DEFAULT_BASE_URL)
                prefs[keyModelDownloadUrl] =
                    normalizeEndpointUrl(settings.modelDownloadUrl) ?: ""
                prefs[keyVisualizerTheme] = settings.visualizerTheme.nameOrDefault()
                prefs[keyVisualizerQuality] = settings.visualizerQuality.nameOrDefault()
                // ── 本地音乐总开关（§五）──
                prefs[keyLocalMusicEnabled] = settings.localMusicEnabled
                // ── 照片墙（§7.3）──
                // ⚠️ 枚举一律走 `nameOrDefault()`：`backupGson` 的容错适配器对
                //   `JsonToken.NULL` 仍会返回 null（只对「名字不认识」做回落），
                //   而 null 经反射写进非空字段后 `.name` 就是 NPE ⇒ 整份备份导入失败。
                //   数值字段一律 `coerceIn`：手改过的备份可能写出越界值。
                prefs[keyPhotoWallGalleryEnabled] = settings.photoWallGalleryEnabled
                prefs[keyPhotoWallExternalEnabled] = settings.photoWallExternalEnabled
                prefs[keyPhotoWallJellyfinEnabled] = settings.photoWallJellyfinEnabled
                prefs[keyPhotoWallSourceBalance] = settings.photoWallSourceBalance
                prefs[keyPhotoWallDirUri] = settings.photoWallDirUri
                prefs[keyPhotoWallCommonDirsOnly] = settings.photoWallCommonDirsOnly
                prefs[keyPhotoWallFacesOnly] = settings.photoWallFacesOnly
                prefs[keyPhotoWallFaceScanDone] = settings.photoWallFaceScanDone
                prefs[keyPhotoWallRandomTransition] = settings.photoWallRandomTransition
                prefs[keyPhotoWallFixedTransition] = settings.photoWallFixedTransition.nameOrDefault()
                prefs[keyPhotoWallTransitionMs] =
                    settings.photoWallTransitionMs.coerceIn(PHOTO_WALL_TRANSITION_MS_RANGE)
                prefs[keyPhotoWallHoldMs] =
                    settings.photoWallHoldMs.coerceIn(PHOTO_WALL_HOLD_MS_RANGE)
                prefs[keyPhotoWallScaleMode] = settings.photoWallScaleMode.nameOrDefault()
                prefs[keyPhotoWallKenBurns] = settings.photoWallKenBurns
                prefs[keyPhotoWallAudioReactive] = settings.photoWallAudioReactive
                prefs[keyPhotoWallPulseZoom] = settings.photoWallPulseZoom
                prefs[keyPhotoWallBreathe] = settings.photoWallBreathe
            }
        }
        dataStore.edit { prefs ->
            // L02：口径统一为「备份里没有的就别动本机」。
            // 同一个函数里 playlistImportHistory / songReachability / playRecords / searchHistory
            // 都带 isNotEmpty() 保护，而收藏 / 歌单 / 最近播放 / 播放次数是无条件回写 ⇒
            // 一份没带这些字段（或用户清空后导出）的备份会把本机数据整片抹掉，
            // 且 UI 全程没有任何「将替换全部数据」的提示。
            if (data.networkFavorites.isNotEmpty()) {
                prefs[keyNetworkFavorites] = gson.toJson(data.networkFavorites)
            }
            if (data.localPlaylists.isNotEmpty()) {
                prefs[keyLocalPlaylists] = gson.toJson(data.localPlaylists)
            }
            if (data.playlistImportHistory.isNotEmpty()) {
                prefs[keyPlaylistImportHistory] = gson.toJson(data.playlistImportHistory)
            }
            if (data.songReachability.isNotEmpty()) {
                // 恢复时一并恢复可达性标记：24h 窗口内不重测（避免恢复后全量 HEAD 风暴）
                val clean = data.songReachability.filterValues { entry ->
                    System.currentTimeMillis() - entry.checkedAt < songReachabilityWindowMs
                }
                if (clean.isNotEmpty()) {
                    prefs[keySongReachability] = gson.toJson(clean)
                }
            }
            if (data.recentSongIds.isNotEmpty()) {
                prefs[keyRecentSongs] = gson.toJson(data.recentSongIds)
            }
            if (data.recentSongObjects.isNotEmpty()) {
                prefs[keyRecentSongObjects] = gson.toJson(
                    RecentSongObjectsData(data.recentSongObjects.map { it.stripVolatileStreamUrl() })
                )
            }
            if (data.playCounts.isNotEmpty()) {
                prefs[keyPlayCounts] = gson.toJson(data.playCounts)
            }
            if (data.lastQueue != null) {
                prefs[keyLastQueue] = gson.toJson(
                    data.lastQueue.copy(songs = data.lastQueue.songs.map { it.stripVolatileStreamUrl() })
                )
            }
            data.equalizerPreset?.let { prefs[keyEqualizerPreset] = it.ordinal }
            // C01：均衡器频段必须逐元素校验 —— 备份 JSON 可以手改，长度/取值都不受控；
            // 而 `setEqualizerBands` 本身不做校验就直写 DataStore。
            // NaN 会直接让 gson.toJson 抛异常，越界值会让 PlayerEqualizer 的 EQ 打到失真。
            // 约定：丢弃非有限值、钳到 [-10, 10] dB（与 EqualizerScreen 的滑杆范围一致）、
            // 最多保留 10 个频段。
            val cleanBands = data.equalizerBands
                .filter { it.isFinite() }
                .map { it.coerceIn(-10f, 10f) }
                .take(MAX_EQUALIZER_BANDS)
            if (cleanBands.isNotEmpty()) {
                prefs[keyEqualizerBands] = gson.toJson(cleanBands)
            }
            if (data.playRecords.isNotEmpty()) {
                prefs[keyPlayRecords] = gson.toJson(PlayRecordsData(data.playRecords))
            }
            if (data.searchHistory.isNotEmpty()) {
                prefs[keySearchHistory] = gson.toJson(data.searchHistory)
            }
            if (data.quickPickStats.isNotEmpty()) {
                prefs[keyQuickPickStats] = gson.toJson(data.quickPickStats)
            }
            // v2: 恢复之前遗漏的设置项
            prefs[keyCoverFilterEnabled] = data.coverFilterEnabled
            // C01：这四个数值字段在正常路径上都由 UI 约束，但**恢复路径绕过了 UI**。
            // NaN/Inf 一旦落进 DataStore，消费端（blur 半径、alpha、字号）会画出整屏空白；
            // 越界值则会让「点两次 + 就恢复不了」的怪现象出现。统一 isFinite + coerceIn。
            prefs[keyCoverFilterBlurRadius] =
                finiteIn(data.coverFilterBlurRadius, 0.0, COVER_BLUR_MAX, 0.0)
            prefs[keyCoverFilterDarkOverlay] =
                finiteIn(data.coverFilterDarkOverlay, 0.0, 1.0, 0.3)
            if (data.musicSource.isNotBlank()) prefs[keyMusicSource] = data.musicSource
            prefs[keyLyricsFontScale] = finiteIn(data.lyricsFontScale, 0.7, 1.6, 1.0)
            // F8：HTTP API 源开关（2026-12-09 更名）。主题 E / H7：兼容 v2.39.46 旧备份的
            // `lxHttpEnabled` —— 两个字段取或，任一为 true 即启用；两字段都缺的老备份
            // 仍不写键（本机既有值不动，不清零用户已开启的开关）。
            if (data.httpApiEnabled != null || data.lxHttpEnabled != null) {
                val httpApiEnabled = data.httpApiEnabled == true || data.lxHttpEnabled == true
                prefs[keyHttpApiEnabled] = httpApiEnabled
            }
            // 【HTTP API】默认后端（方案 §9.3；旧备份缺字段 ⇒ 不动本机；非法值归一到 "gd"）
            data.httpApiDefaultBackend?.let { prefs[keyHttpApiDefaultBackend] = normalizeHttpApiBackend(it) }
            // v2.40.7 音量平衡：缺字段 = 不动本机；越界值夹回合法域
            data.volumeBalanceEnabled?.let { prefs[keyVolumeBalanceEnabled] = it }
            data.volumeBalanceTargetLufs?.let { prefs[keyVolumeBalanceTargetLufs] = VolumeBalance.clampTarget(it) }
            data.volumeBalanceMaxBoostDb?.let { prefs[keyVolumeBalanceMaxBoostDb] = it.coerceIn(0, VolumeBalance.MAX_BOOST_LIMIT) }
        }
    }
}

// =====================================================================
// 备份导入的**最后一道兜底**（v2.36.2）
// =====================================================================
//
// ⚠️ Gson 用反射写字段，**绕过 Kotlin 的非空检查**：反序列化时若某个枚举名在当前枚举里
// 不存在，默认适配器会返回 `null` 并被直接写进声明为非空的字段（详见 BackupGson.kt）。
// 随后 `settings.visualizerTheme.name` 抛 NPE → `dataStore.edit {}` 事务回滚
// → **整份备份导入失败**（真机故障：老备份里存着已删除的 `CLASSICAL_WAVE`）。
//
// 主修复是让备份走 `backupGson`（容错枚举）。这里再兜一层：**单个字段为 null 也只回落默认值**，
// 绝不因为一个字段让整份备份导入失败。扩展函数接收可空接收者，故对非空类型同样适用、无编译告警。

/** 均衡器最多保留的频段数（C01：与 EqualizerScreen 的 10 段滑杆一致） */
private const val MAX_EQUALIZER_BANDS = 10

/** 封面滤镜模糊半径上限（C01：与设置页「+」按钮的 40px 封顶一致） */
private const val COVER_BLUR_MAX = 40.0

/**
 * C01：恢复路径专用的数值兜底 —— 非有限值（NaN / ±Inf）落到 [fallback]，其余钳到区间。
 *
 * ⚠️ 参数与返回值都是 **Double**：这三个字段在备份数据类里就是 Double、落盘也用
 * `doublePreferencesKey` ⇒ 用 Float 版本会让每个调用点套一层 `toDouble()`，
 * 更糟的是「声明里的默认值 8.0」与「兜底值 0f」两套精度混用。
 * ⚠️ 不能只写 `coerceIn`：`Double.NaN.coerceIn(a, b)` 返回 NaN（比较恒 false ⇒ 原样返回），
 * 而 NaN 会让 `gson.toJson` 的 `doubleToLongBits` 路径直接抛 IllegalArgumentException，
 * 从而让整份备份导入失败。
 */
private fun finiteIn(value: Double, min: Double, max: Double, fallback: Double): Double =
    if (value.isFinite()) value.coerceIn(min, max) else fallback

/** 可视化主题：null → [VisualizerTheme.Default]（`CIRCULAR_RING`） */
private fun VisualizerTheme?.nameOrDefault(): String =
    this?.name ?: VisualizerTheme.Default.name

/** 可视化画质：null → [VisualQuality.Default]（`MEDIUM`） */
private fun VisualQuality?.nameOrDefault(): String =
    this?.name ?: VisualQuality.Default.name

/** 播放模式：null → [PlayMode.SEQUENTIAL] */
private fun PlayMode?.ordinalOrDefault(): Int =
    this?.ordinal ?: PlayMode.SEQUENTIAL.ordinal

/**
 * 网络音乐默认源 key 归一化（**只做字符串，不判有效性**）。
 *
 * `NetworkSource` 枚举已于 v2.39.8 删除（它只含 `meting`/`alapi`/`jiosaavn`，后两者从来没有实现），
 * 但历史数据里仍会以三种形态出现：
 * - DataStore：`setDefaultNetworkSource` 写的 key（`"meting"`）
 * - 老备份 JSON：字段类型曾是枚举 ⇒ Gson 写的是**枚举名**（`"METING"`）
 * - 降级安装的旧 APK：会在读到时按 `fromName` 再转回去
 *
 * 这里把枚举名折回 key，其余原样返回。⚠️ **"alapi" / "jiosaavn" 有意不映射掉** ——
 * 它们从未注册过，交给 `NetworkMusicManager.defaultSource` 的 getter 在运行期回退；
 * 在持久化层「猜」一个替代源会把用户的显式选择悄悄改掉。
 */
private fun normalizeNetworkSourceKey(raw: String?): String {
    val v = raw?.trim().orEmpty()
    return when {
        v.isEmpty() -> NetworkSongId.METING_SOURCE
        v.equals("METING", ignoreCase = true) -> NetworkSongId.METING_SOURCE
        else -> v
    }
}

/**
 * 【HTTP API】默认后端 key 归一化（方案 §9.3 阶段三 / §9.7 迁移义务 3）。
 *
 * 只认五个后端名（`satania` / `gd` / `jbsou` / `xiaobai` / `tunehub`），
 * 其余一律回退 [DEFAULT_HTTP_API_BACKEND]：
 * 备份恢复 / 手工改配置都可能带进脏值，而默认后端写错 ⇒ 该后端不注册 ⇒
 * 整条 HTTP API 链路静默降级 ⇒ 归一化是唯一安全方向。
 */
private fun normalizeHttpApiBackend(raw: String?): String {
    val v = raw?.trim().orEmpty()
    return when (v) {
        "gd", "jbsou", "xiaobai", "tunehub", "satania" -> v
        else -> AppPreferences.DEFAULT_HTTP_API_BACKEND
    }
}

/** 照片墙转场：null → [PhotoTransitionId.Default]（`CROSSFADE`） */
private fun PhotoTransitionId?.nameOrDefault(): String =
    this?.name ?: PhotoTransitionId.Default.name

/** 画面适配：null → [PhotoScaleMode.Default]（`CROP`） */
private fun PhotoScaleMode?.nameOrDefault(): String =
    this?.name ?: PhotoScaleMode.Default.name

/**
 * 写真轮播间隔归一化（秒）。
 *
 * 只认 [AppPreferences.PHOTO_CAROUSEL_INTERVAL_SEC_OPTIONS]（15 / 30 / 60 / 0），
 * 其余（null、越界、负数）一律回落 [AppPreferences.DEFAULT_PHOTO_CAROUSEL_INTERVAL_SEC]。
 *
 * ⚠️ 刻意**不做钳制**：档位是离散的几档，`45` 钳成 `60` 等于替用户改选择；
 *    回落默认值至少是用户见过的合法档。
 */
private fun normalizePhotoCarouselIntervalSec(raw: Int?): Int =
    if (raw != null && raw in AppPreferences.PHOTO_CAROUSEL_INTERVAL_SEC_OPTIONS) raw
    else AppPreferences.DEFAULT_PHOTO_CAROUSEL_INTERVAL_SEC
