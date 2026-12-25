package com.nasmusic.tv.util

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/**
 * §10.487：SDK 22 老电视补根库门禁。
 *
 * 锁四件事：
 * 1. `assets/legacy-tls-cacerts.pem` 内嵌 44 张现代公共根（ISRG X1/X2、GTS R1–R4 等），
 *    且都能被标准 X.509 CertificateFactory 解析；
 * 2. 信任管理器是「系统默认 CA + 内嵌根包」**并集**，不放宽主机名、不做 TrustAll；
 * 3. `NasMusicApp.onCreate` 在任何 OkHttpClient 构造前安装补根；
 * 4. 全 app 公网客户端（含 WeatherApi）一律走 `LegacyTlsTrust.newBuilder()`，不留裸
 *    `OkHttpClient.Builder()`。
 */
class LegacyTlsTrustGateTest {

    private fun repoFile(relativePath: String): File {
        for (base in listOf("", "..")) {
            val f = File(base, relativePath)
            if (f.isFile) return f
        }
        assertTrue("找不到文件：$relativePath", false)
        throw AssertionError("unreachable")
    }

    private fun mainKt(relativePath: String): String =
        repoFile("app/src/main/java/com/nasmusic/tv/$relativePath").readText(Charsets.UTF_8)

    private fun stripComments(src: String): String =
        src.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("//[^\\n]*"), "")

    @Test
    fun `内嵌根包包含 44 张可解析的现代公共根`() {
        val pem = repoFile("app/src/main/assets/legacy-tls-cacerts.pem").readText(Charsets.UTF_8)
        val begin = "-----BEGIN CERTIFICATE-----"
        val end = "-----END CERTIFICATE-----"
        val count = pem.split(begin).size - 1
        assertTrue("内嵌根证书数量不足（$count < 44）", count >= 44)
        assertTrue("BEGIN/END 不成对", pem.split(begin).size == pem.split(end).size)

        val factory = CertificateFactory.getInstance("X.509")
        val subjects = ArrayList<String>()
        var cursor = 0
        while (true) {
            val from = pem.indexOf(begin, cursor)
            if (from < 0) break
            val to = pem.indexOf(end, from + begin.length)
            if (to < 0) break
            val base64 = pem.substring(from + begin.length, to).replace(Regex("\\s"), "")
            val cert = factory.generateCertificate(
                ByteArrayInputStream(java.util.Base64.getDecoder().decode(base64))
            ) as X509Certificate
            subjects.add(cert.subjectX500Principal.name)
            cursor = to + end.length
        }
        assertTrue("解析出的证书数不足 44（${subjects.size}）", subjects.size >= 44)
        for (must in listOf("ISRG Root X1", "ISRG Root X2", "GTS Root R1", "Amazon Root CA 1")) {
            assertTrue("根包缺少 $must", subjects.any { it.contains(must) })
        }
        // 负向自证：同一份谓词对空 PEM 必须判失败
        assertTrue("负向自证失败：空 PEM 不应被认为含 44 张证书", !("".split(begin).size - 1 >= 44))
    }

    @Test
    fun `信任管理器是系统加内嵌并集且不放宽校验`() {
        val src = stripComments(mainKt("util/LegacyTlsTrust.kt"))
        assertTrue("未加载 legacy-tls-cacerts.pem", src.contains("BUNDLE_ASSET = \"legacy-tls-cacerts.pem\""))
        assertTrue("未把天气的 isrg-root-x1.pem 并入统一出口", src.contains("ISRG_ASSET = \"isrg-root-x1.pem\""))
        assertTrue("未先走系统默认 TrustManager", src.contains("defaultTm.checkServerTrusted"))
        assertTrue("未追加内嵌根 TrustManager", src.contains("extraTm.checkServerTrusted"))
        assertTrue("getAcceptedIssuers 未取并集", src.contains("defaultTm.acceptedIssuers + extraTm.acceptedIssuers"))
        assertTrue("不得设置 hostnameVerifier 放宽主机名校验", !src.contains("hostnameVerifier"))
        assertTrue("不得出现 TrustAll / 信任所有证书", !src.contains("TrustAll"))
        assertTrue("不得出现空的 checkServerTrusted 放行实现", !Regex("checkServerTrusted\\([^)]*\\)\\s*\\{\\s*\\}").containsMatchIn(src))
        // 负向自证：同一份「不得 hostnameVerifier」谓词对含放行代码时应判失败
        assertTrue("负向自证失败", "builder.hostnameVerifier { _, _ -> true }".contains("hostnameVerifier"))
    }

    @Test
    fun `NasMusicApp 在任何客户端构造前安装补根`() {
        val src = stripComments(mainKt("NasMusicApp.kt"))
        val installAt = src.indexOf("LegacyTlsTrust.install(")
        val clientAt = src.indexOf("LegacyTlsTrust.newBuilder()")
        assertTrue("NasMusicApp 未 install LegacyTlsTrust", installAt >= 0)
        assertTrue("install 必须早于 NasMusicApp 内的客户端构造", clientAt < 0 || installAt < clientAt)
    }

    @Test
    fun `全 app 公网客户端一律使用补根 Builder`() {
        val root = listOf(File("app/src/main/java"), File("../app/src/main/java"))
            .firstOrNull { it.isDirectory }
        assertTrue("找不到 app/src/main/java", root != null)
        val exempt = setOf(
            "com/nasmusic/tv/util/LegacyTlsTrust.kt",
        )
        var totalClients = 0
        root!!.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f ->
            val rel = f.relativeTo(root).path.replace('\\', '/')
            if (rel in exempt) return@forEach
            val body = stripComments(f.readText(Charsets.UTF_8))
            val bare = body.split("OkHttpClient.Builder()").size - 1
            val wired = body.split("LegacyTlsTrust.newBuilder()").size - 1
            assertTrue(
                "$rel 仍有裸 OkHttpClient.Builder()（$bare 处）未接补根",
                bare == 0,
            )
            totalClients += wired
        }
        assertTrue("补根接线数过少（$totalClients）", totalClients >= 25)
        // 关键网络音乐链路必须接线
        for (rel in listOf(
            "backend/network/MetingApiService.kt",
            "backend/network/httpapi/SataniaBackend.kt",
            "backend/network/httpapi/GdBackend.kt",
            "backend/network/httpapi/AggregatorFormBackend.kt",
            "backend/network/baidu/BaiduHttpDataSourceFactory.kt",
            "backend/network/PlayabilityProbe.kt",
            "backend/weather/WeatherApi.kt",
        )) {
            assertTrue("$rel 未接补根 Builder", mainKt(rel).contains("LegacyTlsTrust.newBuilder()"))
        }
    }
}
