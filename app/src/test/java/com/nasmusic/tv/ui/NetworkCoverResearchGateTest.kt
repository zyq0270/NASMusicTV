package com.nasmusic.tv.ui

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 「重新搜索歌词与封面」封面与歌词解耦门禁（2026-12-19 真机反馈）。
 *
 * 真机反馈：「『重新搜索歌词与封面』是不是只搜索了歌词，为什么张惠妹的歌曲封面没有搜索到？」
 *
 * 根因：
 * 1. 封面联动写在 `if (source == LyricsSource.NETWORK && lyrics != null && !song.isNetworkSong)` 里
 *    —— 歌词没搜到（候选耗尽返回 null）就连封面都不搜，还顺手把 `_networkCoverUrl` 清成 null；
 *    网络歌曲（type=1 搜索结果没有 picUrl）也被 `!song.isNetworkSong` 挡掉。
 * 2. 封面检索只有 Meting 端点一条链，且只看首个结果的 pic——首个条目没 pic 就判无。
 *
 * 判据：
 * 1. `switchLyricsSource` 的封面联动不得再依赖 `lyrics != null`；封面检索在歌词 try/catch 之后；
 * 2. `searchNetworkCover` 须走多级兜底：Meting → 主艺人/去括号标题变体 → iTunes → iTunes 专辑；
 * 3. `MetingApiService.searchCoverUrl` 取「首个带封面的结果」而不是「首条结果」；
 * 4. 负自检：旧写法（`lyrics != null &&` 门控）喂给判据必须判负。
 */
class NetworkCoverResearchGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    /** 剥注释后再扫描（审查 M14）：注释里的旧片段不得造成假红/假绿。 */
    private fun src(rel: String): String =
        SourceText.stripComments(File(repoRoot, "app/src/main/java/com/nasmusic/tv/$rel").readText(Charsets.UTF_8))

    private fun flatten(text: String): String = text.replace(Regex("\\s+"), " ")

    /** 判据：封面联动是否仍被「lyrics != null」门控（正/负自检共用，审查 M14）。 */
    private fun hasLyricsResultGate(source: String): Boolean = source.contains("lyrics != null &&")

    private val vm: String by lazy { flatten(src("ui/viewmodel/MainViewModel.kt")) }

    private fun switchRegion(source: String): String =
        source.substringAfter("fun switchLyricsSource(", "").substringBefore("private suspend fun searchNetworkCover(")

    private fun coverSearchRegion(source: String): String =
        source.substringAfter("private suspend fun searchNetworkCover(", "")
            .substringBefore("fun researchLyricsAndCover(")

    @Test
    fun `封面联动不再被歌词结果门控`() {
        val region = switchRegion(vm)
        assertTrue("找不到 switchLyricsSource 区域", region.isNotBlank())
        assertTrue("封面检索须调 searchNetworkCover(song)", region.contains("searchNetworkCover(song)"))
        assertFalse(
            "封面联动不得再依赖 lyrics != null（歌词没搜到也要搜封面）",
            hasLyricsResultGate(region),
        )
        val catchIdx = region.indexOf("catch (e: Exception)")
        val coverIdx = region.indexOf("searchNetworkCover(song)")
        assertTrue("封面检索须在歌词 try/catch 之后（歌词抛错也照搜）", catchIdx >= 0 && coverIdx > catchIdx)
        // 负自检：旧写法必须被判负
        val old = flatten(
            "if (source == LyricsSource.NETWORK && lyrics != null && !song.isNetworkSong) { " +
                "val networkCover = nasMusicApp.networkMusicManager.searchCoverUrl(song.title, song.artist) }"
        )
        assertTrue("护栏空转：旧写法未命中", hasLyricsResultGate(old))
    }

    @Test
    fun `封面检索链须多级兜底`() {
        val region = coverSearchRegion(vm)
        assertTrue("须用关键词变体", region.contains("networkCoverQueryVariants"))
        assertTrue("须先走 Meting searchCoverUrl", region.contains("meting.searchCoverUrl("))
        assertTrue("须有 iTunes searchTrack 兜底", region.contains("itunes.searchTrack("))
        assertTrue("须有 iTunes searchAlbum 兜底", region.contains("itunes.searchAlbum("))
    }

    @Test
    fun `Meting searchCoverUrl 取首个带封面的结果`() {
        val svc = flatten(src("backend/network/MetingApiService.kt"))
        val region = svc.substringAfter("override suspend fun searchCoverUrl(", "").substringBefore("override suspend fun getPlaylist(")
        assertTrue(
            "searchCoverUrl 须取首个 coverUrl 非空的结果",
            region.contains("firstOrNull { !it.coverUrl.isNullOrBlank() }"),
        )
        assertFalse("不得再看首条结果（第一条没 pic 就判无）", region.contains("items.firstOrNull()?.coverUrl"))
        // 审查 H3：searchCoverUrl 必须逐端点找 pic（不能只试首个非空端点就返回）。
        // 第二轮 M3：封面检索走独立健康桶 ⇒ 新签名带 coverPurpose = true（旧的无参调用已废弃）。
        val hasCoverEndpointOrder = { s: String -> s.contains("buildEndpointFallbackOrder(baseUrl, coverPurpose = true)") }
        assertTrue("searchCoverUrl 须逐端点遍历且封面走独立健康桶", hasCoverEndpointOrder(region))
        assertFalse("负自检：旧无参端点排序须判负", hasCoverEndpointOrder("buildEndpointFallbackOrder(baseUrl)"))
        assertTrue("searchCoverUrl 须逐端点调 searchWithEndpoint", region.contains("searchWithEndpoint(keyword, endpoint)"))
    }
}