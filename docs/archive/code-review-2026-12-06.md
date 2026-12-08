# NASMusicTV 近期提交代码审阅（2026-12-06）

## 任务要求

### 用户原始 QUERY
> 将近期提交的几个版本代码审阅一下

### 明确调整
- 2026-12-06 23:56：要求把审阅结果文档放到 `docs` 下。当前交付版报告已位于 `docs/archive/code-review-2026-12-06.html`，审查记录位于 `docs/archive/code-review-2026-12-06.md`，无需移动，仅需确认位置。
- 2026-12-07：要求再次审阅该文档。本轮为复审：逐条复核 15 条 P1 是否仍成立、补强证据、修正报告自身缺陷（提交数口径、乱码字符），不改变结论方向。

### 需求清单
- r1 [must/content_quality] 审阅"近期提交的几个版本"：界定范围并说明依据。当前界定为 v2.39.40 → v2.39.42/43 的代码提交（`78b2784`..`6a89c80`），含 4 组改动：头像四级链路与单源化、E57 灯塔可视化、网络歌曲试听版/短曲重解析、沉浸播放页简化。
- r2 [must/content_quality] 结论须基于实际提交 diff 与当前源码，问题条目可定位（`path:行号`），区分严重度，区分已验证与待确认，禁止编造。
- r3 [must/content_quality] 覆盖正确性、并发与线程、资源生命周期、与项目既有门禁/架构约束的一致性、测试有效性。
- r4 [ideal/delivery] 产出可读的审查报告文件，并在对话中给出核心问题清单。

## 环境理解
- 仓库：`D:/hxzhang/MyGithubSoftware/NasAudio/NASMusicTV`，分支 main（ahead origin/main 1），HEAD `6a89c80`。
- 当前版本 `versionCode = 227` / `versionName = "2.39.42"`（`app/build.gradle.kts:266`），注释口径 185+次版本号。
- 技术栈：Kotlin 2.3.10 + Jetpack Compose for TV，minSdk 22，targetSdk 34，Java 17，单模块；无 DI 框架，实例在 `NasMusicApp` 手工构造。
- 项目门禁：`FxCoverageScanTest`（renderer 数）、`VisualizerThemeTest`（E57 后 31 条目）、`PrivateOverlayDriftGateTest`、`ReleaseSigningGateTest`、`GlobeAssetsHygieneTest` 等；本机可跑 `testDebugUnitTest`（需 `--no-daemon` + in-process）。
- 未确认项：本轮未执行 Gradle 编译/测试，问题判断基于静态阅读。

## 规划及进度
### 当前计划
- [x] 界定提交范围与规模（git log / diff --stat）
- [x] 分主题审阅：头像链路、E57 灯塔、试听/短曲重解析、沉浸页与提交卫生
- [x] 抽样核实高严重度结论（读源码确认行号与上下文）
- [x] 产出审查报告文件 `docs/archive/code-review-2026-12-06.html`
- [x] 对话交付核心问题清单

### 未解决项与下一步
- 无阻断项。未执行 Gradle 编译/单测/真机验证，相关结论已在报告中标注为静态分析。

## 关键证据及证据分析
- 提交清单与 diff 规模见 `git log`、`git diff --stat 78b2784^..HEAD`：102 文件、约 3.1 万行（含 docs/工具生成物），其中代码改动集中在 `visualizer/lighthouse/**`（5202 行）、头像链路（约 700 行）、网络重解析（约 1200 行）。
- 范围口径修正（复审）：`git rev-list --count 78b2784^..6a89c80` = **28 个提交**，首轮正文误写为 15 个（应为"15 条 P1"串行）；范围与 diff 统计不变。

## 工具使用与问题反馈
- 本轮未跑 Gradle 构建与单测（成本高），全部结论为静态审阅；需真机/播放器实测才能确认的条目已在报告「待验证」节列出。

## 已核实的结论（主代理抽查）
- 头像持久缓存键域错配成立：`CoverUrlPersistentCache.kt:190-218` 的 export 返回 `id to url`，`MainViewModel.kt:311` 仅登记 `id:<artistId>`，`portraitFor`（:327-332）按名字查 `id:<name>` ⇒ 冷启动 P1 缓存层不命中。
- `unratedArtistCovers` 键域同样错配：`:313-314` 用 `mapKeys{normalizeKey(id)}`，读取点 `:3222`、`:3403`、`:3504` 用归一化名字。
- 门禁 `ArtistPortraitSingleSourceGateTest.kt:161-166` 禁止 `resolvedArtistCovers[PORTRAIT_KEY_PREFIX + artistId] != null` 短路，正好锁死上述修法；`:238-245` 负向自证为恒真断言。
- E57 音频调制 8 字段中 6 个（waveAmpDelta/whitecapFloor/coverageDelta/rainFloor/camYOffset/sunElevDrop）全仓 0 处使用；仅 lampDelta、mistDelta 生效。
- E57 `LighthouseGlsl.SEA_VS`（:304-307）含 `aSpacing` + `projectionMatrix`/`viewMatrix`，而 `tools/lighthouse/gen_glsl.js:76` 对 `rh` 注入的是 `in vec3 normal` ⇒ 重跑生成器与提交产物不一致。
- E57 `releaseGl()` 全仓仅定义（`LighthouseGlScene.kt:1177`）无调用点；`LighthouseRenderer` 未覆写 `VisualizerRenderer.onExit()`（接口默认空实现）。
- 短曲协调器 `ShortTrackReplacementCoordinator.kt:129/157` 在 NoNewResult/异常分支无条件 `resume()`；`playQueue`（`PlayerManager.kt:1172`）仅挡 `suppressPlayback`，不区分用户原本暂停。
- `v2.39.42` 是轻量标签（commit），`v2.39.38` 是附注标签（tag），惯例不一致。
- `6283205` 引用 `settings_extended_reload_scope`，该提交内 values/ 与 values-en/ 两份 strings.xml 均无此键（各 0 处），单独不可编译，由 `62978e2` 补上。

## 中间产物与文档
- 本文件：审查记录与结论。
- `docs/archive/code-review-2026-12-06.html`：交付用审查报告（15 个 P1 详情 + 47 个 P2 表格 + 已核查项 + 待验证项），静态校验 0 未闭合/0 错配标签。

## 复审记录（2026-12-07）

### 复核方法
逐条回到 HEAD 源码核对 P1 的行号与上下文；对需要外部动作才能证伪的两条，实跑命令取证据。

### 复核结果：15 条 P1 全部仍成立，未新增 P1
- A1 持久缓存键域错配：`CoverUrlPersistentCache.kt:195-205` 返回 `id to url`，`MainViewModel.kt:311` 只写 `id:` 键，读取 `:331` 用 `PORTRAIT_KEY_PREFIX + artistName`（名字）⇒ 成立。**本轮补充**：`:309-310` 注释自称"同时登记 id 与名字两种键"，与实现不符（注释误导）。
- A2 unrated 键域错配：`:313-314` `mapKeys{normalizeKey(id)}`，读取点 `:3222 / :3403 / :3504` 均为名字键 ⇒ 成立。
- A3 列表卡片每次组合发全链：`ArtistList.kt:164-166` `LaunchedEffect(name,id)` → `ensureArtistPortrait`，`:3552` 只挡已成功、`:3556` 只在途去重、`viewModelScope.launch` 不随页面取消、`Semaphore(4)`（`:3524`）无负缓存 ⇒ 成立。
- A4 单曲链无熔断/无 callTimeout：`ArtistCoverResolver.kt:99-115` 无失败计数；client 为 `baiduOkHttpClient`（`BaiduOAuthClient` 只设 connect 15s / read 20s，无 callTimeout）⇒ 成立（首轮写作"专用 client"，实为共用百度 client，性质不变）。
- A5 兜底顶掉真头像：`putPortrait`（`:335-343`）`existing == null` 时 SONG_COVER 直写；`updateMergedData`（`:3221-3227`）`resolved != null` 优先于后端 coverUrl ⇒ 成立（仍属代码推断）。
- A6 Subsonic/Navidrome coverArt：`NavidromeAdapter.kt:291-294` / `SubsonicAdapter.kt` 同形；但后端直取走 `getArtistPortraitUrl`（`NavidromeAdapter.kt:1092-1108`，只认 getArtistInfo2 的 large/mediumImageUrl 与 getArtist 的 artistImageUrl），列表 COVER ART 只经 `artist.coverUrl` 进入显示 ⇒ 成立，影响面取决于 getArtists 是否返回 coverArt（待实测）。
- B1 8 条调制只接 2 条：全仓 grep 确认 `waveAmpDelta / whitecapFloor / coverageDelta / rainFloor / camYOffset / sunElevDrop` 仅出现在 `LighthouseAudioModulation.kt`（计算+isSilent）与单测断言中，`LighthouseGlScene` 只消费 `lampDelta`（`:830`）与 `mistDelta`（`:603`）⇒ 成立。
- B2 生成器与提交产物不一致：**本轮实跑** `node tools/lighthouse/gen_glsl.js`，`git diff` 得 4 处差异（`in vec3 normal` 在 SEA_VS 被多注入、SEA_VS/MESH_VS 缺 projectionMatrix/viewMatrix、SEA_FS 与 MESH_FS 的 uNoise 声明位置互换）⇒ 成立且可复现；已 `git checkout` 还原，工作区无残留。
- B3 GL 资源无释放：`RendererSwapper.kt:104-131` 在切主题/离台时确实调 `onExit()`，但 `LighthouseRenderer` 未覆写（接口默认空实现，`VisualizerRenderer.kt:32`），`releaseGl()`（`LighthouseGlScene.kt:1177`）全仓无调用者 ⇒ 成立（首轮措辞"未覆写 onExit"准确）。
- C1 自动模式无条件 resume：`ShortTrackReplacementCoordinator.kt:129`（未找到）与 `:157`（异常）`if (mode == AUTO_SHORT) resume()`，`wasPlaying` 仅用于 FORCE_REFRESH 的 autoPlay ⇒ 成立。
- C2 同源/多源命中走 playQueue：`:146-148` 直接 `playQueue(queue, index)`，`PlayerManager.playQueue:1172` 只判 `suppressPlayback` ⇒ 成立。
- C3 无总预算/无取消：`NetworkMusicManager` 源×候选扇出 + `probeDuration` 默认 5s + `RESOLVE_BUDGET_MS=12_000`（`MetingApiService.kt:158`）逐端点，协调器无 Job 取消 ⇒ 成立。
- C4 命中候选探测两次 + 每次新建 client：`NetworkMusicManager:815` 与 `FullSongResolver:92` 各探测一次；`BaiduHttpDataSourceFactory.create:52-54` 每次 `newCachedThreadPool` ⇒ 成立。
- C5 logicalKey 跨替换不稳定：`RejectedPlayUrlStore.kt:27-28` 取 title|artist 归一化，Live 变体标题不同 ⇒ 键变化；`RejectedPlayUrlStoreTest:20-32` 用例名与断言对象不一致（`replaced` 未使用）⇒ 成立。
- D1 沉浸态销毁焦点节点：`550c562` 只把歌词工具条包进 `if (!isImmersiveMode)`；`NowPlayingScreen.kt:321-326` 的 `LaunchedEffect(Unit)` 在首次组合已执行；沉浸分支 `:1594-1615` 提前 return，`PortraitImmersiveLyrics` 的封面为 `clickable(onClick = onExit)`（`:2196-2200`）但无 `focusRequester` ⇒ 成立（仍需真机确认是否自动落焦）。

### 本轮修正的报告自身缺陷
1. 封面 `范围 78b2784..6a89c80（15 个提交）` → 实为 28 个提交（`git rev-list --count`），已改；页脚"对 15 个提交逐一读 diff"同步改为 28。
2. "沉浸页未破坏五级 BACK"一条含 3 个 U+FFFD 乱码（原文"无直达对话框"），已修正，全文 FFFD 计数 0。
3. B2 证据块由"片段引用"改为实跑生成器的真实 diff，影响描述补上 `LighthouseGlScene.kt:566-567/610-611` 每帧上传这两个 uniform。
4. A1 补充"注释自称双键登记、实现只写 id 键"的误导点；B1 标注具体掩盖断链的单测（`LighthouseTimeline180Test` A-0/A1-A3）。
5. 修正 6283205 编译性的表述为"values/ 与 values-en/ 两份均为 0 处"（实测），并修正 FxCoverageScanTest 路径与行号（`visualizer/fx/FxCoverageScanTest.kt:116,291`）。

### 结构校验
`table/tr/td/th/section/div/pre/code/p/ul/li/b/h3/span` 开闭标签计数全部相等；15 个 P1 卡片、47 条 P2 行（含复审新增 2 条）、9 条待验证行；无乱码、无未闭合。

### 复审新增的 2 条 P2（都属于头像链路，首轮漏检）
1. `MainViewModel.kt:311` 启动预载把等级一律写成 `BACKEND`：`exportTrustedArtistPortraits()` 只返回 `id to url`，丢掉 `artistTier:`，于是网易云/酷狗/iTunes 来源被误标为后端头像，"是否可信 / 能否被兜底覆盖"的判断全部基于错误等级。建议 export 一并返回 tier，或载入时按 id 回查 `getArtistCoverTier`。
2. `MainViewModel.kt:331` id 别名回查用未归一化的 `artistName`，而写入侧与 `key` 都过 `normalizeKey`：即便将来按 id 落键，名字含空白/大小写/全角差异仍漏命中。应统一 `PORTRAIT_KEY_PREFIX + key`。

### 仍未验证（与首轮一致）
Gradle 编译/单测/lint、真机行为（沉浸焦点、E57 GPU 行为与显存回收、Navidrome getArtists 响应体、227 是否已对外分发）。

### 终审记录（2026-12-07，最后一次）
- 方法：抽查报告引用的关键源码行号与文档数据自洽性，不重跑完整审阅。
- 核对结果（全部吻合，未发现新的报告错误）：
  - 数据：`git rev-list --count 78b2784^..6a89c80` = 28；versionCode 227 / 2.39.42；`v2.39.42` 为轻量标签（commit）且指向 `62978e2`，对比 `v2.39.38/36/35` 均为附注标签；FFFD 乱码计数 0。
  - 头像链：`MainViewModel.kt:308-311`（export 只写 id 键）、`:331`（按名字读）、`:313/:3222/:3403/:3504`（unrated 键域）；门禁 `ArtistPortraitSingleSourceGateTest.kt:161-165`。
  - E57：`LighthouseGlScene.kt` 仅 `:603/:830/:831` 消费 `mistDelta`/`lampDelta`，其余 6 个调制字段 0 处；`releaseGl` 全仓仅定义无调用。
  - 短曲：`ShortTrackReplacementCoordinator.kt:107/:129/:143/:148/:157`；`RejectedPlayUrlStore.kt:27-28` logicalKey。
  - 沉浸页：`NowPlayingScreen.kt:320`（LaunchedEffect 首次组合）、`:484`（`!isImmersiveMode` 分支）、`:727`（FocusableSurface 无 focusRequester）。
  - HTML：`table/tr/td/th/section/div/pre/code/p/ul/li/h3/span/h2` 开闭标签全平衡；复审轮生成器产物已 `git checkout` 还原，工作区无已跟踪文件改动。
- 结论：报告自洽、引用准确，15 条 P1 与 47 条 P2 结论维持，无需修订。
- 附加观察（不属报告缺陷）：`ArtistList.kt:161-163` 的源码注释自称「重复组合零额外请求、任何卡片都不会被永久跳过」，但实现仅「已成功 + 在途」两道去重、无负缓存，滚走再滚回仍会重发——注释过于乐观，恰好印证报告 A3 的必要性。
- 状态提示：报告 P1 集中的头像链路（A1–A6）与短曲重解析（C1–C5），在项目记录中已分别于 2026-12-04 / 12-06 标注「实测通过并定稿、不再改动」。本报告为静态审阅，客观记录问题；「建议修复顺序」需与所有者定稿决定协调，不应据此直接改动已定稿代码。
- 归档记录（2026-12-07）：所有者明示「先不动了，这次审查定稿」，本报告定稿并归档至 `docs/archive/`，路径引用同步改写；冲突未修项按定稿永久保留，不据本报告补修。