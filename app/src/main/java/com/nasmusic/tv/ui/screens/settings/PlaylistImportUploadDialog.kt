package com.nasmusic.tv.ui.screens.settings

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.nasmusic.tv.R
import com.nasmusic.tv.net.PlaylistUploadServer
import com.nasmusic.tv.ui.components.FocusableSurface
import com.nasmusic.tv.ui.components.responsiveDialogSize
import com.nasmusic.tv.ui.components.LocalFocusableContentColor
import com.nasmusic.tv.ui.components.portraitTouchTarget
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.NasMusicColors
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.util.LinkUtils
import com.nasmusic.tv.util.NetworkUtils
import com.nasmusic.tv.util.QrCodeGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.nasmusic.tv.ui.theme.FlatShape
import com.nasmusic.tv.ui.theme.FlatSpace
import com.nasmusic.tv.ui.theme.FlatMotion

/**
 * 歌单扫码上传弹窗（阶段5.5，替代 SAF 文件选择器）
 *
 * 打开时启动 [PlaylistUploadServer]，显示二维码供手机扫码。
 * 手机扫码后浏览器打开上传页，选择 m3u/txt/json 歌单文件上传，
 * 电视端回调 [onFileReceived] 走 PlaylistImporter.importBytes 导入链路。
 * 关闭弹窗时自动停止 server。
 *
 * @param onFileReceived 收到歌单文件的回调（NanoHTTPD 工作线程同步调用，
 *   由 ViewModel 桥接 suspend 导入），返回非空 = 成功消息，null = 失败。
 * @param onDismiss 关闭弹窗
 */
@Composable
fun PlaylistImportUploadDialog(
    onFileReceived: (fileName: String, bytes: ByteArray) -> String?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var qrFailed by remember { mutableStateOf(false) }
    var serverUrl by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf(context.getString(R.string.playlist_upload_starting)) }
    val server = remember { PlaylistUploadServer(context, onFileReceived) }
    val closeFocusRequester = remember { FocusRequester() }

    // 启动/停止服务器
    DisposableEffect(Unit) {
        val ip = NetworkUtils.getLocalIpAddress()
        if (ip != null) {
            // 先 start 再 buildUrl：主端口被占时 server 会依次尝试备用端口，
            // URL 必须用实际监听端口（旧实现先 buildUrl 且只试主端口 ⇒ 被占时弹窗无二维码）
            val started = server.start()
            status = if (started) {
                context.getString(R.string.playlist_upload_waiting)
            } else {
                context.getString(R.string.playlist_upload_start_failed)
            }
            // C39：原实现在 `server.start()` **之前**就无条件写 qrBitmap / serverUrl
            // ⇒ 启动失败时界面照样渲染二维码和可点 URL（用户扫一个连不上的地址），
            // 而 `qrBitmap?.let` 包着的那块又把失败文案挡住看不见。现在只有 started 才赋值。
            if (started) {
                val url = server.buildUrl(ip)
                // 日志不记 token，只记地址与端口
                AppLog.i("PlaylistImportUploadDialog", "server started at ${url.substringBefore("?")}")
                serverUrl = url
            } else {
                AppLog.e("PlaylistImportUploadDialog", "server start failed on all candidate ports")
            }
        } else {
            AppLog.w("PlaylistImportUploadDialog", "no IP address")
            status = context.getString(R.string.playlist_upload_no_ip)
        }
        onDispose {
            server.stop()
        }
    }

    // r10（2026-12-20 用户反馈「电视上导入歌单弹窗没有二维码」）：位图生成改成随 serverUrl 触发的
    // LaunchedEffect —— 失败重试一次，仍失败则给出**可见原因**。旧实现只在 DisposableEffect 里
    // 发射一次，任何失败（含 zxing 异常）都会让弹窗只剩「等待手机上传歌单文件」、二维码区空白，
    // 用户看到的就是「没有二维码」。
    LaunchedEffect(serverUrl) {
        val url = serverUrl ?: return@LaunchedEffect
        var bmp: Bitmap? = null
        repeat(2) { attempt ->
            if (bmp == null) {
                bmp = withContext(Dispatchers.Default) { QrCodeGenerator.generateQrBitmap(url, 360) }
                if (bmp == null) AppLog.w("PlaylistImportUploadDialog", "QR bitmap attempt ${attempt + 1} failed")
            }
        }
        qrBitmap = bmp
        qrFailed = bmp == null
        if (bmp == null) AppLog.e("PlaylistImportUploadDialog", "QR bitmap generation failed")
    }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        // BACK 键必须在 Dialog 内部注册（Dialog 独立窗口吞掉系统 BACK 事件）
        BackHandler {
            onDismiss()
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xB3000000)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .then(responsiveDialogSize(560.dp))
                    .heightIn(max = maxHeight - 32.dp)
                    .verticalScroll(rememberScrollState())
                    .background(NasMusicColors.Surface, FlatShape.lg)
                    .padding(FlatSpace.s6),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.playlist_upload_title),
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.subtitle()
                )
                Spacer(modifier = Modifier.height(8.dp))

                qrBitmap?.let { bitmap ->
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.playlist_upload_qr_desc),
                        modifier = Modifier.size(280.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.playlist_upload_scan_hint),
                        color = NasMusicColors.TextPrimary,
                        fontSize = FontSize.button()
                    )
                    Text(
                        text = stringResource(R.string.playlist_upload_formats_hint),
                        color = NasMusicColors.TextSecondary,
                        fontSize = FontSize.body()
                    )
                } ?: run {
                    // 无 QR 时显示状态（r10：二维码生成失败要说清原因，不能只显示「等待上传」）
                    Spacer(modifier = Modifier.height(40.dp))
                    Text(
                        text = if (qrFailed) stringResource(R.string.playlist_upload_qr_failed) else status,
                        color = NasMusicColors.Warning,
                        fontSize = FontSize.button()
                    )
                    Spacer(modifier = Modifier.height(40.dp))
                }
                // 地址始终可见（二维码未生成时也能在手机浏览器手输；token 已含在 URL 里）
                serverUrl?.let { url ->
                    Spacer(modifier = Modifier.height(6.dp))
                    FocusableSurface(
                        onClick = { LinkUtils.openInBrowser(context, url) },
                        shape = FlatShape.xs,
                        animationDurationMs = FlatMotion.QUICK,
                        contentColor = NasMusicColors.Primary,
                        ) {
                        Text(
                            text = url,
                            color = NasMusicColors.Primary,
                            fontSize = FontSize.small(),
                            modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s1)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // 关闭按钮
                Row(
                    horizontalArrangement = Arrangement.spacedBy(FlatSpace.s2)
                ) {
                    FocusableSurface(
                        onClick = { onDismiss() },
                        modifier = Modifier
                            .width(120.dp)
                            // 44dp 在竖屏只有 36.1 物理 dp ❌ → §2.7 换算抬到 56dp
                            .height(portraitTouchTarget(44.dp)),
                        shape = FlatShape.sm,
                        animationDurationMs = FlatMotion.QUICK,
                        contentColor = NasMusicColors.Primary,
                        focusRequester = closeFocusRequester,
                        requestFocusOnLaunch = true
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.common_close),
                                color = LocalFocusableContentColor.current,
                                fontSize = FontSize.button()
                            )
                        }
                    }
                }
            }
        }
    }
}