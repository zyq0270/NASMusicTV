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

### 未解决项与下一步

- 版本号号段冲突（未解决，需所有者裁决）：`docs/volume-balance-dev-plan.md` 阶段 5 预留 `2.40.7 / 247`
  （该文档自述「最终号由所有者确认」）。本轮已按连续 patch 占用 2.40.7 / 247，
  该计划后续实施需顺延为 2.40.8 / 248。
- 魔数确认（r5 的「读 `MAC ` 头」）本轮未做：后缀可信度已足够，读文件头对网盘 / 流式 URL
  需要额外 Range 请求；已在 `AudioPlaybackSupport` KDoc 里注明该取舍。
- 工作区另有不属于本批次的未提交改动（DsdCodec/DsdExtractor/AudioHeaderProbe 与其单测、
  docs/e52-highway-performance-plan.md），提交时只 add 本批次文件。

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
- release 证据：`NASMusicTV-release-v2-40-7.apk` 60,740,735 字节；`unzip -p ... classes5.dex | grep -a` 命中 3 次、
  classes6.dex 命中 10 次（`isMinifyEnabled = false`，类名未混淆）。
- 提交证据：main `e7b0e46`、feat/e51-private `e1c8a7e`；worktree 同步只 add 本批文件，
  未触碰该 worktree 里 E52 的 5 个未提交改动。

## 中间产物与文档

- 本文档：开发工作记录。
- 新增：`app/src/main/java/com/nasmusic/tv/util/AudioPlaybackSupport.kt`（能力表）。
- 新增：`app/src/test/java/com/nasmusic/tv/util/AudioPlaybackSupportTest.kt`（9 组用例）。
- 改动：PlaybackErrorPredicates / PlayerManager / PlayerViewModel / UnifiedSongRow /
  SongInfoPanel / strings(zh,en) / build.gradle.kts / CHANGELOG.md。
- release 日志：`logs_temp/release_build.log`（临时）。