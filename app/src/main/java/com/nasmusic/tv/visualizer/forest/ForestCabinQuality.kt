package com.nasmusic.tv.visualizer.forest

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * E59「林溪木屋」的 5 档画质阶梯与自适应阈值（方案 §九）。
 *
 * - [renderScale] 只作用在主画布（`holder.setFixedSize`），⛔ 不再乘进阴影 / 贴图尺寸。
 * - 降级顺序：草实例 → 水面网格 → 天空 fbm → 阴影 → renderScale。
 * - 贴图档只在进入效果时决定（运行期自适应不重烘）。
 * - 本效果是几何密集（约 35 万三角面）而非片元密集 ⇒ 先降实例 / 网格，不先降像素。
 */
internal object ForestCabinQuality {

    enum class TexTier { HIGH, MED, LOW }

    data class Level(
        /** 主画布缩放（表列值，供验收核对；实际像素由 [maxPix] 预算推导）。 */
        val renderScale: Float,
        /** 主画布像素预算。 */
        val maxPix: Double,
        /** 阴影贴图边长。 */
        val shadowSize: Int,
        /** 水面 fbm 八度数。 */
        val waterFbm: Int,
        /** 天空 fbm 八度数。 */
        val skyFbm: Int,
        /** 草实例数。 */
        val grass: Int,
        /** 花粉点数（固定池上限内取用）。 */
        val pollen: Int,
        /** 地形径向环数。 */
        val terrainRings: Int,
        /** 溪流网格列 × 行。 */
        val creekCols: Int,
        val creekRows: Int,
        /** 池塘网格列 × 行。 */
        val pondCols: Int,
        val pondRows: Int,
        /** 频谱条数（64 或 32）。 */
        val barCount: Int,
        /** 涟漪环池大小。 */
        val rippleRings: Int,
        /** 贴图档。 */
        val tex: TexTier,
    )

    val LADDER: List<Level> = listOf(
        Level(1.00f, 2_300_000.0, 1024, 4, 4, 2300, 150, 80, 220, 10, 112, 28, 64, 4, TexTier.HIGH),
        Level(0.85f, 1_500_000.0, 1024, 4, 3, 1800, 120, 72, 180, 8, 96, 24, 64, 4, TexTier.HIGH),
        Level(0.70f, 1_000_000.0, 768, 3, 3, 1200, 90, 64, 150, 8, 80, 20, 64, 4, TexTier.MED),
        Level(0.55f, 630_000.0, 512, 2, 2, 800, 60, 56, 120, 6, 64, 16, 32, 3, TexTier.MED),
        Level(0.42f, 370_000.0, 512, 2, 2, 500, 40, 48, 96, 6, 48, 12, 32, 2, TexTier.LOW),
    )

    /** 原型 `min(devicePixelRatio, 2)` 封顶。 */
    const val MAX_DPR = 2.0

    /** 渲染尺寸下限。 */
    const val MIN_RENDER_PX = 16

    /** 自适应判定阈值（§9.3）。 */
    const val DOWN_FRAME_MS = 30.0
    const val UP_FRAME_MS = 21.0
    const val UP_HOLD_FRAMES = 180
    const val WINDOW_FRAMES = 45
    const val COOLDOWN_MS = 1500.0

    /** 钉档开关（`adb shell settings put global nasmusic_fc_level N`，1..5；0/缺省 = 自适应）。 */
    const val LEVEL_SETTING = "nasmusic_fc_level"

    fun level(index: Int): Level = LADDER[index.coerceIn(0, LADDER.lastIndex)]

    /**
     * 主画布渲染尺寸（§9.2）。
     *
     * `dpr = min(devicePixelRatio, 2)`；`L = min(1, sqrt(maxPix / (W·dpr · H·dpr)))`。
     * ⚠️ 入参必须是 View 的布局尺寸（不是 Surface 尺寸）。
     */
    fun renderSize(viewW: Int, viewH: Int, dpr: Float, levelIndex: Int): Pair<Int, Int> {
        val cap = if (dpr.isFinite() && dpr > 0f) min(dpr.toDouble(), MAX_DPR) else 1.0
        val baseW = viewW * cap
        val baseH = viewH * cap
        val pixels = baseW * baseH
        val l = if (pixels <= 0.0) 1.0 else min(1.0, sqrt(level(levelIndex).maxPix / pixels))
        val w = max(MIN_RENDER_PX, (baseW * l).roundToInt())
        val h = max(MIN_RENDER_PX, (baseH * l).roundToInt())
        return w to h
    }

    /** 当前档位的像素预算判定（纯函数，供自适应与单测共用）。 */
    fun shouldDowngrade(avgFrameMs: Double, cooldownRemainingMs: Double): Boolean =
        avgFrameMs > DOWN_FRAME_MS && cooldownRemainingMs <= 0.0

    fun shouldUpgrade(avgFrameMs: Double, upFrames: Int): Boolean =
        avgFrameMs < UP_FRAME_MS && upFrames >= UP_HOLD_FRAMES

    /** 贴图边长按档位缩小（HIGH 原尺寸 / MED 减半 / LOW 约三分之一，均不低于 1）。 */
    fun scaled(base: Int, tier: TexTier): Int = when (tier) {
        TexTier.HIGH -> base
        TexTier.MED -> max(1, base / 2)
        TexTier.LOW -> max(1, base / 3)
    }
}
