package com.nasmusic.tv.visualizer.lighthouse

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * P-2：原型 PRNG 的**逐位**复刻（方案 §6.5）。
 *
 * 期望值来自 `tools/lighthouse/golden.json` 的 `prng7919`（由原型 `zi(7919)` 直接跑出）。
 * ⚠️ 因此 [LighthouseRandom.nextFloat] 必须返回 **Double**：Float 会把 `u/2³²` 舍入到
 * 2⁻²⁵ 网格，1e-12 容差下必红。
 */
class LighthouseRandomTest {

    @Test
    fun `seed 7919 的前四个值逐位相等`() {
        val r = LighthouseRandom.forCycle(0)
        assertEquals(0.69009949849, r.nextFloat(), 1e-12)
        assertEquals(0.741643969901, r.nextFloat(), 1e-12)
        assertEquals(0.377083285013, r.nextFloat(), 1e-12)
        assertEquals(0.808041093871, r.nextFloat(), 1e-12)
    }

    @Test
    fun `按圈号播种`() {
        // seed = 7919 + cycle*104729
        assertEquals(LighthouseRandom(7919 + 3 * 104729).nextFloat(),
            LighthouseRandom.forCycle(3).nextFloat(), 0.0)
    }

    @Test
    fun `输出落在 0 到 1 之间`() {
        val r = LighthouseRandom(12345)
        repeat(2000) {
            val v = r.nextFloat()
            assertEquals("越界：$v", true, v >= 0.0 && v < 1.0)
        }
    }

    @Test
    fun `同一颗种子可复现`() {
        val a = LighthouseRandom(777)
        val b = LighthouseRandom(777)
        repeat(50) { assertEquals(a.nextFloat(), b.nextFloat(), 0.0) }
    }
}