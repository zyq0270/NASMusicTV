# 网络音乐源稳定性改进方案

> 状态：方案待评审（2026-12-08 起草；同日完成内置 LX 源清单替换——5 个旧 URL 全部失效，已按当日实测全部替换为新清单，见 §2）
> 需求来源：所有者反馈「现在的 Meting 音乐源，搜索到很多都是试听版，需要增加更加稳定的音乐源，但不自建」

## 1. 问题定义

两层问题叠加：

1. **试听版**：公共 Meting 实例以**匿名 token** 访问网易等平台，VIP 歌曲只返回 ~30 秒试听片段（2026 年多个独立来源交叉证实）；免费歌曲（`fee==0`）匿名访问可拿完整版。**只有带 cookie 注入的实例才稳定给 VIP 完整版**，而这类实例是个人服务、无 SLA。
2. **不稳定**：公共端点生态 2026 年明显衰退——旗舰 Meting-API 仓库 2026-03 归档、默认实例 `api.i-meto.com` 2026-04 起 NXDOMAIN；2026-12-08 实测一半候选端点探测失败（域名迁移 / 证书过期 / 5xx）。**单点依赖任何公共端点都不可靠。**

**试听版的漏出点要分层看待**，后续路径各管一层：

- **搜索层**：搜索结果本身即试听版（结果列表展示的就是 30s 片段）——防御方是网易原生免鉴权优先搜索（§2 第四行）；
- **取链层**：搜索结果正常但播放直链是 30s 片段——防御方是洛雪（LX）取链增强 + 短曲重解析（§2 第二、三行）。

## 2. 现状盘点（App 既有防线）

改动前必须先知道 App 已经有什么——四层防线均已落地：

| 层 | 位置 | 作用 |
|---|---|---|
| 网易原生免鉴权优先搜索 | `MetingApiService.searchNativeFirst`（`MetingApiService.kt:238`）+ `SearchAggregator.kt:275`（`nativeFirst=true`） | **搜索层**防御：统一搜索入口专属，网易已注入且平台为 netease 时先打免鉴权原生接口拿完整版，失败经 2.5s 子闸门降级到端点链；不影响天气电台 / 歌单补全等其他消费方 |
| Meting 端点链 | `backend/network/MetingApiService.kt`（`searchViaEndpoints` / `buildEndpointFallbackOrder`） | 当前选中端点优先 + 预设端点 fallback 串行链 |
| 洛雪（LX）取链增强层 | `backend/network/lx/`（18 文件：QuickJS 脚本宿主 + L1/L2/L3 验证 + 健康注册表） | **取链层**防御：Meting 解析**之前**先问脚本拿完整版直链，命中即返回；全档失败逐字符退回原 302 链路 |
| 短曲重解析 + 跨源替换 | `backend/network/FullSongResolver.kt`、`NetworkMusicManager.isStillTrial`、`RejectedPlayUrlStore`、`ShortTrackPolicy` | 播放中实测时长 ≤60s 判试听版 → 丢弃该链接指纹 → 换候选 / 跨源重解 |

**关键事实：出厂默认内置 5 个 LX 取链源**（`LxSourceEntry.DEFAULT`）。2026-12-08 实测上一批 URL **全部失效**（墨澜 / 星澜 / HYW 脚本文件改名或删除 ⇒ 旧 URL 一律 404；星海脚本虽在但后端已死——`yy.zddyr.top` 被注册局封禁、`zrcdy.dpdns.org` 回 410/429；仅 1010 存活），已按当日实测**全部替换**为新清单：

| 槽位 | 名称 | 新 URL（2026-12-08 大陆网络实测 200） |
|---|---|---|
| 1 | 墨澜 Molan | ghproxy.net 镜像 → `shiliu6924/lx-music-source` 的 `墨澜2.4.0.js`（原 2.3.4 URL 已 404） |
| 2 | 星海 XingHai | `yy.kxwa.top/lx/xinghai-music-sourcev3.2.23.js`（官方新域名 v3.2.23，旧后端全断） |
| 3 | 1010 音源 | ghproxy.net 镜像 → `Lingeng27/lx-music-1010-source` 的 `1010.js`（唯一原样存活的源，换镜像） |
| 4 | 星澜 StellarWave | ghproxy.net 镜像 → `pdone/lx-music-source` 的 `xinglan/latest.js`（固定文件名，上游升级免改清单） |
| 5 | HYW 公益版 | ghproxy.net 镜像 → `pdone/lx-music-source` 的 `hyw/latest.js`（固定文件名，同上） |

星海是上一轮反馈中被问及的那个源——它仍在 App 里，角色是「取链增强」而非搜索源，但必须升级到 v3.2.23（新域名 + 服务端签名 token，旧脚本自签 token 会 403）。

⚠️ 替换的边界与代价：

- **`withNewDefaults` 迁移是「清死换活」（所有者 2026-12-08 裁决）**（`LxSourceEntry.kt:79-83`）——失效的源脚本已全部无法访问，用户 DataStore 里已登记的旧 5 条失效记录**直接移除**，新 5 条可用源写入；不在列表里留下任何无法访问的源（避免设置页出现永远红的条目）。⚠️ 「清死换活」是**迁移期在 `parseList` / `withNewDefaults` 内自动清理失效记录**，与「新增用户可见的手动删除入口」是两回事——后者仍不做（产品决策，见 §7）；用户自行导入的自定义源不在清除范围，由用户自行管理；
- 4 个源走第三方镜像 ghproxy.net、1 个走自建域名——两者均非长期稳定保障（§7 风险）。

**因此本需求的第一诊断项不是「加源」，而是「LX 通道为什么没拦住试听版」**，可能成因：

- `lxEnabled` 设置开关未打开（`NasMusicApp.kt:647` 启动期只在开关打开时加载脚本）；
- 脚本只登记了 URL、正文未下载（`installedAt = 0`，需「刷新全部」）；
- 该平台在脚本里全档失败（`LxPlayUrlEnhancer` 记 `markFailure` 后回退 Meting）；
- 跨源替换预算耗尽后兜底播了试听版（`ReplacementBudget`）。

## 3. 外部调研结论（2026-12-08）

### 3.1 公共 Meting 实例现状

| 实例 | 备注 |
|---|---|
| `api.qijieya.cn/meting/`（祈杰） | 支持 cookie 注入（VIP 完整版）；累计调用 8900 万次；正迁移 `musicapi.qijieya.cn`（迁移期 404/521） |
| `meting.mikus.ink/api`（mikus） | cookie 注入、大陆部署；探测时 522（Cloudflare 超时，时好时坏） |
| `meting.api.redcha.cn/api`（红茶） | 探测正常；⚠️ **已内置在代码预设端点中**（`MetingApiService.kt:184-188`） |
| `met.liiiu.cn/api`（清羽） | 明示「暂时仅供个人使用」 |
| `music.3e0.cn/`、`met.api.xiaoguan.fit/api`、`meting-api.saop.cc/api`、`api.injahow.cn/meting/` | 博客插件生产在用 |
| `meting-api.9887665.xyz/api` | 社区对默认实例死掉后的临时替代 |

> 预设端点现状：`PRESET_ENDPOINTS`（`MetingApiService.kt:184-188`）已有 3 个（mikus、redcha、qijieya）；其中 mikus / redcha 实测**只支持 netease**（`NETEASE_ONLY_ENDPOINTS`，`:197-200`），对 kg/tx 平台会回 400。

### 3.2 LX 生态 HTTP API（plain HTTP JSON，最有价值的并行源方向）

| 端点 | 说明 |
|---|---|
| GD Music API `music-api.gdstudio.xyz/api.php` | **调研当天验证存活**；搜索 + 取链 + 封面 + 歌词；HTTPS；限流 50 次/5 分钟；**CC BY-NC 4.0（仅非商业）** |
| 聚合 API `api.music.lerd.dpdns.org/{source}` | POST `{musicInfo:{songmid}, type:quality}`；wy/tx/kw/kg/mg；被大量 lx 源内嵌为标准后端 |
| HYWmusic `103.79.184.97/api/music/url` | 公益、活跃维护；**卡密嵌在脚本里**——⛔ **新接入该 HTTP API** 不接入（他人凭据）。与出厂内置的 HYW LX 脚本（§2）关系：禁令针对的是**新接入 API**，内置脚本属既有社区脚本分发形态（§5 已裁定不改脚本分发），两者不构成同一合规判断 |
| 念心 / 长青 SVIP 类 | 灰产资源站——⛔ 不接入 |
| TuneFree `api.tunefree.fun` | 统一解析器、自动源切换（netease→kuwo→qq）；⚠️ 调研时发现**证书过期**，状态衰减中——暂列候选，不优先 |

### 3.3 社区共识

单点必死，存活模式 = **多后端聚合 + 自动回退**（星澜 100+ 后端、lx 源每平台 15~20 后端）。社区状态板：`pdone/lx-music-source`（每日探测，`health-status` 分支 `health-state.json`，2026-12-05 仍更新）。⚠️ `blog.2t5.me` 实例清单**已无法解析（ENOTFOUND，2026-12-08 实测）**，不再作为复核来源。

## 4. 方案设计

三条路径，按改动量与收益递增：

### 路径 A：诊断并修好 LX 通道（零/极小改动，优先做）

**先量化，再定投入**：

- **第一项（最高优先）**：验证 `searchNativeFirst` 网易原生路径的实际命中率与是否开启（`MetingApiService.kt:238`、`SearchAggregator.kt:275`）——它直接作用于**搜索层**，是最贴近用户反馈症状的既有防线；若已生效且有效，问题规模可能被高估，B/C 投入决策据此修正；
- 统计一轮真实使用的**试听版率**（按搜索层 / 取链层分层，复用 `isStillTrial` 的判定能力加会话内统计或既有埋点），作为 B/C 投入的量化基线；
- 确认 `lxEnabled` 开关状态与设置页入口是否可达；
- 确认出厂 5 源脚本正文是否已下载、验证状态（设置页「验证」按钮，`LxProbeRunner`）；
- 抓一轮真实试听版案例：logcat 过滤 `MetingDiag` / `LxEnhance`，确认试听版是在哪一层漏掉的（LX 未命中 → Meting 匿名 token → 试听）；
- 结论决定后续投入：搜索层与取链层**分别量化**后，若 LX 通道修好 + nativeFirst 生效后试听版已大幅减少，B/C 可缓。

### 路径 B：Meting 端点轮换（小改动）

- `buildEndpointFallbackOrder` 的预设清单**从现有 3 个扩至 5~6 个**（现有：mikus、redcha、qijieya，`MetingApiService.kt:184-188`），优先 cookie 注入型，匿名型作备份。mikus 探测时 522 属**瞬时状态**——cookie 注入型对 VIP 完整版的价值高于瞬时可用性，由本路径的健康统计机制处理其不稳定；
- 加**每端点失败计数 / 健康统计**（失败 N 次的端点临时降序），实现对齐 `LxSourceRegistry` 的健康注册表模式，两通道健康语义统一；
- ⚠️ 端点清单是用户可配置的（`getMetingApiBaseUrlSync`）——**用户自定义基址时也参与健康统计**，但不强制降级：用户显式选择的端点始终排第一，健康降序作用于其余候选（自定义端点不因健康降序被移出链，避免「用户选的端点被系统悄悄替换」的越权感）；
- ⚠️ `NETEASE_ONLY_ENDPOINTS`（mikus / redcha 只支持 netease，`:197-200`）在轮换链中需按平台过滤——当前平台为 kg/tx 时跳过这些端点，避免无效请求拖慢取链；
- 验收：任一端点死亡时搜索/取链自动落到下一个，日志可见端点切换；kg/tx 平台下不出现 netease-only 端点的无效尝试。

### 路径 C：接入 LX 生态 HTTP API 作并行源（中改动，收益最高）

- 新增一个 `NetworkMusicService` 实现（继 `MetingApiService` / `BaiduNetdiskService` / `JamendoService` 之后的第 4 个，也是 **Meting 取链通道的第二个并行源实现**）；**【LX HTTP API】是本路径的功能 / 开关名，GD API 是该开关下首个接入的后端实现**，后续可替换为聚合 API 等候选（§3.2）；GD API 优先：文档最全、当日验证存活、协议简单：搜索 + `type=url`；
- 接入范围：**先只做搜索 + 取链**；封面 / 歌词是否纳入待定——若纳入需评估与 Coil / LyricsManager 的兼容，不纳入则沿用现有链路；
- **设置开关**：设置页【网络音乐源】区块内、【Meting】开关**上方**新增【LX HTTP API】开关；与【Meting】开关**互相独立**——两个开关各自可独立取链、独立支撑网络音乐源的数据播放：仅开 Meting 时播放完全走 Meting 链路；仅开 LX HTTP API 时由所选端点独立取链；两者同时开启时 LX HTTP API 在前试、未命中回退 Meting；开关状态驱动 `NetworkMusicManager` 的注册 / 注销时机（对齐 `BaiduNetdiskService` 的现有模式）；
- **端点列表**：通道内不设多开关，采用「**列表选默认端点 + 顺序回退**」（与 Meting 端点管理方式对称，避免用户误以为可并行启用）：内置候选端点（GD API 为默认）+ 用户可添加自定义端点 URL；用户**选择默认端点**，其余按健康统计排 fallback 顺序——用户选的始终排第一，健康降序作用于其余候选（对齐 §4 路径 B 的健康统计规则），端点列表显示验证 / 健康状态；
- **链路交互**：多源取链的串行 / 并行策略与超时预算——三开关全开时的取链优先级为 **① LX HTTP API → ② LX 脚本 → ③ Meting**：LX HTTP API 最轻量（纯 HTTP、无 QuickJS runtime、协议简单），先试、命中即返回；LX 脚本为主力聚合层（内嵌 100+ 后端、覆盖面广），次之；Meting 为兜底（匿名 token 可能只给试听），最后走；各层命中即返回、不并行以避免时延叠加。现有 `RESOLVE_BUDGET_MS`（12s，`MetingApiService.kt:158`）为单曲总预算，新源试取链的超时口径（独立超时还是受 12s 总预算约束、`ReplacementBudget` 按源分配还是全局共享）、新源与 `searchNativeFirst` 的关系、以及在 `NetworkMusicManager.orderedServices()`（`FALLBACK_SOURCE_ORDER`）排序中的位置，均在实现时定；
- **限流**：GD API 限流 50 次/5 分钟——一次搜索可能触发多次取链，需做本地节流 + 命中限流（429）时降级回 Meting 链路，评估搜索频次与取链并发的影响；
- 跨平台分发的意义：kw/kg/mg 平台免费完整版可能远比网易匿名访问多——**这是核心收益假设，待路径 A 诊断实测验证**；
- 聚合 API 等其余候选（§3.2）：GD 先行，其余候选在路径 A 诊断结果出来后决定排期或明确排除；
- ⚠️ GD API 为 CC BY-NC 4.0：App 保持个人非商业使用即可，README/文档注明来源；
- ⛔ 不接入任何需要第三方卡密 / apikey 的端点（HYWmusic、chksz、念心、长青）——公开仓库掺入他人凭据有合规风险；
- 数据迁移：新增源对老用户设置的兼容——沿用 `LxSourceEntry.parseList` 的「清死换活」迁移模式：内置清单中已失效的旧源记录**直接移除**，新可用源写入，迁移结果需验证（设置页可见新源、无失效条目、启停与验证状态正确）。

### 推荐组合

**A → B → C 分阶段**，A 的诊断结果（搜索层 / 取链层分别量化）决定 B/C 的优先级与投入规模。A 可能是「开关没开 / nativeFirst 未生效」级别的零成本修复。

## 5. 不做清单

- ⛔ 不自建任何 API 服务（所有者明示）；
- ⛔ 不接入灰产端点（卡密 / SVIP 灰链）；
- ⛔ 不做单点依赖——任何单一端点（含新接入的）都只作候选之一；
- ⛔ 不改 LX 脚本分发形态（脚本不随 APK 分发，出厂只登记 URL——既有裁决）。

## 6. 实施步骤与验收口径

1. **A 诊断**（本轮即可做）：真机播放一首已知 VIP 试听案例 → logcat 过滤 `MetingDiag`、`LxEnhance`、`ShortTrack` → 定位漏层（搜索层 / 取链层）；同时确认 `searchNativeFirst` 命中率、统计试听版率基线；
2. **A 修复**：按诊断结果修（开关引导 / nativeFirst 引导 / 脚本刷新引导 / 源增换）；
3. **B 端点轮换**：扩充预设清单 + 健康统计（对齐 `LxSourceRegistry` 模式）+ 用户自定义基址的降级规则 + netease-only 平台过滤；验收 = 单端点死亡不影响搜索与取链，kg/tx 平台无无效尝试；
4. **C 并行源**：GD API 第 4 个 `NetworkMusicService` 实现 + 多源路由 + 本地节流 + 设置页【网络音乐源】区块【Meting】开关上方的【LX HTTP API】独立开关（含端点列表选默认 + 顺序回退）；验收 = 两个开关各自独立取链、独立支撑播放（仅开 Meting 走 Meting 链、仅开 LX HTTP API 由所选端点独立取链、双开时 LX HTTP API 在前试未命中回退 Meting），端点切换默认项生效且健康统计按预期降序，同一首歌 Meting 试听时 GD 命中完整版，或跨源替换自动完成；API 22 设备验证（纯 HTTP JSON 客户端，无新增 API 级别依赖，随老设备基线验证）；
5. 每步实施完成后按仓库规范同步 `CHANGELOG.md` 与 `docs/technical-overview.md` §10（本方案为待评审计划，落地后才记变更史）。若本方案长期悬置未落地，按文档归档规则处置。

## 7. 风险与合规

- 全部候选均为**逆向非官方接口**，违反平台 ToS；App 保持 GPL v3 / 个人非商业使用；
- **许可澄清**：GD API 的 CC BY-NC 4.0 约束作用于**服务与数据使用**——App 是调用方、不分发其代码，与 App 的 GPL v3 许可不构成冲突，README/文档署名即可；
- **资源成本**：LX 层每个启用脚本常驻一个 QuickJS runtime（单 runtime < 15 MB，`LxHostPool` 注释自述）+ 独占线程，启用源数上升直接推高常驻内存与线程数——路径 A 若诊断为「需更多 LX 源」，在 API 22 老电视（所有者兼容基线）上需设**启用源数上限或按设备内存分级**的策略；路径 C 为纯 HTTP JSON 客户端，**不增加 QuickJS runtime 内存占用**，其多源**串行**取链的内存 / 线程成本同样需评估；
- **用户配置扰动**：路径 B/C 均涉及老用户已写入 DataStore 的端点 / 源列表，需数据迁移与兼容（沿用 `LxSourceEntry.parseList` 迁移模式，**清死换活**——内置清单中失效源直接移除、新可用源写入），迁移结果纳入验收；
- **维护成本**：LX 脚本正文随上游变动、GD API 公益维护无 SLA——端点清单**每季度复核**（复核来源：`pdone/lx-music-source` 每日探测分支，`blog.2t5.me` 已失效不再使用），复核结果随版本发布同步到预设清单；
- **镜像与自建域名的寿命**：本次内置清单 4/5 走第三方镜像 ghproxy.net（可能失效 / 限流 / 政策变动）、1/5 走自建域名 `yy.kxwa.top`（星海旧域名 `yy.zddyr.top` 就是被注册局封禁的先例）。**两者都不构成长期稳定保障**——内置清单是「当前实测可用」的快照，失效即触发下次替换（按「清死换活」策略，老用户侧的旧失效源在迁移时直接移除，见 §2 替换边界）；
- 公共端点随时死亡——本方案的核心不是「找到稳定源」而是「让任何单点死亡都不致命」。

---

*调研证据来源：github.com/xizeyoupan/Meting-API（归档通告）、github.com/metowolf/MetingJS/issues/106、music-api.gdstudio.xyz 官方文档、api.tunefree.fun 文档、github.com/pdone/lx-music-source（每日探测）、内置源清单替换 URL 于 2026-12-08 由 @librarian 实测 + 本机大陆网络复验。*
