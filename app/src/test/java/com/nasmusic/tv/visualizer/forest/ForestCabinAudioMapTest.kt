package com.nasmusic.tv.visualizer.forest

import com.nasmusic.tv.visualizer.AudioFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 12 条映射 / 静音锚 / 节拍包络 / 32·64 柱聚合（方案 §4.2 / §4.3 / §4.6）。 */
class ForestCabinAudioMapTest {

    private fun frame(seq: Long): AudioFrame = AudioFrame(64, 128).also { it.seq = seq }

    @Test
    fun `静音锚 12 条增益逐位为 0`() {
        val map = ForestCabinAudioMap()
        val silent = frame(1)
        silent.reset()
        val g = map.accept(silent, 0.016f)
        assertTrue("静音帧必须全部为 0", g.isSilent)
        assertEquals(0f, g.waveAmpDelta, 0f)
        assertEquals(0f, g.flowDelta, 0f)
        assertEquals(0f, g.spectrumGain, 0f)
        assertEquals(0f, g.glintDelta, 0f)
        assertEquals(0f, g.specExpDrop, 0f)
        assertEquals(0f, g.wheelDelta, 0f)
        assertEquals(0f, g.windowLightDelta, 0f)
        assertEquals(0f, g.beatLight, 0f)
        assertEquals(0f, g.smokeDelta, 0f)
        assertEquals(0f, g.smokeRiseDelta, 0f)
        assertEquals(0f, g.pollenDelta, 0f)
        assertEquals(0f, g.treeSwayDelta, 0f)
        assertEquals(0f, g.camPush, 0f)
        assertEquals(0f, g.sunWarmth, 0f)
        assertEquals(0f, g.beatEnv, 0f)
        assertTrue(g.bars.all { it == 0f })
    }

    @Test
    fun `null 帧回到静音锚`() {
        val map = ForestCabinAudioMap()
        val f = frame(1)
        f.bassRaw = 0.9f; f.mid = 0.8f; f.treble = 0.7f; f.pulse = 0.6f; f.energy = 0.5f; f.sectionEnergy = 0.4f
        repeat(5) { map.accept(f.also { it.seq = it.seq + 1 }, 0.05f) }
        val g = map.accept(null, 0.05f)
        assertTrue(g.isSilent)
    }

    @Test
    fun `各条映射的上限逐项成立`() {
        val map = ForestCabinAudioMap()
        var g: ForestCabinAudioGains = ForestCabinAudioGains.silent(64)
        val f = frame(0)
        for (i in 0 until 80) {
            f.seq = i + 1L
            f.bassRaw = 1f; f.mid = 1f; f.treble = 1f; f.pulse = 1f; f.energy = 1f; f.sectionEnergy = 1f
            for (j in 0 until 64) f.spectrum[j] = 1f
            g = map.accept(f, 0.05f)
        }
        assertEquals(ForestCabinAudioMap.MAX_WAVE, g.waveAmpDelta, 1e-3f)
        assertEquals(ForestCabinAudioMap.MAX_FLOW, g.flowDelta, 1e-3f)
        assertEquals(ForestCabinAudioMap.MAX_SPECTRUM, g.spectrumGain, 1e-3f)
        assertEquals(ForestCabinAudioMap.MAX_GLINT, g.glintDelta, 1e-3f)
        assertEquals(ForestCabinAudioMap.MAX_SPEC_DROP, g.specExpDrop, 1e-2f)
        assertEquals(ForestCabinAudioMap.MAX_WHEEL, g.wheelDelta, 1e-3f)
        assertEquals(ForestCabinAudioMap.MAX_WINDOW, g.windowLightDelta, 1e-3f)
        assertEquals(ForestCabinAudioMap.MAX_SMOKE, g.smokeDelta, 1e-3f)
        assertEquals(ForestCabinAudioMap.MAX_SMOKE_RISE, g.smokeRiseDelta, 1e-3f)
        assertEquals(ForestCabinAudioMap.MAX_POLLEN, g.pollenDelta, 1e-3f)
        assertEquals(ForestCabinAudioMap.MAX_TREE_SWAY, g.treeSwayDelta, 1e-3f)
        assertEquals(1f, g.camPush, 0f)
        assertEquals(1f, g.sunWarmth, 0f)
        assertTrue(g.bars.all { it > 0.99f })
    }

    @Test
    fun `beat 包络初值 1 且 045 秒指数衰减`() {
        val map = ForestCabinAudioMap()
        val f = frame(1)
        f.beat = true
        val g1 = map.accept(f, 0.0f)
        assertEquals(1f, g1.beatEnv, 0f)
        assertEquals(ForestCabinAudioMap.MAX_BEAT_LIGHT, g1.beatLight, 0f)
        f.seq = 2; f.beat = false
        // dt 被夹到 MAX_DT=0.05（§8.4 帧时尖峰防护）⇒ 单步衰减 exp(-0.05/0.45)
        val g2 = map.accept(f, 0.45f)
        assertEquals(kotlin.math.exp(-ForestCabinAudioMap.MAX_DT / ForestCabinAudioMap.BEAT_DECAY).toFloat(), g2.beatEnv, 1e-4f)
        assertTrue(g2.beatLight < g1.beatLight)
    }

    @Test
    fun `同 seq 不更新增益`() {
        val map = ForestCabinAudioMap()
        val f = frame(1)
        f.bassRaw = 0.5f
        val a = map.accept(f, 0.05f)
        f.bassRaw = 1f
        val b = map.accept(f, 0.05f)
        assertTrue(a === b)
    }

    @Test
    fun `32 柱是相邻两两平均且覆盖全频段`() {
        val map = ForestCabinAudioMap()
        map.setBarCount(32)
        val f = frame(1)
        for (i in 0 until 64) f.spectrum[i] = if (i >= 32) 1f else 0f
        val g = map.accept(f, 0.05f)
        assertEquals(32, g.bars.size)
        // 后半段（i=16..31）必须 > 0 ⇒ 不是只取前 32 柱
        assertTrue(g.bars.drop(16).all { it > 0.99f })
        assertTrue(g.bars.take(16).all { it == 0f })
    }

    @Test
    fun `64 柱原样读取`() {
        val map = ForestCabinAudioMap()
        val f = frame(1)
        for (i in 0 until 64) f.spectrum[i] = i / 63f
        val g = map.accept(f, 0.05f)
        assertEquals(64, g.bars.size)
        assertEquals(0f, g.bars[0], 0f)
        assertEquals(1f, g.bars[63], 1e-4f)
    }

    @Test
    fun `调制层不出现随机数`() {
        val rel = "src/main/java/com/nasmusic/tv/visualizer/forest/ForestCabinAudioMap.kt"
        var dir = File(System.getProperty("user.dir")).absoluteFile
        var file: File? = null
        repeat(6) {
            val a = File(dir, rel); val b = File(dir, "app/$rel")
            if (a.isFile) file = a else if (b.isFile) file = b
            dir = dir.parentFile ?: return@repeat
        }
        val src = file?.readText() ?: error("找不到 ForestCabinAudioMap.kt")
        val code = src.lines().filterNot { it.trimStart().startsWith("*") || it.trimStart().startsWith("//") }
            .joinToString("\n").substringBefore("//")
        assertFalse("调制层不得出现 Random", Regex("""\bRandom\b""").containsMatchIn(code))
        assertFalse("调制层不得出现 kotlin.random", code.contains("kotlin.random"))
    }
}
