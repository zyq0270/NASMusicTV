package com.nasmusic.tv.backend.local

import com.nasmusic.tv.data.model.ArtistCoverTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * 艺术家头像本地缓存的分级策略（所有者 2026-12-03 指定：本地缓存是第一优先级）。
 *
 * 关键约束：
 * - 只有**真头像**（后端/网易云/酷狗/iTunes）才写盘，启动时优先复用
 * - 兜底歌曲封面 [ArtistCoverTier.SONG_COVER] **绝不落盘**，否则该艺人永远停在最低一级
 * - 老版本无分级的条目只作首帧显示，不阻止重新解析（可被真头像升级覆盖）
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class ArtistPortraitCacheTest {

    private fun newCache(): CoverUrlPersistentCache {
        val app = RuntimeEnvironment.getApplication()
        File(app.filesDir, "cover_url_cache.json").delete()
        return CoverUrlPersistentCache(app, { 0L }).also { it.debounceMs = 5L }
    }

    @Test
    fun `portrait tiers are trusted and exported for preload`() {
        val cache = newCache()
        cache.putArtistCover("nas-1", "https://nas/1.jpg", ArtistCoverTier.BACKEND)
        cache.putArtistCover("ne-2", "https://ne/2.jpg", ArtistCoverTier.NETEASE)
        cache.putArtistCover("kg-3", "https://kg/3.jpg", ArtistCoverTier.KUGOU)
        cache.putArtistCover("it-4", "https://it/4.jpg", ArtistCoverTier.ITUNES)

        val trusted = cache.exportTrustedArtistPortraits()
        assertEquals(4, trusted.size)
        assertEquals("https://ne/2.jpg", trusted["ne-2"])
        assertEquals("https://ne/2.jpg", cache.getTrustedArtistPortrait("ne-2"))
    }

    @Test
    fun `song cover fallback is never persisted`() {
        val cache = newCache()
        cache.putArtistCover("nas-9", "https://cdn/song-cover.jpg", ArtistCoverTier.SONG_COVER)

        // ⛔ 兜底图不写盘：既不能出现在可信集合里，也不该被读成头像
        assertNull(cache.getArtistCover("nas-9"))
        assertTrue(cache.exportTrustedArtistPortraits().isEmpty())
        assertTrue(cache.exportUnratedArtistCovers().isEmpty())
    }

    @Test
    fun `legacy unrated entries show but do not block re-resolve`() {
        val cache = newCache()
        // 老版本写入的条目：只有 url，没有 tier
        cache.putArtistCover("legacy-1", "https://old/cover.jpg")

        // 首帧可以用（不至于空着）
        assertEquals("https://old/cover.jpg", cache.exportUnratedArtistCovers()["legacy-1"])
        // 但不算可信头像 ⇒ 启动时不会短路解析，仍会尝试升级成真头像
        assertNull(cache.getTrustedArtistPortrait("legacy-1"))
        assertTrue(cache.exportTrustedArtistPortraits().isEmpty())
    }

    @Test
    fun `portrait upgrades legacy entry and leaves unrated set`() {
        val cache = newCache()
        cache.putArtistCover("a-1", "https://old/cover.jpg")
        assertEquals(1, cache.exportUnratedArtistCovers().size)

        // 后续解析到真头像 → 覆盖并分级
        cache.putArtistCover("a-1", "https://ne/real.jpg", ArtistCoverTier.NETEASE)

        assertEquals("https://ne/real.jpg", cache.getTrustedArtistPortrait("a-1"))
        assertTrue(cache.exportUnratedArtistCovers().isEmpty())
    }

    @Test
    fun `tier keys are not mistaken for cover urls`() {
        val cache = newCache()
        cache.putArtistCover("x-1", "https://ne/x.jpg", ArtistCoverTier.NETEASE)

        // `artistTier:` 自身不能出现在任何封面导出里（否则 UI 会去加载 "NETEASE"）
        assertTrue(cache.exportAll().keys.none { it.startsWith("artist:artistTier:") })
        assertEquals(
            "https://ne/x.jpg",
            cache.exportTrustedArtistPortraits()["x-1"]
        )
        assertTrue(cache.exportTrustedArtistPortraits().values.none { !it.startsWith("http") })
    }
}