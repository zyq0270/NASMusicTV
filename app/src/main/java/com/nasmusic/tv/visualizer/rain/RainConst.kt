package com.nasmusic.tv.visualizer.rain

/**
 * E58「午夜窗雨」的**唯一常量真源**（方案 §2 全部数字都在这里，⛔ 别处不写同义字面量）。
 *
 * 逐项出处：`docs/archive/Midnight Window — rain on glass.html`（下称原型）的对应行号写在每条注释里。
 * 门禁 `RainQualityGateTest` 直接扫本文件，六个关键常量必须**以语句级字面量**存在：
 * `900 / 8.4 / 22 / 0.62 / 2 / 4`。
 */
object RainConst {

    // ── 分层与降采样（原型 131-139、568-575）──────────────────────────────
    /** 背景层降采样倍率：`BW = ceil(W / 2)`（原型 `BGS`）。 */
    const val BGS = 2

    /** 雾层降采样倍率：`FW = ceil(W / 4)`（原型 `FOGS`）。 */
    const val FOGS = 4

    /** 静态底图降采样倍率：先画 `BW/7 × BH/7` 再放大回 `BW × BH`（原型 `paintBase`）。 */
    const val BASE_DIV = 7

    /** 雾层「失焦背景」降采样倍率：`tiny = max(8, ceil(W / 26))`（原型 575）。 */
    const val TINY_DIV = 26

    /** `tiny` 的最小边长（原型 `Math.max(8, …)`）。 */
    const val TINY_MIN = 8

    // ── 雨滴对象池与物理（原型 315、331、354-429）────────────────────────
    /** 固定对象池容量（原型 `MAXD`）。⛔ 不读 `ctx.quality.maxParticles`。 */
    const val MAXD = 900

    /** 静止 → 滑落的半径门槛（原型 `RSLIDE`，**不是整数**，⛔ 不要规整成 8）。 */
    const val RSLIDE = 8.4

    /** 单滴半径上限（原型 `RMAX`）。 */
    const val RMAX = 22.0

    /** 折射系数（原型 `K`）：雨珠里填的是背景的 `1/K` 倍翻转缩小副本。 */
    const val K = 0.62

    /** 静音基线雨强（原型 Rain 滑块默认 55 / 100）。 */
    const val INTENSITY_BASE = 0.55

    /** 生成率 `rate = (3 + 46·i² + 10·i) · area` 的三个系数（原型 356）。 */
    const val RATE_C0 = 3.0
    const val RATE_C2 = 46.0
    const val RATE_C1 = 10.0

    /** 单滴半径 `r = 1.6 + rand^3.4 · 7.2`（原型 361）。 */
    const val DROP_R0 = 1.6
    const val DROP_RK = 3.4
    const val DROP_RS = 7.2

    /** 生成时合并的半径平方阈值系数（原型 368：`< rr²·0.5`）。 */
    const val MERGE_SPAWN = 0.5

    /** 运动中合并的半径收缩系数（原型 416：`rr = (o.r + d.r)·0.72`）。 */
    const val MERGE_MOVE = 0.72

    /** 水珠率 `bn = (18 + 150·i) · area · dt`（原型 372）。 */
    const val BEAD_C0 = 18.0
    const val BEAD_C1 = 150.0

    /** 粘滑：`stick = 0.12 + rand·0.7`，`rand < 0.28` 时速度骤降到 12%（原型 390）。 */
    const val STICK_BASE = 0.12
    const val STICK_RANGE = 0.7
    const val STICK_DROP_P = 0.28
    const val STICK_DROP_K = 0.12

    /** 尺度因子 `sizeF = min(1, (r - 3) / 15)`；速度 `vmax = 50 + 300·sizeF`；加速度 `180 + 520·sizeF`。 */
    const val SIZE_R0 = 3.0
    const val SIZE_RANGE = 15.0
    const val VMAX_C0 = 50.0
    const val VMAX_C1 = 300.0
    const val ACC_C0 = 180.0
    const val ACC_C1 = 520.0

    /** 横向摆动 `lat = (sin(2.7t+s)·16 + sin(7.1t+1.7s)·6) · (vy / 260)`（原型 392）。 */
    const val LAT_W1 = 2.7
    const val LAT_A1 = 16.0
    const val LAT_W2 = 7.1
    const val LAT_A2 = 6.0
    const val LAT_VREF = 260.0

    /** 擦雾深度 `tw = 0.5 + 0.16·sin(9t+s) + 0.08·sin(23t+3s)`（原型 397）。 */
    const val TW_C = 0.5
    const val TW_W1 = 9.0
    const val TW_A1 = 0.16
    const val TW_W2 = 23.0
    const val TW_A2 = 0.08

    /** 轨迹分裂：`trail = 7 + rand·22`，`tr = r·(0.16 + rand·0.2)`，门槛 `1.1`（原型 405-409）。 */
    const val TRAIL_BASE = 7.0
    const val TRAIL_RANGE = 22.0
    const val TRAIL_BASE_ON_SPAWN = 10.0
    const val TRAIL_RANGE_ON_SPAWN = 20.0
    const val SPLIT_R0 = 0.16
    const val SPLIT_R1 = 0.2
    const val SPLIT_MIN = 1.1
    const val SPLIT_SHRINK = 0.55

    /** 分裂 / 合并后的速度增量（原型 420）。 */
    const val MERGE_VY_BUMP = 20.0

    /** 半径小于它就不再滑落（原型 412）。 */
    const val MOVE_MIN_R = 3.2

    /** 出屏判据 `y - r > H + 4`（原型 424）。 */
    const val DEATH_MARGIN = 4.0

    // ── 雾 / 水珠 / 合成（原型 497-558）──────────────────────────────────
    /** 雾遮罩回雾速率（`dt·0.06`，原型 499）。 */
    const val FOG_REFILL = 0.06

    /** 雾遮罩初始浓度（原型 590）。 */
    const val FOG_INIT_ALPHA = 0.94

    /** 雾背景 `lighter` 放大一档的边距比例与透明度（原型 507-508）。 */
    const val FOG_BLEED = 0.03
    const val FOG_BLEED_ALPHA = 0.55

    /** 噪点叠加透明度（原型 513）。 */
    const val NOISE_ALPHA = 0.45

    /** 水珠层衰减速率（`dt·0.035`，原型 525）。 */
    const val BEAD_FADE = 0.035

    /** 水珠分泌参数 `r = 0.6 + rand^2.4 · 2.6`，`alpha = 0.3 + rand·0.45`（原型 337-338）。 */
    const val BEAD_R0 = 0.6
    const val BEAD_RK = 2.4
    const val BEAD_RS = 2.6
    const val BEAD_A0 = 0.3
    const val BEAD_A1 = 0.45

    /** 雾层合成到画面的透明度（原型 535）。 */
    const val FOG_COMP_ALPHA = 0.93

    /** 雨滴拉伸 `stretch = min(1.22, 1 + vy / 900)`（原型 545）。 */
    const val STRETCH_MAX = 1.22
    const val STRETCH_VREF = 900.0

    /** 只有半径大于它的雨滴才画折射（原型 547）。 */
    const val REFRACT_MIN_R = 2.0

    /** 擦雾半径系数（原型 398：`r·0.95`）。 */
    const val CLEAR_K = 0.95

    // ── 闪电（原型 449-455、482-493、816）────────────────────────────────
    /** 首次闪电间隔 `9 + rand·10` 秒（原型 449）。 */
    const val BOLT_FIRST_A = 9.0
    const val BOLT_FIRST_B = 10.0

    /** 后续闪电间隔 `14 + rand·26` 秒（原型 816）。 */
    const val BOLT_NEXT_A = 14.0
    const val BOLT_NEXT_B = 26.0

    /** 闪电脉冲：`{0, .8} / {.11, .45} / {.3 + rand·.2, .7}`，衰减 `exp(-dt·8)`（原型 453、483）。 */
    const val PULSE_A0 = 0.8
    const val PULSE_T1 = 0.11
    const val PULSE_A1 = 0.45
    const val PULSE_T2 = 0.3
    const val PULSE_T2_RANGE = 0.2
    const val PULSE_A2 = 0.7
    const val PULSE_DECAY = 8.0

    /** 闪光铺屏透明度上限（原型 485-488）。 */
    const val FLASH_ALPHA_FILL = 0.55
    const val FLASH_ALPHA_BOLT = 0.5

    /** 闪电横向位置 `0.15 + rand·0.7`（原型 451）。 */
    const val BOLT_X0 = 0.15
    const val BOLT_X_RANGE = 0.7

    // ── 场景与 bokeh（原型 288-312、459-496）────────────────────────────
    /** 漂移包络：`x < -0.15` 回卷 `+1.3`，`x > 1.15` 回卷 `-1.3`。 */
    const val DRIFT_MIN = -0.15
    const val DRIFT_MAX = 1.15
    const val DRIFT_WRAP = 1.3

    /** 闪烁翻转概率系数（`rand < dt·0.05`）与灭灯目标亮度（原型 472-473）。 */
    const val FLICK_P = 0.05
    const val FLICK_OFF_LEVEL = 0.08

    /** 亮度趋近速率（`min(1, dt·2.5)`，原型 473）。 */
    const val LEVEL_RATE = 2.5

    /** 呼吸：`tw = 1 - b.tw·0.5·(0.5 + 0.5·sin(simT·(0.6 + b.tw) + b.ph))`（原型 474）。 */
    const val TW_BOKEH = 0.5
    const val BOKEH_W = 0.6

    /** 半径呼吸 `R = b.r·BH·(1 + 0.04·sin(simT·0.3 + b.ph))`（原型 475）。 */
    const val BOKEH_R_PULSE = 0.04
    const val BOKEH_R_W = 0.3

    /** 场景混合速率 `mix += (target - mix)·min(1, dt·1.6)`（原型 813）。 */
    const val SCENE_MIX_RATE = 1.6

    /** bokeh 精灵边长（原型 `bokehSprite`：`s = 128`）。 */
    const val BOKEH_SPRITE = 128

    /** 雨滴 / 水珠 / 画笔 / 噪点精灵边长（原型 174、203、221、230）。 */
    const val DROP_SPRITE = 96
    const val BEAD_SPRITE = 24
    const val BRUSH_SPRITE = 64
    const val NOISE_TILE = 96

    /** 噪点瓦片：5% 概率亮点，亮点 alpha `20 + rand·50`，其余 `rand·12`（原型 233-237）。 */
    const val NOISE_ON_P = 0.05
    const val NOISE_ON_A = 20.0
    const val NOISE_ON_RANGE = 50.0
    const val NOISE_BASE_RANGE = 12.0
    const val NOISE_GRAY = 225

    /** 静态底图种子：city `47` / forest `1183`（原型 247）。 */
    const val BASE_SEED_CITY = 47
    const val BASE_SEED_FOREST = 1183

    /** bokeh 表种子：city `1987` / forest `577`（原型 287、304）。 */
    const val SCENE_SEED_CITY = 1987
    const val SCENE_SEED_FOREST = 577

    // ── 预热与 sweep（原型 602-626、704-719）────────────────────────────
    /** 预热推进帧数（原型 625）。 */
    const val SEED_FRAMES = 70

    /** 预热滴数 `130·area + 30`，半径 `1.8 + rand^2.8 · 8.5`（原型 620-623）。 */
    const val SEED_DROP_C0 = 130.0
    const val SEED_DROP_C1 = 30.0
    const val SEED_DROP_R0 = 1.8
    const val SEED_DROP_RK = 2.8
    const val SEED_DROP_RS = 8.5

    /** 预擦两条 sweep：点数与起伏幅度（原型 603-619）。 */
    const val SEED_PASS_POINTS = 70
    const val SEED_WAVE = 0.025
    const val SEED_TAPER_MIN = 0.65
    const val SEED_TAPER_RANGE = 0.35
    const val SEED_BRUSH_K = 1.05

    /** 自动 sweep：时长 1.1 s，画笔半径 ×1.35，横向 `-0.05 + 1.1·u`（原型 705-715）。 */
    const val SWEEP_DUR = 1.1
    const val SWEEP_BRUSH_K = 1.35
    const val SWEEP_X0 = -0.05
    const val SWEEP_X_SPAN = 1.1
    const val SWEEP_Y_WAVE = 0.1
    const val SWEEP_Y0_BASE = 0.3
    const val SWEEP_Y0_RANGE = 0.35

    /** 擦玻璃画笔半径 `max(34, min(62, minDim·0.07))`（原型 446）。 */
    const val BRUSH_R_MIN = 34.0
    const val BRUSH_R_MAX = 62.0
    const val BRUSH_R_K = 0.07

    /** `wipe()` 的半径系数与杀伤半径（原型 433-437）。 */
    const val WIPE_K = 1.08
    const val WIPE_FOG_K = 1.02
    const val WIPE_KILL_K = 0.9

    /** `wipeLine()` 的采样密度：`ceil(dist / (r·0.3))`（原型 443）。 */
    const val WIPE_STEP_K = 0.3

    /** 首屏水珠播种 `round(W·H / 520)`（原型 598）。 */
    const val BEAD_SEED_DIV = 520.0

    /** 单帧时间步上限（原型 810：`min(.05, …)`）。 */
    const val DT_MAX = 0.05

    /** 预热与 golden 用的固定步长（原型 `1/60`）。 */
    const val DT_60 = 1.0 / 60.0
}