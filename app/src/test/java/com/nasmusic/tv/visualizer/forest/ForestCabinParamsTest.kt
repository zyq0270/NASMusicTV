package com.nasmusic.tv.visualizer.forest

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.sqrt

/** 附录 B 常量逐值与原型一致（方案 R1 数值层）。 */
class ForestCabinParamsTest {

    @Test
    fun `相机常量逐值照抄原型`() {
        assertEquals(36f, ForestCabinParams.FOV, 0f)
        assertEquals(0.1f, ForestCabinParams.NEAR, 0f)
        assertEquals(360f, ForestCabinParams.FAR, 0f)
        assertEquals(0.08f, ForestCabinParams.TARGET.x, 1e-6f)
        assertEquals(1.49f, ForestCabinParams.TARGET.y, 1e-6f)
        assertEquals(0.10f, ForestCabinParams.TARGET.z, 1e-6f)
        assertEquals(31.15f, ForestCabinParams.DISTANCE, 1e-6f)
        assertEquals(0.86f, ForestCabinParams.AZIMUTH, 1e-6f)
        assertEquals(0.47f, ForestCabinParams.ELEVATION, 1e-6f)
        assertEquals(8f, ForestCabinParams.MIN_DISTANCE, 0f)
        assertEquals(55f, ForestCabinParams.MAX_DISTANCE, 0f)
        assertEquals(0.14f, ForestCabinParams.MIN_POLAR, 0f)
        assertEquals(1.53f, ForestCabinParams.MAX_POLAR, 0f)
    }

    @Test
    fun `竖屏适配表逐值一致`() {
        val p = ForestCabinParams.PORTRAIT_PRESETS
        assertEquals(3, p.size)
        assertEquals(0.75f, p[0].maxAspect, 0f); assertEquals(54f, p[0].fov, 0f); assertEquals(51f, p[0].distance, 0f); assertEquals(1.52f, p[0].targetY, 0f)
        assertEquals(1.05f, p[1].maxAspect, 0f); assertEquals(44f, p[1].fov, 0f); assertEquals(38.7f, p[1].distance, 0f); assertEquals(1.55f, p[1].targetY, 0f)
        assertEquals(1.32f, p[2].maxAspect, 0f); assertEquals(39f, p[2].fov, 0f); assertEquals(34.4f, p[2].distance, 0f); assertEquals(1.52f, p[2].targetY, 0f)
    }

    @Test
    fun `灯光常量逐值一致`() {
        assertEquals(3.15f, ForestCabinParams.SUN_INTENSITY, 0f)
        assertEquals(0xffe0a8, rgb(ForestCabinParams.SUN_COLOR))
        assertEquals(0.82f, ForestCabinParams.HEMI_INTENSITY, 0f)
        assertEquals(0xdff3ff, rgb(ForestCabinParams.HEMI_SKY))
        assertEquals(0x6b785c, rgb(ForestCabinParams.HEMI_GROUND))
        assertEquals(0.38f, ForestCabinParams.FILL1_INTENSITY, 0f)
        assertEquals(0.2f, ForestCabinParams.FILL2_INTENSITY, 0f)
        assertEquals(3.0f, ForestCabinParams.LAMP_INTENSITY, 0f)
        assertEquals(3.6f, ForestCabinParams.LAMP_DISTANCE, 0f)
        assertEquals(2f, ForestCabinParams.LAMP_DECAY, 0f)
        assertEquals(3.6f, ForestCabinParams.CABIN_LANTERN_INTENSITY, 0f)
        assertEquals(3.0f, ForestCabinParams.CABIN_WINDOW_INTENSITY, 0f)
        assertEquals(8.5f, ForestCabinParams.CABIN_DOOR_INTENSITY, 0f)
        // 太阳方向 = normalize(12,15,9)
        val len = sqrt((12f * 12f + 15f * 15f + 9f * 9f).toDouble()).toFloat()
        assertEquals(12f / len, ForestCabinParams.SUN_DIR.x, 1e-6f)
        assertEquals(15f / len, ForestCabinParams.SUN_DIR.y, 1e-6f)
        assertEquals(9f / len, ForestCabinParams.SUN_DIR.z, 1e-6f)
        assertEquals(-13.2f, ForestCabinParams.SHADOW_ORTHO_LEFT, 0f)
        assertEquals(13.2f, ForestCabinParams.SHADOW_ORTHO_RIGHT, 0f)
        assertEquals(14.6f, ForestCabinParams.SHADOW_ORTHO_TOP, 0f)
        assertEquals(-12.5f, ForestCabinParams.SHADOW_ORTHO_BOTTOM, 0f)
        assertEquals(-3.5e-4f, ForestCabinParams.SHADOW_BIAS, 1e-9f)
        assertEquals(0.038f, ForestCabinParams.SHADOW_NORMAL_BIAS, 0f)
        assertEquals(2.5f, ForestCabinParams.SHADOW_RADIUS, 0f)
    }

    @Test
    fun `水面常量逐值一致`() {
        assertEquals(0.95f, ForestCabinParams.CREEK_WAVE, 0f)
        assertEquals(0.42f, ForestCabinParams.POND_WAVE, 0f)
        assertEquals(0.82f, ForestCabinParams.CREEK_OPACITY, 0f)
        assertEquals(0.85f, ForestCabinParams.POND_OPACITY, 0f)
        assertEquals(0x0d5260, rgb(ForestCabinParams.CREEK_DEEP))
        assertEquals(0x2fa8a3, rgb(ForestCabinParams.CREEK_SHALLOW))
        assertEquals(0x0f5a66, rgb(ForestCabinParams.POND_DEEP))
        assertEquals(0x37b2a9, rgb(ForestCabinParams.POND_SHALLOW))
        assertEquals(0xddfff5, rgb(ForestCabinParams.WATER_FOAM))
        assertEquals(0xb8e5dc, rgb(ForestCabinParams.WATER_SKY_LOW))
        assertEquals(0x4b9bc6, rgb(ForestCabinParams.WATER_SKY_HIGH))
        assertEquals(220, ForestCabinParams.CREEK_COLS)
        assertEquals(10, ForestCabinParams.CREEK_ROWS)
        assertEquals(112, ForestCabinParams.POND_COLS)
        assertEquals(28, ForestCabinParams.POND_ROWS)
    }

    @Test
    fun `木屋与材质常量逐值一致`() {
        assertEquals(-0.75f, ForestCabinParams.CABIN_X, 0f)
        assertEquals(-1.55f, ForestCabinParams.CABIN_Z, 0f)
        assertEquals(0.22f, ForestCabinParams.CABIN_ROT, 0f)
        assertEquals(3.2f, ForestCabinParams.CABIN_W, 0f)
        assertEquals(2.6f, ForestCabinParams.CABIN_D, 0f)
        assertEquals(0.42f, ForestCabinParams.CABIN_FLOOR_Y, 0f)
        assertEquals(0.10f, ForestCabinParams.CABIN_SINK, 0f)
        assertEquals(-0.25f, ForestCabinParams.CABIN_DOOR_X, 0f)
        assertEquals(0.78f, ForestCabinParams.CABIN_DOOR_W, 0f)
        assertEquals(2.22f, ForestCabinParams.CABIN_DOOR_TOP, 0f)
        assertEquals(1.34f, ForestCabinParams.CABIN_WINDOW_SILL, 0f)
        assertEquals(2.09f, ForestCabinParams.CABIN_WINDOW_TOP, 0f)
        assertEquals(2.62f, ForestCabinParams.WHEEL_LOCAL_X, 0f)
        assertEquals(0.85f, ForestCabinParams.WHEEL_LOCAL_Z, 0f)
        assertEquals(0.94f, ForestCabinParams.WHEEL_RADIUS, 0f)
        assertEquals(0.13f, ForestCabinParams.WHEEL_DIP, 0f)
        assertEquals(2.15f, ForestCabinParams.EMISSIVE_WINDOW, 0f)
        assertEquals(1.9f, ForestCabinParams.EMISSIVE_INTERIOR, 0f)
        assertEquals(2.9f, ForestCabinParams.EMISSIVE_LANTERN, 0f)
        assertEquals(0xa36d43, rgb(ForestCabinParams.LOG_BASE))
        assertEquals(0x603a23, rgb(ForestCabinParams.LOG_DARK))
        assertEquals(0xc8925d, rgb(ForestCabinParams.LOG_LIGHT))
        assertEquals(0x4b2e21, rgb(ForestCabinParams.WALNUT))
        assertEquals(0xfaf0e6, rgb(ForestCabinParams.BIRCH))
        assertEquals(0xead8b4, rgb(ForestCabinParams.PLASTER))
        assertEquals(0x2b4652, rgb(ForestCabinParams.SLATE))
        assertEquals(0xd8ad64, rgb(ForestCabinParams.BRASS))
        assertEquals(0x8f6c3a, rgb(ForestCabinParams.BRASS_DARK))
        assertEquals(0x2d5e60, rgb(ForestCabinParams.TEAL_PAINT))
        assertEquals(0xb3533f, rgb(ForestCabinParams.CORAL_PAINT))
        assertEquals(0xbd6b48, rgb(ForestCabinParams.CLAY))
    }

    @Test
    fun `场景与大气常量逐值一致`() {
        assertEquals(10.82f, ForestCabinParams.PLINTH_RADIUS, 0f)
        assertEquals(9.82f, ForestCabinParams.TERRAIN_RADIUS, 0f)
        assertEquals(-2.75f, ForestCabinParams.POND_CX, 0f)
        assertEquals(4.95f, ForestCabinParams.POND_CZ, 0f)
        assertEquals(2.55f, ForestCabinParams.POND_RX, 0f)
        assertEquals(1.62f, ForestCabinParams.POND_RZ, 0f)
        assertEquals(-0.12f, ForestCabinParams.POND_ROT, 0f)
        assertEquals(0.56f, ForestCabinParams.POND_Y, 0f)
        assertEquals(5.62f, ForestCabinParams.CREEK_PATH.first()[0], 0f)
        assertEquals(-3.68f, ForestCabinParams.CREEK_PATH.first()[1], 0f)
        assertEquals(-1.13f, ForestCabinParams.CREEK_PATH.last()[0], 0f)
        assertEquals(4.08f, ForestCabinParams.CREEK_PATH.last()[1], 0f)
        assertEquals(10, ForestCabinParams.CREEK_PATH.size)
        assertEquals(10, ForestCabinParams.TREES.size)
        assertEquals(6, ForestCabinParams.TREES.count { it.type == "pine" })
        assertEquals(3, ForestCabinParams.TREES.count { it.type == "birch" })
        assertEquals(1, ForestCabinParams.TREES.count { it.type == "fir" })
        assertEquals(2300, ForestCabinParams.GRASS_COUNT)
        assertEquals(48, ForestCabinParams.FLOWER_CLUSTER_MAX)
        assertEquals(12, ForestCabinParams.LILY_PAD_COUNT)
        assertEquals(18, ForestCabinParams.SMOKE_SPRITES)
        assertEquals(150, ForestCabinParams.POLLEN_POINTS)
        assertEquals(0.96f, ForestCabinParams.EXPOSURE, 0f)
        assertEquals(0.0042f, ForestCabinParams.FOG_DENSITY, 0f)
        assertEquals(0xc9dee1, rgb(ForestCabinParams.FOG_COLOR))
        assertEquals(0xa7cedc, rgb(ForestCabinParams.BACKGROUND))
        assertEquals(8.4f, ForestCabinParams.DEFAULT_TIME, 0f)
    }

    private fun rgb(c: ForestCabinParams.Rgb): Int {
        val r = Math.round(c.r * 255f)
        val g = Math.round(c.g * 255f)
        val b = Math.round(c.b * 255f)
        return (r shl 16) or (g shl 8) or b
    }
}
