package com.nasmusic.tv.backend.network.lx

import com.nasmusic.tv.backend.network.HttpPlayabilityProbe
import com.nasmusic.tv.backend.network.Playability
import com.nasmusic.tv.util.NetAddressGuard
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * L3 探测：真的去要一次字节，判「这个直链到底能不能出声」（方案 §5.4.1.3）。
 *
 * ⚠️ **不改 [`HttpPlayabilityProbe`]，也不与它合并**：那条链路服务于**播放决策**
 * （只有 DEAD 才算失败、UNKNOWN 保守放行、失败会被负面缓存 5 分钟）；
 * 这里是**给人看的验证**，判严了用户再点一次就行，代价不对称。
 * 但 `Content-Type` 的语义仍复用它的 `classify()` —— 让两种判据只有「更严」这一处差异。
 */
internal open class LxUrlInspector(
    private val client: OkHttpClient = defaultClient(),
) {

    /** `open` 只为单测注入假 L3（T21 要求「不打网络」），线上只有一个实现
     *
     * P1（2026-12-21 复审）：`inspect()` 是**阻塞**函数，调用侧的 `withTimeoutOrNull`
     * 切不断它（与 `MetingApiService` N04 同一课）。N2 改成逐跳手跟后，最坏 6 跳 ×
     * (3s connect + 3s read) ⇒ 名义 3s 的 L3 预算可以被打到 ~18s。
     * 现在由本函数自己限时：预算按跳递减，每跳 `call.timeout()` 只给剩余预算，
     * 剩余不足 [MIN_HOP_MS] 直接判超时（与 `fetchPlayUrl(requestUrl, deadlineMs)` 同口径）。
     *
     * @param budgetMs 本次探测（**含全部重定向跳**）的总预算
     */
    open fun inspect(url: String, budgetMs: Long = BUDGET_MS): LxL3 = try {
        // N2（2026-12-20 全量复审）：⛔ 不能交给 OkHttp 自动跟随重定向 —— 脚本给的直链
        // 302 到 127.0.0.1 / 169.254.169.254 / 内网时，终址不受守卫，照样会带 Range 发
        // 请求并读回前 8 字节（出站守卫被重定向绕过）。改为 followRedirects(false) 逐跳解析
        // Location，每跳（含终址）过 NetAddressGuard 后才发请求。
        val deadlineMs = System.currentTimeMillis() + budgetMs.coerceAtLeast(1L)
        var target = url
        var hops = 0
        var verdict: LxL3? = null
        while (verdict == null) {
            // P1：预算递减到不够一跳就不再发请求，让调用方尽快拿到「存疑/超时」而不是干等
            val remainingMs = deadlineMs - System.currentTimeMillis()
            if (remainingMs < MIN_HOP_MS) {
                return LxL3.Error(LxFailReason.TIMEOUT, "L3 预算 ${budgetMs}ms 已用尽（$hops 跳）")
            }
            NetAddressGuard.rejectReasonForPlayback(target)?.let { reason ->
                return LxL3.Error(LxFailReason.BAD_URL, "出站地址被拒绝：$reason")
            }
            val request = Request.Builder().url(target).header("Range", "bytes=0-511").build()
            val call = client.newCall(request)
            // P1：call 级超时 = 剩余预算（覆盖 connect + read + 读体），跨跳共享同一份预算
            call.timeout().timeout(remainingMs, TimeUnit.MILLISECONDS)
            val next: String? = call.execute().use { response ->
                if (response.isRedirect) {
                    val location = response.header("Location")
                    if (location.isNullOrBlank()) {
                        verdict = LxL3.Error(LxFailReason.BAD_URL, "重定向缺少 Location")
                        return@use null
                    }
                    val resolved = response.request.url.resolve(location)?.toString()
                    if (resolved == null) {
                        verdict = LxL3.Error(LxFailReason.BAD_URL, "重定向目标不合法")
                    }
                    resolved
                } else {
                    // 只要前 8 个字节就能判魔数；⛔ 绝不把整首拉下来（§9.3 带宽预算）
                    val bytes = ByteArray(MAGIC_BYTES.toInt())
                    val read = runCatching {
                        response.body?.source()?.read(bytes, 0, MAGIC_BYTES.toInt()) ?: -1
                    }.getOrDefault(-1)
                    val magic = if (read > 0) LxMagic.detect(bytes.copyOf(read)) else null
                    verdict = judgeL3(response.code, response.header("Content-Type"), magic)
                    null
                }
            }
            if (next != null) {
                if (hops >= MAX_REDIRECTS) {
                    return LxL3.Error(LxFailReason.BAD_URL, "重定向超过 $MAX_REDIRECTS 跳")
                }
                hops++
                target = next
            }
        }
        verdict ?: LxL3.Error(LxFailReason.TIMEOUT, null)
    } catch (e: Exception) {
        LxL3.Error(LxFailReason.TIMEOUT, "${e.javaClass.simpleName}: ${e.message}")
    }

    private companion object {
        const val MAGIC_BYTES = 8L
        const val TIMEOUT_MS = 3_000L
        /** 逐跳守卫的最大重定向跳数（对齐常见浏览器的 5 跳） */
        const val MAX_REDIRECTS = 5

        /** P1：单次探测总预算（含全部跳），与 `LxBudgets.l3Ms` 默认值对齐 */
        const val BUDGET_MS = 3_000L

        /** P1：剩余预算不足这么多就不再发起新的一跳（避免 0ms 超时无意义打点） */
        const val MIN_HOP_MS = 150L
        fun defaultClient(): OkHttpClient = com.nasmusic.tv.util.LegacyTlsTrust.newBuilder()
            .dispatcher(com.nasmusic.tv.backend.BackendRegistry.sharedDispatcher)
            .connectionPool(com.nasmusic.tv.backend.BackendRegistry.sharedConnectionPool)
            .connectTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
            // ⛔ 关闭自动跟随：CDN 一跳由 inspect() 自己逐跳解析并守卫（N2）。
            // 旧实现 followRedirects(true) 直接跟到终址，终址不过守卫。
            .followRedirects(false)
            .build()
    }
}

/**
 * L3 纯判据（无 IO，单测直打）。
 *
 * **与 `HttpPlayabilityProbe.classify()` 的差异（⛔ 不要「统一」掉）**：
 * 播放链路把 401/403/404/410/429/5xx 之外的不确定归 `UNKNOWN` 并放行，因为
 * 「UNKNOWN 误判成 DEAD 会把好歌跳过并负面缓存 5 分钟」，代价不可逆。
 * 验证按钮不写任何缓存，所以这四类**必须显式判失败** —— 否则 UI 会显示「存疑」，
 * 让用户以为「还能用，只是我没测准」。
 * 404/410 单独成 `HTTP_404` 而不是落到 `NOT_AUDIO`：前者是「直链失效」（脚本模板过期），
 * 后者是「返回的不是音频」，两件事的修复动作不同。
 */
internal fun judgeL3(code: Int, contentType: String?, magic: LxContainer?): LxL3 = when {
    code == 401 || code == 403 -> LxL3.Dead(code, contentType, LxFailReason.HTTP_403)
    code == 404 || code == 410 -> LxL3.Dead(code, contentType, LxFailReason.HTTP_404)
    code == 429 -> LxL3.Dead(code, contentType, LxFailReason.HTTP_429)
    code in 500..599 -> LxL3.Dead(code, contentType, LxFailReason.HTTP_5XX)
    else -> when (HttpPlayabilityProbe.classify(code, contentType)) {
        Playability.DEAD -> LxL3.Dead(code, contentType, LxFailReason.NOT_AUDIO)
        Playability.PLAYABLE -> LxL3.Ok(code, contentType, magic?.name)
        // Content-Type 不可靠时用魔数兜底：对上是真音频，对不上就「存疑」，不冒充失败
        Playability.UNKNOWN ->
            if (magic != null) LxL3.Ok(code, contentType, magic.name)
            else LxL3.Doubtful(code, contentType)
    }
}
