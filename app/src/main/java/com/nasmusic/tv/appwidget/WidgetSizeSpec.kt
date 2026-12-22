package com.nasmusic.tv.appwidget

import androidx.annotation.LayoutRes
import com.nasmusic.tv.R

/** 三种规格的唯一数据源：布局 / provider / 是否含进度 / 是否含下一首预告 / 封面目标边长。 */
enum class WidgetSize(
    @LayoutRes val layoutRes: Int,
    val providerClass: Class<out BaseMusicWidgetProvider>,
    val hasProgress: Boolean,
    val hasNextUp: Boolean,
    val coverPx: Int,
) {
    S2x2(
        R.layout.widget_music_2x2,
        MusicWidget2x2Provider::class.java,
        hasProgress = false,
        hasNextUp = false,
        coverPx = 384,
    ),
    S4x2(
        R.layout.widget_remote_4x2,
        RemotePlaybackWidgetProvider::class.java,
        hasProgress = true,
        hasNextUp = false,
        coverPx = 192,
    ),
    S4x4(
        R.layout.widget_music_4x4,
        MusicWidget4x4Provider::class.java,
        hasProgress = true,
        hasNextUp = true,
        coverPx = 384,
    ),
}
