package com.nasmusic.tv.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 歌单扫码上传：主端口被占时自动换备用端口（2026-12-20）。
 *
 * 电视上 18084 可能被系统服务/其它应用占用：旧实现只试主端口且失败即返回 false，
 * 弹窗只显示「服务器启动失败（端口被占）」而没有二维码。现改为依次尝试主端口 + 备用端口，
 * 且 URL 必须用实际监听端口（弹窗先 start 再 buildUrl）。
 */
class PlaylistUploadPortFallbackTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    /** 候选端口是否合法：主端口在前、去重、备用端口不得落入任何服务的主端口 */
    private fun validCandidates(ports: List<Int>, primary: Int = PlaylistUploadServer.DEFAULT_PORT): Boolean =
        ports.isNotEmpty() &&
            ports.first() == primary &&
            ports.size == ports.distinct().size &&
            ports.all { it == primary || it !in LocalServerPorts.allPrimaryPorts } &&
            ports.all { it in 1024..65535 }

    @Test
    fun `候选端口主端口在前且避开保留端口段`() {
        val ports = PlaylistUploadServer.candidatePorts()
        assertTrue("候选端口不合法：$ports", validCandidates(ports))
        assertTrue("必须包含备用端口", ports.size >= 2)
        assertTrue("必须包含 18084", ports.first() == 18084)
        assertEquals(
            "歌单上传候选端口应来自端口总表的专属段",
            LocalServerPorts.candidatePorts(
                LocalServerPorts.PLAYLIST_UPLOAD,
                LocalServerPorts.PLAYLIST_UPLOAD_FALLBACK
            ),
            ports
        )
        // 负向自证：同一份谓词喂「含保留端口 / 主端口不在首位 / 重复」的样本必须判负
        assertFalse("护栏空转：保留端口未被检出", validCandidates(listOf(18084, 18082)))
        assertFalse("护栏空转：主端口不在首位未被检出", validCandidates(listOf(18086, 18084)))
        assertFalse("护栏空转：重复端口未被检出", validCandidates(listOf(18084, 18086, 18086)))
    }

    @Test
    fun `主端口落在备用段时不重复`() {
        val ports = PlaylistUploadServer.candidatePorts(18086)
        assertTrue("自定义主端口不合法：$ports", validCandidates(ports, primary = 18086))
        assertTrue("主端口重复出现", ports.count { it == 18086 } == 1)
    }

    @Test
    fun `弹窗先启动服务器再取二维码 URL`() {
        val src = File(
            repoRoot,
            "app/src/main/java/com/nasmusic/tv/ui/screens/settings/PlaylistImportUploadDialog.kt"
        ).readText(Charsets.UTF_8)
        val startIdx = src.indexOf("server.start()")
        val urlIdx = src.indexOf("server.buildUrl(")
        assertTrue("定位串失效：找不到 server.start()", startIdx >= 0)
        assertTrue("定位串失效：找不到 server.buildUrl(", urlIdx >= 0)
        assertTrue("必须先 start 再 buildUrl（否则备用端口不会反映到二维码 URL）", startIdx < urlIdx)
    }
}
