package com.nasmusic.tv.backend.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 短曲重解析候选判据：同源 / 多源的「同名同歌手」与扩展层的收窄规则。 */
class ExtendedCandidateMatcherTest {

    @Test
    fun `歌手未标注的同名曲算扩展层可用`() {
        for (artist in listOf("", " ", "-", "—", "未知", "Unknown", "佚名")) {
            assertTrue("artist='$artist'", ExtendedCandidateMatcher.isAcceptable("最远的你是我最近的爱", artist, "最远的你是我最近的爱", "周艺生"))
        }
    }

    @Test
    fun `原歌手的现场版等版本变体算扩展层可用`() {
        assertTrue(ExtendedCandidateMatcher.isAcceptable("晴天 live", "周杰伦", "晴天", "周杰伦"))
        assertTrue(ExtendedCandidateMatcher.isAcceptable("晴天（现场版）", "周杰伦", "晴天", "周杰伦"))
        assertTrue(ExtendedCandidateMatcher.isAcceptable("晴天完整版", "周杰伦", "晴天", "周杰伦"))
    }

    @Test
    fun `另一位具名歌手的同名翻唱不收`() {
        assertFalse(ExtendedCandidateMatcher.isAcceptable("晴天", "林俊杰", "晴天", "周杰伦"))
        assertFalse(ExtendedCandidateMatcher.isAcceptable("晴天 live", "林俊杰", "晴天", "周杰伦"))
    }

    @Test
    fun `无关歌名与普通续写不收`() {
        assertFalse(ExtendedCandidateMatcher.isAcceptable("告白气球", "", "告白", "周杰伦"))
        assertFalse(ExtendedCandidateMatcher.isAcceptable("安静", "", "晴天", "周杰伦"))
    }

    @Test
    fun `同源与多源只认歌名全等_live等版本变体不算同名`() {
        assertTrue(ExtendedCandidateMatcher.isExactTitle("晴天 Live", "晴天 live"))
        assertFalse(ExtendedCandidateMatcher.isExactTitle("晴天 live", "晴天"))
        assertFalse(ExtendedCandidateMatcher.isExactTitle("晴天MV", "晴天"))
        assertFalse(ExtendedCandidateMatcher.isExactTitle("晴天2", "晴天"))
        assertFalse(ExtendedCandidateMatcher.isExactTitle("", "晴天"))
    }

    @Test
    fun `并列歌手算原歌手_歌手未标注不算`() {
        assertTrue(ExtendedCandidateMatcher.isSameArtist("周杰伦/费玉清", "周杰伦"))
        assertTrue(ExtendedCandidateMatcher.isSameArtist("周杰伦", "周杰伦、费玉清"))
        assertFalse(ExtendedCandidateMatcher.isSameArtist("林俊杰", "周杰伦"))
        assertFalse(ExtendedCandidateMatcher.isSameArtist("-", "周杰伦"))
        assertFalse(ExtendedCandidateMatcher.isSameArtist("", "周杰伦"))
    }
}
