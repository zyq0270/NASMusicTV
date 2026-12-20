package com.nasmusic.tv.visualizer.forest

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.nasmusic.tv.data.model.VisualQuality
import com.nasmusic.tv.data.model.VisualizerTheme
import com.nasmusic.tv.visualizer.AudioFrame
import com.nasmusic.tv.visualizer.RenderContext
import com.nasmusic.tv.visualizer.VisualizerRenderer

/**
 * E59「林溪木屋」—— **原型 HTML 的 WebView 完整移植**（所有者 2026-12-18 裁决：
 * 先完全移植、不考虑电视；不再用手写 GLES 近似重画场景）。
 *
 * 画面 1:1 来自 `assets/forest_cabin/index.html`（与 `docs/archive/森林溪畔小木屋-threejs.html`
 * 逐字节相同）。渲染器只负责把 `AudioFrame` 经 JS 桥喂进页面，页面内的 three.js
 * 场景、材质、贴图、阴影、水面 shader 全部是原型原件 —— 我方不改一行场景代码。
 *
 * View 型旁路：`createView()` 返回 [ForestCabinWebView]，舞台用 AndroidView 承载。
 * 生命周期（审查 H4）：`onViewDetached` / `onExit` 先 `stop()`（暂停页面）再由主线程
 * Handler 延后 `destroy()`（不能同步 destroy：AndroidView 的 view 可能仍挂在组合销毁流程中）。
 * `forest/` 下其余 GLES 类（`ForestCabinGLSurfaceView` / `ForestCabinScene` 等）是早期
 * 手写 GLES 实现，**当前未接线**（仅单测引用），保留供后续评估；实际运行走本类 WebView 路线。
 */
class ForestCabinRenderer(context: Context) : VisualizerRenderer {

    override val theme: VisualizerTheme = VisualizerTheme.FOREST_CABIN
    override val isViewBased: Boolean get() = true

    private val appContext: Context = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private var web: ForestCabinWebView? = null
    private var quality: VisualQuality = VisualQuality.MEDIUM

    override fun onEnter(ctx: RenderContext) {
        // 审查 M3：WebView 路线也按画质档位调 three.js 像素比（同主题切画质幂等更新）
        quality = ctx.quality
        web?.setQuality(quality)
    }

    override fun createView(context: Context): View {
        val v = ForestCabinWebView(context, appContext)
        v.setQuality(quality)
        web = v
        return v
    }

    override fun onViewAttached() {
        web?.start()
    }

    override fun onViewDetached() {
        val v = web
        web = null
        v?.stop()
        // 审查 H4：照搬 WorldGlobeRenderer.destroyWebView 基线 —— 不能同步 destroy，
        // 由主线程 Handler 延后销毁；幂等。
        if (v != null) handler.post { destroyWebView(v) }
    }

    override fun onExit() {
        val v = web
        web = null
        v?.stop()
        if (v != null) handler.post { destroyWebView(v) }
    }

    /** 幂等的 WebView 销毁：摘父容器 + destroy（重复调用安全）。 */
    private fun destroyWebView(wv: WebView) {
        try {
            (wv.parent as? ViewGroup)?.removeView(wv)
        } catch (_: Exception) {
        }
        try {
            wv.destroy()
        } catch (_: Exception) {
        }
    }

    override fun renderFps(): Float = web?.currentFps() ?: 0f

    /** 舞台若推送帧（私有覆盖层），直接转交；公开分支由 WebView 自行拉取。 */
    override fun onFrame(frame: AudioFrame, ctx: RenderContext) {
        web?.pushFrame(frame)
    }

    /** View 型旁路：舞台不会调到这里。 */
    override fun DrawScope.draw(frame: AudioFrame, ctx: RenderContext) = Unit
}
