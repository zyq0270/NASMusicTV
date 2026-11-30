package com.nasmusic.tv.visualizer

import org.junit.Assert.assertEquals
import org.junit.Test

/** E56 R2：5 个走带按钮的焦点循环与动作映射（纯逻辑，无 Android 依赖）。 */
class CassetteTransportTest {

    private val state = CassetteTransportState()

    @Test
    fun `默认焦点落在 PLAY`() {
        assertEquals(1, state.focusIndex)
        assertEquals(TransportAction.PLAY, state.focusedAction())
    }

    @Test
    fun `上下移动循环 0 到 4 边界`() {
        assertEquals(0, state.moveFocus(-1))
        assertEquals(TransportAction.PREV, state.focusedAction())
        assertEquals(4, state.moveFocus(-1))
        assertEquals(TransportAction.NEXT, state.focusedAction())
        assertEquals(0, state.moveFocus(1))
        assertEquals(TransportAction.PREV, state.focusedAction())
    }

    @Test
    fun `一次移动多格也能正确取模`() {
        assertEquals(3, state.moveFocus(2))
        assertEquals(TransportAction.STOP, state.focusedAction())
        assertEquals(2, state.moveFocus(-1))
        assertEquals(TransportAction.PAUSE, state.focusedAction())
        assertEquals(1, state.moveFocus(-1))
        assertEquals(TransportAction.PLAY, state.focusedAction())
    }

    @Test
    fun `五个动作与按钮顺序一一对应`() {
        val expected = listOf(
            TransportAction.PREV, TransportAction.PLAY, TransportAction.PAUSE,
            TransportAction.STOP, TransportAction.NEXT
        )
        state.reset()
        state.moveFocus(-1)              // 默认焦点是 PLAY ⇒ 先回到 PREV 再顺序走一圈
        for (i in expected.indices) {
            assertEquals(expected[i], state.focusedAction())
            state.moveFocus(1)
        }
        assertEquals(expected[0], state.focusedAction())
    }
}
