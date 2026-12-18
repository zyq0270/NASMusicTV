package com.nasmusic.tv.visualizer.forest

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 原型 mulberry32 PRNG 的逐位复刻（与 E57 `LighthouseRandom` 同一算法）。
 *
 * `t += 0x6d2b79f5; e = imul(t ^ t>>>15, 1|t); e = (e + imul(e ^ e>>>7, 61|e)) ^ e; (e ^ e>>>14) / 2^32`
 * 返回值用 Double（`(u >>> 0) / 2^32` 在 Double 下精确）。烘焙必须复刻它，否则贴图不可回归。
 */
internal class ForestCabinRandom(seed: Int) {
    private var state: Int = seed

    fun nextFloat(): Double {
        state += 0x6d2b79f5
        var e = (state xor (state ushr 15)) * (state or 1)
        e = (e + (e xor (e ushr 7)) * (e or 61)) xor e
        val u = (e xor (e ushr 14)).toLong() and 0xFFFF_FFFFL
        return u.toDouble() / 4294967296.0
    }

    fun range(lo: Float, hi: Float): Float = lo + (hi - lo) * nextFloat().toFloat()
    fun range(lo: Double, hi: Double): Double = lo + (hi - lo) * nextFloat()
    fun int(lo: Int, hi: Int): Int = lo + (nextFloat() * (hi - lo + 1)).toInt().coerceAtMost(hi - lo)
    fun pick(list: List<String>): String = list[(nextFloat() * list.size).toInt().coerceAtMost(list.lastIndex)]
    fun chance(p: Float): Boolean = nextFloat() < p
}

/**
 * 18 类程序化贴图的运行时烘焙（零外部资产，方案 §6.1）。
 *
 * 全部用 `android.graphics.Canvas` 绘制；按画质贴图档（HIGH/MED/LOW）缩放尺寸。
 * ⛔ `onExit` 之后不得继续持有 Bitmap：场景上传 GL 后立即 [Result.recycle]。
 */
internal object ForestCabinBakes {

    data class Spec(val name: String, val w: Int, val h: Int)

    /** 18 类贴图的 HIGH 基准尺寸。 */
    val SPECS: List<Spec> = listOf(
        Spec("wood_log", 512, 256),
        Spec("wood_warm", 512, 256),
        Spec("wood_light", 512, 256),
        Spec("wood_beam", 512, 256),
        Spec("wood_walnut", 1024, 256),
        Spec("wood_cut", 256, 256),
        Spec("bark", 192, 384),
        Spec("birch_bark", 256, 512),
        Spec("plaster", 256, 256),
        Spec("stone", 512, 512),
        Spec("window_glow", 256, 320),
        Spec("interior_glow", 256, 384),
        Spec("glow", 128, 128),
        Spec("smoke", 128, 128),
        Spec("foam", 256, 256),
        Spec("mushroom", 128, 128),
        Spec("lily_pad", 256, 256),
        Spec("pine_sprig", 384, 512),
        Spec("birch_leaf", 256, 256),
        Spec("fern", 128, 512),
        Spec("ground", 1536, 1536),
        Spec("sky_equirect", 1024, 512),
    )

    /** 烘焙结果：名称 → Bitmap。 */
    class Result(val bitmaps: Map<String, Bitmap>) {
        private var recycled = false

        /** 释放全部位图（幂等）。 */
        fun recycle() {
            if (recycled) return
            recycled = true
            bitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
        }

        fun isRecycled(): Boolean = recycled

        fun sizeOf(name: String): Pair<Int, Int>? = bitmaps[name]?.let { it.width to it.height }
    }

    /** 某张贴图在当前贴图档下的目标尺寸。 */
    fun scaledSpec(spec: Spec, tier: ForestCabinQuality.TexTier): Pair<Int, Int> {
        val w = ForestCabinQuality.scaled(spec.w, tier).coerceAtLeast(2)
        val h = ForestCabinQuality.scaled(spec.h, tier).coerceAtLeast(2)
        return w to h
    }

    /** 前 [n] 个 PRNG 输出（golden 序列，供单测逐位对拍）。 */
    fun goldenSequence(seed: Int, n: Int): DoubleArray {
        val r = ForestCabinRandom(seed)
        return DoubleArray(n) { r.nextFloat() }
    }

    /** 烘焙全部贴图（GL 线程调用一次；耗时主要在 ground 1536²）。 */
    fun bake(tier: ForestCabinQuality.TexTier): Result {
        val out = HashMap<String, Bitmap>(32)
        fun put(name: String, w: Int, h: Int, draw: (Canvas, Int, Int) -> Unit) {
            val bmp = Bitmap.createBitmap(w.coerceAtLeast(2), h.coerceAtLeast(2), Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            runCatching { draw(c, bmp.width, bmp.height) }.onFailure { c.drawColor(Color.rgb(128, 128, 128)) }
            out[name] = bmp
        }
        fun sz(name: String): Pair<Int, Int> {
            val s = SPECS.first { it.name == name }
            return scaledSpec(s, tier)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // ── 木纹 ×5 ─────────────────────────────────────────────────────
        fun wood(name: String, base: Int, dark: Int, light: Int, hi: Int, seed: Int, knots: Int, lines: Int, vertical: Boolean, banding: Float = 0f) {
            val (w, h) = sz(name)
            put(name, w, h) { c, cw, ch ->
                c.drawColor(base)
                val r = ForestCabinRandom(seed)
                for (i in 0 until lines) {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = r.range(0.6f, 2.6f) * (ch / 256f).coerceAtLeast(0.5f)
                    paint.color = Color.argb((r.range(0.08f, 0.34f) * 255).toInt(), Color.red(dark), Color.green(dark), Color.blue(dark))
                    val p = r.nextFloat().toFloat()
                    if (vertical) {
                        val x = p * cw
                        c.drawLine(x, 0f, x + r.range(-4f, 4f), ch.toFloat(), paint)
                    } else {
                        val y = p * ch
                        c.drawLine(0f, y, cw.toFloat(), y + r.range(-3f, 3f), paint)
                    }
                }
                for (i in 0 until lines / 3) {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = r.range(0.8f, 2.0f) * (ch / 256f).coerceAtLeast(0.5f)
                    paint.color = Color.argb((r.range(0.06f, 0.22f) * 255).toInt(), Color.red(light), Color.green(light), Color.blue(light))
                    val p = r.nextFloat().toFloat()
                    if (vertical) {
                        val x = p * cw
                        c.drawLine(x, 0f, x, ch.toFloat(), paint)
                    } else {
                        val y = p * ch
                        c.drawLine(0f, y, cw.toFloat(), y, paint)
                    }
                }
                for (i in 0 until knots) {
                    val kx = r.range(0.1f, 0.9f) * cw
                    val ky = r.range(0.15f, 0.85f) * ch
                    val rad = r.range(8f, 22f) * (ch / 256f).coerceAtLeast(0.4f)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 2f
                    paint.color = Color.argb(120, Color.red(dark), Color.green(dark), Color.blue(dark))
                    c.drawCircle(kx, ky, rad, paint)
                    c.drawCircle(kx, ky, rad * 0.55f, paint)
                    paint.style = Paint.Style.FILL
                    paint.color = Color.argb(160, Color.red(dark), Color.green(dark), Color.blue(dark))
                    c.drawCircle(kx, ky, rad * 0.2f, paint)
                }
                if (banding > 0f) {
                    paint.style = Paint.Style.FILL
                    for (i in 0 until 6) {
                        paint.color = Color.argb((banding * 40).toInt(), Color.red(hi), Color.green(hi), Color.blue(hi))
                        c.drawRect(0f, ch * i / 6f, cw.toFloat(), ch * i / 6f + ch / 12f, paint)
                    }
                }
            }
        }
        wood("wood_log", 0xffa36d43.toInt(), 0xff603a23.toInt(), 0xffc8925d.toInt(), 0xffe0b47f.toInt(), 101, 3, 105, true)
        wood("wood_warm", 0xffb78050.toInt(), 0xff744829.toInt(), 0xffdba86e.toInt(), 0xfff0ca96.toInt(), 102, 2, 80, true, 0.16f)
        wood("wood_light", 0xffc79562.toInt(), 0xff8c5d3b.toInt(), 0xffe3b985.toInt(), 0xfff4d5a8.toInt(), 103, 0, 72, true, 0.15f)
        wood("wood_beam", 0xff67452f.toInt(), 0xff3c2619.toInt(), 0xff8d6446.toInt(), 0xffa87e5b.toInt(), 104, 1, 86, true)
        wood("wood_walnut", 0xff4b2e21.toInt(), 0xff281812.toInt(), 0xff7b4f39.toInt(), 0xffa16f4f.toInt(), 105, 5, 145, false, 0.3f)

        // ── 木口 ────────────────────────────────────────────────────────
        sz("wood_cut").let { (w, h) ->
            put("wood_cut", w, h) { c, cw, ch ->
                c.drawColor(0xffd9aa72.toInt())
                paint.style = Paint.Style.STROKE
                val cx = cw * 0.5f
                val cy = ch * 0.5f
                for (i in 1..12) {
                    paint.strokeWidth = (i % 3 + 1) * 1.5f * (ch / 256f).coerceAtLeast(0.5f)
                    paint.color = Color.argb(110, 0x9a, 0x6a, 0x40)
                    c.drawCircle(cx, cy, ch * 0.045f * i, paint)
                }
            }
        }

        // ── 树皮 / 桦皮 ─────────────────────────────────────────────────
        sz("bark").let { (w, h) ->
            put("bark", w, h) { c, cw, ch ->
                c.drawColor(0xff6d4c38.toInt())
                val r = ForestCabinRandom(501)
                val cols = listOf(0xff3d2a20.toInt(), 0xff4d3427.toInt(), 0xff8c684d.toInt(), 0xffa48364.toInt())
                paint.style = Paint.Style.STROKE
                for (i in 0 until 220) {
                    paint.strokeWidth = r.range(1f, 4f) * (cw / 192f).coerceAtLeast(0.4f)
                    paint.color = Color.argb((r.range(0.18f, 0.5f) * 255).toInt(), Color.red(cols[i % cols.size]), Color.green(cols[i % cols.size]), Color.blue(cols[i % cols.size]))
                    val x = r.nextFloat().toFloat() * cw
                    val y = r.nextFloat().toFloat() * ch
                    c.drawLine(x, y, x + r.range(-3f, 3f), y + r.range(14f, 48f) * (ch / 384f), paint)
                }
            }
        }
        sz("birch_bark").let { (w, h) ->
            put("birch_bark", w, h) { c, cw, ch ->
                c.drawColor(0xfffaf0e6.toInt())
                val r = ForestCabinRandom(711)
                paint.style = Paint.Style.FILL
                for (i in 0 until 90) {
                    paint.color = Color.argb((r.range(0.35f, 0.85f) * 255).toInt(), 0x2c, 0x2a, 0x27)
                    val y = r.nextFloat().toFloat() * ch
                    val x = r.nextFloat().toFloat() * cw
                    c.drawRect(x, y, x + r.range(6f, 30f) * (cw / 256f), y + r.range(1f, 4f) * (ch / 512f).coerceAtLeast(0.4f), paint)
                }
            }
        }

        // ── 灰泥 / 石材 ─────────────────────────────────────────────────
        sz("plaster").let { (w, h) ->
            put("plaster", w, h) { c, cw, ch ->
                c.drawColor(0xffead8b4.toInt())
                val r = ForestCabinRandom(601)
                paint.style = Paint.Style.FILL
                for (i in 0 until 400) {
                    paint.color = Color.argb((r.range(0.04f, 0.14f) * 255).toInt(), 0x8a, 0x76, 0x58)
                    val x = r.nextFloat().toFloat() * cw
                    val y = r.nextFloat().toFloat() * ch
                    c.drawCircle(x, y, r.range(1f, 4f) * (cw / 256f).coerceAtLeast(0.4f), paint)
                }
            }
        }
        sz("stone").let { (w, h) ->
            put("stone", w, h) { c, cw, ch ->
                c.drawColor(0xff8f8c84.toInt())
                val r = ForestCabinRandom(811)
                val rows = 6
                val rowH = ch / rows.toFloat()
                paint.style = Paint.Style.FILL
                for (row in 0 until rows) {
                    var x = -r.range(0f, cw / 8f)
                    while (x < cw) {
                        val bw = cw / 6f + r.range(-cw / 20f, cw / 20f)
                        val g = 120 + r.range(-18f, 22f).toInt()
                        paint.color = Color.rgb(g + 10, g + 6, g - 4)
                        c.drawRect(x + 2f, row * rowH + 2f, x + bw - 2f, (row + 1) * rowH - 2f, paint)
                        x += bw
                    }
                }
            }
        }

        // ── 窗光 / 室内光 ───────────────────────────────────────────────
        sz("window_glow").let { (w, h) ->
            put("window_glow", w, h) { c, cw, ch ->
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                p.shader = LinearGradient(0f, 0f, 0f, ch.toFloat(), 0xfffff0c8.toInt(), 0xffffb55e.toInt(), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, cw.toFloat(), ch.toFloat(), p)
                val m = Paint().apply { color = 0xff3b1b0c.toInt(); style = Paint.Style.FILL }
                c.drawRect(cw * 0.47f, 0f, cw * 0.53f, ch.toFloat(), m)
                c.drawRect(0f, ch * 0.47f, cw.toFloat(), ch * 0.53f, m)
                c.drawRect(0f, 0f, cw * 0.06f, ch.toFloat(), m)
                c.drawRect(cw * 0.94f, 0f, cw.toFloat(), ch.toFloat(), m)
            }
        }
        sz("interior_glow").let { (w, h) ->
            put("interior_glow", w, h) { c, cw, ch ->
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                p.shader = RadialGradient(cw * 0.5f, ch * 0.6f, ch * 0.7f, 0xffffe2b0.toInt(), 0xff8a3f18.toInt(), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, cw.toFloat(), ch.toFloat(), p)
            }
        }

        // ── 灯晕 / 炊烟 ─────────────────────────────────────────────────
        sz("glow").let { (w, h) ->
            put("glow", w, h) { c, cw, ch ->
                c.drawColor(Color.TRANSPARENT)
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                p.shader = RadialGradient(cw * 0.5f, ch * 0.5f, cw * 0.5f, intArrayOf(0xffffffff.toInt(), 0x99ffffff.toInt(), 0x00ffffff), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
                c.drawCircle(cw * 0.5f, ch * 0.5f, cw * 0.5f, p)
            }
        }
        sz("smoke").let { (w, h) ->
            put("smoke", w, h) { c, cw, ch ->
                c.drawColor(Color.TRANSPARENT)
                val r = ForestCabinRandom(553)
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                for (i in 0 until 16) {
                    val x = cw * (0.5f + r.range(-0.28f, 0.28f))
                    val y = ch * (0.5f + r.range(-0.28f, 0.28f))
                    val rad = cw * r.range(0.12f, 0.3f)
                    p.shader = RadialGradient(x, y, rad, 0x55ffffff, 0x00ffffff, Shader.TileMode.CLAMP)
                    c.drawCircle(x, y, rad, p)
                }
            }
        }

        // ── 泡沫 ────────────────────────────────────────────────────────
        sz("foam").let { (w, h) ->
            put("foam", w, h) { c, cw, ch ->
                c.drawColor(Color.TRANSPARENT)
                val r = ForestCabinRandom(733)
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                for (i in 0 until 26) {
                    val rad = cw * (0.3f + r.range(-0.04f, 0.06f))
                    val a0 = r.range(0f, 6.283f)
                    val sweep = r.range(0.22f, 1.05f)
                    paint.strokeWidth = r.range(2f, 6f) * (cw / 256f).coerceAtLeast(0.4f)
                    paint.color = Color.argb((r.range(0.24f, 0.7f) * 255).toInt(), 240, 255, 250)
                    c.drawArc(cw / 2f - rad, ch / 2f - rad, cw / 2f + rad, ch / 2f + rad, Math.toDegrees(a0.toDouble()).toFloat(), Math.toDegrees(sweep.toDouble()).toFloat(), false, paint)
                }
                paint.style = Paint.Style.FILL
                for (i in 0 until 45) {
                    val ang = r.nextFloat() * Math.PI * 2
                    val rad = r.range(0.2f, 0.44f) * cw
                    paint.color = Color.argb((r.range(0.14f, 0.5f) * 255).toInt(), 250, 255, 250)
                    c.drawCircle(cw / 2f + cos(ang).toFloat() * rad, ch / 2f + sin(ang).toFloat() * rad, r.range(1f, 4f) * (cw / 256f).coerceAtLeast(0.4f), paint)
                }
            }
        }

        // ── 蘑菇伞 / 睡莲叶 ─────────────────────────────────────────────
        sz("mushroom").let { (w, h) ->
            put("mushroom", w, h) { c, cw, ch ->
                c.drawColor(Color.TRANSPARENT)
                paint.style = Paint.Style.FILL
                paint.color = 0xffc94a3c.toInt()
                c.drawCircle(cw * 0.5f, ch * 0.5f, cw * 0.46f, paint)
                val r = ForestCabinRandom(901)
                paint.color = Color.WHITE
                for (i in 0 until 9) {
                    val ang = r.nextFloat() * Math.PI * 2
                    val rad = r.range(0.05f, 0.36f) * cw
                    c.drawCircle(cw * 0.5f + cos(ang).toFloat() * rad, ch * 0.5f + sin(ang).toFloat() * rad, r.range(0.04f, 0.08f) * cw, paint)
                }
            }
        }
        sz("lily_pad").let { (w, h) ->
            put("lily_pad", w, h) { c, cw, ch ->
                c.drawColor(Color.TRANSPARENT)
                paint.style = Paint.Style.FILL
                paint.color = 0xff4e8a56.toInt()
                val cx = cw * 0.5f
                val cy = ch * 0.5f
                val path = android.graphics.Path()
                path.moveTo(cx, cy)
                path.arcTo(cx - cw * 0.48f, cy - ch * 0.48f, cx + cw * 0.48f, cy + ch * 0.48f, 20f, 320f, true)
                path.close()
                c.drawPath(path, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1.5f
                paint.color = Color.argb(120, 180, 220, 160)
                for (i in 0 until 10) {
                    val a = i * Math.PI * 2 / 10
                    c.drawLine(cx, cy, cx + cos(a).toFloat() * cw * 0.45f, cy + sin(a).toFloat() * ch * 0.45f, paint)
                }
            }
        }

        // ── 叶卡：松针 / 桦叶 / 蕨 ───────────────────────────────────────
        sz("pine_sprig").let { (w, h) ->
            put("pine_sprig", w, h) { c, cw, ch ->
                c.drawColor(Color.TRANSPARENT)
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                val r = ForestCabinRandom(1001)
                for (i in 0 until 120) {
                    val y = ch * (0.08f + 0.84f * i / 120f)
                    val x = cw * 0.5f + r.range(-0.2f, 0.2f) * cw
                    paint.strokeWidth = r.range(1.2f, 3.2f) * (cw / 384f).coerceAtLeast(0.4f)
                    paint.color = Color.rgb(40 + r.range(-15f, 25f).toInt(), 96 + r.range(-20f, 30f).toInt(), 62 + r.range(-15f, 20f).toInt())
                    c.drawLine(x, y, x + r.range(-0.34f, 0.34f) * cw, y + r.range(-0.08f, 0.08f) * ch, paint)
                }
            }
        }
        sz("birch_leaf").let { (w, h) ->
            put("birch_leaf", w, h) { c, cw, ch ->
                c.drawColor(Color.TRANSPARENT)
                val r = ForestCabinRandom(1101)
                paint.style = Paint.Style.FILL
                for (i in 0 until 40) {
                    paint.color = Color.rgb(96 + r.range(-20f, 40f).toInt(), 142 + r.range(-25f, 35f).toInt(), 66 + r.range(-15f, 25f).toInt())
                    val x = r.range(0.1f, 0.9f) * cw
                    val y = r.range(0.1f, 0.9f) * ch
                    c.save()
                    c.rotate(r.range(0f, 360f), x, y)
                    c.drawOval(x - cw * 0.09f, y - ch * 0.045f, x + cw * 0.09f, y + ch * 0.045f, paint)
                    c.restore()
                }
            }
        }
        sz("fern").let { (w, h) ->
            put("fern", w, h) { c, cw, ch ->
                c.drawColor(Color.TRANSPARENT)
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeWidth = 2.4f * (cw / 128f).coerceAtLeast(0.5f)
                paint.color = 0xff4f7d47.toInt()
                c.drawLine(cw * 0.5f, ch * 0.98f, cw * 0.5f, ch * 0.05f, paint)
                for (i in 0 until 26) {
                    val y = ch * (0.08f + 0.84f * i / 26f)
                    val len = cw * 0.42f * (1f - i / 30f)
                    paint.strokeWidth = 1.6f * (cw / 128f).coerceAtLeast(0.5f)
                    paint.color = Color.rgb(70 + (i % 5) * 6, 120 + (i % 4) * 7, 66)
                    c.drawLine(cw * 0.5f, y, cw * 0.5f - len, y - ch * 0.03f, paint)
                    c.drawLine(cw * 0.5f, y, cw * 0.5f + len, y - ch * 0.03f, paint)
                }
            }
        }

        // ── 地面（1536² 手绘）───────────────────────────────────────────
        sz("ground").let { (w, h) ->
            put("ground", w, h) { c, cw, ch ->
                c.drawColor(0xff678f54.toInt())
                val r = ForestCabinRandom(4242)
                val n = cw / 1536f
                val bg = Paint(Paint.ANTI_ALIAS_FLAG)
                bg.shader = RadialGradient(cw * 0.53f, ch * 0.45f, cw * 0.57f, intArrayOf(0x5c98b562.toInt(), 0x14669456, 0x47265342), floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, cw.toFloat(), ch.toFloat(), bg)
                val cols = listOf(0xff47764c.toInt(), 0xff58884e.toInt(), 0xff74a05a.toInt(), 0xff86aa60.toInt(), 0xff3d6e4a.toInt(), 0xff99b36b.toInt())
                val blobs = (1150 * (cw / 1536f)).toInt().coerceAtLeast(120)
                for (i in 0 until blobs) {
                    val ang = r.nextFloat() * Math.PI * 2
                    val rad = sqrt(r.nextFloat()).toFloat() * 9.9f * cw / 21.2f
                    val x = cw * 0.5f + cos(ang).toFloat() * rad
                    val y = ch * 0.5f + sin(ang).toFloat() * rad
                    val d = r.range(0.16f, 0.9f) * 80f * n
                    paint.shader = RadialGradient(x, y, d.coerceAtLeast(1f), Color.argb((r.range(0.08f, 0.24f) * 255).toInt(), Color.red(cols[i % cols.size]), Color.green(cols[i % cols.size]), Color.blue(cols[i % cols.size])), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                    c.drawCircle(x, y, d, paint)
                }
                paint.shader = null
                paint.style = Paint.Style.STROKE
                val grassN = (2600 * (cw / 1536f)).toInt().coerceAtLeast(300)
                val gcols = listOf(0xffa4bc75.toInt(), 0xff3f6a46.toInt(), 0xff88aa62.toInt(), 0xffc4c887.toInt(), 0xff2f5b41.toInt(), 0xff6f9956.toInt())
                for (i in 0 until grassN) {
                    val ang = r.nextFloat() * Math.PI * 2
                    val rad = sqrt(r.nextFloat()).toFloat() * 10.05f * cw / 21.2f
                    val x = cw * 0.5f + cos(ang).toFloat() * rad
                    val y = ch * 0.5f + sin(ang).toFloat() * rad
                    val gc = gcols[i % gcols.size]
                    paint.color = Color.argb((r.range(0.1f, 0.36f) * 255).toInt(), Color.red(gc), Color.green(gc), Color.blue(gc))
                    paint.strokeWidth = r.range(0.6f, 1.7f) * n.coerceAtLeast(0.5f)
                    val l = r.range(1.2f, 5.5f) * n
                    c.drawLine(x, y, x + r.range(-l, l), y - l, paint)
                }
                // 池塘底色
                paint.style = Paint.Style.FILL
                val px = cw * 0.5f + (-2.75f / 21.2f) * cw
                val py = ch * 0.5f + (4.95f / 21.2f) * ch
                paint.shader = RadialGradient(px, py, 2.55f / 21.2f * cw, intArrayOf(0xff2e6567.toInt(), 0xff3d7975.toInt(), 0xff588c80.toInt(), 0xff91a17d.toInt()), floatArrayOf(0f, 0.38f, 0.72f, 1f), Shader.TileMode.CLAMP)
                c.save()
                c.translate(px, py)
                c.scale(1f, 1.62f / 2.55f)
                c.drawCircle(0f, 0f, 2.55f / 21.2f * cw, paint)
                c.restore()
                paint.shader = null
                // 暗角
                paint.shader = RadialGradient(cw * 0.5f, ch * 0.5f, cw * 0.475f, intArrayOf(0x00183023, 0x21183023, 0x8014261e.toInt()), floatArrayOf(0f, 0.72f, 1f), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, cw.toFloat(), ch.toFloat(), paint)
                paint.shader = null
            }
        }

        // ── 天空等距柱状（环境反射源）──────────────────────────────────
        sz("sky_equirect").let { (w, h) ->
            put("sky_equirect", w, h) { c, cw, ch ->
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                p.shader = LinearGradient(0f, 0f, 0f, ch.toFloat(), intArrayOf(0xff3978a9.toInt(), 0xff7bb5d1.toInt(), 0xffd2e5de.toInt(), 0xffffe8c1.toInt(), 0xffe9d9bd.toInt(), 0xff8c9b82.toInt(), 0xff455146.toInt()), floatArrayOf(0f, 0.28f, 0.45f, 0.51f, 0.56f, 0.68f, 1f), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, cw.toFloat(), ch.toFloat(), p)
                val sx = cw * 0.7f
                val sy = ch * 0.3f
                p.shader = RadialGradient(sx, sy, ch * 0.34f, intArrayOf(0xfffff9e0.toInt(), 0xfbfff2c9.toInt(), 0x75ffe2ac.toInt(), 0x00ffdcae.toInt()), floatArrayOf(0f, 0.12f, 0.36f, 1f), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, cw.toFloat(), ch.toFloat(), p)
            }
        }

        return Result(out)
    }
}
