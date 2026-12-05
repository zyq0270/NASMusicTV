package com.nasmusic.tv.visualizer.lighthouse

import com.nasmusic.tv.visualizer.lighthouse.LighthouseAdaptiveQuality.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 自适应画质控制器的行为门禁（纯逻辑）。帧时单位 ms；窗口规则同原型：
 * 满 50 帧、或 ≥ 4 帧且累计 ≥ 1500 ms 即结算。
 */
class LighthouseAdaptiveQualityTest {

    private val levels = LighthouseQuality.LADDER.size

    private fun feed(aq: LighthouseAdaptiveQuality, frameMs: Double, frames: Int): List<Decision> {
        val out = mutableListOf<Decision>()
        repeat(frames) { aq.onFrame(frameMs)?.let(out::add) }
        return out
    }

    /** 喂到出现第一个 [T]（最多 [maxFrames] 帧）。 */
    private inline fun <reified T : Decision> feedUntil(
        aq: LighthouseAdaptiveQuality,
        frameMs: Double,
        maxFrames: Int = 4000,
    ): List<Decision> {
        val out = mutableListOf<Decision>()
        for (i in 0 until maxFrames) {
            val d = aq.onFrame(frameMs)
            if (d != null) {
                out += d
                if (d is T) return out
            }
        }
        return out
    }

    @Test
    fun `warm-up frames are ignored`() {
        val aq = LighthouseAdaptiveQuality(levels)
        assertTrue(feed(aq, 700.0, LighthouseAdaptiveQuality.WARM_UP_FRAMES).isEmpty())
        assertEquals(0, aq.index)
    }

    @Test
    fun `catastrophically slow device jumps four levels per window`() {
        val aq = LighthouseAdaptiveQuality(levels)
        feed(aq, 700.0, 8)
        // 4 帧 × 700 ms = 2.8 s ≥ 1.5 s ⇒ 窗口结算；700 > 12 × 22 ⇒ 跳 4 档
        val first = feed(aq, 700.0, 4).single() as Decision.Down
        assertEquals(0, first.from)
        assertEquals(4, first.to)
        assertTrue(first.jump)
        val second = feed(aq, 700.0, 4).single() as Decision.Down
        assertEquals(4, second.from)
        assertEquals(levels - 1, second.to)
        // 已到最低档：继续慢也不再有决定
        assertTrue(feed(aq, 700.0, 8).isEmpty())
        assertEquals(levels - 1, aq.index)
    }

    @Test
    fun `vsync-locked device stays at the top level`() {
        val aq = LighthouseAdaptiveQuality(levels)
        feed(aq, 16.7, 8)
        val ds = feed(aq, 16.7, 500)
        assertEquals(0, aq.index)
        assertTrue(ds.none { it is Decision.Down || it is Decision.Up })
        assertEquals("站稳只报一次", 1, ds.count { it is Decision.Steady })
    }

    @Test
    fun `slightly slow steps down one level per window`() {
        val aq = LighthouseAdaptiveQuality(levels)
        feed(aq, 25.0, 8)
        val ds = feed(aq, 25.0, 150)
        val downs = ds.filterIsInstance<Decision.Down>()
        assertEquals(listOf(0, 1, 2), downs.map { it.from })
        assertTrue(downs.none { it.jump })
        assertEquals(3, aq.index)
    }

    @Test
    fun `one-off hitch inside a full window does not trigger a downgrade`() {
        val aq = LighthouseAdaptiveQuality(levels)
        feed(aq, 16.7, 8)
        // 49 帧 16.7 ms + 1 帧 150 ms ⇒ 平均 18.3 ms（< 22）
        val ds = feed(aq, 16.7, 49) + listOfNotNull(aq.onFrame(150.0))
        assertTrue(ds.none { it is Decision.Down })
        assertEquals(0, aq.index)
    }

    @Test
    fun `comfortable device probes one level up after eight seconds and keeps it`() {
        val aq = LighthouseAdaptiveQuality(levels).apply { resetTo(3) }
        feed(aq, 10.0, 2)
        val ds = feedUntil<Decision.Up>(aq, 10.0)
        val up = ds.filterIsInstance<Decision.Up>().single()
        assertEquals(3, up.from)
        assertEquals(2, up.to)
        // 探上去后的第一个窗口仍然宽裕 ⇒ 站稳
        val after = feed(aq, 10.0, 50)
        assertEquals(Decision.Steady(2, 10.0), after.single())
        assertEquals(2, aq.index)
    }

    @Test
    fun `failed probe reverts and blacklists the level`() {
        val aq = LighthouseAdaptiveQuality(levels).apply { resetTo(2) }
        feed(aq, 10.0, 2)
        feedUntil<Decision.Up>(aq, 10.0)
        assertEquals(1, aq.index)
        // 试上去后只能维持 20 ms（不宽裕也不算慢）⇒ 退回第 2 档，并拉黑第 1 档
        val back = feed(aq, 20.0, 50).filterIsInstance<Decision.Down>().single()
        assertEquals(1, back.from)
        assertEquals(2, back.to)
        assertFalse(back.jump)
        assertEquals(2, aq.index)
        assertEquals(1, aq.forbiddenCount)
        // 之后一直宽裕也不会再进第 1 档
        val more = feed(aq, 10.0, 3000)
        assertTrue(more.none { it is Decision.Up })
        assertEquals(2, aq.index)
    }

    @Test
    fun `a level that was too slow at night is never re-entered`() {
        val aq = LighthouseAdaptiveQuality(levels)
        feed(aq, 25.0, 8)
        feed(aq, 25.0, 50)
        assertEquals(1, aq.index)
        val ds = feed(aq, 10.0, 3000)
        assertTrue(ds.none { it is Decision.Up })
        assertEquals(1, aq.index)
        assertEquals(1, aq.forbiddenCount)
    }

    @Test
    fun `jump size follows the frame time`() {
        assertEquals(1, LighthouseAdaptiveQuality.jumpLevels(22.1))
        assertEquals(1, LighthouseAdaptiveQuality.jumpLevels(88.0))
        assertEquals(2, LighthouseAdaptiveQuality.jumpLevels(88.1))
        assertEquals(2, LighthouseAdaptiveQuality.jumpLevels(264.0))
        assertEquals(4, LighthouseAdaptiveQuality.jumpLevels(264.1))
    }

    @Test
    fun `restartWindow drops the pause gap`() {
        val aq = LighthouseAdaptiveQuality(levels)
        feed(aq, 16.7, 8 + 50)
        aq.restartWindow(warmFrames = 3)
        // 暂停恢复后的头几帧（含巨大间隔）不计
        assertTrue(feed(aq, 5000.0, 3).isEmpty())
        val ds = feed(aq, 16.7, 50)
        assertTrue(ds.none { it is Decision.Down })
    }

    @Test
    fun `single level ladder never decides`() {
        val aq = LighthouseAdaptiveQuality(1)
        assertTrue(feed(aq, 700.0, 40).isEmpty())
    }
}
