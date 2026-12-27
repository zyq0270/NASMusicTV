package com.nasmusic.tv.backend.local

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import com.nasmusic.tv.backend.network.baidu.BaiduHttpDataSourceFactory
import java.io.IOException
import java.net.URI
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.tan

/**
 * 开播按需响度抽样（体积平衡 L2 / Q4）：K 加权集成 LUFS + 峰值 dBFS。
 *
 * 纯 Kotlin + 平台 MediaExtractor/MediaCodec，无新依赖。阻塞函数：只在
 * ReplayGainController 的 IO 单线程队列（并发 1）里调用。
 *
 * 结构：Android 解码壳（[measure]）只负责取 PCM 与前缀/窗口裁剪，响度数学全在纯 JVM 的
 * [LoudnessCore] 里（任意采样率 K 加权系数 + 400 ms 块 / 100 ms 步进 + 绝对/相对门限）⇒
 * JVM 单测直接驱动纯核心，不需要 Robolectric 解码器。
 */
object LoudnessAnalyzer {
    const val ALGO_VER = 1
    const val SAMPLE_MAX_MS = 30_000L      // 单次分析上限
    const val SKIP_FROM_MS = 60_000L       // 曲长 ≥ 60 s 才跳过前 10%（避开前奏/静音）
    const val BLOCK_MS = 400               // 块长
    const val HOP_MS = 100                 // 步进（75% 重叠）
    const val ABS_GATE_LUFS = -70.0        // 绝对门限
    const val REL_GATE_LU = 10.0           // 相对门限
    const val ANALYZE_TIMEOUT_MS = 8_000L  // 超时上限（部分结果口径；每轮 dequeue 传有限超时）
    const val DEQUEUE_TIMEOUT_US = 10_000L // 所有 dequeueInputBuffer / dequeueOutputBuffer 的有限超时（禁止 -1）

    sealed interface Result {
        /** partial=true：8 s 超时到点、已结算 ≥1 块（部分样本）；analyzedMs = 实际分析到的音频时长（ms）。 */
        data class Measured(
            val lufs: Float,
            val peakDb: Float,
            val partial: Boolean = false,
            val analyzedMs: Long = 0L,
        ) : Result

        /**
         * transient=true：可重试失败 —— 解码实例忙 / 超时且无有效块 / 源读取失败 / 文件不存在·权限
         *   （不写缓存、不写 FAILED，下次开播再试）。
         * transient=false：不可恢复的失败 —— 无音轨 / mime 不支持 / 无解码器 / 全零样本 / 有效块 < 1
         *   （写 FAILED 标记，该曲永久原声）。
         * 分档按抛出位置而非异常类型：createDecoderByType 声明 throws IOException，它的 IOException /
         *   UnsupportedOperationException = 无解码器 ⇒ transient=false。
         * reason：失败点诊断串（异常类名 + message 截断），供 maybeScheduleSampling 打 W 日志。
         */
        data class Failed(val transient: Boolean, val reason: String = "") : Result
    }

    /**
     * source = MediaExtractor 能吃的本地源：裸绝对路径 / file:// / content://
     * now = 单调时钟（默认 SystemClock.uptimeMillis）；单测可注入假时钟。
     */
    fun measure(
        context: Context,
        source: String,
        now: () -> Long = { SystemClock.uptimeMillis() },
    ): Result {
        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        try {
            val ex = try {
                MediaExtractor()
            } catch (e: Exception) {
                return Result.Failed(transient = true, reason = failReason(e))
            }
            extractor = ex

            // ① 打开源：源打不开（不存在 / 权限 / IO）⇒ 可重试，不能永久写 FAILED
            try {
                openSource(ex, context, source)
            } catch (e: Exception) {
                return classifySourceFailure(e)
            }

            // ② 选第一条 audio/ 轨道；无轨 / 选择失败 ⇒ 不可恢复
            var audioTrackIndex = -1
            var pickedFormat: MediaFormat? = null
            try {
                for (i in 0 until ex.trackCount) {
                    val trackFormat = ex.getTrackFormat(i)
                    val mime = if (trackFormat.containsKey(MediaFormat.KEY_MIME)) {
                        trackFormat.getString(MediaFormat.KEY_MIME)
                    } else null
                    if (mime != null && mime.startsWith("audio/")) {
                        audioTrackIndex = i
                        pickedFormat = trackFormat
                        break
                    }
                }
            } catch (e: Exception) {
                return classifySourceFailure(e)
            }
            if (audioTrackIndex < 0 || pickedFormat == null) return Result.Failed(transient = false, reason = "no audio track")
            val format = pickedFormat
            try {
                ex.selectTrack(audioTrackIndex)
            } catch (e: Exception) {
                return Result.Failed(transient = false, reason = failReason(e))
            }

            // ③ 抽样窗口：曲长 ≥ 60 s 跳过前 10%；分析 min(30 s, 剩余)；曲长未知按 0 / 30 s
            val window = sampleWindow(readDurationUs(format))
            var startUs = window.startUs
            val analyzeUs = window.analyzeUs

            val mime = format.getString(MediaFormat.KEY_MIME) ?: return Result.Failed(transient = false, reason = "mime missing")

            // ④ 创建解码器：这一步的 IOException / UnsupportedOperationException = 无解码器 ⇒ 不可恢复
            val decoder = try {
                MediaCodec.createDecoderByType(mime)
            } catch (e: Exception) {
                return classifyCreateDecoderFailure(e)
            }
            codec = decoder
            try {
                decoder.configure(format, null, null, 0)
            } catch (e: UnsupportedOperationException) {
                return Result.Failed(transient = false, reason = failReason(e))
            } catch (e: Exception) {
                return Result.Failed(transient = true, reason = failReason(e))
            }
            try {
                decoder.start()
            } catch (e: Exception) {
                return Result.Failed(transient = true, reason = failReason(e))
            }

            // ⑤ 跳过前 10%：seek 到最近同步点，再丢弃 pts < startUs 的输出帧
            if (startUs > 0L) {
                try {
                    ex.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                } catch (e: Exception) {
                    // HTTP 流（服务器不支持 range / 直链直播流）常抛 IllegalStateException：
                    // 降级为「从头分析」（analyzeUs 口径不受影响——曲长 ≥ 60 s 时 analyzeUs 恒为 30 s），
                    // 而不是把整次测量判失败；本地文件 seek 失败仍按暂态失败处理。
                    if (sourceKind(source) == SourceKind.HTTP_URL) {
                        startUs = 0L
                    } else {
                        return Result.Failed(transient = true, reason = failReason(e))
                    }
                }
            }

            val bufferInfo = MediaCodec.BufferInfo()
            val t0 = now()
            var inputDone = false
            var outputDone = false
            var timedOut = false

            // 输出格式初值取输入格式；收到 INFO_OUTPUT_FORMAT_CHANGED 后以 codec.outputFormat 为准
            var outSampleRate = formatInt(format, MediaFormat.KEY_SAMPLE_RATE, 0)
            var outChannels = formatInt(format, MediaFormat.KEY_CHANNEL_COUNT, 0)
            var pcmFloat = formatInt(format, KEY_PCM_ENCODING, 0) == PCM_ENCODING_FLOAT

            var core: LoudnessCore? = null
            var analyzeLimitSamples = 0L
            var totalFedFrames = 0L

            fun createCoreIfNeeded() {
                if (core == null && outSampleRate > 0 && outChannels > 0) {
                    core = LoudnessCore(outSampleRate, outChannels)
                    analyzeLimitSamples = analyzeUs * outSampleRate / 1_000_000L
                }
            }

            while (!outputDone) {
                // 已喂够分析窗口 ⇒ 正常完成（先于超时判定：窗口已满就是全量结果）
                if (core != null && totalFedFrames >= analyzeLimitSamples) break
                // 每轮循环先查 8 s 超时：先停手，交给下面的部分结果 / 暂态判定
                if (now() - t0 >= ANALYZE_TIMEOUT_MS) {
                    timedOut = true
                    break
                }

                // 输入：所有 dequeue 一律有限超时，禁止 -1
                if (!inputDone) {
                    val inIndex = try {
                        decoder.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
                    } catch (e: Exception) {
                        return Result.Failed(transient = true, reason = failReason(e))
                    }
                    if (inIndex >= 0) {
                        val inputBuffer = decoder.getInputBuffer(inIndex)
                        if (inputBuffer == null) {
                            return Result.Failed(transient = true, reason = "input buffer null")
                        }
                        val sampleSize: Int
                        val samplePtsUs: Long
                        try {
                            sampleSize = ex.readSampleData(inputBuffer, 0)
                            samplePtsUs = if (sampleSize >= 0) ex.sampleTime else 0L
                        } catch (e: Exception) {
                            // 源读取失败 ⇒ 可重试（文件可能稍后恢复可读）
                            return classifySourceFailure(e)
                        }
                        try {
                            if (sampleSize < 0) {
                                decoder.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(inIndex, 0, sampleSize, samplePtsUs, 0)
                                ex.advance()
                            }
                        } catch (e: Exception) {
                            return Result.Failed(transient = true, reason = failReason(e))
                        }
                    }
                }

                // 输出
                val outIndex = try {
                    decoder.dequeueOutputBuffer(bufferInfo, DEQUEUE_TIMEOUT_US)
                } catch (e: Exception) {
                    // IllegalStateException / CodecException = 解码器忙或状态错误 ⇒ 可重试
                    return Result.Failed(transient = true, reason = failReason(e))
                }

                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val outputFormat = try {
                        decoder.outputFormat
                    } catch (e: Exception) {
                        return Result.Failed(transient = true, reason = failReason(e))
                    }
                    outSampleRate = formatInt(outputFormat, MediaFormat.KEY_SAMPLE_RATE, outSampleRate)
                    outChannels = formatInt(outputFormat, MediaFormat.KEY_CHANNEL_COUNT, outChannels)
                    if (outputFormat.containsKey(KEY_PCM_ENCODING)) {
                        pcmFloat = formatInt(outputFormat, KEY_PCM_ENCODING, 0) == PCM_ENCODING_FLOAT
                    }
                    createCoreIfNeeded()
                } else if (outIndex >= 0) {
                    val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    if (bufferInfo.size > 0 && !isConfig) {
                        if (outSampleRate <= 0 || outChannels <= 0) return Result.Failed(transient = false, reason = "output format missing rate/channels")
                        createCoreIfNeeded()
                        val activeCore = core
                        val outBuf = decoder.getOutputBuffer(outIndex)
                        if (activeCore != null && outBuf != null) {
                            val start = bufferInfo.offset
                            val end = bufferInfo.offset + bufferInfo.size
                            val bytesPerSample = if (pcmFloat) 4 else 2
                            val frameBytes = bytesPerSample * outChannels
                            if (start >= 0 && end > start && end <= outBuf.capacity() && frameBytes > 0) {
                                outBuf.position(start)
                                outBuf.limit(end)
                                outBuf.order(ByteOrder.nativeOrder())
                                val frames = bufferInfo.size / frameBytes
                                if (frames > 0) {
                                    // 仅取前两声道（权重统一 1.0）；首帧 pts 以 BufferInfo 为基准逐帧推进
                                    val tmp = FloatArray(frames * outChannels)
                                    var kept = 0
                                    val basePtsUs = bufferInfo.presentationTimeUs
                                    for (f in 0 until frames) {
                                        val ptsUs = basePtsUs + f.toLong() * 1_000_000L / outSampleRate
                                        val keep = ptsUs >= startUs && totalFedFrames + kept < analyzeLimitSamples
                                        for (ch in 0 until outChannels) {
                                            val value = if (pcmFloat) {
                                                outBuf.float
                                            } else {
                                                outBuf.short.toFloat() / 32768f
                                            }
                                            if (keep && ch < 2) tmp[kept * outChannels + ch] = value
                                        }
                                        if (keep) kept++
                                    }
                                    if (kept > 0) {
                                        activeCore.feed(tmp, kept, outChannels)
                                        totalFedFrames += kept
                                    }
                                }
                            }
                        }
                    }
                    decoder.releaseOutputBuffer(outIndex, false)
                    if (isEos) outputDone = true
                }
                // INFO_TRY_AGAIN_LATER / INFO_OUTPUT_BUFFERS_CHANGED：下一轮循环重新检查超时
            }

            if (timedOut) {
                // 已结算 ≥1 有效块 ⇒ 部分结果；一块都没有 ⇒ 可重试失败
                return timeoutResult(core, outSampleRate)
            }
            return completedResult(core, analyzeUs)
        } catch (e: Exception) {
            // 兜底：未分类的异常按可重试处理，避免误写永久 FAILED
            return Result.Failed(transient = true, reason = failReason(e))
        } finally {
            // 任何路径都不得漏释放
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor?.release() }
        }
    }

    /** 源打开：content:// 与 file:// 走 Context+Uri（file:// 也可去 scheme 取绝对路径）；裸路径与 http(s) URL 走 String 重载（后者即网络 URL 重载）。 */
    private fun openSource(extractor: MediaExtractor, context: Context, source: String) {
        when (sourceKind(source)) {
            SourceKind.CONTENT_URI -> extractor.setDataSource(context, Uri.parse(source), null)
            SourceKind.FILE_URI -> {
                val path = fileUriPath(source)
                if (path != null) {
                    extractor.setDataSource(path)
                } else {
                    extractor.setDataSource(context, Uri.parse(source), null)
                }
            }
            SourceKind.HTTP_URL -> openHttpSource(extractor, context, source)
            SourceKind.PATH -> extractor.setDataSource(source)
        }
    }

    /**
     * HTTP 流源打开：必须与播放同一条带请求头注入的 HTTP 栈（百度 dlink 要 User-Agent: pan.baidu.com +
     * Referer，飞牛等后端要 Authorization），不能再用平台 setDataSource(String) 的裸 HTTP 栈。
     * - API 23+：MediaDataSource 适配器包 Media3 DataSource.Factory（BaiduHttpDataSourceFactory.create），
     *   与 ExoPlayer 完全同链路（含请求头注入 + LegacyTlsTrust 补根）。
     * - API 22：MediaDataSource 自 API 23 才有 ⇒ 退回平台 setDataSource(url, headersFor(url))，
     *   请求头一致；TLS 走系统 CA（无补根）。
     */
    private fun openHttpSource(extractor: MediaExtractor, context: Context, source: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val factory = BaiduHttpDataSourceFactory.create(context.applicationContext)
            extractor.setDataSource(Media3HttpMediaDataSource(factory, Uri.parse(source)))
        } else {
            extractor.setDataSource(source, BaiduHttpDataSourceFactory.headersFor(source))
        }
    }
}

/**
 * 源读取类失败的分类：文件不存在 / 权限拒绝 / IO 失败都是可重试的（文件可能稍后恢复可读，
 * 永久 FAILED 会让该曲永远失去音量平衡）。
 */
internal fun classifySourceFailure(error: Throwable): LoudnessAnalyzer.Result.Failed {
    return when (error) {
        is IOException, is SecurityException -> LoudnessAnalyzer.Result.Failed(transient = true, reason = failReason(error))
        // 未识别异常同样按可重试处理：宁可下次再试，也不误写永久 FAILED
        else -> LoudnessAnalyzer.Result.Failed(transient = true, reason = failReason(error))
    }
}

/**
 * createDecoderByType 失败的分类：该 API 声明 throws IOException（无 codec 支持该 mime 时抛），
 * 这里的失败一律是不可恢复的「无解码器」，绝不能按 IOException 归为暂态。
 */
internal fun classifyCreateDecoderFailure(error: Throwable): LoudnessAnalyzer.Result.Failed {
    return when (error) {
        is IOException, is UnsupportedOperationException, is IllegalArgumentException ->
            LoudnessAnalyzer.Result.Failed(transient = false, reason = failReason(error))
        else -> LoudnessAnalyzer.Result.Failed(transient = false, reason = failReason(error))
    }
}

/** 失败点诊断串：异常类名 + message 截断（供 W 日志定位测量失败原因）。 */
internal fun failReason(error: Throwable): String {
    val msg = error.message?.take(120).orEmpty()
    return "${error.javaClass.simpleName}${if (msg.isNotEmpty()) ": $msg" else ""}"
}

internal enum class SourceKind { CONTENT_URI, FILE_URI, HTTP_URL, PATH }

internal fun sourceKind(source: String): SourceKind = when {
    source.startsWith("content://") -> SourceKind.CONTENT_URI
    source.startsWith("file://") -> SourceKind.FILE_URI
    source.startsWith("http://") || source.startsWith("https://") -> SourceKind.HTTP_URL
    else -> SourceKind.PATH
}

/** file:// 源去 scheme 取绝对路径；解析不出返回 null（调用方退回 Context+Uri）。 */
internal fun fileUriPath(source: String): String? {
    if (!source.startsWith("file://")) return null
    return try {
        val path = URI(source).path
        if (path.isNullOrEmpty()) null else path
    } catch (e: Exception) {
        source.removePrefix("file://").takeIf { it.isNotEmpty() }
    }
}

internal data class SampleWindow(val startUs: Long, val analyzeUs: Long)

/** 抽样窗口：曲长 ≥ 60 s ⇒ start = 曲长/10；analyze = min(30 s, 曲长 - start)；曲长未知(≤0) ⇒ 0 / 30 s。 */
internal fun sampleWindow(durationUs: Long): SampleWindow {
    val startUs = if (durationUs >= LoudnessAnalyzer.SKIP_FROM_MS * 1000L) durationUs / 10 else 0L
    val analyzeUs = if (durationUs > 0L) {
        minOf(LoudnessAnalyzer.SAMPLE_MAX_MS * 1000L, durationUs - startUs)
    } else {
        LoudnessAnalyzer.SAMPLE_MAX_MS * 1000L
    }
    return SampleWindow(startUs, analyzeUs)
}

/** 8 s 超时分支：有 ≥1 有效块 ⇒ Measured(partial=true)；否则可重试失败。 */
internal fun timeoutResult(core: LoudnessCore?, outSampleRate: Int): LoudnessAnalyzer.Result {
    if (core == null || outSampleRate <= 0) {
        return LoudnessAnalyzer.Result.Failed(transient = true, reason = "timeout: core=${core != null} rate=$outSampleRate")
    }
    val processedMs = core.fedFrames * 1000L / outSampleRate
    return core.result(partial = true, analyzedMs = processedMs)
        ?: LoudnessAnalyzer.Result.Failed(transient = true, reason = "timeout: no valid blocks")
}

/** 正常完成分支：有效块 ≥1 且非全零 ⇒ Measured(partial=false, analyzedMs=analyzeUs/1000)；否则不可恢复失败。 */
internal fun completedResult(core: LoudnessCore?, analyzeUs: Long): LoudnessAnalyzer.Result {
    val measured = core?.result(partial = false, analyzedMs = analyzeUs / 1000L)
    return measured ?: LoudnessAnalyzer.Result.Failed(transient = false, reason = "completed: no valid blocks or all-zero")
}

private fun readDurationUs(format: MediaFormat): Long {
    if (!format.containsKey(MediaFormat.KEY_DURATION)) return 0L
    val value = runCatching { format.getLong(MediaFormat.KEY_DURATION) }.getOrNull()
        ?: runCatching { format.getInteger(MediaFormat.KEY_DURATION).toLong() }.getOrNull()
        ?: 0L
    return if (value > 0L) value else 0L
}

private fun formatInt(format: MediaFormat, key: String, default: Int): Int {
    if (!format.containsKey(key)) return default
    return runCatching { format.getInteger(key) }.getOrNull()
        ?: runCatching { format.getLong(key).toInt() }.getOrNull()
        ?: default
}

/** KEY_PCM_ENCODING 是 API 24 才有的常量（这里用同名 key 字面量保持 API 22 兼容）；值为 AudioFormat.ENCODING_PCM_FLOAT。 */
private const val KEY_PCM_ENCODING = "pcm-encoding"
private const val PCM_ENCODING_FLOAT = 4

/** 二阶 biquad（Direct Form II Transposed，double 累加）。 */
internal class LoudnessBiquad(
    val b0: Double,
    val b1: Double,
    val b2: Double,
    val a1: Double,
    val a2: Double,
) {
    private var z1: Double = 0.0
    private var z2: Double = 0.0

    fun process(x: Double): Double {
        val y = b0 * x + z1
        val nextZ1 = b1 * x - a1 * y + z2
        val nextZ2 = b2 * x - a2 * y
        z1 = nextZ1
        z2 = nextZ2
        return y
    }
}

internal class KWeightingCoefficients(
    val preFilter: LoudnessBiquad,
    val rlbHighPass: LoudnessBiquad,
)

/**
 * 按 ITU-R BS.1770 模拟原型双线性变换算任意采样率的 K 加权两级系数：
 * ① 预滤（高频架 f0=1681.974450955533 Hz, G=3.999843853973347 dB, Q=0.7071752369554196）
 * ② RLB 高通（f0=38.13547087602444 Hz, Q=0.5003270373238773）
 */
internal fun computeKWeighting(sampleRate: Int): KWeightingCoefficients {
    val fs = sampleRate.toDouble()
    val k1 = tan(PI * 1681.974450955533 / fs)
    val vh = 10.0.pow(3.999843853973347 / 20.0)
    val vb = vh.pow(0.4996667741545416)
    val q1 = 0.7071752369554196
    val a01 = 1.0 + k1 / q1 + k1 * k1
    val preFilter = LoudnessBiquad(
        b0 = (vh + vb * k1 / q1 + k1 * k1) / a01,
        b1 = 2.0 * (k1 * k1 - vh) / a01,
        b2 = (vh - vb * k1 / q1 + k1 * k1) / a01,
        a1 = 2.0 * (k1 * k1 - 1.0) / a01,
        a2 = (1.0 - k1 / q1 + k1 * k1) / a01,
    )

    val k2 = tan(PI * 38.13547087602444 / fs)
    val q2 = 0.5003270373238773
    val a02 = 1.0 + k2 / q2 + k2 * k2
    val rlbHighPass = LoudnessBiquad(
        b0 = 1.0,
        b1 = -2.0,
        b2 = 1.0,
        a1 = 2.0 * (k2 * k2 - 1.0) / a02,
        a2 = (1.0 - k2 / q2 + k2 * k2) / a02,
    )
    return KWeightingCoefficients(preFilter, rlbHighPass)
}

/**
 * 纯 JVM 响度核心（不依赖 Android）：
 * - 最多前两声道（权重均 1.0；多余声道丢弃）
 * - 每 HOP_MS(100 ms) 结算一个 hop 均方；块 = 最近 4 个 hop 均方的算术平均（400 ms / 100 ms 步进）
 * - 块响度 = -0.691 + 10*log10(Σ_ch blockMs[ch])；绝对门 > -70.0
 * - 相对门 = -0.691 + 10*log10(mean_abs Σ_ch blockMs) - 10.0；集成 = -0.691 + 10*log10(mean_fin Σ_ch blockMs)
 * - 峰值按 K 加权前的原始样本取 max|x|（仅前两声道）
 * - 只结算完整 400 ms 块；总样本不足一块 / 全零 / 有效块为 0 ⇒ result() 返回 null
 */
internal class LoudnessCore(val sampleRate: Int, val channelCount: Int) {
    val outChannels: Int = min(2, max(1, channelCount))
    private val hopSamples: Int = max(1, sampleRate * LoudnessAnalyzer.HOP_MS / 1000)
    private val blockHops: Int = max(1, LoudnessAnalyzer.BLOCK_MS / LoudnessAnalyzer.HOP_MS)

    private val preFilters: Array<LoudnessBiquad>
    private val rlbFilters: Array<LoudnessBiquad>
    private val hopAcc = DoubleArray(outChannels)
    private val hopRing = Array(blockHops) { DoubleArray(outChannels) }
    private var hopRingPos = 0
    private var hopRingFilled = 0
    private var hopCount = 0

    /** 已通过绝对门限的块：每项 = 该块 Σ_ch blockMs[ch]。 */
    private val absBlockSums = ArrayList<Double>()
    var fedFrames: Long = 0L
        private set
    var peakAbs: Double = 0.0
        private set

    init {
        require(sampleRate > 0) { "sampleRate must be positive" }
        val coefficients = Array(outChannels) { computeKWeighting(sampleRate) }
        preFilters = Array(outChannels) { coefficients[it].preFilter }
        rlbFilters = Array(outChannels) { coefficients[it].rlbHighPass }
    }

    /** 喂交织样本：frames 帧，每帧 stride 个声道（核心只读每帧前 outChannels 个）。 */
    fun feed(interleaved: FloatArray, frames: Int, stride: Int = channelCount) {
        var base = 0
        for (f in 0 until frames) {
            for (c in 0 until outChannels) {
                val x = interleaved[base + c].toDouble()
                val ax = if (x < 0.0) -x else x
                if (ax > peakAbs) peakAbs = ax
                val y = rlbFilters[c].process(preFilters[c].process(x))
                hopAcc[c] += y * y
            }
            base += stride
            fedFrames++
            hopCount++
            if (hopCount >= hopSamples) settleHop()
        }
    }

    private fun settleHop() {
        val ring = hopRing[hopRingPos]
        for (c in 0 until outChannels) {
            ring[c] = hopAcc[c] / hopSamples
            hopAcc[c] = 0.0
        }
        hopRingPos = (hopRingPos + 1) % blockHops
        hopCount = 0
        if (hopRingFilled < blockHops) hopRingFilled++
        if (hopRingFilled == blockHops) {
            var sumCh = 0.0
            for (c in 0 until outChannels) {
                var mean = 0.0
                for (h in 0 until blockHops) mean += hopRing[h][c]
                mean /= blockHops
                sumCh += mean
            }
            if (sumCh > 0.0) {
                val blockL = -0.691 + 10.0 * log10(sumCh)
                if (blockL > LoudnessAnalyzer.ABS_GATE_LUFS) absBlockSums.add(sumCh)
            }
        }
    }

    /** 有效块数（已过绝对门限）。 */
    val validBlockCount: Int get() = absBlockSums.size

    /**
     * 结算：无有效块或峰值为 0 ⇒ null。
     * partial 与 analyzedMs 由调用方按「超时部分结果 / 正常喂满」填写。
     */
    fun result(
        partial: Boolean = false,
        analyzedMs: Long = fedFrames * 1000L / sampleRate,
    ): LoudnessAnalyzer.Result.Measured? {
        if (absBlockSums.isEmpty() || peakAbs <= 0.0) return null
        var sumAbs = 0.0
        for (v in absBlockSums) sumAbs += v
        val absMean = sumAbs / absBlockSums.size
        val relGate = -0.691 + 10.0 * log10(absMean) - LoudnessAnalyzer.REL_GATE_LU

        var sumFin = 0.0
        var countFin = 0
        for (v in absBlockSums) {
            val blockL = -0.691 + 10.0 * log10(v)
            if (blockL > relGate) {
                sumFin += v
                countFin++
            }
        }
        if (countFin == 0) return null
        val lufs = -0.691 + 10.0 * log10(sumFin / countFin)
        val peakDb = 20.0 * log10(peakAbs)
        return LoudnessAnalyzer.Result.Measured(
            lufs = lufs.toFloat(),
            peakDb = peakDb.toFloat(),
            partial = partial,
            analyzedMs = analyzedMs,
        )
    }
}
