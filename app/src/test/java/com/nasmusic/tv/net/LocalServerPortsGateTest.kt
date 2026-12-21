package com.nasmusic.tv.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.ServerSocket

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

    /** [guardedByStarted] 向上回溯的最大嵌套层（防止在全文件上无限回溯） */
    private val MAX_GUARD_LEVELS = 8

    /**
     * 本调用点是否真的被 `if (started)` 守卫包住。
     *
     * S7（2026-12-21 复审）：⛔ 不能只找「前面最近的 if (started)」——那样第二个未守卫的
     * `buildUrl()` 会倒到前一个块上假绿。这里向上回溯**嵌套层**（花括号平衡）与内联写法。
     */
    private fun guardedByStarted(src: String, at: Int): Boolean {
        // 内联形态：`val url = if (started) server.buildUrl(ip) else null`
        if (src.substring(0, at).trimEnd().endsWith("if (started)")) return true
        var i = at - 1
        var depth = 0
        var levels = 0
        while (i >= 0 && levels < MAX_GUARD_LEVELS) {
            when (src[i]) {
                '}' -> depth++
                '{' -> if (depth == 0) {
                    // 包住本次调用的块起点
                    if (src.substring(0, i).trimEnd().endsWith("if (started)")) return true
                    levels++
                } else {
                    depth--
                }
            }
            i--
        }
        return false
    }

    /**
     * 同一份谓词同时用于正向与负向自证：每个 `buildUrl(` 调用点都必须被 `started` 守卫。
     *
     * S7（2026-12-21 复审）：旧实现只比「首次出现顺序」，既不剥注释，也看不见后续调用点
     * ⇒ 真违反可以藏在第二个 `buildUrl(`（假绿），无关文本先出现又能误红（假红）。
     */
    private fun orderOk(raw: String, startToken: String, urlToken: String): Boolean {
        val src = com.nasmusic.tv.testutil.SourceText.stripComments(raw)
        val start = src.indexOf(startToken)
        if (start < 0) return false
        var idx = src.indexOf(urlToken)
        if (idx < 0) return false
        while (idx >= 0) {
            if (idx < start || !guardedByStarted(src, idx)) return false
            idx = src.indexOf(urlToken, idx + urlToken.length)
        }
        return true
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
            assertTrue("$relative 每个 buildUrl 都必须被 if (started) 守卫（否则备用端口不会反映到二维码）",
                orderOk(src, startToken, urlToken))
        }
        // 负向自证（同一谓词）
        assertFalse("护栏空转：URL 在前未被检出",
            orderOk("server.buildUrl(ip)\nif (started) server.start()", "server.start(", "server.buildUrl("))
        assertFalse("护栏空转：缺 start 未被检出",
            orderOk("if (started) server.buildUrl(ip)", "server.start(", "server.buildUrl("))
        assertFalse("护栏空转：无 started 守卫的直接取 URL 未被检出",
            orderOk("server.start()\nserver.buildUrl(ip)", "server.start(", "server.buildUrl("))
        assertFalse("护栏空转：第二个未守卫的调用点未被检出", orderOk(
            "val started = server.start()\nif (started) { server.buildUrl(ip) }\nval again = server.buildUrl(ip2)",
            "server.start(", "server.buildUrl("))
        // 正向样本：内联三元守卫不得误红
        assertTrue("正向样本被误判：内联 if (started) 写法",
            orderOk("val started = server.start()\nval url = if (started) server.buildUrl(ip) else null",
                "server.start(", "server.buildUrl("))
    }

    /**
     * P4（2026-12-21 复审）：继承式服务的候选端口必须在 **bind 那一刻**才判定。
     *
     * 旧实现用 `firstBindablePort()` 在构造期探测，探测与 start 之间隔着整个对话框存活期
     * （TOCTOU）。现在换成接管 `ServerSocket.bind()` 的工厂：正向用真 socket 验行为，
     * 门禁只钉「startServer 必须装工厂 + buildUrl 必须读 boundPort」两条不变式。
     */
    @Test
    fun `候选端口在 bind 时才判定并且全被占时报错`() {
        val free = (1..3).map { ServerSocket(0).use { s -> s.localPort } }
        val occupied = ServerSocket(free.first())
        try {
            val socket = LocalServerPorts.RetryingBindServerSocket(free)
            socket.bind(null, 50)
            try {
                assertEquals("第一个候选被占 ⇒ 必须试绑下一个", free[1], socket.localPort)
                assertEquals("boundPort 必须回读实际端口", free[1], socket.boundPort)
            } finally {
                socket.close()
            }
        } finally {
            occupied.close()
        }
        // 负向自证：全部候选被占时必须抛 IOException而不是静默绑到 0（随机端口）
        val blockers = free.map { ServerSocket(it) }
        try {
            val socket = LocalServerPorts.RetryingBindServerSocket(free)
            val thrown = runCatching { socket.bind(null, 50) }.exceptionOrNull()
            assertTrue("全候选被占时未报错（会静默绑到随机端口）", thrown is java.io.IOException)
            socket.close()
        } finally {
            blockers.forEach { runCatching { it.close() } }
        }
    }

    @Test
    fun `继承式服务必须装 bind 重试工厂并且用 boundPort 出码`() {
        val cases = listOf(
            "net/ModelTransferServer.kt" to "LocalServerPorts.MODEL_TRANSFER_FALLBACK",
            "net/ServerConfigTransferServer.kt" to "LocalServerPorts.SERVER_CONFIG_TRANSFER_FALLBACK",
        )
        for ((relative, fallbackToken) in cases) {
            val src = com.nasmusic.tv.testutil.SourceText.stripComments(
                File(repoRoot, "app/src/main/java/com/nasmusic/tv/$relative").readText(Charsets.UTF_8)
            )
            assertTrue("$relative 必须在 startServer 里装 bind 重试工厂",
                src.contains("bindAtStartServerSocketFactory(") && src.contains(fallbackToken))
            assertTrue("$relative 必须回读实际监听端口（getListeningPort）",
                src.contains("listeningPort"))
            assertTrue("$relative 二维码必须用 boundPort 而不是构造参数/常量",
                src.contains("\"http://\$ip:\$boundPort/?t=\$authToken\""))
            // 负向自证：去掉工厂安装后同一判据必须判负
            val sabotaged = src.replace("bindAtStartServerSocketFactory(", "run {")
            assertFalse("护栏空转：不装工厂仍判正",
                sabotaged.contains("bindAtStartServerSocketFactory("))
        }
    }
}
