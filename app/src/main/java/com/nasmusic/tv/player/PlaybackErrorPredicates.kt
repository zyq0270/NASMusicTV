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

/**
 * 判断一个播放错误**是不是**「容器/格式本机解不了」：
 *
 * APE / WMA / AIFF 这类格式没有对应的解封装器，Media3 在没有匹配的 `Extractor` 时会抛
 * `UnrecognizedInputFormatException("None of the available extractors ... could read the stream")`，
 * 并被包进 `PlaybackException(errorCode=ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED)`。
 *
 * ## 为什么需要
 *
 * 点播前的 [com.nasmusic.tv.util.AudioPlaybackSupport] 已经拦掉了「后缀可判」的情况；
 * 这条是**兜底**——后缀伪装、无后缀直链、或将来新增的冷门格式漏网时，
 * 用户不该看到笼统的「播放失败」，而应看到「该格式不支持播放」。
 *
 * ⚠️ 只匹配 `UNSUPPORTED` 语义：`CONTAINER_MALFORMED`（文件损坏）不算，那是另一条提示。
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun PlaybackException.isUnrecognizedFormat(): Boolean {
    if (errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED) return true
    var cause: Throwable? = this.cause
    var depth = 0
    while (cause != null && depth < MAX_CAUSE_DEPTH) {
        // Media3 1.2.1 里它在 exoplayer.source（不是 extractor 包）——import 错包会 Unresolved reference。
        if (cause is androidx.media3.exoplayer.source.UnrecognizedInputFormatException) return true
        cause = cause.cause
        depth++
    }
    return false
}
