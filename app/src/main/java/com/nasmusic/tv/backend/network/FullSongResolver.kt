package com.nasmusic.tv.backend.network

import com.nasmusic.tv.data.model.Song

/**
 * 短曲重解析会话（v1.5 §4.2）：`logicalKey` 跨替换产物保持不变，
 * 已拒 URL 指纹 / 已试候选 id / 自动次数都挂在会话上，不按 `song.id` 记。
 */
data class ReloadSession(
    val logicalKey: String,
    val rejectedUrls: MutableSet<String>,
    val rejectedIds: MutableSet<String>,
    var autoAttempts: Int = 0
)

/**
 * 统一重解析编排（纯逻辑 + lambda 注入，单测不打网络）。
 *
 * 一次调用 = 一条策略链：S0 原曲强刷 → S1 同源候选 → S2 跨源候选，
 * 停在第一条「未被拒且可播」的链接；⛔ 一次点击不等于「一定拿到完整版」。
 */
class FullSongResolver(
    private val forceRefresh: suspend (Song, Int, Set<String>) -> ResolveResult,
    private val sameSource: suspend (Song, Set<String>, Set<String>) -> CandidatePicker.Replacement?,
    private val crossSource: suspend (Song, Set<String>, Set<String>) -> NetworkMusicManager.CrossSourceResult?
) {

    enum class Strategy { FORCE_REFRESH, SAME_SOURCE, CROSS_SOURCE }

    data class Result(
        val song: Song,
        val playUrl: String,
        val strategy: Strategy,
        val actualQuality: Int
    )

    suspend fun resolve(song: Song, quality: Int, session: ReloadSession): Result? {
        // S0：原曲强刷（指纹闸门在 manager / service 两层均有，此处再兜一次）
        val forced = forceRefresh(song, quality, session.rejectedUrls)
        if (forced.isSuccess && !forced.url.isNullOrBlank() &&
            !PlayUrlFingerprint.isRejected(forced.url, session.rejectedUrls)
        ) {
            return Result(song, forced.url!!, Strategy.FORCE_REFRESH, forced.actualQuality)
        }
        forced.url?.let { session.rejectedUrls.add(PlayUrlFingerprint.of(it) ?: it) }

        // S1：同源候选
        val same = sameSource(song, session.rejectedUrls, session.rejectedIds)
        if (same != null && !PlayUrlFingerprint.isRejected(same.playUrl, session.rejectedUrls)) {
            session.rejectedIds.add(same.song.id)
            return Result(same.song, same.playUrl, Strategy.SAME_SOURCE, quality)
        }
        same?.let { session.rejectedUrls.add(PlayUrlFingerprint.of(it.playUrl) ?: it.playUrl) }

        // S2：跨源候选
        val cross = crossSource(song, session.rejectedUrls, session.rejectedIds)
        if (cross != null && !PlayUrlFingerprint.isRejected(cross.playUrl, session.rejectedUrls)) {
            session.rejectedIds.add(cross.replacement.id)
            return Result(cross.replacement, cross.playUrl, Strategy.CROSS_SOURCE, quality)
        }
        return null
    }
}
