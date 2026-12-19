# NASMusicTV 扁平化 UI · 开发实施手册

> 配套方案：[FINAL-SPEC.md](./FINAL-SPEC.md)（最终开发规格）· [README.md](./README.md)（v1.11 历史）· [prototype.html](./prototype.html)（视觉）
> 本手册定位：**把方案翻译成可直接开工的工程产物**。方案回答"为什么 / 做成什么样"，本手册回答"第几步、改哪个文件、写什么代码、跑什么命令算过"。
> 基线：`main` / `versionName 2.39.52` / `versionCode 237`；所有数字由 `scripts/audit_ui_token_drift.py`（见 [§9 审计脚本](#9-审计脚本完整可落盘)）在该基线上实测。
> 逐 call-site 明细见 [SITES.md](./SITES.md)（94 文件 / 265 圆角 / 497 padding / 114 spacedBy / 123 focusScale / 126+121 焦点色 / 46 符号）。
>
> ⚠️ **本手册是实施规格，不是已完成代码**。`FlatTokens.kt` / 审计脚本 / 门禁测试在本文给出完整可落盘代码，需要按 Phase 0 步骤创建；创建后本手册的代码块即为唯一真源。

> ⛔ **v1.12 最终基线（2026-12-18）**：本手册 v1.11 的 `FocusEmphasis` / `focusEmphasis` / `highlightEnabled` / `focusedScale` / 按钮样式档已作废。**开发以 [FINAL-SPEC.md](./FINAL-SPEC.md) 为准**；本文保留步骤 / 脚本 / 门禁骨架，冲突处以 FINAL-SPEC 为准。
> 配套：[FINAL-SPEC.md](./FINAL-SPEC.md)（最终开发规格）· [README.md](./README.md)（历史）· [prototype.html](./prototype.html)（视觉）· [SITES.md](./SITES.md)（call-site）。

---

## 目录

- [0. 怎么使用这本手册](#0-怎么使用这本手册)
- [1. 开工前决策清单（Go / No-Go）](#1-开工前决策清单go--no-go)
- [2. Phase 0 · 基线与脚手架](#2-phase-0--基线与脚手架)
- [3. Phase 1 · 全局 token 替换](#3-phase-1--全局-token-替换)
- [4. Phase 2 · 控件纯扁平 + 焦点](#4-phase-2--控件纯扁平--焦点)
- [5. Phase 3 · 区块重排](#5-phase-3--区块重排)
- [6. Phase 4 · 我的 / 队列 / 连接](#6-phase-4--我的--队列--连接)
- [7. Phase 5 · 搜索弹层 / 浅色 / 性能](#7-phase-5--搜索弹层--浅色--性能)
- [8. Phase 6 · 收口](#8-phase-6--收口)
- [9. 审计脚本（完整可落盘）](#9-审计脚本完整可落盘)
- [10. 门禁测试（完整可落盘）](#10-门禁测试完整可落盘)
- [11. 新组件接口签名](#11-新组件接口签名)
- [12. 验收命令速查](#12-验收命令速查)
- [13. 事实更正（相对方案 v1.11）](#13-事实更正相对方案-v111)

---

## 0. 怎么使用这本手册

### 三层文档的分工

| 文档 | 回答什么 | 谁读 |
|---|---|---|
| **`FINAL-SPEC.md`** | **最终开发基线**：最终形态、组件、页面、接口、阶段、门禁、验收 | **开发者 / 评审** |
| `README.md` | 为什么改、改成什么样、11 轮裁决的来龙去脉（历史） | 决策者 / 评审 |
| **本手册** | 先做什么、改哪个文件、写什么代码、怎么验（步骤骨架） | **开发者** |
| `SITES.md` | 每一处 token 漂移在哪个文件哪一行 | 开发者（按值批量改时查） |

### 三条执行纪律

1. **一个 Phase 一个提交，一个域一个提交**（Phase 1 内）。提交信息 `Conventional Commits + 中文描述`。先本地提交，推送另行确认。
2. **每完成一个可量化动作，跑一次门禁**（§12 命令表），不要攒到最后。门禁红了先修再继续。
3. **数字以脚本实测为准，不手抄文档**。方案文档里的 265 / 499 / 129 是 v1.10 口径；本手册的 265 / 497 / 114 是本次实测口径（差异来源见 §13）。改完代码后重跑脚本，数字应当下降。

### 开工前置条件（不满足则停）

- [ ] 已读 [FINAL-SPEC.md](./FINAL-SPEC.md) §0 / §1 / §3 / §4 / §6 / §7；README 仅作历史参考，已看 [prototype.html](./prototype.html) 三形态。
- [ ] §1 的 D1 / D2 / D3 均已收口（v1.12；D3 本期完成）。
- [ ] 本机可构建：`JAVA_HOME`、`local.properties` 两开关、`keystore.properties`（含 `cryptoPassphrase`）已就位（见 `AGENTS.md`）。
- [ ] 视觉基线采集责任人已定：电视截图由**所有者本人拍摄**（代理不得自主操作电视），手机 `adb screencap` 取证。

---

### v1.12 代码差异（先读）

| 项 | v1.11 | v1.12 强制 |
|---|---|---|
| FlatTokens | 含 `FocusEmphasis` / `LocalFocusEmphasis` | 删除；`FlatFocus` 只留 `ringWidth=3dp` / `barWidth=3dp` |
| FocusableSurface | `focusedScale` / `focusedContainerColor` / halo | 透明底、`focusedScale=1f`、`pressedScale=1f`、焦点不变色、3dp 环 |
| 偏好 | `focusEmphasis` / `highlightEnabled` / `animationsEnabled` | 全部删除；不新增 `uiStyle` |
| 搜索 | 弹层复用 `SearchTab` + 结果；per-tab 过滤 | 弹层只做输入/来源/最近/关闭；结果落曲库 tab；per-tab 过滤删除 |
| 我的 | 3 tab + 快捷链接 | 3 tab + 播放全部 + 管理歌单；手机端去头部队列/设置 |
| 艺术家 | 单内容 | 专辑/歌曲 tab |
| 竖屏播放 | MiniPlayer | 无 MiniPlayer；五键底栏 |
| 设置 | 12 分区 | 48 卡（47 + 歌单卡）；缓存 4 统计；歌单卡服务端歌单/推送；百度网盘卡浏览网盘 |
| 门禁 | 旧 7 项 | 新增 PureFlat/NoFocusScale/SearchFlow/MineTabs/ArtistTabs/PortraitNowPlaying/SettingsCoverage |

> 完整代码契约见 FINAL-SPEC §6；本节只列差异，避免误用旧片段。

---

## 1. 开工前决策清单（Go / No-Go）

v1.12 后 D1 / D2 / D3 全部收口，不再有待定项。

| # | 决策 | 状态 / 结论 | 落点 |
|---|---|---|---|
| D1 | 焦点强调默认档 | **已关闭**（v1.12 / E71 / E78）：固定 3dp 描边、无缩放、无柔光带；不接设置项，不做真机二选一 | FINAL-SPEC §2.6 / §6.2 |
| D2 | 为你推荐 | **已关闭**（FINAL-SPEC §4.1）：保留两子行（随心听 + 智能电台），不合并 | FINAL-SPEC §4.1 |
| D3 | 均衡器 BACK 来源记忆（从播放页进入后应回播放页） | **已关闭（本期完成）**：新增 `equalizerOrigin`；从设置→播放或播放页进入，BACK 回来源；无来源回设置 | FINAL-SPEC §4.12 / §5.6 / §6.1 |

> D3 已按「本期完成」写入 FINAL-SPEC §4.12 / §5.6；`AppRoot` 不再把 `Screen.Equalizer` 固定回设置。

---

## 2. Phase 0 · 基线与脚手架

> 目标：建好 token 唯一真源 + 门禁 + 视觉基线，后续 Phase 只是"改引用"。
> 提交：`feat(ui-flat): phase0 token scaffolding`。

### 2.1 步骤清单

| # | 动作 | 验收 |
|---|---|---|
| 1 | 创建 `ui/theme/FlatTokens.kt`（代码见 §2.2） | 编译通过 |
| 2 | `NasPalette` 追加 `hairline` / `hairlineStrong` 两字段 + 深浅两套值（§2.3） | `ThemeContrastTest` 新断言绿 |
| 3 | `NasMusicColors` 追加两个 composable getter（§2.3） | 编译通过 |
| 4 | **确认不新增** `LocalFocusEmphasis`；焦点固定描边（v1.12 / E71） | `grep LocalFocusEmphasis` = 0 |
| 5 | **确认不新增** `FocusEmphasis`；`FlatFocus` 只留 `ringWidth` / `barWidth` | `grep FocusEmphasis` = 0 |
| 6 | 新增 `Modifier.flatFocusBar()`（§2.5） | 编译通过 |
| 7 | `FocusableSurface` 内部默认值改读 token（**签名不变**，§2.6） | 现有 39 个契约测试跑绿 |
| 8 | `ThemeContrastTest` 扩 hairline 深/浅断言（§10.1） | 新断言绿 |
| 9 | 创建 `scripts/audit_ui_token_drift.py`（§9） | 输出与 §0 数字一致 |
| 10 | 创建 `FlatTokenLiteralGateTest`（§10.2） | 当前代码应**红**（有待改字面量）；先登记白名单机制 |
| 11 | 创建 `NoSymbolGlyphInTextTest`（§10.3） | 同上 |
| 12 | **删除** `highlightEnabled` / `focusEmphasis` 偏好与设置行（§2.7） | `grep` 残留 = 0；`ThemeBackupCompatTest` 绿 |
| 13 | 删除死偏好 `animationsEnabled`（§2.7） | 编译通过、无残留引用 |
| 14 | 采集视觉基线到 `docs/snapshot/v2.40-flat/`（§2.9） | 16 页 × 3 形态齐 |
| 15 | 对账 icons 版本 + `AutoMirrored` 类名（§2.8） | 版本写进 README §4.5 |

### 2.2 `FlatTokens.kt`（完整可落盘）

```kotlin
// app/src/main/java/com/nasmusic/tv/ui/theme/FlatTokens.kt
package com.nasmusic.tv.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * 扁平化风格令牌（唯一真源）—— FINAL-SPEC §2。
 *
 * ⛔ 业务文件不得再写圆角 / 间距 / 时长 / 焦点缩放的裸字面量。
 * ⛔ 本文件不新增颜色值：颜色来自 NasPalette（hairline / hairlineStrong；不新增 surface3）。
 * ⛔ 焦点固定描边：3dp 环 + 行左 3dp 条；无 halo、无缩放（v1.12 / E71）。
 */
object FlatShape {
    val none = RoundedCornerShape(0.dp)              // 通栏条、分隔
    val xs   = RoundedCornerShape(4.dp)              // 徽标、角标
    val sm   = RoundedCornerShape(8.dp)              // 按钮、输入、封面
    val md   = RoundedCornerShape(14.dp)             // 卡片、弹层（半径档，不属 4dp 栅格）
    val lg   = RoundedCornerShape(20.dp)             // 大容器（设置侧栏、对话框）
    val pill = RoundedCornerShape(percent = 50)      // 开关、chip、圆形头像
}

object FlatSpace {
    val s1 = 4.dp;  val s2 = 8.dp;  val s3 = 12.dp; val s4 = 16.dp
    val s5 = 24.dp; val s6 = 32.dp; val s7 = 48.dp; val s8 = 64.dp
}

object FlatMotion {
    const val INSTANT  = 90    // 按压反馈
    const val QUICK    = 150   // 焦点态切换
    const val STANDARD = 220   // tab 滑动、卡片展开
}

object FlatFocus {
    val ringWidth = 3.dp       // ⛔ 不降到 2dp（FocusIndicator.kt:78 实测结论）
    val barWidth  = 3.dp       // 列表行左指示条
    // ⛔ 不设 haloWidth / emphasisScale：固定描边、无柔光带、无缩放（v1.12 / E71）
}

object FlatIconSize {
    val small  = 16.dp
    val medium = 20.dp
    val large  = 24.dp
    val smallTv  = 20.dp
    val mediumTv = 25.dp
    val largeTv  = 30.dp
}

// ⛔ 不新增 FocusEmphasis / LocalFocusEmphasis / focusEmphasis（v1.12 / E71/E72）。
```

> **为什么 `FlatShape` 用 `Shape` 而不是 `Dp`**：`RoundedCornerShape` 是 Compose `Shape`，业务代码写 `shape = FlatShape.md`；门禁扫的是创建处的裸 `RoundedCornerShape(14.dp)`，集中到本文件后由白名单放行。
> **`md = 14.dp` 不违反 4dp 栅格**：栅格只约束间距（§4.3），半径是形状档位（E55）。

### 2.3 `NasPalette` / `NasMusicColors` 追加（改 Theme.kt）

`data class NasPalette` 在 `// 边框` 段（`Theme.kt:61-62`）追加两字段：

```kotlin
    // 边框
    val border: Color,
    /** 扁平化描边：对 surface1 ≥1.8 / 对 surface2 ≥1.6（深/浅各自都要过，E40） */
    val hairline: Color,
    val hairlineStrong: Color,
```

`NasPalettes.Dark` / `.Light` 各补两行（**既有 hex 一个不动**）：

```kotlin
// Dark
        border = Color(0xFF2A3A52),
        hairline = Color(0xFF3A4F6B),       // /surface1 1.95:1 · /surface2 1.66:1
        hairlineStrong = Color(0xFF4A5A72), // 既有 BorderStrong 值

// Light
        border = Color(0xFFCBD5E1),
        hairline = Color(0xFFAAB9CC),       // /#FFF 2.00:1 · /#E7ECF3 1.68:1 · /#F3F5F9 1.83:1
        hairlineStrong = Color(0xFF94A3B8), // /#FFF 2.56:1 · /#E7ECF3 2.16:1
```

> ⚠️ 浅色 `hairline` 曾试用 `#B4C2D4`（对 `#FFF` 1.81 但**对 `surface2` 仅 1.52**），未过自定 1.6 门槛 ⇒ v1.10 换 `#AAB9CC`（E40）。别退回去。

`object NasMusicColors` 在 `// 边框` 段（`Theme.kt:219-221`）追加两个 getter：

```kotlin
    /** 描边：卡片边界、分组线（⛔ 装饰，不设 3:1 门槛，只要求 ≥1.8，见 ThemeContrastTest） */
    val Hairline: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.hairline
    /** 强描边：分隔线、选中未聚焦描边 */
    val HairlineStrong: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.hairlineStrong
```

> **1,466 个既有 `NasMusicColors.X` 调用点零改动**——只追加，不改名。

### 2.4 焦点常量（v1.12：不新增 CompositionLocal）

> ⛔ 不再新增 `LocalFocusEmphasis` / `FocusEmphasis` / `focusEmphasis`。焦点固定 3dp 描边，无 halo、无缩放。
> 最终常量见 FINAL-SPEC §6.2；`FlatFocus` 只有 `ringWidth` / `barWidth`。

### 2.5 `Modifier.flatFocusBar()`（加在 FocusIndicator.kt）

列表行左侧 3dp 主色指示条，`drawBehind` 实现，**不占布局宽度**：

```kotlin
// ui/components/FocusIndicator.kt 追加
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

/**
 * 聚焦态列表行左侧指示条（方案 §4.6）。
 * ⛔ 用 drawBehind 不占布局宽度 —— 不能在 Row 里插一个 3dp 的 Box，
 *    那会让所有行内容右移 3dp 且焦点切换时抖动。
 */
fun Modifier.flatFocusBar(
    visible: Boolean,
    color: Color,
    width: Dp = FlatFocus.barWidth,
): Modifier = if (!visible) this else this.drawBehind {
    drawRect(
        color = color,
        topLeft = Offset.Zero,
        size = androidx.compose.ui.geometry.Size(width.toPx(), size.height),
    )
}
```

> 需要 `import com.nasmusic.tv.ui.theme.FlatFocus`。

### 2.6 `FocusableSurface` 内部改造（签名不变）

v1.12 默认值（最终；完整契约见 FINAL-SPEC §6.3）：

```kotlin
focusedScale: Float = 1f
pressedScale: Float = 1f
containerColor: Color = Color.Transparent
focusedContainerColor: Color = Color.Transparent
focusedContentColor: Color = contentColor   // 焦点不变色
```

- 焦点环固定 3dp；不读 `FocusEmphasis`；不传 halo。
- 逐页删除 123 处 `focusedScale`（119 数值 + 4 token 表达式）、126 处 `focusedContainerColor`、121 处 `focusedContentColor` 显式覆盖。
- `pressedScale` 保留参数但固定 1f；按压走内容色/透明度 150ms，不做 `graphicsLayer` 缩放。

### 2.7 删除旧焦点 / 动画偏好 + 备份兼容

v1.12 删除：

- `FocusVisualPreference.highlightEnabled`（12 处）+ `AppPreferences.focusHighlightEnabled` / `setFocusHighlightEnabled`（24 处）+ `GeneralSettingsSection.kt:104` 设置行。
- `animationsEnabled`（`AppSettings.kt:36` + `AppPreferences.kt:1051/1162/2647` + `PlayerPrefs.kt:41`）。
- **不新增** `focusEmphasis`；不建 `uiStyle`。

备份恢复：老备份中的 `focusEmphasis` / `highlightEnabled` / `animationsEnabled` 字段一律忽略；`ThemeBackupCompatTest` / `BackupGsonTest` 补“旧字段被忽略”用例。

### 2.8 icons 版本实证（Phase 0 第 15 步）

```bash
./gradlew :app:dependencies --configuration releaseRuntimeClasspath | grep material-icons
```

`build.gradle.kts:438` 用 `compose-bom:2024.02.00`，`:449` 的 `material-icons-extended` 无版本号（名义 1.6.1）。**把实际解析版本写进 README §4.5**，再对 `AutoMirrored.Filled.PlaylistPlay` / `LibraryMusic` / `Psychology` / `Bolt` 逐个 jar 实证（`AutoFilmed` 的坑不踩第二次）。

### 2.9 视觉基线采集

- 目录：`docs/snapshot/v2.40-flat/`（现有 `docs/snapshot/` 是 v2.3x 旧稿，别覆盖）。
- 覆盖：16 个 `Screen` 枚举页 × 3 形态（TV / 手机横屏 / 手机竖屏）= 48 张。
- 电视：所有者本人拍摄提供；手机：`adb screencap`（手机 91846823 可取证）。
- 命名：`<screen>_<mode>.png`，例 `NowPlaying_tv.png`。

### 2.10 Phase 0 完成判据

- [ ] `FlatTokens.kt` / 审计脚本 / 三个门禁测试已落盘并纳入版本控制。
- [ ] `NasPalette` 两字段 + 对比度断言绿（深/浅各自过）。
- [ ] 旧偏好残留 grep = 0（`focusEmphasis` / `highlightEnabled` / `animationsEnabled`）；备份兼容绿。
- [ ] 48 张基线截图到位。
- [ ] `./gradlew test` 绿（门禁测试此时应红——因为还有待改字面量；把已知违规登记进白名单后转绿，白名单是"待办清单"不是"永久豁免"）。

---

## 3. Phase 1 · 全局 token 替换

> 目标：把 265 圆角 / 497 padding / 114 spacedBy / 113 时长 / 46 符号的**字面量**换成 token 引用。
> 提交：按域拆 6 个提交（圆角 / 间距 / 动效 / 图标 / 排版 / 色彩），每域一个。
> 明细：[SITES.md](./SITES.md) A–H 节。**无区块重排**——间距微调会移动内容，查紧行裁切。

### 3.1 替换顺序（每步一个提交）

| 步 | 改什么 | 替换规则 | 涉及量 | 明细 |
|---|---|---|---|---|
| 1 | 圆角 | `RoundedCornerShape(n.dp)` → `FlatShape.{none/xs/sm/md/lg/pill}` | 265 | SITES A |
| 2 | 间距 | `.padding(n.dp)` / `spacedBy(n.dp)` → `FlatSpace.s1..s8` | 497 + 114 | SITES B/C |
| 3 | 动效 | `animationDurationMs=n` / `tween(n)` → `FlatMotion.{INSTANT/QUICK/STANDARD}` | 113 + 14 | SITES E |
| 4 | 图标 | 符号字面量 → `Icons.*` + `Icon(tint=…)`；文案排版符不动 | 46 | SITES H |
| 5 | 排版 | `FontSize.xxx()` → `FlatType.{Display/Title/Body/Meta/Label}`；数字加 `tnum` | 逐页 | §4.4 |
| 6 | 色彩 | 移 `coverGlow` / `pageBackground` / `progressBar` 渐变；半透明容器改实底 | ~310 alpha | §4.1 |

### 3.2 圆角替换（SITES A）

先看两个域令牌文件——它们已是"改一处只动这里"：

```kotlin
// ui/screens/settings/SettingsTokens.kt:18-20 现值
val cornerSm = RoundedCornerShape(18.dp)
val cornerMd = RoundedCornerShape(12.dp)
val cornerLg = RoundedCornerShape(10.dp)
// → 改为（按语义，不按数值）：
val cornerSm = FlatShape.sm   // 按钮/输入
val cornerMd = FlatShape.md   // 卡片
val cornerLg = FlatShape.lg   // 大容器
```

```kotlin
// ui/screens/library/browse/BrowseTokens.kt:21-23 现值
val cardShape    = RoundedCornerShape(10.dp)
val coverShape   = RoundedCornerShape(12.dp)
val chipShape    = RoundedCornerShape(8.dp)
// → FlatShape.md / FlatShape.md / FlatShape.sm（按语义）
```

散点映射（SITES A 已按值列全）：

| 现值 | 处数 | 归并 |
|---|---|---|
| 8 | 84 | `sm` |
| 12 | 46 | `md`（卡片）/ `sm`（按钮）按语义 |
| 6 | 33 | `xs` |
| 10 | 28 | `md`/`sm` 按语义 |
| 16 | 24 | `lg` |
| 4 | 11 | `xs` |
| 2 / 1 / 3 / 5 | 9+6+5+1 | `xs` |
| 14 / 20 / 18 / 24 / 50 | 4+6+2+2+1 | `lg` 或 `pill`（圆形头像/开关） |
| 0 | 3 | `none` |

⚠️ 门禁口径：`RoundedCornerShape(percent = 50)` 排除；具名角参数 / 变量入参（约 275 处 / 20 桶）要 AST 感知或显式处理（E58）。

### 3.3 间距替换（SITES B/C）

优先消灭 6 / 10 / 14 / 18 四个非栅格值（合计 **102 处**，以脚本为准）：

| 现值 | 处数 | 归入 | 规则 |
|---|---|---|---|
| 6 | 19(padding) + 20(spacedBy) = 39 | `s2`=8 | |
| 10 | 18 + 8 = 26 | `s3`=12 | |
| 14 | 19 | `s3`=12 / `s4`=16 | 行内 12、块间 16 |
| 18 | 18 | `s4`=16 | 逐个目测（间距变小） |
| 20 | 25 | `s4`=16 / `s5`=24 | 按语义 |

栅格内值（4/8/12/16/24/32...）只做命名归并，不搬家。尺寸类（22/27/28/36/40/60/72/80/88）不进栅格，但必须进 Tokens 命名。

⚠️ **页面级边距继续用 `pagePadding()`**，不新造第二套口径（`conventions-adaptive-ui.md` §3.2）。

⚠️ **裁切检查**：6→8 / 10→12 / 14→16 / 20→24 让间距变大，18→16 变小。对 18→16 的 18 处逐个目测紧行（SITES B 的 18 分组）。

### 3.4 图标替换（SITES H）

先分类再清理（方案 §4.5）：
- **(a) 图标位符号**（`♪ ▶ ✓ ✕ ♥ ☰ ⬇ 🔒 ⚠ ✅ ❌ 📭 🧠 ⚡ 🎤 🎬 🔊 ↻ ●` 当图标用）→ 矢量，目标 0。
- **(b) 文案排版符**（`设置 → 音乐来源`、`① ②`、`−8 到 +8`）→ 白名单保留，**不换图标**。

- `NoSymbolGlyphInTextTest` 白名单是**源文件**（可审阅），不是硬编码绕过。
- 每个新增 `Icon` 补 `contentDescription`（中英双语 strings 同步，键集 1731/1731 现须保持）。
- 尺寸只用 `FlatIconSize.small/medium/large`（TV 侧 ×1.25）。

> ⚠️ 现状 `Icons.*` 调用 72 处 / 34 个独立名，import 36 条——已具备基础，只是覆盖率低。

### 3.5 排版角色层

`FlatType` 必须包 `FontSize.*()` 与 `LocalFontAdjustment`（`Theme.kt:389-414`）：

```kotlin
object FlatType {
    val Display: TextStyle
        @Composable get() = AppTextStyle(FontSize.displayLarge(), FontWeight.Bold, NasMusicColors.TextPrimary)
    val Title: TextStyle
        @Composable get() = AppTextStyle(FontSize.subtitle(), FontWeight.SemiBold, NasMusicColors.TextPrimary)
    val Body: TextStyle
        @Composable get() = AppTextStyle(FontSize.body(), FontWeight.Normal, NasMusicColors.TextPrimary)
    val Meta: TextStyle
        @Composable get() = AppTextStyle(FontSize.small(), FontWeight.Normal, NasMusicColors.TextSecondary)
    val Label: TextStyle
        @Composable get() = AppTextStyle(FontSize.caption(), FontWeight.Medium, NasMusicColors.TextSecondary,
                                          letterSpacing = 0.6.sp)  // 拉丁全大写按 locale 代码处理，不写 strings.xml
}

@Composable
private fun AppTextStyle(size: TextUnit, weight: FontWeight, color: Color,
                         letterSpacing: TextUnit = 0.sp) = TextStyle(
    fontSize = size, fontWeight = weight, color = color, letterSpacing = letterSpacing,
)
```

数字一律 `fontFeatureSettings = "tnum"`（时长 / 码率 / 统计不抖）。

### 3.6 色彩（SITES 之外，按 §4.1）

| 去掉 | 改法 |
|---|---|
| `NasMusicBrushes.coverGlow`（播放页封面下） | 移除，纯色阶留白 |
| `NasMusicBrushes.pageBackground` 渐变 | 控制层改 `NasMusicColors.Background`（= surface0） |
| `NasMusicBrushes.progressBar` 渐变 | 分段实色：已播主色 / 缓冲 20% 主色 / 未播 hairline |
| `PlayerControls` 发光描边按钮 | 透明底；主播放键用主色图标 + 焦点 3dp 环 |
| `VinylCover` 自绘阴影 | 1px hairline |
| `Surface.copy(alpha=0.5f)` 容器类 | 实底色阶；遮罩类保留 |

保留：`topFadeMask` / `bottomFadeMask`（功能性遮罩，非装饰）；舞台内 `accentGlow`（`ForceDarkPalette` 子树）。

### 3.7 Phase 1 验收

```bash
python scripts/audit_ui_token_drift.py   # 数字应显著下降
./gradlew test                           # 门禁绿
git diff --stat                          # 每域一个提交
```

截图基线逐页 diff，差异逐条归类（预期内 / 缺陷）。token 层**不做运行时双轨**——回滚靠 `git revert` 单域提交。

---

## 4. Phase 2 · 控件纯扁平 + 焦点

> 目标：**控件**默认透明、无边框；焦点固定 3dp 主色环 + 列表行左 3dp 条；**无缩放、无柔光带**；**容器**（卡片/面板/输入框/弹层）保留 1px `hairline`。提交：`feat(ui-flat): phase2 focus states`。
> 完整规格见 [FINAL-SPEC.md](./FINAL-SPEC.md) §2.7 / §3 / §6.3；本节只列施工清单。

### 4.1 必须清理的显式焦点参数

| 类别 | 数量 | 明细 | 改法 |
|---|---|---|---|
| 显式 `focusedContainerColor=` | **126**（其中 95 处 `Primary.copy(alpha=…)`） | SITES F | 删除，走默认透明 |
| 显式 `focusedContentColor=` | **121** | SITES F | 删除，走默认内容色（焦点不变色） |
| 直接 `focusRing(` | 4 调用（`FocusableSurface.kt:220`、`UnifiedSongRow.kt:325/681/731`）+ 1 声明（`FocusIndicator.kt:458`） | SITES G | 保留调用但 ring 固定 3dp、不传 halo；优先改走 `FocusableSurface` |
| 显式 `focusedScale` | **123**（119 个数值 + 4 个 token 表达式） | SITES D | 删除，默认 1f；无缩放 |
| `androidx.tv.material3` 自带焦点面 | 6 页：Equalizer / Karaoke / MV / ServerConnect / PlayerControls / LibraryBranch | 人工 | 只改控制层，用透明容器 + 3dp 环覆盖 |

> ⛔ 只改 `FocusableSurface` 默认值不够：126+121 处显式传参会盖掉默认值。必须按 SITES D/F 全清。

### 4.2 状态对照表（v1.12 纯扁平）

| 状态 | 控件容器 | 边框/指示 | 文字/图标 | 缩放 |
|---|---|---|---|---|
| 默认 | 透明 | 无 | `textPrimary`（主操作 `primary`） | 1.0 |
| 聚焦 | 透明 | 3dp `primary` 环；行加左 3dp 条 | 不变色 | 1.0 |
| 选中（未聚焦） | 透明 | 2dp 下划线 / 左 3dp 条 / 勾选 | `primary` | 1.0 |
| 选中+聚焦 | 透明 | 选中表达 + 3dp 环 | `primary` | 1.0 |
| 按下 | 透明 | 无 | 内容色/透明度 150ms | 1.0 |
| 禁用 | 透明 | 无 | 内容 40% alpha | 1.0 |

- 容器（Card / Panel / GroupCard / Input / Dialog / Table）才使用 `surface1` + `hairline`；控件不得填底/加框。
- 焦点环用 `boxShadow` / `drawBehind`，不改变布局；不得用 `border` 增加 1px 导致抖动。
- 高对比：`hairline → hairlineStrong`；取消半透明容器。

### 4.3 操作步骤

1. `FocusableSurface` 默认值改为透明、`focusedScale=1f`、`pressedScale=1f`、焦点不变色、3dp 环（FINAL-SPEC §6.3）。
2. `FocusIndicator.kt` 新增 `flatFocusBar()`（§2.5）；`focusRing()` 固定 3dp、不传 halo；删除 halo/scale 分支。
3. **删除** `FocusEmphasis` / `LocalFocusEmphasis` / `focusEmphasis`（若已加）；删除 `FocusVisualPreference.highlightEnabled`（12 处）+ `focusHighlightEnabled`（24 处）+ `GeneralSettingsSection.kt:104` 设置行 + `NasMusicApp.kt:516` collect；**不新增** `uiStyle`。
4. 高对比度打通（I10）：`hairline → hairlineStrong`、焦点环 3dp、取消 alpha 容器。
5. 逐页清理 SITES D/F/G：123 处 `focusedScale` + 126/121 显式色 + 5 处 `focusRing`（4 调用 + 1 声明）+ tv-material 自带焦点面。
6. 更新 `FocusIndicatorContractTest` 的 **39 个 `@Test`**（特别是"焦点环必须画在 background 之后"那条）+ `FocusableSurfaceColorContractTest`；改前跑红、改后跑绿，**不得删测试绕过**。
7. 删除死偏好 `animationsEnabled`（`AppSettings.kt:36` + `AppPreferences.kt:1051/1162/2647` + `PlayerPrefs.kt:41`）；老备份字段忽略。

### 4.4 Phase 2 验收

```bash
./gradlew test --tests "*FocusIndicatorContractTest" --tests "*FocusableSurfaceColorContractTest" --tests "*ThemeContrastTest"
grep -rn "focusedContainerColor\s*=" app/src/main/java/com/nasmusic/tv/ui/ | grep -v "FocusableSurface.kt"   # 应为 0（白名单除外）
grep -rn "focusedScale\s*=" app/src/main/java/com/nasmusic/tv/ui/ | grep -v "FocusableSurface.kt"             # 应为 0（白名单除外）
grep -rn "FocusEmphasis\|focusEmphasis\|highlightEnabled" app/src/main/java app/src/test                    # 应为 0
```

TV 真机方向键遍历 16 页：每个可聚焦元素一眼分辨"聚焦/选中/默认"三态（关灯 + 开灯反光两条件）。焦点环固定 3dp，**不再有默认档选择**（D1 已关闭）；3 米不可见按 R3 处理，不切回缩放/柔光带。

---

## 5. Phase 3 · 区块重排

> 目标：信息架构调整（顶栏 / 首页 / 曲库 / 播放 / 详情），不动后台数据管道。
> 提交：`feat(ui-flat): phase3 block layout`。3.5 人日。按风险从低到高。

### 5.1 顶部导航（§5.2）

- `TvTopNavBar` 6 项 → 4 项（首页 / 曲库 / 我的 / 设置）+ 右侧常驻 3 项（播放胶囊 / ⌕ 搜索 / ☰ 队列）。
- `Screen` 枚举**不删**（`NowPlaying` / `Queue` 仍是独立页面）。
- ⚠️ `navBackHandler` 的 `currentScreen == Screen.NowPlaying -> if (isTV) null else navigateHome` 分支语义保持。
- ⚠️ 手机横屏保留 `OrientationToggleButton`（`AppRoot.kt:725`），TV 不显示。
- Logo `♪ NAS Music` 合并为一个品牌标记，字符串走资源（现状 `Text("NAS Music")` 硬编码 + 欢迎区又写一遍）。

### 5.2 首页（§5.3）

| 区块 | 动作 |
|---|---|
| 欢迎标题 + 服务器名 | 降级为顶栏下一行 `Label`（`已连接 · 我的NAS · Jellyfin`） |
| 4 张统计卡 | 合并为页面底部一行细体文本 |
| 当前播放卡 + 天气卡 | 合并为 Hero「继续播放」：左 120dp 封面 + 歌名/艺术家 + 进度 + [播放/暂停][队列]；右 天气 + 温度 + 「天气电台」 |
| 快捷 3 键 | 删除（目标已有更近入口） |
| 随心听 + 智能电台 | 按 D2 决策（默认两子行）；移到区块末位 |
| 排序 | Hero → 最近播放 → 最新添加 → 我的收藏 → 为你推荐 |
| 未连接空态 | 首屏「连接你的 NAS」大按钮 + 「无需 NAS 也能听」四条来源说明 |

关键点：当前播放卡现状**可点**（`HomeScreen.kt:714` `onClick = onNavigateToPlaying`）、是 TV 首屏第一个焦点，**只是卡上无播放控制**——Hero 要加的是"直控播放/暂停"，焦点跳数 2→1。

### 5.3 曲库（§5.4）8 → 5 tab（只删不增）

```
保留：专辑 · 艺术家 · 歌曲 · 发现 · 电台
删除：搜索（收敛到全局弹层）、风格、年代（六维度留「发现」内）
```

⚠️ **只改呈现层，枚举与统计桶保留**：
- `LibraryTab.SEARCH / GENRES / YEARS` 枚举值可保留（统计桶兼容），但**可见 tab 与 pager 只列 5 项**（专辑 / 艺术家 / 歌曲 / 发现 / 电台）。
- `quickPickCategory()` 用 `tab.name` 分桶、`onRecordQuickPick` 两个写入点**不变**（否则 `QuickPickStats` 历史归零）。
- 六维度筛选**原地不动**（`DiscoverTab` 内），不挑到 tab 行——`BrowseDimension.Option.keywords` 打网络音乐，与 `GenresTab: List<Genre>` 读曲库元数据**不同源**（E1）。
- per-tab 过滤取消（E65），只保留全局搜索弹层（Phase 5）。
- 播放全部常驻工具行最右（主色文字/图标，不填底；该页唯一主色动作）；A–Z 索引 12dp 小点 → 24dp 宽面板、当前字母主色实心方块。
- 工具行**不保留排序/数量 select**（现有系统无用户可切换排序或数量过滤；排序占位已删除，A–Z 仅本地首字母分组）。
- 网格列数沿用 `adaptiveColumns(tv=6, phonePortrait=3, medium=6)`。

### 5.4 播放页（§5.5）

**布局回归现状位**（E16/E19/E20/E21）：T1/T2 在左栏封面下方，T3 在右栏歌词上方且右对齐（`CenterEnd`）。

| 层 | 内容 | 处置 |
|---|---|---|
| T1 传输 | 队列快切（半圆拨盘 `QueueMusic` 图标，队列非空才显示）/ ⏮ / ▶ / ⏭ / 循环 | 用原图标 `Icons.Filled.QueueMusic`；点弹 `ArcDialDialog`；**不改拨盘交互**，只换外壳配色 |
| T2 模式 | 频谱 / K歌 / MTV | 透明 pill + 文字标签（无底无框）；与 T1 用间距分组；**常驻不折叠**；竖屏不显示 |
| 写真 | 封面点击唯一入口 → ↑↓ 切封面/黑胶/写真 | 不新增常驻按钮；发现性靠封面聚焦角标 |
| T3 参数 | 歌词来源 / 高亮模式 / 字体 / 睡眠定时 | 右对齐透明 chip（选中主色文字 + 2dp 下划线）；**不加均衡器/⋯**（E64） |
| 歌词来源 | 4 个 `SourceTag` → 1 个 chip 显示当前真实源名 + 下拉列全部 4 源 | 不可用源置灰禁用（DPAD 跳过），可用性沿用 `lyricsAvailability` |
| 收藏 / 下载 | 封面上方标题行，紧邻，图标化（无文字） | 语义靠 `contentDescription` + 焦点态 |
| 音质徽标 | 封面下方「信息 + 来源」行，只留技术字面（`♪ FLAC 1.4M` / `NAS`） | 去中文注解；可点切换进「⋯ 更多」 |
| 进度条 | 常态无圆球；聚焦时圆球出现 + ←/→ ±15s | 沿用现状 `15000L`；不新增长按加速 |

⚠️ chip 行现状 8 个挤一行需 `horizontalScroll`（注释："380dp 下第 8 个会被裁掉"）。新 6 个（4 源→1、音量转 OSD）不再需滚动，但**缺按形态分列的宽度预算**（TV 歌词列 / 手机横屏 / 竖屏，"来源"是变宽标签英文更长）——验收前必须补，见附录 E-3。

⚠️ 竖屏 `PortraitSecondaryChips` 与 `PortraitMoreMenu` 同一批动作重复两处 ⇒ 统一：TV/横屏模式入口常驻左栏；竖屏 chips 只留音质/重新解析/定时/音量，模式按钮不显示（「⋯ 更多」兜底）。B1 谓词只写 `PhonePortrait`。

- **D3 均衡器来源记忆（本期）**：`NavViewModel` 增 `equalizerOrigin`（settings 入口记为 `Settings`，播放页入口若存在记为 `NowPlaying`）；入口在 `navigateTo(Screen.Equalizer)` 前记录；`AppRoot` 的 `Screen.Equalizer` BACK 优先回 `equalizerOrigin`，缺省 `navSettings()` 并清除记录。
- **竖屏播放（v1.12 原型）**：歌词区 `weight(1f)` 吃满剩余高度（完整 7 行），进度条紧贴底栏上沿（内容底部 padding 0/进度条底部 2dp）；`NowPlaying` 之外仍显示 MiniPlayer。
- **竖屏动作按钮**：带图标按钮只显示图标（`contentDescription` 取原文字），无图标文字按钮保留；TV/横屏不改。

### 5.5 详情页（§5.6）

现状只有 2 个动作（播放全部 / 加入队列），真问题是**批量动作缺失**：

- 播放全部 → `Primary` 文字/图标，**不填底**（唯一主色动作）。
- 加入队列 → 透明底、无框、`TextPrimary`（次动作）。
- 补「下载全部」「添加到歌单」（透明次动作）——属新功能（附录 E-5），可另发版。
- 竖横两套布局合并为 `DetailActionRow(primary, secondary[], overflow)`（§11.2）。
- 单曲行 `☰ / ✓ / ♡` → 矢量图标；长按行 = 上下文菜单（加速路径，行内按钮保留保底，附录 G）。

### 5.6 Phase 3 验收

- 每步过 B1 硬规则：竖屏分支与 TV/横屏分别核对，`else` 分支不得引入 TV 行为变化。
- `navBackHandler` 三层 BACK + 来源记忆在 16 页行为正确。
- 曲库 `quickPickCategory()` 分桶 + 历史数据不归零（跑 QuickPick 相关单测）。

---

## 6. Phase 4 · 我的 / 队列 / 连接

> 1.5 人日。设置搜索**不做**（E67）。
> 提交：`feat(ui-flat): phase4 mine-queue-connect`

### 6.1 开工前必须先出可达性矩阵（E45）

网盘 / 推送到 NAS 入口要并入「设置 → 音乐来源」，但它们是两页的**唯一入口**（`MineScreen.kt:158/160` → `Screen.Netdisk` / `PlaylistManagement`，`AppRoot.kt:320/506` 只有 BACK 与 branch）。落地前先填表：

| Screen | TV | 手机横屏 | 手机竖屏 | 设置侧入口 |
|---|---|---|---|---|
| `Netdisk` | 现：我的页 | 现：我的页 | 现：我的页 | 设置 → 音乐来源 → 百度网盘卡 → 浏览网盘（v1.12 新增） |
| `PlaylistManagement` | 现：我的页 | 现：我的页 | 现：我的页 | 设置 → 音乐来源 → 歌单卡 → 服务端歌单；另 Mine 歌单 tab → 管理歌单 |

**确认三种形态下设置侧入口都可达，才删我的页入口**——否则删入口必断一处。`AppRoot` 的 branch 与 BACK 保持。v1.12 要求给 `SourcesSettingsSection` 增加 `onOpenNetdisk` / `onOpenServerPlaylists`，并在百度网盘卡 / 歌单卡内落地对应行。

### 6.2 步骤

1. **设置侧栏分组**：`SettingsSection` 加 `group: SettingsGroup` 字段（3 组：播放体验 / 内容与来源 / 系统与维护），侧栏 240 → 264dp。⛔ 枚举本身不合并（该文件注释：无持久化顺序、无测试断言顺序，插入安全）。⛔ 不做「搜索设置」。
2. **我的页 3 tab**：收藏 / 歌单 / 下载。「下载」数据源已存在（`DownloadRepository.getCompleted()` / `observeCompleted()`，`DownloadRepository.kt:101/120`），只是未接到我的页（`MineScreen` 现只收 `downloadStates: Map<String, DownloadState>`）——**接线即可，不是新数据源**（E48）。
3. **来源页入口**：音乐来源新增「歌单」卡（服务端歌单 / 推送到 NAS）；百度网盘卡加「浏览网盘」；`SourcesSettingsSection` 增加 `onOpenNetdisk` / `onOpenServerPlaylists`；确认 TV / 横屏 / 竖屏三种形态都能从设置到达 `Netdisk` / `PlaylistManagement` 后，才删 Mine 的旧快捷入口。
4. **队列长按菜单**：长按行 = 上移 / 下移 / 删除（行内按钮保留）。
5. **连接页卡片化**：5 种后端类型改「图标 + 名称 + 一句话说明」卡片（现状纯文字 chip）；竖屏 2 列 46dp 紧凑卡，只保留图标 + 名称、隐藏说明；表单加"测试连接"实时状态点。
6. **元数据清理**：删除界面「关闭」按钮，只保留标题 + 编辑/重复 tab；返回用系统 BACK。

---

## 7. Phase 5 · 搜索弹层 / 浅色 / 性能

> 2.0 人日。提交：`feat(ui-flat): phase5 search-perf`

### 7.1 全局搜索弹层（E47/E65）
> ⛔ **v1.12 更新**：弹层不显示结果；提交后进入曲库 `SONGS` tab，按 `query + sources` 过滤；历史仍用 `AppPreferences`，不新建 Store。


**⚠️ 相对方案文档的重要更正**：方案 E47 写"需抽 `SearchHistoryStore`"——本轮实测发现 `AppPreferences` **已有完整响应式搜索历史 API**：

```kotlin
// AppPreferences.kt（现状，无需新建 Store）
val searchHistory: Flow<List<SearchHistoryItem>>        // :2244，按 lastSearchedAt 降序
suspend fun getSearchHistory(): List<SearchHistoryItem> // :2248
suspend fun recordSearch(query: String)                 // :2262，同名合并 + 30天TTL + 200上限
suspend fun purgeExpiredSearchHistory()                 // :2299
// SearchHistoryItem: data/model/SearchHistoryItem.kt
// 消费者已有：ui/components/branches/LibraryBranch.kt、ui/viewmodel/MainViewModel.kt
```

⇒ **不要新建 `SearchHistoryStore`**，直接复用 `AppPreferences`。全局搜索弹层接顶栏 ⌕，只做输入 / 来源 chip / 最近搜索 / 关闭；**不渲染结果、不带批量动作**；提交后进入曲库 `SONGS` tab，由现有 `SearchViewModel.searchSongsOnServer(query)`（`searchResults`）+ `LibraryScreen` 搜索态过滤展示。

- `LibraryScreen` 的 `TextInputDialog` 历史一并迁走（复用同一 API）。
- per-tab 过滤取消（E65），曲库页不再保留第二个搜索框。
- TV 遥控器按键直输；搜索页保留最近 5 条 + 跨源开关可视化（5 源 + 全部；设置关闭源显示「已关」第三态）。
- 全局搜索 `⌕` 排在 4 个导航项之后，属主动使用区，不占浏览域焦点位。

### 7.2 浅色 / 对比度

- `ThemeContrastTest` 的 hairline 深/浅断言已在 Phase 0 过（E40）；本阶段复跑。
- 两套色板 × 高对比度全量对比度审计（脚本化，输出表格进 `docs/`）。
- 深 / 浅两套色值**各自都要过**；焦点可辨性由主色 8.77:1 承担，不靠色阶差单独成事。

### 7.3 老电视性能实测（§7）

```bash
adb shell dumpsys gfxinfo com.nasmusic.tv framestats
```

- 基准设备：创维 5.1.1（项目真机回归基准机）+ 一台手机。
- 验收：焦点切换与首页滚动 jank 率**不高于现状**；回归项回退并记录。
- 结果写进 `docs/technical-overview.md` §10.N。
- ⚠️ 本表不是全量性能账：氛围画布 `VinylCover` 整页 `blur(40.dp)`、K歌封面模糊**不改**（§5.9），不把氛围层算进收益。
- 未观察到的项记「待观察」，不判通过。

### 7.4 三形态截图复核

按 Phase 0 step 14 采集流程重拍，与基线逐页 diff。

---

## 8. Phase 6 · 收口

> 1.5 人日。提交：`chore(ui-flat): phase6 closeout`

1. §12 真机回归清单逐项走查，未观察项记「待观察」。
2. 确认焦点固定 3dp 描边（无缩放/柔光带；D1 已关闭），不新增设置项。
3. `CHANGELOG.md` 每个版本一行（**只写完成结果**，不写实现细节/类名/机制）；`docs/technical-overview.md` §10.N 写细节；`docs/archive/README.md` 归档索引补一轮。
4. 文档校验：
   ```bash
   python scripts/check_docs_links.py
   python scripts/check_doc_parity.py
   ```
   ✅ `check_docs_links.py` 当前 **0 条死链**（7 条 private-only 属 feat/e51-private 例外）；`check_doc_parity.py` 对当前 refs ✅；本目录仍未提交，入库后必须同步到 `feat/e51-private` 再复跑。

### 8.1 版本与发版口径

- 版本号规则：改了实际代码就升版本号；纯文档动作不升号（方案 §9.1）。
- 建议三 release：`v2.40.0`（风格层 M1+M2）+ `v2.40.1`（区块层 M3+M4）+ `v2.40.2`（收口 M5）。
- 文档双分支逐字节一致：改 `docs/` 后复跑 `check_doc_parity.py` 到 0 差异。

---

## 9. 审计脚本（完整可落盘）

> 创建 `scripts/audit_ui_token_drift.py`。一条命令复现 §0 全表；口径写死在注释里。
> 本手册的实测数字即由该脚本（开发期临时版）在 `2.39.52/237` 上产出。

```python
#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""UI token 漂移审计（方案 §1.3 / Phase 0）。

口径（写死，勿改）：
- 扫描根：app/src/main/java/com/nasmusic/tv/ui/**/*.kt（139 文件）
- 圆角：RoundedCornerShape(<n>.dp) 字面量；具名角参数/变量入参另计，percent=50 排除
- padding：.padding( 内首个 dp 字面量；无字面量单列
- spacedBy：spacedBy(<n>.dp) 首参（v1.10 的 129 是"调用内全部字面量"口径，勿混用）
- focusedScale / animationDurationMs：赋值号右侧字面量
- 焦点色：focusedContainerColor= / focusedContentColor= 赋值处
- 符号：Kotlin 字符串内的图标位符号（排除 → ⇒ 排版符）
输出：控制台全表 + --json 落盘（供门禁与手册复算）
"""
import os, re, json, argparse, collections

ROOT = "app/src/main/java/com/nasmusic/tv/ui"
PATTERNS = {
    "rounded": re.compile(r"RoundedCornerShape\(\s*(\d+)\.dp"),
    "padding": re.compile(r"\.padding\(([^)]*)"),
    "spacedBy": re.compile(r"spacedBy\(\s*(\d+)\.dp"),
    "focusedScale": re.compile(r"focusedScale\s*=\s*([\d.]+)f?"),
    "animationDurationMs": re.compile(r"animationDurationMs\s*=\s*(\d+)"),
    "focusedContainerColor": re.compile(r"focusedContainerColor\s*="),
    "focusedContentColor": re.compile(r"focusedContentColor\s*="),
    "focusRing": re.compile(r"\.focusRing\("),
    "tween": re.compile(r"tween\(\s*(\d+)"),
}
SYMBOLS = list("♪♫▶⏮⏭⏸⏹♥♡☰⚠✓✗✕✅❌⬇⇣🔒📭🧠⚡🎤🎬🖼🔊🔁↻●") + ["📂", "🔍", "🔃", "Aa"]
GRID = {4, 8, 12, 16, 24, 32, 48, 64}

def rel(p):
    return os.path.relpath(p, os.path.dirname(ROOT)).replace("\\", "/")

def collect():
    out = collections.defaultdict(list)
    for dp, _, fns in os.walk(ROOT):
        for fn in fns:
            if not fn.endswith(".kt"):
                continue
            path = os.path.join(dp, fn)
            with open(path, encoding="utf-8") as fh:
                for i, line in enumerate(fh, 1):
                    for key, rx in PATTERNS.items():
                        m = rx.search(line)
                        if not m:
                            continue
                        if key == "padding":
                            d = re.search(r"(\d+(?:\.\d+)?)\.dp", m.group(1))
                            v = d.group(1) if d else None
                        else:
                            v = m.group(1) if m.groups() else None
                        out[key].append((rel(path), i, v, line.strip()[:120]))
                    for m in re.finditer(r'"([^"]*)"', line):  # 符号
                        for s in SYMBOLS:
                            if s in m.group(1):
                                out["symbols"].append((rel(path), i, s, line.strip()[:120]))
    return out

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--json", help="落盘 JSON 路径")
    args = ap.parse_args()
    data = collect()
    for key in PATTERNS:
        sites = data[key]
        dist = collections.Counter(v for _, _, v, _ in sites if v is not None)
        print(f"{key:22s} total={len(sites):5d}  dist={dict(dist)}")
    syms = data["symbols"]
    print(f"{'symbols':22s} total={len(syms):5d}  dist={dict(collections.Counter(v for _, _, v, _ in syms))}")
    if args.json:
        with open(args.json, "w", encoding="utf-8") as fh:
            json.dump({k: [{"f": f, "l": l, "v": v, "code": c} for f, l, v, c in vv]
                       for k, vv in data.items()}, fh, ensure_ascii=False, indent=1)

if __name__ == "__main__":
    main()
```

---

## 10. 门禁测试（完整可落盘）
> v1.12 新增：`PureFlatGateTest` / `NoFocusScaleGateTest` / `SearchFlowGateTest` / `MineTabsGateTest` / `ArtistTabsGateTest` / `PortraitNowPlayingGateTest` / `SettingsCoverageGateTest`。


> 全部放 `app/src/test/java/com/nasmusic/tv/ui/theme/`（源码层扫描，仿 `LibrarySearchConsistencyGateTest` 风格：先对当前源码判正、对注入回归判负）。
> 三个测试在 Phase 0 创建；此时因待改字面量会红——**把已知违规登记进白名单后转绿，白名单是"待办清单"不是"永久豁免"**，Phase 1/2 改一处删一条。

### 10.1 `ThemeContrastTest` 扩 hairline 断言（改现有文件）

在 `pairs` 列表（`ThemeContrastTest.kt:30-67`）的 `// 装饰性描边` 段替换：

```kotlin
        // 扁平化新增描边（方案 §4.1 / E40：深/浅各自都要过）
        PairSpec("Hairline / Surface（描边）", { it.hairline }, { it.surface }, 1.8),
        PairSpec("Hairline / SurfaceVariant（描边）", { it.hairline }, { it.surfaceVariant }, 1.6),
        PairSpec("Hairline / Background（描边）", { it.hairline }, { it.background }, 1.6),
        PairSpec("HairlineStrong / Surface", { it.hairlineStrong }, { it.surface }, 2.0),
        // ⛔ 替换原 Border「装饰，仅登记」口径（:66-67）——hairline 必须设门槛
```

实测值（已用 WCAG 公式逐条验证，深 / 浅）：

| 配对 | 深 | 浅 | 门槛 |
|---|---:|---:|---:|
| `hairline / surface1` | 1.95 | 2.00 | ≥ 1.8 ✓ |
| `hairline / surface2` | 1.66 | 1.68 | ≥ 1.6 ✓ |
| `hairline / background` | 2.23 | 1.83 | ≥ 1.6 ✓ |
| `hairlineStrong / surface1` | 2.33 | 2.56 | ≥ 2.0 ✓ |

> ⚠️ 注意别把 `1.42` 张冠李戴——那是**旧 `Border #2A3A52 / surface1`** 的值（方案 §1.6 的核心痛点），不是新 `hairline`。`hairline / background` 实测 2.23，四组全部过线。
> 焦点层的**可辨性由主色承担**（`Primary / surface1` = 8.77:1 ≥ 3:1），不靠色阶差单独成事。

### 10.2 `FlatTokenLiteralGateTest`（新建）

```kotlin
// app/src/test/java/com/nasmusic/tv/ui/theme/FlatTokenLiteralGateTest.kt
package com.nasmusic.tv.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * token 裸字面量门禁（方案 §10 / E58）。
 * 扫 ui/** 的圆角 / padding / spacedBy / focusedScale / 焦点色显式覆盖。
 * 白名单 = 独立文件（token 定义自身 + 已登记例外），逐条对应 SITES.md 待办。
 */
class FlatTokenLiteralGateTest {

    private val root = "app/src/main/java/com/nasmusic/tv/ui"
    private val whitelistFile = File("app/src/test/resources/flat_token_whitelist.txt")

    private data class Hit(val file: String, val line: Int, val text: String, val key: String)

    private fun scan(): List<Hit> {
        val wl = if (whitelistFile.exists()) whitelistFile.readLines().filter { it.isNotBlank() }.toSet() else emptySet()
        val hits = mutableListOf<Hit>()
        val rxMap = listOf(
            "rounded" to Regex("RoundedCornerShape\\(\\s*\\d+\\.dp"),
            "padding" to Regex("\\.padding\\(\\s*\\d+\\.dp"),
            "spacedBy" to Regex("spacedBy\\(\\s*(?!4|8|12|16|24|32|48|64)\\d+\\.dp"),
            "focusedScale" to Regex("focusedScale\\s*=\\s*[\\d.]+f?"),
            "focusedContainerColor" to Regex("focusedContainerColor\\s*="),
            "focusedContentColor" to Regex("focusedContentColor\\s*="),
        )
        File(root).walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            f.readLines().forEachIndexed { i, line ->
                if (line.contains("RoundedCornerShape(percent = 50)")) return@forEachIndexed
                for ((key, rx) in rxMap) {
                    if (rx.containsMatchIn(line)) {
                        val id = "${f.path}:${i + 1}:$key"
                        if (id !in wl) hits += Hit(f.path, i + 1, line.trim(), key)
                    }
                }
            }
        }
        return hits
    }

    @Test
    fun `ui 目录不得残留 token 裸字面量`() {
        val hits = scan()
        assertTrue(
            "仍有 ${hits.size} 处裸字面量（详见 SITES.md）：\n" +
                hits.take(20).joinToString("\n") { "${it.file}:${it.line} [${it.key}] ${it.text}" },
            hits.isEmpty()
        )
    }

    @Test
    fun `判据必须对注入回归生效`() {
        // 反向自检：造一个带裸字面量的源码行，判据必须命中
        val regressed = "Box(Modifier.padding(14.dp).clip(RoundedCornerShape(6.dp)))"
        assertTrue("判据失效：14dp/6dp 未命中", Regex("\\.padding\\(\\s*\\d+\\.dp").containsMatchIn(regressed))
        assertTrue("判据失效：RoundedCornerShape(6.dp) 未命中",
            Regex("RoundedCornerShape\\(\\s*\\d+\\.dp").containsMatchIn(regressed))
        // 正向：token 引用不得命中
        val fixed = "Box(Modifier.padding(FlatSpace.s3).clip(FlatShape.xs))"
        assertFalse("误报：token 引用被命中", Regex("RoundedCornerShape\\(\\s*\\d+\\.dp").containsMatchIn(fixed))
    }
}
```

> ⚠️ **已知局限**（E58）：纯单行正则漏多行调用与具名角参数（按"任意参"计 275 处 / 20 桶 vs 265/16）。生产版建议换 Kotlin AST 解析（Kotlin compiler embedded）或在测试里显式处理多行拼接；本骨架先在 Phase 0 覆盖单行主力场景，白名单兜住已知例外。

### 10.3 `NoSymbolGlyphInTextTest`（新建）

```kotlin
// app/src/test/java/com/nasmusic/tv/ui/theme/NoSymbolGlyphInTextTest.kt
package com.nasmusic.tv.ui.theme

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 图标位符号门禁（方案 §4.5 / E52）：图标位符号为 0，文案排版符白名单保留。
 * ⛔ 不追求"所有符号清零"——那会让面包屑 →、步骤号 ①② 终身误报。
 */
class NoSymbolGlyphInTextTest {

    private val iconGlyphs = setOf("♪", "▶", "✓", "✗", "✕", "✅", "❌", "♥", "♡", "☰", "⬇", "⇣", "🔒", "📭", "🧠", "⚡", "🎤", "🎬", "🔊", "↻", "●")
    private val whitelist = setOf("→", "⇒", "①", "②", "−", "·")  // 文案排版符（可审阅）

    @Test
    fun `图标位符号必须清零`() {
        val hits = mutableListOf<String>()
        val roots = listOf(
            File("app/src/main/java/com/nasmusic/tv/ui"),
            File("app/src/main/res/values/strings.xml"),
            File("app/src/main/res/values-en/strings.xml"),
        )
        roots.forEach { root ->
            if (!root.exists()) return@forEach
            root.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.name == "strings.xml") }.forEach { f ->
                f.readLines().forEachIndexed { i, line ->
                    for (g in iconGlyphs) {
                        // strings.xml 里排除白名单上下文（面包屑/步骤号）
                        if (line.contains(g) && whitelist.none { line.contains(it) }) {
                            hits.add("${f.path}:${i + 1} 含图标位符号 $g：$line".trim())
                        }
                    }
                }
            }
        }
        assertTrue("仍有 ${hits.size} 处图标位符号（应改矢量图标）：\n" + hits.take(20).joinToString("\n"), hits.isEmpty())
    }
}
```

> 白名单建议落独立文件 `flat_symbol_whitelist.txt`（与 token 白名单同目录），逐条写明"哪条文案为什么保留排版符"，可审阅。

### 10.4 zh/en strings 键对齐门禁（新建）

```kotlin
// app/src/test/java/com/nasmusic/tv/ui/theme/StringsKeyParityTest.kt
package com.nasmusic.tv.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class StringsKeyParityTest {
    private fun keys(path: String): Set<String> {
        val f = File(path)
        if (!f.exists()) return emptySet()
        return Regex("""<string\s+name="([^"]+)" """).findAll(f.readText()).map { it.groupValues[1] }.toSet()
    }

    @Test
    fun `中英 strings 键集必须一致`() {
        val zh = keys("app/src/main/res/values/strings.xml")
        val en = keys("app/src/main/res/values-en/strings.xml")
        assertEquals("zh-only: ${zh - en}", emptySet<String>(), zh - en)
        assertEquals("en-only: ${en - zh}", emptySet<String>(), en - zh)
    }
}
```

> 现状 1731/1731（已实测）。新增文案与 `contentDescription` 必须同步双语。

---

## 11. 新组件接口签名

> 方案里只给了名字，这里给出可直接落地的接口契约。行为细节仍以 README §5 / §6 为准。

### 11.1 全局搜索弹层 `GlobalSearchDialog`
> ⛔ **v1.12 签名**：`GlobalSearchDialog(open, initialQuery, sources, history, onToggleSource, onEnableAllSources, onSubmit, onClearHistory, onDismiss)`；不接收结果 / 播放全部回调。以下 v1.11 签名仅作历史。


```kotlin
@Composable
fun GlobalSearchDialog(
    open: Boolean,
    initialQuery: String,
    sources: Set<MusicSourceType>,
    history: List<SearchHistoryItem>,
    onToggleSource: (MusicSourceType) -> Unit,
    onEnableAllSources: () -> Unit,
    onSubmit: (query: String) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit,
)
```

### 11.2 `DetailActionRow`（详情页统一动作行）

```kotlin
/** 竖横两套布局合并为一个（§5.6）；每页至多一个主色动作，不填实底（§5.0-1 / v1.12）。 */
@Composable
fun DetailActionRow(
    primary: ActionButton,                 // 播放全部：Primary 文字/图标，不填底
    secondary: List<ActionButton> = emptyList(),  // 下载全部 / 加入歌单 / 加入队列：透明、无框、TextPrimary
    overflow: List<ActionButton> = emptyList(),   // 更多
    modifier: Modifier = Modifier,
)

data class ActionButton(
    val label: String,
    val icon: ImageVector? = null,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
)
```

### 11.3 `RemoteHintRow`（v1.11 历史；v1.12 已删除操作提示，不再落地）

```kotlin
/** strings.xml 里 "◀ ▶ 导航 | ◀◀ ▶▶ 切歌" 这类用符号画图标的提示串 → 真图标（§4.5 本地化收益）。 */
@Composable
fun RemoteHintRow(
    hints: List<RemoteHint>,
    modifier: Modifier = Modifier,
)
data class RemoteHint(val icon: ImageVector, val label: String)  // label 走 strings，中英不再同步符号
```

### 11.4 焦点记忆状态（I2，建议单列/后置）

```kotlin
/**
 * 焦点记忆（I2 / E56）：
 * ⛔ FocusRequester 不可保存、随 composable 销毁；⛔ focusGroup（15处）只分组、不定义 D-Pad 顺序。
 * 稳定 key = screen + section + item key/index；返回时 scrollToItem 后再 requestFocus。
 */
data class FocusAnchor(
    val screen: String,
    val section: String,
    val itemKey: String,      // 稳定 key，不用 index（项被删/重排会错位）
    val scrollOffset: Int = 0,
)

class FocusMemoryStore {
    private val anchors = mutableMapOf<String, FocusAnchor>()
    fun save(screen: String, anchor: FocusAnchor)
    fun consume(screen: String): FocusAnchor?   // 取出后清除，避免下次进入用旧锚点
    fun onItemsChanged(screen: String, validKeys: Set<String>)  // 项被删 → 落到最近的存活项
}
// 方向键顺序用 Modifier.focusProperties { next / previous = ... }，不靠 focusGroup 声明顺序。
```

> ⚠️ 这是**新状态基础设施**，v1.10 曾列为可裁剪项，v1.11 裁剪清单作废（E68）⇒ 保留在本期，但 Phase 3 可先做 4 个主 tab，其余页后置。

### 11.5 连接页后端卡片

```kotlin
@Composable
fun BackendTypeCard(
    type: String,              // ServerConfig.TYPE_*（Jellyfin / Navidrome / Subsonic / 道理鱼 / 飞牛）
    icon: ImageVector,
    name: String,              // strings.xml
    description: String,       // 一句话说明，strings.xml
    selected: Boolean,
    connectionState: ConnectionState?,  // 测试连接实时状态点
    onClick: () -> Unit,
)
```

---

## 12. 验收命令速查

### 12.1 每 Phase 必跑

```bash
# 编译 + 全部单测（Windows 本机口径，见 AGENTS.md）
$env:JAVA_HOME = "C:/Program Files/Android/Android Studio/jbr"
./gradlew.bat test --no-daemon

# token 漂移审计（Phase 0 建脚本后）
python scripts/audit_ui_token_drift.py --json logs_temp/token_drift.json

# 文档校验（改 docs/ 后）
python scripts/check_docs_links.py
python scripts/check_doc_parity.py
```

### 12.2 定向门禁（对应 §10）
> v1.12 新增：`--tests "*PureFlatGateTest"`、`"*NoFocusScaleGateTest"`、`"*SearchFlowGateTest"`、`"*MineTabsGateTest"`、`"*ArtistTabsGateTest"`、`"*PortraitNowPlayingGateTest"`、`"*SettingsCoverageGateTest"`。


```bash
./gradlew test --tests "*FlatTokenLiteralGateTest"
./gradlew test --tests "*NoSymbolGlyphInTextTest"
./gradlew test --tests "*ThemeContrastTest"
./gradlew test --tests "*StringsKeyParityTest"
./gradlew test --tests "*FocusIndicatorContractTest"
./gradlew test --tests "*FocusableSurfaceColorContractTest"
```

### 12.3 真机验证清单（M5 收口）

**TV（创维 5.1.1 基准机 + 一台新电视）**

- [ ] 16 个 `Screen` 枚举页方向键全遍历，无焦点丢失 / 跑出屏外 / 看得见按不到（非枚举全屏页与弹层另测）。
- [ ] 三态（默认/聚焦/选中）在**关灯**与**开灯反光**两条件下均可分辨。
- [ ] 首页 / 曲库 / 我的滚动帧率不低于现状（`gfxinfo` 数值对比）。
- [ ] 切歌、切 tab、进出沉浸页、进出 K歌/MTV/可视化舞台无黑屏、无残影。
- [ ] 写真模式（v2.39.52 定稿）不受影响：接缝线、背景结构、无图回落。
- [ ] 3D 地球 / 生态球维持"硬件归因、不再修改"结论，本次改动不使其变差。
- [ ] BACK 三层体系 + 来源记忆在 16 页正确。
- [ ] 长按 OK = 上下文菜单（I3/附录 G）：基准机 + 备用遥控器 ×10 成功率 100%；长按松开不误触发播放；不通过则回退行内按钮。
- [ ] 焦点环固定 3dp 后 3 米仍可见；不可见按 R3 补主色/20% 主色底（仅图标），不切回缩放/柔光带。
- [ ] 进度条聚焦：圆球出现、←/→ ±15s 跟手、失焦圆球消失。
- [ ] 队列快切半圆拨盘（`ArcDialDialog` dPadMode=TV）：旋转/确认/返回正常，外壳扁平化后遮罩对比度不降。
- [ ] 歌词来源下拉：不可用源置灰且 DPAD 跳过，当前源高亮。
- [ ] 全局字号 ±3 档后无裁切、无溢出。
- [ ] 中英双语 × 深浅色 × 高对比度 四组合抽查。

**手机**

- [ ] 竖屏：顶栏 / 底部导航 / MiniPlayer 三处热区达 **45.9 物理 dp ≥ 44**（`56 Compose dp × 0.82`，一律 `portraitTouchTarget(...)`；⛔ 不直接写 44——那是 Android dp）。
- [ ] 横屏：与 TV 共用分支，确认无横屏回归。
- [ ] 触摸按下反馈可见（P2-34）。
- [ ] 进度条拖拽 seek 与 ±15s 步进不冲突。

> **未观察到的项一律记「待观察」，不判定为通过。**

---

## 13. 事实更正（相对方案 v1.11）

以下 4 项是本次实测发现的、方案文档基于旧代码或口径差异的地方。手册按实测写，方案文档 v1.11 的设计决策**不变**。

| # | 方案说法 | 本轮实测 | 影响 |
|---|---|---|---|
| C1 | §5.4 / E47："需抽 `SearchHistoryStore`" | `AppPreferences` 已有完整响应式 API（`searchHistory` Flow / `recordSearch` / `purgeExpiredSearchHistory`），`LibraryBranch` + `MainViewModel` 已在消费 | **不新建 Store**，直接复用；Phase 5 工时可低于方案估值 |
| C2 | §1.3 padding 499 次 / 26 种；spacedBy 129 次 | 首参口径 padding **497**、spacedBy **114**；129 是"调用内全部字面量"另一口径 | 手册统一用首参口径（497/114）；门禁与脚本口径一致，勿混 |
| C3 | §4.6 "focusRing 的 haloWidth 改为可传 0" | 现状签名**已支持** `haloWidth: Dp = FocusHaloWidth`（`FocusIndicator.kt:458-463`），无需改签名 | Phase 2 少一处改动，直接传 `emphasis.haloWidth` |
| C4 | §4.2 `md = 14.dp` "沿用现有主力值 14×4 处" | 实测 14dp **4 处**属实（SITES A），但 12dp 46 处、8dp 84 处才是主力 | 迁移映射按 SITES A 的实测分布，不按方案文字的粗略归类 |

> 口径差异不是勘误——方案 v1.10 已声明"脚本落盘时二选一并写进表头"。本手册选定**首参口径**并写进 `audit_ui_token_drift.py` 注释。

> ⛔ **v1.12 追加**：C3 的 `emphasis.haloWidth` 不再使用（固定 3dp、无 halo）；焦点 / 搜索 / 我的 / 艺术家 / 竖屏 / 设置以 FINAL-SPEC §6 为准。

---

## 附录 · 文档维护

- 本手册的数字由 `scripts/audit_ui_token_drift.py` 产出；代码改完后重跑，`SITES.md` 需同步重新生成（脚本 `--json` → 聚合脚本）。
- 方案文档（README、历史）记录**决策与理由**，本手册记录**步骤与代码**。实施中若发现新的事实更正，加进 §13，不悄悄改数字。
- ⛔ 文档双分支逐字节一致：改完复跑 `check_doc_parity.py`；本目录（新文件）入库后必须同步到 `feat/e51-private`。
