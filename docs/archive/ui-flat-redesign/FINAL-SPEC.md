# NASMusicTV 扁平化 UI · 最终开发规格（v1.12）

> 状态：**开发基线** · 2026-12-18
> 代码基线：`main` / `versionName 2.39.52` / `versionCode 237`
> 视觉基线：[`prototype.html`](./prototype.html)（16 个 `Screen` + 全局搜索 + 三形态）
> 取代：`README.md` v1.11 与 `IMPLEMENTATION.md` v1.11 中与本文件冲突的条目；历史裁决仍保留在 README 附录 D。
> 适用范围：`app/src/main/java/com/nasmusic/tv/ui/**`、`res/values(-en)`、`data/prefs/AppPreferences.kt`、`data/model/Screen.kt`。
> 硬约束：minSdk 22 / ARMv7 / Android 5.1 继续可用；深色既有 hex 冻结，只追加 `hairline` / `hairlineStrong`。

---

## 0. 一页看懂

| 项 | 最终结论 |
|---|---|
| 风格 | **控件纯扁平**：按钮 / 图标钮 / chip / pill / 胶囊 / 播放控制 / 后端卡默认**无底色、无边框**；焦点才出现 3dp 主色环 |
| 容器 | 卡片 / 面板 / 设置分组卡 / 输入框 / 封面 / 弹层**保留 1px `hairline`**（控件层纯扁平，不等于零线条） |
| 焦点 | **固定描边**：3dp 主色环 + 列表行左 3dp 指示条；**无柔光带、无缩放**；无运行时开关 |
| 主操作 | 用**主色文字/图标**表达，不再用实底大按钮；每页最多一个主色动作 |
| 选中 | 主色文字 + 2px 下划线 / 左侧 3dp 条 / 勾选；不再用底色或边框表达选中 |
| 搜索 | 顶栏 `⌕` 弹层只做**输入 + 来源过滤 + 最近搜索 + 关闭**；**弹层不显示结果**；提交后进入曲库，歌曲/专辑/艺术家/发现/电台各 tab 按词过滤 |
| 我的 | 3 tab（收藏 / 歌单 / 下载）；收藏与下载有「播放全部」；歌单 tab 有「管理歌单」；手机端不再有头部队列/设置按钮 |
| 艺术家 | 详情内容区新增 **专辑 / 歌曲** 两个 tab |
| 发现 | 删除「为你挑选」，改为**筛选条件 + 筛选结果**（歌曲行），不再与首页推荐重复 |
| 歌单管理 | 入口：我的 → 歌单 → 管理歌单；设置 → 音乐来源 → 歌单 → 服务端歌单 |
| 竖屏播放 | 播放页**不显示 MiniPlayer**；五个播放控制键移到原 MiniPlayer 位置（底部导航上方） |
| 设置 | 12 分区 / 3 组；48 个分组卡（47 + 新增「歌单」卡）；缓存页 4 个统计卡；歌单卡含服务端歌单/推送到 NAS；百度网盘卡含「浏览网盘」 |
| 提示文案 | 删除「长按 OK = …」「BACK 返回」「行内按钮保留…」等操作提示、页面副标题中的非数据说明，以及「颜色越亮 = 播放越多 · 近 12 周」等图表图例；保留数据统计行 |
| 工作量 | **20–24 人日**（含 6–10 天真机复核与返工余量）；三个 release：`v2.40.0` 风格层、`v2.40.1` 区块层、`v2.40.2` 收口 |

---

## 1. 最终裁决（v1.11 → v1.12，E70–E78）

| # | 裁决 | 影响 | 代码落点 |
|---|---|---|---|
| E70 | **控件纯扁平**：控件无底色/无边框；焦点 3dp 环；容器保留 `hairline` | 推翻 v1.11「默认 surface1 + hairline、焦点 surface2 + ring」的控件默认态 | `FocusableSurface` 默认值、`SettingsChip`、`PlayerControls`、`MiniPlayer`、`VocalToggleButton`、`ServerConnectScreen` |
| E71 | **焦点固定描边**：删除 `OUTLINE_AND_SCALE` / 1.02 中间档 / 7dp 柔光带 / 缩放；固定 3dp 环 | 删除 `FocusEmphasis`、`LocalFocusEmphasis`、`focusEmphasis` 偏好（若已加）；删除 `FocusVisualPreference.highlightEnabled`（12 处）与 `focusHighlightEnabled`（24 处） | `FocusIndicator.kt`、`FocusableSurface.kt`、`GeneralSettingsSection.kt`、`NasMusicApp.kt`、`AppPreferences.kt` |
| E72 | **删除按钮样式档**：不引入 `uiStyle` / 按钮描边档 / 底色档；固定纯扁平 | 不新增运行时样式开关；不做双轨 | 不新增偏好；Phase 0 不建 `focusEmphasis` |
| E73 | **搜索只做入口**：弹层只保留输入/来源/最近/关闭；结果落曲库各 tab；per-tab 过滤取消 | 新建 `GlobalSearchDialog`；`LibraryScreen` 增加 query 状态与过滤；删除搜索 tab 的 per-tab 过滤 | `LibraryScreen.kt`、`SearchTab.kt`、`MainViewModel.kt`、`AppPreferences.searchHistory` |
| E74 | **我的页 3 tab + 播放全部 + 管理歌单**；手机端去掉头部队列/设置；网盘/推送入口在设置来源 | 新增 `MineTab`、工具行；删除 `MineQuickLink` 的网盘/推送；手机端不渲染头部动作 | `MineScreen.kt`、`AppRoot.kt`、`SourcesSettingsSection.kt` |
| E75 | **发现页去推荐**：删除「为你挑选」，保留六组筛选 + 筛选结果；**艺术家加专辑/歌曲 tab**；**歌单管理入口** | 删除推荐卡；新增筛选结果行；`ArtistDetailScreen` 加 tab；Mine/Settings 加入口 | `LibraryScreen.kt`、`ArtistDetailScreen.kt`、`MineScreen.kt`、`SettingsScreen.kt` |
| E76 | **竖屏播放页去 MiniPlayer**，五键底栏；删除操作提示；缓存统计；设置 47 组 | `AppRoot` 在 `NowPlaying` 不渲染 MiniPlayer；`NowPlayingScreen` 竖屏底栏；`CacheSettingsSection` 统计卡 | `AppRoot.kt`、`NowPlayingScreen.kt`、`MiniPlayer.kt`、`CacheSettingsSection.kt`、`SettingsScreen.kt` |
| E77 | **Badge 纯文字**：NAS / ♪ FLAC / 已同步 / 仅本地等去边框去底 | 统一 `.badge` / `SourceBadge` / `QualityBadge` 为文字 | `SourceBadge.kt`、`QualityBadge.kt`、`SettingsComponents.kt` |
| E78 | **删除两组可选项**：焦点强调只保留「描边」；按钮样式只保留「纯扁平」 | 原型侧栏不再有这两组开关；文档不再提供运行时选择 | 不新增偏好；不建 `FocusEmphasis`；不建 `uiStyle` |

> 说明：E70 的「容器保留 hairline」是当前裁决。若后续要求**全纯扁平**（连卡片/面板/输入框也去边框），按 §10 R1 的收口结论另行开轮，不在本期范围。

---

## 2. 设计令牌

### 2.1 颜色

| token | 深色 | 浅色 | 用途 |
|---|---|---|---|
| `surface0` | `#0C1222` | `#F3F5F9` | 页面底 |
| `surface1` | `#162032` | `#FFFFFF` | 面板 / 卡片 / 弹层 |
| `surface2` | `#1E2D42` | `#E7ECF3` | 卡内块 / 输入框 / 选中底（仅容器） |
| `hairline` | `#3A4F6B` | `#AAB9CC` | 容器描边；对 `surface1` ≥ 1.8、对 `surface2` ≥ 1.6 |
| `hairlineStrong` | `#4A5A72` | `#94A3B8` | 分隔线 / 选中未聚焦描边 |
| `primary` | `#2DD4BF` | `#0F766E` | 唯一强调色；焦点环、主操作、选中文字 |
| `onPrimary` | `#0C1222` | `#FFFFFF` | 主色实底上的前景（仅弹层/必要处） |
| `textPrimary` | `#E8EDF5` | `#0F172A` | 正文 |
| `textSecondary` | `#8899B0` | `#475569` | 次级信息 |
| `danger` | `#F87171` | `#B91C1C` | 错误文字/图标 |
| `warning` | `#FBBF24` | `#B45309` | 警告文字/图标 |
| `success` | `#34D399` | `#047857` | 成功文字/图标 |
| `secondary` | `#60A5FA` | `#1D4ED8` | 仅数据可视化，不用于按钮 |

规则：
- 状态色只出现在**图标 + 文字**或 ≤20% 不透明底色；禁止大面积实底。
- 实底状态色必须用 `onDanger` / `onWarning`；不得写 `Color.White` / `Color.Black`。
- 控件不得使用 `surface2` 实底表达默认态；`surface2` 只给容器/输入框。
- 焦点可辨性由 `primary` 承担（深 8.77:1 / 浅 5.47:1 ≥ 3:1）；`hairline` 是装饰边界，不按 3:1 判定。

### 2.2 形状

```kotlin
object FlatShape {
    val none = RoundedCornerShape(0.dp)      // 通栏条、分隔
    val xs   = RoundedCornerShape(4.dp)      // 徽标（已改纯文字，可保留给角标）
    val sm   = RoundedCornerShape(8.dp)      // 按钮、输入、封面、图标底板
    val md   = RoundedCornerShape(14.dp)     // 卡片、弹层
    val lg   = RoundedCornerShape(20.dp)     // 大容器（设置侧栏、对话框）
    val pill = RoundedCornerShape(percent = 50) // chip、开关、进度条端
}
```

- 半径档 5 个（`none/xs/sm/md/lg`）+ `pill` 形状；`md=14.dp` 不强制落 4dp 栅格（栅格只约束间距）。
- 纯扁平不改半径：按钮 8、chip pill、卡片 14、弹层 14、封面 8。
- 同一层只用同一档：外壳 > 内部元素。

### 2.3 间距

```kotlin
object FlatSpace {
    val s1 = 4.dp;  val s2 = 8.dp;  val s3 = 12.dp; val s4 = 16.dp
    val s5 = 24.dp; val s6 = 32.dp; val s7 = 48.dp; val s8 = 64.dp
}
```

- 页面级边距继续用 `pagePadding()`，不新造第二套口径。
- 非栅格值 6/10/14/18 归并到最近档；尺寸类（22/27/28/36/40/60/72/80/88）进 token 命名，不留裸字面量。

### 2.4 排版

字号数值不动（8 档 × 2 形态 + 用户缩放）；新增 5 个语义角色：

| 角色 | 取现档 | 字重 | 颜色 | 用途 |
|---|---|---|---|---|
| `Display` | `DisplayLarge` / `Display` | Bold | `textPrimary` | 播放页歌名、页面主标题（每屏 ≤1） |
| `Title` | `Subtitle` | SemiBold | `textPrimary` | 区块标题、卡片标题、对话框标题 |
| `Body` | `Body` | Normal | `textPrimary` | 列表项、正文 |
| `Meta` | `Small` | Normal | `textSecondary` | 艺术家、时长、计数 |
| `Label` | `Caption` | Medium，0.6sp 字距；仅拉丁大写 | `textSecondary` | 分区标题、徽标、单位 |

- `FlatType` 必须包 `FontSize.*()` 与 `LocalFontAdjustment`，不得写死 sp。
- 数字一律 `fontFeatureSettings = "tnum"`。
- 同屏最多 3 个字号档（Display 例外）；层级优先用字重/颜色，其次字号。

### 2.5 动效

```kotlin
object FlatMotion {
    const val INSTANT  = 90    // 按压反馈
    const val QUICK    = 150   // 焦点态切换
    const val STANDARD = 220   // tab 滑动、卡片展开
}
```

- 曲线统一 `CubicBezierEasing(0.2f, 0f, 0f, 1f)`。
- **不做焦点缩放**；不做页面切换过渡（`AppRoot` D10 决策）。
- 按压不做缩放：用内容色/透明度 150ms 反馈（纯扁平）。
- 白名单：黑胶转速、Shimmer、K 歌/写真舞台环境动画保留原值。

### 2.6 焦点与图标

```kotlin
object FlatFocus {
    val ringWidth = 3.dp   // ⛔ 不降到 2dp（FocusIndicator.kt:78 真机结论）
    val barWidth  = 3.dp   // 列表行左指示条
    // ⛔ 不设 haloWidth / emphasisScale：固定描边、无柔光带、无缩放
}
object FlatIconSize {
    val small = 16.dp; val medium = 20.dp; val large = 24.dp
    val smallTv = 20.dp; val mediumTv = 25.dp; val largeTv = 30.dp
}
```

- 焦点：`drawBehind` / `border` 3dp 主色环；列表行加左 3dp 条；不占布局宽度。
- 焦点时内容色不变（保持 `textPrimary` / `primary`），只加环/条。
- 图标统一 `Icons.*` + `Icon(tint=…)`；图标位符号为 0；文案排版符入白名单。
- 图标不得加底色/边框；16/20/24 三档（TV 20/25/30）。

### 2.7 控件纯扁平规则（十条）

1. 控件默认 `background = Color.Transparent`、`border = 0`。
2. 焦点：3dp `primary` 环（`boxShadow`/`drawBehind`，不改变布局）；行加左 3dp 条。
3. 主操作：`primary` 文字/图标；不加实底；每页最多一个主色动作。
4. 选中：`primary` 文字 + 2dp 下划线（tab/chip）或左 3dp 条（侧栏/预设）或勾选（后端卡）。
5. 按压：内容色/透明度 150ms；不缩放。
6. 禁用：内容 40% 透明度；不加底/框。
7. 容器：`surface1` + 1px `hairline`；不加阴影/发光/渐变。
8. 输入框：`surface1` + 1px `hairline`（表单边界；全纯扁平另开轮见 §10 R1）。
9. Badge：纯文字 `textSecondary`；无边框、无底色、无 padding 胶囊。
10. 分隔线：只用于表格行/列表行/顶栏与内容之间；不给每个卡片包框。

---

## 3. 组件规格

### 3.1 总表

| 组件 | 默认 | 焦点 | 选中 | 按压 | 禁用 | 备注 |
|---|---|---|---|---|---|---|
| Button（次） | 透明、无框、`textPrimary` | 3dp `primary` 环 | — | 内容色/透明度 150ms | 40% | 图标 + 文字；不填底 |
| Button（主） | 透明、`primary` 文字/图标 | 3dp `primary` 环 | — | 同上 | 40% | 每页 ≤1 个 |
| IconButton | 透明、`textSecondary` | 3dp 环 | — | 同上 | 40% | 44×44；TV 48×48 |
| Chip | 透明、`textSecondary` | 3dp 环 | `primary` 文字 + 2dp 下划线 | 同上 | 40% | 高度 36；pill |
| Pill | 透明、`textPrimary`；图标 `primary` | 3dp 环 | — | 同上 | 40% | 高度 44；T2 模式 |
| Capsule | 透明；封面 + 文字 + 播放点 | 3dp 环 | — | 同上 | 40% | 顶栏迷你播放 |
| Badge | 纯文字 `textSecondary` | 不可聚焦 | — | — | — | 无框/无底/无 padding |
| Card | 透明；封面 1px `hairline` | 3dp 环 | — | 同上 | 40% | 不包卡片框 |
| Row | 透明 | 3dp 环 + 左 3dp 条 | `primary` 文字 | 同上 | 40% | 行高 64 |
| Panel / GroupCard | `surface1` + 1px `hairline` | — | — | — | — | 容器，不聚焦 |
| Input | `surface1` + 1px `hairline` | 3dp 环 | — | — | 40% | 表单边界；见 §10 |
| Switch | 轨道 `surface2` / 开 `primary` | 3dp 环 | — | 滑块 90ms | 40% | 无边框 |
| Progress | 轨道 `hairline` + `primary` 填充 | 聚焦出圆球 + 轨道加粗 | — | — | — | ±15s；不新增长按加速 |
| Dialog | `surface1` + 1px `hairline` + scrim | 3dp 环 | — | — | — | 无阴影 |
| Table | 行间 1px `hairline`；无外框 | 行 3dp 环 | — | — | — | 设置/歌单/统计 |
| Empty | 图标 + 文字 + 一个文字动作 | 3dp 环 | — | — | — | 空态必须有动作 |

### 3.2 Button / IconButton

```kotlin
// 目标形态：不传 containerColor / focusedContainerColor / focusedScale
FocusableSurface(
    onClick = onClick,
    shape = FlatShape.sm,
    containerColor = Color.Transparent,
    focusedContainerColor = Color.Transparent,
    focusedContentColor = LocalContentColor.current, // 不变色
    focusedScale = 1f,
    pressedScale = 1f,
    showFocusBorder = true,
) { Row { Icon(...); Text(...) } }
```

- 主按钮：`contentColor = NasMusicColors.Primary`；图标/文字同色。
- 次按钮：`contentColor = TextPrimary`；图标可用 `TextSecondary`。
- 竖屏 `PhonePortrait`：带图标的动作按钮（播放全部 / 加入队列 / 下载全部 / 添加到歌单 / 清空 / 返回上级 / 年度报告等）只显示图标，文字转 `contentDescription`；无图标按钮保留文字。TV/横屏不改变。
- 焦点环由 `FocusableSurface` 内部统一绘制；调用点不得再传 `focusedContainerColor` / `focusedContentColor` / `focusedScale`。
- `pressedScale` 保留参数但固定 1f；按压反馈走内容色/透明度，不做 `graphicsLayer` 缩放。

### 3.3 Chip / Pill

- Chip：高 36、pill、透明底；选中 `primary` 文字 + 2dp 下划线（`drawBehind`，不占布局）。
- Pill（T2 模式）：高 44、透明底、图标 `primary` + 文字 `textPrimary`；无选中态。
- 所有 chip 不填 `surface2`；选中不得用边框/底色。

### 3.4 Card / Row / Panel

- Card：封面 1:1 + 1px `hairline`；标题/副标题在封面下；卡片本身无背景/边框；焦点 3dp 环。
- Row：高 64；左侧 3dp 指示条只在焦点出现；行内动作图标透明；无行分隔线（列表靠间距），表格/设置行用 1px `hairline`。
- Panel / GroupCard：`surface1` + 1px `hairline` + 14dp 圆角；内部行不再包框。
- 设置分组卡保留 `hairline`；行之间用 1px `hairline`；组标题 `Label`。

### 3.5 Badge

```kotlin
// 目标：纯文字，无 border/background/padding 胶囊
Text(
    text = label,
    color = NasMusicColors.TextSecondary,
    fontSize = FontSize.small(),
    fontFamily = FontFamily.Monospace,
)
```

- 适用：NAS、♪ FLAC 1.4M、已同步、仅本地、FLAC、34、420 MB、LAN、标准 0。
- 多个 badge 之间用 8dp 间距或 `·` 分隔；不再有胶囊形状。

### 3.6 焦点 / 按压 / 选中 / 禁用

| 状态 | 表达 |
|---|---|
| 默认 | 透明底、无框、无阴影 |
| 聚焦 | 3dp `primary` 环；行加左 3dp 条；内容色不变 |
| 选中 | `primary` 文字 + 2dp 下划线 / 左 3dp 条 / 勾选 |
| 选中+聚焦 | 选中表达 + 3dp 环（下划线可保留） |
| 按下 | 内容色/透明度 150ms；不缩放、不填底 |
| 禁用 | 内容 40% 透明度；无底/框 |
| 高对比 | `hairline → hairlineStrong`；焦点环 3dp；取消半透明容器 |

- 焦点环用 `boxShadow` / `drawBehind`，不改变布局；不得用 `border` 增加 1px 导致抖动。
- 焦点环对 `surface0` / `surface1` / `surface2` 均 ≥ 3:1（深/浅两套都验）。
- 列表行左条用 `Modifier.flatFocusBar()`，不占布局宽度。

### 3.7 输入 / 开关 / 进度 / 弹层

- Input：`surface1` + 1px `hairline`；焦点 3dp 环；高度 44；placeholder `textSecondary`；错误文字 `danger`。**当前保留边框**；全纯扁平另开轮见 §10 R1。
- Switch：轨道 `surface2`（开 `primary`），滑块 `onPrimary`；无边框；焦点环。
- Progress：轨道 `hairline`，已播 `primary`；聚焦时圆球出现、轨道 6dp；←/→ ±15s；不新增长按加速。
- Dialog / Search：scrim `rgba(7,11,20,.78)` + `surface1` + 1px `hairline` + 14dp 圆角；无阴影；关闭用 `×` / Esc / 点遮罩。

---

## 4. 页面规格

> 视觉以 [`prototype.html`](./prototype.html) 为准；本节给开发可执行的位置、状态与交互。三形态：TV 1280×720、手机横屏 960×432、手机竖屏 390×844。

### 4.1 首页 `Screen.Home`

- 顶栏：品牌 `♪ NAS Music` + 首页/曲库/我的/设置 + 右侧胶囊/搜索/队列；手机横屏加方向切换。
- 首屏顺序：`已连接 · 我的NAS · Jellyfin` → Hero → 最近播放 → 最新添加 → 我的收藏 → 为你推荐（随心听 / 智能电台两子行）→ 底部统计行。
- Hero：120dp 封面；歌名 32；艺术家 15；进度 4dp + 01:24/04:12；`播放` 主色文字/图标（唯一主色动作）+ `队列` 次动作；右侧天气图标 + 24° + 多云 + `天气电台`。
- 统计行：`专辑 128 · 艺术家 46 · 歌曲 1,284 · 收藏 87`（数据，不是提示文案）。
- 首焦点：Hero `播放`；开机→出声 1 跳。
- 不显示：欢迎大标题、4 张统计卡、快捷 3 键。

### 4.2 曲库 `Screen.Library`

- 5 tab：专辑 / 艺术家 / 歌曲 / 发现 / 电台；计数：128 / 196 / 1,284 / — / —；**无搜索/风格/年代/分类 tab**。竖屏 5 tab 同行：字号 14、间距 12、计数 10.5，不换行/不裁切。
- 工具行：标题 + 计数；右侧 `播放全部`（该页唯一主色动作，仅在有结果时显示）；**无排序/数量 select**（现有系统没有用户可切换排序或数量过滤，原型中的排序/数量按钮已删除；A-Z 分组为本地首字母索引）。
- 专辑/艺术家/歌曲：网格 6 列（TV）/3 列（竖屏）；A-Z 索引 24dp 宽，当前字母主色实心方块；A-Z 仅在无搜索词时显示。
- 发现：6 组筛选 chip（语种/纯音乐/年代/情怀/风格/主题，每组含「所有」；选项来自 `BrowseDimension`）+ `筛选结果 N 首` + 歌曲行（8 行）；`DiscoverFilterState` 随 chip 变化重算；**不显示「为你挑选」/换一批**；`播放全部` 播放筛选结果。
- 电台：6 张电台卡（图标+名称+说明）；按搜索词过滤。
- 搜索态：顶部 `搜索 “q” · 歌曲 N / 专辑 N / 艺术家 N` 横幅 + `清除`；各 tab 按词过滤；歌曲行带来源 badge（本地/网络/网盘）；无结果给空态 + 清除。
- 首焦点：网格第一格（搜索态：第一条结果）；搜索词存在时 A-Z 隐藏。

### 4.3 正在播放 `Screen.NowPlaying`（TV / 手机横屏）

- 左栏 380dp：标题 + 收藏 + 下载（图标）；专辑名；300dp 封面（点击=写真唯一入口，↑↓ 切封面/黑胶/写真）；艺术家；信息行（ℹ/重新解析/NAS/♪ FLAC 1.4M，badge 纯文字）；1px hairline；T1 五键（队列快切/上一首/播放/下一首/循环）；T2 三 pill（频谱/K歌/MTV）。
- 右栏：T3 四个 chip 右对齐（当前歌词源 ▾ / 逐字 / A+ / 定时）；歌词（当前行主色）；进度条（常态无圆球，聚焦出现；±15s）。
- 纯扁平：T1/T2/T3 全部无底无框；主播放键主色图标 + 焦点环；其余图标 `textSecondary`；封面保留 1px hairline。
- 写真：封面点击唯一入口；不新增左栏按钮。
- 首焦点：T1 播放键。

### 4.4 正在播放（手机竖屏）

- **不渲染 MiniPlayer**；底部导航上方渲染 `PortraitNowPlayingBar`：队列快切 / 上一首 / 播放 / 下一首 / 循环，五键等距；播放键主色图标 + 焦点环，无实底。
- 页面内容：标题 + 收藏/下载/更多；封面 180；艺术家；信息行；T3 chips；歌词区（占据剩余高度，完整 7 行）；进度条。T2 模式 pill 竖屏隐藏（由「⋯ 更多」兜底）。
- 进度条紧贴底部五键栏上沿（间距 0–2dp，页面内容区底部不再留 padding）；歌词区 `weight(1f)` 吃掉剩余高度，加大可见行数。
- 进度条必须在首屏可见（不被底栏遮挡）。
- 底栏高度 64；底部导航 64；页面内容区高度 = 屏高 − 顶栏 56 − 底栏 64 − 导航 64。

### 4.5 我的 `Screen.Mine`

- 标题「我的」；Mine 自身头部不显示队列/设置快捷按钮（全局顶栏的队列/设置与底部导航不受影响）。
- 3 tab：收藏 87 / 歌单 12 / 下载 34。
- 工具行：
  - 收藏：`收藏 87 首` + `播放全部`（主色）。
  - 下载：`下载 34 首` + `播放全部`。
  - 歌单：`歌单 12 个` + `管理歌单`（跳 `Screen.PlaylistManagement`）。
- 收藏/下载：歌曲行（封面 44、标题/艺术家、时长、收藏/更多或删除/更多）；歌单：4 列歌单卡 + 新建歌单卡。
- 不显示：网盘/推送到 NAS 快捷入口（在设置→音乐来源）。
- 首焦点：第一条歌曲 / 第一张歌单卡。

### 4.6 播放队列 `Screen.Queue`

- 标题 + `18 首 · 总时长 1 小时 16 分` + 右侧 `清空`（次动作，纯文字）。
- 行：序号/封面/标题/艺术家/时长/上移/下移/删除；当前播放行标题 `primary`，**不再用边框**（可保留左侧 3dp 条或播放点）。
- 长按 OK = 上下文菜单（上移/下移/删除）；行内按钮保留为保底；真机验证通过前不删行内按钮。
- 删除所有操作提示文案（「长按 OK = …」「BACK 返回…」）。
- 首焦点：第一行。

### 4.7 设置 `Screen.Settings`

- 侧栏 264dp；3 组：播放体验（通用/播放/歌词与K歌/视觉效果/照片墙）、内容与来源（音乐来源/下载/缓存）、系统与维护（网络高级/数据/关于/日志）。
- 12 个分区；48 个分组卡（47 原有 + 新增「歌单」卡）；约 104 行；无「搜索设置」。
- 行：标题 + 描述 + 右侧控件（switch / 值 / chip / 按钮）；行间 1px hairline；分组卡 `surface1` + hairline。
- 纯扁平：行内 switch/chip 无底无框；选中 chip 主色文字 + 下划线；侧栏选中项主色文字 + 左 3dp 条（无底色）。
- 缓存页：顶部 4 个统计卡（总占用 2.0 GB / 封面 1.2 GB / 歌词 86 MB / 剩余 28.6 GB），下方缓存策略/占用/清理/NAS 缓存/网盘索引。
- 音乐来源页：新增「歌单」卡含「服务端歌单」（跳 `PlaylistManagement`）与「推送到 NAS」；百度网盘卡新增「浏览网盘」（跳 `Screen.Netdisk`）；网络音乐源逐源开关；Jamendo Client ID；默认源。
- 首焦点：侧栏当前分区项；切换分区后焦点跟随当前项。

### 4.8 连接 `Screen.ServerConnect`

- 标题；5 张后端卡：Jellyfin / Navidrome / Subsonic / 道理鱼音乐 / 飞牛音乐。
- 后端卡：纯扁平，无底/无框；选中用**主色名称 + 勾选**（右上角 ✓）；焦点 3dp 环。
- 竖屏紧凑型：后端卡 2 列、高 46dp，只保留图标 + 名称，隐藏各音乐库说明文字（TV/横屏保留说明）。
- 表单：服务器地址/用户名/密码/显示名称（输入框保留 1px hairline）；连接状态绿点 + `连接正常 · 42 ms`。
- 动作：`测试连接`（次）、`连接`（主色文字/图标）；不显示「无需 NAS 也能听…」提示。
- 首焦点：第一张后端卡。

### 4.9 专辑详情 `Screen.AlbumDetail`

- 头部：180dp 封面 + 标题 + 艺术家/年份/曲数/时长/格式。
- 动作：`播放全部`（主色）+ `加入队列` / `下载全部` / `添加到歌单`（次）。
- 歌曲行：序号/标题/艺术家/时长/收藏/更多；长按上下文菜单（加速路径，行内按钮保底）。
- 删除「长按行 = …」提示文案。
- 首焦点：`播放全部`。

### 4.10 艺术家详情 `Screen.ArtistDetail`

- 头部：圆形头像 160（竖屏 120）+ 名称 + `46 张专辑 · 512 首` + 4 动作（播放全部/加入队列/下载全部/添加到歌单）；竖屏动作按钮只显示图标，文字转 `contentDescription`。
- 内容区 tab：**专辑** / **歌曲**（并排，计数）；默认专辑。
  - 专辑：6 列网格，仅该艺术家专辑（演示 6 张）。
  - 歌曲：歌曲行（序号/标题/专辑/时长），显示该艺术家全部歌曲（演示 7 首）。
- 首焦点：`播放全部`；切 tab 后焦点保持在 tab 或首行（实现取 `requestFocus` 到 tab）。
- 新增状态：`artistTab: ALBUMS | SONGS`。

### 4.11 歌单管理 `Screen.PlaylistManagement`

- **入口**：
  1. 我的 → 歌单 → 管理歌单；
  2. 设置 → 音乐来源 → 歌单 → 服务端歌单。
- 标题 + `新建歌单`（主色）/ `导入` / `导出全部`。
- tab：本地歌单 12 / 服务端歌单 8。
- 表格：名称/曲目/更新时间/状态/操作；行间 hairline；无外框。
- 操作：本地歌单新建/删除/播放/移除歌曲按现有 `PlaylistManagementScreen` 接线；服务端歌单、导入、导出、推送无现有能力时按钮禁用并显示原因（原型为视觉占位）。
- 删除「推送本地歌单到 NAS：…」提示文案。
- 首焦点：第一行。

### 4.12 均衡器 `Screen.Equalizer`

- 左：预设列表（默认/流行/摇滚/爵士/古典/人声/自定义）；选中 = 主色文字 + 左 3dp 条。
- 右：10 段垂直滑块（31–16k）+ 前级 + `保存`（主色）。
- 首焦点：当前预设；BACK 回来源（`equalizerOrigin`：当前入口 设置→播放 → 回设置播放分区；若播放页入口启用 → 回 `NowPlaying`；无来源回设置）。

### 4.13 网盘 `Screen.Netdisk`

- 面包屑 `网盘 / 音乐 / 无损`；`返回上级` / `刷新` / `播放全部`。
- 行：文件夹/音频文件；大小/时长/下载/更多；纯文字 badge。
- 首焦点：第一行。

### 4.14 天气电台 `Screen.WeatherRadio`

- 天气 Hero：地点/24°/多云/湿度/风/时间 + `播放全部`（主色）+ `换一批`。
- 心情 chip：晴朗/雨天/夜晚/清晨；选中主色文字 + 下划线。
- 电台歌单：8 行歌曲。
- 首焦点：`播放全部`。

### 4.15 播放统计 `Screen.PlayStats`

- KPI：总播放 1,284 / 不同歌曲 642 / 艺术家 87 / 累计 96h。
- 播放热力图（12 周 × 7 天；亮度编码，不显示文字图例/说明行）+ 最常听艺术家（5 行）+ 风格分布（2 列 5 行）。
- `年度报告`（次动作）。
- 首焦点：`年度报告`。

### 4.16 快选统计 `Screen.QuickPickStats`

- 标题 `快选统计 · 专辑`；KPI 条目 42 / 总选择 318；`清空记录`。
- 列表：条目/次数/最近使用；行内次数条（主色）。
- 首焦点：第一条记录。

### 4.17 元数据清理 `Screen.MetadataCleanup`

- tab：编辑 6 / 重复 3；不设界面「关闭」按钮，使用系统返回 / BACK 关闭。
- 问题行：警告图标 + 标题 + 说明 + `修复/忽略` 或 `保留第一份/第二份`。
- 首焦点：第一条问题。

### 4.18 全局搜索（弹层，不是 `Screen`）

- 入口：顶栏 `⌕`、键盘 `/`、曲库搜索态复用；**唯一搜索入口**。
- 弹层内容：输入框（自动聚焦）、`搜索` 主色文字按钮、`×` 关闭、来源 chip（NAS / 本地 / 网络音乐 / 百度网盘 / Jamendo，可多选；`全部` 一键点亮）、最近搜索（5 条）。
- **弹层不显示结果**；Enter 或 `搜索` 提交。
- 提交：关闭弹层 → `Screen.Library` → `libraryTab = SONGS` → `query = 输入`；各 tab 过滤：
  - 歌曲：标题/艺术家/专辑匹配；
  - 专辑：标题/艺术家匹配；
  - 艺术家：名称匹配；
  - 发现：筛选结果歌曲过滤；
  - 电台：名称/说明过滤。
- 来源过滤：沿用 `MusicSourceType.DEFAULT_SEARCH_SOURCES`（NAS / LOCAL / NETWORK_MUSIC / BAIDU_PAN / JAMENDO）；仅保留选中来源的条目；歌曲行显示来源 badge；设置中已关闭的源沿用现有「已关」第三态。
- 曲库顶部搜索横幅：`搜索 “q” · 歌曲 N / 专辑 N / 艺术家 N` + `清除`；无结果显示空态 + `清除搜索`。
- 历史：`AppPreferences.searchHistory` Flow / `recordSearch` / `purgeExpiredSearchHistory`；**不新建 SearchHistoryStore**。
- per-tab 过滤（原右上搜索框）删除。
- 首焦点：输入框；Esc/遮罩关闭。

---

## 5. 状态与数据契约

### 5.1 UI 状态

| key | 类型 | 默认 | 说明 |
|---|---|---|---|
| `mode` | `TV / PhoneLandscape / PhonePortrait` | TV | 形态 |
| `screen` | `Screen` | Home | 当前页 |
| `libraryTab` | `ALBUMS/ARTISTS/SONGS/DISCOVER/RADIO` | ARTISTS | 曲库 tab |
| `mineTab` | `FAVORITES/PLAYLISTS/DOWNLOADS` | FAVORITES | 我的 tab |
| `artistTab` | `ALBUMS/SONGS` | ALBUMS | 艺术家 tab |
| `settingsSection` | `SettingsSection` | GENERAL | 设置分区 |
| `searchOpen` | Boolean | false | 搜索弹层 |
| `query` | String | "" | 搜索词（曲库过滤） |
| `searchSources` | `Set<MusicSourceType>` | `MusicSourceType.DEFAULT_SEARCH_SOURCES` | 来源过滤（5 源） |
| `queue` | List<Song> | demo | 队列 |
| `isPlaying` | Boolean | true | 播放态 |

### 5.2 搜索流程

```
点击 ⌕ / 按 /
  → SearchDialog(open=true, query=当前 query)
  → 输入 + 选来源 + 选最近
  → Enter / 搜索
  → query = 输入；searchOpen = false；screen = Library；libraryTab = SONGS
  → LibraryScreen 按 query + sources 过滤各 tab
  → 清除 → query = ""，恢复全量
```

- 搜索词为空：不跳转，仅清空 query。
- 来源全关：结果为空 + 空态。
- 历史写入：`AppPreferences.recordSearch(query)`（同名合并、30 天 TTL、200 上限）。
- 结果数据源：复用 `SearchViewModel.searchSongsOnServer(query)`（`searchResults` 跨源聚合）；`SearchViewModel.enabledSearchSources` 对应 `searchSources`，设置里关闭的源沿用 `disabledSearchSources` 的第三态，不能只做 `allSongs.filter` 本地过滤。

### 5.3 设置模型

- `SettingsSection` 12 个枚举不变；新增 `group: SettingsGroup` 字段（播放体验/内容与来源/系统与维护）。
- `SettingsGroupCard` 48 个：原 47 个 + 新增「歌单」卡（服务端歌单/推送到 NAS）。
- 缓存统计：`CacheStats(total, cover, lyrics, free)`；数据源为现有缓存目录统计；无数据时显示 `—`。
- 删除：`FocusVisualPreference.highlightEnabled`、`focusEmphasis`（若加）、`animationsEnabled`（5 处引用）；不新增 `uiStyle`。
- 保留：`themeMode`、`language`、`fontAdjustment`、`screenOrientation`、`highContrast`。

### 5.4 歌单入口

```kotlin
// MineScreen
onOpenPlaylistManagement: () -> Unit   // 歌单 tab 工具行「管理歌单」

// SourcesSettingsSection
onOpenNetdisk: () -> Unit               // 百度网盘卡「浏览网盘」
onOpenServerPlaylists: () -> Unit       // 歌单卡「服务端歌单」
onPushLocalPlaylists: (() -> Unit)?     // 歌单卡「推送到 NAS」
```

- `AppRoot` 已有 `Screen.PlaylistManagement` branch 与 BACK；入口只加导航，不改 BACK 语义。
- 删除 Mine 的网盘/推送 `MineQuickLink`；网盘入口改由设置→音乐来源→百度网盘卡「浏览网盘」提供（本轮新增，不依赖已有入口）。

### 5.5 竖屏播放

```kotlin
// AppRoot
if (currentScreen == Screen.NowPlaying && uiMode == UiMode.PhonePortrait) {
    // 不渲染 MiniPlayer
}
// NowPlayingScreen
PortraitNowPlayingBar(
    onQueue = ..., onPrev = ..., onPlayPause = ..., onNext = ..., onMode = ...
)
```

- 底栏 64dp；五键 46dp；播放键 48dp；图标 22dp。
- 页面内容区底部不留 padding；进度条紧贴底栏上沿（0–2dp），歌词区吃满剩余高度。
- 底栏只在竖屏播放页出现；其他竖屏页继续显示 MiniPlayer。

### 5.6 导航 / BACK

- `Screen` 枚举 16 个不变；`NowPlaying`/`Queue` 仍是独立页面。
- 顶栏 4 项 + 右侧胶囊/搜索/队列；手机横屏保留 `OrientationToggleButton`。
- 三层 BACK + `queueOrigin`/`detailOrigin` 保持；新增 `equalizerOrigin`：从设置→播放或播放页进入均衡器，BACK 回进入前页面（无来源回设置）；新增入口（歌单/艺术家 tab）不改变其余 BACK 语义。
- 页面切换不加过渡动画（AppRoot D10）。

---

## 6. 代码落点与接口契约

### 6.1 文件地图

| 文件 | 改动 |
|---|---|
| `ui/theme/FlatTokens.kt`（新建） | `FlatShape` / `FlatSpace` / `FlatMotion` / `FlatFocus` / `FlatIconSize` |
| `ui/theme/Theme.kt` | `NasPalette` 追加 `hairline` / `hairlineStrong`；`NasMusicColors` 追加 getter；不改既有深色 hex |
| `ui/components/FocusIndicator.kt` | 焦点环固定 3dp；`flatFocusBar()`；删除 halo/scale 分支 |
| `ui/components/FocusableSurface.kt` | 默认透明底、无缩放、焦点环；`focusedScale` 默认 1f；不再读 `LocalFocusEmphasis` |
| `ui/components/PlayerControls.kt` | T1 五键纯扁平；主播放键主色图标；删除 `focusedContainerColor` |
| `ui/components/MiniPlayer.kt` | 播放键无实底；竖屏播放页不渲染 |
| `ui/components/AppRoot.kt` | 顶栏 4+3；竖屏播放页不渲染 MiniPlayer（现有条件保持并加底栏）；`Screen.Equalizer` BACK 改为回 `equalizerOrigin`（缺省设置）；Mine 头部动作不在此文件 |
| `ui/components/branches/SettingsBranch.kt` | 删除 `focusHighlightEnabled` 传递 |
| `ui/screens/settings/GeneralSettingsSection.kt` | 删除焦点高亮开关；字号/主题/方向保留 |
| `ui/screens/settings/SettingsComponents.kt` | `SettingsChip`/`SettingsInfoRow`/`SettingsTile`/`SettingSwitch` 纯扁平 |
| `ui/screens/settings/CacheSettingsSection.kt` | 4 个缓存统计卡 |
| `ui/screens/settings/SourcesSettingsSection.kt` | 新增「歌单」卡（服务端歌单/推送到 NAS）；百度网盘卡加「浏览网盘」入口 |
| `ui/screens/SettingsScreen.kt` | 12 分区/3 组；48 分组卡 |
| `ui/screens/LibraryScreen.kt` | 5 tab；query 过滤；搜索横幅；发现筛选结果；删除 per-tab 过滤/推荐 |
| `ui/screens/MineScreen.kt` | 3 tab；播放全部；管理歌单；删除头部按钮/网盘推送 |
| `ui/screens/ArtistDetailScreen.kt` | 专辑/歌曲 tab；仅该艺术家专辑 |
| `ui/screens/NowPlayingScreen.kt` | 竖屏底栏；歌词区 weight(1f)、进度条紧贴底栏；T1/T2/T3 纯扁平；badge 纯文字 |
| `ui/screens/QueueScreen.kt` | 行无边框；删除提示文案 |
| `ui/screens/PlaylistManagementScreen.kt` | 表格无外框；入口已接 |
| `ui/screens/ServerConnectScreen.kt` | 5 后端卡无底/无框；选中勾选；竖屏 2 列 46dp 紧凑卡（图标+名称，隐藏说明） |
| `ui/viewmodel/MainViewModel.kt` | `query`/`sources`/`searchOpen`/`mineTab`/`artistTab`；搜索历史 |
| `ui/viewmodel/NavigationViewModel.kt` | 新增 `equalizerOrigin`（进入 `Screen.Equalizer` 时记录来源；BACK 消费后清除） |
| `data/prefs/AppPreferences.kt` | 保留 `searchHistory` API；删除 `focusHighlight`/`animationsEnabled` |
| `data/model/AppSettings.kt` | 删除 `animationsEnabled` |
| `data/model/Screen.kt` | 不删枚举 |

### 6.2 `FlatTokens.kt`（最终）

```kotlin
package com.nasmusic.tv.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

object FlatShape {
    val none = RoundedCornerShape(0.dp)
    val xs   = RoundedCornerShape(4.dp)
    val sm   = RoundedCornerShape(8.dp)
    val md   = RoundedCornerShape(14.dp)
    val lg   = RoundedCornerShape(20.dp)
    val pill = RoundedCornerShape(percent = 50)
}
object FlatSpace {
    val s1 = 4.dp;  val s2 = 8.dp;  val s3 = 12.dp; val s4 = 16.dp
    val s5 = 24.dp; val s6 = 32.dp; val s7 = 48.dp; val s8 = 64.dp
}
object FlatMotion {
    const val INSTANT  = 90
    const val QUICK    = 150
    const val STANDARD = 220
}
object FlatFocus {
    val ringWidth = 3.dp
    val barWidth  = 3.dp
}
object FlatIconSize {
    val small = 16.dp; val medium = 20.dp; val large = 24.dp
    val smallTv = 20.dp; val mediumTv = 25.dp; val largeTv = 30.dp
}
```

### 6.3 `FocusableSurface` 默认值

```kotlin
@Composable
fun FocusableSurface(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    shape: Shape = FlatShape.sm,
    focusedScale: Float = 1f,                 // ⛔ 不缩放；保留参数只为兼容调用点
    animationDurationMs: Int = FlatMotion.QUICK,
    containerColor: Color = Color.Transparent,
    focusedContainerColor: Color = Color.Transparent,
    contentColor: Color = ButtonColors.DefaultContent,
    focusedContentColor: Color = contentColor, // 焦点不变色
    pressedScale: Float = 1f,                 // ⛔ 不缩放
    showFocusBorder: Boolean = true,
    // ...
)
```

- 焦点环：`focusRing(shape, color, visible, ringWidth = FlatFocus.ringWidth)`；**不传 halo**。
- 行：`Modifier.flatFocusBar(visible, color)`；不占布局。
- 按压：内容色/透明度 150ms；不调用 `graphicsLayer`。
- 调用点：删除所有显式 `focusedScale`（123 = 119 个数值 + 4 个 token 表达式）、`focusedContainerColor`（126）、`focusedContentColor`（121）；确需例外时注释原因并进门禁白名单。

### 6.4 `GlobalSearchDialog`

```kotlin
@Composable
fun GlobalSearchDialog(
    open: Boolean,
    initialQuery: String,
    sources: Set<MusicSourceType>,
    history: List<SearchHistoryItem>,
    onToggleSource: (MusicSourceType) -> Unit,
    onEnableAllSources: () -> Unit,       // 「全部」一键点亮
    onSubmit: (query: String) -> Unit,     // 只提交，不返回结果
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit,
)
```

- 不接收 `onPlayAll` / `onAddAllToQueue`；结果在曲库 tab 内操作。
- 历史：`AppPreferences.searchHistory` / `recordSearch` / `purgeExpiredSearchHistory`。
- `MusicSourceType`：沿用现有 `SourceIdentifier.kt` 的 `DEFAULT_SEARCH_SOURCES`（`NAS / LOCAL / NETWORK_MUSIC / BAIDU_PAN / JAMENDO`）；不新增枚举。

### 6.5 `LibraryScreen` 搜索态

```kotlin
data class LibrarySearchState(
    val query: String = "",
    val sources: Set<MusicSourceType> = MusicSourceType.DEFAULT_SEARCH_SOURCES,
)

// 非空 query 的实现路径（复用现有 LibraryScreen 搜索态，不是只过滤已加载分页）：
// 1) SearchViewModel.searchSongsOnServer(query) 以 query + sources 产出 searchResults
//    （NAS / 本地 / 网络音乐 / 百度网盘 / Jamendo 跨源聚合，内部按 sourceType 过滤）；
// 2) SONGS tab 直接展示 searchResults；
// 3) ALBUMS / ARTISTS 保留 LibraryScreen 现有 derivedStateOf：
//    searchResults 合成（albumKey 去重 / ArtistSplitter 拆分） + 本地列表过滤；
// 4) 本地兜底过滤用 Song.sourceType（SourceIdentifier.kt 的扩展属性，不是 sourceType() 方法）；
//    Album.sourceType 可空；Artist 无 source 字段，按其名下歌曲/专辑的来源判断；
// 5) 不往 Song/Album/Artist 数据模型里新增来源字段。
```

- `query` 非空时：tab 计数用过滤后数量；A-Z 隐藏；顶部横幅；无结果空态。
- 来源 badge：歌曲行 `本地/NAS/网络音乐/网盘/Jamendo`（`srcLabel` 口径）；badge 纯文字。
- 删除 per-tab `onSearch(filterQuery)` 与曲库右上搜索框。
- `LibraryTab` 枚举可保留 SEARCH/GENRES/YEARS 以兼容 quickPick 历史分桶，但可见 tab 与 pager 只列 `ALBUMS/ARTISTS/SONGS/DISCOVER/RADIO` 5 项；默认 `ARTISTS`。

### 6.6 `MineScreen` / `ArtistDetailScreen` / 竖屏

```kotlin
enum class MineTab { FAVORITES, PLAYLISTS, DOWNLOADS }
enum class ArtistDetailTab { ALBUMS, SONGS }

@Composable
fun PortraitNowPlayingBar(
    onQueue: () -> Unit, onPrev: () -> Unit, onPlayPause: () -> Unit,
    onNext: () -> Unit, onMode: () -> Unit,
)
```

- Mine 工具行：收藏/下载 `播放全部`；歌单 `管理歌单`（`onOpenPlaylistManagement`）。
- Mine 头部：不渲染队列/设置按钮（所有形态）。
- Artist：`ArtistDetailTab` 状态；专辑网格仅该艺术家；歌曲行全部该艺术家。
- 竖屏播放：`AppRoot` 不渲染 MiniPlayer；`PortraitNowPlayingBar` 高 64；进度条在内容底部可见。

### 6.7 删除清单

- `FocusVisualPreference.highlightEnabled`（12 处）+ `GeneralSettingsSection.kt:104` 设置行 + `NasMusicApp.kt:516` collect + `AppPreferences.focusHighlightEnabled` / `setFocusHighlightEnabled`（24 处）；删除后由固定 3dp 环与触摸抑制承担焦点可见性。
- `focusEmphasis` 偏好（若已加）+ `LocalFocusEmphasis` + `FocusEmphasis` 枚举 + `FlatFocus.haloWidth/emphasisScale`。
- `animationsEnabled`（`AppSettings.kt:36` + `AppPreferences.kt:1051/1162/2647` + `PlayerPrefs.kt:41`）。
- 显式 `focusedScale` / `focusedContainerColor` / `focusedContentColor`（123/126/121）。
- `uiStyle` 不新增；不建双轨。
- `SearchHistoryStore` 不新建；复用 `AppPreferences`。

---

## 7. 实施阶段与工时

| Phase | 内容 | 人日 | 验收 |
|---|---|---|---|
| 0 基线与脚手架 | FlatTokens、hairline、删除焦点/动画偏好、门禁、截图基线 | 1.0 | 编译 + 门禁 + 48 张基线 |
| 1 全局 token 替换 | 圆角 265 / padding 497 / spacedBy 114 / 时长 113 / 图标 46 / 排版角色 | 2.0 | 脚本数字下降；逐页截图归类 |
| 2 控件纯扁平 + 焦点 | FocusableSurface 默认值；删除 123/126/121 显式参数；焦点环 3dp；行左条；badge 纯文字 | 2.5 | 16 页方向键遍历；焦点唯一；无缩放 |
| 3 区块重排（上） | 顶栏 / 首页 / 曲库（5 tab + 发现筛选结果）/ 播放页 T1-T3（含 D3 均衡器来源记忆）/ 详情页 | 3.0 | B1 规则；BACK；播放页入口常驻 |
| 4 区块重排（下） | 我的 3 tab + 播放全部 + 管理歌单 / 队列 / 设置 12 分区 + 缓存统计 / 连接页 | 2.0 | 入口可达；设置 48 卡；无提示文案 |
| 5 搜索 + 艺术家 tab + 竖屏 + 浅色/性能 | 搜索弹层/曲库过滤；艺术家专辑/歌曲；竖屏底栏；浅色/对比度/性能实测 | 2.5 | 搜索无结果弹层；结果落 tab；竖屏进度可见 |
| 6 收口 | 真机回归、默认值确认、CHANGELOG、文档校验 | 1.0 | 清单逐项；未观察记待观察 |
| **合计** |  | **14.0 + 6–10 天返工/真机 = 20–24** |  |

- 里程碑：`v2.40.0` = Phase 0–2；`v2.40.1` = Phase 3–4；`v2.40.2` = Phase 5–6。
- 提交粒度：一个 Phase 一个提交；Phase 1 按域（圆角/间距/动效/图标/排版/色彩）各一个。
- 每个 Phase 独立可回滚；token 层不做运行时双轨。

---

## 8. 门禁与测试

| 门禁 | 实现 | 触发 |
|---|---|---|
| 裸字面量 | `FlatTokenLiteralGateTest`：`RoundedCornerShape(n.dp)`、`spacedBy`、`.padding`、`focusedScale`、`focusedContainerColor`、`focusedContentColor`；白名单独立文件 | `test` |
| 纯扁平 | `PureFlatGateTest`：控件不得出现 `background = Surface` / `border = …`；容器白名单（Card/Panel/Input/Dialog/Table） | `test` |
| 焦点固定 | `FocusIndicatorContractTest`（39 个 `@Test`）：3dp 环、无 halo、无 scale；行左条 | `test` |
| 无缩放 | `NoFocusScaleGateTest`：`ui/**` 不得出现 `focusedScale` 非 1f / `graphicsLayer` 焦点缩放 | `test` |
| 对比度 | `ThemeContrastTest`：hairline 深/浅；焦点环 ≥3:1；浅色两套 | `test` |
| 字符串 | zh/en key 对齐（1731/1731 基线）；新增文案双语 | `test` |
| 符号 | `NoSymbolGlyphInTextTest`：图标位 0；文案排版符白名单 | `test` |
| 搜索 | `SearchFlowGateTest`：弹层无结果节点；提交后 `libraryTab=SONGS`；query 过滤；清除恢复 | `test` |
| 我的 | `MineTabsGateTest`：3 tab；收藏/下载播放全部；歌单管理入口 | `test` |
| 艺术家 | `ArtistTabsGateTest`：专辑/歌曲 tab；歌曲数=该艺术家歌曲 | `test` |
| 竖屏 | `PortraitNowPlayingGateTest`：`NowPlaying` 无 MiniPlayer；底栏 5 键；进度可见 | `test` |
| 设置 | `SettingsCoverageGateTest`：12 分区；48 卡；缓存 4 统计 | `test` |
| 触控 | `scripts/audit_small_touch_target.py` | 收口 + CI |
| 文档 | `check_docs_links.py` / `check_doc_parity.py` | 改 `docs/` 后 |
| 原型自检 | `node docs/archive/ui-flat-redesign/.proto-qa.js docs/archive/ui-flat-redesign/prototype.html`（JSDOM，31 条断言，见 README 附录 C） | 改 `prototype.html` 后 |

命令：

```bash
./gradlew.bat test --no-daemon -Pkotlin.compiler.execution.strategy=in-process
python scripts/audit_ui_token_drift.py --json logs_temp/token_drift.json
python scripts/check_docs_links.py
python scripts/check_doc_parity.py
```

> 门禁测试先对当前源码判正、对注入回归判负；不得删测试绕过。`FocusIndicatorContractTest` 改前跑红、改后跑绿。

---

## 9. 验收清单

### TV（创维 5.1.1 基准机 + 一台新电视）

- [ ] 16 页方向键全遍历：无焦点丢失/跑出屏外/看得见按不到。
- [ ] 焦点只描边、不缩放；3 米关灯/开灯反光均可见；无柔光带。
- [ ] 控件默认无底无框；卡片/面板/输入框仍有 hairline；无「像纯文字但其实是按钮」的误解（3 米抽查）。
- [ ] 首页 Hero 播放 → 出声 1 跳；曲库 5 tab；发现筛选结果；艺术家专辑/歌曲 tab。
- [ ] 播放页 T1/T2 常驻；T3 4 chip；进度条聚焦出圆球、±15s；写真封面唯一入口。
- [ ] 我的 3 tab；收藏/下载播放全部；歌单管理入口可达；队列长按菜单。
- [ ] 设置 12 分区/48 卡；缓存 4 统计；歌单卡服务端歌单/推送；网盘入口可达。
- [ ] 搜索：弹层无结果；来源过滤；最近搜索；提交落曲库；清除恢复；A-Z 隐藏。
- [ ] 浅色/深色/高对比度；中英双语；字号 ±3 档无裁切。
- [ ] 切歌/切 tab/进出沉浸页/K歌/MTV/可视化无黑屏残影；gfxinfo 不高于现状。

### 手机

- [ ] 竖屏播放：无 MiniPlayer；底栏 5 键；进度条首屏可见；播放键无实底。
- [ ] 竖屏其他页：MiniPlayer 仍在；底栏/顶栏热区 45.9 物理 dp ≥44。
- [ ] 横屏：与 TV 共用分支；方向切换入口保留；无 TV 回归。
- [ ] 我的：无头部队列/设置；3 tab；播放全部；管理歌单。
- [ ] 搜索弹层：来源 chip 左对齐；最近搜索；无结果列表；关闭/遮罩/Esc。

> 未观察到的项一律记「待观察」，不判定通过。

---

## 10. 风险与收口结论

> v1.12 复核后本表**全部收口**，不再保留开放项；未观察的真机项只作为 §9 验收检查，不作为设计待定。

| # | 原风险 | 收口结论 |
|---|---|---|
| R1 | 全纯扁平 vs 控件纯扁平 | **已收口（本期范围）**：控件纯扁平；卡片/面板/设置卡/输入框/弹层保留 1px `hairline`。全纯扁平（连容器去框）不列入本期，未来另开轮并重做字阶/间距/表单可辨识性。 |
| R2 | 浅色主题纯扁平可辨性 | **已收口**：浅色沿用 `hairline #AAB9CC`（对 `surface1` 2.00、`surface2` 1.68、`surface0` 1.83），输入框底 `surface1`，不加深容器底；`primary #0F766E` 对白 5.47。逐页浅色截图列入 §9 验收，未观察记待观察。 |
| R3 | TV 3 米可发现性 | **已收口**：按 §9 真机抽查；次级裸图标若偏弱，按建议补主色或 20% 主色底（仅图标，不加框），不恢复缩放/柔光带。 |
| R4 | 设置页密度 | **已收口**：48 卡、约 104 行；分组标题 + 行间 hairline，不把所有行塞进一屏；分区切换保留滚动。 |
| R5 | 发现筛选 chip 未联动 | **已收口**：原型已实现同构筛选状态（`state.discover`：六组 + 每组「全部」；结果计数与歌曲行随 chip 变化）；落地时用 `DiscoverFilterState`，不再静态选中。 |
| R6 | 歌单页操作未实现 | **已收口**：按现有 `PlaylistManagementScreen` 能力接线（本地歌单列表/新建/删除/播放/移除歌曲）；服务端歌单、导入、导出、推送无现有能力时禁用并显示原因；原型中的这些操作为视觉占位，不假装已实现。 |
| R7 | 焦点/动画偏好删除 | **已收口**：Phase 0 删除 `highlightEnabled`（12 处）、`focusHighlightEnabled`（24 处）、`animationsEnabled`（5 处）；备份恢复忽略旧字段。 |
| R8 | 文档双分支 | **已收口（流程）**：改 `docs/` 后按 `check_docs_links.py` / `check_doc_parity.py` 复跑；工作树提交后同步 `feat/e51-private`。本轮复核未提交，不能宣称已入 refs。 |

---

## 11. 文档关系与维护

| 文档 | 角色 |
|---|---|
| **FINAL-SPEC.md（本文件）** | **唯一开发基线**：最终形态、组件、页面、接口、阶段、门禁、验收 |
| `README.md` v1.11 | 设计演进与裁决历史；与本文冲突处以本文为准 |
| `IMPLEMENTATION.md` v1.12 | 步骤/脚本/门禁骨架；冲突处以本文为准 |
| `SITES.md` | Phase 1/2 的逐 call-site 清单；交互以本文为准 |
| `prototype.html` | 视觉与交互参考（16 页 + 搜索 + 三形态） |

维护规则：
- 新的产品裁决先改本文件 §1 / 对应页面，再改 README 附录 D 记录历史。
- 改 `docs/` 后复跑 `check_docs_links.py` 与 `check_doc_parity.py`；新目录入库后同步私有分支。
- 代码改完重跑 `audit_ui_token_drift.py`，数字下降后再更新 SITES。
- 不在本文写"待实测"当结论；未观察项进 §10 / 验收清单。
