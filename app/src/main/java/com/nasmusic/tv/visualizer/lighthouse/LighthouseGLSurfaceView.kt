package com.nasmusic.tv.visualizer.lighthouse

import android.annotation.SuppressLint
import android.util.Log
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent

/**
 * E57「灯塔」的 GL 载体（与 E55 [com.nasmusic.tv.visualizer.arcade.render.ArcadeGLSurfaceView]
 * 同一模式）。
 *
 * ## 上下文版本
 * 着色器按 **GLES 3.0** 写（`glUniform4fv` 数组 uniform / `sampler3D` / `glDrawElements`
 * 带 `GL_UNSIGNED_INT` 索引）⇒ 请求 3.0 上下文。
 *
 * ## 渲染分辨率（方案 §9.2，照抄 E52「方案 α」）
 *
 * 主画布 = **Surface 缓冲区**。场景按画质档位算出应有的渲染尺寸（原型 `te()`：像素按
 * `min(dpr, 2)` 封顶、再按档位像素预算缩小），由这里用 `holder.setFixedSize(w, h)` 让 Surface
 * 本身变小 ⇒ 合成器用**硬件缩放**放大（一遍缩放，零额外渲染开销）。
 *
 * ⛔ **不要自己 FBO → blit**：缩小渲染目标再放大是两遍填充率。
 * ⛔ `setFixedSize` 的基准必须是 **View 的布局尺寸**（[onSizeChanged]），不是 Surface 尺寸——
 * 后者在 `setFixedSize` 之后是缩小后的值，拿它当基准会一路缩到 0。
 * ⛔ `SurfaceHolder.setFixedSize` 是 window manager IPC ⇒ 经 [post] 转到主线程。
 *
 * ## 焦点口径（⛔ 与 E52/E55 一致）
 * `isFocusable = false` —— 方向键必须留给舞台的 Compose 焦点系统（←/→ 切主题）。
 * 代价：遥控器按键不会派发到这里，如实记录为验收缺口（同 E55）。
 */
@SuppressLint("ViewConstructor")
class LighthouseGLSurfaceView(
    context: Context,
) : GLSurfaceView(context) {

    internal val scene: LighthouseGlScene = LighthouseGlScene(context.applicationContext)

    /** 已施加的固定 Surface 尺寸（去重用；0 = 未施加）。 */
    private var fixedW = 0
    private var fixedH = 0

    init {
        setEGLContextClientVersion(3)
        // ⛔ **第 4 个参数（alpha）必须是 0**（E52 `HighwayGLSurfaceView` §4.5 D-GL-05 的真机教训：
        // 「GL 主题要**盖住** Compose 的背景层，有 alpha 就会与下层混合出脏色」）。
        // E57 首版写成 (8,8,8,**8**,24,0) ⇒ 手机上整个 App 界面从 GL 层底下透出来。
        // 深度要 24：海面 / 灯塔网格需要深度测试（E55 是 2D 场景才用 16）。
        setEGLConfigChooser(8, 8, 8, 0, 24, 0)
        setRenderer(scene)
        renderMode = RENDERMODE_CONTINUOUSLY
        // ⛔ 让出焦点：方向键必须留给 Compose 的焦点系统（同 E52 / WorldGlobe / E55）
        isFocusable = false
        isFocusableInTouchMode = false
        preserveEGLContextOnPause = true

        // ── 诊断：钉住画质档（弱 GPU 调参 / A/B 用；保留，同 E52 的 nasmusic_hw_scale）────────────────────
        //    `adb shell settings put global nasmusic_lh_level 9` ⇒ 钉在阶梯第 9 档（最低）
        //    `adb shell settings delete global nasmusic_lh_level` ⇒ 回到自适应
        //    只在**构造时**读一次（改完要退出再进效果）。沿用 E52 `nasmusic_hw_scale` 的开关模式。
        runCatching {
            val v = android.provider.Settings.Global.getInt(context.contentResolver, LEVEL_SETTING, 0)
            if (v in 1..LighthouseQuality.LADDER.size) {
                scene.pinLevel(v - 1)
                android.util.Log.i("Lighthouse", "quality level pinned to $v (nasmusic_lh_level=$v)")
            }
        }

        // ── 自适应接线（方案 §9.3）：场景在 **GL 线程**判定要换档；改 Surface 尺寸是
        //    window manager IPC ⇒ 这里转成主线程的 setFixedSize。
        scene.onRenderSizeChanged = { w, h -> post { applyFixedSize(w, h) } }
    }

    /** View 布局尺寸是渲染尺寸的推算基准（主线程写、场景里是 volatile 读）。 */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        scene.setViewSize(w, h)
    }

    /** 把 Surface 缓冲区尺寸钉成场景要的渲染尺寸。 */
    private fun applyFixedSize(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        if (w == fixedW && h == fixedH) return
        fixedW = w
        fixedH = h
        holder.setFixedSize(w, h)
    }

    /**
     * 释放 GL 资源（⛔ `glDelete*` 必须在 GL 线程 ⇒ 用 `queueEvent`；主线程只提交请求）。
     * 提交时快照上下文代次，执行时比对，防上下文重建后误删新句柄（E52 同款）。
     */
    fun releaseGlResources() {
        val generation = scene.currentGeneration()
        try {
            queueEvent { scene.releaseGlIfCurrent(generation) }
        } catch (t: Throwable) {
            // GL 线程已退出（AOSP 的 queueEvent 在线程退出时抛 RuntimeException）
            Log.w("Lighthouse", "queueEvent(release) failed: ${t.message}")
        }
    }

    /** 恢复播放：让场景重新热身（暂停期间的帧间隔不能算「慢」）。 */
    override fun onResume() {
        super.onResume()
        scene.onResume()
    }

    // ── 触摸：**穿透**给 Compose（手势归舞台管）────────────────────────────
    // ⛔ 必须返回 false（不消费）：AOSP 的 `GLSurfaceView.onTouchEvent` 返回 true ⇒ 会把触摸吃掉
    //    ⇒ Compose 的手势（竖滑 / 横滑）收不到事件。E52 真机实测（2026-11-02）覆盖之后竖滑生效。
    //    ⚠️ 返回 false 意味着本 View 不是触摸目标 ⇒ 只会收到 ACTION_DOWN，别在这里自己判滑动。
    override fun onTouchEvent(event: MotionEvent): Boolean = false

    fun currentFps(): Float = scene.currentFps()

    companion object {
        /** `Settings.Global` 的键名：钉住画质档（1..N；0 / 缺省 = 自适应）。诊断用；保留（同 E52 的 `nasmusic_hw_scale`）。 */
        const val LEVEL_SETTING = "nasmusic_lh_level"
    }
}
