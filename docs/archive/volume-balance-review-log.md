# 音量平衡开发方案 — 审阅记录与版本记录

> 本文件保存 `docs/archive/volume-balance-dev-plan.md` 各轮全文审阅的订正留痕与版本记录（v1.0–v1.16）。章节编号沿用主文档历史编号（§十二 仍在主文档）；当前生效的实施口径以主文档为准。

---

## 十一、审阅记录（2026-12-25 第 1 轮全文审阅，订正留痕）

> 审阅范围：本文全文 + 基准代码 `main @ 9af4b0f` 的相关源码 / 测试 / 资源（`player/`、`data/prefs/`、`data/model/`、`ui/**`、`res/values*`、`app/build.gradle.kts`、`app/src/test/**`、`docs/`）；校验脚本 `scripts/check_doc_parity.py --check`（退出码 0）、`scripts/check_docs_links.py`（dead link 0）。结论已**就地订正**进正文（只改正文，V1.0–V1.6 版本记录保留原值）。

### 🔴 照着做会卡住 / 漏改（已订正）

1. **接线清理漏文件**：v1.6 只列 `MainViewModel` / `SettingsBranch` / `PlaybackService`，漏了 `SettingsScreen.kt` 的 5 处（`:175-176` 参数类、`:584-585` 转发、`:1195-1196` 形参、`:1211` 实参、`:1225` 实参）和 `PlayerManager.kt:150-153`（`replayGainEnabled` setter）⇒ 按旧清单删不干净会编译失败。§4.4.1 / §六阶段 1、4 / §七已逐处补全。
2. **「媒体会话快照」用词错**：`PlaybackService.kt:144-150` 是 `PlaybackPreferencesSnapshot`（偏好快照 `combine` 在 `:458-469`，5 参降 4 参），不是媒体会话快照。已订正。
3. **`pcmTap.processor` 变量不存在**：`PlaybackService.kt:413` 变量名是 `pcmFallback`（`PcmFallbackChannel()`，其 `processor` 即 `PcmTapProcessor`）。§二 / §4.3 已订正。
4. **跨淡副播放器接线缺实施细节**：只写「装同款处理器」会让人共享一个实例而破坏「各自曲目独立」；已补：`createCrossfadePlayer()`（`:266-284`）改带 `buildAudioSink` 的 `RenderersFactory`、**每实例新建**、按 `player → 处理器` 注册/注销（`cleanupPlayer` `:246-259`）、落在既有 `writeVolume(player, appVolume, songKey, fadeFactor)` 分发点（`PlayerManager.kt:114-117`、`:625`）。
5. **L1 读取异步在途时 `commit` 先到会误触发 L2 抽样**（有标签的曲也会被白抽）⇒ §4.2 补「`reading` 命中先等 L1 定论，L1 = NONE 才排 L2」。
6. **`ReplayGainController` 构造注入**：现状只拿 `RoadmapPreferences`（`:30-38`）且 `PlayerManager.kt:78` 传 context ⇒ 新设置键落 `AppPreferences` 时必须一并注入，并保留 `internal constructor()`（`:41`；`CrossfadeController.kt:76` fallback 出口）。§4.3 已补。

### 🟡 事实 / 引用校准（已订正）

- `SettingsData` **类型不存在** ⇒ 实际是 `AppPreferences.BackupData`（`:2526-2559`）+ `exportBackupData()` `:2567-2609` + `importBackupData()` `:2615-2765`；且 `appVolume` / `crossfadeEnabled` 现**不在**备份里 ⇒ 「备份字段按此模板」改为「新增显式备份字段」。
- `SettingsComponents.kt` 行号漂移：`SettingSwitch` `:229`→`:281`（229 是 `SwitchTrack`）、`AdjustButton` `:649`→`:618`（649 是 `SettingsChip`）、`SettingsChipRow<T>` `:743`→`:697`（743 是 `SettingsInfoRow`）；补 `SettingsHint :317`。
- `MvPlaybackScreen.kt` 路径 `ui/screens/` → **`ui/components/`**（独立 ExoPlayer 在 `:163-168`）。
- `SettingsGroupCoverageTest` G7-D 只钉 `settings_wifi_on/off` 两个 key，**不是通用死 key 门禁** ⇒ 措辞改为同等口径自约束；补 `values-en/strings.xml:1854-1855`。
- 全量单测 `2000+` → **`4200+`**（2026-12-25 全仓 `@Test` 计数 4205）；工时 `6–8 人日` → **`5.5–7 人日`**（与 §六阶段合计对齐）。
- 触控口径「≥48dp」→ **`portraitTouchTarget(48.dp)`**（竖屏 56dp ≈ 45.9 物理 dp，`docs/conventions-adaptive-ui.md` §6.1；禁裸 44/48dp）；`SmallTouchTargetScanTest` 判据是「`<40dp` 的 `.size()` 元素直接挂 `clickable`」，不是 ≥48dp 门禁。
- `release-process.md` **仓库里不存在**（两处引用）⇒ 改指仓库根 `AGENTS.md`。
- 旧响度归一 DataStore 键实名 `roadmap_replay_gain_enabled`（`RoadmapPreferences.kt:252`，属 roadmap DataStore），迁移需**跨两个 DataStore** 且用 `contains(key)` 判「从未写过」。§三 B / §4.4.1 已补。
- `ReplayGainTagReader` 不读 `REPLAYGAIN_*_PEAK`（只读 `*_GAIN` / `R128_*`，`:160-183`）⇒ L1 曲目无峰值，`estLimitDb` 仅 L2 可得（§4.1 / §三 C 已写明）。
- `ReplayGainGateTest` 还硬断言 `ReplayGainController.kt` 里 `.volume =` **恰好 1 处**；`ReplayGainStateTest` 用反射取私有字段 `enabled`/`gains` 并断言 `volume == 0.5011`（`:59-64,78-92`）⇒ 重构须同轮改测试本体（§4.3 / §八已补）。
- §三 C 标题「需所有者拍板」与头部「无待裁决项」自相矛盾 ⇒ 改为「v1 默认不纳入；要纳入须所有者点名」。

### ✚ 本轮新增的实现级口径（默认按此做；所有者有异议可改，不阻塞实施）

- 测量失败分流：不可读/不可测 ⇒ 永久原声；**临时失败 ⇒ 不写缓存、下次开播重试（同 key 连续 3 次失败写 NEG 标记）**。
- 抽样解码并发：单并发 1 + 音频解码器；旧电视解码器实例受限的风险与缓解、真机观察项（§4.2 / §九 / §八）。
- 响度 map 读侧 `.flowOn(Dispatchers.IO)`（或内存快照）：`ReplayGainController` scope 是 Main.immediate（`:42`），5000 条 JSON 在主线程解析会掉帧（§4.2 / §九）。

### ✅ 复核通过（本轮实测，未改）

文件:行号：`PlaybackService.kt:379-434 / 416-428 / 423 / 146,460,468`、`ReplayGainController.kt:92-117 / 120-127 / 156-167 / 173-181`、`CrossfadeController.kt:266-284`、`RoadmapPreferences.kt:40-57 / 252-253`、`AppPreferences.kt:1535-1542`、`PlayerPrefs.kt:21-22`、`PlayerViewModel.kt:78-84,114`、`PlayerManager.kt:158,502-506`、`SettingsBranch.kt:277,279,490-492`、`MainViewModel.kt:2197-2198,2286,6294-6296`、`PlayerSettingsSection.kt:38-70 / 88-92 / 108-113 / 150 / 171-208`、`VolumeControl.kt:75 / 94-124 / 286`、`NowPlayingScreen.kt:246 / 685 / 1762 / 1900-1912 / 2699`、`NowPlayingBranch.kt:216`、`SettingsComponents.kt:63 / 79`、`ReplayGainTagReader.kt:15-285 / 169`、`AudioHeaderSource.kt:22-116`、`DemucsSeparator.kt:597`、`SettingsCoverageGateTest` 12 分区 / 3 组 / 48 卡、`app/build.gradle.kts:263 / 285-286`（`versionCode 246` / `versionName 2.40.6`，`2.40.7 → 247` 算术一致）、`technical-overview.md` 最新 §10.489、`CHANGELOG.md` 顶部 `[v2.40.6]`、基准 `main @ 9af4b0f`（其后均为 docs 提交）、Media3 1.2.1、仓内无 `Slider` / `LoudnessEnhancer` / `DynamicsProcessing`、无 LUFS/RMS 分析、`ReplayGainInfo` 无峰值字段。
口径与数学：`pct=(lufs+24)/15×100`（-18⇔40%、-15⇔60%、-16≈53.3%）、`±24 dB` 对称、FIFO 语义（重播不刷新）、涨落换算 `-24+15×pct/100` 只作迁移、`ReplayGainTagReader` R128 +5 dB 对齐 -18 参考（`:169` 注释）、五行预设档位与默认 -16 全文一致、Q1–Q8 全文口径一致。

### ⏳ 留待确认 / 真机

- 本轮新增的三条实现口径（失败分流 3 次 NEG、抽样并发策略、map 读侧 IO）：默认按此做，所有者不认可再改。
- 待真机确认（文档风险表已列，不改）：`DefaultAudioSink` 实际输出编码（float/16-bit）下处理器是否生效；前视 ~5 ms 对 seek / 时间戳的影响；旧电视开播抽样耗时与播放不卡顿；跨淡副播放器处理器在 API 22 的实际表现。

---

## 十三、审阅记录（2026-12-25 第 2 轮全文复审，订正留痕）

> 基准：`main @ 9af4b0f`（HEAD `82809d7` 只是 v1.6 的文档提交；**v1.7–v1.9 全部是工作树内未提交订正** ⇒ 本轮审阅对象 = 工作树现状，行号对齐 `9af4b0f` 的源码）。
> 方式：文档逐节 → 源码现测（行号 / 类型名 / 参数名 / 门禁判据）→ 就地订正；数值锚点用 numpy 复算。

### 🔴 照抄会编译失败 / 真机崩 / 回归旧缺陷（已订正）

1. **`maybeScheduleSampling` 骨架三处硬伤**（§12.6.3，整段重写）：
   ① `val source: String` 在 `synchronized{}` 里赋值、块外用 ⇒ `Variable 'source' must be initialized`；
   ② `scope.launch(samplingDispatcher)` 把协程起在 IO ⇒ 块内 `writeLocked` 在非应用线程写 `player.volume`，
      Media3 `verifyApplicationThread()` 抛 `IllegalStateException`（编译过、Robolectric 过、**真机必崩**）
      ⇒ 新增 **§12.6.1 末「线程铁律」** + 改成 `scope.launch{}` 内 `withContext(samplingDispatcher)` 只包测量；
   ③ 日志串留了 `${...}` 占位；④ `TRANSIENT_FAILS_BEFORE_MARK` 写在 class 体里（`const val` 只许
      companion / 顶层）⇒ 归位 `ReplayGainController.kt:169-171`。
2. **`Assignment` 缺淡入系数**：测量迟到时用 `fadeFactor = 1f` 重算会把进行中的淡入拉满（咔哒）⇒
   `Assignment` 加第 4 字段 `fadeFactor`，`writeVolume` 每次记录、重算沿用它（§12.6.2 / §12.6.3 要点 2）。
3. **`createCrossfadePlayer()` 骨架用 `...` 略过原函数体**：照抄会丢掉 **2026-11-11 FLAC 熔断**
   （老电视厂商 OMX 一 configure FLAC 即整进程猝死）与 2026-12-25 主副播放器 DSD 对称 ⇒ 改为
   **整函数替换体**并逐行保留 `FlacGuard.extractorsFactory` / `DsdExtractors.extractorsFactory` /
   `mediaSourceFactory` / `setAudioAttributes(…, false)`，只加 `processor` + `renderersFactory` + `onProcessorAttach`。
4. **`VolumeFillBar` 是 `private`**（`ui/components/VolumeControl.kt:286`）：§4.7 / §12.7.4 说「复用」会直接卡住 ⇒
   给出方案 A（在新文件里照 `:286-301` 自写 `SliderTrack`，已贴全）与方案 B（提 internal，默认不走）。
5. **卡⑥ 清除按钮的 `enabled=false` 挡不住遥控器**：`SettingActionButton` KDoc（`:380-386`）明示
   「`FocusableSurface` 仍可聚焦，单靠颜色挡不住确认键 ⇒ `onClick` 里必须判一次」⇒ 骨架改
   `onClick = { if (loudnessStats.count > 0) actions.onClearLoudnessCache() }`。
6. **§12.10.3 的接线口径与现网不符**：v1.9 写「只有 CACHE 那处必补、另 3 处省略」，实测
   `onClearBaiduIndexCache` 在 **4 处 `SettingsScreenDataTail(` 调用里全部显式传**（`:779/:915/:1051/:1123`）
   ⇒ 新参数按同形 4 处全补；并明确 ⛔ 不动 `SettingsScreenNetworkTail`（它也带 `onClearNasCache` `:1440`，
   但响度缓存只在缓存页）。

### 🟡 行号 / 表述 / 口径校准（已订正）

- `cleanupPlayer` 实为 `:246-261`（`crossfadePlayer?.let` 块 `:251-256`），原写 `:246-259` / `:246-264` 全量校正。
- `CacheSettingsSection` 现网是 **5 张** `SettingsGroupCard`（`:169` 策略 / `:192` 占用 / `:217` 清理 / `:285` NAS /
  `:314` 百度），文件头注释「三卡」是 stale ⇒ 落地 卡⑥ 时一并改「六卡」；Column 闭合 `:333`、函数 `:334`。
- G7-B 受检名单实为 `*Section.kt` + `ImportedPlaylistRow.kt`（**不含** `SettingsComponents.kt`）——
  这也解释了 `SettingsTile` 里那处 `FocusableSurface` 为何合法；G7-A 则扫 settings 目录**全部** .kt
  （除 3 个文件级豁免），受检参数位是 `shape` / `focusedScale` / `pressedScale` / `animationDurationMs`。
- `SettingsCoverageGateTest` 判据补精确口径：分组卡 = 全目录 `SettingsGroupCard(` − `fun SettingsGroupCard(`（实测 48）；
  统计卡 = `CacheStatCard(` − 1 处定义（实测 4）⇒ 本轮只动 48 → 49。
- `Dispatchers.IO.limitedParallelism(1)` 补全仓先例 `backend/local/CoverResolveScope.kt:22`
  （coroutines 1.7.3，`app/build.gradle.kts:507`，项目未加 `@OptIn` 亦编译通过）。
- §12.5 `BalanceGainProcessor` 的 import 缺 `kotlin.math.pow`（`CEILING_LIN` 要用）⇒ 补。
- 卡⑤ 现网把「已扫描 N 首」渲染两遍（`description` + `Text` 同串，`:316` / `:322`）⇒ 明确 卡⑥ **不学**这个写法：
  `description` 讲规则、`Text` 报数字。

### ✚ 本轮新增的实现级口径（默认按此做）

- **抽样超时优先出部分结果**：8 s 到点若已结算 ≥1 个有效块 ⇒ 直接返回 `Measured`（部分样本，日志 `partial=true`），
  一块都没有才算 `Failed(transient = true)`。否则旧电视上「30 s 内容 / 解码不足」会三次之后永久原声，
  与 Q4「测得后自动平衡」的意图相反。§12.4.4 步 6、错误映射表、§12.4.5 单测同步。
- 协调者内 `sampling` / `transientFailures` / `decisionLogged` / `localSources` 的加锁边界与「锁内不做 IO」写死。

### ✅ 复核通过（本轮实测，未改）

- K 加权系数（48 kHz `b1 = 1.53512485958697 / -2.69169618940638 / 1.19839281085285`、`a1 = -1.69065929318241 / 0.73248077421585`，见 §12.4.2）
  用 numpy 按「模拟原型 + 双线性」复算逐位吻合；−23 dBFS 立体声 1 kHz ⇒ −22.99 LUFS、−33 ⇒ −32.99、单声道 ⇒ −26.00
  （§12.4.5 三个锚点成立）；`pctFromLufs(-16)=53.333`、`linearFromDb(±24)=15.8489/0.06310`、
  `CEILING_LIN=0.8912509`、`estLimitDb(0,12)=13`、限幅稳态 `env=0.2228 → 13.0 dB` 复算一致。
- §12.5.1 限幅「零过冲」证明复核成立（`wmin[j..j−N]` 均 ≤ a[j]，攻击每帧 −1/N ⇒ `env[j] ≤ a[j]`）。
- 接线事实复核：`PlayerSettingsSection.kt` 旧行 `:108-113`、State `:45`、Actions `:63`、`writePref :88-92`；
  `SettingsScreen.kt :175-176/:584-585/:1195-1196/:1211/:1225`；`PlayerManager.kt :78/:114-117/:150-153/:505/:585/:591/:625/:951-984/:2049`；
  `PlaybackService.kt :413/:416-428/:423/:431/:447/:458-469/:144-150`；`RoadmapPreferences.kt :40-59/:252-253/:269`；
  `NasMusicApp.kt :117/:119`；`ReplayGainInfo.kt :3-8`；`AppPreferences.kt :1535-1542/:2526/:2561/:2567-2609/:2615-2765`；
  `strings.xml :1868-1869` / `values-en :1854-1855`；`app/build.gradle.kts :285-286`（246 / 2.40.6）；
  全仓 `@Test` = 4205；`docs/technical-overview.md` 尾节 = §10.489。
- `CacheInventoryGateTest` / `CacheLimitUiTest` / `SettingsGroupCardContractTest` / `SettingsSectionWiringGateTest` /
  `SettingsValueWidthGateTest` 逐条判据核对：新增 卡⑥（非分区、非统计卡、非凭据、非文件缓存）**只**触发
  `SettingsCoverageGateTest` 48 → 49，其余不动（结论与 §12.8 / §12.10.5 一致）。

### ⏳ 留待真机 / 所有者

- `DefaultAudioSink` 在带处理器链时的实际输出编码（16-bit vs FLOAT）与前视 5 ms 对 seek / 时间戳的影响；
- 旧电视（创维 9R54_G8S，API 22）抽样 30 s 的实际耗时与「部分结果」可用率（§九 风险已列，本轮改为先出部分结果）；
- 卡⑥ 是否需要 `danger = true`（当前按「可再生数据」取常态色）。

## 十四、审阅记录（2026-12-25 第 3 轮全文审阅，订正留痕）

> 基准：`main @ 9af4b0f`（HEAD `82809d7` 只是 v1.6 文档提交；**v1.7–v1.10 为工作树内未提交订正**，本轮审阅对象 = 工作树现状）。
> 方式：全文逐节重过 + 对 v1.10 新写代码骨架做**编译级**自检 + numpy 复算 + 门禁判据实测。

### 🔴 照抄会编译失败 / 事实错误（已订正）

1. **版本记录乱序（文档自身缺陷）**：V1.10 被插到了 V1.9 之前 ⇒ 归位为 V1.0…V1.10 升序；后续追加记录一律接末尾。
2. **§十三「基准」句失实**：原文写「HEAD 已含 v1.6–v1.9 的文档提交」——实际 HEAD `82809d7` 只是 v1.6 文档提交，
   v1.7–v1.9 全在工作树未提交 ⇒ 订正（这对「谁在什么时候能看到什么版本」很重要）。
3. **`ReplayGainStateTest` 断言口径与真实测试不符**（§12.8 ④ / §八行）：真实测试只有**一处**数值断言
   `0.5011872f`（`:68`，容差 1e-4），v1.10 写的「`0.5011` 那两处」不存在；且 `:71` 的
   `verify(secondary).volume = 1f` 在新口径下**天然成立**（volume 不再承载增益）⇒ ④ 重写并标明「不用改」；
   §八 行号 `:59-64,78-92` → `:47-72,75-81`（并把「栏位」笔误改「标签」）。
4. **§12.4.4 窗口骨架的中文括注写在代码行内**（`format.getLong(...)（缺键 → 0 …）`）照抄编译不过
   ⇒ 改为 `//` 注释两行（含「KEY_DURATION 存在但为 0」的流场景）。
5. **§12.5.2 用 `===` 断言 Float**——`===` 对装箱 Float 是引用比较 ⇒ 改 `==`（数值相等）。
6. **`:1333` 行内代码反引号不闭合**（`onProcessorDetach(p)（注销…` 缺收口，Markdown 渲染被吞）⇒ 修。

### 🟡 行号 / 口径校准（已订正）

- `createCrossfadePlayer()` 实际闭括号在 **`:285`**（原写 `:266-284`）⇒ §二 / §七 / §12.7.2 三处校正
  （§十一历史记录保留原值，不追改）。
- `AdjustButton` 的 `portraitTouchTarget(48.dp)` 实际在 **`:624`**（原写 `:623`；组件本体 `:618-631`）。
- `RoadmapPreferences.setReplayGainEnabled` 在旧开关退场后成死代码 ⇒ §12.6.2 补「同轮删除」
  （`replayGainEnabledFlow` 保留仅供迁移读取，与 §12.9 checkpoint 1 的 grep 口径一致）。
- §十三 真机项设备型号 **9R65 → 9R54_G8S**（对齐仓库既有记录）。

### ✅ 复核通过（本轮实测，未改）

- **§12.2 纯函数**逐条逻辑与锚点：`balanceGainDb` 双侧夹取、`linearFromDb` 越界回 1.0、
  `lufsFromLegacyPct(40)=-18`（截断语义可接受，仅迁移用）、`estLimitDb(-0.5,3)=3.5`、
  `trackLufsFromReplayGainDb(-6)=-12` ⇒ Q1 等价链成立。
- **§12.4.2 K 加权公式**（而不只是 48 kHz 常数）用 numpy 按「模拟原型 + 双线性」逐步复算：
  48 kHz 精确复原标准系数（误差 <1e-9）；44.1 kHz 下 1 kHz 通带增益 +0.700 dB ⇒
  「任意采样率按公式重算」的口径成立，§12.4.5 的 44.1 kHz 锚点合理。
- **§12.6.3 重写骨架编译级自检**：`synchronized(lock){ … return … }` 非局部 return 合法；
  `val src = synchronized(lock){ … path }` 取块返回值合法；`getOrElse` 内重抛 `CancellationException` 合法；
  `runCatching { prefs?.putLoudness(…) }`（suspend 调用）合法；`assignments.forEach { (p, a) -> … }` 解构合法；
  Measured 分支「先写内存 → 锁外落盘 → 迟到只写缓存」与 §4.2 ④ 一致。
- **§12.7 组件/令牌/签名存在性**：`SettingsTokens.rowHPadding/rowVPadding`（`:29-30`）、`SettingsTile.enabled`
  （`:151`）、`FontSize.button/small/title()`（`Theme.kt:431-439`）、`SettingsChipRow` 签名
  （`items/tv/phonePortrait/modifier` + 尾随 lambda ⇒ `itemContent`）全部存在；
  `AdjustButton("-", enabled = …) { … }` 尾随 lambda 绑定 onClick 合法；TV 分支 `onPreviewKeyEvent` 写法合法。
- **接线事实**：`PlaybackService` 实况（`val app` `:447`、combine `:458-473`、`setPcmFallbackChannel` `:478`、
  `setPlayer` `:479`）与「注册必须在 setPlayer 之前」的推理一致；`onClearBaiduIndexCache` 10 处构成逐一对上
  （含 `SettingsScreenNetworkTail` 自带 `onClearNasCache :1440`）；export 快照变量确为 `ds`（`AppPreferences:2569`）。
- **门禁判据**：`SettingsCoverageGateTest` 实测（分组卡 = Σ(出现 − 定义) = 48、统计卡 = 出现 − 1 = 4）；
  `CacheInventory` 确有 `dir = "datastore"`（`APP_DATA` 组，`:113`）⇒ §12.10.5「双计」论据成立。
- **`limitedParallelism` 无 OptIn 先例**：`CoverResolveScope.kt:22` 全文件确无 `@OptIn/@Suppress` 亦编译通过
  ⇒ §12.6.1 的说法成立。
- v1.10 遗留项清零：旧 `maybeScheduleSampling` 骨架、`source=TAG`、`≥48dp`、`2000+`、`6–8 人日` 等
  仅存于审阅记录的引用语境（历史留痕），正文无残留。

### ⏳ 留待真机 / 所有者（沿用 §十三，无新增）

- `DefaultAudioSink` 带处理器链时的实际输出编码与前视 5 ms 对 seek / 时间戳的影响；
- 创维 9R54_G8S 抽样 30 s 实际耗时与「部分结果」可用率；
- 卡⑥ 是否需要 `danger = true`（当前按「可再生数据」取常态色）。

---

## 十五、审阅记录（2026-12-25 第 4 轮全文审阅，订正留痕）

> 基准：`main @ 9af4b0f`（HEAD `82809d7` 只是 v1.6 文档提交；v1.7–v1.11 为工作树内未提交订正）。
> 方式：v1.11 全文逐节重过（含前 3 轮订正处）+ 代码骨架**编译级**自检 + 私有覆盖层逐文件遮蔽核查 + 行号归属泛扫 + 跨章节计数/口径对账。

### 🔴 照抄会编译失败 / 真机爆音 / 文档自相矛盾（已订正）

1. **§12.5.1 斜坡公式是 Kotlin 整数除法（真机爆音）**：原文 `smooth = rampFrom + (target − rampFrom) * (1 − rampLeft / rampFrames)`，
   `rampLeft` 与 `rampFrames` 都是 `Int` ⇒ `Int / Int` 除最后一帧外恒为 `0` ⇒ `smooth` 全程停在 `rampFrom`，
   最后 1 帧突然跳到 `target`，20 ms 斜坡形同虚设且必出咔哒。改为 `1f - rampLeft.toFloat() / rampFrames.toFloat()` 并加 ⛔ 注（§12.5.1 步 1）。
2. **§12.7.4 `SliderTrack` 参数编译不过 + 手机端漏显示数值**：签名 `valueText: String`（非空），
   `SliderBody` 却传 `valueText = null` ⇒ `Null can not be a value of a non-null type String`；且 `SliderTrack` 体内根本没用 `valueText`，
   手机形态（`AdjustButton − / SliderTrack / AdjustButton +`）也没有显示 `"-16 LUFS"`，与 §一 R3 / §4.7「右侧显示数值」冲突。
   ⇒ 删 `SliderTrack` 的 `valueText` 参数，手机形态在 `Column(weight(1f))` 内补右对齐 `Text(valueText, textAlign = TextAlign.End)`；
   §12.7.5 import 列表补 `TextAlign`。
3. **§一 R4 明细计数过期**：写「A 必须功能 10 项、C 建议可选 4 项」，§三 现为 **A 11 项**（Q9 缓存统计与清除为第 11 项）/ **C 5 项** ⇒ 按现明细校准。
4. **§六阶段 4 残留 v1.7 口径**：写「`PlayerSettingsState/Actions` 加字段……透传新字段」，与 v1.8 定稿（§4.7-3 / §12.7.5 / §七：section 内直采两 Flow，
   **不加** State/Actions 字段、不动 `SettingsBranch`）直接冲突，照做会把 `SettingsBranch` 推过 64KB 方法数上限 ⇒ 改为「只删旧接线、不新增字段/透传」。
5. **§六阶段 3 缓存字段过期**：仍列 `source`，但 v1.8 已取消该字段（L1 标签不落缓存，§12.3.1）⇒ 改为 `lufs/peakDb?/algoVer/addedAt/failed`（无 `source`）。

### 🟡 过期值 / 口径对齐（已订正）

- **§七 `CrossfadeController.kt` 行**仍写 `cleanupPlayer :246-259`，正文（§4.3 / §12.7.2）已校准 `:246-261` ⇒ 同步。
- **Q9 后残留「可选状态行」3 处**（§4.1 限幅深度预估、§4.3 限幅报告、§九风险表）与「音量平衡设置区不放统计/状态行」冲突 ⇒ 统一改为「仅日志；缓存概况在缓存管理页 卡⑥」。
- **§4.2「短曲取整首」有歧义**：§12.4.4 精确窗口为「≥60 s 跳过前 10% 取 min(30 s, 剩余)；≤30 s 取整首；30–60 s 取前 30 s（非整首）」⇒ §4.2 对齐；§12.4.4 步 6「30 s 抽样里前 10% 起算」改为「≥60 s 才跳过前 10%」。
- **§12.5 骨架 8 个 `override` 只有签名无函数体**：本类非 `abstract`，照贴会报未实现抽象方法 ⇒ 加注「签名示意，落码须补函数体或 `TODO()`」。
- **§12.9 checkpoint 4 末**「「三卡」已改「六卡**」反引号未闭合 ⇒ 收口。

### ✅ 复核通过（本轮实测，未改）

- **覆盖层第二处副本（技能第 3 条）**：`app/src/e51-overlay/ovl/app/src/main/java` 共 **147 个 Kotlin 文件**，与本方案点名的全部 `.kt` 路径交叉比对 **0 同名遮蔽**（覆盖层集中在 `visualizer/e51/**`、`visualizer/highway/**` 与 4 个 `ui/components`/`visualizer` 文件）⇒ 无需「两份都加」步骤，DoD 不加 `-Plofi.city=true` 双份条款。
- **行号归属泛扫**：`PlaybackService.kt:144-150/413/416-428/423/458-469`、`CrossfadeController.kt:76/246-261/251-256/266-285/281-284`、`ReplayGainController.kt:30-38/41/42/54-66/92-117/120-127/156-167/169-171/173-181`、`PlayerManager.kt:78/114-117/150-153/158/502-506/625/977`、`RoadmapPreferences.kt:40-59/233-246/252-253`、`AppPreferences.kt:1535-1542/2526-2559/2567-2609/2615-2765`、`PlayerSettingsSection.kt:38-70/88-92/108-113/150/171-208`、`SettingsComponents.kt:63/79/281/317/618/623-624/649/697/743`、`MainViewModel.kt:2197-2198/2286/6294-6296/6305`、`SettingsBranch.kt:43-46/277/279/490-491`、`SettingsScreen.kt:153-154/175-176/584-585/1195-1196/1211/1225/1440/1803/1874-1875/2004/2009-2010`、`CacheSettingsSection.kt:84/109/169/192/217/285/314/327/333`、`ReplayGainStateTest.kt:47-72/75-81`（唯一数值断言 `:68 = 0.5011872f`）逐行核对归属正确。
- **§12.6.3 重写骨架与 §12.4.1 `Result` 类型、§12.6.1 线程铁律**：`scope.launch{}` 留主线程 + `withContext(samplingDispatcher)` 只包测量、`maybeScheduleSampling` 整体替换、`Assignment.fadeFactor`、`TRANSIENT_FAILS_BEFORE_MARK` 归位 companion object 均保持自洽。
- **§12.2 / §12.3.5 / §12.7.5 / §12.10.3 编译级与数值**：`VolumeBalance.kt` 全函数合法、`pctFromLufs(-18)=40`/`lufsFromLegacyPct(40)=-18`/`estLimitDb(-0.5,3)=3.5` 成立；`migrateVolumeBalanceIfNeeded()` 可访问 `AppPreferences.context` 与 `RoadmapPreferences.getInstance(context)`；`SettingsScreenParams`/`DataTail` 的 10 处 `onClearBaiduIndexCache` 命中构成与新增 `onClearLoudnessCache` 10 处口径一致；中英 11 + 7 = 18 键两侧齐备、占位符一致。
- **门禁与脚本**：`check_docs_links.py` 0 dead link、`check_doc_parity.py --check` 0 差异、`git diff --check` 干净、围栏配对、表格列数一致。

### ⏳ 留待真机 / 所有者（沿用 §十三–§十四，无新增）

`DefaultAudioSink` 带链实际输出编码与前视 5 ms 对 seek 的影响；创维 9R54_G8S 抽样耗时与「部分结果」可用率；卡⑥ 是否要 `danger = true`。

---

## 十六、审阅记录（2026-12-25 第 5 轮全文审阅，订正留痕）

> 基准：`main @ 9af4b0f`（HEAD `82809d7` 只是 v1.6 文档提交；v1.7–v1.12 为工作树内未提交订正）。
> 方式：v1.12 全文逐节重过（含前 4 轮订正处）+ 代码骨架**编译级**自检 + 私有覆盖层遮蔽核查 + 门禁判据逐条实测 + 跨章节计数/口径对账。

### 🟡 口径对齐 / 可开发层次补全（已订正）

1. **§4.8 诊断日志与 §12.6.3 实际日志不对齐 + L1 决策日志落点未明确**：
   §4.8 示例日志带 `src=TAG/MEASURED` 与 `cached=`，但 §12.6.3 的 L2 实测日志**不含** `src`/`cached`，且**只覆盖 L2**——
   L1（标签）的每曲决策日志在哪个函数、用什么去重（`decisionLogged`，§12.6.1 有定义但无发射点）未说明。
   ⇒ §4.8 补注「L2 字段以 §12.6.3 为准」，并明确 L1 决策日志落 `writeLocked`/`balanceLinearLocked` 计算后、
   用 `decisionLogged.add(songKey)` 做**每曲一次**去重、带 `src=TAG`（L2 不重复带）。
2. **§12.2 `lufsFromLegacyPct` 无实际调用方**：旧 `volume_balance_target_pct` 键从未发布（Q2 起即 LUFS 档），
   §12.3.5 迁移走 `RG_REF_LUFS.toInt()` 直写 -18、不经本函数。标注为**防御性 helper**，说明「勿误读为迁移必用、无外部依赖可删」，
   避免实施者以为迁移必须调用它。
3. **§12.7.4 新文件 `SettingSliderRow.kt` 缺 import 清单**：可开发层次补全——枚举该文件用到的全部 import
   （Compose layout / Modifier / clip / background / key / TextAlign / dp / tv Text / isTVDevice / LocalFocusableContentColor / theme 令牌），
   并注明 `SettingsTile` / `SettingsTokens` 同包无需 import。

### ✅ 复核通过（本轮实测，未改）

- **§12.5 限幅数学**：复算 `takeLimitDepthDb` 稳态包络 `env = 0.89125/4 = 0.2228` → `-20·log10(env) = 13.0 dB`，与 `estLimitDb(0f,12f)=13` 一致；
  ceiling 上界、中性透明性、零过冲证明均成立（v1.12 斜坡浮点除法修正后）。
- **§12.6.3 协程调度**：`synchronized` 内联、函数级早退 `return`、`withContext` 只包测量、`runCatching` 内 suspend 调用、
  `forEach` 解构、`TRANSIENT_FAILS_BEFORE_MARK` companion 归属——逐条编译合法。
- **§12.7.4 `SettingsTile` 签名**：`onClick/modifier/enabled/content` 全部吻合，`SliderBody` 用 `LocalFocusableContentColor` 合法；
  `SettingsChipRow(items, tv, phonePortrait, modifier, itemContent)` 尾随 lambda 签名吻合。
- **§12.7.6 / §4.4.1 删旧接线行号**：`MainViewModel:2197-2198,2286,6294-6295`、`SettingsBranch:277,490-491`、
  `SettingsScreen:175,584,1195,1211`、`PlayerSettingsSection:45,63,108-113`、`PlayerManager:150`、`PlaybackService:146,460,468`、
  `ReplayGainController:57`——逐一归属正确。
- **G7 门禁名单**：G7-B = `*Section.kt` + `ImportedPlaylistRow.kt`（`SettingsComponents.kt` 不在名单，`SettingsTile` 内 1 处 `FocusableSurface` 合法）；
  G7-A 文件级豁免 3 项（`SettingsTokens.kt` / `PlaylistImportUploadDialog.kt` / `SettingsSectionList.kt`）——`SettingSliderRow.kt` 受 G7-A 约束，令牌合规。
- **门禁判据**：`ReplayGainGateTest` 的 `.volume =` 在 `ReplayGainController.kt` 恰 1 处（实测）；`SettingsCoverageGateTest`
  分组卡判据（`SettingsGroupCard(` − 定义）实测 48 → 加卡⑥ 后 49、`CacheStatCard(` 判据（出现数 −1）实测 4；`CacheSettingsSection`
  卡⑥ 所需 import（`Spacer/height/Modifier/stringResource/Text/FontSize/NasMusicColors`）该文件已齐。
- **§12.10.2 import 注**：`CacheSettingsSection` 已具备卡⑥ 除 `collectAsState/flowOf/LoudnessCacheStats` 外的全部 import，注准确。
- **覆盖层遮蔽**：`app/src/e51-overlay/ovl/...` 147 个 Kotlin 文件与本方案点名路径 **0 同名**（v1.12 已核，本轮复核不变）。
- **跨章节计数**：§一 R4「A 11 项 / C 5 项」与 §三 明细一致（v1.12 已修）；「可选状态行」残留正文均对齐 Q9。

### ⏳ 留待真机 / 所有者（沿用，无新增）

`DefaultAudioSink` 带处理器链时的实际输出编码与前视 5 ms 对 seek 的影响；创维 9R54_G8S 抽样耗时与「部分结果」可用率；
卡⑥ 是否要 `danger = true`。

## 十七、审阅记录（2026-12-25 第 6 轮全文审阅 —— 终审，订正留痕）

> 基准：`main @ 9af4b0f`（HEAD `82809d7` 只是 v1.6 文档提交；v1.7–v1.13 为工作树内未提交订正）。
> 方式：v1.13 全文逐节重过（含前 5 轮订正处）+ 代码骨架**编译级**自检 + 组件签名与真实调用点对账 + 行号归属 + 跨章节路径/计数对账。

### 🔴 照抄会编译失败（已订正）

1. **§12.7.4 手机形态 `AdjustButton` 的尾随 lambda 编译不过**
   `AdjustButton("-", enabled = enabled && value > range.first) { onChange(value - 1) }` ——
   `AdjustButton` 的签名是 `(text: String, onClick: () -> Unit, enabled: Boolean = true)`（`SettingsComponents.kt:618`），
   **末参是 `enabled: Boolean` 不是函数类型**，Kotlin 的尾随 lambda 只对「末参为函数类型」生效 ⇒
   编译报 `no value passed for parameter 'onClick'` / 尾随 lambda 不能绑定。已改为 `onClick = { … }` 具名
   （与仓内既有调用 `DownloadSettingsSection.kt:102-110` 同形），并在 §12.7.4 补 🔴 注。
   ⚠️ 同时订正 §十四「✅ 复核通过」里那条 **「`AdjustButton("-", enabled = …) { … }` 尾随 lambda 绑定 onClick 合法」的错误结论**
   （§十四 原文按约定保留，不改历史；以本条为准）。

### 🟡 表述 / 一致性（已订正）

2. **§12.5.1 ⛔ 注方向写反**：原写「`1 - rampLeft / rampFrames` **除最后一帧外**恒为 `1`」—— 实际整数除法下
   **首帧** `rampLeft == rampFrames` 商为 1（`1 − 1 = 0` ⇒ `smooth = rampFrom`），**第 2 帧起商为 0** ⇒
   `1 − 0 = 1` ⇒ 立刻跳到 `target`（爆音在第 2 帧，不是末帧）。改为准确描述（v1.12 的修复本身没错）。
3. **§12.4.4 `format.getLong(KEY_DURATION)` 缺键行为存疑**：原注「缺键（抛 NullPointerException / 不存在）」——
   无论平台是抛异常还是返回 0，**仓内现成写法是 `if (format.containsKey(KEY_DURATION)) getLong(...)`**
   （`DemucsSeparator.kt:636-637`）⇒ 骨架照它写成 `containsKey` 守卫 + `else 0L`，不依赖平台默认行为。
4. **跨章节路径矛盾**：§4.7-2 与 §七文件清单仍写 `ui/components/SettingSliderRow.kt（或并入 SettingsComponents.kt）`，
   而 §12.7.4 定稿是 `ui/screens/settings/SettingSliderRow.kt`（同包才能直接用 `SettingsTile`/`SettingsTokens`）⇒ 两处统一。
5. **§12.3.3 `PlayerPrefs` 门面漏 `setVolumeBalanceMaxBoostDb`**（§12.1 已列 3 个 Flow + 3 个 setter）⇒ 补一行。

### ✅ 复核通过（本轮实测，未改）

- **`writeLocked` 新体与门禁**：`player.volume = raw.coerceIn(0f,1f)` 仍是 `ReplayGainController.kt` 唯一 `.volume =`（实测 1 处）；
  `processors[player]?.setTargetGain(balanceLinearLocked(songKey))` 与 `GainTarget` 接口吻合。
- **§12.6.3 骨架**：`synchronized(lock){ … return … }` 函数级早退、`val src = synchronized{…}` 取块值、`withContext(samplingDispatcher)` 只包测量、
  `runCatching{…}.getOrElse{…}` 重抛 `CancellationException`、`assignments.forEach { (p, a) -> … }` 解构——逐条合法。
- **§12.6.4 时序**：现网 `commitCurrentReplayGain()`（`PlayerManager.kt:588-593`）确是 `commit` 在前，对调两行即可。
- **§12.10 缓存页**：`CacheSettingsSection` 卡序（`:169/:192/:217/:285/:314`）、卡⑤ 闭合 `:332` / Column `:333`、
  `SettingsGroupCard(title, modifier, description, content)` 签名、`LoudnessCacheStats()` 默认构造、`formatBytes(Long)` 均对上。
- **§12.10.4**：`MainViewModel.roadmapPrefs`（`:262`）、`postLocalConnectMessage`（`:2153`）、`getApplication<Application>()` 现成可用。
- **§12.2 数值锚点**：`linearFromDb(-24)=0.06310 / (24)=15.8489`、`lufsFromLegacyPct(40)=-18`、`estLimitDb(-0.5,3)=3.5` 成立。
- **§12.7.5**：`SettingsChipRow(items, tv, phonePortrait, modifier, itemContent)` 尾随 lambda 合法（末参是 `itemContent`）；`writePref { p -> … }` 合法。
- 结构与脚本：围栏 84 配对、表格列数一致、`check_docs_links.py` 0 dead link、`check_doc_parity.py --check` 0 差异、`git diff --check` 干净。

### ⏳ 留待真机 / 所有者（沿用，无新增）

`DefaultAudioSink` 带处理器链时的实际输出编码与前视 5 ms 对 seek 的影响；创维 9R54_G8S 抽样耗时与「部分结果」可用率；
卡⑥ 是否要 `danger = true`。

---

## 十八、审阅记录（2026-12-25 第 7 轮全文审阅 —— 订正留痕）

> 基准：`main @ 9af4b0f`（HEAD `82809d7` 只是 v1.6 的文档提交；v1.7–v1.14 为工作树内未提交订正）。
> 方式：**不复述前 6 轮**，改为「① 逐条实测核对文档点名的源码事实（行号 / 签名 / 门禁判据 / 计数）；
> ② 把 §12.5.1 的限幅器算法按原文数值**逐帧仿真**，检验它自己声明的硬约束**。
> 后者是前 6 轮都没做过的一步 —— 结论：文档的**事实层**几乎全对，但**算法层**有一处硬缺陷。

### 🔴 P0-1：限幅器在 `flush()` 之后必然越界 ⇒ 16-bit 硬削波 ⇒ 切歌/seek 开头爆音

1. **机理**：§12.5.1 步 6 原写「攻击：≤ 1 级/帧」（`env = max(wmin, env - 1f / N)`），
   同时硬约束 ③ 写「`flush()` 后 `env = 1`」。前视窗口 N 帧恰好够把包络从 1.0 拉到 0，
   **但前提是包络在「前视起点」已贴近 1.0 且此后连续下降** —— `flush()` 之后该前提不成立：
   包络刚被重置回 1.0、而此刻信号通常已经很响 ⇒ 包络需要 `(1 − a_min)·N ≈ 133` 帧（2.8 ms）才降到位。
2. **触发路径是常规操作**：`flush()` 由 Media3 在 **seek / 切歌 / 重建 AudioSink** 时调用 ——
   仓内两个既有处理器自己写着（`PcmTapProcessor.kt:158`、`SpectralMaskProcessor.kt:171-173`）。
3. **实测**（按 §12.5.1 原文算法逐帧仿真，48 kHz / 1 kHz 正弦 / 峰值 0.5 FS / 增益 ×4 / `CEIL_DB = −1`）：

   | 场景 | 超 ceiling 帧数 | 首次越界 | 最大超出 |
   |---|---|---|---|
   | 连续流（无 flush） | 0 | — | 0 ✅ |
   | **中途 `flush()`（= 切歌 / seek）** | **70 帧（≈1.5 ms）** | flush 后第 4 帧 | **+1.0004**（输出 1.8917 vs ceiling 0.8913 ＝ 2.12 倍） |
   | 最坏：flush 落在信号峰值 | 71 帧 | flush 当帧 | +1.1004 |
   | flush 后重启 20 ms 增益斜坡 | 70 帧 | — | +1.0004（**斜坡救不了**） |
   | **攻击改瞬时 `env = min(env, wmin)`** | **0** | — | **0 ✅（修复）** |

   16-bit 路径下超 ceiling 的帧不是「稍微超过」，而是 `coerceIn(-32768, 32767)` **硬削波**。
   复现脚本：`logs_temp/review_volbalance/limiter_sim*.py`（不入库）。
4. **测试覆盖不到**：§12.5.2 原锚点喂的是**连续正弦** —— 连续流里前视恰好能抵消限速攻击，
   只有 `flush()` 后的首批会越界 ⇒ **测试会绿、真机照样炸**。
5. **订正**（已落正文）：
   - §12.5.1 步 6 攻击改**瞬时**（`env = wmin`），释放仍一阶指数；
   - §12.5.1「为什么 `env ≤ a[j]` 恒成立」证明重写（旧证明在 `j < N` 处失效，已注明）；
   - §12.5.2 增「`flush()` 后重入」锚点 + **负向自证**（把攻击改回限速版 ⇒ 断言必须失败）；
   - §4.3 限幅器参数条 + §12.5 骨架注释 + §8 测试表 + §9 风险表 + §10 DoD 同步。

### 🔴 P0-2：失败分流把「文件暂时打不开」误判为「永久不可测」⇒ 未下载 / 掉线曲目被永久标 FAILED

1. **原映射**：「数据源打不开」与「无音轨 / mime 不支持」同归 `Failed(transient = false)` ⇒ 落 `failed=true`。
2. **为什么是错的**：本仓「文件暂时不在」是**常态**——
   `Song.path` 只在本地音乐（`LocalMusicRepository.kt:162` / `:339`）与已下载曲目（`DownloadRepository.kt:201`）上有值；
   且仓内自己就有「本地已下载音频文件丢失时的在线回退」（`PlaybackService.kt:487-493` `isLocalFileMissing()`）。
3. **后果**：一次读不到 ⇒ 永久 FAILED ⇒ `algoVer` 不变 ⇒ 缓存永远命中 FAILED ⇒ 该曲**永远原声**、无自愈路径。
4. **订正**（已落正文）：§12.4.4 错误映射拆三档（文件不存在/权限/IO ⇒ `transient=true`、**不落缓存不落 FAILED**；
   无音轨/mime 不支持 ⇒ `transient=false` 落 FAILED；超时且已结算 ≥1 块 ⇒ `Measured`）+ §12.4.1 KDoc +
   §4.2 失败分流 + §12.4.5 三档锚点（含负向自证）+ §9 风险表 + §10 DoD。

### 🟠 P1（3 条：都是「文档自述」与「实际机制」对不上）

3. **§4.3 写「`reset()` 归 1.0」，与 §12.5 / §12.5.1 的「`reset()` 保留 targetGain」自相矛盾** ——
   按仓内 `SpectralMaskProcessor` 的 P7 教训（`reset()` 里清状态 ⇒ 切歌后 DSP 静默失效），**§12.5 的写法才对**，§4.3 已订正。
4. **§4.3 表格写 OFF 态「旁路（增益 1.0）」不实** —— 处理器恒在链上，OFF 态仍付 ~5 ms 前视延迟与逐帧 DSP 开销；
   已改为「透明透传」并补「恒在链上的代价 + 老电视快路径建议 + ⛔ 不可用 `isActive()` 表达关闭」。
5. **§三 A6 / §4.5 的「换曲在新曲首帧前就位」没有实现机制** —— `commit()` 的落点是 `onMediaItemTransition`
   （`PlayerManager.kt:690-694`，**转场回调**）⇒ 自动切歌时不保证早于新曲首帧；
   已改为「转场回调内生效」并给出两个可选补强（`onPositionDiscontinuity` 钩子 / 接受现状）。

### 🟡 P2（10 项细节）

6. §12.6.1 锁边界**漏列 `localSources`**（access-order `LinkedHashMap`，读写都要锁）⇒ 已补 + §12.6.2 的 `prepareFor` 行加「必须在 `lock` 内」。
7. §12.6.2 **漏 `release()`**（`ReplayGainController.kt:150-154`）⇒ 已补：同处清 `loudness` / `sampling` / `transientFailures` / `decisionLogged` / `localSources`。
8. `decisionLogged` / `transientFailures` **无界** ⇒ 已要求加上限（照 `positiveHeadroomNoted` 的先例）。
9. §12.6.3 的 `runCatching { prefs?.putLoudness(...) }` **会吞 `CancellationException`** ⇒ 已改 `putLoudnessCatching`（重抛取消、其余记 W）。
10. **需求 R1「可用百分比」在 UI 上没有落点**（§12.7.5 只显示 `-16 LUFS`）⇒ 已补派生副显示「≈ 53%」
    （`SettingSliderRow` 加 `valueSubText` 形参 + 新字符串键 `settings_volume_balance_value_pct`，中英同批）；
    §12.2 `pctFromLufs` 的「防御性 helper」标注随之撤销（**现在有 UI 调用方**）。
11. §12.8 `ReplayGainStateTest` 的 `verify(secondary).volume = 1f` 实际在 **`:69`**（原文写 `:71`）⇒ 已订正。
12. §4.3 斜坡帧数写「1024 帧」与 §12.5.1 的 `RAMP_MS × sr / 1000`（960 @48 kHz / 882 @44.1 kHz）不一致 ⇒ 已统一。
13. §4.7 排版示意把「音量平衡」画在「应用内音量」**上方**，与 §4.7-2 / §12.7.5 的「应用内音量行下方」矛盾 ⇒ 示意已订正。
14. §4.4.1 的「与今天逐 dB 一致」只对**标签增益 ≤ 0** 的曲目成立；正增益标签（安静的曲）旧行为恒 1.0
    （`replayGainLinear` 只减不增，`ReplayGainController.kt:173-177`）⇒ 迁移后会变成 **+N dB 提升**（可听差异）⇒ 已补口径。

### ✅ 复核通过（本轮实测，未改）

- **行号 / 签名 / 计数**（抽查全部点名处，**全部命中**）：`PlaybackService.kt:144-150 / 413 / 416-428 / 423 / 430-434 / 447 / 458-473 / 479`、
  `CrossfadeController.kt:76 / 246-261 / 251-256 / 266-285`、`ReplayGainController.kt:30-42 / 44-52 / 92-117 / 120-127 / 129-138 / 156-167 / 169-181`、
  `PlayerManager.kt:78 / 114-117 / 150-153 / 505 / 588-593 / 625 / 690-694`、`RoadmapPreferences.kt:40-59 / 233-248 / 252-253 / 269-272`、
  `AppPreferences.kt:60 / 152 / 267-273 / 1536 / 2526-2562 / 2567-2609 / 2615`、`PlayerSettingsSection.kt:38-70 / 88-92 / 108-113 / 121 / 171-208`、
  `SettingsComponents.kt:79 / 148-173 / 281 / 618-631 / 649-677 / 697-724 / 776`、`SettingsScreen.kt:133 / 154 / 711 / 779 / 847 / 915 / 983 / 1051 / 1055 / 1123 / 1380 / 1440 / 1803 / 1875 / 2010`、
  `SettingsBranch.kt:43-46 / 277 / 464 / 490-491`、`MainViewModel.kt:262 / 2153 / 2197-2198 / 2286 / 6294-6296 / 6305-6326`、
  `strings.xml:1868-1869` / `values-en:1854-1855`、`build.gradle.kts:263 / 285-286`。
- **门禁判据（读测试源码确认）**：`SettingsCoverageGateTest` 分组卡判据 = 全目录 `SettingsGroupCard(` − 定义 ⇒ **实测 48**（分项：About 4 / Cache 5 / Data 4 / Download 4 / General 3 / Logs 1 / Karaoke 4 / Network 5 / PhotoWall 5 / Player 4 / Sources 7 / Visual 2）；
  `CacheStatCard(` 判据 = 出现数 − 1 ⇒ **实测 4**；`CacheSettingsSection` 卡序 `:169/:192/:217/:285/:314` = **5 张** ⇒ 卡⑥ 后 48→49、5→6 的改法正确、「缓存 4 统计卡」断言确实不动 ✓。
  G7-A = settings 目录**全部** .kt 减 3 个文件豁免、只查 `shape/focusedScale/pressedScale/animationDurationMs` 四个参数位 ⇒ 新文件用 `FlatShape.xs`/`4.dp` 不违规；
  G7-B = `*Section.kt` + `ImportedPlaylistRow.kt` ⇒ 新文件不在名单 ✓；G7-C 只查 `containerColor` ⇒ `background(NasMusicColors.Primary)` 不触发 ✓；
  G1 要求 `SettingSwitch/SettingActionButton/SettingsInfoRow` 在卡片括号内 ✓；G6-C 要求「含 `AdjustButton(`/`SettingsChip(` 的卡片必须有 `SettingsHint` 或卡片 description」⇒ 卡② 已有 `SettingsHint`（`:120`）✓；
  `SmallTouchTargetScanTest` 判据 = 「`.size(` 链 + `<40dp` + 直接挂 clickable」⇒ 新文件用 `.height(4.dp)` 且无 clickable ✓。
- **签名**：`AdjustButton(text, onClick, enabled = true)` ⇒ **v1.14 那条「尾随 lambda 编译不过」正确**（§十四 的旧结论确实错，§十七 已更正 ✓）；
  `SettingsChipRow(items, tv, phonePortrait, medium, equalWidth, modifier, itemContent)` ✓；`SettingsTile(onClick, modifier, enabled, selected, danger, chip, content)` ✓（`enabled` 存在且 `onClick` 内部自判）；`writePref` 现成可用 ✓。
- **数学**：48 kHz K 加权系数（`b1 = 1.53512485958697 / −2.69169618940638 / 1.19839281085285`、`a1 = −1.69065929318241 / 0.73248077421585`）
  与「模拟原型 + 双线性」推算**逐位一致**；1 kHz 处 K 加权通带增益 **+0.68 dB**（与 §十三 的 +0.700 dB 一致）⇒
  双声道峰值 `10^(−23/20)` = **−22.9 LUFS**、单声道 = **−26.0 LUFS**（与 §12.4.5 锚点吻合）；`pctFromLufs` / `estLimitDb` /
  `linearFromDb(±24)` / 限幅稳态 `env = 0.2228 → 13.0 dB` 均复算一致 ✓。
- **其它**：全仓 `@Test` 实测 **4205** ✓（文档数字精确）；`versionCode 246 / 2.40.6` 与 `185 + 次版本号` 口径 ✓；`technical-overview.md` 末节 = **§10.489** ✓；
  `limitedParallelism(1)` 先例 `CoverResolveScope.kt:22`（coroutines 1.7.3）✓；`ReplayGainGateTest` 判据 = 「`.volume =` 在 `ReplayGainController.kt` 恰 1 处 + 全仓他处不得写」✓（新处理器只写 `targetGain`，不触门）；
  `AppPreferences` 有 `httpApiEnabled: Boolean? = null` 的可空备份字段先例 ✓；`exportBackupData` 的快照变量确为 `ds`（`:2569`）✓；
  `SpectralMaskProcessor` 非 16-bit 立体声时返 `NOT_SET`（整链摘除）⇒ 平衡处理器会拿到 16-bit 或 float 两种入参格式 ✓ 与 §12.5 的双格式处理一致；
  `NasMusicApp.appPreferences` / `roadmapPreferences` 为 `lateinit var`、在 `onCreate`（`:508-509`）先于播放器初始化 ✓。

### ⏳ 留待真机 / 所有者（沿用，无新增）

`DefaultAudioSink` 带处理器链时的实际输出编码与前视 5 ms 对 seek 的影响；创维 9R54_G8S 抽样耗时与「部分结果」可用率；
卡⑥ 是否要 `danger = true`。**（新增）**切歌 / seek 开头是否仍有爆音 —— 本轮改为瞬时攻击后**理论上**已消除，
真机需复核（若仍有，检查是否另有 `flush()` 后的包络预置遗漏）。

---

## 十九、审阅记录（2026-12-26 第 8 轮全文审阅，订正留痕）

> 基准：`main @ 82809d7` 工作树（`docs/archive/volume-balance-dev-plan.md` v1.15，正文约 2400 行/250 KB）。方式：全文逐节重读 + 对 §12.5.1 限幅算法/§12.4.4 失败映射/§12.6.3 抽样骨架做逐行走查 + 与 `app/build.gradle.kts`（`:285-286` 246 / 2.40.6、`:476` media3 1.2.1）、`ReplayGainController.kt`（`:42` `Main.immediate`、`:159` 唯一 `.volume =`）对照。事实层与代码一致；本轮发现 2 项 🔴、5 项 🟠、3 项 🟡，全部已就地订正到主文档。

### 🔴 P0-3：关闭开关时限幅器仍会改动原声（与 §4.3「OFF = 透明透传」矛盾）

- 现状写法：限幅器只按信号判（`a = CEILING_LIN / p`），与 `balanceEnabled` 无关。曲目峰值 > −1 dBFS（现代 0 dBFS 母带是常态）⇒ OFF 时 `targetGain = 1` 仍会被压到 ceiling，违背「关闭即原声」与 DoD「关闭后与原声一致」。
- 订正：`GainTarget` 增 `setLimiterEnabled(enabled)`（处理器侧 `@Volatile limiterOn`，协调者用 `balanceEnabled` 镜像）；限幅器介入条件 = `limiterOn || smooth > 1f || targetGain > 1f`（后两项保证 ON→OFF 的 20 ms 斜坡期间 `smooth > 1` 仍受保护）。`!limiterOn && smooth == 1f && targetGain == 1f` 时走 bit-exact 快路径（16-bit / float 逐样本等于输入）。已改 §4.3 表格、§12.5 骨架、§12.5.1 硬约束、§12.5.2 单测、§8 / §9 / §10。

### 🔴 P0-4：瞬时攻击在峰值前 5 ms 产生一次增益阶跃（听感咔哒/失真）

- 「瞬时攻击」虽然零越界，但 `env = min(env, wmin)` 在峰值进入前视窗口的那一帧（`j = p − N`）把增益一帧内从 1 跳到 `a[p]`，并乘在**峰前**样本（不一定小：如峰前 0.15 FS ×4 = 0.6、峰值 0.5 FS ×4 = 2.0 ⇒ 单样本 0.6 → 0.267 的跳变）上 ⇒ 波形不连续（≈ −9.6 dBFS click）。原文「衰减发生在信号还小的时刻，正是标准 look-ahead limiter 的行为」不成立（标准限幅器在前视窗口内**斜坡**衰减）。
- 订正：改为前视窗口内**线性斜坡**的最小下界：`g[j] = min( a[j], min_{k=j+1..j+N} ( a[k] + (k−j)/N·(1 − a[k]) ) )`；`k = j` 项 `a[j]` 保持零过冲（含 flush 后首帧），`k > j` 项把未来峰值的衰减从 `k−N` 帧处从 1 线性降到 `k` 帧的 `a[k]`（每帧变化 ≤ 1/N，48 kHz ≤ 0.06 dB/帧）。释放仍一阶指数 `releaseCoef`。已改 §4.3、§12.5 骨架注释、§12.5.1 步骤 4–8 与证明、§12.5.2 增「峰前持续段 + 单帧峰值」平滑性断言 + 负向自证（改回瞬时 `min(env, wmin)` ⇒ 阶跃断言必须失败）、§8 / §9 / §10 / §12.9。

### 🟠 P1-4：失败分档按异常类型口径自相矛盾（`createDecoderByType` 抛的是 `IOException`）

- 表格写 `IOException ⇒ transient = true`，另一行又写 `createDecoderByType` 抛 ⇒ `transient = false`；而 Android API `MediaCodec.createDecoderByType()` 声明就是 `throws IOException`。若按类型无脑映射，无解码器会被误归暂态、每次开播重试 3 次。
- 订正：§12.4.1 KDoc、§12.4.4 错误映射表、§12.4.5 单测锚点均改为**按抛出位置分流**：`setDataSource` / 读取 / 解码循环中的 `IOException` ⇒ 暂态；`createDecoderByType`（含其 `IOException`）/ `configure` 的 `UnsupportedOperationException`、无 audio 轨 / mime 不支持（`IllegalArgumentException`）⇒ 永久。补对应单测。

### 🟠 P1-5：`maybeScheduleSampling` 的 `sampling.remove(key)` 不在 `finally`

- `Measured` / `Failed` 分支里的 `putLoudnessCatching` 是挂起调用；期间 scope 取消抛 `CancellationException` 会跳过末尾 `synchronized(lock) { sampling.remove(key) }` ⇒ 该 key 永久留在 `sampling`，控制器生命周期内不再抽样。
- 订正：§12.6.3 骨架改为 `try { … } finally { synchronized(lock) { sampling.remove(key) } }`；`appContext ?: return` 分支同样先 remove。

### 🟠 P1-6：`Failed` 分支只写 DataStore、不更新内存 `loudness`

- `Measured` 分支双写（内存 + 落盘）；`Failed` 分支只 `putLoudnessCatching`，依赖 Flow 回推才进内存：回推前同曲再次 `commit` 会重复排队；落盘失败（只记 W）则永久无 FAILED 标记、每次开播白试。
- 订正：§12.6.3 骨架在写盘前先 `synchronized(lock) { loudness[key] = mark; transientFailures.remove(key) }`。

### 🟠 P1-7：`takeLimitDepthDb()` 跨线程同步未定义

- 音频线程每帧写 `minEnv`、主线程读+清零；骨架只给 `targetGain` 标了 `@Volatile`。
- 订正：§12.5 / §12.5.1 写明 `minEnv` 的写与「取走并清零」都在同一把 `depthLock`（`synchronized`，无竞争、开销可忽略）内，或用 `AtomicInteger` 存 float bits；禁止裸 `@Volatile` 读后写（会丢深度）。

### 🟠 P1-8：8 s 超时必须在阻塞点可生效

- `dequeueInputBuffer` / `dequeueOutputBuffer` 若传 `-1` 会无限阻塞，8 s 判超时无从触发。
- 订正：§12.4.4 写明所有 dequeue 使用有限超时（如 `DEQUEUE_TIMEOUT_US = 10_000L`），每轮循环检查 `now() - t0`；`measure()` 增可注入时钟 `now: () -> Long` 供单测触发超时分支（§12.4.1 / §12.4.5）。

### 🟡 编辑性订正

1. **`j` 索引口径**（§12.5.1）：统一为 `j` = 输出帧索引、`k = j + N` = 该输出帧对应窗口的最新输入帧；延迟线容量 N（先读后写）或 N+1，`aCirc` 容量 N+1。
2. **文档拆分**：原 §十一、§十三–§十八 与 `版本记录` 移至 `docs/archive/volume-balance-review-log.md`（本文件）；主文档只保留当前有效口径（§〇–§十、§十二 + 指向本文件的占位节）。
3. **DoD 补真机验收**：关闭音量平衡后与旧版本播放同一曲听感 / 切歌 gap 无差异（确认 5 ms 延迟截尾不影响 gapless）；`%%` 文案必须走带参格式化（`getString(id, arg)` / `stringResource(id, arg)`）。

### ✅ 本轮复核未改

- K 加权系数 / 门限 / 块步进 / 单声道 −26 LUFS 锚点；`balanceGainDb` 夹取与旧 RG 对齐；版本号 246 / 2.40.6；Media3 1.2.1；`ReplayGainController.kt:42` / `:159` 行号事实 —— 均与代码一致。

---

## 二十、审阅记录（2026-12-26 第 9 轮全文审阅，订正留痕）

> 基准：`main @ 82809d7` 工作树（`docs/archive/volume-balance-dev-plan.md` v1.16，正文约 1900 行）。方式：逐节重读 + 对 `ReplayGainController.kt` / `PlaybackService.kt` / `CrossfadeController.kt` / `PlayerManager.kt` / `AppPreferences.kt` / `RoadmapPreferences.kt` / `ReplayGainStateTest.kt` / `SettingsCoverageGateTest.kt` / `SettingsComponents.kt` 现网源码逐条对照 + 读 v1.16 新写的限幅器/缓存/协调者段落找"自相矛盾"。本轮发现 2 项 🔴、6 项 🟠、6 项 🟡，全部已就地订正到主文档。

### 🔴 P0-5：OFF 快路径「跳过步骤 5–8」= 绕过延迟线，且 `limiterActive` 与快路径条件不等价

- 冲突：§12.5.1 步 4（v1.16）写 `limiterActive == false ⇒ out[ch] = x[ch]`、**跳过步骤 5–8**。步骤 5 是延迟线 ⇒ OFF 时零延迟；但 OFF 与 ON 之间切换、`flush()` 后首段都依赖固定 N 帧延迟，OFF 零延迟会让两条路径时间轴错位（开关/换歌断音或错位）。此外 `limiterActive = limiterOn || smooth > 1f || targetGain > 1f` 与快路径条件 `!limiterOn && smooth==1f && targetGain==1f` **不是补集**：ON→OFF 的衰减斜坡（`limiterOn=false`, `targetGain=1f`, `smooth<1f`）落在两者之外，v1.16 写法会走快路径直接 `x[ch]` ⇒ 增益没淡、一帧跳变（爆音）。
- 订正：§12.5.1 步 4 拆成 `fastPath`（严格条件）与 `limiterActive`（仅限幅）两条；`fastPath` 仍走延迟线（`out[i+N] == in[i]`）；新增 `fastPath == false && limiterActive == false` 分支（乘 `smooth` 走延迟线、`env≡1`）；§4.3 表格/「恒在链上」条、§12.5 骨架注释、§12.5.1 硬约束 ②⑥⑦、§12.5.2 单测（OFF 负向自证「绕过延迟线 ⇒ 断言失败」+ 新增 ON→OFF 衰减斜坡锚点）、§八 测试表、§十 DoD 同步。

### 🔴 P0-6：`queueEndOfStream()` 丢弃延迟线剩余 N 帧 ⇒ 每曲丢尾部 ~5 ms

- 现状：§12.5.1 步 9 写「丢弃环内剩余 N 帧」。输出总帧数 = 输入 − N ⇒ 每曲结尾少 ~5 ms、跨淡/gapless 接缝处被截尾；且 `isEnded()` 语义与 Media3 期望（处理完所有输入）不一致。
- 订正：改为**排空**剩余 N 帧（尾窗 `a = 1`，按当前 `env` 的释放系数回升），输出总帧数 == 输入总帧数；只有 `flush()`（seek/切歌）才清环。§12.5.1 硬约束 ⑥、§12.5.2 新增「不丢尾」锚点 + 负向自证、§十二 §12.5 骨架注释、§十 DoD 同步。

### 🟠 P1-9：`Result.Measured` 没有 `partial` 字段，但 §4.8 / §十 DoD / §12.4.4 表都要求日志带 `partial=true`

- 订正：§12.4.1 `Measured(lufs, peakDb, partial = false, analyzedMs = 0L)`；§12.4.4 步 6 / 错误映射表 / §12.4.5 部分结果锚点同步；§12.6.3 日志串按 `r.partial` 拼 `partial=true analyzedMs=…`。

### 🟠 P1-10：限幅深度日志没有发射口（`takeLimitDepthDb()` 无人调用）

- 订正：`GainTarget` 增 `takeLimitDepthDb(): Float = 0f`；`BalanceGainProcessor` 的改为 `override`；协调者 `commit()` 取走上一曲限幅深度并在 > 0.1 dB 时打 `AppLog.w`（§4.3 报告条 / §12.6.2）。`estLimitDb` 明确为 L2 曲的静态预估（可入日志、不参与截断、不进 UI）。

### 🟠 P1-11：`transientFailures` 会被每次 Flow 发射清空 ⇒ 「连续 3 次失败落 FAILED」永远到不了 3

- 机理：`putLoudness` 写 DataStore → `volumeBalanceLoudnessFlow()` 发射 → 原 collector 每次发射都 `transientFailures.clear()` ⇒ 第 1 次临时失败写入计数后立即被清，第 2/3 次永远计到 1。同理会把 `decisionLogged` 清掉导致 L1 决策日志重复刷屏。
- 订正：§12.6.2 `init` 收集器 ② 改为只在「整体替换后内容变化（尤其由非空变空）」时清，**⛔ 不得每次发射都清 `transientFailures`**；`decisionLogged` 可随清缓存清。

### 🟠 P1-12：`writeVolume` 的 `Assignment.fadeFactor` 写法有隐患（`songKey==null` 的 `applyAppVolume` 会冲掉进行中的淡入系数）

- 订正：§12.6.2 给出精确写法——`songKey == null` 只 `copy(appVolume=…)` 保留 `fadeFactor`；`songKey == 已有 key` 才写 `fadeFactor`；`songKey` 不同时不动 assignment。`Assignment` 行号校正 `:52`（原写法误引 `:44`）。

### 🟠 P1-13：§12.6.2 引用了三个未给体的 helper + L1 决策日志无发射代码

- `rememberLocalSource` / `isAssigned` / `refreshAssignmentsLocked` 只有名字。补三体（均在 lock 内/按锁约定）；`logTagDecisionLocked(songKey)` 补体并在 `writeLocked` 调用（`decisionLogged` 有界 512）。§12.6.3 常量 `TRANSIENT_FAILS_BEFORE_MARK = 3` 补显式取值。

### 🟡 编辑性订正

1. **§七 文件清单漏 `data/model/LoudnessEntry.kt`**（§12.3.1 / §12.10.1 都有它，§七 无行）⇒ 补一行「新」；§12.10.1 动作「改」→「新」。
2. **§12.7.4 `SettingSliderRow.kt` import 清单漏 `VolumeBalance`**（`range` 默认值直接用了 `VolumeBalance.TARGET_MIN_LUFS`）⇒ 补。
3. **§12.8 `ReplayGainStateTest` 适配漏 stub**：其 mock `RoadmapPreferences` 只 stub 了 `replayGainEnabledFlow` / `replayGainMapFlow` / `seamlessModeFlow`（`:31-33`），新 `init` 收集 `volumeBalanceLoudnessFlow()` 会拿到 null ⇒ NPE。补「stub `volumeBalanceLoudnessFlow()` → `MutableStateFlow(emptyMap())`」与 §12.9 checkpoint 1 提醒。
4. **§八 `ReplayGainStateTest` 用例行号失准**：实测文件 102 行，`prepare next never commits…` 在 `:38-50`、`per player keys…` 在 `:52-71`；原文 `:47-72` / `:75-81` 是旧版本行号 ⇒ 改 `:38-50` / `:52-71`（`:68` / `:69` 仍正确）。
5. **§12.4.4 步 1 `file://` 处理**：原文把「裸路径或 `file://` 路径」都丢给 `setDataSource(String)`；Android 该重载是网络 URL 语义，本地 scheme 不保证吃 ⇒ 明确 `file://` 用 `setDataSource(context, Uri.parse(source), null)` 或去 scheme。
6. **§4.8 L2 日志耗时单位 `ms`**（§12.6.3 实测打的是 `…ms`，§4.8 示例写成 `0.8s`）；L1 日志落点写清为 `writeLocked` 调 `logTagDecisionLocked`。

### ✅ 本轮复核未改（逐项实测）

- `ReplayGainController.kt` 现状行号：`Assignment` `:52`、`writeVolume` `:129-138`、`commit` `:120-127`、`prepareFor` `:92-117`、`writeLocked` `:156-167`（唯一 `.volume =` 在 `:159`）、`release` `:150-154`、scope `:42`、`internal constructor()` `:41`、`positiveHeadroomNoted` `:171`、`TRANSIENT` 常量尚不存在 —— 与 §12.6 引用吻合（除已订正的 `:44`）。
- `ReplayGainGateTest` 判据（`.volume =` 在 `ReplayGainController.kt` 恰 1 处 + 全仓他处不得写，`ReplayGainGateTest.kt:24`）与 §4.3 / §八 口径一致。
- `PlaybackService.kt`：`PlaybackPreferencesSnapshot` `:144-150`、`pcmFallback` `:413`、`setAudioProcessors` `:423`、`val app` `:447`、`combine` `:458-469`、`setPlayer` `:479` —— 一致。
- `CrossfadeController.kt`：`createCrossfadePlayer` `:266-285`、`cleanupPlayer` `:246-261`、`volumeWriter` 分发 `:76`、默认 sink（`ExoPlayer.Builder(context)` `:281`）—— 一致。
- `PlayerManager.kt`：`replayGainController` `:78`、`writeVolume` `:116` / `:625`、`replayGainEnabled` `:150-153`、`commitCurrentReplayGain` `:588-593`（`commit` 前、`prepareReplayGain` 后）、`onMediaItemTransition` `:690-695`、`setPlayer` 调 `commitCurrentReplayGain` `:977` —— 一致。
- `AppPreferences.kt`：`getInstance` `:152`、`startProviderMirrors` `:267`、`migrateWeatherApiKeyIfNeeded` `:273` 注册、`keyAppVolume` `:1536`、`BackupData` `:2526-2562`、`exportBackupData` `:2567`（`val ds` `:2569`）、`importBackupData` `:2615`（`httpApiDefaultBackend` `:2763` 之后为追加点）—— 一致。
- `RoadmapPreferences.kt`：`replayGainEnabledFlow` `:40`、`setReplayGainEnabled` `:43`、`replayGainMapFlow` `:47`、`putReplayGain` `:52`、`parseMapStrict` `:233`、`parseMap` `:239`、`KEY_REPLAY_GAIN_ENABLED` `:252`、`getInstance` `:269` —— 一致。
- 组件签名：`SettingSwitch(label, description, checked, onClick, enabled)` `:281`、`SettingActionButton(label, description, onClick, modifier, enabled, trailing, danger, selected)` `:366`、`SettingsTile(onClick, modifier, enabled, selected, danger, chip, content)` `:148`、`AdjustButton(text, onClick, enabled)` `:618`、`SettingsChip(label, selected, onClick, modifier)` `:649`、`SettingsChipRow(items, tv, phonePortrait, medium, equalWidth, modifier, itemContent)` `:697`、`SettingsHint(text, modifier)` `:317`、`SettingsGroupCard(title, modifier, description, content)` `:79`、`formatBytes(Long)` `:776` —— 与 §12.7 用法一致。
- 门禁：`SettingsCoverageGateTest` 实测方法名与断言为 **48 张分组卡**（`:21` / `:36`）、`CacheStatCard` 判据 `出现数 − 1` = 4（`:43`）⇒ 加卡⑥ 后改 49 的口径成立；`CacheSettingsSection.kt` 现 5 张 `SettingsGroupCard`（`:169/:192/:217/:285/:314`）、4 张 `CacheStatCard`（`:147/:152/:157/:162`）、`Column` 闭合 `:333`、`onClearBaiduIndexCache` `:84` / `:327` —— 一致。
- `SettingsScreen.kt`：`onClearBaiduIndexCache` 10 处命中（`:154` / `:779` / `:915` / `:1051` / `:1123` / `:1875` / `:2010` + `CacheSettingsSection.kt:84` / `:327` + `SettingsBranch.kt:464`）—— 与 §12.10.3 一致。
- `SettingsBranch.kt` MethodTooLarge 约束、`CoverResolveScope.kt:22` `limitedParallelism(1)` 先例、`app/build.gradle.kts:407` `-opt-in=androidx.tv.material3.ExperimentalTvMaterial3Api`、`media3 1.2.1`（`:476`）、`coroutines 1.7.3`（`:507`）、`versionCode 246 / versionName "2.40.6"`（`:285-286`）、`technical-overview.md` 末节 `§10.489` —— 均一致。
- 覆盖层 `app/src/e51-overlay/ovl/...` 与方案点名文件 0 同名（v1.15-v1.16 已核，本轮不变）。

### ⏳ 留待真机 / 所有者（沿用）

`DefaultAudioSink` 带处理器链的实际输出编码与前视 5 ms 对 seek 的影响；创维 9R54_G8S 抽样耗时与「部分结果」可用率；
卡⑥ 是否要 `danger = true`；切歌 / seek 开头是否仍有爆音（v1.15 改瞬时攻击后理论上消除，v1.16 改前视线性斜坡仍应保持）。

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

## V1.7 (2026-12-25)
- **变更类型**: 修改（第 1 轮全文审阅订正）
- **变更内容**: 全文先核代码再订正（`main @ 9af4b0f`）——🔴 补 `SettingsScreen.kt`（`:175-176,584-585,1195-1196,1211,1225`）与 `PlayerManager.kt:150-153` 旧接线；订正 `PlaybackPreferencesSnapshot`（非「媒体会话快照」，`:144-150` / combine `:458-469`）与 `pcmFallback.processor` 变量名；补跨淡副播放器逐实例处理器接线（RenderersFactory、注册/注销、`writeVolume` 分发点）；补「L1 读取在途不排 L2」与 `ReplayGainController` 构造注入 `AppPreferences`/保留无 prefs 构造。🟡 订正 `SettingsData`→`BackupData`（`:2526` / `:2567-2609` / `:2615-2765`）、`SettingsComponents` 行号（SettingSwitch `:281`、AdjustButton `:618`、SettingsChipRow `:697`）、`MvPlaybackScreen` 路径 `ui/components/`、G7-D 范围、`values-en` 行号、旧 key 实名 `roadmap_replay_gain_enabled` 与跨 DataStore 迁移（`contains` 判未写过）、全量单测 4200+（@Test 4205）、工时 5.5–7 人日、触控改 `portraitTouchTarget(48.dp)`、`release-process.md` 改指 `AGENTS.md`、L1 无峰值口径、§三 C 措辞。✚ 新增实现口径：测量失败分流（临时失败不缓存、3 次 NEG）、解码器并发风险、响度 map 读侧 `flowOn(Dispatchers.IO)`。新增 §十一 审阅记录。**纯文档轮：不升版本号、不动 `CHANGELOG.md` / `versionCode`**。

## V1.8 (2026-12-25)
- **变更类型**: 修改（完善到可开发层次）
- **变更内容**: 新增 §十二「开发级细节（可直接照写）」：12.1 命名速查（DataStore 实名键 / Flow 名 / 常量）· 12.2 `VolumeBalance.kt` 纯函数全文 + 单测锚点 · 12.3 `LoudnessEntry` / `AppPreferences` 新块 / `PlayerPrefs` 门面 / `BackupData` 可空字段与 export-import 片段 / 跨库幂等迁移 / `RoadmapPreferences` 响度缓存（FIFO）· 12.4 `LoudnessAnalyzer` API、K 加权系数公式（48 kHz 核对值）、块/门限/集成公式、抽样窗口与解码、错误映射、单测数值锚点 · 12.5 `BalanceGainProcessor` 骨架 + 逐帧限幅算法与零过冲证明 + 单测锚点 · 12.6 `ReplayGainController` 字段/方法级改法、`maybeScheduleSampling`、`commitCurrentReplayGain` 顺序修正 · 12.7 `PlaybackService`/`CrossfadeController`/`PlayerManager`/`SettingSliderRow`/`PlayerSettingsSection`/删旧接线/中英文案全文 · 12.8 既有测试适配点与 `VolumeBalanceGateTest` 断言 · 12.9 施工核验 checkpoint。口径细化：响度缓存只存 L2 实测（L1 不落缓存）；设置页状态在 `PlayerSettingsSection` 内直采两 Flow（不扩 `SettingsSection` 参数类，`SettingsBranch.kt:43-46` 方法数上限）；新增 `GainTarget` 接口与处理器注册表；`commit` 触发 L2 前先 `prepareFor`（`reading` 在途不排 L2）。正文 §三 B / §4.2 / §4.7 / §七 已同步回填。**纯文档轮：不升版本号、不动 `CHANGELOG.md` / `versionCode`。**

## V1.9 (2026-12-25)
- **变更类型**: 修改（Q9 裁决回填——所有者指示）
- **变更内容**: Q9：响度分析缓存的**统计**与**清除**统一放「设置 → 缓存管理」页（`CacheSettingsSection.kt`）新增 卡⑥「响度分析缓存」——只读概况 `已测 N 首 · 约 X（上限 5000 首）`（空显 `暂无缓存`）+ `SettingActionButton`「清除响度分析缓存」（`enabled = count > 0`）；音量平衡设置区 / 播放页不放统计与清除（§三 C 的「状态行」「清除动作」两条由可选转正为 Q9 结论）。新增 §12.10（改动清单 / 卡⑥ 代码 / SettingsScreen-SettingsBranch 接线 / `MainViewModel.clearLoudnessCache()` / 为何不登记 `CacheInventory` / 行为边界 / 验收）；§12.3.1 加 `LoudnessCacheStats`、§12.3.6 加 `volumeBalanceLoudnessStatsFlow()` + `clearVolumeBalanceLoudness()`、§12.6.2 ② 改为「map 收集器 `clear` + `putAll` 整体替换」、§12.7.7 加 7 个双语键（`settings_loudness_cache_group/_group_desc/_info/_empty/_clear/_clear_desc` + `status_loudness_cache_cleared`）、§12.8 加 `CacheInventoryGateTest` 行、§12.9 checkpoint 4 加门禁计数；`SettingsCoverageGateTest` 分组卡 **48 → 49** 同轮改测本（「缓存 4 统计卡」断言不动）；§三 B/C、§4.6–4.8、§五（Q9 行）、§六阶段 0/4、§七（`CacheSettingsSection` 与 Gate 两个新行）、§八、§十 DoD 同步。

## V1.10 (2026-12-25)
- **变更类型**: 修改（第 2 轮全文复审订正）
- **变更内容**: 三方对照（文档 / `main @ 9af4b0f` 源码 / 门禁判据 + numpy 复算）后就地订正——🔴 §12.6.3 `maybeScheduleSampling` 整段重写（lambda 内给外部 `val` 赋值的编译错误、协程起 IO 导致 `player.volume` 跨线程 `IllegalStateException`、日志 `${...}` 残留、`const val` 归位 companion object），新增 §12.6.1「🔴 线程铁律」（音量写只能在主线程、IO 只包测量，附 `CoverResolveScope.kt:22` 先例）；`Assignment` 补 `fadeFactor` 防止测量迟到打断淡入；🔴 §12.7.2 改给 `createCrossfadePlayer()` **完整替换体**，逐行保留 FLAC 熔断与 DSD 对称（避免 2026-11-11 电视崩溃修正回归）；🔴 §12.10.2/12.10.3 按现测接线（`SettingActionButton.enabled=false` 仍响应遥控器 OK ⇒ onClick 自判；4 处 `SettingsScreenDataTail(` 调用全补、⛔ 不动 NetworkTail；grep 命中 10 处口径与 `onClearBaiduIndexCache` 对齐）；🔴 `VolumeFillBar` 为 private ⇒ 轨道给方案 A（自写，已贴全）/ B 两路；行号校正（`cleanupPlayer :246-261`、卡序 `:169/:192/:217/:285/:314`、Column `:333`）；表述校正（G7-B 名单 = `*Section.kt` + `ImportedPlaylistRow.kt`；分组卡/统计卡判据精确式；`CacheSettingsSection` 头注释 stale「三卡」→ 六卡；卡⑤ 重复文案不学）；✚ 抽样 8 s 超时改为「已结算 ≥1 块即返回部分 `Measured`」（§12.4.4 / 错误映射 / §12.4.5 同步），旧电视不至于永久原声；✚ §九 新增两行风险（跨线程写音量 ⇒ 真机崩；测量迟到撞淡入 ⇒ 音量突跳）并在「开播抽样耗时」行补「超时出部分结果」缓解；§十 DoD 补「四种操作不闪退 + 淡入中不突跳」与 `partial` 日志口径。复核通过项（K 加权系数与 LUFS/峰值锚点、限幅零过冲证明、21 处接线行号、门禁影响面）与真机待观察项见 §十三。
- **影响范围**: 仅 `docs/archive/volume-balance-dev-plan.md`；未改代码、未改版本号 / CHANGELOG / technical-overview。

## V1.11 (2026-12-25)
- **变更类型**: 修改（第 3 轮全文审阅订正）
- **变更内容**: 全文第 3 轮重过 + v1.10 新骨架编译级自检（§十四）——🔴 版本记录 V1.10/V1.9 乱序归位；§十三「基准」句订正（HEAD `82809d7` 只是 v1.6 提交，v1.7–v1.9 在工作树）；`ReplayGainStateTest` 断言口径订正（实际**一处** `0.5011872f`（`:68`，容差 1e-4），`:71` 不用改；§八 行号 `:47-72,75-81`）；§12.4.4 窗口骨架中文括注改注释（含 KEY_DURATION=0 流场景）；§12.5.2 `===` → `==`（装箱 Float 引用比较）；`:1333` 反引号收口。🟡 `createCrossfadePlayer` :266-**285** ×3 处、`AdjustButton` :624、`RoadmapPreferences.setReplayGainEnabled` 死代码同轮删除、§十三 设备型号 9R54_G8S。✅ 复核通过：§12.4.2 K 加权**公式**逐步复算复原标准系数（<1e-9，44.1 kHz 通带 +0.700 dB）、§12.6.3 骨架逐条编译自检、§12.7 组件/令牌/签名存在性、门禁判据实测、`CacheInventory` `datastore` 登记项、`limitedParallelism` 无 OptIn 先例。
- **影响范围**: 仅 `docs/archive/volume-balance-dev-plan.md`；未改代码、未改版本号 / CHANGELOG / technical-overview。

## V1.12 (2026-12-25)
- **变更类型**: 修改（第 4 轮全文审阅订正）
- **变更内容**: 全文重过（含前 3 轮订正处）+ 编译级骨架自检 + 覆盖层 147 个 Kotlin 文件零遮蔽核查 + 行号归属泛扫 + 跨章节计数/口径对账。🔴 §12.5.1 斜坡公式 Kotlin 整数除法修复（否则末帧跳变爆音）、§12.7.4 `SliderTrack(valueText: String)` 传 `null` 编译错误修复并补手机端数值显示、§一 R4 计数 10/4 → 11/5、§六阶段 4 去掉与 v1.8 冲突的 `PlayerSettingsState/Actions` 加字段、§六阶段 3 去掉已取消的 `source` 字段；🟡 §七 `cleanupPlayer` 行号、Q9 后残留「可选状态行」3 处、§4.2 抽样窗口与 §12.4.4 对齐、§12.5 骨架无函数体提示、§12.9 反引号收口。复核对 V1.0–V1.11 历史附录保持原值；新增 §十五 审阅记录。纯文档复审轮，不升软件版本号、不动 `CHANGELOG.md`/`versionCode`，改动留工作树未提交。

## V1.13 (2026-12-25)
- **变更类型**: 修改（第 5 轮全文审阅订正）
- **变更内容**: 🟡 §4.8 诊断日志口径与 §12.6.3 实测日志对齐——L2 字段以 §12.6.3 为准（不含 `src`/`cached`），并补 L1 标签决策日志落点（`writeLocked`/`balanceLinearLocked` 后、`decisionLogged` 每曲一次去重、带 `src=TAG`）；§12.2 `lufsFromLegacyPct` 标注为防御性 helper（旧百分比键从未发布、迁移不调用、无外部依赖可删）；§12.7.4 新文件 `SettingSliderRow.kt` 补全 import 清单（Compose layout/Modifier/clip/background/key/TextAlign/dp/tv Text/isTVDevice/LocalFocusableContentColor/theme 令牌，`SettingsTile`/`SettingsTokens` 同包免 import）。§十六 审阅记录新增；v1.12 正文订正项复核通过（§12.5 限幅数学、§12.6.3 协程调度、§12.7.4 签名、§12.7.6 行号、G7 名单、门禁判据、覆盖层零遮蔽、跨章节计数）均未改。

## V1.14 (2026-12-25)
- **变更类型**: 修改（第 6 轮 / 终审全文审阅订正）
- **变更内容**: 终审全文重过 + 编译级骨架自检 + 组件签名对真实调用点 → 🔴 §12.7.4 手机形态 `AdjustButton("-", enabled = …) { … }` 尾随 lambda 编译不过（`AdjustButton` 末参是 `enabled: Boolean`，须 `onClick = { … }` 具名；§十四那条「尾随 lambda 合法」的复核结论有误，已在 §十七 更正、§十四 历史保留）；🟡 §12.5.1 ⛔ 注「除最后一帧外恒为 1」写反（应为「除首帧外」）、§12.4.4 `KEY_DURATION` 改 `containsKey` 守卫（照 `DemucsSeparator.kt:636-637`）、§4.7 与 §七 的 `SettingSliderRow.kt` 路径统一到 `ui/screens/settings/`、§12.3.3 `PlayerPrefs` 门面补 `setVolumeBalanceMaxBoostDb`。新增 §十七 审阅记录（终审）。纯文档轮：不升软件版本号、不动 `CHANGELOG.md` / `versionCode`，改动留工作树未提交。

## V1.15 (2026-12-25)
- **变更类型**: 修改（第 7 轮全文审阅订正 —— 首次对方案做**算法级数值仿真**）
- **变更内容**: 🔴 **§12.5.1 限幅包络攻击改「瞬时」**（`env = wmin`，不再是 `max(wmin, env - 1f/N)`）：限速版在 `flush()`（Media3 于 seek / 切歌 / 重建 AudioSink 时调用）之后必然越界 —— 逐帧仿真实测 **70 帧（≈1.5 ms）超 ceiling、最大超出 1.0004（输出 2.12× ceiling）⇒ 16-bit 路径硬削波 ⇒ 每次切歌/seek 开头爆音**，而文档的「输出永不超过 ceiling / 不硬削波」承诺与 §12.5.2 单测（连续正弦）都覆盖不到；同步重写 §12.5.1 零过冲证明（旧证明在 `j < N` 处失效）、§12.5.2 增「`flush()` 后重入」锚点 + 负向自证、§4.3 限幅参数条、§12.5 骨架注释、§8 测试表、§9 风险表、§10 DoD。🔴 **§12.4.4 失败映射拆三档**：「文件不存在 / 权限 / IO 失败」归 `transient = true`（**不落缓存、不落 FAILED**）—— 原写法把它当永久不可测 ⇒ 未下载 / 存储卡掉线的曲目被永久标 FAILED、永远原声且无自愈路径；同步 §12.4.1 `Result.Failed` KDoc、§4.2 失败分流、§12.4.5 三档锚点（含负向自证）、§9 风险表、§10 DoD。🟠 §4.3「`reset()` 归 1.0」→ 保留目标增益（与 §12.5 一致，且合 `SpectralMaskProcessor` 的 P7 教训）、§4.3 OFF 态「旁路」→「透明透传（恒付 ~5 ms 延迟与逐帧开销）」+ 老电视快路径建议、§三 A6 / §4.5「换曲在新曲首帧前就位」→「转场回调内生效」（`commit()` 落在 `onMediaItemTransition`）。🟡 需求 R1「可用百分比」补 UI 落点（`SettingSliderRow` 增 `valueSubText` + 新键 `settings_volume_balance_value_pct`，中英同批）、§12.6.1 锁边界补 `localSources`、§12.6.2 补 `release()` 清理、§12.6.3 `runCatching` 吞 `CancellationException` → `putLoudnessCatching`、§12.8 `:71`→`:69`、§4.3 斜坡帧数 1024→960、§12.7.5 排版示意与实施位置对齐、§4.4.1 迁移等价性补「正增益标签曲目」口径。新增 §十八 审阅记录。纯文档轮：不升软件版本号、不动 `CHANGELOG.md` / `versionCode`，改动留工作树未提交。
- **影响范围**: 仅 `docs/archive/volume-balance-dev-plan.md`；未改代码、未改版本号 / CHANGELOG / technical-overview。


## V1.16 (2026-12-26)
- **变更类型**: 修改（第 8 轮全文审阅订正）
- **变更内容**: 🔴 **限幅器只在音量平衡 ON 时介入**（`GainTarget.setLimiterEnabled` + 处理器 `limiterOn`；`!limiterOn && smooth==1f && targetGain==1f` ⇒ bit-exact 透传）—— 修复 OFF 态 0 dBFS 原声仍被压到 −1 dBFS、与「关闭即原声」矛盾的问题；🔴 **限幅器攻击改为前视窗口内线性斜坡**（`g[j] = min(a[j], min_{k=j+1..j+N} (a[k] + (k−j)/N·(1−a[k])))`，释放仍一阶指数）—— 保留零过冲与 flush 后不越界，消除峰值前 5 ms 的增益阶跃/咔哒，并补「峰前持续段 + 单帧峰值」平滑性单测 + 负向自证；🟠 失败分档改「按抛出位置」区分 `createDecoderByType` 的 `IOException`（永久）与源读取 `IOException`（暂态）；`maybeScheduleSampling` 的 `sampling.remove(key)` 移入 `finally`（含 `appContext` 空分支）；`Failed` 分支同步 `loudness[key] = FAILED` 进内存；`takeLimitDepthDb` / `minEnv` 跨线程同步（`depthLock` 或 `AtomicInteger`）；`LoudnessAnalyzer.measure` 全部 dequeue 用有限超时 + 可注入时钟；🟡 §12.5.1 统一 `j` 为输出帧索引 / `k = j+N`；§4.3 / §4.5 / §8 / §9 / §10 / §12.9 同步订正；审阅记录（原 §十一、§十三–§十八）与版本记录移至 `docs/archive/volume-balance-review-log.md`，主文档正文减至约 1900 行。纯文档轮：不升软件版本号、不动 `CHANGELOG.md` / `versionCode`。
- **影响范围**: 仅 `docs/archive/volume-balance-dev-plan.md` 与新增 `docs/archive/volume-balance-review-log.md`；未改代码、未改版本号 / CHANGELOG / technical-overview。

## V1.17 (2026-12-26)
- **变更类型**: 修改（第 9 轮全文审阅订正）
- **变更内容**: 🔴 **OFF 快路径保留固定 N 帧延迟线**（`fastPath = !limiterOn && smooth==1f && targetGain==1f` ⇒ `out[i+N] == in[i]`，⛔ 不得绕过延迟线；修正 `limiterActive` 与快路径条件不等价导致 `smooth<1f` 的 ON→OFF 衰减斜坡跳过乘增益的漏洞）；🔴 **`queueEndOfStream()` 改为排空延迟线剩余 N 帧**（输出总帧数 == 输入总帧数，⛔ 不再丢弃尾部）；🟠 `Result.Measured` 补 `partial` / `analyzedMs`（`partial=true analyzedMs=…` 日志可落地）；`GainTarget.takeLimitDepthDb()` 由协调者 `commit` 取走并打 W 日志；`TRANSIENT_FAILS_BEFORE_MARK = 3` 显式定义；§12.6.2 补 `rememberLocalSource` / `isAssigned` / `refreshAssignmentsLocked` helper 与 `logTagDecisionLocked`；collector 不再每次发射清 `transientFailures` / `decisionLogged`；`writeVolume` 的 `Assignment.fadeFactor` 精确写法；🟡 §七 补 `LoudnessEntry.kt`、§12.7.4 import 补 `VolumeBalance`、§12.8 `ReplayGainStateTest` 补 `volumeBalanceLoudnessFlow()` stub 与用例行号校正、§12.4.4 步 1 `file://` 处理、§4.8 日志单位/落点、§八 / §十 DoD / §12.9 checkpoint 同步。审阅记录见 §二十。纯文档轮：不升软件版本号、不动 `CHANGELOG.md` / `versionCode`。
- **影响范围**: 仅 `docs/archive/volume-balance-dev-plan.md` 与 `docs/archive/volume-balance-review-log.md`；未改代码、未改版本号 / CHANGELOG / technical-overview。