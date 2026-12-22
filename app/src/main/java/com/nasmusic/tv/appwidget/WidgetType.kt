package com.nasmusic.tv.appwidget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Build
import android.util.TypedValue
import android.widget.RemoteViews
import com.nasmusic.tv.R
import com.nasmusic.tv.util.shortTitleForCapsule

/** 字号 / 截断 / 大字体钳制 / 短高降级的集中处（与附录 E.10 一致）。 */
object WidgetType {
    /** 字号档：与 FINAL-SPEC §2.4 的 Body / Small / Caption 一致（phone 档） */
    const val TITLE_BODY_SP = 17f // 4×2 / 4×4 歌名
    const val TITLE_SMALL_SP = 14f // 2×2 歌名
    const val META_SP = 12f // 副标题 / 时间 / 预告

    /** 截断上限（§4.3）：2×2 = 6（顶栏胶囊同值），4×2 / 4×4 = 12，预告 = 8 */
    fun clampTitle(raw: String?, maxChars: Int): String? =
        raw?.takeIf { it.isNotBlank() }?.let { shortTitleForCapsule(it, maxChars) }

    /** 大字体钳制：只读宿主 fontScale，超 1.25 不再放大（API 31+ 才有逐视图字号 API） */
    fun applyFontScale(ctx: Context, v: RemoteViews, targets: List<Pair<Int, Float>>) {
        if (Build.VERSION.SDK_INT < 31) return
        val scale = minOf(ctx.resources.configuration.fontScale, 1.25f)
        val density = ctx.resources.displayMetrics.density
        targets.forEach { (id, sp) ->
            v.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, sp * scale * density)
        }
    }

    /** 每个规格要钳制的 TextView（与附录 D.5 的字号一一对应） */
    fun fontTargets(size: WidgetSize): List<Pair<Int, Float>> = when (size) {
        WidgetSize.S2x2 -> listOf(
            R.id.widget22_title to TITLE_SMALL_SP,
            R.id.widget22_subtitle to META_SP,
        )
        WidgetSize.S4x2 -> listOf(
            R.id.widget42_title to TITLE_BODY_SP,
            R.id.widget42_subtitle to META_SP,
        )
        WidgetSize.S4x4 -> listOf(
            R.id.widget44_title to TITLE_BODY_SP,
            R.id.widget44_subtitle to META_SP,
            R.id.widget44_time_cur to META_SP,
            R.id.widget44_time_total to META_SP,
            R.id.widget44_nextup to META_SP,
        )
    }
}

/** 2×2 短卡降级（§5.3）：宿主给的实际高度 < 150dp 时不展封面区 */
object WidgetMetrics {
    private const val COVER_MIN_HEIGHT_DP = 150f

    fun compactCover2x2(manager: AppWidgetManager, id: Int, density: Float): Boolean {
        val hPx = manager.getAppWidgetOptions(id)
            ?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0
        if (hPx <= 0) return false // 拿不到选项就不降级（保持默认布局）
        return hPx / density < COVER_MIN_HEIGHT_DP
    }
}
