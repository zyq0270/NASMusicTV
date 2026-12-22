package com.nasmusic.tv.appwidget

import android.content.Context
import android.graphics.Bitmap
import androidx.annotation.VisibleForTesting
import androidx.core.graphics.drawable.toBitmap
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.nasmusic.tv.NasMusicApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Collections

/** 小组件封面位图缓存与异步解码（附录 E.3）。 */
object WidgetCoverLoader {
    private const val MAX_ENTRIES = 8
    private val cache = object : LinkedHashMap<String, Bitmap>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?) =
            size > MAX_ENTRIES
    }
    private val loading = Collections.synchronizedSet(mutableSetOf<String>())
    private val failed = Collections.synchronizedSet(mutableSetOf<String>())

    internal fun cacheKey(coverKey: String, px: Int) = "$coverKey@$px"

    @Synchronized
    fun cached(coverKey: String, px: Int): Bitmap? = cache[cacheKey(coverKey, px)]

    /** 首次 / 换歌时调用；解码完成（或失败）后 onReady；同一 key 不重复发起 */
    fun request(app: NasMusicApp, coverKey: String, url: String?, px: Int, onReady: () -> Unit) {
        if (url.isNullOrBlank()) return
        val key = cacheKey(coverKey, px)
        if (cached(coverKey, px) != null || key in loading || key in failed) return
        loading += key
        app.applicationScope.launch(Dispatchers.IO) {
            val bmp = runCatching { decode(app, url, px) }.getOrNull()
            loading -= key
            if (bmp != null) {
                synchronized(this@WidgetCoverLoader) {
                    cache[key] = bmp
                }
            } else {
                failed += key
            }
            onReady()
        }
    }

    private suspend fun decode(context: Context, url: String, px: Int): Bitmap? {
        val req = ImageRequest.Builder(context)
            .data(url)
            .size(px)
            .allowHardware(false) // 需要可读的软件位图
            .bitmapConfig(Bitmap.Config.RGB_565) // 无须 alpha（圆角由 clipToOutline 做）
            .build()
        val result = Coil.imageLoader(context).execute(req)
        val drawable = (result as? SuccessResult)?.drawable ?: return null
        return drawable.toBitmap(px, px, Bitmap.Config.RGB_565)
    }

    @VisibleForTesting
    internal fun resetForTest() {
        synchronized(this) { cache.clear() }
        loading.clear()
        failed.clear()
    }
}
