package com.nasmusic.tv.visualizer.forest

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.nasmusic.tv.NasMusicApp
import com.nasmusic.tv.data.model.VisualQuality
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
 *   时间相位，所有模块更新函数仍是原型自己的代码。镜头环绕**直接改** `D.camera` /
 *   `D.controls`（审查 H6：原型 `setView` 内部自带一次 `C1.render`，旧实现叠页面自身
 *   循环与 `setTime` 的 render ⇒ 每帧渲染 3 次）；`setTime` 调用期间临时屏蔽
 *   `renderer.render`，整帧只由页面 `e0` 循环渲染一次。
 * - 画质档位（审查 M3）：WebView 路线按 [VisualQuality] 调 three.js `setPixelRatio`
 *   （HIGH 默认 DPR / MEDIUM 封顶 1 / LOW 0.75），不再完全忽略档位。
 * - 安全与焦点（审查 H5 / M1）：与 WorldGlobe/EcoGlobe 基线一致 —— 关掉 file/content 访问
 *   与 domStorage、拦截离开本资产页的导航、WebView 子树让出 Android 焦点。
 * - 首帧前 WebView 先 `alpha=0`，`__READY__` 后淡入（带 5 s 兜底），消除打开时黑屏。
 */
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
internal class ForestCabinWebView(
    context: Context,
    private val appContext: Context,
    initialQuality: VisualQuality = VisualQuality.MEDIUM,
) : WebView(context) {

    private val handler = Handler(Looper.getMainLooper())
    private var started = false
    private var injected = false
    /** L4：READY 探测不再依赖 evaluateJavascript 回调推进，独立计数封顶。 */
    private var readyAttempts = 0
    /** L5：fadeIn 未 attach 时限次重试，避免只靠 5s 兜底。 */
    private var fadeInTries = 0
    @Volatile
    private var lastFps = 0f
    private var lastFrame: AudioFrame? = null
    private var quality: VisualQuality = initialQuality

    private val audioBridge = object {
        @JavascriptInterface
        fun reportFps(fps: Float) {
            lastFps = fps
        }
    }

    init {
        settings.javaScriptEnabled = true
        // 审查 M1：与 WorldGlobe/EcoGlobe 基线一致。页面是单文件内联脚本，
        // `file:///android_asset/` 不受 allowFileAccess 影响；关掉后不给页面留读本地文件通道。
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.domStorageEnabled = false
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        // 审查 H5：禁焦五条（WorldGlobeRenderer/EcoGlobeRenderer 同款）——
        // WebView 子树必须完全让出 Android 视图焦点，否则电视遥控器方向键被路由到
        // WebView，Compose 焦点系统（切效果/返回）失效；点击/长按也不得消费舞台手势。
        isFocusable = false
        isFocusableInTouchMode = false
        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        isClickable = false
        isLongClickable = false
        webViewClient = object : WebViewClient() {
            /** 审查 M1：只允许本资产页；任何离开资产目录的主框架导航一律拦截。 */
            private fun isAllowedAssetUrl(url: String?): Boolean =
                url != null && url.startsWith(ASSET_PAGE_PREFIX)

            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean =
                !isAllowedAssetUrl(url)

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean =
                !isAllowedAssetUrl(request?.url?.toString())
        }
        addJavascriptInterface(audioBridge, "NasForestCabinNative")
        // 原型 body 背景是 #88b4c5 浅蓝（⛔ 6 位 0xRRGGBB 会当成 alpha=0 全透明 ⇒ 首帧前露黑底）。
        setBackgroundColor(0xFF88B4C5.toInt())
        // three.js 首帧（解析 881 KB + 建场景 + 编 shader）期间 canvas 尚未 clear，
        // 先隐藏 WebView，等 __READY__ 且桥接注入后再淡入，避免「打开效果一段黑屏」。
        alpha = 0f
        loadUrl(ASSET_PAGE_URL)
    }

    /** 审查 M3：WebView 路线也响应画质档位（HIGH=0 / MEDIUM=1 / LOW=2）。 */
    fun setQuality(q: VisualQuality) {
        quality = q
        if (injected) {
            evaluateJavascript("NasForestCabin.setQuality(${qualityOrdinal()})", null)
        }
    }

    private fun qualityOrdinal(): Int = when (quality) {
        VisualQuality.HIGH -> 0
        VisualQuality.MEDIUM -> 1
        VisualQuality.LOW -> 2
    }

    fun start() {
        if (started) return
        started = true
        readyAttempts = 0
        fadeInTries = 0
        handler.post(readyPoll)
        handler.postDelayed(audioPump, AUDIO_TICK_MS)
        // 兜底：即便 __READY__ 迟到/检测失败，也要显示画面，绝不留黑屏。
        handler.postDelayed(fadeInFallback, READY_FALLBACK_MS)
    }

    fun stop() {
        started = false
        handler.removeCallbacks(readyPoll)
        handler.removeCallbacks(fadeInRetry)
        handler.removeCallbacks(audioPump)
        handler.removeCallbacks(fadeInFallback)
        // 审查 H4：摘离时暂停页面 JS/渲染（destroy 由渲染器在脱离组合后主线程延后执行）
        try {
            onPause()
        } catch (_: Exception) {
        }
    }

    /** 舞台若直接推帧则记住，pump 里优先用它（公开分支无此回调）。 */
    fun pushFrame(frame: AudioFrame) {
        lastFrame = frame
    }

    fun currentFps(): Float = if (lastFps > 0f) lastFps else 0f

    /**
     * L4（第二轮）：自我调度不再写在 evaluateJavascript 回调里 —— 回调一旦丢失（页面重载/
     * WebView 异常）轮询会永久停止，画面永远不跟音乐。改成由 Runnable 自行 postDelayed，
     * 回调只负责注入；注入本身幂等（BRIDGE_JS 首行判断 window.NasForestCabin）。
     */
    private val readyPoll = object : Runnable {
        override fun run() {
            if (!started || injected) return
            if (readyAttempts >= READY_MAX_ATTEMPTS) return
            readyAttempts++
            val probe = "(function(){try{return !!(window.__DIORAMA__ && window.__READY__)}catch(e){return false}})()"
            evaluateJavascript(probe) { value ->
                if ("true" == value) {
                    // L3（第二轮）：injected 必须在 BRIDGE_JS 执行完之后才置位，
                    // 否则 100ms 的 audioPump 会调用尚未定义的 NasForestCabin.setAudio。
                    evaluateJavascript(BRIDGE_JS) {
                        Log.i(TAG, "bridge injected: $it")
                        injected = true
                        evaluateJavascript("NasForestCabin.setQuality(${qualityOrdinal()})", null)
                    }
                    fadeIn()
                }
            }
            handler.postDelayed(this, READY_POLL_MS)
        }
    }

    /** 首帧就绪后淡入；未 attach 时限次短间隔重试，最坏仍有 READY 超时兜底。 */
    private fun fadeIn() {
        if (!started) return
        if (isAttachedToWindow) {
            animate().alpha(1f).setDuration(FADE_MS).start()
            return
        }
        if (fadeInTries < FADE_RETRY_MAX) {
            fadeInTries++
            handler.postDelayed(fadeInRetry, FADE_RETRY_MS)
        }
    }

    private val fadeInRetry = Runnable { fadeIn() }
    private val fadeInFallback = Runnable { fadeIn() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // L5：探测可能早于 attach 完成；attach 后主动再试一次，不等 5s 兜底。
        if (started) fadeIn()
    }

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
        /** L4：最多探测 60 次（6s），超过后停止轮询，仍保留 5s 淡入兜底。 */
        private const val READY_MAX_ATTEMPTS = 60
        /** L5：未 attach 时最多重试 10 次 × 100ms。 */
        private const val FADE_RETRY_MAX = 10
        private const val FADE_RETRY_MS = 100L
        private const val AUDIO_TICK_MS = 100L
        private const val FADE_MS = 350L
        /** 首帧兜底上限：低端机 881 KB three.js 初始化较慢，超时也要出画。 */
        private const val READY_FALLBACK_MS = 5000L
        private const val ASSET_PAGE_URL = "file:///android_asset/forest_cabin/index.html"
        private const val ASSET_PAGE_PREFIX = "file:///android_asset/forest_cabin/"

        /**
         * 注入的 JS：只驱动时间 / 光强 / 太阳强度 / 相机，不改场景图。
         *
         * ⚠️ Kotlin 原始字符串里不能出现 `$`（会被当插值），JS 一律用字符串拼接。
         */
        private val BRIDGE_JS = """
(function(){
  if (window.NasForestCabin) return;
  var D = window.__DIORAMA__;
  var S = { audio:{bass:0,mid:0,treble:0,energy:0,section:0,beat:0,spectrum:[]},
            t:8.4, last:performance.now(), frames:0, fpsT:performance.now(), beatEnv:0,
            quality:1 };
  // §3.2 极慢环绕常量（与 ForestCabinParams 逐值一致）：目标固定，方位/仰角错拍。
  var CAM = { tx:0.08, ty:1.49, tz:0.1, dist:31.15, az0:0.86, el0:0.47,
              azAmp:0.10, azT:90, elAmp:0.015, elT:67, energyPush:0.02 };
  // 审查 M2：竖屏/窄画幅三档预设（与 ForestCabinParams.PORTRAIT_PRESETS 逐值一致；原型 j1()）。
  function presetFor(aspect){
    if (aspect < 0.75) return { fov:54, dist:51, ty:1.52 };
    if (aspect < 1.05) return { fov:44, dist:38.7, ty:1.55 };
    if (aspect < 1.32) return { fov:39, dist:34.4, ty:1.52 };
    return { fov:36, dist:31.15, ty:1.49 };
  }
  // 审查 H6：原型 setTime 内部会 C1.render；页面自身 e0 循环每帧也会 render。
  // 调 setTime 期间临时屏蔽 renderer.render，保证整帧只由 e0 渲染一次。
  var R = D.renderer;
  var rawRender = R && R.render;
  function setTimeNoRender(t){
    if (R && rawRender) {
      R.render = function(){};
      try { D.setTime(t); } finally { R.render = rawRender; }
    } else {
      D.setTime(t);
    }
  }
  // 审查 M3：WebView 路线响应画质档位（0=HIGH 1=MEDIUM 2=LOW），调 three.js 像素比降载。
  function applyQuality(q){
    S.quality = q;
    if (!R || !R.setPixelRatio) return;
    var dpr = Math.min(window.devicePixelRatio || 1, 2);
    var ratio = q === 0 ? dpr : (q === 1 ? Math.min(dpr, 1) : 0.75);
    R.setPixelRatio(ratio);
  }
  // M7（第二轮）：原型 V1() 的 resize 监听无条件 setPixelRatio(min(dpr,2))，
  // 会把 MEDIUM/LOW 降档冲掉。本监听在 V1 之后注册，resize 时后执行 ⇒ 重放当前档位。
  window.addEventListener('resize', function(){ applyQuality(S.quality); });
  window.NasForestCabin = {
    setAudio: function(a){ S.audio = a || S.audio; },
    setQuality: function(q){ applyQuality(q); }
  };
  D.pause();
  // 审查 H6 / M2：直接改相机与 controls，不调 D.setView（setView 内部会额外 render）。
  function orbit(t, energy){
    var cam = D.camera, ctl = D.controls;
    if (!cam || !ctl) return;
    var w = window.innerWidth || 16, h = window.innerHeight || 9;
    var aspect = h > 0 ? w / h : 16 / 9;
    var pre = presetFor(aspect);
    if (cam.fov !== pre.fov || Math.abs((cam.aspect || 0) - aspect) > 1e-4) {
      cam.fov = pre.fov; cam.aspect = aspect; cam.updateProjectionMatrix();
    }
    var az = CAM.az0 + CAM.azAmp * Math.sin(2*Math.PI*t/CAM.azT);
    var el = CAM.el0 + CAM.elAmp * Math.sin(2*Math.PI*t/CAM.elT);
    var dist = pre.dist * (1 - CAM.energyPush * (energy || 0));
    var tx = CAM.tx, ty = pre.ty, tz = CAM.tz;
    var px = tx + dist * Math.sin(az) * Math.cos(el);
    var py = ty + dist * Math.sin(el);
    var pz = tz + dist * Math.cos(az) * Math.cos(el);
    ctl.target.set(tx, ty, tz);
    cam.position.set(px, py, pz);
    cam.lookAt(ctl.target);
    ctl.update();
  }
  function tick(){
    try {
      var now = performance.now();
      var dt = Math.min(0.05, Math.max(0, (now - S.last)/1000));
      S.last = now;
      var a = S.audio;
      S.t += dt * (0.62 + 0.55 * (a.mid || 0));
      S.beatEnv = Math.max(S.beatEnv * Math.exp(-dt/0.45), a.beat ? 1 : 0);
      setTimeNoRender(S.t);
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
    } catch (e) {
      // 审查 L1：桥接异常不得中断 rAF 链（否则画面不再跟音乐）
    } finally {
      requestAnimationFrame(tick);
    }
  }
  requestAnimationFrame(tick);
})();
""".trimIndent()
    }
}
