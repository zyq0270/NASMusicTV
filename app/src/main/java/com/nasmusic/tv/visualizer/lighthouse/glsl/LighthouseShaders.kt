package com.nasmusic.tv.visualizer.lighthouse.glsl

/**
 * 着色器拼接器（方案 §7.1 表尾的 8 个 program）—— **手写**，与 [LighthouseGlsl] 的生成产物分开，
 * 这样 `gen_glsl.js` 重跑时不会覆盖拼装逻辑。
 *
 * ## 三条不可省的顺序
 *
 * 1. `#version 300 es` 必须是**第一行**（前面连注释、空行都不行）。
 * 2. 精度声明紧随 `#version`：片元着色器的 `float` 没有默认精度，不声明直接编译报错。
 * 3. `out vec4 outColor;` 在片元**所有段之前**（原型 8 处 `gl_FragColor` 已改写为它）。
 *
 * ## 宏为什么由这里前置
 *
 * 原型靠 three.js 的 `ShaderMaterial.defines` 注入 `NW` / `STEPS` / `LSTEPS` / `BEAM_STEPS` /
 * `BEAM_RANGE`，源码里一个 `#define` 都没有（实测：14 段里只有 `PI` / `SKY_AZ` / `SKY_EL` 三个宏）。
 * ⇒ 移植后必须由 Kotlin 侧在拼接时补上，⛔ 不能写进 `LighthouseGlsl` 的常量里（那是原文）。
 *
 * ## E57 追加的两处加固 —— 只发生在拼接期，[LighthouseGlsl] 的原型文本一个字节不动
 *
 * 1. **步数档位**（[LighthouseShaderProfile]）：所有者的老电视（PowerVR G6110）是**纹理采样受限**的
 *    （帧耗时 ≈ `texture()` 调用次数），只降像素数不够 ⇒ `sky` / `skyHemi` / `post` 接受一个档位，
 *    只改 `STEPS` / `LSTEPS` / `BEAM_STEPS` 宏（`BEAM_RANGE` 恒 1400.0，两档的 uniform 集合相同）；
 *    缺省 [LighthouseShaderProfile.PROTOTYPE] = 原型逐字值 ⇒ 既有调用点源码兼容。
 * 2. **数值加固**（电视夜间「黑块」的修复；2026-12-05 用真海面着色器在无头 WebGL 复现定位）：
 *    `SEA_FS` 的三个 GGX 高光项在 `dot(N, H) ≤ 0` 时算出 `0 / 0` —— `d2h *= d2h;` 把 0 平方成 0，
 *    随后 `exp(-(1 - 0) / (a2 · 0)) / (PI · a2 · 0 · 0)` 即 NaN，而 PowerVR 上它会穿过紧随其后的
 *    `min(…, 60.0)` ⇒ 暴风雨夜每帧数万个 NaN 被泛光模糊摊成盖住 25% ~ 50% 画面的黑块。两道保险：
 *    - [applyPatches]：三行平方改成 `d2n = max(d2n * d2n, 1e-6);`（夹底处高光波瓣的真值本来就是 0）；
 *    - [sanitiseOutput]：四个产出 HDR 的片元（sky / skyHemi / sea / mesh）的唯一一次 `outColor` 写入
 *      包一层 `lhSane()`：`isnan` 三目把 NaN 归 0、其余夹到 0 ~ 60000（低于 RGBA16F 的 65504 ⇒ +Inf
 *      不会复活）。⛔ 不能只靠 `min` / `max` / `clamp`（它们对 NaN 的行为由实现定义，正是本 bug 的成因）；
 *      纯传播型 program（skyBlit / bright / blur / post）不包。
 *
 * ⛔ 每条补丁都断言**恰好命中 1 次**，否则抛 [IllegalStateException] 并报出补丁名与命中数 ——
 * `LighthouseGlsl` 重新生成或漂移时当场失败，而不是悄悄丢掉修复。
 */
internal object LighthouseShaders {

    /** 原型 8 波（`defines: {NW: 8}`）—— `uWaveA/B/C` 的数组长度。 */
    const val NW = 8

    private const val VERSION = "#version 300 es"

    private const val PRECISION = "precision highp float;"

    private const val OUT_COLOR = "out vec4 outColor;"

    // ── 顶点 ────────────────────────────────────────────────────────────

    fun vs(vararg parts: String): String = vsDefined("", *parts)

    fun vsDefined(defines: String, vararg parts: String): String = buildString {
        append(VERSION).append('\n')
        append(PRECISION).append('\n')
        if (defines.isNotEmpty()) append(defines.trimEnd()).append('\n')
        for (p in parts) {
            append(p)
            if (!p.endsWith("\n")) append('\n')
        }
    }

    // ── 片元 ────────────────────────────────────────────────────────────

    fun fs(vararg parts: String): String = fsDefined("", *parts)

    /**
     * 片元着色器 + 宏 / 精度前置。
     *
     * ⚠️ `sampler3D` 在 ES3 片元着色器里没有默认精度 ⇒ 用 3D 噪声的 program
     * （sea / mesh）必须在 `defines` 里带 `precision highp sampler3D;`。
     */
    fun fsDefined(defines: String, vararg parts: String): String = buildString {
        append(VERSION).append('\n')
        append(PRECISION).append('\n')
        append(OUT_COLOR).append('\n')
        if (defines.isNotEmpty()) append(defines.trimEnd()).append('\n')
        for (p in parts) {
            append(p)
            if (!p.endsWith("\n")) append('\n')
        }
    }

    /**
     * 产出 HDR 的片元 program（sky / skyHemi / sea / mesh）= [fsDefined] + 数值加固：
     * 把 `lhSane()` 助手放进 `defines` 槽（紧跟 `out vec4 outColor;`、先于所有段），
     * 再由 [sanitiseOutput] 把唯一一次 `outColor` 写入包进去。
     *
     * ⛔ 纯传播型 program（skyBlit / bright / blur / post）不要走这里 —— 理由见类头 KDoc。
     */
    private fun fsSane(name: String, defines: String, vararg parts: String): String =
        sanitiseOutput(name, fsDefined(withHelper(defines), *parts))

    /** 把 `lhSane()` 助手接在宏之后（`defines` 为空时只有助手）。 */
    private fun withHelper(defines: String): String =
        if (defines.isEmpty()) SANE_HELPER else "$defines\n$SANE_HELPER"

    // ── 8 个 program（§7.1 表尾） ────────────────────────────────────────

    /** 1. sky —— `STEPS=44` / `LSTEPS=4`（[LighthouseShaderProfile.PROTOTYPE]），画日盘。 */
    fun sky(profile: LighthouseShaderProfile = LighthouseShaderProfile.PROTOTYPE): String = fsSane(
        "sky",
        "#define STEPS ${profile.skySteps}\n#define LSTEPS ${profile.skyLightSteps}",
        LighthouseGlsl.SKY_COMMON,
        LighthouseGlsl.CLOUD_LIB,
        LighthouseGlsl.SKY_FS,
    )

    /** 2. skyHemi —— `STEPS=28` / `LSTEPS=3`（[LighthouseShaderProfile.PROTOTYPE]），不画日盘（反射贴图用）。 */
    fun skyHemi(profile: LighthouseShaderProfile = LighthouseShaderProfile.PROTOTYPE): String = fsSane(
        "skyHemi",
        "#define STEPS ${profile.hemiSteps}\n#define LSTEPS ${profile.hemiLightSteps}",
        LighthouseGlsl.SKY_COMMON,
        LighthouseGlsl.CLOUD_LIB,
        LighthouseGlsl.SKY_HEMI_FS,
    )

    /** 3. skyBlit —— 天空贴回场景（只吃 `tSky`，不需要 SKY_COMMON）。 */
    fun skyBlit(): String = fs(LighthouseGlsl.SKY_BLIT_FS)

    /**
     * 4. sea —— ⛔ `WAVE_LIB` 必须同时拼进 VS 与 FS（§7.1 #7：各写一份会漂移）。
     *
     * ⚠️ **顶点着色器没有 SKY_COMMON 可依**，而 `WAVE_LIB.waveWarp()` 读 `uTime`、
     * `SEA_VS` 读 `uWaveAmp` ⇒ 这两行必须由这里补（原型就是手写前缀：
     * `` `uniform float uTime;\nuniform float uWaveAmp;\n` + Wo + rh ``）。
     */
    fun seaVs(): String = vsDefined(
        "#define NW 8\n#define ND 8",
        "uniform float uTime;\nuniform float uWaveAmp;",
        LighthouseGlsl.WAVE_LIB,
        LighthouseGlsl.SEA_VS,
    )

    /**
     * ⚠️ 三处**必须**与原型 `ki + \`uniform float uWaveAmp;\` + Wo + ah` 一一对应：
     * `ki` = [LighthouseGlsl.SKY_COMMON]；`uWaveAmp` 原型是显式前缀（`ah` 自己不声明）；
     * `uniform sampler3D uNoise` 来自原型 `ah` 的首行（⛔ 别删，删了 `texture(uNoise, …)` 就没有声明）。
     *
     * 🔧 拼接后再做数值加固（类头 KDoc 第 2 条）：`lhSane()` 助手同样放进 `defines` 槽，
     * 再对**整份拼接结果**打 [SEA_GGX_PATCHES]（三行 GGX 平方夹底），最后把输出包一层 `lhSane()`。
     */
    fun seaFs(): String = sanitiseOutput(
        "sea",
        applyPatches(
            fsDefined(
                withHelper("#define NW 8\n#define ND 8"),
                LighthouseGlsl.SKY_COMMON,
                "uniform float uWaveAmp;\nuniform sampler3D uNoise;",
                LighthouseGlsl.WAVE_LIB,
                LighthouseGlsl.SEA_FS,
            ),
            SEA_GGX_PATCHES,
        ),
    )

    /**
     * 5. mesh —— 5 种 `uKind` 共用一个 program。
     *
     * ⚠️ 原型是 `oh` + `ki + lh`：**MESH_FS 必须拼 SKY_COMMON**，否则 `uCamPos` /
     * `beamIrradiance` / `horizonColor` / `fogAmount` / `uLamp*` / `uSun*` / `uFlash*` /
     * `uAmbSky` / `uRain` / `uTime` 全部未声明 ⇒ 整个海面之外的场景(灯塔/礁石/悬崖)不渲染。
     */
    fun meshVs(): String = vs(LighthouseGlsl.MESH_VS)

    /** FS 侧同理必须拼 SKY_COMMON；输出经 `lhSane()`（类头 KDoc 第 2 条）。 */
    fun meshFs(): String = fsSane(
        "mesh",
        "",
        LighthouseGlsl.SKY_COMMON,
        "uniform sampler3D uNoise;",
        LighthouseGlsl.MESH_FS,
    )

    /** 6. bright —— 亮部提取。纯传播，不包 `lhSane()`。 */
    fun brightFs(): String = fs(LighthouseGlsl.BRIGHT_FS)

    /** 7. blur —— 分离高斯。纯传播，不包 `lhSane()`。 */
    fun blurFs(): String = fs(LighthouseGlsl.BLUR_FS)

    /** 8. post —— `BEAM_STEPS=24` / `BEAM_RANGE=1400.0`（[LighthouseShaderProfile.PROTOTYPE]）。原型是 `ki + uh`（⛔ **不含** `Vo`）。 */
    fun post(profile: LighthouseShaderProfile = LighthouseShaderProfile.PROTOTYPE): String = fsDefined(
        "#define BEAM_STEPS ${profile.beamSteps}\n#define BEAM_RANGE 1400.0",
        LighthouseGlsl.SKY_COMMON,
        LighthouseGlsl.POST_FS,
    )

    /** 全屏三角形 VS（1、2、3、6、7、8 共用；sea / mesh 用自己的 VS）。 */
    fun fullscreenVs(): String = vs(LighthouseGlsl.FULLSCREEN_VS)
}

/**
 * E57 着色器步数档位 —— 只决定拼到片元着色器最前面的 `STEPS` / `LSTEPS` / `BEAM_STEPS` 宏，
 * 不增删任何 uniform（两档的 uniform 集合相同 ⇒ 场景侧的上传代码与档位无关）。
 *
 * ⭐ 为什么需要 [LOW]：所有者的老电视（PowerVR G6110）是**纹理采样受限**的 —— 帧耗时 ≈ `texture()`
 * 调用次数，只降像素数不够 ⇒ 追加一档把三处光线步进的采样数砍下来。代价是步进变粗
 * （云层 / 天空光 / 灯光束的步距变大），是否启用由调用方按设备能力决定。
 *
 * ⛔ [LOW] **只减主步数（`*Steps`），光照步数（`*LightSteps`）保持原型值**：光照步数决定云的自阴影，
 * 减它会让暴风雨夜整体变亮、云的暗腹变浅（2026-12-05 无头 WebGL 实测：`LSTEPS` 4 → 3 / 3 → 1 时
 * 天空亮约 13%、海面反射亮约 52%）；只减主步数是采样变粗，整帧差异 ≤ 1.4/255。
 *
 * - `skySteps` / `skyLightSteps`：[LighthouseShaders.sky] 的 `STEPS` / `LSTEPS`（透视天空，画日盘）。
 * - `hemiSteps` / `hemiLightSteps`：[LighthouseShaders.skyHemi] 的 `STEPS` / `LSTEPS`（半球天空，反射贴图用）。
 * - `beamSteps`：[LighthouseShaders.post] 的 `BEAM_STEPS`（`BEAM_RANGE` 不属于档位，恒为 1400.0）。
 */
enum class LighthouseShaderProfile(
    val skySteps: Int,
    val skyLightSteps: Int,
    val hemiSteps: Int,
    val hemiLightSteps: Int,
    val beamSteps: Int,
) {
    /** 原型值（逐字）。 */
    PROTOTYPE(44, 4, 28, 3, 24),

    /** 弱 GPU 档（E57 追加，原型没有）：主步数约为原型的 1/3–1/2，光照步数不动，光束 24 → 8（实测无可见差异）。 */
    LOW(16, 4, 10, 3, 8);
}

/**
 * 一条**字面文本**补丁：把源码里的 [from] 原样换成 [to]；[name] 只用于报错。
 * ⛔ 不是正则 —— 原型文本是逐字的，补丁也按字面对账。
 */
internal data class Patch(val name: String, val from: String, val to: String)

/**
 * 按顺序给着色器源码打补丁。每条补丁必须在**打完前面补丁后的源码**里恰好命中 1 次，否则抛
 * [IllegalStateException]（消息带补丁名与命中数）：命中 0 次 = 文本漂移、修复会被悄悄丢掉；
 * 命中 ≥ 2 次 = 不再唯一、会改到别处。两种情况都必须人工复核，不许猜。
 */
internal fun applyPatches(src: String, patches: List<Patch>): String {
    var out = src
    for (p in patches) {
        check(p.from.isNotEmpty()) { "着色器补丁「${p.name}」的匹配串不能为空" }
        val hits = countOccurrences(out, p.from)
        check(hits == 1) {
            "着色器补丁「${p.name}」必须恰好命中 1 次，实际命中 $hits 次" +
                "（LighthouseGlsl 重新生成后文本漂移？不处理修复就会被悄悄丢掉）：${p.from}"
        }
        out = out.replace(p.from, p.to)
    }
    return out
}

/**
 * 给片元着色器的**唯一一次**输出写入包一层 `lhSane()`：
 * `outColor = vec4(X, 1.0);` ⇒ `outColor = vec4(lhSane(X), 1.0);`（X 原样保留，可以含嵌套的 `, 1.0)`）。
 *
 * 调用方必须已经把 [SANE_HELPER] 拼进这份源码（否则是 GLSL 未声明错误，编译期查不出）⇒ 这里先断言
 * 助手恰好声明 1 次，再断言输出写入恰好 1 行；任何一条不成立都抛 [IllegalStateException] 并报出实际数量 ——
 * 生成物漂移时当场失败，不猜该包哪一行。
 */
internal fun sanitiseOutput(name: String, src: String): String {
    val helpers = countOccurrences(src, SANE_DECL)
    check(helpers == 1) {
        "片元着色器「$name」必须恰好声明 1 次 lhSane 助手（实际 $helpers 次）—— 先把助手拼进源码再包输出"
    }
    val writes = OUT_WRITE_RE.findAll(src).toList()
    check(writes.size == 1) {
        "片元着色器「$name」必须恰好有 1 行 `outColor = vec4(X, 1.0);`，实际 ${writes.size} 行" +
            "（LighthouseGlsl 重新生成后文本漂移？lhSane 会漏包或包错位置）"
    }
    val write = writes.single()
    val (indent, expr) = write.destructured
    val range = write.range
    return src.replaceRange(range.first, range.last + 1, "$indent${OUT_WRITE_PREFIX}lhSane($expr), 1.0);")
}

/** `lhSane()` 助手的声明行（用于「恰好声明一次」的对账）。 */
private const val SANE_DECL = "vec3 lhSane(vec3 c)"

/**
 * `lhSane()` 助手（GLSL，逐字拼进着色器）。⛔ 必须是 `isnan` 三目：`min` / `max` / `clamp` 对 NaN 的
 * 行为由实现定义（PowerVR 上 NaN 会原样穿过），正是夜间黑块的成因之一。
 * 上限取 60000 —— 低于 RGBA16F 的最大值 65504 ⇒ +Inf 被夹掉后不会在浮点贴图里复活。
 */
private const val SANE_HELPER = """vec3 lhSane(vec3 c) {
  return vec3(
    isnan(c.r) ? 0.0 : clamp(c.r, 0.0, 60000.0),
    isnan(c.g) ? 0.0 : clamp(c.g, 0.0, 60000.0),
    isnan(c.b) ? 0.0 : clamp(c.b, 0.0, 60000.0));
}
"""

private const val OUT_WRITE_PREFIX = "outColor = vec4("

/**
 * 片元着色器里的一次输出写入：独占一行；`X` 贪婪取到行内**最后一个** `, 1.0);`
 * （`SKY_FS` 的 X 里还嵌着一层 `, 1.0)`）。
 */
private val OUT_WRITE_RE = Regex("""(?m)^([ \t]*)outColor = vec4\((.+), 1\.0\);[ \t]*$""")

/**
 * `SEA_FS` 三个 GGX 高光项的分母夹底（类头 KDoc 第 2 条）。作用在**整份拼接后的 sea 源码**上 ⇒
 * 前缀段（SKY_COMMON / WAVE_LIB）若将来也出现同样写法，命中数不再是 1 ⇒ 当场失败、人工复核。
 */
private val SEA_GGX_PATCHES = listOf(
    Patch("d2h", "d2h *= d2h;", "d2h = max(d2h * d2h, 1e-6);"),
    Patch("d2l", "d2l *= d2l;", "d2l = max(d2l * d2l, 1e-6);"),
    Patch("d2f", "d2f *= d2f;", "d2f = max(d2f * d2f, 1e-6);"),
)

/** 不重叠的字面命中次数（`needle` 为空时没有意义，调用方已挡）。 */
private fun countOccurrences(src: String, needle: String): Int {
    var hits = 0
    var at = src.indexOf(needle)
    while (at >= 0) {
        hits++
        at = src.indexOf(needle, at + needle.length)
    }
    return hits
}
