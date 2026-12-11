package com.nasmusic.tv.visualizer.rain

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 物理层要落笔到的「画布」抽象。
 *
 * ⛔ 为什么不直接持有 `Canvas`：物理层必须能在 **JVM 单测**里跑（golden 对拍不碰 Android 图形栈），
 * 而原型里 `clearAt` / `sprinkleBeads` 既是「物理副作用」又是「绘制动作」。
 * ⇒ 拆成三条回调，渲染器实现它们，测试传空实现。
 */
internal interface RainSink {
    /** 在水珠层挖一个洞（原型 `clearAt` 的 `bdx` 分支）。 */
    fun clearBeads(x: Double, y: Double, r: Double)

    /** 在雾遮罩上挖一个洞（原型 `clearAt` 的 `fmx` 分支），坐标已在雾空间。 */
    fun clearFog(x: Double, y: Double, r: Double)

    /** 播种小水珠（原型 `sprinkleBeads`）。 */
    fun sprinkleBeads(n: Int, rand: RainRandom)
}

/**
 * E58「午夜窗雨」的雨滴物理（原型 `addRain` / `updateDrops` / `clearAt` / `wipe` /
 * `wipeLine` / `runSweep` / `seed`，行 333-445、602-626、708-719）。
 *
 * ## 逐值忠实的三个易错点（方案 §2.4 的 ⚠️ 三处）
 * 1. `RSLIDE = 8.4` 不是整数；
 * 2. 粘滑里的 `rand < 0.28 ⇒ vy *= 0.12` 是「水珠挂在玻璃上」的观感来源，删了就变匀速雨；
 * 3. 合并按**面积开方相加**（`sqrt(r1² + r2²)`），不是半径相加。
 *
 * ## 随机流的调用顺序（⛔ 不许重排）
 * 生成（半径 → x → y）→ 水珠（r → alpha）→ 粘滑（可能两次）→ 横向 → 分裂（trail → tr）
 * → 合并（无随机）。音频调制只改参数（[intensity] / 去抖目标），**不插随机调用**。
 *
 * ⚠️ 原型 `updateDrops` 的循环上界是**每轮重读的 `drops.length`**：分裂出的新滴会在同一帧
 * 里继续参与更新。⇒ 本实现用 `while (i < drops.size)`，⛔ 不要写成 `for (i in 0 until size)`。
 */
internal class RainPhysics(
    private val drops: RainDrops = RainDrops(),
    private val rand: RainRandom = RainRandom(),
) {

    /** 逻辑画布尺寸（= 像素 / dpr，与原型 CSS px 同口径）。 */
    var w: Double = 0.0
        private set
    var h: Double = 0.0
        private set

    private var area: Double = 0.0

    /** 当前雨强 0..1（M1 由 `sectionEnergy` 映射；静音基线 0.55）。 */
    var intensity: Double = RainConst.INTENSITY_BASE

    /** M5 的水珠生成率系数（静音 = 1.0，⛔ 不是 0）。 */
    var beadRateScale: Double = 1.0

    // ── 自动 sweep 状态（原型 703-719）──────────────────────────────
    private var sweepT = 0.0
    private var sweepDir = 1.0
    private var sweepY0 = 0.4
    private var sweepLx = 0.0
    private var sweepLy = 0.0
    private var sweeping = false

    /**
     * 更新逻辑画布尺寸。
     *
     * @param scaleDrops 画幅变化时按比例挪动所有雨滴（原型 `resize()` 的 `d.x *= sx`）。
     *   ⚠️ 首帧（`false`）不能缩放：那时池里还没有滴。
     */
    fun resize(widthPx: Double, heightPx: Double, scaleDrops: Boolean = false) {
        val oldW = w
        val oldH = h
        if (scaleDrops && oldW > 0.0 && oldH > 0.0 && (oldW != widthPx || oldH != heightPx)) {
            val sx = widthPx / oldW
            val sy = heightPx / oldH
            for (i in 0 until drops.size) {
                val s = drops.order[i]
                drops.x[s] *= sx
                drops.y[s] *= sy
            }
        }
        w = widthPx
        h = heightPx
        area = w * h / 1e6
    }

    fun reset() {
        drops.reset()
        rand.reseed()
        sweeping = false
        sweepT = 0.0
    }

    /** 原型 `brushR()`。 */
    fun brushR(): Double =
        max(RainConst.BRUSH_R_MIN, min(RainConst.BRUSH_R_MAX, min(w, h) * RainConst.BRUSH_R_K))

    // ── 生成 ───────────────────────────────────────────────────────

    /** 原型 `addRain(dt)`。 */
    fun addRain(dt: Double, sink: RainSink) {
        if (w <= 0.0 || h <= 0.0) return
        val i = intensity
        val rate = (RainConst.RATE_C0 + RainConst.RATE_C2 * i * i + RainConst.RATE_C1 * i) * area
        var n = rate * dt
        while (n > 0.0) {
            if (n < 1.0 && rand.next() > n) break
            n -= 1.0
            val r = RainConst.DROP_R0 + rand.next().pow(RainConst.DROP_RK) * RainConst.DROP_RS
            val x = rand.next() * w
            val y = rand.next() * h * 0.96
            var merged = false
            var k = 0
            while (k < drops.size) {
                val s = drops.order[k]
                if (!drops.dead[s]) {
                    val dx = drops.x[s] - x
                    val dy = drops.y[s] - y
                    val rr = drops.r[s] + r
                    if (dx * dx + dy * dy < rr * rr * RainConst.MERGE_SPAWN) {
                        drops.r[s] = min(RainConst.RMAX, sqrt(drops.r[s] * drops.r[s] + r * r))
                        merged = true
                        break
                    }
                }
                k++
            }
            if (!merged) drops.spawn(x, y, r, false, rand)
        }
        val bn = (RainConst.BEAD_C0 + RainConst.BEAD_C1 * i) * area * dt * beadRateScale
        val whole = floor(bn)
        val k = whole + if (rand.next() < bn - whole) 1.0 else 0.0
        if (k > 0.0) sink.sprinkleBeads(k.toInt(), rand)
    }

    // ── 物理推进 ────────────────────────────────────────────────────

    /** 原型 `updateDrops(dt)`。`gMul` 恒 1（原型 `reduced` 分支在本实现不存在）。 */
    fun updateDrops(dt: Double, sink: RainSink) {
        var i = 0
        while (i < drops.size) {
            val s = drops.order[i]
            if (drops.dead[s]) { i++; continue }
            drops.t[s] += dt
            if (!drops.moving[s]) {
                if (drops.r[s] > RainConst.RSLIDE &&
                    rand.next() < dt * (drops.r[s] - RainConst.RSLIDE) * 0.2
                ) {
                    drops.moving[s] = true
                    drops.vy[s] = 0.0
                }
                i++
                continue
            }

            val sizeF = min(1.0, (drops.r[s] - RainConst.SIZE_R0) / RainConst.SIZE_RANGE)
            val vmax = RainConst.VMAX_C0 + RainConst.VMAX_C1 * sizeF
            drops.stick[s] -= dt
            if (drops.stick[s] <= 0.0) {
                drops.stick[s] = RainConst.STICK_BASE + rand.next() * RainConst.STICK_RANGE
                if (rand.next() < RainConst.STICK_DROP_P) drops.vy[s] *= RainConst.STICK_DROP_K
            }
            drops.vy[s] = min(vmax, drops.vy[s] + (RainConst.ACC_C0 + RainConst.ACC_C1 * sizeF) * dt)

            val lat = (
                sin(drops.t[s] * RainConst.LAT_W1 + drops.seed[s]) * RainConst.LAT_A1 +
                    sin(drops.t[s] * RainConst.LAT_W2 + drops.seed[s] * 1.7) * RainConst.LAT_A2
                ) * (drops.vy[s] / RainConst.LAT_VREF)

            val px = drops.x[s]
            val py = drops.y[s]
            drops.x[s] += lat * dt
            drops.y[s] += drops.vy[s] * dt
            val moved = drops.y[s] - py

            val tw = RainConst.TW_C +
                RainConst.TW_A1 * sin(drops.t[s] * RainConst.TW_W1 + drops.seed[s]) +
                RainConst.TW_A2 * sin(drops.t[s] * RainConst.TW_W2 + drops.seed[s] * 3.0)
            clearAt(drops.x[s], drops.y[s], drops.r[s] * RainConst.CLEAR_K, tw, sink)
            if (moved > drops.r[s] * 0.5) {
                val steps = ceil(moved / (drops.r[s] * 0.5)).toInt()
                var st = 1
                while (st < steps) {
                    val f = st.toDouble() / steps
                    clearAt(
                        px + (drops.x[s] - px) * f,
                        py + moved * f,
                        drops.r[s] * RainConst.CLEAR_K,
                        tw,
                        sink,
                    )
                    st++
                }
            }

            drops.trail[s] -= moved
            if (drops.trail[s] <= 0.0) {
                drops.trail[s] = RainConst.TRAIL_BASE + rand.next() * RainConst.TRAIL_RANGE
                val tr = drops.r[s] * (RainConst.SPLIT_R0 + rand.next() * RainConst.SPLIT_R1)
                if (tr > RainConst.SPLIT_MIN) {
                    drops.spawn(
                        drops.x[s] + (rand.next() - 0.5) * drops.r[s] * 0.35,
                        drops.y[s] - drops.r[s] * 0.8,
                        tr,
                        false,
                        rand,
                    )
                    drops.r[s] = sqrt(max(1.0, drops.r[s] * drops.r[s] - tr * tr * RainConst.SPLIT_SHRINK))
                }
            }

            if (drops.r[s] < RainConst.MOVE_MIN_R) {
                drops.moving[s] = false
                drops.vy[s] = 0.0
            }

            var j = 0
            while (j < drops.size) {
                val o = drops.order[j]
                if (o == s || drops.dead[o]) { j++; continue }
                val dx = drops.x[o] - drops.x[s]
                val dy = drops.y[o] - drops.y[s]
                val rr = (drops.r[o] + drops.r[s]) * RainConst.MERGE_MOVE
                // ⚠️ 早退是原型既有的轴对齐裁剪（⛔ 不要换成空间哈希：那会改变合并顺序）
                if (dx > rr || dx < -rr || dy > rr || dy < -rr) { j++; continue }
                if (dx * dx + dy * dy < rr * rr) {
                    drops.r[s] = min(
                        RainConst.RMAX,
                        sqrt(drops.r[s] * drops.r[s] + drops.r[o] * drops.r[o]),
                    )
                    drops.vy[s] += RainConst.MERGE_VY_BUMP
                    drops.dead[o] = true
                }
                j++
            }

            if (drops.y[s] - drops.r[s] > h + RainConst.DEATH_MARGIN) drops.dead[s] = true
            i++
        }
        drops.compact()
    }

    // ── 擦玻璃 ──────────────────────────────────────────────────────

    /** 原型 `clearAt(x, y, r, fogToo)`。`fogToo` 为 0 ⇒ 只擦水珠层。 */
    fun clearAt(x: Double, y: Double, r: Double, fogToo: Double, sink: RainSink) {
        sink.clearBeads(x, y, r)
        if (fogToo > 0.0) {
            val fr = r / RainConst.FOGS * fogToo
            sink.clearFog(x / RainConst.FOGS, y / RainConst.FOGS, fr)
        }
    }

    /** 原型 `wipe(x, y, r)`：擦一笔，并杀掉笔尖下的雨滴。 */
    fun wipe(x: Double, y: Double, r: Double, sink: RainSink) {
        clearAt(x, y, r * RainConst.WIPE_K, RainConst.WIPE_FOG_K, sink)
        val rr = r * RainConst.WIPE_KILL_K
        for (i in 0 until drops.size) {
            val s = drops.order[i]
            val dx = drops.x[s] - x
            val dy = drops.y[s] - y
            if (dx * dx + dy * dy < rr * rr) drops.dead[s] = true
        }
    }

    /** 原型 `wipeLine(x0, y0, x1, y1, r)`。 */
    fun wipeLine(x0: Double, y0: Double, x1: Double, y1: Double, r: Double, sink: RainSink) {
        val dx = x1 - x0
        val dy = y1 - y0
        val dist = sqrt(dx * dx + dy * dy)
        val n = max(1, ceil(dist / (r * RainConst.WIPE_STEP_K)).toInt())
        for (i in 1..n) {
            val f = i.toDouble() / n
            wipe(x0 + dx * f, y0 + dy * f, r, sink)
        }
    }

    // ── 自动 sweep（原型 `runSweep`，V1 用它替代 Wipe 按钮）──────────

    fun startSweep() {
        sweeping = true
        sweepT = 0.0
        sweepLx = Double.NaN
        sweepLy = 0.0
        sweepDir = if (rand.next() < 0.5) 1.0 else -1.0
        sweepY0 = RainConst.SWEEP_Y0_BASE + rand.next() * RainConst.SWEEP_Y0_RANGE
    }

    val isSweeping: Boolean get() = sweeping

    /** 返回本帧是否仍在扫（供渲染器决定是否续期）。 */
    fun runSweep(dt: Double, sink: RainSink): Boolean {
        if (!sweeping) return false
        sweepT += dt
        val p = min(1.0, sweepT / RainConst.SWEEP_DUR)
        val e = if (p < 0.5) 2.0 * p * p else 1.0 - (-2.0 * p + 2.0).pow(2.0) / 2.0
        val u = if (sweepDir > 0) e else 1.0 - e
        val x = w * (RainConst.SWEEP_X0 + RainConst.SWEEP_X_SPAN * u)
        val y = h * (sweepY0 + RainConst.SWEEP_Y_WAVE * sin(u * Math.PI))
        val r = brushR() * RainConst.SWEEP_BRUSH_K
        if (sweepLx.isNaN()) wipe(x, y, r, sink) else wipeLine(sweepLx, sweepLy, x, y, r, sink)
        sweepLx = x
        sweepLy = y
        if (p >= 1.0) sweeping = false
        return true
    }

    // ── 首屏预热（原型 `seed()`）────────────────────────────────────

    /**
     * 预擦两条 sweep + 一屏静态雨滴 + 70 帧推进。
     *
     * ⛔ 两条预擦带是**首屏构图的一部分**（画面上本来就有两道擦净的弧形）：
     * 省掉它首帧就是全雾，与原型不符（方案 §2.6）。
     */
    fun seed(sink: RainSink) {
        val r = brushR() * RainConst.SEED_BRUSH_K
        val narrow = w < 720.0
        val passes = if (narrow) {
            arrayOf(
                doubleArrayOf(0.06, 0.44, 0.94, 0.5),
                doubleArrayOf(0.9, 0.56, 0.1, 0.6),
            )
        } else {
            arrayOf(
                doubleArrayOf(0.12, 0.5, 0.88, 0.47),
                doubleArrayOf(0.84, 0.56, 0.2, 0.6),
            )
        }
        for (k in passes.indices) {
            val p = passes[k]
            var px = w * p[0]
            var py = h * p[1]
            for (i in 1..RainConst.SEED_PASS_POINTS) {
                val u = i.toDouble() / RainConst.SEED_PASS_POINTS
                val x = w * (p[0] + (p[2] - p[0]) * u)
                val y = h * (
                    p[1] + (p[3] - p[1]) * u +
                        RainConst.SEED_WAVE * sin(u * Math.PI * 2.0 + k)
                    )
                val taper = sin(min(1.0, u * 1.15 + 0.08) * Math.PI) * RainConst.SEED_TAPER_RANGE +
                    RainConst.SEED_TAPER_MIN
                wipeLine(px, py, x, y, r * taper, sink)
                px = x
                py = y
            }
        }
        // ⚠️ 原型是 `for (let i = 0; i < 130*area + 30; i++)` ⇒ **小数上界意味着 ceil 次**，
// 不是 `toInt()`（299.568 对应的循环跑 300 次）；差这 1 次会让整条随机流错位。
        val count = ceil(RainConst.SEED_DROP_C0 * area + RainConst.SEED_DROP_C1).toInt()
        for (i in 0 until count) {
            val rr = RainConst.SEED_DROP_R0 + rand.next().pow(RainConst.SEED_DROP_RK) * RainConst.SEED_DROP_RS
            drops.spawn(rand.next() * w, rand.next() * h, rr, false, rand)
        }
        for (i in 0 until RainConst.SEED_FRAMES) {
            addRain(RainConst.DT_60, sink)
            updateDrops(RainConst.DT_60, sink)
        }
    }

    /** 首屏水珠播种（原型 `resize()` 末尾 `sprinkleBeads(round(W·H/520))`）。 */
    fun seedBeads(sink: RainSink) {
        sink.sprinkleBeads(Math.round(w * h / RainConst.BEAD_SEED_DIV).toInt(), rand)
    }

    // ── golden / 测试观测口 ─────────────────────────────────────────

    internal fun activeCount(): Int = drops.size

    /** 原型 `nextBolt` 的首帧值：`9 + rand·10`（同一随机流，⛔ 顺序在 seed 之后）。 */
    fun initialNextBolt(): Double = RainConst.BOLT_FIRST_A + rand.next() * RainConst.BOLT_FIRST_B

    /** 闪电脉冲衰减（原型 483）：本帧总闪光强度。 */
    fun flashAt(simT: Double, pulses: DoubleArray, count: Int): Double {
        var flash = 0.0
        for (i in 0 until count) {
            val p0 = pulses[i * 2]
            val a = pulses[i * 2 + 1]
            if (simT >= p0) flash += a * exp(-(simT - p0) * RainConst.PULSE_DECAY)
        }
        return flash
    }

    /** 距离工具（测试用；⛔ 渲染路径不要用它，省一次 sqrt）。 */
    fun dist2(x0: Double, y0: Double, x1: Double, y1: Double): Double {
        val dx = x1 - x0
        val dy = y1 - y0
        return dx * dx + dy * dy
    }

    /** 保留给 `wipe` 的判据（避免 `abs` 未使用告警的兜底）。 */
    internal fun withinKill(x: Double, y: Double, cx: Double, cy: Double, r: Double): Boolean =
        abs(x - cx) <= r && abs(y - cy) <= r
}