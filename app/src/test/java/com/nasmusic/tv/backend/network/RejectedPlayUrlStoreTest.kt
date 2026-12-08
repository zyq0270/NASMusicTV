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

    @Test
    fun `别名绑定后替换产物共享原会话`(): Unit {
        val store = RejectedPlayUrlStore()
        // 原曲是脏文件名身份，替换后 title 变成干净歌名 ⇒ 逻辑键本会漂移（P1-3）
        val original = song("ntwk_baidu_1", title = "周杰伦-晴天", artist = "")
        val replaced = song("ntwk_meting_9", title = "晴天", artist = "周杰伦")
        assertTrue(store.logicalKey(original) != store.logicalKey(replaced))

        store.rejectUrl(original, original.streamUrl)
        store.incrementAutoAttempt(original)
        store.bindAlias(original, replaced)

        // 黑名单与自动次数跨替换产物保持同一会话
        assertTrue(store.rejectedUrls(replaced).contains(PlayUrlFingerprint.of(original.streamUrl)))
        assertEquals(1, store.autoAttempts(replaced))
        // 反向也共享：替换产物上再拒一条，原曲键同样看得到
        store.rejectUrl(replaced, "https://cdn.example.com/z.mp3?id=9")
        assertEquals(store.rejectedUrls(original), store.rejectedUrls(replaced))
        assertEquals(2, store.incrementAutoAttempt(replaced))
        assertEquals(2, store.autoAttempts(original))
    }

    @Test
    fun `别名绑定幂等且原会话不存在时为空操作`(): Unit {
        val store = RejectedPlayUrlStore()
        val a = song("ntwk_baidu_1", title = "周杰伦-晴天", artist = "")
        val b = song("ntwk_meting_9", title = "晴天", artist = "周杰伦")
        store.bindAlias(a, b)               // 原会话不存在 ⇒ 不建空会话
        assertTrue(store.rejectedUrls(b).isEmpty())
        store.rejectUrl(a, a.streamUrl)
        store.bindAlias(a, b)
        store.bindAlias(a, b)               // 幂等
        assertEquals(1, store.rejectedUrls(b).size)
        store.bindAlias(a, a)               // 同键为空操作
        assertEquals(1, store.rejectedUrls(a).size)
    }

    @Test
    fun `别名绑定合并已有独立会话且不绕过自动上限`(): Unit {
        val store = RejectedPlayUrlStore()
        val a = song("ntwk_baidu_1", title = "周杰伦-晴天", artist = "")
        val b = song("ntwk_meting_9", title = "晴天", artist = "周杰伦")
        store.incrementAutoAttempt(a)
        store.incrementAutoAttempt(b)
        store.incrementAutoAttempt(b)
        store.rejectUrl(b, "https://cdn.example.com/y.mp3?id=8")
        store.bindAlias(a, b)
        // 取较大者，避免绑定把已用次数清零
        assertEquals(2, store.autoAttempts(a))
        assertEquals(2, store.autoAttempts(b))
        assertTrue(store.rejectedUrls(a).contains(PlayUrlFingerprint.of("https://cdn.example.com/y.mp3?id=8")))
    }
}
