package com.nasmusic.tv.ui.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 沉浸页黑胶封面样式的纯逻辑单测（不依赖 Compose 运行时）。
 *
 * 覆盖：样式循环切换、上下滑阈值映射、舞台尺寸约束（半黑胶必须整体塞进舞台）。
 */
class VinylCoverTest {

    // ── T1 样式切换：三值循环，不越界（COVER → VINYL → PHOTO → COVER）──
    @Test
    fun `三档顺序循环且首尾相接`() {
        assertEquals(ImmersiveCoverStyle.VINYL, ImmersiveCoverStyle.COVER.next())
        assertEquals(ImmersiveCoverStyle.PHOTO, ImmersiveCoverStyle.VINYL.next())
        assertEquals(ImmersiveCoverStyle.COVER, ImmersiveCoverStyle.PHOTO.next())

        assertEquals(ImmersiveCoverStyle.PHOTO, ImmersiveCoverStyle.COVER.previous())
        assertEquals(ImmersiveCoverStyle.COVER, ImmersiveCoverStyle.VINYL.previous())
        assertEquals(ImmersiveCoverStyle.VINYL, ImmersiveCoverStyle.PHOTO.previous())
    }

    @Test
    fun `任意样式 next 再 previous 回到自身`() {
        for (style in ImmersiveCoverStyle.entries) {
            assertEquals(style, style.next().previous())
            assertEquals(style, style.previous().next())
        }
    }

    @Test
    fun `连续切 100 次仍按三值取模循环`() {
        var style = ImmersiveCoverStyle.COVER
        // 99 = 3 × 33 圈 ⇒ 回到起点
        repeat(99) { style = style.next() }
        assertEquals(ImmersiveCoverStyle.COVER, style)
        // 第 100 步 = 33 圈 + 1 步 ⇒ 落到黑胶（不再是两值时代的 COVER）
        style = style.next()
        assertEquals(ImmersiveCoverStyle.VINYL, style)
    }

    // ── T2 上下滑阈值（80dp 口径）──
    @Test
    fun `上滑过阈值切到下一样式`() {
        val threshold = 80f
        assertEquals(
            ImmersiveCoverStyle.VINYL,
            styleAfterVerticalSwipe(-81f, threshold, ImmersiveCoverStyle.COVER),
        )
        assertEquals(
            ImmersiveCoverStyle.PHOTO,
            styleAfterVerticalSwipe(-81f, threshold, ImmersiveCoverStyle.VINYL),
        )
        assertEquals(
            ImmersiveCoverStyle.COVER,
            styleAfterVerticalSwipe(-81f, threshold, ImmersiveCoverStyle.PHOTO),
        )
    }

    @Test
    fun `下滑过阈值切到上一样式`() {
        val threshold = 80f
        assertEquals(
            ImmersiveCoverStyle.COVER,
            styleAfterVerticalSwipe(81f, threshold, ImmersiveCoverStyle.VINYL),
        )
        assertEquals(
            ImmersiveCoverStyle.VINYL,
            styleAfterVerticalSwipe(81f, threshold, ImmersiveCoverStyle.PHOTO),
        )
        assertEquals(
            ImmersiveCoverStyle.PHOTO,
            styleAfterVerticalSwipe(81f, threshold, ImmersiveCoverStyle.COVER),
        )
    }

    @Test
    fun `位移未过阈值不切换`() {
        val threshold = 80f
        assertNull(styleAfterVerticalSwipe(79f, threshold, ImmersiveCoverStyle.COVER))
        assertNull(styleAfterVerticalSwipe(-79f, threshold, ImmersiveCoverStyle.COVER))
        assertNull(styleAfterVerticalSwipe(0f, threshold, ImmersiveCoverStyle.VINYL))
    }

    @Test
    fun `恰好等于阈值不切换`() {
        val threshold = 80f
        assertNull(styleAfterVerticalSwipe(threshold, threshold, ImmersiveCoverStyle.COVER))
        assertNull(styleAfterVerticalSwipe(-threshold, threshold, ImmersiveCoverStyle.COVER))
    }

    // ── T3 舞台尺寸：半黑胶组合不得溢出舞台宽度 ──
    @Test
    fun `宽屏舞台下黑胶组合宽度不超出可用宽度`() {
        val maxWidth = 900.dp
        val maxHeight = 1000.dp
        val cover = vinylCoverSide(maxWidth, maxHeight)
        assertTrue(
            "组合宽 ${vinylGroupWidth(cover)} 超出舞台宽 $maxWidth",
            vinylGroupWidth(cover).value <= maxWidth.value,
        )
    }

    @Test
    fun `窄高舞台下封面边长被高度限制`() {
        val maxWidth = 2000.dp
        val maxHeight = 400.dp
        val cover = vinylCoverSide(maxWidth, maxHeight)
        assertTrue("封面高 ${cover.value} 超出舞台高", cover.value <= maxHeight.value * 0.92f)
    }

    @Test
    fun `纯封面样式的边长不小于黑胶样式的封面边长`() {
        val maxWidth = 900.dp
        val maxHeight = 1000.dp
        assertTrue(
            coverSquareSide(maxWidth, maxHeight).value > vinylCoverSide(maxWidth, maxHeight).value,
        )
    }

    // ── T4b 扁平化（v1.12）：封面取消自绘阴影，改为 1px hairline 边界 ──
    @Test
    fun `封面用 1px hairline 取代自绘投影`() {
        val src = File("src/main/java/com/nasmusic/tv/ui/components/VinylCover.kt").let {
            if (it.isFile) it else File("app/src/main/java/com/nasmusic/tv/ui/components/VinylCover.kt")
        }
        assertTrue("读不到 VinylCover.kt：${src.absolutePath}", src.isFile)
        val text = src.readText(Charsets.UTF_8)
        assertTrue("封面必须画 1px hairline", text.contains("border(1.dp, NasMusicColors.Hairline"))
        assertTrue("封面不得再自绘投影", !text.contains("immersiveCoverShadow"))
    }

    // ── T4 旋转周期常量（防误改到非正数导致动画不转；档位口径 = 2026-12-12 实测放缓后）──
    @Test
    fun `旋转周期为正且处于缓慢档`() {
        // 实测反馈「转得偏快」后定为 20s/圈 ⇒ 守住「≥12 秒一圈」这个下限，别又调快回去
        assertTrue(
            "旋转周期 $VINYL_ROTATION_PERIOD_MS ms 不在缓慢档",
            VINYL_ROTATION_PERIOD_MS in 12_000..30_000,
        )
    }
}
