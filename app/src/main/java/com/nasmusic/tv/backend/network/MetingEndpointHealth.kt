package com.nasmusic.tv.backend.network

import java.util.concurrent.ConcurrentHashMap

/**
 * Meting 端点健康统计（方案 §4B）：**单级**（端点级），对齐 `LxSourceRegistry` 的平台级语义。
 *
 * - 连续 3 次失败 ⇒ 该端点降级 5 分钟，只影响这一个端点；
 * - 成功清计数与降级；
 * - 用户显式选择的端点不被移出链，只在**其余候选**里按健康度降序（`sortByHealth`）。
 *
 * M3（第二轮）：封面链新增**独立**健康度桶（[coverStreak] / [coverCooldownUntil]）。
 * 「搜索能返回歌曲但所有条目 pic 为空」对该用途就是失败，必须降级；但它对歌词/播放链
 * 仍是合法响应，不能污染通用桶。所有带 `coverPurpose` 形参的入口走封面桶，默认仍走通用桶。
 *
 * M2（2026-12-20 审查）：`statusOf` 也接受 `coverPurpose`，设置页可同时看两桶；
 * 内部不再 new `Buckets` 临时对象（搜索链每端点多次调用，纯属无谓分配）。
 *
 * ⛔ 不要为了「两级语义统一」给端点凭空加脚本级——Meting 没有脚本概念。
 *
 * ⛔ 线程安全：`markFailure/markSuccess` 在 IO 线程（取链 / 搜索链）调用，
 * `statusOf/isHealthy` 在主线程（设置页徽标）与 IO 线程（`sortByHealth`）都会访问
 * ⇒ 内部一律用 `ConcurrentHashMap`（与 `LxSourceRegistry` 一致），消除跨线程数据竞争。
 */
internal class MetingEndpointHealth(
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val streak = ConcurrentHashMap<String, Int>()
    private val cooldownUntil = ConcurrentHashMap<String, Long>()
    private val coverStreak = ConcurrentHashMap<String, Int>()
    private val coverCooldownUntil = ConcurrentHashMap<String, Long>()
    /** L4：CAS 跨阈值写冷却与 markSuccess 清桶必须互斥，否则成功后端点仍可能被冷却。 */
    private val stateLock = Any()

    /** 按用途选桶（不分配对象：返回字段本身的引用）。 */
    private fun streakOf(coverPurpose: Boolean): ConcurrentHashMap<String, Int> =
        if (coverPurpose) coverStreak else streak

    private fun cooldownOf(coverPurpose: Boolean): ConcurrentHashMap<String, Long> =
        if (coverPurpose) coverCooldownUntil else cooldownUntil

    /** 健康三态（设置页徽标，方案 §4B）：正常 / 连败降级 / 失败冷却。 */
    enum class Status { HEALTHY, DEGRADED, COOLDOWN }

    companion object {
        const val FAIL_THRESHOLD = 3
        const val COOLDOWN_MS = 5 * 60 * 1000L
    }

    /**
     * 设置页徽标快照查询；冷却到期时顺手清理计数（与 isHealthy 一致），否则徽标会卡在 DEGRADED。
     *
     * @param coverPurpose true ⇒ 查封面链独立桶（M2：封面链冷却时徽标不再显示「正常」）
     */
    fun statusOf(endpoint: String, coverPurpose: Boolean = false): Status = synchronized(stateLock) {
        // N3（2026-12-20 全量复审）：到期清桶必须在 stateLock 内。旧实现在锁外 remove，
        // 与 markFailure 的 CAS 并发时可删掉刚写入的冷却/streak ⇒ 本应冷却 5 分钟的端点继续被重试。
        val s = streakOf(coverPurpose)
        val c = cooldownOf(coverPurpose)
        val until = c[endpoint]
        if (until != null) {
            if (clock() < until) return Status.COOLDOWN
            c.remove(endpoint)
            s.remove(endpoint)
            return Status.HEALTHY
        }
        if ((s[endpoint] ?: 0) > 0) Status.DEGRADED else Status.HEALTHY
    }

    fun isHealthy(endpoint: String, coverPurpose: Boolean = false): Boolean = synchronized(stateLock) {
        // N3：同上 —— 读侧清桶与写侧 markFailure/markSuccess 共用同一把锁。
        val s = streakOf(coverPurpose)
        val c = cooldownOf(coverPurpose)
        val until = c[endpoint] ?: return true
        if (clock() < until) return false
        c.remove(endpoint)
        s.remove(endpoint)
        true
    }

    fun markFailure(endpoint: String, coverPurpose: Boolean = false) = synchronized(stateLock) {
        val s = streakOf(coverPurpose)
        val c = cooldownOf(coverPurpose)
        // ⚠️ 必须是**单次原子**更新：`streak[e] = (streak[e] ?: 0) + 1` 是「读 → 改 → 写」
        // 三步，并行调用（取链 / 搜索链）会丢更新 ⇒ streak 永远到不了阈值
        // ⇒ 该降级的端点被无限重试。这里用 `putIfAbsent` / `replace` 的 CAS 循环保证原子。
        //
        // ⛔ **不能用 `ConcurrentHashMap.merge(k, 1, BiFunction)`**：它的 lambda 参数类型是
        //    `java.util.function.BiFunction`，那是 **API 24** 才有的类；本项目 `minSdk = 22`
        //    且未开 core library desugaring ⇒ 在 API 22/23 设备（电视创维 5.1）上，
        //    D8 为该 lambda 生成的 `MetingEndpointHealth$$ExternalSyntheticLambda2`
        //    **初始化即失败**，ART 记 `Rejecting re-init on previously-failed class`，
        //    之后每次访问都抛 `NoClassDefFoundError`（2026-12-11 电视启动崩溃根因）。
        //    `putIfAbsent` / `replace(K,V,V)` 是 API 1 就有的 `ConcurrentMap` 方法，无 Java 8 类型。
        //
        // 冷却已到期但还没人查过健康状态时先归零（current 端点不走 isHealthy），
        // 否则陈旧 streak 会让之后的失败永远到不了阈值。
        val until = c[endpoint]
        if (until != null && clock() >= until) {
            c.remove(endpoint)
            s.remove(endpoint)
        }
        var next: Int
        while (true) {
            val old = s[endpoint]
            if (old == null) {
                if (s.putIfAbsent(endpoint, 1) == null) {
                    next = 1
                    break
                }
            } else {
                next = old + 1
                if (s.replace(endpoint, old, next)) break
            }
        }
        // 仅在**跨越阈值**的那一刻起算冷却：冷却期内继续失败不刷新截止时间，
        // 否则用户选中的端点每轮重试都会顺延 ⇒ 冷却永不到期。
        if (next == FAIL_THRESHOLD) c[endpoint] = clock() + COOLDOWN_MS
    }

    fun markSuccess(endpoint: String, coverPurpose: Boolean = false) = synchronized(stateLock) {
        streakOf(coverPurpose).remove(endpoint)
        cooldownOf(coverPurpose).remove(endpoint)
    }

    /** 用户显式选中的 `current` 恒排第一；其余按健康度稳定排序（健康在前）。 */
    fun sortByHealth(
        current: String,
        endpoints: List<String>,
        coverPurpose: Boolean = false,
    ): List<String> {
        val stable = endpoints.distinct()
        return buildList {
            if (current in stable) add(current)
            stable.filter { it != current }.sortedBy { !isHealthy(it, coverPurpose) }.forEach { add(it) }
        }
    }
}