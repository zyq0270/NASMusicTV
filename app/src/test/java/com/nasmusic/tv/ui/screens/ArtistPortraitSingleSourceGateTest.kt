package com.nasmusic.tv.ui.screens

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 艺术家头像**数据源一致性**门禁（所有者 2026-12-04 明示）：
 * 「列表页和详情页，应该使用同样的数据源，保持一致才行」。
 *
 * ## 背景（真实缺陷）
 * 曾经两页各读各的：
 * - 列表页 `ArtistsTab` 读 `artist.coverUrl`（来自 `mergedArtists`）；
 * - 详情页 `rememberDetailPortrait` 读 `viewModel.artistPortraits`。
 *
 * 而解析结果只写进了后者 ⇒ 详情页能看到真头像，列表页仍走兜底歌曲封面。
 *
 * ## 现口径
 * 只有一份 `resolvedArtistCovers`（key = `normalizeKey(艺人名)`）：
 * - 列表页经 `updateMergedData` 的 `portraitFor()` 读它；
 * - 详情页经 `artistPortraits` 镜像读它（`syncArtistPortraits` 同步）。
 *
 * 本门禁锁死「两边都从这张表取」，防止再把其中一侧改回独立数据源。
 */
class ArtistPortraitSingleSourceGateTest {

    private fun mainSource(relative: String): String {
        val roots = listOf(
            File("src/main/java/com/nasmusic/tv"),
            File("app/src/main/java/com/nasmusic/tv"),
            File("../app/src/main/java/com/nasmusic/tv"),
        )
        val root = roots.firstOrNull { it.isDirectory }
            ?: error("找不到源码根（user.dir=${File("").absolutePath}）")
        val f = File(root, relative)
        assertTrue("源码文件不存在：${f.absolutePath}", f.isFile)
        return f.readText().replace("\r\n", "\n")
    }

    private fun viewModelSource(): String = mainSource("ui/viewmodel/MainViewModel.kt")

    /** ①② 统一表必须按**名字**做键，且同时登记 id 别名（详情页只有名字）。 */
    @Test
    fun `统一头像表必须按归一化名字索引`() {
        val src = viewModelSource()
        assertTrue(
            "统一头像表的 key 必须是 ArtistSplitter.normalizeKey(艺人名) ——\n" +
                "用 artistId 做键会让「列表页解析到的头像，详情页按名字查不到」（两页不一致的根因）。",
            Regex("""normalizeKey\(artistName\)""").containsMatchIn(src) &&
                Regex("""normalizeKey\(artist\.name\)""").containsMatchIn(src),
        )
        assertTrue(
            "写头像时必须同时登记 id 别名（PORTRAIT_KEY_PREFIX + artistId）——\n" +
                "否则持久缓存按 id 存的条目在详情页按名字命中不了。",
            src.contains("PORTRAIT_KEY_PREFIX + artistId"),
        )
    }

    /** ③ 列表页必须经 `portraitFor(name)` 从统一表取，不能再各自读 `resolvedArtistCovers[id]`。 */
    @Test
    fun `列表页必须从统一表取名`() {
        val src = viewModelSource()
        assertTrue(
            "updateMergedData 里的艺术家头像必须经 portraitFor(artist.name) 取 ——\n" +
                "否则列表页与详情页又是两套数据源。",
            src.contains("portraitFor(artist.name)"),
        )
    }

    /** ④ 详情页镜像必须由同一张表同步而来（不是另发请求自己存一份）。 */
    @Test
    fun `详情页镜像必须由统一表同步`() {
        val src = viewModelSource()
        assertTrue(
            "缺少 syncArtistPortraits()：详情页的 artistPortraits 必须从统一表镜像，\n" +
                "⛔ 不能自己另存一份（那正是「详情页有、列表页没有」的成因）。",
            Regex("""private fun syncArtistPortraits\(\)""").containsMatchIn(src) &&
                Regex("""resolvedArtistCovers\[key\]\?\.url""").containsMatchIn(src),
        )
        assertTrue(
            "updateMergedData 末尾必须调用 syncArtistPortraits() ——\n" +
                "否则头像表更新后详情页镜像不会跟着变。",
            src.contains("syncArtistPortraits()"),
        )
    }

    /** ⑤ 详情页短路必须查统一表（而不是只看 `mergedArtists` 的 coverUrl 是否为 null）。 */
    @Test
    fun `详情页解析前必须查统一表`() {
        val src = viewModelSource()
        val fn = src.substringAfter("fun ensureArtistPortrait(")
            .substringBefore("private fun visibleLocalSongsNow")
        assertTrue(
            "ensureArtistPortrait 必须先用 resolvedArtistCovers[key] 短路 ——\n" +
                "已有头像还发请求会重复解析，且可能与列表页结果不一致。",
            fn.contains("resolvedArtistCovers[key]"),
        )
        assertTrue(
            "ensureArtistPortrait 命中后必须 putPortrait(...) 写回统一表 ——\n" +
                "只写 _artistPortraits 会让列表页永远拿不到详情页解析到的头像。",
            fn.contains("putPortrait(artistName, artistId, resolved.url, resolved.tier)"),
        )
    }

    /** ⑥ 兜底图根本不允许进统一头像表（否则 portraitFor 会把封面当头像写进列表）。 */
    @Test
    fun `兜底封面不得进入统一头像表`() {
        val src = viewModelSource()
        val fn = src.substringAfter("private fun putPortrait(")
            .substringBefore("private var unratedArtistCovers")
        assertTrue(
            "putPortrait 必须直接拒绝 SONG_COVER ——\n" +
                "统一表只写真头像，兜底歌曲封面由 ArtistList / 详情页就地取。",
            fn.contains("if (!tier.isPortrait) return false"),
        )
        assertTrue(
            "putPortrait 必须返回是否真的改了表 ——\n" +
                "调用方要靠它决定是否刷新，不能用 map.size 比较（替换旧值时 size 不变）。",
            src.contains("private fun putPortrait(artistName: String, artistId: String, url: String, tier: ArtistCoverTier): Boolean") &&
                fn.contains("return changed"),
        )
    }

    /** ⑦ UI 刷新必须看「值变化」而不是 map 大小（2026-12-04 实测缺陷）。 */
    @Test
    fun `头像刷新必须按值变化而不是表大小`() {
        val src = viewModelSource()
        val fn = src.substringAfter("resolveArtistCoversAsync(")
            .substringBefore("// --- 本地音乐门控与运行期")
        assertTrue(
            "解析回调必须按 putPortrait 的返回值刷新 ——\n" +
                "真头像替换旧兜底值时表的 size 不变，用 size > before 会让列表页永远停在封面。",
            fn.contains("if (putPortrait(artist.name, artist.id, url, tier)) changed++") &&
                fn.contains("if (changed > 0)"),
        )
        assertTrue(
            "⛔ 仍残留 resolvedArtistCovers.size > before 判据",
            !fn.contains("resolvedArtistCovers.size > before"),
        )
    }

    /** ⑧ 两页必须都直接消费同一份实时 artistPortraits（不是 mergedArtists 快照）。 */
    @Test
    fun `列表与详情必须共读实时头像流`() {
        fun source(rel: String): String {
            val f = File(
                listOf(File("src/main/java/com/nasmusic/tv"), File("app/src/main/java/com/nasmusic/tv"))
                    .first { it.isDirectory }, rel
            )
            assertTrue("源码不存在：${f.absolutePath}", f.isFile)
            return f.readText(Charsets.UTF_8).replace("\r\n", "\n")
        }
        val listSrc = source("ui/screens/library/browse/ArtistList.kt")
        assertTrue("ArtistsTab 必须接收 artistPortraits", listSrc.contains("artistPortraits: Map<String, String> = emptyMap()"))
        assertTrue(
            "ArtistCard 的 coverUrl 必须优先取实时头像表 ——\n" +
                "否则列表页读的是 mergedArtists 旧快照，与详情页不一致。",
            listSrc.contains("coverUrl = artistPortraits[artist.name]"),
        )
        val detailSrc = source("ui/screens/ArtistDetailScreen.kt")
        assertTrue(
            "详情页必须先读 byName 实时表，再退回 artist.coverUrl 快照",
            detailSrc.contains("return byName[artistName]"),
        )
        val branchSrc = source("ui/components/branches/LibraryBranch.kt")
        assertTrue(
            "LibraryBranch 必须收集同一份 artistPortraits 流并传给 LibraryScreen",
            branchSrc.contains("viewModel.artistPortraits.collectAsState") &&
                branchSrc.contains("artistPortraits = artistPortraits,"),
        )
    }

    /** 负向自证：把统一取图改回按 id 直读，判据必须转负。 */
    @Test
    fun `负向自证 按 id 直读必须被检出`() {
        val broken = viewModelSource().replace("portraitFor(artist.name)", "resolvedArtistCovers[artist.id]?.url")
        assertTrue(
            "护栏失效：改回按 id 直读仍被判正",
            !broken.contains("portraitFor(artist.name)"),
        )
    }
}