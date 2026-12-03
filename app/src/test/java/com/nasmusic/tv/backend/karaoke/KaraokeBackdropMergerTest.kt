package com.nasmusic.tv.backend.karaoke

import org.junit.Assert.assertEquals
import org.junit.Test

class KaraokeBackdropMergerTest {

    private fun item(url: String, key: String = "") = KaraokeBackdrop(
        url = url, source = BackdropSource.SONG_COVER, artistKey = key
    )

    @Test
    fun `round robin interleaves artists instead of clustering first artist`() {
        val byArtist = linkedMapOf(
            "a" to listOf(item("a1", "a"), item("a2", "a")),
            "b" to listOf(item("b1", "b"), item("b2", "b")),
            "c" to listOf(item("c1", "c")),
        )
        val result = KaraokeBackdropMerger.merge(listOf(item("song")), byArtist)
        assertEquals(
            listOf("song", "a1", "b1", "c1", "a2", "b2"),
            result.map { it.url }
        )
    }

    @Test
    fun `song cover stays first and caps at two`() {
        val byArtist = linkedMapOf("a" to listOf(item("a1", "a")))
        val result = KaraokeBackdropMerger.merge(listOf(item("s1"), item("s2"), item("s3")), byArtist)
        assertEquals(listOf("s1", "s2", "a1"), result.map { it.url })
    }

    @Test
    fun `per artist and total caps are honored`() {
        val byArtist = linkedMapOf(
            "a" to (1..8).map { item("a$it", "a") },
            "b" to (1..8).map { item("b$it", "b") },
        )
        val result = KaraokeBackdropMerger.merge(listOf(item("song")), byArtist, maxPerArtist = 3, totalMax = 5)
        assertEquals(listOf("song", "a1", "b1", "a2", "b2"), result.map { it.url })
    }

    @Test
    fun `same image with different query string is deduped`() {
        val byArtist = linkedMapOf(
            "a" to listOf(item("https://cdn/x.jpg?tag=111"), item("https://cdn/x.jpg?tag=222")),
            "b" to listOf(item("https://cdn/y.jpg")),
        )
        val result = KaraokeBackdropMerger.merge(emptyList(), byArtist)
        assertEquals(listOf("https://cdn/x.jpg?tag=111", "https://cdn/y.jpg"), result.map { it.url })
    }

    @Test
    fun `empty input returns empty list`() {
        assertEquals(emptyList<KaraokeBackdrop>(), KaraokeBackdropMerger.merge(emptyList(), linkedMapOf()))
    }
}
