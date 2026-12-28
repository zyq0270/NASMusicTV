# 可切换界面风格（UI 皮肤）开发文档

> 文档版本：**v1.8**（评估级 · 未实施） · 最后更新：2026-12-28 · 变更记录见 [附录 A](#附录-a-文档版本与变更记录)
> 状态：**评估级（设计已闭环，未实施；P2 / L2 / L3 阶段评审项见 §8）** · 2026-12-28
> 触发：所有者提出「参考抖音《5种超好玩的UI风格｜附组件库名称》，希望能支持切换界面风格，先评估是否可行」
> 参考视频：<https://v.douyin.com/DZ35N2w0vVA/>（《5种超好玩的UI风格｜附组件库名称》，@一只青（AI版））
> 当前基线：分支 `main`，`CHANGELOG` 顶版 `v2.40.8`（**文档版本与 APK 版本独立编号**；本特性交付时升级大版本号，见 §0.5）；本文档**未改动任何源码**，代码基线 = `v2.40.8` 提交 `ee44a09`（HEAD 为本文档 v1.7 提交 `7b9c363`；工作树另有歌词对比度相关的未提交改动，含 `app/build.gradle.kts` lint 配置、`VinylCover.kt`、`NowPlayingScreen.kt` 与三份文档，与本特性无关，去留待所有者裁决）。
> 关联活文档：`docs/technical-overview.md`、`docs/conventions-adaptive-ui.md`；历史参照：`docs/archive/light-theme-plan.md`（浅色主题改造，同一套机制的成功先例）。

**文档导航**

| 章节 | 内容 | 主要读者 |
|---|---|---|
| §0 | 结论、推荐路线、范围、术语 | 决策者 |
| §1–§2 | 参考素材核查、现状实证 | 决策者 / 开发 |
| §3 | 设计总纲：Theme 是什么、10 个维度、三层归属、设置页入口设计、显隐与位置表达 | 开发 |
| §4 | 风格封装与枚举加载（一风格一文件） | 开发 |
| §5 | 整体重排设计（Slot 化 + 布局表） | 开发 |
| §6 | **第一步开发实施手册**（可开工：文件清单 / 签名 / 改造点 / 门禁 / 验收） | 开发 |
| §7 | 后续阶段：五套风格与重排落地 | 开发 |
| §8 | 决策口径与阶段评审项 Q1–Q7 | 决策者 |
| §9 | 第一步开发任务清单（可勾选 · 进度追踪） | 开发 |
| 附录 A | 文档版本与变更记录 | 全体 |

---

## 0. 结论与范围

### 0.1 可行性判定

**可行，且比从零做主题容易得多；但「直接接入这 5 个组件库」不可行，也不应该做。**

| 问题 | 判定 | 依据 |
|---|---|---|
| 能不能支持运行时切换界面风格？ | ✅ **机制已经现成** | 项目已建立 `NasPalette` + `LocalNasPalette` + `NasMusicColors` composable getter 垫片，**1273 处 / 94 个文件**自动跟随当前调色板；浅色主题正是靠这套机制「业务代码零改动」落地的（§2） |
| 能不能做出参考视频里的 5 种风格？ | ✅ **可行，但要分层移植** | 5 套仓库全部是 Web（React / CSS / TS）技术栈，Android Compose 无法直接依赖；只能**提取视觉语言（配色、几何、描边、动效节奏）**，用 Compose token + 壳组件重写（§1） |
| 能不能做成「5 套风格 × 完整换肤」？ | ⚠️ **可行，但必须控制深度** | 149 个 UI 文件逐页重绘 = 5×149 组合爆炸；正确做法是把风格收敛到**色板层 + 形状/动效 token 层 + 约 10 个壳组件装饰层**，绝大多数业务页面零改动自动换肤（§3） |
| 能不能「一个风格文件控制所有界面整体重排」？ | ✅ **可行，需 Slot 化** | `AppRoot.kt:348` 的裸 `Column` 本就是「顶栏 / 内容 / 底部槽」雏形；把核心 5 页拆成具名 Slot（抽壳，不重写现有 6 个主页面合计 8873 行业务逻辑），风格文件声明 `AppLayoutSpec` 布局表即可（§5） |
| 合规上有没有坑？ | ⚠️ **有，必须去 IP 化** | `zelda-hyrule-ui` 为 MIT 但自带免责「粉丝学习作品，Zelda 商标归 Nintendo」；动森风同理。**只借视觉语言，不复制源码 / SVG / 图标 / 字体 / 商标**（§1.1） |

### 0.2 推荐路线

**能力分三级（P0 / P1 / P2），整体重排另分三级（L1 / L2 / L3）；交付范围已裁决为 P0 + P1 五套全量（见 §0.5 / §8 Q1），实施时按「先 2 套验证机制、再补齐其余 3 套」推进，不作为交付范围缩减。版本落点见 §0.5：本特性为大改动，P0 + P1 合入交付 = `v3.0.0`。**

| 阶段 | 内容 | 详见 |
|---|---|---|
| **P0 机制骨架** | `ThemeMode`（明暗）× `UiStyle`（风格）双轴；`NasPalette` 扩为每风格两档；新增 `LocalNasStyle`；`CLASSIC` 逐字节登记现有界面；设置页新增「界面风格」入口；DataStore + 备份兼容。**不改业务页面与既有形状令牌** | §6 |
| **P1 五套风格落地** | 5 套 `NasPalette` + 5 组 `NasStyle`（含描边 / 阴影 / 装饰 / 显隐 / 位置策略）；壳组件差异化；对比度门禁覆盖全部 `(style, mode)` 组合 | §7.1–§7.3 |
| **P2 深度定制（可选）** | 内置合规开源字体、手绘不规则描边、主题专属封面框与空状态插画、局部背景纹理烘焙 | §7.4 |
| **L1 框架层重排** | `AppShellScaffold` 替代 `AppRoot.kt:348` 裸 Column，按 `chrome` 槽序渲染 | §5.2、§7.5 |
| **L2 页面层 Slot 化** | 核心 5 页（Home / Library / Settings / Mine / NowPlaying）拆具名 Slot | §5.4、§7.5 |
| **L3 重排能力启用** | 风格切换接入 `LocalAppLayout`，验证重排生效 | §5.3、§7.5 |

### 0.3 范围边界

- 全屏可视化舞台（`VisualizerTheme` 现 34 项）与写真模式：恒深色，**不随 UI 风格变**。
- 沉浸播放页 / K 歌页 / MTV 页：沿用 `ForceDarkPalette` 与歌词背景自适应选色，避免与刚落地的歌词对比度方案冲突。
- 不新增 `Screen` 枚举、不改导航栈与返回逻辑、不改播放/下载/备份数据协议（仅备份 JSON 增一个可空字段 `uiStyle`）。
- 公共常量与公共尺度（焦点环 3dp、间距 8 档、字号 8 档、`pagePadding` 三形态）**不复制进风格文件**（§3.5）。

### 0.4 术语表

| 术语 | 含义 |
|---|---|
| `ThemeMode` | 明暗三态：`SYSTEM` / `DARK` / `LIGHT`（既有，`data/model/ThemeMode.kt`） |
| `UiStyle` | 界面风格枚举：`CLASSIC`（基线）+ 5 套参考风格（§3.1） |
| `NasPalette` | 22 字段语义色板（21 颜色 + `isLight`），现有 `NasPalettes.Dark` / `Light` 两套冻结 |
| `NasStyle` | 风格令牌集合（形状 / 描边 / 阴影 / 排版 / 动效 / 装饰 / 密度 / 位置 / 显隐） |
| `UiStyleDefinition` | 一个风格包 = dark/light 两档 `NasPalette` + 一份 `NasStyle` + 可选 `AppLayoutSpec` |
| `NasStyleRegistry` | 风格注册表：`UiStyle` → `UiStyleDefinition`，编译期静态注册、运行期按需解析 |
| `CLASSIC` | 第一套风格 = 当前线上外观逐字节登记，回归基线 |
| Slot | 页面具名内容槽（如 `HOME_HERO`、`NP_LYRICS`、`TOP_BAR`） |
| `AppLayoutSpec` | 风格文件里的全局布局表：框架槽 + 各页面 Slot 顺序/显隐/权重 + 导航/栅格/浮层策略 |
| 公共常量 / 公共尺度 | 所有风格共享、不可被风格覆盖的层（§3.2、§3.5） |

### 0.5 版本规划：大改动 ⇒ 升级大版本号

**所有者裁决（2026-12-28）：本次「界面风格 / 换肤」开发是大改动，交付时升级大版本号（遵循 Semantic Versioning：`v2.40.x` → `v3.0.0`）。**

| 项 | 口径 |
|---|---|
| 判定 | 新增第二层风格令牌（`NasStyle` 10 维）、风格注册表、双轴解析（`ThemeMode × UiStyle`）、持久化与备份兼容、设置页新入口、5 套新风格，后续另有整体重排（L1–L3）—— 远超常规 patch 范畴 ⇒ 大版本 |
| 版本落点 | P0 + P1（五套风格全量）合入交付 = **`v3.0.0`**；P2 深度定制与 L1–L3 整体重排在 `v3.x` 内滚动交付（各自独立评审，不阻塞 3.0.0） |
| `CHANGELOG` | 遵守既有格式与规则：新开 `## [v3.0.0]` 版本段，段内只写「做了什么」（如「新增界面风格切换（N 套风格 × 深浅双轴）」），⛔ 不写根因 / 实现方式 / 类名 / 内部机制 / 门禁判据（细则归 `docs/technical-overview.md` 的变更纪要章节） |
| 文档编号 | 本文档版本（v1.x）与 APK 版本仍**独立编号**，互不影响 |

> 版本号变更动作本身在 `app/build.gradle.kts`（versionCode / versionName）与 git tag 完成，属发版机械动作。

---

## 1. 参考素材核查（5 个组件库）

五个仓库均已逐一核对存在性与技术栈，结论一致：**均为 Web 前端项目，无 Android / Compose 产物**，只能把视觉规范提炼为 Compose token，不能直接依赖。

| # | 视频名称 | GitHub 仓库 | 实际技术栈 | 视觉语言要点 | 许可 / 合规 | 对本项目可移植性 |
|---|---|---|---|---|---|---|
| 01 | 奇幻冒险风 Zelda Hyrule UI | `chaos-xxl/zelda-hyrule-ui` | React 18 + TS + Vite + Less Modules（83 组件，另有 Vue 3 移植） | 暗底、希卡蓝 `#3CD3FC` / 金 `#FFE460` 辉光、衬线标题、几何装饰线与 HUD 规整刻线 | MIT，但仓库明示「粉丝学习作品，Zelda 商标归 Nintendo」 | **中**：色板/刻线/描边可抽象；HUD 组件与游戏资产不可搬 |
| 02 | 动森海岛风 Animal Island UI | `guokaigdg/animal-island-ui` | React 19 + TS（npm 包，另有社区 Flutter 移植） | 卡片式圆角、柔和奶油/草绿/暖橙、手绘感图标、轻快弹跳、气泡与木牌边框 | MIT，声明原创资产、与游戏公司无关联 | **中高**：圆角/配色/阴影/弹跳动效最贴近现有扁平体系；图标与插画不搬 |
| 03 | 复古像素风 RetroUI | `Dksie09/RetroUI` | React / Next.js + Tailwind CSS（`pixel-retroui`） | 硬直角、粗像素描边、错位硬阴影、点阵字体、高饱和撞色 | BSD 3-Clause | **中**：直角/硬阴影/高饱和色板易做；**缺字体资源**（本项目无 `res/font`），TV 大屏点阵字需谨慎 |
| 04 | 美式漫画风 Kaboom UI Kit | `Gorupa/kaboom-ui-kit` | 纯 CSS 单文件（无 JS / 无框架），核心开源、50+ 组件与动效为付费层 | 粗墨线边框、CMYK 错位阴影（青/品红/黄）、Ben-Day 半调网点、对话框气泡 | 仓库核心 MIT（付费层不在内） | **中低**：粗描边与错位阴影可做；半调网点与手绘抖动边缘在 TV 上需防摩尔纹与性能损耗 |
| 05 | 科幻太空风 Cosmic UI Lite | `furic/cosmic-ui-lite` | 原生 TS/JS + HTML/CSS（无框架） | 切角 HUD、SVG 流光边框、蓝青宇宙渐变、粒子闪光、信息角标 | 需实施前复核许可证 | **高**：与现有暗色青绿品牌色、频谱舞台、HUD 气质最接近，改造成本最低 |

> 视频原话「把喜欢的组件库发给 AI，让它参考这套风格来设计页面」——本项目的正确等价做法是**把这些仓库的视觉规范（色彩、圆角、边框、动效）提炼成 Compose token 表**，而不是把 Web 组件搬进 Android。

### 1.1 合规结论（⚠️ 有条件通过）

- **不引入任何参考仓库的源码、CSS、SVG、图标、字体、截图或美术资源**；仅抽象「配色区间 / 几何语言 / 描边与阴影 / 动效时长」等设计思想。
- **风格命名去 IP 化**：不使用 Zelda / Animal Crossing / 动森 / 塞尔达等商标字样作为产品内可见名称（内部代码名中性：`ADVENTURE` / `ISLAND` / `PIXEL` / `COMIC` / `COSMIC`，对应界面名见 §7.1）。
- **裁决（已闭合）**：本节已禁止引入任何上游源码 / 资产，5 套仓库均仅作「配色区间 / 几何语言 / 动效节奏」的视觉思想参考，许可证差异不构成实施门禁（含未核实许可的 `cosmic-ui-lite`）；实施时在 `docs/` 留档出处即可，⛔ 不因许可证复核卡住开工。
- 与项目既有 E51 上游衍生源码裁决口径一致：**含不可再分发上游衍生资产的包只在本机用，不因换肤引入新的分发风险**。

---

## 2. 现状核查（全部对源码验证）

### 2.1 事实表

| # | 事实 | 证据 | 对换肤的影响 |
|---|---|---|---|
| F1 | 颜色系统已是 composable getter 垫片 | `ui/theme/Theme.kt:168-256`，`NasMusicColors` 23 个 composable getter（21 色 + `DialogScrim` / `DialogPanel`） | **核心利好**：把 `LocalNasPalette` 换成任意 `NasPalette`，**1273 处 / 94 个文件**自动跟随，无需逐页替换（`:163` 注释仍写「1228 处」为历史口径） |
| F2 | `NasPalette` 现有 22 字段（21 颜色 + `isLight`），两套冻结 | `Theme.kt:43-136`（`NasPalettes.Dark` / `Light`） | 扩到 5 套风格只需新增数据对象；深色 hex 已被 `ThemeContrastTest:121` 逐字节冻结，**不得改动** |
| F3 | 明暗三态 + 持久化 + 备份迁移已完备 | `data/model/ThemeMode.kt`、`AppPreferences.kt:1027/1113/2683` | 风格开关可沿同一条 DataStore + 备份链路扩展，不需要新建存储体系 |
| F4 | 形状/间距/动效/焦点是**静态对象常量** | `ui/theme/FlatTokens.kt`；引用面：`FlatShape` 366 处 / 72 文件（实际 `FlatShape.*` 读取 294 处 / 71 文件，其中 6 处在非组合对象属性里）、`FlatSpace` 1033 / 86、`FlatMotion` 173 / 53、`FlatFocus` 6 / 3 | 「色」能自动换，「形」不能；P0 形状令牌保持静态、由 `LocalNasStyle` 登记基线，P1 才把 `FlatShape` 改 composable getter 并同步改造 6 处非组合对象属性；2 个测试文件 5 条文本断言的正则均匹配 `= FlatShape.*`，getter 写法仍命中，**无需放宽**（§6.6） |
| F5 | 可点击壳组件高度收敛 | `FocusableSurface` 214 处 / 57 文件；`FocusableSurface.kt` 统一焦点环、容器色、内容色 | 风格化描边/阴影/焦点态可在**这一个组件**内按风格分支实现，覆盖面广且可控 |
| F6 | 少量硬编码颜色 | `ui/` 下剥注释后 `Color(0x…)` 107 处 / 25 文件、`Color.X` 常量 121 处 | 多数属于刻意不随主题变的内容遮罩（`NasOverlayColors`，11 处 / 3 文件）与频谱/写真特例；需分类抽检，不能一刀切替换 |
| F7 | 强制深色区已有隔离层 | `ForceDarkPalette`（`Theme.kt:355`）；真实调用 3 处：`AppRoot.kt:460`（沉浸播放页）、`AppRoot.kt:907`（频谱舞台）、`NowPlayingScreen.kt:316`（K 歌画布） | 频谱 34 个 `VisualizerTheme` 主题、写真/沉浸播放页**不随界面风格变**，避免破坏已裁决的视觉与性能红线 |
| F8 | 对比度门禁已存在 | `ThemeContrastTest`：28 组前景/底（正文 4.5 ×22 / 非文本 3.0 ×2 / 描边 1.8–1.6–2.0 ×4），`ThemeModeTest`、`ThemeBackupCompatTest` | 新增风格必须并入门禁；否则「好玩」会直接牺牲电视远距离可读性 |
| F9 | 备份 Gson 有枚举容错 | `data/prefs/BackupGson.kt`：Gson 解析未知枚举名返回 `null` ⇒ 回落该枚举**首个常量** | 新 `UiStyle` 枚举**首个常量必须是 `CLASSIC`**，确保老备份导入无损 |
| F10 | 无内置字体资源 | `app/src/main` 下 0 个 `.ttf`/`.otf` | 像素风/衬线风无法靠内置字体一步到位；且 minSdk 22 / 离线电视不宜依赖远程字体 |
| F11 | 设备与形态约束 | minSdk 22（电视 5.1.1 / API 22）；`Theme.kt:149-158` 系统栏色按 API 23/26 门槛降级、`MainActivity.kt:242-248` 冷启动窗口底色与系统栏取色；`UiMode` 三形态（TV / 手机横屏 / 手机竖屏） | 风格 token 必须兼容 `LocalDensity` 紧凑缩放、TV 3dp 焦点环、API 22 系统栏 |
| F12 | 已有设置页外观与动效卡 | `screens/settings/GeneralSettingsSection.kt:75-117`（主题三态芯片 + 字号调整） | 风格入口自然落在同一张卡内，无需新增页面或 `Screen` 枚举 |

> **计数口径说明**：本表次数为**含注释 / 字符串的 raw grep** 口径；按「剥注释 + 剥字符串」的可复现口径本轮复核实测为：`NasMusicColors.` 1127 处 / 94 文件、`FlatSpace.` 915 / 84、`FlatMotion.` 114 / 50、`FlatShape.` 281 / 70（标识符 353 / 72）、`FocusableSurface` 206 / 57、`Color.X` 119 / 19、`NasOverlayColors` 8 / 3。**文件数一致、次数口径不同**；实施与门禁以「调用点是否存在 / 收口点是否唯一」为准，不依赖精确次数。

**一句话概括**：「色」的地基已经打好了 90%，「形」的地基是静态常量，风格化装饰是增量工作；真正需要新建的是**第二层 token（style）**、**风格注册表**与**Slot 化重排骨架**。

### 2.2 技术可行性：✅ 通过

浅色主题改造已经证明这套 `CompositionLocal + composable getter` 机制在**不碰业务页面**的前提下能整切换肤。本需求是该模式的一次自然扩展：

```
NASMusicTVTheme(darkTheme, uiStyle)
   ├─ LocalNasPalette  ← NasStyleRegistry.palette(uiStyle, effectiveDark)
   ├─ LocalNasStyle    ← NasStyleRegistry.definition(uiStyle).style
   ├─ LocalLyricsTheme ← lyricsThemeData(palette)
   └─ MaterialTheme(colorScheme = colorSchemeFor(palette))
```

`NasMusicColors.*` 保持**原调用名**（已是 composable getter）；`FlatShape.*` 在 P0 保持静态、P1 再按需改为 composable getter ⇒ 现有 1273 处 `NasMusicColors.*` 调用点零改动，P0 diff 集中在 `ui/theme/`、持久化与设置页；P1 增补形状垫片与约 10 个壳组件，L1 起再改 `AppRoot`。

### 2.3 体验硬边界：⚠️ 三条不可破

1. **电视 10 英尺可读性**：任何风格的所有文字/底色组合必须通过 `ThemeContrastTest` 的 4.5:1（正文）；不是「够热闹就行」。
2. **D-Pad 焦点不退化**：`FlatFocus.ringWidth = 3dp` 为不可降底线，焦点视觉一律 `isFocused && isTVDevice()`，不得引入粘滞焦点；像素风/漫画风的粗描边不得盖住焦点环。
3. **性能红线**：不因风格新增全屏逐像素渐变、离屏层常驻或每帧 `Path()` 分配；漫画半调网点/科幻流光仅允许**预烘焙位图 + 静态缓存**，且沿用离屏层按需挂载策略。

---

## 3. 设计总纲：Theme 是什么

### 3.1 正交双轴：`ThemeMode` × `UiStyle`

**裁决：明暗与风格是两个独立维度，深浅不是不同的风格。**

| 候选模型 | 做法 | 评价 |
|---|---|---|
| **A. 正交双轴（选定）** | `ThemeMode`（SYSTEM / DARK / LIGHT）管明暗；`UiStyle` 管造型、材质、描边、动效；二者在 `NasStyleRegistry` 相乘解析出「风格 × 明暗」的一套 `NasPalette` + 一套 `NasStyle` | ✅ 语义正确、不推翻已上线 `ThemeMode`（含 TV 的 `SYSTEM` 固定深色）、不破坏 `ThemeModeTest` 10 例 / `ThemeBackupCompatTest` 10 例、`CLASSIC × DARK` 逐字节等于 `NasPalettes.Dark` |
| B. 扁平单一枚举（深浅即风格） | 删 `ThemeMode`，把「经典深色 / 经典浅色 / 像素深色 / …」做成 `UiStyle` 的 N 个值 | ❌ 备份迁移链路要重写；用户在风格里找「深色/浅色」违反直觉；`ThemeContrastTest` 深色冻结与 `ThemeModeTest` / `ThemeBackupCompatTest` 全数失效 |
| C. 风格自带明暗开关 | 每个风格自己持有一个 `isDark` 布尔 | ❌ 与 `ThemeMode.SYSTEM` 冲突（系统自动切换时谁优先？），且状态分散在风格内部无法全局解析 |

**为什么正交更合适（结合本项目事实）**：

1. 明暗是**可读性与环境**维度（夜间/强光/OLED 省电），风格是**审美与性格**维度；用户完全可能「海岛假日 + 深色」或「星际航电 + 浅色」，合并会锁死组合。
2. 项目已有完整明暗基础设施：`ThemeMode` 三态、`resolveDarkTheme`（TV 的 `SYSTEM` 固定深色）、`AppPreferences.setThemeMode` 双键写入、系统栏 API 23/26 门槛降级、两套冻结色板。正交模型**一行不改**这些语义。
3. 「某些风格天生只适合深色」由**注册表声明能力**解决：`UiStyleDefinition.supportsLight: Boolean`。若某风格只做深色，`NasStyleRegistry.effectiveDarkTheme(style, darkTheme)` 自动强制深色，系统栏与冷启动底色同源跟随，UI 上把明暗选择置灰（不额外展示风格说明）。**能力声明 ≠ 枚举合并**。
4. P0 统一要求**每个风格都提供 dark + light 两套 `NasPalette`**；第一套 `CLASSIC` 直接登记现有 `NasPalettes.Dark` / `NasPalettes.Light`，零视觉漂移。

**风格枚举（完整目标形态）**：

```kotlin
// data/model/UiStyle.kt
package com.nasmusic.tv.data.model

/** 界面风格。⚠️ 首个常量必须是 CLASSIC：backupGson 回落目标 = 现有线上外观。 */
enum class UiStyle(val key: String) {
    CLASSIC("classic"),      // 首个常量 = 老备份回落目标，经典青绿（现有线上外观）
    ADVENTURE("adventure"),  // 秘境探险（去 IP 化，对应 01）
    ISLAND("island"),        // 海岛假日（去 IP 化，对应 02）
    PIXEL("pixel"),          // 像素回廊（对应 03）
    COMIC("comic"),          // 漫画爆发（对应 04）
    COSMIC("cosmic"),        // 星际航电（对应 05）
    ;
    companion object {
        val Default: UiStyle = CLASSIC
        fun fromKey(key: String?): UiStyle =
            entries.find { it.key.equals(key, ignoreCase = true) } ?: Default
    }
}
```

> P0 首步**只登记 `CLASSIC` 一项**（枚举与注册表同步只含 `CLASSIC`）；⛔ 不可「枚举先写全 6 项但注册表只登记 `CLASSIC`」——那会直接触发 `NasStyleRegistry.registeredIds()` 门禁判红（§6.7 ②）。P1 每套风格必须「枚举常量 + 注册表条目 + 风格文件 + 标签/字符串」同提交追加，见 §4.5。

**用户可见呈现**：设置 → 通用 → 「外观与动效」卡内，「主题模式」三态芯片行下方新增「界面风格」芯片行（字号调整再下移一位）。用户看到的是「明暗」与「风格」两个并列选择，符合直觉。入口位置、控件形态、仅深色风格联动与验收见 **§3.7 设置页入口设计**；P0 可粘代码见 §6.4。

### 3.2 Theme 的三层结构

```
Theme = 明暗档（ThemeMode） × 风格包（UiStyleDefinition）
  ├─ ① 公共常量层（不变量）   FlatFocus 3dp、NasOverlayColors、TV 焦点触发条件   ← 所有风格共享，不可覆盖
  ├─ ② 公共尺度层（基线表）   FlatSpace 8 档、FontSize 8 档、pagePadding 三形态  ← 所有风格共享，不复制
  └─ ③ 风格变量层（策略/覆盖）NasPalette 两档 + NasStyle 各维度 + AppLayoutSpec  ← 写在风格文件里
```

一个风格包由两部分组成：

```
UiStyleDefinition
 ├─ NasPalette（明 / 暗两档，22 字段 = 21 颜色 + isLight）  ← 决定「颜色气质与可读性」
 └─ NasStyle（承载 §3.3 的 ②–⑦、⑨–⑩ 共八个维度，外加 §3.5.1 的 `StyleDensity`；① 是 NasPalette，⑧ 由明暗与 palette 派生）← 决定「造型、材质、节奏、位置与显隐」
（可选）AppLayoutSpec（§5.3）← 启用整体重排后，控制所有界面的 Slot 顺序 / 显隐 / 导航 / 栅格 / 浮层
```

对外只暴露 `CompositionLocal`：`LocalNasPalette`、`LocalNasStyle`（启用重排后再增 `LocalAppLayout`）。**任何界面显示风格的差异，必须能追溯到这些 Local 的某个字段**——不能靠散落在页面里的 if/else 实现，否则风格会失控且不可枚举。

### 3.3 十个风格维度（控制界面显示风格的开关都在这里）

| # | 维度 | Theme 内具体字段 | 消费方（现有调用点） | 改变后界面哪里不同 | P0 随风格变？ | 硬约束 |
|---|---|---|---|---|---|---|
| ① | **语义色板** | `NasPalette` 21 色：`background`/`surface`/`surfaceVariant`、`primary`/`onPrimary`/`secondary`/`primaryEmphasis`、`textPrimary`/`textSecondary`、`karaokeHighlight`、`border`/`hairline`/`hairlineStrong`、`danger`/`onDanger`/`warning`/`onWarning`/`success`、`focusRing`、`accentGlow`/`accentGlowStrong` | `NasMusicColors.*`（1273 处 / 94 文件）；`colorSchemeFor`、`lyricsThemeData`；`MainActivity` 系统栏与冷启动底色 | 整页底色、卡片层次、按钮/歌词/状态色、焦点色 | ✅ 是（P0 即接入） | 所有文字对 ≥4.5:1、焦点环 ≥3:1、描边 ≥1.6~2.0；`CLASSIC.Dark` 逐字节冻结 |
| ② | **形状与轮廓** | `StyleShapes` 6 档：`none` / `xs` / `sm` / `md` / `lg` / `pill` | `FlatShape.*`（294 处 / 71 文件；`FlatShape` 标识符 366 处 / 72 文件）、`FocusableSurface.kt:116`、壳组件 | 卡片/按钮/封面/弹窗是直角、圆角、切角还是阶梯边 | P0 登记基线；P1 切 `FlatShape` 垫片 | `pill` 保持圆形；切角/像素边只允许用轻量 `Shape`，禁每帧 `Path()` 分配 |
| ③ | **描边与焦点** | `StyleBorders.cardWidth` / `focusRingStyle`；`FlatFocus`（3dp 公共不变量） | `FocusableSurface`、`FocusIndicator.focusRing`（`:421`）/ `flatFocusBar`（`:440`） | 卡片是否有墨线边框、焦点环是实线/阶梯/墨线 | P0 仅焦点色随色板变；宽度与样式 P1 | 焦点环宽度 **恒 ≥3dp**，且仅 `isFocused && isTVDevice()` 时显示；⛔ `FlatFocus` 不得改 getter；`FocusRingStyle` 只允许在**单次** `.border(width = 3dp, …)` 内换 `Shape` / 颜色实现（`FocusIndicatorContractTest:229-234` 断言 `focusRing` 仅 1 处 `.border(`；同文件 `:842-844` 禁新增 `FocusEmphasis` / `LocalFocusEmphasis` 类标识符 —— E71「固定描边」边界） |
| ④ | **阴影与材质** | `StyleElevation` 偏移/模糊/颜色、`misregister`、`texture` | `SettingsGroupCard`、`FocusableSurface`、顶栏/底栏等壳组件 | 扁平 → 硬投影 / CMYK 错位 / 刻线 / 半调网点 / HUD 网格 | P0 恒 `NONE`；P1 接入 | ⛔ 禁实时 `blur` 离屏层、禁全屏逐像素渐变；纹理必须预烘焙或 `drawRect` 合批 |
| ⑤ | **排版气质** | `StyleTypography` 字族/字重/字距/全大写；`FontSize` 8 档为**公共尺度** | `FlatType`、`AppTypography`、`FontSize.*()` | 衬线杂志感 / 像素点阵 / 终端等宽 / 漫画粗黑标题 | P0 仅 `FlatType` 颜色随色板变；P1 开字重字距，P2 开内置字体 | 字号档位与 `LocalFontAdjustment` 不动；新增字体需 OFL 授权核验；TV 点阵字须实测可读性 |
| ⑥ | **动效节奏** | `StyleMotion`：instant / quick / standard（90/150/220ms）+ 缓动 | `FlatMotion`（`const val`，173 处 / 53 文件）、`FocusableSurface.kt:118`（`animationDurationMs` 默认值） | 反馈/导航/展开/通知的快慢与干脆度 | P0 恒等；P1 由壳组件读 `NasStyle.motion` | ⛔ `FlatMotion` 保持 `const val`（`BrowseTokens.kt:41`、`SettingsTokens.kt:60` 以 `const val` 引用） |
| ⑦ | **装饰与图案** | `StyleDecoration`：NONE / ENGRAVED / BUBBLE / PIXEL / COMIC / HUD | 约 10 个壳组件（卡片头、徽章、分割线、空状态、进度条） | 刻线 HUD、对话气泡、像素阶梯、漫画网点、切角角标 | P0 `NONE`；P1 接入 | 装饰不得盖住焦点环与正文；不得引入逐帧分配或额外离屏层 |
| ⑧ | **系统级呈现** | 有效明暗 `effectiveDarkTheme` + `palette.surface` → 冷启动窗口底色、状态栏/导航栏底色与图标明暗 | `MainActivity.kt:242-248, 324-332`、`Theme.kt:149-158` | 手机系统栏与主题是否脱节、冷启动是否闪深底 | ✅ 随有效明暗 | API 23/26 门槛降级；`systemBarSurfaceColor(darkTheme, lightIconsSupported)`（`Theme.kt:149`）与 `statusBarSurfaceColor` / `navigationBarSurfaceColor`（`:153,:157`）被 `SystemBarColorTest` 4 例 / 5 处断言锁定，P0 不改签名 |
| ⑨ | **位置与对齐策略** | `StyleLayout`：徽章锚点、标题对齐、分割线位置、焦点条位置（卡片内边距倍率归 `StyleDensity`） | 约 10 个壳组件（卡片/标题/徽章/列表行） | 徽章在右上还是行内、标题左对齐还是居中、装饰线在上还是在下 | P0 恒默认；P1 接入 | ⛔ 不改 `pagePadding` 三形态表、`FlatSpace` 基础栅格与 D-Pad 焦点顺序（§3.5） |
| ⑩ | **元素显隐 / 构成** | `StylePresence`：描边/分割线/角标/刻线/纹理/投影/顶栏纹章/焦点条/空状态插画/弹窗框 | 约 10 个壳组件统一读取 `LocalNasStyle.current.presence` | 哪些装饰元素出现、哪些不出现 —— 性价比最高的风格差异开关 | P0 恒默认；P1 接入 | ⛔ 只管装饰与非焦点元素，不得隐藏功能控件与 TV 焦点环；隐藏不占布局、不改变可聚焦项顺序（§7.2）；两级显隐表达见 §3.8 |

**完整目标数据结构**（P0 先落地 `shapes / motion / decoration`；P1 补齐 `borders / elevation / typography / density / layout / presence`，现网调用方零改动）：

```kotlin
// ui/theme/NasStyle.kt —— 完整目标形态
@Immutable
data class NasStyle(
    val shapes: StyleShapes,         // ② 形状与轮廓
    val borders: StyleBorders,       // ③ 描边与焦点
    val elevation: StyleElevation,   // ④ 阴影与材质
    val typography: StyleTypography, // ⑤ 排版气质（不动字号档位）
    val motion: StyleMotion,         // ⑥ 动效节奏
    val decoration: StyleDecoration, // ⑦ 装饰与图案
    val density: StyleDensity,       // 间距与信息密度（§3.5.1）
    val layout: StyleLayout,         // ⑨ 位置与对齐策略
    val presence: StylePresence,     // ⑩ 元素显隐 / 构成
)

@Immutable
data class StyleBorders(
    val cardWidth: Dp,        // 常规卡片描边（经典 1dp Hairline / 漫画 3dp）
    val emphasisWidth: Dp,    // 主按钮/强调容器描边；焦点环宽度恒 FlatFocus.ringWidth 3dp，不由此字段控制
    val focusRingStyle: FocusRingStyle, // SOLID / STEPPED / INK
)

@Immutable
data class StyleElevation(
    val offsetX: Dp, val offsetY: Dp,
    val blur: Dp,             // 0 = 硬投影；> 0 仅 P2 评估原生阴影后启用（⛔ 不做离屏 blur）
    val shadowColor: Color,
    val misregister: Boolean, // 漫画 CMYK 错位阴影开关
    val texture: SurfaceTexture, // NONE / ENGRAVED / HALFTONE / HUD_GRID（仅预烘焙）
)

@Immutable
data class StyleTypography(
    val fontFamily: FontFamily?, // null = 系统默认；非 null 需 OFL 授权字体
    val displayWeight: FontWeight, val letterSpacing: TextUnit,
    val uppercaseDisplay: Boolean,
)

@Immutable
data class StyleLayout(
    val badgeAnchor: BadgeAnchor = BadgeAnchor.TOP_END,
    val titleAlignment: TitleAlignment = TitleAlignment.START,
    val dividerPlacement: DividerPlacement = DividerPlacement.BOTTOM,
    val focusIndicatorPlacement: FocusIndicatorPlacement = FocusIndicatorPlacement.ROW_START,
)

enum class FocusRingStyle { SOLID, STEPPED, INK }
enum class SurfaceTexture { NONE, ENGRAVED, HALFTONE, HUD_GRID }

enum class BadgeAnchor { TOP_END, TOP_START, INLINE }
enum class TitleAlignment { START, CENTER }
enum class DividerPlacement { NONE, TOP, BOTTOM }
enum class FocusIndicatorPlacement { ROW_START, OUTLINE_ONLY }

@Immutable
data class StylePresence(
    val showCardOutline: Boolean = false,
    val showSectionDivider: Boolean = false,
    val showCornerBadge: Boolean = false,
    val showDecorativeRule: Boolean = false,
    val showSurfaceTexture: Boolean = false,
    val showElevationShadow: Boolean = false,
    val showTopBarEmblem: Boolean = false,
    val showFocusBar: Boolean = true,        // 行左焦点条；TV 焦点环恒显示、不受此开关影响
    val showEmptyStateIllustration: Boolean = false,
    val dialogChrome: DialogChrome = DialogChrome.PLAIN,
)

enum class DialogChrome { PLAIN, FRAMED, COMIC_PANEL, HUD_CUT }
```

### 3.4 最小充分集与敏感度分级

**不是 10 个维度全做才能「看起来不同」**。按电视远距离观感，敏感度分三级：

| 级别 | 维度 | 说明 |
|---|---|---|
| **S · 一眼不同（最小充分集）** | ① 语义色板 + ② 形状轮廓 + ③ 描边焦点 + ⑦ 装饰图案 + ⑩ 元素显隐 | 这五项一变，首页/曲库/设置立刻呈现不同风格；**P1 至少把这五项 + ④ 阴影材质做实（视觉最小充分集）；§7.3 落地清单同时补齐其余字段** |
| **A · 气质差异** | ④ 阴影与材质 + ⑤ 排版气质 + ⑥ 动效节奏 | 决定「像素的硬」「漫画的炸」「海岛的软」；字体可先用字重/字距近似，不必一步到位 |
| **B · 精细调节** | ⑧ 系统级呈现 + 间距/信息密度 | ⑧ 是避免割裂的必要项；间距密度建议**不动**（保住 `pagePadding` 三形态适配与 1033 处间距调用） |

### 3.5 公共常量与公共尺度：逐项归属

**「焦点环 3dp / 行左条 3dp、间距 8 档、字号 8 档」已经在 Theme 包里（`ui/theme/`），但归为「公共常量 / 公共尺度层」，不复制进每个风格文件。**

| 项目 | 位置 | 层级 | 风格文件能否覆盖 | 理由 |
|---|---|---|---|---|
| 焦点环宽度 `ringWidth = 3.dp` | `FlatTokens.kt:34-38` | ① 公共常量 | ❌ 否（恒 3dp） | TV 可辨识底线；`FocusIndicator.kt:421,440` 非 Composable 扩展函数默认参数 + `FocusIndicatorContractTest.kt:226,241,256` 三处焦点宽度文本断言（另 `:249,:251` 锁形状与动效，共 5 处） |
| 行左焦点条宽度 `barWidth = 3.dp` | `FlatTokens.kt:34-38` | ① 公共常量 | ❌ 否（恒 3dp） | `Modifier.flatFocusBar`（`drawBehind`，不占布局宽度）同受 `:241` 文本门禁约束 |
| 焦点环颜色 `focusRing` | `NasPalette`（`Theme.kt:73`） | ③ 风格变量 | ✅ 是 | 随色板切换，如漫画墨黑 / 星际亮青；仍须 ≥3:1 对比度 |
| 焦点环样式 `focusRingStyle` | `StyleBorders` | ③ 风格变量 | ✅ 是（P1） | 实线 / 阶梯 / 墨线，宽度恒 3dp 不变 |
| 间距 8 档 `FlatSpace.s1..s8` | `FlatTokens.kt:23-26` | ② 公共尺度 | ❌ 否（1033 处引用） | 基础栅格是版式一致性的地基；风格只通过 `StyleDensity.cardPaddingScale` 调卡片内边距 |
| 字号 8 档 `FontSize.*` | `Theme.kt:394-444` | ② 公共尺度 | ❌ 否 | 已含 TV/手机差分（+6sp）与 `LocalFontAdjustment` 用户缩放；改档位会覆盖用户字号偏好并伤 TV 可读性 |
| 页面内边距 `pagePadding` | `Theme.kt:836-859` | ② 公共尺度 | ❌ 否 | `docs/conventions-adaptive-ui.md` §3.2 唯一口径（TV 32/20、手机横 16/0、竖 16/12） |
| 全局密度缩放 `uiDensity` | `MainActivity.kt:342-351` | ② 公共尺度 | ⚠️ 受控缩放（§3.5.1） | 已有手机 0.82 缩放先例；风格若要整体松紧，走同一个密度因子，不改 8 档表 |
| 排版气质（字重/字距/全大写/字族） | `StyleTypography` | ③ 风格变量 | ✅ 是（P1/P2） | 改变风格气质而不动字号档位与用户缩放 |
| 动效 3 档 `FlatMotion` | `FlatTokens.kt:28-32` | ② 公共尺度（`const val`） | ❌ 否（编译期常量） | `BrowseTokens.kt:41`、`SettingsTokens.kt:60` 以 `const val` 引用；风格动效走 `NasStyle.motion` |
| 内容遮罩 `NasOverlayColors` | `Theme.kt:288-299` | ① 公共常量 | ❌ 否 | 作品图白字恒需黑纱，跟随主题会双向不可读 |
| `PhotoAccent` 暖橙、歌词背景自适应选色 | `Theme.kt:309, 660-788` | 局部覆盖 | ❌ 否 | 写真档/逐字歌词已按背景统计独立校准，不随风格漂移 |
| `ForceDarkPalette` 三处（沉浸播放页 / 频谱舞台 / K 歌画布） | `AppRoot.kt:460, 907`、`NowPlayingScreen.kt:316` | 局部覆盖 | ❌ 否 | 34 个 `VisualizerTheme` 主题与写真/沉浸页已裁决恒深色，且性能敏感 |
| 焦点视觉触发条件 `isFocused && isTVDevice()` | 交互契约 | ① 公共常量 | ❌ 否 | 防止触摸设备粘滞焦点 |
| `pagePadding` 三形态表、`Screen` 导航槽位、D-Pad 焦点遍历顺序、各业务页内部控件排列 | 公共布局契约 | ② 公共尺度 | ❌ 否（P0/P1）；启用 §5 重排后视觉顺序由 `AppLayoutSpec` 控制 | 换肤不重排页面骨架、不打断遥控器导航；§5 通过「组合顺序 = 焦点顺序」保证重排后仍一致 |

**为什么不在风格文件里复制这几组数值**：

1. **重复即漂移**：5 套风格 ×（8 档间距 + 8 档字号 + 2 档焦点宽度）= 90 个重复常量；调一次基础栅格要同步 5 份，漏改即「某个风格下卡片忽大忽小」。
2. **破坏既有契约**：`FlatSpace` 1033 处、`FontSize` 含 `LocalFontAdjustment`、`pagePadding` 是三形态唯一口径、`FlatFocus` 被非 Composable 扩展函数与源码文本门禁锁定 —— 把它们变成风格变量，等于同时推翻 4 组已验证的护栏。
3. **风格差异不靠它们**：字体大小与间距是「可读性/密度」问题，不是「风格性格」问题；风格性格靠色板、形状、描边、阴影、字重字距、装饰显隐与区块重排表达（§3.3、§5）。

#### 3.5.1 若确实希望风格调节整体尺度：受控开放方案

如果后续希望「海岛假日更宽松、像素回廊更紧凑」，**不开放 8 档表**，而是复用项目已有的密度缩放通道：

```kotlin
@Immutable
data class StyleDensity(
    val uiScale: Float = 1f,           // 全局尺度因子，合法区间 [0.90f, 1.10f]
    val cardPaddingScale: Float = 1f,  // 仅卡片内边距倍率
)
```

- **落地方式**：在 `MainActivity.kt:342-351` 的 `uiDensity` 计算处把 `uiScale` 乘进 `density`（与现有手机 0.82 缩放同源），字号与间距自动按同一比例缩放；⛔ 不逐个修改 `FlatSpace` / `FontSize` 常量。
- ⚠️ **读取时机**：`uiDensity` 计算处**不能读 `LocalNasStyle`**（Provider 在 `MainActivity.kt:352-357`，晚于 `:342-351` 的计算，组合中只会拿到默认值）⇒ 直接读 `NasStyleRegistry.definition(uiStyle).style.density.uiScale`（`uiStyle` 在 `:298` 附近已可得）。
- **边界**：`uiScale` 仅作用于非沉浸业务页；`FlatFocus` 3dp 焦点环**不参与缩放**；TV 端范围收紧到 `[0.95f, 1.05f]`，避免大屏远距离可读性退化。
- **门禁**（P1；P0 的 `NasStyle` 尚无 `density` 字段）：`UiStyleContractTest` 断言 `uiScale` 落在区间内、`FlatSpace` / `FontSize` 在 `ui/theme/` 中只有唯一定义（不被风格文件重定义）、`FlatFocus` 恒等于 3dp。
- **风格文件约束**：风格文件（`ui/theme/styles/<Name>Style.kt`）**只出现三类内容**——`NasPalette` 两档、`NasStyle` 策略字段、`AppLayoutSpec` 布局表；⛔ 禁止重新声明 `FlatSpace` / `FontSize` / `FlatFocus` / `pagePadding` 表（负向自证：源码扫描门禁检出即判红；形状/描边/阴影的正常 `dp` 字面量不受限）。

### 3.6 落地规则：改 Theme 就能改界面

```
UI 组件
  ├─ 颜色：只读 NasMusicColors.*            → LocalNasPalette（1273 处自动跟随）
  ├─ 形状：P0 读 FlatShape.*（基线）；P1 改 getter → LocalNasStyle.shapes（294 处自动跟随）
  ├─ 壳组件装饰：读 LocalNasStyle.decoration / borders / elevation / motion / layout / presence
  ├─ 整体重排：读 LocalAppLayout（§5）
  └─ 禁止：在页面里写 if (uiStyle == ...) 决定颜色或形状
```

**判定规则**：新增风格时若发现「这处页面必须写 `if (uiStyle == X)` 才能长得像」，说明 Theme 维度缺了一项 —— 应把该差异抽象成 `NasStyle` 的字段并落到壳组件，而不是在业务页面里扩散分支。

### 3.7 设置页入口设计：主题模式 × 界面风格

**入口位置（唯一入口，不新增分区 / 页面）**：`设置 → 通用（GENERAL 分区）→ 「外观与动效」卡`（`GeneralSettingsSection.kt`；卡片标题 `settings_group_theme` =「外观与动效」，`strings.xml:262`）。卡内从上到下固定三组：

| 顺序 | 组 | 状态 | 内容 |
|---|---|---|---|
| 1 | 主题模式（明暗） | 现有，不动语义 | `SettingsHint(settings_theme_mode)` + 三态芯片（跟随系统 / 深色 / 浅色），`ThemeMode` 一字不改 |
| 2 | 界面风格 | **新增** | `SettingsHint(settings_ui_style)` + 风格芯片：P0 仅 `CLASSIC` 一枚；P1 六枚（`UiStyle.entries`） |
| 3 | 字号调整 | 现有，逻辑不动 | `SettingsHint(settings_group_font_hint)` + `-` / `+` 调整行（插入后自然下移） |

**为什么放这里**：① 明暗与风格同属「外观」域，上下并列符合直觉；② 复用现有 `SettingsGroupCard` / `SettingsChip` / `SettingsChipRow` / `SettingsHint`，**不新增 `Screen` 枚举、不新增 `SettingsSection` 分区**（12 个分区不变）、不改导航与 BACK；③ 现有 `SettingsGroupCoverageTest`（G6-C：有芯片组的卡必须有 `SettingsHint` 说明）由 `settings_ui_style` 这行满足；④ TV / 手机横屏 / 手机竖屏三形态都已在「通用」分区内。

**控件形态**：

- **P0（只登记 `CLASSIC`）**：单枚 `SettingsChip`，沿用主题模式芯片行的 `Row + weight(1f)`（可粘代码见 §6.4）。
- **P1（六种风格）**：`SettingsChipRow(items = UiStyle.entries, tv = 3, phonePortrait = 2, medium = 3)`（`SettingsComponents.kt:697`）—— TV / 手机横屏 3+3 两行，手机竖屏 2×3 三行；⛔ 禁止 `horizontalScroll` / `FlowRow`（D-Pad 焦点会跑出屏幕）。
- **芯片内容**：**只显示风格名**（中/英 `stringResource`）——设置页不展示任何风格细节（色板 / 形状 / 描边 / 动效 / 预览图 / 说明文字）；所有视觉细节封装在 `ui/theme/styles/<Name>Style.kt` 内，设置页只读取 `UiStyle` 枚举与名称字符串。选中态沿用 `SettingsChip` 现有「主色文字 + 2dp 下划线」；点击即写 DataStore 并立即生效（不重启、不弹确认、不切页）。

```kotlin
// GeneralSettingsSection.kt —— P1 形态（P0 用 §6.4 的单芯片 Row；标签映射留在 UI 层，不把 R 带进 data/model）
@StringRes
private fun UiStyle.labelRes(): Int = when (this) {
    UiStyle.CLASSIC -> R.string.settings_ui_style_classic
    UiStyle.ADVENTURE -> R.string.settings_ui_style_adventure
    UiStyle.ISLAND -> R.string.settings_ui_style_island
    UiStyle.PIXEL -> R.string.settings_ui_style_pixel
    UiStyle.COMIC -> R.string.settings_ui_style_comic
    UiStyle.COSMIC -> R.string.settings_ui_style_cosmic
}

// 插在主题模式芯片 Row 之后、字号调整 SettingsHint 之前
// currentStyle 已在卡片顶部（主题模式芯片前）定义，此处直接复用
SettingsHint(stringResource(R.string.settings_ui_style))
SettingsChipRow(
    items = UiStyle.entries,
    tv = 3,
    phonePortrait = 2,
    medium = 3,
    equalWidth = true,
    modifier = Modifier.fillMaxWidth(),
) { style ->
    SettingsChip(
        label = stringResource(style.labelRes()),
        selected = currentStyle == style,
        onClick = { actions.onChangeUiStyle?.invoke(style) },
    )
}
```

**与「主题模式」的联动（正交，但仅深色风格有约束）**：

- 明暗与风格仍是两个独立选择，默认互不影响（`CLASSIC` 下三态照常）。
- 当所选风格 `supportsLight = false`（仅深色）时：主题模式行的 **SYSTEM / LIGHT 两枚芯片置灰不可选**，选中态固定显示「深色」（`DARK` 芯片仍可选但无副作用）；不额外展示说明文字（设置页只出现风格名）。**`ThemeMode` 存储值不改写**——切回支持浅色的风格后原选择自动恢复。
- 落地方式：`SettingsChip` 目前没有 `enabled` 参数，P1 给它加 `enabled: Boolean = true` 并透传给 `SettingsTile(enabled = enabled, ...)`（`SettingsTile` 已支持置灰 + `onClick` 守卫，`SettingsComponents.kt:151-169`；`SettingsChip` 在 `:649`）。P0 不涉及该参数。

```kotlin
// 主题模式三态芯片（现有 Row）—— P1 增 enabled 判定
// ⚠️ currentStyle 必须先于主题模式芯片定义（下方风格芯片行复用同一 val，勿重复声明）
val currentStyle = state.settings.uiStyle ?: UiStyle.Default
val supportsLight = NasStyleRegistry.definition(currentStyle).supportsLight
listOf(
    ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
    ThemeMode.DARK to stringResource(R.string.settings_theme_dark),
    ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
).forEach { (mode, label) ->
    SettingsChip(
        label = label,
        selected = if (supportsLight) state.settings.themeMode == mode else mode == ThemeMode.DARK,
        onClick = { actions.onChangeThemeMode(mode) },
        modifier = Modifier.weight(1f),
        enabled = supportsLight || mode == ThemeMode.DARK,
    )
}
```

**交互 / 状态**：

- 点击链路 6 跳：芯片 → `GeneralSettingsActions.onChangeUiStyle` → `SettingsScreen` 透传 → `SettingsBranch` → `MainViewModel.updateUiStyle` → `PlayerPrefs.setUiStyle` → `AppPreferences.setUiStyle`（§6.4）。
- 切换不重启、不切页、不丢播放与滚动状态：`NASMusicTVTheme` 只更新 `LocalNasPalette` / `LocalNasStyle`，⛔ 不用 `uiStyle` 作 `key` 包裹子树（§5.6 第 6 条）。
- 焦点顺序 = 视觉顺序：主题模式三芯片 → 界面风格芯片（按 `UiStyle.entries` 顺序，`CLASSIC` 第一）→ 字号 `-`/`+`；`SettingsChipRow` 每行独立 `Row`，D-Pad 不会跑出屏幕。
- 手机竖屏 2 列 × 3 行、TV / 横屏 3 列 × 2 行；芯片高度由 `SettingsChip` 内置 `portraitTouchTarget(48.dp)` 保证。
- 冷启动 / 备份导入后从 `settings_ui_style` 恢复；老备份缺字段回落 `CLASSIC`（§6.4）。

**字符串资源（中 / 英）**：

| key | 中文 | English |
|---|---|---|
| `settings_ui_style` | 界面风格 | UI Style |
| `settings_ui_style_classic` | 经典青绿 | Classic Teal |
| `settings_ui_style_adventure`（P1） | 秘境探险 | Adventure |
| `settings_ui_style_island`（P1） | 海岛假日 | Island |
| `settings_ui_style_pixel`（P1） | 像素回廊 | Pixel |
| `settings_ui_style_comic`（P1） | 漫画爆发 | Comic |
| `settings_ui_style_cosmic`（P1） | 星际航电 | Cosmic |

**验收**：

- P0：入口出现在「外观与动效」卡内、「主题模式」下方、「字号调整」上方；显示「界面风格 = 经典青绿」；设置页只显示风格名、不展示色板/形状等细节；TV D-Pad 与手机竖屏均可聚焦切换；点击写入 `settings_ui_style`；`CLASSIC` 下界面逐像素一致；`SettingsGroupCoverageTest` / `ChipContentWidthScanTest` 绿。
- P1：六枚芯片按 3+3（TV/横屏）/ 2×3（竖屏）等宽排布不溢出；切换即时生效、不丢状态；仅深色风格下主题模式行 SYSTEM / LIGHT 两枚置灰，切回可恢复原选择。
- **不做**：不新增设置分区 / 子页面 / `Screen`；不在顶栏/底栏加风格快捷入口；不做按时间自动切换风格。

### 3.8 显隐（某个对象是否展示）在 theme 文件中的表达

**规则：theme 文件只用「具名布尔开关 / 枚举」表达显隐**——不用自由 `Map<String, Boolean>`、不用把颜色改成透明、不在业务页面写 `if (uiStyle == ...)`。按四级归类（①②③ 为 theme 内表达，④ 不进 theme）：

| 层级 | theme 文件里的字段 | 表达什么 | `CLASSIC` 取值（§5.5） | 约束 |
|---|---|---|---|---|
| ① 页面区块（Slot） | `AppLayoutSpec.chrome[i].visible` / `screens[screen].slots[i].visible`（`SlotSpec.visible: Boolean = true`） | 整块区块是否出现（如首页 Hero、最近播放、设置侧栏） | 全部 `true`（现有界面全部显示） | 必需槽 `TOP_BAR` / `CONTENT` / `BOTTOM_NAV` 不可隐藏；每页主内容槽（`HOME_RECENT` / `LIB_CONTENT` / `SET_CONTENT` / `MINE_CONTENT` / `NP_LYRICS`）不可隐藏；`visible=false` 不占布局、不改焦点顺序（§5.6） |
| ② 组件内元素 | `NasStyle.presence`（`StylePresence` 的具名字段 + `dialogChrome` 枚举） | 壳组件内部装饰 / 非焦点元素是否绘制 | `showCardOutline` / `showSectionDivider` / `showCornerBadge` / `showFocusBar` = `true`，其余 `false`，`dialogChrome = PLAIN` | 只管装饰与非焦点元素；不得隐藏功能控件与 TV 焦点环；`showFocusBar` 是唯一受控的焦点视觉（行左条），TV 焦点环恒不受 presence 影响；用 `drawBehind` 或壳组件内部 `if`，不占布局（§7.2） |
| ③ 装饰形态 | `NasStyle.decoration`、`StyleBorders.cardWidth`、`StyleElevation.texture`、`StyleLayout.dividerPlacement` 等 | 元素「长什么样」；取 `NONE` / `0.dp` 时等价于不绘制 | `NONE` / `1.dp` / `NONE` / `BOTTOM` | 与 ② 冲突时以 ② `presence` 为总开关（`showXxx=false` 时一律不画）；`StyleLayout` 只在显示时决定位置 |
| ④ 数据条件 | ❌ 不写进 theme | 业务数据为空时是否显示（无最近播放、无搜索结果、搜索横幅无关键词等） | 仍留在各页 / 槽渲染器内 | theme 只管风格，不管业务数据 |

**字段到现有对象的对应（`StylePresence`）**：`showCardOutline` → `SettingsGroupCard` / Home Hero / 对话框面板的 1dp `Hairline` 边框；`showSectionDivider` → Library / Mine Tab 行底部 hairline；`showCornerBadge` → `CoverCountBadge`；`showDecorativeRule` → 装饰刻线（`StyleDecoration` 的配套）；`showSurfaceTexture` → 预烘焙纹理；`showElevationShadow` → 投影；`showTopBarEmblem` → 顶栏纹章；`showFocusBar` → 行左 3dp `flatFocusBar`；`showEmptyStateIllustration` → 空状态插画；`dialogChrome` → 弹窗框形态（`PLAIN` / `FRAMED` / `COMIC_PANEL` / `HUD_CUT`）。

**新增一个「可被风格控制显隐」的对象**：在 `StylePresence` 增加一个具名字段（默认 `false`，`CLASSIC` 在风格文件里显式登记现值）→ 对应壳组件读 `LocalNasStyle.current.presence.xxx` 决定是否绘制 → 在 `UiStyleContractTest` / 门禁登记该字段。⛔ 不引入任意键值表（风格面会失控、无法穷举与门禁）。

**示例**：隐藏首页「最近播放」→ `ClassicLayout` 中 `Screen.Home` 的 `SlotSpec(HOME_RECENT, order = 2, visible = false)`（保留槽位声明，避免 `order` 空洞）；关闭所有卡片描边 → `StylePresence(showCardOutline = false)`（`cardWidth` 不必改，presence 优先）；关闭行左焦点条 → `showFocusBar = false`（TV 焦点环仍由 `FocusIndicator` 绘制 3dp，不受影响）。

### 3.9 位置（某个对象显示在哪）在 theme 文件中的表达

**规则：theme 文件只通过「顺序 / 对齐 / 布局模式 / 锚点」表达位置，不给绝对坐标与 dp 偏移**（保证三形态自适应与 D-Pad 焦点顺序）。

| 层级 | theme 文件里的字段 | 能调什么 | `CLASSIC` 取值（§5.5） | 约束 |
|---|---|---|---|---|
| ① 框架槽顺序 | `AppLayoutSpec.chrome[i].order` | 顶栏 / 内容 / 迷你播放器 / 竖屏播放栏 / 底栏 / 频谱舞台的上下顺序 | `0 / 1 / 2 / 2 / 3 / 99` | 沉浸/全屏条件与 `MINI_PLAYER`↔`PORTRAIT_PLAYER_BAR` 互斥留在渲染器内；框架槽位置变化受 Q7 约束（`allowChromeReorder = false` 时不生效） |
| ② 页面区块位置 | `ScreenLayoutSpec.slots[i]` 的 `order` / `alignment` / `paddingScale` / `variant` / `weight` / `pane`；`ScreenLayoutSpec` 的 `layoutMode` / `gridColumns` / `cardScale` / `sectionHeader` / `stickyHeader` / `scrollOrientation` / `coverAspect` / `cardDensity` | 区块上下顺序、左右对齐、弹性权重、网格列数、卡片形态、标题上置/行内/隐藏、两栏分屏 | 见 §5.5（`order` 0..n、`weight = 1f` 为弹性槽、`sectionHeader`、`NowPlaying` 的 `LayoutMode.SPLIT` 等） | 组合顺序 = 焦点顺序（⛔ 禁绝对定位/跨层偏移）；不改 `pagePadding` / `FlatSpace` / `LocalDensity`；`order` 非负无空洞、`SlotId` 不重复；主内容槽不可隐藏（§5.6） |
| ③ 框架形态与导航 | `NavigationSpec.form` / `itemOrder` / `indicator`；`GridSpec.columnScale` / `cardSpanOverride`；`SurfaceSpec.dialogForm` / `searchForm` / `toastAnchor`；`AppLayoutSpec.chromeDock` | 底栏 / 侧栏 / 顶栏标签、导航项顺序、当前页指示样式、全局列数缩放、弹窗 / 搜索 / 提示形态与锚点、框架槽停靠边 | `BOTTOM_BAR` / Home·Library·Mine·Settings / `UNDERLINE` / `1f` / `0` / `CENTER_DIALOG` ×2 / `CENTER` / `BOTTOM` | 导航项只能重排不能删（必须恰含 4 项）；`columnScale` ∈ `[0.75, 1.25]` 且只作用于 `adaptiveColumns`；`ChromeDock` 与 `SurfaceSpec` 受 Q7 约束 |
| ④ 组件内位置 | `StyleLayout.badgeAnchor` / `titleAlignment` / `dividerPlacement` / `focusIndicatorPlacement` | 徽标右上 / 左上 / 行内、标题左对齐 / 居中、分割线上 / 下、焦点条在行左 / 仅外框 | `TOP_END` / `START` / `BOTTOM` / `ROW_START` | 只管壳组件内的锚点，不改可聚焦项顺序；`focusIndicatorPlacement` 不得关闭 TV 焦点环（恒 3dp） |
| ⑤ 不能调 | 绝对 dp 坐标、像素偏移、Slot 内部控件排列与业务字段、`pagePadding` / `FlatSpace` / `FontSize` / `FlatFocus` | — | — | 见 §5.6 / §5.7；需要新位置差异时先抽象成 Slot 或 `StyleLayout` 字段并落到壳组件，⛔ 不在页面写 `if (uiStyle == X)` |

**示例**：把播放页歌词置顶 → `Screen.NowPlaying` 改 `layoutMode` 或把 `NP_LYRICS` 的 `pane` 改为 `MAIN` 并调整同栏 `order`（`LayoutMode.SPLIT` 下仅改 `order` 只在原栏内换序，不能跨栏置顶）；徽标改左上 → `StyleLayout(badgeAnchor = BadgeAnchor.TOP_START)`；标题居中 → `titleAlignment = TitleAlignment.CENTER`；导航项换序 → `NavigationSpec(itemOrder = listOf(Screen.Home, Screen.Library, Screen.Settings, Screen.Mine))`；把 `MINI_PLAYER` 移到顶栏下方 → 需 §8 Q7 裁决通过后置 `allowChromeReorder = true` 并调整 `chrome` 的 `order`（未裁决前不生效）。

---

## 4. 风格封装与加载

### 4.1 一风格一文件：只封装「风格定义」

```
app/src/main/java/com/nasmusic/tv/
├─ data/model/UiStyle.kt                 ── 风格枚举（唯一清单，可进备份 JSON）
└─ ui/theme/
   ├─ Theme.kt                           ── 门面 NASMusicTVTheme + NasPalette 数据类（既有）
   ├─ NasStyle.kt                        ── NasStyle / StyleShapes / ... / LocalNasStyle（P0 内另含 3 字段 ClassicStyle；P1 迁入 styles/ClassicStyle.kt）
   ├─ NasStyleRegistry.kt                ── 注册表：UiStyle → UiStyleDefinition
   ├─ LayoutSpec.kt（L1 阶段）           ── SlotId / SlotSpec / ScreenLayoutSpec / AppLayoutSpec
   └─ styles/                            ── ★ 一风格一文件，每文件只导出一个 definition
      ├─ ClassicStyle.kt                 ── 第一套：引用现有 NasPalettes.Dark/Light + ClassicStyle
      ├─ AdventureStyle.kt               ── P1（秘境探险）
      ├─ IslandStyle.kt                  ── P1（海岛假日）
      ├─ PixelStyle.kt                   ── P1（像素回廊）
      ├─ ComicStyle.kt                   ── P1（漫画爆发）
      └─ CosmicStyle.kt                  ── P1（星际航电）
```

**边界规则**：

1. **风格文件里只有数据，没有逻辑**：一个 `internal val <Name>StyleDefinition = UiStyleDefinition(...)`，含 dark / light 两档 `NasPalette` 与一份 `NasStyle`；色值、形状、装饰全在该文件内私有，不写 `if (isTV)`、不写 Composable、不读 Context。
2. **`CLASSIC` 不搬数值**：直接引用现有 `NasPalettes.Dark` / `NasPalettes.Light`（`Theme.kt:87-135`），保住 `ThemeContrastTest` 的深色逐字节冻结断言；**新风格不再往 `NasPalettes` 追加对象**，避免 `Theme.kt` 膨胀且混淆「冻结基线」与「新增风格」。
3. **公共底层各归各文件**：枚举、令牌数据类、注册表、门面、垫片（`FlatTokens.kt`，P1 启用）不随风格增加，P1 一个业务文件都不用新建。

### 4.2 单风格文件模板

```kotlin
// ui/theme/styles/ClassicStyle.kt
package com.nasmusic.tv.ui.theme.styles

import com.nasmusic.tv.data.model.UiStyle
import com.nasmusic.tv.ui.theme.ClassicStyle
import com.nasmusic.tv.ui.theme.NasPalettes
import com.nasmusic.tv.ui.theme.UiStyleDefinition

/** 第一套风格：逐字节复用现有线上 Dark / Light 与扁平令牌。 */
internal val ClassicStyleDefinition = UiStyleDefinition(
    id = UiStyle.CLASSIC,
    dark = NasPalettes.Dark,
    light = NasPalettes.Light,
    style = ClassicStyle,
    supportsLight = true,
    // L1 起再加 layout = ClassicLayout（§5.5）
)
```

后续新风格（示例结构，具体色值按 `ThemeContrastTest` 扩展后的对比度门禁实测反推，见 §7.6）：

```kotlin
// ui/theme/styles/CosmicStyle.kt
package com.nasmusic.tv.ui.theme.styles

private val CosmicDark = NasPalette(isLight = false, /* 21 颜色 */)
private val CosmicLight = NasPalette(isLight = true, /* 21 颜色 */)
private val CosmicTokens = NasStyle(/* shapes / borders / elevation / typography / motion / decoration / density / layout / presence */)

internal val CosmicStyleDefinition = UiStyleDefinition(
    id = UiStyle.COSMIC,
    dark = CosmicDark,
    light = CosmicLight,
    style = CosmicTokens,
    supportsLight = true,
)
```

> `@Immutable` + 顶层 `val` ⇒ 每个风格的 palette / tokens 是**进程级单例**，切换风格不重复构造对象、不产生抖动分配。

### 4.3 枚举加载：编译期静态注册 + 运行期按需解析

**不是运行时反射、不是扫描 assets、也不是遍历加载全部风格。** 分三层：

| 层 | 机制 | 位置 |
|---|---|---|
| **① 枚举清单** | `enum class UiStyle(val key: String)` 的 `entries` 是全量风格清单；`fromKey` 负责 DataStore / 备份回落 | `data/model/UiStyle.kt` |
| **② 静态注册表** | `NasStyleRegistry.definitions`（私有 map，经 `definition()` 暴露）是 `linkedMapOf(UiStyle.CLASSIC to ClassicStyleDefinition, …)`，由各风格文件的 definition 在类加载时一次性组装；**零反射、零 IO** | `ui/theme/NasStyleRegistry.kt`（代码见 §6.3） |
| **③ 按需解析** | `NASMusicTVTheme` 在组合期只调一次 `NasStyleRegistry.definition(uiStyle)`，同时提供 `LocalNasPalette` + `LocalNasStyle`；切换时 `staticCompositionLocalOf` 触发**整棵子树重组一次**（仅用户改设置时发生，不是每帧） | `ui/theme/Theme.kt`、`MainActivity.kt:358` |

**关键区分**：`UiStyle.entries` 用于**生成设置项与跑门禁**（遍历清单），而运行期渲染**只解析当前选中的那一个 definition**。枚举本身不负责「加载」。

### 4.4 设置页与门禁如何自动枚举

- **设置页**：`GeneralSettingsSection.kt` 外观与动效卡按 `UiStyle.entries` 生成芯片行（复用 `SettingsChipRow` / `SettingsChip`），标签在 UI 层用 `stringResource` 映射字符串资源（与 `ThemeMode` 现有 `listOf(... to stringResource(...))` 写法一致，不把 `R` 引入 `data/model`）。新增风格只加 1 行标签映射 + 2 行中英字符串，**不改芯片行布局逻辑**。
- **对比度门禁**：`ThemeContrastTest` 改为按 `UiStyle.entries × {dark, light}` 遍历，直接用 `NasStyleRegistry.definition(style).dark / .light` 喂 28 组前景/底门槛（⛔ 不调用 `palette(style, dark)`：对 `supportsLight = false` 的风格，后者在 light 档会回落 dark 色板、同一套色板测两遍而留盲区）；新增风格忘记补色值 → 门禁直接判红。
- **备份兼容**：`BackupGson` 对未知枚举名回落到 `UiStyle` 首个常量 `CLASSIC`；`UiStyle.fromKey` 处理新 key，老备份无 `uiStyle` 字段同样回落 `CLASSIC`。

### 4.5 新增一套风格的增量改动清单

| # | 改动 | 位置 |
|---|---|---|
| 1 | 枚举加 1 个常量 | `data/model/UiStyle.kt` |
| 2 | **新增 1 个风格文件**（两档 palette + tokens，可选 `AppLayoutSpec`） | `ui/theme/styles/<Name>Style.kt` |
| 3 | 注册表加 1 行 | `ui/theme/NasStyleRegistry.kt` |
| 4 | 设置芯片标签加 1 行 `when` 分支 + 中英字符串各 1 行 | `GeneralSettingsSection.kt`、`values/strings.xml`、`values-en/strings.xml` |

**单测自动覆盖**（无需为新风格手写门禁）：`ThemeContrastTest` 遍历 `UiStyle.entries` 自动验全部对比度；`UiStyleContractTest` 的 `definition` 非空 / 回落 `CLASSIC` 断言自动覆盖。

> 若某风格需要**壳组件专属装饰**（如漫画半调网点），才额外改约 10 个壳组件中的对应分支，并按 §3.6 的规则先抽象成 `NasStyle` 字段，⛔ 不在业务页面写 `if (uiStyle == X)`。`StyleLayout` / `StylePresence` 的具体取值写在新增的那个风格文件里，注册表与设置页均无需新增分支。

### 4.6 重资源风格的懒加载约定（P1 预留）

P0 的 `NasPalette` / `NasStyle` 只是轻量不可变值（21 个 `Color` + 几个 `Shape`），静态 map 一次构造开销可忽略。P1 若引入**预烘焙纹理位图**（漫画半调 / 科幻刻线 / 纸纹），⛔ 不得在注册表初始化时把 5 套位图全部烘焙：

- 注册表改存 `definition: () -> UiStyleDefinition`（或 `by lazy` 的按 key 缓存 `MutableMap<UiStyle, UiStyleDefinition>`）；
- 只在 `NASMusicTVTheme` 解析当前风格时构造该风格资源，切换离开后由缓存持有（≤ 当前与上一套，避免 OOM）；
- 烘焙必须遵守「离屏层按需挂载」与「新位图先铺满再烘焙」既有红线。

---

## 5. 整体重排设计（一个风格文件控制所有界面内容）

> §3–§4 是「换肤（色/形/材质/位置策略/显隐）」，本章是**能力升级 —— 支持整体重排**。
> 目标：**一个风格文件（`ui/theme/styles/<Name>Style.kt`）声明一张全局布局表 `AppLayoutSpec`，控制所有界面的区块顺序、显隐、权重、密度与内容形态**；切换风格即整体重排，业务页面不写风格分支。

### 5.1 现状骨架（已对源码验证）

| 位置 | 现状 | 重排含义 |
|---|---|---|
| `AppRoot.kt:348` | 裸 `Column(fillMaxSize)`，v2.36.0 D10 硬规则**不加任何过渡** | 升级为 `AppShellScaffold`，按 Theme 的 `chrome` 槽序渲染；⛔ 保留裸 Column 硬切 |
| `AppRoot.kt:350-400` | 顶栏：`PhoneTopBar` / `TvTopNavBar`，条件 `!isImmersive && !showMv && !showKaraoke && !showVisualizer` | 成为 `TOP_BAR` 槽；沉浸/全屏条件保留，Theme 不得覆盖 |
| `AppRoot.kt:414-539` | `Box(weight(1f))` + `when(currentScreen)` 16 个分支 | 成为 `CONTENT` 槽（内部再挂 L2 页面 Slot） |
| `AppRoot.kt:546-582` | 竖屏底部三槽：`PortraitNowPlayingBar` / `MiniPlayer` / `PhoneNavBar`（条件 `isPhonePortrait && !isImmersive && !showMv && !showKaraoke && !showVisualizer`；`NowPlaying` 页用 `PortraitNowPlayingBar`，其余页有歌才出 `MiniPlayer`） | 拆为 `PORTRAIT_PLAYER_BAR` / `MINI_PLAYER` / `BOTTOM_NAV` 槽，可重排顺序与显隐；条件与互斥保留在 Slot 渲染器内 |
| `AppRoot.kt:584+` | 全屏可视化舞台覆盖层（不新增 `Screen`） | `VISUALIZER_OVERLAY` 槽，恒置顶、不可重排 |
| `Screen.kt:6-23` | 16 个页面枚举 | 每个页面在布局表中可有自己的 `ScreenLayoutSpec` |
| 主要 6 页 | Home 689 + Library 1244 + Settings 2189 + Mine 1218 + Queue 657 + NowPlaying 2876 = **8873 行** | 只抽离 Slot 壳，业务逻辑原样复用 ⇒ 必须 Slot 化，不能重写 |

### 5.2 三层控制力与架构

```
L1 框架层（AppRoot 骨架）   ── 顶栏 / 内容 / 迷你播放器 / 底栏的顺序与显隐  ← 一次改动全局生效
L2 页面层（Screen 主区块） ── 各页面 3~8 个具名 Slot 的顺序 / 显隐 / 权重 / variant
L3 组件层（Slot 内部）     ── 复用 §3 的 NasStyle 令牌与壳组件
```

```
ui/theme/
├─ Theme.kt                      ── 薄门面：双轴解析 + 提供 LocalNasPalette / LocalNasStyle / LocalAppLayout
├─ LayoutSpec.kt                 ── SlotId / SlotSpec / ScreenLayoutSpec / AppLayoutSpec / NavigationSpec / GridSpec / SurfaceSpec
└─ styles/<Name>Style.kt         ── ★ 唯一风格文件：色板 + NasStyle + AppLayoutSpec 全在这里
ui/components/slots/
├─ SlotHost.kt                   ── 由 CompositionLocal 提供 SlotId → @Composable (SlotSpec) -> Unit 映射
├─ AppShellScaffold.kt           ── L1：按 layout.chrome 渲染框架槽
└─ ScreenSlotHost.kt             ── L2：按 layout.screens[currentScreen] 渲染页面 Slot
```

**为什么用 `CompositionLocal` 而不是全局 `mutableMapOf` 注册表**：Slot 渲染函数依赖 `viewModel` / `navVM` / `currentSong` 等 AppRoot 作用域状态，用 `CompositionLocalProvider(LocalSlotRenderers provides ...)` 在 `AppRoot` 内注入，无全局可变状态、无泄漏、可组合测试。

### 5.3 Slot 化与 `AppLayoutSpec`

**完整接口签名（可直接粘）**：

```kotlin
// ui/theme/LayoutSpec.kt
package com.nasmusic.tv.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.nasmusic.tv.data.model.Screen

/** 全局框架槽 + 页面级槽，统一枚举以便门禁校验完整性 */
enum class SlotId {
    // L1 框架槽
    TOP_BAR, CONTENT, MINI_PLAYER, PORTRAIT_PLAYER_BAR, BOTTOM_NAV, VISUALIZER_OVERLAY,
    // L2 页面槽（核心 5 页；名称与现有页面区块一一对应，见 §5.4）
    HOME_STATUS, HOME_HERO, HOME_RECENT, HOME_RECENT_ALBUMS, HOME_FAVORITES,
    HOME_SHUFFLE, HOME_SMART_RADIO, HOME_STATS,
    LIB_TABS, LIB_FILTER, LIB_TOOLBAR, LIB_CONTENT,
    SET_NAV, SET_HEADER, SET_CONTENT,
    MINE_HEADER, MINE_TABS, MINE_CONTENT,
    NP_COVER, NP_CONTROLS, NP_MODES, NP_LYRICS, NP_PROGRESS,
}

@Immutable
data class SlotSpec(
    val id: SlotId,
    val order: Int,                          // 视觉顺序 = D-Pad 焦点顺序（组合顺序）
    val visible: Boolean = true,
    val weight: Float = 0f,                  // 0f = 按内容高度（默认）；>0 = 弹性槽，在所在容器内 `Modifier.weight(weight)`
    val alignment: SlotAlignment = SlotAlignment.START,
    val paddingScale: Float = 1f,            // 仅缩放槽内边距；与 StyleDensity.cardPaddingScale 相乘，不动 pagePadding 基线
    val variant: SlotVariant = SlotVariant.DEFAULT,
    val pane: SlotPane = SlotPane.MAIN,      // SPLIT 布局下归属哪一栏；决定「哪些 Slot 进左/右栏」，同栏内再按 order 排
)

enum class SlotAlignment { START, CENTER, END }
enum class SlotPane { MAIN, SECONDARY, FOOTER }
enum class SlotVariant { DEFAULT, COMPACT, HERO, MINIMAL, FLOATING }

enum class NavigationForm { BOTTOM_BAR, SIDE_RAIL, TOP_TABS }
enum class NavIndicator { UNDERLINE, START_BAR, PILL }
enum class ChromeDock { TOP, BOTTOM, FLOATING, SIDE_RAIL }
enum class LayoutMode { DEFAULT, GRID, LIST, SPLIT, BENTO }
enum class CoverAspect { ORIGINAL, SQUARE, WIDE, PORTRAIT }
enum class CardDensity { COMPACT, STANDARD, DETAILED }
enum class SectionHeaderPolicy { INLINE, ABOVE, HIDDEN }
enum class OverlayForm { CENTER_DIALOG, BOTTOM_SHEET, SIDE_PANEL }

@Immutable
data class NavigationSpec(
    val form: NavigationForm = NavigationForm.BOTTOM_BAR,
    val itemOrder: List<Screen> = listOf(Screen.Home, Screen.Library, Screen.Mine, Screen.Settings),
    val indicator: NavIndicator = NavIndicator.UNDERLINE,
)

@Immutable
data class GridSpec(
    val columnScale: Float = 1f,        // [0.75, 1.25]，作用于 adaptiveColumns 收口点
    val cardSpanOverride: Int = 0,      // 0 = 沿用默认跨度
)

@Immutable
data class SurfaceSpec(
    val dialogForm: OverlayForm = OverlayForm.CENTER_DIALOG,
    val searchForm: OverlayForm = OverlayForm.CENTER_DIALOG,
    val toastAnchor: SlotAlignment = SlotAlignment.CENTER,
)

@Immutable
data class ScreenLayoutSpec(
    val screen: Screen,
    val slots: List<SlotSpec>,
    val gridColumns: Int = 0,           // 0 = 沿用 adaptiveColumns + grid.columnScale
    val cardScale: Float = 1f,
    val layoutMode: LayoutMode = LayoutMode.DEFAULT,
    val coverAspect: CoverAspect = CoverAspect.ORIGINAL,
    val cardDensity: CardDensity = CardDensity.STANDARD,
    val sectionHeader: SectionHeaderPolicy = SectionHeaderPolicy.ABOVE,
    val stickyHeader: Boolean = false,
    val scrollOrientation: ScrollOrientation = ScrollOrientation.VERTICAL, // ⑤ P2
    val emptyState: EmptyStateSpec = EmptyStateSpec(),                     // ⑧ P2
)

enum class ScrollOrientation { VERTICAL, HORIZONTAL_PAGED }

@Immutable
data class EmptyStateSpec(
    val showIllustration: Boolean = true,
    val shimmerStyle: ShimmerStyle = ShimmerStyle.DEFAULT,
)

enum class ShimmerStyle { DEFAULT, BARS, CARDS }

@Immutable
data class AppLayoutSpec(
    val chrome: List<SlotSpec>,                 // L1 框架槽序列
    val screens: Map<Screen, ScreenLayoutSpec> = emptyMap(), // L2 页面槽；未登记走原分支（screenLayoutOf == null）
    val navigation: NavigationSpec = NavigationSpec(),
    val grid: GridSpec = GridSpec(),
    val surfaces: SurfaceSpec = SurfaceSpec(),
    val chromeDock: ChromeDock = ChromeDock.BOTTOM,
    val allowChromeReorder: Boolean = false, // Q7 裁决允许框架槽重排后再置 true
)

/** 默认值取 ClassicLayout（`ui.theme.styles` 包，需 import），保证未包主题的预览与单测不崩。 */
val LocalAppLayout = staticCompositionLocalOf { ClassicLayout }

/** 未登记的 Screen 返回 null ⇒ 调用方走现有 `when(currentScreen)` 分支，不经过 Slot 表。 */
fun AppLayoutSpec.screenLayoutOf(screen: Screen): ScreenLayoutSpec? = screens[screen]
```

```kotlin
// ui/components/slots/SlotHost.kt
package com.nasmusic.tv.ui.components.slots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.nasmusic.tv.ui.theme.SlotId
import com.nasmusic.tv.ui.theme.SlotSpec

typealias SlotRenderer = @Composable (SlotSpec) -> Unit

val LocalSlotRenderers = staticCompositionLocalOf<Map<SlotId, SlotRenderer>> { emptyMap() }

@Composable
fun SlotHost(spec: SlotSpec) {
    if (!spec.visible) return
    LocalSlotRenderers.current[spec.id]?.invoke(spec)
}
```

```kotlin
// ui/components/slots/AppShellScaffold.kt（L1 核心，替代 AppRoot.kt:348 的裸 Column）
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

@Composable
fun AppShellScaffold(
    chrome: List<SlotSpec>,
    content: @Composable () -> Unit,
) {
    // ⛔ 保持 v2.36.0 D10 硬规则：裸 Column 硬切，不加 AnimatedContent / Crossfade
    val ordered = remember(chrome) { chrome.filter { it.visible }.sortedBy { it.order } }
    Column(modifier = Modifier.fillMaxSize()) {
        ordered.forEach { spec ->
            key(spec.id) {
                if (spec.id == SlotId.CONTENT) {
                    // 弹性槽：weight > 0 时占满剩余高度（对齐 AppRoot.kt:414 的 Box(weight(1f))）
                    if (spec.weight > 0f) {
                        Box(modifier = Modifier.fillMaxWidth().weight(spec.weight)) { content() }
                    } else {
                        content()
                    }
                } else {
                    SlotHost(spec)
                }
            }
        }
    }
}
```

> ⚠️ `chrome` 表只声明顺序与显隐；**运行时条件仍留在各 Slot 渲染器内**：`TOP_BAR` 保留 `!isImmersive && !showMv && !showKaraoke && !showVisualizer`，`MINI_PLAYER` / `PORTRAIT_PLAYER_BAR` / `BOTTOM_NAV` 保留 `isPhonePortrait` 与「`NowPlaying` 页用 `PORTRAIT_PLAYER_BAR`、其余页有歌才出 `MINI_PLAYER`」互斥条件，`VISUALIZER_OVERLAY` 保留 `showVisualizer` 条件。`AppShellScaffold` 只消费 `order / visible / weight` 三个字段；`alignment` / `paddingScale` / `variant` / `pane` 由各槽渲染器内部消费。`CONTENT` 槽是唯一例外：不经 `LocalSlotRenderers`，直接由 `AppShellScaffold` 的 `content` 参数注入现有 `when(currentScreen)` 子树（⛔ 不往渲染器 map 里注册 `CONTENT`）。

> **`ordered.forEach` 的组合顺序就是 Compose D-Pad 焦点遍历顺序** ⇒ 视觉重排与焦点顺序天然一致，这是 Slot 化相对「绝对定位重排」的核心优势。

> **`LocalAppLayout` 默认值的跨包依赖**：`LayoutSpec.kt`（`ui.theme`）默认值引用 `styles` 包的 `ClassicLayout`，与风格文件反向依赖 `ui.theme` 类型形成双向包依赖 —— 同模块可编译（顶层 `val` 惰性初始化，无静态环）；若要消除，可改为仅在 `NASMusicTVTheme` 内 `LocalAppLayout provides definition(uiStyle).layout`，`LayoutSpec.kt` 的默认值只兜底预览 / 单测。

**应纳入 Theme 的 8 类总体重排维度**（除 Slot 顺序/显隐外）：

| # | 维度 | Theme 字段 | 现有落点（已核实） | 风格能怎么变 | 级别 |
|---|---|---|---|---|---|
| ① | **导航形态与入口顺序** | `NavigationSpec(form, itemOrder, indicator)` | `AppRoot.kt:694 TvTopNavBar`、`PhoneNavBar.kt:78`、`AppRoot.kt:748-764` 四项主导航、`GlobalSearchDialog.kt:68` | 底栏 / 侧边栏 / 顶栏标签；导航项重排；当前页指示样式 | 直接纳入（P1） |
| ② | **栅格列数与卡片跨度** | `GridSpec(columnScale, cardSpanOverride)` | `CommonComponents.kt:167 adaptiveColumns`（8 处调用 / 7 文件）、`CommonComponents.kt:128 songGridColumns()`、`AlbumGrid.kt:138`、`ArtistList.kt:148` | 同样屏宽下更疏/更密；**只改 `adaptiveColumns` 唯一收口点，不改 8 处调用点** | 直接纳入（P1） |
| ③ | **内容呈现模式** | `LayoutMode` / `CoverAspect` / `CardDensity` | `NowPlayingScreen.kt`、`AlbumGrid.kt`、`UnifiedSongRow.kt` | 网格 / 列表 / 双栏分屏；封面 1:1 / 16:9 / 3:4；卡片详略 | 直接纳入（P1） |
| ④ | **分区与标题策略** | `SectionHeaderPolicy` + Slot 分组 | `SettingsComponents.kt:63 SectionTitle`、各页分区块 | 分区标题上置 / 行内 / 隐藏；相邻 Slot 合并成一组 | 直接纳入（P1） |
| ⑤ | **吸顶与滚动策略** | `stickyHeader` / `scrollOrientation` | 各页 `LazyColumn` / `LazyVerticalGrid` | 分区标题吸顶；纵向滚动 vs 横向分页 | 直接纳入（P2） |
| ⑥ | **框架槽停靠边** | `ChromeDock`（TOP / BOTTOM / FLOATING / SIDE_RAIL） | `AppRoot.kt:348, 350-400, 546-582` | `MINI_PLAYER` 移到顶栏下方、`TOP_BAR` 改侧栏、播放器条浮层化 | **受控开放**（Q7 裁决后） |
| ⑦ | **浮层与全局入口形态** | `SurfaceSpec(dialogForm, searchForm, toastAnchor)` | `GlobalSearchDialog.kt:68`、`ConfirmDialog.kt`、`ArcDialDialog.kt`、`TransientMessageBar.kt` | 居中对话框 / 底部抽屉 / 侧边面板；搜索与队列拨盘入口布局；提示条锚点 | **受控开放**（Q7 裁决后） |
| ⑧ | **空状态与加载态** | `EmptyStateSpec` | `common/ListStateIndicators.kt`、`Shimmer.kt:99` | 空状态插画显隐、骨架屏形态（与 `StylePresence` 联动） | 直接纳入（P2） |

> ⚠️ ① 的导航项**可重排、不可全隐藏**；② 的 `columnScale` 必须作用在 `adaptiveColumns` 这一个函数上，避免逐页散改。`NavigationSpec.form` 管导航条自身形态（P1 直接纳入），`ChromeDock` 管框架槽整体停靠边（Q7 受控，默认 `BOTTOM` 且 `allowChromeReorder = false` 时不生效）。

### 5.4 页面级 Slot 划分（核心 5 页，其余渐进）

| Screen | SlotId | 承载内容（来自现有页面） | 风格可控项 |
|---|---|---|---|
| `Home` | `HOME_STATUS` / `HOME_HERO` / `HOME_RECENT` / `HOME_RECENT_ALBUMS` / `HOME_FAVORITES` / `HOME_SHUFFLE` / `HOME_SMART_RADIO` / `HOME_STATS` | 连接状态行 / 当前歌曲+天气 Hero / 最近播放 / 最近添加专辑 / 收藏歌曲 / 随心听 / 智能电台 / 底部统计行（`HomeScreen.kt` LazyColumn items） | 顺序、显隐、权重、`HERO`/`COMPACT` variant |
| `Library` | `LIB_TABS` / `LIB_FILTER` / `LIB_TOOLBAR` / `LIB_CONTENT` | Tab 行（ALBUMS / ARTISTS / SONGS / DISCOVER / RADIO）/ 搜索态横幅 / 工具行（当前 Tab 标题 + 项数 + 快选 + 播放全部）/ 内容 Pager | 顺序、显隐、`gridColumns`、`cardScale` |
| `Settings` | `SET_NAV` / `SET_HEADER` / `SET_CONTENT` | TV/横屏侧栏（竖屏一级=分区列表）/ 竖屏二级返回头 / 当前分区设置列表（12 个分区） | 顺序、显隐；竖屏二级页结构保留 |
| `Mine` | `MINE_HEADER` / `MINE_TABS` / `MINE_CONTENT` | 标题「我的」 / 收藏·歌单·下载 Tab 行 + hairline / 当前 Tab 内容 | 顺序、显隐、`COMPACT`/`HERO` |
| `NowPlaying` | `NP_COVER` / `NP_CONTROLS` / `NP_MODES` / `NP_LYRICS` / `NP_PROGRESS` | 左栏封面+歌曲信息 / 左栏传输五键 / 左栏频谱·K歌·MTV 三 pill / 右栏歌词工具条+歌词 / 底部进度（竖屏由同一渲染器按 `UiMode` 适配） | 顺序、显隐、variant（如「歌词置顶 + 封面缩略」）；⛔ 不动画布与 `ForceDarkPalette` |
| 其余 11 页（含 Queue） | 不登记 `ScreenLayoutSpec` | 直接走现有 `when(currentScreen)` 分支（不经 Slot 表，`CONTENT` 属框架槽） | P1 不拆，按 P2 需求逐页 Slot 化 |

### 5.5 一个风格文件如何控制所有界面（CLASSIC 完整数据）

> 本节给出**当前线上界面（CLASSIC）的完整目标形态数据**：`NasPalette` 两档 + `NasStyle` 全 9 维 + `AppLayoutSpec` 全 5 页，照抄这一份即可逐字节复现现有界面。**阶段差异**：P0 只把 3 字段 `ClassicStyle` 定义在 `ui/theme/NasStyle.kt`（§6.3）；P1 将其从 `NasStyle.kt` 迁至 `ui/theme/styles/ClassicStyle.kt` 并扩为 9 字段（⛔ 两处不可并存同名 `ClassicStyle`）；L1 再给 `UiStyleDefinition` 增 `layout = ClassicLayout` 并启用 `LocalAppLayout`，L2 接页面 Slot。其余 11 个 Screen 不登记 `ScreenLayoutSpec`，继续走现有 `when(currentScreen)` 分支。

**① 完整风格令牌（P1 目标形态，值全部对应当前线上实现）**

```kotlin
// ui/theme/styles/ClassicStyle.kt —— CLASSIC 完整风格数据（P1 迁入并扩为 9 字段；P0 形态见 §6.3 的 3 字段版本）
internal val ClassicStyle = NasStyle(
    // ② 形状：= FlatShape 现值（0 / 4 / 8 / 14 / 20dp + pill 50%）。
    //    风格文件是形状令牌的定义处（§3.5.1）⇒ 写字面量；⛔ 需同步在 FlatTokenLiteralGateTest 与
    //    scripts/audit_ui_token_drift.py 中豁免风格定义文件（否则 rounded 规则会判红）
    shapes = StyleShapes(
        none = RoundedCornerShape(0.dp),
        xs = RoundedCornerShape(4.dp),
        sm = RoundedCornerShape(8.dp),
        md = RoundedCornerShape(14.dp),
        lg = RoundedCornerShape(20.dp),
        pill = RoundedCornerShape(percent = 50),
    ),
    // ③ 描边与焦点：现有卡片 1dp Hairline；主按钮实底无描边；焦点环固定单层实线 3dp
    borders = StyleBorders(
        cardWidth = 1.dp,
        emphasisWidth = 0.dp,
        focusRingStyle = FocusRingStyle.SOLID,
    ),
    // ④ 阴影与材质：当前扁平体系无投影、无纹理、无错位
    elevation = StyleElevation(
        offsetX = 0.dp, offsetY = 0.dp, blur = 0.dp,
        shadowColor = Color.Transparent,
        misregister = false,
        texture = SurfaceTexture.NONE,
    ),
    // ⑤ 排版气质：系统默认字族；展示级 Bold；常规字距；不全大写
    typography = StyleTypography(
        fontFamily = null,
        displayWeight = FontWeight.Bold,
        letterSpacing = 0.sp,
        uppercaseDisplay = false,
    ),
    // ⑥ 动效：= FlatMotion 现值（90 / 150 / 220 ms）
    motion = StyleMotion(instant = 90, quick = 150, standard = 220),
    // ⑦ 装饰：无
    decoration = StyleDecoration.NONE,
    // 间距与密度：不缩放（手机 0.82 仍由 MainActivity 现有 uiDensity 提供）
    density = StyleDensity(uiScale = 1f, cardPaddingScale = 1f),
    // ⑨ 位置与对齐：徽标右上 / 标题左对齐 / 分隔线在下 / 行左焦点条
    layout = StyleLayout(
        badgeAnchor = BadgeAnchor.TOP_END,
        titleAlignment = TitleAlignment.START,
        dividerPlacement = DividerPlacement.BOTTOM,
        focusIndicatorPlacement = FocusIndicatorPlacement.ROW_START,
    ),
    // ⑩ 元素显隐：现有基础元素全开、风格化装饰全关
    presence = StylePresence(
        showCardOutline = true,       // SettingsGroupCard / Home Hero / 对话框 1dp Hairline；FocusableSurface 仅浅色 Surface 描边
        showSectionDivider = true,    // Library / Mine Tab 行底部 1dp Hairline
        showCornerBadge = true,       // CoverCountBadge 封面右上角计数徽标
        showDecorativeRule = false,
        showSurfaceTexture = false,
        showElevationShadow = false,
        showTopBarEmblem = false,
        showFocusBar = true,          // UnifiedSongRow / Queue / Mine 歌单卡 / 均衡器 行左 3dp 条
        showEmptyStateIllustration = false,
        dialogChrome = DialogChrome.PLAIN, // 现有对话框：Surface 底、无外框
    ),
)
```

**② 完整布局表（L2 完成后目标形态，覆盖核心 5 页全部区块）**

```kotlin
// ui/theme/styles/ClassicStyle.kt —— 与上方 ClassicStyle 同一个风格文件
// import com.nasmusic.tv.ui.theme.SlotId.*
internal val ClassicLayout = AppLayoutSpec(
    chrome = listOf(
        SlotSpec(TOP_BAR, order = 0),                 // AppRoot.kt:350-400：PhoneTopBar / TvTopNavBar（沉浸/全屏条件留在渲染器内）
        SlotSpec(CONTENT, order = 1, weight = 1f),    // AppRoot.kt:414-539：when(currentScreen) 内容区
        SlotSpec(MINI_PLAYER, order = 2),             // AppRoot.kt:564-576：竖屏非 NowPlaying 且有歌
        SlotSpec(PORTRAIT_PLAYER_BAR, order = 2),     // AppRoot.kt:552-562：竖屏 NowPlaying 五键栏（与 MINI_PLAYER 互斥）
        SlotSpec(BOTTOM_NAV, order = 3),              // AppRoot.kt:578-580：PhoneNavBar
        SlotSpec(VISUALIZER_OVERLAY, order = 99),     // AppRoot.kt:585-592：全屏频谱舞台，恒置顶
    ),
    screens = mapOf(
        Screen.Home to ScreenLayoutSpec(
            screen = Screen.Home,
            slots = listOf(
                SlotSpec(HOME_STATUS, order = 0),          // HomeStatusLine（已连接 · 服务器名）
                SlotSpec(HOME_HERO, order = 1),            // HomeHeroSection（当前歌曲 / 天气）
                SlotSpec(HOME_RECENT, order = 2),          // 最近播放：SectionHeader + LazyRow
                SlotSpec(HOME_RECENT_ALBUMS, order = 3),   // 最近添加专辑：SectionHeader + LazyRow
                SlotSpec(HOME_FAVORITES, order = 4),       // 收藏歌曲：SectionHeader + LazyRow
                SlotSpec(HOME_SHUFFLE, order = 5),         // 随心听：SectionHeader + LazyRow
                SlotSpec(HOME_SMART_RADIO, order = 6),     // 智能电台：SectionHeader + LazyRow
                SlotSpec(HOME_STATS, order = 7),           // HomeStatsLine
            ),
            sectionHeader = SectionHeaderPolicy.ABOVE,
        ),
        Screen.Library to ScreenLayoutSpec(
            screen = Screen.Library,
            slots = listOf(
                SlotSpec(LIB_TABS, order = 0),             // Tab 行（ALBUMS / ARTISTS / SONGS / DISCOVER / RADIO）+ 底部 hairline
                SlotSpec(LIB_FILTER, order = 1),           // 搜索态横幅（filterQuery 非空时显示）
                SlotSpec(LIB_TOOLBAR, order = 2),          // 工具行：当前 Tab 标题 + 项数 + 快选 + 播放全部
                SlotSpec(LIB_CONTENT, order = 3, weight = 1f), // 内容 Pager（各 Tab 的列表 / 网格）
            ),
            sectionHeader = SectionHeaderPolicy.INLINE,
        ),
        Screen.Settings to ScreenLayoutSpec(
            screen = Screen.Settings,
            slots = listOf(
                SlotSpec(SET_NAV, order = 0),              // TV/横屏：SettingsSidebar；竖屏一级：SettingsSectionList
                SlotSpec(SET_HEADER, order = 1),           // 竖屏二级：SettingsSectionBackHeader（其余形态不渲染）
                SlotSpec(SET_CONTENT, order = 2, weight = 1f), // 当前分区的设置列表（12 个分区）
            ),
            sectionHeader = SectionHeaderPolicy.ABOVE,
        ),
        Screen.Mine to ScreenLayoutSpec(
            screen = Screen.Mine,
            slots = listOf(
                SlotSpec(MINE_HEADER, order = 0),          // 标题「我的」
                SlotSpec(MINE_TABS, order = 1),            // 收藏 / 歌单 / 下载 Tab 行 + 底部 hairline
                SlotSpec(MINE_CONTENT, order = 2, weight = 1f), // 当前 Tab 内容
            ),
            sectionHeader = SectionHeaderPolicy.ABOVE,
        ),
        Screen.NowPlaying to ScreenLayoutSpec(
            screen = Screen.NowPlaying,
            slots = listOf(
                SlotSpec(NP_COVER, order = 0, pane = SlotPane.MAIN),      // 左栏：歌曲标题 + 收藏/下载 + 专辑名 + 封面/信息面板
                SlotSpec(NP_CONTROLS, order = 1, pane = SlotPane.MAIN),   // 左栏：传输五键 ControlButtonsRow
                SlotSpec(NP_MODES, order = 2, pane = SlotPane.MAIN),      // 左栏：频谱 / K 歌 / MTV 三 pill
                SlotSpec(NP_LYRICS, order = 3, weight = 1f, pane = SlotPane.SECONDARY), // 右栏：歌词工具条 + LyricsView
                SlotSpec(NP_PROGRESS, order = 4, pane = SlotPane.FOOTER), // 底部：ProgressSection（沉浸态 ImmersiveThinProgress）
            ),
            layoutMode = LayoutMode.SPLIT,
            sectionHeader = SectionHeaderPolicy.ABOVE,
        ),
        // 其余 11 页（Queue / AlbumDetail / ...）不登记 ⇒ screenLayoutOf(screen) == null ⇒ 走现有 when(currentScreen)
    ),
    navigation = NavigationSpec(
        form = NavigationForm.BOTTOM_BAR,
        itemOrder = listOf(Screen.Home, Screen.Library, Screen.Mine, Screen.Settings),
        indicator = NavIndicator.UNDERLINE,
    ),
    grid = GridSpec(columnScale = 1f, cardSpanOverride = 0),
    surfaces = SurfaceSpec(
        dialogForm = OverlayForm.CENTER_DIALOG,
        searchForm = OverlayForm.CENTER_DIALOG,
        toastAnchor = SlotAlignment.CENTER,
    ),
    chromeDock = ChromeDock.BOTTOM,
    allowChromeReorder = false,   // Q7 未裁决前保持 false
)
```

**③ 风格定义（风格文件的唯一导出）**

```kotlin
internal val ClassicStyleDefinition = UiStyleDefinition(
    id = UiStyle.CLASSIC,
    dark = NasPalettes.Dark,
    light = NasPalettes.Light,
    style = ClassicStyle,
    layout = ClassicLayout,
    supportsLight = true,
)
```

> **这份数据如何直接还原当前界面**：
> - **颜色**：`dark` / `light` 直接引用冻结的 `NasPalettes.Dark` / `NasPalettes.Light`，`NasMusicColors.*` 零改动。
> - **造型**：`ClassicStyle.shapes` 与 `FlatShape` 六档逐项相等（同一组 `RoundedCornerShape` 值）、`motion` 等于 `FlatMotion`、`decoration = NONE`；`borders.cardWidth = 1.dp` + `presence.showCardOutline = true` 对应现有 `SettingsGroupCard` / Home Hero / 对话框面板的 `1dp Hairline` 边框（`FocusableSurface` 保留「仅浅色 Surface 容器加线」的现状条件）；`presence.showSectionDivider = true` 对应 Library / Mine Tab 行底部 1dp Hairline；`showCornerBadge = true` 对应 `CoverCountBadge`；`showFocusBar = true` 对应 `flatFocusBar`；`dialogChrome = PLAIN` 对应现有无外框对话框。
> - **布局**：`chrome` 顺序 = `AppRoot.kt:348` 现有 `Column` 子项顺序；5 页 `slots` 顺序 = 各页现有区块顺序（NowPlaying 为左栏→右栏→底部）。`SlotSpec.weight = 0f` 的槽按内容高度，`weight > 0` 的槽（`CONTENT` / `LIB_CONTENT` / `SET_CONTENT` / `MINE_CONTENT` / `NP_LYRICS`）在所在容器内用 `Modifier.weight(weight)`。`NowPlaying` 用 `LayoutMode.SPLIT` + `SlotSpec.pane`（`MAIN` 左栏 / `SECONDARY` 右栏 / `FOOTER` 底部）保留现有「左栏（封面→控制→模式）/ 右栏歌词 / 底部进度」骨架：`ScreenSlotHost` 先按 `pane` 分栏、同栏内按 `order` 组合 Row/Column，槽内渲染器只画自己的内容；重排时既可调 `order`，也可改 `pane` 把 Slot 换栏（组合顺序仍 = 焦点顺序）。数据条件（如最近播放为空不显示、搜索横幅仅 `filterQuery` 非空时显示）仍留在槽渲染器内，槽 `visible` 只管风格层显隐。
> - **阶段**：L1 只消费 `chrome`（`screens` 可留空）；L2 逐页把对应 `ScreenLayoutSpec` 接进 `ScreenSlotHost`，每页完成时该页在 CLASSIC 下逐像素一致；其余 11 页继续走原 `when(currentScreen)`。

后续风格（如「剧场模式」）只需在**同一个风格文件**里改写这张表，例如把 `NP_LYRICS` 提到 `order = 0`、`NP_COVER` 改 `COMPACT`、隐藏 `HOME_HERO`——**所有界面同步重排，不改任何页面文件**；框架槽本身的位置变化（如把 `MINI_PLAYER` 移到 `TOP_BAR` 之后）以 §8 Q7 裁决为准，裁决通过后再启用 `allowChromeReorder`。

### 5.6 硬约束与风险解法

| # | 约束 / 风险 | 解法 |
|---|---|---|
| 1 | **焦点顺序错乱** | 严格按 `SlotSpec.order` 组合渲染，⛔ 禁用绝对坐标/跨层偏移来「摆位置」；视觉顺序 = 焦点顺序 |
| 2 | **屏幕切换过渡副作用**（`AppRoot.kt:346` v2.36.0 D10） | `AppShellScaffold` 保持裸 `Column` 硬切；风格切换不做 `AnimatedContent`，避免 handler 置空 / 重复拉数据 / 滚动位丢失 |
| 3 | **自适应契约被破坏** | Theme 只给 `order / visible / weight / paddingScale / variant`，**不给绝对坐标与 dp 尺寸**；`pagePadding` 三形态、`UiMode`、`LocalDensity` 0.82 仍在 Slot 内部生效 |
| 4 | **功能控件被隐藏** | `TOP_BAR` / `CONTENT` / `BOTTOM_NAV` 为必需框架槽（`CONTENT` 属 `chrome`，不是页面 Slot）；门禁断言 `chrome` 三者 `visible = true` 且 `TOP_BAR` 不可隐藏（返回/搜索入口），每个 `ScreenLayoutSpec.slots` 必含该页主内容槽（`HOME_RECENT` / `LIB_CONTENT` / `SET_CONTENT` / `MINE_CONTENT` / `NP_LYRICS`），避免页面空白。`visible` 是表级声明，TV 上 `BOTTOM_NAV` / `PORTRAIT_PLAYER_BAR` 仍由渲染器内 `isPhonePortrait` 条件决定不渲染 |
| 5 | **沉浸/全屏条件被绕过** | `!isImmersive && !showMv && !showKaraoke && !showVisualizer`、竖屏三槽条件与 `MINI_PLAYER`/`PORTRAIT_PLAYER_BAR` 互斥、以及 `ForceDarkPalette` 三处保持原逻辑，布局表不得覆盖（§5.3 注） |
| 6 | **切风格丢状态** | `key(spec.id)` 用稳定 SlotId，⛔ 不用 `key(screen)` 或 `key(uiStyle)` 包整棵子树，避免滚动位与播放器状态重建 |
| 7 | **Slot 渲染函数闭包膨胀** | `LocalSlotRenderers` 在 `AppRoot` 内按 `viewModel` 稳定构造并 `remember`，⛔ 不在每次重组新建 lambda 映射（防止整树无效重组） |

### 5.7 明确不放进 Theme 的重排内容

| 内容 | 归属 | 理由 |
|---|---|---|
| 业务数据排序（最近播放 / 字母 / 年份 / 评分） | 用户偏好或业务状态 | 是「看什么」，不是「怎么摆」，与风格无关 |
| `Screen` 导航栈与 BACK 逻辑（`AppRoot.kt:322-340`） | 交互契约 | 换肤不能改变返回语义与页面跳转 |
| Slot 内部控件排列与业务字段 | 页面自身 | Theme 只管 Slot 及以上的总体结构（§5.6） |
| 绝对 dp 坐标与像素偏移 | 禁用（§5.6） | 破坏三形态自适应与焦点顺序 |
| `pagePadding` / `FlatSpace` / `FontSize` / `FlatFocus` | 公共常量 / 公共尺度层 | 已在 `ui/theme/` 内，不复制进风格文件（§3.5） |
| 播放 / 下载 / 搜索 / 网络业务流程 | 业务层 | 与 UI 重排无关 |
---

## 6. 第一步开发实施手册（P0：公共底层 + 第一套风格 CLASSIC）

> 本章是 **§0.2 P0 的可开工细化**，目标单一：**把「界面风格」抽成一套公共底层与注册表，并把当前线上界面逐字节登记为第一套风格 `CLASSIC`**。
> 完成后：用户已能在设置页看到并切换风格（P0 仅 `CLASSIC`，视觉与现在**逐字节一致**）；后续 P1 新增风格只需往注册表加条目，不改业务页面。

### 6.1 目标与完成定义

- ✅ 新增 `UiStyle` / `NasStyle` / `NasStyleRegistry` / `styles/ClassicStyle.kt` 四个文件与一套门禁测试；
- ✅ `NASMusicTVTheme` 接收 `uiStyle` 并同时提供 `LocalNasPalette` + `LocalNasStyle`；
- ✅ `LocalNasStyle` 与 `ClassicStyle.shapes` 登记完毕（六档与现有 `FlatShape` 逐字节相等）；`FlatShape` / `FlatMotion` / `FlatFocus` **P0 全部保持静态**（§6.6），零文本门禁破坏；
- ✅ `AppSettings` / `AppPreferences`（含 `PlayerPrefs` 转发与冷启动镜像）/ `MainActivity` / `MainViewModel` / `SettingsBranch` / `SettingsScreen` / `GeneralSettingsSection` 全链路接线；老备份无损导入；
- ✅ `CLASSIC` 下所有数值等于现值，UI 零视觉漂移；全量单测 0 失败、`lintDebug` 0 Error。

**不在 P0**：五套新风格色板与 `FlatShape` composable getter 垫片（P1，含 6 处非组合令牌与 2 个测试文件 5 条门禁正则同步改造）、`StyleLayout` / `StylePresence` / `AppLayoutSpec` 的消费（P1/L1）、Slot 化（L2）。

### 6.2 分层与逐文件清单

```
data/model/UiStyle.kt             ── 风格标识（纯枚举，可进备份 JSON）
ui/theme/NasStyle.kt              ── 风格令牌 + LocalNasStyle + ClassicStyle
ui/theme/NasStyleRegistry.kt      ── 风格注册表：UiStyle → (dark palette, light palette, NasStyle)
ui/theme/styles/ClassicStyle.kt   ── 第一套风格定义
ui/theme/Theme.kt                 ── 门面 NASMusicTVTheme：双轴解析 + 提供两个 CompositionLocal
ui/theme/FlatTokens.kt            ── ⛔ 不动（P1 才把 FlatShape 改 composable getter）
ui/components/FocusableSurface.kt ── ⛔ 不动（文本断言锁定 shape: Shape = FlatShape.sm）
```

**新增 5 个文件**：

| 文件（包路径） | 预估行数 | 职责 |
|---|---|---|
| `app/src/main/java/com/nasmusic/tv/data/model/UiStyle.kt` | ~25 | 风格枚举、`fromKey`、`Default = CLASSIC` |
| `app/src/main/java/com/nasmusic/tv/ui/theme/NasStyle.kt` | ~75 | `NasStyle` / `StyleShapes` / `StyleMotion` / `StyleDecoration` / `LocalNasStyle` / `ClassicStyle` |
| `app/src/main/java/com/nasmusic/tv/ui/theme/NasStyleRegistry.kt` | ~80 | `UiStyleDefinition`、`definition`、`palette`、`effectiveDarkTheme`、`registeredIds`、`resolveEffectiveDark` |
| `app/src/main/java/com/nasmusic/tv/ui/theme/styles/ClassicStyle.kt` | ~25 | 第一套风格定义：注册现有 Dark / Light 与 `ClassicStyle` |
| `app/src/test/java/com/nasmusic/tv/ui/theme/UiStyleContractTest.kt` | ~150 | 回归等价、能力声明、备份回落、**负向自证** |

**修改 11 项清单（共 13 个文件：中英文两份 `strings.xml` 各算 1 个文件）**（含设置页动作链路的 3 个透传文件，缺任一个都会编译失败或点不动）：

| 文件 | 改动摘要 | 预估 diff |
|---|---|---|
| `ui/theme/Theme.kt` | `NASMusicTVTheme` 增 `uiStyle` 参数；palette 从注册表解析并同时提供 `LocalNasStyle`（§6.3 diff 级） | ~6 行 |
| `data/model/AppSettings.kt` | 增 `val uiStyle: UiStyle? = null`（**必须可空 + 默认值**） | ~6 行 |
| `data/prefs/AppPreferences.kt` | 增 `keyUiStyle`、`KEY_UI_STYLE_MIRROR`、`cachedUiStyle`、镜像收集块、`appSettings` 映射、`setUiStyle`、`getUiStyleSync`、备份导入一行（§6.4） | ~22 行 |
| `data/prefs/PlayerPrefs.kt` | 增 `suspend fun setUiStyle(style: UiStyle) = prefs.setUiStyle(style)`（`:49` 旁转发） | ~2 行 |
| `ui/MainActivity.kt` | 冷启动 / 运行期 / 系统栏三处解析接入 `uiStyle`；主题包裹传 `uiStyle`（§6.4 逐行） | ~18 行 |
| `ui/viewmodel/MainViewModel.kt` | 增 `updateUiStyle(style: UiStyle)`（`:5866` 旁，与 `updateThemeMode` 同款） | ~4 行 |
| `ui/components/branches/SettingsBranch.kt` | `SettingsScreenParams(...)` 增 `onChangeUiStyle = { viewModel.updateUiStyle(it) }`（`:448` 旁） | ~1 行 |
| `ui/screens/SettingsScreen.kt` | `SettingsScreenParams` 增 `onChangeUiStyle` 字段；`SettingsGeneralSection` 参数增并透传；`GeneralSettingsActions(...)` 补传（`:135` / `:563` / `:1172`） | ~8 行 |
| `ui/screens/settings/GeneralSettingsSection.kt` | `GeneralSettingsActions` 增 `onChangeUiStyle`；外观与动效卡插入「界面风格」芯片行（`:98` 的 `}` 之后、`:101` 之前） | ~20 行 |
| `res/values/strings.xml` / `values-en/strings.xml` | 各新增 `settings_ui_style` / `settings_ui_style_classic` | ~2 行 × 2 |
| `app/src/test/java/com/nasmusic/tv/ui/theme/FlatTokenLiteralGateTest.kt`、`scripts/audit_ui_token_drift.py` | `rounded` 规则豁免风格定义文件（`ui/theme/styles/` 与 P0 的 `ui/theme/NasStyle.kt`；两处口径同源、必须同改） | ~4 行 × 2 |

> `data/prefs/BackupGson.kt` **无需修改**：`TolerantEnumAdapterFactory` 对未知枚举名自动回落该枚举首个常量，`UiStyle` 首常量 = `CLASSIC`；备份 JSON 写的是枚举名（如 `"CLASSIC"`），不是 DataStore 的 `key`（`"classic"`）。

### 6.3 完整接口签名（P0 可直接粘）

```kotlin
// data/model/UiStyle.kt —— P0 形态（仅 CLASSIC）；P1 按 §4.5 逐个追加常量
package com.nasmusic.tv.data.model

/** 界面风格。⚠️ 首个常量必须是 CLASSIC：backupGson 回落目标 = 现有线上外观。 */
enum class UiStyle(val key: String) {
    CLASSIC("classic"),
    ;
    companion object {
        val Default: UiStyle = CLASSIC
        fun fromKey(key: String?): UiStyle =
            entries.find { it.key.equals(key, ignoreCase = true) } ?: Default
    }
}
```

```kotlin
// ui/theme/NasStyle.kt —— P0 形态（shapes / motion / decoration）；P1 扩字段见 §3.3，形状垫片见 §6.6
package com.nasmusic.tv.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
// P1 形状垫片启用时才需 import Composable / ReadOnlyComposable

@Immutable
data class StyleShapes(
    val none: Shape, val xs: Shape, val sm: Shape, val md: Shape,
    val lg: Shape, val pill: Shape,
)

@Immutable
data class StyleMotion(val instant: Int, val quick: Int, val standard: Int)

enum class StyleDecoration { NONE }

@Immutable
data class NasStyle(
    val shapes: StyleShapes,
    val motion: StyleMotion,
    val decoration: StyleDecoration,
)

/** 第一套风格：与现有 FlatShape / FlatMotion / 扁平无装饰逐项等价。 */
val ClassicStyle = NasStyle(
    // 风格文件是形状令牌的定义处（§3.5.1）⇒ 写字面量；⛔ P0 必须同步豁免
    // FlatTokenLiteralGateTest 与 scripts/audit_ui_token_drift.py 对 ui/theme/styles/ 与 ui/theme/NasStyle.kt 的 rounded 扫描
    shapes = StyleShapes(
        none = RoundedCornerShape(0.dp),
        xs = RoundedCornerShape(4.dp),
        sm = RoundedCornerShape(8.dp),
        md = RoundedCornerShape(14.dp),
        lg = RoundedCornerShape(20.dp),
        pill = RoundedCornerShape(percent = 50),
    ),
    motion = StyleMotion(instant = 90, quick = 150, standard = 220),
    decoration = StyleDecoration.NONE,
)

/** 默认值取 ClassicStyle，保证未包主题的预览与单测不崩。 */
val LocalNasStyle = staticCompositionLocalOf { ClassicStyle }
```

```kotlin
// ui/theme/NasStyleRegistry.kt —— P0 形态
package com.nasmusic.tv.ui.theme

import androidx.compose.runtime.Immutable
import com.nasmusic.tv.data.model.UiStyle
import com.nasmusic.tv.ui.theme.styles.ClassicStyleDefinition

@Immutable
data class UiStyleDefinition(
    val id: UiStyle,
    val dark: NasPalette,
    val light: NasPalette,
    val style: NasStyle,
    /** false = 该风格仅深色；effectiveDarkTheme 会强制深色，ThemeMode 枚举不变 */
    val supportsLight: Boolean = true,
)

object NasStyleRegistry {
    private val definitions: Map<UiStyle, UiStyleDefinition> = linkedMapOf(
        UiStyle.CLASSIC to ClassicStyleDefinition,
        // P1 逐行追加，顺序与设置页芯片顺序一致：
        // UiStyle.COSMIC to CosmicStyleDefinition,
    )

    /** 门禁遍历用：新增枚举常量但忘记登记时判红（否则 definition() 会静默回落 CLASSIC）。 */
    internal fun registeredIds(): Set<UiStyle> = definitions.keys

    fun definition(style: UiStyle): UiStyleDefinition =
        definitions[style] ?: definitions.getValue(UiStyle.Default)

    fun palette(style: UiStyle, darkTheme: Boolean): NasPalette {
        val def = definition(style)
        return if (resolveEffectiveDark(darkTheme, def.supportsLight)) def.dark else def.light
    }

    /** 系统栏 / 冷启动底色 / 主题包裹必须共用本函数，避免「风格强制深色但系统栏仍浅色」。 */
    fun effectiveDarkTheme(style: UiStyle, darkTheme: Boolean): Boolean =
        resolveEffectiveDark(darkTheme, definition(style).supportsLight)
}

/** 纯谓词（单测直接喂正/反例，与生产走同一份逻辑）。 */
internal fun resolveEffectiveDark(darkTheme: Boolean, supportsLight: Boolean): Boolean =
    darkTheme || !supportsLight
```

```kotlin
// ui/theme/FlatTokens.kt —— P0 ⛔ 不动：FlatShape / FlatMotion / FlatFocus 全部保持静态。
// 理由：294 处 FlatShape.* 读取中有 6 处在 BrowseTokens / SettingsTokens 的非组合对象属性里，
// 且 5 处源码文本断言锁定现状（§6.6）。P1 需要形状差异化时再切 getter：
object FlatShape {
    val none: Shape @Composable @ReadOnlyComposable get() = LocalNasStyle.current.shapes.none
    // ... xs / sm / md / lg / pill 同理
}
// 同步把 BrowseTokens.cardShape/coverShape/countBadgeShape 与 SettingsTokens.cardShape/rowShape/chipShape
// 改为 @Composable @ReadOnlyComposable get() = FlatShape.md/sm/pill（消费点零改动）。
// ⚠️ 2 个测试文件 5 条文本断言**无需放宽**：其正则均匹配 `= FlatShape.xxx`（如 cardShape\s*=\s*FlatShape.md），
//    getter 写法 `get() = FlatShape.md` 仍命中（SettingsGroupCardContractTest:32-36 ×2 +
//    LibraryBrowseCardStyleGateTest:118-120 ×3）；FocusableSurface 的 5 处文本断言同样不动
//    （:116 保持 `shape: Shape = FlatShape.sm` 不变）。
// ⛔ FlatMotion 永久保持 const val；⛔ FlatFocus 永久保持静态 3dp。
```

```kotlin
// ui/theme/Theme.kt —— 只改 4 处（:606-652 既有 highContrast DisposableEffect 块原样保留，⛔ 不整段替换）
// ① 顶部 import 增：import com.nasmusic.tv.data.model.UiStyle
// ② 签名（:607-610）增 uiStyle（带默认值、在 content 之前 ⇒ 尾随 lambda 调用点零改动）：
@Composable
fun NASMusicTVTheme(
    darkTheme: Boolean = true,
    uiStyle: UiStyle = UiStyle.Default,
    content: @Composable () -> Unit
) {
    // ③ :611 原 `val palette = if (darkTheme) NasPalettes.Dark else NasPalettes.Light` 改为：
    val palette = NasStyleRegistry.palette(uiStyle, darkTheme) // 内部已应用 effectiveDarkTheme
    val colorScheme = remember(palette) { colorSchemeFor(palette) }
    val lyricsTheme = remember(palette) { lyricsThemeData(palette) }
    // ... :621-639 既有 isHighContrast / DisposableEffect 原样保留 ...
    // ④ :640-644 的 CompositionLocalProvider 增一行 `LocalNasStyle provides NasStyleRegistry.definition(uiStyle).style`
    CompositionLocalProvider(
        LocalNasPalette provides palette,
        LocalNasStyle provides NasStyleRegistry.definition(uiStyle).style,
        LocalLyricsTheme provides lyricsTheme,
        LocalHighContrast provides isHighContrast
    ) {
        MaterialTheme(colorScheme = colorScheme, typography = AppTypography, shapes = AppShapes, content = content)
    }
}
```

> ⚠️ P0 不改 `FlatShape`：`NasMusicColors`（1273 处 / 94 文件）已是 composable getter，而 `FlatShape` 的 294 处 `FlatShape.*` 读取里有 **6 处**位于 `BrowseTokens.kt:23-25`、`SettingsTokens.kt:21-23` 的非组合对象属性中，另有 5 处源码文本断言锁定 `FlatShape` / `FlatMotion` / `FlatFocus` 默认值（§6.6）。因此形状垫片与这 6 处令牌、3 处门禁正则同步放到 P1，P0 只登记 `LocalNasStyle` + `ClassicStyle` 基线。

### 6.4 现有文件改造点（`file:line`，已全量核实）

| 文件:行 | 现状 | 动作 |
|---|---|---|
| `Theme.kt:607-652` | `NASMusicTVTheme(darkTheme)` 二选一 `NasPalettes` | 按 §6.3 改 4 处（import / 签名 / `:611` palette / `:640-644` 增 `LocalNasStyle`）；`NasPalettes.Dark/Light`、`colorSchemeFor`、`lyricsThemeData`、highContrast 块不动 |
| `Theme.kt:149-158` | `systemBarSurfaceColor(darkTheme, lightIconsSupported)` 直取 `NasPalettes`；`statusBarSurfaceColor` / `navigationBarSurfaceColor` 单参 | **P0 三个函数签名均不改**（保住 `SystemBarColorTest` 4 例 / 5 处断言）；`MainActivity` 调用处改传 `effectiveDark` |
| `FlatTokens.kt:14-21` | `object FlatShape` 六个 `RoundedCornerShape` | **P0 不动**；数值在 `ClassicStyle.shapes` 登记等价基线，P1 才切 getter |
| `FlatTokens.kt:28-38` | `FlatMotion` 三常量、`FlatFocus` 两宽度 | **不动** |
| `FocusableSurface.kt:116-118` | `shape: Shape = FlatShape.sm`、`animationDurationMs: Int = FlatMotion.QUICK` | **P0 / P1 均不动**：`FocusIndicatorContractTest.kt:249,251` 文本断言锁定；P1 `FlatShape.sm` 改 getter 后，此 `@Composable` 默认参数自动读 `LocalNasStyle.current.shapes.sm` |
| `BrowseTokens.kt:23-25`、`SettingsTokens.kt:21-23` | 非组合对象属性 `cardShape` / `coverShape` / `countBadgeShape` / `rowShape` / `chipShape` 直接读 `FlatShape.*` | **P0 不动**；P1 随 `FlatShape` 垫片把这 6 个属性改为 `@Composable @ReadOnlyComposable get()`（消费点零改动）；`SettingsGroupCardContractTest.kt:32-36` 与 `LibraryBrowseCardStyleGateTest.kt:118-120` 的 5 条 `= FlatShape.*` 文本断言原样通过、**无需放宽**（§6.6） |
| `AppSettings.kt:35` 附近 | `themeMode: ThemeMode? = null` | 紧邻其后增 `val uiStyle: UiStyle? = null`（可空 + 默认值；`AppSettings` 构造点均为命名参数/默认值，无位置参数错位） |
| `AppPreferences.kt:412` | `private val keyThemeMode = stringPreferencesKey("settings_theme_mode")` | 增 `private val keyUiStyle = stringPreferencesKey("settings_ui_style")` |
| `AppPreferences.kt:147-148`（companion） | `KEY_THEME_MODE_MIRROR = "theme_mode"` | 增 `internal const val KEY_UI_STYLE_MIRROR = "ui_style"` |
| `AppPreferences.kt:257-258` | `@Volatile cachedThemeMode` 初值从 `displayMirrorPrefs` 读 | 增 `@Volatile private var cachedUiStyle: String = displayMirrorPrefs.getString(KEY_UI_STYLE_MIRROR, null) ?: UiStyle.Default.key` |
| `AppPreferences.kt:379-389` | `startProviderMirrors` 内 `dataStore.data.map{...}.distinctUntilChanged().collect { cachedThemeMode = it.key; displayMirrorPrefs.edit()... }` | 同款增一块：`dataStore.data.map { it[keyUiStyle] ?: UiStyle.Default.key }.distinctUntilChanged().collect { cachedUiStyle = it; displayMirrorPrefs.edit().putString(KEY_UI_STYLE_MIRROR, it).apply() }`（**不是**在 `setUiStyle` 里同步写镜像） |
| `AppPreferences.kt:1027-1033` | `appSettings` 映射 `themeMode` / `darkTheme` | 增 `uiStyle = UiStyle.fromKey(prefs[keyUiStyle])`（生产永远非空，老数据回落 `CLASSIC`；import `UiStyle`） |
| `AppPreferences.kt:1113-1116` | `setThemeMode(mode)` | 增 `suspend fun setUiStyle(style: UiStyle) = dataStore.edit { it[keyUiStyle] = style.key }` |
| `AppPreferences.kt:1119` | `getThemeModeSync()` | 增 `fun getUiStyleSync(): UiStyle = UiStyle.fromKey(cachedUiStyle)`（`@Volatile` 镜像，零 IO） |
| `AppPreferences.kt:2683-2685` | 备份导入 `resolveThemeMode(...)` 写双键 | 增 `prefs[keyUiStyle] = (settings.uiStyle ?: UiStyle.Default).key`（缺字段为 null；未知枚举名已被 `BackupGson` 回落 `CLASSIC`）；导出自动带出 `AppSettings.uiStyle`，无需改导出 |
| `PlayerPrefs.kt:49` | `suspend fun setThemeMode(mode) = prefs.setThemeMode(mode)` | 同款增 `suspend fun setUiStyle(style: UiStyle) = prefs.setUiStyle(style)`（import `UiStyle`） |
| `MainActivity.kt:242-248` | 冷启动 `resolveDarkTheme(prefs.getThemeModeSync(), ...)` + `NasPalettes` 取底色 | import `UiStyle` / `NasStyleRegistry`；增 `val uiStyle = prefs.getUiStyleSync()`；`val effectiveDark = NasStyleRegistry.effectiveDarkTheme(uiStyle, darkTheme)`；底色改 `NasStyleRegistry.palette(uiStyle, effectiveDark).background`；`:246-247` 传 `effectiveDark` |
| `MainActivity.kt:292-296` | `setContent` 内 `resolveDarkTheme(settings.themeMode ?: SYSTEM, ...)` | 增 `val uiStyle = settings.uiStyle ?: UiStyle.Default` 与 `val effectiveDark = NasStyleRegistry.effectiveDarkTheme(uiStyle, darkTheme)`（`:358` 与 `:324` 用 `effectiveDark`） |
| `MainActivity.kt:324-332` | 系统栏 `LaunchedEffect` key 含 `darkTheme`，调用传 `darkTheme` | key 改传 `effectiveDark` 并并入 `uiStyle`；`:328-329` 图标明暗与 `:331-332` 底色均用 `effectiveDark`（函数签名不动） |
| `MainActivity.kt:358` | `NASMusicTVTheme(darkTheme = darkTheme)` | 改 `NASMusicTVTheme(darkTheme = effectiveDark, uiStyle = uiStyle)`（`effectiveDark` 已含 `supportsLight`，与 `NasStyleRegistry.palette` 内部再次应用为幂等；传前者供系统栏 / 冷启动同源，传后者供主题门面解析 palette 与 style） |
| `MainViewModel.kt:5867-5869` | `fun updateThemeMode(mode: ThemeMode) = viewModelScope.launch { prefs.player.setThemeMode(mode) }` | 同款增 `fun updateUiStyle(style: com.nasmusic.tv.data.model.UiStyle) = viewModelScope.launch { prefs.player.setUiStyle(style) }` |
| `SettingsBranch.kt:448` | `onChangeThemeMode = { viewModel.updateThemeMode(it) },`（`SettingsScreenParams(...)` 内） | 紧邻其后增 `onChangeUiStyle = { viewModel.updateUiStyle(it) },` |
| `SettingsScreen.kt:135` | `SettingsScreenParams.onChangeThemeMode: (ThemeMode) -> Unit` | 增 `val onChangeUiStyle: (UiStyle) -> Unit = {}`（import `UiStyle`） |
| `SettingsScreen.kt:563` | `SettingsGeneralSection(..., onChangeThemeMode = params.onChangeThemeMode, ...)` | 增 `onChangeUiStyle = params.onChangeUiStyle,` |
| `SettingsScreen.kt:1155-1165` | `SettingsGeneralSection` 参数表 | 增 `onChangeUiStyle: (UiStyle) -> Unit = {},` |
| `SettingsScreen.kt:1172-1178` | `GeneralSettingsActions(...)` | 增 `onChangeUiStyle = onChangeUiStyle,` |
| `GeneralSettingsSection.kt:34-40` | `GeneralSettingsActions` | 增 `val onChangeUiStyle: ((UiStyle) -> Unit)? = null`（与 `onChangeLanguage` / `onChangeScreenOrientation` 同为可空可选，其余构造点不破坏；import `UiStyle`） |
| `GeneralSettingsSection.kt:98-101` | 主题三态芯片 `Row` 在 `:98` 结束（`:99`–`:100` 为两行注释），`:101` 是字号 `SettingsHint` | 插入「界面风格」块（插在 `:98` 的 `}` 之后、`:99` 注释之前；见下方可粘代码）；`SettingsChip`（`SettingsComponents.kt:649`）与 `SettingsChipRow`（`:697`）均同包 |
| `FlatTokenLiteralGateTest.kt`（扫 `ui` 全目录）、`scripts/audit_ui_token_drift.py`（同源） | `rounded` 规则命中 `RoundedCornerShape(0/4/8/14/20.dp)`；现有 `FlatTokens.kt` 靠 `flat_token_whitelist.txt:15-19` 豁免 | P0 新 `ClassicStyle.shapes` 会命中 ⇒ 两处扫描同步排除 `ui/theme/styles/` 与 `ui/theme/NasStyle.kt`（优先排除，避免把风格定义当待办写进白名单） |
| `AppRoot.kt:84` | `import ...NASMusicTVTheme`（**未使用**） | ⛔ 不动：该文件没有主题调用点，只有 `ForceDarkPalette`（`:460`、`:907`） |

**设置页外观与动效卡插入代码（P0 可直接粘）**：

```kotlin
// GeneralSettingsSection.kt —— 插在 :98 主题芯片 Row 的 `}` 之后（:99–:100 注释之前）、:101 字号 SettingsHint 之前
// 需要 import：com.nasmusic.tv.data.model.UiStyle（SettingsChip / SettingsHint 同包，无需 import）
SettingsHint(stringResource(R.string.settings_ui_style))
Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(FlatSpace.s3),
    verticalAlignment = Alignment.CenterVertically
) {
    UiStyle.entries.forEach { style ->
        SettingsChip(
            label = stringResource(
                when (style) {
                    UiStyle.CLASSIC -> R.string.settings_ui_style_classic
                    // P1 每新增一种风格在此加 1 行
                }
            ),
            selected = (state.settings.uiStyle ?: UiStyle.Default) == style,
            onClick = { actions.onChangeUiStyle?.invoke(style) },
            modifier = Modifier.weight(1f),
        )
    }
}
```

> P0 只有 `CLASSIC` 一项，沿用主题芯片行的 `Row + weight(1f)` 占满宽；P1 六项时按 **§3.7** 换成 `SettingsChipRow(items = UiStyle.entries, tv = 3, phonePortrait = 2, medium = 3)`（TV/横屏 3+3 两行、竖屏 2×3），并给 `SettingsChip` 增 `enabled` 参数实现「仅深色风格下主题模式行置灰」（设置页只显示风格名，不展示任何风格细节）。⛔ 不用 `horizontalScroll` / `FlowRow`。

### 6.5 CLASSIC 关键参数表（逐字节回归基线）

| 令牌 | 参数值 | 来源 |
|---|---|---|
| `NasPalettes.Dark` | `ThemeContrastTest` 冻结 19 项（17 个 hex + 2 个 glow）；`hairline` / `hairlineStrong` 逐字段回归但未入冻结表 | `ThemeContrastTest.kt:121-162` 逐字节断言 |
| `NasPalettes.Light` | `background = #F3F5F9`，`surface = #FFFFFF` 等 | `ThemeContrastTest.kt:109-112` |
| `ClassicStyle.shapes` | `0 / 4 / 8 / 14 / 20 dp`、`pill = 50%`（与 `FlatShape` 逐项相等） | `FlatTokens.kt:14-21`；风格文件按 §3.5.1 写同一组字面量 |
| `ClassicStyle.motion` | `90 / 150 / 220 ms` | `FlatTokens.kt:28-32` |
| `ClassicStyle.borders` | `cardWidth = 1.dp`、`emphasisWidth = 0.dp`、`focusRingStyle = SOLID` | `SettingsComponents.kt:91`、`HomeScreen.kt:307`、`FocusableSurface.kt:197`、`FocusIndicator.kt:424` |
| `ClassicStyle.elevation` | 全 0 / `Color.Transparent` / `misregister = false` / `texture = NONE` | 现状无投影、无纹理 |
| `ClassicStyle.typography` | `fontFamily = null`、`displayWeight = Bold`、`letterSpacing = 0.sp`、`uppercaseDisplay = false` | `Theme.kt:462-480`（`FlatType.Display`）、`AppTypography` |
| `ClassicStyle.density` | `uiScale = 1f`、`cardPaddingScale = 1f` | `MainActivity.kt:342-351`（手机 0.82 由既有 `uiDensity` 提供） |
| `ClassicStyle.layout` | `TOP_END` / `START` / `BOTTOM` / `ROW_START` | `BrowseComponents.kt:112-118`、`HomeScreen.kt:519`、`LibraryScreen.kt:745`、`FocusIndicator.kt:437` |
| `ClassicStyle.presence` | `showCardOutline` / `showSectionDivider` / `showCornerBadge` / `showFocusBar` = true，`dialogChrome = PLAIN`，其余 false | 现有 1dp `Hairline` 边框 / Tab 底部 hairline / `CoverCountBadge` / `flatFocusBar` |
| `FlatFocus`（公共不变量） | `ringWidth = 3.dp`、`barWidth = 3.dp` | `FlatTokens.kt:34-38`、`FocusIndicatorContractTest.kt:222-259` |
| `StyleDecoration` | `NONE`（无装饰、无 halo、无焦点缩放） | `FlatTokens.kt:49` 既有裁决 |
| `keyUiStyle` | DataStore `"settings_ui_style"`（存 `key`，默认 `"classic"`）；备份 JSON 字段 `uiStyle`（Gson 写枚举名 `"CLASSIC"`） | 新增；`KEY_UI_STYLE_MIRROR = "ui_style"` 仅用于冷启动镜像 |

### 6.6 最容易搞错的「复用」与「调用点」（全量 grep 实证）

| 误解 | 事实（含 `file:line`） | 正确做法 |
|---|---|---|
| 「P0 就把 `FlatShape` / `FlatMotion` / `FlatFocus` 一起改成 composable getter」 | `FlatMotion.STANDARD` 被 `BrowseTokens.kt:41` 与 `SettingsTokens.kt:60` 写成 `const val animMs = ...` ⇒ 改 getter **直接编译失败**；`FlatFocus.ringWidth` 被 `FocusIndicator.kt:421,440` 两个**非 Composable** 扩展函数用作默认参数，且被 `FocusIndicatorContractTest.kt:226,241,256` 做**源码文本硬断言**；`FlatShape` 的 294 处 `FlatShape.*` 读取中有 **6 处**在 `BrowseTokens.kt:23-25` / `SettingsTokens.kt:21-23` 的非组合对象属性里，且 `FocusIndicatorContractTest.kt:249,251`、`SettingsGroupCardContractTest.kt:32-36`、`LibraryBrowseCardStyleGateTest.kt:118` 文本断言锁定 `FlatShape.` / `FlatMotion.QUICK` 字面量 | **P0 三者全不动**，只登记 `LocalNasStyle` + `ClassicStyle`；P1 才切 `FlatShape` getter，并同步改 6 处令牌属性（**2 个测试文件 5 条正则无需放宽**，其 `= FlatShape.*` 模式仍命中 getter 写法；`FocusIndicatorContractTest` 的 5 处断言亦不动）；`FlatMotion` / `FlatFocus` 永久静态，风格动效差异由 `NasStyle.motion` 在 `@Composable` 壳组件里读取 |
| 「要改 `FocusableSurface.kt:116` 的默认 shape」 | `FocusIndicatorContractTest.kt:249` 硬断言源码含 `shape: Shape = FlatShape.sm`，`:256` 硬断言 `focusBorderWidth: Dp = FlatFocus.ringWidth` | P0 / P1 均不改该文件；P1 `FlatShape.sm` 改 getter 后默认参数自动跟随 `LocalNasStyle` |
| 「`AppRoot.kt` 也要改 `NASMusicTVTheme` 调用点」 | 全量 grep：`NASMusicTVTheme` 生产调用点**只有 `MainActivity.kt:358` 一处**；`AppRoot.kt:84` 是残留的未使用 import | 只改 `MainActivity.kt`；`AppRoot.kt` 不动 |
| 「风格入口会改 `ForceDarkPalette` 覆盖范围」 | 共 **3 处**真实调用：`AppRoot.kt:460`（沉浸播放页）、`AppRoot.kt:907`（频谱舞台/照片墙）、`NowPlayingScreen.kt:316`（K 歌画布） | 三处均保持强制深色，不随 `UiStyle` 变；深色凭据仍取 `NasPalettes.Dark`；P1 起 `ForceDarkPalette` 还须同时提供**基线** `LocalNasStyle`（否则沉浸/频谱/K 歌区域内的壳组件仍读到当前风格令牌，违背 §0.3） |
| 「系统栏函数要改成吃 palette」 | `systemBarSurfaceColor(darkTheme, lightIconsSupported)` 被 `SystemBarColorTest.kt` 4 例 / 5 处断言锁定「必须取 `NasPalettes.Dark/Light.surface`」；`MainActivity` 调的是 `statusBarSurfaceColor` / `navigationBarSurfaceColor`（`:246,:247,:331,:332`） | P0 三个函数签名均不改，只在 `MainActivity` 传入 `effectiveDark`；若要支持多风格系统栏底色，须另开测试改造任务 |
| 「`AppSettings.uiStyle` 可以声明非空」 | `BackupGson.kt` 与 `ThemeBackupCompatTest.kt:30-104` 实证：Gson 反序列化老备份时新字段为 `null`，非空字段会绕过 Kotlin 检查引发 NPE | `val uiStyle: UiStyle? = null`；`UiStyle` 首常量 `CLASSIC` 承接回落 |
| 「`ThemeMode` 要加风格值」 | `ThemeModeTest.kt:78` 断言 `ThemeMode.entries.first() == SYSTEM`，10 例锁定三态 | `ThemeMode` 一字不改；风格独立成 `UiStyle` |
| 「备份 JSON 要改 `BackupGson` / 加自定义 adapter」 | `BackupGson.kt` 的 `TolerantEnumAdapterFactory` 对未知枚举名回落**首个常量**（`UiStyle` 首常量 = `CLASSIC`），导出写枚举名 | 不改 `BackupGson.kt`；只在 `ThemeBackupCompatTest` 补「未知 `uiStyle` 名回落 `CLASSIC`」用例 |
| 「设置页点芯片就能改风格」 | 动作链路共 6 跳：`GeneralSettingsSection` → `SettingsScreen` 透传 → `SettingsBranch` → `MainViewModel.updateUiStyle` → `PlayerPrefs.setUiStyle` → `AppPreferences.setUiStyle`；冷启动镜像另走 `startProviderMirrors` 的 `dataStore.data` 收集块 | 按 §6.2 / §6.4 清单一次补齐，缺任一跳编译失败或点击无效 |

### 6.7 单测门禁清单（新增 + 既有）

| 测试类 | 断言 | 负向自证 |
|---|---|---|
| `UiStyleContractTest`（新增） | ① `UiStyle.entries.first() == CLASSIC`、`fromKey(null/""/"unknown") == CLASSIC`；② `NasStyleRegistry.registeredIds()` 覆盖全部 `UiStyle.entries`（漏登记判红）；③ `palette(CLASSIC, true/false)` 的 **21 个颜色字段逐个 `assertEquals` 等于 `NasPalettes.Dark/Light`**；④ `ClassicStyle.shapes` 六档分别等于 `RoundedCornerShape(0/4/8/14/20.dp)` 与 `percent = 50`（与 `FlatShape` 等价）；⑤ `ClassicStyle.motion` 等于 `90/150/220`；⑥ `effectiveDarkTheme(CLASSIC, false) == false`；⑦ `backupGson.fromJson("""{"darkTheme":false}""", AppSettings::class.java)` 的 `uiStyle == null` 且 `fromKey(null) == CLASSIC`；⑧ `backupGson.fromJson("""{"uiStyle":"FUTURE_STYLE"}""", AppSettings::class.java).uiStyle == CLASSIC`（未知枚举名回落首常量） | 同一谓词喂反例必须失败（`ClassicStyle` 是不可变 `val`，反例用 `copy` 构造）：`assertFalse(ClassicStyle.copy(motion = ClassicStyle.motion.copy(quick = 151)) == ClassicStyle)`；`assertFalse(firstIsClassic(emptyList()))`（测试内私有谓词 `fun firstIsClassic(l: List<UiStyle>) = l.firstOrNull() == UiStyle.CLASSIC`，正向 `assertTrue(firstIsClassic(UiStyle.entries))`）；`assertTrue(resolveEffectiveDark(false, false))`（深色专属风格强制深色，生产与测试共用 §6.3 的 `internal fun resolveEffectiveDark`） |
| `ThemeContrastTest`（既有） | 深色冻结 + 浅色 `#F3F5F9` + 28 组对比度门槛 | 不改；P0 零违规 |
| `ThemeModeTest`、`ThemeBackupCompatTest`（既有） | 三态迁移、双键写入、老备份兼容 | 不改；P0 零违规 |
| `FocusIndicatorContractTest`、`SystemBarColorTest`、`SettingsGroupCardContractTest`、`LibraryBrowseCardStyleGateTest`、`FlatTokenLiteralGateTest`（既有） | 焦点 3dp 与默认参数 5 处文本契约、系统栏底色 4 例、令牌源码正则、`ui/` 裸字面量扫描 | 前四者不改；`FlatTokenLiteralGateTest` 仅按 §6.4 增加风格文件豁免（`ui/theme/styles/` 与 `ui/theme/NasStyle.kt`）。P0 零违规；P1 切 `FlatShape` getter 时上述 5 条 `= FlatShape.*` 断言与 FocusIndicator 的 5 处断言均原样通过、无需放宽 |

> ⚠️ 单测护栏一律 `assertTrue` / `assertEquals`；新增负向自证须与正向喂**同一份谓词**。

### 6.8 提交顺序（每步可独立验证）

1. **提交 1 · 公共底层**：新增 `UiStyle.kt` / `NasStyle.kt` / `NasStyleRegistry.kt` / `styles/ClassicStyle.kt`，登记 `CLASSIC`；**同提交内完成 `FlatTokenLiteralGateTest` / `scripts/audit_ui_token_drift.py` 对风格定义文件的豁免**（`ClassicStyle.shapes` 字面量随本提交落地，豁免不能晚于它）；此时尚无人消费 ⇒ 编译 green、全量单测通过、界面零变化。
2. **提交 2 · 主题门面**：改 `Theme.kt`（`NASMusicTVTheme` 提供 `LocalNasStyle` + `LocalNasPalette`）；`FlatTokens.kt` / `FocusableSurface.kt` 不动；验收 = `CLASSIC` 下 `ClassicStyle.shapes` 与 `FlatShape` 六档相等，UI 零视觉漂移。
3. **提交 3 · 持久化与设置入口**：改 `AppSettings` / `AppPreferences` / `PlayerPrefs` / `MainActivity` / `MainViewModel` / `SettingsBranch` / `SettingsScreen` / `GeneralSettingsSection` / 字符串资源（§6.2 清单其余 10 项 / 12 个文件；FlatToken 豁免 1 项 / 2 个文件已随提交 1 落地，P0 合计 11 项 / 13 个文件）；验收 = 设置页出现「界面风格」且切换不引起视觉变化，冷启动窗口底色与系统栏随 `effectiveDark`，备份导出导入不丢数据。
4. **提交 4 · 门禁固化**：新增 `UiStyleContractTest`（含负向自证）；验收 = 全量单测绿 + `lintDebug` 0 Error + 命令清单由所有者执行复核。

### 6.9 上机验收清单

- 冷启动无深色闪帧（浅色模式下窗口底色为该风格 light palette 的 `background`，`CLASSIC` 为 `#F3F5F9`）。
- 设置 → 通用 → 外观与动效卡出现「界面风格 = 经典青绿」，位于「主题模式」下方、「字号调整」上方（§3.7）；TV 用 D-Pad 可聚焦并切换，手机竖屏同；芯片选中态为「主色文字 + 2dp 下划线」。
- 切换风格前后，首页 / 曲库 / 设置 / 播放页截图逐像素一致（P0 零视觉漂移）。
- 主题三态（跟随系统 / 深色 / 浅色）仍独立生效，不受风格行影响。
- 频谱舞台、沉浸播放页、K 歌画布仍为深色，不受浅色或风格影响。
- 备份导出 → 卸载或清数据 → 导入后主题与风格均回落正确，老备份（无 `uiStyle` 字段）导入不报错。
- `testDebugUnitTest` 全量 0 失败（基线以所有者本地当次全量为准，计数漂移先确认是否本轮新增）、`lintDebug` 0 Error。

---

## 7. 后续阶段：五套风格与重排落地

### 7.1 五套风格映射表（CLASSIC + 5 套参考风格）

下表一一对应抖音视频的 **5 套组件库风格**，加上现有线上 `CLASSIC` 基线共六套；具体色值按 `ThemeContrastTest` 扩展后的对比度门禁实测反推（见 §7.6），不在评估阶段拍脑袋定值。

| 风格（界面名 / 内部名） | 色板方向 | 形状 | 描边 / 阴影 / 装饰 | 动效 | 适配难度与降级策略 |
|---|---|---|---|---|---|
| 经典青绿 / `CLASSIC` | **逐字节保持现有 Dark / Light** | `FlatShape` 现值 | 3dp 焦点环、无 halo | 90/150/220ms | 零变化（回归基线） |
| 秘境探险 / `ADVENTURE` | 深墨底 + 青蓝系与金色系强调（参考区间，P1 按对比度门禁定最终 hex） | 小圆角 + 切角徽章 | 细刻线分割、微辉光（仅焦点/主按钮） | 220ms 平滑 | 低；辉光限于局部，禁全屏渐变 |
| 海岛假日 / `ISLAND` | 奶油底 + 草绿/暖橙/天蓝，偏浅色 | 大圆角 `md/lg` | 2~3dp 柔和描边、轻投影、圆角气泡 | 150ms 轻弹（仅焦点，不改缩放契约） | 低；与现有扁平体系最贴合 |
| 像素回廊 / `PIXEL` | 高饱和撞色、深底为主 | **全直角 `0.dp`** | 硬偏移阴影（0 模糊）、像素阶梯描边 | 90ms 瞬时 | 中；无内置点阵字体 ⇒ P1 用字重/字距/全大写近似，P2 再评估 OFL 字体 |
| 漫画爆发 / `COMIC` | 高对比纸白/明黄 + 黑墨线 | 小圆角或不规则（P2） | 粗黑描边 + 青/品红错位阴影 | 150ms 硬切 | 中高；半调网点只做预烘焙静态纹理，避免 TV 摩尔纹与逐帧开销 |
| 星际航电 / `COSMIC` | 深空蓝黑 + 青蓝渐变强调 | 切角 HUD 形（8~12dp 或 `CutShape`） | 细亮边 + 角标刻线 | 220ms 平滑 | **最低**；与品牌色和频谱舞台天然一致 |

### 7.2 五套风格的显隐 / 位置策略示例（供评审）

| 风格 | `showCardOutline` | `showSectionDivider` | `showCornerBadge` | `showDecorativeRule` | `showSurfaceTexture` | `showElevationShadow` | `badgeAnchor` | `titleAlignment` |
|---|---|---|---|---|---|---|---|---|
| `CLASSIC` | true（1dp Hairline） | true（Tab 行底部 1dp） | true（`CoverCountBadge`） | false | false | false | `TOP_END` | `START` |
| `ADVENTURE`（秘境探险） | true（细刻线） | true | true | true（刻线） | false | false | `TOP_END` | `START` |
| `ISLAND`（海岛假日） | false | false | true | false | false | true（柔和投影） | `TOP_END` | `START` |
| `PIXEL`（像素回廊） | true（硬边） | true | true | false | false | true（硬偏移） | `TOP_START` | `START` |
| `COMIC`（漫画爆发） | true（粗墨线） | true | true | true | true（半调） | true（CMYK 错位） | `TOP_END` | `CENTER` |
| `COSMIC`（星际航电） | true（细亮边） | true | true | true（刻线） | false | false | `INLINE` | `START` |

> 级联约束：同一壳组件不得同时启用 `showSurfaceTexture` 与 `showElevationShadow` 的两次离屏绘制，须二选一或合并烘焙进同一张纹理；`showDecorativeRule` 与 `showSectionDivider` 的绘制都走合批 `Path` / `drawRect`，不逐项建对象。
>
> `CLASSIC` 的 `showCardOutline` / `showSectionDivider` / `showCornerBadge` 为 true：对应现有 1dp `Hairline` 卡片边框、Library/Mine Tab 行底部 hairline 与 `CoverCountBadge`（§5.5 完整数据）；`showDecorativeRule` / `showSurfaceTexture` / `showElevationShadow` 为 false（无风格化装饰）。其余五行为评审示例，可按需调整。

**显隐硬边界（三条不可破）**：

1. 显隐开关**只管装饰与非焦点元素**，⛔ 不得隐藏功能控件（播放/返回/设置/状态文字/焦点环）；`showFocusBar=false` 时 TV 焦点环仍由 `FocusIndicator` 照常绘制（3dp 底线）。
2. 隐藏元素不得改变业务页的可聚焦项数量与顺序，避免 D-Pad 导航跳变；装饰统一用 `drawBehind` 或壳组件内部 `if`，不占布局宽高。
3. `FocusableSurface` 的默认参数契约、`FlatFocus` 静态 3dp、`FocusIndicatorContractTest` 的 5 处源码文本断言（`:226,:241,:249,:251,:256`）全部保持不动。

### 7.3 P1 五套风格落地清单

| 项 | 内容 | 验收 |
|---|---|---|
| 1 | 补齐 5 套 `NasPalette`（dark + light） | `ThemeContrastTest` 扩展为遍历全部 `(style, mode)`，28 组门槛 0 违规；`Dark` / `Light` 冻结用例保持通过 |
| 2 | 把 `NasStyle` 补齐至 §3.3 完整字段（`borders` / `elevation` / `typography` / `density` / `layout` / `presence`），并把 `FlatShape` 切 composable getter（含 §6.6 的 6 处令牌属性改造；5 条 `= FlatShape.*` 文本断言原样通过、无需放宽） | 形状/焦点/动效门禁：焦点环 ≥3dp、TV 焦点视觉仍受 `isTVDevice()` 约束、`focusRing` 仍单层 `.border(`（`FocusIndicatorContractTest:229-234`） |
| 3 | 壳组件装饰差异化（约 10 文件：`FocusableSurface`（默认参数不动，内部按 `LocalNasStyle` 分支）/ `SettingsGroupCard` / `SectionTitle` / 顶栏 / 底栏 / `UnifiedSongRow` / `UnifiedPlaylistCard` 等） | D-Pad 焦点不被装饰遮挡；`ForceDarkPalette` 区不受影响（实现：`ForceDarkPalette` 内补提供基线 `LocalNasStyle = ClassicStyle`） |
| 4 | 字符串资源（中/英）、`CHANGELOG` 用户可感知条目、`technical-overview` 新小节 | 死链与文案自证；CHANGELOG 只写「做了什么」 |
| 5 | 设置页入口 P1（§3.7）：`SettingsChip` 增 `enabled` 参数；六枚风格芯片换 `SettingsChipRow(tv = 3, phonePortrait = 2, medium = 3)`（只显示风格名，不展示细节）；仅深色风格下主题模式行 SYSTEM / LIGHT 两枚置灰 | TV/横屏 3+3、竖屏 2×3 不溢出；置灰与切回恢复正确；`SettingsGroupCoverageTest` / `ChipContentWidthScanTest` 绿 |

### 7.4 P2 深度定制（可选，另立方案）

内置 OFL 授权字体、漫画手绘边缘与半调纹理烘焙、风格专属空状态/封面框、进入/退出风格过渡动画（⚠️ 项目 `AppRoot.kt:346` 明确禁止屏幕切换 `AnimatedContent` 过渡，风格切换若加过渡必须限定在主题层且验证不触发 handler 置空 / 重复拉数据 / 滚动位丢失）。

### 7.5 整体重排落地（L1 / L2 / L3）与门禁

**提交顺序**：

1. **L1 框架层**：`AppShellScaffold` + `LocalSlotRenderers` + `ClassicLayout.chrome`；验收 = 三形态下画面与现状逐像素一致、导航与播放不回归。
2. **L2 核心 5 页 Slot 化**：逐页抽离 Slot（Home → Library → Settings → Mine → NowPlaying），每页独立一次提交、独立验收；验收 = 该页在 `CLASSIC` 下逐像素一致。
3. **L3 重排能力启用**：设置页风格切换接入 `LocalAppLayout`，新增第二个风格文件验证重排生效；验收 = 视觉顺序与 D-Pad 焦点顺序一致、切风格不丢播放与滚动状态。

**门禁 `AppLayoutSpecContractTest`（新增）**：

- 每个 `UiStyle` 的 `AppLayoutSpec.chrome` 必含 `TOP_BAR`、`CONTENT`、`BOTTOM_NAV` 且 `visible = true`；`VISUALIZER_OVERLAY` 恒 `order = 99`；每个 `ScreenLayoutSpec.slots` 必含该页主内容槽且不空；
- 每个 `ScreenLayoutSpec.slots` 中 `SlotId` 无重复、`order` 非负且无空洞、`variant` / `pane` 属于合法枚举；`LayoutMode.SPLIT` 的 `slots` 须至少含 `MAIN` / `SECONDARY` 两栏且每栏非空（否则双栏退化成单栏）；
- `CLASSIC` 已登记的 5 页若在某风格中缺失条目，回落 `ClassicLayout.screens[screen]`；未登记的其余 11 页允许 `screenLayoutOf(screen) == null`（走原 `when(currentScreen)` 分支，§5.4），不抛异常；
- `NavigationSpec.itemOrder` 必须包含且仅包含 Home / Library / Mine / Settings 四入口（顺序可换，不可缺）；
- `GridSpec.columnScale` 落在 `[0.75f, 1.25f]`；`adaptiveColumns` 的返回结果恒 ≥1；
- `ScreenLayoutSpec` 的 `layoutMode` / `coverAspect` / `cardDensity` 为合法枚举，`CLASSIC` 全为默认值；
- **负向自证**：删必需槽 / 重复 SlotId / 未知 SlotId / 负 order / 未知 `pane` / SPLIT 缺栏 / 删导航入口 / 越界 `columnScale` 的夹具必须判红（与正向喂同一校验谓词）。

**上机验收**：3 形态（TV / 手机横 / 手机竖）× 每个风格截图基线；D-Pad 从上到下按视觉顺序移动焦点；沉浸播放/K 歌/MV/频谱舞台不被重排影响。

### 7.6 构建 / 测试 / 真机验收边界

- **对比度门禁扩面**：`ThemeContrastTest` 的 `palettes` 由 `linkedMapOf("Dark", "Light")` 改为遍历 `UiStyle.entries × {dark, light}` 并直取 `definition(style).dark / .light`（⛔ 不走 `palette()`，避免 `supportsLight=false` 风格在 light 档回落 dark 色板重复测量，§4.4）；严守「失败时打印完整对比度表」，深色冻结用例不放宽。
- **风格令牌门禁（P1 扩展 `UiStyleContractTest` 或新增 `UiStyleTokenGateTest`）**：断言 `FlatFocus.ringWidth` / `barWidth` 恒 3dp、`StyleBorders` 不提供覆盖焦点环宽度的字段、`shapes` 六档齐全、`CLASSIC` 恒等于现有 `FlatTokens` 数值；带**负向自证**（喂同一谓词的反例必须判失败）。
- **备份兼容门禁**：`ThemeBackupCompatTest` 增「老备份无 `uiStyle` 字段 / 未知 `uiStyle` 名」两例，断言回落 `CLASSIC` 且导入不抛 NPE。
- **构建与测试**：按项目约定，**编译由所有者执行**，交付时给出确切命令与应看指标（本机 Gradle 子进程起不来 ⇒ 全部带 `--no-daemon` + Kotlin in-process；PowerShell 下**所有 `-P` 参数加引号**）：`gradlew.bat :app:assembleRelease --no-daemon "-Pkotlin.compiler.execution.strategy=in-process" "-Plofi.city=true"`、`gradlew.bat :app:testDebugUnitTest --no-daemon "-Pkotlin.compiler.execution.strategy=in-process"`、`gradlew.bat :app:lintDebug --no-daemon "-Pkotlin.compiler.execution.strategy=in-process"`；代理侧只做免 Gradle 字节级自查。
- **真机验收边界**：电视（adb 地址随 DHCP 变动，2026-12-13 实测 `192.168.0.114:5555`）由所有者本人查看截图/操作；代理不自主连接或运行。

---

## 8. 决策口径与阶段评审项（Q1–Q7）

> 已裁决项按 §0.5 / §3.1 / §1.1 / §6.5 的既定结论执行，不再反问；仅 Q4 / Q6 / Q7 三个后续阶段项留待对应阶段开工前评审。

| # | 决策点 | 状态 / 裁决 | 理由 |
|---|---|---|---|
| Q1 | 5 套全量 vs 1~2 套试点？ | **已裁决：P0 + P1 五套全量随 `v3.0.0` 交付**（§0.5）；实施可按先 `COSMIC` + `ISLAND` 验证机制、再补其余 3 套的顺序推进 | 所有者已在 §0.5 明确大版本交付范围；试点只是实施顺序，不缩减交付范围 |
| Q2 | 是否与 `ThemeMode` 正交？ | **已裁决：正交双轴**（§3.1 方案 A） | 不推翻已上线 `ThemeMode` 与备份链路，保住 `ThemeModeTest` / `ThemeBackupCompatTest` 与深色冻结 |
| Q3 | 是否去游戏 IP 化？ | **已裁决：去 IP 化命名**（§1.1；秘境探险 / 海岛假日等） | Zelda / 动森为商标与粉丝作品，不复制资产、不在产品内展示商标以规避分发风险 |
| Q4 | 是否允许新增内置字体（P2）？ | **阶段评审（P2 开工前）**：当前口径 P1 不做、P2 单独评审 | 像素 / 衬线风离开字体还原度有限；需 OFL 授权核验与包体积评估 |
| Q5 | 现有深色调色板冻结是否适用于 `CLASSIC`？ | **已裁决：保持冻结**（§6.5） | `ThemeContrastTest` 逐字节锁定 `NasPalettes.Dark`；其余风格另起 palette，不改冻结基线 |
| Q6 | 是否接受 L2 的 5 页 Slot 化改造？ | **阶段评审（L2 开工前）**：当前口径 L1 验收后按页推进 L2 | 涉及 `AppRoot` + 5 主页面抽壳，diff 较大但不重写业务逻辑；逐页独立验收控风险 |
| Q7 | 是否允许框架槽位置变化（如 `MINI_PLAYER` 移到顶栏下方、`TOP_BAR` 改到底部）？ | **当前口径：仅内容区块与装饰槽重排**（`allowChromeReorder = false`）；`ChromeDock` / `SurfaceSpec` 留 L3 单独评审 | 框架槽位置变化牵动 TV 肌肉记忆与沉浸 / 系统栏条件，先用静态挡板守住，L3 按真机验收再放开 |

---

## 9. 第一步开发任务清单（可勾选 · 进度追踪）

> **打勾规程**：打勾前**必须复跑该行「验收」判据**，不凭记忆打勾；完成一个阶段回看任务描述，若参数 / 方案有偏差，把偏差补写进 §6 对应小节；任务放弃不删行，改为 `- [x] ~~原任务~~ → 实际做法（原因）`。
> **粒度约定**：一项 = 一个可独立验证的交付单元；缩进要点（`  - `，不带 `[ ]`）是必须一并落实的细节，不单独计数。

### 9.1 进度总览

| 阶段 | 对应提交 | 任务数 | 状态 |
|---|---|---|---|
| T1 公共底层与第一套风格（P0） | 提交 1–4 | 7 | ⬜ 未开始 |

> ⛔ 改任务清单后必须同步改这张表；两处不一致时以 checkbox 实测为准。

### 9.2 任务清单

- [ ] **T1.1** 公共底层与 `CLASSIC` 登记（`UiStyle.kt` / `NasStyle.kt` / `NasStyleRegistry.kt` / `styles/ClassicStyle.kt`）
  - `UiStyle` 首常量 `CLASSIC`；`NasStyleRegistry.effectiveDarkTheme` 在 `resolveDarkTheme` 之上叠加 `supportsLight`，作为系统栏 / 冷启动 / 主题包裹的有效明暗唯一真源
  - 同提交豁免 `FlatTokenLiteralGateTest` / `scripts/audit_ui_token_drift.py` 对 `ui/theme/NasStyle.kt`（及后续 `ui/theme/styles/`）的 `rounded` 扫描（§6.8 提交 1）
  - **验收**：编译通过；`NasStyleRegistry.palette(CLASSIC, true/false)` 的 21 色等于现有 `NasPalettes.Dark/Light`；`FlatTokenLiteralGateTest` 与 audit 脚本 0 漂移（豁免生效）
- [ ] **T1.2** 主题门面与风格基线登记（`Theme.kt`；`FlatTokens.kt` / `FocusableSurface.kt` 不动）
  - `NASMusicTVTheme` 同时提供 `LocalNasPalette` + `LocalNasStyle`；`ClassicStyle.shapes` 六档与 `FlatShape` 逐字节相等；⛔ `FlatShape` / `FlatMotion` / `FlatFocus` 在 P0 全部不动
  - **验收**：`FocusIndicatorContractTest`（5 处文本断言）、`SettingsGroupCardContractTest`、`LibraryBrowseCardStyleGateTest` 与 `ThemeContrastTest` 全绿；CLASSIC 下六档圆角数值不变
- [ ] **T1.3** 持久化与备份兼容（`AppSettings.kt` / `AppPreferences.kt` / `PlayerPrefs.kt`）
  - `val uiStyle: UiStyle? = null`；`keyUiStyle = "settings_ui_style"`；`KEY_UI_STYLE_MIRROR` + `cachedUiStyle` + 镜像收集块；`setUiStyle` / `PlayerPrefs.setUiStyle`；冷启动 `getUiStyleSync()`；备份导出/导入同步；老备份缺字段回落 `CLASSIC`
  - **验收**：`ThemeBackupCompatTest` 既有 10 例全绿；新增「无 `uiStyle` 备份导入不抛 NPE」「未知 `uiStyle` 枚举名回落 `CLASSIC`」两例通过
- [ ] **T1.4** Activity 双轴解析与系统栏（`MainActivity.kt`）
  - 冷启动 `:242-248`、运行期 `:292-296`、系统栏 `:324-332`、包裹 `:358` 四处同源使用 `effectiveDarkTheme`；`uiStyle` 并入系统栏 `LaunchedEffect` key；`:246-247` / `:331-332` 传 `effectiveDark`
  - **验收**：`SystemBarColorTest` 全绿；浅色冷启动无深色闪帧；系统栏图标与底色同步
- [ ] **T1.5** 设置页「界面风格」入口（`GeneralSettingsSection.kt` / `SettingsScreen.kt` / `SettingsBranch.kt` / `MainViewModel.kt` + 中英字符串资源）
  - 按 **§3.7** 设计：位于 设置 → 通用 → 「外观与动效」卡内、「主题模式」下方、「字号调整」上方；动作链路 6 跳打通：芯片 → `GeneralSettingsActions.onChangeUiStyle` → `SettingsScreen` 透传 → `SettingsBranch` → `MainViewModel.updateUiStyle` → `PlayerPrefs.setUiStyle` → `AppPreferences.setUiStyle`；P0 仅 `CLASSIC` 一枚 `SettingsChip`（Row + weight(1f)），落在外观与动效卡 `:98` 与 `:101` 之间；设置页只显示风格名、不展示任何风格细节（色板/形状/描边/动效/预览/说明均封装在 `ui/theme/styles/<Name>Style.kt`）；中英文案只描述「做了什么」（`settings_ui_style` / `settings_ui_style_classic`）
  - **验收**：入口位置/顺序符合 §3.7；设置页只显示风格名；TV D-Pad / 手机竖屏均可聚焦切换；切换前后界面逐像素一致；点击后 `settings_ui_style` 写入 DataStore；`SettingsGroupCoverageTest` / `ChipContentWidthScanTest` 绿
- [ ] **T1.6** 门禁与负向自证（`UiStyleContractTest.kt`）
  - 正向 8 组 + 负向 3 组喂同一谓词；`assertTrue` / `assertEquals` 护栏
  - **验收**：正向全过、负向全部判失败，失败输出含实测值
- [ ] **T1.DONE** 阶段完成验收（阶段总门禁）
  - **验收**：`testDebugUnitTest` 0 失败、`lintDebug` 0 Error、§6.9 上机验收项 7/7 勾齐；按 §8 既定裁决进入 P1（实施顺序建议先 `COSMIC` + `ISLAND` 两套验证机制，再补齐其余 3 套）

### 9.3 后续阶段任务（P1 / P2 / L1–L3，开工时按同样格式补全）

- P1 五套风格：按 §7.3 拆为「每套风格 1 个任务 + 壳组件装饰 1 个任务 + 字符串/文档 1 个任务」；
- L1 框架层：`UiStyleDefinition` 增 `layout: AppLayoutSpec? = null`（或非空 `ClassicLayout`）并由 `NASMusicTVTheme` 提供 `LocalAppLayout`；`AppShellScaffold` + `LocalSlotRenderers` + `ClassicLayout.chrome`（§7.5）；
- L2 核心 5 页 Slot 化：每页 1 个任务（Home → Library → Settings → Mine → NowPlaying）；
- L3 重排启用 + `AppLayoutSpecContractTest`。

---

## 附录 A. 文档版本与变更记录

> 文档版本独立编号，与 `CHANGELOG.md` 的 APK 版本无关；每条只记录「做了什么」。后续每轮实质修订须在此追加一行并同步头部版本号。

| 文档版本 | 日期 | 对应代码基线 | 变更内容 |
|---|---|---|---|
| v1.0 | 2026-12-27 | `main` / `v2.40.8` | 初版：可行性评估、5 个组件库核查、第一步实施手册、Theme 10 维度、一风格一文件与枚举加载、位置/显隐与整体重排方案、5 风格收敛、公共尺度归属、总体重排 8 维度；删除非 5 风格的 Style Atlas 内容（累计 1307 行） |
| v1.1 | 2026-12-28 | `main` / `v2.40.8` | 结构重组：由多轮追加的 17 章压平为 §0–§9 线性结构（1307 → 1134 行）；合并重复章节、理顺「决策 → 设计 → 实施 → 追踪」顺序、修正交叉引用与视频链接笔误 |
| v1.2 | 2026-12-28 | `main` / `v2.40.8` | 全量源码取证审阅并直接订正 75 处（1134 → 1147 行）：重做 P0 形状令牌方案、修正引用面/可视化范围/门禁实证与多处口径自洽 |
| v1.3 | 2026-12-28 | `main` / `v2.40.8` | 完整审阅并补齐可开工缺口（1179 → 1264 行）：设置页动作链路补齐 3 个透传文件（修改文件 7 → 10）、重写冷启动镜像机制、给出设置芯片可直接粘代码、修正 Slot 化 `CONTENT` 矛盾与负向自证夹具、补充 `BackupGson` / 系统栏 / 构建命令等落地细节 |
| v1.4 | 2026-12-28 | `main` / `v2.40.8` | 完整审阅并直接订正（1264 → 1276 行）：修正 `ThemeContrastTest` 28 组、`adaptiveColumns` 8 处调用、`Color.X` 121 处等计数；更正 `GeneralSettingsSection` 插入点 `:98`、`pagePadding` 口径 §3.2、`AppRoot` 过渡规则编号 v2.36.0 D10；补齐 T1.6 正向 8 组 / `density` / 文件计数 10 项 11 文件 / §5.5 示例注释 / 基线与环境口径；详见 A.5 |
| v1.5 | 2026-12-28 | `main` / `v2.40.8` | §5.5 改为 **CLASSIC 完整风格数据**（`NasStyle` 全 9 维 + `AppLayoutSpec` 全 5 页，SlotId 与现有页面区块一一对应）；新增 **§3.7 设置页入口设计**（位置/顺序、P0/P1 控件、与主题模式联动、字符串与验收）；同步修正 §3.1 / §3.3 / §5.3 / §5.4 / §5.6 / §6.3 / §6.5 / §6.7 / §6.9 / §7.2 / §7.3 / §9.2；`ClassicStyle.shapes` 与 `FlatShape` 等价（同一组字面量 + 门禁豁免）；详见 A.6 |
| v1.6 | 2026-12-28 | `main` / `v2.40.8` | 新增 **§0.5 版本规划**（所有者裁决：本特性为大改动，交付升级大版本号 `v2.40.x` → `v3.0.0`；P0+P1 合入即 3.0.0，P2 / L1–L3 在 v3.x 滚动）；§0.2 补版本落点引用；头部基线声明订正（工作树存在未提交的 `app/build.gradle.kts` lint 配置改动）；顺带修正 v1.5 记录的 `ClassicStyle.shapes` 口径矛盾；详见 A.7 |
| v1.7 | 2026-12-28 | `main` / `v2.40.8` | 第二轮审阅遗留项全部订正：`AppShellScaffold` 补 `weight` 消费、P1 `ForceDarkPalette` 补基线 `LocalNasStyle`、`FocusRingStyle` 实现边界、`uiScale` 读取时机与门禁阶段、门禁正则口径统一（2 文件 5 条）、§2.1 计数口径说明、FlatToken 豁免移到提交 1、L1 补 `UiStyleDefinition.layout` 任务、`LocalAppLayout` 跨包依赖说明、`showFocusBar` 措辞、`UiStyleDefinition` 补 `@Immutable`、构建命令补 `--no-daemon`/in-process；详见 A.8 |
| v1.8 | 2026-12-28 | `main` / `v2.40.8` | 第三轮全量审阅并直接订正（源码逐条取证）：P1 设置页代码 `currentStyle` 定义顺序、置灰措辞与 `equalWidth`；`ClassicStyle` P0→P1 迁移位置；P0 枚举与 `registeredIds()` 门禁对齐；订正「2 文件 5 条断言需放宽」误判（getter 写法仍命中）；补 `SlotSpec.pane` 表达 SPLIT 分栏、说明 `CONTENT` 不经 `LocalSlotRenderers`；`screenLayoutOf` 与 L2 门禁对齐；对比度门禁绕开 `supportsLight` 盲区；§8 收敛已裁决项与阶段评审项；CHANGELOG / 许可证 / 提交计数 / 基线状态等口径订正；详见 A.9 |

### A.1 v1.2 订正明细（按类别）

- **编译 / 门禁级（3 处，重做 P0 方案）**
  - `FlatShape` 294 处 `FlatShape.*` 读取中有 6 处非组合上下文（`BrowseTokens.kt:23-25`、`SettingsTokens.kt:21-23` 的 `internal object` 属性初始化），另有 3 处测试对 `FlatShape.` / `FlatMotion.QUICK` 字面量的文本断言 ⇒ P0 `FlatShape` / `FlatMotion` / `FlatFocus` 全部不动，仅登记 `LocalNasStyle` + `ClassicStyle` 基线；P1 才切 composable getter 并同步改 6 个令牌属性与 3 处门禁正则；§6.2 修改文件数 9 → 7，T1.2 同步。
  - `FocusableSurface.kt:116` 的 `shape: Shape = FlatShape.sm` 被 `FocusIndicatorContractTest.kt:249` 文本断言锁定 ⇒ P0/P1 均不改该文件，P1 `FlatShape.sm` 改 getter 后 `@Composable` 默认参数自动跟随。
  - `NasStyleRegistry.palette()` 内部先过 `effectiveDarkTheme()`，消除深色专属风格传 `darkTheme=false` 时取错色板的隐患。
- **事实订正**：`NasMusicColors` 1273 处 / 94 文件（原误写 1179 / 149）、23 个 getter；`Color(0x…)` 107 / `Color.X` 119；`VisualizerTheme` 34 项；`AppRoot.kt:348` 裸 Column、`AppRoot.kt:414-539` 16 分支、`Screen.kt` 16 枚举、其余 11 页（含 Queue）；`ThemeContrastTest` 冻结 19 项、`SystemBarColorTest` 4 例 / 5 处断言、焦点文本断言 5 处。
- **自洽订正**：`NasStyle` 承载 8 个维度；`cardPaddingScale` 归 `StyleDensity` 去重；`StyleLayout` 补 `scrollOrientation` / `EmptyStateSpec`；`allowChromeReorder` 默认 `false` 待 Q7；`CONTENT` 属 `chrome` 而非 `ScreenLayoutSpec.slots`；§7.2 补 `ADVENTURE` 行；Q1/Q2 色板算数改为「6 风格 × 2 明暗 = 12 组」；§7.6 令牌门禁改为验 `FlatFocus` 恒 3dp；§3.1 行布局与 §7.2 表头分隔符修正。

### A.2 v1.1 重组明细

- 章节由 17 章压平为 §0–§9：§6 第一步实施手册紧接设计章节，§8 待裁决 Q1–Q7（原 Q8 并入 Q7），§9 任务清单统一收尾；原末尾 6 章各自重复的「不放 Theme」「门禁」「待裁决」合入对应唯一章节。
- 修正参考视频链接笔误、合规引用改为 §1.1、Q8 改为 Q7；纯 LF、代码围栏成对、表格列数一致、`§` 引用 0 失效、7 个任务 checkbox 与总览一致。

### A.3 v1.0 初版形成过程

- 按所有者逐轮追问依次补齐：可行性判定 → 第一步公共底层与深浅正交设计 → Theme 10 维度 → 一风格一文件与编译期静态注册 → 位置/显隐维度 → Slot 化整体重排 → 5 风格收敛（去 Style Atlas 内容）→ 公共尺度归属 → 总体重排 8 维度。

### A.4 v1.3 审阅订正明细（可开工缺口）

- **设置页动作链路（原缺 3 个文件，照文档做会编译失败或点击无效）**：`GeneralSettingsSection` 只是展示层；补齐 `GeneralSettingsActions.onChangeUiStyle` → `SettingsScreen.kt`（`SettingsScreenParams` `:135` / `SettingsGeneralSection` `:563`、`:1155` / `GeneralSettingsActions` `:1172`）→ `SettingsBranch.kt:448` → `MainViewModel.kt:5866` `updateUiStyle` → `PlayerPrefs.kt:49` 转发 → `AppPreferences.kt:1113` `setUiStyle`。§6.2 修改文件 7 → 10，§6.1 / §6.8 / §9.2 T1.5 同步。
- **冷启动镜像机制重写**：原写「写入 `setUiStyle` 时同步维护 `cachedUiStyle`」不准确；实际是 `AppPreferences.kt:379-389` `startProviderMirrors` 的 `dataStore.data` 收集块 + `displayMirrorPrefs` 持久镜像（`KEY_UI_STYLE_MIRROR` `:147-148`、`cachedUiStyle` 初值 `:257-258`、`getUiStyleSync` `:1119`）。
- **设置芯片可粘代码**：项目已有 `SettingsChip`（`SettingsComponents.kt:649`）与 `SettingsChipRow`（`:697`，按形态分行且明令禁止 `horizontalScroll`/`FlowRow`）；§3.1 删除 `horizontalScroll` 建议，§6.4 给出插在 `GeneralSettingsSection.kt:98` 与 `:101` 之间的 P0 代码与 P1 换用 `SettingsChipRow` 的方式（v1.4 将插入点行号 `:99` 订正为 `:98`）。
- **Slot 化自洽**：§5.4「其余 11 页 = `CONTENT` 整页单 Slot」与 §5.6「`CONTENT` 属 `chrome` 非页面 Slot」矛盾 ⇒ 改为「不登记 `ScreenLayoutSpec`，直接走现有 `when(currentScreen)` 分支」；`LayoutSpec.kt` 补 `AppLayoutSpec.screenLayoutOf(screen): ScreenLayoutSpec?`；§5.5 注释同步。
- **运行时条件与 `AppShellScaffold`**：`chrome` 表只管顺序/显隐，`TOP_BAR` 沉浸条件、竖屏三槽 `isPhonePortrait` 条件、`MINI_PLAYER`/`PORTRAIT_PLAYER_BAR` 互斥、`VISUALIZER_OVERLAY` 条件留在 Slot 渲染器内（§5.3 注、§5.6 第 4/5 条）；`AppShellScaffold` 补 import 与 `remember(chrome)` 排序；§5.1 竖屏三槽行号 `:545-580` → `:546-582`；`ChromeDock` 与 `NavigationForm` 分工补注；`SlotSpec.paddingScale` 与 `StyleDensity.cardPaddingScale` 相乘关系补注。
- **门禁可落地**：`NasStyleRegistry` 增 `internal fun registeredIds()`（否则新增枚举忘登记会静默回落 `CLASSIC`）与 `internal fun resolveEffectiveDark(darkTheme, supportsLight)` 纯谓词；§6.7 正向 6 → 8 组（补 `registeredIds` 覆盖、未知枚举名 `"FUTURE_STYLE"` 回落 `CLASSIC`），负向夹具改为可编译写法（`ClassicStyle.copy(...)`、`firstIsClassic(emptyList())`、`resolveEffectiveDark(false, false)`）。
- **其余订正**：§3.1 枚举注释风格名与 §7.1 统一（秘境探险/海岛假日/像素回廊/漫画爆发/星际航电）；§3.3 `StyleBorders.emphasisWidth` 注释澄清不控焦点环、`StyleElevation.blur` 注明仅 P2；§4.2 示例补 `density`；§4.4 设置页映射写法对齐 `ThemeMode` 现状；§6.3 `Theme.kt` 门面改 diff 级 4 处（保留 highContrast 块）；§6.4 `Theme.kt:149-158` 系统栏单参调用写明、`BackupGson.kt` 无需改（§6.2 注 + §6.6 新增两行）、`AppSettings` 无位置参数构造、`PlayerPrefs` 转发、`MainViewModel`/`SettingsBranch`/`SettingsScreen` 精确行号、`MainActivity` 四处逐行；§6.5 `keyUiStyle` 与备份 JSON 枚举名区分；§6.9「外观与动效卡」；§7.1 `ADVENTURE` 色值改参考区间；§7.6 构建命令补 Windows cmd 写法。

### A.5 v1.4 审阅订正明细

- **门禁计数**：`ThemeContrastTest` 实际 28 组 `PairSpec`（正文 4.5:1 ×22 / 非文本 3.0:1 ×2 / 描边 2.0·1.8·1.6 ×4，`ThemeContrastTest.kt:34-71`），§2.1 F8 / §4.4 / §6.7 / §7.3 的「29 组」统一改 28 组；冻结表 19 项口径不变。
- **调用点计数**：`adaptiveColumns(...)` 实际调用 8 处 / 7 文件（Shimmer、AlbumGrid、ArtistList、GenreYearLists ×2、RadioTab、PhotoWallSettingsSection、SettingsComponents）；§5.3 ② 「10 处调用」改 8 处、「不改 10 处页面」改「不改 8 处调用点」（原 10 处把定义 `CommonComponents.kt:167` 与 `BrowseComponents.kt:74` 的注释也算进去了）。
- **颜色计数**：`ui/` 下剥注释后 `Color.X` 命名常量 121 处（原 119；`Color.Black` 49 / `White` 35 / `Transparent` 29 / `TRANSPARENT` 4 / `WHITE` 2 / `BLACK` 1 / `Red` 1）；§4.6「22 个 `Color`」改「21 个 `Color`」（`NasPalette` = 21 色 + `isLight`）。
- **行号与文档引用**：`GeneralSettingsSection.kt` 主题芯片 `Row` 的 `}` 在 `:98`（`:99`–`:100` 是两行注释、`:101` 才是字号 `SettingsHint`），§6.2 / §6.4 表与代码注释 / §9.2 T1.5 / A.4 统一为 `:98`；§3.5 的 `pagePadding` 口径引用改 `docs/conventions-adaptive-ui.md` §3.2（§3.1 是单位口径）。
- **规则编号**：`AppRoot.kt:348` 裸 Column「不加任何过渡」是 v2.36.0 D10（`AppRoot.kt:346`），v1.4 B1 是「只有 PhonePortrait 用新栏」（`:350`）⇒ §5.1 / §5.3 代码注释 / §5.6 更正为 v2.36.0 D10。
- **口径自洽**：T1.6「正向 6 组」改「正向 8 组」（对齐 §6.7 的 ①–⑧）；§3.2 `NasStyle` 补「外加 §3.5.1 的 `StyleDensity`」（数据类实为 9 个字段）；§7.3 第 2 项补 `density`；§6.2「修改 10 个文件」澄清为「10 项清单（共 11 个文件，中英文 `strings.xml` 各算 1 个文件）」，§6.8 同步；§5.5 示例补「Library / Settings / Mine 同法登记」注释，与「L2 完成后的目标形态」自洽；头部基线改为「工作树中无未提交源码改动（歌词对比度改动已随 `v2.40.8` 提交 `ee44a09`）」；§7.6 电视 adb 地址随 DHCP 变动，改记 2026-12-13 实测 `192.168.0.114:5555`。
- **复核**：改后重跑 `§` 交叉引用（0 失效）、表格列数一致、代码围栏成对（23 对）、任务计数 7/7；源码复核项：28 组 `PairSpec`、8 处 `adaptiveColumns(` 调用、121 处 `Color.X`、`GeneralSettingsSection.kt:98` 的 `}`、`AppRoot.kt:346` D10 / `:350` B1。

### A.6 v1.5 完整数据与设置入口补全

- **§5.5 改为 CLASSIC 完整风格数据**：① `ClassicStyle` 补齐 §3.3 全 9 维（shapes / borders / elevation / typography / motion / decoration / density / layout / presence），值逐项对应当前实现：`shapes` 与 `FlatShape` 等价（同一组字面量，P0 需豁免两处令牌扫描门禁）、`borders.cardWidth = 1.dp`（现有 1dp Hairline 卡片边框）、`presence.showCardOutline/showSectionDivider/showCornerBadge/showFocusBar = true`、`dialogChrome = PLAIN`；② `ClassicLayout` 补齐 5 页全部区块（Home 8 槽、Library 4 槽、Settings 3 槽、Mine 3 槽、NowPlaying 5 槽）+ `navigation` / `grid` / `surfaces` / `chromeDock` / `allowChromeReorder`；③ 给出 `ClassicStyleDefinition` 唯一导出与「如何直接还原当前界面」的映射说明。
- **SlotId 与现有页面区块对齐**：`HOME_*` 8 槽（STATUS / HERO / RECENT / RECENT_ALBUMS / FAVORITES / SHUFFLE / SMART_RADIO / STATS）、`LIB_*` 4 槽（TABS / FILTER / TOOLBAR / CONTENT）、`MINE_*` 3 槽（HEADER / TABS / CONTENT）、`NP_*` 5 槽（COVER / CONTROLS / MODES / LYRICS / PROGRESS）；§5.4 表、§5.6 主内容槽门禁清单（`MINE_CONTENT`）同步。`SlotSpec.weight` 默认值改 `0f`（按内容高度），弹性槽显式 `weight = 1f`。
- **新增 §3.7 设置页入口设计**：明确唯一入口 = 设置 → 通用 → 「外观与动效」卡内，顺序为「主题模式 → 界面风格 → 字号调整」；设置页**只显示风格名、不展示任何风格细节**（色板 / 形状 / 描边 / 动效 / 预览图 / 说明文字均封装在 `ui/theme/styles/<Name>Style.kt`）；给出 P1 六项 `SettingsChipRow(tv = 3, phonePortrait = 2, medium = 3)` 代码、标签映射、中英字符串表、仅深色风格下主题模式行置灰（`SettingsChip` 需增 `enabled` 参数，不额外显示提示文字）、焦点顺序与验收；§3.1 / §6.4 注 / §6.9 / §7.3（新增第 5 项）/ §9.2 T1.5 同步。
- **一致性修正**：§3.3 `cardWidth` 注释「经典 0dp」改「经典 1dp Hairline」并补 `FocusRingStyle` / `SurfaceTexture` 枚举定义；§6.3 `ClassicStyle.shapes` 保持与 `FlatShape` 相同的字面量，并把 `FlatTokenLiteralGateTest` / `scripts/audit_ui_token_drift.py` 豁免风格定义文件列入 P0 清单（§6.2 10 项 → 11 项 / 11 → 13 个文件）；§6.5 补 `ClassicStyle` 的 borders / elevation / typography / density / layout / presence 基线行；§6.7 ④ 断言口径同步；§7.2 `CLASSIC` 行改为 `true/true/true/false/false/false` 并加说明。

### A.7 v1.6 版本规划补记

- **新增 §0.5 版本规划**：所有者裁决（2026-12-28）——本特性（界面风格 / 换肤 + 后续整体重排）为**大改动**，交付时升级大版本号：`v2.40.x` → **`v3.0.0`**；P0 + P1（五套风格）合入交付即 3.0.0，P2 与 L1–L3 在 `v3.x` 内滚动交付；`CHANGELOG` 遵守「只写做了什么」既有规则（不写版本号变更行）；文档版本与 APK 版本保持独立编号。
- §0.2 推荐路线补版本落点引用；头部基线声明订正：工作树存在未提交的 `app/build.gradle.kts` lint 配置改动（与本特性无关，去留待所有者裁决）。
- 顺带修正 v1.5 记录的口径矛盾：v1.5 变更行与 A.6 ① 的「`ClassicStyle.shapes` 改引用 `FlatShape.*`」统一为「与 `FlatShape` 等价的字面量 + 门禁豁免」（与 §5.5 / §6.3 最终方案一致）。

### A.8 v1.7 审阅订正（第二轮遗留项清零）

- **实施级**：① §5.3 `AppShellScaffold` 示例补 `SlotSpec.weight` 消费（CONTENT 弹性槽 `Box(weight)`，对齐 `AppRoot.kt:414`），并注明 `alignment` / `paddingScale` / `variant` 由槽渲染器内部消费；② §6.6 / §7.3 补 P1 `ForceDarkPalette` 须同时提供基线 `LocalNasStyle`（否则沉浸 / 频谱 / K 歌区域内壳组件仍读到当前风格令牌，违背 §0.3）；③ §3.3 ③ / §7.3 补 `FocusRingStyle` 实现边界（单次 `.border(width = 3dp)` 内换 `Shape` / 颜色；`FocusIndicatorContractTest:229-234` 单层断言 + 禁 `FocusEmphasis` 类标识符）；④ §3.5.1 订正 `uiScale` 读取时机（⛔ 不读 `LocalNasStyle`——Provider 晚于 `uiDensity` 计算；改读 `NasStyleRegistry.definition(uiStyle).style.density.uiScale`）并把该门禁标注为 P1。
- **口径统一**：⑤ 「3 处门禁正则」全量改为「2 个测试文件 5 条正则」（`SettingsGroupCardContractTest:32-36` ×2 + `LibraryBrowseCardStyleGateTest:118-120` ×3；FocusIndicator 5 处断言不动）—— §2.1 F4 / §6.1 / §6.3 / §6.6 / §7.3；⑥ §2.1 表后新增计数口径说明（raw grep vs 剥注释：`NasMusicColors.` 1127/94、`FlatSpace.` 915/84、`FlatMotion.` 114/50、`FlatShape.` 281/70（标识符 353/72）、`FocusableSurface` 206/57、`Color.X` 119/19、`NasOverlayColors` 8/3；文件数一致、次数口径不同，实施以「调用点是否存在 / 收口点是否唯一」为准）。
- **流程 / 其余**：⑦ §6.8 / §9.2 T1.1 把 `FlatTokenLiteralGateTest` / audit 脚本豁免移到提交 1（与 `ClassicStyle.shapes` 字面量同提交）；⑧ §9.3 L1 补 `UiStyleDefinition.layout` 字段落地任务；⑨ §5.3 补 `LocalAppLayout` 默认值跨包依赖说明（可在 `NASMusicTVTheme` 注入消除）；⑩ §3.8 ② 补 `showFocusBar` 唯一受控焦点视觉说明（TV 焦点环恒不受 presence 影响）；⑪ §6.3 `UiStyleDefinition` 补 `@Immutable`；⑫ §7.6 构建命令补 `--no-daemon` + `"-Pkotlin.compiler.execution.strategy=in-process"` 并统一「PowerShell 所有 `-P` 加引号」口径。

### A.9 v1.8 全量审阅订正明细

- **可粘贴代码与门禁实证（编译 / 判红级）**：① §3.7 P1 主题模式代码中 `currentStyle` 先于风格芯片代码被引用却定义在后者 ⇒ 提到卡片顶部并删重复声明；置灰措辞由「三个芯片置灰」订正为「SYSTEM / LIGHT 两枚置灰、DARK 仍可选」，风格芯片行补 `equalWidth = true`；② §3.1 删除「枚举先写全 6 项而注册表只登记 CLASSIC」选项，与 §4.3 / §6.7 `registeredIds()` 门禁对齐；③ §6.3 / §6.6 / §6.7 / §7.3 / §2.1 F4 订正 v1.7 的错误结论——`SettingsGroupCardContractTest:32-36` 与 `LibraryBrowseCardStyleGateTest:118-120` 共 5 条断言的正则均匹配 `= FlatShape.xxx`，`FlatShape` 改 `@Composable get()` 后 `val cardShape @Composable @ReadOnlyComposable get() = FlatShape.md` **仍命中**，无需放宽任何门禁正则；④ §4.4 / §7.6 对比度门禁改直取 `definition(style).dark / .light`，避免 `supportsLight = false` 风格在 light 档经 `palette()` 回落 dark 色板造成重复测量盲区；⑤ §5.5 / §7.5 `screenLayoutOf` 口径统一为「CLASSIC 已登记 5 页缺失回落 CLASSIC 表，其余 11 页允许 null 走原 `when(currentScreen)` 分支」。
- **结构缺口**：⑥ `ScreenLayoutSpec` 原只有扁平 `order`，无法表达 `NowPlaying` 的 SPLIT「左栏 / 右栏 / 底部」分组 ⇒ `SlotSpec` 增设 `pane: SlotPane = SlotPane.MAIN`，§5.5 为 `NP_*` 显式赋值，§3.9 示例与 §7.5 门禁同步（SPLIT 须含 MAIN / SECONDARY 且每栏非空、负向自证补未知 `pane` 与缺栏）；⑦ §5.3 明确 `CONTENT` 是 `LocalSlotRenderers` 的唯一例外、由 `AppShellScaffold.content` 注入；⑧ §5.5 / §4.1 明确 `ClassicStyle` 由 P0 的 `ui/theme/NasStyle.kt`（3 字段）在 P1 迁至 `ui/theme/styles/ClassicStyle.kt`（9 字段），消除同名重复定义风险；⑨ §3.8「分两级」改为「按四级归类」。
- **口径与流程**：⑩ §0.2 / §8 Q1 与 §0.5 所有者裁决统一为「五套全量随 v3.0.0 交付、先两套验证机制是实施顺序」；§8 Q2 / Q3 / Q5 及 Q7 默认挡板标「已裁决」，Q4 / Q6 / Q7 收敛为阶段评审项，T1.DONE 同步；⑪ §0.5 `CHANGELOG` 口径改为「新开 `## [v3.0.0]` 版本段、段内只写完成结果」；⑫ §1.1 明确许可证仅作视觉思想参考、不构成实施门禁；⑬ §6.8 提交 3 计数订正为「其余 10 项 / 12 文件，P0 合计 11 项 / 13 文件」；⑭ §3.4「只需」改为「至少…做实，§7.3 同时补齐其余字段」；⑮ §3.3 ③ 补 `FocusEmphasis` 禁令所在行 `:842-844`；⑯ §4.2 / §7.1 色值反推引用改为 `ThemeContrastTest` 扩展门禁（§7.6）；⑰ §6.4 `MainActivity:358` 补 `effectiveDark` 与 `uiStyle` 双传幂等说明；⑱ §9.2 T1.1 区分 `resolveDarkTheme` 与 `effectiveDarkTheme`；⑲ 头部基线补当前 HEAD 与工作树实际未提交改动；⑳ 订正 §5.3 注中的双逗号笔误。
