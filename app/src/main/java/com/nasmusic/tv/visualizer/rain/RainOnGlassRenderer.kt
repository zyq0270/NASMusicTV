package com.nasmusic.tv.visualizer.rain

import android.util.Log
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import com.nasmusic.tv.data.model.VisualizerTheme
import com.nasmusic.tv.visualizer.AudioFrame
import com.nasmusic.tv.visualizer.RenderContext
import com.nasmusic.tv.visualizer.renderers.FxFrame
import com.nasmusic.tv.visualizer.renderers.PostFx
import com.nasmusic.tv.visualizer.renderers.RendererFx
import kotlin.math.min

/**
 * E58「午夜窗雨 · rain on glass」渲染器（`VisualizerTheme.RAIN_ON_GLASS`，占位编号 `"58"`）。
 *
 * 原始视觉：`docs/archive/Midnight Window — rain on glass.html`（来源
 * `miaai-lab.github.io/Claude-Opus-5.5-100-HTML-Files/041-rain-on-glass.html`，
 * 原作者 miaai-lab / Claude Opus 5.5 系列）。本实现是**算法重写**，不是 JS 源码搬运，
 * 逐公式出处写在 [RainConst] / [RainPhysics] / [RainScene] 的注释里。
 *
 * ## 画面结构（原型 497-558，逐层 1:1）
 * 1. `bg`：极模糊的静态城市（或森林）+ bokeh 光斑（`ADD`）+ 偶发闪电；
 * 2. `fogBg ∩ fogMask`：雾面被雨滴 / 自动 sweep 挖出洞，每帧缓慢回雾；
 * 3. `beads`：小水珠层，逐帧淡出、随雨滴补种；
 * 4. 雨滴：椭圆里填的是**背景的翻转缩小副本**（`BitmapShader` + 负缩放矩阵）——
 *    ⛔ 这是原型的核心观感，「雨珠里的倒像」不能用单色椭圆替代。
 *
 * ## 频谱（本效果之所以是「频谱效果」，方案 §六）
 * - M1 `sectionEnergy → 雨强`（静音 0.55）、M2 `beat && bassRaw > 0.35 → 额外闪电`、
 *   M3 `spectrum 空间桶 → 光斑亮度`（静音 1.0）、M4 `pulse → sweep 周期`、
 *   M5 `treble → 水珠率`。全部在 [RainAudioMap] 的纯函数里，⛔ 渲染器里没有魔法数。
 *
 * ## D3=B：场景随歌切换
 * `ctx.songId` 的稳定哈希低位决定 city / forest（[RainScene.onSong]），
 * 切换走原型 `sceneMix` 平滑（`onEnter` 直接落到目标，⛔ 不做入场动画）。
 *
 * ## 档位
 * `Tier.ADV` + `needsParticleBudget = false`：900 滴是**常量池**，
 * ⛔ 不读 `ctx.quality.maxParticles`；负担来自 5 类离屏层的像素量，按 [RainQuality] 调。
 */
class RainOnGlassRenderer : RendererFx() {

    override val theme: VisualizerTheme = VisualizerTheme.RAIN_ON_GLASS

    /**
     * 暗角：原型用 CSS `.vignette` 叠一层柔暗角（方案 §B5）。
     *
     * ⚠️ 字面量 `0.30f` 有三重身份（与 E46/E47/E48/E49/E50 同形制）：
     * ① `FxCoverageScanTest` 认定「本效果走了基类后处理」的依据（⚠️ 该测试只扫
     * `renderers` / `photo` 两个根，本类在 `rain/` ⇒ 不参与扫描，字面量仍保留是为了
     * `needsDamageCoalescer` 的账）；
     * ② 脏区合并的输入；③ 静默帧的锚。
     */
    override val postFx = PostFx(vignette = 0.30f)

    // ── 核心部件 ─────────────────────────────────────────────────────
    private val layers = RainLayers()
    private val scene = RainScene()
    private val rand = RainRandom()
    private val drops = RainDrops()
    private val physics = RainPhysics(drops, rand)

    // ── 时基与偶发事件 ────────────────────────────────────────────────
    private var simT = 0.0
    private var flash = 0.0
    private var boltX = 0.5
    private var nextBolt = 0.0
    private var sweepCountdown = 0.0

    /** 闪电脉冲表：`[t0,a0, t1,a1, t2,a2]`（原型 `pulses`，复用不重建）。 */
    private val pulses = DoubleArray(6)
    private var pulseCount = 0

    // ── 帧内状态 ───────────────────────────────────────────────────
    private var booted = false
    private var seeded = false
    private var curQuality: RainQuality? = null
    private var lastPxW = 0
    private var lastPxH = 0
    private var lastDpr = 0.0

    /**
     * 物理 / 池异常只记一次日志（正常路径 ⛔ 不应触发）。
     *
     * ⚠️ 宿主 `VisualizerStage` 对单帧异常的处置是 `catch` + **跳过该帧**
     * （日志 `renderer draw failed, skipped frame`）。若异常源于**已经坏掉的内部状态**，
     * 之后每帧都会重复抛 ⇒ 效果区永久黑（2026-12-11 真机的
     * `ArrayIndexOutOfBoundsException: length=900; index=900` 正是此类）。
     */
    private var physFaultLogged = false

    /** 诊断（切歌取证用）：上一次已记录的 `songId` / 目标场景。 */
    private var diagSongId: String? = null
    private var diagTarget = -1

    /** 上一次处理过的场景切换世代号（`RainScene.epoch`）：变了就做一次性重置。 */
    private var lastSceneEpoch = 0

    /** 本帧的 `AudioFrame`（供 [gainFor] 读取空间桶亮度；帧末置空，⛔ 不跨帧持有）。 */
    private var frameForGain: AudioFrame? = null

    /** 复用结果缓冲（bokeh 的 alpha / radius）。 */
    private val out = DoubleArray(2)

    /**
     * M3 的增益取数口。
     *
     * ⚠️ 必须是**成员字段**而不是 `drawContent` 里的局部 lambda：后者每帧都会捕获
     * `frame` 并生成一个新实例 ⇒ 违反「`drawContent` 零分配」。
     */
    private val gainFor: (Double) -> Double = { x ->
        val f = frameForGain
        if (f == null) 1.0 else RainAudioMap.bokehGain(RainAudioMap.bucketMean(f, x))
    }

    /** 物理层落笔口（一次性创建的匿名对象，⛔ 不逐帧 new）。 */
    private val sink: RainSink = object : RainSink {
        override fun clearBeads(x: Double, y: Double, r: Double) = layers.clearBeads(x, y, r)
        override fun clearFog(x: Double, y: Double, r: Double) = layers.drawClearFog(x, y, r)
        override fun sprinkleBeads(n: Int, rand: RainRandom) = layers.drawSprinkleBeads(n, rand)
    }

    // ── 生命周期 ───────────────────────────────────────────────────

    override fun onEnterContent(ctx: RenderContext) {
        simT = 0.0
        flash = 0.0
        pulseCount = 0
        boltX = 0.5
        booted = false
        seeded = false
        curQuality = null
        lastPxW = 0
        lastPxH = 0
        lastDpr = 0.0
        frameForGain = null
        lastSceneEpoch = 0
        physics.reset()
        // ⚠️ 顺序照抄原型：`nextBolt` 的随机在 `seed()` 之前（原型 449 vs 839）
        nextBolt = physics.initialNextBolt()
        scene.onSong(ctx.songId)
        scene.snapToTarget()
        sweepCountdown = 0.0
    }

    override fun onExitContent() {
        layers.release()
        physics.reset()
        booted = false
        seeded = false
        frameForGain = null
    }

    // ── 每帧 ───────────────────────────────────────────────────────

    override fun DrawScope.drawContent(frame: AudioFrame, ctx: RenderContext, fx: FxFrame) {
        val pxW = size.width.toInt()
        val pxH = size.height.toInt()
        if (pxW <= 0 || pxH <= 0) return

        val quality = RainQuality.of(ctx.quality)
        // 原型 `DPR = min(2, devicePixelRatio)`；Compose 的 density 就是设备像素比
        val dpr = min(quality.dprCap.toDouble(), density.toDouble())
        val sizeChanged = pxW != lastPxW || pxH != lastPxH || dpr != lastDpr
        // ⚠️ 自愈：离屏层若被回收或重建中途失败，`LighthouseX` 之外的 `ready` 会停在 false，
        //    而 `booted` 已为 true、尺寸又没变 ⇒ 下面的重建分支再也不进 ⇒ **效果区永久全黑**。
        //    （真机反馈「播放一段时间后黑屏、界面正常」正是这个形态。）
        if (booted && !layers.ready) {
            booted = false
            seeded = false
        }
        if (!booted || curQuality !== quality || sizeChanged) {
            layers.resize(pxW, pxH, dpr, quality)
            // ⚠️ 原型 `resize()` 会按新画幅等比挪动所有雨滴（`d.x *= sx`）
            physics.resize(layers.w, layers.h, scaleDrops = booted && sizeChanged)
            curQuality = quality
            lastPxW = pxW
            lastPxH = pxH
            lastDpr = dpr
            if (!booted) booted = true
        }

        if (!seeded) {
            // 原型顺序：`resize()`（末尾 `sprinkleBeads`）→ `seed()`
            physics.seedBeads(sink)
            physics.seed(sink)
            seeded = true
            sweepCountdown = nextSweepPeriod(0f)
        }

        val dt = fx.dt.toDouble().coerceIn(0.0, RainConst.DT_MAX)
        simT += dt

        // ── D3=B：场景只由 songId 决定，⛔ 不受音频 / 静音影响 ──
        scene.onSong(ctx.songId)
        // ── 场景切换：一次性重置「跟场景绑定」的画面状态 ──
        //    雾面浓度、玻璃上的雨滴分布、水珠层都是上个场景的产物，不重置会在新场景里留残影。
        //    ⚠️ 按 `epoch` 只做一次，⛔ 不能用每帧条件（过渡期会反复重置，雾永远回不到被挖洞的状态）。
        if (scene.epoch != lastSceneEpoch) {
            lastSceneEpoch = scene.epoch
            layers.resetForScene()
            physics.reset()
        }
        // ── 诊断（切歌取证）：只在 `songId` / 场景变化时打一行，逐帧零分配 ──
        if (scene.to != diagTarget || ctx.songId != diagSongId) {
            diagTarget = scene.to
            diagSongId = ctx.songId
            Log.i(
                "RainOnGlass",
                "scene: songId=$diagSongId from=${scene.from} to=${scene.to} mix=${scene.mix}"
            )
        }
        scene.advance(dt)

        // ── M1 / M5：雨强与水珠率（静音时回落到原型基线）──
        physics.intensity = RainAudioMap.intensity(frame.sectionEnergy)
        physics.beadRateScale = RainAudioMap.beadRateScale(frame.treble)

        // ── 定时闪电（原型 814-817，静音照旧）──
        nextBolt -= dt
        if (nextBolt <= 0.0) {
            nextBolt = RainConst.BOLT_NEXT_A + rand.next() * RainConst.BOLT_NEXT_B
            lightning()
        }
        // ── M2：节拍闪电（额外触发，⛔ 不替换定时闪电）──
        if (RainAudioMap.beatLightning(frame.beat, frame.bassRaw)) lightning()

        // ⚠️ 防御性自愈：池 / 物理若因越界等异常坏掉，宿主只会「跳过该帧」，
        //    画面停在上一帧且**不再恢复**（真机表现为效果区全黑）。这里兜住一次、
        //    重置物理并在下一帧重新播种，保证任何单帧异常都不会打成永久黑。
        //    ⛔ 正常路径不应走到 catch；触发即说明有 bug，日志只打一次。
        try {
            physics.addRain(dt, sink)
            physics.updateDrops(dt, sink)
        } catch (e: RuntimeException) {
            if (!physFaultLogged) {
                physFaultLogged = true
                Log.w(
                    "RainOnGlassRenderer",
                    "physics fault, recovering: ${e.javaClass.simpleName}: ${e.message}",
                    e
                )
            }
            physics.reset()
            seeded = false
            return
        }

        // ── 自动 sweep（原型 Wipe 按钮的 V1 替代，M4 缩短周期）──
        if (physics.isSweeping) {
            physics.runSweep(dt, sink)
        } else {
            sweepCountdown -= dt
            if (sweepCountdown <= 0.0) {
                physics.startSweep()
                sweepCountdown = nextSweepPeriod(frame.pulse)
            }
        }

        flash = physics.flashAt(simT, pulses, pulseCount)

        // ── 三段合成（原型 821-823）──
        frameForGain = frame
        layers.renderBackground(dt, simT, flash, boltX, scene, gainFor, 1.0, rand, out)
        layers.renderFog(dt)
        layers.fadeBeads(dt)
        layers.renderView(drawContext.canvas.nativeCanvas, dt, drops, true)
        frameForGain = null
    }

    // ── 内部 ───────────────────────────────────────────────────────

    /** 原型 `lightning()`（行 450-455）。 */
    private fun lightning() {
        boltX = RainConst.BOLT_X0 + rand.next() * RainConst.BOLT_X_RANGE
        val t = simT
        pulses[0] = t
        pulses[1] = RainConst.PULSE_A0
        pulses[2] = t + RainConst.PULSE_T1
        pulses[3] = RainConst.PULSE_A1
        pulses[4] = t + RainConst.PULSE_T2 + rand.next() * RainConst.PULSE_T2_RANGE
        pulses[5] = RainConst.PULSE_A2
        pulseCount = 3
    }

    /** 下一次自动 sweep 的间隔：`[min,max]` 随机 × M4 的 `1 - 0.35·pulse`。 */
    private fun nextSweepPeriod(pulse: Float): Double {
        val q = curQuality ?: RainQuality.of(com.nasmusic.tv.data.model.VisualQuality.HIGH)
        val span = q.sweepMax - q.sweepMin
        val base = q.sweepMin + rand.next() * span
        return base * RainAudioMap.sweepPeriodScale(pulse)
    }
}