package com.nasmusic.tv.visualizer.lighthouse

import com.nasmusic.tv.testutil.SourceText
import com.nasmusic.tv.visualizer.lighthouse.glsl.LighthouseShaders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * E57 uniform 上传门禁 —— 下面两类错 **Kotlin 编译器与 GLSL 离线编译都查不出**：
 *
 * 1. **类型不匹配**：`glUniform4f` 写进 `uniform vec2` ⇒ GL 只置错误标志（INVALID_OPERATION）、
 *    不抛异常，uniform 保持初始值。真实事故（2026-12-05）：`uSkyRect` 被写成 4f ⇒ 保持 (0,0)
 *    ⇒ SKY_FS 的 `ndc.y = mix(0, 0, y)` 恒为 0 ⇒ 天空纹理 111 行全是同一条**朝下**的射线
 *    ⇒ `if (rd.y < 0.0008) return sky;` 直接返回 ⇒ **从没渲染过一朵云**、也永远没有日盘。
 *    真机追了六轮（mip 层级 / 驱动常量折叠 / 云遮挡 / 噪声体 …）才由 `glGetUniformfv` 读回定位。
 * 2. **声明了但从未上传**：uniform 保持 0（第二轮的海面投影/视图矩阵、天空的灯束/雨都曾这样漏过）。
 *
 * 本测试把 [LighthouseGlScene] 源码里每一条 `glUniform*` 调用，与各 program 的**最终拼接源码**
 * （[LighthouseShaders]，即真机编译的那一份）里声明的类型逐条对账，并要求每个声明过的 uniform
 * 至少被上传一次（白名单除外）。经助手转发的上传（`uploadDrift(prog, "名字", …)` /
 * `uploadMatrix(prog, "名字", …)` 体内写的是 `loc(name)` 变量）按助手**体内实际使用的 glUniform
 * 尺寸**纳入同一套对账。
 *
 * ⛔ 离线 harness 是「照着色器声明」手写的，和 Kotlin 上传代码不是同一份数据源——所以 harness
 *    能出图并不代表真机能；只有本测试在对账真机走的那条路。
 */
class LighthouseUniformUploadGateTest {

    private val declRe = Regex(
        "^\\s*uniform\\s+(?:(?:lowp|mediump|highp)\\s+)?(\\w+)\\s+(\\w+)\\s*(?:\\[\\s*\\w+\\s*\\])?\\s*;",
        RegexOption.MULTILINE,
    )
    private val callRe = Regex("glUniform(\\d)(f|fv|i|iv)\\(\\s*(?:\\w+\\.)?loc\\(\"(\\w+)(?:\\[\\d+\\])?\"\\)")
    private val matRe = Regex("glUniformMatrix(\\d)fv\\(\\s*(?:\\w+\\.)?loc\\(\"(\\w+)\"\\)")
    private val driftCallRe = Regex("uploadDrift\\(\\s*\\w+\\s*,\\s*\"(\\w+)\"")
    private val helperBodyCallRe = Regex("glUniform(\\d)[fi]v?\\(\\s*\\w+\\.loc\\(name\\)")
    private val matrixHelperCallRe = Regex("uploadMatrix\\(\\s*(?:\\w+\\s*,\\s*)?\"(\\w+)\"")
    private val helperMatrixBodyCallRe = Regex("glUniformMatrix(\\d)fv\\(\\s*(?:\\w+\\.)?loc\\(name\\)")

    private val floatComponents = mapOf("float" to 1, "vec2" to 2, "vec3" to 3, "vec4" to 4)

    /**
     * 声明了但有意不上传的 uniform。
     * `uWind`：原型每帧都写 `h.uWind.value = Ue`，但 14 段着色器里**没有任何一处读它** ⇒ 链接后不活跃。
     */
    private val neverUploaded = setOf("uWind")

    private fun sources(): List<Pair<String, String>> = listOf(
        "sky" to LighthouseShaders.sky(),
        "skyHemi" to LighthouseShaders.skyHemi(),
        "skyBlit" to LighthouseShaders.skyBlit(),
        "sea" to LighthouseShaders.seaFs(),
        "seaVs" to LighthouseShaders.seaVs(),
        "mesh" to LighthouseShaders.meshFs(),
        "meshVs" to LighthouseShaders.meshVs(),
        "bright" to LighthouseShaders.brightFs(),
        "blur" to LighthouseShaders.blurFs(),
        "post" to LighthouseShaders.post(),
        "fullscreenVs" to LighthouseShaders.fullscreenVs(),
    )

    private fun declaredTypes(): Map<String, Set<String>> {
        val out = mutableMapOf<String, MutableSet<String>>()
        for ((_, src) in sources()) {
            for (m in declRe.findAll(src)) {
                out.getOrPut(m.groupValues[2]) { mutableSetOf() } += m.groupValues[1]
            }
        }
        return out
    }

    private fun sceneSource(): String {
        val rel = "src/main/java/com/nasmusic/tv/visualizer/lighthouse/LighthouseGlScene.kt"
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        repeat(6) {
            val direct = File(dir, rel)
            if (direct.isFile) return direct.readText()
            val inApp = File(dir, "app/$rel")
            if (inApp.isFile) return inApp.readText()
            dir = dir?.parentFile
        }
        error("LighthouseGlScene.kt not found from ${System.getProperty("user.dir")}")
    }

    /**
     * 经 `uploadDrift(prog, "名字", …)` 转发的上传：名字 → 助手体内实际使用的 glUniform 分量数。
     * 助手体内只允许出现**一种**尺寸的 `glUniformN?(prog.loc(name), …)`（三种偏移都是 vec3）。
     */
    private fun helperUploads(src: String): Map<String, Int> {
        val bodyStart = src.indexOf("private fun uploadDrift(")
        assertTrue("uploadDrift 助手不存在（若改名/内联，请同步本门禁）", bodyStart >= 0)
        val nextFn = src.indexOf("\n    private fun ", bodyStart + 1)
        val body = src.substring(bodyStart, if (nextFn < 0) src.length else nextFn)
        val sizes = helperBodyCallRe.findAll(body).map { it.groupValues[1].toInt() }.toSet()
        assertEquals(
            "uploadDrift 体内必须恰好是一种 glUniform 尺寸（实际 $sizes）",
            1,
            sizes.size,
        )
        val n = sizes.first()
        val names = driftCallRe.findAll(src).map { it.groupValues[1] }.toList()
        assertTrue("uploadDrift 应至少被调用一次", names.isNotEmpty())
        return names.associateWith { n }
    }

    /**
     * 经 `uploadMatrix(prog, "名字", …)` 转发的矩阵上传：名字 → 助手体内实际使用的矩阵维数。
     * V01 用该助手复用直接缓冲区，门禁不能因此漏掉投影 / 视图 / 模型矩阵。
     */
    private fun matrixHelperUploads(src: String): Map<String, Int> {
        assertTrue("uploadMatrix 助手不存在（若改名/内联，请同步本门禁）", src.contains("fun uploadMatrix("))
        val sizes = helperMatrixBodyCallRe.findAll(src).map { it.groupValues[1].toInt() }.toSet()
        assertEquals(
            "uploadMatrix 体内必须恰好是一种 glUniformMatrix 尺寸（实际 $sizes）",
            1,
            sizes.size,
        )
        val n = sizes.first()
        val names = matrixHelperCallRe.findAll(src).map { it.groupValues[1] }.toList()
        assertTrue("uploadMatrix 应至少被调用一次", names.isNotEmpty())
        return names.associateWith { n }
    }

    @Test
    fun `every glUniform call matches the declared uniform type`() {
        val declared = declaredTypes()
        val src = sceneSource()
        val problems = mutableListOf<String>()
        val seen = mutableSetOf<Triple<Int, String, String>>()
        for (m in callRe.findAll(src)) {
            val n = m.groupValues[1].toInt()
            val suffix = m.groupValues[2]
            val name = m.groupValues[3]
            if (!seen.add(Triple(n, suffix, name))) continue
            val types = declared[name]
            if (types == null) {
                problems += "$name: glUniform${n}${suffix} but not declared in any program"
                continue
            }
            for (t in types) {
                val ok = when (suffix) {
                    "f", "fv" -> floatComponents[t] == n
                    "i", "iv" -> t == "int" || t.startsWith("sampler")
                    else -> false
                }
                if (!ok) problems += "$name: glUniform${n}${suffix} but declared $t"
            }
        }
        for ((name, n) in helperUploads(src)) {
            val types = declared[name]
            if (types == null) problems += "$name: uploadDrift forwards glUniform${n}f but not declared"
            else if (types.none { floatComponents[it] == n }) {
                problems += "$name: uploadDrift forwards glUniform${n}f but declared $types"
            }
        }
        for ((name, n) in matrixHelperUploads(src)) {
            val types = declared[name]
            if (types == null) problems += "$name: uploadMatrix forwards glUniformMatrix${n}fv but not declared"
            else if ("mat$n" !in types) problems += "$name: uploadMatrix forwards glUniformMatrix${n}fv but declared $types"
        }
        for (m in matRe.findAll(src)) {
            val n = m.groupValues[1]
            val name = m.groupValues[2]
            val types = declared[name]
            if (types == null) problems += "$name: glUniformMatrix${n}fv but not declared"
            else if ("mat$n" !in types) problems += "$name: glUniformMatrix${n}fv but declared $types"
        }
        assertTrue(
            "uniform 上传类型与着色器声明不一致（GL 会静默拒绝该次上传）：\n" + problems.joinToString("\n"),
            problems.isEmpty(),
        )
    }

    @Test
    fun `every declared uniform is uploaded at least once`() {
        val src = sceneSource()
        val uploaded = mutableSetOf<String>()
        for (m in callRe.findAll(src)) uploaded += m.groupValues[3]
        for (m in matRe.findAll(src)) uploaded += m.groupValues[2]
        uploaded += helperUploads(src).keys
        uploaded += matrixHelperUploads(src).keys
        val missing = declaredTypes().keys
            .filter { it !in uploaded && it !in neverUploaded }
            .sorted()
        assertTrue(
            "着色器里声明了、但场景从未上传的 uniform（真机上恒为 0）：$missing。" +
                "若是有意不上传，请写进 neverUploaded 并说明理由。",
            missing.isEmpty(),
        )
    }

    /**
     * 直接缓冲区必须显式 `order(nativeOrder())`。
     *
     * `ByteBuffer.allocateDirect(...).asFloatBuffer()` 默认 **BIG_ENDIAN**；而
     * `glUniformMatrix4fv(…, FloatBuffer)` 的 JNI 把直接缓冲区**原始地址**交给 native
     * （不做字节序转换）⇒ 小端 ARM 上读到的是字节颠倒的 float。真实事故（2026-12-20 手机反馈
     * 「海面和灯塔无法显示」）：V01 复用直接缓冲区漏了 `.order(nativeOrder())` ⇒ 投影 / 视图 /
     * 模型矩阵全成垃圾 ⇒ 海面与灯塔顶点全部退化，只剩天空背板与 post（全屏三角形不走矩阵）。
     */
    @Test
    fun `direct buffers must declare native byte order`() {
        // L7（2026-12-20 审查）：同类事故对任何 GLES 场景都成立（这次只是灯塔先撞上），
        // 门禁从「只扫灯塔一个文件」扩到 `visualizer/**` 全部 Kotlin 源。
        val dirs = repoVisualizerDirs()
        assertTrue("找不到 visualizer 源码目录（user.dir=${File("").absolutePath}）", dirs.isNotEmpty())
        val files = dirs.flatMap { dir ->
            dir.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.toList()
        }
        assertTrue("visualizer/** 下应有 Kotlin 源（门槛可能已过期）", files.isNotEmpty())
        var allocateDirectHits = 0
        val bad = files.flatMap { f ->
            // B1（2026-12-20 全量复审）：必须先剥注释。提醒式注释 `// 记得 order(nativeOrder())`
            // 落在扫描窗口内会让缺 order 的代码假通过 —— 这正是 d866744 修复的真实事故形态。
            val src = SourceText.stripComments(f.readText())
            allocateDirectHits += countOccurrences(src, "allocateDirect(")
            missingByteOrder(src).map { snippet -> "${f.name}: $snippet" }
        }
        assertTrue(
            "visualizer/** 下未发现 allocateDirect(...)：扫描门槛可能已过期或被改名绕过",
            allocateDirectHits > 0,
        )
        assertTrue(
            "直接缓冲区缺少 .order(ByteOrder.nativeOrder())（glUniform*/glBufferData 的 JNI 按原始字节读 ⇒ 数值字节颠倒）：\n" +
                bad.joinToString("\n"),
            bad.isEmpty(),
        )
        // 负向自证：与正向**同一谓词**（B1：旧实现正向用 200 字符窗口、负向用「到串尾」，口径不一）
        val negative = "val b = ByteBuffer.allocateDirect(16).asFloatBuffer()"
        assertTrue(
            "负向自证失败：缺 nativeOrder 的样本未被识别",
            missingByteOrder(negative).isNotEmpty(),
        )
        // 注释陷阱：代码缺 order，注释里写了 nativeOrder ⇒ 仍必须判红
        val commentTrap =
            "val b = ByteBuffer.allocateDirect(16).asFloatBuffer() // 记得 order(nativeOrder())"
        assertTrue(
            "负向自证失败：注释中的 nativeOrder 让缺 order 的样本假通过",
            missingByteOrder(commentTrap).isNotEmpty(),
        )
        // 正向样本：真的写了 order 不得误红
        val positive =
            "val b = ByteBuffer.allocateDirect(16).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()"
        assertTrue("正向样本被误判：${missingByteOrder(positive)}", missingByteOrder(positive).isEmpty())
    }

    /**
     * 单一谓词（B1）：返回「缺 `.order(...nativeOrder()...)` 的 allocateDirect 语句」片段。
     *
     * ⚠️ 正向扫描、负向自证、正向样本三条断言共用本函数，避免旧实现那种「正负向喂不同谓词」的假通过。
     * 传入原始源码即可：本函数先 [SourceText.stripComments] 再判定。
     */
    private fun missingByteOrder(src: String): List<String> {
        // ⚠️ 谓词内部自己剥注释：正向扫描、负向自证、注释陷阱样本都喂**原始源码**，
        // 三条断言口径才能真正一致（否则注释陷阱样本仍会假通过）。
        val code = SourceText.stripComments(src)
        val hits = mutableListOf<String>()
        var idx = code.indexOf("allocateDirect(")
        while (idx >= 0) {
            val statement = allocateDirectStatement(code, idx)
            if (!statement.contains("nativeOrder")) {
                hits += statement.lineSequence().firstOrNull()?.trim().orEmpty()
            }
            idx = code.indexOf("allocateDirect(", idx + 1)
        }
        return hits
    }

    /**
     * 取 `allocateDirect(` 起的那条语句：链式调用常跨行（`.order(...)` 在下一行），
     * 因此一直取到「换行后首个非空白字符不是 `.`」处，上限 400 字符。
     */
    private fun allocateDirectStatement(code: String, start: Int): String {
        var i = start
        val limit = (start + 400).coerceAtMost(code.length)
        while (i < limit) {
            if (code[i] == '\n') {
                var j = i + 1
                while (j < code.length && (code[j] == ' ' || code[j] == '\t')) j++
                if (j >= code.length || code[j] != '.') return code.substring(start, i)
            }
            i++
        }
        return code.substring(start, limit)
    }

    private fun countOccurrences(src: String, token: String): Int {
        var count = 0
        var idx = src.indexOf(token)
        while (idx >= 0) {
            count++
            idx = src.indexOf(token, idx + 1)
        }
        return count
    }

    private fun repoVisualizerDirs(): List<File> {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (true) {
            val d = dir ?: break
            val a = File(d, "app/src/main/java/com/nasmusic/tv/visualizer")
            if (a.isDirectory) return listOf(a)
            val b = File(d, "src/main/java/com/nasmusic/tv/visualizer")
            if (b.isDirectory) return listOf(b)
            dir = d.parentFile
        }
        return emptyList()
    }

    @Test
    fun `uSkyRect regression - must be uploaded as vec2`() {
        val src = sceneSource()
        assertFalse(
            "uSkyRect 是 uniform vec2，不能用 glUniform4f（会被 GL 静默拒绝 ⇒ 保持 (0,0) ⇒ 无云无日盘）",
            src.contains("glUniform4f(prog.loc(\"uSkyRect\")"),
        )
        assertTrue(src.contains("glUniform2f(prog.loc(\"uSkyRect\")"))
    }
}
