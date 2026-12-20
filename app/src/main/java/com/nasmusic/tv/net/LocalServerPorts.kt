package com.nasmusic.tv.net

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
     * 构造期就确定端口的服务（直接继承 NanoHTTPD、无法在 start 失败后重试）使用：
     * 先探测候选端口，返回第一个能 bind 的；全部被占时返回主端口（由 start 报失败）。
     */
    fun firstBindablePort(primary: Int, fallback: List<Int>): Int {
        for (candidate in candidatePorts(primary, fallback)) {
            try {
                ServerSocket().use { socket ->
                    socket.reuseAddress = true
                    socket.bind(InetSocketAddress(candidate))
                }
                return candidate
            } catch (_: IOException) {
                // 端口被占，试下一个
            }
        }
        return primary
    }
}
