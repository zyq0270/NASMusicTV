package com.nasmusic.tv.net

import android.content.Context
import com.google.gson.Gson
import com.nasmusic.tv.R
import com.nasmusic.tv.backend.playlist.PlaylistParsers
import com.nasmusic.tv.util.AppLog
import fi.iki.elonen.NanoHTTPD

/**
 * 歌单扫码上传服务器
 *
 * TV 上启动 HTTP server，手机扫码后浏览器打开歌单上传页：
 * - 选择歌单文件（.m3u/.m3u8/.txt/.json/网易云导出）
 * - 上传到 TV（raw body + 文件名 query，同 BackupTransferServer 上传协议）
 * - 回调 [onFileReceived] 交给导入编排（PlaylistImporter.importBytes）处理
 *
 * 生命周期：由 PlaylistImportUploadDialog 打开时 [start]，关闭时 [stop]。
 *
 * @param onFileReceived 收到文件的回调（NanoHTTPD 工作线程同步调用）。
 *   返回非空字符串 = 导入成功消息（透传给手机端页面显示）；
 *   返回 null = 导入失败（手机端显示通用失败文案）。
 */
class PlaylistUploadServer(
    private val context: Context,
    private val onFileReceived: (fileName: String, bytes: ByteArray) -> String?,
    private val port: Int = DEFAULT_PORT
) {

    companion object {
        /** 主端口（见 [LocalServerPorts] 端口总表；各服务主端口与备用段互不重叠） */
        const val DEFAULT_PORT = LocalServerPorts.PLAYLIST_UPLOAD

        /**
         * 专属备用端口（主端口 bind 失败时依次尝试），与其它服务端口不重叠。
         *
         * 电视上 18084 可能被系统服务或其它应用占用：旧实现只试主端口，失败即静默落到
         * 「服务器启动失败（端口被占）」，弹窗里只剩一行提示、没有二维码。
         */
        internal val FALLBACK_PORTS: List<Int> = LocalServerPorts.PLAYLIST_UPLOAD_FALLBACK

        /** 主端口在前、备用端口在后（去重）；纯函数便于单测 */
        internal fun candidatePorts(primary: Int = DEFAULT_PORT): List<Int> =
            LocalServerPorts.candidatePorts(primary, FALLBACK_PORTS)

        private const val TAG = "PlaylistUploadServer"

        /**
         * 上传体量上限，与 [PlaylistParsers.MAX_FILE_BYTES]（5MB）对齐。
         * 分块累积读取 + 硬上限截断，防同 LAN 谎报 Content-Length 导致 OOM（同 BackupTransferServer）。
         */
        const val MAX_UPLOAD_BYTES = PlaylistParsers.MAX_FILE_BYTES.toLong()
    }

    private var server: Impl? = null

    /** 实际监听端口（主端口被占时可能是备用端口） */
    private var boundPort: Int = port

    /** P1-1：一次性鉴权 token，随二维码 URL 下发（server 重启即更换） */
    private val authToken = LocalServerAuth.newToken()

    /** P1-1：带 token 的二维码 URL（手机浏览器打开后种 Cookie）。必须在 [start] 成功后调用 */
    fun buildUrl(ip: String): String = "http://$ip:$boundPort/?t=$authToken"

    fun start(): Boolean {
        if (server != null) return true
        for (candidate in candidatePorts(port)) {
            val impl = Impl(context, onFileReceived, candidate, authToken)
            try {
                impl.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
                server = impl
                boundPort = candidate
                AppLog.i(TAG, "started on port $candidate")
                return true
            } catch (e: Exception) {
                // 端口被占（BindException）或其它启动异常：记录后尝试下一个端口，不直接放弃
                AppLog.w(TAG, "start failed on port $candidate (${e.javaClass.simpleName}), trying next", e)
                runCatching { impl.stop() }
            }
        }
        return false
    }

    fun stop() {
        server?.let {
            try {
                it.stop()
                AppLog.i(TAG, "stopped")
            } catch (e: Exception) {
                AppLog.w(TAG, "stop error", e)
            }
        }
        server = null
    }

    // ---- NanoHTTPD 实现 ----

    private class Impl(
        private val context: Context,
        private val onFileReceived: (fileName: String, bytes: ByteArray) -> String?,
        port: Int,
        private val authToken: String
    ) : NanoHTTPD(port) {

        private val gson = Gson()

        override fun serve(session: IHTTPSession): Response {
            // P1-1：一次性 token 鉴权（query t= 或 Cookie auth=），拒绝同网段未授权访问
            if (!LocalServerAuth.isAuthorized(session, authToken)) return LocalServerAuth.forbidden(session)
            return when {
                session.uri == "/" && session.method == Method.GET -> servePage()
                session.uri == "/api/upload" && session.method == Method.POST -> handleUpload(session)
                else -> {
                    AppLog.w(TAG, "404 for ${session.method} ${session.uri}")
                    newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
                }
            }
        }

        private fun servePage(): Response {
            val response = newFixedLengthResponse(
                Response.Status.OK,
                "text/html; charset=UTF-8",
                buildUploadPageHtml(context)
            )
            response.addHeader("Set-Cookie", LocalServerAuth.cookieHeader(authToken))
            return response
        }

        private fun buildUploadPageHtml(context: Context): String {
            // JS 文案用 Gson 生成 STR JSON（自动转义引号/换行，避免破坏单引号字符串）
            val strMap = mapOf(
                "uploading" to context.getString(R.string.html_playlist_status_uploading),
                "uploadFailed" to context.getString(R.string.html_playlist_status_upload_failed),
                "importing" to context.getString(R.string.html_playlist_status_importing)
            )
            val strJson = gson.toJson(strMap)
            return """
<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<title>${context.getString(R.string.html_playlist_title)}</title>
<style>
*{box-sizing:border-box;margin:0;padding:0}
body{font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;background:#1a1a2e;color:#eee;min-height:100vh;padding:16px}
.card{background:#16213e;border-radius:16px;padding:24px;max-width:640px;margin:0 auto;box-shadow:0 8px 32px rgba(0,0,0,.3)}
h2{text-align:center;margin-bottom:4px;font-size:20px}
.sub{text-align:center;color:#888;font-size:13px;margin-bottom:20px}
.section{margin-bottom:20px}
.section h3{font-size:15px;color:#4ecca3;margin-bottom:10px}
.hint{color:#888;font-size:12px;margin-bottom:10px}
input[type=file]{width:100%;padding:10px;font-size:14px;background:#0a0a23;border:2px solid #0f3460;border-radius:8px;color:#eee;margin-bottom:8px}
.btn-upload{width:100%;padding:14px;font-size:16px;background:#4ecca3;color:#0a0a23;border:none;border-radius:10px;font-weight:600;cursor:pointer;margin-top:10px}
.btn-upload:active{background:#3db890}
.btn-upload:disabled{background:#555;color:#999}
.status{text-align:center;margin-top:12px;font-size:14px;min-height:20px;word-break:break-all}
.status.ok{color:#4ecca3}
.status.err{color:#e94560}
</style>
</head>
<body>
<div class="card">
<h2>${context.getString(R.string.html_playlist_title)}</h2>
<p class="sub">${context.getString(R.string.html_playlist_subtitle)}</p>

<div class="section">
<h3>${context.getString(R.string.html_playlist_section_upload)}</h3>
<div class="hint">${context.getString(R.string.html_playlist_accept_hint)}</div>
<input type="file" id="fileInput" accept=".m3u,.m3u8,.txt,.json,audio/x-mpegurl,text/plain,application/json">
<button class="btn-upload" id="uploadBtn" onclick="uploadPlaylist()">${context.getString(R.string.html_playlist_upload_btn)}</button>
</div>

<div id="status" class="status"></div>
</div>

<script>
var STR = $strJson;
${NetPageToken.JS}
function uploadPlaylist(){
  var input=document.getElementById('fileInput');
  var btn=document.getElementById('uploadBtn');
  if(!input.files||input.files.length===0){
    showStatus(STR.uploadFailed,'err');
    return;
  }
  var file=input.files[0];
  btn.disabled=true;
  btn.textContent=STR.uploading;
  showStatus(STR.uploading.replace('%s',file.name),'');
  var reader=new FileReader();
  reader.onload=function(){
    var blob=new Blob([reader.result]);
    fetch(apiUrl('/api/upload?name='+encodeURIComponent(file.name)),{method:'POST',body:blob})
      .then(function(r){return r.json()})
      .then(function(d){
        if(d.ok){
          showStatus(d.message,'ok');
          if(d.importing) setTimeout(function(){showStatus(STR.importing,'');},400);
        } else {
          showStatus(d.message||STR.uploadFailed,'err');
        }
      })
      .catch(function(e){
        showStatus(STR.uploadFailed+': '+e.message,'err');
      })
      .finally(function(){
        btn.disabled=false;
        btn.textContent=STR.uploadBtn;
      });
  };
  reader.onerror=function(){
    showStatus(STR.uploadFailed+': reader error','err');
    btn.disabled=false;
    btn.textContent=STR.uploadBtn;
  };
  reader.readAsArrayBuffer(file);
}

function showStatus(msg,type){
  var s=document.getElementById('status');
  s.textContent=msg;
  s.className='status'+(type?' '+type:'');
}
</script>
</body>
</html>
""".trimIndent()
        }

        /**
         * 上传歌单文件（raw body = 文件字节，文件名来自 query `name`）。
         *
         * 传输编码统一交给 [HttpRequestBody]（定长与 chunked 都支持），任何拒绝路径都断连——
         * 把未消费的 body 留在 keep-alive 连接上会让同连接的下一跳变成 `400 Bad Request`，
         * 浏览器端只剩一句 "Failed to fetch"。
         * 不在此处 `read 到 -1`：keep-alive 上会阻塞至 SO_TIMEOUT（2026-09-18 实测）。
         */
        private fun handleUpload(session: IHTTPSession): Response {
            return try {
                val fileName = session.parameters["name"]?.firstOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: "playlist.txt"
                when (val body = session.readRequestBody(MAX_UPLOAD_BYTES)) {
                    is HttpRequestBody.Result.OverLimit -> {
                        AppLog.w(TAG, "上传拒绝: 超过 ${MAX_UPLOAD_BYTES / 1024 / 1024}MB 上限 ($fileName)")
                        jsonResponse(false, context.getString(R.string.html_playlist_too_large)).noKeepAlive()
                    }
                    is HttpRequestBody.Result.Malformed -> {
                        AppLog.w(TAG, "上传失败: 请求体不完整 ${body.detail} ($fileName)")
                        jsonResponse(false, context.getString(R.string.html_playlist_import_failed) + ": " + body.detail).noKeepAlive()
                    }
                    is HttpRequestBody.Result.Read -> {
                        if (body.bytes.isEmpty()) {
                            AppLog.w(TAG, "上传失败: 请求体为空 ($fileName)")
                            return jsonResponse(false, context.getString(R.string.html_playlist_empty))
                        }
                        AppLog.w(TAG, "上传到达: $fileName (${body.bytes.size} bytes)")
                        val message = onFileReceived.invoke(fileName, body.bytes)
                        if (message != null) {
                            jsonResponse(true, message)
                        } else {
                            jsonResponse(false, context.getString(R.string.html_playlist_import_failed))
                        }
                    }
                }
            } catch (e: Exception) {
                AppLog.e(TAG, "upload failed", e)
                jsonResponse(
                    false,
                    context.getString(R.string.html_playlist_import_failed) + ": " + (e.message ?: e.javaClass.simpleName)
                ).noKeepAlive()
            }
        }

        private fun jsonResponse(ok: Boolean, message: String): Response {
            val json = gson.toJson(mapOf("ok" to ok, "message" to message))
            return newFixedLengthResponse(
                Response.Status.OK,
                "application/json; charset=UTF-8",
                json
            )
        }
    }
}