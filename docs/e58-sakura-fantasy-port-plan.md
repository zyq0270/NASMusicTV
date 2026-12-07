# E58「樱花幻境」开发方案 —— sakura-fantasy 一比一移植

> **版本**：v1.0（2026-12-07 初稿）
> **上游**：[sakura-fantasy-main](file:///D:/hxzhang/MyGithubSoftware/sakura-fantasy-main)（桜幻想，Sakura Fantasy）
> **效果编号**：`"58"`（E57「灯塔」占 `"57"`，`"58"` 为下一个空号）
> **状态**：方案待评审 —— 本文是**我们自己的移植方案**（不含上游代码本体）⇒ 属公开文档，两分支一致。

---

## 一、目标与口径（所有者裁决，2026-12-07）

1. **一比一复刻**：上游的几何、着色器数学、资产、时序、关键帧**逐字移植**，不引入自创分层 / 替代路径 / 简化变体。
   （与 E50「千里江山」的「忠于上游 vs 旧路径」双轨不同 —— E58 **只有一条路径**。）
2. **外语文案全部翻译成中文**：效果内所有日文 / 英文 UI 字符串、地名、注释一律中文呈现
   （如「樱并木」「太鼓桥」「千本鸟居」「竹幽谷」「鸟居群」「神树湖」）；
   **几何 / 着色器 / 数学 / 时序数值不变**，只换文案层。
   ⛔ 上游原项目 `sakura-fantasy-main` 本身不动。
3. **场景组合切换参照 E52「旷野公路」**：遥控器上下键循环切换「季节 × 天气 × 视角（地点）」组合，
   实现不同场景；标签徽章 + 三阶段交叉淡化（细节见 §四）。
4. **性能参照 E57「灯塔」**：本效果资源开销**显著大于**灯塔（全 3D 场景 + 水面反射 / 折射 + 植被 +
   7000 实例粒子 vs 灯塔的单 pass 天空海面），按灯塔实测手段做性能预算与自适应降级（§九）。
5. **音频反应是净新增**：上游**没有任何频谱 / FFT 反应层**（它是生成式音乐）⇒ 移植时新建，
   数据源复用本仓 `AudioFrame`（§五）。

## 二、上游项目画像（调研结论）

| 维度 | 事实 |
|---|---|
| 内容 | 坐在屋形船（ reed-roofed boat ）上漂流日本河谷，7 处地点 × 四季 × 时辰光照 × 5 天气，生成式 koto / shakuhachi / shō 配乐 |
| 技术栈 | 纯 JS 模块 ~10k 行，three.js **r186（仅 WebGL2）**，手写多 pass 管线，无引擎无框架 |
| 渲染管线 | 阴影(2048² PCF) → 平面反射(半分辨率 + 斜裁) → 不透明场景(**HDR half-float MSAA**) → 色彩+深度拷贝 → 水面 pass → 透明 FX → 后处理(13-tap bloom + 日光 shaft + 合成着色器) |
| 材质系统 | 单一共享 uniform 集 `U`（`core/shared.js:17-53`，~20 个 uniform），经 `patch()`（`core/shared.js:194-249`）的 `onBeforeCompile` shader-chunk 手术注入**每个**材质 |
| 粒子 | 7000 实例花瓣/叶/雪/雨，顶点着色器驱动，CPU 每帧只写 4 个 float 权重 |
| 世界生成 | 确定性、Web Worker 线程池（≤10），`world/generate.js` + `gen.worker.js` |
| 音频反应 | **不存在**（grep `analyser\|FFT\|spectrum` = 0 命中） |
| 许可 | 代码 **MIT**（Copyright 2026 Bill Chan）；资产全部可再分发（CC0 为主，CC BY 4.0 若干 ⇒ 署名表见 `CREDITS.md`） |
| 资产量 | `public/assets/` 135 MB / 135 文件：tex 56 WebP(24MB)、models quick 9 GLB(5.7MB)、models/hi 9 GLB(**88MB**)、audio 56 MP3(3.9MB)、basis 转码器(0.55MB) |

**许可结论**：MIT + CC0/CC BY ⇒ **可公开**（同 E50 千里江山先例）⇒ E58 代码与资产放 `main`，
每个移植文件带「移植自 …（MIT / CC BY，署名）」头。⛔ 不是 E51/E52 式的私有分支问题。

**资产取舍**：hi 层（88MB，boat 25MB / 狛犬 16MB×2）**整体丢弃**；quick 层 ~34MB 也要为电视降采样
（§八）。上游的两级流式加载 + 帧时间治理器值得原样移植（`core/pipeline.js:98-225`）。

## 三、总体架构

### 3.1 为什么 raw GLES30，不用 WebView

E41「世界」的教训（`AppSettings.kt:279-292` 的裁决记录）：创维 9R54_G8S（Android 5.1.1，
系统 WebView = Chrome 39）上 WebView + WebGL **只画第一帧后永不更新**，三条路全部排除。
上游 three.js r186 **仅 WebGL2** ⇒ WebView 方案在老电视上必黑屏。
GLES30（ES 3.0）与 WebGL2 能力等价 ⇒ **手工移植到 raw GLES30**（同 E57 灯塔的路线）。

### 3.2 包结构（参照 E57 灯塔的独立包惯例）

```
app/src/main/java/com/nasmusic/tv/visualizer/sakura/
├── SakuraRenderer.kt          # GLSurfaceView 渲染器（实现 requestEnvSwitch/currentEnvLabel）
├── SakuraGLSurfaceView.kt     # Surface 级 setFixedSize 缩放（E57 同款）
├── SakuraGlScene.kt           # GL 线程场景：管线 pass 表 + 帧循环
├── SakuraQuality.kt           # 质量阶梯（E57 9 级模板）
├── SakuraAdaptiveQuality.kt   # 自适应治理器（纯 JVM + 单测）
├── SakuraSceneTable.kt        # 季节×天气×视角 组合表（数据驱动，同 HighwayEnvironmentCatalog）
├── SakuraEnvTransition.kt     # 三阶段交叉淡化状态机（纯 JVM，同 HighwayEnvTransition）
├── world/                     # 地形 / 植被 / 建筑 / 人物（上游 world/*.js 的移植层）
├── fx/                        # 花瓣/叶/雪/雨 顶点着色器粒子
└── glsl/
    ├── SakuraShaders.kt       # 组装器（硬化补丁在此，E57 同款纪律）
    └── SakuraGlsl.kt          # 生成物（⛔ 不得手改）
```

⚠️ **Kotlin 注释里写目录通配不要带 `**`**（可嵌套注释坑，AGENTS.md 有案）——写 `assets/sakura/`。

### 3.3 渲染管线移植表（上游 pass → GLES30 等价）

| 上游 pass（`core/pipeline.js`） | GLES30 等价 | 备注 |
|---|---|---|
| 阴影 2048² PCF | 同 | 深度纹理 DEPTH_COMPONENT24 |
| 平面反射（镜像相机 + 斜裁近面） | 同 | 半分辨率 RT；`world/water.js:112-120` 斜裁公式逐字移植 |
| 不透明场景 HDR MSAA | RGBA16F + 运行时探测，不支持则 RGBA8 降级（E57 `probeHalfFloatTargets` 同款） | MSAA 在弱 GPU 上可关 |
| 色彩+深度拷贝 | 拷贝到单通道 RT（折射采样用） | |
| 水面（折射/反射/尾流/岸线泡沫） | 同 | **最硬的墙**（§七-2） |
| 透明 FX（7000 实例） | `glDrawElementsInstanced` + 顶点着色器驱动 | CPU 每帧 4 个权重 |
| 后处理（bloom 13-tap + 日光 shaft + 合成） | 同 | bloom 1/4 分辨率（E57 同款） |

## 四、场景组合系统（参照 E52 上下键切换）

### 4.1 组合表

上游维度：**季节 4**（樱春/青夏/红叶秋/雪白冬）× **天气 5**（晴/阴/雨/雪/雾，上游 `environment.js` keyframes）× **地点 7**（樱并木/太鼓桥/塔村/竹幽谷/千本鸟居/神树湖 + 河道）。

组合表做成**数据驱动**（同 `HighwayEnvironmentCatalog`）：`SakuraSceneTable` 由上游 `environment.js` 的 keyframe 表生成脚本产出（`scripts/e58/e58_scene_extract.mjs`，私有分支），门锁定 `SakuraSceneTableGateTest`。

**文案全中文**（§一口径）：枚举键保留上游 key 作为内部标识，显示名一律中文。

### 4.2 输入链路（E52 同款，舞台零改动）

1. `VisualizerStage.kt:421-481` 的 `onPreviewKeyEvent` 按主题加一个分支：
   `VisualizerTheme.SAKURA_FANTASY` 的 UP/DOWN → `renderer.requestEnvSwitch(delta)`。
   （E52 是上下都随机重掷；E58 采用**方向语义**：UP=下一组合、DOWN=上一组合 —— E50 `applyQianliColorVersion(±1)` 先例。）
2. 手机竖滑同链路（`VisualizerStage.kt:496-524` 的单一垂直检测器）。
3. `VisualizerRenderer.kt:67-78` 的默认空方法已存在 ⇒ 渲染器实现 `requestEnvSwitch` / `currentEnvLabel` 即可，**舞台零改动**。
4. **防抖是结构性的**（E52 同款）：渲染器置 volatile 标志，GL 线程每帧消费一次；转换中再按键只记 `pending`，转换完成后补一次 ⇒ 长按 ≈ 每转换周期一次，绝不连发。
5. **切换永远走三阶段交叉淡化**（`HighwayEnvTransition` 模板）：淡出 0.5s → 白帧重建 → 淡入 0.5s（alpha>0.995 时跳过中间帧）。⛔ 不硬切。
6. **标签徽章**：舞台 2Hz 轮询 `currentEnvLabel()` → 右下角 `EnvLabelBadge`，显示如「樱并木 · 春 · 晴 · 舟游」。

### 4.3 自动切换

切歌时自动顺序进位（`envCursor = (envCursor+1) % envCount`，E52 同款），手动切换不持久化（内存态，重建渲染器即重置）。

## 五、音频反应层（净新增工作）

上游无此层 ⇒ 按本仓既有分析层接：

- **数据源**：`AudioFrame`（`visualizer/AudioFrame.kt`）—— 显示通道（64 段 gamma 压缩）+ 律动通道（`bass`/`mid`/`treble`/`energy` 线性）双通道铁律：**律动必须用线性通道**，显示通道只做视觉。
- **语义映射**（上游 uniform 集 `U` 的自然挂点）：
  | 频段 | 挂点 | 视觉 |
  |---|---|---|
  | `bass` | 水面 roughness / 尾流能量 / Kelvin 波幅 | 低音 → 水波 |
  | `mid` | FX 权重 `uPetal/uLeaf/uSnowFall/uRainFall` | 中音 → 落瓣/落叶密度 |
  | `treble` | 灯笼/萤火闪烁、水面高光频闪 | 高音 → 灯火明灭 |
  | `energy` | 风/雾 uniform、水面整体起伏 | 整体 → 风与雾 |
  | `beat`/`pulse` | 船身起伏、灯笼脉冲 | 节拍 → 舟与灯 |
- ⛔ **不新增 `RECORD_AUDIO` 权限、不用 `AudioRecord`/`Visualizer`**（E41 裁决口径：复用既有分析层，零新增权限零新增依赖）。

## 六、three.js 免费赠品的替代

上游依赖 three 的：场景图、GLTF 加载、instancing、矩阵合成、视锥剔除。移植时手写 mini scene graph（ Kotlin），GLTF 离线预解码为顶点缓冲（§八），世界生成是纯数学 + RNG（最容易的部分，正常线程即可，不必 Worker）。

## 七、三大硬墙与对策

1. **`patch()` 材质系统**（`core/shared.js:194-249`）：每个材质是 three Standard/Lambert + ~10 处 shader-chunk `#include` 替换 + `customProgramCacheKey`。raw GLES30 无 chunk 注入架构 ⇒ **预算 ~15 个手写 shader**（地形/植被卡/草/水/天/船/人物/道具/落瓣粒子/粒子/合成）。GLSL 主体大多可直接搬（已是 GLSL ES），chunk 注入架构没有等价物。
2. **水面 pass**（`world/water.js` 589 行）：平面反射 + 斜裁近面 + 折射采样拷贝 RT + 流向平流的涟漪法线 + Kelvin 尾流 + 岸线泡沫 + 花瓣水面 rafting —— 四 RT 编排。Kotlin 侧预计 **2–3 倍行数**。分阶段：先折射+反射，再尾流，最后泡沫/rafting。
3. **船与人物蒙皮**（`figures.js` 905 行）：双骨 IK + 蒙皮网格 ⇒ 着色器内关节矩阵蒙皮 + IK 求解移植。
4. **资产重量**：135MB → hi 层丢弃；quick 层纹理为电视降采样（§八）。

## 八、资产方案

| 项 | 方案 |
|---|---|
| hi 层 GLB（88MB） | **丢弃**，不上电视 |
| quick 层 GLB（5.7MB，boat 主导） | 离线解码为顶点缓冲 + ETC2/ASTC 纹理（⛔ 不带 KTX2/meshopt/basis 转码器进 APK） |
| tex 56 WebP（24MB） | 降采样到电视档（长边 ≤2048，植被 atlas 更小）；BitmapFactory 在 API 22 可解 WebP |
| audio 56 MP3（3.9MB） | **不移植**（上游自生成配乐；本仓播放用户自己的音乐） |
| fonts | 不移植（效果内不渲染文字；标签徽章走 Compose 字符串资源） |
| 署名 | CC BY 4.0 项（狛犬 ×2、6 段录音）逐字搬 `CREDITS.md` 表格进 `docs/archive/e58-asset-attribution.md` |

## 九、性能预算与优化（参照 E57 灯塔实测手册）

E58 开销**大于**灯塔，按灯塔验证过的手段全套带上：

1. **Surface 级 `setFixedSize` 缩放**（`LighthouseGLSurfaceView.kt:17-26`）：主画布 = Surface buffer 本身，缩小后合成器硬件放大（一次 pass）；⛔ 永远不做 FBO→blit（两次 fill pass）。**第一天就接线**，不许原生分辨率。
2. **质量阶梯 + 自适应治理器**（`LighthouseQuality` 9 级 + `LighthouseAdaptiveQuality` 纯 JVM 版）：预热 8 帧；窗口 ≥50 帧或 ≥4 帧且 ≥1.5s；均值 >22ms 降级（>4× 跳 2 级、>12× 跳 4 级）；8s 舒适（<17.5ms）后升级探针，失败回退 + **黑名单该级**（防振荡）。阈值照抄灯塔。
3. **真实 dt 时间轴**（⛔ 不固定步长）：clamp ≤1/30s 前 3 帧、≤1s 之后 —— 1.4fps 时固定步长会让整个叙事慢放 21%。
4. **一次性重活后台线程**：噪声体 / 世界生成 / 网格烘焙（E57 噪声体曾每帧生成数百 ms）。
5. **RGBA16F + 运行时探测 + RGBA8 兜底**（bloom 必须 HDR；探测失败降级不黑屏）。
6. **独立低分辨率子目标**：天空带、反射（320×160 起步）、bloom 1/4 分辨率。
7. **网格抽稀 + 着色器 LOD**：`aSpacing` 驱动波浪 LOD，抽稀视觉免费（灯塔海面 448×336 → 2×/4×）。
8. **光步神圣不可减**（所有者 2026-12-06 裁决「观感优先」）：fps 不够**先砍主画布像素**，⛔ 不砍光照步数（实测砍步数反而亮化暴风雨夜 +13% 天空 / +52% 海面反射）。步数档位改动必须**像素级 A/B**，不许算术外推 —— 灯塔在创维电视上砍采样点**零 fps 收益**（瓶颈不在那）。
9. **重建/链接帧排除统计**（skipFrames + `lastNs` 重置），防 shader 重链接被误判为慢。
10. **GL 线程自测 FPS**（`renderFps()`，防「徽章 59fps 实际 6.5fps」的 E52 教训）。
11. **NaN 硬化在组装器**：精确文本补丁 + 命中数断言（`SakuraShaders`），`SakuraGlsl.kt` 保持与生成物逐字节一致。PowerVR 上 `min`/`clamp` 保 NaN（黑块），Adreno 丢 —— 分母加 `max(x, 1e-6)` 连续延拓、`isnan()` 三元出口只加在 HDR 产出点。
12. **设备钉住 A/B**：`adb shell settings put global nasmusic_sf_level N`（同 `nasmusic_lh_level` / `nasmusic_hw_scale` 先例）。

**E58 预算表**（待真机校准，先按灯塔 3× 估）：

| 项 | 预算 |
|---|---|
| 主画布像素 | ≤3M（1080p 电视 L≈0.53 起步） |
| FBO 总字节 | HIGH ≤ 60MB / MEDIUM ≤ 35MB（E57 40/26 的 1.5×） |
| draw call | ≤ 40（植被 instanced，场景分块剔除） |
| 程序数 | ≤ 16（含 LOW 档） |
| 纹理内存 | ≤ 30MB（降采样后） |

**老电视（创维 5.1.1 / PowerVR G6110）现实**：纹理采样受限（~11–13ns/次 texture()）⇒ 降采样 + 抽稀优先；实测灯塔砍步数零收益 ⇒ **一切档位改动必须真机验证**。

## 十、API 22 / 老电视兼容

- GLES30 = WebGL2 等价 ⇒ 能力可行；⛔ 不用 WebView（§3.1）。
- 半浮点 RT / MSAA / instancing 都是 ES3 特性，API 22（GL ES 3.0 在 5.0+ 均有）可用。
- 观感优先裁决下的降级序：主画布像素 → 反射分辨率 → 植被密度 → 抽稀 → 档位（**永不黑屏、永不硬切**）。
- ⭐ 老设备兼容基线（所有者 2026-11-16 裁决）：核心功能不受损；本效果属重型 3D ⇒ 低档设备明确降级或隐藏，**不出现「选项可见、切过去就故障」**。

## 十一、接入点清单（改动面）

| 文件 | 改动 |
|---|---|
| `data/model/AppSettings.kt:188` | 枚举加 `SAKURA_FANTASY(R.string.visualizer_theme_sakura_fantasy, "樱花幻境", Tier.ULTRA, "58", needsParticleBudget = false)`（重型 3D + FBO ⇒ ULTRA 同 E57；粒子是 GL instancing 不读 `maxParticles` ⇒ ⛔ 别标 true） |
| `VisualizerRendererFactory.kt` | `create()` 加分支 → `SakuraRenderer`（⚠️ 私有分支上此文件被覆盖层掩蔽 ⇒ **两处同改**，见 AGENTS.md 覆盖层纪律） |
| `ui/components/VisualizerStage.kt:421-481` | `onPreviewKeyEvent` 加 SAKURA 分支（上下键 → `requestEnvSwitch(±1)`）；私有分支上该文件同样被掩蔽 ⇒ 两处同改 |
| `visualizer/RenderContext.kt` | 无需改动（E58 状态自持；如需季节种子等字段按 E50/E56 口径加直写字段，不进 `update()`） |
| `values/strings.xml` + `values-en/strings.xml` | 双语显示名（E57 先例：`visualizer_theme_sakura_fantasy`）；⛔ 漏 `values-en` 编译过、运行时崩（`VisualizerThemeStringsGateTest`） |
| `VisualizerRenderer.kt:67-78` | 零改动（默认方法已存在） |
| `docs/visualizer-effects-list.md` | 加 E58 行 + 三处计数（总套数 31→32、各档、公开可选） |
| `CHANGELOG.md` | 落地后按惯例（只写做了什么） |

⚠️ **私有分支同步**：`VisualizerRendererFactory.kt` / `VisualizerStage.kt` 被覆盖层掩蔽 ⇒ 仓库与覆盖层**必须同时改**，`python scripts/sync_private_overlay.py --check` 须 0 漂移；文档走「main 写一份 → `git checkout main -- <路径>` 覆盖」。

## 十二、门禁测试清单

**新增**：

| 测试 | 锁什么 |
|---|---|
| `SakuraSceneTableGateTest` | 组合表完整性（季节×天气×视角枚举、key 互异、中文显示名互异） |
| `SakuraEnvTransitionTest` | 三阶段状态机（淡出→白帧→淡入、pending 折叠、方向语义 ±1、回绕） |
| `SakuraAdaptiveQualityTest` | 治理器行为（预热/跳级/探针/黑名单/暂停免疫）—— 纯 JVM 照抄灯塔版 |
| `SakuraShaderDumpTest` | 导出全部程序到 `app/build/sakura-shaders/`，离线无头浏览器复现 + NaN 探针（灯塔同款） |
| `SakuraUniformUploadGateTest` | 每个 uniform 上传类型 vs 声明一致 + 声明全覆盖（灯塔血的教训：`glUniform4f` 进 `vec2` 静默被拒） |
| `SakuraAssetHygieneTest` | APK 内无 KTX2/转码器/hi 层资产；纹理降采样上限 |
| `SakuraWaterUniformGateTest` | 水面 uniform 口径（雾距/折射/反射逐上游值） |

**修改计数**：

- `VisualizerThemeTest`：`entries.size` 31→**32**；`selectable` 基线 28→**29**（开关全关）；编号互异 31→32；显示名互异 31→**32**。
- `VisualizerThemeStringsGateTest`：自动覆盖（新枚举必须双语）。
- `FxCoverageScanTest`：渲染器计数 28→**29**（E58 在独立包 `sakura/`，与灯塔同口径计入）。
- `StarrySkyTest` 注册链硬计数：同步 +1。
- `PrivateOverlayDriftGateTest` / `OverlaySourceListGateTest`：覆盖层同步后必须绿。
- `python scripts/check_doc_parity.py`：文档两分支 0 差异。
- `python scripts/kotlin_comment_balance.py`：**每次改 Kotlin 后、跑 Gradle 前**（`**` 注释坑）。

## 十三、里程碑

| 阶段 | 内容 | 验收 |
|---|---|---|
| M0 方案评审 | 本文档定稿 | 所有者签字 |
| M1 骨架 | 枚举/工厂/舞台分支/双语/质量阶梯/自适应治理器（纯 JVM 全单测绿） | 编译 + 门禁绿；黑屏占位船在电视上跑起自适应 |
| M2 场景表 + 输入 | 组合表生成脚本 + 上下键循环 + 标签徽章 + 三阶段淡化 | 单测 + 手机竖滑/电视上下键实测 |
| M3 天与水 | 天空 keyframes + 水面 pass（反射/折射/尾流） | 离线 shader dump 复现与上游像素对账 |
| M4 世界 | 地形/植被/建筑/人物（IK 蒙皮） | 分 chunk 移植逐个对账 |
| M5 FX + 后处理 | 7000 实例落瓣/雨雪 + bloom/合成 | 帧预算达标（§九表） |
| M6 音频反应 | §五映射接入 AudioFrame | 节拍→舟/水、低音→波、中音→瓣、高音→灯 可感知 |
| M7 真机验收 | 创维电视 + 手机 | fps 达标、降级序可用、无黑块、API 22 可用 |
| M8 收尾 | 门禁全绿 + 覆盖层同步 + 文档两分支一致 + CHANGELOG | CI 绿 |

## 十四、风险与开放问题

1. **水面 pass 是最大不确定性**（上游 589 行四 RT 编排）⇒ M3 单独里程碑、像素对账先行。
2. **蒙皮 IK**（`figures.js`）若无上游骨骼数据可考，先做船、人物可降级为静态（待所有者裁决：1:1 口径下人物是否必须动）。
3. **上游「视角」含义**：上游是相机导演（boat journey 的镜头切换），不是用户视角旋转；E58 的「视角」维度建议映射为**地点/机位**（7 处），上下键在组合表内循环 —— 具体维度命名待 M2 定稿。
4. **纹理降采样比例**待真机内存实测（§九预算表）。
5. hi 层丢弃 ⇒ 上游「full tier」画质在电视上不可达，文档如实标注。
6. E58 属重型 3D ⇒ ULTRA 档门控（同 E41/E57 理由：低档设备不给可见入口）。

---

*本文为方案文档；落地纪实进 `docs/technical-overview.md` §10（新编号），按 CHANGELOG 惯例只写做了什么。*
