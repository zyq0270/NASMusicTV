package com.nasmusic.tv.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow

/**
 * 协调者写处理器增益与限幅开关的唯一口子（ReplayGainController 持有 WeakHashMap<ExoPlayer, GainTarget>）。
 */
interface GainTarget {
    fun setTargetGain(linear: Float)

    /** 音量平衡总开关镜像（= balanceEnabled）：OFF ⇒ 限幅器旁路（bit-exact 透传）；ON ⇒ 限幅器按需介入。 */
    fun setLimiterEnabled(enabled: Boolean) {}

    /** 自上次取走以来的最大限幅深度 dB（0 = 未限幅），取走并清零。 */
    fun takeLimitDepthDb(): Float = 0f
}

/**
 * 音量平衡 DSP 核心：PCM 增益 + 20 ms 增益斜坡 + 5 ms 前视峰值限幅器（ceiling = -1 dBFS）。
 *
 * 数据流（每帧按 channelCount 个交错样本处理）：
 *  1. targetGain 变化时启动 20 ms 线性斜坡（严格浮点除法，见 ramp 步）；
 *  2. y = x * smooth，帧峰 p = max |y|；
 *  3. 需求 a = ceiling / p（p > ceiling）否则 1；
 *  4. 快路径 fastPath = (!limiterOn && smooth == 1 && targetGain == 1) ⇒ 逐样本透传，
 *     但仍走固定 N 帧延迟线；限幅介入 limiterActive = limiterOn || smooth > 1 || targetGain > 1
 *     （两者不是补集：ON→OFF 衰减斜坡中 limiterActive 为假但 smooth < 1，仍须乘 smooth）；
 *  5. 延迟线恒在（容量 N+1 帧，前 N 帧只进不出）；
 *  6. 限幅时 g[j] = min(a[j], min over k=j+1..j+N of a[k] + (k-j)/N * (1 - a[k]))；
 *  7. 包络：g < env 则 env = g（沿前视斜坡下降，每帧 ≤ 1/N），否则一阶指数释放；
 *  8. 输出 out = y_j * env（16-bit 用 round 写回，float 直接写）；
 *  9. queueEndOfStream 排空剩余 N 帧（缺失的未来 a 按 1 处理），输出总帧数 = 输入总帧数。
 *
 * 线程模型：targetGain / limiterOn 由主线程 @Volatile 写入；queueInput / getOutput / flush / reset
 * 只在音频线程调用；minEnv 经 depthLock 与 takeLimitDepthDb 共享。
 */
// UnstableApi 属 androidx @RequiresOptIn 机制，须用 androidx.annotation.OptIn。
@androidx.annotation.OptIn(UnstableApi::class)
class BalanceGainProcessor : AudioProcessor, GainTarget {

    companion object {
        const val TAG = "BalanceGain"
        const val RAMP_MS = 20          // 增益斜坡时长
        const val LOOKAHEAD_MS = 5.0    // 前视（≈ N 帧）
        const val RELEASE_MS = 120.0    // 限幅释放时间常数

        val CEILING_LIN: Float = 10.0.pow(-1.0 / 20.0).toFloat()   // ≈ 0.8912509（-1 dBFS）

        private val EMPTY_BUFFER: ByteBuffer =
            ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    }

    @Volatile
    private var targetGain = 1f          // 协调者写（主线程）；音频线程只读

    @Volatile
    private var limiterOn = false        // 协调者写 = balanceEnabled（默认 false：OFF 透明）

    override fun setTargetGain(linear: Float) {
        targetGain = linear.coerceIn(0f, 16f)
    }

    override fun setLimiterEnabled(enabled: Boolean) {
        limiterOn = enabled
    }

    private var configured = false
    private var ended = false
    private var outputFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET

    private var encoding = C.ENCODING_PCM_16BIT
    private var channelCount = 2
    private var sampleRate = 44100
    private var bytesPerSample = 2
    private var frameSize = 4

    // 前视帧数 N（48 kHz = 240 / 44.1 kHz = 220），环容量 N+1
    private var lookahead = 0
    private var ringCap = 1
    private var invN = 0f
    private var rampFrames = 1
    private var releaseCoef = 0f

    // 全部在 configure() 按 sampleRate 分配，运行期零分配
    private var delayRing = FloatArray(0)      // 容量 (N+1) 帧 × channelCount
    private var aRing = FloatArray(0)          // 最近 N+1 个需求 a
    private var flagActive = BooleanArray(0)   // 每帧：限幅是否介入

    // 帧计数（Long 防长会话溢出）
    private var inputFrames = 0L
    private var outputFrames = 0L

    // 斜坡 + 包络状态
    private var env = 1f
    private var smooth = 1f
    private var lastTarget = 1f
    private var rampFrom = 1f
    private var rampLeft = 0

    // 输入不足一帧时的残留字节（跨 queueInput 调用）
    private var carry = ByteArray(0)
    private var carryBuf: ByteBuffer = EMPTY_BUFFER
    private var carryLen = 0

    // 输出缓冲：outBuf 写模式累积；getOutput 交出的缓冲在下次 getOutput 时回收
    private var outBuf: ByteBuffer = EMPTY_BUFFER
    private var lastReturned: ByteBuffer? = null

    // 限幅深度：音频线程每帧写 minEnv、主线程 takeLimitDepthDb() 读并清零 ⇒ 同一把锁
    private val depthLock = Any()
    private var minEnv = 1f

    override fun takeLimitDepthDb(): Float = synchronized(depthLock) {
        val db = if (minEnv < 1f) (-20.0 * log10(minEnv.toDouble())).toFloat() else 0f
        minEnv = 1f
        db
    }

    // ── AudioProcessor 接口 ──

    override fun configure(input: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = input.encoding
        if (enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) {
            configured = false
            ended = false
            outputFormat = AudioProcessor.AudioFormat.NOT_SET
            resetDspState()
            return AudioProcessor.AudioFormat.NOT_SET
        }
        encoding = enc
        sampleRate = input.sampleRate
        channelCount = input.channelCount.coerceAtLeast(1)
        bytesPerSample = if (enc == C.ENCODING_PCM_16BIT) 2 else 4
        frameSize = bytesPerSample * channelCount
        // ⚠️ kotlin.math.round 与 IEEE 一致（半到偶）：44100 * 5 / 1000 = 220.5 ⇒ 220（与 §12.5 口径一致）
        lookahead = kotlin.math.round(sampleRate * LOOKAHEAD_MS / 1000.0).toInt().coerceAtLeast(0)
        ringCap = lookahead + 1
        invN = if (lookahead > 0) 1f / lookahead.toFloat() else 0f
        rampFrames = (RAMP_MS * sampleRate / 1000).coerceAtLeast(1)
        releaseCoef = (1.0 - exp(-1.0 / (RELEASE_MS * sampleRate / 1000.0))).toFloat()

        delayRing = FloatArray(ringCap * channelCount)
        aRing = FloatArray(ringCap)
        flagActive = BooleanArray(ringCap)
        carry = ByteArray(frameSize)
        carryBuf = ByteBuffer.wrap(carry).order(ByteOrder.nativeOrder())

        resetDspState()
        configured = true
        outputFormat = input
        return input
    }

    override fun isActive(): Boolean = configured

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!configured || frameSize <= 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }
        val fs = frameSize
        var k = inputFrames

        // ① 先补上一轮残留的不完整帧
        if (carryLen > 0) {
            while (carryLen < fs && inputBuffer.hasRemaining()) {
                carry[carryLen++] = inputBuffer.get()
            }
            if (carryLen == fs) {
                carryBuf.clear()
                processFrame(carryBuf, k)
                k += 1
                carryLen = 0
            }
        }

        // ② 整帧直接处理
        val wholeFrames = inputBuffer.remaining() / fs
        if (wholeFrames > 0) ensureOutCapacity(wholeFrames * fs)
        var n = 0
        while (n < wholeFrames) {
            processFrame(inputBuffer, k)
            k += 1
            n += 1
        }

        // ③ 尾部不足一帧的字节留到下次
        if (inputBuffer.hasRemaining()) {
            if (carry.size != fs) {
                carry = ByteArray(fs)
                carryBuf = ByteBuffer.wrap(carry).order(ByteOrder.nativeOrder())
                carryLen = 0
            }
            while (inputBuffer.hasRemaining()) {
                carry[carryLen++] = inputBuffer.get()
            }
        }
    }

    override fun queueEndOfStream() {
        if (!configured) {
            ended = true
            return
        }
        // 排空延迟线内剩余帧（缺失的未来 a 视为 1），不丢尾
        while (outputFrames < inputFrames) {
            emitFrame(outputFrames)
        }
        ended = true
    }

    override fun getOutput(): ByteBuffer {
        if (outBuf.position() == 0) {
            // 无新输出；上一次交出的缓冲按 Media3 契约已被消费，可回收复用
            val prev = lastReturned
            if (prev != null) {
                prev.clear()
                outBuf = prev
                lastReturned = null
            }
            return EMPTY_BUFFER
        }
        outBuf.flip()
        val ret = outBuf
        val recycled = lastReturned
        lastReturned = ret
        if (recycled != null) {
            recycled.clear()
            outBuf = recycled
        } else {
            outBuf = EMPTY_BUFFER
        }
        return ret
    }

    override fun isEnded(): Boolean =
        ended && outputFrames >= inputFrames && outBuf.position() == 0

    override fun flush() {
        // seek / 切歌语义：清环、包络回 1、斜坡直接到位 smooth = targetGain、深度归零；
        // 保留 targetGain 与 limiterOn、保留 configured。
        ended = false
        resetDspState()
    }

    override fun reset() {
        // 同 SpectralMaskProcessor.reset 的口径：清 DSP / 配置状态，保留 targetGain 与 limiterOn。
        configured = false
        ended = false
        outputFormat = AudioProcessor.AudioFormat.NOT_SET
        resetDspState()
    }

    // ── 内部实现 ──

    private fun resetDspState() {
        inputFrames = 0L
        outputFrames = 0L
        env = 1f
        smooth = targetGain
        lastTarget = smooth
        rampFrom = smooth
        rampLeft = 0
        delayRing.fill(0f)
        aRing.fill(0f)
        flagActive.fill(false)
        carryLen = 0
        outBuf = EMPTY_BUFFER
        lastReturned = null
        synchronized(depthLock) { minEnv = 1f }
    }

    private fun ensureOutCapacity(extra: Int) {
        val need = outBuf.position() + extra
        if (outBuf.capacity() >= need) return
        val cap = maxOf(need, if (outBuf.capacity() == 0) 4096 else outBuf.capacity() * 2)
        val nb = ByteBuffer.allocateDirect(cap).order(ByteOrder.nativeOrder())
        if (outBuf.capacity() > 0) {
            outBuf.flip()
            nb.put(outBuf)
        }
        outBuf = nb
    }

    private fun readSample(buf: ByteBuffer): Float =
        if (encoding == C.ENCODING_PCM_16BIT) buf.short.toFloat() / 32768f else buf.float

    private fun writeSample(buf: ByteBuffer, v: Float) {
        if (encoding == C.ENCODING_PCM_16BIT) {
            val q = kotlin.math.round(v * 32768f).toInt().coerceIn(-32768, 32767)
            buf.putShort(q.toShort())
        } else {
            buf.putFloat(v)
        }
    }

    /** 处理一个输入帧（k = 输入帧序号）：斜坡 → 乘增益 → 需求 a → 入环 → （k ≥ N 时）吐输出帧 j = k − N。 */
    private fun processFrame(src: ByteBuffer, k: Long) {
        val ch = channelCount
        val slot = (k % ringCap).toInt()
        val base = slot * ch
        val tg = targetGain
        val limOn = limiterOn

        // ① 斜坡：rampFrames 帧内完成（第 0 帧仍是旧增益 rampFrom，第 rampFrames-1 帧精确 = tg），
        // 每帧步长 = (tg - rampFrom)/(rampFrames - 1)，单调、无末帧 2 倍跳变（v1.17 单测锚点）。
        if (tg != lastTarget) {
            rampFrom = smooth
            rampLeft = 0
            lastTarget = tg
        }
        if (rampFrames <= 1) {
            smooth = tg
            rampLeft = rampFrames
        } else if (rampLeft < rampFrames) {
            val den = (rampFrames - 1).coerceAtLeast(1)
            smooth = when {
                rampLeft == 0 -> rampFrom
                rampLeft >= den -> tg
                // ⛔ 必须是浮点除法（Int / Int 会从第 2 帧直接跳到 target）
                else -> rampFrom + (tg - rampFrom) * (rampLeft.toFloat() / den.toFloat())
            }
            rampLeft += 1
        } else {
            smooth = tg
        }

        val fastPath = !limOn && smooth == 1f && tg == 1f
        val limiterActive = limOn || smooth > 1f || tg > 1f

        // ② 乘增益 + ③ 帧峰
        var p = 0f
        for (c in 0 until ch) {
            val x = readSample(src)
            val y = if (fastPath) x else x * smooth
            delayRing[base + c] = y
            val ay = if (y < 0f) -y else y
            if (ay > p) p = ay
        }

        // ③ 需求（非介入帧记 1，避免影响将来窗口里的介入帧）
        val a: Float = if (limiterActive) {
            if (p > CEILING_LIN) CEILING_LIN / p else 1f
        } else {
            1f
        }
        aRing[slot] = a
        flagActive[slot] = limiterActive
        inputFrames = k + 1

        // ⑤ 热身：前 N 帧只进不出
        val n = lookahead.toLong()
        if (k >= n) emitFrame(k - n)
    }

    /** 吐出一个输出帧 j（对应输入帧 j 的延迟输出）。 */
    private fun emitFrame(j: Long) {
        val ch = channelCount
        val slot = (j % ringCap).toInt()
        val base = slot * ch
        if (!flagActive[slot]) {
            // 快路径 / 非介入斜坡：不乘包络（y_j 已含 smooth），env 保持 1，不触碰 minEnv
            env = 1f
            ensureOutCapacity(frameSize)
            for (c in 0 until ch) {
                writeSample(outBuf, delayRing[base + c])
            }
        } else {
            // ⑥ 前视线性斜坡目标 g[j]
            var g = aRing[slot]
            if (lookahead > 0) {
                val total = inputFrames
                var ridx = slot + 1
                if (ridx >= ringCap) ridx = 0
                var m = 1
                while (m <= lookahead) {
                    val idx = j + m
                    // EOF 排空时缺失的未来 a 视为 1
                    val ak = if (idx < total) aRing[ridx] else 1f
                    val cand = ak + (m.toFloat() * invN) * (1f - ak)
                    if (cand < g) g = cand
                    ridx += 1
                    if (ridx >= ringCap) ridx = 0
                    m += 1
                }
            }
            // ⑦ 包络：攻击沿前视斜坡下降，释放一阶指数
            if (g < env) {
                env = g
            } else {
                env = env + (g - env) * releaseCoef
            }
            synchronized(depthLock) {
                if (env < minEnv) minEnv = env
            }
            // ⑧ 输出
            val e = env
            ensureOutCapacity(frameSize)
            for (c in 0 until ch) {
                writeSample(outBuf, delayRing[base + c] * e)
            }
        }
        outputFrames = j + 1
    }
}
