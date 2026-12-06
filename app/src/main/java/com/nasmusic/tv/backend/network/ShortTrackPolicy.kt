package com.nasmusic.tv.backend.network

/**
 * 自动短曲判据（纯函数，可单测；v1.5 §4.3）。
 *
 * 真相源必须是 ExoPlayer 报告的**实际时长**：`PlayerManager.duration` 会被
 * `Song.durationMs` 预填，会把「元数据 3 分钟、实际 40 秒」的试听版误判为完整版。
 */
object ShortTrackPolicy {

    const val SHORT_TRACK_THRESHOLD_MS = 60_000L

    fun shouldReplace(
        enabled: Boolean,
        isNetworkSong: Boolean,
        networkSource: String?,
        actualDurationMs: Long,
        metadataDurationMs: Long,
        wantsToPlay: Boolean,
        inTransition: Boolean
    ): Boolean {
        if (!enabled) return false
        if (!isNetworkSong || networkSource == "weather") return false
        if (!wantsToPlay || inTransition) return false
        if (actualDurationMs <= 0 || actualDurationMs > SHORT_TRACK_THRESHOLD_MS) return false
        // 元数据本来就是短歌（1..60s）⇒ 不是试听版，不替换
        if (metadataDurationMs in 1..SHORT_TRACK_THRESHOLD_MS) return false
        return true
    }
}
