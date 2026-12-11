package com.nasmusic.tv.visualizer.rain

import com.nasmusic.tv.data.model.VisualQuality

/**
 * E58「午夜窗雨」的三档画质表（方案 §八）。
 *
 * ⚠️ **构图参数不随档位变**：`BGS = 2 / FOGS = 4 / 底图 1/7 / tiny 1/26` 是原型的构图比例，
 * 改它画面就变形。档位只动三样：**DPR 上限 / 池上限 / sweep 周期**（外加 LOW 关噪点）。
 *
 * | 档位 | DPR 上限 | 池上限 | sweep 周期 | 备注 |
 * |---|---|---|---|---|
 * | HIGH | 2（原型口径） | 900（原型 `MAXD`） | 9–14 s | 完整形态 |
 * | MEDIUM | 1.5 | 600 | 11–16 s | 水珠层降到 1/2 分辨率 |
 * | LOW | 1 | 360 | 14–20 s | 跳过 noise、雾层再降一档 |
 */
internal class RainQuality private constructor(
    /** DPR 上限（与系统密度的较小值生效）。 */
    val dprCap: Float,
    /** 活跃雨滴上限（⛔ 池容量恒为 [RainConst.MAXD]，这里只是「愿意用多少」）。 */
    val poolLimit: Int,
    val sweepMin: Double,
    val sweepMax: Double,
    /** 水珠层分辨率分母：1 = 全分辨率，2 = 半分辨率。 */
    val beadDiv: Int,
    /** 是否叠噪点（LOW 跳过）。 */
    val noise: Boolean,
) {

    companion object {
        private val HIGH = RainQuality(2f, RainConst.MAXD, 9.0, 14.0, 1, true)
        private val MEDIUM = RainQuality(1.5f, 600, 11.0, 16.0, 2, true)
        private val LOW = RainQuality(1f, 360, 14.0, 20.0, 1, false)

        fun of(quality: VisualQuality): RainQuality = when (quality) {
            VisualQuality.HIGH -> HIGH
            VisualQuality.MEDIUM -> MEDIUM
            VisualQuality.LOW -> LOW
        }
    }
}