# docs/archive — 已完成文档归档

> **归档日期**：2026-09-20（三轮）
> **归档依据**：见 `AGENTS.md` → Conventions → *Doc lifecycle* 与
> `docs/technical-overview.md` §10.166–§10.167。
>
> 本目录存放**已完成使命**的文档：功能已发布、审查已闭环、方案已实施、方案已废弃。
> 它们**不再维护**，保留在此仅作历史追溯与决策依据。

## ⛔ 三条判定原则（都不是「是否被引用」）

**原则 1 — 文档自身的「状态」标记会过期，以 `CHANGELOG.md` / `technical-overview.md` / 所有者结论为准。**
标记只说明「文档没回填」，不说明「功能没做」。第三轮的 10 篇**全部**自称
「待评审 / 可开发状态 / 方案提案 / Phase 7 未开始」，实际都已落地 —— 这是本仓库最密集的一次反例。

**原则 2 — 「被源码 / `AGENTS.md` 引用」不是归档障碍。**
移动时会在同一次操作里改写**全部**引用（含 `app/src/**` 的 KDoc、`AGENTS.md`、
`CHANGELOG.md`、跨文档链接），路径依然有效，**不会断链**。把「被引用」当否决
会白留一堆已完成的文档 —— 这正是第二轮归档（6 个文档、57 处引用）纠正的错误。

**原则 3 — 方案「永久无法实现 / 主动放弃」同样可归档。**
归档不等于「成功」：目标已失效的方案留着只会持续误导（看着像「还能做」）。
判据是**所有者已明确结论**，例如：
- 阿里云盘 —— 官方已关闭第三方应用访问，**永久不可实现**；
- `network-music-upgrade-plan`（对接 Go Music API）—— 无公开 API 端点、必须自行部署，**主动放弃**。

> 反例边界：只是「暂时没排期」的**在办**方案不适用本条，仍留 `docs/` 根。

---

## 第一轮（41 个）

### 代码审查 / 快照（10）

| 文档 | 判定依据 |
|---|---|
| `code-review-2026-06-26.md` | 审查报告；问题已处理（v2.4.2 修复 9 项，其余已评估） |
| `code-review-2026-06-30.md` | 审查报告；结论已并入后续优化方案 |
| `code-review-2026-09-03.md` + `.docx` | 审查报告；问题已修复并记录于 `technical-overview.md` §10.14x |
| `code-review-2026-09-07.md` | 离线下载功能审查报告；结论已落地 |
| `code-review-2026-09-16.md` + `.html` | 审查报告；问题已修复 |
| `code-review-2026-12-01.md` | 增量审查报告（v2.39.32~v2.39.35，8 提交）；6 条修复已实施并记录于 `technical-overview.md` §10.432 |
| `code-review-deferred-analysis-2026-09-04.md` + `.docx` | 复审暂缓项分析；三项均已处理 |
| `codebase-architecture.html` | 架构快照，一次性产物 |
| `lyrics-stage-plan.md` | E53「歌词舞台」**定稿**（2026-11-07 所有者定稿）⇒ 方案文档不再维护；实现与验证记录见 `technical-overview.md` §10.282（主节）、§10.344（点阵扫光与合批）、§10.346（换行推进改由歌词时间线驱动）；逐行移植说明与 5 个子模式的算法细节保留在本文件内 |

### 已落地的功能方案（23）

| 文档 | 判定依据（CHANGELOG / 源码） |
|---|---|
| `lx-music-source-plan.md` | 洛雪音源已在 CHANGELOG v2.39.8 记录（`backend/network/lx/**` 已存在）；⚠️ **未决项：真机 T1 ④ / T17 / T19 未执行**（2026-10-28 电视离线），见 §10.276 第八节 |
| `pinyin-search-plan.md` | 拼音搜索已实现（v2.25.7） |
| `subsonic-support-plan.md` | `SubsonicAdapter.kt` / `SubsonicRestClient.kt` 已存在 |
| `daoliyu-feiniu-backend-plan.md` | `DaoliyuAdapter.kt` / `FeiniuAdapter.kt` / `FeiniuUrl.kt` 已存在 |
| `radio-and-jamendo-source-plan.md` | 电台 + Jamendo 音源已在 CHANGELOG 记录 |
| `local-music-feature-plan.md` | 本地音乐已在 CHANGELOG 记录 |
| `optimization-plan-lyrics-cover.md` | 逐字歌词 / 封面轮播已在 CHANGELOG 记录 |
| `library-ui-optimization-plan.md` | 专辑 / 艺术家页面 UI 已在 CHANGELOG 记录 |
| `歌曲离线下载与本地存储管理开发方案.md` + `.docx` | 离线下载已在 CHANGELOG 记录 |
| `K歌开发方案.md` | `KaraokePlaybackScreen.kt` / `KaraokeLyricsView.kt` 已存在 |
| `network-music-tab-plan.md` | 网络音乐顶级 Tab 已在 CHANGELOG 记录 |
| `network-music-feature-proposal.md` | 网络搜索歌曲已在 CHANGELOG 记录 |
| `music-api-solution.md` | 免费音乐 API → Meting 层已落地 |
| `multi-bitrate-playback-download-plan.md` | 网络音乐多码率已在 CHANGELOG 记录 |
| `network-music-failover-plan.md` | 播放失败多级降级已在 CHANGELOG 记录 ⚠️ 文档原写「尚未开发」= 过期标记 |
| `backend-api-version-display-plan.md` | 关于页「API 版本号」展示区已在 CHANGELOG 记录 |
| `remote-control-design.md` | 手机点歌 / 队列编辑已在 CHANGELOG 记录 ⚠️ 文档原写「待开发」= 过期标记 |
| `vocal-removal-approach-c-ai.md` | AI 人声分离（Demucs）已落地 |
| `vocal-separation-pitch-speed-plan.md` | K 歌页面变速控制已在 CHANGELOG 记录 |
| `nas-music-tv-v2.6-feature-proposal-from-mineradio.md` | v2.6.0 已于 2026-07-03 发布 |
| `codebase-optimization-plan.md` | 文档自述 v1.2 已实施 |
| `github-actions-android-ci-cd.md` | CI/CD 已落地（见 `AGENTS.md`） |

### 其他一次性产物（4）

| 文档 | 判定依据 |
|---|---|
| `regression-test.md` | 回归测试清单；被 `CHANGELOG.md` / `technical-overview.md` 引作历史依据 |
| `v2.7.0-feature-test.md` | v2.7.0 功能测试计划，该版本早已发布 |
| `roadmap.md` | 2026-07-01 待办清单，11 项完成 10 项 |
| `百度网盘音乐播放开发方案-评审意见.md` | 评审意见 15 项已全部回填至方案 v2 |

### 对外文章 → `docs/articles/`（5）

`zhihu-introduction.md`、`zhihu-introduction-v2.16.md`、`zhihu-article-v2.18-to-v2.22.md`、
`zhihu-article-2026-09-v2.22-to-v2.32.md` + `.html`

---

## 第二轮（6 个）—— 纠正「被引用即否决」的过度保守

这 6 个都**被源码 KDoc 或 `AGENTS.md` 引用**，第一轮被误判为「不可归档」。
移动时同步改写了 **57 处引用 / 41 个文件**（其中 30+ 是源码），死链 0 新增。

| 文档 | 判定依据 | 被谁引用（已改写） |
|---|---|---|
| `phone-portrait-ui-plan.md` | 竖屏适配已实施（v2.36.0） | `strings.xml`、`UiModeTest.kt` 等 |
| `playlist-import-feature-plan.md` | 歌单导入已落地（§10.161 二维码 + URL 远程上传） | `backend/playlist/*.kt` 等 20+ 处 |
| `feiniu-backend-improvement-plan.md` | 飞牛后端已落地 | `FeiniuAdapter.kt`、`FeiniuUrl.kt`、`AGENTS.md` |
| `mv-karaoke-feature-proposal.md` | MV / K 歌已落地 | `backend/network/mv/*.kt`、`MvPlaybackScreen.kt` 等 |
| `phone-support-plan.md` | 电视 + 手机双端支持已落地 | `AGENTS.md` |
| `催眠频谱效果开发方案.md` | 催眠可视化已落地（CHANGELOG「新增催眠 E25」） | `FormulaLayout.kt` |

### 第四轮 — E47「雪松」可视化（2026-10-14，已验证帧率 100+，release v2.38.11）

| 文档 | 判定依据 | 被谁引用（已改写） | 挂起决策 |
|---|---|---|---|
| `e47-snow-cedar-plan.md` + `.html` | K1–K7 闭合；v2.38.11 release APK（24.46 MB，V2 CN=NASMusicTV）；真机帧率 50–80→100+；`postFx` 形制修正已归档至 `§10.233` | `SnowCedarRenderer.kt`（KDoc）、`SnowCedarParams.kt`、`technical-overview.md` §10.233、`MoonlitAudioTest.kt`（`vignetteOverride` 白名单） | ⛔ K8 真机验收（创维 API 22）仍待所有者执行：树下/同线判读、铺屏降档、`drawBitmapMesh` 首次上机未确认 |

---

## 第三轮（13 个）—— 所有者确认：状态标记全部过期

这 13 个（12 篇 md + 1 个 docx 对照件）中的前 11 个是我第二轮**判定为「未落地」而保留**的，
所有者随后逐条确认**全部已完成或已放弃**；后 2 个是我第二轮判为「活文档」而保留的，
所有者确认**开发工作早已完成**。判定依据从「CHANGELOG 交叉验证」升级为
**所有者结论**（CHANGELOG 只覆盖一部分，方案变更类确实查不到）。

| 文档 | 文档自称状态 | 实际结论 | 所有者依据 |
|---|---|---|---|
| `aliyundrive-support-plan.md` | 「规划中，遭遇硬阻塞，需决策」 | ❌ **永久无法实现** | 阿里云盘已确认不支持其他应用访问 |
| `百度网盘音乐播放开发方案.md` | 「开发进行中（Phase 7 未开始）」 | ✅ 已完成 | 已完成 |
| `android-auto-plan.md` | 「阶段 1 已实施；阶段 2/3/4 未实施」 | ✅ 已开发完成 | 已完成，无实机无法测试；📌 **2026-11-11 所有者裁决「DHU / 真车端到端验收不做了，定稿」** ⇒ 该验收动作**取消**（⛔ ≠ 验收通过；车机端从未验过，作为既有限制长期存在） |
| `music-visualizer-dev-plan.md`（+ `.docx`） | 「v6.0（**可开发状态**）」 | ✅ 已开发完成 | 效果库已开发完成 |
| `unified-source-architecture.md` | （无状态标记） | ✅ 已开发完成 | 已开发完成 |
| `audition-lyrics-solution.md` | （无状态标记） | ✅ 已完成（**方案变更**） | 后续方案已完成 |
| `metadata-search-service-solution.md` | （无状态标记） | ✅ 已完成（**方案变更**） | 后续方案已完成 |
| `network-music-upgrade-plan.md` | 「方案提案」 | ❌ **主动放弃** | Go Music API 无公开端点，须自部署 |
| `feature-dev-plan-2026-09.md` | 「待所有者评审」 | ✅ 已开发完成 | 已开发完成 |
| `phone-media-display-plan.md` | 「方案设计（**待评审**）」 | ✅ 已开发完成 | 已开发完成 |
| `codebase-refactoring-plan-2026-09.md` | 「v1.6，含**待所有者决策项**」 | ✅ 已重构完成 | 早已重构完成 |
| `vocal-removal-approach-b-dsp.md` | 「已实施（v3.2 已按实测调优）」 | ✅ 已开发完成 | 已开发完成 |

> ⚠️ **`codebase-refactoring-plan-2026-09.md` 归档时仍含 2 项未闭环的所有者决策项**，
> 归档表示「不再作为在办方案维护」，**不等于这 2 项已决定不做**：
> - **R-5**：PlayerManager 四阶段拆分（PlayerCore / PlayerQueue / PlayerMediaSession /
>   PlayerAudioFocus）—— v1.6 已**降级为待所有者决策项**，「未经所有者重新确认不得启动」；
>   现有定案是「HQ 编排保留 PlayerManager **防接口爆炸**」。
> - **F-8**：下载无保活（P2）——「待所有者决策后再定」。
>
> 若日后要启动任一项，请从归档件恢复评估（播放/队列/媒体会话/音频焦点全路径手测成本）。

> ⚠️ **`vocal-removal-approach-b-dsp.md` 的特殊性**：§10.152 曾把它列为「算法复原依据」
> （`VocalRemovalProcessor.kt` 删除时「先把算法归档再删」）。归档**不削弱该角色** ——
> 它仍是完整算法文档（Mid/Side 流程图、最终参数、`queueInput` 伪代码），
> 只是位置从 `docs/` 根移到 `docs/archive/`，引用已同步改写，复原路径不变。

> ⭐ **方法论修正（本轮最大收获）**：CHANGELOG 交叉验证对「已上线功能」有效，但对
> **方案变更**（`audition-lyrics` / `metadata-search`：功能以另一种形态落地，原关键词自然零命中）
> 与**主动放弃**（`network-music-upgrade-plan`）**必然漏判**。
> 这两类只能问所有者 —— **不要因为「CHANGELOG 零命中」就断言「未落地」**。
> 第二轮判「留」的 10 个**全被推翻**，正是这条漏判造成的。

同步改写 **68 处引用 / 29 个文件**（含 `ApiProbe.kt`、`BaiduNetdiskConfig.kt`、
`PlayStatsAggregator.kt`、`PlayStatsRepository.kt`、`RadioSongScorer.kt`、
`MediaLibraryTree.kt`、`SleepTimerController.kt`、`BeatDetectorTest.kt`、
`ViewModelEvents.kt`、`HqSeparationOrchestrator.kt`、`SpectralMaskProcessor.kt`、
`AGENTS.md`、`CHANGELOG.md`、`technical-overview.md`）。死链 **0 新增**。

> ⚠️ **工具盲区（本轮实测）**：改写只覆盖带 `docs/` 前缀的引用，
> **裸文件名**（如 `vocal-removal-approach-b-dsp.md`）**不会被匹配**，
> 必须 `grep <basename>` 手工清扫（本轮手工修了 3 处：`AGENTS.md`、本 README、
> `technical-overview.md` 的活文档清单，以及 `mv-karaoke-feature-proposal.md` 的关联链接）。

---

## 第四轮（2026-10-02，1 个）—— 所有者指示：不再维护

| 文档 | 判定依据 |
|---|---|
| `starry-sky-visualizer-plan.md` | ✅ **已落地**：E42「星空星轨」已实现并上机（创维 Android 5.1.1 / API 22），门禁 `testDebugUnitTest` **1582 例 / 0 失败**、`lintDebug` **0 Error**；记录见 `technical-overview.md` §10.206。⚠️ **所有者 2026-10-02 明确指示「归档吧，不用再更新了」** —— 该文档在实现期被高频回写（v1.0→v1.5 共 5 版，含 16 行偏差记录），继续维护的成本已超过其作为「决策依据」的价值，故停止更新。实现细节以**源码 + §10.206** 为准，本文档仅作历史追溯 |

**归档时仍未关闭的决策项**（⚠️ 归档不等于已解决，特此留痕）：

1. ⛔ **真机验收未完成**。§十 的 V4–V12 只做到 V4（v1.4 实测 **29.7 fps**）；**v1.5 的「spray 弧场」层从未上机验证** —— 其「帧率与 v1.4 持平（约 29.7 fps）」是**预期而非实测**。v5 的分布密度、亮弧数量观感均未经真机确认。
2. ⛔ **风险 R1（API 22 填充率）仅被「规避」而非「量化」**。v1.4 删掉逐帧全屏缓冲后暴露面大降，但 `dumpsys gfxinfo framestats` 的正式实测始终没做。
3. ⛔ **两处「~1.3 倍台阶 / hash 精度」隐患未在真机判读**：
   - v1.4 的加色叠加在亮线段起点约 1.3× 的台阶（`SEG_GAMMA` / `RING_ALPHA` 一行可调）；
   - v1.5 的 `hash01` 只有约 3e3 个可区分 Float 值，1920 个 `(band,k,n)` 三元组中会有碰撞。fix-3 判断无害（四路参数流相互独立），**但若真机读作「规律重复」，正解是换 32 位整数 hash，而非调参**。
4. ✅ `starry-sky-preview.html`（浏览器原型）**已删除**（2026-10-02，所有者决定）。它是累积缓冲机制的历史原型，Kotlin 侧 v1.4 起已改为「底环 + 亮线段」，**从来不是契约来源**；其驱动过的设计决策（`t^0.72` 半径映射、流星必须用圆弧、枯树替代人物剪影、地平线占底部 1/4、虚化平台被否决等）已完整记入 `docs/archive/starry-sky-visualizer-plan.md` 与 `technical-overview.md` §10.207，原型本体不再保留。

> 引用改写：2 处（均在 `technical-overview.md` §10.206），路径 `starry-sky-visualizer-plan.md` → `docs/archive/starry-sky-visualizer-plan.md`。死链 **0 新增**（裸文件名 grep 已扫，无遗漏）。
>
> ⚠️ 该文件归档时**尚未纳入 git**（全程 untracked），故用普通文件移动而非 `git mv`——**无历史可保留**，首次提交即以归档路径入库。

---

## 第五轮（2026-10-08，1 个）—— 所有者裁决：不再推进

| 文档 | 判定依据 |
|---|---|
| `visualizer-texture-upgrade-plan.md` | ⚠️ **本篇不是「已落地」，而是所有者判断「不再推进」**（原话「这个文档归档吧，我判断是没啥可做的了」，随后在「整篇归档 / 拆分遗留」两案中选定**整篇归档**）。**已落地的部分**：批次 A/B（S0–S4）质感改造全部落码并过门禁、E29 太阳系 §C1 六条已落地（`13767a1` / §10.219）、低画质门控方案 C 与列条合并已真机复验。**未落地的部分见下面四条遗留** ⇒ 按本仓规矩，「只是暂时没排期的在办方案」**不满足**归档判据，本轮是**所有者裁决覆盖该判据的例外**，务必不要读成「做完了」。移动方式 = `git mv`（历史保留、内容一字未删）；恢复推进的入口是文内 **§12.3 任务清单**与 **§十一 上机验收清单**；实现现状一律以**源码 + `docs/technical-overview.md` §10.203–§10.219** 为准，⛔ 不要拿本文的规格文本当契约 |

**归档时仍未关闭的遗留（⛔ 归档 ≠ 已解决，四条逐条留痕）**：

1. ⛔ **批次 C 的 6 套质感改造至今 0 套开工**：T5.2 E33 齿轮 / T5.3 E37 分子 / T5.4 E38 怀旧 /
   T5.5 E39 照片墙 / T5.6 E40 DNA / T5.7 E41 世界。⛔ **更要紧的是基类迁移面也是 0 套** ——
   欠账的 **E29 / E33 / E37 / E40** 四套至今仍直接实现 `VisualizerRenderer`（不是 `RendererFx`），
   各自持有 `lastMs` 自算 `dt`、自己的 `rng` / 内联 LCG、自己的后处理释放。
   ⚠️ 这四套**不是**裁决排除（有意排除的是 E38 / E39 / E41 三套），别混进豁免理由。
2. ⛔ **真机观感验收几乎整张未跑：27 条判据未勾**。§11.1 的 7 条通用判据只有 `U1`/`U4` 过
   （余 `U2`/`U3`/`U5`/`U6`/`U7`）；§11.2 的 22 条逐效果判据**全部未勾** —— 唯一曾勾过的 `V1`
   属于**已删除的 E03** ⇒ 现役 21 套里 13 套的质感改动 + E29 的增强**从未逐套上机看过**
   （唯一例外 E16 数字雨，因排查崩溃被反复上机）。
   ⚠️ 附带风险：E05 / E13 / E15 / E17 **没有专用单测**（只在 `covered` 名单里）⇒
   观感改动被后来的提交抹掉时**不会有任何测试失败**。
   恢复验收的方法与基线（改造前 = `ca23876`，逐像素不变的最后一次提交；创维 API 22）在 §11.3。
3. ⛔ **§15.7 待修 7 条**（#1 / #3 / #20 / #21 / #23 / #24 只需改注释或已复核仍在源码）；
   **#22 需所有者拍板** —— `ParticlePool.updateAttract()` **零调用方**：删函数 vs 保留复用能力。
4. ⛔ **阶段 6 离屏层接线未做**：T6.1 `drawBloom` **代码已写完但零消费方**（刻意保持未勾）、
   T6.2 / T6.3 屏幕级 bloom 的接线与实测未做；另**裁决项 4 的 600ms 交叉淡入至今未落码**
   （`VisualizerStage.kt:205` 的第 3 实参仍硬编码 `false`）。

> 引用改写 **13 处 / 6 个文件**（`technical-overview.md` ×2、`visualizer-effects-list.md` ×2、
> `archive/music-visualizer-dev-plan.md` ×1、`archive/seaside-visualizer-plan.md` ×3、
> `archive/starry-sky-visualizer-plan.md` ×4、`archive/verification/scripts/verify_linerefs.py` ×1）
> + 本文自引 2 处；其中 **4 处是裸文件名**，靠 `grep <basename>` 手工补的 `docs/` 前缀（第四次印证本 README 的「工具盲区」条）。死链 **0 新增**。
>
> ⚠️ **行号锚点已失效**（这是本篇独有的，其余归档件没有）：`seaside-visualizer-plan.md:9,147` 与
> `starry-sky-visualizer-plan.md:11,160,211,216` 引用该方案的 6 处 `:NNNN` 锚点，因该文档自身的整节删除
> 而**正负双向漂移**，无法用一个偏移量换算。正确行号已逐条列在该文档的 **v1.50 行 ⑥**。
> ⇒ ⛔ **今后引用已归档文档一律用章节号（§ / T 编号），不要用行号**；两份引用方文档同为归档历史件，按规矩不回写。

---

## 第六轮（2026-10-29，1 个）—— v2.39.9 已实施并发布

| 文档 | 判定依据 |
|---|---|
| `music-source-gating-plan.md` | ✅ **已落地并发布**：音乐源开关全覆盖。`backend/SourceVisibility.kt`（唯一真相源）已存在；`MainViewModel` 的 `visibleSongsPaging` 派生流 / `clearSourceScopedCaches` / 22 项采集期短路 / 双向刷新已落码；`SearchAggregator` 五个分支的可见性判据已补；`LibraryBranch` 的 UI 层合并已迁入 VM。门禁 `SourceGatingGateTest`（源码文本门，含负向自证）+ `SourceVisibilityTest`（五源矩阵与 `networkSource` 映射对拍）+ `SourceGatingContractTest`（组合契约）已落地。记录见 `technical-overview.md` §10.277；版本 `194 / "2.39.9"` |

**归档时仍未关闭的遗留（⛔ 归档 ≠ 已解决，四条逐条留痕）**：

1. ⛔ **P6 的「新建 fake `BackendAdapter` + `MainViewModel` 测试宿主」有意 descope** —— `MainViewModel`
   构造依赖（Application / DataStore / Room / Robolectric）极重，工作量与回归风险高于收益。
   替代覆盖：门禁测试钉形状 + 组合契约测试钉语义 + 真机复验 V1–V19。恢复方式见方案 §10.3。
2. ⛔ **百度关源时的提示文案偏**：复用既有的「百度网盘未登录，请前往 设置 → 网盘 开启并登录」，
   而实际场景是「已登录但关了源」。未新增翻译资源。
3. ⛔ **关源瞬间停在专辑 / 艺术家详情页时**，`_albumSongsCache` / `_artistDetailSongsCache` 的旧内容
   会短暂可见（这两个缓存不在方案 §3.3 的处置表内；设置页与详情页不同屏，触发概率极低）。
4. ⛔ **`clearSourceScopedCaches` 只在 `setSourceEnabled` 这一个入口被调用** —— 将来若有代码绕过它
   直接改 `appSettings.nasMusicEnabled`，清缓存不会发生。

> 引用改写 **2 处**（`technical-overview.md` §10.277 ×1、`app/src/test/.../SourceGatingGateTest.kt`
> 的 KDoc ×1）；裸文件名 0 处。死链 **0 新增**。

---

## 未归档（仍留 `docs/` 根，2 个）—— 全部是活文档

> 计数口径：⛔ **本节原先写「`docs/` 根只剩 2 篇 Markdown」——那已经过期**（`visualizer-effects-list.md`
> 与 `visualizer-texture-upgrade-plan.md` 是之后新增的）。2026-10-07 实测 `docs/` 根 = **4 篇 Markdown**；
> **2026-10-08 第五轮把 `visualizer-texture-upgrade-plan.md` 归档后 = 3 篇**：
> **活文档 2 篇**（下表）+ **在册清单 1 篇**（`visualizer-effects-list.md` —— 它是 `VisualizerTheme`
> 的现役效果名册，随效果增删持续维护 ⇒ 属活文档性质，但不在下表的「约定类活文档」里）。
> ⇒ ⛔ 原文「**在办方案 2 篇**（`visualizer-texture-upgrade-plan.md` 仍在办，故**不满足**归档判据）」
> 那句**已作废**：该方案已于 2026-10-08 经所有者裁决整篇归档，遗留四项见**第五轮**。
> ⚠️ **2026-10-10 第六轮之后**：`docs/` 根 = **3 篇 Markdown / 0 份原型 html**（`moonlit-visualizer-plan.md`
> 与 `moonlit-preview.html` 移入本目录），下表**未变** —— `moonlit-*` 两份从来不是活文档。
> ⚠️ **同日第七轮**：`deskworlds-port-feasibility.md`（候选 E45，**所有者裁决放弃**）移入本目录，
> 根目录一度因它落到 4 篇，**现已回到 3 篇**，下表依旧**未变**。
> `docs/slow-roads-verify/` 是验证素材目录，不计入文档数。
> `docs/snapshot/`（16 张截图）不是文档，不计入。
> `docs/*.miora` / `docs/*_assets/`（gitignored 的 WorkBuddy 设计画布素材）已于
> 2026-09-20 经所有者确认删除（对应功能早已上线，素材无引用）。

| 文档 | 为什么是「活」的 |
|---|---|
| `technical-overview.md` | 全项目主索引，§10.N 持续追加（当前最大 §10.167） |
| `conventions-adaptive-ui.md` | 自适应 UI 约定，随新组件持续维护 |

> 其余文档一律视为「已完成 / 已放弃」→ `docs/archive/`。
> 若日后需要恢复某个已归档方案（如 R-5 四阶段拆分、F-8 下载保活），
> 从 `docs/archive/` 取出评估即可 —— 归档是**纯移动**，内容一字未删。

---

## 附：验证证据迁移（2026-09-20，来自 gitignored 的 `logs_temp/`）

`logs_temp/` 是项目约定的临时目录（`.gitignore:87`），但其中有一批文件**被已入库文档引用**
（`docs/technical-overview.md` §10.14x–§10.16x、`CHANGELOG.md`、`AGENTS.md` 等）。
一旦清理该目录，这些引用会**悬空**，其中全量审查报告的「未完成项」更是**唯一记录**。
故把其中的**证据类文件**迁入版本控制（`logs_temp/` 保留为空目录，约定不变）。

### 迁到 `docs/archive/`（与既有 `code-review-*.md` 同级）

| 文件 | 被谁引用 |
|---|---|
| `code-review-full-report-2026-09-13.md` | §10.147 / §10.148 / §10.152–§10.156 的「来源」 |
| `code-review-karaoke-onnx-2026-09-14.md` | §10.146 / §10.158 的「来源」 |

### 迁到 `docs/archive/verification/`

| 内容 | 被谁引用 |
|---|---|
| `verify4.log` | `AGENTS.md` / §10.165（lint 内部异常栈为既有现象） |
| `render_auto_icons.py`、`render_car_icon.py` | `CHANGELOG.md`（Android Auto 图标形状推导） |
| `parse_lint.py` | 解析 lint HTML 报告（可复用工具） |
| `_depsrc/`（media3-session 1.2.1 源码，51 文件） | §10.165 的证据链 |
| `verify_resampler/`、`verify_feiniu_url/`、`verify_auth_headers/`、`verify_ort/` | `CHANGELOG.md` / §10.146 / §10.155 的验证 harness（源码与说明，不含编译产物） |
| `scripts/seaside_wave_harness.js` | **E43 海边原型的帧驱动 harness**（2026-10-03 归档）。`vm` 沙箱桩掉 DOM/canvas/`Path2D`，打桩 `requestAnimationFrame` 驱动**真实页面代码**，注入探针读浪队列闭包状态。产出交接跳变 / 退水深长 / 浪数 / 每帧位移上限等全部量化阈值，`docs/archive/seaside-visualizer-plan.md` §7 把它列为 Kotlin 端单测的断言口径来源 |
| `scripts/seaside_hole_continuity_check.js` | 泡沫破洞场连续性（可见洞逐帧位移 0.74px = 0.31× 洞半径，8.4× 优于旧实现） |
| `scripts/seaside_caustic_geom_check.py` | 焦散胞壁网 vs 旧孤立短划的 1:1 栅格化对比（PIL） |
| `scripts/seaside_visual_driver.mjs` | 真浏览器 CDP 驱动（`snap`/`series`/`waterline`/`cost`），rAF 打桩、确定性推进；截图落 `output/seaside_frames/` |
| `scripts/html_syntax_check.js` | 从 HTML 里抽出内联 `<script>` 做 `new Function` 语法检查（不落盘临时文件） |

**未迁入**（可重新生成的构建产物与一次性日志，已移出 `logs_temp/`）：
`*.class`、`*.kotlin_module`、`aapt2-out/*.zip`、`iconprobe/`（37 M）、`adb_verify/`（22 M）、
`r8probe/`（9 M）、`_depsrc_common/`（1.8 M）及全部构建/测试日志。

**同步改写引用 30 处 / 5 个文件**（`AGENTS.md`、`CHANGELOG.md`、`technical-overview.md`、
`android-auto-plan.md`、`feiniu-backend-improvement-plan.md`），
并修正 7 处「该文件不入库 / 在 gitignore 临时目录」的过时表述。
另有 2 处测试 KDoc 原误指向 `logs_temp/` 的脚本副本（正本在项目根），一并改正。

---

## 汇总

| 项 | 第一轮 | 第二轮 | 第三轮 | 合计 |
|---|---|---|---|---|
| 移入 `docs/archive/` | 36 | 6 | 13 | **56** |
| 移入 `docs/articles/` | 5 | 0 | 0 | **5** |
| 同步改写引用 | 52 处 / 20 文件 | 57 处 / 41 文件 | 68 处 / 29 文件 | **179 处**（涉及 65+ 文件，各轮有重叠） |
| `docs/` 根目录 | 62 → 21 | 21 → 15 | 15 → **2** | **−60**（仅剩 2 篇活文档） |
| `seaside-visualizer-plan.md` | E43 海边实现方案 v1.3。**已 shipped**（`SeasideRenderer.kt` / `SeasideWaves.kt` / `SeasideOpBudget.kt`，v2.38.2；视觉由所有者真机逐项确认后定稿）。**归档时仍带未决项**：§12.5「仍未解决 / 未验证」的 **U1**（单列尖峰 10.77 px，成因未定位）、**U8**（G13 与 §4.7① 在 4K 上冲突，**待裁定**）、**U9**（两处规格歧义，已按「不猜」记录待确认），以及 §4.7 表「逐帧水线最大位移 10.77 px ⛔ 未解决」。接替记录：`docs/archive/seaside-preview.html` 是只读规格基准；全部已验证结论已落 `technical-overview.md` §10.209–§10.211 |
| `photo-spectrum-effect-plan.md` | 照片墙转场与频谱方案。**已 shipped**（`PHOTO_WALL` = E39，在册于 `VisualizerTheme`）。**归档时待确认项为 0**（文档 §统计自述「待确认 0 项」）；但 §实现期记录着两条**用户上机报告的缺陷**：「竖版图片总是无法占满屏幕」「很多时候进入动画效果还未完成…」，**是否已修复未在文档中回填** —— 需要时回查源码或重上机。⛔ 已知遗留：转场打断（手动切歌/切图时从当前 blend 反向插值）明确留给阶段 10 |
| `seaside-preview.html` | E43 海边的**浏览器原型**（2663 行单文件）。**所有者 2026-10-07 裁决：「归档吧，不用了」** ⇒ 它不再是视觉基准。⭐ **这不是「方案未完成」，而是「职责转移」**：原型已完成使命（v2.38.2 真机逐项对齐后 `SeasideRenderer.kt` 定稿），此后**真机实现是唯一权威**。⚠️ 后果已显形：`SeasideRenderer.kt` 与 `SeasideOpBudget.kt` 里有 **100+ 处 `seaside-preview.html:NNNN` 形式的行号引用**，它们此后只能指向**一份冻结的快照**——⛔ **不要再拿原型去「对齐」真机**，行号会骗人。**归档时仍带 3 项未决**：① `verification/scripts/seaside_doc_consistency_check.py` 的 `MUST` 断言 `lerp(spawnFar, shoreYs[i], tAdv)` 在原型里**已不存在**（实测 `常量不一致数: 1`）——脚本比原型旧，⛔ 别信它的绿灯；② `seaside_wave_harness.js` 的 5b/5c 段判定已失效（仍在检查被 `wiS` 取代的 `wi`，见 `seaside-visualizer-plan.md` U4）；③ 5 个脚本仍可跑（路径已同步），但它们验的是**原型**，不再覆盖真机 |
| `permission-and-signing-plan.md` | 权限与签名统一方案 v1.5。**已 shipped**（S0–S8 全批次实施，v2.38.3；`ReleaseSigningGateTest` / `LocalMusicGateTest` 三道门禁 + CI fail-fast 全部落地）。**归档时待裁决项为 0**（§状态自述「可开工，无待裁决项」，`technical-overview.md` §10.214 已回填实施结果）。⚠️ **它的引用密度是全 `docs/` 最高的**：`AGENTS.md`、`.github/workflows/build.yml`、`app/build.gradle.kts`、3 个门禁测试的**断言失败消息**都在引它 ⇒ 全部已改写为 `docs/archive/` 路径（12 处里占 6 处） |
| `e41-tv-blackscreen-fix-plan.md` | E41「世界」电视端黑屏的**诊断与裁决记录**。**❌ 修复已永久放弃**（所有者 2026-10-07 裁决：方案 A / B 均否决，「改回原来很好效果的代码……就是黑屏吧」）。定位到的真根因是**宿主**而非渲染层：该机 WebView 被 Compose `AndroidView` 承载时**只画首帧、永不更新**（2D canvas 同样不上屏），故任何页面内改动都救不了。**最终落地**：`WORLD` 由 `Tier.ADV` 提到 `Tier.ULTRA`，仅最高画质档提供（v2.38.4）。**归档时仍带未决项**：§八 的**真机验收 U1/U2** 待所有者执行——① 电视上确认 MEDIUM/LOW 档不再出现 E41；② 手机上确认观感与回退前一致。全部已验证结论已落 `technical-overview.md` §10.215 |
| `solar-system-upgrade-plan.md` | E29 太阳系程序化质感增强**功能清单 + 当时的编译错误清单**。**已 shipped**（2026-10-08：功能 ①–⑥ 全部落地，22 处错误清零，`OrbitalProceduralEnhanceTest` 11 例门禁；版本号按所有者指示**未提升**）。⚠️ **归档时必须提醒的两点**：① 本文第二节那张错误表**已过期**，头部与二级标题均已标注「历史快照」，⛔ 不要再照它排查；② 实现**偏离原规格 6 处**（预烘 16 档角度→连续角度、原色夜色→压暗、sweepGradient→径向渐变、1.04→1.18、smoothstep 边缘柔化→半径调制、楔形缝→整圈同心内圈），理由逐条记在 `technical-overview.md` §10.219 的表里 —— 原规格里 ①②④⑤ 四项**照写就会画错**。**归档时仍带未决项**：§四 的每档新增提交（LOW +2 / MED +18 / HIGH +38）是**静态估算**，真机帧率待所有者上机（§九 R18）|
| `moonlit-visualizer-plan.md` | E44「明月」开发方案 **v2.0**。**已 shipped**（T0–T11 全部闭合：`MoonlitRenderer.kt` + `MoonPhase` / `MoonClouds` / `MoonWater` / `MoonDiskBake` / `MoonSeascape` / `MoonAudio` / `MoonOpBudget`，v2.38.6 / versionCode 175；**2026-10-10 所有者在创维 API 22 真机验收通过**，裁决「其他没有问题，这个版本收尾完结」；月相按裁决改**强制满月** = 偏差 **D35**，§十六 Q1–Q9 全部关闭）。**⚠️ 归档时仍带未决项（所有者知悉，非阻塞）**：① §十三 的 **U2 首帧延迟**与 **U3 native 堆增量**从未采集，**U1 只有 HIGH 档**（23.2~29.5 fps / 19 点，LOW / MED 未测）⇒ 若要用它们做降档决策必须按 §十三 抬头三条口径重测，⛔ 不许手抄；② **解除 D35**（恢复真实月相）时 §6.5 与 V1/V2/V3/V5 四条判读必须重跑（固定满月下不可判读）；③ 4 个验证脚本里只有 `moonlit_cloud_golden.js` 有 CI 化的再生契约。接替记录：全部已验证结论已落 `technical-overview.md` §10.224；⚠️ 本文**仍是 E44 最完整的交付规格**，归档只意味着「不再作为在办文档维护」 |
| `moonlit-preview.html` | E44 明月的**浏览器原型**（1726 行单文件，所有者 2026-10-08 宣布定稿）。⭐ **与 E43 `seaside-preview.html` 不同：它仍是活的再生源，不是纯历史快照** —— `docs/archive/verification/scripts/moonlit_cloud_golden.js` 在 `vm` 沙箱里从它**原文抽出**云场函数（播种 / `layoutPuffs` / `stepClouds` / `occlusion`）生成 G3 基线 `MoonlitCloudBaseline.kt`，因此 ⛔ **不得删除、不得手工改其云场数学**（改一段必须重跑生成器并同一提交带走再生结果）。移动后已复跑：基线**逐位相同**。⚠️ 源码侧 **100+ 处 `moonlit-preview.html:NNNN` 裸文件名 + 行号引用**（`MoonClouds` / `MoonWater` / `MoonDiskBake` / `MoonPhase` / `MoonSeascape` / `MoonlitRenderer` + 对应测试）—— 归档是纯移动、内容一字未动 ⇒ 行号**仍然为真**；但按 D35 后的现状读法与 E43 一致：**真机实现是唯一权威**，不要再拿原型去「对齐」真机。⚠️ 已知定稿盲区（文档内已记录）：七轮判读**全部在 `phaseLock:'full'` 下调参** ⇒ 非满月观感从未被判读，这一条正是 D35 的可查背景 |

> **2026-10-05 追加归档 2 份**（所有者裁决）：`seaside-visualizer-plan.md`、`photo-spectrum-effect-plan.md` → `docs/archive/`。同步改写引用 **5 处 / 4 文件**（`SeasideWaves.kt`、`PhotoWallSettingsSection.kt`、`docs/archive/README.md`、`docs/archive/starry-sky-visualizer-plan.md`）。⚠️ 其中 **1 处是真正会跑坏的脚本**：`verification/scripts/seaside_doc_consistency_check.py` 的硬编码绝对路径用的是**反斜杠**，因此 `docs/` 正斜杠扫描扫不到——归档时必须手动扫**裸文件名**。⇒ 此论在本轮已被实证两次。

> **2026-10-07 追加归档 1 份**：`e41-tv-blackscreen-fix-plan.md` → `docs/archive/`。
> 同步改写引用 **2 处 / 2 文件**（`AppSettings.kt` 的 `WORLD` KDoc、`technical-overview.md` §10.215）。

> **2026-10-08 追加归档 1 份（第五轮）**：`visualizer-texture-upgrade-plan.md` → `docs/archive/`
> （可视化质感升级方案，批次 A/B 已落码、批次 C 与真机验收未跑 ⇒ **所有者裁决「不再推进」而归档，
> 非「已完成」**，遗留四条见上方**第五轮**）。移动方式 = `git mv`（本篇**已在版本库**，与同日
> `solar-system-upgrade-plan.md` 的 untracked 情形不同）；引用改写 **13 处 / 6 文件 + 自引 2 处**；
> `docs/` 根 4 → **3 篇 Markdown**。⚠️ 唯一副作用：另有 2 份归档件对它的 **6 处 `:NNNN` 行号锚点已失效**
> （该文档历史上做过整节删除），换算表在其 **v1.50 行 ⑥**。

> **2026-10-08 追加归档 1 份**：`solar-system-upgrade-plan.md` → `docs/archive/`（E29 太阳系程序化增强，已 shipped）。
> 该文档**归档前从未入库**（工作区新增），故用普通 `mv` 而非 `git mv` —— **无历史可保留**，
> 引用改写 **1 处 / 1 文件**（`OrbitalProceduralEnhanceTest.kt` 的 KDoc 指向 `docs/archive/` 路径）。
> ⚠️ 本篇是**同一次会话内先建后归档**，故上表「`docs/` 根目录」一列未变（净增删为 0），
> 只更新了「移入」与「同步改写引用」的合计。

> **2026-10-07 追加归档 2 份**（所有者裁决）：`seaside-preview.html`、`permission-and-signing-plan.md` → `docs/archive/`。
> 同步改写引用 **12 处 / 7 文件**（`technical-overview.md`、`docs/archive/README.md`、`SeasideWaves.kt`、`SeasideWavesTest.kt`、`app/build.gradle.kts`、`ReleaseSigningGateTest.kt`、`LocalMusicGateTest.kt`）+ **4 处脚本路径**。
> ⚠️ **`seaside-preview.html` 归档会跑坏 4 个脚本，且 3 个是上一轮同一个坑的第三次复现**：
> `seaside_wave_harness.js` / `seaside_hole_continuity_check.js` 用 `__dirname` 上溯**三级**取页面
> （三级 ⇒ `docs/`，须改**两级**）；`seaside_visual_driver.mjs` 用 `resolve(ROOT,'docs',…)`；
> `seaside_doc_consistency_check.py` 是**硬编码绝对路径**⇒ **正斜杠 `docs/` 扫描永远扫不到它**，
> 本轮已改成按 `__file__` 解析（顺带修掉「换机即失效」这个旧债）。
> ⇒ **`docs/` 前缀扫描 + 裸文件名扫描都不够，必须单独问「有没有脚本按路径找这份文件」。**
> ⚠️ `SeasideRenderer.kt` / `SeasideOpBudget.kt` 里的 `seaside-preview.html:NNNN` **行号引用本轮未改**
> —— 那两个文件当时正被蟹迹 lane 占用；它们是**裸文件名 + 行号**（非路径），归档不改内容 ⇒ 引用**仍然为真**，
> 但请按上面那行的告诫读：**原型已冻结，不再是真机基准**。

> **2026-10-10 追加归档 2 份（第六轮，所有者指示「这两个文件归档吧」）**：`moonlit-visualizer-plan.md`、
> `moonlit-preview.html` → `docs/archive/`（E44「明月」，T0–T11 闭合 + 同日真机验收通过 ⇒ 满足「已 shipped」）。
> 移动方式 = `git mv`（两份均已入库，`f697c93`），内容一字未删。
> 引用改写 **33 处 / 21 文件**：`AGENTS.md`（云场基线那条）、`technical-overview.md`（§10.224 依据行 + 遗留 ② 改为「已归档」）、
> `visualizer-effects-list.md`、**13 个 Kotlin 文件的 KDoc**（7 主源 `AppSettings` / `MoonClouds` / `MoonOpBudget` /
> `MoonPhase` / `MoonWater` / `MoonlitRenderer` + 6 测试）、两份文档互引 9 + 1 处、**3 个脚本的路径**。
> ⚠️ **上一轮 seaside 的坑本轮按规矩单独排查过**：三个脚本都**按路径分段**定位原型
> （`moonlit_cloud_golden.js:17` `path.join(root,'docs',…)`、`moonlit_ref_match_check.py:29` `os.path.join(ROOT,'docs',…)`、
> `moonlit_visual_driver.mjs:30` `resolve(ROOT,'docs',…)`），`docs/` 前缀扫描**一律扫不到** ⇒ 三处已改为 `('docs','archive',…)`。
> ✅ **验收是量出来的不是推断**：改完复跑 `node docs/archive/verification/scripts/moonlit_cloud_golden.js`，
> 再生的 `MoonlitCloudBaseline.kt` 与入库版**逐位相同**（97 行；参考帧 `occl = 0.20890827081355456`、`tSec = 12.499999999999972`、
> `occl` 分布五项不变）⇒ 「原型仍是 G3 基线唯一再生源」这条契约在新路径下成立。
> ⚠️ `logs_temp/` 下的 `check_tables.py` / `doc_table_check.py` / `moonlit-preview.bak.html` 仍指旧路径 ——
> gitignored 一次性脚本，**未改**。

> 上表只计「三轮归档」。另有 **2 份审查报告**自 `logs_temp/` 迁入 `docs/archive/`
> （见上文「附：验证证据迁移」）。⚠️ **原此处写「现共 62 篇文档」，实测对不上**（本轮移入前顶层 md 只有 61 篇）——
> 计数口径本就含糊（是否含 html / 是否含本索引），今后**以实测为准**：
> 第七轮之后 `docs/archive/` 顶层 = **62 篇 `.md` + 7 份 `.html`**（`ls docs/archive/*.md | grep -v README` → 62；含本索引另计）。

---

## 第七轮（2026-10-10，1 个）—— 所有者裁决：放弃

| 文档 | 判定依据 |
|---|---|
| `deskworlds-port-feasibility.md` | ❌ **本篇不是「已落地」，也不是「已排期未开工」，而是所有者直接放弃**（原话「放弃此项工作，文档归档」，未附条件）。候选编号 **E45** 从未立项；可行性结论写在文内（⛔ 基线创维电视被三道独立闸门堵死：three r180 硬只取 `webgl2` / 引擎地板 Chrome 93 / **宿主合成墙**——第三道与 WebGL 无关且 2026-10-07 已裁决不修；✅ 现代 WebView 设备可行，代价 +0.41 MB / 18 个文件）。移动方式 = **普通 `mv`**：该文档与配套脚本**全程 untracked**，`git mv` 无历史可保留，首次提交即以归档路径入库（与第四轮同例）；**正文 §0–§11 一字未删**，只改状态头 + 加 v1.3 版本行 |

**归档时仍未关闭的决策项（⛔ 归档 ≠ 已解决，D1–D6 逐条留痕；恢复推进必须先答这六条）**：

1. ⛔ **D1 目标设备集合**：是否接受「只在手机/新盒子上显示、基线电视按 `Tier.ULTRA` 门控直接不出现」？
   **放弃本身就是对它的否定回答**——若日后恢复，这条仍是第一道门。
2. ⛔ **D2 three 双份**：E41 用 r160 ES5 兜底版、移植需 r180 ES 模块版，是并存（+0.41 MB）还是把 E41 一起升 r180
   （要重做 E41 全部真机验证）？⛔ 不可「合并成一份省体积」。
3. ⛔ **D3 观感期望**：是否接受「六个世界是**活的场景**而非传统频谱条」这一定位（影响验收口径：静音时必须不能看得出在跟音乐）。
4. ⛔ **D4 M0 探针由谁跑**：需要一台 WebView ≥ Chrome 93 的 Android 设备 + **前台可见**的浏览器面板
   —— 本机面板 `visibilityState=hidden`，而 deskworlds 全 6 场景监听 `document.hidden` 自挂起 ⇒ **无设备则 GPU 侧数据长期悬空**。
5. ⛔ **D5 许可署名落地**：MIT 要求随分发保留版权与许可声明（`LICENSE` 1,067 B + `vendor/THREE-LICENSE.txt` 1,081 B），
   放 `assets/` 还是仅记入 `LICENSES.md`？
6. ⛔ **D6 频谱呈现取向**：沿用既有做法把频谱**映射成场景行为**（本项目 22 套从无满高频谱条），
   还是**新造字面频谱条**叠在世界前面？⚠️ 后者属新显示件，本项目从未有过，需另行论证。

**本篇独有的两条「不要重蹈」**（恢复时先读这两条，能省掉一整轮返工）：

- ⛔ **调研子代理曾虚构三个不存在的“现成件”**（`SpectrumScales.kt` / `PeakFollower.kt` / `AdvancedRenderers.kt:211` 的「左右镜像双条」），
  初稿凭转述写入后被逐处开文件直读推翻 ⇒ 任何引用进本文前必须**重开文件核对**（已记入版本历史 v1.1）。
  真件是 `visualizer/VisualizerMath.kt`（`barHeight:40`、`polar:56`）与 `PeakHoldTracker.kt`。
- ⛔ **§7.2 的 GPU 侧成本至今是「未测」**，不许从 §7.1 那两个毫秒数（plasma 0.691 / fire 0.402 ms，桌面 x64 行为层）外推帧率
  —— 那正是偏差 D31/D34「探针典型值当最坏帧用」的同款错误。

> 引用改写 **0 处**：`grep -rn deskworlds` 全仓仅命中本文与 `docs/archive/verification/scripts/deskworlds_sim_cost.mjs` 自身，
> **没有任何外部文档 / 源码 / `AGENTS.md` / CHANGELOG 引用它**（脚本在 `docs/archive/` 下、路径未变，文内引用照旧有效）。
> ⚠️ 未进 `CHANGELOG.md`：本篇是**纯文档、未写一行实现代码**，按本仓规矩（文档改动不入 CHANGELOG）不登记。
> `docs/` 根因此回到 **3 篇 Markdown**（两张活文档 + `visualizer-effects-list.md` 现役名册）。

## 第八轮（2026-10-12，1 个）—— 已落地并通过 owner 真机验收

| 文档 | 判定依据 |
|---|---|
| `network-artist-full-discography-plan.md` | ✅ **已落地**：随 **v2.38.7 / `versionCode 176`** 出包（`NASMusicTV-release-v2-38-7.apk` 25,541,663 B），owner 于 **2026-10-12** 报「经过测试，没问题了」⇒ §12 八项验收 + Task 8 的 6 项真机判读 + 四项已知风险**一揽子通过**。⚠️ **验收覆盖的是含 `25c570d`（10-11 21:48 的网易信封解析修复）的代码状态，不是 18:44 那只已入库的 APK**——线上「角标 + 可播置顶」曾整条静默失效，要发布该修复须**重新出包**（`versionCode` 是否升 177 由 owner 定）。代码侧：分支 `feat/network-artist-discography`（对 `main` 39 提交 / 57 文件 / +10083 −90）终审十项 F1–F10、回炉 I-1/I-2、scoped 回审全部闭合。权威落码记录 = `docs/technical-overview.md` **§10.225**；版本条目 = `CHANGELOG.md` 的 `## [v2.38.7]` 段。移动方式 = **`git mv`**（历史保留），正文 §0–§12 与附录**一字未删**，只改状态头 + 版本行（v2.4 → v2.5） |

⚠️ **归档 ≠ 职责结束**：本文仍是本功能的**唯一方案依据**——`app/src/**` 里 20 处 `艺人全量方案 §x.y` 的 KDoc 引用、`docs/archive/verification/scripts/netease_artist_probe.py` 的头注（本文所有数字的唯一再生源）、以及 §10.225 都指向它。⛔ 不要因为「已归档」把它当历史草案处置；恢复或扩展本功能时**必须先读它**（Q1–Q9 的裁决边界都在 §9，测量偏差在附录 B）。

**归档时仍未闭合的事项**（⛔ 逐条留痕，归档 ≠ 已解决）：

1. ⏳ **M-4：续页取到 null 时零日志**（终审 parked）。体感是「艺人页拉到一半不动」；修法要把第二个信号位再穿一层返回值，而 `NetworkArtistExpansion` 的设计约束是「⛔ 不做 IO、不打日志」，调用侧在 `MainViewModel` / `NetworkMusicManager` ⇒ 属独立一批。**owner 若收到「翻页不动」的反馈，先查这条。**
   ⚠️ **2026-10-12 升级为「已造成实害」**：同族的「`EMPTY_PAGE` 静默交回原段、全程零日志」正是 `25c570d` 那次失效在单测与真机上**双双不可被发现**的原因（见 §10.225 补记）⇒ 后续动这一面时按原修法（再穿一层返回值），⛔ 不要回到「入口复位共享状态」。
2. ⏳ **`403 → DEAD` 的判据风险**（Task 5 遗留 M-2）：CDN 令牌短暂过期会被钉进负面缓存 5 min。真机整体通过 ⇒ 现状可接受，但**未做逐项判读**；候选修法（补 `User-Agent: Mozilla/5.0`、把 403 移出 DEAD 集）**仍未落码**。
3. ⏳ **角标取舍待 owner 表态**（Task 8 的 M3/M4）：`possiblyUnplayable` 排在 `else -> SourceBadge` **之前** ⇒ 被打标的行失去来源标签；且角标只有灰色，TV 过扫描下偏弱。一揽子验收未细分此项，**若日后出现「看不出这首歌来自哪个源」的反馈即为它**。
4. ⛔ **`limit ≤ 100` 是接口约束、不是实现细节**：探针 v5 实测 `limit=200` ≠ 两页 100（`first100_is_subset=False`）⇒ 任何放大分页规模的改动都会**静默丢数据**。
5. ⏳ **Q8 决定不做的 kugou / P3**：`total=1845` 真分页可用但**直链 0/4**；而**自建 Meting 端点是全表唯一未测格**（§2 表第 ③ 列），§4 的「建议自建端点」押的就是这个空格。
6. ⏳ **套件级既有 flake**：`PhotoWallControllerTest > empty pool…` 全量跑必红（隔离跑绿；把本分支新增门类挪出的 A/B 跑同样红），CI `test` job 会因它红 ⇒ ⛔ 别算进本功能的账，根因在 `visualizer/photo` 域（§10.225 遗留②）。

> `docs/` 根在本轮之后**入库的 Markdown = 3 篇**（`technical-overview.md`、`conventions-adaptive-ui.md`、`visualizer-effects-list.md`）；另有另一在办会话新增、**尚未入库**的三份方案与两份原型 html，计数以实测为准，不在此定论。
>
> 引用改写 **3 个文件 / 5 处**：`docs/technical-overview.md` §10.225（3 处：唯一方案依据、出包段尾巴、遗留③ 结案）、本文 §附录 C 的自引用 1 处、`docs/archive/verification/scripts/netease_artist_probe.py` 头注 1 处。⛔ 死链自检 `grep -rIn "docs/network-artist-full-discography-plan" --exclude-dir=.git --exclude-dir=.superpowers --exclude-dir=build --exclude-dir=output --exclude-dir=logs_temp .` → 只应剩**本行这一条自指**（命令串本身），其余文件 **0 命中**。源码里的 `艺人全量方案 §x.y` 是**角色引用**而非路径，随文档同迁、无需改写。
> ⚠️ 未进 `CHANGELOG.md`：本轮是**纯文档移动 + 验收结案**，按本仓规矩（文档改动不入 CHANGELOG）不登记；代码事实已在 `## [v2.38.7]` 段内。

## 第九轮（2026-10-14，2 个）—— 已落地并打 tag `v2.38.9`，两处真机返工已验收

| 文档 | 判定依据 |
|---|---|
| `e46-tripod-fog-plan.md` | ✅ **已落地**：§十五 K1–K8 已按本文全量移植为 Kotlin（5 个主文件 6748 行 / 8 个测试类 49 例 + 81 探针 5963 字段逐位对账），首版随 **v2.38.8** 出包；两处真机返工（K9 ① 巨影填色回屏幕空间、② 进入首帧改预算制分帧烘焙）由 owner 真机判「好，就这样吧，测试效果能接受」（2026-10-14），随 **v2.38.9 / `versionCode 178`** 推送并打附注 tag（指向 `7689c3e`，与 TV 上验收通过的那份 APK 代码同源）。移动方式 = **`git mv`**，正文 §一～§十六 + 附录 A/B **一字未删**，只在顶部加归档状态头 |
| `e46-tripod-fog-preview.html` | 同一功能的 **K0 浏览器原型**（纯 Canvas 2D，自带 31 条自检 T1–T31 全含真负样本）。⚠️ **它不是"历史草案"：它是 `docs/archive/verification/scripts/e46_golden_gen.py` 的再生源** —— `TripodFogGoldenTest` 的 81 探针 / 5963 字段期望值由本文件在 `vm` 沙箱里跑出。改过被对账的数学 ⇒ 重跑该脚本并提交再生结果；⛔ 手抄一个数进测试 = 偏差 E44 D24 的重演。移动方式 = **`git mv`** |

**归档时仍未闭合的事项**（⛔ 逐条留痕，归档 ≠ 已解决；恢复推进先答这三条）：

1. ⏳ **§十四 4 的 ①–⑬ 共 13 条真机验收项未执行**（已判的只有 ⑭「进入首帧必出画面」与 K9 ①②）⇒ E46 整体仍按**「已实现、未验收」**记账。风险最高的三条：**R8 铺屏**（最坏帧 5.412/5.414 屏 vs E44 已验收的 4.306，第一刀砍甩镜段建筑运动模糊，⛔ 不动雾密度与人群）、**⑥ LOW 档实测 fps**（用 `docs/archive/verification/scripts/moonlit_fps_sample.py --tier LOW\|MED\|HIGH` 读屏上角标；API 22 上 `gfxinfo framestats` / `SurfaceFlinger --latency` 均无效）、**⑩ 三套剧本轮换**需盯满 6 圈 ≈ 9 min。
2. ⛔ **§十六 R32「行进路线能否全随机」= 只评估、不排期**，且两条前置未闭合：T12 只验过 seed 1..200；`applyRoute` 80 次抽签全失败时**没有兜底**（保留第 80 个非法解 ⇒ 视觉断裂而非崩溃）。⛔ 不推翻 R29 的「运行时随机生成骨架」裁决。
3. ⚠️ **`[v2.38.8]` 与 `[v2.38.9]` 两段 CHANGELOG 均已随 tag 冻结** ⇒ 上述验收项暴露的任何缺陷只能开 `[v2.38.10]` 修，⛔ 不回写已冻结段（见 [[feedback-changelog-scope-and-frozen-release]] 的仓内同条纪律）。

> ⚠️ **归档 ≠ 权威转移**：本篇仍是 E46 的**唯一方案依据**（所有者 2026-10-11 口径），`app/src/**` 里 16 处 `docs/archive/e46-tripod-fog-*` 的 KDoc 引用、§10.228/§10.230/§10.231 与 5 份验证脚本都指向它。⛔ 不要因为"已归档"就当历史草案处置。
>
> 引用改写 **18 个文件 / 33 处 `docs/` 前缀文本 + 4 处脚本路径常量**：10 个 Kotlin（`AppSettings` + 5 个 renderer 主文件 + 4 个测试类）、`docs/technical-overview.md`、两份被移动文档自身的互引，以及脚本常量 `e46_golden_gen.py:32` / `e46_fog_harness.js:14` / `e46_phase_kinematics.js:20` / `e46_visual_driver.mjs:21`（这三份 js 里的 `filename: 'e46-tripod-fog-preview.html:script'` 是 **vm 栈标签**、非路径，按原样保留）。
> ⛔ 死链自检：`git ls-files -z | xargs -0 grep -In "docs/e46-tripod-fog"` → **只应剩本行这一条自指**（命令串本身），其余文件 **0 命中**（2026-10-14 实测；`logs_temp/` 与 `.workbuddy/` 是 gitignored 的一次性草稿，按规矩不追改，故按 `git ls-files` 扫而不是全树 grep——全树还会撞进 `output/` 里的浏览器 profile）。
> ✅ 再生脚本已在新路径**实跑通过**：`python docs/archive/verification/scripts/e46_golden_gen.py` 重写 `TripodFogGoldenTest.kt` 后 `git diff` 为空 ⇒ 路径迁移未改变任何对账数字。
> ⚠️ 未进 `CHANGELOG.md`：本轮是**纯文档移动 + 归档登记**，按本仓规矩（文档改动不入 CHANGELOG）不登记。
> `docs/` 根在本轮之后**入库的 Markdown = 3 篇**（`git ls-files docs | grep -E '^docs/[^/]+\.md$'` 实测：`technical-overview.md` 活文档、`conventions-adaptive-ui.md`、`visualizer-effects-list.md` 现役名册；**入库的原型 html = 0 份**）；另有另一在办会话新增、**尚未入库**的 `blackhole-*` / `e45-orbital-*` / `e47-snow-cedar-preview.html`，计数以实测为准，不在此定论。

## 第十轮（2026-10-14，1 个）—— 已落地并打附注 tag `v2.38.10`，真机 7 步验收全过

| 文档 | 判定依据 |
|---|---|
| `karaoke-picker-tv-focus-fix-plan.md` | ✅ **已落地**：所有者真机反馈的 K 歌页升降调 / 变速两处问题（「确定后遥控器再也选不中这两个按键」「调原调必须确定才生效、无法即时试听」），走方案 A + A4-①（`←`/`→` 换档即时试听、箭头降级为装饰）+ D2（preview 即时改状态、只有确定才落盘）+ D3（只改 K 歌页，MTV 页不动）。首轮真机 7 步里第 4 步红（`↑` 越出弹窗、`↓` 正常）⇒ 返工为「弹窗内三个节点逐方向显式钉 `up/down/left/right`」，同日复验 **7/7 通过**。随 **v2.38.10 / `versionCode 179`** 提交（`c850d35`）并打附注 tag。移动方式 = **`git mv`**，正文 §一～§7.3 **一字未删**，只在顶部加归档状态头 |

**归档时仍未闭合的事项**（⛔ 逐条留痕，归档 ≠ 已解决）：

1. ⏳ **高质量分离（Demucs）模式下 preview 是否即时可闻**未验证 —— 该路径走模型输出文件而非播放器
   `setPitch` / `setSpeed`，本案真机第 3 步判的是快速模式。若反馈"高质量模式下调音没反应"即为它。
2. ⚠️ **F-F 已被真机证伪**（API 22 创维 `9R54_G8S` 上 `AudioTrack.setPitch` 确实会变调）⇒ 不必另立 issue；
   但该结论只在**这一台**老电视上证过，其他 API 22 机型未覆盖。

> ⚠️ **归档 ≠ 权威转移**：本篇仍是本次修复的唯一方案依据，`app/src/**` 里 2 处 KDoc 引用
> （`KaraokePickerTvFocusScanTest` / `VocalPitchSpeedPreviewCommitTest`）与 §10.232 都指向它。
> ⛔ 尤其不要把 §7.1 那张钉位表"优化"回 `focusGroup + exit` —— 它已被真机证明只兜得住 DOWN；
> 要替换必须先真机重跑 §5 第 4 步。
>
> 引用改写 **3 个文件 / 3 处 `docs/` 前缀文本**：2 个测试类 KDoc + `docs/technical-overview.md` §10.232。
> ⛔ 死链自检：`git ls-files -z | xargs -0 grep -In "docs/karaoke-picker-tv-focus-fix-plan"` →
> **只应剩本行这一条自指**（命令串本身），其余文件 **0 命中**（2026-10-14 实测）。
> ⚠️ 未进 `CHANGELOG.md`：本轮是**纯文档移动 + 归档登记**，按本仓规矩（文档改动不入 CHANGELOG）不登记；
> 代码事实已在 `## [v2.38.10]` 段内（该段随 tag 冻结，后续缺陷只能开 `[v2.38.11]`）。
> `docs/` 根在本轮之后**入库的 Markdown = 3 篇**（`technical-overview.md`、`conventions-adaptive-ui.md`、
> `visualizer-effects-list.md`）；另有另一在办会话新增、当时**尚未入库**的 `blackhole-*` / `e45-orbital-*` /
> `e47-*` 方案与原型。
> ⚠️ **2026-10-15 更正**：本段「尚未入库」的表述已过期 —— `blackhole-*` / `e45-orbital-*` /
> `e48-desert-smoke-*` 早在 `14b4079`（Bump version to 2.38.11）即已入库，`e47-*` 已在第四轮归档。
> `docs/` 根的最新计数与逐项判据见**第十一轮**（保留本段原文只为留痕，不改写历史轮次）。

## 第十一轮（2026-10-15，3 个）—— 已落地并出货 v2.38.12，E49 三条真机缺陷已修

| 文档 | 判定依据 |
|---|---|
| `e49-birds-flock-plan.md` | ✅ **已落地**：§九 的 D1–D3 已全量移植为 Kotlin（`BirdsFlockRenderer.kt` + `BirdsFlock{Bakes,Flock,Math}.kt`），随 **v2.38.12 / `versionCode 181`** 提交（`f528249`，2026-10-15 17:00）。真机三条缺陷（① 近树与草丛**整条消失**、② 远树成一排等高竖棍、③ 栖鸟悬空）已修并由 owner 复测通过；**E47 雪松同款缺陷一并修**（D3 = 滚动带的 `ShaderBrush` 锚在画布原点，`drawRect` 的 `topLeft` 挪不动着色器 ⇒ 带子从未滚动、且 `TileMode.Clamp` 把 i≥1 的层折成一条平横带）。移动方式 = **`git mv`**，正文 §一～§十五 **一字未删**，只在顶部加归档状态头（⚠️ 原状态头「原型已验证、Kotlin 实现未开始」是**过期标记**，已替换） |
| `e49-birds-flock-preview.html` | 同一功能的 **K0 浏览器原型**（纯 Canvas 2D，11 项自检门禁 T1–T11 + 三档全绿）。⚠️ **它不是"历史草案"：它是本方案 §十 全部数字的唯一再生源** —— 由 `docs/archive/verification/scripts/e49_flock_harness.js` 在 `vm` 沙箱里驱动页面真实代码跑出，权威输出 = `docs/archive/verification/results/e49_flock_harness_final.txt`。改过被对账的数学 ⇒ 重跑该脚本并提交再生结果。移动方式 = **`git mv`** |
| `build_e49.py` | ⛔ **一次性脚手架（归档内唯一"哑弹"）**：它只写出了原型最初的 HTML 骨架（约 3.5 KB），真原型已在其上迭代到 **58 KB**。**运行本脚本会用 3.5 KB 的骨架覆盖掉那份 58 KB 的原型** ⇒ 破坏性、不可逆。已在文件头加「⛔⛔ 不要再运行」警告 + 指向方案/原型/实现/§10.235–§10.236 的导航。保留它只为追溯「原型是怎么起头的」 |

**归档时仍未闭合的事项**（⛔ 逐条留痕，归档 ≠ 已解决）：

1. ⏳ **K8 真机验收未走完**：§10.235 标题即写明「K1–K7 闭合，**K8 真机验收待所有者执行**」。本次 owner 复测覆盖的是**三条已报缺陷**（树/远树/栖鸟）与 E47 同款带子，**不等于 K8 全表通过**。若后续出现「某档鸟群偏稀/偏挤」「栖鸟位置怪」一类反馈，先查 §10.235 的 K8 清单。
2. ⛔ **`build_e49.py` 是归档内的可运行哑弹**（见上表）。它的写入目标已被 `doc_archive.py` 的机械改写同步成了 `docs/archive/e49-birds-flock-preview.html` ⇒ **从仓库根跑它就会覆盖归档里的 58 KB 原型**。⛔ 任何"批量重跑脚手架 / 清理归档"的自动化都要**显式跳过 `build_e49.py`**（`doc_archive.py` 的 `SKIP_DIR_PARTS` 只按**目录**排除，挡不住这个文件级特例）。
3. ✅ **E48「大漠 · 孤烟」已归档（本段更新于 2026-10-16，随 v2.38.13 提交）**：`docs/archive/e48-desert-smoke-plan.md` 与 `docs/archive/e48-desert-smoke-preview.html` 随 **v2.38.13 / `versionCode 182`** 一并入库（移动方式同为 `git mv`，正文一字未删，仅顶部加归档状态头）。落地实况 = `docs/technical-overview.md` **§10.241**（K1–K7 闭合 + 真机黑屏根因与修复）与 **§10.242**（复测通过与收尾）。引用同步：方案自身互引 ×2、`docs/technical-overview.md` ×2、`memory/e48-desert-smoke-preview-status.md` ×1、四个校验脚本的路径常量与注释（`e48_smoke_harness.js` ×2、`e48_visual_driver.mjs` ×2、`e48_trace_camel.py` ×2、`e48_ref_camel.py` ×1；⛔ `harness.js` 里的 `filename: 'e48-desert-smoke-preview.html:script'` 是 **vm 栈标签**、非路径，按原样保留 —— 与 E49 同一先例）。
   ⏳ 遗留：方案文首**四项悬置**（`occl = 0.345` / `softK = 1.06` / 判读位 readout 口径 / `idle0`·`idle1` 空窗偏长）仍按定稿现值冻结，未经所有者重新裁决不得改动。
4. ✅ **`.gitignore` 的 `__pycache__/` 已随 v2.38.13 提交**（同批还有会话级工具状态目录 `/.dumate/` 与 `/.tmp/`）。E48 线新增的 `.py` 校验脚本从此不会再往工作区吐未跟踪字节码。

> ⚠️ **归档 ≠ 权威转移**：本篇仍是 E49 的**唯一方案依据**（§十 全部数字的唯一再生源），`app/src/**` 里 4 处 `docs/archive/e49-birds-flock-*` 的 KDoc 引用、`AppSettings.kt` 的主题定义、§10.234/§10.235/§10.236 都指向它。⛔ 不要因为"已归档"就当历史草案处置。
>
> 引用改写 **9 个文件 / 15 处 `docs/` 前缀文本**：4 个 Kotlin（`AppSettings.kt` ×2、`BirdsFlockFlock.kt` ×1、`BirdsFlockMath.kt` ×2、`BirdsFlockRenderer.kt` ×2）、`docs/technical-overview.md` ×2、被移动文档自身互引（方案 ×2 / 原型 ×1）、`build_e49.py` ×2、`docs/archive/verification/results/e49_e47_device_verdict_2026-10-15.md` ×1。
> ⚠️ 另有 **6 处脚本路径常量必须手改**（`doc_archive.py` 看不见）：`e49_flock_driver.mjs` ×2、`e49_flock_harness.js` ×3（脚本把路径写成 `path.join(ROOT, 'docs', 'e49-…')` 的**三段字面量**，把扩展名列表放宽也匹配不到）、`e49_flock_harness_final.txt` ×1（harness 自身写出的 JSON `page` 字段）。⛔ `harness.js` 里的 `filename: 'e49-birds-flock-preview.html:script'` 是 **vm 栈标签**、非路径，按原样保留（与 E46 同一先例）。
> ⛔ 死链自检：`doc_archive.py verify` 报 **72 处**，逐条核对 `git show HEAD:<file> | grep` 后确认**全部为改动前既有**（`.workbuddy*/memory/*`、`CHANGELOG.md`、`.superpowers/`、`docs/archive/` 内的老文档），**E49 相关 0 处**（`grep -ci "e49"` = 0）。`docs/archive/README.md` 的 `starry-sky-*` 引用改动前后均为 6 处 ⇒ 未被本次移动波及。
> ⚠️ 未进 `CHANGELOG.md`：本轮是**纯文档移动 + 归档登记**，按本仓规矩（文档改动不入 CHANGELOG）不登记；代码事实已在 `## [v2.38.12]` 段内。
> `docs/` 根当前**入库的 Markdown = 5 篇**（`git ls-tree --name-only HEAD docs/` 实测口径：`technical-overview.md` 活文档、`conventions-adaptive-ui.md`、`visualizer-effects-list.md` 现役名册、外加 `blackhole-visualizer-plan.md` / `e45-orbital-plan.md` 两篇在办方案）；**入库的原型 html = 2 份**（`blackhole-preview.html` / `e45-orbital-preview.html`）。⚠️ E48 的方案与原型已于 **2026-10-16 随 v2.38.13 归档**（`git mv` 至 `docs/archive/`）⇒ 上文两句的数字已由「6 篇 / 3 份」改为「5 篇 / 2 份」，与第十轮尾部的旧表述不同，以本段实测为准。

## 第十二轮（2026-10-16，2 个）—— E48「大漠 · 孤烟」已落地并出货 v2.38.13，真机黑屏根因已定案

| 文档 | 判定依据 | 被谁引用（已改写） | 挂起决策 |
|---|---|---|---|
| `e48-desert-smoke-plan.md` + `.html` | ✅ **已落地并出货**：K1–K7 闭合，随 **v2.38.13 / `versionCode 182`** 提交（`f319e0a`，2026-10-16）。真机三条缺陷全修（① 烟团半径误把画幅宽当画幅高 ② 进入效果黑屏一下 = 逐行烘焙下标越界、整帧被丢 ③ 首帧空白 = 缺天幕兜底），所有者复测**无黑屏**、`E48 #1 2595x1220 HIGH sky=1 q-done 0ms`；release APK **25.69 MB** 已装机（`lastUpdateTime 14:21:42`） | `AppSettings.kt` 主题 KDoc（本来就按 archive 路径写，未被波及）、`docs/technical-overview.md` §10.237 / §10.241 / §10.242、`memory/e48-desert-smoke-preview-status.md` ×1 | ⏳ 方案文首**四项悬置**仍按定稿现值冻结（`occl = 0.345` / `softK = 1.06` / 判读位 readout 口径 / `idle0`·`idle1` 空窗偏长）⇒ ⛔ 未经所有者重新裁决不得改动 |

> ⚠️ **归档 ≠ 权威转移**：本篇仍是 E48 的**唯一方案依据**（§十 全部数字的唯一再生源 = `docs/archive/verification/scripts/e48_smoke_harness.js`，权威输出 = `results/e48_harness_final.txt`）。改过被对账的数学 ⇒ 重跑该脚本并提交再生结果。驼形两档（贴图 / 程序几何）的解剖对账源 = `e48_ref_camel.py` + `e48_camel_vs_ref.py`，真截图驱动 = `e48_visual_driver.mjs`。
>
> 移动方式 = **`git mv`**，但⚠️ 方案正文**不是纯移动**：开发各轮（2026-10-14 ~ 10-16）累计了大量未提交增补（HEAD 版 **1267** 行 → 归档版 **2437** 行，`git diff --name-status` 实测相似度 **R038** ⇒ 默认 `-M50%` 不认它是改名，`-M30%` 才认；原型 **R067**，默认阈值即可认）。本次提交把**最终版**整体带入，仅在顶部加归档状态头，正文一字未删。
>
> 引用改写 **8 个文件 / 12 处 `docs/` 前缀文本**：`docs/technical-overview.md` ×2、方案自身互引 ×2、`memory/e48-desert-smoke-preview-status.md` ×1、四个校验脚本的路径常量与注释（`e48_smoke_harness.js` ×2、`e48_visual_driver.mjs` ×2、`e48_trace_camel.py` ×2、`e48_ref_camel.py` ×1）。⛔ `harness.js` 里的 `filename: 'e48-desert-smoke-preview.html:script'` 是 **vm 栈标签**、非路径，按原样保留（与 E46 / E49 同一先例）。
>
> ⛔ 死链自检：`grep -rn "docs/e48-desert-smoke" .` 排除 `logs_temp/` / `.workbuddy-ai/` / `app/build/` 后**残留 0 处** ⇒ 全仓再无指向旧路径的活引用（`app/src/**` 的 KDoc 一开始就按 archive 路径写，未被本次移动波及）。
>
> ⚠️ 未进 `CHANGELOG.md`：本轮是**纯文档移动 + 归档登记**，按本仓规矩（文档改动不入 CHANGELOG）不登记；代码事实已在 `## [v2.38.13]` 段内。

## 第十三轮（2026-10-16，1 个）—— 仓库根清理顺带归档一次性补丁脚本

| 文档 / 文件 | 判定依据 | 被谁引用（已改写） | 挂起决策 |
|---|---|---|---|
| `patch_artists.py` | ❌ **使命已完成**：文件头自称「一次性补丁：艺术家同名合并 + 合唱艺术家拆分生效」，且把 `ROOT` 硬编码成本机绝对路径。目标实现 `util/ArtistSplitter.kt` 早已出货，补丁无从再打；全仓唯一入向引用是 `AGENTS.md` 的「根目录辅助脚本白名单」那句 | `AGENTS.md`（白名单从「three tracked helper scripts」改为「two」，并注明本篇去向与日期） | 无 |

> 移动方式 = **`git mv`**，内容一字未改（含那条过期的硬编码路径 —— 它是历史记录，改了反而失真）。落点选 `docs/archive/` 根而非 `verification/scripts/`：后者按本仓约定专放**浏览器原型验证脚本**，本篇是源码迁移补丁，不是验证工具；同层先例 = `build_e49.py`（同为一次性脚本）。
>
> ⚠️ 同轮还清理了**仓库根散件**（`.gitignore` 内、无引用、直接删除不入本表）：`build_k2_result.txt`（3 字节，仅一个 BOM）、`build_k4compile_result.txt`（60 字节，一行 `BUILD SUCCESSFUL` 残留）、`.orientation_icon_preview.png.artifact.json`（22 字节，图片工具占位，真正的 PNG 早已被清）。
>
> ⛔ 同轮清理中**保留**的 `audit_small_touch_target.py` / `check_chinese.py` **不是遗留**：两者仍被 `docs/conventions-adaptive-ui.md` 与 `docs/technical-overview.md` 引用，前者是活的无障碍尺寸护栏（正则会空转，它处理表达式尺寸），后者的三个 `net/*.kt` 目标文件全部存在。二者已于 **2026-10-16** 一并迁入 `scripts/`（根目录只留构建配置 / 文档 / 签名文件），移动后从项目根实跑复验：`--selftest` **7/7 PASS**、实跑 **454 个 `.kt` / 0 处违规**。
>
> ⚠️ 未进 `CHANGELOG.md`：纯文档移动 + 清理，按本仓规矩不登记。

## 第十四轮（2026-10-18，1 个）—— 所有者裁决：放弃夸克网盘接入路线

| 文档 | 判定依据 | 被谁引用（已改写） | 挂起决策 |
|---|---|---|---|
| `quark-drive-integration-plan.md` | ❌ **所有者明确结论、主动放弃**（2026-10-18 原话"接入夸克网盘路线冻结"）。硬阻塞由官方原文坐实：`open.quark.cn` 是**夸克小程序开发者平台**而非网盘开放平台 —— ① `app_id` 需**公司主体审批**、`client_id` 需小程序审批，个人/GPL 项目申请不到；② 交付形态是**小程序**不是独立 APK；③ 侧栏「文件／媒体／分享」全部标注**（建设中）**，今天没有网盘文件接口。⇒ 路线表 T1/T2 判死、T3 冻结；与 `aliyundrive-support-plan.md`（官方关闭第三方访问）**同类先例** | **无**（全仓 grep `quark-drive-integration-plan` 零命中；本篇是当日新建、当日归档，未及被任何源码 KDoc / `AGENTS.md` / `technical-overview.md` 引用）⇒ 无需改写引用 | ⏳ **Q4 未裁决**：是否投入 **WebDAV / Alist 通用后端**。⚠️ **放弃夸克 ≠ 采纳 WebDAV**，两个独立决策；§10 已留 WebDAV 落地要点（PROPFIND 仅 Depth 0/1 ⇒ BFS N+1、Basic 走请求头复用 `BackendAuthHeaders`、XML 必须禁 DTD 防 XXE、复用 `BaiduPanApi.AUDIO_EXTENSIONS`、创维 API 22 不信任 Let's Encrypt 的真机门槛，估算 6–8 人日）。<br>⏳ **M0 第 1 项未做**：`CloudDriveConfig.tokens` 泛型化 + `baiduConfigFlow` → `cloudDriveConfigFlow(type)`（`data/model/CloudDriveConfig.kt:13-14` 自带的债务注释）—— 不受夸克阻塞，且是 T5 的前置。<br>✅ **长期有效的否决**：绝不把 README §1.4 泄露的 `third_party_agent` + `cf134812e2de4032bd1cb7c3727e84b3` 内置进开源 APK（与路线是否放弃无关，勿"复用"）。 |

> ⚠️ **归档 ≠ 调研作废。** 本篇的三点保留价值：① §2.2 两条平台线对照（小程序 MD5 签名 / `api-mini-program.quark.cn` vs 网盘 SHA256 签名 / `open-api-drive.quark.cn`）**是官方正文证据**，下次有人提"接夸克/接阿里/接 115"可直接引，不必重走调研；② §3.2 的能力缺口 **G1–G8 是独立于凭据问题的技术事实**（无列目录接口、搜索死顶 100 条、返回体无时长/比特率/ID3、下载须带 Cookie、Range 未验证）—— 它们解释"当初为什么不建议做夸克专属后端"，凭据事实解释"现在为什么做不了"，⛔ 两件事别混；③ §10 的 WebDAV 要点是唯一仍可执行的产出。
>
> ⛔ **源码侧一行未改**：`CloudDriveType.QUARK` 仍是 `PLACEHOLDER`（灰显），`IMPLEMENTED` 仍只有 `BAIDU`。归档是纯文档动作，不产生任何代码变更，因此**不进 `CHANGELOG.md`**（按本仓规矩，文档改动不登记）。
>
> ⚠️ **移动方式 = 普通 `mv`，不是 `git mv`**：本篇创建于 2026-10-18 当日、**从未提交入库**（`git log` 对它零记录，`git status` 归档前后均为 `??`），无历史可保留。⇒ `docs/` 根**入库 Markdown 篇数不变，仍为 5 篇**（`git ls-tree --name-only HEAD docs/ | grep -c '\.md$'` 实测；第十一轮末那句口径继续有效）。唯一例外是顶部加了**归档状态头**、§8 标题与 Q1/Q2/Q4 三行按裁决结果回填，正文其余一字未删。


## 第十五轮（2026-10-19，1 个）—— 设置区整理方案落地完毕，✅ 归档

| 文档 | 判定依据 | 被谁引用（已改写） | 挂起决策 |
|---|---|---|---|
| `settings-reorganization-plan.md` | ✅ **已落地**：T1–T17 全部执行并逐个提交（2026-10-19，`bdfd4a2`…T17 提交），执行出入与数字对账集中在 `technical-overview.md` §10.249–§10.256，用户可感知变更在 `CHANGELOG.md` v2.39.0 段落（superseding 记录）。**superseding 细节**：§6-13 原案「设置页只读呈现 K 歌变调/倍速」被用户 2026-10-18 **推翻**为「保留播放页、不进设置页」；§6-13b 是唯一保留的未决项（见右列）。方案原文与实现的三处已知出入（T13 红名单 8 处 vs 方案估 5 处、T16 探针已是 HttpURLConnection 而非 OkHttp、EndpointEditor spec 加 `masked`/改名 `hintRes`）都以 §10.252/§10.255 为准 | 源码 KDoc / `AGENTS.md` / 其它 `docs/` **零引用**（归档前后全仓 grep 均无 `docs/settings-reorganization-plan` 旧路径残留，死链自证通过） | ⏳ **13b 未决**：`k_pitch_semitones` / `k_playback_speed` **要不要继续写 DataStore** —— 方案只把它们移出设置页呈现、未动 DataStore 读写链路；若后续裁决「运行态就该运行态」，另开任务删 key + `BackupData` 字段（⛔ 本轮不静默埋掉，显式留此）。⏳ 另有执行期事项待用户：V1–V18 真机走查（V16 竖屏两档 / V17 B1 对照 / V18 缓存三形态）与 `logs_temp/verify_t16.bat` 全量 Gradle 验证 |

> 归档为 `git mv`（历史保留）。归档状态头已加在文件顶部；正文一字未删（T13/T14/T15/T16 的打勾注记
> 与「⏳ 待用户」标注原样保留，供追溯）。


## 第十六轮（2026-10-22，3 个）—— 浅色主题收官 + 飞牛「列表 0 首」闭环，✅ 归档

> 本轮是**纯文档动作**（所有者明示「只操作文档，不操作代码」）：三次 `git mv` + 文件顶部归档状态头 +
> 必要的旧路径引用改写，**`app/src/**` 一行未改**。

| 文档 | 判定依据 | 被谁引用（已改写） | 挂起决策 |
|---|---|---|---|
| `light-theme-plan.md` | ✅ **已落地并出货**：主题地基 `59f2211` + 系统栏底色 `ef18161`，随 **v2.39.6** 出货；真机反馈又催出两轮补丁（§12 的 I11 三处对比度、I12 系统栏底色），2026-10-21 手机上验证通过。权威落码记录 = `docs/technical-overview.md` **§10.265**；版本条目 = `CHANGELOG.md` 的 `## [v2.39.6]` 段。门禁 = `ThemeContrastTest` 3 / `ThemeModeTest` 10 / `ThemeBackupCompatTest` 10 / `SystemBarColorTest` 4 例。⚠️ 原状态头「待真机验收」是**过期标记**，已被归档头取代 | `docs/technical-overview.md` §10.265 的开发计划指向 ×1、`Theme.kt` 的 `NasMusicColors` KDoc ×1 ⇒ **后者按所有者「只操作文档」要求保持原样未改**（该 KDoc 记为待办，见右列） | ⏳ `Theme.kt:154` 的 KDoc 旧路径已随本轮文档订正改为 `docs/archive/light-theme-plan.md`（不再保留死链）。⏳ 方案 §12 的 I10 真机 §8 视觉走查、G-03「α=0.85 聚焦底 + 白字」截图实测仍由所有者执行 |
| `feiniu-track-list-empty-improvement-plan.md` | ✅ **已落地并出货**：根因定为 **H1b**（单条字段类型异常中断整页解析），落地 T0 逐条隔离 + T1 安全访问器 + T7 失败原因上 UI，随 **v2.39.3**（`2b725d1`，2026-10-20）出货；`duration:"154100.5"` 由 `longOf` 解析（`FeiniuAdapter.kt:1393`）⇒ **T2/T3 未启用**。回归网 = `FeiniuAdapterTrackParseTest` 9 例。⚠️ 原状态头「尚未在真机复现确认」是**过期标记** | 与 `feiniu-diagnose.sh` 互引 **6 处**（正文 §0/§9.1 ×3/附录 B），已全部改为同目录相对写法（`feiniu-diagnose.sh`，`docs/` 前缀去掉）；`CHANGELOG.md` / `technical-overview.md` / `AGENTS.md` 零引用 | ⏳ §9.4「改码后 5 步复测」是给用户的操作清单，未见回填 —— 但 v2.39.3 已出货且后续版本未再报同类问题，按「已闭环」处理 |
| `feiniu-diagnose.sh` | ✅ **配套取证脚本随方案一起归档**：未被 `app/` 或任何构建脚本调用，属一次性诊断工具；对应方案已闭环。它仍是同类「飞牛列表为 0 / 搜索无结果」问题的首选取证手段（§9.2 决策表可复用） | 自身头部「对应 docs/…」已改为「同目录 …」；正文用法示例按原样保留（脚本现位于 `docs/archive/`，从仓库根调用需带 `docs/archive/` 前缀 —— 正文未改，此差异记录在此） | — |

> ⚠️ **移动方式 = `git mv`**（三份文件均已在库中，历史保留）；文件顶部各加归档状态头，正文**一字未删**，
> 原状态头以「过期标记」形式显式保留在下方而不删除（与第三轮、第十一轮同一处理）。
>
> ⛔ **死链自检**：`grep -rn "docs/light-theme-plan\|docs/feiniu-diagnose\|docs/feiniu-track-list"` 排除 `.git/` / `.box-agent/` 后
> **残留 1 处**（`Theme.kt:154`），是本轮「只操作文档」约束下**有意保留**的已知项，不是遗漏。
>
> 📌 **`docs/` 根口径**（`git ls-tree --name-only HEAD docs/ | grep -c '\.md$'`，HEAD 实测）：入库 Markdown **9 → 7 篇**
> = 活文档 2（`technical-overview.md` / `conventions-adaptive-ui.md`）+ 现役名册 1（`visualizer-effects-list.md`）
> + 在办方案 4（`blackhole-visualizer-plan.md` / `e45-orbital-plan.md` / `e50-qianli-jiangshan-plan.md` / `e51-lofi-city-plan.md`）；
> 入库 shell 脚本 1 → 0。⚠️ 上文第九～十五轮里「5 篇 / 4 篇」的旧计数一并作废，以本段为准。
>
> ⚠️ **不进 `CHANGELOG.md`**：按本仓规矩文档改动不登记，且本轮无代码变更。


## 第十八轮（2026-11-04，3 个）—— E51「像素城市」+ E52「旷野公路」双双定稿，归档

| 文档 | 判定依据 | 仍开放 |
|---|---|---|
| `e51-lofi-city-plan.md` | ✅ **已定稿**：上游 loficities.com 共 **58 个场景模块 = 57 座城市 + 1 个 `registry`**（100 行的注册表模块，非城市）⇒ **57 / 57 座全部落地**，一座不差；`SCENES_BUILT`(57) 与 `LofiScenes.build()`(57) 的 id 集合**完全一致**（无孤儿）；`focusX` **0 个**未回填。⭐ 方案文档自己末尾写明「P3 验收通过后 `git mv` 到 `docs/archive/`」⇒ 条件已满足 | ⏳ **A5 创维电视整场首跑**（E51 从未在目标电视上跑过） |
| `e52-highway-opengl-plan.md` | ✅ **已定稿**：E52 第二十三轮收口（牌面 / 护栏纯黑 + 天空参与雾 + 清屏色回上游纯白），owner 2026-11-04 裁决「**暂时定稿**」 | ⏳ 同上 + **E52 牌面验收 R1′ / R4′**（修复已落地，设备侧日志证实重建后牌面与护栏贴图全部重传；owner 看一眼路牌即可确认） |
| `e52-progress.md` | ✅ **已定稿**：E52 的进度 / 设备端验收 / 定稿裁决记录 | ⏳ 手机端验收 A4 / A6 / A7 / A8、R5~R8、D1 探针收尾（随定稿一并冻结，每项都有判据与截图文件名，见本篇） |

> 📌 **编号说明**：第十七轮（E52「Canvas 2D 路线作废」）的文档（`e52-slow-roads-canvas-plan.md` / `e52-highway-dev-progress-2026-10-31.md`）**已在本目录**，但那一轮的索引只在私有分支上 ⇒ 本轮接续编号为**第十八轮**。
> 私有分支 `feat/e51-private` 的 `docs/archive/README.md` 记的是**完整 18 轮**（含本轮 5 个：上面 3 个 + 两个 E52 原型 HTML）。

> 📌 **为什么这 3 篇在 `main` 的 `docs/` 根放了很久**：
> E51/E52 的**代码**按所有者 2026-10-22 裁决「不发布没有版权的代码」被剥离（2026-10-23 历史剥离完成）⇒ `main` 上只剩**文档**；
> 而文档本身**不敏感**（所有者 2026-11-04：「文档没有敏感内容，不需要完全隐藏，只有代码不开放即可」）
> ⇒ 现在按**定稿状态**归档。
> ⛔ **`main` 上仍不存在 E51/E52 的任何源码、测试、资产** —— 这是剥离后的既定事实，不是「待处理」状态。
> ⛔ 私有分支 `feat/e51-private` 是这两个效果的**唯一**实现所在（⛔ 永不推送）。

> ⚠️ **归档 ≠ 权威转移**：本目录里的文档**不再维护**，保留在此仅作历史追溯与决策依据。
> E51/E52 若要恢复或扩展，**事实层**（参数表 / 数学核 / 环境集 / 门禁体例）以本目录的对应篇目为准。

> ⚠️ **本目录里两个 E52 原型 HTML 只在私有分支上**（`e52-highway-preview.html` / `e52-highway-webgl-preview.html`）——
> 它们内含**上游 Slow Roads 的移植件**，⛔ 按所有者 2026-10-22「不发布没有版权的代码」的裁决**不进 `main`**。
> ⇒ 这三个文档里指向它们的引用（已统一改写为 `docs/archive/…` 形式，与私有分支对齐）在 `main` 上**必然是死链**；
> ⛔ **不要**为了消死链就把那两份原型拷进 `main`（那等于把上游移植件发到公开仓库）。

## 第十九轮（2026-11-06，3 个）—— E50「千里江山」定稿，归档

| 文档 | 判定依据 | 仍开放 |
|---|---|---|
| `shan-shui-inf-porting-plan.md` | ✅ **已定稿**：上游 `LingDong-/shan-shui-inf`（MIT，Copyright 2018 Lingdong Huang）**逐行移植全部落地**，并通过所有者真机验收（2026-11-06 原话：「效果很好，这个效果定稿了」）。呈现路径取**忠于上游**的 `QianliUpstreamRenderer`（绢白纸底 + 线描 + 单一世界空间 + 恒速 + **整幅 multiply**），旧的「分层带 + 三版设色」路径保留可切回（单一真源 `QianliRenderStyle.UPSTREAM_DEFAULT`）。⭐ 方案文档自己写明「原型验收后 `git mv` 到 `docs/archive/`」⇒ 条件已满足 | 无（开放项 O1–O9 全部收口，见下表） |
| `e50-qianli-jiangshan-plan.md` | ✅ **已定稿**（补充文档）：配色 / 运动学 / 分帧烘焙 / 后处理三段式 / 印章描摹 / 原型 harness / 门禁细节 / 真机验收单，全部落地并经真机验收 | 同上 |
| `e50-qianli-jiangshan-preview.html` | ✅ **已定稿**（v1.x **Canvas 2D 原型**）：生产实现已改为 Kotlin 移植层（上游路径），原型留在本目录作历史对照（其驱动脚本 `verification/scripts/e50_scroll_{harness.js,driver.mjs}` 的加载路径已同步改到 `docs/archive/`） | 同上 |

### 开放项 O1–O9 的收口结论（归档时逐条记录 ⇒ 决策依据不随归档丢失）

| 开放项 | 结论 | 落地依据 |
|---|---|---|
| **O1** 编号与 E45「黑洞」的关系 | **已定**：E50 占 `"50"`，与 E45 的 `"45"` 无冲突；「编号是历史档案不是资源」 | `VisualizerTheme.QIANLI_SCROLL` |
| **O2** 远处飞鸟剪影 | **不做**：与 E49「鸟群」撞车 ⇒ 先裁 D10（改用光尘），后按所有者 2026-11-06 裁定**连光尘一起去掉** | `technical-overview.md` §7.16 裁定② |
| **O3** 是否给印章加设置项 | **不加**（D9）：印章是唯一的自创保留项，**无开关** | `QianliSeal.kt` |
| **O4** 英文显示名 | **已定**：`Rivers and Mountains`（短版 ⇒ TV 列表不截断） | `res/values-en/strings.xml` |
| **O5** 印序 | **已定**：传统 **右上→右下→左上→左下**（扫 / 境 / 印 / 师） | `QianliSeal.kt` 的 `glyphs` 顺序 |
| **O6** v1.x 内存账（循环周期 `W`） | **已被 v2.0 取代**（分块流没有周期） | 文档内已标注 |
| **O7** 是否加极淡帆影 / 渔舟 | **已加**：上游 `boat01`（扁舟 + 舟上人物 + 斗笠 + 蓑衣）按裁定①**补移植** | `ShanShuiBoat.kt` |
| **O8** 树的种类 | **全搬**：`tree01`–`tree08`（`kind1`–`kind8`）按裁定①**补移植** | `ShanShuiTree.kt` |
| **O9** 内存缓解（水面高光 `waterHi × 0.75`） | **不做**：按裁定②**关闭自创的水高光** | `QianliUpstreamRenderer`（上游路径无此层） |

> ⚠️ **归档 ≠ 权威转移**：本目录里的文档**不再维护**，保留在此仅作历史追溯与决策依据。
> E50 若要恢复或扩展，**事实层**（上游逐行映射表 / 门禁体例 / 真机验收判据）以本目录的对应篇目为准。

> ⚠️ **这三篇的状态标记都已过期**（写着「尚未开工任何 K 任务」「2026-11-02 核对：`app/src/main` 零命中」）
> ⇒ 按本目录的**原则 1**：以 `CHANGELOG.md` / `technical-overview.md` §7.16 / 所有者结论为准。

> ⭐ **上游是 MIT 授权**（Copyright 2018 Lingdong Huang）⇒ 移植层**可再发布**
> ⇒ E50 代码在 `main` 与私有分支 `feat/e51-private` 上**逐字节一致**（⛔ 私有分支永不推送）。
> ⚠️ 与 E51/E52 不同：E50 的上游**有开源授权**，所以它的代码**在 `main` 上是公开的**（见 `AGENTS.md` 的授权判据）。

> ⚠️ **归档时的两处有意偏离上游**（所有者 2026-11-06 裁定，**已实现并有门禁**）：
> ① **远山墨色**改成与前景山同族（上游是 `getCol` 灰阶 [200,255] ⇒ 画面上像一片白）
>    ⇒ 终稿 =「半透明墨晕」（行底铺纸色 + 刻面墨色族 [100,140] / alpha 0.25，实测 RGB(206,196,175)）；
> ② **印章**是上游没有的唯一自创项（保留，朱砂原色、不参与 multiply）。
> ⇒ 详见 `technical-overview.md` §7.16.9 / §7.16.10 与门禁 G-PORT-10′ / U-GATE-7 / U-GATE-8。

## 第二十轮（2026-11-08，1 个）—— 所有者指示：酷狗概念版数据源评估方案归档（§4 决策树 C 分支）

| 文档 | 判定依据 | 被谁引用（已改写） | 挂起决策 |
|---|---|---|---|
| `kugou-lite-source-plan.md` | ❌ **所有者指示归档**（原话「这个文档归档吧」，2026-11-08）⇒ 落在本篇 §4 决策树的 **C 分支「不新增源」**。⚠️ **这不是「已开工」也不是「已完成」**：本篇是**可行性评估方案，全程未开工** —— S0 取证探针未跑、P1–P3 未落地、§14 的 D1–D5 未裁决。⚠️ 严格说「永久放弃」是本篇 §4-C 的**自述语义**，所有者原话只有「归档吧」⇒ 记此以免日后被误读成「已排期」或「已做完」。移动方式 = **`git mv`**（历史保留），正文 §0–§14 与附录 A/B/C **一字未删**，只改状态头 + 加 V1.2 版本行 | **零引用**（2026-11-08 实测：`git ls-files` 全量扫 `docs/kugou-lite-source-plan` 仅命中本篇自身；另以 `酷狗概念版` / `KuGouMusicApi` / `kugou-lite` 三个关键词扫 `docs/`、`app/src/**`、`AGENTS.md`、`CHANGELOG.md`，**无任何外部文档 / 源码 KDoc 指向本篇**）⇒ 无需改写引用 | ⏳ **D1–D5 五项待裁决 + §2.3 的 S0 取证七项全未做**（逐条见下） |

**归档时仍未关闭的事项（⛔ 归档 ≠ 已解决，逐条留痕；恢复推进先答这几条）**：

1. ⛔ **D1 目的未裁**：这份方案究竟是「稳定兜底取链」还是「酷狗官方目录」？（本篇建议：目录 —— 因为取链上 A 路线是**负增量**，洛雪 `kg` 已实测能出真 FLAC）
2. ⛔ **D2 未裁**：是否接受「新增一格非官方通路」进**公开** main？（本篇判断：与 Meting / 洛雪同类可接受，但需明说；本仓 2026-10-23 起为 PUBLIC）
3. ⛔ **D3 路线未裁**：A（Kotlin 原生直连官方匿名接口）/ B（自建 KuGouMusicApi 服务）/ C（不新增源）三选一 —— **本轮归档落在 C**，故这条按「当前不做」记；⛔ **但不是「A / B 两条路线被否决」**。
4. ⛔ **D4 未裁**：若日后走 B，是否要把「自建 Node 服务」写进官方部署文档（NAS Docker）？
5. ⛔ **D5 未裁**：榜单 / 推荐 UI 是否值得为**单一平台**做？（本篇提醒：要做就得做成**平台无关的目录卡**，否则其它平台会要求同等待遇）

**另有两块「一次都没做」的工作**：

6. ⛔ **§2.3 的 S0 取证七项全部未做**：概念版 lite 的实际码率 / `magic_*` 质量串映射 / 酷狗 `hash` 与 Meting-kugou `id`、洛雪 `kg` `musicInfo.hash` 是否同一 id 空间 / 直链 URL 的时效参数与有效期 / `User-Agent` 与 Referer 依赖 / 风控与限速表现 / Vercel 与公共镜像形态的可用性。⇒ §2 的上游事实**全部只是仓库页与 blob 页的抽取摘要**（本机直连 raw / jsdelivr 被网络拦截，未逐字节读源码、未实跑任何端点），⛔ **不得当既成事实写进代码注释**。
7. ⛔ **P1–P3 未落地**：新源未注册、`kugouLiteEnabled` 开关不存在、§6 的**接线点 1–11 全未做**、§11.2 的**门禁一条未立**（含「档位不下降」这条硬红线）。⇒ 若日后恢复，从 §6 的 11 条接线点全集 + §11.2 的 7 条门禁入手；⛔ 不要漏任何一条 —— 漏一条**不编译报错**，只会**静默串味**（关掉别的源会把新源一起藏了 / 下载落库分类错）。

**恢复推进时的两条「不要重蹈」**：

- ⚠️ **附录 C 的通路矩阵半衰期以周计**（社区源失效是常态：12 个候选里 7 个当前不可用；且 kw / mg 在 Meting 上无 HTTP 实测，那两行的「1 条」只是**上界**）⇒ 引用「酷狗 7 条 / 酷我 1 条」这类数字**必须重跑 L3 探针**，⛔ 不要抄进代码注释当长期事实。
- ⚠️ **§4-C 的「永久放弃」是本篇的自述语义**，不是所有者的原话 —— 所有者 2026-11-08 的原话只有「这个文档归档吧」。⇒ 别把本轮的归档读成「A / B 两条路线被否决」。

> 引用改写 **0 处**（全仓无外部指向本篇的引用）⇒ 死链 **0 新增**。
> ⚠️ 文内两处**计划产物路径从未存在**（`scripts/kugou/probe.sh`、`verification/kugou_lite_s0.txt`）—— 那是 §12 表格里的**未开工产出**，不是死链。
> ⚠️ 未进 `CHANGELOG.md`：本轮是**纯文档移动 + 归档登记**，按本仓规矩（文档改动不入 CHANGELOG）不登记；无代码变更。
> 📌 **`docs/` 根口径**（2026-11-10 实测 `git ls-tree --name-only HEAD docs/ | grep -c '\.md$'`）：入库 Markdown **11 → 11 篇** = 活文档 2（`technical-overview.md` / `conventions-adaptive-ui.md`）+ 现役名册 1（`visualizer-effects-list.md`）+ 在办方案 6（`blackhole-visualizer-plan.md` / `e41-globe-opengl-plan.md` / `e45-orbital-plan.md` / `stellar-spectrum-plan.md` / `e53-run-and-gun-survey.md` / `e54-run-and-gun-survey.md`）+ 其它 2 篇（`开源横版卷轴游戏总表_核验报告.md` / `开源横版卷轴游戏总表_更新版.md`）。⚠️ 上文各轮里的旧计数一律以本段为准。
> ⚠️ **本段口径已被 2026-11-11 的第二十八轮取代**（Markdown 11 → **4 篇**）⇒ 以**第二十八轮**末尾的实测口径为准。
> 📌 **2026-11-10 变更**：本段原为「11 → 10 篇」（在办方案 5）⇒ 第二十五轮把 `e54-contra-porting-plan.md` 归档后，
> 在办方案少 1 篇（`e54-contra-porting-plan.md` 出根）、但 `e53-run-and-gun-survey.md` 仍在根（见下条）⇒ 净数不变（11 篇）。
> ⚠️ **`e53-run-and-gun-survey.md` 是 `e54-run-and-gun-survey.md` 的旧版重复件**（E53 编号时代的那一份，blob 与
> 2026-11-07 改名前的归档件**逐字节相同**；2026-11-08 一次"与私有分支对齐"的同步把它误放回了根目录）
> ⇒ 与 `E54 生态地球` / `E55 街机合集` 的编号互相混淆，**建议清理**（删除或归档留档），⛔ 待所有者裁决。
> ✅ **已裁决（2026-11-11）**：所有者选择**直接删除**（不是归档留档）⇒ 该文件已从仓库移除，见**第二十八轮**。

## 第二十一轮（2026-11-08，1 个）—— E54「生态地球」定稿归档（随 v2.39.14 出包）

| 文档 | 判定依据 | 被谁引用（已改写） | 挂起决策 |
|---|---|---|---|
| `eco-globe-webview-plan.md` | ✅ **已落地并定稿**：E54「生态地球」随 **v2.39.14 / `versionCode 199`** 出包（本地包，⛔ 未推送）。Phase 0~4 全部闭合：新主题 `ECO_GLOBE`（与 E41「世界」**并列**，非子模式）+ `EcoGlobeRenderer`（WebView + three.js r160）+ 16 个 GLB / 6 张贴图全部离线内置 + 三份 three.js 库**复用** `assets/globe/`（零重复打包）+ 运行时**零网络**。⚠️ 真机第 1 轮暴露的两个问题（① **动物一只都没出来** —— 生成页面时删掉 ESM 具名导入 `import { clone as cloneSkeleton }` 却没补回**局部绑定** ⇒ 摆位抛 `ReferenceError` 被业务 catch 吞成「加载失败，已跳过」；② 画面上的演示页文案）**均已修复并复测通过** ⇒ 方案文档不再是进行中的活文档。移动方式 = **`git mv`**（历史保留），正文 §一～§十二 **一字未删**，只改状态头 + 加 v1.2 版本行 | **8 处引用 / 6 个文件**（`app/src/eco-upstream/build_loaders.mjs` ×1、`AppSettings.kt` ×1、`EcoGlobeRenderer.kt` ×1、`docs/technical-overview.md` ×2、`docs/visualizer-effects-list.md` ×1、`scripts/build_eco_globe_page.py` ×1）⇒ 全部改写为 `docs/archive/eco-globe-webview-plan.md`；**裸文件名引用 0 处**（2026-11-08 `git grep` 实测：旧路径零残留）⇒ 死链 **0 新增** | ✅ **手机真机逐项判读已由所有者确认通过（2026-11-11：「已经验证过了，定稿了」）** —— §7.2 的骨骼步态 / 四季 / 龙卷风 / 音频驱动 / 零网络五项**已关闭**。⛔ **电视端仍黑屏**（E41 同源的**宿主**问题，§10.215）—— ⚠️ **不是本方案的未决项**，是 WebView 宿主在该机上的既有限制；原生 GL 重写路线已于 **2026-11-11 归档不实施**（见 `docs/archive/e41-globe-opengl-plan.md`）⇒ 该限制**长期存在，不再有在办方案** |

**归档时仍未关闭的事项（⛔ 归档 ≠ 已解决，逐条留痕）**：

1. ⛔ **电视端黑屏**：E41 与 E54 共用同一宿主路径（Compose `AndroidView` 承载的 WebView 在创维电视上只画首帧）⇒ 本方案**不做电视兼容**（§4.3，零收益）。原定的解法 `docs/archive/e41-globe-opengl-plan.md`（原生 GL 重写）已于 **2026-11-11 由所有者裁决归档不实施**（效果无法保证与现役 WebView 版一致）⇒ **该限制长期存在，不再有在办方案**。
2. ✅ **`stellar-spectrum-plan.md` 的命运已落定**：**2026-11-11 归档**（不开发）⇒ 原文「未落地要素清单（§0.4 的 A/B/C 三分类）⇒ 命运尚未落定 ⇒ 留在根目录」的判断**已作废**；⛔ 但**不要把它的归档读成「频谱线全部收工」** —— 它描述的是一个**从未开工**的独立效果（枚举拟名 `STELLAR_SPECTRUM`，从未进 `AppSettings.kt`）。
3. ✅ **`docs/archive/globe-present.html` 已归档**，但仍是 E54 页面生成器的**唯一再生源**（`scripts/build_eco_globe_page.py` 从它幂等生成 `assets/eco-globe/{index.html,globe.js}`）⇒ 保留归档路径，不得手工改产物。

## 第二十二轮（2026-11-08，2 个）—— 所有者裁决：E55「夜城天际」放弃，视觉调性不符预期

| 文档 | 判定依据 | 被谁引用（已改写） | 挂起决策 |
|---|---|---|---|
| `e55-cityscape-port-plan.md` | ❌ **所有者 2026-11-08 主动放弃**（原话「算了，这个不做了，不好看」⇒ **视觉调性不符预期**）。方案本身**完全可行**：上游 `@marianmeres/cityscape`（MIT）架构清晰、HTML 原型已出 —— 但所有者在查看原型后判定效果**不符合期望**，遂放弃。原路径 `e55-cityscape-port-plan.md`；本文件从未入库（untracked 时直接移入 archive） | **零引用**（`grep -rIn "e55-cityscape-port-plan" docs/ AGENTS.md CHANGELOG.md` → 除 README 本行外 0 命中；HTML 预览里提到的「上游源码 `cityscape-master`」是指 `D:\hxzhang\...\cityscape-master`，不是对本文件的引用） | ⚠️ **两个**已识别但未开洞的开放项：① 上游可移植性已通过原型间接验证，但**从未进入 NASMusicTV 代码库** ⇒ 未来若要做类似"城市夜景"主题，可从本方案借鉴架构而非重走调研；② `docs/archive/tendrils-visualizer-plan.md`（11-09 亦随归档）**已建议占用 `"55"` 编号**但它当时写的是 `TENDRIL`。⚠️ **2026-11-09 追记**：所有者选择方案 A 再次放弃 E55 藤蔓（GPGPU 路线被实测证伪，见该文头部及附录 A）⇒ 本开放项已成死项，**E55 编号现无归属** |
| `e55-night-city-skyline-preview.html` | ❌ 配套 HTML 原型，与方案一同归档。上机前的最后一轮 review 暴露了致命问题：**楼房高度跳变**（bass `1 + fakeBass * 0.25` 逐帧调制楼高）与现实矛盾（新出现的楼可以高低各异，但已出现的场景内楼高必须恒定）—— 改完后我们要重新审视整体调性，所有者裁决不值得继续投入。原路径 `e55-night-city-skyline-preview.html`；从未入库（untracked 直接移入 archive） | **零引用**（浏览器打开即用的工具，不是被代码引用；`grep -rIn "e55-night-city-skyline-preview" .` → 除自身与 README 本行外 0 命中） | 无（原型只用于当初的视觉评审；未来做类似城市夜景需重新出原型） |

> ⚠️ **移动方式 = 普通 `mv`，不是 `git mv`**：本批两份文档创建于本轮（2026-11-08），**从未提交入库**（`git ls-files --error-unmatch` 报 `did not match any file(s) known to git`，`git status --porcelain` 显示 `??`），无历史可保留 → 与第七轮 `deskworlds-port-feasibility.md`、第十四轮 `quark-drive-integration-plan.md` 同先例。文件头部已加归档状态说明（HTML 走 `<!DOCTYPE html><!-- ... -->` 注释，md 走正文顶部引用块）。
>
> ⚠️ **E54 与 E55「夜城天际」容易混淆的编号澄清**（同一日、同一 docs/root 出来的）：
> - **E54** = `ECO_GLOBE`「生态地球」—— WebView + three.js r160，已在 `VisualizerTheme` 枚举中，2026-11-08 随 v2.39.14 出货，主题代码存在。
> - **E55** = 本批归档的 `e55-cityscape-port-plan.md` —— 从未进入 Kotlin 代码，`VisualizerTheme` 枚举里**没有** `NIGHT_CITY` 成员 ⇒ 方案主文档的场景描述（windows 亮灭、地平线喷雾等）已经完成，但被所有者判定"不好看"而放弃。
> - 两者都于 2026-11-08 归档，但命运完全不同（E54 shipped / E55 abandoned）⇒ 后续文档历史下笔常混淆，⚠️ 显式记录在此处。
>
> ⚠️ 未进 `CHANGELOG.md`：本批为**纯文档移动 + 所有者裁决**，按本仓规矩（文档改动不入 CHANGELOG）不登记；无代码变更。
>
> 📌 **`docs/` 根目录计数**（11-08 本轮归档后）：入库 Markdown 0 篇新增；`tendrils-visualizer-plan.md` 仍留在 `docs/` 根（活方案，与 E55 cityscape 的 `ordinalLabel="55"` 不同主题 ⇒ 同时存在是历史事实，不冲突）。
>
> ⚠️ **2026-11-09 追记（第二十三轮）**：该活方案 `tendrils-visualizer-plan.md` 已随 **E55 藤蔓放弃**（所有者选方案 A；原生 GLES GPGPU 路线被 Phase 0 实测证伪）一并归档 ⇒ `docs/` 根回落 **3 篇 Markdown**（2 篇活文档 + `visualizer-effects-list.md` 现役名册）。

## 第二十三轮（2026-11-09，1 个）—— 所有者裁决：执行方案 A，放弃 E55「藤蔓」

| 文档 | 判定依据 | 被谁引用（已改写） |
|---|---|---|
| `tendrils-visualizer-plan.md` | ❌ **所有者选择方案 A，放弃 E55 藤蔓**（A/B/C 三案裁决后立即执行、无附加条件）。既非「无法实现」也非「暂时不排期」：方案本身（v1.0 同日）已完成上游 MIT `tendrils` 源码审查 + 三段 pass 数学分析；**Phase 0 真机实测（v1.1）将原生 GLES GPGPU 路线证伪**——创维 9R54_G8S 上 `EXT_color_buffer_float` 上报 true 但**浮点 FBO 渲染目标不可用**（float / half 全为 `GL_FRAMEBUFFER_UNSUPPORTED`，显式内部格式变体纹理创建亦失败；6 变体矩阵见附录 A.3）；GLES3 + `#version 300 es` fallback 同样无效（附录 A.4：shader 链接正常但浮点渲染仍不可）。Bench 稳态 42.7 FPS 证明渲染管线健康，缺的恰好是 GPGPU 唯一必要能力。原文一字未删；附录 A.5 的 A/B/C 路线与 A.6 复测指引仍可作未来重估种子 | 2 处（见下） |

> **移动方式 = 普通 `mv`（非 `git mv`）**：本文件创建于 2026-11-08（第二十二轮同日），**从未提交入库**（`git status` 显示 `??`、`git ls-files --error-unmatch` 报 not known to git），无历史可保留 → 与第七轮 `deskworlds-port-feasibility.md`、第十四轮、第二十二轮先例相同。文件头部状态栏已改「已归档」，末尾追加 V1.2 变更记录（E55 编号归属说明 + 可复用资产说明：`output/tendrils-probe/` 与 `logs_temp/tendrils_probe_es3_r3.log` 为 gitignored 不入库；上游 MIT 源码 `D:\hxzhang\MyGithubSoftware\NasAudio\tendrils-master` 可供类似 GPGPU 移植调研重估）。

**归档时遗留（⛔ 归档 ≠ 已解决，逐条留痕）**：

1. ⛔ 无需闭环项：方案 A 整体放弃，无未完工代码、无未验证验收。保留的是**未来种子**：① 若再做「有机粒子流场」类主题，**方案 B（CPU 物理 + GL 点/线渲染）** 是本电视上唯一可行路径（工作量与画质取舍需另评，届时按 Appendix A.5 决策）；② 电视端 GPU 唯一可用 FBO 渲染目标 = **RGBA8**（附录 A.3 控制组 + 矩阵）⇒ 硬件级事实，未来任何主题都不应依赖浮点渲染目标。
2. ⛔ **E55 编号已无归属**：2026-11-08 E55 夜城天际放弃 → 2026-11-09 E55 藤蔓放弃 ⇒ `"55"` 可用但未指派任何主题。日后启用须与所有者确认新主题归属；⚠️ **勿单凭编号推断主题**（两个 E55 候选均已放弃，但效果名册不受影响——E55 从未进入 `VisualizerTheme`）。

> 引用改写 **2 处 / 2 文件**：`docs/archive/e55-cityscape-port-plan.md` ×1（头部 ⭐ 行：路径改归档路径 + 11-09 追记）、`docs/archive/README.md` 第二十二轮表格 ② 列 ×1（活方案 → 同批归档）。📌 计数注后追加 1 段状态补记（本轮之历史记录佐证，非引用改写）。裸文件名 0 处。死链 **0 新增**（终检：全仓 `docs/tendrils-visualizer-plan` 旧路径引用为 0，除本节自引说明外）。
> ⚠️ 未进 `CHANGELOG.md`：本轮为**纯文档移动 + 所有者裁决**，按本仓规矩（文档改动不入 changelog）不登记；无代码变更。电视探针已 force-stop，真机已恢复原状。

## 第二十四轮（2026-11-09 定稿 / 2026-11-10 归档，1 + 1 组）—— 全库代码审查 154 项落地并出货 v2.39.16

| 文档 / 目录 | 判定依据 | 说明 |
|---|---|---|
| `NASMusicTV-代码审查报告-2026-11-09.html` | ✅ 审查闭环：154 条全部落地，v2.39.16 已出货 | 终稿（自审阶段修掉统计口径 / 路径断行 / 版式共 6 处缺陷，见 `verification/code-review-2026-11-09/report-tools/`） |
| `verification/code-review-2026-11-09/` | 同一批的**证据与可复现材料** | 30 个落地补丁 + 5 个报告工具 + 6 张自审截图 + 工单 JSON + 索引 `README.md` |

**为什么归档**：报告自 2026-11-09 21:57 定稿后未再变更，154 条已全部落成代码并通过编译 / 单测 / lint 三关。
`logs_temp/` 是 gitignored 目录，其中的工单 JSON 与补丁脚本是**唯一可复现证据** ⇒ 沿用
2026-09-20「验证证据迁移」先例：**复制**入版本控制，原件留在 `logs_temp/` 原样不动（未 `mv`、未改名）。

**落地摘要**：源码 135 文件改动；新增门禁 `PhotoTransitionClipGateTest`（7 用例）与
`LyricsLineChangeExitTest`；`testDebugUnitTest` 2906 用例全绿；交付
`output/apk/NASMusicTV-release-v2-39-16.apk`（44,413,340 字节，SHA256 `4e5d3de0e125…`）；
本地提交 `de2f233`（未 push）。

**三条「审查建议没有照做」**（复盘重点，详见该目录 `README.md` §2 与 `technical-overview.md` §10.374）：

1. **M50 否决** —— `drawLinPoly` 复用 shader + `setLocalMatrix` 与 `TripodFillMechanismGateTest` G2
   的实机红线同路（创维 E46 / API 22，多顶点凹/自交路径 + 矩阵变换，80 帧 0 像素）⇒ 保持逐帧新建；
2. **M55 收窄** —— 行时长只在 `endTime <= startTime` 时兜底，否则 50ms 真实短行会被抬出 `micro` 档；
3. **M16 采纳但改测试** —— B 站直链白名单上线后，原用 `example.com` 的造数全部失效 ⇒
   换真实 CDN 主机 + 补「外部域 / 内网地址」两条负样本。

⚠️ **未新增 `CHANGELOG.md` 条目**：本轮为纯文档/证据归档；代码改动已随 v2.39.16 记入 CHANGELOG。
引用改写 1 处（`docs/technical-overview.md` §10.374 增补归档路径），报告 HTML 内 0 处。

## 第二十五轮（2026-11-10，1 个）—— E54「街机合集」第一阶段定稿归档（main 侧镜像）+ 名册补登

| 文档 | 判定依据 | 说明 |
|---|---|---|
| `e54-contra-porting-plan.md` | ✅ **已交付**：第一阶段（Phase 0 + Phase 1）落地并经四轮真机反馈修复，交付版本 **v2.39.17 / versionCode 202**（2026-11-10） | 变更记录见 `technical-overview.md` §10.375–§10.377；离线诊断与补丁工具留档 `verification/e54/`（**在本地私有分支上**，随该分支归档） |

**归档的是什么**：本文件是 **main 侧镜像 v1.2**（其状态行「待开发」是**过期标记**）；**权威定稿版 v1.3**
在本地私有分支 `feat/e51-private` 上、**同一路径** `docs/archive/e54-contra-porting-plan.md` 存着
⇒ 两分支同路径不同内容，回滚/比对时注意。

**本轮同时补齐的「公开安全外壳」（方案 §5.2 落点分工里要求进 main 的那一半）**：

| 内容 | 落点 | 本轮状态 |
|---|---|---|
| 枚举项 `ARCADE_GAMES` + 显示名「街机合集」+ 占位号 `"55"` + `Tier.ADV` | `main` | ✅ 补齐 |
| 双语字符串、`arcade.enabled` 开关、`publishable()` 过滤 | `main` | ✅ 补齐 |
| 工厂**回落**分支 `-> CircularRingRenderer()` | `main` | ✅ 补齐 |
| 计数门禁 G1~G5 更新 | `main` | ✅ 补齐（28 → 29） |
| 工厂**真实**分支、`visualizer/arcade/**`、图集、sim、bot、8 关内容 | 私有分支 + 覆盖层 | ⛔ 按设计留在私有侧 |
| `app/src/e54-upstream/**`（上游快照） | 本机 gitignored | ⛔ 按设计不入库 |

⇒ 效果名册 `docs/visualizer-effects-list.md` 同步补登 `| E55 | ARCADE_GAMES | 街机合集 ⚠️ |`
（29 套 / ADV 19 套；公开版可选仍是 26 套 —— 该项被编译期开关整个过滤掉）。
✅ 编号 `"55"` = **E55 街机合集**（2026-11-10 所有者裁定「按已开发完成代码中既有的现实来确认」= 枚举
`ARCADE_GAMES` 的 `ordinalLabel`）；`"54"` 归 `ECO_GLOBE`「生态地球」，⛔ 不改回 `"54"`。
⚠️ 脚本与历史文件名仍带 `e54_` 前缀（`scripts/e54_*.py`、标记区 `E54-POOL10`、`app/src/e54-upstream/`）——
那是脚本 ↔ 文档的契约，**效果编号改 E55、文件名不动**。

**同时补齐方案 §5.3 的覆盖层登记**（否则「在 main 上本地编译也携带隐藏分支效果」这条链对 E54 是断的）：
`scripts/sync_private_overlay.py` 的 `SHADOWED_JAVA` / `SHADOWED_ASSETS` 加 `visualizer/arcade` 与
`assets/e54_arcade`，本机 `~/.gradle/init.d/10-nasmusic-e51-local.gradle` 的 `E51_TRACKED` 加
`com/nasmusic/tv/visualizer/arcade/**` ⇒ `sync_private_overlay.py --check` 漂移 **0 处**。

**归档时遗留（⛔ 归档 ≠ 已解决，逐条留痕）**：

1. ⛔ **确认键打断无实际入口**（W9 / D4 半落地）：`ArcadeInputQueue.requestInterrupt()` 无 UI 调用方。
2. ⛔ **T6 卫生门禁未扩扩展名**：`UpstreamOriginalsHygieneTest` 仍只扫 `.js/.mjs`，未覆盖 `.c/.h/.s/.asm`
   ⇒ 对 `app/src/e54-upstream/` 的保护尚不完整。
3. ⛔ **`UPSTREAM.md` 落在 gitignored 目录**里 ⇒ 不入仓；长期 NOTICE 由 `docs/archive/e54-sprite-attribution.md` 承担。
4. ⛔ **§0.4 的上游镜像未迁 `logs_temp/`** ⇒ `e54_uefi_contra_probe.py --offline` 仍不可用。
5. ⛔ **私有分支那一份 `scripts/sync_private_overlay.py` 尚未同步本轮的 arcade 登记**（两分支此刻脚本内容不一致）。
6. ⚠️ **main 上仍含「魂斗罗」/ `UEFI_Contra` 字样**（本文档标题与 §5.2 的硬检查原文）—— 方案 §5.2 的硬检查只约束
   **shell 提交**，但文档本身作为来源标注带这些词；是否在公开分支保留该措辞 ⇒ **所有者裁决**。

引用改写 **3 处 / 2 文件**：`.gitignore` ×2（`e54-contra-porting-plan.md` → `docs/archive/e54-contra-porting-plan.md`）、
`docs/e54-run-and-gun-survey.md` ×1（同上）。裸文件名 0 处。死链 **0 新增**。
⚠️ 未进 `CHANGELOG.md`：本轮公开包**用户可见行为不变**（新增项被编译期开关整个过滤掉，公开版可选仍是 26 套），
按本仓规矩不登记；代码改动记在 `technical-overview.md` §10.378。

> ⭐⭐ **2026-11-10 第三次所有者裁决 —— 上面这一轮的两条落点口径已被推翻**
> （原话：「魂斗罗应该是公开的，在 main 分支下的」；落地 **v2.39.18 / versionCode 203**）：
>
> 1. ⛔ 「工厂真实分支、`visualizer/arcade/**`、图集、sim、bot、8 关内容 —— ⛔ 按设计留在私有侧」
>    **已作废**：这些**全部并入 `main`**（14 个源文件 + 6 个测试 + `contra_atlas.png`），
>    `arcade.enabled` 缺省改 `true` ⇒ **公开版可选 26 → 27 套**。
> 2. ⛔ 「§5.3 覆盖层登记加 `visualizer/arcade` / `assets/e54_arcade`」**已反向撤销**：
>    arcade 不再是隐藏分支物化 ⇒ `sync_private_overlay.py` 的 `SHADOWED_JAVA` / `SHADOWED_ASSETS`
>    与本机 init 脚本的 `E51_TRACKED` 都**删掉**了对应条目（不删会让 `main` 的新源码被覆盖层旧副本顶掉），
>    重跑同步后 `--check` 漂移 **0** 处。
> 3. ⛔ 遗留项 1（确认键打断无入口）—— 所有者 2026-11-10 裁决「不需要操作」⇒ **不是缺口**，本轮起作废。
> 4. ⚠️ 遗留项 6（main 上仍含「魂斗罗」/ `UEFI_Contra` 字样）—— 所有者裁决「当然保留，魂斗罗应该是公开的」
>    ⇒ **明确保留**，不再是待裁决项。
>
> 改判细节见 `docs/technical-overview.md` §10.381 与归档方案 §5.2 / §5.3 的补记。

## 第二十六轮（2026-11-10）—— 两分支**文档**逐字节对齐（合并 §10 编号撞车）

**所有者裁决**（2026-11-10）：「两分支 文档类的内容，应该保持一致，例如：technical-overview.md，应该都一样才行。」

**问题根因**：两个分支各自独立追加 `technical-overview.md` 的 §10 ⇒ **同号不同内容**
（`§10.374–§10.378` 五节各有两版：main = 代码审查 + main 侧落地 + 名册约定 + 编号定案 + 公开分发裁决；
私有分支 = 街机合集三轮 + 编号定案 + 公开分发裁决）⇒ 文档在两分支**对不上**。

**处置**（按 AGENTS.md「写一份 → 覆盖到私有分支」，⛔ 不 cherry-pick、不顺延编号）：

| 文档 | 合并方式 |
|---|---|
| `docs/technical-overview.md` | 两侧内容**合成唯一序列** §10.374–§10.382，一条不删；节内互引同步改写 |
| `docs/archive/e54-contra-porting-plan.md` | 取 main 的「一次性全量」正文 + 私有分支的**四轮落地纪实头部** ⇒ v1.3，两分支同一份 |
| `docs/archive/README.md` | main 是超集（多出第二十二～二十五轮）⇒ 以 main 为准 |

**单边文档同步**：`docs/archive/verification/code-review-2026-11-09/**`（44 个）与
`docs/archive/e55-cityscape-port-plan.md` / `tendrils-visualizer-plan.md` / `NASMusicTV-代码审查报告-2026-11-09.html`
（→ 私有分支）；`docs/archive/verification/e54/**`（13 个，E54 离线诊断与补丁工具 → `main`）。

**⛔ 例外（不可公开，白名单在 `scripts/check_doc_parity.py`）**：
`e52-highway-preview.html` / `e52-highway-webgl-preview.html`（E52 上游移植件本体）、
`verification/results/lofi_registry_*.json`（E51 上游注册表）、`e52_golden_vectors.json`、
`e52_highway_harness_final.txt`、`e52_highway_{driver.mjs,harness.js}`（上游对账明细与工具）。

**新增门禁**：`scripts/check_doc_parity.py` + `DocParityGateTest`
⇒ 逐字节比对两分支 `docs/` 树，除白名单外有任何差异即判红；CI 无私有分支 ref ⇒ 退出码 2 ⇒ 跳过。

## 第二十七轮（2026-11-10）—— 覆盖层挂载脚本迁进**仓库**（正文入库 + 本机只留一枚壳）

**所有者要求**（2026-11-10）：「那这个文档：`~/.gradle/init.d/10-nasmusic-e51-local.gradle`，
能放在项目目录内吗？这样好管理」

**机制约束**：Gradle **只**自动加载 `$GRADLE_USER_HOME/init.d/*.gradle`，仓库里的脚本文件不会被自动扫到
⇒「完全不要壳」在 Gradle 机制下做不到 ⇒ 折中：**正文进仓库**，本机只留一枚**自动生成**的壳。

**新的三件套**（详见 `docs/technical-overview.md` §10.383）：

| 文件 | 位置 | 作用 |
|---|---|---|
| `scripts/local-e51-overlay.gradle` | **仓库内（入库）** | 挂载正文：覆盖层 → app 模块 main 源集 + Kotlin 任务层二选一排除 |
| `scripts/install_local_init_shim.py` | **仓库内（入库）** | 幂等装 / 刷 / 校验壳（`--check` / `--print` / `--uninstall` / `--force`） |
| `10-nasmusic-e51-local.gradle` | `~/.gradle/init.d/`（**仅本机**） | 壳：按**本次构建的根项目目录**找到正文并 `apply from:` |

⭐ 壳里**不含绝对路径**（旧版写死了 `D:/hxzhang/MyGithubSoftware/NasAudio/NASMusicTV/app/src/e51-overlay`）
⇒ 仓库改名 / 换盘 / 换克隆都**无须重装**；正文改了也**无须重装**（壳是运行时按路径找的）。
安装器覆盖掉旧的手写 init 文件前会自动备份成 `.bak`。

**正文的行为改动**：路径全部运行时推导；守卫从「路径含 NASMusicTV」换成「仓库里有标记文件
`scripts/sync_private_overlay.py`」；覆盖层目录缺失时不再加进源集（交给 `app/build.gradle.kts` 的护栏显式失败）。
其余（`E51_TRACKED` 7 项 / `repoHasHiddenSources` 二选一 / 只排除 main 变体编译任务 / 资产择一挂载）**不变**。

**新增门禁**：`OverlaySourceListGateTest`（挂载正文的 `E51_TRACKED` ⇔ `sync_private_overlay.py` 的
`SHADOWED_JAVA` 必须逐项一致；正文不得被 `.gitignore` 挡住）。

⚠️ **历史段里的旧路径描述指的是当时的形态**：§10.280 / §10.378 等段落写的
「`~/.gradle/init.d/10-nasmusic-e51-local.gradle` 就是那份脚本」已改为「正文在
`scripts/local-e51-overlay.gradle`，壳仍在 `~/.gradle/init.d/`」（壳的路径未变）。

## 第二十八轮（2026-11-11）—— 所有者一次性裁决：**在办方案全数收敛**（归档 8 份 / 删除 2 份）

> **背景**：2026-11-11 所有者复核「本项目还有哪些未开发内容」后，对**每一条**未开发内容逐条给出处置口径。
> 本轮是**一次性的方案收敛**，不是零散清理。⚠️ **归档 ≠ 已解决** —— 下列每份文档的
> 「归档时仍未关闭的遗留」逐条留痕，**不要把本轮归档读成「这些效果都做完了」**。

### 归档（8 份，`git mv` 保留历史）

| 文档 | 判定依据 | 归档时仍未关闭的遗留 |
|---|---|---|
| `stellar-spectrum-plan.md` | ❌ **所有者裁决不开发**（2026-11-11）。**Phase 0~4 全未勾选、从未产生任何 Kotlin 代码** ⇒ 枚举 `STELLAR_SPECTRUM` 从未进 `AppSettings.kt` | ⛔ **归档 ≠ 已实现**（不是「做完了」，是「决定不做了」）。⚠️ **归因更正**：本篇**不是** E54「生态地球」的开发文档 —— E54 自己的方案是 `eco-globe-webview-plan.md`；本篇是**另一个独立效果**，只**借鉴** `globe-present.html` 的氛围语言 |
| `e41-globe-opengl-plan.md` | ❌ **所有者裁决不实施**（2026-11-11）：原生 GL 重写**无法保证与现役 WebView 版效果一致**（§5.3 合并 program 把 Phong 简化成 Lambert、§5.6 D4 把虚线航线改细实线 —— **都是有意的观感改动**）⇒ 不投入 31~45 工作日换一个观感不同的版本 | ⛔ **Phase 0~8 全未开始**，`visualizer/gl/` 从未建立。⛔ **连带后果**：本篇是 E41 / E54 电视端黑屏的**唯一已知解法** ⇒ 归档它 = **接受「电视端看不到 E41 / E54」长期存在**，不再有在办方案 |
| `blackhole-visualizer-plan.md` + `blackhole-preview.html` | ⏸️ **效果没达标，暂停**（所有者原话「还没有达到好看的效果，所以现在不开发，以后优化后再说」）⇒ 是**一次暂停**，不是方案作废 | ⛔ **观感未达预期**（原型跑通结构对账 G4 逐位相等，但观感没过关）；`"45"` 编号空置；**恢复条件**：从 §一 / §二 / §六 继续，原型与两个验证脚本原样保留（G4 对账仍可复跑） |
| `e45-orbital-plan.md` + `e45-orbital-preview.html` | ⏸️ **效果没达标，暂停**（同上口径） | ⛔ **观感未达预期**；**恢复条件**：从 §四（投影与几何数学）/ §五（图元预算）与原型（5 条自带自检 T1–T5）继续 |
| `开源横版卷轴游戏总表_更新版.md` + `开源横版卷轴游戏总表_核验报告.md` | ✅ **内容早已并入 `e54-run-and-gun-survey.md` 附录 A / B**（v4.0 起）⇒ 根目录这两份是**独立旧件**（其「许可列 / 存在性列」已被 API 复验证伪，数字列一律不采信） | ⚠️ **它们仍是脚本的数据源**（描述列 / 截图列）⇒ 归档时**同步改了 2 个脚本的默认 `--pool` 路径**：`scripts/e54_pool_table_join.py`、`scripts/e54_screenshot_probe.py` |

### 删除（2 份，非 `git mv`）

| 文件 | 理由 |
|---|---|
| `e53-run-and-gun-survey.md`（已删除） | **旧版重复件**（E53 编号时代那一份，内容已被 `e54-run-and-gun-survey.md` v5.0 完全取代）⇒ 所有者裁决**直接删除**（不是归档留档）⇒ 顺带消除「E53 / E54 / E55」三个编号的混淆 |
| `11.html`（已删除） | **E50「千里江山」的重复件**（`803e836` 入库时的一个早期预览页，11,590 B；正式版是 `docs/archive/e50-qianli-jiangshan-preview.html`，84,517 B）⇒ 无任何引用 ⇒ **直接删除**。⚠️ 此前工作区里删过两次又出现，是因为**只删了工作区文件、没提交** ⇒ 本轮用 `git rm` 落进索引，删除才真正生效 |

### 引用改写（死链 0 新增）

| 位置 | 处理 |
|---|---|
| `docs/archive/stellar-spectrum-plan.md` × 5 / `e41-globe-opengl-plan.md` × 4 / `blackhole-visualizer-plan.md` × 3 / `e45-orbital-plan.md` × 2 | 交叉引用路径改到 `docs/archive/` 下 |
| `docs/archive/eco-globe-webview-plan.md` × 2 / `docs/archive/e50-qianli-jiangshan-plan.md` × 3 | 同上 |
| `docs/archive/blackhole-preview.html` × 2 | 原型 HTML 内部注释里的方案路径 |
| `app/src/main/java/com/nasmusic/tv/visualizer/photo/PhotoTransitionId.kt` × 1 | KDoc 引用（`clipPath` SIGSEGV 取证） |
| `docs/archive/verification/scripts/blackhole_g4_crosscheck.mjs` × 1 | ⚠️ **相对路径失效**：原型 HTML 下移一层 ⇒ `../../../blackhole-preview.html` → `../../blackhole-preview.html`（已复跑验证：退出码 0，15 行逐位相等） |
| `scripts/e54_pool_table_join.py` / `scripts/e54_screenshot_probe.py` 各 1 | 默认 `--pool` 路径改到归档位置 |

> ⛔ **历史段不改写**：`docs/technical-overview.md` §10.351 / §10.352 / §10.354 / §10.355 / §10.357 / §10.358 / §10.360 里
> 指向旧路径的**历史记录**按仓库纪律「只追加新段、不回改历史段」**原样保留** ⇒ 该节末尾追加 §10.384 统一交代本轮归档。

### 📌 `docs/` 根口径（2026-11-11 实测 `git ls-tree --name-only HEAD docs/`）

**入库 Markdown 11 → 5 篇** = 活文档 2（`technical-overview.md` / `conventions-adaptive-ui.md`）
+ 现役名册 1（`visualizer-effects-list.md`）+ 素材归属登记 1（`docs/archive/e54-sprite-attribution.md` —— E55 图集出处与分发边界，**随效果持续维护 ⇒ 活文档性质**，2026-12-06 第三十四轮随其余 6 份一同归档）
+ **在办方案 1**（`e54-run-and-gun-survey.md` —— E55 街机合集的上游调研，**仍在根**）。

**归档原型 html = 1 份**（`docs/archive/globe-present.html` —— E54 页面生成器的**唯一再生源**，已归档，不得手工改产物）。

⚠️ 上文各轮里的旧计数一律以本段为准。

## 第二十九轮（2026-11-23 归档，1 组）—— 2026-11-23 增量代码审查（62 条已落地 v2.39.27）

| 文档 | 判定依据 | 说明 |
|---|---|---|
| `NASMusicTV-代码审查报告-2026-11-23.html` | ✅ 审查闭环：62 条全部落地，v2.39.27 本地提交 `dc9e444` | 增量窗口 `25d0b6a → 091e7a7`（23 提交 / 97 个改动 Kotlin 文件 + 38 个兜底抽样）；63 条初稿经 3 个复核代理逐条证伪（0 推翻），去重后 62 条（Critical 1 / Medium 20 / Low 41） |

**为什么归档**：报告定稿后，62 条发现已按条目全部落地并完成本地提交（未 push）。

**验证边界**：本轮改动尚未在开发机完成编译、lint 与单测验证（执行环境缺少 JDK 17 / Android SDK / Gradle 发行包）；
报告 §6 已如实列出该边界与待复核项，验证命令见报告与提交说明。

**归档方式**：仅复制报告本体（`output/` → `docs/archive/`）。`logs_temp/review_scope_2026-11-23/`
下的分组补丁、初稿与复核记录属 gitignored 工作材料，不纳入版本控制。

**文档一致性**：本轮新增的归档报告与本节同时覆盖到私有分支 `feat/e51-private`，
`python scripts/check_doc_parity.py` 复核通过。

## 第三十轮（2026-11-28 归档，1 篇）—— 后续功能开发方案（七项已落地 v2.39.29）

| 文档 | 判定依据 | 备注 |
|---|---|---|
| `feature-roadmap-dev-plan-2026-11-27.md` | ✅ 已实施：P0 三项（响度归一/gapless、歌单同步导出、外部控制）、P1 语音点歌与共享搜索、P2 三项（元数据整理、年度报告、弱网策略）全部落地，版本 v2.39.29 / versionCode 214 | 文末「十一、实施记录」为落地结果与门禁清单 |

**为什么归档**：方案已按文实施，`CHANGELOG.md` 与 `technical-overview.md` §10.424 记录已验证改动；留在 `docs/` 根会持续读作「在办」。

**仍待所有者处理**：R1–R6 系按各项「推荐 / 未裁定默认」实施（R5 实际采用 A 的 TV 子集，v2.39.30 已更正归档留痕），最终默认值以所有者验收为准；电视上的画面、遥控与听感验收尚未执行（代理不操作电视）。

**文档一致性**：本归档文件与本节同时覆盖到私有分支 `feat/e51-private`，`python scripts/check_doc_parity.py` 复核通过。

## 第三十一轮（2026-11-30 归档，2 份）—— E56「磁带」频谱效果定稿

| 文档 | 判定依据 | 备注 |
|---|---|---|
| `cassette-tape-visualizer-plan.md` | ✅ 已实现并定稿：出货 v2.39.35 / versionCode 220，所有者同日三轮上机验收（V1–V7、V8–V13）后 2026-11-30 明示「这个效果定稿了」 | 四条验收 R1–R4 全部落地（对照原型 / 遥控器走带键 / VU 真值驱动 / 队列标签）；落地记录见 `technical-overview.md` §10.431.5–§10.431.9 与 `CHANGELOG.md` v2.39.35 |
| `cassette-tape.html` | ✅ 原型随方案归档：单文件 SVG+CSS+JS 的视觉参照物，渲染器对照还原已完成 | 归档原型只限「唯一再生源」（`docs/archive/globe-present.html`）；本文件是参照物、非再生源 |

**为什么归档**：所有者定稿、实现已出货并完成三轮上机修订；留在 `docs/` 根会持续读作「在办方案」。

**仍待所有者处理**（原文档 §十五 四条待裁定项，实施时均按文档「建议默认」落地，未另获裁定）：
① 左右 VU 是**三频段拆分模拟**、非真立体声 L/R —— 真 L/R 需改音频分析层；
② 舞台 `VisualizerStage` 为走带键转发做了改动 ⇒ 触发私有覆盖层同步（替代方案「渲染器自行 `dispatchKeyEvent`」未采用）；
③ 编号 `E56` 系按最大编号顺延，所有者未另行指定；
④ `needsParticleBudget = false` 是可核对事实：日后渲染器若读取 `ctx.quality.maxParticles`，必须同步改标注，否则 `ParticleBudgetGateTest` 判红。

**引用同步**：`docs/` 前缀引用按「plan / html」两轮各改写 3 / 8 个文件，裸文件名引用 1 个文件 3 处一并改写；`python scripts/check_docs_links.py` 中本轮两份文件零缺失（输出里其余 MISSING 为既有历史死链，与本次归档无关）。

**文档一致性（未完成）**：本轮只在 `main` 侧归档，尚未镜像到 `feat/e51-private`；未同步前 `python scripts/check_doc_parity.py` 会报 docs 树差异。待所有者指示后按惯例补镜像。

## 第三十二轮（2026-12-02 归档，1 篇）—— 「我的页面」歌曲条目歌名截断修复方案，随实施归档

| 文档 | 判定依据 | 备注 |
|---|---|---|
| `mine-song-row-title-overflow-fix.md` | ✅ **已实施（范围收窄版）**：`UnifiedSongRow` / `SongRowModeRow` 新增 `actionRowBelowTitle: Boolean = false` 开关（默认关 ⇒ 其他屏幕逐字节等价），仅 `MineScreen` TV 双栏两处调用（FavoritesPane / PlaylistsPane）传 `true` 走两行布局；`compileDebugKotlin` BUILD SUCCESSFUL、`testDebugUnitTest` 3597 例 / 410 类 / 0 失败、`kotlin_comment_balance.py` 0 异常。落地记录 = `technical-overview.md` **§10.436**；CHANGELOG 条目追加在当前版本段（所有者明示**不升级版本号**） | 版本号未升（所有者指示）⇒ 属样式 / UI 微调口径。⚠️ 首轮曾按全局实施（`d1fe081`），所有者裁决「只改电视端我的页面、曲库等须恢复」⇒ 回退（`059430b`）后以开关收窄。⏳ 真机回归项：TV 双栏歌名完整显示、遥控器焦点可遍历到第二行按钮、行高 +40% 后的滚动体验；**曲库等其他屏幕保持原单行** |

**为什么归档**：方案已按文实施并验证通过，留在 `docs/` 根会持续读作「在办」。

**引用同步**：全仓无外部指向 `docs/mine-song-row-title-overflow-fix` 的引用（本篇为当会话新建 ⇒ `grep` 零命中，无需改写）。

**文档一致性**：本归档文件与本节同时覆盖到私有分支 `feat/e51-private`，`python scripts/check_doc_parity.py` 复核通过。


## 第三十三轮（2026-12-04 归档，3 份）—— 已完成开发方案集中归档

| 文档 | 判定依据 | 备注 |
|---|---|---|
| `karaoke-artist-backdrop-plan.md` | ✅ 已落地：K歌页全来源艺人图片轮播，v2.39.39 / versionCode 224 | 见 `technical-overview.md` §10.438；本轮 CHANGELOG 已精简为成果条目 |
| `library-albums-stuck-skeleton-plan.md` | ✅ 已落地：曲库专辑详情骨架 / 错误 / 重试链路，v2.39.25 / versionCode 210 | 见 `technical-overview.md` §10.416 |
| `infinite-scroll-landscapes.html` | ✅ 一次性演示产物：随机生成式无限滚动原型（河谷 / 环礁） | 非再生源，仅作历史参照 |

**为什么归档**：三份均为已完成方案或一次性原型，留在 `docs/` 根会持续读作「在办」。

**未归档（在办）**：~~`灯塔频谱效果开发方案.md` 与 `海上灯塔 · 从黄昏到暴风雨夜.html` 经所有者 2026-12-04 纠正，E57 尚未开发完成，仍留在 `docs/` 根目录；待实施完成后再考虑归档。~~ ⇒ **已于 2026-12-06 第三十四轮归档**（所有者确认 E57 开发完成，见下节）。

## 第三十四轮（2026-12-06 归档，7 份）—— 所有者确认功能开发完成，集中归档

| 文档 | 判定依据 | 备注 |
|---|---|---|
| `灯塔频谱效果开发方案.md` | E57「灯塔」开发方案 v1.4；E57 已随 v2.39.41 发布（CHANGELOG「新增频谱效果灯塔」），实现见 `app/src/main/java/com/nasmusic/tv/visualizer/lighthouse/`，真机调试记录见 `technical-overview.md` §10.446 | 上一轮因「E57 尚未开发完成」暂缓，本轮随效果发布归档 |
| `海上灯塔 · 从黄昏到暴风雨夜.html` | E57 原型（three.js r187 内联，694 KB），方案 §参考物；着色器为页面作者原创，本项目只移植自有场景代码、未用页内 three.js | 一次性原型，仅作历史参照 |
| `E57-灯塔-开发工作记录.md` | E57 实施工作记录（含两轮真机修复），随效果发布归档 | — |
| `e54-sprite-attribution.md` | E55「街机合集」素材归属 NOTICE；E55 已随 v2.39.18 公开分发（`arcade.enabled` 缺省 true），素材事实与所有者裁决留档 | NOTICE 持续维护 ⇒ 活文档性质，随本轮归档 |
| `immersive-playback-simplification-plan.md` | 沉浸播放页精简方案（移除歌词上方按钮行、进度条改细线）；已实施（`NowPlayingScreen.kt` 内 `ImmersiveThinProgress` 等），所有者 2026-12-06 确认开发完成 | — |
| `meting-resolve-resilience-plan.md` | Meting 解析韧性方案（端点级死链钉死 + Hedged 对冲解析）；所有者 2026-12-06 确认开发完成 | — |
| `short-track-reresolve-plan.md` | 试听版歌曲重解析方案 v1.5；已随 v2.39.42 发布（CHANGELOG「重解析」条目），实现见 `player/ShortTrackReplacementCoordinator.kt` | — |

**为什么归档**：所有者 2026-12-06 确认以上功能全部开发完成，方案 / 工作记录 / NOTICE / 原型留在 `docs/` 根会持续读作「在办」。

**引用同步**：`docs/technical-overview.md`、`docs/visualizer-effects-list.md`、`AGENTS.md`、`CLAUDE.md`、`AppSettings.kt`、`visualizer/lighthouse/` 下 5 个源文件、`LighthouseNoiseGoldenTest.kt`、`app/src/e54-upstream/UPSTREAM.md`、`tools/lighthouse/{gen_glsl,gen_golden}.js` 中 `docs/<文件名>` 形式的引用已改为 `docs/archive/<文件名>`；`docs/archive/README.md` 内指向被移动文件的引用（含裸文件名）同步改写。

**文档一致性**：本节与 7 份归档件同步覆盖到 `feat/e51-private`，`python scripts/check_doc_parity.py` 复核通过。

**引用同步**：`docs/technical-overview.md` 中 K歌方案引用已改为归档路径；灯塔两份文档的引用已回退为 `docs/` 根路径。

**归档方式**：所有者 2026-12-04 明示「移动并更新引用」，沿用本目录既有 `git mv` 惯例（覆盖跨项目「只复制」默认规则）；原件备份于 `logs_temp/pre_archive_2026-12-04/`。

**文档一致性**：本节与三份归档件同步覆盖到 `feat/e51-private`，`check_doc_parity.py --check` 复核通过。

## 第三十五轮（2026-12-07，2 份）—— 所有者裁决：放弃 E58「樱花幻境」（APK 增量超预算）

| 文档 | 判定依据 |
|---|---|
| `e58-sakura-fantasy-port-plan.md` | ❌ **所有者主动放弃**（2026-12-07，放弃主因 = **§8.1 APK 增量预算**：推荐中档 +60–78MB / 总量 128–146MB 超预算；高档 +90–105MB 更不可行；放弃发生在 M0 终审前，**一行代码未写**，枚举 `SAKURA_FANTASY` 从未进 `AppSettings.kt` ⇒ `"58"` 编号空置可复用）。方案已迭代 v1.0→v3.2：两轮独立审阅（v1.0 六阻断 + v2.0 二轮）意见全落实、达到「可开发」判定，并含 §9.6 防黑块专项（E57 NaN 教训逐字继承） |
| `e58-sakura-spec-appendix.md` | 配套规格附录 v1.0：上游 31 uniform 表 / 全 pass 清单 / 28 俳句原文 + 上游自带英文译文 / 天空关键帧表 / 5 天气参数 / FX 七套粒子 / 水面参数 / 蒙皮与船动画 / 资产字节清单 / E57 NaN 硬化模板（`lhSane` + 恰 1 次命中补丁机制） |

**归档时仍未关闭的决策项（⛔ 归档 ≠ 已解决，逐条留痕；恢复推进先答这几条）**：

1. ⛔ **放弃的原因是空间，不是可行性**：v3.2 已达「可开发」判定（第二轮审阅结论 = 修完 5 处即 READY，已修完），raw GLES30 路线无已知硬阻塞。若日后存储预算放宽，或改走「效果资源包按需下载」形态（⛔ 需新裁决 —— 当前 App 无此机制，且 §9.5 首帧回落策略可复用），从归档件直接恢复 **M1 骨架**即可。
2. ⛔ **§8.1 的省钱路未获表态**：低档（+38–48MB，全 512² 贴图）与转码器杠杆（+0.6MB 换省 5–20MB，代价运行时解码）在放弃时**均未被否决也未被采纳** —— 恢复时先重问。
3. ⛔ **两分支文档已一致**（本轮随归档同步），`"58"` 编号未被任何门禁/名册占用；`docs/visualizer-effects-list.md` 无需回滚（E58 从未登记）。
4. ⏳ 上游 `sakura-fantasy-main`（本机 `D:\hxzhang\MyGithubSoftware\sakura-fantasy-main`，MIT + CC0/CC BY）保持原样未动；调研底稿（含英文俳句可直接复用这一发现）见附录 C。

> 移动方式 = **`git mv`**（两份均已在库，历史保留）；只改状态头（⛔ 已放弃）+ 一处互引改同目录相对路径，正文一字未删。
> 引用改写 **0 处外部引用**：全仓 grep `e58-sakura` 仅命中两份文档互引（同目录相对链接随迁有效）与本文，无源码 / `AGENTS.md` / `CHANGELOG` / 名册引用 ⇒ 死链 **0 新增**。
> ⚠️ 未进 `CHANGELOG.md`：纯文档动作、未写一行实现代码，按本仓规矩不登记。
> 📌 `docs/` 根入库 Markdown 计数：本轮 −2（两份 E58 文档出根），以各轮实测口径为准。

## 第三十六轮（2026-12-11，3 份）—— E58「午夜窗雨」定稿，归档

| 文档 | 判定依据 |
|---|---|
| `e58-rain-on-glass-开发记录.md` | ✅ **已定稿**：所有者 2026-12-11 11:51 真机复测通过，三项问题全部闭环 —— ① 雨滴外圈黑边（`drawRect` → `drawCircle`）；② 播放一段时间后效果区全黑（`ArrayIndexOutOfBoundsException: length=900; index=900`：雨滴池 `order` 同槽重复入列 ⇒ `orderPos` 去重 + `spawn` 容量守卫 + 渲染器异常自愈）；③ 切歌必换场景（所有者裁决覆盖原型哈希口径）+ 换场景时雾面 / 水珠层 / 雨滴池重置 |
| `午夜窗雨频谱效果开发方案.md` | ✅ **已定稿**（v1.4，368 行）：三层结论中的「必须修」项已在实现期闭环。⚠️ **§四 D3=B「场景由 songId 稳定哈希决定」已被所有者 2026-12-11 裁决覆盖为「切歌必换」**，实现口径以归档记录与源码 KDoc 为准 |
| `Midnight Window — rain on glass.html` | ✅ **已定稿**（原型，693,849 B / 5283 行，本体 1–843）：生产实现为 Kotlin Canvas 2D 重写，原型仅作历史对照 |

**最终产物**：`NASMusicTV-release-v2-39-48.apk`（`versionCode 233` / `versionName 2.39.48`，58,884,015 B，2026-12-11 11:56）。三项修复均属同功能问题 ⇒ **版本号不升**（所有者 2026-12-06 口径）。

**为什么归档**：功能已发布、问题已闭环、所有者已定稿；三份留在 `docs/` 根会持续读作「在办」。

**引用同步**：`AppSettings.kt`、`visualizer/rain/{RainConst,RainOnGlassRenderer,RainRandom}.kt`、`RainPhysicsGoldenTest.kt`、`CHANGELOG.md`、`docs/technical-overview.md`（§10.458 两处）中 `docs/<文件名>` 引用已改为 `docs/archive/<文件名>`；方案文档「用户明确要求」的原话**原样保留**（历史保真）并加一行说明。

**文档一致性**：本节与三份归档件同步覆盖到 `feat/e51-private`，`python scripts/check_doc_parity.py --check` 复核通过。

## 第三十七轮（2026-12-12，5 份）—— 网络音乐源稳定性方案 + 两轮审阅 + E58 两项电视问题，全部闭环

| 文档 | 判定依据 |
|---|---|
| `network-music-source-stability-plan.md` | ✅ **已实施**：§6 步骤 1–5、§9 四阶段（通道更名【HTTP API】+ 多后端 GD/煎饼搜/小白/TuneHub + 串行降级 + 设置页后端列表）全部落地。证据：`CHANGELOG.md` v2.39.47【HTTP API】条目、`technical-overview.md` §10.451 / §10.456；实现散见 `backend/network/httpapi/`（8 文件）、`NetworkSongId.HTTP_API_SOURCE`、`LxSourceEntry.RETIRED_BUILTIN_URLS`、`NetworkMusicSection.HttpApiBackendListBlock`。本轮复核 8 个门禁测试类 **63 例全绿**（`GdBackendTest` / `HttpApiBackendTest` / `HttpApiMusicServiceTest` / `LxSourceRetirementTest` / `NetworkSourceSwitchGateTest` / `SourceVisibilityTest` / `ManagerCrossSourceFallbackTest` / `RainSceneSwitchTest`） |
| `review-network-music-source-stability-plan.md` | ✅ **审阅已闭环**：一轮结论按 r6 全部落回方案（21 处 ⚠️ 订正），文档性工作不计变更史（r7） |
| `review-network-music-source-stability-plan-2026-12-08-round2.md` | ✅ **审阅已闭环**：R1 / R2 阻断项与 H1–H4、S1–S4 全部落位到方案 §4C / §6（该件 §五 第 5–6 条），§6 步骤随之重编号为 1–6 |
| `e58-电视启动崩溃-排查记录.md` | ✅ **已闭环**：`MetingEndpointHealth.markFailure` 弃用 `ConcurrentHashMap.merge`（API 24 的 `BiFunction`）改 CAS 循环，并一次性启用 core library desugaring（`desugar_jdk_libs:2.1.5`）；新包装电视（`lastUpdateTime=13:33:08`）后**进程存活、crash buffer 本项目 0 条、无 `FATAL` / `NoClassDefFound`** |
| `e58-电视灯光消失-排查记录.md` | ✅ **已闭环**：根因是稳态 `1.0 - mix` 把 bokeh 权重算成 0；改 `RainScene.fromWeight` / `toWeight`，新增 2 例回归断言；所有者 2026-12-12 确认「e58 电视灯光 没问题了」 |

**归档时仍未关闭的决策项**：无。五份的验收项全部闭合。⚠️ 仅一项口径留痕：网络源方案的「可达率 / 试听版率」属运行期健康统计与上线后观察指标，按三轮定稿口径**不进验收门禁**，恢复推进时仍按该口径判定，不得事后追认为缺陷。

**为什么归档**：方案已实施并发布、两轮审阅意见全部落回并落实、两项电视问题均经所有者实机确认；留 `docs/` 根会持续读作「在办」。

**引用同步**：`docs/technical-overview.md`（§10.451 方案路径）、两份审阅件内指向方案的路径（`review-…-plan.md` 两处 + `review-…-round2.md` 首段）已改为 `docs/archive/` 路径；审阅件「用户原始 QUERY」里的绝对路径**原样保留**（历史保真）并加一行说明。`.workbuddy/memory/` 为历史日志，不改写。

**为什么不做两分支同步**：本轮只在 `main` 归档。`feat/e51-private` 仍留这 5 份中的 3 份方案/审阅件（同 blob），且 `e58-电视灯光消失-排查记录.md` 在两分支**本就不同 blob**（`main` 844d70b4 / `priv` 143966b2）⇒ 未同步前 `python scripts/check_doc_parity.py --check` 会报差异。⚠️ 同步与否待所有者裁决（跨分支操作未在本轮授权范围内）。

**变更史**：纯文档动作（实现早已登记于 v2.39.47），`CHANGELOG.md` 不新增条目。

📌 `docs/` 根入库 Markdown 计数：本轮 −5，剩 6 份（`conventions-adaptive-ui.md`、`courtyard-scene-任务.md`、`e54-run-and-gun-survey.md`、`gitee-mirror-setup.md`、`technical-overview.md`、`visualizer-effects-list.md`）。

## 第三十八轮（2026-12-13，1 份）—— 沉浸式播放页黑胶封面定稿，归档

| 文档 | 判定依据 |
|------|----------|
| `沉浸式播放页黑胶封面开发方案.md` | ✅ **已定稿**：D1–D5 全部按所有者裁定落地；§6.1「整页模糊封面 + 统一蒙层」已实施；**7 轮手机实测、11 条反馈全部闭环**（见该件 §12.1）。最终参数：投影 10dp 扩散 / `DX −3` / `DY 4`（露 左13/下14/右7/上6，方向光）、黑胶 20s/圈 + 旋转层内细密疏密沟槽 + 旋转层外固定角度光带、封面直角、整页统一 0.46 蒙层、歌词无遮罩。证据：`CHANGELOG.md` v2.39.50、`technical-overview.md` §10.459、`ui/components/VinylCover.kt`、`VinylCoverTest` 11 例 |

**最终产物**：`NASMusicTV-release-v2-39-50.apk`（`versionCode 235` / `versionName 2.39.50`，59,156,907 B，2026-12-13 10:01，SHA256 `a90c47364ebc634b…`）。7 轮修订均属同功能问题 ⇒ **版本号不升**（所有者 2026-12-06 口径）。

**为什么归档**：所有者 2026-12-13 明示「好了，定稿」；功能落地、11 条实测反馈闭环、两分支已同步。

**引用同步**：仓库内**无**源码 / `AGENTS.md` / `CHANGELOG.md` 引用该文件路径（`grep` 已核），仅 `technical-overview.md` §10.459 以文字记述，同处已补归档路径 ⇒ 不存在断链。

**文档一致性**：本节与归档件同步覆盖到 `feat/e51-private`，`python scripts/check_doc_parity.py` 复核 0 差异。

**变更史**：纯文档动作（实现已登记于 v2.39.50），`CHANGELOG.md` 不新增条目。

📌 `docs/` 根入库 Markdown 计数：本轮 −1，剩 6 份（`conventions-adaptive-ui.md`、`courtyard-scene-任务.md`、`e54-run-and-gun-survey.md`、`gitee-mirror-setup.md`、`technical-overview.md`、`visualizer-effects-list.md`）。

## 第三十九轮（2026-12-13，1 份）—— 2026-12-12 全量代码审查报告（40 条全部落地），归档

| 文档 | 判定依据 |
|------|----------|
| `NASMusicTV-代码审查报告-2026-12-12.html` | ✅ **审查闭环**：终稿 40 条（High 6 / Medium 23 / Low 11）全部落地，本地提交 `82f4063`「按审查报告修复 40 项问题」（不升版本号），对应 `CHANGELOG.md` v2.39.49。6 条 High 逐条核到源码：B01 删除 Navidrome 全库扫描兜底、C01 改直接 collect prefs、C02 `++resolveGeneration` 移过早返回、C04 断点续传包 `NonCancellable`、P01 队列查找改 `indexOfFirst { it.id == song.id }`、S01 12 处 `listBackHandler.value === handler` 守卫；Medium/Low 抽查（B02 分页失败改 throw、B03 `chunked(50)`、B04 协程 Semaphore、C07 `withContext(Dispatchers.IO)`、S02 删内层 LazyColumn、S05 拆 −/+ 热区、V01 复用 `matrixBuf`）均落地 |

**复核范围**：审查基线 `f1e75f3`（v2.39.48），修复提交 `82f4063` 晚于基线；报告内「上轮 62 条复核」结论（已修 48 / 部分修 5 / 未修 2 / 不在范围 1 / 已验算 1）随报告一并留痕。

**为什么归档**：所有者 2026-12-13 指示「如果完成就应该归档」；40 条发现均有修复提交与源码证据确认已修，报告不再承担在办职责。

**引用同步**：仓库内**无**被跟踪文件引用该路径（`git grep` 已核）；仅未跟踪的工作日志（`.workbuddy*/memory/`）与生成脚本 `logs_temp/gen_review_20261212.py` 的 `OUT` 常量提到该文件名，两者均不入库、不改写。

**变更史**：纯文档动作（修复早已登记于 v2.39.49），`CHANGELOG.md` 不新增条目。

📌 `docs/` 根入库 Markdown 计数不变（仍 6 份）；**仓库根 HTML 审查报告 −1**（本次移动的是根目录审查报告）。

## 第四十轮（2026-12-13，2 份）—— 沉浸式播放页写真模式定稿，归档

| 文档 | 判定依据 |
|------|----------|
| `沉浸式播放页写真模式开发方案.md` | ✅ **已定稿**：D1–D13 全部闭环；最终实现「整页合成图 + 多色噪声云」；手机实测接缝线消失、背景无结构、无图时黑底显示歌词；release v2.39.51（21:40，57MB） |
| `沉浸式播放页写真模式-工作记录.md` | 随方案一并归档；需求 r1–r19、决策 Q1–Q16 已闭环 |

**最终产物**：`NASMusicTV-release-v2-39-51.apk`（`versionCode 236` / `versionName 2.39.51`，2026-12-13 21:40，57MB）。

**为什么归档**：所有者 2026-12-13 21:52 明示「好了，就这样定稿吧，开发文档要记住归档」；功能已实施并在手机实测通过。

**引用同步**：`sweep_archive_refs.py` 已改写 `app/build.gradle.kts` 注释与工作记录内的方案路径；仓库内无其他被跟踪文件引用这两份文档。

**变更史**：纯文档动作（实现已登记于 v2.39.51），`CHANGELOG.md` 不新增条目。

📌 `docs/` 根入库 Markdown 计数：本轮 −2，剩 6 份（`conventions-adaptive-ui.md`、`courtyard-scene-任务.md`、`e54-run-and-gun-survey.md`、`gitee-mirror-setup.md`、`technical-overview.md`、`visualizer-effects-list.md`）。

## 第四十一轮（2026-12-20，13 份 + 1 目录）—— 审查报告、已落地开发方案/原型、庭院素材、UI 重设计集中归档

> 所有者 2026-12-20 指示「将审查报告和已开发完成的开发文、原型进行归档」。本轮按**归档两条件**（非活文档 + 结局已定）逐份定性，不依赖文档自述状态标记。三项边界经所有者当场裁决：E60 留根、UI 重设计目录归档、庭院图片随文档归档。

### 审查报告（仓库根，4 份 HTML + 1 份审阅任务文档）

| 文档 | 判定依据 |
|------|----------|
| `NASMusicTV-代码审查报告-2026-12-19.html` | 增量审查报告（v2.39.54→v2.40.3，35 项）；对应修复已登记于 CHANGELOG v2.40.3，报告不再承担在办职责 |
| `NASMusicTV-代码审查报告-2026-12-19-第二轮.html` | 第二轮独立审阅（19 项，下载域三态一致性等）；P0 修复已落地（见 v2.40.3 下载/封面/歌词诸条） |
| `NASMusicTV-代码审查报告-2026-12-20.html` | 第三轮增量审查（18 项）；报告内自述「18 项发现已按全部修复逐项落地」，修复提交已入 main |
| `NASMusicTV-独立复审报告-2026-12-20.html` | 抛开既有报告的独立复审（21 项）；对应提交 `d866744`「复审 21 项全量修复」 |
| `NASMusicTV-代码审阅-2026-12-20.md` | 审阅任务文档（r1–r3 / 环境理解 / 报告索引），随 12-20 报告一并归档；非活文档 |

### 已落地的开发方案 / 原型（docs 根，4 份）

| 文档 | 判定依据 |
|------|----------|
| `森林溪畔小木屋-频谱效果开发方案.md` | E59「林溪木屋」已落地：CHANGELOG 7 处命中（`v2.40.3` + v2.40.x 系列）、`visualizer/forest/` 12 源文件 + GLSL 齐备、`assets/forest_cabin/index.html` 内置、效果清单已收录 E59。⚠️ 文档自述「方案稿 / 未实施」是**过期状态标记**，实际早已实施 ⇒ 典型反转案例 |
| `森林溪畔小木屋-threejs.html` | E59 原型（881,930 B / three.js r187）；与 `assets/forest_cabin/index.html` 逐字节相同，已随 v2.40.x 内置出货。测试 `ForestCabinThemeWiringTest` 路径已同步改写 |
| `courtyard-scene-任务.md` | 中式庭院 three.js 复刻任务文档；任务文档写明「已交付」（r13 人形巡游 + 院门开合 + 六院形制图谱），一次性产物 |
| `courtyard-scene.html` | 庭院复刻成品原型，随任务文档一并归档 |

### 庭院素材图（原 docs 根，3 张，未入库）

| 文档 | 判定依据 |
|------|----------|
| `jiangnan-courtyard.html` | 江南庭院原型，任务文档已评估「手法有局部参考价值、成品基准不如当前版本、不替换」，一次性参考件 |
| `download.jpg` / `2fcf56edba7b2f2e0b6ff8bc3854dbd2.jpg` / `d83925ed9d8b5ace7b65e19711d3c3bd.jpg` | 庭院复刻参照图 / 场景素材（零引用）；所有者裁决随庭院文档归档。原为未入库文件，移动后仍不入库 |

### UI 重设计目录（docs 根 → docs/archive/ui-flat-redesign/，1 目录 / 7 文件）

| 文档 | 判定依据 |
|------|----------|
| `ui-flat-redesign/{README,FINAL-SPEC,IMPLEMENTATION,PROGRESS,SITES}.md` + `prototype.html` + `.proto-qa.js` | 扁平化 UI v2.40.0 已落地：Phase 0–6 主体完成、2026-12-19 电视真机复验通过；`PROGRESS.md` 记全量 4037 例 0 失败。所有者裁决归档 |

### ⚠️ 归档时仍未闭环的事项（随 UI 重设计目录沉底，显式记录）

- **48 张视觉基线待所有者拍摄**（`ui-flat-redesign/PROGRESS.md` Phase 0）：门禁/审计脚本已就绪，仅缺人工拍摄的视觉基线截图。归档后不再维护，如需补拍须另开任务。

### 未归档清单（留根，附理由）

| 文档 | 留根理由 |
|------|----------|
| `technical-overview.md` | 活文档，§10.N 持续追加 |
| `conventions-adaptive-ui.md` | 活文档，约定持续维护 |
| `visualizer-effects-list.md` | 活文档，随 `AppSettings.kt` 枚举持续更新 |
| `gitee-mirror-setup.md` | 活文档，发布指引（`GiteePrimaryGateTest` 引用） |
| `e54-run-and-gun-survey.md` | 在办方案，Phase 2~6 暂缓但仍是选型唯一来源（文档自述 + 源码 `UPSTREAM.md` 引用），所有者裁决留根 |
| `e60-qingcheng-trail-plan.md` + `docs/archive/mountain-climb/` | 在办方案（未实施、无源码、CHANGELOG 零命中），所有者 2026-12-20 裁决留根 |
| `张宇晴歌单.txt` / `经典歌曲.txt` | 私人歌单数据，非文档；不归档、不提交 |
| `docs/snapshot/`（16 张截图） | README 引用的功能快照，非文档，不计入 |
| `docs/assets/`（glb/tex） | 可视化素材，被 e41 地球原型引用，非文档 |

**引用同步**：`doc_archive.py apply` 改写 11 文件 / 23 处（带 `docs/` 前缀）；`sweep_archive_refs.py` 改写 UI 目录 8 文件 / 14 处；庭院任务文档的 `docs/download.jpg` 手工改为 `docs/archive/download.jpg`。裸文件名反查残留均为索引表格 / 文档内文字（正常）。`doc_archive.py verify` 报 136 处死链，**与本次移动相关的 0 处** —— 均为 `.workbuddy/memory`、`.superpowers`、`.dumate` 等工具缓存目录里指向早已归档文档的既有旧断链，与本次无关，未顺手修。

**行尾**：本轮编辑的 `docs/archive/courtyard-scene-任务.md` 经字节复核，CRLF=0 / LF=290，保持 LF。

**变更史**：纯文档动作（实现已分别登记于 v2.40.0 / v2.40.3 及后续修复提交），`CHANGELOG.md` 不新增条目。

📌 `docs/` 根入库 Markdown 计数：本轮 −1（`courtyard-scene-任务.md`；`森林溪畔小木屋-频谱效果开发方案.md` 是本轮新产生、从未计入过该计数），现 **5 份 tracked**：`conventions-adaptive-ui` / `e54-run-and-gun-survey`（在办）/ `gitee-mirror-setup` / `technical-overview` / `visualizer-effects-list`。`e60-qingcheng-trail-plan.md` 未入库、不计。另移出 UI 重设计目录（7 文件）与庭院原型 HTML；仓库根审查报告 −4 HTML / −1 审阅 md。

## 第四十二轮（2026-12-20，1 份）—— 2026-12-20 全量复审报告（9 项已全量落地），归档

> 所有者 2026-12-20 提供本轮全量复审报告并要求按其修复；9 项发现（High 1 / Medium 5 / Low 3）已全部落地（见 §10.474）。报告中的「建议修复顺序」不再承担在办职责，故归档。

| 文档 | 判定依据 |
|------|----------|
| `NASMusicTV-代码审查报告-2026-12-20-全量复审.html` | 全量复审（范围 `d866744` + 工作区未提交改动，2.40.3 / code 243）；P1 切音质状态源分裂、N1 搜索链取消、N2 洛雪验证链出站守卫、P2 分页原子快照、D1 扫码页 token 回传、B1 字节序门禁、N3 端点健康读侧加锁、U1 扫码输入失败文案、B2 门禁判红对齐 —— 逐项修复登记 §10.474 与 CHANGELOG v2.40.3 |

**变更史**：纯文档动作（实现登记于 v2.40.3 与 §10.474），`CHANGELOG.md` 不新增条目。

## 第四十三轮（2026-12-23，4 份 + 2 目录）—— 手机桌面小组件方案/原型定稿归档；E60「雨后青城山」方案与冻结对照基准（已随 v2.40.4 落地）归档

> 所有者 2026-12-23 指示「这个功能就这样定稿了，开发文档和原型都归档，顺便看看其他已开发完成的也归档」。本轮按**归档两条件**（非活文档 + 结局已定）逐份定性；文档自述状态标记不作依据。

| 文档 | 判定依据 |
|------|----------|
| `phone-widget-plan.md` | 手机桌面小组件（2×2 / 4×2 / 4×4）方案已按 v2.40.5 / versionCode 245 落地（§10.480–§10.483），2026-12-23 所有者明示定稿 |
| `phone-widgets/index.html` | 小组件交互原型，随方案一并归档（1 目录 / 1 文件） |
| `e60-qingcheng-trail-plan.md` | E60「雨后青城山」已随 v2.40.4（2026-12-21）落地：`visualizer/qingcheng/`、`assets/qingcheng/`、效果清单 E60 已收录，CHANGELOG 7 处命中，§10.476–§10.478 有实施与真机反馈记录。⚠️ 文档自述「未实施」是过期状态标记（第四十一轮留根时的判定已被 v2.40.4 落地取代） |
| `mountain-climb/`（103 文件） | E60 的冻结对照基准，与方案一并归档；`QingchengAssetDiffGateTest` 内路径同步改为 `docs/archive/mountain-climb`（基准目录内容一个字节未动） |

### 未归档清单（留根，附理由）

| 文档 | 留根理由 |
|------|----------|
| `technical-overview.md` | 活文档，§10.N 持续追加 |
| `conventions-adaptive-ui.md` | 活文档，约定持续维护 |
| `visualizer-effects-list.md` | 活文档，随 `AppSettings.kt` 枚举持续更新 |
| `gitee-mirror-setup.md` | 活文档，发布指引（`GiteePrimaryGateTest` 硬编码读取） |
| `e54-run-and-gun-survey.md` | 在办方案：Phase 2~6 暂缓未废止，仍是选型唯一来源（`scripts/e54_*.py` 硬编码路径；所有者此前裁决留根） |
| `张宇晴歌单.txt` / `经典歌曲.txt` | 私人歌单数据，非文档；不归档、不提交 |
| `docs/snapshot/`（20 张截图） | README / README_EN 引用的功能快照，非文档，不计入 |
| `docs/assets/`（glb/tex） | 可视化素材，被 E41 地球原型引用，非文档 |

**引用同步**：`sweep_archive_refs.py` 改写 4 组路径的 `docs/` 前缀引用（代码注释 / 测试 / `docs/technical-overview.md` / 归档文档内链）；`QingchengAssetDiffGateTest.kt` 的 8 处基准路径同步改写，`check_docs_links.py` 退出 0。

**变更史**：纯文档动作 + 测试内路径同步（实现已登记于 v2.40.4 / v2.40.5），`CHANGELOG.md` 不新增条目。

📌 `docs/` 根入库 Markdown 计数：本轮 −2（`phone-widget-plan.md`、`e60-qingcheng-trail-plan.md`），现 **5 份 tracked**：`conventions-adaptive-ui` / `e54-run-and-gun-survey`（在办）/ `gitee-mirror-setup` / `technical-overview` / `visualizer-effects-list`。另移出 `phone-widgets/`（1 文件）与 `mountain-climb/`（103 文件）。

## 第四十四轮（2026-12-27，4 份）—— 音量平衡方案与审阅记录定稿归档；E52 地形修复方案与 APE 格式拒绝工作记录（均已落地/验收）归档

> 所有者 2026-12-27 指示「好，此功能定稿，将文档都归档，再看看其他开发完成的文档也归档」。本轮按**归档两条件**（非活文档 + 结局已定）逐份定性；文档自述状态标记不作依据。

| 文档 | 判定依据 |
|------|----------|
| `volume-balance-dev-plan.md` | 音量平衡已按 v2.40.7 / versionCode 247 落地（§10.490、`CHANGELOG.md` `[v2.40.7]`）；2026-12-27 安装 release 包后所有者明示定稿 |
| `volume-balance-review-log.md` | 配套审阅记录（v1.0–v1.16 各轮订正留痕），随主方案一并归档 |
| `e52-highway-terrain-drain-fix.md` | E52 远景地形格坐标丢失、山体破面覆路与冷启动误降档修复已随 v2.40.6 落地（§10.486、`CHANGELOG.md`），真机已验收 |
| `ape-format-unsupported-plan.md` | APE 等不支持格式的明确识别与点播前拦截已随 v2.40.7 落地（`AudioPlaybackSupport`、`AudioPlaybackSupportTest`、`CHANGELOG.md` `[v2.40.7]`）；工作记录含最终验证证据（2026-12-27 随归档提交） |

### 未归档清单（留根，附理由）

| 文档 | 留根理由 |
|------|----------|
| `technical-overview.md` | 活文档，§10.N 持续追加 |
| `conventions-adaptive-ui.md` | 活文档，约定持续维护 |
| `visualizer-effects-list.md` | 活文档，随 `AppSettings.kt` 枚举持续更新 |
| `gitee-mirror-setup.md` | 活文档，发布指引（`GiteePrimaryGateTest` 硬编码读取） |
| `e54-run-and-gun-survey.md` | 在办方案：Phase 2~6 暂缓未废止，仍是选型唯一来源（`scripts/e54_*.py` 硬编码路径；所有者此前裁决留根） |
| `e52-highway-performance-plan.md` | 在办方案：批 0–6 与两轮真机根因修复已落码，但电视目标机复测待做、批 7 条件项（C3/C5、D4）未完成 |
| `张宇晴歌单.txt` / `经典歌曲.txt` | 私人歌单数据，非文档；不归档、不提交 |
| `docs/snapshot/`（20 张截图） | README / README_EN 引用的功能快照，非文档，不计入 |
| `docs/assets/`（glb/tex） | 可视化素材，被 E41 地球原型引用，非文档 |

**引用同步**：`sweep_archive_refs.py` 改写 4 组路径的 `docs/` 前缀引用（代码注释 / 构建注释 / 测试 / `docs/technical-overview.md` / 归档文档内链 / 在办方案 `e52-highway-performance-plan.md`）；`check_docs_links.py` 退出 0。

**变更史**：纯文档动作 + 代码/构建注释路径同步（实现已登记于 v2.40.6 / v2.40.7 与 §10.486、§10.490），`CHANGELOG.md` 不新增条目；`docs/` 两分支逐字节一致（`check_doc_parity.py` 退出 0）。

📌 `docs/` 根入库 Markdown 计数：本轮 −4（`volume-balance-dev-plan.md`、`volume-balance-review-log.md`、`e52-highway-terrain-drain-fix.md`、`ape-format-unsupported-plan.md`），现 **6 份 tracked**：`conventions-adaptive-ui` / `e52-highway-performance-plan`（在办）/ `e54-run-and-gun-survey`（在办）/ `gitee-mirror-setup` / `technical-overview` / `visualizer-effects-list`。

## 第四十五轮（2026-12-28，6 份）—— 歌词文字配色对比度自适应方案与五轮审阅记录定稿归档

> 所有者 2026-12-28 指示「好了，就这样定稿，把相关文档都归档」。功能已按 v2.40.8 / versionCode 248 落地并完成落地核对、真机反馈修复与 release 出包验签（`main` @ `cf9d0be`，`NASMusicTV-release-v2-40-8.apk`，60,841,370 B，14:12:55 +0800）。

| 文档 | 判定依据 |
|------|----------|
| `lyrics-contrast-plan.md` | 已按方案二实施：沉浸封面/黑胶全屏、写真 6 色歌词区、K 歌去框，分档门槛 + 覆盖率判据 + 阴影/局部 scrim 兜底；落地核对见 `docs/technical-overview.md` §10.491、`CHANGELOG.md` `[v2.40.8]`；真机反馈「写真逐字两色太接近」已订正 §3.6 与 `LyricsColorResolver`，所有者明示定稿 |
| `lyrics-contrast-plan-review-2026-12-27.md` | 第一轮审阅报告（v1.1→v1.2，9 必改 + 12 应改），随主方案一并归档 |
| `lyrics-contrast-plan-review-2026-12-27-r2.md` | 第二轮审阅报告（v1.2→v1.3，5 必改 + 4 应改 + 11 校正），随主方案归档 |
| `lyrics-contrast-plan-review-2026-12-27-r3.md` | 第三轮审阅报告（v1.4→v1.5），随主方案归档 |
| `lyrics-contrast-plan-review-2026-12-27-r4.md` | 第四轮审阅报告（v1.5→v1.6），随主方案归档 |
| `lyrics-contrast-plan-review-2026-12-27-r5.md` | 第五轮审阅报告（v1.6→v1.7，11 项全订正），随主方案归档 |

### 未归档清单（留根，附理由）

| 文档 | 留根理由 |
|------|----------|
| `technical-overview.md` | 活文档，§10.N 持续追加 |
| `conventions-adaptive-ui.md` | 活文档，约定持续维护 |
| `visualizer-effects-list.md` | 活文档，随 `AppSettings.kt` 枚举持续更新 |
| `gitee-mirror-setup.md` | 活文档，发布指引（`GiteePrimaryGateTest` 硬编码读取） |
| `e52-highway-performance-plan.md` | 在办方案：电视目标机复测与批 7 条件项（C3/C5、D4）未完成 |
| `e54-run-and-gun-survey.md` | 在办方案：Phase 2~6 暂缓未废止，仍是选型唯一来源（`scripts/e54_*.py` 硬编码路径） |
| `ui-style-switch-feasibility.md` | 在案评估文档（v1.8，未实施，待所有者裁决；工作树 Owner 自有未提交改动，不随本轮归档动作） |
| `张宇晴歌单.txt` / `经典歌曲.txt` | 私人歌单数据，非文档；不归档、不提交 |
| `docs/snapshot/`（20 张截图） / `docs/assets/`（glb/tex） | README 功能快照与 E41 原型素材，非文档，不计入 |

**引用同步**：`sweep_archive_refs.py` 改写 6 组路径的 `docs/` 前缀引用（`app/build.gradle.kts` 注释、`docs/technical-overview.md` §10.491、归档方案与五份审阅报告内链）；归档方案状态头补「已实施并定稿」标记；`python scripts/check_docs_links.py` 退出 0、死链 0 新增。

**变更史**：纯文档动作（实现与真机修复已登记于 v2.40.8、`§10.491` 与 `CHANGELOG.md`），`CHANGELOG.md` 不新增条目；`docs/` 两分支逐字节一致（`check_doc_parity.py --check` 退出 0）。

📌 `docs/` 根入库 Markdown 计数：本轮 −6（方案 1 + 审阅 5），现 **7 份 tracked**：`conventions-adaptive-ui` / `e52-highway-performance-plan`（在办）/ `e54-run-and-gun-survey`（在办）/ `gitee-mirror-setup` / `technical-overview` / `ui-style-switch-feasibility`（在案评估）/ `visualizer-effects-list`。

## 回滚

归档为**纯移动**（`git mv`，历史保留），未删除任何内容。整体回滚：

```bash
git checkout -- docs CHANGELOG.md AGENTS.md
git clean -fd docs/archive docs/articles   # 若需连新目录一并撤销
```
