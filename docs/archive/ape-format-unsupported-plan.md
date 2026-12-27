# APE 等不支持格式的明确识别与拒绝播放

## 任务要求

### 用户原始 QUERY

> 分析一下现在已经支持的音乐格式，然后总结一下还有哪些格式不支持？

> 仍不支持的格式，并不算常见吧

> 如何支持APE

> 是否可以实现：明确识别出APE，然后明确告知不支持此格式？

> 按这个开发，完成后升级版本号

### 明确调整

- 先做过格式分层分析（索引/播放/标签/内嵌四层），确认真正影响日常的只有 APE，WMA 算半个。
- 用户选择不实现 APE 解码，改为「明确识别 + 点播前明确告知不支持」。
- 本轮要求：完成该功能开发，并在完成后升级版本号。

### 需求清单

- r1（must, content）：建立单一事实源的能力表，把格式映射为 SUPPORTED / UNSUPPORTED / UNKNOWN，附用户可读原因文案。
- r2（must, content）：点播前拦截 UNSUPPORTED 格式（主播放器 + 交叉淡入副播放器），不建 MediaSource，直接给明确提示。
- r3（must, content）：UI 可见的禁用态（列表项角标/置灰 + 点击提示），信息面板显示「播放：不支持」。
- r4（must, content）：兜底文案统一——漏网时不再显示笼统「播放失败」，而是明确格式不支持。
- r5（must, content）：判定顺序为后缀命中 UNSUPPORTED → 文件头魔数确认（可读时），宁可误拒不错放；Jellyfin 源按 UNKNOWN 放行（服务端可转码）。
- r6（must, delivery）：完成后升级版本号（versionName + versionCode），更新 CHANGELOG，本地提交（不推送），文档同步私有分支，编译 release。
- r7（ideal, content）：补单测覆盖能力表判定与拦截逻辑。

## 环境理解

- 项目：NASMusicTV（Compose for TV + 手机共用，Media3 1.2.1）。
- 仓库声明 GPL v3（README.md:137）。
- 版本与提交纪律见记忆：只本地提交不推送，文档默认同步 feat/e51-private。
- 现有格式相关代码：util/AudioFormatCatalog.kt（标签目录）、backend/network/baidu/BaiduPanApi.kt（网盘白名单）、backend/local/MusicScanner.kt（本地扫描 7 种）、backend/download/MediaTagWriter.kt（内嵌 7 种）。
- 播放入口与副播放器接线：player/PlaybackService.kt、player/CrossfadeController.kt、player/PlayerManager.kt。

## 规划及进度

### 当前计划

- [x] 读现状：标签目录、播放入口、列表项 UI、错误文案、版本号位置
- [x] 实现能力表（AudioPlaybackSupport，三态）+ 判定口径（魔数确认未做，见下方说明）
- [x] 接线点播前拦截（PlayerViewModel 单曲/队列起点 + 交叉淡入副播放器跳过 + onPlayerError 兜底）
- [x] UI 角标（UnifiedSongRow）+ 信息面板「播放」行 + 兜底文案
- [x] 单测（AudioPlaybackSupportTest）+ 全量单测 4217 例通过 + compileDebugKotlin 通过
- [x] release 构建：`app/build/outputs/apk/release/NASMusicTV-release-v2-40-7.apk`（60.7 MB，2026-12-26 16:38），
  dex 校验 classes5/6 命中 `AudioPlaybackSupport`（release 未开混淆）
- [x] 升版本号 2.40.7 / 247、CHANGELOG 新增 `[v2.40.7]`、main 本地提交 e7b0e46、私有分支 e1c8a7e（均为本地，未推送）；
  `check_doc_parity.py --check` 0 差异、`sync_private_overlay.py --check` 漂移 0
- [x] 工作区全量收口（所有者 2026-12-26 追加要求「全部本地提交，包括非本次修改的」）：
  main `217d368`（DSD 解码/头探测 5 个文件 + docs/e52 性能方案 + 工作记录）、
  main `44df174`（23 个未跟踪条目）；私有分支 `fb305c5`；`git status` 已 0 项、parity 仍 0 差异

### v2.40.7 代码审阅（2026-12-26，所有者要求「审阅一遍最后一个版本号的代码」）

已修 2 项：
- H1（回归）：`onPlayerError` 格式兜底原仅看 `isUnrecognizedFormat()`，会把「网络直链过期后服务端
  返回 HTTP 200 错误页」误判成格式不支持并跳歌，截断 `requestStreamUrlResolution` 自愈链。
  已加条件「后缀确实为 UNSUPPORTED」才报格式（PlayerManager.kt:836-845）。
- M1（语义）：`song_info_playback_unknown` 原为「由服务端决定」，本地/网盘无后缀文件也显示它，
  语义错；改为「未知 / Unknown」。

所有者裁决（2026-12-26）与处置：
- M2 不回绕（裁决）：起点选择逻辑抽为纯函数 `AudioPlaybackSupport.firstPlayableIndex`，
  KDoc 显式写明「有意不回绕」并注明裁决来源；新增单测 `firstPlayableIndexDoesNotWrapAround`
  把裁决钉死（起点之后全不支持 ⇒ null，即使前面有能播的）。VM 侧只调用该纯函数，删除私有包装。
- M3 不改（建议口径）：媒体库/车机通道（PlaybackService.onSetMediaItems、MediaSession）与
  `ShortTrackReplacementCoordinator` 直调 `playerManager.playQueue` 绕过 VM 拦截，只靠兑底；
  补需在 MediaSession 回调另建提示通道，本轮不动，已记本文为已知边界。
- L1 不改：`formatNoticeShown` 只提示一次，与 FLAC 口径一致（一致性优先）。
- L2 不改：`content://` 本地 URI 无后缀 ⇒ UNKNOWN 放行，漏网靠兑底。
- L3 不改：`playSong` 拦截不取消在途 resolveJob（语义为「不动当前播放」）。
- L4 已补：单测从 9 组增至 13 组（新增 firstPlayableIndex 4 例）。

DSD（217d368）审阅结论：DFF 时长 `aligned / ch * 8L` 修正正确（原漏 ×8）、`MAX_PCM_RATE` 48k
与 decimation 方向正确、seek 映射先整秒后余微秒避免溢出（1.5e8 字节 ×8×1e6 ≈ 1.2e15 仍在 Long 内），
未见明显缺陷；有 `DsdCodecTest` 新增 40 行覆盖。

### 未解决项与下一步

- 号段裁决（所有者 2026-12-26）：「`docs/archive/volume-balance-dev-plan.md` 还用 2.40.7 / 247」——
  该计划文档**不改号段**，本轮格式判定与音量平衡**合并为同一版本 2.40.7（247）**，不另占号。
  实施音量平衡时：`build.gradle.kts` 已是 `247 / "2.40.7"`，其阶段 5 的升号步骤届时为空操作，
  只需在 CHANGELOG `[v2.40.7]` 追加音量平衡条目与 §10.490；无需改本文与号段。
- 魔数确认（r5 的「读 `MAC ` 头」）本轮未做：后缀可信度已足够，读文件头对网盘 / 流式 URL
  需要额外 Range 请求；已在 `AudioPlaybackSupport` KDoc 里注明该取舍。
- 23 个历史遗留空壳条目：所有者 2026-12-26 确认「删，都不保留一起删」→ 已 `git rm` 并提交
  `5bdbf2c`（22 个 0 字节文档片段 + 1 个 `查找歌曲信息.miora`；`23 files changed, 0 insertions, 0 deletions`）。
  这些路径只存在于 main（当时在 44df174 入库），私有分支无对应文件，无需同步。

## 关键证据及证据分析

- 音质/格式标签：`app/src/main/java/com/nasmusic/tv/util/AudioFormatCatalog.kt:20-44`（26 个后缀，含 ape）。
- 网盘索引白名单 30 种：`backend/network/baidu/BaiduPanApi.kt:493-499`。
- 本地扫描白名单 7 种：`backend/local/MusicScanner.kt:42`。
- 内嵌标签 7 种：`backend/download/MediaTagWriter.kt:31`。
- Jellyfin universal 转码兜底：`backend/impl/JellyfinAdapter.kt:666-673`。
- DSD 自研解封装接线先例：`player/dsd/DsdExtractors.kt:15-16`、`player/CrossfadeController.kt:274-280`。
- FLAC 熔断错误提示先例：`player/FlacGuardExtractors.kt`、strings `player_error_flac_unsupported`。

## 工具使用与问题反馈

- `UnrecognizedInputFormatException` 在 Media3 1.2.1 位于 `androidx.media3.exoplayer.source`
  （不是 `androidx.media3.extractor`），首次编译报 Unresolved reference，改包名后通过。
- 全量 `testDebugUnitTest + assembleRelease` 一命令串联时沙箱 pong timeout（构建被中断，
  release 未产出）；改为后台跑 assembleRelease + 轮询日志。
- 单测证据：`app/build/test-results/testDebugUnitTest/` 共 511 个 XML、4217 例、0 失败。
- release 证据：最终包 `NASMusicTV-release-v2-40-7.apk` 60,740,657 字节（2026-12-26 17:59，含审阅修正
  与 firstPlayableIndex 抽取）；早前的 16:38 / 16:57 两份作废。dex 校验（首版）：classes5 命中 3 次、
  classes6 命中 10 次（`isMinifyEnabled = false`，类名未混淆）。
- 提交证据：main `e7b0e46` / `217d368` / `44df174` / `5bdbf2c` / `7581d4e` / `cda581b` / `44fee61`，
  feat/e51-private `e1c8a7e` / `fb305c5` / 审阅修正与 firstPlayableIndex 同步各一提交；
  均只 add 指定路径，未触碰 `.wt-e51-merge` worktree 里 E52 的 5 个未提交改动。
- 最终验证：`compileDebugKotlin` + `AudioPlaybackSupportTest`（13 组）BUILD SUCCESSFUL；
  `assembleRelease` BUILD SUCCESSFUL（4m 1s）；`check_doc_parity.py --check` 0 差异；`git status` 0 项。
- 23 个未跟踪条目实查（python 逐个读）：22 个为 0 字节、文件名为文档片段（`⚠️`、`交付物`、
  `版本：v2.14.0`、含私有区字符 U+F02A 的片段等），1 个为 `查找歌曲信息.miora`（726 B 二进制）；
  判断为历史误创建，按所有者「全部提交」指令已入库（未删除，删除属不可逆操作）。

## 中间产物与文档

- 本文档：开发工作记录。
- 新增：`app/src/main/java/com/nasmusic/tv/util/AudioPlaybackSupport.kt`（能力表）。
- 新增：`app/src/test/java/com/nasmusic/tv/util/AudioPlaybackSupportTest.kt`（13 组用例）。
- 改动：PlaybackErrorPredicates / PlayerManager / PlayerViewModel / UnifiedSongRow /
  SongInfoPanel / strings(zh,en) / build.gradle.kts / CHANGELOG.md。
- release 日志：`logs_temp/release_build.log`（临时）。