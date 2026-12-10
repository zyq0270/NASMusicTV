package com.nasmusic.tv.backend.network.httpapi

import okhttp3.OkHttpClient

/**
 * 小白音乐（music.90svip.cn）后端（方案 §9.2）。
 *
 * 平台：netease / qq / kugou / kuwo。**与煎饼搜同源克隆、协议一致** ——
 * 共用 [AggregatorFormBackend]，唯一差异是 header：带 `origin` /
 * `x-requested-with`（无 cookie 预热需求）。
 */
class XiaoBaiBackend(
    baseUrl: String = DEFAULT_BASE_URL,
    client: OkHttpClient = AggregatorFormBackend.defaultHttpClient(),
    clock: () -> Long = System::currentTimeMillis,
) : AggregatorFormBackend(baseUrl, client, clock) {

    override val name: String = NAME

    override fun requestHeaders(): Map<String, String> = mapOf(
        "origin" to baseUrl,
        "x-requested-with" to X_REQUESTED_WITH,
    )

    companion object {
        const val NAME = "xiaobai"
        const val DEFAULT_BASE_URL = "https://music.90svip.cn"
        const val X_REQUESTED_WITH = "music"
    }
}
