package com.nasmusic.tv.player

import android.media.MediaExtractor
import android.os.Looper
import androidx.media3.exoplayer.ExoPlayer
import com.nasmusic.tv.backend.local.LoudnessAnalyzer
import com.nasmusic.tv.data.model.LoudnessEntry
import com.nasmusic.tv.data.model.ReplayGainInfo
import com.nasmusic.tv.data.model.ReplayGainSource
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.prefs.AppPreferences
import com.nasmusic.tv.data.prefs.RoadmapPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowMediaExtractor
import java.io.IOException

/**
 * v2.40.7 volume balance coordinator state tests (see docs/archive/volume-balance-dev-plan.md §八).
 *
 * Drives [ReplayGainController] through its preference / loudness-map flows and asserts the
 * gains pushed to a fake [GainTarget] (the BalanceGainProcessor handle). The real
 * LoudnessAnalyzer.measure is never needed: measurement results enter via the persisted
 * loudness map flow (the same path a DataStore write reaches on a real device).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [VolumeBalanceStateTest.FailingMediaExtractorShadow::class])
class VolumeBalanceStateTest {

    /**
     * Robolectric 的 ShadowMediaExtractor 对不存在的路径不抛异常（返回 0 条轨道 ⇒ 非暂态失败），
     * 这里让 `setDataSource(String)` 抛 IOException，以便真实驱动「源打不开 ⇒ transient」路径。
     */
    @Implements(MediaExtractor::class)
    class FailingMediaExtractorShadow : ShadowMediaExtractor() {
        @Implementation
        public override fun setDataSource(path: String) {
            throw IOException("simulated transient source failure: $path")
        }
    }

    private class Fixture(
        val controller: ReplayGainController,
        val prefs: RoadmapPreferences,
        val appPrefs: AppPreferences,
        val enabled: MutableStateFlow<Boolean>,
        val target: MutableStateFlow<Int>,
        val maxBoost: MutableStateFlow<Int>,
        val loudnessMap: MutableStateFlow<Map<String, LoudnessEntry>>,
    ) {
        fun idle() {
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private class FakeGainTarget : GainTarget {
        var lastGain: Float = Float.NaN
        var limiterOn: Boolean = false
        var takeLimitDepthCalls: Int = 0
        var depthToTake: Float = 0f
        override fun setTargetGain(linear: Float) { lastGain = linear }
        override fun setLimiterEnabled(enabled: Boolean) { limiterOn = enabled }
        override fun takeLimitDepthDb(): Float {
            takeLimitDepthCalls++
            return depthToTake
        }
    }

    private fun fixture(
        enabled: Boolean = true,
        target: Int = -16,
        maxBoost: Int = 24,
    ): Fixture {
        val prefs = Mockito.mock(RoadmapPreferences::class.java)
        Mockito.`when`(prefs.replayGainMapFlow()).thenReturn(MutableStateFlow(emptyMap()))
        val loudnessMap = MutableStateFlow<Map<String, LoudnessEntry>>(emptyMap())
        Mockito.`when`(prefs.volumeBalanceLoudnessFlow()).thenReturn(loudnessMap)
        val appPrefs = Mockito.mock(AppPreferences::class.java)
        val enabledFlow = MutableStateFlow(enabled)
        val targetFlow = MutableStateFlow(target)
        val maxBoostFlow = MutableStateFlow(maxBoost)
        Mockito.`when`(appPrefs.volumeBalanceEnabled).thenReturn(enabledFlow)
        Mockito.`when`(appPrefs.volumeBalanceTargetLufs).thenReturn(targetFlow)
        Mockito.`when`(appPrefs.volumeBalanceMaxBoostDb).thenReturn(maxBoostFlow)
        val controller = ReplayGainController(RuntimeEnvironment.getApplication(), prefs, appPrefs)
        return Fixture(controller, prefs, appPrefs, enabledFlow, targetFlow, maxBoostFlow, loudnessMap)
    }

    private fun player(): ExoPlayer = Mockito.mock(ExoPlayer::class.java)

    private fun ReplayGainController.putGain(key: String, db: Float, source: ReplayGainSource = ReplayGainSource.TAG_ID3) {
        val gains = field<MutableMap<String, ReplayGainInfo>>("gains")
        gains[key] = ReplayGainInfo(db, source)
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> ReplayGainController.field(name: String): T {
        val f = ReplayGainController::class.java.getDeclaredField(name)
        f.isAccessible = true
        return f.get(this) as T
    }

    private fun ReplayGainController.rememberLocal(key: String, path: String = "/music/$key.mp3") {
        field<MutableMap<String, String>>("localSources")[key] = path
    }

    private fun lastVolume(player: ExoPlayer): Float {
        val captor = ArgumentCaptor.forClass(Float::class.java)
        Mockito.verify(player, Mockito.atLeastOnce()).volume = captor.capture()
        return captor.value
    }

    @Test fun `enable and target changes apply immediately`() {
        val f = fixture(enabled = false, target = -16)
        f.controller.putGain("a", -6f) // trackLufs = -12
        val main = player()
        val target = FakeGainTarget()
        f.controller.registerProcessor(main, target)
        f.controller.commit("a", main, 1f)
        assertEquals(1f, target.lastGain, 1e-4f)
        assertFalse(target.limiterOn)
        assertTrue(target.takeLimitDepthCalls >= 1)

        f.enabled.value = true
        f.idle()
        // -16 - (-12) = -4 dB
        assertEquals(0.63095734f, target.lastGain, 1e-3f)
        assertTrue(target.limiterOn)
        assertEquals(1f, lastVolume(main), 1e-4f)

        f.target.value = -14
        f.idle()
        // -14 - (-12) = -2 dB
        assertEquals(0.79432823f, target.lastGain, 1e-3f)

        f.enabled.value = false
        f.idle()
        assertEquals(1f, target.lastGain, 1e-4f)
        assertFalse(target.limiterOn)
        f.controller.release()
    }

    @Test fun `max boost setting caps boost immediately`() {
        val f = fixture(enabled = true, target = -16, maxBoost = 24)
        val main = player()
        val target = FakeGainTarget()
        f.controller.registerProcessor(main, target)
        // lufs -30 → gain +14 dB at maxBoost 24
        f.loudnessMap.value = mapOf("quiet" to LoudnessEntry(-30f, 0f, LoudnessAnalyzer.ALGO_VER, 1L))
        f.idle()
        f.controller.commit("quiet", main, 1f)
        assertEquals(5.0118723f, target.lastGain, 1e-3f)

        f.maxBoost.value = 6
        f.idle()
        // capped to +6 dB
        assertEquals(1.9952624f, target.lastGain, 1e-3f)
        f.controller.release()
    }

    @Test fun `per song isolation late result of old song does not overwrite new song`() {
        val f = fixture(enabled = true, target = -16)
        val main = player()
        val target = FakeGainTarget()
        f.controller.registerProcessor(main, target)
        f.controller.commit("new", main, 1f)
        assertEquals(1f, target.lastGain, 1e-4f)

        // Late result for the old song arrives after switching to "new": must not touch "new".
        f.loudnessMap.value = mapOf("old" to LoudnessEntry(-6f, -1f, LoudnessAnalyzer.ALGO_VER, 1L))
        f.idle()
        assertEquals(1f, target.lastGain, 1e-4f)

        // Switching back to "old" hits the cached entry.
        f.controller.commit("old", main, 1f)
        // -16 - (-6) = -10 dB
        assertEquals(0.31622776f, target.lastGain, 1e-3f)

        f.controller.commit("new", main, 1f)
        assertEquals(1f, target.lastGain, 1e-4f)
        f.controller.release()
    }

    @Test fun `crossfade two players keep independent balance gains`() {
        val f = fixture(enabled = true, target = -16)
        f.controller.putGain("quiet", -6f) // trackLufs -12 → gain -4 dB
        f.controller.putGain("loud", 0f)   // trackLufs -18 → gain +2 dB
        val main = player()
        val secondary = player()
        val mainTarget = FakeGainTarget()
        val secondaryTarget = FakeGainTarget()
        f.controller.registerProcessor(main, mainTarget)
        f.controller.registerProcessor(secondary, secondaryTarget)
        f.controller.commit("quiet", main, 1f)
        f.controller.commit("loud", secondary, 1f)
        assertEquals(0.63095734f, mainTarget.lastGain, 1e-3f)
        assertEquals(1.2589254f, secondaryTarget.lastGain, 1e-3f)
        // Each player's ExoPlayer volume only carries appVolume × fade.
        assertEquals(1f, lastVolume(main), 1e-4f)
        assertEquals(1f, lastVolume(secondary), 1e-4f)
        f.controller.release()
    }

    @Test fun `legacy replay gain equivalence at target minus eighteen`() {
        val f = fixture(enabled = true, target = -18)
        f.controller.putGain("quiet", -6f) // trackLufs = -12 → gain -6 dB (old RG behaviour)
        f.controller.putGain("loud", 0f)   // trackLufs = -18 → gain 0 dB
        f.controller.putGain("boosted", 6f) // tag gain > 0 → trackLufs = -24 → gain +6 dB (Q3 allows boost)
        val main = player()
        val secondary = player()
        val third = player()
        val mainTarget = FakeGainTarget()
        val secondaryTarget = FakeGainTarget()
        val thirdTarget = FakeGainTarget()
        f.controller.registerProcessor(main, mainTarget)
        f.controller.registerProcessor(secondary, secondaryTarget)
        f.controller.registerProcessor(third, thirdTarget)
        f.controller.commit("quiet", main, 1f)
        f.controller.commit("loud", secondary, 1f)
        f.controller.commit("boosted", third, 1f)
        assertEquals(0.5011872f, mainTarget.lastGain, 1e-4f)
        assertEquals(1f, secondaryTarget.lastGain, 1e-4f)
        assertEquals(1.9952624f, thirdTarget.lastGain, 1e-3f)
        f.controller.release()
    }

    @Test fun `quiet track gets full boost not truncated by peak`() {
        val f = fixture(enabled = true, target = -16, maxBoost = 24)
        val main = player()
        val target = FakeGainTarget()
        f.controller.registerProcessor(main, target)
        // lufs -30 → +14 dB; peakDb 0 dBFS must NOT truncate the gain (limiter handles clipping).
        f.loudnessMap.value = mapOf("quiet" to LoudnessEntry(-30f, 0f, LoudnessAnalyzer.ALGO_VER, 1L))
        f.idle()
        f.controller.commit("quiet", main, 1f)
        assertEquals(5.0118723f, target.lastGain, 1e-3f)
        assertTrue(target.limiterOn)
        f.controller.release()
    }

    @Test fun `off returns unity gain and disables limiter`() {
        val f = fixture(enabled = true, target = -16)
        f.controller.putGain("a", -6f)
        val main = player()
        val target = FakeGainTarget()
        f.controller.registerProcessor(main, target)
        f.controller.commit("a", main, 1f)
        assertTrue(target.lastGain < 1f)
        assertTrue(target.limiterOn)

        f.enabled.value = false
        f.idle()
        assertEquals(1f, target.lastGain, 1e-4f)
        assertFalse(target.limiterOn)
        f.controller.release()
    }

    @Test fun `q4 flow untagged start then measured applies gain and late result only writes cache`() {
        val f = fixture(enabled = true, target = -16)
        val main = player()
        val target = FakeGainTarget()
        f.controller.registerProcessor(main, target)

        // Untagged start: original sound (unity gain), limiter armed.
        f.controller.commit("u", main, 1f)
        assertEquals(1f, target.lastGain, 1e-4f)
        assertTrue(target.limiterOn)

        // Measurement completes while still current → gain applied (lufs -20 → +4 dB).
        f.loudnessMap.value = mapOf("u" to LoudnessEntry(-20f, -3f, LoudnessAnalyzer.ALGO_VER, 1L))
        f.idle()
        assertEquals(1.5848932f, target.lastGain, 1e-3f)
        assertEquals(1f, lastVolume(main), 1e-4f)

        // A result arriving for a song that is no longer current only updates the cache.
        val secondary = player()
        val secondaryTarget = FakeGainTarget()
        f.controller.registerProcessor(secondary, secondaryTarget)
        f.controller.commit("v", secondary, 1f)
        f.loudnessMap.value = f.loudnessMap.value + ("u" to LoudnessEntry(-10f, -2f, LoudnessAnalyzer.ALGO_VER, 2L))
        f.idle()
        // "v" untouched, "u" entry updated in memory for next play
        assertEquals(1f, secondaryTarget.lastGain, 1e-4f)
        f.controller.commit("u", secondary, 1f)
        // target -16, lufs -10 → -6 dB
        assertEquals(0.5011872f, secondaryTarget.lastGain, 1e-3f)
        f.controller.release()
    }

    @Test fun `q9 clearing loudness map returns current song to unity and replaces map wholesale`() {
        val f = fixture(enabled = true, target = -16)
        val main = player()
        val target = FakeGainTarget()
        f.controller.registerProcessor(main, target)

        f.loudnessMap.value = mapOf(
            "a" to LoudnessEntry(-6f, -1f, LoudnessAnalyzer.ALGO_VER, 1L),
            "b" to LoudnessEntry(-20f, -2f, LoudnessAnalyzer.ALGO_VER, 2L),
        )
        f.idle()
        assertEquals(2, f.controller.field<Map<String, LoudnessEntry>>("loudness").size)
        f.controller.commit("a", main, 0.6f)
        // lufs -6, target -16 → -10 dB; volume is appVolume only
        assertEquals(0.31622776f, target.lastGain, 1e-3f)
        assertEquals(0.6f, lastVolume(main), 1e-4f)

        // Cache clear → empty map emission → whole map replaced, current gain back to unity.
        f.loudnessMap.value = emptyMap()
        f.idle()
        assertEquals(1f, target.lastGain, 1e-4f)
        assertEquals(0.6f, lastVolume(main), 1e-4f)
        assertTrue(f.controller.field<Map<String, LoudnessEntry>>("loudness").isEmpty())

        // Whole-map replacement (not per-entry merge): emitting only "b" removes "a".
        f.loudnessMap.value = mapOf(
            "a" to LoudnessEntry(-6f, -1f, LoudnessAnalyzer.ALGO_VER, 1L),
            "b" to LoudnessEntry(-20f, -2f, LoudnessAnalyzer.ALGO_VER, 2L),
        )
        f.idle()
        assertEquals(0.31622776f, target.lastGain, 1e-3f)
        f.loudnessMap.value = mapOf("b" to LoudnessEntry(-20f, -2f, LoudnessAnalyzer.ALGO_VER, 2L))
        f.idle()
        // "a" assignment re-evaluated against the replaced map → unity
        assertEquals(1f, target.lastGain, 1e-4f)
        assertEquals(setOf("b"), f.controller.field<Map<String, LoudnessEntry>>("loudness").keys)

        // "b" still resolves from the replaced map.
        f.controller.commit("b", main, 1f)
        // lufs -20, target -16 → +4 dB
        assertEquals(1.5848932f, target.lastGain, 1e-3f)
        f.controller.release()
    }

    @Test fun `late measurement keeps current fade factor`() {
        val f = fixture(enabled = true, target = -16)
        val main = player()
        val target = FakeGainTarget()
        f.controller.registerProcessor(main, target)
        f.controller.commit("a", main, 1f)
        f.controller.writeVolume(main, 1f, "a", 0.5f)
        assertEquals(0.5f, lastVolume(main), 1e-4f)
        // Late measurement writes gain but keeps the in-progress fade factor (no jump to full).
        f.loudnessMap.value = mapOf("a" to LoudnessEntry(-6f, -1f, LoudnessAnalyzer.ALGO_VER, 1L))
        f.idle()
        assertEquals(0.5f, lastVolume(main), 1e-4f)
        assertEquals(0.31622776f, target.lastGain, 1e-3f)
        f.controller.release()
    }

    @Test fun `q4 sampling guards prevent duplicate or unnecessary sampling`() {
        // OFF: no sampling queue entry.
        var f = fixture(enabled = false, target = -16)
        f.controller.rememberLocal("k")
        val p1 = player()
        f.controller.commit("k", p1, 1f)
        assertTrue(f.controller.field<MutableSet<String>>("sampling").isEmpty())
        f.controller.release()

        // Enabled, untagged, local source, no cache → queued then cleaned up in finally.
        f = fixture(enabled = true, target = -16)
        val p2 = player()
        val target = FakeGainTarget()
        f.controller.registerProcessor(p2, target)
        f.controller.rememberLocal("k")
        f.controller.commit("k", p2, 1f)
        assertTrue(f.controller.field<MutableSet<String>>("sampling").contains("k"))
        awaitSamplingCleanup(f)
        assertTrue(f.controller.field<MutableSet<String>>("sampling").isEmpty())
        f.controller.release()

        // Cached Failed entry (same algoVer) → no queue.
        f = fixture(enabled = true, target = -16)
        f.controller.rememberLocal("k")
        f.loudnessMap.value = mapOf(
            "k" to LoudnessEntry(0f, null, LoudnessAnalyzer.ALGO_VER, 1L, failed = true)
        )
        f.idle()
        f.controller.commit("k", player(), 1f)
        assertTrue(f.controller.field<MutableSet<String>>("sampling").isEmpty())
        f.controller.release()

        // Stale algoVer → cached entry invalidated → re-queued.
        f = fixture(enabled = true, target = -16)
        f.controller.rememberLocal("k")
        f.loudnessMap.value = mapOf(
            "k" to LoudnessEntry(-14f, -2f, LoudnessAnalyzer.ALGO_VER - 1, 1L)
        )
        f.idle()
        f.controller.commit("k", player(), 1f)
        assertTrue(f.controller.field<MutableSet<String>>("sampling").contains("k"))
        awaitSamplingCleanup(f)
        assertTrue(f.controller.field<MutableSet<String>>("sampling").isEmpty())
        f.controller.release()

        // L1 tag present → no queue.
        f = fixture(enabled = true, target = -16)
        f.controller.rememberLocal("k")
        f.controller.putGain("k", -6f)
        f.controller.commit("k", player(), 1f)
        assertTrue(f.controller.field<MutableSet<String>>("sampling").isEmpty())
        f.controller.release()

        // L1 read in flight (reading holds key) → no queue.
        f = fixture(enabled = true, target = -16)
        f.controller.rememberLocal("k")
        f.controller.field<MutableSet<String>>("reading").add("k")
        f.controller.commit("k", player(), 1f)
        assertTrue(f.controller.field<MutableSet<String>>("sampling").isEmpty())
        f.controller.release()

        // Network stream (http streamUrl) → queued（所有者 2026-12-26 裁决：L2 扩展覆盖网络流）。
        f = fixture(enabled = true, target = -16)
        f.controller.rememberLocal("k", "http://nas/audio/k.mp3")
        f.controller.commit("k", player(), 1f)
        assertTrue(f.controller.field<MutableSet<String>>("sampling").contains("k"))
        awaitSamplingCleanup(f)
        assertTrue(f.controller.field<MutableSet<String>>("sampling").isEmpty())
        f.controller.release()

        // No source at all (no path, no streamUrl) → no queue.
        f = fixture(enabled = true, target = -16)
        f.controller.commit("k", player(), 1f)
        assertTrue(f.controller.field<MutableSet<String>>("sampling").isEmpty())
        f.controller.release()
    }

    @Test fun `sampling source prefers streamUrl and never uses network virtual path`() {
        // 百度网盘网络曲：path 是网盘虚拟路径，streamUrl 才是可抽样的 HTTP 地址
        val baidu = Song(
            id = "ntwk_baidu_1",
            title = "t",
            isNetworkSong = true,
            networkSource = "baidu",
            path = "/apps/NASMusicTV/音乐/a.mp3",
            streamUrl = "https://d.pcs.baidu.com/file/abc?fid=1",
        )
        assertEquals("https://d.pcs.baidu.com/file/abc?fid=1", samplingSourceFor(baidu))
        // streamUrl 未解析 ⇒ 不得回退到网盘虚拟路径（否则 Failed to instantiate extractor）
        assertNull(samplingSourceFor(baidu.copy(streamUrl = null)))
        assertNull(samplingSourceFor(baidu.copy(streamUrl = "")))
        // 本地/下载曲（isNetworkSong=false）：streamUrl 优先，缺失时回退真实 path
        val local = Song(
            id = "local_1",
            title = "t",
            isLocalSong = true,
            path = "/storage/emulated/0/Music/a.flac",
        )
        assertEquals("/storage/emulated/0/Music/a.flac", samplingSourceFor(local))
        assertEquals(
            "content://media/external/audio/media/1",
            samplingSourceFor(local.copy(streamUrl = "content://media/external/audio/media/1")),
        )
        // NAS HTTP 流（无 path）走 streamUrl
        val nas = Song(id = "nas_1", title = "t", streamUrl = "http://nas:8096/Audio/1/stream?static=true")
        assertEquals("http://nas:8096/Audio/1/stream?static=true", samplingSourceFor(nas))
        // 无任何可用源
        assertNull(samplingSourceFor(Song(id = "empty", title = "t")))
    }

    @Test fun `transient failure cooldown prevents retry burst in one playback`() {
        val f = fixture(enabled = true, target = -16)
        f.controller.rememberLocal("k")
        val p = player()
        f.controller.commit("k", p, 1f)
        awaitSamplingCleanup(f)
        assertTrue(
            "采样必须已结束并清理队列",
            f.controller.field<MutableSet<String>>("sampling").isEmpty(),
        )
        val failures = f.controller.field<MutableMap<String, Int>>("transientFailures")
        assertEquals(1, failures["k"])
        // 同一播放内立刻再次 commit：冷却期拦住重试，不会在 ~1 s 内烧完 3 次机会。
        f.controller.commit("k", p, 1f)
        assertTrue(
            "冷却期内不得重新入队采样",
            f.controller.field<MutableSet<String>>("sampling").isEmpty(),
        )
        f.controller.release()
    }

    private fun awaitSamplingCleanup(f: Fixture) {
        val sampling = f.controller.field<MutableSet<String>>("sampling")
        val deadline = System.currentTimeMillis() + 5_000L
        while (sampling.isNotEmpty() && System.currentTimeMillis() < deadline) {
            f.idle()
            Thread.sleep(20)
        }
        f.idle()
    }
}
