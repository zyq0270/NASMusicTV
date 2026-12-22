package com.nasmusic.tv.appwidget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.nasmusic.tv.NasMusicApp
import com.nasmusic.tv.R
import com.nasmusic.tv.data.model.PlayMode
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.lyrics.CurrentLyricsStore

object MusicWidgetRenderer {
    /**
     * 任何规格被放置过吗？（EPC 的进度收集器用它短路，避免 TV / 未放组件用户白跑 1s 轮询）
     * 注意：进度收集器不逐 tick 调它（Binder IPC），而是读 [anyWidgetPlacedCached]。
     */
    fun hasAnyWidget(context: Context): Boolean {
        val m = AppWidgetManager.getInstance(context) ?: return false
        return WidgetSize.entries.any {
            m.getAppWidgetIds(ComponentName(context, it.providerClass)).isNotEmpty()
        }
    }

    @Volatile
    private var anyWidgetPlaced = false

    fun refreshAnyWidget(context: Context) {
        anyWidgetPlaced = hasAnyWidget(context)
    }

    fun noteWidgetPresent() {
        anyWidgetPlaced = true
    }

    fun anyWidgetPlacedCached(): Boolean = anyWidgetPlaced

    // 逐 id 生成 RemoteViews：2×2 的 coverCompact 来自该 id 的 options，
    // 共用一份 views 会把 A 机的短卡规则套到 B 机的高卡上。
    fun updateWidgets(context: Context, size: WidgetSize) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, size.providerClass))
        ids.forEach { id ->
            runCatching { manager.updateAppWidget(id, build(context, size, manager, id)) }
                .onFailure {
                    AppLog.w("Widget", "updateAppWidget failed size=$size id=$id", it)
                }
        }
    }

    /** progressOnly=true：只刷 4×2 / 4×4（2×2 无进度，不参与 1Hz 进度更新） */
    fun updateAll(context: Context, progressOnly: Boolean = false) {
        val manager = AppWidgetManager.getInstance(context)
        WidgetSize.entries.forEach { size ->
            if (progressOnly && !size.hasProgress) return@forEach
            val ids = manager.getAppWidgetIds(ComponentName(context, size.providerClass))
            ids.forEach { id ->
                runCatching { manager.updateAppWidget(id, build(context, size, manager, id)) }
                    .onFailure {
                        AppLog.w("Widget", "updateAppWidget failed size=$size id=$id", it)
                    }
            }
        }
    }

    private fun build(
        context: Context,
        size: WidgetSize,
        manager: AppWidgetManager,
        widgetId: Int,
    ): RemoteViews {
        val app = context.applicationContext as NasMusicApp
        val s = snapshotFrom(app)
        val views = RemoteViews(context.packageName, size.layoutRes)
        val cover = s.coverKey?.let { WidgetCoverLoader.cached(it, size.coverPx) }
        if (!s.isIdle && cover == null && s.coverKey != null) {
            val song = app.playerManager.playerState.value.currentSong
            WidgetCoverLoader.request(app, s.coverKey, song?.coverUrl, size.coverPx) {
                app.externalPlaybackController.requestWidgetUpdate()
            }
        }
        when (size) {
            WidgetSize.S2x2 -> bind2x2(
                context,
                views,
                s,
                cover,
                compact = WidgetMetrics.compactCover2x2(
                    manager,
                    widgetId,
                    context.resources.displayMetrics.density,
                ),
            )
            WidgetSize.S4x2 -> bind4x2(context, views, s, cover)
            WidgetSize.S4x4 -> bind4x4(context, views, s, cover)
        }
        WidgetType.applyFontScale(context, views, WidgetType.fontTargets(size))
        return views
    }

    private fun snapshotFrom(app: NasMusicApp): WidgetSnapshot {
        val st = app.playerManager.playerState.value
        val song = st.currentSong
        val pm = app.playerManager
        return WidgetState.snapshot(
            song = song,
            isPlaying = pm.isPlaying.value,
            isFavorite = song != null && app.externalPlaybackController.isFavoriteSync(song),
            playMode = app.externalPlaybackController.playMode.value,
            hasQueue = st.queue.isNotEmpty(),
            positionMs = pm.progress.value,
            durationMs = pm.duration.value,
            isLoading = pm.buffering.value,
            hasError = pm.playerError.value != null,
            nextTitle = WidgetState.nextTitle(st.queue, st.currentIndex),
            sleepTimerActive = pm.sleepTimer.isRunning(),
            coverKey = song?.let { WidgetState.coverKey(it) },
            lyricLine = song?.let { CurrentLyricsStore.lineFor(it.id, pm.progress.value) },
        )
    }

    private fun subText(ctx: Context, s: WidgetSnapshot): String = when {
        s.isIdle -> ctx.getString(R.string.widget_idle_subtitle)
        s.isLoading -> ctx.getString(R.string.widget_loading) // 不用 hasError：§5.6 / P11
        else -> s.subtitle ?: ""
    }

    private fun bind2x2(
        ctx: Context,
        v: RemoteViews,
        s: WidgetSnapshot,
        cover: Bitmap?,
        compact: Boolean,
    ) {
        val idle = s.isIdle
        val density = ctx.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density + 0.5f).toInt()
        if (compact) {
            v.setViewVisibility(R.id.widget22_cover_area, View.GONE)
            v.setViewVisibility(R.id.widget22_compact_spacer, View.VISIBLE)
            // 原型 .w22.compact .w22-band{padding-top:12px}；信息带贴顶，底部由 spacer 撑满
            v.setViewPadding(R.id.widget22_band, dp(10), dp(12), dp(6), dp(4))
        } else {
            v.setViewVisibility(R.id.widget22_cover_area, View.VISIBLE)
            v.setViewVisibility(R.id.widget22_compact_spacer, View.GONE)
            v.setViewPadding(R.id.widget22_band, dp(10), dp(2), dp(6), dp(4))
            if (cover != null) {
                v.setImageViewBitmap(R.id.widget22_cover, cover)
                v.setViewVisibility(R.id.widget22_cover, View.VISIBLE)
                v.setViewVisibility(R.id.widget22_cover_note, View.GONE)
            } else {
                v.setViewVisibility(R.id.widget22_cover, View.GONE)
                v.setViewVisibility(R.id.widget22_cover_note, View.VISIBLE)
            }
        }
        v.setTextViewText(
            R.id.widget22_title,
            WidgetType.clampTitle(s.title, 6) ?: ctx.getString(R.string.widget_idle_title),
        )
        val subtitle = when {
            idle -> ctx.getString(R.string.widget_idle_subtitle)
            s.isLoading -> ctx.getString(R.string.widget_loading)
            else -> WidgetType.clampTitle(s.subtitle, 12) ?: ""
        }
        v.setTextViewText(R.id.widget22_subtitle, subtitle)
        v.setImageViewResource(
            R.id.widget22_favorite,
            if (!idle && s.isFavorite) {
                R.drawable.ic_widget_heart_media_on
            } else {
                R.drawable.ic_widget_heart_media
            },
        )
        v.setInt(R.id.widget22_favorite, "setImageAlpha", if (idle) 102 else 255)
        v.setImageViewResource(
            R.id.widget22_play,
            when {
                idle -> R.drawable.ic_widget_play_idle
                s.isPlaying -> R.drawable.ic_widget_pause
                else -> R.drawable.ic_widget_play
            },
        )
        v.setInt(R.id.widget22_play, "setImageAlpha", if (idle) 102 else 255)
        v.setImageViewResource(R.id.widget22_next, R.drawable.ic_widget_next)
        v.setInt(R.id.widget22_next, "setImageAlpha", if (idle) 102 else 255)
        v.setContentDescription(
            R.id.widget22_play,
            ctx.getString(if (s.isPlaying) R.string.widget_cd_pause else R.string.widget_cd_play),
        )
        v.setContentDescription(
            R.id.widget22_favorite,
            ctx.getString(
                if (!idle && s.isFavorite) R.string.cd_action_unfavorite else R.string.cd_action_favorite,
            ),
        )
        v.setContentDescription(R.id.widget22_next, ctx.getString(R.string.widget_cd_next))
        bindClicks(ctx, v, WidgetSize.S2x2, s)
    }

    private fun bind4x2(ctx: Context, v: RemoteViews, s: WidgetSnapshot, cover: Bitmap?) {
        val idle = s.isIdle
        v.setTextViewText(
            R.id.widget42_title,
            WidgetType.clampTitle(s.title, 12) ?: ctx.getString(R.string.widget_idle_title),
        )
        v.setTextViewText(
            R.id.widget42_subtitle,
            WidgetType.clampTitle(subText(ctx, s), 12) ?: "",
        )
        if (cover != null) {
            v.setImageViewBitmap(R.id.widget42_cover, cover)
            v.setViewVisibility(R.id.widget42_cover, View.VISIBLE)
            v.setViewVisibility(R.id.widget42_cover_note, View.GONE)
        } else {
            v.setViewVisibility(R.id.widget42_cover, View.GONE)
            v.setViewVisibility(R.id.widget42_cover_note, View.VISIBLE)
        }
        v.setImageViewResource(
            R.id.widget42_favorite,
            if (!idle && s.isFavorite) R.drawable.ic_widget_heart_on else R.drawable.ic_widget_heart,
        )
        v.setInt(R.id.widget42_favorite, "setImageAlpha", if (idle) 102 else 255)
        v.setProgressBar(
            R.id.widget42_progress,
            1000,
            if (idle) 0 else WidgetState.progressPermille(s.positionMs, s.durationMs),
            false,
        )
        v.setImageViewResource(
            R.id.widget42_play,
            when {
                idle -> R.drawable.ic_widget_play_idle
                s.isPlaying -> R.drawable.ic_widget_pause
                else -> R.drawable.ic_widget_play
            },
        )
        v.setImageViewResource(R.id.widget42_mode, modeDrawable(s.playMode))
        v.setImageViewResource(
            R.id.widget42_sleep,
            if (s.sleepTimerActive) R.drawable.ic_widget_timer_on else R.drawable.ic_widget_timer,
        )
        v.setInt(R.id.widget42_play, "setImageAlpha", if (idle) 102 else 255)
        v.setInt(R.id.widget42_mode, "setImageAlpha", if (idle) 102 else 255)
        v.setInt(R.id.widget42_prev, "setImageAlpha", if (idle) 102 else 255)
        v.setInt(R.id.widget42_next, "setImageAlpha", if (idle) 102 else 255)
        v.setInt(R.id.widget42_sleep, "setImageAlpha", if (idle) 102 else 255)
        v.setContentDescription(
            R.id.widget42_play,
            ctx.getString(if (s.isPlaying) R.string.widget_cd_pause else R.string.widget_cd_play),
        )
        v.setContentDescription(R.id.widget42_mode, ctx.getString(s.playMode.displayNameRes))
        v.setContentDescription(
            R.id.widget42_sleep,
            ctx.getString(if (s.sleepTimerActive) R.string.widget_sleep_on else R.string.widget_sleep_off),
        )
        v.setContentDescription(R.id.widget42_prev, ctx.getString(R.string.widget_cd_prev))
        v.setContentDescription(R.id.widget42_next, ctx.getString(R.string.widget_cd_next))
        v.setContentDescription(
            R.id.widget42_favorite,
            ctx.getString(
                if (!idle && s.isFavorite) R.string.cd_action_unfavorite else R.string.cd_action_favorite,
            ),
        )
        bindClicks(ctx, v, WidgetSize.S4x2, s)
    }

    private fun bind4x4(ctx: Context, v: RemoteViews, s: WidgetSnapshot, cover: Bitmap?) {
        val idle = s.isIdle
        v.setTextViewText(
            R.id.widget44_title,
            WidgetType.clampTitle(s.title, 12) ?: ctx.getString(R.string.widget_idle_title),
        )
        v.setTextViewText(
            R.id.widget44_subtitle,
            WidgetType.clampTitle(subText(ctx, s), 12) ?: "",
        )
        if (cover != null) {
            v.setImageViewBitmap(R.id.widget44_cover, cover)
            v.setViewVisibility(R.id.widget44_cover, View.VISIBLE)
            v.setViewVisibility(R.id.widget44_cover_note, View.GONE)
        } else {
            v.setViewVisibility(R.id.widget44_cover, View.GONE)
            v.setViewVisibility(R.id.widget44_cover_note, View.VISIBLE)
        }
        val lyric = s.lyricLine?.takeIf { it.isNotBlank() }
        if (lyric != null) {
            v.setTextViewText(R.id.widget44_lyric, lyric)
            v.setViewVisibility(R.id.widget44_lyric, View.VISIBLE)
        } else {
            v.setViewVisibility(R.id.widget44_lyric, View.GONE)
        }
        val posMs = if (idle) 0L else s.positionMs
        val durMs = if (idle) 0L else s.durationMs
        v.setTextViewText(R.id.widget44_time_cur, WidgetState.formatTime(posMs))
        v.setTextViewText(R.id.widget44_time_total, WidgetState.formatTime(durMs))
        v.setTextViewText(R.id.widget44_nextup, nextUpText(ctx, s))
        v.setProgressBar(
            R.id.widget44_progress,
            1000,
            if (idle) 0 else WidgetState.progressPermille(s.positionMs, s.durationMs),
            false,
        )
        v.setImageViewResource(
            R.id.widget44_favorite,
            if (!idle && s.isFavorite) R.drawable.ic_widget_heart_on else R.drawable.ic_widget_heart,
        )
        v.setInt(R.id.widget44_favorite, "setImageAlpha", if (idle) 102 else 255)
        v.setInt(R.id.widget44_prev, "setImageAlpha", if (idle) 102 else 255)
        v.setInt(R.id.widget44_next, "setImageAlpha", if (idle) 102 else 255)
        v.setInt(R.id.widget44_sleep, "setImageAlpha", if (idle) 102 else 255)
        v.setInt(R.id.widget44_mode, "setImageAlpha", if (idle) 102 else 255)
        v.setInt(R.id.widget44_queue, "setImageAlpha", if (idle) 102 else 255)
        v.setImageViewResource(
            R.id.widget44_play,
            when {
                idle -> R.drawable.ic_widget_play_idle
                s.isPlaying -> R.drawable.ic_widget_pause
                else -> R.drawable.ic_widget_play
            },
        )
        v.setImageViewResource(R.id.widget44_mode, modeDrawable(s.playMode))
        v.setImageViewResource(
            R.id.widget44_sleep,
            if (s.sleepTimerActive) R.drawable.ic_widget_timer_on else R.drawable.ic_widget_timer,
        )
        v.setInt(R.id.widget44_play, "setImageAlpha", if (idle) 102 else 255)
        v.setContentDescription(
            R.id.widget44_play,
            ctx.getString(if (s.isPlaying) R.string.widget_cd_pause else R.string.widget_cd_play),
        )
        v.setContentDescription(R.id.widget44_mode, ctx.getString(s.playMode.displayNameRes))
        v.setContentDescription(
            R.id.widget44_sleep,
            ctx.getString(if (s.sleepTimerActive) R.string.widget_sleep_on else R.string.widget_sleep_off),
        )
        v.setContentDescription(R.id.widget44_prev, ctx.getString(R.string.widget_cd_prev))
        v.setContentDescription(R.id.widget44_next, ctx.getString(R.string.widget_cd_next))
        v.setContentDescription(
            R.id.widget44_favorite,
            ctx.getString(
                if (!idle && s.isFavorite) R.string.cd_action_unfavorite else R.string.cd_action_favorite,
            ),
        )
        v.setContentDescription(R.id.widget44_queue, ctx.getString(R.string.widget_open_queue))
        bindClicks(ctx, v, WidgetSize.S4x4, s)
    }

    /** 4×4「下一首：<b>歌名</b>」：前缀次级色、歌名加粗并换 textPrimary（与原型 .w44-nextup b 一致） */
    private fun nextUpText(ctx: Context, s: WidgetSnapshot): CharSequence {
        val noNext = ctx.getString(R.string.widget_next_up, ctx.getString(R.string.widget_no_next))
        if (s.isIdle) return noNext
        val title = s.nextTitle?.let { WidgetType.clampTitle(it, 8) } ?: return noNext
        val full = ctx.getString(R.string.widget_next_up, title)
        val start = full.lastIndexOf(title)
        if (start < 0) return full
        val end = start + title.length
        return SpannableStringBuilder(full).apply {
            setSpan(
                ForegroundColorSpan(ContextCompat.getColor(ctx, R.color.widget_text_primary)),
                start,
                end,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            setSpan(
                StyleSpan(Typeface.BOLD),
                start,
                end,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
    }

    private fun bindClicks(ctx: Context, v: RemoteViews, size: WidgetSize, s: WidgetSnapshot) {
        val idle = s.isIdle
        val openNow = widgetOpenIntent(ctx, WIDGET_OPEN_NOW_PLAYING, 1001)
        val openQueue = widgetOpenIntent(ctx, WIDGET_OPEN_QUEUE, 1002)
        v.setContentDescription(
            android.R.id.background,
            if (idle) {
                ctx.getString(R.string.widget_open_playing)
            } else {
                ctx.getString(R.string.widget_cd_open_now, s.title ?: "", s.subtitle ?: "")
            },
        )
        v.setOnClickPendingIntent(android.R.id.background, openNow)
        fun bindAction(id: Int, action: String) {
            v.setOnClickPendingIntent(
                id,
                if (idle) openNow else widgetActionIntent(ctx, size, action),
            )
        }
        when (size) {
            WidgetSize.S2x2 -> {
                bindAction(R.id.widget22_play, RemotePlaybackWidget.ACTION_TOGGLE_PLAY)
                bindAction(R.id.widget22_favorite, RemotePlaybackWidget.ACTION_TOGGLE_FAVORITE)
                bindAction(R.id.widget22_next, RemotePlaybackWidget.ACTION_NEXT)
            }
            WidgetSize.S4x2 -> {
                bindAction(R.id.widget42_mode, RemotePlaybackWidget.ACTION_TOGGLE_MODE)
                bindAction(R.id.widget42_prev, RemotePlaybackWidget.ACTION_PREVIOUS)
                bindAction(R.id.widget42_play, RemotePlaybackWidget.ACTION_TOGGLE_PLAY)
                bindAction(R.id.widget42_next, RemotePlaybackWidget.ACTION_NEXT)
                bindAction(R.id.widget42_sleep, RemotePlaybackWidget.ACTION_CYCLE_SLEEP_TIMER)
                bindAction(R.id.widget42_favorite, RemotePlaybackWidget.ACTION_TOGGLE_FAVORITE)
            }
            WidgetSize.S4x4 -> {
                bindAction(R.id.widget44_favorite, RemotePlaybackWidget.ACTION_TOGGLE_FAVORITE)
                bindAction(R.id.widget44_prev, RemotePlaybackWidget.ACTION_PREVIOUS)
                bindAction(R.id.widget44_play, RemotePlaybackWidget.ACTION_TOGGLE_PLAY)
                bindAction(R.id.widget44_next, RemotePlaybackWidget.ACTION_NEXT)
                bindAction(R.id.widget44_sleep, RemotePlaybackWidget.ACTION_CYCLE_SLEEP_TIMER)
                bindAction(R.id.widget44_mode, RemotePlaybackWidget.ACTION_TOGGLE_MODE)
                v.setOnClickPendingIntent(R.id.widget44_queue, if (idle) openNow else openQueue)
            }
        }
    }

    private fun modeDrawable(mode: PlayMode): Int = when (mode) {
        PlayMode.SHUFFLE -> R.drawable.ic_widget_shuffle
        PlayMode.REPEAT_ONE -> R.drawable.ic_widget_repeat_one
        else -> R.drawable.ic_widget_repeat
    }
}
