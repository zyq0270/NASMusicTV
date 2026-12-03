package com.nasmusic.tv.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * E-2: ArtistSplitter 单元测试
 */
class ArtistSplitterTest {

    @Test
    fun `split with empty string returns empty list`() {
        assertEquals(emptyList<String>(), ArtistSplitter.split(""))
        assertEquals(emptyList<String>(), ArtistSplitter.split("  "))
    }

    @Test
    fun `split with single artist returns single element`() {
        assertEquals(listOf("周杰伦"), ArtistSplitter.split("周杰伦"))
        assertEquals(listOf("Taylor Swift"), ArtistSplitter.split("Taylor Swift"))
    }

    @Test
    fun `split with feat delimiter`() {
        assertEquals(
            listOf("周杰伦", "杨瑞代"),
            ArtistSplitter.split("周杰伦 feat. 杨瑞代")
        )
    }

    @Test
    fun `split with ft delimiter`() {
        assertEquals(
            listOf("Adele", "Bob Dylan"),
            ArtistSplitter.split("Adele ft. Bob Dylan")
        )
    }

    @Test
    fun `split with ampersand delimiter`() {
        assertEquals(
            listOf("张三", "李四"),
            ArtistSplitter.split("张三 & 李四")
        )
    }

    @Test
    fun `split with Chinese comma`() {
        assertEquals(
            listOf("王五", "赵六"),
            ArtistSplitter.split("王五、赵六")
        )
    }

    @Test
    fun `split with slash delimiter`() {
        assertEquals(
            listOf("Artist A", "Artist B"),
            ArtistSplitter.split("Artist A / Artist B")
        )
    }

    @Test
    fun `split deduplicates identical artists`() {
        assertEquals(
            listOf("周杰伦"),
            ArtistSplitter.split("周杰伦 feat. 周杰伦")
        )
    }

    @Test
    fun `isMultiArtist returns true for multi-artist strings`() {
        assertEquals(true, ArtistSplitter.isMultiArtist("A & B"))
        assertEquals(false, ArtistSplitter.isMultiArtist("A"))
    }

    @Test
    fun `split trims whitespace from parts`() {
        val result = ArtistSplitter.split("  A  &  B  ")
        assertEquals(listOf("A", "B"), result)
    }

    @Test
    fun `split full width slash delimiter`() {
        assertEquals(
            listOf("古天乐", "萱萱"),
            ArtistSplitter.split("古天乐／萱萱")
        )
    }

    @Test
    fun `split collaboration names written with half width slash`() {
        assertEquals(
            listOf("古天乐", "萱萱"),
            ArtistSplitter.split("古天乐/萱萱")
        )
    }

    @Test
    fun `split trims full width whitespace`() {
        assertEquals(listOf("古天乐"), ArtistSplitter.split("　古天乐 "))
    }

    @Test
    fun `normalizeKey merges visually identical names`() {
        assertEquals(ArtistSplitter.normalizeKey("古天乐"), ArtistSplitter.normalizeKey("古天乐 "))
        assertEquals(ArtistSplitter.normalizeKey("古天乐"), ArtistSplitter.normalizeKey("　古天乐　"))
        assertEquals(ArtistSplitter.normalizeKey("abc"), ArtistSplitter.normalizeKey("ＡＢＣ"))
        assertEquals(ArtistSplitter.normalizeKey("a b"), ArtistSplitter.normalizeKey("A　B"))
    }

    @Test
    fun `containsArtist matches by split and normalized name`() {
        assertEquals(true, ArtistSplitter.containsArtist("古天乐/萱萱", "古天乐"))
        assertEquals(true, ArtistSplitter.containsArtist("古天乐/萱萱", "萱萱 "))
        assertEquals(true, ArtistSplitter.containsArtist("古天乐", "古天乐"))
        // 未拆分的合唱名不应被当成独立艺术家匹配到歌曲
        assertEquals(false, ArtistSplitter.containsArtist("古天乐/萱萱", "古天乐/萱萱"))
    }

    // ---- 有界后缀归一化（网络艺人详情 2026-11-21）----

    @Test
    fun `matchKey strips bounded known tags`() {
        val base = ArtistSplitter.matchKey("赵传")
        assertEquals(base, ArtistSplitter.matchKey("赵传(Live)"))
        assertEquals(base, ArtistSplitter.matchKey("赵传（现场）"))
        assertEquals(base, ArtistSplitter.matchKey("赵传 [Live]"))
        assertEquals(base, ArtistSplitter.matchKey("赵传 - Remix"))
        assertEquals(base, ArtistSplitter.matchKey("赵传 (Live) (伴奏)"))
        assertEquals(base, ArtistSplitter.matchKey("赵传(inst.)"))
    }

    @Test
    fun `matchKey keeps unknown tags and never opens substring matching`() {
        // 白名单外的括号内容是独立名字，不能被剥
        assertTrue(ArtistSplitter.matchKey("周杰伦(精选)") != ArtistSplitter.matchKey("周杰伦"))
        // ⛔ 绝不开无边界包含：「周」不能命中「周杰伦」
        assertEquals(false, ArtistSplitter.containsArtist("周杰伦", "周"))
        assertEquals(false, ArtistSplitter.containsArtistWithKey("周杰伦", ArtistSplitter.normalizeKey("周")))
        assertTrue(ArtistSplitter.matchKey("Live").isNotBlank())
    }

    @Test
    fun `matchKey is idempotent and containsArtist accepts tagged variants`() {
        val tagged = ArtistSplitter.matchKey("赵传(Live)")
        assertEquals(tagged, ArtistSplitter.matchKey(tagged))
        assertEquals(true, ArtistSplitter.containsArtist("赵传(Live)", "赵传"))
        assertEquals(true, ArtistSplitter.containsArtistWithKey("赵传(Live)", ArtistSplitter.normalizeKey("赵传")))
    }

    // ---- 复合 albumArtist 过滤（本地专辑详情 2026-12-03）----
    // 本地/百度专辑卡由 groupBy { it.artist } 产生，albumArtist 是复合串「A / B / C」。
    // containsArtistWithKey 旧逻辑只做「歌的 artist 拆分成员 == 整串 key」，
    // 整串 key 永不等于单个成员 ⇒ 多艺术家合作的同名专辑详情被稳定过滤成 0 首。

    @Test
    fun `containsArtistWithKey matches when composite key shares a member`() {
        // 专辑卡 artist（复合）与歌 artist（同一复合串）完全一致 ⇒ 应匹配
        assertEquals(
            true,
            ArtistSplitter.containsArtistWithKey(
                "会津永二 / 小笠原爱子 / congy",
                ArtistSplitter.normalizeKey("会津永二 / 小笠原爱子 / congy")
            )
        )
        // 部分重叠（歌只署名其中一位）也算同专辑
        assertEquals(
            true,
            ArtistSplitter.containsArtistWithKey(
                "会津永二",
                ArtistSplitter.normalizeKey("会津永二 / 小笠原爱子 / congy")
            )
        )
    }

    @Test
    fun `containsArtistWithKey still rejects disjoint artists`() {
        // 完全不重叠的两位歌手 ⇒ 同名不同歌手，仍应排除（消歧不放宽到「都匹配」）
        assertEquals(
            false,
            ArtistSplitter.containsArtistWithKey(
                "张学友",
                ArtistSplitter.normalizeKey("会津永二 / 小笠原爱子 / congy")
            )
        )
        // 子串不开匹配：「周」不是「周杰伦」的成员
        assertEquals(
            false,
            ArtistSplitter.containsArtistWithKey("周杰伦", ArtistSplitter.normalizeKey("周"))
        )
    }

    @Test
    fun `containsArtist keeps strict whole-key semantics`() {
        // ⚠️ containsArtist（非 WithKey）保持原语义：key 是合唱名时不匹配，
        // 调用方需先拆分再入库。本次只放宽了 containsArtistWithKey 的复合 key 场景。
        assertEquals(false, ArtistSplitter.containsArtist("古天乐/萱萱", "古天乐/萱萱"))
    }
}
