package com.nasmusic.tv.ui.components

import com.nasmusic.tv.data.model.ArtistGroup
import com.nasmusic.tv.data.model.ArtistPhoto
import com.nasmusic.tv.data.model.PhotoCarouselPolicy
import com.nasmusic.tv.data.model.PhotoCarouselState
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.buildCarouselQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 写真轮播控制器（方案 §12.5 / §12.7 状态接线）。
 *
 * 状态口径：Loading = 「在途 / 在解析」（进入写真档恒为此态）；Empty = 「解析完成且确实无图」
 * （仅由 [onGroupsEmpty] 从 Loading 落定）；Showing = 队列就绪轮播中。
 *
 * **单向数据流**：VM 只推 [com.nasmusic.tv.ui.viewmodel.MainViewModel.photoGroups]（解析结果），
 * 控制器持有队列 / 索引 / 计时，UI 只读 [state] 与 [currentPhoto]。VM 不直接写控制器状态。
 *
 * P0 口径（§12.10 任务拆解）：
 * - 计时只推进 index；[PhotoCarouselPolicy.PREFETCH_AHEAD] 的 Coil 预取留给 P1
 *   （Coil 对相邻请求自带内存/磁盘缓存复用，P0 不显式预取也不空转）。
 * - 计时协程用 [scope]（AppRoot 的 `rememberCoroutineScope`）启动，切歌 / 退出即 cancel。
 *
 * @param scope 承载计时协程的作用域（随组合存活；组合销毁时其协程一并取消）
 * @param intervalMs 前进一档的间隔（默认 30s，方案 §12.8 偏好键留给 P1 设置页）
 */
class PhotoCarouselController(
    private val scope: CoroutineScope,
    private val intervalMs: Long = PhotoCarouselPolicy.INTERVAL_MS,
) {
    private val _state = MutableStateFlow<PhotoCarouselState>(PhotoCarouselState.Idle)

    /** 轮播状态机（Idle / Loading / Showing / Empty）。 */
    val state: StateFlow<PhotoCarouselState> = _state.asStateFlow()

    /**
     * 当前展示的写真；Idle / Loading / Empty 时为 null。
     *
     * 舞台只从这里取前景图，⛔ 不再从 [state] 二次推导。
     */
    val currentPhoto: ArtistPhoto? get() = when (val s = _state.value) {
        is PhotoCarouselState.Showing -> s.queue.getOrNull(s.index)
        else -> null
    }

    /** 计时协程引用；切歌 / 退出 / 重启前先 cancel，避免两个 tick 并跑。 */
    private var tickJob: Job? = null

    /**
     * 进入写真档（AppRoot 的 `LaunchedEffect(isImmersiveMode, style, song?.id)` 触发）。
     *
     * **恒为 [PhotoCarouselState.Loading]**（方案 §12.7 伪码的「无组 → Empty」分支与
     * 「groups 到达 → Taking」矛盾，裁决口径：进入时解析往往在途，Empty 只表示
     * 「解析完成且确实无图」，由 [onGroupsEmpty] 落定）。
     * groups 已在手上（上次会话缓存 / 快速命中）→ 立即走推进路径。
     */
    fun onEnterPhoto(song: Song, groups: List<ArtistGroup>) {
        _state.value = PhotoCarouselState.Loading(song.id)
        if (groups.isNotEmpty()) advanceToShowing(groups)
    }

    /**
     * 解析结果到达（VM 的 photoGroups 回填）。
     *
     * 仅 [PhotoCarouselState.Loading] 态推进（幂等：重复收到同一批 groups 不会重置索引），
     * 非空 groups → [buildCarouselQueue] → [PhotoCarouselState.Showing](queue, 0) 并启动计时。
     */
    fun onGroupsArrived(groups: List<ArtistGroup>) {
        advanceToShowing(groups)
    }

    /**
     * 解析完成但对当前歌无图（photoGroups 回填为空）：Loading → Empty 占位口径。
     *
     * AppRoot 的 `LaunchedEffect(photoGroups)` 在「非空 → 空」这一跳时调用；
     * 其余时刻 photoGroups 恒空而状态不是 Loading（Idle / Empty / Showing），本方法空转。
     */
    fun onGroupsEmpty() {
        if (_state.value is PhotoCarouselState.Loading) {
            val loading = _state.value as PhotoCarouselState.Loading
            _state.value = PhotoCarouselState.Empty(loading.songId)
        }
    }

    /**
     * Loading → Showing 推进（进入时与 groups 到达共用）。
     *
     * 幂等：仅 Loading 态推进；groups 空或状态已非 Loading（Showing / Empty / Idle）空转。
     */
    private fun advanceToShowing(groups: List<ArtistGroup>) {
        if (_state.value !is PhotoCarouselState.Loading) return
        if (groups.isEmpty()) return
        _state.value = PhotoCarouselState.Showing(buildCarouselQueue(groups), 0)
        startTimer()
    }

    /**
     * 切歌（AppRoot 的进入 effect 以 song id 为 key 重跑等价于本调用）。
     *
     * 重置为 [PhotoCarouselState.Loading](songId)（groups 稍后到），
     * 取消旧计时；新 groups 到达后从队列 0 重新开始。
     */
    fun onSongChanged(song: Song) {
        tickJob?.cancel()
        tickJob = null
        _state.value = PhotoCarouselState.Loading(song.id)
    }

    /** 退出写真档：任意状态 → Idle，计时停止（不持位图，Coil 内存缓存自然淘汰）。 */
    fun onExitPhoto() {
        tickJob?.cancel()
        tickJob = null
        _state.value = PhotoCarouselState.Idle
    }

    /**
     * 启动计时：Showing 态每 [intervalMs] 前进一档（index+1 取模）。
     *
     * 单张队列（size ≤ 1）不轮播：只等不推进（方案 §12.5 状态迁移表）。
     * 预取留给 P1：Coil 对相邻请求自带缓存复用，P0 只需推进 index。
     */
    private fun startTimer() {
        tickJob?.cancel()
        tickJob = scope.launch {
            while (true) {
                delay(intervalMs)
                val s = _state.value
                if (s !is PhotoCarouselState.Showing) return@launch
                if (s.queue.size <= 1) continue
                _state.value = s.copy(index = (s.index + 1) % s.queue.size)
            }
        }
    }
}
