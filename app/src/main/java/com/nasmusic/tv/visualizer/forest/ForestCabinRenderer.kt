package com.nasmusic.tv.visualizer.forest

import android.content.Context
import android.view.View
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.nasmusic.tv.data.model.VisualizerTheme
import com.nasmusic.tv.visualizer.AudioFrame
import com.nasmusic.tv.visualizer.RenderContext
import com.nasmusic.tv.visualizer.VisualizerRenderer

/**
 * E59「林溪木屋」—— **原型 HTML 的 WebView 完整移植**（所有者 2026-12-18 裁决：
 * 先完全移植、不考虑电视；不再用手写 GLES 近似重画场景）。
 *
 * 画面 1:1 来自 `assets/forest_cabin/index.html`（与 `docs/森林溪畔小木屋-threejs.html`
 * 逐字节相同）。渲染器只负责把 `AudioFrame` 经 JS 桥喂进页面，页面内的 three.js
 * 场景、材质、贴图、阴影、水面 shader 全部是原型原件 —— 我方不改一行场景代码。
 *
 * View 型旁路：`createView()` 返回 [ForestCabinWebView]，舞台用 AndroidView 承载。
 */
class ForestCabinRenderer(context: Context) : VisualizerRenderer {

    override val theme: VisualizerTheme = VisualizerTheme.FOREST_CABIN
    override val isViewBased: Boolean get() = true

    private val appContext: Context = context.applicationContext
    private var web: ForestCabinWebView? = null

    override fun onEnter(ctx: RenderContext) {
        // 原型场景自管生命周期；同主题切画质不做任何事（幂等）。
    }

    override fun createView(context: Context): View {
        val v = ForestCabinWebView(context, appContext)
        web = v
        return v
    }

    override fun onViewAttached() {
        web?.start()
    }

    override fun onViewDetached() {
        web?.stop()
        web = null
    }

    override fun onExit() {
        web?.stop()
        web = null
    }

    override fun renderFps(): Float = web?.currentFps() ?: 0f

    /** 舞台若推送帧（私有覆盖层），直接转交；公开分支由 WebView 自行拉取。 */
    override fun onFrame(frame: AudioFrame, ctx: RenderContext) {
        web?.pushFrame(frame)
    }

    /** View 型旁路：舞台不会调到这里。 */
    override fun DrawScope.draw(frame: AudioFrame, ctx: RenderContext) = Unit
}
