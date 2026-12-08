package com.nasmusic.tv.backend.nas.cache

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nasmusic.tv.data.model.Album
import com.nasmusic.tv.data.model.Song
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * v2.39.44：NAS 曲库缓存契约（Room 内存库）。
 *
 * 覆盖：serverKey 校验（换服务器即作废）、clearAll、增量写（REPLACE 语义）、
 * 字段映射往返、meta 计数部分更新。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NasLibraryCacheTest {

    private lateinit var cache: NasLibraryCache
    private lateinit var db: NasLibraryCacheDatabase

    private val keyA = "jellyfin|http://nas-a"
    private val keyB = "jellyfin|http://nas-b"

    private fun song(id: String, title: String) = Song(
        id = id,
        title = title,
        artist = "歌手",
        artistId = "artist-1",
        album = "专辑",
        albumId = "album-1",
        coverUrl = "http://cdn/cover.jpg",
        durationMs = 123_000,
        trackNumber = 3,
        year = 1999,
        genre = "流行",
    )

    private fun album(id: String, name: String) = Album(
        id = id,
        name = name,
        artist = "歌手",
        coverUrl = "http://cdn/album.jpg",
        year = 1998,
        songCount = 12,
        durationMs = 3_600_000,
    )

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, NasLibraryCacheDatabase::class.java).build()
        cache = NasLibraryCache(ctx, db.nasLibraryDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `saveSync then cached reads roundtrip fields`() = kotlinx.coroutines.runBlocking {
        cache.saveSync(keyA, listOf(song("s1", "歌一")), listOf(album("a1", "专辑一")))

        val songs = cache.cachedSongs(keyA)
        assertEquals(1, songs.size)
        assertEquals("s1", songs[0].id)
        assertEquals("歌一", songs[0].title)
        assertEquals("歌手", songs[0].artist)
        assertEquals("artist-1", songs[0].artistId)
        assertEquals("专辑", songs[0].album)
        assertEquals("album-1", songs[0].albumId)
        assertEquals("http://cdn/cover.jpg", songs[0].coverUrl)
        assertEquals(123_000, songs[0].durationMs)
        assertEquals(3, songs[0].trackNumber)
        assertEquals(1999, songs[0].year)
        assertEquals("流行", songs[0].genre)

        val albums = cache.cachedAlbums(keyA)
        assertEquals(1, albums.size)
        assertEquals("a1", albums[0].id)
        assertEquals("专辑一", albums[0].name)
        assertEquals(12, albums[0].songCount)

        val snap = cache.snapshot(keyA)
        assertNotNull(snap)
        assertEquals(1, snap!!.songCount)
        assertEquals(1, snap.albumCount)
        assertTrue(snap.syncedAt > 0)
    }

    @Test
    fun `different server key invalidates cache`() = kotlinx.coroutines.runBlocking {
        cache.saveSync(keyA, listOf(song("s1", "歌一")), listOf(album("a1", "专辑一")))

        assertTrue(cache.cachedSongs(keyB).isEmpty())
        assertTrue(cache.cachedAlbums(keyB).isEmpty())
        assertNull(cache.snapshot(keyB))
        // 原 key 仍有效（清空的是「读」，不是表——本测试只验证 serverKey 隔离）
        assertEquals(1, cache.cachedSongs(keyA).size)
    }

    @Test
    fun `no meta means empty reads`() = kotlinx.coroutines.runBlocking {
        assertTrue(cache.cachedSongs(keyA).isEmpty())
        assertTrue(cache.cachedAlbums(keyA).isEmpty())
        assertNull(cache.snapshot(keyA))
    }

    @Test
    fun `clearAll wipes everything`() = kotlinx.coroutines.runBlocking {
        cache.saveSync(keyA, listOf(song("s1", "歌一")), listOf(album("a1", "专辑一")))
        cache.clearAll()

        assertTrue(cache.cachedSongs(keyA).isEmpty())
        assertTrue(cache.cachedAlbums(keyA).isEmpty())
        assertNull(cache.snapshot(keyA))
    }

    @Test
    fun `appendSongs replaces same id and adds new`() = kotlinx.coroutines.runBlocking {
        cache.saveSync(keyA, listOf(song("s1", "旧标题")), emptyList())
        cache.appendSongs(listOf(song("s1", "新标题"), song("s2", "歌二")))

        val songs = cache.cachedSongs(keyA)
        assertEquals(2, songs.size)
        val s1 = songs.first { it.id == "s1" }
        assertEquals("新标题", s1.title)  // REPLACE：同 id 覆盖
        assertTrue(songs.any { it.id == "s2" && it.title == "歌二" })
    }

    @Test
    fun `saveSongs preserves album count and saveAlbums preserves song count`() = kotlinx.coroutines.runBlocking {
        cache.saveSync(keyA, listOf(song("s1", "歌一")), listOf(album("a1", "专辑一")))
        cache.saveSongs(keyA, listOf(song("s1", "歌一"), song("s2", "歌二")))
        assertEquals(2, cache.snapshot(keyA)!!.songCount)
        assertEquals(1, cache.snapshot(keyA)!!.albumCount)

        cache.saveAlbums(keyA, listOf(album("a1", "专辑一"), album("a2", "专辑二")))
        assertEquals(2, cache.snapshot(keyA)!!.songCount)
        assertEquals(2, cache.snapshot(keyA)!!.albumCount)
    }

    @Test
    fun `empty lists do not create meta`() = kotlinx.coroutines.runBlocking {
        cache.saveSync(keyA, emptyList(), emptyList())
        // 空表 + 无 meta ⇒ 读路径仍返回空（snapshot 为 null 而不是 0/0）
        assertNull(cache.snapshot(keyA))
        assertTrue(cache.cachedSongs(keyA).isEmpty())
    }
}
