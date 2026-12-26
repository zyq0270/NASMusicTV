package com.nasmusic.tv.player.dsd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * 【DSD/DSF/DFF】容器解析 + 1-bit→PCM16 纯逻辑门禁。
 *
 * 用合成头（按 FFmpeg `dsfdec.c` / Squeezelite `dsd.c` 源码级核实的字节布局）验证：
 * - 魔数嗅探（DSF `DSD ` / DFF `FRM8`+`DSD `，拒绝 MP3/FLAC）；
 * - DSF `fmt `@0x1C 小端字段、block-planar、LSB/MSB-first、data 起点 0x5C；
 * - DFF IFF chunk 树（FRM8/FVER/PROP(SND→FS/CHNL/CMPR)/DSD）、大端、逐字节交错 MSB-first；
 * - 非法头拒绝（声道、采样率、bits、块大小、data 长度、DST 压缩）；
 * - ChannelDecoder 全整数 1-bit→PCM16：全 1 / 全 0 / 交替 / 跨块连续。
 */
class DsdCodecTest {

    // ── 字节构造工具（小端 / 大端） ──
    private fun le32(v: Int) = intArrayOf(v, v ushr 8, v ushr 16, v ushr 24)
        .map { (it and 0xFF).toByte() }.toByteArray()
    private fun le64(v: Long) = ByteArray(8) { i -> ((v ushr (8 * i)) and 0xFF).toByte() }
    private fun be16(v: Int) = byteArrayOf((v ushr 8).toByte(), v.toByte())
    private fun be32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    private fun be64(v: Long) = ByteArray(8) { i -> ((v ushr (8 * (7 - i))) and 0xFF).toByte() }
    private fun concat(vararg parts: ByteArray): ByteArray =
        parts.fold(byteArrayOf()) { acc, p -> acc + p }

    /** 合成标准 DSF 头（92 字节）+ 少量数据。 */
    private fun dsf(
        channels: Int = 2,
        sampleRate: Int = 2_822_400,
        bits: Int = 1,
        sampleCount: Long = 2_822_400L,
        blockSize: Int = 4096,
        dataLen: Long = 4096L * 2 + 12,
    ): ByteArray = concat(
        "DSD ".toByteArray(),           // 0x00
        le64(28),                        // 0x04 DSD chunk size
        le64(0),                         // 0x0C reserved
        le64(0),                         // 0x14 id3pos
        "fmt ".toByteArray(),           // 0x1C
        le64(52),                        // 0x20 fmt chunk size
        le32(1),                         // 0x28 version
        le32(0),                         // 0x2C formatID
        le32(channels),                  // 0x30 channelType（与声道数一致即可）
        le32(channels),                  // 0x34 channelNum
        le32(sampleRate),                // 0x38 samplingFrequency
        le32(bits),                      // 0x3C bits(1=LSBF,8=MSBF)
        le64(sampleCount),               // 0x40 sampleCount
        le32(blockSize),                 // 0x48 blockSizePerChannel
        le32(0),                         // 0x4C reserved
        "data".toByteArray(),           // 0x50
        le64(dataLen),                   // 0x54 dataChunkSize(含12字节头)
        ByteArray(16) { 0xFF.toByte() }, // 0x5C 起音频数据
    )

    /** 合成标准 DFF (DSDIFF) 头：FRM8 + FVER + PROP(SND→FS/CHNL/CMPR) + DSD。 */
    private fun dff(
        channels: Int = 2,
        sampleRate: Int = 2_822_400,
        compression: String = "DSD ",
        dataLen: Long = 4096L * 2,
    ): ByteArray {
        val fsChunk = concat("FS  ".toByteArray(), be64(4), be32(sampleRate))
        val chnlChunk = concat("CHNL".toByteArray(), be64((2 + channels * 4).toLong()), be16(channels),
            ByteArray(channels * 4) { 0x20 })
        val cmprChunk = concat("CMPR".toByteArray(), be64(8), compression.toByteArray(), "DSD ".toByteArray())
        val propBody = concat("SND ".toByteArray(), fsChunk, chnlChunk, cmprChunk)
        val prop = concat("PROP".toByteArray(), be64(propBody.size.toLong()), propBody)
        val fver = concat("FVER".toByteArray(), be64(4), be32(0x01050000))
        val dsd = concat("DSD ".toByteArray(), be64(dataLen))
        return concat(
            "FRM8".toByteArray(), be64(0), "DSD ".toByteArray(),
            fver, prop, dsd,
            ByteArray(16) { 0x69.toByte() },
        )
    }

    /** 按小端读回有符号 PCM16（⛔ 不符号扩展会把 0x8001 读成 32769 而不是 -32767）。 */
    private fun le16Signed(arr: ByteArray, off: Int): Int =
        ((arr[off].toInt() and 0xFF) or ((arr[off + 1].toInt() and 0xFF) shl 8)).toShort().toInt()

    @Test
    fun sniffRecognizesDsfAndDffOnly() {
        assertTrue(DsdCodec.sniff(dsf()))
        assertTrue(DsdCodec.sniff(dff()))
        assertFalse(DsdCodec.sniff(byteArrayOf(0x49, 0x44, 0x33, 4, 0) + ByteArray(12)))
        assertFalse(DsdCodec.sniff(ByteArray(8)))
        assertFalse(DsdCodec.sniff("fLaC".toByteArray() + ByteArray(12)))
    }

    @Test
    fun parseDsfReadsLittleEndianFieldsAndPlanarLayout() {
        val t = DsdCodec.parseHeader(dsf())
        assertEquals("DSF", t.container)
        assertEquals(2, t.channelCount)
        assertEquals(2_822_400, t.sampleRateHz)
        assertEquals(1, t.bitsPerSample)
        assertEquals(92L, t.dataStartOffset)
        assertEquals(4096, t.blockUnitBytes)
        assertEquals(8192, t.blockGroupBytes)
        assertFalse(t.byteInterleaved)
        assertTrue(t.lsbFirst)
        assertEquals(64, t.decimation)
        assertEquals(44_100, t.pcmSampleRate)
        assertEquals(1_000_000L, t.durationUs)
    }

    @Test
    fun parseDsfMsbfVariantSetsLsbFirstFalse() {
        val t = DsdCodec.parseHeader(dsf(bits = 8))
        assertFalse(t.lsbFirst)
        assertEquals(8, t.bitsPerSample)
    }

    @Test
    fun parseDffWalksIffChunksAndBigEndianFields() {
        val t = DsdCodec.parseHeader(dff())
        assertEquals("DFF", t.container)
        assertEquals(2, t.channelCount)
        assertEquals(2_822_400, t.sampleRateHz)
        assertEquals(DsdCodec.DFF_UNIT_BYTES, t.blockUnitBytes)
        assertTrue(t.byteInterleaved)
        assertFalse(t.lsbFirst)
        assertEquals(64, t.decimation)
        assertEquals(44_100, t.pcmSampleRate)
        assertTrue("dataStartOffset 应指向 DSD chunk 数据区", t.dataStartOffset > 100)
        assertEquals(8192L, t.dataByteLength)
    }

    @Test(expected = IOException::class)
    fun parseDffRejectsDstCompression() {
        DsdCodec.parseHeader(dff(compression = "DST "))
    }

    @Test(expected = IOException::class)
    fun parseDsfRejectsUnsupportedChannels() {
        DsdCodec.parseHeader(dsf(channels = 5))
    }

    @Test(expected = IOException::class)
    fun parseDsfRejectsBadBits() {
        DsdCodec.parseHeader(dsf(bits = 4))
    }

    @Test(expected = IOException::class)
    fun parseHeaderRejectsGarbage() {
        DsdCodec.parseHeader(ByteArray(32) { 0x33.toByte() })
    }

    @Test
    fun parseDffDurationAccountsForEightBitsPerByte() {
        // 回归：修复前 dsdSamples = 字节数/声道数（漏乘 8）⇒ DFF 时长只有真实值的 1/8。
        // 8192 B ÷ 2 ch × 8 bit = 32768 采样/声道 ⇒ 32768/2822400 s = 11.6 ms（取整 11609 µs）
        val t = DsdCodec.parseHeader(dff())
        assertEquals(32768L, t.dsdSamplesPerChannel)
        assertEquals(11609L, t.durationUs)
    }

    @Test
    fun highRateDsdDecimatesToAtMost48kHz() {
        // DSD128：5.6448 MHz / 128 = 44.1 kHz（修复前 MAX_PCM_RATE=192k 时 decimation 只会是 64 ⇒ 88.2 kHz）
        val t128 = DsdCodec.parseHeader(dsf(sampleRate = 5_644_800))
        assertEquals(128, t128.decimation)
        assertEquals(44_100, t128.pcmSampleRate)

        // DSD256：11.2896 MHz / 256 = 44.1 kHz
        val t256 = DsdCodec.parseHeader(dsf(sampleRate = 11_289_600))
        assertEquals(256, t256.decimation)
        assertEquals(44_100, t256.pcmSampleRate)
    }

    @Test
    fun seekMappingRoundTripIsMonotonicAndBlockAligned() {
        val t = DsdCodec.parseHeader(dsf(sampleCount = 282_240_000L)) // 100 s
        var prevUs = -1L
        // 0s / 1ms / 0.5s / 1s / 30.123456s / 99.999999s / 超界值
        for (us in longArrayOf(0L, 1_000L, 500_000L, 1_000_000L, 30_123_456L, 99_999_999L, Long.MAX_VALUE / 2)) {
            val bytes = DsdCodec.dataBytesForPositionUs(t, us)
            assertEquals("结果须对齐到块组边界", 0L, bytes % t.blockGroupBytes)
            val back = DsdCodec.positionUsForDataBytes(t, bytes)
            assertTrue("逆映射不得超过原时间", back <= us.coerceAtMost(t.durationUs))
            assertTrue("映射须单调不减", back >= prevUs)
            prevUs = back
        }
        // 超界钳到文件末尾；负值钳到 0
        assertEquals(t.dataByteLength, DsdCodec.dataBytesForPositionUs(t, Long.MAX_VALUE / 2))
        assertEquals(0L, DsdCodec.dataBytesForPositionUs(t, -5L))
    }

    @Test
    fun decoderAllOnesYieldsNearFullScalePositive() {
        val dec = DsdCodec.ChannelDecoder(64)
        val out = ByteArray(64)
        var pos = 0
        // 喂 64 字节全 0xFF（512 bit）⇒ 8 个 PCM 帧
        repeat(64) { pos = dec.feedByte(0xFF, lsbFirst = false, out, pos) }
        assertEquals(16, pos)
        // 前若干帧仍在滑动窗口爬升，稳定后应接近 +32767
        val last = le16Signed(out, 14)
        assertTrue("全 1 DSD 应为正满幅附近，实际=$last", last > 32000)
    }

    @Test
    fun decoderAllZerosYieldsNearFullScaleNegative() {
        val dec = DsdCodec.ChannelDecoder(64)
        val out = ByteArray(64)
        var pos = 0
        repeat(64) { pos = dec.feedByte(0x00, lsbFirst = false, out, pos) }
        assertEquals(16, pos)
        val last = le16Signed(out, 14)
        assertTrue("全 0 DSD 应为负满幅附近，实际=$last", last < -32000)
    }

    @Test
    fun decoderAlternatingBitsYieldsNearZero() {
        val dec = DsdCodec.ChannelDecoder(64)
        val out = ByteArray(64)
        var pos = 0
        // 0x55 / 0xAA 交替 ⇒ 每 64 bit 窗内 1 与 0 数量相等 ⇒ 接近 0
        repeat(64) { i -> pos = dec.feedByte(if (i % 2 == 0) 0x55 else 0xAA, lsbFirst = true, out, pos) }
        assertEquals(16, pos)
        for (f in 0 until 8) {
            val v = le16Signed(out, f * 2)
            assertTrue("交替 bit 应接近 0，帧 $f=$v", kotlin.math.abs(v) < 32)
        }
    }

    @Test
    fun decoderStatePersistsAcrossChunks() {
        val dec = DsdCodec.ChannelDecoder(64)
        val out = ByteArray(64)
        // 分两次各 32 字节喂入（跨 decimation 边界），应与一次 64 字节逐字节等价
        var p = 0
        repeat(32) { p = dec.feedByte(0xFF, false, out, p) }
        repeat(32) { p = dec.feedByte(0xFF, false, out, p) }
        assertEquals(16, p)

        val dec2 = DsdCodec.ChannelDecoder(64)
        val out2 = ByteArray(64)
        var p2 = 0
        repeat(64) { p2 = dec2.feedByte(0xFF, false, out2, p2) }
        assertTrue(out.contentEquals(out2))
    }
}
