# 歌词文字配色对比度自适应方案（评估与落地计划）

> **文档版本**：v1.7（2026-12-27）
> **状态**：✅ **已实施并定稿（2026-12-28，v2.40.8 / versionCode 248；`CHANGELOG.md` `[v2.40.8]`、`docs/technical-overview.md` §10.491）** —— 自动化门禁全绿、真机反馈「写真档逐字两色太接近」已按 §3.6 真机订正闭环（`LyricsColorResolver` 补暖橙候选 + 保底覆盖率内最大化两色互差），所有者 2026-12-28 明示定稿并归档；以下为方案 v1.7 原文与五轮审阅订正留痕
> **原状态**：方案已定（方案二），决策项已拍板，已按五轮审阅报告订正并补齐开发级规格（§3.6–3.8、§7–§8），可直接按 §4 实施
> **所有者拍板（2026-12-27）**：① 选方案二；② K 歌页允许换掉「白 + 黄」，**并去掉歌词后衬的半透明黑背景**（文字直接压在图片上）；③ 写真档暖橙 `PhotoAccent` 允许被替换；④ 不加设置项，**默认开启**；⑤ 沉浸封面/黑胶档按**全屏口径**统计；⑥ 写真档只看**歌词区**（横屏右侧 / 竖屏底部 40%），直接用生成该背景的**那 6 个取色**做选色（不必另扫像素）
> **审阅订正（v1.2，见 `docs/archive/lyrics-contrast-plan-review-2026-12-27.md`）**：判据由「逐样本最小值 ≥ 4.5」改为**覆盖率口径 ≥ 90%**；蒙层改为**按位置 alpha 剖面**；补齐已播放 / 接缝 / 竖屏写真 / 沉浸竖屏接点；注入点定为**扩 `LyricsThemeData`**（不再新建 CompositionLocal）；K 歌保留整屏渐变后的收益按复算写实
> **复审订正（v1.3，见 `docs/archive/lyrics-contrast-plan-review-2026-12-27-r2.md`）**：判据按字号分档（28/40/50sp 大字 3.0/3.5、22sp 常规字重按正文 **4.5**）；样本权重写死（像素 128 点 / 写真 6 色 × 16×8 = 768 点，仍按覆盖率 ≥ 90%）；写真当前行候选不再用 `photoSungColor`（归「已唱」角色），并加逐字模式 `current`/`sung` 可辨 **≥ 3:1**；删掉「裸 `contrast(current) ≥ contrast(normal)`」层级断言；写真剖面改用 `cleanWidthPx/cleanHeightPx` 实际锚点并补加载期/无图降级；`resolve` 返回 `LyricResolution`（含 coverage/needsShadow）；`PhotoLyricsWordGateTest` 改新契约；K 歌进度线已有轨道
> **v1.4 开发规格**：新增 §3.6 数据结构与 API 契约、§3.7 文件级接线/状态流、§3.8 线程/缓存/失败语义、§7 测试规格、§8 验收清单；修正「`current`/`sung` ≥3」只适用于**写真档**（沉浸/K 歌只要求互异，沿用现有色相区分）。
> **v1.5 复审订正（见 `docs/archive/lyrics-contrast-plan-review-2026-12-27-r3.md`）**：订正已播放行 0.45 alpha 与 K 歌渐变的复算数值；`resolve` 统一使用 `best` 并写死 `distinctSatisfied` 页面口径；局部 scrim 统一为 0.22 纯色（UI 与统计同值）；修正换歌时沉浸/K 歌状态重置（不再沿用上一首）与条件 `remember`；修正 `PhotoBackdropInfo` 清晰尺寸降级公式、`srcOver` 测试参数、K 歌去框门禁范围等。
> **v1.6 复审订正（见 `docs/archive/lyrics-contrast-plan-review-2026-12-27-r4.md`）**：修 `PhotoEdgeBackdrop` 返回类型联动（`BuiltEdgeBackdrop` + `field.bitmap.recycle()`）与 `STAGE_FALLBACK` 可见性；沉浸/K 歌解码禁 `recycle()` Coil 共享位图（只拷贝像素），Coil 统一 `.size(64, 64).scale(Scale.FIT)`（与 `.size(64)` 缓存 key 完全一致，等比解码后由 `mapThumb` 做 CenterCrop）；K 歌局部 scrim 上移页面歌词框（消除双重蒙层并覆盖进度线）、`band` 用 `boundsInRoot()` 作差；PHOTO 无达标配对时不回拉已达标的 `current`（新增 `sungFallback`），scrim 黑/白按试算得分择优；阴影改传 `style = TextStyle(shadow = …)`（避免 `LocalTextStyle.current.copy` 污染 `includeFontPadding`/行高）；订正 §3.3 漏乘 0.92 的亮度表与写真两行、运行颜色断言的测试统一加 `@RunWith(RobolectricTestRunner::class)`、既有门禁（`NowPlayingLandscapeGateTest` 未剥注释切片等）与接线细节。
> **v1.7 复审订正（见 `docs/archive/lyrics-contrast-plan-review-2026-12-27-r5.md`）**：修 §3.6 步骤 4-3 的同侧条件笔误（`!side(normal) == !side(current)` 在 Kotlin 里实际是「同侧」，与该步语义相反）；消除 §3.7 B1 残留的 `BuiltEdgeBackdrop` 可见性自相矛盾（与 §3.6 API 表统一为公开）；订正 §7.3 第 7 条 `PhotoAccent` 对 `#6B6B6B` 的对比度（2.26 → **1.62**）；订正写真两处 `PhotoPortraitStage(` 调用行号（`:859`/`:2311` → **`:841`/`:2293`**，原行号实为 overlay 内 `if (isRadio)`）、竖屏 `highlightMode` 行号（`:2331` → **`:2330`**）、`KaraokeProgressLine` 三个 `Box(` 行号（`:631/:638/:645` → **`:628/:635/:642`**）、`object CompactSizes {` 行号（`:769` → **`:771`**）；订正 `lyricsThemeData` 字号口径（纯函数用常量 `FontSize.DisplayLarge` = 41.sp，不按设备分档；TV 47.sp 属 `DisplayLargeTv`）；K 歌亮度表与 §6 区分「α=0.6 理论极值下界」与「128 点网格实测」；§7 前言补 Kotlin `Float`（32 位）复算口径提示。
> **目标**：解决歌词页「背景为图片或虚化色块时，歌词文字与背景撞色」的问题
> **范围**：沉浸式播放页（封面 / 黑胶 / 写真三档）、普通播放页、K 歌页、MV 歌词浮层
> **基准分支**：`main`（行号按 2026-12-27 `main` HEAD `61cd5ec` 核对；私有分支 `feat/e51-private` 上同名文件行号可能移动，实施时以符号名为准）

---

## 1. 问题与现状

### 1.1 现象

部分播放页把**图片或虚化色块**铺在歌词下方，而歌词颜色来自**固定主题 token**（不感知背景）——以下现象只出现在「背景是图片」的页面上（普通播放页是纯主题底，已由 `ThemeContrastTest` 门禁保证，不在此列）：

- 背景是浅色 / 暖色封面时：`TextPrimary`（近白 `#E8EDF5`）直接糊掉；
- 背景是深色封面时：`TextSecondary`（灰蓝 `#8899B0`）几乎不可见；
- 写真档的暖橙当前行 `PhotoAccent` `#E4684C` 撞到暖色写真时完全读不出来；
- 逐字模式的「已唱」纯黄 `#FFFF00` 撞到黄色/亮色背景时推进感消失；
- 逐行模式下**已播放行**用 `TextSecondary.copy(alpha = 0.45f)`（`LyricsView.kt:351`），与背景混合后对比度全局最高也只有约 2.25（中灰上接近 1.0、白底 1.54），远低于正文 4.5，基本等于消失。

### 1.2 现有实现（已核对源码，含竖屏分支）

| 页面 | 歌词渲染入口 | 文字颜色来源 | 背景层 |
|---|---|---|---|
| 普通播放页 | `LyricsView`（`ui/components/LyricsView.kt:74`） | `NasMusicColors.Primary` / `TextPrimary` / `TextSecondary`（`LyricsView.kt:349-353`） | 主题 `Background`（`NowPlayingScreen.kt:423-434`） |
| 沉浸-封面/黑胶（横屏） | 同上（`NowPlayingScreen.kt:757`） | 同上 | `ImmersiveCoverBackdrop`（`VinylCover.kt:223`）= 模糊封面 + `BACKDROP_SCRIM_ALPHA = 0.46f` 黑色蒙层（`VinylCover.kt:155`）+ 主色兜底（`:231`） |
| 沉浸-封面/黑胶（竖屏） | 同上（`NowPlayingScreen.kt:2445`，位于 `PortraitImmersiveLyrics` 内，`fadeMaskColor = Color.Transparent`） | 同上 | 同上 |
| 沉浸-写真（横屏） | 同上（`NowPlayingScreen.kt:877`） | `PhotoLyricsTheme` 覆盖：`PhotoAccent` 当前行 + 纯白普通行 + 70% 白次要行 + 文字阴影（`Theme.kt:719-745`，`PhotoPortraitStage.kt:214-233`） | `PhotoPortraitStage` 合成图：左清晰写真 + 右深糊泛化（`PhotoPortraitStage.kt:124-139`） |
| 沉浸-写真（竖屏） | 同上（`NowPlayingScreen.kt:2327`，歌词在下半屏 `fillMaxHeight(0.4f)`） | 同上 | 同上（纵向暗化与底部 scrim，见 3.2） |
| 沉浸-封面/黑胶（API 22 电视） | 同上 | 同上 | `rememberBlurredCoverBitmap`（`CoverBackdropBlurImage.kt:28`）软件盒式模糊 72px 小图（`DECODE_MAX_PX = 72`、`RADIUS_DIVISOR = 10`，见 `CoverBackdropBlur.kt:16/18`） |
| K 歌页 | `KaraokeLyricsView`（`ui/components/KaraokeLyricsView.kt:57`）→ `KaraokeLineText`（`:308`） | 未唱白 `Color.White`（`:313` 默认参数）；已唱 `NasMusicColors.KaraokeHighlight`（深色纯黄 `#FFFF00`，K 歌整页被 `ForceDarkPalette` 包住，见 `NowPlayingScreen.kt:307`） | 背景图轮播（10s 切图，`KaraokePlaybackScreen.kt:314-350`，`Modifier.blur`，API < 31 为 no-op）+ 暗色渐变蒙层 `0xCC0C1222 → 0x990C1222 → 0xCC0C1222`（`:352-364`）+ 歌词框 `0x66000000`（`:401-404`，**进度细线也在这个框里**，`:416-420`；`KaraokeProgressLine` `:618-650` **已有** 2dp `Hairline` 轨道 + 纯色 `Primary` 填充，不是渐变——`:399` 的注释是过时描述） |
| MV 歌词浮层 | `MvLyricsOverlay` → `KaraokeLyricsView`（`MvPlaybackScreen.kt:514-532`） | 同 K 歌页 | 视频画面 + `0x66000000` 框 |

### 1.3 已有的可复用基础

- **WCAG 对比度函数已存在**：`relativeLuminance` / `contrastRatio`（`ui/theme/Theme.kt:337-351`，`internal`），已有门禁 `ThemeContrastTest`（**28 条** `PairSpec`，`ThemeContrastTest.kt:36-69`；正文小字 4.5、非文本 1.8~3.0 分档）。
- **调色板提取已存在**：`androidx.palette:palette-ktx`（`VinylCover.kt:295` `maximumColorCount(12)`、`CoverPaletteProvider.kt:36` `maximumColorCount(16)`）；`CoverPaletteProvider` 已做封面色缓存。
- **封面小图解码 / 软件模糊已存在**：`rememberBlurredCoverBitmap`（`CoverBackdropBlurImage.kt:28`，`allowHardware(false)` + `size(72)` + 3 遍盒式模糊）。注意 `extractAccent`（`VinylCover.kt:287-301`）**只保留 Palette 的 swatch、丢掉位图**，要拿像素统计需一次解码同时产出 swatch + 样本（v1.4 由 `rememberImmersiveBackdropData` 取代 `rememberCoverAccent` / `extractAccent`）。
- **文字阴影已有先例**：写真档 `photoTextShadow`（`Theme.kt:751-760`，`TextStyle.shadow`，px 单位注意按 density 计算）；当前是 `private`，本方案要复用需改 `internal`（`PHOTO_LOW_QUALITY_SHADOW_BOOST` `:748` 仅在 `Theme.kt` 内使用，保持 `private`）。⚠️ 经反编译核对 tv-material `1.0.0-alpha10`：`androidx.tv.material3.MaterialTheme` **不提供** `LocalTextStyle`（只提供 `LocalColorScheme`/`LocalShapes`/`LocalTextSelectionColors`/`LocalTypography`），`LocalTextStyle.current` 是 `TypographyTokens.defaultTextStyle`（带 `PlatformTextStyle(includeFontPadding = false)`）；`Text` 内部用 `LocalTextStyle.current.merge(style)`，`style` 里的非空字段覆盖 `LocalTextStyle`、空字段保留 `LocalTextStyle`。因此**改阴影传 `style = TextStyle(shadow = …)`**（除 `shadow` 外全默认空，保持原字重/字色/`fontSize` 参数行为）；不要写 `LocalTextStyle.current.copy(shadow = …)`，以免把环境 `TextStyle` 字段带进原本不消费 `style` 的 `Text`。
- **歌词主题注入点已存在**：`LocalLyricsTheme`（`Theme.kt:696`）承载 `LyricsThemeData`（`Theme.kt:670-674`，目前只有 `currentLine` / `normalLine` / `dimLine` 三个 `TextStyle`，**没有 sung / played 角色**）；写真档 `PhotoLyricsTheme`（`PhotoPortraitStage.kt:214`）用 `CompositionLocalProvider` 覆盖子树。
- ⚠️ **`LyricsView` 的歌词色不读 `LocalLyricsTheme`**：当前行/普通行/次要行/已播放行直读 `NasMusicColors`（`LyricsView.kt:348-354`），逐字模式的高亮层用 `KaraokeLineText` 的默认 `KaraokeHighlight`（`:375-387` 未传 `highlightColor`）；只有**空歌词提示**（`:131`）与**拖拽指示时间**（`:427`）传了 `style = LocalLyricsTheme.current.normalLine`（颜色由 `color = NasMusicColors.TextSecondary/Primary`（`:132/:426`）显式覆盖）。写真档现在靠同时覆盖 `LocalNasPalette` 生效（`PhotoPortraitStage.kt:195-212` 注释写明这是 P0 兼容层，P1 应改为消费 `LocalLyricsTheme`）。
- **K 歌页的调色板恒为深色**：`NowPlayingScreen.kt:307` 用 `ForceDarkPalette(karaoke)` 包住整页 ⇒ `KaraokeHighlight` 恒为 `#FFFF00`、`KaraokeLineText` 未唱默认 `Color.White`（`:313`）；浅色调色板的 `#1E3A8A` 分支不会进入。

---

## 2. 两种方案评估

### 2.1 方案一：逐像素反色（功能性反色 / difference blend）

**做法**：对每个歌词字形所在的背景区域取色，用 `ColorDifference` / `BlendMode.Difference` 反相，或按像素计算 `textColor = 1 - bg`；背景切换时重算。

**优点**
- 理论上任意背景都有基础亮度差；
- 实现「看起来」简单（一行 blend mode）。

**缺点（关键，结论：不建议）**
1. **不是「对比度有保证」**：`1 - bg` 在背景为中间灰（`#808080` 相对亮度 0.216）时，反色后文字仍是中灰 ⇒ 对比度接近 1:1，比固定白字更糟（该灰对白 3.95、对黑 5.32，而反色 ≈ 1.0）。WCAG 要求的是**相对亮度差**（`(L1+0.05)/(L2+0.05)`），反色只在背景极亮或极暗时有效。
2. **同一行文字会被切成多种颜色**：背景是封面照片时，一行字横跨天空（反色=深蓝）、人脸（反色=青绿）、衣服（反色=杂色）⇒ 文字视觉碎裂，电视 3 米视距下比撞色更难读。
3. **`BlendMode.Difference` 在 Compose TV / 老设备上的坑**：
   - Compose `Text` 的 `blendMode` 需要 `graphicsLayer` / `drawWithContent` 包一层离屏合成，**逐字裁剪（`clipRect`）已有一层 `drawWithContent`**（`KaraokeLyricsView.kt:341-383`），再叠 blend mode 会多一次离屏；
   - API 22（创维 5.1.1 电视，本项目硬性基线）上 `BlendMode.Difference` 走 GPU 混合，与 `Modifier.blur`（< API 31 no-op）/ 软件模糊图片路径混用时表现不可控，**无法用单测验证**，只能真机回归；
   - 逐字模式「已唱」是**叠在未唱底色上的另一层 Text**（`KaraokeLyricsView.kt:325-345` 底字 + `:347-383` 高亮裁剪层）⇒ 两层同时反色会互相抵消/错位。
4. **性能**：背景是视频（MV）/轮播图（K 歌 10s 切图）时，逐帧取像素或每帧重算反色在 API 22 电视的 CPU 上划不来；且离屏读回像素在 Compose 里需要 `PixelCopy`（API 26+）或 `View.draw(Canvas)`，老设备成本高。
5. **状态触发复杂**：需要监听「背景切换」（切歌、K 歌轮播换图、写真轮播、视频帧变化）而非只是切歌。

**结论**：**不推荐**作为主方案。仅可作为极小的兜底选项（如纯黑底页不需要），不入主路径。

---

### 2.2 方案二：统计背景色值，选「不撞色」的文字颜色（✅ 已选定）

**做法**：对当前背景（或其采样版本）统计亮/暗分布，**从候选色中选**与背景有足够对比度的颜色（而不是数学反相）。背景切换时重算。

**优点**
1. **有可判定的量化门槛**：直接用项目已有的 `contrastRatio()`（`Theme.kt:345`）+ WCAG 门槛（歌词字号 22/28/40sp，K 歌 50sp、紧凑 34sp：28/40/50sp 属**大字** ≥ 3:1，**22sp 常规字重属正文** AA 4.5:1；门槛按字号分档，见 3.3-1；本仓 `ThemeContrastTest` 同一口径分档）；
2. **整行颜色统一**，不会一行多色碎裂；
3. **完全可单测**：纯函数 `resolveWithScrim(samples, palette, page, photoAccent) → LyricResolution`（内部 `resolve`）输入统计量、输出颜色/覆盖率/scrim，Robolectric 不用起图形设备；
4. **老设备友好**：统计只需要**小图**（已有 `size(64)`/`72` 的缩略解码路径）或 `Palette` 的现成结果，**在 IO 线程算一次**，不是每帧；切换背景才重算；
5. **与现有结构吻合**：项目已有 `LocalLyricsTheme` 注入模式，把选出的颜色做成 `LyricsThemeData`（扩字段）通过 `CompositionLocal` 下发即可。

**缺点 / 需处理的点**
1. **背景不是单色**：同一屏上亮区和暗区都有（封面照片、写真左清晰右糊）。⇒ 不能只取「平均色」，要按**文字实际覆盖区域**统计（亮度直方图 / 分位数）。
2. **背景渐变 + 蒙层**：实际显示的是 `背景 × alpha + 蒙层`，且**蒙层本身就是位置函数**（写真 dim 0→0.6、列 0→0.60 / 底 0→0.55（竖屏 0.72）、K 歌 0.8→0.6→0.8）。⇒ 统计必须按**位置剖面**合成有效底色，不能用一个代表 alpha。
3. **「统计」口径要防误判**：单一均值会被高对比细节带偏 ⇒ 用 16 bin 亮度直方图 + 加权分位（实现用 `p50` 作同侧界）；多端点同时存在是**常态**而非极端，判据要用**覆盖率**（见 3.3），否则常年无解、静默退化。
4. **要限制候选色**：候选集应是**设计色的变体**（设计主色 → 同族提亮/压暗 → 白/近黑），不能随便选纯绿纯紫。
5. **跨屏一致性 / 视觉层级**：切歌时颜色跳变会显得闪烁 ⇒ 200~300ms 过渡；各角色若各自取最优会出现「当前行比普通行更暗」⇒ 需要**同侧 + 互异 + 可辨约束**（见 3.3-3）；层级由字号（40/28/22sp）、门槛（3.5/3.0/4.5）与候选链优先级承担，不做裸对比度排序。
6. **全屏口径的代价**（拍板⑤）：沉浸档左侧清晰封面会抬高 `p90`，右半歌词区因此更可能落到兜底（阴影）。这是拍板已接受的取舍，实施时按 3.4 兜底即可。

**结论**：**选定方案二**（所有者在 2026-12-27 拍板），并且它天然兼容方案一里「背景切换后重算」的触发要求（只是算法从反相换成对比度择优）。

---

## 3. 设计（方案二，已按所有者拍板 + 两轮审阅订正定稿）

### 3.0 拍板结论到设计的映射

| 拍板项 | 落实到设计 |
|---|---|
| ① 选方案二 | 全部页面走「背景统计 → 对比度择优」，不使用反色 / `BlendMode.Difference` |
| ② K 歌允许换掉白+黄；去掉文字后衬的半透明黑背景 | `KaraokePlaybackScreen.kt:401-404` 的 `Color(0x66000000)` 歌词框背景 **删除**（保留 Box 布局），文字直接压在背景图上；**进度细线在该框内**（`:416-420`），它所在的 `KaraokeProgressLine`（`:618-650`）**已有** 2dp `NasMusicColors.Hairline` 轨道 + 纯色 `Primary` 填充（不是渐变）——删框后复核该轨道在压图上的可见性即可，**不新增第二条轨道**（见 3.5）。⚠️ 整屏暗色渐变（`:352-364`）保留（还垫着歌名/歌手/底部栏）并计入有效底色。**复算结论：α 0.6~0.8 的渐变把纯白背景图有效底压到 L≈0.053（α=0.8）～0.165（α=0.6 最亮，背景越暗 L 越低，黑图 α=0.6 时 L≈0.0034），`textPrimary` 最低 4.16、黄最低 4.55（均 ≥3.0）⇒ 本档消费角色（`normal`/`sung`）恒为 `palette.textPrimary`/黄，「换色」不会发生**，收益=去框 + 不塌；若希望看到可见换色，需另议降低歌词带渐变（见 §6 的实现取舍） |
| ③ 暖橙 `PhotoAccent` 可被替换 | 写真档当前行色 = `resolve(...).current`，候选第一位仍是 `PhotoAccent`；**换色时优先留在暖系**：`PhotoAccent` → **同族压暗** `mix(PhotoAccent, 黑, 0.35)` → **同族提亮** `mix(PhotoAccent, 白, 0.75)` → 白 → 近黑（⚠️ **不再用 `photoSungColor`（95% 提亮的近白）做当前行候选**——它归「已唱」角色；见 3.3-2）；层级由字号（40 vs 28/22）+ 门槛（3.5）+ 候选链优先级承担，不再声称「换色后与普通行亮度拉开」 |
| ④ 无设置项，默认开启 | 不新增 `LyricsPrefs` 键、不改 `LyricsKaraokeSettingsSection`；调试期只加一个 `BuildConfig`/常量开关用于 A/B，不暴露给用户 |
| ⑤ 沉浸封面/黑胶：全屏口径 | 统计范围 = 整屏（含 0.46 黑蒙层后的有效底色），不做歌词区裁剪；代价见 2.2-6 |
| ⑥ 写真：右侧歌词区（横屏）/ 下半屏（竖屏），直接用背景生成时的 6 个取色 | 不另扫像素：把 `PhotoEdgeBackdrop.kt:330-334` 的 **6 个代表色**从 `EdgeBackdrop` 透出（`EdgeBackdrop` 增 `fieldColors: List<ComposeColor>`；`buildColorField` 改返回 `ColorField(bitmap, palette)`，`buildEdgeBackdrop` 改返回 `BuiltEdgeBackdrop(bitmap, fieldColors)` 并把内部两处 `field` 使用/回收改为 `field.bitmap`，由 `rememberEdgeBackdrop` 在 `src.recycle()`（`:307`）前组装 `EdgeBackdrop`），在**歌词矩形内**（横屏 x∈[0.5,1] / 竖屏 y∈[0.6,1]）取 **16×8 网格 × 6 色 = 768 个等权样本**并套**位置剖面**（横屏：dim 自实际锚点 `ax = cleanWidthPx/W` 起 0→0.6 + 列 x=0.5 起 0→0.60 + 底 y=0.6 起 0→0.55；竖屏：dim 自 `ay = cleanHeightPx/H` 起 0→0.6 + 底 0→0.72）合成后求解；近似口径与局限见 3.2 |

### 3.1 数据流与模块

```
背景来源（封面 URL / 写真 6 取色 / K歌轮播 URL）
        │  已有缩略解码（CoverBackdropBlurImage，72px）/ 已有 6 色（PhotoEdgeBackdrop）
        ▼
[新增] BackgroundStats —— 有效样本（像素 128 点 / 写真 6 色 × 16×8 = 768 点）；
        │  同时产出位置 alpha 剖面（歌词矩形内 16×8 网格，锚点用实际 cleanWidthPx/cleanHeightPx）
        │  合成：src-over（按实际叠层色；K 歌 #0C1222 不是纯黑）
        ▼
[新增] LyricsColorResolver —— 纯函数：
        resolveWithScrim(samples, palette, page, photoAccent = PhotoAccent) → LyricResolution(
            colors = LyricColors(current, normal, dim, played, sung),
            coverage, minContrast, mixedPolarity, needsShadow, needsScrim, scrimColor)
        （内部先 resolve；needsScrim 时 applyScrim 后再解一次，最多一次，见 §3.6）
        │  候选集 = 设计色的变体；判据 = 覆盖率 ≥ 90% + 分档门槛（见 3.3）
        ▼
LyricsThemeData（扩字段：sungLine / playedLine，Theme.kt:670-674）
        │  由 resolver 结果整体构造，经现有 LocalLyricsTheme（Theme.kt:696）下发
        ▼
LyricsView / KaraokeLineText 消费（改直读为读主题，见 4-2）
```

> 注入点定为**扩 `LyricsThemeData`**，不新建第二个 CompositionLocal：颜色与字号/字重/阴影本来就在同一个 `TextStyle` 里，分成两处会漂移；扩字段后 `LyricsView` 把「直读 `NasMusicColors`」的取色点（清单见 3.5）换成「读 `LocalLyricsTheme.current.*`」，`PhotoPortraitStage.kt:223-231`（注释在 `:195-212`）的 `LocalNasPalette` 兼容层一并删除（原 P1）；普通播放页的基础 `lyricsThemeData(palette)` 仍保留原颜色与 0.45 alpha（见 3.5）。

### 3.2 `BackgroundStats`（统计口径）

- **来源两类**（统一成 `ColorSamples`：`(effectiveColor, weight)` 的加权样本表）：
  1. **像素样本**（沉浸封面/黑胶、K 歌当前背景图）：与 `rememberBlurredCoverBitmap`（`CoverBackdropBlurImage.kt:28`）同路——Coil 单例、`allowHardware(false)`、`size(64~72)`、IO 线程；**不**从全屏截图取像素。**范围 = 全屏**（拍板⑤、②）。
     - 沉浸档把原 `extractAccent` 的那次缩略解码（`VinylCover.kt:287-301`）合并进新增的 `loadImmersiveBackdropData`（§3.7 A）：一次 `size(64)` 解码同时算 Palette swatch 与像素样本，避免多解一次；原 `rememberCoverAccent`/`extractAccent` 删除。API ≥ 31 走 `Modifier.blur`（`VinylCover.kt:235-260`）没有位图，因此这份 64 缩略解码是独立且必要的。
     - 采样按 `ContentScale.Crop` 的裁剪几何映射到缩略图（先取中心裁剪源矩形，不是整张拉伸）；沉浸档按绘制顺序合成：「照片（`graphicsLayer alpha=0.92`）叠在 accent 上 → 叠 0.46 黑」；K 歌按 `#0C1222` 的真实叠层色做 src-over。⚠️ Coil 请求统一 `.size(64, 64)scale(coil.size.Scale.FIT)`（已反编译核对 Coil 2.5.0 `BitmapFactoryDecoder.configureScale` 与 `DecodeUtils.computeSizeMultiplier`：`Scale` 只决定等比缩放倍率——`FIT` 取 `min(64/w,64/h)`、`FILL` 取 `max(...)`，经 `inSampleSize`/`inDensity`/`inTargetDensity` **等比**缩放，两者输出位图都保持源图宽高比，**都不会把非方图拉伸成 64×64 正方形**；选 `Scale.FIT` 而非 `Scale.FILL` 的原因：① 解码像素更少（16:9 图 FIT 输出 64×36，FILL 输出 113×64），② 与现有 `extractAccent` 的 `.size(64)` 请求参数完全一致、可直接命中 Coil 内存缓存，`mapThumb` 再做一次 CenterCrop 映射到屏幕视野即可精确还原构图）；Coil 默认开内存缓存，`drawable.bitmap` 是缓存共享引用，**只 `getPixels` 拷贝到新 `IntArray`，绝不 `recycle()`**。
     - 在**统计矩形**内取 **16×8 = 128 个网格点**（沉浸 = 全屏 `NormRect(0,0,1,1)`；K 歌 = 实测歌词容器 Box 的 `band`（§3.7 C1），格点在 `band` 内等分取中心、叠层 alpha 按**全局 y** 取；写真不走像素路径，其歌词矩形横屏 `x∈[0.5,1.0]`（`NowPlayingScreen.kt:852-857`）/ 竖屏底部 40%（`:2304-2309`）只用于下条 6 色样本的 `photoLyricRect`）。
  2. **颜色样本**（写真歌词区）：直接取 `PhotoEdgeBackdrop` 的 6 个代表色（`:330-334`），不二次解码。**6 色 × 16×8 网格 = 768 个等权样本**：每个网格点对该 6 色各按该点的位置 alpha 合成一次。这是拍板⑥「不另扫像素」下的近似：不含 `buildColorField` 的空间锚点/fbm 权重，也不含接缝 32dp 的原图像素（`:155-171`）；接缝区交给 3.4 兜底与验收样本覆盖。
- **位置 alpha 剖面**（`x,y` 为屏幕归一化坐标）：
  - 沉浸封面：全屏统一 `BACKDROP_SCRIM_ALPHA = 0.46` 纯黑（`VinylCover.kt:155`）；
  - 写真横屏：`dim = 0.6 × clamp01((x − ax)/(1 − ax))`，**`ax = cleanWidthPx / screenW`**（`EdgeBackdrop.cleanWidthPx`；`PhotoEdgeBackdrop.kt:279-282` 的 `min(screenW*0.5, screenH*aspect)` ⇒ 3:4 写真在 16:9 屏上约 0.422，不是恒 0.5）+ `column = 0.60 × clamp01((x − 0.5)/0.5)`（`LyricsScrim` 起点 0.5，`PhotoPortraitStage.kt:158-190`）+ `bottom = 0.55 × clamp01((y − 0.6)/0.4)`；
  - 写真竖屏：`dim = 0.6 × clamp01((y − ay)/(1 − ay))`，`ay = cleanHeightPx / screenH` + `bottom = 0.72 × clamp01((y − 0.6)/0.4)`（`PhotoPortraitStage.kt:80-81/371-380`），**没有横向列 scrim**；
  - K 歌：纵向三段 `#0C1222`（不是纯黑）的 alpha `0.8 → 0.6 → 0.8`（`KaraokePlaybackScreen.kt:352-364`），歌词带按实际 y 取 alpha；
  - 叠层一律 **src-over**：纯黑叠层时可简写 `keep=(1-a1)(1-a2)…`，K 歌的 `#0C1222` 必须按真实叠层色算（不能用纯黑乘式）。
- **统计量**：对合成后的**有效颜色**算 `relativeLuminance`（`Theme.kt:337-342`）；`luminanceHistogram16()` + 加权分位 `luminancePercentile(p)` / `colorAtLuminancePercentile(p)`（§3.6；仅作统计与同侧判断）；`score(c)` 直接在有效样本上按权重计算（不经 bin 中点）；`minContrast(c)` = 样本最小对比。样本数 128 / 768 ⇒ 覆盖率粒度 1/128（0.78%）/ 1/768，不存在「6 等权样本 5/6=83% < 90%」的退化。
- **复用与缓存**：K 歌 10s 换图 → 按 `url|尺寸|band` 做 LRU（8 条）缓存 `ColorSamples`，不每轮重解码统计。`Modifier.blur` 对亮度分布的影响不建模（用未模糊缩略图，偏保守，记入验收）。
- **无样本降级**：① 沉浸封面 `url == null`/解码失败 ⇒ 用兜底底色 `BACKDROP_FALLBACK = #14141A`（`VinylCover.kt:158`；`ImmersiveBackdropData` 初值与 `fallbackData` 同源，`accent = BACKDROP_FALLBACK`）作为**单色样本**（所有网格点同色，0.46 黑照叠）；② K 歌 `bgUrl == null`（`:335`）或未测量/首载解码失败 ⇒ `style = null`（传给 `KaraokeLyricsView` 的 `colors` 为 `null`），回默认白/黄（现状）；③ **写真档**：`visiblePhoto == null` ⇒ 纯黑底（`PhotoPortraitStage.kt:358-359`）用单色样本 `Color.Black`；`rememberEdgeBackdrop` 加载中（`fieldColors == null`）⇒ 单色样本 `STAGE_FALLBACK = #14141A`（`PhotoPortraitStage.kt:84`）——都不报错、不闪，`EdgeBackdrop` 到达后按 200~300ms 过渡。
- **触发**：按 §3.7 各节写死的状态流（`remember(key)` + `LaunchedEffect(key)`；不使用未随 key 重置的裸 `produceState` 存跨 key 状态）在背景标识变化时重算——沉浸切歌（`coverCandidates.firstOrNull()`）、K 歌轮播换图（`bgUrl` 变化，`:335`）、写真换图（`info` 中 `fieldColors` 随新 `EdgeBackdrop` 更新）。**不要**每帧/每秒算。沉浸页与 K 歌页都被 `ForceDarkPalette` 包住（`AppRoot.kt:460`、`NowPlayingScreen.kt:307`）⇒ resolver 始终拿深色调色板（`textPrimary=#E8EDF5`、`primary=#2DD4BF`、`karaokeHighlight=#FFFF00`）。

### 3.3 `LyricsColorResolver`（选色算法）

对每个文字角色（当前行 / 普通行 / 次要行 / 已播放 / 已唱）分别求解，返回 `LyricResolution`（见 3.4）。

**1) 判据：覆盖率口径 + 样本权重**

`score(c) = Σ w_i · [contrastRatio(c, s_i) ≥ 门槛] / Σ w_i`，要求 **score(c) ≥ 0.90**；`minContrast(c) = min_i contrastRatio(c, s_i)` 用于打平（并列取 minContrast 高者，再取候选序靠前者）。`s_i / w_i` 来自 3.2 的有效样本（沉浸/K 歌 128 点、写真 6×128 = 768 点，等权）。`contrastRatio` 的入参必须不透明；resolver 产出的五个角色色一律 `alpha = 1`（含 `played`）。

理由（复算，`Theme.kt` 同一算法 + 3.2 位置剖面）：

| 场景 | 有效相对亮度 | 白字最低对比 | 说明 |
|---|---|---|---|
| 沉浸封面灰阶 0.20–0.80 | 0.010–0.133 | 5.74（`textPrimary` 4.88） | 白字 / `textPrimary` 均过 4.5；`textSecondary` 最低 1.98（须换色） |
| 沉浸封面灰阶 0.10–0.90 | 0.004–0.168 | **4.81**（`textPrimary` 4.09） | 纯白过 4.5，`textPrimary` 不过 4.5；`textSecondary` 最低 1.66 |
| 沉浸封面灰阶 0.05–0.95 | 0.002–0.188 | 4.42（`textPrimary` 3.76） | 纯白也不过 4.5（但仍过 3.0）；`textSecondary` 最低 1.52 |
| 写真列中心 `(0.75, 0.3)`（`ax=0.421875`，sRGB keep≈0.462） | 0.181 | 4.54（`textPrimary` 3.86） | 列中心靠接缝侧白字刚过 4.5；若 `ax=0.5` 则 keep=0.490、L=0.205、白字 4.12 |
| 写真纯白全歌词网格（128 格点，含接缝端 `(0.5156,0.0625)` 与右下角 `(0.9844,0.9375)`） | 0.009–0.761 | **1.30**（黑字对最暗点 1.18） | 接缝起点 `x=0.5156` 处叠层极弱、仍接近纯白 ⇒ 单句首字跨亮暗区时由覆盖率 + 阴影/scrim 兜底 |
| K 歌（α 0.6–0.8，`#0C1222`） | 0.053–0.165（α=0.6 是 y 恰取 0.5 的**理论极值**；128 点网格 8 行中心只到 y=0.4375/0.5625 ⇒ α=0.625，实测最亮 L=0.1468） | 4.89（纯白图 α=0.6 极值；网格实测白字最低 5.33、`textPrimary` 4.54、黄 4.97） | `normal`/`sung` 恒过 3.0，取 `textPrimary`/黄（见 3.0②） |

**门槛表**（按 WCAG 2.x 分档：大字 = 常规 ≥ 24px / 粗体 ≥ 18.66px → 3.0；正文 = 4.5）：

| 角色 | 实际字号 / 字重（现状） | 门槛 |
|---|---|---|
| 当前行 | 40sp（逐行 `Text` 默认 Normal；逐字 `KaraokeLineText` Bold） | 3.5（比大字门槛高一档，保证「最醒目」） |
| 普通行（近行） | 28sp | 3.0（大字） |
| 次要行（远行） | 22sp 常规字重 | **4.5**（正文口径） |
| 已播放行 | 上一行 28sp / 更早 22sp（同一颜色，按 22sp 从严） | **4.5**（且不透明，见 3.3-2） |
| 已唱（K 歌 / 逐字高亮） | K 歌 50sp Bold（紧凑 34sp Bold）/ 当前行 40sp 内 | 3.0（大字） |

> ⚠️ v1.2 写「歌词全部是 22/28/40sp 的大字」与 WCAG 不符：22sp 常规字重低于 24px 大字线，属正文 4.5:1。按此口径，沉浸 0.46 蒙层、灰阶 0.10–0.90 时纯白最低 4.81（仍 ≥4.5），但 `textPrimary`（`#E8EDF5`）最低 4.09 < 4.5，而 `textSecondary`（L=0.3115）在亮区最低只有 1.66 ⇒ 22sp 的 `dim`/`played` 不会保留 `textSecondary`，而会换用 `dim` 候选链中达标的 `mix(normal, p50色, t)` 或白/近黑（单色极暗背景除外），极端高反差背景再落到阴影/scrim 兜底，这是 WCAG 正文口径的预期行为；若要放宽（例如按 3m 电视观看距离），须所有者拍板并写进 §6。

**2) 候选集（按优先级，`best` 取链序首个达标者；`mix(a,b,t)` 在 sRGB 空间逐通道 `Color(r1*(1-t)+r2*t, g1*(1-t)+g2*t, b1*(1-t)+b2*t, 1f)`——Compose `Color` 不支持 `*`/`+` 运算符；`lighten(c, t) = mix(c, Color.White, t)`）**

- **当前行**：设计主色（沉浸/K 歌 = `palette.primary`；写真 = `PhotoAccent`）→ **同族压暗** `mix(首色, 黑, 0.35)` → **同族提亮** `lighten(首色, 0.75)`（⚠️ **不用 `photoSungColor(首色)`**：它是 95% 提亮的近白、且是「已唱」角色的颜色）→ 纯白 `NasOverlayColors.OnArtwork` → 近黑 `Color(0xFF0F172A)` → 纯黑 `Color.Black`（极端亮底给互异/可辨留第二个暗色）；
- **普通行**：`palette.textPrimary` → 纯白 → `#0F172A` → 纯黑；
- **次要行**：`palette.textSecondary` → `mix(normal, p50色, 0.25)` → `mix(normal, p50色, 0.45)`（`p50色` = `colorAtLuminancePercentile(0.50f)` 对应的样本色，见 §3.6）→ 纯白 → `#0F172A` → 纯黑；
- **已播放行**：同次要行的候选链，但**必须不透明**（仅在解析页面替代 `LyricsView.kt:351` 的 `copy(alpha=0.45f)`——0.45 alpha 与背景混合后对比度全局最高仅约 2.25（中灰上≈1.0、白底 1.54），远低于 4.5，选色救不回来；普通播放页的基础主题仍保留 0.45，见 3.5）；解析页直接取 `played = dim`（同链同门槛，本期不单独调色，见 3.6 步骤 4 第 4 小步；K 歌为步骤 4 的 KARAOKE 第 3 小步）；
- **已唱（K 歌 / 逐字）**：非写真 `palette.karaokeHighlight`（首色）→ `mix(首色, 黑, 0.35)` → `mix(首色, 黑, 0.65)` → 纯白 → `#0F172A` → 纯黑；**写真档** `photoSungColor(accent)` → `mix(accent, 黑, 0.35)` → `mix(accent, 黑, 0.65)` → 纯白 → `#0F172A` → 纯黑（写真档**跳过** `palette.karaokeHighlight`，否则在 `ForceDarkPalette` 下会变成黄色 `#FFFF00`）。各链建立时按出现顺序去重（重复色只留第一次）。

**3) 同侧 + 互异 + 可辨约束（订正项，取代 v1.2 的裸对比度排序）**

- **不再断言 `contrast(current) ≥ contrast(normal) ≥ contrast(dim)`**：v1.2 的写法与现有配色冲突——0.46 蒙层下 `palette.primary` 最差 2.73、`textPrimary` 4.33（典型暗底 5.64 vs 8.93）；字面执行会把品牌青系统性换掉或把普通行调暗，而普通行候选没有可用的中间色。改为：
  1. **各角色独立过门槛**（覆盖率 ≥ 0.90 + 门槛表）；「最醒目」由 40sp 字号、3.5 门槛与候选链优先级保证；
  2. **同侧（软约束）**：以有效样本的 `p50` 亮度为界，`lum ≥ p50` 为亮字、`< p50` 为暗字。`current` 选定后，`normal` 先取全链 `best`；若 `side(normal) != side(current)`，只在 `chain.normal` 中 `side == side(current)`、过 NORMAL 且不在 `exclude` 的候选里按链序重选；同侧无达标候选则保留原 `normal` 并记 `mixedPolarity = true`（`dim` 的同侧也统一相对 `current` 一侧，见 §3.6 步骤 4-4，避免 `normal` 异侧后 `dim` 参照漂移）；
  3. **互异**：`current ≠ normal`、`normal ≠ dim`、`current ≠ sung`、`normal ≠ sung`（本仓踩过「当前行 = 已唱 ⇒ 逐字推进看不见」，见 `PhotoPortraitStage.kt:202-204` 注释）；冲突时**先让 `sung` 取下一候选**（`sungFallback` 排除当前 `current`），再在 `normal` 的 `exclude={current, sung}` 与 `dim` 的 `exclude={current, normal}` 中避开已选色；
  4. **可辨（仅写真档逐字模式强制）**：写真档逐字模式下同一行同时出现 `current`（未唱底）与 `sung`（已唱覆盖层），除 `≠` 外还要求 **`contrastRatio(current, sung) ≥ 3.0`**（`PhotoLyricsWordGateTest` 对默认 `PhotoAccent`/`photoSungColor(accent)` 已有同一判据，见 `PhotoLyricsWordGateTest.kt:57-77`）。`current` 与 `sung` 的配对按 §3.6 步骤 4 的固定顺序一次选定，**不在 `sung` 选定后再把已达标的 `current` 拉回设计对**（否则会拉低 `coverage[CURRENT]` 或破坏互异）；确实无配对可满足时由 `sungFallback(current)` 在保 `current` 的前提下尽量保 `sung` 覆盖率与 `current`/`sung` 对比，仍不满足则记 `needsShadow = true` 并由 3.4 兜底。**单靠 `≠` 不够**：`photoSungColor` 近白 `#FEF7F6` 与纯白只有 1.06:1、与 `#E8EDF5` 只有 1.11:1。**其他页面不套 ≥ 3.0 的亮度判据**：沉浸档现状 `palette.primary`（L=0.514）vs `#FFFF00`（L=0.928）对比 ≈1.73、K 歌 `#E8EDF5` vs `#FFFF00` ≈1.10，均靠色相区分；只要求互异（`current ≠ sung` / `normal ≠ sung`），否则会改掉现有配色。
- 设计主色本身不达标时才沿候选链换色；换色后若仍无法满足 coverage/互异/可辨（如花背景），保留已选定的最高覆盖/最高可辨组合并启用阴影（3.4），不无条件退回设计主色。

**4) 稳定性 / 滞回**：缓存上一次对同一背景标识的结果；新背景算出**相同**颜色则不变；同歌内换图算出不同颜色时用 250ms 颜色过渡（`rememberAnimatedLyricColors`，见 §3.7），避免切图瞬间闪烁。切歌时用新歌曲结果直接切换（`resetKey = songId`，不沿用上一首的配色做动画起点）。

### 3.4 兜底（当背景真的很花时）与 resolver 返回值

`LyricsColorResolver.resolve(...)` 返回（UI 一律用同结构的 `resolveWithScrim(...)`，后者首轮 `needsScrim` 时多跑一次 `resolve`，见 §3.6）：

```kotlin
data class LyricResolution(
    val colors: LyricColors,                 // current / normal / dim / played / sung，全部 alpha = 1
    val coverage: Map<LyricRole, Float>,     // 每个角色的 score
    val minContrast: Map<LyricRole, Float>,  // 每个角色的样本最小对比
    val mixedPolarity: Boolean,              // 最终 current 与 normal 分处 p50 两侧（同侧重选失败；K 歌置 false）
    val needsShadow: Boolean,                // 参与判定角色 coverage < 0.90 或互异/可辨不可满足
    val needsScrim: Boolean,                 // 首轮 resolve：参与判定角色最差 coverage < 0.70；resolveWithScrim 返回 false
    val scrimColor: Color?                   // 首轮 needsScrim ⇒ 黑/白试算择优结果（步骤 5）；resolveWithScrim 返回已铺的 scrim 色（needsScrim 改 false），否则 null
)
```

> **「参与判定角色」**：`IMMERSIVE` / `PHOTO` = 全部 5 个角色；`KARAOKE` 只消费 `normal` / `sung` ⇒ 仅这两者参与 `needsShadow` / `needsScrim` / `scrimColor` 极性与 `resolveWithScrim`（`current` / `dim` / `played` 仍求解并写入 `coverage`，仅作诊断，不影响兜底）。

方案二之外保留两道防线（**不是**方案一的反色）：

- **文字阴影（主兜底）**：复用 `photoTextShadow`（`Theme.kt:751-760`）——当前是 `private`，**改为 `internal`**（供 `Theme.kt` 内 `resolvedLyricsThemeData` 与 `LyricsBackdropSampler` 的 K 歌阴影复用；`PHOTO_LOW_QUALITY_SHADOW_BOOST` `:748` 仍保持 `private`）。触发条件 = `needsShadow`（参与判定角色 coverage < 0.90 或互异/可辨不可满足）。**非写真页阴影规格**：黑 0.50 / offsetY 2dp / blur 12dp（按 density 换算，clamp 0.85 沿用 `photoTextShadow`）；**写真档保留现有三档阴影不变**（0.55/0.40/0.30 × `boost`，`Theme.kt:730/736/742`，由 `photoLyricsThemeData` 始终附带，不因 coverage 达标而撤销）。沉浸/K 歌默认不加（保持扁平设计语言），**触发才加**；`needsShadow` 回落 false 时，`resolvedLyricsThemeData` 回退到 `base.*.shadow`（沉浸基础主题为 null，写真基础主题仍带三档阴影）。
  - 实现前提：`LyricsView` 侧可直接用 `TextStyle(shadow = roleStyle.shadow)`（3.1 已把颜色搬进 `LyricsThemeData`）；**K 歌页的 `KaraokeLineText` 目前没有 `style`/`shadow` 参数**（`KaraokeLyricsView.kt:308-320`），新增 `shadow: Shadow? = null`（本期不新增 `style` 参数），**只在底层（`baseColor`）Text 套用 `style = TextStyle(shadow = shadow)`，顶层（`highlightColor`）Text 不加阴影**。原因：底层 Text 本来就全宽绘制文字与阴影，顶层 Text 只是把已唱部分同色盖在上面；如果两层都加阴影，已唱区的阴影光晕会被画两遍（alpha 叠加变深），在逐字推进边界处形成一条明显深浅分界。只加底层就能保证整行阴影均匀一致。
- **局部 scrim（二道）**：仅当首轮 `needsScrim`（参与判定角色 coverage < 0.70：整屏高饱和噪点、写真贴接缝的长行首字）时，才在**歌词矩形**加一层低 alpha 纯色蒙层（`scrimColor.copy(alpha = 0.22f)`，与下面的 `applyScrim(..., 0.22f)` 同值）。实现：`LyricsView` 新增 `scrimColor: Color? = null`，非空时在 LazyColumn **之前**铺一个 `Modifier.matchParentSize().background(c.copy(alpha = 0.22f))`（`LyricsViewInner` 根 Box 的第一个子节点）。**K 歌页的 scrim 铺在 `KaraokePlaybackScreen` 歌词容器 `Box`（`:401`）内、`KaraokeLyricsView` 之前**（`KaraokeLyricsView` 的 `scrimColor` 参数保留供独立调用，但 K 歌页面传 `scrimColor = null`，避免 0.22 叠两层变成 ≈0.39 有效 alpha，且让进度细线轨道区也一并垫入同一层 0.22 蒙层）；MV 浮层不传 `scrimColor`，保持现状。调用方**一律走 `LyricsColorResolver.resolveWithScrim(...)`**：先 `resolve`，若 `needsScrim` 则用 `BackgroundStats.applyScrim(samples, scrimColor!!, 0.22f)` 生成新样本再 `resolve` 一次，返回 `second.copy(needsScrim = false, scrimColor = first.scrimColor)`（最多一次、不迭代），最终颜色来自第二次结果。`scrimColor != null` 即铺这一层。不要写「阴影后的覆盖率」——阴影不改变背景样本，`score` 算不出来。
- **无解兜底优先级**（写死，供单测）：
  1. 候选链中 `score ≥ 0.90` 且满足互异/可辨约束的第一个（同侧是软约束：只在同侧候选里重选，异侧不判无解，记 `mixedPolarity`）；
  2. 无「`current` 过 CURRENT 且 `sung` 过 SUNG 且满足 `≠`（PHOTO 另加 `contrast≥3`）」的配对 ⇒ 固定 `current = best(chain.current, CURRENT, ∅)`，再用 `sungFallback(current)`（§3.6 步骤 4-2）为 `sung` 选满足约束/对比度最高者，**不回拉已达标的 `current`、也不回退设计对**；
  3. `normal` 取 `best(chain.normal, NORMAL, exclude={current, sung})`（同侧软约束按步骤 4-3），`dim` 取同侧达标或 `best(chain.dim, DIM, exclude={current, normal})`；最终 `distinctSatisfied` 仍不满足时记 `needsShadow = true`（候选链含纯白与纯黑，正常样本下 `current≠normal`/`normal≠sung` 恒可满足，该分支属防御路径）。
- **普通播放页不受影响**：`lyricsThemeData(palette)` 的 `playedLine` 仍为 `textSecondary.copy(alpha=0.45f)`、`sungLine` 仍为 `palette.karaokeHighlight`（见 3.5）。

### 3.5 各页面接入点

| 页面 | 接入方式 |
|---|---|
| 普通播放页 | 不需要（背景是纯主题 `Background`，`ThemeContrastTest` 已保证正文 ≥ 4.5）；**保持现状**：基础 `lyricsThemeData(palette)` 新增 `playedLine = TextStyle(color = palette.textSecondary.copy(alpha = 0.45f))`、`sungLine = TextStyle(color = palette.karaokeHighlight)`（`Theme.kt:677-693`）；`LyricsView` 的 5 态映射：`isSeekTarget`/`isCurrent` → `current`，`played` → `played`（普通页仍是 0.45 alpha），`near` → `normal`，`else` → `dim`——普通页表现逐项不变 |
| 沉浸-封面/黑胶（横屏 `:757` / 竖屏 `:2445`） | `ImmersiveCoverBackdrop`（`VinylCover.kt:223`）已有封面解码路径（`size(64)` + Palette）⇒ 同处产出 `ColorSamples`（全屏口径 128 点，含 `alpha=0.92` + `BACKDROP_SCRIM_ALPHA=0.46` 合成）；`LyricResolution` 状态提到与 `LyricsView` 同层（横屏 `NowPlayingScreen`、竖屏 `PortraitImmersiveLyrics`），`:757` / `:2445` 的 `LyricsView` 外包 `CompositionLocalProvider(LocalLyricsTheme provides theme)`（用 `resolvedLyricsThemeData(base, resolution)` 构造，`base = LocalLyricsTheme.current`，保留现有 fontSize/fontWeight；沉浸态 `ForceDarkPalette` 的 base 即 Dark `lyricsThemeData`）。横屏 `:757` 同时服务普通态，须用 `if (isImmersiveMode)` 判断（详见 §3.7 A2）。⚠️ 竖屏接点是 `:2445`（`PortraitImmersiveLyrics` 的封面/黑胶分支），`:2327` 是写真 |
| 沉浸-写真（横屏 `:877` / 竖屏 `:2327`） | `EdgeBackdrop`（`PhotoEdgeBackdrop.kt:66-73`）新增 `fieldColors: List<Color>`（`buildColorField` 返回 `ColorField(bitmap, palette)`，`palette` 在 `:333` 生成，转为 `List<ComposeColor>` 并强制 `alpha=1` 后随 `BuiltEdgeBackdrop` 传出，在 `src.recycle()`（`:307`）前完成）；`PhotoLyricsTheme`（`PhotoPortraitStage.kt:214`）改为接收 `resolution: LyricResolution`（由 6 色 × 16×8 网格 + 实际锚点剖面求解，5 个颜色直接取 `resolution.colors.*`）；**同时删除** `LocalNasPalette` 兼容覆盖（`PhotoPortraitStage.kt:223-231`）；`PhotoLyricsWordGateTest` **按新契约重写**（见下） |
| K 歌页 | `KaraokePlaybackScreen.kt:335` 的 `bgUrl` 即当前轮播图（10s 换图）——`bgUrl` 或实测歌词框 `band` 变化时重算样本（歌词框内 128 点，全局 y 取渐变 alpha，与 `karaokeBand` 签名一致）；**删除** `:401-404` 的 `Color(0x66000000)` 歌词框背景（保留 Box 布局），并在该 Box 内铺 `style?.scrimColor` 的 0.22 纯色蒙层（`KaraokeLyricsView` 传 `scrimColor = null` 不重复铺）；**进度细线**所在的 `KaraokeProgressLine`（`:618-650`）**已有** `NasMusicColors.Hairline` 2dp 轨道 + **纯色** `NasMusicColors.Primary` 填充（**不是「青→蓝渐变」**，`:399` 的注释是过时描述）——删框后复核该轨道在压图上的可见性，必要时按极性改半透明黑/白，**不要新增第二条轨道**（顺带改掉过时注释）；`KaraokeLyricsView` 增加可选 `colors: LyricColors?`（默认 `null` ⇒ 沿用现有 `Color.White`/`palette.karaokeHighlight`，不影响 MV 浮层与现有调用/测试）；`KaraokeLyricsView` 内两处 `KaraokeLineText` 调用（`:157`/`:175`）把 `baseColor` 设为 `colors?.normal ?: Color.White`、`highlightColor` 设为 `colors?.sung`（为 null 时走默认 `KaraokeHighlight`），并传 `shadow = shadow`（注意 `LyricsView.kt:375` 也调用同一个 `KaraokeLineText`，那里改传主题 `currentLine.color`/`sungLine.color` 及 `shadow`） |
| MV 歌词浮层 | 背景是视频帧 → 不做逐帧统计（成本高）；保持现有 `0x66000000` 框 + `KaraokeLyricsView` 默认参数（`colors=null` → `Color.White` + `NasMusicColors.KaraokeHighlight`；`MvPlaybackScreen.kt:514-532` 不改）。⚠️ 注意 MV 浮层**不在 `ForceDarkPalette` 内**（它由 `NowPlayingBranch.kt:88` 渲染），浅色主题下 `KaraokeHighlight` 是浅色主题的 `#1E3A8A` 藏蓝而非纯黄——这是**既有现状**，本方案保持现状不改；MV 有框与 K 歌「无框」**有意不一致**（K 歌是静态图轮播、MV 是视频帧），验收时不要当漏改 |

**`LyricsView` 取色点清单（删 `LocalNasPalette` 覆盖前必须一起处理）**：
- `:348-354` 歌词 5 态（`textColor` when 块）→ 改选 `roleStyle`（`isSeekTarget || isCurrent -> currentLine`、`played -> playedLine`、`near -> normalLine`、`else -> dimLine`），`val textColor = roleStyle.color`，`Text` 加 `style = TextStyle(shadow = roleStyle.shadow)`（`import androidx.compose.ui.text.TextStyle`）；字号 `fontSize` when（40/28/22sp × `fontSizeMultiplier`）与 `played` 先于 `near` 的判断顺序完全不动；
- `:293` `seekLineColor`、`:426` 指示时间文字颜色 → 改读 `LocalLyricsTheme.current.currentLine.color`（保持写真暖橙/解析色，否则删除覆盖后会回退成主题青）；
- `:126` 图标 `tint = NasMusicColors.TextSecondary`、`:132` 空歌词文字 `color = NasMusicColors.TextSecondary`、`:431` 指示时间标签底色 `NasMusicColors.Surface` → 不改（原 `LocalNasPalette` 覆盖只改 `primary`/`karaokeHighlight`；这三处都不含 `NasMusicColors.Primary`）；
- 基础 `lyricsThemeData(palette)`（`Theme.kt:677-693`）当前是 `private`，`resolvedLyricsThemeData` 放在同文件 `Theme.kt` 内可直接使用（UI 侧统一用 `LocalLyricsTheme.current` 作 `base`）；`lyricsThemeData` 与 `photoLyricsThemeData`（`:719-745`）都要补 `playedLine` / `sungLine`（见上；`LyricsThemeData` 主构造参数写 `val playedLine: TextStyle = dimLine, val sungLine: TextStyle = currentLine`，默认值保证未改到的构造点也能编译）。

**`PhotoLyricsWordGateTest` 的新契约**（旧断言删除）：
- 旧用例「`PhotoLyricsTheme` 的 `karaokeHighlight` 不得直接等于 accent」依赖 `palette.copy(primary = accent, karaokeHighlight = photoSungColor(...))` 存在（`PhotoLyricsWordGateTest.kt:42-46/80-87`）——**必须删除/替换**，否则删掉 `LocalNasPalette` 覆盖后必红；文档不能写「保持不变」。
- 新断言：`PhotoLyricsTheme` 消费 `LyricResolution/LyricColors`；`PhotoAccent` 默认下 `contrastRatio(PhotoAccent, photoSungColor(PhotoAccent)) ≥ 3`；resolver 输出的 `current`/`sung`（固定样本）满足 `contrastRatio(current, sung) ≥ 3` 且 `≠`；`highlightMode` 透传点仍 ≥ 2。

**不做的事**：不加设置开关、不改 `LyricsPrefs` / `LyricsKaraokeSettingsSection`；不引入 `BlendMode.Difference`；不改 `CoverPaletteProvider` 的取色口径（那是频谱/歌词舞台用的；本方案用独立的 `ColorSamples`）。

### 3.6 开发规格：数据结构与 API 契约

> 新增纯函数层放 `ui/theme/`（仅用 `androidx.compose.ui.graphics.Color` / `Shadow` 等纯数据类与数学，无 Android Framework / Composable 依赖，可纯 JUnit 单测）；Composable 采样钩子放 `ui/components/LyricsBackdropSampler.kt`；下列签名是实现的契约（函数名可按命名习惯微调，字段与语义不变）。

```kotlin
// ── ui/theme/BackgroundStats.kt（新增）────────────
data class NormRect(val left: Float, val top: Float, val right: Float, val bottom: Float) // 0..1 屏幕坐标
data class SampleThumb(val argb: IntArray, val width: Int, val height: Int) {            // getPixels 原始 ARGB
    init { require(width > 0 && height > 0 && argb.size == width * height) }
}
// SampleThumb.fromBitmap(b): 拷贝 getPixels 到新 IntArray（纯拷贝扩展函数，放在 BackgroundStats.kt；不 recycle b）
data class ColorSample(val color: Color, val weight: Float = 1f) {
    init { require(color.alpha == 1f) { "ColorSample color must be opaque" }; require(weight > 0f) }
}
data class ColorSamples(val samples: List<ColorSample>) {
    init { require(samples.isNotEmpty()) { "samples must not be empty" } }
    val totalWeight: Float = samples.sumOf { it.weight.toDouble() }.toFloat()  // 构造时检查 > 0f
    // 类体内属性（不在主构造函数参数里）不参与 data class equals/hashCode，FloatArray 引用相等不影响样本相等比较
    val lumCache: FloatArray by lazy(LazyThreadSafetyMode.NONE) { FloatArray(samples.size) { i -> relativeLuminance(samples[i].color) } }
    fun luminanceHistogram16(): FloatArray                 // 权重直方图（仅统计）
    fun luminancePercentile(p: Float): Float               // 加权 nearest-rank 分位 p∈[0,1]（定义见下）
    fun colorAtLuminancePercentile(p: Float): Color        // 与 luminancePercentile 同一 rank 的那个样本色
}
data class PhotoProfile(val horizontal: Boolean, val anchorFraction: Float) // cleanWidthPx/W 或 cleanHeightPx/H，clamp 0.05..0.95
data class ScrimOverlay(val color: Color, val alpha: Float)

object BackgroundStats {
    const val GRID_COLS = 16
    const val GRID_ROWS = 8
    const val IMMERSIVE_SCRIM_ALPHA = 0.46f
    const val KARAOKE_RGB = 0x0C1222
    const val KARAOKE_ALPHA_TOP = 0xCC / 255f   // 0.8
    const val KARAOKE_ALPHA_MID = 0x99 / 255f   // 0.6

    fun srcOver(dst: Color, src: Color, alpha: Float): Color   // 见下：逐通道 src*c + dst*(1-c)，Color(r,g,b,1f)
    fun gridPoints(rect: NormRect): List<Pair<Float, Float>>   // i∈0..15,j∈0..7 → rect 内的等分中心（屏幕归一化）
    fun photoLyricRect(horizontal: Boolean): NormRect          // 横屏 x∈[0.5,1] 全高；竖屏 y∈[0.6,1] 全宽
    fun photoOverlays(profile: PhotoProfile, x: Float, y: Float): List<ScrimOverlay> // dim + column + bottom（按绘制顺序）
    fun karaokeOverlays(y: Float): List<ScrimOverlay>                              // #0C1222 三段 alpha(y)
    fun applyScrim(samples: ColorSamples, color: Color, alpha: Float): ColorSamples // 对每个样本 srcOver

    fun immersiveFull(thumb: SampleThumb, accent: Color, screenAspect: Float): ColorSamples  // 128 点
    fun karaokeBand(thumb: SampleThumb, screenAspect: Float, band: NormRect): ColorSamples   // 128 点
    fun photoField(fieldColors: List<Color>, profile: PhotoProfile): ColorSamples            // 6×128 = 768 点
    fun singleColor(color: Color, profile: PhotoProfile? = null): ColorSamples               // 单色样本
}

// ── ui/theme/LyricsColorResolver.kt（新增）─────────
enum class LyricsPageKind { IMMERSIVE, KARAOKE, PHOTO }
enum class LyricRole { CURRENT, NORMAL, DIM, PLAYED, SUNG }
data class LyricColors(val current: Color, val normal: Color, val dim: Color, val played: Color, val sung: Color)
// LyricResolution 同 3.4（含 scrimColor）
object LyricsConstraints {
    const val COVERAGE = 0.90f
    const val SCRIM_BELOW = 0.70f
    const val CURRENT = 3.5f
    const val NORMAL = 3.0f
    const val DIM = 4.5f
    const val PLAYED = 4.5f
    const val SUNG = 3.0f
    const val PHOTO_WORD_DISTINCT = 3.0f
}
object LyricsColorResolver {
    fun resolve(
        samples: ColorSamples,
        palette: NasPalette,            // ForceDarkPalette 下的 NasPalettes.Dark
        page: LyricsPageKind,
        photoAccent: Color = PhotoAccent,
    ): LyricResolution
    /** 先 resolve；首轮 needsScrim 时 applyScrim(samples, scrimColor, 0.22f) 后再 resolve 一次（最多一次） */
    fun resolveWithScrim(
        samples: ColorSamples,
        palette: NasPalette,
        page: LyricsPageKind,
        photoAccent: Color = PhotoAccent,
    ): LyricResolution
}
```

**`BackgroundStats` 精确公式（与 3.2 一致）**：
- `srcOver(dst, src, alpha)`：`a = alpha.coerceIn(0f, 1f)`，逐通道 `r = src.red*a + dst.red*(1-a)`、`g`/`b` 同理，返回 `Color(r, g, b, 1f)`。Compose `Color(Float,Float,Float,Float)` 在构造时会按 `floor(v*255 + 0.5)` 量化到 8bit（已反编译核对 ui-graphics 1.6.1/1.8.2），所以 `mix`/`srcOver` 的输出天然是 8bit 对齐、且 `alpha == 1f`；**不要写 `src * a + dst * (1 - a)`**，Compose `Color` 没有 `*`/`+` 运算符，那样写编译不过。
- `gridPoints(rect)`：第 `i` 列 `x = rect.left + (i + 0.5f) / 16f * (rect.right - rect.left)`；第 `j` 行 `y = rect.top + (j + 0.5f) / 8f * (rect.bottom - rect.top)`；共 128 点等权。
- 亮度分位：样本按 `relativeLuminance` 升序累加权重，`luminancePercentile(p)` 返回升序累加后首个满足 `cumWeight ≥ max(p, 1e-4f) * totalWeight` 的样本亮度（浮点比较允许 `-1e-5f` 容差，使 `cumWeight = 0.9 * totalWeight` 恰好命中含等号分支；`p <= 0f` 取最小亮度样本）；`colorAtLuminancePercentile(p)` 返回**同一个被选中样本**的 `color`（不是另找颜色）。
- `photoOverlays(profile, x, y)`：
  - `aDim = 0.6f * clamp01((x − anchor)/(1 − anchor))`（横屏用 x / anchorFraction；**竖屏用 y**！→ 见下），颜色黑；
  - 横屏另叠 `aCol = 0.60f * clamp01((x − 0.5f)/0.5f)`（黑）、`aBottom = 0.55f * clamp01((y − 0.6f)/0.4f)`（黑）；
  - 竖屏：`aDim = 0.6f * clamp01((y − anchor)/(1 − anchor))`、`aBottom = 0.72f * clamp01((y − 0.6f)/0.4f)`（黑），无列 scrim；
  - 返回顺序 `[dim, column?, bottom]`，逐个 `srcOver`。
- `karaokeOverlays(y)`：`yy = y.coerceIn(0f, 1f)`，`a = if (yy <= 0.5f) 0.8f + (0.6f−0.8f) * (yy/0.5f) else 0.6f + (0.8f−0.6f) * ((yy−0.5f)/0.5f)`；返回单个 `ScrimOverlay(Color(0xFF0C1222), a)`（Compose `Brush.verticalGradient(listOf(0xCC..., 0x99..., 0xCC...))` 三色 stop 默认均匀分布在 0 / 0.5 / 1，而 `0xCC/255f = 0.8f`、`0x99/255f = 0.6f` **是精确相等**的（204/255=0.8、153/255=0.6）⇒ `a` 公式直接引用 `KARAOKE_ALPHA_TOP`（0.8f）与 `KARAOKE_ALPHA_MID`（0.6f）常量即可零误差）。
- `immersiveFull(thumb, accent, aspect)`：每格点先 `mapThumb(thumb, x, y, aspect)`（**ContentScale.Crop 中心裁剪**：`srcAspect > dstAspect` 时 `sx = (1−dst/src)/2 + x*dst/src, sy = y`；否则 `sx = x, sy = (1−src/dst)/2 + y*src/dst`；**取最近像素中心**：`px = (sx * width).toInt().coerceIn(0, width−1)`、`py = (sy * height).toInt().coerceIn(0, height−1)`，等价于 `round(sx*width−0.5)`）→ `srcOver(accent, thumbColor, 0.92f)` → `srcOver(…, Color.Black, IMMERSIVE_SCRIM_ALPHA /*0.46f*/)`。其中 `thumbColor` 由像素 Int `argb` 取 `((argb shr 16) and 0xFF)/255f` 等构造 `Color(r,g,b,1f)`（`SampleThumb.fromBitmap` 用 `getPixels` 原样拷贝 ARGB，随后 `srcOver` 强制输出 `alpha = 1f`；Coil 解码出的背景照片本身为不透明像素，非 `BitmapDrawable` 走 `toBitmap` 前也先确认无透明通道影响）。
- `karaokeBand(thumb, aspect, band)`：在 `band` 内取 128 个全局格点 → `mapThumb(thumb, x, y, aspect)`（同上 CenterCrop）→ `srcOver(thumbColor, Color(0xFF0C1222), alphaAt(globalY))`。
- `photoField(fieldColors, profile)`：`fieldColors` 必须 6 个；在 `photoLyricRect(profile.horizontal)` 内取 128 个格点 × 6 色 → 768 个等权样本（顺序固定：格点外层、颜色内层，便于测试断言；每点颜色 = 该格点的 `photoOverlays(profile, x, y)` 依次 src-over）。
- `singleColor(color, profile)`：`profile == null` → 128 个同色样本（每点仍生成以保持 `score` 粒度 128）；否则在 `photoLyricRect(profile.horizontal)` 内取 128 点，每点先经 `photoOverlays(profile, x, y)` src-over（与写真歌词区同口径）。

**`resolve` 固定步骤（必须按此顺序，单测按此断言）**：

1. **设计色与分位**：`page == PHOTO` → 首色 `cur0 = photoAccent`、已唱首色 `sung0 = photoSungColor(photoAccent)`；否则 `cur0 = palette.primary`、`sung0 = palette.karaokeHighlight`。所有页 `norm0 = palette.textPrimary`、`dim0 = palette.textSecondary`。`p50Lum = samples.luminancePercentile(0.50f)`，`p50色 = samples.colorAtLuminancePercentile(0.50f)`；`lum(c) = relativeLuminance(c)`，`side(c) = lum(c) >= p50Lum - 1e-6f`（把容差直接写进 `side` 实现里，避免各处调用各自加减容差导致不一致）。
2. **候选链**：按 3.3-2 构造并去重（`List<Color>`，全部 alpha=1；`mix` 用 `Color` 构造器逐通道插值）：
   - `chain.current = [cur0, mix(cur0, Black, 0.35), mix(cur0, White, 0.75), White, near, Black]`（`near = Color(0xFF0F172A)`）；
   - `chain.sung = if (page == PHOTO) [photoSungColor(photoAccent), photoAccent, mix(photoAccent, Black, 0.35), mix(photoAccent, Black, 0.65), White, near, Black] else [palette.karaokeHighlight, mix(palette.karaokeHighlight, Black, 0.35), mix(palette.karaokeHighlight, Black, 0.65), White, near, Black]`（**2026-12-28 真机订正**：写真档在 `photoSungColor` 之后补 `photoAccent` 原色；暖暗棕背景上 `current` 落浅粉白 `#F8D9D2` 时，近白 `photoSungColor` 只有 1.25:1，逐字几乎不可辨，原暖橙提供 2.48:1 且色相/饱和度差异明显）；
   - `chain.normal = [norm0, White, near, Black]`；
   - `chain.dim` 依赖最终 `normal`，在步骤 4 选定 `normal` 后构造：`[dim0, mix(normal, p50色, 0.25), mix(normal, p50色, 0.45), White, near, Black]`。
3. **测量与选优**（复用 `samples.lumCache`，不再对样本重复算 `pow`；`lum(c)` 只对少量候选算一次并缓存）：
   - `score(c, 门槛) = (满足 contrastRatio(c, s_i) >= 门槛 - 1e-4f 的样本权重和) / totalWeight`；`minContrast(c) = min_i contrastRatio(c, s_i)`；
   - `best(chain, 门槛, exclude)`：`exclude` 为 `Set<Color>`；`avail = chain.filter { it !in exclude }.ifEmpty { chain }`（`exclude` 清空全链时忽略 `exclude`）；先按链序返回首个 `score(c, 门槛) >= COVERAGE - 1e-6f` 的候选；若 `avail` 中无一达标，则按 `score`（比较容差 `1e-6f`）降序 → `minContrast` 降序 → 链序升序取第一。
4. **求解顺序（写死；一律用步骤 3 的 `best` 与下述 `sungFallback`）**：
   - 内部辅助 `okPair(c, s)`：`s != c && score(s, SUNG) >= COVERAGE - 1e-6f && (page != PHOTO || contrastRatio(c, s) >= PHOTO_WORD_DISTINCT - 1e-4f)`。
   - 内部辅助 `sungFallback(current)`（只在无达标配对时调用，`sung` 候选必须先过 `sungFallback` 而不是裸 `best`）：
     1. `cands = chain.sung.filter { it != current }.ifEmpty { chain.sung }`（排除与 `current` 完全同色，保证 `sung != current` 在链非单色时恒成立）；
     2. 在 `cands` 中按链序取第一个满足 `score(s, SUNG) >= COVERAGE - 1e-6f` 且（PHOTO 时 `contrastRatio(current, s) >= PHOTO_WORD_DISTINCT - 1e-4f`，非 PHOTO 无此附加条件）的 `s`；
     3. 没有这样的 `s` ⇒ **PHOTO 档**（2026-12-28 真机订正）先在 `readable = cands.filter { score(it, SUNG) >= 0.60f }` 中按「`contrastRatio(current, s)` 高者优先 → `score(s, SUNG)` 高者优先 → 链序靠前者」取第一（`readable` 非空时；避免覆盖率绝对优先挑出与浅色 `current` 仅 1.25:1 的近白）；`readable` 为空或非 PHOTO 档按「`score(s, SUNG)` 高者优先（容差 `1e-6f`）→ `contrastRatio(current, s)` 高者优先 → 链序靠前者」取第一（PHOTO 优先拉开与当前行的对比；非 PHOTO 仍优先 `sung` 自身覆盖率）。**绝不修改已选定的 `current`**。
   - **IMMERSIVE / PHOTO**（5 个角色都消费）：
     1. `current` + `sung` 联动：在 `chain.current` 中按链序找第一个满足 `score(c, CURRENT) >= COVERAGE - 1e-6f` 且 `chain.sung` 中存在 `okPair(c, s)` 的 `c`；找到时取 `s` 为该条件在 `chain.sung` 中的链序第一个，`current = c`；
     2. 无这样的配对时：`current = best(chain.current, CURRENT, ∅)`、`sung = sungFallback(current)`；
     3. `normal = best(chain.normal, NORMAL, exclude = {current, sung})`；若 `side(normal) != side(current)`（⚠️ **不要写成 `!side(normal) == !side(current)`**：Kotlin 里 `!` 优先级高于 `==`，该写法实际等价于 `side(normal) == side(current)`（**同侧**），与本步「异侧才重选」的语义正好相反）：在 `chain.normal` 中找链序第一个满足 `it !in setOf(current, sung) && side(it) == side(current) && score(it, NORMAL) >= COVERAGE - 1e-6f` 的候选替换 `normal`；找不到则保留原 `normal`；
     4. 用最终 `normal` 构造 `chain.dim`；先在 `chain.dim` 中找链序第一个满足 `it !in setOf(current, normal) && side(it) == side(current) && score(it, DIM) >= COVERAGE - 1e-6f` 的候选（同侧相对 **`current`**，写死）；找不到再 `dim = best(chain.dim, DIM, exclude = {current, normal})`；`played = dim`；
     5. `mixedPolarity = side(current) != side(normal)`。
   - **KARAOKE**（只消费 `normal` / `sung`）：
     1. `normal = best(chain.normal, NORMAL, exclude = ∅)`；
     2. `sung = best(chain.sung, SUNG, exclude = {normal})`（K 歌无 `contrast≥3` 要求；`chain.sung` 含 `near`/`Black`/`White` 多色且 `exclude` 只有 1 个色时不会清空整条链，`sung != normal` 恒成立）；
     3. `current = best(chain.current, CURRENT, exclude = {normal, sung})`；用步骤 1 的 `normal` 构造 `chain.dim`，`dim = best(chain.dim, DIM, exclude = {normal, sung})`、`played = dim`（仅写入 `colors`/`coverage` 供诊断）；`mixedPolarity = false`。
5. **写结果**：`coverage[role] = score(roleColor, 该角色门槛)`、`minContrast[role] = minContrast(roleColor)`（5 个角色全记，供诊断与单测）；参与判定/兜底的角色按页面裁剪：`metrics = if (page == KARAOKE) setOf(NORMAL, SUNG) else setOf(CURRENT, NORMAL, DIM, PLAYED, SUNG)`；`distinctSatisfied` 页面口径：
   - `IMMERSIVE` = `current != normal && normal != dim && current != sung && normal != sung`；
   - `PHOTO` = `同上四项 && contrastRatio(current, sung) >= PHOTO_WORD_DISTINCT - 1e-4f`；
   - `KARAOKE` = `normal != sung`（只消费两者；`current`/`dim` 仅诊断）；
   `needsShadow = metrics.any { coverage[it]!! < COVERAGE - 1e-6f } || !distinctSatisfied`；`needsScrim = metrics.minOf { coverage[it]!! } < SCRIM_BELOW`（不套 `1e-6` 容差，`0.70` 即 `< 0.70`）。
   - **`scrimColor` 择优（取代原「按文字亮度比 p50 选极性」）**：`needsScrim == false` → `null`；为 `true` 时，分别用 `sc ∈ {Color.Black, Color.White}` 试算 `s2 = BackgroundStats.applyScrim(samples, sc, 0.22f)` 上**当前这轮已选出的 `metrics` 角色颜色（颜色本身不变）**的总覆盖率 `sumCov(sc) = Σ_{r ∈ metrics} scoreOn(s2, roleColor[r], 门槛[r])` 与最小覆盖率 `minCov(sc)`。选 `sumCov` 大者（差 > `1e-6f`）；`sumCov` 打平时选 `minCov` 大者；仍打平选 `Color.Black`（确定性）。依据：接缝样本（暗/亮各 50%）试算时黑/白总覆盖率往往打平而 `minCov` 也接近，此时试算择优会选中「对当前选定亮字更优」的一侧，避免原极性规则因 `p50` 与当前选定亮色/暗色文字方向相反时出现「给暗字铺白蒙层、给亮字铺黑蒙层反而降低可读性」的反向情况（直接对两组样本按 `metrics` 角色总覆盖率/最小覆盖率试算择优，纯函数、确定性、不猜单一角色极性）。
6. **二次求解统一走 `resolveWithScrim`**：先调 `resolve`；若首轮 `needsScrim`，用 `BackgroundStats.applyScrim(samples, raw.scrimColor!!, 0.22f)` 生成新样本再调一次 `resolve`（`resolve` 内部不处理 scrim），返回 `second.copy(needsScrim = false, scrimColor = raw.scrimColor)`；否则原样返回 `raw`（`scrimColor == null`）。最多一次、不迭代；UI 一律用 `resolveWithScrim` 的结果，**以返回的 `resolution.scrimColor != null` 决定是否铺 0.22 纯色蒙层**。

> 颜色比较：`Color` 构造已量化到 8bit，直接 `==` 比较 `Color` 值即可（同一构造函数/hex 产出的同值 `Color` `equals` 相等）；`contrastRatio` 用现有 `Theme.kt:345` 的实现不改（它是 `internal`，放在同模块 `ui.theme` 包内可直接调用）。

**API 变更一览**（仓库内调用点已逐一对齐，改完应能编译）：

| 现有位置 | 现状签名 | 目标签名 |
|---|---|---|
| `VinylCover.kt:223` | `ImmersiveCoverBackdrop(coverCandidates, modifier)` | 增 `accent: Color`（必传；内部删 `rememberCoverAccent`） |
| `Theme.kt:670-674` | `LyricsThemeData(currentLine, normalLine, dimLine)` | 增 `playedLine: TextStyle = dimLine`、`sungLine: TextStyle = currentLine`（带默认值，防任何三参位置构造编译失败） |
| `Theme.kt:719` | `photoLyricsThemeData(accent, lowQualityBackdrop)` | 签名不变；提取局部 `currentLine`/`dimLine` 后返回 5 个 TextStyle（`playedLine = dimLine`、`sungLine = currentLine`，沿用阴影） |
| `PhotoPortraitStage.kt:214` | `PhotoLyricsTheme(quality, accent, content)` | `PhotoLyricsTheme(quality, resolution: LyricResolution, content)`（删 `LocalNasPalette` 覆盖） |
| `PhotoPortraitStage.kt:104` | `PhotoEdgeExtension(photo, orientation, edgeFraction, modifier)` | 增 `edge: EdgeBackdrop? = null`（由 `PhotoPortraitStage` 根层传入，内部不再 `rememberEdgeBackdrop`） |
| `PhotoPortraitStage.kt:266` | `PhotoPortraitStage(..., overlay: @Composable BoxScope.() -> Unit = {})` | `overlay: @Composable BoxScope.(PhotoBackdropInfo) -> Unit = {}`（两处调用改 `{ info -> ... }`） |
| `PhotoEdgeBackdrop.kt:66-73` | `EdgeBackdrop(composite, cleanWidthPx, cleanHeightPx)` | 增 `fieldColors: List<ComposeColor>`（该文件 `Color` 已别名导入） |
   - 新增 `data class BuiltEdgeBackdrop(val bitmap: Bitmap, val fieldColors: List<ComposeColor>)`，**可见性写死为公开（不加 `internal` 修饰符）**：`buildEdgeBackdrop` 是公开 `fun`，若返回 `internal` 类型会触发 Kotlin `exposes its internal return type` 编译错误；`ColorField` 只由 `private fun buildColorField` 返回，保持 `private` 即可。全仓调用 `buildEdgeBackdrop` 的地方只有 `rememberEdgeBackdrop` 一处（已 grep 核实）。
| `PhotoEdgeBackdrop.kt:320` | `private fun buildColorField(...): Bitmap` | `private data class ColorField(val bitmap: Bitmap, val palette: IntArray)`；`buildColorField(...): ColorField`（内部 `field.recycle()` 同步改为 `field.bitmap.recycle()`） |
| `LyricsView.kt:74` | `LyricsView(..., longPressSeekEnabled)` | 末尾增 `scrimColor: Color? = null` |
| `KaraokeLyricsView.kt:57` | `KaraokeLyricsView(lyrics, progressMs, isPlaying, modifier)` | 增 `colors: LyricColors? = null`, `shadow: Shadow? = null`, `scrimColor: Color? = null` |
| `KaraokeLyricsView.kt:308` | `KaraokeLineText(..., highlightColor, modifier)` | 增 `shadow: Shadow? = null`（仅底层 `baseColor` Text 加 `style = TextStyle(shadow = shadow)`，顶层 Text 不加） |

### 3.7 页面接线与状态流（文件级）

**通用约定**：
- `LyricsColorResolver.resolveWithScrim(...)` 在 UI 线程同步调用（纯函数、≤768 样本 × 少量候选，`ColorSamples.lumCache` 已预计算样本亮度；开销有界，仅在 samples/palette/needsShadow 变化时重算）；Coil 解码 / `Palette.generate()` / `SampleThumb` 像素拷贝 / `ColorSamples` 网格合成放 `Dispatchers.IO`。
- 颜色过渡（放 `LyricsBackdropSampler.kt`，`animateColorAsState` 包在 `key(resetKey)` 内使换歌时全新组合、不做跨歌插值；`tween` 用 `remember` 固定实例避免重组时换动画实例）：
  ```kotlin
  @Composable
  internal fun rememberAnimatedLyricColors(resetKey: Any?, target: LyricColors): LyricColors = key(resetKey) {
      val spec = remember { tween<Color>(250) }
      LyricColors(
          current = animateColorAsState(target.current, spec, label = "lyricCurrent").value,
          normal  = animateColorAsState(target.normal,  spec, label = "lyricNormal").value,
          dim     = animateColorAsState(target.dim,     spec, label = "lyricDim").value,
          played  = animateColorAsState(target.played,  spec, label = "lyricPlayed").value,
          sung    = animateColorAsState(target.sung,    spec, label = "lyricSung").value,
      )
  }
  ```
  导入 `androidx.compose.animation.animateColorAsState`、`androidx.compose.animation.core.tween`、`androidx.compose.runtime.key`。**换歌**（`resetKey = currentSong?.id` / K 歌 `songKey`）立即跳到新目标色；同一首歌内换背景走 250ms 过渡。只动画 `colors`；`needsShadow` / `scrimColor` 取当前 `resolution` 的值。
- `resolvedLyricsThemeData`（`Theme.kt`，放在 `photoTextShadow` 之后、`object CompactSizes`（`:771`）之前——§7.4 门禁以 `"object CompactSizes {"` 为区间终点）：
  ```kotlin
  @Composable
  internal fun resolvedLyricsThemeData(base: LyricsThemeData, r: LyricResolution): LyricsThemeData {
      val density = LocalDensity.current
      val s = if (r.needsShadow) photoTextShadow(density, 0.50f, offsetYDp = 2.dp, blurDp = 12.dp) else null
      return base.copy(
          currentLine = base.currentLine.copy(color = r.colors.current, shadow = s ?: base.currentLine.shadow),
          normalLine  = base.normalLine.copy(color = r.colors.normal,  shadow = s ?: base.normalLine.shadow),
          dimLine     = base.dimLine.copy(color = r.colors.dim,        shadow = s ?: base.dimLine.shadow),
          playedLine  = base.playedLine.copy(color = r.colors.played,  shadow = s ?: base.playedLine.shadow),
          sungLine    = base.sungLine.copy(color = r.colors.sung,      shadow = s ?: base.sungLine.shadow),
      )
  }
  ```
  普通播放页永不调用它（不包 `LocalLyricsTheme` 覆盖即可）；沉浸用它包 `LyricsView`；写真走 `PhotoLyricsTheme`（写真由 `photoLyricsThemeData` 始终附带三档阴影，不调它）。

**A. 沉浸-封面/黑胶（横屏 `NowPlayingScreen:757` / 竖屏 `PortraitImmersiveLyrics:2445`）**
1. `VinylCover.kt`：
   - `BACKDROP_FALLBACK`（`:158`）保持 `private`（`rememberImmersiveBackdropData`/`loadImmersiveBackdropData` 都放在本文件内）；新增 `internal data class ImmersiveBackdropData(val accent: Color, val samples: ColorSamples)` 与 `@Composable internal fun rememberImmersiveBackdropData(url: String?): ImmersiveBackdropData`。
   - `rememberImmersiveBackdropData` 内：取 `val context = LocalContext.current`；`val cfg = LocalConfiguration.current`（需 `import androidx.compose.ui.platform.LocalConfiguration`）；`val aspect = cfg.screenWidthDp.toFloat() / cfg.screenHeightDp.toFloat().coerceAtLeast(1f)`；`val initial = remember { ImmersiveBackdropData(BACKDROP_FALLBACK, BackgroundStats.singleColor(BACKDROP_FALLBACK, profile = null)) }`（`resolution` 永不为 null）。**状态随 `(url, aspect)` 重置**：`var data by remember(url, aspect) { mutableStateOf(initial) }` + `LaunchedEffect(url, aspect) { if (url.isNullOrBlank()) { data = initial; return@LaunchedEffect }; data = loadImmersiveBackdropData(context, url, aspect) }`（`remember(url, aspect)` 在 key 变化当帧就返回新的 `initial` state，切歌/改方向当帧回 fallback、不沿用上一首；不要用未包 `key` 的 `produceState(initialValue = initial, url, aspect)`，它内部 `remember` 不随 key 重建、会保留旧值）。
   - IO 实现 `private suspend fun loadImmersiveBackdropData(context: Context, url: String, aspect: Float): ImmersiveBackdropData = withContext(Dispatchers.IO) { runCatching { … }.getOrDefault(fallbackData) }`（`fallbackData` 与上面 `initial` 同值）：
     - 请求：Coil 单例 `Coil.imageLoader(context)`，`ImageRequest.Builder(context).data(url).allowHardware(false).size(64, 64)scale(coil.size.Scale.FIT).crossfade(false).build()`（不加 `memoryCachePolicy(DISABLED)`；参数与 `extractAccent` 的 `.size(64)` 一致，正常命中 Coil 内存缓存）。
     - **Coil `Scale.FIT`（显式写出，勿改成 `FILL`）**：`size(64)` 默认就是 `Scale.FIT`（已反编译核对 Coil 2.5.0 `DecodeUtils.computeSizeMultiplier`：`FIT` 用 `min` 缩放比、`FILL` 用 `max`，输出位图都**保持源图宽高比**、不拉伸）；选 `FIT` 解码出的缩略图像素更少（如 16:9 图约 64×36），`srcAspect = thumb.width.toFloat() / thumb.height.toFloat()` 即为真实源图宽高比，再经 `mapThumb` 的 CenterCrop 公式映射屏幕归一化 `(x,y)` 即可与全屏 `ContentScale.Crop` 一致（写进 §7.4 门禁：锁 `scale(coil.size.Scale.FIT)`）（⛔ **落地实现注意**：本仓既有门禁 `NoFocusScaleGateTest` 一刀切禁 `ui/` 目录出现 `.scale(`（误伤 Coil `ImageRequest` 的 `scale`），故代码里写成 `.apply { scale(coil.size.Scale.FIT) }`（无点前缀 `.scale(`），语义与 `.scale(...)` 完全相同；对应门禁字符串写 `scale(coil.size.Scale.FIT)` 并补 `!loadBody.contains(".scale(")` 保证不误写 Modifier 缩放）。
     - 像素与取色：对 `BitmapDrawable` 的 `bitmap` 直接 `SampleThumb.fromBitmap(bitmap)`（只 `getPixels` 拷贝到新 `IntArray`）→ `Palette.from(bitmap).maximumColorCount(12).generate()` 取 `darkMutedSwatch?.rgb ?: mutedSwatch?.rgb ?: dominantSwatch?.rgb`（null ⇒ `BACKDROP_FALLBACK`）→ `Color(0xFF000000.toInt() or (rgb and 0x00FFFFFF))`；`samples = BackgroundStats.immersiveFull(thumb, accent, aspect)`。
     - **⛔ 绝不 `bitmap.recycle()`**：Coil 内存缓存默认开启，`drawable.bitmap` 是缓存共享引用，`recycle()` 会让后续绘制抛 `Canvas: trying to use a recycled bitmap`（原 `extractAccent` 不 recycle 正是此因；只有 `rememberEdgeBackdrop` 那种显式 `memoryCachePolicy(DISABLED)` 的大图才由自己 recycle）。若 `drawable` 非 `BitmapDrawable` 而走了 `drawable.toBitmap(64, 64)`（新建独立位图），只对这份新建副本 `finally { it.recycle() }`；异常统一返回 `fallbackData`。
   - 删除 `rememberCoverAccent` / `extractAccent`；`ImmersiveCoverBackdrop` 签名改 `fun ImmersiveCoverBackdrop(coverCandidates: List<String>, accent: Color, modifier: Modifier = Modifier)`，删掉内部 `val accent = rememberCoverAccent(backdropUrl)`，保留 `val backdropUrl = coverCandidates.firstOrNull()` 与 KDoc，`Box(modifier…background(accent))` 直接用入参 `accent`。
2. 两处屏幕接线（**只在沉浸态解码**，非沉浸传 `url = null`）：
   - 横屏 `NowPlayingScreen`：放在 karaoke（`:266`）、PhonePortrait（`:313`）、`PhotoImmersiveScreen`（`:401`）三个早退**之后**、根 `Box`（`:423`）之前：`val immersiveData = rememberImmersiveBackdropData(if (isImmersiveMode) coverCandidates.firstOrNull() else null)`；`val palette = LocalNasPalette.current`（沉浸态由 `AppRoot.kt:459` 的 `ForceDarkPalette` 提供 Dark）；`val resolution = remember(immersiveData.samples, palette) { LyricsColorResolver.resolveWithScrim(immersiveData.samples, palette, LyricsPageKind.IMMERSIVE) }`；`val colors = rememberAnimatedLyricColors(currentSong?.id, resolution.colors)`；`val baseLyricsTheme = LocalLyricsTheme.current`；`val theme = resolvedLyricsThemeData(baseLyricsTheme, resolution.copy(colors = colors))`（纯 `copy` 极轻，直接调用保证 `LocalDensity` 变化也生效）。
     - `:439` `ImmersiveCoverBackdrop(coverCandidates = coverCandidates, accent = immersiveData.accent, modifier = …)`；
     - ⚠️ **不得改动 `:737` 的注释文本 `// 歌词内容区域…`、`:738` `Box` 的 `.weight(1f)`、`:743` 的 `if (currentSong?.networkSource?.isRadioSong() == true)` 顺序，也不得把 `:757` 的 `LyricsView` 参数顺序改乱**（`NowPlayingLandscapeGateTest.kt:116` 用**未剥注释**的原文 `"// 歌词内容区域"` 到 `"if (currentSong?.networkSource?.isRadioSong() == true)"` 切片断言含 `.weight(1f)`；`NowPlayingGestureQuickSelectGateTest.kt:33` 剥注释后用 `substringAfter("onSeekToLine = onSeek,").substringBefore("fadeMaskColor = if (isImmersiveMode)")` 断言中间含 `longPressSeekEnabled = true`）。`:757` 的 `LyricsView` 保持原参数位置，在末尾 `modifier` 之后加一行 `scrimColor = if (isImmersiveMode) resolution.scrimColor else null,`，并在 `LyricsView(...)` 外层包 `CompositionLocalProvider(LocalLyricsTheme provides if (isImmersiveMode) theme else LocalLyricsTheme.current) { LyricsView(...) }`（`NowPlayingScreen` 需导入 `androidx.compose.runtime.CompositionLocalProvider`、`com.nasmusic.tv.ui.theme.LocalLyricsTheme`、`com.nasmusic.tv.ui.theme.LocalNasPalette`、`LyricsColorResolver`/`LyricsPageKind` 与 `rememberImmersiveBackdropData`/`rememberAnimatedLyricColors`/`resolvedLyricsThemeData` 等符号——目前 `NowPlayingScreen.kt` 没有导入 `CompositionLocalProvider`/`LocalLyricsTheme`/`LocalNasPalette`）。
   - 竖屏 `PortraitImmersiveLyrics`：放在 `if (coverStyle == PHOTO) { ...; return }`（`:2291-2346`）之后的非写真分支（`:2348` 根 `Box` 之前）：`val data = rememberImmersiveBackdropData(coverCandidates.firstOrNull())`，同样算 `resolution`/`colors`/`theme`；`ImmersiveCoverBackdrop`（`:2354`）传 `accent = data.accent`；`:2445` 的 `LyricsView` 外包 `CompositionLocalProvider(LocalLyricsTheme provides theme)` 并在末尾传 `scrimColor = resolution.scrimColor`（保持 `:2445` 原有参数顺序不动）；`isRadio` 分支不出歌词，无需用 resolution。
   - ⚠️ **既有门禁联动**：`TvNowPlayingFeedbackGateTest.kt:83` 的 `region(vinyl, "fun ImmersiveCoverBackdrop(", "private fun rememberCoverAccent(")` 以 `rememberCoverAccent` 作终点。**统一文件内顺序**：`ImmersiveCoverBackdrop`（`:223` 原位）→ `rememberImmersiveBackdropData`（放原 `rememberCoverAccent` 位置，写成 `@Composable\ninternal fun rememberImmersiveBackdropData(`）→ `loadImmersiveBackdropData`（放其后）。同提交内把 `:83` 终点改为 `"internal fun rememberImmersiveBackdropData("`：剥注释+压空白后字符串就是 `internal fun rememberImmersiveBackdropData(`，区间正好只含 `ImmersiveCoverBackdrop` 本体。**不要**为过测试保留死函数，也**不要**把终点指向 `loadImmersiveBackdropData` 而把 `rememberImmersiveBackdropData` 放在后面（否则 region 会把采样 Composable 也包进去，虽当前断言只查 `SDK_INT`/`rememberBlurredCoverBitmap` 仍过，但区间语义变脏）。

**B. 写真（横屏 `PhotoImmersiveScreen:877` / 竖屏 `PortraitImmersiveLyrics` 照片分支 `:2327`）**
1. `PhotoEdgeBackdrop.kt`（**v1.5 漏写返回类型联动，按 v1.5 原样改 `buildColorField` 会直接编译失败**）：
   - `EdgeBackdrop`（`:66-73`）加第 4 个字段 `val fieldColors: List<ComposeColor>`（**必须写 `ComposeColor` 别名**：本文件 `:8` 已有 `import android.graphics.Color`，直接写 `List<Color>` 会解析成 `android.graphics.Color` 导致类型不匹配）；`buildEdgeBackdrop`（`:121-221`）返回类型由 `Bitmap` 改为 `BuiltEdgeBackdrop`；新增 `data class BuiltEdgeBackdrop(val bitmap: Bitmap, val fieldColors: List<ComposeColor>)`，**可见性写死为公开（不加 `internal` 修饰符）**——`buildEdgeBackdrop`（`:121`）是公开 `fun`，public 函数返回 `internal` 类型会触发 Kotlin `exposes its internal return type` 编译错误（与 §3.6 API 变更表同一口径，⛔ 不要再写「公开或 internal 均可」）；`ColorField` 只由 `private fun buildColorField`（`:320`）返回，保持 `private` 即可；`EdgeBackdrop` 本身是 public，其 `List<ComposeColor>` 字段无可见性问题。全仓调用 `buildEdgeBackdrop` 的地方只有 `rememberEdgeBackdrop`（`:289`）一处（已 grep 核实）。
   - `buildColorField`（`:320`）返回类型改为 `ColorField`：新增 `private data class ColorField(val bitmap: Bitmap, val palette: IntArray)`；函数末尾 `return ColorField(field, palette)`（`palette` 即 `:333` 的 `IntArray(6)`，`sample.recycle()`（`:334`）照常）。
   - **`buildEdgeBackdrop` 内部必须同步改的 6 处**（漏一处就编译不过）：
     - 函数开头声明 `var palette: IntArray? = null`；
     - 横屏 `:152-154`：`val field = buildColorField(...)`；`palette = field.palette`；`canvas.drawBitmap(field.bitmap, null, Rect(anchor, 0, targetW, targetH), paint)`；`field.bitmap.recycle()`；
     - 竖屏 `:182-184`：同样 `palette = field.palette`、`canvas.drawBitmap(field.bitmap, …)`、`field.bitmap.recycle()`（注意 `canvas.drawBitmap` 收的是 `Bitmap`，不能直接传 `ColorField`）；
     - 末尾 `:220` `return out` 改为 `return BuiltEdgeBackdrop(bitmap = out, fieldColors = requireNotNull(palette).map { ComposeColor(0xFF000000.toInt() or (it and 0x00FFFFFF)) })`（横/竖 `if/else` 两分支都会调用一次 `buildColorField` 给 `palette` 赋值，故 `palette` 必非 null；用 `requireNotNull` 而非 `IntArray(0)` 兜底，杜绝「万一返回 0 个颜色导致 `photoField` 的 `fieldColors.size == 6` require 崩溃」；同时强制 alpha=1，防像素高位非 FF 让 `ColorSample` 的 `require(alpha==1f)` 抛异常）。
   - `rememberEdgeBackdrop`（`:289-303`）改为 `val built = buildEdgeBackdrop(...)`，用 `built.bitmap.asImageBitmap()` 作 `composite`、`built.fieldColors` 作 `fieldColors` 构造 `EdgeBackdrop(composite = …, cleanWidthPx = cleanWidthPx, cleanHeightPx = cleanHeightPx, fieldColors = built.fieldColors)` 并放入 `edgeBackdropCache`；这些都在 `try { … } finally { if (!src.isRecycled) src.recycle() }` 的 `try` 块内完成，符合「在 `src.recycle()` 前取出」。
   - ⚠️ **导入与写法统一**：该文件现有 `import android.graphics.Color`（`:8`，绘图常量用），新增 `import androidx.compose.ui.graphics.Color as ComposeColor`（放在现有 `import androidx.compose.ui.graphics.ImageBitmap` 旁）；`EdgeBackdrop.fieldColors`、`BuiltEdgeBackdrop.fieldColors` 及函数内 `ComposeColor(0xFF000000.toInt() or ...)` **一律写 `ComposeColor`**，不改 `android.graphics.Color` 的任何引用（最小 diff）。
2. `PhotoPortraitStage.kt`：
   - `STAGE_FALLBACK`（`:84`）由 `private val` 改为 **`internal val`**（供 `LyricsBackdropSampler` 默认参数/测试引用；`PhotoEdgeExtension` 同文件仍直接用）。
   - 新增 `data class PhotoBackdropInfo(val hasPhoto: Boolean, val fieldColors: List<Color>?, val orientation: PhotoOrientation, val screenWidthPx: Int, val screenHeightPx: Int, val cleanWidthPx: Int, val cleanHeightPx: Int, val fallbackColor: Color)`（Compose `Color`，本文件已导入 `androidx.compose.ui.graphics.Color`）。
   - **把 `rememberEdgeBackdrop` 上提**：`PhotoPortraitStage` 根 `Box`（`:308`）改为 `BoxWithConstraints`（**`modifier = modifier…` 整条修饰链原样不动**：`fillMaxSize().focusRequester(...).onFocusChanged(...).clickable(...).onPreviewKeyEvent(...).pointerInput(...)` 全部保留，`PhotoStageSingleFocusTargetGateTest` 与 `ImmersiveFocusRetryAndHeroPlayGateTest` 依赖它们）；在 `BoxWithConstraints` 内容 lambda 首行算 `val widthPx = with(density) { maxWidth.toPx() }.toInt().coerceAtLeast(1)`、`val heightPx = with(density) { maxHeight.toPx() }.toInt().coerceAtLeast(1)`、`val isTv = LocalUiMode.current == UiMode.TV`（`BoxWithConstraints`/`LocalUiMode`/`UiMode`/`density` 均已导入，`density` 是 `:288` 外层 val，闭包可直接捕获）。
   - 根层调用 `val edge = rememberEdgeBackdrop(url = visiblePhoto?.url, screenWpx = widthPx, screenHpx = heightPx, orientation = orientation, edgeFraction = edgeFraction, isTv = isTv, pxPerDp = density.density)`（只在 `visiblePhoto != null` 时有图；`url == null` 时 `rememberEdgeBackdrop` 内部返回 null）。注意根层 `rememberEdgeBackdrop` 的 `pxPerDp` 用外层 `density.density`；`PhotoEdgeExtension` 改签名 `fun PhotoEdgeExtension(photo: ArtistPhoto?, orientation: PhotoOrientation, edgeFraction: Float, modifier: Modifier = Modifier, edge: EdgeBackdrop? = null)`（`photo` 保留兼容签名、内部不再用可加 `_ = photo` 或省略不报错——Kotlin 未使用参数不报错），内部删除 `url`/`horizontal`/`isTv`/`density`/`BoxWithConstraints`/`widthPx`/`heightPx`/`rememberEdgeBackdrop`，只保留外层 `Box(modifier = modifier.fillMaxSize())` + `STAGE_FALLBACK` 底 + `if (edge != null) Image(bitmap = edge.composite, …)`。`:362` 调用处传 `edge = edge`。
   - `info = PhotoBackdropInfo(hasPhoto = visiblePhoto != null, fieldColors = edge?.fieldColors, orientation = orientation, screenWidthPx = widthPx, screenHeightPx = heightPx, cleanWidthPx = edge?.cleanWidthPx ?: if (orientation == PhotoOrientation.Horizontal) (widthPx * edgeFraction).toInt().coerceAtLeast(1) else widthPx, cleanHeightPx = edge?.cleanHeightPx ?: if (orientation == PhotoOrientation.Horizontal) heightPx else (heightPx * edgeFraction).toInt().coerceAtLeast(1), fallbackColor = if (visiblePhoto == null) Color.Black else STAGE_FALLBACK)`（`edge == null` 的降级尺寸只缩清晰方向：横屏只缩宽、竖屏只缩高）。
   - `overlay` 签名改成 `overlay: @Composable BoxScope.(PhotoBackdropInfo) -> Unit = {}`，在根 `BoxWithConstraints` 的末尾（`when { … }` 之后）调 `overlay(info)`——`BoxWithConstraintsScope` 继承自 `BoxScope`（已反编译核对 foundation-layout 1.6.1），可直接把 `this` 当 `BoxScope` 调 `overlay(info)`，无需强转。⚠️ **注意 `PhotoPortraitStage` 默认参数 `= {}`**：源码里仍写 `overlay: @Composable BoxScope.(PhotoBackdropInfo) -> Unit = {}`，不含 `accent =`。
3. `LyricsBackdropSampler.kt` 新增 `@Composable internal fun rememberPhotoLyricsResolution(info: PhotoBackdropInfo): LyricResolution`（同步纯计算，无需 IO）：
   ```kotlin
   val palette = LocalNasPalette.current
   return remember(info, palette) {
       val profile = if (info.orientation == PhotoOrientation.Horizontal)
           PhotoProfile(horizontal = true, anchorFraction = (info.cleanWidthPx.toFloat() / info.screenWidthPx).coerceIn(0.05f, 0.95f))
       else
           PhotoProfile(horizontal = false, anchorFraction = (info.cleanHeightPx.toFloat() / info.screenHeightPx).coerceIn(0.05f, 0.95f))
       val samples = when {
           !info.hasPhoto -> BackgroundStats.singleColor(Color.Black, profile = null)
           info.fieldColors != null -> BackgroundStats.photoField(info.fieldColors, profile)
           else -> BackgroundStats.singleColor(info.fallbackColor, profile)
       }
       LyricsColorResolver.resolveWithScrim(samples, palette, LyricsPageKind.PHOTO)
   }
   ```
4. 两处 `PhotoPortraitStage(...) { info -> ... }`（横屏 `NowPlayingScreen.kt:841` / 竖屏 `:2293`；overlay lambda 体分别从 `:851` / `:2303` 起，其内 `if (isRadio)` 在 `:859` / `:2311`）：`rememberPhotoLyricsResolution(info)` 与 `rememberAnimatedLyricColors` **统一放在 overlay lambda 顶层（`if (isRadio)` 判断之前的无条件位置）调用**（不在 `else` 分支里条件调用，彻底符合 Compose 组合规则，不依赖 `isRadio` 运行期不变的前提）：
   - **统一放在 overlay lambda 顶层（`val BoxScope.(PhotoBackdropInfo).() -> Unit` 体内、`if (isRadio)` 之前）无条件调用**：`val resolution = rememberPhotoLyricsResolution(info)`；`val colors = rememberAnimatedLyricColors(currentSong?.id, resolution.colors)`；`val photoThemeRes = resolution.copy(colors = colors)`（`currentSong` 与 `PhotoPortraitStage` 的两处调用所在函数——`PhotoImmersiveScreen` 与 `PortraitImmersiveLyrics`——签名里都有 `currentSong`，已核对 `:824`、`:2265`）。
   - 非电台分支改为：`PhotoLyricsTheme(quality = currentPhoto?.quality ?: PhotoQuality.HIGH, resolution = photoThemeRes) { LyricsView(... 原参数顺序不动 ..., scrimColor = resolution.scrimColor) }`（删掉旧 `accent = PhotoAccent,` 一行；`PhotoLyricsWordGateTest` 查的 `highlightMode = highlightMode` 在 `:880`/`:2330` 原样保留，计数仍 ≥2）。
   - `PhotoLyricsTheme`（`PhotoPortraitStage.kt:214-233`）签名改 `fun PhotoLyricsTheme(quality: PhotoQuality, resolution: LyricResolution, content: @Composable () -> Unit)`：内部 `val base = photoLyricsThemeData(accent = PhotoAccent, lowQualityBackdrop = quality == PhotoQuality.LOW)`（`photoLyricsThemeData` 已按 §4-2 用局部 `val currentLine`/`dimLine` 补齐 `playedLine` / `sungLine` 与三档阴影），`val theme = base.copy(currentLine = base.currentLine.copy(color = resolution.colors.current), normalLine = base.normalLine.copy(color = resolution.colors.normal), dimLine = base.dimLine.copy(color = resolution.colors.dim), playedLine = base.playedLine.copy(color = resolution.colors.played), sungLine = base.sungLine.copy(color = resolution.colors.sung))`；**删除** `val palette = LocalNasPalette.current`、`val lyricsPalette = remember(...)`（`:223-226`）与 `LocalNasPalette provides lyricsPalette`（`:229`），只保留 `CompositionLocalProvider(LocalLyricsTheme provides theme) { content() }`；同步更新 `:195-212` KDoc（去掉「P0 兼容层」过时描述，避免源码注释误导后人；门禁均剥注释扫描）。`PhotoPortraitStage.kt` 顶部未再使用的 `LocalNasPalette`、`remember`（若 `remember` 在文件别处还用于 `:166/:281` 等则保留 `remember`；`LocalNasPalette` 删除覆盖后无其他使用则删 import）和 `photoSungColor` 按需清理 import（不清理会有 unused import warning，lint 只报 warning 不 fail，但保持整洁）。
   - **逐字双层 Text 的阴影只加在底层**（原因见 §3.7 C5）：`LyricsView` 逐字分支传 `shadow = LocalLyricsTheme.current.currentLine.shadow`（当前行阴影），`highlightColor = LocalLyricsTheme.current.sungLine.color`（只取已唱色，不给覆盖层再加一层阴影）。这样整行底层只有一份阴影，`sungLine`/`currentLine` 的阴影规格是否相同都不影响画面。
5. 无图 (`!hasPhoto`) → 单色黑样本；`fieldColors == null && hasPhoto` → `fallbackColor` 单色 + 标称剖面。

**C. K 歌页（`KaraokePlaybackScreen` → `KaraokeLyricsView`）**
1. `band` 的精确几何与 scrim 位置（v1.5 写法有两个真实偏差：① 歌词容器 Box 位于 `padding(FlatSpace.s6)` 的前景 Column 内，歌词框左右各有 `s6` 内缩，但歌词本身在容器内还横向 padding `s8`；统计目标是**歌词文字实际覆盖的横向跨度**——把歌词框整个宽度当采样矩形会让左右两侧空白稀释歌词区对比；② scrim 若既在 `KaraokeLyricsView` 内铺、又在页面铺会叠两层 0.22）：
   - **统一口径（唯一选定，不要换到 `KaraokeLyricsView` 内部）**：采样与局部 scrim 都作用于同一个矩形——外层 `:401` 容器 Box 整体，采样矩形与 scrim 铺设矩形 100% 重合，进度细线也受同一层蒙层保护且不叠两层。具体选定：**矩形 = 外层歌词容器 `:401` Box 整体**（作 `band` 与 scrim 铺设矩形，100% 重合；左右相对文字仅差 `s8` 内边距，对 128 点统计影响小），**`KaraokeLyricsView` 传 `scrimColor = null` 不铺第二层**；`:401` 容器 Box 的子节点顺序固定为：① `if (scrim != null) Box(Modifier.matchParentSize().background(scrim.copy(alpha = 0.22f)))`（第一个子节点铺满整个 Box）→ ② `KaraokeLyricsView(...)` → ③ `KaraokeProgressLine(...)`（后两个画在 scrim 之上，进度细线也受同一层蒙层保护）。
   - **屏幕归一化坐标计算（写死）**：不能用 `boundsInParent()`（它的原点是父 Column，不是屏幕左上）；统一用 `androidx.compose.ui.layout.boundsInRoot` 与 `positionInRoot`（均来自 `import androidx.compose.ui.layout.boundsInRoot`、`import androidx.compose.ui.layout.positionInRoot`、`import androidx.compose.ui.layout.onGloballyPositioned`）：
     - 根 `Box`（`:193`，`.fillMaxSize().background(Color(0xFF1A1A2E))`，与全屏背景图同一全屏画布）挂 `.onGloballyPositioned { coords -> val r = coords.boundsInRoot(); rootRect = r }`；
     - 歌词容器 `:401` Box 挂 `.onGloballyPositioned { coords -> val b = coords.boundsInRoot(); boxRect = b }`（**保留原 `:401` 外层 Box 的 `Modifier.fillMaxWidth()` 并删去 `.background(Color(0x66000000), FlatShape.md)`**；若 `band` 与 scrim 都以该 Box 为准，修饰顺序就是原样 `Modifier.fillMaxWidth().onGloballyPositioned { ... }`）；
     - 归一化：`w = rootRect.width, h = rootRect.height`；若 `w <= 0f || h <= 0f` 保持 `band = NormRect(0f, 0f, 0f, 0f)`（未测量）；否则 `band = NormRect((boxRect.left - rootRect.left) / w, (boxRect.top - rootRect.top) / h, (boxRect.right - rootRect.left) / w, (boxRect.bottom - rootRect.top) / h)`，再逐分量 `.coerceIn(0f, 1f)`，并保证 `left < right && top < bottom` 才算已测量（`boxRect` 与 `rootRect` 的 `boundsInRoot()` 原点同为 Compose 根布局左上；页面全屏、系统状态栏隐藏时 `rootRect.top` 即窗口顶，分子分母相减后窗口偏移抵消）。
     - 另记 `rootSize = rootRect.size`（`androidx.compose.ui.unit.IntSize` 为整数像素，用 `IntSize(rootRect.width.toInt(), rootRect.height.toInt())`）传给采样钩子与缓存 key。
2. `LyricsBackdropSampler.kt` 新增：
   ```kotlin
   internal data class KaraokeLyricsStyle(val colors: LyricColors, val shadow: Shadow?, val scrimColor: Color?)
   @Composable internal fun rememberKaraokeLyricsStyle(
       songKey: Any?, bgUrl: String?, rootSize: IntSize, band: NormRect,
   ): KaraokeLyricsStyle?
   ```
   - 参数有效性：`band.left >= band.right || band.top >= band.bottom || rootSize.width <= 0 || rootSize.height <= 0` 视为未测量。所有 `remember`/`LaunchedEffect`/`animateColorAsState` **必须在 early return 之前无条件调用**。
   - **状态与触发**：`var samples by remember(songKey) { mutableStateOf<ColorSamples?>(null) }`（换歌立即清空）与 `var last by remember(songKey) { mutableStateOf<KaraokeLyricsStyle?>(null) }`（用 `mutableStateOf` + `by` 或 `last.value`，写 `by` 更直观；下文统一写 `var last by remember(songKey) { mutableStateOf<KaraokeLyricsStyle?>(null) }`）；`LaunchedEffect(songKey, bgUrl, rootSize, band)`：若 `bgUrl.isNullOrBlank()` → `samples = null; last = null; return@LaunchedEffect`；若未测量 → `return@LaunchedEffect`（保留同歌旧 samples 或 null）；否则启动 IO：`val loaded = withContext(Dispatchers.IO) { loadKaraokeSamples(context, bgUrl, rootSize, band) }`，若 `loaded != null` 则 `samples = loaded`（解码失败返回 null 时保留当前 `samples` 不动，同歌内不闪）。
   - `loadKaraokeSamples`（`private suspend fun`，`Dispatchers.IO` + `runCatching`）：先查 `KaraokeSampleCache`（`private object KaraokeSampleCache { val cache = android.util.LruCache<String, ColorSamples>(8) }`，key = `"$bgUrl|${rootSize.width}x${rootSize.height}|${band.left},${band.top},${band.right},${band.bottom}"`）；未命中 → Coil `Coil.imageLoader(context).execute(ImageRequest.Builder(context).data(bgUrl).allowHardware(false).size(64, 64)scale(coil.size.Scale.FIT).crossfade(false).build())`，从 `BitmapDrawable.bitmap` 或 `drawable.toBitmap(64, 64)` 得 `thumb = SampleThumb.fromBitmap(...)`（非 BitmapDrawable 副本用完 recycle，**缓存位图绝不 recycle**），`aspect = rootSize.width.toFloat() / rootSize.height.toFloat()`，`cs = BackgroundStats.karaokeBand(thumb, aspect, band)` → 入 LRU 缓存返回；失败返回 null。
   - 下面代码块中的 `resolution` 用 `LyricsColorResolver.resolveWithScrim`（其 `needsShadow`/`needsScrim` 只看 `normal`/`sung`）。
   - **状态与动画（直接按此结构写，所有 `remember`/`LaunchedEffect`/`SideEffect` 无条件调用，再 early return）**：
     ```kotlin
     val palette = LocalNasPalette.current
     val density = LocalDensity.current
     val fallbackColors = remember(palette) {
         LyricColors(current = palette.primary, normal = Color.White,
             dim = palette.textSecondary, played = palette.textSecondary, sung = palette.karaokeHighlight)
     }
     val resolution = remember(samples, palette) {
         samples?.let { LyricsColorResolver.resolveWithScrim(it, palette, LyricsPageKind.KARAOKE) }
     }
     val target = resolution?.colors ?: last?.colors ?: fallbackColors
     val colors = rememberAnimatedLyricColors(songKey, target)
     val shadow = if (resolution?.needsShadow == true) photoTextShadow(density, 0.50f, 2.dp, 12.dp) else null
     val committed = if (resolution != null && !bgUrl.isNullOrBlank())
         KaraokeLyricsStyle(colors = colors, shadow = shadow, scrimColor = resolution.scrimColor) else null
     SideEffect { if (committed != null) last = committed }
     if (bgUrl.isNullOrBlank()) return null
     return committed ?: last
     ```
     （`committed` 用的是动画中的 `colors`；`last` 缓存最近一次非 null 的完整 style，供同歌内新样本尚未算出的瞬间兜底；因 `rememberAnimatedLyricColors` 内部 `key(songKey)`，换歌当帧 `last` 也被 `remember(songKey)` 清成 null，`committed` 为 null ⇒ 直接返回 null，立即回到默认白/黄而不沿用上一首。`LaunchedEffect` 内给 `samples` 赋值与 `SideEffect` 写 `last` 写相同值时 `mutableStateOf` 结构相等策略会跳过重触发，不会死循环。）
   - 上述流程保证：`songKey` 变化当帧 `samples` 与 `last` 都被 `remember(songKey)` 重建为 null → `committed` 为 null ⇒ 函数返回 `null`（回默认白/黄，立即切换不沿用上一首）；`bgUrl` 为 null/空串 ⇒ 直接返回 `null`；同歌换 `bgUrl` 时若新样本尚未算出（`resolution == null`），返回 `last`（首次加载中 `last` 为 null ⇒ 返回 `null` 走默认白/黄；同歌轮播换图时 `last` 非空 ⇒ 返回上一张已解析样式直到新样本算出，新样式 250ms 过渡，不闪白）。
3. 传参（`:406` 的 `KaraokeLyricsView` 调用）：`KaraokeLyricsView(lyrics = …, progressMs = …, isPlaying = …, modifier = …, colors = style?.colors, shadow = style?.shadow, scrimColor = null)`（**页面层 scrimColor 恒传 null**）；在 `:401` 容器 Box 内、`KaraokeLyricsView` 之前加：`val scrim = style?.scrimColor; if (scrim != null) { Box(Modifier.matchParentSize().background(scrim.copy(alpha = 0.22f))) }`（注意此处不能放 `@Composable` 局部 val 声明后接语句在 Box content 以外——直接在 Box content lambda 内声明 val 合法）。
4. `KaraokeLyricsView` / `KaraokeLyricsViewInner`（`KaraokeLyricsView.kt:57/:81`）均增默认参数 `colors: LyricColors? = null, shadow: Shadow? = null, scrimColor: Color? = null`；`KaraokeLyricsView` 在 `LocalPhoneCompact` 两个分支调用 `KaraokeLyricsViewInner`（`:72`、`:75`）时把三个新参数一并透传（**统一用具名写法**：在原位置参数 `modifier` 后写 `, colors = colors, shadow = shadow, scrimColor = scrimColor`，与 §7.4 `occurrences(..., "scrimColor = scrimColor") == 2` 门禁一致）。两个 `KaraokeLineText` 调用点（`:157`、`:175`）传 `baseColor = colors?.normal ?: Color.White`、`highlightColor = colors?.sung`（为 null 时保持参数默认值 `null` → 函数内部回退 `NasMusicColors.KaraokeHighlight`）、`shadow = shadow`。`KaraokeLyricsViewInner` 非空歌词分支用 `Box(modifier = modifier)` 包住原 `Column(Modifier.fillMaxWidth().padding(horizontal = FlatSpace.s8), horizontalAlignment = Alignment.Start)`（把原 Column 上的 `modifier` 移到外层 Box，Column 自身只保留 `Modifier.fillMaxWidth().padding(horizontal = FlatSpace.s8)`，防止 `modifier` 被应用两次）；空歌词 early return 分支的 Column 保持 `modifier = modifier` 不动（`scrimColor` 只在外层非空 Box 的第一个子节点铺 `Box(Modifier.matchParentSize().background(scrimColor.copy(alpha = 0.22f)))`；页面恒传 `scrimColor = null`，不影响空歌词表现，也避免在 `return` 前重复处理）。
5. `KaraokeLineText(..., shadow: Shadow? = null)`（`:308`，默认参数写在 `modifier` 之后）：只在**底层 `baseColor` Text** 加 `style = TextStyle(shadow = shadow)`（`import androidx.compose.ui.text.TextStyle`；保留 `fontSize`、`fontWeight = FontWeight.Bold`、`textAlign`、`color = baseColor` 参数不变），**顶层 `highlightColor` Text 不加 `style`**（原因见 §3.4：避免覆盖区阴影画两遍）。
   - `KaraokeProgressLine`（`:618-650`）：结构保持一条 2dp 轨道 + 纯色 `Primary` 填充，**本期代码不改它的颜色与参数签名**（轨道色 `NasMusicColors.Hairline` 在暗底可见，在铺浅色 scrim 的极端场景可能偏弱——列入 §8.2 真机目视复核项；若所有者验收反馈看不清，后续单独小改再加 `trackColor` 可选参数，本期实施者不要顺手加参数或加第二条轨道）。⚠️ 顺带注意 `:641` 的注释「渐变进度填充」与 `:399` 一样是**过时描述**（实际 `:647` 是纯色 `NasMusicColors.Primary`），改注释即可、不改代码。

**D. 普通播放页 / 非沉浸竖屏（`NowPlayingPortrait:2155`）**
- 不提供 `LocalLyricsTheme` 覆盖：`lyricsThemeData(palette)`（`Theme.kt:677-693`）按 §4-2 写好的「局部 `val currentLine`/`normalLine`/`dimLine` + `return LyricsThemeData(...)`」改造（`currentLine` 保持 `palette.primary`、`normalLine` 保持 `palette.textPrimary`、`dimLine` 保持 `palette.textSecondary`，`playedLine = dimLine.copy(color = palette.textSecondary.copy(alpha = 0.45f))`、`sungLine = currentLine.copy(color = palette.karaokeHighlight)`；注意**必须先提局部 `val`**，在 `LyricsThemeData(...)` 命名实参里直接引用 `dimLine`/`currentLine` 编译不过；`.copy` 只覆盖 `color`、保留各自 `fontSize`/`fontWeight`）。
  - **字号行为说明（重要）**：`lyricsThemeData`（`Theme.kt:677`）是**非 Composable 纯函数**，其 `currentLine.fontSize` 用的是**常量** `FontSize.DisplayLarge` = **41.sp**（`Theme.kt:424`，**不按设备分档**；TV 的 47.sp 是 `DisplayLargeTv`（`:425`），只有 Composable 的 `FontSize.displayLarge()`——`photoLyricsThemeData` 用的正是它——才按设备取 41/47），但 `LyricsView` 原本就在 `Text(..., fontSize = fontSize, style = …)` 传了显式 `fontSize`（40/28/22sp × `fontSizeMultiplier`），按 tv-material `Text` 字节码 `merge` 顺序，`Text` 显式参数 `fontSize` 覆盖 `style` 里的 `fontSize`（`merge-Z1GrekI$default` 中 `fontSize` 位未置默认值 1，传的就是调用方的 `fontSize`）⇒ 显式 `fontSize` 依然生效，普通页字号与现状一致（§7.4 也按此锁 `fontSize = fontSize` 保留）。
- `LyricsView`（`LyricsView.kt`）具体改法：
  - 导入：`import androidx.compose.ui.text.TextStyle`（替代 `LocalTextStyle`；不需要导入 `androidx.tv.material3.LocalTextStyle`）。把 `:348-354` 的 `val textColor = when { … }` 替换为：
    `val roleStyle = when { isSeekTarget || isCurrent -> LocalLyricsTheme.current.currentLine; played -> LocalLyricsTheme.current.playedLine; near -> LocalLyricsTheme.current.normalLine; else -> LocalLyricsTheme.current.dimLine }`；`val textColor = roleStyle.color`（`played` 在 `near` 之前的分支顺序必须保持：原代码是 `isSeekTarget -> Primary; isCurrent -> Primary; played -> …; near -> …; else -> …`，写成 `isSeekTarget || isCurrent` 合并分支排在 `played` 前面，逻辑完全等价；切勿把 `near` 放到 `played` 前面，否则已播放的相邻行会被判成 `near`）。
  - `:389` `Text` 加 `style = TextStyle(shadow = roleStyle.shadow)`（写在 `fontSize = fontSize,` 之后即可），其余 `color = textColor`、`fontSize = fontSize`、`textAlign`、`modifier` 不动。
  - 逐字分支 `:375` 的 `KaraokeLineText`：把 `baseColor = textColor` 保持（当 `isCurrent` 时 `textColor == currentLine.color`），显式加 `highlightColor = LocalLyricsTheme.current.sungLine.color` 与 `shadow = roleStyle.shadow`（`isCurrent` 分支 `roleStyle` 即 `currentLine`），`fontSize`/`textAlign`/`modifier` 原样不动。注意：普通播放页逐字模式的 `highlightColor` 由「不传（默认 `NasMusicColors.KaraokeHighlight`）」变为显式传 `LocalLyricsTheme.current.sungLine.color`（= `lyricsThemeData(palette).sungLine.color` = `palette.karaokeHighlight`）。`NasMusicColors.KaraokeHighlight` 本身就是 `LocalNasPalette.current.karaokeHighlight`（已核对 `NasMusicColors` 定义，非固定黄常量），二者在深色 `ForceDarkPalette` 与浅色主题下都读同一个 `palette.karaokeHighlight` ⇒ 普通页表现逐项不变；而沉浸页 `ForceDarkPalette` 下也等于 `karaokeHighlight`，写真/解析页则正确读到 `resolution.colors.sung`。
  - `:293` `val seekLineColor = LocalLyricsTheme.current.currentLine.color`、`:426` `color = LocalLyricsTheme.current.currentLine.color`（`:427` `style = LocalLyricsTheme.current.normalLine` **保持原样不动**（它本身会读 `normalLine` 的阴影，无需额外包 `TextStyle(...)`，包了就丢掉 `normalLine` 的字体样式）；`:431` `NasMusicColors.Surface` 不动）。改完整个 `LyricsView.kt` 不含 `NasMusicColors.Primary`（原 4 处：`:293`、`:349`、`:350`、`:426` 全部替换，`TextSecondary` 在 `:126/:132` 保留）。
- `LyricsView`（`:74`）与 `private fun LyricsViewInner`（`:103`）末尾均增 `scrimColor: Color? = null`（放在 `longPressSeekEnabled` 之后，加逗号）；`LyricsView` 的两个 `LyricsViewInner(...)` 调用（`:94`、`:97`）保留原 9 个位置参数不动，末尾统一追加 **`, scrimColor = scrimColor`**（参数列表最后一个实参用具名形式合法，且与 §7.4 `occurrences(flatLy, "scrimColor = scrimColor") == 2` 门禁一致）。在 `LyricsViewInner` **非空歌词分支**的根 `Box`（`:294`）内、`LazyColumn`（`:328`）之前铺 `if (scrimColor != null) { Box(Modifier.matchParentSize().background(scrimColor.copy(alpha = 0.22f))) }`（不随列表滚动；**空歌词 early return 分支一律不铺**，与 §3.7 门禁说明一致，保持空歌词提示原有底色行为）。

### 3.8 线程、缓存、性能与失败语义

- **线程**：仅 `Dispatchers.IO` 做 Coil 解码 / `Palette` / `SampleThumb` / `ColorSamples`；`resolve` / `resolveWithScrim` 同步在 `remember(samples, palette)`。严禁主线程 `Bitmap.getPixels` / `Palette.generate` / 解码。
- **触发粒度**：沉浸 `key(url, aspect)`；K 歌 `key(songKey, bgUrl, rootSize, band)`；写真 `remember(info, palette)`（`PhotoBackdropInfo` 是 data class，值不变不重算）。**不要**把 `progressMs` / `lyricTickMs` 当任何新 composable 的 key；不每帧/每秒重算。
- **缓存**：K 歌 `LruCache<String, ColorSamples>(8)`（key 含 url+rootSize+band；只缓存样本，不缓存 `LyricResolution`，避免 palette 换主题错用）；`EdgeBackdrop` 既有 `LruCache(2)` 自动随 `EdgeBackdrop` 数据类带上 `fieldColors`（纯 Compose `Color` 列表，不占位图内存）；沉浸切歌 Coil 请求次数与现状一致（原来 `rememberCoverAccent` 一次 `size(64)`，改为一次 `size(64,64).scale(Scale.FIT)`；Coil 的 `size(64)` 内部即 `size(64,64)` 且默认 `scale` 为 `Scale.FIT`，二者 `Size`/`Scale` 完全相同 ⇒ **内存缓存 key 不变**，可直接复用现有缓存，不增加解码次数）；不把 `SampleThumb`/`ColorSamples` 放进 CompositionLocal。所有 Coil 内存缓存位图绝不 `recycle()`。
- **`LocalLyricsTheme` 是 `staticCompositionLocalOf`**：值变化会重组整个消费子树；只在背景/resolution 变化时换值，**不要**把 1Hz 进度等动态量塞进 `LyricsThemeData`。
- **内存**：64px 缩略图 ≈16KB；`ColorSamples` 768 个样本约几十 KB；K 歌 LRU 8 条可控；`EdgeBackdrop` 缓存继续按旧规则不主动 recycle。
- **失败语义（统一按此，不抛异常/不闪）**：

| 情形 | samples | resolution | 表现 |
|---|---|---|---|
| 沉浸封面 url=null / 解码失败 | `singleColor(BACKDROP_FALLBACK, null)` | 非空 | 兜底底色 `#14141A` + 解析后文字（浅色） |
| 沉浸切歌 / 加载中 | 初始即 fallback 单色 | 非空 | 先 fallback 色，解码完替换 |
| 写真 `visiblePhoto == null` | `singleColor(Color.Black, null)` | 非空 | 纯黑底 + 解析色/阴影 |
| 写真 `edge == null`（首次加载中） | `singleColor(info.fallbackColor, profile)` | 非空 | `#14141A` 加载底 + 解析色；换图加载中若旧 `edge` 仍在，则沿用旧 `EdgeBackdrop`/`fieldColors` 到新图到达（现有 `produceState` 行为，不闪黑） |
| 写真 `fieldColors != null`（`photoField` 内 require size==6） | `photoField(fieldColors, profile)` 768 点 | 非空 | 写真底 + 解析色 |
| K 歌 `bgUrl == null` | — | 不构造（style=null） | 默认 `Color.White` + `palette.karaokeHighlight`（K 歌页被 `ForceDarkPalette` 包住即黄） |
| K 歌未测量或解码失败（无旧结果） | — | 不构造（style=null） | 默认 `Color.White` + 黄；同歌已有旧结果则保留旧 style（不闪，见 §3.7 C） |
| 任意 `needsShadow` | — | `needsShadow=true` | 非写真加阴影 0.50/2dp/12dp；写真沿用既有三档 |
| 首轮 `needsScrim`（`resolveWithScrim` 消费） | `applyScrim` 后重算一次 | `needsScrim=false`、`scrimColor` 非空 | 沉浸/写真：`LyricsView` 内铺 0.22 纯色蒙层；K 歌：`KaraokePlaybackScreen` 歌词容器 Box 内铺 0.22 纯色蒙层（`KaraokeLyricsView` 收到 `scrimColor=null`）；颜色一律用第二次结果 |

- **不做**：不新增依赖、不重建 `ImageLoader`（`Coil.imageLoader(context)` 单例保留 UA 拦截）、不改 `CoverPaletteProvider`、不加设置项、不引入 `BlendMode`。

---

## 4. 落地步骤（建议顺序）

> 接口、公式与字段以 §3.6–3.8 为准；测试用例以 §7 为准；验收以 §8 为准。每步完成即跑对应单测，不要最后集中补。

1. **抽公共层**（纯函数，无 Android Framework / Composable 依赖，放 `ui/theme/`）：
   - `ui/theme/LyricsColorResolver.kt`：`LyricsPageKind` / `LyricRole` / `LyricColors` / `LyricResolution`（含 `scrimColor`）/ `LyricsConstraints` / `resolve` / `resolveWithScrim`（§3.6 步骤 1–6）；
   - `ui/theme/BackgroundStats.kt`：`NormRect` / `SampleThumb` / `ColorSample` / `ColorSamples` / `PhotoProfile` / `ScrimOverlay`；`gridPoints`（128 点）、`photoLyricRect`、`photoOverlays`、`karaokeOverlays`、`immersiveFull`、`karaokeBand`、`photoField`（768 点）、`singleColor`、`applyScrim`、`luminancePercentile` / `colorAtLuminancePercentile`（§3.6）；
   - 复用 `relativeLuminance` / `contrastRatio`（`Theme.kt:337-351`）、`photoSungColor(accent)`（`Theme.kt:329`）；把 `photoTextShadow`（`:751`）改 `internal`（`PHOTO_LOW_QUALITY_SHADOW_BOOST` 保持 `private`）；`resolvedLyricsThemeData` 放 `Theme.kt`（§3.7 通用）。
2. **改注入点与既有门禁**（必须先做，否则第 3 步无效）：
   - `LyricsThemeData`（`Theme.kt:670-674`）加 `val playedLine: TextStyle = dimLine, val sungLine: TextStyle = currentLine`（**`data class` 主构造器默认值引用前面的形参是合法 Kotlin**，可保护其它三参构造点；但函数体内调用 `LyricsThemeData(currentLine = …, dimLine = …, playedLine = dimLine)` 中命名实参**不会引入局部变量**，直接写 `dimLine`/`currentLine` 会报 `Unresolved reference` ⇒ 两个工厂函数必须先提取局部 `val` 再传入）：
     - `lyricsThemeData(palette)` 改为先声明局部 `val currentLine = TextStyle(fontSize = FontSize.DisplayLarge, fontWeight = FontWeight.SemiBold, color = palette.primary)`、`val normalLine = TextStyle(fontSize = FontSize.Display, fontWeight = FontWeight.Normal, color = palette.textPrimary)`、`val dimLine = TextStyle(fontSize = FontSize.Title, fontWeight = FontWeight.Normal, color = palette.textSecondary)`，再 `return LyricsThemeData(currentLine = currentLine, normalLine = normalLine, dimLine = dimLine, playedLine = dimLine.copy(color = palette.textSecondary.copy(alpha = 0.45f)), sungLine = currentLine.copy(color = palette.karaokeHighlight))`；
     - `photoLyricsThemeData`（`:719-745`）同样在函数开头提取局部 `val currentLine = TextStyle(...)`（原 currentLine 的 `TextStyle` 原样移入）、`val normalLine = TextStyle(...)`、`val dimLine = TextStyle(...)`，再 `return LyricsThemeData(currentLine = currentLine, normalLine = normalLine, dimLine = dimLine, playedLine = dimLine, sungLine = currentLine)`（共享同一实例，沿用各自阴影）；
   - `LyricsView` 按 §3.5 的取色点清单改：5 态按 `isSeekTarget || isCurrent` → `played` → `near` → `else` 顺序选 `LocalLyricsTheme.current.{currentLine|playedLine|normalLine|dimLine}` 为 `roleStyle`，`textColor = roleStyle.color`、`style = TextStyle(shadow = roleStyle.shadow)`；`:293` / `:426` 改读 `currentLine.color`；逐字模式 `KaraokeLineText` 传 `highlightColor = LocalLyricsTheme.current.sungLine.color` 与 `shadow = roleStyle.shadow`；新增 `scrimColor: Color? = null`，非空在 `LyricsViewInner` 非空分支根 Box 内 LazyColumn 前铺 0.22 纯色蒙层，`LyricsViewInner` 同步签名并在 `:94`/`:97` 两个 compact 分支调用透传；**字号仍为现有 40 / 28 / 22sp，`played` 仍在 `near` 之前，`currentIndex` 派生块（`LyricsLineFollowGateTest` 锁 `lyricTickMs`）不动**；
   - `PhotoPortraitStage.kt`：`PhotoLyricsTheme(quality, resolution, content)`、删 `LocalNasPalette` 覆盖（`:223-231`）、`PhotoPortraitStage` 的 overlay 传 `PhotoBackdropInfo`、`PhotoEdgeExtension` 接收 `edge`；
   - `KaraokeLineText`（`KaraokeLyricsView.kt:308`）新增 `shadow: Shadow? = null`（**仅底层 Text** 加 `style = TextStyle(shadow = shadow)`，顶层不加；导入 `androidx.compose.ui.text.TextStyle`），`KaraokeLyricsView` / Inner 新增 `colors` / `shadow` / `scrimColor` 并在两个 compact 分支调用（`:72`/`:75`）透传；`KaraokeLyricsViewInner` 非空歌词分支用 `Box(modifier = modifier)` 包裹原 Column（`modifier` 移到 Box 上），独立传 `scrimColor` 时 scrim 为 0.22 纯色（K 歌页面自身在歌词容器 Box 铺 scrim 并给 `KaraokeLyricsView` 传 `scrimColor = null`，见 §3.7 C3/C4）；
   - **同步门禁**：`PhotoLyricsWordGateTest` 按 §3.5 新契约重写（删 `paletteCopyLine` 正则测试）；`TvNowPlayingFeedbackGateTest.kt:83` 的 region 终点改成新函数边界（§3.7 A）。
3. **写测试**（`app/src/test`，Robolectric JUnit4，不用图形设备；随机用例**固定种子**）：按 §7 落地 `BackgroundStatsTest` / `LyricsColorResolverTest` / `LyricsBackdropWiringTest` 与两个门禁改动；§7 全绿后再接线。
4. **接入沉浸页**（§3.7 A：`VinylCover.kt` 新增 `ImmersiveBackdropData` / `rememberImmersiveBackdropData`，`ImmersiveCoverBackdrop(accent)`；`:757` / `:2445` 接线）：先做封面/黑胶档，完成 §8 自动化部分与横竖屏手测。
5. **接入写真档**（§3.7 B：`EdgeBackdrop.fieldColors` / `BuiltEdgeBackdrop`、`PhotoBackdropInfo`、`rememberPhotoLyricsResolution`、`PhotoLyricsTheme`；`:877` / `:2327` 接线）：按 §8 的写真矩阵验收。
6. **接入 K 歌页**（§3.7 C：`KaraokePlaybackScreen` 用 `boundsInRoot()` 测量根 Box / 歌词容器 Box 得 `rootSize` 与 `band`、删歌词框 `0x66000000` 黑底、`rememberKaraokeLyricsStyle`、歌词容器 Box 内铺 `style?.scrimColor` 的 0.22 蒙层、给 `KaraokeLyricsView` 传 `colors` / `shadow` / `scrimColor = null`）：复核 `KaraokeProgressLine` 既有 2dp `Hairline` 轨道可见性（不新增第二条）；MV 浮层不动。
7. **验证与记录**（§8）：`JAVA_HOME` 设为 Android Studio JBR 后，`python scripts/kotlin_comment_balance.py` → `./gradlew.bat testDebugUnitTest --no-daemon "-Pkotlin.compiler.execution.strategy=in-process"`（交付前再带 `--rerun-tasks` 跑一次）→ `./gradlew.bat lintDebug --no-daemon "-Pkotlin.compiler.execution.strategy=in-process"` → `./gradlew.bat assembleDebug --no-daemon "-Plofi.city=true" "-Pkotlin.compiler.execution.strategy=in-process"`；真机验收记录写入 `docs/technical-overview.md` §10；`CHANGELOG.md` 补一行（只写变更事实）；`python scripts/check_doc_parity.py`（本文件属共享文档，需先 commit 到当前分支再同步到 `feat/e51-private`——`check_doc_parity.py` 用 `git ls-tree` 比较两个**已提交 ref** 的 `docs/` 树，工作区未 commit 的改动它看不见；且它内部已加 `-c safe.directory=…`，即使本机 `git status` 报 dubious ownership 也能跑；同步动作须所有者授权 commit/checkout 后进行，不在本轮文档审阅内执行）。真机验收按 AGENTS.md 设备边界由所有者执行。

---

## 5. 结论

**选方案二**：用「背景亮度统计 + 对比度择优」替代「反色」。反色在中间亮度背景上**对比度反而更低**（`#808080` 上 ≈1:1）、一行字会被切成多色、且在 API 22 电视上 `BlendMode.Difference` 的渲染行为不可验证、无法写单测；而方案二能直接复用本仓已有的 `contrastRatio` / `Palette` / 小图模糊 / `LocalLyricsTheme` 注入点，可量化、可单测、对老设备友好。

**订正后的两条口径必须成立**：①判据用**覆盖率 ≥ 90% + 分档门槛**（28/40/50sp 大字 3.0/3.5，22sp 常规字重按正文 4.5——不是逐点 4.5 一刀切：复算表明沉浸封面 `textSecondary` 在灰阶 0.10–0.90 上最低只有 1.66、`textPrimary` 最低 4.09，而双色 `white/black` 二分样本不可能用单色同时覆盖全部点；按覆盖率 ≥90% + 分档门槛，常规背景不换色或少量换色，极端背景走换色与阴影/scrim 兜底）；②蒙层用**位置 alpha 剖面**且锚点取 `cleanWidthPx/cleanHeightPx`（不是单一代表值，也不是恒 0.5/0.6——按 0.6/0.6 固定合成会把 keep 从实际 0.49 算成 0.16）。

---

## 6. 已拍板项（2026-12-27，全部关闭）与订正后的实现取舍

1. ~~选哪个方案~~ ⇒ **方案二**（见 §2、§5）。
2. ~~K 歌页是否允许换掉「白 + 黄」~~ ⇒ **允许**，且**删除歌词框的 `0x66000000` 半透明黑底**，文字直接写在背景图上（`KaraokeProgressLine` 已有 `Hairline` 轨道，删框后复核可见性即可）。
3. ~~暖橙 `PhotoAccent` 是否可在暖色写真上被替换~~ ⇒ **允许**（候选第一位仍是 `PhotoAccent`；不达标时先同族压暗、再同族提亮 0.75，不再用 `photoSungColor` 当当前行，层级由字号/门槛负责）。
4. ~~是否需要设置项~~ ⇒ **不需要**，默认开启。
5. ~~沉浸封面/黑胶统计范围~~ ⇒ **全屏口径**。
6. ~~写真统计范围~~ ⇒ **只看歌词区**，直接使用生成该背景的 **6 个取色**（横屏 = 右半屏，竖屏 = 下半屏底部 40%）。

**审阅后新增的实现取舍（默认按此实施，如有异议请指出）**：
- **K 歌保留整屏暗色渐变**（`KaraokePlaybackScreen.kt:352-364`）：复算表明叠加 `#0C1222` α0.6–0.8 后，纯白背景图有效底 L 在 α=0.8 处为 0.0532、α=0.6 最亮处为 0.1647（白字对比最低 4.89）；背景图越暗 L 越低，全亮度范围 L∈[0.0033, 0.1647]，`textPrimary`/黄最低 4.16/4.55、恒过 3.0（⚠️ 这组是 **α=0.6 理论极值下界**，即 y 恰为 0.5；128 点网格 8 行中心最近只到 y=0.4375/0.5625 ⇒ α=0.625、L=0.1468，实测 `textPrimary`/黄最低 4.54/4.97，比下界更宽松，结论不变），**本档自适应选色基本不会改变 `textPrimary`/黄**，收益是「去框 + 进度线可读 + 极端图不塌」。若期望「看得见的换色」，需要降低歌词带渐变（约 0.35），这会改动既有观感，故不默认做。
- **门槛按字号分档（v1.3 订正）**：28/40/50sp 大字 3.0（当前行 3.5）；**22sp 常规字重（次要行、已播放行）按 WCAG 正文 4.5**——v1.2 的「全部大字 3.0」与 WCAG 不符，已删。若所有者按 3m 电视观看距离同意放宽到 3.0，需在实施前拍板。
- **写真当前行候选不含 `photoSungColor`（v1.3）**：`photoSungColor(accent)` 是「已唱」角色色（95% 提亮近白），不能拿来当当前行；当前行走 `PhotoAccent → 同族压暗 0.35 → 同族提亮 0.75 → 白 → 近黑`，并要求逐字模式 `current`/`sung` 可辨对比 ≥ 3.0（K 歌只要求 `normal ≠ sung`）。
- **层级不做裸对比度排序（v1.3）**：删除 `contrast(current) ≥ contrast(normal) ≥ contrast(dim)`（与品牌青/白普通行冲突）；改为各角色过门槛 + 同侧软约束 + 互异 + 逐字 `current`/`sung` ≥ 3.0，层级由字号/门槛/候选链优先级承担。
- **写真剖面用实际锚点（v1.3）**：`dim` 起点取 `EdgeBackdrop.cleanWidthPx / cleanHeightPx`（`PhotoEdgeBackdrop.kt:279-287`），不再恒为 0.5 / 0.6；`fieldColors == null && hasPhoto`（加载中）用 `STAGE_FALLBACK #14141A` + 标称锚点剖面；`!hasPhoto`（无图纯黑底）用 `Color.Black`（`profile = null`）。

---

## 7. 测试规格（实现阶段必须落地）

> 位置：`app/src/test/java/com/nasmusic/tv/ui/theme/`（纯函数 + 源码门禁）与 `ui/`（既有门禁）；`SourceText` 在 **`com.nasmusic.tv.testutil.SourceText`**（`app/src/test/java/com/nasmusic/tv/testutil/SourceText.kt`），`ui.theme` 包下的新门禁测试**必须显式 `import com.nasmusic.tv.testutil.SourceText`**（不在同一包、无默认导入）；源码根目录解析照抄 `TvNowPlayingFeedbackGateTest` 的 `repoRoot` 写法（`File("")` 起找含 `app/src/main/java` 的目录）与 `app/src/main/java/com/nasmusic/tv/` 前缀；**所有测 `BackgroundStats` / `LyricsColorResolver` / `PhotoLyricsWordGateTest` 运行时断言的新测试类都加 `@RunWith(RobolectricTestRunner::class)`**（`org.junit.runner.RunWith` + `org.robolectric.RobolectricTestRunner`；虽然 `Color` 算术本身可在纯 JVM 跑，但 resolver 默认参数读 `PhotoAccent`/`NasPalettes.Dark` 会初始化 `Theme.kt` 的 ColorScheme/ColorSpace 静态对象，统一用 Robolectric 避免 `android.graphics` "not mocked" 或 `ColorSpace` 原生方法报错；本仓现有 `ThemeContrastTest`/`PhotoLyricsWordGateTest` 未加 runner 是因为没触发相应路径，新测试加 runner 最稳）。**不需要图形设备、不起 Compose UI**。随机用例固定种子 `Random(20261227L)` 并把种子写进断言消息；⚠️ 本文所有「实测 hex / 实测对比度」均按 **Kotlin `Float`（32 位）** 语义复算（Compose `Color(Float,…)` 量化用 `(v*255f+0.5f).toInt()`）；用 double 复算可能差 1 个通道（例：§7.3-3 的 `#474747` 用例 `dim`，float32 得 `#C0C4CA`、double 得 `#C0C3CA`）⇒ 断言精确 hex 时请以实现实际值为准或按每通道 ±1 容差断言，不要照抄本文 hex 写死 `==`；源码门禁一律先 `SourceText.stripComments(...)`，**只有「找签名/计数字符串」时才 `flatten`（空白压成单空格）**——对精确代码片段断言（如 `TextStyle(shadow = roleStyle.shadow)`）不要先 `flatten` 后又按未压空白写字符串（`flatten` 会把换行变空格，导致 `style =\n TextStyle(...)` 匹配失败；统一在 `flatten` 后的字符串上断言**单行内紧凑片段**或正则 `\s+`）。负自检一律喂给**与正向完全相同的谓词函数**（本仓惯例）。不新增测试依赖。

### 7.1 测试文件清单

| 文件 | 状态 | 职责 |
|---|---|---|
| `ui/theme/BackgroundStatsTest.kt` | 新增（`@RunWith(RobolectricTestRunner::class)`） | 采样、src-over、Crop 映射、位置剖面、锚点、样本数、单色降级、分位 |
| `ui/theme/LyricsColorResolverTest.kt` | 新增（`@RunWith(RobolectricTestRunner::class)`） | 候选链、分档门槛、覆盖率、互异/可辨、同侧、scrim 择优、无解兜底、K 歌口径、随机 100 组 |
| `ui/theme/LyricsBackdropWiringTest.kt` | 新增（源码门禁） | §3.6/§3.7 的签名与接线点、旧实现已删除 |
| `ui/theme/PhotoLyricsWordGateTest.kt` | 改写 | 写真逐字颜色契约（删 `paletteCopyLine`，见 7.5） |
| `ui/TvNowPlayingFeedbackGateTest.kt` | 改 1 行 | `:83` region 终点改成新函数边界（见 7.6） |
| `ui/theme/ThemeContrastTest.kt` | 不改、必须全绿 | 现有 28 条 `PairSpec`，普通页/主题回归 |
| `KaraokeFlowFixGateTest` / `KaraokeFullscreenGateTest` / `KaraokePickerTvFocusScanTest` / `LyricsLineFollowGateTest` / `PhotoStageSingleFocusTargetGateTest` / `ImmersiveFocusRetryAndHeroPlayGateTest` / `NowPlayingLandscapeGateTest` / `NowPlayingGestureQuickSelectGateTest` / `NowPlayingFlowFixGateTest` / `RemoteControlQrVisibilityGateTest` / `VinylCoverTest` / `DarkForegroundGateTest` | 不改、必须全绿 | 现有门禁防回归（`NowPlayingLandscapeGateTest` 未剥注释切片、`:757` 长按 seek 切片、`KaraokeFlowFixGateTest` 的 `val anchorProgress`、舞台单一焦点链、`DarkForegroundGateTest` 的 `On*` 白名单——本方案不得新增 `color = …OnPrimary`/`OnWarning`/`OnDanger` 文本行，也勿把 `OnArtwork` 写成会被正则误伤的 `OnPrimary`） |

### 7.2 `BackgroundStatsTest`（`@RunWith(RobolectricTestRunner::class)`，统一按 7.1 表头加 runner；逐项断言）

1. **`grid_points_are_128_and_centered_within_rect`**
   - `gridPoints(NormRect(0f,0f,1f,1f)).size == 128`；首点 `(0.5/16, 0.5/8) = (0.03125, 0.0625)`、末点 `(0.96875, 0.9375)`（容差 1e-4）。
   - `photoLyricRect(horizontal = true) == NormRect(0.5f, 0f, 1f, 1f)`、`horizontal = false == NormRect(0f, 0.6f, 1f, 1f)`；横屏点集全部 `x ≥ 0.5`，竖屏点集全部 `y ≥ 0.6`。
2. **`src_over_is_srgb_src_over_and_opaque`**
   - `srcOver(Color.White, Color.Black, 0.46f)`（dst=白、src=黑、α=0.46）每通道 `0.54 * 255`（±1，即 ≈138），输出 `alpha == 1f`；
   - `srcOver(Color.White, Color(0xFF0C1222), 0.6f)` 每通道 = `0.6*12+0.4*255` 等（R≈109、G≈113、B≈122，±1），且 B > R（证明不是按纯黑算）；
   - `srcOver(dst, src, 0f)` 与 `dst.copy(alpha = 1f)` 相等（容差 `1/255`）、`srcOver(dst, src, 1f)` 与 `src.copy(alpha = 1f)` 相等（容差 `1/255`）；注意 `dst`/`src` 本身传不透明色时直接 `==` 也成立（`Color` 构造已量化到 8bit）。
3. **`immersive_full_uses_crop_and_92_46_alpha`**
   - `SampleThumb(intArrayOf(red, red, blue, blue), width = 4, height = 1)`，`immersiveFull(thumb, accent = Color.Black, screenAspect = 1f)`：size = 128；最左列 8 个样本全为红系（红通道 > 蓝通道）、最右列 8 个样本全为蓝系（蓝通道 > 红通道）。（按 §3.6 Crop 公式 `dst/src = 1/4`，中心裁剪后 `sx ∈ [0.375, 0.625]`，16 列 `px` 恰好只落 `[1,1,…,2]`，首列取像素 1=红、末列取像素 2=蓝；若错误地整图拉伸 `sx = x`，首列 `x=0.03125 → px=0` 仍是红、末列 `x=0.96875 → px=3` 仍是蓝，**这个用例抓不到「拉伸替代裁剪」**——所以**再加一条红→绿→蓝→黄 4 色 `[red, green, blue, yellow]` 的断言**：CenterCrop 下最左列 `px=1` 为**绿**系（G > R 且 G > B）、最右列 `px=2` 为**蓝**系（B > R 且 B > G）；若误用整图拉伸，最左列 `px=0` 是红、最右列 `px=3` 是黄，立刻判负！）；
   - 白色 1×1 缩略图 + 黑 accent + `screenAspect = 1f`：全部 128 个样本每通道 ≈ `255 * 0.92 * 0.54 = 126.7`（±1）。
4. **`photo_field_has_768_samples_in_lyric_rect`**
   - `fieldColors = List(6) { Color.White }`、`PhotoProfile(horizontal = true, anchorFraction = 0.421875f)`：`samples.size == 768`，全部 `alpha == 1f`；`samples[0]` 等于格点 `(0.515625, 0.0625)` 用 `photoOverlays + srcOver` 手算的颜色（`gridPoints(photoLyricRect(true))` 首点）；`samples[0]` 亮度明显高于 `samples[767]`（末点 `(0.984375, 0.9375)`）。
   - 顺序：`fieldColors = [红, 绿, 蓝, 白, 黑, 黄]`、第一格点 `samples[0..5]` 按该顺序对应 6 色叠层结果（验证「格点外层、颜色内层」）。
   - 竖屏 `PhotoProfile(false, 0.6f)` 同断言（首点 `(0.03125, 0.625)`）；`fieldColors.size != 6` 抛 `IllegalArgumentException`。
5. **`photo_single_color_uses_same_profile_and_rect`**
   - `singleColor(Color.White, PhotoProfile(true, 0.421875f))`：size = 128；`samples[0]` 等于同一格点手算值；亮度首 > 末；`singleColor(Color.Black, null)` 为 128 个完全相同的 `Color.Black` 且 alpha=1。
6. **`overlay_profiles_match_design_constants`**
   - 横屏 `photoOverlays(PhotoProfile(true, 0.421875f), x = 1f, y = 1f)` 含 3 层，alpha 依次 0.60（dim）、0.60（column）、0.55（bottom），颜色全黑；`x ≤ anchor` 时 dim = 0、`x ≤ 0.5` 时 column = 0、`y ≤ 0.6` 时 bottom = 0。
   - 竖屏 `photoOverlays(PhotoProfile(false, 0.6f), 1f, 1f)` 只有 2 层（dim 0.60 + bottom 0.72），无 column；`y ≤ anchor(=0.6)` 时 dim = 0、`y ≤ 0.6` 时 bottom = 0。
   - `karaokeOverlays(0f) = 0.8`、`(0.25f) = 0.7`、`(0.5f) = 0.6`、`(1f) = 0.8`（颜色 RGB = 0x0C/0x12/0x22，alpha 容差 1/255）。
7. **`karaoke_band_samples_use_global_y_and_crop`**
   - 白色缩略图、`karaokeBand(thumb, screenAspect = 16f / 9f, band = NormRect(0f, 0f, 1f, 1f))`：size = 128；`samples[0]` 等于 `srcOver(white, #0C1222, alphaAtGlobal(0.0625f))`（±1）。
   - `band = NormRect(0f, 0.25f, 1f, 0.75f)`：首格点 `y = 0.28125`，其颜色按**全局 y**取 alpha，而不是按带内局部比例；size 仍 128。
   - 1×4 竖图（像素 `[红, 绿, 蓝, 黄]` 纵排，`width=1, height=4`）+ `screenAspect = 16f/9f`、`band = 全屏`：CenterCrop 保留纵向中间段 `sy ∈ [(1 − 0.25/(16/9))/2, …]`（`src=0.25, dst=16/9` → `src/dst = 0.140625` → `sy ∈ [0.4297, 0.5703]`，8 行 `py = (sy*4).toInt()` 落在 `[1,2]`，即**只取到绿/蓝像素，永远取不到第 0 行红或第 3 行黄**）；断言 128 个样本均无纯红/纯黄特征，而「整图拉伸」会让顶行 `y=0.0625 → sy=0.0625 → py=0` 取到红，立刻判负。
8. **`percentile_is_weighted_nearest_rank`**
   - `ColorSamples(listOf(ColorSample(Color.Black, 0.9f), ColorSample(Color.White, 0.1f)))`（`totalWeight` 用 `sumOf(Double).toFloat()` 或 `Float` 累加后，浮点 `0.9f*1.0f` 有舍入误差，实现时累加与乘积都按 §3.6 容差 `-1e-5f` 比较）：`luminancePercentile(0.90f)` 取 `Black` 亮度、`luminancePercentile(0.91f)` 取 `White` 亮度；`colorAtLuminancePercentile(0.90f)` 返回 `Color.Black`、`(0.91f)` 返回 `Color.White`；`luminancePercentile(0f)` 取 `Color.Black` 亮度。
   - 增加空样本拒绝测试：`runCatching { ColorSamples(emptyList()) }.isFailure == true`；含 `Color.White.copy(alpha = 0.5f)` 的 `ColorSample` 抛 `IllegalArgumentException`（防非不透明样本进入对比度计算）；权重 ≤0 抛 `IllegalArgumentException`。
9. **`same_input_same_output`**：同一 `SampleThumb`/`PhotoProfile` 调两次，`ColorSamples` 完全相等（无隐藏状态/随机）。

### 7.3 `LyricsColorResolverTest`（`@RunWith(RobolectricTestRunner::class)`；固定样本 + 固定种子随机）

固定调色板：`palette = NasPalettes.Dark`；固定色值：`primary #2DD4BF`、`textPrimary #E8EDF5`、`textSecondary #8899B0`、`karaokeHighlight #FFFF00`、`PhotoAccent #E4684C`。`side(c)` 指 `relativeLuminance(c) >= samples.luminancePercentile(0.5f)`（浮点容差 `1e-6f`）。每个用例末尾统一断言：5 个颜色 `alpha == 1f`、`coverage.keys == enumValues<LyricRole>().toSet()`、`minContrast.values.all { it >= 1f }`。

1. **`black_background_keeps_design_colors_immersive`**
   - `singleColor(Color.Black, null)` → IMMERSIVE：`colors.current == palette.primary`、`normal == textPrimary`、`dim == textSecondary`、`played == dim`、`sung == karaokeHighlight`；全部 `coverage == 1f`；`needsShadow == false`、`needsScrim == false`、`scrimColor == null`、`mixedPolarity == false`。
2. **`white_background_resolves_to_high_contrast_roles`**
   - `singleColor(Color.White, null)` → IMMERSIVE：所有角色 `coverage == 1f`，每个角色对 `Color.White` 的实际对比度过对应门槛（3.5 / 3.0 / 4.5 / 4.5 / 3.0）；`current != normal`、`normal != dim`、`current != sung`、`normal != sung`（实测 `#1D8A7C` / `#0F172A` / `#4B515F` / `#595900`）；`played == dim`；`needsShadow == false`；`mixedPolarity == false`。
3. **`thresholds_are_tiered`**
   - **当前行 3.5**：`bg = Color(0xFF606060)`（`contrastRatio(primary, bg) ≈ 3.378 ∈ (3.0, 3.5)`）→ `contrastRatio(palette.primary, bg) < LyricsConstraints.CURRENT`，最终 `current != primary` 且 `coverage[CURRENT] == 1f`（实测 `current ≈ #CBF4EF`、`needsShadow == false`）；配合 `LyricsConstraints.CURRENT == 3.5f` 常量断言锁死门槛。
   - **次要行 4.5**：`bg = Color(0xFF474747)`（`contrastRatio(textSecondary, bg) ≈ 3.199 ∈ (3.0, 4.5)`）→ IMMERSIVE `dim` 与 `played` 均不等于 `textSecondary`，且 `contrastRatio(dim, bg) ≥ 4.5f`（实测 `dim ≈ #C0C4CA`、对比 5.30）、`coverage[DIM] == 1f`、`coverage[PLAYED] == 1f`；`singleColor(Color.White, null)` 下 `normal != textPrimary`。
   - 断言 `LyricsConstraints` 常量：`CURRENT=3.5f, NORMAL=3.0f, DIM=4.5f, PLAYED=4.5f, SUNG=3.0f, PHOTO_WORD_DISTINCT=3.0f, COVERAGE=0.90f, SCRIM_BELOW=0.70f`。
4. **`seam_high_contrast_has_no_full_coverage_then_shadow_and_scrim`**
   - 样本：`ColorSamples(List(64) { ColorSample(Color(0.1f,0.1f,0.1f)) } + List(64) { ColorSample(Color(0.81f,0.81f,0.81f)) })`（`Color(Float…)` 构造量化到 8bit：分别为 26/255 与 207/255，相对亮度 **0.0103 / 0.6240**，白字对亮半 1.56、黑字对暗半 1.21）。
   - `raw = resolve(samples, palette, IMMERSIVE)`：`coverage[CURRENT] == 0.5f`、`needsShadow == true`、`needsScrim == true`、`scrimColor == Color.Black`（实测 `raw.current = #1D8A7C`；对当前选色试算 0.22 黑/白蒙层后，`metrics` 覆盖率和：黑侧 2.5 > 白侧 1.0 ⇒ 选 Black；PHOTO 同输入黑侧 2.0 > 白侧 1.5 ⇒ 也选 Black）。
   - `final = resolveWithScrim(samples, palette, IMMERSIVE)`：`final.needsScrim == false`、`final.scrimColor == Color.Black`、`final.needsShadow == true`（接缝两侧各占 50%，单色文字数学上不可能让全角色覆盖 ≥90% ⇒ `needsShadow` 必须保持 true，测试**不要**断言 scrim 后 `needsShadow=false`）；`final.colors` 满足步骤 5 的 IMMERSIVE 四项互异（`current != normal`、`normal != dim`、`current != sung`、`normal != sung`；`dim` 与 `sung` 允许同色），alpha 全 1；对首轮 `needsScrim == false` 的样本（如黑底）则 `final == raw`（`scrimColor == null`）。
5. **`photo_distinct_and_karaoke_baseline`**
   - PHOTO + `singleColor(Color.Black, null)`：`colors.current == PhotoAccent`、`colors.sung == photoSungColor(PhotoAccent)`、`contrastRatio(colors.current, colors.sung) ≥ 3.0f`（实测 3.11）且 `current != sung`；`needsShadow == false`、`coverage` 全体 1f。
   - PHOTO + `singleColor(Color.White, null)`：`current != sung` 且 `contrastRatio(current, sung) ≥ 3.0f`（逐字推进可辨在亮底上也成立，实测 `#944431` / `#000000`），`needsShadow == false`。
   - KARAOKE + `BackgroundStats.karaokeBand(白色缩略图, aspect = 16f/9f, band = NormRect(0f,0f,1f,1f))`：`colors.normal == palette.textPrimary`、`colors.sung == palette.karaokeHighlight`、`coverage[NORMAL] == 1f`、`coverage[SUNG] == 1f`、`needsShadow == false`、`needsScrim == false`、`scrimColor == null`；并断言 `contrastRatio(normal, sung) < 3.0f`（实测 ≈1.09，证明非写真页**不套** ≥3.0 可辨门槛，防回归）。
6. **`karaoke_metrics_only_consume_normal_and_sung`**
   - 自定义调色板：`pal = NasPalettes.Dark.copy(primary = Color.White, textPrimary = Color(0.42f,0.42f,0.42f), karaokeHighlight = Color(0.44f,0.44f,0.44f))`（8bit 后为 107/255 与 112/255）；样本同第 4 条 64+64 接缝样本（中间灰文字对两侧对比均 > 3.0；`current` 链在 3.5 下最高覆盖率为 0.50）。断言 `resolve(samples, pal, KARAOKE)`：`coverage[CURRENT] < 0.90f`（实测 0.5f）、`coverage[DIM] < 0.90f`，但 `coverage[NORMAL] == 1f`、`coverage[SUNG] == 1f`、`needsShadow == false`、`needsScrim == false`、`scrimColor == null`、`colors.normal != colors.sung`、`mixedPolarity == false`。
   - 负自检（写成可执行断言，而不只是注释）：测试内定义 `fun metricsAllPass(keys: Set<LyricRole>, cov: Map<LyricRole, Float>) = keys.all { (cov[it] ?: 0f) >= LyricsConstraints.COVERAGE }`，断言 `metricsAllPass(setOf(LyricRole.NORMAL, LyricRole.SUNG), r.coverage)` 为 true，且 `metricsAllPass(setOf(LyricRole.CURRENT, LyricRole.NORMAL, LyricRole.SUNG), r.coverage)` 为 false（若实现误把 `CURRENT` 算入 `metrics`，前面的 `needsShadow == false` 正断言立即失败）。
7. **`photo_fallback_does_not_pull_back_satisfied_current`**（v1.6 新增：专防 v1.5「PHOTO 无配对时回退设计对」把已达标的 `current` 拉坏）
   - 背景：`bg = Color(0xFF6B6B6B)`（107/255，L≈0.147）。`PhotoAccent` 对 `bg` 对比 ≈**1.62** < 3.5（float32 复算 1.6199），而 `current` 链提亮色 `mix(PhotoAccent, White, 0.75) ≈ #F8D9D2` 对 `bg` 对比 ≈4.02（> 3.5）。
   - `r = resolve(singleColor(bg, null), palette, PHOTO)`：
     - 断言 `r.colors.current != PhotoAccent`、`contrastRatio(r.colors.current, bg) >= 3.5f`、`r.coverage[CURRENT] == 1f`（**核心回归断言**：v1.5 在 `sung` 不满足配对时无条件回退 `(photoAccent, photoSungColor(photoAccent))`，会把已经达标的 `current` 换回 `PhotoAccent`，使 `coverage[CURRENT]` 掉到 0；负自检：把 `r.colors.copy(current = PhotoAccent)` 代入 `coverage` 公式手算，`PhotoAccent` 对 `bg` 的达标比例为 `0f` < `0.9f`，证明本断言确实抓得住回退 bug）；
     - 断言 `r.coverage[SUNG] == 1f`（实测 `sung` 选 `#0F172A` 或 `#000000`，对 `bg` 过 SUNG 3.0 且与 `current` 对比 > 3）、`r.coverage[NORMAL] == 1f`、`r.coverage[DIM] == 1f`、`r.needsShadow == false`、`r.needsScrim == false`。
7b. **`photo_warm_dark_backdrop_keeps_current_and_sung_visibly_distinct`**（2026-12-28 真机反馈新增：暖暗棕写真逐字不可辨）
   - 样本：6 色暖暗棕 `#3A2A20 / #4A3728 / #5C4736 / #2B1F18 / #6E5844 / #231A15`（各 128 权重）。`resolve` 与 `resolveWithScrim` 均断言 `contrastRatio(current, sung) >= 2.4f`（实测 2.48，修复前 1.25），`sung == PhotoAccent`（暖橙替代近白）；负自检断言 `contrastRatio(current, photoSungColor(PhotoAccent)) < 1.5f`。
8. **`scrim_polarity_chosen_by_trial_score`**（v1.6 新增：锁死 scrim 按黑/白试算择优，不按单一角色比 p50）
   - 样本：`s = ColorSamples(List(40) { ColorSample(Color(0xFF8A8A8A)) } + List(88) { ColorSample(Color(0xFF666666)) })`。
   - `raw = resolve(s, palette, IMMERSIVE)`：断言 `raw.needsScrim == true`（实测 `dim`/`played` coverage = 88/128 = 0.6875 < 0.70）且 `raw.scrimColor == Color.Black`。
     - 反例对照（可执行断言）：按 v1.5 旧规则「`lum(current) >= p50Lum` 选 Black 否则 White」，`raw.current` 是 `#000000`（`lum=0 < p50L`）会错选 `Color.White`；测试显式调用 `val badSecond = resolve(BackgroundStats.applyScrim(s, Color.White, 0.22f), palette, IMMERSIVE)` 断言 `badSecond.needsShadow == true`（铺白 scrim 后 `normal` coverage 掉到 0.6875），而 `fin = resolveWithScrim(s, palette, IMMERSIVE)` 满足 `fin.needsShadow == false` 且 `fin.coverage.values.all { it == 1f }`。
9. **`played_is_dim_and_opaque`**：对白/黑/灰/高饱和四个 `singleColor` 样本分别断言 `colors.played == colors.dim`、`LyricsConstraints.PLAYED == 4.5f`、`colors.played.alpha == 1f`。
10. **`same_side_and_mixed_polarity_invariant`**
    - 对全部非 KARAOKE 用例统一断言：`mixedPolarity == (side(current) != side(normal))`。
    - 灰底 `Color(0xFF808080)` 断言 `side(current) == side(normal)` 且 `mixedPolarity == false`（实测 `current=#FFFFFF`、`normal=#E8EDF5`）。
    - ⚠️ **不要**断言「只要 `chain.normal` 里存在同侧且过 NORMAL 的候选（不检查 `exclude`），`normal` 就必然同侧」——当该同侧候选恰好等于 `current` 或 `sung` 而被 `exclude={current, sung}` 排掉时，步骤 4-3 允许保留异侧 `normal` 并置 `mixedPolarity=true`（随机模拟可触发，约千分之二概率）。本用例只锁 `mixedPolarity` 公式、黑/白/灰单色的同侧行为与 `sungFallback` 不回拉 `current`。
11. **`randomized_100_cases_fixed_seed`**（`Random(20261227L)`）
    - 生成 100 组 `Pair<List<Color>, List<Float>>`（每组 128 个颜色 + 128 个 `weight ∈ [0.2f, 3.0f]` 随机权重，包成 `ColorSamples(colors.zip(weights) { c, w -> ColorSample(c, w) })`；其中前 5 组为 5 组不同随机色各重复组成的 6 色高饱和样本、接下来 5 组单色样本、接下来 5 组 `white/black` 交替二分样本，其余 85 组完全随机 sRGB——保证 5 组特殊样本**真实生成 5 组**，v1.5 原文把三类数量都写「5 组」却没算其余组数分配），与 3 种 `page` 各测一次（共 300 次 `resolve` + `resolveWithScrim`）：
      - 复算每个角色在其加权样本上的真实加权达标比例 `Σ w_i·[contrastRatio(roleColor, s_i) ≥ 门槛] / Σ w_i` == `coverage[role]`（±1e-4），`minContrast` == `min_i contrastRatio(roleColor, s_i)`（±1e-4）；
      - 对 IMMERSIVE / PHOTO：若 5 个 `coverage` 全 ≥ `0.90f` 则 `!needsShadow` 为 true 时必有四项互异；PHOTO 若 `!needsShadow` 则 `contrastRatio(current, sung) >= 3.0f - 1e-4f` 且 `current != sung`（在测试中直接按步骤 5 的 `distinctSatisfied` 定义复算后断言 `needsShadow == (metrics.any { cov[it]!! < 0.90f } || !distinct)`——注意 resolver 内部判定带 `-1e-6f` 容差，权重比较也用同一容差，断言 `abs` 差或逻辑等价时不另造浮点临界用例：为避开 `0.90f` 边界浮点抖动，**测试输入的权重从 `setOf(0.5f, 1.0f, 2.0f)` 离散集合取**而不是连续随机浮点，使 `Σw` 精确到二进制小数无舍入歧义！）；KARAOKE：`normal != sung` 且 `needsShadow` 只由 `NORMAL`/`SUNG` 的 coverage 与 `normal != sung` 决定（同理用离散权重）；
      - `needsScrim == (metrics.minOf { coverage[it]!! } < 0.70f)`（对首轮 `resolve`）；`resolveWithScrim` 最多再算一次：首轮 `needsScrim == false` 时返回 `raw`（`scrimColor == null`），为 true 时 `withScrim.needsScrim == false` 且 `withScrim.scrimColor == raw.scrimColor`；
      - 同输入再算一次结果 `==`（稳定性）。

> **权重取离散值的原因**：`COVERAGE = 0.90f` 与 `0.9` 的浮点边界如果撞上「恰好 90% 权重达标」，随机权重累加顺序（resolver 按样本序 vs 测试按分组求和）可能造成 `0.9 - 1e-6` 以内的一两个 ulp 差异。权重取 `0.5f/1.0f/2.0f`（二进制精确）后，`totalWeight` 是精确整数倍 0.5，`0.9 * totalWeight` 边界无累加漂移；实现与测试两侧都用步骤 3 定义的同一个 `threshold` 容差（`1e-4f`）与 `COVERAGE - 1e-6f` 比较，断言才不会偶发红。

### 7.4 `LyricsBackdropWiringTest`（源码门禁；纯文本断言，为与 §7.1 表一致同样加 `@RunWith(RobolectricTestRunner::class)`）

**统一预处理（下面所有谓词与负自检都在同一形式的输入上跑，杜绝预处理不一致导致假绿/假红）**：
- `strip(rel)`：`SourceText.stripComments(File(repoRoot, "app/src/main/java/com/nasmusic/tv/$rel").readText(Charsets.UTF_8))`（`import com.nasmusic.tv.testutil.SourceText`）。
- `flat(rel)`：`strip(rel).replace(Regex("\\s+"), " ")` —— **把连续空白压成单个空格**（与 `TvNowPlayingFeedbackGateTest.src()` 的 `.replace(Regex("\\s+"), " ")` 完全同款；注意**不是**删掉全部空白，因此 `=`、`->`、类型冒号两侧的空格原样保留在 `flat` 里，下面写的每个断言字符串都已按单空格格式核对）。
- 辅助函数（原样写进测试类私有区）：
  ```kotlin
  private fun region(source: String, start: String, end: String): String {
      val from = source.indexOf(start)
      assertTrue("找不到起始签名：$start", from >= 0)
      val to = source.indexOf(end, from + start.length)
      assertTrue("找不到结束签名：$end (from=$from)", to > from)
      return source.substring(from, to)
  }
  private fun occurrences(source: String, needle: String): Int =
      Regex(Regex.escape(needle)).findAll(source).count()
  private fun paramListOf(flat: String, sig: String): String {
      val sigIdx = flat.indexOf(sig)
      assertTrue("找不到签名：$sig", sigIdx >= 0)
      val open = flat.indexOf('(', sigIdx + sig.length - 1)
      var depth = 0
      for (i in open until flat.length) {
          if (flat[i] == '(') depth++
          else if (flat[i] == ')') { depth--; if (depth == 0) return flat.substring(open, i + 1) }
      }
      throw AssertionError("参数括号未闭合：$sig")
  }
  ```
  `occurrences` 用 `Regex.escape`（字面匹配）。**区间终点必须是 `flat`（已剥注释）里必然存在、且顺序在起点之后的代码标识符，禁止拿注释文本（如 `// ── 内部实现`、`/**`）当 `flat` 的切片终点**（注释已被剥掉，`indexOf` 必返回 -1 使测试直接失败）。所有负自检把替换后的字符串喂给**同一个布尔谓词函数**。

1. **`theme_contract`**（`Theme.kt`；谓词 `themeOk(flat: String): Boolean`）
   - `region(flat, "data class LyricsThemeData(", "private fun lyricsThemeData(")` 含 `playedLine` 与 `sungLine`；
   - `region(flat, "private fun lyricsThemeData(", "val LocalLyricsTheme =")` 含 `alpha = 0.45f` 与 `karaokeHighlight`（`lyricsThemeData` 提局部 `val` 改造后这两个字符串仍在该区间内）；
   - 含 `internal fun photoTextShadow(` 与 `internal fun resolvedLyricsThemeData(`；
   - `val resolvedFn = region(flat, "internal fun resolvedLyricsThemeData(", "object CompactSizes {")`（`object CompactSizes {` 在 `Theme.kt:771` 是稳定顶层声明，规格已要求把 `resolvedLyricsThemeData` 放在它之前）：含 `color = r.colors.current`、`color = r.colors.normal`、`color = r.colors.dim`、`color = r.colors.played`、`color = r.colors.sung` 各 1 次（`occurrences(resolvedFn, …) == 1`）。
   - 负自检：`themeOk(flat.replace("internal fun photoTextShadow(", "private fun photoTextShadow("))` 为 false；删掉 `resolvedFn` 中 `color = r.colors.sung`（在 `flat` 中替换一次）后 `themeOk` 为 false。
2. **`vinyl_immersive_contract`**（`VinylCover.kt`；谓词 `vinylOk(flat: String): Boolean`）
   - 含 `class ImmersiveBackdropData` 与 `internal fun rememberImmersiveBackdropData(`；`region(flat, "fun ImmersiveCoverBackdrop(", "internal fun rememberImmersiveBackdropData(")` 同时含 `accent: Color`、`Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S` 与 `rememberBlurredCoverBitmap(`（`TvNowPlayingFeedbackGateTest` 同判据）；全文不含 `rememberCoverAccent` 与 `extractAccent`；
   - `val loadBody = region(flat, "private suspend fun loadImmersiveBackdropData(", "fun VinylDisc(")`（已核对 `VinylDisc` 在 `:316` 紧随原 `extractAccent` 之后，是稳定代码终点；前提：`loadImmersiveBackdropData` 紧随 `rememberImmersiveBackdropData` 放在原 `extractAccent` 位置、`VinylDisc` 之前，与 §3.7 A 顺序一致）：含 `.size(64, 64)`、`scale(coil.size.Scale.FIT)`、`.maximumColorCount(12)`，且**不含** `bitmap.recycle()`（只允许回收非 BitmapDrawable 转出的局部副本变量，如 `owned.recycle()`；禁止把变量命名为 `bitmap` 后直接 recycle）。
   - 负自检：去掉 `scale(coil.size.Scale.FIT)` 或往 `loadBody` 末尾拼 `bitmap.recycle()`（即 `flat.replace("scale(coil.size.Scale.FIT)", "")`）后 `vinylOk` 返回 false。
3. **`photo_stage_contract`**（拆成 3 个小谓词分别喂 `flatStage` / `flatEdge` / `flatSampler`，避免跨文件假阴；一个总 `photoOk` 与三个子谓词任一 false 即 false）
   - `photoStageOk(flatStage: String): Boolean`（`PhotoPortraitStage.kt`，已核实顶层函数顺序：`PhotoEdgeExtension` `:104` → `LyricsScrim` `:158` → `PhotoLyricsTheme` `:214` → `PhotoPortraitStage` `:266`，**`PhotoPortraitStage` 是文件最后一个函数**，其后只有注释无其它 `fun`）：
     - `val themeBody = region(flatStage, "fun PhotoLyricsTheme(", "fun PhotoPortraitStage(")`：`paramListOf(flatStage, "fun PhotoLyricsTheme(")` 含 `resolution: LyricResolution`；`themeBody` 不含 `palette.copy(`、不含 `LocalNasPalette provides`，且含 `resolution.colors.current` 与 `resolution.colors.sung`；
     - `val extBody = region(flatStage, "fun PhotoEdgeExtension(", "fun LyricsScrim(")`：`paramListOf(flatStage, "fun PhotoEdgeExtension(")` 含 `edge: EdgeBackdrop?` 且 `occurrences(extBody, "rememberEdgeBackdrop(") == 0`；
     - `val stageBody = flatStage.substringAfter("fun PhotoPortraitStage(")`：`occurrences(stageBody, "rememberEdgeBackdrop(") == 1`，且 `occurrences(stageBody, "overlay(info)") == 1`，且 `stageBody.indexOf("rememberEdgeBackdrop(") < stageBody.indexOf("overlay(info)")`，且 `stageBody.contains("STAGE_FALLBACK")`（证明 `info.fallbackColor` 的加载降级色与 `STAGE_FALLBACK` 接线一致）。
   - `photoEdgeOk(flatEdge: String): Boolean`（`PhotoEdgeBackdrop.kt`）：
     - `region(flatEdge, "data class EdgeBackdrop(", "fun buildEdgeBackdrop(")` 含 `fieldColors: List<ComposeColor>`（**终点收窄到 `fun buildEdgeBackdrop(`**：全文的第一个 `fieldColors` 就在 `data class EdgeBackdrop` 里，区间不能跨过它去比后面的 `indexOf`）；`flatEdge` 含 `class BuiltEdgeBackdrop` 与 `class ColorField`；
     - `val buildBody = region(flatEdge, "fun buildEdgeBackdrop(", "fun rememberEdgeBackdrop(")`：`occurrences(buildBody, "field.bitmap.recycle()") == 2` 且 `occurrences(buildBody, "canvas.drawBitmap(field.bitmap") == 2` 且 `buildBody.contains("BuiltEdgeBackdrop(")` 且 `!buildBody.contains("canvas.drawBitmap(field,")`；
     - `val rememberBody = region(flatEdge, "fun rememberEdgeBackdrop(", "private fun buildColorField(")`（已核源码顺序：`rememberEdgeBackdrop` 在 `:227`，`buildColorField` 在 `:320` 紧随其后）：`rememberBody.contains("built.fieldColors")`，且 `val ctorIdx = rememberBody.indexOf("EdgeBackdrop(")`、`val recycleIdx = rememberBody.indexOf("src.recycle()")`，满足 `ctorIdx >= 0 && recycleIdx > ctorIdx`（`EdgeBackdrop(` 构造在 `try` 块内、`finally` 的 `src.recycle()` 之前）。
   - `samplerOk(flatSampler: String): Boolean`（`LyricsBackdropSampler.kt`）：含 `fun rememberPhotoLyricsResolution(info: PhotoBackdropInfo): LyricResolution` 与 `resolveWithScrim(`，且含 `fun rememberKaraokeLyricsStyle(`。
   - 负自检：① `flatEdge.replace("field.bitmap.recycle()", "field.recycle()")` → `photoEdgeOk` 为 false；② 把 `rememberBody` 中 `built.fieldColors` 改成 `emptyList()`（通过 `flatEdge.replace(rememberBody, rememberBody.replace("built.fieldColors", "emptyList()"))` 拼回完整 `flatEdge`）→ `photoEdgeOk` 为 false；③ 把 `themeBody` 中 `LocalLyricsTheme provides` 替换为 `palette.copy(primary = PhotoAccent)` 喂回 `flatStage`（或直接向 `themeBody` 拼接处插入 `val x = palette.copy(primary = PhotoAccent)`）→ `photoStageOk` 为 false（最稳：在 `flatStage` 中把 `CompositionLocalProvider(LocalLyricsTheme` 替换为 `CompositionLocalProvider(LocalNasPalette provides palette.copy(primary = PhotoAccent), LocalLyricsTheme`，前提 `themeBody` 中 `palette.copy(` 判负成立）。
4. **`karaoke_contract`**（`KaraokePlaybackScreen.kt`（**在 `ui/components/` 不在 `ui/screens/`**）/ `KaraokeLyricsView.kt`；谓词 `karaokeScreenOk(flatKp)` 与 `karaokeLyricsOk(flatKlv)`）
   - `karaokeScreenOk(flatKp: String): Boolean`：
     - 含 `rememberKaraokeLyricsStyle(`；`!flatKp.contains("0x66000000")`（整文件只有原 `:404` 一处 `0x66000000`，已 grep 核实）；含 `boundsInRoot()`；
     - `val kvCall = region(flatKp, "KaraokeLyricsView(", "KaraokeProgressLine(")`（`:406` 调用在 `:416` `KaraokeProgressLine(` 之前，区间内无其它声明）：含 `colors =` 与 `scrimColor = null`（保证页面不在 `KaraokeLyricsView` 上再叠 scrim）；
     - `val kpCount = Regex("""(?<![A-Za-z0-9_])KaraokeProgressLine\(""").findAll(flatKp).count()` 断言 **`kpCount == 2`**（`private fun KaraokeProgressLine(` 声明 1 次 + `:416` 调用 1 次；注释已剥除不会多算），且 `region(flatKp, "private fun KaraokeProgressLine(", "private fun MiniIconButton(")` 内 `occurrences(…, "Box(") == 3`（外框 + 轨道 + 填充，已核对 `:628/:635/:642` 正好 3 个 `Box(`）。
   - `karaokeLyricsOk(flatKlv: String): Boolean`（`KaraokeLyricsView.kt`，已核实函数顺序：`KaraokeLyricsView` `:57` → `KaraokeLyricsViewInner` `:81` → `internal fun karaokePacingFraction(` `:201` → `internal fun KaraokeLineText(` `:308`（**`KaraokeLineText` 是文件最后一个函数，用 `substringAfter` 到文件末尾截取**））：
     - `val outerBody = region(flatKlv, "fun KaraokeLyricsView(", "private fun KaraokeLyricsViewInner(")`：`paramListOf(flatKlv, "fun KaraokeLyricsView(")` 含 `colors: LyricColors? = null`、`shadow: Shadow? = null`、`scrimColor: Color? = null`；且 `occurrences(outerBody, "scrimColor = scrimColor") == 2`（两个 `KaraokeLyricsViewInner` 调用点 `:72/:75` 都具名透传！防只改一个 compact 分支）；
     - `val innerBody = region(flatKlv, "private fun KaraokeLyricsViewInner(", "internal fun karaokePacingFraction(")`：`paramListOf(flatKlv, "private fun KaraokeLyricsViewInner(")` 含上述 3 个默认参数；`occurrences(innerBody, "KaraokeLineText(") == 2`，且 `occurrences(innerBody, "highlightColor = colors?.sung") == 2`、`occurrences(innerBody, "baseColor = colors?.normal ?: Color.White") == 2`、`occurrences(innerBody, "shadow = shadow") == 2`（两处 `KaraokeLineText` 调用各自传齐三项）；
     - `val lineText = flatKlv.substringAfter("internal fun KaraokeLineText(")`：`paramListOf(flatKlv, "internal fun KaraokeLineText(")` 含 `shadow: Shadow? = null`；`occurrences(lineText, "TextStyle(shadow = shadow)") == 1` 且 `lineText.indexOf("TextStyle(shadow = shadow)") < lineText.indexOf("color = sungColor")`（证明阴影只加在底层 `color = baseColor` Text 上，顶层 `color = sungColor` Text 不加 `TextStyle`）。
   - 负自检：① 从 `innerBody` 删掉一处 `baseColor = colors?.normal ?: Color.White` 拼回后 `karaokeLyricsOk` 返回 false；② 在 `lineText` 末尾再拼 `TextStyle(shadow = shadow)` 拼回后返回 false；③ 把 `outerBody` 中一处 `scrimColor = scrimColor` 改成 `scrimColor = null` 拼回后返回 false。
5. **`lyrics_view_contract`**（`LyricsView.kt`；谓词 `lyricsViewOk(flatLy: String): Boolean`；已核对原 `NasMusicColors.Primary` 共 4 处 `:293/:349/:350/:426`，`:126/:132` 是 `TextSecondary`）
   - `paramListOf(flatLy, "fun LyricsView(")` 与 `paramListOf(flatLy, "private fun LyricsViewInner(")` 均含 `scrimColor: Color? = null`；`occurrences(flatLy, "scrimColor = scrimColor") == 2`（`:94/:97` 两个 `LyricsViewInner` 调用都在末尾具名追加 `, scrimColor = scrimColor`）；
   - `val roleBlock = region(flatLy, "val roleStyle = when {", "val fontSize = when {")`（**终点用下一个稳定 `val fontSize = when {`**——原 `:355` 紧随 `textColor`/`roleStyle` when 之后）：`roleBlock` 内 `indexOf("played ->") >= 0` 且 `indexOf("played ->") < indexOf("near ->")`；含 `LocalLyricsTheme.current.currentLine`、`LocalLyricsTheme.current.playedLine`、`LocalLyricsTheme.current.normalLine`、`LocalLyricsTheme.current.dimLine`；
   - 含 `val textColor = roleStyle.color` 与 `style = TextStyle(shadow = roleStyle.shadow)` 与 `fontSize = fontSize`；`occurrences(flatLy, "LocalLyricsTheme.current.currentLine.color") == 2`（`:293` `seekLineColor` 与 `:426` 指示器文字色；`roleStyle` 里写的是 `currentLine` 不带 `.color`，不会多算）；先断言 `occurrences(flatLy, "KaraokeLineText(") == 1`（`LyricsView.kt` 只有 `:375` 一处调用 `KaraokeLineText`），再取 `flatLy.substringAfter("KaraokeLineText(").take(900)` 窗口断言含 `highlightColor = LocalLyricsTheme.current.sungLine.color` 与 `shadow = roleStyle.shadow`；全文 `!flatLy.contains("NasMusicColors.Primary")`。
   - 负自检：交换 `roleBlock` 中 `"played ->"` 与 `"near ->"` 字符串顺序后拼回 `flatLy` 判负；删掉 `style = TextStyle(shadow = roleStyle.shadow)` 判负。
6. **`now_playing_wiring_contract`**（`NowPlayingScreen.kt`；谓词 `nowPlayingOk(raw: String, flat: String): Boolean`，`raw` 为未剥注释原文、`flat` 为剥注释压空白文本）
   - `occurrences(flat, "rememberImmersiveBackdropData(") >= 2`（横屏 `:454` + 竖屏 `:457` 各 1 次；`import` 语句末尾无 `(` 不会多算）；`occurrences(flat, "LyricsPageKind.IMMERSIVE") >= 2` 且 `occurrences(flat, "resolveWithScrim(") >= 2`；`occurrences(flat, "rememberPhotoLyricsResolution(info)") == 2`；
   - `val ptMatches = Regex(Regex.escape("PhotoLyricsTheme(")).findAll(flat).toList()`：`ptMatches.size == 2` 且每个匹配位置起 **200 字符窗口** `flat.substring(m.range.first, minOf(flat.length, m.range.first + 200))` 都含 `resolution =` 且**不含** `accent =`（顺带保护参数顺序检查）；
   - `occurrences(flat, "highlightMode = highlightMode") >= 2`；
   - 既有门禁保护判据：`region(raw, "// 歌词内容区域", "if (currentSong?.networkSource?.isRadioSong() == true)")` 含 `.weight(1f)` 且不含 `NasMusicColors.Surface`（与 `NowPlayingLandscapeGateTest:116` 完全同判据）；`flat.substringAfter("onSeekToLine = onSeek,").substringBefore("fadeMaskColor = if (isImmersiveMode)")` 非空且含 `longPressSeekEnabled = true`（与 `NowPlayingGestureQuickSelectGateTest:33` 完全同判据）。
   - 负自检：把 `raw` 中 `"// 歌词内容区域"` 删掉后 `nowPlayingOk` 返回 false（注意负自检拼回的是 `raw`，谓词内 `region(raw, …)` 找不到起点返回 `assertTrue(false)` 而非抛测试框架外的错——为避免 `assertTrue` 在 `nowPlayingOk` 内直接抛 `AssertionError` 中断负自检调用，**`nowPlayingOk` 内部查区间用非断言版 `safeRegion(s, a, b): String = if (s.indexOf(a) >= 0 && s.indexOf(b, s.indexOf(a) + a.length) > s.indexOf(a)) s.substring(s.indexOf(a), s.indexOf(b, s.indexOf(a) + a.length)) else ""`，空串自然使后续 `.contains` 为 false**；其它谓词的负自检只删内部片段不删 `region` 起止签名，故仍可用 `region`）；同理把 `flat` 中 `"longPressSeekEnabled = true"` 改为 `"longPressSeekEnabled = false"` 后 `nowPlayingOk` 返回 false。

> **统一实现细节（避免负自检因 `region` 内部 `assertTrue` 抛异常而变成「报错而不是返回 false」）**：所有布尔谓词 `xxxOk(...)` **内部一律用非断言版 `safeRegion`**（找不到起点/终点返回 `""`），而测试的正向主体先单独调用带 `assertTrue` 的 `region` 确认起止签名都存在（既给清晰报错信息，又保证负自检只返回干净的 `true`/`false` 布尔值）。测试类里同时提供 `region`（断言版）与 `safeRegion`（空串兜底版）两个 6 行小函数。

### 7.5 `PhotoLyricsWordGateTest` 改写（替换旧 `paletteCopyLine` 契约）

- 该文件使用 `@RunWith(RobolectricTestRunner::class)`（因为新增用例含运行时 `resolveWithScrim` 断言；原 3 个用例加 runner 后在 Robolectric 下同样跑绿，`contrastRatio` 不依赖设备）。
- **保留**：
  1. `已唱色必须与当前行色可区分且对比度达标`（保持原断言：默认 `PhotoAccent` vs `photoSungColor(PhotoAccent)` 断言 `≠`、向白提亮、`contrastRatio ≥ 3`、alpha 保持、`0.45` 提亮负自检；**保留** `photoSungColor(accent.copy(alpha = 0.5f))` 的 alpha 断言 `0.5f ± 1/255`——注意这条断言测的是 `photoSungColor` 函数本身对 alpha 的保留，与 `LyricColors` 内角色色全为不透明不冲突，不要误删）；
  2. `两处写真歌词接线点都透传 highlightMode`（保持原断言：横/竖两函数存在、`highlightMode = highlightMode` 计数 ≥ 2、全部替换成 `highlightMode = mode` 后判负）。
- **删除**：`PhotoLyricsTheme 的 karaokeHighlight 不得直接等于 accent`（依赖已删除的 `palette.copy`）以及不再使用的 `paletteCopyLine`/`highlightUsesSungColor` 私有成员。
- **新用例 `PhotoLyricsTheme 消费 LyricResolution 且无调色板覆盖`**：
  - 源码（`SourceText.stripComments` + `flatten`）断言：`PhotoLyricsTheme(` 参数段（`region(flat, "fun PhotoLyricsTheme(", "content:")` 或签名括号配对）含 `resolution: LyricResolution`；函数区间含 `resolution.colors.`、不含 `palette.copy(` 与 `LocalNasPalette provides`；
  - 谓词抽取为 `photoThemeConsumesResolution(flat: String): Boolean`（正/负自检共用）；负自检：把旧行 `val lyricsPalette = remember(palette, accent) { palette.copy(primary = accent, karaokeHighlight = accent) }` 拼进 `flatStage` 喂给 `photoThemeConsumesResolution` 必须返回 false（因为 `palette.copy(` 出现）；
  - 运行时契约：`LyricsColorResolver.resolveWithScrim(BackgroundStats.singleColor(Color.Black, null), NasPalettes.Dark, LyricsPageKind.PHOTO)` 输出 `current != sung` 且 `contrastRatio(current, sung) ≥ 3.0f`；再补黑/白两背景 `colors.current != colors.sung`。
- 类 KDoc 更新为「旧 P0 调色板覆盖已删，现由 `LyricResolution` 直接给 5 个角色色」。

### 7.6 `TvNowPlayingFeedbackGateTest` 调整

- `:83` 的 `region(vinyl, "fun ImmersiveCoverBackdrop(", "private fun rememberCoverAccent(")` 改为 `region(vinyl, "fun ImmersiveCoverBackdrop(", "internal fun rememberImmersiveBackdropData(")`（`src()` 已 `.replace(Regex("\\s+"), " ")` 压空白，故 `@Composable` 换行不影响精确匹配；前提按 §3.7 A 顺序把 `rememberImmersiveBackdropData` 紧随 `ImmersiveCoverBackdrop` 放在原 `rememberCoverAccent` 位置）。该测试的判据（SDK 分支 + `rememberBlurredCoverBitmap(` 回退 + 删回退负自检）不变。新增一条正向断言 `assertTrue(!backdrop.contains("rememberImmersiveBackdropData("))`（证明 region 确实没把后面的采样 Composable 包进来、区间未退化）。

### 7.7 不新增的测试与理由

- **不加 Compose UI 截图测试**：本仓测试栈以 Robolectric + 源码门禁为主，图形渲染截图在 CI 无设备可跑；颜色结果的正确性由 7.2/7.3 的纯函数断言覆盖，页面接线由 7.4 源码门禁覆盖，视觉由 §8 真机矩阵验收覆盖。
- **不测 `Modifier.blur` 对亮度分布的影响**：按 §3.2 记入验收（统计用未模糊缩略图，偏保守）。

---

## 8. 验收清单（实施完成后逐项勾选）

> 验收证据写入 `docs/technical-overview.md` §10（日期、分支/commit、设备、APK、命令输出、样本结果、遗留问题）；`CHANGELOG.md` 补一行**只写变更事实**。真机操作按 AGENTS.md 设备边界：电视由所有者验收，代理不主动操作。

### 8.1 自动化门禁（必须全绿）

> 2026-12-28 落地核对（`ee44a09`，v2.40.8 不升号）：以下自动化项实测全绿，真机项见 8.2。

- [x] `python scripts/kotlin_comment_balance.py` 通过（无未配对注释/花括号）。
- [x] `./gradlew.bat testDebugUnitTest --no-daemon "-Pkotlin.compiler.execution.strategy=in-process" --rerun-tasks` 全绿：**4335 例 / 0 失败 / 0 错误 / 1 skipped**；`BackgroundStatsTest`(9)、`LyricsColorResolverTest`(11)、`LyricsBackdropWiringTest`(6)、`PhotoLyricsWordGateTest`(3)、`TvNowPlayingFeedbackGateTest`(4)、`ThemeContrastTest`(3) 与既有门禁全过。
- [x] `./gradlew.bat lintDebug --no-daemon "-Pkotlin.compiler.execution.strategy=in-process"` 0 error（报告 381 warning，无新增 error；`app/build.gradle.kts` 保留 `ThreadConstraint`/`BlockingMethod` 关闭，移除后 `lintAnalyzeDebug` 24 分钟仍未结束）。
- [x] `./gradlew.bat assembleDebug --no-daemon "-Plofi.city=true" "-Pkotlin.compiler.execution.strategy=in-process"` 编译通过（本地带 E51；CI 关闭 `lofi.city` 也须通过编译）。需要出 release 包时另跑 `assembleRelease` 并遵守本地 E51 包不外传规则。
- [x] 无新增依赖（除既定版本升号与 lint 耗时豁免外 `app/build.gradle.kts` 无 diff）、未改 `CoverPaletteProvider`、未新建 `ImageLoader`、未引入 `BlendMode`；`git diff --stat` 只含计划内文件。
- [x] `python scripts/check_docs_links.py`（dead link 0）与 `python scripts/check_doc_parity.py --check`（两分支 docs 逐字节一致）通过；本轮后续修订在提交并同步私有分支后仍须复跑 parity。

### 8.2 真机/视觉验收矩阵

样本集：**10 张浅色封面 + 10 张高反差封面**（含纯白/亮黄/细碎高饱和）+ **写真 3 档亮度 × 横/竖 = 6 类**（暗/中/亮各 ≥1 张，建议 3:4 与 2:3 各一，覆盖 `ax≈0.422` 与竖屏 0.6/0.72）+ K 歌轮播图 ≥3 张（含纯白/高饱和）+ 1 个 MV 浮层用例；横屏 TV（3m 目视）与竖屏手机（或 1m 目视）各跑一遍。

| 页面 | 验收项 | 通过标准 |
|---|---|---|
| 普通播放页 | 5 态颜色/字号 | 与改造前逐项一致（current=Primary、played=TextSecondary@0.45、near=TextPrimary、else=TextSecondary；逐字高亮=karaokeHighlight）；无 `LocalLyricsTheme` 覆盖；`ThemeContrastTest` 绿 |
| 沉浸-封面/黑胶 | 20 张封面 × 横/竖 | 文本可读、无暗字压暗底/亮字压亮底；未达 0.90 的角色必有阴影可见；coverage <0.70 时出现 0.22 纯色局部蒙层且文字仍可读；无图/解码失败显示 `#14141A` 兜底背景且文字可读（文字色为按 `#14141A` 解析的设计色 `primary`/`textPrimary`/`textSecondary`，不是固定死白）；切歌不闪、不沿用上一首颜色；API<31 仍走软件模糊回退（`TvNowPlayingFeedbackGateTest` 绿 + 目视真模糊）；横屏非沉浸模式完全不变 |
| 沉浸-写真 | 6 类写真 × 横/竖 | 版面/清晰区/接缝/`LyricsScrim`/轮播均不变，仅文字颜色/阴影变化；逐字模式 `current` 与 `sung` 肉眼可区分且 `contrast ≥ 3.0`；暖橙 `PhotoAccent` 在不达标时允许换色；无图纯黑底、加载中 `#14141A` 无闪；换图不崩 |
| K 歌页 | 轮播换图 + 进度线 + 极端图 | 已删 `0x66000000` 歌词框（无黑框）；常规歌曲仍为 `textPrimary`/黄回归，极端亮/花图下文字仍可读（允许解析色/阴影/0.22 纯色蒙层）；10s 换图有 250ms 过渡、同歌不闪、换歌不沿用上一首颜色；`KaraokeProgressLine` 的 2dp 轨道 + 纯色 `Primary` 填充在亮/暗图上可见（不足时按 §3.7 C5 传 `trackColor` 改轨道色极性，不新增第二条）；长歌词两行布局不裁切 |
| MV 浮层 | 1 用例 | 仍保留 `0x66000000` 框与默认白/黄（与本方案「有意不一致」，不是漏改） |
| 异常/边界 | 无图、加载、解码失败、快速切歌/轮播、旋转 | 不崩溃、不闪白、不沿用旧歌颜色；竖屏↔横屏重算正确；手机紧凑模式字号恢复逻辑不变 |

### 8.3 性能/线程验收（代码审查 + 运行观察）

- [x] 主线程无 `Bitmap.getPixels` / `Palette.generate` / 图片解码（写真 `photoField` 只处理 6 个 `Color` 数值，可在组合期 `remember`）；新增解码/取色/像素采样全在 `Dispatchers.IO`（代码审查；严格模式/日志待真机观察）。
- [x] 新增 composable 的 key 不含 `progressMs` / `lyricTickMs`（源码审查）；K 歌 50ms 进度 tick 不触发采样/解析/主题重算。
- [x] K 歌同一 URL 连续出现只解码一次并命中 `LruCache(8)`；切换歌曲不泄漏大位图（`SampleThumb` 只留 64px 像素数组）；`EdgeBackdrop` 既有缓存行为不变。
- [ ] 5 分钟轮播/切歌无 OOM、无 `trying to use a recycled bitmap` 等 `IllegalArgumentException` crash（logcat 干净；记录设备与时间）——尤其验证「切歌后返回封面轮播/写真切换正常绘制」（验证没有误 recycle Coil 内存缓存共享位图）。

### 8.4 记录与交付

- [x] `docs/technical-overview.md` §10.491 已追加本次实现记录；真机视觉验收结论待所有者按 8.2 回填。
- [x] `CHANGELOG.md` 已在 `v2.40.8` 段记变更事实（不升版本号）。
- [ ] 验收证据（截图/日志/命令输出）归档到 `logs_temp/` 或文档指定位置（不提交含凭据的文件）。

---

## 变更记录

### V1.7 (2026-12-27)
- **按第五轮审阅（`docs/archive/lyrics-contrast-plan-review-2026-12-27-r5.md`）订正**：
  - **逻辑笔误（会直接改变实现行为）**：§3.6 步骤 4-3 的同侧条件原写作 `!side(normal) == !side(current)`——Kotlin 里 `!` 优先级高于 `==`，该表达式等价于 `side(normal) == side(current)`（**同侧**），与该步「异侧才重选」的语义正好相反；已改为 `side(normal) != side(current)` 并加防复发注释。
  - **消除残留自相矛盾**：§3.7 B1 开头仍写「`BuiltEdgeBackdrop` 可见性统一写 `internal`」、随后又自我推翻为必须公开，与 §3.6 API 变更表（已写死公开）冲突；已统一为「公开（不加 `internal`）」唯一表述。
  - **数值订正**：§7.3 第 7 条 `PhotoAccent` 对 `#6B6B6B` 的对比度由「≈2.26」订正为 **≈1.62**（float32 复算 1.6199；`#E4684C` L=0.2692 vs `#6B6B6B` L=0.1470）；其余 §3.3 六行亮度表与 §7.3 全部「实测」值经 float32 独立复算逐项吻合，未改。
  - **行号订正（按原行号定位会找不到）**：写真两处 `PhotoPortraitStage(` 调用 `:859`/`:2311` → **`:841`/`:2293`**（原行号实为 overlay 内的 `if (isRadio)`）；竖屏 `highlightMode = highlightMode` `:2331` → **`:2330`**；`KaraokeProgressLine` 内三个 `Box(` `:631/:638/:645` → **`:628/:635/:642`**；`object CompactSizes {` `:769` → **`:771`**（`:769` 是其 KDoc 内的一行）。
  - **事实表述订正**：`lyricsThemeData`（`Theme.kt:677`）是**非 Composable 纯函数**，用常量 `FontSize.DisplayLarge` = 41.sp（`:424`），**不按设备分档**；原文「TV 47sp」属 `DisplayLargeTv`（`:425`），只有 Composable 的 `FontSize.displayLarge()`（`photoLyricsThemeData` 用它）才按设备取 41/47。
  - **口径澄清**：§3.3 K 歌行与 §6 的「α=0.6 最亮 L≈0.1647 / `textPrimary` 4.16 / 黄 4.55」是 **y 恰为 0.5 的理论极值下界**；128 点网格（8 行中心 y=0.4375/0.5625 ⇒ α=0.625）实测最亮 L=0.1468、白字 5.33、`textPrimary` 4.54、黄 4.97，已在两处补注，结论（恒过 3.0、不换色）不变。
  - **落地同步（开发实施后回写）**：Coil 的 `Scale.FIT` 改以 `.apply { scale(coil.size.Scale.FIT) }` 设置，以通过既有 `NoFocusScaleGateTest`（禁 `.scale(` 误判 Modifier 焦点缩放）；§7.4 `vinyl_immersive_contract` 对应断言写 `loadBody.contains("scale(coil.size.Scale.FIT)")` 且 `!loadBody.contains(".scale(")`。
  - **补充提示**：§3.7 C5 补记 `KaraokePlaybackScreen.kt:641` 的「渐变进度填充」注释与 `:399` 同样是过时描述（实际 `:647` 为纯色 `NasMusicColors.Primary`）；§7 前言补「本文实测值按 Kotlin `Float`（32 位）复算，double 可能差 1 通道，断言请用容差或以实现实际值为准」。
### V1.6 (2026-12-27)
- **按第四轮审阅（`docs/archive/lyrics-contrast-plan-review-2026-12-27-r4.md`）订正**：
  - **编译与位图安全**：`buildColorField` 改返回 `ColorField` 后补齐 `buildEdgeBackdrop` 内 `field.bitmap` 绘制、2 处 `field.bitmap.recycle()`、`palette` 捕获与 `BuiltEdgeBackdrop` 返回，以及 `rememberEdgeBackdrop` 解包和 `List<ComposeColor>` 别名类型；`STAGE_FALLBACK` 改 `internal`；`rememberImmersiveBackdropData`/`loadImmersiveBackdropData` 顺序与 `TvNowPlayingFeedbackGateTest` region 终点写死；沉浸/K 歌 Coil 解码禁 `recycle()` 共享位图，统一 `.size(64, 64).scale(Scale.FIT)`（与 `.size(64)` 缓存 key 相同，经字节码核验 `Scale` 只做等比缩放）；`srcOver`/`mix` 改为 `Color(...)` 分量构造（Compose `Color` 无算术运算符），补 `SampleThumb`/`ColorSample`/`ColorSamples` 构造不变量。
  - **算法与兜底**：PHOTO 无达标 `current`/`sung` 配对时固定 `current = best(...)` 并用 `sungFallback(current)` 选 `sung`，取消「回退设计对」拉坏已达标 `current` 的行为；`scrimColor` 改为对黑/白 0.22 蒙层试算 `metrics` 覆盖率之和/最小值择优（取代单角色比 `p50` 极性）；`side()`/`dim` 同侧统一相对 `current`，`dim` 同侧候选加 `exclude`；`sungFallback` 排除与 `current` 同色项。
  - **视觉一致性**：阴影 `style` 改传 `TextStyle(shadow = …)`（替代 `LocalTextStyle.current.copy`，已反编译确认 tv-material `MaterialTheme` 不覆写 `LocalTextStyle`）；`KaraokeLineText` 只在底层 Text 加阴影（避免覆盖区阴影画两遍）；K 歌局部 scrim 移到 `:401` 歌词容器 Box 内、`KaraokeLyricsView` 收 `scrimColor = null`（消除双层 0.22 叠成 ≈0.39 并覆盖进度线区域），`band` 测量改 `boundsInRoot()`；`LyricsView` 显式传 `highlightColor` 并锁 `played` 在 `near` 之前。
  - **数值与测试规格**：重算 §3.3 沉浸三行（补回漏乘的照片层 `alpha=0.92`：0.10–0.90 白字 4.81 / `textPrimary` 4.09）与写真列中心/全网格数值，K 歌最低黄统一 4.55；修正 §7.2 Crop 测试弱断言（换 `[red,green,blue,yellow]` 防整图拉伸漏检）与 1×4 竖图 Crop 期望；§7.3 全部数值经模拟复算，新增第 7（防 PHOTO 回退）、8（scrim 试算择优）用例，负自检改可执行谓词，随机权重改离散精确值；新测试类统一加 `@RunWith(RobolectricTestRunner::class)`。
  - **第四轮复审后半程追加核验（反编译 Coil + 逐函数顺序核对）**：① 订正 Coil `Scale.FILL` 论证——反编译 `coil-base-2.5.0` `DecodeUtils.computeSizeMultiplier` 证实 `FIT`/`FILL` 只做等比缩放、均不拉伸成方形，改用 `.size(64, 64).scale(Scale.FIT)`（解码像素更少、与 `.size(64)` 内存缓存 key 完全一致零额外解码）；② 修 `LyricsThemeData` 在工厂函数命名实参里直接写 `dimLine`/`currentLine` 的 `Unresolved reference` 编译陷阱（先提局部 `val`，主构造器加默认值 `= dimLine`/`= currentLine`）；③ §7.4 门禁全面重写：全部在剥注释压单空格的 `flat` 上用代码标识符切片（严禁用 `// ── 内部实现` 等已剥掉的注释当终点），`fieldColors`/`src.recycle()` 顺序改为在 `rememberBody` 区间内比较（原来在全文 `indexOf("fieldColors")` 会恒命中顶部 data class 造成假绿），补 `LyricsViewInner`/`KaraokeLyricsViewInner` 两处透传、`KaraokeLineText` 底层阴影位置、`baseColor = colors?.normal ?: Color.White` 两处必传、`PhotoLyricsTheme(` 两个调用点逐一窗口检查，统一 `safeRegion` 让负自检返回干净布尔值而不抛断言异常；④ `SourceText` 补跨包 `import com.nasmusic.tv.testutil.SourceText`；⑤ `LyricResolution.scrimColor` 字段注释改为「黑/白试算择优」；⑥ `karaokeOverlays` 精确引用 `0xCC/255f=0.8f`/`0x99/255f=0.6f`（原写「误差 <0.16%」算错，二者精确相等）；⑦ `rememberKaraokeLyricsStyle` 删去与代码块重复的中间 `resolution` 行，锁定 `:401` 容器 Box 子节点顺序与 `KaraokeProgressLine` 本期不改参数签名。

  - **消除剩余二选一表述（直接订正收尾）**：锁定 `BuiltEdgeBackdrop` 可见性与 `buildEdgeBackdrop` 一致（public，防 public 函数暴露 internal 返回类型编译失败）、写真 `rememberPhotoLyricsResolution` 无条件放在 overlay lambda 顶层、K 歌采样与 scrim 矩形唯一指定 `:401` 容器 Box、`:427` 指示器样式原样保留不改、空歌词分支不铺 scrim、K 歌 `last` 返回条件写精确。
### V1.5 (2026-12-27)
- **按第三轮审阅（`docs/archive/lyrics-contrast-plan-review-2026-12-27-r3.md`）订正**：
  - **数值写实**：订正已播放行 `TextSecondary@0.45` 的对比度口径为「全局最高约 2.25（中灰≈1.0、白底 1.54），远低于 4.5」；K 歌渐变复算改为「有效底 L≈0.005–0.164，`textPrimary`/黄最低 4.16/4.56，恒过 3.0」，统一 §1.1 / §3.0② / §3.3 表 / §6。
  - **统一 scrim 与算法口径**：局部 scrim 统一为 `0.22` 纯色蒙层（UI 与 `BackgroundStats.applyScrim(..., 0.22f)` 同值，不再用 0.18/0.28 渐变）；`resolve` 统一用步骤 3 的 `best`（删除 `pick` 混用），`distinctSatisfied` 写死为 IMMERSIVE/PHOTO 四项互异 + PHOTO 逐字 ≥3.0、KARAOKE 仅 `normal ≠ sung`；写真档三档阴影保持不变；`ColorSamples` 预计算样本亮度。
  - **修正状态流/换歌语义**：`rememberImmersiveBackdropData` 不能直接依赖不随 key 重置的 `produceState`，改为 `(url, aspect)` 变化先回 fallback 再加载；K 歌 `samples` 用 `remember(songKey)` 清零（同歌轮播保留旧样式），`rememberAnimatedLyricColors` 提到 early return 之前无条件调用（消除条件 `remember` 槽表风险）。
  - **补齐实现契约与门禁**：`PhotoBackdropInfo` 的 `cleanWidthPx/cleanHeightPx` 降级只缩清晰方向；`EdgeBackdrop.fieldColors` 强制 alpha=1；`LyricsView`/`LyricsViewInner` 与 `KaraokeLyricsView`/Inner 的新参数在两个 compact 分支调用点都要透传；`KaraokeLineText` 两层 Text 显式用 `LocalTextStyle.current.copy(shadow = shadow)`；`mapThumb` 写死最近像素中心公式；`srcOver` 测试参数改为 `srcOver(White, Black, 0.46f)`；K 歌去框门禁改为整文件不含 `0x66000000`；修正 `KaraokeLineText` 调用行号（`:157`/`:175`）与 `LocalUiMode`/`UiMode` 导入说明。

### V1.4 (2026-12-27)
- **补齐开发级规格**：新增 §3.6 数据结构与 API 契约（`BackgroundStats` / `LyricsColorResolver` 签名、精确公式、固定 6 步求解顺序、API 变更表）、§3.7 文件级接线与状态流（A 沉浸 / B 写真 / C K 歌 / D 普通页，含 `resolvedLyricsThemeData` 与 `LyricsView` 取色改动）、§3.8 线程/缓存/性能/失败语义表；§4 各步骤改为引用 §3.6–3.8、§7、§8。
- **判据订正（相对 v1.3）**：
  - 「`current`/`sung` 可辨 ≥3:1」只在 **PHOTO** 逐字模式强制；沉浸 / K 歌只要求互异（沿用现有青/黄、白/黄色相区分，避免误改配色）。
  - 参与 `needsShadow` / `needsScrim` / `scrimColor` / `resolveWithScrim` 的角色按页面裁剪：K 歌只消费 `normal` / `sung`（`current` / `dim` / `played` 仅诊断、不影响兜底）；新增 `resolveWithScrim` 封装「最多一次 scrim 重解」并统一所有调用方。
  - 写真 768 样本的 128 个格点明确在「歌词矩形」内：横屏 `x∈[0.5,1]` 全高、竖屏 `y∈[0.6,1]` 全宽（`photoLyricRect`）；`singleColor(profile)` 同矩形；`luminancePercentile` 写死为加权 nearest-rank。
  - 候选链补 `Color.Black`（当前行 / 普通行 / 已唱链尾）与已唱链 `mix(首色, 黑, 0.65)`；`played = dim`（同色、不透明、门槛 4.5）；只把 `photoTextShadow` 改 `internal`、`PHOTO_LOW_QUALITY_SHADOW_BOOST` 保持 `private`。
  - 补 `PhotoEdgeExtension(edge)` 签名、`PhotoPortraitStage` 根 `BoxWithConstraints` 上提 `rememberEdgeBackdrop` / `isTv`、`PhotoLyricsTheme` 用 `resolution.colors` 替换 5 色；`LyricsView` 用 `androidx.tv.material3.LocalTextStyle.copy(shadow = …)`（已核对 tv-material 1.0.0-alpha10 存在）。
- **测试 / 验收规格**：新增 §7（`BackgroundStatsTest` / `LyricsColorResolverTest` / `LyricsBackdropWiringTest`、重写 `PhotoLyricsWordGateTest`、调整 `TvNowPlayingFeedbackGateTest.kt:83` 的 region 终点）与 §8（自动化门禁、20 封面 + 6 类写真 + K 歌 / MV 验收矩阵、TV 3m、性能线程、文档 / CHANGELOG 记录）。

### V1.3 (2026-12-27)
- **按复审报告（`docs/archive/lyrics-contrast-plan-review-2026-12-27-r2.md`）订正**：
  - **判据与样本口径**：写真 6 色 × 16×8 = 768 个等权样本（取代「6 色等权、min/median/max」），像素 16×8 = 128 点；`score` 直接在有效样本上算，`score ≥ 0.90` 不再退化为「6 色全过」；补 `LyricResolution`（coverage / minContrast / mixedPolarity / needsShadow / needsScrim）。
  - **门槛按 WCAG 分档**：28/40/50sp 3.0（当前行 3.5），22sp 常规字重（次要行、已播放行）改 4.5；订正「当前行 SemiBold」「已播放行 22sp」与「歌词全部是大字」的错误，补 0.10–0.90 白字最低 4.18 的预期兜底说明。
  - **写真当前行候选去掉 `photoSungColor`**（归已唱）：改为 `PhotoAccent → 同族压暗 0.35 → 同族提亮 0.75 → 白 → 近黑`；删「`contrast(current) ≥ contrast(normal) ≥ contrast(dim)`」裸对比度排序，改为同侧 + 互异 + 逐字 `contrast(current, sung) ≥ 3.0` 可辨（K 歌只查 `normal ≠ sung`）；写真已唱候选补 `photoSungColor(accent)` 分支并写明跳过 `palette.karaokeHighlight`。
  - **位置剖面**：`dim` 锚点改用 `cleanWidthPx/cleanHeightPx`（附 3:4 写真横屏 `ax≈0.422` 反例）；K 歌叠层改按 `#0C1222` src-over，不用纯黑 keep 乘式；补写真 `fieldColors == null` / `visiblePhoto == null` 单色样本降级。
  - **接口/步骤**：`photoTextShadow`、`PHOTO_LOW_QUALITY_SHADOW_BOOST` 改 `internal`；补非写真阴影数值 0.50/12dp/2dp；`PhotoLyricsWordGateTest` 改为断言新契约（旧 `palette.copy(...)` 正则必红）；补 `LyricsView` 取色点清单（`:293`/`:426` 等）与普通页基础 `lyricsThemeData` 保留 0.45 alpha。
  - **K 歌进度线**：`KaraokeProgressLine` 已有 `Hairline` 2dp 轨道 + 纯色 `Primary` 填充（非渐变），改为「复核可见性，不新增第二条轨道」。
  - **行号/事实**：`BACKDROP_SCRIM_ALPHA` `:156→:155`、`extractAccent` `:288-305→:287-301`、`LyricsView.kt:131` 是空歌词提示不是拖拽指示器、`ThemeContrastTest` `:36-71→:36-69`、`DECODE_MAX_PX/RADIUS_DIVISOR` 在 `CoverBackdropBlur.kt:16/18`、`KaraokeHighlight` 恒深色（K 歌被 `ForceDarkPalette` 包住）等。

### V1.2 (2026-12-27)
- **按审阅报告订正判据与合成口径**：`resolve` 改为**覆盖率 ≥ 90%**（大字 3.5/3.0，取代逐样本 4.5）；蒙层改为**位置 alpha 剖面**（沉浸 0.46 / 写真横屏 dim+列 0.60+底 0.55 / 竖屏 dim+底 0.72 / K 歌按 y 取值），补「接缝处 keep≈0.9、白 1.57/黑 1.17 无解」的复算与兜底路径。
- **补齐角色与注入点**：`LyricsThemeData` 扩 `sungLine`/`playedLine`；`LyricsView` 改读 `LocalLyricsTheme`、删 `LocalNasPalette` 兼容层（原 P1 并入）；已播放行去掉 `alpha=0.45` 改不透明派生色；加「极性 + 层级」约束（当前行 ≥ 普通行 ≥ 次要行）。
- **修正页面接点与漏项**：沉浸竖屏接点 `:2323`→`:2445`（`:2323` 属写真）；§1.2 表补竖屏两行；写真竖屏口径写 0.72；K 歌进度细线随删框单独补轨道；`KaraokeLineText` 新增 `shadow`/`style`；MV 保留框的「有意不一致」写明。
- **事实订正**：`ThemeContrastTest` 28 条 `PairSpec`（原写 18）；「`LyricsView` 不读 `LocalLyricsTheme`」限定为「歌词色不读」（指示器 `:131`/`:427` 读过）；`photoSungColor(accent)` 签名；采样复用/缓存与无样本降级；§6 补齐「① 选方案二」并新增两条实现取舍。
- **落地步骤**：新增第 2 步「改注入点」；单测补固定种子与 5 类用例（无解→阴影、位置剖面、played 不透明、层级/互异、K 歌恒白回归）；验收补样本集与调试开关。

### V1.1 (2026-12-27)
- **决策落地**：所有者在 6 项上拍板（方案二、K 歌换色并去黑底、写真暖橙可换、无设置项、封面/黑胶全屏统计、写真用 6 个取色）；§3 按拍板重写，§6 待确认项全部关闭。
- **设计细化**：`ColorSamples` 双来源（像素样本 / 6 色样本）；`EdgeBackdrop` 透出 `fieldColors`；K 歌删歌词框 `0x66000000`、`KaraokeLyricsView` 新增可选 `colors`；写明阴影/scrim 兜底只在 `score` 不达标时启用。

### V1.0 (2026-12-27)
- **方案评估**：对比「逐像素反色」与「背景统计 + 对比度选色」，给出推荐（方案二）与理由。
- **现状核对**：列出各歌词页面（普通/沉浸封面黑胶/沉浸写真/K 歌/MV 浮层）的渲染入口、文字颜色来源与背景实现（含文件:行号）。
- **落地计划**：公共统计层、选色纯函数、单测口径、各页面接入点、待确认项。
