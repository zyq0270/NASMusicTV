package com.nasmusic.tv.visualizer.lighthouse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 海面投影网格：`divisor = 1` 必须是原型的 448×336；抽稀网格必须是原型顶点的**精确子集**。
 */
class LighthouseSeaGeometryTest {

    private val tanY = 0.36397f
    private val pitch = Math.atan((tanY / 3.0f).toDouble())
    private val sinP = Math.sin(pitch).toFloat()
    private val cosP = Math.cos(pitch).toFloat()

    private fun build(divisor: Int, aspect: Float = 16f / 9f): LighthouseSeaGeometry =
        LighthouseSeaGeometry(
            fwd = floatArrayOf(0f, -sinP, -cosP),
            right = floatArrayOf(1f, 0f, 0f),
            up = floatArrayOf(0f, cosP, -sinP),
            tanX = tanY * aspect,
            tanY = tanY,
            camY = 30f,
            horizonNdc = 1f / 3f,
            divisor = divisor,
        ).build()

    @Test
    fun `divisor 1 is the prototype grid`() {
        val g = build(1)
        assertEquals(448, g.columnCount)
        assertEquals(336, g.rowCount)
        assertEquals(LighthouseSeaGeometry.VERTEX_COUNT, g.spacing.size)
        assertEquals(LighthouseSeaGeometry.VERTEX_COUNT * 3, g.positions.size)
        assertEquals(LighthouseSeaGeometry.INDEX_COUNT, g.indices.size)
        assertEquals(150_528, g.spacing.size)
        assertEquals(898_470, g.indices.size)
    }

    @Test
    fun `grid sizes for the decimation factors`() {
        assertEquals(224 to 168, LighthouseSeaGeometry.colsFor(2) to LighthouseSeaGeometry.rowsFor(2))
        assertEquals(112 to 84, LighthouseSeaGeometry.colsFor(4) to LighthouseSeaGeometry.rowsFor(4))
        assertEquals(448 to 336, LighthouseSeaGeometry.colsFor(0) to LighthouseSeaGeometry.rowsFor(0))
    }

    @Test
    fun `decimated vertices are an exact subset of the prototype vertices`() {
        val base = build(1)
        for (d in intArrayOf(2, 4)) {
            val g = build(d)
            assertEquals(LighthouseSeaGeometry.colsFor(d), g.columnCount)
            assertEquals(LighthouseSeaGeometry.rowsFor(d), g.rowCount)
            assertEquals((g.columnCount - 1) * (g.rowCount - 1) * 6, g.indices.size)
            for (r in 0 until g.rowCount) {
                val row = r * (LighthouseSeaGeometry.ROWS - 1) / (g.rowCount - 1)
                for (c in 0 until g.columnCount) {
                    val col = c * (LighthouseSeaGeometry.COLS - 1) / (g.columnCount - 1)
                    val src = row * LighthouseSeaGeometry.COLS + col
                    val dst = r * g.columnCount + c
                    assertEquals("d=$d ($r,$c)→($row,$col) x", base.positions[src * 3], g.positions[dst * 3], 0f)
                    assertEquals("d=$d y", base.positions[src * 3 + 1], g.positions[dst * 3 + 1], 0f)
                    assertEquals("d=$d z", base.positions[src * 3 + 2], g.positions[dst * 3 + 2], 0f)
                }
            }
        }
    }

    @Test
    fun `horizon row and both side columns are preserved`() {
        val base = build(1)
        val g = build(4)
        val lastRow = (g.rowCount - 1) * g.columnCount
        val baseLastRow = (LighthouseSeaGeometry.ROWS - 1) * LighthouseSeaGeometry.COLS
        // 上沿（地平线）：首列与末列
        assertEquals(base.positions[baseLastRow * 3], g.positions[lastRow * 3], 0f)
        assertEquals(base.positions[(baseLastRow + 447) * 3 + 2], g.positions[(lastRow + 111) * 3 + 2], 0f)
        // 下沿：首列
        assertEquals(base.positions[2], g.positions[2], 0f)
    }

    @Test
    fun `spacing grows with decimation so the shader fades short waves`() {
        val base = build(1)
        val g = build(4)
        // 取抽稀网格中部一个顶点，与它在原型网格里的同一顶点比
        val r = 42
        val c = 56
        val row = r * (LighthouseSeaGeometry.ROWS - 1) / (g.rowCount - 1)
        val col = c * (LighthouseSeaGeometry.COLS - 1) / (g.columnCount - 1)
        val coarse = g.spacing[r * g.columnCount + c]
        val fine = base.spacing[row * LighthouseSeaGeometry.COLS + col]
        assertTrue("coarse=$coarse fine=$fine", coarse > fine * 3.0f)
        assertTrue(g.spacing.all { it > 0f && !it.isNaN() })
    }

    @Test
    fun `indices stay in range`() {
        for (d in intArrayOf(1, 2, 4)) {
            val g = build(d)
            val n = g.spacing.size
            assertTrue(g.indices.all { it in 0 until n })
        }
    }
}
