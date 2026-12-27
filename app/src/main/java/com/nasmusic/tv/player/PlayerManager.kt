package com.nasmusic.tv.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.nasmusic.tv.R
import com.nasmusic.tv.data.model.PlayMode
import com.nasmusic.tv.data.model.SeamlessMode
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.SongSourceIdentity
import com.nasmusic.tv.backend.local.GaplessProbe
import com.nasmusic.tv.backend.local.GaplessProbeResult
import com.nasmusic.tv.backend.local.Media3AudioHeaderSource
import com.nasmusic.tv.data.prefs.AppPreferences
import com.nasmusic.tv.data.prefs.RoadmapPreferences
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.util.AudioPlaybackSupport
import com.nasmusic.tv.util.SongKeys
import android.net.Uri
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 播放管理器（N-4 拆分后的播放核心 + 协调层）
 *
 * 保留：播放核心状态机（ExoPlayer 生命周期、进度轮询、seek 状态）、队列管理、播放模式。
 * 迁出：高质量人声分离编排 → [HqSeparationOrchestrator]（经 PlayerHost 窄接口回调）；
 * 均衡器/频谱 → [PlayerEqualizer]。
 * 本类对现有调用面（ViewModel/PlaybackService/RemoteControlServer）保持 API 零改动。
 */
class PlayerManager(private val applicationContext: Context) {

    companion object {
        private const val TAG = "PlayerManager"
    }

    private var player: ExoPlayer? = null

    // ── N-4 拆分组件 ──

    /** 均衡器/频谱管理（N-4 提取） */
    private val playerEqualizer = PlayerEqualizer()

    /**
     * 频谱数据仓库 —— 全屏可视化舞台的数据源。
     *
     * [AudioFrame] 的唯一写入方，UI 层只读。
     * 在 PlayerEqualizer 之前初始化并注入，保证 attach 时仓库已就绪。
     */
    val spectrumRepository = com.nasmusic.tv.visualizer.SpectrumRepository().also {
        playerEqualizer.spectrumRepository = it
    }

    /** 睡眠定时器（F2-2）：到期暂停主播放器并刷新通知 */
    val sleepTimer = SleepTimerController(
        onExpired = {
            pause()
            // 通知宿主刷新（PlaybackService 轮询刷新机制兜底）
            onSleepTimerExpired?.invoke()
        }
    )

    /** P0-1：唯一 ExoPlayer.volume 写入出口；prepareFor 只预读，不提交当前曲。 */
    val replayGainController = ReplayGainController(applicationContext)
    private val gaplessProber = GaplessProber(Media3AudioHeaderSource(applicationContext))
    private var playbackScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val gaplessResults = mutableMapOf<String, GaplessProbeResult>()
    private val gaplessProbing = mutableSetOf<String>()
    private val shortFadeIn = ShortFadeIn()
    private var pendingShortFade = false
    private var pendingShortFadeKey: String? = null

    /** 短曲自动替换（v2.39.42）：由 NasMusicApp 在 applicationScope 收集设置写入。 */
    @Volatile
    var autoReplaceShortTrack: Boolean = false

    /** 短曲观察回调：由 NasMusicApp 接到 ShortTrackReplacementCoordinator。 */
    var onShortTrackDetected: ((Song, Int, Long, String) -> Unit)? = null
    private var lastShortTrackToken: String? = null
    /** 诊断留痕去重键：每首歌（索引|id）只记一次「为何未触发」 */
    private var lastShortTrackDiagKey: String? = null

    /**
     * 来源绑定钩子。NAS 必须由已连接后端提供 SongSourceIdentity（含 serverId/backendType）；
     * 未接线时 SongKeys.bindSource 只能自动绑定本地/网络来源，NAS 安全地保持无增益。
     */
    var sourceIdentityProvider: ((Song) -> SongSourceIdentity?)? = null

    /** UI 展示对象进入队列前还原原曲，展示 override 不得写入队列持久化数据。 */
    var queueInputNormalizer: ((Song) -> Song)? = null

    /** F2-5：跨曲交叉淡入淡出（双实例方案，进度轮询驱动） */
    val crossfadeController = CrossfadeController(
        context = applicationContext,
        mainPlayerProvider = { player },
        appVolumeProvider = { appVolume },
        onCrossfadeComplete = { nextIndex ->
            // 窗口结束：主播放器切到新歌（v2.28.1 的 IDLE 安全恢复路径复用）
            transitionToIndex(nextIndex)
        },
        volumeWriter = { p, volume, key, fade ->
            replayGainController.writeVolume(p, volume, key, fade)
        },
        currentSongKeyProvider = { currentSongKey() },
        nextSongKeyProvider = { index -> songKeyAt(index) },
        queueIdentityProvider = {
            val state = _playerState.value
            val p = player
            CrossfadeController.PlaybackIdentity(
                queue = state.queue,
                playMode = p?.let(::derivePlayMode) ?: PlayMode.SEQUENTIAL,
            )
        },
        onProcessorAttach = { p, target -> replayGainController.registerProcessor(p, target) },
        onProcessorDetach = { p -> replayGainController.unregisterProcessor(p) },
    )

    /** F2-5：crossfade 设置（PlayerViewModel/AppPreferences 收集后注入，避免 PlayerManager 依赖 prefs） */
    @Volatile
    var crossfadeEnabled: Boolean = false

    @Volatile
    var crossfadeDurationSec: Int = 4

    /** P0-1 三态：OFF 跟随旧 crossfade 设置；GAPLESS 与 CROSSFADE 互斥。 */
    @Volatile
    var seamlessMode: SeamlessMode = SeamlessMode.OFF
        set(value) {
            field = value
            if (value == SeamlessMode.GAPLESS) {
                crossfadeController.abort()
                shortFadeIn.cancel()
                pendingShortFade = false
            }
        }

    /** 应用内音量（0.0–1.0，独立于系统音量；经 applyAppVolume 应用，跨淡由 CrossfadeController 按比例缩放） */
    @Volatile
    var appVolume: Float = 1f

    /** F2-2：睡眠定时到期回调（PlaybackService 注册以刷新通知） */
    var onSleepTimerExpired: (() -> Unit)? = null

    /** 高质量人声分离编排（N-4 提取），经 PlayerHost 窄接口回调本类播放操作 */
    private val hqOrchestrator = HqSeparationOrchestrator(applicationContext, object : HqSeparationOrchestrator.PlayerHost {
        override fun player(): ExoPlayer? = this@PlayerManager.player
        override fun currentSong(): Song? = _playerState.value.currentSong
        override fun isPlaying(): Boolean = player?.isPlaying == true
        override fun pause() { player?.pause() }
        override fun play() { player?.play() }
        override fun setFastVocalRemoval(enabled: Boolean) {
            vocalRemovalProcessor?.setEnabled(enabled)
        }
    })

    /**
     * 当 ExoPlayer 自动过渡到 streamUrl 为空的歌曲时触发（如恢复队列中的网络歌曲）。
     * 外部（MainViewModel）应解析 streamUrl 后重新播放该索引的歌曲。
     *
     * ⚠️ 本回调由 **UI 侧**（MainViewModel）注册。Android Auto / Wear OS / 蓝牙唤起等
     * 「MainActivity 从未启动」的场景下它为 null，网络歌曲会静默播不出来。
     * 因此新增 [builtinStreamUrlResolver] 作为不依赖 UI 的优先实现，本回调退居回落位置。
     */
    var onNeedResolveStreamUrl: ((index: Int) -> Unit)? = null

    /**
     * 播放失败回调（歌单导入 URL 失效回退链，docs/archive/playlist-import-feature-plan.md §4.1.8 (5)）。
     * 由 MainViewModel 注册：对 id 以 "imported_" 开头且 streamUrl 为 http 的 stub 歌曲，
     * ExoPlayer 报错时调用（复测可达性 → 不可达走补全链）。
     * 非导入歌曲此回调不被触发，行为与改动前完全一致。
     */
    var onPlaybackFailed: ((Song) -> Unit)? = null

    /**
     * 内建 streamUrl 解析器（**无 UI 依赖**），由 `PlaybackService` 注册。
     *
     * @return true 表示已接管本次解析；false 表示无法处理（未注册 / 无网络管理器 /
     *         该曲已有 URL），此时回落到 [onNeedResolveStreamUrl]。
     */
    var builtinStreamUrlResolver: ((index: Int) -> Boolean)? = null

    /**
     * 本地已下载音频文件丢失时的**在线回退**回调，由 `PlaybackService` 注册（无 UI 依赖）。
     *
     * 场景：用户卸载重装 → 系统清空 `Android/data/<pkg>/files/Music/`（正常行为），
     * 若「导入数据」只还原了数据库（storageType=DOWNLOAD + 绝对 path 还在库），而音频文件
     * 没回来 ⇒ 播放时 `FileDataSource` 抛 `FileNotFoundException`（ENOENT）。
     *
     * ⚠️ 异步语义：回调可能同步返回 true（已发起在线解析），但解析稍后失败的情况无法再返回值，
     * 因此调用方传入 [onCannotPlayFallback]——解析失败/无法在线回退时由 Service 调用它，
     * 执行「提示 + 跳下一首」。这样无论同步、异步失败，用户都不会卡在坏路径上。
     *
     * @return true 表示已接管（有在线来源、已发起解析）；false 表示无在线来源，
     *         由调用方直接走 [onCannotPlayFallback]。
     */
    var onLocalFileMissingPlayback:
        ((song: Song, index: Int, onCannotPlayFallback: () -> Unit) -> Boolean)? = null

    /**
     * 本机 FLAC 解码不可用时的**降级重解析**回调，由 `PlaybackService` 注册。
     *
     * 老电视/老设备的厂商 OMX 一用 FLAC 解码器就崩（见 `DeviceAudioCaps`）。当前实现是
     * 「提示 + 跳过本曲」；但若该歌有网络源，完全可以用**非无损档（320kbps MP3）**重新解析
     * 同一首歌继续播放，而不是让用户听不到。
     *
     * ⚠️ 异步语义同 [onLocalFileMissingPlayback]：解析失败时调 [onCannotPlayFallback]
     *   （提示 + 跳下一首），保证不卡住。
     *
     * @return true 表示已接管（有网络源、已发起降级解析）；false 表示无网络源可降级。
     */
    var onFlacUnsupportedPlayback:
        ((song: Song, index: Int, onCannotPlayFallback: () -> Unit) -> Boolean)? = null

    /**
     * 触发 streamUrl 解析：**优先内建（无 UI 依赖）**，无法处理时回落到 UI 侧回调。
     *
     * 抽出此方法的原因：解析触发点有 4 处（自动过渡 / 播放错误重试 / syncAndPlayCurrent /
     * transitionToIndex），统一走这里可保证行为一致、不遗漏。
     *
     * 向后兼容：`builtinStreamUrlResolver` 未注册（返回 null）时，行为与改动前完全一致。
     */
    /** 返回 true 表示本次解析请求已有人接管；false 表示没有任何解析路径。 */
    private fun requestStreamUrlResolution(index: Int): Boolean {
        if (builtinStreamUrlResolver?.invoke(index) == true) return true
        val callback = onNeedResolveStreamUrl ?: return false
        callback(index)
        return true
    }

    /**
     * MTV 模式下置 true：阻止 resume()/playQueue()/next() 中的 play() 调用，
     * 防止异步 URL 解析路径在 MTV 模式下意外恢复主播放器（混音根因）。
     * enterMvMode 置 true，exitMvMode 置 false。
     */
    var suppressPlayback = false

    private val progressHandler = Handler(Looper.getMainLooper())

    /** 主线程 Handler（给 Toast 等「必须在主线程」的 UI 调用兜底） */
    private val mainHandler = Handler(Looper.getMainLooper())

    private val progressUpdateRunnable = object : Runnable {
        override fun run() {
            val p = player
            if (p == null) {
                // player 已释放，停止轮询；下次 setPlayer + onIsPlayingChanged(true) 会重新启动
                return
            }
            // seek 期间不更新进度，防止 ExoPlayer 内部重置位置时覆盖 _progress
            if (!seekPending) {
                _progress.value = p.currentPosition
            }
            val dur = p.duration
            if (dur > 0) _duration.value = dur
            // F2-5：临近曲尾触发 crossfade（1 秒粒度检查，controller 内部有防重）
            maybeTriggerGapless(p, dur)
            maybeTriggerCrossfade(p, dur)
            detectShortTrack(p)
            progressHandler.postDelayed(this, 1000)
        }
    }

    /**
     * 短曲观察（v2.39.42）：在 STATE_READY 与 1Hz 轮询里各判一次，
     * 同一播放尝试用 token 去重，避免重复触发自动替换。
     */
    private fun detectShortTrack(p: androidx.media3.exoplayer.ExoPlayer? = null) {
        val callback = onShortTrackDetected ?: return
        if (!autoReplaceShortTrack) return
        val playerRef = p ?: player ?: return
        if (playerRef.playbackState != Player.STATE_READY) return
        // 第 3 轮修订：过渡态只看真正在向下一首交叉淡化的状态。GAPLESS 的 pendingShortFade
        // 只是一次音量淡入，与重解析无冲突，不再作为闸门。
        val fading = crossfadeController.isFading()
        val actual = playerRef.duration
        val song = _playerState.value.currentSong ?: return
        // 播放意图与真实出声态取并集：曲终后只按「下一首」不会触发 playWhenReadyChanged，
        // wantsToPlay 可能停留在 false 而实际正在播放。
        val wants = wantsToPlay.value || playerRef.isPlaying
        val index = _playerState.value.currentIndex
        if (fading || !com.nasmusic.tv.backend.network.ShortTrackPolicy.shouldReplace(
                enabled = autoReplaceShortTrack,
                isNetworkSong = song.isNetworkSong,
                networkSource = song.networkSource,
                actualDurationMs = actual,
                metadataDurationMs = song.durationMs,
                wantsToPlay = wants,
                inTransition = fading
            )
        ) {
            // 诊断必须用 e（release 下 d/i/w 被 R8 整块折掉）；每首歌只记一次
            val diagKey = "$index|${song.id}"
            if (diagKey != lastShortTrackDiagKey) {
                lastShortTrackDiagKey = diagKey
                AppLog.e(
                    "ShortTrackReload",
                    "detect: 未触发 fading=$fading actual=${actual}ms meta=${song.durationMs}ms " +
                        "net=${song.isNetworkSong} src=${song.networkSource} wantsPlay=${wantsToPlay.value} " +
                        "isPlaying=${playerRef.isPlaying} state=${playerRef.playbackState} title='${song.title}'"
                )
            }
            return
        }
        val token = "$index|${song.id}|${song.streamUrl}"
        if (token == lastShortTrackToken) return
        lastShortTrackToken = token
        AppLog.e("ShortTrackReload", "detect: 触发 actual=${actual}ms title='${song.title}' artist='${song.artist}'")
        callback(song, index, actual, token)
    }

    /** F2-5：进度钩子——剩余时长进入 crossfade 窗口时启动淡入淡出 */
    private fun maybeTriggerCrossfade(p: ExoPlayer, dur: Long) {
        if (!SeamlessPolicy.crossfadeEnabled(seamlessMode, crossfadeEnabled, crossfadeDurationSec)) return
        if (crossfadeController.isFading()) return
        if (dur <= 0 || !p.isPlaying) return
        val remaining = dur - p.currentPosition
        if (remaining <= 0L || remaining > crossfadeDurationSec * 1000L) return
        // P03（2026-12-12 审查）：仍是「剩余不超窗口才启动淡变」，但传给淡变的时长取
        // min(设定时长, 实际剩余)，避免淡变越过曲终后被 abort。
        val fadeMs = minOf(crossfadeDurationSec * 1000L, remaining)
        val mode = derivePlayMode(p)
        crossfadeController.maybeStartCrossfade(
            enabled = true,
            durationSec = (fadeMs / 1000L).coerceAtLeast(1L).toInt(),
            suppressPlayback = suppressPlayback,
            repeatOne = mode == PlayMode.REPEAT_ONE,
            queueSize = _playerState.value.queue.size,
            currentIndex = _playerState.value.currentIndex,
            nextMediaItemFactory = { nextIdx ->
                val next = _playerState.value.queue.getOrNull(nextIdx)
                // 2026-12-26：不支持格式（APE / WMA / AIFF…）不进副播放器。
                // ⛔ 副播放器自己的错误不走 [onPlayerError]（那是主 player 的 listener），
                //    进去只会在淡变窗口内静默失败或报源码级英文。返回 null ⇒ 放弃 crossfade，
                //    走普通切歌，由主 player 的错误兜底给「该格式不支持，已跳过」。
                if (next != null && AudioPlaybackSupport.isUnsupported(next)) {
                    AppLog.w("PlayerManager", "crossfade: skip unsupported format '${next.title}'")
                    null
                } else if (next == null || next.streamUrl.isNullOrBlank()) {
                    null
                } else {
                    buildMediaItem(next, next.streamUrl)
                }
            }
        )
    }

    /**
     * seek 兜底 timeout：防止 onPositionDiscontinuity(SEEK) 未触发时 seekPending 永久阻塞进度更新。
     * 抽为独立 Runnable 以便 seek 完成后可移除。
     */
    private val seekTimeoutRunnable = Runnable {
        if (seekPending) {
            AppLog.d("NASMusic", "seekTimeout: clearing seekPending (onPositionDiscontinuity not received)")
            seekPending = false
        }
    }

    // ── T3：三元组原子状态 ──────────────────────────────
    // queue/currentIndex/currentSong 由 _playerState 单流承载，所有切歌/换队列
    // 操作以 update{copy(...)} 同帧发布，UI 集中订阅点不再读到错帧状态。
    private val _playerState = MutableStateFlow(PlayerState())
    val playerState: StateFlow<PlayerState> = _playerState

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying

    /**
     * 「用户想播放吗」的意图态，专供播放/暂停按钮图标使用。
     *
     * 与 [isPlaying]（ExoPlayer 实际出声状态）刻意分离：BUFFERING 时 ExoPlayer
     * `isPlaying=false` 但 `playWhenReady=true`（用户已按播放），此时按钮必须显示
     * 暂停图标并允许再次点击取消——若图标读 isPlaying，会出现「正在缓冲却显示播放键，
     * 点下去按 isPlaying 判断又调 play()」的死循环。由 onPlayWhenReadyChanged 驱动。
     */
    private val _wantsToPlay = MutableStateFlow(false)
    val wantsToPlay: StateFlow<Boolean> = _wantsToPlay

    private val _progress = MutableStateFlow(0L)
    val progress: StateFlow<Long> = _progress

    /**
     * 当前播放位置（毫秒）—— **逐帧**读取。
     *
     * ⛔ **不要用 [progress] 做逐帧动画**：`progress` 是 `progressUpdateRunnable`
     *    （**1000 ms** 的 `Handler`）写的 StateFlow ⇒ 拿它当动画时钟就是
     *    **每秒跳一次的阶梯**（60 fps 的绘制里，画面内容每秒才变一次
     *    ⇒ 看起来就是「卡顿」）。
     *
     * `ExoPlayer.getCurrentPosition()` 是一次廉价的读取（位置信息 + elapsed-realtime 校正），
     * ⛔ 必须在**应用主线程**调用（可视化器的 draw lambda 在主线程 ✓）。
     */
    fun currentPositionMs(): Long {
        val p = player ?: return _progress.value
        return try {
            p.currentPosition
        } catch (_: Throwable) {
            // 队列错误/播放器未就绪时会抛 ⇒ 回退到 1 Hz 的值
            _progress.value
        }
    }

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration

    private val _buffering = MutableStateFlow(false)
    val buffering: StateFlow<Boolean> = _buffering

    private val _playerError = MutableStateFlow<String?>(null)
    val playerError: StateFlow<String?> = _playerError

    /**
     * 「本机不支持 FLAC」的 Toast **只弹一次**（每次都弹会被 FLAC 曲目的数量刷屏）。
     *
     * ⚠️ 2026-11-11 电视实测：`_playerError` **全仓没有 UI 消费** ⇒ 提示必须走系统 Toast 才看得见。
     */
    @Volatile
    private var flacNoticeShown = false

    /**
     * 「格式不支持」Toast 是否已弹过（与 [flacNoticeShown] 同一口径）。
     *
     * 队列里连续多首 APE 时，每首都报 UnrecognizedInputFormat 会刷屏；只提示首次，其余记日志。
     */
    private var formatNoticeShown = false

    // 人声消除处理器引用（由 PlaybackService 注入）
    private var vocalRemovalProcessor: SpectralMaskProcessor? = null

    // ── 分离模式 / HQ 编排转发（N-4：实现迁至 HqSeparationOrchestrator）──

    val separationMode: StateFlow<SeparationMode> get() = hqOrchestrator.separationMode
    val separating: StateFlow<Boolean> get() = hqOrchestrator.separating
    val separationProgress: StateFlow<Pair<Float, String>> get() = hqOrchestrator.separationProgress
    val hqError: StateFlow<String?> get() = hqOrchestrator.hqError

    /** 高质量分离失败的完整诊断详情（设置页长期留存，供用户截图回传） */
    val hqErrorDetail: StateFlow<String?> get() = hqOrchestrator.hqErrorDetail
    val hqSuccess: StateFlow<String?> get() = hqOrchestrator.hqSuccess

    /** 由 PlaybackService 注入处理器实例 */
    fun setVocalRemovalProcessor(processor: SpectralMaskProcessor) {
        vocalRemovalProcessor = processor
    }

    /** 获取 ExoPlayer 实例（供 MediaLibraryTree 等需要直接访问 player 的场景） */
    fun getPlayer(): ExoPlayer? = player

    /** 获取当前播放队列的只读副本（供 MediaLibraryTree 构建媒体树） */
    fun getQueueSnapshot(): List<Song> = _playerState.value.queue.toList()

    /** 开关人声消除（实时生效） */
    fun setVocalRemovalEnabled(enabled: Boolean) {
        vocalRemovalProcessor?.setEnabled(enabled)
    }

    /** 查询当前是否启用人声消除 */
    fun isVocalRemovalEnabled(): Boolean {
        return vocalRemovalProcessor?.isEnabled() ?: false
    }

    /** 注入 DemucsSeparator 实例（由 PlaybackService 初始化后调用） */
    fun setDemucsSeparator(separator: DemucsSeparator) {
        hqOrchestrator.setDemucsSeparator(separator)
    }

    /** 注入 AccompanimentCache 实例（由 PlaybackService 初始化后调用） */
    fun setAccompanimentCache(cache: AccompanimentCache) {
        hqOrchestrator.setAccompanimentCache(cache)
    }

    /** 注入 ModelDownloadManager 实例（由 NasMusicApp 初始化后调用） */
    fun setModelDownloadManager(manager: ModelDownloadManager) {
        hqOrchestrator.setModelDownloadManager(manager)
    }

    /** 切换分离模式（快速/高质量） */
    fun setSeparationMode(mode: SeparationMode) {
        hqOrchestrator.setSeparationMode(mode)
    }

    /** 查询当前是否为高质量模式 */
    fun isHighQualityMode(): Boolean = hqOrchestrator.isHighQualityMode()

    /** 高质量模式下开启人声消除（编排迁至 HqSeparationOrchestrator，N-4） */
    fun enableHighQualityRemoval(): Boolean = hqOrchestrator.enableHighQualityRemoval()

    /** 高质量模式下关闭人声消除：切换回原始文件 + 恢复 DSP 状态 */
    fun disableHighQualityRemoval() = hqOrchestrator.disableHighQualityRemoval()

    /** 清除高质量分离错误信息 */
    fun clearHqError() = hqOrchestrator.clearHqError()

    /** 清除高质量分离成功信息 */
    fun clearHqSuccess() = hqOrchestrator.clearHqSuccess()

    /** 清除全部分离产物与临时残留（返回释放的字节数；分离中返回 0） */
    fun clearAllSeparationArtifacts(): Long = hqOrchestrator.clearAllSeparationArtifacts()

    /** 应用内音量（0.0–1.0）：立即生效于主播放器，跨淡由 CrossfadeController 按比例缩放 */
    fun applyAppVolume(volume: Float) {
        val v = volume.coerceIn(0f, 1f)
        appVolume = v
        player?.let { replayGainController.writeVolume(it, v) }
    }

    // ── 升降调 & 变速（仅 K 歌页面使用，由 MainViewModel 调用）──

    /**
     * 设置升降调（半音单位，-12 ~ +12）
     * 使用 ExoPlayer PlaybackParameters 构造函数，不依赖 SonicAudioProcessor。
     */
    fun setPitch(semitones: Int) {
        val pitchFactor = Math.pow(2.0, semitones.toDouble() / 12.0).toFloat()
        player?.let { p ->
            p.playbackParameters = PlaybackParameters(p.playbackParameters.speed, pitchFactor)
        }
    }

    /**
     * 设置播放速度（0.5 ~ 2.0）
     * 使用 ExoPlayer PlaybackParameters 构造函数，变速不变调。
     */
    fun setSpeed(speed: Float) {
        player?.let { p ->
            p.playbackParameters = PlaybackParameters(speed, p.playbackParameters.pitch)
        }
    }

    /** 重置升降调到原调（0 半音） */
    fun resetPitch() {
        player?.let { p ->
            p.playbackParameters = PlaybackParameters(p.playbackParameters.speed, 1.0f)
        }
    }

    /** 重置播放速度到原速 */
    fun resetSpeed() {
        player?.let { p ->
            p.playbackParameters = p.playbackParameters.withSpeed(1.0f)
        }
    }

    /** 查询当前 pitch factor */
    fun currentPitchFactor(): Float = player?.playbackParameters?.pitch ?: 1.0f

    /** 查询当前 speed factor */
    fun currentSpeedFactor(): Float = player?.playbackParameters?.speed ?: 1.0f

    // 随机播放历史记录，避免连续重复
    private val shuffleHistory = mutableListOf<Int>()

    // seek 状态标志：seekTo 后置为 true，onPositionDiscontinuity(reason=SEEK) 后置为 false
    // 用于防止 progressHandler 在 ExoPlayer 内部重置位置时覆盖 _progress
    // @Volatile：seekTo 在主线程，回调在 ExoPlayer 线程，需保证可见性
    @Volatile
    private var seekPending = false

    /**
     * 最近一次"播放出错后重新解析"的队列索引。
     * 同一首歌只重新解析一次：若重解析后仍失败（如解析源不可用），则放弃该曲跳到下一首，防止死循环。
     */
    @Volatile
    private var lastErrorRetryIndex = -1

    private fun boundSource(song: Song): SongSourceIdentity? =
        sourceIdentityProvider?.invoke(song) ?: SongKeys.bindSource(song)

    fun stableKeyFor(song: Song): String? {
        val source = boundSource(song) ?: return null
        return runCatching { SongKeys.stableKey(song, source) }.getOrNull()
    }

    private fun songKeyAt(index: Int): String? {
        val song = _playerState.value.queue.getOrNull(index) ?: return null
        return stableKeyFor(song)
    }

    private fun currentSongKey(): String? = songKeyAt(_playerState.value.currentIndex)

    private fun prepareReplayGain(song: Song?) {
        song ?: return
        val source = boundSource(song) ?: run {
            AppLog.d("PlayerManager", "prepareReplayGain: boundSource failed for ${song.title}")
            return
        }
        replayGainController.prepareFor(song, source)
    }

    private fun commitCurrentReplayGain() {
        val p = player ?: return
        val key = currentSongKey()
        // v2.40.7：先 prepareFor —— 它同步把 key 记进 reading；随后 commit 触发的
        // maybeScheduleSampling 看到 reading 命中 ⇒ 等 L1 定论；否则带标签曲目会被白排一次 L2 抽样。
        _playerState.value.currentSong?.let(::prepareReplayGain)
        replayGainController.commit(key.orEmpty(), p, appVolume)
    }

    /** Prefetch only; result is consumed when that item actually transitions. */
    private fun maybeTriggerGapless(p: ExoPlayer, dur: Long) {
        if (!SeamlessPolicy.shouldProbeGapless(seamlessMode) || dur <= 0 || !p.isPlaying) return
        if (derivePlayMode(p) == PlayMode.REPEAT_ONE) return
        val nextIndex = _playerState.value.currentIndex + 1
        val next = _playerState.value.queue.getOrNull(nextIndex) ?: return
        val nextKey = stableKeyFor(next) ?: return
        if (gaplessResults.containsKey(nextKey) || !gaplessProbing.add(nextKey)) return
        val source = boundSource(next) ?: run { gaplessProbing.remove(nextKey); return }
        if (!GaplessProbe.supportsProbe(source.kind) || next.streamUrl.isNullOrBlank()) {
            gaplessResults[nextKey] = GaplessProbeResult(false, reason = "unconfirmed_source")
            gaplessProbing.remove(nextKey)
            return
        }
        playbackScope.launch {
            val result = gaplessProber.probe(next, source)
            gaplessResults[nextKey] = result
            gaplessProbing.remove(nextKey)
        }
    }

    private fun startPendingShortFadeIfReady() {
        if (!pendingShortFade) return
        val p = player ?: return
        val key = currentSongKey()
        if (p.playbackState != Player.STATE_READY || key == null || key != pendingShortFadeKey) return
        pendingShortFade = false
        pendingShortFadeKey = null
        shortFadeIn.start(
            player = p,
            writeVolume = { factor -> replayGainController.writeVolume(p, appVolume, key, factor) },
        )
    }

    private val playerListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // 按钮图标的真相源：用户意图（playWhenReady），BUFFERING 期间也保持 true。
            _wantsToPlay.value = playWhenReady
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            // 保留真实出声状态（MainViewModel.isPlaying()/均衡器/进度轮询仍读它）；
            // ⛔ 但播放按钮图标不再读它——图标走 onPlayWhenReadyChanged 驱动的 wantsToPlay，
            //    否则 BUFFERING 时 isPlaying=false 会让按钮显示成"播放"且点击无效。
            _isPlaying.value = isPlaying
            playerEqualizer.setPlaying(isPlaying)
            // seek 期间跳过进度轮询的启停（有副作用），防止播放按钮闪烁与 ExoPlayer 内部位置重置干扰；
            // 轮询至多多跑 1 秒，由 seekTimeout 兜底恢复。
            if (seekPending) {
                AppLog.d("NASMusic", "playerListener: onIsPlayingChanged=$isPlaying (seekPending, only syncing isPlaying)")
                return
            }
            if (isPlaying) {
                // 先移除已有回调，避免与 setPlayer 中的 post 形成两条进度链导致回调频率翻倍
                progressHandler.removeCallbacks(progressUpdateRunnable)
                progressHandler.post(progressUpdateRunnable)
                // 成功起播说明当前歌曲链接有效，重置重试标记——
                // 同一首歌在播放中再次链接过期时，允许 onPlayerError 再自动重解析一次
                // （原逻辑仅切歌时重置，长歌/直播流场景下第二轮过期只能跳歌）
                lastErrorRetryIndex = -1
                // 播放开始时自动清除分离成功提示（延迟 3 秒让用户看到）（N-4：迁至 HqSeparationOrchestrator）
                hqOrchestrator.scheduleHqSuccessClearOnPlay()
            } else {
                progressHandler.removeCallbacks(progressUpdateRunnable)
                // 暂停时仍更新一次进度
                player?.let { p -> _progress.value = p.currentPosition }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _buffering.value = playbackState == Player.STATE_BUFFERING
            val dur = player?.duration ?: 0
            if (dur > 0) _duration.value = dur
            if (playbackState == Player.STATE_ENDED) {
                // G1-03：播到队尾（SEQUENTIAL/REPEAT_MODE_OFF）时 ExoPlayer **不会**把
                // playWhenReady 复位。不同步清掉意图态，播放键会一直显示「暂停」而实际已无声，
                // 且与通知栏（读 isPlaying=false）矛盾。
                _wantsToPlay.value = false
            }
            // 播放器就绪后启动 PCM 频谱通道
            if (playbackState == Player.STATE_READY) {
                // Header read-ahead may have completed after the transition; READY re-applies the
                // already committed current key without ever committing a prefetched next song.
                commitCurrentReplayGain()
                if (pendingShortFade) {
                    startPendingShortFadeIfReady()
                }
                playerEqualizer.initSpectrumAnalyzer()
                // 会话变更兜底：ExoPlayer 重建/切轨更换 audioSession 时重建均衡器，
                // 避免 EQ 静默失效（此前仅用户下次拖动频段才重建）。
                playerEqualizer.ensureEqualizerForSession(player)
                detectShortTrack()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            lastShortTrackToken = null
            updateCurrentSongFromPlayer()
            prepareReplayGain(_playerState.value.currentSong)
            commitCurrentReplayGain()
            _playerState.value.queue.getOrNull(_playerState.value.currentIndex + 1)?.let(::prepareReplayGain)
            // GAPLESS unsupported: single-player short fade only. Never create crossfade player.
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && seamlessMode == SeamlessMode.GAPLESS) {
                val index = _playerState.value.currentIndex
                val key = songKeyAt(index)
                val supported = key?.let { gaplessResults[it]?.supported == true } == true
                if (!supported && key != null) {
                    pendingShortFade = true
                    pendingShortFadeKey = key
                    startPendingShortFadeIfReady()
                } else if (pendingShortFadeKey != key) {
                    pendingShortFade = false
                    pendingShortFadeKey = null
                }
            } else if (pendingShortFadeKey != songKeyAt(_playerState.value.currentIndex)) {
                pendingShortFade = false
                pendingShortFadeKey = null
            }
            // 除 playlist 变更（重新解析后 playQueue 重载队列）外，切到新歌曲后允许再次触发"出错重新解析"
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                lastErrorRetryIndex = -1
            }
            // 自动过渡到尚未解析的网络歌曲时，先暂停静音占位并解析，避免播放占位或报错。
            // SEEK 原因（playAt 手机遥控直 seek 等）同样需要检测——不依赖 AUTO 才触发解析。
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) {
                val currentSong = _playerState.value.queue.getOrNull(_playerState.value.currentIndex)
                if (currentSong != null && currentSong.streamUrl.isNullOrBlank()) {
                    AppLog.d("PlayerManager", "onMediaItemTransition: auto-transition to empty streamUrl, index=${_playerState.value.currentIndex}, resolving")
                    player?.pause()
                    requestStreamUrlResolution(_playerState.value.currentIndex)
                }
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            // B-10 回归修复：只对用户主动 seek（reason=1）更新进度
            // reason=2（SEEK_ADJUSTMENT）是 ExoPlayer 因流不支持 seek 而内部重置位置，
            // 此时不应覆盖 _progress，让 Handler 的轮询自然更新即可
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                _progress.value = newPosition.positionMs
                // seek 完成，立即清除 pending 状态恢复进度轮询；移除兜底 timeout 避免重复清除
                seekPending = false
                progressHandler.removeCallbacks(seekTimeoutRunnable)
            } else if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                // 2026-11-22：自动切歌（一首播完进下一首）此前不写进度，只能等 1Hz 轮询
                // ⇒ 切歌瞬间进度条短暂保留上一首末尾的进度（最多滞后 1 秒）。
                // 这里在过渡回调里同步到新位置（通常是新曲 0），不改变 seekPending 语义
                // （AUTO 与用户 seek 无关，不能误清 pending 或移除 timeout）。
                _progress.value = newPosition.positionMs
            }
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            val currentSong = _playerState.value.queue.getOrNull(_playerState.value.currentIndex)
            // 待解析网络歌曲的占位或旧空 URI 错误由过渡回调处理，不污染错误 UI 或自动跳歌。
            if (currentSong != null && currentSong.streamUrl.isNullOrBlank()) {
                AppLog.d("PlayerManager", "onPlayerError (expected, streamUrl empty): ${error.message}")
                return
            }
            // F2-4：断网期间冻结错误处理——不跳歌不重解析（解析必然失败），
            // 记录断点等待网络恢复后续播。
            if (networkLost) {
                AppLog.w("PlayerManager", "onPlayerError during network loss, freezing (resume point recorded)")
                recordPendingResume()
                return
            }
            AppLog.e("PlayerManager", "Player error: ${error.message}", error)
            _playerError.value = error.message ?: applicationContext.getString(R.string.player_error_playback)
            // ⛔ 2026-11-11 电视崩溃修正：FLAC 在部分老电视上**一用解码器就崩**
            //（厂商 OMX 不实现 OMX_IndexParamAudioFlac + 框架 CHECK_EQ 断言 ⇒ 整进程 SIGABRT）。
            // ⇒ 已在**解封装层**熔断（DeviceAudioCaps）⇒ 这里收到的是**可捕获**的异常。
            // ⇒ 处理：给一句「为什么 + 怎么办」的人话提示，并**立刻跳下一首**
            //（不走「重新解析链接」——那不是链接过期问题，重解析只会再失败一次）。
            if (error.isFlacUnsupported()) {
                AppLog.e(
                    "PlayerManager",
                    "onPlayerError: 本机 FLAC 解码不可用（${currentSong?.title ?: "?"}），尝试降级为 MP3 档"
                )
                // ① 有网络源 ⇒ 用非无损档（320kbps MP3）重新解析同一首歌续播，
                //    而不是直接跳过让用户听不到。这比「提示后跳过」体验好得多。
                val flacFallbackNotice: () -> Unit = {
                    _playerError.value = applicationContext.getString(R.string.player_error_flac_unsupported)
                    // ⚠️ `playerError` 这个 StateFlow **全仓没有任何 UI 消费** ⇒ 只设它用户永远看不到
                    //（2026-11-11 电视实测：用户「没看到 FLAC 的跳过提示」）。
                    // ⇒ 走**系统 Toast**：照片墙这类全屏画面上也能看见（项目既有做法，见 LinkUtils）。
                    // ⛔ 只提示一次（每次都弹会被 FLAC 曲目的数量刷屏）⇒ 其余次走日志。
                    if (!flacNoticeShown) {
                        flacNoticeShown = true
                        // ⛔ 必须 post 到主线程：Toast 只能在有 Looper 的线程弹，
                        // 而 `onPlayerError` 是 player 的回调线程（不保证是主线程）
                        // ⇒ 这里再抛一次异常就等于「为了不崩而崩」。宁可提示偶尔晚一帧，也不能崩。
                        mainHandler.post {
                            Toast.makeText(
                                applicationContext,
                                R.string.player_error_flac_unsupported,
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                    val flacPlayer = player
                    val flacMode = if (flacPlayer != null) derivePlayMode(flacPlayer) else PlayMode.REPEAT_ALL
                    next(flacMode)
                }
                val flacIndex = _playerState.value.currentIndex
                val flacTookOver = currentSong != null && onFlacUnsupportedPlayback?.invoke(
                    currentSong, flacIndex, flacFallbackNotice
                ) == true
                if (flacTookOver) {
                    // 已发起 MP3 档降级解析；成功则续播，失败时由 Service 调 flacFallbackNotice
                    return
                }
                // ② 无网络源（NAS/本地 FLAC 文件）⇒ 无法降级，只能提示 + 跳过
                AppLog.e("PlayerManager", "onPlayerError: FLAC 无网络源可降级，跳过本曲（${currentSong?.title ?: "?"}）")
                flacFallbackNotice()
                return
            }
            // 2026-12-26：容器/格式本机解不了（APE / WMA / AIFF…）——点播前拦截漏网时的兜底。
            // 不再给用户「播放失败: None of the available extractors ...」这种源码级英文，
            // 换成「X 格式不支持播放，已跳过」，并直接跳下一首（重解析对格式问题只会再失败一次）。
            // 2026-12-26 审阅修正：只在**后缀确实判为不支持**时才报「格式不支持」。
            // ⛔ 不能只看 isUnrecognizedFormat()：网络直链过期时服务端可能返回 HTTP 200 的
            //    错误页（HTML/JSON），Media3 的所有解封装器 sniff 失败同样会抛
            //    UnrecognizedInputFormatException —— 那属于「链接过期」，必须留给下面
            //    requestStreamUrlResolution 的重解析链自愈；否则可自愈的过期链接会被
            //    误报成「MP3 格式不支持」并直接跳歌（回归）。
            if (currentSong != null && error.isUnrecognizedFormat() &&
                AudioPlaybackSupport.isUnsupported(currentSong)
            ) {
                val label = AudioPlaybackSupport.of(currentSong).formatLabel
                val text = if (label.isBlank()) {
                    applicationContext.getString(R.string.player_error_format_unsupported_generic)
                } else {
                    applicationContext.getString(R.string.player_error_format_unsupported, label)
                }
                AppLog.e(
                    "PlayerManager",
                    "onPlayerError: unsupported format '${currentSong.title}' label=$label"
                )
                _playerError.value = text
                // ⛔ 与 FLAC 同一口径：`playerError` 这个 StateFlow 全仓无 UI 消费 ⇒ 必须走 Toast；
                // ⛔ 只提示一次（队列里连续多首不支持格式会刷屏），其余次只记日志。
                if (!formatNoticeShown) {
                    formatNoticeShown = true
                    mainHandler.post {
                        Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show()
                    }
                }
                val p = player
                val mode = if (p != null) derivePlayMode(p) else PlayMode.REPEAT_ALL
                next(mode)
                return
            }
            // 本地已下载音频文件丢失（ENOENT，2026-12-03 release 实机）：卸载重装后系统清空
            // Android/data/<pkg>/files/Music/（正常行为），「导入数据」只还原了数据库 ⇒
            // storageType=DOWNLOAD + 绝对 path 还在库、音频文件没了 ⇒ ExoPlayer 抛 FileNotFoundException。
            // 旧行为：裸抛「Source error」给用户。现兜底：
            //   ① 该歌有在线来源（networkSource≠null，meting/baidu 下载的）→ 清坏路径转在线播放；
            //   ② 无在线来源（纯 NAS/本地文件）→ 提示「文件已丢失，请重新下载」并跳下一首。
            // ⛔ 优先级必须在「streamUrl 过期重解析」之前：那一步对本地歌只会把坏 file:// 路径再填回去
            //（resolveAndPlayCurrentSong 的 isLocalSong 分支 = song.streamUrl ?: song.path），无法自愈。
            if (currentSong != null && error.isLocalFileMissing()) {
                AppLog.w("PlayerManager", "本地文件丢失: 尝试在线回退（${currentSong.title}, networkSource=${currentSong.networkSource}, idx=${_playerState.value.currentIndex}）")
                // 同步/异步失败共用同一个「无法播放」出口：提示 + 跳下一首。
                // Service 在线解析稍后失败时也会回调它，保证用户不会卡在坏路径上。
                val cannotPlayFallback: () -> Unit = {
                    _playerError.value = applicationContext.getString(R.string.player_error_local_file_missing_no_online)
                    mainHandler.post {
                        Toast.makeText(
                            applicationContext,
                            R.string.player_error_local_file_missing_no_online,
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                    val p = player
                    val mode = if (p != null) derivePlayMode(p) else PlayMode.REPEAT_ALL
                    next(mode)
                }
                val tookOver = onLocalFileMissingPlayback?.invoke(
                    currentSong, _playerState.value.currentIndex, cannotPlayFallback
                ) == true
                if (tookOver) {
                    // 已发起在线解析；解析失败时由 Service 调 cannotPlayFallback，这里不再跳歌/提示
                    return
                }
                // 无在线来源 ⇒ 同步走兜底
                AppLog.w("PlayerManager", "本地文件丢失: 无在线来源，跳过本曲（${currentSong.title}）")
                cannotPlayFallback()
                return
            }
            // 歌单导入 stub（URL 直链）播放失败（§4.1.8 (5) 回退链）：
            // stub id 在 NAS 上不存在，re-resolve 链路对它必然空转（getSongsByIds 查不到），
            // 直接回调 MainViewModel.playbackFailure → 复测可达性 → 不可达走补全链写回歌单。
            // 补全后用户重播该歌单即为真源；当前播放照常跳下一首，不卡死。
            if (currentSong != null && currentSong.id.startsWith("imported_") &&
                !currentSong.streamUrl.isNullOrBlank()
            ) {
                AppLog.w("PlayerManager", "onPlayerError: imported stub '${currentSong.title}' failed, invoking onPlaybackFailed")
                onPlaybackFailed?.invoke(currentSong)
                // 跳下一首（stub 无源可重解析；补全成功后由歌单替换生效）
                val p = player
                val mode = if (p != null) derivePlayMode(p) else PlayMode.REPEAT_ALL
                next(mode)
                return
            }
            // 播放链接可能已过期（入队时预解析的直链有时效，网络歌曲尤甚，约 5 首后集中出现）。
            // 出错时复用 onNeedResolveStreamUrl（→ ViewModel.resolveAndPlayByIndex）重新解析一次再播放；
            // 同一首歌只重试一次，若重解析后仍失败则继续自动跳下一首，避免死循环。
            if (currentSong != null && lastErrorRetryIndex != _playerState.value.currentIndex) {
                val idx = _playerState.value.currentIndex
                // P02（2026-12-12 审查）：车机/蓝牙冷启动 MainViewModel 尚未注册解析回调，
                // 此时若无任何解析路径还 return，播放器进 IDLE 静音。只有确实接管了解析才 return。
                if (requestStreamUrlResolution(idx)) {
                    AppLog.d("PlayerManager", "onPlayerError: streamUrl likely expired, re-resolving index=$idx")
                    lastErrorRetryIndex = idx
                    return
                }
            }
            // 自动跳下一首
            val p = player
            val mode = if (p != null) derivePlayMode(p) else PlayMode.REPEAT_ALL
            next(mode)
        }
    }

    // ===================== F2-4 断线续播 =====================

    /** 断网标志（NetworkMonitor 驱动）：断网期间 onPlayerError 冻结跳歌 */
    @Volatile
    var networkLost = false
        set(value) {
            field = value
            if (value) onNetworkLost?.invoke()
        }
    var onNetworkLost: (() -> Unit)? = null

    data class PrefetchFailure(val songKey: String, val title: String)

    private val _prefetchFailures = MutableSharedFlow<PrefetchFailure>(extraBufferCapacity = 4)
    val prefetchFailures: SharedFlow<PrefetchFailure> = _prefetchFailures.asSharedFlow()

    fun reportPrefetchFailure(song: Song) {
        val key = stableKeyFor(song) ?: return
        _prefetchFailures.tryEmit(PrefetchFailure(key, song.title))
    }

    /** 断点（index/positionMs/是否在播），网络恢复后 seek 回该点续播 */
    data class ResumePoint(val index: Int, val positionMs: Long, val wasPlaying: Boolean)

    @Volatile
    var pendingResume: ResumePoint? = null
        private set

    /** 记录断点（保留首个断点——断网风暴期间多次错误只记第一次） */
    private fun recordPendingResume() {
        if (pendingResume != null) return
        val p = player ?: return
        pendingResume = ResumePoint(
            index = _playerState.value.currentIndex,
            positionMs = p.currentPosition.coerceAtLeast(0),
            wasPlaying = p.playWhenReady
        )
        // 冻结态：显示缓冲中（UI 不误报错误），暂停播放器防止错误风暴
        _buffering.value = true
        _playerError.value = null
        try { p.pause() } catch (_: Exception) {}
    }

    /**
     * 网络恢复（MainViewModel.onNetworkAvailable 接线）。
     * 返回待恢复断点（调用方负责延迟 2s 去抖后 resolveAndPlay + seek 续播）；
     * 无断点返回 null。
     */
    fun onNetworkRestored(): ResumePoint? {
        networkLost = false
        // F-P06：probe_failed 只是弱网瞬时失败，恢复后允许重新探测；
        // unconfirmed_source 等确定性结论继续缓存，避免对网络歌曲反复无效请求。
        gaplessResults.entries.removeAll { it.value.reason == "probe_failed" }
        val rp = pendingResume
        pendingResume = null
        _buffering.value = false
        return rp
    }

    /** 断网进入（MainViewModel.onNetworkLost 接线） */
    fun onNetworkGone() {
        networkLost = true
    }

    fun setPlayer(exoPlayer: ExoPlayer) {
        if (!playbackScope.coroutineContext[kotlinx.coroutines.Job]!!.isActive) {
            playbackScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        }
        gaplessResults.clear()
        gaplessProbing.clear()
        // 清理旧 player
        val previous = player
        crossfadeController.abort()
        shortFadeIn.cancel()
        pendingShortFade = false
        pendingShortFadeKey = null
        previous?.removeListener(playerListener)
        progressHandler.removeCallbacks(progressUpdateRunnable)
        // N04：覆盖旧实例时对称释放。服务重建会 new 一个新 ExoPlayer，
        // 旧实现只摘 listener 不 release ⇒ 上一份 playback Looper / AudioTrack 泄漏。
        if (previous != null && previous !== exoPlayer) {
            runCatching { previous.release() }
                .onFailure { AppLog.w("PlayerManager", "setPlayer: 旧 player 释放失败", it) }
        }

        player = exoPlayer
        exoPlayer.addListener(playerListener)
        // addListener 不回放当前状态：注入时若 playWhenReady 已为 true（服务重建/状态恢复），
        // 不主动同步会让按钮图标停留在"播放"直到下一次按键。
        _wantsToPlay.value = exoPlayer.playWhenReady
        commitCurrentReplayGain()
        // 仅在播放时启动进度更新
        if (exoPlayer.isPlaying) {
            progressHandler.post(progressUpdateRunnable)
        }
        // 启动 PCM 频谱通道（唯一通道，无需音频会话；幂等）
        playerEqualizer.initSpectrumAnalyzer()
        AppLog.d("PlayerManager", "setPlayer: player initialized")
    }

    /**
     * 构建带完整 MediaMetadata 的 MediaItem，供蓝牙/锁屏/通知等系统级显示使用。
     *
     * MediaMetadata 包含 title、artist、album、artworkUri 等字段，
     * 蓝牙 AVRCP 和 MediaStyle 通知会读取这些字段显示歌曲信息和封面。
     */
    internal fun buildMediaItem(song: Song, streamUrl: String): MediaItem {
        // 空 URI 会被 DefaultDataSource 当成本地文件并在切歌前报错；静音占位让过渡回调先触发解析。
        val playableUri = streamUrl.takeIf { it.isNotBlank() }
            ?: "android.resource://${applicationContext.packageName}/${R.raw.player_pending}"
        val artworkUri = song.coverUrl?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
        val metadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist.ifBlank { null })
            .setAlbumTitle(song.album.ifBlank { null })
            .setArtworkUri(artworkUri)
            .setTrackNumber(song.trackNumber.takeIf { it > 0 })
            .setRecordingYear(song.year)
            .setGenre(song.genre)
            .build()
        return MediaItem.Builder()
            .setMediaId(song.id)
            .setUri(Uri.parse(playableUri))
            .setMediaMetadata(metadata)
            .build()
    }

    /**
     * 探测一条直链的**真实时长**（v2.39.42 第 3 轮修订）：只读到 READY 为止，不播放、不抢焦点、静音。
     *
     * 短曲重解析在换歌前用它把关：仍是 ≤60s 的「新链接」其实是同一首试听版的另一个签名地址
     * （网易云每次返回的路径都带新的日期 / 签名段，URL 指纹每次不同），必须丢弃后继续找。
     *
     * ⚠️ 只能在主线程调用。返回毫秒；探测失败 / 超时 / 时长未知一律返回 -1（调用方按未知放行）。
     */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    suspend fun probeDuration(song: Song, url: String, timeoutMs: Long = 5000L): Long {
        val ctx = applicationContext
        val extractors = androidx.media3.extractor.DefaultExtractorsFactory()
            .setMp3ExtractorFlags(
                androidx.media3.extractor.mp3.Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING or
                    androidx.media3.extractor.mp3.Mp3Extractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING
            )
        // 与主播放器同一套数据源（百度 dlink 请求头注入等）与解封装熔断
        val mediaSourceFactory = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(
            com.nasmusic.tv.backend.network.baidu.BaiduHttpDataSourceFactory.create(ctx),
            FlacGuard.extractorsFactory(extractors)
        )
        // 探测播放器不带音频 / 视频 / 字幕渲染器：只解封装读时长，不创建音轨、不出声，
        // 也就不需要写音量（主播放器音量写入只归 ReplayGainController，见 ReplayGainGateTest）。
        val silentRenderers = object : androidx.media3.exoplayer.DefaultRenderersFactory(ctx) {
            override fun buildAudioRenderers(
                context: android.content.Context,
                extensionRendererMode: Int,
                mediaCodecSelector: androidx.media3.exoplayer.mediacodec.MediaCodecSelector,
                enableDecoderFallback: Boolean,
                audioSink: androidx.media3.exoplayer.audio.AudioSink,
                eventHandler: android.os.Handler,
                eventListener: androidx.media3.exoplayer.audio.AudioRendererEventListener,
                audioRenderers: java.util.ArrayList<androidx.media3.exoplayer.Renderer>
            ) {
            }

            override fun buildVideoRenderers(
                context: android.content.Context,
                extensionRendererMode: Int,
                mediaCodecSelector: androidx.media3.exoplayer.mediacodec.MediaCodecSelector,
                enableDecoderFallback: Boolean,
                eventHandler: android.os.Handler,
                eventListener: androidx.media3.exoplayer.video.VideoRendererEventListener,
                skippedFramesBeforeDropping: Long,
                videoRenderers: java.util.ArrayList<androidx.media3.exoplayer.Renderer>
            ) {
            }

            override fun buildTextRenderers(
                context: android.content.Context,
                output: androidx.media3.exoplayer.text.TextOutput,
                looper: android.os.Looper,
                extensionRendererMode: Int,
                textRenderers: java.util.ArrayList<androidx.media3.exoplayer.Renderer>
            ) {
            }
        }
        val probe = androidx.media3.exoplayer.ExoPlayer.Builder(ctx, silentRenderers)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
        var pending: kotlinx.coroutines.CancellableContinuation<Long>? = null
        fun finish(value: Long) {
            pending?.let { c ->
                pending = null
                c.resumeWith(Result.success(value))
            }
        }
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) finish(probe.duration)
                else if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) finish(-1L)
            }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) { finish(-1L) }
        }
        try {
            probe.addListener(listener)
            probe.setMediaItem(buildMediaItem(song, url))
            probe.prepare()
            return kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
                kotlinx.coroutines.suspendCancellableCoroutine<Long> { c -> pending = c }
            } ?: -1L
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLog.e("ShortTrackReload", "probeDuration failed", e)
            return -1L
        } finally {
            probe.removeListener(listener)
            probe.release()
        }
    }

    fun playSong(displayedSong: Song) {
        val song = queueInputNormalizer?.invoke(displayedSong) ?: displayedSong
        val streamUrl = song.streamUrl ?: return
        val p = player
        if (p == null) {
            AppLog.e("PlayerManager", "playSong: player is null!")
            return
        }

        AppLog.d("PlayerManager", "playSong: ${song.title}, currentPlaying=${p.isPlaying}")
        prepareReplayGain(song)

        // P01（2026-12-12 审查）：Song 是 data class，streamUrl/resolvedQuality 都参与 equals；
        // 切音质传入的是 current.copy(...)，全等永远不命中 → 落到整队替换。改为按 id 匹配，
        // 命中后先 replaceMediaItem 换上新 URL，否则新档位不生效。
        val existingIndex = _playerState.value.queue.indexOfFirst { it.id == song.id }
        if (existingIndex >= 0) {
            // T3：三元组同帧发布（队列项 + 索引 + 当前歌曲）。
            // P1（2026-12-20 全量复审）：只改 currentSong 会让 queue[existingIndex] 留在旧档位，
            // 随后任意 transition 走 updateCurrentSongFromPlayer 用 queue[currentIndex] 把
            // 新档位（streamUrl/resolvedQuality）覆盖回旧值 ⇒ 音质徽标回退、后续切歌用旧 URL。
            // 必须把 song 写回队列同一帧，保持 currentSong === queue[currentIndex] 契约。
            _playerState.update { st ->
                val newQueue = st.queue.toMutableList()
                if (existingIndex in newQueue.indices) newQueue[existingIndex] = song
                st.copy(queue = newQueue, currentIndex = existingIndex, currentSong = song)
            }
            try {
                p.replaceMediaItem(existingIndex, buildMediaItem(song, streamUrl))
                p.seekTo(existingIndex, 0)
                p.play()
                AppLog.d("PlayerManager", "playSong: seeking to existing queue item $existingIndex")
            } catch (e: Exception) {
                AppLog.e("PlayerManager", "playSong seek failed", e)
            }
        } else {
            // New song — replace queue with single item and preload next if available
            _playerState.update { it.copy(queue = listOf(song), currentIndex = 0, currentSong = song) }
            val mediaItem = buildMediaItem(song, streamUrl)
            try {
                p.setMediaItem(mediaItem)
                // Preload next item if this song is in a known queue context
                p.prepare()
                p.play()
                AppLog.d("PlayerManager", "playSong: playing ${song.title}")
            } catch (e: Exception) {
                AppLog.e("PlayerManager", "playSong failed", e)
            }
        }
        // Initialize duration from API data; player.duration may return
        // C.TIME_UNSET if the stream format lacks duration metadata.
        commitCurrentReplayGain()
        if (song.durationMs > 0) _duration.value = song.durationMs
    }

    fun playQueue(displayedSongs: List<Song>, startIndex: Int = 0) {
        val songs = queueInputNormalizer?.let { normalize -> displayedSongs.map(normalize) } ?: displayedSongs
        if (songs.isEmpty()) return
        val p = player
        if (p == null) {
            AppLog.e("PlayerManager", "playQueue: player is null!")
            return
        }

        val safeStart = startIndex.coerceIn(0, songs.lastIndex)
        val currentSong = songs[safeStart]
        val needsResolution = currentSong.streamUrl.isNullOrBlank()

        // T3：三元组同帧发布（队列 + 索引 + 当前歌曲）——setMediaItems 后
        // ExoPlayer currentMediaItemIndex 同步等于 safeStart，直接取队列元素。
        _playerState.update {
            it.copy(queue = songs, currentIndex = safeStart, currentSong = currentSong)
        }

        val mediaItems = songs.map { song ->
            buildMediaItem(song, song.streamUrl ?: "")
        }

        try {
            p.setMediaItems(mediaItems, safeStart, 0)
            if (needsResolution) {
                AppLog.w("PlayerManager", "playQueue: start song unresolved, resolving index=$safeStart '${currentSong.title}'")
                requestStreamUrlResolution(safeStart)
            } else {
                p.prepare()
                if (!suppressPlayback) p.play()
                AppLog.d("PlayerManager", "playQueue: playing ${songs.size} songs, start=$safeStart")
            }
        } catch (e: Exception) {
            AppLog.e("PlayerManager", "playQueue failed", e)
        }

        commitCurrentReplayGain()
        gaplessResults.clear()
        gaplessProbing.clear()
        songs.getOrNull(safeStart + 1)?.let(::prepareReplayGain)

        // 从歌曲数据初始化时长（player.duration 可能返回 C.TIME_UNSET）
        if (currentSong != null && currentSong.durationMs > 0) {
            _duration.value = currentSong.durationMs
        }
    }

    /**
     * Android Auto / 车机场景：外部控制器（Media3 MediaSession）设置了播放列表后，
     * **仅同步 PlayerManager 的状态镜像，不触碰 player**。
     *
     * ## 为什么不能直接调 playQueue()
     *
     * Media3 会用 `MediaLibrarySession.Callback.onSetMediaItems` 的**返回值**去设置 player
     * （内部经 MediaUtils.setMediaItemsWithStartIndexAndPosition → player.setMediaItems()）。
     * 若本方法内再调 playQueue()（其内部同样 setMediaItems），会造成重复设置。
     * 因此这里只同步 _playerState，player 交给 Media3 处理。
     *
     * ## 为什么必须同步
     *
     * _playerState 的 T3 三元组（queue/currentIndex/currentSong）是项目内的队列真相源；
     * 而 1000ms 进度轮询只更新 _progress/_duration，**不会**修正 queue —— 若此处不同步，
     * 车机点歌后会出现「UI 显示的歌与实际播放的歌不一致」。
     *
     * T3 三元组按项目约定在**同一次** update{} 中发布。
     *
     * @param songs 已按 mediaId 还原的歌曲列表（与 Media3 将要设置的列表一致）
     * @param startIndex 起始索引，越界时收敛到合法范围
     */
    fun syncQueueFromExternal(songs: List<Song>, startIndex: Int) {
        if (songs.isEmpty()) {
            AppLog.w("PlayerManager", "syncQueueFromExternal: empty songs, ignored")
            return
        }
        val safeIndex = startIndex.coerceIn(0, songs.lastIndex)
        _playerState.update {
            it.copy(queue = songs, currentIndex = safeIndex, currentSong = songs.getOrNull(safeIndex))
        }
        songs.getOrNull(safeIndex)?.let { if (it.durationMs > 0) _duration.value = it.durationMs }
        AppLog.d("PlayerManager", "syncQueueFromExternal: ${songs.size} songs, start=$safeIndex")
    }

    /**
     * 回写队列中指定位置歌曲的 streamUrl（Android Auto 兜底解析用）。
     *
     * 场景：车机播放队列中的网络歌曲时，若 onAddMediaItems 的批量解析因超时未拿到 URL，
     * 由 PlaybackService 侧的无 UI 兜底逻辑解析成功后回写本方法。
     *
     * 只改队列中该条目的 streamUrl，不动 currentIndex/currentSong（保持 T3 一致性）。
     */
    fun updateStreamUrl(index: Int, url: String) {
        if (url.isBlank()) return
        val q = _playerState.value.queue.toMutableList()
        val song = q.getOrNull(index) ?: return
        if (song.streamUrl == url) return
        q[index] = song.copy(streamUrl = url)
        _playerState.update { it.copy(queue = q) }
        AppLog.d("PlayerManager", "updateStreamUrl[$index]: ${song.title}")
    }

    /**
     * 用队列中该位置（已带 streamUrl）的歌曲替换对应 MediaItem 并续播。
     *
     * 供 streamUrl 异步解析完成后的续播使用（`PlaybackService` 的无 UI 解析路径，A-13）。
     * 调用前应先用 [updateStreamUrl] 回写 URL，否则本方法直接返回。
     *
     * ⚠️ 这里**不能**用 `setMediaItem(item, index)` —— ExoPlayer 的
     * `setMediaItem(MediaItem, long)` 第二个参数是**起始播放位置（ms）**，不是索引；
     * 传 Int 索引会编译失败（重载只有 `(MediaItem, long)` 与 `(MediaItem, boolean)`），
     * 即便强转成 Long 也只是「从第 N 毫秒开始播当前这一首」，语义完全不同。
     * 正确做法是 [replaceMediaItem] 原地换掉该位置 + [seekTo] 定位。
     */
    fun replayAt(index: Int, autoPlay: Boolean = true) {
        val p = player ?: return
        val song = _playerState.value.queue.getOrNull(index) ?: return
        val url = song.streamUrl?.takeIf { it.isNotBlank() } ?: return
        prepareReplayGain(song)
        commitCurrentReplayGain()
        runCatching {
            if (index < p.mediaItemCount) {
                p.replaceMediaItem(index, buildMediaItem(song, url))
            } else {
                // 播放器尚未装载队列（例如 Media3 侧 setMediaItems 失败）→ 用整个队列兜底重建
                p.setMediaItems(
                    _playerState.value.queue.map { buildMediaItem(it, it.streamUrl ?: "") }
                )
            }
            p.seekTo(index, 0L)
            p.prepare()
            if (autoPlay) p.play()
        }.onFailure { AppLog.w(TAG, "replayAt($index) failed", it) }
    }

    /**
     * 追加歌曲到队列末尾（随心听续播 / 各页面批量「加入队列」）。
     *
     * 全仓唯一的入队去重口径在 [QueueAddition.compute]：按 id 跳过已在队列中的歌曲，
     * 并对入参自身去重、保持原顺序。这样队列不产生重复 id，
     * UI 的 `isInQueue` 布尔与 `removeSongFromQueue(indexOfFirst)` 才与实际内容一致。
     * 只追加，不切换当前歌曲，不触发播放。
     */
    /**
     * @return 实际追加的条数（去重后）。G1-07：随心听续播依赖它区分「加了」与
     *         「全部已在队列中」，否则小曲库时会每 5 秒白拉一次 20 首。
     */
    fun addToQueue(displayedSongs: List<Song>): Int {
        val songs = queueInputNormalizer?.let { normalize -> displayedSongs.map(normalize) } ?: displayedSongs
        if (songs.isEmpty()) return 0
        val currentQueue = _playerState.value.queue
        val toAdd = QueueAddition.compute(currentQueue, songs)
        if (toAdd.isEmpty()) return 0
        _playerState.update { it.copy(queue = currentQueue + toAdd) }
        val p = player ?: return toAdd.size
        // G1-01：同上 —— 播放器未装载队列时只更新镜像，避免索引错位。
        if (p.mediaItemCount == 0 && currentQueue.isNotEmpty()) return toAdd.size
        val mediaItems = toAdd.map { buildMediaItem(it, it.streamUrl ?: "") }
        try {
            p.addMediaItems(mediaItems)
        } catch (e: Exception) {
            AppLog.e("PlayerManager", "addToQueue failed", e)
        }
        return toAdd.size
    }

    /**
     * 播放/暂停切换。
     *
     * 判据用用户意图 [wantsToPlay]（playWhenReady）而非实际出声状态 isPlaying：
     * BUFFERING 期间 ExoPlayer isPlaying=false 但用户已点过播放，再点应暂停；
     * 原实现读 isPlaying 会误判为"未在播放"而再次 play()，导致缓冲中无法暂停。
     *
     * @return true 已执行切换；false 被抑制(MTV)或 player 未就绪，
     *         调用方可据此给出"播放器未就绪"提示，避免静默无反馈。
     */
    fun playPause(): Boolean {
        if (suppressPlayback) {
            AppLog.d("PlayerManager", "playPause: suppressed (MTV mode)")
            return false
        }
        val p = player ?: run {
            AppLog.e("PlayerManager", "playPause: player is null (service not ready)")
            return false
        }
        val shouldPause = p.playWhenReady
        AppLog.d("PlayerManager", "playPause: playWhenReady=$shouldPause, isPlaying=${p.isPlaying}, state=${p.playbackState}")
        if (shouldPause) {
            p.pause()
            AppLog.d("PlayerManager", "playPause: paused")
        } else {
            p.play()
            AppLog.d("PlayerManager", "playPause: playing")
        }
        return true
    }

    /** 播放器是否已注入（服务已就绪）。供 UI 在点击前判断，避免静默无反馈。 */
    fun isPlayerReady(): Boolean = player != null

    /**
     * 停止播放并复位到曲首（媒体键 STOP 语义，区别于暂停）。
     *
     * ExoPlayer.stop() 会把 playbackState 置回 IDLE 并释放解码资源，
     * 之后 play() 无法直接恢复（需 setMediaItems + prepare）。
     * 这里用 pause + seekTo(0) 实现"停止并回到开头"：状态保持 READY，
     * 再次点击播放可立即从头播放，同时不释放资源。
     */
    fun stop() {
        if (suppressPlayback) {
            AppLog.d("PlayerManager", "stop: suppressed (MTV mode)")
            return
        }
        val p = player ?: run {
            AppLog.e("PlayerManager", "stop: player is null")
            return
        }
        p.pause()
        p.seekTo(0L)
        _progress.value = 0L
        AppLog.d("PlayerManager", "stop: paused and rewound to 0")
    }

    /**
     * 判断 ExoPlayer 是否处于"play() 无效"的状态（需重新解析/加载媒体）。
     *
     * - STATE_IDLE：未 prepare 或媒体为空（streamUrl 过期/未解析后 setMediaItem 失败）
     * - STATE_ENDED：播放已结束（旧 URL 播完）
     * 这两种状态下调 play() 无效，应触发重新解析 streamUrl。
     */
    fun isPlayerInactive(): Boolean {
        val p = player ?: return true
        return p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED
    }

    /** 暂停主播放器（无条件设 playWhenReady=false，避免 BUFFERING 时 isPlaying=false 跳过暂停） */
    fun pause() {
        crossfadeController.abort()
        player?.pause()
        AppLog.d("PlayerManager", "pause: playWhenReady=${player?.playWhenReady}")
    }

    /** 恢复主播放器播放；MTV 模式下 suppressPlayback=true 时跳过（防混音） */
    fun resume() {
        if (suppressPlayback) {
            AppLog.d("PlayerManager", "resume: suppressed")
            return
        }
        player?.let {
            if (!it.isPlaying && it.playbackState != Player.STATE_IDLE) {
                it.play()
                AppLog.d("PlayerManager", "resume: playing")
            }
        }
    }

    /**
     * 预览下一首歌曲（不推进队列、不触碰 ExoPlayer）。
     * 供 MTV 连播模式预搜下一首 MV 使用。
     */
    fun peekNextSong(playMode: PlayMode): Song? {
        val queue = _playerState.value.queue
        if (queue.isEmpty()) return null
        val currentIdx = _playerState.value.currentIndex
        return when (playMode) {
            PlayMode.SHUFFLE -> {
                if (queue.size == 1) null
                else queue.filterIndexed { i, _ -> i != currentIdx }.random()
            }
            PlayMode.REPEAT_ONE -> {
                val nextIdx = currentIdx + 1
                if (nextIdx < queue.size) queue[nextIdx] else queue.getOrNull(0)
            }
            else -> {
                val nextIdx = currentIdx + 1
                when {
                    nextIdx < queue.size -> queue[nextIdx]
                    playMode == PlayMode.REPEAT_ALL -> queue.getOrNull(0)
                    else -> null
                }
            }
        }
    }

    /**
     * 静默推进队列索引（更新 _currentIndex + _currentSong，不触碰 ExoPlayer、不触发播放）。
     * 供 MTV 连播模式：MV 播完时推进歌曲索引，主播放器保持暂停，退出时 syncAndPlayCurrent 同步。
     * @return 推进后的歌曲；null 表示队列末尾（SEQUENTIAL 模式）无法推进
     */
    fun advanceIndexSilently(playMode: PlayMode): Song? {
        val queue = _playerState.value.queue
        if (queue.isEmpty()) return null
        val currentIdx = _playerState.value.currentIndex
        val nextIdx = when (playMode) {
            PlayMode.SHUFFLE -> {
                if (queue.size == 1) return null
                (0 until queue.size).filter { it != currentIdx }.random()
            }
            PlayMode.REPEAT_ONE -> {
                val i = currentIdx + 1
                if (i < queue.size) i else return null
            }
            else -> {
                val i = currentIdx + 1
                when {
                    i < queue.size -> i
                    playMode == PlayMode.REPEAT_ALL -> 0
                    else -> return null
                }
            }
        }
        _playerState.update { it.copy(currentIndex = nextIdx, currentSong = queue[nextIdx]) }
        val song = queue[nextIdx]
        AppLog.d("PlayerManager", "advanceIndexSilently: $currentIdx -> $nextIdx '${song.title}'")
        return song
    }

    /**
     * 静默回退队列索引（MTV 页面"上一首"按钮用）。
     * @return 回退后的歌曲；null 表示已在队列首位（非 REPEAT_ALL 模式）无法回退
     */
    fun advanceIndexBackward(playMode: PlayMode): Song? {
        val queue = _playerState.value.queue
        if (queue.isEmpty()) return null
        val currentIdx = _playerState.value.currentIndex
        val prevIdx = when {
            currentIdx > 0 -> currentIdx - 1
            playMode == PlayMode.REPEAT_ALL -> queue.size - 1
            else -> return null
        }
        _playerState.update { it.copy(currentIndex = prevIdx, currentSong = queue[prevIdx]) }
        val song = queue[prevIdx]
        AppLog.d("PlayerManager", "advanceIndexBackward: $currentIdx -> $prevIdx '${song.title}'")
        return song
    }

    /**
     * 加载并播放当前索引处的歌曲（退出 MTV 模式时同步主播放器用）。
     * 网络歌曲（streamUrl 为空）触发 onNeedResolveStreamUrl 由 ViewModel 异步解析。
     */
    fun syncAndPlayCurrent() {
        val queue = _playerState.value.queue
        val index = _playerState.value.currentIndex
        val song = queue.getOrNull(index) ?: return
        val p = player ?: return

        _playerState.update { it.copy(currentSong = song) }
        if (song.durationMs > 0) _duration.value = song.durationMs

        val streamUrl = song.streamUrl
        if (streamUrl.isNullOrBlank()) {
            AppLog.d("PlayerManager", "syncAndPlayCurrent: network song, trigger resolve for '${song.title}'")
            requestStreamUrlResolution(index)
        } else {
            try {
                // 恢复完整队列并 seek 到当前索引（不能用 setMediaItem 替换为单曲，
                // 否则 ExoPlayer currentMediaItemIndex=0，updateCurrentSongFromPlayer 会把 _currentIndex 覆盖回 0，
                // 且 seekToNextMediaItem 无处可跳 -> 退出 MTV 后切歌乱套）
                val mediaItems = queue.map { buildMediaItem(it, it.streamUrl ?: "") }
                p.setMediaItems(mediaItems, index, 0)
                p.prepare()
                if (!suppressPlayback) p.play()
                AppLog.d("PlayerManager", "syncAndPlayCurrent: playing '${song.title}' at index=$index queueSize=${queue.size}")
            } catch (e: Exception) {
                AppLog.e("PlayerManager", "syncAndPlayCurrent failed", e)
            }
        }
    }

    /**
     * 出错恢复专用的手动切歌（IDLE 状态安全网）。
     *
     * 出错后 ExoPlayer 处于 STATE_IDLE，seekToNextMediaItem() 既不触发
     * onMediaItemTransition（索引/空 URL 检测全部失效），也不会重新 prepare，
     * 播放器会静默停在原地（用户症状：某首歌跳过后，下一首不自动播放）。
     * 此方法手动同步索引并恢复播放：
     * - 目标歌曲 streamUrl 为空（网络歌曲懒加载）→ 暂停并触发 onNeedResolveStreamUrl 解析
     * - 否则 seekTo + prepare + play（IDLE 下的标准恢复路径）
     */
    fun transitionToIndex(index: Int) {
        crossfadeController.abort()
        shortFadeIn.cancel()
        pendingShortFade = false
        pendingShortFadeKey = null
        val p = player ?: return
        val queue = _playerState.value.queue
        if (index !in queue.indices) return
        val song = queue[index]
        _playerState.update { it.copy(currentIndex = index, currentSong = song) }
        prepareReplayGain(song)
        commitCurrentReplayGain()
        if (song.durationMs > 0) _duration.value = song.durationMs
        if (song.streamUrl.isNullOrBlank()) {
            AppLog.d("PlayerManager", "transitionToIndex: empty streamUrl at $index '${song.title}', resolving")
            p.pause()
            requestStreamUrlResolution(index)
            return
        }
        try {
            p.seekTo(index, 0)
            p.prepare()
            if (!suppressPlayback) p.play()
            AppLog.d("PlayerManager", "transitionToIndex: playing '${song.title}' at index=$index")
        } catch (e: Exception) {
            AppLog.e("PlayerManager", "transitionToIndex failed", e)
        }
    }

    /**
     * ExoPlayer 是否处于 IDLE（出错后未恢复）状态。
     * IDLE 下 next()/previous() 不能依赖 seekToNextMediaItem 的过渡回调，
     * 需走 transitionToIndex 手动恢复。
     */
    private fun isIdle(): Boolean = player?.playbackState == Player.STATE_IDLE

    private fun randomIdleTarget(): Int? {
        val queueSize = _playerState.value.queue.size
        if (queueSize == 0) return null
        val available = (0 until queueSize).filter { it !in shuffleHistory }
        if (available.isEmpty()) shuffleHistory.clear()
        return (0 until queueSize).filter { it !in shuffleHistory }.randomOrNull()
            ?: ((_playerState.value.currentIndex + 1) % queueSize)
    }

    fun next(playMode: PlayMode) {
        val p = player ?: return
        // F2-5：手动切歌立即中断进行中的 crossfade（不做优雅等待）
        crossfadeController.abort()
        shortFadeIn.cancel()
        pendingShortFade = false
        pendingShortFadeKey = null
        // 出错恢复路径：IDLE 下 seekToNextMediaItem 不触发过渡回调也不 prepare，
        // 统一走手动恢复（含空 URL 网络歌曲的解析触发）
        if (isIdle()) {
            val target = if (playMode == PlayMode.SHUFFLE) {
                randomIdleTarget()
            } else {
                adjacentIndex(
                    _playerState.value.queue.size,
                    _playerState.value.currentIndex,
                    playMode,
                    previous = false
                )
            } ?: return
            if (playMode == PlayMode.SHUFFLE) shuffleHistory.add(target)
            transitionToIndex(target)
            return
        }
        when (playMode) {
            PlayMode.SHUFFLE -> playRandom()
            PlayMode.REPEAT_ONE -> {
                // 用户主动按"下一首"时，跳到下一首（而非重播当前）
                val nextIndex = _playerState.value.currentIndex + 1
                // P1-7 修复（2026-09-16）：T3 三元组要求同帧发布——只改 currentIndex 会让
                // UI 集中订阅点短暂读到「新索引 + 旧歌名」中间态（依赖后续
                // onMediaItemTransition 补齐）。改为与队列元素同帧 copy。
                val queue = _playerState.value.queue
                if (nextIndex < queue.size) {
                    _playerState.update { it.copy(currentIndex = nextIndex, currentSong = queue[nextIndex]) }
                    p.seekTo(nextIndex, 0)
                    if (!suppressPlayback) p.play()
                } else {
                    // 队列末尾，回到第一首
                    _playerState.update { it.copy(currentIndex = 0, currentSong = queue.firstOrNull()) }
                    p.seekTo(0, 0)
                    if (!suppressPlayback) p.play()
                }
            }
            else -> {
                val nextIndex = _playerState.value.currentIndex + 1
                if (nextIndex < _playerState.value.queue.size) {
                    p.seekToNextMediaItem()
                } else if (playMode == PlayMode.REPEAT_ALL) {
                    // P1-7 修复（2026-09-16）：回卷第一首同帧发布三元组
                    // （原先只 seekTo，依赖 transition 回调补齐 currentSong）
                    _playerState.update {
                        it.copy(currentIndex = 0, currentSong = it.queue.firstOrNull())
                    }
                    p.seekTo(0, 0)
                }
            }
        }
    }

    fun previous(playMode: PlayMode) {
        // F2-5：手动切歌立即中断 crossfade
        crossfadeController.abort()
        shortFadeIn.cancel()
        pendingShortFade = false
        pendingShortFadeKey = null
        // 出错恢复路径：IDLE 下 seekToPreviousMediaItem 不触发过渡回调也不 prepare
        if (isIdle()) {
            val target = if (playMode == PlayMode.SHUFFLE) {
                randomIdleTarget()
            } else {
                adjacentIndex(
                    _playerState.value.queue.size,
                    _playerState.value.currentIndex,
                    playMode,
                    previous = true
                )
            } ?: return
            if (playMode == PlayMode.SHUFFLE) shuffleHistory.add(target)
            transitionToIndex(target)
            return
        }
        when (playMode) {
            PlayMode.SHUFFLE -> playRandom()
            else -> {
                val prevIndex = _playerState.value.currentIndex - 1
                if (prevIndex >= 0) {
                    player?.seekToPreviousMediaItem()
                } else if (playMode == PlayMode.REPEAT_ALL) {
                    player?.seekTo(_playerState.value.queue.size - 1, 0)
                }
            }
        }
    }

    fun seekTo(positionMs: Long) {
        crossfadeController.abort()
        shortFadeIn.cancel()
        pendingShortFade = false
        pendingShortFadeKey = null
        AppLog.d("NASMusic", "seekTo: position=$positionMs, player=${player != null}, state=${player?.playbackState}")
        seekPending = true
        // 先移除上一次未触发的兜底 timeout，避免重复清除
        progressHandler.removeCallbacks(seekTimeoutRunnable)
        player?.seekTo(positionMs)
        _progress.value = positionMs
        AppLog.d("NASMusic", "seekTo: after seek, player.currentPosition=${player?.currentPosition}, seekPending=$seekPending")
        // 兜底：1 秒后清除 seekPending（正常路径由 onPositionDiscontinuity(SEEK) 立即清除）
        progressHandler.postDelayed(seekTimeoutRunnable, 1000)
    }

    /**
     * 设置 ExoPlayer 的播放模式（重复/随机）。
     * @param mode 不存储状态，只应用 ExoPlayer 设置
     */
    fun applyPlayMode(mode: PlayMode) {
        if (crossfadeController.isFading()) crossfadeController.abort()
        player?.shuffleModeEnabled = (mode == PlayMode.SHUFFLE)
        player?.repeatMode = when (mode) {
            PlayMode.REPEAT_ONE -> Player.REPEAT_MODE_ONE
            PlayMode.REPEAT_ALL -> Player.REPEAT_MODE_ALL
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /**
     * 追加单曲到队尾，去重口径与 [addToQueue] 一致（按 id，见 [QueueAddition.compute]）。
     *
     * ⚠️ 旧实现要求 player 已有 currentMediaItem 才写 ExoPlayer ⇒
     * 尚未起播、或 restoreQueue 因空 streamUrl 跳过 prepare 时，
     * 歌曲只进 StateFlow 镜像、不进实际播放列表：队列页看得见却切歌切不到。
     * 现在只要 player 存在就 addMediaItem（不会触发播放）；未 prepare 时该条目
     * 会在后续 setMediaItems 中被整体覆盖，不会重复。
     */
    fun addToQueue(displayedSong: Song) {
        val song = queueInputNormalizer?.invoke(displayedSong) ?: displayedSong
        val currentQueue = _playerState.value.queue
        if (QueueAddition.compute(currentQueue, listOf(song)).isEmpty()) return
        _playerState.update { it.copy(queue = currentQueue + song) }
        val p = player ?: return
        // G1-01：播放器尚未装载队列时（mediaItemCount == 0 而镜像队列非空 —— 冷启动恢复
        // 队列因空 streamUrl 跳过 prepare 时的常态），⛔ 不要单独 addMediaItem：
        // 向空播放列表加第一项会让 currentMediaItemIndex 变 0 并触发
        // onMediaItemTransition，把 currentIndex 覆盖成 0、与镜像队列索引错位。
        // 该条目会随后续 setMediaItems 整队装载。
        if (p.mediaItemCount == 0 && currentQueue.isNotEmpty()) return
        try {
            p.addMediaItem(buildMediaItem(song, song.streamUrl ?: ""))
        } catch (e: Exception) {
            AppLog.e("PlayerManager", "addToQueue(song) failed", e)
        }
    }

    /**
     * 替换队列中指定 id 的歌曲（导入 stub 补全后刷新队列，使 UI source badge 立即更新）。
     * 不触发 ExoPlayer 重新播放——只更新内存中的 StateFlow 队列快照。
     * 若替换的是当前播放歌曲，也同步更新 currentSong。
     */
    fun replaceSongInQueue(oldSongId: String, newSong: Song) {
        _playerState.update { st ->
            val idx = st.queue.indexOfFirst { it.id == oldSongId }
            if (idx < 0) return@update st
            val newQueue = st.queue.toMutableList()
            newQueue[idx] = newSong
            val newCurrent = if (st.currentIndex == idx) newSong else st.currentSong
            st.copy(queue = newQueue, currentSong = newCurrent)
        }
    }

    /** 跳转到队列指定索引并播放（手机遥控用） */
    fun playAt(index: Int) {
        crossfadeController.abort()
        shortFadeIn.cancel()
        pendingShortFade = false
        pendingShortFadeKey = null
        val p = player ?: return
        val queue = _playerState.value.queue
        if (index !in queue.indices) return
        _playerState.update { it.copy(currentIndex = index, currentSong = queue[index]) }
        if (queue[index].durationMs > 0) _duration.value = queue[index].durationMs
        try {
            p.seekTo(index, 0)
            p.play()
            AppLog.d("PlayerManager", "playAt: $index '${queue[index].title}'")
        } catch (e: Exception) {
            AppLog.e("PlayerManager", "playAt failed", e)
        }
    }

    /** 移动队列顺序（手机遥控用） */
    fun moveQueueItem(from: Int, to: Int) {
        val queue = _playerState.value.queue.toMutableList()
        if (from !in queue.indices || to !in queue.indices || from == to) return
        val item = queue.removeAt(from)
        queue.add(to, item)
        val currentIdx = _playerState.value.currentIndex
        // T3：队列与索引同帧发布
        _playerState.update {
            it.copy(
                queue = queue,
                currentIndex = when {
                    from == currentIdx -> to
                    from < currentIdx && to >= currentIdx -> currentIdx - 1
                    from > currentIdx && to <= currentIdx -> currentIdx + 1
                    else -> currentIdx
                }
            )
        }
        try { player?.moveMediaItem(from, to) } catch (e: Exception) {
            AppLog.e("PlayerManager", "moveQueueItem failed", e)
        }
    }

    fun removeFromQueue(index: Int) {
        val p = player ?: return
        val state = _playerState.value
        if (index < 0 || index >= state.queue.size) return

        val wasPlaying = p.isPlaying
        // P2-10 修复（2026-09-16）：索引/当前曲目调整抽成纯函数 [computeQueueRemoval]
        // （便于对边界做单测），并对「移除正在播放的项」显式 seekTo 对齐 ExoPlayer。
        // 原实现只改 currentIndex、依赖 onMediaItemTransition 补齐 currentSong；
        // 移除**末尾**正在播放项时 ExoPlayer 会直接进入 STATE_ENDED，随后
        // onPlaybackEnded 的 REPEAT_ALL 分支看到 currentIndex == size-1 便 seekTo(0)，
        // 跳到不该跳的歌（用户预期是继续播新队尾/停止）。
        val r = computeQueueRemoval(state.queue, state.currentIndex, index)
        _playerState.update {
            it.copy(
                queue = r.queue,
                currentIndex = r.currentIndex,
                currentSong = r.queue.getOrNull(r.currentIndex)
            )
        }
        p.removeMediaItem(index)
        // r.seekTo 非 null ⇔ 移除的是当前播放项且队列仍非空 → 必须显式对齐
        r.seekTo?.let { target ->
            p.seekTo(target, 0)
            if (wasPlaying) p.play()
        }
    }

    /**
     * 按 song.id 从队列中移除（用于歌曲列表页的「加入队列」按钮切换）
     *
     * 若队列中存在同 id 歌曲，移除第一个匹配项并返回 true；否则返回 false。
     * 不移除当前正在播放的歌曲（避免误中断播放），若匹配的是当前歌曲则跳过并返回 false。
     */
    fun removeSongFromQueue(song: Song): Boolean {
        val currentQueue = _playerState.value.queue.toMutableList()
        val targetIndex = currentQueue.indexOfFirst { it.id == song.id }
        if (targetIndex < 0) return false
        // 不移除当前正在播放的歌曲
        if (targetIndex == _playerState.value.currentIndex) return false
        removeFromQueue(targetIndex)
        return true
    }

    /**
     * 移动队列中的曲目位置
     * @param fromIndex 当前索引
     * @param toIndex 目标索引
     * @return 移动是否成功
     */
    fun moveItem(fromIndex: Int, toIndex: Int): Boolean {
        val currentQueue = _playerState.value.queue.toMutableList()
        if (fromIndex !in currentQueue.indices || toIndex !in currentQueue.indices) return false
        val item = currentQueue.removeAt(fromIndex)
        currentQueue.add(toIndex, item)

        // 同步更新 ExoPlayer 内部队列
        try {
            player?.moveMediaItem(fromIndex, toIndex)
        } catch (e: Exception) {
            AppLog.e("PlayerManager", "moveMediaItem failed", e)
        }

        // T3：队列与索引同帧发布
        // 调整 currentIndex 以跟随当前播放曲目
        val ci = _playerState.value.currentIndex
        _playerState.update {
            it.copy(
                queue = currentQueue,
                currentIndex = when {
                    fromIndex == ci -> toIndex
                    fromIndex < ci && toIndex >= ci -> ci - 1
                    fromIndex > ci && toIndex <= ci -> ci + 1
                    else -> ci
                }
            )
        }

        AppLog.d("PlayerManager", "moveItem: $fromIndex → $toIndex, currentIndex=${_playerState.value.currentIndex}")
        return true
    }

    fun clearQueue() {
        val p = player
        _playerState.update { it.copy(queue = emptyList(), currentIndex = 0, currentSong = null) }
        _progress.value = 0
        _duration.value = 0
        p?.clearMediaItems()
        p?.stop()
    }

    /**
     * 恢复上次播放队列（恢复 UI 状态 + 加载到 ExoPlayer，但不自动播放）
     *
     * 应用启动时从持久化存储恢复队列：
     * 1. 设置 _queue / _currentIndex / _currentSong（UI 状态）
     * 2. 将 MediaItem 加载到 ExoPlayer 并 prepare（使 ExoPlayer 处于"已准备"状态）
     * 3. 不调用 play（用户点击播放时才启动播放）
     *
     * - NAS 歌曲的 streamUrl 需要后端连接后由 MainViewModel 更新并重新 prepare
     * - 网络歌曲的 streamUrl 在播放时由 NetworkMusicManager.resolvePlayUrl() 解析
     * - streamUrl 为空的歌曲使用静音占位，更新后重新 prepare
     *
     * @param songs 队列歌曲列表
     * @param currentIndex 当前播放索引
     */
    fun restoreQueue(displayedSongs: List<Song>, currentIndex: Int) {
        val songs = queueInputNormalizer?.let { normalize -> displayedSongs.map(normalize) } ?: displayedSongs
        if (songs.isEmpty()) return
        val safeIndex = currentIndex.coerceIn(0, songs.lastIndex)
        // T3：三元组同帧发布
        _playerState.update { it.copy(queue = songs, currentIndex = safeIndex, currentSong = songs[safeIndex]) }

        // 仅当当前歌曲有有效的 streamUrl 时，才加载 MediaItems 并 prepare
        // 网络歌曲的 streamUrl 为空（持久化时置空），此时不应调用 prepare，
        // 否则 ExoPlayer 会因空 URI 进入错误状态并触发 onPlayerError 级联跳歌。
        // 网络歌曲的 streamUrl 在用户按播放时由 resolveAndPlayCurrentSong() 解析。
        val currentSong = songs[safeIndex]
        val p = player
        if (p != null && !currentSong.streamUrl.isNullOrBlank()) {
            val mediaItems = songs.map { song ->
                buildMediaItem(song, song.streamUrl ?: "")
            }
            try {
                p.setMediaItems(mediaItems, safeIndex, 0)
                p.prepare()
                AppLog.d("PlayerManager", "restoreQueue: prepared ${songs.size} songs, start=$safeIndex (not playing)")
            } catch (e: Exception) {
                AppLog.e("PlayerManager", "restoreQueue: prepare failed", e)
            }
        } else {
            AppLog.d("PlayerManager", "restoreQueue: skipped prepare (current song streamUrl is empty, index=$safeIndex)")
        }
    }

    /**
     * 播放结束时根据当前 ExoPlayer 的重复/随机模式决定下一个操作。
     * playMode 从 ExoPlayer 的 repeatMode + shuffleModeEnabled 推导。
     */
    fun onPlaybackEnded() {
        val p = player ?: return
        val playMode = derivePlayMode(p)
        when (playMode) {
            PlayMode.REPEAT_ONE -> {
                p.seekTo(0)
                p.play()
            }
            PlayMode.REPEAT_ALL -> {
                // P1-7 修复（2026-09-16）：原实现 playQueue(queue, 0) 整队重放，
                // 若此刻队列已被用户增删（快照过期）会把用户操作回滚；
                // 队列本身未变，直接 seekTo(0) 回卷即可，三元组同帧发布。
                val st = _playerState.value
                if (st.queue.isNotEmpty() && st.currentIndex >= st.queue.size - 1) {
                    _playerState.update { it.copy(currentIndex = 0, currentSong = it.queue.firstOrNull()) }
                    p.seekTo(0, 0)
                    p.play()
                }
            }
            PlayMode.SHUFFLE -> playRandom()
            else -> { /* Stop */ }
        }
    }

    /**
     * 从 ExoPlayer 的当前状态推导 [PlayMode]。
     * 不存储状态，只读取 ExoPlayer 当前值。
     */
    fun derivePlayMode(p: ExoPlayer): PlayMode = when {
        p.shuffleModeEnabled -> PlayMode.SHUFFLE
        p.repeatMode == Player.REPEAT_MODE_ONE -> PlayMode.REPEAT_ONE
        p.repeatMode == Player.REPEAT_MODE_ALL -> PlayMode.REPEAT_ALL
        else -> PlayMode.SEQUENTIAL
    }

    private fun playRandom() {
        val p = player ?: return
        val queueSize = _playerState.value.queue.size
        if (queueSize == 0) return

        // 如果所有歌曲都已播放过，清空历史
        if (shuffleHistory.size >= queueSize) {
            shuffleHistory.clear()
        }

        // 排除已播放的
        val available = (0 until queueSize).filter { it !in shuffleHistory }
        if (available.isEmpty()) {
            shuffleHistory.clear()
            val available2 = (0 until queueSize).toList()
            val randomIndex = available2.random()
            shuffleHistory.add(randomIndex)
            // M05：⛔ 不能只写索引 —— PlayerState 的契约是「queue / currentIndex /
            // currentSong 同帧发布」，只改索引会让 UI 读到「新索引 + 旧歌名」的错帧
            // （随机播放的 next / onPlaybackEnded 都走这里）。
            _playerState.update {
                it.copy(
                    currentIndex = randomIndex,
                    currentSong = it.queue.getOrNull(randomIndex) ?: it.currentSong
                )
            }
            p.seekTo(randomIndex, 0)
            p.play()
            return
        }
        val randomIndex = available.random()
        shuffleHistory.add(randomIndex)
        // M05：⛔ 不能只写索引 —— PlayerState 的契约是「queue / currentIndex /
        // currentSong 同帧发布」，只改索引会让 UI 读到「新索引 + 旧歌名」的错帧
        // （随机播放的 next / onPlaybackEnded 都走这里）。
        _playerState.update {
            it.copy(
                currentIndex = randomIndex,
                currentSong = it.queue.getOrNull(randomIndex) ?: it.currentSong
            )
        }
        p.seekTo(randomIndex, 0)
        p.play()
    }

    private fun updateCurrentSongFromPlayer() {
        val p = player ?: return
        val st = _playerState.value
        // G1-01：播放器列表长度与镜像队列不一致时，两者的下标不是同一坐标系
        // （队列已恢复但未 prepare、或只额外追加了若干条）。此时用播放器索引覆盖
        // currentIndex 会把当前曲无端跳到第 0 首，并让 playAt/切歌越界。
        if (st.queue.isNotEmpty() && p.mediaItemCount != st.queue.size) return
        val currentIndex = p.currentMediaItemIndex
        val song = if (currentIndex in st.queue.indices) st.queue[currentIndex] else st.currentSong
        // T3：索引与当前歌曲同帧发布（索引越界时保留原 currentSong）
        _playerState.update { it.copy(currentIndex = currentIndex, currentSong = song) }
    }

    /**
     * 清除播放错误状态
     */
    fun clearError() { _playerError.value = null }

    /**
     * 释放资源，清理 Handler 和 listener
     */
    fun release() {
        progressHandler.removeCallbacks(progressUpdateRunnable)
        progressHandler.removeCallbacks(seekTimeoutRunnable)
        // N03：睡眠定时器内部持有 Handler/Runnable，服务销毁后若还在计时，
        // 到点会回头调 onSleepTimerExpired 去更新一个已经没了的通知。
        runCatching { sleepTimer.cancel() }
        // 中止进行中的 crossfade：释放子播放器与 50ms 淡化轮询，避免服务销毁后
        // fadeRunnable 继续向已释放的 player 写 volume（原实现漏调 abort）。
        crossfadeController.abort()
        shortFadeIn.cancel()
        pendingShortFade = false
        pendingShortFadeKey = null
        playbackScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        replayGainController.detach()
        player?.removeListener(playerListener)
        player = null
        playerEqualizer.release()
        // P10 修复（迁至 HqSeparationOrchestrator.release，N-4）：释放 Demucs 的 ONNX 会话
        // （166MB 模型 + OrtSession），防止播放服务销毁后进程级泄漏。
        hqOrchestrator.release()
    }

    // ── 均衡器/频谱转发（N-4：实现迁至 PlayerEqualizer）──

    /**
     * 初始化均衡器（在 setPlayer 之后调用）
     */
    /**
     * 注入 PCM 频谱通道（由 PlaybackService 创建，
     * 其 processor 已挂在 AudioSink 处理器链最前，取人声消除之前的原始信号）。
     */
    fun setPcmFallbackChannel(channel: com.nasmusic.tv.player.PcmFallbackChannel) {
        playerEqualizer.pcmFallback = channel
    }

    fun initEqualizer(): Boolean = playerEqualizer.initEqualizer(player)

    /**
     * 设置频谱分析通道是否激活（门控信号来自 VisualizerViewModel 的进入/退出可视化）。
     */
    fun setSpectrumActive(active: Boolean) { playerEqualizer.setSpectrumActive(active) }

    /**
     * 设置指定频段的增益值
     * @param bandIndex 频段索引 (0-based)
     * @param gainDb 增益值 (dB, 通常 -15 到 +15)
     */
    fun setEqualizerBand(bandIndex: Int, gainDb: Float): Boolean =
        playerEqualizer.setEqualizerBand(player, bandIndex, gainDb)

    /**
     * 批量设置所有频段增益值（用于应用预设）
     * @param gains 各频段增益值数组 (dB)，数组长度需与设备频段数匹配
     */
    fun setEqualizerBands(gains: List<Float>): Boolean =
        playerEqualizer.setEqualizerBands(player, gains)

    /**
     * 获取当前频段增益值
     */
    fun getEqualizerBandLevel(bandIndex: Int): Float = playerEqualizer.getEqualizerBandLevel(bandIndex)

    /**
     * 获取均衡器频段数量
     */
    fun getEqualizerBandCount(): Int = playerEqualizer.getEqualizerBandCount()

    /**
     * 获取频段中心频率（Hz）
     */
    fun getEqualizerCenterFreq(bandIndex: Int): Int = playerEqualizer.getEqualizerCenterFreq(bandIndex)

    /**
     * 禁用均衡器
     */
    fun disableEqualizer() = playerEqualizer.disableEqualizer()
}

/**
 * [PlayerManager.removeFromQueue] 的队列移除结果。
 *
 * @property queue 移除后的新队列
 * @property currentIndex 移除后的当前下标（队列空时为 0）
 * @property seekTo 需要显式 `seekTo` 的目标下标；**null 表示无需对齐 ExoPlayer**
 *   （仅「移除的是当前播放项且队列仍非空」时非 null）
 */
internal data class QueueRemovalResult(
    val queue: List<Song>,
    val currentIndex: Int,
    val seekTo: Int?
)

/**
 * 计算从队列移除某一项后的（新队列, 新当前下标, 是否需 seekTo）。
 *
 * P2-10（2026-09-16）：抽成不依赖 ExoPlayer / Context 的纯函数，使边界可单测。
 * 三条分支与原实现语义一致：
 * - 移除项在当前项之前 → 当前下标前移 1
 * - 移除项就是当前项 → 落到「原下标夹到新队尾」；队列因此变空则归 0；
 *   非空时返回 [QueueRemovalResult.seekTo]，调用方必须显式对齐（否则 ExoPlayer
 *   在移除末尾项后会停在 STATE_ENDED，被 onPlaybackEnded 的 REPEAT_ALL 误判）
 * - 移除项在当前项之后 → 当前下标不变
 *
 * @param removeIndex 必须落在 `queue.indices` 内（调用方保证）
 */
internal fun computeQueueRemoval(
    queue: List<Song>,
    currentIndex: Int,
    removeIndex: Int
): QueueRemovalResult {
    val newQueue = queue.toMutableList().apply { removeAt(removeIndex) }
    return when {
        removeIndex < currentIndex ->
            QueueRemovalResult(newQueue, currentIndex - 1, null)
        removeIndex == currentIndex -> {
            if (newQueue.isEmpty()) {
                QueueRemovalResult(newQueue, 0, null)
            } else {
                val newIndex = removeIndex.coerceAtMost(newQueue.size - 1)
                QueueRemovalResult(newQueue, newIndex, newIndex)
            }
        }
        else -> QueueRemovalResult(newQueue, currentIndex, null)
    }
}
