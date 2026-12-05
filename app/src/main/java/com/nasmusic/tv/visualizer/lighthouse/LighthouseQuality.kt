package com.nasmusic.tv.visualizer.lighthouse

import com.nasmusic.tv.visualizer.lighthouse.glsl.LighthouseShaderProfile
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * E57「灯塔」的画质阶梯（原型 `xh` 表 + 方案 §9.2 / §9.3）。
 *
 * ## 两个口径必须分清（v1.4 收敛的那一条）
 *
 * - **`renderScale`（L）**：主画布（Surface 缓冲区）的缩放，只出现在 `holder.setFixedSize(...)` 一处。
 * - **`skyScale` / `reflScale`**：低分辨率目标的缩放，作用在**已经乘过 L** 的 `renderW/H` 上。
 *
 * ⛔ 不要把 L 再乘进目标尺寸（0.851² = 0.724，性能账会失真）。
 *
 * ## 主画布尺寸（原型 `te()`，逐字）
 *
 * ```js
 * let dt=Math.min(window.devicePixelRatio||1,2), $e=re*dt, ot=j*dt,
 *     L=Math.min(1,Math.sqrt(Ke.maxPix/($e*ot)));
 * $e=Math.max(16,Math.round($e*L)), ot=Math.max(16,Math.round(ot*L)), e.setSize($e,ot,!1)
 * ```
 *
 * ⇒ 先把设备像素按 `min(dpr, 2)` 封顶，再按档位的像素预算等比缩小。**手机 dpr≈2.75–3 时这一步就省掉
 * 一半以上的像素**（实测机 2595×1220 = 317 万 → 封顶后 189 万）。
 *
 * ## 阶梯：前 4 档是原型，后 5 档是 E57 为弱 GPU 追加的
 *
 * 原型 `xh=[{maxPix:23e5,sky:.5,refl:1},{maxPix:15e5,sky:.42,refl:.8},{maxPix:1e6,sky:.34,refl:.65},
 * {maxPix:6e5,sky:.26,refl:.5}]` 的下限是 60 万像素主画布。实测机（创维 9R54_G8S，1080p）在档 0
 * 只有 1.4 fps，光靠这 4 档降不下来 ⇒ 追加档在原型两个杠杆（L、skyScale）之外多了三个：
 *
 * - [Level.seaDivisor]：海面网格抽稀。`SEA_VS` 本来就按 `aSpacing`（相邻顶点世界距离）让短波淡出
 *   （`1.0 - smoothstep(0.18, 0.5, aSpacing / len)`）⇒ 网格变疏时短波自己消失，不会出摩尔纹。
 * - [Level.skyEvery]：天空 pass（体积云 raymarch，最贵的一趟）每 N 帧算一次，其余帧复用上一帧的结果。
 *   云的漂移是秒级的量，闪电期间由场景强制逐帧重算（[LighthouseStormTimeline.flashActive]）。
 * - [Level.profile]（档 6 起）：连 raymarch 步数也减 —— sky / skyHemi / post 三个 program 换用 `LOW` 档的
 *   `#define`（由 `LighthouseShaders` 拼接时前置，原型着色器原文一字不动），场景在档位跨过 6 时运行期换绑。
 *   为什么：实测机是**纹理采样受限**的 GPU（PowerVR G6110），只靠降像素、降到最低档也只有白天 20 fps /
 *   夜晚 14 fps ⇒ 像素数已经不是瓶颈，每个像素的采样次数才是。
 *
 * 追加档给天空目标设了下限（[SKY_MIN_WIDTH] × [SKY_MIN_HEIGHT]）：日盘直径约占天空带高度的 11%，
 * 目标太矮日盘会缩成 1–2 个像素直接消失。原型 4 档不设下限（保持逐字一致）。
 */
internal object LighthouseQuality {

    /** 一档画质。 */
    data class Level(
        /** 主画布像素预算：`L = min(1, sqrt(maxPix / (W·H)))`。 */
        val maxPix: Double,
        /** 天空目标缩放（作用在已乘 L 的 `renderW/H` 上）。 */
        val skyScale: Float,
        /** 反射目标缩放（基准 320×160）。 */
        val reflScale: Float,
        /** 海面网格抽稀（1 = 原型 448×336 原样）。E57 追加档专用。 */
        val seaDivisor: Int,
        /** 天空 pass 每 N 帧重算一次（1 = 原型每帧）。E57 追加档专用。 */
        val skyEvery: Int,
        /**
         * 着色器档次：档 0–5 是 `PROTOTYPE`（原型步数），档 6 起是 `LOW`（raymarch 步数更少）。
         * 只决定 sky / skyHemi / post 三个 program 的 `#define`，其余 5 个 program 与档位无关。
         */
        val profile: LighthouseShaderProfile = LighthouseShaderProfile.PROTOTYPE,
    )

    /** 阶梯里属于原型 `xh` 表的档数（这些档的数值与行为逐字照抄）。 */
    const val PROTOTYPE_RUNGS = 4

    /** 画质阶梯，从高到低。前 [PROTOTYPE_RUNGS] 档 ⛔ 顺序与数值不可改。 */
    val LADDER: List<Level> = listOf(
        // ── 原型 xh 四档（逐值照抄）──────────────────────────────────────────
        Level(2_300_000.0, 0.50f, 1.00f, 1, 1),
        Level(1_500_000.0, 0.42f, 0.80f, 1, 1),
        Level(1_000_000.0, 0.34f, 0.65f, 1, 1),
        Level(600_000.0, 0.26f, 0.50f, 1, 1),
        // ── E57 弱 GPU 追加档（原型没有）────────────────────────────────────
        Level(400_000.0, 0.22f, 0.50f, 2, 1),
        Level(280_000.0, 0.20f, 0.50f, 2, 2),
        // 档 6 起：着色器也换 LOW 档（像素数不再是瓶颈，见类注释）
        Level(200_000.0, 0.18f, 0.40f, 2, 2, profile = LighthouseShaderProfile.LOW),
        Level(140_000.0, 0.16f, 0.40f, 4, 3, profile = LighthouseShaderProfile.LOW),
        Level(100_000.0, 0.15f, 0.35f, 4, 4, profile = LighthouseShaderProfile.LOW),
    )

    /** 天空只占屏幕上部 `y ∈ [0.321, 1.02]`，且是半球展开图 ⇒ 高度系数（原型 `qo - 0.012`，`qo = 1/3`）。 */
    const val SKY_TOP = 1.02f
    const val SKY_BOTTOM = 1f / 3f - 0.012f

    /** 反射探针的基准分辨率（原型固定 `320×160`，再乘 [Level.reflScale]）。 */
    const val REFL_BASE_WIDTH = 320
    const val REFL_BASE_HEIGHT = 160

    /** 原型 `dt = min(devicePixelRatio, 2)` 的封顶值。 */
    const val MAX_DPR = 2.0

    /** 渲染尺寸下限（原型 `Math.max(16, …)`）。 */
    const val MIN_RENDER_PX = 16

    /**
     * 追加档的天空目标下限。日盘直径 1.5° ≈ 天空带角高 13.7° 的 11% ⇒ 高度 44 px 时日盘约 5 px；
     * 再矮就会被模糊抹掉。宽度 240 px 对应日盘约 5–6 px（随画幅）。
     */
    const val SKY_MIN_WIDTH = 240
    const val SKY_MIN_HEIGHT = 44

    /** 设备像素按 `min(dpr, 2)` 封顶后的等效缩放（原型 `dt`）。 */
    fun densityCapScale(dpr: Float): Float =
        if (dpr <= 0f || dpr.isNaN()) 1f else min(1f, (MAX_DPR / dpr.toDouble()).toFloat())

    /**
     * 当前档位下主画布（Surface 缓冲区）应有的尺寸。
     *
     * ⚠️ 入参必须是 **View 的布局尺寸**（不是 Surface 尺寸）：拿 Surface 尺寸当基准会一路缩到 0。
     */
    fun renderSize(viewW: Int, viewH: Int, dpr: Float, levelIndex: Int): Pair<Int, Int> {
        val cap = densityCapScale(dpr)
        val baseW = viewW * cap.toDouble()
        val baseH = viewH * cap.toDouble()
        val level = LADDER[levelIndex.coerceIn(0, LADDER.lastIndex)]
        val pixels = baseW * baseH
        val l = if (pixels <= 0.0) 1.0 else min(1.0, sqrt(level.maxPix / pixels))
        val w = max(MIN_RENDER_PX, (baseW * l).roundToInt())
        val h = max(MIN_RENDER_PX, (baseH * l).roundToInt())
        return w to h
    }

    /** 相对 View 布局尺寸的总缩放。 */
    fun renderScale(viewW: Int, viewH: Int, dpr: Float, levelIndex: Int): Float {
        if (viewW <= 0) return 1f
        return renderSize(viewW, viewH, dpr, levelIndex).first.toFloat() / viewW
    }

    /** 天空目标宽度：`round(renderW · skyScale)`（追加档有下限）。 */
    fun skyWidth(renderW: Int, levelIndex: Int): Int {
        val i = levelIndex.coerceIn(0, LADDER.lastIndex)
        val w = (renderW * LADDER[i].skyScale).roundToInt().coerceAtLeast(1)
        return if (i >= PROTOTYPE_RUNGS) max(w, SKY_MIN_WIDTH) else w
    }

    /**
     * 天空目标高度：`round(renderH · skyScale · (SKY_TOP − SKY_BOTTOM) / 2)`。
     * `(SKY_TOP − SKY_BOTTOM) / 2 = 0.3493`（§9.5 表：1080p 档 0 ⇒ `1080 × 0.5 × 0.3493 = 189`）。
     */
    fun skyHeight(renderH: Int, levelIndex: Int): Int {
        val i = levelIndex.coerceIn(0, LADDER.lastIndex)
        val h = (renderH * LADDER[i].skyScale * (SKY_TOP - SKY_BOTTOM) / 2f).roundToInt().coerceAtLeast(1)
        return if (i >= PROTOTYPE_RUNGS) max(h, SKY_MIN_HEIGHT) else h
    }

    /** 反射目标尺寸（基准 320×160 × reflScale）。 */
    fun reflWidth(levelIndex: Int): Int =
        (REFL_BASE_WIDTH * LADDER[levelIndex.coerceIn(0, LADDER.lastIndex)].reflScale).roundToInt().coerceAtLeast(1)

    fun reflHeight(levelIndex: Int): Int =
        (REFL_BASE_HEIGHT * LADDER[levelIndex.coerceIn(0, LADDER.lastIndex)].reflScale).roundToInt().coerceAtLeast(1)
}
