package com.nasmusic.tv.backend.network

import com.nasmusic.tv.data.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FullSongResolverTest {

    private fun song(id: String, url: String, title: String = "晴天", artist: String = "周杰伦") = Song(
        id = id,
        title = title,
        artist = artist,
        streamUrl = url,
        isNetworkSong = true,
        networkSource = "meting",
        networkId = id
    )

    private val forcedUrl = "https://cdn.example.com/a.mp3?id=1&br=320"
    private val sameUrl = "https://cdn.example.com/b.mp3?id=2&br=320"
    private val crossUrl = "https://cdn.example.com/c.mp3?id=3&br=320"

    private fun hit(id: String, url: String, source: String, title: String = "晴天", artist: String = "周杰伦") =
        NetworkMusicManager.CrossSourceResult(song(id, url, title, artist), url, source)

    /** 记录每层收到的开关值与调用次数。 */
    private class Trace {
        var sameCalls = 0
        var crossCalls = 0
        val sameFlags = mutableListOf<Boolean>()
        val crossFlags = mutableListOf<Boolean>()
    }

    private fun resolver(
        trace: Trace = Trace(),
        forceUrl: String? = forcedUrl,
        sameUrl: String? = this@FullSongResolverTest.sameUrl,
        crossUrl: String? = this@FullSongResolverTest.crossUrl,
        sameHit: (Boolean) -> NetworkMusicManager.CrossSourceResult? = {
            sameUrl?.let { hit("ntwk_meting_2", it, "meting") }
        }
    ): FullSongResolver = FullSongResolver(
        forceRefresh = { _, _, _ ->
            if (forceUrl.isNullOrBlank()) ResolveResult.failure(QualityTiers.STANDARD)
            else ResolveResult(forceUrl, QualityTiers.STANDARD)
        },
        sameSource = { _, _, _, extended, _ ->
            trace.sameCalls++
            trace.sameFlags += extended
            sameHit(extended)
        },
        crossSource = { _, _, _, extended, _ ->
            trace.crossCalls++
            trace.crossFlags += extended
            crossUrl?.let { hit("ntwk_baidu_3", it, "baidu") }
        }
    )

    private fun session() = ReloadSession("晴天|周杰伦", mutableSetOf(), mutableSetOf())

    private fun allRejected() = session().apply {
        rejectedUrls.add(PlayUrlFingerprint.of(forcedUrl)!!)
        rejectedUrls.add(PlayUrlFingerprint.of(sameUrl)!!)
        rejectedUrls.add(PlayUrlFingerprint.of(crossUrl)!!)
    }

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
        // 只拒原曲强刷与同源两条链接，多源链接未拒
        val r = resolver().resolve(
            song("1", forcedUrl), QualityTiers.STANDARD,
            session().apply {
                rejectedUrls.add(PlayUrlFingerprint.of(forcedUrl)!!)
                rejectedUrls.add(PlayUrlFingerprint.of(sameUrl)!!)
            }
        )
        assertEquals(FullSongResolver.Strategy.CROSS_SOURCE, r?.strategy)
    }

    @Test
    fun `三层都被拒返回 null`() = runBlocking {
        assertNull(resolver().resolve(song("1", forcedUrl), QualityTiers.STANDARD, allRejected()))
    }

    @Test
    fun `同源优先_同源命中就不走多源`() = runBlocking {
        val trace = Trace()
        val s = session().apply { rejectedUrls.add(PlayUrlFingerprint.of(forcedUrl)!!) }
        resolver(trace).resolve(song("1", forcedUrl), QualityTiers.STANDARD, s, extendedEnabled = true)
        assertEquals(1, trace.sameCalls)
        assertEquals(0, trace.crossCalls)
    }

    @Test
    fun `开关值原样透传给同源与多源两层`() = runBlocking {
        val trace = Trace()
        val r = resolver(trace)
        r.resolve(song("1", forcedUrl), QualityTiers.STANDARD, allRejected(), extendedEnabled = false)
        r.resolve(song("1", forcedUrl), QualityTiers.STANDARD, allRejected(), extendedEnabled = true)
        assertEquals(listOf(false, true), trace.sameFlags)
        assertEquals(listOf(false, true), trace.crossFlags)
        Unit
    }

    @Test
    fun `命中的是 live 版或歌手未标注的同名曲时标为扩展范围`() = runBlocking {
        val s = session().apply { rejectedUrls.add(PlayUrlFingerprint.of(forcedUrl)!!) }
        val live = resolver(sameHit = { hit("ntwk_meting_live", sameUrl, "meting", title = "晴天 Live") })
            .resolve(song("1", forcedUrl), QualityTiers.STANDARD, s, extendedEnabled = true)
        assertEquals(FullSongResolver.Strategy.EXTENDED, live?.strategy)

        val unnamed = resolver(sameHit = { hit("ntwk_meting_x", sameUrl, "meting", artist = "-") })
            .resolve(song("1", forcedUrl), QualityTiers.STANDARD, s, extendedEnabled = true)
        assertEquals(FullSongResolver.Strategy.EXTENDED, unnamed?.strategy)

        val exact = resolver().resolve(song("1", forcedUrl), QualityTiers.STANDARD, s)
        assertEquals(FullSongResolver.Strategy.SAME_SOURCE, exact?.strategy)
    }

    @Test
    fun `S0 命中时不会走同源与多源`() = runBlocking {
        val trace = Trace()
        val r = resolver(trace).resolve(song("1", forcedUrl), QualityTiers.STANDARD, session(), extendedEnabled = true)
        assertEquals(FullSongResolver.Strategy.FORCE_REFRESH, r?.strategy)
        assertEquals(0, trace.sameCalls)
        assertEquals(0, trace.crossCalls)
    }

    @Test
    fun `S0 新链接实测仍是短曲则丢弃并继续 S1`() = runBlocking {
        var probed = 0
        val r = FullSongResolver(
            forceRefresh = { _, _, _ -> ResolveResult(forcedUrl, QualityTiers.STANDARD) },
            sameSource = { _, _, _, _, _ -> hit("ntwk_meting_2", sameUrl, "meting") },
            crossSource = { _, _, _, _, _ -> null },
            probeDuration = { _, url ->
                probed++
                // 强刷拿到的仍是 30 秒试听版，同源候选才是完整版
                if (url == forcedUrl) 30_040L else 245_000L
            }
        ).resolve(song("1", forcedUrl), QualityTiers.STANDARD, session())
        assertEquals(FullSongResolver.Strategy.SAME_SOURCE, r?.strategy)
        assertEquals(sameUrl, r?.playUrl)
        assertEquals(2, probed)
    }

    @Test
    fun `探测不到时长按未知放行`() = runBlocking {
        val r = FullSongResolver(
            forceRefresh = { _, _, _ -> ResolveResult(forcedUrl, QualityTiers.STANDARD) },
            sameSource = { _, _, _, _, _ -> null },
            crossSource = { _, _, _, _, _ -> null },
            probeDuration = { _, _ -> -1L }
        ).resolve(song("1", forcedUrl), QualityTiers.STANDARD, session())
        assertEquals(FullSongResolver.Strategy.FORCE_REFRESH, r?.strategy)
    }
}
