# 试听版歌曲重解析开发方案（手动重载 + 自动短曲替换）

> **版本**：v1.5 ｜ **最后更新**：2026-12-06 ｜ **状态**：方案定稿（第六版，终审修正接口改造方式与门禁连带影响），**未动代码**
>
> **针对问题**：网络搜索得到的歌曲有时是试听版，实际只有不到 1 分钟可播；需要手动重新取链，
> 并评估自动识别短时长后换到完整版本。
>
> **事实基线**：2026-12-06 `main` 工作树；文中行号只作定位锚点，实现时以类型/函数名为准。
> v1.0 ~ v1.4 的修订已在 §九 列出；v1.5 为终审修订（接口改造方式、门禁连带影响、调用点影响面）。

---

## 一、四项结论速览

| 需求 | 结论 | 落地形态 |
|---|---|---|
| ① 播放页手动重新解析 | 做 | 新增「重解析」入口；**一次点击 = 一次策略链尝试**，停在第一条未被拒的可播链接；是否完整由播放器下一拍裁决，仍短可再点 |
| ② 自动判断时长并自动换完整版 | **可做，但真相源必须是 ExoPlayer 的实际 `player.duration`**，不是 `PlayerManager.duration`（后者会被 `Song.durationMs` 预填） | 设置内新增开关，**默认关**；阈值 **60 秒**；自动替换上限 2 次/逻辑歌曲，防死循环；查找期间顶部中性提示条显示「正在查找完整版本…」 |
| ③ 复用哪个按钮 | 不复用音质 / 更多 / 信息按钮：语义不符且会改用户设置 | TV 横屏放在左侧「信息」按钮右侧；竖屏放在次级 Chip 行 |
| ④ 是否记录试听 URL | **必须记录**，否则 `forceRefresh` 经常原样返回同一条试听直链 | 进程内 URL 指纹黑名单，**按逻辑歌曲（归一化 title+artist）**分组，不按 `networkId`；不落盘 |

一句核心判断：**「重新解析」不等于「换一条链接」，也不等于「已找到完整版」**。
同一 `networkId` 重刷很可能又拿到同一条试听直链；替换候选后歌曲 id 会变，若黑名单按 id 记就会立刻失效。
真正能跳出循环的判据是「按逻辑歌曲累积的 URL 指纹 + 已试候选 id」，而「是否完整」最终只能由播放器报告的时长裁决。

---

## 二、现状事实清单（代码已核实）

### 2.1 播放页入口与按钮布局

| 事实 | 位置 |
|---|---|
| TV 横屏左栏 `CoverColumn` 里已有「信息 / 来源 / 音质」同一行，`Row` 已带 `horizontalScroll` | `ui/screens/NowPlayingScreen.kt:1100-1188` |
| 「信息」按钮本体：`onClick = { if (!showInfoPanel) onLoadTechnicalInfo(); onToggleInfoPanel() }`，文案在「信息 / 封面」间切换 | `NowPlayingScreen.kt:1111-1131` |
| `FocusableSurface` **没有 `enabled` 参数**（只有 `onClick` / 颜色 / 焦点相关参数） | `ui/components/FocusableSurface.kt:110-130` |
| 底部 `ControlButtonsRow` compact 模式已有 7 个控件，代码注释明确第 8 个会被裁掉 | `ui/components/PlayerControls.kt:326, 337-410` |
| 竖屏「信息」是封面右上角 ⓘ；次级操作 Chip 行可横向滚动，现有音质 / 定时 / 频谱 / K 歌 / MTV / 音量 | `NowPlayingScreen.kt:1717-1727, 1806-1818, 2340-2397` |
| `SourceTag` 用 `available=false` 表达不可用，且 `onClick == null` 时不参与焦点 | `NowPlayingScreen.kt:1223-1240` |
| 播放页参数由 `NowPlayingBranch` 注入；播放器动作直接取 `viewModel.playerVM.*` | `ui/components/branches/NowPlayingBranch.kt:109-205` |
| 现有中性顶部提示条：`connectMessage` 是 `Box` + `background(NasMusicColors.Surface.copy(alpha = 0.95f), RoundedCornerShape(12.dp))`，2s 自动清除；红色 `errorMessage` 是另一条通道（5s，`Danger.copy(alpha = 0.9f)`，其余样式相同）。两条现状靠硬编码条件位移防重叠：`top = if (errorMessage != null) 140.dp else 80.dp` | `MainActivity.kt:461-505`；`MainViewModel.kt:1776-1821` |

### 2.2 解析与替换链路

| 事实 | 位置 |
|---|---|
| 播放解析统一入口 `resolveAndPlayByIndex()`：强制 `forceRefresh=true` 解析，失败后延迟 1.5s 再强刷一次，仍失败则走「同源重搜 → 跨源重搜」，全失败自动跳下一首 | `ui/viewmodel/PlayerViewModel.kt:531-594` |
| `resolveStreamUrl()` 按本地 / 网络 / `imported_` / NAS 四类分流；网络走 `NetworkPlaybackResolver.decide()`（本地已下载优先、降级回本地、失败任意档兜底） | `PlayerViewModel.kt:458-529`；`backend/download/NetworkPlaybackResolver.kt:46-71` |
| `NetworkMusicManager` 播放直链缓存 TTL 5 分钟，缓存键 `source:platform:networkId:quality`；`forceRefresh=true` 且 `preserveOldUrl=false` 时先删旧 URL 与负面判定再完整重探 | `backend/network/NetworkMusicManager.kt:92-122, 337-394` |
| Meting 取链是「端点链 × 档位链」串行循环（3 个预设端点；档位回退 999→320→192→128；AUTO 不传 br），12s 总预算；只有 302 跟链侧做 `PlayabilityProbe`，200-JSON 分支维持「非空即成功」 | `backend/network/MetingApiService.kt:506-586`；`QualityTiers.kt:112-118` |
| `resolvePlayUrlDetailed()` 有三条放行路径：洛雪增强、`song.streamUrl` 兜底、端点取链；三条都会过 `guardPlayUrl()` | `MetingApiService.kt:506-586` |
| 已有同源重搜 `resolveSameSourceReplacement()`：一次搜索 + 最多 3 个候选，逐个 `forceRefresh=true` 解析，标题严格匹配，仅排除**当前歌曲 id** | `NetworkMusicManager.kt:692-701`；`backend/network/CandidatePicker.kt:27-65, 83-94` |
| 已有跨源重搜 `resolvePlayUrlWithCrossSourceFallback()`：仅当原源解析失败才跑，按标题匹配、同歌手优先 | `NetworkMusicManager.kt:600-678` |
| 播放出错已有一次性重解析：`lastErrorRetryIndex` 保证同一首只重试一次，随后跳下一首 | `player/PlayerManager.kt:803-815` |
| 原地换链原语：`updateStreamUrl(index, url)` 只改队列项（同 URL 直接 return）；`replayAt(index)` 会 `replaceMediaItem + seekTo(0) + prepare + play()`，**强制播放** | `PlayerManager.kt:1081-1089, 1103-1122` |
| `playQueue()` 会整队重建并触发 `PLAYLIST_CHANGED`；`resolveAndPlayByIndex` 用它回写 | `PlayerManager.kt:1003-1030` |
| 替换产物只改当前播放队列，不写回收藏 / 下载 | `PlayerViewModel.kt:604-606` |

**关键缺口**：现有链路里「链接非空」就算成功，**没有时长判据**；`forceRefresh` 只绕缓存，不排除具体 URL；
`CandidatePicker` 只按 id 排除，不排除「另一个 id 指向同一条试听文件」；替换后 `song.id` 会变，
若黑名单按 id 记，下一次点击立刻回到原点。

### 2.3 时长数据从哪里来（v1.0 在此处有误）

| 事实 | 位置 |
|---|---|
| `Song.durationMs` 字段存在，但 Meting 搜索解析**不填时长**（恒为 0） | `data/model/Song.kt:24`；`MetingApiService.kt:730-803` |
| Jamendo、网易 OpenAPI、百度网盘部分路径会填 `durationMs` | `backend/network/JamendoModels.kt:34`；`netease/NeteaseOpenApi.kt:200`；`baidu/BaiduPanApi.kt:464` |
| `PlayerManager.duration` 是 `_duration` 的只读镜像，而 `_duration` 会在 `playQueue` / `restoreQueue` / `playAt` 等路径被 `song.durationMs` **预填** | `PlayerManager.kt:349-350, 987, 1034, 1069, 1336, 1380, 1592` |
| 真正来自播放器的值只在 `onPlaybackStateChanged` 与 1Hz 轮询里写入：`val dur = player?.duration`，`if (dur > 0) _duration.value = dur` | `PlayerManager.kt:251-268, 602-605` |
| 单曲播完是 `onMediaItemTransition`；`STATE_ENDED` / `onPlaybackEnded` 只在队列末尾出现，不能用来判「这首歌提前结束」 | `PlayerManager.kt:602-611, 1765-1786`；`PlaybackService.kt:269-279` |

**结论**：自动判短曲必须在 `STATE_READY` 后**直接读 ExoPlayer 的 `player?.duration`**，
不能读 `PlayerManager.duration`（它可能是元数据时长，会把「元数据 3 分钟、实际 40 秒」的试听版误判为完整版）。
Meting 恒 0 只是其中一种情况；Jamendo / 网易等有元数据的源反而更容易踩这个坑。

### 2.4 设置项存储与 UI 链路

- `AppSettings` 是 Gson 持久化 data class，新增字段**必须带默认值**（`data/model/AppSettings.kt:9-19` 明确约束）。
- DataStore 布尔键在 `data/prefs/AppPreferences.kt:380-395`，`appSettings` Flow 在 `:987-1010` 组装，setter 在 `:1106` 附近。
- 备份导入 `importBackupData()` 在 `AppPreferences.kt:2489`，逐键写 DataStore；新增开关**必须在这里显式写入**，否则备份恢复会丢设置。
- 门面 `data/prefs/PlayerPrefs.kt:12-42` 暴露 `prefs.player.*`。
- 应用级注入点在 `NasMusicApp.applicationScope`（`NasMusicApp.kt:481`）；它比 `PlayerViewModel.init` 更适合注入自动开关，
  因为 Android Auto / 蓝牙唤起场景下 `MainViewModel` 可能从未启动（项目已有 A-13 同类问题）。
- 设置 UI：`ui/screens/settings/PlayerSettingsSection.kt` 卡①「播放行为」放自动播下一首开关（`:84-91`），动作经 `SettingsBranch.kt:309` → `SettingsScreen.kt` → `MainViewModel.updateAutoPlayNext()`（`:4917`）。

---

## 三、方案总览

```
[播放页按钮] ─手动→ PlayerViewModel ─┐
                                    ├→ ShortTrackReplacementCoordinator → FullSongResolver
[短曲Watcher] ─自动───────────────┘                                           │
                                                                             ├─ S0 原曲强刷（排除已拒 URL）
                                                                             ├─ S1 同源候选（排除 ids + URLs）
                                                                             ├─ S2 跨源候选（排除 ids + URLs）
                                                                             └─ 全部无新结果 → 提示 / 保持原播放
                                                                                    ↓
                                        有效直链 → 代次校验 + 队列 id 校验 → 原地换链 / 重播
```

**自动链路不经过 `PlayerViewModel`**：coordinator 由 `NasMusicApp` 持有并在 `applicationScope` 运行，
Android Auto / 蓝牙唤起等无 UI 场景也能触发。查找期间 coordinator 发布 `ReloadUiState.Finding`，经 `MainViewModel.autoReloadMessage` 转成顶部提示条（§4.7），
`MainActivity` 的顶部中性提示条显示「正在查找完整版本…」，结束即清除。

**单一入口原则**：手动与自动只差触发方和重试上限，**共用 `FullSongResolver`、同一个排除集合、同一个回写函数**。
⛔ 不在播放页直接用 `playerManager.playPause()` 假装重播，⛔ 不在设置页/列表页另加解析入口。

**一次点击的真实语义**：S0 → S1 → S2 是「逐层尝试直到拿到第一条未被拒的链接」，**不是**「一次点击保证拿到完整版」。
因为「是否完整」只有播起来才知道；若换到的仍是短版，用户再点一次，已拒集合会累积，下一次自然继续往后走。

---

## 四、详细设计

### 4.1 手动「重解析」按钮

**按钮形态与位置**

- TV 横屏：`CoverColumn` 的「信息 / 来源 / 音质」行，在「信息」按钮右侧插入一枚 `FocusableSurface`，
  文案用新资源 `np_resolve_again`（中文「重解析」/ 英文「Reload」），样式复用「信息」按钮的
  `RoundedCornerShape(6.dp)` + `FontSize.small()` + 同一焦点动效，保持 D-Pad 焦点顺序自然。
- 手机竖屏：在 `PortraitSecondaryChips` 行首部（音质之后、定时之前）加一枚 `SourceTag`，文案同上；
  在途时用 `available=false` + 文案「解析中…」表达禁用。
- 可见条件：`currentSong?.isNetworkSong == true` 且 `networkSource != "weather"`；本地 / NAS / 电台直接隐藏。
- 在途状态：`FocusableSurface` **没有 `enabled` 参数**（已核实），不要为它改共享组件；
  在 `onClick` 首行判 `resolvingAgain` 直接 return，并用颜色/文案表达在途，避免连点叠加请求。
  状态由 coordinator 的 `StateFlow<ReloadUiState>` 经 `PlayerViewModel` 暴露为 `resolvingAgain`，UI 只订阅不自行计时。
- 结果反馈：
  - 拿到新链接并开始播放：提示「已切换新解析结果」——**不承诺「完整」**。
  - 若播放器下一拍仍判为短版：提示「仍是短版本，可再点一次重解析」。
  - 全部策略无新结果：提示「未找到新的可播版本，已保留当前歌曲」，**不跳下一首**。

**为什么不建议复用现有按钮**

| 候选 | 不采用的理由 |
|---|---|
| 音质徽标 | 点击会写全局/单曲档位覆盖并强制重刷，改变用户设置；AUTO 档下不会换链接，且无法表达「换同一首歌的另一个版本」 |
| 更多菜单（竖屏 ⓘ / ⋯） | 多一次遥控按键，痛点是「马上重来」，入口必须一步可达；菜单项无法显示在途状态 |
| 「信息」按钮 | 语义是封面/技术信息切换，与取链无关；复用会破坏现有 `showInfoPanel` 状态机 |
| 底部控制行加第 8 枚 | `PlayerControls.kt:326` 已注明 compact 下第 8 枚被裁切，手机端实测不可达 |
| 播放出错自动重解析 | 只在 `onPlayerError` 触发，试听版是**正常播完 / 正常过渡**的，不会进入该路径 |

### 4.2 统一重解析编排 `FullSongResolver`

新增纯逻辑件 `backend/network/FullSongResolver.kt`，搜索、解析、排除集合全部通过 lambda 注入，
便于不打网络单测。职责：**在给定会话内，按策略顺序找一条未被拒绝的可播直链**。

**会话与输入 / 输出**

```kotlin
/** 逻辑歌曲 = 归一化 title|artist；跨替换产物保持不变 */
data class ReloadSession(
    val logicalKey: String,
    val rejectedUrls: MutableSet<String>,
    val rejectedIds: MutableSet<String>,
    val autoAttempts: Int = 0
)
data class Request(
    val song: Song,
    val quality: Int,
    val session: ReloadSession,
    val preferLocal: Boolean = false,   // 重载/自动均跳过已下载本地文件
    val maxCandidates: Int = 3
)
data class Result(val song: Song, val playUrl: String, val strategy: Strategy, val actualQuality: Int)
enum class Strategy { FORCE_REFRESH, SAME_SOURCE, CROSS_SOURCE }
```

**策略顺序（每一层都先过指纹闸门）**

1. `FORCE_REFRESH`：原曲 `resolvePlayUrlDetailed(song, quality, forceRefresh=true, rejectedUrls=session.rejectedUrls)`；
   若返回 URL 指纹在集合中 ⇒ 视为未命中，继续下一层。
2. `SAME_SOURCE`：同源 `CandidatePicker.pick()`，`excludeIds = session.rejectedIds + song.id`；
   对候选解析结果同样做指纹闸门，命中已拒 URL 则继续下一个候选。
3. `CROSS_SOURCE`：跨源重搜；沿用 `titleMatches` 严格闸门与同歌手优先，结果同样过指纹闸门。
4. 全失败 ⇒ 返回 null，调用方提示并结束本次尝试。

**实测修订（V1.6，v2.39.42 同版本内第 2、3 轮）——以下口径覆盖上面第 2、3 条**

- 每条候选（含第 1 条原曲强刷）放行前实测真实时长；≤60s 视为同一首试听版，丢弃并继续下一个候选 / 下一个源。
  ⛔ 不做「只取第一个候选」——实测发现第一个候选是试听版时整层直接结束，后面的源根本轮不到。
- 所有者定稿规则：**同源优先，同源没有才扩展多源；两层各自按「扩展重解析范围」开关二选一**：
  关 = 关键词「歌名 + 歌手」只收同名同歌手；开 = 仅按歌名搜，收歌手未标注 / 与原歌手一致、标题全等或
  白名单版本后缀（live / 现场版 …）。live / 歌手「-」/ 同歌手同名不做优先级排序，先找到可用者即用。
- `Strategy` 增补 `EXTENDED`：命中的不是「同名同歌手」时标为扩展范围，仅用于提示文案。

⚠️ 替换产物是另一首歌（`song.id` / `networkSource` 可能已变），**会话 key 必须仍用最初触发时的逻辑歌曲**，
否则下一次点击会新建空集合，重新拿到同一条试听直链。

**与现有链的关系**

- **编排层放在应用级 `ShortTrackReplacementCoordinator`**（`player/ShortTrackReplacementCoordinator.kt`，由 `NasMusicApp` 持有）：
  手动与自动都调它的 `reload(song, index, mode)`，由它统一做会话、调 `FullSongResolver`、校验代次/队列、应用结果。
  `PlayerViewModel.reloadCurrentSong()` 只是 UI 委托，不承载编排。
- 自动链路**不经过 PlayerViewModel**：`PlayerManager.onShortTrackDetected(...)` → coordinator →
  resolver → `PlayerManager.updateStreamUrl/replayAt` 或 `playQueue`；无 UI 启动也生效。
- 协调器复用既有的「代次 + 队列 id 校验」口径（抽成 coordinator 内部函数），
  但**不改动 `resolveAndPlayByIndex()` 的切歌 / 出错语义**，也不复制解析链。
- 错误路径的 `tryReplaceByReSearch()` 与 `ReplaceChain` / `lastReplacedSongId` 不动；
  重载路径使用自己的会话与上限，**不读写 `lastReplacedSongId`**（否则第二次手动点击会被「已是替换产物」挡住）。
- 应用结果分两种，不要一律 `playQueue`：
  - **S0 同曲新链接**：`playerManager.updateStreamUrl(index, url)` + `playerManager.replayAt(index, autoPlay = wasPlaying)`；
    需要给 `replayAt` 增加 `autoPlay: Boolean = true` 参数（默认保持现有行为），否则暂停态点重解析会被强制播放。
  - **S1 / S2 替换曲**：沿用 `playerManager.playQueue(updatedQueue, index)`（Song 的 id / 来源已变，必须整项替换）。
- 两种回写都必须先做「代次 + 队列 id/逻辑键」校验（C32 / N01 口径）。
- `preferLocal=false` 要**同时关掉** `NetworkPlaybackResolver.decide()` 的「该档已下载」与「失败回退任意本地档」两个分支；
  否则线上解析失败会静默回退到本地试听版，UI 还会误报「已切换」。成功提示只允许在 `fromLocal=false` 时出现。
- ⛔ 不写回收藏 / 下载库；替换只作用于当前播放队列（沿用既有 R8 口径）。

### 4.3 自动短曲判定（可做，但必须设上限）

**判据（全部满足才触发）**

| 条件 | 值 / 说明 |
|---|---|
| 开关 | `autoReplaceShortTrack == true`（默认 false） |
| 歌曲类型 | `isNetworkSong == true`，`networkSource != "weather"`，排除本地 / NAS |
| 播放器状态 | `STATE_READY`，且 `player.duration > 0`；**直接读 ExoPlayer**，不读 `PlayerManager.duration` |
| 用户意图 | `wantsToPlay == true`；暂停中不自动换链，避免打断「只想听一眼」的操作 |
| 实际时长 | `player.duration <= SHORT_TRACK_THRESHOLD_MS`（`60_000L`） |
| 元数据反证 | 若 `Song.durationMs in 1..SHORT_TRACK_THRESHOLD_MS` ⇒ **不替换**（这是本来就短的歌，不是试听版） |
| 过渡态 | 不在 `crossfadeController.isFading()` / `pendingShortFade` 窗口 |
| 重试上限 | 同一逻辑歌曲自动替换最多 2 次；手动点击不计入自动次数 |

**触发时机与体验**

- 在 `PlayerManager` 新增短曲观察回调 `onShortTrackDetected(song, index, actualDurationMs, transitionToken)`，
  在 `STATE_READY` 与 1Hz 轮询里各判一次（同一播放尝试内只发一次）。
- `ShortTrackReplacementCoordinator` 收到回调后：按 `transitionToken` 去重 → 把当前 URL 指纹写入会话 →
  暂停当前播放（避免试听音频继续出声）→ 调 `reload(..., mode = AUTO_SHORT)`。成功则播放新链接；失败则恢复原播放并提示一次。
- 查找期间 coordinator 置 `ReloadUiState.Finding`，`MainViewModel` 转成 `autoReloadMessage`，
  由顶部提示条显示「正在查找完整版本…」；具体组件与清空时机见 §4.7。
- 自动次数记在**逻辑歌曲会话**上，不按 `song.id + resolveGeneration` 记——替换后 id 和代次都会变，
  按它们记会让上限失效、变成无限重试。
- ⛔ 不对直播流（duration=0 / 未知）、本地文件替换；⛔ 不做无限「直到找到」——
  上游可能一直返回同一试听资源，2 次换链仍短就停手，交给手动按钮。

**已知限制（需在实现时写清）**

1. **超过 60 秒的截断版仍不会被识别**：阈值为 `SHORT_TRACK_THRESHOLD_MS = 60_000L`，覆盖 1 分钟内试听版；
   若上游出现 90 秒截断，需要单独评估阈值，不要直接放大（会误伤真实短曲）。
2. **时长未知（`C.TIME_UNSET`）的试听文件无法在播放中段判定**：只能等它结束，而单曲结束走的是
   `onMediaItemTransition`，无法与正常过渡区分；本期不做「提前结束反推」，记为限制。
3. **无 UI 播放（Android Auto / 蓝牙唤起）**：已把自动编排放到应用级 `ShortTrackReplacementCoordinator`，
   不依赖 `PlayerViewModel`；仍需保证 coordinator 在 `NasMusicApp.onCreate` 完成注入，早于 `PlaybackService` 的首个短曲回调。

**为什么不做「解析阶段预判」**

Meting 搜索结果没有时长字段；HTTP `Range` 探测只能拿 Content-Type（现有 `PlayabilityProbe` 就是这么做的），
拿不到可靠时长；网易/Jamendo 虽有 `durationMs`，但只覆盖部分源，拿它当统一判据会漏掉最常出问题的 Meting。
所以采用**播放后 1 秒内由播放器裁决**的方案：代价是最多约 1 秒试听声，换来判据准确和不额外打网络。

### 4.4 设置开关

- 新增 `AppSettings.autoReplaceShortTrack: Boolean = false`（**必须带默认值**，Gson 前向兼容）。
- DataStore 键 `settings_auto_replace_short_track`；`AppPreferences.appSettings` 组装时读取（默认 false），setter 写入；
  **`importBackupData()` 必须补一行** `prefs[keyAutoReplaceShortTrack] = settings.autoReplaceShortTrack`，否则备份恢复丢设置。
- 在 `NasMusicApp.applicationScope` 中 collect `appSettings.map { it.autoReplaceShortTrack }` 并写入
  `playerManager.autoReplaceShortTrack`（volatile 字段）；比 `PlayerViewModel.init` 更可靠，覆盖无 UI 启动场景。
- UI 放在 `PlayerSettingsSection` 卡①「播放行为」，`SettingSwitch` 紧随「自动播放下一首」之后：
  - 标签 `settings_auto_replace_short_track`
  - 说明 `settings_auto_replace_short_track_desc`：强调「仅对网络歌曲、实际时长不超过 60 秒时自动换链，默认关闭」。
- `values/strings.xml` 与 `values-en/strings.xml` 同步新增；开关名与按钮名分属不同语义，不复用同一字符串。
- 新增设置项会进入 `SettingsGroupCoverageTest` / `SettingsSectionWiringGateTest` 的覆盖范围，
  P1/P2 落地时同步这些门禁的期望值，不要只加 UI 不加 wiring。

### 4.5 试听 URL 去重（需求④的落地）

**指纹定义**：新增 `backend/network/PlayUrlFingerprint.kt`（纯函数，可单测）。

- 输入 URL → `scheme + host(lowercase) + path` + **保留所有查询参数，只剔除已知易变键**
  （`t` / `ts` / `timestamp` / `sign` / `token` / `expires` 等）。
  ⛔ 不要写成「只保留 br / id 的白名单」——某些 CDN 把真实对象 id 放在别的参数里，白名单会把不同文件折叠成同一指纹。
- 解析失败返回 null（不参与去重，按可播处理，保守方向与 `PlayabilityProbe.UNKNOWN` 一致）。
- 同一指纹视为同一资源，即使来自不同 Meting 端点或换了签名参数。

**会话存储**：新增 `backend/network/RejectedPlayUrlStore.kt`，进程内单例（由 `NasMusicApp` 持有）。

- key：**逻辑歌曲** `ArtistSplitter.normalizeKey(title) + "|" + ArtistSplitter.normalizeKey(artist)`。
  不是 `networkSource:networkId`——替换后 id 会变，按 id 记等于每次重置。
  ⚠️ 全仓另有 3 份同名 `normalizeKey`（`SearchAggregator.kt:547`、`SharedSearchService.kt:162`、
  `PlaylistFileFormat.kt:136`），**必须用 `ArtistSplitter`（`util/ArtistSplitter.kt:60`）**，别混。
- value：线程安全的 `LinkedHashSet<String>` 指纹 + 已试候选 id + 自动次数 + 最后写入时间；
  上限 64 首 × 8 指纹、LRU 淘汰、TTL 30 分钟（`ConcurrentHashMap` + `synchronized` 保护值对象）。
- ⛔ 不落 DataStore / Room：直链本身有时效，持久化会让几天后的正常链接被永久黑名单；
  进程重启即清空是可接受且更安全的默认。
- 手动重载成功拿到完整版后，**保留**已拒指纹（同一次会话内不再回头试），不主动清空。
- 标题+歌手相同的不同版本（live / remix）会共享会话；这是有意的取舍，避免替换后断链，代价是可能少试一个候选。

**种子与缓存清理**

- `reloadCurrentSong()` 进入时先把**当前队列项 `streamUrl`** 的指纹写入会话，再做 S0；
  否则第一次强刷返回原链接会被当成「新结果」。
- 写入黑名单时同步调用新增的 `NetworkMusicManager.invalidatePlayUrl(song, url)`：
  删除 `playUrlCache` 中该歌所有档位里指纹命中的条目；否则普通播放仍会从缓存捞回试听直链。
- `resolvePlayUrlInternal()` 在**读缓存**与**写缓存**两处都过指纹闸门：命中则移除、当 miss 处理，不写 `deadProbeCache`。

**接入点**

1. `NetworkMusicService` 新增**独立命名**的默认方法 `resolvePlayUrlDetailedWithExclusions(song, quality, rejectedUrls)`，
   默认实现委托老方法（其他源零改动）；**老方法 `resolvePlayUrlDetailed(song, quality)` 签名原样保留**。
   ⛔ 不要给接口老方法加参数——**override 的签名必须与被覆盖方法完全一致**，加了参数
   `MetingApiService.kt:506` 的 `override suspend fun resolvePlayUrlDetailed(song, quality)` 直接编译不过
   （does not override）；另起名同时保住 §八「既有解析链可原样工作」的回滚承诺。
   `MetingApiService` 覆盖新方法，与老方法共用一个私有
   `resolveDetailedInternal(song, quality, rejectedUrls)`，避免复制端点链。
2. `MetingApiService` 的三条放行路径都要过指纹闸门：洛雪增强（`:519`）、`song.streamUrl` 兜底（`:522`）、
   端点取链（`:566`）。端点取链在 `PlayUrlFetch.Found` 后**先查指纹、再跑 probe**（省 3s 探测）；
   命中已拒 ⇒ 记 miss 并 `continue` 到下一个端点/档位，⛔ 不能提前 return。
   全部结果都是「已拒」时返回 `ResolveResult.failure(quality, probedDead = false)`，⛔ 不能把它们钉成 DEAD。
3. `NetworkMusicManager` 同样**用新方法名**：`resolvePlayUrlDetailedWithExclusions(song, quality, forceRefresh, rejectedUrls)`；
   老方法 `resolvePlayUrlDetailed(song, quality, forceRefresh = false)`（`:268`）原样保留、委托新方法传空排除集。
   ⛔ 不要给老方法加带默认值的同名参数：该方法带 `forceRefresh = false` 默认值，且全仓有 60+ 处 2 参调用
   （`NasMusicApp.kt:757`、`MainViewModel.kt:5033`、`PlayerViewModel.kt:519`、`PlaybackService.kt:1280`，
   以及 `PlayUrlCacheKeyTest` / `NetworkDeadProbeCacheTest` / `PlayUrlCacheInvalidateTest` 等测试），
   新旧重载并存会让「哪些调用点带排除集」不可读，排除集可能被静默丢弃。
   排除集只在**私有** `resolvePlayUrlInternal(song, quality, forceRefresh, preserveOldUrl, rejectedUrls)`
   （`:337`）上加参数——私有函数改签名不波及任何外部调用点；缓存读写闸门见上。
4. `CandidatePicker` 同样**用新方法名**：`pickExcluding(title, artist, excludeIds, rejectedUrls)`，
   在候选过滤与解析结果处各判一次；旧方法 `pick(title, artist, excludeId)`（`:27`）保留并委托新方法
   （`excludeIds = setOf(excludeId)`）。⛔ 不要给 `pick` 加带默认值的同名参数：`excludeId` 是必填参数，
   新旧重载并存时既有的 3 参调用（生产 2 处 `NetworkMusicManager.kt:700/728` + `CandidatePickerTest` 10 余处）
   会落到「不带排除集」那个重载上 ⇒ 排除集被静默忽略，正是 T8 要拦的失败模式。
5. `FullSongResolver` 把会话集合串起三层策略；每层新拒的 URL / id 即时回写会话。

**为什么不能只靠 `forceRefresh`**：`forceRefresh` 只删缓存和负面判定，同一个 `networkId + 端点 + 档位`
仍然会解析出同一条试听直链；实测痛点「重新播放还是 40 秒」正是这个机制造成的。

**日志**：新增拒绝日志只打 host + path 摘要或指纹前 8 位，⛔ 不打完整带签名的 URL（既有代码有打完整 URL 的点，别扩大）。

### 4.6 状态与失败处理

| 场景 | 行为 |
|---|---|
| 手动点击 → S0 同曲新链接 | `updateStreamUrl` + `replayAt(autoPlay = wasPlaying)`；提示「已切换新解析结果」 |
| 手动点击 → S1/S2 替换曲 | 整项替换 + `playQueue(updatedQueue, index)`；提示里带新歌名/来源 |
| 换到的仍是 ≤60s | 提示「仍是短版本，可再点一次重解析」；不自动连点 |
| 自动触发 → 新链接 | 播放新链接；watcher 继续观察，仍短则计数 +1 |
| 自动 2 次仍短 | 保留当前播放，提示一次，本会话不再自动尝试 |
| 暂停中 | 不自动触发；手动点击保持暂停态（`replayAt(autoPlay=false)`） |
| 期间用户切歌 / 点下一首 | 代次变化 ⇒ 丢弃在途结果；回写前仍做队列 id/逻辑键校验 |
| 被拒 URL 又从缓存/别处返回 | 缓存读写闸门拦下，不进入播放 |
| 下载过的歌曲 | 普通播放仍优先本地；重载/自动路径 `preferLocal=false`，本地分支与本地兜底都跳过 |
| 替换产物后再点重解析 | 逻辑会话 key 不变，已拒集合继续累积；不因 `song.id` 变化而重置 |
| 自动开始查找 | 顶部中性提示条显示「正在查找完整版本…」，不抢焦点、不改变播放页布局 |
| 自动查找结束 | 提示条清除（不早于出现后 800ms）；一次性结果通知经 `connectMessage` 显示（成功可选、失败必显），不走红色 `errorMessage` |

### 4.7 自动查找的进行中提示条

- **复用方式**：把 `MainActivity.kt:484-505` 的中性顶部提示条抽成 `ui/components/TransientMessageBar.kt`
  （`Box` + `background(NasMusicColors.Surface.copy(alpha = 0.95f), RoundedCornerShape(12.dp))`、
  32/16 内边距、`FontSize.button()`、Medium、TopCenter、top 80dp），
  `connectMessage` 与新的自动查找消息共用同一个视觉组件；组件带 `containerColor` 参数，
  红色 `errorMessage` 条（`Danger.copy(alpha = 0.9f)`，仅背景色不同）也换成同一组件——
  ⛔ 抽完只删两份内联样式，不留任何一份。
- **通道**：新增 `MainViewModel.autoReloadMessage: StateFlow<String?>`，由 coordinator 的 `ReloadUiState.Finding`
  驱动：开始查找时写入 `np_auto_find_full_hint`（「正在查找完整版本…」），成功/失败/取消时立即清空。
  注入路径沿用既有口径：`NasMusicApp` 把 coordinator 暴露为 val，`PlayerViewModel` / `MainViewModel`
  按 `app as NasMusicApp` 取用（`PlayerViewModel` 已有 `nasMusicApp.*` 同款取法，`MainViewModel` 是 `AndroidViewModel(app)`）。
  ⛔ 进行中提示不复用 `connectMessage`（它 2s 自动清除，会把进行中提示提前吞掉），
  ⛔ 不复用红色 `errorMessage`（查找不是错误）；但**一次性结果通知走 `connectMessage`**（见「文案」条）。
- **时序**：进入 Finding 立即显示；终止后清除，但不早于出现后 800ms（最短可见），避免网络极快时闪一下；
  多次回调按版本号去重，后一条覆盖前一条。
- **堆叠**：`MainActivity` 顶部把 `errorMessage` / `connectMessage` / `autoReloadMessage` 放进一个
  `Column`（`spacedBy(12.dp)`），替换现状的硬编码条件位移 hack（`top = if (errorMessage != null) 140.dp else 80.dp`）；
  三条同时可见时按 error > autoReload > connect 自上而下**排序显示，不互相顶替**。
- **范围**：只在自动替换（`mode = AUTO_SHORT`）时显示；手动点击已经由按钮的「解析中…」表达，不重复弹条。
  全屏可视化 / MTV 页若已有自己的覆盖层，P2 先按「不显示」处理，避免遮挡舞台。
- **文案**：`np_auto_find_full_hint`（中/英）；提示条不参与焦点遍历，不抢 D-Pad。
  自动模式**没有现成的「成功提示」通道**（coordinator 直接操作 `PlayerManager`，不经过任何 UI 提示链）——
  成功即清除提示条，本身就是信号；需要文字时经 `connectMessage` 短提示（2s 中性，进行中提示不复用它，两者不冲突）。
  失败同样经 `connectMessage` 显示「未找到新的可播版本」；⛔ 不走红色 `errorMessage`（与 §4.6「不叠加红条」一致）。

---

## 五、改动清单

**新增文件**

- `backend/network/FullSongResolver.kt`：会话 + 三层策略编排（纯逻辑 + lambda 注入）
- `player/ShortTrackReplacementCoordinator.kt`：应用级编排（手动/自动共用；不依赖 UI）
- `backend/network/PlayUrlFingerprint.kt`：URL 指纹归一化
- `backend/network/RejectedPlayUrlStore.kt`：进程内 LRU + TTL + 逻辑歌曲会话
- `backend/network/ShortTrackPolicy.kt`：自动判据纯函数 + `SHORT_TRACK_THRESHOLD_MS = 60_000L`
- `ui/components/TransientMessageBar.kt`：从 `MainActivity` 抽出的中性顶部提示条（connect / autoReload 共用）
- `app/src/test/.../FullSongResolverTest.kt`、`PlayUrlFingerprintTest.kt`、`RejectedPlayUrlStoreTest.kt`、`ShortTrackPolicyTest.kt`

**修改文件**

- `ui/screens/NowPlayingScreen.kt`：横屏信息行加按钮；竖屏 Chip 行加入口；两处回调贯通
- `ui/components/branches/NowPlayingBranch.kt`：注入 `onReloadCurrentSong`、在途状态
- `player/PlayerManager.kt`：短曲观察回调（含 `transitionToken`）+ volatile 开关 + `replayAt(autoPlay)` 参数
- `ui/viewmodel/PlayerViewModel.kt`：`reloadCurrentSong()` 只做 UI 委托、订阅 coordinator 状态、结果提示
- `backend/network/NetworkMusicService.kt` / `MetingApiService.kt`：独立命名的排除集取链 + 三条放行路径闸门
- `backend/network/NetworkMusicManager.kt` / `CandidatePicker.kt`：参数透传、缓存读写闸门、`invalidatePlayUrl`
- `backend/download/NetworkPlaybackResolver.kt`：`preferLocal=false` 时同时跳过本地命中与本地兜底
- `data/model/AppSettings.kt`、`data/prefs/AppPreferences.kt`、`data/prefs/PlayerPrefs.kt`：新开关（含备份导入）
- `NasMusicApp.kt`：持有 `RejectedPlayUrlStore` 与 `ShortTrackReplacementCoordinator`；`applicationScope` 注入自动开关并接线短曲回调；
  `NasMusicApp.kt:757` 的 `networkDetailed = { song, q -> networkMusicManager.resolvePlayUrlDetailed(song, q) }`
  是 `PlaybackService` 的无 UI 内置解析器注册点——自动链路走 coordinator 不走它，
  将来若要让无 UI 路径也带排除集，这里要接到新方法名
- `ui/MainActivity.kt` / `ui/viewmodel/MainViewModel.kt`：`autoReloadMessage` 通道 + 顶部提示条堆叠
- `ui/screens/settings/PlayerSettingsSection.kt`、`SettingsScreen.kt`、`ui/components/branches/SettingsBranch.kt`、`MainViewModel.kt`：UI 与动作链路
- `values/strings.xml`、`values-en/strings.xml`：按钮 / 开关 / 提示文案

**明确不改**

- 不新增 Room 表、不改备份文件结构（只多一个带默认值的 Gson 字段）、不动收藏与下载库。
- 不改 `resolveAndPlayByIndex()` 的切歌语义；不引入第二个「解析并播放」实现。
- 错误路径的 `ReplaceChain` / `lastReplacedSongId` 不动；重载路径不读写它。
- 实现阶段再按项目规则升版本号并同步 CHANGELOG / technical-overview；**本方案阶段不升号**。

---

## 六、验收与门禁

| 编号 | 断言 |
|---|---|
| T1 | `ShortTrackPolicy`：实际 60_000ms 触发、60_001ms 不触发、0 / 负数 / 未知不触发；开关关 / 暂停 / 电台 / 本地一律不触发 |
| T2 | 元数据 `Song.durationMs=30_000` 而实际 40_000 ⇒ **不替换**；元数据 0 或 200_000 而实际 40_000 ⇒ 替换；实际 60_000 / 60_001 边界同上 |
| T3 | 同一逻辑歌曲自动替换最多 2 次；替换后 `song.id` / `resolveGeneration` 变化不会重置计数 |
| T4 | 指纹：同 host/path、易变 query 不同 ⇒ 同指纹；未知稳定参数不同 ⇒ 不同指纹；`br` 不同 ⇒ 不同指纹；非法 URL 返回 null |
| T5 | 当前 URL 在进入 S0 前已写入会话；S0 返回同一指纹时被拦下，继续 S1 |
| T6 | 已拒 URL 在 `MetingApiService` 命中后继续下一个端点/档位，不提前 return；全部被拒时 `probedDead=false` |
| T7 | 被拒 URL 不写入 `playUrlCache`；已存在的缓存条目被 `invalidatePlayUrl` 删除；不写 `deadProbeCache` |
| T8 | `CandidatePicker` 的 `excludeIds` 与 `rejectedUrls` 同时生效；同名不同 id 但同一试听指纹被跳过 |
| T9 | `FullSongResolver` 策略顺序严格 S0 → S1 → S2；上一层成功不跑下一层；全失败返回 null |
| T10 | 手动重载期间队列被改 / 用户切歌 ⇒ 代次或 id 校验丢弃回写；替换产物后再点重解析会话不重置 |
| T11 | S0 走 `updateStreamUrl + replayAt(autoPlay=wasPlaying)`；S1/S2 走整项替换；暂停态不被强制播放 |
| T12 | `preferLocal=false` 时本地命中与本地兜底都不生效；成功提示只在 `fromLocal=false` 出现 |
| T13 | 设置开关默认 false；旧备份 JSON 缺字段可反序列化；`importBackupData` 能恢复该开关；中英文文案齐全 |
| T14 | 无 UI 启动路径（Service-only / Android Auto）能完成一次自动替换；coordinator 注入晚于短曲回调时不崩溃、事件可重试 |
| T15 | 自动查找开始即显示 `np_auto_find_full_hint`；终止后清除且不早于出现后 800ms；一次性失败通知走 `connectMessage` 不走红色 `errorMessage`；提示条不参与焦点遍历 |

**回归必跑**：`MetingResolveTest`、`PlayabilityProbeTest`、`PlayerDeadProbeResolveGateTest`、
`CandidatePickerTest`、`ReplaceChainWiringGateTest`、`SettingsSectionWiringGateTest`、`SettingsGroupCoverageTest`（七类均已核实存在）。

**门禁连带影响（源码字符串门禁，改动前先看）**：`PlayerDeadProbeResolveGateTest` 的 G3 用**字面量**断言
`resolvePlayUrlDetailed(candidate, quality, forceRefresh = true)`（`PlayerDeadProbeResolveGateTest.kt:79`），
它的「破坏样本」也按同一字面量做替换（`:137-140`）。
若把 `resolveSameSourceReplacement`（`NetworkMusicManager.kt:699`）里的这行改成新方法名，
G3 直接判红，且破坏样本自证同时失效（"破坏样本没改动到源码文本"）。
⇒ 二选一：**保持该行调用文本形态不变**（排除集另走参数通道），或**同步改 G3 的两处字面量与破坏样本**；
改断言要落到语句级。
新增 UI 门禁若做源码字符串扫描，断言要落到**语句级**（例如按钮 `onClick` 的那行），
⛔ 不用全文否定式断言——注释里出现同名字符串会自伤。

---

## 七、风险与取舍

1. **最多 1 秒试听声**：自动模式是「先听到再判定」，无法零试听；要零试听必须上游提供时长字段，当前 Meting 端点没有。
2. **超过 60 秒的截断版漏判**：阈值已按所有者裁定改为 60 秒，覆盖 1 分钟内试听版；更长的截断版需要单独评估，⛔ 不要随手放大阈值。
3. **本来就短的歌被误换**：用 `Song.durationMs` 做反证（1–60s 直接不换）；Meting 元数据为 0，仍可能对真实短曲尝试 2 次后放弃。
4. **一次点击不等于一定完整**：只保证换到「未被拒的新链接」；完整与否由播放器裁决，仍短需再点。这是能力边界，不是缺陷。
5. **替换后 id 变化**：会话按逻辑歌曲记，不按 id；否则黑名单/计数会在替换后重置。
6. **请求放大**：一次重载最坏是「原曲强刷（端点×档位）+ 3 候选 + 跨源」；靠黑名单、自动 2 次上限、候选上限 3 与既有 12s 预算收敛。
7. **黑名单误伤**：`host+path+稳定参数` 仍可能把同路径不同质量误判；用保留全部未知参数、TTL 30 分钟、进程内不持久化降低影响。
8. **缓存污染**：被拒 URL 若留在 `playUrlCache`，普通播放仍会拿到试听版；T7 必须锁住。
9. **与交叉淡入淡出冲突**：短曲触发时若正处于淡入淡出/短淡入窗口，先跳过检测，避免两处同时改播放器状态。
10. **coordinator 注入时序**：自动链路已应用级化，但必须保证 coordinator 在 `NasMusicApp.onCreate` 完成注入；否则 `PlaybackService` 先收到短曲回调时会丢事件。
11. **替换版本可能不同**：同源候选是「同曲不同版本」，跨源可能是不同演唱者；只在用户开自动或主动点击时发生，提示要写清。
12. **提示条堆叠**：错误 / 连接 / 自动查找三条消息可能同时出现；必须走一个 `Column` 统一排布，⛔ 不各自写死 top padding。
13. **全屏场景遮挡**：可视化 / MTV 页有自己的覆盖层，自动查找提示条 P2 默认不显示；后续若要显示，需走各自的舞台层。

---

## 八、分阶段落地与回滚

- **P1（手动）**：§4.1 + §4.2 + §4.5 的指纹/会话/缓存清理 + 按钮接线；**应用级 coordinator 与 `FullSongResolver` 在本阶段落地**
  （手动的在途态 `ReloadUiState` 与统一回写也要它）；自动开关与短曲 watcher 不出现。
  验收：入口可用、重复点击不拿回同一链接、暂停态不被强制播放。
- **P2（自动）**：§4.3 + §4.4 + §4.7；在 P1 的 coordinator 上接入短曲 watcher、开关（默认关）与 `autoReloadMessage` 提示条。
  验收：T1–T3、T11、T15，并用无 UI 启动路径（Service-only / Android Auto）做一次短曲替换冒烟。
- **回滚**：开关关闭即回到现状（P2 全链路不生效）；P1 按钮可用 `currentSong.isNetworkSong` 条件隐藏。
  若发现缓存污染，删掉 `RejectedPlayUrlStore` 注入即可，新增参数全部带默认值，既有解析链可原样工作。

---

## 九、审阅修订记录（v1.0 → v1.3）

| 原稿问题 | 修订 |
|---|---|
| 把 `PlayerManager.duration` 当成实际时长真相源 | 改为在 `STATE_READY` 直接读 `player.duration`；`_duration` 会被 `Song.durationMs` 预填（`PlayerManager.kt:987/1034/1069/1336/1380/1592`） |
| 说按钮「enabled=false」 | `FocusableSurface` 无 `enabled` 参数；改为 `onClick` 首行短路 + 视觉态，不动共享组件 |
| 黑名单按 `networkId` 记 | 改为按逻辑歌曲（归一化 title+artist）记；替换后 `song.id` 变化不再重置 |
| 自动计数按 `song.id + resolveGeneration` | 改为会话级 `autoAttempts`；替换会同时改 id 与代次，原方案会无限重试 |
| 手动重载成功即提示「已换到完整版本」 | 改为「已切换新解析结果」；完整与否由播放器裁决，仍短再点 |
| 统一用 `playQueue` 回写 | S0 改 `updateStreamUrl + replayAt(autoPlay)`；S1/S2 才整项替换；`replayAt` 需补 `autoPlay` 参数 |
| `preferLocal=false` 只跳过本地命中 | 明确同时跳过「失败回退任意本地档」，否则会静默播回本地试听版并误报成功 |
| 关键路径只覆盖端点取链 | 补洛雪增强、`song.streamUrl` 兜底两条放行路径的指纹闸门；全被拒时不得 `probedDead=true` |
| 未提缓存清理 | 新增 `invalidatePlayUrl`，并在缓存读写两处设闸门 |
| 未提设置备份 | `importBackupData()` 必须显式写新键；自动开关改由 `NasMusicApp.applicationScope` 注入 |
| 未提无 UI 场景 | 自动编排上移到应用级 `ShortTrackReplacementCoordinator`，不依赖 `PlayerViewModel`；补 T14 无 UI 冒烟 |
| v1.1 的 50 秒阈值 | 按所有者裁定改为 60 秒（`SHORT_TRACK_THRESHOLD_MS = 60_000L`），文案、T1/T2、风险同步 |
| 自动编排仍挂在 `PlayerViewModel` | 上移到应用级 coordinator；`PlayerViewModel` 只做 UI 委托与状态暴露 |
| 自动查找过程用户无感知 | 新增 `ReloadUiState.Finding → autoReloadMessage → TransientMessageBar` 中性提示条；最短 800ms、结束即清、不抢焦点 |
| 提示条写成「`Surface(0.95)`」、top padding 说「各自写死」 | 按源码修正：实际是 `Box` + `background(Surface.copy(alpha = 0.95f))`，connectMessage 的 top 是条件位移 80/140dp（现状 hack，正好佐证 Column 方案） |
| 「成功可用现有成功提示」 | 自动路径 coordinator 直接操作 `PlayerManager`，无 UI 成功提示通道；改为成功即清条、可选经 `connectMessage` 短提示，失败同样走 `connectMessage` |
| §八 P1 不含 coordinator、P2 又「+ 应用级 coordinator」 | 手动路径 §4.2 也要 coordinator（在途态/统一回写），改为主线在 P1 落地，P2 只接自动 watcher |
| T15「立即清除」与「最短可见 800ms」并存 | 措辞改为「终止后清除且不早于出现后 800ms」 |
| 未写 coordinator → 两个 ViewModel 的注入路径 | 补 `app as NasMusicApp` 取用口径（与 `PlayerViewModel` 既有取法一致） |
| §4.5 接入点 1 说「同名默认参数重载会造成两参数调用歧义」 | 真正的编译阻断是 **override 签名必须与被覆盖方法完全一致**：给接口 `resolvePlayUrlDetailed(song, quality)` 加参数会让 `MetingApiService.kt:506` 的 override 编译不过（does not override）；改为新方法名 + 老签名原样保留 |
| §4.5 接入点 3 要给 `NetworkMusicManager.resolvePlayUrlDetailed()` 加参数 | 该方法带 `forceRefresh = false` 默认值且全仓 60+ 处 2 参调用，新旧重载并存会让排除集被静默丢弃；改为 manager 也用新方法名 `resolvePlayUrlDetailedWithExclusions`，老方法委托，排除集只加在私有 `resolvePlayUrlInternal` 上 |
| §4.5 接入点 4 要给 `CandidatePicker.pick()` 加带默认值的参数 | `excludeId` 是必填参数，新旧重载并存时既有 3 参调用（生产 2 + 测试 10 余）会落到不带排除集的重载 ⇒ 排除集静默忽略，正是 T8 要拦的失败模式；改为新方法名 `pickExcluding` |
| 未评估 `PlayerDeadProbeResolveGateTest` 的连带影响 | 该门禁按字面量断言 `resolvePlayUrlDetailed(candidate, quality, forceRefresh = true)`（`:79`，破坏样本 `:137-140`）；改 `resolveSameSourceReplacement` 的调用形态会直接判红并让破坏样本自证失效，已写进 §六 |
| 未提示同名 `normalizeKey` 有多份实现 | 全仓 4 份（SearchAggregator / SharedSearchService / PlaylistFileFormat / ArtistSplitter）；会话 key 必须用 `ArtistSplitter`（`util/ArtistSplitter.kt:60`） |

### 版本记录

- **V1.6（2026-12-06）**：实测修订——候选逐条实测真实时长；同源 / 多源两层按「扩展重解析范围」开关二选一
  （关只收同名同歌手，开扩展收 live / 歌手「-」等，不做优先级排序）；独立扩展层删除，`Strategy` 增补 `EXTENDED`；
  协调器改在主线程执行；手动 / 自动结果提示统一走中性通道。已并入 v2.39.42，不升版本号。
- **V1.5（2026-12-06）**：终审修订——接口改造统一改为「新方法名 + 老签名原样保留」（真实原因：override 签名一致）、补 manager / CandidatePicker 的调用点影响面、补 `PlayerDeadProbeResolveGateTest` 字面量门禁的连带影响、补同名 `normalizeKey` 警示；未改源码。
- **V1.4（2026-12-06）**：复审修订——提示条组件与现状事实按源码修正（Box + background、条件位移 hack）、成功/失败通知出口明确走 `connectMessage`、coordinator 改为 P1 落地、T15 与注入路径措辞修正；未改源码。
- **V1.3（2026-12-06）**：新增自动查找进行中提示条（复用中性顶部横幅，最短 800ms）；方案阶段，未改源码、未升版本号。
- **V1.2（2026-12-06）**：阈值改为 60 秒；自动编排上移到应用级 coordinator，补无 UI 验收；方案阶段，未改源码、未升版本号。
- **V1.1（2026-12-06）**：按 `main` 工作树复核修订 11 项。
- **V1.0（2026-12-06）**：初版，四项设计结论。
