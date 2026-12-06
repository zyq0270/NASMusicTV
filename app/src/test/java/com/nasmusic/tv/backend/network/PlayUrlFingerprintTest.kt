package com.nasmusic.tv.backend.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayUrlFingerprintTest {

    @Test
    fun `易变参数不同算同一指纹`() {
        val a = PlayUrlFingerprint.of("https://cdn.example.com/music/a.mp3?id=42&br=320&t=100")
        val b = PlayUrlFingerprint.of("https://CDN.EXAMPLE.COM/music/a.mp3?br=320&id=42&t=999&sign=abc")
        assertEquals(a, b)
    }

    @Test
    fun `未知稳定参数不同算不同指纹`() {
        val a = PlayUrlFingerprint.of("https://cdn.example.com/music/a.mp3?id=42&objectKey=aaa")
        val b = PlayUrlFingerprint.of("https://cdn.example.com/music/a.mp3?id=42&objectKey=bbb")
        assertNotEquals(a, b)
    }

    @Test
    fun `档位不同算不同指纹`() {
        val a = PlayUrlFingerprint.of("https://cdn.example.com/music/a.mp3?id=42&br=320")
        val b = PlayUrlFingerprint.of("https://cdn.example.com/music/a.mp3?id=42&br=128")
        assertNotEquals(a, b)
    }

    @Test
    fun `非法 URL 返回 null 且不参与去重`() {
        assertNull(PlayUrlFingerprint.of("not a url"))
        assertEquals(false, PlayUrlFingerprint.isRejected("not a url", setOf("x")))
    }
}
