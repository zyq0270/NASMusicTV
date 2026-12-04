# 曲库「专辑」页永久骨架屏（仅网络音乐源）分析与修复方案

> **状态**：v1.2 / 2026-12-03 / ✅ **修复已落地并验证**（S2 + S3 + S1 已实现，`AlbumsListFlowGateTest` 6/6 通过、`SourceGatingGateTest` 9/9 通过；**未编译 release、未提交**）。⭐ 所有者已裁决：**S4 / S5 不做**——空态保持现有 `EmptyHint` 默认行为（「未连接」或「曲库为空」），不新增文案、不给网络源做专辑视图。
> **基线**：`main` 分支，工作区版本号已升至 v2.39.39（`versionCode = 224` @ `app/build.gradle.kts:264`，`versionName = "2.39.39"` @ `:265`）；本次分析基于**当前工作区代码**（含未提交的 K歌背景轮播改动，与本问题无关）。
> **现象**：只有网络音乐源（未配置 / 未连上 NAS）时打开「曲库 → 专辑」，页面永远停在骨架屏（shimmer 占位 + 无文字），不出现专辑列表，也不出现任何可点的「重试」。
> **定位**：回答三件事——① 为什么列表出不来；② 卡住这段时间应用到底在做什么；③ 给出可执行的修复方案与验收口径。
> **口径**：文中「已有」= 当前代码确实存在的实现（附文件 + 行号）；「待新增」= 建议中的设计，**尚未落地**。

---

## 〇、结论摘要（先看这段）

| # | 问题 | 结论 |
|---|---|---|
| 1 | 为什么一直转圈不出列表 | `_albums` 的**初始值**是 `UiState.Loading`（`MainViewModel.kt:484`），而「只有网络源」这条路上没有任何一处会把它推进到终态：`loadLibrary()` **一次都不会被调用**（它只有 4 个调用者，全需 NAS 连接或用户点重试，见 §2.3）；即便被调用，其「NAS 关」早退分支也**刻意不写 `_albums`**（为了守住 S2 统计契约，§2.2）。UI 侧 `isAlbumsLoading` 又只看「NAS 源开关是否打开」，默认 `true`（`AppPreferences.kt:211`）⇒ 判定为「正在加载」⇒ 永久骨架。 |
| 2 | 卡住时应用在做什么 | **几乎没有做事**。没有 NAS 请求发出（无 adapter），没有本地/百度/网络的重试循环，没有定时器；唯一在动的是骨架屏的 `rememberInfiniteTransition`（1200ms 循环）在持续 draw。这是一个**责任真空**：没有任何一处代码拥有「把 Loading 收敛到终态」的职责。 |
| 3 | 为什么连「重试」都点不到 | 骨架分支在 `LibraryScreen.kt:962` **优先于**数据/空态分支，而 `EmptyHint`（唯一带「重试」按钮的组件）只在空态分支渲染 ⇒ 自救入口被骨架屏挡住，用户只能杀进程。 |
| 4 | 修好骨架就能看到专辑吗 | **不能**。网络音乐源（Meting / Netease / Jamendo / 百度）**没有「列出全部专辑」的端点**，`MusicMerger.mergeAlbums` 也只有 NAS / 本地 / 百度三段（`MusicMerger.kt:33-48`）。纯网络源场景下专辑列表**本质为空**。因此必须同时修「状态机」和「空态表达」，否则修完只是从「永久转圈」变成「永久空列表 + 未连接」——用户依然认为没修好。 |
| 5 | 本轮范围 | 仅本文档；代码改动按 §六 分阶段另行排期。 |

⭐ **最小可行修复**：**S2 一处**（UI gate 加连接判据）即可消除主诉 —— 它让「从未连接」不再被读成「正在加载」。S1 是它的对偶补强（让状态真正落到终态，供首页统计 / 其它消费者使用），S3~S5 为自愈、文案与能力补全。

> ⚠️ **注意 S1 单独无效**：`settleAlbumsIfNeverLoaded()` 的两处调用点都在 `loadLibrary()` 内部，而路径 A 下 `loadLibrary()` **一次都不会被调用**（§2.3）⇒ 只改 S1 而不同时改 UI gate，用户看到的仍是永久骨架。这条依赖方向很容易搞反，落地时务必先做 S2。

---

## 一、复现路径与现象细化

### 1.1 复现（用户实测口径）

1. 不配置 NAS 服务器（或 NAS 已关机 / 地址不可达 / 在设置里把 NAS 源关掉）。
2. 在设置里打开网络音乐源（Meting 或任一网络平台）。
3. 进入「曲库」，点「专辑」子 Tab。
4. **结果**：内容区一直是 12 张骨架卡（方形占位 + 两条文字条）在横向流光，没有「专辑 (N)」计数标题，没有空态图标，没有重试按钮，不会自行恢复。切到「歌曲」「艺术家」再切回来，仍是骨架。

### 1.2 现象拆解

| 观察 | 对应代码事实 |
|---|---|
| 有 12 张占位卡在动 | `AlbumSkeletonGrid()`（`Shimmer.kt:97-109`）固定 `items(12)`，`Modifier.shimmer()` 是 `rememberInfiniteTransition` + `infiniteRepeatable(tween(1200, LinearEasing), Restart)`（`Shimmer.kt:36-45`），**永不停止** |
| 顶部没有「专辑 (N)」 | 该标题在 `AlbumsTab` 内部（`AlbumGrid.kt:112-118`，文案 `library_albums_count` = `专辑 (%d)`，`strings.xml:842`），骨架分支根本没进入 `AlbumsTab` |
| 没有「重试」按钮 | 「重试」只在 `EmptyHint` 里（`BrowseComponents.kt:364-383`），骨架分支不渲染它 |
| 切 Tab 回来没变化 | `LaunchedEffect(activeTab)`（`LibraryScreen.kt:446-457`）**没有 ALBUMS 分支** ⇒ 切到专辑页不触发任何加载或状态修正 |
| 「刷新」也没用 | 页面无下拉刷新；唯一刷新入口是 `EmptyHint` 的重试，而它不可达。若从别处（如连接服务器成功）间接触发 `refreshLibrary()`，见 §三 的路径 B |

---

## 二、证据基线：`_albums` 的状态机

### 2.1 状态声明与全部写入点

**唯一声明**（`app/src/main/java/com/nasmusic/tv/ui/viewmodel/MainViewModel.kt:484-485`）：

```kotlin
private val _albums = MutableStateFlow<UiState<List<Album>>>(UiState.Loading)
val albums: StateFlow<UiState<List<Album>>> = _albums.asStateFlow()
```

`grep -n "_albums.value" app/src/main/java/com/nasmusic/tv/ui/viewmodel/MainViewModel.kt` 命中 8 行（已确认全仓仅此文件含 `_albums.value`），其中 **6 处是写入**、2 处是只读：

| # | 位置 | 写入值 | 触发条件 |
|---|---|---|---|
| 1 | `MainViewModel.kt:2165` | `Loading` | `loadLibrary()` 且 NAS 源**可见** |
| 2 | `MainViewModel.kt:2171` | `Success(emptyList())` | `loadLibrary()` 且 NAS 可见、**adapter == null** |
| 3 | `MainViewModel.kt:2184` | `Success(loadedAlbums)` | `loadLibrary()` 且 adapter 请求成功 |
| 4 | `MainViewModel.kt:2190` | `Error(retry)` | `loadLibrary()` 且 `getAlbums()` 抛异常 |
| 5 | `MainViewModel.kt:2952` | `Loading` | `refreshLibrary()` 开头无条件重置 |
| 6 | `MainViewModel.kt:5495` | `Loading` | `serverVM.onDisconnected`（断开/掉线）⇒ **路径 B 的入口** |

只读两处：`MainViewModel.kt:436`（首页统计 `totalAlbums`）、`MainViewModel.kt:3019`（`updateMergedData` 取 NAS 段）。

```
$ grep -n "_albums.value" app/src/main/java/com/nasmusic/tv/ui/viewmodel/MainViewModel.kt
436:  val albums = _albums.value.dataOrNull() ?: emptyList()   # 只读，首页统计
2165: _albums.value = UiState.Loading                        # loadLibrary 派发
2171: _albums.value = UiState.Success(emptyList())            # 无 adapter
2184: _albums.value = UiState.Success(loadedAlbums)           # 成功
2190: _albums.value = UiState.Error(...)                      # 失败（带 retry）
2952: _albums.value = UiState.Loading                        # refreshLibrary 开头
3019: ...(_albums.value.dataOrNull() ?: emptyList())          # 只读，合并期
5495: _albums.value = UiState.Loading                        # onDisconnected
```

### 2.2 `loadLibrary()` 的早退分支（关键）

`MainViewModel.kt:2154-2163`：

```kotlin
private fun loadLibrary() {
    // ⚠️ NAS 关 ⇒ **不拉 NAS**（方案 §3.2.1 #1）。
    // ⛔ **不清空 `_albums` / `_songs`** —— 它们是原始库存流，是 S2 统计的读数来源（§3.0 契约）。
    // ✅ 但**仍要调 updateMergedData()**：本地 / 百度照常显示（合并时 NAS 段由可见性置空）。
    if (!sourceVisibility.isVisible(MusicSourceType.NAS)) {
        AppLog.d("NASMusic", "loadLibrary: NAS 已关闭，跳过 NAS 拉取（保留本地/百度）")
        _isLibraryLoading.value = false
        updateMergedData()
        return          // ← 这里**不写 `_albums`**
    }
    _isLibraryLoading.value = true
    _albums.value = UiState.Loading
    ...
```

⛔ 关键：早退分支刻意不写 `_albums`，理由是「原始库存流不能被关源清空」（S2 统计契约）。**该理由对「已经成功加载过的库存」成立，对「从未加载过的初始 Loading」不成立** —— 但代码没有区分这两种情况。

### 2.3 `loadLibrary()` 的调用者（只有 4 条）

| 调用点 | 位置 | 「只有网络源」时是否会走 |
|---|---|---|
| `serverVM.onConnected` | `MainViewModel.kt:5483-5493` | ❌ 需要 NAS 连接成功 |
| `refreshLibrary()` | `MainViewModel.kt:2963` | ❌ 唯一入口是 `EmptyHint` 的重试，被骨架挡住 |
| 重开 NAS 源 | `MainViewModel.kt:1096` | ❌ 需要用户手动把 NAS 开关从关→开 |
| `loadLibrary` 自身的 retry 闭包 | `MainViewModel.kt:2192` | ❌ 只在已进入请求阶段（需 adapter）后才可能产生 |

**结论：只有网络音乐源时，`loadLibrary()` 一次都不会被调用。**

### 2.4 UI 侧的判定（为什么它认为「正在加载」）

`app/src/main/java/com/nasmusic/tv/ui/components/branches/LibraryBranch.kt:61`：

```kotlin
val albums by viewModel.albums.collectAsState(initial = UiState.Loading as UiState<List<Album>>)
```

`LibraryBranch.kt:68-74`：

```kotlin
// ALBUMS Tab 的骨架屏/错误态必须读 albums 自己的 UiState：
// _isLibraryLoading 只覆盖「派发异步」的瞬间，getAlbums 可能耗时数十秒。
// ⚠️ NAS 关时原始库存流不清空（S2 统计口径），Loading 是历史残留，不能据此显示骨架。
val nasAlbumsVisible = viewModel.sourceVisibility.isVisible(MusicSourceType.NAS)
val albumLoadState = albums.takeIf { nasAlbumsVisible }      // ← 唯一的 gate
val isAlbumsLoading = albumLoadState is UiState.Loading
val albumError = albumLoadState as? UiState.Error
```

这条 gate 的注释本身就说对了问题：「Loading 是历史残留，不能据此显示骨架」，但 **gate 条件只判「源开关」不判「是否连得上」**，于是：

- NAS 开关 = `true`（默认值，见 `AppPreferences.kt:211` `cachedNasMusicEnabled: Boolean = true`）
- 但 `backendRegistry.getAdapter() == null`（没配置 / 没连上）
- ⇒ `nasAlbumsVisible = true` ⇒ `albumLoadState = Loading` ⇒ `isAlbumsLoading = true`
- ⇒ 骨架屏

### 2.5 渲染分支的优先级

`app/src/main/java/com/nasmusic/tv/ui/screens/LibraryScreen.kt:962-1002`（节选）：

```kotlin
} else if (isLoading ||
    (targetTab == LibraryTab.ALBUMS && isAlbumsLoading) ||
    (targetTab == LibraryTab.ARTISTS && isArtistsLoading)
) {
    Column(modifier = Modifier.fillMaxSize()) {
        ... // 顶部骨架标题条
        when (targetTab) {
            LibraryTab.ALBUMS -> AlbumSkeletonGrid()
            LibraryTab.ARTISTS -> ArtistSkeletonGrid()
            else -> AlbumSkeletonGrid()
        }
    }
} else {
    when (targetTab) {
        LibraryTab.ALBUMS -> if (filteredAlbums.isEmpty()) {
            EmptyHint(isConnected = isConnected, tab = LibraryTab.ALBUMS,
                errorText = albumsErrorText, onRetry = onRetryAlbumsLoad, ...)
        } else { AlbumsTab(...) }
```

⭐ **骨架分支优先于数据分支**。这意味着即使 `mergedAlbumList` 里已经有「已下载歌曲」合成的本地专辑，也**一张都显示不出来** —— 骨架把整块内容区盖住了。

### 2.6 对照组：`_artists` 为什么不会卡

`MainViewModel.kt:516`：

```kotlin
private val _artists = MutableStateFlow<UiState<List<Artist>>>(UiState.Success(emptyList()))
```

初值就是 `Success(emptyList())`，且 `loadArtists()` 在 NAS 关闭时有显式兜底（`MainViewModel.kt:2496-2505`）：

```kotlin
if (!sourceVisibility.isVisible(MusicSourceType.NAS)) {
    AppLog.d("NASMusic", "loadArtists: NAS 已关闭，跳过请求")
    // ⛔ 必须落到 Success(emptyList())：否则 _artists 永远停在 Loading，
    // LibraryBranch 据此显示的骨架屏再也不会消失（关 NAS 时本地/百度艺术家
    // 仍由 updateMergedData 合成，NAS 段传空即可，统计读原始流也不受影响）。
    if (_artists.value !is UiState.Success) {
        _artists.value = UiState.Success(emptyList())
    }
    return
}
```

⭐ 这段注释**描述的正是专辑页现在的问题**，只是当时只补了艺术家、没补专辑。这是典型的「同构缺陷漏改一侧」。

---

## 三、根因：三条致卡路径 + 一条能力边界

### 路径 A（最常见）：NAS 开关默认开着，但从未连上

```
启动
 ├─ AppPreferences.cachedNasMusicEnabled = true（默认值，AppPreferences.kt:211）
 ├─ serverVM.checkSavedConfigOnStart()（ServerViewModel.kt:69-76）
 │    └─ 只判 config.baseUrl 非空 ⇒ 只设置 showConnectPrompt，**不发起连接**
 ├─ backendRegistry.getAdapter() == null（从未 initialize）
 └─ loadLibrary() 从未被调用
       │
       ├─ _albums 停在初始值 UiState.Loading（MainViewModel.kt:484）
       ├─ nasAlbumsVisible = true（开关默认开）
       └─ isAlbumsLoading = true ⇒ 永久骨架（LibraryScreen.kt:962）
```

**为什么「只有网络音乐源」的用户会踩这条**：他们从没配过 NAS，自然不会去点「连接」；但 NAS 源开关是**默认开启**的，`sourceVisibility` 认为它「可见」，UI 就认为它在加载。

### 路径 B（运行期）：曾经连上，后来断开

```
serverVM.onDisconnected（MainViewModel.kt:5494-5505）
 └─ _albums.value = UiState.Loading        // ← 置回 Loading
 └─ 但不会再有 onConnected 来推进它
       ⇒ 再进专辑页 ⇒ 永久骨架
```

触发条件：电视待机后 NAS 关机、Wi-Fi 切换后 `NetworkMonitor` 判 `onLost`、用户在设置里断开连接。此时**用户可能正连着网络音乐源在听歌**，符合「只有网络音乐源」的现场。

> ⚠️ **重连不必然救路径 B**：网络层恢复时 `onNetworkAvailable()` 会自动静默重连（最多 3 次，`MainViewModel.kt:3984-3988`）；但①重连成功的前提是有已保存的可达 `baseUrl`（NAS 关机 / 不可达时重连失败）；②重连一旦成功走 `onConnected`（§2.3）会推进 `_albums`，所以路径 B 的**持续骨架**发生在「重连失败」或「断开后网络没再经历 无→有 转换」这两种子情形。用户看到的「上次还好的、这次一直转圈」正对应这些子情形。

> ⚠️ 路径 B 比 A 更容易被误判为「偶发」：用户上次用还是好的，这次打开就转圈。

### 路径 C（不同表现）：NAS 源开关被关掉

```
sourceVisibility.isVisible(NAS) == false
 ⇒ nasAlbumsVisible = false
 ⇒ albumLoadState = null
 ⇒ isAlbumsLoading = false          // 不显示骨架 —— 这一档是对的
 ⇒ 走 else 分支 ⇒ filteredAlbums.isEmpty() ⇒ EmptyHint(...)
 ⇒ 文案取决于 isConnected：
      · 仍连着服务器（只是关了源开关）⇒ isConnected = true ⇒ 「曲库为空」
      · 从未连上 / 已断开            ⇒ isConnected = false ⇒ 「未连接 + 连接服务器或使用本地音乐」
```

**这一档不卡，但文案误导**：用户明明只是不想用 NAS、只用网络音乐，却被说成「曲库为空」或「未连接」。这是**体验缺陷**而非阻塞缺陷，修复优先级低于 A/B，由 S4 一并处理。

### 路径 D（能力缺口）：即使状态正确，专辑列表也是空

这不是 bug，是**产品能力边界**，必须让用户看到而不是被骨架掩盖：

| 数据源 | 能否列出「专辑列表」 | 证据 |
|---|---|---|
| NAS（Jellyfin/Navidrome/Subsonic/道力域/飞牛） | ✅ 有 `getAlbums()` | `BackendAdapter.kt:114` |
| 本地（已下载/扫描） | ✅ 由 `MusicMerger.buildLocalAlbums` 从歌曲聚合 | `MainViewModel.kt:3033` |
| 百度网盘 | ✅ 由 `buildBaiduAlbums` 从索引聚合 | `MainViewModel.kt:3034` |
| **网络音乐（Meting / Netease / Jamendo）** | ❌ **没有** | `NetworkMusicService` 接口只有 `search` / `searchNativeFirst` / `searchByDirectory` / `findArtist` / `getArtistSongs` / `getPlaylist` / `resolvePlayUrl` / `resolveLyrics` / `resolveCoverUrl`，**无 `getAlbums`**（`NetworkMusicService.kt:31-134`）；`MetingApiService` 只实现 `type=` 的 search / url / lrc / playlist 四种（`MetingApiService.kt:331/545/602/668`）；`mergeAlbums` 只有三段（`MusicMerger.kt:33-48`） |

⭐ 因此 §六 的方案必须同时解决「状态收敛」和「空态语义」，只做前者等于把「一直转圈」换成「一直空白」。

---

## 四、「卡住这段时间在做什么」——逐项交代

用户问「这段时间在做什么」，答案分两个层面。

### 4.1 网络 / 数据层：什么都没做

| 可能的动作 | 实际状态 | 依据 |
|---|---|---|
| 请求 `getAlbums()` | ❌ 未发起 | `adapter == null`；且 `loadLibrary()` 根本没被调用 |
| 请求 `getSongs()` / 分页 | ❌ 未发起 | `loadAllSongsBackground()` 只在 `loadLibrary()` 内启动（`MainViewModel.kt:2205`） |
| 请求艺术家 / 流派 / 收藏 | ❌ 未发起 | 同样在 `loadLibrary()` 内（`2197-2201`） |
| 重试定时器 / 退避 | ❌ 不存在 | 全仓无「专辑加载失败自动重试」；`retry` 是闭包，只在 `Error` 态提供，且无人调用 |
| 网络重连 | ⚠️ **仅网络层恢复时会尝试，且与「从未配过 NAS」不同** | `onNetworkAvailable()` 会自动静默重连（最多 3 次，`reconnectAttempts < maxReconnectAttempts`，`MainViewModel.kt:3952-3953` / `3984-3988`）。但①`connectToSavedServer` 在 `baseUrl` 为空时早退（`ServerViewModel.kt:206-212`）⇒ **纯路径 A（从未配 NAS）不会重连**；②即使重连成功也走 `onConnected`（§2.3），重连失败/未配则回到骨架 |
| 合并数据 `updateMergedData()` | ⚠️ 可能被触发，但输入全是空 | 触发源：`readModel.snapshots` 变化（`MainViewModel.kt:5475-5480`）、本地扫描完成、网盘索引刷新。`nasAlbums` 传 `emptyList()`（`3019`） |
| 封面解析 `resolveAlbumCoversAsync` | ❌ 立即返回 | `pending` 过滤条件 `it.coverUrl == null`，而 `_mergedAlbums` 为空 ⇒ 无候选（`MainViewModel.kt:3160-3162`） |
| 歌曲分页 `visibleSongsPaging` | ⚠️ 可能重算，但 NAS 段为空 | `combine` 的 5 个上游（`MainViewModel.kt:647-684`），NAS 关/未连接时 `rawNasSongs = emptyList()` |

### 4.2 UI 层：唯一在动的是动画

| 动作 | 频率 | 代价 |
|---|---|---|
| `Modifier.shimmer()` 的 `animateFloat` | 1200ms 循环，无限 | 每帧触发一次 `Brush.linearGradient` 重建 → 12 张骨架卡 × 2 条文字条 = 36 个 Box 持续重绘 |
| `AlbumSkeletonGrid` 的 `LazyVerticalGrid` | 静态 12 项，`userScrollEnabled = false` | 不滚动，但仍在组合树内 |
| 骨架分支的外层 `Column` | 静态 | 无 |

> 📌 在电视盒子（低端 SoC）上，这个**永远不会停止的 shimmer** 是实打实的 CPU/GPU 占用与功耗；用户长时间停在曲库页会感觉「界面在空转」。这不是主诉，但属于同源副作用，修复后一并消失。

### 4.3 一句话概括

> **这是一个「责任真空」**：`_albums` 被设计成「原始库存流」（初值 `Loading`），但把 `Loading` 收敛到终态的责任只挂在 `loadLibrary()` 上；而 `loadLibrary()` 在「NAS 不可达」时**故意早退**（为了不清空库存）。两条设计意图各自合理，叠加起来就产生了「谁也不负责推进」的空档。UI 侧再用一个只判「源开关」的 gate 去读这个 `Loading`，就把空档显示成了「正在加载」。

---

## 五、影响面

| 维度 | 影响 |
|---|---|
| 用户可见 | 曲库「专辑」页完全不可用（连空态都看不到）；「播放全部」按钮也因此不显示（`playAllSongs` 依赖 `filteredAlbums`/`songs`，均为空） |
| 自救路径 | 唯一可行的是杀进程重启，但重启后仍复现（路径 A 是确定性复现） |
| 关联页面 | 「艺术家」页**不受影响**（有 `_artists` 兜底）；「歌曲」页受影响较小（`SongsTab` 走 `songsPaging`，空数组不阻塞） |
| 统计口径 | 首页「专辑 N」读 `_albums.dataOrNull()`（`MainViewModel.kt:436`），`Loading` ⇒ `null` ⇒ `emptyList()` ⇒ 显示 0。与「确实 0 张」无法区分 |
| 测试覆盖 | `AlbumsListFlowGateTest` T1 断言了「`nasAlbumsVisible` gate 必须存在」，但**没有断言「未连接时不能停留在骨架」** ⇒ 该缺陷落在门禁盲区（见 §九） |

---

## 六、修复方案

### 设计原则（先定边界）

1. ⛔ **不动「原始库存流不清空」契约**（方案 §3.0 / S2）：已成功加载的 `_albums` 不得因关源被清空。
2. ✅ 但必须区分「**从未加载过**」与「**曾经加载过**」：前者应落到 `Success(emptyList())`（终态、可展示空态），后者保持原值。
3. ✅ 状态收敛的责任必须**显式归属**：要么由 VM 提供幂等的 `ensureAlbumsLoaded()`，要么由 UI 的 gate 排除「不可能加载」的情形。**两者都做才闭环**（gate 负责「现在别显示骨架」，ensure 负责「该加载时去加载」）。
4. ⛔ 不新增网络请求：纯网络源没有专辑端点，不要为「让列表非空」去伪造数据。

---

### S1（P1）`_albums` 终态化：区分「从未加载」与「已加载」

> ⚠️ **优先级说明**：S1 的调用点都在 `loadLibrary()` 内部，而路径 A 下 `loadLibrary()` 不会被调用 ⇒ **S1 单独无法修复用户看到的现象**，它是 S2 的对偶补强（让状态真正落到终态，供首页统计与其它消费者使用）。若只做一处，**必须先做 S2**。

**落点**：`MainViewModel.kt:2154-2163`（`loadLibrary` 早退分支）、`2171`（无 adapter 分支复用）。

**改动**：新增一个私有收敛函数，只在**非 Success** 时写入 `Success(emptyList())`。

```kotlin
/**
 * 把「从未成功加载过」的 `_albums` 收敛到终态 `Success(emptyList())`。
 *
 * ⛔ **只在 `!is Success` 时写**：已成功加载的库存流不得因「关源 / 未连接」被清空
 *    （方案 §3.0 · S2 统计契约）。
 * ✅ 针对的是初始值 `UiState.Loading`（MainViewModel.kt:484）—— 它代表「还没开始」，
 *    不是「库存为 0」，UI 无法据此区分，必须由我们给出终态。
 */
private fun settleAlbumsIfNeverLoaded() {
    if (_albums.value !is UiState.Success) {
        _albums.value = UiState.Success(emptyList())
    }
}
```

`loadLibrary()` 早退分支改为：

```kotlin
if (!sourceVisibility.isVisible(MusicSourceType.NAS)) {
    AppLog.d("NASMusic", "loadLibrary: NAS 已关闭，跳过 NAS 拉取（保留本地/百度）")
    _isLibraryLoading.value = false
    settleAlbumsIfNeverLoaded()      // ← 新增
    updateMergedData()
    return
}
```

`adapter == null` 分支（`2169-2176`）把 `_albums.value = UiState.Success(emptyList())` 换成 `settleAlbumsIfNeverLoaded()`（语义等价，少一处重复）。

⚠️ **注意**：`_songs` 初值同为 `Loading`（`MainViewModel.kt:487`），但「歌曲」页读的是 `songsPaging`（初值空），不会卡骨架；本轮**不动 `_songs`**，避免扩大改动面。

---

### S2（P0）UI gate 增加「是否可能加载」

**落点**：`LibraryBranch.kt:71-73`。

**问题**：`albums.takeIf { nasAlbumsVisible }` 只判「开关」，不判「能不能连」。

**改动**：

```kotlin
val nasAlbumsVisible = viewModel.sourceVisibility.isVisible(MusicSourceType.NAS)
// v2.39.40 修复（本缺陷）：gate 必须同时判「源开关」与「连接可用性」。
// 只有开关时，NAS 默认开（AppPreferences.kt:211）+ 从未连接 ⇒ 初始 Loading 被当成
// 「正在加载」⇒ 永久骨架（本缺陷的 UI 侧成因）。
// ⚠️ 保留 isLoading：连接中要显示骨架，而不是闪一下「未连接」空态。
val canShowAlbumsSkeleton = nasAlbumsVisible && (isConnected || isLoading)
val albumLoadState = albums.takeIf { canShowAlbumsSkeleton }
val isAlbumsLoading = albumLoadState is UiState.Loading
val albumError = albumLoadState as? UiState.Error
```

`isConnected` 与 `isLoading` 都是 `LibraryBranch` 的入参（`LibraryBranch.kt:52-54`，由 `AppRoot.kt:353-359` 传入，来源 `serverVM.isConnected` / `_isLoading` 镜像）。

**效果矩阵**：

| NAS 开关 | 已连接 | 连接中 | S2 的 gate | 最终显示（含 `LibraryScreen` 的 `isLoading` 分支） |
|---|---|---|---|---|
| 开 | 是 | — | true | 骨架 / 数据 / 错误按原逻辑（**行为不变**） |
| 开 | 否 | 是 | true | 骨架（**正确**：确实在连） |
| 开 | 否 | 否 | false | 走空态（**修复**：不再永久骨架） |
| 关 | — | — | false | 走空态（**行为不变**） |

⚠️ **一个容易误判的细节**：`LibraryScreen` 的骨架条件（`LibraryScreen.kt:962-965`）是

```kotlin
} else if (isLoading ||                                    // ← 入参，实为 isLoading || isLibraryLoading
    (targetTab == LibraryTab.ALBUMS && isAlbumsLoading) ||
    (targetTab == LibraryTab.ARTISTS && isArtistsLoading)
) {
```

而 `LibraryBranch.kt:209` 传入的是 `isLoading = isLoading || isLibraryLoading`。所以**连接中 / 曲库加载中时，骨架由这第一个条件保证**，与 S2 的 gate 无关。⇒ S2 gate 里带 `|| isLoading` 是**双保险**（防止将来有人改这条传参），**不是** V5 唯一的保障。

因此验收 V5 时要看的是「**没有闪一下空态**」这个结果，而不是「gate 是否为 true」这个实现细节。

---

### S3（P1）ALBUMS Tab 激活时补一次幂等加载

**落点**：`LibraryScreen.kt:446-457`（`LaunchedEffect(activeTab)`）+ 新增 VM 方法。

**问题**：切到专辑页不触发任何加载，导致「状态一旦卡住就再也不会自愈」。

> ⚠️ **S3 是 S2 的兜底，不是替代**：`LaunchedEffect(activeTab)` 只在**首次组合**（或 `activeTab` 变化）时触发；若用户进曲库后一直停在专辑页，S3 不会重跑。缓解此问题的两条事实：① 每次从别的 Tab 切回专辑都会重新触发；② `activeTab` 由 `viewModel.libraryActiveTab`（`MainViewModel.kt:911-915`）持久化，离开曲库再回来仍是 ALBUMS ⇒ 会再次触发。但若卡住发生在「首次进入且 S2 因故未生效」，S3 也救不了 —— 因此 **S2 仍是唯一必需的 P0**。
>
> ✅ **S3 的额外价值**：它是路径 A 下唯一会让 S1 收敛函数真正执行的通道（`ensureAlbumsLoaded()` 内部调 `settleAlbumsIfNeverLoaded()`）。没做 S3 时，S1 只在「有人调 `loadLibrary()`」时生效 —— 而路径 A 下没人调。

```kotlin
LaunchedEffect(activeTab) {
    when (activeTab) {
        LibraryTab.ALBUMS -> onEnsureAlbumsLoaded()     // ← 新增
        LibraryTab.SONGS -> onLoadSongsFirstPage()
        LibraryTab.ARTISTS -> onLoadArtists()
        LibraryTab.YEARS -> onLoadYears()
        LibraryTab.RADIO -> onLoadRadioDefault()
        LibraryTab.DISCOVER -> onDiscoverEnsureLoaded()
        LibraryTab.SEARCH -> {}
        else -> {}
    }
}
```

⚠️ **这个回调需要两层透传**（与现有 `onLoadArtists` 完全同构，照抄即可）：

| 层 | 文件 | 改动 |
|---|---|---|
| ① 参数声明 | `LibraryScreen.kt:274` 附近 | 新增 `onEnsureAlbumsLoaded: () -> Unit = {},` |
| ② 分支注入 | `LibraryBranch.kt:258` 附近（`onLoadArtists = { viewModel.loadArtists() }` 旁） | 新增 `onEnsureAlbumsLoaded = { viewModel.ensureAlbumsLoaded() },` |

VM 侧（`MainViewModel.kt`，紧邻 `loadArtists()`）：

```kotlin
/**
 * ALBUMS Tab 首次激活时的幂等加载 / 收敛。
 *
 * 三个早退条件各自对应一类「不该发请求」：
 * 1. NAS 关 ⇒ 收敛终态，不发请求（§3.2.1 #1）；
 * 2. 未连接 ⇒ 收敛终态，不发请求（本缺陷路径 A）；
 * 3. 已有终态 / 请求在途 ⇒ 不重复拉（幂等）。
 */
fun ensureAlbumsLoaded() {
    if (!sourceVisibility.isVisible(MusicSourceType.NAS)) {
        settleAlbumsIfNeverLoaded()
        updateMergedData()
        return
    }
    if (backendRegistry.getAdapter() == null) {
        settleAlbumsIfNeverLoaded()
        updateMergedData()
        return
    }
    if (_albums.value is UiState.Loading && !_albumsRequesting.get()) {
        loadLibrary()
    }
}
```

#### ⛔ 为什么不能用 `_isLibraryLoading` 防重入（本节的关键坑）

初版方案曾写 `if (_albums is Loading && !_isLibraryLoading)`，**那是错的**：

```kotlin
// MainViewModel.kt:2205-2212
_songsPaging.value = SongsPagingState()
loadAllSongsBackground()
launch { loadRandomSongs(adapter) }

// 首页立即就绪——各数据源异步完成后自动更新 UI
_isLibraryLoading.value = false          // ← 派发完就置 false
```

`_isLibraryLoading` 的语义是「**已派发**」，不是「**在途**」（`LibraryBranch.kt:69` 的注释原文就是「`_isLibraryLoading` 只覆盖『派发异步』的瞬间，`getAlbums` 可能耗时数十秒」）。而 `adapter.getAlbums()` 在专辑协程里可能跑数十秒（`MainViewModel.kt:2183`）。两者叠加 ⇒ `_isLibraryLoading == false` 且 `_albums == Loading` ⇒ 每次切到专辑 Tab 都会**再发起一轮完整 `loadLibrary()`**（含 `getAlbums` + `loadAllSongsBackground` + 随机曲），在 3 万首的库上等于把 NAS 打满。

**必须用「专辑请求自身」的在途标志**：

```kotlin
/** 专辑请求是否在途。⛔ 不能用 `_isLibraryLoading`——它在派发后就置 false（见上）。 */
private val _albumsRequesting = java.util.concurrent.atomic.AtomicBoolean(false)
```

并在 `loadLibrary()` 的专辑协程边界维护它（与 S1 同一处改动）：

```kotlin
// 同步置位（在主线程派发前）⇒ 不会与主线程上的 ensureAlbumsLoaded 竞态
_albumsRequesting.set(true)
launch {
    try {
        AppLog.d("NASMusic", "loadLibrary: loading albums...")
        val loadedAlbums = adapter.getAlbums()
        _albums.value = UiState.Success(loadedAlbums)
        AppLog.d("NASMusic", "loadLibrary: ${loadedAlbums.size} albums loaded")
        loadHomeDashboard()
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        AppLog.e("NASMusic", "loadLibrary albums failed", e)
        _albums.value = UiState.Error(
            message = getApplication<Application>().getString(R.string.load_albums_error, e.message?.take(50)),
            retry = { loadLibrary() }
        )
    } finally {
        _albumsRequesting.set(false)     // ← 新增
    }
}
```

⚠️ `finally` 必须包住 `CancellationException`：`rethrowIfCancellation()` 会重新抛出，若不放在 `finally` 里清除，协程被取消（如切源、进程退出）后标志会永久为 `true`，`ensureAlbumsLoaded` 从此失效 —— 那会**复现同一类「责任真空」**，只是换了个闸门。

**幂等性**：`Success`/`Error` 直接早退，不重复打 NAS；`Loading` 仅在**确实没有在途请求**时才重新派发。

---

### S4（P1）空态文案区分「未连接 NAS」与「仅网络源」

**落点**：`BrowseComponents.kt:303-339`（`EmptyHint` 的 `when`）+ `LibraryScreen.kt:987-994`。

**问题**：路径 C 的用户（NAS 开关关掉、只用网络音乐）会看到「未连接 + 连接服务器或使用本地音乐」，与他们的意图不符。

建议给 `EmptyHint` 增加一个可选参数（默认值保持现有行为，避免影响其它 Tab）：

```kotlin
internal fun EmptyHint(
    isConnected: Boolean,
    tab: LibraryTab = LibraryTab.ALBUMS,
    errorText: String? = null,
    onRetry: (() -> Unit)? = null,
    errorTitleRes: Int = R.string.library_songs_load_failed,
    /** 仅网络音乐源可用（NAS 关 / 未配置）：文案改为「网络源不提供专辑视图」 */
    networkOnly: Boolean = false,
) {
    val hasError = !errorText.isNullOrBlank()
    val (icon, title, subtitle) = when {
        hasError -> Triple(Icons.Default.Warning, stringResource(errorTitleRes, errorText!!), "")
        networkOnly -> Triple(
            Icons.Default.Album,
            stringResource(R.string.library_albums_network_only_title),
            stringResource(R.string.library_albums_network_only_hint),
        )
        !isConnected -> Triple(Icons.Default.CloudOff, ...)
        ...
    }
```

新增两条字符串（`res/values/strings.xml`）：

```xml
<string name="library_albums_network_only_title">网络音乐源没有专辑视图</string>
<string name="library_albums_network_only_hint">请用顶部搜索框按专辑名查找，或连接 NAS / 使用本地音乐</string>
```

⚠️ 该文案涉及产品口径，**落地前需所有者确认**（是否要引导用户去搜索，还是引导去配 NAS）。

---

### S5（P2，需产品决策）让网络源也能产出「专辑」视图

三个可选方向，**均不建议直接做**，列出供决策：

| 方案 | 做法 | 代价 | 风险 |
|---|---|---|---|
| A. 搜索态合成 | 复用已有的 `search_album_` 合成逻辑（`LibraryScreen.kt:470-511`），但把触发条件从「有关键词」放宽到「NAS 不可用 + 有关键词」 | 小（逻辑已存在） | 无关键词时仍为空；用户会问「为什么不显示全部」 |
| B. 从已播放/收藏聚合 | 把 `_favoriteSongs` / `_recentSongs` / 已下载歌曲按 `album` 聚合 | 中 | 语义漂移：这不是「曲库专辑」，而是「我听过的」；且与 NAS 在时的口径不一致 |
| C. 明确不做 | 只做 S1~S4，把「网络源无专辑视图」写清 | 零 | 用户仍会觉得功能缺失，但预期被正确管理 |

**不建议**：给 `NetworkMusicService` 加 `getAlbums()`。Meting 协议**没有**「列出全部专辑」的端点（只有 `type=search|url|lrc|playlist`，见 `MetingApiService.kt:331/545/602/668`），加了这个接口也只能返回空或需要伪造数据。

---

### 修复优先级与依赖

```
S2（P0）──→ 用户可见主诉消失（不再永久骨架）
 │
 └─→ S3 保证「可自愈」（P1，切 Tab / 重进曲库时收敛状态）
      │
      ├─→ S1 让状态真正落到终态（P1，供统计与其它消费者；单独做无明显效果）
      └─→ S4 保证「空态不误导」（P1）
           └─→ S5 能力补全（P2，待决策）
```

> 关键依赖：**S2 是唯一能单独消除主诉的改动**。S1/S3/S4 都在它之上才有意义（S3 的 `ensureAlbumsLoaded()` 内部会调 S1 的收敛函数）。

---

## 七、验收清单

### 7.1 功能验收（真机 / 模拟器均可）

| # | 场景 | 预期 |
|---|---|---|
| V1 | 清空 NAS 配置（`baseUrl` 为空）+ 打开网络源 + 进专辑页 | **不出现骨架**；显示「网络音乐源没有专辑视图」空态（S4 前为「未连接」空态） |
| V2 | 有 NAS 配置但服务器关机 + 进专辑页 | 同上（路径 A） |
| V3 | 已连接 NAS + 进专辑页 | 正常显示专辑列表与「专辑 (N)」计数标题（**回归**：确认 S2 的 gate 没把正常路径挡掉） |
| V4 | 已连接 NAS + 在设置里「断开连接」+ 回专辑页 | 不出现永久骨架（路径 B） |
| V5 | 点「连接」后等待（连接中） | 显示骨架，**不能**闪一下「未连接」空态再跳回骨架（骨架主要由 `isLoading` 分支保证，见 §六 S2 的说明） |
| V6 | 连接失败（错误地址） | 显示「未连接」空态，而非骨架 |
| V7 | NAS 开关关掉 + 只用网络源 | 空态文案为「网络音乐源没有专辑视图」，不是「未连接」 |
| V8 | 有已下载歌曲 + NAS 不可用 | **显示本地专辑列表**（当前被骨架挡住，修复后应可见） |
| V9 | 在专辑页停留 5 分钟 | 骨架不再出现；若为空态则界面静止（无持续重绘） |
| V10 | 切到「歌曲」→「艺术家」→ 回「专辑」 | 状态保持，不重置为骨架 |

> V8 是**最有说服力的一条**：它证明问题不只是「没有数据」，而是「有数据也显示不出来」。

### 7.2 回归验收

| # | 项 | 方法 |
|---|---|---|
| R1 | NAS 正常时专辑加载不受影响 | V3 |
| R2 | 关源不清空已加载库存（S2 契约） | 连上 NAS → 加载完 → 关 NAS 开关 → 首页「专辑 N」仍为原值（`MainViewModel.kt:436` 读原始流） |
| R3 | `refreshLibrary()` 仍能刷新 | 错误态下点重试 → 重新请求 |
| R4 | 专辑详情页链路 | 点任一专辑卡 → 曲目正常（`collectAlbumSongsMultiSource`） |

### 7.3 门禁测试（建议新增）

`AlbumsListFlowGateTest` 现有 T1~T5 全部只断言「gate 存在」，未覆盖「未连接时不能停在骨架」。建议补 **T6**：

```kotlin
@Test
fun `T6 未连接 NAS 时不得停留在骨架（状态必须有终态）`() {
    val branch = flatten(mainSourceFile(libraryBranchPath))
    assertTrue(
        "T6：gate 只判源开关，未判连接可用性 ⇒ 未连接时会永久骨架",
        branch.contains("val canShowAlbumsSkeleton = nasAlbumsVisible && (isConnected || isLoading)")
    )
    val vm = flatten(mainSourceFile(mainViewModelPath))
    assertTrue(
        "T6：loadLibrary 的关源早退分支没有收敛 _albums 终态",
        vm.contains("settleAlbumsIfNeverLoaded()")
    )
    assertTrue(
        "T6：收敛函数必须只在非 Success 时写（否则清空已加载库存，破坏 S2 契约）",
        vm.contains("if (_albums.value !is UiState.Success) {")
    )
    // 重复发起护栏：⛔ 不能用 _isLibraryLoading（派发后即为 false），必须用专辑自身的在途标志
    assertTrue(
        "T6：ensureAlbumsLoaded 用 _isLibraryLoading 防重入 ⇒ getAlbums 期间每次切 Tab 都会重发一轮",
        !vm.contains("_albums.value is UiState.Loading && !_isLibraryLoading.value")
    )
    assertTrue(
        "T6：专辑在途标志缺失或未在 finally 中复位 ⇒ 取消后永久失效",
        vm.contains("_albumsRequesting.set(true)") && vm.contains("_albumsRequesting.set(false)")
    )
    // 负自检（与 T3/T4 同风格）：把连接判据抹掉后，护栏必须判红
    val mutated = branch.replace("isConnected || isLoading", "")
    assertTrue("T6 护栏失效：抹掉连接判据仍被判正", !mutated.contains("isConnected || isLoading"))
}
```

> ⚠️ `flatten()` 会把连续空白压成单空格（`AlbumsListFlowGateTest.kt:147`），因此断言里写的是**单行形态**的字面量；实际源码若跨行书写，断言会失败 —— 落地 S2 时请保持该表达式在同一行，或把断言改成 `contains("canShowAlbumsSkeleton = nasAlbumsVisible && (isConnected")` 之类的前缀匹配。

⚠️ T1 现有断言 `src.contains("val nasAlbumsVisible = viewModel.sourceVisibility.isVisible(MusicSourceType.NAS)")` 在 S2 改动后**仍然成立**（该行保留），无需调整；但 `val albumLoadState = albums.takeIf { nasAlbumsVisible }` 这行会变，需确认 T1 **没有**断言它的完整字面量（已核对：T1 只断言 `isAlbumsLoading` / `albumError` 两行，**不受影响**）。

---

## 八、风险与边界

| 风险 | 说明 | 缓解 |
|---|---|---|
| 误伤 S2 契约 | 若把 `settleAlbumsIfNeverLoaded()` 写成无条件赋值，会在关源时清空已加载库存，导致首页统计归零 | 函数内 `!is Success` 守卫 + R2 回归项 + T6 负自检 |
| 重复发起 `loadLibrary` | S3 若用 `_isLibraryLoading` 防重入，因它在派发后即置 false，`getAlbums` 数十秒内每次切 Tab 都会重发一轮 | 用专辑自身的 `_albumsRequesting` 在途标志；T6 显式断言「不得用 `_isLibraryLoading`」 |
| 在途标志泄漏 | 协程被取消（切源 / 退出）时若未清标志，`ensureAlbumsLoaded` 永久失效 | `finally` 复位；T6 断言 `set(true)` 与 `set(false)` 同时存在 |
| 连接中闪空态 | S2 的 gate 若漏掉 `isLoading`，点「连接」后会先闪一下「未连接」 | gate 必须含 `\|\| isLoading`；V5 专项验收 |
| 多源并存时的语义 | NAS 开 + 网络源开 + NAS 连不上：gate=false ⇒ 空态，但用户可能以为「网络源也该有专辑」 | S4 文案明确「网络源无专辑视图」；S5 待决策 |
| `onDisconnected` 的 Loading 语义 | `MainViewModel.kt:5495` 把 `_albums` 置回 `Loading` 是**有意**的（断开后统计归零），不应改成 `Success(emptyList())` —— 否则「断开」与「空库」不可区分 | 只靠 S2 的 gate 处理显示，不改写入点 |
| 与 K歌未提交改动冲突 | 工作区有 `MainViewModel.kt` 的 K歌背景轮播改动（`+48` 行） | 改动落点（`2154` / `2951` / 新增 `ensureAlbumsLoaded`）与 K歌区（`4537+`）不重叠，可安全并行 |

---

## 九、附：为什么现有测试没拦住

| 测试 | 覆盖了什么 | 漏了什么 |
|---|---|---|
| `AlbumsListFlowGateTest` T1 | `albums` 初值必须是 `Loading`；`nasAlbumsVisible` gate 必须存在 | **没断言**「未连接时 `albumLoadState` 必须为 null」 |
| `AlbumsListFlowGateTest` T2 | 骨架分支必须带 `isAlbumsLoading`；空态必须消费 `albumsErrorText` | **没断言**骨架分支的前置条件（即 gate 本身） |
| `SourceGatingGateTest` | 关源时各数据流不被清空 | 覆盖的是「关源」路径，**不覆盖「源开着但连不上」** |
| `_artists` 的兜底 | 无单测，靠注释 | 同构问题未推广到 `_albums` |

⭐ **根因之一是测试把「初值 = Loading」当成了正确契约**（T1 明确断言了它）。这个初值本身没错，错在缺少「终态收敛」的对偶断言。补 T6 时要把这一点写进断言注释，避免将来有人「为了过测试」把初值改回 `Success(emptyList())` —— 那会让「加载中」与「确实为空」彻底不可区分。

---

## 十、一句话总结

> 专辑页的「永久转圈」不是网络慢，也不是 NAS 坏了，而是 **`_albums` 的 `Loading` 初值没有任何人在「NAS 不可达」时负责收敛**，UI 又用「源开关」而非「连接可用性」去解读这个 `Loading`。修复的关键不是加超时，而是**给这个状态补上终态与责任人**；同时必须承认「网络音乐源没有专辑目录」这个能力边界，并把空态说清楚，否则修完只是把「转圈」换成「空白」。