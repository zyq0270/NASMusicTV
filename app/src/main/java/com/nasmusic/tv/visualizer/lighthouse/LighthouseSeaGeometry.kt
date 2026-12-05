package com.nasmusic.tv.visualizer.lighthouse

import kotlin.math.hypot

/**
 * 海面投影网格 —— 原型 `Kc` 的逐行移植（方案 §6.4 / §6.3.1 pass 4 ②）。
 *
 * ## 规模（`divisor = 1` 时 ⛔ 一个数都不许改）
 *
 * - **448 × 336 = 150,528 顶点**（`aPos vec3` + `aSpacing float` ⇒ 16 B/顶点）
 * - **447 × 335 × 6 = 898,470 索引** ⇒ 顶点数 > 65,535，**必须 `GL_UNSIGNED_INT`**
 *
 * ## 弱 GPU 抽稀（[divisor]，E57 追加档专用）
 *
 * `divisor = 2 / 4` ⇒ 网格取 224×168 / 112×84：顶点仍是原型那批顶点的**子集**（行列按等距
 * 下标抽取，首尾行/列保留），`aSpacing` 按**新网格**的相邻顶点量。`SEA_VS` 本来就用 `aSpacing`
 * 让短波淡出（`1.0 - smoothstep(0.18, 0.5, aSpacing / len)`）⇒ 网格变疏时短波自己消失。
 *
 * ## 原型的两个分支（⛔ 不要"统一"成一个）
 *
 * 顶点在**投影空间**里按视锥铺一张 448×336 的网，再按 `y` 是否落在地平线以上决定：
 * 落在海平面上的直接投到 `±60000` 的远平面（否则会投到地平线后方），
 * 其余沿视线方向延伸。
 *
 * `aSpacing` 是**相邻顶点的世界距离**，`SEA_VS` 用它做消隐：
 * `smoothstep(0.18, 0.5, aSpacing / len)` —— 距离超过半波长就淡出（避免摩尔纹）。
 */
internal class LighthouseSeaGeometry(
    private val fwd: FloatArray,
    private val right: FloatArray,
    private val up: FloatArray,
    private val tanX: Float,
    private val tanY: Float,
    private val camY: Float,
    horizonNdc: Float,
    /** 网格抽稀：1 = 原型 448×336 原样；2 ⇒ 224×168；4 ⇒ 112×84。 */
    divisor: Int = 1,
) {

    private val horizon = horizonNdc + 0.012f

    /** 抽稀倍率（≥ 1）。 */
    private val step = divisor.coerceAtLeast(1)

    /** 抽稀后的列数 / 行数。 */
    val columnCount = colsFor(step)
    val rowCount = rowsFor(step)

    val positions = FloatArray(columnCount * rowCount * 3)
    val spacing = FloatArray(columnCount * rowCount)
    val indices = IntArray((columnCount - 1) * (rowCount - 1) * 6)

    fun build(): LighthouseSeaGeometry {
        val far = 60000f
        val cols = columnCount
        val rows = rowCount
        var s = 0
        for (r in 0 until rows) {
            // 原型的行 / 列下标：等距抽取，首尾保留（divisor = 1 时就是 r / c 本身）
            val row = r * (ROWS - 1) / (rows - 1)
            val b = -1.34f + (horizon - -1.34f) * row / 335f
            for (c in 0 until cols) {
                val col = c * (COLS - 1) / (cols - 1)
                val e = -1.3f + 2.6f * col / 447f
                val u = fwd[0] + e * tanX * right[0] + b * tanY * up[0]
                val y = fwd[1] + e * tanX * right[1] + b * tanY * up[1]
                val d = fwd[2] + e * tanX * right[2] + b * tanY * up[2]
                if (y < -camY / far) {
                    // 视线已经指向地平线以上 ⇒ 直接投到远平面
                    val k = -camY / y
                    positions[s++] = u * k
                    positions[s++] = 0f
                    positions[s++] = d * k
                } else {
                    val h = hypot(u, d)
                    val k = if (h == 0f) 1f else h
                    positions[s++] = u / k * far
                    positions[s++] = 0f
                    positions[s++] = d / k * far
                }
            }
        }

        // aSpacing：横向 / 纵向的相邻距离，取较大者（原型 `p()` 只量 xz 平面）
        fun dist(i: Int, j: Int): Float = hypot(
            positions[i * 3] - positions[j * 3],
            positions[i * 3 + 2] - positions[j * 3 + 2],
        )
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val idx = r * cols + c
                val dx = if (c > 0) dist(idx, idx - 1) else dist(idx, idx + 1)
                val dz = if (r > 0) dist(idx, idx - cols) else dist(idx, idx + cols)
                spacing[idx] = maxOf(dx, dz)
            }
        }

        var t = 0
        for (r in 0 until rows - 1) {
            for (c in 0 until cols - 1) {
                val a = r * cols + c
                val b = a + 1
                val cc = a + cols
                val d = cc + 1
                indices[t++] = a
                indices[t++] = b
                indices[t++] = cc
                indices[t++] = b
                indices[t++] = d
                indices[t++] = cc
            }
        }
        return this
    }

    companion object {
        const val COLS = 448
        const val ROWS = 336
        const val VERTEX_COUNT = COLS * ROWS            // 150,528
        const val INDEX_COUNT = (COLS - 1) * (ROWS - 1) * 6   // 898,470

        /** 每个顶点 16 B（`aPos` 3 float + `aSpacing` 1 float）。 */
        const val VERTEX_STRIDE_BYTES = 16

        /** 抽稀后的列数：`(448 − 1) / d + 1`（d = 1/2/4 ⇒ 448 / 224 / 112）。 */
        fun colsFor(divisor: Int): Int = (COLS - 1) / divisor.coerceAtLeast(1) + 1

        /** 抽稀后的行数：`(336 − 1) / d + 1`（d = 1/2/4 ⇒ 336 / 168 / 84）。 */
        fun rowsFor(divisor: Int): Int = (ROWS - 1) / divisor.coerceAtLeast(1) + 1
    }
}
