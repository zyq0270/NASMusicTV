package com.nasmusic.tv.ui.components

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import coil.Coil
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Random
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * 写真档「边缘泛化」：整页合成一张图（方案 §5.8 / §13.7）。
 *
 * 2026-12-13 20:56 真机复测后改为**单张全屏合成图**：
 *  - 左段：原图按清晰层同缩放/同偏移绘制，向右多画 16dp 作为接缝重叠区；
 *  - 右段：右缘/下缘 30% 区域 → 1/48（电视 1/64）下采样 → 翻转贴到锚点外侧；
 *  - 末端叠 0.60 暗化。
 *
 * 这样屏幕上只有一张 Image：没有两个 Composable 的 1px 拼接误差，
 * 接缝处左侧是原图、右侧是「照片最后一列」放大，颜色连续，线消失。
 *
 * ⛔ 不依赖 API31+ 的 RenderEffect / Modifier.blur：主力电视是 API 22。
 * ⛔ 不铺整图（会把脸拉宽）；⛔ 不做 8dp 细条补丁。
 */

/** 边缘泛化参数（方案 §5.8.0）。 */
data class EdgeFadePolicy(
    /** 深糊倍数：48 = 1/48；电视 64 = 1/64（对标封面模式 40dp blur 的强度）。 */
    val farDownscale: Int = 48,
    /** 远端暗化峰值（0–1）。 */
    val dimEnd: Float = 0.6f,
    /** 低端标记（电视 / 内存紧张）。 */
    val lowEnd: Boolean = false,
) {
    companion object {
        val Default = EdgeFadePolicy()
        val TvLowEnd = EdgeFadePolicy(farDownscale = 64, lowEnd = true)
    }
}

/** 合成结果：整页一张图 + 清晰区尺寸（供 overlay 定位）。 */
data class EdgeBackdrop(
    /** 全屏合成图：左段原图 + 右段深糊泛化。 */
    val composite: ImageBitmap,
    /** 清晰区可见宽度（px）。横屏有效。 */
    val cleanWidthPx: Int,
    /** 清晰区可见高度（px）。竖屏有效。 */
    val cleanHeightPx: Int,
    /** 生成色场的 6 个代表色（sRGB 不透明 Compose Color）。 */
    val fieldColors: List<ComposeColor>,
)

/**
 * 合成图缓存（横竖屏 / 不同尺寸各一份，容量 2）。
 *
 * ⛔ 刻意**不做** `entryRemoved` 回收：被淘汰的条目可能仍被某个舞台实例持有（同一 URL 在
 * 横屏与竖屏各合成一份），主动 `recycle()` 会导致后续绘制报「trying to use a recycled
 * bitmap」崩溃。内存紧张时只清空缓存表（[edgeBackdropTrimHook]）、不回收位图 —— 已交给
 * 舞台的引用继续有效，无人持有的条目由 GC 自然回收。
 */
private val edgeBackdropCache = object : LruCache<String, EdgeBackdrop>(2) {}

/** 是否已注册 [edgeBackdropTrimHook]（进程级只注册一次）。 */
private val edgeBackdropTrimHookInstalled = AtomicBoolean(false)

/**
 * `onTrimMemory` / `onLowMemory` 联动：内存受限设备（minSdk 22 电视）上释放缓存引用。
 *
 * 只 `evictAll()`、⛔ 不遍历回收位图 —— 理由见 [edgeBackdropCache]。
 */
private val edgeBackdropTrimHook = object : ComponentCallbacks2 {
    override fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            edgeBackdropCache.evictAll()
        }
    }

    override fun onLowMemory() {
        edgeBackdropCache.evictAll()
    }

    override fun onConfigurationChanged(newConfig: Configuration) = Unit
}

/** 首次合成前注册进程级内存回调（重复调用幂等）。 */
private fun ensureEdgeBackdropTrimHook(context: Context) {
    if (edgeBackdropTrimHookInstalled.compareAndSet(false, true)) {
        context.applicationContext.registerComponentCallbacks(edgeBackdropTrimHook)
    }
}

/**
 * 生成整页合成图（纯函数，可单测）。
 *
 * @param src 源图
 * @param targetW/targetH 屏幕尺寸（全屏）
 * @param cleanExtentPx 清晰区在屏幕上的可见宽（横屏）或高（竖屏）
 */
fun buildEdgeBackdrop(
    src: Bitmap,
    targetW: Int,
    targetH: Int,
    cleanExtentPx: Int,
    orientation: PhotoOrientation,
    pxPerDp: Float,
    seed: Int = 0,
    policy: EdgeFadePolicy = EdgeFadePolicy.Default,
): BuiltEdgeBackdrop {
    require(targetW > 0 && targetH > 0) { "target size must be positive" }
    val horizontal = orientation == PhotoOrientation.Horizontal
    val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val anchor = cleanExtentPx.coerceIn(0, if (horizontal) targetW else targetH)
    val overlap = (16f * pxPerDp).toInt().coerceAtLeast(1)
    val far = policy.farDownscale.coerceAtLeast(2)
    var palette: IntArray? = null

    if (horizontal) {
        val scale = targetH.toFloat() / src.height
        val drawnW = (src.width * scale).toInt().coerceAtLeast(1)
        // 左段：原图同缩放/同偏移，向右多画 16dp 作为接缝重叠
        canvas.save()
        canvas.clipRect(0, 0, (anchor + overlap).coerceAtMost(targetW), targetH)
        canvas.drawBitmap(src, null, Rect(0, 0, drawnW, targetH), paint)
        canvas.restore()

        // 右段：多色噪声云（取写真 6 色 + 随机权重 + 双线性放大），完全无结构
        val anchorSrcX = (anchor / scale).toInt().coerceIn(0, src.width - 1)
        val destW = (targetW - anchor).coerceAtLeast(1)
        val field = buildColorField(src, destW, targetH, seed, horizontal = true)
        palette = field.palette
        canvas.drawBitmap(field.bitmap, null, Rect(anchor, 0, targetW, targetH), paint)
        field.bitmap.recycle()
        // 接缝：32dp 内用锚点列原像素渐变覆盖，首列 == 清晰层末列
        val seamPx = (32f * pxPerDp).toInt().coerceAtLeast(1)
        val column = Bitmap.createBitmap(src, anchorSrcX, 0, 1, src.height)
        val layer = canvas.saveLayer(
            anchor.toFloat(), 0f, (anchor + seamPx).toFloat(), targetH.toFloat(), null,
        )
        canvas.drawBitmap(column, null, Rect(anchor, 0, anchor + seamPx, targetH), paint)
        val mask = Paint().apply {
            shader = LinearGradient(
                anchor.toFloat(), 0f, (anchor + seamPx).toFloat(), 0f,
                Color.WHITE, Color.TRANSPARENT, Shader.TileMode.CLAMP,
            )
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        canvas.drawRect(anchor.toFloat(), 0f, (anchor + seamPx).toFloat(), targetH.toFloat(), mask)
        canvas.restoreToCount(layer)
        column.recycle()
    } else {
        val scale = targetW.toFloat() / src.width
        val drawnH = (src.height * scale).toInt().coerceAtLeast(1)
        canvas.save()
        canvas.clipRect(0, 0, targetW, (anchor + overlap).coerceAtMost(targetH))
        canvas.drawBitmap(src, null, Rect(0, 0, targetW, drawnH), paint)
        canvas.restore()

        val anchorSrcY = (anchor / scale).toInt().coerceIn(0, src.height - 1)
        val destH = (targetH - anchor).coerceAtLeast(1)
        val field = buildColorField(src, targetW, destH, seed, horizontal = false)
        palette = field.palette
        canvas.drawBitmap(field.bitmap, null, Rect(0, anchor, targetW, targetH), paint)
        field.bitmap.recycle()
        val seamPx = (32f * pxPerDp).toInt().coerceAtLeast(1)
        val row = Bitmap.createBitmap(src, 0, anchorSrcY, src.width, 1)
        val layer = canvas.saveLayer(
            0f, anchor.toFloat(), targetW.toFloat(), (anchor + seamPx).toFloat(), null,
        )
        canvas.drawBitmap(row, null, Rect(0, anchor, targetW, anchor + seamPx), paint)
        val mask = Paint().apply {
            shader = LinearGradient(
                0f, anchor.toFloat(), 0f, (anchor + seamPx).toFloat(),
                Color.WHITE, Color.TRANSPARENT, Shader.TileMode.CLAMP,
            )
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        canvas.drawRect(0f, anchor.toFloat(), targetW.toFloat(), (anchor + seamPx).toFloat(), mask)
        canvas.restoreToCount(layer)
        row.recycle()
    }

    // 暗化：从锚点到末端 0 → dimEnd；左段 alpha=0，不压人像
    val dimAlpha = (policy.dimEnd.coerceIn(0f, 1f) * 255f).toInt()
    val dim = Paint().apply {
        shader = if (horizontal) {
            LinearGradient(
                anchor.toFloat(), 0f, targetW.toFloat(), 0f,
                Color.TRANSPARENT, Color.argb(dimAlpha, 0, 0, 0), Shader.TileMode.CLAMP,
            )
        } else {
            LinearGradient(
                0f, anchor.toFloat(), 0f, targetH.toFloat(),
                Color.TRANSPARENT, Color.argb(dimAlpha, 0, 0, 0), Shader.TileMode.CLAMP,
            )
        }
    }
    canvas.drawRect(0f, 0f, targetW.toFloat(), targetH.toFloat(), dim)

    val colors6 = requireNotNull(palette).map { ComposeColor(0xFF000000.toInt() or (it and 0x00FFFFFF)) }
    return BuiltEdgeBackdrop(bitmap = out, fieldColors = colors6)
}

/** buildEdgeBackdrop 的合成结果：整页位图 + 6 个代表色（供歌词选色统计）。 */
data class BuiltEdgeBackdrop(val bitmap: Bitmap, val fieldColors: List<ComposeColor>)

/**
 * 解码当前写真并生成整页合成图，按 `url+方向+尺寸` 缓存 2 份。
 */
@Composable
fun rememberEdgeBackdrop(
    url: String?,
    screenWpx: Int,
    screenHpx: Int,
    orientation: PhotoOrientation,
    edgeFraction: Float,
    isTv: Boolean,
    pxPerDp: Float,
): EdgeBackdrop? {
    val context = LocalContext.current
    val policy = if (isTv) EdgeFadePolicy.TvLowEnd else EdgeFadePolicy.Default
    // 进程级注册一次：内存紧张时清空合成图缓存（只放引用、不 recycle）。
    remember(context) { ensureEdgeBackdropTrimHook(context) }
    val state = produceState<EdgeBackdrop?>(
        initialValue = null,
        url, screenWpx, screenHpx, orientation, edgeFraction, isTv,
    ) {
        val target = url?.takeIf { it.isNotBlank() }
        if (target == null || screenWpx <= 0 || screenHpx <= 0) {
            value = null
            return@produceState
        }
        val cacheKey = "$target|$orientation|${screenWpx}x$screenHpx|${policy.farDownscale}"
        edgeBackdropCache.get(cacheKey)?.let {
            value = it
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            runCatching {
                val loader = Coil.imageLoader(context)
                val decodeWidth = if (isTv) 1280 else 1080
                // 关闭内存缓存：Coil 不再把解码结果留在内存缓存里共享；合成的 `src`
                // 因此归本函数独占，可在合成完成后显式 recycle（约 6.5MB 的大图不再只靠 GC）。
                // 磁盘缓存仍启用（下一次进入可从本地快速解码）。
                // ⛔ 若恢复内存缓存，`Drawable.toBitmap()` 对 BitmapDrawable 返回的是
                //    缓存共享的原引用 ⇒ 绝不能 recycle（会被 Coil 再次取出使用而崩溃）。
                val request = ImageRequest.Builder(context)
                    .data(target)
                    .size(decodeWidth)
                    .allowHardware(false)
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .crossfade(false)
                    .build()
                val src = (loader.execute(request) as? SuccessResult)
                    ?.drawable
                    ?.toBitmap()
                    ?: return@runCatching null

                try {
                    val aspect = src.width.toFloat() / src.height.coerceAtLeast(1)
                    val cleanWidthPx: Int
                    val cleanHeightPx: Int
                    if (orientation == PhotoOrientation.Horizontal) {
                        cleanWidthPx = min(screenWpx * edgeFraction, screenHpx * aspect)
                            .toInt().coerceAtLeast(1)
                        cleanHeightPx = screenHpx
                    } else {
                        cleanWidthPx = screenWpx
                        cleanHeightPx = min(screenHpx * edgeFraction, screenWpx / aspect)
                            .toInt().coerceAtLeast(1)
                    }

                    val built = buildEdgeBackdrop(
                        src = src,
                        targetW = screenWpx,
                        targetH = screenHpx,
                        cleanExtentPx = if (orientation == PhotoOrientation.Horizontal) cleanWidthPx else cleanHeightPx,
                        orientation = orientation,
                        pxPerDp = pxPerDp,
                        seed = target.hashCode(),
                        policy = policy,
                    )
                    EdgeBackdrop(
                        composite = built.bitmap.asImageBitmap(),
                        cleanWidthPx = cleanWidthPx,
                        cleanHeightPx = cleanHeightPx,
                        fieldColors = built.fieldColors,
                    ).also { edgeBackdropCache.put(cacheKey, it) }
                } finally {
                    // 最终回收源位图（合成图 `composite` 是独立分配的，不受影响）。
                    // 若中途异常退出也已回收，不留垃圾给 GC。
                    if (!src.isRecycled) src.recycle()
                }
            }.getOrNull()
        }
    }
    return state.value
}

/**
 * 多色噪声云（2026-12-13 21:12）：从写真取 6 个代表色，按「距离权重 × 噪声」混合成
 * 低分辨率色场，放大后只剩柔和的随机色块，完全看不出人脸/文字。
 * 接缝由锚点列/行 32dp 渐变单独处理，不依赖色场。
 */
private fun buildColorField(
    src: Bitmap,
    destW: Int,
    destH: Int,
    seed: Int,
    horizontal: Boolean,
): ColorField {
    val fw = if (horizontal) 48 else 27
    val fh = if (horizontal) 27 else 48

    // 6 个代表色：整图 8×8 网格等距采样（颜色仍来自写真）
    val sample = Bitmap.createScaledBitmap(src, 8, 8, true)
    val pts = intArrayOf(0, 2, 7, 1, 6, 5, 1, 6, 7, 7, 3, 4)
    val palette = IntArray(6) { i -> sample.getPixel(pts[i * 2], pts[i * 2 + 1]) }
    sample.recycle()

    // 每个颜色的空间锚点：伪随机但同 seed 稳定（轮播不闪）
    val rnd = Random(seed.toLong())
    val ax = IntArray(6) { if (it == 0) 0 else rnd.nextInt(fw) }
    val ay = IntArray(6) { if (it == 0) fh / 2 else rnd.nextInt(fh) }

    val pixels = IntArray(fw * fh)
    for (y in 0 until fh) {
        for (x in 0 until fw) {
            var r = 0.0
            var g = 0.0
            var b = 0.0
            var wSum = 0.0
            for (i in 0 until 6) {
                val dx = (x - ax[i]).toDouble()
                val dy = (y - ay[i]).toDouble()
                var w = 1.0 / (dx * dx + dy * dy + 1.0)
                w *= (0.35 + 1.3 * fbm(x * 0.10f, y * 0.10f, seed + i * 37)).toDouble()
                val c = palette[i]
                r += w * ((c shr 16) and 0xFF)
                g += w * ((c shr 8) and 0xFF)
                b += w * (c and 0xFF)
                wSum += w
            }
            val rr = (r / wSum).toInt().coerceIn(0, 255)
            val gg = (g / wSum).toInt().coerceIn(0, 255)
            val bb = (b / wSum).toInt().coerceIn(0, 255)
            pixels[y * fw + x] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
        }
    }

    val field = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
    field.setPixels(pixels, 0, fw, 0, 0, fw, fh)
    return ColorField(bitmap = field, palette = palette)
}

private data class ColorField(val bitmap: Bitmap, val palette: IntArray)

private fun fbm(x: Float, y: Float, seed: Int): Float =
    0.6f * valueNoise(x, y, seed) +
        0.3f * valueNoise(x * 2f, y * 2f, seed + 1) +
        0.1f * valueNoise(x * 4f, y * 4f, seed + 2)

private fun valueNoise(x: Float, y: Float, seed: Int): Float {
    val xi = floor(x).toInt()
    val yi = floor(y).toInt()
    val xf = x - xi
    val yf = y - yi
    val u = xf * xf * (3f - 2f * xf)
    val v = yf * yf * (3f - 2f * yf)
    val a = hash2(xi, yi, seed)
    val b = hash2(xi + 1, yi, seed)
    val c = hash2(xi, yi + 1, seed)
    val d = hash2(xi + 1, yi + 1, seed)
    return (a * (1f - u) + b * u) * (1f - v) + (c * (1f - u) + d * u) * v
}

private fun hash2(x: Int, y: Int, seed: Int): Float {
    var h = x * 374761393 + y * 668265263 + seed * 1442695041
    h = (h xor (h shr 13)) * 1274126177
    h = h xor (h shr 16)
    return (h and 0x7FFFFFFF) / 2147483647f
}