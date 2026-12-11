# E58「午夜窗雨」频谱效果落地

## 任务要求

### 用户原始 QUERY

> "D:\hxzhang\MyGithubSoftware\NasAudio\NASMusicTV\docs\Midnight Window — rain on glass.html"
> "D:\hxzhang\MyGithubSoftware\NasAudio\NASMusicTV\docs\午夜窗雨频谱效果开发方案.md"

> 直接进行开发

### 明确调整

- 2026-12-10 22:50：用户要求「直接进行开发」——即按 `docs/午夜窗雨频谱效果开发方案.md` 落地源码，取代方案文档中 R4「只编方案」的本轮限制。
- 2026-12-11 09:58：用户四项追加要求——① 同步私有分支后本地提交；② 提升版本号；③ 完善 CHANGELOG；④ 编译 release。

### 需求清单

- r1（must，content_quality）：按方案实现 E58 视觉效果，视觉忠于原型 `docs/Midnight Window — rain on glass.html`；数值层常量/公式/序列与原型一致，形态层分层/配色/构图/雨滴形态一致；不比逐像素。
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
- [x] 编译 + 单测 + 既有门禁回归（3862 例，仅 1 例已知红，见「未解决项」）

### 未解决项与下一步

- （2026-12-11 处理中）r7 同步：覆盖层已带 E58 分支，`feat/e51-private` 尚未提交 ⇒ 正按“私有分支补同一文件 → 跑 `sync_private_overlay.py`”推进。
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
- **全量回归**：3862 例，1 失败（即上面的私有覆盖层漂移），1 skipped。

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

- 方案：`docs/午夜窗雨频谱效果开发方案.md`（368 行，v1.0）
- 原型：`docs/Midnight Window — rain on glass.html`（141 KB / 5283 行，本体 1–843）