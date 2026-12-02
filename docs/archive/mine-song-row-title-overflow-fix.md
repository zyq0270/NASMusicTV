# 「我的页面」歌曲条目歌名截断修复方案（按钮移至歌名下一行）

> 状态：**已实施**（2026-12-01，落地记录见 `technical-overview.md` §10.436；已归档至 `docs/archive/`）
> 文档版本：v1.0 ｜ 2026-12-01 ｜ 对应 App 版本基线：v2.39.36
> 范围：`MineScreen` 左栏「收藏」与右栏「歌单」内歌曲条目的布局修复

---

## 1. 问题

「我的页面」（`Screen.Mine`）双栏布局下：

- **左栏「收藏」**（`FavoritesPane`）与**右栏「歌单」**（`PlaylistsPane`，展开某歌单后的歌曲列表）中，歌曲条目的**歌名显示不全**（被省略号截断）。
- 根因是**宽度不够**：歌名与右侧的时长文本、最多 4 个操作按钮（下载 / 收藏 / 队列 / 加歌单 / 删除）**挤在同一行**，歌名只分到剩余宽度，长歌名必然截断。

所有者要求：**参照手机版竖屏版的设计，把歌曲条目右侧的按钮放到与歌名不同行、放在歌名的下一行**，让歌名基本能显示全。

## 2. 现状定位（已核实源码）

### 2.1 调用链

```
MineScreen.kt:87   MineScreen
  └─ MineScreen.kt:348-388  TV 双栏：Row { FavoritesPane(weight 1f) + Spacer 24dp + PlaylistsPane(weight 1f) }
       ├─ FavoritesPane      (MineScreen.kt:494)   歌曲行 :538-552
       └─ PlaylistsPane      (MineScreen.kt:563)   展开歌单歌曲行 :682-698
            └─ 两处均调用 UnifiedSongRow(mode = MODE_ROW)
                 └─ UnifiedSongRow.kt:156 → SongRowModeRow (UnifiedSongRow.kt:190)
```

两栏的歌曲条目**共用同一个组件** `UnifiedSongRow`，实际渲染走 `SongRowModeRow`。

### 2.2 截断根因（`SongRowModeRow` 非竖屏分支，UnifiedSongRow.kt:331-501）

```
Row(height = 120.dp) {                                  // 整行
  Row(modifier = Modifier.weight(1f)) {                // 左侧内容列
    CoverImage(92dp) + Spacer(14) + Text(序号, 36dp) + Spacer(12)
    Column(weight 1f) {
      Row { Text(歌名, maxLines = 1, Ellipsis, weight(1f, fill=false))   // ← :424-431
            + 来源徽标 / 版权存疑 / QualityBadge }      // 非 weight 子项也占宽
      Text(艺术家, maxLines = 1, Ellipsis)
    }
    Spacer(12) + Text(时长)                             // ← :487-494 时长在行内
  }
  actionButtons()                                       // ← :498-500 最多 4 个按钮，与歌名同行
}
```

**直接原因**：歌名虽带 `weight(1f, fill=false)`，但它只能拿到「左侧内容列」内的剩余宽度；而整行里右侧还挤着**时长 Text + 4 个 `RowActionButton`**（每个约 40dp 宽 + 10dp 间距），左侧内容列自身又要被封面 92dp、序号 36dp、角标（来源徽标 / 版权存疑 / 码率徽标，非 weight 子项）吃掉一块 ⇒ 长歌名被 `Ellipsis` 截断。**不是固定宽度写死的问题，是「同一行内多元素争宽度」的问题。**

### 2.3 参照实现（项目里已存在，直接照搬口径）

**① `UnifiedSongRow.kt:503-519` 竖屏第二行分支**（最直接的参照）：

```kotlin
// 外层 Column（:330）承载两行：
// 第一行（:331-501）：封面 64dp + 序号 + 歌名/艺术家，heightIn(min = 88.dp)
// 第二行（:503-519）：时长 + Spacer(weight 1f) + actionButtons()，独立成行
if (isPortraitPhone) {
    Row(modifier = Modifier.fillMaxWidth()
        .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(时长)
        Spacer(modifier = Modifier.weight(1f))
        actionButtons()
    }
}
```

竖屏下按钮不再挤占歌名宽度；第一行高度用 `heightIn(min = PORTRAIT_SONG_ROW_LINE1_HEIGHT)`（88dp，`:95`）而非固定值，避免字号调节放大后裁字。

**② `PlaylistCard` 竖屏同款手法**（`MineScreen.kt:848-865`）：歌单卡片在竖屏把操作按钮独立成第二行（`horizontalScroll` 防裁），与 `UnifiedSongRow` 同一口径。

**③ 设计依据**：`docs/archive/phone-portrait-ui-plan.md` §竖④ 决策表（`:1600`）：「歌曲条目在竖屏模式要将几个内嵌按钮和时长单独加一行」；`:605`：「竖屏收敛按钮，避免 4 个图标挤占标题宽度」。

## 3. 修复方案

### 3.1 核心改动：`SongRowModeRow` 新增 `actionRowBelowTitle` 开关（仅 TV「我的页面」两栏启用）

> ⚠️ **实施口径已按所有者裁决收窄**（2026-12-02）：初稿写的是「非竖屏分支全局改两行」，首轮实施（`d1fe081`）即按此全局落地，后被所有者否决（曲库等共用屏幕不得变两行）⇒ 回退（`059430b`）后改为**开关参数**。下为最终落地口径。

给 `UnifiedSongRow` / `SongRowModeRow` 新增 `actionRowBelowTitle: Boolean = false`（默认关）：

```kotlin
// UnifiedSongRow.kt 第一行 Row 内：
if (!isPortraitPhone && !actionRowBelowTitle) { ... }   // 行内时长 / 行内按钮（收窄）
// 第二行（与竖屏分支合并条件）：
if (isPortraitPhone || actionRowBelowTitle) {
    Row(modifier = Modifier.fillMaxWidth()
        .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(时长, TextSecondary, FontSize.button())
        Spacer(modifier = Modifier.weight(1f))
        actionButtons()
    }
}
```

- 调用方传 `true` 且非竖屏时：第一行只留「封面 92dp + 序号 36dp + 歌名/艺术家 + 角标」，第二行「时长 + 按钮」独立成行；
- 默认 `false` 时两处条件与原代码**逐字节等价** ⇒ 曲库等屏幕零影响；
- 仅 `MineScreen.kt` 两处 TV 调用传 `true`：FavoritesPane（收藏栏 `:550`）、PlaylistsPane（展开歌单歌曲 `:697`）；手机竖屏分支（`:209` / `:326`）不动（竖屏本就渲染第二行）；
- 保留分档：第一行高度（竖屏 `heightIn(min = 88.dp)` vs 非竖屏固定 `120.dp`）、封面尺寸（64 vs 92dp）、`actionButtons` 局部 composable（`:235-298`）原样复用。

### 3.2 备选方案（不推荐，供对照）

| 方案 | 做法 | 不推荐的原因 |
|---|---|---|
| B1 只收窄按钮 | 保留同行，按钮图标化 / 间距收紧 | 治标：4 个按钮 + 时长仍占约 220dp，TV 双栏每栏约 480dp 可用宽，歌名仍只剩一半；且所有者已明确指定「换行」方案 |
| B2 歌名 maxLines = 2 | 允许歌名折两行 | 与「按钮换行」叠加会让行高失控；同行宽度竞争依旧存在 |
| B3 仅改 MineScreen 两处调用点 | 在调用侧包 Column 拆两行 | `UnifiedSongRow` 是 10+ 屏幕共用的组件，改组件一处全受益；在调用侧包会重复实现且焦点/点击热区难统一 |

### 3.3 影响面（仅 TV「我的页面」两栏，其他屏幕零影响）

`UnifiedSongRow(MODE_ROW)` 被以下屏幕共用，但**默认 `false` ⇒ 其余屏幕逐字节等价、零影响**：

`MineScreen`（收藏 / 歌单，仅 TV 双栏两处调用传 `true`）、`library/browse/SongList.kt:140`、`WeatherRadio`、`DiscoverTab`、`SearchTab`、`AlbumDetail`、`ArtistDetail`、`PlaylistManagement`、网盘 ×2。

⇒ **只有电视端「我的页面」左栏收藏与右栏展开歌单的歌曲条目变为两行布局**；曲库等屏幕保持原单行（所有者 2026-12-02 裁决：全局改动被否决，须恢复）。

## 4. 实施要点与风险

### 4.1 TV 遥控器导航（重点回归项）

- 行高由固定 120dp 变为「第一行 120dp + 第二行约 44dp + 底部 padding」≈ 170dp+。**焦点遍历顺序**不变（`focusRequester` 仍在第一行左侧内容列，`:349-352`），但每屏可见行数减少约 30%——滚动体验变化需在真机确认可接受。
- 操作按钮（`RowActionButton`）整体下移一行，**D-Pad 右移焦点**从「行内右侧」变为「下一行右侧」，遥控器操作路径变化，需真机走一遍。
- `shouldShowFocusVisuals()` / `activeFocus` 焦点视觉逻辑（`:227-229`）不涉及，无需改。

### 4.2 自适应约定（`docs/conventions-adaptive-ui.md`）

- B1 硬规则针对「给竖屏加分支时 else 分支逐字等价」。本次落地为**开关参数（默认关）**：默认分支与原代码逐字节等价，只有 TV「我的页面」两处调用传 `true` ⇒ **手机横屏与曲库等其他屏幕均不受影响**（2026-12-02 收窄后的口径；初稿曾按全局实施、被所有者否决后回退）。
- 页 padding 不动（`MineScreen` 走 `pagePadding()`，本方案只动条目内部）。
- 触摸目标：第二行按钮沿用现有 `RowActionButton` 尺寸，TV 无 44dp 物理约束，手机端竖屏分支已用 `portraitTouchTarget` 口径——合并分支时**不要动按钮尺寸**。

### 4.3 合并分支时的两个易错点

1. 竖屏分支第一行用 `heightIn(min = 88.dp)`（防字号调节裁字），非竖屏用固定 `120.dp`——合并后仍按形态分档，**别统一成一个值**。
2. 第二行 `padding` 口径：竖屏 `start/end 16dp + bottom 10dp`；非竖屏沿用同一口径即可（第一行 `padding(horizontal = 16.dp, vertical = 12.dp)` 已含上下 padding，第二行只补 bottom，避免纵向双倍）。

### 4.4 门禁与验证

```bash
# 编译（本机必须 --no-daemon + in-process）
JAVA_HOME="C:/Program Files/Android/Android Studio/jbr" \
  ./gradlew.bat :app:compileDebugKotlin --no-daemon \
  -Pkotlin.compiler.execution.strategy=in-process

# 单测（UnifiedSongRow 相关如有纯逻辑断言一并跑）
JAVA_HOME="C:/Program Files/Android/Android Studio/jbr" \
  ./gradlew.bat testDebugUnitTest --no-daemon \
  -Pkotlin.compiler.execution.strategy=in-process

# 竖屏方案要求：改完任何 UI 布局后跑 doc parity / 门禁自查
python scripts/check_doc_parity.py        # 若 docs/ 有改动（本方案不改 docs 则跳过）
```

- `ScreenUiModeCoverageTest` / `SmallTouchTargetScanTest` / 焦点契约类门禁应全绿（本方案不新增裸 44/48dp、不动焦点视觉链路）。
- ⚠️ Kotlin 块注释可嵌套：改注释时别写 `assets/**` 这类 glob 路径（AGENTS.md 已知坑）。
- **真机验收（TV 老设备）**：长歌名（如「Song Name That Is Extremely Long 」）在「我的页面」左栏收藏 / 右栏展开歌单中**完整显示不截断**；按钮在歌名下一行；遥控器焦点可遍历到第二行按钮并触发；行高变化后滚动正常。

## 5. 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| v1.0 | 2026-12-01 | 初稿：问题定位（歌名与时长/按钮同行争宽）、根因（UnifiedSongRow.kt:424-431 歌名 weight 分配不足）、参照实现（:503-519 竖屏第二行 + PlaylistCard :848-865）、方案（按钮移至歌名下一行）、影响面（10+ 共用屏幕连带）、TV 焦点回归项、验证口径 |
| v1.1 | 2026-12-02 | 状态改为已实施：fixer 落地（第一行移除时长与按钮，第二行所有形态统一渲染），orchestrator 补回丢失的外层 Row 闭合括号；compileDebugKotlin 通过、testDebugUnitTest 3597 例 0 失败；随实施归档至 docs/archive/ |
| v1.2 | 2026-12-02 | **范围收窄（所有者裁决）**：全局两行被否决（曲库等共用屏幕不得变两行）⇒ 回退（`059430b`）后改为 `actionRowBelowTitle` 开关参数（默认关），仅 MineScreen TV 双栏两处传 `true`；compileDebugKotlin 通过、testDebugUnitTest 3597 例 0 失败；§10.436 / CHANGELOG 口径同步修正 |
