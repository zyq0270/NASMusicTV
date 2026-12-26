package com.nasmusic.tv.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nasmusic.tv.NasMusicApp
import com.nasmusic.tv.R
import com.nasmusic.tv.backend.BackendRegistry
import com.nasmusic.tv.data.model.PlayMode
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.PlaylistSongRef
import com.nasmusic.tv.data.model.SongSourceKind
import com.nasmusic.tv.util.AudioPlaybackSupport
import com.nasmusic.tv.util.SongKeys
import com.nasmusic.tv.player.PlayerManager
import com.nasmusic.tv.player.PlayerState
import com.nasmusic.tv.player.adjacentIndex
import com.nasmusic.tv.backend.download.NetworkPlaybackResolver
import com.nasmusic.tv.backend.network.ReplaceChain
import com.nasmusic.tv.backend.network.ReplaceLayer
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.util.rethrowIfCancellation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 播放控制域 ViewModel（R-1 拆分自 MainViewModel）：
 * 播放/暂停/上下曲/进度/模式、队列操作、流地址解析（懒加载）。
 *
 * 依赖：PlayerManager（核心委托）。playMode 由本类拥有（B-13: UI/设置状态，
 * 不归 PlayerManager——PlayerManager 的 playMode 是方法参数语义）。
 */
class PlayerViewModel(
    app: Application,
    private val playerManager: PlayerManager
) : AndroidViewModel(app) {

    private val nasMusicApp = app as NasMusicApp
    private val backendRegistry = nasMusicApp.backendRegistry
    private val prefs = nasMusicApp.appPreferences
    private val playlistEnricher = nasMusicApp.playlistEnricher
    private val externalPlaybackController = nasMusicApp.externalPlaybackController

    /** 播放开始（供 PlayHistoryViewModel 记录最近播放），由 MainViewModel 注入 */
    var onRecordPlay: ((Song) -> Unit)? = null
    /** 错误消息通道（经 MainViewModel 的 errorMessage 语义） */
    var showMessage: ((String) -> Unit)? = null
    /** 中性短提示通道：重解析结果走这里（查找结果不是错误，不冒充红色错误条）。 */
    var showNeutralMessage: ((String) -> Unit)? = null
    /** UI 展示曲入库前还原原曲，避免 override 写入持久化队列 JSON。 */
    var queueInputNormalizer: ((Song) -> Song)? = null

    // B-13: 播放器状态（isPlaying/progress/duration 由 PlayerManager 拥有）
    // T3: queue/currentIndex/currentSong 合并为 playerState 单流（原子同帧发布）
    val playerState: StateFlow<PlayerState> = playerManager.playerState
    val isPlaying: StateFlow<Boolean> = playerManager.isPlaying
    /** 播放按钮图标真相源：用户意图（playWhenReady），BUFFERING 时仍为 true */
    val wantsToPlay: StateFlow<Boolean> = playerManager.wantsToPlay
    val progress: StateFlow<Long> = playerManager.progress
    val duration: StateFlow<Long> = playerManager.duration
    // B-13: playMode 由应用级外部控制器拥有，UI / 系统媒体会话 / 小组件共享同一状态。
    val playMode: StateFlow<PlayMode> = externalPlaybackController.playMode

    // F2-2：睡眠定时器状态桥接（PlayerManager.sleepTimer → UI）
    val sleepTimerState: StateFlow<com.nasmusic.tv.player.SleepTimerController.State> =
        playerManager.sleepTimer.state

    /** F2-2：启动/取消睡眠定时 */
    fun startSleepTimer(minutes: Int) = playerManager.sleepTimer.start(minutes)
    fun cancelSleepTimer() = playerManager.sleepTimer.cancel()

    /** 应用内音量（0.0–1.0，默认 1f；与设置页/播放页共用） */
    val appVolume: StateFlow<Float> = prefs.player.appVolume.stateIn(
        viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, 1f
    )

    fun setAppVolume(volume: Float) {
        playerManager.applyAppVolume(volume)
        viewModelScope.launch { prefs.player.setAppVolume(volume) }
    }

    /** 短曲重解析在途态（来自应用级 coordinator，UI 只订阅不计时）。 */
    val reloadFinding: StateFlow<Boolean> = nasMusicApp.shortTrackCoordinator.uiState
        .map { it is com.nasmusic.tv.player.ShortTrackReplacementCoordinator.ReloadUiState.Finding }
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, false)

    /** 手动重解析：只做 UI 委托，编排在应用级 coordinator。 */
    fun reloadCurrentSong() {
        val state = playerState.value
        val song = state.currentSong ?: return
        nasMusicApp.shortTrackCoordinator.reload(
            song, state.currentIndex,
            com.nasmusic.tv.player.ShortTrackReplacementCoordinator.Mode.MANUAL,
            song.streamUrl
        )
    }

    init {
        externalPlaybackController.onPlayModeChanged = { onPlayModeChanged?.invoke(it) }
        // F2-5：crossfade 设置注入 PlayerManager（volatile 字段，进度轮询读取）
        viewModelScope.launch {
            prefs.player.crossfadeEnabled.collect { playerManager.crossfadeEnabled = it }
        }
        viewModelScope.launch {
            prefs.player.crossfadeDurationSec.collect { playerManager.crossfadeDurationSec = it }
        }
        // 应用内音量：启动恢复 + 外部变更同步（与 crossfade 同款 collect 模式）
        viewModelScope.launch {
            prefs.player.appVolume.collect { playerManager.applyAppVolume(it) }
        }
        // 短曲重解析结果提示（手动/自动共用同一条出口）
        viewModelScope.launch {
            nasMusicApp.shortTrackCoordinator.events.collect { event ->
                val text = when (event.outcome) {
                    is com.nasmusic.tv.player.ShortTrackReplacementCoordinator.Outcome.Switched -> {
                        val switched = event.outcome as com.nasmusic.tv.player.ShortTrackReplacementCoordinator.Outcome.Switched
                        getApplication<Application>().getString(
                            if (switched.strategy == com.nasmusic.tv.backend.network.FullSongResolver.Strategy.EXTENDED) R.string.np_reload_switched_extended
                            else R.string.np_reload_switched
                        )
                    }
                    com.nasmusic.tv.player.ShortTrackReplacementCoordinator.Outcome.NoNewResult ->
                        getApplication<Application>().getString(R.string.np_reload_no_result)
                    com.nasmusic.tv.player.ShortTrackReplacementCoordinator.Outcome.Discarded -> null
                }
                if (text != null &&
                    event.mode == com.nasmusic.tv.player.ShortTrackReplacementCoordinator.Mode.MANUAL
                ) (showNeutralMessage ?: showMessage)?.invoke(text)
            }
        }
    }

    /** 播放模式变更监听（MainViewModel 用来同步 MvSearchViewModel 等），由 MainViewModel 注入 */
    var onPlayModeChanged: ((PlayMode) -> Unit)? = null

    // P4 修复：播放解析代数计数器。每次发起新的 resolveAndPlayByIndex（切歌解析）时 +1，
    // 解析完成回写队列前比对代数，若已过期（期间又发生切歌）则丢弃本次结果，
    // 避免用旧队列快照回滚用户后续操作。
    private var resolveGeneration = 0

    // 2026-11-19 修复：在途解析 Job。此前这些 launch 只靠 resolveGeneration 丢弃旧结果，
    // 但公网解析 + resolveAndPlayByIndex 的 delay(1500) 仍会全部跑完（快速切歌/连续错误时
    // 累积无谓请求）。新解析发起前 cancel 掉在途 job，与 Service 层 uiResolveJob?.cancel()
    // 同款模式；代数闸门 + id 校验保留作最后防线，cancel 只会中断挂起点，不改状态回写语义。
    // ⚠️ 每个 catch 首句都是 rethrowIfCancellation()，取消不会被吞成错误状态。
    private var resolveJob: Job? = null

    /** 最近一次替换产物的 id（任一层）。命中即不再二次替换，防替换回环（§6 验收 15） */
    private var lastReplacedSongId: String? = null

    /** 初始化播放模式（B-13: 从预设置恢复，MainViewModel 启动期调用一次） */
    fun initPlayModeFromSettings(defaultMode: PlayMode) {
        externalPlaybackController.initializePlayMode(defaultMode)
    }

    fun setPlayMode(mode: PlayMode) {
        externalPlaybackController.setPlayMode(mode)
    }

    fun togglePlayMode() {
        externalPlaybackController.togglePlayMode()
    }

    fun playSong(displayedSong: Song) {
        val song = queueInputNormalizer?.invoke(displayedSong) ?: displayedSong
        AppLog.d("PlayerViewModel", "playSong: ${song.title}, coverUrl=${song.coverUrl ?: "null"}")
        // 点播前拦截（2026-12-26）：能**确定**判定的不支持格式（APE/WMA/AIFF…）不进 ExoPlayer。
        // ⛔ 否则要等 Media3 抛 UnrecognizedInputFormatException，用户看到的是笼统的「播放失败」，
        //    还会被 onPlayerError 的重解析链再试一遍（对格式问题只会再失败一次）。
        if (AudioPlaybackSupport.isUnsupported(song)) {
            AppLog.w(
                "PlayerViewModel",
                "playSong: unsupported format, refuse '${song.title}' (${song.path ?: song.streamUrl})"
            )
            showMessage?.invoke(formatUnsupportedMessage(song))
            return
        }
        // 2026-11-19 修复：空 streamUrl 时 PlayerManager.playSong 会在 `streamUrl ?: return`
        // 静默丢弃——连 MediaItem 都不 set，onMediaItemTransition(AUTO) 兜底解析链也不会触发，
        // 但本方法仍调 onRecordPlay（记录了播放却没出声）。委托给 playQueue 的 needsResolve
        // 回填链：它按网络/本地/NAS/imported stub 四类解析首曲 URL 后再播放，首曲完成时同样
        // 递增代数 + onRecordPlay，语义与原 playSong 一致（歌词仍由 currentSong.collect 触发）。
        if (song.streamUrl.isNullOrBlank()) {
            playQueue(listOf(song), 0)
            return
        }
        // 2026-09-25 审查修复（#9）：playSong 整队替换也会使挂起的旧队列解析过期
        resolveGeneration++
        resolveJob?.cancel()
        playerManager.playSong(song)
        // 歌词由 currentSong.collect 统一触发，避免重复调用
        onRecordPlay?.invoke(song)
    }

    fun playQueue(displayedSongs: List<Song>, startIndex: Int = 0) {
        val songs = queueInputNormalizer?.let { normalize -> displayedSongs.map(normalize) } ?: displayedSongs
        if (songs.isEmpty()) return
        // 点播前拦截（2026-12-26）：起点是**确定不支持**的格式时，向后找第一个能播的曲目；
        // 整段都没有能播的就提示后直接返回，不动播放器（不切掉用户正在听的歌）。
        // ⛔ 只跳过 UNSUPPORTED，UNKNOWN 一律放行——NAS 源可能由服务端转码（Jellyfin universal）。
        val startFrom = startIndex.coerceIn(0, songs.lastIndex)
        val start = playableStartOrNull(songs, startFrom)
        if (start == null) {
            AppLog.w("PlayerViewModel", "playQueue: all songs unsupported, refuse (size=${songs.size})")
            showMessage?.invoke(formatUnsupportedMessage(songs[startFrom]))
            return
        }
        if (start != startFrom) {
            AppLog.w("PlayerViewModel", "playQueue: skip unsupported start $startFrom -> $start")
            showMessage?.invoke(
                getApplication<Application>().getString(
                    R.string.player_error_format_skipped,
                    AudioPlaybackSupport.of(songs[startFrom]).formatLabel
                )
            )
        }
        // 2026-09-25 审查修复（#9 旧快照覆盖）：进入即递增代数，needsResolve 分支的异步解析
        // 在回写 playQueue 前比对代数，期间用户再次 playQueue/playSong/切歌解析则丢弃本次结果
        //（与 resolveAndPlayByIndex 的 P4 守卫同机制）。
        val generation = ++resolveGeneration
        val firstSong = songs[start]
        AppLog.d("PlayerViewModel", "playQueue: ${songs.size} songs, start=$start, first=${firstSong.title}, coverUrl=${firstSong.coverUrl ?: "null"}")

        // 网络/本地歌曲的 streamUrl 为空时需要先回填（历史持久化数据曾统一置空 streamUrl），
        // 否则 ExoPlayer 收到空 URI 不会开始播放。
        // 导入 stub（id 以 imported_ 开头）也需要同步补全：PlaylistEnricher 先搜 NAS（已连时）
        // 再降级网络，命中后返回带真实 streamUrl + 来源标识的 Song。
        val needsResolve = songs.any {
            ((it.isNetworkSong || it.isLocalSong) && it.streamUrl.isNullOrBlank()) ||
            (it.id.startsWith("imported_") && it.streamUrl.isNullOrBlank()) ||
            (!it.isNetworkSong && !it.isLocalSong && !it.id.startsWith("imported_") && it.streamUrl.isNullOrBlank())
        }
        if (needsResolve) {
            // 只解析第一首歌曲的 URL，立即播放；后续歌曲在播放器自动过渡时懒加载。
            // 原实现逐首解析所有歌曲（songs.map），30 首可能耗时 30-90s 才开始播放。
            AppLog.d("PlayerViewModel", "playQueue: needsResolve, resolving first song only: ${firstSong.title}")
            // 立即更新队列状态，避免异步解析期间 UI 读到旧的队列数据
            playerManager.restoreQueue(songs, start)

            // 2026-11-19：cancel 在途解析（快速连续 playQueue 时旧的首曲解析+公网请求无谓跑完），
            // 代数闸门保留作最后防线。cancel 落在挂起点，不影响已发布的状态。
            resolveJob?.cancel()
            resolveJob = viewModelScope.launch {
                val resolvedFirst = when {
                    // 导入 stub：同步补全 → NAS 命中带 streamUrl；网络命中 isNetworkSong=true
                    // 但 streamUrl 置空（需走 networkMusicManager.resolvePlayUrl 二次解析）
                    firstSong.id.startsWith("imported_") && firstSong.streamUrl.isNullOrBlank() -> {
                        try {
                            val enriched = playlistEnricher.enrichSong(firstSong)
                            if (enriched == null) {
                                AppLog.w("PlayerViewModel", "playQueue: enrichment failed for stub '${firstSong.title}'")
                                firstSong
                            } else if (enriched.isNetworkSong && enriched.streamUrl.isNullOrBlank()) {
                                // 网络命中：streamUrl 置空，走 resolvePlayUrl 二次解析
                                val url = nasMusicApp.networkMusicManager.resolvePlayUrl(enriched)
                                if (!url.isNullOrBlank()) enriched.copy(streamUrl = url) else enriched
                            } else {
                                // NAS 命中：streamUrl 已带；或直链类型：streamUrl 已带
                                enriched
                            }
                        } catch (e: Exception) {
                            e.rethrowIfCancellation()
                            AppLog.e("PlayerViewModel", "playQueue: enrich failed for stub '${firstSong.title}'", e)
                            firstSong
                        }
                    }
                    firstSong.isNetworkSong && firstSong.streamUrl.isNullOrBlank() -> {
                        try {
                            val url = nasMusicApp.networkMusicManager.resolvePlayUrl(firstSong)
                            if (!url.isNullOrBlank()) firstSong.copy(streamUrl = url) else firstSong
                        } catch (e: Exception) {
                            e.rethrowIfCancellation()
                            AppLog.e("PlayerViewModel", "playQueue: resolveUrl failed for ${firstSong.title}", e)
                            firstSong
                        }
                    }
                    // 本地歌曲（含已下载）：path 即本地 file:// URI，直接回填，无需网络
                    firstSong.isLocalSong && firstSong.streamUrl.isNullOrBlank() ->
                        firstSong.path?.takeIf { it.isNotBlank() }
                            ?.let { firstSong.copy(streamUrl = it) } ?: firstSong
                    // NAS 歌曲：AppPreferences.stripVolatileStreamUrl 已清空 streamUrl
                    //（避免 api_key/t=md5/JWT 等凭据落盘），需经 NAS 后端重建
                    //（与 resolveAndPlayCurrentSong 的 NAS 分支同款）。
                    !firstSong.isNetworkSong && !firstSong.isLocalSong &&
                        !firstSong.id.startsWith("imported_") && firstSong.streamUrl.isNullOrBlank() -> {
                        try {
                            val url = resolveNasStreamUrl(firstSong)
                            if (!url.isNullOrBlank()) {
                                firstSong.copy(streamUrl = url)
                            } else {
                                AppLog.w("PlayerViewModel", "playQueue: failed to resolve NAS streamUrl for ${firstSong.title}")
                                firstSong
                            }
                        } catch (e: Exception) {
                            e.rethrowIfCancellation()
                            AppLog.w("PlayerViewModel", "playQueue: NAS resolve failed for ${firstSong.title}", e)
                            firstSong
                        }
                    }
                    else -> firstSong
                }
                // 检查第一首歌是否仍然无法解析
                // G1-05：不能只覆盖网络歌 —— NAS 未连、本地 path 为空同样会静默空播。
                // 解析彻底失败时直接返回，⛔ 不要用空 URL 调 playQueue（只会让 ExoPlayer 进错误态）。
                if (resolvedFirst.streamUrl.isNullOrBlank()) {
                    AppLog.w(
                        "PlayerViewModel",
                        "playQueue: unresolved streamUrl for ${resolvedFirst.title} (network=${resolvedFirst.isNetworkSong})"
                    )
                    showMessage?.invoke(
                        getApplication<Application>().getString(
                            if (resolvedFirst.isNetworkSong) R.string.resolve_url_endpoint_failed
                            else R.string.play_url_unresolved
                        )
                    )
                    return@launch
                }
                // 补全成功后持久化写回歌单（避免下次播放再补全一遍）
                if (resolvedFirst.id != firstSong.id && firstSong.id.startsWith("imported_")) {
                    viewModelScope.launch(Dispatchers.IO) {
                        runCatching { playlistEnricher.enrichAndPersistEverywhere(firstSong) }
                    }
                }
                // 只更新第一首歌的 streamUrl，其余歌曲保持空 URL，在播放器过渡时按需解析
                val resolved = songs.toMutableList()
                resolved[start] = resolvedFirst
                // 2026-09-25 审查修复（#9）：解析期间用户换队列/切歌 → 丢弃旧快照回写
                if (generation != resolveGeneration) {
                    AppLog.d("PlayerViewModel", "playQueue: generation stale ($generation != $resolveGeneration), drop resolved queue")
                    return@launch
                }
                AppLog.d("PlayerViewModel", "playQueue: first song resolved, starting playback (url=${resolvedFirst.streamUrl?.take(30)}...)")
                playerManager.playQueue(resolved, start)
                onRecordPlay?.invoke(firstSong)
            }
        } else {
            // 队列 song 均已有 URL、同步播放：在途解析 job 已被上面的 ++resolveGeneration
            // 作废，主动 cancel 省掉其公网请求（与 needsResolve 分支同款）。
            resolveJob?.cancel()
            playerManager.playQueue(songs, start)
            onRecordPlay?.invoke(firstSong)
        }
    }

    /**
     * 从 [startIndex] 起找第一个**能播**的曲目下标；全部不支持时返回 null。
     *
     * ⛔ 只跳过 [AudioPlaybackSupport.Support.UNSUPPORTED]；`UNKNOWN` 放行，
     * 因为 NAS 源（Jellyfin universal / Navidrome 转码）可能由服务端决定能不能播。
     */
    private fun playableStartOrNull(songs: List<Song>, startIndex: Int): Int? {
        val from = startIndex.coerceIn(0, songs.lastIndex)
        for (i in from..songs.lastIndex) {
            if (!AudioPlaybackSupport.isUnsupported(songs[i])) return i
        }
        return null
    }

    /** 不支持格式的统一提示（带格式名；判不出格式时用通用文案）。 */
    private fun formatUnsupportedMessage(song: Song): String {
        val label = AudioPlaybackSupport.of(song).formatLabel
        val app = getApplication<Application>()
        return if (label.isBlank()) app.getString(R.string.player_error_format_unsupported_generic)
        else app.getString(R.string.player_error_format_unsupported, label)
    }

    fun playPause() {
        // 服务尚未就绪时给出可见反馈，不让点击静默失效（原实现 player?.let 静默 return）。
        // 注意：MTV 抑制态 isPlayerReady 仍为 true，由 PlayerManager.playPause 内部吞掉，
        // 这里不会误弹"未就绪"提示。
        if (!playerManager.isPlayerReady()) {
            showMessage?.invoke(getApplication<Application>().getString(R.string.player_not_ready))
            return
        }
        val song = playerState.value.currentSong
        // 当前歌曲 streamUrl 为空（网络歌曲懒加载 / 恢复队列后未解析）时，
        // 无论 isPlaying 状态如何都先解析再播放——空 URL 的 ExoPlayer 必然无法播放，
        // 此时 isPlaying 若为 true 是误导状态（缓冲/错误残留），直接 play() 无效。
        if (song != null && song.streamUrl.isNullOrBlank()) {
            resolveAndPlayCurrentSong(song)
            return
        }
        // 网络歌曲直链有时效（百度 dlink 8h / Meting 302 过期），
        // ExoPlayer 处于 IDLE/ENDED 时 play() 无效 → 重新解析直链
        if (song != null && song.isNetworkSong && !isPlaying.value && playerManager.isPlayerInactive()) {
            AppLog.d("PlayerViewModel", "playPause: network song URL may be expired, re-resolving '${song.title}'")
            resolveAndPlayCurrentSong(song)
            return
        }
        playerManager.playPause()
    }

    /**
     * 「确保当前歌曲在播」——给首页 Hero 播放按钮这类**播放**语义入口用（与 [playPause]
     * 的暂停切换不同）：
     * - 当前已暂停 ⇒ 恢复；
     * - 已经在播（含缓冲中）⇒ 空操作，不会把正在播的歌切成暂停；
     * - URL 为空 / 播放器 IDLE 或 ENDED（恢复队列未起播、直链过期、播完停在末尾）⇒
     *   走 [resolveAndPlayCurrentSong] 重新解析并起播。
     */
    fun ensurePlaying() {
        if (!playerManager.isPlayerReady()) {
            showMessage?.invoke(getApplication<Application>().getString(R.string.player_not_ready))
            return
        }
        val song = playerState.value.currentSong ?: return
        if (song.streamUrl.isNullOrBlank()) {
            resolveAndPlayCurrentSong(song)
            return
        }
        if (playerManager.isPlayerInactive()) {
            resolveAndPlayCurrentSong(song)
            return
        }
        if (!playerManager.wantsToPlay.value) {
            playerManager.resume()
        }
    }

    /**
     * 只暂停、不切换（E56「磁带」PAUSE 键）。
     *
     * ⚠️ 与 [playPause] 语义不同：后者是幂等切换，在已暂停时按会重新播放；
     *    这里的 PAUSE 必须保证「已经暂停时按下去仍是暂停」。
     * `PlayerManager.pause()` 已存在，此前 VM 层没有转发入口 ⇒ E56 补上。
     */
    fun pause() {
        if (!playerManager.isPlayerReady()) {
            showMessage?.invoke(getApplication<Application>().getString(R.string.player_not_ready))
            return
        }
        playerManager.pause()
    }

    /** 媒体键 STOP：停止并回到曲首（与 playPause 的"暂停"语义区分） */
    fun stop() {
        if (!playerManager.isPlayerReady()) {
            showMessage?.invoke(getApplication<Application>().getString(R.string.player_not_ready))
            return
        }
        playerManager.stop()
    }

    /**
     * 解析当前歌曲的播放链接并播放
     *
     * 用于恢复队列后首次播放：
     * - 本地歌曲（含已下载入库）：本地 file:// URI 永久有效，streamUrl 置空时回退 path
     * - 网络歌曲：已下载优先播本地文件，否则通过 NetworkMusicManager.resolvePlayUrl() 解析
     * - NAS 歌曲：通过 adapter.getSongsByIds() 获取 streamUrl
     */
    private fun resolveAndPlayCurrentSong(song: Song) {
        // 2026-09-25 审查修复（#9）：与 resolveAndPlayByIndex 同款代数守卫，解析窗口内
        // 用户切歌/换队列时，旧解析结果不得整体回滚新队列。
        val generation = ++resolveGeneration
        resolveJob?.cancel()
        resolveJob = viewModelScope.launch {
            try {
                val playUrl = when {
                    // 本地歌曲：path 与 streamUrl 存的都是本地 URI，直接回填即可，
                    // 不能落入下方 NAS 分支（local_xxx id 在 NAS 后端必然查不到）
                    song.isLocalSong -> song.streamUrl ?: song.path
                    song.isNetworkSong -> {
                        // 已下载的网络歌曲优先播本地文件（离线可播），未下载才实时解析直链
                        nasMusicApp.downloadRepository.playableLocalUri(song)
                            ?: nasMusicApp.networkMusicManager.resolvePlayUrl(song)
                    }
                    // NAS 歌曲：通过后端获取 streamUrl
                    else -> {
                        resolveNasStreamUrl(song)
                    }
                }

                if (playUrl.isNullOrBlank()) {
                    AppLog.w("PlayerViewModel", "resolveAndPlayCurrentSong: failed to resolve streamUrl for ${song.title}")
                    showMessage?.invoke(getApplication<Application>().getString(R.string.resolve_url_failed_retry))
                    return@launch
                }

                AppLog.d("PlayerViewModel", "resolveAndPlayCurrentSong: resolved ${song.title} → $playUrl")
                // 更新队列中当前歌曲的 streamUrl，然后播放
                // G1-04：解析窗口内用户可能已切歌 —— next()/previous() 走「目标曲已有 URL」
                // 分支时不会自增代数，只靠 generation 挡不住。回写前必须确认当前曲仍是
                // 本次解析的那首，否则会把 A 的直链写到 B 的下标上。
                if (playerState.value.currentSong?.let(::playbackKey) != playbackKey(song)) {
                    AppLog.d(
                        "PlayerViewModel",
                        "resolveAndPlayCurrentSong: current song changed (${playerState.value.currentSong?.title} != ${song.title}), drop result"
                    )
                    return@launch
                }
                val currentQueue = playerState.value.queue
                val currentIndexValue = playerState.value.currentIndex
                val updatedQueue = currentQueue.mapIndexed { index, s ->
                    if (index == currentIndexValue) s.copy(streamUrl = playUrl) else s
                }
                // 2026-09-25 审查修复（#9）：解析窗口内世界已变 → 丢弃本次结果
                if (generation != resolveGeneration) {
                    AppLog.d("PlayerViewModel", "resolveAndPlayCurrentSong: generation stale, drop result for ${song.title}")
                    return@launch
                }
                // 重新加载队列到 ExoPlayer 并播放
                playerManager.playQueue(updatedQueue, currentIndexValue)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e("PlayerViewModel", "resolveAndPlayCurrentSong failed", e)
                showMessage?.invoke(getApplication<Application>().getString(R.string.play_failed_with_msg, e.message?.take(50)))
            }
        }
    }

    /**
     * 2026-11-22 队列页修复 P2：作废所有在途首曲解析。
     *
     * clearQueue 必须调用：playQueue 的 needsResolve 分支把整队快照留在协程里，
     * 只用 resolveGeneration 防过期；清空时递增代数才会让旧快照写回被丢弃。
     * 同时 cancel 掉 resolveJob 以省掉无谓的公网请求（只取消 Job，不动 Scope）。
     */
    fun invalidatePendingResolves() {
        resolveGeneration++
        resolveJob?.cancel()
        resolveJob = null
    }

    fun next() {
        // 恢复队列后，下一首歌曲的 streamUrl 可能为空，需要先解析。
        // 2026-11-22 队列页修复 P2：预判目标必须与播放模式语义一致——旧实现无条件
        // `currentIndex+1` 环绕猜目标，在 SHUFFLE 会绕过 playRandom 直接播顺序邻曲，
        // 在 SEQUENTIAL 末尾会绕过「不回卷」的无动作语义。目标索引统一交给纯函数
        // [adjacentIndex]；返回 null 表示本次不预判（随机 / 顺序边界），交给 PlayerManager。
        val state = playerState.value
        val targetIndex = adjacentIndex(state.queue.size, state.currentIndex, playMode.value, previous = false)
        if (targetIndex != null) {
            val nextSong = state.queue.getOrNull(targetIndex)
            if (nextSong != null && nextSong.streamUrl.isNullOrBlank()) {
                resolveAndPlayByIndex(targetIndex)
                return
            }
        }
        // G1-04：目标切换时作废在途的首曲解析（旧结果不得写到新下标上）。
        invalidatePendingResolves()
        playerManager.next(playMode.value)
    }

    fun previous() {
        // 同 next：上一首的空 URL 预判走同款模式判据（SHUFFLE / 顺序边界不预判）。
        val state = playerState.value
        val targetIndex = adjacentIndex(state.queue.size, state.currentIndex, playMode.value, previous = true)
        if (targetIndex != null) {
            val prevSong = state.queue.getOrNull(targetIndex)
            if (prevSong != null && prevSong.streamUrl.isNullOrBlank()) {
                resolveAndPlayByIndex(targetIndex)
                return
            }
        }
        // G1-04：同上，作废在途的首曲解析。
        invalidatePendingResolves()
        playerManager.previous(playMode.value)
    }

    /**
     * 解析单首歌曲的播放链接
     *
     * - 本地歌曲（含已下载入库）：streamUrl 置空时回退 path（本地 file:// URI 永久有效）
     * - 网络歌曲：已下载优先播本地文件，否则通过 NetworkMusicManager.resolvePlayUrl() 实时解析
     * - NAS 歌曲：通过 adapter.getSongsByIds() 获取 streamUrl
     *
     * @param forceRefresh 网络歌曲解析是否强制绕过播放链接缓存。
     *        播放失败重试路径必须传 true，否则会命中「已过期但未到 TTL」的旧缓存。
     */
    private suspend fun resolveStreamUrl(song: Song, forceRefresh: Boolean = false): String? {
        return when {
            song.isLocalSong -> song.streamUrl ?: song.path
            song.isNetworkSong -> resolveNetworkStreamUrl(song, forceRefresh)
            // 导入 stub：同步补全 → NAS 命中直接取 streamUrl；网络命中走 resolvePlayUrl
            song.id.startsWith("imported_") -> {
                val enriched = playlistEnricher.enrichSong(song) ?: return null
                if (enriched.isNetworkSong) {
                    resolveNetworkStreamUrl(enriched, forceRefresh)
                } else {
                    enriched.streamUrl
                }
            }
            else -> {
                resolveNasStreamUrl(song)
            }
        }
    }

    private fun playbackKey(song: Song): String =
        PlaylistSongRef.decodeFromSong(song)?.stableKey?.takeIf { it.isNotBlank() }
            ?: SongKeys.bindSource(song)?.let { runCatching { SongKeys.stableKey(song, it) }.getOrNull() }
            ?: "legacy:${song.id}"

    private suspend fun resolveNasStreamUrl(song: Song): String? {
        val connection = backendRegistry.getActiveConnection() ?: return null
        val (adapter, config) = connection
        val source = PlaylistSongRef.decodeFromSong(song)?.source
        if (source != null) {
            if (source.kind != SongSourceKind.NAS || source.serverId != config.id ||
                source.backendType != adapter.backendType
            ) return null
        }
        val nativeId = source?.nativeId ?: when {
            song.id.startsWith("nasf_") -> song.id.removePrefix("nasf_")
            song.id.startsWith("nas_") -> song.id.removePrefix("nas_")
            else -> song.id
        }
        return adapter.getSongsByIds(listOf(nativeId)).firstOrNull()?.streamUrl
    }

    /**
     * 网络歌曲的档位感知解析（方案 §3.6）。
     *
     * 改造前是 `playableLocalUri(song) ?: resolvePlayUrl(...)` —— 只要该曲下载过
     * （任意档位）就永远播本地文件，导致"切到无损/128"对已下载歌曲完全失效。
     * 现在按**有效档位**查本地：
     * 1. 该档已下载 → 播本地（离线优先，不发网络请求）；
     * 2. 该档未下载 → 走网络解析；
     * 3. 解析降级且降级后的档恰好已下载 → 回退本地（省流量，内容一致）；
     * 4. 解析彻底失败 → 任意已下载档兜底（保证"能播就行"）。
     */
    private suspend fun resolveNetworkStreamUrl(song: Song, forceRefresh: Boolean): String? {
        val repo = nasMusicApp.downloadRepository
        val mgr = nasMusicApp.networkMusicManager
        // §3.6 决策逻辑抽在 NetworkPlaybackResolver（可单测），此处只做接线
        val quality = mgr.effectiveQualityOf(song)
        val decision = NetworkPlaybackResolver.decide(
            effectiveQuality = quality,
            localUriFor = { q -> repo.playableLocalUri(song, q) },
            localUriAny = { repo.playableLocalUriAny(song) },
            resolveOnline = { q -> mgr.resolvePlayUrlDetailed(song, q, forceRefresh) }
        ) ?: return null
        if (!decision.fromLocal) {
            // 在线解析命中：把实际档位回填给 Song，供列表档位徽标显示（§3.5）
            AppLog.d(
                "PlayerViewModel",
                "resolveNetworkStreamUrl: online q=${decision.actualQuality} (requested=$quality) for ${song.title}"
            )
        }
        return decision.url
    }

    fun resolveAndPlayByIndex(targetIndex: Int) {
        // P4 修复：进入即递增代数，标记本次解析为「最新」；解析期间若有新的切歌解析
        // 会再次递增，使本次挂起解析在回写前被判定为过期。
        val generation = ++resolveGeneration
        val queueValue = playerState.value.queue
        val song = queueValue.getOrNull(targetIndex) ?: return
        resolveJob?.cancel()
        resolveJob = viewModelScope.launch {
            try {
                // forceRefresh=true：播放失败重试绝不再命中「已过期未到 TTL」的旧缓存，
                // 强制走完整降级链重新解析（链接过期重获的核心修复）。
                var playUrl = resolveStreamUrl(song, forceRefresh = true)
                // 初次解析失败（网络瞬时抖动/端点超时）：延迟 1.5s 自动重试一次
                // DEAD 是判据确认的结论，重试只会把全部端点×档位再扫一遍（终审 B4）
                if (playUrl.isNullOrBlank() && !nasMusicApp.networkMusicManager.isProbedDead(song)) {
                    AppLog.w("PlayerViewModel", "resolveAndPlayByIndex: initial resolve failed for ${song.title}, retrying in 1.5s")
                    delay(1500)
                    playUrl = resolveStreamUrl(song, forceRefresh = true)
                }
                if (playUrl.isNullOrBlank()) {
                    // 重试仍失败：先尝试同源重搜 / 跨源替换，全部失效才跳下一首
                    if (generation != resolveGeneration) return@launch
                    val replaced = tryReplaceByReSearch(song, targetIndex, generation)
                    if (replaced) return@launch
                    // 全部降级失效：不再静默卡在"已切歌未播放"状态，自动跳到下一首
                    if (generation != resolveGeneration) return@launch
                    AppLog.w("PlayerViewModel", "resolveAndPlayByIndex: failed after all fallbacks, skipping ${song.title}")
                    showMessage?.invoke(getApplication<Application>().getString(R.string.resolve_url_auto_skip_with_title, song.title))
                    playerManager.next(playMode.value)
                    return@launch
                }

                // P4 修复：回写前校验代数。若期间用户又切歌（resolveGeneration 已变），
                // 丢弃本次结果，避免用旧快照回滚队列。
                if (generation != resolveGeneration) {
                    AppLog.d("PlayerViewModel", "resolveAndPlayByIndex: stale resolve discarded for ${song.title}")
                    return@launch
                }

                AppLog.d("PlayerViewModel", "resolveAndPlayByIndex: resolved ${song.title} → $playUrl")
                // 基于「当前最新队列」更新目标歌曲的 streamUrl（而非入口旧快照），然后播放
                val latestQueue = playerState.value.queue
                // C32：队列在解析期间可能被增删/移动（那些入口不递增代数），
                // 只比代数挡不住 ⇒ 必须校验 targetIndex 上还是不是同一首歌，
                // 否则解析结果会写到已换成别的歌的同一下标上。
                val currentAtTarget = latestQueue.getOrNull(targetIndex)
                if (currentAtTarget == null || playbackKey(currentAtTarget) != playbackKey(song)) {
                    AppLog.d(
                        "PlayerViewModel",
                        "resolveAndPlayByIndex: 队列已变（index $targetIndex 现为 ${currentAtTarget?.title ?: "越界"}），丢弃 ${song.title} 的解析结果"
                    )
                    return@launch
                }
                val updatedQueue = latestQueue.mapIndexed { index, s ->
                    if (index == targetIndex) s.copy(streamUrl = playUrl) else s
                }
                playerManager.playQueue(updatedQueue, targetIndex)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e("PlayerViewModel", "resolveAndPlayByIndex failed", e)
                showMessage?.invoke(getApplication<Application>().getString(R.string.play_failed_with_msg, e.message?.take(50)))
            }
        }
    }

    /**
     * 解析失败后的降级替换：先同源重搜取另一版本，再跨源重搜替换（§3.8 第 2/3 步）。
     *
     * 层级1（同源重搜）：`NetworkMusicManager.resolveSameSourceReplacement()`，
     *  在原注册源内用 title+artist 重搜，候选逐个走**已做实的判据**（Task 5），≤3 个，取第一个可播的。
     * 层级2（跨源替换）：层级1 落空才跑 `resolvePlayUrlWithCrossSourceFallback`。
     * 防死循环：本首已是替换产物（`lastReplacedSongId` 命中）⇒ 两层都不跑，直接返回 false 由调用方跳曲。
     *
     * ⛔ Q7③ 的自动替换只作用于**当前播放队列**，不写回收藏/下载（R8）。
     *
     * @return true 已替换并播放；false 无可播替代（调用方应跳下一首）
     */
    private suspend fun tryReplaceByReSearch(song: Song, targetIndex: Int, generation: Int): Boolean {
        if (!song.isNetworkSong) return false
        val layers = ReplaceChain.plan(song.id, lastReplacedSongId)
        if (layers.isEmpty()) {
            AppLog.e("PlayerViewModel", "tryReplaceByReSearch: ${song.title} 已是替换产物且仍失败，放弃替换")
            return false
        }
        val hit = ReplaceChain.run(layers) { layer ->
            // 代数校验留在调用侧：层内任何一次挂起返回后都可能已被用户切歌
            if (generation != resolveGeneration) null
            else when (layer) {
                ReplaceLayer.SAME_SOURCE -> trySameSourceReplace(song, generation)
                ReplaceLayer.CROSS_SOURCE -> tryCrossSourceReplace(song, targetIndex, generation)
            }
        }
        if (hit == null) {
            AppLog.e("PlayerViewModel", "tryReplaceByReSearch: ${song.title} 两层替换均无可用替代")
            return false
        }
        val (usedLayer, replacement) = hit
        if (generation != resolveGeneration) return false
        val latestQueue = playerState.value.queue
        // N01：与 C32 同族 —— 回写前确认 targetIndex 上仍是触发替换的那首歌，
        // 否则队列已增删/移动，替换产物会落到别的歌上（队列变短时还会越界）。
        if (latestQueue.getOrNull(targetIndex)?.let(::playbackKey) != playbackKey(song)) {
            AppLog.d("PlayerViewModel", "tryReplaceByReSearch: 队列已变，丢弃 ${song.title} 的替换结果")
            return false
        }
        val updatedQueue = latestQueue.mapIndexed { index, s ->
            if (index == targetIndex) replacement else s
        }
        // 记录本次替换产物 id，防后续对同一首歌无限替换
        lastReplacedSongId = replacement.id
        // 穷尽 when：ReplaceLayer 新增成员时必须由编译器报缺分支，不许悄悄落到跨源文案上
        val message = when (usedLayer) {
            ReplaceLayer.SAME_SOURCE -> getApplication<Application>().getString(
                R.string.same_source_replace_playing, song.title, replacement.title
            )

            ReplaceLayer.CROSS_SOURCE -> getApplication<Application>().getString(
                R.string.cross_source_replace_playing, song.title, replacement.networkSource ?: ""
            )
        }
        AppLog.e("PlayerViewModel", "tryReplaceByReSearch: $usedLayer 替换为 '${replacement.title}' (${replacement.networkSource})")
        showMessage?.invoke(message)
        playerManager.playQueue(updatedQueue, targetIndex)
        return true
    }

    /**
     * 层级1：同源重搜（§3.8 错位 4 的修复——KDoc 早就写了这一层，代码里一直没有）。
     * 返回带已解析 streamUrl 的替代曲；无可播替代返回 null。
     */
    private suspend fun trySameSourceReplace(song: Song, generation: Int): Song? {
        if (generation != resolveGeneration) return null
        val result = nasMusicApp.networkMusicManager.resolveSameSourceReplacement(song) ?: return null
        if (generation != resolveGeneration) return null
        return result.song
    }

    /**
     * 跨源替换：遍历 NetworkMusicManager 的其他已注册源，用 title+artist 重搜并取第一条可播替代曲。
     * 返回带已解析 streamUrl 的替代曲；无可播替代返回 null。
     */
    private suspend fun tryCrossSourceReplace(song: Song, targetIndex: Int, generation: Int): Song? {
        if (generation != resolveGeneration) return null
        val result = nasMusicApp.networkMusicManager.resolvePlayUrlWithCrossSourceFallback(
            song = song,
            // 已知判定（正面或负面）都该被尊重，未知才重探——原曲已被判 DEAD 时再刷一遍等于全端点重扫（终审 B4）
            forceRefresh = false
        ) ?: return null
        if (generation != resolveGeneration) return null
        return result.replacement
    }

    fun seekTo(positionMs: Long) = playerManager.seekTo(positionMs)

    /**
     * 恢复上次播放队列（仅恢复 UI 状态，不自动播放）
     *
     * 从 DataStore 读取持久化的队列，调用 PlayerManager.restoreQueue() 设置队列和索引。
     * NAS 歌曲的 streamUrl 暂时为空，等后端连接成功后由 updateRestoredQueueStreamUrls() 更新。
     * 网络歌曲的 streamUrl 在播放时由 NetworkMusicManager.resolvePlayUrl() 解析。
     */
    suspend fun restoreLastQueue() {
        val lastQueue = prefs.queue.getLastQueue() ?: return
        val songs = lastQueue.songs
        if (songs.isNullOrEmpty()) return
        AppLog.d("PlayerViewModel", "restoreLastQueue: ${lastQueue.songs.size} songs, index=${lastQueue.currentIndex}")
        playerManager.restoreQueue(lastQueue.songs, lastQueue.currentIndex)
    }

    /**
     * 后端连接成功后，更新恢复队列中 NAS 歌曲的 streamUrl
     */
    fun updateRestoredQueueStreamUrls() {
        val currentQueue = playerState.value.queue
        if (currentQueue.isEmpty()) return
        val adapter = backendRegistry.getAdapter() ?: return
        // 2026-09-25 审查修复（#9 同族）：解析期间队列可能等长变更（跨源替换/补全/自动过渡），
        // 仅比对 size 会把旧快照整体回滚。改为：递增代数 + 回写前逐项比对 id。
        // 筛选需要更新 streamUrl 的 NAS 歌曲（本地歌曲/已下载不依赖 NAS，排除）
        val nasSongIds = currentQueue.filter { !it.isNetworkSong && !it.isLocalSong }.map { it.id }
        if (nasSongIds.isEmpty()) return
        // C02（2026-12-12 审查）：generation 是所有解析协程共用的作废闸门，
        // 必须在早返回之后才自增；否则恢复队列全是非 NAS 歌时，空路径也污染代数，
        // 用户在途点歌的解析回写会被误判 stale 丢弃 → 进播放页无声。
        val generation = ++resolveGeneration

        viewModelScope.launch {
            try {
                val updatedSongs = adapter.getSongsByIds(nasSongIds)
                val songMap = updatedSongs.associateBy { it.id }
                // 合并：NAS 歌曲用更新后的版本（含 streamUrl），网络/本地歌曲保留原样
                val mergedQueue = currentQueue.map { song ->
                    if (!song.isNetworkSong && !song.isLocalSong) {
                        songMap[song.id] ?: song
                    } else {
                        song
                    }
                }
                // 只在队列未变化时更新（逐项比对 id，等长变更也不回滚；代数过期同样丢弃）
                val latestQueue = playerState.value.queue
                if (generation == resolveGeneration &&
                    currentQueue.map { it.id } == latestQueue.map { it.id }
                ) {
                    val currentIndexValue = playerState.value.currentIndex
                    playerManager.restoreQueue(mergedQueue, currentIndexValue)
                    AppLog.d("PlayerViewModel", "updateRestoredQueueStreamUrls: updated ${updatedSongs.size} NAS songs")
                }
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.w("PlayerViewModel", "updateRestoredQueueStreamUrls failed: ${e.message}", e)
            }
        }
    }

    /**
     * 批量加入队列：只增不删、按 id 去重并跳过已在队列中的歌曲。
     * 原实现逐首 toggle 会把已入队歌曲反向移除（M-8）。
     *
     * 去重逻辑下沉到 `QueueAddition.compute`（经 PlayerManager.addToQueue），
     * 此处不再另写一套过滤，避免与遥控/随心听等入口口径漂移。
     */
    fun addSongsToQueue(songs: List<Song>) {
        playerManager.addToQueue(queueInputNormalizer?.let { normalize -> songs.map(normalize) } ?: songs)
    }

    /**
     * 切换歌曲在队列中的状态：不在队列则加入，在队列则移除。
     * 当前正在播放的歌曲不会被移除（避免误中断播放）。
     *
     * ⚠️ 这里**刻意不递增** `resolveGeneration`（C32 的另一种解法）：
     * 增删任意一首歌都会让所有在途解析作废，包括正在播放那首的解析 ⇒ 反而更糟。
     * 正确性由 `resolveAndPlayByIndex` / `tryReplaceByReSearch` 回写前的 **id 校验**保证。
     */
    fun toggleQueueSong(displayedSong: Song) {
        val song = queueInputNormalizer?.invoke(displayedSong) ?: displayedSong
        val currentQueue = playerState.value.queue
        val inQueue = currentQueue.any { it.id == song.id }
        if (inQueue) {
            playerManager.removeSongFromQueue(song)
        } else {
            playerManager.addToQueue(song)
        }
    }

    fun clearQueue(onCleared: () -> Unit) {
        invalidatePendingResolves()
        playerManager.clearQueue()
        viewModelScope.launch { prefs.queue.clearLastQueue() }
        onCleared()
    }
}
