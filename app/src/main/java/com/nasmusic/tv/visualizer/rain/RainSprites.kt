package com.nasmusic.tv.visualizer.rain

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.ceil
import kotlin.math.max

/**
 * E58「午夜窗雨」的程序化精灵与静态底图烘焙（原型 146-311）。
 *
 * ⛔ **零外部资产**：原型全部贴图都是 `mk()` + 渐变现场烘出来的，本实现逐段照抄，
 * 一张 PNG 都不进 `assets/`（⇒ 工厂分支不传 `Context`）。
 *
 * ⚠️ 全部方法**只在 `onEnter` / 画幅变化时**调用一次；`drawContent` 里⛔ 不许调它们。
 */
internal object RainSprites {

    /** 原型 `PAL`（原型 167-170）：city 五色 + forest 五色。 */
    val PAL: Array<IntArray> = arrayOf(
        intArrayOf(255, 179, 71),    // 0 amber
        intArrayOf(255, 75, 75),     // 1 red
        intArrayOf(63, 208, 201),    // 2 teal
        intArrayOf(255, 243, 224),   // 3 white
        intArrayOf(255, 217, 160),   // 4 warm
        intArrayOf(111, 220, 140),   // 5 leaf
        intArrayOf(184, 240, 122),   // 6 lime
        intArrayOf(63, 191, 135),    // 7 jade
        intArrayOf(226, 247, 160),   // 8 pale
        intArrayOf(70, 150, 90),     // 9 moss
    )

    /** 颜色名 → PAL 下标（bokeh 表里 `col` 字段用名字存，原型用对象键）。 */
    const val COL_AMBER = 0
    const val COL_RED = 1
    const val COL_TEAL = 2
    const val COL_WHITE = 3
    const val COL_WARM = 4
    const val COL_LEAF = 5
    const val COL_LIME = 6
    const val COL_JADE = 7
    const val COL_PALE = 8
    const val COL_MOSS = 9

    /** `rgba(r, g, b, a)` —— `a` 是原型的 0..1 小数。 */
    private fun rgba(r: Int, g: Int, b: Int, a: Float): Int =
        Color.argb((a.coerceIn(0f, 1f) * 255f).toInt(), r, g, b)

    private fun rgba(rgb: IntArray, a: Float): Int = rgba(rgb[0], rgb[1], rgb[2], a)

    /** 原型 `bokehSprite(rgb)`：128×128，6 个 stop 的径向渐变 + 一层白色高光。 */
    fun bokehSprite(rgb: IntArray): Bitmap {
        val s = RainConst.BOKEH_SPRITE
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = s / 2f
        paint.shader = RadialGradient(
            r, r, r,
            intArrayOf(
                rgba(rgb, 0.5f),
                rgba(rgb, 0.56f),
                rgba(rgb, 0.78f),
                rgba(rgb, 0.62f),
                rgba(rgb, 0.12f),
                rgba(rgb, 0f),
            ),
            floatArrayOf(0f, 0.62f, 0.84f, 0.9f, 0.97f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(r, r, r, paint)

        // 原型 159-164：第二层是**同一路径**上的白色高光（中心偏左上）
        paint.shader = RadialGradient(
            r * 0.8f, r * 0.78f, r,
            intArrayOf(
                rgba(255, 255, 255, 0.14f),
                rgba(255, 255, 255, 0.03f),
                rgba(255, 255, 255, 0f),
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(r, r, r, paint)
        paint.shader = null
        paint.reset()
        return bmp
    }

    /** 原型 `dropSprite`：96×96，暗环 + 顶部压暗 + 底部反光 + 左上高光 + 一道弧线。 */
    fun dropSprite(): Bitmap {
        val s = RainConst.DROP_SPRITE
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = s / 2f
        val full = RectF(0f, 0f, s.toFloat(), s.toFloat())

        // ⛔ 不用 `Canvas.clipPath`：`PhotoTransitionClipGateTest` 的 API 22 hwui SIGSEGV 红线禁止
        //    可执行代码里出现它。原型这里只需要「把 ①②③ 限制在圆内」⇒ 用 **DST_IN 圆形遮罩**
        //    （与 `RainLayers` 的雾合成同一手法，语义等价且走位图混合）。

        // ① 暗环
        paint.shader = RadialGradient(
            r, r * 1.04f, r * 0.15f,
            intArrayOf(
                rgba(0, 0, 0, 0f),
                rgba(0, 0, 0, 0.04f),
                rgba(0, 0, 0, 0.2f),
                rgba(0, 0, 0, 0.5f),
            ),
            floatArrayOf(0f, 0.66f, 0.86f, 1f),
            Shader.TileMode.CLAMP,
        )
        // ⛔ 只画圆内：原型是 `clip` 圆后再 `drawRect`，这里用 `drawCircle` 等价且**不依赖遮罩**
        //    （旧写法整矩形铺渐变、再靠 DST_IN 兜底，缩放后圆外会留一圈黑边）
        c.drawCircle(r, r, r, paint)

        // ② 顶部压暗
        paint.shader = LinearGradient(
            0f, 0f, 0f, s.toFloat(),
            intArrayOf(rgba(0, 0, 0, 0.18f), rgba(0, 0, 0, 0f)),
            floatArrayOf(0f, 0.45f),
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(r, r, r, paint)

        // ③ 底部反光
        // ⚠️ Android 的 `RadialGradient` **没有带 Matrix 的重载**（只有 SweepGradient 有）⇒
        // 用同心近似：原型内圆 (R, 1.62R, .1R) / 外圆 (R, 1.5R, .9R) 的中心只差 0.12R（≈6 px），
        // 取中心 (R, 1.5R)、半径 0.9R，视觉上不可分辨。
        paint.shader = RadialGradient(
            r, r * 1.5f, r * 0.9f,
            intArrayOf(rgba(255, 250, 240, 0.34f), rgba(255, 250, 240, 0f)),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(r, r, r, paint)

        // 圆形遮罩（等价于原型的 `clip` 圆）：把 ①②③ 限制在圆内
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        paint.setXfermode(PorterDuffXfermode(PorterDuff.Mode.DST_IN))
        c.drawCircle(r, r, r, paint)
        paint.setXfermode(null)

        // ④ 左上高光（在圆形遮罩之外单独画，与原型 `restore` 后绘制同序）
        paint.shader = RadialGradient(
            r * 0.66f, r * 0.52f, r * 0.24f,
            intArrayOf(
                rgba(255, 255, 255, 0.95f),
                rgba(255, 255, 255, 0.45f),
                rgba(255, 255, 255, 0f),
            ),
            floatArrayOf(0f, 0.4f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawRect(full, paint)

        // ⑤ 底部弧线
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f
        paint.color = rgba(255, 255, 255, 0.1f)
        val arc = RectF(r - (r - 1.2f), r - (r - 1.2f), r + (r - 1.2f), r + (r - 1.2f))
        c.drawArc(arc, 27f, 126f, false, paint) // .15π → .85π（度）
        paint.reset()
        return bmp
    }

    /** 原型 `beadSprite`：24×24 的三层径向渐变。 */
    fun beadSprite(): Bitmap {
        val s = RainConst.BEAD_SPRITE
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = s / 2f
        val full = RectF(0f, 0f, s.toFloat(), s.toFloat())

        paint.shader = RadialGradient(
            r, r, r,
            intArrayOf(
                rgba(200, 210, 235, 0.06f),
                rgba(150, 160, 190, 0.05f),
                rgba(0, 0, 0, 0.36f),
                rgba(0, 0, 0, 0f),
            ),
            floatArrayOf(0f, 0.6f, 0.82f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawRect(full, paint)

        paint.shader = RadialGradient(
            r * 0.72f, r * 0.64f, r * 0.36f,
            intArrayOf(rgba(255, 255, 255, 0.62f), rgba(255, 255, 255, 0f)),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawRect(full, paint)

        paint.shader = RadialGradient(
            r, r * 1.4f, r * 0.5f,
            intArrayOf(rgba(255, 240, 220, 0.28f), rgba(255, 240, 220, 0f)),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawRect(full, paint)

        paint.shader = null
        paint.reset()
        return bmp
    }

    /** 原型 `brushSprite`：64×64 的黑色径向 alpha（`destination-out` 挖洞用）。 */
    fun brushSprite(): Bitmap {
        val s = RainConst.BRUSH_SPRITE
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = s / 2f
        paint.shader = RadialGradient(
            r, r, r,
            intArrayOf(rgba(0, 0, 0, 1f), rgba(0, 0, 0, 0.92f), rgba(0, 0, 0, 0f)),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawRect(RectF(0f, 0f, s.toFloat(), s.toFloat()), paint)
        paint.shader = null
        paint.reset()
        return bmp
    }

    /**
     * 原型 `noiseTile`：96×96，5% 概率亮点（alpha 20..70），其余（alpha 0..12）。
     *
     * ⚠️ 这是**唯一一处**允许 `Math.random` 语义的贴图：它只决定雾面的颗粒分布，
     * 不参与 golden（golden 只覆盖物理与场景表）⇒ 用独立种子的 [RainRandom]，
     * 保证每次启动纹理一致（视觉可复现），且不污染物理随机流。
     */
    fun noiseTile(): Bitmap {
        val s = RainConst.NOISE_TILE
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val px = IntArray(s * s)
        val rnd = RainRandom(0x4E4F4953) // "NOIS"
        for (i in px.indices) {
            val on = rnd.next() < RainConst.NOISE_ON_P
            val a = if (on) {
                RainConst.NOISE_ON_A + rnd.next() * RainConst.NOISE_ON_RANGE
            } else {
                rnd.next() * RainConst.NOISE_BASE_RANGE
            }
            val g = RainConst.NOISE_GRAY
            px[i] = Color.argb(a.toInt().coerceIn(0, 255), g, g, g)
        }
        bmp.setPixels(px, 0, s, 0, 0, s, s)
        return bmp
    }

    /**
     * 原型 `paintBase(target, kind)`：先画 `BW/7 × BH/7` 的极低分辨率底，再放大回 `BW × BH`
     * ⇒ 「天然失焦的楼群 / 树干」。
     */
    fun baseBitmap(kind: Int, bw: Int, bh: Int): Bitmap {
        val tw = max(8, ceil(bw / RainConst.BASE_DIV.toDouble()).toInt())
        val th = max(8, ceil(bh / RainConst.BASE_DIV.toDouble()).toInt())
        val tmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        val c = Canvas(tmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rnd = RainRandom(if (kind == RainScene.CITY) RainConst.BASE_SEED_CITY else RainConst.BASE_SEED_FOREST)
        val w = tw.toFloat()
        val h = th.toFloat()
        val full = RectF(0f, 0f, w, h)

        paint.shader = if (kind == RainScene.CITY) {
            LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(
                    Color.parseColor("#04060e"),
                    Color.parseColor("#0a0f1f"),
                    Color.parseColor("#161528"),
                    Color.parseColor("#1d1622"),
                ),
                floatArrayOf(0f, 0.45f, 0.78f, 1f),
                Shader.TileMode.CLAMP,
            )
        } else {
            LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(
                    Color.parseColor("#020806"),
                    Color.parseColor("#06140e"),
                    Color.parseColor("#0b2018"),
                    Color.parseColor("#0d2419"),
                ),
                floatArrayOf(0f, 0.5f, 0.82f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(full, paint)
        paint.shader = null

        if (kind == RainScene.CITY) {
            // 原型 256-260：22 栋楼，楼体从 `h·.62` 往上长，并向下延到画外
            for (i in 0 until 22) {
                val bwid = w * (0.04f + rnd.nextFloat() * 0.09f)
                val bhei = h * (0.25f + rnd.nextFloat() * 0.5f)
                val bx = rnd.nextFloat() * w
                paint.color = Color.argb(
                    ((0.5f + rnd.nextFloat() * 0.4f) * 255f).toInt(),
                    (16 + rnd.nextFloat() * 10f).toInt(),
                    (22 + rnd.nextFloat() * 12f).toInt(),
                    (44 + rnd.nextFloat() * 16f).toInt(),
                )
                c.drawRect(bx, h * 0.62f - bhei, bx + bwid, h * 0.62f - bhei + bhei + h, paint)
            }
            // 暖色地平线辉光
            paint.shader = RadialGradient(
                w * 0.45f, h * 1.05f, w * 0.7f,
                intArrayOf(
                    rgba(255, 150, 70, 0.28f),
                    rgba(160, 70, 80, 0.1f),
                    rgba(0, 0, 0, 0f),
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
            c.drawRect(full, paint)
            paint.shader = null
            // 底部压暗带
            paint.color = rgba(6, 8, 16, 0.7f)
            c.drawRect(0f, h * 0.86f, w, h, paint)
        } else {
            // 原型 266-278：绿雾 + 16 根树干 + 底部反光
            paint.shader = RadialGradient(
                w * 0.55f, h * 0.4f, w * 0.6f,
                intArrayOf(rgba(90, 170, 120, 0.16f), rgba(0, 0, 0, 0f)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
            c.drawRect(full, paint)
            paint.shader = null
            for (i in 0 until 16) {
                val twid = w * (0.015f + rnd.nextFloat() * 0.05f)
                val tx = rnd.nextFloat() * w
                paint.color = rgba(1, 5, 3, 0.45f + rnd.nextFloat() * 0.5f)
                c.drawRect(tx, 0f, tx + twid, h, paint)
            }
            paint.shader = LinearGradient(
                0f, h * 0.6f, 0f, h,
                intArrayOf(rgba(120, 180, 150, 0f), rgba(120, 180, 150, 0.12f)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
            c.drawRect(full, paint)
            paint.shader = null
        }

        paint.reset()

        // 放大回 BW × BH（原型 `imageSmoothingQuality = 'high'`）
        val out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val oc = Canvas(out)
        val up = Paint(Paint.FILTER_BITMAP_FLAG)
        oc.drawBitmap(tmp, null, RectF(0f, 0f, bw.toFloat(), bh.toFloat()), up)
        tmp.recycle()
        return out
    }
}