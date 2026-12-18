package com.nasmusic.tv.visualizer.forest

import com.nasmusic.tv.visualizer.AudioFrame
import kotlin.math.exp
import kotlin.math.max

/**
 * 12 条音频调制的**输出增量**（方案 §4.2）。
 *
 * ⛔ 全部写成「增量」而非「倍率」：静音帧（`AudioFrame.reset()`）时全部字段
 * **逐位等于 0**，场景据此回到原型基线（[isSilent] 即 A-0 静音锚）。
 * 若写成倍率（`1 + 0.35·bass`），静音时是 1.0，断言只能退化成「接近基线」。
 */
internal class ForestCabinAudioGains(
    /** A1：`uWave = base·(1 + waveAmpDelta)`，上限 0.35。 */
    val waveAmpDelta: Float = 0f,
    /** A2：`flowT += dt·(0.62 + flowDelta)`，上限 0.55。 */
    val flowDelta: Float = 0f,
    /** A3：溪面频谱光纹增益，上限 0.42。 */
    val spectrumGain: Float = 0f,
    /** A4：波光强度增量 `specK = 1 + glintDelta`，上限 0.8。 */
    val glintDelta: Float = 0f,
    /** A4：高光指数下压 `exp = 190 - specExpDrop`，上限 40。 */
    val specExpDrop: Float = 0f,
    /** A5：水车转速增量 `ω = 0.5·(1 + wheelDelta)`，上限 0.9。 */
    val wheelDelta: Float = 0f,
    /** A6：窗光/灯笼呼吸增量 `I = 2.15·(1 + windowLightDelta)`，上限 0.40。 */
    val windowLightDelta: Float = 0f,
    /** A6：节拍窗光脉冲 `+0.30·beatEnv`，上限 0.30。 */
    val beatLight: Float = 0f,
    /** A7：炊烟浓度增量 `× (1 + smokeDelta)`，上限 0.4。 */
    val smokeDelta: Float = 0f,
    /** A7：炊烟上升增量 `× (1 + smokeRiseDelta)`，上限 0.3。 */
    val smokeRiseDelta: Float = 0f,
    /** A8：花粉点大小增量 `× (1 + pollenDelta)`，上限 0.6。 */
    val pollenDelta: Float = 0f,
    /** A9：树冠摆幅增量 `× (1 + treeSwayDelta)`，上限 0.5。 */
    val treeSwayDelta: Float = 0f,
    /** A10：相机微推 `dist = 31.15·(1 - 0.02·camPush)`，0..1（= energy）。 */
    val camPush: Float = 0f,
    /** A12：天光暖度（= sectionEnergy），0..1。 */
    val sunWarmth: Float = 0f,
    /** A11：节拍包络（0.45 s 指数衰减），0..1。 */
    val beatEnv: Float = 0f,
    /** A3：按画质档聚合后的频谱柱（barCount 个，0..1）。 */
    val bars: FloatArray = FloatArray(0),
) {
    /** 静音判据：全部增益逐位为 0，且频谱柱全 0（A-0）。 */
    val isSilent: Boolean
        get() = waveAmpDelta == 0f && flowDelta == 0f && spectrumGain == 0f &&
            glintDelta == 0f && specExpDrop == 0f && wheelDelta == 0f &&
            windowLightDelta == 0f && beatLight == 0f && smokeDelta == 0f &&
            smokeRiseDelta == 0f && pollenDelta == 0f && treeSwayDelta == 0f &&
            camPush == 0f && sunWarmth == 0f && beatEnv == 0f &&
            bars.all { it == 0f }

    companion object {
        /** 静音帧（所有增益 0）。 */
        fun silent(barCount: Int = 0): ForestCabinAudioGains = ForestCabinAudioGains(bars = FloatArray(barCount))
    }
}

/**
 * 音频映射层（方案 §四）：由 GL 线程自拉 `spectrumRepository.frame` 后调用 [accept]。
 *
 * - 包络：一阶低通，起/落时间按通道；鼓点包络 0.45 s 指数衰减。
 * - 新帧判定：`frame.seq != lastSeq` 才更新；未更新则保持上一帧增益。
 * - ⛔ 调制层不出现任何随机数（「跟着音乐动」不能靠噪声）。
 */
internal class ForestCabinAudioMap {

    private var lastSeq: Long = -1L

    private var envBass = 0f
    private var envMid = 0f
    private var envTreble = 0f
    private var envPulse = 0f
    private var envBands = 0f
    private var beatEnv = 0f

    private var barCount = SPECTRUM_BARS
    private var gains: ForestCabinAudioGains = ForestCabinAudioGains.silent()

    /** 当前增益（未拿到新帧时保持上一帧的值）。 */
    val current: ForestCabinAudioGains get() = gains

    /** 设置聚合后的频谱柱数（64 或 32，由画质档决定）。 */
    fun setBarCount(count: Int) {
        val c = count.coerceAtLeast(1)
        if (c != barCount) {
            barCount = c
            gains = ForestCabinAudioGains.silent(c)
        }
    }

    /**
     * 判新帧 + 推进包络。
     *
     * @param frame 频谱帧（null ⇒ 立即回静音锚）
     * @param dt 帧间隔（秒；夹到 0..[MAX_DT]）
     */
    fun accept(frame: AudioFrame?, dt: Float): ForestCabinAudioGains {
        if (frame == null) {
            reset()
            return gains
        }
        if (frame.seq == lastSeq) return gains
        lastSeq = frame.seq
        val d = if (dt.isFinite()) dt.coerceIn(0f, MAX_DT) else 0f

        val bassRaw = finite(frame.bassRaw)
        val mid = finite(frame.mid)
        val treble = finite(frame.treble)
        val pulse = finite(frame.pulse)
        val energy = finite(frame.energy)
        val section = finite(frame.sectionEnergy)

        // 聚合频谱柱（LOW 档 32：相邻两两取平均，覆盖全频段；⛔ 不是只取前 32）
        val src = frame.spectrum
        val bars = FloatArray(barCount)
        val n = src.size
        var peak = 0f
        if (n > 0) {
            for (i in 0 until barCount) {
                val from = (i * n) / barCount
                val to = max(from + 1, ((i + 1) * n) / barCount).coerceAtMost(n)
                var sum = 0f
                for (j in from until to) sum += finite(src[j])
                val v = sum / (to - from)
                bars[i] = v
                if (v > peak) peak = v
            }
        }

        envBass = step(envBass, bassRaw, d, ATTACK_BASS, RELEASE_BASS)
        envMid = step(envMid, mid, d, ATTACK_MID, RELEASE_MID)
        envTreble = step(envTreble, treble, d, ATTACK_TREBLE, RELEASE_TREBLE)
        envPulse = step(envPulse, pulse, d, ATTACK_PULSE, RELEASE_PULSE)
        envBands = step(envBands, peak, d, ATTACK_BASS, RELEASE_TREBLE)

        val decayed = beatEnv * exp((-d / BEAT_DECAY).toDouble()).toFloat()
        beatEnv = max(decayed, if (frame.beat) 1f else 0f)

        gains = ForestCabinAudioGains(
            waveAmpDelta = MAX_WAVE * envBass,
            flowDelta = MAX_FLOW * envMid,
            spectrumGain = MAX_SPECTRUM * envBands,
            glintDelta = MAX_GLINT * envTreble,
            specExpDrop = MAX_SPEC_DROP * envTreble,
            wheelDelta = MAX_WHEEL * envPulse,
            windowLightDelta = MAX_WINDOW * envBass,
            beatLight = MAX_BEAT_LIGHT * beatEnv,
            smokeDelta = MAX_SMOKE * section,
            smokeRiseDelta = MAX_SMOKE_RISE * section,
            pollenDelta = MAX_POLLEN * envTreble,
            treeSwayDelta = MAX_TREE_SWAY * envMid,
            camPush = energy,
            sunWarmth = section,
            beatEnv = beatEnv,
            bars = bars,
        )
        return gains
    }

    /** 回到静音锚（A-0）：全部包络与增益归零。 */
    fun reset() {
        lastSeq = -1L
        envBass = 0f
        envMid = 0f
        envTreble = 0f
        envPulse = 0f
        envBands = 0f
        beatEnv = 0f
        gains = ForestCabinAudioGains.silent(barCount)
    }

    /** 一阶包络：`state += (target - state) · (1 - exp(-dt/tau))`。零输入零状态 ⇒ 逐位 0。 */
    private fun step(state: Float, target: Float, dt: Float, attack: Float, release: Float): Float {
        if (dt <= 0f) return if (target == 0f && state == 0f) 0f else state
        val tau = if (target > state) attack else release
        val k = 1f - exp((-dt / tau).toDouble()).toFloat()
        val next = state + (target - state) * k
        return if (target == 0f && state == 0f) 0f else next
    }

    private fun finite(v: Float): Float = if (v.isFinite()) v.coerceIn(0f, 1f) else 0f

    companion object {
        /** `SpectrumContract.BAR_COUNT`。 */
        const val SPECTRUM_BARS = 64
        const val MAX_DT = 0.05f

        // 起/落时间（秒）
        const val ATTACK_BASS = 0.12f
        const val RELEASE_BASS = 0.10f
        const val ATTACK_MID = 0.18f
        const val RELEASE_MID = 0.10f
        const val ATTACK_TREBLE = 0.10f
        const val RELEASE_TREBLE = 0.08f
        const val ATTACK_PULSE = 0.08f
        const val RELEASE_PULSE = 0.12f
        const val BEAT_DECAY = 0.45f

        // 12 条映射上限（§4.2）
        const val MAX_WAVE = 0.35f
        const val MAX_FLOW = 0.55f
        const val MAX_SPECTRUM = 0.42f
        const val MAX_GLINT = 0.8f
        const val MAX_SPEC_DROP = 40f
        const val MAX_WHEEL = 0.9f
        const val MAX_WINDOW = 0.40f
        const val MAX_BEAT_LIGHT = 0.30f
        const val MAX_SMOKE = 0.4f
        const val MAX_SMOKE_RISE = 0.3f
        const val MAX_POLLEN = 0.6f
        const val MAX_TREE_SWAY = 0.5f
    }
}
