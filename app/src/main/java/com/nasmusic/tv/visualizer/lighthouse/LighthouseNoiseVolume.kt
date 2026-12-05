package com.nasmusic.tv.visualizer.lighthouse

import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 64³ Perlin-Worley 3D 噪声体 —— 原型 `Jc(64)` 的逐行移植（方案 §6.6 / §9.4）。
 *
 * ## 图层（RGBA8）
 *
 * | 通道 | 内容 |
 * |---|---|
 * | R | 密度 `C` 的 **CDF 重映射**（原型最后一步才填，为的是让体素均匀分布） |
 * | G | `f(W*.625 + V*.25 + te*.125)` —— 8³/16³/32³ Worley 细节 |
 * | B | `f(V*.7 + te*.3)` —— 16³/32³ Worley |
 * | A | Perlin-Worley 混合 `C` |
 *
 * ⚠️ 原型的写入游标有个「**每体素跳过首字节**」的技巧：`M++` 之后再写 3 个通道，
 * 因此 `S[0]/S[4]/S[8]…` 留空给最后的 R 通道。⛔ 移植时别"顺手规整"成 4 个通道连写。
 *
 * ## 生成成本
 *
 * 桌面 x64 实测 **387 ms**（方案 §6.6）；ART + TV SoC 估 2~6 s。§9.4 的要求是「生成不占帧预算」：
 * 真机上由 `LighthouseGlScene` 放**后台线程**一次性 [generateAll]（纯 Kotlin 计算，不碰 GL），
 * 完成后回 GL 线程上传。[generateChunk] 保留给需要按块推进的调用方，真机路径不再使用。
 */
internal class LighthouseNoiseVolume(val size: Int = DEFAULT_SIZE) {

    /** 4 通道字节体（`size³ × 4`）。 */
    val data = ByteArray(size * size * size * 4)

    /** 密度（`size³`，`0..1`），用于 R 通道 CDF 与调试。 */
    val density = FloatArray(size * size * size)

    // 原型 12 个梯度的分量表（⛔ 顺序不可改）
    private val gx = intArrayOf(1, -1, 1, -1, 1, -1, 1, -1, 0, 0, 0, 0)
    private val gy = intArrayOf(1, 1, -1, -1, 0, 0, 0, 0, 1, -1, 1, -1)
    private val gz = intArrayOf(0, 0, 0, 0, 1, 1, -1, -1, 1, 1, -1, -1)

    private val perm = IntArray(512)

    private var worley4: Worley? = null
    private var worley8: Worley? = null
    private var worley16: Worley? = null
    private var worley32: Worley? = null

    /** 分帧游标（`generateChunk` 用）。 */
    private var cursor = 0

    private fun fade(u: Double): Double = u * u * u * (u * (u * 6 - 15) + 10)

    /** 原型 `f(u)`：clamp 到 [0,1]。⛔ 全程 **Double**（不要返回 Float——提前舍入到
     *  2⁻²⁴ 网格会让密度直方图在桶边界翻转，见 [fillVoxel] 里的说明）。 */
    private fun clampD(u: Double): Double = if (u < 0.0) 0.0 else if (u > 1.0) 1.0 else u

    /** 原型 `c(u,y,D,R,N,F)`：按置换表取 12 个梯度之一，再与坐标残差点积。 */
    private fun gradient(u: Int, y: Int, d: Int, rx: Double, ry: Double, rz: Double): Double {
        val idx = perm[perm[perm[u and 0xFF] + (y and 0xFF)] + (d and 0xFF)] % 12
        return gx[idx] * rx + gy[idx] * ry + gz[idx] * rz
    }

    /** 原型 `l(u,y,D,R)`：3D Perlin 噪声（周期 `period`）。 */
    private fun perlin(u: Double, y: Double, d: Double, period: Int): Double {
        val n = floor(u).toInt()
        val f = floor(y).toInt()
        val o = floor(d).toInt()
        val cu = u - n
        val cv = y - f
        val cw = d - o
        fun wrap(v: Int): Int = ((v % period) + period) % period
        val x0 = wrap(n)
        val y0 = wrap(f)
        val z0 = wrap(o)
        val x1 = wrap(n + 1)
        val y1 = wrap(f + 1)
        val z1 = wrap(o + 1)
        val fu = fade(cu)
        val fv = fade(cv)
        val fw = fade(cw)

        val d000 = gradient(x0, y0, z0, cu, cv, cw)
        val d100 = gradient(x1, y0, z0, cu - 1, cv, cw)
        val d010 = gradient(x0, y1, z0, cu, cv - 1, cw)
        val d110 = gradient(x1, y1, z0, cu - 1, cv - 1, cw)
        val d001 = gradient(x0, y0, z1, cu, cv, cw - 1)
        val d101 = gradient(x1, y0, z1, cu - 1, cv, cw - 1)
        val d011 = gradient(x0, y1, z1, cu, cv - 1, cw - 1)
        val d111 = gradient(x1, y1, z1, cu - 1, cv - 1, cw - 1)

        val x00 = d000 + fu * (d100 - d000)
        val x10 = d010 + fu * (d110 - d010)
        val x01 = d001 + fu * (d101 - d001)
        val x11 = d011 + fu * (d111 - d011)
        val y0v = x00 + fv * (x10 - x00)
        val y1v = x01 + fv * (x11 - x01)
        return y0v + fw * (y1v - y0v)
    }

    /** 原型 `h(u)`：Worley（3×3×3 最近点，返回值 `1 - min(sqrt(d²), 1)`）。 */
    private class Worley(val cells: Int, private val offsets: FloatArray) {
        fun sample(x: Double, y: Double, z: Double): Double {
            val fx = x * cells
            val fy = y * cells
            val fz = z * cells
            val ix = floor(fx).toInt()
            val iy = floor(fy).toInt()
            val iz = floor(fz).toInt()
            var best = 9.0
            for (dz in -1..1) {
                val cz = ((iz + dz) % cells + cells) % cells
                for (dy in -1..1) {
                    val cy = ((iy + dy) % cells + cells) % cells
                    for (dx in -1..1) {
                        val cx = ((ix + dx) % cells + cells) % cells
                        val base = (cx + cy * cells + cz * cells * cells) * 3
                        // ⛔ 必须先把 offsets 提升成 Double 再加：写成 `ix + dx + offsets[base] - fx`
                        //    时 Kotlin 会按 Int+Float=**Float** 先算 (格点+偏移)（31.x 处 ULP≈2e-6），
                        //    距离/开方随之偏差 ⇒ Worley 值在 ~20/262144 体素上差 ±1..3
                        //    （原型是全程 double，黄金对账 sha256 因此红）。
                        val px = (ix + dx) + offsets[base].toDouble() - fx
                        val py = (iy + dy) + offsets[base + 1].toDouble() - fy
                        val pz = (iz + dz) + offsets[base + 2].toDouble() - fz
                        val d2 = px * px + py * py + pz * pz
                        if (d2 < best) best = d2
                    }
                }
            }
            return 1.0 - min(sqrt(best), 1.0)
        }
    }

    /** 初始化置换表与 4 张 Worley 偏移表（原型顺序：`h(4) → h(8) → h(16) → h(32)`）。 */
    fun prepare() {
        val rnd = LighthouseRandom(LighthouseRandom.NOISE_SEED)
        val n = IntArray(256) { it }
        for (u in 255 downTo 1) {
            val y = floor(rnd.nextFloat() * (u + 1)).toInt()
            val d = n[u]
            n[u] = n[y]
            n[y] = d
        }
        for (u in 0 until 512) perm[u] = n[u and 0xFF]

        fun worley(cells: Int): Worley {
            val off = FloatArray(cells * cells * cells * 3) { rnd.nextFloat().toFloat() }
            return Worley(cells, off)
        }
        worley4 = worley(4)
        worley8 = worley(8)
        worley16 = worley(16)
        worley32 = worley(32)
        cursor = 0
    }

    /**
     * 分帧生成：一次填 [count] 个体素（§9.4）。
     * @return true = 全部生成完毕
     */
    fun generateChunk(count: Int): Boolean {
        if (worley4 == null) prepare()
        val total = size * size * size
        val end = min(total, cursor + count)
        while (cursor < end) {
            fillVoxel(cursor)
            cursor++
        }
        return cursor >= total
    }

    /** 一次性生成（单测 / 桌面基线用；真机上必须走 [generateChunk]）。 */
    fun generateAll() {
        generateChunk(size * size * size)
    }

    private fun fillVoxel(index: Int) {
        val w4 = requireNotNull(worley4)
        val w8 = requireNotNull(worley8)
        val w16 = requireNotNull(worley16)
        val w32 = requireNotNull(worley32)

        val i = index % size
        val j = (index / size) % size
        val k = index / (size * size)
        val x = (i + 0.5) / size
        val y = (j + 0.5) / size
        val z = (k + 0.5) / size

        // Perlin-Worley：4/8/16 三层加权（1 : 0.5 : 0.25）/ 1.75
        val p = (perlin(x * 4, y * 4, z * 4, 4) +
            0.5 * perlin(x * 8, y * 8, z * 8, 8) +
            0.25 * perlin(x * 16, y * 16, z * 16, 16)) / 1.75
        val w4v = w4.sample(x, y, z)
        val w8v = w8.sample(x, y, z)
        val w16v = w16.sample(x, y, z)
        val w32v = w32.sample(x, y, z)
        val wMix = w4v * 0.625 + w8v * 0.25 + w16v * 0.125

        // ⛔ **全程 Double**：原型 `f()` 是 double，写 Float32Array 的只有 `p[]`（密度）。
        //  曾经让 `clamp01` 返回 Float、通道写入再 `×255f` ⇒ c 与 G/B/A 被提前舍入到
        //  2⁻²⁴ 网格 ⇒ 密度直方图在桶边界翻转 ⇒ CDF 全表微移 ⇒ 大批 R 通道 ±1
        //  （黄金对账 sha256 红、而低桶采样体素恰好全过——正是这种「局部一致」的假象）。
        val cD = clampD(p * 1.4 + 0.5)
        val densD = clampD(wMix + cD * (1.0 - wMix))
        density[index] = densD.toFloat()

        val base = index * 4
        // ⚠️ 原型 `M++` 先跳过首字节（R 通道留给 CDF），这里同样是 base+1 起写
        data[base + 1] = ((clampD(w8v * 0.625 + w16v * 0.25 + w32v * 0.125) * 255.0).toInt()).toByte()
        data[base + 2] = ((clampD(w16v * 0.7 + w32v * 0.3) * 255.0).toInt()).toByte()
        data[base + 3] = ((cD * 255.0).toInt()).toByte()
    }

    /** 最后一步：把密度按 CDF 重映射写进 R 通道（原型结尾的 `S[u*4] = …`）。 */
    fun applyDensityCdf() {
        val histogram = IntArray(256)
        for (d in density) {
            val b = min(255, floor(d * 255.0).toInt())
            histogram[b]++
        }
        val cdf = FloatArray(256)
        var acc = 0
        for (u in 0 until 256) {
            acc += histogram[u]
            cdf[u] = acc.toFloat() / density.size
        }
        for (u in density.indices) {
            val b = min(255, floor(density[u] * 255.0).toInt())
            data[u * 4] = ((cdf[b] * 255f).roundToInt()).toByte()
        }
    }

    companion object {
        const val DEFAULT_SIZE = 64

        /** 一次生成的体素数（64³ = 262,144）。 */
        const val VOXEL_COUNT = 64 * 64 * 64

        /** 字节数（1 MB）。 */
        const val BYTE_COUNT = VOXEL_COUNT * 4
    }
}