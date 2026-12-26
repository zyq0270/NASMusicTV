package com.nasmusic.tv.player.dsd

import java.io.IOException

/**
 * DSD（Direct Stream Digital）容器解析 + 1-bit → PCM16 解码（纯逻辑，无 Android/Media3 依赖）。
 *
 * ## 背景
 *
 * Media3 1.2.1 的 `DefaultExtractorsFactory` **不含** DSD/DSF/DFF 解封装器。因此百度网盘中的
 * `.dsf` / `.dff`（DSD64 等高解析 1-bit 音频）在 ExoPlayer 解封装阶段直接抛
 * `UnrecognizedInputFormatException`，与网络 / token / UA 无关。
 *
 * 本文件把「容器头解析」与「1-bit DSD → PCM16」做成**纯 JVM 可测**逻辑：
 * - 输出 `audio/raw` + `ENCODING_PCM_16BIT`（44.1kHz 级），由 Media3 自带 PCM 渲染器
 *   直接送 AudioTrack，**不经过厂商 OMX 解码器** ⇒ 同时规避老电视 FLAC 那类 OMX 断言崩溃。
 *
 * ## 容器布局（已按 FFmpeg `dsfdec.c` / Squeezelite `dsd.c` 源码级核实）
 *
 * | 容器 | 魔数 | 字节序 | 声道排布 | bit 序 |
 * |---|---|---|---|---|
 * | DSF (.dsf) | `DSD ` + DSD chunk size=28 | 小端 | **block-planar**（每声道 [blockSizePerChannel] 字节成块） | `fmt `+0x20==1 ⇒ LSB-first，==8 ⇒ MSB-first |
 * | DFF (.dff / DSDIFF) | `FRM8` + formType `DSD ` | 大端 | **逐字节交错**（L R L R …） | 固定 MSB-first |
 *
 * DSF 头（相对文件起始，小端）：
 * ```
 * 0x00 "DSD "   0x04 chunkSize=28   0x0C reserved8   0x14 id3pos8
 * 0x1C "fmt "   0x20 fmtSize=52     0x28 version=1   0x2C formatID=0
 * 0x30 channelType  0x34 channelNum  0x38 sampleRate  0x3C bits(1=LSBF,8=MSBF)
 * 0x40 sampleCount8 0x48 blockSizePerChannel  0x4C reserved
 * 0x50 "data"   0x54 dataChunkSize8(含12字节头)  0x5C DSD 音频数据起点
 * ```
 *
 * DFF 为 IFF chunk 树（每 chunk = 4字节 ID + 8字节大端 size + data，奇数长度补 1 字节 pad）：
 * `FRM8`→`FVER`/`PROP`(`SND `→`FS  `采样率 / `CHNL`声道数 / `CMPR`压缩类型)/`DSD `音频。
 *
 * ## 解码算法（两级 boxcar 低通 + 64× 降采样）
 *
 * 1. 每 [decimation] 个连续 1-bit 样本（0/1 → -1/+1）整数求和，等效 decimation 降采样；
 * 2. 对相邻 [SMOOTH_TAPS] 个第一级输出做滑动平均（三角窗 FIR），压低带外噪声；
 * 3. 缩放到 Int16：`pcm = smoothSum * 32767 / (decimation * SMOOTH_TAPS)`。
 *
 * 全整数运算，老电视后台解码线程开销可控。
 */
object DsdCodec {

    const val SMOOTH_TAPS = 8
    const val MIN_DECIMATION = 64
    /**
     * 输出 PCM 采样率上限 = 48 kHz：所有 Android AudioTrack（含 API 22 老电视）都原生支持
     * 44.1k / 48k，高倍率 DSD（DSD128/256/512…）随之加大 decimation 精确降回 44.1k（44.1k
     * 基准系）或 48k（48k 基准系）。DSD 音乐内容带宽 < 20 kHz（量化噪声被整形到超声频段），
     * 更高的 PCM 输出率只保留噪声不增加信息；而老电视对 > 48 kHz PCM16 的 AudioTrack/SRC
     * 支持未验证（AGENTS.md 老设备兼容基线，所有者 2026-11-16 裁决），故不取 88.2k/176.4k。
     */
    const val MAX_PCM_RATE = 48_000
    /** DFF 逐字节交错时每次读取的「每声道字节数」（须能被 decimation/8 整除）。 */
    const val DFF_UNIT_BYTES = 4096

    /** 容器解析结果。所有偏移均为字节；[dataStartOffset] 为 DSD 数据区起始绝对偏移。 */
    data class TrackInfo(
        val container: String,
        val sampleRateHz: Int,
        val channelCount: Int,
        val bitsPerSample: Int,
        val dataStartOffset: Long,
        val dataByteLength: Long,
        /** 每次读取的「每声道字节数」：DSF = blockSizePerChannel，DFF = [DFF_UNIT_BYTES]。 */
        val blockUnitBytes: Int,
        /** true=DFF 逐字节交错(L R L R)；false=DSF block-planar([L块][R块])。 */
        val byteInterleaved: Boolean,
        val lsbFirst: Boolean,
        val durationUs: Long,
        /** 每声道 DSD 采样数（1-bit 位），用于 EOF / 时长。 */
        val dsdSamplesPerChannel: Long,
    ) {
        /** 降采样倍数：保证 ≥ 64 且输出 PCM 采样率 ≤ [MAX_PCM_RATE]。 */
        val decimation: Int = run {
            var d = MIN_DECIMATION
            while (sampleRateHz / d > MAX_PCM_RATE) d += MIN_DECIMATION
            d
        }

        val pcmSampleRate: Int = sampleRateHz / decimation

        /** 一个「块组」字节数 = 声道数 × 每声道块字节数。 */
        val blockGroupBytes: Int = channelCount * blockUnitBytes

        /** 数据区字节偏移（自 [dataStartOffset] 起）→ 时间戳 µs（DSD 恒定码率线性映射）。 */
        fun dsdBytesToUs(dataBytes: Long): Long =
            dataBytes * 8_000_000L / (channelCount.toLong() * sampleRateHz)
    }

    /** 嗅探：前 16 字节是否 DSF / DFF。 */
    fun sniff(header: ByteArray): Boolean {
        if (header.size < 16) return false
        return isAscii(header, 0, "DSD ") ||
            (isAscii(header, 0, "FRM8") && isAscii(header, 12, "DSD "))
    }

    /**
     * 解析容器头。[header] 需至少包含到数据区起始的字节（DSF 92 字节；DFF 需覆盖
     * FRM8/FVER/PROP/DSD chunk 头，通常 < 256 字节，由调用方预读足够长度传入）。
     *
     * @return 合法返回 [TrackInfo]，否则抛出带原因的 [IOException]。
     */
    @Throws(IOException::class)
    fun parseHeader(header: ByteArray): TrackInfo {
        if (header.size < 16) throw IOException("DSD header too short: ${header.size}")
        return when {
            isAscii(header, 0, "DSD ") -> parseDsf(header)
            isAscii(header, 0, "FRM8") -> parseDff(header)
            else -> throw IOException("Not a DSD container (magic=${magicOf(header)})")
        }
    }

    // ── Seek 映射（纯函数：DSD 恒定码率，字节 ↔ 时间线性互换；DsdExtractor 与单测共用）──

    /**
     * 目标播放时间 → 数据区字节偏移，向下对齐到块组边界。
     *
     * 块组对齐保证 seek 后从块组起点重建解码器状态时，DSF block-planar 与 DFF 逐字节
     * 交错的 L/R 相位都正确（解码器按字节喂入、状态跨块组连续）。超界钳到 [dataByteLength]。
     */
    internal fun dataBytesForPositionUs(info: TrackInfo, timeUs: Long): Long {
        val clamped = timeUs.coerceIn(0L, info.durationUs)
        // 先整秒后余微秒：整段相乘（小时级 timeUs × MHz 级采样率）会溢出 Long
        val bytesPerSec = info.sampleRateHz.toLong() * info.channelCount / 8
        val wholeSecs = clamped / 1_000_000
        val remUs = clamped % 1_000_000
        val raw = wholeSecs * bytesPerSec + remUs * bytesPerSec / 1_000_000
        val aligned = raw - raw % info.blockGroupBytes
        return aligned.coerceAtMost(info.dataByteLength)
    }

    /** 数据区字节偏移 → 播放时间（[dataBytesForPositionUs] 对齐结果的精确逆映射）。 */
    internal fun positionUsForDataBytes(info: TrackInfo, dataBytes: Long): Long =
        dataBytes * 8L * 1_000_000L / (info.sampleRateHz.toLong() * info.channelCount)

    // ── DSF（小端，block-planar）──

    private fun parseDsf(h: ByteArray): TrackInfo {
        if (h.size < 92) throw IOException("DSF header too short: ${h.size}")
        if (le64(h, 4) != 28L) throw IOException("DSF 'DSD ' chunk size != 28")
        if (!isAscii(h, 28, "fmt ") || le64(h, 32) != 52L) throw IOException("DSF missing 'fmt ' chunk(size=52)")
        if (!isAscii(h, 80, "data")) throw IOException("DSF missing 'data' chunk")

        val channels = le32(h, 52)
        val sampleRate = le32(h, 56)
        val bits = le32(h, 60)
        val sampleCount = le64(h, 64)
        val blockSize = le32(h, 72)
        val dataChunkSize = le64(h, 84) // 含 'data' + size 共 12 字节头
        if (channels !in 1..2) throw IOException("DSF unsupported channels=$channels")
        if (sampleRate <= 0) throw IOException("DSF invalid sampleRate=$sampleRate")
        // DSF 规范的 bitsPerSample 字段实为位序标志：1 = LSB-first，8 = MSB-first
        // （FFmpeg dsfdec 同口径），物理数据每字节恒含 8 个 1-bit DSD 采样，仅解码位序不同。
        if (bits != 1 && bits != 8) throw IOException("DSF unsupported bitsPerSample=$bits (expected 1 or 8)")
        if (blockSize <= 0 || blockSize > (1 shl 20)) throw IOException("DSF invalid blockSize=$blockSize")
        if (dataChunkSize <= 12L) throw IOException("DSF empty data chunk")

        val dataLength = dataChunkSize - 12L
        val dsdSamples = if (sampleCount > 0) sampleCount else dataLength * 8L / channels
        val durationUs = dsdSamples * 1_000_000L / sampleRate
        return TrackInfo(
            container = "DSF",
            sampleRateHz = sampleRate,
            channelCount = channels,
            bitsPerSample = bits,
            dataStartOffset = 92L,
            dataByteLength = dataLength,
            blockUnitBytes = blockSize,
            byteInterleaved = false,
            lsbFirst = bits == 1,
            durationUs = durationUs,
            dsdSamplesPerChannel = dsdSamples,
        )
    }

    // ── DFF / DSDIFF（大端 IFF chunk 树，逐字节交错 MSB-first）──

    private fun parseDff(h: ByteArray): TrackInfo {
        if (h.size < 16 || !isAscii(h, 12, "DSD ")) {
            throw IOException("DFF missing 'DSD ' form type")
        }
        var rate: Int? = null
        var channels: Int? = null
        var dstCompressed = false
        var dataStart = -1L
        var dataLength = -1L

        var pos = 16
        var guard = 0
        while (pos + 12 <= h.size && guard++ < 64) {
            val id = ascii4(h, pos)
            val size = be64(h, pos + 4)
            if (size < 0 || size > Int.MAX_VALUE) throw IOException("DFF chunk '$id' size overflow=$size")
            val bodyStart = pos + 12
            val s = size.toInt()
            when (id) {
                "PROP" -> {
                    if (!isAscii(h, bodyStart, "SND ")) throw IOException("DFF PROP not 'SND ' property")
                    val propEnd = minOf(h.size, bodyStart + s)
                    var sub = bodyStart + 4
                    var subGuard = 0
                    while (sub + 12 <= propEnd && subGuard++ < 64) {
                        val subId = ascii4(h, sub)
                        val subSize = be64(h, sub + 4)
                        if (subSize < 0 || subSize > Int.MAX_VALUE) {
                            throw IOException("DFF subchunk '$subId' size overflow=$subSize")
                        }
                        val subBody = sub + 12
                        val ss = subSize.toInt()
                        when (subId) {
                            "FS  " -> if (ss >= 4 && subBody + 4 <= h.size) rate = be32(h, subBody)
                            "CHNL" -> if (ss >= 2 && subBody + 2 <= h.size) channels = be16(h, subBody)
                            "CMPR" -> if (ss >= 4 && subBody + 4 <= h.size) {
                                dstCompressed = !isAscii(h, subBody, "DSD ")
                            }
                        }
                        sub = subBody + ss + (ss and 1)
                    }
                }
                "DSD " -> {
                    dataStart = bodyStart.toLong()
                    dataLength = size
                    break
                }
            }
            // IFF 奇数长度数据后补 1 字节 pad（不计入 size）
            pos = bodyStart + s + (s and 1)
        }

        val sampleRate = rate ?: throw IOException("DFF missing 'FS ' sample rate")
        val ch = channels ?: throw IOException("DFF missing 'CHNL' channel count")
        if (sampleRate <= 0) throw IOException("DFF invalid sampleRate=$sampleRate")
        if (ch !in 1..2) throw IOException("DFF unsupported channels=$ch")
        if (dstCompressed) throw IOException("DFF DST compression not supported")
        if (dataStart < 0 || dataLength <= 0L) throw IOException("DFF missing 'DSD ' data chunk")

        val aligned = dataLength / ch * ch
        // 每声道 DSD 采样数 = 每声道字节数 × 8（1-bit）；此前漏乘 8 ⇒ DFF 时长只有真实值的 1/8
        val dsdSamples = aligned / ch * 8L
        val durationUs = dsdSamples * 1_000_000L / sampleRate
        return TrackInfo(
            container = "DFF",
            sampleRateHz = sampleRate,
            channelCount = ch,
            bitsPerSample = 1,
            dataStartOffset = dataStart,
            dataByteLength = aligned,
            blockUnitBytes = DFF_UNIT_BYTES,
            byteInterleaved = true,
            lsbFirst = false, // DSDIFF 固定 MSB-first
            durationUs = durationUs,
            dsdSamplesPerChannel = dsdSamples,
        )
    }

    // ── 单声道 1-bit → PCM16 流式解码器 ──

    /**
     * 单声道解码器：按字节喂入 DSD 1-bit 流，按 [TrackInfo.decimation] 降采样输出 PCM16LE。
     * 状态跨块保持（滑动窗口、bit 累计、二阶平滑均连续），保证块边界无爆音。
     */
    class ChannelDecoder(private val decimation: Int) {
        private val smooth = IntArray(SMOOTH_TAPS)
        private var smoothIdx = 0
        private var smoothSum = 0
        private var windowSum = 0
        private var bitIndex = 0

        /** 喂入一个 DSD 字节；产出 PCM 字节写入 [out] 从 [outPos] 起，返回新的写入位置。 */
        fun feedByte(byte: Int, lsbFirst: Boolean, out: ByteArray, outPos: Int): Int {
            var pos = outPos
            val b = byte and 0xFF
            for (k in 0 until 8) {
                val bit = if (lsbFirst) (b ushr k) and 1 else (b ushr (7 - k)) and 1
                windowSum += if (bit == 1) 1 else -1
                bitIndex++
                if (bitIndex == decimation) {
                    val box = windowSum
                    windowSum = 0
                    bitIndex = 0
                    smoothSum -= smooth[smoothIdx]
                    smooth[smoothIdx] = box
                    smoothSum += box
                    smoothIdx = (smoothIdx + 1) % SMOOTH_TAPS
                    val scale = decimation.toLong() * SMOOTH_TAPS
                    val pcm = (smoothSum.toLong() * 32767L / scale).toInt().coerceIn(-32768, 32767)
                    out[pos++] = (pcm and 0xFF).toByte()
                    out[pos++] = ((pcm ushr 8) and 0xFF).toByte()
                }
            }
            return pos
        }

        /** 重置到流起点（seek 时调用）。 */
        fun reset() {
            smooth.fill(0)
            smoothIdx = 0
            smoothSum = 0
            windowSum = 0
            bitIndex = 0
        }
    }

    // ── 字节工具（纯函数，便于单测） ──

    private fun isAscii(b: ByteArray, off: Int, s: String): Boolean {
        if (off + s.length > b.size) return false
        for (i in s.indices) if (b[off + i] != s[i].code.toByte()) return false
        return true
    }

    private fun ascii4(b: ByteArray, off: Int): String =
        (0 until 4).joinToString("") {
            if (off + it < b.size) ((b[off + it].toInt() and 0xFF).toChar().toString()) else " "
        }

    private fun magicOf(b: ByteArray): String =
        (0 until minOf(4, b.size)).joinToString("") { "%02x".format(b[it].toInt() and 0xFF) }

    internal fun le32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or ((b[off + 3].toInt() and 0xFF) shl 24)

    internal fun le64(b: ByteArray, off: Int): Long =
        (le32(b, off).toLong() and 0xFFFFFFFFL) or ((le32(b, off + 4).toLong() and 0xFFFFFFFFL) shl 32)

    internal fun be16(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

    internal fun be32(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or (b[off + 3].toInt() and 0xFF)

    internal fun be64(b: ByteArray, off: Int): Long =
        ((be32(b, off).toLong() and 0xFFFFFFFFL) shl 32) or (be32(b, off + 4).toLong() and 0xFFFFFFFFL)
}
