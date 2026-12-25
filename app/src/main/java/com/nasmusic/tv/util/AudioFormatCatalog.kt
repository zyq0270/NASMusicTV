package com.nasmusic.tv.util

import com.nasmusic.tv.data.model.SongTechnicalInfo
import java.util.Locale

/**
 * 音频编码 / 容器格式目录与展示合并规则（纯 JVM，无 Android / Compose 依赖）。
 *
 * 背景：「歌曲信息」面板的「编码格式 / 容器格式」原样展示后端返回的字符串，
 * 且网络歌曲、百度网盘歌曲被直接置 null，导致 DSD/DSF/DFF 等格式完全不显示。
 * 这里统一三件事：
 * 1. 按文件后缀 / URL 后缀（剥离 query、fragment 后白名单匹配）/ MIME / 后端 codec 推断标签；
 * 2. 把 NAS 各后端五花八门的 codec / container 写法归一成用户可读标签（如 dsf/dff → 编码 DSD、容器 DSF/DFF）；
 * 3. 与流头探测结果（[AudioHeaderProbe]）合并时，以魔数/头解析出的真实参数优先。
 */
object AudioFormatCatalog {

    data class FormatLabels(val codec: String, val container: String)

    private val BY_EXT: Map<String, FormatLabels> = mapOf(
        "dsf" to FormatLabels("DSD", "DSF"),
        "dff" to FormatLabels("DSD", "DFF"),
        "dsd" to FormatLabels("DSD", "DSD"),
        "flac" to FormatLabels("FLAC", "FLAC"),
        "mp3" to FormatLabels("MP3", "MP3"),
        // m4a / mp4 是容器，编码可能是 AAC 或 ALAC：编码留空交给 stsd 探测，不乱猜 AAC
        "m4a" to FormatLabels("", "M4A"),
        "m4b" to FormatLabels("", "M4A"),
        "mp4" to FormatLabels("", "MP4"),
        "aac" to FormatLabels("AAC", "AAC"),
        "wav" to FormatLabels("PCM", "WAV"),
        "aif" to FormatLabels("PCM", "AIFF"),
        "aiff" to FormatLabels("PCM", "AIFF"),
        "aifc" to FormatLabels("PCM", "AIFF"),
        "ogg" to FormatLabels("Vorbis", "OGG"),
        "oga" to FormatLabels("Vorbis", "OGG"),
        "opus" to FormatLabels("Opus", "OGG"),
        "ape" to FormatLabels("APE", "APE"),
        "wv" to FormatLabels("WavPack", "WV"),
        "wma" to FormatLabels("WMA", "WMA"),
        "tta" to FormatLabels("TTA", "TTA"),
        "tak" to FormatLabels("TAK", "TAK"),
        "ac3" to FormatLabels("AC-3", "AC-3"),
        "eac3" to FormatLabels("E-AC-3", "E-AC-3"),
        "ec3" to FormatLabels("E-AC-3", "E-AC-3"),
        "dts" to FormatLabels("DTS", "DTS"),
        "mka" to FormatLabels("", "MKA"),
    )

    fun fromExtension(ext: String?): FormatLabels? {
        val key = ext?.trim()?.lowercase(Locale.US)?.removePrefix(".") ?: return null
        return BY_EXT[key]
    }

    /** 从本地路径、网盘路径或 URL 后缀推断；query 与 fragment 先剥离，后缀必须在白名单内。 */
    fun fromPathOrUrl(raw: String?): FormatLabels? {
        if (raw.isNullOrBlank()) return null
        val clean = raw.substringBefore('#').substringBefore('?').trim()
        val fileName = clean.substringAfterLast('/').substringAfterLast('\\')
        val dot = fileName.lastIndexOf('.')
        if (dot < 0 || dot == fileName.length - 1) return null
        val ext = fileName.substring(dot + 1)
        if (ext.length !in 1..5 || ext.any { !it.isLetterOrDigit() }) return null
        return fromExtension(ext)
    }

    fun fromMime(mime: String?): FormatLabels? {
        val m = mime?.substringBefore(';')?.trim()?.lowercase(Locale.US) ?: return null
        return when (m) {
            "audio/x-dsf", "audio/dsf" -> FormatLabels("DSD", "DSF")
            "audio/x-dff", "audio/dff" -> FormatLabels("DSD", "DFF")
            "audio/x-dsd", "audio/dsd" -> FormatLabels("DSD", "DSF")
            "audio/flac", "audio/x-flac" -> FormatLabels("FLAC", "FLAC")
            "audio/mpeg", "audio/mp3" -> FormatLabels("MP3", "MP3")
            "audio/mp4", "audio/x-m4a", "audio/m4a" -> FormatLabels("", "M4A")
            "audio/aac", "audio/aacp" -> FormatLabels("AAC", "AAC")
            "audio/wav", "audio/x-wav", "audio/wave" -> FormatLabels("PCM", "WAV")
            "audio/aiff", "audio/x-aiff" -> FormatLabels("PCM", "AIFF")
            "audio/ogg", "application/ogg" -> FormatLabels("Vorbis", "OGG")
            "audio/opus" -> FormatLabels("Opus", "OGG")
            "audio/ape", "audio/x-ape" -> FormatLabels("APE", "APE")
            "audio/x-ms-wma" -> FormatLabels("WMA", "WMA")
            "audio/webm" -> FormatLabels("Opus", "WebM")
            else -> null
        }
    }

    /** 后端 codec 归一：dsf/dff/dsd → DSD，pcm_* → PCM，dca → DTS，其余常见编码对齐大小写。 */
    fun normalizeCodec(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        fromMime(trimmed)?.codec?.takeIf { it.isNotBlank() }?.let { return it }
        val c = trimmed.substringBefore(';').trim().lowercase(Locale.US)
            .removePrefix("audio/")
        return when {
            c == "dsf" || c == "dff" || c == "dsd" || c.startsWith("dsd") && c.drop(3).all { it.isDigit() } -> "DSD"
            c.startsWith("pcm") -> "PCM"
            c == "mp3" || c == "mpeg" || c == "mpg" -> "MP3"
            c == "mp2" -> "MP2"
            c == "flac" || c == "x-flac" -> "FLAC"
            c == "aac" || c == "aac_lc" || c == "mp4a" || c == "x-aac" -> "AAC"
            c == "alac" -> "ALAC"
            c == "vorbis" -> "Vorbis"
            c == "opus" -> "Opus"
            c == "wma" || c == "wmav1" || c == "wmav2" || c == "wmapro" || c == "wmalossless" || c == "x-ms-wma" -> "WMA"
            c == "ac3" || c == "ac-3" -> "AC-3"
            c == "eac3" || c == "ec3" || c == "e-ac-3" -> "E-AC-3"
            c == "dca" || c == "dts" -> "DTS"
            c == "ape" -> "APE"
            c == "wavpack" || c == "wv" -> "WavPack"
            c == "truehd" -> "TrueHD"
            c == "tta" -> "TTA"
            c == "tak" -> "TAK"
            c == "unknown" || c == "audio" || c == "binary/octet-stream" -> ""
            else -> trimmed.substringBefore(';').trim().uppercase(Locale.US)
        }
    }

    /**
     * 后端 container 归一。兼容 FFmpeg 风格的逗号分隔列表（如 `mov,mp4,m4a,3gp` → `M4A`）。
     */
    fun normalizeContainer(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        fromMime(trimmed)?.container?.takeIf { it.isNotBlank() }?.let { return it }
        val tokens = trimmed.lowercase(Locale.US).split(',').map { it.trim().substringAfterLast('/') }.filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return ""
        val mapped = tokens.map { normalizeSingleContainer(it) }
        val preferred = listOf("DSF", "DFF", "DSD", "FLAC", "MP3", "M4A", "WAV", "AIFF", "OGG", "APE", "WV")
        return mapped.firstOrNull { it in preferred } ?: mapped.first()
    }

    private fun normalizeSingleContainer(token: String): String {
        return when (token) {
            "dsf" -> "DSF"
            "dff" -> "DFF"
            "dsd" -> "DSF"
            "flac" -> "FLAC"
            "mp3", "mpeg" -> "MP3"
            "m4a", "m4b" -> "M4A"
            "mp4" -> "MP4"
            "wav", "wave" -> "WAV"
            "aiff", "aif", "aifc" -> "AIFF"
            "ogg", "oga", "oggbitstream", "opus" -> "OGG"
            "ape" -> "APE"
            "wma", "asf" -> "WMA"
            "matroska" -> "MKA"
            "wv", "wavpack" -> "WV"
            "mka" -> "MKA"
            "ac3" -> "AC-3"
            "eac3" -> "E-AC-3"
            "dts" -> "DTS"
            "webm" -> "WebM"
            else -> token.uppercase(Locale.US)
        }
    }

    /**
     * 综合后缀 / URL / MIME / 后端元数据，给出未做流头探测前的基础标签。
     */
    fun resolveLabels(
        codecHint: String? = null,
        formatHint: String? = null,
        path: String? = null,
        url: String? = null,
        mime: String? = null,
    ): FormatLabels {
        val byPath = fromPathOrUrl(path)
        val byUrl = fromPathOrUrl(url)
        val byMime = fromMime(mime)
        val normCodec = normalizeCodec(codecHint)
        val extCodec = byPath?.codec?.takeIf { it.isNotBlank() }
            ?: byUrl?.codec?.takeIf { it.isNotBlank() }
            ?: byMime?.codec?.takeIf { it.isNotBlank() }
        val codec = when {
            // 后端只给了容器型编码（如 mp4）或为空时，后缀能给出更具体编码就用后缀
            normCodec.isBlank() || normCodec == "MP4" -> extCodec ?: normCodec
            else -> normCodec
        }
        val containerFromExt = byPath?.container?.takeIf { it.isNotBlank() }
            ?: byUrl?.container?.takeIf { it.isNotBlank() }
        val containerFromHint = normalizeContainer(formatHint).takeIf { c -> c.isNotBlank() && c !in setOf("MP4", "MOV") }
        val container = when {
            // DSD 编码下容器优先用文件后缀给出的精确 DSF / DFF
            codec == "DSD" -> (byPath?.container?.takeIf { it == "DSF" || it == "DFF" }
                ?: byUrl?.container?.takeIf { it == "DSF" || it == "DFF" }
                ?: containerFromHint
                ?: containerFromExt)
            else -> containerFromExt ?: containerFromHint ?: byUrl?.container ?: byMime?.container
        }.orEmpty()
        return FormatLabels(codec = codec, container = container)
    }

    /** 把流头探测结果合并进基础信息：魔数解析出的真实参数优先，未探到的保留基础值。 */
    fun merge(base: SongTechnicalInfo, labels: FormatLabels, probe: AudioHeaderProbe.Parsed?): SongTechnicalInfo {
        val mergedCodec = probe?.codec?.takeIf { it.isNotBlank() } ?: base.codec.ifBlank { labels.codec }
        val mergedContainer = probe?.container?.takeIf { it.isNotBlank() } ?: base.format.ifBlank { labels.container }
        val sampleRate = probe?.sampleRate?.takeIf { it > 0 } ?: base.sampleRate
        val channels = probe?.channels?.takeIf { it > 0 } ?: base.channels
        val durationMs = probe?.durationMs?.takeIf { it > 0L } ?: base.durationMs
        val fileSize = probe?.fileSize?.takeIf { it > 0L } ?: base.fileSize
        // 文件字节数 × 8 / 毫秒 = kbps；流头给了大小/时长但码率为 0（如 FLAC）时优先按流头补算
        val sizeBitrate = if (fileSize > 0L && durationMs > 0L) ((fileSize * 8L) / durationMs).toInt() else 0
        val bitrate = probe?.bitrateKbps?.takeIf { it > 0 }
            ?: sizeBitrate.takeIf { probe != null && it > 0 }
            ?: base.bitrate.takeIf { it > 0 }
            ?: sizeBitrate
        return base.copy(
            codec = mergedCodec,
            format = mergedContainer,
            sampleRate = sampleRate,
            channels = channels,
            bitrate = bitrate,
            durationMs = durationMs,
            fileSize = fileSize,
        )
    }

    /** DSD 档位名：2.8224MHz → DSD64、5.6448MHz → DSD128、11.2896MHz → DSD256、22.5792MHz → DSD512。 */
    fun dsdRateLabel(sampleRateHz: Int): String? = when (sampleRateHz) {
        2_822_400 -> "DSD64"
        5_644_800 -> "DSD128"
        11_289_600 -> "DSD256"
        22_579_200 -> "DSD512"
        else -> null
    }

    /**
     * 采样率展示：
     * - 普通 PCM：44100 → `44.1 kHz`，48000 → `48 kHz`（修正原先把 44.1kHz 整数除法显示成 44 kHz）；
     * - DSD 原始位采样率（≥1MHz）：显示规格 + MHz，如 `DSD64 · 2.82 MHz`。
     */
    fun formatSampleRate(sampleRate: Int): String {
        if (sampleRate <= 0) return "—"
        if (sampleRate >= 1_000_000) {
            val mhz = String.format(Locale.US, "%.2f", sampleRate / 1_000_000.0)
            val tag = dsdRateLabel(sampleRate)
            return if (tag != null) "$tag · $mhz MHz" else "$mhz MHz"
        }
        val k = sampleRate / 1000
        val rem = sampleRate % 1000
        if (rem == 0) return "$k kHz"
        val frac = rem.toString().padStart(3, '0').trimEnd('0')
        return "$k.$frac kHz"
    }
}
