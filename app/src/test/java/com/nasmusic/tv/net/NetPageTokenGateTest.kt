package com.nasmusic.tv.net

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * D1（2026-12-20 全量复审）：扫码页的**每个**请求都必须回传一次性 token。
 *
 * ## 为什么
 *
 * [LocalServerAuth] 只认 query `t=` 或 Cookie `auth=`。两条 Cookie 路径都不可靠：
 * - 部分手机浏览器（含小米自带）不给「IP 站点」存 Cookie ⇒ 扫码后提交必 403；
 * - Cookie 名统一 `auth` 且按 domain 不区分端口 ⇒ 先后扫两个服务时后者覆盖前者。
 *
 * 所以页面必须把二维码 URL 里的 token 用 `apiUrl(...)` 带进每个 fetch / xhr 请求。
 * 本门禁扫 `net/` 目录下全部 Kotlin 源码里的请求 URL：**直接写字面量**即判红。
 *
 * 扫前先剥注释（[SourceText.stripComments]），注释里的示例不参与判定。
 */
class NetPageTokenGateTest {

    @Test
    fun `scan pages must route every request through apiUrl`() {
        val dir = netSourceDir()
        val files = dir.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.toList()
        assertTrue("net/** 下应有 Kotlin 源（路径可能已变）", files.isNotEmpty())

        var requestHits = 0
        val bad = files.flatMap { f ->
            val src = SourceText.stripComments(f.readText())
            requestHits += requestCount(src)
            rawRequestUrls(src).map { line -> "${f.name}: $line" }
        }

        assertTrue(
            "net/** 下没扫到任何 fetch/xhr.open：门禁谓词可能已失效（被改名绕过）",
            requestHits > 0,
        )
        assertTrue(
            "扫码页请求未带 token（必须用 apiUrl(...) 包住 URL，否则不支持 IP 站点 Cookie 的浏览器上全线 403）：\n" +
                bad.joinToString("\n"),
            bad.isEmpty(),
        )
        assertTrue(
            "helper 必须注入到每个扫码页（[NetPageToken.JS] 缺失 ⇒ 页面里的 apiUrl 未定义）",
            files.filter { it.name != "NetPageToken.kt" && it.readText().contains("fetch(") }
                .all { it.readText().contains("NetPageToken.JS") || it.readText().contains("function apiUrl(") },
        )

        // 负向自证（同一谓词）：裸 fetch / 裸 xhr.open 必须被识别
        assertTrue(
            "负向自证失败：裸 fetch 未被识别",
            rawRequestUrls("fetch('/api/upload?name='+encodeURIComponent(f.name),{method:'POST',body:blob})")
                .isNotEmpty(),
        )
        assertTrue(
            "负向自证失败：裸 xhr.open 未被识别",
            rawRequestUrls("xhr.open('POST','/api/upload',true);").isNotEmpty(),
        )
        // 正向样本：包了 apiUrl 不得误红
        assertTrue(
            "正向样本被误判",
            rawRequestUrls("fetch(apiUrl('/api/upload'),{method:'POST',body:blob})").isEmpty() &&
                rawRequestUrls("xhr.open('POST',apiUrl('/api/upload'),true);").isEmpty(),
        )
    }

    /** 单一谓词：返回**直接写字面量 URL** 的请求行（fetch / xhr.open 第二参） */
    private fun rawRequestUrls(src: String): List<String> {
        val hits = mutableListOf<String>()
        Regex("""fetch\(\s*['"]""").findAll(src).forEach { m ->
            hits += lineAt(src, m.range.first)
        }
        Regex("""\.open\(\s*['"][A-Za-z]+['"]\s*,\s*['"]""").findAll(src).forEach { m ->
            hits += lineAt(src, m.range.first)
        }
        return hits
    }

    private fun requestCount(src: String): Int =
        Regex("""fetch\(""").findAll(src).count() + Regex("""\.open\(""").findAll(src).count()

    private fun lineAt(src: String, index: Int): String {
        val start = src.lastIndexOf('\n', index).let { if (it < 0) 0 else it + 1 }
        val end = src.indexOf('\n', index).let { if (it < 0) src.length else it }
        return src.substring(start, end).trim()
    }

    private fun netSourceDir(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            val a = File(dir, "app/src/main/java/com/nasmusic/tv/net")
            if (a.isDirectory) return a
            val b = File(dir, "src/main/java/com/nasmusic/tv/net")
            if (b.isDirectory) return b
            dir = dir.parentFile
        }
        throw AssertionError("找不到 net 源码目录（user.dir=${File("").absolutePath}）")
    }
}
