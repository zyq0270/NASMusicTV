package com.nasmusic.tv.backend.local

import com.nasmusic.tv.data.model.Artist
import com.nasmusic.tv.data.model.ArtistCoverTier
import com.nasmusic.tv.data.model.Song
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 艺术家头像优先级链（所有者 2026-12-03 指定）：
 *   本地可信缓存 → NAS 后端直取 → 网易云 → 兜底歌曲封面
 *
 * 这里只覆盖本类自己能决定的部分：
 * - NAS 后端级命中时**不再**请求网易云（省一次网络）
 * - 后端返回 null 时正确落到网易云
 * - 全链路失败时用歌曲封面兜底，并**标记为 SONG_COVER**（决定不落盘）
 *
 * ⚠️ resolveCovers 在真打网络/后端前有 2~5 秒节流，跑在 CoverResolveScope（真实 IO
 * 线程池）上，runTest 虚拟时间盖不住 —— 构造 resolver 一律注入 throttleDelayMs = 0，
 * 避免单测真睡。
 */
class ArtistCoverResolverPriorityTest {

    private fun songWithCover(artist: String, cover: String) = Song(
        id = "s1",
        title = "t",
        artist = artist,
        album = "al",
        durationMs = 1_000,
        coverUrl = cover
    )

    /** 后端（NAS）命中即返回，且不再打网易云。 */
    @Test
    fun `backend portrait wins and skips netease`() = runBlocking {
        val base = "https://nas.local"
        val resolver = ArtistCoverResolver(
            client = OkHttpClient(),
            enableOnlineSources = false,
            portraitLookup = { _, _ -> "$base/portrait.jpg" },
            throttleDelayMs = { 0L }
        )

        val artist = Artist(id = "nas-1", name = "周杰伦")
        var result: List<Artist> = emptyList()
        resolver.resolveCovers(listOf(artist), emptyList()) { result = it }

        assertEquals("$base/portrait.jpg", result.single().coverUrl)
        assertEquals(ArtistCoverTier.BACKEND, result.single().coverTier)
        assertTrue(result.single().coverTier!!.isPortrait)
    }

    /** 后端取不到（返回 null）→ 必须继续走兜底，而不是把封面留空。 */
    @Test
    fun `backend miss falls through to song cover`() = runBlocking {
        val resolver = ArtistCoverResolver(
            client = OkHttpClient(),
            enableOnlineSources = false,
            portraitLookup = { _, _ -> null },
            throttleDelayMs = { 0L }
        )
        val artist = Artist(id = "nas-2", name = "不存在的歌手名zzz")

        var result: List<Artist> = emptyList()
        resolver.resolveCovers(
            listOf(artist),
            listOf(songWithCover("不存在的歌手名zzz", "https://cdn/song.jpg"))
        ) { result = it }

        assertEquals("https://cdn/song.jpg", result.single().coverUrl)
        // 兜底图必须被标记出来 —— 落盘策略据此拒绝缓存（见 CoverUrlPersistentCache）
        assertEquals(ArtistCoverTier.SONG_COVER, result.single().coverTier)
        assertTrue(!result.single().coverTier!!.isPortrait)
    }

    /** 后端异常不得冒泡：头像解析失败不能影响页面。 */
    @Test
    fun `backend exception is swallowed`() = runBlocking {
        val resolver = ArtistCoverResolver(
            client = OkHttpClient(),
            enableOnlineSources = false,
            portraitLookup = { _, _ -> error("backend down") },
            throttleDelayMs = { 0L }
        )
        val artist = Artist(id = "nas-3", name = "另一个不存在的名字zzz")

        var result: List<Artist> = emptyList()
        resolver.resolveCovers(
            listOf(artist),
            listOf(songWithCover("另一个不存在的名字zzz", "https://cdn/s2.jpg"))
        ) { result = it }

        assertEquals("https://cdn/s2.jpg", result.single().coverUrl)
    }

    /** 没有 artistId（详情页只有名字）时跳过后端级，不调用 lookup。 */
    @Test
    fun `blank artist id skips backend lookup`() = runBlocking {
        var called = false
        val resolver = ArtistCoverResolver(
            client = OkHttpClient(),
            enableOnlineSources = false,
            portraitLookup = { _, _ ->
                called = true
                "https://cdn/should-not-use.jpg"
            }
        )
        val resolved = resolver.resolveArtistCover("没有任何名字zzz", artistId = "")
        assertTrue(!called)
        assertNull(resolved)
    }
}