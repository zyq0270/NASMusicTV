package com.nasmusic.tv.visualizer.renderers

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.LinearGradient
import android.graphics.Paint as AndroidPaint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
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
 * E56「磁带」：复古卡带录音机频谱（视觉参照 `docs/archive/cassette-tape.html`）。
 *
 * ## 四条验收口径
 * - **R1** 木纹侧板 / 金属机身 / 双 VU 表 / 透明磁带仓 / 5 个走带键；卷轴转向与走带方向一致
 *   （使用 [CassetteReelGeometry.seamAngleDeg]，卷轴恒逆时针；切曲不是倒带）。
 * - **R2** 实现 [CassetteTransport]，舞台把遥控器上/下/确认（与手机滑/点）转成焦点移动与动作。
 * - **R3** VU 取 `frame.bass` / `frame.mid` / `frame.treble` 真值，指数平滑 + 峰值保持；
 *   ⛔ 没有任何随机源，静音时指针自然归零。左右表是频段拆分模拟，不是真立体声声道电平。
 * - **R4** 标签 4 行取 `RenderContext.cassetteQueue`，当前曲加黑加粗，`songId` 变化即前移刷新。
 *
 * ## 上机第三轮对照原型补齐（V8–V13，2026-11-30）
 * - **V8** 磁带外壳四角螺丝 + 内层倒角描边 + 斜向高光面（`shellSheen`）——原先只有一层平的外壳。
 * - **V9** 标签右侧的淡红色「A」（面别水印，`fill-opacity 0.10`）。
 * - **V10** VU 指针改为**三角刀片**（原型 `M cx-2.6 cy L cx cy-r+12 L cx+2.6 cy Z`），不再是 1px 细线。
 * - **V11** 标签字族改为原型的手写斜体（`cursive` + `ITALIC`）。
 * - **V12** 舱盖光照按原型补齐：暖色径向背景 + 顶部暖光、仓门玻璃斜向反光（内外两层）、
 *   表盘底部暖色内透光、外壳斜向高光；反光必须画在**卷轴之上**（原型是 clip 组内后绘）。
 * - **V13** 其余对照补齐：走带带体恢复二次曲线与 15/11px 双层宽度、轴芯六爪与轮缘定位点、
 *   磁头开口的走带与压带轮、按键图标改为 path（⛔ 不再用 Unicode 字形）、铭牌/标签/计数器字距。
 *
 * ## 性能账
 * 静态底图（L0/L1）按画幅烘焙一次；`drawContent` 内只用复用的 Paint/Path/RectF/CharArray，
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

    /**
     * 验收 V11：标签字族照原型 `'Brush Script MT','Segoe Script','Comic Sans MS',cursive`，
     * Android 侧对应 `cursive`（手写体）+ 斜体。⛔ 别退回默认 sans：那样标签像贴纸不像手写磁带封套。
     *
     * ⚠️ `Typeface.create` / `Typeface.DEFAULT` 声明的是 **Java 平台类型**（Kotlin 视为非空），
     * 但实测**两者都可能是 `null`**：Robolectric 的图形桩下 `create(...)` 与 `DEFAULT` 全为 null
     * （2026-11-30 全量单测踩中：`EffectFurnitureGateTest` 只是 `create(theme)` 就在构造期 NPE，
     * 报 `run(...) must not be null`）。⚠️ 因此 **兜底链的最后一环也不能当非空**——本属性按可空接收，
     * `TextPaint.typeface` 允许 null（系统自行回落到默认字族），设备上正常路径仍是手写体。
     */
    private val labelTypeface: Typeface? =
        Typeface.create("cursive", Typeface.ITALIC)
            ?: Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
            ?: Typeface.DEFAULT

    private val rowTextPaint = TextPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        typeface = labelTypeface
        textSize = 19f
        color = 0xFF2B3A4A.toInt()
    }
    private val rowCurrentPaint = TextPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        typeface = labelTypeface
        textSize = 19f
        color = 0xFF2B3A4A.toInt()
        isFakeBoldText = true                    // 「当前曲加黑」
    }
    private val rowDimPaint = TextPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        typeface = labelTypeface
        textSize = 19f
        color = 0x992B3A4A.toInt()
    }
    // 艺术家：字号比歌名略小，右对齐；当前曲加黑、其余半透明。
    private val rowArtistCurrentPaint = TextPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        typeface = labelTypeface
        textSize = 16f
        color = 0xFF2B3A4A.toInt()
        isFakeBoldText = true
        textAlign = AndroidPaint.Align.RIGHT
    }
    private val rowArtistDimPaint = TextPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        typeface = labelTypeface
        textSize = 16f
        color = 0x992B3A4A.toInt()
        textAlign = AndroidPaint.Align.RIGHT
    }

    /**
     * 验收 V9：标签右侧的 A 面水印（原型 `fill #c0392b opacity 0.10`，42 号、右对齐 868 / 基线 160）。
     * 原型把它排在标签组的**最后**（歌名行之后）⇒ 本仓同样留在动态层、盖在歌名与艺术家之上，
     * 看起来才是"盖上去的章"，而不是被字压住的底纹。
     */
    private val sideWatermarkPaint = TextPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0x1AC0392B.toInt()
        textSize = 42f
        isFakeBoldText = true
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

    /**
     * 金属径向高光（原型 `#metal`：中心 0.35 / 0.3、r=0.8）。
     * 以 (0,0) 为原点 ⇒ 螺丝 / 压带轮共用一个 shader，靠 translate 复用。
     */
    private val metalFillPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            -3.3f, -4.4f, 11f,
            intArrayOf(0xFFE9E9EC.toInt(), 0xFF9B9BA1.toInt(), 0xFF5B5B61.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
    }

    /**
     * 卷轴带体：原型 `#tape` 是径向渐变（中心偏移 0.38 / 0.34，r=0.75）。
     * 两轮半径不同（116 / 78）⇒ 两枚 shader，构造期建好，⛔ 帧内不建 Gradient。
     */
    private val leftTapePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            322.2f, 297.9f, 116f,
            intArrayOf(0xFF3A2A20.toInt(), 0xFF231811.toInt(), 0xFF100B08.toInt()),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
    }
    private val rightTapePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            631.3f, 310f, 78f,
            intArrayOf(0xFF3A2A20.toInt(), 0xFF231811.toInt(), 0xFF100B08.toInt()),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
    }

    private val woundDarkPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0x6B000000.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 2f
    }
    private val woundLightPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0x388B6A52.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 1f
    }
    private val seamPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0xB3A98263.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 2f
    }

    /** 轴芯 `#hub`：以 (0,0) 为原点的相对梯度，绘制前 translate 到轮心 ⇒ 两轮共用一枚 shader。 */
    private val hubFillPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            -6.3f, -8.4f, 42f,
            intArrayOf(0xFFF0F0F2.toInt(), 0xFFCFCFD4.toInt(), 0xFFA7A7AD.toInt()),
            floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP
        )
    }
    private val hubRingPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF7F7F86.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 1.5f
    }
    private val hubSpokePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF8F8F96.toInt() }
    private val hubCorePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF3A3A40.toInt() }
    private val hubCoreRingPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFECECEF.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 1.5f
    }
    private val hubClawPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFD8D8DD.toInt() }
    private val hubHolePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF141418.toInt() }
    private val hubFeaturePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFB9B9BF.toInt() }
    private val hubFeatureShadowPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0xD90D0D10.toInt()
    }
    private val specularPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0x80FFFFFF.toInt() }

    // ── 走带路径（二次曲线，静态几何 ⇒ 构造期建一次）─────────────────
    /** 原型 `M350 449 Q500 476 650 411`。 */
    private val tapePathBody = Path().apply {
        moveTo(350f, 449f); quadTo(500f, 476f, 650f, 411f)
    }
    /** 原型 `.tape-flow` 的路径（比带体高 4 单位）。 */
    private val flowPathTop = 445f
    private val flowPathCtrl = 472f
    private val flowPathEnd = 407f

    private val tapeBedPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0B0806.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 15f
        strokeCap = AndroidPaint.Cap.ROUND
    }
    private val tapeRibbonPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF231811.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 11f
        strokeCap = AndroidPaint.Cap.ROUND
    }
    private val flowPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0x8CC9A07A.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 1.8f
    }

    // ── VU / 指示灯 / 焦点 ───────────────────────────────────────
    /** 验收 V10：指针是三角刀片（原型 `M cx-2.6 cy L cx cy-r+12 L cx+2.6 cy Z`），⛔ 不是细线。 */
    private val needlePath = Path()
    private val needlePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFE8533F.toInt() }
    private val peakPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFD6453B.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 3f
    }
    private val pivotPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFC9C4B6.toInt() }
    private val pivotRingPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF6B665C.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 1.5f
    }
    private val focusPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFF8A5C.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 4f
    }
    private val ledPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
    private val counterPaint = TextPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textSize = 27f
        color = 0xFFFF9D5C.toInt()
        isFakeBoldText = true
        textAlign = AndroidPaint.Align.CENTER
        letterSpacingCompat(3f / 27f)
    }
    private val counterChars = charArrayOf('0', '0', '0', '0')
    private val focusRect = RectF()
    private val tmpRect = RectF()

    // ── 玻璃反光（批次上限 ≤ 3 次 path 填充 / 帧）───────────────────
    /**
     * 验收 V12：仓门玻璃斜向反光。原型 `#doorGlare` 是 0.18→0.02→0 的渐变，
     * 外层 path 再乘 `opacity 0.5` ⇒ 本侧取 0x17 / 0x03 / 0。
     * ⛔ 必须在**卷轴与标签之上**绘制（原型把反光画在 clip 组内、卷轴之后），
     *    放进烘焙底图会让卷轴把它盖住，画面就"平"了。
     */
    private val doorGlarePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            104f, 360f, 360f, 760f,
            intArrayOf(0x17FFFFFF.toInt(), 0x03FFFFFF.toInt(), 0x00FFFFFF),
            floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP
        )
    }
    private val doorGlarePath = Path().apply {
        moveTo(120f, 360f); lineTo(360f, 360f); lineTo(150f, 760f); lineTo(104f, 760f); close()
    }
    /** 磁带上窗口玻璃的高光（原型在 `#windowClip` 内的两条：0.18→0 与 0.035 纯白）。 */
    private val windowGlarePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            128f, 212f, 330f, 458f,
            intArrayOf(0x2EFFFFFF.toInt(), 0x05FFFFFF.toInt(), 0x00FFFFFF),
            floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP
        )
    }
    private val windowGlarePath = Path().apply {
        moveTo(150f, 212f); lineTo(330f, 212f); lineTo(150f, 458f); lineTo(128f, 458f); close()
    }
    private val windowStreakPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0x09FFFFFF.toInt()
    }
    private val windowStreakPath = Path().apply {
        moveTo(470f, 212f); lineTo(520f, 212f); lineTo(360f, 458f); lineTo(320f, 458f); close()
    }
    /** 按键图标（原型是 path 三角形 / 方框，⛔ 不用 Unicode 字形：电视字体会缺字或比例失真）。 */
    private val glyphPath = Path()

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
        drawReel(c, 350f, 335f, 116f, phaseLeft, leftTapePaint)
        drawReel(c, 650f, 335f, 78f, phaseRight, rightTapePaint)
        // 验收 V12：窗口玻璃高光必须压在卷轴之上（原型在 clip 组内、卷轴之后绘制）。
        c.drawPath(windowGlarePath, windowGlarePaint)
        c.drawPath(windowStreakPath, windowStreakPaint)
        drawLabelRows(c)
        c.restore()

        // 验收 V12：仓门整体玻璃反光压在磁带（含标签）之上。
        c.drawPath(doorGlarePath, doorGlarePaint)

        drawCounter(c, ctx.cassettePositionMs)
        drawLed(c, playing)
        drawFocus(c)

        c.restore()
    }

    // ── 动态层 ───────────────────────────────────────────────────

    private fun drawNeedle(c: AndroidCanvas, cx: Float, value: Float, peak: Float) {
        val cy = 300f
        val r = 118f
        // 验收 V10：三角刀片（根部 2×3.2、尖端在 r-12 处），旋转中心 = 表头轴心。
        c.save()
        c.rotate(needleAngle(value), cx, cy)
        needlePath.reset()
        needlePath.moveTo(cx - 3.2f, cy)
        needlePath.lineTo(cx, cy - r + 12f)
        needlePath.lineTo(cx + 3.2f, cy)
        needlePath.close()
        c.drawPath(needlePath, needlePaint)
        c.restore()
        c.drawCircle(cx, cy, 7f, pivotPaint)
        c.drawCircle(cx, cy, 7f, pivotRingPaint)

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

    /**
     * 走带：原型是 `M350 449 Q500 476 650 411` 的**二次曲线**，双层描边（15px 暗底 + 11px 带体）。
     * ⛔ 早先退化成两段 2px 直线 ⇒ 两轮之间那条带子变成发丝线（验收 V13 修正）。
     */
    private fun drawTapePath(c: AndroidCanvas, phase: Float, running: Boolean) {
        c.drawPath(tapePathBody, tapeBedPaint)
        c.drawPath(tapePathBody, tapeRibbonPaint)
        if (!running) return
        for (k in 0 until 16) {
            val t = ((k + phase) / 16f) % 1f
            val t2 = (t + 0.012f).coerceIn(0f, 1f)
            c.drawLine(
                quad(t, 350f, 500f, 650f), quad(t, flowPathTop, flowPathCtrl, flowPathEnd),
                quad(t2, 350f, 500f, 650f), quad(t2, flowPathTop, flowPathCtrl, flowPathEnd),
                flowPaint
            )
        }
    }

    /** 卷轴：接缝线角度由纯函数给出 —— 恒逆时针（12 点 → 9 点）。 */
    private fun drawReel(
        c: AndroidCanvas, cx: Float, cy: Float, r: Float, phase: Float, body: AndroidPaint
    ) {
        c.drawCircle(cx, cy, r, body)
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

        // 轴芯（径向高光 shader 以 (0,0) 为原点 ⇒ translate 到轮心后复用）
        c.save()
        c.translate(cx, cy)
        val spin = -phase * 360f
        // 六个轮缘定位点（原型在半径 42 处，先画点、再用轴芯盖住内侧一半 ⇒ 呈"凸点"）
        for (k in 0 until 6) {
            val sa = Math.toRadians((-90f + k * 60f + spin).toDouble())
            c.drawCircle(cos(sa).toFloat() * 42f, sin(sa).toFloat() * 42f, 6f, hubSpokePaint)
        }
        c.drawCircle(0f, 0f, 42f, hubFillPaint)
        c.drawCircle(0f, 0f, 42f, hubRingPaint)
        // 六组定位爪：外侧小圆角方块 + 内侧椭圆孔（原型 `#hubFeature`，随卷轴转）
        for (k in 0 until 6) {
            c.save()
            c.rotate(k * 60f + spin)
            tmpRect.set(-4f, -45f, 4f, -35f)
            c.drawRoundRect(tmpRect, 2f, 2f, hubFeaturePaint)
            tmpRect.set(-9f, -39f, 9f, -13f)
            c.drawOval(tmpRect, hubFeatureShadowPaint)
            c.restore()
        }
        c.restore()

        // 中心卡盘：r=17 的盘 + 四爪 + 中心孔 + 高光点（左右轮一致）
        c.drawCircle(cx, cy, 17f, hubCorePaint)
        c.drawCircle(cx, cy, 17f, hubCoreRingPaint)
        tmpRect.set(cx - 3f, cy - 20f, cx + 3f, cy - 12f); c.drawRect(tmpRect, hubClawPaint)
        tmpRect.set(cx - 3f, cy + 12f, cx + 3f, cy + 20f); c.drawRect(tmpRect, hubClawPaint)
        tmpRect.set(cx - 20f, cy - 3f, cx - 12f, cy + 3f); c.drawRect(tmpRect, hubClawPaint)
        tmpRect.set(cx + 12f, cy - 3f, cx + 20f, cy + 3f); c.drawRect(tmpRect, hubClawPaint)
        c.drawCircle(cx, cy, 8f, hubHolePaint)
        c.drawCircle(cx - 4f, cy - 4f, 2.5f, specularPaint)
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
        // 验收 V9：A 面水印盖在字之上（原型在标签组内最后绘制）
        c.drawText("A", 868f, 160f, sideWatermarkPaint)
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
        focusRect.set(
            cx - CassetteKeyHit.HALF_W, CassetteKeyHit.Y_TOP,
            cx + CassetteKeyHit.HALF_W, CassetteKeyHit.Y_BOTTOM
        )
        c.drawRoundRect(focusRect, 12f, 12f, focusPaint)
    }

    // ── 静态底图烘焙（按画幅一次）──────────────────────────────────

    private fun bakeBase(w: Int, h: Int) {
        baseBitmap?.let { runCatching { if (!it.isRecycled) it.recycle() } }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        // 设计画幅是 4:3，电视是 16:9 ⇒ 缩放后左右各有留白；先铺满整张位图，
        // ⛔ 否则两侧是透明（合成后露出下层画面，与「一台机器摆在暗房中央」的原型不符）。
        c.drawColor(0xFF0D0A09.toInt())

        val s = minOf(w / CassetteReelGeometry.DESIGN_W, h / CassetteReelGeometry.DESIGN_H)
        baseScale = s
        baseOx = (w - CassetteReelGeometry.DESIGN_W * s) / 2f
        baseOy = (h - CassetteReelGeometry.DESIGN_H * s) / 2f
        c.save()
        c.translate(baseOx, baseOy)
        c.scale(s, s)

        // 背景：原型 body 是暖色径向底（#413630 → #221b18 48% → #0d0a09）+ 顶部暖光。
        // ⛔ 不是纯色：纯色会让整机失去"被暖光打亮"的层次（验收 V12）。
        val backdrop = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
        backdrop.shader = RadialGradient(
            600f, 378f, 780f,
            intArrayOf(0xFF413630.toInt(), 0xFF221B18.toInt(), 0xFF0D0A09.toInt()),
            floatArrayOf(0f, 0.48f, 1f), Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, 1200f, 900f, backdrop)
        val warm = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
        warm.shader = RadialGradient(
            600f, 252f, 520f,
            intArrayOf(0x21FFD0A0.toInt(), 0x00FFD0A0.toInt()),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, 1200f, 900f, warm)

        // L0 木纹侧板（原型 pattern 是 10px 周期 3 条线 ⇒ 每 3.3px 一条，不是每 8px）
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
        var gx = 38f
        while (gx < 84f) {
            c.drawLine(gx, 40f, gx, 854f, grain)
            gx += 3.3f
        }
        gx = 1118f
        while (gx < 1164f) {
            c.drawLine(gx, 40f, gx, 854f, grain)
            gx += 3.3f
        }

        // L0 金属机身
        val chassis = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
        chassis.shader = LinearGradient(0f, 34f, 40f, 860f,
            intArrayOf(0xFF4B4C52.toInt(), 0xFF34353B.toInt(), 0xFF24252A.toInt(),
                0xFF17181C.toInt(), 0xFF303137.toInt()),
            floatArrayOf(0f, 0.12f, 0.5f, 0.86f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(76f, 34f, 1124f, 860f), 26f, 26f, chassis)
        // 拉丝（原型 `#brushed`：左右两端 0.05、中间 0.01 的横向渐变）
        val brushed = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
        brushed.shader = LinearGradient(76f, 0f, 1124f, 0f,
            intArrayOf(0x0DFFFFFF.toInt(), 0x03FFFFFF.toInt(), 0x0DFFFFFF.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(76f, 34f, 1124f, 860f), 26f, 26f, brushed)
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
            letterSpacingCompat(4f / 13f)
        }
        c.drawText("STEREO CASSETTE DECK", 120f, 132f, sub)
        val right = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFC7C7CC.toInt(); textSize = 16f; textAlign = AndroidPaint.Align.RIGHT
            letterSpacingCompat(2f / 16f)
        }
        c.drawText("MODEL TC-808", 1082f, 100f, right)
        val rightSub = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF8A8A92.toInt(); textSize = 12f; textAlign = AndroidPaint.Align.RIGHT
            letterSpacingCompat(2f / 12f)
        }
        c.drawText("DOLBY NR · METAL / CrO2 / Fe2O3", 1082f, 126f, rightSub)
        // 铭牌分隔线：原型是 2px 黑 0.5 + 1px 白 0.05 的双线（⛔ 不是粗描边）
        val divider = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0x80000000.toInt(); strokeWidth = 2f
        }
        c.drawLine(118f, 146f, 1082f, 146f, divider)
        c.drawLine(118f, 148f, 1082f, 148f, sheen)

        // L0 双 VU 表盘（静态刻度；指针在动态层）
        bakeVuDial(c, 325f, "LEFT · VU")
        bakeVuDial(c, 875f, "RIGHT · VU")

        // L1 磁带仓（原型在仓体底下还有一层 `fill #050506 opacity .6` + 模糊阴影）
        bakeSoftShadow(c, 96f, 352f, 1104f, 760f, 22f, 4)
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

        // 仓门边框高光（原型 `stroke #fff .12`；反光本身在动态层，压住卷轴）
        c.drawRoundRect(RectF(96f, 352f, 1104f, 760f), 22f, 22f,
            AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = 0x1FFFFFFF.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 2f
            })

        // L6 按键外壳（焦点框在动态层）
        val cap = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
        val keyBed = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF0C0C0E.toInt() }
        val capEdge = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF16171B.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 2f
        }
        for (kx in keyCenters) {
            c.drawRoundRect(RectF(kx - 46f, 782f, kx + 46f, 840f), 9f, 9f, keyBed)
            cap.shader = LinearGradient(0f, 778f, 0f, 832f,
                intArrayOf(0xFF6B6C74.toInt(), 0xFF4A4B53.toInt(), 0xFF303137.toInt()),
                null, Shader.TileMode.CLAMP)
            c.drawRoundRect(RectF(kx - 42f, 778f, kx + 42f, 832f), 8f, 8f, cap)
            c.drawRoundRect(RectF(kx - 42f, 778f, kx + 42f, 832f), 8f, 8f, capEdge)
        }
        val keyLabel = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFCFCFD5.toInt(); textSize = 10f; textAlign = AndroidPaint.Align.CENTER
            letterSpacingCompat(1f / 10f)
        }
        // 验收 V3：首尾两键 = 上一曲 / 下一曲（图标与功能都改，⛔ 不再是快退/快进）。
        c.drawText("PREV", 250f, 826f, keyLabel)
        c.drawText("PLAY", 370f, 826f, keyLabel)
        c.drawText("PAUSE", 490f, 826f, keyLabel)
        c.drawText("STOP", 610f, 826f, keyLabel)
        c.drawText("NEXT", 730f, 826f, keyLabel)
        // 图标按原型的 path 画（三角 / 双竖条 / 方框）
        for (i in keyCenters.indices) bakeKeyGlyph(c, keyCenters[i], i)
        val transport = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF9A9AA2.toInt(); textSize = 11f
            letterSpacingCompat(3f / 11f)
        }
        c.drawText("TRANSPORT", 118f, 812f, transport)

        // 计数器底座（原型外框 `stroke #000 width 2`）
        c.drawRoundRect(RectF(856f, 782f, 1006f, 838f), 8f, 8f,
            AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF08080A.toInt() })
        c.drawRoundRect(RectF(856f, 782f, 1006f, 838f), 8f, 8f,
            AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF000000.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 2f
            })
        val counterBg = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF14100C.toInt() }
        c.drawRoundRect(RectF(862f, 788f, 1000f, 832f), 5f, 5f, counterBg)
        val counterLabel = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF8A8A92.toInt(); textSize = 10f
            letterSpacingCompat(2f / 10f)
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

    /** 近似原型 `filter: url(#soft)` 的模糊投影：向外扩几层低透明度描边（仅在烘焙期调用）。 */
    private fun bakeSoftShadow(
        c: AndroidCanvas, l: Float, t: Float, r: Float, b: Float, radius: Float, steps: Int
    ) {
        val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF050506.toInt(); style = AndroidPaint.Style.STROKE
        }
        for (i in steps downTo 1) {
            paint.strokeWidth = i * 3f
            paint.alpha = (26 - i * 5).coerceAtLeast(5)
            c.drawRoundRect(RectF(l - i, t - i, r + i, b + i), radius + i, radius + i, paint)
        }
    }

    /** 按键图标：0=PREV 1=PLAY 2=PAUSE 3=STOP 4=NEXT（与原型的 path 逐点对应，y 偏移 +782）。 */
    private fun bakeKeyGlyph(c: AndroidCanvas, kx: Float, index: Int) {
        val glyph = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFD7D7DC.toInt() }
        glyphPath.reset()
        when (index) {
            0 -> {
                glyphPath.moveTo(kx - 8f, 794f); glyphPath.lineTo(kx - 22f, 802f)
                glyphPath.lineTo(kx - 8f, 810f); glyphPath.close()
                glyphPath.moveTo(kx + 8f, 794f); glyphPath.lineTo(kx - 6f, 802f)
                glyphPath.lineTo(kx + 8f, 810f); glyphPath.close()
            }
            1 -> {
                glyphPath.moveTo(kx - 10f, 792f); glyphPath.lineTo(kx + 14f, 802f)
                glyphPath.lineTo(kx - 10f, 812f); glyphPath.close()
            }
            2 -> {
                glyphPath.addRect(kx - 12f, 792f, kx - 4f, 812f, Path.Direction.CW)
                glyphPath.addRect(kx + 4f, 792f, kx + 12f, 812f, Path.Direction.CW)
            }
            3 -> {
                glyphPath.addRoundRect(RectF(kx - 10f, 793f, kx + 10f, 813f), 2f, 2f, Path.Direction.CW)
            }
            else -> {
                glyphPath.moveTo(kx - 8f, 794f); glyphPath.lineTo(kx + 6f, 802f)
                glyphPath.lineTo(kx - 8f, 810f); glyphPath.close()
                glyphPath.moveTo(kx + 8f, 794f); glyphPath.lineTo(kx + 22f, 802f)
                glyphPath.lineTo(kx + 8f, 810f); glyphPath.close()
            }
        }
        c.drawPath(glyphPath, glyph)
    }

    private fun bakeVuDial(c: AndroidCanvas, cx: Float, label: String) {
        val bg = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
        bg.shader = LinearGradient(cx - 235f, 160f, cx - 235f, 328f,
            intArrayOf(0xFF1C1712.toInt(), 0xFF3A2C1C.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(cx - 235f, 160f, cx + 235f, 328f), 12f, 12f, bg)
        c.drawRoundRect(RectF(cx - 235f, 160f, cx + 235f, 328f), 12f, 12f,
            AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF0A0A0C.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 3f
            })
        // 验收 V12：表盘底部暖色内透光（原型 `#vuGlow`：底部中心 0.30 → 0）
        val glow = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
        glow.shader = RadialGradient(cx, 320f, 190f,
            intArrayOf(0x4DFFCF7A.toInt(), 0x00FFCF7A.toInt()),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(cx - 235f, 160f, cx + 235f, 328f), 12f, 12f, glow)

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
            letterSpacingCompat(5f / 13f)
        }
        c.drawText("VU", cx, 250f, vuText)
        val capText = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFA8A7A0.toInt(); textSize = 11f; textAlign = AndroidPaint.Align.CENTER
            letterSpacingCompat(3f / 11f)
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

        // 验收 V8：舱盖要有层次 —— 外缘暗描边 + 内层倒角亮线 + 斜向高光面（原型三件套，原先只有外壳一层）。
        c.drawRoundRect(RectF(50f, 26f, 950f, 594f), 30f, 30f,
            AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF08080A.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 4f
            })
        c.drawRoundRect(RectF(61f, 37f, 939f, 583f), 22f, 22f,
            AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = 0x12FFFFFF.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 2f
            })
        val shellSheen = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
        shellSheen.shader = LinearGradient(50f, 26f, 950f, 594f,
            intArrayOf(0x29FFFFFF.toInt(), 0x05FFFFFF.toInt(), 0x0DFFFFFF.toInt()),
            floatArrayOf(0f, 0.3f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(Path().apply {
            moveTo(70f, 26f); lineTo(360f, 26f); lineTo(150f, 594f); lineTo(60f, 594f)
            quadTo(50f, 594f, 50f, 584f); lineTo(50f, 40f); quadTo(50f, 26f, 70f, 26f)
            close()
        }, shellSheen)

        // 验收 V8：四角螺丝（原型 `#metal` 径向渐变 + 十字槽）
        bakeScrew(c, 70f, 58f)
        bakeScrew(c, 930f, 58f)
        bakeScrew(c, 70f, 562f)
        bakeScrew(c, 930f, 562f)

        // 标签纸 + 三条色带 + 书写线（歌名行在动态层）
        val label = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
        label.shader = LinearGradient(0f, 48f, 0f, 200f,
            intArrayOf(0xFFFBF6EA.toInt(), 0xFFECE2CD.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRect(RectF(92f, 48f, 908f, 200f), label)
        val red = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFC0392B.toInt() }
        // 红条要跟着标签的圆角走（原型用 `#labelClip` 裁掉四角）；⛔ 不用 clipPath
        //（`PhotoTransitionClipGateTest` 禁止 photo/ 以外使用，API 22 hwui 红线）⇒
        // 画成「上方圆角、下方交给蓝/金条覆盖」的路径，视觉等价。
        c.drawPath(Path().apply {
            addRoundRect(RectF(92f, 48f, 908f, 86f), 8f, 8f, Path.Direction.CW)
        }, red)
        val blue = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF2C5F8D.toInt() }
        c.drawRect(RectF(92f, 78f, 908f, 85f), blue)
        val gold = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFE0B64A.toInt() }
        c.drawRect(RectF(92f, 85f, 908f, 87.5f), gold)
        c.drawCircle(126f, 63f, 20f,
            AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFFF5EFE1.toInt() })
        c.drawCircle(126f, 63f, 20f,
            AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFC0392B.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 2f
            })
        val sideA = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFC0392B.toInt(); textSize = 24f; isFakeBoldText = true; textAlign = AndroidPaint.Align.CENTER
        }
        c.drawText("A", 126f, 70f, sideA)
        val tapeTitle = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFDF6E8.toInt(); textSize = 15f; isFakeBoldText = true
            letterSpacingCompat(3f / 15f)
        }
        c.drawText("MIXTAPE", 160f, 69f, tapeTitle)
        val no = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFDF6E8.toInt(); textSize = 12f; isFakeBoldText = true; textAlign = AndroidPaint.Align.RIGHT
            letterSpacingCompat(2f / 12f)
        }
        c.drawText("No. 07", 884f, 69f, no)
        val line = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xBFC8BDA4.toInt(); strokeWidth = 1f
        }
        for (i in 0..3) {
            val y = 120f + i * 20f
            c.drawLine(108f, y, 884f, y, line)
        }
        // 验收 V9：标签右侧淡淡的大写「A」表示 A 面（动态层绘制，见 drawLabelRows）
        val labelEdge = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFBDB094.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 1.5f
        }
        c.drawRoundRect(RectF(92f, 48f, 908f, 200f), 8f, 8f, labelEdge)

        // 磁带仓窗口底（原型在窗口下还有一层模糊投影）
        bakeSoftShadow(c, 128f, 212f, 872f, 458f, 16f, 3)
        val window = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF101014.toInt() }
        c.drawRoundRect(RectF(128f, 212f, 872f, 458f), 16f, 16f, window)
        c.drawRoundRect(RectF(128f, 212f, 872f, 458f), 16f, 16f,
            AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF040405.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 3f
            })
        c.drawRoundRect(RectF(128f, 212f, 872f, 458f), 16f, 16f,
            AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = 0x14FFFFFF.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 2f
            })

        // 磁头开口（在窗口之下、仓内之下沿）
        val head = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF131317.toInt() }
        c.drawRoundRect(RectF(356f, 462f, 644f, 546f), 12f, 12f, shellDark)
        c.drawRoundRect(RectF(356f, 462f, 644f, 546f), 12f, 12f,
            AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF000000.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 2f
            })
        c.drawRoundRect(RectF(362f, 468f, 638f, 540f), 9f, 9f, head)
        // 两个压带轮 + 中间那截走带（原型 `M392 522 H608` 的 14/10 双层描边）
        for (px in floatArrayOf(392f, 608f)) {
            c.save()
            c.translate(px, 504f)
            c.drawCircle(0f, 0f, 11f, metalFillPaint)
            c.drawCircle(0f, 0f, 11f,
                AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFF2A2A30.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 1.5f
                })
            c.restore()
            c.drawCircle(px, 504f, 4f, hubCorePaint)
        }
        c.drawLine(392f, 522f, 608f, 522f, tapeBedPaint)
        c.drawLine(392f, 522f, 608f, 522f, tapeRibbonPaint)
        c.drawRoundRect(RectF(470f, 480f, 530f, 510f), 5f, 5f,
            AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0xFF2A2A30.toInt() })
        c.drawRoundRect(RectF(470f, 480f, 530f, 510f), 5f, 5f,
            AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF48484F.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 1.5f
            })
        val compact = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0x38FFFFFF.toInt(); textSize = 13f; textAlign = AndroidPaint.Align.CENTER
            letterSpacingCompat(6f / 13f)
        }
        c.drawText("COMPACT CASSETTE", 500f, 574f, compact)
    }

    /** 验收 V8：磁带外壳四角螺丝（径向金属 + 十字槽 + 落影）。 */
    private fun bakeScrew(c: AndroidCanvas, x: Float, y: Float) {
        val shadow = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = 0x99050506.toInt() }
        val ring = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF2A2A2E.toInt(); style = AndroidPaint.Style.STROKE; strokeWidth = 1f
        }
        val cross = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF3A3A40.toInt(); strokeWidth = 2f; strokeCap = AndroidPaint.Cap.ROUND
        }
        c.save()
        c.translate(x, y)
        c.drawCircle(0f, 0f, 13f, shadow)
        c.drawCircle(0f, 0f, 10.5f, metalFillPaint)
        c.drawCircle(0f, 0f, 10.5f, ring)
        c.drawLine(-6f, 0f, 6f, 0f, cross)
        c.drawLine(0f, -6f, 0f, 6f, cross)
        c.restore()
    }
}
