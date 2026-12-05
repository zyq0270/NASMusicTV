package com.nasmusic.tv.visualizer.lighthouse

import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/**
 * 180 s 时间轴的三类时间（方案 §2.9.2）：
 *
 * | 类 | 内容 | 变换 |
 * |---|---|---|
 * | ① 叙事 | 28 参数区间、接缝 `ph`、闪电**击发时刻** | `t30 = t180 / 6` |
 * | ② 动态 | 光束相位、五组偏移量累积、雨速、波浪相位 | **不变**，直接吃 `t180` |
 * | ③ 结构 | 圈长、接缝窗口 | `180 / 9` |
 *
 * ⛔ 不是「把 30 乘 6」：② 类乘 6 会让云和浪都慢 6 倍。
 */
internal object LighthouseTimelineScale {

    /** 本效果一圈 180 s（所有者 2026-12-04 裁定）。 */
    const val LOOP_SEC = 180.0

    /** 原型一圈 30 s。 */
    const val PROTOTYPE_LOOP_SEC = 30.0

    /** 叙事时间拉伸系数 = 6.0。 */
    const val NARRATIVE_SCALE = LOOP_SEC / PROTOTYPE_LOOP_SEC

    /** 接缝混合窗口：原型 `ph = 1.5` s × 6 = **9 s**。 */
    const val SEAM_BLEND_SEC = 1.5 * NARRATIVE_SCALE

    /** `t180 → t30`（只用于查 28 参数表 / 闪电时刻表）。 */
    fun narrative(t180: Double): Double = t180 / NARRATIVE_SCALE

    /** `t30 → t180`。 */
    fun toLoopTime(t30: Double): Double = t30 * NARRATIVE_SCALE
}

/** 28 参数的一组快照（原型 `Jo(t)` 的返回值）。 */
internal class LighthouseParams(
    // ── 海面 ──
    val waveAmp: Float,
    val wind: Float,
    val detailAmp: Float,
    val whitecap: Float,
    // ── 云 ──
    val coverage: Float,
    val covVar: Float,
    val cloudSigma: Float,
    val cloudBase: Float,
    val cloudTop: Float,
    val cloudHaze: Float,
    val cloudAmbTop: FloatArray,
    val cloudAmbBot: FloatArray,
    val cloudSun: FloatArray,
    // ── 天空 ──
    val skyZenith: FloatArray,
    val skyHorizon: FloatArray,
    val skyHorizonSun: FloatArray,
    val skyMid: FloatArray,
    val skyMidSun: FloatArray,
    // ── 太阳 / 环境 ──
    val sunGlow: FloatArray,
    val sunDisk: FloatArray,
    val sunLight: FloatArray,
    val sunElev: Float,
    val ambSky: FloatArray,
    // ── 雾 / 雨 / 灯 / 曝光 ──
    val fog: Float,
    val rain: Float,
    val lamp: Float,
    val mist: Float,
    val exposure: Float,
) {
    companion object {
        /** 原型 `ai(x)` = `smoothstep(0,1,x)`（`x*x*(3-2x)`，先夹到 `[0,1]`）。 */
        fun smooth(x: Double): Double {
            val t = if (x < 0.0) 0.0 else if (x > 1.0) 1.0 else x
            return t * t * (3.0 - 2.0 * t)
        }

        private fun lerp(a: Float, b: Float, t: Double): Float = (a + (b - a) * t).toFloat()

        private fun lerp3(a: FloatArray, b: FloatArray, t: Double): FloatArray =
            floatArrayOf(lerp(a[0], b[0], t), lerp(a[1], b[1], t), lerp(a[2], b[2], t))

        /** 原型 `Mh(a, b, t)` = 逐字段 `mix`。⚠️ 参数顺序是 `(from, to, alpha)`，与原型一致。 */
        fun mix(a: LighthouseParams, b: LighthouseParams, t: Double): LighthouseParams =
            LighthouseParams(
                waveAmp = lerp(a.waveAmp, b.waveAmp, t),
                wind = lerp(a.wind, b.wind, t),
                detailAmp = lerp(a.detailAmp, b.detailAmp, t),
                whitecap = lerp(a.whitecap, b.whitecap, t),
                coverage = lerp(a.coverage, b.coverage, t),
                covVar = lerp(a.covVar, b.covVar, t),
                cloudSigma = lerp(a.cloudSigma, b.cloudSigma, t),
                cloudBase = lerp(a.cloudBase, b.cloudBase, t),
                cloudTop = lerp(a.cloudTop, b.cloudTop, t),
                cloudHaze = lerp(a.cloudHaze, b.cloudHaze, t),
                cloudAmbTop = lerp3(a.cloudAmbTop, b.cloudAmbTop, t),
                cloudAmbBot = lerp3(a.cloudAmbBot, b.cloudAmbBot, t),
                cloudSun = lerp3(a.cloudSun, b.cloudSun, t),
                skyZenith = lerp3(a.skyZenith, b.skyZenith, t),
                skyHorizon = lerp3(a.skyHorizon, b.skyHorizon, t),
                skyHorizonSun = lerp3(a.skyHorizonSun, b.skyHorizonSun, t),
                skyMid = lerp3(a.skyMid, b.skyMid, t),
                skyMidSun = lerp3(a.skyMidSun, b.skyMidSun, t),
                sunGlow = lerp3(a.sunGlow, b.sunGlow, t),
                sunDisk = lerp3(a.sunDisk, b.sunDisk, t),
                sunLight = lerp3(a.sunLight, b.sunLight, t),
                sunElev = lerp(a.sunElev, b.sunElev, t),
                ambSky = lerp3(a.ambSky, b.ambSky, t),
                fog = lerp(a.fog, b.fog, t),
                rain = lerp(a.rain, b.rain, t),
                lamp = lerp(a.lamp, b.lamp, t),
                mist = lerp(a.mist, b.mist, t),
                exposure = lerp(a.exposure, b.exposure, t),
            )
    }
}

/** 一次闪电的击发数据（世界坐标，与时长相乘无关）。 */
internal class LighthouseStrike(
    /** **t180 口径**（125.86 / 149.95 / 171.64），⛔ 不是 20.976。 */
    val t: Double,
    val x: Float,
    val y: Float,
    val z: Float,
)

/** 单次闪电的响应（原型 `_0(i)`）。 */
internal class GlowFlash(val glow: Float, val flash: Float)

/**
 * 五组漂移偏移量的累加状态（原型 `Y()` 里的 `h.u*Offset.value.* +=`）。
 *
 * ⛔ 不是解析式：**画面依赖帧率**（`dt` 序列不同 ⇒ 云的位置不同）。这是「一比一」里
 * 最容易被误判成「可以简化」的一处（§2.7 陷阱②）。
 */
internal class LighthouseDrift {

    val cloud = FloatArray(3)
    val weather = FloatArray(3)
    val detail = FloatArray(3)
    val mist = FloatArray(3)
    val foam = FloatArray(2)

    fun reset() {
        cloud.fill(0f); weather.fill(0f); detail.fill(0f); mist.fill(0f); foam.fill(0f)
    }

    /**
     * 按原型逐帧累加（§2.7 实测原文）：
     *
     * ```js
     * let Ne = .13*sin(Pe*.83)*sin(Pe*.31+1.7);        // 风的 ±13% 全局调制
     * let Ue = wind*(1+Ne), Ie = 12+55*Ue;             // Ie 是"风速指标"，不是 wind
     * ```
     *
     * ⚠️ 漏掉 `Ne` 云就只会匀速平移（原型里云速在"呼吸"）。
     */
    fun accumulate(dt: Double, wind: Float, gtime: Double) {
        if (dt <= 0.0) return
        val k = 0.85      // 原型 K
        val ee = 0.52     // 原型 ee
        val ne = 0.13 * sin(gtime * 0.83) * sin(gtime * 0.31 + 1.7)
        val ue = wind.toDouble() * (1.0 + ne)
        val ie = 12.0 + 55.0 * ue

        cloud[0] = (cloud[0] + k * ie * dt / 3e3).toFloat()
        cloud[2] = (cloud[2] + ee * ie * dt / 3e3).toFloat()

        weather[0] = (weather[0] + 0.6 * ie * 0.55 * dt / 14e3).toFloat()
        weather[2] = (weather[2] + 0.8 * ie * 0.55 * dt / 14e3).toFloat()

        detail[0] = (detail[0] + k * ie * 5.3 * dt / 3e3).toFloat()
        detail[2] = (detail[2] + ee * ie * 5.3 * dt / 3e3).toFloat()
        detail[1] = (detail[1] + 0.004 * dt).toFloat()

        mist[0] = (mist[0] + k * ie * 0.02 * dt).toFloat()
        mist[2] = (mist[2] + ee * ie * 0.02 * dt).toFloat()

        val lt = (0.4 + 1.2 * ue) * dt
        foam[0] = (foam[0] + k * lt * 0.085).toFloat()
        foam[1] = (foam[1] + ee * lt * 0.085).toFloat()
    }
}

/**
 * 长时播放的浮点精度回绕（§2.9.7 / 偏差 B4）。
 *
 * float32 在 `p*0.0035 + offset` 这种"大数 + 小数"里会丢低位：`uMistOffset.x` 到 2000 时
 * 误差 1.1%，16000 时 11.6% ⇒ 光束里的雾会「跳格」。⇒ 用**整周期**回绕，回绕处纹理坐标
 * 刚好落在整数格上，画面零跳变。
 */
internal object LighthouseWrap {

    /** 雾 / 细节的噪声体积周期（`uNoise` 是 64³、uv 以 1.0 为一格 ⇒ 256 是安全整数周期）。 */
    const val PERIOD_NOISE = 256f

    /**
     * 泡沫的**共同整数周期**：`0.6L` 与 `1.3L` 同为整数的最小 `L = 10`
     * （`0.6×10 = 6`、`1.3×10 = 13`）⇒ 两个采样坐标同时回整。
     * ⛔ 用 1.0 / 256 会让其中一个坐标落在半个纹理上，泡沫会在回绕处跳一下。
     */
    const val PERIOD_FOAM = 10f

    /** 一般回绕；NaN / Inf 一律归 0（⛔ 不传播 NaN 进 GL uniform）。 */
    fun wrap(v: Float, period: Float): Float {
        if (!v.isFinite()) return 0f
        val r = v - period * floor((v / period).toDouble()).toFloat()
        return if (r < 0f) r + period else r
    }

    fun mist(v: Float): Float = wrap(v, PERIOD_NOISE)

    fun detail(v: Float): Float = wrap(v, PERIOD_NOISE)

    fun foam(v: Float): Float = wrap(v, PERIOD_FOAM)
}

/**
 * 180 s 时间轴 + 28 参数 + 闪电 + 9 s 接缝（方案 §2.9）。
 *
 * ## 接缝守卫（v1.4 的 P0 修正）
 *
 * 原型是 `U.cycle>0 && U.cycleT<ph` 才混合 —— **首圈不混合**。本类必须复刻这个条件：
 * `onEnter` 把 `cycle` 置 0，若无守卫，**每次进效果的前 9 秒**都会从「灯全亮 + 雨正下」
 * 反向淡回黄昏（`smoothstep` 由 1 走到 0）。
 */
internal class LighthouseStormTimeline(tanX: Double = DEFAULT_TAN_X) {

    /** 圈号。**0 = 首次进入**（⛔ 接缝混合不生效）。 */
    var cycle: Int = 0
        private set

    /** 本圈已过秒数，`[0, 180)`（与 `strikes[].t` 同域）。 */
    var cycleT: Double = 0.0
        private set

    /** 全局累计秒（② 类动态时间：光束相位、漂移累积都用它）。 */
    var gtime: Double = 0.0
        private set

    /** `atan(tanX)` 用到的横向 tan（随画幅变，`Scene` 在 `onSurfaceChanged` 里设置）。 */
    var tanX: Double = tanX
        set(value) {
            if (field != value) {
                field = value
                strikesValid = false
            }
        }

    private var strikesValid = false
    private var cachedStrikes: List<LighthouseStrike> = emptyList()

    /** 五组漂移偏移量（GL 线程持有）。 */
    val drift = LighthouseDrift()

    init {
        ensureStrikes()
    }

    /** `onEnter` / 重播：回到首圈。⛔ 不重置 `drift`（原型 `Y()` 从不清零偏移量）。 */
    fun reset() {
        cycle = 0
        cycleT = 0.0
        gtime = 0.0
        strikesValid = false
        ensureStrikes()
    }

    /** `onPause` 恢复时**不**调用本方法之外的重置（暂停保留，§6.1）。 */

    /**
     * 推进时间。@return 是否跨圈（跨圈时重抽闪电）。
     *
     * ⚠️ 调用方按固定 0.05 s 步进（§6.2），本方法只负责累加与回绕。
     */
    fun advance(dt: Double): Boolean {
        if (dt <= 0.0) return false
        gtime += dt
        cycleT += dt
        var wrapped = false
        while (cycleT >= LighthouseTimelineScale.LOOP_SEC) {
            cycleT -= LighthouseTimelineScale.LOOP_SEC
            cycle++
            wrapped = true
        }
        if (wrapped) strikesValid = false
        return wrapped
    }

    /** 当前参数（已包含接缝混合与首圈守卫）。 */
    fun params(): LighthouseParams {
        val t30 = LighthouseTimelineScale.narrative(cycleT)
        val p = paramsAt(t30)
        if (cycle > 0 && cycleT < LighthouseTimelineScale.SEAM_BLEND_SEC) {
            val a = LighthouseParams.smooth(cycleT / LighthouseTimelineScale.SEAM_BLEND_SEC)
            return LighthouseParams.mix(paramsAt(LighthouseTimelineScale.PROTOTYPE_LOOP_SEC), p, a)
        }
        return p
    }

    /** 当前圈的闪电（`t` 是 t180 口径）。 */
    fun strikes(): List<LighthouseStrike> {
        ensureStrikes()
        return cachedStrikes
    }

    /**
     * 本帧是否有闪电的 flash / glow 还在起作用（天空 pass 按 [LighthouseQuality.Level.skyEvery]
     * 节流时，遇到它必须逐帧重算——闪电包络的时间常数只有 30–90 ms，隔几帧才采样会闪错拍）。
     */
    fun flashActive(): Boolean {
        for (s in strikes()) {
            val r = flashResponse(cycleT - s.t)
            if (r.flash > 1e-3f || r.glow > 1e-3f) return true
        }
        return false
    }

    private fun ensureStrikes() {
        if (!strikesValid) {
            cachedStrikes = buildStrikes(cycle)
            strikesValid = true
        }
    }

    // ── 原型 `ye(cycle)`：三次击发时刻 + 位置 ──────────────────────────────

    private fun buildStrikes(cycle: Int): List<LighthouseStrike> {
        val r = LighthouseRandom.forCycle(cycle)
        val t1 = 20.7 + 0.4 * r.nextFloat()
        val t2 = t1 + 3.2 + 1.1 * r.nextFloat()
        val t3 = min(t2 + 3.2 + 1.1 * r.nextFloat(), 28.9)
        val azimuthHalf = 0.62 * atan(tanX)
        val out = ArrayList<LighthouseStrike>(3)
        for (t30 in doubleArrayOf(t1, t2, t3)) {
            val az = (r.nextFloat() * 2.0 - 1.0) * azimuthHalf - 0.05   // ⚠️ 末尾 −0.05 是原型原值
            val dist = 4800.0 + 3600.0 * r.nextFloat()
            val y = min(850.0 + 450.0 * r.nextFloat(), dist * 0.19)
            out += LighthouseStrike(
                t = LighthouseTimelineScale.toLoopTime(t30),
                x = (dist * sin(az)).toFloat(),
                y = y.toFloat(),
                z = (-dist * kotlin.math.cos(az)).toFloat(),
            )
        }
        return out
    }

    companion object {

        /** 16:9、`tan(20°)` 下的横向 tan（`0.36397 × 16/9`）；真值由 `Scene` 覆盖。 */
        const val DEFAULT_TAN_X = 0.647_06

        /** 原型 `_0(i)`：单次闪电的归一化时间响应（`i` = 距击发时刻的秒数）。 */
        fun flashResponse(i: Double): GlowFlash {
            if (i < 0.0 || i > 1.0) return GlowFlash(0f, 0f)
            val e = 0.32
            if (i < e) {
                val s = i / e
                val glow = s * s * (0.75 + 0.25 * sin(i * 70.0))
                return GlowFlash(glow.toFloat(), 0f)
            }
            val t = i - e
            var n = exp(-t / 0.075) * LighthouseParams.smooth(t / 0.03)
            if (t > 0.11) {
                n += 0.55 * exp(-(t - 0.11) / 0.06) * LighthouseParams.smooth((t - 0.11) / 0.02)
            }
            if (t > 0.24) {
                n += 0.30 * exp(-(t - 0.24) / 0.09) * LighthouseParams.smooth((t - 0.24) / 0.02)
            }
            n *= 1.0 - LighthouseParams.smooth((i - 0.6) / 0.4)
            return GlowFlash((n * 0.6).toFloat(), n.toFloat())
        }
    }
}

/**
 * 28 参数表的真值（原型 30 s 口径 —— 唯一真值来源，§2.3）。
 *
 * 每项 `(dusk, storm, start, end)`；`t` 落在 `[start, end]` 外用 `smoothstep` 夹住 ⇒
 * `t ≤ start` 取黄昏值、`t ≥ end` 取暴风雨值。⛔ 表里的数一个都不许改。
 */
internal fun paramsAt(t30: Double): LighthouseParams {
    fun s(start: Double, end: Double): Double = LighthouseParams.smooth((t30 - start) / (end - start))
    fun f(dusk: Float, storm: Float, start: Double, end: Double): Float {
        val a = s(start, end)
        return (dusk + (storm - dusk) * a).toFloat()
    }

    fun v3(dusk: FloatArray, storm: FloatArray, start: Double, end: Double): FloatArray {
        val a = s(start, end)
        return floatArrayOf(
            (dusk[0] + (storm[0] - dusk[0]) * a).toFloat(),
            (dusk[1] + (storm[1] - dusk[1]) * a).toFloat(),
            (dusk[2] + (storm[2] - dusk[2]) * a).toFloat(),
        )
    }

    return LighthouseParams(
        waveAmp = f(0.1f, 1.0f, 10.0, 20.0),
        wind = f(0.1f, 1.0f, 10.0, 19.0),
        detailAmp = f(0.3f, 1.0f, 10.0, 19.0),
        whitecap = f(0.1f, 1.0f, 10.5, 19.5),
        coverage = f(0.34f, 1.0f, 9.5, 18.5),
        covVar = f(0.5f, 0.3f, 9.5, 18.5),
        cloudSigma = f(0.006f, 0.02f, 10.0, 19.0),
        cloudBase = f(780f, 520f, 10.0, 19.0),
        cloudTop = f(2200f, 1700f, 10.0, 19.0),
        cloudHaze = f(1f / 22000f, 1f / 5000f, 11.0, 20.0),
        cloudAmbTop = v3(floatArrayOf(.1f, .12f, .24f), floatArrayOf(.02f, .025f, .038f), 10.5, 20.0),
        cloudAmbBot = v3(floatArrayOf(.2f, .115f, .12f), floatArrayOf(.007f, .009f, .015f), 10.5, 20.0),
        cloudSun = v3(floatArrayOf(1.25f, .56f, .22f), floatArrayOf(.05f, .04f, .04f), 11.0, 19.0),
        skyZenith = v3(floatArrayOf(.02f, .05f, .19f), floatArrayOf(.008f, .011f, .02f), 10.5, 20.0),
        skyHorizon = v3(floatArrayOf(.3f, .2f, .26f), floatArrayOf(.03f, .04f, .06f), 10.5, 20.0),
        skyHorizonSun = v3(floatArrayOf(.8f, .33f, .1f), floatArrayOf(.03f, .04f, .06f), 11.0, 19.5),
        skyMid = v3(floatArrayOf(.22f, .15f, .28f), floatArrayOf(.014f, .019f, .03f), 10.5, 20.0),
        skyMidSun = v3(floatArrayOf(.62f, .3f, .2f), floatArrayOf(.014f, .019f, .03f), 11.0, 19.5),
        sunGlow = v3(floatArrayOf(.8f, .36f, .12f), floatArrayOf(0f, 0f, 0f), 11.0, 18.5),
        sunDisk = v3(floatArrayOf(38f, 16f, 4.5f), floatArrayOf(0f, 0f, 0f), 12.0, 18.0),
        sunLight = v3(floatArrayOf(2.3f, 1.08f, .44f), floatArrayOf(0f, 0f, 0f), 11.5, 18.5),
        sunElev = f(6.4f, 4.6f, 0.0, 20.0),
        ambSky = v3(floatArrayOf(.19f, .18f, .26f), floatArrayOf(.011f, .015f, .025f), 10.5, 20.0),
        fog = f(28e-6f, 85e-5f, 13.0, 20.5),
        rain = f(0f, 1f, 15.5, 20.2),
        lamp = f(0f, 1f, 13.8, 15.6),
        mist = f(0.25f, 1f, 12.0, 20.0),
        exposure = f(1f, 1.8f, 11.0, 20.0),
    )
}