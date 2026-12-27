# 音量平衡（目标响度归一）开发方案

> **状态**：✅ **已实施（2026-12-26，版本 v2.40.7 / versionCode 247）** —— 落地记录见 `docs/technical-overview.md` §10.490；`CHANGELOG.md` `[v2.40.7]`；单测与门禁已跑绿，**电视真机验收待所有者本人执行**。以下为方案 v1.17 原文（定稿时只定方案、未写代码）：**Q1–Q9 全部已裁决（2026-12-25）**；v1.17 = 2026-12-26 第 9 轮全文审阅订正（审阅记录与版本历史见 `docs/archive/volume-balance-review-log.md` §二十）——🔴 **OFF 快路径仍走固定 N 帧延迟线**（bit-exact = `out[i+N] == in[i]`，⛔ 不得绕过延迟线；并修正 `limiterActive` 与快路径条件不等价导致 `smooth<1f` 时跳过斜坡的漏洞）· 🔴 **`queueEndOfStream()` 改为排空延迟线剩余 N 帧**（⛔ 不再丢弃尾部）· 🟠 `Result.Measured` 补 `partial` / `analyzedMs`（`partial` 日志可落地）· `GainTarget.takeLimitDepthDb()` 由协调者 `commit` 取走并打 W 日志 · `TRANSIENT_FAILS_BEFORE_MARK = 3` 定义 · 补 helper（`rememberLocalSource` / `isAssigned` / `refreshAssignmentsLocked`）与 L1 决策日志片段 · `init` 收集器不再每次发射清 `transientFailures` / `decisionLogged` · `writeVolume` 的 `Assignment.fadeFactor` 精确写法 · `LoudnessEntry.kt` 补进 §七 文件清单 · `SettingSliderRow` import 补 `VolumeBalance` · `ReplayGainStateTest` 补 `volumeBalanceLoudnessFlow()` stub + 行号校正 · §七 / §八 / §十 同步 · v1.16 = 2026-12-26 第 8 轮全文审阅订正（审阅记录与版本历史见 `docs/archive/volume-balance-review-log.md`）——🔴 **限幅器只在 ON 时介入**（OFF 逐样本 bit-exact 旁路，不再压 0 dBFS 原声）· 🔴 **限幅攻击改前视窗口内线性斜坡**（零过冲不变，消除峰值前 5 ms 的增益阶跃/咔哒）· 🟠 失败分档按抛出位置区分 `createDecoderByType` 的 `IOException` / `finally` 清理 `sampling` / FAILED 同步写内存 / `takeLimitDepthDb` 跨线程同步 / 8 s 超时有限 dequeue · 🟡 `j` 索引口径统一 / 审阅记录拆出 · v1.15 = 2026-12-25 第 7 轮全文审阅订正（§十八）——🔴 **限幅器攻击改「瞬时」**（限速版在 `flush()` 后必然越界 ⇒ 切歌/seek 开头硬削波爆音）· 🔴 **失败分流拆三档**（「文件暂时打不开」不再被永久标 FAILED）· 🟠 `reset()` 语义 / 「旁路」措辞 / 「换曲首帧前就位」承诺三处写实 · 🟡 10 项细节订正 · v1.14 = 2026-12-25 第 6 轮（终审）全文审阅订正（§十七）· v1.13 = 2026-12-25 第 5 轮全文审阅订正（§十六）· v1.12 = 第 4 轮全文审阅订正（§十五）· v1.11 = 第 3 轮全文审阅订正（§十四）· v1.10 = 第 2 轮全文复审订正（§十三）· v1.9 = Q9（所有者指示）：响度分析缓存的统计与清除统一放「设置 → 缓存管理」页 卡⑥（§12.10）· v1.8 = 2026-12-25「完善到可开发层次」新增 §十二（开发级细节：类骨架 / DataStore 实名键 / 算法系数 / 接线片段 / 双语文案 / 单测锚点）· v1.7 = 2026-12-25 第 1 轮全文审阅订正（见 §十一） · **2026-12-27 补记**：网络曲抽样源优先级修正——`samplingSourceFor(song)` 让 `streamUrl` 优先、网络曲的 `path`（来源平台虚拟路径）不作抽样源；落地见 `docs/technical-overview.md` §10.490。
> **版本**：v1.17 —— 2026-12-26：第 9 轮全文审阅订正（审阅记录与版本记录见 `docs/archive/volume-balance-review-log.md`）——🔴 OFF 快路径走固定 N 帧延迟线（`out[i+N] == in[i]`）+ 修正 `limiterActive` 与快路径条件不等价的 `smooth<1f` 漏洞 · 🔴 `queueEndOfStream()` 排空剩余 N 帧（不再丢弃尾部） · 🟠 `Result.Measured` 补 `partial` / `analyzedMs` · `GainTarget.takeLimitDepthDb()` 由协调者 `commit` 取走 · `TRANSIENT_FAILS_BEFORE_MARK = 3` · helper 方法补全 + L1 决策日志片段 · collector 不再每次发射清 `transientFailures`/`decisionLogged` · `writeVolume` 的 `Assignment.fadeFactor` 写法 · `LoudnessEntry.kt` 补进 §七 · `SettingSliderRow` import 补 `VolumeBalance` · `ReplayGainStateTest` stub + 行号校正 · §七 / §八 / §十 同步 · v1.16 —— 2026-12-26：第 8 轮全文审阅订正（审阅记录与版本记录见 `docs/archive/volume-balance-review-log.md`）——🔴 限幅器 OFF 旁路（`GainTarget.setLimiterEnabled`；`!limiterOn && smooth == 1f && targetGain == 1f` ⇒ bit-exact 透传）· 🔴 攻击改前视线性斜坡（`g[j] = min(a[j], min_{k=j+1..j+N}(a[k] + (k−j)/N·(1−a[k])))`，释放仍一阶指数）· 🟠 失败分档按抛出位置（`createDecoderByType` 的 `IOException` = 永久）· `sampling.remove` 进 `finally` · FAILED 同步写内存 `loudness` · `minEnv` / `takeLimitDepthDb` 锁同步 · dequeue 有限超时 + 可注入时钟 · 🟡 `j` = 输出帧索引 · v1.15 —— 2026-12-25：第 7 轮全文审阅订正（见 §十八 / 版本记录 V1.15）——🔴 §12.5.1 限幅包络**攻击改瞬时**（`env = min(env, wmin)`；限速 1/N 版在 `flush()` 后越界 ⇒ 16-bit 硬削波爆音，实测越界 70 帧 / 最大超出 1.0004）+ §12.5.1 零过冲证明重写 + §12.5.2 增「flush 后重入」回归门（含负向自证）· 🔴 §12.4.4 错误映射拆三档（文件不存在/权限/IO ⇒ `transient=true` **不落 FAILED**）+ §12.4.1 `Result.Failed` KDoc + §4.2 失败分流 · 🟠 §4.3 `reset()` 归 1.0 → 保留目标增益、OFF 态「旁路」→「透明透传（恒付 ~5 ms 延迟与逐帧开销）」+ §三 A6 / §4.5「换曲首帧前就位」→「转场回调内生效」 · 🟡 派生百分比补 UI 落点（`settings_volume_balance_value_pct`）、§12.6.1 锁边界补 `localSources`、§12.6.2 补 `release()` 清理、§12.6.3 `runCatching` 吞 `CancellationException` → `putLoudnessCatching`、§12.8 `:71`→`:69`、§4.3 斜坡帧数 1024→960、§12.7.5 排版示意与实施位置对齐、§4.4.1 等价性口径补「正增益标签曲目」 · v1.14 —— 2026-12-25：第 6 轮（终审）全文审阅订正（见 §十七 / 版本记录 V1.14）——🔴 §12.7.4 手机形态 `AdjustButton("-", enabled = …) { … }` 尾随 lambda 编译不过（该函数末参是 `enabled: Boolean`，须 `onClick = { … }` 具名；§十四「复核通过」该条判断有误）· 更新 §六/§十二 · v1.13 —— 2026-12-25：第 5 轮全文审阅订正（见 §十六 / 版本记录 V1.13）——🟡 §4.8 诊断日志口径与 §12.6.3 实际日志对齐（补 L1 标签决策日志落点）、§12.2 `lufsFromLegacyPct` 标注为防御性 helper（无实际调用方）、§12.7.4 新文件补全 import 清单 · v1.12 —— 2026-12-25：第 4 轮全文审阅订正（见 §十五 / 版本记录 V1.12）——🔴 §12.5.1 斜坡公式的 Kotlin 整数除法（`rampLeft / rampFrames` 恒 0 ⇒ 增益末帧跳变爆音）、§12.7.4 `SliderTrack(valueText: String)` 传 `null` 编译不过且手机形态漏显示「-16 LUFS」、§一 R4 计数与 §六阶段 3/4 过期值（`source` 字段 / `PlayerSettingsState` 加字段）；🟡 §七 `cleanupPlayer` 行号、Q9 后残留「可选状态行」、抽样窗口口径与 §12.4.4 对齐、§12.9 反引号收口 · v1.11 —— 2026-12-25：第 3 轮全文审阅订正（见 §十四）——修「照抄会坏」4 处：§12.4.4 代码行内中文括注、§12.5.2 `===` 断 Float、§12.8 ④/§八 的 `ReplayGainStateTest` 断言口径（实为**一处** `0.5011872f`（`:68`），`:71` 不用改）、§12.6.2 补 `RoadmapPreferences.setReplayGainEnabled` 死代码删除；修文档自身：版本记录 V1.10/V1.9 乱序归位、§十三「基准」句（HEAD 只是 v1.6 提交，v1.7–v1.9 在工作树）、§十三 设备型号 9R65 → **9R54_G8S**、`:1333` 反引号不闭合；行号校正（`createCrossfadePlayer` :266-**285** ×3 处、`AdjustButton` :624）。复核通过：§12.4.2 K 加权**公式**逐步复算复原标准系数（<1e-9）、§12.6.3 骨架逐条编译自检、§12.7 组件/令牌/签名存在性、门禁判据与 `CacheInventory` `datastore` 登记项 · v1.10 —— 2026-12-25：第 2 轮全文复审订正（见 §十三）——🔴 `maybeScheduleSampling` 骨架重写（`val source` 在 lambda 内赋值编译不过、协程起在 IO ⇒ `player.volume` 跨线程抛 `IllegalStateException`、日志 `${...}` 残留），新增 §12.6.1 末「线程铁律」；`Assignment` 补 `fadeFactor`（测量迟到不再打断淡入）；`TRANSIENT_FAILS_BEFORE_MARK` 归位 companion object；§12.7.2 给出 `createCrossfadePlayer()` **完整替换体**（补回被 `...` 略过的 FLAC 熔断 + DSD 对称，否则老电视崩溃修正回归）；§12.10.2/12.10.3 按现测行号订正（卡序 `:169/:192/:217/:285/:314`、`cleanupPlayer :246-261`、4 处 DataTail 调用全补、`SettingActionButton` 的 `enabled=false` 仍会响应 OK ⇒ onClick 自判）；`VolumeFillBar` 是 private ⇒ 轨道改方案 A 自写；抽样 8 s 超时改为「已结算 ≥1 块即出部分结果」；G7-B 受检名单表述订正、`kotlin.math.pow` import 补齐 · v1.9 —— 2026-12-25：Q9 回填（`CacheSettingsSection.kt`：只读概况 `已测 N 首 · 约 X` +「清除响度分析缓存」按钮；§12.10）；`SettingsCoverageGateTest` 分组卡计数 48 → 49 同轮改测本；`CacheInventory` 不登记（DataStore JSON 键非文件，避免双计）；§三 B/C、§4.6–4.8、§五、§六阶段 4、§七、§八、§十、§十二同步 · v1.8 —— 2026-12-25：完善到可开发层次（新增 §十二）——DataStore 实名键与 Flow 名、响度缓存改只存 L2 实测 `{lufs, peakDb?, algoVer, addedAt, failed}`（L1 标签不落缓存）、设置页状态改 `PlayerSettingsSection` 内直采两 Flow（不再扩 `SettingsSection` 巨型参数类）、`GainTarget` 接口 + 处理器注册表、`prepareFor` 先于 `commit`、K 加权系数公式与块/门限公式、前视限幅逐帧算法（`wmin[j]=min(a[j..j+N])` + 包络）、中英双语文案全文、单测断言数值、§12.8 既有测试适配、§12.9 施工核验 checkpoint · v1.7 —— 2026-12-25：第 1 轮全文审阅订正（见 §十一 / 版本记录 V1.7）——校准 `BackupData`、`SettingsComponents` 行号、`MvPlaybackScreen` 路径等；接线清单补 `SettingsScreen.kt` / `PlayerManager.kt:150-153` / `PlaybackPreferencesSnapshot`；补跨淡副播放器逐实例处理器接线与「L1 读取在途不排 L2」；触控口径改 `portraitTouchTarget(48.dp)`；单测 4200+ 例、工时 5.5–7 人日 · v1.6 —— 2026-12-25：补充「版本号提升计划」（实施阶段 5 将 `app/build.gradle.kts` 升 `2.40.6 → 2.40.7` / `versionCode 246 → 247`，同步 `CHANGELOG.md` `[v2.40.7]` 与 `technical-overview.md` §10.490；本次方案回填**不动**版本号；§〇 / §六阶段 5 / §七 / §十） · v1.5 —— 2026-12-25：Q5–Q8 裁决回填（Q7：播放页不增加控件、仅设置页开关 + 拉杆且开关打开即自动生效；Q5 按推荐 A：K 加权 30 s 抽样 LUFS + 峰值；Q6 按推荐：主播放器 + 跨淡副播放器、MV 不纳入；Q8 按推荐：默认 OFF） · v1.4 —— 2026-12-25：Q4 裁决回填（无标签曲目＝开播按需抽样 L2：抽样期间原声播放、测得参数后瞬时平滑切换并写缓存、缓存上限 5000 首 FIFO 淘汰；不做全库后台扫描与网络流抽样；删 `volume_balance_auto_analyze`） · v1.3 —— 2026-12-25：Q2 裁决回填（主刻度改「目标响度 LUFS 整数档」-23…-12、默认 -16、步进 1 + 预设芯片；百分比仅派生显示/迁移换算） · v1.2 —— 2026-12-25：Q3 裁决回填（允许扩大、调到目标值；取消 +6 dB 小帽、增益范围对称 ±24 dB；削波由末端前视峰值限幅器保护） · v1.1 —— 2026-12-25：Q1 裁决回填（合并为单一「音量平衡」+ 旧开关迁移 + 删旧入口） · v1.0 —— 2026-12-25：初稿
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
   手机端步进按钮（触控走 `portraitTouchTarget(48.dp)`：竖屏 56dp ≈ 45.9 物理 dp，见 §4.7）。设置页放 PLAYBACK 卡②（应用内音量行下方）。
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
9. 施工分 5 阶段（§六），预计 5.5–7 人日（阶段合计 1 + 1.5 + 1.5–2 + 1 + 0.5–1，含限幅器与限幅单测）；**默认不开**（沿用旧响度归一默认 OFF 先例）；
   关闭开关 / 删新 key 即可无痛回滚。
10. **版本号提升计划（所有者 2026-12-25 指示）**：本功能为新增功能，实施完成（阶段 5）时把软件版本
     **`2.40.6 → 2.40.7`**、**`versionCode 246 → 247`**（口径 = 185 + 次版本号；见 `app/build.gradle.kts:263`），
     `CHANGELOG.md` 新增 `[v2.40.7]` 节、`docs/technical-overview.md` 记 §10.490；**本次只写方案文档，暂不改版本号 /
     CHANGELOG**（方案阶段不写代码，§六 阶段 5）。
11. **Q9 已裁决（2026-12-25，所有者指示）：响度分析缓存的统计与清除统一放「设置 → 缓存管理」页** ——
    `CacheSettingsSection` 新 卡⑥「响度分析缓存」：只读 `已测 N 首 · 约 X（上限 5000 首）` +「清除响度分析缓存」按钮（`enabled = count > 0`，只清 L2 实测 map、不动 L1 标签 map）；
    **音量平衡设置区与播放页不放统计/清除**；`CacheInventory` 不登记（DataStore JSON 键非文件，避免双计；§12.10）。
12. **v1.16 订正（2026-12-26 第 8 轮全文审阅，见 `docs/archive/volume-balance-review-log.md` §十九）—— 开工前必须按此实现**：
    - 🔴 **限幅器只在音量平衡 ON 时介入**（`GainTarget.setLimiterEnabled` + 处理器 `@Volatile limiterOn`；`!limiterOn && smooth == 1f && targetGain == 1f` ⇒ bit-exact 透传）——
      否则 OFF 时 0 dBFS 母带仍会被压到 −1 dBFS，违背「关闭即原声」（§4.3 / §12.5 / §12.5.2）；
    - 🔴 **限幅器攻击改为前视窗口内线性斜坡**（`g[j] = min(a[j], min_{k=j+1..j+N}(a[k] + (k−j)/N·(1−a[k])))`，释放仍一阶指数）——
      保留零过冲与 `flush()` 后不越界，同时消除瞬时攻击在峰值前 5 ms 的一帧增益阶跃/咔哒（§12.5.1 / §12.5.2）；
    - 🟠 `createDecoderByType` 的 `IOException` 属**永久**无解码器（按抛出位置分流，不看异常类型）；`sampling.remove(key)` 进 `finally`；
      `Failed` 标记同步写内存 `loudness`；`takeLimitDepthDb` / `minEnv` 用锁或原子量同步；`LoudnessAnalyzer` 所有 dequeue 用有限超时 + 可注入时钟。
13. **v1.15 订正（2026-12-25 第 7 轮全文审阅，留痕见 `docs/archive/volume-balance-review-log.md` §十八）—— 已被 v1.16 进一步修订**：
    - 🔴 失败分流拆三档：文件不存在 / 权限 / IO 失败归 `transient = true`（不落缓存、不落 FAILED）；
    - 🔴 原「每帧 ≤ 1/N」攻击限速在 `flush()` 后越界（实测 70 帧超 ceiling）⇒ v1.16 已改为前视线性斜坡（同样零越界、无阶跃）；
    - 🟠 `reset()` 保留目标增益、OFF 态非真旁路（恒付 ~5 ms 延迟）、换曲增益在**转场回调**内生效；🟡 需求 R1「可用百分比」补 UI 落点。
14. **v1.17 订正（2026-12-26 第 9 轮全文审阅，见 `docs/archive/volume-balance-review-log.md` §二十）—— 以本轮为准**：
    - 🔴 **OFF 快路径保留固定 N 帧延迟线**（bit-exact 是「延迟 N 帧后逐样本相等」`out[i+N] == in[i]`，⛔ 不是零延迟直通）；并修正 `limiterActive = limiterOn || smooth > 1f || targetGain > 1f` 与快路径条件不等价的问题（`smooth < 1f` 的 ON→OFF 衰减斜坡仍须乘增益 + 走延迟线，仅限幅包络不介入）；
    - 🔴 `queueEndOfStream()` **排空**延迟线剩余 N 帧（尾窗按 `a=1` 收尾），⛔ 不得丢弃（否则每曲丢最后 ~5 ms、跨淡/gapless 接缝截尾）；
    - 🟠 `Result.Measured` 补 `partial` / `analyzedMs`（超时出部分结果的 `partial=true` 日志可落地）；`GainTarget.takeLimitDepthDb()` 由协调者 `commit` 取走并写 W 日志；`TRANSIENT_FAILS_BEFORE_MARK = 3` 显式定义；§12.6.2 补 `rememberLocalSource` / `isAssigned` / `refreshAssignmentsLocked` 三个 helper 与 L1 决策日志片段；collector 不再每次发射清 `transientFailures` / `decisionLogged`；`writeVolume` 的 `Assignment.fadeFactor` 写法修正（不覆盖淡入中的系数）；🟡 `LoudnessEntry.kt` 补进 §七 文件清单、`SettingSliderRow` import 补 `VolumeBalance`、`ReplayGainStateTest` 补 `volumeBalanceLoudnessFlow()` stub 与行号校正、§12.4.4 step 1 `file://` 处理、§12.8 门禁措辞。

---

## 一、需求口径（把话钉死）

| 编号 | 需求原话 | 本文口径 |
|---|---|---|
| R1 | 设定一个基础音乐音量值（可以用百分比） | 新偏好 `volume_balance_target_lufs`：Int，`-23 … -12 LUFS`、步进 1、默认 **-16**（Q2 已裁决改 LUFS 刻度；百分比**作派生副显示**呈现给用户 —— `pct=(lufs+24)/15×100`，在拉杆行右侧数值下方以小字显示「≈ 53%」，满足「可用百分比」的原始诉求）。它**不是**系统音量，也**不是**现有「应用内音量」（`settings_app_volume`，0–1，默认 1） |
| R2 | 声音大的缩小、声音小的扩大到这个值 | 每曲 `gainDb = clamp(targetLufs − trackLufs, −24, +24)` → 线性 `10^(gainDb/20)` 乘到 PCM；**必到目标值**，末端前视限幅保不削波（§4.1 / §4.3，Q3 已裁决） |
| R3 | 设置页、播放页各有开关 + 拉杆（右侧显示数值） | **Q7 已裁决（2026-12-25）：仅设置页提供** —— 开关 + 预设芯片 + 拉杆行（滑轨 + 右侧 `"-16 LUFS"` 文本）；**播放页不增加控件**，设置页开关打开（或拉杆调整）即全局自动生效（协调者订同一 prefs 即时应用，§4.7） |
| R4 | 同步必须增加什么功能、什么设置项 | §三 单列（A 必须功能 **11 项**、B 必须设置项、C 建议可选 **5 项**；v1.12 按现明细校准） |

---

## 二、现状盘点（与本次直接相关的既有设施）

| 设施 | 位置 | 现状 | 对本次的意义 |
|---|---|---|---|
| 主 ExoPlayer 与音频链 | `player/PlaybackService.kt:379-434` | 自定义 `RenderersFactory.buildAudioSink`：`DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(pcmFallback.processor, spectralMaskProcessor))`（`:416-428`）；非 16-bit 立体声时 `SpectralMaskProcessor` 旁路 | 新处理器插进这条链的**末尾**；`[PcmFallbackChannel.processor（PcmTapProcessor）, SpectralMaskProcessor, BalanceGainProcessor]` |
| 跨淡副播放器 | `player/CrossfadeController.kt:266-285` | 单独的 ExoPlayer，**默认 renderers / 默认 AudioSink，无任何处理器** | **必须同样装处理器**，否则跨淡期间第二首不参与平衡 |
| MV 播放器 | `ui/components/MvPlaybackScreen.kt:163-168` | 独立 ExoPlayer（`remember(context)` 页面级复用） | 不纳入本次（§4.4） |
| 唯一音量写者 | `player/ReplayGainController.kt` | `writeLocked`（`:156-167`）：`volume = (appVolume × replayGainLinear(db) × fadeFactor).coerceIn(0f,1f)`；正增益恒 1.0（只减不增）；按 player 的 `Assignment(songKey, generation, appVolume)` 隔离；`prepareFor`（`:92-117`）下一首预读标签；`commit`（`:120-127`）绑定当前曲 | 扩展它做平衡增益的协调者；**它仍是 `player.volume` 唯一写者**（门禁不变） |
| 增益数学与门禁 | `ReplayGainController.replayGainLinear`（`:173-181`）；`ReplayGainGateTest`（唯一写点）、`ReplayGainMathTest`、`ReplayGainStateTest` | `db ∈ -24..24` 合法，否则 1.0 | 新平衡数学同款 NaN/越界防护；新门禁 `VolumeBalanceGateTest` |
| 标签读取 | `backend/local/ReplayGainTagReader.kt:15-285`、`AudioHeaderSource.kt:22-116` | 有界 ≤1 MiB 头读取；需 HTTP Range 206；ID3 / FLAC / Ogg(Opus/Vorbis)；track gain 优先于 album gain；`ReplayGainInfo(dB, source)` **无峰值字段** | 复用；标签→LUFS 反推（§4.2）；峰值若需要则加字段 |
| 曲目持久化 map | `data/prefs/RoadmapPreferences.kt:40-59,252-253` | `replayGainMapFlow()` / `putReplayGain(key, info)`：DataStore JSON map，键 = `SongKeys.stableKey(song, SongSourceIdentity)` | 新响度缓存走**同款** key 与 map 模式 |
| 偏好与备份 | `data/prefs/AppPreferences.kt:1535-1542`（`keyAppVolume` DataStore float）；`PlayerPrefs.kt:21-22`；备份 = `AppPreferences.BackupData`（`:2526-2559`）、`exportBackupData()`（`:2567-2609`）、`importBackupData()`（`:2615-2765`）；Gson `backupGson` + `data/model/AppSettings.kt` | `AppSettings` 内带默认值的字段随备份自动走；**`appVolume` / `crossfadeEnabled` 现不在备份里** ⇒ 新键进备份是**新增显式备份字段**，不是照抄现成模板 | 新 prefs + `BackupData` 显式字段（旧备份缺字段回落默认，见 `AppSettings` 头注的 Gson 前向兼容约束） |
| 接入示例 | `PlayerViewModel.kt:78-84,114`（`appVolume` stateIn + setter + collect → `PlayerManager.applyAppVolume`）；`PlayerManager.kt:158,502-506` | Flow→ViewModel→Manager 的既有三件套 | 新 prefs 照搬 |
| 响度归一开关 | `RoadmapPreferences.replayGainEnabledFlow()`（DataStore 键实名 `roadmap_replay_gain_enabled`，`RoadmapPreferences.kt:252`，在 **roadmap** 那个 DataStore，不在 `AppPreferences`）；UI `PlayerSettingsSection.kt:108-113`（字符串 `settings_replay_gain`「响度归一」） | 默认 OFF；只有衰减、只有标签来源 | **已并入音量平衡（Q1 裁决：合并，§4.4.1）**；旧开关行/文案/公开面删除 + 一次性迁移 |
| 离线解码先例 | `player/DemucsSeparator.kt:597`（`decodeAudioToTempFile`：MediaExtractor + MediaCodec → 44100 立体声 PCM） | 已有成熟解码路径 | 响度抽样测量复用此做法 |
| 设置页组件 | `ui/screens/settings/SettingsComponents.kt`：`SectionTitle` `:63`、`SettingsGroupCard` `:79`、`SettingSwitch` `:281`、`SettingsHint` `:317`、`AdjustButton` `:618`、`SettingsChip` `:649`、`SettingsChipRow<T>` `:697`、`SettingsInfoRow` `:743` | 无 Slider | 开关直接复用 `SettingSwitch`；拉杆需新组件 |
| 设置页样例行 | `PlayerSettingsSection.kt:38-70`（`PlayerSettingsState/Actions`）、`:88-92`（`writePref` 直写快捷方式）、`:171-208`（应用内音量 `− / 60% / +` 行） | 参数已收窄，注释禁止再给 `SettingsBranch` 加巨型参数 | 新行沿用 `writePref`；需上行的状态才加 `PlayerSettingsState` 字段 |
| 播放页样例 | `NowPlayingScreen.kt:630-690`（横屏歌词工具条，`VolumeControl` 在 `:685`）、`:246`（`appVolume` 参数）、`:1762`（`NowPlayingPortrait`）、`:1900-1912`（竖屏图标行）、`:2699`（`PortraitMoreMenu`）；`NowPlayingBranch.kt:216` | `VolumeControl` 已有 TV 单焦点/手机步进两种形态 | 新控件复用该交互模型 |
| 音量 OSD 控件 | `ui/components/VolumeControl.kt:45,75,94-124,286` | TV：单 `FocusableSurface`，聚焦展开、`onPreviewKeyEvent` 左右 5% 步进、边界返回 false 释放焦点；手机：展开成 `− / % / +` 真按钮、3 s 自动收起；`VolumeFillBar` `:286` | 设置页拉杆控件（`SettingSliderRow`）的直接交互模板（Q7：播放页不加控件） |
| 门禁 | `SettingsCoverageGateTest`（12 分区 / 3 组 / 48 分组卡硬计数；v1.9 加卡⑥ ⇒ 同轮改 49，§12.10.5）、`SettingsValueWidthGateTest`、`SettingsSectionWiringGateTest`、`SettingsRowWidthScanTest`、`SettingsGroupCoverageTest`、`NowPlayingLandscapeGateTest`、`PortraitNowPlayingGateTest`、`TvNowPlayingFeedbackGateTest`、`SmallTouchTargetScanTest`（判据是「`<40dp` 的 `.size()` 元素直接挂 `clickable`」，**不是「≥48dp」门禁**；触控口径看 `docs/conventions-adaptive-ui.md` §6.1）、`StringsKeyParityTest`（中英键集+占位符一致） | — | 新增行/控件必须全部跑绿（§八） |
| 其它 | 无 LUFS/RMS 响度分析；无 `LoudnessEnhancer` / `DynamicsProcessing`；无派生音频数据的 Room 表；Media3 **1.2.1** | — | 测量/缓存均为新增 |

---

## 三、必须同步补齐的功能与设置项（回答需求 3）

### A. 必须同步做的功能（缺了就不是可用功能）

1. **曲目响度数据 + 缓存**（`LoudnessAnalyzer` + DataStore map，§4.2）——
   没有「每首曲的响度」就没有「缩小/扩大」的基准；标签优先（L1）、**开播时按需抽样自测**（L2，Q4 已裁决；2026-12-26 修订：抽样范围含网络 / NAS HTTP 流）：
   测量期间原声播放，测得后平滑切到平衡并写缓存（再次播放直接命中、不再抽样）；不可读/不可测（无解码器、源彻底打不开）→ 永久原声 0 dB；临时测量失败（解码实例忙/超时）→ 不写缓存、下次开播重试（§4.2）；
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
   换曲增益在**转场回调**（`onMediaItemTransition`）生效，允许首帧偏差（口径见 §4.5「换曲时序」）；
   跨淡两首各按各的响度平衡。
7. **未测得曲目的明确行为**（§4.2 / §4.4，Q4 已裁决）——开播时先按原声（0 dB）播放，后台抽样；测得即平滑应用；
   不可测/不可读（无解码器、源彻底打不开）永久原声 0 dB，不猜、不默认套标签；描述文案说明「首次播放前几秒可能尚未平衡，之后自动平衡并记住」。
8. **持久化 + 备份导入导出**（§4.6）——新 prefs 进 `AppPreferences` + `BackupData` 备份字段（显式字段，新增）；
   响度缓存**不进**备份（可再生）。
9. **中英双语文案 + 触控/门禁适配**（§4.7 / §八）——`values/strings.xml` 与 `values-en/strings.xml` 同批加；
   手机端触控走 `portraitTouchTarget(48.dp)`（禁裸 44/48dp，`docs/conventions-adaptive-ui.md` §6.1）；设置页既有 source-regex 门禁同步（Q7 已裁决播放页不新增控件 ⇒ 播放页门禁无需改动）。
10. **诊断日志**（§4.8）——每曲决定一条 `AppLog`；旁路/格式不支持打一次日志，便于 TV 真机排障。
11. **响度分析缓存的统计与清除 → 统一放「设置 → 缓存管理」页 卡⑥（Q9 已裁决）**——只读概况（已测 N 首 · 约 X，上限 5000 首）+「清除响度分析缓存」按钮（只清 L2 实测 map，不动 L1 标签 map）；音量平衡设置区 / 播放页不放统计与清除（§12.10）。

### B. 必须新增/调整的设置项

| 偏好键 | 类型 / 范围 | 默认 | 位置 | 备份 |
|---|---|---|---|---|
| `volume_balance_enabled` | Bool | **false** | 设置页开关（Q7 已裁决：播放页无控件；打开即全局自动生效） | ✅ 进 `BackupData`（新增显式字段） |
| `volume_balance_target_lufs` | Int，`-23 … -12`（LUFS），步进 1 | **-16** | 设置页：预设芯片 + 拉杆（右侧显示 `"-16 LUFS"`）；播放页无入口 | ✅ |
| `volume_balance_max_boost_db` | Int dB，0–24（默认 24 = 不额外限制） | **24** | **可选高级**（默认不露 UI；暴露时作「最大提升」档位 6/12/24） | ✅ |
| `roadmap_volume_balance_loudness_map`（DataStore 实名，roadmap 库；v1.8 定稿） | JSON map `songKey → LoudnessEntry{lufs, peakDb?, algoVer, addedAt, failed}`；上限 **`RoadmapPreferences.LOUDNESS_CACHE_MAX = 5000`** 条；**只存 L2 自测**（L1 标签由 `roadmap_replay_gain_map` 即时反推，不重复落盘）；实名/代码见 §12.3.6 | 空 | 开播测量后自动写入；读侧 `flowOn(Dispatchers.IO)`（§4.2）；**统计与清除统一放「设置 → 缓存管理」页 卡⑥（Q9，§12.10）** | ❌ 不进备份 |
| 既有 `roadmap_replay_gain_enabled`（旧；代码名 `replayGainEnabled`） | Bool（roadmap DataStore，`RoadmapPreferences.kt:252`） | false | **退场**：首读迁移到 `volume_balance_enabled`（true → ON + 目标 -18 LUFS，§4.4.1）；旧开关行/文案删除 | 旧 key 留在 roadmap DataStore 不读，一个版本后清；不进备份 |

> 表格口径：`volume_balance_*` 键名以实际落码为准，但**键数/默认值/备份属性**按本表核对。
> 百分比（`pct = (lufs + 24) / 15 × 100`，-18 ⇔ 40%）仅派生显示/迁移换算，**不单独存 key**（Q2 已裁决）。
> Q4 已裁决**不设 `volume_balance_auto_analyze`**（不做全库后台扫描）；响度数据由开播按需测量生成（§4.2）。

### C. 建议 / 可选（v1 默认不纳入；未列入 Q1–Q9 裁决，要纳入须所有者点名）

- 响度分析缓存的**统计**（「已测 N 首 · 约 X」只读概况）—— **Q9 已定：放「设置 → 缓存管理」页 卡⑥**（`CacheSettingsSection.kt`）；**不是**音量平衡设置区状态行（该区不放统计）。
- **最大提升上限**（`volume_balance_max_boost_db`，默认 24、与衰减对称）作为可选高级项暴露到设置页（Q3 已裁决允许扩大，默认不设小帽）。
- ⛔ 全库**后台扫描**（原 Q4-C）：**Q4 已裁决不纳入**（改为开播按需自测 + 原声兜底 + FIFO 缓存）。
- 网络流**抽样拉取**（原 Q4-D）：~~Q4 已裁决不纳入~~ → **2026-12-26 修订：纳入**（所有者裁决「读不到参数就在播放时取数据计算」对网络曲同样适用）——`LoudnessAnalyzer` 走 MediaExtractor 网络 URL 重载（`SourceKind.HTTP_URL`），服务器不支持 seek 的流降级为从头分析；§4.2。
- 「清除响度分析缓存」动作 —— **Q9 已定：放「设置 → 缓存管理」页 卡⑥**（`SettingActionButton`，与缓存 FIFO 淘汰互补；§12.10）。
- 峰值写入 `ReplayGainInfo.peakDb: Float? = null`（JSON 加字段有默认值，向后兼容）。现状 `ReplayGainTagReader` 只读 `REPLAYGAIN_*_GAIN` / `R128_*`（`ReplayGainTagReader.kt:160-183`）不读 `REPLAYGAIN_*_PEAK` ⇒ L1 曲目暂无峰值，`estLimitDb` 仅 L2 实测曲可得（§4.1）。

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
  - 百分比只作**派生副显示**（v1.15 订正：§12.7.5 原先只在文案里说「百分比是派生显示」，UI 上却**一个落点都没有**，
    需求 R1 的「可用百分比」实际断链）⇒ **拉杆行右侧主数值 `-16 LUFS` 下方补一行小字 `≈ 53%`**（`pctFromLufs` 派生，
    不单独存 `volume_balance_target_pct`）；旧映射 `-24 + 15×pct/100` 只用于迁移换算（§4.4.1）。
- 标签换算（复用 `ReplayGainTagReader` 输出）：`REPLAYGAIN_*_GAIN` 的语义是「把该曲调到 ReplayGain 参考口径」，
  代码注释写明参考为 -18 dBFS（R128 已 +5 dB 对齐）。记常数 `RG_REF_LUFS = -18f`：
  `trackLufs ≈ RG_REF_LUFS − gainDb`；`目标增益 = gainDb + (targetLufs − RG_REF_LUFS)`（`targetLufs = -18` 时等于标签增益）。
- 增益上下限（**Q3 已裁决：允许扩大、调到指定值**）：
  - `MAX_CUT_DB = 24`；`MAX_BOOST_DB = 24`（与衰减**对称**；不再有 +6 dB 默认小帽）；
  - 到达目标后**不再按峰值截断**（截断会让静曲到不了「指定的值」）；峰值/削波改由末端限幅器保护（§4.3）；
  - `volume_balance_max_boost_db`（默认 24）只是可选高级上限（想保守的用户可调低到 6/12）；
  - 峰值 `peakDb` 仍记录/使用：只用于**预估限幅深度** `estLimitDb = max(0, peakDb + gainDb − CEIL_DB)`（`CEIL_DB = −1.0`），写日志（Q9：音量平衡设置区不放状态行；缓存概况统一在缓存管理页 卡⑥），不参与截断增益（**只有 L2 实测曲有样本峰值**；L1 标签曲现无峰值字段 ⇒ 不预估，只靠末端限幅实际压限）。
- 线性倍数 `linear = 10^(gainDb/20)`；`gainDb` 非有限 / 越界 → `linear = 1`（不猜）。
- **缓存里存「曲目响度（LUFS）+ 峰值」，不存增益**：拉杆一动不需要重扫缓存；同一曲只测一次。

### 4.2 曲目响度来源、优先级与缓存

| 优先级 | 来源 | 做法 | 覆盖范围 |
|---|---|---|---|
| L1 | 内嵌标签（ReplayGain / R128） | 复用 `ReplayGainTagReader`（有界 ≤1 MiB；要求 HTTP 206）→ 反推 `trackLufs`（§4.1） | 带标签的曲目（本地 + 部分 NAS 文件） |
| L2 | 自测 `LoudnessAnalyzer`（新，**开播时按需抽样**；Q4 已裁决；2026-12-26 修订覆盖网络流） | 抽样解码 ≤30 s（曲长 ≥60 s 跳过前 10% 避开静音前奏；≤30 s 取整首；30–60 s 取前 30 s，精确口径见 §12.4.4；HTTP 源 seek 失败降级从头分析）→ K 加权（BS.1770 前置 + RLB 二阶滤波）→ 400 ms 块（75% 重叠）→ -70 LUFS 绝对门 + -10 LU 相对门 → 集成 LUFS + 样本峰值 dBFS | 本地文件 / 已下载 / `song.path` 可读；网络 / NAS HTTP 流（`streamUrl`，无 L1 标签时） |
| L3 | 暂未测得 / 不可测 | 增益 = 0 dB（原声）；L2 测得后立即切换（见下「Q4 流程」）；不可测者永久 0 dB | 不可解码、无可读源等（网络流已纳入 L2，2026-12-26 修订） |

**Q4 已裁决（2026-12-25）无标签曲目流程**：
1. **开播触发**：打开/切到该曲开始播放时（`commit` / 播放起播）检查缓存与 L1 标签；**都无**且在 L2 可读范围内
   ⇒ 立即发起抽样测量（进 IO 单线程队列，并发 1；L1 反推即时可算，不走队列）。
   - ⚠️ **L1 读取在途时不得排队 L2**：`prepareFor` 的标签读取是异步的（`ReplayGainController.kt:92-117`，在途集合 `reading`），
     `commit` 常先到 ⇒ 该 key 仍在 `reading` 里或 L1 尚未定论时**先等 L1 结果**：L1 = TAG → 用 `trackLufsFromReplayGainDb(dB)` 即时算增益（**不写响度缓存**：标签已由 `replayGainMapFlow` 持久化，v1.8 定稿）；
     L1 = NONE → 才排 L2 抽样（否则带标签的曲目也会被白抽一遍）。
2. **测量期间按原声播放**：不等待、不阻塞播放；该曲先按 **0 dB 原声**播放（`linearGain = 1.0`）。
   抽样解码 ≤30 s 音频常见设备上通常 <1 s 完成、旧设备最坏几秒（实现时实测，耗时记入 §4.8 日志）。
3. **测得即应用 + 缓存**：测量完成（集成 LUFS + 样本峰值）→ 写入缓存 → 若该曲**仍在播**，
   立刻经 `BalanceGainProcessor` 斜坡（~20 ms）平滑切到目标增益（不重播、不 seek、不咔哒）；
   若结果到达时已切到别的曲 ⇒ **不应用到新曲**（按 assignment/generation 校验），但结果仍写入缓存（下次直接命中）。
4. **缓存命中**：下次播放该曲（含重启后）直接读缓存，**不再抽样**（同 `algoVer` 的 MEASURED 与 FAILED 条目都算命中）；`algoVer` 不一致才重测。

- **抽样解码**：MediaExtractor + MediaCodec → PCM（套路同 `DemucsSeparator.decodeAudioToTempFile`，`DemucsSeparator.kt:597`）；全程有界缓冲、可取消、不阻塞主线程；切歌不强行解绑当前测量（结果可复用），队列只保留最新请求避免堆积。
  - **失败分流（v1.15 拆三档；v1.16 改为按抛出位置分流）**：① **真·不可测**（无音轨 / mime 不支持 / 无解码器 —— `createDecoderByType` 抛出的 `IOException` 或 `UnsupportedOperationException` 也算此类）⇒ 不排队、落 FAILED 标记、永久原声 0 dB；
    ② **暂态失败**（解码实例忙 / 超时 / 可重试异常 / **文件不存在·权限·源读取 IO 失败**）⇒ **不写缓存**、打 W 日志、下次开播再试
    （同一 key 连续失败 3 次后写 `LoudnessEntry(failed = true)` 的 FAILED 标记避免每次开播都白试；FAILED 条目同样受 5000 上限约束）。
    ⛔ 「文件暂时打不开」**不得**归入 ①；⛔ 也**不能按异常类型**无脑把 `IOException` 全判暂态 —— `createDecoderByType` 的 `IOException` 是永久无解码器（§12.4.4 错误映射表）。
  - ⚠️ **解码器并发**：旧电视（API 22）开播该曲时「播放解码」与「抽样解码」同时进行，可能撞解码器实例上限 ⇒ 抽样单并发 1、用**音频**解码器、失败按上条回落原声；真机验收加「抽样期间播放不中断、不卡顿」。
- **缓存（Q4 已裁决）**：`RoadmapPreferences` 新 `volumeBalanceLoudnessFlow()` / `putLoudness(key, value)`（DataStore JSON map，键与 `replayGainMapFlow()` 相同）；
  值含 `lufs`、`peakDb?`、`algoVer`、`addedAt`（写入时毫秒时间戳，供 FIFO）、`failed`（FAILED 标记）；**不含 TAG 条目**（v1.8 定稿）；
  `algoVer` 变化即视为失效重测；**条目上限 `LOUDNESS_CACHE_MAX = 5000` 首**，写入超限时在同一事务内按 `addedAt` **最旧先删（FIFO，先进先出；重播/命中不刷新顺序，不是 LRU）**；缓存不进备份。
  ⚠️ 读侧：`replayGainMapFlow()` 同款写法是「每次 DataStore 发射都在**收集者上下文**里 Gson 全量解析」（`RoadmapPreferences.kt:233-246`），
  而 `ReplayGainController` 的 scope 是 `Dispatchers.Main.immediate`（`:42`）⇒ 5000 条 map（约 0.4 MB JSON）每次发射都在主线程解析会掉帧。
  新 map 的 flow 必须 `.flowOn(Dispatchers.IO)`（或解析一次存内存快照）；写侧 `dataStore.edit` 的整份序列化本就在 DataStore 的 IO 线程，别在主线程拼 JSON。
- **精度定位**：抽样 LUFS 是**估计值**（典型 ±1–2 LUFS），文档和文案别写成「精确响度」。
- **不纳入（Q4 裁决）**：全库后台扫描（原 Q4-C）、网络流抽样拉取（原 Q4-D）—— 开播按需测量已覆盖本地曲目。

### 4.3 增益施加路径（架构关键决定）

**现状**：`ReplayGainController.writeLocked` 是 `ExoPlayer.volume` 唯一写者（`ReplayGainGateTest` 强制），
`raw = appVolume × replayGainLinear(db) × fadeFactor`，`coerceIn(0f,1f)`；正增益恒 1.0。

**设计：两条路径分工，同一时刻同一曲只生效一条**

| 状态 | `player.volume`（音量） | `BalanceGainProcessor`（PCM） |
|---|---|---|
| 音量平衡 **OFF** | `appVolume × fade`（原声） | **bit-exact 透传**（增益 1.0 且**限幅器旁路**；仍走固定 N 帧延迟线 ⇒ `out[i+N] == in[i]`）：⚠️ 不是把处理器摘掉 —— 处理器恒在链上，仍付 ~5 ms 前视延迟与逐帧透传开销（见下「恒在链上」条） |
| 音量平衡 **ON** | `appVolume × fade`（RG 标签路径已并入 `balanceGainDb`，不再另乘） | `linear = 10^(balanceGainDb/20)`（衰减与提升都走它）+ 限幅器按需介入 |

- **`BalanceGainProcessor`（新，`player/BalanceGainProcessor.kt`）**：Media3 `AudioProcessor`。
  - 装在这条处理器链**末尾**：`PlaybackService.kt:416-428` → `arrayOf(pcmFallback.processor, spectralMaskProcessor, balanceGainProcessor)`（`pcmFallback = PcmFallbackChannel()`，`:413`，其 `processor` 即 `PcmTapProcessor`）；
    `PcmTapProcessor` 的 FFT/频谱 tap 因此仍是「未乘增益」的信号，与 appVolume 的既有口径一致。
  - 处理格式：`PCM_16BIT` 与 `PCM_FLOAT`（单声道/立体声/多声道，按声道乘同一 `linearGain`）；其它编码/格式旁路 + 打一次 W 日志。
  - 每播放器实例一个 `@Volatile linearGain`（默认 1.0）；音频线程每帧读；**斜坡平滑**（~20 ms，帧数 = `RAMP_MS × sr / 1000`：48 kHz = 960 帧 / 44.1 kHz = 882 帧）消「开关/拉杆/换曲」爆音；
    `flush()` = 斜坡直接到位（`smooth = targetGain`）+ 清限幅器前视缓冲 + 包络回 1，**保留目标增益**；`reset()` 同 `flush()` 且**同样保留目标增益**
    （同 `SpectralMaskProcessor.reset` 不清 `enabled` 的口径 —— P7 教训：`reset()` 里清状态会导致「切歌后 DSP 静默失效」）；零分配/复用缓冲。
  - 开关切换 / 拉杆变化：协调者立刻写所有在播播放器实例的 `linearGain`；关闭时置 1.0。
  - **恒在链上的代价与 OFF 透明性（v1.15 写实；v1.16 修正）**：即使功能关闭，处理器仍在链上 ⇒ ① 恒有 ~5 ms 前视延迟；
    ② 恒有逐帧增益 + 限幅运算。**OFF 时必须逐样本 bit-exact**（`!limiterOn && smooth == 1f && targetGain == 1f` ⇒
    走**固定 N 帧延迟线**的透传快路径 `out[i+N] == in[i]`，**限幅器不得介入** —— 否则 0 dBFS 母带在 OFF 时仍被压到 −1 dBFS，
    就不是「关闭即原声」；⚠️ 快路径**不能绕过延迟线**，否则 OFF 态零延迟、ON 态 ~5 ms 延迟，开关/切歌会断音/错位）；
    `limiterOn = balanceEnabled` 由协调者写入；**限幅器介入条件** = `limiterOn || smooth > 1f || targetGain > 1f`
    （后两项保证 ON→OFF 的 20 ms 斜坡期间 `smooth > 1` 仍受保护）。⚠️ 该式**仅决定限幅器是否介入**，**不是**快路径条件的补集：
    快路径条件严格是 `!limiterOn && smooth == 1f && targetGain == 1f`；其余情形（含 `smooth < 1f` 的 ON→OFF 衰减斜坡）
    仍须乘 `smooth` 并走延迟线，只是限幅包络保持 1（§12.5.1 步 4）。
    ⛔ 但**不可**用 `isActive()` 表达「关闭」—— `isActive()` 返回 false 会让 Media3 把处理器从链里摘掉、
    再打开时必须重新 `configure()`（会打断播放）。
- **跨淡副播放器**（`CrossfadeController.kt:266-285`，v1.11 校正）**必须**用同款处理器，而且**每个副播放器新建一个实例**（不共享实例）：
  - 现状 `createCrossfadePlayer()` 是 `ExoPlayer.Builder(context)` 默认 renderers（`:281-284`）⇒ 改成带 `buildAudioSink` 覆写的 `RenderersFactory`（照 `PlaybackService.kt:417-429` 写法），`setAudioProcessors(arrayOf(<该实例 balanceGainProcessor>))`；
  - 副播放器每次跨淡新建、`cleanupPlayer` 释放（`:246-261`，`crossfadePlayer?.let` 块在 `:251-256`）⇒ 创建时把 `player → 处理器` 注册进协调者，释放时注销；
  - 现状已按「player + 曲目 key」分发音量写入：`PlayerManager.kt:114-117`（`volumeWriter = { p, volume, key, fade -> replayGainController.writeVolume(p, volume, key, fade) }`）与 `:625`（ShortFadeIn）——
    协调者就在 `writeVolume(player, appVolume, songKey, fadeFactor)` 里按 `player` 找到处理器写 `linearGain`（主/副各自独立、按各自曲目）⇒ 跨淡重叠期间两首都已平衡。
- **协调者 = 扩展 `ReplayGainController`**（保持「唯一同时掌握播放器音量/增益状态」角色）：
  - 新增收集 `volume_balance_enabled` / `volume_balance_target_lufs` / `max_boost` 与响度 map；
    现状构造只拿 `RoadmapPreferences`（`:30-38`；`PlayerManager.kt:78` 传 `applicationContext`）⇒ 新设置键落 `AppPreferences` 时须一并注入（或把新键放 roadmap DataStore），
    并保留 `internal constructor()`（`:41`，`CrossfadeController.kt:76` 的 fallback 音量出口）—— 无 prefs 实例下平衡增益恒 1.0；
  - `prepareFor` / `commit`（开播）：按 Q4 流程触发 L2 抽样（`LoudnessAnalyzer`，IO 单线程队列）；
    `commit(songKey, player, appVolume)` / `writeVolume`：平衡 ON 时给该播放器的处理器句柄写 `linearGain`（未测得先 1.0，测得后按该曲键回写）；
  - `writeLocked`（`ReplayGainController.kt:156-167`）：平衡 ON 时 `player.volume` 只含 `appVolume × fade`（标签推导的 RG 增益已折算进 `balanceGainDb`，不再另乘）；
    OFF 时即 `appVolume × fade`（原声）；
  - `ReplayGainGateTest` 不受影响（`player.volume` 写点未增；该门禁还硬断言 `ReplayGainController.kt` 里 `.volume =` **恰好 1 处**，重构时别多写一处）。
- **削波/峰值保护 = 末端前视峰值限幅器（Q3 裁决：允许扩大、必到目标值）**：
  - 位置：`BalanceGainProcessor` 内部顺序 = ① 平滑增益应用（斜坡 ~20 ms）→ ② **前视峰值限幅器** → 输出；其后无其他 PCM 增益。
  - 参数：ceiling `CEIL_DB = −1.0 dBFS`（线性 0.891）；前视 ~5 ms（@48 kHz ≈ 240 帧，短环形缓冲、零分配）；
    **attack = 前视窗口内线性斜坡**（`g[j] = min(a[j], min_{k=j+1..j+N}(a[k] + (k−j)/N·(1−a[k])))`，v1.16 订正）、release ~120 ms（指数恢复）；16-bit / float 同一逻辑。
    ⛔ **attack 不得退回「瞬时取 wmin」**（v1.15 瞬时版会在峰值前 5 ms 产生一帧增益阶跃 ⇒ 波形不连续咔哒），
    也**不得退回「每帧 ≤ 1/N 固定限速」**（在 `flush()` 后必然越界 ⇒ 16-bit 硬削波爆音）；详见 §12.5.1（v1.16 订正，P0-1 / P0-4）。
  - 行为：**仅在限幅器介入条件成立时**把样本乘 `0 ≤ g ≤ 1`，此时**输出永不超过 ceiling** ⇒ 下游转 16-bit 不硬削波；
    未超 ceiling 或 OFF 态（限幅旁路）时逐样本透明（g ≡ 1，不改波形）。
  - 报告：**限幅最大深度由处理器实测** —— `BalanceGainProcessor.takeLimitDepthDb()`（`GainTarget` 接口同签名，默认 `0f`）给出
    自上次取走以来的最大限幅深度 dB；协调者在 `commit` 换曲/重新提交时 `takeLimitDepthDb()` 取走，> 0.1 dB 时该曲打一次
    `AppLog.w`（songKey、目标增益、限幅深度）。`estLimitDb = max(0, peakDb + gainDb − CEIL_DB)` 仅作 L2 曲的静态预估（可入日志），
    不参与截断、不进 UI；**仅日志，不在音量平衡设置区加状态行**（Q9）。
  - 语义：限幅 = 达到目标响度的代价（静曲大幅提升时动态被压）；**不因削波把增益截回**（否则不满足「调到指定值」）；
    介意失真的用户可调低可选「最大提升」上限（§三 B）。
  - 延迟：前视带来 ~5 ms 固定延迟（音乐播放无感；实现时确认 Media3 1.2.1 的 seek/时间戳无异常，单测覆盖）。
    ⚠️ 该延迟**恒在**（处理器常驻链上，功能关闭时也在），不是「开启后才有」。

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
| 天气电台 / 网络音乐 | 走同一主 ExoPlayer，有响度数据就生效；网络流开播按需 L2 抽样（2026-12-26 修订）→ 无 L1 标签时首播原声、测得后平衡并缓存 |
| 本地 / 离线下载曲目 | 走主播放器；无 L1 标签时开播按需 L2 自测（Q4 已裁决）：测得前原声 → 测得后即时平衡并写缓存 |

#### 4.4.1 响度归一并入与旧开关迁移（Q1 裁决，2026-12-25）

- **对外单一入口**：设置页「播放设置 → 过渡与音量」只保留「音量平衡」开关 + 拉杆；
  旧「响度归一」`SettingSwitch` 行（`PlayerSettingsSection.kt:108-113`）与中英文案 `settings_replay_gain` / `settings_replay_gain_desc`
  （`values/strings.xml:1868-1869`、`values-en/strings.xml:1854-1855`）**删除**（死 key 不残留；G7-D 只钉 `settings_wifi_on/off`
  两个 key，不是通用死 key 门禁 ⇒ 本项按同等口径自约束：两份 strings 同轮删）。
- **内部底座不删**：`ReplayGainTagReader`、`ReplayGainController`（仍是唯一 `player.volume` 写者）、
  `RoadmapPreferences.replayGainMapFlow()`、`ReplayGainGateTest` / `ReplayGainMathTest` 保留；
  仅 `replayGainEnabled` 不再作为独立行为开关。
- **一次性迁移**（偏好层，幂等；标记 `volume_balance_migrated`）：
  - 旧 `replayGainEnabled == true` 且新 `volume_balance_enabled` 从未写过 ⇒ 写 `volume_balance_enabled = true`、
    `volume_balance_target_lufs = -18`（对齐旧 RG 参考口径；等价旧映射 40%）、
    `volume_balance_max_boost_db` 取新默认 24（Q3 已裁决允许扩大；若要旧用户逐输出等价，迁移常量填 0 即可）；
  - 旧 `false` / 从未写过 ⇒ 新值保持默认（OFF）；最后置 migrate 标记。
  - ⚠️ 迁移**跨两个 DataStore**：旧键 `roadmap_replay_gain_enabled` 在 roadmap DataStore（`RoadmapPreferences.kt:252`），新键在 `AppPreferences`；
    「从未写过」必须用 `MutablePreferences.contains(key)`（在 `edit { }` 内）判定——不能用 `?: false` 读默认值代替，否则分不清「写过 false」与「没写过」；
    migrate 标记也落 `AppPreferences`，与新键在同一次 `edit` 里写（原子）。
- **接线清理（v1.7 补全：逐处删净，漏一处就编译失败或留死接线）**：
  - `MainViewModel.kt`：`:2197-2198`（`replayGainEnabled` StateFlow）、`:2286`（启动恢复）、`:6294-6296`（`setReplayGainEnabled`）；
  - `SettingsBranch.kt`：`:277`（collectAsState）、`:490-491`（`replayGainEnabled` / `onToggleReplayGain = { viewModel.setReplayGainEnabled(it) }`）；
  - `SettingsScreen.kt`（**v1.6 及以前的清单漏了本文件**）：`:175-176`（`SettingsSection` 参数类）、`:584-585`（转发）、`:1195-1196`（`PlayerSettingsSection` 形参）、`:1211` / `:1225`（实参）；
  - `PlayerSettingsSection.kt`：`:45`（`PlayerSettingsState.replayGainEnabled`）、`:63`（`PlayerSettingsActions.onToggleReplayGain`）、`:108-113`（旧开关行）；
  - `PlayerManager.kt`：`:150-153`（`var replayGainEnabled` setter → `replayGainController.setEnabled(value)`）；
  - `PlaybackService.kt`：`:144-150` 的 `PlaybackPreferencesSnapshot.replayGainEnabled` 字段 + `:458-469` 的 `combine(...)`（5 参降 4 参）与 `playerManager.replayGainEnabled = snapshot.replayGainEnabled`——
    这是**偏好快照**（v1.6 写作「媒体会话快照」，本轮订正措辞）；
  - `ReplayGainController.kt`：`:54-66`（init 里对 `replayGainEnabledFlow()` 的收集）改收 `volume_balance_*`。
  统一改走 `volume_balance_*`。
- **与旧行为对照（v1.15 补口径）**：旧 ON 用户迁移后（目标 -18 LUFS）——
  - **标签增益 ≤ 0 的曲目**（响度高于参考）：与今天**逐 dB 一致**；
  - **标签增益 > 0 的曲目**（安静的曲，旧 `replayGainLinear` 只减不增 ⇒ 恒 1.0）：
    迁移后会变成 **+N dB 提升**（Q3 裁决：允许扩大）⇒ **属可听差异**，不是「逐 dB 等价」；
  - 差异来源还包括「无标签曲目可自测」（Q4）与「静曲大幅提升后由末端限幅保不削波」。
- **回滚**：旧 key 不删、只是不读；回退代码后旧开关值仍在。新开关关掉即原声。

### 4.5 换曲 / 切换 / 边界行为

- 换曲：新曲 `commit` 前写好 `linearGain`；未测得 → 1.0；限幅器状态（前视缓冲 / release 包络）清零；OFF 时 `limiterOn=false` 逐样本透传。
- **换曲时序（v1.15 写实，勿再写「首帧前就位」）**：`commit()` 的落点是 `PlayerManager.onMediaItemTransition`
  （`PlayerManager.kt:690-694`）⇒ **自动切歌**时增益在**转场回调**里生效，**不保证早于新曲首帧**；
  队列首曲走 `playSong` / `playQueue`（`:1156` / `:1197`，播放前）⇒ 首曲无此问题。
  ⚠️ Q3 允许 +24 dB 提升后，「首帧用旧曲增益」比现在（只衰减）明显得多 ⇒ 两个可选补强（**不阻塞实施**）：
  ① 在 `onPositionDiscontinuity`（`DISCONTINUITY_REASON_AUTO_TRANSITION`）里先落新曲增益；
  ② 或接受现状并把 DoD 措辞改成「转场回调内生效」（本轮已按此改写）。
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
- 备份：`AppPreferences.BackupData`（`:2526`）+ `exportBackupData()`（`:2567-2609`）/ `importBackupData()`（`:2615-2765`）同步加入新设置字段（显式字段 + 越界 `coerceIn`，旧备份缺字段回落默认；缓存不进备份）。
- **响度分析缓存的统计 + 清除：不在音量平衡设置区**（Q9）—— 统一放「设置 → 缓存管理」页 卡⑥「响度分析缓存」（`CacheSettingsSection.kt`；§12.10）：概况只读 +「清除响度分析缓存」按钮；**只清 `roadmap_volume_balance_loudness_map`**（L2 实测），不动 `roadmap_replay_gain_map`（L1 标签）与设置键。

### 4.7 UI 方案

**设置页**（`PlayerSettingsSection.kt` 卡②「过渡与音量」，紧接「应用内音量」行之后）：
1. `SettingSwitch`：`label=settings_volume_balance`（「音量平衡」）、`description=settings_volume_balance_desc`（效果导向、≤26 汉字）、`checked`、`onClick`。
2. 拉杆行（新 `SettingSliderRow`，落 `ui/screens/settings/SettingSliderRow.kt` —— 与 §12.7.4 一致，不再放 `ui/components/`）：
   标题 `settings_volume_balance_target` + 说明；滑轨复用 `VolumeFillBar` 的**视觉**（该函数是 `private`，见 §12.7.4 末「轨道怎么来」）+ 右侧主色 `"-16 LUFS"` 数值文本。
   - 预设芯片行：复用 `SettingsChipRow<T>`（`SettingsComponents.kt:697`）：「广播 -23 / 参考 -18 / 标准 -16 / 流行 -14 / 响 -12」；
   - TV：单焦点，`onPreviewKeyEvent` 左右键 ±1 LUFS（-23…-12；边界不消费，自然释放焦点，同 `VolumeControl.kt:94-124`）；
   - 手机：−/+ 触控按钮步进，热区走 `portraitTouchTarget(48.dp)`（竖屏 56dp ≈ 45.9 物理 dp；禁裸 44/48dp，`docs/conventions-adaptive-ui.md` §6.1；`SmallTouchTargetScanTest` 只守「<40dp 元素直接挂 clickable」）；
   - 开关关闭时拉杆**禁用/置灰**（仍显示数值）。
3. 行内写入走 `writePref { p -> p.setXxx(...) }`（`PlayerSettingsSection.kt:88-92`）；**显示状态在 `PlayerSettingsSection` 内直采两个 `AppPreferences` Flow**（`rememberVolumeBalanceEnabled()` / `rememberVolumeBalanceTarget()`，见 §12.7.5）——**不加 `PlayerSettingsState` 字段、不动 `SettingsBranch`/`SettingsSection` 参数类**（`SettingsBranch.kt:43-46` 注释：主函数体已逼近 64KB 方法数上限，两行 `collectAsState` 就会 MethodTooLargeException；也免去 5 处链路）。
4. **音量平衡自己的设置区不新建分区/分组卡**（不触发 12 分区 / 3 组硬计数；`SettingsValueWidthGateTest` / `SettingsRowWidthScanTest` / `SettingsGroupCoverageTest` / `SettingsSectionWiringGateTest` 须跑绿）。
5. **响度分析缓存的统计与清除：不在本节**（Q9 所有者指示）—— 统一放「设置 → 缓存管理」页（`CacheSettingsSection.kt`）新增 **卡⑥「响度分析缓存」**（排在 卡⑤ 百度网盘索引之后）：只读概况 `已测 N 首 · 约 X（上限 5000 首）`（空显 `暂无缓存`）+「清除响度分析缓存」`SettingActionButton`（`enabled = count > 0`，不取 danger 色）。**顶部 4 张 `CacheStatCard` 与 卡②「占用与存储」的 `CacheInventory` 登记表不动**（响度 map 是 roadmap DataStore 内的 JSON 键、不是独立文件，已含在「设置存储」项内，再登记会双计）。本项 `SettingsGroupCard` +1 ⇒ **`SettingsCoverageGateTest` 分组卡计数 48 → 49 同轮改测本**（§12.10）。

**播放页（Q7 已裁决，2026-12-25）：不增加任何控件** ——
- 设置页开关打开 / 拉杆调整后全局即时生效（协调者订阅同一 prefs → 写 `BalanceGainProcessor.linearGain`），播放页无需开关或拉杆；
- `NowPlayingScreen.kt` / `NowPlayingBranch.kt` **零改动**；不新建 `VolumeBalanceControl.kt`；既有 NowPlaying 门禁保持绿；
- 中英双语文案同批加（`StringsKeyParityTest`）；涉及占位符（如 `%1$d LUFS`）时中英占位符元数一致。

### 4.8 诊断与可观测

- 每曲决定一条 `AppLog`（仅状态变化时打，别刷屏），示例：
  `VolumeBalance: key=<stableKey> lufs=-12.3 src=TAG → gain=-3.7dB (target=-16 LUFS)`；
  L2 测得再打一条（**字段以 §12.6.3 的实测日志为准**）：`VolumeBalance: key=<stableKey> measured 800ms lufs=-14.2 → gain=-1.8dB (target=-16 LUFS) applied=true`（`applied=false` = 结果迟到仅写缓存；超时部分结果附 `partial=true analyzedMs=…`；该条不含 `src`/`cached`，L2 即 MEASURED；耗时单位 `ms`）。
  **L1 标签决策日志**：§12.6.3 只给了 L2 测得日志，L1（`src=TAG`）的每曲决策日志由 `writeLocked` 内的 `logTagDecisionLocked(songKey)`（片段见 §12.6.2）打——用 `decisionLogged`（§12.6.1）做**每曲一次**去重（`if (decisionLogged.add(songKey))` 才打），打一条 `VolumeBalance: key=<stableKey> lufs=-12.3 src=TAG → gain=-3.7dB (target=-16 LUFS)`（`src=TAG` 仅 L1 用，L2 日志不重复带）。
- 处理器旁路/不支持格式打一次 W；限幅生效打一次 W（带 songKey）。
- 缓存概况（已测 N 首 · 约 X 字节）在「设置 → 缓存管理」页 卡⑥ 只读显示（Q9；§12.10）；音量平衡设置区不放状态行。

---

## 五、裁决记录（Q1–Q9 全部已裁决，2026-12-25）

> Q1（v1.1）、Q3（v1.2）、Q2（v1.3）、Q4（v1.4）已裁决回填；Q5、Q6、Q7、Q8 已裁决/按推荐采纳并回填 v1.5；Q9（v1.9，所有者指示）响度分析缓存的统计与清除统一放「设置 → 缓存管理」页。**无待裁决项**，实施按本文执行。

| 编号 | 问题 | 选项 | 推荐 / 未裁定默认 |
|---|---|---|---|
| Q1 | 与既有「响度归一（ReplayGain）」的关系 | ~~A 互斥~~ / ~~B 合并~~ / ~~C 并存~~ | ✅ **已裁决（2026-12-25）：合并** —— 响度归一功能直接并入音量平衡，只留「音量平衡」一个入口，旧 prefs 一次性迁移（§4.4.1） |
| Q2 | 目标响度刻度与默认值 | ~~A 百分比线性映射（-24…-9 LUFS、默认 60%、步进 5）~~ / ~~B 其他~~ | ✅ **已裁决（2026-12-25）：改用「目标响度（LUFS）整数档」** —— `volume_balance_target_lufs ∈ [-23, -12]`、步进 1 LUFS、默认 **-16**；预设芯片 广播 -23 / 参考 -18 / 标准 -16 / 流行 -14 / 响 -12；百分比仅派生显示 `pct=(lufs+24)/15×100`（-18 ⇔ 40%），旧百分比口径只用于迁移换算（§4.1 / §4.4.1） |
| Q3 | 是否允许「扩大」（>0 dB）及上限 / 削波策略 | ~~A 不允许~~ / ~~B 允许 +6 dB 帽~~ / ~~C +12 dB 帽~~ | ✅ **已裁决（2026-12-25）：允许扩大，并调到指定的目标值** —— 不按峰值截断增益、不设 +6 dB 小帽（`±24 dB` 对称）；削波由末端前视峰值限幅器（ceiling `-1 dBFS`）保（§4.1 / §4.3）；`volume_balance_max_boost_db` 默认 24，仅作可选高级上限 |
| Q4 | 无标签曲目怎么办 | ~~A 完全不处理（只有 L1）~~ / ~~C 全库后台扫描~~ / ~~D 网络流抽样~~ | ✅ **已裁决（2026-12-25）：B 细化 —— 开播时按需抽样（L2）四步**：① 打开播放该曲时抽样获取参数；② 抽样期间按**原始音量**播放，测得参数后立即平滑切到平衡增益（不重播不 seek）；③ 参数写入缓存，下次播放**不再抽样**；④ 缓存上限 **5 000 首**、**FIFO 淘汰**（`addedAt` 最旧先删、重播不刷新）。不做全库后台扫描；不设 `volume_balance_auto_analyze`（§4.2）。**2026-12-26 修订（所有者裁决）：抽样范围含网络 / NAS HTTP 流**（原 Q4-D「网络流抽样」由排除改为纳入；天气电台 / 网络曲同样生效） |
| Q5 | 响度测量算法 | ~~B 简单 RMS 近似（更糙）~~ | ✅ **已裁决（2026-12-25，按推荐 A）**：K 加权集成 LUFS（30 s 抽样）+ 样本峰值，纯 Kotlin、无新依赖（§4.2） |
| Q6 | 生效范围 | — | ✅ **已裁决（2026-12-25，按推荐）**：主播放器 + 跨淡副播放器；MV 不纳入；天气/网络走主播放器但通常无数据（§4.3–§4.4） |
| Q7 | 播放页控件形态与位置 | ~~A 横屏 chip + 竖屏入口~~ / ~~B 仅关键开关~~ | ✅ **已裁决（2026-12-25）：播放页不增加控件** —— 只在设置页提供开关（+ 预设芯片 + 拉杆）；设置页开关打开即全局自动生效（覆盖原需求 2 的播放页入口部分；§4.7） |
| Q8 | 默认开关状态 | ~~B 默认 ON~~ | ✅ **已裁决（2026-12-25，按推荐 A）**：默认 **OFF**（沿用旧响度归一默认 OFF 先例） |
| Q9 | 响度分析缓存的**统计**与**清除**放哪里 | ~~A 音量平衡设置区状态行 + 清除按钮~~ / ~~B 不提供入口~~ | ✅ **已裁决（2026-12-25，所有者指示）：全部放「设置 → 缓存管理」页统一管理** —— `CacheSettingsSection` 新 卡⑥「响度分析缓存」= 只读统计（已测 N 首 · 约 X）+「清除响度分析缓存」按钮；音量平衡设置区与播放页都不放统计/清除（§12.10） |

---

## 六、分阶段施工计划

### 阶段 0 — 口径锁定（已完成）
- Q1–Q9 已全部裁决并回填本文（v1.1–v1.5、v1.9）；无待裁决项。
- 可直接进入阶段 1；其余阶段按本文口径执行。**实现级签名 / 代码骨架 / 文案 / 断言数值见 §十二（v1.8）**。

### 阶段 1 — 增益模型 + 偏好 + 接线（1 天）
- 纯逻辑：`data/model/VolumeBalance.kt`（或同类文件）：`TARGET_MIN_LUFS = -23` / `TARGET_MAX_LUFS = -12` / `TARGET_DEFAULT_LUFS = -16`、档位夹取/校验、`pctFromLufs`（仅派生显示/迁移换算）、`trackLufsFromReplayGainDb`、`balanceGainDb`（±24 dB 对称上下限、可选 maxBoost 上限、**不按峰值截断**）、`estLimitDb`（限幅深度预估）、`linearFromDb`、异常防护。
- 偏好：`AppPreferences` 新 keys + `PlayerPrefs` 门面 + `RoadmapPreferences` 响度 map + `BackupData` 备份字段。
- 接线：`PlayerViewModel` stateIn/setter/collect → `PlayerManager` / `ReplayGainController`（同 `appVolume` 三件套）；
  旧 `replayGainEnabled` 一次性迁移（§4.4.1，跨两个 DataStore + `contains` 判「从未写过」）+ 删除旧公开面/接线/快照字段（`MainViewModel`、`SettingsBranch`、`SettingsScreen`、`PlayerSettingsSection`、`PlayerManager`、`PlaybackService` 的 `PlaybackPreferencesSnapshot`、`ReplayGainController` init 收集）。
- 单测：数学（LUFS 档位默认 -16 / 边界 -23..-12 / 越界夹取、`pctFromLufs`（-18⇔40%、-16≈53.3%）、标签换算、±24 dB 对称上下限、maxBoost 覆盖、`estLimitDb`、**提升不被峰值截断**）、prefs 往返/默认值、备份导出导入、迁移（旧 ON → `target_lufs=-18` / OFF / 未写 / 幂等）。

### 阶段 2 — 音频管线（1.5 天）
- `player/BalanceGainProcessor.kt`（AudioProcessor：16-bit/float、多声道、斜坡、**前视峰值限幅器（ceiling -1 dBFS、~5 ms 前视、~120 ms 释放、零分配）**、flush/reset、旁路）。
- `PlaybackService.kt` 主 sink 装链尾；`CrossfadeController.createCrossfadePlayer()` 改用带 `buildAudioSink` 的 `RenderersFactory` 并**每实例新建**处理器（注册/注销进协调者，§4.3）；`ReplayGainController` 注入 `AppPreferences` 扩展协调逻辑、保留无 prefs 的 `internal constructor()`（§4.3）。
- 单测：处理器（正弦 × 增益数值断言、斜坡、**静曲提升到目标 + 满幅峰值 ⇒ 限幅后样本 ≤ ceiling 且无硬削波**、未超限时透明、禁用旁路、格式旁路、flush/reset）；
  控制器状态（开关/拉杆即时生效、换曲隔离、跨淡两播放器独立、关闭回 1.0；按目标 -18 LUFS 对齐旧响度归一输出；静曲增益算足到目标；Q4 测得前原声 → 测得后应用、迟到结果仅写缓存）。

### 阶段 3 — 响度测量与缓存（1.5–2 天；Q4 已裁决按开播按需抽样）
- `LoudnessAnalyzer`：K 加权 + 门限 + 集成 LUFS + 峰值（纯函数核心与 IO/解码壳分离）；采样解码复用 MediaExtractor/MediaCodec 套路。
- 缓存读写（`lufs/peakDb?/algoVer/addedAt/failed`；**无 `source` 字段** —— v1.8 定稿 L1 标签不落缓存，§12.3.1）+ `algoVer` 失效 + **FIFO 上限 `LOUDNESS_CACHE_MAX = 5000`**（写满按 `addedAt` 最旧先删，重播不刷新）；读侧 flow `flowOn(Dispatchers.IO)`（5000 条解析不上主线程，§4.2）。
- 开播触发（`commit`/起播）+ `prepareFor` 预读优化：IO 单线程队列、并发 1、可取消；**L1 读取在途时不排 L2**（`reading` 命中则等 L1 定论）；失败分流（不可读 ⇒ 永久原声 / 临时失败 ⇒ 不缓存、下次重试）；测得后回调协调者（同曲 → 斜坡应用；已切曲 → 仅写缓存）。
- 单测：已知信号（正弦/方波）对照响度、门限行为、`algoVer` 失效、FIFO 淘汰顺序（含重播不刷新、超限只删最旧）、开播原声 → 测得后应用时序、迟到结果仅写缓存不覆新曲、L1 在途时不触发 L2、临时失败不写缓存。

### 阶段 4 — UI（仅设置页；Q7 已裁决播放页不加控件）（1 天）
- 新组件：`SettingSliderRow`（设置页拉杆；轨道 + 右侧 `"-16 LUFS"` + 预设芯片 + TV/手机交互）。
- 设置页 `PlayerSettingsSection` 卡②**删旧「响度归一」行与文案**，加 开关 + 预设芯片 + 拉杆（含禁用态）；**`PlayerSettingsState/Actions` 不加字段**（v1.8 定稿：新状态在 `PlayerSettingsSection` 内直采 `AppPreferences` 两个 Flow，见 §12.7.5，避开 `SettingsBranch` 64KB 方法数上限）；只**删** `replayGainEnabled` 旧接线，同步清 `SettingsScreen.kt`（`:175-176,584-585,1195-1196,1211,1225`）与 `SettingsBranch.kt`（`:277,490-491`）的旧参数，**不新增透传字段**。
- **不改播放页**（`NowPlayingScreen` / `NowPlayingBranch` 零改动；改设置页开关即全局自动生效）。
- 字符串双语、触控走 `portraitTouchTarget(48.dp)`、既有门禁跑绿。
- **缓存管理页接入（Q9，v1.9，同阶段 4）**：`CacheSettingsSection` 加 卡⑥「响度分析缓存」（`rememberLoudnessCacheStats()` 直采 `volumeBalanceLoudnessStatsFlow()` 只读概况 + `SettingActionButton` 清除）；`CacheSettingsActions` 加 `onClearLoudnessCache`，经 `SettingsScreenParams` → 4 处 `SettingsScreenDataTail(` 调用块 + `DataTail` 形参 + CACHE 分支的 `CacheSettingsActions(...)` → `SettingsBranch` 一处 lambda；`MainViewModel.clearLoudnessCache()` + `RoadmapPreferences.clearVolumeBalanceLoudness()`；**`SettingsCoverageGateTest` 分组卡 48 → 49 同轮改测本**；`SettingsBranch` **不加 `collectAsState`**（MethodTooLarge 约束；统计在 section 内直采 Flow，同 §12.7.5 范式）。

### 阶段 5 — 验证与收尾（0.5–1 天）
- 本机：`./gradlew.bat testDebugUnitTest lintDebug --no-daemon "-Pkotlin.compiler.execution.strategy=in-process"`（定向先跑；全量 4200+ 例，2026-12-25 `@Test` 计数 4205）。
- 编译：`assembleDebug` / `assembleRelease`（本地构建带 E51 时须 `-Plofi.city=true` 且覆盖层一致，见 AGENTS.md；本功能不含私有分支代码，只动共享源码/文档）。
- 真机：
  - 手机（adb 取证允许）：装包验证开关/拉杆/换曲平滑/日志；
  - **电视必须所有者本人验收**（AGENTS.md 设备边界：代理不直接操作电视）。验收单：一首响度大 + 一首安静曲 → 开平衡后两者响度接近；开关前后对比；拉杆变化即时；重启保持；关平衡回原样；无标签曲目首次开播抽样期间**播放不中断、不卡顿**、带标签曲目不被再抽样（日志无 L2 行）。
- **版本号提升（阶段 5 收尾，所有者 2026-12-25 指示；本次方案回填不执行）**：
  - `app/build.gradle.kts` `defaultConfig`：`versionCode 246 → 247`、`versionName "2.40.6" → "2.40.7"`
    （口径 `versionCode = 185 + 次版本号`，`2.40.7 → 247`；`app/build.gradle.kts:263-286`），并按既有格式在注释块追加一行
    `// ⭐ v2.40.7：音量平衡（目标响度归一，方案 docs/archive/volume-balance-dev-plan.md）。`
  - `CHANGELOG.md` 顶部新增 `## [v2.40.7] - <实施日期>` → `### Added` 一条（只写「做了什么」，不写根因/实现细节/版本号变更行）。
  - `docs/technical-overview.md` 追加 §10.**490**（含版本号 `v2.40.6 → v2.40.7 / versionCode 246 → 247`）。
  - `README.md` 无版本号徽章 ⇒ 不改；push / tag / Release 只在所有者明确要求时执行（仓库**没有** `release-process.md`，发版与设备边界以仓库根 `AGENTS.md` 为准；私有分支永不 push/tag/release）。
  - 与其它未发布改动合并发版时最终号由所有者确认；本方案默认 **2.40.7 / 247**。
- 文档：`CHANGELOG.md` 写「做了什么」一行（不写根因/实现/版本号变更）；`docs/technical-overview.md` 追加 §10.**490**（当前最新 §10.489）；本文状态回填；
  两分支文档同步：`python scripts/check_doc_parity.py` 须 0 差异。
- 发版：除上述版本号提升外，推送/打 tag/Release 仅所有者明确要求时才做（见 `AGENTS.md`）。

---

## 七、文件清单（预计）

| 路径 | 动作 | 内容 |
|---|---|---|
| `app/src/main/java/com/nasmusic/tv/data/model/VolumeBalance.kt` | 新 | LUFS 档位常量（-23…-12、默认 -16）/校验、百分比派生换算、标签→LUFS 换算、增益（±24 dB 对称 + 可选上限）/线性换算/限幅深度预估（纯函数） |
| `app/src/main/java/com/nasmusic/tv/data/model/LoudnessEntry.kt` | 新（v1.17 补漏） | 响度缓存值 `LoudnessEntry(lufs, peakDb?, algoVer, addedAt, failed)` + `LoudnessCacheStats(count, bytes)`（§12.3.1） |
| `app/src/main/java/com/nasmusic/tv/player/BalanceGainProcessor.kt` | 新 | Media3 AudioProcessor：PCM 增益 + 斜坡平滑 + 前视峰值限幅（ceiling -1 dBFS）+ 旁路 |
| `app/src/main/java/com/nasmusic/tv/backend/local/LoudnessAnalyzer.kt` | 新（阶段 3） | 开播按需抽样解码 + K 加权 LUFS/峰值 + `Result.Measured(partial, analyzedMs)` + 缓存写入（`algoVer` / FIFO 淘汰） |
| `app/src/main/java/com/nasmusic/tv/ui/screens/settings/SettingSliderRow.kt`（**v1.14 订正**：与 §12.7.4 一致；`SettingsTile`/`SettingsTokens` 同包） | 新 | 设置页拉杆行（轨道 + 右侧 `"-16 LUFS"` + **派生百分比副显示 `≈ 53%`** + 预设芯片 + TV/手机交互；含 `SliderBody` / `SliderTrack`；**v1.15**：`valueSubText` 形参 + 两形态渲染） |
| `player/PlaybackService.kt` | 改 | 主 sink 处理器链追加 BalanceGainProcessor（`:423`）；`PlaybackPreferencesSnapshot`（`:144-150`）删 `replayGainEnabled` 字段，`combine`（`:458-469`）5 参降 4 参与赋值同步删 |
| `player/CrossfadeController.kt` | 改 | `createCrossfadePlayer()`（`:266-285`）改带 `buildAudioSink` 的 RenderersFactory + 每实例新建平衡处理器；`player → 处理器` 注册/注销（`cleanupPlayer` `:246-261`） |
| `player/PlayerManager.kt` | 改 | 接线/状态传递（不改现有 `applyAppVolume` 语义）；删 `replayGainEnabled` 属性（`:150-153`）；`writeVolume` 分发点（`:114-117`、`:625`）承载按 player 的处理器增益写入 |
| `player/ReplayGainController.kt` | 改 | 收集新 prefs 与响度 map；开播触发 L2 与测得回调（同曲应用 / 迟到只写缓存）；平衡 ON 时的增益协调与 `writeLocked` 分支；旧 `replayGainEnabled` 分支退场（标签读取/RG 口径底座保留） |
| `ui/viewmodel/MainViewModel.kt` | 改 | 删 `replayGainEnabled` 公开面（`2197-2198,2286,6294-6296`）；迁移/接新 prefs；**v1.9 加 `fun clearLoudnessCache()`**（放 `clearLyricsCache` / `clearCoverUrlCache` 一组，`:6305-6326` 附近；§12.10.4）；**不加 StateFlow**（统计由 section 直采） |
| `data/prefs/AppPreferences.kt`、`PlayerPrefs.kt` | 改 | 新 keys/flow/setter + `BackupData` 导出（`:2567-2609`）/导入（`:2615-2765`）显式字段 |
| `data/prefs/RoadmapPreferences.kt` | 改 | 响度缓存 map `roadmap_volume_balance_loudness_map`（`LoudnessEntry`、`addedAt`、`LOUDNESS_CACHE_MAX=5000` FIFO 淘汰、`flowOn(IO)`，§12.3.6）；旧键 `roadmap_replay_gain_enabled`（`:252`）只读（供迁移）；**v1.9 加 `volumeBalanceLoudnessStatsFlow()`（卡⑥ 概况）与 `clearVolumeBalanceLoudness()`（清键；§12.3.6）** |
| `ui/screens/settings/PlayerSettingsSection.kt` | 改 | 卡②新行（开关 + 拉杆 + 预设芯片）；内增 `rememberVolumeBalanceEnabled()` / `rememberVolumeBalanceTarget()` 直采两 Flow（§12.7.5）；删 `PlayerSettingsState.replayGainEnabled`（`:45`）、`PlayerSettingsActions.onToggleReplayGain`（`:63`）、旧开关行（`:108-113`） |
| `ui/screens/settings/CacheSettingsSection.kt` | 改（**v1.9 新 / Q9**） | 卡⑥「响度分析缓存」（排在 卡⑤ 之后）：只读概况 `settings_loudness_cache_info` / `…_empty` + `SettingActionButton`（`settings_loudness_cache_clear`，`enabled = count > 0`）；`CacheSettingsActions` 加 `onClearLoudnessCache: () -> Unit = {}`；文件内 `rememberLoudnessCacheStats()` 直采 `RoadmapPreferences.volumeBalanceLoudnessStatsFlow()`（§12.10.2）。**`CacheSettingsState` 不加字段、`CacheInventory` 不改** |
| `ui/screens/SettingsScreen.kt` | 改（**v1.7 补漏**；v1.8：只删不加；**v1.9 例外**） | 删 `replayGainEnabled` / `onToggleReplayGain` 形参与透传（`:175-176,584-585,1195-1196,1211,1225`）；v1.8 不新增参数（新状态由 `PlayerSettingsSection` 内直采 Flow，§12.7.5）；**v1.9 加 1 个回调 `onClearLoudnessCache`**（照 `onClearBaiduIndexCache` 同排：`SettingsScreenParams` `:153` 附近 + `SettingsScreenDataTail` 形参 + 4 处 `SettingsScreenDataTail(` 调用块 + CACHE 分支 `CacheSettingsActions`；§12.10.3） |
| `ui/components/branches/SettingsBranch.kt`、`PlayerViewModel.kt` | 改（v1.8：只删不加；**v1.9 例外**） | 只删旧接线（`SettingsBranch.kt:277` collectAsState、`:490-491` 实参；`MainViewModel` 旧 StateFlow/setter）——**不新增 Flow/State 字段**（`SettingsBranch.kt:43-46` MethodTooLarge 约束；新 Flow 在 `PlayerSettingsSection` / `CacheSettingsSection` 内直采）；**v1.9 例外**：`SettingsScreenParams(...)` 加一行 `onClearLoudnessCache = { viewModel.clearLoudnessCache() },`（lambda 实参，无 `collectAsState`）；`NowPlayingBranch.kt` **不改**（Q7） |
| `res/values/strings.xml`、`res/values-en/strings.xml` | 改 | 新文案（中英同批）；删旧 `settings_replay_gain` / `settings_replay_gain_desc` 两份；v1.9 加 7 个缓存管理 卡⑥ 键（`settings_loudness_cache_group / _group_desc / _info / _empty / _clear / _clear_desc` + `status_loudness_cache_cleared`，§12.7.7）；**v1.15 加 1 个 `settings_volume_balance_value_pct`**（派生百分比副显示，§12.7.7） |
| `data/model/ReplayGainInfo.kt`（可选） | 改 | 若需要峰值：加 `peakDb: Float? = null` |
| `app/src/test/.../player/VolumeBalanceMathTest.kt`、`VolumeBalanceStateTest.kt`、`BalanceGainProcessorTest.kt`、`VolumeBalanceGateTest.kt`、`LoudnessAnalyzerTest.kt`、`VolumeBalancePrefsTest.kt`、`VolumeBalanceMigrationTest.kt` | 新 | 见 §八 |
| `app/build.gradle.kts` | 改（阶段 5） | 提升版本号：`versionCode 246 → 247`、`versionName "2.40.6" → "2.40.7"`，注释块加 v2.40.7 一行（`263-286`） |
| `app/src/test/java/com/nasmusic/tv/ui/theme/SettingsCoverageGateTest.kt` | 改（**v1.9 / Q9**） | 分组卡计数 **48 → 49**（测试名 `设置必须有 12 分区 3 组与 48 张分组卡` 一并改 49 + 断言 + 断言消息）；「缓存 4 统计卡」断言**不动** |
| 文档 | 改/新 | 本文、`CHANGELOG.md`（新增 `[v2.40.7]`）、`docs/technical-overview.md`（§10.490） |

---

## 八、测试与门禁清单

**新增单测**

| 文件 | 覆盖 |
|---|---|
| `VolumeBalanceMathTest` | LUFS 档位默认 -16 / 范围 -23..-12 / 越界夹取；`pctFromLufs`（-18⇔40%、-16≈53.3%）；标签 dB→LUFS 换算；衰减/提升上下限（±24 dB、maxBoost 覆盖）；**不按峰值截断**；`estLimitDb` 预估；NaN/∞/越界 → 1.0；`linearFromDb` 精度 |
| `VolumeBalancePrefsTest` | 默认值；DataStore 读写往返；`BackupData` 导出/导入含新字段（旧备份缺字段回落默认）；缓存不进备份；缓存 FIFO 上限 5000（第 5001 条淘汰 `addedAt` 最旧，重播不刷新）；**`volumeBalanceLoudnessStatsFlow()` 空 ⇒ (0,0)、塞 2 条 ⇒ count=2 且 bytes>0；`clearVolumeBalanceLoudness()` 后回 (0,0) 且 `roadmap_replay_gain_map` 不动** |
| `VolumeBalanceMigrationTest` | 旧 `replayGainEnabled=true` → `volume_balance_enabled=true` + `volume_balance_target_lufs=-18` + 新默认；旧 false/未写 → OFF；幂等（只迁一次，旧 key 未写不产生多余写入）；已写过新值时不被覆盖 |
| `BalanceGainProcessorTest` | 16-bit/float × 单/立体声正弦乘增益后的采样数值断言；斜坡趋近；**静曲提升到目标 + 近满幅峰值 ⇒ 输出样本 ≤ ceiling（-1 dBFS）、无硬削波**；未超限时逐样本透明；限幅器 flush 复位；禁用/不支持格式旁路；`flush` 保留目标、**`reset` 同样保留目标**（P1-1 订正）；🔴 **`flush()` 后重入不越界**（P0-1 回归门：flush 后接满幅输入 ⇒ 任何帧 ≤ ceiling、无 `±32767` 平台；并带「把攻击改回固定限速 1/N 版则本断言必失败」的负向自证）；🔴 **OFF = bit-exact**（P0-3：`limiterOn=false` + `targetGain=1f` + 0 dBFS 满幅输入 ⇒ `out[i+N] == in[i]`（延迟线仍走、N 帧延迟）、`takeLimitDepthDb()==0`；负向自证：改成绕过延迟线直通 ⇒ 断言必败）；🔴 **攻击平滑**（P0-4：峰前 0.15 FS 持续段 + 单帧 0.5 FS 峰值 ×4 ⇒ 全帧 ≤ ceiling 且相邻帧增益变化 ≤ `(1−a_min)/N + 1e-3`，无「一帧从 1 跳到 a_min」的阶跃；负向自证「改回瞬时 `min(env, wmin)` ⇒ 断言必失败」）；🔴 **ON→OFF 衰减斜坡仍乘 smooth**（`limiterOn=false && targetGain=1f && smooth<1f` 时增益仍从 0.5 单调回 1、不提前 bit-exact）；🔴 **`queueEndOfStream()` 不丢尾**（输出总帧数 == 输入总帧数，末尾 N 帧排空且受 `env` 约束） |
| `VolumeBalanceStateTest` | 开关/拉杆即时生效；换曲隔离（旧曲迟到结果不覆盖新曲）；跨淡两播放器独立增益；并入旧响度归一后按目标 -18 LUFS 对齐旧输出（§4.4.1）；**静曲按目标算足增益（不被峰值截断）**；关闭回 1.0；**Q4 流程**：无标签曲目开播原声（0 dB，不阻塞）→ 测得后平滑切到目标增益；迟到结果不作用于新曲、只写缓存；再次播放命中缓存不再抽样；**Q9：缓存有值时增益生效 → 清缓存（map 空发射）→ 当曲回 1.0（`volume == appVolume`），且 map 收集器是「clear + putAll」整体替换** |
| `LoudnessAnalyzerTest` | 已知幅度正弦 → 预期 LUFS（校准）；-70/-10 门限；`algoVer` 失效重测；抽样时长有界（≤30 s）；测后写缓存（含 `addedAt`）；🔴 **失败分流三档且按抛出位置判定**（P0-2 回归门：源不存在/权限/源读取 IO ⇒ `transient=true` **不落 FAILED**；无音轨/mime 不支持/**`createDecoderByType` 的 `IOException`** ⇒ `transient=false` 落 FAILED；超时且已结算 ≥1 块 ⇒ `Measured`；带负向自证）；dequeue 必须传有限超时（静态扫描或可注入时钟触发超时分支单测） |
| `VolumeBalanceGateTest` | 主/跨淡两处 sink 均装了处理器；`BalanceGainProcessor` 的增益只来自控制器；`player.volume` 写点仍只在 `ReplayGainController` |

**既有必须保持绿**

- `ReplayGainGateTest`、`ReplayGainMathTest`、`ReplayGainTagReaderTest`；`ReplayGainStateTest` 适配合并后语义（不再有旧独立开关；标签路径由音量平衡驱动）——该测试用反射按名字取私有字段 `enabled` / `gains`（用例 `:52-71`「per player keys retain independent gains」/ `:38-50`「prepare next never commits…」；v1.17 校正：原文 `:47-72` / `:75-81` 是旧行号，现文件 102 行、两用例分别在 `:38` / `:52`）并断言「标签 -6 dB 时 `main.volume == 0.5011872f`」（`:68`，容差 1e-4），字段改名或增益改走处理器时测试本体须同轮改（具体改法见 §12.8 ④）；`ReplayGainMathTest` 的「`replayGainLinear(正数) == 1`」保持不变（该函数只减不增，生产路径改走 `balanceGainDb` / `linearFromDb`）
- `SettingsCoverageGateTest`（12 分区/3 组/**49 卡** —— 卡⑥ 加入后同轮改测本；「缓存 4 统计卡」断言不动）、`SettingsValueWidthGateTest`、`SettingsSectionWiringGateTest`、`SettingsRowWidthScanTest`、`SettingsGroupCoverageTest`、`SettingsGroupCardContractTest`
- `NowPlayingLandscapeGateTest`、`PortraitNowPlayingGateTest`、`TvNowPlayingFeedbackGateTest`、`NowPlayingTopGapGateTest`
- `SmallTouchTargetScanTest`（守 `<40dp` 元素直接挂 clickable；非 ≥48dp 门禁）、`StringsKeyParityTest`（中英键+占位符）、`scripts/audit_small_touch_target.py`
- 全量：`testDebugUnitTest`（4200+ 例，2026-12-25 `@Test` 计数 4205）、`lintDebug`（0 error）

**真机验收（电视由所有者执行）**：同曲开关对比；大声曲/小声曲归一后听感接近；拉杆 -16→-14→-18 即时；切歌不咔哒；跨淡两曲均平衡；重启/备份恢复保持；关开关回到原样；**无标签曲目（本地 + 网络/NAS 流）**：首次开播先原声 → 测得后自动平滑平衡（不重播不咔哒）→ 再次播放直接平衡（不再抽样）；**抽样期间播放不中断、不卡顿**（网络流首播需拉流抽样，注意弱网/直播流情形）；带标签曲目不被再抽样（日志无 L2 行）；不可测曲目（无解码器/源打不开）保持原声。

---

## 九、风险与回滚

| 风险 | 影响 | 缓解 |
|---|---|---|
| 现代流行母带（-8…-10 LUFS）归一到默认 -16 时被砍 6–8 dB，用户觉得「声音变小」 | 误以为功能坏了 | 预期行为（归一化本质）；文案说明 + 目标档可调（-23…-12）；切片对比演示 |
| 提升后峰值过满导致削波（有无峰值数据都成立） | 失真/爆音 | **末端前视峰值限幅器（ceiling -1 dBFS，仅在 ON 时介入）**保证输出不过限；单测断言样本 ≤ ceiling；不按峰值截断增益（Q3）。⚠️ **攻击必须是「前视窗口内线性斜坡」**：瞬时 `min(env, wmin)` 会在峰值前 5 ms 一帧阶跃 ⇒ 咔哒（P0-4）；每帧固定限速 1/N 在 `flush()`（切歌/seek）后必然越界 ⇒ 16-bit 硬削波 ⇒ 开头爆音（P0-1）；单测覆盖「flush 后重入」与「峰前持续段 + 单帧峰值」平滑性（§12.5.1） |
| **OFF 时限幅器仍介入**（v1.16 新增） | 关闭音量平衡后 0 dBFS 母带仍被压到 −1 dBFS ⇒ 不是「原声」，违背「关闭即原声」与 DoD | 限幅器介入条件 = `limiterOn \|\| smooth > 1f \|\| targetGain > 1f`；OFF 且 `smooth==1f && targetGain==1f` ⇒ bit-exact memcpy；单测：OFF + 0 dBFS 满幅输入 ⇒ 输出逐样本等于输入（§12.5.2，P0-3） |
| **「文件暂时打不开」被当成永久不可测** | 未下载 / 存储卡掉线 / 文件被清理的曲目被永久标 FAILED ⇒ **永远原声、无法自愈**（`algoVer` 不变 ⇒ 缓存永远命中 FAILED 条目） | 失败分档按**抛出位置**：源读取 `IOException` / 权限 ⇒ `transient=true`、**不落缓存不落 FAILED**；`createDecoderByType`（含其 `IOException`）→ 无解码器（**永久**）、无音轨 / mime 不支持 ⇒ `transient=false` 落 FAILED（§12.4.4，P0-2） |
| 静曲大幅提升（如 +14 dB）+ 限幅 ⇒ 动态压缩/失真感 | 听感变「扁」 | 限幅深度打 `AppLog.w`（Q9：音量平衡设置区不放状态行）；可选高级「最大提升」上限可调低；文案说明限幅代价，不隐瞒 |
| 标签值脏/异常 | 增益乱跳 | `±24 dB` 合法域 + 限幅 + 异常一律 1.0 |
| 处理器与输出格式不匹配（float/高解析） | 平衡不生效 | 支持 16-bit 与 float；其它旁路并打日志；实现时实测确认 `DefaultAudioSink` 实际编码 |
| 跨淡副播放器漏装处理器 | 跨淡期间失衡 | `VolumeBalanceGateTest` 硬断言两处安装 |
| 与「应用内音量」混淆 | 用户调错旋钮 | 命名/描述区分（「音量平衡」vs「应用内音量」）、相邻摆放、拉杆右侧带数值；本文与设置文案讲清 |
| 开播抽样耗时（旧电视解码慢）期间原声 | 前几秒尚未平衡，用户以为没生效 | Q4 裁决口径（预期行为，不阻塞播放）；测得后斜坡平滑衔接不重播；缓存命中后下次开播即刻平衡；**8 s 超时且已结算 ≥1 块 ⇒ 直接用部分样本出结果（v1.10，§12.4.4 步 6），弱机不至于 3 次后永久原声**；`AppLog` 记耗时；预读下一首可提前排队（优化，不作承诺） |
| 测量结果迟到跨曲 | 错曲被应用增益 | 按 assignment/generation 校验；迟到只写缓存不覆新曲（单测断言） |
| **音量写在非应用线程**（测量/清缓存/拉杆回调起在 IO 协程） | 真机 `IllegalStateException` 崩溃（编译与 Robolectric 都不报） | §12.6.1「🔴 线程铁律」：`scope.launch{}` 留主线程，只有 `LoudnessAnalyzer.measure` 用 `withContext(samplingDispatcher)`；`VolumeBalanceStateTest` + 真机验收「测得瞬间 / 缓存页清除瞬间 / 连续拖杆不闪退」 |
| 测量结果落地时该曲正在淡入（用 `fadeFactor=1f` 重算） | 音量突然拉满 ⇒ 咔哒/爆音 | `Assignment` 带 `fadeFactor`（§12.6.3 要点 2），重算沿用当前淡入系数；`BalanceGainProcessor` 侧另有 20 ms 斜坡 |
| DataStore JSON map 膨胀 | 启动/写入变慢 | 上限 **5 000 首** + **FIFO 淘汰**（`addedAt` 最旧先删、重播不刷新）；缓存不进备份；读侧解析放 IO（见下条） |
| 响度缓存 5000 条（约 0.4 MB JSON）在主线程解析/序列化 | 掉帧、切歌/进设置页卡顿 | 当前 `ReplayGainController` scope 是 `Dispatchers.Main.immediate`（`:42`）⇒ 新 map 的 flow 必须 `flowOn(Dispatchers.IO)`（或内存快照）；写侧整份序列化留 DataStore IO 线程；上限 5000 + FIFO |
| 开播抽样与播放解码并发（旧电视 API 22 解码器实例受限） | 抽样失败，或播放被挤掉/卡顿 | 抽样单并发 1 + 音频解码器；失败分流（临时失败不缓存、下次重试，不可读永久原声）；真机验收加「抽样期间播放不中断、不卡顿」；实测失败率高再考虑只在暂停/静音窗口抽样（优化，不作承诺） |
| 老设备 API 22 兼容 | 老电视不可用 | 只用既有 Media3 AudioProcessor API 与既有解码路径；不引入新系统 API/权限；Q4 已裁决不做全库扫描/网络流抽样 |
| 旧用户迁移出错（旧 ON 变 OFF / 目标档错） | 升级后原响度归一失效或音量骤变 | 迁移单测四象限（ON/OFF/未写/幂等）+ 迁移目标 `-18 LUFS` 断言；旧 key 保留可回退 |
| **回滚** | — | 开关默认 OFF；删新 keys/缓存不伤旧数据；旧 `replayGainEnabled` key 保留不读 ⇒ 回退代码即恢复旧开关值；新开关关掉即原声 |

---

## 十、交付 DoD（验收清单）

- [x] Q1（已裁决：合并）已落地：旧「响度归一」开关行/文案/公开面已删，旧 `replayGainEnabled=true` 迁移为 音量平衡 ON + 目标 -18 LUFS（单测覆盖）
- [x] Q2（已裁决：LUFS 整数档）已落地：`volume_balance_target_lufs`（-23…-12、默认 -16）取代百分比键；预设芯片 + 1 LUFS 步进拉杆
- [x] Q4（已裁决：开播按需抽样 + 原声兜底 + 缓存 FIFO）已落地：无标签本地曲目开播先原声 → 测得后不重播平滑切到目标增益并写缓存；再次播放命中缓存 0 抽样；缓存上限 5 000 首按 `addedAt` FIFO 淘汰；迟到结果只写缓存不覆新曲；不可测曲目保持原声
- [x] Q5–Q8（已裁决：Q7 播放页不加控件、仅设置页且开关即全局生效；其余按推荐）已落地：K 加权 30 s 抽样 LUFS + 峰值；主播放器 + 跨淡副播放器；默认 OFF
- [x] 设置页：开关 + 预设芯片 + 拉杆（右侧 `"-16 LUFS"` + 派生副显示 `"≈ 53%"`、1 LUFS 步进）可操作；TV D-pad 与手机触屏可用；关闭时拉杆置灰
- [x] 设置页开关打开即全局自动生效（播放页不加控件；`NowPlayingScreen` / `NowPlayingBranch` 零改动、不建 `VolumeBalanceControl`）
- [x] 默认值与默认开关按裁决；重启保持；备份/恢复包含新设置
- [x] 大声曲衰减、小声曲提升**到目标值**（Q3：不被峰值截断；`VolumeBalanceMathTest` / `VolumeBalanceStateTest` 覆盖；真机听感对比归电视验收项）
- [x] 末端限幅器生效：满幅峰值 + 提升增益时输出样本 ≤ -1 dBFS（无硬削波）；限幅深度日志可查；攻击为前视窗口内线性斜坡（无峰前阶跃，§12.5.2）
- [x] 🔴 **限幅器 `flush()` 后不越界**（P0-1）：切歌 / seek 后首段输出仍 ≤ ceiling、无 16-bit 削波平台；
      单测「flush 后重入」绿，且「攻击改回固定限速 1/N 版 ⇒ 该断言失败」的负向自证也绿
- [x] 🔴 **OFF 即原声（P0-3）**：`limiterOn=false`、`targetGain=1f` 时 0 dBFS 满幅输入 `out[i+N] == in[i]` 逐样本 bit-exact 透传（**固定 N 帧延迟线仍走**，消 `coerceIn` / 无削波），`takeLimitDepthDb()==0`；ON→OFF 的 20 ms 斜坡期间 `smooth>1` 仍受限幅器保护，`smooth<1` 仍乘增益（v1.17）；`queueEndOfStream()` 排空尾 N 帧、输出总帧数 == 输入总帧数（v1.17）
- [x] 🔴 **失败分流三档且按抛出位置**（P0-2）：源文件暂时不可读（不存在 / 权限 / 源读取 IO）⇒ **不落 FAILED**、下次开播可重试；
      真·不可测（无音轨 / mime 不支持 / `createDecoderByType` 的 `IOException`）才落 FAILED
- [x] `LoudnessAnalyzer` 的所有 `dequeue*` 调用传有限超时（非 `-1`），超时判据可由注入时钟触发；`takeLimitDepthDb()` 与音频线程 `minEnv` 写入同步（锁或原子量）
- [ ] 换曲/开关/拖杆无爆音；跨淡两曲各自平衡；关闭后与原声一致（**换曲增益在转场回调内生效**，口径见 §4.5）；真机与旧版本对比：关闭音量平衡播放同一曲听感 / 切歌 gap 无差异（确认 5 ms 前视截尾不影响 gapless）——**待真机**
- [x] 不可测曲目保持原声 0 dB、不被乱处理；日志可查每曲决定与 L2 测得耗时/是否应用（超时到点已出部分结果时日志带 `partial`）
- [ ] **不跨线程写音量**：测得瞬间 / 缓存页清除瞬间 / 连续拖拉杆 / 淡入中测得，四种操作真机与手机均不闪退（§12.6.1 线程铁律）；淡入途中测得不出现音量突跳——**待真机**
- [ ] 无标签曲目抽样期间播放不中断、不卡顿（真机观察）；带标签曲目不被再抽样（日志无 L2 行）——**待真机**（代码侧：`prepareFor` 先于 `commit`、`reading` 命中不排 L2）
- [x] 旧接线删净：`grep -rn "replayGainEnabled" app/src/main/java` 只剩迁移/底座（`RoadmapPreferences` 旧键读取、迁移代码、保留说明），`SettingsScreen.kt` / `PlayerSettingsSection.kt` / `PlayerManager.kt` / `PlaybackService.kt` 一处不剩
- [x] **缓存管理页 卡⑥「响度分析缓存」（Q9）**：概况只读显示 `已测 N 首 · 约 X（上限 5000 首）`（空显 `暂无缓存`）+「清除响度分析缓存」按钮（`count > 0` 可点）；清除后统计归零、当曲回原声、重启后仍为空；**L1 标签 map 不被清**；音量平衡设置区 / 播放页无统计与清除入口
- [x] `SettingsCoverageGateTest` 分组卡计数 48 → 49 同轮改测本并绿；「缓存 4 统计卡」断言仍 4；`CacheInventoryGateTest` 不变
- [x] 新增单测全绿；既有门禁全绿；lint 0 error；全量单测通过——全量 `testDebugUnitTest` 518 类 4306 例 0 失败 0 错误（1 跳过），`assembleDebug` 成功，`lintDebug` 0 error（378 warning）；顺带补 `player/dsd/DsdExtractor.kt` / `DsdExtractors.kt` 的 `@OptIn(UnstableApi::class)` 注解使 lint 归零
- [ ] 手机验证完成；电视由所有者本人验收通过——**待所有者**
- [x] 版本号已提升：`app/build.gradle.kts` `versionCode 246 → 247`、`versionName "2.40.6" → "2.40.7"` + 注释一行；`CHANGELOG.md` 新增 `[v2.40.7]` 节；`docs/technical-overview.md` §10.490 记版本号变更
- [x] `CHANGELOG.md`、`docs/technical-overview.md` §10.490、本文状态更新；`python scripts/check_doc_parity.py` 0 差异（main `2af8fe6` → 私有分支 `5757dd7`；parity 退出码 0，白名单外零差异）

---

## 十一、审阅记录（已移至独立文件）

> 第 1–8 轮全文审阅留痕（原 §十一、§十三–§十八）与版本记录见 `docs/archive/volume-balance-review-log.md`；本文只保留当前有效的实施口径（方案 **v1.16**）。

---

## 十二、开发级细节（v1.8「完善到可开发层次」——可直接照写）

> 本章给到**照着落码**的粒度：类签名、DataStore 实名键、JSON 形状、算法系数与公式、接线片段、双语文案、单测断言数值。
> 与前面章节冲突处以本章为准（相关前置小节已同步回填）。实现顺序仍按 §六。
> **v1.10 第 2 轮复审已把「照抄即坏」的骨架修成可编译 / 真机不崩的形态**（§12.6.1 线程铁律、§12.6.3 重写、§12.7.2 完整体、
> §12.10.2 / §12.10.3 现测行号）；动手之前先读 §12.6.1 与 §12.10.3 顶部注。
> 新增文件均在 `com.nasmusic.tv.*` 既有包路径下；代码块是**骨架 + 关键实现**，可直接贴进 IDE 再补 Ctrl+O 缺的 import。

### 12.1 命名速查

| 项 | 值（实名） | 位置 |
|---|---|---|
| 设置键（DataStore 实名） | `settings_volume_balance_enabled`（Boolean）/ `settings_volume_balance_target_lufs`（Int）/ `settings_volume_balance_max_boost_db`（Int）/ `settings_volume_balance_migrated`（Boolean） | `AppPreferences` 的 DataStore |
| 响度缓存键（DataStore 实名） | `roadmap_volume_balance_loudness_map`（JSON map） | roadmap DataStore（同 `roadmap_replay_gain_map`） |
| AppPreferences 公开 Flow | `volumeBalanceEnabled` / `volumeBalanceTargetLufs` / `volumeBalanceMaxBoostDb` | `AppPreferences` |
| PlayerPrefs 门面 | 同上 3 个 Flow + `setVolumeBalanceEnabled` / `setVolumeBalanceTargetLufs` / `setVolumeBalanceMaxBoostDb` | `PlayerPrefs` |
| 新类 | `VolumeBalance`（object，纯函数）· `LoudnessEntry`（data class）+ `LoudnessCacheStats`（data class，v1.9）· `LoudnessAnalyzer`（object + 纯测核心）· `BalanceGainProcessor`（AudioProcessor，含 `GainTarget`）· `SettingSliderRow`（Composable） | 见 §12.2 / 12.4 / 12.5 / 12.7.4 |
| 协调者 | `ReplayGainController`（扩展；**仍是 `player.volume` 唯一写者**） | `player/ReplayGainController.kt` |
| 缓存管理页（v1.9 / Q9） | `LoudnessCacheStats(count, bytes)` · `RoadmapPreferences.volumeBalanceLoudnessStatsFlow()` / `clearVolumeBalanceLoudness()` · `CacheSettingsActions.onClearLoudnessCache` · `rememberLoudnessCacheStats()`（section 内）· `MainViewModel.clearLoudnessCache()` · 字符串 `settings_loudness_cache_group / _group_desc / _info / _empty / _clear / _clear_desc` + `status_loudness_cache_cleared` | §12.10 / §12.3.1 / §12.3.6 / §12.7.7 |
| 常量 | `VolumeBalance.TARGET_MIN_LUFS=-23` / `TARGET_MAX_LUFS=-12` / `TARGET_DEFAULT_LUFS=-16` / `STEP_LUFS=1` / `MAX_CUT_DB=24f` / `MAX_BOOST_DB=24f` / `RG_REF_LUFS=-18f` / `CEIL_DB=-1f`；`LoudnessAnalyzer.ALGO_VER=1`；`RoadmapPreferences.LOUDNESS_CACHE_MAX=5000`；`BalanceGainProcessor.RAMP_MS=20` × `LOOKAHEAD_MS=5.0` × `RELEASE_MS=120.0` | — |

### 12.2 `data/model/VolumeBalance.kt`（纯函数，可直接粘贴）

```kotlin
package com.nasmusic.tv.data.model

import kotlin.math.pow

/**
 * 音量平衡（目标响度归一）纯函数口径 —— 不碰 Android / DataStore。
 * 所有非有限 / 越界输入一律回落中性值（0 dB / 1.0），不猜。
 */
object VolumeBalance {
    const val TARGET_MIN_LUFS = -23
    const val TARGET_MAX_LUFS = -12
    const val TARGET_DEFAULT_LUFS = -16
    const val STEP_LUFS = 1
    const val MAX_CUT_DB = 24f
    const val MAX_BOOST_DB = 24f
    const val MAX_BOOST_LIMIT = 24          // volume_balance_max_boost_db 的合法上限（Int）
    /** ReplayGain 参考口径：REPLAYGAIN_*_GAIN 的语义 = 把该曲调到 -18 dBFS 参考（R128 已 +5 dB 对齐）。 */
    const val RG_REF_LUFS = -18f
    /** 末端前视限幅器 ceiling（dBFS）。 */
    const val CEIL_DB = -1f
    /** 预设档位（设置页芯片，此顺序即展示顺序）。 */
    val PRESETS: List<Int> = listOf(-23, -18, -16, -14, -12)

    fun clampTarget(lufs: Int): Int = lufs.coerceIn(TARGET_MIN_LUFS, TARGET_MAX_LUFS)

    /** 派生副显示 / 旧口径换算：pct = (lufs + 24) / 15 × 100（-18 ⇔ 40%、-16 ≈ 53.33%）。
     *  v1.15：**有 UI 调用方** —— 设置页拉杆行右侧的「≈ 53%」小字（§12.7.4 / §12.7.5）。 */
    fun pctFromLufs(lufs: Int): Float = (clampTarget(lufs) + 24) * 100f / 15f

    /** 旧百分比口径 → LUFS（lufs = -24 + 15 × pct / 100）。
     *  ⚠️ **防御性 helper，当前无实际调用方**：旧 `volume_balance_target_pct` 键从未发布（Q2 起即改 LUFS 档），
     *  §12.3.5 的迁移走 `RG_REF_LUFS.toInt()` 直写 -18、不经本函数。保留仅为口径完整，勿误读为迁移必用；
     *  若确认无外部依赖可删，删后不影响任何生产路径。 */
    fun lufsFromLegacyPct(pct: Int): Int =
        clampTarget((-24.0 + 15.0 * pct.coerceIn(0, 100) / 100.0).toInt())

    /** 标签 dB → 曲目响度：trackLufs = RG_REF_LUFS − gainDb；非有限 → null。 */
    fun trackLufsFromReplayGainDb(gainDb: Float): Float? =
        if (!gainDb.isFinite()) null else RG_REF_LUFS - gainDb

    /** 目标增益 = target − track；夹在 [−24, min(24, maxBoost)]。**不按峰值截断**（Q3）。 */
    fun balanceGainDb(trackLufs: Float, targetLufs: Int, maxBoostDb: Int = MAX_BOOST_LIMIT): Float {
        if (!trackLufs.isFinite()) return 0f
        val db = clampTarget(targetLufs).toFloat() - trackLufs
        if (!db.isFinite()) return 0f
        val boost = maxBoostDb.coerceIn(0, MAX_BOOST_LIMIT).toFloat()
        return db.coerceIn(-MAX_CUT_DB, minOf(MAX_BOOST_DB, boost))
    }

    /** dB → 线性倍数；非有限或超出 ±24 → 1.0。 */
    fun linearFromDb(db: Float): Float =
        if (!db.isFinite() || db !in -MAX_CUT_DB..MAX_BOOST_DB) 1f else 10.0.pow(db / 20.0).toFloat()

    /** 限幅深度预估（只有 L2 实测曲有峰值）：max(0, peakDb + gainDb − CEIL_DB)。 */
    fun estLimitDb(peakDb: Float?, gainDb: Float): Float {
        if (peakDb == null || !peakDb.isFinite() || !gainDb.isFinite()) return 0f
        return maxOf(0f, peakDb + gainDb - CEIL_DB)
    }

    /** 缺响度数据（未测得 / 标签 NONE）→ 原声 1.0。 */
    fun linearFor(trackLufs: Float?, targetLufs: Int, maxBoostDb: Int = MAX_BOOST_LIMIT): Float =
        if (trackLufs == null) 1f else linearFromDb(balanceGainDb(trackLufs, targetLufs, maxBoostDb))
}
```

**单测锚点**（`VolumeBalanceMathTest`，容差 1e-4）：`linearFromDb(-24f)=0.06310`、`linearFromDb(24f)=15.8489`、`linearFromDb(0f)=1f`、`linearFromDb(Float.NaN)=1f`、`linearFromDb(25f)=1f`；`balanceGainDb(-30f,-16,24)=+14f`（静曲算足）、`balanceGainDb(-2f,-16,24)=-14f`、`balanceGainDb(-30f,-16,6)=+6f`（maxBoost 生效）、`balanceGainDb(Float.NaN,-16,24)=0f`；`trackLufsFromReplayGainDb(-6f)=-12f` ⇒ `balanceGainDb(-12f,-18)=-6f`（**与旧响度归一 -6 dB 逐 dB 一致**，Q1 等价性断言）；`pctFromLufs(-18)=40f`、`pctFromLufs(-16)=53.333f`、`lufsFromLegacyPct(40)=-18`；`estLimitDb(-0.5f, 3f)=3.5f`、`estLimitDb(null, 3f)=0f`。

### 12.3 偏好层（可直接粘贴）

#### 12.3.1 `data/model/LoudnessEntry.kt`（响度缓存值；只存 L2 实测）

```kotlin
package com.nasmusic.tv.data.model

/**
 * 响度缓存条目（L2 实测；Gson 序列化为 DataStore JSON map 的值）。
 * - lufs / peakDb：集成响度（LUFS）与样本峰值（dBFS）。
 * - algoVer：`LoudnessAnalyzer.ALGO_VER`；不一致 ⇒ 视为失效（重测并覆盖）。
 * - addedAt：写入毫秒时间戳，**FIFO 淘汰**按它取最旧（重播不刷新，非 LRU）。
 * - failed = true：NEG 标记（连续 3 次临时失败后写入）——该曲不再抽样、保持原声。
 */
data class LoudnessEntry(
    val lufs: Float = 0f,
    val peakDb: Float? = null,
    val algoVer: Int = 0,
    val addedAt: Long = 0L,
    val failed: Boolean = false,
)
```

```kotlin
/**
 * 响度分析缓存概况（缓存管理页 卡⑥ 只读统计；v1.9 / Q9）。
 * bytes = 该键 JSON 字符串的 UTF-8 字节数（≈0.1 KB/首，`songKey` 长度决定）—— 只作「约」显示；
 * 不并入缓存页顶部「总占用」（那份来自 CacheInventory 文件扫描；响度 map 已含在 datastore「设置存储」项内，避免双计）。
 */
data class LoudnessCacheStats(
    val count: Int = 0,
    val bytes: Long = 0L,
)
```
> 口径（v1.8 定稿）：**L1 标签曲不入响度缓存** —— 标签值已由 `roadmap_replay_gain_map`（`ReplayGainInfo`）持久化，用 `trackLufsFromReplayGainDb(dB)` 即时反推，不重复落盘（此前写的「写 `source=TAG` 条目」作废，`source` 字段取消）。

#### 12.3.2 `AppPreferences` 新增块（`data/prefs/AppPreferences.kt`，放在 `appVolume` 段之后）

```kotlin
// --- 音量平衡（v2.40.7，方案 docs/archive/volume-balance-dev-plan.md §12）---
private val keyVolumeBalanceEnabled = booleanPreferencesKey("settings_volume_balance_enabled")
private val keyVolumeBalanceTargetLufs = intPreferencesKey("settings_volume_balance_target_lufs")
private val keyVolumeBalanceMaxBoostDb = intPreferencesKey("settings_volume_balance_max_boost_db")
private val keyVolumeBalanceMigrated = booleanPreferencesKey("settings_volume_balance_migrated")

val volumeBalanceEnabled: Flow<Boolean> = dataStore.data.map { it[keyVolumeBalanceEnabled] ?: false }

val volumeBalanceTargetLufs: Flow<Int> = dataStore.data.map {
    VolumeBalance.clampTarget(it[keyVolumeBalanceTargetLufs] ?: VolumeBalance.TARGET_DEFAULT_LUFS)
}

val volumeBalanceMaxBoostDb: Flow<Int> = dataStore.data.map {
    (it[keyVolumeBalanceMaxBoostDb] ?: VolumeBalance.MAX_BOOST_LIMIT).coerceIn(0, VolumeBalance.MAX_BOOST_LIMIT)
}

suspend fun setVolumeBalanceEnabled(enabled: Boolean) {
    dataStore.edit { it[keyVolumeBalanceEnabled] = enabled }
}

suspend fun setVolumeBalanceTargetLufs(lufs: Int) {
    dataStore.edit { it[keyVolumeBalanceTargetLufs] = VolumeBalance.clampTarget(lufs) }
}

suspend fun setVolumeBalanceMaxBoostDb(db: Int) {
    dataStore.edit { it[keyVolumeBalanceMaxBoostDb] = db.coerceIn(0, VolumeBalance.MAX_BOOST_LIMIT) }
}
```
（需 import `com.nasmusic.tv.data.model.VolumeBalance`。四个 `…PreferencesKey` 与 `keyAppVolume` 同区声明在 `AppPreferences` 内即可。）

#### 12.3.3 `PlayerPrefs` 门面（`data/prefs/PlayerPrefs.kt` 追加）

```kotlin
// 音量平衡（方案 §12）
val volumeBalanceEnabled = prefs.volumeBalanceEnabled
val volumeBalanceTargetLufs = prefs.volumeBalanceTargetLufs
val volumeBalanceMaxBoostDb = prefs.volumeBalanceMaxBoostDb
suspend fun setVolumeBalanceEnabled(enabled: Boolean) = prefs.setVolumeBalanceEnabled(enabled)
suspend fun setVolumeBalanceTargetLufs(lufs: Int) = prefs.setVolumeBalanceTargetLufs(lufs)
suspend fun setVolumeBalanceMaxBoostDb(db: Int) = prefs.setVolumeBalanceMaxBoostDb(db)   // v1.14 补齐：§12.1 说的「3 个 Flow + 3 个 setter」第三个
```

#### 12.3.4 备份字段（`AppPreferences.BackupData` + export/import）

`BackupData` 数据类（`:2526` 附近）末尾加 **可空** 字段（旧备份缺字段 ⇒ Gson 留 null ⇒ 导入时不动本机，同 `httpApiEnabled: Boolean? = null` 先例）：

```kotlin
// v2.40.7 音量平衡（可空：旧备份缺字段 ⇒ 导入不动本机）
val volumeBalanceEnabled: Boolean? = null,
val volumeBalanceTargetLufs: Int? = null,
val volumeBalanceMaxBoostDb: Int? = null,
```

`exportBackupData()`（`:2567-2609` 里 `BackupData(` 构造调用处，`ds` 是当前快照）追加 3 行（**导出总写有效值，不写 null**）：

```kotlin
volumeBalanceEnabled = ds[keyVolumeBalanceEnabled] ?: false,
volumeBalanceTargetLufs = ds[keyVolumeBalanceTargetLufs] ?: VolumeBalance.TARGET_DEFAULT_LUFS,
volumeBalanceMaxBoostDb = ds[keyVolumeBalanceMaxBoostDb] ?: VolumeBalance.MAX_BOOST_LIMIT,
```

`importBackupData()`（`:2615-2765` 第二个 `dataStore.edit` 块末，`httpApiDefaultBackend` 行之后）追加（**越界必 coerce**，同 C01 口径）：

```kotlin
// v2.40.7 音量平衡：缺字段 = 不动本机；越界值夹回合法域
data.volumeBalanceEnabled?.let { prefs[keyVolumeBalanceEnabled] = it }
data.volumeBalanceTargetLufs?.let { prefs[keyVolumeBalanceTargetLufs] = VolumeBalance.clampTarget(it) }
data.volumeBalanceMaxBoostDb?.let { prefs[keyVolumeBalanceMaxBoostDb] = it.coerceIn(0, VolumeBalance.MAX_BOOST_LIMIT) }
```

#### 12.3.5 一次性迁移（跨两个 DataStore，幂等）

放在 `AppPreferences`（同文件，天气 Key 迁移函数旁边），并在 `startProviderMirrors(scope)` 里（`scope.launch { migrateWeatherApiKeyIfNeeded() }` 一行之后）加 `scope.launch { migrateVolumeBalanceIfNeeded() }`：

```kotlin
/**
 * v2.40.7 一次性迁移（Q1）：旧「响度归一」ON ⇒ 音量平衡 ON + 目标 -18 LUFS（旧 RG 参考口径）。
 * 旧键在 roadmap DataStore（RoadmapPreferences），新键在本 DataStore ⇒ 跨库读；幂等（migrate 标记同事务写）。
 */
suspend fun migrateVolumeBalanceIfNeeded() {
    val legacyOn = RoadmapPreferences.getInstance(context).replayGainEnabledFlow().first()
    dataStore.edit { prefs ->
        if (prefs[keyVolumeBalanceMigrated] == true) return@edit
        // 「从未写过」必须用 contains 判 —— 不能用 ?: false 读默认值代替（分不清「写过 false」与「没写过」）
        if (legacyOn && !prefs.contains(keyVolumeBalanceEnabled)) {
            prefs[keyVolumeBalanceEnabled] = true
            prefs[keyVolumeBalanceTargetLufs] = VolumeBalance.RG_REF_LUFS.toInt() // -18
            prefs[keyVolumeBalanceMaxBoostDb] = VolumeBalance.MAX_BOOST_LIMIT   // 24
        }
        prefs[keyVolumeBalanceMigrated] = true
    }
}
```
（需 import `kotlinx.coroutines.flow.first`。旧 `replayGainEnabledFlow()` / `KEY_REPLAY_GAIN_ENABLED` 保留（仅供本迁移与回退），其它生产代码不再调用。）

#### 12.3.6 `RoadmapPreferences` 响度缓存（map + FIFO）

```kotlin
/** 音量平衡响度缓存（L2 实测）。同 roadmap_replay_gain_map 的 JSON map 模式。 */
fun volumeBalanceLoudnessFlow(): Flow<Map<String, LoudnessEntry>> =
    dataStore.data
        .map { prefs -> parseMap(prefs[KEY_VOLUME_BALANCE_LOUDNESS], LoudnessEntry::class.java) }
        .flowOn(Dispatchers.IO)   // 5000 条 ≈0.4 MB JSON：解析不上主线程（§4.2）

suspend fun putLoudness(key: String, entry: LoudnessEntry) {
    dataStore.edit { prefs ->
        val current = parseMapStrict<LoudnessEntry>(prefs[KEY_VOLUME_BALANCE_LOUDNESS], LoudnessEntry::class.java)
            .toMutableMap()
        current[key] = entry
        // FIFO：超限删 addedAt 最小（最旧）的条目；重播/命中不刷新顺序（不是 LRU）
        while (current.size > LOUDNESS_CACHE_MAX) {
            val oldest = current.entries.minByOrNull { it.value.addedAt }?.key ?: break
            current.remove(oldest)
        }
        prefs[KEY_VOLUME_BALANCE_LOUDNESS] = gson.toJson(current)
    }
}
```
companion 里加：`private val KEY_VOLUME_BALANCE_LOUDNESS = stringPreferencesKey("roadmap_volume_balance_loudness_map")`、`const val LOUDNESS_CACHE_MAX = 5000`。（需 import `LoudnessEntry` / `LoudnessCacheStats` / `Dispatchers` / `flowOn`；`parseMap` / `parseMapStrict` 本文件已有。）

**v1.9 / Q9 追加（缓存管理页 卡⑥ 用；照贴）**：

```kotlin
/** 卡⑥ 概况：count = 条目数；bytes = 该键 JSON 的 UTF-8 字节数（只作「约」显示，不是独立文件占用）。 */
fun volumeBalanceLoudnessStatsFlow(): Flow<LoudnessCacheStats> =
    dataStore.data
        .map { prefs ->
            val json = prefs[KEY_VOLUME_BALANCE_LOUDNESS]
            if (json.isNullOrBlank()) LoudnessCacheStats()
            else LoudnessCacheStats(
                count = parseMap(json, LoudnessEntry::class.java).size,
                bytes = json.toByteArray(Charsets.UTF_8).size.toLong(),
            )
        }
        .flowOn(Dispatchers.IO)   // 5000 条 JSON 解析不上主线程（同 volumeBalanceLoudnessFlow）

/** 「清除响度分析缓存」（缓存管理页 卡⑥）：只删 L2 实测 map 键；L1 标签 map（roadmap_replay_gain_map）不动。 */
suspend fun clearVolumeBalanceLoudness() {
    dataStore.edit { it.remove(KEY_VOLUME_BALANCE_LOUDNESS) }
}
```

### 12.4 `backend/local/LoudnessAnalyzer.kt`（K 加权集成 LUFS + 峰值）

#### 12.4.1 API 与结果型

```kotlin
package com.nasmusic.tv.backend.local

/**
 * 开播按需响度抽样（L2 / Q4）。纯 Kotlin，无新依赖。
 * ⚠️ 阻塞函数：只在 ReplayGainController 的 IO 单线程队列（并发 1）里调用。
 */
object LoudnessAnalyzer {
    const val ALGO_VER = 1
    const val SAMPLE_MAX_MS = 30_000L      // 单次分析上限
    const val SKIP_FROM_MS = 60_000L       // 曲长 ≥ 60 s 才跳过前 10%（避开前奏/静音）
    const val BLOCK_MS = 400               // 块长
    const val HOP_MS = 100                 // 步进（75% 重叠）
    const val ABS_GATE_LUFS = -70.0        // 绝对门限
    const val REL_GATE_LU = 10.0           // 相对门限
    const val ANALYZE_TIMEOUT_MS = 8_000L  // 超时上限（v1.10 部分结果口径；每轮 dequeue 传有限超时，见 §12.4.4 步 6）
    const val DEQUEUE_TIMEOUT_US = 10_000L // 所有 dequeueInputBuffer / dequeueOutputBuffer 的有限超时（禁止 -1）

    sealed interface Result {
        /** partial=true：8 s 超时到点、已结算 ≥1 块（部分样本）；analyzedMs = 实际分析到的音频时长（ms）。 */
        data class Measured(
            val lufs: Float,
            val peakDb: Float,
            val partial: Boolean = false,
            val analyzedMs: Long = 0L,
        ) : Result
        /**
         * transient=true：**可重试**失败 —— 解码实例忙 / 超时 / 源读取失败（`setDataSource` / 读取循环的
         *   `IOException`）/ 文件不存在·权限（不写缓存、不写 FAILED，下次开播再试；文件可能在下载完成 / 存储卡恢复后可读）。
         * transient=false：**不可恢复**的失败 —— 无音轨 / mime 不支持 / 无解码器 / 全零样本
         *   （写 FAILED 标记，该曲永久原声）。
         * ⚠️ 分档按**抛出位置**而非异常类型：`MediaCodec.createDecoderByType()` 本身声明 `throws IOException`，
         *   它的 `IOException` / `UnsupportedOperationException` = **无解码器 ⇒ transient=false**。
         */
        data class Failed(val transient: Boolean) : Result
    }

    /**
     * source = MediaExtractor 能吃的本地源：绝对路径 / file:// / content://
     * now = 单调时钟（默认 `SystemClock.uptimeMillis`）；单测注入假时钟以便触发 8 s 超时 / 部分结果分支。
     */
    fun measure(
        context: android.content.Context,
        source: String,
        now: () -> Long = { android.os.SystemClock.uptimeMillis() },
    ): Result
}
```

#### 12.4.2 K 加权（任意采样率；系数按 ITU-R BS.1770 模拟原型双线性变换算）

```kotlin
// ① 预滤（高频架）：f0=1681.974450955533 Hz, G=3.999843853973347 dB, Q=0.7071752369554196
val K1 = tan(PI * 1681.974450955533 / fs)
val Vh = 10.0.pow(3.999843853973347 / 20.0)
val Vb = Vh.pow(0.4996667741545416)
val Q1 = 0.7071752369554196
val a01 = 1.0 + K1 / Q1 + K1 * K1
b1[0] = (Vh + Vb * K1 / Q1 + K1 * K1) / a01
b1[1] = 2.0 * (K1 * K1 - Vh) / a01
b1[2] = (Vh - Vb * K1 / Q1 + K1 * K1) / a01
a1[0] = 2.0 * (K1 * K1 - 1.0) / a01
a1[1] = (1.0 - K1 / Q1 + K1 * K1) / a01

// ② RLB 高通：f0=38.13547087602444 Hz, Q=0.5003270373238773
val K2 = tan(PI * 38.13547087602444 / fs)
val Q2 = 0.5003270373238773
val a02 = 1.0 + K2 / Q2 + K2 * K2
b2[0] = 1.0; b2[1] = -2.0; b2[2] = 1.0
a2[0] = 2.0 * (K2 * K2 - 1.0) / a02
a2[1] = (1.0 - K2 / Q2 + K2 * K2) / a02
```
- 每声道先级 ① 后级 ②，**Direct Form II Transposed**（double 累加）：`y = b0*x + z1; z1 = b1*x − a1*y + z2; z2 = b2*x − a2*y`。
- **48 kHz 核对值**（写单测断言系数，FS≈1e-9）：`b1 = 1.53512485958697 / -2.69169618940638 / 1.19839281085285`，`a1 = -1.69065929318241 / 0.73248077421585`；`b2 = 1 / -2 / 1`，`a2 = -1.99004745483398 / 0.99007225036621`。
- 声道权重统一取 1.0（单声道 1 声道；≥2 声道时**只取前两声道**，其余丢弃）。

#### 12.4.3 块 / 门限 / 集成响度（精确公式）

```
每个 HOP_MS 结算 hop：hopMs[ch] = Σ y² / hopSamples      // y 为 K 加权输出
块均方 blockMs[ch] = 最近 4 个 hop 的 hopMs 的算术平均     // 400 ms 块 / 100 ms 步进
块响度 blockL[l] = -0.691 + 10·log10( Σ_ch blockMs[ch] )  // 单/双声道权重 1

绝对门：abs = { l | blockL[l] > -70.0 }                     // 空 ⇒ 不可测（Failed(false)）
相对门：rel = -0.691 + 10·log10( mean_{l∈abs} Σ_ch blockMs[l][ch] ) − 10.0
最终：  fin = { l ∈ abs | blockL[l] > rel }
集成：  lufs = -0.691 + 10·log10( mean_{l∈fin} Σ_ch blockMs[l][ch] )
```
- 峰值 `peakDb = 20·log10(max |x|)`，**取 K 加权前**的原始解码样本（单/双声道绝对最大）；全零 → 不可测。
- 只结算**完整 400 ms 块**（末尾不足一块的尾巴丢弃）；总分析样本 < 400 ms → 不可测。
- 精度口径：抽样是**估计值**（典型 ±1–2 LUFS），文案与日志不得写「精确响度」。

#### 12.4.4 抽样窗口与解码（可粘贴的骨架）

```kotlin
// 窗口：曲长 ≥ 60 s ⇒ 跳过前 10%；分析 min(30 s, 剩余)；曲长未知 ⇒ start=0 / 30 s
val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
// 照仓内既有写法（DemucsSeparator.kt:636-637：先 containsKey 再 getLong）——不依赖「缺键返回 0」的平台默认行为
// 注：KEY_DURATION 也可能存在但为 0（某些流）⇒ 同样按未知（0）走 start=0 / 30 s 分支
val startUs = if (durationUs >= 60_000_000L) durationUs / 10 else 0L
val analyzeUs = if (durationUs > 0) minOf(30_000_000L, durationUs - startUs) else 30_000_000L
```
解码套路（照 `DemucsSeparator.decodeAudioToTempFile` `:597` 的 MediaExtractor + MediaCodec 写法，**但不出临时文件**、流式喂给分析核心）：
1. 源串 `source`：`content://` ⇒ `extractor.setDataSource(context, android.net.Uri.parse(source), null)`；`file://…` ⇒ `extractor.setDataSource(context, android.net.Uri.parse(source), null)`（或去掉 scheme 后的路径）；裸绝对路径 ⇒ `extractor.setDataSource(source)`。⛔ 不要对 `file://` 串直接 `setDataSource(String)`（它是「网络 URL」重载，不保证吃本地 scheme）。
2. 选第一条 `mime.startsWith("audio/")` 的轨道；`MediaCodec.createDecoderByType(mime)` + `configure(format, null, null, 0)` + `start()`。
3. `startUs > 0` ⇒ `extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)`，**丢弃 `presentationTimeUs < startUs` 的输出帧**再开始喂。
4. 收到 `INFO_OUTPUT_FORMAT_CHANGED` 后以 `codec.outputFormat` 的 `KEY_SAMPLE_RATE` / `KEY_CHANNEL_COUNT` / `KEY_PCM_ENCODING` 为准（`4`=FLOAT 按 float 读，否则按 16-bit `sample/32768f` 读）；`outCh = min(2, channelCount)`，多余声道跳过。
5. 喂到累计样本时长 ≥ analyzeUs 即停；`finally` 里 `codec.stop()/release()`、`extractor.release()`（任何路径都不得漏）。
6. **超时不是直接失败**（v1.10 复审改；v1.16 补有界 dequeue）：用 `val t0 = now()` 起算，**所有 `dequeueInputBuffer` / `dequeueOutputBuffer` 必须传有限超时 `DEQUEUE_TIMEOUT_US = 10_000L`（禁止 `-1`，否则卡死时 8 s 超时无从触发）**；每轮循环先查 `now() - t0 ≥ ANALYZE_TIMEOUT_MS`（8 s）⇒ 先停手，**若已结算 ≥1 个有效块 ⇒ 直接用这些样本返回 `Measured(lufs, peakDb, partial = true, analyzedMs = 已喂样本时长 ms)`**（旧电视上「部分 30 s」的估计值仍远好于永久原声；≥60 s 才跳过前 10%，取到 ≥1 块即代表 ≥0.4 s 真实内容）；一块都没有才算 `Failed(transient = true)`。正常喂满返回 `Measured(..., partial = false, analyzedMs = analyzeUs / 1000)`。

**错误映射（决定是否写 FAILED 标记）** —— v1.15 拆三档；v1.16 改为**按抛出位置分流**（不看异常类型）：

| 抛出位置 / 情形 | 异常类型 | `Result` | 后续 |
|---|---|---|---|
| **源打不开 / 读取失败**：`setDataSource`、`extractSampleData`、`readSampleData`、读取循环（含 `content://` 存储卡掉线、已下载文件被清理） | `FileNotFoundException` / `SecurityException` / `IOException` | `Failed(transient = true)` | ⛔ **不写缓存**、不写 FAILED；下次开播再试 —— 文件**可能在下载完成 / 存储卡恢复后变得可读**，永久标记会让该曲永远失去平衡 |
| 无 `audio/` 轨道 / mime 不支持（`MediaExtractor` 无可用轨、`selectTrack` 失败） | — | `Failed(transient = false)` | 写 FAILED 标记（`failed=true`），永远原声 |
| **无解码器**：`MediaCodec.createDecoderByType(mime)` 抛（⚠️ 其声明就是 `throws IOException`，**不是暂态**）或 `UnsupportedOperationException`；`configure` 的 `UnsupportedOperationException` | `IOException` / `UnsupportedOperationException` | `Failed(transient = false)` | 写 FAILED 标记，永远原声 |
| 解码器忙 / `IllegalStateException` / `MediaCodec.CodecException`（含 `dequeueInputBuffer` 抛）；或 8 s 超时且**一块都没结算出来** | `IllegalStateException` / `CodecException` | `Failed(transient = true)` | 不写缓存；同 key 累计 3 次后写 FAILED 标记（3 次 = 三次开播机会，不是三次重试轰炸） |
| 8 s 超时但已结算 ≥1 有效块 | — | `Measured(partial = true, analyzedMs = …)`（部分样本） | 正常写缓存 + 平滑应用；日志带 `partial=true analyzedMs=…`（v1.17：字段在 `Measured` 结果型，§12.4.1） |
| 全零样本 / 有效块 < 1 | — | `Failed(transient = false)` | 写 FAILED 标记 |

> ⚠️ **为什么不能按异常类型一刀切**（v1.16）：`MediaCodec.createDecoderByType(String)` 在 Android API 上声明 `throws IOException`（无 codec 支持该 mime 时抛）。若写 `catch (IOException) → transient=true`，无解码器会被误归暂态、每次开播白试 3 次。实现必须把 `createDecoderByType` 单独 `try/catch` 映射为 `transient=false`，其余源读取 / 解码循环的 `IOException` 才映射 `transient=true`。

> ⚠️ **为什么「数据源打不开」不能算永久失败**（v1.15 依据）：本仓「文件暂时不在」是**常态**而非边缘情况 ——
> `Song.path` 只在本地音乐（`LocalMusicRepository.kt:162` 绝对路径 / `:339` content:// URI）与已下载曲目
> （`DownloadRepository.kt:201`）上有值；且仓内自己就有「本地已下载音频文件丢失时的在线回退」
> （`PlaybackService.kt:487-493` `isLocalFileMissing()`）。若把「打不开」归为永久并落 `failed=true`，
> 该曲此后**永远原声**（`algoVer` 不变 ⇒ 缓存永远命中 FAILED 条目），**没有任何自愈路径**。
> ⇒ 落 FAILED 的门槛收紧为「**不可恢复**的失败」：无音轨 / mime 不支持 / 无解码器。

#### 12.4.5 单测锚点（`LoudnessAnalyzerTest`）

- 双声道 1 kHz 正弦、峰值幅度 `10^(-23/20) = 0.0707946`、48 kHz、10 s ⇒ **−23.0 LUFS ±0.1**（EBU Tech 3341 用例 1 的对齐点）；44.1 kHz 同信号 ⇒ ±0.15。
- 同信号 −33 dBFS（幅度 `10^(-33/20)`）⇒ **−33.0 ±0.1**。
- 单声道 1 kHz 正弦、幅度 `10^(-23/20)` ⇒ **−26.0 ±0.1**（BS.1770 单声道低 3 LU 的声道权重核对）。
- 5 s 上述信号 + 20 s 数字静音 ⇒ 仍 **−23.0 ±0.2**（绝对门把静音块滤掉）。
- **部分结果**：喂 2 s 信号后通过**注入假时钟**推进 ≥8 s 触发超时分支 ⇒ 返回 `Measured(partial = true, analyzedMs ≈ 2000)` 且与全量结果差 ≤0.3 LUFS（证明「先出结果」不是猜）；正常喂满时 `partial = false`。
- 全静音 / 只有 300 ms 信号 ⇒ `Failed(transient = false)`。
- 🔴 **失败分档按抛出位置判定**（P0-2 回归门；v1.15 拆三档、v1.16 校正）：① 源文件不存在 / 权限拒绝 / 源读取 `IOException` ⇒ `Failed(transient = true)`（**不落 FAILED**，下次开播可重试）；② 无音轨 / mime 不支持 / 无解码器 —— **含 `createDecoderByType` 抛出的 `IOException`** ⇒ `Failed(transient = false)`（落 FAILED）；③ 8 s 超时且已结算 ≥1 块 ⇒ `Measured`。
  ⛔ 负向自证 1：把「源打不开」误归 `transient = false` 时，本断言**必须失败**；负向自证 2：把 `createDecoderByType` 的 `IOException` 误归 `transient = true` 时，本断言**必须失败**。
- **超时可触发**：`measure()` 注入 `now` 假时钟，每次 `dequeue*` 返回 `TRY_AGAIN_LATER` 时把假时钟推进 > 8 s ⇒ 无有效块时返回 `Failed(transient = true)`（证明超时判据依赖有限 dequeue 超时而非 `-1` 阻塞；源码扫描或单测断言无 `dequeue*Buffer(-1)`）。
- “48 kHz 系数 = 标准值” 断言见 §12.4.2；`ALGO_VER` 改号后旧条目失效（由 State 层测）。

### 12.5 `player/BalanceGainProcessor.kt`（PCM 增益 + 斜坡 + 前视峰值限幅器）

```kotlin
package com.nasmusic.tv.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow          // CEILING_LIN = 10.0.pow(-1.0 / 20.0)

/** 协调者写处理器增益与限幅开关的唯一口子（ReplayGainController 持有 WeakHashMap<ExoPlayer, GainTarget>）。 */
interface GainTarget {
    fun setTargetGain(linear: Float)
    /** 音量平衡总开关镜像（= balanceEnabled）：OFF ⇒ 限幅器旁路（bit-exact 透传）；ON ⇒ 限幅器按需介入。默认 no-op 便于测试假实现。 */
    fun setLimiterEnabled(enabled: Boolean) {}
    /** 自上次取走以来的最大限幅深度 dB（0 = 未限幅），取走并清零。协调者在 commit 换曲时调用打 W 日志（§4.3 / §4.8）；默认 0f 便于假实现。 */
    fun takeLimitDepthDb(): Float = 0f
}

@androidx.annotation.OptIn(UnstableApi::class)
class BalanceGainProcessor : AudioProcessor, GainTarget {
    companion object {
        const val TAG = "BalanceGain"
        const val RAMP_MS = 20          // 增益斜坡
        const val LOOKAHEAD_MS = 5.0    // 前视（≈ N 帧）
        const val RELEASE_MS = 120.0    // 限幅释放时间常数
        val CEILING_LIN = 10.0.pow(-1.0 / 20.0).toFloat()   // ≈ 0.8912509（-1 dBFS）
        private val EMPTY_BUFFER: ByteBuffer =
            ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    }

    @Volatile private var targetGain = 1f          // 协调者写（主线程）；音频线程只读
    @Volatile private var limiterOn = false        // 协调者写 = balanceEnabled（默认 false：OFF 透明；限幅器只在此为 true 或增益 > 1 时介入）
    override fun setTargetGain(linear: Float) { targetGain = linear.coerceIn(0f, 16f) }
    override fun setLimiterEnabled(enabled: Boolean) { limiterOn = enabled }

    private var configured = false
    private var ended = false
    private var encoding = C.ENCODING_PCM_16BIT
    private var channelCount = 2
    private var sampleRate = 44100
    // 延迟线（N 帧交错 float）+ 前视窗口 a 环（容量 N+1）、斜坡/限幅包络状态 ...
    // 见 §12.5.1；全部在 configure() 按 sampleRate 分配、运行期零分配
    // N = round(sampleRate * LOOKAHEAD_MS / 1000)（48 kHz = 240 帧 / 44.1 kHz = 220 帧）
    // ⛔ 快路径条件（严格）= `!limiterOn && smooth == 1f && targetGain == 1f`：bit-exact，但仍走固定 N 帧延迟线（out[i+N] == in[i]），不得进限幅器（OFF 即原声，P0-3）；
    // ⚠️ 限幅介入条件 = `limiterOn || smooth > 1f || targetGain > 1f` 不是快路径的补集：`limiterOn==false && smooth<1f`（ON→OFF 20 ms 衰减斜坡）仍须乘 smooth 走延迟线、只是限幅不介入（§12.5.1 步 4）；
    // 介入时攻击 = 前视窗口内线性斜坡 g[j]（每帧变化 ≤ 1/N，P0-4；禁瞬时 min、禁固定 1/N 限速，见 §12.5.1）；queueEndOfStream() 排空剩余 N 帧（不得丢弃）。

    // 限幅深度：音频线程每帧写 minEnv、主线程 takeLimitDepthDb() 读并清零 ⇒ 两端同一把锁（无竞争、开销可忽略）
    private val depthLock = Any()
    private var minEnv = 1f
    override fun takeLimitDepthDb(): Float = synchronized(depthLock) {
        val db = if (minEnv < 1f) (-20.0 * kotlin.math.log10(minEnv.toDouble())).toFloat() else 0f
        minEnv = 1f
        db
    }

    // ── AudioProcessor 接口（与 SpectralMaskProcessor 同写法：support 反参即透传；不支持返 NOT_SET）──
    // 以下 8 个 override 是签名示意：落码时必须补完整函数体（或临时 TODO()），本类非 abstract，不能只留声明
    override fun configure(input: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat
    override fun isActive(): Boolean = configured
    override fun queueInput(inputBuffer: ByteBuffer)
    override fun getOutput(): ByteBuffer
    override fun queueEndOfStream()
    override fun isEnded(): Boolean
    override fun flush()     // 清延迟线/包络，斜坡直接到位 smooth=targetGain；保留 targetGain 与 limiterOn
    override fun reset()     // 清全部 DSP 状态，**保留 targetGain 与 limiterOn**（同 SpectralMaskProcessor.reset 不清 enabled 的口径）
}
```

#### 12.5.1 逐帧算法（零过冲、零阶跃、OFF 透明的硬约束）

**索引口径（v1.16 定死）**：`j` = **输出帧索引**，`k = j + N` = 该输出帧对应窗口的最新输入帧；延迟线容量 N（先读后写）或 N+1，`aCirc` 容量 N+1。
每帧（交错样本，按 `channelCount` 取帧）：

1. **斜坡**：`targetGain` 变化时记 `rampFrom = smooth; rampLeft = rampFrames`；`rampFrames = RAMP_MS * sr / 1000`（48 kHz=960 / 44.1 kHz=882）。逐帧 `smooth = rampFrom + (target - rampFrom) * (1f - rampLeft.toFloat() / rampFrames.toFloat())`，`rampLeft--`（到 0 时 `smooth = target`）。
   ⛔ **必须写成浮点除法**：Kotlin 中 `Int / Int` 是整数除法 —— 首帧 `rampLeft == rampFrames`（商 1，`1 − 1 = 0` ⇒ `smooth = rampFrom`），**从第 2 帧起 `rampLeft/rampFrames == 0`（`1 − 0 = 1`）⇒ 立刻跳到 `target`**，20 ms 斜坡形同虚设、第 2 帧就爆音（v1.12 订正；v1.14 措辞校准：原文「除最后一帧外恒为 1」写反了，应是「除首帧外」）。
2. **乘增益**：`y[ch] = x[ch] * smooth`；帧峰 `p = max_ch |y[ch]|`。
3. **需求**：`a = if (p > CEILING_LIN) CEILING_LIN / p else 1f`。
4. **快路径与限幅判定（v1.17 订正，P0-3）**：
   - **快路径条件（严格）**：`fastPath = !limiterOn && smooth == 1f && targetGain == 1f`。
   - **限幅介入条件**：`limiterActive = limiterOn || smooth > 1f || targetGain > 1f`。
   - ⚠️ 两者**不是补集**：`limiterOn == false` 但 `smooth < 1f`（ON→OFF 的 20 ms 衰减斜坡，`targetGain` 已是 1f）时
     `fastPath = false` 而 `limiterActive = false` —— 这一路仍须**乘 `smooth`** 并走延迟线（把增益淡回 1），
     只是不进限幅包络、`minEnv` 不变。v1.16 的写法把「`limiterActive == false`」当成快路径条件 ⇒ 这一路会跳过
     乘增益直接透传，导致 ON→OFF 关不干净 / 一帧跳变。
   - `fastPath == true` ⇒ **bit-exact 透传，但仍走步骤 5 的固定 N 帧延迟线**：`out[j] = x[j−N]`
     （16-bit 逐字节 memcpy / float 逐值相等），不乘增益、**不进限幅器（步骤 6–8 跳过）**、不改 `minEnv`。
     ⛔ **不得绕过延迟线做零延迟直通** —— 否则 OFF 态 0 延迟、ON 态 ~5 ms 延迟，开关切换/切歌会错位断音；
     bit-exact 的正确断言是 `out[i + N] == in[i]`（不是 `out[i] == in[i]`）。OFF 态 0 dBFS 母带不会被压到 −1 dBFS。
   - `fastPath == false && limiterActive == false` ⇒ 仍走步骤 5 延迟线并输出 `y_j`（= `x*smooth`，延迟 N 帧），
     `env ≡ 1`、不改 `minEnv`。
   - 「后两项（`smooth > 1f || targetGain > 1f`）」保证 ON→OFF 的 20 ms 斜坡中 `smooth > 1` 的段落仍受 ceiling 保护；
     ON 固定衰减（目标增益 ≤ 1）时按 `limiterOn = true` 仍保留 ceiling 语义。
5. **延迟线（恒在，所有路径都走）**：输入帧 `y_k` 入环（容量 N：先读出 `y_j = y_{k−N}` 再写；或容量 N+1 更直白）。
   热身：前 N 帧只进不出（固定 N 帧 ≈ 5 ms 延迟）。`a[k]` 写入 `aCirc`（最近 N+1 个需求）。
6. **前视线性斜坡目标 `g[j]`（v1.16，P0-4）**：对窗口内每个未来帧 `k ∈ [j, j+N]` 定义从 `k−N` 帧处的 1 线性降到 `k` 帧处的 `a[k]` 的直线，取它们的最小值：
   ```
   g[j] = min( a[j], min_{k = j+1 .. j+N} ( a[k] + (k - j) / N * (1 - a[k]) ) )
   ```
   - `k = j` 项 `a[j]` 是**零过冲保底**（当前帧若已超 ceiling，立即压到位 —— `flush()` / seek 后首批靠这一项，越界帧 = 0）；
   - `k > j` 项把未来峰值 `a[k]` 的衰减从 `k−N` 帧处（值为 1，不跳变）提前线性安排到 `k` 帧到位（每帧变化 `(1 − a[k]) / N ≤ 1/N`，48 kHz 下 ≤ 0.06 dB/帧 ⇒ 无阶跃、无咔哒）；
   - 实现：`aCirc` 已有最近 N+1 个 `a`；朴素 `O(N)` 循环（N ≈ 240，44.1 kHz 约 10.6M 次乘加/秒）先保证正确，真机 CPU 偏高再换下包络队列优化（不做前置要求）。
7. **包络（唯一写点）**：
   ```
   if (g[j] < env) env = g[j]                              // 攻击：沿前视斜坡下降（每帧 ≤ 1/N，不是一帧跳到底）
   else            env = env + (g[j] - env) * releaseCoef  // 释放：一阶指数（峰值出窗后才开始回 1）
   releaseCoef = 1 - exp(-1 / (RELEASE_MS * sr / 1000))
   ```
   ⛔ **禁止两种旧写法**（v1.16 订正）：
   - `env = max(wmin, env - 1f / N)`（**每帧固定限速 1/N**）：`flush()` 把包络重置回 `env = 1` 而此刻信号通常已经很响，包络需要 `(1 − a_min)·N` 帧才能降到位 ⇒ 输出直接超 ceiling。实测（48 kHz / 1 kHz 正弦 / 峰值 0.5 FS / 增益 ×4 / `CEIL_DB = −1`）：**70 帧（≈1.5 ms）超出 ceiling，最大超出 1.0004（输出 1.8917 vs ceiling 0.8913 ＝ 2.12 倍）⇒ 16-bit `coerceIn(-32768, 32767)` 硬削波 ⇒ 每次切歌 / seek 开头爆音**（P0-1，复现脚本 `logs_temp/review_volbalance/limiter_sim*.py` 不入库）。
   - `env = min(env, wmin)`（**瞬时攻击**，v1.15 的折中）：零越界，但峰值在 `p` 帧进入窗口的那一帧 `j = p − N` 把增益从 1 一帧跳到 `a[p]`，并乘在**峰前**样本上 —— 峰前样本不一定小（如峰前 0.15 FS ×4 = 0.6、峰值 0.5 FS ×4 = 2.0 ⇒ `a[p] = 0.4456`，单帧输出 0.6 → 0.267，波形阶跃 0.33 FS ≈ −9.6 dBFS click）；也**不是**标准 look-ahead limiter 的行为（标准做法是在前视窗口内线性斜坡到峰值处到位）—— P0-4。
   本节的线性斜坡 `g[j]` 同时满足「零过冲（含 flush 后首帧）」与「无阶跃（每帧 ≤ 1/N）」。用户侧「开关 / 拉杆 / 换曲」的 20 ms 增益斜坡是**另一条**通路，不受影响。
8. **输出**：`out[ch] = y_j[ch] * env`；16-bit 写出时 `round(out * 32768).toInt().coerceIn(-32768, 32767)`；float 直接写。在 `synchronized(depthLock)` 内 `minEnv = min(minEnv, env)`（**仅限幅介入时**；`fastPath` 与非介入斜坡路径不触碰 `minEnv`；`takeLimitDepthDb()` 在同一把锁内取 `-20·log10(minEnv)` 后清零；禁止裸 `@Volatile` 读后写，会丢深度）。
9. **`queueEndOfStream()` 排空延迟线（v1.17 订正）**：缓存 `ended = true`；后续 `getOutput()` 持续把环内剩余 N 帧按
   `a = 1`（尾窗无未来峰值）以当前 `env`（按释放系数回升）吐出，直至环空才 `isEnded() == true`。
   ⛔ **不得丢弃这 N 帧** —— 丢掉等于每曲少 ~5 ms、跨淡 / gapless 接缝处被截尾（输出总帧数 = 输入总帧数）。
   `flush()`（seek / 切歌）才直接清环（丢弃旧曲尾巴是 seek 语义）。实现上 `getOutput()` 每次可吐完剩余再返空 buffer。

**硬约束**（必须在单测逐样本断言）：① 限幅器介入时输出永不超过 `CEILING_LIN`（证明见下）；② `fastPath` 时**逐样本 bit-exact**
`out[i + N] == in[i]`（OFF 即原声，P0-3），且 `takeLimitDepthDb() == 0`；③ `limiterActive == true` 且全窗口 `a ≡ 1`（未超限）时
`g ≡ 1`、`env ≡ 1`（逐样本透明）；④ `flush()` 后 `env = 1`、`smooth = targetGain`、环空；`reset()` 同理但保留 `targetGain` 与 `limiterOn`；
⑤ 介入时相邻输出帧的包络降幅 ≤ `(1 − a_min)/N + 1e-6`（无瞬时阶跃）；⑥ **输出总帧数 = 输入总帧数**（`queueEndOfStream()` 排空尾 N 帧，
不丢音频）；⑦ `limiterOn == false && targetGain == 1f && smooth < 1f` 时仍乘 `smooth`（增益回 1 不跳变）。

**为什么 `env[j] ≤ a[j]` 恒成立**（v1.16 重写）：公式含 `k = j` 项 ⇒ `g[j] ≤ a[j]`。包络写点：若 `g[j] < env[j−1]` 则 `env[j] = g[j]`；否则 `env[j] = env[j−1] + (g[j] − env[j−1])·releaseCoef` 为两者凸组合（`releaseCoef ∈ (0,1)`）且此时 `env[j−1] ≤ g[j]` ⇒ `env[j] ≤ g[j]`。两种情形均有 `env[j] ≤ g[j] ≤ a[j]` ⇒ `out[j] = y_j·env[j] ≤ y_j·a[j] ≤ CEILING_LIN`（`a[j] = 1` 时 `y_j ≤ CEILING` 或 `env ≤ 1` 同样成立）。**对所有 j 成立，包括 `j < N` 的流首批与 `flush()` 后首批**（`k = j` 项不依赖任何历史状态）。
⛔ 旧证明失效原因备忘：固定限速 1/N 版的展开式末项以 `env[−1] = 1` 为界，`j < N` 时只能给出 `env[j] ≥ 1 − 1/N`（当 `a[j] < 1 − 1/N` 即越界）；瞬时攻击虽能消掉该项，却在 `j = p − N` 引入增益阶跃（P0-4）。线性斜坡两全。

#### 12.5.2 单测锚点（`BalanceGainProcessorTest`）

- 16-bit 正弦（幅度 10000，≈0.305 FS），`setTargetGain(2f)`：稳定后幅度 = 20000 ± 2（未触限幅）。
- 幅度 0.5（16384）正弦 × 线性 4（+12 dB）⇒ `max |out| ≤ 0.8912509 + 1e-4`（**任何帧都不超过 ceiling**），且不出现 `±32767` 的硬削波平台。
- 🔴 **`flush()` 后重入（v1.15 新增，P0-1 回归门）**：先喂 1 s 正弦让包络进入稳态 ⇒ 调 `flush()`
  （`env` 回 1、环空）⇒ 紧接着喂一段**满幅**输入（0 dBFS，×4 增益）⇒ 断言
  **任何帧 `|out| ≤ 0.8912509 + 1e-4`**，且 16-bit 写出后**不得出现 `±32767` 平台**。
  ⛔ 负向自证：把包络攻击临时改回「每帧固定 ≤ 1/N 限速」时，本断言**必须失败**（实测旧算法越界 70 帧 / 最大超出 1.0004 ⇒ 硬削波）。
- 🔴 **攻击平滑性（v1.16 新增，P0-4 回归门）**：48 kHz，先喂 1 s 幅度 0.15 FS 正弦（×4 = 0.6 < ceiling，未触限幅），
  接 **1 帧 0.5 FS 峰值**（×4 = 2.0 ⇒ `a_min = 0.8912509/2.0 = 0.4456`），再回 0.15 FS 持续段 ⇒ 断言：
  ① 任何帧 `|out| ≤ ceiling + 1e-4`；② 峰值前 5 ms 内逐帧增益变化 `env[j−1] − env[j] ≤ (1 − a_min)/N + 1e-3`（≈ 0.0023 + 1e-3），
  不得出现「一帧从 1 跳到 0.4456」的阶跃；③ 峰后包络按 `releaseCoef` 单调回升且不越过 1。
  ⛔ **负向自证**：把包络攻击改回瞬时 `env = min(env, wmin)` ⇒ 本断言**必须失败**（证明断言会咬人）。
- 🔴 **OFF = bit-exact（v1.16 新增，P0-3 回归门）**：`setLimiterEnabled(false)` + `setTargetGain(1f)`，喂 **0 dBFS 满幅** 16-bit 正弦（含 +32767 / −32768 边界）与 1.0 满幅 float ⇒
  `out[i + N] == in[i]` **逐样本相等**（数值相等，非引用；`N = round(sampleRate * LOOKAHEAD_MS / 1000)`，固定延迟线仍走），`takeLimitDepthDb() == 0`；同输入下 `setLimiterEnabled(true)` 时才会被压到 ceiling（对照，证明 OFF 旁路真的生效）。
  ⛔ 负向自证：把快路径改成「绕过延迟线零延迟直通」时，`out[i+N] == in[i]` 断言必须失败（且要另断 `out.size == in.size`）。
- 🔴 **ON→OFF 衰减斜坡关干净（v1.17 新增）**：`setLimiterEnabled(true)` + `setTargetGain(0.5f)` 稳定后改 `setLimiterEnabled(false)` + `setTargetGain(1f)` ⇒
  20 ms 斜坡内逐帧 `smooth` 从 0.5 单调回到 1.0、**输出仍乘 `smooth`**（不跳变、不提前变 bit-exact）；斜坡结束后 `out[i + N] == in[i]`。
  另测 `setLimiterEnabled(false) && targetGain == 1f && smooth < 1f` 时 `limiterActive == false` 但增益仍生效（断言逐帧幅值 = in×smooth）。
- 🔴 **`queueEndOfStream()` 不丢尾（v1.17 新增）**：喂 K 帧后 `queueEndOfStream()`，把所有 `getOutput()` 拼起来直到 `isEnded()` ⇒
  输出总帧数 **== K**（含末尾 N 帧排空，不是 K−N）；尾 N 帧仍受 `env` 释放包络（`a = 1`）约束、不超 ceiling。
  ⛔ 负向自证：把 `queueEndOfStream()` 改回「直接丢环内 N 帧」时本断言必须失败。
- 中性透明（ON）：`setLimiterEnabled(true)`、`targetGain=1f` 且输入 ≤ ceiling ⇒ `out[i + N] == in[i]`（**数值相等**；写 `===` 对装箱 Float 是引用比较，断言必炸）。
- 斜坡：48 kHz `target 1.0 → 0.25` 后 20 ms（960 帧）内 `smooth` 到 0.25±1e-3，单调不回头；切换途中最大值不超原增益。
- `flush()`：环清空、`env=1`、`smooth=target`、`takeLimitDepthDb()` 归 0；`reset()` 后 `targetGain` 与 `limiterOn` 仍保留。
- 不支持编码（如 `ENCODING_PCM_8BIT`）⇒ `configure` 返 `NOT_SET`、`isActive() == false`、`getOutput` 空（旁路）。
- Float PCM（`ENCODING_PCM_FLOAT`）同逻辑断言（×2 增益幅度）。
- `takeLimitDepthDb()`：输入满幅（0 dBFS 峰值）×4 增益（+12 dB）⇒ 稳态包络 `env = 0.89125/4 = 0.2228`，返回值 `-20·log10(env) ≈ 13.0 dB ±0.5`（与 `estLimitDb(0f, 12f) = 0 + 12 − (−1) = 13` 同口径）；清过一次后再取为 0；音频线程持续写 `minEnv` 时主线程循环取走不抛异常（`depthLock` 同步）。
- **斜坡攻击自证**：断言 `env[j] ≤ g[j] ≤ a[j]` 恒成立（逐帧比对内部状态），介入时相邻帧 `env` 降幅 ≤ `(1 − a_min)/N + 1e-6`，且「限幅介入」只发生在 `limiterActive && g_target < 1` 的帧。

### 12.6 协调者改法：`ReplayGainController`（方法级）

#### 12.6.1 构造与字段

```kotlin
class ReplayGainController private constructor(
    private val appContext: Context?,
    private val prefs: RoadmapPreferences?,
    private val appPrefs: AppPreferences?,
    private val headerSource: AudioHeaderSource?,
) {
    constructor(
        context: Context,
        prefs: RoadmapPreferences = RoadmapPreferences.getInstance(context),
        appPrefs: AppPreferences? = AppPreferences.getInstance(context),
        headerSource: AudioHeaderSource = Media3AudioHeaderSource(context),
    ) : this(context.applicationContext, prefs, appPrefs, headerSource)

    /** Legacy fallback（CrossfadeController.kt:76）：无 DataStore、无 IO、增益恒 1.0。 */
    internal constructor() : this(null, null, null, null)

    // 新字段
    @Volatile private var balanceEnabled = false
    @Volatile private var targetLufs = VolumeBalance.TARGET_DEFAULT_LUFS
    @Volatile private var maxBoostDb = VolumeBalance.MAX_BOOST_LIMIT
    private val loudness = mutableMapOf<String, LoudnessEntry>()              // key → L2 条目
    private val processors = java.util.WeakHashMap<ExoPlayer, GainTarget>()   // player → 处理器句柄
    private val localSources = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 64
    }                                                                          // LRU 64：key → 本地可读源
    private val sampling = mutableSetOf<String>()                             // 排队/在测的去重
    private val transientFailures = mutableMapOf<String, Int>()              // 临时失败计数
    private val decisionLogged = mutableSetOf<String>()                      // 每曲决策日志去重
    private val samplingDispatcher = Dispatchers.IO.limitedParallelism(1)    // 并发 1（Q4）
}
```
> **🔴 锁边界（v1.15 补，§12.6.3 要点 4 的遗漏项）**：`localSources` 是 **access-order `LinkedHashMap`** ——
> `get()` 会**改内部链结构** ⇒ 它与 `sampling` / `transientFailures` / `decisionLogged` **同样必须在 `lock` 内读写**。
> 骨架里 `maybeScheduleSampling` 在锁内读 `localSources[key]` ✅，但 `prepareFor` 的 `rememberLocalSource(key, song)`
> 若在锁外写 ⇒ 与锁内读并发 ⇒ 链表结构损坏（可致死循环 / 丢条目）⇒ **`prepareFor` 的首次行必须在锁内**。
> ⚠️ `decisionLogged` / `transientFailures` 是**无界**集合（长跑缓增）⇒ 照既有 `positiveHeadroomNoted`
> 的做法加上限（如 `if (decisionLogged.size > 512) decisionLogged.clear()`），并在 `release()` 里清空。
>
> **🔴 线程铁律（v1.10 复审补，先读这条）**：`ExoPlayer.setVolume` 内部有 `verifyApplicationThread()`，
> **在非应用线程（IO / 自建线程）调用会抛 `IllegalStateException`**。本类 `scope` 是
> `Dispatchers.Main.immediate`（`ReplayGainController.kt:42`）。因此：
> - ⛔ 禁止 `scope.launch(Dispatchers.IO) { … refreshAssignmentsLocked() … }`，也禁止
>   `scope.launch(samplingDispatcher) { … writeLocked(…) … }` —— 编译能过、Robolectric 单测也能过，
>   **真机一拉杆 / 一清缓存 / 一测完就崩**；
> - ✅ 统一写法：`scope.launch { … }`（留在主线程）里做 `writeLocked` / `refreshAssignmentsLocked`，
>   只把耗时段用 `withContext(samplingDispatcher)` / `withContext(Dispatchers.IO)` 包起来；
>   DataStore 读写、`AppLog` 线程无关；
> - ✅ `Dispatchers.IO.limitedParallelism(1)` 全仓已有同款先例：`backend/local/CoverResolveScope.kt:22`
>   （coroutines 1.7.3，`app/build.gradle.kts:507`；项目未加 `@OptIn` 亦编译通过），照该写法即可。

（**`enabled` / `replayGainEnabledFlow()` 收集整段删除**；新增 `AppPreferences` 注入 —— `PlayerManager.kt:78` 的 `ReplayGainController(applicationContext)` 不变（默认参数取单例）。`ReplayGainStateTest` 构造它时要显式传 `appPrefs = null` 并改反射字段名 → 见 §12.8。）

#### 12.6.2 新增/改动方法一览

| 方法 | 行为 |
|---|---|
| `init` 收集器 | ① 保留 `replayGainMapFlow()`（标签 map）；② 新增 `volumeBalanceLoudnessFlow()`（L2 map；**v1.9 必须是整体替换** `synchronized(lock) { loudness.clear(); loudness.putAll(map) }`，⛔ 不是逐条 put —— 否则缓存管理页清除后旧值仍留在内存、当曲继续按旧增益处理直到进程重启；**v1.17**：只在「条目数由 >0 变 0 或整体内容变化」时清 `transientFailures` / `decisionLogged`（`decisionLogged` 属于 probe，可清），**⛔ 不要每次 Flow 发射都清 `transientFailures`** —— 每次开播测量后 `putLoudness` 都会让 Flow 重新发射，清空计数会让「连续 3 次临时失败才落 FAILED」永远到不了 3；替换后再对命中曲 `writeLocked`（空 map ⇒ `balanceLinearLocked` 回 1.0 原声））；③ 新增 `appPrefs.volumeBalanceEnabled / volumeBalanceTargetLufs / volumeBalanceMaxBoostDb` 三条 collect：更新字段 + `refreshAssignmentsLocked()`（**collect 体留在主线程**，见 §12.6.1 线程铁律；`flowOn(IO)` 只作用于解析）；开关翻到 ON 时对已分配 key 逐个 `maybeScheduleSampling(key)`（锁外调，内部自己保证主线程写音量） |
| `registerProcessor(player, target)` / `unregisterProcessor(player)` | 写/删 `processors[player]`；主播放器由 PlaybackService 调、跨淡副播放器由 CrossfadeController 回调调（§12.7） |
| `prepareFor(song, source)` | 首行加 `rememberLocalSource(key, song)`（`song.path` 非空 → 用之；否则 `streamUrl` 为 `file://`/`content://` 才记）——⚠️ **必须在 `lock` 内**（access-order map 的**写**同样要锁，§12.6.1 锁边界）；读标签完成后：`gains[key]=result`（现状）+ **`if (result.source == NONE && isAssigned(key)) maybeScheduleSampling(key)`**（放到锁外） |
| `commit(songKey, player, appVolume)` | 现状 + 锁外 `maybeScheduleSampling(songKey)`（`reading` 命中时它会自己返回，等 prepareFor 读完再回调）+ **v1.17：`processors[player]?.takeLimitDepthDb()` 取走上一曲限幅深度，> 0.1 dB 打 `AppLog.w`**（`key` 用上一曲 assignment 的 songKey；§4.3 报告口径） |
| `writeVolume(...)` / `writeLocked(...)` | `writeLocked` 新体见下：`player.volume = (appVolume * fade).coerceIn(0f,1f)`（**仍只此一处 `.volume =`，`ReplayGainGateTest` 的「恰好 1 处」不动**）+ `processors[player]?.setTargetGain(balanceLinearLocked(songKey))` + **`processors[player]?.setLimiterEnabled(balanceEnabled)`**（v1.16：OFF 时限幅器旁路，保证 bit-exact）；**同处把 `fadeFactor` 记进 `Assignment`**（精确写法见下「`fadeFactor` 记录」） |
| `setEnabled(value)` / `enabled` 属性 | **删除**（旧开关退场；`PlayerManager.replayGainEnabled` setter 同步删；`RoadmapPreferences.setReplayGainEnabled` 也随之成死代码 ⇒ **同轮删除**，`replayGainEnabledFlow` 保留仅供迁移读取） |
| `gainFor` / `hasPrepared` | 全仓无调用方（grep 0）⇒ 可删（或 `gainFor` 改为返回 `balanceLinearLocked`） |
| `detach()` | 清 `assignments` + **`processors.clear()`**（`WeakHashMap` 顺带清） |
| `release()` | 现状 `scope.cancel()` + `detach()` + 清 `gains` / `reading`（`ReplayGainController.kt:150-154`）⇒ **v1.15 补**：同处清 `loudness` / `sampling` / `transientFailures` / `decisionLogged` / `localSources`（否则服务销毁后这些集合残留，进程内长跑缓增） |

```kotlin
private fun writeLocked(player: ExoPlayer, appVolume: Float, songKey: String, fadeFactor: Float) {
    val raw = appVolume * fadeFactor
    player.volume = raw.coerceIn(0f, 1f)                    // 唯一写点（门禁断言行）
    processors[player]?.setTargetGain(balanceLinearLocked(songKey))
    processors[player]?.setLimiterEnabled(balanceEnabled)       // v1.16：OFF ⇒ 限幅器旁路（bit-exact 透传）
    logTagDecisionLocked(songKey)                               // v1.17：L1 标签每曲决策日志（§4.8）
}

private fun balanceLinearLocked(songKey: String): Float {
    if (!balanceEnabled || songKey.isEmpty()) return 1f
    val lufs = tagLufsLocked(songKey) ?: measuredLufsLocked(songKey) ?: return 1f
    return VolumeBalance.linearFor(lufs, targetLufs, maxBoostDb)
}

private fun tagLufsLocked(key: String): Float? {
    val info = gains[key] ?: return null
    if (info.source == ReplayGainSource.NONE) return null
    return VolumeBalance.trackLufsFromReplayGainDb(info.dB)
}

private fun measuredLufsLocked(key: String): Float? {
    val e = loudness[key] ?: return null
    if (e.failed || e.algoVer != LoudnessAnalyzer.ALGO_VER || !e.lufs.isFinite()) return null
    return e.lufs
}

/** v1.17 补全（§12.6.2 引用的 helper；均在 lock 内调用，只打日志不做 IO）。 */
private fun logTagDecisionLocked(songKey: String) {
    if (!balanceEnabled || songKey.isEmpty()) return
    val info = gains[songKey] ?: return
    if (info.source == ReplayGainSource.NONE) return
    if (decisionLogged.size > 512) decisionLogged.clear()   // 有界（§12.6.1 注）
    if (!decisionLogged.add(songKey)) return
    val lufs = VolumeBalance.trackLufsFromReplayGainDb(info.dB) ?: return
    val gainDb = VolumeBalance.balanceGainDb(lufs, targetLufs, maxBoostDb)
    AppLog.i(TAG, "VolumeBalance: key=$songKey lufs=$lufs src=TAG → gain=${gainDb}dB (target=$targetLufs LUFS)")
}
```
（原 `positiveHeadroomNoted` 与那条「positive ReplayGain retained at 0 dB」日志**删除**：Q3 后正增益不再被压 0 dB。）

**v1.17 补全的 helper（§12.6.2 表格引用了名字但原稿未给体；照写）**：

```kotlin
private fun rememberLocalSource(key: String, song: Song) {
    if (key.isEmpty()) return
    val path = song.path?.takeIf { it.isNotBlank() }
    val url = song.streamUrl?.takeIf { it.isNotBlank() }
    val src = when {
        path != null -> path
        url != null && (url.startsWith("file://") || url.startsWith("content://")) -> url
        else -> null
    } ?: return
    synchronized(lock) { localSources[key] = src }         // access-order map ⇒ 写也必须持锁
}

private fun isAssigned(key: String): Boolean = synchronized(lock) {
    assignments.values.any { it.songKey == key }
}

/** collect 体（主线程）里：按当前 balanceEnabled / targetLufs / maxBoostDb 对全部已分配 player 重写一遍。 */
private fun refreshAssignmentsLocked() {
    assignments.forEach { (p, a) -> writeLocked(p, a.appVolume, a.songKey, a.fadeFactor) }
}
```
（`refreshAssignmentsLocked` 在 `synchronized(lock)` 内调用，同 `writeLocked` 锁约定；若 collect 体已在 `synchronized(lock)` 里就别重复加锁。）

**`fadeFactor` 记录（v1.17 精确写法，⛔ 不要用 `copy` 无脑覆盖）**：

```kotlin
fun writeVolume(player: ExoPlayer, appVolume: Float, songKey: String? = null, fadeFactor: Float = 1f) {
    synchronized(lock) {
        val assigned = assignments[player]
        if (songKey == null) {
            // 非淡变调用（applyAppVolume :505）：只更新 appVolume，**不冲掉**进行中的淡变系数
            if (assigned != null) assignments[player] = assigned.copy(appVolume = appVolume.coerceIn(0f, 1f))
        } else if (assigned != null && assigned.songKey == songKey) {
            // 淡变调用（CrossfadeController :116 / ShortFadeIn :625）：记录当前淡变系数供测量迟到重算沿用
            assignments[player] = assigned.copy(appVolume = appVolume.coerceIn(0f, 1f), fadeFactor = fadeFactor)
        }
        val key = songKey ?: assigned?.songKey.orEmpty()
        writeLocked(player, appVolume, key, fadeFactor)
    }
}
```
> v1.17 说明：测量迟到重算时靠 `Assignment.fadeFactor` 沿用**该 player 当前**的淡入系数（否则 1f 会把淡入拉满）。
> `commit` 记 `fadeFactor = 1f`；`ShortFadeIn` / `CrossfadeController` 的每一步经 `writeVolume(..., songKey=…, fadeFactor = f)` 写入并刷新该字段
> （`f` 回到 1f 时也记 1f，淡变结束后仍正确）。`songKey` 与已分配 key 不同（迟到/跨曲写入）时不改 assignment（只按 `writeLocked` 写该 player）。

#### 12.6.3 `maybeScheduleSampling(key)`（Q4 流程的唯一入口）

> **v1.10 复审重写**。原骨架三处「照抄即坏」：① `val source: String` 在 `synchronized{}` 内赋值、块外使用 ⇒
> Kotlin 报 `Variable 'source' must be initialized`（lambda 里不能给外部 `val` 定值）；② 协程起在 IO 分派器上 ⇒
> `writeLocked` 在非应用线程写 `player.volume` → `IllegalStateException`（§12.6.1 线程铁律）；③ 日志串里留了
> `${...}` 占位没填。另补一个听感缺陷：重算时**沿用该 player 当前的淡入系数**，否则测量落地的瞬间会把
> 进行中的淡入拉满（咔哒）。

```kotlin
private fun maybeScheduleSampling(key: String) {
    if (key.isEmpty()) return
    // ① 判定 + 取源：由块**返回值**（⛔ 不要在 lambda 里给外部 val 赋值）
    val src = synchronized(lock) {
        if (!balanceEnabled || prefs == null || appContext == null) return
        if (tagLufsLocked(key) != null) return                  // L1 有标签：不用测
        if (reading.contains(key)) return                       // L1 读取在途 ⇒ 等它读完再回调本函数
        val e = loudness[key]
        if (e != null && e.algoVer == LoudnessAnalyzer.ALGO_VER) return   // 命中缓存（含 FAILED 标记）
        val path = localSources[key] ?: return                  // 无本地可读源 → 不排队，永久原声
        if (!sampling.add(key)) return                          // 已在队列/在测
        path
    }
    val ctx = appContext ?: run {
        synchronized(lock) { sampling.remove(key) }            // v1.16：早退也不能泄漏 sampling 条目
        return
    }
    scope.launch {                                              // ← 留在主线程（scope = Main.immediate）
        try {
            val t0 = SystemClock.uptimeMillis()
            val r = try {
                withContext(samplingDispatcher) {               // ← 只有测量进 IO（并发 1）
                    runCatching { LoudnessAnalyzer.measure(ctx, src) }
                        .getOrElse {
                            if (it is kotlinx.coroutines.CancellationException) throw it
                            LoudnessAnalyzer.Result.Failed(transient = true)
                        }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce                                         // 由外层 finally 清 sampling
            }
            var applied = false
            var logLine = ""
            when (r) {
                is LoudnessAnalyzer.Result.Measured -> {
                    val entry = LoudnessEntry(r.lufs, r.peakDb, LoudnessAnalyzer.ALGO_VER,
                        System.currentTimeMillis())
                    synchronized(lock) {
                        loudness[key] = entry
                        transientFailures.remove(key)
                        assignments.forEach { (p, a) ->
                            if (a.songKey == key) {
                                // 用该 player 的当前淡入系数，别把淡入打断成满幅（§4.5）
                                writeLocked(p, a.appVolume, key, a.fadeFactor)
                                applied = true
                            }
                        }
                        val gainDb = VolumeBalance.balanceGainDb(r.lufs, targetLufs, maxBoostDb)
                        // v1.17：超时部分结果附 partial=true analyzedMs=…（§4.8 / §12.4.4 步 6）
                        val partialTag = if (r.partial) " partial=true analyzedMs=${r.analyzedMs}" else ""
                        logLine = "VolumeBalance: key=$key measured ${SystemClock.uptimeMillis() - t0}ms " +
                            "lufs=${r.lufs} → gain=${gainDb}dB (target=$targetLufs) applied=$applied$partialTag"
                    }
                    putLoudnessCatching(key, entry)               // 挂起后可被取消 ⇒ 靠 finally 清 sampling
                    AppLog.i(TAG, logLine)
                }
                is LoudnessAnalyzer.Result.Failed -> {
                    val n = synchronized(lock) {
                        if (r.transient) {
                            val c = (transientFailures[key] ?: 0) + 1
                            transientFailures[key] = c
                            c
                        } else TRANSIENT_FAILS_BEFORE_MARK
                    }
                    if (!r.transient || n >= TRANSIENT_FAILS_BEFORE_MARK) {
                        val mark = LoudnessEntry(algoVer = LoudnessAnalyzer.ALGO_VER,
                            addedAt = System.currentTimeMillis(), failed = true)
                        synchronized(lock) {
                            loudness[key] = mark                 // v1.16：同步写内存，回推前不再重复排队；落盘失败也有标记
                            transientFailures.remove(key)
                        }
                        putLoudnessCatching(key, mark)
                        AppLog.w(TAG, "VolumeBalance: key=$key unmeasurable" +
                            (if (r.transient) " ($n attempts)" else "") + " → 原声")
                    }
                }
            }
        } finally {
            synchronized(lock) { sampling.remove(key) }         // v1.16：唯一清理点（含取消 / putLoudnessCatching 被取消）
        }
    }
}
```

**配套要点（照做，否则编译或听感出问题）**

1. **常量位置与取值（v1.17 补定义）**：`TRANSIENT_FAILS_BEFORE_MARK` 是 `const val` ⇒ Kotlin 只允许放在 `companion object`
   （本类已有，`:169-171` 与 `TAG` 同处）或文件顶层；**写在 class 体里编译不过**。**取值 = `3`**
   （`private const val TRANSIENT_FAILS_BEFORE_MARK = 3`，即同一 key 连续 3 次临时失败后写 FAILED 标记）。
2. **`Assignment` 需要 `fadeFactor`**：现为 `data class Assignment(songKey, generation, appVolume)`（**`:52`**，v1.17 校准）⇒
   追加 `val fadeFactor: Float = 1f`；`writeVolume` 的精确写法见 §12.6.2「`fadeFactor` 记录」；`commit` 以 1f 起步。
3. **`localSources` 的取值时机**：`prepareFor` / `commit` 都在主线程 ⇒ 块内 `localSources[key] ?: return`
   命中「拿不到源」= 该曲从未被记过本地路径（网络流 / 未开播）⇒ 不排队、永久原声（Q4：网络流不抽样）。
4. **锁内不做 IO、不写音量之外的副作用**；`sampling` / `transientFailures` / `decisionLogged`
   **以及 `localSources`**（access-order map，**读写都要锁**，§12.6.1 锁边界）一律在 `lock` 内访问。
5. **`flush()` 与在途测量**：切歌/释放时 `scope` 不取消（服务级），靠 `assignments` 判「是否还在播这首」→
   `applied=false` 时只写缓存（§4.2 ④ 的迟到规则）。
6. **🔴 `putLoudnessCatching`（v1.15 补）**：⛔ **不要用 `runCatching { prefs?.putLoudness(...) }`** ——
   `runCatching` 会把 `CancellationException` 一并吞掉（服务销毁时协程被取消却仍继续往下跑）。
   改用私有 helper（重抛 `CancellationException`，其余异常只记 W）：
   ```kotlin
   private suspend fun putLoudnessCatching(key: String, entry: LoudnessEntry) {
       try { prefs?.putLoudness(key, entry) }
       catch (ce: kotlinx.coroutines.CancellationException) { throw ce }
       catch (t: Throwable) { AppLog.w(TAG, "loudness persist failed: $key") }
   }
   ```
7. **🔴 `sampling` 清理进 `finally`（v1.16）**：`Measured` / `Failed` 分支里的 `putLoudnessCatching` 是挂起调用，若在 DataStore 写入期间 scope 取消会抛 `CancellationException`；旧写法把 `synchronized(lock) { sampling.remove(key) }` 放在尾部会被跳过 ⇒ 该 key 永久留在 `sampling`、本会话内再也不会被抽样。**唯一清理点在 `try { … } finally { synchronized(lock) { sampling.remove(key) } }`**；`appContext ?: return` 早退分支同样先 remove。
8. **FAILED 标记同步写内存（v1.16）**：`Failed` 分支写盘前先 `synchronized(lock) { loudness[key] = mark; transientFailures.remove(key) }`（与 `Measured` 分支对称）——回推前同曲再次 `commit` 不会重复排队；`putLoudnessCatching` 失败时内存也有 FAILED 标记，不会每次开播白试。

**调度规则汇总（顺序即优先级）**：`balanceEnabled==false` → 不测；L1 有标签 → 不测；L1 读取在途 → 等
（`prepareFor` 完成后回调）；缓存命中（同 `algoVer`，含 FAILED）→ 不测；无本地可读源 → 不测（永久原声）；
已在 `sampling` → 不重复排队；否则排队（并发 1）。

#### 12.6.4 顺序修正（**必改**）：`PlayerManager.commitCurrentReplayGain()` 先 `prepareFor` 再 `commit`

```kotlin
private fun commitCurrentReplayGain() {
    val p = player ?: return
    val key = currentSongKey()
    // v2.40.7：先 prepareFor —— 它同步把 key 记进 reading；随后 commit 触发的 maybeScheduleSampling
    // 看到 reading 命中 ⇒ 等 L1 定论；否则带标签曲目会被白排一次 L2 抽样（§4.2 口径）。
    _playerState.value.currentSong?.let(::prepareReplayGain)
    replayGainController.commit(key.orEmpty(), p, appVolume)
}
```
（原体是 `commit` 在前、`prepareReplayGain` 在后 —— 只对调这两行；`setPlayer` 里 `commitCurrentReplayGain()`（`:977`）与 `playCurrent` 等调用方无需动。）

### 12.7 接线片段（按文件逐个贴）

#### 12.7.1 `player/PlaybackService.kt`

```kotlin
// ① 新建处理器（与 pcmFallback 同级，:413 附近）
val balanceGainProcessor = com.nasmusic.tv.player.BalanceGainProcessor()
...
    .setAudioProcessors(arrayOf(pcmFallback.processor, spectralMaskProcessor, balanceGainProcessor))  // :423
...
val player = ExoPlayer.Builder(this, renderersFactory)....build()
...
// ② 注册进协调者：**必须在 playerManager.setPlayer(player) 之前**（setPlayer 内会 commit → writeLocked → 取处理器）。
//    注意 `val app = application as NasMusicApp` 这个局部变量在 onCreate 里 :447 才出现，而 player 在 :431 就建好
//    ⇒ 若把注册放在 :431-446 之间，必须写全 (application as NasMusicApp)；放到 :447 之后才能用 app.playerManager
(application as NasMusicApp).playerManager.replayGainController.registerProcessor(player, balanceGainProcessor)

// ③ 快照：删 replayGainEnabled 字段（:144-150 五参降四参）
private data class PlaybackPreferencesSnapshot(
    val seamlessMode: SeamlessMode,
    val crossfadeEnabled: Boolean,
    val crossfadeDurationSec: Int,
    val playMode: PlayMode,
)

serviceScope.launch {
    combine(
        app.roadmapPreferences.seamlessModeFlow(),
        app.appPreferences.crossfadeEnabled,
        app.appPreferences.crossfadeDurationSec,
        app.appPreferences.appSettings,
    ) { mode, crossfade, duration, settings ->
        PlaybackPreferencesSnapshot(mode, crossfade, duration, settings.defaultPlayMode)
    }.collect { snapshot ->
        app.playerManager.seamlessMode = snapshot.seamlessMode
        app.playerManager.crossfadeEnabled = snapshot.crossfadeEnabled
        app.playerManager.crossfadeDurationSec = snapshot.crossfadeDurationSec
        app.externalPlaybackController.initializePlayMode(snapshot.playMode)
    }
}
```

#### 12.7.2 `player/CrossfadeController.kt`

```kotlin
// 构造加两个回调（放在 `crossfadePlayerFactory` 之后；有默认值 ⇒ 单测/旧调用点不用改）
private val onProcessorAttach: (ExoPlayer, GainTarget) -> Unit = { _, _ -> },
private val onProcessorDetach: (ExoPlayer) -> Unit = {},
```

**`createCrossfadePlayer()` 整函数替换体**（`:266-285`，函数 `}` 在 `:285`）——⚠️ **必须逐行保留原有的 FLAC 熔断与 DSD 解封装**：
v1.8 骨架里用 `...` 略过它们，照抄会把 **2026-11-11 的电视崩溃修正**（老电视厂商 OMX 一 configure FLAC 就整进程猝死，
见原函数注释）和 **2026-12-25 的主副播放器 DSD 对称**一起丢掉。只加粗的 4 行是新增，其余是原文：

```kotlin
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun createCrossfadePlayer(): ExoPlayer {
    val audioAttributes = AudioAttributes.Builder()
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .setUsage(C.USAGE_MEDIA)
        .build()
    // ⛔ 2026-11-11 电视崩溃修正：副播放器**同样**要熔断 FLAC（原文注释保留）
    val flacGuarded = FlacGuard.extractorsFactory(
        androidx.media3.extractor.DefaultExtractorsFactory()
    )
    // 2026-12-25：副播放器同样接入 DSD 解封装（主副必须对称，见 DsdExtractors。原文注释保留）
    val extractors = com.nasmusic.tv.player.dsd.DsdExtractors.extractorsFactory(flacGuarded)
    val mediaSourceFactory = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(context, extractors)
    // ▼ v2.40.7 音量平衡：每个副播放器**新建一个**处理器（不共享实例，否则两曲交叉时互相覆盖增益）
    val processor = BalanceGainProcessor()
    val renderersFactory = object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(
            context: android.content.Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean
        ): AudioSink = DefaultAudioSink.Builder(context)
            .setAudioProcessors(arrayOf(processor))     // ⛔ 只装平衡处理器：副播放器不需要 K 歌/频谱链
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .build()
    }
    return ExoPlayer.Builder(context, renderersFactory)
        .setMediaSourceFactory(mediaSourceFactory)
        .setAudioAttributes(audioAttributes, false)      // 焦点仍由主 player 独占
        .build()
        .also { onProcessorAttach(it, processor) }       // ▼ 注册进协调者（§12.6.3）
}
```

> `ExoPlayer.Builder(context)` → `ExoPlayer.Builder(context, renderersFactory)` 是**唯一**的构造改动；
> `audioAttributes` / `flacGuarded` / `extractors` / `mediaSourceFactory` / `setAudioAttributes(…, false)` 一律原样。

**`cleanupPlayer(restoreMainVolume: Boolean)`（`:246-261`）**：在既有 `crossfadePlayer?.let { p -> … }` 块（`:251-256`）内、
`try {` **之前**加一行 `onProcessorDetach(p)`（注销 WeakHashMap 句柄，别等 GC）：

```kotlin
        crossfadePlayer?.let { p ->
            onProcessorDetach(p)             // ▼ v2.40.7：先注销处理器句柄，再释放 player
            try {
                p.stop()
                p.release()
            } catch (_: Exception) {}
        }
```
（缩进按现网 8 空格层级，只多这一行，其余逐字不动。）

新增 import（`CrossfadeController.kt` 顶部，按字母序插进既有 media3 import 群）：`androidx.media3.exoplayer.DefaultRenderersFactory`、`androidx.media3.exoplayer.audio.AudioSink`、`androidx.media3.exoplayer.audio.DefaultAudioSink`（`AudioAttributes` / `C` / `ExoPlayer` 该文件已 import；`FlacGuard` / `DsdExtractors` 也已 import）。

#### 12.7.3 `player/PlayerManager.kt`

```kotlin
// 构造 crossfadeController 时接回调（现有 hunk `PlayerManager.kt:112-130` 内加两行）
onProcessorAttach = { p, target -> replayGainController.registerProcessor(p, target) },
onProcessorDetach = { p -> replayGainController.unregisterProcessor(p) },

// 删 :150-153 的 replayGainEnabled 属性（含 setter）
```
其余不动（`writeVolume` 分发点 `:114-117`/`:625`、`applyAppVolume` `:502-506`、`commitCurrentReplayGain` 只调换两行见 §12.6.4）。

#### 12.7.4 设置页 UI：`ui/screens/settings/SettingSliderRow.kt`（新文件）

```kotlin
package com.nasmusic.tv.ui.screens.settings

@Composable
internal fun SettingSliderRow(
    label: String,
    hint: String,
    value: Int,
    range: IntRange = VolumeBalance.TARGET_MIN_LUFS..VolumeBalance.TARGET_MAX_LUFS,
    enabled: Boolean,
    valueText: String,
    valueSubText: String = "",
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tv = isTVDevice()
    fun step(delta: Int): Boolean {
        val next = (value + delta)
        if (next !in range || !enabled) return false
        onChange(next); return true
    }
    if (tv) {
        // 整行单一焦点：D-Pad 左右 ±1 LUFS；边界返回 false（不消费 ⇒ 焦点自然外移，同 VolumeControl.kt:94-124）
        // ⚠️ 委托 SettingsTile（G7-B 受检名单是 `*Section.kt` + `ImportedPlaylistRow.kt`
        //     ——本文件名 SettingSliderRow.kt 不在名单内，但口径上仍统一走 SettingsTile）；写入 modifier 的
        //     onPreviewKeyEvent 位于 FocusableSurface 内部 combinedClickable 之前 ⇒ 先收到按键
        //     （同 VolumeControl TV 形态的写法）
        SettingsTile(
            onClick = { },                 // TV OK 无操作（左右键才是主交互）
            enabled = enabled,
            modifier = modifier.fillMaxWidth().onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown) when (e.key) {
                    Key.DirectionLeft -> step(-1)
                    Key.DirectionRight -> step(+1)
                    else -> false
                } else false
            },
        ) {
            SliderBody(label, hint, value, range, valueText, valueSubText, enabled)
        }
    } else {
        Column(modifier.fillMaxWidth()) {
            Text(label, color = NasMusicColors.TextPrimary, fontSize = FontSize.button(),
                modifier = Modifier.padding(start = FlatSpace.s1))
            SettingsHint(hint)
            Row(Modifier.fillMaxWidth().padding(horizontal = FlatSpace.s1),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlatSpace.s3)) {
                AdjustButton("-", onClick = { onChange(value - 1) }, enabled = enabled && value > range.first)
                Column(Modifier.weight(1f)) {
                    SliderTrack(value, range, enabled)
                    Text(valueText, color = NasMusicColors.Primary, fontSize = FontSize.small(),
                        modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)
                    // v1.15：派生副显示（百分比）——需求 R1「可用百分比」的 UI 落点
                    if (valueSubText.isNotEmpty()) {
                        Text(valueSubText, color = NasMusicColors.TextSecondary, fontSize = FontSize.small(),
                            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)
                    }
                }
                AdjustButton("+", onClick = { onChange(value + 1) }, enabled = enabled && value < range.last)
            }
        }
    }
}

/** TV 形态的行内容（与 SettingsTileBody 同排版）：标签 + 说明（左，权重 1）+ 轨道 + 右侧主色数值（+ 副行百分比）。 */
@Composable
private fun SliderBody(
    label: String,
    hint: String,
    value: Int,
    range: IntRange,
    valueText: String,
    valueSubText: String,
    enabled: Boolean,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = SettingsTokens.rowHPadding, vertical = SettingsTokens.rowVPadding)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, color = LocalFocusableContentColor.current, fontSize = FontSize.button())
                Text(hint, color = NasMusicColors.TextSecondary, fontSize = FontSize.small())
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(valueText, color = NasMusicColors.Primary, fontSize = FontSize.title())
                // v1.15：派生副显示（百分比）——需求 R1「可用百分比」的 UI 落点
                if (valueSubText.isNotEmpty()) {
                    Text(valueSubText, color = NasMusicColors.TextSecondary, fontSize = FontSize.small())
                }
            }
        }
        SliderTrack(value, range, enabled)
    }
}

/** 细轨道：底条（SurfaceVariant）+ 填充条（Primary），fill = (value − first) / (last − first)；禁用 alpha 0.4。数值文本由调用方显示，本组件不收 valueText。 */
@Composable
private fun SliderTrack(value: Int, range: IntRange, enabled: Boolean) {
    val frac = (value - range.first).toFloat() / (range.last - range.first)   // -23…-12 → 0…1
    Box(
        Modifier.fillMaxWidth()
            .height(4.dp)
            .clip(FlatShape.xs)
            .background(if (enabled) NasMusicColors.SurfaceVariant else NasMusicColors.SurfaceVariant.copy(alpha = 0.4f))
    ) {
        Box(
            Modifier.fillMaxWidth(frac.coerceIn(0f, 1f))
                .height(4.dp)
                .background(NasMusicColors.Primary, FlatShape.xs)
        )
    }
}
```
`SliderTrack` 不收 `valueText`（v1.12 订正：原签名 `valueText: String` 却传 `null` 编译不过；且手机形态漏显示 `"-16 LUFS"`，现已在 `Column(weight(1f))` 内的 `SliderTrack` 下方补右对齐 `Text(valueText, textAlign = TextAlign.End)`）。
**v1.15 追加**：`SettingSliderRow` / `SliderBody` 多收一个 `valueSubText: String = ""`（**派生百分比副显示**，需求 R1 的落点）—— TV 形态放在右侧主数值**下方**（`Column(horizontalAlignment = Alignment.End)` 里的小字），手机形态放在 `Text(valueText)` 下方；`valueSubText` 为空串时**不渲染**（不占行高）。G7-A 只钉 `shape/focusedScale/pressedScale/animationDurationMs` 四个参数位，轨道 `.height(4.dp)` 不触发该门禁。
- 轨道颜色/尺寸只用 `NasMusicColors.*`、`FlatSpace.*`、`FontSize.*` 令牌（**G7-A 禁数字字面量**：`shape/focusedScale/pressedScale/animationDurationMs` 只能取 `SettingsTokens.*`）。
- 新增文件不叫 `*Section.kt` ⇒ 不进 `SettingsGroupCoverageTest` 的 G7-B 受检名单（G7-B 名单 = `*Section.kt` + `ImportedPlaylistRow.kt`；`SettingsComponents.kt` 也不在其中，所以 `SettingsTile` 那处 `FocusableSurface` 才合法）；**G7-A 扫 settings 目录全部 .kt（除 3 个文件级豁免）⇒ 新文件里 `shape` / `focusedScale` / `pressedScale` / `animationDurationMs` 四个参数位不许出现数字字面量**；`SettingSliderRow` 本身不新建分区/分组卡（**缓存管理页 卡⑥ 那 +1 张见 §12.10.5 ⇒ `SettingsCoverageGateTest` 48 → 49 同轮改测本**）。
- 手机两枚 `AdjustButton` 自带 `portraitTouchTarget(48.dp)`（`SettingsComponents.kt:624`；组件本体 `:618-631`），新增代码**不再写 44/48dp 裸字面量**。
- 🔴 **`AdjustButton` 不能用尾随 lambda**（v1.14 终审订正）：签名是 `AdjustButton(text: String, onClick: () -> Unit, enabled: Boolean = true)`（`SettingsComponents.kt:618`）——**最后一个参数是 `enabled: Boolean`**，Kotlin 的尾随 lambda 只对「末参为函数类型」生效 ⇒ `AdjustButton("-", enabled = x) { … }` 直接编译不过。必须写 `onClick = { … }` 具名（仓内既有调用点 `DownloadSettingsSection.kt:102-110` 全是这个写法）。

**新文件 `SettingSliderRow.kt` 的 import 清单（照贴，Ctrl+O 补齐即编译）**：
`androidx.compose.runtime.Composable`、`androidx.compose.foundation.layout.{Arrangement, Box, Column, Row, Spacer, height, fillMaxWidth, padding}`、`androidx.compose.ui.Alignment`、`androidx.compose.ui.Modifier`、`androidx.compose.ui.draw.clip`、`androidx.compose.foundation.background`、`androidx.compose.ui.input.key.{Key, KeyEventType, onPreviewKeyEvent}`、`androidx.compose.ui.text.style.TextAlign`、`androidx.compose.ui.unit.dp`、`androidx.tv.material3.Text`、`com.nasmusic.tv.ui.components.{isTVDevice, LocalFocusableContentColor}`、`com.nasmusic.tv.data.model.VolumeBalance`（v1.17 补：`range` 默认值用 `VolumeBalance.TARGET_MIN_LUFS..TARGET_MAX_LUFS`）、`com.nasmusic.tv.ui.theme.{FlatShape, FlatSpace, FontSize, NasMusicColors}`。
（`SettingsTile` / `SettingsTokens` 同包 `ui.screens.settings`，无需 import。）

#### 12.7.5 `PlayerSettingsSection.kt`：新行 + 直采两 Flow

```kotlin
// 1) 文件内新增私有 @Composable（放在 PlayerSettingsSection 上方即可）
@Composable
private fun rememberVolumeBalanceEnabled(): Boolean {
    val app = LocalContext.current.applicationContext as? com.nasmusic.tv.NasMusicApp
    val flow = remember(app) { app?.appPreferences?.volumeBalanceEnabled ?: flowOf(false) }
    return flow.collectAsState(initial = false).value
}

@Composable
private fun rememberVolumeBalanceTarget(): Int {
    val app = LocalContext.current.applicationContext as? com.nasmusic.tv.NasMusicApp
    val flow = remember(app) {
        app?.appPreferences?.volumeBalanceTargetLufs ?: flowOf(VolumeBalance.TARGET_DEFAULT_LUFS)
    }
    return flow.collectAsState(initial = VolumeBalance.TARGET_DEFAULT_LUFS).value
}
```
（需 import `androidx.compose.runtime.collectAsState`、`kotlinx.coroutines.flow.flowOf`、
`com.nasmusic.tv.data.model.VolumeBalance`、`kotlin.math.roundToInt`、`isTVDevice`、`onPreviewKeyEvent` / `Key` / `KeyEventType`，
以及 `background` / `clip` / `Box` / `height` / `fillMaxWidth` / `dp` / `TextAlign` / `FlatShape` / `NasMusicColors` / `FontSize` / `FlatSpace`。）

**轨道怎么来（🔴 v1.10 复审补）**：`VolumeFillBar` 是 **`private`**（`ui/components/VolumeControl.kt:286`）⇒
跨文件用不了。两条路选一，**默认走 A**（改动面最小、不动播放页）：

- **A（推荐）**：在新文件里照 `VolumeControl.kt:286-301` 的写法自写 `SliderTrack`（上面已给全文：
  `height(4.dp)` + `clip(FlatShape.xs)` + `SurfaceVariant` 底 + `Primary` 填充）；
- **B**：把 `VolumeFillBar` 由 `private` 提为 `internal` 再复用 —— 但它与 `VolumeControl` 的
  「已填充段 = 音量比例」语义耦合，且会扩大 `ui/components` 的公开面，收益不如 A。

⛔ 不要为了"复用"去改 `VolumeControl.kt` 的任何交互逻辑（`SmallTouchTargetScanTest` 与播放页门禁都钉它）。
**为什么直采而不加 `PlayerSettingsState` 字段**：`SettingsBranch` 主函数体已逼近 64KB 方法数上限（`SettingsBranch.kt:43-46` 注释：两行 `collectAsState` 就触发 MethodTooLargeException），且新增字段要过 `SettingsSection` 巨型参数类的 5 处链路（§4.7-3）；直采把改动锁在 `PlayerSettingsSection` 一个文件里。

```kotlin
// 2) 卡② 内「应用内音量」Row 之后追加（旧 replayGain SettingSwitch 整段删）
val vbEnabled = rememberVolumeBalanceEnabled()
val vbTarget = rememberVolumeBalanceTarget()
SettingSwitch(
    label = stringResource(R.string.settings_volume_balance),
    description = stringResource(R.string.settings_volume_balance_desc),
    checked = vbEnabled,
    onClick = { writePref { p -> p.setVolumeBalanceEnabled(!vbEnabled) } }
)
SettingSliderRow(
    label = stringResource(R.string.settings_volume_balance_target),
    hint = stringResource(R.string.settings_volume_balance_target_hint),
    value = vbTarget,
    enabled = vbEnabled,
    valueText = stringResource(R.string.settings_volume_balance_value, vbTarget),
    // v1.15：派生百分比副显示（需求 R1「可用百分比」的 UI 落点；不额外存 key）
    valueSubText = stringResource(R.string.settings_volume_balance_value_pct,
        VolumeBalance.pctFromLufs(vbTarget).roundToInt()),
    onChange = { lu -> writePref { p -> p.setVolumeBalanceTargetLufs(lu) } }
)
SettingsChipRow(items = VolumeBalance.PRESETS, tv = 5, phonePortrait = 3,
    modifier = Modifier.padding(start = FlatSpace.s4, top = FlatSpace.s1)) { lufs ->
    SettingsChip(
        label = stringResource(R.string.volume_balance_preset_format,
            stringResource(presetNameRes(lufs)), lufs),
        selected = vbTarget == lufs,
        onClick = { writePref { p -> p.setVolumeBalanceTargetLufs(lufs) } }
    )
}
```
`presetNameRes(lufs)`：`-23→volume_balance_preset_broadcast`、`-18→…_reference`、`-16→…_standard`、`-14→…_pop`、`-12→…_loud`（`when` 映射，放同文件私有函数）。

**设置行排布示意（仅示意，不是像素规范）**：

```
─ 卡②「过渡与音量」 …
  应用内音量  −        60%        +
  独立于系统音量，只影响本应用播放
  音量平衡                                            [开关]
  统一曲间响度：声音大的变小、声音小的变大
  目标响度                                    -16 LUFS
                                               ≈ 53%
  数值越大越响：-23 最轻，-12 最响
  ━━━━━━━━━━━━━━●━━━━━━━━━
  [广播 -23] [参考 -18] [标准 -16] [流行 -14] [响 -12]
```
> ⚠️ v1.15 订正：旧示意把「音量平衡」画在「应用内音量」**上方**，与 §4.7-2 / §12.7.5 的
> 「**应用内音量行下方**」矛盾 ⇒ 示意已改为**音量平衡块在下、应用内音量在上**（以实施口径为准）。

#### 12.7.6 删旧接线（逐处，照 §4.4.1 清单执行）

`MainViewModel.kt`（`:2197-2198`、`:2286`、`:6294-6296`）、`SettingsBranch.kt`（`:277`、`:490-491`）、`SettingsScreen.kt`（`:175-176`、`:584-585`、`:1195-1196`、`:1211`、`:1225`）、`PlayerSettingsSection.kt`（`:45`、`:63`、`:108-113`）、`PlayerManager.kt`（`:150-153`）、`PlaybackService.kt`（`:144-150` 字段 + `:458-469` combine + `:468` 赋值）、`ReplayGainController.kt`（`:54-66` init 收集 + `enabled` 字段 + `setEnabled`）。**本轮 UI 侧不新增任何 `SettingsSection`/`SettingsBranch` 参数** ⇒ `SettingsScreen` 的这两处只是删旧。

#### 12.7.7 双语文案（键 + 文案 + 插入位置）

`res/values/strings.xml`（**插在 `settings_replay_gain_desc` 被删掉的原位置**，即 `:1868-1869` 那两行处）：

```xml
<!-- 音量平衡（v2.40.7）-->
<string name="settings_volume_balance">音量平衡</string>
<string name="settings_volume_balance_desc">统一曲间响度：声音大的变小、声音小的变大</string>
<string name="settings_volume_balance_target">目标响度</string>
<string name="settings_volume_balance_target_hint">数值越大越响：-23 最轻，-12 最响</string>
<string name="settings_volume_balance_value">%1$d LUFS</string>
<!-- v1.15：派生百分比副显示（需求 R1「可用百分比」的 UI 落点；%% = 字面量百分号）-->
<string name="settings_volume_balance_value_pct">≈ %1$d%%</string>
<string name="volume_balance_preset_format">%1$s %2$d</string>
<string name="volume_balance_preset_broadcast">广播</string>
<string name="volume_balance_preset_reference">参考</string>
<string name="volume_balance_preset_standard">标准</string>
<string name="volume_balance_preset_pop">流行</string>
<string name="volume_balance_preset_loud">响</string>
```
`res/values-en/strings.xml`（同位置，`:1854-1855` 处；**键集与占位符元数必须与上面完全一致**，`StringsKeyParityTest`）：

```xml
<!-- Volume balance (v2.40.7) -->
<string name="settings_volume_balance">Volume balance</string>
<string name="settings_volume_balance_desc">Even out track loudness: louder songs get quieter, quieter ones get louder</string>
<string name="settings_volume_balance_target">Target loudness</string>
<string name="settings_volume_balance_target_hint">Higher is louder: -23 is lightest, -12 is loudest</string>
<string name="settings_volume_balance_value">%1$d LUFS</string>
<!-- v1.15: derived percentage sub-label (requirement R1 "percentage" UI landing; %% = literal percent) -->
<string name="settings_volume_balance_value_pct">≈ %1$d%%</string>
<string name="volume_balance_preset_format">%1$s %2$d</string>
<string name="volume_balance_preset_broadcast">Broadcast</string>
<string name="volume_balance_preset_reference">Reference</string>
<string name="volume_balance_preset_standard">Standard</string>
<string name="volume_balance_preset_pop">Pop</string>
<string name="volume_balance_preset_loud">Loud</string>
```
（`settings_replay_gain` / `settings_replay_gain_desc` 两份同轮删除；`%1$d` 负数输出即 `-16 LUFS`。
**v1.15 新增 `settings_volume_balance_value_pct`**（两侧各 1 个 `%1$d` + 字面量 `%%` ⇒ 占位符元数/类型一致）。
**v1.16 注**：带 `%%` 的文案必须走带参格式化（`stringResource(id, arg)` / `getString(id, arg)`）才输出字面 `%`，不得 raw 拼接。）

**v1.9 追加（Q9 缓存管理页 卡⑥；中英同批）** —— `res/values/strings.xml`（放在 `settings_baidu_index_clear_desc` 之后）：

```xml
<!-- 音量平衡：响度分析缓存（v2.40.7 / Q9；缓存管理页 卡⑥）-->
<string name="settings_loudness_cache_group">响度分析缓存</string>
<string name="settings_loudness_cache_group_desc">音量平衡实测的曲目响度；上限 5000 首，超出按写入时间淘汰最旧</string>
<string name="settings_loudness_cache_info">已测 %1$d 首 · 约 %2$s（上限 5000 首）</string>
<string name="settings_loudness_cache_empty">暂无缓存 —— 无标签曲目开播时会自动测量</string>
<string name="settings_loudness_cache_clear">清除响度分析缓存</string>
<string name="settings_loudness_cache_clear_desc">清后无标签曲目下次开播重新测量（约 30 秒原声后再平衡）</string>
<string name="status_loudness_cache_cleared">响度分析缓存已清除</string>
```
`res/values-en/strings.xml`（同位置）：

```xml
<!-- Volume balance: loudness analysis cache (v2.40.7 / Q9; Cache page card 6) -->
<string name="settings_loudness_cache_group">Loudness analysis cache</string>
<string name="settings_loudness_cache_group_desc">Track loudness measured for volume balance; capped at 5000 tracks, oldest evicted first</string>
<string name="settings_loudness_cache_info">Measured %1$d tracks · about %2$s (cap 5000)</string>
<string name="settings_loudness_cache_empty">No cache yet — untagged tracks are measured when playback starts</string>
<string name="settings_loudness_cache_clear">Clear loudness analysis cache</string>
<string name="settings_loudness_cache_clear_desc">Untagged tracks are re-measured on next play (about 30 s of original sound first)</string>
<string name="status_loudness_cache_cleared">Loudness analysis cache cleared</string>
```
（占位符只有 `settings_loudness_cache_info` 一条：`%1$d` + `%2$s`，两侧元数/类型一致；其余键无占位符。）

### 12.8 既有测试的**具体适配点**

| 既有测试 | 改法（照做） |
|---|---|
| `ReplayGainStateTest.kt`（反射 `enabled` / `gains`；`:34` 两参构造；v1.17：fixture 的 mock `RoadmapPreferences` 还需补 stub `volumeBalanceLoudnessFlow()` → `MutableStateFlow(emptyMap())` 与 `replayGainMapFlow()` 保留，否则 `init` 新收集器解引用 mock 返回 null 会 NPE，且 `appPrefs = null` 时三新 Flow 不收集） | ① 构造传 `appPrefs = null`；② 反射字段 `enabled` → `balanceEnabled`（并 `setBoolean(true)`）；③ 再加反射设 `targetLufs = -18`；④ 断言 `main.volume == 0.5011872f`（**仅 `:68` 一处**，容差 1e-4；v1.10 误写「0.5011 两处」）改为登记假 `GainTarget` 并断言其 `setTargetGain` 实参（`registerProcessor(main, fake)` 后用统一捕获 Array；v1.16：`GainTarget.setLimiterEnabled(Boolean)` 与 `takeLimitDepthDb()` 均有默认实现，假处理器只实现 `setTargetGain` 也能编译，可选加断言「balance ON ⇒ `setLimiterEnabled(true)` 被调」「OUT 下 `setLimiterEnabled(false)`」），**`player.volume` 在 balance ON 下恒为 `appVolume×fade`（=1f）**；**`:69`** 的 `verify(secondary).volume = 1f`（v1.15 订正：原文写 `:71`，实为 `:69`）在新口径下天然成立（volume 不再承载增益）⇒ **不用改**；⑤ `quiet = ReplayGainInfo(-6f, TAG_ID3)` 在目标 −18 下仍得 0.5012（`-18−(-18−(-6)) = -6 dB`，Q1 等价）；⑥ `seek replacement` 用例里 `writeVolume(player, 0.5f, fadeFactor=0.5f)` 断言 `0.25f` **不变**（`fade` 仍作用于 volume） |
| `ReplayGainMathTest.kt` | **不改**（`replayGainLinear` 只减不增、`volume()` 语义保留，生产路径改走 `VolumeBalance`） |
| `ReplayGainGateTest.kt` | **不改**（`player.volume` 写点仍只在 `ReplayGainController` 且 `ReplayGainController.kt` 中 `.volume =` 恰好 1 处 —— `writeLocked` 新体只换算式）；但同轮新增的 `VolumeBalanceGateTest` 用同法扫「处理器装配 + `setTargetGain` 写点」 |
| `SettingsGroupCoverageTest` / `SettingsCoverageGateTest` 等 | 不加**分区**（仍 12）；**但 v1.9 加 1 张 `SettingsGroupCard`（缓存管理页 卡⑥）⇒ `SettingsCoverageGateTest` 的「48 张分组卡」硬计数必须同轮改 49**（测试方法名 `…48 张分组卡` → `…49 张分组卡` + 断言 + 断言消息）；**「缓存 4 统计卡」断言不动**（不加 `CacheStatCard`）；`PlayerSettingsSection` 删旧开关行不改变 `SettingsGroupCard` 调用数 |
| `StringsKeyParityTest` | 新键两侧同批；`settings_volume_balance_value`（`%1$d`×1）与 `volume_balance_preset_format`（`%1$s`,`%2$d`）两侧元数与类型必须一致；v1.9 的 `settings_loudness_cache_info` 两侧都是 `%1$d` + `%2$s`；**v1.15 的 `settings_volume_balance_value_pct` 两侧都是 `%1$d` + 字面量 `%%`**（`%%` 不是占位符，别当元数） |
| `CacheInventoryGateTest`（G9，扫 `cacheDir/filesDir/dataDir` 后字面量目录 + `clearVia` 同名 `fun`） | **不改**：响度 map 是 roadmap DataStore（`filesDir/datastore/roadmap_preferences.preferences_pb`）里的 JSON 字符串键，**不是**目录/文件 ⇒ 不登记 `CacheInventory`、不在 卡② 加行（已在 `datastore`「设置存储」项统计，再登记会双计）—— 见 §12.10.5 |

**新增 `VolumeBalanceGateTest` 的硬断言（照 `ReplayGainGateTest` 的源码扫描范式）**：
- `PlaybackService.kt` 的 `setAudioProcessors(` 那一行含 `balanceGainProcessor` 且排在 `spectralMaskProcessor` 之后；
- `CrossfadeController.kt` 含 `buildAudioSink` / `DefaultAudioSink.Builder` 与 `BalanceGainProcessor()`（每实例 new），并调 `onProcessorAttach(`；
- `main` 全仓除 `BalanceGainProcessor.kt` 外**无人**直接写 `targetGain =`（只 `setTargetGain(`）；
- `app/src/main/java` 里除 `VolumeBalance.kt` 外无 `balanceGainDb(` 的第二套实现（防两套公式漂移）；负向自证 3 条。

### 12.9 施工核验 checkpoint（每个阶段做完自检）

1. **阶段 1 完**：`VolumeBalanceMathTest` + `VolumeBalancePrefsTest` + `VolumeBalanceMigrationTest` 绿；`./gradlew.bat :app:testDebugUnitTest --offline --tests "*VolumeBalance*"`（后台跑）；`grep -rn "replayGainEnabled" app/src/main/java` 只剩 `RoadmapPreferences` 旧键 + `migrateVolumeBalanceIfNeeded` 一处读取。**v1.17**：`ReplayGainStateTest` 若未同步改 fixture，其 mock `RoadmapPreferences` 缺 `volumeBalanceLoudnessFlow()` stub 会 NPE ⇒ 阶段 2 改控制器前先把该 stub 加上（§12.8）。
2. **阶段 2 完**：`BalanceGainProcessorTest` + 改后的 `ReplayGainStateTest` 绿；`ReplayGainGateTest` 仍绿（`.volume =` 仍 1 处）；
   🔴 **v1.16 追加**：限幅器包络攻击为**前视窗口内线性斜坡** `g[j]`（`env = min or release toward g[j]`，不是固定限速 1/N、也不是瞬时 `min(env, wmin)`）⇒
   「`flush()` 后重入不越界」+「峰前持续段 + 单帧峰值」平滑性锚点都绿，两条负向自证（改回固定限速版 ⇒ 越界断言失败；改回瞬时攻击 ⇒ 阶跃断言失败）也绿；
   「OFF = bit-exact」（`setLimiterEnabled(false)` + `targetGain=1f` + 0 dBFS 满幅输入 `out[i+N] == in[i]`、`takeLimitDepthDb()==0`）锚点绿（§12.5.2）。
   🔴 **v1.17 追加**：OFF 快路径走**固定 N 帧延迟线**（`out[i+N] == in[i]`，不是零延迟直通；负向自证「绕过延迟线 ⇒ 断言失败」）；
   `queueEndOfStream()` **排空尾 N 帧**（输出总帧数 == 输入总帧数，负向自证「丢尾 ⇒ 失败」）；
   ON→OFF 衰减斜坡 `limiterOn=false && targetGain=1f && smooth<1f` 仍乘 `smooth`（不提前 bit-exact）；
3. **阶段 3 完**：`LoudnessAnalyzerTest`（含 §12.4.5 三组数值锚点）绿；消融验证：把 `ALGO_VER` 改 2，旧缓存条目被重测（`VolumeBalanceStateTest` 断言）；
   🔴 **v1.15 / v1.16 追加**：失败分档按抛出位置锚点绿（源不可读 ⇒ `transient=true` **不落 FAILED**；`createDecoderByType` 的 `IOException` ⇒ `transient=false` 落 FAILED）+ 两条负向自证也绿；dequeue 限时超时（注入假时钟）锚点绿（§12.4.5）。
4. **阶段 4 完**：`testDebugUnitTest` 全量（4200+ 例）+ `lintDebug` 0 error；`scripts/audit_small_touch_target.py` 0 命中；`python scripts/check_docs_links.py` 0 dead link；**v1.9 / Q9：`SettingsCoverageGateTest` 分组卡已改 49 并绿；`CacheSettingsSection.kt` 里 `SettingsGroupCard(` 调用 **5 → 6**（`:169/:192/:217/:285/:314` + 新卡⑥）、`CacheStatCard(` 调用仍 4；`grep -rn "onClearLoudnessCache" app/src/main/java` 命中 **10 行**（构成与逐处行号见 §12.10.3 顶部注；对齐现网 `onClearBaiduIndexCache` 的实测 10 处）；`grep -rn "clearLoudnessCache" app/src/main/java` 命中 **2 行**（`MainViewModel` 定义 + `SettingsBranch` lambda）；`grep -n "VolumeFillBar" app/src/main/java/com/nasmusic/tv/ui/components/VolumeControl.kt` 仍是本文件 3 处（未提 internal，§12.7.4 走方案 A）；`CacheSettingsSection.kt` 头注释「三卡」已改「六卡」。
5. **阶段 5 完**：`app/build.gradle.kts` 版本号 246→247 / 2.40.6→2.40.7 + 注释一行；`CHANGELOG.md` `[v2.40.7]`；`docs/technical-overview.md` §10.490；`python scripts/check_doc_parity.py --check` 0 差异（本次方案回填仍**不动**版本号）。

### 12.10 缓存管理页接入（v1.9 / Q9 —— 「统一管理」定稿）

**结论（Q9，所有者指示 2026-12-25）**：响度分析缓存的**统计**与**清除**都放「设置 → 缓存管理」页（`SettingsSection.CACHE` → `CacheSettingsSection.kt`），新增 **卡⑥「响度分析缓存」**（排在 卡⑤ 百度网盘索引之后，与 卡④ NAS 曲库缓存 / 卡⑤ 同构：只读概况 + 清除按钮）。
音量平衡自己的设置区（`PlayerSettingsSection`）**不放**统计/状态行/清除按钮；播放页也不放（Q7）。
**顶部 4 张 `CacheStatCard` 不动、卡② `CacheInventory` 清单不动、G9 不登记**（理由见 12.10.5）。

#### 12.10.1 改动清单

| 文件 | 动作 | 具体 |
|---|---|---|
| `data/model/LoudnessEntry.kt` | 新 | `LoudnessEntry` + 同文件 `LoudnessCacheStats(count, bytes)`（§12.3.1 已给；§七 已列） |
| `data/prefs/RoadmapPreferences.kt` | 改 | `volumeBalanceLoudnessStatsFlow()` + `clearVolumeBalanceLoudness()`（§12.3.6 已给） |
| `ui/viewmodel/MainViewModel.kt` | 改 | 新 `fun clearLoudnessCache()`（放 `clearLyricsCache` / `clearCoverUrlCache` 一组，`:6305-6326` 附近；12.10.4）；**不加 StateFlow**（统计由 section 直采） |
| `ui/screens/settings/CacheSettingsSection.kt` | 改 | `CacheSettingsActions` 加 `onClearLoudnessCache: () -> Unit = {}`（`onClearBaiduIndexCache` `:84` 之后）；文件内加 `@Composable private fun rememberLoudnessCacheStats()`（直采 Flow，需 import `collectAsState` / `flowOf` / `LoudnessCacheStats`）；`Column` 末尾加 卡⑥（现网 5 卡 `:169/:192/:217/:285/:314`，插在卡⑤ 闭合 `:332` 之后、`Column` 闭合 `:333` 之前）；文件头「三卡」stale 注释改「六卡」（12.10.2） |
| `ui/screens/SettingsScreen.kt` | 改 | `SettingsScreenParams` 加 `onClearLoudnessCache: () -> Unit = {}`（`:154` 之后）；`SettingsScreenDataTail` 形参加一个（`:1875` 之后）；**4 处** `SettingsScreenDataTail(` 调用各补一行（`:779/:915/:1051/:1123`，CACHE 生效点是 `:915`）；DataTail 内 CACHE 分支 `CacheSettingsActions(...)` 末尾加一行（`:2010` 之后）；⛔ `SettingsScreenNetworkTail` 不动（12.10.3） |
| `ui/components/branches/SettingsBranch.kt` | 改 | `SettingsScreenParams(...)` 的 `onClearBaiduIndexCache = …`（`:464`）之后加 `onClearLoudnessCache = { viewModel.clearLoudnessCache() },` —— **只此一行 lambda，不加 `collectAsState`**（主函数体逼近 64KB，§12.7.5 同因） |
| `res/values*/strings.xml` | 改 | 7 个键中英同批（§12.7.7「v1.9 追加」） |
| `app/src/test/java/com/nasmusic/tv/ui/theme/SettingsCoverageGateTest.kt` | 改 | 分组卡 **48 → 49**（测试名 `设置必须有 12 分区 3 组与 48 张分组卡` + 断言 + 断言消息 `设置分组卡必须 49 张`）；「缓存 4 统计卡」断言不动 |

**不改**：`data/cache/CacheInventory.kt`、`CacheInventoryGateTest`、`CacheLimitUiTest`、`SettingsValueWidthGateTest`、`CacheSettingsState`（**不加字段** —— 统计在 section 内直采）、`SettingsBranch` 主函数不加 `collectAsState`。

#### 12.10.2 `CacheSettingsSection.kt`（照贴）

```kotlin
/** 缓存分区动作（…原字段不动，末尾追加） */
data class CacheSettingsActions(
    ...
    /** v2.40.7 / Q9：清除响度分析缓存（卡⑥；只删 L2 实测 map，不动 L1 标签 map） */
    val onClearLoudnessCache: () -> Unit = {},
)
```
文件内新增（与 `CacheSettingsSection` 同文件；需 import `androidx.compose.runtime.collectAsState`、`kotlinx.coroutines.flow.flowOf`、`com.nasmusic.tv.data.model.LoudnessCacheStats` —— `remember` / `LocalContext` / `formatBytes` 本文件已有）：

```kotlin
/**
 * 卡⑥ 响度分析缓存概况（v2.40.7 / Q9）。直采 RoadmapPreferences 的 stats Flow：
 * ⛔ 不在 SettingsBranch 里 collectAsState（主函数体逼近 64KB 线，§12.7.5 同因），也不为统计加 VM StateFlow。
 */
@Composable
private fun rememberLoudnessCacheStats(): LoudnessCacheStats {
    val app = LocalContext.current.applicationContext as? com.nasmusic.tv.NasMusicApp
    val flow = remember(app) {
        app?.roadmapPreferences?.volumeBalanceLoudnessStatsFlow() ?: flowOf(LoudnessCacheStats())
    }
    return flow.collectAsState(initial = LoudnessCacheStats()).value
}
```
（注意：`app` 用 `applicationContext as? NasMusicApp` 判空；`NasMusicApp.roadmapPreferences` 是 `lateinit var`，`NasMusicApp.kt:119`。）

`CacheSettingsSection` 函数体首部加一行：

```kotlin
    val loudnessStats = rememberLoudnessCacheStats()
```
`Column` 末尾追加 卡⑥ —— 现网 `CacheSettingsSection.kt` 的卡序是 **卡① 缓存策略 `:169` / 卡② 占用与存储 `:192` / 卡③ 缓存清理 `:217` / 卡④ NAS 曲库缓存 `:285` / 卡⑤ 百度网盘索引 `:314`**（共 **5** 张 `SettingsGroupCard`，⚠️ 文件头注释写「三卡」是 stale，落地 卡⑥ 时顺手把它改成「六卡」并列名，别留下第三个谎）；插入点 = **卡⑤ 的闭合 `}`（`:332`）之后、`Column` 的闭合 `}`（`:333`）之前**：

```kotlin
        // 卡⑥ 响度分析缓存（v2.40.7 / Q9：音量平衡的统计与清除统一放本页，不放音量平衡设置区）
        SettingsGroupCard(
            title = stringResource(R.string.settings_loudness_cache_group),
            description = stringResource(R.string.settings_loudness_cache_group_desc),
        ) {
            Text(
                text = if (loudnessStats.count > 0) {
                    stringResource(R.string.settings_loudness_cache_info, loudnessStats.count, formatBytes(loudnessStats.bytes))
                } else {
                    stringResource(R.string.settings_loudness_cache_empty)
                },
                color = NasMusicColors.TextSecondary,
                fontSize = FontSize.small(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            SettingActionButton(
                label = stringResource(R.string.settings_loudness_cache_clear),
                description = stringResource(R.string.settings_loudness_cache_clear_desc),
                // 🔴 `enabled = false` 只置灰视觉，FocusableSurface **仍可聚焦**、遥控器 OK 仍会触发 onClick
                //     （`SettingActionButton` KDoc `:380-386` 明示「onClick 里必须判一次」）⇒ 必须自判，
                //     否则空缓存按 OK 会弹「已清除」toast 骗用户。
                onClick = { if (loudnessStats.count > 0) actions.onClearLoudnessCache() },
                enabled = loudnessStats.count > 0,
            )
        }
```
- `Spacer(Modifier.height(8.dp))` 与 卡④ 逐字同款（该文件已有此写法）；
- `formatBytes` 同包（`SettingsComponents.kt:776`）；`FontSize.small()` / `NasMusicColors.TextSecondary` 与 卡④/⑤ 同款；
- **卡⑥ 不复用 卡⑤ 的重复文案写法**：现网 卡⑤ 的 `SettingsGroupCard(description = settings_netdisk_index_desc, …)` 与体内 `Text(同一 key)` 把「已扫描 N 首歌曲」渲染了两遍（`:316` + `:322`，既有缺陷，本次不修也不学）⇒ 卡⑥ 的 `description` 写**规则说明**、体内 `Text` 写**数字概况**，两者不同串；
- **不要** `refreshKey++`：概况走 Flow，清缓存后 DataStore 发射即刷新；卡③ 的清理按钮才 `refreshKey++`（重算 `CacheInventory` 快照），卡⑥ 不碰文件、不需要重算。

**卡⑥ 的界面形态（仅示意）**：

```
─ 卡⑥「响度分析缓存」 ─────────────────────
  音量平衡实测的曲目响度；上限 5000 首，超出按写入时间淘汰最旧
  已测 128 首 · 约 12 KB（上限 5000 首）
  [ 清除响度分析缓存 ]
  清后无标签曲目下次开播重新测量（约 30 秒原声后再平衡）
```

#### 12.10.3 `SettingsScreen.kt` 接线（逐处，v1.10 按现测行号订正）

> 现网口径核对：`onClearBaiduIndexCache` 在 `app/src/main/java` 共 **10 处命中**（Actions 声明 `CacheSettingsSection.kt:84` +
> 使用 `:327` + `SettingsScreenParams:154` + DataTail 形参 `:1875` + **4 处**调用实参 `:779/:915/:1051/:1123` +
> `CacheSettingsActions(` 构造 `:2010` + Branch 实参 `SettingsBranch.kt:464`）。
> ⇒ 新增 `onClearLoudnessCache` 也应命中 **10 处**；v1.9 写的「只有 CACHE 那处必补」不成立——
> **4 处 `SettingsScreenDataTail(` 调用现网全都显式传了 nas/baidu**，新参数跟着 4 处一起补，别做例外。

```kotlin
// ① SettingsScreenParams（:154 `val onClearBaiduIndexCache` 之后）
/** v2.40.7 / Q9：响度分析缓存清除（缓存管理页 卡⑥）；统计由 CacheSettingsSection 直采 Flow，不走参数 */
val onClearLoudnessCache: () -> Unit = {},

// ② SettingsScreenDataTail 形参（:1875 `onClearBaiduIndexCache: () -> Unit = {},` 之后）
onClearLoudnessCache: () -> Unit = {},

// ③ 4 处 SettingsScreenDataTail( 调用的实参（:779 / :915 / :1051 / :1123 —— 紧跟各自的
//    `onClearBaiduIndexCache = params.onClearBaiduIndexCache,` 之后各补一行；调用块起点 :711/:847/:983/:1055）
onClearLoudnessCache = params.onClearLoudnessCache,

// ④ DataTail 内 CACHE 分支（`CacheSettingsSection(` 起 :1983）的 CacheSettingsActions(...)
//    末尾（:2010 `onClearBaiduIndexCache = onClearBaiduIndexCache,` 之后）
onClearLoudnessCache = onClearLoudnessCache,

// ⑤ SettingsBranch.kt：`SettingsScreenParams(...)` 里 :464 `onClearBaiduIndexCache = …` 之后
onClearLoudnessCache = { viewModel.clearLoudnessCache() },
```

- **CACHE 生效点是 ③ 的 `:915`**（`SettingsSection.CACHE` 那个分支），其余 3 处只为与既有 nas/baidu 保持同形、
  避免「有字段没接线」的下轮审阅成本；漏补任一处仍是编译通过（形参有默认值），但 `SettingsSectionWiringGateTest`
  不管这类参数 ⇒ **靠 grep 命中数自检（10 处）**；
- ⛔ **不要动 `SettingsScreenNetworkTail`**：它也有 `onClearNasCache`（`:1440`）等缓存形参（来源页共用），
  响度缓存只在缓存管理页出现，加到 NetworkTail 会凭空扩一个巨型参数类的字段；
- `CacheSettingsState` **不加字段**（统计走 section 直采，§12.10.2）；
- 分支归属复核：`SettingsSectionRouter`（`:525`）里 `SettingsScreenDataTail(` 出现在 DOWNLOAD `:711` / CACHE `:847` /
  DATA `:983` / LOGS `:1055` 四个分支，`SettingsScreenNetworkTail(` 出现在 SOURCES `:647` / ABOUT `:783` / NETWORK `:919`。

#### 12.10.4 `MainViewModel`（照贴）

```kotlin
/**
 * 清除响度分析缓存（缓存管理页 卡⑥；v2.40.7 / Q9）
 * 只删 L2 实测 map 键 `roadmap_volume_balance_loudness_map` —— L1 标签 map（`roadmap_replay_gain_map`）不动。
 * 生效链：DataStore 键移除 → `volumeBalanceLoudnessFlow()` 发射空 map → `ReplayGainController` 收集器
 *        `loudness.clear(); loudness.putAll(map)` → 命中曲 `writeLocked` ⇒ 增益回 1.0（原声）。
 */
fun clearLoudnessCache() {
    viewModelScope.launch {
        roadmapPrefs.clearVolumeBalanceLoudness()
        postLocalConnectMessage(
            getApplication<Application>().getString(R.string.status_loudness_cache_cleared))
    }
}
```

#### 12.10.5 为什么不在 `CacheInventory` 登记（G9 口径）

- `CacheInventory` 的度量是 `resolve(context, entry)` → `File` → `walkTopDown` 文件系统条目；`CacheInventoryGateTest`（G9）扫 `cacheDir/filesDir/dataDir` 后紧跟的**目录字面量**并核对 `clearVia` 有同名 `fun`。
- 响度 map 是 **roadmap DataStore 文件（`filesDir/datastore/roadmap_preferences.preferences_pb`）里的一个 JSON 字符串键**，不是独立目录/文件 —— 该 DataStore 文件已被 卡② 的 `datastore`「设置存储」项（`APP_DATA` 组，`CacheInventory.entries` 里 `dir = "datastore"`）按整目录统计 ⇒ 再登记一行会**双计**。
- 因此：**不登记 `CacheInventory`、卡② 不加行、不计入顶部「总占用」**；卡⑥ 的 `bytes` 只是该 JSON 键的 UTF-8 字节数（文案带「约」，不是独立文件占用）。
- `SettingsCoverageGateTest` 的两条硬计数：`SettingsGroupCard(` 全目录 **48 → 49**（判据 = `SettingsGroupCard(` 出现数 − `fun SettingsGroupCard(` 定义数，`ui/screens/settings/*.kt` 全量求和，实测现网 48）⇒ 新增卡⑥ 同轮改测本（含方法名与断言消息）；`CacheStatCard(` 调用数仍 **4**（该测试判据是「出现数 − 1 处定义」，`CacheSettingsSection.kt` 内 4 次调用 + 1 次定义，不动即绿）。
- `CacheSettingsSection.kt` 自身 `SettingsGroupCard(` 调用 **5 → 6**（`:169/:192/:217/:285/:314` + 新卡⑥）。

#### 12.10.6 行为细节 / 边界

1. **清后当前曲**：DataStore 发射空 map → 收集器整体替换（§12.6.2 ②）→ 命中曲 `writeLocked` → `balanceLinearLocked` 回 1.0（原声）；若该曲另有 L1 标签，仍按标签算（清的是「分析缓存」，不动标签）。
2. **清后再次开播**：之前测过的无标签曲重新抽样（30 s 原声兜底，§4.2 Q4 流程）。
3. **抽样在途**：清键与在途测量竞态 —— 在途结果落盘时可能补回 1 条（`putLoudness` 在清后执行）；可接受，不做代际守卫（用户再点一次清除即可）。
4. **按钮态**：`enabled = count > 0`（空缓存置灰，区别于 卡④/⑤ 的「运行中禁用」）；`danger` 不取（代价只是重测，不是删用户数据）；所有者若要警示色改 `danger = true`。
5. **刷新**：不调 `refreshKey++`；清后概况自动刷新（Flow）；`CacheInventory` 快照不重算（文件未动）。
6. **TV / 手机同源**：`CacheSettingsSection` 无设备分支（`SettingActionButton` 是既有可聚焦组件）⇒ TV 遥控与手机触屏同一套（tv-parity 口径）。

#### 12.10.7 测试 / 门禁 / 验收

- `SettingsCoverageGateTest`：48 → 49 改后绿；`CacheStatCard` 仍 4。
- `VolumeBalancePrefsTest`：`volumeBalanceLoudnessStatsFlow()` 空 ⇒ `(0, 0)`；塞 2 条 ⇒ `count = 2`、`bytes > 0`；`clearVolumeBalanceLoudness()` 后 ⇒ `(0, 0)`；清除**不动** `roadmap_replay_gain_map`。
- `VolumeBalanceStateTest`：缓存有值时增益生效 → 清缓存（空 map 发射）→ 当曲 `volume == appVolume`（增益 1.0）；再次开播该曲 ⇒ 重新排队抽样。
- `CacheInventoryGateTest` / `CacheLimitUiTest`：**不改、保持绿**。
- 真机：缓存管理页 卡⑥ 见 `已测 N 首 · 约 X` → 点清除 → 变「暂无缓存」且按钮置灰 → 当前播放曲回原声 → 重启后仍为空；播放页/音量平衡设置区无任何统计与清除入口。


---

## 十三、后续审阅记录与版本历史（已移至独立文件）

> 原 §十三–§十八 的各轮审阅留痕与 `版本记录`（V1.0–V1.16）已移至 `docs/archive/volume-balance-review-log.md`。
> 本文当前为方案 **v1.17**（2026-12-26 第 9 轮审阅订正）：OFF 快路径仍走固定 N 帧延迟线 + 修正 `smooth<1f` 快路径漏洞 + `queueEndOfStream()` 排空尾 N 帧 + `Result.Measured.partial/analyzedMs` + `takeLimitDepthDb()` 由协调者取走打日志 + helper/常量补全 + `LoudnessEntry.kt` 进 §七 + `SettingSliderRow` import 补 `VolumeBalance` + `ReplayGainStateTest` stub/行号。
> v1.16 第 8 轮：限幅器 OFF 旁路 + 前视线性斜坡 + 失败分档按抛出位置 + `finally` 清理 + 内存 FAILED + `takeLimitDepthDb` 同步 + 有界 dequeue 超时 + `j` 索引口径。
