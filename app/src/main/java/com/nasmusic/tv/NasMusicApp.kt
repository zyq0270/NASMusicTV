package com.nasmusic.tv

import android.app.Application
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.nasmusic.tv.backend.BackendRegistry
import com.nasmusic.tv.backend.SearchAggregator
import com.nasmusic.tv.backend.SourceVisibility
import com.nasmusic.tv.backend.download.DownloadGate
import com.nasmusic.tv.lyrics.LyricsCachePolicy
import com.nasmusic.tv.backend.local.LocalMusicRepository
import com.nasmusic.tv.backend.local.MusicScanner
import com.nasmusic.tv.backend.local.StorageMonitor
import com.nasmusic.tv.backend.local.db.LocalMusicDatabase
import com.nasmusic.tv.backend.network.HttpPlayabilityProbe
import com.nasmusic.tv.backend.network.JamendoService
import com.nasmusic.tv.backend.network.MetingApiService
import com.nasmusic.tv.backend.network.NetworkMusicManager
import com.nasmusic.tv.backend.network.NetworkSongId
import com.nasmusic.tv.backend.radio.RadioBrowserClient
import com.nasmusic.tv.backend.local.AlbumCoverResolver
import com.nasmusic.tv.backend.local.ArtistCoverResolver
import com.nasmusic.tv.backend.local.CoverUrlPersistentCache
import com.nasmusic.tv.backend.local.ItunesCoverSearcher
import com.nasmusic.tv.backend.network.lx.LxHostPool
import com.nasmusic.tv.backend.network.lx.LxPlayUrlEnhancer
import com.nasmusic.tv.backend.network.lx.LxProbeRunner
import com.nasmusic.tv.backend.network.lx.LxScriptRepo
import com.nasmusic.tv.backend.network.lx.LxSourceRegistry
import com.nasmusic.tv.backend.network.lx.LxUrlInspector
import com.nasmusic.tv.backend.network.lx.PlayUrlEnhancer
import com.nasmusic.tv.backend.network.baidu.BaiduCoverProvider
import com.nasmusic.tv.backend.network.baidu.BaiduFileIndexCache
import com.nasmusic.tv.backend.network.baidu.BaiduHttpDataSourceFactory
import com.nasmusic.tv.backend.network.baidu.BaiduLyricsProvider
import com.nasmusic.tv.backend.network.baidu.BaiduMvFileService
import com.nasmusic.tv.backend.network.baidu.BaiduNetdiskService
import com.nasmusic.tv.backend.network.baidu.BaiduOAuthClient
import com.nasmusic.tv.backend.network.baidu.BaiduPanApi
import com.nasmusic.tv.backend.network.baidu.BaiduStreamFactory
import com.nasmusic.tv.backend.playlist.PlaylistEnricher
import com.nasmusic.tv.backend.network.mv.BilibiliMvService
import com.nasmusic.tv.backend.network.mv.MvSearchManager
import com.nasmusic.tv.backend.network.mv.MvPersistentCache
import com.nasmusic.tv.backend.network.netease.NeteaseOpenApi
import com.nasmusic.tv.data.model.CloudDriveType
import com.nasmusic.tv.data.model.PlaylistSongRef
import com.nasmusic.tv.data.model.SongSourceIdentity
import com.nasmusic.tv.data.model.SongSourceKind
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.MusicSourceType
import com.nasmusic.tv.data.model.sourceType
import com.nasmusic.tv.data.prefs.AppPreferences
import com.nasmusic.tv.data.prefs.RoadmapPreferences
import com.nasmusic.tv.player.ModelDownloadManager
import com.nasmusic.tv.player.PlayerManager
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.util.LogStore
import com.nasmusic.tv.util.SongKeys
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import java.io.File

/**
 * Application 类 — 手动 DI 容器
 * 持有所有全局单例实例
 */
class NasMusicApp : Application(), ImageLoaderFactory {

    companion object {
        /**
         * 崩溃处理器是否已安装（进程级一次性）。
         *
         * ⚠️ 必须在 companion 里而不是实例字段：Robolectric 每个测试方法都会新建
         * Application，实例字段会让处理器一层层套娃（每个都包住上一个），
         * 2000+ 用例跑下来栈会越堆越深。
         */
        @Volatile
        private var crashLoggerInstalled = false

        /**
         * 读取系统当前 locale（不受 Application.updateConfiguration 影响）。
         *
         * Locale.getDefault() 在进程存活期间可被 Resources.updateConfiguration() 污染，
         * 不能作为"跟随系统"的判断依据。Resources.getSystem() 是系统级 Resources，
         * 其 configuration 总是反映真正的系统 locale。
         */
        fun getSystemLocale(): java.util.Locale {
            val sysConfig = android.content.res.Resources.getSystem().configuration
            return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                sysConfig.locales[0]
            } else {
                @Suppress("DEPRECATION")
                sysConfig.locale ?: java.util.Locale.getDefault()
            }
        }
    }

    lateinit var backendRegistry: BackendRegistry
        private set
    lateinit var appPreferences: AppPreferences
        private set
    lateinit var roadmapPreferences: RoadmapPreferences
        private set
    lateinit var playerManager: PlayerManager
    /** 短曲重解析应用级编排（手动/自动共用；无 UI 启动也生效）。 */
    lateinit var shortTrackCoordinator: com.nasmusic.tv.player.ShortTrackReplacementCoordinator
        private set
    lateinit var sourceIdentityProvider: (Song) -> SongSourceIdentity?
        internal set
    lateinit var networkMusicManager: NetworkMusicManager
        private set
    /** K歌背景扩展复用同一个免鉴权网易客户端（超时/UA/Referer 口径一致） */
    lateinit var neteaseOpenApi: com.nasmusic.tv.backend.network.netease.NeteaseOpenApi
        private set

    val externalPlaybackController: com.nasmusic.tv.player.ExternalPlaybackController by lazy {
        com.nasmusic.tv.player.ExternalPlaybackController(this)
    }
    val yearlyStatsRecorder: com.nasmusic.tv.data.stats.YearlyStatsRecorder by lazy {
        com.nasmusic.tv.data.stats.YearlyStatsRecorder(roadmapPreferences, applicationScope)
    }
    /**
     * Meting 服务实例（方案 §7.5 S2）：构造期按 `settings_meting_enabled` 决定是否注册，
     * 运行时开关切换由 `MainViewModel.setSourceEnabled` 调 `registerService` / `unregisterService`。
     * ⚠️ 注册/注销需要**同一个实例**，所以不能再写成 `mapOf(… MetingApiService(…))` 的临时对象。
     */
    lateinit var metingApiService: MetingApiService
        private set

    /** 【HTTP API】第 4 个 NetworkMusicService（三轮订正；与 Meting 各自独立注册；§9.1 多后端调度） */
    lateinit var httpApiService: com.nasmusic.tv.backend.network.httpapi.HttpApiMusicService
        private set

    // ─────────────── 洛雪（LX）取链（方案 §5）───────────────
    // 四个组件都是 internal：类型本身不对外暴露，只有 MainViewModel（同模块）用得到。
    /** 脚本级 / 平台级健康状态（§5.5） */
    internal lateinit var lxSourceRegistry: com.nasmusic.tv.backend.network.lx.LxSourceRegistry
    /** 脚本文本（filesDir）+ 元数据（DataStore）存取（§5.3） */
    internal lateinit var lxScriptRepo: com.nasmusic.tv.backend.network.lx.LxScriptRepo
    /** 运行中的 QuickJS 宿主持有者（§5.4.1.5：一个脚本一个 runtime） */
    internal lateinit var lxHostPool: com.nasmusic.tv.backend.network.lx.LxHostPool
    /** 插在 `MetingApiService.resolvePlayUrlDetailed()` 最前面的取链增强层（§5.4） */
    internal lateinit var lxPlayUrlEnhancer: com.nasmusic.tv.backend.network.lx.PlayUrlEnhancer
    /** 验证按钮的编排器（§5.4.1.5） */
    internal lateinit var lxProbeRunner: com.nasmusic.tv.backend.network.lx.LxProbeRunner
    /**
     * v2.35.0 多码率：单曲音质覆盖（两级模型的"单曲"层）。
     * 独立 DataStore 文件，500 条 LRU 上限（方案 §2.3.1）。
     */
    lateinit var qualityOverrides: com.nasmusic.tv.data.prefs.QualityOverrides
        private set
    lateinit var playlistEnricher: PlaylistEnricher
        private set

    // ---- F2-2 / L3：播放模式切换事件（通知栏按钮 / 系统媒体卡片 → UI 侧）----
    //
    // 取代原先的 `var playModeToggleHandler: (() -> Unit)?` 可变闭包字段。原实现的问题
    // **不在 GC**：闭包捕获的是 ViewModel 而非 Activity，不会形成 Activity 泄漏；问题在于
    // **订阅生命周期无法自动收敛**——onDestroy 里的清空被 `if (!isFinishing) return` 前置
    // 拦截，配置重建与「不保留活动」等场景下，Application 会长期持有上一个 Activity 的
    // ViewModel 闭包。改为 SharedFlow 后由订阅方的 CoroutineScope 决定生命周期，作用域
    // 取消即退订，无需手动解绑。
    //
    // ⚠️ 刻意**不设缓冲**（replay = 0、无 extraBufferCapacity）：事件只在存在活跃订阅者时
    // 投递，否则丢弃。若允许缓冲，用户在无 UI 时（后台播放 / Activity 已销毁）点通知按钮，
    // 事件会滞留到下次打开 App 才被消费，表现为「一进应用播放模式自己跳了一档」。丢弃与
    // 旧实现 `handler == null` 时静默无反应完全同义，不退化。
    // extraBufferCapacity = 1：0 缓冲时有订阅者时 tryEmit 必失败（投递需挂起），
    // 通知栏切换永远无效（CI 实测 + 独立 JVM 实验证实）。加 1 格缓冲后 tryEmit
    // 在有订阅者时必成功；replay 仍为 0，事件不会滞留给迟到的订阅者。
    private val _playModeToggleEvents = MutableSharedFlow<Unit>(replay = 0, extraBufferCapacity = 1)
    val playModeToggleEvents: SharedFlow<Unit> = _playModeToggleEvents.asSharedFlow()

    // ---- P1-2 修复（2026-09-16）：下载/自动下载的用户提示通道 ----
    //
    // 原 onNotify 回调只做了 AppLog.d（注释声称「由 MainViewModel 在 init 时注册」但从未注册），
    // 下载失败 / 存储不足 / 配额已满等提示用户完全看不到。
    // 现通过此 SharedFlow 广播，MainViewModel 收集后转发到 errorMessage（有 UI 消费方）。
    // replay = 1：下载失败常发生在 Activity 未就绪时（启动早期崩溃恢复触发），晚订阅也能收到。
    private val _downloadNotifyMessage = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 8)
    val downloadNotifyMessage: SharedFlow<String> = _downloadNotifyMessage.asSharedFlow()
    /** 活跃订阅者数（供测试与诊断；SubscriptionCount 是 SharedFlow 的内建保证） */
    val playModeToggleSubscriberCount = _playModeToggleEvents.subscriptionCount

    /**
     * 请求切换播放模式（通知栏 / 媒体卡片按钮 → UI 侧执行）。
     *
     * 真正的切换动作必须由 UI 侧完成：playMode 的真相在 `PlayerViewModel`（B-13：UI/设置
     * 状态，不归 PlayerManager），服务侧独立完成会与界面显示脱节。
     *
     * @return true 已投递给至少一个订阅者；false 当前无 UI 订阅（事件按设计丢弃）
     *
     * ⚠️ 不能直接用 tryEmit 返回值判断「有无订阅者」：无订阅者时 emit 立即完成
     * （值被丢弃）tryEmit 也返回 true。必须先查 subscriptionCount。
     */
    fun requestPlayModeToggle(): Boolean {
        if (_playModeToggleEvents.subscriptionCount.value == 0) return false
        return _playModeToggleEvents.tryEmit(Unit)
    }

    /** 智能电台 Manager（F2-3）：基于当前歌曲流派+歌手生成相似随机流 */
    lateinit var smartRadioManager: com.nasmusic.tv.backend.radio.SmartRadioManager
        private set
    lateinit var mvSearchManager: MvSearchManager
        private set

    /** 跨源搜索聚合器（含本地音乐源） */
    lateinit var searchAggregator: SearchAggregator
        private set

    /**
     * 音乐源可见性判定（方案 §3.1 · 唯一真相源）。
     *
     * ⛔ 只回答「用户开没开」，不回答「它能不能用」—— 后者是 `backendRegistry` /
     * `NetworkMusicManager.services` 的事，两者混在一起会让「NAS 未连接」被当成
     * 「NAS 被关掉」（于是用户明明开着的源整片消失）。
     *
     * 依赖注入形态：**每源一个同步 lambda**（而不是 `settings: () -> AppSettings`）——
     * `AppSettings` 只有 Flow、没有同步快照，构造期快照会让开关永远停在启动时的值。
     * 每个 lambda 在**调用时实时读**同步镜像 ⇒ 开关翻转后下一次判定立即生效。
     *
     * ⚠️ 构造必须早于 [searchAggregator]：聚合器在构造期就持有本对象。
     */
    val sourceVisibility: SourceVisibility by lazy {
        SourceVisibility(
            // ⚠️ 四个总开关统一走 `AppPreferences.isSourceEnabledSync(key)`：
            //   它按 **services map 的 key**（meting / nas / baidu / jamendo）分派到对应的
            //   `get*EnabledSync()` 镜像，语义与直接调 getter **完全一致**；
            //   ⛔ 但**不能**直接把 `MusicSourceType.name` 传进去
            //   （`NETWORK_MUSIC` ≠ `meting`、`BAIDU_PAN` ≠ `baidu`，方案 §3.1 已警示）。
            // NAS 源开关（v2.39.8）
            nasEnabled = { appPreferences.isSourceEnabledSync(AppPreferences.SOURCE_NAS) },
            // 本地音乐总开关：应用侧自持的运行期镜像（见 cachedLocalMusicEnabled）
            localEnabled = { cachedLocalMusicEnabled },
            // Meting（网络音乐）源开关
            metingEnabled = { appPreferences.isSourceEnabledSync(NetworkSongId.METING_SOURCE) },
            httpApiEnabled = { appPreferences.isSourceEnabledSync(NetworkSongId.HTTP_API_SOURCE) },
            // 百度网盘：启用 **且** 已登录（= CloudDriveConfig.isActive）
            baiduActive = { appPreferences.isSourceEnabledSync(AppPreferences.SOURCE_BAIDU) },
            // Jamendo 源开关（clientId 非空由 SourceVisibility 自己判）
            jamendoEnabled = { appPreferences.isSourceEnabledSync(AppPreferences.SOURCE_JAMENDO) },
            jamendoClientId = { appPreferences.getJamendoClientIdSync() },
        )
    }

    /**
     * 本地音乐总开关（`settings.localMusicEnabled`）的**运行期同步镜像**。
     *
     * 为什么需要它：[SourceVisibility] 的 `LOCAL` 判据必须是**同步**读（大量消费点在
     * 非挂起上下文，见方案 §3.1「为什么不用 suspend」），而 `AppSettings` 只有 Flow。
     *
     * ⛔ **不复用 `MainViewModel._localMusicEnabled`**：那是 ViewModel 私有的运行期镜像，
     * 而 `SourceVisibility` 在 Application 层构造（聚合器也要用），拿不到 VM。
     *
     * ⚠️ **唯一写入者是 `MainViewModel` 的本地开关观察者**（见
     * [setLocalMusicEnabledMirror]）：若这里另开一条 collector 写同一份值，两条
     * collector 对同一次 DataStore 发射的**处理顺序不保证** ⇒ 两个镜像会短暂分叉
     * （一个说「开」、一个说「关」）⇒ 派生流会按旧值算完且此后不再重算 ⇒ 本地歌
     * 永久消失。故：**单一写入者**。
     *
     * 初值 = **实际默认值 `true`**（`local_music_enabled` 缺键时为 true）：
     * ⚠️ 启动期的镜像可能还没收敛，若初值取「关」会让冷启动瞬间把本地曲库整片藏起来；
     * 取实际默认值则最坏只是「多显示一会儿」。
     */
    @Volatile
    private var cachedLocalMusicEnabled: Boolean = true

    /**
     * 同步本地音乐总开关的运行期镜像（由 `MainViewModel` 的本地开关观察者调用）。
     *
     * ⚠️ 必须在 VM 写自己的 `_localMusicEnabled` **之前**调用 ——
     * 保证「VM 镜像」与「应用镜像」在同一瞬间翻转（见 [cachedLocalMusicEnabled] 的说明）。
     */
    internal fun setLocalMusicEnabledMirror(enabled: Boolean) {
        cachedLocalMusicEnabled = enabled
    }

    /** 本地音乐仓库（索引持久化 + 增量扫描 + 索引搜索） */
    lateinit var localMusicRepository: LocalMusicRepository
        private set

    /** 存储设备监听器（USB / SD 卡插拔） */
    lateinit var storageMonitor: StorageMonitor
        private set

    /** 高质量人声分离模型下载管理器（HT-Demucs FT ONNX） */
    lateinit var modelDownloadManager: ModelDownloadManager
        private set

    // ---- 离线下载组件（需求 6/7/8/9/10）----
    /** 下载索引仓库（downloads.db） */
    lateinit var downloadRepository: com.nasmusic.tv.backend.download.DownloadRepository
        private set
    /** 存储空间守护 */
    lateinit var storageGuard: com.nasmusic.tv.backend.download.StorageGuard
        private set
    /** 下载编排器（串行队列 / 状态机 / 进度 / 重试） */
    lateinit var songDownloadManager: com.nasmusic.tv.backend.download.SongDownloadManager
        private set
    /** 播放时自动下载控制器 */
    lateinit var autoDownloadController: com.nasmusic.tv.backend.download.AutoDownloadController
        private set
    /**
     * v2.35.0 多码率：下载直链解析器（含 detailed lambda，带降级信号）。
     * 供 DownloadViewModel 的可用码率探测复用，保证探测与下载走同一实现。
     */
    lateinit var downloadResolver: com.nasmusic.tv.backend.download.StreamUrlResolver
        private set
    /** 导出到外接设备协调器 */
    lateinit var exportCoordinator: com.nasmusic.tv.backend.export.ExportCoordinator
        private set

    /** 懒构造 LyricsManager（供下载器歌词注入；与 MainViewModel 共用同一后端/网络上下文） */
    private val downloadLyricsManager: com.nasmusic.tv.lyrics.LyricsManager by lazy {
        com.nasmusic.tv.lyrics.LyricsManager(
            this,
            backendRegistry,
            networkMusicManager,
            // F-3：改 provider（读 @Volatile 镜像）——设置页改歌词源即时生效，且构造期零 IO
            kugouBaseUrlProvider = { appPreferences.lyrics.getLyricsKugouBaseUrlSync() },
            neteaseBaseUrlProvider = { appPreferences.lyrics.getLyricsNeteaseBaseUrlSync() }
        )
    }

    /**
     * 人脸检测结果库（`photo_face.db`，阶段 11）。
     *
     * ⚠️ `by lazy`：**不要在 onCreate 里初始化** —— 绝大多数用户不用「仅显示含人像」，
     * 没必要让每个启动都建第三个 Room 实例。首次「开始人脸检测」才真正打开。
     */
    val photoFaceDatabase: com.nasmusic.tv.backend.photo.db.PhotoFaceDatabase by lazy {
        com.nasmusic.tv.backend.photo.db.PhotoFaceDatabase.get(this)
    }

    /** NAS 曲库列表缓存（歌曲 + 专辑，Room；读取受 NAS 源开关门控） */
    val nasLibraryCache: com.nasmusic.tv.backend.nas.cache.NasLibraryCache by lazy {
        com.nasmusic.tv.backend.nas.cache.NasLibraryCache(this)
    }

    // ---- 百度网盘组件（懒构造，仅在用户开启百度源时实例化）----
    /** 百度专用 OkHttpClient（守护线程池 + 系统默认 TLS 校验；独立实例避免与全局播放 client 争抢连接池） */
    val baiduOkHttpClient: OkHttpClient by lazy { BaiduOAuthClient.buildClient() }
val baiduOAuthClient: BaiduOAuthClient by lazy { BaiduOAuthClient(this, baiduOkHttpClient, appPreferences) }
    val baiduPanApi: BaiduPanApi by lazy { BaiduPanApi(this, baiduOkHttpClient, baiduOAuthClient) }
    val baiduStreamFactory: BaiduStreamFactory by lazy { BaiduStreamFactory(baiduPanApi, baiduOAuthClient) }
    val baiduFileIndexCache: BaiduFileIndexCache by lazy { BaiduFileIndexCache(this) }
    val baiduLyricsProvider: BaiduLyricsProvider by lazy { BaiduLyricsProvider(baiduPanApi, baiduOkHttpClient, baiduOAuthClient) }
    val baiduCoverProvider: BaiduCoverProvider by lazy {
        BaiduCoverProvider(baiduPanApi, baiduOkHttpClient, baiduOAuthClient)
    }
    val albumCoverResolver: AlbumCoverResolver by lazy {
        AlbumCoverResolver(baiduCoverProvider, baiduOkHttpClient, { title, artist ->
            networkMusicManager.searchCoverUrl(title, artist)
        }, baiduFileIndexCache)
    }
    /**
     * 艺术家头像解析器。
     *
     * 优先级链（与已上线的实现一致，网易云优先）：
     *   1. 网易云艺人头像（→ 酷狗 → iTunes）
     *   2. NAS 音乐后台直取艺人头像（Jellyfin Primary / Subsonic `getArtistInfo2.largeImageUrl`）
     *   3. 现有兜底封面（该艺人第一首有封面的歌）
     *
     * NAS 级用 lambda 注入而非持有 BackendRegistry：后端未连接时 `getAdapter()` 为 null，
     * 自动落到下一级；解析器本身也就不必感知后端生命周期。
     */
    val artistCoverResolver: ArtistCoverResolver by lazy {
        ArtistCoverResolver(
            client = baiduOkHttpClient,
            portraitLookup = { artistId, artistName ->
                backendRegistry.getAdapter()?.getArtistPortraitUrl(artistId, artistName)
            }
        )
    }
    /** 专辑/艺术家封面 URL 持久缓存（JSON 文件，跨会话复用，避免重复网络搜索） */
    val coverUrlPersistentCache: CoverUrlPersistentCache by lazy { CoverUrlPersistentCache(this) }
    val itunesCoverSearcher: ItunesCoverSearcher by lazy { ItunesCoverSearcher(baiduOkHttpClient) }
    val baiduNetdiskService: BaiduNetdiskService by lazy {
        BaiduNetdiskService(
            oauth = baiduOAuthClient,
            api = baiduPanApi,
            streamFactory = baiduStreamFactory,
            lyricsProvider = baiduLyricsProvider,
            coverProvider = baiduCoverProvider,
            indexCache = baiduFileIndexCache,
            prefs = appPreferences,
            networkCoverSearch = { title, artist -> networkMusicManager.searchCoverUrl(title, artist) },
            itunesCoverSearch = { title, artist -> itunesCoverSearcher.searchTrack(title, artist) }
        )
    }
    val baiduMvFileService: BaiduMvFileService by lazy {
        BaiduMvFileService(
            api = baiduPanApi,
            streamFactory = baiduStreamFactory,
            indexCache = baiduFileIndexCache,
            prefs = appPreferences
        )
    }

    // ---- 电台 & Jamendo（纯公共 API，不自建后台）----
    /** radio-browser 电台客户端 */
    val radioBrowserClient: RadioBrowserClient by lazy {
        RadioBrowserClient()
    }
    /** Jamendo（CC 独立音乐）服务：clientId 由设置页配置，未配置时 registerService 跳过 */
    val jamendoService: JamendoService by lazy {
        JamendoService(
            clientIdProvider = { appPreferences.network.getJamendoClientIdSync() }
        )
    }

    /**
     * 应用级协程作用域，用于 onDestroy 等生命周期之后的异步操作
     * 使用 SupervisorJob 确保子协程失败不会取消其他子协程
     *
     * ⛔ **必须带 [CoroutineExceptionHandler]**：`SupervisorJob` 的子协程被当作 root coroutine，
     * 失败时走 `handleCoroutineException`；context 里没有 handler 就会落到
     * `Thread.defaultUncaughtExceptionHandler` —— 真机上表现为崩溃或被静默吞掉（既不崩溃也不留痕），
     * 而本作用域里跑的正是崩溃恢复、存储轮询这类**不该让应用出事**的后台工作。
     *
     * ⚠️ 这不只是健壮性。**它同时是 `PhotoWallControllerTest > empty pool never starts a swap
     * and never crashes` 那条既有红的根因修复**（2026-10-12 定位）：
     * 单测用 `@Config(application = NasMusicApp::class)` 让 Robolectric 真跑 onCreate，
     * 其中 `:500` 的 `recoverAfterCrash()`（**唯一没包 try/catch 的一处**，`:517` 包了）会在
     * `Dispatchers.IO` 上发起 Room 查询；Robolectric 每个测试方法换一个 SQLite 连接池，
     * 该查询落到已拆掉的连接上抛 `IllegalStateException: Illegal connection pointer`。
     * 经本作用域 → 全局收集器 → 被**下一个**进入 `runTest` 的类接盘 ⇒
     * `UncaughtExceptionsBeforeTest` 落在 `PhotoWallControllerTest.kt:166`（全树 runTest 最密集，最容易接盘）。
     *
     * 有了 handler，`handleCoroutineException` 命中它后**不再**回落到 platform handlers，
     * 异常因而不会变成 unhandled —— 测试那条红随之消失，而根因（后台恢复失败）仍被 AppLog 留痕。
     */
    /**
     * 安装未捕获异常记录器（进程级一次性，委托原处理器）。
     *
     * 电视上没有 adb，闪退后唯一的现场就是这条记录 —— 所以走
     * [LogStore.appendBlocking]（同步写）而不是异步队列：进程马上就要终止，
     * 入队的任务等不到执行。写完后**必须**把异常交还给原处理器，
     * 保持系统默认的崩溃行为（⛔ 不要在这里吞掉异常）。
     */
    private fun installCrashLogger() {
        if (crashLoggerInstalled) return
        crashLoggerInstalled = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                LogStore.appendBlocking(
                    LogStore.LEVEL_ERROR,
                    "CRASH",
                    "未捕获异常（线程 ${thread.name}）",
                    throwable,
                )
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    /**
     * **全局音质档位**（带**设备能力收敛** + 一次性告知）。
     *
     * ⛔ 2026-11-11 电视崩溃修正：部分老电视的厂商 OMX **一 configure FLAC 解码器就崩**
     *（框架 `ACodec.cpp` 的 `CHECK_EQ` 断言 ⇒ 整进程 `SIGABRT`）
     * ⇒ 「无损」档在这台机器上必须退到 320kbps。
     *
     * ⚠️ 降级是**静默**的（不报错、不跳过）⇒ 用户只会看到「音质怎么变差了」。
     * ⇒ 这里补一次**一次性提示**（只在「用户确实选了无损 + 本机放不了」时弹）。
     */
    private fun clampedQualityTier(): Int {
        val requested = appPreferences.getQualityTierSync()
        val clamped = com.nasmusic.tv.backend.network.QualityTiers.clampForDevice(requested)
        com.nasmusic.tv.util.FlacQualityNotice.showIfDowngraded(this, requested, clamped)
        return clamped
    }

    val applicationScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, t ->
            AppLog.e("NasMusicApp", "applicationScope 未捕获异常（后台任务失败，不应影响应用）", t)
        }
    )

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    override fun onCreate() {
        super.onCreate()
        // v2.39.4：运行日志落盘（设置页「日志」tab）+ 崩溃留痕。
        // ⚠️ 必须在其他初始化之前：越早装好，越能接住启动期的闪退。
        LogStore.init(filesDir)
        installCrashLogger()
        // SDK 22 老电视系统 CA 库缺 44 张现代公共根（ISRG/GTS/Amazon/ZeroSSL…），
        // 必须在任何 OkHttpClient 构造前装好「系统 CA + 内嵌根包」并集信任管理器。
        com.nasmusic.tv.util.LegacyTlsTrust.install(applicationContext)
        appPreferences = AppPreferences.getInstance(this)
        roadmapPreferences = RoadmapPreferences.getInstance(this)
        // v2.35.0 多码率：单曲覆盖存储（须在 networkMusicManager 构造前初始化，供 provider 闭包使用）
        qualityOverrides = com.nasmusic.tv.data.prefs.QualityOverrides(this)
        // R-7（第三类）：启动 provider 键内存镜像收集（DataStore Flow → @Volatile）
        appPreferences.startProviderMirrors(applicationScope)
        // 缓存/下载开关的进程级快照：供同步读方（ImageLoader / LyricsPersistentCache / 歌曲行）使用。
        // ⚠️ cacheCover 变化时重建 ImageLoader —— Coil 的 diskCache 不能逐请求开关。
        applicationScope.launch {
            appPreferences.appSettings.collect { s ->
                LyricsCachePolicy.enabled = s.cacheLyrics
                DownloadGate.enabled = s.downloadEnabled
                if (coverDiskCacheEnabled != s.cacheCover) {
                    coverDiskCacheEnabled = s.cacheCover
                    // G5-03：Coil.setImageLoader 不会关闭旧 loader —— 旧 DiskCache 的
                    // journal 句柄、OkHttp 线程池/连接池与内存缓存都会泄漏，
                    // 同一 image_cache 目录还会短暂出现两个 DiskCache。
                    val previous = runCatching { coil.Coil.imageLoader(this@NasMusicApp) }.getOrNull()
                    Coil.setImageLoader(buildImageLoader(s.cacheCover))
                    runCatching { previous?.shutdown() }
                }
            }
        }
        // R-7（第一类）：语言镜像一次性迁移（老版本 DataStore 已有语言值，镜像为空时补写）
        appPreferences.migrateLanguageMirrorIfNeeded()
        // 启动时应用语言设置（读 SharedPreferences 镜像，零 IO）
        applyLocale(appPreferences.getLanguageSync())
        // 传入 applicationContext（Application 级，不泄漏）：供需要持久化设备标识的
        // 后端适配器使用（如飞牛音乐的 deviceId）。
        backendRegistry = BackendRegistry(applicationContext)
        playerManager = PlayerManager(this)
        sourceIdentityProvider = { song ->
            PlaylistSongRef.decodeFromSong(song)?.source
                ?: SongKeys.bindSource(song)
                ?: if (
                    song.networkSource == "weather" ||
                    song.sourceType != MusicSourceType.NAS ||
                    song.id.startsWith("imported_")
                ) {
                    null
                } else {
                    backendRegistry.getActiveConnection()?.let { (adapter, config) ->
                        SongSourceIdentity(
                            kind = SongSourceKind.NAS,
                            nativeId = when {
                                song.id.startsWith("nasf_") -> song.id.removePrefix("nasf_")
                                song.id.startsWith("nas_") -> song.id.removePrefix("nas_")
                                else -> song.id
                            },
                            backendType = adapter.backendType,
                            serverId = config.id,
                        )
                    }
                }
        }
        playerManager.sourceIdentityProvider = sourceIdentityProvider
        // F2-3：智能电台（打分纯函数在 RadioSongScorer，播放次数作偏好信号）
        smartRadioManager = com.nasmusic.tv.backend.radio.SmartRadioManager(
            backendRegistry = backendRegistry,
            scope = applicationScope,
            playCountsProvider = { appPreferences.history.playCounts.firstOrNull() ?: emptyMap() },
            // F2-3 多源化：Meting 歌单采样（networkMusicManager 227 行才初始化，用延迟 lambda）
            networkPlaylistProvider = { pid -> networkMusicManager.getPlaylist(pid) },
            networkPlaylistIds = listOf(
                "3778678", "3779629", "19723756", "3136952023",
                "60198", "377165088", "2211745987", "2884035"
            ),
            // F2-3 多源化：本地歌曲（localMusicRepository 254 行才初始化，延迟 lambda）
            localSongsProvider = { localMusicRepository.loadFromCache() },
            // ⭐ NAS 音乐源总开关的**实时读法**（方案 §3.2.4 / §3.2.1 第 19 项）。
            // 与 SearchAggregator 的 nasMusicEnabled 同形：构造期注入 lambda、调用时实时读
            // ⇒ 开关翻转后下一次生成批次立即生效（关 NAS ⇒ 电台完全不发 NAS 请求）。
            nasMusicEnabled = { appPreferences.getNasMusicEnabledSync() },
            // 本地 / Meting 同理：采集侧短路，关源后不再读本地库、不再请求 Meting 歌单
            localMusicEnabled = { cachedLocalMusicEnabled },
            metingEnabled = { appPreferences.isSourceEnabledSync(NetworkSongId.METING_SOURCE) }
        )
        // 模型下载管理器（HT-Demucs FT ONNX，与 APK 分离，设置页下载）
        modelDownloadManager = ModelDownloadManager(this) { appPreferences.getModelDownloadUrlSync() }
        playerManager.setModelDownloadManager(modelDownloadManager)
        // 网络音乐管理器：注册所有网络源，默认源与 Meting 端点均由 AppSettings 动态提供
        //
        // ⚠️ 启动期的源开关**必须直接读 DataStore**，不能用 `get*EnabledSync()` 镜像：
        //    `startProviderMirrors(...)`（上方 454 行）在 applicationScope 上异步收集，
        //    与本方法并发执行 —— 此刻镜像可能仍是编译期默认值，
        //    会把用户已关掉的源错误地注册回来（症状：关了还在搜索里出现）。
        // v2.39.23：三条 Flow 合并成一次 readBootSnapshot() ⇒ 主线程只等一次 DataStore 读，
        // 不再是三次串行 runBlocking。注册语义不变（仍同步），需要异步注册是架构级改动。
        // G5-02：读设置失败不能阻断启动（否则 preferences_pb 损坏即崩溃循环）。
        // DataStore 侧已配 ReplaceFileCorruptionHandler 自愈；这里兜住其它 IO 异常，
        // 退化为默认设置启动（用户重新连接/设置即可，不会丢应用数据）。
        val boot = try {
            runBlocking { appPreferences.readBootSnapshot() }
        } catch (e: Exception) {
            AppLog.e("NasMusicApp", "readBootSnapshot failed, fall back to defaults", e)
            com.nasmusic.tv.data.prefs.AppPreferences.BootSnapshot(
                settings = com.nasmusic.tv.data.model.AppSettings(),
                jamendoClientId = "",
                baiduActive = false
            )
        }
        val bootSettings = boot.settings
        // 缓存开关的启动期播种：ImageLoader / LyricsPersistentCache 可能在任何设置页打开前
        // 就被首帧使用，不能等设置收集器异步跑第一轮。
        LyricsCachePolicy.enabled = bootSettings.cacheLyrics
        DownloadGate.enabled = bootSettings.downloadEnabled
        coverDiskCacheEnabled = bootSettings.cacheCover
        val bootJamendoClientId = boot.jamendoClientId
        // 本地音乐总开关的运行期同步镜像（SourceVisibility 的 LOCAL 判据用）：
        // 启动期**直接读 DataStore** 播种（同上，镜像此刻可能还是编译期默认值）。
        // ⚠️ 运行期的写入者是 MainViewModel 的本地开关观察者（单一写入者，见 cachedLocalMusicEnabled）。
        cachedLocalMusicEnabled = bootSettings.localMusicEnabled
        // 主题 E / L3：网络源开关镜像播种（与上同因：SourceVisibility 的 lambda 同步读
        // `isSourceEnabledSync`，而 collector 首轮发射可能晚于首帧可见性判定）。
        // ⛔ 只写 AppPreferences 的两个 @Volatile 镜像，不碰 DataStore；仅此一处调用。
        appPreferences.seedNetworkSwitchCache(
            metingEnabled = bootSettings.metingEnabled,
            httpApiEnabled = bootSettings.httpApiEnabled,
        )
        // ─────────────── 洛雪（LX）取链（方案 §5）───────────────
        // 增强层**始终挂上**、靠「可用脚本列表为空」表达未启用：MetingApiService 只构造一次，
        // 运行时开关不可能重建它（§7.7 第 6 条：洛雪不是 service，切它不触发任何注销）。
        lxSourceRegistry = LxSourceRegistry()
        lxScriptRepo = LxScriptRepo(appPreferences, File(filesDir, "lx_sources"))
        lxHostPool = LxHostPool(
            repo = lxScriptRepo,
            // 与脚本下载 / 探测共用同一个连接池；脚本侧要跑十几秒的长请求，超时单独给
            httpClient = com.nasmusic.tv.util.LegacyTlsTrust.newBuilder()
                .dispatcher(BackendRegistry.sharedDispatcher)
                .connectionPool(BackendRegistry.sharedConnectionPool)
                .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                .followRedirects(true)
                .build(),
            bootScriptProvider = {
                assets.open("lx/boot.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
            },
        )
        val httpPlayabilityProbe = HttpPlayabilityProbe()
        lxPlayUrlEnhancer = com.nasmusic.tv.backend.network.lx.LxPlayUrlEnhancer(
            registry = lxSourceRegistry,
            // ⚠️ 每次取链都读一次快照：脚本刷新 / 启停后无需重建 MetingApiService
            slots = { lxHostPool.currentSlots },
            probe = httpPlayabilityProbe,
            fallbackPlatform = { appPreferences.network.getMusicSourceSync() },
        )
        lxProbeRunner = com.nasmusic.tv.backend.network.lx.LxProbeRunner(
            registry = lxSourceRegistry,
            inspector = com.nasmusic.tv.backend.network.lx.LxUrlInspector(),
            hostProvider = { id -> lxHostPool.hostFor(id) },
        )
        // 启动期只在开关打开时加载脚本（`load()` 会建 QuickJS runtime 并执行正文，是重活）
        if (bootSettings.lxEnabled) {
            applicationScope.launch { refreshLxRuntime() }
        }
        // 三轮订正：【HTTP API】第 4 个 NetworkMusicService（GD 为首个后端；§9.1 起服务内部
        // 多后端串行回退：GD / 煎饼搜 / 小白 / TuneHub，默认后端 + 健康排序）
        httpApiService = com.nasmusic.tv.backend.network.httpapi.HttpApiMusicService(
            platformProvider = { appPreferences.network.getMusicSourceSync() },
            defaultBackendProvider = { appPreferences.getHttpApiDefaultBackendSync() },
        )
        metingApiService = MetingApiService(
            baseUrlProvider = { appPreferences.network.getMetingApiBaseUrlSync() },
            serverProvider = { appPreferences.network.getMusicSourceSync() },
            // F2-6：音质档位（AUTO=0 不传 br；显式档位走降级链）
            // ⛔ 2026-11-11 电视崩溃修正：本机放不了 FLAC ⇒ 无损档自动退到 320kbps（并一次性告知）
            qualityTierProvider = { clampedQualityTier() },
            // 艺人全量方案 Q2：网易免鉴权优先。基址复用歌词那个设置项（不新增设置项）
            netease = com.nasmusic.tv.backend.network.netease.NeteaseOpenApi(
                baseUrlProvider = { appPreferences.lyrics.getLyricsNeteaseBaseUrlSync() }
            ).also { neteaseOpenApi = it },
            // 艺人全量方案 §3.8 第 1 步（Q4）：判据做实——跟一跳拿最终 Content-Type
            probe = httpPlayabilityProbe,
            // 洛雪增强（§5.4）：命中即返回，未启用/全档失败时逐字符退回原 302 链路
            enhancer = lxPlayUrlEnhancer,
        )
        // ⛔ 不要「先全注册再注销」：中间会有一瞬所有源都在（方案 §7.7 第 4 条）
        val bootServices = buildMap {
            if (bootSettings.metingEnabled) put(NetworkSongId.METING_SOURCE, metingApiService)
            // 三轮订正：【HTTP API】与 Meting 各自独立注册（2026-12-09 更名，方案 §9.7）
            if (bootSettings.httpApiEnabled) put(NetworkSongId.HTTP_API_SOURCE, httpApiService)
        }
        networkMusicManager = NetworkMusicManager(
            services = bootServices,
            // 三轮订正：同一个 enhancer 同时注入 manager（跨源 fallback ②）与 MetingApiService（取链增强）
            enhancer = lxPlayUrlEnhancer,
            defaultSourceProvider = { appPreferences.network.getDefaultNetworkSourceSync() },
            // v2.35.0 多码率：全局默认档位 + 单曲覆盖（两级模型，方案 §2.3）
            // ⛔ 2026-11-11 电视崩溃修正：本机放不了 FLAC ⇒ 无损档自动退到 320kbps（并一次性告知）
            qualityTierProvider = { clampedQualityTier() },
            songQualityOverrideProvider = { src, id ->
                qualityOverrides.tierOf(src, id)?.let {
                    com.nasmusic.tv.backend.network.QualityTiers.clampForDevice(it)
                }
            }
        )
        // v2.35.0 多码率（修 G5）：档位变化 → 清空播放直链缓存，避免切档后仍命中旧档直链
        appPreferences.setOnQualityTierChanged { networkMusicManager.clearPlayUrlCache() }
        // 终审 B3：换平台 / 换 Meting 端点同样要清——缓存 key 不认识这两维，旧 DEAD 会套到另一首歌上
        appPreferences.setOnPlayUrlCacheInvalidated { networkMusicManager.clearPlayUrlCache() }
        // 百度网盘：仅在总开关开启且已登录时注册（运行时切换开关时动态注册/注销）
        // 与其余开关共用同一次 readBootSnapshot()，不再单独 runBlocking 读 DataStore。
        if (boot.baiduActive) {
            networkMusicManager.registerService(baiduNetdiskService)
        }
        // Jamendo：开关 **且** 已配置 client_id 才注册（方案 §7.5：生效 = 两条件）
        if (bootSettings.jamendoEnabled && bootJamendoClientId.isNotBlank()) {
            networkMusicManager.registerService(jamendoService)
        }
        // 默认源自愈（§7.6 第 2 条）：持久化值可能指向已关闭/已删除的源。
        // 异步执行——启动路径不该为一次设置修复多等一轮 IO。
        applicationScope.launch { repairDefaultNetworkSource() }

        // 短曲重解析：应用级 coordinator 必须先于首个短曲回调完成注入（v2.39.42）
        shortTrackCoordinator = com.nasmusic.tv.player.ShortTrackReplacementCoordinator(this, applicationScope)
        playerManager.onShortTrackDetected = { song, index, actualMs, token ->
            shortTrackCoordinator.onShortTrackDetected(song, index, actualMs, token)
        }
        // 短曲重解析：各层候选逐条实测真实时长，仍是试听版的丢弃后继续下一个候选
        // 单次超时覆盖为 ≤3s（默认 5s 会让 3 次探测就吃满 20s 预算，见 BaiduFilenameIdentity.PROBE_TIMEOUT_MS）
        networkMusicManager.streamDurationProbe = { s, u ->
            playerManager.probeDuration(
                s, u, com.nasmusic.tv.backend.network.BaiduFilenameIdentity.PROBE_TIMEOUT_MS
            )
        }
        applicationScope.launch {
            appPreferences.appSettings
                .map { it.autoReplaceShortTrack to it.extendedReloadScope }
                .distinctUntilChanged()
                .collect { (autoReplace, extendedScope) ->
                    playerManager.autoReplaceShortTrack = autoReplace
                    shortTrackCoordinator.extendedScopeEnabled = extendedScope
                }
        }

        // 歌单导入补全器：依赖 backendRegistry + networkMusicManager + appPreferences
        // 放在各后端注册完成后，供 PlayerViewModel / MainViewModel 播放时同步补全 stub
        playlistEnricher = PlaylistEnricher(
            backendRegistry = backendRegistry,
            networkMusicManager = networkMusicManager,
            prefs = appPreferences,
            // 2026-12-25 所有者裁决：补全优先级 NAS → 百度网盘 → 网络音乐（Meting/LX/Jamendo）。
            // 仅在百度源已启用且已注册时查询；百度搜索内部已含本地索引 + search API 合并。
            baiduSearch = { keyword ->
                if (appPreferences.isSourceEnabledSync(AppPreferences.SOURCE_BAIDU) &&
                    networkMusicManager.isServiceRegistered(AppPreferences.SOURCE_BAIDU)
                ) {
                    baiduNetdiskService.search(keyword)
                } else {
                    emptyList()
                }
            },
        )

        // MV（音乐视频）搜索管理器：Bilibili 在线 + 百度本地 MV（百度优先）
        val mvServices = listOf(
            baiduMvFileService,    // 本地 MV 优先（仅对百度歌曲生效，非百度歌曲返回 null）
            BilibiliMvService(
                baseUrlProvider = { appPreferences.network.getMvApiBaseUrlSync() }
            )
        )
        mvSearchManager = MvSearchManager(
            services = mvServices,
            persistentCache = MvPersistentCache(this)
        )

        // 本地音乐组件：索引仓库 + USB 插拔监听
        val localMusicDao = LocalMusicDatabase.get(this).localMusicDao()
        localMusicRepository = LocalMusicRepository(this, localMusicDao, MusicScanner(this))
        storageMonitor = StorageMonitor(this)
        storageMonitor.startListening()

        // 离线下载组件（需求 6/7/8/9/10）
        downloadRepository = com.nasmusic.tv.backend.download.DownloadRepository(this)
        val downloadDao = downloadRepository.getDao()

        // §10.411：全应用唯一的下载根决策。四个注入点（曲库扫描 / 空间守护 / 落盘路径 /
        // 崩溃恢复）共用同一对 provider；设置改动经 AppPreferences 的 @Volatile 镜像即时生效，
        // 不需要重建组件。⛔ 不要再在下面任何一处写死 getExternalFilesDir。
        val downloadRootProvider: () -> java.io.File = {
            com.nasmusic.tv.backend.download.DownloadRootResolver.currentRoot(
                this, appPreferences.getDownloadLocationSync()
            )
        }
        val downloadRootsProvider: () -> List<java.io.File> = {
            com.nasmusic.tv.backend.download.DownloadRootResolver.scanRoots(
                this, appPreferences.getDownloadLocationSync()
            )
        }

        // 让本地曲库合并下载目录（扫描短路 MMR）与删除判定分支用
        localMusicRepository.attachDownloadSource(
            downloadDao,
            downloadRootsProvider = downloadRootsProvider
        )
        storageGuard = com.nasmusic.tv.backend.download.StorageGuard(
            this,
            // cache-inventory-exempt: 下载根已计入 CacheInventory 的 dir="" 条目
            rootProvider = downloadRootProvider
        )
        val downloadResolver = com.nasmusic.tv.backend.download.StreamUrlResolver(
            adapter = { backendRegistry.getAdapter() },
            network = { song -> networkMusicManager.resolvePlayUrl(song) },
            baidu = { song -> networkMusicManager.resolvePlayUrl(song) },
            // v2.35.0 多码率：带降级信号的解析（下载链路据此决定文件名后缀与落库档位）
            networkDetailed = { song, q -> networkMusicManager.resolvePlayUrlDetailed(song, q) }
        )
        this.downloadResolver = downloadResolver
        val pathBuilder = com.nasmusic.tv.backend.download.DownloadPathBuilder(downloadRootProvider)
        val coverWriter = com.nasmusic.tv.backend.download.CoverFileWriter(
            baiduOkHttpClient,
            networkMusicManager,
            itunesCoverSearcher,
            artistCoverResolver
        )
        songDownloadManager = com.nasmusic.tv.backend.download.SongDownloadManager(
            context = this,
            scope = applicationScope,
            repo = downloadRepository,
            storage = storageGuard,
            paths = pathBuilder,
            rootProvider = downloadRootProvider,
            allRootsProvider = downloadRootsProvider,
            resolver = downloadResolver,
            tagWriter = com.nasmusic.tv.backend.download.MediaTagWriter,
            coverWriter = coverWriter,
            lyricsProvider = { song ->
                val lyr = downloadLyricsManager.getLyrics(song)
                if (lyr != null) com.nasmusic.tv.lyrics.LrcParser.toLrcText(lyr) else null
            },
            settings = {
                // P3：单次快照，避免 4 次 first() 读到不一致的设置状态
                val snap = appPreferences.appSettings.first()
                com.nasmusic.tv.backend.download.model.DownloadSettings(
                    downloadEnabled = snap.downloadEnabled,
                    autoDownloadOnPlay = snap.autoDownloadOnPlay,
                    autoDownloadLimit = snap.autoDownloadLimit,
                    downloadLocation = snap.downloadLocation
                )
            },
            onNotify = { msg ->
                // P1-2 修复（2026-09-16）：接入 downloadNotifyMessage → MainViewModel.showError → UI。
                // 原实现只有 AppLog.d（宣称的 MainViewModel 注册从未发生），提示不可见。
                com.nasmusic.tv.util.AppLog.d("NasMusicApp", "download notify: $msg")
                _downloadNotifyMessage.tryEmit(msg)
            },
            onCompleted = { entity ->
                // §7.5.5 即时入库：把下载完成的实体构建为 ScannedSong 插入 local_songs，
                // 之后刷新 _localSongs（由 MainViewModel 监听 observeCompleted 自行处理，
                // 这里只负责落库，保证 storageType="DOWNLOAD" 且 MusicSourceType.DOWNLOAD 徽章可命中）
                runCatching {
                    val mediaStoreId = com.nasmusic.tv.util.HashUtils.stablePathHash64(entity.audioPath ?: entity.songKey)
                    val scanned = com.nasmusic.tv.backend.local.ScannedSong(
                        mediaStoreId = mediaStoreId,
                        title = entity.title,
                        artist = entity.artist,
                        album = entity.album,
                        // P2-3 修复（2026-09-16）：原为 albumId = mediaStoreId（路径哈希），
                        // 会让 toSong 生成 content://media/.../albumart/<哈希> 这种必 404 的封面 URI；
                        // 置 0 → coverUrl 返回 null → 走本地内嵌封面提取链路（下载时已内嵌）。
                        albumId = 0L,
                        duration = entity.durationMs,
                        size = entity.fileSize,
                        dateAdded = entity.completedAt ?: System.currentTimeMillis(),
                        mimeType = when (entity.containerExt.lowercase()) {
                            "mp3" -> "audio/mpeg"
                            "flac" -> "audio/flac"
                            "m4a" -> "audio/mp4"
                            "aac" -> "audio/aac"
                            "ogg" -> "audio/ogg"
                            "opus" -> "audio/opus"
                            "wav" -> "audio/wav"
                            else -> "audio/*"
                        },
                        contentUri = android.net.Uri.fromFile(java.io.File(entity.audioPath ?: return@runCatching)),
                        volumeName = "local_download",
                        storageType = com.nasmusic.tv.data.model.StorageType.DOWNLOAD
                    )
                    localMusicRepository.upsertDownloaded(scanned)
                }.onFailure {
                    com.nasmusic.tv.util.AppLog.w("NasMusicApp", "onCompleted upsert failed: ${it.message}", it)
                }
            },
            onReverted = { entity ->
                // M1：取消落在 onCompleted 之后时，撤掉刚写入的 local_songs 条目，
                // 避免「清空下载」后本地曲库残留指向已删文件的幽灵歌曲。
                val audioPath = entity.audioPath
                if (!audioPath.isNullOrBlank()) {
                    runCatching {
                        localMusicRepository.removeByPaths(
                            listOf(android.net.Uri.fromFile(java.io.File(audioPath)).toString())
                        )
                    }.onFailure {
                        com.nasmusic.tv.util.AppLog.w("NasMusicApp", "onReverted remove failed: ${it.message}", it)
                    }
                }
            }
        )
autoDownloadController = com.nasmusic.tv.backend.download.AutoDownloadController(
            context = this,
            settings = {
                // P3：单次快照，避免 4 次 first() 读到不一致的设置状态
                val snap = appPreferences.appSettings.first()
                com.nasmusic.tv.backend.download.model.DownloadSettings(
                    downloadEnabled = snap.downloadEnabled,
                    autoDownloadOnPlay = snap.autoDownloadOnPlay,
                    autoDownloadLimit = snap.autoDownloadLimit,
                    downloadLocation = snap.downloadLocation
                )
            },
            repo = downloadRepository,
            storage = storageGuard,
            resolver = downloadResolver,
            manager = songDownloadManager,
            notify = { msg ->
                // P1-2 修复：同 SongDownloadManager.onNotify，转发到 downloadNotifyMessage
                com.nasmusic.tv.util.AppLog.d("NasMusicApp", "auto-dl: $msg")
                _downloadNotifyMessage.tryEmit(msg)
            },
            scope = applicationScope,
            // v2.35.0 多码率：自动下载统一用全局默认档位，不消费单曲覆盖（方案 §2.3.2）
            // ⛔ 2026-11-11 电视崩溃修正：本机放不了 FLAC ⇒ 不要下载 FLAC（下了也播不了，还占空间）
            qualityTierProvider = { com.nasmusic.tv.backend.network.QualityTiers.clampForDevice(appPreferences.getQualityTierSync()) }
        )
        exportCoordinator = com.nasmusic.tv.backend.export.ExportCoordinator(
            context = this,
            appPreferences = appPreferences,
            downloadRepository = downloadRepository,
            downloadPathBuilder = pathBuilder,
            // F-4：注入应用级 scope，删除组件私有 scope（单例场景语义不变）
            externalScope = applicationScope,
            // M11：导出完成后按目标设备路径重建曲库索引，否则新导出的歌要拔插一次才可见
            usbIndexRefresh = { path -> localMusicRepository.scanUsbDevice(path) }
        )

        // 存储守护启动 + 崩溃恢复 + MediaTagWriter 全局配置
        com.nasmusic.tv.backend.download.MediaTagWriter.configure()
        storageGuard.start(applicationScope)
        applicationScope.launch { songDownloadManager.recoverAfterCrash() }

        // 跨源搜索聚合器（注入本地音乐源，检测 TV 设备以启用拼音搜索）
        val isTVDevice = packageManager.hasSystemFeature("android.software.leanback") ||
                packageManager.hasSystemFeature("android.hardware.type.television")
        searchAggregator = SearchAggregator(
            backendRegistry = backendRegistry,
            networkMusicManager = networkMusicManager,
            baiduService = baiduNetdiskService,
            jamendoService = jamendoService,
            localMusicRepository = localMusicRepository,
            isTVDevice = isTVDevice,
            // M7（§5.2）：suspend provider，与同文件 appSettings.first() 既有写法一致
            localMusicEnabled = { appPreferences.appSettings.first().localMusicEnabled },
            // v2.39.8：NAS 源开关同样实时读（不传构造期快照）
            nasMusicEnabled = { appPreferences.appSettings.first().nasMusicEnabled },
            // 三轮订正：网络源过滤的两个开关快照（与 SourceVisibility 同一口径）
            metingEnabledSnapshot = { appPreferences.isSourceEnabledSync(NetworkSongId.METING_SOURCE) },
            httpApiEnabledSnapshot = { appPreferences.isSourceEnabledSync(NetworkSongId.HTTP_API_SOURCE) },
            // P1a（方案 §3.3 G2）：注入可见性判定器 —— 聚合器的百度 / Jamendo / 网络源分支
            // 改为显式判「用户开没开」（此前只看实例非空 ⇒ 关源后照样返回结果，§5.2）。
            sourceVisibility = sourceVisibility
        )

        applicationScope.launch {
            com.nasmusic.tv.data.cache.CacheLimits.loadFrom(roadmapPreferences)
            com.nasmusic.tv.lyrics.LyricsPersistentCache.get(this@NasMusicApp).maintain()
            coverUrlPersistentCache.maintain()
            networkMusicManager.maintainPlayUrlCache()
        }

        // 小组件只订阅原子播放状态，不读取进度，避免高频刷新。
        val externalController = externalPlaybackController
        applicationScope.launch {
            playerManager.playerState.collect { externalController.requestWidgetUpdate() }
        }
        applicationScope.launch {
            playerManager.isPlaying.collect { externalController.requestWidgetUpdate() }
        }
        applicationScope.launch {
            playerManager.sleepTimer.state.collect { externalController.requestWidgetUpdate() }
        }

        // 启动时清理超过 30 天的搜索历史
        applicationScope.launch {
            try {
                appPreferences.purgeExpiredSearchHistory()
            } catch (e: Exception) {
                AppLog.w("NasMusicApp", "Failed to purge search history", e)
            }
        }
    }

    /**
     * 应用语言设置（手动 Configuration 更新，无需 AppCompat）
     * @param lang "system"=跟随系统, "zh"=中文, "en"=English
     */
    fun applyLocale(lang: String) {
        val locale = when (lang) {
            "zh" -> java.util.Locale.SIMPLIFIED_CHINESE
            "en" -> java.util.Locale.US
            else -> getSystemLocale() // 跟随系统：读取真正的系统 locale，而非被污染的 Locale.getDefault()
        }
        val config = android.content.res.Configuration(resources.configuration)
        config.setLocale(locale)
        @Suppress("DEPRECATION")
        resources.updateConfiguration(config, resources.displayMetrics)
    }

    /**
     * 百度网盘开关切换：运行时注册/注销百度 NetworkMusicService。
     * - 开启且已登录：注册
     * - 关闭或登出：注销
     * T2 第一批（2026-09-14）：getBaiduConfigSync()（runBlocking+IO）→ baiduConfigFlow.first()，
     * 消除主线程/线程池阻塞；调用方需处于协程上下文。
     */
    suspend fun refreshBaiduServiceRegistration() {
        val cfg = appPreferences.baidu.baiduConfigFlow.first()
        if (cfg.isActive) {
            networkMusicManager.registerService(baiduNetdiskService)
        } else {
            networkMusicManager.unregisterService(AppPreferences.SOURCE_BAIDU)
        }
    }

    /**
     * Jamendo 注册刷新：生效条件 = 开关开启 **且** client_id 非空（方案 §7.5）。
     * 只改 client_id 而不刷新会留下「开关关了但服务还在」的不一致，故两者都走这里。
     */
    suspend fun refreshJamendoServiceRegistration() {
        val settings = appPreferences.appSettings.first()
        val clientId = appPreferences.jamendoClientIdFlow.first()
        if (settings.jamendoEnabled && clientId.isNotBlank()) {
            networkMusicManager.registerService(jamendoService)
        } else {
            networkMusicManager.unregisterService(AppPreferences.SOURCE_JAMENDO)
        }
    }

    /**
     * 默认源自愈（方案 §7.6 第 2 条）：持久化值可能指向已关闭 / 已注销的源，
     * 此时按 [AppPreferences.NETWORK_SOURCE_PRIORITY] 切到第一个可用源。
     *
     * @return 发生切换时返回新默认源；无需切换或一个源都没有时返回 null（此时不写盘，
     * 保留用户原选择——源重新开启后能自动恢复）。
     */
    suspend fun repairDefaultNetworkSource(): String? {
        val registered = networkMusicManager.availableSources()
        if (registered.isEmpty()) return null
        val current = appPreferences.appSettings.first().defaultNetworkSource
        if (current in registered) return null
        val next = AppPreferences.NETWORK_SOURCE_PRIORITY.firstOrNull { it in registered }
            ?: networkMusicManager.defaultSource
        appPreferences.setDefaultNetworkSource(next)
        AppLog.i("NasMusicApp", "repairDefaultNetworkSource: '$current' 不可用，已切到 '$next'")
        return next
    }

    /**
     * 洛雪运行时对齐：总开关 / 脚本列表 / 正文刷新后都要调一次（方案 §5.4.1.5）。
     *
     * ⚠️ 必须在**后台线程**：`LxHostPool.sync` 会建 QuickJS runtime 并执行脚本正文。
     * 关掉总开关时**不是**拆掉增强层（`MetingApiService` 只构造一次、拆不掉），
     * 而是清空可用脚本列表 —— 增强层随即逐次返回 null，退回原 302 链路。
     */
    internal suspend fun refreshLxRuntime() {
        if (!appPreferences.appSettings.first().lxEnabled) {
            lxHostPool.closeAll()
            return
        }
        lxHostPool.sync(lxScriptRepo.snapshot())
    }

    /**
     * 封面磁盘缓存开关的进程级快照。
     *
     * 单一写入者：`onCreate` 的播种 + `appSettings` 收集器；读方只有 [newImageLoader]。
     * ⚠️ cacheCover 变化时必须重建 ImageLoader（[Coil.setImageLoader]）——
     * Coil 的 `diskCache` 是 loader 级配置，无法逐请求开关。
     */
    @Volatile
    private var coverDiskCacheEnabled: Boolean = true

    /**
     * Coil ImageLoader：注入百度 dlink UA 拦截器，使百度网盘封面图片可加载（否则 403）。
     *
     * 磁盘缓存跟随设置页「自动缓存封面」：关闭时不配置 `diskCache`，
     * 这样开关才有真实效果（此前是恒开 100MB 的假开关）。
     */
    override fun newImageLoader(): ImageLoader = buildImageLoader(coverDiskCacheEnabled)

    private fun buildImageLoader(diskCacheEnabled: Boolean): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient(BaiduHttpDataSourceFactory.createOkHttpClientForCoil())
            .memoryCache {
                MemoryCache.Builder(this).maxSizePercent(0.25).build()
            }
            .apply {
                if (diskCacheEnabled) {
                    diskCache(
                        DiskCache.Builder()
                            .directory(cacheDir.resolve("image_cache"))
                            .maxSizeBytes(100L * 1024 * 1024)
                            .build()
                    )
                }
            }
            .crossfade(true)
            .build()

    override fun onTerminate() {
        super.onTerminate()
        // QuickJS runtime 持有 native 内存，GC 回收不到：退出前显式关掉
        if (::lxHostPool.isInitialized) runCatching { lxHostPool.closeAll() }
        applicationScope.cancel()
    }
}
