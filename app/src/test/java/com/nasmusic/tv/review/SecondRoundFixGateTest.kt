package com.nasmusic.tv.review

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第二轮审查 19 项修复的源码门禁（不依赖 Gradle 插件；只做静态源码判据）。
 *
 * 约定（项目长期口径）：每条判据写成**不变式谓词**，正向喂当前源码、负向喂同一谓词的
 * 反例；⛔ 不在负向样本里复制另一套逻辑，否则门禁空转。扫描 Kotlin 前统一剥注释。
 */
class SecondRoundFixGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private fun src(rel: String): String =
        File(repoRoot, rel).readText(Charsets.UTF_8)

    private fun kt(rel: String): String =
        SourceText.stripComments(src("app/src/main/java/com/nasmusic/tv/$rel"))

    private fun region(code: String, start: String, end: String): String {
        val a = code.indexOf(start)
        if (a < 0) return ""
        val b = code.indexOf(end, a + start.length)
        return if (b < 0) code.substring(a) else code.substring(a, b)
    }

    private fun count(haystack: String, needle: String): Int {
        var n = 0
        var i = haystack.indexOf(needle)
        while (i >= 0) {
            n++
            i = haystack.indexOf(needle, i + needle.length)
        }
        return n
    }

    // ── H1 / H2 / H3 / M1 ─────────────────────────────────────────────

    private fun clearCancelsInflight(src: String): Boolean {
        val r = region(SourceText.stripComments(src), "fun clearAllDownloads()", "fun deleteDownload(")
        return r.contains("songDownloadManager.clearAll()") && !r.contains("repo.deleteAll()")
    }

    @Test
    fun `H1 清空下载必须走带取消的 manager clearAll`() {
        assertTrue("clearAllDownloads 未调用带 cancelGeneration 的 clearAll()",
            clearCancelsInflight(src("app/src/main/java/com/nasmusic/tv/ui/viewmodel/DownloadViewModel.kt")))
        val broken = "fun clearAllDownloads() { repo.deleteAll() } fun deleteDownload() {}"
        assertFalse("负向自证失败：仅删库的样本被误判为已修复", clearCancelsInflight(broken))
    }

    private fun deleteClearsMap(src: String): Boolean {
        val r = region(SourceText.stripComments(src), "fun deleteDownload(", "private val _message")
        return r.contains("songDownloadManager.delete(entity.songKey)") &&
            !r.contains("repo.delete(entity.songKey)")
    }

    @Test
    fun `H2 删除单曲必须清内存 downloadStates`() {
        assertTrue("deleteDownload 未走 manager.delete()，内存 Map 仍会留幽灵 Completed",
            deleteClearsMap(src("app/src/main/java/com/nasmusic/tv/ui/viewmodel/DownloadViewModel.kt")))
        val broken = "fun deleteDownload() { repo.delete(entity.songKey) } private val _message = null"
        assertFalse("负向自证失败：只删库的样本被误判为已修复", deleteClearsMap(broken))
    }

    private fun localPathFallback(src: String): Boolean {
        val r = region(SourceText.stripComments(src), "fun Map<String, DownloadState>.stateOfSong", "fun isDownloadableSong")
        return r.contains("song.isLocalSong") && r.contains("st.path == localPath")
    }

    @Test
    fun `H3 下载 tab 必须能按落盘路径命中 Completed`() {
        assertTrue("stateOfSong 缺 isLocalSong 的路径兜底，下载 tab 删除按钮不可达",
            localPathFallback(src("app/src/main/java/com/nasmusic/tv/backend/download/model/DownloadKeys.kt")))
        val broken = "fun Map<String, DownloadState>.stateOfSong(song: Song): DownloadState { return None } fun isDownloadableSong() = true"
        assertFalse("负向自证失败：无路径兜底样本被误判为已修复", localPathFallback(broken))
    }

    private fun keySetRefresh(src: String): Boolean {
        val code = SourceText.stripComments(src)
        val a = code.indexOf("var lastCompletedKeys")
        if (a < 0) return false
        val r = code.substring(a, (a + 1400).coerceAtMost(code.length))
        return r.contains("filterValues") && r.contains("keys.toSet()") && !r.contains("lastCompletedCount")
    }

    @Test
    fun `M1 下载完成刷新必须用 Completed 键集合而非计数高水位`() {
        assertTrue("仍用 lastCompletedCount 高水位：清空后再下载不会刷新",
            keySetRefresh(src("app/src/main/java/com/nasmusic/tv/ui/viewmodel/MainViewModel.kt")))
        val broken = "var lastCompletedCount = 0; if (count > lastCompletedCount) { refresh() }"
        assertFalse("负向自证失败：高水位样本被误判为已修复", keySetRefresh(broken))
    }

    // ── H4 / M2 / M3 ──────────────────────────────────────────────────

    private fun coverBudgetInterleaved(src: String): Boolean {
        val r = region(SourceText.stripComments(src), "private suspend fun searchNetworkCover", "fun researchLyricsAndCover")
        // 2026-12-20（第三轮 H1 修复）：循环从 `for ((title, artist) in queries)` 改为
        // `queries.forEachIndexed` 并按剩余预算动态分配 —— 判据随之升级，但保持原意图：
        // Meting 阶段有独立封顶，且 iTunes 与 Meting 在**同一个变体循环体内**交叉执行。
        val block = braceBlockRange(r, "queries.forEachIndexed") ?: return false
        val meting = r.indexOf("meting.searchCoverUrl")
        val itunes = r.indexOf("itunes.searchTrack")
        return r.contains("withTimeoutOrNull(metingBudget)") &&
            meting > 0 && itunes > meting &&
            meting in block && itunes in block &&
            count(r, "for ((title, artist) in queries)") == 0 &&
            count(r, "ITUNES_STAGE_TIMEOUT_MS") >= 2
    }

    /** 从 [startMarker] 后第一个 `{` 起做括号配平，返回块体（含花括号）在字符串中的范围。 */
    private fun braceBlockRange(code: String, startMarker: String): IntRange? {
        val start = code.indexOf(startMarker)
        if (start < 0) return null
        val begin = code.indexOf('{', start)
        if (begin < 0) return null
        var depth = 0
        var i = begin
        while (i < code.length) {
            when (code[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return begin..i
                }
            }
            i++
        }
        return null
    }

    @Test
    fun `H4 封面兜底必须按变体交叉且 Meting 阶段单独封顶`() {
        assertTrue("Meting 全变体循环仍在 iTunes 之前 / 缺阶段封顶，兜底恒失效",
            coverBudgetInterleaved(src("app/src/main/java/com/nasmusic/tv/ui/viewmodel/MainViewModel.kt")))
        val broken = """
            private suspend fun searchNetworkCover(song: Song): String? {
                for ((title, artist) in queries) { meting.searchCoverUrl(title, artist) }
                for ((title, artist) in queries) { itunes.searchTrack(title, artist) }
            }
            fun researchLyricsAndCover() {}
        """.trimIndent()
        assertFalse("负向自证失败：两段式循环样本被误判为已修复", coverBudgetInterleaved(broken))
    }

    private fun lyricsGenerationGuard(src: String): Boolean {
        val code = SourceText.stripComments(src)
        val start = "private fun loadLyricsForCurrentSong()"
        val end = "fun getCoverCandidates"
        // L2：两个锚都必须真实存在；region 原先终止锚写成 private fun，静默延到文件尾。
        if (!code.contains(start) || !code.contains(end)) return false
        val r = region(code, start, end)
        return r.contains("val loadGeneration = lyricsSwitchGeneration") &&
            r.contains("playerVM.playerState.value.currentSong?.id == loadSongId") &&
            count(r, "loadStillCurrent()") >= 6
    }

    @Test
    fun `M2 歌词加载写回必须做 generation 加 songId 双比对`() {
        assertTrue("loadLyricsJob 仍无代际校验，旧歌结果会覆盖新歌",
            lyricsGenerationGuard(src("app/src/main/java/com/nasmusic/tv/ui/viewmodel/MainViewModel.kt")))
        val broken = "lyricsLoadJob?.cancel(); _currentLyrics.value = lyrics; _networkCoverUrl.value = url"
        assertFalse("负向自证失败：无代际校验样本被误判为已修复", lyricsGenerationGuard(broken))
    }

    private fun coverHealthSeparated(health: String, api: String): Boolean {
        val h = SourceText.stripComments(health)
        val a = SourceText.stripComments(api)
        return h.contains("coverStreak") && h.contains("coverCooldownUntil") &&
            a.contains("buildEndpointFallbackOrder(baseUrl, coverPurpose = true)") &&
            a.contains("markSuccess(endpoint, coverPurpose = true)")
    }

    @Test
    fun `M3 封面链必须用独立健康桶且只在拿到封面时 markSuccess`() {
        assertTrue("无 pic 端点仍污染通用健康桶或仍无条件 markSuccess",
            coverHealthSeparated(
                src("app/src/main/java/com/nasmusic/tv/backend/network/MetingEndpointHealth.kt"),
                src("app/src/main/java/com/nasmusic/tv/backend/network/MetingApiService.kt")))
        assertFalse("负向自证失败：无独立桶样本被误判为已修复",
            coverHealthSeparated("class H { val streak = 1 }", "buildEndpointFallbackOrder(baseUrl)"))
    }

    // ── UI：M4-M6 / L1 / L2 ───────────────────────────────────────────

    @Test
    fun `M4 歌单卡片与按钮必须做 TV 焦点门控`() {
        val code = kt("ui/screens/MineScreen.kt")
        // 两处新增门控：PlaylistCard 与 PlaylistActionButton（导入语句不带 ()，不计入）。
        val predicate = { s: String -> count(s, "shouldShowFocusVisuals()") >= 2 }
        assertTrue("MineScreen 焦点门控不足（卡片/按钮仍会触摸后残留焦点环）", predicate(code))
        assertFalse("负向自证失败：无门控样本被误判为已修复", predicate("isRowFocused = state.hasFocus"))
    }

    private fun downloadsFavoriteSource(src: String): Boolean {
        val code = SourceText.stripComments(src)
        val r = region(code, "private fun DownloadsTabContent(", "private fun PlaylistsTabContent(")
        return r.contains("favoriteIds: Set<String>") && r.contains("song.id in favoriteIds") &&
            !r.contains("isFavorited = false")
    }

    @Test
    fun `H5 下载 tab 收藏状态必须来自真实收藏集合`() {
        assertTrue("下载 tab 仍硬编码 isFavorited = false",
            downloadsFavoriteSource(src("app/src/main/java/com/nasmusic/tv/ui/screens/MineScreen.kt")))
        assertFalse("负向自证失败：硬编码样本被误判为已修复",
            downloadsFavoriteSource("fun DownloadsTabContent() { Row(isFavorited = false) } fun PlaylistsTabContent() {}"))
    }

    private fun staleTestResultCleared(src: String): Boolean {
        val code = SourceText.stripComments(src)
        val r = region(code, "fun ServerConnectScreen(", "@Composable")
        return !code.contains("onBaseUrlChange") &&
            r.contains("InputField.BASE_URL -> {") && r.contains("testStatus = \"\"") &&
            count(r, "backendType = type; testStatus = \"\"") >= 2
    }

    @Test
    fun `M5 地址与后端类型变更必须清掉旧连接测试结果`() {
        assertTrue("onBaseUrlChange 死参数未删或地址/类型变更未清 testStatus",
            staleTestResultCleared(src("app/src/main/java/com/nasmusic/tv/ui/screens/ServerConnectScreen.kt")))
        assertFalse("负向自证失败：未清状态样本被误判为已修复",
            staleTestResultCleared("fun ServerConnectScreen() { onBaseUrlChange = {} } @Composable"))
    }

    @Test
    fun `M6 竖屏来源下拉必须注册 BACK 守卫`() {
        val code = kt("ui/screens/NowPlayingScreen.kt")
        val predicate = { s: String -> s.contains("RegisterDialogBackHandler { showSourceMenu = false }") }
        assertTrue("来源下拉无 BACK 守卫，返回键会退页/弹退出确认", predicate(code))
        assertFalse("负向自证失败：无守卫样本被误判为已修复",
            predicate("if (showSourceMenu) { Column {} }"))
    }

    @Test
    fun `L1 首页死回调已从签名与调用方一并移除`() {
        val home = kt("ui/screens/HomeScreen.kt")
        val branch = kt("ui/components/branches/HomeBranch.kt")
        val predicate = { a: String, b: String ->
            !a.contains("onPlayAlbum") && !a.contains("onNavigateToLibrary") &&
                !a.contains("onNavigateToSearch") && !b.contains("onPlayAlbum =") &&
                !b.contains("onNavigateToLibrary =") && !b.contains("onNavigateToSearch =")
        }
        assertTrue("首页仍保留无任何消费方的死回调", predicate(home, branch))
        assertFalse("负向自证失败：保留死回调样本被误判为已修复",
            predicate("fun HomeScreen(onPlayAlbum: (Album) -> Unit) {}", "HomeScreen(onPlayAlbum = {})"))
    }

    @Test
    fun `L2 封面加载失败必须回退音乐符号`() {
        val code = kt("ui/components/common/CoverImage.kt")
        // Coil 2.5.0 源码级核实：error 是 Painter?；onLoading/onSuccess/onError 与非 composable
        // 的 onState 回调都只能翻状态，♪ 必须由组合上下文里的独立 Box 覆盖层绘制。
        val predicate = { s: String ->
            s.contains("onError = { _ -> loadFailed = true }") &&
                s.contains("onSuccess = { _ -> loadFailed = false }") &&
                s.contains("if (loadFailed) {") &&
                s.contains("private fun CoverFallbackGlyph(") &&
                !s.contains("error = {") && !s.contains("onState = {")
        }
        assertTrue("CoverImage 只有空 URL 分支有 ♪，加载失败仍是灰块", predicate(code))
        assertFalse("负向自证失败：无 error 分支样本被误判为已修复",
            predicate("AsyncImage(model = coverUrl)"))
    }

    // ── E59：M7 / L3-L5 ───────────────────────────────────────────────

    @Test
    fun `M7 resize 后必须重放画质降档`() {
        // BRIDGE_JS 是 Kotlin 原始字符串，直接用原文扫描，避免 stripComments 误判 raw string。
        val code = src("app/src/main/java/com/nasmusic/tv/visualizer/forest/ForestCabinWebView.kt")
        val predicate = { s: String -> s.contains("window.addEventListener('resize', function(){ applyQuality(S.quality); });") }
        assertTrue("页面 V1() 的 resize 会把 MEDIUM/LOW 像素比冲掉", predicate(code))
        assertFalse("负向自证失败：无 resize 重放样本被误判为已修复",
            predicate("function applyQuality(q){ R.setPixelRatio(ratio); }"))
    }

    private fun bridgeTimingSafe(src: String): Boolean {
        val r = region(src, "private val readyPoll", "private val audioPump")
        val injectCall = r.indexOf("evaluateJavascript(BRIDGE_JS)")
        val markInjected = r.indexOf("injected = true")
        // P3（2026-12-21 复审）：注入成功后轮询降到 READY_KEEPALIVE_MS（终身 10Hz 在低算力
        // 电视上是可量化的开销）。本判据要守的是「Runnable 自行 postDelayed、不依赖
        // evaluateJavascript 回调」这个时序不变式，而非具体周期常量 ⇒ 改为同时要求两个周期
        // 都出现在自调度表达式里（旧样本依旧判负）。
        return injectCall >= 0 && markInjected > injectCall &&
            r.contains("handler.postDelayed(this,") &&
            r.contains("READY_POLL_MS") && r.contains("READY_KEEPALIVE_MS") &&
            src.contains("private val fadeInRetry") && src.contains("override fun onAttachedToWindow()")
    }

    @Test
    fun `L3-L5 桥接注入轮询与淡入时序必须自洽`() {
        val code = src("app/src/main/java/com/nasmusic/tv/visualizer/forest/ForestCabinWebView.kt")
        assertTrue("injected 早于 BRIDGE_JS / 轮询依赖回调 / fadeIn 未 attach 直接放弃",
            bridgeTimingSafe(code))
        assertFalse("负向自证失败：旧时序样本被误判为已修复",
            bridgeTimingSafe("injected = true; evaluateJavascript(BRIDGE_JS) {}"))
    }

    // ── 工具链：M8 / L6 ───────────────────────────────────────────────

    private fun jsonExportSafe(script: String): Boolean {
        return script.contains("def json_row(key, row)") &&
            script.contains("json_row(k, row) for row in vv") &&
            script.contains("\"raw\": raw") &&
            !script.contains("for f, l, v, c, _ in vv")
    }

    @Test
    fun `M8-L6 审计脚本 JSON 必须按 key 解包并保留完整 raw`() {
        assertTrue("symbols_xml 四元组仍用五变量解包 / raw 被丢弃",
            jsonExportSafe(src("scripts/audit_ui_token_drift.py")))
        assertFalse("负向自证失败：旧解包样本被误判为已修复",
            jsonExportSafe("json.dump({k: [{'code': c[:120]} for f, l, v, c, _ in vv] for k, vv in data.items()})"))
    }
}
