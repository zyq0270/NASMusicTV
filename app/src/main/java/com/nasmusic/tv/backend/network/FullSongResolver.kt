package com.nasmusic.tv.backend.network

import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.util.AppLog

/**
 * 短曲重解析会话（v1.5 §4.2）：`logicalKey` 跨替换产物保持不变，
 * 已拒 URL 指纹 / 已试候选 id / 自动次数都挂在会话上，不按 `song.id` 记。
 */
data class ReloadSession(
    val logicalKey: String,
    val rejectedUrls: MutableSet<String>,
    val rejectedIds: MutableSet<String>,
    var autoAttempts: Int = 0,
    /**
     * 单次 resolve 的成本预算（墙钟 + 探测配额 + 探测结果缓存），S0/S1/S2 共用一个实例。
     * 默认新建 ⇒ 既有 3 参构造调用行为不变。
     */
    val budget: ReplacementBudget = ReplacementBudget()
)

/**
 * 统一重解析编排（纯逻辑 + lambda 注入，单测不打网络）。
 *
 * 一次调用 = 一条策略链：S0 原曲强刷 → S1 同源候选 → S2 多源候选（同源没有才走），
 * 停在第一条「未被拒、可播、且**不是短曲**」的链接；⛔ 一次点击不等于「一定拿到完整版」。
 *
 * 「扩展重解析范围」开关原样透传给 S1 / S2 两层：关 = 两层都只收同名同歌手；
 * 开 = 两层都扩展收 live / 歌手「-」这类版本，不做优先级排序，先找到可用者即用。
 * 开关打开时命中的若不是「同名同歌手」，策略标为 [Strategy.EXTENDED]（提示文案用）。
 *
 * ⚠️ 每条候选链接在放行前都过一次**真实时长探测**（第 3 轮修订）：网易云这类源每次
 * 返回的直链路径里都带新的日期 / 签名段，URL 指纹每次不同，但内容仍是同一首试听版——
 * 不实测时长就会「换了个链接还是 30 秒」，两秒内把自动次数耗光。探测不到时长的按未知放行。
 */
class FullSongResolver(
    private val forceRefresh: suspend (Song, Int, Set<String>) -> ResolveResult,
    private val sameSource: suspend (Song, Set<String>, Set<String>, Boolean, ReplacementBudget) -> NetworkMusicManager.CrossSourceResult?,
    private val crossSource: suspend (Song, Set<String>, Set<String>, Boolean, ReplacementBudget) -> NetworkMusicManager.CrossSourceResult?,
    /** 返回真实时长毫秒；失败 / 超时 / 未知返回 -1（按未知放行）。 */
    private val probeDuration: suspend (Song, String) -> Long = { _, _ -> -1L },
    private val shortTrackThresholdMs: Long = ShortTrackPolicy.SHORT_TRACK_THRESHOLD_MS
) {

    enum class Strategy { FORCE_REFRESH, SAME_SOURCE, CROSS_SOURCE, EXTENDED }

    data class Result(
        val song: Song,
        val playUrl: String,
        val strategy: Strategy,
        val actualQuality: Int
    )

    suspend fun resolve(
        song: Song,
        quality: Int,
        session: ReloadSession,
        extendedEnabled: Boolean = false
    ): Result? {
        // S0：原曲强刷（指纹闸门在 manager / service 两层均有，此处再兜一次）
        val forced = forceRefresh(song, quality, session.rejectedUrls)
        if (forced.isSuccess && accept(song, forced.url, session)) {
            return Result(song, forced.url!!, Strategy.FORCE_REFRESH, forced.actualQuality)
        }
        forced.url?.let { session.rejectedUrls.add(PlayUrlFingerprint.of(it) ?: it) }

        // S1：同源候选（优先）
        val same = if (session.budget.expired()) null
        else sameSource(song, session.rejectedUrls, session.rejectedIds, extendedEnabled, session.budget)
        if (same != null && accept(same.replacement, same.playUrl, session)) {
            session.rejectedIds.add(same.replacement.id)
            return Result(same.replacement, same.playUrl, strategyOf(same, song, Strategy.SAME_SOURCE), quality)
        }

        // S2：多源候选（同源没有才走）
        val cross = if (session.budget.expired()) null
        else crossSource(song, session.rejectedUrls, session.rejectedIds, extendedEnabled, session.budget)
        if (cross != null && accept(cross.replacement, cross.playUrl, session)) {
            session.rejectedIds.add(cross.replacement.id)
            return Result(cross.replacement, cross.playUrl, strategyOf(cross, song, Strategy.CROSS_SOURCE), quality)
        }
        return null
    }

    /**
     * 开关打开时命中的若不是「同名同歌手」（live 版 / 歌手「-」等），标为扩展范围。
     *
     * ⚠️ 网盘文件名变体命中时必须拿**命中的身份**判等，而不是原曲的脏 title/artist：
     * 原 `周杰伦-晴天` → 命中 `晴天`/`周杰伦`，拿原值判等必然失败 ⇒ 误标 EXTENDED ⇒
     * 提示「歌手或版本与原曲不同」，即使用户扩展开关是关的、命中的就是同一首（P0-1）。
     */
    private fun strategyOf(hit: NetworkMusicManager.CrossSourceResult, song: Song, base: Strategy): Strategy {
        val id = hit.matchedIdentity
        val originalTitle = id?.title ?: song.title
        val originalArtist = id?.artist ?: song.artist
        return if (ExtendedCandidateMatcher.isSameNameSameArtist(
                hit.replacement.title, hit.replacement.artist, originalTitle, originalArtist)
        ) base else Strategy.EXTENDED
    }

    /**
     * 候选链接放行判定：非空、未被拒，且实测时长不是短曲。
     * 不放行的链接指纹记入会话，后续层不再重复拿到它。
     */
    private suspend fun accept(song: Song, url: String?, session: ReloadSession): Boolean {
        if (url.isNullOrBlank()) return false
        if (PlayUrlFingerprint.isRejected(url, session.rejectedUrls)) return false
        val budget = session.budget
        // 会话内缓存命中：manager 层已探过同一条链接，⛔ 不再重复探测（P0-3）
        val cached = budget.cachedDuration(url)
        val durationMs = when {
            cached != null -> cached
            !budget.canProbe(url) -> {
                AppLog.e("ShortTrackReload", "accept: 探测配额用尽（${budget.probeCount()}），按时长未知放行")
                -1L
            }
            else -> try {
                probeDuration(song, url).also { budget.recordProbe(url, it) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                budget.recordProbe(url, -1L)
                -1L
            }
        }
        if (durationMs > 0 && durationMs <= shortTrackThresholdMs) {
            AppLog.e("ShortTrackReload", "accept: 仍是短曲 ${durationMs}ms，丢弃 title='${song.title}'")
            session.rejectedUrls.add(PlayUrlFingerprint.of(url) ?: url)
            return false
        }
        AppLog.e("ShortTrackReload", "accept: 放行 duration=${durationMs}ms title='${song.title}'")
        return true
    }
}
