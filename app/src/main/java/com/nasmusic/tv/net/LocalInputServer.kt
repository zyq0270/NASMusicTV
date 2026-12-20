package com.nasmusic.tv.net

import android.content.Context
import com.nasmusic.tv.R
import com.nasmusic.tv.util.AppLog
import fi.iki.elonen.NanoHTTPD

/**
 * 本地输入服务器
 *
 * 在 TV 上启动一个轻量 HTTP server。手机扫码后浏览器打开页面，
 * 输入文字提交后通过 [onText] 回调推送到当前打开的输入框。
 *
 * 生命周期：由 TextInputDialog 在打开时 [start]，关闭时 [stop]。
 * 主端口 [DEFAULT_PORT]（见 [LocalServerPorts]），被占时自动换用专属备用端口段；
 * [buildUrl] 返回实际监听端口，手机可保持页面打开连续输入。
 *
 * @param context 用于读取扫码页面文案（本地化）
 * @param onText 回调在 NanoHTTPD 内部线程上调用，调用方需自行切线程更新 UI
 */
class LocalInputServer(
    private val context: Context,
    private val port: Int = DEFAULT_PORT
) {

    companion object {
        const val DEFAULT_PORT = LocalServerPorts.LOCAL_INPUT
        private const val TAG = "LocalInputServer"
    }

    private var server: Impl? = null

    /** 实际监听端口（主端口被占时可能是备用端口） */
    private var boundPort: Int = port

    /** P1-1：一次性鉴权 token，随二维码 URL 下发（server 重启即更换） */
    private val authToken = LocalServerAuth.newToken()

    /** P1-1：带 token 的二维码 URL（手机浏览器打开后种 Cookie）。必须在 [start] 成功后调用 */
    fun buildUrl(ip: String): String = "http://$ip:$boundPort/?t=$authToken"

    /**
     * 启动服务器（主端口被占时依次尝试专属备用端口）
     * @return true 启动成功；false 所有候选端口均不可用或其他错误
     */
    fun start(onText: (String) -> Unit): Boolean {
        if (server != null) return true
        val candidates = LocalServerPorts.candidatePorts(port, LocalServerPorts.LOCAL_INPUT_FALLBACK)
        for (candidate in candidates) {
            val impl = Impl(candidate, authToken, context) { text ->
                // 去掉换行符，输入框是单行
                val cleaned = text.replace("\r", "").replace("\n", "").trim()
                if (cleaned.isNotEmpty()) {
                    onText.invoke(cleaned)
                }
            }
            try {
                impl.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
                server = impl
                boundPort = candidate
                AppLog.i(TAG, "Started on port $candidate")
                return true
            } catch (e: Exception) {
                AppLog.w(TAG, "Failed to start on port $candidate (${e.javaClass.simpleName}), trying next", e)
                runCatching { impl.stop() }
            }
        }
        return false
    }

    /**
     * 停止服务器
     */
    fun stop() {
        server?.let {
            try {
                it.stop()
                AppLog.i(TAG, "Stopped")
            } catch (e: Exception) {
                AppLog.w(TAG, "Error stopping", e)
            }
        }
        server = null
    }

    /**
     * 服务器是否正在运行
     */
    fun isRunning(): Boolean = server != null

    // ---- NanoHTTPD 实现 ----

    private class Impl(
        port: Int,
        private val authToken: String,
        private val context: Context,
        private val onText: (String) -> Unit
    ) : NanoHTTPD(port) {

        override fun serve(session: IHTTPSession): Response {
            // P1-1：一次性 token 鉴权（query t= 或 Cookie auth=），拒绝同网段未授权的文本注入
            if (!LocalServerAuth.isAuthorized(session, authToken)) return LocalServerAuth.forbidden(session)
            return when {
                session.uri == "/" && session.method == Method.GET -> serveInputPage()
                session.uri == "/submit" && session.method == Method.POST -> handleSubmit(session)
                else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
            }
        }

        private fun serveInputPage(): Response {
            val response = newFixedLengthResponse(
                Response.Status.OK,
                "text/html; charset=UTF-8",
                buildInputPageHtml(context)
            )
            response.addHeader("Set-Cookie", LocalServerAuth.cookieHeader(authToken))
            return response
        }

        private fun handleSubmit(session: IHTTPSession): Response {
            return try {
                // 防御（2026-09-22 审查）：请求体上限 1MB——文本全量进内存，
                // 同网段超大 POST 可耗尽内存（对齐 Backup/Playlist 上传的硬上限口径）。
                val text = when (val body = session.readRequestBody(1L * 1024 * 1024)) {
                    is HttpRequestBody.Result.Read -> String(body.bytes, Charsets.UTF_8)
                    is HttpRequestBody.Result.OverLimit, is HttpRequestBody.Result.Malformed -> {
                        return newFixedLengthResponse(
                            Response.Status.BAD_REQUEST,
                            "application/json; charset=UTF-8",
                            """{"ok":false}"""
                        ).noKeepAlive()
                    }
                }
                if (text.isNotEmpty()) {
                    onText.invoke(text)
                }
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json; charset=UTF-8",
                    """{"ok":true}"""
                )
            } catch (e: Exception) {
                AppLog.e(TAG, "Error handling submit", e)
                newFixedLengthResponse(
                    Response.Status.INTERNAL_ERROR,
                    "application/json; charset=UTF-8",
                    """{"ok":false}"""
                ).noKeepAlive()
            }
        }
    }
}

/** 手机端输入页面 HTML（文案取本地化资源） */
private fun buildInputPageHtml(context: Context): String {
    val sentPrefix = context.getString(R.string.local_input_sent_prefix)
    val failed = context.getString(R.string.local_input_failed)
    return """
<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<title>NAS Music TV</title>
<style>
*{box-sizing:border-box;margin:0;padding:0}
body{font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;background:#1a1a2e;color:#eee;display:flex;flex-direc
.card{background:#16213e;border-radius:16px;padding:28px;width:100%;max-width:480px;box-shadow:0 8px 32px rgba(0,0,0,.3)}
h2{text-align:center;margin-bottom:8px;font-size:22px}
.sub{text-align:center;color:#888;font-size:13px;margin-bottom:24px}
input{width:100%;padding:16px;font-size:18px;border:2px solid #0f3460;border-radius:10px;background:#0a0a23;color:#eee;outline:none}
input:focus{border-color:#e94560}
button{width:100%;padding:16px;font-size:18px;background:#e94560;color:#fff;border:none;border-radius:10px;margin-top:14px;font-weig
button:active{transform:scale(.98);background:#c73e54}
.status{text-align:center;margin-top:14px;font-size:15px;color:#4ecca3;min-height:22px}
.hint{text-align:center;color:#666;font-size:12px;margin-top:20px;line-height:1.6}
</style>
</head>
<body>
<div class="card">
<h2>NAS Music TV</h2>
<p class="sub">${context.getString(R.string.local_input_subtitle)}</p>
<input type="text" id="t" placeholder="${context.getString(R.string.local_input_placeholder)}" autofocus>
<button onclick="send()">${context.getString(R.string.local_input_submit)}</button>
<div class="status" id="s"></div>
</div>
<p class="hint">${context.getString(R.string.local_input_hint)}</p>
<script>
${NetPageToken.JS}
function send(){
  var t=document.getElementById('t').value;
  if(!t.trim())return;
  fetch(apiUrl('/submit'),{method:'POST',body:t})
    .then(function(r){return r.json()})
    .then(function(d){
      if(d.ok){
        document.getElementById('s').textContent='${sentPrefix}'+t;
        document.getElementById('t').value='';
        document.getElementById('t').focus();
      }
    })
    .catch(function(e){
      document.getElementById('s').textContent='${failed}';
    });
}
document.getElementById('t').addEventListener('keydown',function(e){
  if(e.key==='Enter'){send();}
});
</script>
</body>
</html>
""".trimIndent()
}
