package com.nasmusic.tv.visualizer.rain

/**
 * E58「午夜窗雨」的雨滴对象池（原型 `pool` + `drops`，见原型 315-327、426-428）。
 *
 * ## 为什么是 `DoubleArray` 结构体数组，而不是 `data class Drop`
 * 900 滴 × 每帧「粘滑 → 横向 → 分裂 → 合并 → 压实」两轮遍历 ⇒ 用对象数组会产生
 * 每帧近千次字段写入 + 压实期的引用搬移（GC 压力），且 `PerfBudgetContractTest` 的
 * 「`drawContent` 零分配」红线也要求对象在 `onEnter` 期一次性备好。
 * ⇒ 每字段一条 `DoubleArray(MAXD)`，槽位下标即对象身份。
 *
 * ## 两条必须保住的**顺序语义**
 * 1. `spawn` 从 **0 号开始找第一个 dead 槽**（原型 `for (i…) if (pool[i].dead)`）——
 *    槽位复用顺序变了，`drops` 的遍历顺序就变，合并命中的对象就会变 ⇒ golden 对不上。
 * 2. 压实是**稳定**的（原型 `drops[w++] = drops[i]`）：`order` 只做「按原顺序前移」，
 *    ⛔ 不用交换式压实（会打乱合并判定的先后）。
 *
 * ⚠️ 物理量一律 `Double`：golden 用 1e-6 容差逐值对拍，`Float` 在串联乘法后误差会超。
 */
internal class RainDrops {

    private val cap = RainConst.MAXD

    val x = DoubleArray(cap)
    val y = DoubleArray(cap)
    val r = DoubleArray(cap)
    val vy = DoubleArray(cap)
    val t = DoubleArray(cap)
    val seed = DoubleArray(cap)
    val trail = DoubleArray(cap)
    val stick = DoubleArray(cap)
    val moving = BooleanArray(cap)
    val dead = BooleanArray(cap)

    /** 活跃槽位的**原始顺序**列表（`drops[]` 的等价物）。 */
    val order = IntArray(cap)

    /**
     * 槽位 → 它在 [order] 中的下标；`-1` = 该槽不在活跃列表里。
     *
     * ⚠️ 加这条索引是为了**去重**：`wipe` / `runSweep` 在 `updateDrops` 末尾的 `compact()`
     * **之后**才把雨滴标 `dead`（`RainPhysics.kt:272` / 334），该死槽仍留在 `order` 里；
     * 下一帧 `addRain` → `spawn` 复用该槽时若无条件 `order[size++] = slot`，
     * 同一槽会在 `order` 里出现**两次**，而 `compact()` 只筛 `dead`、不去重 ⇒ `size` 虚高，
     * 最终写 `order[900]` 抛 `ArrayIndexOutOfBoundsException: length=900; index=900`
     * （真机 2026-12-11：效果区播放一段时间后永久黑屏的实际根因）。
     */
    private val orderPos = IntArray(cap) { -1 }

    /** [order] 的有效长度。 */
    var size = 0
        private set

    init {
        java.util.Arrays.fill(dead, true)
    }

    /** 槽位数组容量（= [RainConst.MAXD]），供 golden 快照回读。 */
    val capacity: Int get() = cap

    fun reset() {
        java.util.Arrays.fill(dead, true)
        java.util.Arrays.fill(moving, false)
        java.util.Arrays.fill(orderPos, -1)
        size = 0
    }

    /** 原型 `spawnDrop`：找第一个空槽；池满返回 `-1`（原型返回 `null`）。 */
    fun spawn(x0: Double, y0: Double, r0: Double, isMoving: Boolean, rand: RainRandom): Int {
        var slot = -1
        for (i in 0 until cap) if (dead[i]) { slot = i; break }
        if (slot < 0) return -1
        // ⚠️ 容量硬守卫（第二重保险）：`order` 容量 = `cap`，`size` 一旦到 `cap` 再写就是
        //    真机那条 `length=900; index=900`。先压实一次，仍满就照原型「池满返回 null」。
        if (size >= cap) {
            compact()
            if (size >= cap) return -1
        }
        x[slot] = x0; y[slot] = y0; r[slot] = r0; vy[slot] = 0.0; t[slot] = 0.0
        // ⚠️ 三次随机的**调用顺序**照抄原型 323-324：seed → trail → stick。
        seed[slot] = rand.next() * 100.0
        moving[slot] = isMoving
        dead[slot] = false
        trail[slot] = RainConst.TRAIL_BASE_ON_SPAWN + rand.next() * RainConst.TRAIL_RANGE_ON_SPAWN
        stick[slot] = rand.next()
        // ⚠️ 一个槽在 `order` 里**只能占一个位置**（见 [orderPos] 注释）：
        //    已入列的槽（含被 sweep 标 dead、尚未 compact 的）就地复用，⛔ 不再追加。
        if (orderPos[slot] < 0) {
            order[size] = slot
            orderPos[slot] = size
            size++
        }
        return slot
    }

    /** 稳定压实（原型 426-428）：保留 `order` 原顺序，把 dead 槽摘掉。 */
    fun compact() {
        var w = 0
        for (i in 0 until size) {
            val s = order[i]
            if (!dead[s]) {
                order[w] = s
                orderPos[s] = w
                w++
            } else {
                orderPos[s] = -1
            }
        }
        size = w
    }

    /** 仅供 golden / 测试：按活跃顺序读槽位下标。 */
    fun slotAt(index: Int): Int = order[index]
}