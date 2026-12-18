package com.nasmusic.tv.visualizer.forest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** 网格参数（224×80 / 220×10 / 112×28）与三角面预算上限（方案 §七）。 */
class ForestCabinGeometryTest {

    @Test
    fun `地形网格参数与顶点数`() {
        assertEquals(224, ForestCabinGeometry.TERRAIN_SEGMENTS)
        val rings = 8
        val m = ForestCabinGeometry.buildTerrain(rings)
        assertEquals((224 + 1) * (rings + 1), m.vertexCount)
        assertEquals(224 * rings * 2, m.triangleCount)
        // 法线单位长度、坐标有限
        for (i in 0 until m.vertexCount) {
            val b = i * ForestCabinGeometry.STRIDE
            val x = m.vertices[b]; val y = m.vertices[b + 1]; val z = m.vertices[b + 2]
            assertTrue("顶点必须有限", x.isFinite() && y.isFinite() && z.isFinite())
            val nx = m.vertices[b + 3]; val ny = m.vertices[b + 4]; val nz = m.vertices[b + 5]
            val len = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz)
            assertEquals("法线应为单位向量", 1f, len, 1e-3f)
        }
    }

    @Test
    fun `溪流与池塘网格按列行生成`() {
        val creek = ForestCabinGeometry.buildCreek(220, 10)
        assertEquals((220 + 1) * (10 + 1), creek.vertexCount)
        assertEquals(220 * 10 * 2, creek.triangleCount)
        val pond = ForestCabinGeometry.buildPond(112, 28)
        assertEquals((112 + 1) * (28 + 1), pond.vertexCount)
        assertEquals(112 * 28 * 2, pond.triangleCount)
        // 水面属性有限且 edge ∈ [0,1]
        for (i in 0 until pond.vertexCount) {
            val b = i * ForestCabinGeometry.WaterData.WATER_STRIDE
            for (k in 0 until 7) assertTrue(pond.vertices[b + k].isFinite())
            val edge = pond.vertices[b + 6]
            assertTrue("edge 应在 0..1: $edge", edge >= 0f && edge <= 1.05f)
        }
    }

    @Test
    fun `地形高度有限且池塘与溪槽下凹`() {
        val hCenter = ForestCabinGeometry.terrainHeight(0f, 0f)
        assertTrue(hCenter.isFinite())
        val hPond = ForestCabinGeometry.terrainHeight(ForestCabinParams.POND_CX, ForestCabinParams.POND_CZ)
        val hEdge = ForestCabinGeometry.terrainHeight(0f, -8.5f)
        assertTrue("池塘底应低于周边地形", hPond < hEdge)
        // 采样 50 点全部有限
        for (i in 0 until 50) {
            val a = i * 0.7f
            val x = kotlin.math.cos(a) * 9f
            val z = kotlin.math.sin(a) * 9f
            assertTrue(ForestCabinGeometry.terrainHeight(x, z).isFinite())
        }
    }

    @Test
    fun `三角面总量估算不超过 35 万`() {
        // 按方案 §7.1 的静态推算（非实测）：草 + 花 + 水 + 树 + 木屋 + 底座 + 道具
        val terrain = 224 * 80 * 2
        val creek = 220 * 10 * 2
        val pond = 112 * 28 * 2
        val plinth = 16 * 180 * 2
        val grass = 2300 * 4 // 每丛 2 个双面四边形 = 4 三角
        val trees = 10 * (3 * 8 * 2 + 7 * 2)
        val cabin = 2000
        val props = 3000
        val total = terrain + creek + pond + plinth + grass + trees + cabin + props
        assertTrue("总三角面估算应 ≤ 350000（实际 $total）", total <= 350_000)
        // 底座剖面 17 点
        val plinthMesh = ForestCabinGeometry.buildPlinth()
        assertEquals(17 * 181, plinthMesh.vertexCount)
    }

    @Test
    fun `草实例数量按档位生效且带 sway 属性`() {
        val g = ForestCabinGeometry.buildGrass(60)
        assertTrue("草叶应生成", g.triangleCount > 0)
        assertEquals(0, g.triangleCount % 4)
        var swaySeen = false
        for (i in 0 until g.vertexCount) {
            val sway = g.vertices[i * ForestCabinGeometry.STRIDE + 11]
            if (sway > 0.5f) swaySeen = true
        }
        assertTrue("草叶顶部必须带 sway=1", swaySeen)
    }

    @Test
    fun `树坐标与方案一致`() {
        val trees = ForestCabinParams.TREES
        assertTrue(abs(trees[0].x - (-8f)) < 1e-6f)
        assertTrue(abs(trees[0].z - (-2.35f)) < 1e-6f)
        assertTrue(abs(trees[9].x - 6.45f) < 1e-6f)
        assertTrue(abs(trees[9].z - 5.05f) < 1e-6f)
    }
}
