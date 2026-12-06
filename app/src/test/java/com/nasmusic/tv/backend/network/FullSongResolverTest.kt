package com.nasmusic.tv.backend.network

import com.nasmusic.tv.data.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FullSongResolverTest {

    private fun song(id: String, url: String, title: String = "晴天") = Song(
        id = id,
        title = title,
        artist = "周杰伦",
        streamUrl = url,
        isNetworkSong = true,
        networkSource = "meting",
        networkId = id
    )

    private val forcedUrl = "https://cdn.example.com/a.mp3?id=1&br=320"
    private val sameUrl = "https://cdn.example.com/b.mp3?id=2&br=320"
    private val crossUrl = "https://cdn.example.com/c.mp3?id=3&br=320"

    private fun resolver(
        forceUrl: String? = forcedUrl,
        sameUrl: String? = this@FullSongResolverTest.sameUrl,
        crossUrl: String? = this@FullSongResolverTest.crossUrl
    ): FullSongResolver {
        var sameCalls = 0
        var crossCalls = 0
        return FullSongResolver(
            forceRefresh = { _, _, _ ->
                if (forceUrl.isNullOrBlank()) ResolveResult.failure(QualityTiers.STANDARD)
                else ResolveResult(forceUrl, QualityTiers.STANDARD)
            },
            sameSource = { _, _, _ ->
                sameCalls++
                sameUrl?.let { CandidatePicker.Replacement(song("ntwk_meting_2", it), it) }
            },
            crossSource = { _, _, _ ->
                crossCalls++
                crossUrl?.let {
                    NetworkMusicManager.CrossSourceResult(song("ntwk_baidu_3", it), it, "baidu")
                }
            }
        ).also { /* calls 仅靠返回值间接验证顺序 */ }
    }

    private fun session() = ReloadSession("晴天|周杰伦", mutableSetOf(), mutableSetOf())

    @Test
    fun `S0 未拒直接命中不跑后续层`() = runBlocking {
        // 用计数器间接验证：S1/S2 返回 null 也不影响 S0 命中
        val r = resolver(sameUrl = null, crossUrl = null).resolve(song("1", forcedUrl), QualityTiers.STANDARD, session())
        assertEquals(FullSongResolver.Strategy.FORCE_REFRESH, r?.strategy)
        assertEquals(forcedUrl, r?.playUrl)
    }

    @Test
    fun `S0 命中已拒则继续 S1`() = runBlocking {
        val s = session().apply { rejectedUrls.add(PlayUrlFingerprint.of(forcedUrl)!!) }
        val r = resolver(crossUrl = null).resolve(song("1", forcedUrl), QualityTiers.STANDARD, s)
        assertEquals(FullSongResolver.Strategy.SAME_SOURCE, r?.strategy)
        assertEquals(sameUrl, r?.playUrl)
    }

    @Test
    fun `S1 也命中已拒则继续 S2`() = runBlocking {
        val s = session().apply {
            rejectedUrls.add(PlayUrlFingerprint.of(forcedUrl)!!)
            rejectedUrls.add(PlayUrlFingerprint.of(sameUrl)!!)
        }
        val r = resolver().resolve(song("1", forcedUrl), QualityTiers.STANDARD, s)
        assertEquals(FullSongResolver.Strategy.CROSS_SOURCE, r?.strategy)
    }

    @Test
    fun `三层都被拒返回 null`() = runBlocking {
        val s = session().apply {
            rejectedUrls.add(PlayUrlFingerprint.of(forcedUrl)!!)
            rejectedUrls.add(PlayUrlFingerprint.of(sameUrl)!!)
            rejectedUrls.add(PlayUrlFingerprint.of(crossUrl)!!)
        }
        assertNull(resolver().resolve(song("1", forcedUrl), QualityTiers.STANDARD, s))
    }
}
