package com.nasmusic.tv.backend.network.baidu

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 百度侧车封面/歌词网络失败不得上抛崩溃（2026-12-19 真机 E|CRASH 修复门禁）。
 *
 * 根因：`BaiduPanApi.executeWithErrno()` 在网络失败时抛 `IOException`
 * （日志：`baidu listDir network failure (errno=-101)`），
 * `BaiduCoverProvider.findSidecarCover()` 未捕获 ⇒ `AlbumCoverResolver.resolveCovers()`
 * ⇒ `MainViewModel.resolveAlbumCoversAsync()` 的 `viewModelScope.launch`
 * 冒出成为主线程未捕获异常 ⇒ 进程直接退出（`StandaloneCoroutine, Dispatchers.Main.immediate`）。
 *
 * 判据：
 * 1. `BaiduCoverProvider.findSidecarCover` 的 `api.listDir` 必须 try/catch 并降级 null；
 *    公共入口 `getCover` / `findSidecarCoverOnly` / `extractApicOnly` 也整体兜底。
 * 2. `BaiduLyricsProvider.findSidecarLrc` 的 `api.listDir` 同样不得上抛。
 * 3. `MainViewModel` 的两个封面解析 `viewModelScope.launch` 必须带 `coverResolveExceptionHandler`
 *    （只记日志 + 不吞 CancellationException）。
 */
class BaiduCoverResolveExceptionGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private fun src(relativePath: String): String =
        SourceText.stripComments(
            File(repoRoot, "app/src/main/java/com/nasmusic/tv/$relativePath").readText(Charsets.UTF_8)
        )

    private fun flatten(text: String): String = text.replace(Regex("\\s+"), " ")

    private fun findSidecarCoverGuarded(source: String): Boolean {
        val flat = flatten(source)
        return flat.contains("val dirResult = try { api.listDir(parentDir, limit = BaiduNetdiskConfig.PAGE_SIZE) }") &&
            flat.contains("catch (e: Exception) { e.rethrowIfCancellation() AppLog.w(TAG, \"findSidecarCover listDir failed") &&
            flat.contains("return null")
    }

    private fun findSidecarLrcGuarded(source: String): Boolean {
        val flat = flatten(source)
        return flat.contains("val dirResult = try { api.listDir(parentDir, limit = BaiduNetdiskConfig.PAGE_SIZE) }") &&
            flat.contains("catch (e: Exception) { e.rethrowIfCancellation() AppLog.w(TAG, \"findSidecarLrc listDir failed") &&
            flat.contains("return null")
    }

    @Test
    fun `百度侧车封面 listDir 网络失败必须降级为 null`() {
        val cover = src("backend/network/baidu/BaiduCoverProvider.kt")
        assertTrue("findSidecarCover 必须兜住 api.listDir 的 IOException", findSidecarCoverGuarded(cover))
        val flat = flatten(cover)
        // 公共入口整体兜底，防止内层未来新增未捕获调用点
        // 注意：src() 已剥注释 ⇒ 签名必须取剥注释后仍存在的代码文本
        assertTrue("getCover 必须整体 try/catch", flat.contains("suspend fun getCover") &&
            flat.contains("try { path?.let { findSidecarCover(it) }?.let { return@withContext it }") &&
            flat.contains("getCover failed for fsId="))
        assertTrue("findSidecarCoverOnly 必须整体 try/catch",
            flat.contains("findSidecarCoverOnly failed:") && flat.contains("extractApicOnly failed for fsId="))
        // 负自检：去掉 try 包装后同一判据必须判负
        val sabotaged = cover.replace(
            "val dirResult = try {",
            "val dirResult = run {"
        )
        assertFalse("护栏空转：未包 try 的 listDir 仍判正", findSidecarCoverGuarded(sabotaged))
    }

    @Test
    fun `百度侧车歌词 listDir 网络失败必须降级为 null`() {
        val lyrics = src("backend/network/baidu/BaiduLyricsProvider.kt")
        assertTrue("findSidecarLrc 必须兜住 api.listDir 的 IOException", findSidecarLrcGuarded(lyrics))
        val sabotaged = lyrics.replace(
            "val dirResult = try {",
            "val dirResult = run {"
        )
        assertFalse("护栏空转：未包 try 的 listDir 仍判正", findSidecarLrcGuarded(sabotaged))
    }

    @Test
    fun `MainViewModel 封面解析协程必须带异常处理器且不吞取消`() {
        val vm = flatten(src("ui/viewmodel/MainViewModel.kt"))
        assertTrue(
            "resolveAlbumCoversAsync 的 launch 必须带 coverResolveExceptionHandler",
            vm.contains("coverResolveJob = viewModelScope.launch(coverResolveExceptionHandler) {")
        )
        assertTrue(
            "resolveArtistCoversAsync 的 launch 必须带 coverResolveExceptionHandler",
            vm.contains("artistCoverResolveJob = viewModelScope.launch(coverResolveExceptionHandler) {")
        )
        assertTrue(
            "处理器必须记录错误日志（AppLog.e）而非静默吞掉",
            vm.contains("coverResolveExceptionHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, e ->") &&
                vm.contains("AppLog.e(\"NASMusic\", \"cover resolve failed:") &&
                vm.contains("if (e is kotlinx.coroutines.CancellationException) return@CoroutineExceptionHandler")
        )
        // 负自检：去掉 handler 实参后判据必须判负
        val stripped = vm.replace("viewModelScope.launch(coverResolveExceptionHandler)", "viewModelScope.launch")
        assertFalse(
            "护栏空转：不带 handler 的 launch 仍判正",
            stripped.contains("coverResolveJob = viewModelScope.launch(coverResolveExceptionHandler) {")
        )
    }
}
