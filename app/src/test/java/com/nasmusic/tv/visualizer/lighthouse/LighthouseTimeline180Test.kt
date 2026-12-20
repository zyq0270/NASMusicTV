package com.nasmusic.tv.visualizer.lighthouse

import com.nasmusic.tv.testutil.SourceText
import com.nasmusic.tv.visualizer.AudioFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P-1a / P-1b：180 s 时间轴的**数值层**门禁（方案 §2.9.10 ①）。
 *
 * 期望值来自 `tools/lighthouse/golden.json`（由 `gen_golden.js` 直接在原型 HTML 里跑
 * `Sh` / `Jo` / `_0` / `zi` / `ye` 得到），⛔ 不是手抄的。
 */
class LighthouseTimeline180Test {

    @Test
    fun `180 s 三类时间的常量`() {
        assertEquals(180.0, LighthouseTimelineScale.LOOP_SEC, 0.0)
        assertEquals(6.0, LighthouseTimelineScale.NARRATIVE_SCALE, 1e-12)
        assertEquals(9.0, LighthouseTimelineScale.SEAM_BLEND_SEC, 1e-12)
        assertEquals(30.0, LighthouseTimelineScale.narrative(180.0), 1e-12)
    }

    @Test
    fun `P-1a 28 参数与原型 golden 对拍`() {
        // t=0（黄昏）
        val p0 = paramsAt(0.0)
        assertEquals(0f, p0.lamp, 1e-7f)
        assertEquals(0f, p0.rain, 1e-7f)
        assertEquals(0.1f, p0.waveAmp, 1e-7f)
        assertEquals(0.34f, p0.coverage, 1e-7f)
        assertEquals(6.4f, p0.sunElev, 1e-6f)

        // t=12（云开始压下来，风浪未起）
        val p12 = paramsAt(12.0)
        assertEquals(0.1936f, p12.waveAmp, 1e-6f)
        assertEquals(0.464486f, p12.coverage, 1e-6f)
        assertEquals(1.027435f, p12.exposure, 1e-6f)
        assertEquals(5.2336f, p12.sunElev, 1e-6f)
        assertEquals(0f, p12.lamp, 1e-7f)
        assertEquals(0f, p12.rain, 1e-7f)

        // t=20（风暴顶点）
        val p20 = paramsAt(20.0)
        assertEquals(1f, p20.lamp, 1e-6f)
        // ⚠️ rain 的区间是 15.5 → 20.2 ⇒ t=20 还没满（smooth(0.9574)=0.99472），⛔ 不是 1.0
        assertEquals(0.9947218f, p20.rain, 1e-6f)
        assertEquals(1f, p20.waveAmp, 1e-6f)

        // t=15.5：降雨区间起点 ⇒ 仍是 0；灯已亮到 0.9910837（smooth(1.7/1.8)）
        val p155 = paramsAt(15.5)
        assertEquals(0f, p155.rain, 1e-7f)
        assertEquals(0.9910837f, p155.lamp, 1e-5f)
    }

    @Test
    fun `P-1b 首圈 cycle=0 不做接缝混合`() {
        val tl = LighthouseStormTimeline()
        // t180 = 0、cycle = 0 ⇒ Jo(0)，不是 Jo(30)
        assertEquals(0f, tl.params().lamp, 1e-7f)
        assertEquals(0f, tl.params().rain, 1e-7f)

        // 推进到 4.5 s（仍在 9 s 接缝窗口内）——首圈依旧不混合
        repeat(90) { tl.advance(0.05) }
        assertEquals(4.5, tl.cycleT, 1e-6)
        assertEquals(paramsAt(0.75).waveAmp, tl.params().waveAmp, 1e-6f)
        assertEquals(paramsAt(0.75).lamp, tl.params().lamp, 1e-6f)
    }

    @Test
    fun `P-1b 第二圈起的 9 s 接缝从 Jo(30) 混到 Jo(t)`() {
        val tl = LighthouseStormTimeline()
        tl.advance(180.0)
        assertEquals(1, tl.cycle)
        assertEquals(0.0, tl.cycleT, 1e-9)

        // t180=0、cycle=1 ⇒ mix(Jo(30), Jo(0), smooth(0)) = Jo(30) ⇒ 灯全亮、雨正下
        assertEquals(1f, tl.params().lamp, 1e-6f)
        assertEquals(1f, tl.params().rain, 1e-6f)

        // t180=4.5 ⇒ smooth(0.5) = 0.5 ⇒ 灯 1 → 0 的中点
        repeat(90) { tl.advance(0.05) }
        assertEquals(0.5f, tl.params().lamp, 1e-4f)
    }

    @Test
    fun `P-1b 闪电击发在 2_06 2_30 2_52 与原型坐标`() {
        val tl = LighthouseStormTimeline()
        val s = tl.strikes()
        assertEquals(3, s.size)
        assertEquals(125.8562, s[0].t, 0.01)
        assertEquals(149.9511, s[1].t, 0.01)
        assertEquals(171.6398, s[2].t, 0.01)
        // 位置（世界坐标，含原型末尾的 −0.05 rad 方位偏移）
        assertEquals(959.46, s[0].x.toDouble(), 0.5)
        assertEquals(1081.50, s[0].y.toDouble(), 0.5)
        assertEquals(-5610.68, s[0].z.toDouble(), 1.0)
        assertEquals(-2217.86, s[1].x.toDouble(), 0.5)
    }

    @Test
    fun `P-1b 闪电衰减常数未被乘 6`() {
        // golden：i=0.40（dt=0.08）⇒ flash=0.344154；若常数被 ×6 会变成 i=0.08 附近的值（≈0.7）
        assertEquals(0.344154f, LighthouseStormTimeline.flashResponse(0.40).flash, 5e-7f)
        // 预热段是 i < 0.32（只 glow、不 flash）⇒ 0.31 时 flash 必须为 0；0.33 已进入主击
        assertEquals(0f, LighthouseStormTimeline.flashResponse(0.31).flash, 1e-9f)
        assertEquals(0.2269f, LighthouseStormTimeline.flashResponse(0.33).flash, 1e-4f)
        assertEquals(0f, LighthouseStormTimeline.flashResponse(1.2).flash, 0f)
    }

    @Test
    fun `P-1c 漂移累加与三组回绕`() {
        // gtime=0 ⇒ Ne=0 ⇒ Ue=wind ⇒ Ie=67 ⇒ mist.x += 0.85*67*0.02*dt
        val d = LighthouseDrift()
        d.accumulate(1.0, 1f, 0.0)
        assertEquals(1.139f, d.mist[0], 1e-6f)
        assertEquals(0.6968f, d.mist[2], 1e-6f)   // ee*Ie*0.02 = 0.52*67*0.02

        assertEquals(256f, LighthouseWrap.PERIOD_NOISE, 0f)
        assertEquals(205f, LighthouseWrap.mist(205f), 0f)
        assertEquals(0f, LighthouseWrap.mist(256f), 0f)
        assertEquals(255f, LighthouseWrap.mist(-1f), 0f)
        assertEquals(1.5f, LighthouseWrap.detail(257.5f), 0f)

        // 泡沫周期必须是 10（0.6*10=6、1.3*10=13 同时回整）
        assertEquals(10f, LighthouseWrap.PERIOD_FOAM, 0f)
        assertEquals(1.5f, LighthouseWrap.foam(21.5f), 0f)
        assertEquals(0f, LighthouseWrap.foam(10f), 0f)
        assertEquals(9f, LighthouseWrap.foam(-1f), 0f)
    }

    @Test
    fun `A-0 静音帧的 5 条调制全部为零`() {
        val mod = LighthouseAudioModulation()
        val silent = AudioFrame(64, 128).apply { seq = 1L }
        val gains = mod.accept(silent, 12.0)
        assertTrue("静音时 5 条调制必须逐位为 0", gains.isSilent)
        assertEquals(0f, gains.waveAmpDelta, 0f)
        assertEquals(0f, gains.whitecapFloor, 0f)
        assertEquals(0f, gains.coverageDelta, 0f)
        assertEquals(0f, gains.rainFloor, 0f)
        assertEquals(0f, gains.camYOffset, 0f)
    }

    @Test
    fun `5 条调制的硬上限`() {
        val mod = LighthouseAudioModulation()
        val loud = AudioFrame(64, 128).apply {
            seq = 2L
            bass = 1f
            mid = 1f
            bassRaw = 1f
            treble = 1f
        }
        val g = mod.accept(loud, 0.0)
        assertEquals(LighthouseAudioModulation.MAX_WAVE_GAIN, g.waveAmpDelta, 0f)
        assertEquals(LighthouseAudioModulation.MAX_WHITECAP, g.whitecapFloor, 0f)
        assertEquals(LighthouseAudioModulation.MAX_COVERAGE, g.coverageDelta, 0f)
        assertEquals(LighthouseAudioModulation.MAX_RAIN, g.rainFloor, 0f)
    }

    @Test
    fun `5 条调制字段全部在 GL 场景被消费`() {
        // 代码审阅 2026-12-06 B1：算完即丢。此门禁断言每条字段都在
        // LighthouseGlScene 的 uniform 上传处被读取，防止「算了不接」回退。
        val scene = readSceneSource()
        val consumed = listOf(
            "waveAmpDelta", "whitecapFloor", "coverageDelta", "rainFloor", "camYOffset",
        )
        for (f in consumed) {
            val audioUse = Regex("audio\\.current\\.$f\\b").containsMatchIn(scene)
            val gUse = Regex("\\bg\\.$f\\b").containsMatchIn(scene)
            assertTrue("调制字段 $f 必须在 LighthouseGlScene 的 uniform 上传处被读取", audioUse || gUse)
        }
    }

    /**
     * 2026-12-20 所有者裁定：光相关（灯塔亮度 / 光束雾 / 太阳仰角）不随音乐变化。
     * 门禁：增益模型不得再出现光相关字段/常量；GL 场景的 `uLampPower` / `uMist` / `uploadSun`
     * 必须直接用时间轴参数（不得混入 audio.current / g.<field>）。
     */
    @Test
    fun `光相关不随音乐变化`() {
        val scene = readSceneSource()
        val modRel = "src/main/java/com/nasmusic/tv/visualizer/lighthouse/LighthouseAudioModulation.kt"
        var dir: java.io.File? = java.io.File(System.getProperty("user.dir")).absoluteFile
        var modSrc: String? = null
        repeat(6) {
            if (modSrc != null) return@repeat
            val a = java.io.File(dir, modRel)
            val b = java.io.File(dir, "app/$modRel")
            when {
                a.isFile -> modSrc = a.readText()
                b.isFile -> modSrc = b.readText()
            }
            dir = dir?.parentFile
        }
        // L1（2026-12-20 审查）：先剥注释再断言 —— 否则以后在注释里写「已移除 lampDelta」
        // 就会让门禁误红（判据是「代码不得再含」，不是「文本不得出现」）。
        val mod = SourceText.stripComments(modSrc ?: error("LighthouseAudioModulation.kt not found"))
        for (banned in listOf("lampDelta", "mistDelta", "sunElevDrop", "MAX_LAMP_GAIN", "MAX_MIST_GAIN", "MAX_SUN_ELEV")) {
            assertTrue("音频调制层不得再含光相关标识 $banned", !mod.contains(banned))
        }
        assertTrue("uLampPower 必须直接用 p.lamp", scene.contains("prog.loc(\"uLampPower\"), p.lamp)"))
        assertTrue("uMist 必须直接用 p.mist", scene.contains("prog.loc(\"uMist\"), p.mist)"))
        assertTrue("uMist（mesh）必须直接用 p.mist", scene.contains("mprog.loc(\"uMist\"), p.mist)"))
        assertTrue(
            "太阳仰角必须直接用时间轴参数",
            scene.contains("Math.toRadians(paramsElev(timeline.params()).toDouble())"),
        )
    }

    private fun readSceneSource(): String {
        val rel = "src/main/java/com/nasmusic/tv/visualizer/lighthouse/LighthouseGlScene.kt"
        var dir: java.io.File? = java.io.File(System.getProperty("user.dir")).absoluteFile
        var src: String? = null
        repeat(6) {
            if (src != null) return@repeat
            val a = java.io.File(dir, rel)
            val b = java.io.File(dir, "app/$rel")
            when {
                a.isFile -> src = a.readText()
                b.isFile -> src = b.readText()
            }
            dir = dir?.parentFile
        }
        return src ?: error("LighthouseGlScene.kt not found")
    }

    @Test
    fun `生成器与提交 GLSL 的对账契约`() {
        // 代码审阅 2026-12-06 B2：gen_glsl.js 产物与 LighthouseGlsl.kt 提交件曾不一致，
        // 重跑生成器会让 SEA_VS/MESH_VS 编译失败。本门禁钉住四项契约（不依赖 node）：
        // ① 提交件 SEA_VS / MESH_VS 显式声明 projectionMatrix / viewMatrix；
        // ② 提交件 SEA_VS 不含 normal、uNoise 只由拼接期注入（SEA_FS/MESH_FS 段内无声明）；
        // ③ 生成器源码含对应的注入与剔除规则；
        // ④ 生成器里 SEA_VS 的矩阵注入紧跟 aSpacing（字节顺序）。
        fun readRel(rel: String): String {
            var dir: java.io.File? = java.io.File(System.getProperty("user.dir")).absoluteFile
            var out: String? = null
            repeat(6) {
                if (out != null) return@repeat
                val a = java.io.File(dir, rel)
                val b = java.io.File(dir, "app/$rel")
                when {
                    a.isFile -> out = a.readText()
                    b.isFile -> out = b.readText()
                }
                dir = dir?.parentFile
            }
            return out ?: error("$rel not found")
        }
        val glsl = readRel("src/main/java/com/nasmusic/tv/visualizer/lighthouse/glsl/LighthouseGlsl.kt")
        val gen = readRel("tools/lighthouse/gen_glsl.js")

        fun constBody(name: String): String {
            val marker = "const val " + name + " = \"\"\""
            val at = glsl.indexOf(marker)
            assertTrue("找不到常量 $name", at >= 0)
            val start = at + marker.length
            val end = glsl.indexOf("\"\"\"", start)
            return glsl.substring(start, end)
        }
        val seaVs = constBody("SEA_VS")
        val meshVs = constBody("MESH_VS")
        val seaFs = constBody("SEA_FS")
        val meshFs = constBody("MESH_FS")

        assertTrue("SEA_VS 必须声明 projectionMatrix", seaVs.contains("uniform mat4 projectionMatrix;"))
        assertTrue("SEA_VS 必须声明 viewMatrix", seaVs.contains("uniform mat4 viewMatrix;"))
        assertTrue("MESH_VS 必须声明 projectionMatrix", meshVs.contains("uniform mat4 projectionMatrix;"))
        assertTrue("MESH_VS 必须声明 viewMatrix", meshVs.contains("uniform mat4 viewMatrix;"))
        assertFalse("SEA_VS 不应有 normal（海面 VBO 无该属性）", seaVs.contains("in vec3 normal;"))
        assertFalse("SEA_FS 的 uNoise 由拼接注入，段内不得重复声明", seaFs.contains("uniform sampler3D uNoise;"))
        assertFalse("MESH_FS 的 uNoise 由拼接注入，段内不得重复声明", meshFs.contains("uniform sampler3D uNoise;"))

        assertTrue("生成器必须为 SEA_VS 注入投影矩阵", gen.contains("uniform mat4 projectionMatrix;"))
        assertTrue("生成器必须剔除 SEA_FS 的 uNoise", Regex("name === 'ah'[^\\n]*uNoise").containsMatchIn(gen))
        assertTrue("生成器必须剔除 MESH_FS 的 uNoise", Regex("name === 'lh'[^\\n]*uNoise").containsMatchIn(gen))
        assertTrue("生成器 SEA_VS 的矩阵注入须紧跟 aSpacing", gen.contains("'in float aSpacing;\\nuniform mat4 projectionMatrix;\\nuniform mat4 viewMatrix;'"))
    }
}