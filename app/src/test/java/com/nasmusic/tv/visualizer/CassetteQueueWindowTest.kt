package com.nasmusic.tv.visualizer

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** E56 R4：4 行歌名窗口的构造、边界留空与切歌前移。 */
class CassetteQueueWindowTest {

    private val queue = listOf("A0", "A1", "A2", "A3", "A4", "A5")

    @Test
    fun `中间位置列出上一首 当前 下一首 后续`() {
        assertArrayEquals(
            arrayOf("A1", "A2", "A3", "A4"),
            CassetteQueueWindow.rows(queue, 2)
        )
    }

    @Test
    fun `队首队尾越界留空 不循环到另一端`() {
        assertArrayEquals(arrayOf("", "A0", "A1", "A2"), CassetteQueueWindow.rows(queue, 0))
        assertArrayEquals(arrayOf("A4", "A5", "", ""), CassetteQueueWindow.rows(queue, 5))
        assertArrayEquals(arrayOf("", "", "", ""), CassetteQueueWindow.rows(queue, 8))
    }

    @Test
    fun `songId 变化等价于索引前移 窗口整体滚动`() {
        val before = CassetteQueueWindow.rows(queue, 1)
        val after = CassetteQueueWindow.rows(queue, 2)
        assertEquals(before[1], after[0])
        assertEquals(before[2], after[1])
        assertEquals(before[3], after[2])
    }

    @Test
    fun `空队列与空标题不抛异常`() {
        assertArrayEquals(arrayOf("", "", "", ""), CassetteQueueWindow.rows(emptyList(), 0))
        assertArrayEquals(
            arrayOf("", "", "", ""),
            CassetteQueueWindow.rows(listOf("", "", "", "", ""), 1)
        )
    }

    @Test
    fun `空行补刷新判据能识别队列晚到`() {
        // §9.2：首帧 songId 不变但队列晚到时，靠「当前行为空且队列非空」补一次刷新。
        val staleRows = CassetteQueueWindow.rows(emptyList(), 0)
        assertTrue(staleRows[1].isEmpty() && queue.isNotEmpty())
        val fresh = CassetteQueueWindow.rows(queue, 0)
        assertEquals("A0", fresh[1])
    }
}
