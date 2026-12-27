package com.nasmusic.tv.backend.local

import com.nasmusic.tv.backend.network.baidu.BaiduHttpDataSourceFactory
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.math.pow
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LoudnessAnalyzer 门禁（§12.4.5 锚点）：
 * - K 加权系数（48 kHz 对齐 BS.1770 标准值）
 * - 纯 PCM 核心的响度 / 峰值 / 门限锚点（48 kHz、44.1 kHz、单声道、-33 dBFS、信号 + 静音、全零、300 ms）
 * - 部分结果（超时分支）与正常完成分支的返回口径
 * - 失败分档：源读取失败 ⇒ transient=true；createDecoderByType 失败（含 IOException）⇒ transient=false
 * - 源码扫描：dequeue 一律有限超时 DEQUEUE_TIMEOUT_US，禁止 -1
 *
 * 说明：MediaExtractor / MediaCodec 在 JVM 单测里没有可用实现，所以只测纯核心 + 分类辅助函数 +
 * 源码扫描，不伪造解码器行为。
 */
class LoudnessAnalyzerTest {

    // ────────────────────────── 常量口径 ──────────────────────────

    @Test
    fun `public constants match the module contract`() {
        assertEquals(1, LoudnessAnalyzer.ALGO_VER)
        assertEquals(30_000L, LoudnessAnalyzer.SAMPLE_MAX_MS)
        assertEquals(60_000L, LoudnessAnalyzer.SKIP_FROM_MS)
        assertEquals(400, LoudnessAnalyzer.BLOCK_MS)
        assertEquals(100, LoudnessAnalyzer.HOP_MS)
        assertEquals(-70.0, LoudnessAnalyzer.ABS_GATE_LUFS, 1e-12)
        assertEquals(10.0, LoudnessAnalyzer.REL_GATE_LU, 1e-12)
        assertEquals(8_000L, LoudnessAnalyzer.ANALYZE_TIMEOUT_MS)
        assertEquals(10_000L, LoudnessAnalyzer.DEQUEUE_TIMEOUT_US)
    }

    // ────────────────────────── K 加权系数 ──────────────────────────

    @Test
    fun `48 kHz K-weighting coefficients match standard BS dot 1770 values`() {
        val c = computeKWeighting(48_000)
        val pre = c.preFilter
        assertEquals(1.53512485958697, pre.b0, 1e-9)
        assertEquals(-2.69169618940638, pre.b1, 1e-9)
        assertEquals(1.19839281085285, pre.b2, 1e-9)
        assertEquals(-1.69065929318241, pre.a1, 1e-9)
        assertEquals(0.73248077421585, pre.a2, 1e-9)

        val rlb = c.rlbHighPass
        assertEquals(1.0, rlb.b0, 1e-9)
        assertEquals(-2.0, rlb.b1, 1e-9)
        assertEquals(1.0, rlb.b2, 1e-9)
        assertEquals(-1.99004745483398, rlb.a1, 1e-9)
        assertEquals(0.99007225036621, rlb.a2, 1e-9)
    }

    @Test
    fun `44 point 1 kHz K-weighting differs from 48 kHz and stays stable`() {
        val c48 = computeKWeighting(48_000)
        val c441 = computeKWeighting(44_100)
        assertTrue("系数应按采样率重算", kotlin.math.abs(c48.preFilter.b0 - c441.preFilter.b0) > 1e-4)
        // 44.1k 也要落在合理范围（防止误用 48k 常量）
        assertTrue(c441.preFilter.b0 in 1.4..1.6)
        assertTrue(c441.rlbHighPass.a1 in -2.0..-1.98)
    }

    // ────────────────────────── 纯核心锚点 ──────────────────────────

    @Test
    fun `stereo 48 kHz 1 kHz sine at -23 dBFS for 10 s measures -23 LUFS`() {
        val amp = ampDb(-23.0)
        assertEquals(0.0707946, amp, 1e-6) // 10^(-23/20)
        val core = runSine(48_000, 2, amp, 48_000L * 10)
        val r = core.result(partial = false, analyzedMs = 30_000L)
        assertNotNull("10 s 信号必须有结果", r)
        val m = r!!
        assertEquals(-23.0f, m.lufs, 0.1f)
        assertEquals(-23.0f, m.peakDb, 0.05f)
        assertFalse(m.partial)
        assertEquals(30_000L, m.analyzedMs)
    }

    @Test
    fun `stereo 44 point 1 kHz 1 kHz sine at -23 dBFS for 10 s measures -23 LUFS`() {
        val core = runSine(44_100, 2, ampDb(-23.0), 44_100L * 10)
        val r = core.result()
        assertNotNull(r)
        val m = r!!
        assertEquals(-23.0f, m.lufs, 0.15f)
        assertEquals(-23.0f, m.peakDb, 0.1f)
    }

    @Test
    fun `stereo 48 kHz 1 kHz sine at -33 dBFS measures -33 LUFS`() {
        val core = runSine(48_000, 2, ampDb(-33.0), 48_000L * 10)
        val r = core.result()
        assertNotNull(r)
        val m = r!!
        assertEquals(-33.0f, m.lufs, 0.1f)
        assertEquals(-33.0f, m.peakDb, 0.05f)
    }

    @Test
    fun `mono 48 kHz 1 kHz sine at -23 dBFS measures -26 LUFS`() {
        val core = runSine(48_000, 1, ampDb(-23.0), 48_000L * 10)
        val r = core.result()
        assertNotNull(r)
        val m = r!!
        assertEquals(-26.0f, m.lufs, 0.1f)
        assertEquals(-23.0f, m.peakDb, 0.05f)
    }

    @Test
    fun `5 s signal followed by 20 s digital silence still measures -23 LUFS`() {
        val core = runSine(
            48_000, 2, ampDb(-23.0), 48_000L * 5,
            extraSilenceFrames = 48_000L * 20,
        )
        val r = core.result()
        assertNotNull("绝对门必须把 20 s 静音块滤掉", r)
        val m = r!!
        assertEquals(-23.0f, m.lufs, 0.2f)
        assertEquals(-23.0f, m.peakDb, 0.05f)
    }

    @Test
    fun `all-zero samples and only 300 ms of signal yield no measurement`() {
        // 全零：峰值 0 且块全被绝对门滤掉
        val zero = LoudnessCore(48_000, 2)
        feedSilence(zero, 2, 48_000L * 5)
        assertNull(zero.result())
        assertEquals(
            LoudnessAnalyzer.Result.Failed(transient = false, reason = "completed: no valid blocks or all-zero"),
            completedResult(zero, 30_000_000L),
        )

        // 只有 300 ms：不足一个完整 400 ms 块
        val tooShort = runSine(48_000, 2, ampDb(-23.0), 48_000L * 300 / 1000)
        assertEquals(0, tooShort.validBlockCount)
        assertNull(tooShort.result())
        assertEquals(
            LoudnessAnalyzer.Result.Failed(transient = false, reason = "completed: no valid blocks or all-zero"),
            completedResult(tooShort, 30_000_000L),
        )
    }

    @Test
    fun `only the first two channels are weighted and counted for peak`() {
        val core = LoudnessCore(48_000, 4)
        val amp = ampDb(-23.0)
        val total = 48_000 * 10
        val chunk = 1024
        var produced = 0
        while (produced < total) {
            val m = minOf(chunk, total - produced)
            val buf = FloatArray(m * 4)
            for (k in 0 until m) {
                val idx = produced + k
                val v = (amp * sin(TWO_PI * 1000.0 * idx.toDouble() / 48_000)).toFloat()
                buf[k * 4] = v
                buf[k * 4 + 1] = v
                buf[k * 4 + 2] = 0.9f // 后两声道大信号，必须被忽略
                buf[k * 4 + 3] = -0.9f
            }
            core.feed(buf, m, 4)
            produced += m
        }
        val r = core.result()
        assertNotNull(r)
        val m = r!!
        assertEquals(-23.0f, m.lufs, 0.1f)
        // 峰值同样只取前两声道（不是 20*log10(0.9) ≈ -0.92 dBFS）
        assertEquals(-23.0f, m.peakDb, 0.05f)
    }

    // ────────────────────────── 部分结果与完成口径 ──────────────────────────

    @Test
    fun `timeout after 2 s of signal returns partial result close to the full measurement`() {
        val amp = ampDb(-23.0)
        val fullCore = runSine(48_000, 2, amp, 48_000L * 10)
        val fullResult = completedResult(fullCore, 30_000_000L)
        assertTrue("正常喂满必须返回 Measured: $fullResult", fullResult is LoudnessAnalyzer.Result.Measured)
        val full = fullResult as LoudnessAnalyzer.Result.Measured
        assertFalse(full.partial)
        assertEquals(30_000L, full.analyzedMs)

        // 只喂 2 s 信号后模拟 8 s 超时分支：走 measure() 同一个 timeoutResult 帮助函数
        val partialCore = runSine(48_000, 2, amp, 48_000L * 2)
        val timedOut = timeoutResult(partialCore, 48_000)
        assertTrue("超时但已结算有效块必须给部分结果: $timedOut", timedOut is LoudnessAnalyzer.Result.Measured)
        val partial = timedOut as LoudnessAnalyzer.Result.Measured
        assertTrue(partial.partial)
        assertEquals(2_000L, partial.analyzedMs)
        assertEquals("部分结果必须接近全量结果（≤0.3 LUFS）", full.lufs, partial.lufs, 0.3f)
        assertEquals(full.peakDb, partial.peakDb, 0.05f)
    }

    @Test
    fun `timeout with no settled valid block is a transient failure`() {
        assertEquals(
            LoudnessAnalyzer.Result.Failed(
                transient = true,
                reason = "timeout: core=false rate=48000",
            ),
            timeoutResult(null, 48_000),
        )
        val empty = LoudnessCore(48_000, 2)
        assertEquals(
            LoudnessAnalyzer.Result.Failed(
                transient = true,
                reason = "timeout: no valid blocks",
            ),
            timeoutResult(empty, 48_000),
        )
        // 300 ms 不足一块 ⇒ 超时时没有任何有效块
        val tooShort = runSine(48_000, 2, ampDb(-23.0), 48_000L * 300 / 1000)
        assertEquals(
            LoudnessAnalyzer.Result.Failed(
                transient = true,
                reason = "timeout: no valid blocks",
            ),
            timeoutResult(tooShort, 48_000),
        )
        assertEquals(
            LoudnessAnalyzer.Result.Failed(
                transient = true,
                reason = "timeout: core=true rate=0",
            ),
            timeoutResult(empty, 0),
        )
    }

    @Test
    fun `completed analysis without valid blocks is a non-transient failure`() {
        assertEquals(
            LoudnessAnalyzer.Result.Failed(
                transient = false,
                reason = "completed: no valid blocks or all-zero",
            ),
            completedResult(null, 30_000_000L),
        )
        val empty = LoudnessCore(48_000, 2)
        assertEquals(
            LoudnessAnalyzer.Result.Failed(
                transient = false,
                reason = "completed: no valid blocks or all-zero",
            ),
            completedResult(empty, 30_000_000L),
        )
    }

    // ────────────────────────── 失败分档（按抛出位置） ──────────────────────────

    @Test
    fun `source read failures are transient while decoder creation failures are permanent`() {
        // ① 源打不开 / 读取失败 / 权限拒绝 ⇒ 可重试（不写 FAILED 标记）
        val sourceFailures: List<Throwable> = listOf(
            FileNotFoundException("/storage/emulated/0/Music/gone.flac"),
            IOException("read failed"),
            SecurityException("permission denied"),
            IllegalStateException("extractor state"),
        )
        for (e in sourceFailures) {
            val r = classifySourceFailure(e)
            assertTrue(
                "源读取类失败 ${e.javaClass.simpleName} 必须 transient=true（否则误写永久 FAILED）",
                r.transient,
            )
        }

        // ② 无解码器：createDecoderByType 声明 throws IOException，但它是永久失败
        val decoderFailures: List<Throwable> = listOf(
            IOException("no decoder available for mime"),
            UnsupportedOperationException("no codec"),
            IllegalArgumentException("bad mime"),
        )
        for (e in decoderFailures) {
            val r = classifyCreateDecoderFailure(e)
            assertFalse(
                "createDecoderByType 失败 ${e.javaClass.simpleName} 必须 transient=false",
                r.transient,
            )
        }

        // 负向自证：同一 IOException 在两个位置必须得到相反分档
        assertTrue(classifySourceFailure(IOException("source")).transient)
        assertFalse(classifyCreateDecoderFailure(IOException("codec")).transient)
    }

    // ────────────────────────── 抽样窗口 ──────────────────────────

    @Test
    fun `sample window skips first 10 percent only for songs of at least 60 s`() {
        assertEquals(SampleWindow(0L, 30_000_000L), sampleWindow(0L))        // 曲长未知
        assertEquals(SampleWindow(0L, 30_000_000L), sampleWindow(-1L))       // 异常负值按未知
        assertEquals(SampleWindow(0L, 10_000_000L), sampleWindow(10_000_000L))
        assertEquals(SampleWindow(0L, 30_000_000L), sampleWindow(45_000_000L))
        assertEquals(SampleWindow(0L, 30_000_000L), sampleWindow(59_999_999L)) // 差 1 us 仍不跳
        assertEquals(SampleWindow(6_000_000L, 30_000_000L), sampleWindow(60_000_000L))
        assertEquals(SampleWindow(6_500_000L, 30_000_000L), sampleWindow(65_000_000L))
        assertEquals(SampleWindow(12_000_000L, 30_000_000L), sampleWindow(120_000_000L))
    }

    // ────────────────────────── 源 scheme 路由 ──────────────────────────

    @Test
    fun `source scheme routing handles content uri file uri http and bare paths`() {
        assertEquals(SourceKind.CONTENT_URI, sourceKind("content://media/external/audio/media/1"))
        assertEquals(SourceKind.FILE_URI, sourceKind("file:///storage/emulated/0/Music/a.flac"))
        assertEquals(SourceKind.HTTP_URL, sourceKind("http://nas/audio/1.mp3"))
        assertEquals(SourceKind.HTTP_URL, sourceKind("https://cdn.example.com/x.flac?token=1"))
        assertEquals(SourceKind.PATH, sourceKind("/storage/emulated/0/Music/a.flac"))

        assertEquals("/storage/emulated/0/Music/a.flac", fileUriPath("file:///storage/emulated/0/Music/a.flac"))
        assertEquals("/storage/emulated/0/Music/a b.flac", fileUriPath("file:///storage/emulated/0/Music/a%20b.flac"))
        assertNull(fileUriPath("content://media/external/audio/media/1"))
        assertNull(fileUriPath("/storage/emulated/0/Music/a.flac"))
    }

    // ────────────────────────── HTTP 请求头与播放同链路 ──────────────────────────

    @Test
    fun `http sampling uses injected headers and the playback data source chain`() {
        val baidu = BaiduHttpDataSourceFactory.headersFor("https://d.pcs.baidu.com/file/abc?fid=1")
        assertEquals("pan.baidu.com", baidu["User-Agent"])
        assertEquals("https://pan.baidu.com/", baidu["Referer"])
        assertEquals("identity", baidu["Accept-Encoding"])

        val netease = BaiduHttpDataSourceFactory.headersFor("https://music.163.com/a.mp3")
        assertTrue("非百度/B 站域名不应注入请求头: $netease", netease.isEmpty())

        val bili = BaiduHttpDataSourceFactory.headersFor("https://upos-sz-mirrorcos.bilivideo.com/x.m4a")
        assertEquals("https://www.bilibili.com", bili["Referer"])
        val biliUa = bili["User-Agent"].orEmpty()
        assertTrue("B 站必须注入浏览器 UA: $biliUa", biliUa.contains("Mozilla/5.0"))

        val src = locateSourceFile("main/java/com/nasmusic/tv/backend/local/LoudnessAnalyzer.kt")
            .readText(Charsets.UTF_8)
        assertTrue("HTTP 抽样必须走 MediaDataSource 适配器", src.contains("Media3HttpMediaDataSource("))
        assertTrue(
            "API 22 分支必须带 headersFor(source) 请求头",
            src.contains("BaiduHttpDataSourceFactory.headersFor(source)"),
        )
        assertFalse(
            "HTTP 流源不得再用平台裸 setDataSource(source)",
            src.contains("SourceKind.HTTP_URL -> extractor.setDataSource(source)"),
        )
    }

    // ────────────────────────── 源码扫描门禁 ──────────────────────────

    @Test
    fun `measure source scans enforce finite dequeue timeout and positional failure classification`() {
        val src = locateSourceFile("main/java/com/nasmusic/tv/backend/local/LoudnessAnalyzer.kt")
            .readText(Charsets.UTF_8)

        // 1) 禁止 dequeue*Buffer(-1) 无限阻塞
        val infinite = Regex("""dequeue(?:Input|Output)Buffer\s*\(\s*-1\s*[,)]""")
        assertFalse(
            "dequeueInputBuffer / dequeueOutputBuffer 不得传 -1（无限阻塞会让 8 s 超时永远触发不了）",
            infinite.containsMatchIn(src),
        )

        // 2) 每一处 dequeue 调用都必须传 DEQUEUE_TIMEOUT_US
        val inputCalls = Regex("""dequeueInputBuffer\s*\(([^)]*)\)""")
            .findAll(src).map { it.groupValues[1].trim() }.toList()
        val outputCalls = Regex("""dequeueOutputBuffer\s*\(([^)]*)\)""")
            .findAll(src).map { it.groupValues[1].trim() }.toList()
        assertTrue("应有 dequeueInputBuffer(DEQUEUE_TIMEOUT_US) 调用", inputCalls.isNotEmpty())
        assertTrue("应有 dequeueOutputBuffer(bufferInfo, DEQUEUE_TIMEOUT_US) 调用", outputCalls.isNotEmpty())
        for (args in inputCalls) {
            assertEquals("dequeueInputBuffer 必须只传 DEQUEUE_TIMEOUT_US: $args", "DEQUEUE_TIMEOUT_US", args)
        }
        for (args in outputCalls) {
            assertTrue(
                "dequeueOutputBuffer 必须以 DEQUEUE_TIMEOUT_US 为超时参数: $args",
                args.endsWith("DEQUEUE_TIMEOUT_US"),
            )
        }

        // 3) 8 s 超时判据在循环里、并且使用 ANALYZE_TIMEOUT_MS
        assertTrue(
            "解码循环必须检查 now() - t0 >= ANALYZE_TIMEOUT_MS",
            src.contains("now() - t0 >= ANALYZE_TIMEOUT_MS"),
        )
        assertTrue("超时后必须走 timeoutResult 部分结果分支", src.contains("timeoutResult(core, outSampleRate)"))

        // 4) 分类按抛出位置：createDecoderByType 的 catch 返回 permanent 分类（不看异常类型）
        val createCatch = Regex(
            """MediaCodec\.createDecoderByType\(mime\)\s*\}\s*catch\s*\([^)]*\)\s*\{\s*return classifyCreateDecoderFailure\(e\)""",
        )
        assertTrue(
            "createDecoderByType 必须单独 try/catch 并返回 classifyCreateDecoderFailure",
            createCatch.containsMatchIn(src),
        )
        // configure 的 UnsupportedOperationException ⇒ transient=false（无解码器；可带 reason 诊断串）
        val configureUnsupported = Regex(
            """catch\s*\(e:\s*UnsupportedOperationException\)\s*\{\s*return Result\.Failed\(transient = false[^)]*\)""",
        )
        assertTrue(
            "configure 的 UnsupportedOperationException 必须归为 transient=false",
            configureUnsupported.containsMatchIn(src),
        )
        // 源打开失败的 catch 返回 classifySourceFailure（transient=true）
        val openCatch = Regex(
            """openSource\(ex, context, source\)\s*\}\s*catch\s*\([^)]*\)\s*\{\s*return classifySourceFailure\(e\)""",
        )
        assertTrue(
            "setDataSource / 源打开失败必须走 classifySourceFailure（transient=true）",
            openCatch.containsMatchIn(src),
        )
        // 读样本失败同样走 classifySourceFailure（源打开 / 轨道扫描 / 读样本至少三处）
        val sourceClassified = Regex("""return classifySourceFailure\(e\)""").findAll(src).count()
        assertTrue(
            "源打开 / 轨道扫描 / 读样本失败都必须走 classifySourceFailure（实际 $sourceClassified 处）",
            sourceClassified >= 3,
        )
    }

    // ────────────────────────── 测试工具 ──────────────────────────

    private companion object {
        val TWO_PI = 2.0 * Math.PI

        fun ampDb(db: Double): Double = 10.0.pow(db / 20.0)

        fun runSine(
            sampleRate: Int,
            channels: Int,
            amplitude: Double,
            durationFrames: Long,
            extraSilenceFrames: Long = 0L,
            frequency: Double = 1000.0,
        ): LoudnessCore {
            val core = LoudnessCore(sampleRate, channels)
            feedSine(core, sampleRate, channels, amplitude, durationFrames, frequency)
            if (extraSilenceFrames > 0L) feedSilence(core, channels, extraSilenceFrames)
            return core
        }

        fun feedSine(
            core: LoudnessCore,
            sampleRate: Int,
            channels: Int,
            amplitude: Double,
            frames: Long,
            frequency: Double,
        ) {
            val chunk = 1024
            var produced = 0L
            while (produced < frames) {
                val n = minOf(chunk.toLong(), frames - produced).toInt()
                val buf = FloatArray(n * channels)
                for (k in 0 until n) {
                    val idx = (produced + k).toDouble()
                    val v = (amplitude * sin(TWO_PI * frequency * idx / sampleRate)).toFloat()
                    for (c in 0 until channels) buf[k * channels + c] = v
                }
                core.feed(buf, n, channels)
                produced += n
            }
        }

        fun feedSilence(core: LoudnessCore, channels: Int, frames: Long) {
            val chunk = 1024
            var produced = 0L
            while (produced < frames) {
                val n = minOf(chunk.toLong(), frames - produced).toInt()
                core.feed(FloatArray(n * channels), n, channels)
                produced += n
            }
        }

        fun locateSourceFile(relativeUnderSrc: String): File {
            val candidates = listOf(
                File("src/$relativeUnderSrc"),          // user.dir = app/
                File("app/src/$relativeUnderSrc"),      // user.dir = 仓库根
            )
            for (c in candidates) if (c.isFile) return c
            var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
            repeat(4) {
                val probeApp = File(dir, "app/src/$relativeUnderSrc")
                if (probeApp.isFile) return probeApp
                val probePlain = File(dir, "src/$relativeUnderSrc")
                if (probePlain.isFile) return probePlain
                dir = dir?.parentFile
            }
            throw AssertionError(
                "找不到源码 $relativeUnderSrc（user.dir=${File("").absolutePath}）",
            )
        }
    }
}
