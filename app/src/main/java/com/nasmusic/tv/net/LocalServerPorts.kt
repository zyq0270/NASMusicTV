package com.nasmusic.tv.net

import fi.iki.elonen.NanoHTTPD
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket

/**
 * 内嵌 HTTP 服务端口总表（唯一真源）。
 *
 * 6 个扫码服务各自独占一个主端口，并各自拥有一段互不重叠的专属备用端口段
 * （主端口被占时按顺序尝试）。任何两个服务的候选端口集合都不相交，
 * 因此同一台电视上多个服务同时启动也不会互相抢占端口。
 *
 * 约定：新增内嵌 HTTP 服务必须在此登记主端口与专属备用段，并保证：
 * - 各主端口互不相同；
 * - 各备用段互不重叠、且不包含任何主端口。
 * 门禁 `LocalServerPortsGateTest` 断言这些不变式。
 */
object LocalServerPorts {

    const val LOCAL_INPUT = 18080
    const val BACKUP_TRANSFER = 18081
    const val REMOTE_CONTROL = 18082
    const val MODEL_TRANSFER = 18083
    const val PLAYLIST_UPLOAD = 18084
    const val SERVER_CONFIG_TRANSFER = 18085

    /** 各服务专属备用端口段（互不重叠、不落在主端口上） */
    internal val LOCAL_INPUT_FALLBACK: List<Int> = (18086..18089).toList()
    internal val BACKUP_TRANSFER_FALLBACK: List<Int> = (18090..18093).toList()
    internal val REMOTE_CONTROL_FALLBACK: List<Int> = (18094..18097).toList()
    internal val MODEL_TRANSFER_FALLBACK: List<Int> = (18098..18101).toList()
    internal val PLAYLIST_UPLOAD_FALLBACK: List<Int> = (18102..18105).toList()
    internal val SERVER_CONFIG_TRANSFER_FALLBACK: List<Int> = (18106..18109).toList()

    /** 主端口在前、备用端口在后（去重）；纯函数便于单测 */
    fun candidatePorts(primary: Int, fallback: List<Int>): List<Int> =
        (listOf(primary) + fallback).distinct()

    /** 所有主端口（供门禁断言唯一性） */
    val allPrimaryPorts: List<Int> = listOf(
        LOCAL_INPUT,
        BACKUP_TRANSFER,
        REMOTE_CONTROL,
        MODEL_TRANSFER,
        PLAYLIST_UPLOAD,
        SERVER_CONFIG_TRANSFER
    )

    /** 每个服务自己的完整候选端口集合（供门禁断言两两不相交） */
    val candidatesByService: List<Pair<String, List<Int>>> = listOf(
        "LocalInputServer" to candidatePorts(LOCAL_INPUT, LOCAL_INPUT_FALLBACK),
        "BackupTransferServer" to candidatePorts(BACKUP_TRANSFER, BACKUP_TRANSFER_FALLBACK),
        "RemoteControlServer" to candidatePorts(REMOTE_CONTROL, REMOTE_CONTROL_FALLBACK),
        "ModelTransferServer" to candidatePorts(MODEL_TRANSFER, MODEL_TRANSFER_FALLBACK),
        "PlaylistUploadServer" to candidatePorts(PLAYLIST_UPLOAD, PLAYLIST_UPLOAD_FALLBACK),
        "ServerConfigTransferServer" to candidatePorts(SERVER_CONFIG_TRANSFER, SERVER_CONFIG_TRANSFER_FALLBACK)
    )

    /**
     * P4（2026-12-21 复审）：给**直接继承 NanoHTTPD** 的服务用（[ModelTransferServer] /
     * [ServerConfigTransferServer]）的端口容错工厂。
     *
     * ## 为什么不用「构造期先探测端口」
     *
     * nanohttpd 2.3.1 的 `myPort` 是 `private final int`，也**没有** `setPort()`
     * （只有 `getListeningPort()` / `setServerSocketFactory()`）⇒ 继承式服务一旦在构造时
     * 定下端口，`start()` 失败就再无退路。旧实现用 [firstBindablePort] 在**构造期**试绑选端口，
     * 而真正 bind 发生在之后的 `startServer()`：中间隔着整个对话框存活期（TOCTOU），
     * 期间端口被别的进程抢走就直接启动失败，且与另外 4 个「start 时逐候选重试」的服务行为不一致。
     *
     * ## 做法
     *
     * [NanoHTTPD.start] 先调 `getServerSocketFactory().create()` 拿 socket，再由监听线程
     * `socket.bind(InetSocketAddress(myPort))`。我们交一个**接管 bind 的 ServerSocket**：
     * 忽略请求的 myPort，按候选顺序试绑第一个成功的端口。于是候选端口的判定被推迟到
     * **真正 bind 的那一刻**，TOCTOU 窗口从「整个对话框生命周期」缩到微秒级。
     * 实际端口由 `getListeningPort()` 读回。
     */
    internal fun bindAtStartServerSocketFactory(primary: Int, fallback: List<Int>): NanoHTTPD.ServerSocketFactory {
        val candidates = candidatePorts(primary, fallback)
        return NanoHTTPD.ServerSocketFactory { RetryingBindServerSocket(candidates) }
    }

    /**
     * 按候选顺序在 [bind] 时试绑的服务端 socket（见 [bindAtStartServerSocketFactory]）。
     *
     * ⚠️ 故意忽略调用方传入的 `endpoint`：NanoHTTPD 会用构造期定死的 myPort 调 bind，
     * 端口选择权必须留在本类。hostname 统一取通配（与旧实现 `NanoHTTPD(port)` 行为一致）。
     */
    internal class RetryingBindServerSocket(
        private val candidates: List<Int>,
    ) : ServerSocket() {

        /** 最终成功绑定的端口（未成功时为 -1） */
        var boundPort: Int = -1
            private set

        override fun bind(endpoint: java.net.SocketAddress?, backlog: Int) {
            var lastError: IOException? = null
            for (candidate in candidates) {
                try {
                    super.bind(InetSocketAddress(candidate), backlog)
                    boundPort = candidate
                    return
                } catch (e: IOException) {
                    lastError = e
                }
            }
            throw lastError ?: IOException("no candidate port bindable: $candidates")
        }
    }
}
