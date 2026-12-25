package com.nasmusic.tv.backend.network.baidu

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.nasmusic.tv.BuildConfig
import com.nasmusic.tv.R
import com.nasmusic.tv.data.model.BaiduTokens
import com.nasmusic.tv.data.prefs.AppPreferences
import com.nasmusic.tv.util.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 百度网盘 OAuth 客户端（设备码模式 + token 刷新）
 *
 * TV 场景首选设备码模式（用户零打字）：
 * 1. [requestDeviceCode] 请求设备码 → 返回 user_code + verification_url
 * 2. 电视显示 user_code，用户手机访问 verification_url 输入
 * 3. [pollDeviceToken] 轮询 token 端点，直到成功或超时
 * 4. token 过期前用 refresh_token 刷新（[getValidAccessToken]）
 *
 * ⚠️ refresh_token 单次有效：刷新成功后响应带新值，必须原子写回。
 */
class BaiduOAuthClient(
    private val context: Context,
    private val client: OkHttpClient,
    private val prefs: AppPreferences,
    /** Token 端点（测试可注入 MockWebServer URL 覆盖默认线上端点） */
    private val tokenUrl: String = BaiduNetdiskConfig.TOKEN_URL
) {
    private val gson = Gson()
    private val TAG = "BaiduOAuth"

    /** 并发刷新加锁（避免两个协程各用同一 refresh_token 各刷一次、其一必失败） */
    private val refreshLock = Mutex()

    /**
     * 解析 AppKey/SecretKey：编译期嵌入的默认值。
     * T9 收尾：`BaiduPrefs` 的自填凭据链路已删（setter 全仓零调用，值恒 null ⇒ 原首选项
     * 分支死代码），这里只剩 `BuildConfig` 一条路径；为空时由调用点给可见失败提示（行为不变）。
     */
    private suspend fun resolveAppKey(): String? = BuildConfig.BAIDU_APP_ID.takeIf { it.isNotBlank() }
    private suspend fun resolveSecretKey(): String? = BuildConfig.BAIDU_APP_SECRET.takeIf { it.isNotBlank() }

    /** 设备码请求结果（供 UI 显示） */
    data class DeviceCodeResult(
        val deviceCode: String,
        val userCode: String,
        val verificationUrl: String,
        val qrcodeUrl: String?,
        val expiresIn: Int,
        val interval: Int
    )

    /** 轮询结果 */
    sealed class PollResult {
        data class Success(val tokens: BaiduTokens) : PollResult()
        /** 用户尚未完成授权，继续轮询 */
        object Pending : PollResult()
        /** 用户拒绝授权 */
        object Declined : PollResult()
        /** 轮询过频，需增加间隔 */
        data class SlowDown(val newInterval: Int) : PollResult()
        /** 超时/异常 */
        data class Failed(val message: String) : PollResult()
    }

    /**
     * 请求设备码（TV 显示 user_code，用户手机访问 verification_url 输入）
     */
    suspend fun requestDeviceCode(): DeviceCodeResult? = withContext(Dispatchers.IO) {
        val appKey = resolveAppKey() ?: run {
            AppLog.e(TAG, "requestDeviceCode: AppKey 未配置")
            return@withContext null
        }
        try {
            val url = "${BaiduNetdiskConfig.DEVICE_CODE_URL}?" +
                "response_type=device_code" +
                "&client_id=$appKey" +
                "&scope=${BaiduNetdiskConfig.SCOPE}"
            AppLog.d(TAG, "requestDeviceCode: requesting, appKey=${appKey.take(8)}***")
            val req = Request.Builder().url(url).get()
                .header("User-Agent", "pan.baidu.com")
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: run {
                    AppLog.w(TAG, "requestDeviceCode: empty response body, code=${resp.code}")
                    return@use null
                }
                AppLog.d(TAG, "requestDeviceCode: resp code=${resp.code}, body=${body.take(300)}")
                if (resp.code != 200) {
                    AppLog.w(TAG, "requestDeviceCode failed: code=${resp.code} body=${body.take(200)}")
                    return@use null
                }
                val json = gson.fromJson(body, JsonObject::class.java) ?: run {
                    AppLog.w(TAG, "requestDeviceCode: JSON parse failed, body=${body.take(200)}")
                    return@use null
                }
                // 检查百度返回的 error 字段（即使 HTTP 200 也可能带 error）
                // G3-05：JsonNull/JsonObject/JsonArray 不是 JsonPrimitive，裸 .asString 会抛
                // UnsupportedOperationException（被外层 catch 吞成「授权失败」并弹原始异常文本）。
                val error = json.get("error")?.takeIf { it.isJsonPrimitive }?.asString
                if (error != null) {
                    val desc = json.get("error_description")?.takeIf { it.isJsonPrimitive }?.asString ?: error
                    AppLog.w(TAG, "requestDeviceCode: API error='$error' desc='$desc'")
                    return@use null
                }
                val deviceCode = json.get("device_code")?.takeIf { it.isJsonPrimitive }?.asString ?: run {
                    AppLog.w(TAG, "requestDeviceCode: missing device_code in response, keys=${json.keySet()}")
                    return@use null
                }
                DeviceCodeResult(
                    deviceCode = deviceCode,
                    userCode = json.get("user_code")?.takeIf { it.isJsonPrimitive }?.asString ?: "",
                    verificationUrl = json.get("verification_url")?.takeIf { it.isJsonPrimitive }?.asString
                        ?: BaiduNetdiskConfig.VERIFICATION_URL,
                    // 校验为完整 http(s) URL，避免接口返回相对路径导致二维码不可扫描
                    qrcodeUrl = json.get("qrcode_url")?.takeIf { it.isJsonPrimitive }?.asString
                        ?.takeIf { it.startsWith("http://") || it.startsWith("https://") },
                    expiresIn = json.get("expires_in")?.takeIf { it.isJsonPrimitive }?.asInt
                        ?: BaiduNetdiskConfig.DEVICE_CODE_EXPIRE_SEC,
                    interval = json.get("interval")?.takeIf { it.isJsonPrimitive }?.asInt
                        ?: BaiduNetdiskConfig.DEFAULT_POLL_INTERVAL_SEC
                )
            }
        } catch (e: Exception) {
            AppLog.e(TAG, "requestDeviceCode error", e)
            null
        }
    }

    /**
     * 轮询设备码授权结果（单次轮询，由 UI 调用方循环）
     *
     * @param deviceCode [DeviceCodeResult.deviceCode]
     */
    suspend fun pollDeviceToken(deviceCode: String): PollResult = withContext(Dispatchers.IO) {
        val appKey = resolveAppKey() ?: return@withContext PollResult.Failed(context.getString(R.string.baidu_oauth_appkey_missing))
        val secret = resolveSecretKey() ?: return@withContext PollResult.Failed(context.getString(R.string.baidu_oauth_secretkey_missing))
        try {
            // 官方文档要求 GET + URL query 参数（非 POST FormBody）
            val url = BaiduNetdiskConfig.TOKEN_URL.toHttpUrl().newBuilder()
                .addQueryParameter("grant_type", "device_token")
                .addQueryParameter("code", deviceCode)
                .addQueryParameter("client_id", appKey)
                .addQueryParameter("client_secret", secret)
                .build()
            val req = Request.Builder().url(url).get()
                .header("User-Agent", "pan.baidu.com")
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: return@use PollResult.Failed(context.getString(R.string.baidu_oauth_empty_response))
                val json = gson.fromJson(body, JsonObject::class.java)
                    ?: return@use PollResult.Failed(context.getString(R.string.baidu_oauth_parse_failed, body.take(100)))
                if (resp.code == 200 && json.has("access_token")) {
                    // I4-03：与 refreshAccessToken（:277-279）同口径——JsonNull/JsonObject/JsonArray
                    // 不是 JsonPrimitive，直接 .asString/.asLong 会抛 UnsupportedOperationException
                    // 被外层 catch 吞成 PollResult.Failed，连本次拿到的合法 access_token 一起丢失。
                    val grantedScope = json.get("scope")?.takeIf { it.isJsonPrimitive }?.asString ?: BaiduNetdiskConfig.SCOPE
                    AppLog.i(TAG, "pollDeviceToken: granted scope='$grantedScope'")
                    if (!grantedScope.contains("netdisk")) {
                        AppLog.e(TAG, "pollDeviceToken: scope 缺少 netdisk! granted='$grantedScope', 阻断保存 token")
                        return@use PollResult.Failed(context.getString(R.string.baidu_oauth_scope_missing))
                    }
                    // L16：`expires_in` 是服务端下发的秒数，未钳制直接 ×1000 会 Long 溢出
                    //（脏数据 / 被中间人篡改的响应给出极大值）⇒ `expiresAt` 变负数 ⇒
                    // `needsRefresh` 恒 true，表现为「刚授权完又要求重新授权」。
                    // 下限 60s：防止服务端给 0 导致每分钟刷新一次。
                    val expiresInSec = (json.get("expires_in")
                        ?.takeIf { it.isJsonPrimitive }?.asLong ?: 2592000L)
                        .coerceIn(60L, 365L * 24 * 3600)
                    // `refresh_token` 并非所有链路都下发（设备码授权在部分场景只给 access_token），
                    // 原实现直接 `.asString` 会在缺字段时抛 NPE（JsonNull.asString）。
                    val refreshToken = json.get("refresh_token")
                        ?.takeIf { it.isJsonPrimitive }
                        ?.asString
                        .orEmpty()
                    val tokens = BaiduTokens(
                        accessToken = json.get("access_token")?.takeIf { it.isJsonPrimitive }?.asString
                            ?: return@use PollResult.Failed(context.getString(R.string.baidu_oauth_parse_failed, body.take(100))),
                        refreshToken = refreshToken,
                        expiresAt = System.currentTimeMillis() + expiresInSec * 1000,
                        scope = grantedScope
                    )
                    prefs.baidu.saveBaiduTokens(tokens)
                    AppLog.i(TAG, "device code auth success, scope='$grantedScope'")
                    return@use PollResult.Success(tokens)
                }
                // 错误码判定（G3-05：同样只接受 JsonPrimitive）
                val error = json.get("error")?.takeIf { it.isJsonPrimitive }?.asString
                when (error) {
                    "authorization_pending" -> PollResult.Pending
                    "authorization_declined" -> PollResult.Declined
                    "slow_down" -> PollResult.SlowDown(BaiduNetdiskConfig.DEFAULT_POLL_INTERVAL_SEC * 2)
                    else -> {
                        val desc = json.get("error_description")?.takeIf { it.isJsonPrimitive }?.asString
                            ?: error ?: body.take(100)
                        AppLog.w(TAG, "pollDeviceToken error: $desc")
                        PollResult.Failed(desc)
                    }
                }
            }
        } catch (e: Exception) {
            AppLog.e(TAG, "pollDeviceToken error", e)
            PollResult.Failed(e.message ?: context.getString(R.string.baidu_oauth_network_error))
        }
    }

    /**
     * 获取有效 access_token，过期自动刷新（提前 5 分钟）。
     * @return 有效 token；未登录或刷新失败返回 null
     */
    suspend fun getValidAccessToken(): String? = withContext(Dispatchers.IO) {
        val tokens = prefs.baidu.getBaiduTokens()
        if (tokens == null) {
            AppLog.d(TAG, "getValidAccessToken: no tokens in prefs")
            return@withContext null
        }
        if (!tokens.needsRefresh()) {
            AppLog.d(TAG, "getValidAccessToken: token valid, expiresAt=${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(tokens.expiresAt))}")
            return@withContext tokens.accessToken
        }
        AppLog.d(TAG, "getValidAccessToken: token needs refresh, calling refreshAccessToken...")
        refreshAccessToken(tokens.refreshToken)
    }

    /**
     * 强制刷新 access_token（修复 M-16）：网盘 API 返回 errno=-6/31045（token 被服务端
     * 判定失效，本地 expiresAt 未必到期）时调用一次并重试，避免一直静默失败到用户手动重授权。
     * @return 新 token；未登录或刷新失败返回 null
     */
    suspend fun forceRefreshAccessToken(): String? = withContext(Dispatchers.IO) {
        val tokens = prefs.baidu.getBaiduTokens() ?: return@withContext null
        AppLog.w(TAG, "forceRefreshAccessToken: token 被服务端判定失效，强制刷新一次")
        refreshAccessToken(tokens.refreshToken)
    }

    /**
     * 刷新 access_token（并发加锁 + 原子写回新 refresh_token）。
     *
     * ⚠️ 百度官方语义：refresh_token 单次有效，刷新响应带新值须一并保存；
     * 刷新失败旧 refresh_token 即失效，需重新走设备码授权。
     */
    suspend fun refreshAccessToken(refreshToken: String): String? = refreshLock.withLock {
        withContext(Dispatchers.IO) {
            // 加锁后复查：可能已有协程刷新过
            val current = prefs.baidu.getBaiduTokens()
            if (current != null && current.refreshToken != refreshToken && !current.needsRefresh()) {
                AppLog.d(TAG, "refreshAccessToken: already refreshed by another coroutine")
                return@withContext current.accessToken
            }
            val appKey = resolveAppKey()
            val secret = resolveSecretKey()
            if (appKey == null || secret == null) {
                AppLog.w(TAG, "refreshAccessToken: AppKey/SecretKey not configured")
                return@withContext null
            }
            try {
                // 官方文档要求 GET + URL query 参数（非 POST FormBody）
                val url = tokenUrl.toHttpUrl().newBuilder()
                    .addQueryParameter("grant_type", "refresh_token")
                    .addQueryParameter("refresh_token", refreshToken)
                    .addQueryParameter("client_id", appKey)
                    .addQueryParameter("client_secret", secret)
                    .build()
                val req = Request.Builder().url(url).get()
                    .header("User-Agent", "pan.baidu.com")
                    .build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string() ?: return@use null
                    val json = gson.fromJson(body, JsonObject::class.java) ?: return@use null
                    if (resp.code == 200 && json.has("access_token")) {
                        val grantedScope = json.get("scope")?.takeIf { it.isJsonPrimitive }?.asString ?: BaiduNetdiskConfig.SCOPE
                        AppLog.i(TAG, "refreshAccessToken: granted scope='$grantedScope'")
                        if (!grantedScope.contains("netdisk")) {
                            AppLog.w(TAG, "refreshAccessToken: scope 缺少 netdisk! granted='$grantedScope', 文件 API 将返回百度 errno=-6")
                        }
                        // S05-03：对齐 pollDeviceToken 的安全解析 + 钳制。缺字段 / JsonNull /
                        // 空串不再因 .asString 抛异常被外层 catch 吞掉（那会连刚拿到的新
                        // access_token 一起丢，叠加 refresh_token 单次有效 ⇒ 静默要求重授权）。
                        val expiresInSec = (json.get("expires_in")
                            ?.takeIf { it.isJsonPrimitive }?.asLong ?: 2592000L)
                            .coerceIn(60L, 365L * 24 * 3600)
                        val newRefreshToken = json.get("refresh_token")
                            ?.takeIf { it.isJsonPrimitive }
                            ?.asString
                            ?.takeIf { it.isNotBlank() }
                            ?: refreshToken   // 缺字段时保留本次请求用的旧值，别置空导致下次刷新必失败
                        val newTokens = BaiduTokens(
                            accessToken = json.get("access_token")?.takeIf { it.isJsonPrimitive }?.asString ?: return@use null,
                            refreshToken = newRefreshToken,
                            expiresAt = System.currentTimeMillis() + expiresInSec * 1000,
                            scope = grantedScope
                        )
                        prefs.baidu.saveBaiduTokens(newTokens)
                        AppLog.i(TAG, "access_token refreshed successfully, scope='$grantedScope'")
                        newTokens.accessToken
                    } else {
                        AppLog.w(TAG, "refresh failed: code=${resp.code}, body=${body.take(200)}")
                        null
                    }
                }
            } catch (e: Exception) {
                AppLog.e(TAG, "refreshAccessToken error", e)
                null
            }
        }
    }

    /** 登出：清除 token */
    suspend fun logout() {
        prefs.baidu.clearBaiduTokens()
    }

    companion object {
        private const val TAG = "BaiduOAuth"

        /**
         * 构建百度专用 OkHttpClient（守护线程池；系统默认证书校验）
         *
         * 安全修复（C-1）：移除 trust-all TLS——该 client 承载 OAuth token 交换与
         * 网盘 API 调用，放宽校验会让局域网中间人窃取账号级 access_token/refresh_token。
         * 百度端点均为正规 CA 证书，系统默认校验即可。
         */
        fun buildClient(): OkHttpClient {
            val daemonExecutor = java.util.concurrent.Executors.newCachedThreadPool { r ->
                Thread(r, "Baidu-OkHttp").apply { isDaemon = true }
            }
            return com.nasmusic.tv.util.LegacyTlsTrust.newBuilder()
                .dispatcher(okhttp3.Dispatcher(daemonExecutor))
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
        }
    }
}
