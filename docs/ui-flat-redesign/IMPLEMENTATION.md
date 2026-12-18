# NASMusicTV 扁平化 UI · 开发实施手册

> 配套方案：[README.md](./README.md)（v1.11 设计决策与实施计划）· [index.html](./index.html)（可视化原型）
> 本手册定位：**把方案翻译成可直接开工的工程产物**。方案回答"为什么 / 做成什么样"，本手册回答"第几步、改哪个文件、写什么代码、跑什么命令算过"。
> 基线：`main` / `versionName 2.39.52` / `versionCode 237`；所有数字由 `scripts/audit_ui_token_drift.py`（见 [§9 审计脚本](#9-审计脚本完整可落盘)）在该基线上实测。
> 逐 call-site 明细见 [SITES.md](./SITES.md)（94 文件 / 265 圆角 / 497 padding / 114 spacedBy / 119 focusScale / 126+121 焦点色 / 46 符号）。
>
> ⚠️ **本手册是实施规格，不是已完成代码**。`FlatTokens.kt` / 审计脚本 / 门禁测试在本文给出完整可落盘代码，需要按 Phase 0 步骤创建；创建后本手册的代码块即为唯一真源。

---

## 目录

- [0. 怎么使用这本手册](#0-怎么使用这本手册)
- [1. 开工前决策清单（Go / No-Go）](#1-开工前决策清单go--no-go)
- [2. Phase 0 · 基线与脚手架](#2-phase-0--基线与脚手架)
- [3. Phase 1 · 全局 token 替换](#3-phase-1--全局-token-替换)
- [4. Phase 2 · 焦点与控件态](#4-phase-2--焦点与控件态)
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
| `README.md` | 为什么改、改成什么样、11 轮裁决的来龙去脉 | 决策者 / 评审 |
| `index.html` | 视觉长什么样（可玩原型、逐屏前后对比） | 设计 / 所有者 |
| **本手册** | 先做什么、改哪个文件、写什么代码、怎么验 | **开发者** |
| `SITES.md` | 每一处 token 漂移在哪个文件哪一行 | 开发者（按值批量改时查） |

### 三条执行纪律

1. **一个 Phase 一个提交，一个域一个提交**（Phase 1 内）。提交信息 `Conventional Commits + 中文描述`。先本地提交，推送另行确认。
2. **每完成一个可量化动作，跑一次门禁**（§12 命令表），不要攒到最后。门禁红了先修再继续。
3. **数字以脚本实测为准，不手抄文档**。方案文档里的 265 / 499 / 129 是 v1.10 口径；本手册的 265 / 497 / 114 是本次实测口径（差异来源见 §13）。改完代码后重跑脚本，数字应当下降。

### 开工前置条件（不满足则停）

- [ ] 已读 [README.md](./README.md) §0 / §3 / §4 / §5 / §8，已看 [index.html](./index.html) 逐屏对比。
- [ ] §1 决策清单三项全部有明确结论（焦点默认档的真机原型可在 Phase 0 内做，但责任人要定）。
- [ ] 本机可构建：`JAVA_HOME`、`local.properties` 两开关、`keystore.properties`（含 `cryptoPassphrase`）已就位（见 `AGENTS.md`）。
- [ ] 视觉基线采集责任人已定：电视截图由**所有者本人拍摄**（代理不得自主操作电视），手机 `adb screencap` 取证。

---

## 1. 开工前决策清单（Go / No-Go）

方案 v1.11 已裁决 9 条（E61–E69），但仍有 3 项**明确留给开工时定**。这三项不阻塞 Phase 0/1 的 token 工作，但必须在对应 Phase 开工前有结论。

| # | 待决策 | 方案落点 | 何时必须定 | 决策所需的输入 | 建议 |
|---|---|---|---|---|---|
| D1 | 「焦点强调」默认档 = `OUTLINE` 还是 `OUTLINE_AND_SCALE` | §4.6 / E61 / §9.3 | Phase 2 接入设置项前（Phase 0 做原型） | 基准机（创维 5.1.1）3 米距离实测：`OUTLINE`（无柔光带）能否一眼看到焦点 | 先做原型测；看不见就默认 `OUTLINE_AND_SCALE`，**不得先删后判通过** |
| D2 | 「为你推荐」= 两子行（随心听 + 智能电台）还是合并单行 | §5.3 / 附录 E-1 | Phase 3 首页重排前 | 两源不同源：`randomSongs` vs `smartRadioBatch`，且"换一批"只属后者 | 保守取**两子行**，避免把不同数据源塞进一个组件；合并需额外理由 |
| D3 | 均衡器 BACK 来源记忆（从播放页进入后应回播放页）是否本期做 | §5.5 / 附录 E-2 | Phase 3 播放页收尾前 | `Screen.Equalizer` 已存在、入口在设置→播放；BACK 现回设置 | 属 I8 来源记忆推广的一部分，建议**本期做**（`detailOrigin` 现成机制，成本低） |

> 这三项都不是"设计没想清楚"，是**方案刻意留给实测/产品判断**的口子。决策写进本表（打勾 + 结论），不要留在聊天记录里。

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
| 4 | 新增 `LocalFocusEmphasis`（`compositionLocalOf`，§2.4） | 编译通过 |
| 5 | 新增 `FocusEmphasis` 枚举 + 档位→三元组映射（§2.4） | 单测断言三元组 |
| 6 | 新增 `Modifier.flatFocusBar()`（§2.5） | 编译通过 |
| 7 | `FocusableSurface` 内部默认值改读 token（**签名不变**，§2.6） | 现有 39 个契约测试跑绿 |
| 8 | `ThemeContrastTest` 扩 hairline 深/浅断言（§10.1） | 新断言绿 |
| 9 | 创建 `scripts/audit_ui_token_drift.py`（§9） | 输出与 §0 数字一致 |
| 10 | 创建 `FlatTokenLiteralGateTest`（§10.2） | 当前代码应**红**（有待改字面量）；先登记白名单机制 |
| 11 | 创建 `NoSymbolGlyphInTextTest`（§10.3） | 同上 |
| 12 | 新增偏好 `focusEmphasis` + 备份可空解析（§2.7） | `ThemeBackupCompatTest` 补例绿 |
| 13 | 删除死偏好 `animationsEnabled`（§2.8） | 编译通过、无残留引用 |
| 14 | 采集视觉基线到 `docs/snapshot/v2.40-flat/`（§2.9） | 16 页 × 3 形态齐 |
| 15 | 对账 icons 版本 + `AutoMirrored` 类名（§2.10） | 版本写进 README §4.5 |

### 2.2 `FlatTokens.kt`（完整可落盘）

```kotlin
// app/src/main/java/com/nasmusic/tv/ui/theme/FlatTokens.kt
package com.nasmusic.tv.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 扁平化风格令牌（唯一真源）—— 方案 §4。
 *
 * ⛔ 业务文件不得再写圆角 / 间距 / 时长 / 焦点缩放的裸字面量，
 *    门禁见 FlatTokenLiteralGateTest。
 * ⛔ 本文件不新增任何颜色值：颜色一律来自 NasPalette（含本次追加的
 *    hairline / hairlineStrong 两档；⛔ 不新增 surface3，E62）。深色既有 hex 冻结不动。
 */
object FlatShape {
    val none = RoundedCornerShape(0.dp)              // 通栏条、分隔
    val xs   = RoundedCornerShape(4.dp)              // 徽标、标签、来源角标
    val sm   = RoundedCornerShape(8.dp)              // 按钮、输入、封面、图标底板
    val md   = RoundedCornerShape(14.dp)             // 卡片、弹层（半径档，不属 4dp 栅格）
    val lg   = RoundedCornerShape(20.dp)             // 大容器（设置侧栏、对话框）
    val pill = RoundedCornerShape(percent = 50)      // 开关、chip、圆形头像
}

object FlatSpace {
    val s1 = 4.dp;  val s2 = 8.dp;  val s3 = 12.dp; val s4 = 16.dp
    val s5 = 24.dp; val s6 = 32.dp; val s7 = 48.dp; val s8 = 64.dp
}

object FlatMotion {
    const val INSTANT  = 90    // 按压反馈、开关滑块
    const val QUICK    = 150   // 焦点态切换、hover
    const val STANDARD = 220   // tab 滑动、卡片展开
}

object FlatFocus {
    val ringWidth = 3.dp       // ⛔ 不降到 2dp（FocusIndicator.kt:78 实测结论）
    val barWidth  = 3.dp       // 列表行左指示条
    val emphasisScale = 1.08f  // OUTLINE_AND_SCALE 档
    val pressScale = 0.98f     // 触屏按下；TV 沿用现状 0.96f 直到 §9.3 确认
}

object FlatIconSize {
    val small  = 16.dp
    val medium = 20.dp
    val large  = 24.dp
    // TV 侧 ×1.25 → 20 / 25 / 30（进 token，不留字面量）
    val smallTv  = 20.dp
    val mediumTv = 25.dp
    val largeTv  = 30.dp
}

/**
 * 焦点强调两档（v1.11 / E61）—— 档位 → 三元组，写死在这里，别散落。
 * ⛔ 不设"关"档：焦点默认必须可见（E13 远距可视结论）。
 */
enum class FocusEmphasis {
    OUTLINE,             // (ring=3dp, halo=0,    scale=1.0)
    OUTLINE_AND_SCALE;   // (ring=3dp, halo=7dp,  scale=1.08)

    val ringWidth: Dp get() = FlatFocus.ringWidth
    val haloWidth: Dp get() = when (this) {
        OUTLINE -> 0.dp
        OUTLINE_AND_SCALE -> 7.dp
    }
    val haloAlpha: Float get() = when (this) {
        OUTLINE -> 0f
        OUTLINE_AND_SCALE -> 0.26f
    }
    val scale: Float get() = when (this) {
        OUTLINE -> 1.0f
        OUTLINE_AND_SCALE -> FlatFocus.emphasisScale
    }
}

/** ⛔ 用 compositionLocalOf 而非 staticCompositionLocalOf：开关切换只重组读取者，不整屏闪（理由同 LocalHighContrast 的 L18 注释）。 */
val LocalFocusEmphasis = compositionLocalOf { FocusEmphasis.OUTLINE }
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

### 2.4 `LocalFocusEmphasis` 接入主题

`NASMusicTVTheme`（`Theme.kt:522`）的 `CompositionLocalProvider` 增加一项。偏好值从调用方传入：

```kotlin
@Composable
fun NASMusicTVTheme(
    darkTheme: Boolean = true,
    focusEmphasis: FocusEmphasis = FocusEmphasis.OUTLINE,   // 新增；由 MainActivity 从偏好读
    content: @Composable () -> Unit
) {
    // ...既有 palette / colorScheme / lyricsTheme / isHighContrast 计算不变...
    CompositionLocalProvider(
        LocalNasPalette provides palette,
        LocalLyricsTheme provides lyricsTheme,
        LocalHighContrast provides isHighContrast,
        LocalFocusEmphasis provides focusEmphasis,          // 新增
    ) { /* MaterialTheme 不变 */ }
}
```

`MainActivity` 从 DataStore 读 `focusEmphasis` 传入（见 §2.7）。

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

现状（`FocusableSurface.kt:110-131`）默认值：

```kotlin
    focusedScale: Float = 1.08f,
    containerColor: Color = NasMusicColors.Surface,
    focusedContainerColor: Color = NasMusicColors.Primary.copy(alpha = 0.2f),
    focusedContentColor: Color = ButtonColors.FocusedContent,
```

改为（**只改默认值来源 + 缩放驱动**）：

```kotlin
@Composable
fun FocusableSurface(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    shape: Shape = FlatShape.sm,                                       // 圆角 token
    focusedScale: Float? = null,                                       // null = 读 FocusEmphasis
    animationDurationMs: Int = FlatMotion.QUICK,                       // 动效 token
    containerColor: Color = NasMusicColors.Surface,                    // = surface1
    focusedContainerColor: Color? = null,                              // null = surface2 实底
    contentColor: Color = ButtonColors.DefaultContent,
    focusedContentColor: Color? = null,                                // null = 不变色（TextPrimary）
    pressedScale: Float = 0.96f,                                       // 现状值，TV 保持
    // ...其余参数签名不变...
) {
    val emphasis = LocalFocusEmphasis.current
    val effectiveScale = focusedScale ?: emphasis.scale
    val effectiveFocusContainer = focusedContainerColor ?: NasMusicColors.SurfaceVariant  // surface2
    val effectiveFocusContent = focusedContentColor ?: NasMusicColors.TextPrimary
    // activeFocus 判据不变（shouldShowFocusVisuals），动画驱动不变，focusRing 调用改为：
    //   .focusRing(shape, color, visible, ringWidth = emphasis.ringWidth, haloWidth = emphasis.haloWidth)
    // ⚠️ focusRing 的 haloAlpha 目前硬编码 0.26f（FocusIndicator.kt:471）；OUTLINE 档 haloWidth=0
    //    时 .border(0.dp, ...) 不画，无需额外分支。OUTLINE_AND_SCALE 档沿用 0.26f。
}
```

> ⛔ **签名里 `focusedScale` 改 `Float?` 是唯一允许的签名变化**——它让"显式传参"（119 处）与"读 token"区分开。145 个调用点里显式传值的在 Phase 2 逐个删掉（改为不传 → null → 读档位）。
> ⚠️ 若不想动签名（保守派），可保留 `Float = 1.08f` 但**改默认值来源**：`focusedScale: Float = LocalFocusEmphasis.current.scale`（Composable 默认参数可调用 composable）——但显式传参的 119 处仍要在 Phase 2 删。两种做法二选一，写进提交说明。

### 2.7 `focusEmphasis` 偏好 + 备份兼容

`AppSettings.kt` 增加偏好键（仿 `themeMode` 的 enum + resolve 模式）：

```kotlin
// data/prefs/AppSettings.kt
enum class FocusEmphasisPref(val token: FocusEmphasis) {
    OUTLINE(FocusEmphasis.OUTLINE),
    OUTLINE_AND_SCALE(FocusEmphasis.OUTLINE_AND_SCALE);
    companion object {
        fun fromName(name: String?): FocusEmphasisPref =
            entries.firstOrNull { it.name == name } ?: OUTLINE
    }
}
```

`AppPreferences.kt`：
- 新增 `private val keyFocusEmphasis = stringPreferencesKey("focus_emphasis")`（约 `:727` 附近，`keySearchHistory` 旁）。
- 读：`Settings` data class 加 `focusEmphasis: String? = null`；读取处（`:1044-1051`）加 `focusEmphasis = prefs[keyFocusEmphasis]`。
- 写：新增 `suspend fun setFocusEmphasis(v: FocusEmphasisPref)`。
- 备份恢复（`:2641-2647`）：`val focus = FocusEmphasisPref.fromName(settings.focusEmphasis)` → `prefs[keyFocusEmphasis] = focus.name`。**必须可空解析**（老备份无该字段），仿 `resolveThemeMode` 的处理。

> ⛔ `highlightEnabled` 旧键按 E61 **删除**（24 处引用 + `GeneralSettingsSection.kt:104` 设置行 + `FocusIndicator.kt:119-126,359`），备份恢复时忽略旧字段，不留"关"态。
> ⛔ `animationsEnabled`（`AppSettings.kt:36` + `AppPreferences.kt:1051/1162/2647` + `PlayerPrefs.kt:41`）按 E66 **删除**，不引入动画开关。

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
- [ ] 偏好 `focusEmphasis` 读写 + 备份兼容绿；`animationsEnabled` / `highlightEnabled` 残留 grep = 0。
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
| `PlayerControls` 发光描边按钮 | 实底主色圆 |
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

## 4. Phase 2 · 焦点与控件态

> 目标：全应用焦点态只有一种表达（`surface2` 实底 + 主色 3dp 内描边 + 列表行 3dp 左指示条），文字不变色。
> 提交：`feat(ui-flat): phase2 focus states`。**v1.10 复核人日 3.0**（E44：247 处显式焦点色参数 + tv-material 自带焦点面 + 39 契约测试）。

### 4.1 焦点面清单（必须全清，否则只改默认值不生效）

| 类别 | 数量 | 明细 | 改法 |
|---|---|---|---|
| 显式 `focusedContainerColor=` | **126**（其中 95 处 `Primary.copy(alpha=…)`） | SITES F | 删除，走默认 `surface2` |
| 显式 `focusedContentColor=` | **121** | SITES F | 删除，走默认 `TextPrimary`（不变色） |
| 直接 `focusRing(` | 5（`UnifiedSongRow.kt:325/681/731` 等） | SITES G | 走 `FocusableSurface` 内部，或改读 `FocusEmphasis` |
| 显式 `focusedScale` | 119 | SITES D | 删除，走 `FocusEmphasis` |
| `androidx.tv.material3` 自带焦点面 | 6 页：Equalizer / Karaoke / MV / ServerConnect / PlayerControls / LibraryBranch | 人工 | 只改控制层，用 `FlatFocus` 参数覆盖 |

> ⛔ **只改 `FocusableSurface` 默认值不够**——126+121 处显式传参会盖掉默认值，大多数页面仍停在旧焦点样式，与 §5.0-3"焦点态只有一种"冲突。

### 4.2 状态对照表（实现照此写）

| 状态 | 容器 | 描边 | 文字 | 缩放 |
|---|---|---|---|---|
| 默认 | `surface1` 实底 | `hairline` 1px | `TextPrimary` | 1.0 |
| 聚焦 | `surface2` 实底 | 主色 3dp 内描边 + 左 3dp 指示条 | `TextPrimary`（不变色） | 档位决定 |
| 选中（未聚焦） | `surface1` | `hairlineStrong` | 主色 | 1.0 |
| 选中+聚焦 | 叠加 | 主色 3dp | 主色 | 档位决定 |
| 按下 | `surface2` | — | — | 触屏 0.98 / TV 0.96（现状） |
| 禁用 | `surface1` | — | `TextSecondary`，图标 40% alpha | 1.0（不放大） |

### 4.3 操作步骤

1. `FocusableSurface` 内部按 §2.6 改完；`focusRing()` 传 `emphasis.ringWidth` / `emphasis.haloWidth`。
2. `FocusIndicator.kt` 新增 `flatFocusBar()`（§2.5）；`focusRing()` 的 `haloWidth` 已可传 0（现状签名已支持，见 `:458-463`）。
3. 设置项「焦点强调」两档接入（通用分区，默认 D1 决策）；删 `highlightEnabled`（24 处引用 + 设置行）。
4. 高对比度打通（I10）：高对比下 `hairline` → `hairlineStrong`、描边 2→3dp、取消 alpha 容器。
5. 逐页清理 SITES D/F/G：145 个 `FocusableSurface` 调用点的显式 `focusedScale` + 126/121 显式色 + 5 处 `focusRing` + tv-material 自带焦点面。
6. 更新 `FocusIndicatorContractTest` 的 **39 个 `@Test`**（特别是"焦点环必须画在 background 之后"那条）+ `FocusableSurfaceColorContractTest`；改前跑红、改后跑绿，**不得删测试绕过**。

### 4.4 Phase 2 验收

```bash
./gradlew test --tests "*FocusIndicatorContractTest" --tests "*FocusableSurfaceColorContractTest" --tests "*ThemeContrastTest"
grep -rn "focusedContainerColor\s*=" app/src/main/java/com/nasmusic/tv/ui/ | grep -v "FocusableSurface.kt"   # 应为 0（白名单除外）
```

TV 真机方向键遍历 16 页：每个可聚焦元素一眼分辨"聚焦/选中/默认"三态（关灯 + 开灯反光两条件）。默认档 `OUTLINE` 3 米可见性按 D1 决策收口。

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
- `LibraryTab.SEARCH / GENRES / YEARS` 枚举值**不删**。
- `quickPickCategory()` 用 `tab.name` 分桶、`onRecordQuickPick` 两个写入点**不变**（否则 `QuickPickStats` 历史归零）。
- 六维度筛选**原地不动**（`DiscoverTab` 内），不挑到 tab 行——`BrowseDimension.Option.keywords` 打网络音乐，与 `GenresTab: List<Genre>` 读曲库元数据**不同源**（E1）。
- per-tab 过滤取消（E65），只保留全局搜索弹层（Phase 5）。
- 播放全部常驻工具行最右（该页唯一实底）；A–Z 索引 12dp 小点 → 24dp 宽面板、当前字母主色实心方块。
- 网格列数沿用 `adaptiveColumns(tv=6, phonePortrait=3, medium=6)`。

### 5.4 播放页（§5.5）

**布局回归现状位**（E16/E19/E20/E21）：T1/T2 在左栏封面下方，T3 在右栏歌词上方且右对齐（`CenterEnd`）。

| 层 | 内容 | 处置 |
|---|---|---|
| T1 传输 | 队列快切（半圆拨盘 `QueueMusic` 图标，队列非空才显示）/ ⏮ / ▶ / ⏭ / 循环 | 用原图标 `Icons.Filled.QueueMusic`；点弹 `ArcDialDialog`；**不改拨盘交互**，只换外壳配色 |
| T2 模式 | 频谱 / K歌 / MTV | 描边胶囊 + 文字标签与 T1 用 16dp + hairline 分组；**常驻不折叠**；竖屏不显示 |
| 写真 | 封面点击唯一入口 → ↑↓ 切封面/黑胶/写真 | 不新增常驻按钮；发现性靠封面聚焦角标 |
| T3 参数 | 歌词来源 / 高亮模式 / 字体 / 睡眠定时 | 右对齐描边 chip；**不加均衡器/⋯**（E64） |
| 歌词来源 | 4 个 `SourceTag` → 1 个 chip 显示当前真实源名 + 下拉列全部 4 源 | 不可用源置灰禁用（DPAD 跳过），可用性沿用 `lyricsAvailability` |
| 收藏 / 下载 | 封面上方标题行，紧邻，图标化（无文字） | 语义靠 `contentDescription` + 焦点态 |
| 音质徽标 | 封面下方「信息 + 来源」行，只留技术字面（`♪ FLAC 1.4M` / `NAS`） | 去中文注解；可点切换进「⋯ 更多」 |
| 进度条 | 常态无圆球；聚焦时圆球出现 + ←/→ ±15s | 沿用现状 `15000L`；不新增长按加速 |

⚠️ chip 行现状 8 个挤一行需 `horizontalScroll`（注释："380dp 下第 8 个会被裁掉"）。新 6 个（4 源→1、音量转 OSD）不再需滚动，但**缺按形态分列的宽度预算**（TV 歌词列 / 手机横屏 / 竖屏，"来源"是变宽标签英文更长）——验收前必须补，见附录 E-3。

⚠️ 竖屏 `PortraitSecondaryChips` 与 `PortraitMoreMenu` 同一批动作重复两处 ⇒ 统一：TV/横屏模式入口常驻左栏；竖屏 chips 只留音质/重新解析/定时/音量，模式按钮不显示（「⋯ 更多」兜底）。B1 谓词只写 `PhonePortrait`。

### 5.5 详情页（§5.6）

现状只有 2 个动作（播放全部 / 加入队列），真问题是**批量动作缺失**：

- 播放全部 `Primary.copy(0.85f)` → `Primary` 实底 + `OnPrimary`（唯一实底）。
- 加入队列 `Surface.copy(0.7f)` → `surface1` + `hairline`。
- 补「下载全部」「添加到歌单」（描边次动作）——属新功能（附录 E-5），可另发版。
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
| `Netdisk` | 现：我的页 | 现：我的页 | 现：我的页 | 待填 |
| `PlaylistManagement` | 现：我的页 | 现：我的页 | 现：我的页 | 待填 |

**确认三种形态下设置侧入口都可达，才删我的页入口**——否则删入口必断一处。`AppRoot` 的 branch 与 BACK 保持。

### 6.2 步骤

1. **设置侧栏分组**：`SettingsSection` 加 `group: SettingsGroup` 字段（3 组：播放体验 / 内容与来源 / 系统与维护），侧栏 240 → 264dp。⛔ 枚举本身不合并（该文件注释：无持久化顺序、无测试断言顺序，插入安全）。⛔ 不做「搜索设置」。
2. **我的页 3 tab**：收藏 / 歌单 / 下载。「下载」数据源已存在（`DownloadRepository.getCompleted()` / `observeCompleted()`，`DownloadRepository.kt:101/120`），只是未接到我的页（`MineScreen` 现只收 `downloadStates: Map<String, DownloadState>`）——**接线即可，不是新数据源**（E48）。
3. **队列长按菜单**：长按行 = 上移 / 下移 / 删除（行内按钮保留）。
4. **连接页卡片化**：5 种后端类型改「图标 + 名称 + 一句话说明」卡片（现状纯文字 chip），表单加"测试连接"实时状态点。

---

## 7. Phase 5 · 搜索弹层 / 浅色 / 性能

> 2.0 人日。提交：`feat(ui-flat): phase5 search-perf`

### 7.1 全局搜索弹层（E47/E65）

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

⇒ **不要新建 `SearchHistoryStore`**，直接复用 `AppPreferences`。全局搜索弹层接顶栏 ⌕，复用 `SearchTab` 主体（跨源 chip / 结果批量动作），历史读写走上述 API。

- `LibraryScreen` 的 `TextInputDialog` 历史一并迁走（复用同一 API）。
- per-tab 过滤取消（E65），曲库页不再保留第二个搜索框。
- TV 遥控器按键直输；搜索页保留最近 10 条 + 跨源开关可视化。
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
2. 按 D1 决策定「焦点强调」默认档（`OUTLINE` / `OUTLINE_AND_SCALE`）。
3. `CHANGELOG.md` 每个版本一行（**只写完成结果**，不写实现细节/类名/机制）；`docs/technical-overview.md` §10.N 写细节；`docs/archive/README.md` 归档索引补一轮。
4. 文档校验：
   ```bash
   python scripts/check_docs_links.py
   python scripts/check_doc_parity.py
   ```
   ⚠️ `check_docs_links.py` 现状有 **30 条存量死链**（v1.10 实测，多为归档搬迁未改引用）——Phase 0 就要决定"修存量"还是"落基线快照"，否则本项验收无法成立。`check_doc_parity.py` 当前 ✅，但本目录入库后必须同步到 `feat/e51-private`。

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

```kotlin
/**
 * 全局搜索弹层（顶栏 ⌕ 入口）。复用 SearchTab 主体，历史走 AppPreferences（见 §7.1）。
 * ⛔ 不新建 SearchHistoryStore —— AppPreferences 已有完整 API。
 */
@Composable
fun GlobalSearchDialog(
    onDismiss: () -> Unit,
    enabledSources: Set<SearchSource>,                 // 跨源 chip（对应 SearchTab 的 enabledSearchSources）
    searchHistory: List<SearchHistoryItem>,            // AppPreferences.searchHistory 收集
    onRecordSearch: (String) -> Unit,                   // = appPreferences::recordSearch
    onClearHistory: () -> Unit,
    onPlayAll: (List<Song>) -> Unit,                    // 对应 onSearchTabPlayAll
    onAddAllToQueue: (List<Song>) -> Unit,              // 对应 onSearchTabAddAllToQueue
    viewModel: MainViewModel = hiltViewModel(),         // 跨源搜索沿用现有 VM
)
```

### 11.2 `DetailActionRow`（详情页统一动作行）

```kotlin
/** 竖横两套布局合并为一个（§5.6）；每页至多一个实底主按钮（§5.0-1）。 */
@Composable
fun DetailActionRow(
    primary: ActionButton,                 // 播放全部：Primary 实底 + OnPrimary
    secondary: List<ActionButton> = emptyList(),  // 下载全部 / 加入歌单 / 加入队列：surface1 + hairline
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

### 11.3 `RemoteHintRow`（遥控器提示行，替符号画图标）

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
    type: ServerType,          // Jellyfin / Navidrome / Emby / ... 5 种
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
- [ ] 焦点环去掉柔光带后 3 米仍可见（D1）；不可见则默认切 `OUTLINE_AND_SCALE`。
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

---

## 附录 · 文档维护

- 本手册的数字由 `scripts/audit_ui_token_drift.py` 产出；代码改完后重跑，`SITES.md` 需同步重新生成（脚本 `--json` → 聚合脚本）。
- 方案文档（README / index.html）记录**决策与理由**，本手册记录**步骤与代码**。实施中若发现新的事实更正，加进 §13，不悄悄改数字。
- ⛔ 文档双分支逐字节一致：改完复跑 `check_doc_parity.py`；本目录（新文件）入库后必须同步到 `feat/e51-private`。
