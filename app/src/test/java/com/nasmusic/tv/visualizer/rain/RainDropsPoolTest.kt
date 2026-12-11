package com.nasmusic.tv.visualizer.rain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 雨滴对象池的**容量与去重不变量**回归（2026-12-11 真机黑屏根因）。
 *
 * 真机日志：
 * ```
 * W VisualizerStage: renderer draw failed, skipped frame: RainOnGlassRenderer
 * W VisualizerStage: java.lang.ArrayIndexOutOfBoundsException: length=900; index=900
 *     at RainDrops.spawn(RainDrops.kt:67)      ← order[size++] = slot
 *     at RainPhysics.addRain(RainPhysics.kt:138)
 *     at RainOnGlassRenderer.drawContent(RainOnGlassRenderer.kt:193)
 * ```
 *
 * 成因：`wipe` / `runSweep` 在 `updateDrops` 末尾的 `compact()` **之后**才把雨滴标 `dead`，
 * 该死槽仍留在 `order` 里；下一帧 `spawn` 复用该槽时无条件 `order[size++] = slot` ⇒
 * 同一槽在 `order` 里出现两次，`compact()` 只筛 `dead` 不去重 ⇒ `size` 虚高到 900，
 * 写 `order[900]` 越界；且越界那一步 `size` 已自增到 901，**之后每帧都抛** ⇒ 效果区永久黑。
 *
 * 本测试锁住三条不变量：
 * 1. `size ≤ capacity`（永不再越界）；
 * 2. `size` 恒等于活跃槽数（`dead == false` 的个数）；
 * 3. 池满时 `spawn` 返回 `-1`（与原型 `null` 一致），不抛异常。
 */
class RainDropsPoolTest {

    private val cap = RainConst.MAXD

    private fun activeCount(d: RainDrops): Int {
        var n = 0
        for (i in 0 until d.capacity) if (!d.dead[i]) n++
        return n
    }

    @Test
    fun 满池后继续生成只返回负一而不越界() {
        val d = RainDrops()
        val rand = RainRandom()
        var spawned = 0
        while (d.spawn(1.0, 1.0, 2.0, false, rand) >= 0) spawned++
        assertEquals("池容量 = MAXD", cap, spawned)
        assertEquals("size 必须等于容量", cap, d.size)
        assertEquals("池满时返回 -1（原型 null）", -1, d.spawn(1.0, 1.0, 2.0, false, rand))
        assertEquals("被拒的 spawn 不得改动 size", cap, d.size)
    }

    @Test
    fun 未压实前复用已标死槽不得重复入列() {
        val d = RainDrops()
        val rand = RainRandom()
        // 先占三个槽
        val s0 = d.spawn(0.0, 0.0, 2.0, false, rand)
        d.spawn(1.0, 1.0, 2.0, false, rand)
        d.spawn(2.0, 2.0, 2.0, false, rand)
        assertEquals(3, d.size)

        // 模拟 sweep：标死 0 号槽 —— 但**不**调用 compact()（真机就是这个顺序）
        d.dead[s0] = true
        assertEquals("标死后槽数没变", 3, d.size)

        // 下一帧 addRain 会优先复用 0 号槽
        val again = d.spawn(3.0, 3.0, 2.0, false, rand)
        assertEquals("应复用 0 号槽", s0, again)
        assertEquals("不得重复入列", 3, d.size)
        assertEquals("size 必须等于活跃槽数", activeCount(d), d.size)
    }

    @Test
    fun 压实后复用槽正常入列且下标一致() {
        val d = RainDrops()
        val rand = RainRandom()
        val s0 = d.spawn(0.0, 0.0, 2.0, false, rand)
        d.spawn(1.0, 1.0, 2.0, false, rand)
        d.dead[s0] = true
        d.compact()
        assertEquals("压实摘掉死槽", 1, d.size)

        val again = d.spawn(3.0, 3.0, 2.0, false, rand)
        assertEquals("复用 0 号槽", s0, again)
        assertEquals(2, d.size)
        assertEquals(activeCount(d), d.size)
        // order 中槽位不重复
        val seen = BooleanArray(d.capacity)
        for (i in 0 until d.size) {
            val s = d.order[i]
            assertTrue("order 出现重复槽位 $s", !seen[s])
            seen[s] = true
        }
    }

    @Test
    fun 长时间随机标死压实后不变量始终成立() {
        val d = RainDrops()
        val rand = RainRandom()
        val seen = BooleanArray(cap)
        // 固定种子 + 固定步数，可复现；覆盖「标死 → 未压实 → 再 spawn」的交替路径
        for (step in 0 until 20_000) {
            val r = rand.next()
            if (r < 0.6) {
                val slot = d.spawn(rand.next(), rand.next(), 2.0, false, rand)
                assertTrue("spawn 不得返回越界槽", slot < d.capacity)
            } else if (r < 0.9 && d.size > 0) {
                // 随机标死一个活跃槽（**可能发生在 compact 之后**，正是真机路径）
                d.dead[d.order[(rand.next() * d.size).toInt().coerceIn(0, d.size - 1)]] = true
            } else {
                d.compact()
                // 压实之后 size 必须精确等于活跃槽数
                assertEquals("压实后 size 必须等于活跃槽数（step=$step）", activeCount(d), d.size)
            }
            assertTrue("size 不得超过容量（step=$step）", d.size <= d.capacity)
            // order 内不得出现重复槽位：重复正是真机越界的前置条件
            java.util.Arrays.fill(seen, false)
            for (i in 0 until d.size) {
                val s = d.order[i]
                assertTrue("order 出现重复槽位 $s（step=$step）", !seen[s])
                seen[s] = true
            }
        }
        d.compact()
        assertEquals("收尾压实后 size 必须等于活跃槽数", activeCount(d), d.size)
    }
}