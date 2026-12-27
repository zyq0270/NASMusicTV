package com.nasmusic.tv.ui.theme

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color

/** 0..1 屏幕归一化矩形。 */
data class NormRect(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** getPixels 原始 ARGB 像素表（纯数据，便于纯 JVM 构造测试输入）。 */
data class SampleThumb(val argb: IntArray, val width: Int, val height: Int) {
    init {
        require(width > 0 && height > 0 && argb.size == width * height) { "argb size must equal width*height" }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SampleThumb) return false
        return argb.contentEquals(other.argb) && width == other.width && height == other.height
    }

    override fun hashCode(): Int = 31 * (31 * argb.contentHashCode() + width) + height

    companion object {
        /** 只拷贝像素到新 IntArray，绝不 recycle 传入位图（Coil 内存缓存位图可能被共享）。 */
        fun fromBitmap(b: Bitmap): SampleThumb {
            val w = b.width.coerceAtLeast(1)
            val h = b.height.coerceAtLeast(1)
            val pixels = IntArray(w * h)
            b.getPixels(pixels, 0, w, 0, 0, w, h)
            return SampleThumb(pixels, w, h)
        }
    }
}

/** 单条加权有效颜色样本；颜色必须不透明（alpha = 1）。 */
data class ColorSample(val color: Color, val weight: Float = 1f) {
    init {
        require(color.alpha == 1f) { "ColorSample color must be opaque" }
        require(weight > 0f) { "ColorSample weight must be > 0" }
    }
}

/**
 * 有效颜色样本表（等权或加权均可）。
 * [lumCache] / [totalWeight] 是派生缓存，不参与 data class equals/hashCode。
 */
data class ColorSamples(val samples: List<ColorSample>) {
    val totalWeight: Float = samples.sumOf { it.weight.toDouble() }.toFloat()

    init {
        require(samples.isNotEmpty()) { "samples must not be empty" }
        require(totalWeight > 0f) { "totalWeight must be > 0" }
    }

    val lumCache: FloatArray by lazy(LazyThreadSafetyMode.NONE) {
        FloatArray(samples.size) { i -> relativeLuminance(samples[i].color) }
    }

    /** 16 bin 权重直方图（按亮度 [0,1] 等分 16 格，仅统计展示用）。 */
    fun luminanceHistogram16(): FloatArray {
        val hist = FloatArray(16)
        for (i in samples.indices) {
            val bin = (lumCache[i] * 16f).toInt().coerceIn(0, 15)
            hist[bin] += samples[i].weight
        }
        return hist
    }

    /**
     * 加权 nearest-rank 分位 p∈[0,1]：
     * 按亮度升序累加权重，返回首个满足 cumWeight ≥ max(p, 1e-4) * totalWeight（容差 -1e-5）的样本亮度。
     */
    fun luminancePercentile(p: Float): Float = percentilePair(p).first

    /** 与 [luminancePercentile] 同一 rank 的那个样本颜色（不是另找颜色）。 */
    fun colorAtLuminancePercentile(p: Float): Color = percentilePair(p).second

    private fun percentilePair(p: Float): Pair<Float, Color> {
        val order = samples.indices.sortedBy { lumCache[it] }
        val target = maxOf(p, 1e-4f) * totalWeight
        var cum = 0f
        for (i in order) {
            cum += samples[i].weight
            if (cum >= target - 1e-5f) {
                return lumCache[i] to samples[i].color
            }
        }
        val last = order.last()
        return lumCache[last] to samples[last].color
    }
}

/** 写真歌词区的位置 alpha 剖面参数：horizontal=true 横向清晰锚点 cleanWidthPx/W；false 纵向 cleanHeightPx/H。 */
data class PhotoProfile(val horizontal: Boolean, val anchorFraction: Float)

data class ScrimOverlay(val color: Color, val alpha: Float)

/** 背景统计纯函数层（不依赖 Android Framework / Composable 运行时，仅 Bitmap 读取扩展）。 */
object BackgroundStats {
    const val GRID_COLS = 16
    const val GRID_ROWS = 8
    const val IMMERSIVE_SCRIM_ALPHA = 0.46f
    const val KARAOKE_RGB = 0x0C1222
    const val KARAOKE_ALPHA_TOP = 0xCC / 255f
    const val KARAOKE_ALPHA_MID = 0x99 / 255f

    private val KARAOKE_COLOR = Color(0xFF0C1222)

    fun clamp01(v: Float): Float = v.coerceIn(0f, 1f)

    /** src-over：a = alpha.coerceIn(0,1)，通道 = src*a + dst*(1-a)，输出 alpha=1。 */
    fun srcOver(dst: Color, src: Color, alpha: Float): Color {
        val a = alpha.coerceIn(0f, 1f)
        val keep = 1f - a
        return Color(
            src.red * a + dst.red * keep,
            src.green * a + dst.green * keep,
            src.blue * a + dst.blue * keep,
            1f,
        )
    }

    /** rect 内 16×8 等分格中心（列外层 i、行内层 j：索引 col*8+row，最左列 8 个样本即 subList(0,8)）。 */
    fun gridPoints(rect: NormRect): List<Pair<Float, Float>> {
        val out = ArrayList<Pair<Float, Float>>(GRID_COLS * GRID_ROWS)
        for (i in 0 until GRID_COLS) {
            val x = rect.left + (i + 0.5f) / GRID_COLS.toFloat() * (rect.right - rect.left)
            for (j in 0 until GRID_ROWS) {
                val y = rect.top + (j + 0.5f) / GRID_ROWS.toFloat() * (rect.bottom - rect.top)
                out.add(x to y)
            }
        }
        return out
    }

    fun photoLyricRect(horizontal: Boolean): NormRect =
        if (horizontal) NormRect(0.5f, 0f, 1f, 1f) else NormRect(0f, 0.6f, 1f, 1f)

    fun photoOverlays(profile: PhotoProfile, x: Float, y: Float): List<ScrimOverlay> {
        val anchor = profile.anchorFraction
        if (profile.horizontal) {
            val aDim = 0.6f * clamp01((x - anchor) / (1f - anchor))
            val aCol = 0.60f * clamp01((x - 0.5f) / 0.5f)
            val aBottom = 0.55f * clamp01((y - 0.6f) / 0.4f)
            return listOf(ScrimOverlay(Color.Black, aDim), ScrimOverlay(Color.Black, aCol), ScrimOverlay(Color.Black, aBottom))
        }
        val aDim = 0.6f * clamp01((y - anchor) / (1f - anchor))
        val aBottom = 0.72f * clamp01((y - 0.6f) / 0.4f)
        return listOf(ScrimOverlay(Color.Black, aDim), ScrimOverlay(Color.Black, aBottom))
    }

    fun karaokeOverlays(y: Float): List<ScrimOverlay> {
        val yy = y.coerceIn(0f, 1f)
        val a = if (yy <= 0.5f) {
            KARAOKE_ALPHA_TOP + (KARAOKE_ALPHA_MID - KARAOKE_ALPHA_TOP) * (yy / 0.5f)
        } else {
            KARAOKE_ALPHA_MID + (KARAOKE_ALPHA_TOP - KARAOKE_ALPHA_MID) * ((yy - 0.5f) / 0.5f)
        }
        return listOf(ScrimOverlay(KARAOKE_COLOR, a))
    }

    fun applyScrim(samples: ColorSamples, color: Color, alpha: Float): ColorSamples =
        ColorSamples(samples.samples.map { it.copy(color = srcOver(it.color, color, alpha)) })

    fun immersiveFull(thumb: SampleThumb, accent: Color, screenAspect: Float): ColorSamples {
        val pts = gridPoints(NormRect(0f, 0f, 1f, 1f))
        val list = pts.map { (x, y) ->
            val base = sampleCenterCrop(thumb, x, y, screenAspect)
            val onAccent = srcOver(accent, base, 0.92f)
            srcOver(onAccent, Color.Black, IMMERSIVE_SCRIM_ALPHA)
        }
        return ColorSamples(list.map { ColorSample(it) })
    }

    fun karaokeBand(thumb: SampleThumb, screenAspect: Float, band: NormRect): ColorSamples {
        val pts = gridPoints(band)
        val list = pts.map { (x, y) ->
            val base = sampleCenterCrop(thumb, x, y, screenAspect)
            var c = base
            for (ov in karaokeOverlays(y)) {
                c = srcOver(c, ov.color, ov.alpha)
            }
            c
        }
        return ColorSamples(list.map { ColorSample(it) })
    }

    fun photoField(fieldColors: List<Color>, profile: PhotoProfile): ColorSamples {
        require(fieldColors.size == 6) { "fieldColors must have exactly 6 colors, got ${fieldColors.size}" }
        val pts = gridPoints(photoLyricRect(profile.horizontal))
        val out = ArrayList<ColorSample>(pts.size * fieldColors.size)
        // 格点外层、颜色内层
        for ((x, y) in pts) {
            val overlays = photoOverlays(profile, x, y)
            for (fc in fieldColors) {
                var c = Color(fc.red, fc.green, fc.blue, 1f)
                for (ov in overlays) {
                    c = srcOver(c, ov.color, ov.alpha)
                }
                out.add(ColorSample(c))
            }
        }
        return ColorSamples(out)
    }

    fun singleColor(color: Color, profile: PhotoProfile? = null): ColorSamples {
        val opaque = Color(color.red, color.green, color.blue, 1f)
        val pts = if (profile == null) {
            List(GRID_COLS * GRID_ROWS) { 0f to 0f }
        } else {
            gridPoints(photoLyricRect(profile.horizontal))
        }
        val out = pts.map { (x, y) ->
            var c = opaque
            if (profile != null) {
                for (ov in photoOverlays(profile, x, y)) {
                    c = srcOver(c, ov.color, ov.alpha)
                }
            }
            ColorSample(c)
        }
        return ColorSamples(out)
    }



    internal fun sampleCenterCrop(thumb: SampleThumb, x: Float, y: Float, dstAspect: Float): Color {
        val srcAspect = thumb.width.toFloat() / thumb.height.toFloat()
        val sx: Float
        val sy: Float
        if (srcAspect > dstAspect) {
            sx = (1f - dstAspect / srcAspect) / 2f + x * (dstAspect / srcAspect)
            sy = y
        } else {
            sx = x
            sy = (1f - srcAspect / dstAspect) / 2f + y * (srcAspect / dstAspect)
        }
        val px = (sx * thumb.width).toInt().coerceIn(0, thumb.width - 1)
        val py = (sy * thumb.height).toInt().coerceIn(0, thumb.height - 1)
        val argb = thumb.argb[py * thumb.width + px]
        return Color(((argb shr 16) and 0xFF) / 255f, ((argb shr 8) and 0xFF) / 255f, (argb and 0xFF) / 255f, 1f)
    }
}
