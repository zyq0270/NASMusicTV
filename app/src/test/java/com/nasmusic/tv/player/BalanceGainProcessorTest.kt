package com.nasmusic.tv.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.sin

/**
 * BalanceGainProcessor 的 §12.5.2 单测锚点（纯 JVM，直接 ByteBuffer + AudioProcessor.AudioFormat）。
 *
 * 索引口径（与 §12.5.1 一致）：输出帧 j 对应输入帧 j（被固定延迟 N 帧后才吐出）；
 * 写出的帧序列直接对应输入帧 0, 1, 2, ...（前 N 帧只进不出，EOF 时排空尾部 N 帧）。
 */
// Media3 的 UnstableApi 走 androidx @RequiresOptIn 机制，须用 androidx.annotation.OptIn。
@androidx.annotation.OptIn(UnstableApi::class)
class BalanceGainProcessorTest {

    private companion object {
        const val SR = 48000
        const val N = 240            // round(48000 * LOOKAHEAD_MS / 1000)
        const val RAMP = 960         // RAMP_MS * 48000 / 1000
        const val CEIL = 0.8912509f  // CEILING_LIN = 10^(-1/20)
    }

    private fun fmt16(ch: Int = 1) = AudioProcessor.AudioFormat(SR, ch, C.ENCODING_PCM_16BIT)
    private fun fmtF(ch: Int = 1) = AudioProcessor.AudioFormat(SR, ch, C.ENCODING_PCM_FLOAT)

    private fun sine16(frames: Int, amp: Double, freq: Double = 1000.0): ShortArray =
        ShortArray(frames) { i ->
            round(amp * sin(2.0 * PI * freq * i / SR)).toInt().coerceIn(-32768, 32767).toShort()
        }

    private fun sineF(frames: Int, amp: Float, freq: Double = 1000.0): FloatArray =
        FloatArray(frames) { i -> (amp * sin(2.0 * PI * freq * i / SR)).toFloat() }

    private fun buffer16(samples: ShortArray): ByteBuffer {
        val bb = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder())
        for (s in samples) bb.putShort(s)
        bb.flip()
        return bb
    }

    private fun bufferF(samples: FloatArray): ByteBuffer {
        val bb = ByteBuffer.allocateDirect(samples.size * 4).order(ByteOrder.nativeOrder())
        for (s in samples) bb.putFloat(s)
        bb.flip()
        return bb
    }

    private fun toShortArray(list: ArrayList<Short>): ShortArray {
        val arr = ShortArray(list.size)
        for (i in list.indices) arr[i] = list[i]
        return arr
    }

    /** 分块喂入 16-bit PCM 并取走每块的全部输出。 */
    private fun run16(
        p: BalanceGainProcessor,
        samples: ShortArray,
        channels: Int = 1,
        chunkFrames: Int = 1024,
    ): ShortArray {
        val out = ArrayList<Short>()
        val frames = samples.size / channels
        var f = 0
        while (f < frames) {
            val n = minOf(chunkFrames, frames - f)
            val bb = ByteBuffer.allocateDirect(n * channels * 2).order(ByteOrder.nativeOrder())
            for (i in 0 until n * channels) bb.putShort(samples[f * channels + i])
            bb.flip()
            p.queueInput(bb)
            assertEquals("queueInput must consume the whole buffer", 0, bb.remaining())
            val o = p.getOutput()
            while (o.hasRemaining()) out.add(o.short)
            f += n
        }
        return toShortArray(out)
    }

    /** 分块喂入 float PCM 并取走每块的全部输出。 */
    private fun runF(
        p: BalanceGainProcessor,
        samples: FloatArray,
        channels: Int = 1,
        chunkFrames: Int = 1024,
    ): FloatArray {
        val out = ArrayList<Float>()
        val frames = samples.size / channels
        var f = 0
        while (f < frames) {
            val n = minOf(chunkFrames, frames - f)
            val bb = ByteBuffer.allocateDirect(n * channels * 4).order(ByteOrder.nativeOrder())
            for (i in 0 until n * channels) bb.putFloat(samples[f * channels + i])
            bb.flip()
            p.queueInput(bb)
            assertEquals("queueInput must consume the whole buffer", 0, bb.remaining())
            val o = p.getOutput()
            while (o.hasRemaining()) out.add(o.float)
            f += n
        }
        val arr = FloatArray(out.size)
        for (i in out.indices) arr[i] = out[i]
        return arr
    }

    /** queueEndOfStream 后把剩余输出排空直到 isEnded()。 */
    private fun finish16(p: BalanceGainProcessor): ShortArray {
        p.queueEndOfStream()
        val out = ArrayList<Short>()
        var guard = 0
        while (!p.isEnded()) {
            val o = p.getOutput()
            while (o.hasRemaining()) out.add(o.short)
            if (++guard > 1000) break
        }
        return toShortArray(out)
    }

    private fun finishF(p: BalanceGainProcessor): FloatArray {
        p.queueEndOfStream()
        val out = ArrayList<Float>()
        var guard = 0
        while (!p.isEnded()) {
            val o = p.getOutput()
            while (o.hasRemaining()) out.add(o.float)
            if (++guard > 1000) break
        }
        val arr = FloatArray(out.size)
        for (i in out.indices) arr[i] = out[i]
        return arr
    }

    // ── 键点 1 ──

    @Test
    fun `steady gain doubles 16 bit sine without clipping`() {
        val p = BalanceGainProcessor()
        assertEquals(fmt16(2), p.configure(fmt16(2)))
        p.setLimiterEnabled(true)
        p.setTargetGain(2f)
        val mono = sine16(SR, 10000.0)
        val stereo = ShortArray(SR * 2) { mono[it / 2] }
        val out = run16(p, stereo, channels = 2)
        val outFrames = out.size / 2
        assertTrue("outFrames=$outFrames", outFrames > SR / 2)
        var peak = 0
        for (f in 4800 until outFrames) {  // 0.1 s 后为稳态
            val v = abs(out[f * 2].toInt())
            if (v > peak) peak = v
        }
        assertTrue("steady peak should be 20000 +/- 2, got $peak", peak in 19998..20002)
    }

    // ── 键点 2 ──

    @Test
    fun `limiter caps 0_5 FS sine at plus 12 dB under ceiling with no hard clip`() {
        val p = BalanceGainProcessor()
        p.configure(fmt16(2))
        p.setLimiterEnabled(true)
        p.setTargetGain(4f)
        val mono = sine16(SR / 2, 16384.0)
        val stereo = ShortArray(mono.size * 2) { mono[it / 2] }
        val out = run16(p, stereo, channels = 2)
        assertTrue(out.isNotEmpty())
        var maxAbs = 0
        var hardClip = false
        for (s in out) {
            val v = abs(s.toInt())
            if (v > maxAbs) maxAbs = v
            if (v >= 32767) hardClip = true
        }
        assertTrue("max=$maxAbs exceeds ceiling", maxAbs / 32768f <= CEIL + 1e-4f)
        assertTrue("hard clip plateau detected (max=$maxAbs)", !hardClip)
        assertTrue("limiter should approach ceiling, max=$maxAbs", maxAbs >= (CEIL * 32768f).toInt() - 2)
    }

    // ── 键点 3 ──

    @Test
    fun `flush reentry with full scale input stays under ceiling`() {
        val p = BalanceGainProcessor()
        p.configure(fmt16(2))
        p.setLimiterEnabled(true)
        p.setTargetGain(4f)
        // 先喂 1 s 0.5 FS 让包络进入稳态
        val warmMono = sine16(SR, 16384.0)
        val warm = ShortArray(warmMono.size * 2) { warmMono[it / 2] }
        run16(p, warm, channels = 2)
        p.flush()
        // 紧接着喂满幅（0 dBFS，×4）
        val fullMono = sine16(SR / 2, 32767.0)
        val full = ShortArray(fullMono.size * 2) { fullMono[it / 2] }
        val out = run16(p, full, channels = 2)
        assertEquals((SR / 2 - N) * 2, out.size)
        var maxAbs = 0
        var hardClip = false
        for (s in out) {
            val v = abs(s.toInt())
            if (v > maxAbs) maxAbs = v
            if (v >= 32767) hardClip = true
        }
        assertTrue("max=$maxAbs exceeds ceiling", maxAbs / 32768f <= CEIL + 1e-4f)
        assertTrue("hard clip plateau detected (max=$maxAbs)", !hardClip)
        assertTrue("should still deliver loud audio, max=$maxAbs", maxAbs >= (CEIL * 32768f).toInt() - 4)
    }

    // ── 键点 4 ──

    @Test
    fun `attack ramps smoothly into a single peak and releases monotonically`() {
        val p = BalanceGainProcessor()
        p.configure(fmtF(1))
        p.setLimiterEnabled(true)
        p.setTargetGain(4f)
        val pre = sineF(SR, 0.15f)   // 1 s，×4 = 0.6 < ceiling
        val peakFrame = SR
        val total = SR + 1 + SR
        val input = FloatArray(total)
        System.arraycopy(pre, 0, input, 0, SR)
        input[peakFrame] = 0.5f      // ×4 = 2.0 ⇒ a_min = CEIL / 2
        System.arraycopy(pre, 0, input, SR + 1, SR)
        val out = runF(p, input)
        assertEquals(total - N, out.size)

        val smoothGain = 4f
        val aMin = CEIL / 2.0f
        // 有效包络 = out / (in * smooth)，smooth 在 960 帧后恒为 4
        fun envAt(i: Int): Float = out[i] / (input[i] * smoothGain)

        // ① 任何帧 |out| <= ceiling
        var worst = 0f
        for (v in out) {
            val a = abs(v)
            if (a > worst) worst = a
        }
        assertTrue("worst=$worst > ceiling", worst <= CEIL + 1e-4f)
        assertTrue("peak frame should reach ceiling, worst=$worst", worst >= CEIL - 1e-3f)

        // ② 峰值前 5 ms 内逐帧包络降幅受限，不得单帧跳到 a_min
        assertTrue("input at peak must be nonzero", abs(input[peakFrame]) > 0.01f)
        assertEquals("peak frame envelope must be a_min", aMin, envAt(peakFrame), 1e-3f)
        val step = (1f - aMin) / N
        var prevGain = 1f
        var prevIdx = peakFrame - N
        var checked = 0
        for (i in peakFrame - N + 1..peakFrame) {
            if (abs(input[i]) < 0.01f) continue
            val g = envAt(i)
            if (checked == 0) {
                assertTrue("first ramped frame must stay near 1, got $g", g > 0.99f)
            }
            val drop = prevGain - g
            val allowed = step * (i - prevIdx) + 1e-3f
            assertTrue("drop=$drop > allowed=$allowed at frame $i", drop <= allowed)
            prevGain = g
            prevIdx = i
            checked++
        }
        assertTrue("should have checked several pre-peak frames, got $checked", checked >= 5)

        // ③ 峰后单调回升且不越过 1
        var lastGain = envAt(peakFrame)
        var rose = 0
        for (i in peakFrame + 1 until out.size) {
            if (abs(input[i]) < 0.01f) continue
            val g = envAt(i)
            assertTrue("release must be monotonic at $i: prev=$lastGain g=$g", g >= lastGain - 1e-5f)
            assertTrue("release must not exceed 1 at $i: g=$g", g <= 1f + 1e-4f)
            if (g > lastGain + 1e-5f) rose++
            lastGain = g
        }
        assertTrue("envelope should release upward, rose=$rose", rose > 100)
        assertTrue("should not have fully recovered yet, last=$lastGain", lastGain < 0.99995f)
    }

    // ── 键点 5 ──

    @Test
    fun `OFF mode is bit exact through the fixed delay line`() {
        // 16-bit：0 dBFS 满幅（含 +32767 / -32768 边界）
        val p = BalanceGainProcessor()
        p.configure(fmt16(2))
        p.setLimiterEnabled(false)
        p.setTargetGain(1f)
        val frames = 4800
        val mono = ShortArray(frames) { i ->
            when (i % 4) {
                0 -> 32767.toShort()
                1 -> (-32768).toShort()
                2 -> 12345.toShort()
                else -> (-23456).toShort()
            }
        }
        val stereo = ShortArray(frames * 2) { mono[it / 2] }

        // 热身：前 N 帧只进不出（不是零延迟直通）
        p.queueInput(buffer16(stereo.copyOfRange(0, N * 2)))
        assertFalse("warm-up must not emit output", p.getOutput().hasRemaining())

        val rest = stereo.copyOfRange(N * 2, stereo.size)
        val out = run16(p, rest, channels = 2)
        assertEquals((frames - N) * 2, out.size)
        for (i in out.indices) {
            assertEquals("16-bit mismatch at $i", stereo[i], out[i])
        }
        assertEquals(0f, p.takeLimitDepthDb(), 0f)

        // EOF 排空：总输出帧数 = 输入帧数，尾部同样逐样本相等
        val tail = finish16(p)
        assertEquals(N * 2, tail.size)
        assertEquals(frames * 2, out.size + tail.size)
        for (i in tail.indices) {
            assertEquals("16-bit tail mismatch at $i", stereo[(frames - N) * 2 + i], tail[i])
        }

        // 对照：同输入开限幅 ⇒ 被压到 ceiling
        val ctrl = BalanceGainProcessor()
        ctrl.configure(fmt16(2))
        ctrl.setLimiterEnabled(true)
        ctrl.setTargetGain(1f)
        val ctrlOut = run16(ctrl, stereo, channels = 2)
        var ctrlMax = 0
        for (s in ctrlOut) ctrlMax = maxOf(ctrlMax, abs(s.toInt()))
        assertTrue("ON must stay under ceiling, max=$ctrlMax", ctrlMax / 32768f <= CEIL + 1e-4f)
        assertTrue("ON must actually attenuate, max=$ctrlMax", ctrlMax < 32767)

        // float 满幅（含 ±1.0）
        val pf = BalanceGainProcessor()
        pf.configure(fmtF(2))
        pf.setLimiterEnabled(false)
        pf.setTargetGain(1f)
        val fFrames = 1000
        val fMono = FloatArray(fFrames) { i ->
            when (i % 4) {
                0 -> 1.0f
                1 -> -1.0f
                2 -> 0.3712345f
                else -> -0.777777f
            }
        }
        val fStereo = FloatArray(fFrames * 2) { fMono[it / 2] }
        val fOut = runF(pf, fStereo, channels = 2)
        assertEquals((fFrames - N) * 2, fOut.size)
        for (i in fOut.indices) {
            assertEquals("float mismatch at $i", fStereo[i], fOut[i], 0f)
        }
        assertEquals(0f, pf.takeLimitDepthDb(), 0f)
        val fTail = finishF(pf)
        assertEquals(fFrames * 2, fOut.size + fTail.size)
        for (i in fTail.indices) {
            assertEquals("float tail mismatch at $i", fStereo[(fFrames - N) * 2 + i], fTail[i], 0f)
        }
    }

    // ── 键点 6 ──

    @Test
    fun `ON to OFF decay ramp keeps multiplying smooth then becomes bit exact`() {
        val p = BalanceGainProcessor()
        p.configure(fmtF(1))
        p.setLimiterEnabled(true)
        p.setTargetGain(0.5f)
        val level = 0.25f
        val preFrames = 9600
        val preOut = runF(p, FloatArray(preFrames) { level })
        assertEquals(preFrames - N, preOut.size)
        assertEquals("steady gain must be 0.5", level * 0.5f, preOut[preOut.size - 1], 1e-6f)

        // 切到 OFF + 目标 1.0：20 ms 斜坡从 0.5 回到 1.0
        p.setLimiterEnabled(false)
        p.setTargetGain(1f)
        val postFrames = 4800
        val postOut = runF(p, FloatArray(postFrames) { level })
        assertEquals(postFrames, postOut.size)

        // postOut[t] 对应输出帧 j = (preFrames - N) + t
        val baseFrame = preFrames - N
        val switchJ = preFrames  // 切换发生在输入帧 preFrames（即输出帧 preFrames）

        // 切换前仍为 0.5
        for (t in 0 until (switchJ - baseFrame)) {
            assertEquals("gain before switch", level * 0.5f, postOut[t], 1e-6f)
        }
        // 斜坡段：smooth 单调 0.5 → 1.0，仍乘 smooth（非 bit-exact）
        var prevGain = 0.5f
        var sawMid = false
        for (j in switchJ until switchJ + RAMP) {
            val gain = postOut[j - baseFrame] / level
            assertTrue("ramp monotonic at j=$j gain=$gain prev=$prevGain", gain >= prevGain - 1e-5f)
            assertTrue("ramp overshoot at j=$j gain=$gain", gain <= 1f + 1e-5f)
            assertTrue("ramp step too big at j=$j: ${gain - prevGain}", gain - prevGain <= (0.5f / RAMP) + 1e-4f)
            if (gain > 0.7f && gain < 0.8f) sawMid = true
            prevGain = gain
        }
        assertEquals("ramp must end at 1.0", 1.0f, prevGain, 1e-4f)
        assertTrue("mid-ramp gain must still be applied", sawMid)

        // 斜坡结束后 bit-exact
        for (j in switchJ + RAMP until baseFrame + postFrames) {
            assertEquals("after ramp must be bit exact at j=$j", level, postOut[j - baseFrame], 0f)
        }
    }

    // ── 键点 7 ──

    @Test
    fun `queueEndOfStream drains the remaining lookahead frames`() {
        val p = BalanceGainProcessor()
        p.configure(fmt16(1))
        p.setLimiterEnabled(true)
        p.setTargetGain(4f)
        val k = 4800
        val input = sine16(k, 16384.0)
        val head = run16(p, input)
        assertEquals(k - N, head.size)
        val tail = finish16(p)
        assertEquals("tail must drain all N frames", N, tail.size)
        assertEquals("total output frames must equal input frames", k, head.size + tail.size)
        var tailPeak = 0
        for (s in tail) {
            val v = abs(s.toInt())
            assertTrue("tail exceeds ceiling: $s", v / 32768f <= CEIL + 1e-4f)
            if (v > tailPeak) tailPeak = v
        }
        assertTrue("tail should carry real audio, peak=$tailPeak", tailPeak > 1000)
        assertTrue("isEnded() must be true after drain", p.isEnded())
        assertFalse("getOutput must be empty after isEnded()", p.getOutput().hasRemaining())
    }

    // ── 键点 8 ──

    @Test
    fun `limiter on with unity gain is transparent below ceiling`() {
        val p = BalanceGainProcessor()
        p.configure(fmt16(2))
        p.setLimiterEnabled(true)
        p.setTargetGain(1f)
        val k = 4800
        val mono = sine16(k, 16384.0)
        val stereo = ShortArray(k * 2) { mono[it / 2] }
        val out = run16(p, stereo, channels = 2)
        assertEquals((k - N) * 2, out.size)
        for (i in out.indices) assertEquals(stereo[i], out[i])
        val tail = finish16(p)
        assertEquals(k * 2, out.size + tail.size)
        for (i in tail.indices) assertEquals(stereo[(k - N) * 2 + i], tail[i])
        assertEquals(0f, p.takeLimitDepthDb(), 0f)
    }

    // ── 键点 9 ──

    @Test
    fun `ramp from 1 to 0_25 reaches target monotonically within 960 frames`() {
        val p = BalanceGainProcessor()
        p.configure(fmtF(1))
        p.setLimiterEnabled(false)
        p.setTargetGain(0.25f)
        val frames = 2400
        val level = 0.8f
        val out = runF(p, FloatArray(frames) { level })
        assertEquals(frames - N, out.size)
        var prev = 1f
        for (j in out.indices) {
            val g = out[j] / level
            assertTrue("monotonic down at $j: g=$g prev=$prev", g <= prev + 1e-6f)
            assertTrue("no overshoot at $j: g=$g", g >= 0.25f - 1e-6f && g <= 1f + 1e-6f)
            prev = g
        }
        assertEquals("first frame still at old gain", 1f, out[0] / level, 1e-6f)
        assertEquals("must reach target within 960 frames", 0.25f, out[RAMP - 1] / level, 1e-3f)
        for (j in RAMP until out.size) {
            assertEquals("should hold target at $j", 0.25f, out[j] / level, 1e-3f)
        }
    }

    // ── 键点 10 ──

    @Test
    fun `flush clears state and snaps ramp while preserving settings`() {
        val p = BalanceGainProcessor()
        p.configure(fmt16(1))
        p.setLimiterEnabled(true)
        p.setTargetGain(4f)
        run16(p, sine16(2400, 16384.0))
        assertTrue("limiter should have measured depth", p.takeLimitDepthDb() > 1f)

        // 改目标到 2（否则下一帧才会启动斜坡），flush 后应直接到位 smooth = target
        p.setTargetGain(2f)
        p.flush()
        assertEquals(0f, p.takeLimitDepthDb(), 0f)
        assertTrue("flush must keep configured", p.isActive())

        // 紧接喂静态电平：首帧即按 2 倍输出且无旧数据残留
        val out = run16(p, ShortArray(600) { 1000 })
        assertEquals(600 - N, out.size)
        for (s in out) assertEquals(2000.toShort(), s)
    }

    @Test
    fun `reset clears dsp state but keeps target gain and limiter setting`() {
        // limiterOn 保留：reset + configure 后满幅输入仍被限幅
        val p = BalanceGainProcessor()
        p.configure(fmt16(1))
        p.setLimiterEnabled(true)
        p.setTargetGain(1f)
        run16(p, sine16(2400, 32767.0))
        p.reset()
        assertFalse("reset must deactivate", p.isActive())
        assertEquals(fmt16(1), p.configure(fmt16(1)))
        val out = run16(p, sine16(2400, 32767.0))
        var worst = 0
        for (s in out) worst = maxOf(worst, abs(s.toInt()))
        assertTrue("limiterOn must survive reset, worst=$worst", worst / 32768f <= CEIL + 1e-4f)
        assertTrue("limiter must still measure depth", p.takeLimitDepthDb() > 0.5f)

        // targetGain 保留：reset + configure 后直接按 2 倍输出（无斜坡）
        val q = BalanceGainProcessor()
        q.configure(fmt16(1))
        q.setLimiterEnabled(false)
        q.setTargetGain(2f)
        run16(q, ShortArray(2000) { 1000 })
        q.reset()
        q.configure(fmt16(1))
        val qOut = run16(q, ShortArray(600) { 1000 })
        assertEquals(600 - N, qOut.size)
        for (s in qOut) assertEquals(2000.toShort(), s)
    }

    // ── 键点 11 ──

    @Test
    fun `unsupported encoding is bypassed`() {
        val p = BalanceGainProcessor()
        val fmt = AudioProcessor.AudioFormat(SR, 2, C.ENCODING_PCM_8BIT)
        assertEquals(AudioProcessor.AudioFormat.NOT_SET, p.configure(fmt))
        assertFalse(p.isActive())
        assertFalse(p.getOutput().hasRemaining())
        // 旁路：喂 8-bit 输入也不产生输出
        val bb = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder())
        bb.put(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))
        bb.flip()
        p.queueInput(bb)
        assertFalse(p.getOutput().hasRemaining())
    }

    // ── 键点 12 ──

    @Test
    fun `float PCM gain and limiter follow the same rules`() {
        val p = BalanceGainProcessor()
        p.configure(fmtF(2))
        p.setLimiterEnabled(true)
        p.setTargetGain(2f)
        val k = 4800
        val mono = FloatArray(k) { i -> (0.25 * sin(2.0 * PI * 1000.0 * i / SR)).toFloat() }
        val stereo = FloatArray(k * 2) { mono[it / 2] }
        val out = runF(p, stereo, channels = 2)
        assertEquals((k - N) * 2, out.size)
        var peak = 0f
        for (f in 2400 until k - N) {
            val v = abs(out[f * 2])
            if (v > peak) peak = v
        }
        assertEquals("0.25 FS x2 = 0.5 FS", 0.5f, peak, 2e-3f)

        // 0.5 FS x4 ⇒ 被 ceiling 限制
        val q = BalanceGainProcessor()
        q.configure(fmtF(2))
        q.setLimiterEnabled(true)
        q.setTargetGain(4f)
        val mono2 = FloatArray(k) { i -> (0.5 * sin(2.0 * PI * 1000.0 * i / SR)).toFloat() }
        val stereo2 = FloatArray(k * 2) { mono2[it / 2] }
        val out2 = runF(q, stereo2, channels = 2)
        var worst = 0f
        for (v in out2) {
            val a = abs(v)
            if (a > worst) worst = a
        }
        assertTrue("float out $worst exceeds ceiling", worst <= CEIL + 1e-4f)
        assertTrue("limiter should engage, worst=$worst", worst > 0.85f)
    }

    // ── 键点 13 ──

    @Test
    fun `limit depth reports about 13 dB and clears on take`() {
        val p = BalanceGainProcessor()
        p.configure(fmt16(1))
        p.setLimiterEnabled(true)
        p.setTargetGain(4f)
        val out = run16(p, sine16(SR, 32767.0))
        assertTrue(out.isNotEmpty())
        val db = p.takeLimitDepthDb()
        assertEquals("depth should match estLimitDb(0, +12) ≈ 13 dB", 13.0f, db, 0.5f)
        assertEquals("cleared after one take", 0f, p.takeLimitDepthDb(), 0f)
    }

    @Test
    fun `takeLimitDepthDb is safe while audio thread feeds`() {
        val p = BalanceGainProcessor()
        p.configure(fmt16(2))
        p.setLimiterEnabled(true)
        p.setTargetGain(4f)
        val mono = sine16(2048, 32767.0)
        val chunk = ShortArray(2048 * 2) { mono[it / 2] }
        var err: Throwable? = null
        val feeder = Thread {
            try {
                repeat(100) {
                    p.queueInput(buffer16(chunk))
                    val o = p.getOutput()
                    while (o.hasRemaining()) o.short
                }
            } catch (t: Throwable) {
                err = t
            }
        }
        feeder.start()
        var polls = 0
        while (feeder.isAlive) {
            val db = p.takeLimitDepthDb()
            assertTrue("depth must be finite and non-negative: $db", db.isFinite() && db >= 0f)
            polls++
        }
        feeder.join()
        repeat(5) {
            val db = p.takeLimitDepthDb()
            assertTrue("depth must be finite and non-negative: $db", db.isFinite() && db >= 0f)
            polls++
        }
        assertTrue("should have polled", polls > 0)
        if (err != null) throw AssertionError("feeder thread failed", err)
    }

    // ── 额外：跨 queueInput 的不足一帧残留字节 ──

    @Test
    fun `partial frame bytes are carried across queueInput calls`() {
        val samples = shortArrayOf(100, -200, 300, -400, 500)

        fun run(split: Boolean): ShortArray {
            val p = BalanceGainProcessor()
            p.configure(fmt16(1))
            p.setLimiterEnabled(false)
            p.setTargetGain(1f)
            val raw = ByteArray(samples.size * 2)
            val all = ByteBuffer.wrap(raw).order(ByteOrder.nativeOrder())
            for (s in samples) all.putShort(s)
            if (!split) {
                val bb = ByteBuffer.allocateDirect(raw.size).order(ByteOrder.nativeOrder())
                bb.put(raw)
                bb.flip()
                p.queueInput(bb)
            } else {
                var pos = 0
                for (cut in intArrayOf(3, 2, 4, 1)) {
                    val n = minOf(cut, raw.size - pos)
                    if (n <= 0) break
                    val bb = ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder())
                    bb.put(raw, pos, n)
                    bb.flip()
                    p.queueInput(bb)
                    pos += n
                }
                if (pos < raw.size) {
                    val bb = ByteBuffer.allocateDirect(raw.size - pos).order(ByteOrder.nativeOrder())
                    bb.put(raw, pos, raw.size - pos)
                    bb.flip()
                    p.queueInput(bb)
                }
            }
            return finish16(p)
        }

        val whole = run(false)
        val split = run(true)
        assertEquals(samples.size, whole.size)
        assertArrayEquals(samples, whole)
        assertArrayEquals(whole, split)
    }
}
