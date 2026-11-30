package com.nasmusic.tv.visualizer.renderers

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint as AndroidPaint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import com.nasmusic.tv.data.model.VisualizerTheme
import com.nasmusic.tv.visualizer.AudioFrame
import com.nasmusic.tv.visualizer.CassetteKeyHit
import com.nasmusic.tv.visualizer.CassetteLabelLayout
import com.nasmusic.tv.visualizer.CassetteQueueWindow
import com.nasmusic.tv.visualizer.CassetteReelGeometry
import com.nasmusic.tv.visualizer.CassetteTransport
import com.nasmusic.tv.visualizer.CassetteTransportState
import com.nasmusic.tv.visualizer.RenderContext
import com.nasmusic.tv.visualizer.SpectrumContract
import com.nasmusic.tv.visualizer.TransportAction
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * E56「磁带」：复古卡带录音机频谱（视觉参照 `docs/cassette-tape.html`）。
 *
 * ## 四条验收口径
 * - **R1** 木纹侧板 / 金属机身 / 双 VU 表 / 透明磁带仓 / 5 个走带键；卷轴转向与走带方向一致
 *   （使用 [CassetteReelGeometry.seamAngleDeg]，卷轴恒逆时针；切曲不是倒带）。
 * - **R2** 实现 [CassetteTransport]，舞台把遥控器上/下/确认（与手机滑/点）转成焦点移动与动作。
 * - **R3** VU 取 `frame.bass` / `frame.mid` / `frame.treble` 真值，指数平滑 + 峰值保持；
 *   ⛔ 没有任何随机源，静音时指针自然归零。左右表是频段拆分模拟，不是真立体声声道电平。
 * - **R4** 标签 4 行取 `RenderContext.cassetteQueue`，当前曲加黑加粗，`songId` 变化即前移刷新。
 *
 * ## 性能账
 * 静态底图（L0/L1）按画幅烘焙一次；`drawContent` 内只用复用的 Paint/Path/CharArray，
 * ⛔ 不分配 Paint / Path / RectF / 字符串，⛔ 不持有 `AudioFrame` 跨帧。
 */
class CassetteTapeRenderer : RendererFx(), CassetteTransport {

    override val theme = VisualizerTheme.CASSETTE_TAPE
    override val postFx = PostFx(vignette = 0.42f, grain = 0.022f)

    // E56 验收 V5：歌词 / 歌名 / 艺术家由舞台家具层叠加（本效果只在磁带标签上画队列）。
    // ⛔ 不再覆盖 furniture：基类默认即 EffectFurniture.DEFAULT（lyricTopBar / songInfo 全开）。
    //   覆盖成 false 会让舞台把歌词条与歌曲信息一起关掉，屏幕上什么都不显示。

    // ── 焦点 / 走带 ──────────────────────────────────────────────
    /** 纯逻辑委托给 [CassetteTransportState]，单测可脱离 Android 验证循环边界。 */
    private val transport = CassetteTransportState()
    private val keyCenters get() = CassetteKeyHit.CENTERS

    override fun moveFocus(delta: Int): Int = transport.moveFocus(delta)
    override fun focusedAction(): TransportAction = transport.focusedAction()

    /** 手机点击：把画布像素逆变换回设计画幅后按落点命中，⛔ 不看焦点。 */
    override fun actionAtCanvas(canvasX: Float, canvasY: Float): TransportAction? {
        if (baseScale <= 0f) return null
        return CassetteKeyHit.actionAtDesign(
            (canvasX - baseOx) / baseScale,
            (canvasY - baseOy) / baseScale
        )
    }

    // ── VU 机械惯性 ──────────────────────────────────────────────
    /** 约 300ms 机械响应：上升 120ms、回落 400ms，峰值保持 1.2s 后缓降。 */
    private class VuMeter {
        var value = 0f
        var peak = 0f
        private var peakHoldMs = 0L

        fun update(target: Float, dtMs: Long) {
            val tau = if (target > value) 120f else 400f
            val k = 1f - exp(-dtMs / tau)
            value += (target - value) * k
            if (value >= peak) {
                peak = value
                peakHoldMs = 0L
            } else {
                peakHoldMs += dtMs
                if (peakHoldMs > 1200L) peak = maxOf(value, peak - dtMs * 0.0004f)
            }
        }

        fun reset() {
            value = 0f
            peak = 0f
            peakHoldMs = 0L
        }
    }

    private val vuLeft = VuMeter()
    private val vuRight = VuMeter()

    /** 表头指针角度：-44°…+40°（与 HTML 的 `@keyframes vu` 同口径）。 */
    internal fun needleAngle(level: Float): Float = -44f + 84f * level.coerceIn(0f, 1f)

    // ── 卷轴相位（单调时钟，静音冻结）──────────────────────────────
    private var lastTimeMs = -1L
    private var phaseLeft = 0f
    private var phaseRight = 0f
    private var flowPhase = 0f

    // ── 歌名窗口 ─────────────────────────────────────────────────
    private var lastSongId: String? = null
    /** 验收 V4：队列/索引经 LaunchedEffect 直写，可能比 songId 晚一帧 ⇒ 三者都纳入刷新判据。 */
    private var lastQueueIndex = -1
    private var lastQueueSize = -1
    private var lastQueueHead: String? = null
    private var lastArtistHead: String? = null
    private val rows = arrayOf("", "", "", "")
    private val artistRows = arrayOf("", "", "", "")
    private val rowTextPaint = TextPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        textSize = 19f
        color = 0xFF2B3A4A.toInt()
    }
    private val rowCurrentPaint = TextPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        textSize = 19f
        color = 0xFF2B3A4A.toInt()
        isFakeBoldText = true                    // 「当前曲加黑」
    }
    private val rowDimPaint = TextPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        textSize = 19f
        color = 0x992B3A4A.toInt()
    }
    // 艺术家：字号比歌名略小，右对齐；当前曲加黑、其余半透明。
    private val rowArtistCurrentPaint = TextPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        textSize = 16f
        color = 0xFF2B3A4A.toInt()
        isFakeBoldText = true
        textAlign = AndroidPaint.Align.RIGHT
    }
    private val rowArtistDimPaint = TextPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        textSize = 16f
        color = 0x992B3A4A.toInt()
        textAlign = AndroidPaint.Align.RIGHT
    }

    /** 与 §9.2 同一判据：首帧队列晚到时也要能补刷新。 */
    private fun refreshRows(ctx: RenderContext) {
        val titles = CassetteQueueWindow.rows(ctx.cassetteQueue, ctx.cassetteIndex)
        val artists = CassetteQueueWindow.rows(ctx.cassetteArtists, ctx.cassetteIndex)
        for (k in 0..3) {
            // 先截断艺术家到上限，再按其实测宽度让出歌名空间 ⇒ 两者永不重叠。
            val artist = if (artists[k].isEmpty()) "" else
                TextUtils.ellipsize(
                    artists[k], rowArtistCurrentPaint, CassetteLabelLayout.MAX_ARTIST_W,
                    TextUtils.TruncateAt.END
                ).toString()
            artistRows[k] = artist
            val available = CassetteLabelLayout.titleWidth(
                if (artist.isEmpty()) 0f else rowArtistCurrentPaint.measureText(artist)
            )
            rows[k] = if (titles[k].isEmpty()) "" else
                TextUtils.ellipsize(titles[k], rowTextPaint, available, TextUtils.TruncateAt.END).toString()
        }
    }

    // ── 复用的绘制对象（帧内零分配）───────────────────────────────
    private val bitmapPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG)
    private val tapePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF231811.toInt() }
    private val woundDarkPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0x6B000000.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 2f
    }
    private val woundLightPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0x388B6A52.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 1f
    }
    private val seamPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0xB3A98263.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 2f
    }
    private val hubPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFD6D6DC.toInt() }
    private val hubRingPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF7F7F86.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 1.5f
    }
    private val hubSpokePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF8F8F96.toInt() }
    private val hubCorePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF3A3A40.toInt() }
    private val flowPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0x8CC9A07A.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 1.8f
    }
    private val needlePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFE8533F.toInt() }
    private val peakPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFD6453B.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 3f
    }
    private val pivotPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFC9C4B6.toInt() }
    private val focusPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFF8A5C.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 4f
    }
    private val ledPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
    private val counterPaint = TextPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        typeface = android.graphics.Typeface.MONOSPACE
        textSize = 27f
        color = 0xFFFF9D5C.toInt()
        isFakeBoldText = true
        textAlign = AndroidPaint.Align.CENTER
    }
    private val counterChars = charArrayOf('0', '0', '0', '0')

    // ── 静态底图缓存 ─────────────────────────────────────────────
    private var baseBitmap: Bitmap? = null
    private var baseW = -1
    private var baseH = -1
    private var baseScale = 1f
    private var baseOx = 0f
    private var baseOy = 0f

    override fun onEnterContent(ctx: RenderContext) {
        lastTimeMs = -1L
        phaseLeft = 0f
        phaseRight = 0f
        flowPhase = 0f
        vuLeft.reset()
        vuRight.reset()
        lastSongId = null
        lastQueueIndex = -1
        lastQueueSize = -1
        lastQueueHead = null
        lastArtistHead = null
        rows.fill("")
        artistRows.fill("")
        transport.reset()
        baseW = -1
    }

    override fun onExitContent() {
        baseBitmap?.let { runCatching { if (!it.isRecycled) it.recycle() } }
        baseBitmap = null
        baseW = -1
    }

    override fun DrawScope.drawContent(frame: AudioFrame, ctx: RenderContext, fx: FxFrame) {
        val w = size.width.toInt()
        val h = size.height.toInt()
        if (w <= 0 || h <= 0) return
        if (baseW != w || baseH != h) bakeBase(w, h)
        val bmp = baseBitmap ?: return

        // 单调时钟：⛔ 不用 System.currentTimeMillis()
        val dtMs = if (lastTimeMs < 0L) 0L else (frame.timeMs - lastTimeMs).coerceIn(0L, 100L)
        lastTimeMs = frame.timeMs

        // R3：真值来自三频段（⛔ 不用经 gamma 压缩的 spectrum[]）。
        // 静音 ⇒ 目标 0 ⇒ 指针自然回零，没有随机抖动。
        val playing = frame.energy >= SpectrumContract.MIN_AMPLITUDE
        val leftTarget: Float
        val rightTarget: Float
        if (playing) {
            leftTarget = (frame.bass * 0.55f + frame.mid * 0.30f + frame.treble * 0.15f).coerceIn(0f, 1f)
            rightTarget = (frame.bass * 0.20f + frame.mid * 0.30f + frame.treble * 0.50f).coerceIn(0f, 1f)
        } else {
            leftTarget = 0f
            rightTarget = 0f
        }
        vuLeft.update(leftTarget, dtMs)
        vuRight.update(rightTarget, dtMs)

        if (playing) {
            val dLeft = dtMs.toFloat() / CassetteReelGeometry.LEFT_PERIOD_MS
            val dRight = dtMs.toFloat() / CassetteReelGeometry.RIGHT_PERIOD_MS
            phaseLeft = (phaseLeft + dLeft) % 1f
            phaseRight = (phaseRight + dRight) % 1f
            flowPhase = (flowPhase + dtMs / 1050f) % 1f
        }

        // R4 + 验收 V4：songId / 当前索引 / 队列任一变化都要刷新窗口。
        // ⛔ 不能只看 songId：队列与索引是舞台 LaunchedEffect 直写，可能比 songId 晚一帧，
        //    旧判据下加黑行会停在上一首（切歌后歌名不切换）。
        val queueHead = ctx.cassetteQueue.firstOrNull()
        val queueChanged = ctx.cassetteQueue.size != lastQueueSize || queueHead != lastQueueHead
        val artistHead = ctx.cassetteArtists.firstOrNull()
        val artistChanged = artistHead != lastArtistHead
        if (ctx.songId != lastSongId || ctx.cassetteIndex != lastQueueIndex || queueChanged ||
            artistChanged || rows[1].isEmpty() && ctx.cassetteQueue.isNotEmpty()
        ) {
            lastSongId = ctx.songId
            lastQueueIndex = ctx.cassetteIndex
            lastQueueSize = ctx.cassetteQueue.size
            lastQueueHead = queueHead
            lastArtistHead = artistHead
            refreshRows(ctx)
        }

        val c = drawContext.canvas.nativeCanvas
        c.save()
        c.drawBitmap(bmp, 0f, 0f, bitmapPaint)
        c.translate(baseOx, baseOy)
        c.scale(baseScale, baseScale)

        drawNeedle(c, 325f, vuLeft.value, vuLeft.peak)
        drawNeedle(c, 875f, vuRight.value, vuRight.peak)

        // 磁带局部坐标（translate(260,342) scale(0.68) 与 HTML 一致）
        c.save()
        c.translate(260f, 342f)
        c.scale(0.68f, 0.68f)
        // ⛔ 不用 clipPath：卷轴半径与走带路径本身完全落在窗口矩形内
        //（左轮 y=335±116 ⇒ 219..451 < 窗口 212..458），API 22 hwui 无 SIGSEGV 风险。
        // 验收 V3：切曲键不是倒带 ⇒ 卷轴与流光恒正转（不再读 cassetteRew）。
        drawTapePath(c, flowPhase, playing)
        drawReel(c, 350f, 335f, 116f, phaseLeft, true)
        drawReel(c, 650f, 335f, 78f, phaseRight, false)
        drawLabelRows(c)
        c.restore()

        drawCounter(c, ctx.cassettePositionMs)
        drawLed(c, playing)
        drawFocus(c)

        c.restore()
    }

    // ── 动态层 ───────────────────────────────────────────────────

    private fun drawNeedle(c: AndroidCanvas, cx: Float, value: Float, peak: Float) {
        val cy = 300f
        val r = 118f
        // 指针：先转到目标角度，再画朝上的三角刀片（旋转中心 = 表头轴心）
        c.save()
        c.rotate(needleAngle(value), cx, cy)
        c.drawLine(cx, cy, cx, cy - r + 10f, needlePaint)
        c.restore()
        c.drawCircle(cx, cy, 7f, pivotPaint)

        // 验收 V6：峰值短线必须与指针共用「12 点为 0°、顺时针为正」的基准。
        // 指针用 c.rotate(needleAngle) 从朝上方向转 ⇒ 方向向量 (sin, -cos)；
        // 原先以 3 点为 0° 的正弦余弦会让高电平短线掉进右下、越过表盘最大值。
        val a = Math.toRadians(needleAngle(peak).toDouble())
        val ux = sin(a).toFloat()
        val uy = -cos(a).toFloat()
        c.drawLine(cx + ux * (r - 14f), cy + uy * (r - 14f),
            cx + ux * (r - 2f), cy + uy * (r - 2f), peakPaint)
    }

    private fun quad(t: Float, p0: Float, p1: Float, p2: Float): Float {
        val u = 1f - t
        return u * u * p0 + 2f * u * t * p1 + t * t * p2
    }

    /** 走带流光：16 个等距采样点沿二次曲线滚动；静音时停走。 */
    private fun drawTapePath(c: AndroidCanvas, phase: Float, running: Boolean) {
        // 磁带底带（静态形状，但必须在窗口 clip 内，故放在动态层）
        c.drawLine(350f, 449f, 500f, 476f, woundDarkPaint)
        c.drawLine(500f, 476f, 650f, 411f, woundDarkPaint)
        if (!running) return
        for (k in 0 until 16) {
            val t = ((k + phase) / 16f) % 1f
            val t2 = (t + 0.012f).coerceIn(0f, 1f)
            c.drawLine(
                quad(t, 350f, 500f, 650f), quad(t, 448f, 478f, 410f),
                quad(t2, 350f, 500f, 650f), quad(t2, 448f, 478f, 410f),
                flowPaint
            )
        }
    }

    /** 卷轴：接缝线角度由纯函数给出 —— 恒逆时针（12 点 → 9 点）。 */
    private fun drawReel(
        c: AndroidCanvas, cx: Float, cy: Float, r: Float, phase: Float, left: Boolean
    ) {
        c.drawCircle(cx, cy, r, tapePaint)
        var ring = r - 4f
        while (ring > 52f) {
            c.drawCircle(cx, cy, ring, woundDarkPaint)
            ring -= 6f
        }
        ring = r - 7f
        while (ring > 55f) {
            c.drawCircle(cx, cy, ring, woundLightPaint)
            ring -= 12f
        }

        val seam = CassetteReelGeometry.seamAngleDeg(phase)
        val a = Math.toRadians(seam.toDouble())
        val ux = cos(a).toFloat()
        val uy = sin(a).toFloat()
        c.drawLine(cx + ux * (r - 4f), cy + uy * (r - 4f),
            cx + ux * (r - 46f), cy + uy * (r - 46f), seamPaint)

        val hubR = 42f
        c.drawCircle(cx, cy, hubR, hubPaint)
        c.drawCircle(cx, cy, hubR, hubRingPaint)
        val spin = -phase * 360f
        for (k in 0 until 6) {
            val sa = Math.toRadians((-90f + k * 60f + spin).toDouble())
            val sx = cos(sa).toFloat()
            val sy = sin(sa).toFloat()
            c.drawCircle(cx + sx * 20f, cy + sy * 20f, 6f, hubSpokePaint)
        }
        c.drawCircle(cx, cy, 17f, hubCorePaint)
        c.drawCircle(cx, cy, 8f, tapePaint)
        if (left) c.drawCircle(cx - 4f, cy - 4f, 2.5f, hubPaint)
    }

    private fun drawLabelRows(c: AndroidCanvas) {
        val ys = floatArrayOf(117f, 137f, 157f, 177f)
        for (k in 0..3) {
            val title = rows[k]
            val artist = artistRows[k]
            if (title.isEmpty() && artist.isEmpty()) continue
            // 歌名左侧书写；艺术家在后方较远处右对齐，右缘留白不贴封面边。
            if (title.isNotEmpty()) {
                val paint = if (k == 1) rowCurrentPaint else rowDimPaint
                c.drawText(title, CassetteLabelLayout.TITLE_LEFT, ys[k], paint)
            }
            if (artist.isNotEmpty()) {
                val paint = if (k == 1) rowArtistCurrentPaint else rowArtistDimPaint
                c.drawText(artist, CassetteLabelLayout.ARTIST_RIGHT, ys[k], paint)
            }
        }
    }

    private fun drawCounter(c: AndroidCanvas, positionMs: Long) {
        var v = (positionMs / 1000L) % 10000L
        if (v < 0L) v = 0L
        for (i in 3 downTo 0) {
            counterChars[i] = ('0'.code + (v % 10L).toInt()).toChar()
            v /= 10L
        }
        c.drawText(counterChars, 0, 4, 931f, 820f, counterPaint)
    }

    private fun drawLed(c: AndroidCanvas, playing: Boolean) {
        ledPaint.color = if (playing) 0xFF57E08A.toInt() else 0xFF5A2B2B.toInt()
        c.drawCircle(1064f, 800f, 9f, ledPaint)
    }

    private fun drawFocus(c: AndroidCanvas) {
        val cx = keyCenters[transport.focusIndex]
        c.drawRoundRect(
            RectF(cx - CassetteKeyHit.HALF_W, CassetteKeyHit.Y_TOP,
                cx + CassetteKeyHit.HALF_W, CassetteKeyHit.Y_BOTTOM),
            12f, 12f, focusPaint
        )
    }

    // ── 静态底图烘焙（按画幅一次）──────────────────────────────────

    private fun bakeBase(w: Int, h: Int) {
        baseBitmap?.let { runCatching { if (!it.isRecycled) it.recycle() } }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val s = minOf(w / CassetteReelGeometry.DESIGN_W, h / CassetteReelGeometry.DESIGN_H)
        baseScale = s
        baseOx = (w - CassetteReelGeometry.DESIGN_W * s) / 2f
        baseOy = (h - CassetteReelGeometry.DESIGN_H * s) / 2f
        c.save()
        c.translate(baseOx, baseOy)
        c.scale(s, s)

        val fill = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
        fill.color = 0xFF0D0A09.toInt()
        c.drawRect(0f, 0f, 1200f, 900f, fill)

        // L0 木纹侧板
        val wood = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
        wood.shader = LinearGradient(34f, 0f, 86f, 0f,
            intArrayOf(0xFF3A2317.toInt(), 0xFF6B4327.toInt(), 0xFF422817.toInt()),
            null, Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(34f, 34f, 86f, 860f), 18f, 18f, wood)
        wood.shader = LinearGradient(1114f, 0f, 1166f, 0f,
            intArrayOf(0xFF3A2317.toInt(), 0xFF6B4327.toInt(), 0xFF422817.toInt()),
            null, Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(1114f, 34f, 1166f, 860f), 18f, 18f, wood)
        val grain = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0x592B1A10.toInt(); strokeWidth = 0.6f
        }
        for (gx in 40 until 86 step 8) c.drawLine(gx.toFloat(), 40f, gx.toFloat(), 854f, grain)
        for (gx in 1120 until 1166 step 8) c.drawLine(gx.toFloat(), 40f, gx.toFloat(), 854f, grain)

        // L0 金属机身
        val chassis = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
        chassis.shader = LinearGradient(0f, 34f, 40f, 860f,
            intArrayOf(0xFF4B4C52.toInt(), 0xFF34353B.toInt(), 0xFF24252A.toInt(),
                0xFF17181C.toInt(), 0xFF303137.toInt()),
            floatArrayOf(0f, 0.12f, 0.5f, 0.86f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(76f, 34f, 1124f, 860f), 26f, 26f, chassis)
        val edge = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF0B0B0D.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 3f
        }
        c.drawRoundRect(RectF(76f, 34f, 1124f, 860f), 26f, 26f, edge)
        val sheen = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0x0FFFFFFF.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 2f
        }
        c.drawRoundRect(RectF(86f, 44f, 1114f, 850f), 20f, 20f, sheen)

        val name = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE8E6E0.toInt(); textSize = 34f; isFakeBoldText = true
            // 验收 V2：参考 HTML 的 letter-spacing="5" 是 **5px**；
            // Android Paint.setLetterSpacing 的单位是 **em**（相对字高）⇒ 必须除以 textSize，
            // 否则 5em ≈ 170px/字，8 个字母直接冲出 1200 画幅右边界。
            letterSpacingCompat(5f / 34f)
        }
        c.drawText("NASMUSIC", 118f, 106f, name)
        val sub = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF9A9AA2.toInt(); textSize = 13f
        }
        c.drawText("STEREO CASSETTE DECK", 120f, 132f, sub)
        val right = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFC7C7CC.toInt(); textSize = 16f; textAlign = AndroidPaint.Align.RIGHT
        }
        c.drawText("MODEL TC-808", 1082f, 100f, right)
        val rightSub = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF8A8A92.toInt(); textSize = 12f; textAlign = AndroidPaint.Align.RIGHT
        }
        c.drawText("DOLBY NR · METAL / CrO2 / Fe2O3", 1082f, 126f, rightSub)
        c.drawLine(118f, 146f, 1082f, 146f, edge)
        c.drawLine(118f, 148f, 1082f, 148f, sheen)

        // L0 双 VU 表盘（静态刻度；指针在动态层）
        bakeVuDial(c, 325f, "LEFT · VU")
        bakeVuDial(c, 875f, "RIGHT · VU")

        // L1 磁带仓
        val bay = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
        bay.shader = LinearGradient(0f, 352f, 0f, 760f,
            intArrayOf(0xFF0A0A0C.toInt(), 0xFF18181D.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(96f, 352f, 1104f, 760f), 22f, 22f, bay)
        c.drawRoundRect(RectF(96f, 352f, 1104f, 760f), 22f, 22f, edge)
        c.drawRoundRect(RectF(104f, 360f, 1096f, 752f), 18f, 18f, sheen)

        c.save()
        c.translate(260f, 342f)
        c.scale(0.68f, 0.68f)
        bakeCassetteShell(c)
        c.restore()

        val glare = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(120f, 360f, 360f, 760f,
                intArrayOf(0x2EFFFFFF.toInt(), 0x05FFFFFF.toInt()), null, Shader.TileMode.CLAMP)
        }
        c.drawPath(Path().apply {
            moveTo(120f, 360f); lineTo(360f, 360f); lineTo(150f, 760f); lineTo(104f, 760f); close()
        }, glare)
        c.drawRoundRect(RectF(96f, 352f, 1104f, 760f), 22f, 22f,
            AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = 0x1FFFFFFF.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 2f
            })

        // L6 按键外壳（焦点框在动态层）
        val cap = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
        for (kx in keyCenters) {
            c.drawRoundRect(RectF(kx - 46f, 782f, kx + 46f, 840f), 9f, 9f, fill)
            cap.shader = LinearGradient(0f, 778f, 0f, 832f,
                intArrayOf(0xFF6B6C74.toInt(), 0xFF4A4B53.toInt(), 0xFF303137.toInt()),
                null, Shader.TileMode.CLAMP)
            c.drawRoundRect(RectF(kx - 42f, 778f, kx + 42f, 832f), 8f, 8f, cap)
        }
        val keyLabel = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFCFCFD5.toInt(); textSize = 10f; textAlign = AndroidPaint.Align.CENTER
        }
        // 验收 V3：首尾两键 = 上一曲 / 下一曲（图标与功能都改，⛔ 不再是快退/快进）。
        c.drawText("PREV", 250f, 826f, keyLabel)
        c.drawText("PLAY", 370f, 826f, keyLabel)
        c.drawText("PAUSE", 490f, 826f, keyLabel)
        c.drawText("STOP", 610f, 826f, keyLabel)
        c.drawText("NEXT", 730f, 826f, keyLabel)
        val glyph = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFD7D7DC.toInt() }
        c.drawText("|◀", 250f, 810f, glyph.apply { textAlign = AndroidPaint.Align.CENTER; textSize = 13f })
        c.drawText("▶", 370f, 810f, glyph)
        c.drawText("❚❚", 490f, 810f, glyph)
        c.drawText("■", 610f, 810f, glyph)
        c.drawText("▶|", 730f, 810f, glyph)
        val transport = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF9A9AA2.toInt(); textSize = 11f
        }
        c.drawText("TRANSPORT", 118f, 812f, transport)

        // 计数器底座
        c.drawRoundRect(RectF(856f, 782f, 1006f, 838f), 8f, 8f, fill)
        val counterBg = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF14100C.toInt() }
        c.drawRoundRect(RectF(862f, 788f, 1000f, 832f), 5f, 5f, counterBg)
        val counterLabel = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF8A8A92.toInt(); textSize = 10f
        }
        c.drawText("TAPE COUNTER", 856f, 856f, counterLabel)
        c.drawText("PLAY", 1064f, 832f, counterLabel.apply { textAlign = AndroidPaint.Align.CENTER })

        c.restore()
        baseW = w
        baseH = h
        baseBitmap = bmp
    }

    /** API 21+ 有 Paint.setLetterSpacing；此处以兼容写法设置，低版本自动忽略。 */
    private fun AndroidPaint.letterSpacingCompat(v: Float) {
        runCatching {
            val m = AndroidPaint::class.java.getMethod("setLetterSpacing", Float::class.javaPrimitiveType)
            m.invoke(this, v)
        }
    }

    private fun bakeVuDial(c: AndroidCanvas, cx: Float, label: String) {
        val bg = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
        bg.shader = LinearGradient(cx - 235f, 160f, cx - 235f, 328f,
            intArrayOf(0xFF1C1712.toInt(), 0xFF3A2C1C.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(cx - 235f, 160f, cx + 235f, 328f), 12f, 12f, bg)
        val arc = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xB3C9BDA2.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 2f
        }
        c.drawArc(RectF(cx - 118f, 182f, cx + 118f, 418f), 180f, 180f, false, arc)
        val red = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFD6453B.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 5f
        }
        // 验收 V1：红区必须留在右上、不越过 3 点水平线。
        // Android drawArc 以 3 点=0° 顺时针递增 ⇒ 324°→360° 才是右上那 36°；
        // 原 0°→36° 是从 3 点往 6 点扫，红弧掉到水平线以下（与红色刻度 i>=8 也对不上）。
        c.drawArc(RectF(cx - 118f, 182f, cx + 118f, 418f), 324f, 36f, false, red)
        val tick = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.4f }
        for (i in 0..10) {
            val a = Math.PI - i * Math.PI / 10.0
            val r = 118f
            val inner = if (i >= 8) r - 26f else r - 18f
            tick.color = if (i >= 8) 0xFFD6453B.toInt() else 0xFFE6DCC4.toInt()
            if (i == 0 || i == 5 || i == 10) tick.strokeWidth = 2.4f else tick.strokeWidth = 1.4f
            c.drawLine(
                cx + cos(a).toFloat() * (r - 4f), 300f - sin(a).toFloat() * (r - 4f),
                cx + cos(a).toFloat() * inner, 300f - sin(a).toFloat() * inner, tick
            )
        }
        val vuText = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFCBBFA0.toInt(); textSize = 13f; textAlign = AndroidPaint.Align.CENTER
        }
        c.drawText("VU", cx, 250f, vuText)
        val capText = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFA8A7A0.toInt(); textSize = 11f; textAlign = AndroidPaint.Align.CENTER
        }
        c.drawText(label, cx, 322f, capText)
    }

    private fun bakeCassetteShell(c: AndroidCanvas) {
        val shellDark = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF070708.toInt() }
        val shell = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
        shell.shader = LinearGradient(50f, 26f, 360f, 594f,
            intArrayOf(0xFF3A3A40.toInt(), 0xFF26262B.toInt(), 0xFF1B1B1F.toInt(),
                0xFF101013.toInt(), 0xFF232328.toInt()),
            floatArrayOf(0f, 0.18f, 0.55f, 0.86f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(50f, 26f, 950f, 594f), 30f, 30f, shell)

        // 标签纸 + 三条色带 + 书写线（歌名行在动态层）
        val label = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
        label.shader = LinearGradient(0f, 48f, 0f, 200f,
            intArrayOf(0xFFFBF6EA.toInt(), 0xFFECE2CD.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRect(RectF(92f, 48f, 908f, 200f), label)
        val red = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFC0392B.toInt() }
        c.drawRect(RectF(92f, 48f, 908f, 78f), red)
        val blue = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF2C5F8D.toInt() }
        c.drawRect(RectF(92f, 78f, 908f, 85f), blue)
        val gold = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFE0B64A.toInt() }
        c.drawRect(RectF(92f, 85f, 908f, 87.5f), gold)
        c.drawCircle(126f, 63f, 20f, AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFF5EFE1.toInt() })
        val sideA = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFC0392B.toInt(); textSize = 24f; isFakeBoldText = true; textAlign = AndroidPaint.Align.CENTER
        }
        c.drawText("A", 126f, 70f, sideA)
        val tapeTitle = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFDF6E8.toInt(); textSize = 15f; isFakeBoldText = true
        }
        c.drawText("MIXTAPE", 160f, 69f, tapeTitle)
        val no = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFDF6E8.toInt(); textSize = 12f; isFakeBoldText = true; textAlign = AndroidPaint.Align.RIGHT
        }
        c.drawText("No. 07", 884f, 69f, no)
        val line = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xBFC8BDA4.toInt(); strokeWidth = 1f
        }
        for (i in 0..3) {
            val y = 120f + i * 20f
            c.drawLine(108f, y, 884f, y, line)
        }
        val labelEdge = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFBDB094.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 1.5f
        }
        c.drawRoundRect(RectF(92f, 48f, 908f, 200f), 8f, 8f, labelEdge)

        // 磁带仓窗口底
        val window = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF101014.toInt() }
        c.drawRoundRect(RectF(128f, 212f, 872f, 458f), 16f, 16f, window)
        c.drawRoundRect(RectF(128f, 212f, 872f, 458f), 16f, 16f,
            AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF040405.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 3f
            })

        // 磁头开口（在窗口之下、仓内之下沿）
        val head = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF131317.toInt() }
        c.drawRoundRect(RectF(356f, 462f, 644f, 546f), 12f, 12f, shellDark)
        c.drawRoundRect(RectF(362f, 468f, 638f, 540f), 9f, 9f, head)
        c.drawCircle(392f, 504f, 11f, hubPaint)
        c.drawCircle(608f, 504f, 11f, hubPaint)
        val compact = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0x38FFFFFF.toInt(); textSize = 13f; textAlign = AndroidPaint.Align.CENTER
        }
        c.drawText("COMPACT CASSETTE", 500f, 574f, compact)
    }
}
