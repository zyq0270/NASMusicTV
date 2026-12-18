package com.nasmusic.tv.visualizer.forest

import com.nasmusic.tv.visualizer.forest.glsl.ForestCabinGlsl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 着色器加固门禁（方案 §8.4 / E57 教训）：
 * - 所有 `pow` 底数必须经 `max(..., 0.0)` 或来自已夹底的变量；
 * - 不使用裸 `normalize(`（统一走 `safeNormalize`）；
 * - 天空 / 灯晕不做 ACES（`toneMapped:false`）。
 */
class ForestCabinShaderHardeningGateTest {

    private fun allSources(): List<Pair<String, String>> =
        ForestCabinGlsl.programs().flatMap { (name, pair) -> listOf("$name.vs" to pair.first, "$name.fs" to pair.second) }

    @Test
    fun `所有 shader 不使用裸 normalize`() {
        for ((name, src) in allSources()) {
            val code = stripComments(src)
            assertFalse("$name 不得直接调用 normalize(（请用 safeNormalize）", Regex("""(?<![A-Za-z0-9_])normalize\s*\(""").containsMatchIn(code))
        }
    }

    @Test
    fun `pow 的底数全部经过 max 保护`() {
        for ((name, src) in allSources()) {
            val code = stripComments(src)
            // 允许两种形态：pow(max(...), ...) 或 pow(变量, ...)，其中变量必须在同文件里由 max(...) 赋值
            val guardedVars = Regex("""(?:float|vec3)\s+(\w+)\s*=\s*max\(""").findAll(code).map { it.groupValues[1] }.toSet() +
                Regex("""(\w+)\s*=\s*max\(""").findAll(code).map { it.groupValues[1] }.toSet()
            for (m in Regex("""pow\s*\(\s*([^,]+),""").findAll(code)) {
                val arg = m.groupValues[1].trim()
                val ok = arg.startsWith("max(") || arg in guardedVars
                assertTrue("$name: pow 底数未受保护: `$arg`", ok)
            }
            // 不出现 pow(1.0 - / pow(- / pow(d 等裸表达式
            assertFalse("$name 出现未夹底的 pow(1.0 -", code.contains("pow(1.0 -"))
            assertFalse("$name 出现负底数 pow(-", code.contains("pow(-"))
        }
    }

    @Test
    fun `天空与灯晕不做 ACES`() {
        val sky = ForestCabinGlsl.skyFs(4)
        val glow = ForestCabinGlsl.glowFs()
        // COLOR_LIB 里带 `aces` 的函数定义（未被调用），检查前先把定义块剥掉
        assertFalse("天空 FS 不得调用 aces(", Regex("""(?<![A-Za-z0-9_])aces\s*\(""").containsMatchIn(stripFunc(stripComments(sky), "aces")))
        assertFalse("灯晕 FS 不得调用 aces(", Regex("""(?<![A-Za-z0-9_])aces\s*\(""").containsMatchIn(stripFunc(stripComments(glow), "aces")))
        assertTrue("天空必须走 srgb 编码", stripComments(sky).contains("srgb("))
        assertTrue("灯晕必须走 srgb 编码", stripComments(glow).contains("srgb("))
    }

    @Test
    fun `所有 pow 命中数非零 负向自证`() {
        var powCount = 0
        for ((_, src) in allSources()) {
            powCount += Regex("""pow\s*\(""").findAll(stripComments(src)).count()
        }
        assertTrue("源码里应存在 pow 调用（否则门禁空转）", powCount >= 10)
    }

    @Test
    fun `水面频谱条带使用正向 smoothstep`() {
        val water = ForestCabinGlsl.waterFs(4)
        assertTrue("必须使用 1.0 - smoothstep(0.12, 0.5, cell)", water.contains("1.0 - smoothstep(0.12, 0.5, cell)"))
        assertFalse("不得使用反向 smoothstep(0.5, 0.12, ...)", water.contains("smoothstep(0.5, 0.12"))
    }

    @Test
    fun `fbm 八度以宏前置且随参数变化`() {
        val a = ForestCabinGlsl.skyFs(2)
        val b = ForestCabinGlsl.skyFs(4)
        assertTrue(a.contains("#define FBM_OCT 2"))
        assertTrue(b.contains("#define FBM_OCT 4"))
        val w = ForestCabinGlsl.waterFs(3)
        assertTrue(w.contains("#define FBM_OCT 3"))
    }

    /** 去掉某个函数的定义块（从 `vec3 name(` 到匹配的右花括号）。 */
    private fun stripFunc(src: String, name: String): String {
        val re = Regex("""vec[234]\s+$name\s*\([^)]*\)\s*\{""")
        val m = re.find(src) ?: return src
        var depth = 0
        var end = m.range.last
        for (i in m.range.last until src.length) {
            if (src[i] == '{') depth++
            else if (src[i] == '}') { depth--; if (depth == 0) { end = i; break } }
        }
        return src.removeRange(m.range.first, end)
    }

    private fun stripComments(src: String): String = src.lines().filterNot {
        val t = it.trimStart()
        t.startsWith("//") || t.startsWith("/*") || t.startsWith("*")
    }.joinToString("\n")
}
