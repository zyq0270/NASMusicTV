package com.nasmusic.tv.util

import com.nasmusic.tv.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [AudioPlaybackSupport] 纯 JVM 单测：三态判定、源类型降级（NAS 放行）、后缀解析口径。
 */
class AudioPlaybackSupportTest {

    private fun localSong(path: String) = Song(
        id = "local_1",
        title = "t",
        path = path,
        isLocalSong = true,
        storageType = "USB",
    )

    private fun baiduSong(path: String) = Song(
        id = "ntwk_baidu_1",
        title = "t",
        path = path,
        isNetworkSong = true,
        networkSource = "baidu",
    )

    private fun nasSong(path: String? = null, streamUrl: String? = null) = Song(
        id = "nas_1",
        title = "t",
        path = path,
        streamUrl = streamUrl,
    )

    @Test
    fun apeIsExplicitlyUnsupportedWithLabel() {
        val verdict = AudioPlaybackSupport.ofPathOrUrl("C:\\music\\专辑\\track.ape")
        assertEquals(AudioPlaybackSupport.Support.UNSUPPORTED, verdict.support)
        assertEquals("APE", verdict.formatLabel)
    }

    @Test
    fun historicallyCommonButUnplayableFormatsAreAllUnsupported() {
        val extensions = listOf(
            "ape", "wma", "aif", "aiff", "aifc", "wv", "tta", "tak", "mpc",
            "ra", "au", "snd", "cda", "dts", "dtshd", "mid", "midi",
        )
        for (ext in extensions) {
            val verdict = AudioPlaybackSupport.ofPathOrUrl("/music/track.$ext")
            assertEquals("$ext should be UNSUPPORTED", AudioPlaybackSupport.Support.UNSUPPORTED, verdict.support)
            assertTrue("$ext should carry a label", verdict.formatLabel.isNotBlank())
        }
    }

    @Test
    fun playableFormatsAreSupported() {
        val extensions = listOf(
            "mp3", "mp2", "mp1", "flac", "m4a", "m4b", "m4r", "mp4",
            "aac", "ogg", "oga", "opus", "wav", "amr", "ac3", "eac3", "ec3",
            "mka", "webm", "dsf", "dff",
        )
        for (ext in extensions) {
            val verdict = AudioPlaybackSupport.ofPathOrUrl("/music/track.$ext")
            assertEquals("$ext should be SUPPORTED", AudioPlaybackSupport.Support.SUPPORTED, verdict.support)
        }
    }

    @Test
    fun unknownExtensionOrMissingExtensionIsUnknownWithEmptyLabel() {
        assertEquals(AudioPlaybackSupport.Support.UNKNOWN, AudioPlaybackSupport.ofPathOrUrl("/music/track.xyz").support)
        val noExt = AudioPlaybackSupport.ofPathOrUrl("https://d.pcs.baidu.com/file/abc123def")
        assertEquals(AudioPlaybackSupport.Support.UNKNOWN, noExt.support)
        assertEquals("", noExt.formatLabel)
        assertEquals(AudioPlaybackSupport.Support.UNKNOWN, AudioPlaybackSupport.ofPathOrUrl(null).support)
        assertEquals(AudioPlaybackSupport.Support.UNKNOWN, AudioPlaybackSupport.ofPathOrUrl("   ").support)
    }

    @Test
    fun urlQueryAndFragmentAreStrippedBeforeExtensionLookup() {
        // 网盘直链把后缀藏在 query 里：必须按文件名判定，不能被 `?token=x.flac` 带偏。
        assertEquals(
            AudioPlaybackSupport.Support.UNSUPPORTED,
            AudioPlaybackSupport.ofPathOrUrl("https://d.pcs.baidu.com/file/track.ape?token=x.flac#frag").support
        )
        assertEquals(
            AudioPlaybackSupport.Support.SUPPORTED,
            AudioPlaybackSupport.ofPathOrUrl("https://cdn.example.com/a/track.flac?sign=abc").support
        )
    }

    @Test
    fun directFileSourcesRejectUnsupportedFormats() {
        assertTrue(AudioPlaybackSupport.isUnsupported(localSong("/sdcard/Music/a.APE")))
        assertTrue(AudioPlaybackSupport.isUnsupported(baiduSong("/music/a.aiff")))
        // 已下载的歌（storageType 非空）也算直连文件
        assertTrue(
            AudioPlaybackSupport.isUnsupported(
                Song(id = "dl", title = "t", path = "/data/music/a.wma", storageType = "DOWNLOAD")
            )
        )
    }

    @Test
    fun nasSourceDegradesUnsupportedToUnknownSoServerTranscodeStillWorks() {
        // Jellyfin universal 会把白名单外的格式服务端转码 —— 按后缀拒绝会误杀，故降级为 UNKNOWN 放行。
        val verdict = AudioPlaybackSupport.of(nasSong(path = "/media/a.ape"))
        assertEquals(AudioPlaybackSupport.Support.UNKNOWN, verdict.support)
        assertFalse(AudioPlaybackSupport.isUnsupported(nasSong(path = "/media/a.ape")))
        // 支持的后缀仍是 SUPPORTED（不需要降级）
        assertEquals(
            AudioPlaybackSupport.Support.SUPPORTED,
            AudioPlaybackSupport.of(nasSong(path = "/media/a.flac")).support
        )
    }

    @Test
    fun streamUrlIsUsedWhenPathIsBlank() {
        val verdict = AudioPlaybackSupport.of(
            Song(id = "l", title = "t", isLocalSong = true, storageType = "USB", streamUrl = "file:///a/b.ape")
        )
        assertEquals(AudioPlaybackSupport.Support.UNSUPPORTED, verdict.support)
        assertEquals("APE", verdict.formatLabel)
    }

    @Test
    fun labelOfExtensionIsHumanReadable() {
        assertEquals("APE", AudioPlaybackSupport.labelOfExtension(".Ape"))
        assertEquals("DSF", AudioPlaybackSupport.labelOfExtension("dsf"))
        assertEquals("WMA", AudioPlaybackSupport.labelOfExtension("wma"))
        assertEquals("", AudioPlaybackSupport.labelOfExtension(null))
    }

    @Test
    fun firstPlayableIndexReturnsStartWhenItIsPlayable() {
        val songs = listOf(localSong("/m/a.flac"), localSong("/m/b.ape"))
        assertEquals(0, AudioPlaybackSupport.firstPlayableIndex(songs, 0))
    }

    @Test
    fun firstPlayableIndexSkipsUnsupportedPrefix() {
        val songs = listOf(
            localSong("/m/a.ape"),
            localSong("/m/b.wma"),
            localSong("/m/c.flac"),
        )
        assertEquals(2, AudioPlaybackSupport.firstPlayableIndex(songs, 0))
    }

    @Test
    fun firstPlayableIndexDoesNotWrapAround() {
        // ⛔ 所有者 2026-12-26 裁决「不回绕」：起点之后全不支持就返回 null，
        // 即使起点之前有能播的。这条断言把裁决钉死，防止将来被"顺手"改成回绕。
        val songs = listOf(
            localSong("/m/a.flac"),
            localSong("/m/b.ape"),
            localSong("/m/c.aiff"),
        )
        assertNull(AudioPlaybackSupport.firstPlayableIndex(songs, 1))
    }

    @Test
    fun firstPlayableIndexClampsIndexAndHandlesEmptyQueue() {
        val songs = listOf(localSong("/m/a.flac"))
        assertEquals(0, AudioPlaybackSupport.firstPlayableIndex(songs, 99))
        assertEquals(0, AudioPlaybackSupport.firstPlayableIndex(songs, -5))
        assertNull(AudioPlaybackSupport.firstPlayableIndex(emptyList(), 0))
    }
}