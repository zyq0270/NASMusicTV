package com.nasmusic.tv.player.dsd

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput
import com.nasmusic.tv.util.AppLog
import java.io.IOException

/**
 * Media3 [Extractor]：把 DSF/DFF 的 1-bit DSD 流解码成 PCM16 后作为 `audio/raw` 交给 ExoPlayer。
 *
 * ## 为什么输出 PCM 而不是 DSD 原生格式
 *
 * 老电视（创维 RTD2990 / API 22）的厂商 OMX 解码器不支持 DSD，且 FLAC 已因 OMX 断言崩溃
 * 被解封装层熔断（见 `FlacGuardExtractors`）。把 DSD 在解封装阶段转成 PCM16
 * ⇒ 走 Media3 自带 PCM 渲染器直通 AudioTrack，**完全不 configure 厂商 OMX 解码器**。
 *
 * ## 接线
 *
 * 在两处 `DefaultMediaSourceFactory` 的 `ExtractorsFactory` 里，把本 extractor 排在
 * [androidx.media3.extractor.DefaultExtractorsFactory] 之前（其 `sniff` 严格匹配 DSF/DFF 魔数，
 * 不会误伤 MP3/FLAC/WAV）。见 [DsdExtractors.extractorsFactory]。
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal class DsdExtractor : Extractor {

    private var output: ExtractorOutput? = null
    private var trackOutput: TrackOutput? = null
    private var info: DsdCodec.TrackInfo? = null
    private var decoders: Array<DsdCodec.ChannelDecoder> = emptyArray()

    /** 块组缓冲区（交错或分块 planar 的 DSD 原始字节）。 */
    private var dsdChunk = ByteArray(0)
    /** 输出 PCM16LE 缓冲。 */
    private var pcmBuf = ByteArray(0)
    private val pcmHolder = ParsableByteArray()

    /** 解码器状态连续的下一数据区偏移；与流位置不符 ⇒ 发生 seek 跳变，需重置解码器。 */
    private var expectedDataPos = 0L

    override fun sniff(input: ExtractorInput): Boolean = try {
        val head = ByteArray(SNIFF_BYTES)
        input.peekFully(head, 0, SNIFF_BYTES, true)
        DsdCodec.sniff(head)
    } catch (e: IOException) {
        false
    }

    override fun init(output: ExtractorOutput) {
        this.output = output
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (info == null) {
            val header = readHeader(input)
            val parsed = try {
                DsdCodec.parseHeader(header)
            } catch (e: IOException) {
                AppLog.e(TAG, "DSD parseHeader failed: ${e.message}")
                throw e
            }
            info = parsed
            // peekFully 不推进 input.position；首播跳过容器头直达 DSD 数据区。
            val skip = parsed.dataStartOffset - input.position
            if (skip > 0) input.skipFully(skip.toInt())

            setupTrack(parsed)
        }

        val active = info ?: return Extractor.RESULT_END_OF_INPUT
        // 字节/时间基线一律取自流位置：首播 input.position == dataStartOffset ⇒ dataPos 从 0
        // 递增；seek 后 Media3 从 ByteSeekMap 给出的块组对齐位置重开流 ⇒ dataPos 即新偏移。
        // 自同步设计不依赖 Extractor.seek 的调用时序与参数语义，也消除按块累计的舍入漂移。
        val dataPos = input.position - active.dataStartOffset
        if (dataPos < 0L) throw IOException("DSD stream position before data chunk: ${input.position}")
        val remaining = active.dataByteLength - dataPos
        if (remaining <= 0L) return Extractor.RESULT_END_OF_INPUT
        val toRead = minOf(active.blockGroupBytes.toLong(), remaining).toInt()
        // 位置跳变（seek 重开流）⇒ 1-bit 解码状态失效，从块组起点重建（滑动窗口清零）。
        if (dataPos != expectedDataPos) for (d in decoders) d.reset()
        expectedDataPos = dataPos + toRead

        if (dsdChunk.size < toRead) dsdChunk = ByteArray(active.blockGroupBytes)
        val got = input.readFully(dsdChunk, 0, toRead, true)
        if (!got) return Extractor.RESULT_END_OF_INPUT

        val pcmLen = decodeBlockGroup(dsdChunk, toRead, active)
        if (pcmLen > 0) {
            pcmHolder.reset(pcmBuf, pcmLen)
            trackOutput?.sampleData(pcmHolder, pcmLen)
            trackOutput?.sampleMetadata(
                DsdCodec.positionUsForDataBytes(active, dataPos),
                C.BUFFER_FLAG_KEY_FRAME,
                pcmLen,
                0,
                null,
            )
        }
        return Extractor.RESULT_CONTINUE
    }

    /** 预读容器头（最多 [HEADER_PEEK] 字节；短文件按实际长度，allowEndOfInput=true）。 */
    private fun readHeader(input: ExtractorInput): ByteArray {
        val length = input.length
        val want = if (length > 0 && length < HEADER_PEEK) length.toInt() else HEADER_PEEK
        val buf = ByteArray(want)
        input.peekFully(buf, 0, want, true)
        return buf
    }

    private fun setupTrack(t: DsdCodec.TrackInfo) {
        val out = output ?: return
        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setSampleRate(t.pcmSampleRate)
            .setChannelCount(t.channelCount)
            .setAverageBitrate(t.pcmSampleRate * t.channelCount * 16)
            .build()
        val track = out.track(TRACK_ID, C.TRACK_TYPE_AUDIO)
        trackOutput = track
        track.format(format)
        out.seekMap(ByteSeekMap(t))
        out.endTracks()

        decoders = Array(t.channelCount) { DsdCodec.ChannelDecoder(t.decimation) }
        // 每声道 blockUnitBytes*8 bit ⇒ 上限 (unit*8/decimation + 2) 个 PCM 帧
        val maxFramesPerChannel = t.blockUnitBytes * 8 / t.decimation + 2
        pcmBuf = ByteArray(maxFramesPerChannel * t.channelCount * 2)
        if (dsdChunk.size < t.blockGroupBytes) dsdChunk = ByteArray(t.blockGroupBytes)
        AppLog.i(
            TAG,
            "DSD 解封装就绪: ${t.container} src=${t.sampleRateHz}Hz ch=${t.channelCount} " +
                "layout=${if (t.byteInterleaved) "interleaved" else "block-planar"} " +
                "lsb=${t.lsbFirst} → PCM16 ${t.pcmSampleRate}Hz decimation=${t.decimation} durationUs=${t.durationUs}"
        )
    }

    /**
     * 把一个块组（[toRead] 字节）按容器排布去交错并解码为交错 PCM16LE，返回写入字节数。
     * - DFF（[DsdCodec.TrackInfo.byteInterleaved]=true）：`group[i*ch + c]`；
     * - DSF（block-planar）：`group[c*unit + i]`。
     */
    private fun decodeBlockGroup(group: ByteArray, toRead: Int, t: DsdCodec.TrackInfo): Int {
        val ch = t.channelCount
        val unit = t.blockUnitBytes
        val iterations = toRead / ch
        var pos = 0
        for (i in 0 until iterations) {
            for (c in 0 until ch) {
                val byte = if (t.byteInterleaved) group[i * ch + c] else group[c * unit + i]
                pos = decoders[c].feedByte(byte.toInt(), t.lsbFirst, pcmBuf, pos)
            }
        }
        return pos
    }

    /**
     * Media3 1.2.1 的 `Extractor.seek(long positionUs, long seekPosition)` 为双 long 签名
     *（已 javap 核实 `BundledExtractorsAdapter.seek` 直接透传 `(positionUs, seekPosition)`，
     * ⛔ 不是旧版的 `(long, PositionHolder)`）。
     *
     * seek 后 Media3 从 [ByteSeekMap] 给出的块组对齐字节位置重开 DataSource；`read()` 依
     * `input.position` 自同步基线并检测位置跳变重建解码状态，此处按契约丢弃跨位置失效的
     * 1-bit 解码状态（读侧检测可兜底任何调用时序）。
     */
    override fun seek(positionUs: Long, seekPosition: Long) {
        for (d in decoders) d.reset()
    }

    /**
     * 可 seek 的 [SeekMap]：DSD 为恒定码率（每声道 1 bit/采样），数据区字节 ↔ 时间线性映射。
     * SeekPoint.position 已向下对齐到块组边界（[DsdCodec.dataBytesForPositionUs]），保证
     * DSF block-planar 的 L/R 相位在 seek 重建后仍正确；seek 粒度 = 一个块组（DSD64 立体声
     * 2×4096 B ≈ 11.6 ms），对用户拖动足够平滑。
     */
    private class ByteSeekMap(private val t: DsdCodec.TrackInfo) : SeekMap {
        override fun isSeekable(): Boolean = t.durationUs > 0L && t.dataByteLength > 0L

        override fun getDurationUs(): Long = t.durationUs

        override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
            val dataPos = DsdCodec.dataBytesForPositionUs(t, timeUs)
            return SeekMap.SeekPoints(
                SeekPoint(DsdCodec.positionUsForDataBytes(t, dataPos), t.dataStartOffset + dataPos),
            )
        }
    }

    override fun release() {
        output = null
        trackOutput = null
        info = null
        decoders = emptyArray()
        dsdChunk = ByteArray(0)
        pcmBuf = ByteArray(0)
        expectedDataPos = 0L
    }

    companion object {
        private const val TAG = "DsdExtractor"
        private const val TRACK_ID = 0
        private const val SNIFF_BYTES = 16
        /**
         * 容器头预读上限：覆盖 DSF 92 字节与带 ID3/ABSS 等前置 chunk 的 DFF 头。旧值 512 会被
         * 2 KB+ 的 ID3 专辑标签顶爆（`DSD ` chunk 落在窗口外 ⇒ 整轨解析失败）；4 KB 覆盖
         * 绝大多数真实文件，更大头的 DFF 仍在 parseHeader 处明确报错（属边角）。
         */
        private const val HEADER_PEEK = 4096
    }
}
