package com.nasmusic.tv.visualizer.qingcheng

import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherCursorTest {
    private val keys = listOf("after", "clear", "fog", "rain")

    @Test fun `starts at after`() {
        assertEquals("after", WeatherCursor(keys).current())
    }

    @Test fun `advances in fixed order`() {
        val c = WeatherCursor(keys)
        assertEquals("clear", c.advance())
        assertEquals("fog", c.advance())
        assertEquals("rain", c.advance())
    }

    @Test fun `wraps back to after`() {
        val c = WeatherCursor(keys)
        repeat(4) { c.advance() }
        assertEquals("after", c.current())
    }

    @Test fun `setTo aligns without advancing`() {
        val c = WeatherCursor(keys)
        c.setTo("fog")
        assertEquals("fog", c.current())
        assertEquals("rain", c.advance())   // 手动切一档后，下一首歌继续往下走
    }

    @Test fun `setTo ignores unknown key`() {
        val c = WeatherCursor(keys)
        c.setTo("snow")
        assertEquals("after", c.current())
    }
}
