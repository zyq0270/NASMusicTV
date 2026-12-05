package com.nasmusic.tv.visualizer.lighthouse

import com.nasmusic.tv.visualizer.lighthouse.glsl.LighthouseGlsl
import com.nasmusic.tv.visualizer.lighthouse.glsl.LighthouseShaderProfile
import com.nasmusic.tv.visualizer.lighthouse.glsl.LighthouseShaders
import com.nasmusic.tv.visualizer.lighthouse.glsl.Patch
import com.nasmusic.tv.visualizer.lighthouse.glsl.applyPatches
import com.nasmusic.tv.visualizer.lighthouse.glsl.sanitiseOutput
import kotlin.math.exp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * E57 着色器加固门禁 —— [LighthouseShaders] 在拼接期做的两件事（步数档位 / 数值加固）各钉一组断言。
 * 全部是纯 JVM 的字符串与单精度算术，不依赖 GL 环境。
 *
 * ## 钉的是什么
 *
 * 1. **补丁没有丢、原型没有动**：生成物 `SEA_FS` 原样保留三行 `d2n *= d2n;`；拼接后的 sea 里三行都换成
 *    `max(d2n * d2n, 1e-6)`、原始写法一行不剩。撤掉加固之后，四个片元的正文必须与原型各段按拼接顺序的
 *    原样拼接逐字节相同 —— 加固只能是拼接期的几处补丁。
 * 2. **`lhSane()` 只包该包的**：四个产出 HDR 的片元各恰好一次经 `lhSane` 写 `outColor`、助手恰好声明一份、
 *    助手文本就是安全关键的那一份；纯传播型 program 里没有 `lhSane`。
 * 3. **档位只动宏**：把 `STEPS` / `LSTEPS` / `BEAM_STEPS` 归一之后，PROTOTYPE 与 LOW 的源码逐字相同，
 *    uniform 声明集合相同 ⇒ 场景侧的 uniform 上传代码与档位无关，
 *    [LighthouseUniformUploadGateTest] 对两档都成立。
 * 4. **补丁机制是绊线**：命中 0 次或 ≥ 2 次必须抛 [IllegalStateException] 并报出命中数，恰好 1 次才生效。
 */
class LighthouseShaderHardeningGateTest {

    /** 片元着色器里的一次输出写入（与拼接器同口径）：独占一行，`X` 贪婪取到行内最后一个 `, 1.0);`。 */
    private val outWriteRe = Regex("""(?m)^([ \t]*)outColor = vec4\((.+), 1\.0\);[ \t]*$""")

    /** 整个 `lhSane` 助手函数（从声明到右花括号后的换行）。 */
    private val saneDeclRe = Regex("""(?s)vec3 lhSane\(vec3 c\) \{.*?\}\n""")

    /** 受档位控制的三个宏（`PI` / `SKY_AZ` / `SKY_EL` 不在其中）。 */
    private val stepDefineRe = Regex("""(?m)^#define (STEPS|LSTEPS|BEAM_STEPS) \d+$""")

    private val beamRangeRe = Regex("""(?m)^#define BEAM_RANGE 1400\.0$""")

    private val uniformDeclRe = Regex(
        """uniform\s+(?:(?:lowp|mediump|highp)\s+)?\w+\s+(\w+)\s*(\[\w+\])?\s*;""",
    )

    private val saneDecl = "vec3 lhSane(vec3 c)"

    /** `lhSane()` 助手的逐字文本 —— 安全关键（`isnan` 三目 + 60000 上限），门禁按它逐字对账。 */
    private val saneHelper = """vec3 lhSane(vec3 c) {
  return vec3(
    isnan(c.r) ? 0.0 : clamp(c.r, 0.0, 60000.0),
    isnan(c.g) ? 0.0 : clamp(c.g, 0.0, 60000.0),
    isnan(c.b) ? 0.0 : clamp(c.b, 0.0, 60000.0));
}
"""

    /** `SEA_FS` 三行 GGX 平方的原始写法 ⇒ 夹底后的写法（与拼接器里的补丁逐字对应）。 */
    private val ggxPatches = listOf(
        "d2h *= d2h;" to "d2h = max(d2h * d2h, 1e-6);",
        "d2l *= d2l;" to "d2l = max(d2l * d2l, 1e-6);",
        "d2f *= d2f;" to "d2f = max(d2f * d2f, 1e-6);",
    )

    private val prototype = LighthouseShaderProfile.PROTOTYPE
    private val low = LighthouseShaderProfile.LOW

    // ── 1. 补丁没有丢、原型没有动 ────────────────────────────────────────

    @Test
    fun `generated SEA_FS keeps the raw GGX lines and the assembled sea carries all three patches`() {
        val sea = LighthouseShaders.seaFs()
        for ((raw, patched) in ggxPatches) {
            assertEquals("生成物 SEA_FS 必须原样保留 `$raw`（原型文本不动）", 1, count(LighthouseGlsl.SEA_FS, raw))
            assertEquals("拼接后的 sea 不得残留 `$raw`", 0, count(sea, raw))
            assertEquals("拼接后的 sea 必须恰好带一行 `$patched`", 1, count(sea, patched))
        }
        assertFalse(
            "夹底补丁只许在拼接期出现，不许写回生成物",
            LighthouseGlsl.SEA_FS.contains("max(d2h * d2h") || LighthouseGlsl.SEA_FS.contains("1e-6"),
        )
    }

    @Test
    fun `undoing the hardening yields the prototype chunks byte-identical`() {
        for ((name, pair) in hdrPrograms()) {
            val (src, rawAssembly) = pair
            val helper = saneDeclRe.findAll(src).toList()
            assertEquals("$name: lhSane 助手必须恰好声明一次", 1, helper.size)
            assertEquals("$name: lhSane 助手的文本必须是安全关键的那一份", saneHelper, helper.single().value)
            var undone = saneDeclRe.replace(src, "")
            val expr = outExpr(undone)
            assertTrue("$name: 输出必须经 lhSane：$expr", expr.startsWith("lhSane(") && expr.endsWith(")"))
            undone = outWriteRe.replace(undone) { m ->
                val inner = m.groupValues[2].removePrefix("lhSane(").removeSuffix(")")
                "${m.groupValues[1]}outColor = vec4($inner, 1.0);"
            }
            if (name == "sea") {
                undone = applyPatches(undone, ggxPatches.map { (raw, patched) -> Patch("undo $raw", patched, raw) })
            }
            assertTrue("$name: 撤掉加固后必须以原型各段的原样拼接结尾", undone.endsWith(rawAssembly))
        }
    }

    // ── 2. lhSane 只包该包的 ──────────────────────────────────────────────

    @Test
    fun `HDR shaders write outColor through lhSane exactly once and declare the helper once`() {
        for ((name, pair) in hdrPrograms()) {
            val src = pair.first
            assertEquals("$name: `outColor = vec4(` 必须恰好出现一次", 1, count(src, "outColor = vec4("))
            assertEquals("$name: 唯一一次输出必须经 lhSane", 1, count(src, "outColor = vec4(lhSane("))
            assertEquals("$name: `lhSane(` 只应出现两次（声明 + 使用）", 2, count(src, "lhSane("))
            for (ch in listOf("r", "g", "b")) {
                assertTrue(
                    "$name: $ch 通道必须是 isnan 三目",
                    "isnan(c.$ch) ? 0.0 : clamp(c.$ch, 0.0, 60000.0)" in src,
                )
            }
            // GLSL 函数先声明后使用：助手必须排在 main 之前
            assertTrue("$name: lhSane 必须先于 main 声明", src.indexOf(saneDecl) < src.indexOf("void main()"))
        }
    }

    @Test
    fun `pure propagators keep a bare outColor write and contain no lhSane`() {
        val propagators = mapOf(
            "skyBlit" to (LighthouseShaders.skyBlit() to LighthouseGlsl.SKY_BLIT_FS),
            "bright" to (LighthouseShaders.brightFs() to LighthouseGlsl.BRIGHT_FS),
            "blur" to (LighthouseShaders.blurFs() to LighthouseGlsl.BLUR_FS),
            "post" to (LighthouseShaders.post(prototype) to LighthouseGlsl.POST_FS),
            "postLow" to (LighthouseShaders.post(low) to LighthouseGlsl.POST_FS),
        )
        for ((name, pair) in propagators) {
            val (src, raw) = pair
            assertFalse("$name 是纯传播型，不该包 lhSane", "lhSane" in src)
            assertEquals("$name: outColor 必须恰好写一次", 1, outWriteRe.findAll(src).count())
            assertEquals("$name: 输出表达式必须原样", outExpr(raw), outExpr(src))
        }
    }

    // ── 3. 档位只动宏 ────────────────────────────────────────────────────

    @Test
    fun `profiles only change the step defines`() {
        // 缺省参数就是 PROTOTYPE ⇒ 既有调用点源码兼容
        assertEquals(LighthouseShaders.sky(prototype), LighthouseShaders.sky())
        assertEquals(LighthouseShaders.skyHemi(prototype), LighthouseShaders.skyHemi())
        assertEquals(LighthouseShaders.post(prototype), LighthouseShaders.post())

        for ((name, hi, lo) in profilePairs()) {
            assertEquals(
                "$name: 归一 STEPS / LSTEPS / BEAM_STEPS 之后两档源码必须逐字相同",
                stepDefineRe.replace(hi) { "#define ${it.groupValues[1]} <n>" },
                stepDefineRe.replace(lo) { "#define ${it.groupValues[1]} <n>" },
            )
        }

        // PROTOTYPE = 原型逐字值；LOW = 弱 GPU 档的既定值（不是「恰好相等」或「宏没写」）
        val expect = listOf(
            Triple("sky/PROTOTYPE", LighthouseShaders.sky(prototype), 44 to 4),
            Triple("sky/LOW", LighthouseShaders.sky(low), 16 to 4),
            Triple("skyHemi/PROTOTYPE", LighthouseShaders.skyHemi(prototype), 28 to 3),
            Triple("skyHemi/LOW", LighthouseShaders.skyHemi(low), 10 to 3),
        )
        for ((label, src, steps) in expect) {
            assertEquals("$label STEPS", steps.first, define(src, "STEPS"))
            assertEquals("$label LSTEPS", steps.second, define(src, "LSTEPS"))
        }
        assertEquals(24, define(LighthouseShaders.post(prototype), "BEAM_STEPS"))
        assertEquals(8, define(LighthouseShaders.post(low), "BEAM_STEPS"))
        for (src in listOf(LighthouseShaders.post(prototype), LighthouseShaders.post(low))) {
            assertTrue("`BEAM_RANGE` 不属于档位，恒为 1400.0", beamRangeRe.containsMatchIn(src))
        }
    }

    @Test
    fun `LOW cuts the primary march steps and the beam but keeps the prototype light steps`() {
        assertEquals(listOf(44, 4, 28, 3, 24), knobs(prototype))
        assertEquals(listOf(16, 4, 10, 3, 8), knobs(low))
        val names = listOf("skySteps", "skyLightSteps", "hemiSteps", "hemiLightSteps", "beamSteps")
        for (p in LighthouseShaderProfile.entries) {
            knobs(p).forEachIndexed { i, v ->
                assertTrue("${p.name}.${names[i]} 必须 ≥ 1（0 步会让步进循环整体消失）", v >= 1)
            }
        }
        // 主步数（两处光线步进 + 光束）严格更省
        for (i in listOf(0, 2, 4)) {
            assertTrue("LOW.${names[i]} 必须严格小于 PROTOTYPE", knobs(low)[i] < knobs(prototype)[i])
        }
        // 光照步数保持原型值：减它会让暴风雨夜整体变亮（云的自阴影变浅）—— 那是调系数，不是降采样
        for (i in listOf(1, 3)) {
            assertEquals("LOW.${names[i]} 必须等于 PROTOTYPE", knobs(prototype)[i], knobs(low)[i])
        }
    }

    @Test
    fun `uniform declaration sets are identical for both profiles`() {
        for ((name, hi, lo) in profilePairs()) {
            val hiUniforms = uniforms(hi)
            assertEquals("$name: 两档的 uniform 声明集合必须相同", hiUniforms, uniforms(lo))
            assertTrue("$name: 断言不能是空的", hiUniforms.isNotEmpty())
        }
        assertTrue(uniforms(LighthouseShaders.sky(low)).contains("uniform sampler3D uNoise;"))
        assertTrue(uniforms(LighthouseShaders.post(low)).contains("uniform vec3 uLampPos;"))
    }

    // ── 4. 补丁机制是绊线 ────────────────────────────────────────────────

    @Test
    fun `applyPatches applies a patch that matches exactly once and trips otherwise`() {
        assertEquals("a B a", applyPatches("a b a", listOf(Patch("b-to-B", "b", "B"))))
        // 不重叠计数："aaa" 里 "aa" 只命中 1 次（不是 2 次），也只换掉开头那两个字符
        assertEquals("Ba", applyPatches("aaa", listOf(Patch("aa", "aa", "B"))))
        // 顺序生效：后一条补丁看见的是前一条打完的结果
        assertEquals(
            "c",
            applyPatches("a b", listOf(Patch("a-to-ab", "a", "ab"), Patch("ab-b-to-c", "ab b", "c"))),
        )
        // 只改命中的那一处，其余原样
        assertEquals("x = 1;\ny = 2;\n", applyPatches("x = 0;\ny = 2;\n", listOf(Patch("x", "x = 0;", "x = 1;"))))

        for ((hits, src) in listOf(0 to "x x", 2 to "needle needle", 3 to "needle needle needle")) {
            val e = assertThrows(IllegalStateException::class.java) {
                applyPatches(src, listOf(Patch("demo-patch", "needle", "x")))
            }
            assertTrue("消息必须带补丁名：${e.message}", e.message.orEmpty().contains("demo-patch"))
            assertTrue("消息必须带命中数 $hits：${e.message}", e.message.orEmpty().contains("实际命中 $hits 次"))
        }
        val empty = assertThrows(IllegalStateException::class.java) {
            applyPatches("abc", listOf(Patch("empty-from", "", "x")))
        }
        assertTrue("空匹配串必须被挡下：${empty.message}", empty.message.orEmpty().contains("empty-from"))
    }

    @Test
    fun `sanitiseOutput keeps nested expressions verbatim and trips on zero or two writes`() {
        val helper = "vec3 lhSane(vec3 c) { return c; }\n"
        val main = "void main() {\n"
        // 嵌套的 `, 1.0)`：表达式必须贪婪取到行内**最后一个** `, 1.0);`，缩进原样保留
        val write = "  outColor = vec4(renderSky(rd, 0.2 + f(x, 1.0), 1.0), 1.0);\n"
        val wrapped = "  outColor = vec4(lhSane(renderSky(rd, 0.2 + f(x, 1.0), 1.0)), 1.0);\n"
        assertEquals("$helper$main$wrapped}\n", sanitiseOutput("demo", "$helper$main$write}\n"))
        val twoWrites = "  outColor = vec4(a, 1.0);\n  outColor = vec4(b, 1.0);\n"
        for ((writes, src) in listOf(0 to "$helper${main}c; }\n", 2 to "$helper${main}${twoWrites}}\n")) {
            val e = assertThrows(IllegalStateException::class.java) { sanitiseOutput("demo", src) }
            assertTrue("消息必须带着色器名：${e.message}", e.message.orEmpty().contains("demo"))
            assertTrue(
                "消息必须报出实际行数 $writes：${e.message}",
                e.message.orEmpty().contains("实际 $writes 行"),
            )
        }
        // 没注入助手就包 ⇒ GLSL 未声明错误（编译期查不出），必须在拼接期拦下
        val bare = assertThrows(IllegalStateException::class.java) {
            sanitiseOutput("demo", "void main() {\n  outColor = vec4(c, 1.0);\n}\n")
        }
        assertTrue("消息必须点名 lhSane：${bare.message}", bare.message.orEmpty().contains("lhSane"))
    }

    @Test
    fun `GGX clamp floor turns the 0 over 0 into an exact zero`() {
        val pi = 3.14159265359f
        for (a2 in listOf(0.0009f, 0.0049f, 0.1f, 0.5f, 2f)) {
            assertTrue("原始写法在 d2 = 0 处必须产生 NaN（黑块的种子）：a2=$a2", ggx(0f, a2, pi).isNaN())
            assertEquals("夹底后必须是精确的 0：a2=$a2", 0f, ggx(1e-6f, a2, pi), 0f)
            assertEquals("波瓣在 d2 = 1e-3 处仍是 0 ⇒ 夹底不可见：a2=$a2", 0f, ggx(1e-3f, a2, pi), 0f)
        }
        assertTrue("波瓣在正中显著非零（确认公式没抄错）", ggx(1f, 0.0009f, pi) > 1f)
    }

    // ── 工具 ────────────────────────────────────────────────────────────

    /** 不重叠的字面命中次数。 */
    private fun count(src: String, needle: String): Int {
        var hits = 0
        var at = src.indexOf(needle)
        while (at >= 0) {
            hits++
            at = src.indexOf(needle, at + needle.length)
        }
        return hits
    }

    private fun uniforms(src: String): Set<String> = uniformDeclRe.findAll(src).map { it.value }.toSet()

    /** 读 `#define <macro> <n>` 的 n；该宏必须恰好定义一次。 */
    private fun define(src: String, macro: String): Int {
        val defines = Regex("""(?m)^#define $macro (\d+)$""").findAll(src).toList()
        assertEquals("`#define $macro n` 必须恰好出现一次", 1, defines.size)
        return defines.single().groupValues[1].toInt()
    }

    /** 片元源码里唯一一次 `outColor` 写入的表达式 `X`。 */
    private fun outExpr(src: String): String = outWriteRe.findAll(src).single().groupValues[2]

    private fun knobs(p: LighthouseShaderProfile): List<Int> = listOf(
        p.skySteps,
        p.skyLightSteps,
        p.hemiSteps,
        p.hemiLightSteps,
        p.beamSteps,
    )

    /** 三个带档位的 builder：名字 → (PROTOTYPE 源码, LOW 源码)。 */
    private fun profilePairs(): List<Triple<String, String, String>> = listOf(
        Triple("sky", LighthouseShaders.sky(prototype), LighthouseShaders.sky(low)),
        Triple("skyHemi", LighthouseShaders.skyHemi(prototype), LighthouseShaders.skyHemi(low)),
        Triple("post", LighthouseShaders.post(prototype), LighthouseShaders.post(low)),
    )

    /** 产出 HDR 的四个 program：名字 → (最终源码, 原型各段按拼接顺序的原样拼接)。 */
    private fun hdrPrograms(): Map<String, Pair<String, String>> {
        val g = LighthouseGlsl
        val seaRaw = g.SKY_COMMON +
            "uniform float uWaveAmp;\nuniform sampler3D uNoise;\n" +
            g.WAVE_LIB +
            g.SEA_FS
        return mapOf(
            "sky" to (LighthouseShaders.sky() to (g.SKY_COMMON + g.CLOUD_LIB + g.SKY_FS)),
            "skyHemi" to (LighthouseShaders.skyHemi() to (g.SKY_COMMON + g.CLOUD_LIB + g.SKY_HEMI_FS)),
            "sea" to (LighthouseShaders.seaFs() to seaRaw),
            "mesh" to (LighthouseShaders.meshFs() to (g.SKY_COMMON + "uniform sampler3D uNoise;\n" + g.MESH_FS)),
        )
    }

    /**
     * `SEA_FS` 的 GGX 高光项（单精度，与 GPU 同为 IEEE 754）；`d2` = `dot(N, H)` 夹正后的平方。
     * 对 `a2 ≥ 0.0009`（`a2 = 0.0009 + …` 的下界），波瓣在 `d2 ≤ 1e-3` 内对所有被测 `a2` 都已经下溢成
     * 精确的 0 ⇒ 把分母夹到 1e-6 不改变任何可见值，只是把 `0 / 0` 变成 `0 / ε` = 0。
     */
    private fun ggx(d2: Float, a2: Float, pi: Float): Float {
        val below = pi * a2 * d2 * d2
        return exp(-(1f - d2) / (a2 * d2)) / below
    }
}
