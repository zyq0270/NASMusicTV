# 音量平衡（目标响度归一）开发方案

> **状态**：方案 v1.6 —— **Q1–Q8 全部已裁决（2026-12-25）**；本文只定方案，**未写任何代码**
> **版本**：v1.6 —— 2026-12-25：补充「版本号提升计划」（实施阶段 5 将 `app/build.gradle.kts` 升 `2.40.6 → 2.40.7` / `versionCode 246 → 247`，同步 `CHANGELOG.md` `[v2.40.7]` 与 `technical-overview.md` §10.490；本次方案回填**不动**版本号；§〇 / §六阶段 5 / §七 / §十） · v1.5 —— 2026-12-25：Q5–Q8 裁决回填（Q7：播放页不增加控件、仅设置页开关 + 拉杆且开关打开即自动生效；Q5 按推荐 A：K 加权 30 s 抽样 LUFS + 峰值；Q6 按推荐：主播放器 + 跨淡副播放器、MV 不纳入；Q8 按推荐：默认 OFF） · v1.4 —— 2026-12-25：Q4 裁决回填（无标签曲目＝开播按需抽样 L2：抽样期间原声播放、测得参数后瞬时平滑切换并写缓存、缓存上限 5000 首 FIFO 淘汰；不做全库后台扫描与网络流抽样；删 `volume_balance_auto_analyze`） · v1.3 —— 2026-12-25：Q2 裁决回填（主刻度改「目标响度 LUFS 整数档」-23…-12、默认 -16、步进 1 + 预设芯片；百分比仅派生显示/迁移换算） · v1.2 —— 2026-12-25：Q3 裁决回填（允许扩大、调到目标值；取消 +6 dB 小帽、增益范围对称 ±24 dB；削波由末端前视峰值限幅器保护） · v1.1 —— 2026-12-25：Q1 裁决回填（合并为单一「音量平衡」+ 旧开关迁移 + 删旧入口） · v1.0 —— 2026-12-25：初稿
> **日期**：2026-12-25
> **触发**：所有者需求：
> 1. 做音量平衡：设定一个基础音乐音量值（可用百分比），声音大的音乐和声音小的音乐，都扩大或缩小到这个设定值；
> 2. 在设置页、播放页，增加「音量平衡」开关 + 音量值拉杆（右侧显示数值）；
> 3. 同步增加哪些必须的功能与设置项。
> **基准代码**：`main` @ `9af4b0f`（2026-12-25）。本文「文件:行号」均按这份代码核对。
> **兼容基线**：API 22（Android 5.1）及以上电视 / 手机（所有者 2026-11-16 裁决）。

---

## 〇、结论摘要（先看这段）

1. 本功能 = **目标响度归一（target loudness normalization）**：给每首歌算一个「响度」（LUFS），
   播放时施加 `增益(dB) = 目标响度 − 该曲响度`（限幅后转线性倍数），
   使**大声音乐被衰减、小声音乐被提升**到同一个目标响度（目标由 LUFS 档位设定，§4.1）。
2. **仓库里已有一半底座，不要另起炉灶**：
   - 响度标签读取已有：`backend/local/ReplayGainTagReader.kt`（ID3v2.3/2.4 TXXX、FLAC/Ogg Vorbis comments；
     `REPLAYGAIN_*` 与 `R128_*`——R128 已按 +5 dB 换算到 ReplayGain 口径）；
   - 逐曲派生数据持久化先例已有：`RoadmapPreferences.replayGainMapFlow()`（DataStore JSON map，
     键 = `SongKeys.stableKey(song, SongSourceIdentity)`）；
   - 「响度归一」开关（`settings_replay_gain`）已在设置页 PLAYBACK 分区；
   - 自定义 Media3 `AudioProcessor` 先例已有：`player/SpectralMaskProcessor.kt`（装在 `DefaultAudioSink` 处理器链上）。
3. **关键缺口（需求 3 的核心答案）**：
   - `ExoPlayer.volume` 只能 `0..1`，且全仓**唯一**写者是 `ReplayGainController`
     （`ReplayGainGateTest` 硬门禁）⇒ **衰减**可走音量，**扩大（>0 dB）必须走 `AudioProcessor` 增益**：
     新建 `BalanceGainProcessor`，装进**主播放器 + 跨淡副播放器**两条 sink 链（后者现在用默认 sink，不带任何处理器）。
   - 标签只覆盖带标签的曲目（NAS/网络曲目多数没有）⇒ 需要**自测响度**（本地抽样解码 + K 加权 LUFS + 峰值）
     与缓存；**Q4 已裁决（2026-12-25）：无标签曲目开播时按需抽样** —— 测量期间该曲**按原声（0 dB）播放**，
     测得参数后**即时平滑切到平衡增益**（不重播、不 seek），并写入缓存（下次播放直接命中、不再抽样）；
     缓存上限 `LOUDNESS_CACHE_MAX = 5000` 首、**FIFO 淘汰**（`addedAt` 最旧先删，重播不刷新）；
     不可读/不可测（网络流等）保持原声 0 dB。
   - 必须同步配：**末端前视峰值限幅器**（Q3 已裁决：允许扩大、调到目标值 ⇒ 增益不按峰值截断，靠限幅保不削波）、
     把既有「响度归一」（ReplayGain 标签路径）**并入同一功能并迁移旧开关**（Q1 已裁决）、
     与「应用内音量」「系统音量」的**命名区分**、备份导入导出字段、中英双语文案、设置页既有门禁适配（Q7 已裁决：播放页不加控件）。
4. **UI 仓库里没有现成 Material Slider**（`PlayerSettingsSection.kt:150` 注释明确倾向离散芯片）⇒
   按需求做**自定义拉杆组件**：TV 单焦点 + `onPreviewKeyEvent` 左右键 **1 LUFS 步进** + 细进度条（`VolumeFillBar` 同款）+ 右侧 `"-16 LUFS"`；
   另配**预设芯片**（广播 -23 / 参考 -18 / 标准 -16 / 流行 -14 / 响 -12，复用 `SettingsChipRow<T>`）；
   手机端步进按钮（触控目标 ≥48dp）。设置页放 PLAYBACK 卡②（应用内音量行下方）。
   **Q7 已裁决（2026-12-25）：播放页不增加任何控件** —— 只要设置页开关打开（或拉杆调整）即全局自动生效。
5. **Q1 已裁决（2026-12-25）：响度归一的功能并入音量平衡** —— 对外只剩「音量平衡」一个开关 / 一套增益；
   旧「响度归一」开关行与文案退场；旧 `replayGainEnabled=true` 首次读取一次性迁移为
   音量平衡 ON + 目标 `-18 LUFS`（旧 RG 参考口径）+ 其余按新默认；标签读取、RG 口径与门禁保留作内部底座（§4.4.1）。
6. **Q3 已裁决（2026-12-25）：允许「扩大」，并把每首曲调到指定的目标值** ——
   增益范围与衰减对称 `±24 dB`（`MAX_BOOST_DB = 24`，取消 +6 dB 默认小帽，不按峰值截断增益）；
   削波由 `BalanceGainProcessor` 末端的**前视峰值限幅器**保护（ceiling `-1 dBFS`、前视 ~5 ms、释放 ~120 ms），
   输出永不过限；限幅介入深度进日志（§4.1 / §4.3）。
7. **Q2 已裁决（2026-12-25）：主刻度＝目标响度（LUFS）整数档** ——
   `volume_balance_target_lufs ∈ [-23, -12]`、步进 1 LUFS、默认 **-16 LUFS**（标准）；
   预设芯片「广播 -23 / 参考 -18 / 标准 -16 / 流行 -14 / 响 -12」+ 拉杆微调；
   百分比不再作为存储/主刻度，仅作**派生显示**与旧口径换算 `pct = (lufs + 24) / 15 × 100`（-18 ⇔ 40%，§4.1）。
8. **Q4 已裁决（2026-12-25）：无标签曲目 = 开播时按需抽样（L2）** ——
   播放该曲时发起测量（IO 单线程队列、并发 1）；**测量期间按原声播放**（不等待、不阻塞）；
   测得（LUFS + 峰值）后 `BalanceGainProcessor` 斜坡 ~20 ms 平滑切到目标增益（不重播、不 seek）并写缓存；
   下次播放直接命中缓存、**不再抽样**；缓存上限 **5 000 首**、**FIFO 淘汰**（`addedAt` 最旧先删，重播不刷新）；
   不做全库后台扫描、不做网络流抽样（§4.2）。
9. 施工分 5 阶段（§六），预计 6–8 人日（含限幅器与限幅单测）；**默认不开**（沿用旧响度归一默认 OFF 先例）；
   关闭开关 / 删新 key 即可无痛回滚。
10. **版本号提升计划（所有者 2026-12-25 指示）**：本功能为新增功能，实施完成（阶段 5）时把软件版本
     **`2.40.6 → 2.40.7`**、**`versionCode 246 → 247`**（口径 = 185 + 次版本号；见 `app/build.gradle.kts:263`），
     `CHANGELOG.md` 新增 `[v2.40.7]` 节、`docs/technical-overview.md` 记 §10.490；**本次只写方案文档，暂不改版本号 /
     CHANGELOG**（方案阶段不写代码，§六 阶段 5）。

---

## 一、需求口径（把话钉死）

| 编号 | 需求原话 | 本文口径 |
|---|---|---|
| R1 | 设定一个基础音乐音量值（可以用百分比） | 新偏好 `volume_balance_target_lufs`：Int，`-23 … -12 LUFS`、步进 1、默认 **-16**（Q2 已裁决改 LUFS 刻度；百分比仅派生显示 `pct=(lufs+24)/15×100`）。它**不是**系统音量，也**不是**现有「应用内音量」（`settings_app_volume`，0–1，默认 1） |
| R2 | 声音大的缩小、声音小的扩大到这个值 | 每曲 `gainDb = clamp(targetLufs − trackLufs, −24, +24)` → 线性 `10^(gainDb/20)` 乘到 PCM；**必到目标值**，末端前视限幅保不削波（§4.1 / §4.3，Q3 已裁决） |
| R3 | 设置页、播放页各有开关 + 拉杆（右侧显示数值） | **Q7 已裁决（2026-12-25）：仅设置页提供** —— 开关 + 预设芯片 + 拉杆行（滑轨 + 右侧 `"-16 LUFS"` 文本）；**播放页不增加控件**，设置页开关打开（或拉杆调整）即全局自动生效（协调者订同一 prefs 即时应用，§4.7） |
| R4 | 同步必须增加什么功能、什么设置项 | §三 单列（A 必须功能 10 项、B 必须设置项、C 建议可选 4 项） |

---

## 二、现状盘点（与本次直接相关的既有设施）

| 设施 | 位置 | 现状 | 对本次的意义 |
|---|---|---|---|
| 主 ExoPlayer 与音频链 | `player/PlaybackService.kt:379-434` | 自定义 `RenderersFactory.buildAudioSink`：`DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(pcmFallback.processor, spectralMaskProcessor))`（`:416-428`）；非 16-bit 立体声时 `SpectralMaskProcessor` 旁路 | 新处理器插进这条链的**末尾**；`[PcmTap, SpectralMask, BalanceGain]` |
| 跨淡副播放器 | `player/CrossfadeController.kt:266-285` | 单独的 ExoPlayer，**默认 renderers / 默认 AudioSink，无任何处理器** | **必须同样装处理器**，否则跨淡期间第二首不参与平衡 |
| MV 播放器 | `ui/screens/MvPlaybackScreen.kt:163-169` | 独立 ExoPlayer | 不纳入本次（§4.4） |
| 唯一音量写者 | `player/ReplayGainController.kt` | `writeLocked`（`:156-167`）：`volume = (appVolume × replayGainLinear(db) × fadeFactor).coerceIn(0f,1f)`；正增益恒 1.0（只减不增）；按 player 的 `Assignment(songKey, generation, appVolume)` 隔离；`prepareFor`（`:92-117`）下一首预读标签；`commit`（`:120-127`）绑定当前曲 | 扩展它做平衡增益的协调者；**它仍是 `player.volume` 唯一写者**（门禁不变） |
| 增益数学与门禁 | `ReplayGainController.replayGainLinear`（`:173-181`）；`ReplayGainGateTest`（唯一写点）、`ReplayGainMathTest`、`ReplayGainStateTest` | `db ∈ -24..24` 合法，否则 1.0 | 新平衡数学同款 NaN/越界防护；新门禁 `VolumeBalanceGateTest` |
| 标签读取 | `backend/local/ReplayGainTagReader.kt:15-285`、`AudioHeaderSource.kt:22-116` | 有界 ≤1 MiB 头读取；需 HTTP Range 206；ID3 / FLAC / Ogg(Opus/Vorbis)；track gain 优先于 album gain；`ReplayGainInfo(dB, source)` **无峰值字段** | 复用；标签→LUFS 反推（§4.2）；峰值若需要则加字段 |
| 曲目持久化 map | `data/prefs/RoadmapPreferences.kt:40-59,252-253` | `replayGainMapFlow()` / `putReplayGain(key, info)`：DataStore JSON map，键 = `SongKeys.stableKey(song, SongSourceIdentity)` | 新响度缓存走**同款** key 与 map 模式 |
| 偏好与备份 | `data/prefs/AppPreferences.kt:1535-1542`（`keyAppVolume` DataStore float）；`PlayerPrefs.kt:21-22`；`SettingsData` 导出/导入 `:2543-2735`；Gson `data/model/AppSettings.kt` | 新字段必须有默认值 | 新 prefs + 备份字段按此模板 |
| 接入示例 | `PlayerViewModel.kt:78-84,114`（`appVolume` stateIn + setter + collect → `PlayerManager.applyAppVolume`）；`PlayerManager.kt:158,502-506` | Flow→ViewModel→Manager 的既有三件套 | 新 prefs 照搬 |
| 响度归一开关 | `RoadmapPreferences.replayGainEnabledFlow()`；UI `PlayerSettingsSection.kt:108-113`（字符串 `settings_replay_gain`「响度归一」） | 默认 OFF；只有衰减、只有标签来源 | **已并入音量平衡（Q1 裁决：合并，§4.4.1）**；旧开关行/文案/公开面删除 + 一次性迁移 |
| 离线解码先例 | `player/DemucsSeparator.kt:597`（`decodeAudioToTempFile`：MediaExtractor + MediaCodec → 44100 立体声 PCM） | 已有成熟解码路径 | 响度抽样测量复用此做法 |
| 设置页组件 | `ui/screens/settings/SettingsComponents.kt`：`SectionTitle` `:63`、`SettingsGroupCard` `:79`、`SettingSwitch` `:229`、`AdjustButton` `:649`、`SettingsChipRow<T>` `:743`、`SettingsHint` | 无 Slider | 开关直接复用 `SettingSwitch`；拉杆需新组件 |
| 设置页样例行 | `PlayerSettingsSection.kt:38-70`（`PlayerSettingsState/Actions`）、`:88-92`（`writePref` 直写快捷方式）、`:171-208`（应用内音量 `− / 60% / +` 行） | 参数已收窄，注释禁止再给 `SettingsBranch` 加巨型参数 | 新行沿用 `writePref`；需上行的状态才加 `PlayerSettingsState` 字段 |
| 播放页样例 | `NowPlayingScreen.kt:630-690`（横屏歌词工具条，`VolumeControl` 在 `:685`）、`:246`（`appVolume` 参数）、`:1762`（`NowPlayingPortrait`）、`:1900-1912`（竖屏图标行）、`:2699`（`PortraitMoreMenu`）；`NowPlayingBranch.kt:216` | `VolumeControl` 已有 TV 单焦点/手机步进两种形态 | 新控件复用该交互模型 |
| 音量 OSD 控件 | `ui/components/VolumeControl.kt:45,75,94-124,286` | TV：单 `FocusableSurface`，聚焦展开、`onPreviewKeyEvent` 左右 5% 步进、边界返回 false 释放焦点；手机：展开成 `− / % / +` 真按钮、3 s 自动收起；`VolumeFillBar` `:286` | 设置页拉杆控件（`SettingSliderRow`）的直接交互模板（Q7：播放页不加控件） |
| 门禁 | `SettingsCoverageGateTest`（12 分区 / 3 组 / 48 分组卡硬计数）、`SettingsValueWidthGateTest`、`SettingsSectionWiringGateTest`、`SettingsRowWidthScanTest`、`SettingsGroupCoverageTest`、`NowPlayingLandscapeGateTest`、`PortraitNowPlayingGateTest`、`TvNowPlayingFeedbackGateTest`、`SmallTouchTargetScanTest`（≥48dp）、`StringsKeyParityTest`（中英键集+占位符一致） | — | 新增行/控件必须全部跑绿（§八） |
| 其它 | 无 LUFS/RMS 响度分析；无 `LoudnessEnhancer` / `DynamicsProcessing`；无派生音频数据的 Room 表；Media3 **1.2.1** | — | 测量/缓存均为新增 |

---

## 三、必须同步补齐的功能与设置项（回答需求 3）

### A. 必须同步做的功能（缺了就不是可用功能）

1. **曲目响度数据 + 缓存**（`LoudnessAnalyzer` + DataStore map，§4.2）——
   没有「每首曲的响度」就没有「缩小/扩大」的基准；标签优先（L1）、本地文件**开播时按需抽样自测**（L2，Q4 已裁决）：
   测量期间原声播放，测得后平滑切到平衡并写缓存（再次播放直接命中、不再抽样）；不可测 → 永久原声 0 dB；
   缓存上限 5 000 首、**FIFO 淘汰**（`addedAt` 最旧先删，重播不刷新）。
2. **增益计算与限幅**（纯函数，§4.1）——`目标响度 − 曲目响度`、衰减/提升上下限、NaN/∞/越界一律回 1.0。
3. **增益施加管线 `BalanceGainProcessor`**（Media3 `AudioProcessor`，§4.3）——
   提升（>0 dB）无法通过 `player.volume`（上限 1.0）；主播放器**与跨淡副播放器**两条 sink 链都要装。
4. **削波/峰值保护 = 前视峰值限幅器**（§4.3，Q3 已裁决）—— 增益按目标算足（可 >0 dB，±24 dB 对称上限），
   峰值由末端限幅器压到 `-1 dBFS` 以下；限幅介入深度写 `AppLog.w`。
5. **并入既有「响度归一」+ 旧开关迁移**（§4.4.1 / Q1 已裁决「合并」）—— 旧「响度归一」不再单独存在：
   标签读取（`ReplayGainTagReader`）与 RG 参考口径（-18 LUFS，= 旧映射 40%，§4.1）成为音量平衡的 L1 来源与换算基准；
   旧 `settings_replay_gain` 开关行与中英文案删除；旧 `replayGainEnabled=true` 一次性迁移。
6. **实时生效 + 无爆音平滑 + 换曲/跨淡一致性**（§4.5）——拉杆/开关/换曲时增益平滑斜坡（~20 ms）；
   换曲在新曲首帧前就位；跨淡两首各按各的响度平衡。
7. **未测得曲目的明确行为**（§4.2 / §4.4，Q4 已裁决）——开播时先按原声（0 dB）播放，后台抽样；测得即平滑应用；
   不可测/不可读（网络流等）永久原声 0 dB，不猜、不默认套标签；描述文案说明「首次播放前几秒可能尚未平衡，之后自动平衡并记住」。
8. **持久化 + 备份导入导出**（§4.6）——新 prefs 进 `AppPreferences` + `SettingsData` 导出/导入；
   响度缓存**不进**备份（可再生）。
9. **中英双语文案 + 触控/门禁适配**（§4.7 / §八）——`values/strings.xml` 与 `values-en/strings.xml` 同批加；
   手机端 ≥48dp 触控；设置页既有 source-regex 门禁同步（Q7 已裁决播放页不新增控件 ⇒ 播放页门禁无需改动）。
10. **诊断日志**（§4.8）——每曲决定一条 `AppLog`；旁路/格式不支持打一次日志，便于 TV 真机排障。

### B. 必须新增/调整的设置项

| 偏好键 | 类型 / 范围 | 默认 | 位置 | 备份 |
|---|---|---|---|---|
| `volume_balance_enabled` | Bool | **false** | 设置页开关（Q7 已裁决：播放页无控件；打开即全局自动生效） | ✅ 进 `SettingsData` |
| `volume_balance_target_lufs` | Int，`-23 … -12`（LUFS），步进 1 | **-16** | 设置页：预设芯片 + 拉杆（右侧显示 `"-16 LUFS"`）；播放页无入口 | ✅ |
| `volume_balance_max_boost_db` | Int dB，0–24（默认 24 = 不额外限制） | **24** | **可选高级**（默认不露 UI；暴露时作「最大提升」档位 6/12/24） | ✅ |
| `volume_balance_loudness_map`（DataStore 缓存，非设置，Q4 已裁决） | JSON map `songKey → {lufs, peakDb?, source, algoVer, addedAt}`；上限 **`LOUDNESS_CACHE_MAX = 5000`** 条 | 空 | 开播测量后自动写入；设置页「清除响度分析缓存」动作（可选） | ❌ 不进备份 |
| 既有 `replayGainEnabled`（旧） | Bool | false | **退场**：首读迁移到 `volume_balance_enabled`（true → ON + 目标 -18 LUFS，§4.4.1）；旧开关行/文案删除 | 旧 key 留在 DataStore 不读，一个版本后清；不进备份 |

> 表格口径：`volume_balance_*` 键名以实际落码为准，但**键数/默认值/备份属性**按本表核对。
> 百分比（`pct = (lufs + 24) / 15 × 100`，-18 ⇔ 40%）仅派生显示/迁移换算，**不单独存 key**（Q2 已裁决）。
> Q4 已裁决**不设 `volume_balance_auto_analyze`**（不做全库后台扫描）；响度数据由开播按需测量生成（§4.2）。

### C. 建议 / 可选（v1 可裁剪，需所有者拍板）

- 设置页显示「已测响度 N 首 / 未处理 M 首」状态行（可观测）。
- **最大提升上限**（`volume_balance_max_boost_db`，默认 24、与衰减对称）作为可选高级项暴露到设置页（Q3 已裁决允许扩大，默认不设小帽）。
- ⛔ 全库**后台扫描**（原 Q4-C）/ 网络流**抽样拉取**（原 Q4-D）：**Q4 已裁决不纳入**（改为开播按需自测 + 原声兜底 + FIFO 缓存）。
- 设置页「清除响度分析缓存」动作（可选；与缓存 FIFO 淘汰互补）。
- 峰值写入 `ReplayGainInfo.peakDb: Float? = null`（JSON 加字段有默认值，向后兼容）。

---

## 四、功能设计

### 4.1 目标响度（LUFS 整数档）→ 增益

```
volume_balance_target_lufs ∈ [-23, -12]（Int，步进 1 LUFS；默认 -16）
pct = (lufs + 24) / 15 × 100          // 仅派生显示/旧口径换算：-18 ⇔ 40%；-15 ⇔ 60%；-16 ≈ 53.3%
```

- **Q2 已裁决（2026-12-25）：LUFS 整数档为主刻度，百分比不作主要设置项**：
  - 预设芯片（设置页）：`广播 -23`（EBU R128）/ `参考 -18`（ReplayGain 基准，旧用户等价档）/ `标准 -16`（Apple Sound Check / 播客基准，**默认**）/ `流行 -14`（Spotify / YouTube 基准）/ `响 -12`；
  - 拉杆微调：范围 `-23 … -12`、**步进 1 LUFS**（每次按键/点击都有可闻变化；12 档可扫完）；
  - 百分比只是派生显示（可选小字），**不再存 `volume_balance_target_pct`**；旧映射 `-24 + 15×pct/100` 只用于迁移换算（§4.4.1）。
- 标签换算（复用 `ReplayGainTagReader` 输出）：`REPLAYGAIN_*_GAIN` 的语义是「把该曲调到 ReplayGain 参考口径」，
  代码注释写明参考为 -18 dBFS（R128 已 +5 dB 对齐）。记常数 `RG_REF_LUFS = -18f`：
  `trackLufs ≈ RG_REF_LUFS − gainDb`；`目标增益 = gainDb + (targetLufs − RG_REF_LUFS)`（`targetLufs = -18` 时等于标签增益）。
- 增益上下限（**Q3 已裁决：允许扩大、调到指定值**）：
  - `MAX_CUT_DB = 24`；`MAX_BOOST_DB = 24`（与衰减**对称**；不再有 +6 dB 默认小帽）；
  - 到达目标后**不再按峰值截断**（截断会让静曲到不了「指定的值」）；峰值/削波改由末端限幅器保护（§4.3）；
  - `volume_balance_max_boost_db`（默认 24）只是可选高级上限（想保守的用户可调低到 6/12）；
  - 峰值 `peakDb` 仍记录/使用：只用于**预估限幅深度** `estLimitDb = max(0, peakDb + gainDb − CEIL_DB)`（`CEIL_DB = −1.0`），写日志/可选状态行，不参与截断增益。
- 线性倍数 `linear = 10^(gainDb/20)`；`gainDb` 非有限 / 越界 → `linear = 1`（不猜）。
- **缓存里存「曲目响度（LUFS）+ 峰值」，不存增益**：拉杆一动不需要重扫缓存；同一曲只测一次。

### 4.2 曲目响度来源、优先级与缓存

| 优先级 | 来源 | 做法 | 覆盖范围 |
|---|---|---|---|
| L1 | 内嵌标签（ReplayGain / R128） | 复用 `ReplayGainTagReader`（有界 ≤1 MiB；要求 HTTP 206）→ 反推 `trackLufs`（§4.1） | 带标签的曲目（本地 + 部分 NAS 文件） |
| L2 | 本地自测 `LoudnessAnalyzer`（新，**开播时按需抽样**；Q4 已裁决） | 抽样解码 ≤30 s（跳过前 ~8–10%，避开静音前奏；短曲取整首）→ K 加权（BS.1770 前置 + RLB 二阶滤波）→ 400 ms 块（75% 重叠）→ -70 LUFS 绝对门 + -10 LU 相对门 → 集成 LUFS + 样本峰值 dBFS | 本地文件 / 已下载 / `song.path` 可读（无 L1 标签时） |
| L3 | 暂未测得 / 不可测 | 增益 = 0 dB（原声）；L2 测得后立即切换（见下「Q4 流程」）；不可测者永久 0 dB | 网络流、不可解码、无可读源等 |

**Q4 已裁决（2026-12-25）无标签曲目流程**：
1. **开播触发**：打开/切到该曲开始播放时（`commit` / 播放起播）检查缓存与 L1 标签；**都无**且在 L2 可读范围内
   ⇒ 立即发起抽样测量（进 IO 单线程队列，并发 1；L1 反推即时可算，不走队列）。
2. **测量期间按原声播放**：不等待、不阻塞播放；该曲先按 **0 dB 原声**播放（`linearGain = 1.0`）。
   抽样解码 ≤30 s 音频常见设备上通常 <1 s 完成、旧设备最坏几秒（实现时实测，耗时记入 §4.8 日志）。
3. **测得即应用 + 缓存**：测量完成（集成 LUFS + 样本峰值）→ 写入缓存 → 若该曲**仍在播**，
   立刻经 `BalanceGainProcessor` 斜坡（~20 ms）平滑切到目标增益（不重播、不 seek、不咔哒）；
   若结果到达时已切到别的曲 ⇒ **不应用到新曲**（按 assignment/generation 校验），但结果仍写入缓存（下次直接命中）。
4. **缓存命中**：下次播放该曲（含重启后）直接读缓存，**不再抽样**；`algoVer` 或 `source` 不一致才重测。

- **抽样解码**：MediaExtractor + MediaCodec → PCM（套路同 `DemucsSeparator.decodeAudioToTempFile`）；全程有界缓冲、可取消、不阻塞主线程；切歌不强行解绑当前测量（结果可复用），队列只保留最新请求避免堆积。
- **缓存（Q4 已裁决）**：`RoadmapPreferences` 新 `volumeBalanceLoudnessFlow()` / `putLoudness(key, value)`（DataStore JSON map，键与 `replayGainMapFlow()` 相同）；
  值含 `lufs`、`peakDb?`、`source`（TAG / MEASURED）、`algoVer`、`addedAt`（写入时毫秒时间戳，供 FIFO）；
  `algoVer` 变化即视为失效重测；**条目上限 `LOUDNESS_CACHE_MAX = 5000` 首**，写入超限时在同一事务内按 `addedAt` **最旧先删（FIFO，先进先出；重播/命中不刷新顺序，不是 LRU）**；缓存不进备份。
- **精度定位**：抽样 LUFS 是**估计值**（典型 ±1–2 LUFS），文档和文案别写成「精确响度」。
- **不纳入（Q4 裁决）**：全库后台扫描（原 Q4-C）、网络流抽样拉取（原 Q4-D）—— 开播按需测量已覆盖本地曲目。

### 4.3 增益施加路径（架构关键决定）

**现状**：`ReplayGainController.writeLocked` 是 `ExoPlayer.volume` 唯一写者（`ReplayGainGateTest` 强制），
`raw = appVolume × replayGainLinear(db) × fadeFactor`，`coerceIn(0f,1f)`；正增益恒 1.0。

**设计：两条路径分工，同一时刻同一曲只生效一条**

| 状态 | `player.volume`（音量） | `BalanceGainProcessor`（PCM） |
|---|---|---|
| 音量平衡 **OFF** | `appVolume × fade`（原声） | 旁路（增益 1.0） |
| 音量平衡 **ON** | `appVolume × fade`（RG 标签路径已并入 `balanceGainDb`，不再另乘） | `linear = 10^(balanceGainDb/20)`（衰减与提升都走它） |

- **`BalanceGainProcessor`（新，`player/BalanceGainProcessor.kt`）**：Media3 `AudioProcessor`。
  - 装在力处理器链**末尾**：`PlaybackService.kt:416-428` → `arrayOf(pcmTap.processor, spectralMaskProcessor, balanceGainProcessor)`；
    `PcmTapProcessor` 的 FFT/频谱 tap 因此仍是「未乘增益」的信号，与 appVolume 的既有口径一致。
  - 处理格式：`PCM_16BIT` 与 `PCM_FLOAT`（单声道/立体声/多声道，按声道乘同一 `linearGain`）；其它编码/格式旁路 + 打一次 W 日志。
  - 每播放器实例一个 `@Volatile linearGain`（默认 1.0）；音频线程每帧读；**斜坡平滑**（~20 ms / 1024 帧）消「开关/拉杆/换曲」爆音；`flush()` 清零斜坡但保留目标增益；`reset()` 归 1.0；零分配/复用缓冲。
  - 开关切换 / 拉杆变化：协调者立刻写所有在播播放器实例的 `linearGain`；关闭时置 1.0。
- **跨淡副播放器**（`CrossfadeController.kt:266-285`）**必须**用同类 sink（装同一处理器），
  且主/副播放器各自独立 `linearGain`（按各自曲目）⇒ 跨淡重叠期间两首都已平衡。
- **协调者 = 扩展 `ReplayGainController`**（保持「唯一同时掌握播放器音量/增益状态」角色）：
  - 新增收集 `volume_balance_enabled` / `volume_balance_target_lufs` / `max_boost` 与响度 map；
  - `prepareFor` / `commit`（开播）：按 Q4 流程触发 L2 抽样（`LoudnessAnalyzer`，IO 单线程队列）；
    `commit(songKey, player, appVolume)` / `writeVolume`：平衡 ON 时给该播放器的处理器句柄写 `linearGain`（未测得先 1.0，测得后按该曲键回写）；
  - `writeLocked`：平衡 ON 时 `player.volume` 只含 `appVolume × fade`（标签推导的 RG 增益已折算进 `balanceGainDb`，不再另乘）；
    OFF 时即 `appVolume × fade`（原声）；
  - `ReplayGainGateTest` 不受影响（`player.volume` 写点未增）。
- **削波/峰值保护 = 末端前视峰值限幅器（Q3 裁决：允许扩大、必到目标值）**：
  - 位置：`BalanceGainProcessor` 内部顺序 = ① 平滑增益应用（斜坡 ~20 ms）→ ② **前视峰值限幅器** → 输出；其后无其他 PCM 增益。
  - 参数：ceiling `CEIL_DB = −1.0 dBFS`（线性 0.891）；前视 ~5 ms（@48 kHz ≈ 240 帧，短环形缓冲、零分配）；
    attack 由前视窗口内最小所需衰减保证（无过冲）；release ~120 ms（指数恢复）；16-bit / float 同一逻辑。
  - 行为：把乘完增益的样本按需乘 `0 ≤ g ≤ 1`，**输出永不超过 ceiling** ⇒ 下游转 16-bit 不硬削波；
    未超 ceiling 时完全透明（g ≡ 1，不改波形）。
  - 报告：每曲记录限幅最大深度 `limitMaxDb = max(0, peakAfterGainDb − CEIL_DB)`；> 0.1 dB 时该曲打一次 `AppLog.w`
    （songKey、目标增益、限幅深度）；可选设置页状态行显示。
  - 语义：限幅 = 达到目标响度的代价（静曲大幅提升时动态被压）；**不因削波把增益截回**（否则不满足「调到指定值」）；
    介意失真的用户可调低可选「最大提升」上限（§三 B）。
  - 延迟：前视带来 ~5 ms 固定延迟（音乐播放无感；实现时确认 Media3 1.2.1 的 seek/时间戳无异常，单测覆盖）。

### 4.4 与既有功能/控件的关系

| 功能 | 关系 / 规则 |
|---|---|
| 「响度归一」`replayGainEnabled`（`settings_replay_gain`） | **已并入音量平衡（Q1 裁决 2026-12-25）**：不再有独立开关；`ReplayGainTagReader` 标签读取与 RG 参考口径（-18 LUFS，旧映射 40%）成为音量平衡的 L1 来源；旧 ON 用户一次性迁移（§4.4.1） |
| 「应用内音量」`appVolume` | **乘法叠加**：`总增益 = appVolume × 淡入淡出系数 × 平衡线性增益`。应用内音量是「总音量」（%），音量平衡是「曲间相对响度」（LUFS）；两者单位不同，命名/描述必须写清，避免用户混淆 |
| 系统音量 / 遥控器音量键 | 外部，与本次无关 |
| 跨淡 Crossfade | 副播放器装处理器（§4.3）；两曲各自平衡 |
| 无缝播放 Gapless | 下一首增益在切曲前就位（预读 + commit 时序不变） |
| 淡入淡出 `ShortFadeIn` / `fadeFactor` | 与 `fadeFactor` 相乘，不改现有斜坡 |
| 均衡器 `PlayerEqualizer`（Android AudioEffect，会话级） | 改频响不改响度；与 PCM 增益串联不冲突；测量值不受均衡器影响 |
| KTV 人声消除 `SpectralMaskProcessor` | 同一链，平衡在其后；旁路条件（16-bit 立体声）沿用 |
| 倍速 / 音调 | 增益常数不变（感知响度略变属预期） |
| MV 播放器（`MvPlaybackScreen`） | 独立 ExoPlayer，**不纳入**（除非所有者另行要求） |
| 天气电台 / 网络音乐 | 走同一主 ExoPlayer，有响度数据就生效；网络流不做抽样（Q4 裁决）→ 无 L1 标签时永久原声 0 dB |
| 本地 / 离线下载曲目 | 走主播放器；无 L1 标签时开播按需 L2 自测（Q4 已裁决）：测得前原声 → 测得后即时平衡并写缓存 |

#### 4.4.1 响度归一并入与旧开关迁移（Q1 裁决，2026-12-25）

- **对外单一入口**：设置页「播放设置 → 过渡与音量」只保留「音量平衡」开关 + 拉杆；
  旧「响度归一」`SettingSwitch` 行（`PlayerSettingsSection.kt:108-113`）与中英文案 `settings_replay_gain` / `settings_replay_gain_desc`
  （`values/strings.xml:1868-1869` 及 `values-en` 对应项）**删除**（死 key 不残留，守 `SettingsGroupCoverageTest` G7-D 口径）。
- **内部底座不删**：`ReplayGainTagReader`、`ReplayGainController`（仍是唯一 `player.volume` 写者）、
  `RoadmapPreferences.replayGainMapFlow()`、`ReplayGainGateTest` / `ReplayGainMathTest` 保留；
  仅 `replayGainEnabled` 不再作为独立行为开关。
- **一次性迁移**（偏好层，幂等；标记 `volume_balance_migrated`）：
  - 旧 `replayGainEnabled == true` 且新 `volume_balance_enabled` 从未写过 ⇒ 写 `volume_balance_enabled = true`、
    `volume_balance_target_lufs = -18`（对齐旧 RG 参考口径；等价旧映射 40%）、
    `volume_balance_max_boost_db` 取新默认 24（Q3 已裁决允许扩大；若要旧用户逐输出等价，迁移常量填 0 即可）；
  - 旧 `false` / 从未写过 ⇒ 新值保持默认（OFF）；最后置 migrate 标记。
- **接线清理**：删除 `MainViewModel.replayGainEnabled` 公开面（`MainViewModel.kt:2197-2198,2286,6294-6296`）、
  `SettingsBranch.kt:277,490-491` 的 `replayGainEnabled` / `onToggleReplayGain` 传递、
  `PlaybackService.kt:146,460,468` 媒体会话快照里的旧字段；统一改走 `volume_balance_*`。
- **与旧行为对照**：旧 ON 用户迁移后（目标 -18 LUFS）在「负增益曲目」上与今天逐 dB 一致；差异只在
  「静曲可提升」（Q3 已裁决：允许，末端限幅保削波）与「无标签曲目可自测」（Q4）。
- **回滚**：旧 key 不删、只是不读；回退代码后旧开关值仍在。新开关关掉即原声。

### 4.5 换曲 / 切换 / 边界行为

- 换曲：新曲 `commit` 前写好 `linearGain`；未测得 → 1.0；限幅器状态（前视缓冲 / release 包络）清零。
- **开播按需测量（Q4）**：未测得期间原声（1.0）；同一曲播放中途测得结果到达 ⇒ 斜坡 ~20 ms 切到目标增益（不重播/不 seek）；
  结果到达时已切曲 ⇒ 不作用于新曲、只写缓存。
- seek / 重载 / `flush`：处理器清斜坡 + 清限幅器前视缓冲、保留目标增益与 ceiling。
- 开关切换 / 拉杆步进：1.0 ↔ 目标之间平滑过渡（≤30 ms），不跳变、不咔哒；限幅器按需介入。
- 拉杆按 **1 LUFS 步进**（范围 -23…-12，共 12 档；离散，同 `VolumeControl`），不逐像素。
- 播放结束/停播：清 assignments；处理器回 1.0。
- 未知/异常值：非有限、越界一律 1.0，不猜默认增益（沿用 RG 口径）。

### 4.6 设置项清单

见 §三 B 表。落盘位置：
- `data/prefs/AppPreferences.kt`（DataStore Preferences，同 `keyAppVolume` 模板）+ `PlayerPrefs.kt` 门面；
- 响度缓存放 `data/prefs/RoadmapPreferences.kt`（同 `replayGainMapFlow` 模板）；
- 备份：`AppPreferences` 的 `SettingsData` 导出/导入同步加入新设置键（缓存不进备份）。

### 4.7 UI 方案

**设置页**（`PlayerSettingsSection.kt` 卡②「过渡与音量」，紧接「应用内音量」行之后）：
1. `SettingSwitch`：`label=settings_volume_balance`（「音量平衡」）、`description=settings_volume_balance_desc`（效果导向、≤26 汉字）、`checked`、`onClick`。
2. 拉杆行（新 `SettingSliderRow`，放 `ui/components/` 或 `SettingsComponents.kt`）：
   标题 `settings_volume_balance_target` + 说明；滑轨复用 `VolumeFillBar` 视觉 + 右侧主色 `"-16 LUFS"` 数值文本。
   - 预设芯片行：复用 `SettingsChipRow<T>`（`SettingsComponents.kt:743`）：「广播 -23 / 参考 -18 / 标准 -16 / 流行 -14 / 响 -12」；
   - TV：单焦点，`onPreviewKeyEvent` 左右键 ±1 LUFS（-23…-12；边界不消费，自然释放焦点，同 `VolumeControl.kt:94-124`）；
   - 手机：−/+ ≥48dp 触控按钮步进（`SmallTouchTargetScanTest`）；
   - 开关关闭时拉杆**禁用/置灰**（仍显示数值）。
3. 行内写入走 `writePref { p -> p.setXxx(...) }`（`PlayerSettingsSection.kt:88-92`）；需要显示的状态（`volumeBalanceEnabled` / `volumeBalanceTargetLufs`）加入 `PlayerSettingsState`（有默认值）并由 `SettingsBranch` 收 Flow 传入（同 `appVolume` 先例 `SettingsBranch.kt:279,492-493`）。
4. **不新建分区/分组卡** ⇒ 不触发 `SettingsCoverageGateTest` 的 12 分区 / 3 组 / 48 卡硬计数；`SettingsValueWidthGateTest` / `SettingsRowWidthScanTest` / `SettingsGroupCoverageTest` / `SettingsSectionWiringGateTest` 须跑绿。

**播放页（Q7 已裁决，2026-12-25）：不增加任何控件** ——
- 设置页开关打开 / 拉杆调整后全局即时生效（协调者订阅同一 prefs → 写 `BalanceGainProcessor.linearGain`），播放页无需开关或拉杆；
- `NowPlayingScreen.kt` / `NowPlayingBranch.kt` **零改动**；不新建 `VolumeBalanceControl.kt`；既有 NowPlaying 门禁保持绿；
- 中英双语文案同批加（`StringsKeyParityTest`）；涉及占位符（如 `%1$d LUFS`）时中英占位符元数一致。

### 4.8 诊断与可观测

- 每曲决定一条 `AppLog`（仅状态变化时打，别刷屏），示例：
  `VolumeBalance: key=<stableKey> lufs=-12.3 src=TAG → gain=-3.7dB (target=-16 LUFS)`；
  L2 测得再打一条：`VolumeBalance: key=<stableKey> measured 0.8s lufs=-14.2 src=MEASURED → gain=-1.8dB (target=-16 LUFS) applied=true cached=true`（`applied=false` = 结果迟到仅写缓存）。
- 处理器旁路/不支持格式打一次 W；限幅生效打一次 W（带 songKey）。
- 可选设置页状态行：「已测 N 首 / 未处理 M 首」。

---

## 五、裁决记录（Q1–Q8 全部已裁决，2026-12-25）

> Q1（v1.1）、Q3（v1.2）、Q2（v1.3）、Q4（v1.4）已裁决回填；Q5、Q6、Q7、Q8 已裁决/按推荐采纳并回填 v1.5。**无待裁决项**，实施按本文执行。

| 编号 | 问题 | 选项 | 推荐 / 未裁定默认 |
|---|---|---|---|
| Q1 | 与既有「响度归一（ReplayGain）」的关系 | ~~A 互斥~~ / ~~B 合并~~ / ~~C 并存~~ | ✅ **已裁决（2026-12-25）：合并** —— 响度归一功能直接并入音量平衡，只留「音量平衡」一个入口，旧 prefs 一次性迁移（§4.4.1） |
| Q2 | 目标响度刻度与默认值 | ~~A 百分比线性映射（-24…-9 LUFS、默认 60%、步进 5）~~ / ~~B 其他~~ | ✅ **已裁决（2026-12-25）：改用「目标响度（LUFS）整数档」** —— `volume_balance_target_lufs ∈ [-23, -12]`、步进 1 LUFS、默认 **-16**；预设芯片 广播 -23 / 参考 -18 / 标准 -16 / 流行 -14 / 响 -12；百分比仅派生显示 `pct=(lufs+24)/15×100`（-18 ⇔ 40%），旧百分比口径只用于迁移换算（§4.1 / §4.4.1） |
| Q3 | 是否允许「扩大」（>0 dB）及上限 / 削波策略 | ~~A 不允许~~ / ~~B 允许 +6 dB 帽~~ / ~~C +12 dB 帽~~ | ✅ **已裁决（2026-12-25）：允许扩大，并调到指定的目标值** —— 不按峰值截断增益、不设 +6 dB 小帽（`±24 dB` 对称）；削波由末端前视峰值限幅器（ceiling `-1 dBFS`）保（§4.1 / §4.3）；`volume_balance_max_boost_db` 默认 24，仅作可选高级上限 |
| Q4 | 无标签曲目怎么办 | ~~A 完全不处理（只有 L1）~~ / ~~C 全库后台扫描~~ / ~~D 网络流抽样~~ | ✅ **已裁决（2026-12-25）：B 细化 —— 开播时按需抽样（L2）四步**：① 打开播放该曲时抽样获取参数；② 抽样期间按**原始音量**播放，测得参数后立即平滑切到平衡增益（不重播不 seek）；③ 参数写入缓存，下次播放**不再抽样**；④ 缓存上限 **5 000 首**、**FIFO 淘汰**（`addedAt` 最旧先删、重播不刷新）。不做全库后台扫描与网络流抽样；不设 `volume_balance_auto_analyze`（§4.2） |
| Q5 | 响度测量算法 | ~~B 简单 RMS 近似（更糙）~~ | ✅ **已裁决（2026-12-25，按推荐 A）**：K 加权集成 LUFS（30 s 抽样）+ 样本峰值，纯 Kotlin、无新依赖（§4.2） |
| Q6 | 生效范围 | — | ✅ **已裁决（2026-12-25，按推荐）**：主播放器 + 跨淡副播放器；MV 不纳入；天气/网络走主播放器但通常无数据（§4.3–§4.4） |
| Q7 | 播放页控件形态与位置 | ~~A 横屏 chip + 竖屏入口~~ / ~~B 仅关键开关~~ | ✅ **已裁决（2026-12-25）：播放页不增加控件** —— 只在设置页提供开关（+ 预设芯片 + 拉杆）；设置页开关打开即全局自动生效（覆盖原需求 2 的播放页入口部分；§4.7） |
| Q8 | 默认开关状态 | ~~B 默认 ON~~ | ✅ **已裁决（2026-12-25，按推荐 A）**：默认 **OFF**（沿用旧响度归一默认 OFF 先例） |

---

## 六、分阶段施工计划

### 阶段 0 — 口径锁定（已完成）
- Q1–Q8 已全部裁决并回填本文（v1.1–v1.5）；无待裁决项。
- 可直接进入阶段 1；其余阶段按本文口径执行。

### 阶段 1 — 增益模型 + 偏好 + 接线（1 天）
- 纯逻辑：`data/model/VolumeBalance.kt`（或同类文件）：`TARGET_MIN_LUFS = -23` / `TARGET_MAX_LUFS = -12` / `TARGET_DEFAULT_LUFS = -16`、档位夹取/校验、`pctFromLufs`（仅派生显示/迁移换算）、`trackLufsFromReplayGainDb`、`balanceGainDb`（±24 dB 对称上下限、可选 maxBoost 上限、**不按峰值截断**）、`estLimitDb`（限幅深度预估）、`linearFromDb`、异常防护。
- 偏好：`AppPreferences` 新 keys + `PlayerPrefs` 门面 + `RoadmapPreferences` 响度 map + `SettingsData` 备份字段。
- 接线：`PlayerViewModel` stateIn/setter/collect → `PlayerManager` / `ReplayGainController`（同 `appVolume` 三件套）；
  旧 `replayGainEnabled` 一次性迁移（§4.4.1）+ 删除旧公开面/接线/快照字段（`MainViewModel`、`SettingsBranch`、`PlaybackService`）。
- 单测：数学（LUFS 档位默认 -16 / 边界 -23..-12 / 越界夹取、`pctFromLufs`（-18⇔40%、-16≈53.3%）、标签换算、±24 dB 对称上下限、maxBoost 覆盖、`estLimitDb`、**提升不被峰值截断**）、prefs 往返/默认值、备份导出导入、迁移（旧 ON → `target_lufs=-18` / OFF / 未写 / 幂等）。

### 阶段 2 — 音频管线（1.5 天）
- `player/BalanceGainProcessor.kt`（AudioProcessor：16-bit/float、多声道、斜坡、**前视峰值限幅器（ceiling -1 dBFS、~5 ms 前视、~120 ms 释放、零分配）**、flush/reset、旁路）。
- `PlaybackService.kt` 主 sink 装链尾；`CrossfadeController.kt` 副播放器装同款；`ReplayGainController` 扩展协调逻辑（§4.3）。
- 单测：处理器（正弦 × 增益数值断言、斜坡、**静曲提升到目标 + 满幅峰值 ⇒ 限幅后样本 ≤ ceiling 且无硬削波**、未超限时透明、禁用旁路、格式旁路、flush/reset）；
  控制器状态（开关/拉杆即时生效、换曲隔离、跨淡两播放器独立、关闭回 1.0；按目标 -18 LUFS 对齐旧响度归一输出；静曲增益算足到目标；Q4 测得前原声 → 测得后应用、迟到结果仅写缓存）。

### 阶段 3 — 响度测量与缓存（1.5–2 天；Q4 已裁决按开播按需抽样）
- `LoudnessAnalyzer`：K 加权 + 门限 + 集成 LUFS + 峰值（纯函数核心与 IO/解码壳分离）；采样解码复用 MediaExtractor/MediaCodec 套路。
- 缓存读写（`lufs/peakDb?/source/algoVer/addedAt`）+ `algoVer` 失效 + **FIFO 上限 `LOUDNESS_CACHE_MAX = 5000`**（写满按 `addedAt` 最旧先删，重播不刷新）。
- 开播触发（`commit`/起播）+ `prepareFor` 预读优化：IO 单线程队列、并发 1、可取消；测得后回调协调者（同曲 → 斜坡应用；已切曲 → 仅写缓存）。
- 单测：已知信号（正弦/方波）对照响度、门限行为、`algoVer` 失效、FIFO 淘汰顺序（含重播不刷新、超限只删最旧）、开播原声 → 测得后应用时序、迟到结果仅写缓存不覆新曲。

### 阶段 4 — UI（仅设置页；Q7 已裁决播放页不加控件）（1 天）
- 新组件：`SettingSliderRow`（设置页拉杆；轨道 + 右侧 `"-16 LUFS"` + 预设芯片 + TV/手机交互）。
- 设置页 `PlayerSettingsSection` 卡②**删旧「响度归一」行与文案**，加 开关 + 预设芯片 + 拉杆（含禁用态）；`PlayerSettingsState/Actions` 加字段、删 `replayGainEnabled` 接线。
- **不改播放页**（`NowPlayingScreen` / `NowPlayingBranch` 零改动；改设置页开关即全局自动生效）。
- 字符串双语、触控 ≥48dp、既有门禁跑绿。

### 阶段 5 — 验证与收尾（0.5–1 天）
- 本机：`./gradlew.bat testDebugUnitTest lintDebug --no-daemon "-Pkotlin.compiler.execution.strategy=in-process"`（定向先跑；全量 2000+ 例）。
- 编译：`assembleDebug` / `assembleRelease`（本地构建带 E51 时须 `-Plofi.city=true` 且覆盖层一致，见 AGENTS.md；本功能不含私有分支代码，只动共享源码/文档）。
- 真机：
  - 手机（adb 取证允许）：装包验证开关/拉杆/换曲平滑/日志；
  - **电视必须所有者本人验收**（AGENTS.md 设备边界：代理不直接操作电视）。验收单：一首响度大 + 一首安静曲 → 开平衡后两者响度接近；开关前后对比；拉杆变化即时；重启保持；关平衡回原样。
- **版本号提升（阶段 5 收尾，所有者 2026-12-25 指示；本次方案回填不执行）**：
  - `app/build.gradle.kts` `defaultConfig`：`versionCode 246 → 247`、`versionName "2.40.6" → "2.40.7"`
    （口径 `versionCode = 185 + 次版本号`，`2.40.7 → 247`；`app/build.gradle.kts:263-286`），并按既有格式在注释块追加一行
    `// ⭐ v2.40.7：音量平衡（目标响度归一，方案 docs/volume-balance-dev-plan.md）。`
  - `CHANGELOG.md` 顶部新增 `## [v2.40.7] - <实施日期>` → `### Added` 一条（只写「做了什么」，不写根因/实现细节/版本号变更行）。
  - `docs/technical-overview.md` 追加 §10.**490**（含版本号 `v2.40.6 → v2.40.7 / versionCode 246 → 247`）。
  - `README.md` 无版本号徽章 ⇒ 不改；`release-process.md` 的 push / tag / Release 只在所有者明确要求时执行（私有分支永不 push/tag/release）。
  - 与其它未发布改动合并发版时最终号由所有者确认；本方案默认 **2.40.7 / 247**。
- 文档：`CHANGELOG.md` 写「做了什么」一行（不写根因/实现/版本号变更）；`docs/technical-overview.md` 追加 §10.**490**（当前最新 §10.489）；本文状态回填；
  两分支文档同步：`python scripts/check_doc_parity.py` 须 0 差异。
- 发版：除上述版本号提升外，推送/打 tag/Release 仅所有者明确要求时才做（`release-process.md`）。

---

## 七、文件清单（预计）

| 路径 | 动作 | 内容 |
|---|---|---|
| `app/src/main/java/com/nasmusic/tv/data/model/VolumeBalance.kt` | 新 | LUFS 档位常量（-23…-12、默认 -16）/校验、百分比派生换算、标签→LUFS 换算、增益（±24 dB 对称 + 可选上限）/线性换算/限幅深度预估（纯函数） |
| `app/src/main/java/com/nasmusic/tv/player/BalanceGainProcessor.kt` | 新 | Media3 AudioProcessor：PCM 增益 + 斜坡平滑 + 前视峰值限幅（ceiling -1 dBFS）+ 旁路 |
| `app/src/main/java/com/nasmusic/tv/backend/local/LoudnessAnalyzer.kt` | 新（阶段 3） | 开播按需抽样解码 + K 加权 LUFS/峰值 + 缓存写入（`algoVer` / FIFO 淘汰） |
| `app/src/main/java/com/nasmusic/tv/ui/components/SettingSliderRow.kt`（或并入 `SettingsComponents.kt`） | 新 | 设置页拉杆行（轨道 + 右侧 `"-16 LUFS"` + 预设芯片 + TV/手机交互） |
| `player/PlaybackService.kt` | 改 | 主 sink 处理器链追加 BalanceGainProcessor；媒体会话快照删 `replayGainEnabled`（`146,460,468`） |
| `player/CrossfadeController.kt` | 改 | 副播放器装同款处理器 |
| `player/PlayerManager.kt` | 改 | 接线/状态传递（不改现有 `applyAppVolume` 语义） |
| `player/ReplayGainController.kt` | 改 | 收集新 prefs 与响度 map；开播触发 L2 与测得回调（同曲应用 / 迟到只写缓存）；平衡 ON 时的增益协调与 `writeLocked` 分支；旧 `replayGainEnabled` 分支退场（标签读取/RG 口径底座保留） |
| `ui/viewmodel/MainViewModel.kt` | 改 | 删 `replayGainEnabled` 公开面（`2197-2198,2286,6294-6296`）；迁移/接新 prefs |
| `data/prefs/AppPreferences.kt`、`PlayerPrefs.kt` | 改 | 新 keys/flow/setter + `SettingsData` 导出导入 |
| `data/prefs/RoadmapPreferences.kt` | 改 | 响度缓存 map（`addedAt`、上限 5000 FIFO 淘汰）；旧 `replayGainEnabled` 只读（供迁移） |
| `ui/screens/settings/PlayerSettingsSection.kt` | 改 | 卡②新行（开关 + 拉杆） |
| `ui/components/branches/SettingsBranch.kt`、`PlayerViewModel.kt` | 改 | Flow/回调接线（或沿用 `PlayerSettingsState` 加字段）；`NowPlayingBranch.kt` **不改**（Q7） |
| `res/values/strings.xml`、`res/values-en/strings.xml` | 改 | 新文案（中英同批）；删旧 `settings_replay_gain` / `settings_replay_gain_desc` 两份 |
| `data/model/ReplayGainInfo.kt`（可选） | 改 | 若需要峰值：加 `peakDb: Float? = null` |
| `app/src/test/.../player/VolumeBalanceMathTest.kt`、`VolumeBalanceStateTest.kt`、`BalanceGainProcessorTest.kt`、`VolumeBalanceGateTest.kt`、`LoudnessAnalyzerTest.kt`、`VolumeBalancePrefsTest.kt`、`VolumeBalanceMigrationTest.kt` | 新 | 见 §八 |
| `app/build.gradle.kts` | 改（阶段 5） | 提升版本号：`versionCode 246 → 247`、`versionName "2.40.6" → "2.40.7"`，注释块加 v2.40.7 一行（`263-286`） |
| 文档 | 改/新 | 本文、`CHANGELOG.md`（新增 `[v2.40.7]`）、`docs/technical-overview.md`（§10.490） |

---

## 八、测试与门禁清单

**新增单测**

| 文件 | 覆盖 |
|---|---|
| `VolumeBalanceMathTest` | LUFS 档位默认 -16 / 范围 -23..-12 / 越界夹取；`pctFromLufs`（-18⇔40%、-16≈53.3%）；标签 dB→LUFS 换算；衰减/提升上下限（±24 dB、maxBoost 覆盖）；**不按峰值截断**；`estLimitDb` 预估；NaN/∞/越界 → 1.0；`linearFromDb` 精度 |
| `VolumeBalancePrefsTest` | 默认值；DataStore 读写往返；`SettingsData` 导出/导入含新键；缓存不进备份；缓存 FIFO 上限 5000（第 5001 条淘汰 `addedAt` 最旧，重播不刷新） |
| `VolumeBalanceMigrationTest` | 旧 `replayGainEnabled=true` → `volume_balance_enabled=true` + `volume_balance_target_lufs=-18` + 新默认；旧 false/未写 → OFF；幂等（只迁一次，旧 key 未写不产生多余写入）；已写过新值时不被覆盖 |
| `BalanceGainProcessorTest` | 16-bit/float × 单/立体声正弦乘增益后的采样数值断言；斜坡趋近；**静曲提升到目标 + 近满幅峰值 ⇒ 输出样本 ≤ ceiling（-1 dBFS）、无硬削波**；未超限时逐样本透明；限幅器 flush 复位；禁用/不支持格式旁路；`flush` 保留目标、`reset` 归 1.0 |
| `VolumeBalanceStateTest` | 开关/拉杆即时生效；换曲隔离（旧曲迟到结果不覆盖新曲）；跨淡两播放器独立增益；并入旧响度归一后按目标 -18 LUFS 对齐旧输出（§4.4.1）；**静曲按目标算足增益（不被峰值截断）**；关闭回 1.0；**Q4 流程**：无标签曲目开播原声（0 dB，不阻塞）→ 测得后平滑切到目标增益；迟到结果不作用于新曲、只写缓存；再次播放命中缓存不再抽样 |
| `LoudnessAnalyzerTest` | 已知幅度正弦 → 预期 LUFS（校准）；-70/-10 门限；`algoVer` 失效重测；抽样时长有界（≤30 s）；测后写缓存（含 `addedAt`） |
| `VolumeBalanceGateTest` | 主/跨淡两处 sink 均装了处理器；`BalanceGainProcessor` 的增益只来自控制器；`player.volume` 写点仍只在 `ReplayGainController` |

**既有必须保持绿**

- `ReplayGainGateTest`、`ReplayGainMathTest`、`ReplayGainTagReaderTest`；`ReplayGainStateTest` 适配合并后语义（不再有旧独立开关；标签路径由音量平衡驱动）
- `SettingsCoverageGateTest`（12 分区/3 组/48 卡）、`SettingsValueWidthGateTest`、`SettingsSectionWiringGateTest`、`SettingsRowWidthScanTest`、`SettingsGroupCoverageTest`、`SettingsGroupCardContractTest`
- `NowPlayingLandscapeGateTest`、`PortraitNowPlayingGateTest`、`TvNowPlayingFeedbackGateTest`、`NowPlayingTopGapGateTest`
- `SmallTouchTargetScanTest`（≥48dp）、`StringsKeyParityTest`（中英键+占位符）
- 全量：`testDebugUnitTest`（约 2000+ 例）、`lintDebug`（0 error）

**真机验收（电视由所有者执行）**：同曲开关对比；大声曲/小声曲归一后听感接近；拉杆 -16→-14→-18 即时；切歌不咔哒；跨淡两曲均平衡；重启/备份恢复保持；关开关回到原样；**无标签曲目**：首次开播先原声 → 测得后自动平滑平衡（不重播不咔哒）→ 再次播放直接平衡（不再抽样）；不可测网络曲目保持原声。

---

## 九、风险与回滚

| 风险 | 影响 | 缓解 |
|---|---|---|
| 现代流行母带（-8…-10 LUFS）归一到默认 -16 时被砍 6–8 dB，用户觉得「声音变小」 | 误以为功能坏了 | 预期行为（归一化本质）；文案说明 + 目标档可调（-23…-12）；切片对比演示 |
| 提升后峰值过满导致削波（有无峰值数据都成立） | 失真/爆音 | **末端前视峰值限幅器（ceiling -1 dBFS）**保证输出不过限；单测断言样本 ≤ ceiling；不按峰值截断增益（Q3） |
| 静曲大幅提升（如 +14 dB）+ 限幅 ⇒ 动态压缩/失真感 | 听感变「扁」 | 限幅深度打 `AppLog.w` + 可选状态行；可选高级「最大提升」上限可调低；文案说明限幅代价，不隐瞒 |
| 标签值脏/异常 | 增益乱跳 | `±24 dB` 合法域 + 限幅 + 异常一律 1.0 |
| 处理器与输出格式不匹配（float/高解析） | 平衡不生效 | 支持 16-bit 与 float；其它旁路并打日志；实现时实测确认 `DefaultAudioSink` 实际编码 |
| 跨淡副播放器漏装处理器 | 跨淡期间失衡 | `VolumeBalanceGateTest` 硬断言两处安装 |
| 与「应用内音量」混淆 | 用户调错旋钮 | 命名/描述区分（「音量平衡」vs「应用内音量」）、相邻摆放、拉杆右侧带数值；本文与设置文案讲清 |
| 开播抽样耗时（旧电视解码慢）期间原声 | 前几秒尚未平衡，用户以为没生效 | Q4 裁决口径（预期行为，不阻塞播放）；测得后斜坡平滑衔接不重播；缓存命中后下次开播即刻平衡；`AppLog` 记耗时；预读下一首可提前排队（优化，不作承诺） |
| 测量结果迟到跨曲 | 错曲被应用增益 | 按 assignment/generation 校验；迟到只写缓存不覆新曲（单测断言） |
| DataStore JSON map 膨胀 | 启动/写入变慢 | 上限 **5 000 首** + **FIFO 淘汰**（`addedAt` 最旧先删、重播不刷新）；缓存不进备份 |
| 老设备 API 22 兼容 | 老电视不可用 | 只用既有 Media3 AudioProcessor API 与既有解码路径；不引入新系统 API/权限；Q4 已裁决不做全库扫描/网络流抽样 |
| 旧用户迁移出错（旧 ON 变 OFF / 目标档错） | 升级后原响度归一失效或音量骤变 | 迁移单测四象限（ON/OFF/未写/幂等）+ 迁移目标 `-18 LUFS` 断言；旧 key 保留可回退 |
| **回滚** | — | 开关默认 OFF；删新 keys/缓存不伤旧数据；旧 `replayGainEnabled` key 保留不读 ⇒ 回退代码即恢复旧开关值；新开关关掉即原声 |

---

## 十、交付 DoD（验收清单）

- [ ] Q1（已裁决：合并）已落地：旧「响度归一」开关行/文案/公开面已删，旧 `replayGainEnabled=true` 迁移为 音量平衡 ON + 目标 -18 LUFS（单测覆盖）
- [ ] Q2（已裁决：LUFS 整数档）已落地：`volume_balance_target_lufs`（-23…-12、默认 -16）取代百分比键；预设芯片 + 1 LUFS 步进拉杆
- [ ] Q4（已裁决：开播按需抽样 + 原声兜底 + 缓存 FIFO）已落地：无标签本地曲目开播先原声 → 测得后不重播平滑切到目标增益并写缓存；再次播放命中缓存 0 抽样；缓存上限 5 000 首按 `addedAt` FIFO 淘汰；迟到结果只写缓存不覆新曲；不可测曲目保持原声
- [ ] Q5–Q8（已裁决：Q7 播放页不加控件、仅设置页且开关即全局生效；其余按推荐）已落地：K 加权 30 s 抽样 LUFS + 峰值；主播放器 + 跨淡副播放器；默认 OFF
- [ ] 设置页：开关 + 预设芯片 + 拉杆（右侧 `"-16 LUFS"`、1 LUFS 步进）可操作；TV D-pad 与手机触屏可用；关闭时拉杆置灰
- [ ] 设置页开关打开即全局自动生效（播放页不加控件；`NowPlayingScreen` / `NowPlayingBranch` 零改动、不建 `VolumeBalanceControl`）
- [ ] 默认值与默认开关按裁决；重启保持；备份/恢复包含新设置
- [ ] 大声曲衰减、小声曲提升**到目标值**（Q3：不被峰值截断；有一组可复现的两曲对比记录/日志）
- [ ] 末端限幅器生效：满幅峰值 + 提升增益时输出样本 ≤ -1 dBFS（无硬削波）；限幅深度日志可查
- [ ] 换曲/开关/拖杆无爆音；跨淡两曲各自平衡；关闭后与原声一致
- [ ] 不可测曲目保持原声 0 dB、不被乱处理；日志可查每曲决定与 L2 测得耗时/是否应用
- [ ] 新增单测全绿；既有门禁全绿；lint 0 error；全量单测通过
- [ ] 手机验证完成；电视由所有者本人验收通过
- [ ] 版本号已提升：`app/build.gradle.kts` `versionCode 246 → 247`、`versionName "2.40.6" → "2.40.7"` + 注释一行；`CHANGELOG.md` 新增 `[v2.40.7]` 节；`docs/technical-overview.md` §10.490 记版本号变更
- [ ] `CHANGELOG.md`、`docs/technical-overview.md` §10.490、本文状态更新；`python scripts/check_doc_parity.py` 0 差异

---

## 版本记录

## V1.0 (2026-12-25)
- **变更类型**: 新增文档
- **变更内容**: 初稿——音量平衡（目标响度归一）开发方案：需求口径、现状盘点、必须同步补齐的功能/设置项、增益与管线/测量/缓存/UI 设计、待裁决 Q1–Q8、分阶段施工、文件清单、测试门禁、风险回滚与 DoD。

## V1.1 (2026-12-25)
- **变更类型**: 修改（裁决回填）
- **变更内容**: Q1 裁决「响度归并（并入）音量平衡」——新增 §4.4.1（旧 `settings_replay_gain` 行/文案/公开面/快照字段删除、旧 `replayGainEnabled=true` 一次性迁移为 ON + 目标 40% = -18 LUFS、内部标签底座与门禁保留、回滚方式）；同步更新 §〇 摘要、§三 A5/B 表、§4.3 增益路径表与 `writeLocked`、§4.4 关系表、§五 Q1、§六阶段 1/2/4、§七文件清单、§八测试（新增 `VolumeBalanceMigrationTest`）、§九风险回滚、§十 DoD。

## V1.2 (2026-12-25)
- **变更类型**: 修改（裁决回填）
- **变更内容**: Q3 裁决「允许扩大、调到指定的目标值」——提升上限与衰减对称 ±24 dB（取消 +6 dB 默认帽与「按峰值截断增益」；`volume_balance_max_boost_db` 默认 24，仅可选高级）；削波保护改为 `BalanceGainProcessor` 末端前视峰值限幅器（ceiling -1 dBFS、前视 ~5 ms、释放 ~120 ms、零分配、输出永不过限）+ 限幅深度日志/`estLimitDb`；同步更新 §〇 摘要（新增第 6 条）、R2、§三 A4/B/C、§4.1、§4.3、§4.4.1、§4.5、§五 Q3（已裁决）、§六阶段 0/1/2、§七文件清单、§八单测、§九风险、§十 DoD。

## V1.3 (2026-12-25)
- **变更类型**: 修改（裁决回填）
- **变更内容**: Q2 裁决「主刻度改目标响度（LUFS）整数档」——`volume_balance_target_lufs`（-23…-12、步进 1、默认 -16）取代 `volume_balance_target_pct`；预设芯片 广播 -23 / 参考 -18 / 标准 -16 / 流行 -14 / 响 -12；拉杆 TV 左右键与手机步进改为 ±1 LUFS；百分比仅派生显示 `pct=(lufs+24)/15×100`（-18 ⇔ 40%）并用于旧口径迁移换算（旧 ON → `target_lufs=-18`）；同步更新 §〇 摘要（新增第 7 条、重编号、UI 描述）、§一 R1/R3、§三 A5/B 表（键名/默认/备注）、§4.1、§4.3 协调者收集项、§4.4 关系表、§4.4.1 迁移、§4.5 步进、§4.7 设置页与播放页文案、§4.8 日志示例、§五 Q2（已裁决）、§六阶段 0/1/2/4、§七文件清单、§八单测与真机验收、§九风险、§十 DoD。

## V1.4 (2026-12-25)
- **变更类型**: 修改（裁决回填）
- **变更内容**: Q4 裁决「无标签曲目＝开播按需抽样（L2）四步」——① 打开/切到该曲播放时抽样参数；② 抽样期间按原声（0 dB）播放、测得后不重播平滑切到目标增益；③ 测得参数写入缓存、下次播放不再抽样；④ 缓存上限 `LOUDNESS_CACHE_MAX = 5000` 首、**FIFO 淘汰**（`addedAt` 最旧先删、重播不刷新）；不做全库后台扫描与网络流抽样（删 `volume_balance_auto_analyze` 设置项）；同步更新 §〇 摘要（新增第 8 条、重编号）、§三 A1/A7/B 表/C、§4.2（L2/L3 与 Q4 流程）、§4.3 协调者、§4.4 关系表、§4.5 边界、§4.8 日志、§五 Q4（已裁决）、§六阶段 0/2/3、§七文件清单、§八单测与真机验收、§九风险、§十 DoD。

## V1.5 (2026-12-25)
- **变更类型**: 修改（裁决回填）
- **变更内容**: Q5–Q8 裁决回填——**Q7：播放页不增加任何控件**，仅设置页提供开关 + 预设芯片 + 拉杆，开关打开（或拉杆调整）即全局自动生效；Q5 按推荐 A（K 加权集成 LUFS 30 s 抽样 + 样本峰值，纯 Kotlin）；Q6 按推荐（主播放器 + 跨淡副播放器、MV 不纳入）；Q8 按推荐（默认 OFF）；同步更新 §〇 摘要（第 4 条与第 3 条门禁表述）、§一 R3、§三 A9/B 表、§4.7（播放页块改为「零改动、不建 VolumeBalanceControl」）、§五（全部已裁决、无待裁决项）、§六阶段 0（已完成）/阶段 4（仅设置页）、§七文件清单（删 VolumeBalanceControl.kt / NowPlayingScreen.kt 改动，NowPlayingBranch 不改）、§十 DoD。本文自此 Q1–Q8 全部裁决完毕，按本文实施。

## V1.6 (2026-12-25)
- **变更类型**: 修改（补充计划）
- **变更内容**: 按所有者指示补「版本号提升计划」：本功能为新增功能，实施阶段 5（验证与收尾）时提升软件版本号 `app/build.gradle.kts` `versionCode 246 → 247`、`versionName "2.40.6" → "2.40.7"`（口径 `185 + 次版本号`）并加注释一行；`CHANGELOG.md` 新增 `[v2.40.7]` 节（只写做了什么）、`docs/technical-overview.md` §10.490 记版本号变更；`README.md` 无版本号不改；本次方案回填**不动版本号/CHANGELOG**；同步更新 §〇 摘要（新增第 10 条）、§六阶段 5、§七文件清单、§十 DoD。
