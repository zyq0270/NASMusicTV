# K歌页面背景图扩展（艺人图片轮播）开发文档

> **状态**：v1.0 / 2026-12-03 / ⚠️ **本轮只编制文档，未改任何源码、未升版本号、未编译、未提交**。
> **基线**：`main` 分支，v2.39.38（`versionCode = 223`，`app/build.gradle.kts:263-265`）。
> **定位**：回答五个问题——① 现状为什么单调；② 有哪些接口能拿到「当前歌手」的更多图片；③ 合唱/多艺人怎么合并；④ 没有专用接口时的替代路径；⑤ 给出可执行的方案设计。
> **口径**：文中「已有」= 当前代码里确实存在的实现（附文件+行号）；「待新增」= 建议中的设计，**尚未落地**。
> **关联**：现状背景实现 `ui/components/KaraokePlaybackScreen.kt:307-337`；候选封面统一入口 `ui/viewmodel/MainViewModel.kt:4497-4538`；艺人封面解析器 `backend/local/ArtistCoverResolver.kt`；多艺人拆分 `util/ArtistSplitter.kt`。

---

## 〇、结论摘要（先看这段）

| # | 问题 | 结论 |
|---|---|---|
| 1 | K歌背景为什么单调 | 背景只取 `coverCandidates.firstOrNull()` 一张图（`KaraokePlaybackScreen.kt:308`），虽然有候选列表但**从不轮播**；候选本身也基本只有「歌曲封面 / 专辑封面 / 艺人封面」三类，且全来自同一首歌。 |
| 2 | 有没有接口拿艺人更多图片 | **有，而且大部分不用引新依赖**：Jellyfin `/Items/{artistId}/Images` 可列出 Primary/Backdrop/Thumb/Logo/Banner/Art/Disc 多张；Subsonic/Navidrome `getArtist` 返回 `artistImageUrl` + `album[].coverArt`，`getArtistInfo2` 返回大/中/小图；外部源里 Deezer（免密钥）、网易云（`img1v1Url` + 歌手专辑）、TheAudioDB（`strArtistFanart1~4` 等多图）都能补。现有代码只取了其中**一张**。 |
| 3 | 合唱多艺人怎么办 | 复用 `ArtistSplitter.split()` 拆名 → `normalizeKey()` 去重 → 每个艺人各取一组图 → **按艺人交错轮播**（A1,B1,C1,A2,B2,C2），当前歌曲封面固定排第 0 位；每人限量、总量限量，跳过「群星 / Various Artists」这类集合名。 |
| 4 | 没有专用接口时怎么办 | 四条替代路径：① 从已缓存的全曲库按艺人取**其他歌曲/专辑封面**（零网络、最稳）；② 后端歌手的专辑列表 → `getCoverArt` / Jellyfin 专辑图；③ 网易 `type=100` 搜索结果里已返回但**被丢弃**的 `img1v1Url`；④ MV 搜索缩略图作弱补充。详见 §七。 |
| 5 | 本轮范围 | 仅本文档；代码改动按 §十三 分阶段另行排期。 |

⭐ **推荐路线**：**先做「自有媒体库多图」**（Jellyfin / Subsonic-Navidrome + 本地曲库兜底），这是零新增外部依赖、授权最干净、弱网最稳的一档；外部源（Deezer / 网易 / TheAudioDB）作为**可选开关的第二档**，默认关闭或仅对网络歌曲启用。

---

## 一、现状代码事实（证据基线）

### 1.1 K歌页面与背景

- 主 Composable：`app/src/main/java/com/nasmusic/tv/ui/components/KaraokePlaybackScreen.kt:97-161`，参数含 `coverCandidates: List<String>`、`coverFilterEnabled`、`coverFilterBlurRadius`、`progressMs: State<Long>`。
- 背景代码（`KaraokePlaybackScreen.kt:307-337`）：

```kotlin
val bgUrl = coverCandidates.firstOrNull() ?: currentSong?.coverUrl   // L308：只取第一张
if (bgUrl != null) {
    val painter = rememberAsyncImagePainter(model = bgUrl)            // L310：Coil
    Image(painter = painter, contentScale = ContentScale.Crop,        // L311-314
        modifier = Modifier.fillMaxSize().then(
            if (coverFilterEnabled && coverFilterBlurRadius > 0f)
                Modifier.blur(coverFilterBlurRadius.dp) else Modifier  // L318-319
        ))
}
Box(Modifier.fillMaxSize().background(                                // L325-337
    Brush.verticalGradient(colors = listOf(0xCC0C1222, 0x990C1222, 0xCC0C1222))))
```

- 调用链：`AppRoot.kt:300-302` 生成 `coverCandidates` → `branches/NowPlayingBranch.kt:41/116` 透传 → `ui/screens/NowPlayingScreen.kt:211-254` 的 `showKaraoke` 分支 → `KaraokePlaybackScreen`。`showKaraoke` 来自 `VocalSeparationViewModel.kt:263-275`（`enterKaraoke()` / `exitKaraoke()`）。
- **关键事实**：候选是 `List`，但 UI 只读 `firstOrNull()`，没有 `LaunchedEffect` 定时切换、没有索引状态 ⇒ 需求 1 的根因。

### 1.2 歌曲 / 艺人数据模型

| 模型 | 位置 | 与取图有关的字段 |
|---|---|---|
| `Song` | `data/model/Song.kt:15-55` | `artist: String`（**单个字符串**，多艺人靠分隔符）、`artistId: String?`（**单个**，非列表）、`album`、`albumId`、`coverUrl`、`isNetworkSong`、`networkSource`、`networkId` |
| `Artist` | `data/model/Artist.kt:6-12` | `id`、`name`、`coverUrl`（**单张**）、`albumCount`、`songCount` |
| `NetworkArtistInfo` | `backend/network/NetworkArtistTypes.kt:11-15` | `id`、`name`、`songCount`（**无图片字段**） |

- 多艺人解析：`util/ArtistSplitter.kt` — 分隔符表在 `L40-49`（`feat.` / `ft.` / `with` / `&` / `、` / `×` / `,` / `+` / `vs` 等），`split()` 在 `L130-148`，`normalizeKey()`（NFKC + 去不可见字符 + 小写）在 `L60-76`，`isMultiArtist` / `containsArtist` 在 `L153/L161`。
- ⛔ 全仓**没有** `artistIds` 复数列表字段，也**没有** Song 级 `parentId`（已检索 `artistIds|artist_id_list|artistIdList`、`parentId`）。合唱场景只能从 `artist` 字符串拆。

### 1.3 已有取图能力（「已有」部分）

| 位置 | 能力 | 现状 |
|---|---|---|
| `MainViewModel.kt:4497-4538` `getCoverCandidates(song)` | 已下载曲取内嵌封面/旁路 `.jpg`；网络曲取 `song.coverUrl` + `_networkCoverUrl`；NAS 曲取 `adapter.getCoverUrlCandidates(song)` | 统一入口已存在，**可直接作为新背景列表的第一批候选** |
| `JellyfinAdapter.kt:306-355` `getArtists()` | 请求 `/Artists/AlbumArtists?Fields=ImageTags`，读 `ImageTags.Primary` → `buildCoverUrl(id, tag)`，否则读 `BackdropImageTags[0]` → `/Items/{id}/Images/Backdrop/0` | 只读了 Primary + **第一张** Backdrop；`Thumb/Logo/Banner/Art/Disc` 和后续 Backdrop 全丢 |
| `JellyfinAdapter.kt:686-698` `getCoverUrlCandidates(song)` | 歌曲图 → 专辑图 → 艺术家图 | 三张，均为**该首歌所在实体**，不是艺人其他作品 |
| `SubsonicAdapter.kt:270-305` `getArtists()` | `getArtists` 解析艺术家，封面用 `buildCoverUrl(id)` | 响应中的 `artistImageUrl`、`coverArt` 未解析 |
| `SubsonicAdapter.kt:307-347` `getArtistSongs()` | 调 `getArtist` 后**只用 `album[].id`** 去拉歌曲，再 `search3` 补漏 | `album[].coverArt`、`artist.artistImageUrl` 均未使用 ⇒ **已有响应里就有多张图，只是没解析** |
| `ArtistCoverResolver.kt:21-43,75-80` | 单艺人封面链：网易 `type=100` `img1v1Url` → 酷狗歌手头像 → iTunes → 该艺人第一首有封面歌曲 | 每人**只取一张**；并发 5 + 150ms 错峰 + 单源 8 次熔断（`L56-63,118-145`）；`resolveCovers` 只处理 `coverUrl == null` 的艺人 |
| `NeteaseOpenApi.kt:64-69,257-271` `findArtist/parseArtists` | `POST /api/search/get type=100` 已接通，2.5s 超时（`L41,48-53`） | `parseArtists` **只读 id/name/musicSize，丢掉了 `img1v1Url`** |
| `NeteaseOpenApi.kt:78-89` `artistSongs()` | `GET /api/v1/artist/songs` 全量分页，`toSong()` 读 `album.picUrl`（`L159-180`） | 可拿来批量取该艺人专辑封面，目前只用于「不可播曲目打标」 |
| `MetingApiService.kt:625-637` | `resolveCoverUrl = null`；`searchCoverUrl(title, artist)` 取搜索首条封面 | 按歌取图，不按艺人 |
| `JamendoService.kt:120-121` / `BilibiliMvService.kt` | 封面解析恒 null / 只有 `searchMv`、`resolveMv` | 无艺人图端点 |

### 1.4 图片加载与可复用组件

- **Coil 2.5.0**（`app/build.gradle.kts:440`），无 Glide。全局 `ImageLoader` 在 `NasMusicApp.kt:1001-1020`：内存缓存 25%、磁盘 `cacheDir/image_cache` 上限 100 MB（受 `cacheCover` 开关控制）、`.crossfade(true)`；开关变化时重建并 `shutdown()` 旧 loader（`L487-499`）。
- `CoverCarousel.kt:37-124`：**现成的轮播组件**——`delay(10_000L)` 切下一张（`L76-84`），播放时轮播/暂停定格，`key(effectiveUrl)` + `AsyncImage`，失败时 `fallbackOffset++` 跳下一候选，全失败显示音符占位（`L48-52,95-124`）。⚠️ 它的 `contentScale` 默认 `Fit`，K歌背景需要 `Crop`，需参数化或复制一份背景专用版本。
- `CoverImage.kt:37-71`（统一封面组件）、`CoverPaletteProvider.kt:19-59`（`LruCache(64)` + Palette 取色）、`player/CoilBitmapLoader.kt:23-84`（Media3 锁屏封面）可供参考。
- 照片墙 `visualizer/photo/PhotoWallController.kt:118+` 与 `transitions/` 目录是 **OpenGL 渲染**，K歌页是 Compose，**不能直接复用**，只能借鉴其转场时长/参数思路。

---

## 二、目标与非目标

### 2.1 目标

- G1：K歌页背景从「1 张」变成「一组」，播放中自动轮播，暂停时定格。
- G2：图片类型覆盖**当前歌曲封面、同歌手其他歌曲/专辑封面、艺人头像/艺人照、艺人 Backdrop**。
- G3：合唱时所有署名艺人都有曝光机会，不被第一艺人独占。
- G4：全部来源失败时**无缝退回现状单图**，不出现黑屏/占位闪烁。
- G5：可配置、可关闭；弱网与第三方限流不影响歌曲播放与歌词渲染。

### 2.2 非目标

- ❌ 不改歌词/渲染/播放器逻辑，不碰 E51/E52/街机等可视化主题。
- ❌ 不在本轮写代码、不升版本号、不出包、不碰 Git 提交/标签/Release。
- ❌ 不下载并分发第三方图片到 APK 内；不引入需要付费/审核的密钥。
- ❌ 不把「相似艺人」图片当成本艺人图片（Last.fm / Deezer related 只作可选扩展，且需明确标注）。
- ❌ 不操作电视设备（`192.168.0.114:5555`），取证只用手机或所有者本人。

---

## 三、API 调研总表

> 说明：以下为公开文档/实测资料汇总，⭐ 为本方案选定路径。所有外部接口的可用性与条款**以开发时复测为准**。

| 来源 | 接口 / 字段 | 鉴权 | 能拿到的图片 | 限制与风险 | 结论 |
|---|---|---|---|---|---|
| **Jellyfin** | `GET /Items/{artistId}/Images` → `ImageInfo[]{ImageType,ImageIndex,ImageTag,Path,BlurHash,Width,Height}`；`GET /Items/{id}/Images/{type}/{index}`；`/Artists/AlbumArtists?Fields=ImageTags`；`/Artists/{name}/Images/{type}` | `api_key`（图片路由本身可无 token，但项目统一带） | 艺人 Primary / Backdrop(多张，按 index) / Thumb / Logo / Banner / Art / Disc；支持 `maxWidth,maxHeight,quality=90,tag,format` | 取决于用户媒体库是否刮削了多图；无图时 404 | ⭐ **主源 1** |
| **Subsonic / Navidrome** | `getArtist` → `artistImageUrl`、`coverArt`（`ar-...`）、`album[].coverArt`（`al-...`）；`getArtistInfo2` → `smallImageUrl/mediumImageUrl/largeImageUrl`、`similarArtist[]`；`getCoverArt?id=&size=512` | 常规 Subsonic 参数（`u/p/v/c/f=json`） | 艺人图 + **该艺人全部专辑封面**（数量最多、最贴合「其他歌曲封面」） | `artistImageUrl` / `largeImageUrl` 常是外部 Last.fm 链接，可能失效；`getArtistInfo2` 依赖服务端 Last.fm 配置 | ⭐ **主源 2**（专辑封面尤其有价值） |
| **网易云音乐** | `POST /api/search/get` `type=100` → `result.artists[].img1v1Url`；`GET /api/artist/albums/{id}` → `hotAlbums[].picUrl`；`GET /api/v1/artist/songs` → `songs[].album.picUrl` | 免密钥，需 `Referer: https://music.163.com/` + 桌面 UA | 艺人头像 + 大量专辑封面 | **非官方接口，随时可能下线**；项目已有 2.5s 超时与熔断经验 | ⭐ **次选**：`img1v1Url` 已请求但被丢弃，扩展成本极低 |
| **Deezer Public API** | `GET /search/artist?q=` → id；`GET /artist/{id}` → `picture_small/medium/big/xl`（最高 **1000×1000**）；`GET /artist/{id}/albums` → `cover_xl` | **免密钥**（公开目录数据） | 欧美艺人照质量高 + 专辑封面 | 约 50 req/5s/IP；华语覆盖一般；无 CORS（Android 原生不受影响） | ⭐ **次选**：最省事的免密钥外部源 |
| **TheAudioDB** | `GET /api/v1/json/{key}/search.php?s=`；`artist.php?i=` | URL 内 key（共享测试 key `2`） | `strArtistThumb`、`strArtistFanart` + `Fanart2/3/4`、`strArtistBanner`、`strArtistCutout`、`strArtistClearart`、`strArtistWideThumb` —— **单艺人最多 8 张不同图** | 共享 key 限流且稳定性有争议（第三方监测曾报不可用）；欧美覆盖好、华语一般 | 🔶 **可选开关**：图最丰富，但不做硬依赖 |
| **Last.fm** | `GET /2.0/?method=artist.getinfo&artist=&api_key=&format=json` | 需 API key | `image[small/medium/large]`（文档示例 50/85/160，榜单接口可见 500）；`similar.artist[].image` | 分辨率低、需申请 key、限流错误码 29；相似艺人≠本艺人 | 🔶 兜底（且不取相似艺人图） |
| **Fanart.tv** | music artist API：`artistthumb` / `musicbackground` / `hdmusiclogo` / `albumcover` | 需 API key（申请审核） | 高质量艺人图 + 横幅背景 | 依赖 MusicBrainz ID；密钥审批周期长 | ❌ 本期不接 |
| **Cover Art Archive / MusicBrainz** | `GET /release-group/{mbid}/front-1200`、`/release/{mbid}/front-1200` | 免密钥（MusicBrainz 需 1 req/s + UA） | 仅专辑封面，**无艺人照** | 元数据许可≠图像许可，需逐图核对 | 🔶 仅作专辑封面兜底 |
| **iTunes Search** | `search?term=&entity=musicArtist`、`lookup?id=` | 免密钥 | `artworkUrl100` → 替换 `100x100` 为 `600x600` | 项目注释已实测：`musicArtist` 结果常**没有** `artworkUrl100`，华语命中低 | ❌ 保持现状，不扩展 |
| **Meting / Jamendo / B站MV** | Meting 只有 `type=search/url/lrc/playlist`；Jamendo `resolveCoverUrl = null`；MV 只有 `searchMv/resolveMv` | — | 搜索首条封面 / MV 缩略图 | 按歌而非按艺人，相关性弱 | 🔶 最后兜底（§七.4） |

### 3.1 选型建议（分档）

```
档 A（默认开，零外部依赖）
  Jellyfin / Subsonic-Navidrome 后端多图 + 本地曲库同艺人其他封面
档 B（设置项开启；网络歌曲可默认开）
  Deezer → 网易云（img1v1Url + 歌手专辑）
档 C（显式开启，实验性）
  TheAudioDB（多 fanart）/ Last.fm（低清兜底）
档 D（不接）
  Fanart.tv、Cover Art Archive 作为主源、相似艺人图
```

---

## 四、分层取图策略（按后端来源）

### 4.1 NAS / 本地曲库歌曲

1. **第 0 位固定**：`getCoverCandidates(song)` 的第一张（现状行为不变）。
2. **后端艺人实体多图**：
   - Jellyfin：`song.artistId` → `GET /Items/{id}/Images` 枚举全部 `ImageInfo`；按 `Primary > Backdrop > Thumb > Art > Banner > Logo > Disc` 排序，同一类型按 `ImageIndex` 升序。URL 带 `maxWidth=1280&quality=90&tag=<ImageTag>`（tag 是内容哈希，带 tag 的 URL 可长缓存）。
   - Subsonic/Navidrome：`getArtist?id=` 取 `artistImageUrl`、`coverArt`；`album[].coverArt` → `getCoverArt&id=&size=512`；`getArtistInfo2` 取 `largeImageUrl`（先判可达性，外链失效即跳过）。
3. **同艺人其他作品封面**（本地零网络）：见 §七.1。
4. **档 B/C 外部补充**：仅当上面不足 `N` 张时按需拉取。

### 4.2 网络歌曲（Meting / 网易源 / Jamendo）

1. 第 0 位：`song.coverUrl` / `_networkCoverUrl`（现状）。
2. `song.artistId` 存在（网易源常带）：走网易 `img1v1Url` + `/api/artist/albums/{id}`。
3. 无 artistId：用 `ArtistSplitter` 拆出的名字走 `findArtist(name)`（已有），拿到 id 后再取图；**必须校验名字匹配**（`matchKey`），避免同名歌手错配。
4. Deezer `search/artist?q=` 作为华语/欧美互补；命中后 `picture_xl` + `artist/{id}/albums` 的 `cover_xl`。
5. Jamendo / MV 缩略图仅作最后兜底。

### 4.3 统一降级链

```
同一首歌的候选图（必成功，否则保持现状）
  → 后端艺人图
  → 本地曲库同艺人其他封面
  → 外部源艺人照
  → 外部源专辑封面
  → 候选图不足 2 张时：退化为现状单图（不轮播）
```

⚠️ **禁止**把 `404` / 空数组当成「无艺术家」而抛错打断 K歌页（项目在 `getArtists()` 里已踩过这个坑，`JellyfinAdapter.kt:320-326` 有明确注释）。取图失败一律 `null` + 日志，静默跳过。

---

## 五、数据模型与接口设计（待新增，仅为方案）

### 5.1 新增模型

```kotlin
enum class BackdropSource {
    SONG_COVER,            // 当前歌曲：内嵌/旁路/网络图（必留）
    LIBRARY_ARTIST_PRIMARY,
    LIBRARY_ARTIST_BACKDROP,
    LIBRARY_ALBUM_COVER,   // 同艺人其他专辑（自有库）
    NETEASE_ARTIST_IMAGE,
    NETEASE_ALBUM_COVER,
    DEEZER_ARTIST_IMAGE,
    DEEZER_ALBUM_COVER,
    AUDIODB_FANART,
    LASTFM_IMAGE,
    MV_THUMBNAIL
}

data class KaraokeBackdrop(
    val url: String,
    val source: BackdropSource,
    val artistKey: String,      // ArtistSplitter.normalizeKey(艺人原名)，空串=当前歌曲图
    val artistName: String,
    val caption: String? = null,// 专辑名 / "艺人照" / "背景"，可用于未来角标
    val priority: Int,          // 数值越小越靠前
)
```

> ⛔ **不修改 `Song` / `Artist` / `NetworkArtistInfo` 的现有字段语义**；`artist` 仍是字符串，`artistId` 仍是单个。新模型独立存在，避免影响 PinyinSearchGateTest 等既有搜索/排序门禁。

### 5.2 Provider 接口（手工 DI，沿用 `NasMusicApp` 现有装配方式）

```kotlin
interface KaraokeBackdropProvider {
    val source: BackdropSource
    suspend fun collect(
        song: Song,
        artists: List<String>,       // 已 split + 去重
        maxPerArtist: Int
    ): List<KaraokeBackdrop>
}
```

- `LibraryBackdropProvider`（Jellyfin / Subsonic-Navidrome）：从 `backendRegistry.getAdapter()` 取当前后端，**不新开 HTTP 客户端**。
- `LocalSongCoverProvider`：复用 `MainViewModel` 已加载的全量歌曲列表或预构建索引。
- `NeteaseBackdropProvider`：复用 `NeteaseOpenApi` 的 `client` / 超时 / UA / Referer 口径。
- `DeezerBackdropProvider` / `AudioDbBackdropProvider` / `LastFmBackdropProvider`：独立轻量客户端，带 2.5s 超时；走档 B/C 开关。

### 5.3 聚合与状态流

```kotlin
// Repository
suspend fun collect(song: Song): List<KaraokeBackdrop>

// ViewModel（建议挂在 VocalSeparationViewModel 或独立小 VM）
private val _backdrops = MutableStateFlow<KaraokeBackdropUiState>(KaraokeBackdropUiState())
val backdrops: StateFlow<KaraokeBackdropUiState> = _backdrops.asStateFlow()
fun onEnterKaraoke(song: Song)   // 启动加载，记录 song.id
fun onExitKaraoke()              // 取消协程、清索引
fun nextBackdrop()               // 手动切（可选）
```

- 加载时机：`enterKaraoke()` 之后；歌曲切换时按 `song.id` 失效重建。
- 组合：先同步拿当前歌曲候选（**零延迟显示**），再异步补其他来源；每来一批就更新列表，不阻塞歌词。
- ⚠️ 遵循项目既有约束：**进度按 `State<T>` 下沉叶子，父级只传不读 `.value`**（见 `KaraokePlaybackScreen` 的 `progressMs` 用法）；新索引状态同理只交给背景子组件。

---

## 六、多艺人合并与轮播调度（需求 3）

### 6.1 拆名与归一化

```kotlin
val names = ArtistSplitter.split(song.artist)
    .map { it.trim() }
    .filter { it.isNotBlank() }
    .filterNot { it in SET_ARTIST_NAMES }        // 群星 / Various Artists / 合辑 等
    .distinctBy { ArtistSplitter.normalizeKey(it) }
```

- `ArtistSplitter` 已处理 `feat. / ft. / with / & / 、 / × / + / vs` 等分隔符（`L40-49`），⛔ 不要另写一套正则。
- 归一化 key 用于去重与跨源匹配（`normalizeKey` 做 NFKC + 去不可见字符 + 小写，`L60-76`）。
- `song.artistId` 只代表**其中一位**艺人（通常是主艺人），不能代表全体；对拆分出的其他名字必须按名再查。

### 6.2 交错合并（避免第一艺人独占）

```
输入：A=[A1,A2,A3], B=[B1,B2], C=[C1]
输出：[SONG_COVER, A1, B1, C1, A2, B2, A3]
```

规则：
- R1：当前歌曲封面永远第 0 位（用户点歌的语境不能丢）。
- R2：按轮次 round-robin 取，每位每轮贡献 1 张。
- R3：`maxPerArtist = 4`（可配），`totalMax = 12`（可配）——避免 20 位合唱时背景变成走马灯。
- R4：同 URL 去重（含 query 中 tag 归一化后比较）；同艺人同类图只留前 2 张，避免清一色同一张专辑。
- R5：多艺人时**优先不同来源交错**（艺人照 / 专辑封面穿插），比「先 4 张头像再 4 张专辑」观感更好。
- R6：某艺人全部来源 0 命中 ⇒ 静默跳过，不影响其他艺人。

### 6.3 轮播时序

- 间隔沿用 `CoverCarousel.kt:76-84` 的 **10 秒**（建议做成设置项 6/10/15 秒）。
- 播放时轮播、暂停定格（与 `CoverCarousel` 一致）；进入 K歌页后第一张立即显示，不先 delay。
- 失败跳下一张沿用 `CoverCarousel` 的 `fallbackOffset` 思路；全失败回第 0 位（当前歌曲封面）。
- 切歌时重置 index = 0；切后台/`onStop` 暂停定时器。

---

## 七、没有专用接口时的替代办法（需求 4）

### 7.1 从自有曲库「按艺人取其他封面」——最稳的一条

- 已有 `ArtistCoverResolver.kt:225-235` 的 `buildSongCoverIndex(allSongs)`：`normalizeKey(artistName) → 第一首有封面歌曲的 coverUrl`，但**只留第一首**。
- 扩展为 `buildBackdropIndex(allSongs) : Map<String, List<BackdropCandidate>>`，每人保留最多 8 张**不同 albumId / 不同 URL** 的封面；构建一次 O(songs)，查询 O(1)，不产生任何网络请求。
- 优点：版权最干净（用户自己的库）、弱网可用、不需要新权限、不受第三方限流影响。
- 注意：合唱歌曲的 `artist` 字符串要用 `ArtistSplitter.split()` 后**逐个 key 入索引**，否则合唱曲无法贡献给每位艺人（现状 `buildSongCoverIndex` 直接用整串做 key，多艺人名会漏匹配）。

### 7.2 后端「专辑图」当作艺人图

- Subsonic/Navidrome：`getArtist` 的响应里 `album[]` 自带 `coverArt`（`al-...`），`getCoverArt` 直接取 512px；当前 `SubsonicAdapter.kt:313-323` **只读了 album.id**，这段响应属于「已经拉下来但没用」的免费数据。
- Jellyfin：先用 `/Items?Artists=<name>&IncludeItemTypes=Audio` 或 `ArtistIds=<id>` 取该艺人曲目，再对 distinct `AlbumId` 取 `/Items/{albumId}/Images/Primary?maxWidth=1280`（`getCoverUrlCandidates` 已有同形 URL）。
- 这是「其他歌曲封面」需求最直接的满足方式，且全部来自用户自己的媒体服务器。

### 7.3 把已请求但丢弃的字段捡回来

- 网易 `type=100` 搜索响应含 `artists[].img1v1Url`（`ArtistCoverResolver.kt:315-340` 已在解析它）；`NeteaseOpenApi.parseArtists`（`L257-271`）却只读 id/name/musicSize。给 `NetworkArtistInfo` 加可空图片字段并补解析，**零新增请求**即可多一个艺人头像来源。
- 酷狗 `data.info[].img / singer_img` 同理（`ArtistCoverResolver.kt:353-385`），可作为华语艺人第二头像源。
- iTunes `artworkUrl100`（`L245-310`）保留现状，不扩容。

### 7.4 MV 缩略图 / 搜索封面（弱补充）

- `BilibiliMvService.searchMv(title, artist)` 返回的 MV 封面与艺人强相关，但属于「某首歌的 MV 画面」而非艺人照，观感可能突兀；建议只放在降级链末端，且显示 `caption = "MV"`。
- `MetingApiService.searchCoverUrl(title, artist)` 可给同艺人不同歌曲取封面，但需先有歌曲名列表（可由 §7.1 索引提供）。

### 7.5 其他思路（记录了但本期不做）

| 思路 | 评价 |
|---|---|
| 从音频标签读 `TPE1/TPE2` + APIC 批量建索引 | 已在本地曲库路径覆盖；扩展标签字段收益有限 |
| 扫描媒体目录 `artist.jpg` / `fanart.jpg` / `folder.jpg` | Jellyfin/Navidrome 刮削时通常已处理；自建扫描需文件权限，TV 端成本高于收益 |
| 用户手动指定背景目录 | 交互与设置成本高，留作后续 |
| 服务端代理缓存第三方图片 | 项目无后端，且会引入新的授权/运维责任，不做 |

---

## 八、UI 与交互设计（待新增）

- **组件**：新增 K歌背景专用组件（如 `KaraokeBackdropImage`），内部管理 index/定时/失败跳转；⛔ 不直接复用 `CoverCarousel` 的 `Fit` 默认（`CoverCarousel.kt:37-45`），K歌背景必须 `ContentScale.Crop` 且保持现有 blur + 暗色渐变遮罩（`KaraokePlaybackScreen.kt:314-337`）。
- **转场**：沿用全局 Coil `.crossfade(true)`（`NasMusicApp.kt:1019`）；若观感不足，可再评估 Compose 层淡入淡出，⛔ 不引入 OpenGL 照片墙转场（载体不同）。
- **文字可读性**：所有图片一律叠现有暗色渐变；艺人照偏亮时需额外下沉亮度，避免压住歌词。
- **设置项**（建议新增键，默认值保守）：

| 键 | 默认 | 说明 |
|---|---|---|
| `karaoke.backdrop.enabled` | `true`（仅档 A） | 总开关；关闭=完全保持现状单图 |
| `karaoke.backdrop.externalSources` | `false` | 档 B/C 外部源总开关 |
| `karaoke.backdrop.intervalMs` | `10000` | 轮播间隔 |
| `karaoke.backdrop.maxPerArtist` | `4` | 每位艺人上限 |
| `karaoke.backdrop.blurRadius` | 复用 `coverFilterBlurRadius` | 不新造重复配置 |

- **遥控器**：⛔ 不抢占现有按键映射；任何手动切换/设置入口都要与 `KaraokePlaybackScreen` 现有按键处理核对后再定，本轮只记录为待决项（§12 R6）。
- **无障碍**：背景 `contentDescription` 用 `"${artistName} - ${caption}"`；轮播不触发 TalkBack 频繁播报（背景标记为空或 `clearAndSetSemantics` 视现有规范而定）。

---

## 九、缓存、性能与弱网

| 项 | 方案 | 依据 / 风险 |
|---|---|---|
| 图片内存/磁盘 | 复用全局 `ImageLoader`（内存 25%、磁盘 100 MB、`cacheCover` 开关） | `NasMusicApp.kt:1001-1020`；⛔ 不另建 loader，避免双缓存互相挤占 |
| URL 缓存键 | 用**最终 URL**做 key；Jellyfin 带 `tag`、Subsonic 用 `coverArt` id，天然不可变 | Jellyfin tag 是内容哈希，带 tag 可长缓存；去掉 tag 会导致反复重抓 |
| 列表缓存 | `LruCache<String, List<KaraokeBackdrop>>(32)`，key = `song.id + artistKeys + 配置版本` | 切歌来回切时避免重复聚合；歌曲库更新时失效 |
| 请求节流 | 档 B/C 沿用 `MAX_CONCURRENT=5` + `delay(index % 5 * 150ms)` + 单源连续 8 次无命中熔断 | `ArtistCoverResolver.kt:56-63,118-145` 已是成熟口径 |
| 超时 | 外部源 2.5s connect/read | `NeteaseOpenApi.kt:41,48-53` |
| 图片尺寸 | Jellyfin `maxWidth=1280&quality=90`；Subsonic `size=512` 起；Deezer `picture_xl`；避免 4K 原图 | TV 1920×1080，且背景会被模糊，超大图纯属浪费 |
| 生命周期 | 只在 `showKaraoke == true` 时加载与计时；`exitKaraoke()` 取消协程与定时器 | `VocalSeparationViewModel.kt:267-295` 已有进入/退出钩子 |
| 模糊开销 | `Modifier.blur` 在目标 Android 5.1 电视上需实测；若掉帧，优先降半径或改预模糊，⛔ 不要先上多重叠加渲染 | 现状已启用 blur（`KaraokePlaybackScreen.kt:318-319`），属于既有风险而非新增 |
| 并发边界 | Provider 全部 `suspend` + `Dispatchers.IO`，结果回主线程只更新 State | 与项目现有 coroutine 口径一致 |

---

## 十、合规与隐私

- **自有媒体库图片**（档 A）：来自用户自己的 Jellyfin/Navidrome，风险最低，作为默认路径。
- **第三方图片**（档 B/C）：均是**运行时热链**，不打包、不落私有目录、不随 APK 或 Git 分发；仅走 Coil 缓存（用户可关闭）。
- **开关与默认**：外部源默认关闭；开启时在设置里明确写清「图片来自第三方服务，可能受其条款约束」。
- **请求礼貌**：带可识别 UA / Referer，遵守限流，不并发轰炸；单一来源连续失败即熔断，避免给公共端点造成压力。
- **不抓取社交平台人物照片**，不使用需要登录态或绕过权限的接口。
- **发布边界**：含 E51/E52 上游衍生源码的 `feat/e51-private` 分支永不 push/tag/release；含第三方图片的包同理只本机使用。若将来公开发布，需逐源复核服务条款与图像权利后再决定默认开关。

---

## 十一、测试与门禁（待开发时补）

### 11.1 新增单测（全部离线 fixture，⛔ 不打网络）

沿用项目既有做法：解析器写成 `internal` 纯函数，单测直打 fixture（参照 `NeteaseOpenApi.kt:125-296` 的注释与实现）。

| 测试类（建议） | 覆盖点 |
|---|---|
| `KaraokeBackdropMergeTest` | 交错顺序 A1,B1,C1,A2…；每人上限；总量上限；URL 去重；当前歌曲图固定第 0 位 |
| `KaraokeArtistKeyTest` | `ArtistSplitter.split` + `normalizeKey` 去重；合唱名 → 多 key；跳过群星；同名不同艺人隔离 |
| `KaraokeBackdropParsingTest` | Jellyfin `ImageInfo[]` 多类型/多 index；Subsonic `artistImageUrl` + `album[].coverArt`；网易 `img1v1Url`；Deezer `picture_xl`；TheAudioDB `strArtistFanart1~4` |
| `KaraokeBackdropFallbackTest` | 所有 provider 返回空 → 只剩歌曲封面（单图，不轮播）；单个 provider 抛错不影响其他来源；404 不打断页面 |

### 11.2 回归与既有门禁

- ⛔ **不改** `VisualizerThemeTest` 的 26+/25+/26+ 基数与 `ArtistCoverResolver` 既有优先级语义；本需求不碰可视化主题。
- ⛔ 不改 `FxCoverageScanTest` 扫描根；若后续改动触及 `VisualizerRendererFactory.kt`，必须跑 `sync_private_overlay.py` + `--check`。
- 编译验证：`./gradlew.bat test` + `assembleRelease -Plofi.city=true`（本机私有口径，包不可公开发布）。
- 全绿基线：`main` 311 类 / 3043 例；出现 `BUILD FAILED` 先看名单有无**新增**判回归。
- 真机取证：只用手机 `91846823`；电视画面/帧率由所有者本人确认。

---

## 十二、风险与待决问题

| # | 风险 / 问题 | 影响 | 处理建议 |
|---|---|---|---|
| R1 | 用户媒体库本身没刮削多图 | 档 A 退化成单图，需求看似「没生效」 | 明确降级链文案；靠档 B 补齐；设置页说明「取决于媒体库整理程度」 |
| R2 | 网易/酷狗非官方接口下线 | 档 B 部分失效 | 已有 2.5s 超时 + 熔断；按源隔离，失败只跳过该源 |
| R3 | Deezer / TheAudioDB 华语覆盖低、图不对人 | 出现错图/无关图 | 名字强匹配（`ArtistSplitter.matchKey`）；低置信候选直接丢弃；档 C 默认关 |
| R4 | 第三方 CDN 图片失效或被墙 | 背景闪一下或空白 | Coil `onError` 跳下一候选；全失败回当前封面；预取只做 1~2 张 |
| R5 | 合唱拆分误伤（艺人名里含 `&` 等） | 多拆出假艺人、请求放大 | 只用 `ArtistSplitter`；单曲最多取 3 个艺人；总请求上限 |
| R6 | 遥控器按键与现有映射冲突 | 手动切背景不可用或抢占歌词操作 | 本轮不定；开发前逐键核对 `KaraokePlaybackScreen` 现有处理，再决定加不加 |
| R7 | `Modifier.blur` 在 Android 5.1 电视掉帧 | 歌词滚动卡顿 | 现状已有 blur；新增轮播后必须实测；必要时降半径/预模糊 |
| R8 | 图片版权与条款随服务变更 | 合规风险 | 外部源默认关、只热链不分发；公开发布前复核 |

**待所有者裁决**：① 外部源默认开还是默认关（建议关）；② 是否接受引入 Deezer 作为唯一新增外部客户端；③ 轮播间隔默认值（建议 10s）；④ 是否需要「手动切背景」按键（R6）。

---

## 十三、里程碑与验收

| 阶段 | 内容 | 产出 | 依赖决策 |
|---|---|---|---|
| Phase 0（本轮） | 文档评审、确认 §12 四项裁决 | 本文档 | — |
| Phase 1（最小可用） | 档 A：Jellyfin/Subsonic 后端多图 + 本地同艺人封面索引 + 背景轮播组件 + 交错合并 + 降级 | 可编译版本、单测、开关 `karaoke.backdrop.enabled` | R1/R7 |
| Phase 2（扩展） | 档 B：网易 `img1v1Url` 捡回 + 歌手专辑封面；Deezer 客户端 | 单测 + 设置页开关 | R2/R3 |
| Phase 3（体验） | 档 C 可选源、手动切换、转场与性能实测 | 完整体验 | R6/R8 |

### 验收标准（AC）

- AC1：进入 K歌页立即显示当前歌曲封面（与现状逐像素一致），随后按间隔切换。
- AC2：暂停时背景定格；恢复播放从定格处继续计时。
- AC3：一首有 3 位署名艺人的歌，轮播序列中每位艺人至少有 1 张图（若该艺人可取到图）；顺序符合 §6.2 交错规则。
- AC4：所有外部源禁用且媒体库无多图时，行为与现状完全一致（单图、无轮播、无额外请求）。
- AC5：任一 provider 超时/404/抛错，不产生崩溃、不阻塞歌词、不出现空白背景。
- AC6：切歌后索引归零，旧歌的异步结果不会写回新歌背景（用 `song.id` 校验）。
- AC7：单测全绿、既有门禁无新增红项；`BUILD FAILED` 名单与基线一致。
- AC8：外部源开关关闭时，网络抓包无第三方图片域名请求（隐私与合规验证）。

---

## 十四、附录：证据索引与接口样例

### 14.1 代码证据索引

| 主题 | 路径:行号 |
|---|---|
| K歌背景实现 | `app/src/main/java/com/nasmusic/tv/ui/components/KaraokePlaybackScreen.kt:97-161,307-337` |
| 候选封面入口 | `app/src/main/java/com/nasmusic/tv/ui/viewmodel/MainViewModel.kt:4497-4538` |
| 歌曲/艺人模型 | `app/src/main/java/com/nasmusic/tv/data/model/Song.kt:15-55`；`data/model/Artist.kt:6-12`；`backend/network/NetworkArtistTypes.kt:11-15` |
| 多艺人拆分 | `app/src/main/java/com/nasmusic/tv/util/ArtistSplitter.kt:40-49,60-76,130-148,153-177` |
| 艺人封面解析链 | `app/src/main/java/com/nasmusic/tv/backend/local/ArtistCoverResolver.kt:21-43,75-80,91-173,225-235,245-385` |
| Jellyfin 取图 | `app/src/main/java/com/nasmusic/tv/backend/impl/JellyfinAdapter.kt:306-355,667-698,1192` |
| Subsonic 取图 | `app/src/main/java/com/nasmusic/tv/backend/impl/SubsonicAdapter.kt:270-347,469,948-951` |
| 网易原生接口 | `app/src/main/java/com/nasmusic/tv/backend/network/netease/NeteaseOpenApi.kt:41-89,159-180,257-271` |
| Coil 全局配置 | `app/src/main/java/com/nasmusic/tv/NasMusicApp.kt:85,487-499,1001-1020` |
| 现成轮播 | `app/src/main/java/com/nasmusic/tv/ui/components/CoverCarousel.kt:37-124` |
| K歌进入/退出 | `app/src/main/java/com/nasmusic/tv/ui/viewmodel/VocalSeparationViewModel.kt:263-295` |

### 14.2 接口样例

**Jellyfin（艺人图片清单）**

```http
GET /Items/{artistId}/Images?api_key=...
→ [
    {"ImageType":"Primary","ImageIndex":0,"ImageTag":"ceec...","Width":800,"Height":800},
    {"ImageType":"Backdrop","ImageIndex":0,"ImageTag":"b2c3...","Width":1920,"Height":1080},
    {"ImageType":"Backdrop","ImageIndex":1,"ImageTag":"d4e5...","Width":1920,"Height":1080}
  ]

GET /Items/{artistId}/Images/Backdrop/1?maxWidth=1280&quality=90&tag=d4e5...&api_key=...
```

**Subsonic / Navidrome**

```http
GET /rest/getArtist.view?id={artistId}&u=..&p=..&v=1.16.1&c=NASMusicTV&f=json
→ artist: {
    "id":"37ec...", "name":"...",
    "coverArt":"ar-37ec..._0",
    "artistImageUrl":"https://...",
    "album":[{"id":"200000002","coverArt":"al-200000002", ...}]
  }

GET /rest/getArtistInfo2.view?id={artistId}&... →
  { "smallImageUrl":"...", "mediumImageUrl":"...", "largeImageUrl":"...", "musicBrainzId":"..." }

GET /rest/getCoverArt.view?id=al-200000002&size=512&...
```

**网易云（已有请求，字段被丢弃）**

```http
POST /api/search/get   s=<艺人>&type=100&offset=0&limit=10
→ result.artists[0].img1v1Url     // ArtistCoverResolver 已用；NeteaseOpenApi.parseArtists 未用
GET  /api/artist/albums/{id}?offset=0&limit=10
→ hotAlbums[].picUrl              // 同一艺人的多张专辑封面
```

**Deezer（免密钥）**

```http
GET /search/artist?q=<name>   → data[0].id
GET /artist/{id}              → picture_xl (1000×1000)
GET /artist/{id}/albums       → data[].cover_xl
```

**TheAudioDB（可选）**

```http
GET /api/v1/json/{key}/search.php?s=<name>
→ artists[0].strArtistThumb / strArtistFanart / strArtistFanart2..4 /
          strArtistBanner / strArtistCutout / strArtistWideThumb / strMusicBrainzID
```

### 14.3 口径提醒

- ⛔ 本文件是**方案**，不是排期承诺；除本文件外本轮没有任何代码变化。
- ⛔ 后续实施时若改动 K歌页源码，按项目规则补齐单测并跑全量 `test`；若改动私有分支 E51/E52 源码，必须跑 `sync_private_overlay.py` + `--check`。
- ⛔ 外部接口字段以**开发当天实测**为准；本文记录的是 2026-12-03 的公开资料与代码事实，不保证第三方长期稳定。
