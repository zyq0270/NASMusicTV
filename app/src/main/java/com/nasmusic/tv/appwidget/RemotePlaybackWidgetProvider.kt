package com.nasmusic.tv.appwidget

class RemotePlaybackWidgetProvider : BaseMusicWidgetProvider() {
    override val size = WidgetSize.S4x2
}

const val ACTION_TOGGLE_PLAY = RemotePlaybackWidget.ACTION_TOGGLE_PLAY
const val ACTION_PREVIOUS = RemotePlaybackWidget.ACTION_PREVIOUS
const val ACTION_NEXT = RemotePlaybackWidget.ACTION_NEXT
const val ACTION_TOGGLE_MODE = RemotePlaybackWidget.ACTION_TOGGLE_MODE
const val ACTION_CYCLE_SLEEP_TIMER = RemotePlaybackWidget.ACTION_CYCLE_SLEEP_TIMER
const val ACTION_TOGGLE_FAVORITE = RemotePlaybackWidget.ACTION_TOGGLE_FAVORITE
