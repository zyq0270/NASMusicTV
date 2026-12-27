# E52「旷野公路」电视性能优化开发方案（5–9 fps → 30 fps）

> **状态**：**v2.40.6 批 0–6 已落码 + 三轮代码审阅修复 + 两轮真机根因修复；手机真机已验、电视复测待做** —— 私有分支 `feat/e51-private` 代码最新提交 `168f1a0`（批 0–6 → 审阅修复 `fe4d8c3` / `56711a8` / `386e543` / `3a8b902` → 电视根因修复 `481c2a5` / `a6ca5b9` → 手机根因修复 `168f1a0`，配套技术方案 `docs/archive/e52-highway-terrain-drain-fix.md`），覆盖层同步 0 漂移；**真机**：手机（小米 22081212C / Adreno 730）默认自适应 59.6 fps（`level 0 steady`）、钉档 `level 5 / 8` 画面正常、12-25 release 包 121.2 fps（`frame stats avg=8.4`）—— 均为手机真机结果；**电视目标机（创维 9R54_G8S）在 `481c2a5` 之后未复测** —— 修复前（12-24，批 0–6 + `3a8b902` 后）实测仍 **7.77–11.11 fps**（`frameMsAvg` 90.0–128.8 ms、`cpuMs` 36.0–56.9 ms），见附录 H；附录 D 的 M0 AB 基线表**未按原样跑**（改走「落码后直接上电视取证」）；批 7 条件项中 **C4 已落码（默认关）**、**C3 / C5 未写码**；**D4 上 worker 未做**（pack 仍在 GL 线程，走 4 ms 预算退路）
> **版本**：v1.9 —— 2026-12-25：进度回填（第三轮代码审阅修复 `3a8b902`、电视真机根因修复 `481c2a5` / `a6ca5b9`、手机真机根因修复 `168f1a0`；§7 勾选与 DoD 进度、§11 Q5、§12.7 备注更新；新增附录 H 真机实测与进度记录；电视复测保持「待实测」不预填） · v1.8 —— 2026-12-24：状态回填（批 0–6 落码 + 两轮代码审阅修复 `386e543`；§7 勾选、Q5 回填、附录 E.3 过期表述订正；真机数字保持「待实测」不预填） · v1.7 —— 2026-12-23：v1.1 首轮源码核对 · v1.2 D4 线程安全核实 · v1.3 E 类重写为 E0 · v1.4 所有者五项裁决回填 · v1.5 补「§12 施工细则」（可直接开发，见附录 E.6） · **v1.6 第五轮审阅（附录 F：S1 出口缺失等 10 项订正）** · **v1.7 第六轮审阅（附录 G：A3 门禁口径等 7 项 + 1 项本轮初判已撕回，并补 v2.40.6 收口版本）**
> **本轮修订要点（v1.9）**：进度回填轮 —— 只补 §0 / §7 / §11 / §12.7 的进度与实测记录，不改施工卡与裁决；**电视复测仍是待办**。
> **日期**：2026-12-23
> **触发**：所有者真机反馈——「HIGHWAY 旷野公路 这个效果在电视上只能跑 5–9 帧/秒，太慢了，要达到 30 帧/秒」
> **基准代码**：`feat/e51-private` 当前 HEAD（= 本机覆盖层 `app/src/e51-overlay/ovl/...`，`sync_private_overlay.py --check` 退出码 0）。
> ⚠️ 本文的行号是 2026-12-23 基准（`685c04e`）；批 0–6 与后续修复已把行号整体漂走（例：`onDrawFrame` `:1262` → `:1598`）⇒ **按符号名找，不按行号找**。
> 本文的**文件:行号**均按这份代码核对（2026-12-23）；E52 源码只在私有分支，改动一律落在私有分支 + 同步覆盖层（§8）。
> **目标机**：创维 9R54_G8S —— Android 5.1.1 / API 22、**PowerVR Rogue G6110（GLES 3.1，TBDR）**、24 位深度、4 核 ARM CPU（2014 年级）。
> **版本目标**：**v2.40.6**（versionCode 246，所有者 2026-12-23 指示本轮优化升号）——施工批次与收口 DoD 全部随本版本并入；
> `app/build.gradle.kts` 与 `CHANGELOG.md` 已落号（main + `feat/e51-private` 两份同步改，条目随批次并入 CHANGELOG 的 v2.40.6 段）。
> **同类先例**：E57「灯塔」的弱 GPU 处置（`docs/technical-overview.md` §10.446，见 `:30074`「电视是纹理采样瓶颈」+ 2026-12-06 所有者裁决「宁降主画布像素，不减光照步数」）、E46 帧时实测（`docs/archive/e46-tripod-fog-plan.md`）。
> ⚠️ 本文凡写「**实测**」的数字都来自仓库既有日志/文档（出处随文标注）；写「**推定**」的是按代码与实测单价算出来的；
> 写「**待实测**」的是必须上电视一次才能定的——**不预填通过**。

---

## 〇、结论摘要（先看这段）

1. **距离目标还差 3.5–6 倍**：现在是 5–9 fps（帧时 **110–200 ms**），要 30 fps（帧时 **33.3 ms**）。
   不能靠单一旋钮达成——**GPU 帧时**与**GL 线程 CPU 帧时**两条线都得压下去，且 CPU 那条必须**与帧率脱钩**。
2. **两个叠加的瓶颈**（都有代码与历史实测支撑，具体归属按 §4 的 M0 上电视定案）：

   | # | 瓶颈 | 证据 | 量级 |
   |---|---|---|---|
   | ① | **GPU 帧时**：全屏地形着色器 13 处 `texture2D`（单像素实际执行上限 10 次）+ GGX；植被 `alphaTest discard` 击穿 TBDR 的早期深度剔除（HSR）；水面 4 采样 + discard；再加墙/模型/牌面/反光片/桥影这些层带来的**大量小 draw call 与 uniform 上传** | 2026-11-01 电视日志：`frame=84.3 mesh=23.2` ⇒ 去掉 CPU 后的余额 ≈ **83 ms 是 GPU/呈现**（= 12 fps）；自那以后又加了墙/桥影/牌面/反光片四层 | **~84 ms → 现 110–200 ms（推定）** |
   | ② | **CPU 自锁环路**：单格建格 **23 ms（实测）**、跨一格要补 11 格；低帧率下「每跨一格只隔 5–6 帧」（`dtSec` 钳 0.1 s 后 ≤10 fps 固定 5 帧，见 §3.4）⇒ 预取（2 格/帧）追不上 ⇒ 落进补欠路径（4 格/帧 = **92 ms/帧**）+ 植被补格预算 **80 ms/帧** | `HighwayGlScene.kt:4112-4350`（预算）、`:5816` / `:5872` / `:5901`（常量）、`HighwayGlScene.kt:4045`（23 ms/格）+ `docs/archive/e52-progress.md:47,331`（电视实测） | **92–172 ms/帧（推定）** |

   ⇒ **只修 GPU 只能回到 12 fps**（历史基线），**只修 CPU 也上不去**（GPU 84 ms 就压着 12 fps）。两侧一起打，才有 30 fps。
3. **先做「消肿」**（零画面变化、风险低，见 §5 A 类）：缓存 uniform 位置（每帧 10 次 `glGetUniformLocation`）、
   去掉每帧的驱动查询（`glIsTexture` ~100 次/帧）、去掉每帧分配、日志/开关挪出热路径、模型与墙体**按材质合批**（100+ 次 draw → 个位数）、
   远平面外距离剔除（`PE = 1400 m` 外本来就被裁剪，剔掉纯赚）、地形去掉 1 次恒等采样。
4. **再断环路**（D 类，最关键）：把地形格**挪到后台线程并行建**（电视 4 核，GL 线程只做提交与上传）、
   预取/补欠预算改成**时间预算**而不是格数、植被实例**槽位化**（跨格不再整块 `glBufferData` 1.4 MB）、
   植被分帧预算 80 ms → ≤ 4 ms 且放后台。
5. **自适应回退现在救不了场**（§3.5）：120 帧窗口在 6 fps 下要 **20 秒**才做第一次判定，而每次改 `renderScale` →
   `holder.setFixedSize` → `onSurfaceChanged` → **`rebuildGlResources()`（重编 12 个 program + 全量重传 VBO/贴图）** ⇒
   降一档就是一次「几百毫秒起跳」的停顿；并且上限只有 2 档、最低 0.25。
6. **所有者已拍板（2026-12-23，§11）**：C1（电视默认 LOW 几何/贴图）**不行**；C2（草密度/草距离裁减）**可以**；
   C3（弱档地形着色器）/ C4（`renderScale` 下探 0.25 以下）/ C5（远景 `farRes` 70→35）**条件同意**——
   「其他无效的话可以试试，**要随时可恢复**」⇒ 各自独立开关、默认关、能一键回原画质。
   Q5（自适应是否照灯塔做成多杠杆阶梯）也已回填：**按 A 落码**（§11 Q5）。
7. ⚠️ **不承诺具体收益数字**：本文给的每一项都是「**预期量级 + 验证判据**」，收益以 M0 的 AB 表为准；
   达标判据见 §1.2。另：E57「灯塔」在这台电视上被判定为**纹理采样瓶颈**（每次 `texture()` 粗估 11–13 ns，
   `docs/technical-overview.md:30074`），但**没有留下「减采样 ⇒ 帧时同比降」的真机对照数据**；
   所有者 2026-12-06 的裁决是「**观感优先——帧率不够时宁可再降主画布像素，也不减光照步数**」
   ⇒ ① **不能想当然地认为「采样数 = 帧时」**；② 弱档着色器排在降画布像素之后 ⇒ 所以 M0 必须先做、不能跳。
8. **进度（2026-12-25，v1.9 回填）**：批 0–6 已落码并过三轮代码审阅修复；电视 12-24 实测仍 7.77–11.11 fps、远景地形不全（附录 H）
   ⇒ 两轮真机根因修复（`481c2a5` / `a6ca5b9` / `168f1a0`）；手机真机 59.6 fps（默认自适应）、钉档 50.3 / 62.5 fps 画面正常；
   **电视复测待做**，C3 / C5 未写码，D4 上 worker 未做。

---

## 一、目标与验收口径

### 1.1 硬目标（所有者原话）

| # | 目标 | 数值 |
|---|---|---|
| T1 | 电视稳态帧率 | **≥ 30 fps**（帧时均值 ≤ 33.3 ms） |
| T2 | 长尾 | 120 帧窗口 **p95 ≤ 40 ms**；>50 ms 的卡顿帧 ≤ 1 次 / 10 秒 |
| T3 | 跨格 / 换世界不硬卡 | 单帧最大 ≤ 80 ms，且每 10 秒不超过 1 次（目标：跨格不再有可见卡顿） |
| T4 | 不劣化观感 | 除非 §11 拍板，**画面像素对账（G18 / 逐帧 ROI）不回退**；`HIGH/MEDIUM` 的 `res` 保真（同 `HighwayQualityTier` 既有口径） |
| T5 | 稳定性 | 连跑 30 min：不 OOM、不崩、帧率不持续下滑、无 `E` 级日志 |

### 1.2 验收判据（每条都要能在日志里数出来）

| 判据 | 怎么量 | 通过线 |
|---|---|---|
| 稳态帧率 | `logcat -s Highway` 的 `stats`（120 帧窗的 `fps` / `frameMsP95`）或 `frame stats`（240 帧窗的 `avg` / `max`） | `fps ≥ 30`、`p95 ≤ 40` |
| CPU / GPU 拆分 | §4.3 新探针的 `cpuMs`（各 `phaseNs` 之和）与 `gpuMs`（帧时 − CPU） | `cpuMs ≤ 8 ms` 常态；`gpuMs ≤ 20 ms` |
| 跨格 | `terrain rebuilt in N ms [... newlyBuilt near=…]` 的行数与数值 | 稳态跨格帧 `N ≤ 20 ms`、`newlyBuilt near=0`、`far=0` |
| 降档 | `E52 adaptive:` 行 | 稳态下**不出现**（说明档位已足够） |
| 卡顿 | `hitch` 行计数 | 10 秒 ≤ 1 次 |

### 1.3 不在目标内

* 手机端不劣化（本方案多数项是纯减负，手机同步受益；手机已有 114 fps 基线，只做回归）
* 不做新效果 / 不换渲染路线（WebView + three.js 在这台电视上不显示，见既有结论）；不改 E52 的保真口径（G18 硬护栏保留）
* 不动 `res` / 贴图上限三档的既有裁决（`HIGH 0.40 / MEDIUM 0.35 / LOW 0.30`；`res` 只有 LOW 才降）—— **所有者 2026-12-23 已裁决 C1「不行」：电视默认保持 MEDIUM 20/10/70 + 贴图不限**

---

## 二、现状与已有实测基线（全部有出处）

### 2.1 设备（`HighwayGlCaps.kt:23-33`，2026-10-29 实测）

```
GL_VERSION  = OpenGL ES 3.1 build 1.4@3632227
GL_RENDERER = PowerVR Rogue G6110      ← TBDR（分块延迟渲染），HSR 可剔除被遮挡的片元
GL_VENDOR   = Imagination Technologies
maxTextureSize = 8192 / maxVertexTextureUnits = 16 / depthBits = 24
无 GL_EXT_instanced_arrays（instancing 只能走 ES3 核心 glDrawElementsInstanced）
PVRShaderCompiler 编译一个 PBR 变体 ~5 s（早期实测）→ 现 6 个 program ≈ 600 ms
```

> TBDR 的两个直接推论：① **没有 `discard` 的不透明几何**（地形/墙/模型）在同屏多图层重叠时几乎**不重复着色**（HSR）；
> ② **带 `discard` 的几何**（植被/水面/路面色带/牌面/反光片）在 PowerVR 上**逐个片元着色**，HSR 帮不上忙 → 它们的**overdraw 是实打实的**。

### 2.2 既有实测数字

| 数字 | 出处 | 备注 |
|---|---|---|
| 15 采样/像素 @1080p = **87.2 ms（11.47 fps）**，吞吐 **357 M texel/s** | `HighwayRenderer.kt:166-171` 注释（2026-10-29 本机探针） | ⇒ 填充/采样贵；也是「renderScale ≤ 0.5 才 60 fps」的由来（该探针是**纯采样微基准**，与 E57 的 11–13 ns/次 同一量级口径） |
| 442,000 三角能跑 **38.7 fps** | 同上 | ⇒ 当时的结论「几何不是瓶颈」 |
| 单格建格（near, res 20, 441 顶点）≈ **23 ms**；走廊格（res 10, 121 顶点）≈ **5.6 ms**；远景格（res 70, 5041 顶点）≈ **330 ms** | `e52-progress.md:543`（`nearBuild=110ms … farBuild=421ms` 等）+ `HighwayGlScene.kt:4045`（"电视上单格 ≈ 23 ms"） | 冷启动 121 近景 + 307 走廊 + 9 远景 = **7718 ms**（`HighwayGlScene.kt:4132`） |
| 植被首次序列化 **1479 ms**（~145 格） | `e52-progress.md:57` | 现已分帧（按时间 80 ms 预算） |
| 电视：`frame=84.3 mesh=23.2` / `frame=84.8 mesh=0.2`（两帧 frameMs 相同） | `HighwayGlScene.kt:4062-4065`（引自 `logs_temp/e52_tv_logcat_195.log`） | ⇒ 25 ms 建格被 **~83 ms 的 GPU 等待**吸收 ⇒ 当时是 **12 fps、GPU 主导** |
| 跨格帧 `terrain rebuilt in 314 ms [nearBuild=247ms corridor=34ms farBuild=0ms veg=32ms]` | 同上（`e52-progress.md:331`） | 跨格 11 格 × 23 ms |
| `grass=11047 / bush=19` | `e52-progress.md:909`（`hitch … vegTree=0 grass=11047 bush=19`） | 草的实例数（典型值） |
| Lighthouse（E57）弱 GPU 档：电视被判为**纹理采样瓶颈**（每次 `texture()` 粗估 11–13 ns）；所有者 2026-12-06 裁决「观感优先——宁可再降主画布像素，也不减光照步数」 | `docs/technical-overview.md:30074` | ⚠️ 重要先例：① **采样数 ≠ 线性帧时**，没有真机对照数据前不按源码估算下结论；② 裁决排序是「降画布像素先于减着色器项」⇒ 直接决定 §11 的 Q3/Q4 建议 |

### 2.3 当前生效的配置（电视默认）

| 项 | 值 | 出处 |
|---|---|---|
| 画质档 | `VisualQuality.Default = MEDIUM` → `renderScale 0.35`、`res 20 / 10 / 70`、贴图不限 | `data/model/AppSettings.kt:808`、`HighwayQualityTier.kt:132-141` |
| 缓冲区尺寸 | 1080p 屏 → **672×378 = 254k 像素**（若电视 Surface 是 720p 则更小；**待实测**，`surface buffer` 日志有打印） | `HighwayGLSurfaceView.kt` `applySurfaceSize()` |
| 近景窗口 | 11×11 = **121 格**（`NEAR_CELL_RADIUS = 5`） | `HighwayGlScene.kt:5789` |
| 走廊 | 90 行（前 75 + 后 15）× 宽 5 = **450 格**（槽 480） | `HighwayCorridor.kt:34-47` |
| 远景 | 3×3 = **9 格** | `HighwayGlScene.kt:5938` |
| 场景层 | 天空 + 地形(3 层) + 路面 + 路边模型 + 墙 + 反光片 + 植被(3 种) + 水面 + 桥影 | `HighwayGlScene.kt:1540-1572` |
| 自适应 | 120 帧窗 p95 > 22 ms 持续 2 s → 降档（最多 2 次）；阶梯 0.40/0.35/0.30/0.25 | `HighwayAdaptiveQuality.kt:37-63` |
| EGL | `(8,8,8,0,24,0)`，无 MSAA、无 alpha | `HighwayGLSurfaceView.kt` init |

---

## 三、每帧成本盘点（代码级）

### 3.1 一帧的次序（`HighwayGlScene.onDrawFrame()`, `HighwayGlScene.kt:1262-1578`）

```mermaid
flowchart TD
  S["onDrawFrame：算 dt / 自适应 / 过渡 / 清屏"] --> T["chain.maintain + 自动驾驶（0..2 节点）"]
  T --> R["相机 / 投影矩阵"]
  R --> M["maybeRebuildMesh（跨格才进）+ prefetchNearCell"]
  M --> SK["drawSky（2 draw，关深度）"]
  SK --> TR["drawTerrain（far / corridor / near 各 1 draw）"]
  TR --> RD["drawRoad（1 draw）"]
  RD --> MD["drawModels（每实例 1 draw + 路牌牌面再 1 draw）"]
  MD --> WL["drawWalls（每墙网格 1 draw，两趟）"]
  WL --> CE["drawCatsEyes（1 draw 点）"]
  CE --> VG["drawVegetation（3 次 instanced draw）"]
  VG --> WT["drawWater（1 draw）"]
  WT --> BS["drawBridgeShadow（半透明，每网格 1 draw）"]
```

### 3.2 GPU 侧（Hills · MEDIUM · 672×378 = 254k 像素 · 1080p 屏时）

| # | 层 | draw 数 | 顶点调用（稳态） | 每像素采样 | 备注（行号 / 证据） |
|---|---|---|---|---|---|
| G1 | 天空 | 2（quad + 裙边） | 8 | ~2（云 + mix） | `drawSky` `:5031`；关深度、全屏覆盖 |
| G2 | 地形 远景 | 1 | 9×5041 = **45,369** | ≤10（源码 13 处） | `drawTerrainHills` `:4728`；顶点着色器还要 **4 次 VTF**（`HighwayGlsl.kt:1851` 起） |
| G3 | 地形 走廊 | 1 | 450×121 = **54,450** | ≤10（源码 13 处） | 走廊 90 行（前 75 + 后 15）× 5 宽；`fogFar = 1400 × env.fogFar`（24 个天气：21 个 = **1400 m**、1 个 1050 m、2 个 700 m）⇒ 走廊基本都在雾内、**不能按雾距剔** |
| G4 | 地形 近景 | 1 | 121×441 = **53,361** | ≤10（源码 13 处） | 与远景/走廊**同屏三层叠加**（HSR 可剔除；无 discard ⇒ 不重复着色） |
| G5 | 路面 | 1 | 4+10 段 ribbon | 1 + discard | `drawRoad` `:3524`；`discard` 见 `HighwayGlsl.kt:3010` |
| G6 | 路边模型 | **≥ 83 + 路牌数**（`NODE_INTERVAL=24` over 2000 节点 ⇒ 路肩标 ~83；路牌由 `HighwaySignPlacer` 给）；**其中大半在远平面外却照样提交** | 每种模型顶点 × 实例 | 0 采样（纯色） | `drawModels` `:2797`：**每实例** 3 次 uniform（色 / alpha / 矩阵）+ `glBindBuffer` + 2 次 attrib + 1 次 draw |
| G7 | 路牌牌面 | 每个路牌 +1 draw + **1 次 program 切换 + ~20 次 uniform + 贴图绑定 + 切回** | 4 | 1 + discard | `drawSignFace` `:2850-2905`；`discard` `HighwayGlsl.kt:3634` |
| G8 | 墙 / 桥墙 / 桥影 | 每个 `WallMesh` 1 draw（两趟 + 桥影趟） | 见 `WALL_MAX_VERTS=300000` | 采样趟 1 + discard | `drawWalls` `:3097`、`drawBridgeShadow` `:3268` |
| G9 | 反光片 | 1（GL_POINTS） | 点数 | 0 + discard | `drawCatsEyes` `:3398` |
| G10 | 植被 树 / 草 / 灌木 | 3（instanced） | 草 **11,047 × 8 = 88k**、树/灌木另计 | 2 + **discard** | `drawVegetation` `:3878`、`drawVegInstances` `:3956`；**顶点着色器每顶点 4 次 VTF**（草：fade/fade0/fade1 + heather 噪声，`HighwayGlsl.kt:4250-4310`）⇒ **~35 万次顶点采样/帧** |
| G11 | 水面 | 1（841 顶点 / 4704 索引，1400×1400 m） | 841 → 但覆盖下半屏 | 4 + discard | `drawWaterInner` `:2591`；`discard` `HighwayGlsl.kt:3171` |
| G12 | 白过场 | 仅换歌 / 切景色的 1 秒内 | 3 | 0 | `drawWhiteQuad` |

**GPU 侧小结**
* **单像素最贵的是地形**：源码 **13 处 `texture2D`**，同一像素**实际执行上限 10 次**（6 次恒定：`uFadeRockMap`×3 / `uHeatherMap` / `uGrassMap` / `uForestMap`；`height<4` 沙 1 次、`roadProx∈(-0.2,0.7)` 砾 1 次；岩石段 `if/else` 二选一 2 次）+ 完整 GGX/半球光/雾（`TERRAIN_FRAGMENT_SHADER`，`HighwayGlsl.kt:2026` 起；分支在 `:2230` / `:2246` / `:2281`）。
* **overdraw 实打实的是带 discard 的层**：草（11k 实例）、水面（下半屏）、路面、牌面 —— PowerVR 的 HSR 对 `discard` 失效。
* **顶点侧最贵的是 VTF（顶点纹理采样）**：地形 ~15.3 万顶点 × 4 + 草 8.8 万 × 4 ≈ **近 100 万次/帧**。
* **driver 侧最贵的是「小 draw + 每 draw uniform / 切 program」**：模型 + 牌面 + 墙加起来上百次 draw，全部远离 databatch。

### 3.3 CPU（GL 线程）侧

| # | 项 | 位置 | 量级 | 性质 |
|---|---|---|---|---|
| C1 | **近景建格** | `maybeRebuildMesh` `:4112`；预算 `:5872` `NEAR_BUILD_PER_FRAME = 4`、预取 `:5816` `NEAR_PREFETCH_PER_FRAME = 2` | **23 ms/格**（实测）⇒ 预取 46 ms/帧、补欠 **92 ms/帧** | 主嫌疑 |
| C2 | **走廊建格** | `syncCorridorSlots` `:4421`；预算 `:5873` = 12 | 5.6 ms/格；跨格新增 1 行 5 格 = 28 ms；冷启动要建 450 格 | 次嫌疑 |
| C3 | **远景建格** | `maybeRebuildMesh` 远景段；预算 `:5874` = 1 | **~330 ms/格**；跨 700 m 一次要 3 格 ⇒ **每个 ~35 s 一次、连续 3 帧各 ~330 ms** | 卡顿源 |
| C4 | **植被序列化（pack）** | `uploadVegetation` `:3673`；`VEG_PACK_BUDGET_MS = 80` `:5901` | 每格 ~10 ms（1479 ms / ~145 格）；**每帧预算 80 ms**（只要还有格没序列化就吃满） | 主嫌疑 |
| C5 | **植被实例整块上传** | `uploadFloatScratch` `:3840` | 跨格时把 ~11k 草（18 float/实例，**≈ 795 KB**）+ 树 + 灌木**整块** `glBufferData`（尺寸变 ⇒ 重新分配） | 每跨格 1 次 |
| C6 | **远景打洞索引重建** | `rebuildFarIndices` `:4633` | 每次跨格：算空洞 + `ShortArray` 0.3–0.5 MB `glBufferSubData` | 每跨格 1 次 |
| C7 | **每帧驱动查询** | `bindTexture` `:4995-4999`：**每次调用都 `glGetUniformLocation`**，地形每帧 10 张图 ⇒ **10 次/帧**；`signFaceTexture` `:2935` / `wallTexture` `:3239`：**每次绘制都 `glIsTexture`** ⇒ **~100 次/帧** | 驱动内查表 / 同步查询 | 纯浪费，零收益 |
| C8 | **每帧分配** | `intArrayOf(...)`（`:2637 / :2837 / :2893 / :3149 / :3213 / :3338 / :3424 / :3564 / :3979 / :4793 / :4880`，每帧 6–8 个小数组）；水面每次刷新 `ByteBuffer.allocateDirect(13.4 KB)`（`:2507`）；`wallMatrix` 每墙 `Arrays.fill`（`:3347-3356`） | 每帧几十 µs + GC 垃圾 | 纯浪费 |
| C9 | **GL 线程上的日志** | 跨格一行 `terrain rebuilt in …`（`maybeRebuildMesh` 末尾，~250 字符）；**低帧率时每帧一条 `hitch …`**（`logFrameStats` `:1746`，`isHitch = frameMs > 20`）；`stats` 每 120 帧 | 低帧率下等于**每帧一次 logcat 写 + 大字符串拼接** | 自锁放大器 |
| C10 | **每 1 秒 `Settings.Global.getInt`** | `abOnFrame` `:1800-1810` | 1 s 一次 binder（在 GL 线程上） | 偶发小卡 |
| C11 | 每次进 `maybeRebuildMesh` 的集合运算 | `collectVegetationKeys`（`LinkedHashSet` + `bandKeys`）、`keep` / `nearWindow` / `hole` 的 `HashSet`、两处 `retainAll` | 每次跨格 ~5 个集合 × 数百元素 | 每跨格 1 次 |
| C12 | 道路链维护 | `chain.maintain()`（`HighwayRoadChain.kt:565`） | 每帧最多 `MAINTAIN_EXTENDS` 个节点 + 4 个离散化 | 未量化（待 M0 的 PHASE_TICK 读数） |

### 3.4 ⭐「建格追不上」自锁环路（本文档最关键的判断）

```mermaid
flowchart TD
  A["GPU 帧时上升（墙/模型/水面/牌面/反光片）"] --> B["帧率 12 → 8 fps"]
  B --> C["跨一格（10 m）的间隔帧数 6 → 5 帧"]
  C --> D["每跨格要 11 个近景格：预取 2 格/帧 → < 11 / 5 帧 ⇒ 追不上"]
  D --> E["nearPending = true → 进补欠路径：4 格/帧 × 23 ms = 92 ms/帧"]
  E --> F["同一时刻植被 keys 也变了 → 序列化吃满 80 ms 预算"]
  F --> G["帧时 110~200 ms → 5~9 fps"]
  G --> C
```

**算一遍**（标称 20 m/s：`AUTOPILOT_SPEED_MPS=20`，实际乘 `(0.6 + 0.7·energy)` ⇒ 12–26 m/s；`dtSec` 上限 0.1 s 见 `:1424-1428`）：

| 实际帧率 | 每帧前进（20 m/s 标称） | 跨一格要几帧 | 每帧需要的近景格 | 预取供给（2 格/帧） | 结论 |
|---|---|---|---|---|---|
| 30 fps | 0.67 m | 15 帧 | 0.73 格 | 2 格 | 富余（但 0.73×23 = **17 ms/帧**——即使 30 fps 也单线程吃不下，见下） |
| 12 fps | 1.67 m | 6 帧 | 1.83 格 | 2 格 | 刚好跟上 → 12 fps 稳态（历史实测） |
| 8 fps | 2.0 m（dt 钳 0.1 s） | 5 帧 | 2.20 格 | 2 格 | **追不上**（每帧欠 0.2 格）→ 补欠 4 格/帧 = 92 ms |
| 6 fps | 2.0 m（同上） | 5 帧 | 2.20 格 | 2 格 | 追不上 → 92 ms + 植被 80 ms |

> ⚠️ **`dtSec` 的 0.1 s 上限必须算进模型**（`:1427` `coerceIn(0.0, 0.1)`）：帧率掉到 10 fps 以下时每帧虚拟推进被**钳在 2 m**（20 m/s × 0.1 s），跨一格**固定 5 帧**，而不是「帧率越低跨格越快」。这反而让低帧率下的缺口固定在 0.2 格/帧；但一旦进入 `nearPending`，补欠预算是 **4 格/帧 × 23 ms = 92 ms**（`:5872` `NEAR_BUILD_PER_FRAME`），把帧时又往下压 ⇒ 环路照样闭死。
> 另：`prefetchNearCell` 只在 `!nearPending` 时跑（`:1504`），所以「补欠」与「预取」确实互斥。

> ⭐ **更硬的一条**：**即使把 GPU 打到 0，单线程建格也撑不住 30 fps** ——
> 30 fps 时每帧仍需 0.73 格 × 23 ms = **17 ms/帧**的 CPU（只算近景，还没算走廊/植被），超过 33.3 ms 预算的一半。
> ⇒ **并行建格（或降 `res`）不是可选优化，是达 30 fps 的必要条件**。

### 3.5 自适应回退为什么现在救不了场

| 问题 | 证据 | 后果 |
|---|---|---|
| 窗口 120 帧才下第一结论 | `HighwayAdaptiveQuality.kt:37,123-125` | 6 fps 下 **20 秒**后才可能降第一档（还要再满足 `downHoldMs 2000`） |
| 每次改 `renderScale` → **重建全部 GL 资源** | `applyRenderScale` → `post { applySurfaceSize() }` → `holder.setFixedSize` → `onSurfaceChanged`（`HighwayGLSurfaceView.kt`）→ `if (changed && terrainProgram != 0) rebuildGlResources()`（`HighwayGlScene.kt:1155-1168`）；`rebuildGlResources` `:1170-1260` 里 `buildPrograms()` + 全部 VBO/贴图重建 | 降一档 = 重编 12 个 program（早期实测 ~600 ms，墙等处又测到 PBR 变体 ~5 s/个）+ 全量 slot 重传（~100 ms）⇒ **每次降档一次大停顿** |
| 上限只有 2 档、最低 0.25 | `HighwayAdaptiveQuality.kt:47,63` | 若 GPU 填充不是瓶颈（例如瓶颈在 CPU/顶点/driver），**降到 0.25 也不涨帧** |
| 若把 `res` 降档和 `renderScale` 放在同一条阶梯 | `HighwayQualityTier.kt:132-141`，`res` 只在 LOW 生效 | 自适应只会改 `renderScale`，**永远改不到真正贵的那个旋钮**（`res` = 建格与顶点数） |

---

## 四、第一步 M0：上电视把账分出来（不改业务代码）

> 原则：**先量后改**。这一步只用现成开关（`Settings.Global`，不用重编），一小时能跑完；
> 判读结果决定 §5 里哪些项先做。⚠️ 电视操作按仓库边界：**只有所有者能开电视 / 点遥控**，本文只给命令。

### 4.1 抓哪几行日志

```bash
ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
"$ADB" -s 192.168.0.113:5555 logcat -c
# …在电视上让「旷野公路」跑 20 秒…
"$ADB" -s 192.168.0.113:5555 logcat -d -s Highway > logs_temp/e52_perf_m0.txt
grep -E "surface buffer|stats |scene stats|frame stats|hitch|terrain rebuilt|E52: 植被|e52ab|E52 adaptive|水" logs_temp/e52_perf_m0.txt
```

要读的字段（都已有，**不用改代码**）：

| 日志行 | 字段 | 读法 |
|---|---|---|
| `surface buffer 672x378 (view 1920x1080, scale=0.35)` | 缓冲区尺寸 | 确认像素数（决定 GPU 侧账） |
| `stats {"frames":…,"fps":…,"frameMsAvg":…,"frameMsP95":…}` | 帧时 | 当前基线（View 侧 `publishStats`，`:706-723`） |
| `scene stats {"drawCalls":…,"cpuMs":…,…}` | S1 的 7 个键 | **§12.1 S1 新增的行**（现在还没有；批 0 落地后才有） |
| `frame stats: n=240 avg=… max=… maxPhasesMs=a/b/c/d/e/f hitches=…` | 6 个阶段 CPU 峰值（tick/mesh/sky/terrain/road/veg） | `mesh` 大 ⇒ C1–C4；六项都小 ⇒ GPU |
| `terrain rebuilt in N ms [nearBuild=… corridor=… farBuild=… veg=…], newlyBuilt near=… far=…` | 跨格 | `newlyBuilt near=0` 才对；非 0 ⇒ 追不上（环路） |
| `hitch frameMs=… phasesMs=… cells=… vegTree=… grass=…` | 卡顿帧 | `grass` 数量、`cells` 槽数 |
| `E52: 植被 树=… 草=… 灌木=…` | 实例数 | 草的实例数 |
| `E52 adaptive: renderScale -> …` | 降档 | 有没有触发、何时 |

### 4.2 用现成开关做 AB（每次只改一个变量，退出并重进效果才生效）

| 开关（`adb shell settings put global …`） | 作用 | 怎么用 | 判读 |
|---|---|---|---|
| `nasmusic_hw_mask 0` | **一个 draw 都不发**（只 `glClear` + swap；**CPU 建格 / 植被 pack 照跑**） | 地板 | 帧时 = 呈现地板 + CPU。先看 `frame stats` 的 `mesh` 相位：它已占大头 ⇒ 这个「地板」量到的是 CPU 账，不是呈现地板 |
| `nasmusic_hw_mask 1` | 只天空 | − floor | 天空成本 |
| `nasmusic_hw_mask 7` | 关 **植被 + 路边模型/牌面**（`drawModels` 也挂在 `LAYER_VEG` 位，`:1548`） | 全开 vs 7 | **植被 + 模型 = 全开 − 7**（含 discard/overdraw/VTF） |
| `nasmusic_hw_mask 13` | 关 **地形 3 层 + 水面 + 墙/桥墙 + 桥影**（都挂在 `LAYER_TERRAIN` 位，`:1542/1552/1568/1571`） | 全开 vs 13 | **地形 + 水 + 墙 = 全开 − 13** |
| `nasmusic_hw_mask 11` | 关 **路面 + 反光片**（都挂在 `LAYER_ROAD` 位，`:1544/1555`） | — | 路面 + 反光片成本 |
| `nasmusic_e52_feat 0 / 1 / 2 / 4 / 8 / 15` | 逐关/逐开：墙(1) 反光片(2) 桥影(4) 牌面(8) | 15 → 0 看差 | **新加四层的账**（全开 − 全关；只关 `drawWalls`/`drawCatsEyes`/`drawBridgeShadow`/`drawSignFace` 这 4 个 draw，**不动**模型本体） |
| `nasmusic_hw_scale 40 / 35 / 30 / 25 / 20` | renderScale 覆盖（构造时读一次） | 扫一遍 | **线性度**：frameMs 近似同比降 ⇒ **像素/填充主导**；几乎不变 ⇒ **顶点 / CPU / driver 主导** |
| `nasmusic_tier low` | 强制 LOW（`res 12/6/70` + 贴图 512² + 0.30） | 对比 MEDIUM | **建格与顶点数的账**：帧时大降 ⇒ CPU 建格/顶点主导；几乎不变 ⇒ 像素主导 |
| `nasmusic_e52_ab 1`（+ `nasmusic_e52_ab_period_ms 12000`） | **自驱 AB**：自动轮 15 / 7 / 13 / 11 / 1 / 0 六档，每 12 s 报一行 `e52ab mask=… frameMsAvg=… p50=… p90=… meshAvg=… drawAvg=…` | 一次进效果全跑完 | 免人工进出，**首选**（`HighwayGlScene.kt:1800-1875`） |

> ⚠️ **`hw_mask` 的位不只关同名层**（2026-12-23 按 `HighwayGlScene.kt:1540-1572` 逐行核对）：
> `LAYER_VEG` 同时管 `drawModels` + `drawVegetation`；`LAYER_TERRAIN` 同时管 `drawTerrain` + `drawWalls` + `drawWater` + `drawBridgeShadow`；
> `LAYER_ROAD` 同时管 `drawRoad` + `drawCatsEyes`。⇒ 想单算某一层，**先 `nasmusic_e52_feat 0`**（把墙 / 桥影 / 牌面 / 反光片全关）再扫 mask：
>
> | 组合 | 关掉的 draw | 读法 |
> |---|---|---|
> | `e52_feat 15` vs `e52_feat 0` | 墙 / 反光片 / 桥影 / 牌面 | 新加四层的总账 |
> | `feat 0` + `hw_mask 13` | 地形 3 层 + 水面 | 地形 + 水 |
> | `feat 0` + `hw_mask 11` | 路面 | 路面 |
> | `feat 0` + `hw_mask 7` | 植被 + 路边模型 | 植被 + 模型 |
> | `hw_mask 15` vs `hw_mask 1` | 全部几何 / 只天空 | 天空 |
>
> ⚠️ `hw_mask` / `e52_feat` 都在 `onSurfaceCreated` 读一次（`:1113`、`readLayerMask()`）⇒ **每次改都要退出并重进效果**。

> ⛔ 跑完 **务必清掉** 全部 `nasmusic_*`（`adb shell settings delete global …`），否则下次换景色的行为会怪。
> 建议**先清一遍**再跑（历史踩过：旧开关残留）。
>
> ⛔ 不要用「调 `frameMsP95` 窗口、加 `glFinish`、堆超时」来把慢帧合法化（`e52-progress.md:2237` 的既有约定）。

### 4.3 要补的最小探针（M0 顺手做，**只在诊断开关下生效**）

1. **`gpuMs` 与 `cpuMs`**：`cpuMs = Σ phaseNs`（已有）；`gpuMs = frameMs − cpuMs − swapWait`。
   用 **`glFenceSync` + 下一帧 `glClientWaitSync(0)`** 拿「上一帧提交的 GPU 工作何时跑完」，记进 `frame stats` 行（先例：E59 林溪木屋用 `glFenceSync` 做帧时）。
2. **逐 pass GPU 时间**（`nasmusic_e52_gpupass=1` 才开）：每个 pass 后 `glFinish` + 打点 ⇒ 得到 sky/terrain/road/models/walls/catseyes/veg/water/shadow 各自的 GPU ms。
   ⚠️ `glFinish` 会破坏批处理与 TBDR 的 tile 合并，**绝对值只作相对排序**，**验收一律用不带 `glFinish` 的稳态帧时**。
3. **draw call / 实例计数**进 `statsJson`：`drawCalls`、`modelPlacements`、`signs`、`wallMeshes`、`corridorRows`、`cpuMs`、`gpuMs`、各层顶点数（**字段名以 §12.1 S1 为准**）。给方案里的「合批收益」一个可核的基线。
4. **`cpuMs` 分段已经够用**（`PHASE_TICK / MESH / SKY / TERRAIN / ROAD / VEG`，`:5964-5970`）——**不要动相位序号**（是诊断基线）。

### 4.4 判读决策树

```
frameMs 现在 110–200 ms
├─ mask=0 的 floorMs 高（>40 ms）？ → 呈现/合成器问题（不在本方案 5 个主项里，先记档）
├─ hw_scale 40→25 帧时近乎同比降？ → 像素/填充主导 → 先做 A6/A7/A8 + B 类 + C3（着色器弱档）
├─ tier low 帧时大降 / frame stats 的 mesh 相位大？ → CPU 建格主导 → 先做 D 类（并行建格 / 时间预算 / 槽位化）
├─ e52_feat 0 vs 15 差很大？ → 先 A6 剔除、再 A5 合批（墙 / 反光片 / 桥影 / 牌面）
├─ feat 0 下 mask 7（植被+模型）差很大？ → 植被 overdraw/VTF（B1、C3）+ 模型 draw（A5）
├─ feat 0 下 mask 13（地形+水）差很大？ → 地形 3 层（C1/C3）或水面（A8）
├─ 三条都不明显 → driver 开销（draw call / uniform / 状态切换）→ A1–A5 优先
└─ 同时检查 terrain rebuilt 的 newlyBuilt near 是否常非 0 → 环路已在跑（§3.4）
```

---

## 五、优化清单

> 记号：**收益** = 预期量级（推定）；**判据** = 上电视怎么验它生效了。每项都写「做什么 / 为什么 / 改哪里 / 风险」。
> 「零画面变化」= 逐像素应与现在一致（用 G18 黄金帧或同机位截图对账）。

### A 类 · 像素中性（默认做，无观感风险）

#### A1. 缓存 uniform location（去掉每帧 10 次驱动查表）
* **现状**：`bindTexture()`（`HighwayGlScene.kt:4995-4999`）每次都 `glGetUniformLocation(terrainProgram, name)`；`drawTerrainHills` 每帧绑 10 张图 ⇒ 10 次/帧。
* **改**：`initTerrainProg` 里把 10 个采样器 loc 一次查好存数组（或 `HashMap<String,Int>` 在 program 建完时填）；`bindTexture` 只 `glActiveTexture` + `glBindTexture` + `glUniform1i(cached[k], unit)`。
* **收益**：中（每个 `glGetUniformLocation` 在 PowerVR 上是驱动内的字符串查找；10 次/帧 ≈ 0.3–1 ms，**推定**）。
* **判据**：`frame stats` 的 `terrain` 相位（CPU）下降；或 `gpuMs` 不变而 `cpuMs` 略降。

#### A2. 把 `glIsTexture` 从热路径拿掉（~100 次驱动查询/帧 → 0）
* **现状**：`signFaceTexture`（`:2935`）与 `wallTexture`（`:3239`）在**每次命中缓存**时都调 `glIsTexture` 来防「悬空 id」。它在 2026-11-04 确实修过真机黑块 bug —— 但那是**上下文代次变了**的场景。
* **改**：加一个**上下文代次计数器**（`onSurfaceCreated` / `rebuildGlResources` / `setQualityTier` 时 ++）。缓存条目带代次；**代次一致就直接用，不再问驱动**；代次变了才清缓存（现有的 `invalidateTextureCaches()` 已经在换实例时调用）。
* **收益**：中高（每次 `glIsTexture` 是同步驱动查询；sign+wall 合计 ~100 次/帧，**推定** 1–3 ms）。
* **风险**：低 —— 需要门禁：换实例后（`rebuildGlResources`）第一次取图必须走「重建」分支（回归 2026-11-04 的黑块 bug）。

#### A3. 去掉每帧分配
* `for (loc in intArrayOf(…))` 在 11 处绘制函数里（`:2637, :2837, :2893, :3149, :3213, :3338, :3424, :3564, :3979, :4793, :4880`）⇒ 提成 `companion` 里的 `val` 常量数组（或直接把 6 个 `if (loc >= 0)` 写开）。
* 水面 `updateWaterMesh` 的 `ByteBuffer.allocateDirect(waterStaging.size * 4)`（`:2507`）⇒ 与 `farIndexByteBuffer`（`:4666`）同款：**复用一个直接缓冲**，尺寸不够才长。
* `wallMatrix`（`:3347-3356`）每墙一次 `Arrays.fill` ⇒ 建 `WallMesh` 时把 16 个 float 矩阵**存进 `WallMesh` 一次**（纯平移，世界位置固定）。
* **收益**：小到中（每帧几十 µs + 降低 GC 触发；对 5 fps 的主观卡顿有边际帮助）。
  ⚠️ 这台电视的 Dalvik 堆历史上有过「181 MB 全满 / 每轮 GC 释放 160–190 万对象 / `WaitForGcToComplete blocked 601–806 ms`」（`docs/technical-overview.md` §10.448）⇒ **每帧垃圾要当真**。
* **判据**：`hitch` 行的 `gcCount` 增量下降。

#### A4. 日志与 `Settings` 读取挪出热路径
* `logFrameStats`（`:1746`）：**`isHitch = frameMs > 20.0` 在 6 fps 下每帧都为真** ⇒ 每帧拼 250 字符 + 一次 logcat 写。改：**同一段连续慢帧只打 1 条**（或每 30 帧 1 条），其余只累加计数；`frame stats` 行照旧保留（每 240 帧一条）。
* `terrain rebuilt in …`（`maybeRebuildMesh` 末尾）：跨格就一行，**改成只在新格数 > 0 或每 10 次跨格打一条**（关键字段 `newlyBuilt near=` / `far=` / 各段 ms 保留）。
* `abOnFrame`（`:1800-1810`）每秒 `Settings.Global.getInt`（binder，在 GL 线程）⇒ 改成**每 5 秒**读一次，或把 `Settings` 读放到 `HighwayGlHolder` 的独立线程里去写 volatile。
* **收益**：中（低帧率下等于**每帧**的 IO 与字符串，**推定** 1–3 ms/帧）；**这是「越慢越慢」的正反馈，必须先掐掉**。
* **风险**：诊断口径变化 ⇒ 同步改读日志的脚本与文档。

#### A5. 模型 / 墙面 / 牌面**按材质静态烘焙 + 合批**
* **现状**：`drawModels`（`:2797`）**每实例**：3 次 uniform + `glBindBuffer` + 2 次 attrib + 1 次 `glDrawArrays`；路牌还要多 1 次 program 切换 + ~20 次 uniform（`drawSignFace`）。`drawWalls`（`:3097`）每 `WallMesh` 一次 draw，两趟。合计 **上百次 draw / 数百次 driver 调用 / 帧**——**其中大半实例在相机远平面（1400 m）之外**（模型扫描 20 km、墙 6 km、反光片 3 km），见 A6：**先做 A6 再评估要不要合批**。
* **为什么能合**：`buildModelPlacements` 与 `buildWallMeshes` 都是**建世界时一次算完、运行期不动**的静态数据（`HighwayModelPlacement.kt` 注释"建世界时算一次"），墙更是**纯平移**（`wallMatrix`）。
* **改**：
  1. 建世界时把每个 `Kind` 的实例**烘成世界空间顶点**（CPU 上做 `yaw + 平移` 一次），生成 1 个 VBO ⇒ 1 次 draw；
  2. 墙按 `(color, alpha, sampled, faceFlip, textureAsset)` 分组，**每组 1 个 VBO**，分组内顶点直接烘成世界坐标 ⇒ **每组 1 次 draw**（平移不需要每 draw uniform）；
  3. 牌面：12 个变体各烘 1 份（或做一张图集，1 次 draw）；路牌杆并入模型组。
  4. 烘完可以顺手做**顶点级距离剔除**（见 A6）。
* **收益**：**大**（draw 100+ → ~10；淘汰每实例 uniform 与 program 来回切，**推定** 10–30 ms/帧的 driver 开销）。
* **风险**：中 —— ① 世界坐标浮点精度（|x| 到 20 km 时 float32 有 ~2 mm 误差，对 ~1 m 的道具可能微移位；**判据**：G18 / 同机位截图逐像素 diff，阈值 ≤ 1 级）；② 合批后要**重建**（换景色换种子 ⇒ `buildWorld` 已会重建，沿用 `rebuildWorldForScene` 的调用点）。

#### A6. ⭐ 远平面外剔除（**严格像素中性**，先做这个）
* **现状**：模型扫描 2000 节点（`MODEL_SCAN_NODES`，**20 km**）、墙扫描 600 节点（`WALL_SCAN_NODES`，**6 km**）、反光片 300 节点（3 km）—— **全部每帧提交绘制**；而相机远平面 `HighwayEnvironment.PE = 1400 m` ⇒ 绝大多数几何**本来就被投影裁剪、一个片元都不出**，却照样付 draw 调用 + uniform 上传 + 顶点着色器（地形顶点 4 次 VTF）。
* **改**（两层，都是纯剪枝）：
  1. **距离剔除**：每帧用 `pose.eye`，取建时已有的世界位置（模型 `Placement.x/y/z`、墙 `WallMesh.originX/Y/Z`、反光片 / 桥影同）算距离，`> PE + margin` 直接 `continue`；
  2. **视锥角度剔除**（可选，第二步）：`(p - eye) · forward < -margin` 的跳过（相机背后的），同样视锥外被裁剪 ⇒ 像素不变。
  ⚠️ 走廊（最长 900 m）与远景在远平面内 ⇒ **不能按雾距剔**（`fogFar` 700–1400 m ≠ 远平面；雾内删掉会露天空色）⇒ 走廊这一项**不做**；
* **收益**：**大（可能是最大的单项）**：~100+ 次模型 draw 里大半在 1400 m 外 ⇒ 剔完只剩个位数到几十；顶点阶段同步省掉被裁剪的那部分。
* **风险**：**低**（远平面外的几何本来不产生任何片元，只是白付顶点与驱动开销）。唯一要核的是「烘焙后的位置 == 绘制用的位置」（位置错了会误剔）：门禁用 `HighwayBakeBatchParityGateTest` 的对账口径。
* **判据**：`drawCalls` 计数（新增，§4.3）；**同机位截图 diff 必须为 0**；`gpuMs` / `cpuMs` 降。

#### A7. 地形去掉 1 次「恒等」采样（`uRockMapBump`）
* **现状**：`tRockBump = tex.black()`（`drawTerrainHills`，1×1 黑）⇒ 片元里 `texture2D(uRockMapBump, vWv).r` **恒等于 0**（`TERRAIN_FRAGMENT_SHADER` 里 `rockTex.a = 1.0 - …` / `= …`）。
* **改**：生成器里把这两处换成常量（`1.0` / `0.0`），删掉该采样器；同时那个 `if (roadProx == 0.0) … else …` 的两支 `uRockMap` 采样可以合成**一次**（两份 UV 差在 `vWv` vs `vUv` —— 不行就保留，只删 `uRockMapBump`）。
* **收益**：小（−1 采样/像素 + 1 个恒等纹理单元）；**但零风险**，顺手做。
* ⚠️ **`HighwayGlsl.kt` 是生成物**，改的是私有分支里的生成器 `scripts/e52/e52_gen_glsl_kotlin.mjs`，再重跑生成（⛔ 不要手改生成物）。

#### A8. 水面改成「只传脏行」
* **现状**：`updateWaterMesh` 每次刷新（最多 8 帧：`WATER_DEPTH_ROWS_PER_FRAME = 4`，29 行）都**整块 `glBufferData`** 13.4 KB 并 `allocateDirect`（`:2507-2518`）。
* **改**：复用直接缓冲 + 按行 `glBufferSubData(offset = row × (RES+1) × 16, 4 行)` ⇒ 工作量 1/7，无分配。
* **收益**：小（每 2.5 秒 8 帧的量）；**顺手**。

---

### B 类 · 算得一样、实现不同（要像素差证明）

#### B1. ⭐ 植被顶点着色器的**噪声采样搬到 CPU**（~35 万次顶点纹理采样 → 0）
* **现状**（`HighwayGlsl.kt:4179` 起，草/灌木顶点着色器）：`fade`、`fade0`、`fade1` 三次噪声采样 + `#ifdef GRASS` 里又一次 `heightVal` 噪声采样 —— **每顶点 4 次**；草 11,047 实例 × 8 顶点 ⇒ **~35 万次 VTF/帧**（树约 6 次/顶点，量小）。**源码自己写着**："We're only interested in the INSTANCE position for this, not vertex pos" ⇒ **采样输入只依赖实例位置**。
* **改**：在 `packInstances`（`HighwayGlScene.kt:3803`）里按实例位置**算一次**这 4 个值（CPU 上复刻同一张 `noise` 贴图的 level-0 双线性采样），塞进每实例 float 数据（`VEG_INSTANCE_STRIDE` 18 → 22：`vec4 vInstNoise`）；顶点着色器改成读属性 + 同样的 `min/max/smoothstep` 算式（**算式一字不改**）；顺带把 `vUvOffset` / `vLightGrass` / `vNoise` 这些**只依赖实例**的中间量也一起在 CPU 算好（能省一半顶点 ALU）。
* **收益**：**中高**（顶点阶段大头的 VTF 归零；顶点 ALU 减半）。
* **风险**：中 —— ① 采样等值性：GPU 顶点着色器里 `texture()` 取的是 **level 0**（顶点阶段无导数），CPU 侧必须用 **bilinear@l0** 且与 `GL_LINEAR` 一致；`noise` 贴图尺寸/通道要核对（`HighwayTextures.NOISE`）；② 有人把「实例位置」用来算高度也会被 `wPos.y` 影响（heather 那支用 `wPos.y / 170`），实例属性里把 y 也带进来即可。
* **判据**：同机位截图 diff ≤ 1 级（草的区域）；G18 护栏。

#### B2. 地形顶点着色器的 4 次 VTF 减到 2 次
* **现状**：`TERRAIN_VERTEX_SHADER`（`HighwayGlsl.kt:1851` 起）每顶点：`uFadeRockMap` 3 次（不同 UV 尺度 `vUv` / `vWv` / `vWWv`）+ `uDisplacementMap` 1 次。顶点数 ~15.3 万 ⇒ ~61 万次 VTF/帧。
* **改**（**逐条都要像素对账**）：走廊层（`medRes`，121 顶点/格）与近景层相同着色器 —— 可先试**把 3 次 fade 采样中的 `vWWv`（最低频的那个尺度）挪到本地常量/按格 uniform**（一个 10 m 格里它几乎不变）⇒ −1 VTF/顶点；再评估 `uDisplacementMap` 是否可 CPU 预算进顶点属性（同 B1 思路，但它依赖每顶点 UV ⇒ 不行；只能降频）。
* **收益**：小-中（−30 万 VTF/帧，**推定** 2–6 ms）。
* **风险**：中-高（动地形顶点 ⇒ 几何位移会变 ⇒ 破 G18 的逐像素对账）⇒ **只在 C3 弱档着色器开关下做**（2026-12-23 条件同意；默认关、随时可恢复）。

---

### C 类 · 观感取舍（**已拍板：2026-12-23** —— C1 不做，C2 做，C3/C4/C5 为「其他无效才试且随时可恢复」的条件项）

> ⚠️ 命名去歧：§3 的 CPU 成本表也有编号 `C1–C12`（那是**成本项**）；**本类的 C1–C5 是观感取舍项**，与那张表无关。本章与 §11 里单独出现的 `C1…C5` 均指本类。

#### C1. 电视默认走 LOW 的**几何 / 贴图**旋钮（`res 12 / 6 / 70` + 贴图 512²）
* **✖ 所有者裁决（2026-12-23）：不行**（= 选项 C，不降）。电视默认**保持 MEDIUM**（`res 20 / 10 / 70` + 贴图不限）。
* **连带影响**：
  * 原「23 → ~8 ms/格」的建格收益**不在计划内** ⇒ 建格成本按保真 `23 ms/格` 算 ⇒ **D 类（并行/预算）的权重上升**（附录 B 里「必须并行或降 res」→ 已删「降 res」这一半）。
  * E0 阶梯里包含几何 / 贴图降档的深档 **不再适用**，已按此修订（见 E0 §6 阶梯表）。
  * `nasmusic_res` / `nasmusic_tier` 诊断开关保留（可手动钉，但默认不改）。
* 原文收益估计（仅留档）：near 12 相对 20 省 64% 近景三角（800 → 288/格）；贴图 512² 省采样带宽。

#### C2. 草密度 / 草距离裁减
* **✔ 所有者裁决（2026-12-23）：可以**。
* **做法**：① 先做**距离裁减**（如 50–60 m 外不生成草实例；实例数按距离衰减）；② 不够再上密度 ×0.6。
* **验收**：同机位对比图（近景不变稀）；`E52: 植被` 里的草实例数与 `frame stats` 的 `veg` 相位。
* 现状：草 11,047 实例（`e52-progress.md:909`）；`alphaTest discard` 让 overdraw 实打实。

#### C3. 地形弱档着色器（电视专用 profile）
* **⚠ 所有者裁决（2026-12-23）：影响观感大 —— 其他无效的话可以试试，要随时可恢复。**
* **前置（硬）**：A/B/D + C2 做完仍 < 30 fps，且 §4.3 逐 pass 计时证明地形片元是主项；否则不做。
* **「随时可恢复」的硬要求**（照灯塔 `LighthouseShaderProfile` 做成 **两套 program 预编好、运行时换绑**，`ensureProfile` `LighthouseGlScene.kt:1415` 的路子）：
  * 弱档只改 `#define`（生成器 `scripts/e52/e52_gen_glsl_kotlin.mjs` 加档，`HighwayGlsl.kt` 仍是生成物）；**normal 档 program 一直留着**（不删不重编） ⇒ 关闭开关 = 一次换绑就回到原画质，不重建。
  * 开关默认**关**；`nasmusic_e52_level` 钉档 / 设置开关都能切回 normal；升档探测也会把弱档拉回。
  * 首版只上选项 ①（删 GGX 高光/直接光，留半球光 + Lambert）；②③ 逐条可单独开，没量到收益就不上。
* 原风险评估保留：「没有「减采样 ⇒ 帧时」的真机对照数据」；所有者 2026-12-06「观感优先」裁决仍适用于默认档。

#### C4. `renderScale` 阶梯下探（0.25 → 0.20 / 0.18）
* **⚠ 所有者裁决（2026-12-23）：影响观感大 —— 其他无效的话可以试试，要随时可恢复。**
* **前置**：E2（改 renderScale 不重建 GL 资源）必须先做；否则降档那一刻自己就是几百 ms 的卡顿。
* **「随时可恢复」**：阶梯扩到 0.20 / 0.18（`HighwayAdaptiveQuality.kt:63` DEFAULT_LADDER）；开关默认**关**；`nasmusic_hw_scale` 可随时钉回 0.35→ 立刻恢复；升档探测也会把它拉回（宽裕探测 + 拉黑）。
* 现状：最低 0.25（1080p 上 480×270）。

#### C5. 远景 `farRes` 70 → 35
* **⚠ 所有者裁决（2026-12-23）：影响观感大 —— 其他无效的话可以试试，要随时可恢复。**
* ⚠ **不是改一个常数**（2026-12-23 核）：`rebuildFarIndices` 有 `check(subCells == res)`（`HighwayGlScene.kt:4640`），`farSize/cellSize = 700/10 = 70` ⇒ 直接改成 35 **会立刻抛**；`HighwayFarHole.build` 也按「1 子格 = 1 近景格（10 m）」写死了映射（`HighwayFarHole.kt:108-124`）。
  ⇒ 实施需同时改两处：让洞映射支持「1 个 20 m 子格盖住 2×2 个 10 m 近景格」（粗化一格 ⇒ 洞边界变大，**有露缝风险**，2026-11-02 手机反馈的旧址）。
  ⇒ 工作量单独估（半天–一天 + 真机 diff）；**只在 C3/C4 也无效时才动**。
  * 预期收益（**推定**，待实测）：远景格顶点 `71²=5041` → `36²=1296`（−74%）⇒ 远景建格成本按顶点比例估应从 ~330 ms/格 降到 ~85 ms/格 量级（跨远景格那 3 帧硬卡会大幅缩）。
* 原文：文档说过 `farRes` 关系到「远景拼接的密度」，降了可能出缝（2026-11-02 手机反馈）。**不推荐**，列出来只为完整性。

---

### D 类 · CPU 结构（**断环路**，达 30 fps 的必要条件）

#### D1. ⭐ 地形格**并行建**（后台 worker 线程）
* **为什么**：§3.4 那条不算账 —— 30 fps 时每帧仍需 0.73 格 × 23 ms = **17 ms/帧**（单算近景，不含走廊/植被）。单线程无论怎么排预算都吃不下。
* **怎么做**（不改几何算法，只换执行者）：
  1. **GL 线程**：`maybeRebuildMesh` 只做「该建哪些格」的决策 + **提交任务**（`cx, cz, lod, 需要的只读快照`）+ 取回已经建好的几何 + `uploadSlot`；
  2. **worker（2–3 条，电视 4 核；留 1 核给主线程/音频/系统）**：每条 worker 持有**自己的** `HighwayTerrainMeshBuilder`（内部 `HighwayRoadQuery` 与 `nodes` 快照是可变的）+ **只读**的高度场/树图快照；
  3. **线程安全**：`HighwayHeightMap` 的两层缓存（`cellLookups/cellGenerates`，`HighwayGlScene.kt:4341` 有计数）是可变 `HashMap` ⇒ 方案二选一：
     * **(a) 每 worker 一个 heightmap 实例**（最简单、零竞争；代价：内存 ×3，电视堆要量 —— 既有 181 MB 堆满的记录要当心）；
     * **(b) 高度场改成「按格缓存 + 读路径无锁」**：把 `getXZ` 的缓存从 `HashMap` 改成 `ConcurrentHashMap`（读多写少），或按格粒度 `synchronized`（格内 11×11 次查询，临界区短）。
     **推荐 (b) 先试**（内存敏感），失败退 (a)。
  4. **结果交接**：worker 产出 `HighwayCellGeometry`（纯 float 数组）；GL 线程在 `maybeRebuildMesh` 里**按优先级取用**（距离相机近的先取），并做 `glBufferSubData`（在 GL 线程，必须）。
  5. **降级**：worker 不可用（线程创建失败 / 内存不足）⇒ 回落到现有 inline 路径（**门禁**：两条路径产出的顶点 float 必须逐位相同，见 §9）。
* **收益**：**大**（把 23 ms 的单格成本摊到 3 核上；GL 线程从 ~92 ms 的"建格主责"降到「上传 + 判调度」几 ms）。
* **风险**：中-高 —— ① 线程安全（上面）；② 追尾：`nearSlotKeys` 槽位在几何就绪前必须是「退化」状态（现有 `parked` 上传逻辑已处理）⇒ worker 迟到的格要能放下；③ 内存：`nearCellCache` 121 格 + 预取窗口 ⇒ 要设上限（如 ≤ 200 格，FIFO 淘汰）；④ 错帧对账（G18 用冻结种子，worker 时序不影响顶点值）。

#### D2. 预算改「时间预算」+ 修预取状态机
* **现状**：预取固定 2 格/帧（`:5816`）、补欠固定 4 格/帧（`:5872`）；`if (!nearPending) prefetch` 让「预取」与「补欠」互斥；每帧预算是**格数**不是**时间** ⇒ 无论机器多慢都是「建 4 格」（电视 4 格 = 92 ms）。
* **改**：
  * 所有「建格预算」改成**每帧毫秒预算**（`cpuBudgetMs = 6` 常态；只在 worker 下则预算其实在 worker 上，GL 线程预算只留「上传 + 决策」；
  * 预取与补欠**并行**（预取的可迟到，补欠的要紧）；
  * 跨格那一帧**只上传**，不建新格（现在就有的目标，D1 才真能做到）；
  * `NEAR_PREFETCH_PER_FRAME` 这类常量改成「按到下次跨格的剩余帧数反解」：`需要格数 / max(1, 剩余帧数)`，并设下限 1。
* **收益**：中（把不可预期的 92 ms/帧 变成「有上限的」）。
* **风险**：低-中。

#### D3. 植被实例**槽位化**（跨格不再整块 `glBufferData`）
* **现状**：`uploadVegetation`（`:3673`）把 `packedVegCache` 里所有格的实例**拼接**进一个暂存数组 → `uploadFloatScratch`（`:3840`）：尺寸一变就 `glBufferData` 重新分配（~800 KB 草）⇒ 每跨格 1 次。
* **改**：与地形同款**环形槽位**（每格一组固定槽位，按绝对格坐标映射）；跨格只上传**新格**的实例块（`glBufferSubData`）；空槽用「退化实例」（矩阵全 0 ⇒ 顶点退化，不出片元）。存量整块重传只留「世界重建」时。
* **收益**：中（跨格时省 ~800 KB×N 的分配与上传 + 全量 `arraycopy`）。
* **风险**：中（`glDrawElementsInstanced` 的 `count` 要么是槽位总数（含退化）、要么每槽一次 draw；**电视上 glDrawElementsInstanced 的 count 变大 = 多算退化三角形** ⇒ 需要在「1 次 draw × 全槽（含退化）」与「按格分块 draw」间量一下；退化三角形在顶点阶段仍跑 VTF ⇒ **必须先做 B1**，否则会适得其反）。

#### D4. 植被序列化（pack）预算 80 ms → ≤ 4 ms && 放 worker
* **现状**：`VEG_PACK_BUDGET_MS = 80`（`:5901`）—— **单它就够把帧率钉死**（12.5 fps 上限）；pack 是纯 CPU（放格 + 序列化矩阵），不碰 GL。
* ⚠️ **线程安全已核（2026-12-23）**：`HighwayVegetationPlacer` **是有状态的** —— 持有 6 个顺序 PRNG（`HighwayCsRandom`，`index` 环回，`HighwayVegetation.kt:34-56`）+ `HighwayRoadQuery.hit` 的**复用可变返回对象**（`HighwayRoadQuery.kt:103,114`）⇒ 既**不能多线程共享**，也不能「每 worker 一个 placer」（PRNG 消费次序依赖调用顺序 ⇒ 顶点位置会与串行路径不一致，破 G18 对账）。
  ⇒ 要做 worker，**前置**是先把 `placeCell` 改成**按格确定性**（随机流以格键/种子派生，而不是跨格累计序列），否则 D4 只能维持 GL 线程做、只把等待压到 ≤ 4 ms（预算降了也能救大半）。
* **改**：沿用 D1 的 worker（**做了上面那步确定性化后**才可搬）；GL 线程只做上传。
* **收益**：**大**（冷启动 1479 ms 与跨格的 80 ms/帧 都消失）。
* **风险**：中（`HighwayVegetationPlacer` 有状态：顺序 PRNG + 复用可变返回对象，**只能整条留在单线程**，或先做按格确定性化再做 worker（见 D4）；`nearCell` / `corridorCell` 缓存是 GL 线程拥有的 ⇒ 不能在 worker 里写这些 map ⇒ worker 拿**只读快照**（此时格应该已经建好：先建格 → 再提交该格的植被 pack 任务，用**传进任务的几何对象**而不是再查 cache））。

#### D5. 远景格（330 ms/格）的处置
* **现状**：跨 700 m 一次要 3 格，`FAR_BUILD_PER_FRAME = 1` ⇒ **连续 3 帧各 ~330 ms**（每个 ~35 s 一次）。
* **改**：① 走 D1 的 worker（3 格并行 ⇒ ~330 ms 一次，且不占 GL 线程）；② **提前量**：远景格是静态的，可以按「沿路前方 700–1400 m 的格」**提前几个跨格就建**（现在是跨了才建）；③ `farCellCache` 的 `retainAll`（`:4187`）只留 9 格 + 预取 ⇒ 缓存别丢。
* **收益**：**大**（把每 35 s 一次的三连硬卡抹掉）。
* **风险**：低（远景格算法纯函数，无共享可变状态）。

---

### E 类 · 自适应与降档（答「能不能像灯塔那样」：能，见 E0）

> **先给结论**：**能，而且在 E52 上应该这样做——但它只能当「长尾兜底」，不能当「上 30 fps 的主路」。**
> 灯塔（E57）的同款做法在那台电视上的最终成绩是 **白天 20 fps / 夜间 14 fps**（`technical-overview.md:30061`）——**没到 30**；
> 从 1.4 fps 拉到 20 fps 靠的是「深阶梯 + 多跳」，最后一步靠的是「降像素不够，得减每像素采样」（`:30074`）。
> 而 E52 还多一条**灯塔没有的账**：CPU 自锁环路（§3.4，建格 92 ms/帧、植被 80 ms 预算）。
> `frameMs = max(CPU, GPU)` ⇒ 降像素**碰不到**这条线 ⇒ 在 E52：自适应 = 长尾兜底 + 换环境自动适配；
> **30 fps 仍必须靠 D 类断环路 + A 类消减**。

#### E0. 照灯塔重写 `HighwayAdaptiveQuality`（新主项，取代 E1）

照抄灯塔、逐条落到 E52（灯塔行号：`LighthouseAdaptiveQuality.kt` / `LighthouseQuality.kt`）：

1. **窗口**（`LighthouseAdaptiveQuality.kt:26,46-60,124`）：热身 8 帧；窗口「≥ 50 帧」**或**「≥ 4 帧且累计帧时 ≥ 1.5 s」结算；用**平均**（不是 p95）。
   - 现状（`HighwayAdaptiveQuality.kt:37`）：固定 120 帧 + p95 ⇒ 8 fps 下 15 s、6 fps 下 20 s 才第一次结算；降一档后 `window.clear()` 又要等 15 s ⇒ 5–9 fps 下整场等不到几次。
2. **多跳**（`jumpLevels`，`:55`）：> 4× 阈值（88 ms）跳 2 档，> 12×（264 ms）跳 4 档。现状一次一档。
3. **升档探测 + 拉黑**（`forbidden`，`:79`）：宽裕（< 17.5 ms）连续 8 s 才试升一档；试上去第一个窗口不宽裕 ⇒ 退回并把该档本会话拉黑（防「夜里降下去白天又升回来」的呼吸）。现状：升档阈值 12 ms、整会话最多升 1 次。
4. **换档后 `restartWindow(2–3)`**（`:109`）：把换档那帧的代价（重建 / 编译）剔出统计。现状：降档只 clear window，换档帧仍计入。
5. **⭐ 只喂「干净帧」（E52 独有，灯塔不需要）**：灯塔所有成本都在 GPU；E52 的 `frameMs` 里混着建格 / 植被 pack 尖峰（92 ms 级）⇒ 照抄「喂原始 frameMs」会被环路把档打到最底且回不来。
   **建议**：本帧 `newlyBuilt … = 0`、无 veg pack、`mesh` 相位 < 3 ms 才入窗；窗口内至少 8 个干净帧才结算（用现成 `phaseNs` 记账，不新增埋点）。
6. **阶梯多杠杆**（灯塔 `LighthouseQuality.kt:51-101`：9 档 × 主画布像素预算 / `skyScale` / `reflScale` / 海面 `seaDivisor` 抽稀 / 天空 `skyEvery` 节流 / 档 6 起 `LOW` 着色器档＋两套 program 预编好换绑不重编）：
   - 现状（`HighwayAdaptiveQuality.kt:63`）：**只有 `renderScale` 一根杠杆、4 档** `[0.40, 0.35, 0.30, 0.25]`，且会话最多降 2 档 ⇒ 从 0.35 起步**只能到 0.25**（480×270）。

   E52 可用的杠杆（按代价从便宜到贵；**已按 2026-12-23 裁决修订**）：

   | 杠杆 | 现有落点 | 代价 | 备注 |
   |---|---|---|---|
   | `renderScale`（主画布像素） | `applyRenderScale` → `setFixedSize`（`HighwayGLSurfaceView.kt:190`） | 便宜，**但必须先做 E2**（现状每次改 = `rebuildGlResources` 重编 12 program） | 最直接的一把（下探到 0.20/0.18 属 C4 条件项） |
   | 关 feature 4 个 draw（墙 1 / 反光片 2 / 桥影 4 / 牌面 8） | `featureMask`（`:1553-1572`） | **便宜**（每帧读） | 观感会掉东西 ⇒ 只放深档 |
   | 草 / 树实例裁减 | 要新加（C2，**已批**） | 中 | M4 做；**做成常驻开关（`nasmusic_e52_grass`，默认开），不进阶梯**（见 12.6 C2 卡） |
   | 远景 `farRes` 70 → 35 | 需先改 `check(subCells==res)` + `HighwayFarHole` 映射 | **贵** | C5 条件项，未做前**不进阶梯** |
   | ~~贴图 512² + 几何 `res 12/6/70`~~ | `setQualityTier`（`:2199`） | 贵（白帧重建） | **✖ C1 已裁决不行 ⇒ 不进阶梯** |
   | 弱档地形着色器 | 没有，需两套 program 预编（照灯塔 profile） | **最贵** | C3 条件项，未做前**不进阶梯** |

   **建议阶梯（已按 C1 裁决修订：去掉几何/贴图降档的 3 档）**——数字待 M0 后按实测调，这里只定结构；
   标「条件」的档**仅当对应 C 项已做且开关打开**才启用：

   | 档 | renderScale | feature | 备注 |
   |---|---|---|---|
   | 0 | 0.35（TV 默认） | 15 | — |
   | 1 | 0.30 | 15 | 便宜 |
   | 2 | 0.25 | 15 | 便宜（现阶梯底） |
   | 3 | 0.25 | 3（关桥影+牌面） | 便宜 |
   | 4 | 0.25 | 1（关反光片） | 便宜 |
   | 5 | 0.25 | 0（关墙） | 便宜 |
   | 6（条件 C4） | 0.22 | 0 | 要 E2 + `cond` 位 2 |
   | 7（条件 C4） | 0.20 | 0 | 要 E2 + `cond` 位 2 |
   | 8（条件 C4） | 0.18 | 0 | 观感影响大，到最后才用 |

   ※ 几何 / 贴图降档**不进默认阶梯**（C1 已否）；**草也不进阶梯**（C2 已批 = 常驻开关 `nasmusic_e52_grass`，默认开，与档位正交——2026-12-23 第五轮审阅统一，与 §12.5 E0 卡一致）；
   C3（弱着色器）同样作为与档位正交的一根开关（`cond` 位 1），可叠加在任意档上。

7. **钉档诊断开关**：`nasmusic_e52_level N`（照 `nasmusic_lh_level`，`LighthouseGLSurfaceView.kt:58-66,119`）⇒ 上电视后可逐档测帧时；现有 `nasmusic_tier` / `nasmusic_res` 只能钉几何档，钉不了「整条阶梯」（也不钉 feature）。
8. **落点**：`HighwayAdaptiveQuality` 改为 `Decision` sealed（Down/Up/Steady，照 `:63`）+ 改表驱动 `HighwayAdaptiveQualityGateTest`；场景侧加 `applyAdaptiveDecision`（照 `LighthouseGlScene.kt:228`）；跨档只动便宜杠杆（renderScale/feature/草），无需白帧重建（因 C1 已否，阶梯里没有几何/贴图深档）。

**预期（诚实）**：见本类开头 —— **单靠自适应到不了 30 fps**；它能做到的是「稳态不再出现 5–9 fps」。
**风险**：中（2026-12-23 修订：阶梯已无几何/贴图档（C1 已否）⇒ **不存在** `setQualityTier` 全量重建；剩下的代价是降 `renderScale` 触发 `rebuildGlResources`——那正是 E2 要修掉的；featureMask 位每帧读、零重建。拉黑名单是会话级状态，换歌 **不能** 重置，否则会振荡——灯塔就是这么做）。

#### E2. 改 `renderScale` 不要重建全部 GL 资源（E0 的前置）
* **现状**：`holder.setFixedSize` ⇒ `onSurfaceChanged`（尺寸变了）⇒ `rebuildGlResources()`（重编 12 个 program + 全量重建）。**这是现在降档 = 大停顿的原因**（`:1155-1268`）。
* **要先验的事**：**PowerVR 上 EGL surface 尺寸变化后，EGL context 里的 program / VBO / 贴图是否还活着**。
  * 若活着（GLES 语义上应当，`setFixedSize` 只是「surface 尺寸变了」，context 没丢）⇒ `onSurfaceChanged` 只 `glViewport` + 更新投影比例，**不再 rebuild**。
  * 若死了（真机验证）⇒ 维持现状，但把 `rebuildGlResources` 挪进**白帧过场**（D24 的 `skipScene` 阶段 2 就是干这个的，`HighwayEnvTransition`）。
* **收益**：中（自适应降档不再附带几百 ms~几秒的停顿）；**同时是 C4 落地的必经项**。
* **风险**：中（若判断错，「降档后黑屏/贴图全黑」的旧 bug 会复现 ⇒ 必须有真机验收，不预填通过）。

---

## 六、目标预算表（33.3 ms 怎么花）

| 预算项 | 目标 | 现在（推定） | 靠什么 |
|---|---|---|---|
| GPU 总 | **≤ 18 ms** | ~84 ms（11-01 实测）→ 110–200 | A5 合批、A6 剔除、A7 −采样、B1 −VTF、C2（草）+ 条件项 C3（弱着色器，其他无效时） |
| └ 地形片元 | ≤ 8 ms | 未知（M0 的逐 pass 计时） | → 降 renderScale（E2/E0）/ C3 弱着色器（条件）— **C1 已否** |
| └ 植被（含 VTF + overdraw） | ≤ 4 ms | 未知 | B1（植被 VTF）+ C2（草裁减） |
| └ 模型/墙/牌面（draw+driver） | ≤ 2 ms | 未知（疑大） | A5 合批 + A6 剔除 |
| └ 水 / 天空 / 其他 | ≤ 4 ms | 未知 | A8、A6（远平面外剔除） |
| GL 线程 CPU（常态帧） | **≤ 6 ms** | ~2 ms（`phasesMs` 曾测 0.2–0.6）→ 现可能几十 | A1–A4 + D1/D2（建格搬走） |
| 跨格帧峰值 | ≤ 20 ms | 92–314 ms | D1 + D2 |
| 换尺度/降档 | 无停顿 | 几百 ms~几秒 | E2 |

**实施顺序建议（每一步都可单独上电视验证，步间可回滚）**：

| 里程碑 | 内容 | 预期 | 验收 |
|---|---|---|---|
| **M0** | §4 归因（零业务代码 + §4.3 三个小探针） | — | 拿到 AB 表 + 决策（哪条线主导） |
| **M1** | A1–A4 + A7 + A8（纯消肿） | CPU 与 `discard` 无关开销小幅降；**先掐掉「越慢越慢」** | `cpuMs` / `hitch` 计数下降 |
| **M2** | A6 → A5（剔除 → 按材质合批） | 模型/墙 draw 从 100+ → 个位数~十位数；顶点数大降 | `drawCalls` 计数、`gpuMs` 降；画面 diff = 0 |
| **M3** | D1 + D2 + D3 + D4 + D5（并行建格 / 时间预算 / 槽位化） | **断环路**：跨格 peak 92 ms → ~10–20 ms；冷启动大幅缩短 | `terrain rebuilt` 峰值、`newlyBuilt near=0` |
| **M4** | B1（植被 VTF→CPU）+ C2（草裁减，**已批**） | 植被与近景大降 | FPS ≥ 30 首测 |
| **M5** | （仅当 M4 后仍 <30 fps）C4/C3/C5 条件项 + E0/E2（灯塔式自适应） | 收口 30 fps + 长尾兜底 | §1.2 全部判据 |

---

## 七、里程碑与 DoD（可粘贴的施工粒度）

> **收口版本**：本方案 M0–M5 全部批次随 **v2.40.6（versionCode 246）** 收口（所有者 2026-12-23 指示本轮优化升号）；
> CHANGELOG 的 v2.40.6 段随批次逐条并入，**批次内小修复不另升号**（沿用当前版本覆盖安装）。

> 每条都写「改哪里」；**每条的施工卡（符号/签名/步骤/门禁/验收/估时）见 §12**；`HighwayGlsl.kt` 是生成物 ⇒ 着色器类改动要改私有分支生成器 `scripts/e52/e52_gen_glsl_kotlin.mjs` 后**重跑生成**，并跑既有 GLSL 离线编译门禁。

### M0 · 归因（不改画面）
- [ ] `logs_temp/e52_perf_m0.md`：写入 §4 抓到的日志 + AB 表（`hw_mask` 6 档 + `e52_feat` + `hw_scale` 扫 + `tier low`） —— **未按原样跑**：改走「批 0–6 落码后直接上电视取证」，12-24 电视实测记录见附录 H
- [x] 代码：`statsJson` 加 `drawCalls` / `modelPlacements` / `wallMeshes` / `signs` / `corridorRows` / `cpuMs` / `gpuMs`（字段名/做法见 §12.1 S1）；`frame stats` 行加 `cpuMs` / `gpuMs`（`glFenceSync`）
- [x] 逐 pass GPU 计时（`nasmusic_e52_gpupass=1` 才开；`glFinish` 只在诊断路径）
- [ ] **DoD**：结论写进本文档的「附录 D · M0 实测记录」（附录 D 的 AB 基线表仍空；已观测数字改记在附录 H）

### M1 · 消肿（A1–A4 / A7 / A8）
- [x] `A1` `HighwayGlScene.kt`：`initTerrainProg` 缓存 10 个采样器 loc；`bindTexture` 不再 `glGetUniformLocation`
- [x] `A2` `HighwayGlScene.kt`：`ctxGen` 代次字段 + `signFaceTextures`/`wallTextures` 存代次；热路径不调 `glIsTexture`
- [x] `A3` 常量数组提为 `val`；水面直接缓冲复用；`WallMesh` 存自己的矩阵
- [x] `A4` `logFrameStats` 慢帧节流（连续慢帧每 30 帧 1 条）；`terrain rebuilt` 节流；`Settings` 读取降到 5 s 或挪线程
- [x] `A7` 生成器：删 `uRockMapBump` 采样（常量替换）→ 重跑生成 → 跑 GLSL 编译门禁
- [x] `A8` `updateWaterMesh` 行级 `glBufferSubData`
- [ ] **DoD**：`cpuMs`（常态）≤ 之前；`hitch` 日志不再每帧一条；画面 diff = 0；单测全绿（**单测已绿；手机真机已验：59.6 fps / 121.2 fps；电视复测待做**）

### M2 · 剔除与合批（A6 → A5）
- [x] A6：距离 + 视锥剔除——模型/墙/反光片/桥影按世界位置剔 `> PE + margin` 与相机背后的；**先只做这一项**上电视量（它不改任何顶点数据，风险最低）
- [x] A5：新增 `HighwayModelBatcher`（把 placements 烘成 per-kind 世界空间 VBO，建模世界时做）；`drawModels` 改成按 kind 的 1 次 draw
- [x] A5：新增 `HighwayWallBatcher`（墙按材质分组烘进世界空间 VBO）；牌面按 variant 分组（或图集）
- [ ] **DoD**：`drawCalls` 从 100+ → ≤ 12；同机位截图 / G18 不回退；单测新增（烘焙 == 逐实例变换，逐 float 相等）（**逐 float 相等门禁已落；电视 12-24 实测 `drawCalls=21`（未达 ≤12 目标）、`modelPlacements=104` / `wallMeshes=2` / `signs=41`；手机画面正常，截图 `logs_temp/hw_adapt_final.png`；见附录 H**）

### M3 · 断环路（D1–D5）
- [x] 新建 `HighwayCellBuildWorkers`（2–3 线程；任务=格键+快照；结果=几何）；`HighwayHeightMap` 缓存线程安全（先试 `ConcurrentHashMap`）；worker 的 `HighwayTerrainMeshBuilder` 独立实例
- [x] `maybeRebuildMesh` 拆成「决策 / 提交 / 取用 / 上传」四段；**时间预算**（GL 线程 ≤ 2 ms）
- [ ] 植被实例槽位化（环形槽 + 退化实例）；`VEG_PACK_BUDGET_MS` 80 → 4 且非 GL 线程 —— **槽位化（D3）与 4 ms 预算已落码；「非 GL 线程」（D4 上 worker）未做，pack 仍在 GL 线程（D4 退路）**
- [x] 远景格走 worker + 提前量（前方 700 m 预建）
- [x] 真机根因两轮修复（`481c2a5` / `a6ca5b9` / `168f1a0`）：分组优先队列 + FAR 预取降级 + 稳态零重活 + 远景格坐标写回 + 冷启动宽限（细则见附录 H.4 与 `docs/archive/e52-highway-terrain-drain-fix.md`）
- [ ] **DoD**：`terrain rebuilt` 峰值 ≤ 20 ms；稳态 `newlyBuilt near=0`；worker 建成 == 串行建成（逐 float 相等门禁）；30 min 无 OOM（**逐 float 相等门禁已落；电视 12-24 实测 `terrain rebuilt` 27–102 ms、`hitch` frameMs 59.7–143.7 ms（`mesh` 相位 30–61 ms）⇒ 根因修复 `481c2a5` / `a6ca5b9`；修复后电视复测待做；30 min OOM 未测**）

### M4 · 植被（B1 + C2，C2 已批）
- [x] B1 噪声采样搬 CPU（`VEG_INSTANCE_STRIDE` 18 → 22；`packInstances` 里算 `fade/fade0/fade1/heightVal`）
- [x] C2 草距离裁减（≥ 50–60 m 不生成草实例；不够再上密度 ×0.6）
- [ ] ~~C1 电视默认 LOW 几何~~ — **所有者裁决 2026-12-23：不行**，已删（TV 保持 MEDIUM 20/10/70+贴图不限）
- [ ] **DoD**：同机位 diff（B1 ≤ 1 级）；`fps ≥ 30`（若仍未达，进 M5 条件项——**先测再开**）（**手机真机：草 / 树 / 灌木正常、59.6 fps（`level 0 steady`）；电视复测待做**）

### M5 · 收口（条件项 C4/C3/C5 + E0/E2；每项都默关、可随时恢复）
- [ ] E2 先验「`setFixedSize` 后 GL 对象是否存活」，再决定删 `rebuildGlResources` 还是挪白帧 —— **代码已落码（`5cd3668`：改档只改视口不重建）；手机真机已验（`nasmusic_e52_level 5 / 8` 钉档切 scale 到 0.25 / 0.18 后画面正常）；电视 PowerVR 待确认**
- [x] E0 照灯塔重写 `HighwayAdaptiveQuality`：时间窗（≥4 帧且 ≥1.5 s / ≤50 帧）/ 平均 / 多跳（4×→2 档、12×→4 档）/ 升档探测 + 拉黑 / 换档后 `restartWindow` / **只喂干净帧** / 阶梯（**已去几何/贴图深档**，见 E0 修订表）/ `nasmusic_e52_level` 钉档开关 / 改表驱动 gate test；**手机真机：`E52 adaptive: level 0 steady (meanMs=16.4)`、冷启动宽限期无降档**
- [x] C4（条件）renderScale 阶梯下探 0.20/0.18（E2 已落）+ 开关默关 + `nasmusic_hw_scale` 随时钉回 0.35 —— **已落码（`cond` 位 2，默认关）；手机钉档 `e52_cond 2` + `level 8` 画面正常（62.5 fps）；电视未量收益**
- [ ] C3（条件）地形弱着色器：两套 program 预编、换绑不重编；开关默关，切回 normal 即恢复
- [ ] C5（条件）远景 `farRes` 70→35：**先改 `check(subCells==res)` 与 `HighwayFarHole` 映射**（不是改常数）
- [ ] 上面三项均需：**逐项开启、逐项量帧时（A/B）、逐项留 diff**；任何一项无收益就关回去 —— **C4 已落码（手机钉档已验画面）、电视待量；C3 / C5 未写码**
- [ ] **DoD**：§1.2 全部判据；`E52 adaptive` 稳态不出现；恢复路径实测（开关关 ⇒ 回原画质，无需重建）

---

## 八、改动落点（两处副本 —— 只改一处会白干）

E52 源码在 `feat/e51-private`（本机检出在 worktree `D:/hxzhang/MyGithubSoftware/NasAudio/.wt-e51-merge`），
而本机 `-Plofi.city=true` 的构建**编译的是覆盖层** `app/src/e51-overlay/ovl/...`（gitignored）。

```bash
# ① 改私有分支源码（worktree）
cd D:/hxzhang/MyGithubSoftware/NasAudio/.wt-e51-merge
#   app/src/main/java/com/nasmusic/tv/visualizer/highway/…  （+ scripts/e52/e52_gen_glsl_kotlin.mjs）

# ② 同步到覆盖层（幂等）
cd D:/hxzhang/MyGithubSoftware/NasAudio/NASMusicTV
python scripts/sync_private_overlay.py
python scripts/sync_private_overlay.py --check      # 退出码 0

# ③ 出包（所有者在外层终端自己跑；PowerShell 每个 -P/-D 都要加引号）
#   cd <仓库根>; $env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
./gradlew.bat :app:assembleRelease --no-daemon --console=plain "-Pkotlin.compiler.execution.strategy=in-process" "-Plofi.city=true" "-Dorg.gradle.jvmargs=-Xmx8g -Dfile.encoding=UTF-8"
```

**预计动到的文件（私有分支）**：

| 文件 | 里程碑 | 改什么 |
|---|---|---|
| `visualizer/highway/HighwayGlScene.kt` | M1–M5 | 主战场（A1–A8、D1–D5、E2） |
| `visualizer/highway/HighwayAdaptiveQuality.kt` | M5 | E0（照灯塔重写：时间窗 / 多跳 / 拉黑 / 多杠杆阶梯） |
| `visualizer/highway/HighwayQualityTier.kt` | M5（条件） | C4（阶梯值）/ C5（farRes）/ C3（profile） |
| `visualizer/highway/HighwayDeviceOverrides.kt` | M4 | 设备档 / 新诊断开关 |
| `visualizer/highway/HighwayGLSurfaceView.kt` | M5 | E2（`onSurfaceChanged` 不重建） |
| `visualizer/highway/glsl/HighwayGlsl.kt` | M1/M4 | **生成物**（改生成器后重跑） |
| `scripts/e52/e52_gen_glsl_kotlin.mjs`（私有分支） | M1/M4 | 着色器源 |
| 新增 `visualizer/highway/HighwayCellBuildWorkers.kt` | M3 | D1 |
| 新增 `visualizer/highway/HighwayModelBatcher.kt` / `HighwayWallBatcher.kt` | M2 | A5 |
| `world/HighwayHeightMap.kt` | M3 | 缓存线程安全 |
| `app/src/test/.../highway/*GateTest.kt`（私有分支测试） | 各里程碑 | §9 |

> ⚠️ 新增文件要同步进覆盖层（`sync_private_overlay.py` 会按目录同步，**新增文件名不用手改脚本**，但 `--check` 跑一遍确认）。

---

## 九、回归门禁（每项配可回归测试）

| 新门禁（建议名） | 锁什么 | 负向自检 |
|---|---|---|
| `HighwayPerfHotPathGateTest` | 绘制/热路径函数体里不得出现 `glGetUniformLocation(`（A1）、`glIsTexture(`（A2）、`ByteBuffer.allocateDirect(`（A3/A8）、`intArrayOf(`（A3） | 塞一行进去要红 |
| `HighwayAdaptiveTimingGateTest` | 窗口是时间化的（≥4 帧且 ≥1.5 s / ≤50 帧）、多跳阈值（4×→2、12×→4）、拉黑不退、降档优先于升档、上限仍守（E0 后更新旧 `HighwayAdaptiveQualityGateTest` 断言本体） | 改常数要红 |
| `HighwayBakeBatchParityGateTest` | 烘焙后的世界空间顶点 == `T·R·S` 逐实例变换结果（逐 float 相等，误差 0） | 故意错一位要红 |
| `HighwayCellWorkerParityGateTest` | 同一格：worker 建 == 串行建（逐 float 相等） | — |
| `HighwayVegInstanceNoiseParityGateTest` | CPU 采样值 == 着色器 representative 采样值（给定 3 个已知 UV 的期望值） | — |
| `HighwayPerfBudgetGateTest` | 预算常量上限（`VEG_PACK_BUDGET_MS ≤ 4` 等）；`glFinish` 只允许在诊断开关分支里 | 改大要红 |
| 既有 `HighwayFrameParityGateTest`（G18） | **保真护栏**：任何 A/B 类改动**不得让它回退**（硬断言 = 不回退） | 已有 |
| 既有 `PrivateOverlayDriftGateTest` | 覆盖层与私有分支无漂移 | 已有 |
| `HighwayPerfStatsGateTest`（新） | S1：7 个键 + `frameDrawCalls` + `publishStats` 含 `scene stats ` 行 | 删接线要红 |
| `HighwayPerfProbeGateTest`（新） | S2：`glFinish()` 只在 `gpupassOn` 分支；主路径无 `glFinish` | 主路径加 `glFinish` 要红 |
| `HighwayTextureGenGateTest`（新） | A2：两函数体无 `glIsTexture(`；`invalidateTextureCaches()` 含 `texGeneration++` | 加回 `glIsTexture` 要红 |
| `HighwayDrawCullGateTest`（新） | A6：`cullByFar` 纯函数（PE 内留 / PE 外剔 / 边界按 margin） | margin 改小要红 |
| 既有门禁**补断言** | `HighwayDeviceOverridesGateTest`（S3 四开关）/ `HighwayQualityTierGateTest`（C4 阶梯封顶）/ `HighwayVegetationGateTest`（B1 stride、D3/D4/C2）/ `HighwaySceneWiringGateTest`（E2）/ `HighwayAdaptiveQualityGateTest`（E0 表驱动）/ `HighwayWaterGateTest`（A8） | 断言本体随实现改，不绕过 |

**真机判据**：§1.2 的表；**未在电视上看过就不算通过**（仓库既有口径：真机验证收口，不预填通过）。

---

## 十、风险与回退

| 风险 | 触发 | 处置 |
|---|---|---|
| 并行建格线程安全（heightmap / road 快照被并发读） | D1 | worker 拿**只读快照**；缓存先 `ConcurrentHashMap`；上电视前用 `HighwayCellWorkerParityGateTest` + 30 min soak |
| 合批后世界坐标精度（float32 绝对坐标） | A5 | 逐像素 diff；若坐标绝对值大将每个包围块设局部原点（保留 1 次 uniform）—— 退路已有（`wallMatrix` 就是平移） |
| E2 判断错（setFixedSize 后 GL 对象失效） | E2 | 保留 `rebuildGlResources` 退路；改走「白帧里 rebuild」 |
| C 类观感项 | C1 **已否**；C2 已批；C3/C4/C5 条件同意 | C2 照批做；C3/C4/**C5** 各配独立开关（`HighwayDeviceOverrides` 位掩码，同 `nasmusic_e52_feat` 形制），**默认关、可随时关回恢复**；未量到收益就关 |
| 诊断日志口径变了，旧读法失效 | A4 | 同步改文档（`e52-progress.md` / `technical-overview.md` 新 §10.NNN 段）与读日志命令 |
| 电视堆紧张（历史上 181 MB 堆满记录） | D1 | 每个 worker 的缓存设上限；`Runtime.maxMemory` 时降 worker 数到 1 或回落地 |
| 版本号 | 所有里程碑 | 性能修复属小改：**不升版本号**，并入当前 `CHANGELOG.md` 段；`docs` 与代码两分支同步（parity） |

---

## 十一、需要所有者拍板的事项（不替您定）

> **拍板结果（2026-12-23）已回填**：C1 = 不行、C2 = 可以、C3/C4/C5 = 条件同意（其他无效才试 + 随时可恢复）。

| # | 问题 | 选项 | 我方建议 | **所有者裁决（2026-12-23）** |
|---|---|---|---|---|
| Q1 (=C1) | 电视默认是否走 LOW 的**几何 + 贴图**旋钮（`res 12/6/70` + 贴图 512²）？ | A. 是 B. 只降 `res` C. 不降 | **A** | **✖ 不行（= C，不降）** ⇒ 电视默认保持 MEDIUM 20/10/70 + 贴图不限 |
| Q2 (=C2) | 草可以裁吗？ | A. 距离裁减（≥ 50–60 m 不种） B. 密度 ×0.6 C. 都不 | **A** | **✔ 可以**（先 M4 的距离裁减，不够再上密度） |
| Q3 (=C3) | 要不要「电视弱档地形着色器」？ | A. 做 B. 不做 | 等 M0 逐 pass 计时再定 | **⚠ 条件同意**：影响观感大 → 其他无效才试；**两套 program 换绑，开关默关，随时可恢复** |
| Q4 (=C4) | `renderScale` 阶梯要不要下探到 0.25 以下？ | A. 下探 0.20 B. 保持 0.25 | 先靠 C1/D1 达成 | **⚠ 条件同意**：其他无效才试；E2 必先；`nasmusic_hw_scale` 可随时钉回 0.35 |
| Q6 (=C5) | 远景 `farRes` 70 → 35？ | A. 做（需改 FarHole 映射） B. 不做 | — | **⚠ 条件同意**：其他无效才试；不是改常数，需改 `check(subCells==res)` 与 `HighwayFarHole` 映射 |
| Q5 | 自适应要不要照灯塔做成「多杠杆深阶梯」（E0）？ | A. 做（照灯塔 9 档式） B. 只做时间窗/多跳 C. 维持现状 | **A** | **✔ 已按 A 落码**（批 6 `5cd3668` + 审阅修复 `386e543`；阶梯已按 Q1 去掉几何/贴图深档；**手机真机已验**（`level 0 steady`，59.6 fps，冷启动宽限后无降档）；电视待复测） |

---

---

## 十二、施工细则（可直接开发）

> §7 给**顺序与 DoD**，§12 给**每张卡的施工图纸**：改哪个符号、新增什么签名、常量/开关/测试叫什么、上电视怎么验、怎么回滚、估时。
> 行号按 2026-12-23 核对的基准（`feat/e51-private` @ `685c04e`）；改完会漂 ⇒ **一律按符号名找，不按行号找**。
> 记号：`新增` / `改` / `删`；每张卡结尾的「**验**」= 上电视怎么看出它生效。

### 12.0 开工约定（先看这张表）

| 项 | 约定 |
|---|---|
| 改哪里 | 私有分支 worktree `D:/hxzhang/MyGithubSoftware/NasAudio/.wt-e51-merge` 的 `app/src/main/java/com/nasmusic/tv/visualizer/highway/…`（+ `scripts/e52/…`）；改完 `python scripts/sync_private_overlay.py` 同步覆盖层，`--check` 退出码 0（§8） |
| 定向单测 | `./gradlew.bat :app:testDebugUnitTest --tests "com.nasmusic.tv.visualizer.highway.*" --console=plain --no-daemon "-Pkotlin.compiler.execution.strategy=in-process"` |
| 全量单测 | `./gradlew.bat :app:testDebugUnitTest --rerun-tasks --no-daemon "-Pkotlin.compiler.execution.strategy=in-process"` |
| 出包 | 照 §8 的 `assembleRelease`（所有者外层终端跑；-P/-D 加引号） |
| 不许动 | `PHASE_*` 序号（`:5965-5970`）；G18 黄金帧 / ROI 对账口径；**手改 `HighwayGlsl.kt`**（生成物，改 `scripts/e52/e52_gen_glsl_kotlin.mjs` 再重跑）；`nasmusic_*` 的「进入效果读一次」语义（除非卡里写明每帧读） |
| 新开关 | 一律 `nasmusic_e52_*`，全部登记进 `HighwayDeviceOverrides` + `activeSwitchLabels()`（见 12.1 S3） |
| 常量 | 预算类进 `HighwayGlScene.Companion`，命名 `…_BUDGET_MS` / `…_PER_FRAME` / `…_CLEAN_MS` |
| 日志 | `tag = "Highway"`；**不改既有字段名**，只追加；`frame stats` 是 `:1779` 的行格式 |
| 提交 | Conventional Commits + 中文：`perf(highway): 缓存地形采样器 uniform 位置（A1）` |

**新开关登记表（全部放 `HighwayDeviceOverrides.kt`）**

| 键 | 取值 | 默认 | 读时机 | 用途 / 卡 |
|---|---|---|---|---|
| `nasmusic_e52_gpupass` | 0 / 1 | 0 | 进入效果 | 逐 pass `glFinish` 计时 + fence `gpuMs`（S2；**不进 UI 提示**，同 `hw_mask` 口径） |
| `nasmusic_e52_level` | 整数；-1 / 未设 = 自适应 | -1 | 进入效果 | E0 钉档（照 `nasmusic_lh_level`） |
| `nasmusic_e52_cond` | 位掩码：`1`=弱着色器(C3) `2`=scale 下探(C4) `4`=farRes(C5) | 0 | 进入效果 | C3/C4/C5 **总闸**：默认全关；**关 = 立刻恢复**（升档前要先放开该位） |
| `nasmusic_e52_grass` | 0 / 1 | 1 | 进入效果 | C2 草裁减（已批，默认开；`0` 供 AB 用） |

### 12.1 基建卡（M0；其余卡都依赖它）

#### S1 `statsJson` 扩字段（`drawCalls` / `cpuMs` / 计数）
* **改** `HighwayGlScene.statsJson()`（`:4000` 起，全是 `builder.append`）。
* **新增字段（名字冻结，脚本按此 grep）**：`drawCalls`、`modelPlacements`、`wallMeshes`、`signs`、`corridorRows`、`cpuMs`、`gpuMs`（未开探针 = -1）。
* **做法**：
  1. `private var frameDrawCalls = 0`；`onDrawFrame()` 第一行 `frameDrawCalls = 0`。
  2. 每个 `glDraw*` 前 `frameDrawCalls++`（现在 **18 处 / 12 个 draw 函数**，2026-12-23 逐处复核（脚本比对每行的宿主函数）：`drawWaterInner :2636`、`drawModels :2830`、`drawSignFace :2892`、`drawWalls :3144/:3208`、`drawBridgeShadow :3331`、`drawCatsEyes :3423`、`drawRoad :3562`、`drawVegInstances :3972`、`drawTerrainHills :4772/:4781/:4790`、`drawTerrainPlanet :4859/:4867/:4876`、`drawSky :5082/:5085`、`drawWhiteQuad :5148`）。
  3. `cpuMs` = `Σ phaseNs / 1e6`（上一帧）；`gpuMs` = S2 的探针值。
  4. `signs = modelPlacements.count { it.kind == HighwayModelPlacement.Kind.SIGN }`；`wallMeshes = wallMeshes.size`；`corridorRows = corridorSlotsReady`；`modelPlacements = modelPlacements.size`。
  5. ⭐ **出口**（2026-12-23 审阅补）：`HighwayGlScene.statsJson()` 现在**没有任何调用方**（`sceneStatsJson()` 定义于 View `:355` 但全仓 0 调用；logcat 的 `stats {…}` 行是 View 侧 `publishStats()` 自己拼的，`:706-723`（函数声明 :706，`Log.i(… "stats " + json)` 在 :723），只有 frames/fps/frameMsAvg/frameMsP95/viewport）⇒ 必须在 `publishStats()` 里**追加一行** `Log.i(HighwayGlCaps.TAG, "scene stats " + scene.statsJson())`（`HighwayGlRenderer` 是 `inner class`，`:392`，可直取外层 `scene`）；既有 `stats {…}` 行一个字不动（不改既有字段，只追加）。批 0 落地前 `scene stats` 行不存在。
* **门禁**（新）`HighwayPerfStatsGateTest`：① `statsJson()` 文本含这 7 个键；② 源码里 `onDrawFrame` 有 `frameDrawCalls = 0`；③ `publishStats()` 体内含 `"scene stats "`（没这行 = 7 个键到不了 logcat，红）；④ 扫 `HighwayGlScene.kt`：每个 `glDraw…` 语句前 3 行必出现 `frameDrawCalls++`；④ `PHASE_COUNT` 仍为 6。
* **验**：`logcat -d -s Highway | grep "scene stats "` 看到 7 个键（`grep "stats "` 只会命中 View 的帧时行）；把数值记进附录 D 表（基线）。
* **估时** 0.5 h。

#### S2 `gpuMs`（fence）+ 逐 pass GPU 计时（`nasmusic_e52_gpupass=1`）
* **新增字段**：`private var gpupassOn = false`；`private val passGpuNs = LongArray(9)`（sky/terrain/road/models/walls/catseyes/veg/water/shadow）；`private var fenceSync = 0L`；`private var fenceAtNs = 0L`；`private var gpuMs = -1.0`。
* **fence 做法**：`onDrawFrame` 末尾（正常路径）若 `gpupassOn`：`fenceSync = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0)`；下一帧开头 `val r = GLES30.glClientWaitSync(fenceSync, 0, 0)`，`r == GL_ALREADY_SIGNALED || r == GL_CONDITION_SATISFIED` ⇒ `gpuMs = (now - fenceAtNs)/1e6`，随后 `glDeleteSync`。
* **逐 pass**：新增 `private inline fun gpuPass(i: Int, block: () -> Unit)`：`if (gpupassOn) { block(); GLES20.glFinish(); passGpuNs[i] = System.nanoTime() - t0 } else block()`；只在 `onDrawFrame` 的每个 `draw*` 外面包一层（**不改 `draw*` 本体**）。
* **铁律**：`glFinish` 的数值**只作相对排序**；验收一律用**不带** `glFinish` 的 `frameMs`。
* **门禁**（新）`HighwayPerfProbeGateTest`：源码里 `glFinish()` 只出现在 `gpuPass` 的 `if (gpupassOn)` 分支内（扫文本）；`onDrawFrame` 主路径（去掉 `gpuPass` 包裹后）不含 `glFinish`。
* **估时** 1 h。

#### S3 `HighwayDeviceOverrides` 新开关（照 `featureMask()` 的形制）
* **新增常量**：`GPUPASS_SETTING = "nasmusic_e52_gpupass"`、`LEVEL_SETTING = "nasmusic_e52_level"`、`COND_SETTING = "nasmusic_e52_cond"`、`GRASS_SETTING = "nasmusic_e52_grass"`。
* **新增函数**（都不抛，解析失败 ⇒ 回默认 + `Log.w`）：
  ```kotlin
  fun gpupass(context: Context): Boolean        // readGlobal == "1"
  fun pinnedLevel(context: Context): Int        // 未设/非法/负 ⇒ -1
  fun condMask(context: Context): Int           // and 0b111；未设 ⇒ 0
  fun grassCut(context: Context): Boolean       // 未设 ⇒ true；"0" ⇒ false
  ```
* `activeSwitchLabels()` 追加 `"level"` / `"cond"` / `"grass"`（`gpupass` **不进** UI 提示，同 `hw_mask` 口径）。
* **门禁** `HighwayDeviceOverridesGateTest` 补 4 例：未设默认 / 非法回默认 / 越界夹紧 / labels 含新键。
* **估时** 0.5 h。

### 12.2 A 类施工卡（像素中性，M1/M2）

#### A1 采样器 uniform 位置缓存（10 次 `glGetUniformLocation`/帧 → 0）
* **符号**：`bindTexture(unit, tex, name)` `:4995`（体内 `glGetUniformLocation(terrainProgram, name)`）；调用点 `drawTerrainHills` `:4756-4765` 共 10 个；`TerrainProg.samplerLoc: HashMap<String,Int>` 已存在（`:732`；目前只在 planet 分支填，`:5347-5351`）。
* **新增**：`private val HILLS_SAMPLERS = arrayOf("uGrassMap","uSandMap","uRockMap","uRockMapBump","uGravelMap","uForestMap","uHeatherMap","uFadeRockMap","uFadeFiner","uDisplacementMap")`（与 `:4756-4765` 逐字一致）；`private var curTerrainSamplerLoc: HashMap<String, Int>? = null`。
* **改**：
  1. `initTerrainProg()`（`:5330` 起）把 `if (planet) { … }` 改成「planet → `ALL_SAMPLERS` 14 个；hills → `HILLS_SAMPLERS` 10 个」，统一填进 `p.samplerLoc`（`loc<0` 不入表，同现状）。
  2. `applyTerrainProg(p)` 末尾加 `curTerrainSamplerLoc = p.samplerLoc`。
  3. `bindTexture` 体改成 `glActiveTexture + glBindTexture + curTerrainSamplerLoc?.get(name)?.let { if (it >= 0) glUniform1i(it, unit) }`。
  ⛔ **10 个调用点一个字不改**。
* **门禁**：`HighwayPerfHotPathGateTest` —— 按 `fun bindTexture` 到下一 `}` 的源码窗口里不得有 `glGetUniformLocation`；`HILLS_SAMPLERS` 每个名字在 `HighwayGlsl.TERRAIN_FRAGMENT_SHADER` 文本里出现 ≥ 1 次（防拼错）。
* **回滚**：单 commit（无状态）；**估时** 0.5 h。

#### A2 `glIsTexture` 热路径 → 代次守卫（~100 次驱动查询/帧 → 0）
* **符号**：`signFaceTexture(variant)` `:2927`（体内 `glIsTexture` 在 `:2935`）、`wallTexture(asset)` `:3231`（体内 `glIsTexture` 在 `:3239`）；`signFaceTextures: HashMap<Int,Int>` `:463`、`wallTextures: HashMap<String,Int>` `:398`；清空点 `invalidateTextureCaches()` `:2921`（由 `:1109 / :1175 / :2211` 三处调用）。
* **改**：
  1. 新增 `private var texGeneration = 0`；`invalidateTextureCaches()` 里 `texGeneration++`（在清 map 之前）。
  2. 新增 `private val signFaceTexGen = HashMap<Int,Int>()`、`wallTexGen = HashMap<String,Int>()`。
  3. 查询改：`val c = signFaceTextures[variant]; if (c != null && c != 0 && signFaceTexGen[variant] == texGeneration) return c`；不匹配 ⇒ 走原「重建」分支（`remove` + load）。写入时同时写 gen。`wallTexture` 同法。
  4. 删掉两处**函数体内**的 `GLES20.glIsTexture(cached)`。
* **为什么等价**：`glIsTexture` 的用途是防「句柄被别处删了」；本场景所有换贴图 / 重建都经过 `invalidateTextureCaches()`（定义 `:2921`，调用点 **3 处** = `:1109` / `:1175` / `:2211`，2026-12-23 逐行核）⇒ 代次即失效信号。
* **门禁**（新）`HighwayTextureGenGateTest`：① 两函数体不含 `glIsTexture(`；② `invalidateTextureCaches()` 体含 `texGeneration++`；③ 源码里每处 `textures = HighwayTextures(` 之后 10 行内必有 `invalidateTextureCaches()`（防新加一处忘清）。
* **真机手验**（回归 2026-11-04 黑块）：进效果 → 切一次画质档 / 转屏重建 → 牌面、墙贴图不得变黑。
* **估时** 1 h。

#### A3 去每帧分配（3 小项）
* **`intArrayOf(…)` 11 处**（`:2637, :2837, :2893, :3149, :3213, :3338, :3424, :3564, :3979, :4793, :4880`）→ 每个 draw 函数配一个 `private val` 属性数组（如 `private val attrModel = intArrayOf(mAPos, mANormal)`），循环改遍历它。
* **水面直接缓冲** `:2507` 的 `ByteBuffer.allocateDirect(waterStaging.size * 4)` → 复用字段 `private var waterFloatBuf: FloatBuffer?`（容量不够才重分配；照 `farIndexByteBuffer` 的写法）。
* **墙矩阵** `wallMatrix(w)`（声明 `:3347`，体内 `Arrays.fill` 在 `:3349`）每墙一次 `Arrays.fill` → 改为 `WallMesh.Mesh` 建时把 16 float 世界矩阵存进 `Mesh`（在 `buildWallMeshes()` 里填），`wallMatrix(w)` 直接返回它。
* **门禁**：`HighwayPerfHotPathGateTest` 追加 —— ⛔ **不按行号区间扫**（行号会漂，区间口径不可实现）；改成**按函数名逐个提取函数体**：对上面 11 处所在的宿主函数（`drawWaterInner` / `drawModels` / `drawSignFace` / `drawWalls` / `drawBridgeShadow` / `drawCatsEyes` / `drawRoad` / `drawVegInstances` / `drawTerrainHills` / `drawTerrainPlanet` / `drawSky`）逐个断言体内无 `intArrayOf(`、`allocateDirect(`；并含负向自检（往任一函数体塞一个 `intArrayOf(` 要红）。
  ⚠️ 这里是 **11 个**函数，比 S1 的「18 处 draw / 12 个函数」少一个 `drawWhiteQuad`（`:5148` 体内没有 `intArrayOf`）⇒ 两个数字口径不同，不是矛盾。
  ⚠️ 源码里 `intArrayOf` 共 **28 处**，只有上述 11 处在每帧热路径；其余在释放 / 建格 / 上传路径（如 `uploadStaticBuffer :2703-2704` 被 `buildModelMeshes :2689` / `buildCatsEyes :3387` 调用，属**建世界一次性**）⇒ **不在本卡范围，⛔ 别照「全文件清零」去改**（改了反而会把一次性上传路径搅乱）。
* **验**：`hitch` 行的 `gcCount` 增量下降。
* **估时** 1 h。

#### A4 日志 / `Settings` 读移出热路径
* **`logFrameStats` `:1746`**：`isHitch = frameMs > HITCH_FRAME_MS`（20.0，`:6001`）在 6 fps 下**每帧为真** ⇒ 每帧拼 250 字 + 一次 logcat。
  **改**：新增 `private var hitchLogSkip = 0`；`isHitch && hitchLogSkip == 0` 才 `Log.w`，然后 `hitchLogSkip = 29`；每帧 `if (isHitch && hitchLogSkip > 0) hitchLogSkip--`。累计 `hitchCount` 照常加（统计语义不变）。
* **`terrain rebuilt in …` `:4316`**：改成只在 `newlyBuiltNow > 0` 或每 10 次跨格打一条（新增 `private var rebuiltLogTally = 0`）。
* **`abOnFrame`**：`abNextReadNs = now + 1_000_000_000L` → `5_000_000_000L`（`Settings.Global.getInt` 从 1 s 一次变 5 s 一次；仍 `runCatching`）。
* **门禁**：`HighwayPerfHotPathGateTest` 追加「源码含 `hitchLogSkip`」；旧的读日志脚本 `scripts/e52/*.mjs` 对 `hitch` 行的统计要兼容「采样口径」（hitch 日志从每帧一条变每 30 帧一条，`count` 字段本身仍是全量累计，口径不受影响）。
* **估时** 0.5 h。

#### A5 模型 / 墙 / 牌面：静态烘焙 + 按材质合批
* **符号**：`drawModels(view, viewProj)` `:2797`（循环里每实例 `glUniformMatrix4fv(mModel,…)` + `glBindBuffer` + 2 attrib + `glDrawArrays`；`SIGN` 再调 `drawSignFace` `:2850`）；`drawWalls` `:3097`；`modelPlacements: List<HighwayModelPlacement.Placement>` `:326`；`wallMeshes: ArrayList<WallMesh.Mesh>` `:388`。
* **新增文件** `visualizer/highway/HighwayModelBatcher.kt` / `HighwayWallBatcher.kt`（**纯计算，不碰 GL**；**门禁可测**）：
  ```kotlin
  class ModelBatch(val kind: HighwayModelPlacement.Kind, val positions: FloatArray, val normals: FloatArray)
  class WallBatch(val kind: WallMesh.Kind, val asset: String?, /* … */ val positions: FloatArray)
  ```
  * 每个 `Placement` 的 `modelMatrix(p)`（T·R·S）**一次性**把 `mesh` 的 `positions/normals` 变换到世界空间（CPU 上做，逐 float 与原矩阵乘法一致）。
  * 墙：分组键 =（`kind` + 该组用的贴图 asset/颜色 + 透明度/sampled）；组内顶点加平移 `originX/Y/Z` 烘成世界坐标（`Mesh.positions` 本来就是局部坐标）。
  * 牌面：12 个变体按 `variant` 分 12 组（每 variant 1 个 VBO、1 次 draw）——或做一张图集（1 次 draw）；首版先 12 次。
* **改**：`drawModels` →「遍历 batch → 1 次 `glDrawArrays`」；`drawWalls` 同法；`drawSignFace` 按 variant 组画。
* **精度**：float32 世界坐标（|x| 20 km ⇒ ~2 mm 误差）—— 判据：G18/同机位截图逐像素 diff ≤ 1 级；不行就每组设局部原点 + 1 个 `uOrigin` uniform（退路：`mModel` 矩阵就是平移）。
* **门禁**：`HighwayBakeBatchParityGateTest` —— 批量烘焙顶点 == 原「T·R·S 逐实例变换」结果，逐 float 误差 0。
* **验**：`stats` 的 `drawCalls` 显著降（models/walls 的 100+ → 个位数~十位数）；同机位 diff。
* **估时** 4–6 h（含门禁）。

#### A6 远平面外剔除（严格像素中性；**先做**）
* **符号**：`MODEL_SCAN_NODES=2000` `:5709`、`WALL_SCAN_NODES=600` `:5720`、`CATS_EYES_SCAN_NODES=300` `:5749`；`pose.eye` / `pose.forward`；`HighwayEnvironment.PE=1400`（`HighwayCamera.kt:50`，运行时投影 `far = PE`，`:1475`）。
* **改**：
  1. `drawModels`：对每个 `Placement` 算 `d² = (x−eye.x)² + (z−eye.z)²`；`d² > (PE + margin)²` 直接 `continue`（margin 取 `max(该 kind 网格半径估计, 4.0)`，宁大勿小）。
  2. `drawWalls`：同法按 `Mesh.originX/Z`（墙段长 ~10 m ⇒ margin 取 12）；`drawCatsEyes`、`drawBridgeShadow` 同法按各自世界位置。
  3. **不做**走廊 / 远景 / 近景的按距剔除（雾距 700–1400 m ≠ 远平面；`fogFar` 内删会露清屏色）。
* **门禁**：`HighwayDrawCullGateTest` —— 把筛选写成纯函数 `fun cullByFar(placements, eye): List<…>`（可测）：3 个 `Placement`（PE 内 / PE 外 / PE+margin 边界）⇒ 只有 PE 内的进 draw 列表。
* **验**：同机位截图 **diff 必须 0**；`drawCalls` 降。
* **估时** 1.5 h。

#### A7 地形去掉 1 次恒等采样（`uRockMapBump`）
* **符号**：`drawTerrainHills` 里 `val tRockBump = tex.black()`（`:4750`）⇒ 绑 3 号槽；片元里 `texture2D(uRockMapBump, vWv).r` 恒 0。
* **改**（改**生成器** `scripts/e52/e52_gen_glsl_kotlin.mjs`，再重跑生成 `HighwayGlsl.kt`）：把该采样的使用处换成常量（`rockTex.a = 1.0` 等）；删 `uniform sampler2D uRockMapBump` 声明与名单里对应的名字（A1 之后 ⇒ 从 `HILLS_SAMPLERS` 删）；`drawTerrainHills` 删该绑定 + `tex.black()` 调用。
* **门禁**：既有 `HighwayGlslParityTest` / 离线 GLSL 编译门禁 + 同机位 diff = 0（恒等替换应逐像素 0 差）。
* **估时** 0.5–1 h。

#### A8 水面只传脏行 + 复用缓冲
* **符号**：`updateWaterMesh`（`WATER_DEPTH_ROWS_PER_FRAME = 4`）、`waterStaging`、`waterVertexBuffer`、`:2507` 的 `allocateDirect`。
* **改**：新增 `private var waterFloatBuf: FloatBuffer? = null`；`buf = waterFloatBuf ?: ByteBuffer.allocateDirect(waterStaging.size*4)…`（存起来复用）；上传改成逐行 `glBufferSubData(GL_ARRAY_BUFFER, rowOffsetBytes, rowCount*rowBytes, bufSlice)`（`rowBytes = (RES+1)*16`，按 `waterStaging` 布局核）；整块 `glBufferData` 只在首帧/尺寸变时。
* **门禁**：`HighwayWaterGateTest` 补；`HighwayPerfHotPathGateTest` 的 `allocateDirect(` 扫描覆盖 `updateWaterMesh`。
* **估时** 0.5 h。

### 12.3 B 类施工卡

#### B1 植被顶点噪采吸到 CPU（草/灌木 4 次 VTF/顶点 → 0）
* **符号**：`packInstances(instances, geoScale): FloatArray` `:3803`（写 18 float/实例：mat16+variant+shadow）；`VEG_INSTANCE_STRIDE = 18`；顶点采样在 `HighwayGlsl.kt:4258/4263/4268/4319`（`texture(uNoiseMap, vec2(wPos.x/100, wPos.z/100))` 等 4 处）。
* **改**：
  1. `VEG_INSTANCE_STRIDE` 18 → **22**（追加 `fade, fade0, fade1, heightVal` 4 float）。
  2. 新增纯函数类 `HighwayNoiseSampler`：把 `HighwayTextures.NOISE`（`"crossfade_fine.jpg"`，`:407`）解码成灰度 `FloatArray(W*H)` 一次；`fun bilinear(u, v): Float` 复刻 **GL_LINEAR @ level0 + REPEAT**（`u - floor(u)` 取小数）；采样坐标就是着色器的 `wPos.x/100` 等（`wPos = aInstanceMatrix * vec4(1.0)` = 实例平移口径）。
  3. `packInstances` 在矩阵后写 4 个采样值；生成器里把 4 处 `texture(uNoiseMap…)` 改成读 in 属性（`in float aFade/aFade0/aFade1/aHeightVal`），并停用 `uNoiseMap`（声明可留）。
  4. `drawVegetation` 的 `glVertexAttribPointer` 偏移表跟着 stride 22 改（自增，不要手写死偏移）。
* **门禁**（新）`HighwayVegInstanceNoiseParityGateTest`：3 个已知 UV 下 CPU `bilinear()` == 着色器公式同 UV 的值（误差 ≤ 1/255）；`HighwayVegetationGateTest` 的 stride 断言更新。
* **验**：同机位 diff ≤ 1 级（草）；`veg` 相位与 `gpuMs` 降。
* **估时** 2–3 h。

#### B2 地形顶点 VTF 4 → 2（**只在 C3 弱档开关下做**）
* 见 §12.6 C3 卡（B2 = C3 下的第二根 `#define`，默认关）。**估时** 1–2 h（含 diff）。

### 12.4 D 类施工卡（**断环路**，M3）

#### D1 地形格并行建（新 `HighwayCellBuildWorkers.kt`）
* **新增文件** `visualizer/highway/HighwayCellBuildWorkers.kt`（纯 Kotlin，**不碰 GL**）：
  ```kotlin
  internal class HighwayCellBuildWorkers(
      private val builders: List<HighwayTerrainMeshBuilder>,  // 每 worker 一个实例
  ) {
      enum class Lod { NEAR, CORRIDOR, FAR }
      class Job(val cx: Int, val cz: Int, val lod: Lod, val priority: Long)
      fun submit(job: Job)                     // 按 (cx,cz,lod) 去重
      fun poll(): HighwayCellGeometry?         // GL 线程调；最近优先
      fun pendingCount(): Int
      fun shutdown()
  }
  ```
* **改**（`HighwayGlScene.kt`）：`maybeRebuildMesh` `:4112` 的近景 / 走廊循环改成「缺格 ⇒ `workers.submit(Job(...))`」；每帧先 `poll()` 拿完成件再走现有 `uploadSlot`。
* **降级**：`workers == null`（线程建失败 / OOM）⇒ **保留**现有 inline 循环路径（别删）。
* **线程安全（二选一，建议 b）**：
  * **(b)** `HighwayHeightMap` 的 `cellLookups/cellGenerates` 改 `ConcurrentHashMap`（`:4341` 附近的用点跟着改）；
  * **(a)** 每 worker 一个 `HighwayHeightMap` 实例（内存 ×3；电视堆曾 181 MB 满过 ⇒ 谨慎）。
  * `HighwayTerrainMeshBuilder`：每条 worker **自己的**实例（它持有 `HighwayRoadQuery` —— 复用 `hit` 对象，不能共享）。
  * ⚠ 还不止：builder 还要读 `road` 链的节点快照（`roadNodes()` 按 `head/tail` 缓存，`HighwayTerrainMesh.kt:72-81`，而链由 GL 线程每帧 `chain.maintain()` 推）⇒ worker 任务里要带**当时的节点快照**（或在 GL 线程每次 submit 前把快照写进 worker builder 专属字段）；链的 append 与读的可见性要单独处理（`@Volatile`/`synchronized`），否则「树被种到路上」那条旧 bug 会以另一种面貌回来（类注释已写过“快照过期 ⇒ 切槽失效”）。
* **槽位就绪前**：沿用现有 `parked` 上传（槽里放退化几何）；worker 结果到了再覆盖（`uploadSlot` 已有此路径）。
* **门禁**：`HighwayCellWorkerParityGateTest` —— 同格 worker 建 vs 串行建，逐 float 相等（误差 0）。
* **验**：`terrain rebuilt in … ms` 峰值 ≤ 20 ms；稳态 `newlyBuilt near=0`。
* **估时** 4–6 h。

#### D2 建格预算 → 时间预算 + 预取/补欠解耦
* **符号**：`NEAR_BUILD_PER_FRAME = 4`（`:5872`）、`CORRIDOR_BUILD_PER_FRAME = 12`（`:5873`）、`FAR_BUILD_PER_FRAME = 1`（`:5874`）、`NEAR_PREFETCH_PER_FRAME = 2`（`:5816`）、`PREFETCH_LOOKAHEAD_M = 25f`（`:5825`）、`nearPending`（`:999`）、预取互斥 `if (!nearPending)`（`:1504`）。
* **新增**：`private const val MESH_CPU_BUDGET_MS = 6L`；`private const val NEAR_BUILD_MIN = 1`。
* **改**：
  1. 三个建格循环的 `while (built < LIMIT)` → `while (System.nanoTime() - t0 < MESH_CPU_BUDGET_MS * 1_000_000L && built < LIMIT_CAP)`（`LIMIT_CAP` 保留为病态上限）。
  2. 去互斥：预取不再被 `!nearPending` 挡掉；「补欠」优先、预取用同一笔预算的尾款（D1 落地后都走 submit，预算只用于 `poll`/上传）。
  3. `NEAR_PREFETCH_PER_FRAME` → 反解：`ceil(缺格 / max(1, 剩余帧数))`；剩余帧数 = `(到下次跨格的米数 / 每帧前进米数)`；下限 1。
* **门禁**：`HighwayPerfBudgetGateTest` 补 `MESH_CPU_BUDGET_MS ≤ 6L`。
* **验**：`frame stats` 的 `mesh` 相位峰值 ≤ 8 ms。
* **估时** 2 h。

#### D3 植被实例槽位化（跨格不再整块 `glBufferData`）
* **符号**：`uploadVegetation` `:3673`、`packInstances` `:3803`、`uploadFloatScratch` `:3840`、`vegGrassCount/vegTreeCount/vegBushCount`、`drawVegInstances` `:3956`（`glDrawElementsInstanced` `:3972`）。
* **改**：照地形槽位思路 —— 新增 `VEG_SLOT_COUNT` / `VEG_SLOT_CAP`（由草/树实例上界推）；`vegSlotBase[slot]` 固定；**空槽实例 = 全 0 矩阵**（顶点退化）；跨格只对变动槽 `glBufferSubData`；每帧实例数（`drawVegInstances(p, buffer, count)` 的 `count` 实参，现为 `vegTreeCount / vegGrassCount / vegBushCount`，字段 `:590-592`、赋值 `:3739-3741`）改成 `VEG_SLOT_COUNT * VEG_SLOT_CAP`（或按格分段 draw，量过再定）。
* ⚠️ **必须先做 B1**（退化实例在顶点阶段仍跑 4 次 VTF；stride 22 后更贵）。
* **要点**：`count` 变大 = 多算退化三角形 —— 上电视量「全槽 1 draw」vs「按格分段 draw」，记进附录 D。
* **门禁**：`HighwayVegetationGateTest` 补槽位映射纯函数单测（`slotIndexOf(cx,cz)` 确定性）。
* **估时** 3–4 h。

#### D4 植被 pack 预算 80 ms → ≤ 4 ms（worker **前置**：按格确定性化）
* **符号**：`VEG_PACK_BUDGET_MS = 80L` `:5901`；`HighwayVegetationPlacer`（有状态：6 个 `HighwayCsRandom` + `HighwayRoadQuery.hit`，见 §10）。
* **第一步（确定性化）**：`placeCell(cx, cz)` 的随机流改**从格键派生**（`HighwayAlea(seed + ":" + cx + "," + cz)` 之类）；改完必须做**等价性验证**：与原串行路径的顶点位置逐 float 相等；做不到 = 树/草位置变了 = 观感变更 ⇒ **要所有者拍板**，不能偷偷改。
* **退路（确定性化不通时）**：留在 GL 线程，只把 `VEG_PACK_BUDGET_MS` 压到 `4L`（跨格多摊几帧，冷启动变长但稳态不卡）。
* **门禁**：`HighwayVegetationGateTest` 补「同格重复调用同结果」；跨路径逐 float 比对。
* **估时** 3–5 h。

#### D5 远景格（330 ms/格）的处置
* **符号**：`FAR_BUILD_PER_FRAME = 1`、`farCellCache`、`rebuildFarIndices` `:4633`、`farSlotKeys`。
* **改**：① 走 D1 的 `Lod.FAR` 任务（格 330 ms 摊到 worker）；② 提前量：远景格静态 ⇒ 在「沿路前方 700–1400 m 的格」到达前就 submit；③ `farCellCache.retainAll`（`:4187`）把「已提交在途」的键也算 keep（否则 worker 回来发现被清）。
* **估时** 2 h。

### 12.5 E 类施工卡（M5）

#### E2 改 `renderScale` 不要重建全部 GL 资源（E0 前置）
* **符号**：`HighwayGLSurfaceView.applyRenderScale` `:190` → `applySurfaceSize` `:287` → `holder.setFixedSize` → `HighwayGlScene.onSurfaceChanged` `:1155`（`changed = width != viewportWidth || height != viewportHeight` → `if (changed && terrainProgram != 0) rebuildGlResources()` `:1163`）。
* **第一步（核）**：PowerVR 上 `setFixedSize`（EGL surface 尺寸变）之后 context 里的 program/VBO/贴图是否还活着 —— 做法：临时在 `onSurfaceChanged` 里**不** rebuild，只 `glViewport`，上电视看是否黑屏/丢贴图（一眼的判定）。
* **若活**：`onSurfaceChanged` 改成只 `glViewport`（投影每帧已按 `aspect = viewportWidth/viewportHeight` 重算，`:1472` 附近 ⇒ 几乎零改）；删掉 `if (changed …) rebuildGlResources()`（或留成 `nasmusic_e52_inplace_scale=1` 的退路开关）。
* **若死**：`rebuildGlResources()` 挪进白帧过场（`skipScene` + `HighwayEnvTransition` 相位 2 —— 机制已存在）。
* **门禁**：`HighwaySceneWiringGateTest` 补（若选「若活」路线：`onSurfaceChanged` 不再调 `buildPrograms`）。
* **验**：改 `nasmusic_hw_scale 40/35/30/25/20` 过程中不出现几百 ms 的 hitch，也不黑屏/贴图黑。
* **估时** 1 h（+ 真机一轮）。

#### E0 照灯塔重写 `HighwayAdaptiveQuality`（新 API + 落点）
* **新 API**（`HighwayAdaptiveQuality.kt` 整个重写；类名保持，旧门禁文件名能接）：
  ```kotlin
  internal class HighwayAdaptiveQuality(private val ladder: List<Rung>) {
      data class Rung(val scale: Float, val featureMask: Int, val label: String)
      sealed class Decision {
          data class Down(val from: Int, val to: Int, val meanMs: Double, val jump: Boolean) : Decision()
          data class Up  (val from: Int, val to: Int, val meanMs: Double) : Decision()
          data class Steady(val level: Int, val meanMs: Double) : Decision()
      }
      companion object {
          const val DOWN_MS = 22.0; const val COMFORTABLE_MS = 17.5; const val UP_HOLD_MS = 8000.0
          const val WARM_UP_FRAMES = 8; const val MIN_WINDOW_FRAMES = 4
          const val MAX_WINDOW_FRAMES = 50; const val WINDOW_MS = 1500.0
          fun jumpLevels(meanMs: Double) = if (meanMs > DOWN_MS * 12) 4 else if (meanMs > DOWN_MS * 4) 2 else 1
      }
      var index: Int; private set
      fun resetTo(scale: Float)                 // 用户改档 / 重建时（不清 forbidden）
      fun restartWindow(warmFrames: Int = 2)    // 换档后
      fun onFrame(frameMs: Double): Decision?   // 只喂「干净帧」
  }
  ```
  规则照 `LighthouseAdaptiveQuality`：窗口 ≥50 帧或（≥4 帧且 Σ≥1.5 s）结算，**平均** >22 ms 降（`jumpLevels` 多跳），<17.5 ms 累计 8 s 试升；`forbidden: BooleanArray(ladder.size)` 拉黑（会话级）；`probing` 试上去第一窗不宽裕 ⇒ 回退 + 拉黑。
* **阶梯（TV）**：
  | idx | scale | featureMask | label |
  |---|---|---|---|
  | 0 | 0.35（TV 默认，起点由 `resetTo(scale)` 定） | 15 | 默认 |
  | 1 | 0.30 | 15 | |
  | 2 | 0.25 | 15 | |
  | 3 | 0.25 | 3 | 关桥影+牌面 |
  | 4 | 0.25 | 1 | 关反光片 |
  | 5 | 0.25 | 0 | 关墙 |
  | 6（C4 位开时追加） | 0.22 | 0 | |
  | 7（同上） | 0.20 | 0 | |
  | 8（同上） | 0.18 | 0 | |
  ⛔ 几何 / 贴图深档**不在阶梯里**（C1 已否）；**草也不在**（C2 已批 = 常驻开关，见 12.6 C2；§5 的 E0 阶梯已同步成与本表一致）。
* **落点（`HighwayGlScene.kt`）**：
  1. `onDrawFrame` 里 `adaptive.onFrame(...)` 的调用点改成**只喂干净帧**：
     ```kotlin
     val meshMs = phaseNs[PHASE_MESH] / 1_000_000.0
     val vegMs  = phaseNs[PHASE_VEG]  / 1_000_000.0
     if (meshMs < MESH_CLEAN_MS && vegMs < VEG_CLEAN_MS) adaptive.onFrame(frameMs)?.let { … }
     ```
     （候选常量 `MESH_CLEAN_MS = 3.0`、`VEG_CLEAN_MS = 3.0`；非干净帧直接 `return null` 且不入窗；窗内要 ≥8 个干净帧才结算）
  2. 新增 `private fun applyAdaptiveDecision(d: Decision)`：`Down/Up` ⇒ `index = to`；本档 `Rung` 的 `featureMask` 立刻生效（它每帧读）；`scale` 变了 ⇒ 调现有 `onAdaptiveRenderScale?.invoke(scale)`（需 E2 先做才不重建）；随后 `adaptive.restartWindow(warmFrames = 2)`。
  3. 日志保留旧 prefix：`E52 adaptive: level $from -> $to $kind (meanMs=… jump=… renderScale=… feat=…)`。
  4. `nasmusic_e52_level N`：进入效果时 `pinnedLevel>=0` ⇒ `resetTo(ladder[pinned].scale)` 并**不再调** `onFrame`。
* **门禁**：`HighwayAdaptiveQualityGateTest` 改表驱动（旧 7 例语义保留 + 新例：时间窗提前结算、多跳 2/4、拉黑不回、干净帧门槛、`Steady` 只报一次）。
* **验**：`logcat -s Highway | grep "E52 adaptive"` 能看到降档/恢复；`frame stats` 的 `mesh` 相位证明喂的是干净帧。
* **估时** 3–4 h。

### 12.6 C 类观感项施工卡（C2 已批、默认开；C3/C4/C5 条件项默认关，`nasmusic_e52_cond` 对应位为 1 才启用）

#### C2 草距离裁减（✔ 已批，默认开：`nasmusic_e52_grass=1`）
* **改**：`HighwayVegetationPlacer`（`vegetation/HighwayVegetation.kt`）的**草**生成循环里加距离判据：草实例位置到相机水平距离 > `GRASS_CUT_M`（先 60）⇒ 不生成（**树不裁**）。
  ⚠️ placer 是纯函数（无相机）⇒ 把判据点做成参数：`placeCell(…, grassCut: (Double, Double) -> Boolean)`，由场景传入（以 `pose.eye` 为中心）；**不要让 placer 持有可变相机状态**（D4 要确定性）。
* **验收**：同机位对比图（近景不变稀）；`E52: 植被` 的草实例数（11,047 基线 ⇒ 应显著降）；`veg` 相位与 `gpuMs` 降。
* **门禁**：`HighwayVegetationGateTest` 补：距 61 m 不生成 / 59 m 生成（边界）；确定性（同输入同输出）。
* **估时** 1–2 h。

#### C3 地形弱档着色器（⚠ 条件同意：其他无效才试；`cond & 1`）
* **做法（照灯塔 profile）**：
  * 生成器 `scripts/e52/e52_gen_glsl_kotlin.mjs`：为地形片元/顶点各生成一份 **WEAK** 文本（前置 `#define E52_WEAK 1`；用 `#ifdef E52_WEAK` 包住被删项）。首版只做选项 ①（删 GGX 高光/直接光 → 留半球光 + Lambert）；②③ 各自一个 `#define`，逐条可开。
  * `HighwayGlScene.buildPrograms()`：建 `terrainHillsWeak`（同一 `buildProgram` 调两遍，两份 program **并存不删**）；字段镜像要能指向两套。
  * 切换：`private fun setTerrainProfile(weak: Boolean)` → 选 `terrainHills / terrainHillsWeak` 调 `applyTerrainProg(…)`；`cond & 1 != 0` 且 E0 档位允许 ⇒ weak。
  * **开关关（`cond & 1 == 0`）⇒ 立刻用回 FULL program**（不重建、不重编）。
  * ⚠️ A1 的 `curTerrainSamplerLoc` 要跟着 `applyTerrainProg` 走（两套 program 的 loc 不同！）。
* **B2** 作为 C3 下的第二根 `#define`（`E52_WEAK_VTF`）：只在这个开关里试。
* **验收**：逐项开/关下同机位 diff（ΔE 要量）+ `gpuMs` / 逐 pass 计时；没收益 ⇒ 位关掉。
* **估时** 3–4 h。

#### C4 `renderScale` 阶梯下探 0.25 → 0.20 / 0.18（⚠ 条件同意；`cond & 2`）
* **改**：`HighwayAdaptiveQuality` 的 ladder 在 `cond & 2 != 0` 时把 0.22 / 0.20 / 0.18 三档拼进 `ladder`；没开位时到 0.25 截止。
  `HighwayGLSurfaceView.MIN_RENDER_SCALE = 0.1f`（`:792`）**已经比 0.18 低** ⇒ 不用改夹紧，只要 ladder 不往下调就不会到 0.1。
* **随时可恢复**：`adb shell settings put global nasmusic_e52_cond 0` + 重进 ⇒ ladder 回 0.25 封顶；或 `nasmusic_hw_scale 35` 直接钉回；高帧率升档探测也会走回高档。
* **门禁**：`HighwayQualityTierGateTest` 补「cond 位关时 ladder 最后一档 = 0.25」。
* **估时** 1 h。

#### C5 远景 `farRes` 70 → 35（⚠ 条件同意；`cond & 4`）
* **⚠ 先改两处才有得测**（2026-12-23 核）：
  1. `rebuildFarIndices` 的 `check(subCells == res)`（`:4640`，函数 `:4633`）→ 改成允许 `res < subCells`（`subCells % res == 0` 整除）；
  2. `HighwayFarHole.build`（`:108-124`）现在按 `i in 0 until res` 遍历并把 `cx0 + i` 当近景格键 —— 要改成**每个 20 m 子格盖 `subCells/res = 2` 个 10 m 近景格**（任一近景格在洞里 ⇒ 整子格不画；洞边界**粗化一格** ⇒ 有露缝风险）。
  3. 连带：洞的键集合要先「向上取整到 20 m 格」再判，`HALF_WIDTH = 2` 格（20 m）对齐 20 m 子格。
* **改**：`config.farRes` 改可覆盖（`nasmusic_res` 已能覆盖 `farRes`；新值走 `cond & 4` ⇒ 在 `HighwayQualityTier`/`HighwaySceneParams` 里按 cond 位生成 config；`farRes=35` ⇒ `farSlotVerts = 36² = 1296`，所有按 `farSlotVerts` 预分配的数组自动跟着变）。
* **验收**：同机位 diff（远处拼接缝必须看）；`terrain rebuilt` 的 `farBuild` ms；`drawCalls`。
* **估时** 4–6 h（最难的一项，**排最后**）。

### 12.7 建议施工批次（每批可单独提交 + 单独验收）

| 批 | 内容 | 验收（上电视） | 前置 |
|---|---|---|---|
| 批 0 | S1 + S2 + S3（M0 归因） | 附录 D 表全填 | — |
| 批 1 | A1 + A3 + A4 + A7（纯消肿，无画面变化） | `frame stats` 的 `mesh`/`terrain` 相位降；diff = 0 | 批 0 |
| 批 2 | A6（远平面剔除）+ A5（合批） | `drawCalls` 降；diff = 0 | 批 1 |
| 批 3 | D1 + D2（断环路） | `terrain rebuilt` 峰值 ≤ 20 ms；`newlyBuilt near=0` | 批 1 |
| 批 4 | B1 + C2（植被，C2 已批） | `veg` 相位与 `gpuMs` 降；diff ≤ 1 级 | 批 1 |
| 批 5 | D3 + D4 + D5（槽位 / pack / 远景） | `mesh` 相位稳态 ≤ 8 ms | 批 3、4 |
| 批 6 | E2 + E0（自适应） | `E52 adaptive` 日志正常；稳态不出现 | 批 2、3 |
| 批 7（条件） | C4 → C3 → C5（逐项开位、逐项量；**C4 已落码，C3 / C5 未写码**） | 开位前/后帧时对比 + 同机位 diff；无收益就关回去 | 批 0–6 后仍 <30 fps |

> **进度（v1.9，2026-12-25）**：批 0–6 已落码（含三轮代码审阅修复与两轮真机根因修复，提交链见附录 H）；批 7 仅 C4 落码（默认关）；电视复测待做。
> 每批结束把 `frame stats` 的 `avg` 记进附录 D（这一段就是交付的验收记录）。

### 12.8 上电视验收脚本（可直接粘贴）

```bash
ADB="adb -s 192.168.0.113:5555"
# 0) 先清残留开关（历史踩过）
for k in nasmusic_env nasmusic_tier nasmusic_res nasmusic_e52_feat nasmusic_e52_ab \
         nasmusic_e52_ab_period_ms nasmusic_hw_mask nasmusic_hw_scale \
         nasmusic_e52_gpupass nasmusic_e52_level nasmusic_e52_cond nasmusic_e52_grass; do
  $ADB shell settings delete global $k >/dev/null
done
# 1) 进效果后 20 s 抓一次
$ADB logcat -c
# …在电视上进入「旷野公路」并铺 20 秒…
$ADB logcat -d -s Highway > logs_temp/e52_batch.txt
grep -E "surface buffer|stats |scene stats|frame stats|hitch|terrain rebuilt|E52: 植被|E52 adaptive|e52ab" logs_temp/e52_batch.txt
```

**A/B 单变量（每次只改一个）**：`nasmusic_hw_mask` / `nasmusic_e52_feat` / `nasmusic_hw_scale` / `nasmusic_tier` / `nasmusic_e52_cond` / `nasmusic_e52_level` —— 见 §4.2 与 §12.6。
⛔ 跑完**清干净** `nasmusic_*`。

## 附录 A · 关键位置索引（按本文核对过的行号）

| 位置 | 行号 |
|---|---|
| `onDrawFrame`（层序） | `HighwayGlScene.kt:1262-1578`（层序 `:1540-1572`） |
| `statsJson()`（**无调用方**，S1 出口缺失的根因） | `HighwayGlScene.kt:4000`；View 侧 `sceneStatsJson()` `HighwayGLSurfaceView.kt:355`（0 调用） |
| `publishStats`（logcat `stats {…}` 的真出口；inner class 可直取 `scene`） | `HighwayGLSurfaceView.kt:706-723`（Renderer 声明 `:392`；`sceneStatsJson()` 已存在但全仓 0 调用：`:355`） |
| `glDraw*` 全量 18 处 / 11 函数 | `:2636,2830,2892,3144,3208,3331,3423,3562,3972,4772,4781,4790,4859,4867,4876,5082,5085,5148` |
| `maybeRebuildMesh`（预算/跨格） | `:4112`；预算常量 `:5872-5874, :5882`；预取 `:4077`、`:5816`、`:5825` |
| `uploadVegetation` / `packInstances` / `uploadFloatScratch` | `:3673` / `:3803` / `:3840`；`VEG_PACK_BUDGET_MS` `:5901` |
| `drawVegetation` / `drawVegInstances` | `:3878` / `:3956` |
| `drawModels` / `drawSignFace` | `:2797` / `:2850` |
| `drawWalls` / `drawBridgeShadow` / `drawCatsEyes` | `:3097` / `:3268` / `:3398` |
| `drawTerrainHills` / `drawSky` / `drawRoad` / `drawWaterInner` | `:4728` / `:5031` / `:3524` / `:2591` |
| `bindTexture`（每帧 10 次 `glGetUniformLocation`） | `:4995-4999` |
| `glIsTexture`（热路径） | `:2935` / `:3239` |
| 每帧 `intArrayOf` | `:2637, :2837, :2893, :3149, :3213, :3338, :3424, :3564, :3979, :4793, :4880` |
| 水面 `allocateDirect` | `:2507` |
| `rebuildFarIndices` | `:4633` |
| `onSurfaceChanged` → `rebuildGlResources` | `:1155-1168` / `:1170-1260`（`buildPrograms` 在 `:5158`） |
| `HighwayQualityTier` 档位 | `HighwayQualityTier.kt:132-141`（`LOW_NEAR_RES :92` / `LOW_MED_RES :99` / `TEXTURE_LOW :112`） |
| `HighwayAdaptiveQuality` 默认参数 | `HighwayAdaptiveQuality.kt:37-63` |
| 自适应接线 | `HighwayGLSurfaceView.kt` 构造尾部 `scene.onAdaptiveRenderScale = …`；`HighwayRenderer.kt:onEnter` |
| 走廊常量 | `HighwayCorridor.kt:34-56`（`ROWS_AHEAD 75 / ROWS_BEHIND 15 / HALF_WIDTH 2 / SLOT_COUNT 480`） |
| 地形着色器（源码 13 处 texture2D / 单像素 ≤10；顶点 4 次 VTF） | `glsl/HighwayGlsl.kt:2026` 起 / `:1851` 起 |
| `HighwayEnvironment.PE = 1400`（远平面） | `HighwayCamera.kt:47-50`（`object HighwayEnvironment`）；雾距 `PE × env.fogFar` 见 `HighwayGlScene.kt:827` |
| 植被着色器（草 VTF 4 次；`discard`） | `HighwayGlsl.kt:4179` 起（草顶点）/ `:4141`（树片元 discard）/ `:4579`（草片元 discard） |
| 水面着色器（4 采样 / discard） | `HighwayGlsl.kt:3121` 起 / `:3171` |
| 设备能力 | `HighwayGlCaps.kt:23-33` |
| 诊断开关 | `HighwayDeviceOverrides.kt`（`nasmusic_env/tier/res/e52_feat/seed/sealevel`）+ `HighwayGLSurfaceView.kt`（`nasmusic_hw_scale`）+ 场景（`nasmusic_hw_mask`、`nasmusic_e52_ab`） |
| `dtSec` 上限 / 自动驾驶常量 | `:1424-1428` / `:5766-5772` |

## 附录 B · 数字模型（本方案里的几个换算）

* **跨格频率**：节点间距 10 m、巡航 20 m/s（实际 ×`0.6+0.7·energy` ⇒ 12–26 m/s，标称 20）⇒ 每 0.5 s 一格；帧率 f 下每跨一格间隔 **f/2 帧**（仅 f > 10 fps 成立：30 fps ⇒ 15 帧、12 fps ⇒ 6 帧）；**f ≤ 10 fps 时 `dtSec` 被钳在 0.1 s（`:1427`）⇒ 固定 5 帧**。
* **跨格要补的近景格** = 窗口边长（11×11 ⇒ 11 格）；走廊 = 宽 5 格（1 行）。
* **单格成本（电视实测）**：near(20) 23 ms、med(10) 5.6 ms、far(70) ≈ 330 ms；**near(12) 估计 ~8 ms**（顶点 441→169，查表占比同降；`HighwayQualityTier.kt` 注「12 相对 20 省 64% 近景格三角」）。
* **达 30 fps 的建格吞吐需求**：近景 0.73 格/帧（17 ms/帧 @res20）；走廊：跨一格新增 5 格 / 跨格间隔 15 帧 = 0.33 格/帧（5.6 ms/格 ⇒ ~2 ms/帧）。
  ⇒ 单线程总计 ≈ 19 ms/帧 ⇒ **必须并行**（D1）；~~降 `res`~~ 已否（C1 裁决 2026-12-23）。
* **植被 pack**：~10 ms/格；跨格的新格 ~1–4 格 ⇒ 10–40 ms（现在最多 80 ms/帧预算）。
* **样本量**：地形顶点 ~15.3 万 × 4 VTF ≈ 61 万；草 8.8 万 × 4 VTF ≈ 35 万；地形片元 254k 像素 × ≤10（源码 13 处）≈ **254 万次采样/帧（上限）**。

## 附录 C · 已评估并否掉的做法（不要提第二遍）

| 做法 | 为什么不取 |
|---|---|
| 自己 FBO → blit 降分辨率 | 两遍填充（所有者既有裁决「方案 α」：让 Surface 本身变小，合成器硬件放大） |
| 开 `GL_CULL_FACE`（背面剔除） | 文档明列不做：墙有「整段消失」风险（`e52-progress.md` 的 D 表） |
| 加 `glFinish` / 调大 p95 窗口 / 堆超时 | 只是把慢帧合法化（`e52-progress.md:2237` 的既有约定） |
| 每 2 帧画 1 帧（跳帧） | 观感变成 15 fps，不是 30 |
| 换回 WebView + three.js | 这台电视 WebView 不显示（既有结论） |
| 直接照抄 Lighthouse 的「减着色器步数 / 弱档着色器」 | E57 只有源码级粗估与离线像素对比，**没有真机收益对照**；且所有者裁决是「宁降主画布像素，不减光照步数」（`technical-overview.md:30074`）⇒ 必须先有 §4.3 的分项计时、且排在降像素之后 |
| 只把 `renderScale` 自适应调低 | 120 帧窗 20 s 才反应 + 每次降档触发全量重建（§3.5）；若瓶颈在 CPU/顶点/driver 则完全无效 |

## 附录 D · M0 实测记录（模板——上电视后填）

> **2026-12-25 注（v1.9）**：这张 M0 AB 基线表**未按原样跑**（没有单独跑 `hw_mask` 6 档 AB）；电视取证改在批 0–6 落码之后直接做，已观测的数字与结论记在 **附录 H**。

> 本节留白，M0 跑完后把 §4 的抓取结果填进来（每次改一个开关、退出重进效果、等 `frame stats` 出 1–2 条再抓）。

| 变量 | 取值 | 帧时 avg（ms） | p95（ms） | 备注 |
|---|---|---|---|---|
| 基线（无开关） | — | 待填 | 待填 | 记录 `surface buffer` 尺寸与 `E52: 植被` 实例数 |
| 地板 | `hw_mask 0` | 待填 | 待填 | 呈现/合成器地板 |
| 只天空 | `hw_mask 1` | 待填 | 待填 | |
| 关植被 | `hw_mask 7` | 待填 | 待填 | |
| 关地形 | `hw_mask 13` | 待填 | 待填 | |
| 关路面 | `hw_mask 11` | 待填 | 待填 | |
| 无新四层 | `e52_feat 0` | 待填 | 待填 | 墙/反光片/桥影/牌面 |
| renderScale | `hw_scale 40 / 30 / 25 / 20` | 待填 | 待填 | 看线性度 |
| 几何降档 | `tier low` | 待填 | 待填 | `res 12/6/70` + 贴图 512²；**仅诊断测量用**（C1 已否默认走 LOW） |
| 草裁减开关 | `e52_grass 0 / 1` | 待填 | 待填 | C2（默认 1；`0` 供 AB，批 4 验收用） |
| 条件位 | `e52_cond 1 / 2 / 4` | 待填 | 待填 | C3 / C4 / C5（批 7；开位前/后各抓一条；**C4 已落码、默认关；C3 / C5 未写码**） |
| 逐 pass GPU | `e52_gpupass 1` | 待填 | — | sky/terrain/road/models/walls/catseyes/veg/water/shadow |

> 批 0 落地后，每行同时记 `scene stats` 行的 7 个键（`drawCalls` / `modelPlacements` / `wallMeshes` / `signs` / `corridorRows` / `cpuMs` / `gpuMs`）。

**M0 结论（待填）**：瓶颈主导项 = ______；下一步先做的里程碑 = ______。

---

## 附录 E · 本轮核对记录（2026-12-23，首轮源码核对）

**基线**：`feat/e51-private` @ `685c04e`；覆盖层与私有分支 `python scripts/sync_private_overlay.py --check` 退出码 0（漂移 0 处）；
本附录每一条都按当前源码 grep/读实现核过（不是照抄上轮结论）。

### E.1 订正（3 处事实 + 1 条模型约束）

| # | 原文写法 | 核对结果 | 依据 |
|---|---|---|---|
| E-1 | `hw_mask` 各位 = 同名层（7 关植被 / 13 关地形 / 11 关路面） | **位比名字大**：`LAYER_VEG` 同时管 `drawModels`+`drawVegetation`；`LAYER_TERRAIN` 同时管 `drawTerrain`+`drawWalls`+`drawWater`+`drawBridgeShadow`；`LAYER_ROAD` 同时管 `drawRoad`+`drawCatsEyes` ⇒ §4.2 表 + 新增「`feat 0` 后再扫 mask」的拆账表、§4.4 决策树同步改写；另注 `mask 0` 不关 CPU 建格，`floorMs` 含 CPU | `HighwayGlScene.kt:1540-1572`（逐行门控）、`:1113` + `readLayerMask()`（只读一次） |
| E-2 | 地形片元「13 次采样/像素」 | 源码 **13 处** `texture2D`，但**同像素实际执行上限 10 次**（6 恒定 + 沙 1 + 砾 1 + 岩石 `if/else` 2）；§0 / §3.2 / C3 / §6 / 附录 A/B 的计数同步改写 | `HighwayGlsl.kt:2188-2286`（逐行数非注释调用；分支 `:2230` / `:2246` / `:2281`） |
| E-3 | Lighthouse「减着色器步数在电视上**没有可测收益**（`technical-overview.md:30077`）」 | 该行是「验证/无头 WebGL 像素对比」段，不支撑这句话；真实记载在 `:30074`：**电视是纹理采样瓶颈**（`texture()` 粗估 11–13 ns），且所有者 2026-12-06 裁决「**观感优先——宁降主画布像素，不减光照步数**」；**没有真机收益对照数据** ⇒ §0.7 / §2.2 / C3 / 附录 C 改写，并把「降像素优先于弱档着色器」写进 Q3/Q4 的依据 | `docs/technical-overview.md:30074`（`### 10.446` 起 `:29956`） |
| E-4 | 跨格模型按 20 m/s 线性算（8 fps ⇒ 4 帧/格、6 fps ⇒ 3 帧/格） | 漏了 `dtSec = coerceIn(0.0, 0.1)`：**帧率 ≤ 10 fps 时每帧虚拟前进钳在 2 m，跨一格固定 5 帧**（缺口固定 0.2 格/帧）；另速度实际乘 `(0.6 + 0.7·energy)` ⇒ 12–26 m/s。§3.4 米字图 + 表格、附录 B 跨格频率改写（结论不变：仍追不上、一旦 `nearPending` 就 4 格/帧 = 92 ms） | `HighwayGlScene.kt:1427`（dt 钳位）、`:1432`（energy 因子）、`:5766`（`AUTOPILOT_SPEED_MPS`）、`:1504`（`!nearPending` 才预取） |

### E.2 已核对通过（本轮扫描范围）
* **D4 前置**：`HighwayVegetationPlacer` **有状态**（6 个顺序 PRNG + `HighwayRoadQuery.hit` 复用可变对象）⇒ D4 改成「先按格确定性化，否则只能留在 GL 线程」；原「待核」条从此处删掉。

* **行号**：§3 与附录 A 点名的全部 `:行号` 逐条 `sed -n` 核过（`onDrawFrame :1262`、`onSurfaceChanged :1155`、`rebuildGlResources :1170`、`maybeRebuildMesh :4112`、各 `draw*`、`bindTexture :4995-4999`、`glIsTexture :2935/:3239`、`intArrayOf` 11 处、`allocateDirect :2507`、`rebuildFarIndices :4633`、`buildPrograms :5158`、`initTerrainProg :5321`……均一致）。
* **常量**：`NEAR_CELL_RADIUS 5` / `NEAR_PREFETCH_PER_FRAME 2` / `NEAR_BUILD_PER_FRAME 4` / `FIRST_NEAR_BUILD 4` / `CORRIDOR_BUILD_PER_FRAME 12` / `FAR_BUILD_PER_FRAME 1` / `VEG_PACK_BUDGET_MS 80` / `VEG_INSTANCE_STRIDE 18` / `MODEL_SCAN_NODES 2000` / `WALL_SCAN_NODES 600` / `CATS_EYES_SCAN_NODES 300` / `WATER_DEPTH_ROWS_PER_FRAME 4` / `PREFETCH_LOOKAHEAD_M 25` / `MAX_NODE_ADVANCES_PER_FRAME 2` 全对（`HighwayGlScene.kt:5709-5938`）。
* **档位 / 自适应**：`HighwayQualityTier.kt:92/99/112/132-141`（LOW 12/6/70+512²）、`HighwayAdaptiveQuality.kt:37-63`（window 120 / down 22 ms / up 12 ms / hold 2000/8000 / 2 降 1 升 / ladder 0.40→0.25）全对。
* **场景常量**：`HighwayCorridor.kt:35-56`（75/15/2/480）✓；`HighwayEnvironment.PE = 1400` 在 `HighwayCamera.kt:50`，运行期投影 `far = PE`（`HighwayGlScene.kt:1475`）✓；fogFar 分布 21×1.0 / 1×0.75 / 2×0.5 ✓（`HighwayEnvironmentCatalog.kt`）。
* **着色器**：地形顶点 4 次 VTF ✓（`HighwayGlsl.kt:1951-1953, 2016`）；草顶点 4 次 `texture(uNoiseMap, …)` ✓（`:4258/:4263/:4268/:4319`，且输入只依赖 `aInstanceMatrix * vec4(1.0)` ⇒ B1 的前提成立）；discard 位置 ✓（路面 `:3010`、水面 `:3171`、牌面 `:3634`、树 `:4141`、草 `:4579`）；水面片元 4 采样 ✓。
* **诊断开关与日志**：`nasmusic_hw_mask`（1/2/4/8，仅 `onSurfaceCreated` 读）✓；`nasmusic_e52_feat`（1/2/4/8 + 仅 `:1113` 读）✓；`nasmusic_e52_ab` 六档 `[15,7,13,11,1,0]` + 行格式（`mask/n/frameMsAvg/p50/p90/meshAvg/drawAvg`）✓（`:1703-1710`、`:1867-1872`）；`stats {…frames/fps/frameMsAvg/frameMsP95…}` ✓（`HighwayGLSurfaceView.kt:713-723`）；`surface buffer WxH (view WxH, scale=…)` ✓（`:491`）；`frame stats: n=240 …` / `hitch …` / `hitch …` / `terrain rebuilt in …` 字段 ✓（`HighwayGlScene.kt:1763` / `:1779` / `:4316`）。
* **驱动侧浪费**：`bindTexture` 每次 `glGetUniformLocation` ✓（`:4995-4999`）；`signFaceTexture`/`wallTexture` 每次命中都 `glIsTexture` ✓（`:2935/:3239`）；`drawModels` 每实例 3 uniform + 1 draw ✓（`:2797` 起）；模型/墙/反光片扫描节点数 ✓。
* **D4 线程安全**：`HighwayVegetationPlacer` **有状态**（6 个 `HighwayCsRandom` 顺序 PRNG `HighwayVegetation.kt:34-56,257-286` + `HighwayRoadQuery.hit` 复用可变对象 `HighwayRoadQuery.kt:103,114`）⇒ D4 已改写为「先确定性化才能上 worker」；`uploadVegetation` 里 `placeCell` 调用在 `:3785`。
* **门禁/脚本**：`python scripts/check_docs_links.py` 退出码 0（dead link 0）；`python scripts/sync_private_overlay.py --check` 退出码 0。

### E.3 仍未核（只能上电视，保持「待实测」，不预填通过）
* §4 的 M0 AB 表全部数字（含 `surface buffer` 实际尺寸：1080p 屏下 672×378 是**推定**）。
* `glFenceSync` 探针与逐 pass GPU 计时（§4.3）：**代码已落码**（S2：`nasmusic_e52_gpupass=1` 时帧末 `glFenceSync`、下帧 `glClientWaitSync(0)` 结算 `gpuMs`，超时记 `-1` 并计 `gpuFenceMiss`；`386e543` 加固）；**真机数字待实测**。
* E2 的「`setFixedSize` 后 GL 对象是否存活」（需真机）。
### E.4 本轮新增：E 类按「像灯塔那样做自适应」重写（v1.3，2026-12-23）

**触发**：所有者提问「能否像灯塔效果那样做自适应？」。答案：**能**，已把 E 类从「E1 时间窗 + E2 不重建」升级为 **E0 灯塔式重写**（含 8 条对照 + 阶梯表 + Q5）。

**逐条对照（坐标均按当前源码核对）**：

| 项 | 灯塔（E57） | E52 现状 | 照抄结论 |
|---|---|---|---|
| 统计窗口 | 热身 8 帧；≥50 帧**或**（≥4 帧且累计 ≥1.5 s）结算；**平均**（`LighthouseAdaptiveQuality.kt:46-53,124`） | 固定 120 帧 + p95（`HighwayAdaptiveQuality.kt:37`）⇒ 8 fps 下 15 s 才结算 | 照抄时间窗 + 平均 |
| 多跳 | 4×→2 档、12×→4 档（`:55`） | 一次一档 | 照抄 |
| 升档 | 宽裕 <17.5 ms 持续 8 s 试升；不宽裕退回 + 拉黑（`:79` `forbidden`） | upMs=12 ms、整会话最多升 1 次、无拉黑（`:41,49`） | 照抄「探测 + 拉黑」 |
| 换档后 | `restartWindow`（`:109`），换档帧不算 | 只 clear window | 照抄 |
| 阶梯 | 9 档 × `maxPix/skyScale/reflScale/seaDivisor/skyEvery` + 档 6 起 `LOW`（`LighthouseQuality.kt:51-101`） | 4 档只有 `renderScale`（`:63`）、**最多降 2 档 ⇒ 从 0.35 最低只到 0.25** | 改多杠杆深阶梯（E0 §6 表） |
| 换档代价 | `onSurfaceChanged` 只重画 RT + 海面网格，**不重编 program**（`LighthouseGlScene.kt:365-400`）；着色器档用两套预编 program 换绑（`ensureProfile` `:1415`） | `setFixedSize` → `onSurfaceChanged` → `rebuildGlResources` 重编 12 个 program（`HighwayGlScene.kt:1155-1170`） | **先做 E2**，否则降档本身就是卡顿 |
| 钉档诊断 | `nasmusic_lh_level`（`LighthouseGLSurfaceView.kt:58-66,119`） | 只有 `nasmusic_tier`/`nasmusic_res`（只钉几何档） | 加 `nasmusic_e52_level` |
| 实机成绩 | **白天 20 fps / 夜间 14 fps**（`technical-overview.md:30061`）；最低档还要减采样（`:30074`） | 5–9 fps | ⚠️ **自适应到不了 30 fps**，只能当兜底 |

**E52 独有、灯塔没有的一条**：帧时里含 CPU 建格 / 植被 pack 尖峰（§3.4）⇒ 照抄「喂原始 frameMs」会被环路把档打到最底且回不来；E0 第 5 条已写「只喂干净帧」（用现成 `phaseNs` 判断）。

### E.5 所有者裁决回填（v1.4，2026-12-23）

**原话**：
> C1. 电视默认走 LOW 的**几何 / 贴图**旋钮：不行
> C2. 草密度 / 草距离裁减：可以
> C3. 地形弱档着色器：这个影响观感比较大，其他无效的话，可以试试，要随时可恢复
> C4. `renderScale` 阶梯下探：这个影响观感比较大，其他无效的话，可以试试，要随时可恢复
> C5. 远景 `farRes` 70 → 35：这个影响观感比较大，其他无效的话，可以试试，要随时可恢复

**落到文档的改动**：

| 项 | 裁决 | 已改的处 |
|---|---|---|
| C1 | **不行** | C 类 C1 标 ✖ + 联带影响；§11 Q1 行；§0.6；§7 M4 删掉 C1 条并划掉；§6 预算表、附录 B「必须并行或降 res」去 res；文件表 `HighwayQualityTier.kt` 不再挂 M4 C1；**E0 阶梯去掉几何/贴图深档的 3 档（改成 9 档新表）** |
| C2 | **可以** | C 类 C2 标 ✔；§7 M4 = B1 + C2（C2 先 ①距离裁减 50–60 m，不够再 ②密度 ×0.6）；§11 Q2 行；E0 杠杆表「草」已批 |
| C3 | **条件同意**（其他无效才试 + 随时可恢复） | C3 标 ⚠：前置（A/B/D+C2 后仍 <30 且逐 pass 证明地形片元主项）；**两套 program 预编好换绑**（照 `LighthouseGlScene.kt:1415` `ensureProfile`）、normal 档 program 不删不重编、开关默关、切回 normal 即恢复；§7 M5 C3 条 |
| C4 | **条件同意**（同上） | C4 标 ⚠：E2 必先；阶梯扩 0.20/0.18；`nasmusic_hw_scale` 随时钉回 0.35；升档探测可拉回；§11 Q4 行；§7 M5 C4 条 |
| C5 | **条件同意**（同上） | C5 标 ⚠ + **2026-12-23 核出的实施约束**：不是改常数 —— `rebuildFarIndices` 有 `check(subCells == res)`（`HighwayGlScene.kt:4641`，`farSize/cellSize = 700/10 = 70`），且 `HighwayFarHole.build` 按「1 子格 = 1 近景格（10 m）」写死（`HighwayFarHole.kt:108-124`）⇒ 必须同时改洞映射（20 m 子格盖 2×2 近景格，洞边界粗化 ⇒ 有露缝风险）；新增 §11 Q6 行；§7 M5 C5 条 |
| Q5 | ⏳ **仍未裁决** | §11 Q5 行保留（并注明：阶梯已按 Q1 去掉几何/贴图深档，故 Q5 现在问的是「便宜杠杆的深阶梯」） |

**不变的部分**：§0 第 1–5 条、A/B/D 类清单、预算表目标（仅补充 C1 已否，建格仍按 23 ms/格、D 类权重上升）、§4 的 M0 归因步骤（仍要先做）。


### E.6 本轮新增：§12 施工细则（v1.5，2026-12-23，按所有者要求「完善到可开发层次」）

**加了什么**：在 §11 之后、附录 A 之前插入 **§12 施工细则**（约 400 行），把 §5 的优化清单从「做什么/为什么/改哪里」补到**照着就能写代码**的颗粒度：

- **12.0 开工约定**：worktree/覆盖层、两条 gradle 单测命令、不许动的清单、新开关登记表
  （`nasmusic_e52_gpupass` / `nasmusic_e52_level` / `nasmusic_e52_cond`（C3/C4/C5 总闸，默认 0）/ `nasmusic_e52_grass`（C2，默认 1））。
- **12.1 基建卡 S1–S3**：`statsJson` 7 个新字段的**逐句实现**（18 个 `glDraw*` 调用点列全）、`gpuMs` fence + 逐 pass 计时、`HighwayDeviceOverrides` 新函数签名。
- **12.2–12.6 逐项施工卡**（A1–A8、B1、B2、D1–D5、E2、E0、C2–C5）：每张卡写「符号 / 行号 → 新增字段与函数签名 → 具体改法（含代码骨架）→ 门禁（新测试名）→ 上电视怎么验 → 回滚 → 估时」。
  其中几个**本轮新核对**出来的要点：
  - **A1** 不必新造缓存：`TerrainProg.samplerLoc`（`:732`）**已存在**，目前只在 planet 分支填（`:5347-5351`）⇒ 把 hills 的 10 个采样器也填进去、`applyTerrainProg` 里镜像出来即可，**10 个调用点一个字不改**。
  - **A2** 代次守卫：`invalidateTextureCaches()` 正是 3 处（`:1109/:1175/:2211`）唯一的清缓存口 ⇒ 在那里 `texGeneration++`，缓存带 gen 即可替掉 `glIsTexture`。
  - **A3** 墙的 `wallMatrix(w)` 已是 scratch 复用（不分配）⇒ 要省的是每墙 `Arrays.fill`；改成建 `WallMesh.Mesh` 时存一份 16 float 矩阵。
  - **A4** `abOnFrame` 的 `Settings` 读就是 `abNextReadNs = now + 1_000_000_000L` 这一行 → 改 `5_000_000_000L`；`logFrameStats` 的 hitch 有 `HITCH_FRAME_MS = 20.0`（`:6001`）⇒ 6 fps 下**每帧都是 hitch**。
  - **B1** 的 `uNoiseMap` = `HighwayTextures.NOISE`（`"crossfade_fine.jpg"`，`:407`）⇒ CPU 复刻要**GL_LINEAR @ l0 + REPEAT**；`VEG_INSTANCE_STRIDE` 18→22。
  - **E2** 若「EGL surface 改尺寸后 GL 对象还活」成立，`onSurfaceChanged` 变成只 `glViewport`（投影每帧已按 aspect 重算）⇒ 改动比想象小。
  - **D4** 确定性化如果做不到「逐 float 等价」= 树/草位置变了 = **观感变更，要所有者拍板**（给了退路：留 GL 线程 + 预算压到 4 ms）。
  - **C3** 的 `curTerrainSamplerLoc` 要跟 `applyTerrainProg` 走（两套 program 的 loc 不同 —— 与 A1 的耦合已写明）；**C5** 的 `check(subCells == res)` / FarHole 映射两处改动写全了。
- **12.7 施工批次**（批 0–7）：每批可独立提交 + 独立上电视验收；**批 7（C4→C3→C5）只在 0–6 后仍 <30 fps 才开**。
- **12.8 上电视验收脚本**：清开关 → 抓 logcat → `grep` 那一行，可直接粘贴。

**未改**：§1–§11 的结论、裁决、里程碑与 DoD 全部不动（§12 只是把 §5 的条目展开成施工图纸）；`check_docs_links.py` 退出码 0。

### 附录 F · 第五轮审阅记录（v1.5 → v1.6，2026-12-23）

> 范围：仅本文档。方法：三方对照（正文 ↔ `feat/e51-private` @ `685c04e` ↔ 覆盖层，`sync_private_overlay.py --check` 退出码 0）
> + 全文内部自洽性扫描。行号按当日基准复核。

**🔴 照做会卡住（1 项）**

| # | 发现 | 实测依据 | 处置 |
|---|---|---|---|
| F-1 | **S1 的 7 个字段到不了 logcat**：`HighwayGlScene.statsJson()` 现在没有**任何调用方**（View 侧 `sceneStatsJson()` 定义于 `:355` 但全仓 0 调用）；logcat 的 `stats {…}` 行是 View 侧 `publishStats()` 自己拼的（`HighwayGLSurfaceView.kt:711-723`），只有 frames/fps/frameMsAvg/frameMsP95/viewport。原 S1 的「验：`grep "stats "` 看到 7 个键」照做必然落空 | `grep -rn statsJson` 全覆盖层仅 2 处定义、0 处调用；`publishStats` 的 json 拼接逐行读 | S1 加**第 5 步**：`publishStats()` 追加一行 `scene stats …`（`HighwayGlRenderer` 是 `inner class`，`:392`，可直取 `scene`）；既有 `stats {…}` 行不动；门禁补「publishStats 含 `scene stats `」；验改 `grep "scene stats "`；§4.1 读数表、§12.8 与附录 D 同步 |

**🟠 内部矛盾 / 过期值（4 项）**

| # | 发现 | 处置 |
|---|---|---|
| F-2 | **两处 E0 阶梯不一致**：§5 E0 阶梯含「C2 草」档（档 3-5 都写 C2），§12.5 E0 卡的 `Rung(scale, featureMask, label)` 里**没有草**——照 §12 写代码则 §5 的档 3 无法实现 | 统一为「草不进阶梯」：C2 已批 = **常驻开关**（`nasmusic_e52_grass` 默认开，与档位正交）；§5 阶梯改为 feature 3/1/0 三档，与 §12.5 完全一致；§5 杠杆表草行备注同步 |
| F-3 | **E0 风险行过期**：仍写「阶梯跨几何档会触发 `setQualityTier` 全量重建」——C1 否决后阶梯（0–8）只动 renderScale/featureMask，无几何档 | 改写：真正的代价是降 renderScale 触发 `rebuildGlResources`（E2 修）；featureMask 每帧读零重建；拉黑语义不变 |
| F-4 | **S1 调用清单归属错误**：原文「18 句 / 9 个 draw 函数」里 `:4859/:4867/:4876`（`drawTerrainPlanet`）挂在 `drawTerrainHills` 名下、`:5148`（`drawWhiteQuad`）挂在 `drawSky` 名下 | 更正为 **18 处 / 11 个函数**并逐处列全（`drawTerrainHills` 与 `drawTerrainPlanet` 分列、`drawWhiteQuad` 单列）；18 处总数经 grep 复核无误 |
| F-5 | **§12.6 标题与 C2 卡矛盾**：标题说「条件项…默认关」，但 C2 是已批、默认开（`nasmusic_e52_grass=1`） | 标题改为「C 类观感项施工卡（C2 已批、默认开；C3/C4/C5 条件项默认关…）」 |

**🟡 次要（5 项，均已改）**

| # | 发现 | 处置 |
|---|---|---|
| F-6 | §9 门禁表缺 §12 点名的 4 个新测试（`HighwayPerfStatsGateTest` / `HighwayPerfProbeGateTest` / `HighwayTextureGenGateTest` / `HighwayDrawCullGateTest`）与「既有门禁补断言」清单（DeviceOverrides/QualityTier/Vegetation/SceneWiring/AdaptiveQuality/Water） | 补 5 行 |
| F-7 | §4.1 抓取命令与 §12.8 脚本的 grep 都缺 `scene stats`（批 0 后新行） | 两处都补 |
| F-8 | 附录 D 模板缺批 4 / 批 7 要用的开关行（`e52_grass`、`e52_cond`）；`tier low` 行未标「仅诊断测量」（C1 已否默认） | 补 2 行 + 加注；表后注「每行同时记 `scene stats` 的 7 个键」 |
| F-9 | A4 卡有病句残留「（`grep` 加油）」 | 改为明确口径：hitch 日志改采样后，`count` 字段仍是全量累计、离线脚本统计兼容 |
| F-10 | 附录 A 缺本轮新核出的关键位置（`statsJson` 无调用方、`publishStats` 真出口、18 处 glDraw 全表） | 补 3 行 |

**已复核无问题（本轮扫描范围）**

* E0 阶梯 0–8 = 9 档，§11 Q5「9 档式」表述一致；「条件档仅当对应 C 项开位才启用」两处一致。
* §12.7 批次 0–7 与 §7 里程碑 M0–M5 对齐（批 4 = M4、批 6 = E2+E0、批 7 条件项）。
* C4 卡的 `MIN_RENDER_SCALE = 0.1f`（`:792`）无需放宽；C5 卡两处前置（`check(subCells==res)` + `HighwayFarHole` 20 m 子格映射）与源码一致；D1 的节点快照线程安全项与 `roadNodes()` 实现（`HighwayTerrainMesh.kt:72-81`）一致。
* `intArrayOf` 11 处行号逐个命中；`A3` 的 3 个分配点、`A2` 的 3 处 `invalidateTextureCaches` 调用点、`A1` 的 `samplerLoc` 现状（仅 planet 分支填值）均与源码一致。
* 既有测试名（`HighwayAdaptiveQualityGateTest` / `HighwayFrameParityGateTest` / `HighwayVegetationGateTest` / `HighwayWaterGateTest` / `HighwayDeviceOverridesGateTest` / `HighwayQualityTierGateTest` / `HighwaySceneWiringGateTest`）在私有分支测试目录全部存在；文中「新」标注的测试名（PerfStats/PerfProbe/HotPath/TextureGen/BakeBatch/DrawCull/CellWorker/VegInstanceNoise/PerfBudget/AdaptiveTiming）均无同名既有文件，无碰撞。

### 附录 G · 第六轮审阅记录（v1.6 → v1.7，2026-12-23）

> 范围：仅本文档。方法：三方对照（正文 ↔ `feat/e51-private` @ `685c04e` ↔ 覆盖层；`sync_private_overlay.py --check` 退出码 0）
> + **全量机器核对**：新写脚本把正文所有「符号 :行号」配对抽出来，逐条比对源码该行是否命中（含 ±3 行容差），
> 并对 18 处 `glDraw*` 用「宿主函数反查」验证归属、反查有无遗漏。
> 上轮（附录 F）之后新增/改动的段落也在本轮复查范围内 ⇒ 本轮发现**多为上轮我自己引入或漏改的**。

**🟠 会影响施工（2 项）**

| # | 发现 | 实测依据 | 处置 |
|---|---|---|---|
| G-1 | **A3 门禁口径不可实现**：原写「`onDrawFrame` 到 `drawSky` 的函数区间内不得出现 `intArrayOf(`」——按行号区间扫源码，行号一漂门禁就失真；且 `drawWhiteQuad :5148` 在 `drawSky` 之后会漏掉 | 源码里 `intArrayOf` 共 **28 处**，只有 11 处在每帧热路径；其余在释放 / 建格 / 一次性上传（`uploadStaticBuffer :2703`，被 `buildModelMeshes :2689`、`buildCatsEyes :3387` 调用） | 改成**按函数名逐个提取函数体**断言（列出 11 个宿主函数 + 负向自检）；并明写「⛔ 别照全文件清零去改一次性路径」 |
| G-2 | **S1 的 `:3331` 归属错**（上轮 F-4 我只把 planet/white 拆出来，仍把 `:3331` 挂在 `drawWalls` 名下，函数数写成 11） | `owner(:3331) = drawBridgeShadow`（@ `:3268`）；`drawWalls`（@ `:3097`）只含 `:3144/:3208` | 更正为 **18 处 / 12 个函数**并分列两个函数（附录 F 的 F-4 保留原值，此处记更正） |

**🟡 行号 / 措辞（5 项）**

| # | 发现 | 实测 | 处置 |
|---|---|---|---|
| G-3 | `publishStats()` 写成 `:711-723` | 函数声明在 **`:706`**，`Log.i(… "stats " + json)` 在 `:723` | 三处统一改 `:706-723`（§4.1 表 / S1 出口 / 附录 A） |
| G-4 | **A2 卡的函数声明行是上轮估的，差 4 行**：写 `signFaceTexture :2931` / `wallTexture :3234`，实际 `:2927` / `:3231`（我把 `glIsTexture` 所在行当成了函数声明行）；且失效钩子只写「3 处，已核」不给行号 | 声明 = `:2927` / `:3231`，体内 `glIsTexture` = `:2935` / `:3239`；`invalidateTextureCaches()` 定义 `:2921`、调用点 `:1109` / `:1175` / `:2211`；两个 HashMap 字段 `:463` / `:398` 无误 | 函数行改为真实声明行并同时标出 `glIsTexture` 行；补钩子的定义与 3 个调用行 |
| ~~G-4b~~ | **撤回本轮初判**：我一度认为「正文别处存在 `:1111/:1177` 旧值」需要订正 | grep 全文：文档里根本没有 `:1111` / `:1177` 两个值 —— 那是核对脚本按「最近文件名」串档产生的假警报（同类还有把 `HighwayRenderer.kt:166-171`、`e52-progress.md:543/909`、`LighthouseGlScene.kt:1415` 误判成 HighwayGlScene/HighwayGlsl） | **不改**（原文带文件名，无误）；假警报在此留痕，不改正文 |
| G-5 | C5 的 `check(subCells == res)` 写成 `:4641` | `:4640` 才是 `check`，`:4641` 是错误消息串；函数 `rebuildFarIndices` @ `:4633` | §5 与 §12.6 两处改 `:4640` 并补函数行 |
| G-6 | D3 卡用 `instanceCount` 指代每帧实例数 | 源码形参是 `drawVegInstances(p, buffer, **count**)`（`:3956`），实参字段是 `vegTree/Grass/BushCount`（`:590-592`，赋值 `:3739-3741`）；仓库里没有 `instanceCount` 这个符号 | 两处措辞改为真实符号名，避免施工时找不存在的东西 |
| G-7 | §7 未写收口版本号（v2.40.6 只落在文件头） | `app/build.gradle.kts:285-286` 现为 246 / 2.40.6（main + 私有分支两份已同步、逐字节一致） | §7 顶部补「M0–M5 随 v2.40.6 收口；批次内小修复不另升号」 |

**✅ 本轮复核为正确（列出扫描范围，免得重复怀疑）**

* **18 处 `glDraw*` 总数**：脚本反查全文件仅 `:403` 一处额外命中，且那是注释里的 `glDrawArrays(GL_POINTS…)` ⇒ 真实调用 **18 处**，文档总数无误、无遗漏。
* **§12.2 A1**：`bindTexture :4995` 体内确有 `glGetUniformLocation(terrainProgram, name)`；10 个调用点 `:4756-4765`；`TerrainProg.samplerLoc` 声明 `:732`、现仅 planet 分支填值 `:5347-5351` ⇒ 「复用现成表、10 个调用点不动」的改法成立。
* **§12.2 A4**：`logFrameStats :1746`、`abOnFrame :1800`（`abNextReadNs = now + 1_000_000_000L` 在体内）、`HITCH_FRAME_MS = 20.0` 在 `:6001` ✓。
* **§12.3 B1**：`packInstances :3803`、`HighwayTextures.NOISE = "crossfade_fine.jpg" :407`、草顶点 4 处 `texture(uNoiseMap…)` 在 `HighwayGlsl.kt:4258/4263/4268/4319/4344/4349/4376` ✓。
* **§2.2 / §2.3**：`FAR_SLOT_COUNT = 9`（`:5938`）、`NEAR_CELL_RADIUS = 5`（`:5789`）、`NEAR_PREFETCH_PER_FRAME = 2`（`:5816`）、`NEAR_BUILD_PER_FRAME = 4`（`:5872`）、`VEG_PACK_BUDGET_MS = 80L`（`:5901`）、单格 23 ms 出处（`:4045`）、冷启动 7718 ms（`:4132`）✓。
* **§12.5 E2**：`applyRenderScale :190` / `applySurfaceSize :287` / `MIN_RENDER_SCALE = 0.1f :792`（确实低于 0.18，无需放宽）✓；`sceneStatsJson :355` 无调用方 ✓（F-1 结论仍成立）。
* **§12.6 C 卡位号**：`e52_cond` 定义 `1`=C3 / `2`=C4 / `4`=C5，与三张卡里的 `cond & 1/2/4`、附录 D 的 `e52_cond 1 / 2 / 4` 一致 ✓。
* **`farRes` 三档保真 70 + `HIGH/MEDIUM res` 保真**的既有裁决（`HighwayQualityTier.kt:126-131`）与 C1 否决口径一致 ✓。
* **文档内 `:数字` 的其他可疑项**经复核为**串档假警报**（脚本按"最近文件名"归属，把 `HighwayRenderer.kt:166-171`、`e52-progress.md:543/909`、`LighthouseGlScene.kt:1415` 误判成 HighwayGlScene/HighwayGlsl）⇒ 原文带文件名，无误。

**校验**：`check_docs_links.py` 退出码 0（死链 0）；`sync_private_overlay.py --check` 退出码 0；`git diff --check` 无空白错误。
**仍未核（保持「待实测」）**：附录 D 全部数字、`glFenceSync` 探针（代码已落码 S2；真机数字待实测）、E2「`setFixedSize` 后 GL 对象是否存活」（代码已落码 `5cd3668`；需真机确认）、`HighwayDamp` 逐 float 等值性。

---

## 附录 H · 进度回填与真机实测记录（v1.9，2026-12-25）

> 本轮只回填进度与实测，不改 §1–§12 的施工卡与裁决。数字全部来自既有日志/工作日志（出处随文），没测的保持「待实测」。

### H.1 提交链（`feat/e51-private`，均未 push / tag）

| 阶段 | 提交 | 日期 |
|---|---|---|
| 批 0+1（S1–S3 / A1 / A3 / A4 / A7） | `149a5cc` | 12-23 17:29 |
| A2 + A8 | `984ee89` | 12-23 18:04 |
| 版本号 v2.40.6 / 246 | `94027a2` | 12-23 17:29 |
| 批 2（A5 / A6） | `192b154` | 12-24 00:07 |
| 批 3（D1 / D2） | `3ec2051` | 12-24 09:59 |
| 批 4（B1 / C2） | `2ae2948` | 12-24 11:47 |
| 批 5（D3 / D4 退路 / D5） | `a5eaef4` | 12-24 15:05 |
| 批 6（E2 / E0） | `5cd3668` | 12-24 15:57 |
| 代码审阅修复 第 1 轮 | `fe4d8c3` | 12-24 17:32 |
| 第 1 轮残余小点 | `56711a8` | 12-24 18:14 |
| 代码审阅修复 第 2 轮 | `386e543` | 12-24 21:16 |
| 代码审阅修复 第 3 轮（墙批恒空 + 5 项 Low） | `3a8b902` | 12-24 21:56 |
| 电视真机根因修复 A（干净帧闸 + FAR 免饿死） | `481c2a5` | 12-24 23:36 |
| 电视真机根因修复 B（分组优先队列 + 稳态零重活） | `a6ca5b9` | 12-25 08:14 |
| 手机真机根因修复（远景格坐标写回 + 冷启动宽限） | `168f1a0` | 12-25 15:17 |

main 侧文档：`4e10cce`（§10.484，批 0–6）→ `7df3dbf`（第三轮审阅修复记录 + 审查报告归档）→ `74f58c9`（CHANGELOG 补记地形/误降档修复）→ `9af4b0f`（归档 `docs/archive/e52-highway-terrain-drain-fix.md`）；私有分支文档同步 `cb14ae0`。覆盖层 `sync_private_overlay.py --check` 漂移 0。

### H.2 电视实测（创维 9R54_G8S，2026-12-24 23:11，批 0–6 + `3a8b902` 之后）

日志：`logs_temp/tv_highway_full.txt`（214 行）。**这是修复前基线，不是达标记录。**

| 指标 | 实测 |
|---|---|
| `stats`（7 条） | **fps 7.77–11.11**；`frameMsAvg` 90.0–128.8；`frameMsP95` 111.8–142.9；`viewport 768x432` |
| `frame stats`（3 条，240 帧窗） | `avg 127.9 → 98.4 → 93.0 ms`；`max 3167.0 → 2215.9 → 178.0 ms`；`hitches=240`；`cpuMs 56.9 → 44.2 → 41.6`；`gpuMs=-1.0`（未开逐 pass 探针，GPU 侧未量） |
| `scene stats`（7 条） | `drawCalls 20–21` · `modelPlacements 104` · `wallMeshes 2` · `signs 41` · `corridorSlots 245–310` · `terrainCells 124` · `terrainVerts 98.1k–106.0k` · `vegGrass 4372–9380` · `vegBush 13–50` · **`vegTree 0`（7 条全 0）** · `cpuMs 36.0–54.1` |
| `terrain rebuilt` | **27–102 ms**（`nearBuild 1–15 ms` / `corridor 16–63 ms` / `veg 1–14 ms`） |
| `hitch`（27 条） | `frameMs 59.7–143.7`；`phasesMs` 第 2 项（`PHASE_MESH`）**30–61 ms**，其余相位合计 < 2 ms |
| `E52 adaptive` | **0 条**（干净帧闸当时锁死，见 H.4） |

**结论**：批 0–6 落地后电视仍 7.77–11.11 fps（远未达 30 fps），并伴随远景地形不全、道路旁山体斜面残留/破洞 ⇒ 进真机根因修复（H.4）。

**待复测观察**：`vegTree=0`（7 条 `scene stats` 全是 0，草 / 灌木正常，手机侧树正常）—— 是 HILLS 该路段本无树，还是电视上树槽位未上传，下次电视复测时一并看。

### H.3 手机实测（小米 22081212C / Android 13 / Adreno 730，2026-12-25，`168f1a0` 后）

- 默认自适应：`E52 adaptive: level 0 steady (meanMs=16.4)`，**59.6 fps**；`terrainCells=130`、`corridorSlots≈350`、草 ~10000、树 / 灌木正常；无山体盖路、无天空穿地（截图 `logs_temp/hw_adapt_final.png`）。
- 模拟低性能电视钉档（`debug + release key`）：`nasmusic_e52_level 5` + `nasmusic_tier low` ⇒ 0.25 / feat=0，画面正常 **50.3 fps**；`nasmusic_e52_cond 2` + `level 8` ⇒ 0.18 / feat=0，画面正常 **62.5 fps**；`level 8` + `tier low` 陡坡段远景洞边界有低分辨率方块接缝（LOW 档固有精度差，非本轮修复引入）。
- 12-25 release 包（60,732,177 B，v2.40.6 / 246）覆盖安装：旷野公路 **121.2 fps**、`frame stats avg=8.4 max=18.0 hitches=0`、无降档（截图 `logs_temp/hw_rel_ok_small.jpg`）。

### H.4 真机根因修复（电视一轮 `481c2a5` / `a6ca5b9`，手机一轮 `168f1a0`）

| 轮 | 提交 | 改了什么 | 依据 |
|---|---|---|---|
| 1 | `481c2a5` | 删掉自适应的 `meshMs < MESH_CLEAN_MS` 干净帧闸，只留 `lastVegMs < VEG_CLEAN_MS` + `bootStage == BOOT_DONE` + 未钉档 —— D1 worker 后 `PHASE_MESH` 稳态 30–100 ms（槽维护 / 索引重建 / 隐式同步）⇒ 闸恒假 ⇒ `adaptive.onFrame()` 一次都不调（= 电视日志 `E52 adaptive` 0 条）；`HighwayCellBuildWorkers` 把 `FAR` 提最高优先组 + 完成件淘汰不丢 FAR（`a6ca5b9` 又改成分组优先组） | 电视仍 7.77–11.11 fps + `E52 adaptive` 0 条 ⇒ 自适应形同虚设 |
| 2 | `a6ca5b9` | `done` 完成件队列改 `submittedNs` 升序（先提交先出）；显式优先组 `GROUP_FAR_WINDOW 0 < GROUP_NEAR 1 < GROUP_CORRIDOR 2 < GROUP_NEAR_PREFETCH 3 < GROUP_FAR_PREFETCH 4`（远景预取降到最低）；`drainWorkerResults` 每帧一次且提到提前返回之前；`rebuildFarIndices` 加脏判据（稳态不再每帧重建索引 + 传 ~0.5 MB）；`snapshotNodes` / `collectVegetationKeys` 缓存；`syncCorridorSlots` 判据；钉档回调 `onAdaptiveRenderScale` | 电视仍 ~10 fps + 远景空洞（`technical-overview.md` §10.486） |
| 3 | `168f1a0` | `buildFarCell` 补写 `cellX / cellZ / res`（车辆 `buildNearCell` 有、远景漏传 ⇒ 默认 0/0，`drainWorkerResults` 按 `cellKey(0,0)` 分拣 ⇒ 远景件全落 `farCellCache[(0,0)]`，3×3 远景窗 8/9 永远缺格、组 0 FAR 重提风暴把 NEAR/CORRIDOR 饿死）；冷启动宽限 `ADAPTIVE_BOOT_GRACE_MS = 25_000L`（仅 `BOOT_WORLD → BOOT_DONE` 设，宽限内不喂自适应、到期 `restartWindow(WARM_UP_FRAMES)`） | 手机诊断 `drained=N1/C0/F637` 而 `cache=N0/C0/F1`、`inflight` 涨到 1132；默认自适应下仍有一次 `level 0 -> 1 (meanMs=23.1)`。详见 `docs/archive/e52-highway-terrain-drain-fix.md` |

> 干净帧判据一路变过：`3a8b902`（L01/L05）把判据从 `phaseNs[PHASE_VEG]` 改为 `lastVegMs` 并排除 boot 帧 → `481c2a5` 删掉 `mesh` 相位闸（只留 `lastVegMs`）→ `168f1a0` 加冷启动宽限。与 E0 施工卡（§12.5 第 1 步）的写法已有出入，**以代码为准**（`lastVegMs < VEG_CLEAN_MS` + `BOOT_DONE` + 冷启动宽限）。

### H.5 门禁与验证（各轮）

| 轮次 | 验证 |
|---|---|
| 批 0–6（批 6 落地时） | 定向门禁 62 类 456 例 0 失败（3 skipped）；GLSL 13 文件逐字一致 RC=0 |
| 审阅第 1 轮（`fe4d8c3` / `56711a8`） | 定向门禁 9 类 BUILD SUCCESSFUL（首跑 75 例 1 败为新增断言自身写错，已修后全绿） |
| 审阅第 2 轮（`386e543`） | 定向门禁 5 类 43 例 0 失败 |
| 审阅第 3 轮（`3a8b902`） | 未在本机跑 Gradle（由所有者执行） |
| 真机根因 `a6ca5b9` | 私有 `highway.*` **67 套件 / 505 例 / 0 失败 / 3 跳过**（BUILD SUCCESSFUL in 2m 6s） |
| 真机根因 `168f1a0` | 三组门禁（`PerfBudget` / `AdaptiveQuality` / `CellWorkerParity`）**38 例 0 失败** |
| 收尾 | `scripts/kotlin_comment_balance.py` 退出 0；`sync_private_overlay.py --check` 0 漂移；`check_doc_parity.py --check` 0 差异；`check_docs_links.py` 退出 0 |

### H.6 仍然待办 / 未做（不预填通过）

1. **电视目标机复测**：`481c2a5` / `a6ca5b9` / `168f1a0` 之后未上电视；§1.2 的 tv 判据（`fps ≥ 30`、`p95 ≤ 40`、`avg ≤ 33.3 ms`）**未达标也未复测**。
2. **附录 D 的 M0 AB 基线表**仍空（未跑 `hw_mask` 6 档 AB，改走「落码后直接上电视」路线）。
3. **C3（弱档地形着色器）/ C5（farRes 70→35）未写码**；C4 已落码默认关，手机钉档已验画面、电视未量收益。
4. **D4 上 worker 未做**（`VEG_PACK_BUDGET_MS = 4 ms` 退路仍留在 GL 线程）。
5. **30 min soak**（不 OOM / 帧率不滑坡）未做。
6. **E2 的「`setFixedSize` 后 GL 对象存活」**只在手机（Adreno 730）验过，PowerVR 电视待确认。
7. 电视日志 `vegTree=0` 待复测确认（见 H.2）。
