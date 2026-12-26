package com.nasmusic.tv.util

import com.nasmusic.tv.player.dsd.DsdCodec

/**
 * 音频流头部字节解析（纯 JVM、零 Android 依赖、零网络 IO）。
 *
 * 调用方负责「最多读 64KB 前缀」并关闭流；本对象只根据这段前缀识别真实编码/容器与参数。
 * 对 URL 无后缀（百度 dlink、Meting 302 后的 CDN 地址）或后缀不可信的场景，魔数解析是地面真值。
 */
object AudioHeaderProbe {

    /** 流头预读上限（64KB）：足够覆盖 DSF 92B 头、常规 DFF chunk、FLAC STREAMINFO、ID3v2 标签及首个音频帧。 */
    const val PREFIX_BYTES = 64 * 1024

    data class Parsed(
        val codec: String = "",
        val container: String = "",
        val sampleRate: Int = 0,
        val channels: Int = 0,
        val bitrateKbps: Int = 0,
        val durationMs: Long = 0L,
        val fileSize: Long = 0L,
    )

    /**
     * 解析前缀字节。
     * @param bytes 读到的字节缓冲（长度可以大于 [readLength]）
     * @param readLength 实际有效字节数（0..bytes.size）
     * @param totalSizeBytes 文件总字节数（来自 Content-Range / 本地文件长度，未知传 0）
     * @param contentType HTTP Content-Type（可空）
     * @param fallback 后缀 / 元数据推断出的兜底标签（识别魔数失败时补齐）
     */
    fun parsePrefix(
        bytes: ByteArray,
        readLength: Int = bytes.size,
        totalSizeBytes: Long = 0L,
        contentType: String? = null,
        fallback: AudioFormatCatalog.FormatLabels? = null,
    ): Parsed? {
        val n = readLength.coerceIn(0, bytes.size)
        if (n < 16) return null
        val fb = fallback ?: AudioFormatCatalog.fromMime(contentType)

        // 1. DSD（DSF / DFF）——优先走与解码器完全一致的解析器
        if (DsdCodec.sniff(bytes)) {
            try {
                val info = DsdCodec.parseHeader(bytes.copyOf(n))
                // DSD 无论 DSF 的 bits 字段是 1（LSB）还是 8（MSB）都是 1 bit/采样
                val bitrate = ((info.sampleRateHz.toLong() * info.channelCount + 500L) / 1000L).toInt()
                return Parsed(
                    codec = "DSD",
                    container = info.container,
                    sampleRate = info.sampleRateHz,
                    channels = info.channelCount,
                    bitrateKbps = bitrate,
                    durationMs = info.durationUs / 1000L,
                    fileSize = totalSizeBytes,
                )
            } catch (_: Exception) {
                // 头损坏 / DST 压缩 / 数据块头超出预读窗口 ⇒ 退回后缀标签，至少把 DSD/DSF 显示出来
                return if (fb != null && fb.codec == "DSD") {
                    Parsed(codec = "DSD", container = fb.container, fileSize = totalSizeBytes)
                } else null
            }
        }

        // 2. FLAC（fLaC + STREAMINFO）
        if (isAscii(bytes, 0, "fLaC")) {
            val p = parseFlacStreamInfo(bytes, n, totalSizeBytes)
            if (p != null) return p
            return Parsed(codec = "FLAC", container = "FLAC", fileSize = totalSizeBytes)
        }

        // 3. WAV（RIFF / RF64 + WAVE + fmt chunk）
        if ((isAscii(bytes, 0, "RIFF") || isAscii(bytes, 0, "RF64")) && isAscii(bytes, 8, "WAVE")) {
            return parseWavFmt(bytes, n, totalSizeBytes, fb)
        }

        // 4. OGG（OggS + 首包识别 Opus / Vorbis）
        if (isAscii(bytes, 0, "OggS")) {
            return parseOggFirstPacket(bytes, n, totalSizeBytes)
        }

        // 5. APE（Monkey's Audio，MAC + 空格）
        if (isAscii(bytes, 0, "MAC ")) {
            return Parsed(codec = "APE", container = "APE", fileSize = totalSizeBytes)
        }

        // 6. MP4 / M4A（bytes 4..7 == ftyp）+ stsd 采样条目 FourCC 区分 AAC / ALAC
        if (isAscii(bytes, 4, "ftyp")) {
            val codec = parseMp4SampleEntryCodec(bytes, n)
            val container = fb?.container?.takeIf { it == "M4A" || it == "MP4" } ?: "M4A"
            return Parsed(codec = codec, container = container, fileSize = totalSizeBytes)
        }

        // 7. WMA / ASF（ASF Header GUID 前 16 字节）
        if (isWmaAsf(bytes, n)) {
            return Parsed(codec = "WMA", container = "WMA", fileSize = totalSizeBytes)
        }

        // 8. AIFF / AIFC（FORM + AIFF/AIFC）
        if (isAscii(bytes, 0, "FORM") && (isAscii(bytes, 8, "AIFF") || isAscii(bytes, 8, "AIFC"))) {
            return Parsed(codec = "PCM", container = "AIFF", fileSize = totalSizeBytes)
        }

        // 9. MP3 / MP2（跳过 ID3v2 标签后找 MPEG 音频帧同步字）
        val mp3 = parseMpegAudioFrame(bytes, n, totalSizeBytes)
        if (mp3 != null) return mp3

        // 未识别魔数：若 MIME / 后缀有标签仍给出标签（至少容器、编码名能显示）
        return if (fb != null && (fb.codec.isNotBlank() || fb.container.isNotBlank())) {
            Parsed(codec = fb.codec, container = fb.container, fileSize = totalSizeBytes)
        } else {
            null
        }
    }

    /** 解析 `Content-Range: bytes 0-65535/154234567` 的总字节数；`*` 或非法返回 0。 */
    fun parseContentRangeTotal(contentRange: String?): Long {
        if (contentRange.isNullOrBlank()) return 0L
        val slash = contentRange.lastIndexOf('/')
        if (slash < 0 || slash == contentRange.length - 1) return 0L
        val total = contentRange.substring(slash + 1).trim()
        if (total == "*" || total.isEmpty() || total.any { !it.isDigit() }) return 0L
        return total.toLongOrNull() ?: 0L
    }

    private fun parseFlacStreamInfo(b: ByteArray, n: Int, totalSize: Long): Parsed? {
        if (n < 42) return null
        // 首个 metadata block 应为 STREAMINFO（type = 0，非 128 之外的标志位只取低 7 位）
        if ((b[4].toInt() and 0x7F) != 0) return null
        val blockLen = ((b[5].toInt() and 0xFF) shl 16) or ((b[6].toInt() and 0xFF) shl 8) or (b[7].toInt() and 0xFF)
        if (blockLen < 34) return null
        var v = 0L
        for (i in 18 until 26) v = (v shl 8) or (b[i].toLong() and 0xFF)
        val sampleRate = ((v ushr 44) and 0xFFFFFL).toInt()
        val channels = (((v ushr 41) and 0x7L).toInt() + 1)
        val totalSamples = v and 0xFFFFFFFFFL
        val durationMs = if (sampleRate > 0 && totalSamples > 0L) (totalSamples * 1000L) / sampleRate else 0L
        val bitrate = if (totalSize > 0L && durationMs > 0L) (totalSize * 8L / durationMs).toInt() else 0
        return Parsed(
            codec = "FLAC",
            container = "FLAC",
            sampleRate = sampleRate,
            channels = channels,
            bitrateKbps = bitrate,
            durationMs = durationMs,
            fileSize = totalSize,
        )
    }

    private fun parseWavFmt(b: ByteArray, n: Int, totalSize: Long, fb: AudioFormatCatalog.FormatLabels?): Parsed? {
        var pos = 12
        var guard = 0
        while (pos + 8 <= n && guard++ < 64) {
            val size = le32(b, pos + 4)
            if (size < 0) break
            if (isAscii(b, pos, "fmt ")) {
                if (size < 16 || pos + 24 > n) return null
                val formatTag = le16(b, pos + 8)
                val channels = le16(b, pos + 10)
                val sampleRate = le32(b, pos + 12)
                val byteRate = le32(b, pos + 16)
                val bits = le16(b, pos + 20)
                if (sampleRate <= 0 || channels <= 0) return null
                val codec = when (formatTag) {
                    1, 3, 0xFFFE -> "PCM"
                    6 -> "A-law"
                    7 -> "μ-law"
                    2, 17 -> "ADPCM"
                    else -> "PCM"
                }
                // byteRate 为字节/秒 ⇒ kbps = ×8/1000（此前少乘 8，WAV 码率显示只有真实值的 1/8）
                val bitrate = if (byteRate > 0) (byteRate.toLong() * 8L / 1000L).toInt()
                    else ((sampleRate.toLong() * channels * bits + 500L) / 1000L).toInt()
                val durationMs = if (totalSize > 0L && byteRate > 0) (totalSize * 1000L) / byteRate else 0L
                return Parsed(
                    codec = codec,
                    container = "WAV",
                    sampleRate = sampleRate,
                    channels = channels,
                    bitrateKbps = bitrate,
                    durationMs = durationMs,
                    fileSize = totalSize,
                )
            }
            // chunk 按偶数字节对齐
            pos += 8 + size.toInt() + (size.toInt() and 1)
        }
        return Parsed(codec = fb?.codec?.ifBlank { "PCM" } ?: "PCM", container = "WAV", fileSize = totalSize)
    }

    private fun parseOggFirstPacket(b: ByteArray, n: Int, totalSize: Long): Parsed {
        if (n < 28) return Parsed(codec = "Vorbis", container = "OGG", fileSize = totalSize)
        val segments = b[26].toInt() and 0xFF
        val p = 27 + segments
        if (p + 16 <= n && b[p].toInt() == 1 && isAscii(b, p + 1, "vorbis")) {
            val ch = b[p + 11].toInt() and 0xFF
            val sr = le32(b, p + 12)
            return Parsed(codec = "Vorbis", container = "OGG", sampleRate = sr, channels = ch, fileSize = totalSize)
        }
        if (p + 12 <= n && isAscii(b, p, "OpusHead")) {
            val ch = b[p + 9].toInt() and 0xFF
            return Parsed(codec = "Opus", container = "OGG", sampleRate = 48_000, channels = ch, fileSize = totalSize)
        }
        return Parsed(codec = "Vorbis", container = "OGG", fileSize = totalSize)
    }

    private fun parseMp4SampleEntryCodec(b: ByteArray, n: Int): String {
        var pos = 0
        // 在前 64KB 内找 stsd box：box 起始 S，S+4..S+7 = 'stsd'，FourCC 在 S+20
        while (pos + 24 <= n) {
            if (isAscii(b, pos + 4, "stsd")) {
                val boxSize = be32(b, pos)
                if (boxSize in 32L until Int.MAX_VALUE.toLong() || boxSize.toInt() == 1) {
                    return when {
                        isAscii(b, pos + 20, "mp4a") -> "AAC"
                        isAscii(b, pos + 20, "alac") -> "ALAC"
                        isAscii(b, pos + 20, "ec-3") -> "E-AC-3"
                        isAscii(b, pos + 20, "ac-3") -> "AC-3"
                        isAscii(b, pos + 20, "Opus") -> "Opus"
                        isAscii(b, pos + 20, "fLaC") -> "FLAC"
                        else -> ""
                    }
                }
            }
            pos++
        }
        return ""
    }

    private val MPEG1_L3_BITRATES = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)
    private val MPEG2_L3_BITRATES = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0)
    private val MPEG1_L1_BITRATES = intArrayOf(0, 32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448, 0)
    private val MPEG2_L1_BITRATES = intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256, 0)
    private val MPEG1_L2_BITRATES = intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384, 0)
    private val SAMPLE_RATES_BASE = intArrayOf(44100, 48000, 32000)

    private fun parseMpegAudioFrame(b: ByteArray, n: Int, totalSize: Long): Parsed? {
        val id3End = id3v2End(b, n)
        val first = findMp3Frame(b, n, id3End, id3End.coerceAtMost(32_768) + 32_768)
            ?: if (id3End > 0) findMp3Frame(b, n, 0, minOf(n - 4, 32_768)) else null
        if (first != null) return first.copy(fileSize = totalSize)
        return null
    }

    private fun isWmaAsf(b: ByteArray, n: Int): Boolean {
        if (n < 16) return false
        val guid = byteArrayOf(
            0x30, 0x26, 0xB2.toByte(), 0x75, 0x8E.toByte(), 0x66, 0xCF.toByte(), 0x11,
            0xA6.toByte(), 0xD9.toByte(), 0x00, 0xAA.toByte(), 0x00, 0x62, 0xCE.toByte(), 0x6C
        )
        for (i in 0 until 16) {
            if (b[i] != guid[i]) return false
        }
        return true
    }

    private fun findMp3Frame(b: ByteArray, n: Int, from: Int, toExclusive: Int): Parsed? {
        val end = minOf(toExclusive, n - 4)
        var i = from.coerceAtLeast(0)
        while (i < end) {
            val b0 = b[i].toInt() and 0xFF
            val b1 = b[i + 1].toInt() and 0xFF
            if (b0 == 0xFF && (b1 and 0xE0) == 0xE0) {
                val b2 = b[i + 2].toInt() and 0xFF
                val b3 = b[i + 3].toInt() and 0xFF
                val versionIdx = (b1 ushr 3) and 0x03 // 0=2.5, 2=2, 3=1, 1=reserved
                val layerIdx = (b1 ushr 1) and 0x03   // 1=L3, 2=L2, 3=L1, 0=reserved
                val brIdx = (b2 ushr 4) and 0x0F
                val srIdx = (b2 ushr 2) and 0x03
                if (versionIdx != 1 && layerIdx != 0 && brIdx in 1..14 && srIdx != 3) {
                    val sampleRateBase = SAMPLE_RATES_BASE[srIdx]
                    val sampleRate = when (versionIdx) {
                        3 -> sampleRateBase
                        2 -> sampleRateBase / 2
                        else -> sampleRateBase / 4
                    }
                    val isMpeg1 = versionIdx == 3
                    val bitrateTable = when (layerIdx) {
                        1 -> if (isMpeg1) MPEG1_L3_BITRATES else MPEG2_L3_BITRATES
                        2 -> if (isMpeg1) MPEG1_L2_BITRATES else MPEG2_L3_BITRATES
                        else -> if (isMpeg1) MPEG1_L1_BITRATES else MPEG2_L1_BITRATES
                    }
                    val br = bitrateTable[brIdx]
                    val channels = if ((b3 ushr 6) and 0x03 == 3) 1 else 2
                    val codec = when (layerIdx) {
                        1 -> "MP3"
                        2 -> "MP2"
                        else -> "MP1"
                    }
                    return Parsed(
                        codec = codec,
                        container = if (codec == "MP3") "MP3" else codec,
                        sampleRate = sampleRate,
                        channels = channels,
                        bitrateKbps = br,
                    )
                }
            }
            i++
        }
        return null
    }

    private fun id3v2End(b: ByteArray, n: Int): Int {
        if (n < 10 || !isAscii(b, 0, "ID3")) return 0
        val ver = b[3].toInt() and 0xFF
        if (ver !in 2..4) return 0
        val b6 = b[6].toInt() and 0x7F
        val b7 = b[7].toInt() and 0x7F
        val b8 = b[8].toInt() and 0x7F
        val b9 = b[9].toInt() and 0x7F
        val size = (b6 shl 21) or (b7 shl 14) or (b8 shl 7) or b9
        val footer = if (ver == 4 && (b[5].toInt() and 0x10) != 0) 10 else 0
        val end = 10L + size.toLong() + footer.toLong()
        if (end > n.toLong() || end < 10L) return 0
        return end.toInt()
    }

    private fun isAscii(b: ByteArray, offset: Int, s: String): Boolean {
        if (offset < 0 || offset + s.length > b.size) return false
        for (i in s.indices) {
            if (b[offset + i] != s[i].code.toByte()) return false
        }
        return true
    }

    private fun be32(b: ByteArray, p: Int): Long {
        return ((b[p].toLong() and 0xFF) shl 24) or ((b[p + 1].toLong() and 0xFF) shl 16) or
            ((b[p + 2].toLong() and 0xFF) shl 8) or (b[p + 3].toLong() and 0xFF)
    }

    private fun le32(b: ByteArray, p: Int): Int {
        return (b[p].toInt() and 0xFF) or ((b[p + 1].toInt() and 0xFF) shl 8) or
            ((b[p + 2].toInt() and 0xFF) shl 16) or ((b[p + 3].toInt() and 0xFF) shl 24)
    }

    private fun le16(b: ByteArray, p: Int): Int {
        return (b[p].toInt() and 0xFF) or ((b[p + 1].toInt() and 0xFF) shl 8)
    }
}
