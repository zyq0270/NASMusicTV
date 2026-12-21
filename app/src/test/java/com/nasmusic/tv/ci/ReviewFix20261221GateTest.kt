package com.nasmusic.tv.ci

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 2026-12-21 复审修复的门禁（P2 / P3 / 次要 8）。
 *
 * 与同目录其它 gate 一样：**正向判据、负向自证、正向样本共用同一个谓词**，
 * 否则护栏会空转（`BaiduCoverResolveExceptionGateTest` 的教训）。
 */
class ReviewFix20261221GateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private fun flat(relative: String): String =
        SourceText.stripComments(File(repoRoot, "app/src/main/java/com/nasmusic/tv/$relative").readText(Charsets.UTF_8))
            .replace(Regex("\\s+"), " ")

    // ── P2：取消信号不得在封面链被吞 ────────────────────────────────────────

    /** 同一谓词：给定源码文本，`resolveAlbumCoverUrl` 的两个 catch 是否都先重抛取消 */
    private fun coverWriterRethrowsCancel(src: String): Boolean {
        // ⚠️ 必须先压空白：catch 体首行可能是被剥掉注释后留下的空行
        val flat = src.replace(Regex("\\s+"), " ")
        val body = flat.substringAfter("private suspend fun resolveAlbumCoverUrl")
            .substringBefore("private fun fetchBytes")
        if (body.isBlank() || body == flat) return false
        val catches = Regex("""catch \(e: Exception\) \{""").findAll(body).count()
        val rethrows = Regex("""catch \(e: Exception\) \{ e.rethrowIfCancellation\(\)""").findAll(body).count()
        return catches > 0 && catches == rethrows
    }

    @Test
    fun `封面链的 catch 必须先重抛取消信号`() {
        val src = SourceText.stripComments(
            File(repoRoot, "app/src/main/java/com/nasmusic/tv/backend/download/CoverFileWriter.kt").readText(Charsets.UTF_8)
        )
        assertTrue(
            "resolveAlbumCoverUrl 吞掉 CancellationException ⇒ 「清空下载」后封面链继续打 iTunes/取字节",
            coverWriterRethrowsCancel(src)
        )
        // fetchBytes 走 runCatching：同样必须把取消透出去
        assertTrue("fetchBytes 必须 onFailure 重抛取消", src.replace(Regex("\\s+"), " ")
            .contains("}.onFailure { it.rethrowIfCancellation() }.getOrNull()"))
        // 负向自证：去掉一处 rethrow 后同一谓词必须判负
        val sabotaged = src.replace("e.rethrowIfCancellation()\n            AppLog.w(TAG, \"itunes cover failed", "AppLog.w(TAG, \"itunes cover failed")
        assertFalse("护栏空转：少一处 rethrow 仍判正", coverWriterRethrowsCancel(sabotaged))
        // 正向样本：完全没 catch 的文本不得被当成通过
        assertFalse("护栏空转：无 catch 也判正", coverWriterRethrowsCancel("fun x() = 1"))
    }

    // ── P3：E59 注入成功后不得再 10Hz 轮询 / 重复启动淡入动画 ──────────────────

    @Test
    fun `林溪木屋注入成功后必须降频并且淡入不重复启动`() {
        val src = flat("visualizer/forest/ForestCabinWebView.kt")
        assertTrue("注入成功后的轮询必须降到 keepalive 周期（旧实现终身 10Hz，与推帧叠加成每秒 20 次 JS 往返）",
            src.contains("if (injected) READY_KEEPALIVE_MS else READY_POLL_MS"))
        assertTrue("必须定义 keepalive 周期常量且明显慢于快轮询", src.contains("const val READY_KEEPALIVE_MS = 2_000L"))
        assertTrue("fadeIn 必须在全透明时直接返回", src.contains("if (alpha >= FULLY_OPAQUE) return"))
        assertTrue("置 alpha = 0f 前必须取消在途淡入动画",
            src.contains("cancelFadeAnimation() alpha = 0f"))
        assertTrue("stop() 也必须取消动画",
            src.contains("cancelFadeAnimation() try {"))
        // 负向自证：回到终身快轮询必须判负
        val sabotaged = src.replace("if (injected) READY_KEEPALIVE_MS else READY_POLL_MS", "READY_POLL_MS")
        assertFalse("护栏空转：改回固定快轮询仍判正", sabotaged.contains("if (injected) READY_KEEPALIVE_MS else READY_POLL_MS"))
        // 负向自证：去掉 alpha 保护必须判负
        assertFalse("护栏空转：去掉 alpha 阈值仍判正",
            src.replace("if (alpha >= FULLY_OPAQUE) return", "").let { it.contains("if (alpha >= FULLY_OPAQUE) return") })
    }

    // ── 次要 8：退出路径不得再 await 阻塞网络 ────────────────────────────────

    @Test
    fun `退出确认不得在关键路径等待后端断开`() {
        val src = flat("ui/MainActivity.kt")
        val exit = src.substringAfter("showExitConfirm.value = false").substringBefore("onDismiss =")
        assertFalse("退出路径禁止再 await disconnect()（adapter.logout 是同步 execute，withTimeout 切不断）",
            exit.contains("disconnect()"))
        assertTrue("退出必须停服务 + finish + kill 三件套齐备",
            exit.contains("stopService(") && exit.contains("finishAffinity()") && exit.contains("killProcess("))
        // 负向自证：把 disconnect 塞回退出路径，同一判据必须判负
        val sabotaged = exit.replace("runCatching { stopService(", "runCatching { app.backendRegistry.disconnect() }; runCatching { stopService(")
        assertTrue("护栏空转：塞回 disconnect 仍判正",
            sabotaged.contains("disconnect()") && !exit.contains("disconnect()"))
    }
}
