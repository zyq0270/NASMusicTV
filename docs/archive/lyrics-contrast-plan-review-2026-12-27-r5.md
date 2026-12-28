# 第五轮审阅报告：`docs/archive/lyrics-contrast-plan.md`（v1.6 → v1.7）

> **审阅日期**：2026-12-27 ｜ **审阅对象**：`docs/archive/lyrics-contrast-plan.md` v1.6（918 行）｜ **结论**：发现 **11 项问题**（3 项逻辑/规格、4 项行号、3 项事实表述、1 项方法学），**全部已直接订正进文档**，文档升 **v1.7（928 行）**。
> **边界**：本轮**只改 Markdown 文档**——未修改任何 Kotlin / Gradle / 测试源码，未操作电视（`192.168.0.113:5555`）与手机，未 commit / push / tag / release / checkout，未改 git 全局配置。

---

## 0. 本轮方法（与前四轮不同的独立复核口径）

1. **全文通读** v1.6 全部 918 行，逐节核对内部一致性（§3.2 ↔ §3.3 ↔ §3.6 ↔ §3.7 ↔ §7 ↔ §8 ↔ 变更记录）。
2. **源码回读核验（只读）**：把文档引用的每一个 `文件:行号` 与函数签名逐一比对真实源码——`Theme.kt`、`VinylCover.kt`、`PhotoEdgeBackdrop.kt`、`PhotoPortraitStage.kt`、`LyricsView.kt`、`KaraokeLyricsView.kt`、`KaraokePlaybackScreen.kt`、`NowPlayingScreen.kt` 与 `TvNowPlayingFeedbackGateTest.kt`。
3. **数值独立复算**：按 §3.6 规则写了两版模拟器（`double` 与 **float32**），复算 §3.3 亮度表 6 行 + §7.3 全部 11 条用例 + scrim 黑/白试算择优。**float32 版才是 Kotlin 语义**（Compose `Color(Float,…)` 用 `(v*255f+0.5f).toInt()` 量化、`relativeLuminance` 全程 `Float`）。

---

## 1. P1 — 逻辑 / 规格错误（会直接改变实现行为）

### P1-1 §3.6 步骤 4-3 的同侧条件写反了（原 v1.6 L373）

- **原文**：`normal = best(...)`；若 `!side(normal) == !side(current)`（即 `side(normal) != side(current)`）……
- **问题**：Kotlin 里 `!` 的优先级**高于** `==`，所以 `!side(normal) == !side(current)` 实际被解析为 `(!side(normal)) == (!side(current))`，**等价于 `side(normal) == side(current)`（同侧）**——与紧跟的括号注释「即 `side(normal) != side(current)`」以及该步「异侧才重选」的语义**正好相反**。实现者照抄会得到「同侧时重选、异侧时保留」的倒置逻辑，`mixedPolarity` 与同侧软约束整体失效。
- **订正**：改为 `side(normal) != side(current)`，并加防复发注释（明确写出 `!a == !b` 在 Kotlin 中是同侧，不要再这样写）。
- **佐证**：§3.3-3（原 L201）对同一步骤的描述本来就写的是正确的 `side(normal) != side(current)`，属 §3.6 与 §3.3 之间的**内部矛盾**，本轮已统一。

### P1-2 §3.7 B1 残留 `BuiltEdgeBackdrop` 可见性自相矛盾（原 v1.6 L462）

- **原文**：句首写「新增 `data class BuiltEdgeBackdrop(...)`（**可见性统一写 `internal`**……）」，句中又自我推翻：「`buildEdgeBackdrop` 目前是 `fun`（public）！……⇒ **必须保持 `BuiltEdgeBackdrop` 与 `buildEdgeBackdrop` 同为公开（不写 `internal` 修饰符）**」。
- **问题**：同一句里先给 `internal` 结论再推翻；且与 §3.6 API 变更表（原 L401，上一轮已写死「可见性写死为公开」）**直接冲突**。实施者读到句首就会写 `internal` ⇒ public 函数返回 internal 类型 ⇒ `exposes its internal return type` 编译失败。
- **订正**：整句重写为唯一表述——「**可见性写死为公开（不加 `internal` 修饰符）**」，并保留原因（`buildEdgeBackdrop`（`:121`）是公开 `fun`）与 `ColorField` 保持 `private` 的理由；显式标注「⛔ 不要再写『公开或 internal 均可』」。
- **源码复核**：`PhotoEdgeBackdrop.kt:121` 确为 `fun buildEdgeBackdrop(`（无修饰符 = public）、`:320` 确为 `private fun buildColorField(`、`:66` 确为 `data class EdgeBackdrop(`（public）。

### P1-3 §7.3 第 7 条 `PhotoAccent` 对 `#6B6B6B` 的对比度数值错误（原 v1.6 L704）

- **原文**：「`PhotoAccent` 对 `bg` 对比 ≈**2.26** < 3.5」
- **实测**：`#E4684C`（L=0.2692）对 `#6B6B6B`（107/255，L=0.1470）= **1.62**（float32 复算 1.6199）。原值 2.26 偏高约 40%。
- **订正**：改为 `≈**1.62** < 3.5（float32 复算 1.6199）`。该条的其余数值经复算**全部正确**：`mix(PhotoAccent, White, 0.75) ≈ #F8D9D2` 对 bg = 4.0215（文档写 ≈4.02 ✓）、`current` 实测 `#F8D9D2` ✓、`sung` 实测 `#0F172A` ✓、`cr(current, sung)` = 13.47 ✓、`coverage` 全 1f ✓、`needsShadow/needsScrim` 均 false ✓；负自检（把 `current` 换回 `PhotoAccent` 后达标比例 0f < 0.9f）依然成立。

---

## 2. P2 — 行号错误（按原行号定位会找不到）

| # | 文档位置（原 v1.6） | 文档原写 | 实际 | 说明 |
|---|---|---|---|---|
| P2-1 | §3.7 B4 第 4 条（L494） | 横屏 `NowPlayingScreen.kt:859` / 竖屏 `:2311` | **`:841` / `:2293`** | `:859` / `:2311` 实为 overlay lambda 内的 `if (isRadio)` 行；`PhotoPortraitStage(` 调用在 `:841` / `:2293`，overlay lambda 体分别从 `:851` / `:2303` 起 |
| P2-2 | §3.7 B4（L496） | 竖屏 `highlightMode = highlightMode` 在 `:2331` | **`:2330`** | 横屏 `:880` 正确；竖屏实际在 `:2330`（`LyricsView(` 在 `:2327`） |
| P2-3 | §7.4 `karaokeScreenOk`（L781） | `KaraokeProgressLine` 内 3 个 `Box(` 在 `:631/:638/:645` | **`:628/:635/:642`** | 数量（3 个）正确，仅行号偏移；声明 `:618`、`MiniIconButton` `:657` 均正确 |
| P2-4 | §3.7 通用约定（L426）+ §7.4 `theme_contract`（L760） | `object CompactSizes`（`:769`） | **`:771`** | `:769` 是其 KDoc 内的一行；`object CompactSizes {` 实际声明在 `:771` |

> 门禁判据本身不受影响：`region(flatKp, "private fun KaraokeProgressLine(", "private fun MiniIconButton(")` 的两个锚点、`occurrences(…, "Box(") == 3`、`region(flat, "internal fun resolvedLyricsThemeData(", "object CompactSizes {")` 的终点字符串**都仍然成立**（只是文档里的行号注释写错）。

---

## 3. P3 — 事实 / 口径表述不准确

### P3-1 `lyricsThemeData` 的字号口径（原 v1.6 L549）

- **原文**：「`lyricsThemeData` 的 `currentLine.fontSize` 是 `FontSize.DisplayLarge`（**TV 47sp**）」
- **实际**：`Theme.kt:677` 的 `lyricsThemeData` 是**非 Composable 纯函数**（无 `@Composable`），用的是**常量** `FontSize.DisplayLarge` = **41.sp**（`Theme.kt:424`），**不按设备分档**；TV 的 47.sp 属于 `DisplayLargeTv`（`:425`），只有 Composable 的 `FontSize.displayLarge()`（`:443`，按 `LocalPhoneCompact` 取 41/47）才分档——而 `photoLyricsThemeData`（`:719`，`@Composable`）用的正是 `displayLarge()` / `display()` / `title()`。
- **订正**：整句改为准确表述，并保留原结论（`LyricsView` 显式传 `fontSize` 覆盖 `style.fontSize`，普通页字号不变）。§4-2（原 L593）写「`lyricsThemeData` 用 `FontSize.DisplayLarge`」**本来就是对的**，未改。

### P3-2 K 歌「α=0.6 最亮」是理论极值下界，不是 128 点网格实测（原 v1.6 L175 / L625）

- **原文**：§3.3 表与 §6 写「α=0.6 最亮处 L≈0.1647、白字最低 4.89、`textPrimary` 4.16、黄 4.55」。
- **实际**：α=0.6 只在**全局 y 恰为 0.5** 时取到；128 点网格是 8 行**等分中心**，y ∈ {0.0625, 0.1875, …, 0.9375}，最接近 0.5 的是 y=0.4375 / 0.5625 ⇒ α = **0.625**。float32 复算网格实测最亮 **L=0.1468**，白字 5.33、`textPrimary` **4.54**、黄 **4.97**（α=0.8 最暗端 L=0.0532 与文档一致）。
- **订正**：§3.3 表与 §6 两处都补注「这是 α=0.6 理论极值下界；128 点网格实测最亮 α=0.625 / L=0.1468 / `textPrimary` 4.54 / 黄 4.97，比下界更宽松」。**结论不变**（`normal`/`sung` 恒过 3.0、本档不会换色）。

### P3-3 `KaraokePlaybackScreen.kt:641` 的注释同样过时（原 v1.6 L545 未提）

- 文档只指出 `:399` 的「青色→蓝色渐变」是过时描述；实际 `:641` 的「渐变进度填充」**同样是过时描述**（`:647` 是纯色 `NasMusicColors.Primary`）。
- **订正**：§3.7 C5 补记一条「`:641` 注释与 `:399` 一样过时，改注释即可、不改代码」。

---

## 4. P4 — 方法学提示（新增）

### P4-1 「实测」值必须按 Kotlin `Float`（32 位）复算

- 复算中发现 **double 与 float32 会差 1 个通道**：§7.3-3 的 `#474747` 用例 `dim`，float32 得 **`#C0C4CA`**（= 文档原值，正确）、double 得 `#C0C3CA`。
- **订正**：§7 前言新增一条——本文所有「实测 hex / 实测对比度」按 **Kotlin `Float`（32 位）** 语义复算；断言精确 hex 时以实现实际值为准或按每通道 ±1 容差，**不要照抄本文 hex 写死 `==`**。

---

## 5. 复算核验通过项（维持不变，附 float32 实测值）

**§3.3 亮度表 6 行全部吻合**（`immersiveFull` 两步 src-over：照片 `alpha=0.92` 叠 accent，再叠 `0.46` 黑，每步 8bit 量化）：

| 灰阶区间 | 有效亮度（实测） | 白字最低 | `textPrimary` | `textSecondary` | 与文档 |
|---|---|---|---|---|---|
| 0.20–0.80 | `#191919` 0.0097 – `#666666` 0.1329 | 5.742 | 4.884 | 1.977 | 0.010–0.133 / 5.74 / 4.88 / 1.98 ✓ |
| 0.10–0.90 | `#0D0D0D` 0.0040 – `#727272` 0.1683 | 4.811 | 4.092 | 1.656 | 0.004–0.168 / 4.81 / 4.09 / 1.66 ✓ |
| 0.05–0.95 | `#060606` 0.0018 – `#787878` 0.1878 | 4.415 | 3.756 | 1.520 | 0.002–0.188 / 4.42 / 3.76 / 1.52 ✓ |

**§7.3 全部 11 条断言复算成立**（节选关键值）：

| 用例 | 文档断言 | float32 实测 |
|---|---|---|
| 1 黑底 IMMERSIVE | 设计色全保留、coverage 全 1f、无阴影/scrim | `primary`/`textPrimary`/`textSecondary`/`#FFFF00`，全 1f，`needsShadow/needsScrim=false`、`mixedPolarity=false` ✓ |
| 2 白底 IMMERSIVE | `#1D8A7C`/`#0F172A`/`#4B515F`/`#595900` | 逐字符一致；`played == dim`、`needsShadow=false`、`mixedPolarity=false` ✓ |
| 3a `#606060` | `cr(primary)=3.378 ∈ (3.0,3.5)`、`current ≈ #CBF4EF` | 3.3782；`current=#CBF4EF`、`coverage[CURRENT]=1f` ✓ |
| 3b `#474747` | `cr(textSecondary)=3.199`、`dim ≈ #C0C4CA`、对比 5.30 | 3.1989；`dim=#C0C4CA`（**float32 才是这个值**）、`cr(dim,bg)=5.3049` ✓ |
| 4 接缝 64+64 | `coverage[CURRENT]=0.5`、`needsShadow`/`needsScrim`=true、`scrimColor=Black`、黑侧 2.5 > 白侧 1.0、PHOTO 黑 2.0 > 白 1.5、scrim 后 `needsShadow` 仍 true | 全 0.5；trial 黑 `(sum 2.5, min 0.5)` vs 白 `(1.0, 0.0)`；PHOTO 黑 `(2.0, 0.0)` vs 白 `(1.5, 0.0)`；`final.needsShadow=true`、`needsScrim=false`、`scrimColor=Black`、四项互异成立 ✓ |
| 5a PHOTO 黑底 | `current=PhotoAccent`、`sung=photoSungColor`、对比 3.11 | `#E4684C` / `#FEF7F6`、`cr=3.1096`、全 1f ✓ |
| 5b PHOTO 白底 | `#944431` / `#000000`、可辨 ≥3 | 一致；`current != sung` 且 `cr ≥ 3` ✓ |
| 5c KARAOKE band | `normal=textPrimary`、`sung=karaokeHighlight`、全 1f、`cr(normal,sung) < 3.0`（≈1.09） | `#E8EDF5` / `#FFFF00`、全 1f、`cr=1.0948` ✓ |
| 6 KARAOKE 自定义调色板 + 接缝 | `coverage[CURRENT]<0.9`、`[DIM]<0.9` 但 `[NORMAL]=[SUNG]=1f`、`needsShadow/needsScrim=false`、`normal != sung`、`mixedPolarity=false` | `CURRENT=0.5`、`DIM=0.5`、`NORMAL=1.0`、`SUNG=1.0`；`normal=#6B6B6B` ≠ `sung=#707070`；均 false ✓ |
| 7 PHOTO `#6B6B6B` | `current != PhotoAccent`、`coverage[CURRENT]=1f`、`sung` 过 SUNG | 见 P1-3；`current=#F8D9D2`、`sung=#0F172A`、全 1f、`needsShadow=false` ✓ |
| 8 `#8A×40+#66×88` | `needsScrim=true`（dim/played 0.6875 < 0.70）、`scrimColor=Black`、白 scrim 反例 `needsShadow=true`、`resolveWithScrim` 后 `needsShadow=false` 且 coverage 全 1f | raw `DIM=PLAYED=0.6875`、`current=#000000`、`normal=#0F172A`（同侧重选生效）、`scrim=Black`；白 scrim 反例 `coverage[NORMAL]=0.6875`、`needsShadow=true`；final 全 1f、`needsShadow=false` ✓ |
| 10 `#808080` | `side(current)==side(normal)`、`mixedPolarity=false`、`current=#FFFFFF`、`normal=#E8EDF5` | 一致 ✓ |

**写真位置剖面手算复核**（与 §3.3 表一致）：列中心 `(0.75, 0.3)`、`ax=0.421875` ⇒ dim 0.3405 / column 0.30 / bottom 0 ⇒ keep 0.4616（文档 0.462 ✓）⇒ L=0.1812（文档 0.181 ✓）、白字 4.541（文档 4.54 ✓）、`textPrimary` 3.864（文档 3.86 ✓）；全网格最暗 `(0.9844, 0.9375)` L=0.0091（文档 0.009 ✓）、黑字 1.183（文档 1.18 ✓），最亮 `(0.5156, 0.0625)` L=0.7605（文档 0.761 ✓）、白字 1.296（文档 1.30 ✓）。

**K 歌叠层手算复核**：α=0.8 纯白底 → RGB8 (61,65,78) L=0.0532（文档 0.0532 ✓）；α=0.6 → (109,113,122) L=0.1647（文档 0.1647 ✓）、`textPrimary` 4.161（文档 4.16 ✓）、黄 4.555（文档 4.55 ✓）、互对比 1.095（文档 1.09 ✓）；黑图 α=0.6 → L≈0.0034（文档 0.0033–0.0034 ✓）。

**门禁锚点与源码结构全部核实**（未改）：`PhotoEdgeBackdrop.kt` 中 `EdgeBackdrop`(`:66`) → `buildEdgeBackdrop`(`:121`) → `rememberEdgeBackdrop`(`:227`) → `buildColorField`(`:320`) 顺序；`rememberBody` 内 `EdgeBackdrop(`(`:299`) 先于 `src.recycle()`(`:307`)；`PhotoPortraitStage.kt` 中 `PhotoEdgeExtension`(`:104`) → `LyricsScrim`(`:158`) → `PhotoLyricsTheme`(`:214`) → `PhotoPortraitStage`(`:266`，文件最后一个 `fun`)、根 `Box`(`:308`)、纯黑底(`:358-359`)、`PhotoEdgeExtension` 调用(`:362`)、`overlay()`(`:386`)；`KaraokeLyricsView.kt` 中 `KaraokeLyricsView`(`:57`) → Inner(`:81`，两处调用 `:72`/`:75`) → `internal fun karaokePacingFraction(`(`:201`) → `internal fun KaraokeLineText(`(`:308`，末函数，底层 `color = baseColor`(`:328`) 在顶层 `color = sungColor`(`:346`) 之前)；`LyricsView.kt` 的 `val textColor = when {`(`:348`) 紧跟 `val fontSize = when {`(`:355`)、唯一 `KaraokeLineText(`(`:375`)、`Text(`(`:389`)、`:293`/`:426`/`:427`/`:431`；`VinylCover.kt` 的 `ImmersiveCoverBackdrop`(`:223`，含 `android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S`(`:233`) 与 `rememberBlurredCoverBitmap(`(`:245`)) → `rememberCoverAccent`(`:276`) → `extractAccent`(`:287-301`) → `VinylDisc`(`:316`)；`KaraokePlaybackScreen.kt` 根 `Box`(`:193`)、`bgUrl`(`:335`)、`:401` 歌词框 / `:404` `0x66000000` / `:406` `KaraokeLyricsView(` / `:416` `KaraokeProgressLine(` / `:618` 声明 / `:657` `MiniIconButton`；`TvNowPlayingFeedbackGateTest.kt:83` 的 region 终点确为 `"private fun rememberCoverAccent("`。

---

## 6. 对前四轮报告的勘误（r1–r4 文件本身按约定**不改**）

| 报告 | 位置 | 原文 | 实际 |
|---|---|---|---|
| r4 | L31 | `rememberEdgeBackdrop` 已设 `.memoryCachePolicy(CachePolicy.DISABLED)`（`:263`） | 实际在 **`PhotoEdgeBackdrop.kt:267`**（`:263` 是 `ImageRequest.Builder(context)` 行） |
| r4 | L100 | `object CompactSizes {`（`:769`） | 实际声明在 **`Theme.kt:771`**（`:769` 是其 KDoc 内的一行）；方案文档 §3.7/§7.4 已同步订正为 `:771` |

r1–r3 本轮未发现需要勘误之处。

---

## 7. 验证方式与未做事项

**本轮实际执行的验证**：
- 全文通读 + 交叉引用扫描（残留旧值扫描：`≈2.26`、`NowPlayingScreen.kt:859`、`:2331`、`:631/:638/:645`、`CompactSizes（:769）`、`!side(normal) == !side(current)` 在正文均已归零，仅保留在头部 v1.7 行与 V1.7 变更记录的「由 X 订正为 Y」引用中）。
- 文档结构检查：928 行、18 个代码围栏成对闭合、CRLF 行尾保持（928 CRLF / 0 裸 LF）、末尾换行正常。
- 数值复算：两版模拟器（double / float32）复算 §3.3 六行 + §7.3 十一条 + scrim 试算 + 写真/K 歌手算校核。

**本轮未做（按边界与任务范围）**：
- 未运行 `./gradlew.bat` 编译 / 单测 / lint（文档-only 任务；本轮未改任何源码）。
- 未做真机 / 电视视觉验收（按 AGENTS.md 设备边界，电视由所有者验收）。
- 未 commit / push / tag / release / checkout；`git status` 仍只有 `docs/` 下未跟踪文档，无已跟踪源码改动。
- 未改 r1–r4 审阅报告文件（勘误只记在本报告 §6）。
