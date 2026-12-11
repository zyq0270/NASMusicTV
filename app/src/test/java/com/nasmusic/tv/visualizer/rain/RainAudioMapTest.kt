package com.nasmusic.tv.visualizer.rain

import com.nasmusic.tv.visualizer.AudioFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 门禁 **G-5**（方案 §10.2）：E58 的 M1–M5 映射边界与 **A-0 静音锚**。
 *
 * ## 为什么「静音锚」是这套效果的验收命门
 * 原型本身没有音频（Sound 按钮是浏览器 WebAudio 合成雨声，与 App 播放的音乐冲突，不移植）。
 * `AudioFrame` 只在**参数层**调制 ⇒ 静音时画面必须**逐项回到原型默认基线**：
 * 雨强 0.55、光斑亮度 1.0、无音频闪电、无 sweep 加速、水珠 ×1.0。
 * 任何一项在静音时非基线值，「忠于原型」就不成立（方案 §六）。
 */
class RainAudioMapTest {

    private fun frame(spectrumFill: Float = 0f, section: Float = 0f, treble: Float = 0f) =
        AudioFrame(64, 128).also { f ->
            f.spectrum.fill(spectrumFill)
            f.sectionEnergy = section
            f.treble = treble
            f.bass = 0f
            f.bassRaw = 0f
            f.beat = false
            f.pulse = 0f
        }

    @Test
    fun `A-0 静音锚：五个调制项全部回到原型基线`() {
        val f = frame()
        assertEquals("M1 静音雨强必须是原型滑块默认值", 0.55, RainAudioMap.intensity(f.sectionEnergy), 1e-12)
        assertFalse("M2 静音不得触发音频闪电", RainAudioMap.beatLightning(f.beat, f.bassRaw))
        assertEquals("M3 静音亮度增益必须是 1", 1.0, RainAudioMap.bokehGain(RainAudioMap.bucketMean(f, 0.3)), 1e-12)
        assertEquals("M4 静音不得加速 sweep", 1.0, RainAudioMap.sweepPeriodScale(f.pulse), 1e-12)
        assertEquals("M5 静音水珠率系数必须是 1", 1.0, RainAudioMap.beadRateScale(f.treble), 1e-12)
        assertEquals("静音时全部频谱桶均值必须是 0", 0f, RainAudioMap.bucketMean(f, 0.9), 0f)
    }

    @Test
    fun `M1 段落能量线性映射到雨强并夹紧`() {
        assertEquals(0.55, RainAudioMap.intensity(0f), 1e-6)
        assertEquals(1.0, RainAudioMap.intensity(1f), 1e-6)
        assertEquals(0.775, RainAudioMap.intensity(0.5f), 1e-6)
        // ⛔ 越界不得逃出 [0,1]（否则生成率爆炸 / 变成毛毛雨）
        assertEquals(0.55, RainAudioMap.intensity(-2f), 1e-6)
        assertEquals(1.0, RainAudioMap.intensity(5f), 1e-6)
    }

    @Test
    fun `M2 节拍闪电要求 beat 且 bassRaw 高于门槛`() {
        // 门槛是**严格大于** 0.35（方案 §六 M2 写作 `bassRaw > 0.35`）
        assertFalse("等于门槛不闪", RainAudioMap.beatLightning(true, 0.35f))
        assertTrue(RainAudioMap.beatLightning(true, 0.36f))
        assertTrue(RainAudioMap.beatLightning(true, 1f))
        assertFalse("未命中节拍不闪", RainAudioMap.beatLightning(false, 1f))
        assertFalse("bassRaw 不到门槛不闪", RainAudioMap.beatLightning(true, 0.34f))
    }

    @Test
    fun `M3 光斑亮度增益随频谱桶增长但始终不低于 1`() {
        assertEquals(1.0, RainAudioMap.bokehGain(0f), 1e-9)
        assertEquals(1.25, RainAudioMap.bokehGain(1f), 1e-9)
        assertEquals(1.125, RainAudioMap.bokehGain(0.5f), 1e-9)
        // 增益永远 ≥ 1：0 会让整个画面没有光斑（⛔ 不是「静音就变黑」）
        assertTrue(RainAudioMap.bokehGain(0f) >= 1.0)
        // 输入先夹到 [0,1]（`spectrum` 的取值域），⇒ 增益上限就是 1.25，不是 1.5
        assertEquals(1.25, RainAudioMap.bokehGain(99f), 1e-9)
    }

    @Test
    fun `M4 sweep 周期系数随 pulse 缩短且不越界`() {
        assertEquals(1.0, RainAudioMap.sweepPeriodScale(0f), 1e-9)
        assertEquals(0.65, RainAudioMap.sweepPeriodScale(1f), 1e-9)
        assertEquals(1.0, RainAudioMap.sweepPeriodScale(-1f), 1e-9)
        assertEquals(0.65, RainAudioMap.sweepPeriodScale(2f), 1e-9)
    }

    @Test
    fun `M5 水珠率随 treble 增长`() {
        assertEquals(1.0, RainAudioMap.beadRateScale(0f), 1e-9)
        assertEquals(1.5, RainAudioMap.beadRateScale(1f), 1e-9)
        assertEquals(1.0, RainAudioMap.beadRateScale(-1f), 1e-9)
    }

    @Test
    fun `空间桶把 spectrum 摊到八个横向桶上`() {
        val f = frame()
        // 只点亮第一个桶（bin 0..7）
        for (i in 0..7) f.spectrum[i] = 1f
        val left = RainAudioMap.bucketMean(f, 0.0)
        val right = RainAudioMap.bucketMean(f, 0.99)
        assertEquals(1f, left, 1e-6f)
        assertEquals(0f, right, 1e-6f)
        // 端点夹紧：越界位置等于端点桶，⛔ 不返回 0（否则边缘光斑会在播放/静音间闪）
        assertEquals(right, RainAudioMap.bucketMean(f, 5.0), 1e-6f)
        assertEquals(left, RainAudioMap.bucketMean(f, -1.0), 1e-6f)
    }
}