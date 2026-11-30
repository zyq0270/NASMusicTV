package com.nasmusic.tv.visualizer

/**
 * E56「磁带」走带动作 —— 与 `PlayerVM` 的公开操作一一对应。
 *
 * 验收 V3（2026-11-30）：首尾两键由「快退 / 快进」改为「上一曲 / 下一曲」
 * —— 图标与功能同步改，磁带卷轴恒正转（切曲不是倒带，不再有 reversed 视觉）。
 */
enum class TransportAction { PREV, PLAY, PAUSE, STOP, NEXT }

/**
 * 渲染器向舞台暴露的「可被遥控器聚焦操作」能力（E56）。
 *
 * 舞台不认识磁带效果的具体实现，只识别本接口：
 * - 上 / 下键 → [moveFocus]
 * - 确认键（DPAD_CENTER / ENTER）→ [focusedAction] 后由舞台转发给 PlayerVM
 * - 手机点击 → [actionAtCanvas] 按**落点**命中按钮（与焦点框无关）
 *
 * 默认没有实现本接口的渲染器 ⇒ 其余 30+ 效果零改动、按键维持原语义。
 */
interface CassetteTransport {
    /**
     * 移动焦点（循环 5 个按钮）。
     * @return 新索引（0..4，对应 PREV / PLAY / PAUSE / STOP / NEXT）
     */
    fun moveFocus(delta: Int): Int

    /** 当前焦点按钮对应的动作（仅遥控器确认键使用） */
    fun focusedAction(): TransportAction

    /**
     * 手机点击命中测试：入参是**画布像素坐标**（与 `detectTapGestures` 的 Offset 同空间），
     * 由实现方逆变换回设计画幅。点中走带键才返回动作，点在空白处返回 null。
     * ⛔ 不得回退到 [focusedAction] —— 焦点框属于遥控器，与手指点击无关。
     */
    fun actionAtCanvas(canvasX: Float, canvasY: Float): TransportAction?
}

/**
 * E56 验收 V7：走带按键命中几何（设计画幅 1200×900，与渲染器焦点框完全一致）。
 * 抽成纯函数以便单测直接断言「点哪个键就执行哪个动作」。
 */
object CassetteKeyHit {
    const val Y_TOP = 774f
    const val Y_BOTTOM = 846f
    const val HALF_W = 48f
    /** 五个键中心：PREV / PLAY / PAUSE / STOP / NEXT */
    val CENTERS = floatArrayOf(250f, 370f, 490f, 610f, 730f)

    /** 设计坐标 → 命中的动作；点在按键之外返回 null。 */
    fun actionAtDesign(x: Float, y: Float): TransportAction? {
        if (y < Y_TOP || y > Y_BOTTOM) return null
        for (i in CENTERS.indices) {
            val d = x - CENTERS[i]
            if (d >= -HALF_W && d <= HALF_W) return TransportAction.entries[i]
        }
        return null
    }
}

/**
 * E56 焦点状态的**纯实现**（无 Android 依赖，单测直接跑边界）。
 * 渲染器只做委托，保证「循环 5 个按钮」这条逻辑可脱离 Android 验证。
 */
internal class CassetteTransportState {
    private val actions = TransportAction.entries
    var focusIndex: Int = 1
        private set

    fun reset() { focusIndex = 1 }

    fun moveFocus(delta: Int): Int {
        val n = actions.size
        focusIndex = ((focusIndex + delta) % n + n) % n
        return focusIndex
    }

    fun focusedAction(): TransportAction = actions[focusIndex]
}

/** E56 四行歌名窗口的**纯构造**（越界留空，不循环到队尾）。 */
internal object CassetteQueueWindow {
    fun rows(queue: List<String>, index: Int): Array<String> = arrayOf(
        queue.getOrNull(index - 1).orEmpty(),
        queue.getOrNull(index).orEmpty(),
        queue.getOrNull(index + 1).orEmpty(),
        queue.getOrNull(index + 2).orEmpty()
    )
}

/**
 * E56 磁带标签排版的**纯几何**（无 Android 依赖，单测直接跑）。
 *
 * 标签纸在磁带局部坐标 x=92..908，书写线右端 884 ⇒ 艺术家右对齐到 860：
 * 距纸缘留 48、距线端留 24，**不做满也不贴边**。
 */
object CassetteLabelLayout {
    const val TITLE_LEFT = 120f
    const val ARTIST_RIGHT = 860f
    const val MIN_GAP = 24f
    const val MAX_ARTIST_W = 260f
    const val MIN_TITLE_W = 120f

    /** 给定艺术家实测宽度，算出歌名可用宽度（夹在最小宽度之上，保证不重叠）。 */
    fun titleWidth(artistWidth: Float): Float =
        (ARTIST_RIGHT - artistWidth.coerceAtLeast(0f) - MIN_GAP - TITLE_LEFT)
            .coerceAtLeast(MIN_TITLE_W)
}

/**
 * E56 卷轴几何的**纯函数**（无 Android 依赖，单测直接断言相位 → 接缝线方位）。
 *
 * 参照 `docs/archive/cassette-tape.html`：磁带自左轮底部放出、右轮底部卷入 ⇒ 两轮底部切点
 * 线速度都向右 ⇒ 播放 / FF 时两轮同为**逆时针**。初始接缝线在 12 点方向（-90°），
 * 走 1/4 圈后必须到 **9 点**（-180°）；纯函数的 reversed=true 反向到 **3 点**（0°）
 *（验收 V3 后 UI 已无倒带键，此参数仅保留几何能力与门禁测试）。
 */
object CassetteReelGeometry {
    const val DESIGN_W = 1200f
    const val DESIGN_H = 900f

    /** 左轮（供带，满）周期：常速 17s，快进/倒带 4.2s */
    const val LEFT_PERIOD_MS = 17_000L
    const val LEFT_PERIOD_FAST_MS = 4_200L
    /** 右轮（收带，空）周期：常速 11s，快进/倒带 2.7s */
    const val RIGHT_PERIOD_MS = 11_000L
    const val RIGHT_PERIOD_FAST_MS = 2_700L

    /**
     * 接缝线角度（度，画布坐标：0° = 3 点，-90° = 12 点，规范化到 [-180, 180)）。
     * @param phaseTurns 已走过的圈数（可 >1）
     * @param reversed true = 顺时针（几何反向能力）；false = 正转（播放 / 切曲）
     */
    fun seamAngleDeg(phaseTurns: Float, reversed: Boolean = false): Float {
        val raw = if (reversed) -90f + phaseTurns * 360f else -90f - phaseTurns * 360f
        var a = (raw + 180f) % 360f
        if (a < 0f) a += 360f
        return a - 180f
    }

    /** 单调时钟累计的相位（圈数）。 */
    fun phase(elapsedMs: Long, periodMs: Long): Float =
        if (periodMs <= 0L) 0f else (elapsedMs % periodMs) / periodMs.toFloat()
}
