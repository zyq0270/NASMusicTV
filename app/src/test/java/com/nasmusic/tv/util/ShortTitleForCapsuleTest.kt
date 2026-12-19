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
    fun `按字素簇截断 不把 emoji 截半`() {
        // 2 汉字 + 1 个 emoji（占 2 个 char）+ 4 字 ⇒ 共 7 个字素簇
        val mixed = "晴天" + "\uD83C\uDFB5" + "难舍难分"
        val out = shortTitleForCapsule(mixed)
        assertEquals("晴天\uD83C\uDFB5难舍难…", out) // 前 6 个字素簇: 晴 天 🎵 难 舍 难
        assertEquals(7 + 1, out.length) // 6 个字素簇（其中 emoji 占 2 char）+ 省略号
    }

    @Test
    fun `ZWJ 组合 emoji 与国旗按单个字素簇计数 不切裂`() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66" // 👨‍👩‍👧‍👦
        assertEquals("$family…", shortTitleForCapsule("${family}abcdef", maxChars = 1))
        val flag = "\uD83C\uDDE8\uD83C\uDDF3" // 🇨🇳
        assertEquals("$flag$flag…", shortTitleForCapsule("$flag$flag$flag", maxChars = 2))
    }

    @Test
    fun `组合音标不被拆开`() {
        val eAcute = "e\u0301" // é（e + combining acute）
        assertEquals("${eAcute}${eAcute}…", shortTitleForCapsule("${eAcute}${eAcute}xyz", maxChars = 2))
    }

    @Test
    fun `自定义 maxChars`() {
        assertEquals("难舍难…", shortTitleForCapsule("难舍难分分手", maxChars = 3))
    }

    @Test
    fun `maxChars 非正数返回空串 不静默绕过上限`() {
        assertEquals("", shortTitleForCapsule("难舍难分", maxChars = 0))
        assertEquals("", shortTitleForCapsule("难舍难分", maxChars = -1))
    }
}
