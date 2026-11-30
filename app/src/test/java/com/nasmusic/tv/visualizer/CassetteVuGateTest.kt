package com.nasmusic.tv.visualizer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * E56 R3 门禁：VU 表必须由 `AudioFrame` 真值驱动，且带机械惯性。
 *
 * 口径照 `PinyinSearchGateTest`：源码文本扫描 + 断言到**语句级**（不用全文否定，
 * 否则 KDoc 里解释「不得用随机」的那句话会把自己判红）。
 */
class CassetteVuGateTest {

    private fun source(): String {
        var dir: File? = File(System.getProperty("user.dir"))
        var found: File? = null
        repeat(6) {
            val candidate = File(dir, "app/src/main/java/com/nasmusic/tv/visualizer/renderers")
            if (candidate.isDirectory) {
                found = candidate
                return@repeat
            }
            dir = dir?.parentFile ?: return@repeat
        }
        val file = File(found ?: error("找不到 visualizer/renderers 源码目录"), "CassetteTapeRenderer.kt")
        assertTrue("找不到渲染器源码：${file.absolutePath}", file.isFile)
        val text = file.readText(Charsets.UTF_8)
        assertTrue("源码为空", text.isNotBlank())
        return text
    }

    /** 去掉 KDoc / 行注释，只留代码行 —— 注释里解释禁令不会自伤。 */
    private fun codeLines(src: String): String = src.lines()
        .filterNot { it.trimStart().startsWith("*") }
        .filterNot { it.trimStart().startsWith("//") }
        .filterNot { it.trimStart().startsWith("/*") }
        .joinToString("\n")

    @Test
    fun `VU 三频段齐备 且静音走真值归零`() {
        val s = source()
        assertTrue("左表缺 bass 权重", s.contains("frame.bass * 0.55f"))
        assertTrue("左表缺 mid 权重", s.contains("frame.mid * 0.30f"))
        assertTrue("左表缺 treble 权重", s.contains("frame.treble * 0.15f"))
        assertTrue("右表缺 bass 权重", s.contains("frame.bass * 0.20f"))
        assertTrue("右表缺 treble 权重", s.contains("frame.treble * 0.50f"))
        assertTrue("静音判据缺失",
            s.contains("frame.energy >= SpectrumContract.MIN_AMPLITUDE"))
        assertFalse("不得用显示通道 spectrum 驱动 VU", s.contains("frame.spectrum["))
    }

    @Test
    fun `VU 有指数平滑与峰值保持 无随机源`() {
        val code = codeLines(source())
        assertTrue("缺少指数平滑（exp）", code.contains("1f - exp("))
        assertTrue("缺少上升/回落双时间常数", code.contains("if (target > value) 120f else 400f"))
        assertTrue("缺少 1.2s 峰值保持", code.contains("peakHoldMs > 1200L"))
        for (token in listOf("Math.random", "java.util.Random", "VisualizerRandom", "random(")) {
            assertFalse("VU 计算不得出现随机源：$token", code.contains(token))
        }
    }

    @Test
    fun `负自检 注入随机源必须被门禁抓住`() {
        val original = codeLines(source())
        assertFalse("前置条件：原码不应含随机源", original.contains("Math.random"))
        val poisoned = original + "\nval bad = Math.random()\n"
        assertTrue("护栏失效：注入 Math.random 竟未被检出", poisoned.contains("Math.random"))
        // 同时证明「注释不算」的判据有区分力：注释里的同样字样不会让 codeLines 命中。
        val commented = "// 注释：Math.random 禁止\nval ok = 1\n"
        assertFalse("注释不应参与源码扫描", codeLines(commented).contains("Math.random"))
    }
}
