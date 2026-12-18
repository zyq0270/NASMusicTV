package com.nasmusic.tv.visualizer.forest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * E59 烘焙门禁：18 类贴图（22 张源图）的尺寸 / 档位缩放 / mulberry32 golden 序列 / 释放。
 *
 * Robolectric 下 `Canvas` 绘制为影子实现（不真正光栅化），只验证尺寸与生命周期。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [22])
class ForestCabinBakesTest {

    @Test
    fun `mulberry32 golden 序列逐位一致`() {
        val g101 = ForestCabinBakes.goldenSequence(101, 4)
        assertEquals(0.1356478596571833, g101[0], 0.0)
        assertEquals(0.764801949961111, g101[1], 0.0)
        assertEquals(0.5406083094421774, g101[2], 0.0)
        assertEquals(0.6430164149496704, g101[3], 0.0)
        val g4242 = ForestCabinBakes.goldenSequence(4242, 3)
        assertEquals(0.5467061335220933, g4242[0], 0.0)
        assertEquals(0.27860878920182586, g4242[1], 0.0)
        assertEquals(0.9312369171530008, g4242[2], 0.0)
        // 同 seed 可复现
        assertEquals(g101[0], ForestCabinBakes.goldenSequence(101, 1)[0], 0.0)
        // 不同 seed 必须不同
        assertTrue(ForestCabinBakes.goldenSequence(101, 1)[0] != ForestCabinBakes.goldenSequence(102, 1)[0])
    }

    @Test
    fun `SPECS 覆盖全部贴图类且 HIGH 尺寸照方案`() {
        val byName = ForestCabinBakes.SPECS.associateBy { it.name }
        assertEquals(22, ForestCabinBakes.SPECS.size)
        val required = listOf(
            "wood_log", "wood_warm", "wood_light", "wood_beam", "wood_walnut", "wood_cut",
            "bark", "birch_bark", "plaster", "stone", "window_glow", "interior_glow",
            "glow", "smoke", "foam", "mushroom", "lily_pad", "pine_sprig", "birch_leaf", "fern",
            "ground", "sky_equirect",
        )
        for (n in required) assertNotNull("缺少贴图 $n", byName[n])
        assertEquals(1536 to 1536, byName.getValue("ground").let { it.w to it.h })
        assertEquals(1024 to 512, byName.getValue("sky_equirect").let { it.w to it.h })
        assertEquals(1024 to 256, byName.getValue("wood_walnut").let { it.w to it.h })
        assertEquals(512 to 256, byName.getValue("wood_log").let { it.w to it.h })
        assertEquals(128 to 512, byName.getValue("fern").let { it.w to it.h })
    }

    @Test
    fun `贴图档缩放 HIGH 原尺寸 MED 减半 LOW 约三分之一`() {
        val ground = ForestCabinBakes.SPECS.first { it.name == "ground" }
        assertEquals(1536 to 1536, ForestCabinBakes.scaledSpec(ground, ForestCabinQuality.TexTier.HIGH))
        assertEquals(768 to 768, ForestCabinBakes.scaledSpec(ground, ForestCabinQuality.TexTier.MED))
        assertEquals(512 to 512, ForestCabinBakes.scaledSpec(ground, ForestCabinQuality.TexTier.LOW))
        val wood = ForestCabinBakes.SPECS.first { it.name == "wood_log" }
        assertEquals(512 to 256, ForestCabinBakes.scaledSpec(wood, ForestCabinQuality.TexTier.HIGH))
        assertEquals(256 to 128, ForestCabinBakes.scaledSpec(wood, ForestCabinQuality.TexTier.MED))
    }

    @Test
    fun `bake 产出全部位图且尺寸符合档位 释放后可回收`() {
        val tier = ForestCabinQuality.TexTier.LOW
        val result = ForestCabinBakes.bake(tier)
        assertFalse(result.isRecycled())
        assertEquals(ForestCabinBakes.SPECS.size, result.bitmaps.size)
        for (spec in ForestCabinBakes.SPECS) {
            val bmp = result.bitmaps[spec.name]
            assertNotNull("bake 缺少 ${spec.name}", bmp)
            val (ew, eh) = ForestCabinBakes.scaledSpec(spec, tier)
            assertEquals("${spec.name} 宽", ew, bmp!!.width)
            assertEquals("${spec.name} 高", eh, bmp.height)
            assertEquals(ew to eh, result.sizeOf(spec.name))
        }
        result.recycle()
        assertTrue(result.isRecycled())
        for (bmp in result.bitmaps.values) assertTrue(bmp.isRecycled)
        // 幂等
        result.recycle()
        assertTrue(result.isRecycled())
    }
}
