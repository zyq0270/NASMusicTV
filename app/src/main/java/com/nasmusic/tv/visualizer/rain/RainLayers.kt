package com.nasmusic.tv.visualizer.rain

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * E58「午夜窗雨」的**离屏层组**（原型 131-139 的 7 张画布 + 497-558 的三段合成）。
 *
 * ## 层账（⛔ 比例照抄原型，见方案 §2.2）
 * | 层 | 尺寸 | 作用 |
 * |---|---|---|
 * | `bg` | `ceil(W/2) × ceil(H/2)` | 静态底 + bokeh（`ADD`）+ 闪电闪光 |
 * | `tiny` | `max(8, ceil(W/26))` | 给雾层提供「失焦背景」 |
 * | `fogBg` / `fogMask` / `fogComp` | `ceil(W/4) × ceil(H/4)` | 雾底 / 雾遮罩 / 合成结果 |
 * | `beads` | 全分辨率（MEDIUM 半分辨率） | 小水珠层，`DST_OUT` 挖洞 + 逐帧淡出 |
 *
 * ## 混合模式的 Android 等价（方案 §三）
 * `lighter → ADD`、`destination-out → DST_OUT`、`destination-in → DST_IN`、`copy → SRC`。
 * ⚠️ 全部混合**只在软件位图上**发生：主画布（HWUI 硬件画布）上只做 `SRC_OVER` 合成，
 * ⛔ 不在主画布上设 `xferMode`（API 22–25 的硬件路径对 PorterDuff 支持不一致）。
 *
 * ## 零分配
 * `PixelFormat`/`Paint`/`Matrix`/`RectF`/`Shader` 全是字段；`drawContent` 只改它们的值。
 * 每次 `resize` 才重建位图（原型 `resize()` 同样会 `target.width = BW` 重建）。
 */
internal class RainLayers {

    // ── 尺寸（[w]/[h] 是**逻辑**尺寸 = 像素 / dpr，与原型 CSS px 同口径）──
    var pxW = 0
        private set
    var pxH = 0
        private set
    var w = 0.0
        private set
    var h = 0.0
        private set
    var dpr = 1.0
        private set
    var bw = 2
        private set
    var bh = 2
        private set
    var fw = 2
        private set
    var fh = 2
        private set
    var tw = 8
        private set
    var th = 8
        private set
    var beadW = 2
        private set
    var beadH = 2
        private set
    var ready = false
        private set

    // ── 位图与画布 ───────────────────────────────────────────────────
    var bg: Bitmap? = null; private var cBg: Canvas? = null
    /** 每场景一张静态底图（索引 = 场景号；张数由 [RainScene.COUNT] 决定，加场景自动跟上）。 */
    val bases: Array<Bitmap?> = arrayOfNulls(RainScene.COUNT)
    var tiny: Bitmap? = null; private var cTiny: Canvas? = null
    var fogBg: Bitmap? = null; private var cFogBg: Canvas? = null
    var fogMask: Bitmap? = null; private var cFogMask: Canvas? = null
    var fogComp: Bitmap? = null; private var cFogComp: Canvas? = null
    var beads: Bitmap? = null; private var cBeads: Canvas? = null

    /** 闪电竖向渐变（原型 `flashGrad`，尺寸只依赖 `BH`）。 */
    private var flashGrad: Shader? = null
    /** 雾的暖灰渐变（原型 `hazeGrad`，尺寸只依赖 `FH`）。 */
    private var hazeGrad: Shader? = null
    /** 噪点平铺（原型 `noisePat`）。 */
    private var noiseShader: Shader? = null
    /** 闪电斜照光晕（原型每帧新建的径向渐变 ⇒ 这里预烘成位图，⛔ 不每帧 new Shader）。 */
    private var boltGlow: Bitmap? = null

    // ── 精灵（[RainSprites] 烘，本类持有引用便于逐帧 blit）──────────────
    var sprBokeh: Array<Bitmap> = emptyArray(); private set
    var sprDrop: Bitmap? = null; private set
    var sprBead: Bitmap? = null; private set
    var sprBrush: Bitmap? = null; private set

    // ── 复用对象（⛔ 逐帧零分配）──────────────────────────────────────
    private val pOver = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pAdd = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        setXfermode(PorterDuffXfermode(PorterDuff.Mode.ADD))
    }
    private val pDstOut = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        setXfermode(PorterDuffXfermode(PorterDuff.Mode.DST_OUT))
    }
    private val pDstIn = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        setXfermode(PorterDuffXfermode(PorterDuff.Mode.DST_IN))
    }
    private val pSrc = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        setXfermode(PorterDuffXfermode(PorterDuff.Mode.SRC))
    }
    private val pBokeh: Array<Paint> = Array(RainSprites.PAL.size) {
        Paint(Paint.FILTER_BITMAP_FLAG).apply {
            setXfermode(PorterDuffXfermode(PorterDuff.Mode.ADD))
        }
    }
    private val pRefract = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pDrop = Paint(Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint()
    private val dst = RectF()
    private val src = RectF()
    private val matrix = Matrix()
    private val refractMatrix = Matrix()
    private var refractShader: BitmapShader? = null

    // ── 尺寸重建（原型 `resize()`，行 562-599）────────────────────────

    /**
     * 按「像素尺寸 + dpr + 画质」重建全部离屏层。
     *
     * @param newDpr 已由调用方与画质上限取小（`min(quality.dprCap, density)`）
     */
    fun resize(newPxW: Int, newPxH: Int, newDpr: Double, quality: RainQuality) {
        if (newPxW <= 0 || newPxH <= 0) return
        if (ready && newPxW == pxW && newPxH == pxH && newDpr == dpr) {
            // 同尺寸重复调用只更新画质相关的降采样（MEDIUM 的水珠层）
            if (beadW != newPxW / quality.beadDiv) resizeBeads(quality)
            return
        }
        val keepMask = if (ready && fw > 2 && fogMask != null) copyOf(fogMask!!) else null

        pxW = newPxW
        pxH = newPxH
        dpr = newDpr
        w = newPxW / newDpr
        h = newPxH / newDpr
        bw = ceil(w / RainConst.BGS).toInt().coerceAtLeast(2)
        bh = ceil(h / RainConst.BGS).toInt().coerceAtLeast(2)
        fw = ceil(w / RainConst.FOGS).toInt().coerceAtLeast(2)
        fh = ceil(h / RainConst.FOGS).toInt().coerceAtLeast(2)
        tw = max(RainConst.TINY_MIN, ceil(w / RainConst.TINY_DIV).toInt())
        th = max(RainConst.TINY_MIN, ceil(h / RainConst.TINY_DIV).toInt())

        releaseBitmaps()

        bg = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).also { cBg = Canvas(it) }
        tiny = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888).also { cTiny = Canvas(it) }
        fogBg = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888).also { cFogBg = Canvas(it) }
        fogMask = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888).also { cFogMask = Canvas(it) }
        fogComp = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888).also { cFogComp = Canvas(it) }
        resizeBeads(quality)

        // 静态底图：先 1/7 再放大（原型 `paintBase`）；每场景一张
        for (i in 0 until RainScene.COUNT) bases[i] = RainSprites.baseBitmap(i, bw, bh)

        // 精灵：一次烘完（原型 171-240 在模块加载期烘）
        if (sprBokeh.isEmpty()) {
            sprBokeh = Array(RainSprites.PAL.size) { i -> RainSprites.bokehSprite(RainSprites.PAL[i]) }
        }
        if (sprDrop == null) sprDrop = RainSprites.dropSprite()
        if (sprBead == null) sprBead = RainSprites.beadSprite()
        if (sprBrush == null) sprBrush = RainSprites.brushSprite()
        if (boltGlow == null) boltGlow = makeBoltGlow()

        flashGrad = LinearGradient(
            0f, 0f, 0f, bh.toFloat(),
            intArrayOf(
                Color.argb(255, 190, 205, 255),
                Color.argb((0.35f * 255).toInt(), 150, 160, 210),
                Color.argb((0.1f * 255).toInt(), 120, 120, 170),
            ),
            floatArrayOf(0f, 0.6f, 1f),
            Shader.TileMode.CLAMP,
        )
        hazeGrad = LinearGradient(
            0f, 0f, 0f, fh.toFloat(),
            intArrayOf(
                Color.argb((0.13f * 255).toInt(), 120, 135, 170),
                Color.argb((0.1f * 255).toInt(), 150, 130, 140),
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        noiseShader = if (quality.noise) {
            BitmapShader(RainSprites.noiseTile(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        } else {
            null
        }

        // 雾遮罩：尺寸变了就整层回雾；否则沿用旧遮罩（原型 `keep`）
        with(cFogMask!!) {
            drawColor(0, PorterDuff.Mode.CLEAR)
            if (keepMask != null) {
                pOver.alpha = 255
                drawBitmap(keepMask, null, RectF(0f, 0f, fw.toFloat(), fh.toFloat()), pOver)
                keepMask.recycle()
            } else {
                fill.color = Color.argb((RainConst.FOG_INIT_ALPHA * 255).toInt(), 0, 0, 0)
                fill.setXfermode(null)
                drawRect(0f, 0f, fw.toFloat(), fh.toFloat(), fill)
            }
        }

        // 雨滴折射用的 shader（⚠️ 每次 resize 重建：BitmapShader 绑定的是某一张 bg 实例）
        refractShader = BitmapShader(bg!!, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        pRefract.shader = refractShader
        ready = true
    }

    private fun resizeBeads(quality: RainQuality) {
        val targetW = max(2, pxW / quality.beadDiv)
        val targetH = max(2, pxH / quality.beadDiv)
        if (beads != null && beadW == targetW && beadH == targetH) return
        beads?.recycle()
        beadW = targetW
        beadH = targetH
        beads = Bitmap.createBitmap(beadW, beadH, Bitmap.Config.ARGB_8888)
        cBeads = Canvas(beads!!)
    }

    private fun makeBoltGlow(): Bitmap {
        val s = 256
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            s / 2f, s / 2f, s / 2f,
            intArrayOf(Color.argb(204, 200, 215, 255), Color.argb(0, 200, 215, 255)),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(s / 2f, s / 2f, s / 2f, p)
        return bmp
    }

    private fun copyOf(b: Bitmap): Bitmap = Bitmap.createBitmap(b)

    fun release() {
        releaseBitmaps()
        ready = false
    }

    /**
     * 换场景时把**跟场景绑定**的图层重置到「全新初始态」。
     *
     * 只重置画面状态，⛔ 不碰全局时钟与音频调制：
     * 1. 雾遮罩整层回到 [RainConst.FOG_INIT_ALPHA]（与首次 `resize` 铺满的口径一致）；
     * 2. 水珠层清空（旧场景的水珠不该留在新场景的玻璃上）；
     * 3. 立即重合成 [fogComp]，否则第一帧仍是上一个场景的雾。
     *
     * ⚠️ 必须**在切换的那一帧调用一次**（渲染器按 `RainScene.epoch` 判断），
     *    ⛔ 不能每帧调：整层 `CLEAR` + 重画会让雾永远回不到「被雨滴挖出洞」的状态。
     */
    fun resetForScene() {
        val mask = fogMask ?: return
        val bgFog = fogBg ?: return
        val comp = fogComp ?: return
        val cc = cFogMask ?: return
        val compC = cFogComp ?: return

        // ① 雾遮罩整层回雾
        cc.drawColor(0, PorterDuff.Mode.CLEAR)
        fill.shader = null
        fill.setXfermode(null)
        fill.alpha = 255
        fill.color = Color.argb((RainConst.FOG_INIT_ALPHA * 255).toInt(), 0, 0, 0)
        cc.drawRect(0f, 0f, fw.toFloat(), fh.toFloat(), fill)

        // ② 水珠层清空
        cBeads?.drawColor(0, PorterDuff.Mode.CLEAR)

        // ③ 立即重合成，保证切换后的第一帧就是「满雾」
        compC.drawColor(0, PorterDuff.Mode.CLEAR)
        pOver.alpha = 255
        pOver.setXfermode(null)
        drawFull(compC, bgFog, fw.toFloat(), fh.toFloat(), pSrc)
        drawFull(compC, mask, fw.toFloat(), fh.toFloat(), pDstIn)
    }

    private fun releaseBitmaps() {
        for (b in listOfNotNull(
            bg, tiny, fogBg, fogMask, fogComp, beads, boltGlow,
        )) {
            if (!b.isRecycled) b.recycle()
        }
        for (b in bases) if (b != null && !b.isRecycled) b.recycle()
        bases.fill(null)
        bg = null; tiny = null
        fogBg = null; fogMask = null; fogComp = null; beads = null; boltGlow = null
        cBg = null; cTiny = null; cFogBg = null; cFogMask = null; cFogComp = null; cBeads = null
        refractShader = null
        pRefract.shader = null
    }

    // ── RainSink（物理层落笔口，原型 `clearAt` / `sprinkleBeads`）──────

    /**
     * 水珠层挖洞（原型 `clearAt` 的 `bdx` 分支）。
     *
     * ⚠️ 坐标是**逻辑**坐标（`= 像素 / dpr`），而水珠层是像素位图；MEDIUM 档它还是半分辨率
     * （`beadDiv = 2`）⇒ 绘制前要一次 `scale(beadW/pxW · dpr)`，不是 1:1。
     */
    fun clearBeads(x: Double, y: Double, r: Double) {
        val c = cBeads ?: return
        val b = sprBrush ?: return
        c.save()
        c.scale(
            (beadW.toDouble() / pxW * dpr).toFloat(),
            (beadH.toDouble() / pxH * dpr).toFloat(),
        )
        dst.set((x - r).toFloat(), (y - r).toFloat(), (x + r).toFloat(), (y + r).toFloat())
        c.drawBitmap(b, null, dst, pDstOut)
        c.restore()
    }

    /** 雾遮罩挖洞（原型 `fmx` 分支：坐标已是雾空间）。 */
    fun drawClearFog(x: Double, y: Double, r: Double) {
        val c = cFogMask ?: return
        val b = sprBrush ?: return
        dst.set((x - r).toFloat(), (y - r).toFloat(), (x + r).toFloat(), (y + r).toFloat())
        c.drawBitmap(b, null, dst, pDstOut)
    }

    /** 播种水珠（原型 `sprinkleBeads`）。 */
    fun drawSprinkleBeads(n: Int, rand: RainRandom) {
        val c = cBeads ?: return
        val b = sprBead ?: return
        c.save()
        c.scale(
            (beadW.toDouble() / pxW * dpr).toFloat(),
            (beadH.toDouble() / pxH * dpr).toFloat(),
        )
        for (i in 0 until n) {
            // ⚠️ 随机调用顺序照抄原型：半径 → alpha → x → y（⛔ 不重排）
            val r = RainConst.BEAD_R0 +
                rand.next().pow(RainConst.BEAD_RK) * RainConst.BEAD_RS
            pOver.alpha = ((RainConst.BEAD_A0 + rand.next() * RainConst.BEAD_A1) * 255).toInt()
            val bx = rand.next() * w
            val by = rand.next() * h
            dst.set((bx - r).toFloat(), (by - r).toFloat(), (bx + r).toFloat(), (by + r).toFloat())
            c.drawBitmap(b, null, dst, pOver)
        }
        pOver.alpha = 255
        c.restore()
    }

    /** 水珠层逐帧淡出（原型 523-527）。 */
    fun fadeBeads(dt: Double) {
        val c = cBeads ?: return
        fill.setXfermode(PorterDuffXfermode(PorterDuff.Mode.DST_OUT))
        fill.color = Color.argb((min(1.0, dt * RainConst.BEAD_FADE) * 255).toInt(), 0, 0, 0)
        c.drawRect(0f, 0f, beadW.toFloat(), beadH.toFloat(), fill)
        fill.setXfermode(null)
    }

    /**
     * 把位图铺满目标矩形。
     *
     * ⛔ 每帧路径上**不许 new `RectF`**（`RenderContext` 的零分配红线）：统一复用 [dst]。
     * 安全前提：每次 `drawBitmap` 都立即消费矩形，没有跨调用的持有。
     */
    private fun drawFull(c: Canvas, bmp: Bitmap, w: Float, h: Float, paint: Paint) {
        dst.set(0f, 0f, w, h)
        c.drawBitmap(bmp, null, dst, paint)
    }

    // ── 背景合成（原型 `renderBackground`）───────────────────────────

    fun renderBackground(
        dt: Double,
        simT: Double,
        flash: Double,
        boltX: Double,
        scene: RainScene,
        gainFor: (Double) -> Double,
        drift: Double,
        rand: RainRandom,
        out: DoubleArray,
    ) {
        val c = cBg ?: return
        val fromBmp = bases[scene.from] ?: return
        pOver.alpha = 255
        pOver.setXfermode(null)
        drawFull(c, fromBmp, bw.toFloat(), bh.toFloat(), pOver)
        // 交叉期才叠目标底图；稳态（from == to、mix = 1）只画一张，⛔ 不做无意义的整屏合成
        val crossing = scene.from != scene.to && scene.mix > 0.001
        if (crossing) {
            val toBmp = bases[scene.to] ?: return
            pOver.alpha = (scene.mix * 255).toInt().coerceIn(0, 255)
            drawFull(c, toBmp, bw.toFloat(), bh.toFloat(), pOver)
            pOver.alpha = 255
        }

        // bokeh：ADD 叠加（原型 `lighter`）。权重走 `RainScene.fromWeight / toWeight`：
        // ⚠️ 稳态（from == to）**必须**给 1.0 —— 若直接用 `1 - mix`，mix 收敛到 1 后权重变 0，
        //    而 to 组又因 `crossing == false` 被跳过 ⇒ 灯光整层消失；且 `stepSet` 的
        //    `weight < 0.002` 早退会让该组 `lvl` / 闪烁状态也停止推进。
        stepSet(c, scene, scene.bokehOf(scene.from), scene.fromWeight, dt, simT, gainFor, drift, rand, out)
        if (crossing) {
            stepSet(c, scene, scene.bokehOf(scene.to), scene.toWeight, dt, simT, gainFor, drift, rand, out)
        }

        // 闪电：竖向渐变整屏 + 斜照光晕（原型 484-493，仍在 `lighter` 下）
        if (flash > 0.01) {
            pAdd.alpha = (min(1.0, flash * RainConst.FLASH_ALPHA_FILL) * 255).toInt().coerceIn(0, 255)
            fill.shader = flashGrad
            fill.alpha = pAdd.alpha
            fill.setXfermode(PorterDuffXfermode(PorterDuff.Mode.ADD))
            c.drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), fill)
            fill.shader = null
            fill.setXfermode(null)
            fill.alpha = 255

            val glow = boltGlow
            if (glow != null) {
                pAdd.alpha = (min(1.0, flash * RainConst.FLASH_ALPHA_BOLT) * 255).toInt().coerceIn(0, 255)
                val r = bh * 0.9
                val cx = boltX * bw
                dst.set((cx - r).toFloat(), (-r).toFloat(), (cx + r).toFloat(), r.toFloat())
                c.drawBitmap(glow, null, dst, pAdd)
            }
            pAdd.alpha = 255
        }
    }

    private fun stepSet(
        c: Canvas,
        scene: RainScene,
        list: ArrayList<Bokeh>,
        weight: Double,
        dt: Double,
        simT: Double,
        gainFor: (Double) -> Double,
        drift: Double,
        rand: RainRandom,
        out: DoubleArray,
    ) {
        if (weight < 0.002) return
        for (i in list.indices) {
            val b = list[i]
            scene.step(b, dt, simT, weight, bh, gainFor(b.x), drift, rand, out)
            val alpha = out[0]
            if (alpha <= 0.0) continue
            val radius = out[1]
            val paint = pBokeh[b.col]
            paint.alpha = (alpha * 255).toInt().coerceIn(0, 255)
            val cx = b.x * bw
            dst.set(
                (cx - radius).toFloat(), (b.y * bh - radius).toFloat(),
                (cx + radius).toFloat(), (b.y * bh + radius).toFloat(),
            )
            c.drawBitmap(sprBokeh[b.col], null, dst, paint)
        }
    }

    // ── 雾层（原型 `renderFog`，行 497-519）─────────────────────────

    fun renderFog(dt: Double) {
        val mask = cFogMask ?: return
        val tinyC = cTiny ?: return
        val fogC = cFogBg ?: return
        val compC = cFogComp ?: return

        // ① 回雾
        mask.drawColor(Color.argb((min(1.0, dt * RainConst.FOG_REFILL) * 255).toInt(), 0, 0, 0))
        // ② tiny ← bg（`copy`）
        val bgBmp = bg ?: return
        tinyC.drawColor(0, PorterDuff.Mode.CLEAR)
        pSrc.alpha = 255
        drawFull(tinyC, bgBmp, tw.toFloat(), th.toFloat(), pSrc)
        val tinyBmp = tiny ?: return
        // ③ fogBg ← tiny（`copy`），再 lighter 放大 .03 边，再 haze，再噪点
        fogC.drawColor(0, PorterDuff.Mode.CLEAR)
        drawFull(fogC, tinyBmp, fw.toFloat(), fh.toFloat(), pSrc)
        pAdd.alpha = (RainConst.FOG_BLEED_ALPHA * 255).toInt()
        dst.set(
            (-fw * RainConst.FOG_BLEED).toFloat(), (-fh * RainConst.FOG_BLEED).toFloat(),
            (fw * (1 + RainConst.FOG_BLEED)).toFloat(), (fh * (1 + RainConst.FOG_BLEED)).toFloat(),
        )
        fogC.drawBitmap(tinyBmp, null, dst, pAdd)
        pAdd.alpha = 255
        fill.setXfermode(null)
        fill.alpha = 255
        fill.shader = hazeGrad
        fogC.drawRect(0f, 0f, fw.toFloat(), fh.toFloat(), fill)
        fill.shader = null
        val noise = noiseShader
        if (noise != null) {
            fill.shader = noise
            fill.alpha = (RainConst.NOISE_ALPHA * 255).toInt()
            fogC.drawRect(0f, 0f, fw.toFloat(), fh.toFloat(), fill)
            fill.shader = null
            fill.alpha = 255
        }
        // ④ fogComp ← fogBg ∩ fogMask
        compC.drawColor(0, PorterDuff.Mode.CLEAR)
        drawFull(compC, fogBg ?: return, fw.toFloat(), fh.toFloat(), pSrc)
        drawFull(compC, fogMask ?: return, fw.toFloat(), fh.toFloat(), pDstIn)
    }

    // ── 最终合成（原型 `renderView`，行 522-558）────────────────────

    fun renderView(canvas: Canvas, dt: Double, drops: RainDrops, indoor: Boolean) {
        if (!ready) return
        // ⚠️ 缺层时**降级绘制**而不是整帧 return：旧写法任一离屏层为 null 就整帧不画，
        //    表现是「效果区全黑且不再恢复」。这里保证 bg 缺失时至少清一层底色、其余层单独可用。
        val bgBmp = bg
        val compBmp = fogComp
        val beadBmp = beads

        // ① 主画布：bg（放大到像素）→ 雾合成（α .93）→ 水珠层（1:1）
        canvas.save()
        pOver.setXfermode(null)
        pOver.alpha = 255
        if (bgBmp != null) {
            drawFull(canvas, bgBmp, pxW.toFloat(), pxH.toFloat(), pOver)
        } else {
            fill.setXfermode(null)
            fill.shader = null
            fill.color = Color.BLACK
            canvas.drawRect(0f, 0f, pxW.toFloat(), pxH.toFloat(), fill)
        }
        if (compBmp != null) {
            pOver.alpha = (RainConst.FOG_COMP_ALPHA * 255).toInt()
            drawFull(canvas, compBmp, pxW.toFloat(), pxH.toFloat(), pOver)
            pOver.alpha = 255
        }
        if (beadBmp != null) {
            drawFull(canvas, beadBmp, pxW.toFloat(), pxH.toFloat(), pOver)
        }

        // ② 雨滴：折射椭圆（背景翻转缩小副本）+ 高光精灵
        canvas.scale(dpr.toFloat(), dpr.toFloat())
        val shader = refractShader
        val inv = 1.0 / RainConst.K
        for (i in 0 until drops.size) {
            val s = drops.order[i]
            if (drops.dead[s]) continue
            val d = drops.r[s]
            val stretch = if (drops.moving[s]) {
                min(RainConst.STRETCH_MAX, 1.0 + drops.vy[s] / RainConst.STRETCH_VREF)
            } else {
                1.0
            }
            val rx = d / sqrt(stretch)
            val ry = d * stretch
            val cx = drops.x[s]
            val cy = drops.y[s]
            if (shader != null && d > RainConst.REFRACT_MIN_R) {
                refractMatrix.setScale(
                    (-RainConst.BGS * inv).toFloat(),
                    (-RainConst.BGS * inv / stretch).toFloat(),
                )
                refractMatrix.postTranslate(
                    (cx * (1.0 + inv)).toFloat(),
                    (cy * (1.0 + inv / stretch)).toFloat(),
                )
                shader.setLocalMatrix(refractMatrix)
                dst.set((cx - rx).toFloat(), (cy - ry).toFloat(), (cx + rx).toFloat(), (cy + ry).toFloat())
                canvas.drawOval(dst, pRefract)
            }
            val spr = sprDrop
            if (spr != null) {
                dst.set((cx - rx).toFloat(), (cy - ry).toFloat(), (cx + rx).toFloat(), (cy + ry).toFloat())
                canvas.drawBitmap(spr, null, dst, pDrop)
            }
        }
        canvas.restore()
        if (indoor) {
            // 保留参数位：`indoor` 预留给后续「室内灯反射」扩展（当前恒 true，零分支成本）
        }
    }
}