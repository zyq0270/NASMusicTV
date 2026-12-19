package com.nasmusic.tv.ui.components

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 队列「半圆快选」拨盘的共享开关状态。
 *
 * 横屏的 quick switch 按钮在 NowPlayingBranch 内，竖屏底栏首键在 AppRoot 内 —— 两处
 * 必须打开同一个拨盘（ArcDialDialog 仍由 NowPlayingBranch 渲染），故把状态提升到
 * AppRoot 持有后注入。
 */
@Stable
internal class QueueDialState {
    var visible by mutableStateOf(false)
    var selectedIndex by mutableIntStateOf(0)

    fun open(index: Int) {
        selectedIndex = index
        visible = true
    }

    fun dismiss() {
        visible = false
    }
}
