package com.nasmusic.tv.visualizer.qingcheng

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.google.gson.Gson
import com.nasmusic.tv.NasMusicApp
import com.nasmusic.tv.data.model.VisualizerTheme
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.visualizer.AudioFrame
import com.nasmusic.tv.visualizer.RenderContext
import com.nasmusic.tv.visualizer.VisualizerRenderer

/**
 * E60「雨后青城山」渲染器 —— B 站 Toy 山路的 WebView 移植（频谱驱动巡航 + 切歌换天气）。
 *
 * 方案：`docs/archive/e60-qingcheng-trail-plan.md`（第五轮）。
 *
 * 与 E41/E54 同模式：虚拟资产域 `appassets.androidplatform.net` + 100 ms 音频桥。
 * 页面与资产全部在 `assets/qingcheng/` 下，经 `shouldInterceptRequest` 流式提供。
 *
 * 电视端不可用：WebView = Chrome 39 解析不了 `?.`/`??`，且被 Compose 承载时只画首帧
 * （`docs/technical-overview.md` §10.215）—— 按所有者 2026-12-18 裁决不额外兼容。
 */
internal class QingchengTrailRenderer(context: Context) : VisualizerRenderer {
    override val theme = VisualizerTheme.QINGCHENG_TRAIL
    override val isViewBased get() = true
    override fun DrawScope.draw(frame: AudioFrame, ctx: RenderContext) {}

    private val appContext = context.applicationContext
    private val gson = Gson()
    private val handler = Handler(Looper.getMainLooper())
    private val cursor = WeatherCursor(KEYS)

    private var webView: WebView? = null
    private var root: View? = null            // createView 返回的外层 FrameLayout（封面叠在上面）
    private var cover: View? = null
    private var attached = false
    private var documentReady = false
    private var firstFrame = false
    private var apiVersion = 0                // 页面 Qingcheng.version（§4.4 握手）
    private var versionAsked = false          // 握手只在 page 重载后问一次（拿到就不再每 500 ms 问）
    private var versionWarned = false
    private var lastSongId: String? = null
    private var lastSongAt = 0L

    @Volatile private var lastFps = 0f
    private var lastPollMs = 0L
    private var envLabel = "雨后"

    private var eEnergy = 0f; private var eBass = 0f; private var eMid = 0f
    private var eTreble = 0f            // ⛔ 第五轮（裁决 ⑧⑨）：eBeat / eBpm / ePulse 全删，无消费者
    // （原 eBeat / eBpm / ePulse 三个字段随 §4.1 契约瘦身一并删除）
    private var seq = 0                       // 音频包序号（单调递增；页面靠它丢乱序包）
    // ⛔ 第五轮删除 lastBars：§4.1 已不含 bars（裁决 ⑨ 只要 4 个标量 gain）

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!attached || webView == null) return
            try { tick() } catch (e: Exception) { AppLog.e(TAG, "tick failed", e) }
            finally { if (attached) handler.postDelayed(this, TICK_MS) }
        }
    }

    companion object {
        private const val TAG = "Qingcheng"
        private const val TICK_MS = 100L
        private const val EMA_ALPHA = 0.35f
        private const val POLL_MS = 500L
        private const val READY_TIMEOUT_MS = 3000L
        private const val ASSET_HOST = "appassets.androidplatform.net"
        private const val ASSET_BASE = "https://appassets.androidplatform.net"
        private val KEYS = listOf("after", "clear", "fog", "rain")
        private val LABELS = mapOf("after" to "雨后", "clear" to "晴天", "fog" to "山雾", "rain" to "细雨")
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun createView(context: Context): View {
        val placeholder = TextView(context).apply {
            text = "正在准备山路…"
            gravity = Gravity.CENTER
            setTextColor(0xFFE8E2D0.toInt())
            setBackgroundColor(Color.BLACK)
        }
        val frame = FrameLayout(context).apply { setBackgroundColor(Color.BLACK) }

        val wv = WebView(context).apply {
            setBackgroundColor(Color.BLACK)
            settings.apply {
                javaScriptEnabled = true
                allowFileAccess = false
                domStorageEnabled = true                 // ⚠️ 唯一偏离 E54（§7.4）
                cacheMode = WebSettings.LOAD_NO_CACHE
            }
            // 禁焦三件套 + 不可点（E54:115-121）
            isFocusable = false
            isFocusableInTouchMode = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            isClickable = false
            isLongClickable = false
            // 宿主吞掉触摸：页面不需要触摸输入，避免与舞台手势冲突
            setOnTouchListener { _, _ -> true }

            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, art: Bitmap?) {
                    super.onPageStarted(view, url, art)
                    // 重载（webglcontextrestored → location.reload()）会把整页状态重新归零：
                    // 宿主侧也一并复位，否则旧 ready 标记让重载期还往未初始化页面推 setAudio，
                    // 且占位层再也回不来（首帧已出后已置 GONE）。
                    documentReady = false
                    firstFrame = false
                    apiVersion = 0
                    versionAsked = false
                    cover?.visibility = View.VISIBLE
                    // quality.js:25 的 key、:58-63 的读取格式（JSON {quality, scale}）。
                    // ⚠️ 必须写 auto（quality.js 把保存的 quality 当模式；写 "high" 会关掉自动适配）
                    view?.evaluateJavascript(
                        """localStorage.setItem('qingcheng-quality-v1','{"quality":"auto","scale":1}');""",
                        null
                    )
                }

                override fun shouldInterceptRequest(
                    view: WebView?, req: WebResourceRequest?
                ): WebResourceResponse? {
                    val url = req?.url?.toString() ?: return null
                    if (Uri.parse(url).host != ASSET_HOST) return null
                    val path = Uri.parse(url).path ?: "/"
                    if (path == "/favicon.ico" || path.endsWith("/favicon.ico"))
                        return emptyBody("image/x-icon")
                    if (!path.startsWith("/qingcheng/")) return emptyBody("text/plain")
                    val name = path.removePrefix("/qingcheng/")
                    return try {
                        WebResourceResponse(
                            mimeOf(name), "UTF-8", appContext.assets.open("qingcheng/$name")
                        )
                    } catch (e: Exception) {
                        AppLog.e(TAG, "asset not found: $name", e)
                        emptyBody("text/plain")          // ⛔ 永不返回 null
                    }
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?, req: WebResourceRequest?
                ): Boolean {
                    val u = req?.url ?: return true
                    if (u.host == ASSET_HOST) return false
                    AppLog.w(TAG, "blocked outbound: ${u.scheme}://${u.host}${u.path}")
                    return true
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    documentReady = true
                    handler.postDelayed({
                        if (!firstFrame) AppLog.w(TAG, "first frame >3s (ready timeout)")
                    }, READY_TIMEOUT_MS)
                }

                @RequiresApi(Build.VERSION_CODES.M)      // minSdk 22 ⇒ 必须标注（同 E54:185）
                override fun onReceivedError(
                    view: WebView?, req: WebResourceRequest?, err: WebResourceError?
                ) {
                    val u = req?.url?.toString() ?: ""
                    if (u.endsWith("/favicon.ico")) return
                    AppLog.e(TAG, "page/resource error ${err?.errorCode} ${err?.description} $u")
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                    val t = "JS[${m.messageLevel()}] ${m.message()} @${m.sourceId()}:${m.lineNumber()}"
                    if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) AppLog.e(TAG, t)
                    else AppLog.i(TAG, t)
                    return true
                }
            }
            loadUrl("$ASSET_BASE/qingcheng/index.html")
        }

        val match = FrameLayout.LayoutParams.MATCH_PARENT
        frame.addView(wv, FrameLayout.LayoutParams(match, match))
        frame.addView(placeholder, FrameLayout.LayoutParams(match, match))
        webView = wv
        cover = placeholder
        root = frame
        return frame
    }

    private fun mimeOf(name: String): String = when {
        name.endsWith(".html") -> "text/html"
        name.endsWith(".js") -> "application/javascript"
        name.endsWith(".css") -> "text/css"
        name.endsWith(".json") -> "application/json"
        name.endsWith(".png") -> "image/png"
        name.endsWith(".jpg") || name.endsWith(".jpeg") -> "image/jpeg"
        name.endsWith(".svg") -> "image/svg+xml"
        name.endsWith(".woff2") -> "font/woff2"
        name.endsWith(".mp3") -> "audio/mpeg"
        else -> "application/octet-stream"
    }

    private fun emptyBody(mime: String) = WebResourceResponse(
        mime, "UTF-8", java.io.ByteArrayInputStream(ByteArray(0))
    )

    override fun onViewAttached() {
        if (attached) return
        attached = true
        handler.postDelayed(tickRunnable, TICK_MS)
    }

    override fun onViewDetached() {
        attached = false
        handler.removeCallbacks(tickRunnable)
        val wv = webView; webView = null
        if (wv != null) handler.post { destroyWebView(wv) }   // ⛔ 不用 wv.post（C42）
    }

    override fun onExit() {
        attached = false
        handler.removeCallbacks(tickRunnable)
        val wv = webView; webView = null
        if (wv != null) handler.post { destroyWebView(wv) }
    }

    /** 幂等：摘掉外层 FrameLayout + destroy。⛔ wv 必须由调用方传进来 —— 字段 webView 已置空 */
    private fun destroyWebView(wv: WebView) {
        try { (root?.parent as? ViewGroup)?.removeView(root) } catch (_: Exception) {}
        try { wv.destroy() } catch (_: Exception) {}
        root = null; cover = null
    }

    override fun renderFps(): Float = lastFps
    override fun currentEnvLabel(): String = envLabel

    private fun tick() {
        if (webView == null || !documentReady) return
        spectrumFrame()?.let { f ->
            eEnergy = ema(eEnergy, f.energy)
            eBass = ema(eBass, f.bass)
            eMid = ema(eMid, f.mid)
            eTreble = ema(eTreble, f.treble)
            // ⛔ 第五轮删除（裁决 ⑧⑨）：ePulse / eBeat / eBpm 已无消费者
            // ⛔ 16 段 bars 聚合一并删除（§4.1 契约已不含 bars）⇒ lastBars 字段也删
            // 原实现（勿再写）：ePulse=ema(ePulse,f.pulse); eBeat=if(f.beat)1f else eBeat*0.80f;
            //   eBpm=if(f.bpm.isFinite()) f.bpm.coerceIn(0f,240f) else 0f;
            //   for (i in 0 until 16) { var s = 0f
            //     for (k in 0 until 4) s += safeUnit(f.spectrum[i * 4 + k])
            //     lastBars[i] = ((s / 4f) * 255f).toInt() }
            // 保留的只有 energy / bass / mid / treble 四个 EMA（§5.2 的四个 gain 各用一个）
            sendAudio()   // ⚠️ 上一段全是注释，这一行才是真正调用（勿随 bars 一起删掉）
        }
        poll()
    }

    private fun spectrumFrame(): AudioFrame? = try {
        (appContext as NasMusicApp).playerManager.spectrumRepository.frame
    } catch (t: Throwable) { null }

    private fun sendAudio() {
        if (apiVersion != 1) return              // §4.4 握手没过 ⇒ 不推音频（旧资源 / 脚本没起来）
        val p = mapOf(
            "energy" to safeUnit(eEnergy), "bass" to safeUnit(eBass),
            "mid" to safeUnit(eMid), "treble" to safeUnit(eTreble),
            "seq" to ++seq            // ⛔ 第五轮：beat / pulse / bpm / bars 已随 §4.1 契约瘦身删除
        )
        evalJs("Qingcheng.setAudio(${gson.toJson(p)})")
    }

    /** C44：NaN/Inf 一旦进 gson 会抛异常打死整条 100 ms 链 */
    private fun ema(old: Float, v: Float): Float {
        val i = if (v.isFinite()) v else 0f
        val o = if (old.isFinite()) old else 0f
        return o + (i - o) * EMA_ALPHA
    }

    private fun safeUnit(v: Float) = if (v.isFinite()) v.coerceIn(0f, 1f) else 0f

    private fun evalJs(script: String) {
        try { webView?.evaluateJavascript(script, null) } catch (_: Throwable) {}
    }

    override fun onFrame(frame: AudioFrame, ctx: RenderContext) {
        if (webView == null || !documentReady) return               // 页面还没就绪 ⇒ 不推进游标
        val id = ctx.songId ?: return
        if (id.isEmpty() || id == lastSongId) return
        val now = SystemClock.uptimeMillis()
        if (lastSongId != null && now - lastSongAt < 3000L) return   // 防抖：重复回调
        if (lastSongId != null) {                                    // 首曲不切
            val next = cursor.advance()
            envLabel = LABELS[next] ?: envLabel
            evalJs("Qingcheng.setWeather('$next')")
        }
        lastSongId = id
        lastSongAt = now
    }

    /** 上下键：与自动推进共用 cursor（§6.2 / §6.4）。⚠️ 舞台侧路由见 §7.9-③ */
    override fun requestEnvSwitch() {
        if (webView == null || !documentReady) return
        val next = cursor.advance()
        envLabel = LABELS[next] ?: envLabel
        evalJs("Qingcheng.setWeather('$next')")
    }

    private fun poll() {
        val now = SystemClock.uptimeMillis()
        if (now - lastPollMs < POLL_MS) return
        lastPollMs = now
        val wv = webView ?: return
        try {
            // §4.4 握手：版本只在重载后的第一次 poll 问（拿到即停，不用每 500 ms 都问）
            if (!versionAsked) {
                versionAsked = true
                wv.evaluateJavascript("(window.Qingcheng&&Qingcheng.version)||0") { v ->
                    val ver = v?.trim()?.trim('"')?.toIntOrNull() ?: 0
                    if (ver != apiVersion) {
                        apiVersion = ver
                        if (ver != 1 && !versionWarned) {
                            versionWarned = true
                            AppLog.w(TAG, "Qingcheng.version=$ver (expect 1): audio push disabled")
                        }
                    }
                }
            }
            wv.evaluateJavascript("Qingcheng.fps()") { v ->
                val f = v?.trim()?.trim('"')?.toFloatOrNull() ?: 0f
                lastFps = if (f.isFinite() && f > 0f) f else 0f
            }
            wv.evaluateJavascript("Qingcheng.ready()") { v ->
                if (v?.trim()?.trim('"') == "true" && !firstFrame) {
                    firstFrame = true
                    cover?.visibility = View.GONE          // 首帧已出，撤占位层
                }
            }
            wv.evaluateJavascript("Qingcheng.envLabel()") { v ->
                val s = v?.trim()?.trim('"') ?: ""
                // ⛔ 只认白名单值：Qingcheng 不存在时 evaluateJavascript 回 "null"，直接赋值会把标签刷成 "null"
                if (s in LABELS.values) envLabel = s
            }
        } catch (_: Throwable) {}
    }
}
