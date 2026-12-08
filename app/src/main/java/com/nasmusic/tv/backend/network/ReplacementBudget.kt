package com.nasmusic.tv.backend.network

/**
 * 单次短曲重解析的**成本预算**（评估文档参数口径表 / P0-3 / P1-5）。
 *
 * 一次 `FullSongResolver.resolve` = 一个预算实例（挂在 [ReloadSession] 上，S0/S1/S2 共用）：
 * - 墙钟：单次 resolve ≤ [BaiduFilenameIdentity.RESOLVE_BUDGET_MS]，超时按「未找到」收敛，
 *   ⛔ 不让「查找中」提示无限挂着（coordinator 原本只有 generation 校验，没有墙钟）；
 * - 探测：URL 指纹去重后总数 ≤ [BaiduFilenameIdentity.MAX_PROBES]，且**结果会话内缓存**——
 *   manager 层 `isStillTrial` 与 resolver 层 `accept` 原本对同一条链接各探一次，
 *   变体扩候选后探测次数成倍、累计可达数十秒。
 *
 * ⚠️ 探测数用尽后不再探测，按「时长未知」放行（与既有 `probeDuration` 失败返回 -1 同口径），
 * ⛔ 不因为预算用尽就把候选判死——那会把本能命中的完整版挡掉。
 *
 * 非线程安全：一次 resolve 内串行使用（S1 → S2 顺序执行）。
 */
class ReplacementBudget(
    private val nowMs: () -> Long = System::currentTimeMillis,
    val budgetMs: Long = BaiduFilenameIdentity.RESOLVE_BUDGET_MS,
    private val maxProbes: Int = BaiduFilenameIdentity.MAX_PROBES
) {
    private val startedAt = nowMs()

    /** 指纹 → 实测时长（毫秒）；-1 = 探测失败/未知，同样缓存避免重复探测。 */
    private val durations = HashMap<String, Long>()

    /** 已消耗探测配额的指纹（去重后计数）。 */
    private val probed = LinkedHashSet<String>()

    fun expired(): Boolean = nowMs() - startedAt >= budgetMs

    fun remainingMs(): Long = (budgetMs - (nowMs() - startedAt)).coerceAtLeast(0L)

    /** 该指纹的已知时长；null = 尚未探测过。指纹不可解析时按原串查（与 [recordProbe] 同口径）。 */
    fun cachedDuration(url: String?): Long? {
        if (url.isNullOrBlank()) return null
        return durations[PlayUrlFingerprint.of(url) ?: url]
    }

    /** 是否还能为这条链接消耗一次探测配额（已缓存的不占配额）。 */
    fun canProbe(url: String?): Boolean {
        val fp = PlayUrlFingerprint.of(url) ?: return true
        if (durations.containsKey(fp)) return false
        return probed.size < maxProbes
    }

    /** 记录一次探测结果（缓存 + 计入配额）。指纹不可解析时只缓存原串，⛔ 不参与配额。 */
    fun recordProbe(url: String?, durationMs: Long) {
        if (url.isNullOrBlank()) return
        val fp = PlayUrlFingerprint.of(url)
        durations[fp ?: url] = durationMs
        if (fp != null) probed.add(fp)
    }

    /** 已消耗的探测次数（去重后），供留痕与单测断言。 */
    fun probeCount(): Int = probed.size
}