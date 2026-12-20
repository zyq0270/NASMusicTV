package com.nasmusic.tv.testutil

import java.util.concurrent.TimeUnit

/**
 * 源码门禁共用的 Python 3 解释器探测（2026-12-20 复审 M14）。
 *
 * 旧实现先 `readText()` 再 `waitFor(20s)`：解释器挂起时读取管道会无限阻塞，
 * 超时形同虚设。这里先限时等待，再读取输出，并统一校验 `Python 3` 与
 * Windows 的 `py` launcher。
 */
object PythonCommandProbe {

    fun findPython3Command(): String? {
        for (command in listOf("py", "python", "python3")) {
            var process: Process? = null
            try {
                process = ProcessBuilder(command, "--version").redirectErrorStream(true).start()
                if (!process.waitFor(20, TimeUnit.SECONDS)) {
                    process.destroyForcibly()
                    continue
                }
                val version = process.inputStream.bufferedReader().use { it.readText() }.trim()
                if (process.exitValue() == 0 && version.contains("Python 3")) return command
            } catch (_: Exception) {
                // 试下一个解释器
            } finally {
                process?.takeIf { it.isAlive }?.destroyForcibly()
            }
        }
        return null
    }
}
