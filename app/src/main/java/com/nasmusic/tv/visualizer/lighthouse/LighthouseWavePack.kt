package com.nasmusic.tv.visualizer.lighthouse

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 移植自 `docs/archive/海上灯塔 · 从黄昏到暴风雨夜.html` 的自有场景代码（该页面的着色器为其作者原创；本项目未使用页内内联的 three.js）。
 *
 * ## 原型装配原文（`x0()` 内；`tools/lighthouse/scene_code.js` 786 行 / HTML 5054 行）
 *
 * ```js
 * let n=[], s=[], r=[], a=[],
 *     o=[.25,.17,.31,.22,.4,.35,.5,.45],   // uWaveC.x：group scale（按波序）
 *     c=[.4,2.9,5.2,1.6,3.8,.9,4.6,2.2];   // uWaveC.y：group phase（按波序）
 * for (let [re, j, Pe, Ne] of vh) {         // vh = [len, amp, deg, phase]
 *   let Ue = 2*Math.PI/re, Ie = Pe*ri;      // k = 2π/len；θ = deg → rad
 *   n.push(new tt(Math.cos(Ie), Math.sin(Ie), Ue, j))            // uWaveA
 *   s.push(new tt(Math.sqrt(9.81*Ue), Ne, .9, re))               // uWaveB
 *   r.push(new tt(o[n.length-1], c[n.length-1], 0, 0))          // uWaveC
 * }
 * for (let [re, j, Pe] of yh) {             // yh = [len, slopeAmp, deg]
 *   let Ne = Pe*ri;
 *   a.push(new tt(Math.cos(Ne), Math.sin(Ne), 2*Math.PI/re, j)) // uDetail
 * }
 * ```
 *
 * ## ⚠️ D8：着色器注释与装配代码冲突 —— 以装配代码为准
 *
 * 原型着色器注释写 `uWaveB[NW]; // omega, phase, Q, wavelength`，但实际装配是
 * `(.x=√(9.81·k), .y=Q, .z=0.9, .w=len)`：**`.y` 装的是 Q、`.z` 是常数 0.9**。
 * 而 SEA_VS 按 `.y` 当相位、`.z` 当 Q 读 —— 也就是说原型里「相位 uniform 实际装 Q、
 * Q uniform 实际装 0.9」。这是原型自身的口径（画面就是这么算的），⛔ 不要「顺手修正」：
 * P-12 断言的就是这份实际装配值。
 *
 * ## 两个「不随运行时参数变」的事实（装配代码为证）
 *
 * - **振幅不乘 `waveAmp`**：`uWaveA[i].w` 就是表里的 amp；`waveAmp` 是独立的标量 uniform
 *   （`uWaveAmp`），由 SEA_VS / SEA_FS 在运行时相乘（`A = uWaveA[i].w * uWaveAmp * …`）。
 * - **方向不随 `wind` 转**：8 条波的方向全部来自 `vh` / `yh` 表的 deg 列；`wind` 只驱动
 *   云漂移（`Ie = 12 + 55·wind·(1+Ne)`）。原型里 `uWind` 是声明了但从未被读的死 uniform。
 *   ⇒ 本装配**不取任何运行时参数**，`packs()` 无参。
 */
internal object LighthouseWavePack {

    /** 原型 `vh`：8 条主波 `[len, amp, deg, phase]`（P-12 可直接读表断言）。 */
    internal val VH = arrayOf(
        doubleArrayOf(92.0, 0.98, 20.0, 0.0),
        doubleArrayOf(64.0, 0.69, -12.0, 1.3),
        doubleArrayOf(43.0, 0.48, 38.0, 2.1),
        doubleArrayOf(29.0, 0.345, 5.0, 4.2),
        doubleArrayOf(19.5, 0.23, -28.0, 0.7),
        doubleArrayOf(13.0, 0.161, 52.0, 5.1),
        doubleArrayOf(8.7, 0.109, -8.0, 3.3),
        doubleArrayOf(5.6, 0.069, 31.0, 1.9),
    )

    /** 原型 `yh`：8 条细节波 `[len, slopeAmp, deg]`。 */
    internal val YH = arrayOf(
        doubleArrayOf(3.3, 0.07, 12.0),
        doubleArrayOf(2.4, 0.065, -22.0),
        doubleArrayOf(1.75, 0.06, 44.0),
        doubleArrayOf(1.28, 0.055, -5.0),
        doubleArrayOf(0.93, 0.05, 27.0),
        doubleArrayOf(0.68, 0.045, -38.0),
        doubleArrayOf(0.51, 0.04, 8.0),
        doubleArrayOf(0.39, 0.035, 61.0),
    )

    /** 原型 `o`：`uWaveC.x`（group scale），按波序。 */
    internal val GROUP_SCALE = doubleArrayOf(0.25, 0.17, 0.31, 0.22, 0.4, 0.35, 0.5, 0.45)

    /** 原型 `c`：`uWaveC.y`（group phase），按波序。 */
    internal val GROUP_PHASE = doubleArrayOf(0.4, 2.9, 5.2, 1.6, 3.8, 0.9, 4.6, 2.2)

    /** 原型 `ri = Math.PI/180`。 */
    private const val DEG2RAD = PI / 180.0

    /** 原型字面量 `9.81`（重力项，只出现在 `√(9.81·k)`）。 */
    private const val GRAVITY = 9.81

    /** 原型字面量 `.9`（`uWaveB` 的 `.z`，⚠️ D8：注释里它自称 Q）。 */
    private const val Q_CONST = 0.9

    /**
     * 4 个数组 uniform 的装配结果（每个 8 个 vec4 ⇒ `FloatArray(32)`，
     * 布局：第 `i` 个 vec4 占 `[i*4, i*4+4)`，可直接喂 `glUniform4fv(loc, 8, arr, 0)`）。
     */
    internal class WaveUniforms(
        /** `uWaveA`：`.x=dir.x .y=dir.z .z=k .w=amp`。 */
        val waveA: FloatArray,
        /** `uWaveB`：`.x=ω .y=Q .z=0.9 .w=len`（⚠️ D8：着色器注释口径相反）。 */
        val waveB: FloatArray,
        /** `uWaveC`：`.x=groupScale .y=groupPhase .z=0 .w=0`。 */
        val waveC: FloatArray,
        /** `uDetail`：`.x=dir.x .y=dir.z .z=k .w=slopeAmp`。 */
        val detail: FloatArray,
    ) {
        companion object {
            /** 原型 `defines: {NW: vh.length, ND: yh.length}` —— 两组都是 8。 */
            const val COUNT = 8

            const val STRIDE = 4

            const val LENGTH = COUNT * STRIDE
        }
    }

    private var cached: WaveUniforms? = null

    /**
     * 按原型装配代码重算 4 组 × 8 个 vec4。
     *
     * ⚠️ 无参：原型装配不吃 `waveAmp` / `wind`（见类 KDoc）⇒ 结果与参数无关，
     * 惰性装配一次后复用（⛔ 不在每帧分配数组）。
     *
     * @return 4 个 `FloatArray(32)`；P-12 直接读 `waveA[ i*4 + c ]` 逐字段断言。
     */
    fun packs(): WaveUniforms = cached ?: assemble().also { cached = it }

    private fun assemble(): WaveUniforms {
        val waveA = FloatArray(WaveUniforms.LENGTH)
        val waveB = FloatArray(WaveUniforms.LENGTH)
        val waveC = FloatArray(WaveUniforms.LENGTH)
        val detail = FloatArray(WaveUniforms.LENGTH)

        for (i in VH.indices) {
            val len = VH[i][0]
            val amp = VH[i][1]
            val deg = VH[i][2]
            val phase = VH[i][3]
            val k = 2.0 * PI / len
            val theta = deg * DEG2RAD
            val b = i * 4
            waveA[b] = cos(theta).toFloat()
            waveA[b + 1] = sin(theta).toFloat()
            waveA[b + 2] = k.toFloat()
            waveA[b + 3] = amp.toFloat()
            waveB[b] = sqrt(GRAVITY * k).toFloat()
            waveB[b + 1] = phase.toFloat()
            waveB[b + 2] = Q_CONST.toFloat()
            waveB[b + 3] = len.toFloat()
            waveC[b] = GROUP_SCALE[i].toFloat()
            waveC[b + 1] = GROUP_PHASE[i].toFloat()
            waveC[b + 2] = 0f
            waveC[b + 3] = 0f
        }

        for (i in YH.indices) {
            val len = YH[i][0]
            val slopeAmp = YH[i][1]
            val deg = YH[i][2]
            val k = 2.0 * PI / len
            val theta = deg * DEG2RAD
            val b = i * 4
            detail[b] = cos(theta).toFloat()
            detail[b + 1] = sin(theta).toFloat()
            detail[b + 2] = k.toFloat()
            detail[b + 3] = slopeAmp.toFloat()
        }

        return WaveUniforms(waveA, waveB, waveC, detail)
    }
}
