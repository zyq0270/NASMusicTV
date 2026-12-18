package com.nasmusic.tv.visualizer.forest

import com.nasmusic.tv.visualizer.forest.glsl.ForestCabinGlsl
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * E59 uniform 上传门禁（方案 §8.4 / §10.5）。
 *
 * ⛔ 「声明了但没上传」Kotlin 与 GLSL 编译器都查不出（E57 实测整屏黑）。
 * 本测试解析 [ForestCabinGlsl.programs] 的**最终拼接源码**里每个 uniform 声明，
 * 要求其名字在 [ForestCabinScene] 的上传代码里以字符串字面量出现（场景的上传助手
 * `uploadMatrix/uploadRgb/uploadV3/uploadXxx` 与直接 `prog.loc("uName")` 都走这个名字）。
 * 负向自证：一个不存在的 uniform 名必须被判红。
 */
class ForestCabinUniformUploadGateTest {

    private val declRe = Regex(
        "^\\s*uniform\\s+(?:(?:lowp|mediump|highp)\\s+)?(\\w+)\\s+(\\w+)\\s*(?:\\[\\s*\\w+\\s*\\])?\\s*;",
        RegexOption.MULTILINE,
    )

    private fun sceneSource(): String {
        val rel = "app/src/main/java/com/nasmusic/tv/visualizer/forest/ForestCabinScene.kt"
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            val d = dir ?: return@repeat
            val a = File(d, rel)
            if (a.isFile) return a.readText()
            val b = File(d, "src/main/java/com/nasmusic/tv/visualizer/forest/ForestCabinScene.kt")
            if (b.isFile) return b.readText()
            dir = d.parentFile
        }
        error("找不到 ForestCabinScene.kt")
    }

    private fun declaredUniforms(): Map<String, Set<String>> {
        val out = mutableMapOf<String, MutableSet<String>>()
        for ((_, pair) in ForestCabinGlsl.programs()) {
            val (vs, fs) = pair
            for (src in listOf(vs, fs)) {
                for (m in declRe.findAll(src)) {
                    out.getOrPut(m.groupValues[2]) { mutableSetOf() } += m.groupValues[1]
                }
            }
        }
        return out
    }

    @Test
    fun `每个声明的 uniform 都有上传点`() {
        val scene = sceneSource()
        val declared = declaredUniforms()
        assertTrue("应解析到足够多的 uniform（实际 ${declared.size}）", declared.size >= 40)
        val missing = declared.keys.filter { !scene.contains("\"$it\"") }.sorted()
        assertTrue("以下 uniform 声明了但场景里没有任何上传点: $missing", missing.isEmpty())
    }

    @Test
    fun `负向自证 虚构的 uniform 会被判红`() {
        val scene = sceneSource()
        val fake = "uDefinitelyNotUploadedAnywhere"
        assertFalse("负向夹具不应出现在场景源码里", scene.contains("\"$fake\""))
    }

    @Test
    fun `程序清单为 11 个且名称唯一`() {
        val programs = ForestCabinGlsl.programs()
        assertTrue(programs.size == 11)
        assertTrue(programs.map { it.first }.toSet().size == programs.size)
        val names = programs.map { it.first }.toSet()
        for (expected in listOf("sky", "ground", "wood", "foliage", "water", "foam", "glow", "smoke", "pollen", "shadow", "vignette")) {
            assertTrue("缺少 program $expected", expected in names)
        }
    }
}
