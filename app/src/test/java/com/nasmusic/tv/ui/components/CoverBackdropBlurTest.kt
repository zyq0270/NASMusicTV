package com.nasmusic.tv.ui.components

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 沉浸页虚化背景的软件盒式模糊（API < 31 回退）纯函数单测（2026-12-19 电视实测反馈）。
 */
class CoverBackdropBlurTest {

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        (a shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun `纯色图模糊后仍是同一颜色（不能变暗或偏移）`() {
        val color = argb(255, 80, 160, 240)
        val src = IntArray(16 * 16) { color }
        val out = CoverBackdropBlur.boxBlurArgb(src, 16, 16, radius = 3)
        assertTrue("纯色图模糊后每个像素都应保持原色", out.all { it == color })
    }

    @Test
    fun `亮像素会被摊开到邻近像素`() {
        val w = 9; val h = 9
        val src = IntArray(w * h) { argb(255, 0, 0, 0) }
        src[4 * w + 4] = argb(255, 255, 255, 255)
        val out = CoverBackdropBlur.boxBlurArgb(src, w, h, radius = 2)
        val center = out[4 * w + 4]
        val neighbor = out[4 * w + 5]
        val bright = { p: Int -> (p ushr 16) and 0xFF }
        assertTrue("中心应比邻居更亮", bright(center) > bright(neighbor))
        assertTrue("邻居应被染亮（不再为零）", bright(neighbor) > 0)
    }

    @Test
    fun `边缘按 clamp 取值不会被压暗`() {
        // 左半白、右半黑：最左边缘像素不能因为窗口越界而变暗
        val w = 10; val h = 2
        val white = argb(255, 255, 255, 255)
        val src = IntArray(w * h) { i -> if (i % w < 5) white else argb(255, 0, 0, 0) }
        val out = CoverBackdropBlur.boxBlurArgb(src, w, h, radius = 1)
        assertEquals("最左边缘应保持纯白", 255, (out[0] ushr 16) and 0xFF)
    }

    @Test
    fun `radius 或 passes 为 0 时原样返回副本`() {
        val src = intArrayOf(argb(255, 1, 2, 3), argb(255, 4, 5, 6))
        val r0 = CoverBackdropBlur.boxBlurArgb(src, 2, 1, radius = 0)
        val p0 = CoverBackdropBlur.boxBlurArgb(src, 2, 1, radius = 2, passes = 0)
        assertArrayEquals(src, r0)
        assertArrayEquals(src, p0)
        assertNotEquals("返回应是副本而非同一引用", src, r0)
    }

    @Test
    fun `非法尺寸不抛异常`() {
        val out = CoverBackdropBlur.boxBlurArgb(intArrayOf(), 0, 0, radius = 2)
        assertEquals(0, out.size)
    }
}