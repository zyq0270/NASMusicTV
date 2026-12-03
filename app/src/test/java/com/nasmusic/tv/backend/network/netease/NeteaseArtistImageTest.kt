package com.nasmusic.tv.backend.network.netease

import org.junit.Assert.assertEquals
import org.junit.Test

class NeteaseArtistImageTest {

    private val api = NeteaseOpenApi(baseUrlProvider = { "https://music.163.com" })

    @Test
    fun `parse img1v1Url and upgrade to https`() {
        val body = """{"result":{"artists":[{"id":6452,"name":"周杰伦","img1v1Url":"http://p1.music.126.net/abc.jpg"}]}}"""
        assertEquals("https://p1.music.126.net/abc.jpg", api.parseFirstArtistImageUrl(body))
    }

    @Test
    fun `missing or null image returns null`() {
        assertEquals(null, api.parseFirstArtistImageUrl("""{"result":{"artists":[{"id":1,"img1v1Url":null}]}}"""))
        assertEquals(null, api.parseFirstArtistImageUrl("""{"result":{"artists":[]}}"""))
        assertEquals(null, api.parseFirstArtistImageUrl("not json"))
    }
}
