package com.nasmusic.tv.util

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 顶栏播放胶囊歌曲名总长限制单测（2026-12-19 用户反馈）。
 */
class ShortTitleForCapsuleTest {

    @Test
    fun `不超过上限的标题原样返回不加省略号`() {
        assertEquals("难舍难分", shortTitleForCapsule("难舍难分"))
        assertEquals("说好的幸福呢", shortTitleForCapsule("说好的幸福呢")) // 6 字 = 刚好上限
    }

    @Test
    fun `超过上限只保留前 6 个字符加省略号`() {
        assertEquals("说好的幸福呢…", shortTitleForCapsule("说好的幸福呢-周杰伦"))
        assertEquals("晴天周杰伦的…", shortTitleForCapsule("晴天周杰伦的曲子"))
    }

    @Test
    fun `空串原样返回`() {
        assertEquals("", shortTitleForCapsule(""))
    }

    @Test
    fun `按 code point 截断 不把 emoji 截半`() {
        // 2 汉字 + 1 个 emoji（占 2 个 char）= 3 个 code point，再接 4 字 ⇒ 共 7 个 code point
        val mixed = "晴天" + "\uD83C\uDFB5" + "难舍难分"
        val out = shortTitleForCapsule(mixed)
        assertEquals("晴天\uD83C\uDFB5难舍难…", out) // 前 6 个 code point: 晴 天 🎵 难 舍 难
        assertEquals(7 + 1, out.length) // 6 个 code point（其中 emoji 占 2 char）+ 省略号
    }

    @Test
    fun `自定义 maxChars`() {
        assertEquals("难舍难…", shortTitleForCapsule("难舍难分分手", maxChars = 3))
    }
}