package com.nasmusic.tv.visualizer.forest

import kotlin.math.sqrt

/**
 * E59「林溪木屋」的原型常量表（方案 `docs/森林溪畔小木屋-频谱效果开发方案.md` 附录 B）。
 *
 * 所有数值逐项照抄原型（three.js 微缩立体模型），单测 [ForestCabinParamsTest] 逐值对拍。
 * ⛔ 不要「顺手规整」任何系数：它们是画面构图与配色一致性的唯一依据。
 */
internal object ForestCabinParams {

    /** 三维向量（纯数据，避免在纯 Kotlin 单测里依赖 Android / Compose 类型）。 */
    data class V3(val x: Float, val y: Float, val z: Float) {
        fun normalized(): V3 {
            val len = sqrt(x * x + y * y + z * z)
            return if (len < 1e-6f) V3(0f, 1f, 0f) else V3(x / len, y / len, z / len)
        }

        fun times(s: Float): V3 = V3(x * s, y * s, z * s)

        fun plus(o: V3): V3 = V3(x + o.x, y + o.y, z + o.z)
    }

    /** 颜色（sRGB 书写，上传前转线性）。 */
    data class Rgb(val r: Float, val g: Float, val b: Float) {
        /** sRGB → 线性（three.js ColorManagement 的等价处理；uniform / 点光必须先转）。 */
        fun linear(): Rgb {
            fun c(v: Float): Float = if (v <= 0.04045f) v / 12.92f else Math.pow(((v + 0.055) / 1.055).toDouble(), 2.2).toFloat()
            return Rgb(c(r), c(g), c(b))
        }

        /** 十六进制 sRGB（0xRRGGBB）→ 归一化 sRGB 分量。 */
        companion object {
            fun hex(v: Int): Rgb = Rgb(
                ((v shr 16) and 0xFF) / 255f,
                ((v shr 8) and 0xFF) / 255f,
                (v and 0xFF) / 255f,
            )
        }
    }

    // ── B1 相机 ────────────────────────────────────────────────────────────

    const val FOV = 36f
    const val NEAR = 0.1f
    const val FAR = 360f
    val TARGET = V3(0.08f, 1.49f, 0.1f)
    const val DISTANCE = 31.15f
    const val AZIMUTH = 0.86f
    const val ELEVATION = 0.47f
    const val MIN_DISTANCE = 8f
    const val MAX_DISTANCE = 55f
    const val MIN_POLAR = 0.14f
    const val MAX_POLAR = 1.53f

    /** 竖屏 / 窄画幅适配（原型 `j1()`）：`aspect < threshold` ⇒ fov / 距离 / 目标 y。 */
    data class AspectPreset(val maxAspect: Float, val fov: Float, val distance: Float, val targetY: Float)

    val PORTRAIT_PRESETS = listOf(
        AspectPreset(0.75f, 54f, 51f, 1.52f),
        AspectPreset(1.05f, 44f, 38.7f, 1.55f),
        AspectPreset(1.32f, 39f, 34.4f, 1.52f),
    )

    // ── 镜头极慢环绕（§3.2，唯一的非原型运动）─────────────────────────────

    const val DRIFT_AZIMUTH_AMP = 0.10f
    const val DRIFT_AZIMUTH_PERIOD = 90f
    const val DRIFT_ELEVATION_AMP = 0.015f
    const val DRIFT_ELEVATION_PERIOD = 67f
    const val DRIFT_DISTANCE_ENERGY = 0.02f

    // ── B2 灯光 ────────────────────────────────────────────────────────────

    val SUN_COLOR = Rgb.hex(0xffe0a8)
    const val SUN_INTENSITY = 3.15f
    val SUN_DIR = V3(12f, 15f, 9f).normalized()
    val SUN_POS = SUN_DIR.times(28f)
    val SUN_TARGET = V3(0f, 1.1f, 0f)
    const val SHADOW_ORTHO_LEFT = -13.2f
    const val SHADOW_ORTHO_RIGHT = 13.2f
    const val SHADOW_ORTHO_TOP = 14.6f
    const val SHADOW_ORTHO_BOTTOM = -12.5f
    const val SHADOW_NEAR = 2f
    const val SHADOW_FAR = 55f
    const val SHADOW_BIAS = -3.5e-4f
    const val SHADOW_NORMAL_BIAS = 0.038f
    const val SHADOW_RADIUS = 2.5f

    val HEMI_SKY = Rgb.hex(0xdff3ff)
    val HEMI_GROUND = Rgb.hex(0x6b785c)
    const val HEMI_INTENSITY = 0.82f

    val FILL1_COLOR = Rgb.hex(0xb9ddff)
    const val FILL1_INTENSITY = 0.38f
    val FILL1_POS = V3(-11f, 8f, -9f)

    val FILL2_COLOR = Rgb.hex(0xffe6c4)
    const val FILL2_INTENSITY = 0.2f
    val FILL2_POS = V3(-7f, 4f, 10f)

    val LAMP_COLOR = Rgb.hex(0xffc171)
    const val LAMP_INTENSITY = 3.0f
    const val LAMP_DISTANCE = 3.6f
    const val LAMP_DECAY = 2f

    val CABIN_LANTERN_COLOR = Rgb.hex(0xffbe6e)
    const val CABIN_LANTERN_INTENSITY = 3.6f
    val CABIN_WINDOW_COLOR = Rgb.hex(0xffc67e)
    const val CABIN_WINDOW_INTENSITY = 3.0f
    const val CABIN_WINDOW_FLICKER = 0.07f
    val CABIN_DOOR_COLOR = Rgb.hex(0xffb45f)
    const val CABIN_DOOR_INTENSITY = 8.5f
    const val CABIN_DOOR_FLICKER = 0.1f

    // ── B3 水面 ────────────────────────────────────────────────────────────

    const val CREEK_MODE = 0f
    const val POND_MODE = 1f
    const val CREEK_WAVE = 0.95f
    const val POND_WAVE = 0.42f
    const val CREEK_OPACITY = 0.82f
    const val POND_OPACITY = 0.85f
    val CREEK_DEEP = Rgb.hex(0x0d5260)
    val CREEK_SHALLOW = Rgb.hex(0x2fa8a3)
    val POND_DEEP = Rgb.hex(0x0f5a66)
    val POND_SHALLOW = Rgb.hex(0x37b2a9)
    val WATER_FOAM = Rgb.hex(0xddfff5)
    val WATER_SKY_LOW = Rgb.hex(0xb8e5dc)
    val WATER_SKY_HIGH = Rgb.hex(0x4b9bc6)
    val WATER_SUN_DIR = V3(0.55f, 0.74f, 0.38f).normalized()

    const val CREEK_COLS = 220
    const val CREEK_ROWS = 10
    const val POND_COLS = 112
    const val POND_ROWS = 28

    // ── B4 木屋 ────────────────────────────────────────────────────────────

    const val CABIN_X = -0.75f
    const val CABIN_Z = -1.55f
    const val CABIN_ROT = 0.22f
    const val CABIN_W = 3.2f
    const val CABIN_D = 2.6f
    const val CABIN_FLOOR_Y = 0.42f
    const val CABIN_SINK = 0.10f
    const val CABIN_FRONT_Z = 1.3f
    const val CABIN_DOOR_X = -0.25f
    const val CABIN_DOOR_W = 0.78f
    const val CABIN_DOOR_TOP = 2.22f
    const val CABIN_WINDOW_SILL = 1.34f
    const val CABIN_WINDOW_TOP = 2.09f
    const val WHEEL_LOCAL_X = 2.62f
    const val WHEEL_LOCAL_Z = 0.85f
    const val WHEEL_RADIUS = 0.94f
    const val WHEEL_DIP = 0.13f

    const val EMISSIVE_WINDOW = 2.15f
    const val EMISSIVE_INTERIOR = 1.9f
    const val EMISSIVE_LANTERN = 2.9f

    // ── B5 材质色 ──────────────────────────────────────────────────────────

    val LOG_BASE = Rgb.hex(0xa36d43)
    val LOG_DARK = Rgb.hex(0x603a23)
    val LOG_LIGHT = Rgb.hex(0xc8925d)
    val WALNUT = Rgb.hex(0x4b2e21)
    val BIRCH = Rgb.hex(0xfaf0e6)
    val PLASTER = Rgb.hex(0xead8b4)
    val SLATE = Rgb.hex(0x2b4652)
    val BRASS = Rgb.hex(0xd8ad64)
    val BRASS_DARK = Rgb.hex(0x8f6c3a)
    val TEAL_PAINT = Rgb.hex(0x2d5e60)
    val CORAL_PAINT = Rgb.hex(0xb3533f)
    val CLAY = Rgb.hex(0xbd6b48)

    // ── B6 场景常量 ────────────────────────────────────────────────────────

    const val PLINTH_RADIUS = 10.82f
    const val TERRAIN_RADIUS = 9.82f
    const val TERRAIN_BOTTOM = 0.06f
    const val UV_HALF = 10.6f

    // 池塘
    const val POND_CX = -2.75f
    const val POND_CZ = 4.95f
    const val POND_RX = 2.55f
    const val POND_RZ = 1.62f
    const val POND_ROT = -0.12f
    const val POND_Y = 0.56f

    /** 溪流路径（10 点 Catmull-Rom，从右上到左后汇入池塘）。 */
    val CREEK_PATH = arrayOf(
        floatArrayOf(5.62f, -3.68f),
        floatArrayOf(4.9f, -3.02f),
        floatArrayOf(3.72f, -2.25f),
        floatArrayOf(2.52f, -1.36f),
        floatArrayOf(2.03f, -0.1f),
        floatArrayOf(1.72f, 1.15f),
        floatArrayOf(1.34f, 2.36f),
        floatArrayOf(0.55f, 3.3f),
        floatArrayOf(-0.42f, 3.84f),
        floatArrayOf(-1.13f, 4.08f),
    )

    /** 树：6 松 + 3 桦 + 1 冷杉。 */
    data class TreeSpec(
        val type: String, val x: Float, val z: Float, val h: Float, val r: Float, val seed: Int,
        val leanX: Float = 0f, val leanZ: Float = 0f,
    )

    val TREES = arrayOf(
        TreeSpec("pine", -8f, -2.35f, 6.95f, 1.6f, 11),
        TreeSpec("pine", -5.55f, -4.4f, 8.45f, 1.93f, 12),
        TreeSpec("pine", -2.2f, -5.35f, 8.9f, 1.98f, 13),
        TreeSpec("pine", 1.2f, -5.55f, 7.9f, 1.8f, 14),
        TreeSpec("pine", 4.45f, -5.35f, 7.15f, 1.65f, 15),
        TreeSpec("pine", 8.25f, -2.45f, 6.3f, 1.48f, 16),
        TreeSpec("birch", -4.85f, -1.75f, 5.25f, 1.45f, 21, -0.45f, -0.1f),
        TreeSpec("birch", -6.6f, 1.6f, 4.65f, 1.36f, 22, 0.35f, 0.15f),
        TreeSpec("birch", 6.25f, -2.35f, 5.05f, 1.38f, 23, 0.3f, -0.15f),
        TreeSpec("fir", 6.45f, 5.05f, 3.95f, 1.02f, 31),
    )

    const val GRASS_COUNT = 2300
    const val FLOWER_CLUSTER_MAX = 48
    const val LILY_PAD_COUNT = 12
    const val LOTUS_COUNT = 3
    const val JETTY_PLANKS = 7
    const val STEPPING_STONES = 5
    const val REED_CLUSTERS = 6
    const val BUTTERFLY_COUNT = 8
    const val PATH_LAMP_COUNT = 2
    const val FALLEN_LOG_COUNT = 2
    const val SMOKE_SPRITES = 18
    const val POLLEN_POINTS = 150
    const val RIPPLE_POOL = 4

    // ── 天空 / 大气 ────────────────────────────────────────────────────────

    const val EXPOSURE = 0.96f
    const val ENV_INTENSITY = 0.55f
    val FOG_COLOR = Rgb.hex(0xc9dee1)
    const val FOG_DENSITY = 0.0042f
    val BACKGROUND = Rgb.hex(0xa7cedc)

    val SKY_TOP = Rgb.hex(0x2f74ad)
    val SKY_MID = Rgb.hex(0x8ac9e4)
    val SKY_HORIZON = Rgb.hex(0xffe0bb)
    val SKY_ROSE = Rgb.hex(0xffd3b4)
    val SKY_LOW_MID = Rgb.hex(0x79bdd7)
    val SKY_LOW_DEEP = Rgb.hex(0x3b83a8)
    val SKY_SUN_COLOR = Rgb.hex(0xffd59a)
    val SKY_BLUSH_COLOR = Rgb.hex(0xffd6a2)
    val SKY_BLUSH_DIR = V3(-0.52f, -0.16f, -0.84f).normalized()

    // ── 动画频率（§2.6）────────────────────────────────────────────────────

    const val WHEEL_RATE = 0.5f
    const val LANTERN_SWING_FREQ = 1.22f
    const val LANTERN_SWING_AMP = 0.04f
    const val LILY_BOB_FREQ = 0.72f
    const val BOAT_BOB_FREQ = 0.88f
    const val SMOKE_RISE_RATE = 0.072f

    /** 默认相位（原型 `W1 = 8.4` s）。 */
    const val DEFAULT_TIME = 8.4f
}
