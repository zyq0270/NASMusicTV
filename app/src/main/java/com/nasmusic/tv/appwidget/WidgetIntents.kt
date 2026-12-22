package com.nasmusic.tv.appwidget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.nasmusic.tv.ui.MainActivity

const val EXTRA_WIDGET_OPEN = "com.nasmusic.tv.widget.EXTRA_OPEN"
const val WIDGET_OPEN_NOW_PLAYING = "now_playing"
const val WIDGET_OPEN_QUEUE = "queue"

internal fun widgetActionIntent(context: Context, size: WidgetSize, action: String): PendingIntent {
    val intent = Intent(context, size.providerClass).apply {
        this.action = action
    }
    var flags = PendingIntent.FLAG_UPDATE_CURRENT
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        flags = flags or PendingIntent.FLAG_IMMUTABLE
    }
    return PendingIntent.getBroadcast(context, action.hashCode(), intent, flags)
}

internal fun widgetOpenIntent(context: Context, target: String, requestCode: Int): PendingIntent {
    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(EXTRA_WIDGET_OPEN, target)
    }
    var flags = PendingIntent.FLAG_UPDATE_CURRENT
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        flags = flags or PendingIntent.FLAG_IMMUTABLE
    }
    return PendingIntent.getActivity(context, requestCode, intent, flags)
}
