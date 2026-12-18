package com.nasmusic.tv.visualizer.forest

import com.nasmusic.tv.visualizer.forest.glsl.ForestCabinGlsl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 导出 11 个 program 的最终源码到 `app/build/forest-shaders/`，供离线 GLSL 校验器
 * （`node tools/forest/check_glsl.mjs`，WebGL2 真编译器）编译。
 */
class ForestCabinShaderDumpTest {

    @Test
    fun `导出全部 program 的最终源码`() {
        val outDir = File(System.getProperty("user.dir") ?: ".", "build/forest-shaders")
        outDir.mkdirs()
        val programs = ForestCabinGlsl.programs()
        assertEquals(11, programs.size)
        val manifest = StringBuilder("{\n  \"programs\": [\n")
        programs.forEachIndexed { i, (name, pair) ->
            val (vs, fs) = pair
            File(outDir, "$name.vert.glsl").writeText(vs, Charsets.UTF_8)
            File(outDir, "$name.frag.glsl").writeText(fs, Charsets.UTF_8)
            manifest.append("    { \"name\": \"$name\", \"vs\": \"$name.vert.glsl\", \"fs\": \"$name.frag.glsl\" }")
            manifest.append(if (i == programs.lastIndex) "\n" else ",\n")
        }
        manifest.append("  ]\n}\n")
        File(outDir, "manifest.json").writeText(manifest.toString(), Charsets.UTF_8)
        assertTrue(outDir.isDirectory)
    }

    @Test
    fun `每个 program 都以 version 300 es 开头且片元声明 outColor`() {
        for ((name, pair) in ForestCabinGlsl.programs()) {
            val (vs, fs) = pair
            assertTrue("$name VS 必须以 #version 300 es 开头", vs.startsWith("#version 300 es\n"))
            assertTrue("$name FS 必须以 #version 300 es 开头", fs.startsWith("#version 300 es\n"))
            assertTrue("$name FS 必须声明 outColor", fs.contains("out vec4 outColor;"))
        }
    }
}
