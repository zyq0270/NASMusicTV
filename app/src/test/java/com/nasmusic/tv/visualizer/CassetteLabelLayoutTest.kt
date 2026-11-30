package com.nasmusic.tv.visualizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * E56 磁带标签排版门禁：歌名左对齐、艺术家右对齐且留白，两者不得重叠。
 */
class CassetteLabelLayoutTest {

    @Test
    fun `艺术家右对齐位置留白 不贴封面最右边`() {
        val right = CassetteLabelLayout.ARTIST_RIGHT
        // 标签纸 x=92..908、书写线右端 884 ⇒ 右缘留白，但仍在后半段（较远）。
        assertTrue("艺术家右缘必须在标签纸内", right < 908f)
        assertTrue("艺术家右缘必须在书写线内并留白", right < 884f)
        assertTrue("右对齐点应靠右，不与歌名挤在一起", right > 780f)
    }

    @Test
    fun `无艺术家时歌名可用全宽`() {
        assertEquals(716f, CassetteLabelLayout.titleWidth(0f))
    }

    @Test
    fun `艺术家越宽歌名越窄 且保留最小间距`() {
        val full = CassetteLabelLayout.titleWidth(CassetteLabelLayout.MAX_ARTIST_W)
        assertEquals(456f, full)
        assertTrue("艺术家变宽时歌名可用宽度必须收窄",
            full < CassetteLabelLayout.titleWidth(0f))
        // 歌名右端 + 间距 + 艺术家宽度不得超过右对齐点。
        val artistW = CassetteLabelLayout.MAX_ARTIST_W
        assertTrue("歌名与艺术家不得重叠",
            CassetteLabelLayout.TITLE_LEFT + full + CassetteLabelLayout.MIN_GAP + artistW <=
                CassetteLabelLayout.ARTIST_RIGHT)
    }

    @Test
    fun `艺术家超宽时歌名仍保底`() {
        assertEquals(CassetteLabelLayout.MIN_TITLE_W,
            CassetteLabelLayout.titleWidth(5000f))
    }
}
