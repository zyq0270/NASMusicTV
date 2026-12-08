package com.nasmusic.tv.backend.network

import com.nasmusic.tv.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 网盘文件名**变体身份**解析单测（短曲重解析扩展，评估文档 D2 / 订正 3、5、6、7、8、9）。
 *
 * 纯函数，无 Android 依赖。这里钉住的是「不误伤」与「能召回」两侧：
 * - 触发谓词不能只按 artist 空判（反向命名两侧均非空）；
 * - 轨道号 / 点号清洗不得污染歌名（解析器既有缺陷的规避）；
 * - 艺名内连字符、纯拉丁空格名不得被硬拆；
 * - 候选侧只「剥离并核对」，不得无条件拆标题。
 */
class BaiduFilenameIdentityTest {

    private fun baidu(path: String, title: String, artist: String = "") = Song(
        id = "ntwk_baidu_1",
        title = title,
        artist = artist,
        isNetworkSong = true,
        networkSource = "baidu",
        networkId = "1",
        path = path
    )

    private fun titles(path: String) = BaiduFilenameIdentity.identities(path).map { it.title to it.artist }

    // ─────────────── 触发谓词（订正 3） ───────────────

    @Test
    fun `裸连字符与反向命名都判为身份可疑`() {
        assertTrue(BaiduFilenameIdentity.isSuspicious(baidu("/music/周杰伦-晴天.mp3", "周杰伦-晴天")))
        // ⭐ 反向命名两侧均非空：只按「artist 为空」触发会整类漏掉
        assertTrue(BaiduFilenameIdentity.isSuspicious(baidu("/music/晴天 - 周杰伦.mp3", "周杰伦", "晴天")))
        assertTrue(BaiduFilenameIdentity.isSuspicious(baidu("/music/周杰伦 晴天.mp3", "周杰伦 晴天")))
    }

    @Test
    fun `非网盘源与无路径不触发`() {
        assertFalse(BaiduFilenameIdentity.isSuspicious(baidu("/music/晴天.mp3", "晴天").copy(networkSource = "meting")))
        assertFalse(BaiduFilenameIdentity.isSuspicious(baidu("/music/晴天.mp3", "晴天").copy(path = null)))
    }

    @Test
    fun `纯歌名文件不触发_行为与现状一致`() {
        // 无分隔符、重解析与当前身份一致 ⇒ 不生成变体（Q1：不新增放宽逻辑）
        assertFalse(BaiduFilenameIdentity.isSuspicious(baidu("/music/晴天.mp3", "晴天")))
        assertTrue(BaiduFilenameIdentity.identities("/music/晴天.mp3").isEmpty())
    }

    // ─────────────── 强分隔：裸连字符（订正 7） ───────────────

    @Test
    fun `裸连字符两种顺序都产出`() {
        val ids = titles("/music/周杰伦-晴天.mp3")
        assertTrue(ids.contains("周杰伦" to "晴天"))
        assertTrue(ids.contains("晴天" to "周杰伦"))
    }

    @Test
    fun `反向命名两种顺序都产出`() {
        val ids = titles("/music/晴天 - 周杰伦.mp3")
        assertTrue(ids.contains("晴天" to "周杰伦"))
        assertTrue(ids.contains("周杰伦" to "晴天"))
    }

    @Test
    fun `艺名内连字符不切分`() {
        // 两侧均 ASCII 且无空格 ⇒ 硬闸门（Jay-Z / T-Pain / AC-DC）
        assertTrue(BaiduFilenameIdentity.identities("/music/Jay-Z.mp3").isEmpty())
        assertTrue(BaiduFilenameIdentity.identities("/music/AC-DC.mp3").isEmpty())
    }

    @Test
    fun `目录名佐证把对应读法排到最前`() {
        // 父目录 = 周杰伦 ⇒ 左侧是歌手 ⇒ title=晴天 排第一
        val first = BaiduFilenameIdentity.identities("/music/周杰伦/周杰伦-晴天.mp3").first()
        assertEquals("晴天", first.title)
        assertEquals("周杰伦", first.artist)
        assertTrue(first.dirEvidence)
        // 父目录 = 晴天 ⇒ 右侧是歌手 ⇒ title=周杰伦 排第一
        val other = BaiduFilenameIdentity.identities("/music/晴天/周杰伦-晴天.mp3").first()
        assertEquals("周杰伦", other.title)
    }

    @Test
    fun `身份数量不超过上限且去重`() {
        val ids = BaiduFilenameIdentity.identities("/music/周杰伦-晴天-现场-加长.mp3")
        assertTrue("上限 ${BaiduFilenameIdentity.MAX_IDENTITIES}，实到 ${ids.size}", ids.size <= BaiduFilenameIdentity.MAX_IDENTITIES)
        assertEquals(ids.size, ids.distinctBy { it.key }.size)
    }

    // ─────────────── 弱分隔：空格（r5 / 订正 8） ───────────────

    @Test
    fun `中文空格分隔可切_按证据择一读法`() {
        // 弱分隔每个切分点只产出证据支持的读法（多词时两种都留会把正确身份挤出上限）
        val ids = titles("/music/周杰伦 晴天.mp3")
        assertEquals(listOf("晴天" to "周杰伦"), ids)
        // 强分隔才保留两种顺序（位置本身是强证据）
        val strong = titles("/music/周杰伦-晴天.mp3")
        assertTrue(strong.contains("晴天" to "周杰伦"))
        assertTrue(strong.contains("周杰伦" to "晴天"))
    }

    @Test
    fun `纯拉丁空格名不切分`() {
        // `Jay Chou` 是歌手名本身，不是「歌手 + 歌名」
        assertTrue(BaiduFilenameIdentity.identities("/music/Jay Chou.mp3").isEmpty())
        assertTrue(BaiduFilenameIdentity.identities("/music/Taylor Swift Love Story.mp3").isEmpty())
    }

    @Test
    fun `拉丁歌手加中文歌名可切`() {
        val ids = titles("/music/Jay Chou 晴天.mp3")
        assertTrue(ids.contains("晴天" to "Jay Chou"))
    }

    @Test
    fun `版本词不当歌手`() {
        // `晴天 钢琴版`：「钢琴版」是版本词，不是歌手（P1-1）
        assertTrue(BaiduFilenameIdentity.identities("/music/晴天 钢琴版.mp3").isEmpty())
        assertTrue(BaiduFilenameIdentity.identities("/music/晴天 伴奏.mp3").isEmpty())
    }

    @Test
    fun `含 live 子串的正常歌名不被当版本词`() {
        // ⛔ 裸 contains 会把 Alive 当成 live 版本词整段丢掉
        assertFalse(ExtendedCandidateMatcher.isVersionToken("alive"))
        assertTrue(ExtendedCandidateMatcher.isVersionToken("live"))
        assertTrue(ExtendedCandidateMatcher.isVersionToken("钢琴版"))
    }

    @Test
    fun `下划线与全角空格视为弱分隔`() {
        assertTrue(titles("/music/周杰伦_晴天.mp3").contains("晴天" to "周杰伦"))
        assertTrue(titles("/music/周杰伦\u3000晴天.mp3").contains("晴天" to "周杰伦"))
    }

    // ─────────────── 清洗规避（订正 6 / 9） ───────────────

    @Test
    fun `数字开头的歌名不被当轨道号剥掉`() {
        // 解析器 stripTrackNo 的既有缺陷：2002年的第一场雪 → 2年的第一场雪
        assertEquals("2002年的第一场雪", BaiduFilenameIdentity.baseName("/music/2002年的第一场雪.mp3"))
        assertTrue(titles("/music/刀郎-2002年的第一场雪.mp3").contains("2002年的第一场雪" to "刀郎"))
        assertTrue(titles("/music/Ariana Grande-7 rings.mp3").any { it.first == "7 rings" })
    }

    @Test
    fun `点号不被换成空格`() {
        // 解析器 clean() 的既有缺陷：G.E.M. → G E M
        val ids = titles("/music/邓紫棋 G.E.M. 光年之外.mp3")
        assertTrue("实到 $ids", ids.any { it.first == "光年之外" && it.second.contains("G.E.M.") })
    }

    @Test
    fun `带显式分隔符的轨道号仍被剥掉`() {
        assertTrue(titles("/music/01 - 周杰伦 - 晴天.mp3").contains("晴天" to "周杰伦"))
        assertTrue(titles("/music/CD1 03 - 周杰伦 - 晴天.mp3").contains("晴天" to "周杰伦"))
    }

    // ─────────────── 候选侧剥离核对（订正 5） ───────────────

    @Test
    fun `候选脏文件名可剥离核对通过`() {
        // 目录佐证使「歌名=晴天」的身份排第一；剥离核对按身份优先级返回首个命中者
        val ids = BaiduFilenameIdentity.identities("/music/周杰伦/周杰伦-晴天.mp3")
        assertEquals("晴天", ids.first().title)
        val hit = BaiduFilenameIdentity.stripMatch(
            candidateTitle = "晴天-周杰伦",
            candidateArtist = "",
            candidatePath = "/other/晴天-周杰伦.mp3",
            identities = ids
        )
        assertNotNull(hit)
        assertEquals("晴天", hit!!.title)
        assertEquals("周杰伦", hit.artist)
    }

    @Test
    fun `剥离核对按身份优先级返回首个命中者`() {
        // 无目录佐证时枚举顺序在前的是「歌名=周杰伦」，核对结果随优先级而变（不是硬编码某一侧）
        val ids = BaiduFilenameIdentity.identities("/music/周杰伦-晴天.mp3")
        val hit = BaiduFilenameIdentity.stripMatch("晴天-周杰伦", "", "/other/晴天-周杰伦.mp3", ids)
        assertNotNull(hit)
        assertEquals(ids.first().key, hit!!.key)
    }

    @Test
    fun `另一首歌不得被剥离误收`() {
        val ids = BaiduFilenameIdentity.identities("/music/周杰伦-晴天.mp3")
        assertNull(
            BaiduFilenameIdentity.stripMatch("告白气球-周杰伦", "", "/other/告白气球-周杰伦.mp3", ids)
        )
    }

    @Test
    fun `剥离要求歌手侧佐证`() {
        val ids = BaiduFilenameIdentity.identities("/music/周杰伦-晴天.mp3")
        // 歌名段对得上，但另一侧是别的歌手 ⇒ 不收（翻唱不是同一首的另一个版本）
        assertNull(BaiduFilenameIdentity.stripMatch("晴天-林俊杰", "林俊杰", "/other/晴天-林俊杰.mp3", ids))
    }

    @Test
    fun `分隔段来自原始文件名而非解析后的标题`() {
        assertEquals(listOf("周杰伦", "晴天"), BaiduFilenameIdentity.segments("周杰伦-晴天.mp3"))
        assertEquals(listOf("周杰伦", "晴天"), BaiduFilenameIdentity.segments("周杰伦 晴天.mp3"))
    }

    // ─────────────── 查询串口径 ───────────────

    @Test
    fun `精确模式查询含歌手_扩展模式只用歌名`() {
        val id = BaiduFilenameIdentity.Identity("晴天", "周杰伦")
        assertEquals("晴天 周杰伦", id.query(extended = false))
        assertEquals("晴天", id.query(extended = true))
    }
}