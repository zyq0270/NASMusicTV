package com.nasmusic.tv.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import coil.Coil
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/**
 * 加载封面 → 解码成小图 → 软件盒式模糊 → 返回 [ImageBitmap]（只在 API < 31 使用）。
 *
 * 复用 Coil 单例（`NasMusicApp.newImageLoader()` 注了百度 dlink UA 拦截器，自建实例会 403）；
 * `allowHardware(false)` 才能读像素；`size(DECODE_MAX_PX)` 只解码缩略图（低内存电视友好）。
 *
 * @return 模糊后的位图；url 为空 / 加载失败 / 无位图 ⇒ null（调用方退回纯色底）
 */
@Composable
internal fun rememberBlurredCoverBitmap(url: String?): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, url) {
        value = null
        if (url.isNullOrBlank()) return@produceState
        value = withContext(Dispatchers.IO) { loadBlurredCoverBitmap(context, url) }
    }
    return bitmap
}

private suspend fun loadBlurredCoverBitmap(context: Context, url: String): ImageBitmap? = runCatching {
    val request = ImageRequest.Builder(context)
        .data(url)
        .allowHardware(false)
        .size(CoverBackdropBlur.DECODE_MAX_PX)
        .build()
    val drawable = Coil.imageLoader(context).execute(request).drawable
    val src = (drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
    val w = src.width
    val h = src.height
    if (w <= 0 || h <= 0) return@runCatching null
    val pixels = IntArray(w * h)
    src.getPixels(pixels, 0, w, 0, 0, w, h)
    val radius = max(1, min(w, h) / CoverBackdropBlur.RADIUS_DIVISOR)
    val blurred = CoverBackdropBlur.boxBlurArgb(pixels, w, h, radius)
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    out.setPixels(blurred, 0, w, 0, 0, w, h)
    out.asImageBitmap()
}.getOrNull()