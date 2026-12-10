package com.nasmusic.tv.backend.network.httpapi

import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 煎饼搜（jbsou.cn）后端（方案 §9.2）。
 *
 * 平台：netease / qq / kugou / kuwo。协议与小白音乐同源克隆（共用
 * [AggregatorFormBackend]），**唯一差异是 cookie 预热**：
 * 站点要求先两次 GET 主页拿 `mk_visit` cookie 才能搜索（硬依赖）。
 *
 * ⚠️ 预热失败（站点改版 / 网络抖动）⇒ 降级为「该后端不可用」
 * （记 COOLDOWN、短路本后端），⛔ 不要让整通道崩掉（方案 §9.4 踩坑预警第 4 条）。
 */
class JbsouBackend(
    baseUrl: String = DEFAULT_BASE_URL,
    client: OkHttpClient = AggregatorFormBackend.defaultHttpClient(),
    clock: () -> Long = System::currentTimeMillis,
) : AggregatorFormBackend(baseUrl, client, clock) {

    override val name: String = NAME

    /** `mk_visit` cookie（预热成功后非空；请求头注入）。 */
    @Volatile
    private var visitCookie: String? = null

    /**
     * 两次 GET 主页拿 `mk_visit` cookie（方案 §9.2：cookie 预热是硬依赖）。
     * 任一跳拿不到 ⇒ 返回 false ⇒ 上层记 COOLDOWN 并跳过本后端。
     */
    override suspend fun warmUp(): Boolean {
        var cookie: String? = null
        repeat(WARM_UP_VISITS) {
            // MED-2：同名 Set-Cookie 可能有多条，header() 只返回最后一条 ⇒ 必须遍历 headers()
            val setCookies = client
                .newCall(Request.Builder().url(baseUrl).get().build())
                .execute().use { it.headers("Set-Cookie") }
            for (setCookie in setCookies) {
                // Set-Cookie 形如 `mk_visit=xxxx; Expires=...; Path=/` ⇒ trim 后只取 `mk_visit=…` 分句
                val found = setCookie.split(";")
                    .map { it.trim() }
                    .firstOrNull { it.startsWith("mk_visit=") }
                if (!found.isNullOrBlank()) {
                    cookie = found
                    break
                }
            }
        }
        if (cookie.isNullOrBlank()) return false
        visitCookie = cookie
        return true
    }

    override fun requestHeaders(): Map<String, String> {
        val cookie = visitCookie
        return if (cookie.isNullOrBlank()) emptyMap() else mapOf("Cookie" to cookie)
    }

    companion object {
        const val NAME = "jbsou"
        const val DEFAULT_BASE_URL = "https://www.jbsou.cn"
        const val WARM_UP_VISITS = 2
    }
}
