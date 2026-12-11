package com.nasmusic.tv.visualizer.rain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * 门禁 **G-4**（方案 §10.2）：E58 物理与原型**逐值对拍**。
 *
 * golden 由 `scripts/e58_rain_golden.js` 用 `node` + `vm` **原文抽取**原型
 * `docs/archive/Midnight Window — rain on glass.html` 第 120–840 行的 IIFE 生成
 * （桩掉 canvas / audio / rAF；`Math.random` → mulberry32(0x4E3538)；noiseTile 走独立流）
 * ⇒ 落在 `app/src/test/resources/rain_golden.txt`。
 *
 * ⛔ **不在本测试里重写任何公式**：本文件只做「按同样顺序跑一遍 → 逐值比较」。
 *
 * ## 三个必须与原型对齐的**随机流**前提（顺序错了整段就对不上）
 * 1. `initialNextBolt()`（原型 449 行模块顶层的 `nextBolt = 9 + rand·10`）在预热之前；
 * 2. `seedBeads()`（原型 `resize()` 末尾的 `sprinkleBeads(round(W·H/520))`）在 `seed()` 之前；
 * 3. `sprinkleBeads` 每颗消耗 4 次随机（半径 → alpha → x → y）。
 *
 * ## golden 行格式
 * `frame|n|h1x,h1y,h1r,h1vy|…|h8x,…|sumX,sumY,sumR,sumVy`
 * （前 8 滴常是「还没滑落的静止滴」，只靠它们判别力不足 ⇒ 末段加了全池聚合。）
 */
class RainPhysicsGoldenTest {

    private val headValues = 8

    private fun goldenLines(): List<String> {
        val res = javaClass.classLoader.getResourceAsStream("rain_golden.txt")
            ?: error("缺少 golden：app/src/test/resources/rain_golden.txt（先跑 scripts/e58_rain_golden.js）")
        return res.bufferedReader(Charsets.UTF_8).readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
    }

    /** 与脚本完全同参：1920×1080、intensity 0.55、dt = 1/60、600 帧、每 10 帧一快照、取前 8 滴。 */
    private fun runKotlin(seed: Int = RainRandom.DEFAULT_SEED): List<String> {
        val rand = RainRandom(seed)
        val drops = RainDrops()
        val physics = RainPhysics(drops, rand)
        val sink = object : RainSink {
            override fun clearBeads(x: Double, y: Double, r: Double) {}
            override fun clearFog(x: Double, y: Double, r: Double) {}
            override fun sprinkleBeads(n: Int, rand: RainRandom) {
                // 原型 `sprinkleBeads`：r(1) → alpha(1) → x(1) → y(1)
                repeat(n) { repeat(4) { rand.next() } }
            }
        }
        physics.resize(1920.0, 1080.0)
        physics.initialNextBolt()
        physics.seedBeads(sink)
        physics.seed(sink)
        physics.intensity = 0.55

        val out = ArrayList<String>(61)
        fun snap(frame: Int) {
            val sb = StringBuilder()
            sb.append(frame).append('|').append(drops.size)
            var sx = 0.0
            var sy = 0.0
            var sr = 0.0
            var sv = 0.0
            for (i in 0 until drops.size) {
                val s = drops.slotAt(i)
                sx += drops.x[s]; sy += drops.y[s]; sr += drops.r[s]; sv += drops.vy[s]
                if (i < headValues) {
                    sb.append('|')
                    sb.append(fmt(drops.x[s])).append(',')
                        .append(fmt(drops.y[s])).append(',')
                        .append(fmt(drops.r[s])).append(',')
                        .append(fmt(drops.vy[s]))
                }
            }
            sb.append('|')
            sb.append(fmt(sx)).append(',').append(fmt(sy)).append(',')
                .append(fmt(sr)).append(',').append(fmt(sv))
            out.add(sb.toString())
        }
        snap(0)
        for (f in 1..600) {
            physics.addRain(RainConst.DT_60, sink)
            physics.updateDrops(RainConst.DT_60, sink)
            if (f % 10 == 0) snap(f)
        }
        return out
    }

    /** 与脚本的 `toFixed(9)` / `toFixed(6)` 同口径（脚本对 head 用 9 位、聚合用 6 位）。 */
    private fun fmt(v: Double): String =
        String.format(java.util.Locale.US, "%.9f", v).trimEnd('0').trimEnd('.')

    private fun fmt6(v: Double): String =
        String.format(java.util.Locale.US, "%.6f", v).trimEnd('0').trimEnd('.')

    private fun compare(golden: List<String>, actual: List<String>): List<String> {
        val fails = ArrayList<String>()
        if (golden.size != actual.size) {
            fails.add("快照行数不同：golden=${golden.size} actual=${actual.size}")
            return fails
        }
        for (i in golden.indices) {
            val g = golden[i].split('|')
            val a = actual[i].split('|')
            if (g.size != a.size) {
                fails.add("第 $i 行段数不同：golden=${g.size} actual=${a.size}")
                continue
            }
            if (g[0] != a[0]) fails.add("第 $i 行帧号：golden=${g[0]} actual=${a[0]}")
            if (g[1] != a[1]) fails.add("第 ${g[0]} 帧活跃滴数：golden=${g[1]} actual=${a[1]}")

            // head 段：逐值 1e-6
            for (k in 2 until g.size - 1) {
                val gv = g[k].split(',')
                val av = a[k].split(',')
                if (gv.size != av.size) {
                    fails.add("第 ${g[0]} 帧第 ${k - 1} 滴字段数不同")
                    continue
                }
                val names = arrayOf("x", "y", "r", "vy")
                for (j in gv.indices) {
                    val d = abs(gv[j].toDouble() - av[j].toDouble())
                    if (d > 1e-6) {
                        fails.add("第 ${g[0]} 帧 第 ${k - 1} 滴 ${names[j]}：golden=${gv[j]} actual=${av[j]}")
                    }
                }
            }
            // 聚合段（脚本 toFixed(6) ⇒ 量化误差 ≤ 5e-7，取 2e-6 容差）
            val gAgg = g.last().split(',')
            val aAgg = a.last().split(',')
            val aggNames = arrayOf("sumX", "sumY", "sumR", "sumVy")
            for (j in gAgg.indices) {
                val d = abs(gAgg[j].toDouble() - aAgg[j].toDouble())
                if (d > 2e-6) {
                    fails.add("第 ${g[0]} 帧 ${aggNames[j]}：golden=${gAgg[j]} actual=${aAgg[j]}")
                }
            }
            if (fails.size > 15) break
        }
        return fails
    }

    @Test
    fun `物理推进与原型 golden 逐值一致`() {
        val golden = goldenLines()
        // ⚠️ 聚合段在 Kotlin 侧用 9 位、脚本用 6 位 ⇒ 比较前统一到 6 位（只影响显示，不影响判定）
        val actual = runKotlin().map { line ->
            val parts = line.split('|').toMutableList()
            val agg = parts.last().split(',').map { fmt6(it.toDouble()) }
            parts[parts.size - 1] = agg.joinToString(",")
            parts.joinToString("|")
        }
        val fails = compare(golden, actual)
        assertTrue("与原型 golden 不一致（${fails.size} 处）：\n" + fails.joinToString("\n"), fails.isEmpty())
    }

    /**
     * **负向自证**：换一个物理种子 ⇒ 对拍必须分叉。
     *
     * ⚠️ 没有这一条，上面的用例可能只是「两边都跑了个空循环」（方案 §八 的负向自证规矩）。
     */
    @Test
    fun `换随机种子后必然与 golden 分叉`() {
        val golden = goldenLines()
        val actual = runKotlin(seed = 0x12345678).map { line ->
            val parts = line.split('|').toMutableList()
            parts[parts.size - 1] = parts.last().split(',').map { fmt6(it.toDouble()) }.joinToString(",")
            parts.joinToString("|")
        }
        val fails = compare(golden, actual)
        assertTrue("换种子后必须出现差异（否则 golden 判据无判别力）", fails.isNotEmpty())
    }

    @Test
    fun `mulberry32 与原型逐位同序列`() {
        // 由 node 用原型同款 mulberry 实现算出（seed = 2026），⛔ 不是手写近似值
        val expected = doubleArrayOf(
            0.45540769933722913,
            0.30849614599719644,
            0.6611574492417276,
            0.6184752183035016,
            0.15228010178543627,
        )
        val r = RainRandom(2026)
        for (i in expected.indices) {
            assertEquals("第 $i 个值", expected[i], r.next(), 1e-15)
        }
    }
}