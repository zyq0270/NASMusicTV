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
 *
 * code-review 第二轮补充：null 语义读接口（miss 与「命中但 0 行」可区分）、
 * saveSongs / saveAlbums 的**替换**语义（不是并集）、空结果 no-op（不毁好缓存）。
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
        // 事务（withTransaction）需要数据库实例本身，不能只给 DAO
        cache = NasLibraryCache(ctx, db.nasLibraryDao(), db)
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

    // ---------- code-review 第二轮：null 语义读接口 + 替换语义 ----------

    @Test
    fun `fresh database returns null from OrNull reads`() = kotlinx.coroutines.runBlocking {
        assertNull(cache.cachedSongsOrNull(keyA))
        assertNull(cache.cachedAlbumsOrNull(keyA))
    }

    @Test
    fun `saveSongs replaces the whole song table instead of merging`() = kotlinx.coroutines.runBlocking {
        cache.saveSongs(keyA, listOf(song("a1", "A1"), song("a2", "A2"), song("a3", "A3")))
        assertEquals(3, cache.cachedSongsOrNull(keyA)!!.size)

        cache.saveSongs(keyB, listOf(song("b1", "B1")))

        // BLOCKER B2：替换语义 ⇒ 1 首，不是 3+1=4 首的并集
        val songsB = cache.cachedSongsOrNull(keyB)
        assertNotNull(songsB)
        assertEquals(1, songsB!!.size)
        assertEquals("b1", songsB[0].id)
        assertEquals(1, db.nasLibraryDao().songCount())
        // meta 已指向 B ⇒ 旧 key 的读必 miss
        assertNull(cache.cachedSongsOrNull(keyA))
    }

    @Test
    fun `saveSongs with empty list is a complete no-op`() = kotlinx.coroutines.runBlocking {
        cache.saveSongs(keyA, listOf(song("s1", "歌一"), song("s2", "歌二")))

        cache.saveSongs(keyA, emptyList())

        assertEquals(2, cache.cachedSongsOrNull(keyA)!!.size)
        assertEquals(2, cache.snapshot(keyA)!!.songCount)
    }

    @Test
    fun `saveAlbums with empty list keeps the previous albums`() = kotlinx.coroutines.runBlocking {
        cache.saveAlbums(keyA, (1..5).map { album("a$it", "专辑$it") })
        assertEquals(5, cache.cachedAlbumsOrNull(keyA)!!.size)

        // M5：瞬时空响应（HTTP / 解析失败返回 emptyList）不得毁掉好缓存
        cache.saveAlbums(keyA, emptyList())

        assertEquals(5, cache.cachedAlbumsOrNull(keyA)!!.size)
        assertEquals(5, db.nasLibraryDao().albumCount())
    }

    @Test
    fun `server key mismatch returns null from OrNull reads`() = kotlinx.coroutines.runBlocking {
        cache.saveSync(keyA, listOf(song("s1", "歌一")), listOf(album("a1", "专辑一")))

        assertNull(cache.cachedSongsOrNull(keyB))
        assertNull(cache.cachedAlbumsOrNull(keyB))
        // 原 key 仍命中
        assertEquals(1, cache.cachedSongsOrNull(keyA)!!.size)
        assertEquals(1, cache.cachedAlbumsOrNull(keyA)!!.size)
    }

    @Test
    fun `switching server drops rows left by the previous server`() = kotlinx.coroutines.runBlocking {
        cache.saveSync(keyA, listOf(song("s1", "歌一")), listOf(album("a1", "专辑一")))

        // 只重写了歌曲表（serverKey 变成 B）⇒ 旧服务器的专辑行不得被当成 B 的专辑返回
        cache.saveSongs(keyB, listOf(song("b1", "B1")))

        assertNull(cache.cachedAlbumsOrNull(keyB))
        assertEquals(0, db.nasLibraryDao().albumCount())
        assertEquals(1, cache.cachedSongsOrNull(keyB)!!.size)
    }
}
