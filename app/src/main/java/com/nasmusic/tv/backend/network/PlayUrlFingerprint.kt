package com.nasmusic.tv.backend.network

import java.net.URI

/**
 * 试听直链指纹（短曲重解析 v1.5 §4.5）。
 *
 * `forceRefresh` 只清缓存，同一 `networkId + 端点 + 档位` 仍会解析出同一条试听直链；
 * 因此需要在会话内按 URL 指纹去重。指纹 = `scheme + lowercase(host) + path + 全部查询参数`
 * （只剔除已知易变键），⛔ 不用「只保留 br/id 的白名单」——某些 CDN 把真实对象 id 放在别的参数里。
 *
 * 解析失败返回 null：不参与去重（保守方向与 `PlayabilityProbe.UNKNOWN` 一致）。
 */
object PlayUrlFingerprint {

    private val VOLATILE_KEYS = setOf(
        "t", "ts", "timestamp", "time", "_t", "sign", "token", "expires", "exp", "nonce"
    )

    fun of(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return try {
            val uri = URI(url)
            val scheme = uri.scheme?.lowercase() ?: return null
            val host = uri.host?.lowercase() ?: return null
            val path = uri.path.orEmpty()
            val stableQuery = uri.rawQuery
                ?.split("&")
                ?.filter { part ->
                    part.isNotEmpty() && part.substringBefore("=").lowercase() !in VOLATILE_KEYS
                }
                ?.sorted()
                ?.joinToString("&")
                .orEmpty()
            "$scheme://$host$path?$stableQuery"
        } catch (t: Throwable) {
            null
        }
    }

    /** URL 是否已在本会话被拒；指纹不可解析时一律放行。 */
    fun isRejected(url: String?, rejected: Set<String>): Boolean {
        if (rejected.isEmpty()) return false
        val fp = of(url) ?: return false
        return fp in rejected
    }
}
