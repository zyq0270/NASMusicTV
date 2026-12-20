package com.nasmusic.tv.visualizer.lighthouse

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import com.nasmusic.tv.NasMusicApp
import com.nasmusic.tv.visualizer.lighthouse.glsl.LighthouseShaderProfile
import com.nasmusic.tv.visualizer.lighthouse.glsl.LighthouseShaders
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * E57「灯塔」的 GL 场景 —— 7 个 pass / 6 个 FBO + 1 个深度纹理（方案 §6.2 / §6.3）。
 *
 * | pass | 目标 | program | 分辨率 |
 * |---|---|---|---|
 * | 1 sky | `sky` | sky（STEPS 44 / LSTEPS 4） | `renderW·skyScale` × `skyH` |
 * | 2 skyBlur | `sky ⇄ skyB` | blur ×4 | 同上 |
 * | 3 refl | `refl` | skyHemi（28/3） | 320×160 · reflScale |
 * | 4 scene | `scene` + depth | blit / sea / mesh | renderW × renderH |
 * | 5 bright | `bloomA` | bright | renderW/4 × renderH/4 |
 * | 6 bloomBlur | `bloomA ⇄ bloomB` | blur ×4 | 同上 |
 * | 7 post | 默认帧缓冲 | post（BEAM 24 / 1400） | renderW × renderH |
 *
 * ⭐ 表里的步数是原型档（`PROTOTYPE`）：档 ≥ 6 时 1 / 3 / 7 三个 program 换绑成 `LighthouseShaderProfile.LOW`
 * （同一段着色器原文、`#define` 步数更少），由 [ensureProfile] 在每帧出图前对齐；其余 5 个与档位无关。
 *
 * ## ⚠️ 当前完成度（请连同 `docs/archive/E57-灯塔-开发工作记录.md` 一起读）
 *
 * 7 个 pass / 8 个 program / 6 个 FBO + 深度纹理全部接线：`uWaveA/B/C` + `uDetail` 取自
 * `LighthouseWavePack`（逐位对拍）、9 组 mesh 取自 `LighthouseLighthouseMesh`、相机与灯位
 * 按原型 `te()` 公式逐值推导。
 *
 * ⛔ **两条曾导致「整屏黑底 + 白色竖条」的硬错误，勿回归**：
 * 1. **着色器拼接漏段** —— `seaVs()` 缺 `uTime`/`uWaveAmp`、`seaFs()` 缺 `uWaveAmp`/`uNoise`、
 *    `meshFs()` 缺整段 `SKY_COMMON`、`post()` 多拼 `CLOUD_LIB` ⇒ 多个 program 编译失败，
 *    而 `link()`/`compile()` 只 `Log.e` 不崩 ⇒ 画面上什么都没有。
 *    现在由 `tools/lighthouse/check_glsl.mjs`（Edge/Chrome + WebGL2，真 GLSL ES 3.00 编译器）
 *    把 8 个 program 全编一遍，必须 8/8 OK 才允许出包。
 * 2. **海面 VBO 布局与属性指针不匹配** —— 缓冲区是「先全部位置、再全部 spacing」的**顺序**布局，
 *    却按 `stride=16` + `spacing 偏移 = positions.size*4` 去取 ⇒ 顶点读到相邻顶点的 z 与远端平面值
 *    ⇒ 海面化成一片竖直条纹。现在改为**交错** 16 B/顶点（3 float 位置 + 1 float spacing）。
 */
internal class LighthouseGlScene(private val appContext: Context) : GLSurfaceView.Renderer {

    private val timeline = LighthouseStormTimeline()
    private val audio = LighthouseAudioModulation()
    private val noise = LighthouseNoiseVolume()

    private var sea: LighthouseSeaGeometry? = null
    private var lighthouse: LighthouseLighthouseMesh? = null
    private var noiseReady = false

    private var skyW = 1
    private var skyH = 1
    private var reflW = 320
    private var reflH = 160
    private var renderW = 1
    private var renderH = 1

    /** 当前画质档在 [LighthouseQuality.LADDER] 里的下标（起点恒为 0，由 [adaptive] 往下调）。 */
    private var levelIndex = 0

    private val level: LighthouseQuality.Level get() = LighthouseQuality.LADDER[levelIndex]

    /** 自适应画质（纯逻辑；见类注释）。 */
    private val adaptive = LighthouseAdaptiveQuality(LighthouseQuality.LADDER.size)

    /**
     * 自适应刚做了升档探测、控制器还没判定它站没站住。期间 [ensureProfile] 换着色器档次时 ⛔ 不能
     * `adaptive.restartWindow()`（它会清掉控制器里的探测标志）—— 由 [applyAdaptiveDecision] 维护。
     */
    private var upProbePending = false

    /**
     * 请求把 Surface 缓冲区设成指定尺寸（**GL 线程**回调）。
     * ⛔ `SurfaceHolder.setFixedSize` 是 window manager IPC ⇒ 承载 View 负责转到主线程执行。
     */
    var onRenderSizeChanged: ((Int, Int) -> Unit)? = null

    /** View 的布局尺寸（主线程写、GL 线程读 ⇒ volatile）。 */
    @Volatile
    private var viewW = 0

    @Volatile
    private var viewH = 0

    /** 设备像素密度（原型 `dt = min(devicePixelRatio, 2)` 的封顶用）。 */
    private val density: Float = appContext.resources.displayMetrics.density

    /** FBO 对（`fbo` + 颜色纹理）。 */
    private class Target { var fbo = 0; var tex = 0 }

    private val sky = Target()
    private val skyB = Target()
    private val refl = Target()
    private val scene = Target()
    private val bloomA = Target()
    private val bloomB = Target()
    private var depthTex = 0

    /** 颜色目标能否用 `RGBA16F`（原型 HalfFloat）；`onSurfaceChanged` 里探测一次。 */
    private var halfFloatTargets = false

    /** 启动自检是否已打过（每个 GL 表面一条，见 [onDrawFrame] 末尾）。 */
    private var selfChecked = false

    private var fullscreenVao = 0
    private var seaVao = 0
    private var seaVbo = 0
    private var seaIbo = 0

    private class Prog(val id: Int) {
        private val locs = HashMap<String, Int>()
        // loc()：HashMap.getOrPut 是 inline，命中时不会分配 lambda 实例；
        // 原报告担心的「每帧 lambda 分配」在 R8 编译后不存在，保留此缓存即可。
        fun loc(name: String): Int = locs.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }

        // V01（2026-12-12 审查）：矩阵上传复用同一块直接缓冲区，消除每帧 FloatBuffer.wrap 分配。
        // ⛔ 必须 .order(nativeOrder())：ByteBuffer.allocateDirect 默认 BIG_ENDIAN，而
        //    glUniformMatrix4fv(…, FloatBuffer) 的 JNI 把直接缓冲区**原始地址**交给 native
        //    （不做字节序转换）⇒ 小端 ARM 上读出的是字节颠倒的 float（例如 -1f → 0x000080BF ≈ 0）
        //    ⇒ 投影 / 视图 / 模型矩阵全成垃圾 ⇒ 海面与灯塔顶点全部退化、整场只剩天空背板。
        private val matrixBuf = java.nio.ByteBuffer.allocateDirect(16 * 4)
            .order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()
        fun uploadMatrix(name: String, m: FloatArray) {
            matrixBuf.clear()
            matrixBuf.put(m)
            matrixBuf.position(0)
            GLES30.glUniformMatrix4fv(loc(name), 1, false, matrixBuf)
        }
    }

    /** 一个着色器档次的三个随档位换绑的 program（pass 1 sky / pass 3 skyHemi / pass 7 post）。 */
    private class ProfileProgs(val sky: Prog, val hemi: Prog, val post: Prog)

    /**
     * 全屏三角形的属性绑定表（sky / skyHemi / blit / bright / blur / post 共用一个 VS）。
     *
     * ⚠️ 原型是 three.js：属性位置由 `gl.bindAttribLocation` 显式绑定。GLES 3.0 里没有
     * `layout(location=…)` 时位置由链接器自选，**不保证** 0/1 顺序 ⇒ 必须在 `glLinkProgram` 之前绑定
     * （由 [link] 执行），否则属性可能被喂成错的数据流。sea / mesh 用各自调用处的那张表。
     */
    private val fsAttrs = arrayOf(0 to "position", 1 to "uv")

    private var skyProg: Prog? = null
    private var hemiProg: Prog? = null
    private var blitProg: Prog? = null
    private var seaProg: Prog? = null
    private var meshProg: Prog? = null
    private var brightProg: Prog? = null
    private var blurProg: Prog? = null
    private var postProg: Prog? = null

    /** 本上下文里已链接的着色器档次 → 三个 program（GL 线程专用；[onSurfaceCreated] 开头清空）。 */
    private val profileProgs = HashMap<LighthouseShaderProfile, ProfileProgs>()

    /** [skyProg] / [hemiProg] / [postProg] 当前所属的着色器档次（null = 本上下文里还没链接过）。 */
    private var linkedProfile: LighthouseShaderProfile? = null

    private var lastNs = 0L
    private var fpsFrames = 0
    private var fpsSince = 0L
    private var fps = 0f

    /** 已出帧数（从 1 起；原型 `Re` 用于「前 3 帧 dt 夹到 1/30 s」）。 */
    private var frameCount = 0

    /** 换档 / 重建资源后的跳过帧数：这几帧的间隔含重建耗时，不能喂给自适应统计。 */
    private var skipFrames = 0

    /** 天空纹理需要立刻重算（刚重建资源 / 噪声刚就位）。 */
    private var skyDirty = true

    /** 上一次建海面网格时的抽稀倍率与画幅比（都没变就不重建——15 万顶点是 CPU 开销）。 */
    private var seaDivisorBuilt = 0
    private var seaAspectBuilt = 0.0

    /** 噪声体在后台线程生成完成（volatile ⇒ GL 线程读 `noise.data` 前有 happens-before）。 */
    @Volatile
    private var noiseGenerated = false

    private var noiseThread: Thread? = null

    /** 上下文代次（每次 onSurfaceCreated 自增；主线程提交释放时快照，防误删新上下文的句柄）。 */
    @Volatile
    private var contextGeneration = 0

    /** GL 信息（`onSurfaceCreated` 里取一次，启动自检日志用）。 */
    private var glRenderer = "?"
    private var glVersion = "?"

    /** 供 `LighthouseRenderer.renderFps()` 读取。 */
    fun currentFps(): Float = fps

    fun resetTimeline() {
        timeline.reset()
        audio.reset()
    }

    /** 暂停后恢复：让下一帧重新热身（主线程置位，GL 线程消费）。 */
    @Volatile
    private var resumePending = false

    /** 承载 View 布局完成后调用（主线程）。下一帧会据此对齐 Surface 尺寸。 */
    fun setViewSize(w: Int, h: Int) {
        if (w > 0 && h > 0) {
            viewW = w
            viewH = h
        }
    }

    /** `onResume()` 时调用（主线程）。暂停期间的帧间隔不能算「慢」。 */
    fun onResume() {
        resumePending = true
    }

    /** 诊断：钉住画质档并关闭自适应（构造承载 View 时、GL 线程启动前调用）。 */
    private var adaptivePinned = false

    fun pinLevel(index: Int) {
        levelIndex = index.coerceIn(0, LighthouseQuality.LADDER.lastIndex)
        adaptivePinned = true
        adaptive.resetTo(levelIndex)
    }

    /** 自适应换档（GL 线程）。 */
    private fun applyAdaptiveDecision(d: LighthouseAdaptiveQuality.Decision) {
        // 升档探测是否在进行中：Up 刚发起 ⇒ 是；Steady（站住了）/ Down（退回）⇒ 探测结束。
        // 同一帧稍后 ensureProfile() 跨着色器档次换绑时要看它（那边不能随手 restartWindow）。
        upProbePending = d is LighthouseAdaptiveQuality.Decision.Up
        when (d) {
            is LighthouseAdaptiveQuality.Decision.Steady -> {
                android.util.Log.d(
                    "Lighthouse",
                    "adaptive: level ${d.level} steady (frameMs=" + String.format("%.1f", d.frameMs) + ")",
                )
            }
            is LighthouseAdaptiveQuality.Decision.Down,
            is LighthouseAdaptiveQuality.Decision.Up,
            -> {
                val from: Int
                val to: Int
                val kind: String
                val frameMs: Double
                when (d) {
                    is LighthouseAdaptiveQuality.Decision.Down -> {
                        from = d.from
                        to = d.to
                        kind = if (d.jump) "down(jump)" else "down"
                        frameMs = d.frameMs
                    }
                    else -> {
                        d as LighthouseAdaptiveQuality.Decision.Up
                        from = d.from
                        to = d.to
                        kind = "up(probe)"
                        frameMs = d.frameMs
                    }
                }
                levelIndex = to
                val (wantW, wantH) = if (viewW > 0 && viewH > 0) {
                    LighthouseQuality.renderSize(viewW, viewH, density, levelIndex)
                } else {
                    renderW to renderH
                }
                val lv = level
                android.util.Log.d(
                    "Lighthouse",
                    "adaptive: level $from -> $to $kind (frameMs=" + String.format("%.1f", frameMs) +
                        ") render=" + wantW + "x" + wantH +
                        " sky=" + LighthouseQuality.skyWidth(wantW, levelIndex) + "x" +
                        LighthouseQuality.skyHeight(wantH, levelIndex) +
                        " seaDivisor=" + lv.seaDivisor + " skyEvery=" + lv.skyEvery +
                        " profile=" + lv.profile,
                )
                // 尺寸变了 ⇒ 请 View 改 Surface，onSurfaceChanged 回来再重建；
                // 尺寸没变（像素预算还没顶到）但 skyScale / 抽稀 / 节流变了 ⇒ 就地重建。
                if (wantW == renderW && wantH == renderH) {
                    resizeTargets()
                } else {
                    onRenderSizeChanged?.invoke(wantW, wantH)
                }
            }
        }
    }

    /**
     * 噪声体放后台线程生成（纯 Kotlin 计算，不碰 GL），完成后回到 GL 线程上传。
     *
     * §9.4 要求「生成不占帧预算」。原实现是每帧生成 2.4 万体素、11 帧生成完——在电视 SoC 上
     * 这 11 帧每帧要多花几百毫秒，恰好撞上自适应的测量窗口。后台线程下云同样是在生成完的那一刻
     * 一次性出现（原实现也是最后一次才上传），但启动阶段不再被拖慢。
     */
    private fun pumpNoiseGeneration() {
        if (noiseGenerated) {
            noiseGenerated = false
            noiseThread = null
            noiseReady = true
            uploadNoise()
            skyDirty = true
            return
        }
        if (noiseThread == null) {
            noiseThread = Thread {
                runCatching {
                    noise.generateAll()
                    noise.applyDensityCdf()
                }.onFailure {
                    android.util.Log.e("Lighthouse", "noise generation failed", it)
                }
                noiseGenerated = true
            }.apply {
                name = "LighthouseNoise"
                isDaemon = true
                start()
            }
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        contextGeneration++
        // 属性位置必须在 glLinkProgram 之前绑定（原因见 [fsAttrs]）；sea / mesh 用各自的那张表。
        // ⚠️ 新上下文 ⇒ 旧 program 名全部失效：档次缓存直接清空（⛔ 不拿旧名字去删），再由 ensureProfile()
        //    按**当前档位**重新链接 sky / skyHemi / post —— 诊断用的 pinLevel() 在 GL 线程启动前就可能
        //    已经把档位钉在 ≥ 6 ⇒ 这里首次链接的就是 LOW，而不是先链接原型再换一次。
        profileProgs.clear()
        linkedProfile = null
        ensureProfile()
        blitProg = linkFullscreen(LighthouseShaders.skyBlit())
        seaProg = Prog(
            link(
                LighthouseShaders.seaVs(), LighthouseShaders.seaFs(),
                arrayOf(0 to "position", 1 to "aSpacing"),
            ),
        )
        meshProg = Prog(
            link(
                LighthouseShaders.meshVs(), LighthouseShaders.meshFs(),
                arrayOf(0 to "position", 1 to "normal"),
            ),
        )
        brightProg = linkFullscreen(LighthouseShaders.brightFs())
        blurProg = linkFullscreen(LighthouseShaders.blurFs())
        buildFullscreenQuad()
        // ⚠️ 新上下文 ⇒ 旧句柄全部失效。Surface 改尺寸时 GLSurfaceView 通常**保留**上下文、只回调
        //    onSurfaceChanged；但 GPU 复位 / 不保留上下文的路径会再走到这里 ⇒ 必须重传噪声纹理
        //    （曾经漏了这一步：上下文一丢，云就全没了）。
        seaVao = 0
        seaVbo = 0
        seaIbo = 0
        sea = null
        lighthouse = null
        noiseTex = 0
        if (noiseReady) uploadNoise()
        glRenderer = GLES30.glGetString(GLES30.GL_RENDERER) ?: "?"
        glVersion = GLES30.glGetString(GLES30.GL_VERSION) ?: "?"
        lastNs = 0L
        selfChecked = false
        adaptive.restartWindow()
        skipFrames = 3
        skyDirty = true
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        // 布局回调晚于 surface 回调（首次进入）：先拿 surface 尺寸当 View 尺寸的初值
        if (viewW <= 0 || viewH <= 0) {
            viewW = width
            viewH = height
        }
        renderW = width
        renderH = height
        resizeTargets()
    }

    /**
     * 按当前 [renderW] / [renderH] 与 [levelIndex] 重建全部渲染目标与海面网格
     * （原型换档时 `te()` 做的事：`C++, te()` —— 重建所有 RT + 海面网格）。
     */
    private fun resizeTargets() {
        skyW = LighthouseQuality.skyWidth(renderW, levelIndex)
        skyH = LighthouseQuality.skyHeight(renderH, levelIndex)
        reflW = LighthouseQuality.reflWidth(levelIndex)
        reflH = LighthouseQuality.reflHeight(levelIndex)

        halfFloatTargets = probeHalfFloatTargets()
        releaseTargets()
        sky.also { createColorTarget(it, skyW, skyH) }
        skyB.also { createColorTarget(it, skyW, skyH) }
        refl.also { createColorTarget(it, reflW, reflH) }
        createSceneTarget()
        bloomA.also { createColorTarget(it, maxOf(4, renderW / 4), maxOf(4, renderH / 4)) }
        bloomB.also { createColorTarget(it, maxOf(4, renderW / 4), maxOf(4, renderH / 4)) }

        buildSea()
        // 灯塔 / 礁石 / 悬崖网格与视口无关 ⇒ 每个上下文只建一次（电视 CPU 上重建一次不便宜）
        if (lighthouse == null) buildLighthouse()
        skipFrames = 3
        skyDirty = true
        // 重建耗时不计入时间轴（否则换档瞬间叙事 / 光束相位会跳一下）
        lastNs = 0L
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()

        // ① 尺寸对齐：Surface 尺寸 ≠ 当前档位应有的渲染尺寸 ⇒ 请承载 View 去改 Surface（主线程 IPC），
        //    本帧不出图。尺寸一律以 **View 的布局尺寸** 为基准推算（⛔ 不能拿 surface 尺寸当基准，
        //    setFixedSize 之后回调给的是缩小后的尺寸，拿它当基准会一路缩到 0）。
        if (viewW > 0 && viewH > 0) {
            val (wantW, wantH) = LighthouseQuality.renderSize(viewW, viewH, density, levelIndex)
            if (wantW != renderW || wantH != renderH) {
                onRenderSizeChanged?.invoke(wantW, wantH)
                lastNs = now
                return
            }
        }

        val rawDtSec = if (lastNs == 0L) 0.0 else (now - lastNs) / 1e9
        lastNs = now
        frameCount++
        val rawDtMs = rawDtSec * 1e3

        // ② 自适应：喂**原始**帧间隔（原型 `fe(j)` 用的也是未夹取的 j）。恢复播放 / 换档重建后的头几帧不计。
        if (resumePending) {
            resumePending = false
            adaptive.restartWindow(warmFrames = 3)
        } else if (skipFrames > 0) {
            skipFrames--
        } else if (!adaptivePinned) {
            adaptive.onFrame(rawDtMs)?.let { applyAdaptiveDecision(it) }
        }

        // ③ 时间步进（原型 `Ze()`）：前 3 帧 dt 夹到 ≤ 1/30 s，之后夹到 ≤ 1 s，**按真实时间推进**。
        //    ⛔ 不再是「固定 0.05 s 步进、单帧最多 3 步」——那样帧率低于 20 fps 时叙事、光束、雨、浪
        //    全都变成慢动作（实测电视 1.4 fps 时只按 21% 速度走，「夜晚景色刷不出来」一半是这个原因）。
        val dt = when {
            rawDtSec.isNaN() || rawDtSec < 0.0 -> 0.0
            frameCount <= 3 -> minOf(rawDtSec, 1.0 / 30.0)
            else -> minOf(rawDtSec, 1.0)
        }
        timeline.advance(dt)
        val params = timeline.params()
        val gains = audio.accept(spectrumFrame(), timeline.gtime)
        timeline.drift.accumulate(dt, params.wind, timeline.gtime)

        // ④ 噪声体：后台线程生成（不占帧预算），完成后在 GL 线程上传
        if (!noiseReady) pumpNoiseGeneration()

        // 着色器档次（出图前）：② 刚把档位挪过「第 6 档」这条线 ⇒ 本帧起 sky / skyHemi / post 就得是新档次的
        //    program。放在 ① 之后 —— ① 会提前 return，那一帧不出图、不必链接；放在 pass 之前 —— 缓存里
        //    没有的话链接要花上百毫秒，由 ensureProfile() 自己把这一下从时间轴与自适应统计里剔掉。
        ensureProfile()

        // ⑤ 七个 pass。天空（体积云 raymarch，最贵的一趟）按档位的 skyEvery 节流，
        //    闪电期间强制逐帧（包络的时间常数只有 30–90 ms）。
        val skyDue = skyDirty || frameCount % level.skyEvery == 0 || timeline.flashActive()
        if (skyDue) {
            passSky(params, gains)
            passSkyBlur()
            skyDirty = false
        }
        passReflection(params, gains)
        passScene(params, gains)
        passBright()
        passBlur()
        passPost(params, gains)
        pumpFps()

        // 启动自检（每个 GL 表面只打一条，release 也打）：首帧所有 pass 跑完后，读回天空 program
        // 关键 uniform 的**实际生效值**。⛔ uniform 类型不匹配时 GL 只置错误标志、静默保持初始值
        // （`uSkyRect` 曾因此恒为 (0,0) ⇒ 无云无日盘），Kotlin 编译与离线 GLSL 校验都查不出——
        // 只有 `glGetUniformfv` 读回的才是真机上的真相。真机取证：`adb logcat -d -s Lighthouse`。
        if (!selfChecked) {
            selfChecked = true
            logSkyUniformsOnce()
        }
    }

    // ── pass 1 ──────────────────────────────────────────────────────────

    private fun passSky(p: LighthouseParams, gains: LighthouseAudioGains) {
        val prog = skyProg ?: return
        bindTarget(sky, skyW, skyH)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glUseProgram(prog.id)
        uploadCamera(prog)
        uploadSun(prog, p)
        uploadSky(prog, p)
        uploadCloud(prog, p)
        uploadFlash(prog)
        // ⚠️ 云层里的灯束散射读 `uLampPos / uLampPower`（`SKY_COMMON.beamIrradiance`）⇒
        // 天空 pass 也必须上传，否则**灯束在云里完全不发光**。原型 three.js 的 uniform
        // 对象 `h` 是全材质共享的，每个 program 都会收到同一份值；GL 的 uniform 是
        // **per-program** 的，所以这里必须显式再传一遍（E57 第二次真机画面缺灯束的原因）。
        uploadLamp(prog, p, gains)
        GLES30.glUniform1f(prog.loc("uRain"), maxOf(p.rain, audio.current.rainFloor))
        // ⛔ 必须是 glUniform2f：`uSkyRect` 在着色器里是 `uniform vec2`。曾经写成 glUniform4f ⇒ GL 判类型
        //    不匹配、**只置错误标志不抛异常**、uniform 保持 (0,0) ⇒ SKY_FS 的 ndc.y 恒为 0 ⇒ 天空纹理
        //    111 行全是同一条射线（水平线以下 6.9°）⇒ 从没渲染过云、永远没有日盘（E57「看不到太阳」真因）。
        //    门禁：`LighthouseUniformUploadGateTest`（逐条对账 glUniform 调用与着色器声明类型）。
        GLES30.glUniform2f(prog.loc("uSkyRect"), LighthouseQuality.SKY_BOTTOM, LighthouseQuality.SKY_TOP)
        bindNoise(0)
        GLES30.glUniform1i(prog.loc("uNoise"), 0)
        drawFullscreen(prog)
    }

    // ── pass 2 ──────────────────────────────────────────────────────────

    private fun passSkyBlur() {
        val prog = blurProg ?: return
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        for (sigma in floatArrayOf(1.0f, 1.8f)) {
            blit(prog, sky, skyB, sigma / skyW, 0f)
            blit(prog, skyB, sky, 0f, sigma / skyH)
        }
    }

    // ── pass 3 ──────────────────────────────────────────────────────────

    private fun passReflection(p: LighthouseParams, gains: LighthouseAudioGains) {
        val prog = hemiProg ?: return
        bindTarget(refl, reflW, reflH)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glUseProgram(prog.id)
        uploadCamera(prog)
        uploadSun(prog, p)
        uploadSky(prog, p)
        uploadCloud(prog, p)
        uploadFlash(prog)
        // 同 passSky：`skyHemi` 也含 SKY_COMMON ⇒ 灯束/雨/雾的值一并给全
        uploadLamp(prog, p, gains)
        GLES30.glUniform1f(prog.loc("uRain"), maxOf(p.rain, audio.current.rainFloor))
        bindNoise(0)
        GLES30.glUniform1i(prog.loc("uNoise"), 0)
        drawFullscreen(prog)
    }

    // ── pass 4 ──────────────────────────────────────────────────────────

    private fun passScene(p: LighthouseParams, gains: LighthouseAudioGains) {
        bindTarget(scene, renderW, renderH)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDepthMask(true)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // 相机与投影：海面与网格**共用同一份**（原型只有一个 `m`）。
        // ⛔ 曾经海面从没收到这两个 uniform（见下面海面分支的注释），而灯塔用的是把
        //    「方向」当「目标点」的 view ⇒ 两者同时画不出来。
        val proj = perspectiveMatrix(FOV_Y_RAD, renderW.toFloat() / renderH, NEAR_PLANE, FAR_PLANE)
        val view = cameraView()

        // ① 天空背板
        blitProg?.let { prog ->
            GLES30.glDisable(GLES30.GL_DEPTH_TEST)
            GLES30.glDepthMask(false)
            GLES30.glUseProgram(prog.id)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            // ⚠️ 采样 **skyB**，不是 sky —— 原型 `h.tSky.value = O.skyB.texture`。
            // ping-pong 跑了 H→V→H→V 四趟后：sky 是完整 4 趟、skyB 只有 3 趟（缺最后一次垂直）。
            // ⛔ 这里「照抄原型的缺陷」才是 1:1：换成 sky 会让天空板比原型更锐、带竖纹。
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, skyB.tex)
            GLES30.glUniform1i(prog.loc("tSky"), 0)
            // ⛔ 同 passSky：`uSkyRect` 是 vec2，必须 glUniform2f（曾经是 glUniform4f ⇒ 被静默拒绝 ⇒
            //    背板的 suv.y = (ndcY−0)/(0−0) 除零，全靠驱动对 Inf/NaN 的未定义行为才没黑屏）。
            GLES30.glUniform2f(prog.loc("uSkyRect"), LighthouseQuality.SKY_BOTTOM, LighthouseQuality.SKY_TOP)
            drawFullscreen(prog)
            GLES30.glDepthMask(true)
        }

        // ② 海面（150,528 顶点 / 898,470 索引 ⇒ UNSIGNED_INT）
        val geom = sea
        val prog = seaProg
        if (geom != null && prog != null) {
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glDisable(GLES30.GL_CULL_FACE)
            GLES30.glUseProgram(prog.id)
            // ⛔ SEA_VS 的 `gl_Position = projectionMatrix * viewMatrix * …`：这两个 uniform
            // 曾经**全场景从未上传**（只有 mesh 分支上传过）⇒ 两者默认是零矩阵 ⇒
            // 每个顶点都落到 clip 原点（w=0）⇒ 海面一个像素都没画出来。
            prog.uploadMatrix("projectionMatrix", proj)
            prog.uploadMatrix("viewMatrix", view)
            uploadCamera(prog)
            uploadSun(prog, p)
            uploadSky(prog, p)
            uploadFlash(prog)
            uploadWaves(prog, p)
            uploadSeaModulation(prog, p)
            uploadLamp(prog, p, gains)
            GLES30.glUniform1f(prog.loc("uRain"), maxOf(p.rain, audio.current.rainFloor))
            GLES30.glUniform1f(prog.loc("uBeamK"), BEAM_K)
            GLES30.glUniform1f(prog.loc("uBeamR0"), BEAM_R0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, refl.tex)
            GLES30.glUniform1i(prog.loc("tSkyRefl"), 0)
            bindNoise(1)
            GLES30.glUniform1i(prog.loc("uNoise"), 1)
            GLES30.glBindVertexArray(seaVao)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, geom.indices.size, GLES30.GL_UNSIGNED_INT, 0)
            GLES30.glBindVertexArray(0)
        }

        // ③④⑤ 礁石 / 灯塔 / 灯室 / 悬崖（9 组 mesh，每组一次 glDrawElements）
        val mesh = lighthouse
        val mprog = meshProg
        if (mesh != null && mprog != null) {
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glDepthFunc(GLES30.GL_LEQUAL)
            GLES30.glDisable(GLES30.GL_CULL_FACE)
            GLES30.glUseProgram(mprog.id)
            uploadCamera(mprog)
            uploadSun(mprog, p)
            uploadSky(mprog, p)
            uploadFlash(mprog)
            uploadLamp(mprog, p, gains)
            uploadWaves(mprog, p)
            GLES30.glUniform1f(mprog.loc("uRain"), maxOf(p.rain, audio.current.rainFloor))
            GLES30.glUniform1f(mprog.loc("uMist"), p.mist * (1f + gains.mistDelta))
            GLES30.glUniform1f(mprog.loc("uBeamK"), BEAM_K)
            GLES30.glUniform1f(mprog.loc("uBeamR0"), BEAM_R0)
            GLES30.glUniform1f(mprog.loc("uBeamOuter"), BEAM_OUTER)
            bindNoise(2)
            GLES30.glUniform1i(mprog.loc("uNoise"), 2)
            // 投影 / 视图复用 passScene 顶部那一份（原型全场景只有一个相机 `m`）
            mprog.uploadMatrix("projectionMatrix", proj)
            mprog.uploadMatrix("viewMatrix", view)
            // 每组的 uModel：礁石容器 D=(Ue,0,Ie)、灯塔节点 N=(0,5.5,0)、悬崖=单位阵
            val tanX = TAN_Y * (renderW.toFloat() / renderH)
            val ne = Math.atan(tanX / 3.0)
            val ue = DH * Math.sin(ne)
            val ie = -DH * Math.cos(ne)
            val modelReef = translationMatrix(ue.toFloat(), 0f, ie.toFloat())
            val modelLamp = translationMatrix(0f, LAMP_BASE_Y, 0f)
            // ⛔ 灯塔节点 N 是礁石容器 D 的**子节点**（原型 `N.position.y = _a; D.add(N)`）
            // ⇒ 世界变换必须是 `D · N`。曾经只给 N ⇒ 塔身/灯室被画在世界原点
            // （相机脚下 30 单位处），离镜头 400 单位的礁岛上空无一物。
            val modelReefLamp = mul4(modelReef, modelLamp)
            for (part in mesh.parts) {
                val model = when (part.group) {
                    1 -> modelReefLamp
                    2 -> IDENTITY4
                    else -> modelReef
                }
                mprog.uploadMatrix("uModel", model)
                GLES30.glUniform1f(mprog.loc("uKind"), part.kind.toFloat())
                GLES30.glBindVertexArray(part.vao)
                GLES30.glDrawElements(GLES30.GL_TRIANGLES, part.indexCount, GLES30.GL_UNSIGNED_INT, 0)
            }
            GLES30.glBindVertexArray(0)
        }
    }

    // ── pass 5 / 6 ──────────────────────────────────────────────────────

    private fun passBright() {
        val prog = brightProg ?: return
        bindTarget(bloomA, maxOf(4, renderW / 4), maxOf(4, renderH / 4))
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glUseProgram(prog.id)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, scene.tex)
        GLES30.glUniform1i(prog.loc("tScene"), 0)
        GLES30.glUniform2f(prog.loc("uTexel"), 1f / renderW, 1f / renderH)
        drawFullscreen(prog)
    }

    private fun passBlur() {
        val prog = blurProg ?: return
        val bw = maxOf(4, renderW / 4)
        val bh = maxOf(4, renderH / 4)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        for (sigma in floatArrayOf(1.0f, 2.2f)) {
            blit(prog, bloomA, bloomB, sigma / bw, 0f)
            blit(prog, bloomB, bloomA, 0f, sigma / bh)
        }
    }

    // ── pass 7 ──────────────────────────────────────────────────────────

    private fun passPost(p: LighthouseParams, g: LighthouseAudioGains) {
        val prog = postProg ?: return
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, renderW, renderH)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glUseProgram(prog.id)
        uploadCamera(prog)
        uploadSun(prog, p)
        uploadSky(prog, p)
        uploadCloud(prog, p)
        uploadFlash(prog)
        uploadLamp(prog, p, g)
        // ⛔ `rain()` 的第一行是 `if (uRain < 0.01) return vec3(0.0);` ⇒ 少了这一行就
        // **整场没有雨丝**（post 是唯一画雨的地方；海面/网格的雨只影响高光）。
        GLES30.glUniform1f(prog.loc("uRain"), maxOf(p.rain, audio.current.rainFloor))
        GLES30.glUniform2f(prog.loc("uResolution"), renderW.toFloat(), renderH.toFloat())
        GLES30.glUniform1f(prog.loc("uNear"), NEAR_PLANE)
        GLES30.glUniform1f(prog.loc("uFar"), FAR_PLANE)
        GLES30.glUniform1f(prog.loc("uBloom"), 0.3f)
        GLES30.glUniform1f(prog.loc("uExposure"), p.exposure * (1f + 0f))
        GLES30.glUniform3f(
            prog.loc("uMistOffset"),
            LighthouseWrap.mist(timeline.drift.mist[0]),
            timeline.drift.mist[1],
            LighthouseWrap.mist(timeline.drift.mist[2]),
        )
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, scene.tex)
        GLES30.glUniform1i(prog.loc("tScene"), 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, depthTex)
        GLES30.glUniform1i(prog.loc("tDepth"), 1)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bloomA.tex)
        GLES30.glUniform1i(prog.loc("tBloom"), 2)
        bindNoise(3)
        GLES30.glUniform1i(prog.loc("uNoise"), 3)
        drawFullscreen(prog)
    }

    // ── uniform 组 ──────────────────────────────────────────────────────

    private fun uploadCamera(prog: Prog) {
        // 原型 te()：m.rotation = (-atan(Wn/3), 0, 0) ⇒ 相机基座绕 X 俯角
        val pitch = Math.atan(TAN_Y / 3.0)
        val sinP = Math.sin(pitch).toFloat()
        val cosP = Math.cos(pitch).toFloat()
        // A7（方案 §8.2）：相机 Y 微震（上限 0.12）；与 cameraView().ey、uploadLamp.toCamY 同源。
        GLES30.glUniform3f(prog.loc("uCamPos"), 0f, CAM_HEIGHT + audio.current.camYOffset, 0f)
        GLES30.glUniform3f(prog.loc("uCamFwd"), 0f, -sinP, -cosP)
        GLES30.glUniform3f(prog.loc("uCamRight"), 1f, 0f, 0f)
        GLES30.glUniform3f(prog.loc("uCamUp"), 0f, cosP, -sinP)
        // te()：F.tanX = Wn*Pe（实际宽高比），F.tanY = Wn
        val aspect = renderW.toFloat() / renderH
        GLES30.glUniform2f(prog.loc("uTanHalf"), TAN_Y * aspect, TAN_Y)
        // te()：uPixelAngle = 2*Wn / renderH
        GLES30.glUniform1f(prog.loc("uPixelAngle"), 2f * TAN_Y / renderH)
        GLES30.glUniform1f(prog.loc("uAspect"), aspect)
        GLES30.glUniform1f(prog.loc("uTime"), timeline.gtime.toFloat())
    }

    private fun uploadSun(prog: Prog, p: LighthouseParams) {
        // 原型 te()：G = Math.atan(-.46 * F.tanX)（随画幅变）；uSunDir = (sinG·cosEl, sinEl, -cosG·cosEl)
        val tanX = TAN_Y * (renderW.toFloat() / renderH)
        val g = Math.atan(-0.46 * tanX)
        // A8（方案 §8.2）：太阳仰角下压 sunElevDrop（上限 0.6°）；静音时 0 ⇒ 原值。
        val el = Math.toRadians((paramsElev(timeline.params()) - audio.current.sunElevDrop).toDouble())
        val sinG = Math.sin(g)
        val cosG = Math.cos(g)
        val cosEl = Math.cos(el)
        GLES30.glUniform3f(
            prog.loc("uSunDir"),
            (sinG * cosEl).toFloat(),
            Math.sin(el).toFloat(),
            (-cosG * cosEl).toFloat(),
        )
        GLES30.glUniform1f(prog.loc("uSunRad"), SUN_RAD)
        GLES30.glUniform3fv(prog.loc("uSunLight"), 1, p.sunLight, 0)
        GLES30.glUniform3fv(prog.loc("uSunGlow"), 1, p.sunGlow, 0)
        GLES30.glUniform3fv(prog.loc("uSunDisk"), 1, p.sunDisk, 0)
    }

    private fun paramsElev(p: LighthouseParams): Float = p.sunElev

    private fun uploadSky(prog: Prog, p: LighthouseParams) {
        GLES30.glUniform3fv(prog.loc("uSkyZenith"), 1, p.skyZenith, 0)
        GLES30.glUniform3fv(prog.loc("uSkyHorizon"), 1, p.skyHorizon, 0)
        GLES30.glUniform3fv(prog.loc("uSkyHorizonSun"), 1, p.skyHorizonSun, 0)
        GLES30.glUniform3fv(prog.loc("uSkyMid"), 1, p.skyMid, 0)
        GLES30.glUniform3fv(prog.loc("uSkyMidSun"), 1, p.skyMidSun, 0)
        GLES30.glUniform3fv(prog.loc("uAmbSky"), 1, p.ambSky, 0)
        GLES30.glUniform1f(prog.loc("uFogDensity"), p.fog)
    }

    private fun uploadCloud(prog: Prog, p: LighthouseParams) {
        // A5（方案 §8.2）：coverage += coverageDelta（上限 0.06）；静音时 delta=0 ⇒ 原值。
        GLES30.glUniform1f(prog.loc("uCoverage"), p.coverage + audio.current.coverageDelta)
        GLES30.glUniform1f(prog.loc("uCovVar"), p.covVar)
        GLES30.glUniform1f(prog.loc("uCloudSigma"), p.cloudSigma)
        GLES30.glUniform1f(prog.loc("uCloudBase"), p.cloudBase)
        GLES30.glUniform1f(prog.loc("uCloudTop"), p.cloudTop)
        GLES30.glUniform1f(prog.loc("uCloudHaze"), p.cloudHaze)
        GLES30.glUniform1f(prog.loc("uMaxDist"), CLOUD_MAX_DIST)
        uploadDrift(prog, "uCloudOffset", timeline.drift.cloud, wrapAll = false)
        uploadDrift(prog, "uWeatherOffset", timeline.drift.weather, wrapAll = false)
        uploadDrift(prog, "uDetailOffset", timeline.drift.detail, wrapAll = true)
        GLES30.glUniform3fv(prog.loc("uCloudAmbTop"), 1, p.cloudAmbTop, 0)
        GLES30.glUniform3fv(prog.loc("uCloudAmbBot"), 1, p.cloudAmbBot, 0)
        GLES30.glUniform3fv(prog.loc("uCloudSun"), 1, p.cloudSun, 0)
    }

    private fun uploadDrift(prog: Prog, name: String, v: FloatArray, wrapAll: Boolean) {
        val x = if (wrapAll) LighthouseWrap.detail(v[0]) else v[0]
        val z = if (wrapAll) LighthouseWrap.detail(v[2]) else v[2]
        GLES30.glUniform3f(prog.loc(name), x, v[1], z)
    }

    private fun uploadFlash(prog: Prog) {
        var flash = 0f
        var glow = 0f
        // 原型：遍历 strikes，取「flash 或 glow > 0」中 flash 最大的那条（L），
        // uFlashPos = L，uFlashDir = normalize(L + (0,250,0)) 再向 (0,1,0) lerp 0.55 后归一化
        var strike: LighthouseStrike? = null
        for (s in timeline.strikes()) {
            val r = LighthouseStormTimeline.flashResponse(timeline.cycleT - s.t)
            if (r.flash > flash) { flash = r.flash; strike = s }
            if (r.glow > glow) glow = r.glow
        }
        GLES30.glUniform1f(prog.loc("uFlash"), flash)
        GLES30.glUniform1f(prog.loc("uCloudGlow"), glow)
        // 原型 uGlowR=600 / uFlashR=750 是**常量**（`h` 初值表，从未逐帧更新）
        GLES30.glUniform1f(prog.loc("uGlowR"), GLOW_R)
        GLES30.glUniform1f(prog.loc("uFlashR"), FLASH_R)
        GLES30.glUniform3f(prog.loc("uFlashColor"), 0.72f, 0.82f, 1f)
        strike?.let { s ->
            GLES30.glUniform3f(prog.loc("uFlashPos"), s.x, s.y, s.z)
            // dir = normalize((x, y+250, z))
            val dx = s.x.toDouble()
            val dy = s.y.toDouble() + 250.0
            val dz = s.z.toDouble()
            val len = Math.sqrt(dx * dx + dy * dy + dz * dz)
            val nx = dx / len
            val ny = dy / len
            val nz = dz / len
            // lerp(dir, (0,1,0), 0.55) 后归一化
            val mx = nx * 0.45
            val my = ny * 0.45 + 0.55
            val mz = nz * 0.45
            val ml = Math.sqrt(mx * mx + my * my + mz * mz)
            GLES30.glUniform3f(
                prog.loc("uFlashDir"),
                (mx / ml).toFloat(), (my / ml).toFloat(), (mz / ml).toFloat(),
            )
        } ?: GLES30.glUniform3f(prog.loc("uFlashDir"), 0f, 1f, 0f)
    }

    private fun uploadLamp(prog: Prog, p: LighthouseParams, g: LighthouseAudioGains) {
        // 原型 te()：Ne = atan(tanX/3)、Ue = dh·sin(Ne)、Ie = -dh·cos(Ne)（视差构图）
        val tanX = TAN_Y * (renderW.toFloat() / renderH)
        val ne = Math.atan(tanX / 3.0)
        val ue = DH * Math.sin(ne)
        val ie = -DH * Math.cos(ne)
        // uLampPos = (Ue, _a + fh, Ie)（原型 _a=5.5、fh=22.25 ⇒ 27.75）
        GLES30.glUniform3f(prog.loc("uLampPos"), ue.toFloat(), LAMP_BASE_Y + LAMP_HEIGHT, ie.toFloat())
        GLES30.glUniform3f(prog.loc("uLampColor"), 1f, 0.9f, 0.72f)
        GLES30.glUniform1f(prog.loc("uLampPower"), p.lamp * (1f + g.lampDelta))
        GLES30.glUniform1f(prog.loc("uMist"), p.mist * (1f + g.mistDelta))
        // uRock[0] = (Ue, Ie, 22, 0)；uRock[i+1] = (Ue+Qe.x, Ie+Qe.z, Qe.r, 1)（原型 _h 表）
        GLES30.glUniform4f(prog.loc("uRock[0]"), ue.toFloat(), ie.toFloat(), 22f, 0f)
        GLES30.glUniform4f(prog.loc("uRock[1]"), (ue - 38f).toFloat(), (ie + 13f).toFloat(), 6f, 1f)
        GLES30.glUniform4f(prog.loc("uRock[2]"), (ue + 31f).toFloat(), (ie + 21f).toFloat(), 4.5f, 1f)
        GLES30.glUniform4f(prog.loc("uRock[3]"), (ue - 17f).toFloat(), (ie + 35f).toFloat(), 3.6f, 1f)
        val az = BEAM_BASE + 2.0 * Math.PI * timeline.gtime / BEAM_PERIOD
        val beamDirX = (Math.cos(az) * Math.cos(BEAM_TILT)).toFloat()
        val beamDirY = (-Math.sin(BEAM_TILT)).toFloat()
        val beamDirZ = (Math.sin(az) * Math.cos(BEAM_TILT)).toFloat()
        GLES30.glUniform3f(
            prog.loc("uBeamDir"),
            beamDirX, beamDirY, beamDirZ,
        )
        // 原型：dt = max(0, dot(uBeamDir, normalize(uCamPos - uLampPos)))，uBeamFacing = dt^60
        val toCamX = 0f - ue.toFloat()
        // A7：与 uCamPos / cameraView().ey 同源，微震时灯束朝向计算不脱节。
        val toCamY = CAM_HEIGHT + g.camYOffset - (LAMP_BASE_Y + LAMP_HEIGHT)
        val toCamZ = 0f - ie.toFloat()
        val tcLen = Math.sqrt(toCamX.toDouble() * toCamX + toCamY.toDouble() * toCamY + toCamZ.toDouble() * toCamZ)
        val dt = Math.max(0.0, (beamDirX * toCamX + beamDirY * toCamY + beamDirZ * toCamZ) / tcLen)
        GLES30.glUniform1f(prog.loc("uBeamFacing"), Math.pow(dt, 60.0).toFloat())
        // 原型：uLampUv = 灯位投影 NDC → uv（te() 里 lt.project(m)）
        val lampWorld = floatArrayOf(ue.toFloat(), LAMP_BASE_Y + LAMP_HEIGHT, ie.toFloat(), 1f)
        val view = cameraView()
        val proj = perspectiveMatrix(FOV_Y_RAD, renderW.toFloat() / renderH, NEAR_PLANE, FAR_PLANE)
        val clip = matMul(proj, matMul(view, lampWorld))
        GLES30.glUniform2f(
            prog.loc("uLampUv"),
            (clip[0] / clip[3] * 0.5f + 0.5f),
            (clip[1] / clip[3] * 0.5f + 0.5f),
        )
        // 原型：uRainSlant = wind*(1 + 0.13·sin(gtime·0.83)·sin(gtime·0.31+1.7)) · 0.62
        val gtime = timeline.gtime
        val wobble = 0.13 * Math.sin(gtime * 0.83) * Math.sin(gtime * 0.31 + 1.7)
        GLES30.glUniform1f(prog.loc("uRainSlant"), (p.wind * (1.0 + wobble) * 0.62).toFloat())
        GLES30.glUniform1f(prog.loc("uBeamOuter"), BEAM_OUTER)
    }

    /**
     * 4×4 行主序矩阵 × 列向量（齐次坐标）。
     *
     * 防御：上游若给出 3 分量向量（缺 w），按 w=1 补全成齐次点——
     * 否则 v[3] 越界会让 GL 渲染线程直接崩（灯塔曾因此整场消失，
     * 崩溃栈 `length=3; index=3` 即此形态）。
     */
    private fun matMul(m: FloatArray, v: FloatArray): FloatArray {
        val vx = FloatArray(4) { i -> if (i < v.size) v[i] else if (i == 3) 1f else 0f }
        return floatArrayOf(
            m[0] * vx[0] + m[4] * vx[1] + m[8] * vx[2] + m[12] * vx[3],
            m[1] * vx[0] + m[5] * vx[1] + m[9] * vx[2] + m[13] * vx[3],
            m[2] * vx[0] + m[6] * vx[1] + m[10] * vx[2] + m[14] * vx[3],
            m[3] * vx[0] + m[7] * vx[1] + m[11] * vx[2] + m[15] * vx[3],
        )
    }

    private fun uploadWaves(prog: Prog, p: LighthouseParams) {
        // 原型 vh/yh 表 + x0() 装配（§6.4 / P-12）：4 组 × 8 个 vec4，⛔ 不吃运行时参数
        val packs = LighthouseWavePack.packs()
        GLES30.glUniform4fv(prog.loc("uWaveA"), LighthouseWavePack.WaveUniforms.COUNT, packs.waveA, 0)
        GLES30.glUniform4fv(prog.loc("uWaveB"), LighthouseWavePack.WaveUniforms.COUNT, packs.waveB, 0)
        GLES30.glUniform4fv(prog.loc("uWaveC"), LighthouseWavePack.WaveUniforms.COUNT, packs.waveC, 0)
        GLES30.glUniform4fv(prog.loc("uDetail"), LighthouseWavePack.WaveUniforms.COUNT, packs.detail, 0)
        // A1（方案 §8.2）：waveAmp *= 1 + waveAmpDelta（上限 +35%）。
        // 静音时 delta=0 ⇒ 原值，A-0 基线不变。
        val waveAmp = p.waveAmp * (1f + audio.current.waveAmpDelta)
        GLES30.glUniform1f(prog.loc("uWaveAmp"), waveAmp)
        // 原型：uWaveCrest = 2.6 * waveAmp（用调制后的值，保持 crest/amp 同相同比）
        GLES30.glUniform1f(prog.loc("uWaveCrest"), 2.6f * waveAmp)
        GLES30.glUniform1f(prog.loc("uDetailAmp"), p.detailAmp)
        // A2（方案 §8.2）：whitecap = max(whitecap, whitecapFloor)（上限 0.55）。
        GLES30.glUniform1f(prog.loc("uWhitecap"), maxOf(p.whitecap, audio.current.whitecapFloor))
    }

    private fun uploadSeaModulation(prog: Prog, p: LighthouseParams) {
        // ⛔ 这五个值是原型 `h` 的**初值**（原型从未逐帧更新它们，@576925 实测）：
        //   uSunSpec=.001 / uLampSpec=.03 / uWaterDeep=(.01,.04,.055) /
        //   uWaterScatter=(.018,.13,.14) / uSSSColor=(.08,.72,.58)。
        // ⛔ 曾经写成 (0.02,0.05,0.09)/(0.06,0.16,0.18)/(0.12,0.32,0.28)/1/p.lamp ——
        //   那是开发方案 §6 的「理想值」，不是原型；uSunSpec 大了 1000 倍 ⇒ 海面高光
        //   一片糊（真机「海面阳光太虚」的根因），SSS 的 0.72 绿松石没了 ⇒ 波峰不发光。
        GLES30.glUniform3f(prog.loc("uWaterDeep"), 0.01f, 0.04f, 0.055f)
        GLES30.glUniform3f(prog.loc("uWaterScatter"), 0.018f, 0.13f, 0.14f)
        GLES30.glUniform3f(prog.loc("uSSSColor"), 0.08f, 0.72f, 0.58f)
        GLES30.glUniform1f(prog.loc("uSunSpec"), 0.001f)
        GLES30.glUniform1f(prog.loc("uLampSpec"), 0.03f)
        GLES30.glUniform2f(
            prog.loc("uFoamDrift"),
            LighthouseWrap.foam(timeline.drift.foam[0]),
            LighthouseWrap.foam(timeline.drift.foam[1]),
        )
    }

    // ── 资源 ────────────────────────────────────────────────────────────

    private fun spectrumFrame() = runCatching {
        (appContext as NasMusicApp).playerManager.spectrumRepository.frame
    }.getOrNull()

    private fun buildFullscreenQuad() {
        val vao = IntArray(1)
        GLES30.glGenVertexArrays(1, vao, 0)
        fullscreenVao = vao[0]
        val vbo = IntArray(1)
        GLES30.glGenBuffers(1, vbo, 0)
        val data = floatArrayOf(
            -1f, -1f, 0f, 0f,
            3f, -1f, 2f, 0f,
            -1f, 3f, 0f, 2f,
        )
        GLES30.glBindVertexArray(fullscreenVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER, data.size * 4,
            java.nio.FloatBuffer.wrap(data), GLES30.GL_STATIC_DRAW,
        )
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, 8)
        GLES30.glBindVertexArray(0)
    }

    private fun buildSea() {
        val divisor = level.seaDivisor
        val aspect = renderW.toDouble() / renderH
        // 抽稀倍率与画幅比都没变、且网格还在当前上下文里 ⇒ 不重建（15 万顶点是 CPU 开销；
        // 换档只改 L 时画幅比只有舍入级差异，几何上等价）。
        if (sea != null && seaVao != 0 && seaDivisorBuilt == divisor && Math.abs(seaAspectBuilt - aspect) < 1e-4) {
            return
        }
        seaDivisorBuilt = divisor
        seaAspectBuilt = aspect

        // 旧网格还留在当前上下文里 ⇒ 先删（换档重建时不再泄漏）
        if (seaVao != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(seaVao), 0)
        if (seaVbo != 0) GLES30.glDeleteBuffers(2, intArrayOf(seaVbo, seaIbo), 0)
        seaVao = 0
        seaVbo = 0
        seaIbo = 0

        // 原型 te()：相机基座绕 X 俯角 atan(Wn/3) ⇒ 海面网格的 fwd/up 随之旋转
        val pitch = Math.atan(TAN_Y / 3.0)
        val sinP = Math.sin(pitch).toFloat()
        val cosP = Math.cos(pitch).toFloat()
        val geom = LighthouseSeaGeometry(
            fwd = floatArrayOf(0f, -sinP, -cosP),
            right = floatArrayOf(1f, 0f, 0f),
            up = floatArrayOf(0f, cosP, -sinP),
            tanX = TAN_Y * (renderW.toFloat() / renderH),
            tanY = TAN_Y,
            camY = CAM_HEIGHT,
            horizonNdc = 1f / 3f,
            divisor = divisor,
        ).build()
        sea = geom

        val vao = IntArray(1)
        GLES30.glGenVertexArrays(1, vao, 0)
        seaVao = vao[0]
        val bufs = IntArray(2)
        GLES30.glGenBuffers(2, bufs, 0)
        seaVbo = bufs[0]
        seaIbo = bufs[1]

        GLES30.glBindVertexArray(seaVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, seaVbo)
        // ⚠️ 必须**交错**排布（每顶点 12 B 位置 + 4 B aSpacing = 16 B）。
        // ⛔ 曾经写成「先 put(positions) 再 put(spacing)」的**顺序**布局，却仍按
        // `stride=16 / spacing 偏移 = positions.size*4` 去取 ⇒ 顶点实际读到的是
        // 相邻顶点的 z 分量与远端平面值 ⇒ 海面化成一片竖直条纹（E57 首测画面）。
        val vertexCount = geom.spacing.size
        val verts = java.nio.ByteBuffer.allocateDirect(vertexCount * 16)
            .order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()
        for (i in 0 until vertexCount) {
            verts.put(geom.positions[i * 3])
            verts.put(geom.positions[i * 3 + 1])
            verts.put(geom.positions[i * 3 + 2])
            verts.put(geom.spacing[i])
        }
        verts.position(0)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.capacity() * 4, verts, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 16, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, 16, 12)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, seaIbo)
        val idx = java.nio.ByteBuffer.allocateDirect(geom.indices.size * 4)
            .order(java.nio.ByteOrder.nativeOrder()).asIntBuffer()
        idx.put(geom.indices)
        idx.position(0)
        GLES30.glBufferData(
            GLES30.GL_ELEMENT_ARRAY_BUFFER, idx.capacity() * 4, idx, GLES30.GL_STATIC_DRAW,
        )
        GLES30.glBindVertexArray(0)
    }

    private fun buildLighthouse() {
        val old = lighthouse
        if (old != null) LighthouseLighthouseMesh.release(old)
        lighthouse = LighthouseLighthouseMesh.build()
    }

    /**
     * 上传 64³ 噪声体（原型 `new Ei(Jc(64),64,64,64)`：RGBA + UnsignedByte + Repeat + LinearMipmapLinear）。
     *
     * ✅ 2026-12-05 真机对账：`noise.data` 的 SHA-256 与原型一致（`99dc574b…`）、GPU 切片读回逐体素
     *    一致、`texImage3D` / `generateMipmap` 均无 GL 错误 ⇒ 上传路径已排除，排查画面问题时不必再怀疑它
     *    （噪声生成本身由 `LighthouseNoiseGoldenTest` 钉死）。
     */
    private fun uploadNoise() {
        val id = IntArray(1)
        GLES30.glGenTextures(1, id, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, id[0])
        GLES30.glTexImage3D(
            GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGBA8,
            noise.size, noise.size, noise.size, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE,
            java.nio.ByteBuffer.wrap(noise.data),
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_3D)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, 0)
        noiseTex = id[0]
    }

    private var noiseTex = 0

    private fun bindNoise(unit: Int) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, noiseTex)
    }

    private fun blit(prog: Prog, from: Target, to: Target, dx: Float, dy: Float) {
        bindTarget(to, if (to === bloomA || to === bloomB) maxOf(4, renderW / 4) else skyW,
            if (to === bloomA || to === bloomB) maxOf(4, renderH / 4) else skyH)
        GLES30.glUseProgram(prog.id)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, from.tex)
        GLES30.glUniform1i(prog.loc("tSrc"), 0)
        GLES30.glUniform2f(prog.loc("uDir"), dx, dy)
        drawFullscreen(prog)
    }

    private fun drawFullscreen(prog: Prog) {
        GLES30.glBindVertexArray(fullscreenVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glBindVertexArray(0)
    }

    private fun bindTarget(t: Target, w: Int, h: Int) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, t.fbo)
        GLES30.glViewport(0, 0, w, h)
    }

    /**
     * 探测 `RGBA16F` 颜色目标是否真的可渲染（需要 `EXT_color_buffer_half_float`）。
     *
     * ⛔ 不能只看扩展字符串：只要 FBO 不完整，本函数就返回 false，整场回落 RGBA8
     * （没有光晕但画面正常）。ES 3.0 里 `RGBA16F` 纹理本身是核心功能，
     * 受限的是「能否作为渲染目标」。
     */
    private fun probeHalfFloatTargets(): Boolean {
        // 先清掉可能挂着的错误，避免把旧错误算到这一次头上
        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) { /* drain */ }

        val tex = IntArray(1)
        GLES30.glGenTextures(1, tex, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, 4, 4, 0,
            GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, null,
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        val fbo = IntArray(1)
        GLES30.glGenFramebuffers(1, fbo, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D, tex[0], 0,
        )
        val complete = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
        val noError = GLES30.glGetError() == GLES30.GL_NO_ERROR
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glDeleteFramebuffers(1, fbo, 0)
        GLES30.glDeleteTextures(1, tex, 0)
        return complete && noError
    }

    private fun createColorTarget(t: Target, w: Int, h: Int) {
        val tex = IntArray(1)
        GLES30.glGenTextures(1, tex, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
        // 原型所有颜色目标都是 `HalfFloat`（three.js `Jt=1016`）。用 RGBA8 会把 HDR 夹到 1.0
        // ⇒ 亮部提取几乎取不到东西 ⇒ **整场没有 bloom**（灯塔/闪电的光晕全靠它）。
        // 不支持 `EXT_color_buffer_half_float` 的老机由 [halfFloatTargets] 回落 RGBA8，
        // ⛔ 不会黑屏，只是没有光晕。
        val internal = if (halfFloatTargets) GLES30.GL_RGBA16F else GLES30.GL_RGBA8
        val type = if (halfFloatTargets) GLES30.GL_HALF_FLOAT else GLES30.GL_UNSIGNED_BYTE
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, internal, w, h, 0,
            GLES30.GL_RGBA, type, null,
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        val fbo = IntArray(1)
        GLES30.glGenFramebuffers(1, fbo, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D, tex[0], 0,
        )
        t.fbo = fbo[0]
        t.tex = tex[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun createSceneTarget() {
        createColorTarget(scene, renderW, renderH)
        val tex = IntArray(1)
        GLES30.glGenTextures(1, tex, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_DEPTH_COMPONENT24, renderW, renderH, 0,
            GLES30.GL_DEPTH_COMPONENT, GLES30.GL_UNSIGNED_INT, null,
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        depthTex = tex[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, scene.fbo)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT,
            GLES30.GL_TEXTURE_2D, depthTex, 0,
        )
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun releaseTargets() {
        for (t in listOf(sky, skyB, refl, scene, bloomA, bloomB)) {
            if (t.fbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(t.fbo), 0)
            if (t.tex != 0) GLES30.glDeleteTextures(1, intArrayOf(t.tex), 0)
            t.fbo = 0
            t.tex = 0
        }
        if (depthTex != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(depthTex), 0)
            depthTex = 0
        }
    }

    /**
     * 主线程提交释放请求时读一次代次；GL 线程执行时若代次已变（上下文重建），
     * 旧句柄名已失效甚至被新对象复用 ⇒ ⛔ 不能删，直接跳过（同 E52 的 contextGeneration）。
     */
    fun currentGeneration(): Int = contextGeneration

    /** GL 线程释放全部资源（仅当代次与提交时一致）。 */
    fun releaseGlIfCurrent(expectedGeneration: Int) {
        if (contextGeneration != expectedGeneration) {
            android.util.Log.w("Lighthouse", "skip release: context generation changed")
            return
        }
        releaseGl()
    }

    /** `onExit`：GL 线程释放全部资源。 */
    fun releaseGl() {
        releaseTargets()
        if (noiseTex != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(noiseTex), 0)
            noiseTex = 0
        }
        if (seaVao != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(seaVao), 0)
        if (seaVbo != 0) GLES30.glDeleteBuffers(2, intArrayOf(seaVbo, seaIbo), 0)
        if (fullscreenVao != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(fullscreenVao), 0)
        val mesh = lighthouse
        if (mesh != null) LighthouseLighthouseMesh.release(mesh)
        lighthouse = null
        releasePrograms()
    }

    // ── 矩阵数学（原型 three.js：PerspectiveCamera / Object3D.position） ────────

    /** 原型 `m = new PerspectiveCamera(40, Pe, 1.5, 90000)`。 */
    private fun perspectiveMatrix(fovRad: Float, aspect: Float, near: Float, far: Float): FloatArray {
        val f = 1f / Math.tan(fovRad / 2.0).toFloat()
        val nf = 1f / (near - far)
        return floatArrayOf(
            f / aspect, 0f, 0f, 0f,
            0f, f, 0f, 0f,
            0f, 0f, (far + near) * nf, -1f,
            0f, 0f, 2f * far * near * nf, 0f,
        )
    }

    /**
     * 相机视图矩阵：`pos = (0, CAM_HEIGHT, 0)`、俯角 `atan(TAN_Y / 3)`。
     *
     * 原型是 **`m.rotation.set(-atan(Wn/3), 0, 0)`，没有 `lookAt`**，所以这里也不该走
     * 「目标点」口径。⛔ 曾经把「视线方向」直接当「目标点」传进 `lookAtMatrix`
     * （`(0, -sinP, -cosP)` 是单位方向，目标点应是 `eye + dir`）⇒ 视线被算成
     * 俯视 ≈ **88°** ⇒ 灯塔 / 礁石 / 悬崖全部掉出画面（E57 第二次真机反馈「啥也看不出来」）。
     *
     * 现在直接用与 `uCamFwd` / `uCamUp` / `uCamRight` **完全相同的基向量**构造 ⇒
     * 着色器里的射线与矩阵里的视图不可能再各说各话。
     */
    private fun cameraView(): FloatArray {
        val pitch = Math.atan(TAN_Y / 3.0)
        val sinP = Math.sin(pitch).toFloat()
        val cosP = Math.cos(pitch).toFloat()
        return viewFromBasis(
            right = floatArrayOf(1f, 0f, 0f),
            up = floatArrayOf(0f, cosP, -sinP),
            fwd = floatArrayOf(0f, -sinP, -cosP),
            // A7：眼点随微震上移，保证 viewMatrix 与 uCamPos 同源（否则灯束方向错位）。
            ex = 0f, ey = CAM_HEIGHT + audio.current.camYOffset, ez = 0f,
        )
    }

    /** 由正交基 + 眼点构造视图矩阵（列主序，`right/up/-fwd` 为三行）。 */
    private fun viewFromBasis(
        right: FloatArray,
        up: FloatArray,
        fwd: FloatArray,
        ex: Float,
        ey: Float,
        ez: Float,
    ): FloatArray {
        val zx = -fwd[0]
        val zy = -fwd[1]
        val zz = -fwd[2]
        return floatArrayOf(
            right[0], up[0], zx, 0f,
            right[1], up[1], zy, 0f,
            right[2], up[2], zz, 0f,
            -(right[0] * ex + right[1] * ey + right[2] * ez),
            -(up[0] * ex + up[1] * ey + up[2] * ez),
            -(zx * ex + zy * ey + zz * ez),
            1f,
        )
    }

    /** 4×4 列主序矩阵乘 `a · b`（与 GLSL `a * b` 同义）。 */
    private fun mul4(a: FloatArray, b: FloatArray): FloatArray = FloatArray(16) { i ->
        val col = i / 4
        val row = i % 4
        a[row] * b[col * 4] +
            a[4 + row] * b[col * 4 + 1] +
            a[8 + row] * b[col * 4 + 2] +
            a[12 + row] * b[col * 4 + 3]
    }

    /** 平移矩阵（礁石容器 D / 灯塔节点 N）。 */
    private fun translationMatrix(x: Float, y: Float, z: Float): FloatArray =
        floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f,
            0f, 0f, 1f, 0f,
            x, y, z, 1f,
        )

    private fun pumpFps() {
        fpsFrames++
        val now = System.nanoTime()
        if (fpsSince == 0L) fpsSince = now
        val dur = (now - fpsSince) / 1e9
        if (dur >= 1.0) {
            fps = (fpsFrames / dur).toFloat()
            fpsFrames = 0
            fpsSince = now
        }
    }

    /**
     * 启动自检（每个 GL 表面一条）：首帧所有 pass 跑完后，读回天空 program 关键 uniform 的
     * **实际生效值**并打一条 logcat（`adb logcat -d -s Lighthouse`）。
     *
     * ⛔ 为什么必须「读回」而不是看 Kotlin 侧的值：uniform **类型不匹配**时（例如对 `vec2` 用
     *    `glUniform4f`）GL 只置错误标志（INVALID_OPERATION）、不抛异常，uniform 保持初始值。
     *    2026-12-05 真机事故：`uSkyRect` 被写成 4f ⇒ 恒为 (0,0) ⇒ 天空纹理每一行都是同一条
     *    朝下射线 ⇒ 无云、无日盘。当时 Kotlin 侧的日志「看起来」全部正常，追了六轮
     *    （mip 层级 / 驱动常量折叠 / 云遮挡 / 噪声体 …）才由这条读回定位。
     *    静态门禁：`LighthouseUniformUploadGateTest`（逐条对账 glUniform 调用与声明类型）。
     */
    private fun logSkyUniformsOnce() {
        val prog = skyProg ?: return
        android.util.Log.d(
            "Lighthouse",
            "selfCheck gl=" + glRenderer + " | " + glVersion +
                " view=" + viewW + "x" + viewH + " dpr=" + String.format("%.2f", density) +
                " level=" + levelIndex + " surface=" + renderW + "x" + renderH +
                " sky=" + skyW + "x" + skyH +
                " halfFloat=" + halfFloatTargets +
                " " + uniF(prog, "uSkyRect", 2) + " " + uniF(prog, "uSunDisk", 3) + " " +
                uniF(prog, "uSunDir", 3) + " " + uniF(prog, "uSunRad", 1) + " " +
                uniF(prog, "uCoverage", 1) + " " + uniF(prog, "uCloudBase", 1) + " " +
                uniF(prog, "uCloudTop", 1) + " " + uniF(prog, "uCloudSigma", 1) + " " +
                uniF(prog, "uMaxDist", 1) + " profile=" + level.profile +
                " seaLinked=" + linkedOf(seaProg) + " meshLinked=" + linkedOf(meshProg) +
                " seaVao=" + seaVao + " seaCount=" + (sea?.indices?.size ?: 0) +
                " meshParts=" + (lighthouse?.parts?.size ?: 0) +
                " sceneFbo=" + sceneFboStatus(),
        )
    }

    /** program 是否真的链接成功（`link()` 失败只打日志，不抛异常 ⇒ 只能查状态）。 */
    private fun linkedOf(p: Prog?): Boolean {
        if (p == null || p.id == 0) return false
        val out = IntArray(1)
        GLES30.glGetProgramiv(p.id, GLES30.GL_LINK_STATUS, out, 0)
        return out[0] != 0
    }

    /** `scene` FBO 的完整性状态（非 COMPLETE 时海面/灯塔整块画不出来）。 */
    private fun sceneFboStatus(): Int {
        if (scene.fbo == 0) return -1
        val prev = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_FRAMEBUFFER_BINDING, prev, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, scene.fbo)
        val st = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, prev[0])
        return st
    }

    /** 读回 program 里一个 float / vecN uniform 的**实际生效值**（诊断用；`n` = 分量数）。 */
    private fun uniF(prog: Prog, name: String, n: Int): String {
        val loc = prog.loc(name)
        if (loc < 0) return "$name=NA"
        val b = java.nio.ByteBuffer.allocateDirect(4 * 4)
            .order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()
        GLES30.glGetUniformfv(prog.id, loc, b)
        val parts = (0 until n).map { String.format("%.5g", b.get(it)) }
        return name + "=[" + parts.joinToString(",") + "]"
    }

    // ── 着色器档次（sky / skyHemi / post 随档位换绑）─────────────────────────

    /**
     * 让 sky / skyHemi / post 三个 program 属于**当前档位**的着色器档次（GL 线程）。
     *
     * 8 个 program 里只有这三个的源码随档次变（`#define` 步数），所以只有它们需要换绑；其余 5 个
     * 链接一次、用到上下文销毁。按档次各缓存一份 ⇒ 每个档次只在本上下文里**第一次**用到它时付一次
     * 链接耗时，之后再换绑是零成本的。
     *
     * ⛔ 换绑一律发生在出图之前：[onSurfaceCreated] 里是首次链接（按当前档位），[onDrawFrame] 里紧挨
     * 七个 pass（自适应刚改完档位）。GL 的 uniform 是 per-program 的，而这三个 program 的全部 uniform
     * （含采样器单元）都由各 pass 每帧重新上传 ⇒ 换绑后的 program 画的第一帧就是完整的。
     *
     * 运行期真的换了档次时：那一下链接的卡顿要从时间轴（[lastNs] 清零 ⇒ 下一帧 dt = 0）与自适应统计
     * （[skipFrames]）里剔掉；天空纹理按新步数立刻重算（节流档不必等到下一个 skyEvery）。
     */
    private fun ensureProfile() {
        val want = level.profile
        if (linkedProfile == want && skyProg != null && hemiProg != null && postProg != null) return
        val had = linkedProfile
        val t0 = System.nanoTime()
        val cached = profileProgs[want]
        var keptPrevious = false
        val progs: ProfileProgs = if (cached != null) {
            cached
        } else {
            val fresh = linkProfile(want)
            val previous = if (had != null) profileProgs[had] else null
            val chosen = if (previous != null && !allLinked(fresh)) {
                // 新档次链接失败（`link()` 已逐个 Log.e）。这种 program 不能用：glUseProgram 被拒后
                // **上一个 program 仍留在位**，画面会花 ⇒ 沿用切换前那三个 —— 画面与切换前一致，只是没提速。
                // 首次链接就失败（还没有可沿用的）不在此列：照旧交给各 pass，selfCheck 会打出一串 NA。
                deleteProfileProgs(fresh)
                keptPrevious = true
                previous
            } else {
                fresh
            }
            // 替补也进缓存 ⇒ 停在本档位期间不会每帧重链接；要重试得等新上下文（那边会清缓存）。
            profileProgs[want] = chosen
            chosen
        }
        val linkedMs = (System.nanoTime() - t0) / 1e6
        skyProg = progs.sky
        hemiProg = progs.hemi
        postProg = progs.post
        linkedProfile = want
        // 首次链接（onSurfaceCreated）不算「换档次」：跳帧 / 热身那边已经自己安排好了
        if (had == null || had == want) return
        android.util.Log.d(
            "Lighthouse",
            "adaptive: shaders -> " + want.name + " (linked " + String.format("%.0f", linkedMs) + " ms" +
                (if (keptPrevious) ", link FAILED: keeping " + had.name + ")" else ")"),
        )
        skipFrames = 2
        // ⛔ 升档探测进行中（6 → 5 这一次正是探测）不 restartWindow：它会清掉控制器里的探测标志 ⇒ 探上去的档
        //    即使不宽裕（17.5–22 ms）也退不回来。链接卡顿不靠它也挡在统计之外：lastNs 清零让下一帧 dt = 0，
        //    skipFrames 再盖住之后两帧（与 resizeTargets 换档时是同一套办法）。
        if (!upProbePending) adaptive.restartWindow(warmFrames = 2)
        lastNs = 0L
        skyDirty = true
    }

    /** 某个档次的三个 program：sky / skyHemi / post 的源码按 [profile] 取，VS 共用全屏三角形。 */
    private fun linkProfile(profile: LighthouseShaderProfile): ProfileProgs = ProfileProgs(
        sky = linkFullscreen(LighthouseShaders.sky(profile)),
        hemi = linkFullscreen(LighthouseShaders.skyHemi(profile)),
        post = linkFullscreen(LighthouseShaders.post(profile)),
    )

    /**
     * 全屏三角形 program（共用 VS + 片元源码）。链接后**没有**需要保留的设置 —— 采样器单元与其余
     * uniform 全部由各 pass 每帧上传 ⇒ [onSurfaceCreated]（blit / bright / blur）与 [ensureProfile]
     * （sky / skyHemi / post，含运行期换绑）走同一条路，新 program 的首帧即完整。
     */
    private fun linkFullscreen(fs: String): Prog =
        Prog(link(LighthouseShaders.fullscreenVs(), fs, fsAttrs))

    /** [link] 失败时只 `Log.e`、照样返回 program 名 ⇒ 只有回读链接状态才知道成没成。 */
    private fun isLinked(prog: Prog): Boolean {
        val ok = IntArray(1)
        GLES30.glGetProgramiv(prog.id, GLES30.GL_LINK_STATUS, ok, 0)
        return ok[0] != 0
    }

    private fun allLinked(p: ProfileProgs): Boolean =
        isLinked(p.sky) && isLinked(p.hemi) && isLinked(p.post)

    private fun deleteProfileProgs(p: ProfileProgs) {
        GLES30.glDeleteProgram(p.sky.id)
        GLES30.glDeleteProgram(p.hemi.id)
        GLES30.glDeleteProgram(p.post.id)
    }

    /**
     * 释放全部 program 并清空档次缓存（上下文还活着时用 —— [releaseGl]）。
     * ⛔ 新上下文里**不能**走这里：旧 program 名已随旧上下文作废，拿去删只会误删新上下文里的同名对象
     * ⇒ [onSurfaceCreated] 只做 `profileProgs.clear()`。
     */
    private fun releasePrograms() {
        // 缓存里的 id 去重后再删：LOW 链接失败时缓存的是上一档次的替补 ⇒ 同一组 id 挂在两个档次下
        val ids = mutableSetOf<Int>()
        for (p in profileProgs.values) {
            ids += p.sky.id
            ids += p.hemi.id
            ids += p.post.id
        }
        for (prog in listOfNotNull(blitProg, seaProg, meshProg, brightProg, blurProg)) ids += prog.id
        for (id in ids) GLES30.glDeleteProgram(id)
        profileProgs.clear()
        linkedProfile = null
        skyProg = null
        hemiProg = null
        postProg = null
        blitProg = null
        seaProg = null
        meshProg = null
        brightProg = null
        blurProg = null
    }

    private fun link(vs: String, fs: String, attribs: Array<Pair<Int, String>> = emptyArray()): Int {
        val v = compile(GLES30.GL_VERTEX_SHADER, vs)
        val f = compile(GLES30.GL_FRAGMENT_SHADER, fs)
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, v)
        GLES30.glAttachShader(p, f)
        // ⛔ 必须在 link 之前绑定：GLES 3.0 的属性位置默认由链接器自选
        for ((index, name) in attribs) GLES30.glBindAttribLocation(p, index, name)
        GLES30.glLinkProgram(p)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) {
            android.util.Log.e("Lighthouse", "link failed: " + GLES30.glGetProgramInfoLog(p))
        }
        GLES30.glDeleteShader(v)
        GLES30.glDeleteShader(f)
        return p
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src)
        GLES30.glCompileShader(s)
        val ok = IntArray(1)
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            android.util.Log.e("Lighthouse", "compile failed: " + GLES30.glGetShaderInfoLog(s))
        }
        return s
    }

    companion object {
        /** §2.1：相机高 30（`Xo`）、`tan(20°)`。 */
        const val CAM_HEIGHT = 30f
        const val TAN_Y = 0.363_97f

        /**
         * 原型 `new PerspectiveCamera(40, …)` 的**纵向视场角**（弧度）。
         *
         * ⛔ 不要写 `TAN_Y * 2`：那是把「正切值」当弧度用 ⇒ 实际视场 41.7°
         * （`f = 1/tan(0.364)` 而非 `1/tan(20°)`），物体会小 4.6%。
         */
        val FOV_Y_RAD = (2.0 * Math.atan(TAN_Y.toDouble())).toFloat()

        /** §2.1：灯塔水平距离 400（`dh`）、基座高 5.5（`_a`）、灯室高 22.25（`fh`）。 */
        const val DH = 400.0
        const val LAMP_BASE_Y = 5.5f
        const val LAMP_HEIGHT = 22.25f

        /** 原型 `uMaxDist` 初值 **16e3**（`h` 初值表 @576925；从未逐帧更新）。
         *  ⛔ 曾经写 30000 ⇒ 云的 raymarch 多 marching 一倍距离。 */
        const val CLOUD_MAX_DIST = 16000f

        /** §2.1：光束角 1.054 rad / 倾斜 2.5° / 周期 8 s。 */
        const val BEAM_BASE = 1.054
        const val BEAM_TILT = 0.043_63
        const val BEAM_PERIOD = 8.0

        /** 原型 near / far（`mh` / `gh`）：1.5 / 90000。 */
        const val NEAR_PLANE = 1.5f
        const val FAR_PLANE = 90000f

        /** 原型材质初值：`uBeamK=150`、`uBeamR0=40`、`uBeamOuter=cos(6.5°)`。 */
        const val BEAM_K = 150f
        const val BEAM_R0 = 40f
        val BEAM_OUTER = Math.cos(6.5 * Math.PI / 180.0).toFloat()

        /**
         * 太阳角半径：原型 `uSunRad = .75*ri` = **0.75°**（`h` 初值表 @576925）。
         * ⛔ 曾经写 0.0165（方案文档的占位值）⇒ 日盘比原型大 26%。
         */
        const val SUN_RAD = 0.013_090_0f

        /** 原型 `uGlowR=600` / `uFlashR=750`（**常量**，`h` 初值表；从未逐帧更新）。
         *  ⛔ 曾经按「glow×1800 / flash×2400」缩放 ⇒ 闪电光晕半径错。 */
        const val GLOW_R = 600f
        const val FLASH_R = 750f

        /** 单位阵（世界系组用）。 */
        val IDENTITY4 = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f,
        )
    }
}