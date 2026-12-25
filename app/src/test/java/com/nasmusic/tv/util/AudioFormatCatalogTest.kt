package com.nasmusic.tv.util

import com.nasmusic.tv.data.model.SongTechnicalInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [AudioFormatCatalog] 纯 JVM 单测：编码/容器标签映射、后缀与 URL 解析、后端字段归一与合并优先级。
 */
class AudioFormatCatalogTest {

    @Test
    fun dsfAndDffMapToDsdCodecAndSpecificContainer() {
        assertEquals(AudioFormatCatalog.FormatLabels("DSD", "DSF"), AudioFormatCatalog.fromExtension("dsf"))
        assertEquals(AudioFormatCatalog.FormatLabels("DSD", "DFF"), AudioFormatCatalog.fromExtension(".DFF"))
        assertEquals(AudioFormatCatalog.FormatLabels("DSD", "DSD"), AudioFormatCatalog.fromExtension("DSD"))
    }

    @Test
    fun urlExtensionIgnoresQueryAndFragmentAndRequiresWhitelist() {
        assertEquals("DSF", AudioFormatCatalog.fromPathOrUrl("https://cdn.example.com/a/b/track.dsf?token=x.flac#frag")?.container)
        assertEquals("MP3", AudioFormatCatalog.fromPathOrUrl("https://x.example/y.dsf.mp3")?.container)
        assertNull(AudioFormatCatalog.fromPathOrUrl("https://d.pcs.baidu.com/file/abc123def?fid=123"))
        assertNull(AudioFormatCatalog.fromPathOrUrl("https://cdn.example/a.html"))
        assertNull(AudioFormatCatalog.fromPathOrUrl("C:\\music\\dir.name\\noext"))
        assertEquals("FLAC", AudioFormatCatalog.fromPathOrUrl("C:\\music\\专辑.FLAC")?.container)
    }

    @Test
    fun commonAudioExtensionsMapped() {
        assertEquals(AudioFormatCatalog.FormatLabels("PCM", "WAV"), AudioFormatCatalog.fromExtension("wav"))
        assertEquals(AudioFormatCatalog.FormatLabels("FLAC", "FLAC"), AudioFormatCatalog.fromExtension("flac"))
        assertEquals(AudioFormatCatalog.FormatLabels("APE", "APE"), AudioFormatCatalog.fromExtension("ape"))
        assertEquals(AudioFormatCatalog.FormatLabels("Opus", "OGG"), AudioFormatCatalog.fromExtension("opus"))
        assertEquals(AudioFormatCatalog.FormatLabels("", "M4A"), AudioFormatCatalog.fromExtension("m4a"))
    }

    @Test
    fun normalizeCodecHandlesNasAndMimeVariants() {
        assertEquals("DSD", AudioFormatCatalog.normalizeCodec("dsf"))
        assertEquals("DSD", AudioFormatCatalog.normalizeCodec("dff"))
        assertEquals("DSD", AudioFormatCatalog.normalizeCodec("DSD"))
        assertEquals("DSD", AudioFormatCatalog.normalizeCodec("audio/x-dsf"))
        assertEquals("PCM", AudioFormatCatalog.normalizeCodec("pcm_s24le"))
        assertEquals("DTS", AudioFormatCatalog.normalizeCodec("dca"))
        assertEquals("AC-3", AudioFormatCatalog.normalizeCodec("ac3"))
        assertEquals("FLAC", AudioFormatCatalog.normalizeCodec("audio/flac"))
        assertEquals("WMA", AudioFormatCatalog.normalizeCodec("wmav2"))
        assertEquals("", AudioFormatCatalog.normalizeCodec(""))
    }

    @Test
    fun normalizeContainerHandlesFfmpegListAndMime() {
        assertEquals("M4A", AudioFormatCatalog.normalizeContainer("mov,mp4,m4a,3gp,3g2,mj2"))
        assertEquals("DSF", AudioFormatCatalog.normalizeContainer("dsf"))
        assertEquals("WAV", AudioFormatCatalog.normalizeContainer("audio/x-wav"))
        assertEquals("MKA", AudioFormatCatalog.normalizeContainer("matroska,webm"))
        assertEquals("FLAC", AudioFormatCatalog.normalizeContainer("flac"))
    }

    @Test
    fun resolveLabelsForBaiduDsfWithExtensionlessPlayUrl() {
        val labels = AudioFormatCatalog.resolveLabels(
            path = "/音乐/古典/交响诗.dsf",
            url = "https://d.pcs.baidu.com/file/xyzabc?fid=123",
        )
        assertEquals("DSD", labels.codec)
        assertEquals("DSF", labels.container)

        // NAS 的 universal 流地址 query 里带 flac/mp3，不得误判为 MP3 容器
        val nasLabels = AudioFormatCatalog.resolveLabels(
            codecHint = "dsd",
            formatHint = "dsf",
            url = "http://nas:8096/Audio/id/universal?Container=flac,mp3",
        )
        assertEquals("DSD", nasLabels.codec)
        assertEquals("DSF", nasLabels.container)
    }

    @Test
    fun formatSampleRateFormatsPcmAndDsd() {
        assertEquals("44.1 kHz", AudioFormatCatalog.formatSampleRate(44_100))
        assertEquals("48 kHz", AudioFormatCatalog.formatSampleRate(48_000))
        assertEquals("88.2 kHz", AudioFormatCatalog.formatSampleRate(88_200))
        assertEquals("22.05 kHz", AudioFormatCatalog.formatSampleRate(22_050))
        assertEquals("—", AudioFormatCatalog.formatSampleRate(0))
        assertEquals("DSD64 · 2.82 MHz", AudioFormatCatalog.formatSampleRate(2_822_400))
        assertEquals("DSD128 · 5.64 MHz", AudioFormatCatalog.formatSampleRate(5_644_800))
        assertEquals("DSD256 · 11.29 MHz", AudioFormatCatalog.formatSampleRate(11_289_600))
        assertEquals("DSD512 · 22.58 MHz", AudioFormatCatalog.formatSampleRate(22_579_200))
    }

    @Test
    fun mergePrefersProbeAndComputesBitrateFromSizeAndDuration() {
        val base = SongTechnicalInfo(codec = "MP3", format = "MP3", bitrate = 320)
        val labels = AudioFormatCatalog.FormatLabels("DSD", "DSF")
        val probe = AudioHeaderProbe.Parsed(
            codec = "DSD",
            container = "DSF",
            sampleRate = 2_822_400,
            channels = 2,
            bitrateKbps = 0, // 由大小/时长补算
            durationMs = 200_000L,
            fileSize = 141_120_000L, // 200s @ 5644.8kbps ≈ 141,120,000B
        )
        val merged = AudioFormatCatalog.merge(base, labels, probe)
        assertEquals("DSD", merged.codec)
        assertEquals("DSF", merged.format)
        assertEquals(2_822_400, merged.sampleRate)
        assertEquals(2, merged.channels)
        assertEquals(200_000L, merged.durationMs)
        assertEquals(141_120_000L, merged.fileSize)
        assertEquals(5644, merged.bitrate)

        // 无探测时保留基础信息
        val fallbackOnly = AudioFormatCatalog.merge(base, labels, null)
        assertEquals("MP3", fallbackOnly.codec)
        assertEquals("MP3", fallbackOnly.format)
        assertEquals(320, fallbackOnly.bitrate)
    }
}
