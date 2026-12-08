package com.nasmusic.tv.backend.network.baidu

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nasmusic.tv.data.model.BaiduFileIndex
import com.nasmusic.tv.data.model.BaiduIndexEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * 短曲重解析的**本地 token-AND** 查询单测（评估文档 D3 / 订正 1、11、12）。
 *
 * 钉住三件事：
 * 1. 多词变体（`晴天 周杰伦`）能召回 title 为 `周杰伦-晴天` 的条目 —— 整串 contains 恒为 0；
 * 2. **排序在截断之前**：单词变体命中大池时，目录佐证 / 文件名整串命中的目标仍在前 limit 内；
 * 3. ⛔ 不改既有 [BaiduFileIndexCache.search] / [BaiduFileIndexCache.searchSongs] 的语义。
 */
@RunWith(RobolectricTestRunner::class)
class BaiduReplacementTokenSearchTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val cacheFile: File = File(ctx.filesDir, "baidu_index.json")

    @Before
    fun setUp() {
        cacheFile.delete()
        File(cacheFile.path + ".tmp").delete()
    }

    private fun entry(
        fsId: Long,
        path: String,
        title: String,
        artist: String? = null,
        category: Int = BaiduNetdiskConfig.CATEGORY_AUDIO
    ) = BaiduIndexEntry(
        fsId = fsId, path = path, filename = path.substringAfterLast('/'),
        title = title, artist = artist, size = 1024L, serverMtime = 1L, category = category
    )

    private fun save(entries: List<BaiduIndexEntry>) {
        BaiduFileIndexCache(ctx).save(BaiduFileIndex("/music", 1L, entries))
    }

    @Test
    fun `多词变体可召回整串contains搜不到的条目`() {
        save(listOf(entry(1, "/music/周杰伦-晴天.mp3", "周杰伦-晴天")))
        val cache = BaiduFileIndexCache(ctx)
        // 既有整串 contains：多词查询召回 0（订正 1 的依据）
        assertTrue(cache.search("晴天 周杰伦").isEmpty())
        // 新入口逐词 AND：每词可落 title 或 artist
        val hits = cache.searchTokensForReplacement("晴天 周杰伦")
        assertEquals(1, hits.size)
        assertEquals("ntwk_baidu_1", hits.first().id)
    }

    @Test
    fun `逐词可跨字段命中`() {
        save(listOf(entry(1, "/music/周杰伦/晴天.mp3", "晴天", "周杰伦")))
        val hits = BaiduFileIndexCache(ctx).searchTokensForReplacement("晴天 周杰伦")
        assertEquals(1, hits.size)
    }

    @Test
    fun `排序在截断之前_目录佐证把目标顶进前limit`() {
        // 30 条同名「晴天」噪声在前，目标排在索引末尾；limit=5 时靠目录佐证仍能召回
        val noise = (1L..30L).map { entry(it, "/music/杂集/晴天$it.mp3", "晴天") }
        val target = entry(99, "/music/周杰伦/晴天.mp3", "晴天", "周杰伦")
        save(noise + target)
        val hits = BaiduFileIndexCache(ctx)
            .searchTokensForReplacement("晴天", dirHint = "周杰伦", limit = 5)
        assertEquals(5, hits.size)
        assertTrue("目标被 take 裁掉了 ⇒ 排序没在截断之前", hits.any { it.id == "ntwk_baidu_99" })
        assertEquals("ntwk_baidu_99", hits.first().id)
    }

    @Test
    fun `文件名整串命中优先于逐词命中`() {
        val noise = (1L..30L).map { entry(it, "/music/杂集/晴天$it.mp3", "晴天") }
        val target = entry(99, "/music/杂集2/周杰伦-晴天.mp3", "周杰伦-晴天")
        save(noise + target)
        val hits = BaiduFileIndexCache(ctx).searchTokensForReplacement(
            "晴天", variants = listOf("晴天-周杰伦", "周杰伦-晴天"), limit = 5
        )
        assertEquals("ntwk_baidu_99", hits.first().id)
    }

    @Test
    fun `只返回音频条目且按fsId去重`() {
        save(
            listOf(
                entry(1, "/music/MV/晴天.mp4", "晴天", category = BaiduNetdiskConfig.CATEGORY_VIDEO),
                entry(2, "/music/晴天.mp3", "晴天"),
                entry(2, "/music/晴天.mp3", "晴天")
            )
        )
        val hits = BaiduFileIndexCache(ctx).searchTokensForReplacement("晴天")
        assertEquals(1, hits.size)
        assertEquals("ntwk_baidu_2", hits.first().id)
    }

    @Test
    fun `空查询返回空_既有search语义不变`() {
        save(listOf(entry(1, "/music/周杰伦-晴天.mp3", "周杰伦-晴天")))
        val cache = BaiduFileIndexCache(ctx)
        assertTrue(cache.searchTokensForReplacement("   ").isEmpty())
        // 既有整串 contains 行为保持：单词仍可命中
        assertEquals(1, cache.search("晴天").size)
        assertFalse(cache.searchSongs("晴天", pinyinMatch = true).isEmpty())
    }

    @Test
    fun `默认limit与参数口径表一致`() {
        val noise = (1L..40L).map { entry(it, "/music/杂集/晴天$it.mp3", "晴天") }
        save(noise)
        assertEquals(20, BaiduFileIndexCache(ctx).searchTokensForReplacement("晴天").size)
    }
}