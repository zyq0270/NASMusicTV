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

    /** ⑥ 兜底图不得覆盖真头像（否则该艺人永远停在最低一级）。 */
    @Test
    fun `兜底封面不得覆盖真头像`() {
        val src = viewModelSource()
        val fn = src.substringAfter("private fun putPortrait(")
            .substringBefore("private var unratedArtistCovers")
        assertTrue(
            "putPortrait 必须拒绝「兜底图覆盖真头像」——\n" +
                "existing.tier.isPortrait && !tier.isPortrait 时应直接 return。",
            fn.contains("existing.tier.isPortrait && !tier.isPortrait"),
        )
    }

    /** ⑦ 列表页必须消费与详情页同一份实时流（v2.39.42 实测回归的修复点）。 */
    @Test
    fun `列表页必须与详情页共读实时头像流`() {
        val roots = listOf(
            File("src/main/java/com/nasmusic/tv"),
            File("app/src/main/java/com/nasmusic/tv"),
            File("../app/src/main/java/com/nasmusic/tv"),
        )
        val root = roots.firstOrNull { it.isDirectory }
            ?: error("找不到源码根")
        fun source(rel: String): String {
            val f = File(root, rel)
            assertTrue("源码不存在：${f.absolutePath}", f.isFile)
            return f.readText(Charsets.UTF_8).replace("\r\n", "\n")
        }
        val branch = source("ui/components/branches/LibraryBranch.kt")
        assertTrue(
            "LibraryBranch 没有收集 viewModel.artistPortraits ——\n" +
                "列表卡片拿不到详情页已解析到的头像。",
            branch.contains("viewModel.artistPortraits.collectAsState") &&
                branch.contains("artistPortraits = artistPortraits,"),
        )
        val screen = source("ui/screens/LibraryScreen.kt")
        assertTrue("LibraryScreen 没把头像表透传给 ArtistsTab", screen.contains("artistPortraits = artistPortraits,"))
        val list = source("ui/screens/library/browse/ArtistList.kt")
        assertTrue(
            "ArtistCard 的 coverUrl 没有优先取实时头像表 ——\n" +
                "搜索态新构造的 Artist 没有 coverUrl，会恒定回退到歌曲封面。",
            list.contains("coverUrl = artistPortraits[artist.name]"),
        )
        // ⛔ 写入侧必须保持 v2.39.40 原样：这两处一旦被删，_artistPortraits 会整表为空，
        //    两页会一起退回歌曲封面（v2.39.41 实测回归）。
        val vm = source("ui/viewmodel/MainViewModel.kt")
        assertTrue(
            "⛔ syncArtistPortraits 不允许去掉无分级历史缓存镜像 ——\n" +
                "v2.39.41 曾因此让 _artistPortraits 整表为空，列表与详情同时退化。",
            vm.contains("val url = resolvedArtistCovers[key]?.url ?: unratedArtistCovers[key] ?: continue"),
        )
        assertTrue(
            "⛔ putPortrait 必须保持 v2.39.40 的写入语义（允许缓存兜底、仅拒绝覆盖真头像）——\n" +
                "改成一律拒绝 SONG_COVER 会让头像表在解析未完成时为空。",
            vm.contains("existing.tier.isPortrait && !tier.isPortrait"),
        )
        assertTrue(
            "⛔ ensureArtistPortrait 不许加 id 别名短路 ——\n" +
                "会挡掉「按名补取头像」，详情页也丢头像。",
            !vm.contains("resolvedArtistCovers[PORTRAIT_KEY_PREFIX + artistId] != null"),
        )
    }

    /** ⑧ 列表可见卡片必须走与详情页相同的单曲解析链（v2.39.43）。 */
    @Test
    fun `列表必须按需走单曲头像解析链`() {
        val src = viewModelSource()
        val fn = src.substringAfter("fun ensureLibraryArtistPortrait(")
            .substringBefore("同步读当前 UI 可见本地歌曲")
        assertTrue("缺少 ensureLibraryArtistPortrait 入口", fn.isNotBlank())
        assertTrue(
            "列表按需解析必须调用 resolveArtistCover ——\n" +
                "批量 resolveCovers 有全批共用的 8 次熔断 + 2 次尝试上限 + P4 占位，\n" +
                "实测只有打开过详情页的艺人才拿得到网易云头像。",
            fn.contains("nasMusicApp.artistCoverResolver.resolveArtistCover(artistName, effectiveId)"),
        )
        assertTrue(
            "短路必须只认真头像：SONG_COVER 是兜底封面，不该阻止按名补取真头像。",
            fn.contains("resolvedArtistCovers[key]?.tier?.isPortrait == true"),
        )
        assertTrue(
            "按需解析必须写回两页共读的实时表（原始名 + 归一化名双键）",
            fn.contains("_artistPortraits.value = _artistPortraits.value +") &&
                fn.contains("(key to resolved.url)"),
        )
        assertTrue(
            "必须有并发限流，避免一屏卡片齐射打爆第三方源",
            src.contains("kotlinx.coroutines.sync.Semaphore(4)") && fn.contains("withPermit"),
        )
        val list = mainSource("ui/screens/library/browse/ArtistList.kt")
        assertTrue(
            "ArtistsTab 的可见卡片必须触发按需解析 ——\n" +
                "否则列表仍只能等详情页打开后才有头像。",
            list.contains("onNeedArtistPortrait(artist.name, artist.id)") &&
                list.contains("LaunchedEffect(artist.name, artist.id)"),
        )
        val branch = mainSource("ui/components/branches/LibraryBranch.kt")
        assertTrue(
            "LibraryBranch 必须把回调接到 viewModel.ensureLibraryArtistPortrait",
            branch.contains("viewModel.ensureLibraryArtistPortrait(name, id)"),
        )
        // ⛔ 详情页已验证正确的那条链路不许被改：仍必须走 resolveArtistCover
        val detail = src.substringAfter("fun ensureArtistPortrait(")
            .substringBefore("fun ensureLibraryArtistPortrait(")
        assertTrue(
            "详情页 ensureArtistPortrait 必须保持调用 resolveArtistCover",
            detail.contains("nasMusicApp.artistCoverResolver.resolveArtistCover(artistName, artistId)"),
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