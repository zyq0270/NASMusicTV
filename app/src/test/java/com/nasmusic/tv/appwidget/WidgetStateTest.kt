package com.nasmusic.tv.appwidget

import com.nasmusic.tv.data.model.PlayMode
import com.nasmusic.tv.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetStateTest {
    @Test
    fun `cold start snapshot has placeholders and disables song actions`() {
        val snapshot = WidgetState.snapshot(null, false, false, PlayMode.SEQUENTIAL, false)

        assertNull(snapshot.title)
        assertNull(snapshot.subtitle)
        assertFalse(snapshot.hasQueue)
        assertFalse(snapshot.isPlaying)
        assertFalse(snapshot.isFavorite)
    }

    @Test
    fun `long metadata stays intact for RemoteViews to ellipsize`() {
        val title = "很长的歌曲标题".repeat(40)
        val song = Song(id = "1", title = title, artist = "艺术家", album = "专辑")

        val snapshot = WidgetState.snapshot(song, true, true, PlayMode.REPEAT_ONE, true)

        assertEquals(title, snapshot.title)
        assertEquals("艺术家 · 专辑", snapshot.subtitle)
        assertTrue(snapshot.hasQueue)
        assertTrue(snapshot.isPlaying)
        assertTrue(snapshot.isFavorite)
    }

    @Test
    fun `blank artist and album produce null subtitle for Elvis fallback`() {
        val song = Song(id = "1", title = "Song", artist = "", album = "   ")

        val snapshot = WidgetState.snapshot(song, false, false, PlayMode.SEQUENTIAL, true)

        assertEquals("Song", snapshot.title)
        assertNull(snapshot.subtitle)
    }

    @Test
    fun `only nonblank metadata appears in subtitle`() {
        val song = Song(id = "1", title = "Song", artist = "Artist", album = "  ")

        val snapshot = WidgetState.snapshot(song, true, false, PlayMode.SEQUENTIAL, true)

        assertEquals("Artist", snapshot.subtitle)
    }

    @Test
    fun `playing and favorite combinations remain independent`() {
        val song = Song(id = "1", title = "Song", artist = "Artist")
        for (playing in listOf(false, true)) {
            for (favorite in listOf(false, true)) {
                val snapshot = WidgetState.snapshot(song, playing, favorite, PlayMode.SHUFFLE, true)
                assertEquals(playing, snapshot.isPlaying)
                assertEquals(favorite, snapshot.isFavorite)
                assertEquals(PlayMode.SHUFFLE, snapshot.playMode)
            }
        }
    }

    // ---- 以下为 v2.40.x 小组件新增字段的纯函数用例（附录 E.2 / E.9） ----

    @Test
    fun `progressPermille handles zero duration and out of range positions`() {
        assertEquals(0, WidgetState.progressPermille(0L, 0L))
        assertEquals(0, WidgetState.progressPermille(5000L, 0L))
        assertEquals(0, WidgetState.progressPermille(0L, 10000L))
        assertEquals(500, WidgetState.progressPermille(5000L, 10000L))
        assertEquals(1000, WidgetState.progressPermille(10000L, 10000L))
        assertEquals(1000, WidgetState.progressPermille(20000L, 10000L))
        assertEquals(0, WidgetState.progressPermille(-5L, 10000L))
    }

    @Test
    fun `nextTitle returns null for empty and single song queues`() {
        assertNull(WidgetState.nextTitle(emptyList(), 0))
        assertNull(WidgetState.nextTitle(listOf(song("a")), 0))
        assertNull(WidgetState.nextTitle(listOf(song("a")), 5))
    }

    @Test
    fun `nextTitle wraps around after the last index`() {
        val queue = listOf(song("a"), song("b"), song("c"))

        assertEquals("song-b", WidgetState.nextTitle(queue, 0))
        assertEquals("song-c", WidgetState.nextTitle(queue, 1))
        assertEquals("song-a", WidgetState.nextTitle(queue, 2))
    }

    @Test
    fun `nextTitle tolerates a negative index without crashing`() {
        val queue = listOf(song("a"), song("b"))

        val title = WidgetState.nextTitle(queue, -1)

        assertNotNull(title)
        assertEquals(queue[(((-1) + 1) % queue.size + queue.size) % queue.size].title, title)
    }

    @Test
    fun `modeIconKey maps every play mode to the same icon as now playing`() {
        assertEquals("repeat", WidgetState.modeIconKey(PlayMode.SEQUENTIAL))
        assertEquals("repeat", WidgetState.modeIconKey(PlayMode.REPEAT_ALL))
        assertEquals("repeat_one", WidgetState.modeIconKey(PlayMode.REPEAT_ONE))
        assertEquals("shuffle", WidgetState.modeIconKey(PlayMode.SHUFFLE))
    }

    @Test
    fun `formatTime formats minutes and zero pads seconds`() {
        assertEquals("0:00", WidgetState.formatTime(0L))
        assertEquals("0:59", WidgetState.formatTime(59_000L))
        assertEquals("1:00", WidgetState.formatTime(60_000L))
        assertEquals("1:01", WidgetState.formatTime(61_500L))
        assertEquals("60:00", WidgetState.formatTime(3_600_000L))
        assertEquals("0:00", WidgetState.formatTime(-1L))
    }

    @Test
    fun `isIdle is true for missing title and blank title`() {
        assertTrue(WidgetState.snapshot(null, false, false, PlayMode.SEQUENTIAL, false).isIdle)
        assertTrue(
            WidgetState.snapshot(song("1", title = ""), false, false, PlayMode.SEQUENTIAL, false).isIdle
        )
        assertTrue(
            WidgetState.snapshot(song("1", title = "   "), false, false, PlayMode.SEQUENTIAL, false).isIdle
        )
        assertFalse(
            WidgetState.snapshot(Song(id = "1", title = "Song"), false, false, PlayMode.SEQUENTIAL, false).isIdle
        )
    }

    @Test
    fun `new snapshot fields default to safe values`() {
        val snapshot = WidgetState.snapshot(song("1"), false, false, PlayMode.SEQUENTIAL, false)

        assertEquals(0L, snapshot.positionMs)
        assertEquals(0L, snapshot.durationMs)
        assertFalse(snapshot.isLoading)
        assertFalse(snapshot.hasError)
        assertNull(snapshot.nextTitle)
        assertFalse(snapshot.sleepTimerActive)
        assertNull(snapshot.coverKey)
        assertNull(snapshot.lyricLine)
    }

    @Test
    fun `new snapshot fields round trip independently`() {
        val snapshot = WidgetState.snapshot(
            song("1"),
            isPlaying = true,
            isFavorite = false,
            playMode = PlayMode.REPEAT_ALL,
            hasQueue = true,
            positionMs = 12_345L,
            durationMs = 180_000L,
            isLoading = true,
            hasError = true,
            nextTitle = "下一首歌",
            sleepTimerActive = true,
            coverKey = "1|http://cover",
            lyricLine = "当前歌词",
        )

        assertEquals("song-1", snapshot.title)
        assertEquals(12_345L, snapshot.positionMs)
        assertEquals(180_000L, snapshot.durationMs)
        assertTrue(snapshot.isLoading)
        assertTrue(snapshot.hasError)
        assertEquals("下一首歌", snapshot.nextTitle)
        assertTrue(snapshot.sleepTimerActive)
        assertEquals("1|http://cover", snapshot.coverKey)
        assertEquals("当前歌词", snapshot.lyricLine)
        assertEquals(PlayMode.REPEAT_ALL, snapshot.playMode)
        assertTrue(snapshot.hasQueue)
    }

    @Test
    fun `coverKey combines song id and cover url`() {
        assertEquals("a|http://x", WidgetState.coverKey(Song(id = "a", title = "t", coverUrl = "http://x")))
        assertEquals("a|", WidgetState.coverKey(Song(id = "a", title = "t")))
        assertNotEquals(
            WidgetState.coverKey(Song(id = "a", title = "t", coverUrl = "http://x")),
            WidgetState.coverKey(Song(id = "a", title = "t", coverUrl = "http://y")),
        )
    }

    private fun song(id: String, title: String = "song-$id") = Song(id = id, title = title)
}
