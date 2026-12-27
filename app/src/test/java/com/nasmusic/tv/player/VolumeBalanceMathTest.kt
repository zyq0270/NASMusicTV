package com.nasmusic.tv.player

import com.nasmusic.tv.data.model.VolumeBalance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 音量平衡纯函数口径测试（方案 docs/archive/volume-balance-dev-plan.md §12.2 单测锚点 / §八）。
 * 容差 1e-4（`pctFromLufs(-16)` 实际 53.333332 与锚点写法 53.333 的差 3.3e-4 ⇒ 该条用 1e-3）。
 */
class VolumeBalanceMathTest {

    // ── 常量 / 预设档位 ──────────────────────────────────────────────────────

    @Test
    fun `constants and presets match the plan`() {
        assertEquals(-23, VolumeBalance.TARGET_MIN_LUFS)
        assertEquals(-12, VolumeBalance.TARGET_MAX_LUFS)
        assertEquals(-16, VolumeBalance.TARGET_DEFAULT_LUFS)
        assertEquals(1, VolumeBalance.STEP_LUFS)
        assertEquals(24f, VolumeBalance.MAX_CUT_DB, 0f)
        assertEquals(24f, VolumeBalance.MAX_BOOST_DB, 0f)
        assertEquals(24, VolumeBalance.MAX_BOOST_LIMIT)
        assertEquals(-18f, VolumeBalance.RG_REF_LUFS, 0f)
        assertEquals(-1f, VolumeBalance.CEIL_DB, 0f)
        assertEquals(listOf(-23, -18, -16, -14, -12), VolumeBalance.PRESETS)
        assertTrue("默认档 -16 必须在合法域内", VolumeBalance.TARGET_DEFAULT_LUFS in
            VolumeBalance.TARGET_MIN_LUFS..VolumeBalance.TARGET_MAX_LUFS)
        assertTrue("预设档全部在合法域内", VolumeBalance.PRESETS.all {
            it in VolumeBalance.TARGET_MIN_LUFS..VolumeBalance.TARGET_MAX_LUFS
        })
        assertTrue("默认档在预设列表里", VolumeBalance.TARGET_DEFAULT_LUFS in VolumeBalance.PRESETS)
    }

    // ── clampTarget ─────────────────────────────────────────────────────────

    @Test
    fun `clampTarget keeps valid range and clamps out of range`() {
        assertEquals(-23, VolumeBalance.clampTarget(-23))
        assertEquals(-12, VolumeBalance.clampTarget(-12))
        assertEquals(-16, VolumeBalance.clampTarget(-16))
        assertEquals(-23, VolumeBalance.clampTarget(-24))
        assertEquals(-23, VolumeBalance.clampTarget(-100))
        assertEquals(-12, VolumeBalance.clampTarget(-11))
        assertEquals(-12, VolumeBalance.clampTarget(0))
        assertEquals(-12, VolumeBalance.clampTarget(99))
    }

    // ── pctFromLufs / lufsFromLegacyPct ─────────────────────────────────────

    @Test
    fun `pctFromLufs derives percentages from lufs`() {
        assertEquals(40f, VolumeBalance.pctFromLufs(-18), 1e-4f)
        assertEquals(53.333f, VolumeBalance.pctFromLufs(-16), 1e-3f)
        assertEquals(53.3333f, VolumeBalance.pctFromLufs(-16), 1e-4f)
        assertEquals(100f / 15f, VolumeBalance.pctFromLufs(-23), 1e-4f)
        assertEquals(80f, VolumeBalance.pctFromLufs(-12), 1e-4f)
        // 越界输入先夹回 LUFS 档位再换算
        assertEquals(VolumeBalance.pctFromLufs(-23), VolumeBalance.pctFromLufs(-100), 1e-4f)
        assertEquals(80f, VolumeBalance.pctFromLufs(0), 1e-4f)
    }

    @Test
    fun `lufsFromLegacyPct inverts pctFromLufs and clamps`() {
        assertEquals(-18, VolumeBalance.lufsFromLegacyPct(40))
        assertEquals(-23, VolumeBalance.lufsFromLegacyPct(0))
        assertEquals(-12, VolumeBalance.lufsFromLegacyPct(100))
        // -24 + 15*53/100 = -16.05 → toInt() = -16
        assertEquals(-16, VolumeBalance.lufsFromLegacyPct(53))
        // -24 + 15*54/100 = -15.9 → toInt() = -15
        assertEquals(-15, VolumeBalance.lufsFromLegacyPct(54))
        // 越界百分比夹到 0..100 后再换算
        assertEquals(-23, VolumeBalance.lufsFromLegacyPct(-50))
        assertEquals(-12, VolumeBalance.lufsFromLegacyPct(999))
    }

    // ── trackLufsFromReplayGainDb ───────────────────────────────────────────

    @Test
    fun `trackLufsFromReplayGainDb maps tag gain to track loudness`() {
        assertEquals(-12f, VolumeBalance.trackLufsFromReplayGainDb(-6f)!!, 1e-4f)
        assertEquals(-18f, VolumeBalance.trackLufsFromReplayGainDb(0f)!!, 1e-4f)
        assertEquals(-24f, VolumeBalance.trackLufsFromReplayGainDb(6f)!!, 1e-4f)
        assertEquals(-8f, VolumeBalance.trackLufsFromReplayGainDb(-10f)!!, 1e-4f)
        assertNull(VolumeBalance.trackLufsFromReplayGainDb(Float.NaN))
        assertNull(VolumeBalance.trackLufsFromReplayGainDb(Float.POSITIVE_INFINITY))
        assertNull(VolumeBalance.trackLufsFromReplayGainDb(Float.NEGATIVE_INFINITY))
    }

    // ── balanceGainDb ───────────────────────────────────────────────────────

    @Test
    fun `balanceGainDb anchor values and maxBoost override`() {
        // 静曲算足（不按峰值截断）：-16 - (-30) = +14
        assertEquals(14f, VolumeBalance.balanceGainDb(-30f, -16, 24), 1e-4f)
        assertEquals(14f, VolumeBalance.balanceGainDb(-30f, -16), 1e-4f)
        // 大声曲衰减：-16 - (-2) = -14
        assertEquals(-14f, VolumeBalance.balanceGainDb(-2f, -16, 24), 1e-4f)
        // maxBoost 生效：+14 被压到 +6
        assertEquals(6f, VolumeBalance.balanceGainDb(-30f, -16, 6), 1e-4f)
        // maxBoost = 0 ⇒ 只衰减不提升
        assertEquals(0f, VolumeBalance.balanceGainDb(-30f, -16, 0), 1e-4f)
        assertEquals(-14f, VolumeBalance.balanceGainDb(-2f, -16, 0), 1e-4f)
        // maxBoost 越界夹回 0..24：100 ⇒ 24（+14 生效）；-5 ⇒ 0（只衰减不提升 ⇒ 0 dB）
        assertEquals(14f, VolumeBalance.balanceGainDb(-30f, -16, 100), 1e-4f)
        assertEquals(0f, VolumeBalance.balanceGainDb(-30f, -16, -5), 1e-4f)
    }

    @Test
    fun `balanceGainDb clamps to symmetric minus 24 to plus 24`() {
        // -16 - (-100) = +84 → 夹到 +24
        assertEquals(24f, VolumeBalance.balanceGainDb(-100f, -16, 24), 1e-4f)
        // -16 - 100 = -116 → 夹到 -24
        assertEquals(-24f, VolumeBalance.balanceGainDb(100f, -16, 24), 1e-4f)
        // 恰好边界
        assertEquals(24f, VolumeBalance.balanceGainDb(-40f, -16, 24), 1e-4f)
        assertEquals(-24f, VolumeBalance.balanceGainDb(8f, -16, 24), 1e-4f)
    }

    @Test
    fun `balanceGainDb clamps target lufs before computing gain`() {
        // target 0 → 夹到 -12；-12 - (-30) = +18
        assertEquals(18f, VolumeBalance.balanceGainDb(-30f, 0, 24), 1e-4f)
        // target -100 → 夹到 -23；-23 - (-10) = -13
        assertEquals(-13f, VolumeBalance.balanceGainDb(-10f, -100, 24), 1e-4f)
    }

    @Test
    fun `balanceGainDb returns zero for non-finite input`() {
        assertEquals(0f, VolumeBalance.balanceGainDb(Float.NaN, -16, 24), 0f)
        assertEquals(0f, VolumeBalance.balanceGainDb(Float.POSITIVE_INFINITY, -16, 24), 0f)
        assertEquals(0f, VolumeBalance.balanceGainDb(Float.NEGATIVE_INFINITY, -16, 24), 0f)
    }

    @Test
    fun `balanceGainDb is not truncated by peak estimate`() {
        // 峰值数据不参与增益计算（Q3：必到目标值；削波交给末端限幅器）
        val gain = VolumeBalance.balanceGainDb(-30f, -16, 24)
        assertEquals(14f, gain, 1e-4f)
        // 同样输入下有峰值时 estLimitDb > 0，但增益仍为 +14（不被截断）
        assertTrue(VolumeBalance.estLimitDb(0f, gain) > 0f)
        assertEquals(gain, VolumeBalance.balanceGainDb(-30f, -16, 24), 0f)
    }

    // ── linearFromDb ────────────────────────────────────────────────────────

    @Test
    fun `linearFromDb anchor values within precision`() {
        assertEquals(0.06310f, VolumeBalance.linearFromDb(-24f), 1e-4f)
        assertEquals(15.8489f, VolumeBalance.linearFromDb(24f), 1e-4f)
        assertEquals(1f, VolumeBalance.linearFromDb(0f), 0f)
        assertEquals(0.5011872f, VolumeBalance.linearFromDb(-6f), 1e-4f)
        assertEquals(1.9952623f, VolumeBalance.linearFromDb(6f), 1e-4f)
        assertEquals(3.9810717f, VolumeBalance.linearFromDb(12f), 1e-4f)
        assertEquals(0.1f, VolumeBalance.linearFromDb(-20f), 1e-4f)
        assertEquals(10f, VolumeBalance.linearFromDb(20f), 1e-4f)
    }

    @Test
    fun `linearFromDb falls back to unity for invalid input`() {
        assertEquals(1f, VolumeBalance.linearFromDb(Float.NaN), 0f)
        assertEquals(1f, VolumeBalance.linearFromDb(Float.POSITIVE_INFINITY), 0f)
        assertEquals(1f, VolumeBalance.linearFromDb(Float.NEGATIVE_INFINITY), 0f)
        assertEquals(1f, VolumeBalance.linearFromDb(25f), 0f)
        assertEquals(1f, VolumeBalance.linearFromDb(-25f), 0f)
        assertEquals(1f, VolumeBalance.linearFromDb(24.01f), 0f)
        assertEquals(1f, VolumeBalance.linearFromDb(-24.01f), 0f)
    }

    // ── estLimitDb ──────────────────────────────────────────────────────────

    @Test
    fun `estLimitDb estimates limiter depth from sample peak`() {
        assertEquals(3.5f, VolumeBalance.estLimitDb(-0.5f, 3f), 1e-4f)
        assertEquals(0f, VolumeBalance.estLimitDb(null, 3f), 0f)
        // peak -1 + gain 0 = -1 → 距 -1 ceiling 恰好 0
        assertEquals(0f, VolumeBalance.estLimitDb(-1f, 0f), 0f)
        // peak 0 + gain 0 - (-1) = 1
        assertEquals(1f, VolumeBalance.estLimitDb(0f, 0f), 1e-4f)
        // 未过限为 0，不出现负值
        assertEquals(0f, VolumeBalance.estLimitDb(-5f, 3f), 0f)
        assertEquals(5f, VolumeBalance.estLimitDb(1f, 3f), 1e-4f)
    }

    @Test
    fun `estLimitDb returns zero for non-finite input`() {
        assertEquals(0f, VolumeBalance.estLimitDb(Float.NaN, 3f), 0f)
        assertEquals(0f, VolumeBalance.estLimitDb(Float.POSITIVE_INFINITY, 3f), 0f)
        assertEquals(0f, VolumeBalance.estLimitDb(0f, Float.NaN), 0f)
        assertEquals(0f, VolumeBalance.estLimitDb(0f, Float.NEGATIVE_INFINITY), 0f)
    }

    // ── linearFor ───────────────────────────────────────────────────────────

    @Test
    fun `linearFor returns unity when loudness is missing`() {
        assertEquals(1f, VolumeBalance.linearFor(null, -16), 0f)
        assertEquals(1f, VolumeBalance.linearFor(null, -16, 6), 0f)
    }

    @Test
    fun `linearFor combines balanceGainDb and linearFromDb`() {
        // -30 LUFS → 目标 -16 +14 dB ⇒ 10^(14/20) ≈ 5.01187
        assertEquals(5.0118723f, VolumeBalance.linearFor(-30f, -16, 24), 1e-4f)
        // maxBoost 6 ⇒ +6 dB ⇒ 1.99526
        assertEquals(1.9952623f, VolumeBalance.linearFor(-30f, -16, 6), 1e-4f)
        // 大声曲 -2 LUFS → 目标 -16 -14 dB ⇒ 0.19953
        assertEquals(0.1995262f, VolumeBalance.linearFor(-2f, -16, 24), 1e-4f)
        // 恰好命中目标 ⇒ 0 dB ⇒ 1.0
        assertEquals(1f, VolumeBalance.linearFor(-16f, -16, 24), 1e-4f)
        // 非有限响度 ⇒ 中性 1.0
        assertEquals(1f, VolumeBalance.linearFor(Float.NaN, -16, 24), 0f)
    }

    // ── Q1 等价性：旧「响度归一」标签 -6 dB ⇔ 目标 -18 LUFS 下 -6 dB ────────

    @Test
    fun `replay gain tag at -6 dB equals volume balance -6 dB at target -18`() {
        val trackLufs = VolumeBalance.trackLufsFromReplayGainDb(-6f)!!
        assertEquals(-12f, trackLufs, 1e-4f)
        assertEquals(-6f, VolumeBalance.balanceGainDb(trackLufs, -18), 1e-4f)
        // 旧响度归一 10^(-6/20) = 0.50118723
        assertEquals(0.5011872f, VolumeBalance.linearFor(trackLufs, -18, 24), 1e-4f)
    }
}
