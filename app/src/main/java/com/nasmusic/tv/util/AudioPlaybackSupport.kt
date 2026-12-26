package com.nasmusic.tv.util

import com.nasmusic.tv.data.model.Song
import java.util.Locale

/**
 * 音频格式**可播放性**判定表（纯 JVM，无 Android / Compose 依赖）。
 *
 * ## 与 [AudioFormatCatalog] 的分工（⛔ 不要合并）
 *
 * | 表 | 回答的问题 | 数据来源 |
 * |---|---|---|
 * | [AudioFormatCatalog] | 「这个文件**是什么格式**」（编码 / 容器标签） | 后缀 / MIME / 后端字段 |
 * | 本表 | 「这个格式**本机能不能播**」（拦不拦、置不置灰） | Media3 解封装器 + 系统解码器 + 自研 DSD |
 *
 * 两张表**故意分开**：标签目录要覆盖网盘白名单里全部 30 种后缀（含 `.au`/`.cda` 这类根本放不了的），
 * 而能力表只关心「能不能出声」。将来真接了 APE 解码，只需把 `ape` 从
 * [UNSUPPORTED_EXT] 挪到 [SUPPORTED_EXT]，UI 角标与点播前拦截自动跟着变，不用再动一遍各处判断。
 *
 * ## 三态而非两态
 *
 * - [Support.SUPPORTED]：本机有解封装器（PCM 直通或系统解码器），直接放。
 * - [Support.UNSUPPORTED]：**确定**放不了（如 APE：Media3 1.2.1 无解封装器、系统无解码器）。
 *   点播前拦截，明确告知，不让它进 Media3 抛 `UnrecognizedInputFormatException`。
 * - [Support.UNKNOWN]：判不了 / 由服务端决定。**放行**，失败时走兜底的明确文案。
 *   典型是 NAS 源：Jellyfin 的 `universal` 端点会把白名单外的冷门格式**服务端转码**后送出
 *   （见 `backend/impl/JellyfinAdapter.kt`），本机按后缀拒绝就会把本来能播的歌误杀。
 *
 * ## 判定顺序（宁可误拒，不错放）
 *
 * 1. 取文件名后缀（先剥 `?query` 与 `#fragment`，只接受 1..5 位字母数字）；
 * 2. 后缀命中 [UNSUPPORTED_EXT] → `UNSUPPORTED`；
 * 3. 后缀命中 [SUPPORTED_EXT] → `SUPPORTED`；
 * 4. 其余（无后缀 / 未收录）→ `UNKNOWN`。
 *
 * ⚠️ 魔数确认（读文件头 `MAC `）放在调用方按需做，本对象保持**纯函数**以便单测：
 * 后缀可信度足够高，而网盘 / 流式 URL 读文件头要么要额外一次 Range 请求、要么根本拿不到。
 */
object AudioPlaybackSupport {

    enum class Support { SUPPORTED, UNSUPPORTED, UNKNOWN }

    /**
     * @param support 判定结果
     * @param formatLabel 用户可读的格式名（`APE` / `WMA` / `FLAC`…），供提示文案的 `%1$s` 用；
     *        无法判定时为空串，调用方改用通用文案。
     */
    data class Verdict(val support: Support, val formatLabel: String)

    /**
     * **确定放不了**的后缀。
     *
     * 依据（Media3 1.2.1 `DefaultExtractorsFactory` 的解封装器集合 + 系统 MediaCodec）：
     * - `ape`：Monkey's Audio，无解封装器（本表里唯一「常见且完全放不了」的格式）
     * - `wma`：ASF 容器，无解封装器（本地扫描白名单会收 `.wma`，属「能看不能放」）
     * - `aif`/`aiff`/`aifc`：无 AIFF 解封装器
     * - `wv`/`tta`/`tak`/`mpc`：WavPack / TTA / TAK / Musepack，均无解封装器
     * - `ra`/`au`/`snd`：RealAudio、Sun AU，均无解封装器
     * - `cda`：CD 音轨索引占位，本身不含音频数据
     * - `dts`/`dtshd`：DTS 裸流，无独立解封装器（容器内的 DTS 另论，见 MKA 分支）
     * - `mid`/`midi`：MIDI 不是音频采样流
     */
    private val UNSUPPORTED_EXT = setOf(
        "ape", "wma",
        "aif", "aiff", "aifc",
        "wv", "tta", "tak", "mpc",
        "ra", "au", "snd",
        "cda", "dts", "dtshd",
        "mid", "midi",
    )

    /**
     * **确定能放**的后缀。
     *
     * - `mp3`/`mp2`/`mp1`：Mp3Extractor
     * - `flac`：FlacExtractor（⚠️ API≤22 的通用 OMX 设备会在解封装层熔断，见 FlacGuard，
     *   那是**设备**限制，不是格式不支持，故仍归 SUPPORTED，错误由 FLAC 专属提示处理）
     * - `m4a`/`m4b`/`m4r`/`mp4`：Mp4Extractor（AAC / ALAC / Opus 视设备解码器）
     * - `aac`：AdtsExtractor
     * - `ogg`/`oga`/`opus`：OggExtractor（Vorbis / Opus / FLAC-in-Ogg）
     * - `wav`：WavExtractor（PCM / A-law / μ-law / ADPCM / MP3-in-WAV）
     * - `amr`：AmrExtractor（NB / WB）
     * - `ac3`/`eac3`/`ec3`：Ac3Extractor（解码 / 直通视设备）
     * - `mka`/`webm`：MatroskaExtractor（内嵌 DTS / TrueHD 视设备）
     * - `dsf`/`dff`：**自研** DSD 解封装（`player/dsd/`，DFF 的 DST 压缩不支持）
     */
    private val SUPPORTED_EXT = setOf(
        "mp3", "mp2", "mp1",
        "flac",
        "m4a", "m4b", "m4r", "mp4",
        "aac",
        "ogg", "oga", "opus",
        "wav",
        "amr",
        "ac3", "eac3", "ec3",
        "mka", "webm",
        "dsf", "dff",
    )

    /**
     * 判定一首歌能不能播。
     *
     * @param song 歌曲；取 `path`（本地文件 / 网盘原件路径，最可信）优先，缺省回退 `streamUrl`。
     */
    fun of(song: Song): Verdict {
        val raw = song.path?.takeIf { it.isNotBlank() } ?: song.streamUrl
        val verdict = ofPathOrUrl(raw)
        // NAS（Jellyfin / Navidrome / Subsonic / 飞牛 / 导流雨）等「由服务端决定」的源：
        // 即便后缀命中不支持也降级 UNKNOWN —— Jellyfin universal 会服务端转码，按后缀拒绝会误杀。
        // 只有「文件直连」的两类源（本地文件、百度网盘直链）才严格拒绝。
        if (!isDirectFileSource(song) && verdict.support == Support.UNSUPPORTED) {
            return verdict.copy(support = Support.UNKNOWN)
        }
        return verdict
    }

    /** 便捷判定：是否**确定**放不了（UI 置灰 / 角标 / 点播前拦截统一用这个）。 */
    fun isUnsupported(song: Song): Boolean = of(song).support == Support.UNSUPPORTED

    /**
     * 从 [startIndex] 起**向后**找第一个能播的曲目下标；找不到返回 null。
     *
     * 纯函数（无 Android / Player 依赖），供 `PlayerViewModel.playQueue` 的起点重定位与单测共用。
     * 只跳过 [Support.UNSUPPORTED]；`UNKNOWN` 一律放行（NAS 源可能由服务端转码）。
     *
     * ## ⛔ 有意**不回绕**（所有者 2026-12-26 裁决）
     *
     * 起点之后全是不支持格式时返回 null，**即使起点之前有能播的**。理由：顺序/循环语义下
     * 「点哪首就从哪首往后」，回绕会让用户听到一首不在预期位置的歌；宁可提示「不支持」并保持不动。
     * ⛔ 不要"顺手"改成回绕——那是产品决策，不是实现缺陷。
     */
    fun firstPlayableIndex(songs: List<Song>, startIndex: Int): Int? {
        if (songs.isEmpty()) return null
        val from = startIndex.coerceIn(0, songs.lastIndex)
        for (i in from..songs.lastIndex) {
            if (!isUnsupported(songs[i])) return i
        }
        return null
    }

    /**
     * 后缀判定（不做源类型降级）。
     *
     * @param raw 文件名、路径或 URL；`?query` 与 `#fragment` 先剥离
     *        （网盘直链常带 `?token=...flac`，不剥会被 query 里的后缀带偏）。
     */
    fun ofPathOrUrl(raw: String?): Verdict {
        val ext = extensionOf(raw) ?: return Verdict(Support.UNKNOWN, "")
        return when (ext) {
            in UNSUPPORTED_EXT -> Verdict(Support.UNSUPPORTED, labelOf(ext))
            in SUPPORTED_EXT -> Verdict(Support.SUPPORTED, labelOf(ext))
            else -> Verdict(Support.UNKNOWN, labelOf(ext))
        }
    }

    /** 后缀 → 用户可读格式名（`ape` → `APE`，`dsf` → `DSF`，`ogg` → `OGG`）。 */
    fun labelOfExtension(ext: String?): String =
        ext?.trim()?.lowercase(Locale.US)?.removePrefix(".")?.let(::labelOf).orEmpty()

    /**
     * 是否「文件直连」源：本地文件（含下载目录）与百度网盘。
     *
     * 这两类是**原件直传**（网盘直链 / 本地文件），本机解不了就是解不了；
     * 其余源（NAS / 网络音乐 API）都可能是服务端转码或重新取链，不该按后缀预判。
     */
    private fun isDirectFileSource(song: Song): Boolean =
        song.isLocalSong || song.storageType != null || song.networkSource == BAIDU_SOURCE

    /**
     * 取可信后缀：剥 `#fragment` → 剥 `?query` → 取末段文件名 → 只接受 1..5 位字母数字。
     *
     * ⚠️ 与 [AudioFormatCatalog.fromPathOrUrl] 同口径，但**不要求**后缀在标签白名单内：
     * 能力表必须能对 `.au`/`.cda` 这类「标签目录里没有」的后缀也给出 `UNSUPPORTED`。
     */
    private fun extensionOf(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val clean = raw.substringBefore('#').substringBefore('?').trim()
        if (clean.isEmpty()) return null
        val fileName = clean.substringAfterLast('/').substringAfterLast('\\')
        val dot = fileName.lastIndexOf('.')
        if (dot < 0 || dot == fileName.length - 1) return null
        val ext = fileName.substring(dot + 1)
        if (ext.length !in 1..5 || ext.any { !it.isLetterOrDigit() }) return null
        return ext.lowercase(Locale.US)
    }

    private fun labelOf(ext: String): String =
        AudioFormatCatalog.fromExtension(ext)?.let { it.container.ifBlank { it.codec } }
            ?: ext.uppercase(Locale.US)

    /**
     * 百度网盘源的 `networkSource` 值。
     *
     * ⛔ 不抽到 [NetworkSongId]：那里只登记「网络音乐链路」的注册源键（meting / lx_http），
     * 网盘是 NAS 类目录服务、`sourceId` 定义在 `BaiduNetdiskService`，混进去会破坏红线 2 的语义。
     */
    private const val BAIDU_SOURCE = "baidu"
}