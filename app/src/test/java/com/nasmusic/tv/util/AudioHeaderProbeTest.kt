package com.nasmusic.tv.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [AudioHeaderProbe] 纯 JVM 单测：以流头魔数与格式字段为地面真值识别编码/容器与参数。
 */
class AudioHeaderProbeTest {

    private fun le32(v: Int) = byteArrayOf(v.toByte(), (v ushr 8).toByte(), (v ushr 16).toByte(), (v ushr 24).toByte())
    private fun le16(v: Int) = byteArrayOf(v.toByte(), (v ushr 8).toByte())
    private fun le64(v: Long) = ByteArray(8) { i -> ((v ushr (8 * i)) and 0xFF).toByte() }
    private fun be64(v: Long) = ByteArray(8) { i -> ((v ushr (8 * (7 - i))) and 0xFF).toByte() }
    private fun concat(vararg parts: ByteArray): ByteArray {
        var size = 0
        for (p in parts) size += p.size
        val out = ByteArray(size)
        var pos = 0
        for (p in parts) {
            System.arraycopy(p, 0, out, pos, p.size)
            pos += p.size
        }
        return out
    }

    private fun dsfHeader(channels: Int = 2, sampleRate: Int = 2_822_400, bits: Int = 1, sampleCount: Long = 2_822_400L): ByteArray =
        concat(
            "DSD ".toByteArray(), le64(28), le64(0), le64(0),
            "fmt ".toByteArray(), le64(52), le32(1), le32(0), le32(channels), le32(channels),
            le32(sampleRate), le32(bits), le64(sampleCount), le32(4096), le32(0),
            "data".toByteArray(), le64(4096L * 2 + 12),
            ByteArray(16) { 0x55 },
        )

    private fun dffHeader(compression: String = "DSD "): ByteArray {
        val fsChunk = concat("FS  ".toByteArray(), be64(4), be32Bytes(2_822_400))
        val chnlChunk = concat("CHNL".toByteArray(), be64(10), byteArrayOf(0, 2), ByteArray(8) { 0x20 })
        val cmprChunk = concat("CMPR".toByteArray(), be64(8), compression.toByteArray(), "DSD ".toByteArray())
        val propBody = concat("SND ".toByteArray(), fsChunk, chnlChunk, cmprChunk)
        val prop = concat("PROP".toByteArray(), be64(propBody.size.toLong()), propBody)
        val dsd = concat("DSD ".toByteArray(), be64(4096L * 2))
        return concat("FRM8".toByteArray(), be64(0), "DSD ".toByteArray(), prop, dsd, ByteArray(16))
    }

    private fun be32Bytes(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())

    @Test
    fun dsfHeaderParsedAndMsbFlagDoesNotInflateBitrate() {
        val lsb = AudioHeaderProbe.parsePrefix(dsfHeader(bits = 1), totalSizeBytes = 141_120_000L, fallback = AudioFormatCatalog.fromExtension("dsf"))
        assertNotNull(lsb)
        assertEquals("DSD", lsb!!.codec)
        assertEquals("DSF", lsb.container)
        assertEquals(2_822_400, lsb.sampleRate)
        assertEquals(2, lsb.channels)
        assertEquals(5645, lsb.bitrateKbps) // 2.8224MHz × 2ch × 1bit
        assertEquals(1000L, lsb.durationMs)
        assertEquals(141_120_000L, lsb.fileSize)

        // DSF 的 bits=8 是 MSB-first 字节序标志，物理仍是 1bit 采样，码率不能乘 8
        val msb = AudioHeaderProbe.parsePrefix(dsfHeader(bits = 8))!!
        assertEquals(5645, msb.bitrateKbps)
    }

    @Test
    fun dffHeaderParsedAndDstCompressedFallsBackToLabels() {
        val dff = AudioHeaderProbe.parsePrefix(dffHeader(), fallback = AudioFormatCatalog.fromExtension("dff"))!!
        assertEquals("DSD", dff.codec)
        assertEquals("DFF", dff.container)
        assertEquals(2_822_400, dff.sampleRate)
        assertEquals(2, dff.channels)

        val dst = AudioHeaderProbe.parsePrefix(dffHeader(compression = "DST "), fallback = AudioFormatCatalog.fromExtension("dff"))!!
        assertEquals("DSD", dst.codec)
        assertEquals("DFF", dst.container)
    }

    @Test
    fun magicBeatsWrongExtensionFallback() {
        val fallbackMp3 = AudioFormatCatalog.FormatLabels("MP3", "MP3")
        val parsed = AudioHeaderProbe.parsePrefix(dsfHeader(), contentType = "audio/mpeg", fallback = fallbackMp3)!!
        assertEquals("DSD", parsed.codec)
        assertEquals("DSF", parsed.container)
    }

    @Test
    fun flacStreamInfoParsedWithSampleRateChannelsAndDuration() {
        // 96kHz, 2ch, 24-bit, 12,000,000 samples → 125s
        val packed = (96_000L shl 44) or (1L shl 41) or (23L shl 36) or 12_000_000L
        val header = concat(
            "fLaC".toByteArray(),
            byteArrayOf(0x80.toByte(), 0x00, 0x00, 0x22), // last block, type 0 STREAMINFO, length 34
            ByteArray(10), // min/max block size + min/max frame size
            be64(packed),
            ByteArray(16), // 16 字节 MD5（凑够 STREAMINFO 34B）
        )
        val p = AudioHeaderProbe.parsePrefix(header)!!
        assertEquals("FLAC", p.codec)
        assertEquals("FLAC", p.container)
        assertEquals(96_000, p.sampleRate)
        assertEquals(2, p.channels)
        assertEquals(125_000L, p.durationMs)
    }

    @Test
    fun wavFmtChunkParsed() {
        val fmtBody = concat(
            le16(1), le16(2), le32(44_100), le32(176_400), le16(4), le16(16),
        )
        val wav = concat("RIFF".toByteArray(), le32(36), "WAVE".toByteArray(), "fmt ".toByteArray(), le32(16), fmtBody, ByteArray(4))
        val p = AudioHeaderProbe.parsePrefix(wav, totalSizeBytes = 17_640_000L)!!
        assertEquals("PCM", p.codec)
        assertEquals("WAV", p.container)
        assertEquals(44_100, p.sampleRate)
        assertEquals(2, p.channels)
        assertEquals(1_411, p.bitrateKbps) // byteRate 176,400 B/s × 8 = 1,411 kbps（修复前误显示 176）
        assertEquals(100_000L, p.durationMs)
    }

    @Test
    fun mp3FrameAfterId3v2TagParsed() {
        val id3 = concat("ID3".toByteArray(), byteArrayOf(4, 0, 0, 0, 0, 0x10), ByteArray(16))
        val frame = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x00) // MPEG1 L3, brIdx 9=128kbps, 44100Hz, stereo
        val p = AudioHeaderProbe.parsePrefix(concat(id3, frame, ByteArray(16)))!!
        assertEquals("MP3", p.codec)
        assertEquals("MP3", p.container)
        assertEquals(44_100, p.sampleRate)
        assertEquals(128, p.bitrateKbps)
        assertEquals(2, p.channels)
    }

    @Test
    fun oggVorbisAndOpusHeadersParsed() {
        val oggHeader = ByteArray(27).apply {
            "OggS".toByteArray().copyInto(this, 0)
            this[26] = 1
        }
        val segTable = byteArrayOf(30)
        val vorbisPacket = concat(
            byteArrayOf(1), "vorbis".toByteArray(), ByteArray(4), byteArrayOf(2), le32(44_100), ByteArray(11),
        )
        val v = AudioHeaderProbe.parsePrefix(concat(oggHeader, segTable, vorbisPacket))!!
        assertEquals("Vorbis", v.codec)
        assertEquals("OGG", v.container)
        assertEquals(44_100, v.sampleRate)
        assertEquals(2, v.channels)

        val opusPacket = concat("OpusHead".toByteArray(), byteArrayOf(1, 2), ByteArray(10))
        val o = AudioHeaderProbe.parsePrefix(concat(oggHeader, segTable, opusPacket))!!
        assertEquals("Opus", o.codec)
        assertEquals(48_000, o.sampleRate)
        assertEquals(2, o.channels)
    }

    @Test
    fun m4aStsdDistinguishesAacAndAlac() {
        val ftyp = concat(be32Bytes(24), "ftypM4A ".toByteArray(), ByteArray(12))
        fun stsdWith(format: String) = concat(
            be32Bytes(40), "stsd".toByteArray(), ByteArray(8), // box header + version/flags + entry_count
            be32Bytes(24), format.toByteArray(), ByteArray(12),
        )
        val aac = AudioHeaderProbe.parsePrefix(concat(ftyp, stsdWith("mp4a")), fallback = AudioFormatCatalog.fromExtension("m4a"))!!
        assertEquals("AAC", aac.codec)
        assertEquals("M4A", aac.container)

        val alac = AudioHeaderProbe.parsePrefix(concat(ftyp, stsdWith("alac")), fallback = AudioFormatCatalog.fromExtension("m4a"))!!
        assertEquals("ALAC", alac.codec)
        assertEquals("M4A", alac.container)
    }

    @Test
    fun contentRangeTotalAndGarbageInputsHandled() {
        assertEquals(154_234_567L, AudioHeaderProbe.parseContentRangeTotal("bytes 0-65535/154234567"))
        assertEquals(0L, AudioHeaderProbe.parseContentRangeTotal("bytes 0-65535/*"))
        assertEquals(0L, AudioHeaderProbe.parseContentRangeTotal(null))
        assertEquals(0L, AudioHeaderProbe.parseContentRangeTotal("garbage"))
        assertNull(AudioHeaderProbe.parsePrefix(ByteArray(4)))
        assertNull(AudioHeaderProbe.parsePrefix(ByteArray(128) { (it * 37 % 251).toByte() }))
    }
}
