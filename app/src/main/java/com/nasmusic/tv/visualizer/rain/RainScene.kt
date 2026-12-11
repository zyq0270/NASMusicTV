package com.nasmusic.tv.visualizer.rain

import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * 场景里的一颗光斑（原型 bokeh 条目 `{x,y,r,col,a,v,tw,ph,flick,lvl,on}`）。
 *
 * ⚠️ 用可变类而不是 `data class` 的不可变拷贝：这些对象**只在 [RainScene] 构建期创建一次**，
 * 逐帧只原地改字段（`x / lvl / on`）⇒ 不违反 `drawContent` 零分配红线。
 */
internal class Bokeh(
    var x: Double = 0.0,
    var y: Double = 0.0,
    var r: Double = 0.0,
    var col: Int = 0,
    var a: Double = 0.0,
    var v: Double = 0.0,
    var tw: Double = 0.0,
    var ph: Double = 0.0,
    var flick: Boolean = false,
) {
    /** 亮度包络 0..1（原型 `lvl`），音频 M3 只改它的**目标**，不改公式。 */
    var lvl: Double = 1.0

    /** 霓虹开合（原型 `on` 1 / 0）。 */
    var on: Int = 1
}

/**
 * 场景表（city / forest，可继续扩展）与交叉淡化状态（原型 286-312、459-481、813）。
 *
 * ## 场景选择：**切歌必换**（所有者 2026-12-11 裁决，覆盖原型的哈希口径）
 * 原型与方案 §四 的 D3=B 用 `hash(songId) and 1`（**稳定哈希低位**），副作用是任意两首歌
 * 有 50% 概率落在同一场景 ⇒ 真机上「自动换歌后画面没变」。所有者要求改成
 * **切歌就换一个场景、不用哈希**，并且以后还要继续加场景 ⇒ 这里改为**轮转**：
 * `to = (当前视觉主导场景 + 1) % COUNT`（[COUNT] 是场景总数，加场景时同步登记）。
 *
 * ⚠️ `songId == null` / 空串时**保持当前场景**，⛔ 不回落 city ——
 * 否则停止播放的瞬间画面会突然换场景（方案 §六 A-0 的显式约束）。
 *
 * ⚠️「上次停留场景」是**跨实例**记忆（放在 companion）：退出效果再进不会换景。
 */
internal class RainScene {

    /** 场景标识（同时是 [RainSprites.baseBitmap] 的 `kind`）。 */
    companion object {
        const val CITY = 0
        const val FOREST = 1

        /**
         * 场景总数。
         *
         * ⭐ **新增场景的登记点（三处必须同步）**：
         * 1. 这里 `+1`；
         * 2. [sets] 追加一组 bokeh 表，并由对应的 `buildXxx()` 填充；
         * 3. [RainSprites.baseBitmap] 补该 `kind` 的底图画法。
         *
         * 轮转用 `% COUNT`，⛔ 不要写死 `and 1` / `% 2`。
         */
        const val COUNT = 2

        /** 跨实例记忆的「上次停留场景」：退出效果再进保持同一场景。 */
        private var lastIndex = CITY
    }

    /** 每场景一组 bokeh（索引 = 场景号，新增场景往后追加）。 */
    private val sets: Array<ArrayList<Bokeh>> = arrayOf(ArrayList(140), ArrayList(80))

    /** city 的 bokeh 表（原型 `buildCity()`，种子 1987）。 */
    val city: ArrayList<Bokeh> get() = sets[CITY]

    /** forest 的 bokeh 表（原型 `buildForest()`，种子 577）。 */
    val forest: ArrayList<Bokeh> get() = sets[FOREST]

    /** 取第 [index] 个场景的 bokeh 表（渲染层按 [from] / [to] 取用）。 */
    fun bokehOf(index: Int): ArrayList<Bokeh> = sets[index]

    /** 过渡起点场景；`mix == 1` 时等于 [to]。 */
    var from: Int = lastIndex
        private set

    /** 目标场景。 */
    var to: Int = lastIndex
        private set

    /** 过渡进度 0..1：0 = 纯 [from]，1 = 纯 [to]。 */
    var mix: Double = 1.0
        private set

    /** 当前目标场景（旧名兼容 = [to]）。 */
    val target: Int get() = to

    /**
     * [from] 侧 bokeh（灯光）权重。
     *
     * ⚠️ 稳态（`from == to`，即过渡已收敛）**必须**是 1.0：`advance()` 收敛时会置 `from = to`，
     *    若此时仍按 `1 - mix` 算（= 0），而 [to] 组又因「非交叉期」被跳过 ⇒ **灯光整层消失**
     *    （2026-12-11 电视实测：「刚切换有灯光，过几秒灯没了」）。
     */
    val fromWeight: Double get() = if (from == to) 1.0 else 1.0 - mix

    /** [to] 侧 bokeh 权重：稳态为 0（⛔ 不与 [from] 组重复画同一张表），交叉期为 [mix]。 */
    val toWeight: Double get() = if (from == to) 0.0 else mix

    /** 上一次见到的非空 `songId`（判断「换歌」用）。 */
    private var lastSongId: String? = null

    /**
     * 切换世代号：**每次真正发生场景切换**就 +1。
     *
     * 渲染器据此做「一次性重置」（雾面 / 水珠层 / 雨滴池），⛔ 不用 `mix == 0.0` 之类的
     * 每帧条件判断 —— 那样在过渡帧里会反复重置。
     */
    var epoch: Int = 0
        private set

    init {
        buildCity()
        buildForest()
    }

    // ── 表构建（⛔ 逐行照抄原型，随机调用顺序是 golden 的一部分）──────────

    private fun addCity(
        list: ArrayList<Bokeh>,
        rand: RainRandom,
        x: Double,
        y: Double,
        rad: Double,
        col: Int,
        a: Double,
        v: Double,
        tw: Double,
        flick: Boolean,
    ) {
        list.add(Bokeh(x, y, rad, col, a, v, tw, rand.next() * 6.283, flick))
    }

    private fun buildCity() {
        val r = RainRandom(RainConst.SCENE_SEED_CITY)
        val l = city
        val cols = intArrayOf(
            RainSprites.COL_WARM,
            RainSprites.COL_AMBER,
            RainSprites.COL_WHITE,
            RainSprites.COL_WARM,
        )
        // ① 窗格暖光 54 颗（原型 289）
        for (i in 0 until 54) {
            addCity(
                l, r,
                r.next(), 0.06 + r.next() * 0.46, 0.007 + r.next() * 0.013,
                cols[i % 4], 0.3 + r.next() * 0.4, 0.0, 0.15 + r.next() * 0.35,
                r.next() < 0.35,
            )
        }
        // ② 左侧路灯串 10 颗（原型 290）
        for (i in 0 until 10) {
            val u = i / 9.0
            addCity(
                l, r,
                0.02 + u * 0.52 + (r.next() - 0.5) * 0.03,
                0.6 - u * 0.1,
                0.11 * (1.0 - u * 0.72),
                RainSprites.COL_AMBER, 0.52, 0.0, 0.04, false,
            )
        }
        // ③ 右侧路灯串 7 颗（原型 291）
        for (i in 0 until 7) {
            val u = i / 6.0
            addCity(
                l, r,
                0.98 - u * 0.36,
                0.58 - u * 0.08,
                0.09 * (1.0 - u * 0.7),
                RainSprites.COL_AMBER, 0.42, 0.0, 0.04, false,
            )
        }
        // ④ 红色尾灯 12×2（成对、向上漂移 `v < 0`，原型 292-295）
        for (i in 0 until 12) {
            val x = r.next()
            val y = 0.7 + r.next() * 0.13
            val rad = 0.018 + r.next() * 0.03
            val v = -(0.006 + r.next() * 0.012)
            addCity(l, r, x, y, rad, RainSprites.COL_RED, 0.75, v, 0.03, false)
            addCity(l, r, x + rad * 1.1, y, rad, RainSprites.COL_RED, 0.75, v, 0.03, false)
        }
        // ⑤ 底部白色车灯 6 颗（原型 296）
        for (i in 0 until 6) {
            addCity(
                l, r,
                r.next(), 0.8 + r.next() * 0.12, 0.06 + r.next() * 0.06,
                RainSprites.COL_WHITE, 0.36, 0.005 + r.next() * 0.01, 0.03, false,
            )
        }
        // ⑥ teal 霓虹 3 + 6 + 1（原型 297-299）
        addCity(l, r, 0.7, 0.3, 0.055, RainSprites.COL_TEAL, 0.6, 0.0, 0.5, true)
        addCity(l, r, 0.745, 0.33, 0.04, RainSprites.COL_TEAL, 0.55, 0.0, 0.5, true)
        addCity(l, r, 0.66, 0.34, 0.03, RainSprites.COL_TEAL, 0.5, 0.0, 0.6, false)
        for (j in 0 until 6) {
            addCity(l, r, 0.86, 0.12 + j * 0.052, 0.026, RainSprites.COL_TEAL, 0.62, 0.0, 0.45, false)
        }
        addCity(l, r, 0.31, 0.22, 0.035, RainSprites.COL_TEAL, 0.45, 0.0, 0.8, true)
        // ⑦ 超大柔光 4 颗（原型 300）
        addCity(l, r, 0.24, 0.64, 0.36, RainSprites.COL_AMBER, 0.1, 0.0, 0.0, false)
        addCity(l, r, 0.78, 0.8, 0.3, RainSprites.COL_RED, 0.07, 0.0, 0.0, false)
        addCity(l, r, 0.78, 0.28, 0.24, RainSprites.COL_TEAL, 0.07, 0.0, 0.0, false)
        addCity(l, r, 0.52, 0.92, 0.4, RainSprites.COL_WARM, 0.06, 0.0, 0.0, false)
    }

    private fun addForest(
        list: ArrayList<Bokeh>,
        rand: RainRandom,
        x: Double,
        y: Double,
        rad: Double,
        col: Int,
        a: Double,
        v: Double,
        tw: Double,
    ) {
        list.add(Bokeh(x, y, rad, col, a, v, tw, rand.next() * 6.283, false))
    }

    private fun buildForest() {
        val r = RainRandom(RainConst.SCENE_SEED_FOREST)
        val l = forest
        val cols = intArrayOf(
            RainSprites.COL_LEAF,
            RainSprites.COL_LIME,
            RainSprites.COL_JADE,
            RainSprites.COL_PALE,
            RainSprites.COL_MOSS,
            RainSprites.COL_LEAF,
            RainSprites.COL_JADE,
        )
        // ① 叶隙光斑 64 颗（原型 307）
        for (i in 0 until 64) {
            addForest(
                l, r,
                r.next(), r.next() * 0.9,
                0.012 + r.next().pow(2.2) * 0.09,
                cols[i % cols.size], 0.25 + r.next() * 0.4, (r.next() - 0.5) * 0.004,
                0.2 + r.next() * 0.5,
            )
        }
        // ② 萤火 9 颗（原型 308）
        for (i in 0 until 9) {
            addForest(
                l, r,
                r.next(), 0.5 + r.next() * 0.4, 0.004 + r.next() * 0.006,
                RainSprites.COL_PALE, 0.9, (r.next() - 0.5) * 0.01, 1.2,
            )
        }
        // ③ 柔光 3 颗（原型 309）
        addForest(l, r, 0.3, 0.35, 0.4, RainSprites.COL_JADE, 0.07, 0.0, 0.0)
        addForest(l, r, 0.75, 0.6, 0.35, RainSprites.COL_LEAF, 0.06, 0.0, 0.0)
        addForest(l, r, 0.6, 0.15, 0.25, RainSprites.COL_TEAL, 0.05, 0.0, 0.0)
    }

    // ── 场景选择：切歌必换（所有者 2026-12-11 裁决）────────────────────

    /**
     * 换歌回调。**每换一首歌就前进一个场景**；`null` / 空串 ⇒ 保持当前场景。
     *
     * - 首次拿到 `songId`（刚进效果）⇒ 沿用跨实例记忆的场景，⛔ 不切换；
     * - 同一 `songId` 重复调用 ⇒ 幂等（渲染器每帧都会调它）。
     */
    fun onSong(songId: String?) {
        if (songId.isNullOrEmpty()) return
        if (songId == lastSongId) return
        val first = lastSongId == null
        lastSongId = songId
        if (first) {
            from = to
            mix = 1.0
            return
        }
        switchToNext()
    }

    /**
     * 前进一个场景。
     *
     * ⚠️ 基准必须是 **`to`（目标序号）** 而不是「视觉主导场景」：连续快速切歌时
     * `mix` 还没推进（仍为 0），若拿视觉主导（= `from`，即切换前的场景）当基准，
     * 下一首会算出同一个 `to` ⇒ **切歌却不换场景**（2026-12-11 单测抓到）。
     * 视觉主导只用来定过渡起点 [from]。
     */
    private fun switchToNext() {
        from = if (mix >= 0.5) to else from
        to = (to + 1) % COUNT
        mix = 0.0
        lastIndex = to
        epoch++
    }

    /** 直接对齐当前目标（`onEnter` 用：⛔ 不做入场动画）。 */
    fun snapToTarget() {
        mix = 1.0
        from = to
    }

    /** 交叉淡化推进（速率沿用原型 `sceneMix` 的 1.6/s，约 1.5 s 走完）。 */
    fun advance(dt: Double) {
        if (mix >= 1.0) return
        mix += (1.0 - mix) * min(1.0, dt * RainConst.SCENE_MIX_RATE)
        if (mix > 0.999) {
            mix = 1.0
            from = to
        }
    }

    // ── 逐帧状态（原型 467-481）──────────────────────────────────────

    /**
     * 更新一颗 bokeh 的状态并给出本帧的 `(alpha, radiusPx)`。
     *
     * @param weight `1 - mix`（[from] 侧）或 `mix`（[to] 侧）；< 0.002 时调用方应跳过
     * @param bh 背景层高度（像素），半径按它缩放
     * @param gain M3 的亮度增益（静音 = 1.0，⛔ 不是 0）
     */
    fun step(
        b: Bokeh,
        dt: Double,
        simT: Double,
        weight: Double,
        bh: Int,
        gain: Double,
        drift: Double,
        rand: RainRandom,
        out: DoubleArray,
    ) {
        if (b.v != 0.0) {
            b.x += b.v * dt * drift
            if (b.x < RainConst.DRIFT_MIN) b.x += RainConst.DRIFT_WRAP
            if (b.x > RainConst.DRIFT_MAX) b.x -= RainConst.DRIFT_WRAP
        }
        if (b.flick && rand.next() < dt * RainConst.FLICK_P) b.on = if (b.on != 0) 0 else 1
        val target = if (b.on != 0) 1.0 else RainConst.FLICK_OFF_LEVEL
        b.lvl += (target * gain - b.lvl) * min(1.0, dt * RainConst.LEVEL_RATE)
        val tw = 1.0 - b.tw * RainConst.TW_BOKEH *
            (0.5 + 0.5 * sin(simT * (RainConst.BOKEH_W + b.tw) + b.ph))
        val radius = b.r * bh * (1.0 + RainConst.BOKEH_R_PULSE * sin(simT * RainConst.BOKEH_R_W + b.ph))
        out[0] = min(1.0, b.a * tw * b.lvl * weight)
        out[1] = radius
    }
}