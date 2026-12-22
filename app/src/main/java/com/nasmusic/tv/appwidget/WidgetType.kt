package com.nasmusic.tv.appwidget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Build
import android.os.Bundle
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
    const val LYRIC_SP = 13f // 4×4 当前歌词行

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
            R.id.widget44_lyric to LYRIC_SP,
            R.id.widget44_time_cur to META_SP,
            R.id.widget44_time_total to META_SP,
            R.id.widget44_nextup to META_SP,
        )
    }
}

/**
 * 2×2 短卡降级（§5.3）：宿主给的实际高度确实过短时才不展封面区。
 *
 * 选项值来自桌面进程：Android 文档规定单位是 dp（Launcher3 也按 dp 上报），但个别 ROM 会按 px
 * 上报。这里先按 dp 解释，只有超出可信区间时才试 px / density；再叠加一次宽高比例校验。
 * 缺失（空 Bundle / 0）、density 异常、或两种解释都不可信时一律不降级，保持默认布局，避免普通
 * 2×2 卡片被误判成短卡而整块藏掉封面与收藏键。
 */
object WidgetMetrics {
    /** 信息带（两行文字 + 56dp 操作行 + 内边距）≈ 94dp；低于 130dp 时封面只剩 < 36dp，才降级 */
    private const val COVER_MIN_HEIGHT_DP = 130f
    /** 可信区间：正常 2×2（2 格）高度约 120–230dp；过小/过大都视为缺失或单位异常 */
    private const val MIN_PLAUSIBLE_DP = 80f
    private const val MAX_PLAUSIBLE_DP = 300f

    fun compactCover2x2(manager: AppWidgetManager, id: Int, density: Float): Boolean {
        if (!density.isFinite() || density <= 0f) return false
        val options = manager.getAppWidgetOptions(id) ?: return false
        val rawHeight = maxOption(
            options,
            AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,
            AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,
        )
        val heightDp = toPlausibleDp(rawHeight, density) ?: return false
        val rawWidth = maxOption(
            options,
            AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,
            AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,
        )
        val widthDp = toPlausibleDp(rawWidth, density)
        // 2×2 卡片宽高应接近（约 1:1）；高度不到可信宽度一半 ⇒ 高度一项很可能单位异常
        if (widthDp != null && heightDp * 2f < widthDp) return false
        return heightDp < COVER_MIN_HEIGHT_DP
    }

    /** MAX 是上界、MIN 是下界；取较大值，宁可少降级（封面会按 weight 自然压缩） */
    private fun maxOption(options: Bundle, primary: String, secondary: String): Int =
        maxOf(options.getInt(primary, 0), options.getInt(secondary, 0))

    private fun toPlausibleDp(raw: Int, density: Float): Float? {
        if (raw <= 0) return null
        val asDp = raw.toFloat()
        if (asDp in MIN_PLAUSIBLE_DP..MAX_PLAUSIBLE_DP) return asDp
        val asPx = raw / density
        if (asPx in MIN_PLAUSIBLE_DP..MAX_PLAUSIBLE_DP) return asPx
        return null
    }
}
