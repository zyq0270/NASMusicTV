# 网络音乐源稳定性改进方案

> 状态：方案待评审（2026-12-08 起草）
> 需求来源：所有者反馈「现在的 Meting 音乐源，搜索到很多都是试听版，需要增加更加稳定的音乐源，但不自建」

## 1. 问题定义

两层问题叠加：

1. **试听版**：公共 Meting 实例以**匿名 token** 访问网易等平台，VIP 歌曲只返回 ~30 秒试听片段（2026 年多个独立来源交叉证实）；免费歌曲（`fee==0`）匿名访问可拿完整版。**只有带 cookie 注入的实例才稳定给 VIP 完整版**，而这类实例是个人服务、无 SLA。
2. **不稳定**：公共端点生态 2026 年明显衰退——旗舰 Meting-API 仓库 2026-03 归档、默认实例 `api.i-meto.com` 2026-04 起 NXDOMAIN；2026-12-08 实测一半候选端点探测失败（域名迁移 / 证书过期 / 5xx）。**单点依赖任何公共端点都不可靠。**

## 2. 现状盘点（App 既有防线）

改动前必须先知道 App 已经有什么——三层防线均已落地：

| 层 | 位置 | 作用 |
|---|---|---|
| Meting 端点链 | `backend/network/MetingApiService.kt`（`searchViaEndpoints` / `buildEndpointFallbackOrder`） | 当前选中端点优先 + 预设端点 fallback 串行链 |
| 洛雪（LX）取链增强层 | `backend/network/lx/`（18 文件：QuickJS 脚本宿主 + L1/L2/L3 验证 + 健康注册表） | Meting 解析**之前**先问脚本拿完整版直链，命中即返回；全档失败逐字符退回原 302 链路 |
| 短曲重解析 + 跨源替换 | `backend/network/FullSongResolver.kt`、`NetworkMusicManager.isStillTrial`、`RejectedPlayUrlStore`、`ShortTrackPolicy` | 播放中实测时长 ≤60s 判试听版 → 丢弃该链接指纹 → 换候选 / 跨源重解 |

**关键事实：出厂默认已内置 5 个实测能播的 LX 源**（`LxSourceEntry.DEFAULT`）：墨澜、**星海**、1010、星澜、HYW。星海正是所有者上一轮问的那个源——它已经在 App 里，角色是「取链增强」而非搜索源。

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
| `met.liiiu.cn/api`（清羽） | 明示「暂时仅供个人使用」 |
| `music.3e0.cn/`、`met.api.xiaoguan.fit/api`、`meting-api.saop.cc/api`、`api.injahow.cn/meting/` | 博客插件生产在用 |
| `meting-api.9887665.xyz/api` | 社区对默认实例死掉后的临时替代 |

### 3.2 LX 生态 HTTP API（plain HTTP JSON，最有价值的并行源方向）

| 端点 | 说明 |
|---|---|
| GD Music API `music-api.gdstudio.xyz/api.php` | **调研当天验证存活**；搜索 + 取链 + 封面 + 歌词；HTTPS；限流 50 次/5 分钟；**CC BY-NC 4.0（仅非商业）** |
| 聚合 API `api.music.lerd.dpdns.org/{source}` | POST `{musicInfo:{songmid}, type:quality}`；wy/tx/kw/kg/mg；被大量 lx 源内嵌为标准后端 |
| HYWmusic `103.79.184.97/api/music/url` | 公益、活跃维护；**卡密嵌在脚本里**——⛔ 不接入（他人凭据） |
| 念心 / 长青 SVIP 类 | 灰产资源站——⛔ 不接入 |

### 3.3 社区共识

单点必死，存活模式 = **多后端聚合 + 自动回退**（星澜 100+ 后端、lx 源每平台 15~20 后端）。社区状态板：`pdone/lx-music-source`（每日探测）、`blog.2t5.me` 实例清单。

## 4. 方案设计

三条路径，按改动量与收益递增：

### 路径 A：诊断并修好 LX 通道（零/极小改动，优先做）

- 确认 `lxEnabled` 开关状态与设置页入口是否可达；
- 确认出厂 5 源脚本正文是否已下载、验证状态（设置页「验证」按钮，`LxProbeRunner`）；
- 抓一轮真实试听版案例：logcat 过滤 `MetingDiag` / `LxEnhance`，确认试听版是在哪一层漏掉的（LX 未命中 → Meting 匿名 token → 试听）；
- 结论决定后续投入：若 LX 通道修好后试听版已大幅减少，B/C 可缓。

### 路径 B：Meting 端点轮换（小改动）

- `buildEndpointFallbackOrder` 的预设清单扩为 3~5 个公共实例，优先 cookie 注入型（mikus、qijieya），匿名型作备份；
- 加**每端点失败计数 / 健康统计**（失败 N 次的端点临时降序），让轮换动态化；
- ⚠️ 端点清单是用户可配置的（`getMetingApiBaseUrlSync`）——轮换只作用于「用户未自定义基址」时；
- 验收：任一端点死亡时搜索/取链自动落到下一个，日志可见端点切换。

### 路径 C：接入 LX 生态 HTTP API 作并行源（中改动，收益最高）

- 新增 `NetworkMusicService` 实现（GD API 优先：文档最全、当日验证存活、协议简单：搜索 + `type=url`）；
- 跨平台分发的意义：kw/kg/mg 平台免费完整版远比网易匿名访问多——**这是实质提升完整版命中率的一层**；
- 接入 `NetworkMusicManager` 多源路由与跨源替换既有链路（`FullSongResolver` 已支持多候选）；
- ⚠️ GD API 为 CC BY-NC 4.0：App 保持个人非商业使用即可，README/文档注明来源；
- ⛔ 不接入任何需要第三方卡密 / apikey 的端点（HYWmusic、chksz、念心、长青）——公开仓库掺入他人凭据有合规风险。

### 推荐组合

**A → B → C 分阶段**，A 的诊断结果决定 B/C 的优先级。A 可能是「开关没开」级别的零成本修复。

## 5. 不做清单

- ⛔ 不自建任何 API 服务（所有者明示）；
- ⛔ 不接入灰产端点（卡密 / SVIP 灰链）；
- ⛔ 不做单点依赖——任何单一端点（含新接入的）都只作候选之一；
- ⛔ 不改 LX 脚本分发形态（脚本不随 APK 分发，出厂只登记 URL——既有裁决）。

## 6. 实施步骤与验收口径

1. **A 诊断**（本轮即可做）：真机播放一首已知 VIP 试听案例 → logcat 过滤 `MetingDiag`、`LxEnhance`、`ShortTrack` → 定位漏层；
2. **A 修复**：按诊断结果修（开关引导 / 脚本刷新引导 / 源增换）；
3. **B 端点轮换**：扩充预设清单 + 健康统计；验收 = 单端点死亡不影响搜索与取链；
4. **C 并行源**：GD API 接入 + 多源路由；验收 = 同一首歌 Meting 试听时 GD 命中完整版，或跨源替换自动完成；
5. 每步实施完成后按仓库规范同步 `CHANGELOG.md` 与 `docs/technical-overview.md` §10（本方案为待评审计划，落地后才记变更史）。

## 7. 风险与合规

- 全部候选均为**逆向非官方接口**，违反平台 ToS；App 保持 GPL v3 / 个人非商业使用；
- 公共端点随时死亡——本方案的核心不是「找到稳定源」而是「让任何单点死亡都不致命」；
- 端点清单需每季度复核（社区清单：`blog.2t5.me`、`pdone/lx-music-source` 每日探测分支）。

---

*调研证据来源：github.com/xizeyoupan/Meting-API（归档通告）、github.com/metowolf/MetingJS/issues/106、blog.2t5.me 实例清单、music-api.gdstudio.xyz 官方文档、api.tunefree.fun 文档、github.com/pdone/lx-music-source。2026-12-08 由 @librarian 实测调研。*
