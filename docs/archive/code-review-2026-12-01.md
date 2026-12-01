# NASMusicTV 增量审查报告 — v2.39.32 ~ v2.39.35（8 个提交）

> 版本：v1.0（2026-12-01）
> 审查对象：`5720529` → `38dbc73`，共 **8 个提交**（v2.39.32 ~ v2.39.35），`versionCode 220 / versionName 2.39.35`
> 审查范围：曲库搜索维度统一、网络歌曲静音占位、release 关 R8、快选拨盘 OK 键、语音入口；E56「磁带」频谱效果及其 5 轮上机修订（V1–V13）
> 审查方式：逐提交读 diff + 关键路径源码回读 + 独立副本编译与针对性单测实跑（未触碰工作区）
> 前次报告：本轮为**重审**。`5720529` / `15a043a` 的结论已在 2026-11-30 给出且**本轮全部复现**，见 §六。

---

## 一、执行摘要

| 维度 | 结论 |
|---|---|
| **编译** | ✅ `compileDebugKotlin` 通过（独立副本，含 E51 覆盖层，11m34s） |
| **针对性单测** | ✅ **17 类 / 152 例 / 0 失败 / 0 错误 / 0 跳过** |
| **版本口径** | ✅ `185 + minor` 全部吻合（2.39.32→217 … 2.39.35→220） |
| **功能性缺陷** | **1 条**：TV 确认键漏 `NumPadEnter`（P1） |
| **健壮性缺陷** | **1 条**：网格 key 仅按 `song.id`，违反隐式契约即整页崩溃（P2） |
| **一致性缺陷** | **3 条**：语音入口两处裁决互相矛盾、搜索态两套计数、艺术家网格无相关性约束 |
| **流程风险** | **1 条**：`feat/e51-private` 不含这 8 个提交，覆盖层已成「主干代码 + 私有装饰」混合体 |
| **放行结论** | **可不阻塞发版**。现有各源 id 构造点均唯一，P2-① 的正常触发概率很低；P1-① 属可及功能缺失。两项均建议下一版本修掉 |

**已确认正确、无需返工的部分**：静音占位链路、R8 关闭、拨盘 DPAD_CENTER 修复、`SearchType.LIBRARY` 三匹配器补齐、E56 的几何/状态/命中测试、V1–V7 与 V8–V13 全部画面修订。

---

## 二、审查范围

| # | 提交 | 主题 | 文件数 / 行数 |
|---|---|---|---|
| 1 | `5720529` | fix: 网络歌曲静音占位 / release 关 R8 / 拨盘 OK 键与曲库搜索（v2.39.32~.34） | 20 / +783 −121 |
| 2 | `15a043a` | docs: CHANGELOG 规避 Gitee 敏感词子串误判 | 1 / +4 −4 |
| 3 | `ccaab32` | feat: E56 磁带频谱效果与走带按键遥控操作（v2.39.35） | 25 / +2176 −26 |
| 4 | `25737a2` | fix: 磁带上机验收五项修订（V1–V5） | 11 / +110 −62 |
| 5 | `4b5ce1c` | fix: 磁带 VU 峰值短线与手机点击命中修订（V6–V7） | 8 / +169 −11 |
| 6 | `5627d2d` | feat: 磁带封面标签在歌名后右对齐显示艺术家 | 9 / +126 −11 |
| 7 | `dd77757` | feat: 磁带对照原型定稿（V8–V13）并把 E56 文档与原型归档 | 10 / +655 −63 |
| 8 | `38dbc73` | docs: 补齐归档方案文档内的引用改写与状态行 | 1 / +8 −8 |

E56 新增主体：`visualizer/CassetteTransport.kt`（144 行）+ `visualizer/renderers/CassetteTapeRenderer.kt`（1079 行）。

---

## 三、验证证据（本机实测）

在 `git archive 38dbc73` 的独立副本上执行，**未修改工作区任何文件**，验证后删除副本。

```
./gradlew.bat compileDebugKotlin --no-daemon -Pkotlin.compiler.execution.strategy=in-process
→ BUILD SUCCESSFUL in 11m 34s

./gradlew.bat testDebugUnitTest --no-daemon -Pkotlin.compiler.execution.strategy=in-process \
  --tests "*Cassette*" --tests "*EffectFurnitureGateTest" --tests "*VisualizerThemeTest" \
  --tests "*FxCoverageScanTest" --tests "*StarrySkyTest" --tests "*PlayerQueueUriTest" \
  --tests "*ArcDialPickerCenterIndexTest" --tests "*VoiceSearchGateTest" \
  --tests "*LibrarySearchDimensionTest" --tests "*PinyinSearchGateTest" \
  --tests "*ArtistExpansionGenerationGateTest"
→ BUILD SUCCESSFUL in 4m
```

测试结果 XML 逐类核对：

| 测试类 | 例数 | 失败 | 错误 | 跳过 |
|---|---:|---:|---:|---:|
| `CassetteDeckChromeGateTest` | 7 | 0 | 0 | 0 |
| `CassetteKeyHitTest` | 5 | 0 | 0 | 0 |
| `CassetteLabelLayoutTest` | 4 | 0 | 0 | 0 |
| `CassetteQueueWindowTest` | 5 | 0 | 0 | 0 |
| `CassetteReelDirectionTest` | 5 | 0 | 0 | 0 |
| `CassetteTransportTest` | 4 | 0 | 0 | 0 |
| `CassetteVuGateTest` | 5 | 0 | 0 | 0 |
| `EffectFurnitureGateTest` | 7 | 0 | 0 | 0 |
| `FxCoverageScanTest` | 8 | 0 | 0 | 0 |
| `StarrySkyTest` | 58 | 0 | 0 | 0 |
| `VisualizerThemeTest` | 15 | 0 | 0 | 0 |
| `PlayerQueueUriTest` | 2 | 0 | 0 | 0 |
| `ArcDialPickerCenterIndexTest` | 4 | 0 | 0 | 0 |
| `LibrarySearchDimensionTest` | 4 | 0 | 0 | 0 |
| `PinyinSearchGateTest` | 5 | 0 | 0 | 0 |
| `VoiceSearchGateTest` | 8 | 0 | 0 | 0 |
| `ArtistExpansionGenerationGateTest` | 6 | 0 | 0 | 0 |
| **合计** | **152** | **0** | **0** | **0** |

> ⚠️ **环境注意**：仓库外编译必须手动放置 `app/src/e51-overlay/`。全局 init shim
> `~/.gradle/init.d/10-nasmusic-e51-local.gradle` 会按 `E51_TRACKED` 清单**排除**仓库里的
> `RenderContext.kt` / `VisualizerStage.kt` / `VisualizerRendererFactory.kt`，期待由覆盖层补上；
> 缺覆盖层时表现为满屏 `Unresolved reference 'RenderContext'`，与提交质量无关
> （`docs/technical-overview.md` §10.431.5 第 4 条已记录同一现象）。

版本口径核算：`185 + 32 = 217`、`185 + 33 = 218`、`185 + 34 = 219`、`185 + 35 = 220`，与 `app/build.gradle.kts:264-265` 一致。

---

## 四、缺陷清单

### P1-① TV 确认键漏 `Key.NumPadEnter`

**位置**：`VisualizerStage.kt:492`

```kotlin
Key.DirectionCenter, Key.Enter -> {
```

**为什么是缺陷**：同一仓库的 `ArcDialPicker.kt:186` 已经是三键，且 KDoc 专门记录了原因：

```kotlin
Key.Enter, Key.NumPadEnter, Key.DirectionCenter ->
```

`ArcDialPicker` 那次修复（`5720529`）的结论是「电视遥控器 OK 多为 `KEYCODE_DPAD_CENTER`，
只匹配 Enter 的话事件不被拦截」。E56 复制了 `DirectionCenter` 却漏掉 `NumPadEnter`
⇒ 外接蓝牙键盘 / 部分遥控的键盘态 Enter 无法触发走带动作。属于复制不完整，非设计取舍。

**修法**：补成 `Key.Enter, Key.NumPadEnter, Key.DirectionCenter`。
⚠️ 主干与 `app/src/e51-overlay/` 覆盖层**两处都要改**（覆盖层那份在 `:583`）。

---

### P2-① 网格 key 仅按 `song.id` —— 隐式契约，违反即整页崩溃

**位置**：`AlbumGrid.kt:176`、`ArtistList.kt:207`

```kotlin
itemsIndexed(searchResults, key = { _, song -> "s_${song.id}" }) { _, song ->
```

**为什么是缺陷**：LazyGrid 的 key 必须唯一，否则 Compose 抛
`IllegalArgumentException: Key "s_xxx" was already used`，**整页崩溃**。而本仓库自己已经踩过这个坑
并给出了正确写法 —— `SongList.kt:139`（v2.39.18 由 `3b14be6` 全库审查修正）：

```kotlin
itemsIndexed(songs, key = { index, it -> "${index}_${it.id}" }) { index, song ->
```

**触发可达性（实测收敛后的判断）**：`SearchAggregator.deduplicateWithinSource`（`:527`）**只在同源内**按
`source:title|artist` 去重（KDoc 明写「跨源不去重」），因此聚合结果结构上允许同 `id` 多行。但逐源核对后，
**主要来源的 id 实际都不会撞**：

| 源 | id 构造 | 唯一性 |
|---|---|---|
| Jellyfin / Navidrome | 直接透传服务端 Id（GUID） | 唯一；且同一时刻只连一个 NAS 后端 |
| 本地音乐 | `"local_$mediaStoreId"`（`LocalMusicRepository.kt:331`） | 唯一 |
| 网络歌曲 | `"ntwk_${sourceId}_$netId"`（`NetworkSongId.kt:23`） | 唯一（含源前缀） |
| 百度网盘 | `"ntwk_baidu_${fs_id}"`（`BaiduNetdiskService.kt:86`） | 唯一 |
| 飞牛 | `"feiniu_" + guid`（`FeiniuAdapter.kt:73`） | 唯一 |
| 导入 stub | `"imported_" + UUID.randomUUID()`（`PlaylistImporter.kt:233`） | 唯一 |

⚠️ **因此本项应降级为 P2（潜在崩溃面）而非已证实的必崩路径**：
现有构造点都保证唯一，**正常使用中触发概率很低**；风险在于这是个**隐式契约**——
一旦新增源复用裸 id、或某源返回重复 id，就会以「整页崩溃」而非「显示异常」的形式暴露。
`SongsTab` 选择 `"${index}_${it.id}"` 正是为了不依赖这个隐式契约。

**影响面**：搜索态下的专辑页与艺术家页（`showSearchContent` 分支）。

**修法**：对齐 `SongsTab` 口径，改为 `key = { idx, song -> "s_${idx}_${song.id}" }`。一行 × 2 处。
成本极低，且把隐式契约变成显式防御。

---

### P2-② 语音入口：两处文档裁决互相矛盾

**位置**：`LibraryBranch.kt:203`

```kotlin
val showVoiceEntry = tvDevice && libraryActiveTab == LibraryTab.SEARCH && recognizerAvailable
```

`technical-overview.md` 同一份文档里记了**两条相反的口径**：

| 出处 | 口径 |
|---|---|
| §10.427（`:29313`） | 「符合既定裁决：**入口一律常显**、失败可见，能力探测假阴性不得让功能看起来不存在」 |
| §10.428 | 修法：渲染条件**加入 `recognizerAvailable`**，「没有识别器就整块不出现」 |

代码按 §10.428 实现。而 §10.427 那条裁决的担忧是真实的：`resolveActivity` 在 API 30+
受包可见性限制（`AndroidManifest.xml:51-66` 的 `<queries>` 只声明了
`android.speech.action.RECOGNIZE_SPEECH` + `DEFAULT` 类），**探测假阴性**会让本可用的设备藏掉入口。

**这不是代码 bug，是产品口径未收敛**。需要所有者二选一：
- (a) 入口常显 + 点击才判能力（§10.427）—— 容错好，但无识别器设备上永远是个点了才说不可用的按钮；
- (b) 无能力不渲染（§10.428，当前实现）—— 界面干净，但假阴性即功能消失。

确定后必须**同步改掉另一条文档**，避免下轮再产生同样歧义。

---

### P2-③ 搜索态两个不同口径的计数并排出现

**位置**：`AlbumGrid.kt:114` 与 `:168`；`ArtistList.kt:119` 与 `:199`

| 位置 | 文案 | 数字来源 |
|---|---|---|
| 页面顶部 | `library_albums_count` / `library_artists_count` | `albums.size` / `dedupedArtists.size` |
| 卡片区底部 | `library_search_results_count` = 「搜索结果 (N)」 | `searchResults.size`（**歌**的条数） |

同一屏出现「N 个专辑」与「搜索结果 (M)」，两者单位不同（专辑/艺术家 vs 歌曲），
但文案都像「本次搜索的结果数」。建议底部改为「命中歌曲 (N)」，与上方卡片计数区分。

---

### P2-④ 艺术家网格在搜索态失去相关性约束

**位置**：`LibraryScreen.kt:534`

```kotlin
val searchArtists = MusicMerger.buildArtistsFromSongs(searchResults, "search_artist_")
```

删掉 `.filter { PinyinUtils.matchesQuery(it.name, filterQuery) }` 是**必要**的
—— 否则「歌名命中的歌，其歌手补不进来」（§10.429 已论证）。但副作用是：
搜「晴天」时，结果里**每一条歌的歌手**都会建成卡片，艺术家页可能被大量不相关歌手占满。

旧过滤的问题是「过严」，新实现的问题是「完全不过滤」。建议改为合取判据：
**歌手名命中 ∨ 该歌手名下存在歌名命中的歌**。这样既保住歌名命中的歌手，
又不会被无关歌手淹没。文档 §10.429 只记了「删除二次过滤」，未讨论此副作用。

---

### P3-⑤ `VoiceSearchGateTest` 断言整行源码字符串，过于脆弱

**位置**：`VoiceSearchGateTest.kt:66`

```kotlin
branch.contains("val showVoiceEntry = tvDevice && libraryActiveTab == LibraryTab.SEARCH && recognizerAvailable")
```

只要调整条件顺序、加一个换行或括号换行，测试**假红**。同文件的其它用例至少用
`region()` 取片段再 `contains`。建议改为分段断言（`val showVoiceEntry` 片段内判三个
`contains`），既锁定语义又不锁死排版。

---

### P3-⑥ 「护栏失效」类断言是恒真式（**既有模式，非本轮引入**）

**位置**：`PinyinSearchGateTest.kt:145-150`（T4）；同类写法见 T1 `:55`、T2 `:79`、T3 `:105`、T5 `:162`

```kotlin
assertTrue("T4 护栏失效：把重搜写回后判据不成立",
    select.replace("_libraryActiveTab.value = tab",
                   "_libraryActiveTab.value = tab; searchVM.searchSongsOnServer(keyword)")
          .contains("searchSongsOnServer"))
```

这是对**测试自己构造的常量**做断言，与生产代码无关，永远不会失败。

> 📌 **修正上一轮的口径**：2026-11-30 的口头审阅曾把这归为 `5720529` 引入的问题。
> 逐行回读后确认 **T1/T2/T3/T5 从引入起就是同一写法**，T4 只是照抄模板 ⇒
> 属**文件级既有债**，不应记到本批次账上。优先级降至 P3，可与其他四条的元测试一并重写。

真正的元测试写法见旧版 T4（`5720529^`）：断言 `assertFalse(select.contains("searchSongsOnServer"))`，
即「判据会随代码变化而失效」——那是有效的。

---

## 五、已确认正确的实现（无需返工）

### 5.1 网络歌曲静音占位（`5720529`）

- `buildMediaItem()` 用 `R.raw.player_pending` 兜底空 `streamUrl`（`PlayerManager.kt:844`）。
  直接引用 `R.raw` 是**编译期常量**，不依赖资源压缩策略 ⇒ `isShrinkResources` 开或关都安全。
- 占位 WAV 实测：**160,044 字节 / 8000 Hz / 单声道 / 16-bit / 80000 帧 / 恰好 10.000 s / 峰值振幅 0**。
  时长 > 解析超时 `RESOLVE_TIMEOUT_MS = 5000`（`PlaybackService.kt:1509`），占位不会被播完。
- `playQueue` 起始曲未解析时**只 `setMediaItems` + `requestStreamUrlResolution`，不 `prepare` / 不 `play`**
  （`PlayerManager.kt:928-940`），避开了「prepare 占位再被替换」的状态抖动，也不触 MTV 模式的
  `suppressPlayback` 旁路。
- **交叉验证「占位不会骗过别处基于空 URI 的判断」**：
  - `CrossfadeController.maybeStartCrossfade` 的 `nextMediaItemFactory`（`PlayerManager.kt:256`）
    已先按 `next.streamUrl.isNullOrBlank()` 返回 null ⇒ 占位 URI 到不了 `:123` 的空判断；
  - `resolveItemsSuspend`（`PlaybackService.kt:971`）用 `localConfiguration == null` 判「未带 URI」，
    占位不影响；
  - `HqSeparationOrchestrator` 只操作当前曲，不遍历队列。
- 解析失败不会「卡在静音」：`PlayerViewModel.resolveAndPlayByIndex`（`:531-561`）有
  1.5 s 重试 → 同源重搜 → 跨源替换 → `next()` 自动跳过。

### 5.2 release 关 R8（`5720529`）

`isMinifyEnabled = false` + `isShrinkResources = false` 直接写在 `release {}`（`app/build.gradle.kts:311-312`），
`proguardFiles` 保留。注释记录了「AGP 9 下 init script `afterEvaluate` 改这两开关不生效」的踩坑结论，正确。

### 5.3 快选拨盘 OK 键（`5720529`）

- `dialCenterIndex()` 纯函数按 `scrollPx / itemPx` 四舍五入取画面中心，`itemPx <= 0` 兜底 0、越界钳制；
  实测断言 `.4 → 2`、`.6 → 3`、`.49 → 2` 全对。
- `Key.DirectionCenter` 补齐是**关键修复**：旧代码只匹配 `Enter` / `NumPadEnter`，
  而电视 OK 上报 `KEYCODE_DPAD_CENTER`，从来进不了拦截分支 —— 这是 §10.427 修法在真机上「等于没接线」的真因。
- TV 下 `snapTo` + 行 `focusProperties { canFocus = false }`，让「视觉中心」与「确认值」同源，机制上封死错位。

> 🔁 呼应 P1-①：`ArcDialPicker` 自己写对了三键，`VisualizerStage` 却只抄了两键。

### 5.4 曲库搜索维度统一（`5720529`）

新增 `SearchType.LIBRARY` 在**三个匹配器**上同步补齐：`matchesTokenBySearchType`、
`matchesSubstringBySearchType`、`matchesPinyinBySearchType`（`SearchAggregator.kt:569` / `:628` / `:652`）。
这维护了类内不变量「采集期匹配与 PRECISE 精细匹配同口径」—— 漏任一环就会出现
「采集到的又被精细阶段滤掉」的静默 0 结果。缓存键退化为「关键词 + 有效点亮源集合」，
切 Tab 不再重搜（`MainViewModel.selectLibraryTab` 现只剩一行赋值）。

### 5.5 E56「磁带」几何与状态（`ccaab32` ~ `dd77757`）

- `CassetteReelGeometry.seamAngleDeg`：初始 `-90°`（12 点）；`phaseTurns = 0.25` 正转 → `-180°`（9 点），
  `reversed = true` → `0°`（3 点）。与 `CassetteReelDirectionTest` 断言一致，且规范到 `[-180, 180)`。
- `CassetteTransportState.moveFocus`：`((i + delta) % n + n) % n` 正确处理负数取模；`reset()` 回 PLAY(1)。
- `VuMeter.update`：上升 `τ=120 ms` / 下降 `τ=400 ms` / 峰值保持 1.2 s 后以 `0.0004 /ms` 缓降；
  静音置 `target = 0` ⇒ 指针自然归零，**全程无随机源**（R3 达标）。
- `refreshRows` 的刷新判据含 `songId` + `cassetteIndex` + `queueSize` + `queueHead` + `artistHead`
  （`CassetteTapeRenderer.kt:434-444`），修掉了「只看 songId 时队列晚到一帧 ⇒ 加黑行停在上一首」（V4）。
- **命中几何与焦点框共用常量**：`CassetteKeyHit`（`Y_TOP/Y_BOTTOM/HALF_W/CENTERS`）同时被
  `actionAtDesign` 与 `drawFocus` 使用 ⇒ 命中区与视觉框**不可能漂移**（V7 的核心保障）。
- **坐标逆变换严格互逆**：绘制侧 `translate(baseOx, baseOy) + scale(baseScale)`，
  命中侧 `(canvasX - baseOx) / baseScale`；`baseW/baseH` 在 `bakeBase` 末尾赋值（`:820-821`），
  画幅变化会触发重新烘焙。
- 帧内零分配：`Paint` / `Path` / `RectF` / `CharArray` 全部成员复用；`refreshRows`（含
  `TextUtils.ellipsize`）只在判据命中时调用，不逐帧。
- 单帧绘制调用在合理范围：左轮 `while (ring > 52f)` 暗环 10 次 + 亮环 5 次，右轮 4 + 2。

### 5.6 五轮上机修订 V1–V13

| 项 | 修复 | 判定 |
|---|---|---|
| V1 | `drawArc` 红弧 `0°→36°` 改 `324°→36°` | ✅ Android `drawArc` 以 3 点=0° 顺时针递增，原值确实扫到右下 |
| V2 | `letterSpacing` 由 `5f` 改 `5f/34f` | ✅ `Paint.setLetterSpacing` 单位是 em，照搬 HTML 的 px 必然撑爆 |
| V3 | `REW/FF` 改名 `PREV/NEXT`，删 `cassetteRew` 全链路 | ✅ 语义与图标同步，卷轴恒正转 |
| V4 | 刷新判据扩到队列/索引 | ✅ 见 5.5 |
| V5 | 去掉 `furniture` 覆盖，改用 `EffectFurniture.DEFAULT` | ✅ 原 `lyricTopBar=false + songInfo=false` 会把舞台叠加层全关掉 |
| V6 | 峰值短线 `(cos, sin)` 改 `(sin, -cos)` | ✅ 与 `c.rotate(angle)` 从 12 点起算同基准 |
| V7 | 手机点击按落点 `actionAtCanvas`，不再用 `focusedAction()` | ✅ 遥控器焦点与手指落点彻底解耦 |
| V8–V13 | 螺丝 / 倒角 / 高光 / A 面水印 / 三角刀片指针 / 手写斜体 / 舱盖暖光 / 轴芯六爪 / path 图标 | ✅ 与原型 `docs/archive/cassette-tape.html` 对位 |

**`dd77757` 修掉的构造期 NPE 值得单独记录**：`Typeface.create(...)` 与 `Typeface.DEFAULT`
在 Robolectric 图形桩下**均为 `null`**，导致 `EffectFurnitureGateTest` 仅 `create(theme)` 就崩。
当前修法（声明 `Typeface?`，让 `TextPaint.typeface` 接收 null）是**正确**的 ——
`TextPaint.typeface` 本就允许 null 由系统回落。但这类「构造期依赖平台图形桩」的隐患
建议在 `RendererFx` 基类统一兜底，而不是每个渲染器各写一遍。

---

## 六、上一轮（2026-11-30）结论的复查

上次审阅的两个提交（`15a043a`、`5720529`）的结论在本轮逐一回读核对，**全部仍然成立**：

| 上轮编号 | 结论 | HEAD 状态 | 位置 |
|---|---|---|---|
| P1 | 网格 key 仅按 `song.id` | ❌ 未修 | `AlbumGrid.kt:176` / `ArtistList.kt:207` |
| P2 | 搜索态两个不同口径计数并排 | ❌ 未修 | `AlbumGrid.kt:114,168` / `ArtistList.kt:119,199` |
| P2 | 艺术家网格失去相关性约束 | ❌ 未修 | `LibraryScreen.kt:534` |
| P3 | 语音入口与 §10.427 裁决冲突 | ❌ 未修（文档矛盾，见 P2-②） | `LibraryBranch.kt:203` |
| P3 | `VoiceSearchGateTest` 整行断言脆弱 | ❌ 未修 | `VoiceSearchGateTest.kt:66` |
| P3 | 「护栏失效」恒真断言 | ✅ **本轮改判为既有债**（见 P3-⑥） | `PinyinSearchGateTest.kt:145` |

另外补一条上轮未提的观察：`15a043a` 除替换敏感词外，还把 `CHANGELOG.md:2431` 的
「线性**交叉**」改成「线性**叠加**」。这是语义变更而非敏感词规避，且原文更准确
（对应 crossfade 两路互补系数 `1-frac` / `frac`，「叠加」易被读成相加）。建议恢复为「交叉」。

---

## 七、流程风险：`feat/e51-private` 与主干已分叉

`docs/technical-overview.md` §10.431.5 第 4 条自己记了：

> 舞台 / 工厂 / `RenderContext` 被本机私有覆盖层遮蔽 ⇒ 本地编译前把这三份同步进 `app/src/e51-overlay/`

实测确认：`app/src/e51-overlay/ovl/.../VisualizerStage.kt` **已包含** `actionAtCanvas`、
E56 全部参数与 `TransportAction` 分支，即覆盖层 = **主干最新代码 + E51 装饰**。

但按 `AGENTS.md` 的分支约定：

> 改完私有分支的 E51/E52 源码必做：`python scripts/sync_private_overlay.py` → `--check`（须 0 漂移）

`feat/e51-private` 分支**不包含**这 8 个提交。因此：

1. **在 `main` 上编真机包是正确的**（覆盖层 = 最新主干 + E51 装饰）。
2. **切回 `feat/e51-private` 后，编出的包没有 E56 磁带效果**（那 6 个 E56 提交不在分支上）。
3. 若日后有人在 `feat/e51-private` 上再改 `VisualizerStage` / `RenderContext` /
   `VisualizerRendererFactory`，覆盖层会与主干漂移，`sync_private_overlay.py --check` 会报红。

**待所有者决定**：是否把 `main` 合并进 `feat/e51-private`（含 E56 全链路）。
本轮**未执行任何合并或推送**。

---

## 八、建议修复顺序

| 顺序 | 项目 | 工作量 | 风险 |
|---|---|---|---|
| 1 | P1-① 补 `Key.NumPadEnter`（主干 + 覆盖层两处） | 1 行 × 2 | 零 |
| 2 | P2-① 网格 key 加索引前缀 | 1 行 × 2 | 零 |
| 3 | P2-③ 底部计数文案改「命中歌曲 (N)」 | 2 处字符串 | 低 |
| 4 | 决定 `feat/e51-private` 是否合并 main | 需所有者拍板 | 中 |
| 5 | P2-② 语音入口口径二选一并同步文档 | 需所有者拍板 | 中（改行为） |
| 6 | P2-④ 艺术家合取判据 | ~10 行 + 门禁 | 中（改结果集） |
| 7 | P3-⑤ / P3-⑥ 测试断言加固 | 小 | 零（仅测试） |
| 8 | `CHANGELOG.md:2431` 恢复「线性交叉」 | 1 处 | 零 |

第 1、2、7、8 项属纯防御性改动，不改 UI 语义与产品行为，可任一时点合入。

---

## 九、未覆盖项（诚实声明）

- **真机画面未复验**：E56 的 V8–V13 视觉细节（螺丝、暖光、玻璃反光、手写斜体）仅做了源码级
  与门禁测试核对，**未在电视上复看**。按 `AGENTS.md` 的设备边界，电视操作需所有者本人执行。
- **未跑全量单测**：本轮只跑 17 个相关测试类（152 例）。仓库文档记录的全量基线
  （`5720529` 批次：3554 例 / 0 失败 / 1 跳过，跳过项为 `ShanShuiArch23GateTest` 既有条件跳过）
  **来自 `technical-overview.md` 的自述，本轮未独立复跑核实**。
- **未做性能实测**：E56 的帧内零分配与绘制调用数是**静态核对**，未做 `dumpsys gfxinfo` 真机帧率验证。
- **未审查 `5627d2d` 的排版数值**：艺术家右对齐点 860 / `MIN_GAP 24` / `MAX_ARTIST_W 260` 等常量
  与原型的一致性由 `CassetteLabelLayoutTest` 覆盖，本报告未独立复算原型数值。

---

## V1.0 (2026-12-01)

首版。覆盖 `5720529` ~ `38dbc73`（8 提交，v2.39.32~v2.39.35）。
建议修复顺序见 §八；流程风险见 §七（需所有者决策）。
