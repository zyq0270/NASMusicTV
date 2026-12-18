package com.nasmusic.tv.visualizer.forest

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.nasmusic.tv.NasMusicApp
import com.nasmusic.tv.visualizer.AudioFrame

/**
 * 原型 HTML 的 WebView 宿主（E59「完全移植」路线，所有者 2026-12-18 裁决）。
 *
 * - 页面文件是 `assets/forest_cabin/index.html`，与 `docs/森林溪畔小木屋-threejs.html`
 *   **逐字节相同**；three.js 场景、材质、贴图、阴影、水面 shader 全是原型原件。
 * - 本类只做两件事：① 等 `window.__DIORAMA__` 就绪后注入一段**不改变场景结构**的
 *   rAF 驱动（音频调时间流速 / 太阳强度 / 灯光脉冲 + §3.2 极慢镜头环绕）；② 以
 *   100 ms 粒度把 [AudioFrame] 以 JSON 推给页面。⛔ 不重画任何几何、不替换任何材质。
 * - 页面自身的 `requestAnimationFrame` 循环照常跑；`__DIORAMA__.setTime(t)` 只改
 *   时间相位，所有模块更新函数仍是原型自己的代码。镜头环绕走原型的
 *   `setView(...)`（方案 §3.2：方位/仰角错拍 + 能量微推），原型 `autoRotate=false`
 *   本身不转，故由桥接层驱动；`cameraDrift` 关不掉是 WebView 路线的已知偏差。
 * - 首帧前 WebView 先 `alpha=0`，`__READY__` 后淡入（带 5 s 兜底），消除打开时黑屏。
 */
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
internal class ForestCabinWebView(
    context: Context,
    private val appContext: Context,
) : WebView(context) {

    private val handler = Handler(Looper.getMainLooper())
    private var started = false
    private var injected = false
    private var lastFps = 0f
    private var lastFrame: AudioFrame? = null

    private val audioBridge = object {
        @JavascriptInterface
        fun reportFps(fps: Float) {
            lastFps = fps
        }
    }

    init {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = true
        settings.allowContentAccess = true
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        webViewClient = WebViewClient()
        addJavascriptInterface(audioBridge, "NasForestCabinNative")
        // 原型 body 背景是 #88b4c5 浅蓝（⛔ 6 位 0xRRGGBB 会当成 alpha=0 全透明 ⇒ 首帧前露黑底）。
        setBackgroundColor(0xFF88B4C5.toInt())
        // three.js 首帧（解析 881 KB + 建场景 + 编 shader）期间 canvas 尚未 clear，
        // 先隐藏 WebView，等 __READY__ 且桥接注入后再淡入，避免「打开效果一段黑屏」。
        alpha = 0f
        loadUrl("file:///android_asset/forest_cabin/index.html")
    }

    fun start() {
        if (started) return
        started = true
        handler.post(waitReady)
        handler.postDelayed(audioPump, AUDIO_TICK_MS)
        // 兜底：即便 __READY__ 迟到/检测失败，也要显示画面，绝不留黑屏。
        handler.postDelayed(fadeInFallback, READY_FALLBACK_MS)
    }

    fun stop() {
        started = false
        handler.removeCallbacks(waitReady)
        handler.removeCallbacks(audioPump)
        handler.removeCallbacks(fadeInFallback)
    }

    /** 舞台若直接推帧则记住，pump 里优先用它（公开分支无此回调）。 */
    fun pushFrame(frame: AudioFrame) {
        lastFrame = frame
    }

    fun currentFps(): Float = if (lastFps > 0f) lastFps else 0f

    private val waitReady = object : Runnable {
        override fun run() {
            if (!started || injected) return
            val probe = "(function(){try{return !!(window.__DIORAMA__ && window.__READY__)}catch(e){return false}})()"
            evaluateJavascript(probe) { value ->
                if ("true" == value) {
                    injected = true
                    evaluateJavascript(BRIDGE_JS) { Log.i(TAG, "bridge injected: $it") }
                    fadeIn()
                } else {
                    handler.postDelayed(this, READY_POLL_MS)
                }
            }
        }
    }

    /** 首帧就绪后淡入；READY 检测超时兜底，避免 WebView 永久隐藏。 */
    private fun fadeIn() {
        if (!started || !isAttachedToWindow) return
        animate().alpha(1f).setDuration(FADE_MS).start()
    }

    private val fadeInFallback = Runnable { fadeIn() }

    /** 100 ms 一次：取当前帧 → JSON → 页面全局 `window.NasForestCabin.setAudio(...)`。 */
    private val audioPump = object : Runnable {
        override fun run() {
            if (!started) return
            val frame = lastFrame ?: runCatching {
                (appContext as NasMusicApp).playerManager.spectrumRepository.frame
            }.getOrNull()
            if (frame != null && injected) {
                evaluateJavascript("NasForestCabin.setAudio(${frame.toJson()})", null)
            }
            handler.postDelayed(this, AUDIO_TICK_MS)
        }
    }

    private fun AudioFrame.toJson(): String {
        val sb = StringBuilder(640)
        sb.append("{\"bass\":").append(f3(bassRaw))
        sb.append(",\"mid\":").append(f3(mid))
        sb.append(",\"treble\":").append(f3(treble))
        sb.append(",\"energy\":").append(f3(energy))
        sb.append(",\"section\":").append(f3(sectionEnergy))
        sb.append(",\"beat\":").append(if (beat) "1" else "0")
        sb.append(",\"spectrum\":[")
        val bars = spectrum
        for (i in 0 until 64) {
            if (i > 0) sb.append(',')
            sb.append(f3(if (i < bars.size) bars[i] else 0f))
        }
        sb.append("]}")
        return sb.toString()
    }

    private fun f3(v: Float): String {
        val x = if (v.isFinite()) v.coerceIn(0f, 1f) else 0f
        return String.format(java.util.Locale.US, "%.3f", x)
    }

    companion object {
        private const val TAG = "ForestCabinWeb"
        private const val READY_POLL_MS = 100L
        private const val AUDIO_TICK_MS = 100L
        private const val FADE_MS = 350L
        /** 首帧兜底上限：低端机 881 KB three.js 初始化较慢，超时也要出画。 */
        private const val READY_FALLBACK_MS = 5000L

        /**
         * 注入的 JS：只驱动时间 / 光强 / 太阳强度，不改场景图。
         *
         * ⚠️ Kotlin 原始字符串里不能出现 `$`（会被当插值），JS 一律用字符串拼接。
         */
        private val BRIDGE_JS = """
(function(){
  if (window.NasForestCabin) return;
  var D = window.__DIORAMA__;
    var S = { audio:{bass:0,mid:0,treble:0,energy:0,section:0,beat:0,spectrum:[]},
            t:8.4, last:performance.now(), frames:0, fpsT:performance.now(), beatEnv:0,
            camReady:false, cam:null, tgt:null };
    // §3.2 极慢环绕常量（与 ForestCabinParams 逐值一致）：目标固定，方位/仰角错拍。
    var CAM = { tx:0.08, ty:1.49, tz:0.1, dist:31.15, az0:0.86, el0:0.47,
                azAmp:0.10, azT:90, elAmp:0.015, elT:67, energyPush:0.02 };
  window.NasForestCabin = {
    setAudio: function(a){ S.audio = a || S.audio; }
  };
    D.pause();
  function readCam(){
    var st = D.getState && D.getState();
    if (st && st.camera && st.target) { S.cam = st.camera; S.tgt = st.target; S.camReady = true; }
  }
  // §3.2 极慢环绕：dir=(sin(az)cos(el), sin(el), cos(az)cos(el)), pos=target+dir*dist。
  // ⛔ 用 D.setView 更新相机（原型自绘循环仍在跑，pause 只停时间推进）；不改场景图。
  function orbit(t, energy){
    if (!S.camReady) readCam();
    if (!S.camReady) return;
    var az = CAM.az0 + CAM.azAmp * Math.sin(2*Math.PI*t/CAM.azT);
    var el = CAM.el0 + CAM.elAmp * Math.sin(2*Math.PI*t/CAM.elT);
    var dist = CAM.dist * (1 - CAM.energyPush * (energy || 0));
    var tx = CAM.tx, ty = CAM.ty, tz = CAM.tz;
    var px = tx + dist * Math.sin(az) * Math.cos(el);
    var py = ty + dist * Math.sin(el);
    var pz = tz + dist * Math.cos(az) * Math.cos(el);
    D.setView(px, py, pz, tx, ty, tz);
  }
  function tick(){
    var now = performance.now();
    var dt = Math.min(0.05, Math.max(0, (now - S.last)/1000));
    S.last = now;
    var a = S.audio;
    S.t += dt * (0.62 + 0.55 * (a.mid || 0));
    S.beatEnv = Math.max(S.beatEnv * Math.exp(-dt/0.45), a.beat ? 1 : 0);
    D.setTime(S.t);
    orbit(S.t, a.energy);
    var atmo = D.modules && D.modules.atmosphere;
    if (atmo && atmo.sun) atmo.sun.intensity = 3.15 * (0.92 + 0.16 * (a.section || 0));
    var lights = D.modules && D.modules.cabin && D.modules.cabin.lights;
    if (lights && lights.length) {
      for (var i=0;i<lights.length;i++) {
        var L = lights[i];
        if (!L || !L.intensity) continue;
        if (L.userData.__base === undefined) L.userData.__base = L.intensity;
        L.intensity = L.userData.__base * (1 + 0.40 * (a.bass || 0)) + 0.30 * S.beatEnv;
      }
    }
    S.frames++;
    if (now - S.fpsT >= 1000) {
      window.NasForestCabinNative.reportFps(S.frames * 1000 / (now - S.fpsT));
      S.frames = 0; S.fpsT = now;
    }
    requestAnimationFrame(tick);
  }
  requestAnimationFrame(tick);
})();
""".trimIndent()
    }
}
