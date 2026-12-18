package com.nasmusic.tv.visualizer.forest

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/**
 * E59 水面专属资源：64×1 R8 频谱条纹理 + 节拍涟漪环池（方案 §4.4 / §4.5）。
 */
internal class ForestCabinBars {
    var texId: Int = 0
        private set
    private val staging = ByteArray(BARS_WIDTH)

    fun init() {
        if (texId != 0) return
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        texId = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        val zeros = ByteBuffer.allocateDirect(BARS_WIDTH).order(ByteOrder.nativeOrder())
        for (i in 0 until BARS_WIDTH) zeros.put(0)
        zeros.position(0)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8, BARS_WIDTH, 1, 0, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, zeros)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    /**
     * 上传频谱条。`barCount = 32` 时把 32 个聚合值**各复制两份**写入 64 纹素，
     * 采样仍按 `u = vUv.x`（`uBarWidth = 1/32`）⇒ 条带宽度翻倍、覆盖全频段。
     */
    fun upload(bars: FloatArray, barCount: Int) {
        if (texId == 0) init()
        val n = barCount.coerceIn(1, BARS_WIDTH)
        for (i in 0 until BARS_WIDTH) {
            val src = (i * n) / BARS_WIDTH
            val v = bars.getOrElse(src) { 0f }
            staging[i] = (v.coerceIn(0f, 1f) * 255f).toInt().toByte()
        }
        val buf = ByteBuffer.allocateDirect(BARS_WIDTH).order(ByteOrder.nativeOrder())
        buf.put(staging)
        buf.position(0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, BARS_WIDTH, 1, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, buf)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    fun release() {
        if (texId != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(texId), 0)
            texId = 0
        }
    }

    companion object {
        const val BARS_WIDTH = 64
    }
}

/**
 * 节拍涟漪环池（固定 4 环，LOW 档取前 2 环）。
 * `beat` 触发时优先复用最老的环；⛔ 不新建对象（零分配）。
 */
internal class ForestCabinRipples(val maxRings: Int = ForestCabinParams.RIPPLE_POOL) {
    private val xs = FloatArray(maxRings)
    private val zs = FloatArray(maxRings)
    private val ages = FloatArray(maxRings) { Float.MAX_VALUE }

    /** 当前活跃环数。 */
    fun activeCount(limit: Int = maxRings): Int {
        var n = 0
        for (i in 0 until maxRings.coerceAtMost(limit)) if (ages[i] < LIFE) n++
        return n
    }

    /** 触发一环：复用最老的环（年龄最大者）。 */
    fun spawn(x: Float, z: Float) {
        var oldest = 0
        var best = -1f
        for (i in 0 until maxRings) {
            if (ages[i] > best) { best = ages[i]; oldest = i }
        }
        xs[oldest] = x
        zs[oldest] = z
        ages[oldest] = 0f
    }

    fun update(dt: Float) {
        for (i in 0 until maxRings) {
            if (ages[i] < LIFE) ages[i] += dt
        }
    }

    fun x(i: Int): Float = xs[i]
    fun z(i: Int): Float = zs[i]
    fun age(i: Int): Float = ages[i]

    /** 当前缩放（0.25 → 1.4）。 */
    fun scale(i: Int): Float = SCALE0 + (SCALE1 - SCALE0) * (ages[i] / LIFE).coerceIn(0f, 1f)

    /** 当前透明度（0.5 → 0）。 */
    fun alpha(i: Int): Float = (ALPHA0 * (1f - (ages[i] / LIFE).coerceIn(0f, 1f))).coerceAtLeast(0f)

    fun reset() {
        for (i in 0 until maxRings) ages[i] = Float.MAX_VALUE
    }

    companion object {
        const val LIFE = 1.8f
        const val SCALE0 = 0.25f
        const val SCALE1 = 1.4f
        const val ALPHA0 = 0.5f
    }
}
