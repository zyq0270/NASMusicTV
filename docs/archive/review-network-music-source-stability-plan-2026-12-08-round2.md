# 网络音乐源稳定性改进方案 — 完整审阅（2026-12-08 第二轮）

> 范围：`docs/archive/network-music-source-stability-plan.md` 全文 §1–§7 + 文末证据来源；对照 main 工作树源码逐条核验。（方案与本报告已于 2026-12-12 一并归档至 `docs/archive/`。）
> 性质：**只审阅，未改方案**。上一轮 21 处 ⚠️ 订正已确认落位，本轮不重复列为缺陷；外部端点可用性沿用上一轮实测（5 条 LX URL 200 / GD `types=search` 503），本轮未重测。

## 结论

A → B → C 的分级、诊断优先、清死换活边界、接口义务等订正后，方案主线成立。
但 **路径 C 的产品前提「两个开关互相独立、仅开 LX HTTP API 也能独立支撑播放」在现有代码里不成立**：可见性判定、统一搜索过滤、取链路由三处都把新源绑死在 Meting 上，且方案只提了 `orderedServices()` 排序，未覆盖这三处。另有「清死换活」缺实施步骤、超时/节流数值未闭合、B 路径候选端点未列实等重要缺口。

| 级别 | 条数 | 摘要 |
|---|---|---|
| 阻断 | 2 | C 的开关独立性被可见性/过滤挡住；取链优先级无法靠现有服务排序实现 |
| 重要 | 4 | 清死换活缺步骤与验收；时延/节流无数值；B 端点清单未列实；诊断日志依赖 Debug 构建 |
| 建议 | 4 | 清单替换表述、复核来源混用、VIP 机制出处、取链层界表述 |

---

## 一、阻断（C 路径开工前必须解决）

### R1 新源被「Meting 开关 + METING_SOURCE 过滤」双重挡住，§4C/§6 的开关独立性验收必然失败

方案 §4C（L116）与 §6 步骤 4（L143）声称「仅开 LX HTTP API 时由所选端点独立取链、独立支撑网络音乐源的数据播放」。现状有三道闸门，方案均未提及：

1. `SourceVisibility.kt:70`：`MusicSourceType.NETWORK_MUSIC -> metingEnabled()`。Meting 关 ⇒ `SearchAggregator.kt:269-271` 的 NETWORK_MUSIC 分支**整支跳过**，`networkMusicManager` 根本不会被查询。
2. `SourceIdentifier.kt:65-67`：未知 `networkSource` 静默归入 `NETWORK_MUSIC` ⇒ 新源的 Song 同样受 Meting 开关门控。该文件与 `SourceVisibility.kt:28-33` 的注释**已经明确警告过这个坑**（「未来的独立网络源会莫名受 Meting 开关影响……新增网络源时必须同步更新映射」），方案没有接住这条既有约束。
3. `SearchAggregator.kt:280`：`manager.search(...).filter { it.networkSource == NetworkSongId.METING_SOURCE }`。即使新源在 `orderedServices()` 里排第一并返回结果，统一搜索也会把这些结果**全部丢掉**。

⇒ 仅开 LX HTTP API 时：搜不到歌 ⇒ 无从播放；「独立开关」只是注册了一个用不上的服务。
**修订建议**：在 §4C 增加「来源身份与可见性」前置项——新增 `networkSource` 常量、`Song.sourceType` 映射、`SourceVisibility` 判定（新源开关单独控制 NETWORK_MUSIC 或新增来源类型）、`SearchAggregator` 过滤条件改为「属于已启用的网络源」；并把「仅开 LX HTTP API 时统一搜索可见且可播放」写进 §6 步骤 4 的验收。注意不能靠让新服务沿用 `sourceId=meting` 绕过：`services` 是 `ConcurrentHashMap`（`NetworkMusicManager.kt:85-86`），同 key 会互相覆盖。

### R2 「LX HTTP API → LX 脚本 → Meting，未命中回退」无法通过现有服务排序实现

方案 §4C（L116、L118）把取链优先级寄托在 `orderedServices()` 的排序上。但 `NetworkMusicManager.kt:68-71` 的注释明确 its 边界：**只影响 `search` / `searchCoverUrl` / 跨源替换，不改变 `resolvePlayUrl` 按 `networkSource` 的精确路由**；实现见 `:301-311`——`song.networkSource` 未注册即 `ResolveResult.failure`，**没有源间 fallback**。另外 `FALLBACK_SOURCE_ORDER`（`:76`）是白名单，未列出的新源被 `orderedServices()`（`:598-601`）按 sourceId 字典序排到最后，与「LX HTTP API 在前试」方向相反。

⇒ 搜索阶段能靠排序让新源先试；播放阶段一首标记为新源的歌失败后不会落到 Meting，标记为 Meting 的歌也不会先试新源。
**修订建议**：明确「回退」发生在哪一层并写进方案：是在新服务内部串联 GD →LX 脚本→Meting，还是在 manager 的 resolve 链里显式加跨源 fallback（同时处理 `RejectedPlayUrlStore` 指纹、`ReplacementBudget` 配额）；并说明 §4C 的三层里 LX 脚本实际是 `MetingApiService` 内部的 enhancer（`LxPlayUrlEnhancer.kt:104`），不是独立服务，三者不是同一层级的三个 `NetworkMusicService`。

---

## 二、重要

### H1 「清死换活」缺实施步骤与验收，§5/§7 的承诺无落点

方案 §2（L44-46）、§4C（L124）、§7（L151、L153）、§5（L136）四处都依赖「迁移期自动清死换活」，并已正确订正为**尚未实现**。但 §6 五步里没有任何一步实现或验收它：步骤 2 是 A 修复，步骤 3 是 B，步骤 4 是 C，步骤 5 是文档同步。代码侧也确实没有：`LxSourceEntry.parseList`（`:58-67`）与 `withNewDefaults`（`:79-83`）仍只增不删，全仓 `app/src/main/java` 无第二处清理逻辑；`idOf(url)` 由 URL 哈希派生（`:94-99`），新 URL ⇒ 新 id ⇒ 老用户升级后旧 5 条 + 新 5 条并存，旧 5 条永远红。
**修订建议**：在 §6 增加独立步骤（置于 C 的迁移之前），实现「只清内置清单派生、保留用户自定义」的清理，并写验收：老用户升级后设置页只有 5 条新源、无失效条目、启停/验证状态正确。

### H2 取链超时与节流仍然没有可判定数值

§4C（L118、L119）已订正为「须给出具体数值 / 须落到可判定数值」，并给了示例（「5 分钟窗口 ≤50」「N 秒内同曲不重复取链」），但方案正文仍未给出实际取值；§6 步骤 4（L143）的验收写成「≤ 实现前定下的数值」，等于验收时再定义。现状基线可参照 `SearchAggregator.kt:102-106`（网易优先 2.5s 子闸门 + 端点链 p95 ≈4.85s，网络分支总超时 8s）与 `MetingApiService.kt:158`（`RESOLVE_BUDGET_MS = 12_000L`）。
**修订建议**：开工前在 §4C 固定四个数：新层独立超时、总预算与新层关系、`ReplacementBudget` 按源分配还是全局共享、节流窗口/阈值；§6 直接引用这些数值。

### H3 路径 B 的 5~6 个预设端点未列实，「cookie 注入型优先」没有候选映射

§4B（L102）要求从 3 个扩至 5~6 个并「优先 cookie 注入型」，但 §3.1 表格里明确标注 cookie 注入的只有 qijieya 和 mikus——**两者已经在现有 3 个预设里**。其余候选（`music.3e0.cn`、`met.api.xiaoguan.fit`、`meting-api.saop.cc`、`api.injahow.cn/meting`、`meting-api.9887665.xyz`）既没标 cookie 能力，也没有存活/平台支持核验结果。落地时无法据此选端点。
**修订建议**：补一张「拟新增端点 | URL | 存活状态 | 支持平台 | 是否自带鉴权」表；同时把 `NETEASE_ONLY_ENDPOINTS`（`MetingApiService.kt:197-200`，目前仅 2 个、且只在设置页灰字用到，见 `SettingsBranch.kt:188`）的平台过滤与新端点核验绑定，否则 L108 的「kg/tx 跳过」无法验收。

### H4 A 诊断的 logcat 口径在 release 包上不成立，命中率也缺统计定义

§4A（L97）与 §6 步骤 1（L140）要求 logcat 过滤 `MetingDiag` / `LxEnhance` / `ShortTrackReload`。但 `AppLog.kt:30-51`：`d`/`i` 仅 Debug 构建产生，`w` 只落盘不刷 logcat（release），只有 `e` 始终输出。`MetingDiag` 的 nativeFirst 命中日志是 `AppLog.d`（`MetingApiService.kt:250-261`），`LxEnhance` 的命中/回退日志主要是 `d`/`w`（`LxPlayUrlEnhancer.kt:61-97`），`ShortTrackReload` 用 `e`（`FullSongResolver.kt:114/126/130`）——release 包上前三类的关键信息在 logcat 里都看不到。
另外「命中率 / 试听版率」没有分母与窗口定义（`AppLog.d` 只是逐条日志），无法得出可比较的基线。
**修订建议**：明确用 Debug 构建做诊断（或改用 App 内日志导出）；给命中率定义（如「统一搜索请求中 native-first 命中占比，按平台 × 100 次请求窗口」），试听版率同理按平台统计。

---

## 三、建议

- **S1 清单替换的表述收口**：文首（L3）写「同日完成内置 LX 源清单替换」，但只替换了 `LxSourceEntry.DEFAULT` 的出厂清单（提交 `1967883`），老用户数据迁移未完成（H1）。§2 已订正，建议文首同步写「仅替换出厂清单，老用户迁移待实现」。
- **S2 §7 复核来源混用**：L152 的「端点清单每季度复核」引用 `pdone/lx-music-source` 每日探测分支——该状态板是 **LX 脚本**健康数据（§3.3 也是这么用的），不是 Meting HTTP 端点清单的探测来源。建议拆成两类复核来源。
- **S3 §1 VIP 机制仍无出处**：L11 已给「匿名 token ⇒ 30s」加了待实测的 ⚠️ 订正，但「只有带 cookie 注入的实例才稳定给 VIP 完整版」仍是断言，文末证据列表无直接出处。建议补出处或降为待验证假设（与路径 A 的实测结果挂钩）。
- **S4 §4C 层界表述**：L116/118 的「① LX HTTP API → ② LX 脚本 → ③ Meting」三层里，②实际嵌在③内部（enhancer），实现时容易按三个独立服务去排。建议加一句「②是③内部的取链增强层，①与③才是两个 `NetworkMusicService`」，与 R2 的修订一起落。

---

## 四、代码引用核验（逐条对照）

本轮核验 17 处 file:line / 符号引用，**全部准确**，上一轮订正均已落位：

| 方案引用 | 核验结果 |
|---|---|
| `MetingApiService.kt:238` `searchNativeFirst` | 声明行一致；生效条件 `netease != null && serverProvider() == DEFAULT_SERVER`（`:248`） |
| `SearchAggregator.kt:275` `nativeFirst=true` | 一致；统一搜索分支另有 `:280` 的 METING_SOURCE 过滤（见 R1） |
| `SearchAggregator.kt:102` 2.5s / p95≈4.85s | 一致；网络分支总超时 `NETWORK_TIMEOUT=8_000L`（`:106`） |
| `MetingApiService.kt:184-188` `PRESET_ENDPOINTS` | 3 个（mikus/redcha/qijieya），`DEFAULT_BASE_URL`=redcha（`:163`） |
| `MetingApiService.kt:197-200` `NETEASE_ONLY_ENDPOINTS` | 一致（mikus/redcha），仅用于设置页提示 |
| `MetingApiService.kt:158` `RESOLVE_BUDGET_MS` | `12_000L`，一致 |
| `MetingApiService.kt:310` `buildEndpointFallbackOrder` | 当前端点 + 全部预设，用户自定义基址确实排第一 |
| `LxSourceEntry.kt:58-67` `parseList` / `:79-83` `withNewDefaults` | 行号一致；行为是「只增不删」，方案已按订正写明 |
| `LxSourceEntry.kt:94-99` `idOf` / `:123-144` `DEFAULT` | URL 哈希派生 id；5 条新 URL 与方案表逐条一致 |
| `NasMusicApp.kt:647` `lxEnabled` 启动加载 | 一致；`AppSettings.kt:82` 默认 false |
| `FullSongResolver.kt:114` `ShortTrackReload` | tag 一致；§6 已订正，不再写 `ShortTrack` |
| `ShortTrackPolicy.kt:11` 60s 阈值 | `60_000L`，一致 |
| `NetworkMusicService.kt:164` `getPlaylist` | 确无默认值；`getArtistSongs`（`:81`）有默认，`resolveLyrics`（`:136`）无默认 |
| `JamendoService.kt:123` `= emptyList()` | 一致 |
| `SourcesSettingsSection.kt:50` / `:388-394` | 「只有 Meting 覆盖目录能力」「只放 Meting 一行」注释一致 |
| `NetworkMusicSection.kt:114` 遍历 `PRESET_ENDPOINTS` | 一致 |
| `NetworkMusicManager.kt:76` / `:590` / `:68-71` / `:301-311` | `FALLBACK_SOURCE_ORDER`、`orderedServices()`、路由边界均与方案表述可对齐（R2 除外） |

补充：`backend/network/lx/` 下 18 个 .kt，与方案 §2「18 文件」一致；`backend/network` 全目录无 cookie 处理代码，§4B「App 侧不注入 cookie」的订正成立。

---

## 五、处置建议

1. C 路径开工前先解决 R1/R2：明确新源的身份、可见性、聚合过滤与取链回退层，并同步 §6 验收；否则「双开关独立」只是文档承诺。
2. 在 §6 补两个步骤：清死换活的实现与验收（H1）、超时/节流数值定稿（H2），再进入 C。
3. B 路径开写前补候选端点实测表（H3）。
4. A 诊断明确用 Debug 构建与统计口径（H4），避免「本轮即可做」落空。
5. ⚠️ 后续（2026-12-08）：已按本报告订正原方案（R1/R2/H1–H4/S1–S4 全部落位，§6 步骤重编号 1–6）；本次订正只动文档，未改源码，文档性工作按所有者裁决不计变更史。
6. ⚠️ 再更正（2026-12-08）：原方案 §4C「仅开 LX HTTP API 时歌单/艺人页语义未定义、须实现前二选一」系误判——设置页【歌单与艺人数据源】（`settings_group_default_source`）已有独立来源配置与空态提示（`NetworkMusicManager.kt:491/511/524`、`SourcesSettingsSection.kt:472-478`）。已在原方案 §4C 与 §6 步骤 5 更正；保留的真实风险是 `defaultSource` 自愈（`:205-210`）不得选到不提供目录的新源。
