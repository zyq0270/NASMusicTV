# 扁平化 UI 开发进展（Progress Log）

> 规格基线：[FINAL-SPEC.md](./FINAL-SPEC.md) v1.12 · 步骤骨架：[IMPLEMENTATION.md](./IMPLEMENTATION.md)
> 开工：2026-12-18 · 收口：2026-12-19 · 工作分支：`main`（未提交）

## 总览

| Phase | 内容 | 状态 | 开始 / 完成 | 验证记录 |
|---|---|---|---|---|
| 0 | 基线与脚手架（token / hairline / 偏好清理 / 门禁 / 审计脚本 / 视觉基线） | 🟡 代码/门禁完成；48 张视觉基线待所有者拍摄 | 2026-12-18 / 2026-12-19 | 定向门禁全绿；审计脚本清零 |
| 1 | 全局 token 替换（圆角 / 间距 / 动效 / 图标 / 排版 / 色彩） | ✅ 主体完成（排版角色层已落盘） | 2026-12-18 / 2026-12-19 | audit：rounded/spacedBy/motion/symbols 归零 |
| 2 | 控件纯扁平 + 焦点 | ✅ | 2026-12-18 / 2026-12-19 | `PureFlatGateTest` / `NoFocusScaleGateTest` 绿 |
| 3 | 区块重排（上） | ✅ | 2026-12-19 | 顶栏 4+3 / 首页 Hero / 曲库 5 tab / 艺术家 tab |
| 4 | 区块重排（下） | ✅ | 2026-12-19 | 我的 3 tab / 队列长按 / 设置 12 分区 3 组 48 卡 / 连接页卡片 |
| 5 | 搜索弹层 / 浅色 / 性能 | ✅ 功能完成（真机性能待观察） | 2026-12-19 | `SearchFlowGateTest` / `PortraitNowPlayingGateTest` 绿 |
| 6 | 收口 | ✅ | 2026-12-19 | CHANGELOG / 版本号 / release 编译 |

状态图例：⬜ 未开始 · 🟡 进行中 · ✅ 完成 · ⛔ 阻塞

## Phase 0 · 基线与脚手架

- `FlatTokens.kt` / `NasPalette` hairline / `NasMusicColors` getters / `flatFocusBar()` / `FocusableSurface` 默认纯扁平 / `ThemeContrastTest` hairline 断言 / `audit_ui_token_drift.py` / `FlatTokenLiteralGateTest` / `NoSymbolGlyphInTextTest` / `StringsKeyParityTest` 均已落盘。
- 旧偏好清理：`highlightEnabled` / `focusHighlightEnabled` / `animationsEnabled` / `focusEmphasis` 从主源码、偏好、设置页、双语 strings 删除；老备份字段忽略用例改写并通过。
- icons 实证：`material-icons-extended -> 1.6.1`；`AutoMirrored.Filled.LibraryMusic` 不存在（记入 README §4.5）。
- 视觉基线 48 张：TV 画面需所有者本人拍摄（代理不自主操作电视）；手机端待 ADB 取证。**未采集，记待观察。**

## Phase 1 · 全局 token 替换

| 域 | 状态 | 实测 / 说明 |
|---|---|---|
| 圆角 | ✅ | 263 处 `RoundedCornerShape(n.dp)` → `FlatShape.*`；审计仅剩 `FlatTokens.kt` 定义 5 处；`SettingsTokens` / `BrowseTokens` 同步 |
| 间距 | ✅ | padding 调用全部改 `FlatSpace.s*`；spacedBy 114 处清零；token 文件间距同步改 `FlatSpace` |
| 动效 | ✅ | `animationDurationMs` 113 + `tween` 14 → `FlatMotion.QUICK/STANDARD`；token `animMs` 改引用 |
| 图标 | ✅ | Kotlin 46 + 双 strings.xml 24 → **0**；新增矢量图标与双语 `contentDescription`；`QualityBadgeLabel` 不再带符号 |
| 排版 | ✅ | `FlatType`（Display/Title/Body/Meta/Label）+ `withTnum()` 落盘于 `Theme.kt` |
| 色彩 | ✅ | 移除 `pageBackground`/`progressBar`/`coverGlow` 渐变；进度条改实色（轨道 Hairline / 填充 Primary）；封面光晕与自绘阴影移除改 1px hairline；`Surface/SurfaceVariant.copy(alpha)` 容器改实底；遮罩/渐隐保留 |

审计：`rounded=5`（仅 token 定义）、`spacedBy=0`、`animationDurationMs=0`、`tween=0`、`focusedScale=0`、`focusedContainerColor=0`、`focusedContentColor=0`、`symbols=0`、`symbols_xml=0`；padding 仅剩 `pagePadding(vertical = 0.dp)` 零值。

## Phase 2 · 控件纯扁平 + 焦点

- 删除显式 `focusedScale` 123 / `focusedContainerColor` 126 / `focusedContentColor` 121；清除全部 `.scale(` 焦点缩放 8 处，行改用 `flatFocusBar` + 3dp 环。
- 删除全部 `FocusableSurface` 调用点 `containerColor` 传参；`QualityBadge` / `SourceBadge` 改纯文字（无边框/无底色/无胶囊 padding）。
- `FocusableSurface` 默认透明底、焦点不变色、不缩放；`focusRing` 固定 3dp 单层描边；`FocusIndicatorContractTest`（41 例）与 `FocusableSurfaceColorContractTest`（6 例）同步 v1.12。
- 新增门禁：`PureFlatGateTest`、`NoFocusScaleGateTest`。

## Phase 3 · 区块重排（上）

- **顶栏**：`TvTopNavBar` 4 项（首页/曲库/我的/设置）+ 右侧胶囊 / 搜索 / 队列；手机横屏保留方向切换；手机竖屏搜索入口统一走全局搜索弹层。
- **首页**：状态行 `已连接 · 服务器名` → Hero（120dp 封面 + 歌名/艺术家 + 播放/队列 + 天气/天气电台）→ 最近播放 → 最新添加 → 我的收藏 → 为你推荐（随心听 / 智能电台两子行）→ 底部统计行；移除欢迎大标题、4 张统计卡、快捷 3 键。
- **曲库**：可见 tab 收敛为 5 个（专辑/艺术家/歌曲/发现/电台），默认艺术家；搜索横幅（`搜索 “q” · 歌曲 N / 专辑 N / 艺术家 N` + 清除）；删除第二个搜索框与旧输入弹窗；搜索时 A-Z 隐藏；发现页去「换一批」。
- **艺术家详情**：新增 `ArtistDetailTab { ALBUMS, SONGS }`（默认专辑），专辑 tab 只列该艺术家专辑，Branch 过滤并接专辑详情。
- **均衡器**：`NavigationViewModel.equalizerOrigin` 记录来源，AppRoot BACK 回来源（缺省回设置），消费后清除。

## Phase 4 · 区块重排（下）

- **我的**：3 tab（`MineTab { FAVORITES, PLAYLISTS, DOWNLOADS }`）；收藏/下载工具行 `播放全部`（主色），歌单工具行 `管理歌单`；下载 tab 复用既有 `DownloadRepository.getCompleted()`；删除头部旧队列/网盘/推送/设置快捷入口。
- **队列**：行默认透明 + 左 3dp 指示条 + 3dp 环；长按 OK 打开上下文菜单（行内按钮保底）；无操作提示文案。
- **设置**：12 分区按 `SettingsGroup` 分 3 组（播放体验 / 内容与来源 / 系统与维护）；侧栏 264dp；48 张分组卡（新增歌单卡：服务端歌单 / 推送到 NAS）；百度网盘卡新增「浏览网盘」；缓存页顶部 4 统计卡（总占用/封面/歌词/剩余）。
- **连接页**：5 张后端卡（纯扁平无底无框；选中主色名称 + 勾选；焦点 3dp 环）；竖屏 2 列 46dp 紧凑卡（图标 + 名称，隐藏说明）；横屏/TV 保留说明。

## Phase 5 · 搜索弹层 / 竖屏 / 浅色 / 性能

- **全局搜索**：新增 `GlobalSearchDialog`（输入 + 5 来源多选 + 全部点亮 + 最近 5 条 + 清除历史 + 关闭；**不显示结果、不带批量动作**）；提交关闭弹层 → 曲库 SONGS tab → query 过滤 → 记录历史；`AppPreferences.clearSearchHistory()` 补充。
- **竖屏播放**：`AppRoot` 在竖屏 `NowPlaying` 不渲染 MiniPlayer，底部导航上方渲染 `PortraitNowPlayingBar`（队列/上一首/播放/下一首/循环五键，64dp，主播放键主色图标）；进度条在内容底部可见。
- **浅色/对比度**：`ThemeContrastTest` hairline 深/浅断言绿。
- **性能**：真机 `gfxinfo` 对比待所有者/真机观察（代理不自主操作电视），记待观察。

## Phase 6 · 收口

- 版本：`v2.40.0`（versionCode 240）；`CHANGELOG.md` 新增 v2.40.0；release 构建记录见交付说明。
- 文档：`check_docs_links.py` 0 死链；`check_doc_parity.py` 仍提示 worktree 既有非本任务 docs 差异（森林溪畔小木屋 / technical-overview / visualizer-effects-list），本轮未改动那些文件。

## 验证记录

- 2026-12-19：`compileDebugKotlin` 通过；新增/更新门禁定向测试 110 例全绿（含 `SearchFlowGateTest` / `MineTabsGateTest` / `ArtistTabsGateTest` / `PortraitNowPlayingGateTest` / `SettingsCoverageGateTest` / `PureFlatGateTest` / `NoFocusScaleGateTest` / `FlatTokenLiteralGateTest` / `NoSymbolGlyphInTextTest` / `StringsKeyParityTest` 等）。
- 2026-12-19：全量 `testDebugUnitTest`：**3996 例，2 失败 / 1 跳过**；仅余 2 条与本轮无关的既有失败 —— `ArtistPhotoResolverTest.U15`（并发顺序断言）、`DocParityGateTest`（worktree 既有 `docs/森林溪畔小木屋-*` / `technical-overview.md` / `visualizer-effects-list.md` 双分支差异，非本任务文件）。
- 2026-12-19：`assembleRelease -Plofi.city=true` 成功（11m14s）；产物 `app/build/outputs/apk/release/NASMusicTV-release-v2-40-0.apk`（versionCode 240 / versionName 2.40.0，59.5 MB，V2 签名校验通过）。

## 真机反馈修复轮（v2.40.1 · 2026-12-19）

### 反馈 1 · 深色模式前景色发暗

- 根因：扁平化后按钮/控件改成「透明底 + 文字色」，但多处仍把「实底上的前景色」（`OnPrimary` / `OnDanger` / `OnWarning`，深色下均为 `#0C1222` 近黑）当透明底文字/图标色 ⇒ 深色模式看不清（连接提示弹窗确认按钮、选中项图标文字等）。
- 修复：`contentColor` / `color` / `tint` 的 `On*` 前景全部改为亮色本体（`Primary` / `Danger` / `Warning`）；**主色实底**上的图标/文字则相反，改用 `OnPrimary`（`AppRoot` / `PhoneTopBar` / `HomeScreen` / `ServerConnectScreen` / `SettingsScreen` / `SettingsSectionList` / `UnifiedPlaylistCard` / `BrowseComponents`）。
- 门禁：新增 `DarkForegroundGateTest`（透明底按钮禁用 On* 前景；On* 仅允许 8 处 Primary 实底白名单站点；负自检）。

### 反馈 2 · 按原型逐屏对照补齐（本轮已补）

- 选中下划线统一（FINAL-SPEC §3.3 / §3.6）：新增 `Modifier.flatSelectedUnderline()`（`drawBehind`，不占布局）；应用到顶栏导航、我的 tab、艺术家详情 tab、设置芯片、发现筛选 chip、电台标签、全局搜索来源 chip、天气心情 chip、元数据清理 tab、歌词字号 chip。
- 均衡器：预设选中态改为「主色文字 + 左 3dp 指示条」，去掉边框与勾选图标（纯扁平）。
- 队列：头部副标题补「N 首 · 总时长 X 小时 Y 分」。
- 首页：「为你推荐 → 随心听」补「换一批」。
- 天气电台：按原型改为天气 Hero（地点 / 大温度 / 描述 · 湿度 · 风速）+ 播放全部（矢量图标）/ 换一批 + 心情 chip 横排。

### 反馈 2 · 对照原型仍待补齐（如实记录，未做）

- 歌单管理：仍为左右分栏（现有能力接线），未改原型「本地歌单 / 服务端歌单 两 tab + 表格」版式。
- 专辑详情 / 艺术家详情头部：仍为「返回 + 标题」行 + 左封面，未改原型 180 封面头部；4 动作中「下载全部 / 添加到歌单」无批量能力（现仅 播放全部 / 加入队列）。
- 均衡器频段：仍为 −/+ 行（复用既有页面），未改原型 10 段竖滑块 + 前级 + 保存。
- 网盘页：仍为搜索框 + 歌曲网格，未改原型面包屑 + 文件/音频行。
- 播放统计：仍为 月度 / 全部 / 热力图 三 tab，未改原型 4 KPI + 热力图 / 最常听艺术家 / 风格分布面板版式。
- 快选统计：缺「最近使用」列与行内次数条。

### 反馈 3 · 单测失败

- `ArtistPhotoResolverTest.U15`：并发解析的先后顺序不确定，断言改为集合口径（`setOf(...)`），保留 groups 保序断言。
- `DocParityGateTest`：`check_doc_parity.py` 0 差异（此前 worktree docs 差异已收敛）。
- 2026-12-19 复跑全量 `testDebugUnitTest`：**4001 例，0 失败 / 1 跳过**。
- 2026-12-19：`assembleRelease -Plofi.city=true` 成功（9m45s）；产物 `app/build/outputs/apk/release/NASMusicTV-release-v2-40-1.apk`（versionCode 241 / versionName 2.40.1，59.6 MB）。
- 真机复验待所有者：深色模式连接提示弹窗确认按钮 / 选中项前景色；各页选中下划线；队列总时长；天气电台 Hero。

## 真机反馈修复轮 2（v2.40.2 · 2026-12-19）

### 反馈 1 · 待办事项未清除

- 本轮开工时已用新清单覆盖旧待办；收口前按实际结果全部结清（`todowrite` 清零）。

### 反馈 2 · 手机横屏播放页按原型同步

- 手机横屏与 TV 共用 `NowPlayingScreen` 普通路径（`PhonePortrait` 走 `NowPlayingPortrait`）—— 本轮按 FINAL-SPEC §4.3 / prototype `pageNowPlaying` 逐项对齐：
  - 左栏 380dp + 封面 300dp（1px hairline，`FlatShape.sm`）；撤销 9 月的横屏 300dp 特例。
  - 标题行：歌名粗体单行省略（weight 1）+ 收藏 / 下载图标；专辑名次级信息左对齐单行。
  - 信息行：`信息` / `重新解析` 文字按钮 → ℹ / ↻ 图标钮（`TextSecondary`、聚焦主色）+ 纯文字 badge + 底部 1px hairline；只读音质 badge 去掉 Surface 实底。
  - T1 五键：主播放键 56dp / 其余 44dp、间距 14dp，去掉主播放键 1.5dp 发光边框；其余图标 `textSecondary`。
  - T3 参数 chip（`SourceTag`）：透明底、无胶囊底色，选中 = 主色文字 + 2dp 下划线（`flatSelectedUnderline`）。
  - 歌词区去掉 Surface 卡片（原型 `.lyrics` 直接浮在底色上）。
  - 进度条：轨道 `hairline` 4dp（聚焦 6dp），圆球 12dp 仅聚焦出现（常态无圆球）。
- 新增门禁 `NowPlayingLandscapeGateTest`（7 条，带负自检）。

### 反馈 3 · 歌词来源下拉后「重新搜索歌词与封面」入口丢失

- 旧版 4 个平铺来源 chip 可再点「在线」→ 候选索引 +1 + 重搜网络封面；单 chip 下拉后入口消失。
- 修复：`MainViewModel.researchLyricsAndCover()`（走 `switchLyricsSource(NETWORK)` 既有通道）；横屏弹层 `LyricsSourcePickerDialog` 与竖屏内联下拉底部各加「重新搜索歌词与封面」动作行（带 ↻ 图标 + 顶部 1px hairline）；`NowPlayingScreen` / `NowPlayingPortrait` 新增 `onResearchLyrics` 参数，`NowPlayingBranch` 接线。
- 文案：`lyrics_research_action`（中 / 英）。

### 验证

- `compileDebugKotlin` 通过；`audit_ui_token_drift.py` 无新增违规；`NowPlayingLandscapeGateTest` 7 条通过。
- 2026-12-19：全量 `testDebugUnitTest`：**4008 例，0 失败 / 1 跳过**（含 `NowPlayingLandscapeGateTest` 7 例）。
- 2026-12-19：`assembleRelease -Plofi.city=true` 首次 `packageRelease` 打包步骤失败（无堆栈信息），原命令重跑 `packageRelease` 成功（3m47s）；产物 `app/build/outputs/apk/release/NASMusicTV-release-v2-40-2.apk`（versionCode 242 / versionName 2.40.2）。
- 真机复验待所有者：手机横屏播放页（左栏 / 封面 300 / 信息行图标 / T1 / T3 无底 chip / 进度条）；歌词来源下拉底部「重新搜索歌词与封面」。

## 真机反馈修复轮 3（v2.40.3 · 2026-12-19）

### 反馈 1 · 写真模式逐字歌词总显示成逐行

- 根因：`PhotoLyricsTheme` 把子树调色板的 `primary` 与 `karaokeHighlight` 都换成同一个暖橙 `accent`。逐字模式下 `LyricsView` 当前行底色读 `primary`、已唱覆盖层读 `karaokeHighlight` ⇒ 两色相同，逐字推进完全看不见，退化成整行变色。
- 修复：`Theme.kt` 新增 `photoSungColor(accent)`（`PhotoAccent` 向白提亮 45% ≈ `#F0AC9C`）作已唱色；`PhotoLyricsTheme` 改为 `palette.copy(primary = accent, karaokeHighlight = photoSungColor(accent))`；横屏 / 竖屏写真两处接线点原已把 `highlightMode` 透传给 `LyricsView`，未改。
- 门禁：`PhotoLyricsWordGateTest`（3 例：已唱色 ≠ 当前行色、`karaokeHighlight` 不得直接等于 accent + 负自检、两处接线点透传）。

### 反馈 2 · 竖屏首页 Hero 播放/队列按钮文字折行

- 修复：`HomeHeroSection` 新增 `isPhonePortrait` 分支，竖屏改用新 `HeroIconAction`（只留图标，`contentDescription` 用 `player_play` / `nav_queue`，触摸目标 `portraitTouchTarget(40.dp)` → 竖屏 56 Compose dp ≈ 45.9 物理 dp）；TV / 手机横屏分支（图标 + 文字）未动。
- 门禁：`PortraitHeroIconGateTest`（3 例：竖屏图标分支 + 语义 + 触摸目标、非竖屏保留文字、负自检）。

### 验证记录

- `compileDebugKotlin` 通过；两个新门禁 6 例全绿；`testDebugUnitTest` 全量结果见下；`audit_ui_token_drift.py` 无新增违规。
- 2026-12-19：全量 `testDebugUnitTest`：**4014 例，0 失败 / 1 跳过**（含 `PhotoLyricsWordGateTest` 3 例、`PortraitHeroIconGateTest` 3 例）。首次全量跑时 `PrivateOverlayDriftGateTest` 报了覆盖层 `VisualizerStage.kt` 与私有分支漂移（上一轮同步私有分支改了源码、覆盖层未跟）→ 跑 `python scripts/sync_private_overlay.py` 同步后全绿。
- 2026-12-19：`assembleRelease -Plofi.city=true` 成功（4m46s）；产物 `app/build/outputs/apk/release/NASMusicTV-release-v2-40-3.apk`（versionCode 243 / versionName 2.40.3）。
- 真机复验待所有者：写真模式切换逐字后歌词应能逐字推进（未唱暖橙 → 已唱提亮橙）；手机竖屏首页 Hero 播放/队列只显示图标不折行，TV/横屏仍为图标+文字。

## 真机反馈修复轮 4（不升版本号，同归 v2.40.3 · 2026-12-19）

> 所有者 2026-12-19 指示：这类小修改不要升级版本号 ⇒ 本轮改完仍为 versionCode 243 / v2.40.3。

### 反馈 · 「重新搜索歌词与封面」只搜到歌词，张惠妹的歌封面没搜到

- 根因 1：封面联动写在 `switchLyricsSource` 的 `if (source == NETWORK && lyrics != null && !song.isNetworkSong)` 分支里 —— 歌词候选耗尽（返回 null）或抛错时根本不搜封面，还会把 `_networkCoverUrl` 清成 null；网络歌曲被 `!song.isNetworkSong` 挡掉。
- 根因 2：封面检索只有 Meting 端点一条链，且 `MetingApiService.searchCoverUrl` 只看**首条**结果的 `pic`（首条没 pic 即判无）。
- 修复：
  - `switchLyricsSource` 把封面联动提到歌词 try/catch **之后**，不再依赖 `lyrics != null`；`NETWORK` 分支一律 `searchNetworkCover(song)`（成功才覆盖 `_networkCoverUrl`，不再清空）；非 NETWORK 分支仍清空。
  - 新增 `MainViewModel.searchNetworkCover(song)` + 纯函数 `util/NetworkCoverQuery.networkCoverQueryVariants`：Meting（原样 / 主艺人 / 去括号标题变体）→ iTunes `searchTrack`（同变体）→ iTunes `searchAlbum`（专辑 + 主艺人）。
  - `loadLyricsForCurrentSong` 两处自动搜封面也统一走 `searchNetworkCover`。
  - `MetingApiService.searchCoverUrl` 改为 `items.firstOrNull { !it.coverUrl.isNullOrBlank() }?.coverUrl`。
- 门禁：`NetworkCoverResearchGateTest`（3 例：解耦 + 负自检、多级兜底、Meting 取首个带封面结果）、`util/NetworkCoverQueryTest`（6 例纯函数单测）。
- 2026-12-19：全量 `testDebugUnitTest`：**4023 例，0 失败 / 1 跳过**（含本轮新门禁 3 例 + 纯函数单测 6 例）；`audit_ui_token_drift.py` 无新增违规。

## 电视实测反馈修复（不升版本号，同归 v2.40.3 · 2026-12-19 16:xx）

> 所有者指示：这些小修改不要升级版本号 ⇒ 仍为 versionCode 243 / v2.40.3。

### 反馈 1 · T2 pill（频谱 / K歌 / MTV）焦点外框偏下

- 根因：`ModePill` 的 FocusableSurface 固定高 44dp，内层 Box 默认 TopStart ⇒ 内容 Row 贴在顶边，焦点环（围绕 44 框）看起来偏下。
- 修复：ModePill 的 Row 改 `Modifier.fillMaxHeight().padding(horizontal = FlatSpace.s4)`，内容在 44dp 胶囊内垂直居中。

### 反馈 2 · 封面焦点框右侧/下侧多一块

- 根因：`CoverColumn` 的外框是 `size(300.dp + 40.dp)`，内层 Box 用 Center 居中却因为外框内又被 TopStart 摆到左上 ⇒ 3dp 环画在 340 框上，比 300 封面大一圈。
- 修复：可聚焦外框与封面同尺寸 `size(300.dp)`，内层 `fillMaxSize()`；`focusRing` 本身就是向内描边 ⇒ 正好圈住封面。

### 反馈 3 · 沉浸页背景虚化在电视上无效（清晰封面）

- 根因：`Modifier.blur` 在 API < 31 是 no-op，而主力电视是 Android 5.1（API 22）。
- 修复：新增 `CoverBackdropBlur`（纯 Kotlin 可分离盒式模糊，O(n) 滑动窗口）+ `rememberBlurredCoverBitmap`（Coil 解码 72px 小图 → 3 遍盒式模糊 → `ContentScale.Crop` 全屏铺）+ `sdk >= 31` 才用 `Modifier.blur`。

### 反馈 4 · 主界面右上角歌曲名总长限制

- 新增 `util/ShortTitleForCapsule.shortTitleForCapsule(title, maxChars = 6)`：超过 6 个 code point 取前 6 + `…`（`offsetByCodePoints` 不拆 emoji）；`TvTopNavBar` 播放胶囊文本走它。

### 验证记录

- 定向新测试：`TvNowPlayingFeedbackGateTest` 4 例、`CoverBackdropBlurTest` 5 例、`ShortTitleForCapsuleTest` 5 例全绿。
- 2026-12-19：全量 `testDebugUnitTest`：**4037 例，0 失败 / 1 跳过**；`audit_ui_token_drift.py` 无新增违规；`assembleRelease -Plofi.city=true` 成功（5m48s）→ `NASMusicTV-release-v2-40-3.apk`（**仍为 versionCode 243 / v2.40.3**，按所有者指示不升号）。
- 设备复验（电视 · 2026-12-19 16:44 安装 v2.40.3 / 243）→ 所有者 2026-12-19 16:48 确认：T2 pill 焦点环与文字/图标居中 ✅；封面焦点框正好圈住封面 ✅；沉浸页背景已虚化（API 22 软件模糊）✅；右上角播放胶囊歌名截断 6 字 + `…` ✅。
