package com.nasmusic.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester

/**
 * 进场请求焦点（逐帧重试，直到节点真的拿到焦点）。
 *
 * 单次 `requestFocus()` 在节点尚未 attach / 布局时抛 `IllegalStateException`；旧实现
 * catch 后什么都不做，于是入场时焦点原地落空、D-Pad 方向键落到别的节点上（沉浸舞台
 * 的上下键切样式因此失效，真机反馈 2026-12-19）。
 *
 * 本函数在 [maxAttempts] 帧内逐帧重试：每次请求后等一帧让焦点真正生效，再读 [isFocused]
 * 判定；一旦已拿到焦点（或 [enabled] 为 false）立刻停止 —— 不在用户主动把焦点移到别处
 * 之后把焦点抢回来。调用方需在承载节点上挂 `onFocusChanged` 并把状态喂给 [isFocused]。
 *
 * @param focusRequester 目标节点的焦点请求器（与 `Modifier.focusRequester` 同一实例）
 * @param isFocused 目标节点当前是否已获得焦点（读 state，不是组合期快照）
 * @param enabled false 时不发起任何请求
 * @param maxAttempts 最多重试帧数（约 30 帧 ≈ 0.5s，足够覆盖首帧布局延迟）
 */
@Composable
fun RequestFocusOnLaunchWithRetry(
    focusRequester: FocusRequester,
    isFocused: () -> Boolean,
    enabled: Boolean = true,
    maxAttempts: Int = 30,
) {
    val focused by rememberUpdatedState(isFocused)
    LaunchedEffect(focusRequester, enabled) {
        if (!enabled || focused()) return@LaunchedEffect
        var attempt = 0
        var requestDelivered = false
        while (attempt < maxAttempts && !focused()) {
            // M7：一次成功递送后若下一帧焦点仍不在本节点，说明用户/系统已把焦点移到别处，
            // 继续 requestFocus 会抢回焦点；只在「尚未 attach 抛异常」时保留逐帧重试。
            if (requestDelivered) break
            try {
                focusRequester.requestFocus()
                requestDelivered = true
            } catch (_: Exception) {
                // 尚未 attach / 布局：留在下一帧重试
            }
            // 请求发出后焦点变化在下一帧生效，等一帧再判定是否已拿到
            withFrameNanos { }
            attempt++
        }
    }
}
