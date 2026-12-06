package com.nasmusic.tv.player

import com.nasmusic.tv.NasMusicApp
import com.nasmusic.tv.backend.download.NetworkPlaybackResolver
import com.nasmusic.tv.backend.network.CandidatePicker
import com.nasmusic.tv.backend.network.FullSongResolver
import com.nasmusic.tv.backend.network.NetworkMusicManager
import com.nasmusic.tv.backend.network.ResolveResult
import com.nasmusic.tv.backend.network.RejectedPlayUrlStore
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.util.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 应用级短曲重解析编排（v1.5 §4.2）：手动按钮与自动短曲 watcher 共用同一入口。
 *
 * 挂在 `NasMusicApp.applicationScope` 上，Android Auto / 蓝牙等无 UI 启动同样生效；
 * ⛔ `PlayerViewModel` 只做 UI 委托，不承载编排。
 */
class ShortTrackReplacementCoordinator(
    private val app: NasMusicApp,
    private val scope: CoroutineScope
) {

    enum class Mode { MANUAL, AUTO_SHORT }

    sealed interface ReloadUiState {
        data object Idle : ReloadUiState
        data class Finding(val mode: Mode) : ReloadUiState
    }

    sealed interface Outcome {
        data class Switched(val strategy: FullSongResolver.Strategy, val song: Song) : Outcome
        data object NoNewResult : Outcome
        data object Discarded : Outcome
    }

    data class ReloadEvent(val outcome: Outcome, val mode: Mode, val title: String)

    val rejectedStore = RejectedPlayUrlStore()

    private val _uiState = MutableStateFlow<ReloadUiState>(ReloadUiState.Idle)
    val uiState: StateFlow<ReloadUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ReloadEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ReloadEvent> = _events.asSharedFlow()

    private var generation = 0

    private val resolver = FullSongResolver(
        forceRefresh = { song, quality, rejected ->
            // preferLocal=false：跳过「该档已下载」与「失败回退任意本地档」两个分支
            val decision = NetworkPlaybackResolver.decide(
                effectiveQuality = quality,
                localUriFor = { q -> app.downloadRepository.playableLocalUri(song, q) },
                localUriAny = { app.downloadRepository.playableLocalUriAny(song) },
                resolveOnline = { q ->
                    app.networkMusicManager.resolvePlayUrlDetailedWithExclusions(song, q, true, rejected)
                },
                preferLocal = false
            )
            decision?.let { ResolveResult(it.url, it.actualQuality) }
                ?: ResolveResult.failure(quality)
        },
        sameSource = { song, rejectedUrls, rejectedIds ->
            app.networkMusicManager.resolveSameSourceReplacementWithExclusions(song, rejectedUrls, rejectedIds)
        },
        crossSource = { song, rejectedUrls, rejectedIds ->
            app.networkMusicManager.resolveCrossSourceWithExclusions(song, rejectedUrls, rejectedIds)
        }
    )

    /** UI 侧调用的 fire-and-forget 入口。 */
    fun reload(song: Song, index: Int, mode: Mode, currentUrl: String?) {
        scope.launch {
            reloadSuspend(song, index, mode, currentUrl)
        }
    }

    suspend fun reloadSuspend(song: Song, index: Int, mode: Mode, currentUrl: String?): Outcome {
        val myGeneration = ++generation
        if (mode == Mode.AUTO_SHORT && rejectedStore.autoAttempts(song) >= AUTO_MAX_ATTEMPTS) {
            AppLog.d(TAG, "reload: 自动替换已达上限 ${AUTO_MAX_ATTEMPTS}，不再尝试 ${song.title}")
            return publish(Outcome.NoNewResult, mode, song.title)
        }
        val wasPlaying = app.playerManager.wantsToPlay.value
        if (mode == Mode.AUTO_SHORT) app.playerManager.pause()

        // 当前 URL 先入会话，否则 S0 强刷返回原链接会被当成新结果
        rejectedStore.seed(song, currentUrl ?: song.streamUrl)
        _uiState.value = ReloadUiState.Finding(mode)
        val outcome = try {
            val session = com.nasmusic.tv.backend.network.ReloadSession(
                logicalKey = rejectedStore.logicalKey(song),
                rejectedUrls = rejectedStore.rejectedUrls(song).toMutableSet(),
                rejectedIds = rejectedStore.rejectedIds(song).toMutableSet(),
                autoAttempts = rejectedStore.autoAttempts(song)
            )
            val hit = resolver.resolve(song, app.networkMusicManager.effectiveQualityOf(song), session)
            persist(song, session)
            if (mode == Mode.AUTO_SHORT) rejectedStore.incrementAutoAttempt(song)

            if (hit == null) {
                if (mode == Mode.AUTO_SHORT) app.playerManager.resume()
                Outcome.NoNewResult
            } else {
                val latest = app.playerManager.playerState.value
                if (myGeneration != generation ||
                    latest.queue.getOrNull(index)?.id != song.id
                ) {
                    Outcome.Discarded
                } else {
                    when (hit.strategy) {
                        FullSongResolver.Strategy.FORCE_REFRESH -> {
                            app.playerManager.updateStreamUrl(index, hit.playUrl)
                            app.playerManager.replayAt(index, autoPlay = mode == Mode.AUTO_SHORT || wasPlaying)
                        }
                        else -> {
                            val queue = latest.queue.toMutableList()
                            queue[index] = hit.song.copy(streamUrl = hit.playUrl)
                            app.playerManager.playQueue(queue, index)
                        }
                    }
                    Outcome.Switched(hit.strategy, hit.song)
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AppLog.w(TAG, "reload failed: ${e.message}")
            if (mode == Mode.AUTO_SHORT) app.playerManager.resume()
            Outcome.NoNewResult
        } finally {
            _uiState.value = ReloadUiState.Idle
        }
        return publish(outcome, mode, song.title)
    }

    /** 短曲 watcher 回调入口（transitionToken 去重在 PlayerManager 侧完成）。 */
    fun onShortTrackDetected(song: Song, index: Int, actualDurationMs: Long, transitionToken: String) {
        if (!app.playerManager.autoReplaceShortTrack) return
        scope.launch {
            reloadSuspend(song, index, Mode.AUTO_SHORT, song.streamUrl)
        }
    }

    /** 暂停中手动重载：仍需回写队列，但不强制起播。 */
    private fun persist(song: Song, session: com.nasmusic.tv.backend.network.ReloadSession) {
        session.rejectedUrls.forEach { rejectedStore.rejectUrlByFingerprint(song, it) }
        session.rejectedIds.forEach { rejectedStore.rejectId(song, it) }
    }

    private fun publish(outcome: Outcome, mode: Mode, title: String): Outcome {
        _events.tryEmit(ReloadEvent(outcome, mode, title))
        return outcome
    }

    companion object {
        const val AUTO_MAX_ATTEMPTS = 2
        private const val TAG = "ShortTrackReload"
    }
}
