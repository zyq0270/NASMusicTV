# E58「樱花幻境」开发方案 —— sakura-fantasy 一比一移植

> **版本**：v3.3 归档版（2026-12-07 所有者裁决放弃，见状态行；v3.2 新增 **§8.1 APK 增量预算**（+38–48 / +60–78 / +90–105MB 三档，取代旧估 +30–40MB）；v3.1 §八补资产格式速览表；v3.0 可开发化：新增 **§9.6 防黑块专项**（E57 NaN 教训）/ 规格数据拆至附录 / 俳句英文版直接复用上游 / bloom 链分辨率修正；v2.2 文案双语口径；v2.1 二轮审阅修订；v2.0 一轮修订；v1.0 初稿）
> **上游**：[sakura-fantasy-main](file:///D:/hxzhang/MyGithubSoftware/sakura-fantasy-main)（桜幻想，Sakura Fantasy）
> **效果编号**：`"58"`（E57「灯塔」占 `"57"`）
> **状态**：⛔ **已放弃**（所有者 2026-12-07 裁决：APK 增量超预算 —— §8.1 预算推荐中档 +60–78MB / 总量 128–146MB 不可接受）—— 归档留档，⛔ 不得据此开工；规格数据见同目录 `e58-sakura-spec-appendix.md`。

---

## 一、目标与口径（所有者裁决，2026-12-07）

1. **一比一复刻**：上游的几何、着色器数学、资产、时序、关键帧**逐字移植**，不引入自创分层 / 替代路径 / 简化变体。
2. **外语文案本地化为中英双语**（裁决修订 2026-12-07）：效果内所有日文 / 英文 UI 字符串、地名、**28 首俳句**、注释一律翻译，
   **按软件语言选择展示**（默认中文 + `values-en` 英文，同主题显示名既有口径）；
   **几何 / 着色器 / 数学 / 时序数值不变**。⛔ 上游原项目不动。
3. **文字层完整移植**（裁决：是）—— 标题卡、7 地名 × 4 季共 28 首俳句 + 歌人署名 + 印章、地点字幕、季卡、时钟。
   俳句译为**中英双语**，按软件语言选择展示（§六）。
4. **场景组合切换参照 E52「旷野公路」**：上下键循环切换 **季节 × 天气 × 地点** 全维度组合；
   **切地点需重流世界** ⇒ 走「淡出 → 进度 → 淡入」长过渡（允许数秒），⛔ 不承诺秒切（§四）。
5. **⭐ 首要目标：保证效果**（所有者 2026-12-07 裁决）：**视觉还原质量（1:1）优先于性能**。
   性能预算与自适应（§九）是**护栏不是目标**：砍光步 / 假效果 / 可感知画质劣化都不可接受；
   降级只在真跑不动时兜底（§十），且先降采样 / 降 MSAA，不动观感结构。参照 E57「观感优先」先例。
6. **音频反应是净新增**：上游**没有任何频谱反应层**（生成式音乐，grep `analyser|FFT|spectrum` = 0 命中）⇒
   移植时新建，数据源复用本仓 `AudioFrame`（§五）。
7. **防黑块是继承性硬规则**（所有者 2026-12-07 点名）：E57 灯塔的黑块问题（NaN × bloom 泛化）在 E58 的同款
   风险组合（水面高光瓣 + 夜景灯笼/烟花闪点 + 13-tap bloom）必然再现 ⇒ 按灯塔四条硬规则从第一天预防（§9.6）。

## 二、上游项目画像（调研修正值）

| 维度 | 事实 |
|---|---|
| 内容 | 屋形船漂流日本河谷，**7 处地点**（`layout.js:168-176`）自动旅程经过 + 四季 + 时辰光照 + **5 天气**（`environment.js:17-23`）、生成式 koto/shakuhachi/shō 配乐、**文字层**（标题卡/俳句/季卡/时钟） |
| 技术栈 | 纯 JS 模块 ~10k 行，three.js **r186（仅 WebGL2）**，手写多 pass 管线，无引擎无框架 |
| 渲染管线 | 阴影(2048² PCF) → 平面反射(半分辨率 + 斜裁) → 不透明场景(**HDR half-float，仅 `rtOpaque` 开 MSAA**：`pipeline.js:27` `samples:4`、`:51` dpr≥1.5?2:4；`rtMain` 无 MSAA) → 色彩+深度拷贝 → 水面 → 透明 FX → 后处理(13-tap bloom + 日光 shaft + 合成) |
| 材质系统 | 共享 uniform 集 `U`（`core/shared.js:17-53`，**31 个 uniform**），经 `patch()`（`:194-249`）的 `onBeforeCompile` chunk 手术注入每个材质 |
| 粒子 | 7000 实例花瓣/叶/雪/雨，顶点着色器驱动，CPU 每帧写 **6 个 float 权重**（`fx.js:542-547`：`uPetal/uLeaf/uSnowFall/uRainFall/uGlow/uK`） |
| 世界生成 | 确定性、Web Worker 池；`world/` 全目录 **6221 行**（含水面 589 + 人物 905；**除这两项 ≈4727**：trees 1210 / architecture 655 / grass 413 / props 402 / foliage-tex 392 / waterfall 177 / sky 225 / boat 283 …），`journey/camera.js` 173 |
| 调速器 | 上游自有连续型 `govern()`（`pipeline.js:98-225`）—— **本方案按 §九.2 替换**（有意偏离） |
| 文字层 | `ui/ui.js` 513 行 + `journey/haiku.js` 61 行：标题卡「桜幻想 / 一舟、四季、千灯」竖排、28 俳句 + 歌人 + 印章、地点字幕（jp/kana/en）、季卡、时钟「〜の刻」、`fillText` 画 `桜` 字（CDN webfont） |
| 许可 | 代码 **MIT**（Copyright 2026 Bill Chan）；资产可再分发：CC0 为主 + CC BY 若干 —— 雕像 **狛犬 + 地藏（Jizo）** 两项 CC BY 4.0、录音 5 段 CC BY 4.0、**铃虫（Suzumushi）CC BY 2.1 JP**（`CREDITS.md`） |
| 资产量 | `public/assets/` ≈135MB：tex 56 WebP(24MB)、models quick 根 9 GLB(≈11.1MB) + `figures/` 3 GLB(boatman 2.6 + passenger 4.8 + wagasa 0.6 ⇒ **≈18.8MB / 13 文件**)、models/hi **9 GLB ≈87.9MB**、audio **55** MP3(3.9MB)、basis 转码器(0.55MB) |

**许可结论**：MIT + CC0/CC BY ⇒ **可公开**（同 E50 先例）。E58 代码、资产、**场景表提取脚本与黄金向量**
全部放 `main`，移植文件带署名头。⛔ 不是 E51/E52 式私有分支问题。

⚠️ **APK 增长是产品决策**：当前 debug APK 已 **67.9MB**；quick 层 + 降采样纹理预计 +30–40MB（>50% 增长）⇒
落地前须所有者确认可接受上限（§十四.5）。

## 三、总体架构

### 3.1 为什么 raw GLES30，不用 WebView

E41 教训（`AppSettings.kt:279-292`）：创维 9R54_G8S（Android 5.1.1，系统 WebView = Chrome 39）上
WebView + WebGL **只画第一帧后永不更新**。上游 three r186 **仅 WebGL2** ⇒ WebView 方案在老电视必黑屏。
GLES30（ES 3.0）能力等价 ⇒ 手工移植到 raw GLES30（同 E57 路线）。

### 3.2 包结构

```
app/src/main/java/com/nasmusic/tv/visualizer/sakura/
├── SakuraRenderer.kt          # GLSurfaceView 渲染器；构造器 GL-free、只存 applicationContext
├── SakuraGLSurfaceView.kt     # Surface 级 setFixedSize 缩放（E57 同款）
├── SakuraGlScene.kt           # GL 线程场景：管线 pass 表 + 帧循环
├── SakuraQuality.kt           # 质量阶梯（含 maxSamples 字段）
├── SakuraAdaptiveQuality.kt   # 自适应治理器（纯 JVM + 单测；移植上游长帧隔离）
├── SakuraSceneTable.kt        # 季节×天气×地点 组合表（数据驱动，同 HighwayEnvironmentCatalog）
├── SakuraEnvTransition.kt     # 淡化状态机（纯 JVM，同 HighwayEnvTransition）
├── SakuraLoadPolicy.kt        # 首帧/加载策略（§9.5）
├── world/                     # 地形/植被/建筑/道具/人物/船/天空/瀑布（上游 world/* 移植层）
├── fx/                        # 7000 实例顶点着色器粒子
├── text/                      # 文字层（中英双语，按软件语言）：标题卡/俳句/季卡/时钟/地名字幕/印章（§六）
├── journey/                   # 相机导演 + 俳句时序（上游 journey/* 移植层）
└── glsl/
    ├── SakuraShaders.kt       # 组装器（硬化补丁在此，E57 纪律）
    └── SakuraGlsl.kt          # 生成物（⛔ 不得手改；生成器 = tools/sakura/，§9.4）
```

⚠️ **Kotlin 注释里写目录通配不要带 `**`**（可嵌套注释坑）——写 `assets/sakura/`。

### 3.3 渲染管线移植表（上游 pass → GLES30 等价）

| 上游 pass | GLES30 等价 | 备注 |
|---|---|---|
| 阴影 2048² PCF | 同 | DEPTH_COMPONENT24 |
| 平面反射（镜像相机 + 斜裁近面） | 同 | 半分辨率 RT；斜裁公式逐字移植（`water.js:112-120`） |
| 不透明场景 HDR MSAA | RGBA16F + 探测 + RGBA8 兜底；**MSAA 采样数是阶梯字段**（`maxSamples`: 4/2/0），⛔ 不是「可关」开关；**仅不透明场景目标开 MSAA**（同上游 `rtOpaque`） | 上游 4× @dpr1 |
| 色彩+深度拷贝 | 单通道 RT（折射采样用） | |
| 水面（折射/反射/尾流/泡沫） | 同 | **最硬的墙**（§七.2） |
| 透明 FX（7000 实例） | `glDrawElementsInstanced` + 顶点着色器驱动 | CPU 每帧 6 权重 |
| 后处理（bloom 13-tap + shaft + 合成） | 同 | bloom mip 链**起 H/2 逐级减半至 H/64**（6 下采 + 5 上采）；日光 shaft **¼ 分辨率**（细节见附录 B） |

## 四、场景组合系统（参照 E52 上下键切换）

### 4.1 组合表（锚定上游真实枚举）

- **季节 4**：樱春 / 青夏 / 红叶秋 / 雪白冬
- **天气 5**（`environment.js:17-23`，显示名锚 `ui.js:22`）：**晴 / 雾 / 雨 / 暴风 / 雪**
  （`clear/mist/rain/storm/snow`；⛔ 无「阴」；**storm = 唯一带闪电的预设**（`uFlash`，`environment.js:172-191`），
  也是性能最差场景 ⇒ §九 预算按它做上界）
- **地点 7**（`layout.js:168-176`，逐字对应）：**朝雾之濑 / 樱并木 / 朱红太鼓桥 / 五重塔之里 / 竹林峡 / 千本鸟居 / 御神木之湖**
  （`asagiri/sakura/bridge/village/gorge/torii/lake`；朝雾之濑是旅程起点，z=+10）

组合总数 **4 × 5 × 7 = 140**（地点 z 位与旅程/相机参数见附录 D.3）。表由 `SakuraSceneTable` 数据驱动，**提取脚本公开**：
`scripts/e58/e58_scene_extract.mjs`（从上游 `environment.js` / `ui.js` / `layout.js` 生成）+ 黄金向量
`docs/archive/verification/results/e58_scene_vectors.json` + 逐字节重生成门禁（同 E50 的 `e50_*_upstream_probe.js` 口径）。

**文案双语**：枚举键保留上游 key 作内部标识，显示名走字符串资源（默认中文 + `values-en` 英文，按软件语言选择）。

### 4.2 输入链路

1. `VisualizerStage.kt`（main 版 `onPreviewKeyEvent`，现处 `459-501`；**锚 `Key.DirectionUp` / 主题分支，不要锚行号**）加 SAKURA 分支：
   UP/DOWN → `renderer.requestEnvSwitch(+1 / -1)`。
2. **接口变更**：`VisualizerRenderer.kt` 现有 `fun requestEnvSwitch() {}`（无参）⇒
   **新增默认方法** `fun requestEnvSwitch(delta: Int) { requestEnvSwitch() }`（默认转旧无参实现 ⇒
   私有分支 E52 `HighwayRenderer` 的既有覆写不动、照常编译）。需要改动：舞台加分支 + 渲染器实现 + 徽章，共三处。
3. `currentEnvLabel()`（`VisualizerRenderer.kt:67` 默认空串）已存在 ⇒ 渲染器覆写即可。
4. 手机竖滑同链路（main 版检测器 `518-547`；私有分支覆盖层版 `:629`）。
5. **防抖结构性**（E52 同款）：volatile 标志 GL 线程每帧消费一次；转换中按键只记 `pending`，完成后补一次。
6. **过渡**：
   - 季节/天气切换 = 淡出 0.5s → 重建 → 淡入 0.5s，**淡出经当前雾色**（`U.uFogAway`，⛔ 上游无白闪，不发明白帧）；
   - **地点切换 = 淡出 → 加载进度（text/ 叠加显示）→ 淡入**，时长按重建实测（允许数秒），⛔ 不承诺秒切。
7. **标签徽章**：2Hz 轮询 → 右下角 `EnvLabelBadge`（覆盖层 `VisualizerStage.kt:1064` 调用 / `:1323` 定义），
   中文界面显示如「樱并木 · 春 · 晴」，英文界面如 "Sakura Row · Spring · Clear"（走字符串资源）。
8. 自动切换：切歌顺序进位（`envCursor = (envCursor+1) % count`，E52 同款）；手动切换不持久化。

### 4.3 世界重流预算

切地点 = `journey.jump()` 式重流（地形/树木实例/落叶图集全换）。**必须给数值上界**：
首帧可交互 ≤ N 秒（M2 实测后填），期间显示进度；超过 2× 上界 ⇒ 回落上一组合并记日志。

## 五、音频反应层（净新增工作）

- **数据源**：`AudioFrame`（`visualizer/AudioFrame.kt`）双通道铁律：律动必须用**线性通道**
  （`bass/mid/treble/energy/beat/pulse`），显示通道（64 段 gamma）只做视觉。
- **⛔ 铁律**：音频**绝不**写季节/天气权重（`uPetal/uLeaf/uSnowFall/uRainFall/uK`
  是场景语义而非音乐参数 —— 拿 mid 驱动 `uSnowFall` 会「夏天落雪」并与自家徽章打架）。
  音频只调制**当前天气内部**的强度/相位：

  | 频段 | 调制对象（天气内部量） |
  |---|---|
  | `bass` | 水面 roughness / Kelvin 尾流幅值 |
  | `mid` | 落瓣/落雪**下落速度与横向漂移**（不增数量） |
  | `treble` | 灯笼 / 萤火闪烁速率 |
  | `energy` | 风阵相位 `uWind.z` 起伏 |
  | `beat` / `pulse` | 船身起伏、灯笼脉冲 |

- **线程交接**：`onFrame(frame, ctx)`（`VisualizerRenderer.kt:90`）在主线程交付 `AudioFrame` ⇒
  渲染器取 6 个 scalar 快照到 volatile 字段（或 `queueEvent`），GL 线程读快照。
  **先例 = 覆盖层 `HighwayRenderer.onFrame`（`:151`，其 KDoc `:32` 已写明 volatile 快照交接）⇒ 按它做**，并补单测。
- ⛔ 不新增 `RECORD_AUDIO`、不用 `AudioRecord`/`Visualizer`（E41 裁决口径）。

## 六、文字层（裁决：完整移植，俳句中英双语，按软件语言选择）

1. **范围**（逐字对照 `ui.js` / `haiku.js`；**全部字符串原文与上游英文译文已提取，见附录 C**）：
   - 标题卡「桜幻想 / 一舟、四季、千灯」竖排 → 中文「樱花幻境 / 一舟、四季、千灯」/ 英文 "Sakura Fantasy / One Boat, Four Seasons, a Thousand Lanterns"
   - **28 首俳句**（7 地点 × 4 季）+ 歌人署名 + 印章（`fillText` 画 `桜` 字形）—— ⭐ **英文版直接复用上游自带英文译文（附录 C.3，零翻译成本）**，中文版为新增翻译
   - 地点字幕（上游 jp/kana/en 三行 → 中/英地名 + 中/英副题，英文复用附录 C.4，按软件语言选择）
   - 季卡（`SEASON_CARDS`）、时钟「〜の刻」→「○时」；天气/相机/键位提示等全部字符串见附录 C.5
2. **实现**：Android `Canvas`/`Paint` 叠加层（`text/` 包），竖排用逐字定位；动画时序与上游一致（淡入/停留/淡出秒数）。
3. **字体（两套内置）**：中文界面 **Noto Serif SC（OFL，1–3MB）**；英文界面 **Cormorant Garamond（SIL OFL，上游同款拉丁衬线）**。
   都放 `res/font/`，文字层按软件语言选择字体；字重按上游（B1/Regular）近似。
4. **翻译工作**：28 首俳句 + 7 地名 + 季卡/时钟用语 —— **英文版直接复用上游自带译文（附录 C，零成本）**；
   中文版为新增翻译（独立任务项），译文进 `text/haiku_zh.kt`（英版 `text/haiku_en.kt` 即上游原文表），
   按软件语言切换；门禁 `SakuraTextLayerTest`（数量 28×2、两版都无日文假名残留、locale 切换正确）。
5. ⛔ 不依赖 CDN / 网络字体（运行时零网络，同 E54 纪律）。

## 七、四堵硬墙与对策

1. **`patch()` 材质系统**（31 uniform + ~10 处 chunk 注入）：raw GLES30 无该架构 ⇒ 手写 shader，
   **预算 ~20 个程序**（地形/植被卡/草/水/天/船/人物/道具/落瓣粒子/粒子/合成 + 阴影深度/拷贝/bloom 下上/shaft 变体）。
2. **水面 pass**（`water.js` 589 行）：平面反射+斜裁、折射采样拷贝 RT、流向涟漪、Kelvin 尾流、岸线泡沫、
   花瓣 rafting。真正的风险不是行数而是**四目标内存/SR 编排**（§9.1）。分阶段：反射+折射 → 尾流 → 泡沫/rafting。
3. **船与人物蒙皮**（`figures.js` 905 行）：双骨 IK + 蒙皮网格 ⇒ 着色器关节矩阵蒙皮 + IK 求解。
   **1:1 口径下人物必须动**（所有者已锁）；IK 是硬成本，不是可选项（§十四.2）。
4. **程序化世界**：`world/` 除水面/人物外 ≈**4700 行**（全目录 6221 行）—— `trees.js` 1210（7 树种 × 变体 ×
   每 240m 分块实例化）、`architecture.js` 655、`grass.js` 413、`props.js` 402、`foliage-tex.js` 392
   （**在 Canvas 上实时绘制叶片/花图集** —— 不移植则每棵树无叶）、`waterfall.js` 177、`sky.js` 225、
   `boat.js` 283、`journey/camera.js` 173。⛔ 「世界生成最容易」的估法作废。

## 八、资产方案

**文件格式速览**（全部来自上游 `public/assets/`，是运行时加载的**资源**而非代码）：

| 格式 | 是什么 | 上游用途 | 本方案处置 |
|---|---|---|---|
| **GLB** | glTF Binary 二进制 3D 模型：网格顶点 + 材质 + 节点层级 +（人物）骨骼蒙皮，内嵌压缩纹理 | 场景每件实体一个：boat=屋形船、boatman/passenger=船夫/乘客、wagasa=油纸伞、komainu×2=狛犬、jizo=地藏、tree_stump/fern/rock_moss/dead_tree_trunk=植被道具 | 离线解码为顶点缓冲；hi 层丢弃 |
| **models/hi/** | 同 9 模型的 **2K 贴图升级版**（上游"全速档"，首帧后流式换入） | 高配设备画质升级 | **整体丢弃** |
| **models/figures/** | 带**骨骼蒙皮**的人物（IK 驱动动画） | 船夫划橹 / 乘客 / 伞；无 hi 变体 | 必须进包（≈7.7MB） |
| **tex/*.webp** | 贴图：19 组平铺材质对（`_c` 颜色 + `_n` 法线）+ 9 组植被图集 | 颜色图定表面长相（树皮/草皮/石墙/瓦），法线图给凹凸；图集是树叶/花瓣卡片 | 强制离线转 ETC2/ASTC |
| **KTX2/basis/meshopt** | GLB 内部 GPU 纹理压缩 + 网格压缩，运行时需 WASM 解码器 | three.js 加载时解压 | 离线预解码；转码器（0.55MB WASM）**不进 APK** |
| **audio/*.mp3 + index.json** | 上游**自带生成式配乐**的采样（古筝 28 单音/笙/尺八/环境录音） | 上游自己放背景音乐 | **不移植**（本 App 播用户音乐） |
| **fonts/*.woff2** | 日文衬线 Shippori Mincho B1 + 拉丁衬线 Cormorant Garamond | CDN 加载做文字层 | 换内置 Noto Serif SC（中）+ Cormorant Garamond（英） |

| 项 | 方案 |
|---|---|
| hi 层 GLB（**9 个 ≈87.9MB**） | **丢弃**；⚠️ `figures/` 3 个 GLB **无 hi 变体** ⇒ 它们仍进包（boatman 2.6 + passenger 4.8 + wagasa 0.6 ≈7.7MB） |
| quick 层（根 9 ≈11.1MB + figures 3 ≈7.7MB ⇒ **≈18.8MB / 13 文件**） | 离线解码为顶点缓冲；纹理转 **ETC2/ASTC**（⛔ 不带 KTX2/meshopt/basis 转码器） |
| tex 56 WebP（24MB） | **强制离线转 ETC2/ASTC**（目标 ~1024²，§9.1 预算 ≈40MB；⛔ RGBA8 2048² 原始 = 940MB 不可行） |
| audio 55 MP3（3.9MB） | **不移植**（上游自生成配乐；本仓播放用户音乐） |
| fonts | **内置两套**：Noto Serif SC（中文界面）+ Cormorant Garamond（英文界面，SIL OFL），`res/font/`（§六.3） |
| 署名 | CC BY 项**必须逐项、按真实 license 进 app 内 About 页**（`ui/screens/settings/AboutSection.kt`，`about_license` 条目）：雕像 **狛犬 + 地藏**（CC BY 4.0）、录音 5 段（CC BY 4.0）、**铃虫（CC BY 2.1 JP，标注独条）**；`docs/archive/e58-asset-attribution.md` 作完整表并存 |

### 8.1 APK 增量预算（所有者问询 2026-12-07；现状 debug APK = **67.9MB**）

> ETC2/量化顶点都是高熵数据，在 APK 内不再被 deflate 压缩 ⇒ 增量按 **1:1** 计；⛔ R8 永久关闭（2026-11-29 裁决）⇒ dex 不缩。

| 项 | 低档 | 推荐中档 | 高档 | 说明 |
|---|---|---|---|---|
| 模型几何（12 GLB → 量化顶点缓冲） | 10–20MB | 15–25MB | 25–40MB | meshopt 解码后按 int16 位置量化；**M1 实测校准** |
| 模型内嵌纹理（KTX2 ETC1S → ETC2 原块直转） | ≈10MB | ≈10–12MB | ≈12–15MB | 块格式兼容直转，近似零膨胀 |
| 场景贴图（56 WebP → ETC2/EAC） | ≈14MB（全 512²） | ≈30–40MB（常用 1024² + 其余 512²） | ≈57MB（全 1024²） | 色图 0.5B/px、法线 1B/px、×1.33 mip |
| 字体 | ≈3MB | ≈4MB | ≈5MB | Noto Serif SC 常用字子集 + Cormorant |
| 代码 + dex + 着色器 | ≈1MB | ≈1MB | ≈1MB | 移植层 Kotlin + GLSL 字符串 |
| **合计增量** | **≈38–48MB** | **≈60–78MB** | **≈90–105MB** | |
| **APK 总量** | **≈106–116MB** | **≈128–146MB** | **≈158–173MB** | 现状 67.9MB + 增量 |

**可选杠杆**：保留 basis/meshopt 转码器（合计 +≈0.6MB，后台线程运行时解码）⇒ 12 个 GLB 以压缩态原样进包（≈20MB 封顶），较量化缓冲方案省 **5–20MB**；代价是引入运行时解码复杂度（E57 无此先例，需加载进度兜底 §9.5）⇒ **待所有者裁决**。二次杠杆：音频/hi 层本就不进包，无进一步可省项。


## 九、性能预算与优化（参照 E57 灯塔实测手册）

> **§9.0 效果优先（所有者裁决，§一.5）**：本章全部数字是**护栏不是目标** —— 真跑不动时先降主画布像素 /
> MSAA 采样数，⛔ 不做任何可感知的观感替换（不砍光步、不砍粒子结构、不上假效果）。预算按 **storm（闪电）**
> 做上界；全部数字待真机校准。

### 9.1 预算表（v2.1 重导，1920×1080 电视 dpr=1 = 2.07 Mpx 为基准）

| 项 | 预算 | 推导 |
|---|---|---|
| 主画布像素 | **0.6–1.5 Mpx**（1080p 电视 L≈0.54–0.85 起步） | 与灯塔 9 档阶梯 Mpx 自洽 |
| 场景 RT | 上游**只有 `rtOpaque` 开 MSAA**（`pipeline.js:27` `samples:4`；`:51` dpr≥1.5?2:4；`rtMain` 无 MSAA）。RGBA16F 8B/px + DEPTH24 4B/px ⇒ 1080p 每目标 ≈25MB | `maxSamples` 阶梯字段（4/2/0），仅不透明场景目标开 MSAA |
| FBO 总字节 | `SakuraMemoryTest` 按**全部 FBO** 统计。辅助 FBO @1080p ≈ **24MB**（反射半分辨率色+深 ≈6.2MB、阴影 2048² DEPTH24 ≈4MB、bloom mip 链 H/2→H/64 ≈11MB、shaft ¼×2 ≈2.6MB）：HIGH（L≈0.85，samples=4：MSAA 72 + 解析 18 + rtMain 18 + 辅助 ≈17）≈ **125MB** / MEDIUM（samples=0）≈ **57MB** / LOW（L≈0.54）≈ **33MB** | 真机超限先降 `maxSamples` 再降 L |
| 纹理内存 | **≈40MB（ETC2 RGB8 ~1024² + mipmap）**；512² ≈10MB | ⚠️ 0.5B/px 仅 RGB8 成立；带 alpha / 法线贴图需 RGBA8/EAC（1B/px）⇒ 上界翻倍风险由 512² 兜底 |
| draw call | ≤ 40（植被 instanced + 分块剔除） | |
| 程序数 | ≤ **20**（含 LOW 档；含阴影深度/拷贝/bloom 变体） | |

### 9.2 调速器选型（二选一，选定灯塔式）

- **采用**：E57 离散 9 档阶梯（`LighthouseQuality.kt` 模板）+ 纯 JVM 治理器（预热 8 帧；窗口 ≥50 帧或
  ≥4 帧且 ≥1.5s；均值 >22ms 降级，>4× 跳 2 级 / >12× 跳 4 级；8s 舒适 <17.5ms 升级探针，失败回退 + 黑名单）。
- **替换**：上游 `govern()` 的连续 0.5–1.0 缩放**不移植**（两套控制器互斥）⇒ **记录为有意偏离**。
- **移植**：上游的**长帧隔离**（stall 排除：shader 编译等尖峰不计入统计窗口）——这是上游调速器里真正有价值的部分。
- **Surface 级 `setFixedSize` 缩放**（`LighthouseGLSurfaceView.kt:17-26`）：主画布 = Surface buffer，合成器硬件放大；
  ⛔ 不做 FBO→blit。

### 9.3 其余照搬项

- 真实 dt 时间轴（⛔ 固定步长）；重建/链接帧排除统计；GL 线程自测 FPS；`adb shell settings put global nasmusic_sf_level N` 设备钉住。
- **着色器步数档位**：⛔ 不砍光步（灯塔实测砍采样在创维零收益且亮化暴风夜 +13%/+52%）；任何档位改动**像素级 A/B**。
- **NaN 硬化在组装器** —— 细则升级为专项章节 **§9.6 防黑块**；`SakuraGlsl.kt` 与生成物逐字节一致。
- **确定性**：凡进入黄金向量的路径一律用上游 `lib/math.js` 的 seeded rng；唯一豁免 = 闪电（`environment.js:178-180`）。

### 9.4 着色器生成物

`SakuraGlsl.kt` 的**生成器 = `tools/sakura/build_glsl.mjs`**：把上游 shader 字符串（含 `patch()` 注入前原文）
拼接 + 命名规范化后输出；`check_glsl.mjs` 校验编译；逐字节门禁 `SakuraGlslByteIdentityTest`（重跑生成器必须无 diff）。

### 9.5 加载与首帧策略

- 资产解码/上传全后台线程；ETC2 预转换离线完成（构建期）。
- 分阶段进度（纹理 → 世界 → 首帧），进度经 `text/` 叠加显示。
- **首帧预算**：进入效果后 N 秒（M1 实测填）未出首帧 ⇒ 回落上一效果 + 记日志（与 §十「永不黑屏」对齐）。
- 世界重建期间同理（§4.3）。

### 9.6 ⛔ 防黑块专项（E57 血泪教训，所有者 2026-12-07 点名）

**E57 根因回顾**（`docs/technical-overview.md` §10.437 项 10 / AGENTS.md）：GLSL 的 `min/max/clamp` 对 NaN
是**实现定义**行为 —— Adreno 丢掉 NaN、PowerVR 放行 ⇒ 同一着色器手机干净、创维电视黑块。根因 = 三个 GGX 瓣
在 `dot(N,H) ≤ 0` 时算出 `0/0`（`d2` 钳 0 后进分母），86–100% 的 NaN 种子来自**夜灯瓣**（灯亮才有有效方向 ⇒
仅夜间），每个种子被 5-tap × 4-pass bloom 泛化成 ~25×25 四分之一分辨率方块 ⇒ 合并成 25–50% 画幅的静态拼块。
**签名：静态合并方块、仅夜间、抗画布降采样 = NaN + bloom，不是 GPU tile。**

**E58 的同款风险点（移植第一天处理；真值见附录 F）**：
1. **水面日耀/灯笼/烟花闪点瓣**：`pow(nh, eS)` 在 `nh<0` 时即 NaN 种子（`eS=clamp(1/(sig²+0.0016),60,600)`
   分母已有下限但 `nh` 负值未防）⇒ 套灯塔同款：分母 `max(·, 1e-6)` + `nh = max(nh, 0)` 连续延拓。
2. **反射 footprint**：上游自己写了「NaN 回退平面投影查找」（water.js 反射段）⇒ **照搬，不许删**。
3. **夜景灯串（`uLampPos[10]`/`uLampCol[10]`）与烟花 HDR 产出（`uFwL/uFwC`，爆点强度可达数千）**：
   输出上限 60000 钳（E57 同值，< RGBA16F max 65504，防 +Inf 在浮点 RT 复活）。
4. **bloom 13-tap 链**：E58 与 E57 同为多 pass bloom ⇒ 种子泛化放大器同在；**NaN 必须死在产出点，不能指望 bloom 洗掉**。

**四条硬规则（灯塔实证，逐字继承）**：
(a) 钳 0 后进分母的量加下限 `max(·, 1e-6)`（连续延拓，视觉全同）；
(b) NaN 只用 **isnan 三元**消毒（`lhSane()` 模板见附录 I），⛔ 永不指望 `min/clamp` 单独挡；
(c) 硬化住在**组装器**（`SakuraShaders`），字面补丁 + **恰好命中 1 次**断言；`SakuraGlsl.kt` 保持与生成器逐字节一致；
(d) 离线复现：`SakuraShaderDumpTest` 导出组装后程序 → 无头 SwiftShader 在**首个 `min()` 之前**插 `isnan()` 探针
（平台 NaN 语义即失效，手机/电视结果一致）。

**消毒范围（对齐 E57：只包 HDR 产出点）**：天空 / 天空半球（反射变体）/ 水面 / 场景 mesh 四个程序；
纯 pass（拷贝/bloom 下上采/shaft/合成）刻意不包（那里不产 HDR）。门禁 `SakuraShaderHardeningGateTest`
（纯 JVM，照抄 `LighthouseShaderHardeningGateTest` 四条断言，含「0/≥2 命中必须抛」tripwire，§十二）。

**同类静默失败一并继承**：`glUniform*` 类型与声明不匹配**静默被拒**（只置错误标志，编译/离线检查都不报）⇒
`SakuraUniformUploadGateTest` 逐 uniform 对账：31 个共享 + 水面专用 6 组（`uBoatInv/uOar/uEddy[8]/uWake[16]/uRes/uNearFar`）一个不漏。

## 十、API 22 / 老电视兼容

- GLES30 = WebGL2 等价；⛔ 不用 WebView。半浮点 RT / MSAA / instancing 均 ES3 特性，API 22（5.0+ 有 GLES3.0）可用。
- **降级是兜底不是目标**（§一.5）。降级序：主画布像素 → MSAA 采样 → 反射分辨率 → 植被密度 → 抽稀 → 档位
  （**永不黑屏**，配合 §9.5 首帧回落；永不砍光步/粒子结构）。
- 老设备基线（2026-11-16 裁决）：重型 3D 在低档设备明确降级/隐藏，**不出现「选项可见、切过去就故障」**。

## 十一、接入点清单（锚点式，⛔ 不锚行号）

| 文件 | 改动 |
|---|---|
| `data/model/AppSettings.kt`（`VisualizerTheme`，现 31 项，E57=`"57"`） | 加 `SAKURA_FANTASY(R.string.visualizer_theme_sakura_fantasy, "樱花幻境", Tier.ULTRA, "58", needsParticleBudget = false)` —— ⚠️ **枚举项必须写在同一物理行**（`VisualizerThemeStringsGateTest:56` 的正则不容换行） |
| `visualizer/VisualizerRenderer.kt` | **新增默认方法** `fun requestEnvSwitch(delta: Int) { requestEnvSwitch() }`（不在 `SHADOWED_JAVA` ⇒ 无掩蔽） |
| `visualizer/VisualizerRendererFactory.kt` | 加分支 → `SakuraRenderer`（⚠️ 覆盖层掩蔽 ⇒ 见下方流程） |
| `ui/components/VisualizerStage.kt` | `onPreviewKeyEvent` 加 SAKURA 分支 + 竖滑；⚠️ 覆盖层掩蔽 ⇒ 两处同改 |
| `values/strings.xml` + `values-en/strings.xml` | 双语显示名（⛔ 漏 values-en 运行时崩） |
| `ui/screens/settings/AboutSection.kt` | CC BY 署名条目（逐项 license，§八） |
| `res/font/` | Noto Serif SC + Cormorant Garamond（§六.3，双语两套） |
| `docs/visualizer-effects-list.md` | E58 行 + 三处计数（31→32 等） |
| `CHANGELOG.md` | 落地后按惯例 |

**覆盖层同步方向（⛔ 与 v1.0 相反）**：`sync_private_overlay.py` 是**私有分支 → 覆盖层**单向。
正确顺序：① 在 `feat/e51-private` 落地（本地提交，⛔ 不 push）→ ② `python scripts/sync_private_overlay.py`
→ ③ 在 `main` 做等价最小编辑 → ④ `--check` 0 漂移。⛔ 只改 main 或只改覆盖层都会被下次 sync 回退（ECO_GLOBE 坑）。

**文档同步**：main 写一份 → `git checkout main -- <路径>` 覆盖私有分支 → `check_doc_parity.py` 0 差异。

## 十二、门禁测试清单

**新增**：

| 测试 | 锁什么 |
|---|---|
| `SakuraSceneTableGateTest` | 140 组合（4×5×7）、key 互异、中文显示名互异、与 `e58_scene_vectors.json` 逐值一致 |
| `SakuraEnvTransitionTest` | 淡化状态机（方向语义 ±1、回绕、pending 折叠、地点切换进度态） |
| `SakuraAdaptiveQualityTest` | 治理器（预热/跳级/探针/黑名单/暂停免疫/长帧隔离）—— 纯 JVM |
| `SakuraShaderDumpTest` | 导出全部程序 → 离线无头浏览器复现 + NaN 探针（首个 `min()` 之前，§9.6） |
| `SakuraShaderHardeningGateTest` | 硬化补丁恰 1 次命中 / `lhSane` 恰包 4 个 HDR 产出点 / 生成物保持原始式 / 档位仅 defines 差异（照抄灯塔四条断言，§9.6） |
| `SakuraUniformUploadGateTest` | **31 个 uniform** 上传类型 vs 声明 + 声明全覆盖 |
| `SakuraGlslByteIdentityTest` | `SakuraGlsl.kt` 与生成器输出逐字节一致 |
| `SakuraTextLayerTest` | 28 俳句 × 中英两版（两版都无日文假名残留）+ 双语字符串资源成对 + 字体资源两套 + 无网络字体引用 |
| `SakuraAudioMappingGateTest` | **源码扫描**：音频路径不得写 `uPetal/uLeaf/uSnowFall/uRainFall/uK`（§五铁律） |
| `SakuraAssetHygieneTest` | APK 无 KTX2/转码器/hi 层；纹理 ETC2；字体在 res/font |
| `SakuraMemoryTest` | **全部 FBO** 字节 ≤ 阶梯预算（§9.1 口径） |
| `SakuraWaterUniformGateTest` | 水面 uniform 口径逐上游值 |

**修改计数**：

- `VisualizerThemeTest`：`entries.size` 31→**32**（:81）；`selectable` 基线 28→**29**（:91）；
  编号互异 31→**32**（:135）；显示名互异 31→**32**（:143）；**照片墙 `27+/28+` 两处（:124-125）同步 +1**。
- `StarrySkyTest` 注册链硬计数 31→32（**:1040**）。
- `VisualizerThemeStringsGateTest`：自动覆盖（N2 自证要求提取数 = `entries.size`）。
- **`EffectFurnitureGateTest`**：它**遍历所有主题构造渲染器**（`:82-92`）⇒ E58 要么返回
  `EffectFurniture.DEFAULT`（歌词条/歌曲信息叠加在 3D 上），要么在测试里加显式豁免并写明理由；
  `SakuraRenderer` 构造器必须 **GL-free、只存 `applicationContext`**（E57 同口径）。
- `OverlaySourceListGateTest` / `PrivateOverlayDriftGateTest`：覆盖层同步后必绿。
- `python scripts/check_doc_parity.py` 0 差异；`python scripts/kotlin_comment_balance.py` 每次改 Kotlin 后先跑。

**明确不受门禁覆盖（如实记录）**：`FxCoverageScanTest:116` / `PerfBudgetContractTest:140` 的 `scannedRoots`
与 `ParticleBudgetGateTest:69` 的内联清单都只有 `renderers/`+`photo/` ⇒ **`sakura/` 不在扫描范围**。两选一：
① 接受并在本文记录该缺口；② 把 `"sakura"` 加进三处扫描清单（则需 `covered`/`exempt` 条目，`exempt` 含 E58）。
**本方案选 ①**（与 E57 同现状），落地时在 §10 纪实中再注明。

## 十三、里程碑（数值出口；⭐=所有者实测）

| 阶段 | 内容 | 出口 |
|---|---|---|
| M0 评审 | 本文档定稿 | 所有者签字 |
| M1 骨架 | 枚举/工厂/舞台分支/接口 delta/双语/质量阶梯/治理器/加载策略 | 编译 + 全 JVM 单测绿；占位场景手机跑起自适应（⭐电视）；程序数 ≤2、draw call ≤2 |
| M2 文字层 + 场景表 + 输入 | 28 俳句**中英双语**（英文复用附录 C，中文新译）+ 双字体 + 叠加层；140 组合表 + 生成脚本；上下键 + 徽章 + 过渡 | `SakuraTextLayerTest`/`SakuraSceneTableGateTest` 绿；手机**竖滑**实测（手机无 D-pad）⭐电视上下键 |
| M3 天与水 | 天空 keyframes + 水面 pass（反射/折射/尾流） | 离线 shader dump 复现 + **isnan 探针 0 种子**（§9.6），与上游像素对账 maxAbs diff ≤ 目标值（先测后定） |
| M4a 世界 · 植被 | 地形 + trees/grass/foliage-tex（Canvas 图集） | 单地点与上游截图对账 |
| M4b 世界 · 建筑/道具/船/人物 | architecture/props/boat/figures（IK 蒙皮）+ sky/waterfall | 同上 |
| M5 FX + 后处理 | 7000 实例落瓣/雨雪 + bloom/shaft/合成 | draw call ≤40、程序 ≤20、全部 FBO 字节 ≤ 阶梯预算（§9.1 口径）；`SakuraShaderHardeningGateTest` 绿（§9.6） |
| M6 音频反应 | §五映射 | `SakuraAudioMappingGateTest` 绿；节拍→舟/水、低音→波、中音→瓣、高音→灯可感知（⭐） |
| M7 真机验收 | ⭐所有者在创维电视 + 手机 | fps 达标（storm 上界）、降级序可用、无黑块、API 22 可用、首帧回落生效 |
| M8 收尾 | 门禁全绿 + 覆盖层 0 漂移 + 文档两分支一致 + CHANGELOG + About 署名 | CI 绿 |

## 十四、风险与开放问题

1. **水面 pass**：最大不确定性；真实风险 = 四目标内存/SR 编排（§9.1），M3 单列 + 像素对账先行。
2. **蒙皮 IK 成本**：`figures.js` 905 行、1:1 口径下人物必须动 —— 这是**硬成本**，若要放宽需新裁决，⛔ 文档不预授权。
3. **程序化世界**：除水面/人物 ≈4700 行（全目录 6221 行）且含 Canvas 实时图集绘制 —— 工作量最大的一堵墙（已拆 M4a/M4b）。
4. **文字层**：28 俳句中英双语翻译质量 + 竖排排版 + 双字体覆盖 —— 需人工审校（M2 内部小评审）。
5. **APK 增长（§8.1 预算，取代旧估 +30–40MB）**：低档 ≈ **+40MB** / 推荐中档 ≈ **+60–78MB** / 高档 ≈ **+90–105MB**（现状 67.9MB ⇒ 总量 **106–173MB**）——**产品决策待所有者**：① 选档位；② 是否保留转码器杠杆（§8.1，省 5–20MB 但引入运行时解码）；兜底可选项 = 纹理再降档 / 砍 figures 精度（⛔ 会破坏 1:1，须新裁决）。
6. **老电视性能**：全部预算待真机；storm 场景可能低于可用帧率 ⇒ 降级序兜底（§十；⛔ 不以牺牲观感为代价）。
7. **E58 在 ULTRA 档 ⇒ 默认 MEDIUM 画质下不可见**（`VisualQuality.Default = MEDIUM`，`AppSettings.kt:751`）
   —— 与 E41/E54/E57 同现状，可辩护，但**必须如实告知用户**（设置页说明）。
   `needsParticleBudget=false` 在 ULTRA 档不被读取 ⇒ 事实陈述：渲染器不读 `ctx.quality.maxParticles`，
   7000 实例由 `SakuraQuality` 管。

## 十五、配套规格附录

**`e58-sakura-spec-appendix.md`（v1.0，同目录）** —— 上游逐项提取的移植直读数据，实现与门禁的真值来源：
- 附录 A：31 uniform 表（名称/类型/语义/写入方）
- 附录 B：pass/程序清单（帧序、RT 分辨率、MSAA、bloom 13-tap 细节、composite 全链）
- 附录 C：文字层字符串清单（28 俳句日文原文 + 上游英文译文 + 歌人、地点字幕、季卡、时钟、按钮/提示）
- 附录 D：场景数据 schema（天空关键帧 7 行、5 天气预设参数、旅程 DAY 表、layout 常量）
- 附录 E：FX 七套粒子（实例数/属性/门控/运动）
- 附录 F：水面参数全表（流/涟漪/尾流/泡沫/反射/折射/闪点）
- 附录 G：蒙皮人物与船动画（IK 链、姿态公式、蓑衣条件）
- 附录 H：资产清单（字节精确）
- 附录 I：E57 NaN 硬化模板（补丁机制 / `lhSane` / 对账门禁）

⛔ 附录数值是**移植对账基线**：实现必须逐值一致；上游更新时重跑提取脚本重新对账。

---

*本文为方案文档；落地纪实进 `docs/technical-overview.md` §10（新编号），CHANGELOG 只写做了什么。*
