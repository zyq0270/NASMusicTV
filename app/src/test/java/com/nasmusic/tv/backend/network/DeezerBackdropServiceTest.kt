package com.nasmusic.tv.backend.network

import org.junit.Assert.assertEquals
import org.junit.Test

class DeezerBackdropServiceTest {

    private val service = DeezerBackdropService()

    @Test
    fun `parse first artist id`() {
        val body = """{"data":[{"id":27,"name":"Daft Punk"},{"id":28,"name":"Other"}]}"""
        assertEquals("27", service.parseFirstArtistId(body))
        assertEquals(null, service.parseFirstArtistId("""{"data":[]}"""))
        assertEquals(null, service.parseFirstArtistId("not json"))
    }

    @Test
    fun `prefer largest artist picture`() {
        val body = """{"id":27,"picture_medium":"m.jpg","picture_big":"b.jpg","picture_xl":"xl.jpg"}"""
        assertEquals("xl.jpg", service.parseArtistImage(body))
        assertEquals(null, service.parseArtistImage("""{"id":27,"picture_xl":null}"""))
    }

    @Test
    fun `collect distinct album covers with size fallback`() {
        val body = """{"data":[{"cover_xl":"a.jpg"},{"cover_big":"b.jpg"},{"cover_xl":"a.jpg"}]}"""
        assertEquals(listOf("a.jpg", "b.jpg"), service.parseAlbumCovers(body))
        assertEquals(emptyList<String>(), service.parseAlbumCovers("""{"data":null}"""))
    }
}
