package com.nasmusic.tv.lyrics

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [22])
class CurrentLyricsStoreTest {
    private val lrc = "[00:00.00]第一行\n[00:05.00]第二行\n[00:10.00]\n[00:15.00]第三行"

    @Before
    fun setUp() {
        CurrentLyricsStore.resetForTest()
    }

    @After
    fun tearDown() {
        CurrentLyricsStore.resetForTest()
    }

    @Test
    fun `lineFor returns null when no lyrics are stored`() {
        assertNull(CurrentLyricsStore.lineFor("song-1", 5_000L))
    }

    @Test
    fun `lineFor returns the active line for matching song and position`() {
        CurrentLyricsStore.update(LrcParser.parse(lrc, "song-1"))

        assertNull(CurrentLyricsStore.lineFor("song-1", -1L))
        assertEquals("第一行", CurrentLyricsStore.lineFor("song-1", 0L))
        assertEquals("第二行", CurrentLyricsStore.lineFor("song-1", 5_000L))
        assertEquals("第二行", CurrentLyricsStore.lineFor("song-1", 9_999L))
        assertEquals("第三行", CurrentLyricsStore.lineFor("song-1", 15_000L))
        assertEquals("第三行", CurrentLyricsStore.lineFor("song-1", 999_000L))
    }

    @Test
    fun `blank clearscreen line resolves to null`() {
        CurrentLyricsStore.update(LrcParser.parse(lrc, "song-1"))

        assertNull(CurrentLyricsStore.lineFor("song-1", 10_000L))
    }

    @Test
    fun `song id mismatch returns null`() {
        CurrentLyricsStore.update(LrcParser.parse(lrc, "song-1"))

        assertNull(CurrentLyricsStore.lineFor("song-2", 5_000L))
        assertNull(CurrentLyricsStore.lineFor(null, 5_000L))
    }

    @Test
    fun `updating with null clears stored lyrics`() {
        CurrentLyricsStore.update(LrcParser.parse(lrc, "song-1"))
        CurrentLyricsStore.update(null)

        assertNull(CurrentLyricsStore.lineFor("song-1", 5_000L))
    }
}
