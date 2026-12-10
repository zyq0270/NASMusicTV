package com.nasmusic.tv.backend.network.httpapi

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 单后端的本地节流 + 429 熔断（从 `GdMusicApiService` 原样提取，方案 §9.3 阶段一第 2 条：
 * **行为逐字符不变** —— 窗口 / 去重 / 熔断的数值与判定次序与提取前完全一致）。
 *
 * 三处防御（方案 §4C 二轮订正数值）：
 * 1. 5 分钟滚动窗口总请求 ≤ [maxRequests]（上游限流 50，留 5 次余量）；
 * 2. 同一「曲名+歌手」命中后 30s 内不重复取链；
 * 3. 429 ⇒ 熔断该后端 5 分钟，冷却期直接拒绝（上层回退）。
 *
 * ⚠️ 线程安全：本对象会被**并行 prefetch** 同时调用（多个协程各解析一首），
 * 两个容器都是非线程安全的 `ArrayDeque` / `LinkedHashMap` ⇒ 无锁时既会丢更新
 * （窗口计数偏少 ⇒ 绕过限流），也会在并发迭代时抛 `ConcurrentModificationException`。
 * ⛔ 不要用 `synchronized`：锁内要跨挂起点（`admitSearch` 是 suspend）且它是阻塞语义。
 * ⚠️ [Mutex] **不可重入** ⇒ 需要嵌套的场景一律走 `xxxLocked` 形式（调用方已持锁）。
 */
internal class HttpApiThrottle(
    private val clock: () -> Long = System::currentTimeMillis,
    private val windowMs: Long = DEFAULT_WINDOW_MS,
    private val maxRequests: Int = DEFAULT_MAX_REQUESTS,
    private val songDedupeMs: Long = DEFAULT_SONG_DEDUPE_MS,
    private val circuitBreakMs: Long = DEFAULT_CIRCUIT_BREAK_MS,
) {
    private val stateMutex = Mutex()

    /** 滚动窗口内的请求时间戳。⚠️ 该字段的所有访问点必须持 [stateMutex]。 */
    private val requestTimes = ArrayDeque<Long>()

    /** 最近一次取链的「曲名+歌手」→ 时间。⚠️ 该字段的所有访问点必须持 [stateMutex]。 */
    private val lastPlayAttempt = LinkedHashMap<String, Long>()

    /** 429 熔断到期时间（0 = 未熔断）。单字段单次读写，`@Volatile` 足够。 */
    @Volatile
    private var circuitBreakUntil = 0L

    companion object {
        const val DEFAULT_WINDOW_MS = 5 * 60 * 1000L
        const val DEFAULT_MAX_REQUESTS = 45
        const val DEFAULT_SONG_DEDUPE_MS = 30 * 1000L
        const val DEFAULT_CIRCUIT_BREAK_MS = 5 * 60 * 1000L

        /** `lastPlayAttempt` 硬上限（去重窗口只有 30s，正常远达不到；只防无限累积） */
        const val MAX_DEDUPE_ENTRIES = 512
    }

    /** 搜索侧的配额判定：自持锁入口。 */
    suspend fun admitSearch(): Boolean = stateMutex.withLock { admitRequestLocked(clock()) }

    /**
     * 「同曲 30s 去重」+「窗口配额预留」**原子完成**。
     *
     * 成功时已把本次尝试记入 [lastPlayAttempt] 并在 [requestTimes] 占位（与提取前同序：
     * 去重在配额之前判定、配额失败**不**落去重时间戳）。
     *
     * @return true = 允许发请求；false = 去重命中或配额已满
     */
    suspend fun beginResolve(dedupeKey: String): Boolean = stateMutex.withLock {
        val now = clock()
        val last = lastPlayAttempt[dedupeKey]
        if (last != null && now - last < songDedupeMs) return@withLock false
        if (!admitRequestLocked(now)) return@withLock false
        // 先 remove 再 put：LinkedHashMap 对**已存在**的 key 执行 put **不改变插入顺序**，
        // 只有这样才能保证「插入顺序 == 最近一次取链时间顺序」⇒ prune 的年龄裁剪
        // 才是从头开始的一段前缀。
        lastPlayAttempt.remove(dedupeKey)
        lastPlayAttempt[dedupeKey] = now
        pruneLocked(now)
        true
    }

    /** 命中 429：立即熔断 [circuitBreakMs]。 */
    fun onTooManyRequests() {
        circuitBreakUntil = clock() + circuitBreakMs
    }

    /** 熔断期内拒绝一切请求（调度器据此跳过该后端）。 */
    fun isCircuitBroken(): Boolean = clock() < circuitBreakUntil

    /**
     * 全局节流 + 429 熔断，二者都是本地状态，不依赖外部探测。
     *
     * ⚠️ **调用方必须已持 [stateMutex]**（[Mutex] 不可重入）：它直接读写 [requestTimes]。
     */
    private fun admitRequestLocked(now: Long): Boolean {
        if (now < circuitBreakUntil) return false
        // 滑动窗口淘汰也在锁内（原实现是裸 `while` + `removeFirst()`，并发下会与迭代打架）
        while (requestTimes.isNotEmpty() && now - requestTimes.first() >= windowMs) {
            requestTimes.removeFirst()
        }
        if (requestTimes.size >= maxRequests) return false
        requestTimes.addLast(now)
        return true
    }

    /**
     * [lastPlayAttempt] 的容量 / 时效裁剪（LRU 语义，淘汰顺序 = 插入顺序）。
     *
     * ⚠️ **调用方必须已持 [stateMutex]**。去重窗口只有 [songDedupeMs]，更早的条目已无意义；
     * 无上限时这张表会被「每首放过的歌」无限撑大。
     */
    private fun pruneLocked(now: Long) {
        val it = lastPlayAttempt.entries.iterator()
        while (it.hasNext()) {
            if (now - it.next().value >= songDedupeMs) it.remove() else break
        }
        while (lastPlayAttempt.size > MAX_DEDUPE_ENTRIES) {
            val oldest = lastPlayAttempt.keys.firstOrNull() ?: break
            lastPlayAttempt.remove(oldest)
        }
    }
}

/**
 * 单后端的健康统计（方案 §4B 语义对齐 `MetingEndpointHealth` 的**平台级**那一档）：
 * - 连续 3 次失败 ⇒ 冷却 5 分钟（COOLDOWN），只影响这一个后端；
 * - 命中 429 ⇒ 立即冷却 5 分钟（不经连败计数）；
 * - 成功清计数与冷却 ⇒ HEALTHY；连败 1~2 次 ⇒ DEGRADED。
 *
 * ⛔ 不要给后端凭空加「整通道级」的二级统计 —— 通道内各后端互相独立，
 * 一个后端死掉不该影响其它后端（方案 §9.1）。
 *
 * ⚠️ 线程安全：`markFailure` / `markSuccess` 在 IO 线程（取链 / 搜索链）调用，
 * `status` 在主线程（设置页徽标）与 IO 线程（健康排序）都会访问 ⇒ 内部原子更新。
 */
internal class BackendHealth(
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /**
     * MED-1：把「连败计数 + 冷却截止」合成单一不可变快照，一次 CAS 原子替换。
     * 旧实现 streak(AtomicInteger) 与 cooldownUntil(@Volatile) 跨字段非原子，
     * 并发下会被拆成半更新状态；公开方法签名与语义保持不变。
     */
    private data class HealthState(val streak: Int, val cooldownUntil: Long)

    private val state = java.util.concurrent.atomic.AtomicReference(HealthState(0, 0L))

    companion object {
        const val FAIL_THRESHOLD = 3
        const val COOLDOWN_MS = 5 * 60 * 1000L
    }

    fun markSuccess() {
        state.set(HealthState(0, 0L))
    }

    /** 普通失败（非 429）：连败计数；达到阈值进冷却。 */
    fun markFailure() {
        while (true) {
            val current = state.get()
            val next = current.streak + 1
            val until = if (next >= FAIL_THRESHOLD) clock() + COOLDOWN_MS else current.cooldownUntil
            if (state.compareAndSet(current, HealthState(next, until))) return
        }
    }

    /** 命中 429 / 预热失败等「明确不可用」：直接冷却，不经连败计数。 */
    fun markUnavailable() {
        state.set(HealthState(FAIL_THRESHOLD, clock() + COOLDOWN_MS))
    }

    fun status(): HttpApiBackend.Status {
        while (true) {
            val current = state.get()
            val until = current.cooldownUntil
            if (until != 0L && clock() < until) return HttpApiBackend.Status.COOLDOWN
            if (until != 0L) {
                // 冷却到期：顺手清计数（与 MetingEndpointHealth.statusOf 同口径），
                // 否则徽标会卡在降级态。CAS 失败说明并发写入，重读最新快照再判。
                if (!state.compareAndSet(current, HealthState(0, 0L))) continue
                return HttpApiBackend.Status.HEALTHY
            }
            return when (current.streak) {
                0 -> HttpApiBackend.Status.HEALTHY
                in 1 until FAIL_THRESHOLD -> HttpApiBackend.Status.DEGRADED
                else -> HttpApiBackend.Status.COOLDOWN
            }
        }
    }
}
