# 沉浸播放页面精简方案

> 状态：已实施（偏差：实际保留 `PortraitThinProgress` 函数仅条件渲染；两个弹窗改为按 `isImmersiveMode` 条件渲染而非删除）  
> 日期：2026-12-05  
> 目标文件：`app/src/main/java/com/nasmusic/tv/ui/screens/NowPlayingScreen.kt`

## 1. 背景

当前沉浸播放页面（点击封面进入）包含两类布局：

| 布局 | 入口 | 函数 | 行范围 |
|---|---|---|---|
| 横屏沉浸 | 横屏 / TV 点击封面 | `isImmersiveMode` 分支（主布局内） | `:393`–`:654` |
| 竖屏沉浸 | 竖屏手机点击封面 | `PortraitImmersiveLyrics` | `:2065`–`:2248` |

两个页面都携带了非必要控件（进度条、歌词上方按钮行），影响沉浸感。本方案将其移除，仅保留「封面 + 歌曲信息 + 歌词」三要素。

## 2. 改动清单

### 2.1 横屏沉浸（`isImmersiveMode` 分支）

**文件**：`NowPlayingScreen.kt`

#### 2.1.1 移除歌词上方按钮行

**位置**：`:475`–`:566`

当前右侧歌词列顶部有一行 `SourceTag` 按钮（可横向滚动），包含：

| 按钮 | 说明 |
|---|---|
| 歌词来源 × 4 | 内嵌 / 本地 / 网络 / 缓存 |
| 高亮模式 | 逐行 ↔ 逐字切换 |
| 文字大小 | A → A+ → A++ → A+++ 循环 |
| 定时 | 睡眠定时器开关 |
| 音量 | `VolumeControl`（点按展开 ±） |

**改动**：整块 `Box { Row { SourceTag... } }`（`:475`–`:566`）删除。

**连带清理**：
- `showSleepTimerDialog` 的弹窗（`:569`–`:582`）—— 横屏沉浸分支内不再有触发入口，删除该弹窗块。
- `showQualityDialog` 的弹窗（`:585`–`:594`）—— 同上，删除该弹窗块。
  - ⚠️ `showQualityDialog` 状态变量保留（非沉浸分支 `:432` 仍使用）。
  - ⚠️ `showSleepTimerDialog` 状态变量保留（竖屏沉浸分支可能引用）。

#### 2.1.2 底部进度条 → 细进度线

**位置**：`:646`–`:652`

**改动**：沉浸态用 `ImmersiveThinProgress`（2dp 细线、渐变填充、不可 seek、无时间标签、无焦点），非沉浸态保持原 `ProgressSection`。

```kotlin
if (!isImmersiveMode) {
    ProgressSection(...)
} else {
    ImmersiveThinProgress(progressMs = progressMs, durationMs = durationMs)
}
```

### 2.2 竖屏沉浸（`PortraitImmersiveLyrics`）

**文件**：`NowPlayingScreen.kt`

#### 2.2.1 底部进度条 → 细进度线

**位置**：`:2244`–`:2246`

**改动**：删除 `PortraitThinProgress` 调用，替换为 `ImmersiveThinProgress`（与横屏沉浸同款：2dp 细线、渐变填充、不可 seek、无时间标签）。

**连带清理（方案期快照，实施时有偏差）**：
- `PortraitThinProgress` 函数（行号为方案期快照）—— 实际实施**保留**该函数（普通态仍在用，沉浸态改用 `ImmersiveThinProgress`），未删除。
- `PORTRAIT_IMMERSIVE_FADE_BAND_RATIO` 等常量保留（封面渐变带仍在用）。

### 2.3 保留内容

| 区域 | 横屏沉浸 | 竖屏沉浸 |
|---|---|---|
| 封面图 | `ImmersiveCoverHalf` 左半屏，右缘虚化渐黑 | 顶部铺满，下沿虚化渐黑 |
| 歌曲名 / 艺术家 | 竖排文字叠在封面右缘虚化区 | 叠在封面下沿渐变带内（左对齐） |
| 歌词 | 右半屏纯黑底，`LyricsView` | 纯黑底，`LyricsView` |
| 进度线 | `ImmersiveThinProgress` 底部 2dp 细线（只显示、不可 seek、无时间标签） | `ImmersiveThinProgress` 底部 2dp 细线 |
| 退出方式 | 点击封面 / 系统 BACK | 点击封面 / 左上角 ⌄ / 系统 BACK |

## 3. 待确认决策

### 3.1 横屏沉浸：歌曲信息位置

当前歌曲名 / 艺术家以**竖排文字**叠在封面右缘虚化区（`ImmersiveCoverHalf` 内部 `:770`–`:816`）。

用户描述「中间的歌曲名和艺术家」——是否需要拆出独立中间列？

| 方案 | 说明 | 代价 |
|---|---|---|
| A. 保持现状 | 竖排文字叠在封面右缘，不改 | 零改动 |
| B. 拆出中间列 | 封面缩窄为左 1/3，歌曲信息横排居中，歌词占右 1/3 | 需改 `ImmersiveCoverHalf` + 主布局 Row 三列分配 |

**建议**：方案 A（保持现状）—— 竖排叠在虚化区是刻意设计（底色确定暗、文字固定亮色、不撞色），拆列会破坏视觉融合。确认后可跳过此项。

### 3.2 进度条隐藏方式

`ProgressSection` 在横屏沉浸与非沉浸间共享。两种隐藏方式：

| 方案 | 说明 |
|---|---|
| A. 条件渲染 | `if (!isImmersiveMode) { ProgressSection(...) }` |
| B. 参数控制 | 给 `ProgressSection` 加 `visible: Boolean = true` 参数 |

**建议**：方案 A —— 改动最小，不触碰共享组件签名。

## 4. 影响面

| 项 | 影响 |
|---|---|
| `NowPlayingTopGapGateTest` | 不受影响（测的是顶栏留白，与沉浸内容无关） |
| `ImmersiveVerticalTextTest` | 不受影响（测的是竖排文字组件本身） |
| `MediaKeyHandler` | 不受影响（沉浸态 BACK 退出逻辑不变） |
| `AppRoot` / `MainActivity` | 不受影响（`isImmersiveMode` 状态机不变） |
| `PortraitSecondaryChips` | 不受影响（该函数在非沉浸竖屏使用） |
| `SourceTag` 组件 | 不受影响（非沉浸歌词页仍使用） |
| `VolumeControl` 组件 | 不影响（非沉浸横屏歌词页仍使用） |

## 5. 验证

1. `python scripts/kotlin_comment_balance.py` —— 改完 Kotlin 先跑
2. `./gradlew.bat assembleDebug --no-daemon -Pkotlin.compiler.execution.strategy=in-process -Plofi.city=true` —— 编译
3. `./gradlew.bat testDebugUnitTest --no-daemon -Pkotlin.compiler.execution.strategy=in-process` —— 单测
4. 真机验证：
   - 横屏 / TV：点击封面 → 沉浸页无进度条、歌词上方无按钮行、仅封面 + 歌词
   - 竖屏手机：点击封面 → 沉浸页无底部进度条、仅封面 + 歌词
   - 点击封面 / BACK → 正常退出沉浸

## 6. 回滚

改动集中在 `NowPlayingScreen.kt` 一个文件，涉及：
- 横屏沉浸分支：删除按钮行 + 条件隐藏进度条（约 90 行删除 + 5 行新增）
- 竖屏沉浸函数：删除进度条调用 + 函数（约 20 行删除）

回滚 = `git checkout -- app/src/main/java/com/nasmusic/tv/ui/screens/NowPlayingScreen.kt`。
