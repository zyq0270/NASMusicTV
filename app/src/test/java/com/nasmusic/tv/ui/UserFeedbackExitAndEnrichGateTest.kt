package com.nasmusic.tv.ui

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 2026-12-19 手机实测反馈修复门禁（问题 1 退出无反应 / 问题 3 我的页补全无反馈）。
 *
 * 问题 1 根因：退出确认曾在 IO 协程里 `withTimeout(500) { disconnect() }` 后再 `finishAffinity()`；
 * `disconnect()` 内的同步 OkHttp `execute()` 无法被 withTimeout 中断，退出被拖到 logout 返回。
 * 现行实现：`onConfirm` 只做 `stopService` + `finishAffinity` + `killProcess`，进程退出即关闭连接；
 * `disconnect()` 只留在 onDestroy 的同步清理路径。
 * 判据：`onConfirm` 块内不得出现 `withTimeout` / `disconnect()`，且按顺序含
 * `stopService(` → `finishAffinity()` → `killProcess(`。
 *
 * 问题 3 根因：`MineBranch` 只 collect `enrichProgress`，未 collect `importMessage`；
 * `playlist_enrich_done` 只在 `SettingsBranch`/`SettingsScreen` 消费 ⇒ 「我的」页点补全无完成反馈；
 * 且 `enrichPlaylist` 用 `stubs.forEach` 串行 await，`Semaphore(4)` 并发从未生效。
 */
class UserFeedbackExitAndEnrichGateTest {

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

    /** 提取 `onConfirm = { ... }` 的完整代码块（按花括号配对）。 */
    private fun onConfirmBlock(source: String): String {
        val start = source.indexOf("onConfirm = {")
        require(start >= 0) { "onConfirm block not found" }
        val braceStart = source.indexOf('{', start)
        var depth = 0
        var i = braceStart
        while (i < source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(braceStart, i + 1)
                }
            }
            i++
        }
        error("unclosed onConfirm block")
    }

    private fun exitPathNonBlocking(block: String): Boolean {
        val flat = flatten(block)
        return !flat.contains("withTimeout") &&
            !flat.contains("disconnect()") &&
            flat.contains("stopService(") &&
            flat.contains("finishAffinity()") &&
            flat.contains("killProcess(") &&
            flat.indexOf("stopService(") < flat.indexOf("finishAffinity()") &&
            flat.indexOf("finishAffinity()") < flat.indexOf("killProcess(")
    }

    @Test
    fun `退出确认路径不得 await 可能阻塞的 disconnect`() {
        val main = src("ui/MainActivity.kt")
        val block = onConfirmBlock(main)
        assertTrue(
            "onConfirm 必须先 finishAffinity 再异步 best-effort disconnect，且不得用 withTimeout 包裹",
            exitPathNonBlocking(block)
        )
        // 负自检：还原旧实现（withTimeout + finally 里 finishAffinity）必须判负
        val oldStyle = """
            onConfirm = {
                showExitConfirm.value = false
                lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    try {
                        kotlinx.coroutines.withTimeout(500) { app.backendRegistry.disconnect() }
                    } finally {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                            finishAffinity()
                            android.os.Process.killProcess(android.os.Process.myPid())
                        }
                    }
                }
            }
        """.trimIndent()
        assertFalse("护栏空转：旧串行实现仍判正", exitPathNonBlocking(onConfirmBlock(oldStyle)))
    }

    @Test
    fun `我的页必须消费补全完成消息并展示`() {
        val branch = flatten(src("ui/components/branches/MineBranch.kt"))
        assertTrue(
            "MineBranch 必须 collect playlistImportVM.importMessage",
            branch.contains("viewModel.playlistImportVM.importMessage.collectAsState")
        )
        assertTrue(
            "MineBranch 必须把 importMessage 与消费回调传给 MineScreen",
            branch.contains("playlistImportMessage = playlistImportMessage") &&
                branch.contains("onConsumePlaylistImportMessage = { viewModel.playlistImportVM.consumeImportMessage() }")
        )
        val screen = flatten(src("ui/screens/MineScreen.kt"))
        assertTrue(
            "MineScreen 必须接收并用 TransientMessageBar 展示 playlistImportMessage",
            screen.contains("playlistImportMessage: BackupMessage? = null") &&
                screen.contains("TransientMessageBar(") &&
                screen.contains("importMsg.text")
        )
        assertTrue(
            "MineScreen 必须 4s 后消费消息（与设置页同口径）",
            screen.contains("kotlinx.coroutines.delay(4000)") &&
                screen.contains("onConsumePlaylistImportMessage?.invoke()")
        )
        assertTrue(
            "补全进行中按钮必须改为「补全中…」并禁用重复点击",
            screen.contains("R.string.playlist_enrich_running") &&
                screen.contains("enabled = !enriching")
        )
    }

    @Test
    fun `手动补全必须真正并发且防重复点击`() {
        val vm = flatten(src("ui/viewmodel/PlaylistImportViewModel.kt"))
        assertTrue(
            "enrichPlaylist 必须用 coroutineScope + launch 并发执行 stub",
            vm.contains("kotlinx.coroutines.coroutineScope { stubs.forEach { stub ->") &&
                vm.contains("enrichSemaphore.withPermit")
        )
        assertTrue(
            "enrichPlaylist 必须在 launch 前同步判重并置 active 标记",
            vm.contains("synchronized(enrichLock)") &&
                vm.contains("if (current != null && current.isActive && activeEnrichPlaylistId == playlistId) return")
        )
    }
}
