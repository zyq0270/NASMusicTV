# E58「午夜窗雨」频谱效果落地

> **✅ 已定稿并归档（2026-12-11 11:51）**
>
> 所有者真机复测通过，三项问题全部闭环：① 雨滴外圈黑边；② 播放一段时间后效果区全黑
> （`ArrayIndexOutOfBoundsException: length=900; index=900`，雨滴池 `order` 重复入列）；
> ③ 切歌必换场景 + 换场景时雾面 / 水珠层 / 雨滴池重置。
>
> **最终产物**：`app/build/outputs/apk/release/NASMusicTV-release-v2-39-48.apk`
> （`versionCode 233` / `versionName 2.39.48`，58,884,015 B，2026-12-11 11:56 重编）。
> 版本号口径：均属同功能问题修复，**不升号**（所有者 2026-12-06 明示）。
>
> 本文件与方案、原型一并归档至 `docs/archive/`，**不再维护**；实现与验证口径以
> `docs/technical-overview.md` §10.458 + 本文件为准。

## 任务要求

### 用户原始 QUERY

> "D:\hxzhang\MyGithubSoftware\NasAudio\NASMusicTV\docs\Midnight Window — rain on glass.html"
> "D:\hxzhang\MyGithubSoftware\NasAudio\NASMusicTV\docs\午夜窗雨频谱效果开发方案.md"

> 直接进行开发

### 明确调整

- 2026-12-10 22:50：用户要求「直接进行开发」——即按 `docs/archive/午夜窗雨频谱效果开发方案.md` 落地源码，取代方案文档中 R4「只编方案」的本轮限制。
- 2026-12-11 09:58：用户四项追加要求——① 同步私有分支后本地提交；② 提升版本号；③ 完善 CHANGELOG；④ 编译 release。

### 需求清单

- r1（must，content_quality）：按方案实现 E58 视觉效果，视觉忠于原型 `docs/archive/Midnight Window — rain on glass.html`；数值层常量/公式/序列与原型一致，形态层分层/配色/构图/雨滴形态一致；不比逐像素。
- r2（must，content_quality）：是「频谱效果」——由 `AudioFrame` 驱动雨强/闪电/光斑；静音时音频调制项归零、画面回落原型默认基线；场景由 `ctx.songId` 决定且不受音频影响。
- r3（must，delivery）：不污染既有架构——不动 `VisualizerStage`、不改 `RenderContext.update()` 签名、不新增权限与依赖、`EffectFurniture` 保持默认；不移植 WebAudio 雨声、不移植 HTML/CSS UI、不做遥控器/手机端交互（D2=A / D4=A）。
- r4（must，delivery）：技术路线为原生 Canvas 2D（`DrawScope.nativeCanvas` + 离屏 Bitmap 合成），不用 WebView/WebGL/GLSurfaceView。
- r5（must，delivery）：编号 E58 / `ordinalLabel="58"` 接入设置与渲染器工厂，三档画质可选，`Tier.ADV` 且 `needsParticleBudget=false`。
- r6（must，delivery）：达成方案 §10 的验收门禁（常量/公式对拍、静音锚、场景切换门禁、既有门禁测试不回归）；编译与单测通过。
- r7（must，delivery，2026-12-11 新增）：**同步私有分支** —— 在 `feat/e51-private` 上补上 E58 的工厂分支，使 `PrivateOverlayDriftGateTest` 转绿。
- r8（must，delivery，2026-12-11 新增）：**本地提交** —— 在 `main` 上提交本轮改动（仅本地，⛔ 不 push）。
- r9（must，delivery，2026-12-11 新增）：**提升版本号** —— 新增效果按 patch 递增：`versionName 2.39.47 → 2.39.48`、`versionCode 232 → 233`。
- r10（must，delivery，2026-12-11 新增）：**完善 CHANGELOG** —— `[Unreleased]` 提升为 `[v2.39.48] - 2026-12-11`，含 Added / Changed 两类。
- r11（must，delivery，2026-12-11 新增）：**编译 release** —— `:app:assembleRelease` 产出可分发 APK。

## 环境理解

- 工程：NASMusicTV（Android TV，Kotlin + Compose for TV），路径 `D:\hxzhang\MyGithubSoftware\NasAudio\NASMusicTV`，分支 `main`，`versionCode=232` / `versionName=2.39.47`。
- 落点约定：`app/src/main/java/com/nasmusic/tv/visualizer/rain/`（新增包，与 `lighthouse/` 同构）；该目录当前不存在。
- 原型本体仅第 1–843 行为应用代码，第 844 行起为浏览器翻译插件注入内容，不解析。

## 规划及进度

### 当前计划

- [x] 精读方案全文（368 行）与原型本体（1–843 行），提取常量/公式/序列
- [x] 摸清既有接线点（工厂 / RenderContext / RendererFx / AppSettings / 门禁测试）
- [x] P0–P6：常量 / PRNG / 物理 / 场景烘焙 / 离屏合成 / 渲染器 + 三档质量表（10 个源文件）
- [x] 测试：golden 物理对拍、M1–M5 与 A-0 静音锚、档位常量自证、D3=B 场景切换
- [x] 编译 + 单测 + 既有门禁回归（3862 例）/ 漂移门禁（sync 0 漂移后转绿）
- [x] 升版本号 2.39.47 → 2.39.48（versionCode 232 → 233）
- [x] CHANGELOG `[Unreleased]` → `[v2.39.48] - 2026-12-11`（Added / Changed）
- [x] main 本地提交 `910f2e2`（仅本地，未 push）；私有分支提交 `ece8b59`
- [x] release 编译：`NASMusicTV-release-v2-39-48.apk`（versionCode 233 / versionName 2.39.48）

### 2026-12-11 10:34 真机反馈修复

用户上报两现象：① 雨滴精灵四周有**黑色方块边**（未透明）；② 播放一段时间后**效果区全黑**（界面正常）。

- **① 黑边**：`RainSprites.dropSprite` 的 ①②③ 原先用 `drawRect(full, paint)` 铺满 96×96，靠最后一步 `DST_IN` 圆形遮罩清圆外；
  缩放（96 → 几像素）后抗锯齿边缘残留 ⇒ 圆外留一圈半透明黑。现改为 `drawCircle(r, r, r, paint)`
  （与原型「先 `clip` 圆再画」等价），从源头限制在圆内，遮罩仅作兜底。
- **② 全黑**：`RainLayers.ready` 若在重建中途失败会停在 `false`，而 `RainOnGlassRenderer` 的 `booted=true`
  且尺寸未变 ⇒ 不再进 `resize` 分支 ⇒ **永久全黑、不自愈**。两条加固：
  ① `drawContent` 里 `if (booted && !layers.ready) { booted=false; seeded=false }` 强制重建；
  ② `RainLayers.renderView` 缺层时**降级绘制**（`bg` 缺失画黑底、`fogComp` / `beads` 单独可选），不再整帧 `return`。
- 待真机复核（JVM 层只能验证编译与既有门禁，复现需电视）。

### 2026-12-11 11:30 黑屏根因：雨滴池 `order` 越界（真机取证）

上节两项修复后：**雨滴黑边已解决**，但播一段时间仍**效果区全黑**（界面、歌词、fps 119 均正常）。

**取证方式**：`./gradlew :app:assembleDebug "-Pdebug.releaseSigning=true"`（本次新增开关：debug 变体改用
release 签名 ⇒ 不卸载、不丢数据即可覆盖设备上已装的 release 包，且仍 `isDebuggable`，堆栈带行号），
`adb install -r` + 后台 `adb logcat -v threadtime -b main,system,crash`。

**日志证据**（`rain_black.log`，2026-12-11 11:21:50）：

```
W VisualizerStage: renderer draw failed, skipped frame: RainOnGlassRenderer
W VisualizerStage: java.lang.ArrayIndexOutOfBoundsException: length=900; index=900
    at com.nasmusic.tv.visualizer.rain.RainDrops.spawn(RainDrops.kt:67)
    at com.nasmusic.tv.visualizer.rain.RainPhysics.addRain(RainPhysics.kt:138)
    at com.nasmusic.tv.visualizer.rain.RainOnGlassRenderer.drawContent(RainOnGlassRenderer.kt:193)
```

无 `FATAL`、无 EGL/GL 错误、无 OOM；进程 CPU 107%、`gfxinfo` 仍在出帧 ⇒ **不是崩溃，是每帧被跳过**。

**根因链**：`RainPhysics.wipe` / `runSweep`（`RainPhysics.kt:272`）在 `updateDrops` 末尾 `compact()`
**之后**才把雨滴标 `dead`，该死槽仍留在 `order` 里；下一帧 `addRain → spawn` 复用该槽时无条件
`order[size++] = slot` ⇒ 同一槽在 `order` 里出现**两次**，而 `compact()` 只筛 `dead`、**不去重**
⇒ `size` 虚高（> 活跃槽数），最终写 `order[900]` 越界；越界那一步 `size` 已自增到 901，
**此后每帧都抛** ⇒ 宿主每帧 `catch` 跳过 ⇒ 效果区永久黑（`renderFps` 一路 0.0）。

**修复（三处 + 一个测试）**：

1. `RainDrops` 加 `orderPos: IntArray`（槽 → `order` 内下标，`-1` = 不在列）⇒ 一个槽**只占一列**；
   `compact()` / `reset()` 同步维护。这是根因修复（去重）。
2. `spawn` 加**容量硬守卫**：`size >= cap` 时先 `compact()`，仍满则返回 `-1`（与原型「池满返回 null」一致）。
3. `RainOnGlassRenderer.drawContent` 对 `addRain / updateDrops` 兜一层 `try/catch`
   ⇒ `physics.reset()` + `seeded = false` 于下一帧重播种，日志只打一次。
   理由：宿主对单帧异常只「跳过该帧」、**没有自愈**，内部状态一脏就永久黑；这是第二重保险。
4. 新增 `RainDropsPoolTest`（4 例）：满池返回 `-1` 不越界、未压实前复用死槽不重复入列、
   压实后入列与下标一致、2 万步随机「标死 / 压实 / 生成」后 `size ≤ cap` 且 `order` 无重复槽。

**版本与交付**：属同一问题修复，**版本号仍 2.39.48 / versionCode 233**（所有者口径）。
11:28 重编 debug（release 签名）并覆盖安装（pid 1798）待真机复测；release 包待复测通过后重出。

### 2026-12-11 11:45 场景切换口径变更：切歌必换（所有者裁决）

真机反馈：「效果一直开着、自动换歌后场景没变」。不是链路断了，而是原口径
`target = hash(songId) and 1`（方案 §四 D3=B 的稳定哈希低位）⇒ 任意两首歌有 50% 概率落在同一场景。
所有者裁决：**改成一换歌就换场景、不用哈希**，并且「以后还要增加其他场景」。

- `RainScene`：场景表数组化（`sets` + `bokehOf`），新增 `COUNT`（新增场景的三处登记点写在 KDoc 里）；
  选择改为**轮转** `to = (to + 1) % COUNT`。⚠️ 基准必须是 `to`：连续快速切歌时 `mix` 还没推进，
  若拿「视觉主导场景」当基准会算出同一个目标 ⇒ 切歌却不换场景（单测抓到）。
  `from` / `to` / `mix` 语义改为「交叉淡化进度 0..1」；新增 `epoch`（每次真正切换 +1）供渲染器做一次性重置；
  `lastIndex` 放 companion ⇒ 退出效果再进保持同一场景。
- `RainLayers`：`baseCity` / `baseForest` → `bases: Array<Bitmap?>`（按 `COUNT` 自动跟上张数）；
  `renderBackground` 按 `from` / `to` 交叉（稳态只画一张）；新增 `resetForScene()`。
- **雾面重置**（用户点名要求）：`resetForScene()` 把雾遮罩整层回到 `FOG_INIT_ALPHA`、水珠层清空、
  立即重合成 `fogComp` ⇒ 切换后第一帧就是新场景的「满雾」，不残留旧场景的雾浓度与雨滴挖洞。
  ⛔ 不碰全局时钟与音频调制；必须在**切换那一帧**调一次（按 `epoch` 判断），不能每帧调。
- `RainOnGlassRenderer`：`epoch` 变化时 `layers.resetForScene()` + `physics.reset()`（旧场景的雨滴不带进新场景）。
- 测试：`RainSceneSwitchTest` 重写为 7 例（换歌必换、同歌幂等、停播保持、`mix` 速率与收敛、`epoch` 递增、
  `snapToTarget`、源码不得再出现 `h and 1` 且渲染器必须调 `resetForScene` / `physics.reset`）。

**已闭环（2026-12-11 11:51 所有者真机确认）**：每次换歌都换场景、雾面干净切换、无黑屏。

### 未解决项与下一步

- ✅（2026-12-11 已闭环）r7 同步：`feat/e51-private` 提交 `ece8b59`（E58 源码 + 工厂分支 + 枚举 + 中英显示名），`python scripts/sync_private_overlay.py --check` 报**漂移 0 处**，`PrivateOverlayDriftGateTest` 转绿。
- **原唯一已知红**：`PrivateOverlayDriftGateTest > 覆盖层与隐藏分支源码不得漂移`。
  - 原因：本机私有覆盖层（`app/src/e51-overlay/`，gitignored）在 `main` 上被挂成额外源目录，
    编译的是覆盖层那份 `VisualizerRendererFactory.kt`。新增枚举后覆盖层若不补 `RAIN_ON_GLASS` 分支，
    本地构建直接因 `when` 不穷尽而失败（实测），故已同步补上；此后它与 `feat/e51-private` 的源码产生**有意漂移**。
  - 影响：仅本地构建层，不影响仓库代码、CI 与运行时行为。
  - 修法（方案 §九 #4 的既定流程）：在 `feat/e51-private` 上补同样两行（import + when 分支），
    再跑 `python scripts/sync_private_overlay.py`，本门禁即绿。本任务未改动用户私有分支。

## 关键证据及证据分析

- **编译**：`./gradlew :app:compileDebugKotlin` → BUILD SUCCESSFUL。
- **新增门禁**：`com.nasmusic.tv.visualizer.rain.*`（4 个测试类、20 例）全绿。
  - `RainPhysicsGoldenTest`：`scripts/e58_rain_golden.js` 用 node+vm 原文抽取原型 IIFE（120–840 行）
    生成 `app/src/test/resources/rain_golden.txt`（61 快照 × 600 帧），Kotlin 侧逐值 1e-6 一致；
    含换种子必分叉的负向自证与 mulberry32 同序列断言。
- **既有门禁**：`VisualizerThemeTest` / `VisualizerThemeStringsGateTest` / `ParticleBudgetGateTest` /
  `StarrySkyTest` / `FxCoverageScanTest` / `EffectFurnitureGateTest` / `VisualizerStageThemeAgnosticGateTest` /
  `PhotoTransitionClipGateTest` 全绿。
- **全量回归**：3862 例，1 失败（私有覆盖层漂移，随后已闭环），1 skipped。
- **提交**：`main 910f2e2`（28 files, +9007/-14）；`feat/e51-private ece8b59`（22 files, +3205/-11）。
- **定稿提交（2026-12-11 11:58）**：`main 3778fdf`（三项真机问题闭环 + 场景口径变更 + 文档归档，
  17 files / +568 −113）；`feat/e51-private adfa5bc`（docs 归档同步）；
  `python scripts/check_doc_parity.py --check` → 白名单外**零差异**；
  `rain.*` + 全部 `*GateTest` 复跑 → BUILD SUCCESSFUL（含 `DocParityGateTest`、`PrivateOverlayDriftGateTest`）。
- **覆盖层同步**：`python scripts/sync_private_overlay.py --check` → 「漂移 0 处」；`PrivateOverlayDriftGateTest` BUILD SUCCESSFUL。
- **release 产物**：`app/build/outputs/apk/release/NASMusicTV-release-v2-39-48.apk`；
  首版 10:15（58,882,865 B）→ 11:04 含黑边/全黑修复重编（58,882,802 B）→
  **11:56 定稿版（58,884,015 B）**含切歌必换场景 + 雾面重置，同名覆盖；
  `output-metadata.json` 与 `aapt2 dump badging` 双向核对：`versionCode=233`、`versionName=2.39.48`、
  `package=com.nasmusic.tv`、`minSdk=22`、`targetSdk=34`。
- **电视推送（2026-12-11 12:33）**：`adb connect 192.168.0.114:5555`（创维 9R54_G8S / `armeabi-v7a`）
  → `install -r` 成功：`2.39.47 (232)` → `2.39.48 (233)`，`lastUpdateTime=2026-12-11 12:33:37`。
  按所有者口径**不启动** App，电视端画面 / 交互验收由所有者本人进行。
- 备注：首次 `assembleRelease` 调用因 sandbox 协议中断（未产出）⇒ 先核对产物目录（仍只有 v2-39-47）
  确认未生效后重跑，第二次 BUILD SUCCESSFUL。11:00 重构修复版时 `:app:packageRelease` 抛
  `java.lang.OutOfMemoryError`（Gradle daemon 堆耗尽），`./gradlew --stop` 重启守护进程后重跑成功。

## 工具使用与问题反馈

- `PorterDuffXferMode` / `setXferMode` 是**错误拼写**：Android 实际为 `PorterDuffXfermode` / `setXfermode`
  （SDK 34 的 `android.jar` 已逐字节核对）。
- `RadialGradient` **没有带 `Matrix` 的重载**（只有 `SweepGradient` 有）⇒ 雨滴底部反光用同心近似
  （中心差 0.12R ≈ 6 px）。
- `Canvas.clipPath` 属 `PhotoTransitionClipGateTest` 的 API 22 hwui SIGSEGV 红线 ⇒ 首版在
  `RainSprites.dropSprite` 里用它被门禁抓到（全量回归第 2 个失败），已改为 **DST_IN 圆形遮罩**，语义等价。
- golden 首版用 `toInt()` 取预热滴数，与原型 `for (i < 130*area+30)` 的**小数上界**差 1 次循环，
  导致整条随机流错位（活跃滴数 349 vs 354）⇒ 改 `ceil` 后完全对齐。

## 中间产物与文档

- 方案：`docs/archive/午夜窗雨频谱效果开发方案.md`（368 行，v1.0）
- 原型：`docs/archive/Midnight Window — rain on glass.html`（141 KB / 5283 行，本体 1–843）