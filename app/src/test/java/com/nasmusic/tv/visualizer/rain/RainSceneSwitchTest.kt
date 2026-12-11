package com.nasmusic.tv.visualizer.rain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * 门禁 **G-11**（方案 §10.2，D3=B 决策的落点）：E58 的场景切换必须是
 * **「随歌稳定切换」**，不是「每切一首翻一次」的 toggle。
 *
 * ## 四条判据
 * ① 同一 `songId` 恒得同一 `sceneTarget`（稳定哈希低位）；
 * ② `songId = null` / 空串**保持上次场景**，⛔ 不回落 city（否则停止播放会突然换场景）；
 * ③ 切歌后 `sceneMix` 按 `min(1, dt·1.6)` 单调趋近目标；
 * ④ `RainScene.kt` 源码确实读 `songId`（防「文档说有、代码里没有」）。
 */
class RainSceneSwitchTest {

    @Test
    fun `同一首歌恒得同一场景`() {
        val a = RainScene()
        a.onSong("track-42")
        val t1 = a.target
        a.onSong("track-42")
        assertEquals("同一 songId 必须稳定（toggle 会让同歌回放换场景）", t1, a.target)
        a.onSong("track-42")
        assertEquals(t1, a.target)

        // 另一首（哈希低位不同）应落到另一个场景
        val b = RainScene()
        b.onSong("a")
        assertEquals("'a'.code=97 ⇒ 低位 1 ⇒ forest", RainScene.FOREST, b.target)
        val c = RainScene()
        c.onSong("b")
        assertEquals("'b'.code=98 ⇒ 低位 0 ⇒ city", RainScene.CITY, c.target)
        assertNotEquals(b.target, c.target)
    }

    @Test
    fun `songId 为空或 null 时保持上次场景`() {
        val s = RainScene()
        assertEquals("初始（从未播放）为 city", RainScene.CITY, s.target)
        s.onSong("a")
        assertEquals(RainScene.FOREST, s.target)
        s.onSong(null)
        assertEquals("null 必须保持 forest，⛔ 不回落 city", RainScene.FOREST, s.target)
        s.onSong("")
        assertEquals("空串必须保持 forest", RainScene.FOREST, s.target)
        s.onSong("b")
        assertEquals(RainScene.CITY, s.target)
        s.onSong(null)
        assertEquals("再置 null 也保持 city", RainScene.CITY, s.target)
    }

    @Test
    fun `mix 按原型速率单调趋近目标`() {
        val s = RainScene()
        s.onSong("a") // target = 1（forest）
        val dt = RainConst.DT_60
        var prev = s.mix
        assertEquals("初始 mix 落在 city 端", 0.0, prev, 1e-12)
        repeat(30) {
            s.advance(dt)
            assertTrue("mix 必须单调递增", s.mix > prev - 1e-15)
            prev = s.mix
        }
        // 速率必须是 min(1, dt·1.6)，不是「一步到位」也不是「固定步长」
        val s2 = RainScene()
        s2.onSong("a")
        s2.advance(dt)
        assertEquals(dt * RainConst.SCENE_MIX_RATE, s2.mix, 1e-12)
        // 长时间推进后收敛到目标
        repeat(600) { s.advance(dt) }
        assertTrue("600 帧后应基本到达 forest：mix=${s.mix}", abs(s.mix - 1.0) < 1e-3)
    }

    @Test
    fun `snapToTarget 直接落到目标，不做入场动画`() {
        val s = RainScene()
        s.onSong("a")
        assertEquals(0.0, s.mix, 1e-12)
        s.snapToTarget()
        assertEquals("onEnter 必须直接落位（⛔ 不做 0→target 入场动画，否则进效果先闪一下 city）", 1.0, s.mix, 1e-12)
    }

    @Test
    fun `两套场景的 bokeh 表按原型数量构建`() {
        val s = RainScene()
        // city：54 窗格 + 10 + 7 左/右路灯 + 24 尾灯 + 6 车灯 + 3+6+1 teal 霓虹 + 4 柔光 = 115
        assertEquals(115, s.city.size)
        // forest：64 叶隙 + 9 萤火 + 3 柔光 = 76
        assertEquals(76, s.forest.size)
    }

    @Test
    fun `RainScene 源码读 songId 且渲染器把 songId 传进来`() {
        val scene = src("java/com/nasmusic/tv/visualizer/rain/RainScene.kt")
        assertTrue("RainScene.kt 必须自己解析 songId（D3=B 的落点）", scene.contains("songId"))
        val renderer = src("java/com/nasmusic/tv/visualizer/rain/RainOnGlassRenderer.kt")
        assertTrue("渲染器每帧必须把 ctx.songId 交给场景", renderer.contains("ctx.songId"))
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