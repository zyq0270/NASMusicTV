# E56「磁带」频谱效果开发文档

> **状态**：已实现（v2.39.35 / versionCode 220；2026-11-30 完成 Phase 0–5，同日按上机反馈完成两轮验收修订 V1–V7 并增补封面标签艺术家，再按第三轮反馈对照本原型逐项补齐画面细节 V8–V13，详见 `docs/technical-overview.md` §10.431.6 / §10.431.7 / §10.431.8 / §10.431.9）。与文档的偏差见 §10.431.5。
> **编制日期**：2026-11-30
> **基线版本**：main `v2.39.34` / `versionCode 219`；本效果定稿后按规则升号（预计 `v2.39.35` / `220`，以定稿日实际版本顺延）
> **参考物**：`docs/archive/cassette-tape.html`（单文件 SVG + CSS + JS 的复古磁带录音机动画，2026-11-30 编制并经卷轴转向复核修正）
> **落点**：`main` 分支（公开可分发，无外部资产、无新增权限、无编译期开关）
> **编号**：`E56`（`ordinalLabel = "56"`）。`E54` 归生态地球、`E55` 归街机合集，**两个既有编号均不动**。

---

## 一、目标与四条验收口径

在现有可视化 frameworks 内新增一套「磁带录音机」频谱效果，画面基金参照 `docs/archive/cassette-tape.html`：木纹侧板 + 金属机身 + 双 VU 表 + 透明磁带仓 + 走带按键。四条必须**逐条可验收**：

| 编号 | 用户要求 | 验收口径（可测） |
|---|---|---|
| R1 | 参考 `docs/archive/cassette-tape.html` 实现 | 视觉元素对照表见 §六；卷轴转向必须与走带方向一致（§六.3，上一轮已踩坑） |
| R2 | 按钮聚焦遥控器键、真实控制播放 | 遥控器上/下键移动 5 个按钮的焦点高亮，确认键触发对应 `PlayerVM` 操作；真机 D-Pad 可完成「选 PLAY → 播放 / 选 STOP → 停止」全流程 |
| R3 | VU 指针真实反映音乐内容 | VU 电平来自 `AudioFrame` 的 `bass/mid/treble`，带 VU 机械惯性；源码扫描**不得出现** `Math.random` / `VisualizerRandom` 参与 VU 计算；静音时指针归零而非摆动 |
| R4 | 歌名来自播放列表、当前曲加黑、播完滚动刷新 | RenderContext 携带队列标题；当前索引行加粗反色；`ctx.songId` 变化 ⇒ 窗口前移并重新列出后续曲目 |

---

## 二、参考物解析：`docs/archive/cassette-tape.html` 的可复用事实

| HTML 中的元素 | 实现事实 | Android 侧落点 |
|---|---|---|
| 木纹侧板 / 拉丝金属机身 | 纯 CSS 渐变 + pattern | Canvas 线性渐变预烘焙成位图，`onEnter` 一次 |
| 双 VU 表 | CSS `@keyframes vu` **随机摆动** | ⛔ 不可照搬，改为 `AudioFrame` 真值驱动（§七） |
| 磁带仓 / 卷轴 / 缠绕纹理 | SVG 同心圆 + 径向接缝线 | Canvas 每帧绘制；接缝线用于验证转向 |
| 走带流光 `stroke-dashoffset` | CSS 动画 | 由 `frame.energy` 控制相位速度，静音停走 |
| 5 个按键 REW/PLAY/PAUSE/STOP/FF | HTML `click` 事件 | 渲染器内部维护 `focusIndex` + 舞台转发按键（§八） |
| 计数器 `0000` | JS `setInterval` 假递增 | 改为 `ctx.positionMs` 真值（秒数取模） |
| 曲目标签 4 行 | 硬编码文本 | 改为真实队列标题（§九） |
| **卷轴转向** | `rotate(-360deg)`（逆时针）+ REW 反向 | ⛔ 照抄此结论，详见 §六.3 |

> ⚠️ HTML 是**视觉与交互形态的参考**，不是逻辑移植源。三处「假数据」（VU 随机数、计数器假递增、硬编码歌名）正是 R3/R4 要替换掉的部分。

---

## 三、架构落点总览（数据链路）

```
PlayerVM.playerState (queue/currentIndex/currentSong)   SpectrumRepository.frame (AudioFrame)
        │                                                        │
        │ AppRoot 收集 queue 标题 + index                        │ 舞台帧循环 50Hz
        ▼                                                        ▼
VisualizerStage ──每帧直写──► RenderContext                AudioFrame (bass/mid/treble/energy/...)
        │                    (.cassetteQueue/.cassetteIndex)       │
        │                                                        │
        │ 遥控器上/下/确认 ──► CassetteTransport 接口              │
        │                    (moveFocus / focusedAction)          │
        ▼                                                        ▼
   onTransportAction(action) ──► PlayerVM                 CassetteTapeRenderer.draw(frame, ctx)
   (playPause/stop/next/previous)                          ├─ VU 真值（§七）
                                                           ├─ 卷轴（§六.3）
                                                           └─ 歌名窗口（§九）
```

**关键设计原则**（沿用项目既有约定，⛔ 不要另起炉灶）：

1. **Canvas 渲染器**，不是 View 型。零外部资产、零新增权限、无需 `BuildConfig` 开关 ⇒ 公开包默认带该效果。
2. **新增字段不进 `RenderContext.update()`**：该方法已有 16 个位置参数、3 个调用点，加参要动全部调用点。仿 `photoWall*`（7 字段）与 `qianliColorVersion` 的口径——字段直接声明，由舞台直写，其余 30+ 渲染器零感知。
3. **舞台只做转发**：渲染器实现 `CassetteTransport` 接口，舞台识别接口后转发按键，不把播放逻辑写进舞台。

---

## 四、主题注册与工厂接线

### 4.1 `data/model/AppSettings.kt` — `VisualizerTheme` 枚举

在枚举末尾（`ARCADE_GAMES` 之后、`;` 之前）新增：

```kotlin
/**
 * E56「磁带」：复古卡带录音机频谱。
 * 视觉参照 docs/archive/cassette-tape.html；VU 由 AudioFrame 真值驱动，
 * 走带按键可经遥控器聚焦操作（CassetteTransport）。
 * 归 Tier.BASIC + needsParticleBudget=false：纯 Canvas 绘制，
 * ⛔ 不读 ctx.quality.maxParticles，三档画质均可选。
 */
CASSETTE_TAPE(R.string.visualizer_theme_cassette, "磁带", Tier.BASIC, "56"),
```

> ⛔ **不要**把它标 `Tier.ADV` 或 `needsParticleBudget = true`：那会让 LOW 档「能渲染却不可选」。
> ⛔ **不要**动任何既有主题的 `ordinalLabel`（按键持久化按枚举名，但编号是对外契约）。

### 4.2 `res/values/strings.xml`

```xml
<string name="visualizer_theme_cassette">磁带</string>
```

### 4.3 `visualizer/VisualizerRendererFactory.kt` — `createEnabled()` 的 `when` 分支

```kotlin
VisualizerTheme.CASSETTE_TAPE -> CassetteTapeRenderer()
```

> ⛔ 改本文件后**必跑** `python scripts/sync_private_overlay.py` + `--check`（记忆硬规则：`FxCoverageScanTest` 扫描名单与工厂绑定，私有分支覆盖层会漂移）。

### 4.4 `docs/visualizer-effects-list.md`

BASIC 档表格加一行 `| E56 | CASSETTE_TAPE | 磁带 |`，头部计数 `29 → 30`。

---

## 五、数据契约扩展

### 5.1 新增 `visualizer/CassetteTransport.kt`

```kotlin
package com.nasmusic.tv.visualizer

/** 走带动作——与 PlayerVM 的公开操作一一对应 */
enum class TransportAction { REW, PLAY, PAUSE, STOP, FF }

/**
 * 渲染器向舞台暴露的「可被遥控器聚焦操作」能力。
 *
 * 舞台不认识磁带效果的具体实现，只识别本接口：
 * 上/下键 → moveFocus；确认键 → focusedAction。
 * 默认空实现 ⇒ 其余 30+ 渲染器零改动。
 */
interface CassetteTransport {
    /** 移动焦点，返回新索引（0..4，对应 REW/PLAY/PAUSE/STOP/FF） */
    fun moveFocus(delta: Int): Int
    /** 当前焦点按钮对应的动作 */
    fun focusedAction(): TransportAction
}
```

### 5.2 `RenderContext.kt` 新增三个字段（⛔ 不进 `update()`）

```kotlin
// ── E56「磁带」播放列表（2026-11-30）────────────────────────────
// ⛔ 与照片墙/qianli 同一口径：不进 update()（16 位置参数、3 调用点），
//    由舞台在队列/当前曲变化时直写，其余渲染器零感知。
/** 队列标题（已按 currentIndex 排好序，切歌时重建） */
var cassetteQueue: List<String> = emptyList()
/** 当前曲在队列中的索引 */
var cassetteIndex: Int = 0
/** 当前播放位置（毫秒）——计数器显示真值用，逐帧直写 */
var cassettePositionMs: Long = 0L
```

### 5.3 `AppRoot.kt` — 舞台调用点接线

```kotlin
val queue by viewModel.playerVM.playerState.collectAsState()
val queueTitles = remember(queue.queue) { queue.queue.map { it.title } }

VisualizerStage(
    // …既有参数不变…
    cassetteQueue = queueTitles,
    cassetteIndex = queue.currentIndex,
    positionMs = { vm.positionMs },
    onTransportAction = { action ->
        when (action) {
            TransportAction.REW   -> viewModel.playerVM.previous()
            TransportAction.PLAY  -> viewModel.playerVM.playPause()
            TransportAction.PAUSE -> viewModel.playerVM.pause()
            TransportAction.STOP  -> viewModel.playerVM.stop()
            TransportAction.FF    -> viewModel.playerVM.next()
        }
    },
)
```

> ⚠️ `previous()` / `next()` 在 `PlayerVM` 里是**无参**包装（内部读 `playMode`），不要直接调 `PlayerManager.previous(playMode)`。
> ⚠️ `PLAY` 用 `playPause()`（幂等切换）；`PAUSE` 用 `pause()`（只暂停不切换）——两者语义不同，别合并。

---

## 六、渲染器设计（视觉还原对照）

### 6.1 文件与生命周期

`visualizer/renderers/CassetteTapeRenderer.kt`，`class CassetteTapeRenderer : RendererFx(), CassetteTransport`。

- `onEnter(ctx)`：烘焙机身/木纹/标签底图位图（一次），初始化 `VuMeter ×2`、按钮矩形表、歌名窗口缓存。
- `draw(frame, ctx)`：每帧只画动态层（VU 指针、卷轴、流光、焦点框、歌名、计数器），静态底图一次 `drawImage`。
- `onExit()`：释放位图。
- `furniture`：`EffectFurniture(lyricTopBar = false, songInfo = false)`——磁带标签自己画歌名，避免舞台叠加层重复。

### 6.2 分层与绘制顺序（由底到顶）

| 层 | 内容 | 刷新频率 |
|---|---|---|
| L0 | 木纹侧板 + 金属机身 + 铭牌 | 烘焙一次 |
| L1 | 磁带仓底 + 磁带外壳 + 标签纸底 + 色条 | 烘焙一次 |
| L2 | 卷轴（含缠绕纹理 + 接缝线） | 每帧旋转 |
| L3 | 走带流光 + 磁头开口 | 每帧 |
| L4 | VU 表盘 + 指针 + 峰值标记 | 每帧 |
| L5 | 歌名窗口（4 行）+ 计数器 | 每帧（内容切歌时重建） |
| L6 | 按键 + 焦点高亮框 | 每帧（焦点变化时重绘） |
| L7 | `OverlayFx`（暗角/颗粒） | 由 `postFx` 控制 |

### 6.3 ⛔ 卷轴转向——上一轮踩过的坑，照抄结论

- 磁带自**左轮（供带，满）底部放出** → 沿仓底向右 → 由**右轮（收带，空）底部卷入**。
- 两轮底部切点线速度都必须向右 ⇒ 播放/FF 时两轮**逆时针**（`rotate(-360deg)`）；REW 时反向。
- 线速度恒定 ⇒ `ω ∝ 1/r`：满带左轮慢（`17s/圈`）、空带右轮快（`11s/圈`）；FF/REW 分别 `4.2s`/`2.7s`。
- **验证法**（已实测有效）：无头浏览器虚拟时间不推进 CSS 动画 ⇒ 注入 `animation-play-state:paused; animation-delay:-T/4` 冻结 1/4 圈，读接缝线方位。修正前 12 点→3 点（顺时针，✗），修正后 12 点→9 点（逆时针，✓），REW 12 点→3 点（✓）。Android 侧单测用同样的「相位 → 接缝线角度」断言，不靠肉眼。

---

## 七、需求③：VU 表真实音频驱动

### 7.1 真值来源

`AudioFrame` 的**律动通道**（线性，未 gamma 压缩）：`bass`(20–250Hz) / `mid`(250Hz–3kHz) / `treble`(3k–20kHz) / `energy`(总能量)。

> ⛔ **不得**用显示通道 `spectrum[]` 驱动 VU：`spectrum` 经 `^0.75` gamma 压缩，强弱差异被压扁（项目既有 BUG ⑨-b）。

VU 是响度表，取三段加权（左右略作差异，模拟立体声表头）：

```kotlin
val left  = (frame.bass * 0.55f + frame.mid * 0.30f + frame.treble * 0.15f).coerceIn(0f, 1f)
val right = (frame.bass * 0.20f + frame.mid * 0.30f + frame.treble * 0.50f).coerceIn(0f, 1f)
```

> ⚠️ **诚实边界**：音频分析层是**单声道混合**频谱，左右 VU 是频段拆分模拟，不是真正的 L/R 声道电平。如需真立体声 VU 必须改 `AudioFrame` + `SpectrumRepository`（影响 40+ 效果），**本阶段不做**，文档与 UI 文案均不得声称"真立体声"。

### 7.2 VU 机械惯性（这是"真实"的关键）

真实 VU 表头有约 300ms 的机械响应时间，指针不会跟随每一帧跳动。用指数平滑 + 峰值保持：

```kotlin
private class VuMeter {
    var value = 0f          // 平滑后电平 0..1
    var peak = 0f           // 峰值标记
    private var peakHoldMs = 0L

    fun update(target: Float, dtMs: Long) {
        val tau = if (target > value) 120f else 400f   // 上升快、回落慢
        val k = 1f - exp(-dtMs / tau)
        value += (target - value) * k
        if (value >= peak) { peak = value; peakHoldMs = 0 }
        else {
            peakHoldMs += dtMs
            if (peakHoldMs > 1200) {                   // 峰值保持 1.2s 后缓降
                peak = maxOf(value, peak - dtMs * 0.0004f)
            }
        }
    }
}
```

- `dtMs` 取 `frame.timeMs - lastTimeMs`（**单调时钟**），⛔ 不用 `System.currentTimeMillis()`（系统时钟可被调整）。
- 指针角度：`angle = -44f + 84f * meter.value`（对应 HTML 的 `-44°…+40°`）。
- **静音判定**：`frame.energy < SpectrumContract.MIN_AMPLITUDE` 时 `target = 0` ⇒ 指针自然回零，⛔ 不得有随机抖动。

### 7.3 ⛔ 门禁（可源码扫描）

`CassetteTapeRenderer.kt` 中：

- 不得出现 `Math.random` / `java.util.Random` / `VisualizerRandom` / `random(` 参与 VU；
- 必须出现 `frame.bass` / `frame.mid` / `frame.treble` 三者；
- 必须有 `exp(` 或等价平滑（防止退化成逐帧跳变）。

新增 `CassetteVuGateTest`（源码文本扫描 + 负自检），口径照 `PinyinSearchGateTest` 的写法：**语句级断言，不用全文否定**（注释里解释会自伤）。

---

## 八、需求②：遥控器聚焦与播放控制

### 8.1 交互映射

| 遥控键 | 行为 | 冲突处理 |
|---|---|---|
| 左 / 右 | **保持原语义**：切换效果主题 | 不占用，避免破坏全局约定 |
| 上 / 下 | 磁带效果下：移动按钮焦点（循环 5 个） | ⛔ 必须在 `applyLyricsStageMode` / `applyQianliColorVersion` **之前**判定 |
| 确认（DPAD_CENTER / ENTER） | 触发当前焦点按钮 | 目前舞台未消费确认键（街机在 View 层自己处理）⇒ 无冲突 |
| 返回 | 退出舞台 | 不变 |

手机端：上下滑动映射为焦点移动（复用既有 `detectVerticalDragGestures`），点击画布映射为确认。

### 8.2 舞台改动（`ui/components/VisualizerStage.kt`）

新增两个参数：

```kotlin
cassetteQueue: List<String> = emptyList(),
cassetteIndex: Int = 0,
onTransportAction: (TransportAction) -> Unit = {},
```

队列写入（切歌/换队列时，非每帧）：

```kotlin
LaunchedEffect(song?.id, cassetteQueue, cassetteIndex) {
    renderCtx.cassetteQueue = cassetteQueue
    renderCtx.cassetteIndex = cassetteIndex
}
```

逐帧计数器写入（在既有 `withFrameNanos` 块内、`renderCtx.update(...)` 之后）：

```kotlin
renderCtx.cassettePositionMs = positionMs()
```

按键路由（在 `onPreviewKeyEvent` 的 `when (e.key)` 内，**上/下分支最前面**插入）：

```kotlin
Key.DirectionUp -> {
    val t = (swapper.current as? CassetteTransport)
    if (t != null) { t.moveFocus(-1); true }
    else if (applyLyricsStageMode(+1)) true
    else { applyQianliColorVersion(+1); true }
}
Key.DirectionDown -> {
    val t = (swapper.current as? CassetteTransport)
    if (t != null) { t.moveFocus(+1); true }
    else if (applyLyricsStageMode(-1)) true
    else if (applyQianliColorVersion(-1)) true else false
}
Key.DirectionCenter, Key.Enter -> {
    val t = (swapper.current as? CassetteTransport)
    if (t != null) { onTransportAction(t.focusedAction()); true } else false
}
```

> ⚠️ `swapper.current` 是普通 var、由 `LaunchedEffect(theme, quality)` 同步；按键发生在主线程同帧，读到的是当前渲染器——与 `applyLyricsStageMode` 的现状一致。
> ⛔ 改本文件后必跑 `python scripts/sync_private_overlay.py` + `--check`（舞台被私有覆盖层遮蔽，不改会本地/CI 分叉）。

### 8.3 渲染器侧焦点实现

```kotlin
private val actions = TransportAction.entries          // 顺序 = REW, PLAY, PAUSE, STOP, FF
private var focusIndex = 1                              // 默认落在 PLAY

override fun moveFocus(delta: Int): Int {
    focusIndex = (focusIndex + delta + actions.size) % actions.size
    return focusIndex
}
override fun focusedAction(): TransportAction = actions[focusIndex]
```

画焦点：在第 6 层为 `focusIndex` 对应按钮画高亮描边（`Stroke.width` 是 `val`，动态线宽必须量化分桶预建 `Array<Stroke>`——项目硬规则）。

---

## 九、需求④：播放列表歌名与切歌滚动

### 9.1 4 行窗口

```
row[0] = queue[idx - 1]   （上一首，灰）
row[1] = queue[idx]       （当前曲，加黑加粗 ← R4）
row[2] = queue[idx + 1]   （下一首，灰）
row[3] = queue[idx + 2]   （灰）
```

- 边界：`idx - 1 < 0` 时 row[0] 留空（不循环到队尾，避免误导）。
- 超长标题：用 `TextUtils.ellipsize(...)` 截断（在 `onEnter` / 切歌时算一次，缓存成 4 个 `String`），⛔ 不在 `draw` 里做测量。

### 9.2 切歌刷新

```kotlin
private var lastSongId: String? = null
private var rows = arrayOf("", "", "", "")

private fun refreshRows(ctx: RenderContext) {
    val q = ctx.cassetteQueue
    val i = ctx.cassetteIndex
    rows[0] = q.getOrNull(i - 1).orEmpty()
    rows[1] = q.getOrNull(i).orEmpty()
    rows[2] = q.getOrNull(i + 1).orEmpty()
    rows[3] = q.getOrNull(i + 2).orEmpty()
}

// draw 内：
if (ctx.songId != lastSongId) {
    lastSongId = ctx.songId
    refreshRows(ctx)        // ← 当前曲播完 ⇒ songId 变化 ⇒ 窗口前移重新列出
}
```

> ⚠️ `ctx.songId` 已由舞台每帧传入（`RenderContext.update(...)` 末参），无需新增。
> ⚠️ 队列标题在 `LaunchedEffect(song?.id, cassetteQueue, cassetteIndex)` 里写入 ctx，与切歌同帧；若首帧顺序颠倒，`lastSongId == null` 的初次刷新会拿到空队列 ⇒ 下一帧 `songId` 不再变化、窗口 stays empty。⇒ **追加判据**：`if (ctx.songId != lastSongId || rows[1].isEmpty() && ctx.cassetteQueue.isNotEmpty()) refreshRows(ctx)`。

### 9.3 文本绘制

用 `android.graphics.Paint`（成员复用）+ `drawIntoCanvas { it.nativeCanvas.drawText(...) }`：

- 当前曲：`Paint` 设 `isFakeBoldText = true`、深色墨（`#2B3A4A`），即"加黑"；
- 其余行：常规字重 + 半透明灰。
- 字号：按标签宽度反算（`paint.measureText` 在切歌时算，缓存）。

---

## 十、性能与零分配约束

| 约束 | 做法 |
|---|---|
| `draw` 内零分配 | `Paint` / `Path` / `RectF` / `Array<Stroke>` 全提到成员，`onEnter` 分配一次 |
| `AudioFrame` 复用 | ⛔ 不跨帧持有引用；需要历史值自行预分配环形缓冲 |
| 位图烘焙 | 机身/木纹/标签底 `onEnter` 一次，`onExit` 释放 |
| 文本测量 | 只在切歌时 `measureText`，结果缓存为 4 个标题 + 4 个 x 坐标 |
| 动态线宽 | `Stroke.width` 是 `val` ⇒ 量化分桶预建 `Array<Stroke>` 查表 |
| 后处理 | 继承 `RendererFx`，`postFx` 设 `Vignette` + 少量 `Grain`（⛔ 不要 `PostFx.NONE`，否则 `needsDamageCoalescer` 每帧白补一次整画布） |

---

## 十一、门禁、测试与验证

### 11.1 既有门禁（改一处必跑）

| 门禁 | 影响 | 处理 |
|---|---|---|
| `VisualizerThemeTest` | 「全开关关闭」口径 26+/25+/26+ **三处基数不动**，只改 `entries.size` 硬计数 | +1 |
| `StarrySkyTest` ⑥ | 第二处硬计数 `assertEquals(28, …)` | 改 29 |
| `FxCoverageScanTest` | 新渲染器在 `renderers/`，扫描根含它 | 加入 `covered` 名单（须有 `override val postFx` 且暗角/颗粒至少一 >0）；⛔ 不加 `exempt` |
| `ParticleBudgetGateTest` | 标注 `needsParticleBudget=false` 且源码不得读 `ctx.quality.maxParticles` | 保持 |
| `sync_private_overlay.py --check` | 改了 `VisualizerRendererFactory.kt` / `VisualizerStage.kt` | 必跑，0 漂移 |

### 11.2 新增测试

1. `CassetteVuGateTest` — 源码扫描：VU 无随机源、三频段齐备、有平滑；负自检（注入 `Math.random` 必须挂）。
2. `CassetteTransportTest` — `moveFocus` 循环边界（0↔4）、`focusedAction` 映射正确。
3. `CassetteQueueWindowTest` — 4 行窗口构造、越界留空、`songId` 变化后窗口前移、超长标题截断。
4. `CassetteReelDirectionTest` — 相位 → 接缝线角度断言（§六.3），防止卷轴转向回归。

### 11.3 真机验收（手机 `91846823` 可取证；⛔ 电视不得自主操作）

- D-Pad 上/下：5 个按钮焦点循环高亮；确认键：PLAY/STOP/FF/REW/PAUSE 分别触发对应播放行为。
- 播放中 VU 随音乐起伏；暂停/静音后指针回零，`logcat` 无随机调用。
- 切歌瞬间标签 4 行前移，当前曲加黑；快速连按 3 次下一首不错帧（PlayerState 三元组原子性）。
- 帧率：`Settings.Global nasmusic_fps=1` 打开徽章，确认无掉帧。

---

## 十二、分支同步、版本与发布

1. **版本**：功能定稿后升号（`v2.39.34` → `v2.39.35`，`versionCode 219 → 220`），联动 `app/build.gradle.kts` / `CHANGELOG.md` / `docs/technical-overview.md` 章节标题 / 门禁注释。
2. **文档双分支一致**：`docs/archive/cassette-tape-visualizer-plan.md` 与 `docs/visualizer-effects-list.md` 在 `main` 与 `feat/e51-private` 逐字节一致；`check_doc_parity.py` 验证。
3. **私有分支自动同步**（所有者 2026-11-30 明示）：main 改动完成后**主动**同步到 `feat/e51-private`，各自本地提交，再把 main 推 Gitee。
   - 可 `git checkout main -- docs/archive/cassette-tape-visualizer-plan.md` 整份覆盖文档；
   - 源码（舞台 / 工厂 / 枚举等共享文件）⛔ 不要用 `git checkout main --` 覆盖，私有分支的共享源文件基线落后且含 E51/E52 独立集成 ⇒ 逐文件 cherry-pick 解冲突；
   - 改完私有分支 E51/E52 源码必跑 `sync_private_overlay.py` + `--check`。
4. **发布**：Gitee 为主（`-Action PublishLocal` + 手动补推 tag），GitHub 冻结。提交信息与文档避开 Gitee 无语义子串审核敏感词（如两个线性术语连写会切出违规子串 ⇒ 写"线性映射"）。

---

## 十三、文件改动清单

| 文件 | 改动 |
|---|---|
| `app/src/main/java/com/nasmusic/tv/data/model/AppSettings.kt` | 枚举 +1、`ordinalLabel "56"` |
| `app/src/main/res/values/strings.xml` | `visualizer_theme_cassette` |
| `app/src/main/java/com/nasmusic/tv/visualizer/VisualizerRendererFactory.kt` | when 分支 +1 |
| `app/src/main/java/com/nasmusic/tv/visualizer/RenderContext.kt` | 3 个新字段（不进 `update()`） |
| `app/src/main/java/com/nasmusic/tv/visualizer/CassetteTransport.kt` | **新建**：`TransportAction` + 接口 |
| `app/src/main/java/com/nasmusic/tv/visualizer/renderers/CassetteTapeRenderer.kt` | **新建**：渲染器 |
| `app/src/main/java/com/nasmusic/tv/ui/components/VisualizerStage.kt` | 3 参数 + 按键路由 + 队列/计数器写入 |
| `app/src/main/java/com/nasmusic/tv/ui/components/AppRoot.kt` | 舞台调用点接线 |
| `app/src/test/java/com/nasmusic/tv/visualizer/Cassette*Test.kt` | **新建** 4 个测试 |
| `app/src/test/java/com/nasmusic/tv/data/model/VisualizerThemeTest.kt` | `entries.size` +1 |
| `app/src/test/java/com/nasmusic/tv/ui/.../StarrySkyTest.kt` | 硬计数 28 → 29 |
| `app/src/test/java/com/nasmusic/tv/visualizer/fx/FxCoverageScanTest.kt` | `covered` +1 |
| `docs/visualizer-effects-list.md` | 计数 + 一行 |
| `docs/technical-overview.md` | 新增 §10 小节 |

---

## 十四、实施步骤

| Phase | 内容 | 完成判据 |
|---|---|---|
| 0 | 枚举/字符串/工厂/契约/测试骨架 | 全量单测（除 5 个既有红门禁）绿 |
| 1 | 静态画面还原（L0–L3）+ 卷轴转向 | `CassetteReelDirectionTest` 通过；截图对照 HTML |
| 2 | VU 真值 + 平滑 + 门禁 | `CassetteVuGateTest` 通过；静音指针归零 |
| 3 | 遥控器焦点 + 播放控制 | 真机 D-Pad 全流程 |
| 4 | 歌名窗口 + 切歌滚动 | `CassetteQueueWindowTest` 通过；快速切歌不错帧 |
| 5 | 门禁收口 / 升号 / 双分支同步 / 发布 | `check_doc_parity.py` 0 差异、`sync_private_overlay.py --check` 0 漂移 |

---

## 十五、风险与待裁定项

1. **左右 VU 是频段拆分模拟**，非真立体声（§七.1）。若所有者要求真 L/R，需改音频分析层，工作量和影响面显著扩大 ⇒ **建议维持现状并在验收时说明**。
2. **舞台改动触发私有覆盖层同步**（§八.2）。若希望零舞台改动，可退化为「磁带效果用 View 型渲染器自行 `dispatchKeyEvent`」（仿街机），但会失去 Canvas 后处理与既有性能账 ⇒ **建议按本方案改舞台**。
3. **编号 E56** 为按现有最大编号顺延（`E55` 街机、`E54` 生态地球）。若所有者另有指定，只改 `ordinalLabel` 与本文编号，不动其它枚举。
4. **`needsParticleBudget = false` 是可核对事实**：若日后渲染器读取 `ctx.quality.maxParticles`，必须同步改标注，否则 `ParticleBudgetGateTest` 判红。
