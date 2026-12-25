package com.nasmusic.tv.util

import android.content.Context
import okhttp3.OkHttpClient
import java.io.ByteArrayInputStream
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * 老 Android（电视 SDK 22 / Android 5.1）系统 CA 库补根工具。
 *
 * 电视 `/system/etc/security/cacerts` 只有 161 张 2015 年前后的根证书，
 * 缺 ISRG Root X1/X2（Let's Encrypt）、GTS Root R1–R4（Google Trust Services）、
 * Amazon Root CA 1–4、Sectigo/ZeroSSL 等 44 张现代公共根 ⇒ 这些 CA 签发的
 * HTTPS 端点在电视上抛 `CertPathValidatorException: Trust anchor for certification path not found`。
 *
 * 做法 = **应用内附加信任锚（与系统 CA 并集，只增不放宽）**：
 * - `assets/legacy-tls-cacerts.pem` 内嵌上述 44 张公共根；
 * - [checkServerTrusted] 先走系统默认 TrustManager，失败再追加用内嵌根集合校验；
 * - ⛔ 绝不做「信任所有证书」，⛔ 不设置 `hostnameVerifier`（OkHttp 默认严格校验主机名），
 *   与历史安全修复 C-1 的严格校验口径一致；
 * - 由 [install] 在 `NasMusicApp.onCreate` 早期一次性加载，进程级缓存，避免每个客户端重复读 assets。
 * - **全软件唯一补根出口**：原天气 §10.399 的 `isrg-root-x1.pem` 也合并进内嵌 KeyStore 统一加载，
 *   天气与其它所有 OkHttp 客户端一律经 [newBuilder] / [apply] 装配，不再保留独立 TrustManager。
 */
object LegacyTlsTrust {
    const val BUNDLE_ASSET = "legacy-tls-cacerts.pem"

    /**
     * 天气 §10.399 原独立内嵌的 ISRG Root X1，并入统一出口一并加载（与 bundle 合并进同一 KeyStore）。
     * 全软件只此一个补根出口，不再有天气独立 TrustManager。
     */
    const val ISRG_ASSET = "isrg-root-x1.pem"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var unionTm: X509TrustManager? = null

    /** 在 Application.onCreate 早期调用；解析 assets 并缓存并集 TrustManager。 */
    @JvmStatic
    fun install(context: Context) {
        appContext = context.applicationContext
        runCatching { trustManagerOrNull() }
            .onFailure { AppLog.w(TAG, "补根证书加载失败，回退系统默认 CA", it) }
    }

    fun isInstalled(): Boolean = unionTm != null

    /** 供门禁/诊断读取并集 TrustManager（未 install 时返回 null，安全降级为系统默认）。 */
    fun trustManagerOrNull(): X509TrustManager? {
        unionTm?.let { return it }
        val ctx = appContext ?: return null
        synchronized(this) {
            unionTm?.let { return it }
            val tm = buildUnionTrustManager(ctx)
            unionTm = tm
            return tm
        }
    }

    /** 给已有 Builder 装配补根后的 TLS；未 install 时原样返回（单测安全降级）。 */
    @JvmStatic
    fun apply(builder: OkHttpClient.Builder): OkHttpClient.Builder {
        val tm = trustManagerOrNull() ?: return builder
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(tm), null)
        }
        // ⛔ 不配 hostnameVerifier：保留 OkHttp 默认严格主机名校验。
        return builder.sslSocketFactory(sslContext.socketFactory, tm)
    }

    /** 统一入口：取代裸 OkHttpClient.Builder()，自动带上老电视补根能力。 */
    @JvmStatic
    fun newBuilder(): OkHttpClient.Builder = apply(OkHttpClient.Builder())

    private fun buildUnionTrustManager(context: Context): X509TrustManager {
        val defaultFactory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        defaultFactory.init(null as KeyStore?)
        val defaultTm = defaultFactory.trustManagers
            .filterIsInstance<X509TrustManager>()
            .firstOrNull()
            ?: throw IllegalStateException("no default X509TrustManager")

        val extraCerts = listOf(BUNDLE_ASSET, ISRG_ASSET).flatMap { loadPemCertificates(context, it) }
        val extraKeyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            extraCerts.forEachIndexed { idx, cert -> setCertificateEntry("legacy-root-$idx", cert) }
        }
        val extraFactory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        extraFactory.init(extraKeyStore)
        val extraTm = extraFactory.trustManagers
            .filterIsInstance<X509TrustManager>()
            .firstOrNull()
            ?: throw IllegalStateException("no legacy root X509TrustManager")

        return object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                defaultTm.checkClientTrusted(chain, authType)
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                try {
                    defaultTm.checkServerTrusted(chain, authType)
                } catch (e: CertificateException) {
                    // 系统 CA 不信任 ⇒ 用内嵌的现代公共根再校验一次；两者都失败仍抛异常。
                    extraTm.checkServerTrusted(chain, authType)
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> =
                defaultTm.acceptedIssuers + extraTm.acceptedIssuers
        }
    }

    /** 解析指定 PEM 资产（逐段 BEGIN/END，兼容注释行与 CRLF）。 */
    internal fun loadPemCertificates(context: Context, assetName: String): List<X509Certificate> {
        val pem = context.assets.open(assetName).use { it.readBytes().toString(Charsets.UTF_8) }
        val factory = CertificateFactory.getInstance("X.509")
        val begin = "-----BEGIN CERTIFICATE-----"
        val end = "-----END CERTIFICATE-----"
        val out = ArrayList<X509Certificate>()
        var cursor = 0
        while (true) {
            val from = pem.indexOf(begin, cursor)
            if (from < 0) break
            val to = pem.indexOf(end, from + begin.length)
            if (to < 0) break
            val body = pem.substring(from + begin.length, to)
                .replace("\\s".toRegex(), "")
            val der = android.util.Base64.decode(body, android.util.Base64.DEFAULT)
            out.add(factory.generateCertificate(ByteArrayInputStream(der)) as X509Certificate)
            cursor = to + end.length
        }
        return out
    }

    private const val TAG = "LegacyTlsTrust"
}
