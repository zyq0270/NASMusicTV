package com.nasmusic.tv.appwidget

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class WidgetUpdateThrottle(
    context: Context?,
    private val scope: CoroutineScope,
    private val intervalMs: Long = 800L,
    private val progressUpdater: (() -> Unit)? = null,
    private val updater: () -> Unit = { context?.let { RemotePlaybackWidget.updateAll(it) } },
) {
    // F-E3：IO 协程与 onReceive 主线程都会请求更新，check-then-set 必须原子化，
    // 否则两个线程都看到 pendingJob == null 而各自 launch 一次。
    @Volatile
    private var pendingFull = false

    @Volatile
    private var pendingProgress = false

    @Volatile
    private var pendingJob: Job? = null

    @Synchronized
    fun requestUpdate() {
        pendingFull = true
        scheduleLocked()
    }

    @Synchronized
    fun requestProgressUpdate() {
        if (!pendingFull) pendingProgress = true
        scheduleLocked()
    }

    private fun scheduleLocked() {
        if (pendingJob?.isActive == true) return
        // 调度与写入都留在调用方 scope（生产为应用级 scope），这里只保证「最多一个在飞」。
        val job = scope.launch {
            delay(intervalMs)
            val (full, progress) = consumePending()
            if (full) updater() else if (progress && progressUpdater != null) progressUpdater()
        }
        pendingJob = job
        job.invokeOnCompletion { clearPending(job) }
    }

    @Synchronized
    private fun consumePending(): Pair<Boolean, Boolean> {
        val full = pendingFull
        val progress = pendingProgress
        pendingFull = false
        pendingProgress = false
        return full to progress
    }

    @Synchronized
    private fun clearPending(job: Job) {
        if (pendingJob === job) pendingJob = null
    }
}

object RemotePlaybackWidget {
    const val ACTION_TOGGLE_PLAY = "com.nasmusic.tv.widget.TOGGLE_PLAY"
    const val ACTION_PREVIOUS = "com.nasmusic.tv.widget.PREVIOUS"
    const val ACTION_NEXT = "com.nasmusic.tv.widget.NEXT"
    const val ACTION_TOGGLE_MODE = "com.nasmusic.tv.widget.TOGGLE_MODE"
    const val ACTION_CYCLE_SLEEP_TIMER = "com.nasmusic.tv.widget.CYCLE_SLEEP_TIMER"
    const val ACTION_TOGGLE_FAVORITE = "com.nasmusic.tv.widget.TOGGLE_FAVORITE"

    fun updateAll(context: Context) = MusicWidgetRenderer.updateAll(context)

    fun updateProgressOnly(context: Context) = MusicWidgetRenderer.updateAll(context, progressOnly = true)
}
