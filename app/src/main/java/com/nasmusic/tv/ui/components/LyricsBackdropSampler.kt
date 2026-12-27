package com.nasmusic.tv.ui.components

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import coil.Coil
import coil.request.ImageRequest
import com.nasmusic.tv.ui.theme.BackgroundStats
import com.nasmusic.tv.ui.theme.ColorSamples
import com.nasmusic.tv.ui.theme.LocalNasPalette
import com.nasmusic.tv.ui.theme.LyricColors
import com.nasmusic.tv.ui.theme.LyricResolution
import com.nasmusic.tv.ui.theme.LyricsColorResolver
import com.nasmusic.tv.ui.theme.LyricsPageKind
import com.nasmusic.tv.ui.theme.NormRect
import com.nasmusic.tv.ui.theme.PhotoProfile
import com.nasmusic.tv.ui.theme.SampleThumb
import com.nasmusic.tv.ui.theme.photoTextShadow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 5 个歌词角色色 250ms 过渡；[resetKey]（如歌曲 id）变化时重建组合、不做跨歌插值。 */
@Composable
internal fun rememberAnimatedLyricColors(resetKey: Any?, target: LyricColors): LyricColors = key(resetKey) {
    val spec = remember { tween<Color>(250) }
    LyricColors(
        current = animateColorAsState(target.current, spec, label = "lyricCurrent").value,
        normal = animateColorAsState(target.normal, spec, label = "lyricNormal").value,
        dim = animateColorAsState(target.dim, spec, label = "lyricDim").value,
        played = animateColorAsState(target.played, spec, label = "lyricPlayed").value,
        sung = animateColorAsState(target.sung, spec, label = "lyricSung").value,
    )
}

/** 写真歌词区解析：直接用背景生成时的 6 个代表色 × 16×8 网格（无图/加载中走单色降级）。 */
@Composable
internal fun rememberPhotoLyricsResolution(info: PhotoBackdropInfo): LyricResolution {
    val palette = LocalNasPalette.current
    return remember(info, palette) {
        val profile = if (info.orientation == PhotoOrientation.Horizontal) {
            PhotoProfile(
                horizontal = true,
                anchorFraction = (info.cleanWidthPx.toFloat() / info.screenWidthPx.coerceAtLeast(1)).coerceIn(0.05f, 0.95f),
            )
        } else {
            PhotoProfile(
                horizontal = false,
                anchorFraction = (info.cleanHeightPx.toFloat() / info.screenHeightPx.coerceAtLeast(1)).coerceIn(0.05f, 0.95f),
            )
        }
        val samples = when {
            !info.hasPhoto -> BackgroundStats.singleColor(Color.Black, profile = null)
            info.fieldColors != null -> BackgroundStats.photoField(info.fieldColors, profile)
            else -> BackgroundStats.singleColor(info.fallbackColor, profile)
        }
        LyricsColorResolver.resolveWithScrim(samples, palette, LyricsPageKind.PHOTO)
    }
}

internal data class KaraokeLyricsStyle(
    val colors: LyricColors,
    val shadow: Shadow?,
    val scrimColor: Color?,
)

private object KaraokeSampleCache {
    val cache = LruCache<String, ColorSamples>(8)
}

private suspend fun loadKaraokeSamples(
    context: Context,
    bgUrl: String,
    rootSize: IntSize,
    band: NormRect,
): ColorSamples? = withContext(Dispatchers.IO) {
    val key = "$bgUrl|${rootSize.width}x${rootSize.height}|${band.left},${band.top},${band.right},${band.bottom}"
    KaraokeSampleCache.cache.get(key)?.let { return@withContext it }
    runCatching {
        val request = ImageRequest.Builder(context)
            .data(bgUrl)
            .allowHardware(false)
            .size(64, 64)
            .crossfade(false)
            .apply { scale(coil.size.Scale.FIT) }
            .build()
        val drawable = Coil.imageLoader(context).execute(request).drawable ?: return@runCatching null
        val owned: android.graphics.Bitmap? = if (drawable is BitmapDrawable) null else drawable.toBitmap(64, 64)
        try {
            val bmp = (drawable as? BitmapDrawable)?.bitmap ?: owned ?: return@runCatching null
            val thumb = SampleThumb.fromBitmap(bmp)
            val aspect = rootSize.width.toFloat() / rootSize.height.toFloat()
            val cs = BackgroundStats.karaokeBand(thumb, aspect, band)
            KaraokeSampleCache.cache.put(key, cs)
            cs
        } finally {
            // 只对非 BitmapDrawable 转出的独立副本回收；Coil 缓存位图绝不 recycle。
            if (owned != null && drawable !is BitmapDrawable) owned.recycle()
        }
    }.getOrNull()
}

/**
 * K 歌歌词样式：bgUrl / band / 歌曲变化时后台采样，主线程纯函数解析（只看 normal / sung）。
 * 所有 remember / LaunchedEffect / 动画均在 early return 之前无条件调用。
 */
@Composable
internal fun rememberKaraokeLyricsStyle(
    songKey: Any?,
    bgUrl: String?,
    rootSize: IntSize,
    band: NormRect,
): KaraokeLyricsStyle? {
    val context = LocalContext.current
    val unmeasured = band.left >= band.right || band.top >= band.bottom ||
        rootSize.width <= 0 || rootSize.height <= 0

    var samples by remember(songKey) { mutableStateOf<ColorSamples?>(null) }
    var last by remember(songKey) { mutableStateOf<KaraokeLyricsStyle?>(null) }

    LaunchedEffect(songKey, bgUrl, rootSize, band) {
        if (bgUrl.isNullOrBlank()) {
            samples = null
            last = null
            return@LaunchedEffect
        }
        if (unmeasured) {
            return@LaunchedEffect
        }
        val loaded = loadKaraokeSamples(context, bgUrl, rootSize, band)
        if (loaded != null) {
            samples = loaded
        }
    }

    val palette = LocalNasPalette.current
    val density = LocalDensity.current
    val fallbackColors = remember(palette) {
        LyricColors(
            current = palette.primary,
            normal = Color.White,
            dim = palette.textSecondary,
            played = palette.textSecondary,
            sung = palette.karaokeHighlight,
        )
    }
    val resolution = remember(samples, palette) {
        samples?.let { LyricsColorResolver.resolveWithScrim(it, palette, LyricsPageKind.KARAOKE) }
    }
    val target = resolution?.colors ?: last?.colors ?: fallbackColors
    val colors = rememberAnimatedLyricColors(songKey, target)
    val shadow = if (resolution?.needsShadow == true) {
        photoTextShadow(density, 0.50f, 2.dp, 12.dp)
    } else {
        null
    }
    val committed = if (resolution != null && !bgUrl.isNullOrBlank()) {
        KaraokeLyricsStyle(colors = colors, shadow = shadow, scrimColor = resolution.scrimColor)
    } else {
        null
    }
    SideEffect { if (committed != null) last = committed }
    if (bgUrl.isNullOrBlank()) return null
    return committed ?: last
}
