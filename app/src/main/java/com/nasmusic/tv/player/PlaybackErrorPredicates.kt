package com.nasmusic.tv.player

import androidx.media3.common.PlaybackException
import java.io.FileNotFoundException

/**
 * 播放错误的**语义判定**扩展（与 [isFlacUnsupported] 同一风格）。
 *
 * ⛔ 只判「错误长什么样」，不含任何 Player 操作——操作留在 [PlayerManager.onPlayerError]。
 */
private const val MAX_CAUSE_DEPTH = 8

/**
 * 判断一个播放错误**是不是**「本地已下载音频文件丢失」：
 *
 * Media3 `FileDataSource` 打开一个已不存在的本地文件时抛
 * `FileDataSourceException(FileNotFoundException)`，cause 链里能找到 `FileNotFoundException`
 *（底层 `ErrnoException: ENOENT`）。
 *
 * ## 为什么需要
 *
 * 用户卸载 app → 系统清空 `Android/data/<pkg>/files/Music/`（**这是正常行为**，见所有者
 * 2026-12-03 确认）。之后若「导入数据」只还原了数据库（`storageType=DOWNLOAD` + 绝对 path
 * 还在库里），而音频文件没跟着回来 ⇒ 播放时直接 `ENOENT`。
 *
 * 旧行为：把这个错误裸抛给用户（「Source error」），不回退、不提示，体验差。
 */
internal fun PlaybackException.isLocalFileMissing(): Boolean {
    var cause: Throwable? = this.cause
    var depth = 0
    while (cause != null && depth < MAX_CAUSE_DEPTH) {
        if (cause is FileNotFoundException) return true
        cause = cause.cause
        depth++
    }
    return false
}
