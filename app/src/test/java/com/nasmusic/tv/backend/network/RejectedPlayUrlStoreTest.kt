package com.nasmusic.tv.backend.network

import com.nasmusic.tv.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RejectedPlayUrlStoreTest {

    private fun song(id: String, title: String = "晴天", artist: String = "周杰伦") = Song(
        id = id,
        title = title,
        artist = artist,
        streamUrl = "https://cdn.example.com/$id.mp3?t=1",
        isNetworkSong = true,
        networkSource = "meting",
        networkId = id
    )

    @Test
    fun `替换产物 id 变化但逻辑键不变`(): Unit {
        val store = RejectedPlayUrlStore()
        val original = song("ntwk_meting_1")
        val replaced = song("ntwk_baidu_99", title = "晴天（Live）")
        // 逻辑键按归一化 title|artist；标题带拉丁后缀仍映射同一段归一化值
        assertEquals(store.logicalKey(original), store.logicalKey(song("ntwk_baidu_2")))
        store.rejectUrl(original, original.streamUrl)
        assertTrue(store.rejectedUrls(song("ntwk_baidu_2")).contains(PlayUrlFingerprint.of(original.streamUrl)))
        assertTrue(store.rejectedUrls(song("other", title = "告白气球", artist = "林俊杰")).isEmpty())
    }

    @Test
    fun `自动次数按逻辑歌曲累计且可查询`(): Unit {
        val store = RejectedPlayUrlStore()
        val s = song("ntwk_meting_1")
        assertEquals(0, store.autoAttempts(s))
        assertEquals(1, store.incrementAutoAttempt(s))
        assertEquals(2, store.incrementAutoAttempt(song("ntwk_baidu_2")))
    }

    @Test
    fun `非法 URL 不入集合`(): Unit {
        val store = RejectedPlayUrlStore()
        store.rejectUrl(song("x"), "not a url")
        assertTrue(store.rejectedUrls(song("x")).isEmpty())
    }
}
