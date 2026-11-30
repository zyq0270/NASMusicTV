package com.nasmusic.tv.ui.components

import com.nasmusic.tv.ui.components.picker.dialCenterIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 快选拨盘「条目文字 vs 实际结果」错位的回归门禁。
 *
 * 根因：确认曾按 `selectedIndex`（动画目标）取值，而 D-Pad 移动用 tween(220ms)，
 * 连按方向键时动画持续重启、画面落后目标若干个槽位 ⇒ 用户对着屏幕上某条文字按 OK，
 * 实际播/搜的是后面另一条。修法：确认按**画面中心**取索引，D-Pad 移动直接 snap。
 */
class ArcDialPickerCenterIndexTest {

    @Test
    fun `center index follows the band the user sees`() {
        val h = 56f
        assertEquals("正中槽位", 2, dialCenterIndex(2.0f * h, h, 6))
        assertEquals("略偏下取到 2", 2, dialCenterIndex(2.4f * h, h, 6))
        assertEquals("过半取到 3", 3, dialCenterIndex(2.6f * h, h, 6))
        assertEquals("动画在两项之间也落在可见的那一项", 2, dialCenterIndex(2.49f * h, h, 6))
    }

    @Test
    fun `center index clamps into list bounds`() {
        val h = 56f
        assertEquals(0, dialCenterIndex(-500f, h, 6))
        assertEquals(6, dialCenterIndex(99f * h, h, 6))
        assertEquals(0, dialCenterIndex(0f, 0f, 6))
    }

    @Test
    fun `picker confirms by center index and snaps on d-pad`() {
        val src = source("ui/components/picker/ArcDialPicker.kt")
        assertTrue("Enter 必须按画面中心确认", src.contains("val idx = dialCenterIndex(scrollPx.value, itemPx, lastIndex)"))
        assertFalse("不得再按动画目标确认", src.contains("onConfirm(safeIndex, items[safeIndex])"))
        assertTrue("D-Pad 移动必须以中心为基准", src.contains("val current = dialCenterIndex(scrollPx.value, itemPx, lastIndex)"))
        assertTrue("D-Pad 变化必须 snap", src.contains("if (dPadMode) scrollPx.snapTo(target)"))
    }

    @Test
    fun `tv ok key is intercepted and rows are not focus targets`() {
        val src = source("ui/components/picker/ArcDialPicker.kt")
        // 真机 OK 键是 KEYCODE_DPAD_CENTER（Compose Key.DirectionCenter），只认 Enter 的拦截
        // 在电视上根本不触发 ⇒ 事件落到「焦点所在的那一行」的 clickable 上，确认出另一条。
        assertTrue(
            "TV OK(DPAD_CENTER) 必须与 Enter 一样被中心确认拦截",
            src.contains("Key.DirectionCenter")
        )
        assertTrue(
            "拦截分支须同时覆盖 Enter/NumPadEnter/DirectionCenter",
            src.contains("Key.Enter, Key.NumPadEnter, Key.DirectionCenter")
        )
        // clickable 自带 focusable ⇒ 行会成为焦点目标；各行 graphicsLayer 平移后布局框全部重叠，
        // 焦点先后与视觉中心无关。TV 模式必须把行排除出焦点，只留拨盘本身。
        assertTrue(
            "TV 模式下条目行不得可聚焦",
            src.contains("if (dPadMode) Modifier.focusProperties { canFocus = false } else Modifier")
        )
    }

    private fun source(relative: String, base: String = "app/src/main/java/com/nasmusic/tv"): String {
        val root = listOf(
            File(base, relative),
            File("../$base", relative),
            File(System.getProperty("user.dir", ""), "$base/$relative"),
            File(System.getProperty("user.dir", ""), "app/$base/$relative"),
        ).firstOrNull { it.isFile }
            ?: throw AssertionError("找不到源码：$base/$relative")
        return root.readText(Charsets.UTF_8)
    }
}
