package com.nasmusic.tv.visualizer.forest

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * E59 精灵层资源：灯晕 / 炊烟广告牌四边形、花粉点云、上下暗角全屏四边形（方案 §4 / §5.2）。
 */
internal object ForestCabinGlow {

    /** 广告牌四边形（pos2 + uv2，中心为原点）。 */
    fun spriteQuadVertices(): FloatArray = floatArrayOf(
        -0.5f, -0.5f, 0f, 0f,
        0.5f, -0.5f, 1f, 0f,
        0.5f, 0.5f, 1f, 1f,
        -0.5f, 0.5f, 0f, 1f,
    )

    fun spriteQuadIndices(): IntArray = intArrayOf(0, 1, 2, 0, 2, 3)

    /** 全屏四边形（pos2 + uv2，uv 0..1）。 */
    fun fullscreenQuadVertices(): FloatArray = floatArrayOf(
        -1f, -1f, 0f, 0f,
        1f, -1f, 1f, 0f,
        1f, 1f, 1f, 1f,
        -1f, 1f, 0f, 1f,
    )

    fun fullscreenQuadIndices(): IntArray = intArrayOf(0, 1, 2, 0, 2, 3)

    /**
     * 花粉点云（原型 `b1`，seed 919）：150 点，交错布局 9 float：
     * pos3 + phase1 + size1 + speed1 + color3（颜色已转线性）。
     */
    fun pollenVertices(count: Int = ForestCabinParams.POLLEN_POINTS): FloatArray {
        val rnd = ForestCabinRandom(919)
        val palette = arrayOf(
            ForestCabinParams.Rgb.hex(0xfff0b3).linear(),
            ForestCabinParams.Rgb.hex(0xffe2a0).linear(),
            ForestCabinParams.Rgb.hex(0xfff7d8).linear(),
            ForestCabinParams.Rgb.hex(0xe8f4c3).linear(),
            ForestCabinParams.Rgb.hex(0xffd692).linear(),
        )
        val out = FloatArray(count * 9)
        for (i in 0 until count) {
            var c = 0f
            var l = 0f
            var guard = 0
            do {
                val a = rnd.nextFloat() * Math.PI * 2
                val n = sqrt(rnd.nextFloat()) * 8.4
                c = cos(a).toFloat() * n.toFloat()
                l = sin(a).toFloat() * n.toFloat()
                guard++
            } while (guard < 20 && (kotlin.math.hypot(c, l) > 9.3f || c < -9f))
            val d = ForestCabinGeometry.terrainHeight(c, l) + rnd.range(0.35f, 3.1f) +
                if (rnd.chance(0.22f)) rnd.range(0.4f, 1.6f) else 0f
            val col = palette[(rnd.nextFloat() * palette.size).toInt().coerceAtMost(palette.lastIndex)]
            val b = i * 9
            out[b] = c
            out[b + 1] = d
            out[b + 2] = l
            out[b + 3] = rnd.nextFloat().toFloat() * (Math.PI * 2).toFloat()
            out[b + 4] = rnd.range(2.2f, 5.6f)
            out[b + 5] = rnd.range(0.55f, 1.15f)
            out[b + 6] = Math.pow(col.r.toDouble(), 2.2).toFloat()
            out[b + 7] = Math.pow(col.g.toDouble(), 2.2).toFloat()
            out[b + 8] = Math.pow(col.b.toDouble(), 2.2).toFloat()
        }
        return out
    }
}
