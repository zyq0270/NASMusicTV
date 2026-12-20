package com.nasmusic.tv.visualizer.lighthouse

import com.nasmusic.tv.visualizer.AudioFrame
import kotlin.math.PI
import kotlin.math.sin

/**
 * 音频调制的**输出增量**（方案 §8.2）。
 *
 * ⛔ 全部设计成"增量 / 下限"而不是"倍率"，就是为了让 **A-0 门禁**可以直接
 * `assertEquals(0f, …)`：静音帧 ⇒ 全部字段**逐位等于 0** ⇒ 画面 = 180 s 基线。
 * 若写成倍率（`1 + 0.35·bass`），静音时是 1.0，断言只能退化成"接近基线"。
 *
 * ⚠️ 2026-12-20 所有者裁定：**光相关（灯塔亮度 A3 / 光束雾 A4 / 太阳仰角 A8）不随音乐变化**，
 * 已整条移除 ⇒ 现仅剩 5 条（浪高、白浪、云量、雨强、相机微震）。
 */
internal class LighthouseAudioGains(
    /** A1：`waveAmp *= 1 + waveAmpDelta`，上限 0.35。 */
    val waveAmpDelta: Float = 0f,
    /** A2：`whitecap = max(whitecap, whitecapFloor)`，上限 0.55。 */
    val whitecapFloor: Float = 0f,
    /** A5：`coverage += coverageDelta`，上限 0.06。 */
    val coverageDelta: Float = 0f,
    /** A6：`rain = max(rain, rainFloor)`，上限 0.35。 */
    val rainFloor: Float = 0f,
    /** A7：相机 Y 微震（世界单位），上限 0.12。 */
    val camYOffset: Float = 0f,
) {
    /** 静音判据：5 条**全部**为 0（A-0）。 */
    val isSilent: Boolean
        get() = waveAmpDelta == 0f && whitecapFloor == 0f && coverageDelta == 0f &&
            rainFloor == 0f && camYOffset == 0f
}

/**
 * 音频调制层（方案 §8）。
 *
 * ## 铁律
 *
 * - 静音 ⇒ 全部系数为 0 ⇒ 画面 = 180 s 基线（⚠️ 不是"与原型 30 s 逐帧一致"，见 §2.9.10）。
 * - 只在原型参数上叠加**有界扰动**，⛔ 不改变 180 s 主曲线、⛔ 不改变构图与几何。
 * - ⛔ 不用任何随机数假装"在跟着音乐动"（A-1 源码扫描）。
 *
 * ## 线程
 *
 * 由 GL 线程**自拉** `spectrumRepository.frame`（§8.4，与 `WorldGlobeRenderer.kt:422`
 * 同一路径），⛔ 不需要舞台推送、⛔ 不覆写 `onFrame(frame, ctx)`。
 */
internal class LighthouseAudioModulation {

    private var lastSeq: Long = -1L
    private var gains = LighthouseAudioGains()

    /** 当前调制增量（未拿到新帧时保持上一帧的值，与 E54/E56 的"保持"策略一致）。 */
    val current: LighthouseAudioGains get() = gains

    /**
     * 判新帧 + 重算。
     *
     * @param frame 频谱帧（可为 null —— 播放器未起时）
     * @param t180 用于 A7 的震动相位（② 类动态时间）
     */
    fun accept(frame: AudioFrame?, t180: Double): LighthouseAudioGains {
        if (frame == null) {
            lastSeq = -1L
            gains = LighthouseAudioGains()
            return gains
        }
        if (frame.seq == lastSeq) return gains
        lastSeq = frame.seq
        gains = compute(frame, t180)
        return gains
    }

    /** 供 A-0 测试直接构造静音帧路径。 */
    fun reset() {
        lastSeq = -1L
        gains = LighthouseAudioGains()
    }

    private fun compute(frame: AudioFrame, t180: Double): LighthouseAudioGains {
        val bass = finite(frame.bass)
        val bassRaw = finite(frame.bassRaw)
        val mid = finite(frame.mid)
        val treble = finite(frame.treble)

        return LighthouseAudioGains(
            waveAmpDelta = (MAX_WAVE_GAIN * bass).coerceIn(0f, MAX_WAVE_GAIN),
            whitecapFloor = (MAX_WHITECAP * bassRaw).coerceIn(0f, MAX_WHITECAP),
            coverageDelta = (MAX_COVERAGE * mid).coerceIn(0f, MAX_COVERAGE),
            rainFloor = (MAX_RAIN * treble).coerceIn(0f, MAX_RAIN),
            camYOffset = (MAX_CAM_Y * bassRaw * sin(2.0 * PI * 7.0 * t180)).toFloat()
                .coerceIn(-MAX_CAM_Y, MAX_CAM_Y),
        )
    }

    /** NaN / Inf 免疫（C44 同款教训：NaN 一旦进状态就永久粘连）。 */
    private fun finite(v: Float): Float = if (v.isFinite()) v.coerceIn(0f, 1f) else 0f

    companion object {
        // ── 5 条硬上限（A-2 源码扫描：这些字面量必须出现在本 object 里） ──

        /** A1 浪高总增益上限 +35%（超过会让海面漫过灯塔基座）。 */
        const val MAX_WAVE_GAIN = 0.35f

        /** A2 白浪下限上限 0.55。 */
        const val MAX_WHITECAP = 0.55f

        /** A5 云量呼吸 0.06（云量 0–1，6% 是肉眼可辨又不变天的量）。 */
        const val MAX_COVERAGE = 0.06f

        /** A6 雨强下限 0.35（不能盖过 t≥15.5 的自然降雨曲线）。 */
        const val MAX_RAIN = 0.35f

        /** A7 相机微震 0.12 世界单位（相机高 30 ⇒ 0.4%）。 */
        const val MAX_CAM_Y = 0.12f

        /** A7 的震动频率（Hz）。 */
        const val CAM_SHAKE_HZ = 7.0

        /** A-2 的上限表（P-14 用它做 `maxLimit` 断言）。 */
        val LIMITS: FloatArray = floatArrayOf(
            MAX_WAVE_GAIN, MAX_WHITECAP, MAX_COVERAGE, MAX_RAIN, MAX_CAM_Y,
        )
    }
}