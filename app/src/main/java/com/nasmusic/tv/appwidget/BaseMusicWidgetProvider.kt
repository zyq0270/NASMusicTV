package com.nasmusic.tv.appwidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.nasmusic.tv.NasMusicApp

abstract class BaseMusicWidgetProvider : AppWidgetProvider() {
    protected abstract val size: WidgetSize

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        MusicWidgetRenderer.noteWidgetPresent()
        MusicWidgetRenderer.updateWidgets(context, size)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        MusicWidgetRenderer.updateWidgets(context, size)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action in WIDGET_PLAYBACK_ACTIONS) {
            val app = context.applicationContext as NasMusicApp
            app.externalPlaybackController.handleExternalAction(action)
            app.externalPlaybackController.requestWidgetUpdate()
        }
    }

    companion object {
        val WIDGET_PLAYBACK_ACTIONS: Set<String> = setOf(
            RemotePlaybackWidget.ACTION_TOGGLE_PLAY,
            RemotePlaybackWidget.ACTION_PREVIOUS,
            RemotePlaybackWidget.ACTION_NEXT,
            RemotePlaybackWidget.ACTION_TOGGLE_MODE,
            RemotePlaybackWidget.ACTION_CYCLE_SLEEP_TIMER,
            RemotePlaybackWidget.ACTION_TOGGLE_FAVORITE,
        )
    }
}
