package com.nasmusic.tv.visualizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * E56 R1 卷轴转向门禁。
 *
 * 复刻 `docs/archive/cassette-tape.html` 的冻结 1/4 圈验证法：读接缝线角度而非肉眼。
 * 播放 = 逆时针 ⇒ 12 点 → 9 点；REW = 顺时针 ⇒ 12 点 → 3 点。
 */
class CassetteReelDirectionTest {

    /** 把角度还原成单位向量，用象限断言（避开浮点精确比较）。 */
    private fun direction(deg: Float): Pair<Float, Float> {
        val rad = Math.toRadians(deg.toDouble())
        return cos(rad).toFloat() to sin(rad).toFloat()
    }

    private fun assertDirection(deg: Float, x: Float, y: Float, label: String) {
        val (ux, uy) = direction(deg)
        assertTrue("$label：x=$ux 应约等于 $x", abs(ux - x) < 1e-4f)
        assertTrue("$label：y=$uy 应约等于 $y", abs(uy - y) < 1e-4f)
    }

    @Test
    fun `初始接缝线在 12 点方向`() {
        assertEquals(-90f, CassetteReelGeometry.seamAngleDeg(0f), 1e-4f)
        assertDirection(CassetteReelGeometry.seamAngleDeg(0f), 0f, -1f, "初始")
    }

    @Test
    fun `播放走四分之一圈 12 点必须到 9 点 逆时针`() {
        val a = CassetteReelGeometry.seamAngleDeg(0.25f, reversed = false)
        assertEquals(-180f, a, 1e-4f)
        assertDirection(a, -1f, 0f, "播放 1/4 圈")
    }

    @Test
    fun `倒带走四分之一圈 12 点必须到 3 点 顺时针`() {
        val a = CassetteReelGeometry.seamAngleDeg(0.25f, reversed = true)
        assertEquals(0f, a, 1e-4f)
        assertDirection(a, 1f, 0f, "倒带 1/4 圈")
    }

    @Test
    fun `整圈回归与多圈相位正确规范化`() {
        assertEquals(-90f, CassetteReelGeometry.seamAngleDeg(1f), 1e-4f)
        assertEquals(-180f, CassetteReelGeometry.seamAngleDeg(2.25f), 1e-4f)
        assertEquals(0f, CassetteReelGeometry.seamAngleDeg(1.25f, true), 1e-4f)
    }

    @Test
    fun `线速度恒定 满带左轮慢于空带右轮 快进更快`() {
        assertTrue(CassetteReelGeometry.LEFT_PERIOD_MS > CassetteReelGeometry.RIGHT_PERIOD_MS)
        assertTrue(CassetteReelGeometry.LEFT_PERIOD_FAST_MS < CassetteReelGeometry.LEFT_PERIOD_MS)
        assertTrue(CassetteReelGeometry.RIGHT_PERIOD_FAST_MS < CassetteReelGeometry.RIGHT_PERIOD_MS)
        assertEquals(0f, CassetteReelGeometry.phase(0L, 0L), 1e-6f)
        assertEquals(0.5f, CassetteReelGeometry.phase(500L, 1000L), 1e-6f)
    }
}
