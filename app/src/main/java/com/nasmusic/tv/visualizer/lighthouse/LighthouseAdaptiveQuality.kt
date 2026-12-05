package com.nasmusic.tv.visualizer.lighthouse

import kotlin.math.min

/**
 * E57 的自适应画质（**纯逻辑**，不碰 GL）。喂每帧的**原始帧间隔**，吐出「该换档了」的决定。
 *
 * ## 统计窗口：照原型
 *
 * 原型 `fe(re)`：前 8 帧不计；累计到「≥ 50 帧」或「≥ 4 帧且累计 > 1.5 s」取平均；
 * 平均帧时 > 27 ms 就降一档，**只降不升**。快设备 1 秒多结算一次，慢设备 4 帧就结算——
 * 1.4 fps 的电视不会被「攒满 120 帧」卡住八十多秒。
 *
 * ## 和原型不一样的三处（都是为弱 GPU 补的，如实记录）
 *
 * 1. **阈值 22 ms**（E52 同值；原型 27 ms）⇒ 目标是在 60 Hz 面板上锁满 60 fps。
 * 2. **慢得多就多跳几档**：帧时 > 4× 阈值跳 2 档，> 12× 跳 4 档。原型一次一档——在 1.4 fps 的
 *    电视上走完 9 档要二十多秒幻灯片。
 * 3. **允许升档探测**（原型只降不升）：多跳可能跳过头。连续 8 s「宽裕」就往上试一档；
 *   试上去后第一个窗口若不宽裕就退回，并把那一档**拉黑**（本会话不再进）。
 *   每一档最多被离开一次 ⇒ 不会来回振荡，也不会在「夜晚降下去、白天升回来」之间呼吸。
 *
 * 「宽裕」= 平均帧时 < [comfortableMs]（≈ 57 fps 以上，含 60 Hz 垂直同步锁帧的 16.7 ms）。
 * 只要求「不慢」（< 22 ms）就升档，会把 60 fps 换成 45 fps 的更高分辨率——不划算。
 */
internal class LighthouseAdaptiveQuality(
    /** 阶梯长度（[LighthouseQuality.LADDER] 的大小）。 */
    private val levelCount: Int,
    /** 判慢阈值（ms）：窗口平均超过它就降档。 */
    private val downMs: Double = DOWN_MS,
    /** 「宽裕」阈值（ms）：窗口平均低于它才允许升档探测。 */
    private val comfortableMs: Double = COMFORTABLE_MS,
    /** 升档探测前要求连续宽裕的时长（ms）。 */
    private val upHoldMs: Double = UP_HOLD_MS,
    /** 热身帧数（不计入统计；原型 8）。 */
    private val warmUpFrames: Int = WARM_UP_FRAMES,
    /** 窗口最少帧数（原型 4）。 */
    private val minWindowFrames: Int = MIN_WINDOW_FRAMES,
    /** 窗口最多帧数（原型 50）。 */
    private val maxWindowFrames: Int = MAX_WINDOW_FRAMES,
    /** 慢设备提前结算：窗口累计帧时达到它（ms，原型 1.5 s）即可结算。 */
    private val windowMs: Double = WINDOW_MS,
) {

    companion object {
        const val DOWN_MS = 22.0
        const val COMFORTABLE_MS = 17.5
        const val UP_HOLD_MS = 8000.0
        const val WARM_UP_FRAMES = 8
        const val MIN_WINDOW_FRAMES = 4
        const val MAX_WINDOW_FRAMES = 50
        const val WINDOW_MS = 1500.0

        /** 多跳判定：帧时超过阈值的这个倍数 ⇒ 一次跳 [jumpLevels] 返回的档数。 */
        fun jumpLevels(meanMs: Double, downMs: Double = DOWN_MS): Int = when {
            meanMs > downMs * 12.0 -> 4
            meanMs > downMs * 4.0 -> 2
            else -> 1
        }
    }

    /** 一次换档决定。 */
    sealed class Decision {
        /** 降档（[jump] = true 表示一次跳了多档）。 */
        data class Down(val from: Int, val to: Int, val frameMs: Double, val jump: Boolean) : Decision()

        /** 升档探测。 */
        data class Up(val from: Int, val to: Int, val frameMs: Double) : Decision()

        /** 换档后第一个窗口即宽裕 ⇒ 这一档站住了（每个档只报一次）。 */
        data class Steady(val level: Int, val frameMs: Double) : Decision()
    }

    /** 当前档位在阶梯里的下标。 */
    var index: Int = 0
        private set

    /** 被判定「太慢」的档（本会话不再进入）。 */
    private val forbidden = BooleanArray(levelCount)

    private var warm = warmUpFrames
    private var acc = 0.0
    private var n = 0
    private var comfortableForMs = 0.0
    private var probing = false
    private var reportedSteady = false

    /** 会话内累计降档次数。 */
    var downgrades: Int = 0
        private set

    /** 会话内累计升档次数。 */
    var upgrades: Int = 0
        private set

    /** 已被拉黑的档数。 */
    val forbiddenCount: Int get() = forbidden.count { it }

    /**
     * 把起点钉到 [levelIndex]，清空统计（换档后的重建帧不计入）。
     * ⛔ 不清拉黑名单——那正是防振荡的记忆。
     */
    fun resetTo(levelIndex: Int) {
        index = levelIndex.coerceIn(0, levelCount - 1)
        restartWindow()
    }

    /** 清空窗口与计时（恢复播放 / 重建资源后调用，避免把那一下卡顿算成「慢」）。 */
    fun restartWindow(warmFrames: Int = 2) {
        warm = maxOf(warmFrames, 0)
        acc = 0.0
        n = 0
        comfortableForMs = 0.0
        probing = false
        reportedSteady = false
    }

    /**
     * 喂一帧。
     *
     * @param frameMs 本帧的**原始**间隔（ms，不夹取——原型 `fe(j)` 用的也是未夹取的 `j`）
     * @return 换档 / 站稳了才返回决定，否则 `null`
     */
    fun onFrame(frameMs: Double): Decision? {
        if (levelCount <= 1) return null
        if (warm > 0) {
            warm--
            return null
        }
        if (frameMs.isNaN() || frameMs < 0.0) return null
        acc += frameMs
        n++
        val closed = n >= maxWindowFrames || (n >= minWindowFrames && acc >= windowMs)
        if (!closed) return null

        val mean = acc / n
        val spanMs = acc
        acc = 0.0
        n = 0
        if (!reportedSteady && mean in comfortableMs..downMs) {
            // 不宽裕也不算慢：也算站住了（不再等「宽裕」才报）
            reportedSteady = true
        }
        return when {
            mean > downMs -> {
                comfortableForMs = 0.0
                probing = false
                if (index >= levelCount - 1) {
                    null
                } else {
                    val from = index
                    forbidden[index] = true
                    index = min(levelCount - 1, index + jumpLevels(mean, downMs))
                    downgrades++
                    Decision.Down(from, index, mean, index - from > 1)
                }
            }
            mean < comfortableMs -> {
                comfortableForMs += spanMs
                if (probing) {
                    probing = false
                    reportedSteady = true
                    Decision.Steady(index, mean)
                } else {
                    if (comfortableForMs >= upHoldMs && index > 0 && !forbidden[index - 1]) {
                        val from = index
                        index--
                        upgrades++
                        comfortableForMs = 0.0
                        probing = true
                        reportedSteady = false
                        Decision.Up(from, index, mean)
                    } else {
                        if (!reportedSteady) {
                            reportedSteady = true
                            Decision.Steady(index, mean)
                        } else {
                            null
                        }
                    }
                }
            }
            else -> {
                // 既不宽裕也不慢（17.5–22 ms）：如果刚试上去一档，这一档没带来满帧 ⇒ 退回并拉黑
                comfortableForMs = 0.0
                if (probing) {
                    probing = false
                    forbidden[index] = true
                    val from = index
                    index++
                    downgrades++
                    Decision.Down(from, index, mean, false)
                } else {
                    null
                }
            }
        }
    }
}
