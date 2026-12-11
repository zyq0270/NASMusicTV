package com.nasmusic.tv.visualizer.rain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * E58 场景切换门禁（**所有者 2026-12-11 裁决：切歌必换场景，不用哈希**）。
 *
 * ## 判据
 * ① 换歌**必须**换到另一个场景（`to` 前进一个，`% COUNT` 轮换）；
 * ② 同一 `songId` 重复调用幂等（渲染器每帧都会调 `onSong`）；
 * ③ `songId = null` / 空串**保持当前场景**，⛔ 不回落 city；
 * ④ 切换帧 `mix` 归零，随后按 `min(1, dt·1.6)` 单调推到 1，收敛后 `from == to`；
 * ⑤ `epoch` 只在真正切换时递增（渲染器据此做一次性重置：雾面 / 水珠 / 雨滴池）；
 * ⑥ 源码里不再出现哈希选场景，且渲染器确实调了重置入口。
 */
class RainSceneSwitchTest {

    @Test
    fun `换歌必须换到另一个场景`() {
        val s = RainScene()
        s.onSong("song-1")                       // 首次拿到 songId：沿用记忆场景，不切换
        val first = s.to
        assertEquals("首帧不切换", first, s.from)
        s.onSong("song-1")
        assertEquals("同一首重复调用必须幂等", first, s.to)

        s.onSong("song-2")
        assertNotEquals("换歌必须换场景", first, s.to)
        assertEquals("两场景时等于轮换", (first + 1) % RainScene.COUNT, s.to)

        s.onSong("song-3")
        assertEquals("第三首回到起点（COUNT = 2）", first, s.to)
    }

    @Test
    fun `songId 为空或 null 时保持当前场景`() {
        val s = RainScene()
        s.onSong("x")
        val t = s.to
        s.onSong(null)
        assertEquals("null 必须保持当前场景", t, s.to)
        s.onSong("")
        assertEquals("空串必须保持当前场景", t, s.to)
        s.onSong("x")
        assertEquals("同一首不切", t, s.to)
        s.onSong("y")
        assertNotEquals("真正换歌才切", t, s.to)
    }

    @Test
    fun `切换帧 mix 归零并按原型速率推到一`() {
        val s = RainScene()
        s.onSong("a")
        s.onSong("b")
        assertEquals("切换瞬间 mix 归零", 0.0, s.mix, 1e-12)

        val dt = RainConst.DT_60
        val expectedFirst = dt * RainConst.SCENE_MIX_RATE
        s.advance(dt)
        assertEquals("速率必须是 min(1, dt·1.6)，不是一步到位也不是固定步长",
            expectedFirst, s.mix, 1e-12)

        var prev = s.mix
        repeat(30) {
            s.advance(dt)
            assertTrue("mix 必须单调递增", s.mix > prev - 1e-15)
            prev = s.mix
        }
        repeat(600) { s.advance(dt) }
        assertTrue("长时间推进应收敛到 1：mix=${s.mix}", abs(s.mix - 1.0) < 1e-9)
        assertEquals("收敛后 from 必须等于 to", s.to, s.from)
    }

    @Test
    fun `epoch 只在真正切换时递增`() {
        val s = RainScene()
        val e0 = s.epoch
        s.onSong("a")
        assertEquals("首次拿到 songId 不算切换", e0, s.epoch)
        s.onSong("a")
        assertEquals(e0, s.epoch)
        s.onSong("b")
        assertEquals("换歌 ⇒ 前进一步", e0 + 1, s.epoch)
        s.onSong(null)
        assertEquals("停播不递增", e0 + 1, s.epoch)
    }

    @Test
    fun `snapToTarget 直接落位，不做入场动画`() {
        val s = RainScene()
        s.onSong("a")
        s.onSong("b")
        assertEquals(0.0, s.mix, 1e-12)
        s.snapToTarget()
        assertEquals("onEnter 必须直接落位", 1.0, s.mix, 1e-12)
        assertEquals("落位后 from == to", s.to, s.from)
    }

    @Test
    fun `场景表数量与按索引取表`() {
        val s = RainScene()
        assertEquals("场景总数", 2, RainScene.COUNT)
        assertEquals("city：54 窗格 + 10 + 7 路灯 + 24 尾灯 + 6 车灯 + 3+6+1 teal + 4 柔光 = 115",
            115, s.city.size)
        assertEquals("forest：64 叶隙 + 9 萤火 + 3 柔光 = 76", 76, s.forest.size)
        assertEquals(115, s.bokehOf(RainScene.CITY).size)
        assertEquals(76, s.bokehOf(RainScene.FOREST).size)
    }

    @Test
    fun `源码不再用哈希选场景且渲染器接了重置`() {
        val scene = src("java/com/nasmusic/tv/visualizer/rain/RainScene.kt")
        assertFalse("⛔ 不得再用哈希低位选场景（所有者裁决）", scene.contains("h and 1"))
        assertTrue("必须按场景总数轮换", scene.contains("% COUNT"))
        assertTrue("必须暴露切换世代号供渲染器做一次性重置", scene.contains("var epoch"))

        val renderer = src("java/com/nasmusic/tv/visualizer/rain/RainOnGlassRenderer.kt")
        assertTrue("渲染器每帧必须把 ctx.songId 交给场景", renderer.contains("ctx.songId"))
        assertTrue("切场景必须重置雾面/水珠层", renderer.contains("layers.resetForScene()"))
        assertTrue("切场景必须清空旧场景雨滴", renderer.contains("physics.reset()"))
    }

    @Test
    fun `稳态灯光权重必须是一，否则整层灯光消失`() {
        val s = RainScene()
        s.onSong("a")            // 首次拿到 songId：不切换
        s.snapToTarget()         // 稳态：from == to、mix = 1
        assertEquals("稳态起点组权重必须 1.0（曾按 1-mix 算成 0 ⇒ 灯光整层消失）",
            1.0, s.fromWeight, 1e-12)
        assertEquals("稳态不得重复画目标组", 0.0, s.toWeight, 1e-12)
        assertEquals("稳态 from 必须等于 to", s.to, s.from)
    }

    @Test
    fun `过渡期两组权重合计为一且都可见`() {
        val s = RainScene()
        s.onSong("a")
        s.onSong("b")
        // 切换瞬间 mix = 0：起点组满权、目标组 0
        assertEquals(1.0, s.fromWeight, 1e-12)
        assertEquals(0.0, s.toWeight, 1e-12)

        val dt = RainConst.DT_60
        repeat(10) {
            s.advance(dt)
            assertEquals("交叉期两组权重必须合计 1", 1.0, s.fromWeight + s.toWeight, 1e-9)
            assertTrue("交叉期两端都必须有可见权重",
                s.fromWeight > 0.0 && s.toWeight > 0.0)
        }

        repeat(600) { s.advance(dt) }
        assertEquals("收敛后起点组必须回到 1.0（renderer 用它算灯光 alpha）",
            1.0, s.fromWeight, 1e-12)
        assertEquals("收敛后目标组权重归零", 0.0, s.toWeight, 1e-12)
    }

    private fun src(rel: String): String {
        var dir = File(System.getProperty("user.dir"))
        repeat(6) {
            val cand = File(dir, "app/src/main/$rel")
            if (cand.isFile) return cand.readText()
            val cand2 = File(dir, "src/main/$rel")
            if (cand2.isFile) return cand2.readText()
            dir = dir.parentFile ?: return@repeat
        }
        error("找不到源码：$rel（user.dir=${System.getProperty("user.dir")}）")
    }
}