package com.nasmusic.tv.visualizer.lighthouse

import android.content.Context
import android.view.View
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.nasmusic.tv.data.model.VisualizerTheme
import com.nasmusic.tv.visualizer.AudioFrame
import com.nasmusic.tv.visualizer.RenderContext
import com.nasmusic.tv.visualizer.VisualizerRenderer

/**
 * E57「灯塔」渲染器（`VisualizerTheme.LIGHTHOUSE`，占位编号 `"57"`）。
 *
 * ## View 型旁路
 * 与 E52「旷野公路」/ E55「街机合集」同模式：本渲染器**不走 `DrawScope`**，
 * 而是返回一台 [LighthouseGLSurfaceView] 交给舞台用 `AndroidView` 承载 ⇒ [draw] 永不被调用。
 *
 * ## 为什么必须覆盖 [renderFps]
 * 舞台的 `FpsBadge` 量的是 **Compose 的 Choreographer 回调率**，而 GLSurfaceView 有
 * **自己独立的渲染循环**，两者完全解耦 ⇒ 不覆盖会出现「徽章 59 fps、实际 6.5 fps」
 * 的假象（`VisualizerRenderer.kt:45-58`，E52 已实测）。此处返回 GL 线程自测的帧率。
 *
 * ## 切走 / 切回
 * `onViewDetached` ⇒ `onPause()`（**暂停 + 保留**，方案 §4.9）；
 * 再 attach 从暂停处继续 —— ⛔ 不重置，否则 180 s 循环永远跑不完、看起来像卡死。
 */
class LighthouseRenderer(context: Context) : VisualizerRenderer {

    override val theme: VisualizerTheme = VisualizerTheme.LIGHTHOUSE

    // ⛔ 只持有 applicationContext（避免 Activity 泄漏，同 MOONLIT 的规矩）
    private val appContext: Context = context.applicationContext

    private var view: LighthouseGLSurfaceView? = null

    override val isViewBased: Boolean get() = true

    override fun onEnter(ctx: RenderContext) {
        // 180 s 循环从 0 开始；audio 调制层复位（静音 ⇒ 基线画面）
        view?.scene?.resetTimeline()
    }

    override fun createView(context: Context): View {
        val v = LighthouseGLSurfaceView(context)
        view = v
        return v
    }

    override fun onViewAttached() {
        view?.onResume()
    }

    override fun onViewDetached() {
        // 切主题 / 离台时 View 会被丢弃 ⇒ GL 资源不能等 EGL 上下文回收，走 queueEvent 释放。
        // 时间线本身仍保留（⛔ 不 reset），再 attach 时从暂停处继续。
        view?.releaseGlResources()
        view?.onPause()
    }

    override fun onExit() {
        // RendererSwapper 在硬切 / 淡出结束 / 离开舞台时调用；与 onViewDetached 双保险，
        // releaseGlIfCurrent 幂等（句柄置 0），重复释放安全。
        view?.releaseGlResources()
    }

    override fun renderFps(): Float = view?.currentFps() ?: 0f

    /** View 型旁路：舞台不会调到这里（保留空实现以满足接口） */
    override fun DrawScope.draw(frame: AudioFrame, ctx: RenderContext) = Unit

    /** 只读：applicationContext（单测断言不持有 Activity 用） */
    internal fun heldContext(): Context = appContext
}
