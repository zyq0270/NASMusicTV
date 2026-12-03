package com.nasmusic.tv.backend.karaoke

import com.nasmusic.tv.backend.network.DeezerBackdropService
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.util.ArtistSplitter
import org.junit.Assert.assertEquals
import org.junit.Test

class KaraokeBackdropResolverTest {

    private fun resolver() = KaraokeBackdropResolver(
        backendProvider = { null },
        artistsProvider = { emptyList() },
        allSongsProvider = { emptyList() },
        neteaseProvider = { null },
        networkArtistFinder = { _: String -> null },
        networkArtistSongs = { _: String -> null },
        deezer = DeezerBackdropService(),
    )

    @Test
    fun `split skips compilation names and dedupes artists`() {
        assertEquals(
            listOf("周杰伦", "杨瑞代"),
            resolver().names("周杰伦 feat. 杨瑞代 & 群星")
        )
        assertEquals(
            listOf("Adele"),
            resolver().names("Adele & Various Artists")
        )
    }

    @Test
    fun `local index indexes every credited artist and dedupes covers`() {
        val songs = listOf(
            Song(id = "1", title = "t1", artist = "周杰伦 feat. 杨瑞代", album = "A", coverUrl = "u1"),
            Song(id = "2", title = "t2", artist = "杨瑞代", album = "B", coverUrl = "u2"),
            Song(id = "3", title = "t3", artist = "周杰伦", album = "A", coverUrl = "u1"),
            Song(id = "4", title = "t4", artist = "周杰伦", album = "C", coverUrl = "u3"),
            Song(id = "5", title = "t5", artist = "群星", album = "D", coverUrl = "u4"),
            Song(id = "6", title = "t6", artist = "周杰伦", album = "E"),
        )
        val index = resolver().buildLocalIndex(songs)
        val keyJay = ArtistSplitter.normalizeKey("周杰伦")
        val keyYang = ArtistSplitter.normalizeKey("杨瑞代")

        assertEquals(listOf("u1", "u3"), index[keyJay].orEmpty().map { it.first })
        assertEquals(listOf("u1", "u2"), index[keyYang].orEmpty().map { it.first })
        assertEquals(null, index[ArtistSplitter.normalizeKey("群星")])
    }
}
