package com.nasmusic.tv.visualizer.forest

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import com.nasmusic.tv.NasMusicApp
import com.nasmusic.tv.data.model.VisualQuality
import com.nasmusic.tv.visualizer.RenderContext
import com.nasmusic.tv.visualizer.forest.glsl.ForestCabinGlsl
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * E59「林溪木屋」GL 线程场景（方案 §5.2 / §9）。
 *
 * 渲染管线（11 个 program / 10 个 pass）：
 * ```
 * [0] 天空球      depthTest=off, depthWrite=off
 * [1] 阴影        depth-only FBO（太阳正交），只画投影体
 * [2] 不透明      terrain / plinth / cabin / trees / props / waterlife / wheel
 * [3] 水面        pond → creek（depthWrite=off, alpha）
 * [4] 泡沫/涟漪   踏石/水车落点涟漪环（alpha）
 * [5] 灯晕/窗光   加法精灵
 * [6] 炊烟        18 精灵（alpha）
 * [7] 花粉        150 点（加法）
 * [8] 上下暗角    全屏 quad（最后画）
 * ```
 *
 * 音频：GL 线程自拉 `(appContext as NasMusicApp).playerManager.spectrumRepository.frame`
 * （与 E57 同路径），经 [ForestCabinAudioMap] 得到 12 条增益；静音时全部为 0 ⇒ 原型基线。
 */
internal class ForestCabinScene(private val appContext: Context) : GLSurfaceView.Renderer {

    // ── 可配置项 ────────────────────────────────────────────────────────────

    /** 相机极慢环绕开关（§3.2；关掉后与原型静止帧逐帧对照）。 */
    var cameraDrift: Boolean = true

    /** 请求把 Surface 缓冲区设成指定尺寸（GL 线程回调；承载 View 转到主线程执行）。 */
    var onRenderSizeChanged: ((Int, Int) -> Unit)? = null

    @Volatile
    private var viewW = 0

    @Volatile
    private var viewH = 0

    private val density: Float = appContext.resources.displayMetrics.density

    // ── 状态 ────────────────────────────────────────────────────────────────

    private var levelIndex = 0
    private var pinnedLevel = -1
    private val level: ForestCabinQuality.Level get() = ForestCabinQuality.level(levelIndex)

    private var barCount = ForestCabinAudioMap.SPECTRUM_BARS

    private val audio = ForestCabinAudioMap()
    private val bars = ForestCabinBars()
    private val ripples = ForestCabinRipples()

    private var time = 0f
    private var flowTime = 0f
    private var wheelAngle = 0f
    private var lastNs = 0L
    private var lastBeatSeq = -1L
    private var lastUploadedBarsSilent = true

    // 帧率 / 自适应
    private var fpsFrames = 0
    private var fpsSinceNs = 0L
    private var fps = 0f
    private var frameMsWindow = DoubleArray(ForestCabinQuality.WINDOW_FRAMES)
    private var frameMsCount = 0
    private var frameMsCursor = 0
    private var upFrames = 0
    private var cooldownMs = 0.0
    private var prevFence = 0L
    private var prevFenceNs = 0L
    /** 审查 M5：着色器编译失败后的重试节流（ms）。 */
    private var lastProgRetryMs = 0L

    // 上下文代次（GL 资源释放用）
    @Volatile
    private var generation = 0

    private var renderW = 1
    private var renderH = 1

    // ── GL 对象 ────────────────────────────────────────────────────────────

    private class Prog(val id: Int) {
        private val locs = HashMap<String, Int>()
        fun loc(name: String): Int = locs.getOrPut(name) { if (id == 0) -1 else GLES30.glGetUniformLocation(id, name) }
        fun use() { GLES30.glUseProgram(id) }
    }

    private var skyProg: Prog? = null
    private var groundProg: Prog? = null
    private var woodProg: Prog? = null
    private var foliageProg: Prog? = null
    private var waterProg: Prog? = null
    private var foamProg: Prog? = null
    private var glowProg: Prog? = null
    private var smokeProg: Prog? = null
    private var pollenProg: Prog? = null
    private var shadowProg: Prog? = null
    private var vignetteProg: Prog? = null

    private var skyMesh: ForestCabinMeshes.GpuMesh? = null
    private var terrainMesh: ForestCabinMeshes.GpuMesh? = null
    private var plinthMesh: ForestCabinMeshes.GpuMesh? = null
    private var brassMesh: ForestCabinMeshes.GpuMesh? = null
    private var cabinWoodMesh: ForestCabinMeshes.GpuMesh? = null
    private var cabinStoneMesh: ForestCabinMeshes.GpuMesh? = null
    private var cabinEmissiveMesh: ForestCabinMeshes.GpuMesh? = null
    private var wheelMesh: ForestCabinMeshes.GpuMesh? = null
    private var treesMesh: ForestCabinMeshes.GpuMesh? = null
    private var propsMesh: ForestCabinMeshes.GpuMesh? = null
    private var grassMesh: ForestCabinMeshes.GpuMesh? = null
    private var creekMesh: ForestCabinMeshes.GpuMesh? = null
    private var pondMesh: ForestCabinMeshes.GpuMesh? = null
    private var spriteMesh: ForestCabinMeshes.GpuMesh? = null
    private var pollenMesh: ForestCabinMeshes.GpuMesh? = null
    private var vignetteMesh: ForestCabinMeshes.GpuMesh? = null

    private var texGround = 0
    private var texSky = 0
    private var texWoodLog = 0
    private var texWoodWalnut = 0
    private var texGlow = 0
    private var texSmoke = 0
    private var texFoam = 0
    private var texWhite = 0
    private var texTransparent = 0

    private var shadowFbo = 0
    private var shadowTex = 0
    private var shadowSize = 0

    private var glReady = false

    // 矩阵缓冲（复用，避免每帧分配）
    private val matBuf: FloatBuffer = ForestCabinMeshes.toFloatBuffer(FloatArray(16))
    private val pointPosBuf: FloatBuffer = ForestCabinMeshes.toFloatBuffer(FloatArray(15))
    private val pointColorBuf: FloatBuffer = ForestCabinMeshes.toFloatBuffer(FloatArray(15))
    private val pointIntensityBuf: FloatBuffer = ForestCabinMeshes.toFloatBuffer(FloatArray(5))

    // 每帧复用的矩阵
    private var viewMat = FloatArray(16)
    private var projMat = FloatArray(16)
    private var viewProjMat = FloatArray(16)
    private var lightViewProjMat = FloatArray(16)
    private var modelMat = FloatArray(16)
    private var wheelModelMat = FloatArray(16)

    private var camPos = ForestCabinParams.V3(0f, 0f, 0f)
    private var camRight = ForestCabinParams.V3(1f, 0f, 0f)
    private var camUp = ForestCabinParams.V3(0f, 1f, 0f)

    // 世界锚点（构造后不变）
    private val wheelWorld = ForestCabinGeometry.wheelWorld()
    private val chimneyTop = ForestCabinGeometry.chimneyTop()
    private val cabinBaseY = ForestCabinGeometry.cabinBaseY()
    private val wheelWaterY = ForestCabinParams.POND_Y
    private val pathLamps = arrayOf(
        ForestCabinParams.V3(0.12f, ForestCabinGeometry.terrainHeight(0.12f, 1.98f) + 1.68f, 1.98f),
        ForestCabinParams.V3(0.26f, ForestCabinGeometry.terrainHeight(0.26f, 5.56f) + 1.68f, 5.56f),
    )
    private val cabinLanternPos = ForestCabinGeometry.cabinToWorld(0.55f, cabinBaseY + 2.25f, ForestCabinParams.CABIN_D / 2f + 0.72f)
    private val window1Pos = ForestCabinGeometry.cabinToWorld(-1.0f, cabinBaseY + 1.72f, ForestCabinParams.CABIN_D / 2f + 0.16f)
    private val window2Pos = ForestCabinGeometry.cabinToWorld(0.62f, cabinBaseY + 1.72f, ForestCabinParams.CABIN_D / 2f + 0.16f)
    private val doorPos = ForestCabinGeometry.cabinToWorld(ForestCabinParams.CABIN_DOOR_X, cabinBaseY + 0.95f, ForestCabinParams.CABIN_D / 2f + 0.16f)

    // ── 外部接口 ────────────────────────────────────────────────────────────

    fun setViewSize(w: Int, h: Int) {
        viewW = w
        viewH = h
        requestRenderSize()
    }

    fun pinLevel(index: Int) {
        pinnedLevel = index.coerceIn(0, ForestCabinQuality.LADDER.lastIndex)
        levelIndex = pinnedLevel
    }

    /** 进入效果（幂等：同主题切画质会重复调用）。 */
    fun onEnter(ctx: RenderContext) {
        barCount = ctx.quality.barCount.coerceAtLeast(1)
        audio.setBarCount(barCount)
        if (pinnedLevel < 0) {
            val start = when (ctx.quality) {
                VisualQuality.HIGH -> 0
                VisualQuality.MEDIUM -> 2
                VisualQuality.LOW -> 4
            }
            levelIndex = start
        }
    }

    fun onResume() {
        lastNs = 0L
        frameMsCount = 0
        frameMsCursor = 0
        upFrames = 0
        cooldownMs = 0.0
        fpsFrames = 0
        fpsSinceNs = 0L
        if (prevFence != 0L) {
            GLES30.glDeleteSync(prevFence)
            prevFence = 0L
        }
    }

    fun currentFps(): Float = fps

    fun currentGeneration(): Int = generation

    fun currentLevel(): Int = levelIndex

    // ── GLSurfaceView.Renderer ──────────────────────────────────────────────

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        generation++
        glReady = false
        releaseAllGl()
        setupPrograms()
        setupTextures()
        setupStaticMeshes()
        setupShadow()
        rebuildLevelMeshes()
        bars.init()
        glReady = true
        lastNs = 0L
        fpsSinceNs = 0L
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        renderW = max(ForestCabinQuality.MIN_RENDER_PX, width)
        renderH = max(ForestCabinQuality.MIN_RENDER_PX, height)
        if (viewW > 0 && viewH > 0) requestRenderSize()
        GLES30.glViewport(0, 0, renderW, renderH)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (!glReady) return
        val now = System.nanoTime()
        // 审查 M5：着色器编译失败（返回 0 → null）时按 1s 间隔重试，而不是永久黑屏
        if (anyProgramMissing()) {
            val nowMs = now / 1_000_000L
            if (nowMs - lastProgRetryMs >= 1000L) {
                lastProgRetryMs = nowMs
                setupPrograms()
            }
        }
        val dt = if (lastNs == 0L) 0f else min(0.05f, max(0f, (now - lastNs) / 1e9f))
        lastNs = now

        // 帧时统计（glFenceSync + 跨帧 glClientWaitSync(0)，§9.3）
        sampleFrameTime(now)

        time += dt
        val frame = spectrumFrame()
        val gains = audio.accept(frame, dt)
        flowTime += dt * (0.62f + gains.flowDelta)
        wheelAngle += dt * ForestCabinParams.WHEEL_RATE * (1f + gains.wheelDelta)
        ripples.update(dt)
        maybeSpawnRipples(frame, gains)
        updateBarsTexture(gains)

        // 自适应档位
        adaptiveTick(dt)

        // 相机
        updateCamera(gains)
        updateLightMatrices()

        val skyP = skyProg
        val groundP = groundProg
        val woodP = woodProg
        val foliageP = foliageProg
        val waterP = waterProg
        val foamP = foamProg
        val glowP = glowProg
        val smokeP = smokeProg
        val pollenP = pollenProg
        val shadowP = shadowProg
        val vignetteP = vignetteProg
        if (skyP == null || groundP == null || woodP == null || foliageP == null || waterP == null ||
            foamP == null || glowP == null || smokeP == null || pollenP == null || shadowP == null || vignetteP == null
        ) return

        // ── [1] 阴影 pass ────────────────────────────────────────────────
        drawShadowPass(shadowP)

        // ── 默认帧缓冲 ──────────────────────────────────────────────────
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, renderW, renderH)
        val bg = ForestCabinParams.BACKGROUND
        GLES30.glClearColor(bg.r, bg.g, bg.b, 1f)
        GLES30.glDepthMask(true)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisable(GLES30.GL_CULL_FACE)

        // ── [0] 天空球 ───────────────────────────────────────────────────
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        drawSky(skyP)

        // ── [2] 不透明 ───────────────────────────────────────────────────
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDepthMask(true)
        drawOpaque(groundP, woodP, foliageP, gains)

        // ── [3] 水面 ─────────────────────────────────────────────────────
        GLES30.glDepthMask(false)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        drawWater(waterP, gains)

        // ── [4] 泡沫 / 涟漪环 ────────────────────────────────────────────
        drawFoam(foamP)

        // ── [5] 灯晕（加法）─────────────────────────────────────────────
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
        drawGlow(glowP, gains)

        // ── [6] 炊烟 ─────────────────────────────────────────────────────
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        drawSmoke(smokeP, gains)

        // ── [7] 花粉（加法）──────────────────────────────────────────────
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
        drawPollen(pollenP, gains)

        // ── [8] 上下暗角 ─────────────────────────────────────────────────
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        drawVignette(vignetteP)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDepthMask(true)

        // fps 累计
        fpsFrames++
        if (fpsSinceNs == 0L) fpsSinceNs = now
        val span = (now - fpsSinceNs) / 1e9f
        if (span >= 1f) {
            fps = fpsFrames / span
            fpsFrames = 0
            fpsSinceNs = now
        }
    }

    // ── 资源初始化 / 释放 ───────────────────────────────────────────────────

    private fun setupPrograms() {
        // 审查 M5：重试前先释放旧 program，避免泄漏
        for (p in listOfNotNull(skyProg, groundProg, woodProg, foliageProg, waterProg, foamProg,
            glowProg, smokeProg, pollenProg, shadowProg, vignetteProg)) {
            if (p.id != 0) GLES30.glDeleteProgram(p.id)
        }
        val skyBody = ForestCabinGlsl.skyFs(level.skyFbm)
        skyProg = compileProg(ForestCabinGlsl.skyVs(), skyBody)
        groundProg = compileProg(ForestCabinGlsl.groundVs(), ForestCabinGlsl.groundFs())
        woodProg = compileProg(ForestCabinGlsl.woodVs(), ForestCabinGlsl.woodFs())
        foliageProg = compileProg(ForestCabinGlsl.foliageVs(), ForestCabinGlsl.foliageFs())
        waterProg = compileProg(ForestCabinGlsl.waterVs(), ForestCabinGlsl.waterFs(level.waterFbm))
        foamProg = compileProg(ForestCabinGlsl.foamVs(), ForestCabinGlsl.foamFs())
        glowProg = compileProg(ForestCabinGlsl.glowVs(), ForestCabinGlsl.glowFs())
        smokeProg = compileProg(ForestCabinGlsl.smokeVs(), ForestCabinGlsl.smokeFs())
        pollenProg = compileProg(ForestCabinGlsl.pollenVs(), ForestCabinGlsl.pollenFs())
        shadowProg = compileProg(ForestCabinGlsl.shadowVs(), ForestCabinGlsl.shadowFs())
        vignetteProg = compileProg(ForestCabinGlsl.vignetteVs(), ForestCabinGlsl.vignetteFs())
    }

    /**
     * 审查 M5：`compileProgram` 失败返回 0（不是 null）；旧实现仍包装成 `Prog(0)`，
     * onDrawFrame 只判 null ⇒ 用 program 0 绘制、全 GL 错误且永久黑屏。
     * 这里把 0 转成 null，让 onDrawFrame 的 null 分支走重试/跳过。
     */
    private fun compileProg(vs: String, fs: String): Prog? {
        val id = ForestCabinMeshes.compileProgram(vs, fs)
        if (id == 0) {
            android.util.Log.e("ForestCabin", "shader program compile failed (vs=${vs.length}B fs=${fs.length}B)")
            return null
        }
        return Prog(id)
    }

    private fun anyProgramMissing(): Boolean =
        skyProg == null || groundProg == null || woodProg == null || foliageProg == null || waterProg == null ||
            foamProg == null || glowProg == null || smokeProg == null || pollenProg == null ||
            shadowProg == null || vignetteProg == null

    private fun setupTextures() {
        if (texWhite == 0) texWhite = ForestCabinMeshes.solidTexture(255, 255, 255, 255)
        if (texTransparent == 0) texTransparent = ForestCabinMeshes.solidTexture(0, 0, 0, 0)
        val tier = level.tex
        val result = runCatching { ForestCabinBakes.bake(tier) }.getOrNull()
        if (result == null) {
            texGround = texWhite
            texSky = texWhite
            texWoodLog = texWhite
            texWoodWalnut = texWhite
            texGlow = texWhite
            texSmoke = texWhite
            texFoam = texWhite
            return
        }
        fun up(name: String, repeat: Boolean): Int =
            result.bitmaps[name]?.let { ForestCabinMeshes.uploadTexture(it, repeat) } ?: texWhite
        texGround = up("ground", false)
        texSky = up("sky_equirect", false)
        texWoodLog = up("wood_log", true)
        texWoodWalnut = up("wood_walnut", true)
        texGlow = up("glow", false)
        texSmoke = up("smoke", false)
        texFoam = up("foam", false)
        result.recycle()
    }

    private fun setupStaticMeshes() {
        skyMesh = ForestCabinMeshes.uploadMesh(ForestCabinGeometry.buildSkySphere())
        plinthMesh = ForestCabinMeshes.uploadMesh(ForestCabinGeometry.buildPlinth())
        brassMesh = ForestCabinMeshes.uploadMesh(ForestCabinGeometry.buildBrassRings())
        cabinWoodMesh = ForestCabinMeshes.uploadMesh(ForestCabinGeometry.buildCabinWood())
        cabinStoneMesh = ForestCabinMeshes.uploadMesh(ForestCabinGeometry.buildCabinStone())
        cabinEmissiveMesh = ForestCabinMeshes.uploadMesh(ForestCabinGeometry.buildCabinEmissive())
        wheelMesh = ForestCabinMeshes.uploadMesh(ForestCabinGeometry.buildWheel())
        treesMesh = ForestCabinMeshes.uploadMesh(ForestCabinGeometry.buildTrees())
        propsMesh = ForestCabinMeshes.uploadMesh(ForestCabinGeometry.buildProps())
        val quad = ForestCabinGlow.spriteQuadVertices()
        val quadIdx = ForestCabinGlow.spriteQuadIndices()
        spriteMesh = ForestCabinMeshes.uploadRaw(quad, quadIdx, arrayOf(intArrayOf(0, 2), intArrayOf(1, 2)))
        pollenMesh = ForestCabinMeshes.uploadRaw(
            ForestCabinGlow.pollenVertices(),
            null,
            arrayOf(intArrayOf(0, 3), intArrayOf(1, 1), intArrayOf(2, 1), intArrayOf(3, 1), intArrayOf(4, 3)),
        )
        vignetteMesh = ForestCabinMeshes.uploadRaw(
            ForestCabinGlow.fullscreenQuadVertices(),
            ForestCabinGlow.fullscreenQuadIndices(),
            arrayOf(intArrayOf(0, 2), intArrayOf(1, 2)),
        )
    }

    private fun setupShadow() {
        shadowSize = level.shadowSize
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        shadowTex = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowTex)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_DEPTH_COMPONENT16, shadowSize, shadowSize, 0, GLES30.GL_DEPTH_COMPONENT, GLES30.GL_UNSIGNED_SHORT, null)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glGenFramebuffers(1, ids, 0)
        shadowFbo = ids[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_TEXTURE_2D, shadowTex, 0)
        GLES30.glDrawBuffers(1, intArrayOf(GLES30.GL_NONE), 0)
        GLES30.glReadBuffer(GLES30.GL_NONE)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    /** 档位相关网格（地形 / 草 / 水面）。 */
    private fun rebuildLevelMeshes() {
        ForestCabinMeshes.release(terrainMesh)
        ForestCabinMeshes.release(grassMesh)
        ForestCabinMeshes.release(creekMesh)
        ForestCabinMeshes.release(pondMesh)
        terrainMesh = ForestCabinMeshes.uploadMesh(ForestCabinGeometry.buildTerrain(level.terrainRings))
        grassMesh = ForestCabinMeshes.uploadMesh(ForestCabinGeometry.buildGrass(level.grass))
        creekMesh = ForestCabinMeshes.uploadWater(ForestCabinGeometry.buildCreek(level.creekCols, level.creekRows))
        pondMesh = ForestCabinMeshes.uploadWater(ForestCabinGeometry.buildPond(level.pondCols, level.pondRows))
    }

    private fun releaseAllGl() {
        fun del(p: Prog?) { if (p != null && p.id != 0) GLES30.glDeleteProgram(p.id) }
        del(skyProg); del(groundProg); del(woodProg); del(foliageProg); del(waterProg); del(foamProg)
        del(glowProg); del(smokeProg); del(pollenProg); del(shadowProg); del(vignetteProg)
        skyProg = null; groundProg = null; woodProg = null; foliageProg = null; waterProg = null
        foamProg = null; glowProg = null; smokeProg = null; pollenProg = null; shadowProg = null; vignetteProg = null
        for (m in listOf(
            skyMesh, terrainMesh, plinthMesh, brassMesh, cabinWoodMesh, cabinStoneMesh, cabinEmissiveMesh,
            wheelMesh, treesMesh, propsMesh, grassMesh, creekMesh, pondMesh, spriteMesh, pollenMesh, vignetteMesh,
        )) ForestCabinMeshes.release(m)
        skyMesh = null; terrainMesh = null; plinthMesh = null; brassMesh = null; cabinWoodMesh = null
        cabinStoneMesh = null; cabinEmissiveMesh = null; wheelMesh = null; treesMesh = null; propsMesh = null
        grassMesh = null; creekMesh = null; pondMesh = null; spriteMesh = null; pollenMesh = null; vignetteMesh = null
        for (t in listOf(texGround, texSky, texWoodLog, texWoodWalnut, texGlow, texSmoke, texFoam, texWhite, texTransparent)) {
            ForestCabinMeshes.deleteTexture(t)
        }
        texGround = 0; texSky = 0; texWoodLog = 0; texWoodWalnut = 0; texGlow = 0; texSmoke = 0; texFoam = 0
        texWhite = 0; texTransparent = 0
        if (shadowFbo != 0) { GLES30.glDeleteFramebuffers(1, intArrayOf(shadowFbo), 0); shadowFbo = 0 }
        if (shadowTex != 0) { ForestCabinMeshes.deleteTexture(shadowTex); shadowTex = 0 }
        bars.release()
        if (prevFence != 0L) { GLES30.glDeleteSync(prevFence); prevFence = 0L }
        glReady = false
    }

    /** 幂等释放：上下文代次不符时直接返回（防上下文重建后误删新句柄）。 */
    fun releaseGlIfCurrent(gen: Int) {
        if (gen != generation) return
        releaseAllGl()
        generation++
    }

    // ── 音频 / 自适应 ───────────────────────────────────────────────────────

    private fun spectrumFrame() = runCatching {
        (appContext as NasMusicApp).playerManager.spectrumRepository.frame
    }.getOrNull()

    private fun maybeSpawnRipples(f: com.nasmusic.tv.visualizer.AudioFrame?, gains: ForestCabinAudioGains) {
        if (f == null) return
        if (f.seq == lastBeatSeq) return
        lastBeatSeq = f.seq
        if (f.beat && gains.beatEnv > 0f) {
            ripples.spawn(ForestCabinParams.POND_CX, ForestCabinParams.POND_CZ)
            ripples.spawn(wheelWorld.x, wheelWorld.z)
        }
    }

    private fun updateBarsTexture(gains: ForestCabinAudioGains) {
        val silent = gains.bars.all { it == 0f }
        if (silent && lastUploadedBarsSilent) return
        bars.upload(gains.bars, barCount)
        lastUploadedBarsSilent = silent
    }

    private fun sampleFrameTime(now: Long) {
        // 上一帧 fence 已 signal ⇒ 两帧呈现间隔有效
        if (prevFence != 0L) {
            val status = GLES30.glClientWaitSync(prevFence, 0, 0L)
            if (status == GLES30.GL_ALREADY_SIGNALED || status == GLES30.GL_CONDITION_SATISFIED) {
                GLES30.glDeleteSync(prevFence)
                prevFence = 0L
                if (prevFenceNs != 0L) {
                    val ms = (now - prevFenceNs) / 1e6
                    if (ms in 0.1..500.0) {
                        frameMsWindow[frameMsCursor] = ms
                        frameMsCursor = (frameMsCursor + 1) % frameMsWindow.size
                        if (frameMsCount < frameMsWindow.size) frameMsCount++
                    }
                }
                prevFenceNs = now
            } else {
                // 还没 signal：保留 fence，下帧再查
                return
            }
        } else {
            prevFenceNs = now
        }
        prevFence = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0)
    }

    private fun adaptiveTick(dt: Float) {
        if (cooldownMs > 0) cooldownMs -= dt * 1000.0
        if (pinnedLevel >= 0) return
        if (frameMsCount < ForestCabinQuality.WINDOW_FRAMES) return
        var sum = 0.0
        for (i in 0 until frameMsCount) sum += frameMsWindow[i]
        val avg = sum / frameMsCount
        if (ForestCabinQuality.shouldDowngrade(avg, cooldownMs) && levelIndex < ForestCabinQuality.LADDER.lastIndex) {
            applyLevel(levelIndex + 1)
            cooldownMs = ForestCabinQuality.COOLDOWN_MS
            resetFrameWindow()
            return
        }
        if (avg < ForestCabinQuality.UP_FRAME_MS) upFrames++ else upFrames = 0
        // 审查 M6：升档同样受冷却约束，且换档后窗口清零（否则用旧窗口均值立刻再触发）
        if (ForestCabinQuality.shouldUpgrade(avg, upFrames) && levelIndex > 0 && cooldownMs <= 0.0) {
            applyLevel(levelIndex - 1)
            cooldownMs = ForestCabinQuality.COOLDOWN_MS
            resetFrameWindow()
        }
    }

    /** 审查 M6：换档后丢弃旧窗口样本，重新累积满 45 帧才做下一次判定。 */
    private fun resetFrameWindow() {
        frameMsCount = 0
        frameMsCursor = 0
        upFrames = 0
    }

    private fun applyLevel(newIndex: Int) {
        if (newIndex == levelIndex) return
        levelIndex = newIndex
        barCount = level.barCount
        audio.setBarCount(barCount)
        // 审查 M6：运行期自适应**不重烘贴图**（§9.1）—— 贴图档在进入效果/建 surface 时决定，
        // 换档只重建网格/阴影/着色器。旧实现在此按 level.tex 重烘 1536² 贴图，边界设备会
        // 降档→升档循环触发 GL 线程重烘 ⇒ 周期性卡顿。
        if (glReady) rebuildLevelMeshes()
        if (level.shadowSize != shadowSize && glReady) {
            if (shadowFbo != 0) { GLES30.glDeleteFramebuffers(1, intArrayOf(shadowFbo), 0); shadowFbo = 0 }
            if (shadowTex != 0) { ForestCabinMeshes.deleteTexture(shadowTex); shadowTex = 0 }
            setupShadow()
        }
        // 着色器 fbm 八度随档位变化 ⇒ 重编 sky / water
        if (glReady) {
            skyProg?.let { if (it.id != 0) GLES30.glDeleteProgram(it.id) }
            waterProg?.let { if (it.id != 0) GLES30.glDeleteProgram(it.id) }
            skyProg = compileProg(ForestCabinGlsl.skyVs(), ForestCabinGlsl.skyFs(level.skyFbm))
            waterProg = compileProg(ForestCabinGlsl.waterVs(), ForestCabinGlsl.waterFs(level.waterFbm))
        }
        requestRenderSize()
    }

    private fun requestRenderSize() {
        if (viewW <= 0 || viewH <= 0) return
        val (rw, rh) = ForestCabinQuality.renderSize(viewW, viewH, density, levelIndex)
        onRenderSizeChanged?.invoke(rw, rh)
    }

    // ── 相机 / 光照矩阵 ─────────────────────────────────────────────────────

    private fun updateCamera(gains: ForestCabinAudioGains) {
        val aspect = renderW.toFloat() / renderH.toFloat()
        var fov = ForestCabinParams.FOV
        var dist = ForestCabinParams.DISTANCE
        var ty = ForestCabinParams.TARGET.y
        for (p in ForestCabinParams.PORTRAIT_PRESETS) {
            if (aspect < p.maxAspect) { fov = p.fov; dist = p.distance; ty = p.targetY; break }
        }
        var az = ForestCabinParams.AZIMUTH
        var el = ForestCabinParams.ELEVATION
        if (cameraDrift) {
            az += ForestCabinParams.DRIFT_AZIMUTH_AMP * sin((2f * PI.toFloat() * time) / ForestCabinParams.DRIFT_AZIMUTH_PERIOD)
            el += ForestCabinParams.DRIFT_ELEVATION_AMP * sin((2f * PI.toFloat() * time) / ForestCabinParams.DRIFT_ELEVATION_PERIOD)
        }
        dist *= (1f - ForestCabinParams.DRIFT_DISTANCE_ENERGY * gains.camPush)
        val target = ForestCabinParams.V3(ForestCabinParams.TARGET.x, ty, ForestCabinParams.TARGET.z)
        val dir = ForestCabinParams.V3(sin(az) * cos(el), sin(el), cos(az) * cos(el))
        camPos = target.plus(dir.times(dist))
        viewMat = Mat4.lookAt(camPos, target, ForestCabinParams.V3(0f, 1f, 0f))
        projMat = Mat4.perspective(fov, aspect, ForestCabinParams.NEAR, ForestCabinParams.FAR)
        viewProjMat = Mat4.multiply(projMat, viewMat)
        camRight = ForestCabinParams.V3(viewMat[0], viewMat[4], viewMat[8]).normalized()
        camUp = ForestCabinParams.V3(viewMat[1], viewMat[5], viewMat[9]).normalized()
        modelMat = Mat4.identity()
    }

    private fun updateLightMatrices() {
        val lv = Mat4.lookAt(ForestCabinParams.SUN_POS, ForestCabinParams.SUN_TARGET, ForestCabinParams.V3(0f, 1f, 0f))
        val lp = Mat4.ortho(
            ForestCabinParams.SHADOW_ORTHO_LEFT, ForestCabinParams.SHADOW_ORTHO_RIGHT,
            ForestCabinParams.SHADOW_ORTHO_BOTTOM, ForestCabinParams.SHADOW_ORTHO_TOP,
            ForestCabinParams.SHADOW_NEAR, ForestCabinParams.SHADOW_FAR,
        )
        lightViewProjMat = Mat4.multiply(lp, lv)
        // 水车模型矩阵：translate(wheel) * rotY(cabinRot) * rotX(angle)
        wheelModelMat = Mat4.multiply(
            Mat4.multiply(Mat4.translate(wheelWorld.x, wheelWorld.y, wheelWorld.z), Mat4.rotateY(ForestCabinParams.CABIN_ROT)),
            Mat4.rotateX(wheelAngle),
        )
    }

    // ── uniform 上传 ────────────────────────────────────────────────────────

    private fun uploadMatrix(prog: Prog, name: String, m: FloatArray) {
        matBuf.position(0)
        matBuf.put(m)
        matBuf.position(0)
        GLES30.glUniformMatrix4fv(prog.loc(name), 1, false, matBuf)
    }

    private fun uploadRgb(prog: Prog, name: String, c: ForestCabinParams.Rgb) {
        val lin = c.linear()
        GLES30.glUniform3f(prog.loc(name), lin.r, lin.g, lin.b)
    }

    private fun uploadV3(prog: Prog, name: String, v: ForestCabinParams.V3) {
        GLES30.glUniform3f(prog.loc(name), v.x, v.y, v.z)
    }

    private fun uploadSky(prog: Prog) {
        prog.use()
        uploadMatrix(prog, "uViewProj", viewProjMat)
        uploadRgb(prog, "uTop", ForestCabinParams.SKY_TOP)
        uploadRgb(prog, "uMid", ForestCabinParams.SKY_MID)
        uploadRgb(prog, "uHorizon", ForestCabinParams.SKY_HORIZON)
        uploadRgb(prog, "uRose", ForestCabinParams.SKY_ROSE)
        uploadRgb(prog, "uLowMid", ForestCabinParams.SKY_LOW_MID)
        uploadRgb(prog, "uLowDeep", ForestCabinParams.SKY_LOW_DEEP)
        uploadRgb(prog, "uSunColor", ForestCabinParams.SKY_SUN_COLOR)
        uploadV3(prog, "uSunDir", ForestCabinParams.SUN_DIR)
        uploadRgb(prog, "uBlushColor", ForestCabinParams.SKY_BLUSH_COLOR)
        uploadV3(prog, "uBlushDir", ForestCabinParams.SKY_BLUSH_DIR)
    }

    /** 点光（5 盏：木屋 3 + 路灯 2）上传（A6 调制窗光/灯笼呼吸 + 节拍脉冲）。 */
    private fun uploadPointLights(prog: Prog, gains: ForestCabinAudioGains) {
        val windowK = 1f + gains.windowLightDelta
        val beatAdd = gains.beatLight
        val lanternI = ForestCabinParams.CABIN_LANTERN_INTENSITY * windowK
        val windowI = ForestCabinParams.CABIN_WINDOW_INTENSITY * windowK + beatAdd
        val doorI = ForestCabinParams.CABIN_DOOR_INTENSITY * (1f + gains.windowLightDelta * 0.6f + beatAdd * 0.4f)
        val lampI = ForestCabinParams.LAMP_INTENSITY
        val pos = floatArrayOf(
            cabinLanternPos.x, cabinLanternPos.y, cabinLanternPos.z,
            window1Pos.x, window1Pos.y, window1Pos.z,
            doorPos.x, doorPos.y, doorPos.z,
            pathLamps[0].x, pathLamps[0].y, pathLamps[0].z,
            pathLamps[1].x, pathLamps[1].y, pathLamps[1].z,
        )
        val lanternC = ForestCabinParams.CABIN_LANTERN_COLOR.linear()
        val windowC = ForestCabinParams.CABIN_WINDOW_COLOR.linear()
        val doorC = ForestCabinParams.CABIN_DOOR_COLOR.linear()
        val lampC = ForestCabinParams.LAMP_COLOR.linear()
        val col = floatArrayOf(
            lanternC.r, lanternC.g, lanternC.b,
            windowC.r, windowC.g, windowC.b,
            doorC.r, doorC.g, doorC.b,
            lampC.r, lampC.g, lampC.b,
            lampC.r, lampC.g, lampC.b,
        )
        val inten = floatArrayOf(lanternI, windowI, doorI, lampI, lampI)
        pointPosBuf.position(0); pointPosBuf.put(pos); pointPosBuf.position(0)
        pointColorBuf.position(0); pointColorBuf.put(col); pointColorBuf.position(0)
        pointIntensityBuf.position(0); pointIntensityBuf.put(inten); pointIntensityBuf.position(0)
        GLES30.glUniform3fv(prog.loc("uPointPos"), 5, pointPosBuf)
        GLES30.glUniform3fv(prog.loc("uPointColor"), 5, pointColorBuf)
        GLES30.glUniform1fv(prog.loc("uPointIntensity"), 5, pointIntensityBuf)
    }

    /** ground / wood 共用的一套光照 uniform（不含 wood 专属项）。 */
    private fun uploadLitCommon(prog: Prog, model: FloatArray, gains: ForestCabinAudioGains) {
        prog.use()
        uploadMatrix(prog, "uViewProj", viewProjMat)
        uploadMatrix(prog, "uModel", model)
        uploadMatrix(prog, "uLightViewProj", lightViewProjMat)
        uploadV3(prog, "uCamPos", camPos)
        uploadV3(prog, "uSunDir", ForestCabinParams.SUN_DIR)
        uploadRgb(prog, "uSunColor", ForestCabinParams.SUN_COLOR)
        uploadRgb(prog, "uHemiSky", ForestCabinParams.HEMI_SKY)
        uploadRgb(prog, "uHemiGround", ForestCabinParams.HEMI_GROUND)
        uploadRgb(prog, "uFill1Color", ForestCabinParams.FILL1_COLOR)
        uploadRgb(prog, "uFill2Color", ForestCabinParams.FILL2_COLOR)
        uploadV3(prog, "uFill1Pos", ForestCabinParams.FILL1_POS)
        uploadV3(prog, "uFill2Pos", ForestCabinParams.FILL2_POS)
        uploadRgb(prog, "uFogColor", ForestCabinParams.FOG_COLOR)
        GLES30.glUniform1f(prog.loc("uFogDensity"), ForestCabinParams.FOG_DENSITY)
        GLES30.glUniform1f(prog.loc("uExposure"), ForestCabinParams.EXPOSURE)
        GLES30.glUniform1f(prog.loc("uShadowTexel"), 1f / shadowSize.coerceAtLeast(1))
        GLES30.glUniform1f(prog.loc("uEnvMipMax"), 3f)
        GLES30.glUniform1i(prog.loc("uShadowTex"), 2)
        GLES30.glUniform1i(prog.loc("uEnv"), 1)
        uploadPointLights(prog, gains)
    }

    private fun uploadWoodExtras(prog: Prog, tint: FloatArray, spec: Float, shininess: Float, clearcoat: Float, emissive: Float) {
        GLES30.glUniform4f(prog.loc("uTint"), tint[0], tint[1], tint[2], tint[3])
        GLES30.glUniform1f(prog.loc("uSpecStrength"), spec)
        GLES30.glUniform1f(prog.loc("uShininess"), shininess)
        GLES30.glUniform1f(prog.loc("uClearcoat"), clearcoat)
        GLES30.glUniform1f(prog.loc("uEmissive"), emissive)
    }

    // ── 各 pass ────────────────────────────────────────────────────────────

    private fun drawSky(p: Prog) {
        uploadSky(p)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texWhite)
        ForestCabinMeshes.draw(skyMesh ?: return)
    }

    private fun drawShadowPass(p: Prog) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
        GLES30.glViewport(0, 0, shadowSize, shadowSize)
        GLES30.glDepthMask(true)
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LESS)
        GLES30.glColorMask(false, false, false, false)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_FRONT)
        p.use()
        uploadMatrix(p, "uLightViewProj", lightViewProjMat)
        val id = Mat4.identity()
        uploadMatrix(p, "uModel", id)
        plinthMesh?.let { ForestCabinMeshes.draw(it) }
        cabinWoodMesh?.let { ForestCabinMeshes.draw(it) }
        cabinStoneMesh?.let { ForestCabinMeshes.draw(it) }
        treesMesh?.let { ForestCabinMeshes.draw(it) }
        propsMesh?.let { ForestCabinMeshes.draw(it) }
        uploadMatrix(p, "uModel", wheelModelMat)
        wheelMesh?.let { ForestCabinMeshes.draw(it) }
        uploadMatrix(p, "uModel", id)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glColorMask(true, true, true, true)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
    }

    private fun drawOpaque(groundP: Prog, woodP: Prog, foliageP: Prog, gains: ForestCabinAudioGains) {
        // 阴影贴图绑定到 unit 2
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowTex)
        // 环境贴图绑定到 unit 1
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texSky)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)

        // 地形
        uploadLitCommon(groundP, modelMat, gains)
        GLES30.glUniform1i(groundP.loc("uTex"), 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texGround)
        terrainMesh?.let { ForestCabinMeshes.draw(it) }

        // 实心批次（白纹理 + 顶点色）：黄铜环 / 树 / 道具 / 水岸
        uploadLitCommon(woodP, modelMat, gains)
        GLES30.glUniform1i(woodP.loc("uTex"), 0)
        uploadWoodExtras(woodP, floatArrayOf(1f, 1f, 1f, 1f), 0.45f, 42f, 0.1f, 0f)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texWhite)
        brassMesh?.let { ForestCabinMeshes.draw(it) }
        treesMesh?.let { ForestCabinMeshes.draw(it) }
        propsMesh?.let { ForestCabinMeshes.draw(it) }

        // 木屋木作（木纹）
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texWoodLog)
        uploadWoodExtras(woodP, floatArrayOf(1f, 1f, 1f, 1f), 0.25f, 28f, 0.05f, 0f)
        cabinWoodMesh?.let { ForestCabinMeshes.draw(it) }
        // 石烟囱
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texWhite)
        cabinStoneMesh?.let { ForestCabinMeshes.draw(it) }

        // 自发光窗光 / 门内 / 灯笼玻璃（A6 窗光呼吸）
        val emissive = ForestCabinParams.EMISSIVE_WINDOW * (1f + gains.windowLightDelta) + gains.beatLight * 2.2f
        uploadWoodExtras(woodP, floatArrayOf(1f, 1f, 1f, 1f), 0.1f, 16f, 0f, emissive)
        cabinEmissiveMesh?.let { ForestCabinMeshes.draw(it) }

        // 底座（胡桃木纹理 + 清漆高光）
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texWoodWalnut)
        uploadWoodExtras(woodP, floatArrayOf(1f, 1f, 1f, 1f), 0.30f, 60f, 0.32f, 0f)
        plinthMesh?.let { ForestCabinMeshes.draw(it) }

        // 水车（模型矩阵旋转；A5 转速）
        uploadLitCommon(woodP, wheelModelMat, gains)
        GLES30.glUniform1i(woodP.loc("uTex"), 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texWhite)
        uploadWoodExtras(woodP, floatArrayOf(1f, 1f, 1f, 1f), 0.35f, 36f, 0.05f, 0f)
        wheelMesh?.let { ForestCabinMeshes.draw(it) }

        // 草（foliage program；A9 树摆/风摆）
        foliageP.use()
        uploadMatrix(foliageP, "uViewProj", viewProjMat)
        uploadMatrix(foliageP, "uModel", modelMat)
        GLES30.glUniform1f(foliageP.loc("uTime"), time)
        GLES30.glUniform1f(foliageP.loc("uWindAmp"), 1f + gains.treeSwayDelta)
        GLES30.glUniform1i(foliageP.loc("uTex"), 0)
        GLES30.glUniform4f(foliageP.loc("uTint"), 1f, 1f, 1f, 1f)
        GLES30.glUniform1f(foliageP.loc("uAlphaTest"), 0f)
        uploadV3(foliageP, "uCamPos", camPos)
        uploadV3(foliageP, "uSunDir", ForestCabinParams.SUN_DIR)
        uploadRgb(foliageP, "uSunColor", ForestCabinParams.SUN_COLOR)
        uploadRgb(foliageP, "uHemiSky", ForestCabinParams.HEMI_SKY)
        uploadRgb(foliageP, "uHemiGround", ForestCabinParams.HEMI_GROUND)
        uploadRgb(foliageP, "uFogColor", ForestCabinParams.FOG_COLOR)
        GLES30.glUniform1f(foliageP.loc("uFogDensity"), ForestCabinParams.FOG_DENSITY)
        GLES30.glUniform1f(foliageP.loc("uExposure"), ForestCabinParams.EXPOSURE)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texWhite)
        grassMesh?.let { ForestCabinMeshes.draw(it) }
    }

    private fun drawWater(p: Prog, gains: ForestCabinAudioGains) {
        p.use()
        uploadMatrix(p, "uViewProj", viewProjMat)
        GLES30.glUniform1f(p.loc("uTime"), flowTime)
        GLES30.glUniform1f(p.loc("uWave"), 1f + gains.waveAmpDelta)
        uploadV3(p, "uCamPos", camPos)
        uploadV3(p, "uSunDir", ForestCabinParams.WATER_SUN_DIR)
        uploadRgb(p, "uFoam", ForestCabinParams.WATER_FOAM)
        uploadRgb(p, "uSkyLow", ForestCabinParams.WATER_SKY_LOW)
        uploadRgb(p, "uSkyHigh", ForestCabinParams.WATER_SKY_HIGH)
        uploadRgb(p, "uFogColor", ForestCabinParams.FOG_COLOR)
        GLES30.glUniform1f(p.loc("uFogDensity"), ForestCabinParams.FOG_DENSITY)
        GLES30.glUniform1f(p.loc("uBarsGain"), gains.spectrumGain)
        GLES30.glUniform1f(p.loc("uSpecK"), 1f + gains.glintDelta)
        GLES30.glUniform1f(p.loc("uSpecExp"), 190f - gains.specExpDrop)
        GLES30.glUniform1f(p.loc("uBarWidth"), 1f / barCount.toFloat())
        GLES30.glUniform1i(p.loc("uBars"), 3)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (bars.texId != 0) bars.texId else texTransparent)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)

        // 池塘
        GLES30.glUniform1f(p.loc("uMode"), ForestCabinParams.POND_MODE)
        GLES30.glUniform1f(p.loc("uOpacity"), ForestCabinParams.POND_OPACITY)
        uploadRgb(p, "uDeep", ForestCabinParams.POND_DEEP)
        uploadRgb(p, "uShallow", ForestCabinParams.POND_SHALLOW)
        GLES30.glUniform1f(p.loc("uWave"), ForestCabinParams.POND_WAVE * (1f + gains.waveAmpDelta))
        pondMesh?.let { ForestCabinMeshes.draw(it) }

        // 溪流
        GLES30.glUniform1f(p.loc("uMode"), ForestCabinParams.CREEK_MODE)
        GLES30.glUniform1f(p.loc("uOpacity"), ForestCabinParams.CREEK_OPACITY)
        uploadRgb(p, "uDeep", ForestCabinParams.CREEK_DEEP)
        uploadRgb(p, "uShallow", ForestCabinParams.CREEK_SHALLOW)
        GLES30.glUniform1f(p.loc("uWave"), ForestCabinParams.CREEK_WAVE * (1f + gains.waveAmpDelta))
        creekMesh?.let { ForestCabinMeshes.draw(it) }
    }

    private fun drawFoam(p: Prog) {
        val quad = spriteMesh ?: return
        p.use()
        uploadMatrix(p, "uViewProj", viewProjMat)
        GLES30.glUniform1i(p.loc("uTex"), 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texFoam)
        val limit = min(level.rippleRings, ripples.maxRings)
        for (i in 0 until limit) {
            if (ripples.age(i) >= ForestCabinRipples.LIFE) continue
            val s = ripples.scale(i) * 1.6f
            val m = Mat4.multiply(
                Mat4.translate(ripples.x(i), ForestCabinParams.POND_Y + 0.03f, ripples.z(i)),
                Mat4.rotateX(-PI.toFloat() / 2f),
            )
            val m2 = Mat4.multiply(m, Mat4.scale(s, s, 1f))
            uploadMatrix(p, "uModel", m2)
            GLES30.glUniform4f(p.loc("uColor"), 0.87f, 1f, 0.96f, ripples.alpha(i))
            ForestCabinMeshes.draw(quad)
        }
    }

    private fun drawGlow(p: Prog, gains: ForestCabinAudioGains) {
        val quad = spriteMesh ?: return
        p.use()
        uploadMatrix(p, "uViewProj", viewProjMat)
        uploadV3(p, "uCamRight", camRight)
        uploadV3(p, "uCamUp", camUp)
        GLES30.glUniform1i(p.loc("uTex"), 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texGlow)
        val k = (1f + gains.windowLightDelta + gains.beatLight * 1.4f).coerceAtMost(2.2f)
        // 木屋悬挂灯笼 + 两扇窗 + 门内
        drawGlowSprite(p, quad, cabinLanternPos, 1.35f * k, ForestCabinParams.CABIN_LANTERN_COLOR, 0.50f * k)
        drawGlowSprite(p, quad, window1Pos, 1.20f * k, ForestCabinParams.CABIN_WINDOW_COLOR, 0.44f * k)
        drawGlowSprite(p, quad, window2Pos, 1.20f * k, ForestCabinParams.CABIN_WINDOW_COLOR, 0.44f * k)
        drawGlowSprite(p, quad, doorPos, 1.12f * k, ForestCabinParams.CABIN_DOOR_COLOR, 0.40f * k)
        // 两盏路径灯笼
        for (lamp in pathLamps) {
            drawGlowSprite(p, quad, lamp, 1.30f, ForestCabinParams.LAMP_COLOR, 0.48f)
        }
    }

    private fun drawGlowSprite(p: Prog, quad: ForestCabinMeshes.GpuMesh, pos: ForestCabinParams.V3, size: Float, color: ForestCabinParams.Rgb, alpha: Float) {
        uploadV3(p, "uCenter", pos)
        GLES30.glUniform1f(p.loc("uSize"), size)
        val lin = color.linear()
        GLES30.glUniform4f(p.loc("uColor"), lin.r, lin.g, lin.b, alpha)
        ForestCabinMeshes.draw(quad)
    }

    private fun drawSmoke(p: Prog, gains: ForestCabinAudioGains) {
        val quad = spriteMesh ?: return
        p.use()
        uploadMatrix(p, "uViewProj", viewProjMat)
        uploadV3(p, "uCamRight", camRight)
        uploadV3(p, "uCamUp", camUp)
        GLES30.glUniform1i(p.loc("uTex"), 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texSmoke)
        GLES30.glUniform1f(p.loc("uTime"), time)
        val opacityScale = 1f + gains.smokeDelta
        val riseK = 1f + gains.smokeRiseDelta
        GLES30.glUniform1f(p.loc("uOpacityScale"), opacityScale)
        val rnd = ForestCabinRandom(553)
        val warm = ForestCabinParams.Rgb.hex(0xfff2dd).linear()
        val cool = ForestCabinParams.Rgb.hex(0xd6e1e3).linear()
        for (i in 0 until ForestCabinParams.SMOKE_SPRITES) {
            val phase = i.toFloat() / ForestCabinParams.SMOKE_SPRITES + rnd.range(-0.018f, 0.018f)
            val wobble = rnd.range(0f, 6.28f)
            val spin = rnd.range(-0.3f, 0.3f)
            var r = (time * ForestCabinParams.SMOKE_RISE_RATE * riseK + phase) % 1f
            if (r < 0f) r += 1f
            val s = ForestCabinGeometry.smoothstep(0f, 0.07f, r) * (1f - ForestCabinGeometry.smoothstep(0.38f, 1f, r))
            val scale = 0.22f + r * r * 2.1f + r * 0.55f
            val px = chimneyTop.x + sin(r * 4.3f + wobble) * (0.05f + r * 0.28f) + r * 1.75f + sin(time * 0.5f + wobble) * 0.08f * r
            val py = chimneyTop.y + r * 3.75f + sin(time * 0.55f + wobble) * 0.035f
            val pz = chimneyTop.z + cos(r * 3.7f + wobble) * (0.05f + r * 0.25f) + r * 0.75f
            val t = ForestCabinGeometry.smoothstep(0.15f, 0.95f, r)
            uploadV3(p, "uCenter", ForestCabinParams.V3(px, py, pz))
            GLES30.glUniform1f(p.loc("uSize"), scale)
            GLES30.glUniform1f(p.loc("uRot"), wobble + time * spin)
            GLES30.glUniform4f(
                p.loc("uColor"),
                ForestCabinGeometry.lerp(warm.r, cool.r, t),
                ForestCabinGeometry.lerp(warm.g, cool.g, t),
                ForestCabinGeometry.lerp(warm.b, cool.b, t),
                s * (0.34f - r * 0.08f),
            )
            ForestCabinMeshes.draw(quad)
        }
    }

    private fun drawPollen(p: Prog, gains: ForestCabinAudioGains) {
        val mesh = pollenMesh ?: return
        p.use()
        uploadMatrix(p, "uViewProj", viewProjMat)
        uploadMatrix(p, "uView", viewMat)
        uploadV3(p, "uCamPos", camPos)
        GLES30.glUniform1f(p.loc("uTime"), time)
        GLES30.glUniform1f(p.loc("uPixelScale"), renderH * 1.3f)
        GLES30.glUniform1f(p.loc("uSizeScale"), 1f + gains.pollenDelta)
        GLES30.glUniform1f(p.loc("uExposure"), ForestCabinParams.EXPOSURE)
        GLES30.glBindVertexArray(mesh.vao)
        val count = min(level.pollen, ForestCabinParams.POLLEN_POINTS)
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, count)
        GLES30.glBindVertexArray(0)
    }

    private fun drawVignette(p: Prog) {
        val mesh = vignetteMesh ?: return
        p.use()
        GLES30.glUniform1f(p.loc("uStrength"), 1f)
        ForestCabinMeshes.draw(mesh)
    }
}
