package com.nasmusic.tv.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 内嵌 HTTP 服务端口分配门禁（2026-12-20）。
 *
 * 要求：6 个扫码服务的主端口在代码中集中登记（[LocalServerPorts]），
 * 每个服务独占主端口 + 专属备用段，任意两个服务的候选端口集合两两不相交。
 */
class LocalServerPortsGateTest {

    /** 端口集合两两不相交（同一份谓词同时用于正向与负向自证） */
    private fun disjoint(groups: List<Pair<String, List<Int>>>): Boolean {
        val seen = mutableMapOf<Int, String>()
        for ((name, ports) in groups) {
            if (ports.isEmpty() || ports.size != ports.distinct().size) return false
            for (p in ports) {
                if (p !in 1024..65535) return false
                val prev = seen.put(p, name)
                if (prev != null) return false
            }
        }
        return true
    }

    @Test
    fun `六个服务主端口集中登记且互不相同`() {
        val primaries = LocalServerPorts.allPrimaryPorts
        assertEquals("主端口数量应与登记服务数一致", 6, primaries.size)
        assertEquals("主端口存在重复", primaries.size, primaries.distinct().size)
        assertTrue("主端口必须在合法范围", primaries.all { it in 1024..65535 })
        assertEquals(
            "主端口表应与各 server 常量一致",
            listOf(
                LocalInputServer.DEFAULT_PORT,
                BackupTransferServer.DEFAULT_PORT,
                RemoteControlServer.DEFAULT_PORT,
                ModelTransferServer.MODEL_TRANSFER_PORT,
                PlaylistUploadServer.DEFAULT_PORT,
                ServerConfigTransferServer.DEFAULT_PORT
            ),
            primaries
        )
    }

    @Test
    fun `各服务候选端口集合两两不相交`() {
        val groups = LocalServerPorts.candidatesByService
        assertEquals("应登记 6 个服务", 6, groups.size)
        assertTrue("存在重复端口：${duplicatesOf(groups)}", disjoint(groups))
        for ((name, ports) in groups) {
            assertTrue("$name 候选端口过少：$ports", ports.size >= 2)
            assertTrue("$name 主端口不在首位：$ports", ports.first() in LocalServerPorts.allPrimaryPorts)
        }
        // 负向自证：同一份谓词喂重叠/重复/非法样本必须判负
        assertFalse(
            "护栏空转：跨服务重复未被检出",
            disjoint(listOf("A" to listOf(18080, 18086), "B" to listOf(18081, 18086)))
        )
        assertFalse("护栏空转：服务内重复未被检出", disjoint(listOf("A" to listOf(18080, 18080))))
        assertFalse("护栏空转：非法端口未被检出", disjoint(listOf("A" to listOf(80, 18080))))
    }

    private fun duplicatesOf(groups: List<Pair<String, List<Int>>>): List<Int> {
        val all = groups.flatMap { it.second }
        return all.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.toList()
    }

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    /** 同一份谓词同时用于正向与负向自证：必须先 start 再 buildUrl */
    private fun orderOk(src: String, startToken: String, urlToken: String): Boolean {
        val start = src.indexOf(startToken)
        val url = src.indexOf(urlToken)
        return start >= 0 && url >= 0 && start < url
    }

    @Test
    fun `所有扫码弹窗都必须先启动服务再取二维码 URL`() {
        val cases = listOf(
            Triple("ui/screens/TextInputDialog.kt", "server.start", "server.buildUrl("),
            Triple("ui/screens/BackupTransferDialog.kt", "server.start(", "server.buildUrl("),
            Triple("ui/screens/ModelTransferDialog.kt", "server.startServer(", "server.buildUrl("),
            Triple("ui/screens/ServerConnectScreen.kt", "configTransferServer.startServer(", "configTransferServer.buildUrl("),
            Triple(
                "ui/screens/settings/PlaylistImportUploadDialog.kt",
                "server.start(",
                "server.buildUrl("
            )
        )
        for ((relative, startToken, urlToken) in cases) {
            val src = File(repoRoot, "app/src/main/java/com/nasmusic/tv/$relative").readText(Charsets.UTF_8)
            assertTrue("$relative 必须先 start 再 buildUrl（否则备用端口不会反映到二维码）",
                orderOk(src, startToken, urlToken))
        }
        assertFalse("护栏空转：URL 在前未被检出",
            orderOk("server.buildUrl(ip)\nserver.start()", "server.start(", "server.buildUrl("))
        assertFalse("护栏空转：缺 start 未被检出",
            orderOk("server.buildUrl(ip)", "server.start(", "server.buildUrl("))
    }
}
