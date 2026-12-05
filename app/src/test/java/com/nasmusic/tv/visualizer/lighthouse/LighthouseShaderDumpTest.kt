package com.nasmusic.tv.visualizer.lighthouse

import com.nasmusic.tv.visualizer.lighthouse.glsl.LighthouseShaderProfile
import com.nasmusic.tv.visualizer.lighthouse.glsl.LighthouseShaders
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 把 11 个 program 的**最终**着色器源码落到磁盘，供离线 GLSL 校验器编译。
 * （原型 8 个 + 弱 GPU 档 [LighthouseShaderProfile.LOW] 的 3 个变体：`skyLow` / `skyHemiLow` / `postLow`，
 * 它们只改 `STEPS` / `LSTEPS` / `BEAM_STEPS` 宏，VS 与原型孪生体相同。）
 *
 * ## 为什么需要它
 *
 * Kotlin 编译**查不出 GLSL 错误**。E57 第一次上真机就是「整屏黑底白块」——
 * 根因是拼接器漏了点东西（`uWaveAmp` / `uTime` / `uNoise` 未声明、mesh FS 没拼
 * `SKY_COMMON`、post 多拼了 `CLOUD_LIB` 导致 `uNoise` 重复声明）⇒ 三个 program 全部
 * 链接失败 ⇒ 什么都没画出来。**这类错误只有真 GL 编译器才报。**
 *
 * 本测试只做「把字符串写出去」，不依赖任何 GL 环境（纯 JVM）⇒ CI 也能跑；
 * 真正的编译校验由 `tools/lighthouse/check_glsl.mjs`（Edge/Chrome + WebGL2）执行。
 *
 * 产物：`<module>/build/lighthouse-shaders/`（含 `manifest.json`）。
 * 用法：`./gradlew.bat testDebugUnitTest --tests "*LighthouseShaderDumpTest"` 后跑
 * `node tools/lighthouse/check_glsl.mjs`。
 */
class LighthouseShaderDumpTest {

    private val programs: List<Triple<String, String, String>> = listOf(
        Triple("sky", LighthouseShaders.fullscreenVs(), LighthouseShaders.sky()),
        Triple("skyHemi", LighthouseShaders.fullscreenVs(), LighthouseShaders.skyHemi()),
        Triple("skyBlit", LighthouseShaders.fullscreenVs(), LighthouseShaders.skyBlit()),
        Triple("sea", LighthouseShaders.seaVs(), LighthouseShaders.seaFs()),
        Triple("mesh", LighthouseShaders.meshVs(), LighthouseShaders.meshFs()),
        Triple("bright", LighthouseShaders.fullscreenVs(), LighthouseShaders.brightFs()),
        Triple("blur", LighthouseShaders.fullscreenVs(), LighthouseShaders.blurFs()),
        Triple("post", LighthouseShaders.fullscreenVs(), LighthouseShaders.post()),
        // 弱 GPU 档：只改步数宏的三个变体，VS / attribute 约定与各自的原型孪生体相同
        Triple("skyLow", LighthouseShaders.fullscreenVs(), LighthouseShaders.sky(LighthouseShaderProfile.LOW)),
        Triple("skyHemiLow", LighthouseShaders.fullscreenVs(), LighthouseShaders.skyHemi(LighthouseShaderProfile.LOW)),
        Triple("postLow", LighthouseShaders.fullscreenVs(), LighthouseShaders.post(LighthouseShaderProfile.LOW)),
    )

    @Test
    fun 导出全部program的最终源码供离线GLSL校验() {
        val outDir = File(System.getProperty("user.dir") ?: ".", "build/lighthouse-shaders")
        outDir.mkdirs()
        val entries = StringBuilder()
        entries.append("{\n  \"programs\": [\n")
        programs.forEachIndexed { i, (name, vs, fs) ->
            File(outDir, "$name.vert.glsl").writeText(vs, Charsets.UTF_8)
            File(outDir, "$name.frag.glsl").writeText(fs, Charsets.UTF_8)
            entries.append("    { \"name\": \"$name\", \"vs\": \"$name.vert.glsl\", \"fs\": \"$name.frag.glsl\" }")
            entries.append(if (i == programs.lastIndex) "\n" else ",\n")
        }
        entries.append("  ]\n}\n")
        File(outDir, "manifest.json").writeText(entries.toString(), Charsets.UTF_8)
        println("[LighthouseShaderDump] 已导出 ${programs.size} 个 program → ${outDir.absolutePath}")
        assertTrue("必须导出 11 个 program（原型 8 + 弱 GPU 档 3）", programs.size == 11)
    }
}
