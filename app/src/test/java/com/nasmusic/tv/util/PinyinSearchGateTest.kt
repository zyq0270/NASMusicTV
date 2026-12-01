package com.nasmusic.tv.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 「首字母 / 全拼搜索」链路源码门禁（v2.39.26）。
 *
 * 这几条缺陷的共同形态是**两套匹配器能力不等价** + **拼音分支不回退服务端**，
 * 都会被常规单测漏掉（匹配器本身"能跑"，只是调用点用错了），所以在源码文本层钉死：
 * 每组带负自检（把修复形态抹掉后断言必须判负），防止判据恒真空转。
 */
class PinyinSearchGateTest {

    private fun flatten(text: String): String = text.replace(Regex("\\s+"), " ")

    private fun src(relativePath: String): String = flatten(mainSourceFile(relativePath))

    private fun region(source: String, start: String, end: String): String {
        val from = source.indexOf(start)
        assertTrue("找不到起始签名：$start", from >= 0)
        val to = source.indexOf(end, from + start.length)
        assertTrue("找不到结束签名：$end", to > from)
        return source.substring(from, to)
    }

    private fun count(source: String, fragment: String): Int =
        Regex(Regex.escape(fragment)).findAll(source).count()

    /**
     * 元自检：断言 `guard` **对生产代码原文成立**，且**把指定回归写回后判负**。
     *
     * 为什么需要：`assertFalse(x.replace("A", "").contains("A"))` 这类写法断言的是
     * 测试自己拼出的常量 —— 与之无关、永远不会失败（P3-⑥，§10.432）。
     * 这里改成把**本用例使用的判据本身**作用到「注入回归后的源码」上，
     * 判据若与代码脱钩就判红。
     */
    private fun assertGuardSensitive(
        message: String,
        source: String,
        regression: String,
        replacement: String,
        guard: (String) -> Boolean,
    ) {
        assertTrue("$message：判据对当前源码不成立", guard(source))
        assertTrue("$message：注入回归失败，源码里找不到「$regression」", source.contains(regression))
        assertFalse(
            "$message：把回归写回后判据仍判正（判据与源码脱钩）",
            guard(source.replace(regression, replacement))
        )
    }

    @Test
    fun `T1 匹配能力必须只有一套（PinyinUtils），且含全拼与首字母`() {
        assertFalse(
            "PinyinMatcher.kt 又出现了：两套匹配器能力不等价正是全拼被裁掉的根因",
            mainSourceRoot().resolve("util/PinyinMatcher.kt").exists()
        )
        val utils = src("util/PinyinUtils.kt")
        val body = region(
            utils,
            "fun matches(text: String, query: String): Boolean",
            "fun matchesQuery(text: String, query: String): Boolean"
        )
        for (fragment in listOf(
            "t.contains(q)",
            "toPinyin(text).contains(q)",
            "toPinyinInitials(text)"
        )) {
            assertTrue("PinyinUtils.matches 缺路径：$fragment", body.contains(fragment))
        }
        // 首字母缓存必须真的被读写（§10.89.3 只做了 toPinyin 一半）
        assertTrue("initialsCache 未接上读写", count(utils, "initialsCache[") >= 2)
        assertGuardSensitive(
            "T1 护栏失效", body, "toPinyin(text).contains(q)", "",
            guard = { s -> listOf("t.contains(q)", "toPinyin(text).contains(q)", "toPinyinInitials(text)").all { s.contains(it) } },
        )
    }

    @Test
    fun `T2 三源拼音分支零命中必须回退服务端`() {
        val aggregator = src("backend/SearchAggregator.kt")
        val fallback = "if (localHits.isNotEmpty()) localHits else searchServer()"
        assertEquals(
            "NAS / 百度 / 本地三处引脚零命中都要回退服务端，实际命中 $fallback 的次数不对",
            3,
            count(aggregator, fallback)
        )
        // 旧形态：百度拼音分支直接 emptyList() ⇒ 没建索引就搜不到任何东西
        assertFalse(
            "百度拼音分支又回到 `else if (isPinyinQuery && isTVDevice) { emptyList() }`",
            aggregator.contains("else if (isPinyinQuery && isTVDevice)")
        )
        assertTrue(
            "拼音形态判据必须走 SearchQuery.isPinyinLike（不要内联 keyword.all）",
            aggregator.contains("val isPinyinQuery = SearchQuery.isPinyinLike(keyword)")
        )
        assertGuardSensitive(
            "T2 护栏失效", aggregator, fallback, "",
            guard = { s -> count(s, fallback) == 3 },
        )
    }

    @Test
    fun `T3 百度索引拼音匹配必须离开主线程且只对拼音形态求值`() {
        // 2026-11-29：拼音索引求值随共享搜索入口迁入 SharedSearchService
        // （界面 / 遥控 / 语音共用同一份「只对拼音形态求值 + 离开主线程」语义）。
        val svc = src("backend/search/SharedSearchService.kt")
        val block = region(
            svc,
            "val caches = if (SearchQuery.isPinyinLike(query))",
            "} else {",
        )
        assertTrue("百度索引求值没有切到 Dispatchers.Default", block.contains("withContext(Dispatchers.Default)"))
        assertTrue("百度索引只在拼音形态下求值", block.contains("baiduLocalSongsProvider(query)"))
        val vm = src("ui/viewmodel/SearchViewModel.kt")
        assertTrue("百度索引拼音匹配开关丢了", vm.contains("pinyinMatch = true"))
        assertTrue("搜索页必须走共享搜索入口", vm.contains("sharedSearchService.searchNormalized("))
        // 旧形态：直接写在实参位置 ⇒ 参数求值发生在聚合器的 withContext 之前
        assertFalse(
            "baiduLocalSongs 又写成聚合器的实参直调（主线程 3.8 万条拼音匹配）",
            vm.contains("baiduLocalSongs = nasMusicApp.baiduFileIndexCache.searchSongs(")
        )
        assertGuardSensitive(
            "T3 护栏失效", block, "withContext(Dispatchers.Default)", "",
            guard = { s -> s.contains("withContext(Dispatchers.Default)") },
        )
    }

    @Test
    fun `T4 切 Tab 不改搜索维度（统一 LIBRARY），电台必须有拼音兜底`() {
        // 2026-11-29 所有者反馈：曲库搜索「只能列出歌手，列不出包含关键词的歌曲名」。
        // 根因是按子 Tab 收窄搜索维度（专辑页 = 专辑∨歌手、艺术家页 = 仅歌手）⇒ 歌名命中
        // 被 PRECISE 阶段静默滤掉。现口径：曲库搜索恒用 SearchType.LIBRARY（歌名/歌手/专辑/路径），
        // 切 Tab 只换展示形态、不换命中集合 ⇒ 不得再重搜、不得再按 Tab 映射维度。
        val vm = src("ui/viewmodel/MainViewModel.kt")
        val select = region(vm, "fun selectLibraryTab(tab: LibraryTab)", "// --- 曲库页滚动位置记忆")
        assertFalse(
            "切 Tab 又按新维度重搜了（搜索维度必须与子 Tab 解耦）",
            select.contains("searchSongsOnServer")
        )
        val searchVm = src("ui/viewmodel/SearchViewModel.kt")
        assertTrue(
            "曲库搜索必须统一走 SearchType.LIBRARY",
            searchVm.contains("searchType = SearchType.LIBRARY")
        )
        assertFalse(
            "按 Tab 映射搜索维度的 provider 又回来了",
            searchVm.contains("libraryActiveTabProvider")
        )
        // 维度收窄的旧映射必须绝迹（ALBUM / ARTIST / SONG_NAME_ONLY 只允许留在聚合器内部实现里）
        assertFalse(
            "搜索维度又绑回子 Tab",
            searchVm.contains("SearchType.ALBUM") ||
                searchVm.contains("SearchType.ARTIST") ||
                searchVm.contains("SearchType.SONG_NAME_ONLY")
        )

        val radio = region(vm, "fun searchRadio(keyword: String)", "private fun loadRadioStations(")
        assertTrue("电台搜索没开拼音兜底", radio.contains("pinyinFallback = true"))
        val load = region(vm, "private fun loadRadioStations(", "fun playRadioStation(")
        assertTrue("电台兜底没走客户端拼音筛", load.contains("PinyinUtils.matchesQuery(station.name, query)"))
        assertTrue("电台兜底没合并去重", load.contains("(direct + fallback).distinctBy { it.uuid }"))
        // 元自检：把「切 Tab 重搜」写回后，本用例的判据（不得出现 searchSongsOnServer）必须判负。
        // ⛔ 不要对测试自己拼出来的常量做 contains —— 那是恒真式，与生产代码无关（P3-⑥，§10.432）。
        assertGuardSensitive(
            "T4 护栏失效", select,
            "_libraryActiveTab.value = tab",
            "_libraryActiveTab.value = tab; searchVM.searchSongsOnServer(keyword)",
            guard = { s -> !s.contains("searchSongsOnServer") },
        )
    }

    @Test
    fun `T5 网盘页搜索必须先查本地索引再合并服务端`() {
        val vm = src("ui/viewmodel/NetworkMusicViewModel.kt")
        val body = region(vm, "fun searchBaidu(keyword: String)", "fun clearNetdiskSearch()")
        assertTrue("网盘搜索没有本地拼音索引", body.contains("baiduIndexCache.searchSongs(keyword, pinyinMatch = true"))
        assertTrue("本地索引求值没有离开主线程", body.contains("Dispatchers.Default"))
        assertTrue("本地命中未与服务端结果合并", body.contains("mergeNetdiskSearchResults(localHits, remote)"))
        assertTrue("服务端失败时丢了本地命中", body.contains("_netdiskSearchResults.value = localHits"))
        assertGuardSensitive(
            "T5 护栏失效", body, "mergeNetdiskSearchResults(localHits, remote)", "",
            guard = { s -> s.contains("mergeNetdiskSearchResults(localHits, remote)") },
        )
    }

    private fun mainSourceFile(relativePath: String): String {
        val file = mainSourceRoot().resolve(relativePath)
        assertTrue("找不到源码文件：${file.absolutePath}", file.isFile)
        val text = file.readText(Charsets.UTF_8)
        assertTrue("源码文件读出来是空的：${file.absolutePath}", text.isNotBlank())
        return text
    }

    private fun mainSourceRoot(): File {
        val candidates = listOf(
            File("src/main/java/com/nasmusic/tv"),
            File("app/src/main/java/com/nasmusic/tv"),
            File("../app/src/main/java/com/nasmusic/tv")
        )
        val root = candidates.firstOrNull { it.isDirectory }
        assertTrue(
            "找不到源码目录（user.dir=${File("").absolutePath}）；已尝试：${candidates.joinToString { it.absolutePath }}",
            root != null
        )
        return root!!
    }
}
