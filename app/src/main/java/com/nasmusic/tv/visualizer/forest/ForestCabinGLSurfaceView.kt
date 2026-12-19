package com.nasmusic.tv.visualizer.forest

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.util.Log
import android.view.MotionEvent

/**
 * E59「林溪木屋」的 GL 载体（与 E57 `LighthouseGLSurfaceView` 同模式）。
 *
 * - **GLES 3.0**：`setEGLContextClientVersion(3)`。
 * - **EGL 配置 `(8,8,8,0,24,0)`**：第 4 个参数 alpha 必须为 0（否则下层 Compose 界面会透出来）；
 *   深度 24 位供 3D 场景深度测试。
 * - **渲染分辨率**：`holder.setFixedSize(w, h)`（硬件缩放，零额外渲染开销），
 *   ⛔ 基准是 View 布局尺寸（[onSizeChanged]），不是 Surface 尺寸；`setFixedSize` 是 window manager IPC
 *   ⇒ 经 `post` 转到主线程。
 * - **焦点让出**：`isFocusable = false`；`onTouchEvent` 返回 false 让触摸穿透给舞台手势。
 * - **钉档开关**：`adb shell settings put global nasmusic_fc_level N`（1..5；0/缺省 = 自适应），
 *   构造时读一次。
 */
@SuppressLint("ViewConstructor")
class ForestCabinGLSurfaceView(context: Context) : GLSurfaceView(context) {

    internal val scene: ForestCabinScene = ForestCabinScene(context.applicationContext)

    private var fixedW = 0
    private var fixedH = 0

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 0, 24, 0)
        setRenderer(scene)
        renderMode = RENDERMODE_CONTINUOUSLY
        isFocusable = false
        isFocusableInTouchMode = false
        preserveEGLContextOnPause = true

        runCatching {
            val v = android.provider.Settings.Global.getInt(context.contentResolver, ForestCabinQuality.LEVEL_SETTING, 0)
            if (v in 1..ForestCabinQuality.LADDER.size) {
                scene.pinLevel(v - 1)
                Log.i("ForestCabin", "quality level pinned to $v (${ForestCabinQuality.LEVEL_SETTING}=$v)")
            }
        }

        scene.onRenderSizeChanged = { w, h -> post { applyFixedSize(w, h) } }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        scene.setViewSize(w, h)
    }

    private fun applyFixedSize(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        if (w == fixedW && h == fixedH) return
        fixedW = w
        fixedH = h
        holder.setFixedSize(w, h)
    }

    /** 释放 GL 资源（`glDelete*` 必须在 GL 线程 ⇒ `queueEvent`；快照上下文代次防误删新句柄）。 */
    fun releaseGlResources() {
        val generation = scene.currentGeneration()
        try {
            queueEvent { scene.releaseGlIfCurrent(generation) }
        } catch (t: Throwable) {
            Log.w("ForestCabin", "queueEvent(release) failed: ${t.message}")
        }
    }

    override fun onResume() {
        super.onResume()
        // 审查 M4：scene.onResume 里有 glDeleteSync 与帧统计字段重置 —— 主线程没有 EGL 上下文，
        // 必须在 GL 线程执行（否则 GL 调用无效/报错，且与 onDrawFrame 读写竞态）。
        queueEvent { scene.onResume() }
    }

    /** 触摸穿透给 Compose（手势归舞台管）。⛔ 必须返回 false。 */
    override fun onTouchEvent(event: MotionEvent): Boolean = false

    fun currentFps(): Float = scene.currentFps()
}
