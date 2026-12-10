# 网络音乐源稳定性改进方案

> 状态：**方案定稿，可开发**（2026-12-08 起草；同日替换出厂内置 LX 源清单（`LxSourceEntry.DEFAULT`）——5 个旧 URL 全部失效，已按当日实测全部替换为新清单，见 §2；⚠️ 二轮订正：仅替换出厂清单，老用户数据迁移「清死换活」尚未实现，见 §2 与 §6 步骤 4）
> 2026-12-08 审阅后订正：修正「清死换活」的落地状态（裁决已下、代码未实现）、GD API 搜索接口实测状态、C 路径接口义务与验收口径、logcat 过滤 tag。**路径设计与分级不动**，改动处均标 ⚠️ 订正
> 2026-12-08 二轮完整审阅订正：补 C 路径新源的来源身份 / 可见性 / 聚合过滤约束、取链回退层级定义、清死换活实施步骤、超时与节流定稿数值、B 路径候选端点核验项、Debug 诊断口径，并把 §6 步骤重编号为 1–6。**路径 A/B/C 的设计与分级仍不动**，改动处标 ⚠️ 二轮订正
> 2026-12-08 三轮订正（开发定稿）：收口剩余全部未决项——来源身份复用 `NETWORK_MUSIC` + OR 判定、回退层落在 manager 显式跨源 fallback、新源插入 `FALLBACK_SOURCE_ORDER` 首位之后、`defaultSource` 不动、封面/歌词本轮不纳入、聚合 API 本轮排除、B 路径端点清单定稿、设置页折叠 + 健康徽标；⛔ 外部网络验证仍不进门禁（沿用二轮口径）。改动处标 ⚠️ 三轮订正。
> 2026-12-09 进度同步：**§6 步骤 1–5 全部实现完成**（代码侧落地 + 单测门禁齐备，详见 §8 完成标记）；⛔ 外部网络验证仍属运行期健康统计职责（如三轮口径），不因此升级为验收项。
> 2026-12-09 实施同步：**§9 四阶段全部落地**（通道更名【HTTP API】+ 多后端适配层 + 串行降级调度 + 设置页后端列表 + 门禁单测 37 例全绿，详见 `docs/technical-overview.md` §10.456）；版本号不升（所有者口径）。
> 需求来源：所有者反馈「现在的 Meting 音乐源，搜索到很多都是试听版，需要增加更加稳定的音乐源，但不自建」

## 1. 问题定义

两层问题叠加：

1. **试听版**：公共 Meting 实例以**匿名 token** 访问网易等平台，VIP 歌曲只返回 ~30 秒试听片段（⚠️ 订正：该机制尚无可直接核验的出处——§3 与文末来源均无直接证据，按路径 A 诊断实测确认后再作定论；不影响「先诊断再投入」的结论）；免费歌曲（`fee==0`）匿名访问可拿完整版。**只有带 cookie 注入的实例才稳定给 VIP 完整版**（⚠️ 二轮订正：此断言与上一句同源，文末证据列表无直接出处，§3.1 的实例自述仅作线索；按路径 A 实测确认后再作定论），而这类实例是个人服务、无 SLA。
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

- **「清死换活」是所有者 2026-12-08 的裁决，但代码侧尚未实现**（⚠️ 订正）——`withNewDefaults`（`LxSourceEntry.kt:79-83`）当前是**按 id 去重、只增不删**（`val missing = DEFAULT.filter { it.id !in known }` ⇒ `stored + missing`，KDoc 明示「本仓库没有『删除脚本』入口」），`parseList`（`:58-67`）亦无清理分支。`idOf(url)` 由 URL 哈希派生（`:94-99`），新旧 URL 不同 ⇒ id 不同 ⇒ **老用户升级后是旧 5 条 + 新 5 条 = 10 条**，其中旧 5 条永远验证失败——正是本条要避免的现象。裁决落地前，迁移效果**不得**再写成「直接移除」。
  - 待实现（本方案 C 路径的数据迁移前提）：在 `parseList` / `withNewDefaults` 内剔除「内置清单已不含、且非用户自定义」的记录，实现后同步该 KDoc；
  - 边界：清理**只作用于内置清单派生记录**，用户自行导入的自定义源不在清除范围，由用户自行管理；「新增用户可见的手动删除入口」仍不做（产品决策，见 §5）；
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
| GD Music API `music-api.gdstudio.xyz/api.php` | ⚠️ **订正：2026-12-08 复验 `types=url` 200 返回直链，`types=search` 两次不同参数均 503**（起草时记为「验证存活」）；⚠️ 二轮订正：**503 是外部服务的瞬时状态，不作为开工门禁**——接口存活由运行期健康统计与失败降级处理（§4B 健康统计 / §4C 限流 429 熔断），不前置卡住开工；搜索 + 取链 + 封面 + 歌词；HTTPS；限流 50 次/5 分钟；**CC BY-NC 4.0（仅非商业）** |
| 聚合 API `api.music.lerd.dpdns.org/{source}` | POST `{musicInfo:{songmid}, type:quality}`；wy/tx/kw/kg/mg；被大量 lx 源内嵌为标准后端 |
| HYWmusic `103.79.184.97/api/music/url` | 公益、活跃维护；**卡密嵌在脚本里**——⛔ **新接入该 HTTP API** 不接入（他人凭据）。与出厂内置的 HYW LX 脚本（§2）关系：禁令针对的是**新接入 API**，内置脚本属既有社区脚本分发形态（§5 已裁定不改脚本分发），两者不构成同一合规判断 |
| 念心 / 长青 SVIP 类 | 灰产资源站——⛔ 不接入 |
| TuneFree `api.tunefree.fun` | 统一解析器、自动源切换（netease→kuwo→qq）；⚠️ 调研时发现**证书过期**，状态衰减中——暂列候选，不优先 |

### 3.3 社区共识

单点必死，存活模式 = **多后端聚合 + 自动回退**（星澜 100+ 后端、lx 源每平台 15~20 后端）。社区状态板：`pdone/lx-music-source`（每日探测，`health-status` 分支 `health-state.json`，2026-12-05 仍更新）。⚠️ `blog.2t5.me` 实例清单**已无法解析（ENOTFOUND，2026-12-08 实测）**，不再作为复核来源。

### 3.4 musicdl 音乐源盘点：可接入接口候选（2026-12-09 调研）

**项目背景**：`github.com/CharlesPikachu/musicdl` —— 纯 Python 音乐搜索/下载器（PolyForm-Noncommercial 许可，作者声明仅供教育研究、禁止商用与绕过付费墙）。对每个音乐源仅暴露 `search(keyword) -> list[SongInfo]` 与 `download(song_info)` 两个核心方法；`SongInfo` 携带 `download_url` / `protocol`（HTTP/HLS）/ `default_download_headers/cookies` / `cover_url` / `lyric` / `bitrate` / `duration_s` 等字段。其 `search()` 结果的 `download_url` **可直接映射为 App 的 `streamUrl`**（对齐 `NetworkMusicService` 的 `search → resolvePlayUrl` 模型），无需改动现有播放链路即可作为新源接入。

按「技术可行性 + 合规/稳定性」双重维度对全部约 60 个音乐源盘点，**仅两类满足接入条件**，其余排除（排除项见本节末）：

**✅ 第一类：聚合器 / 网关（推荐优先评估）**

统一搜索接口、返回多平台结果 + 可播放 `download_url`，与现有 `NetworkMusicService` 模式最贴合、改造成本最低。

| 源 | 聚合内容 | 接口形态 | 评估 |
|---|---|---|---|
| GD音乐台 `music-api.gdstudio.xyz` | Spotify/Qobuz 等 10 源 | `types=search` / `types=url` HTTP JSON | ✅ **已接入**（`GdMusicApiService`，路径 C 首个后端），直接复用 |
| 煎饼搜 `jbsou.cn` | QQ/网易云/酷狗/酷我 | 统一搜索 + 直链 HTTP JSON | ✅ 可作补充源，接口形态一致 |
| 小白音乐 `music.90svip.cn` | QQ/网易云/酷狗/酷我 | 统一搜索 + 直链 HTTP JSON | ✅ 可作补充源 |
| TuneHub `tunehub.sayqz.com` | QQ/网易云/酷我 | 统一搜索 + 直链 HTTP JSON | ✅ 可作补充源 |
| MyFreeMP3 `myfreemp3.com.cn` | 网易云+夸克 | 统一搜索 + 直链 | ⚠️ 可用，夸克链时效短、稳定性一般，候选靠后 |
| MP3Juice `mp3juice.co` | SoundCloud+YouTube | 统一搜索 + 直链 | ❌ 聚合境外源，直链国内不可用，排除 |

**✅ 第二类：公有领域音频（维基共享资源）**

`WikimediaCommonsMusicClient`（`commons.wikimedia.org`）：音频为**公有领域 / 自由许可**，合规性最好，是唯一可放心作为免版权音频补充的源，适合作为有声/背景类内容补充，不涉及版权风险。

**❌ 排除项（不纳入开发）**

- **国内主流平台**（网易云/QQ/酷狗/酷我/咪咕/千千/波点/5SING/B站/汽水/街声/摩音符）：均为逆向未授权接口，音频加密（酷我 qmc、QQ vkey）、直链时效短、接口随时失效；且已由 Meting 网关 + 网易云开放 API 覆盖，无增量价值，不重复接入。
- **境外平台**（Apple Music/Spotify/Deezer/TIDAL/Qobuz/YouTube Music/SoundCloud/JOOX/Suno/Audius/ccMixter/FMA/JioSaavn/MOOV/OpenGameArt）：国内无授权服务、接口逆向、直链受地域限制基本不可用，向境内传播境外版权内容叠加版权与合规风险，稳定性差，排除。
- **第三方下载站点**（布谷/放屁/5song/歌曲宝/歌曲海等 17 个）：纯盗链侵权站点，安全性差（恶意广告、钓鱼、植入风险），随时失效，不接入。

**接入建议**：第一类聚合器作为路径 C【HTTP API】开关下 GD API 之后的**后续后端候选**（与 §4C「聚合 API 等其余候选本轮排除、后续版本另行评估」的口径衔接）；维基共享资源可作为独立的合规音频补充源单独评估。两类均沿用现有 `NetworkMusicService` 实现模式，不改变取链回退层与来源身份改造的既定方案（§4C 三轮订正）。

> ⚠️ 合规边界：musicdl 的音乐源本质多为未经授权的逆向接口或盗链，绕过平台授权与付费机制。第一类聚合器作为补充源时，App 保持个人非商业使用（§7 已有约束），并须由运行期健康统计与失败降级处理其不稳定性（§4B/§4C）；第二类维基共享资源为公有领域，无此约束。

## 4. 方案设计

三条路径，按改动量与收益递增：

### 路径 A：诊断并修好 LX 通道（零/极小改动，优先做）

**先量化，再定投入**：

- **第一项（最高优先）**：验证 `searchNativeFirst` 网易原生路径的实际命中率与是否开启（`MetingApiService.kt:238`、`SearchAggregator.kt:275`）——它直接作用于**搜索层**，是最贴近用户反馈症状的既有防线；若已生效且有效，问题规模可能被高估——⚠️ 三轮订正：诊断结果**仅用于评估修复效果与验证验收基线，不改变 B/C 的既定排期**（A/B/C 均已定稿开工，诊断不再是投入开关）；
- 统计一轮真实使用的**试听版率**（按搜索层 / 取链层分层，复用 `isStillTrial` 的判定能力加会话内统计或既有埋点），作为 B/C 投入的量化基线；⚠️ 订正：**必须再按平台分层（netease / kg / tx / kw / mg）**——`searchNativeFirst` 只在 `netease != null && serverProvider() == DEFAULT_SERVER` 时生效（`MetingApiService.kt:248`），其他平台完全不走这条防线，不分平台会把两群用户的缺口混成一个数；
- 确认 `lxEnabled` 开关状态与设置页入口是否可达；
- 确认出厂 5 源脚本正文是否已下载、验证状态（设置页「验证」按钮，`LxProbeRunner`）；
- 抓一轮真实试听版案例：logcat 过滤 `MetingDiag` / `LxEnhance`，确认试听版是在哪一层漏掉的（LX 未命中 → Meting 匿名 token → 试听）；⚠️ 二轮订正：**须用 Debug 构建**——`AppLog.kt:30-51` 的 `d`/`i` 仅 Debug 产生、`w` 仅落盘不刷 logcat（release），只有 `e`（`ShortTrackReload`）始终输出；「命中率 / 试听版率」按「平台 × 每 100 次统一搜索请求中 native-first 命中占比」「平台 × 每 100 首播放解析结果中实际时长 ≤60s 占比」统计，否则无法得到可比较基线；
- 结论用于对照验收：搜索层与取链层**分别量化**后，作为 B/C 上线后效果对比的基线；⚠️ 三轮订正：**B/C 排期已定稿，诊断结论不再用于「可缓 / 不启动」判断**。

### 路径 B：Meting 端点轮换（小改动）

- `buildEndpointFallbackOrder` 的预设清单**从现有 3 个扩至 5 个**（现有：mikus、redcha、qijieya，`MetingApiService.kt:184-188`），优先 cookie 注入型，匿名型作备份。mikus 探测时 522 属**瞬时状态**——cookie 注入型对 VIP 完整版的价值高于瞬时可用性，由本路径的健康统计机制处理其不稳定；⚠️ 三轮订正（清单定稿，5 个）：① qijieya 的 URL 由 `api.qijieya.cn/meting` 更新为迁移后的 `musicapi.qijieya.cn/meting`（同一服务换域名，不算新增）；② 新增 2 个独立端点：`met.api.xiaoguan.fit/api`、`meting-api.9887665.xyz/api`；③ 其余候选（`music.3e0.cn/`、`meting-api.saop.cc/api`、`api.injahow.cn/meting/`）本轮不纳入。新增项须有 `type=search` 协议支持与平台支持记录，纳入后同步 `NETEASE_ONLY_ENDPOINTS`；
  - ⚠️ 订正：「cookie 注入型」指**端点自身是否内置鉴权**，App 侧不注入任何 cookie（`backend/network` 全目录无 cookie 处理）——实现时不要为此加 cookie / header 参数；
  - ⚠️ 三轮订正（设置页形态定稿）：预设清单扩到 5 个会拉长端点单选行（`NetworkMusicSection.kt:114` 遍历 `PRESET_ENDPOINTS` 渲染）——采用**折叠区 + 健康状态徽标**：默认只显示当前选中端点与「展开」按钮，展开后逐行显示预设端点 + 健康徽标（正常 / 降级 / 失败冷却）；⛔ 不用纵向滚动（遥控器交互不友好）；
  - ⚠️ 二轮订正：**拟新增的 2~3 个端点必须先列实再选**——目前 §3.1 明确标注自带鉴权（cookie 注入）的只有 qijieya / mikus，二者已在现有 3 个预设里；其余候选（`music.3e0.cn/`、`met.api.xiaoguan.fit/api`、`meting-api.saop.cc/api`、`api.injahow.cn/meting/`、`meting-api.9887665.xyz/api`）**未核实鉴权与平台支持**。候选按**服务固有属性**筛选（`type=search` 协议可用 + 支持平台 + 是否自带鉴权），据此决定纳入预设与 `NETEASE_ONLY_ENDPOINTS`（`MetingApiService.kt:197-200`，当前仅 mikus / redcha，且只在设置页灰字使用，见 `SettingsBranch.kt:188`），否则下方 kg/tx 平台过滤无法验收；⚠️ 二轮订正：**「HTTP 200 存活」是外部网络状态，不作为开工核验项**——端点当前是否可达由运行期健康统计处理（下方第 1 条），不前置卡住开工；
- 加**每端点失败计数 / 健康统计**（失败 N 次的端点临时降序），实现对齐 `LxSourceRegistry` 的健康注册表模式，两通道健康语义统一；
  - ⚠️ 订正：「对齐」需明确映射——`LxSourceRegistry` 是**两级**（脚本级 `Broken` 停整份脚本 / 平台级 `Degraded` 连败 3 次停 5 分钟、只停该平台），Meting 端点是**单级**：端点级对应其「平台级」（同阈值 3 次 / 冷却 5 分钟），脚本级无对应物——不要为了「语义统一」给端点凭空加一层；
- ⚠️ 端点清单是用户可配置的（`getMetingApiBaseUrlSync`）——**用户自定义基址时也参与健康统计**，但不强制降级：用户显式选择的端点始终排第一，健康降序作用于其余候选（自定义端点不因健康降序被移出链，避免「用户选的端点被系统悄悄替换」的越权感）；
- ⚠️ `NETEASE_ONLY_ENDPOINTS`（mikus / redcha 只支持 netease，`:197-200`）在轮换链中需按平台过滤——当前平台为 kg/tx 时跳过这些端点，避免无效请求拖慢取链；
- 验收：任一端点死亡时搜索/取链自动落到下一个，日志可见端点切换；kg/tx 平台下不出现 netease-only 端点的无效尝试。

### 路径 C：接入 LX 生态 HTTP API 作并行源（中改动，收益最高）

- 新增一个 `NetworkMusicService` 实现（继 `MetingApiService` / `BaiduNetdiskService` / `JamendoService` 之后的第 4 个，也是 **Meting 取链通道的第二个并行源实现**）；**【HTTP API】是本路径的功能 / 开关名，GD API 是该开关下首个接入的后端实现**，后续可替换为聚合 API 等候选（§3.2）；GD API 优先：文档最全、协议简单：搜索 + `type=url`；⚠️ 订正——其**搜索接口** 2026-12-08 复验 503（§3.2）；⚠️ 二轮订正：该 503 属外部服务瞬时状态，**不作为开工门禁**，由运行期健康统计与降级处理（§4C 限流条）；
- 接入范围：**只做搜索 + 取链**；⚠️ 三轮订正（范围定稿）：**封面 / 歌词本轮不纳入**——沿用现有链路（`resolveLyrics` / `resolveCoverUrl` 的 `NetworkMusicService` 默认实现返回 null，由 `LyricsNetworkProvider` / `song.coverUrl` 兜底），不评估 Coil / LyricsManager 兼容；
- ⚠️ **接口义务（订正补充）**：`NetworkMusicService.getPlaylist` **没有默认实现**（`NetworkMusicService.kt:164`；对比 `getArtistSongs(...): ArtistSongsPage? = null` 是有默认的），新实现必须至少显式返回空（`JamendoService.kt:123` 的写法）；`resolveLyrics` 同样无默认。而 `getPlaylist` / `findArtist` / `getArtistSongs` 当前**只有 Meting 覆盖**（`SourcesSettingsSection.kt:50` 注释）。⚠️ 二轮订正（更正上一轮判断）：**语义已由现有配置定义，不需要重新定义**——设置页【歌单与艺人数据源】（`settings_group_default_source`，`strings.xml:477-478`）以 `defaultNetworkSource` 精确路由这三个接口（`NetworkMusicManager.kt:491/511/524` 走 `services[defaultSource]`，不 fallback），候选只列 `providesCatalog=true` 的源（`SourcesSettingsSection.kt:472-478`），Meting 关闭时 UI 已有「歌单页与艺人页将没有数据」提示（`settings_catalog_source_disabled`）。新源不覆盖目录接口 ⇒ `providesCatalog=false` ⇒ 不进候选，歌单 / 艺人页继续走 Meting。实现侧只需守住一条：⛔ 别让 `defaultSource` 的自愈（`NetworkMusicManager.kt:205-210`，raw 不在注册表时取 `services.keys.firstOrNull()`）选到不提供目录的新源，否则页面空白；
- **设置开关**：设置页【网络音乐源】区块内、【Meting】开关**上方**新增【HTTP API】开关；与【Meting】开关**互相独立**——两个开关各自可独立取链、独立支撑网络音乐源的数据播放：仅开 Meting 时播放完全走 Meting 链路；仅开 HTTP API 时由所选端点独立取链；两者同时开启时 HTTP API 在前试、未命中回退 Meting；开关状态驱动 `NetworkMusicManager` 的注册 / 注销时机（对齐 `BaiduNetdiskService` 的现有模式）；⚠️ 三轮订正（「独立」的准确边界）：「独立」指**两个源级开关各自控制自己的服务注册与搜索可见性**，不是「两条取链链完全隔离」——双开时共享 §4C 定义的跨源 fallback（GD →LX 脚本 →Meting）与同一 `ReplacementBudget` 配额；⛔ 洛雪**脚本**子块仍依附 Meting 开关（`LxScriptsSubBlock.kt:137` 的 `enabled = engineOk && metingEnabled`），不因本开关独立而改变；⚠️ 二轮订正：**「独立」在当前代码里不成立，必须与开关同批实现下列身份改造**——① `SourceVisibility.kt:70` 把 `NETWORK_MUSIC` 可见性绑在 `metingEnabled()`，Meting 关 ⇒ `SearchAggregator.kt:269-271` 整支跳过；② `SourceIdentifier.kt:65-67` 把未知 `networkSource` 归入 `NETWORK_MUSIC`，新源同样受 Meting 开关门控（两份源码注释 `SourceVisibility.kt:28-33` 已明确警告）；③ `SearchAggregator.kt:280` 再按 `networkSource == NetworkSongId.METING_SOURCE` 过滤，新源结果即使返回也被丢弃。⇒ ⚠️ 三轮订正（身份方案定稿）：**复用 `NETWORK_MUSIC`，不新增 `MusicSourceType` 枚举、不新增 UI 标签资源**——① 新增 `networkSource` 常量 `LX_HTTP_SOURCE`（值 `"lx_http"`，放 `NetworkSongId`，与 `METING_SOURCE` 并列，`NetworkSongId.kt:20-23`）；② `Song.sourceType`（`SourceIdentifier.kt:65-67`）保持未知网络源归入 `NETWORK_MUSIC` 的兜底，不新增分支；③ `SourceVisibility.kt:70` 把 `NETWORK_MUSIC -> metingEnabled()` 改为 `metingEnabled() || lxHttpEnabled()`，并在 `NasMusicApp.kt:239` 构造处注入 `lxHttpEnabled` lambda（`appPreferences.isSourceEnabledSync(LX_HTTP_SOURCE)`）；④ `SearchAggregator.kt:280` 的过滤由 `networkSource == METING_SOURCE` 改为 `networkSource in setOf(METING_SOURCE, LX_HTTP_SOURCE) && 对应开关已启用`。⛔ 不能让新服务沿用 `sourceId=meting` 绕过——`services` 是 `ConcurrentHashMap`（`NetworkMusicManager.kt:85-86`），同 key 会互相覆盖；
- **端点列表**：通道内不设多开关，采用「**列表选默认端点 + 顺序回退**」（与 Meting 端点管理方式对称，避免用户误以为可并行启用）：内置候选端点（GD API 为默认）+ 用户可添加自定义端点 URL；用户**选择默认端点**，其余按健康统计排 fallback 顺序——用户选的始终排第一，健康降序作用于其余候选（对齐 §4 路径 B 的健康统计规则），端点列表显示验证 / 健康状态；
- **链路交互**：多源取链的串行 / 并行策略与超时预算——三开关全开时的取链优先级为 **① HTTP API → ② LX 脚本 → ③ Meting**：HTTP API 最轻量（纯 HTTP、无 QuickJS runtime、协议简单），先试、命中即返回；LX 脚本为主力聚合层（内嵌 100+ 后端、覆盖面广），次之；Meting 为兜底（匿名 token 可能只给试听），最后走；各层命中即返回、不并行以避免时延叠加。现有 `RESOLVE_BUDGET_MS`（12s，`MetingApiService.kt:158`）为单曲总预算。⚠️ 二轮订正（层界）：**②不是独立服务，而是③内部的取链增强层**（`LxPlayUrlEnhancer.kt:104`）；①与③才是两个 `NetworkMusicService`。⚠️ 二轮订正（回退层必须先定义）：`orderedServices()` 只影响 `search` / `searchCoverUrl` / 跨源替换，**不改变 `resolvePlayUrl` 的精确路由**（`NetworkMusicManager.kt:68-71`；`:301-311` 按 `song.networkSource` 找服务、未注册即失败、无源间 fallback）；新源未列入 `FALLBACK_SOURCE_ORDER`（`:76`）还会被字典序排到最后（`:598-601`）。⇒ ⚠️ 三轮订正（回退层与排序定稿）：**回退落在 manager 的 resolve 链显式跨源 fallback，不做新服务内部串联**——给 `NetworkMusicManager` 构造增加 `enhancer: PlayUrlEnhancer?`（默认 null，既有单测零改动），`NasMusicApp.kt` 把已构造的 `lxPlayUrlEnhancer`（`:634`）**同时注入 manager**（现在只注入 `MetingApiService`，`:663`）；`resolvePlayUrlInternal`（`:364-427`）在 `svc.resolvePlayUrlDetailed*` 失败后依次试 `enhancer.tryResolve(song, quality)` → `services[METING_SOURCE].resolvePlayUrlDetailed*`，指纹过 `RejectedPlayUrlStore`、配额走 `ReplacementBudget`。新服务的 `resolvePlayUrl` **只做 GD 取链**，不耦合 LX 脚本 / Meting。排序：`FALLBACK_SOURCE_ORDER`（`:76`）改为 `listOf(LX_HTTP_SOURCE, METING_SOURCE, "baidu", "jamendo")`；**用户显式 `defaultSource` 仍排第一不动**（`orderedServices()` `:592-601` 恒先放 def），所以「LX HTTP API 在前试」的准确含义是**默认源之后的第一候选**。⚠️ 新源搜索结果必须写 `Song.networkPlatform`（当前平台 apiKey），否则 enhancer 只能走 `fallbackPlatform()`（`LxPlayUrlEnhancer.kt:46`）按全局平台取链，收藏回放会串台；⚠️ 二轮订正（数值定稿，§6 步骤 5 按此验收）：新层独立超时 **2s**，在 `RESOLVE_BUDGET_MS=12s` 总预算内前置扣减、不与端点链叠加；单曲最多 **1 次** GD 取链尝试；`ReplacementBudget` 的探测配额 **全局共享**（跨源复用，避免多源重复探测放大）；`searchNativeFirst` 仍只对 Meting 服务生效（`NetworkMusicService.kt:36` 默认回退 `search`），新源先命中时不产生原生调用，§4A 命中率须按 source 标注；
- **限流**：GD API 限流 50 次/5 分钟——一次搜索可能触发多次取链，需做本地节流 + 命中限流（429）时降级回 Meting 链路，评估搜索频次与取链并发的影响；⚠️ 二轮订正（数值定稿，§6 步骤 5 按此验收）：5 分钟滚动窗口内对 GD 的搜索 + 取链合计 **≤45 次**（留 5 次余量）；同一「曲名+歌手」搜索命中后 **30s 内不重复取链**（用户手动重解析 / 短曲自动重解析会话除外，走 `ReloadSession` 独立配额）；命中 429 立即熔断该端点 **5 分钟**并回退 Meting，冷却期内不再试 GD；
- 跨平台分发的意义：kw/kg/mg 平台免费完整版可能远比网易匿名访问多——**这是核心收益假设**；⚠️ 订正：**不能用路径 A 的结论验证它**——§4A 的五项诊断只覆盖现有链路（netease 原生 + LX 脚本 + 试听率分层），给不出 kw/kg/mg 的可得率。⚠️ 二轮订正：**跨平台可得率是收益假设，属外部环境的验证，不作为开工门禁**——保留为上线后的效果观察指标（按真实使用数据看 kw/kg/mg 的命中与时长），不前置卡住开工；⛔ 也无法用路径 A 的现有链路指标代替它；
- 聚合 API 等其余候选（§3.2）：⚠️ 三轮订正（定稿）：**本轮明确排除，不排期**——GD API 为【HTTP API】开关下唯一后端实现；聚合 API / TuneFree 等到后续版本另行评估，不写进本方案的验收；
- ⚠️ GD API 为 CC BY-NC 4.0：App 保持个人非商业使用即可，README/文档注明来源；
- ⛔ 不接入任何需要第三方卡密 / apikey 的端点（HYWmusic、chksz、念心、长青）——公开仓库掺入他人凭据有合规风险；
- 数据迁移：新增源对老用户设置的兼容——沿用 `LxSourceEntry.parseList` 的迁移模式；⚠️ 订正：**「清死换活」尚未实现**（见 §2 替换边界——当前 `withNewDefaults` 只增不删），故迁移效果不得预先写成「直接移除」。顺序必须是**先补实现、再验收**（设置页可见新源、无失效条目、启停与验证状态正确）；补实现前，老用户可见的现状是旧记录与新记录并存、旧条目永远验证失败；

### 推荐组合

**A → B → C 分阶段**，A 的诊断结果（搜索层 / 取链层分别量化）决定 B/C 的优先级与投入规模。A 可能是「开关没开 / nativeFirst 未生效」级别的零成本修复。

## 5. 不做清单

- ⛔ 不自建任何 API 服务（所有者明示）；
- ⛔ 不接入灰产端点（卡密 / SVIP 灰链）；
- ⛔ 不做单点依赖——任何单一端点（含新接入的）都只作候选之一；
- ⛔ 不改 LX 脚本分发形态（脚本不随 APK 分发，出厂只登记 URL——既有裁决）；
- ⛔ 不出用户可见的「删除脚本」手动入口（产品决策）——失效内置源由**迁移期自动清死换活**处理，不交给用户手动删（见 §2 替换边界）。

## 6. 实施步骤与验收口径

⚠️ 二轮订正（门禁口径）：**开工门禁只管可控项**——设计决策闭合（来源身份 / 取链回退层 / 排序位置，**均已在 §4C 三轮订正中定稿**）与代码侧前置实现完成（清死换活，步骤 4）。⛔ **外部网络环境的验证一律不进门禁**：端点可达性 / 接口存活 / 搜索接口瞬时 503 / 跨平台可得率，结果随时变化、瞬时失效，属于运行期健康统计与失败降级机制（§4B / §4C）的职责，或上线后的效果观察指标；

1. **A 诊断**（本轮即可做）：真机播放一首已知 VIP 试听案例 → logcat 过滤 `MetingDiag`、`LxEnhance`、`ShortTrackReload`（⚠️ 订正：实际 tag 是 `ShortTrackReload`，`FullSongResolver.kt:114` 起；用 `-s ShortTrack` 精确匹配会漏） → 定位漏层（搜索层 / 取链层）；同时确认 `searchNativeFirst` 命中率、统计试听版率基线（⚠️ 二轮订正：用 Debug 构建抓日志，统计口径见 §4A）；
2. **A 修复**：按诊断结果修（开关引导 / nativeFirst 引导 / 脚本刷新引导 / 源增换）；
3. **B 端点轮换**：扩充预设清单 + 健康统计（对齐 `LxSourceRegistry` 模式）+ 用户自定义基址的降级规则 + netease-only 平台过滤；验收 = 单端点死亡不影响搜索与取链，kg/tx 平台无无效尝试；
4. **D 数据迁移：清死换活（C 开工前置）**：在 `LxSourceEntry.parseList` / `withNewDefaults` 内剔除「内置清单已不含、且非用户自定义」的记录，并同步 `withNewDefaults` 的 KDoc；验收 = 老用户升级后设置页只有 5 条新源、无失效条目、启停与验证状态正确，用户自定义源保留；⛔ 不得新增用户可见的「删除脚本」入口（§5）；
5. **C 并行源**：GD API 第 4 个 `NetworkMusicService` 实现 + 多源路由 + 本地节流 + 设置页【网络音乐源】区块【Meting】开关上方的【HTTP API】独立开关（含端点列表选默认 + 顺序回退）；验收 = 两个开关各自独立取链、独立支撑播放（仅开 Meting 走 Meting 链、仅开 HTTP API 由所选端点独立取链、双开时 HTTP API 在前试未命中回退 Meting），端点切换默认项生效且健康统计按预期降序，同一首歌 Meting 试听时 GD 命中完整版，或跨源替换自动完成；⚠️ 订正补充两条验收：① **按 §4C 二轮订正的数值验收**：新层独立超时 ≤2s（计入 `RESOLVE_BUDGET_MS=12s`，不与端点链叠加）、5 分钟窗口对 GD 请求 ≤45 次、429 熔断 5 分钟，现状基线参考 `SearchAggregator.kt:102`「网易优先 2.5s 子闸门 + 端点链 p95 ≈4.85s」；② **歌单 / 艺人页不受新源注册扰动**：Meting 开时【歌单与艺人数据源】候选项仍只有 Meting、页面数据不变；Meting 关时候选为空并显示现有提示文案（`settings_catalog_source_disabled`），不作为新缺口处理；③ **仅开 HTTP API 时统一搜索可见且可播放**（§4C R1 三项身份改造已落地）；④ **回退层级已定义并实测**：标记新源的歌失败能落到 Meting、标记 Meting 的歌按 §4C 定义的层界先试 HTTP API（§4C R2）；API 22 设备验证（纯 HTTP JSON 客户端，无新增 API 级别依赖，随老设备基线验证）；
6. 每步实施完成后按仓库规范同步 `CHANGELOG.md` 与 `docs/technical-overview.md` §10（本方案已定稿，落地后才记变更史）。⚠️ 订正（所有者 2026-12-08 裁决）：**文档性 / 资料性工作不计变更史**——内置 LX 源清单替换属资料更新，不补记 `CHANGELOG.md` 与 §10；只有替换同时改变用户可见行为、并随版本发布时才按版本记录。本方案已定稿开工，按 §6 步骤 1–5 推进；完成后按文档归档规则处置。

## 7. 风险与合规

- 全部候选均为**逆向非官方接口**，违反平台 ToS；App 保持 GPL v3 / 个人非商业使用；
- **许可澄清**：GD API 的 CC BY-NC 4.0 约束作用于**服务与数据使用**——App 是调用方、不分发其代码，与 App 的 GPL v3 许可不构成冲突，README/文档署名即可；
- **资源成本**：LX 层每个启用脚本常驻一个 QuickJS runtime（单 runtime < 15 MB，`LxHostPool` 注释自述）+ 独占线程，启用源数上升直接推高常驻内存与线程数——路径 A 若诊断为「需更多 LX 源」，在 API 22 老电视（所有者兼容基线）上需设**启用源数上限或按设备内存分级**的策略；路径 C 为纯 HTTP JSON 客户端，**不增加 QuickJS runtime 内存占用**，其多源**串行**取链的内存 / 线程成本同样需评估；
- **用户配置扰动**：路径 B/C 均涉及老用户已写入 DataStore 的端点 / 源列表，需数据迁移与兼容（沿用 `LxSourceEntry.parseList` 迁移模式，目标仍是**清死换活**——但该行为**尚未实现**，见 §2 替换边界的订正），迁移结果纳入验收；
- **维护成本**：LX 脚本正文随上游变动、GD API 公益维护无 SLA——**每季度复核，两类来源分开**：LX 脚本清单用 `pdone/lx-music-source` 每日探测分支（`blog.2t5.me` 已失效不再使用）；⚠️ 二轮订正：Meting / HTTP API 的端点清单**不复用脚本状态板**，逐端点实测 `type=search` + 取链可用性后再同步到预设清单；
- **镜像与自建域名的寿命**：本次内置清单 4/5 走第三方镜像 ghproxy.net（可能失效 / 限流 / 政策变动）、1/5 走自建域名 `yy.kxwa.top`（星海旧域名 `yy.zddyr.top` 就是被注册局封禁的先例）。**两者都不构成长期稳定保障**——内置清单是「当前实测可用」的快照，失效即触发下次替换（按「清死换活」策略，老用户侧的旧失效源应在迁移时移除——该行为尚未实现，见 §2 替换边界）；
- 公共端点随时死亡——本方案的核心不是「找到稳定源」而是「让任何单点死亡都不致命」。

## 8. 开发进度与下一步计划（2026-12-09 同步）

### 8.1 已完成（代码落地 + 单测门禁）

| 步骤 | 落地证据 | 门禁测试 |
|---|---|---|
| §6-1 A 诊断 | `searchNativeFirst` 网易原生优先搜索（`MetingApiService.kt:238`）+ `SearchAggregator` nativeFirst 路由；试听版分层统计能力（`isStillTrial` / `ShortTrackPolicy`） | `NeteasePrioritySearchTest` |
| §6-3 B 端点轮换 | `PRESET_ENDPOINTS` 扩至 **5 个**（mikus / redcha / qijieya 新域名 / xiaoguan / 9887665，`MetingApiService.kt:184-191`）；`MetingEndpointHealth` 健康统计（连败 3 次冷却 5 分钟）；`NETEASE_ONLY_ENDPOINTS` 平台过滤；设置页折叠区 + 健康徽标（`NetworkMusicSection.kt:142-171`） | `MetingEndpointHealthTest` / `MetingResolveEndpointHealthTest` / `MetingProbeWiringTest` |
| §6-4 清死换活 | `LxSourceEntry.withNewDefaults` 剔除「内置清单已不含且非用户自定义」记录 + `RETIRED_URLS` 保护自定义源（`LxSourceEntry.kt:70-135`） | `LxSourceRetirementTest` |
| §6-5 C 并行源 | `GdMusicApiService` 第 4 个 `NetworkMusicService`（`sourceId = lx_http`，⚠️ 命名已裁决改【HTTP API】，见 §9.7）；来源身份改造三件套（`SourceVisibility` OR 判定 / `SearchAggregator` 过滤放宽 / `NetworkSongId.LX_HTTP_SOURCE`）；独立开关 `settings_lx_http_enabled`（⚠️ 随之改名，见 §9.7）+ 设置页开关与端点列表；跨源回退层注入 manager（`enhancer` + `FALLBACK_SOURCE_ORDER = [lx_http, meting, baidu, jamendo]`，`NetworkMusicManager.kt:82/409`）；新层独立超时 + 5 分钟窗口 ≤45 次节流 + 429 熔断 5 分钟（`GdMusicApiService.kt:101-122`）；`Song.networkPlatform` 写入 | `GdMusicApiServiceTest` / `ManagerCrossSourceFallbackTest` / `NetworkSourceSwitchGateTest` |

⚠️ 完成口径：**代码侧实现 + 单测门禁齐备**；外部网络验证（端点可达性、GD 搜索接口瞬时状态、跨平台可得率）按三轮订正口径**不属验收项**，由运行期健康统计与降级机制处理。

### 8.2 下一步计划

1. **接入 §3.4 第一类聚合器补充源（煎饼搜 / 小白音乐 / TuneHub）**：作为【HTTP API】开关下 GD API 之后的后续后端候选——**详细规划见 §9**（架构决策 / 四阶段任务分解 / 协议事实 / 踩坑预警）；接入前逐端点实测 `type=search` + 取链可用性（不复用脚本状态板）；⛔ MyFreeMP3 候选靠后（夸克链时效短）、MP3Juice 排除。
2. **维基共享资源公有领域音频源**：唯一合规无版权风险的补充方向，单独评估接入形态（内容类型与现有歌曲库的差异、有声/背景类内容的呈现方式）。
3. **效果观察指标落地**：按真实使用数据统计 kw/kg/mg 跨平台可得率、试听版率（按平台分层）对比 A 诊断基线——验证路径 C 核心收益假设。
4. **季度复核机制**：LX 脚本清单用 `pdone/lx-music-source` 每日探测分支；Meting / HTTP API 端点清单逐端点实测后同步预设——两类来源分开执行（§7 维护成本）。
5. **清死换活迁移效果持续观察**：老用户升级后设置页应只有 5 条新源、无失效条目；发现残留旧条目即触发下一轮替换。

## 9. 下一步开发详细规划：HTTP API 多后端扩展（2026-12-09）

### 9.1 架构决策：http_api 服务内多后端适配器（不新增 sourceId）

**约束起点**：§4C 三轮订正已落地的成果——来源身份三件套（`SourceVisibility` OR 判定 / `SearchAggregator` 过滤放宽 / `NetworkSongId.LX_HTTP_SOURCE`）、独立开关 `settings_lx_http_enabled`、跨源回退层（`FALLBACK_SOURCE_ORDER = [lx_http, meting, baidu, jamendo]`）、manager 注入——架构都不应再动。现状 `GdMusicApiService` 是**单端点、协议硬编码**实现（`GdMusicApiService.kt:33-186`：GD 风格 GET `types=search&source=X&name=Y`）。

**决策**：把 `lx_http` 这一个服务身份内部扩展为**多后端串行回退**，不采用「每个聚合器一个独立 `NetworkMusicService`」方案——后者要再改来源身份三件套（每个新 sourceId 都要动 `SearchAggregator.kt:288` 的过滤集合、`SourceVisibility`、`NetworkSongId`），开关语义也会混乱（用户面对 4 个开关还是 1 个开关？）。多后端适配器方案下，**设置页、manager、来源身份全部零改动**，只扩展服务内部。

```
HttpApiMusicService (sourceId = http_api，单一身份；原 lx_http 命名已裁决改名，见 §9.7)
  └── backends: List<HttpApiBackend>        ← 协议适配器，各自独立节流/熔断/健康
        ├── GdBackend        (GD，默认首位)
        ├── JbsouBackend     (煎饼搜，POST + mk_visit cookie)
        ├── XiaoBaiBackend   (小白音乐，POST，与 jbsou 同协议)
        └── TuneHubBackend    (kuwo/qq 分支 + parse 取链端点)
```

调度语义对齐 Meting 端点链（§4B 已验证的模式）：**用户选默认后端始终第一，其余按健康统计降序**；搜索与取链各自串行尝试，命中即返回。

### 9.2 协议事实（musicdl 源码逆向，2026-12-09）

| 后端 | 搜索协议 | 取链协议 | 平台 | 关键差异 |
|---|---|---|---|---|
| GD | GET `types=search&source=<平台>&name=<kw>` | GET `types=url&source=&id=&quality=320` | 10 平台 | 唯一 GET 风格；已有实现直接提取 |
| 煎饼搜 | POST 根路径，form `input/filter/type/page`；**先两次 GET 主页拿 `mk_visit` cookie** | 搜索响应 `url` 字段即直链（**相对路径**） | netease/qq/kugou/kuwo | cookie 预热是硬依赖 |
| 小白音乐 | POST 根路径，form 同上；header 带 `origin`/`x-requested-with` | 同煎饼搜（相对路径直链） | netease/qq/kugou/kuwo | **与煎饼搜同源克隆，协议一致**——一个适配器基类覆盖两者 |
| TuneHub | kuwo 走 GET `search.kuwo.cn/r.s`；qq 走 POST `u.y.qq.com/cgi-bin/musicu.fcg`；**netease 分支 = qijieya meting 套壳（已在 Meting 端点清单，零增量）** | POST `tunehub.sayqz.com/api/v1/parse?`，JSON `{quality,…}`，响应 `data.data[0].url` | netease/qq/kuwo/kugou | **只实现 kuwo/qq 分支**；netease 分支不实现（避免与 Meting 重复） |

**共性约束（三个新后端全部命中）**：

- **直链是相对路径**（`url` 字段相对根路径）——`resolvePlayUrl` 必须 `urljoin` 成绝对 URL 才能交给 ExoPlayer，⛔ 不能把相对路径直接当 streamUrl；
- **直链时效短**——搜索时拿到的链接播放时可能已失效，取链以播放时解析为准（沿用现有「网络歌曲 streamUrl 不持久化、每次播放实时解析」模式，`NetworkMusicManager.kt:260`）；
- **响应结构一致**（煎饼搜/小白）：`{songid, name, url, cover, lrc}`，`songid` 即**平台原生 ID**——天然满足 `networkId` 平台原生约束。

### 9.3 任务分解（四阶段）

**阶段一：协议适配层（纯新增 + GD 提取，零行为变化）**

1. 新建 `backend/network/lxhttp/` 包：`LxHttpBackend` 接口（`search(keyword, limit, platform)` / `resolvePlayUrl(song)` / `name` / 健康状态）+ `AggregatorFormBackend` 抽象基类（覆盖煎饼搜/小白共用的 POST form + 相对路径解析逻辑，子类只填 URL 与 header 差异）；
2. `GdBackend`：把 `GdMusicApiService` 现有解析逻辑（`parseSearch`/`parsePlayUrl`/`admitRequest`）原样迁入，**行为逐字符不变**；
3. `JbsouBackend` / `XiaoBaiBackend`：继承基类，实现 cookie 预热（煎饼搜独有）与 header 差异；
4. `TuneHubBackend`：kuwo GET + qq POST 搜索解析 + parse 端点取链（含 `MUSICRID` 去前缀、平台 mapper）。

**阶段二：服务多后端调度**

5. `LxHttpMusicService`（重构 `GdMusicApiService` 或同包新建后迁移 `NasMusicApp.kt:661` 构造点）：持 backend 列表 + 默认后端选择 + 健康排序回退（复用 `MetingEndpointHealth` 三级状态语义：连败 3 次 DEGRADED、冷却 5 分钟）；
6. **节流/熔断按 backend 独立**（GD 的 45 次/5 分钟是 GD 的限流；煎饼搜/小白/TuneHub 各自未知，先各留独立窗口，上线后按实测收紧）；
7. 搜索结果统一写 `networkPlatform`（平台快照，§4C 约束——enhancer 按平台取链，收藏回放不串台）。

**阶段三：设置页 + 数据迁移**

8. 【HTTP API】开关下的后端列表 UI：复用 Meting 端点折叠区 + 健康徽标模式（`NetworkMusicSection.kt:112-180` 的既有组件），行 = 后端名 + 健康徽标，点击选默认；
9. DataStore 迁移：老用户默认后端 = GD（现有 `settings_lx_http_*` 键不动，新增 `http_api_default_backend` 键，缺省 GD ⇒ 老用户零感知）；沿用 `LxSourceEntry.parseList` 迁移模式。

**阶段四：门禁单测**

10. 每个 backend 的解析单测（假 HTTP 响应 fixtures：煎饼搜/小白/TuneHub 各一组真实结构样例，**不打真实公网**——对齐 `MetingResolveTest` 的既有口径）；
11. 回退链单测（默认后端失败 → 次选命中；健康降序生效；429 熔断 5 分钟）；
12. `NetworkSourceSwitchGateTest` 同步（注册点 `NasMusicApp.kt:683` 断言不变——服务仍是单一身份一个；⚠️ 若 §9.7 改名落地，断言里的常量名同步更新）。

### 9.4 踩坑预警（实施前必读）

- ⛔ **不要把三个聚合器做成三个 sourceId**——来源身份三件套（§4C 三轮订正）就白做了；`SearchAggregator.kt:288` 的过滤集合、`SourceVisibility.kt:75` 的 OR 判定、`NetworkSongId` 常量**一行都不改**；
- ⛔ **networkId 必须平台原生 ID**——煎饼搜/小白的 `songid` 已是原生 ID，透传即可；TuneHub kuwo 的 `MUSICRID` 要剥 `MUSIC_` 前缀；⛔ 别用聚合器内部序号凑数（收藏回放会与 enhancer 的平台取链串台）；
- ⛔ **相对路径直链不能直接播**——`resolvePlayUrl` 里 `urljoin` + 跟随重定向（HEAD）拿绝对 URL；
- ⛔ 煎饼搜的 `mk_visit` cookie 预热失败（站点改版）要降级为「该后端不可用」而不是整体崩溃；
- ⚠️ TuneHub netease 分支**不实现**（qijieya 套壳，Meting 已有）——实现它等于把 Meting 端点清单复制进 http_api 通道；
- ⚠️ 三个新后端的外部可用性**不进门禁**（三轮口径）——由运行期健康统计与降级处理，实测只作「是否值得内置」的开工前参考。

### 9.5 验收口径

- 默认后端 GD 行为**逐字符不变**（阶段一提取后回归 `GdMusicApiServiceTest` 全绿）；
- 默认后端失败时自动落到健康次选，日志可见后端切换（对齐 §4B 端点轮换验收口径）；
- 任一后端 429/连败熔断后 5 分钟内不再试、不影响其他后端；
- 老用户升级：默认后端仍为 GD、设置页可见全部后端与健康状态、开关语义不变；
- API 22 设备验证（纯 HTTP JSON 客户端，无新增 API 级别依赖，随老设备基线）。

### 9.6 风险与决策点

- **协议漂移**：三个聚合器均为非官方站点，接口随时可能改版（musicdl 作者每月都在修 broken client）——缓解 = 健康统计 + 熔断 + 每季度复核（§7 维护成本口径）；
- **煎饼搜/小白的合规**：同为逆向接口，App 保持个人非商业使用（§7 约束），README/文档注明来源；
- **维基共享资源（§8.2 第 2 项）本轮不做**：公有领域音频与歌曲库形态差异大（有声/背景类内容、MediaWiki API、独立 sourceId + 呈现方式需单独设计）——作为**独立规划项**另行立项，不并入本阶段；
- **MyFreeMP3 / MP3Juice**：不排期（前者在 §3.4 标候选靠后者排除）。

### 9.7 命名决策：通道更名【HTTP API】，去掉 LX（所有者 2026-12-09 裁决）

**裁决动因**：本通道接入的煎饼搜 / 小白音乐 / TuneHub 均为**纯 HTTP JSON 聚合 API**，与洛雪（QuickJS 脚本）架构无关。「LX HTTP API」之名源自 §3.2 把 GD API 归在「LX 生态 HTTP API」章节的分类习惯（gd studio 是 lx 源内嵌的标准后端），对 App 的通道命名是误导——用户看到「LX」会以为与洛雪脚本分发相关，实际两者毫无关系。

**更名范围**：

- **用户可见命名**：设置页开关、端点列表、状态文案全部由【LX HTTP API】改为【HTTP API】（UI 字符串资源同步新增/改名）；
- **内部常量**：`NetworkSongId.LX_HTTP_SOURCE` → `HTTP_API_SOURCE`；
- **DataStore 键**：`settings_lx_http_enabled` → `settings_http_api_enabled`。

**迁移义务（实施定稿：零数据迁移）**：

1. **持久化值保留 `"lx_http"` 不改**——网络歌曲的收藏（`NetworkFavoriteItem` JSON）、播放历史、队列全部存 DataStore JSON，**没有 Room 表**（仓库仅 LocalMusicDatabase / DownloadDatabase / PhotoFaceDatabase / NasLibraryCacheDatabase 四个 Room 库，均无 `networkSource` 列）。改持久化值就要在收藏/历史/队列多处做读取归一化，风险高收益低 ⇒ 常量更名只改符号名，字符串值不动，**零数据迁移**；
2. DataStore 键迁移：新键 `settings_http_api_enabled` 缺省时读旧键 `settings_lx_http_enabled` 的值（沿用仓库既有迁移模式），老用户开关状态不丢；
3. `NetworkSourceSwitchGateTest` 等门禁断言里的常量名同步更新（行为不变）。

⚠️ 更名与 §9.3 阶段一~四**同批落地**，不单独先发一次更名提交（避免两次数据迁移叠加）。更名属于代码改动，落地后按仓库规范记 `CHANGELOG.md` 与 `docs/technical-overview.md` §10。

---

*调研证据来源：github.com/xizeyoupan/Meting-API（归档通告）、github.com/metowolf/MetingJS/issues/106、music-api.gdstudio.xyz 官方文档、api.tunefree.fun 文档、github.com/pdone/lx-music-source（每日探测）、内置源清单替换 URL 于 2026-12-08 由 @librarian 实测 + 本机大陆网络复验（2026-12-08 订正复验：5 条 URL 均 200；GD API `types=search` 503 / `types=url` 200）；musicdl 音乐源接口盘点（github.com/CharlesPikachu/musicdl，2026-12-09，见 §3.4；其 `jbsou.py` / `xiaobai.py` / `tunehub.py` 源码用于 §9.2 协议事实）。*
