package com.nasmusic.tv.visualizer.rain

import com.nasmusic.tv.visualizer.AudioFrame

/**
 * E58「午夜窗雨」的**频谱调制层**（方案 §六 M1–M5）：全是纯函数，单测直接调。
 *
 * ## 为什么必须有这一层
 * 原型**本身没有音频**（Sound 按钮是浏览器 WebAudio 合成的雨声，与 App 正在播放的音乐冲突，
 * 不移植）。⇒「视觉忠于原型」与「必须随音乐律动」这两条要求的唯一相容解是：
 * **音频只做参数调制，静音时全部回到原型默认基线**（A-0 静音锚）。
 *
 * ## 铁律（`AudioFrame` 的三条历史约束）
 * - **⛔ 不用显示通道做律动**：`spectrum` 已经过 gamma 压缩，只许用于 M3 的**亮度**；
 *   节拍判定一律用 `bassRaw` / `beat`（历史 BUG ⑨-b）。
 * - 静音值必须**逐项等于**原型默认值：雨强 0.55、亮度增益 1.0、无音频闪电、无 sweep 加速、
 *   水珠 ×1.0（方案 §六 A-0）。
 */
internal object RainAudioMap {

    /** M1 的 `sectionEnergy → 雨强` 系数：`0.55 + 0.45·sectionEnergy`。 */
    const val M1_BASE = 0.55
    const val M1_RANGE = 0.45

    /** M2 的节拍闪电门槛：`beat && bassRaw > 0.35`。 */
    const val M2_BASS_MIN = 0.35f

    /** M3 的亮度增益斜率：`1 + 0.25·s`，上限 1.5（`spectrum ≤ 1` ⇒ 实际最大 1.25）。 */
    const val M3_SLOPE = 0.25
    const val M3_MAX = 1.5

    /** M4 的 sweep 周期压缩系数：`period · (1 - 0.35·pulse)`。 */
    const val M4_SLOPE = 0.35

    /** M5 的水珠生成率斜率：`× (1 + 0.5·treble)`。 */
    const val M5_SLOPE = 0.5

    /** 空间桶数量（把 64 段 spectrum 摊到画面横向 8 个桶上）。 */
    const val BUCKETS = 8

    /**
     * M1：段落能量 → 雨强。静音（`sectionEnergy = 0`）⇒ **0.55**（= 原型 Rain 滑块默认值）。
     */
    fun intensity(sectionEnergy: Float): Double =
        (M1_BASE + M1_RANGE * sectionEnergy.coerceIn(0f, 1f)).coerceIn(0.0, 1.0)

    /**
     * M2：是否额外触发一次闪电。静音 ⇒ `false`（原型的定时闪电照旧，⛔ 不替换）。
     */
    fun beatLightning(beat: Boolean, bassRaw: Float): Boolean =
        beat && bassRaw > M2_BASS_MIN

    /**
     * M3：光斑亮度增益。静音 ⇒ **1.0**（⛔ 不是 0，0 会让整个画面上没有光斑）。
     *
     * @param bucketMean 对应空间桶的 `spectrum` 均值 0..1（显示通道，仅用于亮度）
     */
    fun bokehGain(bucketMean: Float): Double =
        (1.0 + M3_SLOPE * bucketMean.coerceIn(0f, 1f)).coerceIn(1.0, M3_MAX)

    /**
     * M4：sweep 周期系数。静音（`pulse = 0`）⇒ **1.0**（基准周期）。
     */
    fun sweepPeriodScale(pulse: Float): Double =
        (1.0 - M4_SLOPE * pulse.coerceIn(0f, 1f)).coerceIn(0.0, 1.0)

    /**
     * M5：水珠生成率系数。静音 ⇒ **1.0**。
     */
    fun beadRateScale(treble: Float): Double =
        1.0 + M5_SLOPE * treble.coerceIn(0f, 1f)

    /**
     * 把画面横向位置 `x ∈ [0,1]` 映射到 spectrum 桶并取均值。
     *
     * ⚠️ 越界位置夹到端点桶（⛔ 不返回 0：那会让边缘光斑在静音与播放之间来回闪）。
     */
    fun bucketMean(frame: AudioFrame, x: Double): Float {
        val n = frame.spectrum.size
        if (n <= 0) return 0f
        val b = (x * BUCKETS).toInt().coerceIn(0, BUCKETS - 1)
        val from = b * n / BUCKETS
        val to = ((b + 1) * n / BUCKETS - 1).coerceAtLeast(from)
        return frame.bandMean(from, to)
    }
}