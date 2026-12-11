package com.nasmusic.tv.visualizer.rain

/**
 * E58「午夜窗雨」的**确定性随机源**：mulberry32 逐位移植。
 *
 * ## ⛔ 为什么不能复用 [com.nasmusic.tv.visualizer.VisualizerRandom]
 * `VisualizerRandom` 是 LCG（`state * 1664525 + 1013904223`），与原型
 * `docs/archive/Midnight Window — rain on glass.html:142-144` 的 mulberry32 **不同构**：
 * 同一 seed 下两条序列从第一个数就分叉 ⇒ 雨滴半径 / 合并顺序 / 轨迹分裂点全部对不上
 * （方案 §10.2 G-4 的 golden 逐值对拍会整体失败）。
 *
 * ## 逐位口径
 * 原型的 JS 形态：
 * ```
 * a = a + 0x6D2B79F5 | 0
 * t = Math.imul(a ^ a >>> 15, 1 | a)
 * t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t
 * return ((t ^ t >>> 14) >>> 0) / 4294967296
 * ```
 * Kotlin 的 `Int` 溢出与 JS `|0` / `Math.imul` 的 32 位回绕语义**逐位等价**，
 * `ushr` 等价于 JS 的 `>>>`。唯一要手工补的是末步 `>>> 0`（把 Int 当无符号数读）。
 *
 * ⚠️ 返回 [Double] 而不是 `Float`：golden 用 1e-6 容差比对，`Float` 的 7 位有效数字
 * 在 0.999… 附近已经不够。物理计算内部一律用 `Double`，只在落位图/绘制时才降到 `Float`。
 */
class RainRandom(seed: Int = DEFAULT_SEED) {

    private var state: Int = seed

    /** 原型 `mulberry(a)` 的返回值，落在 `[0, 1)`。 */
    fun next(): Double {
        state += 0x6D2B79F5
        var t = state
        t = (t xor (t ushr 15)) * (1 or state)
        t = (t + ((t xor (t ushr 7)) * (61 or t))) xor t
        val u = (t xor (t ushr 14)).toLong() and 0xFFFFFFFFL
        return u / 4294967296.0
    }

    /** 便捷形态：多数调用点只要 `Float`（绘制 / 位图烘焙）。 */
    fun nextFloat(): Float = next().toFloat()

    /** 重置到指定种子（`onEnter` 重进效果时用，保证两次进入的雨滴序列一致）。 */
    fun reseed(seed: Int = DEFAULT_SEED) {
        state = seed
    }

    companion object {
        /**
         * 物理层固定种子。
         *
         * ⚠️ 与音频**无关**：强度（`intensity`）只改参数、不改随机流，
         * 否则同一首歌在不同音量下会得到完全不同的雨滴序列（方案 §五.3）。
         */
        const val DEFAULT_SEED: Int = 0x4E3538 // "N58"
    }
}