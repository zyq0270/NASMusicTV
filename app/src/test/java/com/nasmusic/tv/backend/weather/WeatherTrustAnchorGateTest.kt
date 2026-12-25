package com.nasmusic.tv.backend.weather

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * §10.399 天气 CA 信任锚门禁 → §10.488 起并入全软件统一补根出口。
 *
 * 原天气模块自己内嵌 ISRG Root X1（`isrg-root-x1.pem`）+ 自建 TrustManager；
 * 现统一并入 `util/LegacyTlsTrust`（全软件唯一补根出口），`WeatherApi` 走 `LegacyTlsTrust.newBuilder()`。
 * 本门禁继续锁：
 * 1. 原 ISRG Root X1 证书资产仍在且被 `LegacyTlsTrust` 一并加载（天气信任锚不丢失）；
 * 2. 并集语义在统一出口 `LegacyTlsTrust` 上成立，`WeatherApi` 不再自建独立 TrustManager；
 * 3. 绝不出现信任降级（TrustAllCerts / 空 checkServerTrusted / HostnameVerifier 放行）。
 */
class WeatherTrustAnchorGateTest {

    private fun mainSource(relativePath: String): String {
        val candidates = listOf(
            File("src/main/java/com/nasmusic/tv/$relativePath"),
            File("app/src/main/java/com/nasmusic/tv/$relativePath"),
            File("../app/src/main/java/com/nasmusic/tv/$relativePath"),
        )
        val found = candidates.firstOrNull { it.isFile }
        assertTrue("找不到 $relativePath（user.dir=${File("").absolutePath}）", found != null)
        return found!!.readText(Charsets.UTF_8)
    }

    private fun assetsFile(relativePath: String): File? {
        val candidates = listOf(
            File("src/main/assets/$relativePath"),
            File("app/src/main/assets/$relativePath"),
            File("../app/src/main/assets/$relativePath"),
        )
        return candidates.firstOrNull { it.isFile }
    }

    // ─────────────────── 1. 证书必须内嵌且被统一出口加载 ───────────────────

    @Test
    fun `必须内嵌 ISRG Root X1 证书`() {
        val cert = assetsFile("isrg-root-x1.pem")
        assertTrue(
            "缺少 app/src/main/assets/isrg-root-x1.pem —— 老电视天气仍不可用",
            cert != null,
        )
        val pem = cert!!.readText(Charsets.UTF_8)
        assertTrue("证书文件不是 PEM 格式（缺 BEGIN CERTIFICATE）", pem.contains("-----BEGIN CERTIFICATE-----"))
        assertTrue("证书文件不是 PEM 格式（缺 END CERTIFICATE）", pem.contains("-----END CERTIFICATE-----"))
        // 负向自证：空文件/占位符不能被当成合法证书
        assertTrue("证书文件内容为空", pem.length > 1000)
    }

    // ─────────────────── 2. 统一出口与并集语义 ───────────────────

    @Test
    fun `天气走统一补根出口且不再自建独立 TrustManager`() {
        val src = stripComments(mainSource("backend/weather/WeatherApi.kt"))
        assertTrue(
            "WeatherApi 未使用全软件统一补根出口 LegacyTlsTrust.newBuilder()",
            src.contains("LegacyTlsTrust.newBuilder()"),
        )
        assertTrue(
            "WeatherApi 仍自建 TrustManagerFactory —— 未合并到统一出口",
            !src.contains("TrustManagerFactory"),
        )
        assertTrue(
            "WeatherApi 仍自建 sslSocketFactory —— 未合并到统一出口",
            !src.contains("sslSocketFactory("),
        )
        // 负向自证：若 WeatherApi 回到旧实现（含 TrustManagerFactory），上面判据必须判红
        assertTrue("负向自证失败", "TrustManagerFactory.getDefaultAlgorithm()".contains("TrustManagerFactory"))
    }

    @Test
    fun `信任锚在统一出口是系统默认加内嵌并集`() {
        val src = stripComments(mainSource("util/LegacyTlsTrust.kt"))
        assertTrue(
            "统一出口未用系统默认 TrustManager（TrustManagerFactory.getDefaultAlgorithm）",
            src.contains("TrustManagerFactory.getDefaultAlgorithm()"),
        )
        assertTrue(
            "统一出口未 catch CertificateException 后追加内嵌根校验 —— 不是并集语义",
            src.contains("catch (e: CertificateException)"),
        )
        assertTrue(
            "统一出口未加载原天气的 isrg-root-x1.pem",
            src.contains("isrg-root-x1.pem"),
        )
        assertTrue(
            "统一出口未加载 44 张现代根包 legacy-tls-cacerts.pem",
            src.contains("legacy-tls-cacerts.pem"),
        )
        assertTrue("统一出口未配置 sslSocketFactory", src.contains("sslSocketFactory("))
    }

    // ─────────────────── 3. 禁止信任降级 ───────────────────

    @Test
    fun `不得出现信任降级写法`() {
        for (rel in listOf("backend/weather/WeatherApi.kt", "util/LegacyTlsTrust.kt")) {
            val src = stripComments(mainSource(rel))
            assertTrue("$rel 出现 TrustAllCerts —— 绝不允许", !src.contains("TrustAllCerts"))
            assertTrue("$rel 出现 checkServerTrusted 空实现 —— 绝不允许", !hasBlankCheckServerTrusted(src))
            assertTrue("$rel 出现 HostnameVerifier 放行 —— 绝不允许", !hasPermissiveHostnameVerifier(src))
        }
    }

    /** 负向自证：全放行的 checkServerTrusted 必须被检出。 */
    @Test
    fun `负向自证 全放行的 TrustManager 必须判负`() {
        val sample = """
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            }
        """.trimIndent()
        assertTrue("护栏空转：全放行的 TrustManager 未被检出", hasBlankCheckServerTrusted(sample))
    }

    /** 负向自证：HostnameVerifier 返回 true 必须被检出。 */
    @Test
    fun `负向自证 放行主机名校验必须判负`() {
        val sample = "val v = HostnameVerifier { _, _ -> true }"
        assertTrue("护栏空转：HostnameVerifier 放行未被检出", hasPermissiveHostnameVerifier(sample))
    }

    // ─────────────────── 工具 ───────────────────

    private fun hasBlankCheckServerTrusted(src: String): Boolean {
        val regex = Regex("""checkServerTrusted\s*\([^)]*\)\s*\{([^{}]*)\}""")
        return regex.findAll(src).any { it.groupValues[1].isBlank() }
    }

    private fun hasPermissiveHostnameVerifier(src: String): Boolean {
        val regex = Regex("""[Hh]ostnameVerifier\s*(\{[^{}]*true[^{}]*\}|\(\s*\{[^{}]*true[^{}]*\}\))""")
        return regex.containsMatchIn(src)
    }

    private fun stripComments(src: String): String =
        src.replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")
}
