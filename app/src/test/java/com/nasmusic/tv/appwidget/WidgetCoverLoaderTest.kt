package com.nasmusic.tv.appwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * 小组件封面加载器与字号常量的纯 JVM 用例（不启 Android 运行时、不触网络）。
 */
class WidgetCoverLoaderTest {
    @Before
    fun setUp() {
        WidgetCoverLoader.resetForTest()
    }

    @Test
    fun `cache key carries the target pixel size`() {
        assertEquals("song@384", WidgetCoverLoader.cacheKey("song", 384))
        assertEquals("a|http://cover@192", WidgetCoverLoader.cacheKey("a|http://cover", 192))
        assertNotEquals(
            "different pixel sizes must not share a cache key",
            WidgetCoverLoader.cacheKey("song", 384),
            WidgetCoverLoader.cacheKey("song", 288),
        )
    }

    @Test
    fun `uncached covers resolve to null`() {
        assertNull(WidgetCoverLoader.cached("missing", 384))
        assertNull(WidgetCoverLoader.cached("missing", 192))
    }

    @Test
    fun `widget size enum maps the cover pixel targets`() {
        assertEquals(3, WidgetSize.entries.size)
        assertEquals(384, WidgetSize.S2x2.coverPx)
        assertEquals(192, WidgetSize.S4x2.coverPx)
        assertEquals(384, WidgetSize.S4x4.coverPx)
    }

    @Test
    fun `widget type sp constants stay stable`() {
        assertEquals(17.0, WidgetType.TITLE_BODY_SP.toDouble(), 0.001)
        assertEquals(14.0, WidgetType.TITLE_SMALL_SP.toDouble(), 0.001)
        assertEquals(12.0, WidgetType.META_SP.toDouble(), 0.001)
    }
}
