# 网络音乐源稳定性改进方案 文档审阅

### 用户原始 QUERY
> 完整审阅："D:\hxzhang\MyGithubSoftware\NasAudio\NASMusicTV\docs\network-music-source-stability-plan.md"
>
> 注：该方案已于 2026-12-12 随本审阅件一并归档，现址 `docs/archive/network-music-source-stability-plan.md`（原话路径保留作历史保真）。

### 明确调整
无

### 需求清单
- r1（must，content_quality）：逐节完整审阅该方案文档，覆盖 §1–§7 及附录来源，不遗漏章节。
- r2（must，content_quality）：核对文档对代码位置的引用（file:line、类名、函数名、常量名）与仓库实际一致，错误逐条列出。
- r3（must，content_quality）：核对文档内事实性断言（既有防线、默认清单状态、端点清单、API 限制）与实际代码/配置一致。
- r4（must，content_quality）：评估方案逻辑自洽性（A/B/C 路径依赖、开关语义、迁移策略、验收口径可验证性）与内部矛盾。
- r5（must，delivery）：输出结构化审阅意见，按严重度分级并给出可执行的修订建议；仅当用户要求时才改原文档（本轮为审阅，不擅自改写方案）。
- r6（must，delivery）：用户 2026-12-08 追加「订正原方案」——将审阅确认的阻断/重要/建议项落回 `docs/archive/network-music-source-stability-plan.md`（当时在 `docs/` 根），保留原方案的三条路径设计与分级，只修事实、接口义务、验收口径与引用。
- r7（must，delivery，用户 2026-12-08 20:05 追加约束）：**文档性工作不用改 `CHANGELOG.md` 与 `docs/technical-overview.md`**——内置 LX 源清单替换属资料更新，不记变更史；方案 §6 步骤 5 按此收口。

### 环境理解
- 仓库：`D:\hxzhang\MyGithubSoftware\NasAudio\NASMusicTV`（Android TV 音乐播放器，Kotlin + Compose for TV）。
- 待审文档 150 行，§2 声称内置 LX 源清单已于 2026-12-08 全部替换（对应提交 `1967883`）。
- 文档涉及代码路径：`app/src/main/java/com/nasmusic/tv/backend/network/`（MetingApiService.kt、NetworkMusicManager.kt、FullSongResolver.kt、lx/）、`backend/SearchAggregator.kt`、`NasMusicApp.kt`、设置页。

### 规划及进度
#### 当前计划
- [x] 核对全部 file:line 引用与类/函数/常量名（r2）
- [x] 核对事实断言：默认 LX 清单、PRESET_ENDPOINTS、NETEASE_ONLY、预算常量、lx/ 文件数、第 4 个源实现前提（r3）
- [x] 评估方案逻辑与内部一致性、验收可验证性（r4）
- [x] 形成分级审阅意见并交付（r5）
- [x] 订正原方案文档（r6）：21 处 ⚠️ 订正已落位并复核（总行 150 → 158）
- [x] 核对：5 个内置 LX URL 实测 200；GD API search 503

#### 未解决项与下一步
- 审阅结论已交付；用户两次更正均为**同一类错误：跨对象 / 跨层级偷换**，已连带撤销原第 6、7 条。
- 【撤销 6】洛雪**脚本**子块（`LxScriptsSubBlock`）与新增【LX HTTP API】开关不是同一对象（§4C 原文已区分）⇒「子块属于 Meting 的视觉证据」不约束新开关位置，焦点顺序无需重排。
- 【撤销 7】文档「两个开关互相独立」指的是【Meting】与【LX HTTP API】**两个源级开关**，与脚本子块「依附父行（`enabled = engineOk && metingEnabled`）」不在同一层级，两者不构成「一套语义 vs 另一套语义」。同理「Meting 取链通道的第二个并行**源实现**」本身就是技术形态（参与取链必须实现 `NetworkMusicService` 并注册）与产品归类（Meting 通道体系）的双重表述，不是矛盾。
- 剩余结论已按同一标准（对象/层级是否一致）短回查，未再发现同类偷换。

#### 用户追问后的第三轮自查（用户问「其他审阅意见是否还有理解错误」）

共发现 4 处需修正，其余 10 条经复查成立：

1. 【已撤销·论据错】（用户 20:05 裁决文档性工作不计变更史）原阻断 2「清单替换未记变更史」的论据写「与 §6 步骤 5 冲突」——不准确。§6 第 5 步自述「本方案为待评审计划，落地后才记变更史」，而清单替换不在 §6 五步内。**正确论据**：`AGENTS.md` 引 `.opencode/rules.md` 要求「update `CHANGELOG.md` + `docs/technical-overview.md` §10 after verified changes」，`technical-overview.md` §8.2 同义。清单替换（`1967883`）已合入但 `CHANGELOG.md`（grep `LX|音源|洛雪|librarian` 无 12-08 条目）与 §10（末条 10.448，无 10.449）均缺 → 违仓库规范。严重度由阻断降为**重要**（只影响可追溯性）。
2. 【判级偏高】原阻断 4「§2「见 §7」断链」→ 降为**建议**。§7 全文（L138-146）确实无「手动删除入口」条目，属交叉引用不精确，不影响实施。
3. 【判级偏高】原重要 2「路径 A 量化未按平台分层」→ 降为**建议**。§4A L90 已限定「验证 searchNativeFirst **网易原生**路径」，作者知道其范围；只是「试听版率」统计项（L91）未提平台维度。
4. 【表述不准】原重要 4「时延缺验收」→ 保留重要，但改述：§4C L111 已将超时口径（独立 / 受 12s 约束、`ReplacementBudget` 按源分配还是全局共享、在 `orderedServices()` 排序位置）明列「均在实现时定」——不是遗漏，而是**延迟决策导致 §6 验收无可判指标**，而 L111 又声称「各层命中即返回、不并行以避免时延叠加」。

**复查新增硬证据**

- 「清死换活」在文档中共**三处**断言：§2 L43、§4C L117、§7 L143；代码 `withNewDefaults` 仅 3 行纯追加（`val missing = DEFAULT.filter { it.id !in known }; return stored + missing`），`parseList` 也无清理分支（L58-67）。
- `getPlaylist` 确无默认值：`NetworkMusicService.kt:164 suspend fun getPlaylist(playlistId: String): List<Song>`（对比 `getArtistSongs(...): ArtistSongsPage? = null`）；`JamendoService.kt:123` 显式 `= emptyList()`。
- 全局 grep `cookie|Cookie` 于 `backend/network` **零命中** → 「cookie 注入型」纯属端点自身特性。
- 末尾「调研证据来源」6 项无「匿名 token ⇒ 30s」出处。
- 文档无「附录」字样（`grep 附录` 无命中），§4C L113 原句仅为「待路径 A 诊断实测验证」。
- `§4A` 五项诊断（L90-95）全为现有链路指标，无跨平台抽样。
- 文档 §7 已对 `LxHostPool` 15MB 注明「注释自述」，故该条仅为可选建议。

### 关键证据及证据分析

**用户 2026-12-08 20:05 裁决带来的结论变更**

- 原「重要：清单替换未记变更史」条 **撤销**（用户明定文档性工作不计变更史）。方案 §6 步骤 5 已改为「文档性 / 资料性工作不计变更史；只有同时改变用户可见行为并随版本发布时才记录」。
- 因此「重要级」不再包含变更史项，剩余重要项为：getPlaylist 接口义务、A 依赖错配、时延验收缺口、null token 无出处。
- 仍需代码侧跟进的仅一项：`withNewDefaults` 的清死换活清理实现。
**引用准确性（13 处抽查，12 处准确）**

| 文档断言 | 代码实际 | 判定 |
|---|---|---|
| `MetingApiService.kt:238` searchNativeFirst | 声明行一致 | 准确 |
| `SearchAggregator.kt:275` nativeFirst=true | 一致（子闸门注释在 `:102`） | 准确 |
| `PRESET_ENDPOINTS :184-188` 3 个（mikus/redcha/qijieya） | 一致，`DEFAULT_BASE_URL`=redcha | 准确 |
| `NETEASE_ONLY_ENDPOINTS :197-200` | 一致（mikus/redcha） | 准确 |
| `RESOLVE_BUDGET_MS` 12s `:158` | `12_000L`（`:158`） | 准确 |
| `lx/` 18 文件 | 18 个 .kt | 准确 |
| `LxSourceEntry.kt:79-83` withNewDefaults | 行号一致，但行为是「只增不删」 | **行为相反** |
| `NasMusicApp.kt:647` lxEnabled 启动加载 | 一致（`lxEnabled` 默认 false，`AppSettings.kt:82`） | 准确 |
| isStillTrial / RejectedPlayUrlStore / ShortTrackPolicy / FullSongResolver | 均存在，阈值 60s（`ShortTrackPolicy.kt:11`） | 准确 |
| 第 4 个 NetworkMusicService | 现有 3 个（meting/baidu/jamendo，`NetworkMusicManager.kt:76`） | 准确 |
| `orderedServices()` / `FALLBACK_SOURCE_ORDER` | 一致（`:590` / `:76`） | 准确 |
| API 22 兼容基线 | `minSdk = 22` | 准确 |
| logcat 过滤 `ShortTrack` | 实际 tag 为 `ShortTrackReload`（`MetingDiag`/`LxEnhance` 准确） | 偏差（建议级） |

**阻断级证据**

- 清死换活：`LxSourceEntry.kt:69-83` KDoc「⚠️ 按 id 去重、**只增不删**：本仓库没有「删除脚本」入口」；`idOf(url)` 由 URL 派生（`:94-99`）⇒ 新旧 URL 不同 id ⇒ 老用户 = 旧 5 条 + 新 5 条 = 10 条（5 条永远红）。文档 §2 L43、§7 L143 声称已自动清理。提交 `1967883` 只改 DEFAULT 清单与文档，未动 `withNewDefaults` 逻辑。
- ~~变更史缺失~~【用户 2026-12-08 20:05 裁决撤销】：文档性 / 资料性工作不计变更史，清单替换不补记 `CHANGELOG.md` 与 §10，本项不计入审阅结论（原核实记录：两处均无 LX 清单替换条目）。
- GD API 实测（本轮）：`types=search` → **503**（两种参数各一次）；`types=url` → 200 返回直链。文档 §3.2「调研当天验证存活」+ 路径 C「先只做搜索 + 取链」+ GD 为默认端点。
- 交叉引用断链：§2 L43「（产品决策，见 §7）」，§7 实为风险与合规，无该条目。

**重要级证据（用户两次更正后从 7 条收敛为 5 条：原第 6、7 条均撤销）**

- `NetworkMusicService.getPlaylist` 无默认实现（必须实现），`resolveLyrics` 无默认；`SourcesSettingsSection.kt:50` 注释「只有 Meting 覆盖 getPlaylist / findArtist / getArtistSongs」⇒ 仅开新源时歌单/艺人页无数据，文档未定义语义。
- 【已撤销】原第 6 条「新开关放 Meting 上方与通道定位冲突」——误把洛雪**脚本**子块（`LxScriptsSubBlock`，`sources` 内 `row.key == METING_SOURCE` 下方插入）当作新增【LX HTTP API】开关的同类对象。两者不同：「LX HTTP API」是 §4C 的功能/开关名，GD API 只是其下首个后端；「洛雪子块」是既有脚本通道。故「仅有一行 Meting」「子块紧贴下方」均不约束新开关位置，焦点顺序自然延展为「LX HTTP API → Meting 行 → 子块 → 百度/Jamendo」，无需重排。但卡④ 自 v2.39.8 起的「只放 Meting 一行」（百度行因与卡③ 重复删除、Jamendo 独立成卡⑤，`SourcesSettingsSection.kt:388-394`）在新增一个独立源行时需重新确认，属产品决策复核，不计为本轮文档缺陷。
- 【已撤销】原第 7 条「与 Meting 互相独立」与脚本通道依附关系 —— 层级错配。`LxScriptsSubBlock.kt:137/141` 的 `enabled = engineOk && metingEnabled` / `lx_needs_meting` 描述的是「子块依附父行」，与「两个源级开关彼此独立」不是同一层级，不构成矛盾。另参第 6 条撤销记录。
- `MetingApiService.kt:238` nativeFirst 仅 `netease != null && serverProvider() == DEFAULT_SERVER` 生效 ⇒ 量化需按平台分层。
- §4C「核心收益假设待路径 A 验证」依赖错配：A 只能定位漏层，给不出 kw/kg/mg 完整版可得率。
- 时延：`RESOLVE_BUDGET_MS` 12s 是 Meting 单曲预算；`SearchAggregator.kt:102` 已记「网易优先 2.5s 子闸门 + 端点链 p95 ≈4.85s」⇒ 前置层缺预算值与总时延验收。
- §1「匿名 token ⇒ 30s」无直接可核来源（附录只有仓库/issue/文档链接）。

**建议级证据**

- `MetingApiService` 无 cookie 处理（grep 无命中）⇒「cookie 注入型」是端点自身特性，客户端不注入。
- `NetworkMusicSection.kt:114` 直接遍历 `PRESET_ENDPOINTS` ⇒ 扩到 5~6 会拉长设置页单选行。
- `LxSourceRegistry.kt` 是两级（脚本级 Broken / 平台级 Degraded，3 次 / 5 分钟）⇒ 与单级端点健康统计的映射需说明。
- `LxHostPool.kt:11` 与 `LxSourceEntry.kt:120` 的「<15 MB」均为注释自述，未实测。
- 5 个内置 LX URL 本轮实测全部 200（与文档一致）。

### 工具使用与问题反馈
- 外部探测：GD API search 503 / url 200，属服务侧时效状态，不重复重试；已如实标注。

### 中间产物与文档
- 订正后的方案：`docs/archive/network-music-source-stability-plan.md`（2026-12-12 归档前原地修改，150 → 158 行，21 处 ⚠️ 订正）。改动分组：①迁移行为（§2 替换边界、§4C 数据迁移、§7 用户配置扰动/镜像寿命）；②GD 实测（§3.2 表、§4C 首条）；③接口义务（§4C 新增 getPlaylist/resolveLyrics 条）；④验收口径（§4A 平台分层、§4B 健康统计映射/UI/cookie、§4C 时延与节流、§6 步骤 4 两条新验收）；⑤变更史与引用（§6 步骤 5 补记提醒、§2「见 §7」→「见 §5」并在 §5 补手动删除入口决策、logcat tag 改 `ShortTrackReload`）；⑥来源行补复验结论。
- 未动：路径 A/B/C 的设计与分级、§2 四层防线表、5 源清单表（其「第四行/第二、三行」自引仍有效）。