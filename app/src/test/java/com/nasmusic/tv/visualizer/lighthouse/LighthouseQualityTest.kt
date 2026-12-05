package com.nasmusic.tv.visualizer.lighthouse

import com.nasmusic.tv.visualizer.lighthouse.glsl.LighthouseShaderProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 画质阶梯的数值门禁：原型 4 档逐值照抄（含方案 §9.2 / §9.5 的 1080p 实测表），
 * 追加档单调且带天空下限；着色器档次从第 6 档起降到 LOW、之后不再回升。
 */
class LighthouseQualityTest {

    private val w1080 = 1920
    private val h1080 = 1080

    @Test
    fun `prototype ladder is verbatim`() {
        val t = LighthouseQuality.LADDER
        assertEquals(9, t.size)
        assertEquals(4, LighthouseQuality.PROTOTYPE_RUNGS)
        val expect = arrayOf(
            doubleArrayOf(2_300_000.0, 0.50, 1.00),
            doubleArrayOf(1_500_000.0, 0.42, 0.80),
            doubleArrayOf(1_000_000.0, 0.34, 0.65),
            doubleArrayOf(600_000.0, 0.26, 0.50),
        )
        for (i in 0 until 4) {
            assertEquals(expect[i][0], t[i].maxPix, 0.0)
            assertEquals(expect[i][1].toFloat(), t[i].skyScale, 0f)
            assertEquals(expect[i][2].toFloat(), t[i].reflScale, 0f)
            // 原型 4 档不抽稀、不节流
            assertEquals(1, t[i].seaDivisor)
            assertEquals(1, t[i].skyEvery)
        }
    }

    @Test
    fun `extended rungs are monotonic and only add levers`() {
        val t = LighthouseQuality.LADDER
        for (i in 1 until t.size) {
            assertTrue("maxPix must decrease at rung $i", t[i].maxPix < t[i - 1].maxPix)
            assertTrue("skyScale must not increase at rung $i", t[i].skyScale <= t[i - 1].skyScale)
            assertTrue(t[i].seaDivisor in setOf(1, 2, 4))
            assertTrue(t[i].skyEvery >= 1)
            // 着色器档次同样只降不升：五项 raymarch 步数随档位只减不增
            //（LOW 档减步数的收益不能被下一档加回去）
            val before = stepCounts(t[i - 1].profile)
            val after = stepCounts(t[i].profile)
            for (k in before.indices) {
                assertTrue(
                    "shader steps must not increase at rung $i " +
                        "(${t[i - 1].profile}: ${before[k]} -> ${t[i].profile}: ${after[k]})",
                    after[k] <= before[k],
                )
            }
            // 一旦降到 LOW 就不再回到更贵的档次
            if (t[i - 1].profile == LighthouseShaderProfile.LOW) {
                assertEquals("rung $i must stay LOW", LighthouseShaderProfile.LOW, t[i].profile)
            }
        }
        assertEquals(4, t.last().seaDivisor)
        assertEquals(4, t.last().skyEvery)
    }

    @Test
    fun `rungs zero to five keep PROTOTYPE shaders, rungs from six on use LOW`() {
        val t = LighthouseQuality.LADDER
        assertTrue("ladder must have rungs beyond the profile boundary", t.size > 6)
        for (i in t.indices) {
            val expect = if (i < 6) LighthouseShaderProfile.PROTOTYPE else LighthouseShaderProfile.LOW
            assertEquals("rung $i", expect, t[i].profile)
        }
        assertEquals(LighthouseShaderProfile.PROTOTYPE, t[5].profile)
        assertEquals(LighthouseShaderProfile.LOW, t[6].profile)
        assertEquals(LighthouseShaderProfile.LOW, t.last().profile)
    }

    /** 一个档位的全部 raymarch 步数（判「更贵 / 更便宜」用；顺序无关，只做逐项比较）。 */
    private fun stepCounts(p: LighthouseShaderProfile): IntArray = intArrayOf(
        p.skySteps, p.skyLightSteps, p.hemiSteps, p.hemiLightSteps, p.beamSteps,
    )

    @Test
    fun `1080p render sizes match the plan table`() {
        // 方案 §9.2：1080p ⇒ 1920×1080 / 1633×919 / 1333×750 / 1033×581
        val expect = arrayOf(1920 to 1080, 1633 to 919, 1333 to 750, 1033 to 581)
        for (i in 0 until 4) {
            assertEquals("rung $i", expect[i], LighthouseQuality.renderSize(w1080, h1080, 1f, i))
        }
    }

    @Test
    fun `1080p sky and reflection targets match the plan table`() {
        // 方案 §9.5：960×189 / 686×135 / 453×89 / 269×53；反射 320×160 / 256×128 / 208×104 / 160×80
        val (w0, h0) = LighthouseQuality.renderSize(w1080, h1080, 1f, 0)
        val (w1, h1) = LighthouseQuality.renderSize(w1080, h1080, 1f, 1)
        val (w2, h2) = LighthouseQuality.renderSize(w1080, h1080, 1f, 2)
        val (w3, h3) = LighthouseQuality.renderSize(w1080, h1080, 1f, 3)
        assertEquals(960 to 189, LighthouseQuality.skyWidth(w0, 0) to LighthouseQuality.skyHeight(h0, 0))
        assertEquals(686 to 135, LighthouseQuality.skyWidth(w1, 1) to LighthouseQuality.skyHeight(h1, 1))
        assertEquals(453 to 89, LighthouseQuality.skyWidth(w2, 2) to LighthouseQuality.skyHeight(h2, 2))
        assertEquals(269 to 53, LighthouseQuality.skyWidth(w3, 3) to LighthouseQuality.skyHeight(h3, 3))
        assertEquals(320 to 160, LighthouseQuality.reflWidth(0) to LighthouseQuality.reflHeight(0))
        assertEquals(256 to 128, LighthouseQuality.reflWidth(1) to LighthouseQuality.reflHeight(1))
        assertEquals(208 to 104, LighthouseQuality.reflWidth(2) to LighthouseQuality.reflHeight(2))
        assertEquals(160 to 80, LighthouseQuality.reflWidth(3) to LighthouseQuality.reflHeight(3))
    }

    @Test
    fun `device pixel ratio is capped at two like the prototype`() {
        assertEquals(1f, LighthouseQuality.densityCapScale(1f), 0f)
        assertEquals(1f, LighthouseQuality.densityCapScale(2f), 0f)
        assertEquals(2.0f / 2.75f, LighthouseQuality.densityCapScale(2.75f), 1e-6f)
        assertEquals(2.0f / 3f, LighthouseQuality.densityCapScale(3f), 1e-6f)
        assertEquals(1f, LighthouseQuality.densityCapScale(0f), 0f)
        assertEquals(1f, LighthouseQuality.densityCapScale(Float.NaN), 0f)
    }

    @Test
    fun `high dpr phone renders the prototype pixel budget not native pixels`() {
        // 实测机：2595×1220、dpr 2.75 ⇒ 封顶后 1887×887（原型 dt=min(dpr,2)），档 0 的 L=1
        val (w, h) = LighthouseQuality.renderSize(2595, 1220, 2.75f, 0)
        assertEquals(1887, w)
        assertEquals(887, h)
        assertTrue("must be well below the native 3.17 MP", w.toLong() * h < 1_800_000)
        // 档 3：像素预算 60 万 ⇒ L = sqrt(6e5 / 1.675e6)
        val (w3, h3) = LighthouseQuality.renderSize(2595, 1220, 2.75f, 3)
        assertTrue(w3.toLong() * h3 in 590_000..615_000)
    }

    @Test
    fun `extended rungs keep the sun disk resolvable via the sky floor`() {
        val last = LighthouseQuality.LADDER.lastIndex
        val (w, h) = LighthouseQuality.renderSize(1920, 1080, 1f, last)
        assertTrue(LighthouseQuality.skyWidth(w, last) >= LighthouseQuality.SKY_MIN_WIDTH)
        assertTrue(LighthouseQuality.skyHeight(h, last) >= LighthouseQuality.SKY_MIN_HEIGHT)
        // 原型档不设下限（逐字一致）：小窗口下天空可以很矮
        val tiny = LighthouseQuality.skyHeight(200, 3)
        assertEquals(Math.round(200 * 0.26f * (1.02f - (1f / 3f - 0.012f)) / 2f).toInt(), tiny)
        assertTrue(tiny < LighthouseQuality.SKY_MIN_HEIGHT)
    }

    @Test
    fun `render size never drops below the prototype minimum`() {
        assertEquals(16 to 16, LighthouseQuality.renderSize(1, 1, 1f, 0))
    }
}
