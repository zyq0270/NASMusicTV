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
        // v2.39.43 修订：元数据时长不再作为反证。
        // 试听版在源站侧的元数据本身就可能写成 30s（搜索结果即试听版），旧判据把
        // 最需要替换的场景整体挡掉。用户主动开启开关即视为授权：只要实际时长
        // <= 60s 就尝试替换；真短歌无更长新链接时会保留原曲并提示，
        // AUTO_MAX_ATTEMPTS 同时限制自动次数。
        return true
    }
}
