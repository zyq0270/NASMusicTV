# 《歌词文字配色对比度自适应方案》v1.4 复审报告（r3）

> **审阅对象**：`docs/archive/lyrics-contrast-plan.md` v1.4（2026-12-27，739 行）→ 订正后 v1.5
> **审阅基准**：`main`（行号沿用文档基准 `61cd5ec`，2026-12-27）；本轮只读源码与文档，不改源码、不操作设备
> **审阅方法**：① 通读全文（§1–§8 与变更记录）；② 逐个核对 `file:line` 引用与现有调用点/门禁；③ 用 `Theme.kt:337-351` 的同款 WCAG 算法复算关键数值与 §3.6 固定步骤；④ 按 §7 测试断言回算期望值（含正/负样本）。
> **总体结论**：v1.4 的架构、注入点、8 步落地与 §7/§8 规格基本可直接开发，但发现 **6 项会改变实现/效果的必改问题**（换歌状态沿用、条件 `remember`、scrim 口径不一致、尺寸降级公式、测试参数、去框门禁漏检），另有若干数值、口径与实现细节需订正。**已直接订正文档为 v1.5**；本报告记录问题与订正依据。

---

## 1. 必改问题（H1–H6，已订正）

### H1 沉浸档 `produceState` 在换 URL 时不会重置，切歌会沿用上一首颜色
- **问题位置**：v1.4 §3.7 A1（`rememberImmersiveBackdropData`）。
- **依据**：Compose `produceState(initialValue, keys…)` 内部用无 key 的 `remember { mutableStateOf(initialValue) }`，key 变化只重启 `LaunchedEffect`，**不会把 `value` 重置为 `initialValue`**。按 v1.4 原稿，切换 `url` 时会继续显示上一首的 `ImmersiveBackdropData`（旧 accent / 旧 samples），直到新解码结束；且 `rememberAnimatedLyricColors(resetKey = currentSong?.id, target = resolution.colors)` 会以旧颜色为新歌起点，违反 §3.8「沉浸切歌/加载中先 fallback 色，解码完替换」与 §8「切歌不沿用上一首颜色」。
- **订正（v1.5）**：改为 `val initial = remember { … }` + `var data by remember(url, aspect) { mutableStateOf(initial) }` + `LaunchedEffect(url, aspect)`（或把 `produceState` 包在 `key(url, aspect)` 内）；并写明 `loadImmersiveBackdropData` 用 `runCatching`、成功 bitmap 在 `finally` 中 `recycle()`、异常返回 fallback。

### H2 K 歌状态流有两处 Compose/状态错误：条件 `remember` 与换歌不重置
- **问题位置**：v1.4 §3.7 C2（`rememberKaraokeLyricsStyle` 的状态片段）。
- **依据**：
  1. 原稿在 `if (resolution != null)` 内调用 `rememberAnimatedLyricColors(...)` → **条件调用 `remember`**。`resolution` 会随加载从 null 变非 null，Compose 槽表会错位/崩溃；必须在 early return 之前无条件调用。
  2. 原稿 `produceState` key 为 `bgUrl/rootSize/band`，不含 `songKey` 且不重置；换歌时 `resolution` 可能暂时保持上一首结果，导致新歌一开始沿用旧颜色（`last` 重置也挡不住 resolution 非空）。
- **订正（v1.5）**：`samples` 与 `last` 都用 `remember(songKey)` 持有（换歌清零）；`LaunchedEffect(songKey, bgUrl, rootSize, band)` 加载；同歌换轮播保留旧 `samples` 到新结果写入、解码失败保留旧样式；`rememberAnimatedLyricColors(songKey, target)` 在 early return 前无条件调用，`target = resolution?.colors ?: last.value?.colors ?: fallbackColors`。

### H3 局部 scrim 的 UI 与统计口径不一致（0.18→0.28→0.18 渐变 vs 0.22 常数）
- **问题位置**：v1.4 §3.4、§3.7 C4/D、§4、§8.2。
- **依据**：§3.4 的实现写 `Brush.verticalGradient(listOf(c.copy(alpha=0.18f), c.copy(alpha=0.28f), c.copy(alpha=0.18f)))`，而 `resolveWithScrim` 统一调用 `BackgroundStats.applyScrim(samples, color, 0.22f)`。UI 实际铺 0.18–0.28 渐变，统计却按 0.22 常数重算，二次结果的颜色保证不严格对应实际画面。
- **订正（v1.5）**：统一为 `0.22` 纯色蒙层（`background(c.copy(alpha = 0.22f))`），与 `applyScrim(..., 0.22f)` 同值；同时规定 `KaraokeLyricsViewInner` 始终用 Box 包裹 Column（scrim 作首子节点），避免 scrim 显隐导致子树层级变化。

### H4 `PhotoBackdropInfo` 的清晰尺寸降级公式把两个方向都乘了 `edgeFraction`
- **问题位置**：v1.4 §3.7 B2。
- **依据**：`rememberEdgeBackdrop` 的真实逻辑是横屏 `cleanWidthPx = min(W*edgeFraction, H*aspect)`、`cleanHeightPx = H`；竖屏 `cleanWidthPx = W`、`cleanHeightPx = min(H*edgeFraction, W/aspect)`。原稿在 `edge == null` 时把 `cleanWidthPx` 与 `cleanHeightPx` 都乘 `edgeFraction`（横屏把高度缩成 0.5H、竖屏把宽度缩成 0.6W），使 `rememberPhotoLyricsResolution` 的加载期锚点算错。
- **订正（v1.5）**：降级只缩清晰方向——横屏 `cleanWidthPx = W*edgeFraction, cleanHeightPx = H`；竖屏 `cleanWidthPx = W, cleanHeightPx = H*edgeFraction`。

### H5 `srcOver` 测试的参数顺序写反，按文档签名算不出文档期望值
- **问题位置**：v1.4 §7.2 第 2 条。
- **依据**：§3.6 签名是 `srcOver(dst, src, alpha)`；`srcOver(Color.Black, Color.White, 0.46f)` = `0.46*White + 0.54*Black` ≈ 117，而测试期望 `0.54*255 ≈ 138`。期望值对应 dst=White、src=Black。
- **订正（v1.5）**：测试改为 `srcOver(Color.White, Color.Black, 0.46f)`；同节第二例 `srcOver(Color.White, Color(0xFF0C1222), 0.6f)` 参数正确，保持不变。

### H6 K 歌「去黑框」门禁的区域从 `KaraokeLyricsView(` 起，根本查不到背景行
- **问题位置**：v1.4 §7.4 第 4 条。
- **依据**：待删除的 `.background(Color(0x66000000), FlatShape.md)` 位于 `KaraokePlaybackScreen.kt:404`，在 `KaraokeLyricsView(`（`:406`）之前；按原稿的 region 起点扫描，即使不删背景也恒绿。
- **订正（v1.5）**：改为断言 `KaraokePlaybackScreen.kt` 剥注释后**整个文件**不含 `0x66000000`（该文件仅原 `:404` 一处；MV 的 `0x66000000` 保留不动）。

---

## 2. 数值与口径订正（M1–M5，已订正）

### M1 K 歌渐变复算数值写错
- 原文：有效底 `L 0.005~0.13`，白字 `5.7~11.0`、黑字 `1.1`。
- 复算（`Theme.kt` 同款算法，`#0C1222` 以 α 0.6–0.8 叠在 0..255 图像上）：有效底 **L≈0.0048–0.1645**（纯白图 α=0.6 最亮），`textPrimary` 最低 **4.16**、纯白 **4.90**、黄 `#FFFF00` **4.56**（均 ≥3.0）；因此 `normal`/`sung` 恒取设计色、不会换色（定性结论不变，数值已改）。
- 涉及：§3.0②、§3.3 表、§6。

### M2 已播放行 `TextSecondary@0.45` 的「对比度上限约 1.1」不成立
- 按 sRGB 合成 `0.45*TextSecondary + 0.55*bg` 遍历灰阶：最高约 **2.25**（灰 20）、白底 **1.54**、中灰 151 附近 **≈1.00**（全局最低）；仍远低于 4.5，不能靠选色挽救。
- 涉及：§1.1、§3.3-2（已播放行条）。

### M3 `resolve` 的辅助函数混用 `pick`/`best`，`distinctSatisfied` 口径不完整
- v1.4 步骤 3 定义 `pick`（无 exclude 兜底），步骤 4 又定义 `best`，正文混用；`distinctSatisfied` 只检查 `current`/`sung`，未写全 IMMERSIVE/PHOTO 要求的 `current != normal`、`normal != dim`、`normal != sung`。
- 订正：步骤 3 统一定义 `best(chain, 门槛, exclude=∅)`（含链序、score、minContrast 打平与排除清空防御）；步骤 4 全部改用 `best`；步骤 5 写死页面口径：
  - `IMMERSIVE`：`current≠normal && normal≠dim && current≠sung && normal≠sung`；
  - `PHOTO`：同四项 + `contrastRatio(current, sung)≥3.0`；
  - `KARAOKE`：仅 `normal≠sung`。
- 同时明确：写真档三档文字阴影由 `photoLyricsThemeData` 始终附带，`needsShadow` 只用于非写真页添加 0.50/2dp/12dp 阴影与兜底记录，不撤销写真既有阴影（避免与 §3.6 API 表/§3.7 B4 冲突）。

### M4 测试/实现细节缺失
- `PhotoEdgeBackdrop.fieldColors` 的 Int 颜色未强制 alpha=1 → 补 `0xFF000000 or (it and 0x00FFFFFF)`。
- `mapThumb` 的「最近像素」未写公式，而 §7.2 `red,red,blue,blue` 裁剪测试依赖像素落点 → 补 `px=(sx*width).toInt().coerceIn(...)`。
- `KaraokeLineText` 目前两层 `Text` 不读 `LocalTextStyle`，只加 `shadow` 参数不够 → 明确两层都传 `style = LocalTextStyle.current.copy(shadow = shadow)` 并导入 `androidx.tv.material3.LocalTextStyle`。
- `LyricsView`/`KaraokeLyricsView` 都是 wrapper + Inner 两层，compact 分支有两个调用点 → 明确新参数在 `:94/:97`、`:72/:75` 全部透传，否则参数丢失。

### M5 性能声称 `resolve <1ms` 未测量
- v1.4 §3.7 通用约定写「≤768 样本 × 候选数，<1ms」；无基准依据，且若每候选每样本重复 `relativeLuminance` 的 `pow`，开销会放大。
- 订正：去掉未验证的 `<1ms`，改为「`ColorSamples` 构造时预计算样本亮度，`score`/`minContrast` 复用；仅在 samples/palette 变化时重算」。

---

## 3. 事实/行号/一致性校正（N1–N6，已订正）

- **N1**：`KaraokeLineText` 两处调用行号 `:163/:178` 附近 → 实际 `:157`、`:175`。
- **N2**：§3.7 B2 原写「补 `LocalUiMode` / `UiMode` 导入」→ 两符号及 `BoxWithConstraints` 已被 `PhotoPortraitStage.kt` 使用/导入（`:11/:43/:46`），根层 `density` 也已存在（`:288`），无需新增。
- **N3**：§3.2 缓存口径「按 URL 做 LRU」→ 统一为 `url|尺寸|band`（与 §3.6/§3.7 一致）。
- **N4**：§3.8 失败语义表补：写真换图加载中若旧 `edge` 仍在则沿用旧 `EdgeBackdrop/fieldColors` 到新图到达（现有 `produceState` 行为）；K 歌同歌已有旧结果时解码失败保留旧 style。
- **N5**：§3.7 B1 `fieldColors` alpha 强制；§3.6 步骤 4-2「按 6 的页面口径」→「按步骤 5 的页面口径」；§3.6 第 6 步「veil」→「0.22 纯色蒙层」；§8.2「渐变 veil」→「0.22 纯色局部蒙层」。
- **N6**：§7.3 第 4 条「5 色仍互斥」措辞过强（§3.3-3 并未要求 `dim ≠ sung`）→ 改为「满足步骤 5 的 distinct 条件（列出四项；`dim` 与 `sung` 允许同色）」；§7.3 第 9 条补 `resolveWithScrim` 首轮无 scrim 时返回 `raw`、有 scrim 时 `needsScrim=false` 且透传 `scrimColor`。

---

## 4. 核对通过、未改动的关键事实

- 65 个既有 `file.kt:line` 引用均在对应文件范围内；`KaraokePlaybackScreen.kt:404`、`KaraokeProgressLine:618-650`、`PhotoPortraitStage.kt:214/223-231/279-287`、`NowPlayingScreen.kt:757/877/2155/2327/2445` 等接点核对一致。
- `PhotoAccent #E4684C` 与 `photoSungColor(PhotoAccent)`（≈`#FEF7F6`）对比度 **3.12**；`PhotoAccent` 相对亮度 **0.269**。
- 白底/黑底/灰 `#808080` 的解析结果与 §7.3 期望一致（如灰底 `normal` 与 `current` 同侧、黑底保留设计色、白底 all coverage 1.0 且 `mixedPolarity=false`）。
- 接缝样本（`0.1/0.81`）首轮 `needsScrim=true`、`scrimColor=Black`、`needsShadow=true`，`resolveWithScrim` 后 `needsScrim=false` 且 distinct 成立。
- K 歌自定义灰调色板负样本：`metrics` 只含 `normal`/`sung` 时 `needsShadow=false`、`needsScrim=false`；若误把 `CURRENT` 算入会变 true。
- `TvNowPlayingFeedbackGateTest.kt:83` region 终点耦合、`PhotoLyricsWordGateTest` 旧 `paletteCopyLine` 用例必须改写等门禁联动说明成立。
- `LyricsView` 中剩余 `NasMusicColors.TextSecondary` 仅空歌词/图标处（`:126/:132`），其他取色点已列入 §3.5 清单；`MvPlaybackScreen` 保留 `0x66000000` 与默认白/黄，属有意不一致。

---

## 5. 验证方式与局限

- **已做**：文档全文回读；关键数值在 Python 复算；§3.6 固定步骤与 §7.3 固定样本试运行；源码只读核对（未修改任何源码）；检查文档围栏与版本号。
- **未做**：未运行 Gradle 单测 / lint / 构建（本轮只改文档）；未在真机或模拟器目视验收；未修改任何 Kotlin 代码；未 commit / push。
- **后续**：按 v1.5 §4 实施后，按 §7 全量实现测试（含固定种子随机 100 组），按 §8 在真机/CI 验收。
