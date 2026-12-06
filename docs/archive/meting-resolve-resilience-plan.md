# Meting 解析韧性方案：端点级死链钉死 + Hedged 对冲解析

> **版本**：v1.0 ｜ **最后更新**：2026-12-05 ｜ **状态**：方案定稿（经 oracle 架构评审），未动代码
>
> **来源**：2026-12-05 会话分析（用户实测痛点：「某首歌播放失败，手动切换 Meting 端点后同一首歌就能播」）
> + oracle 架构评审报告（文中全部事实经代码逐行核实；行号以 2026-12-05 的 `main` 工作树为准）。

---

## 一、背景与痛点

网络音乐（Meting 源）播放时，某些歌在当前端点下解析失败；用户手动把设置页「音乐搜索端点」换一个预设，
同一首歌立刻能播。这说明**能用的端点存在，但自动解析链没来得及试到它**。

根因不是「没有兜底」，而是三个叠加的结构性问题（详见 §三）：
端点尝试顺序固定、时间预算与单请求超时不匹配、歌曲级死链钉死短路了整条端点链。

## 二、现状机制（事实清单）

### 2.1 两层串行回退

| 层 | 位置 | 顺序 |
|---|---|---|
| 源级 | `NetworkMusicManager.search()`（`backend/network/NetworkMusicManager.kt:207-230`） | `orderedServices()`（`:557-570`）：默认源优先，然后 `FALLBACK_SOURCE_ORDER = [meting, baidu, jamendo]`（`:75`），其余按字典序 |
| 端点级 | `MetingApiService.searchViaEndpoints()`（`backend/network/MetingApiService.kt:276-296`） | `buildEndpointFallbackOrder()`（`:310-321`）：**当前选中端点排首** + 其余预设去重 |

- 预设端点 3 个（`PRESET_ENDPOINTS`，`MetingApiService.kt:184-188`）：Mikus / Redcha / Qijieya。
- `NETEASE_ONLY_ENDPOINTS`（`:197-200`）：Mikus / Redcha 已知只支持 netease 平台（kg/tx 回 400）；
  `isNeteaseOnlyEndpoint()`（`:203-206`）目前只用于设置页洛雪子块灰字提示（`SettingsBranch.kt:188`），**不做任何门控**。
- Q2「网易优先」`searchNativeFirst()`（`:238-265`）：仅统一搜索入口（`SearchAggregator`）传 `nativeFirst=true`。

### 2.2 播放直链解析矩阵

`MetingApiService.resolvePlayUrlDetailed()`（`:506-586`）：

```
for (endpoint in 端点链)              ← [选中端点, 其余预设…]
    for (br in 档位链)                ← QualityTiers.fallbackChainOf：999→320→192→128；AUTO 不传 br（:528-529）
        fetchPlayUrl()                ← 302 跟跳（:407 起），MAX_REDIRECT_HOPS=2（:149），301/303/307/308 也跟
        命中且（仅跟跳侧）探活非 DEAD → 返回（:555-564）
```

- 探活判据（`backend/network/PlayabilityProbe.kt:72-84`）：404/403/410/451 或最终 Content-Type 为
  html/json/text ⇒ **DEAD**；探测失败/超时/类型未知 ⇒ **UNKNOWN**（一律按可播放行，单向保守）。
  探测带 `Range: bytes=0-0`、3s 超时（`:54`），⛔ 不拉全曲（R3 限流约束）。
- 200-JSON 分支**不探测**（`:553` 注释：判据只加在跟链一侧，维持「非空即成功」既有口径）。
- ⚠️ 301 跟跳是老电视（API 22，缺 Let's Encrypt 根）**唯一能校验证书的可用直链来源**（`:404-406` 注释），不可移除。

### 2.3 时间参数（存在断裂）

| 参数 | 值 | 位置 |
|---|---|---|
| 单请求超时（connect+read） | **15s** | `MetingApiService.kt:100-101`（`client` 与 `noRedirectClient` 同） |
| PlaybackService 外层窗口 | **5s** | `RESOLVE_TIMEOUT_MS`（`player/PlaybackService.kt:1643`；用于 ：986/:1167/:1221/:1278） |
| 内层总预算 | **12s** | `RESOLVE_BUDGET_MS`（`MetingApiService.kt:158`），发起前检查（`:537-541`），剩余 <600s 不再发新请求（`:161`） |
| PlayerViewModel 解析路径 | 无外层超时 | oracle 核实（`PlayerViewModel.kt:458` 起），只有 12s 内层预算生效 |

**断裂点**：预算是「发起前」检查，请求一旦发出不可收回——一个慢/挂起端点（连接超时就要 15s）
能把 5s 外层窗口或 12s 内层预算**整个吃光**，`break@budgetLoop` 直接结束，**后面的端点从未被尝试**。

### 2.4 死链钉死（deadProbeCache）

- 写入：`NetworkMusicManager.resolvePlayUrlInternal()`（`:377-381`）——整链失败且 `probedDead=true` 才写。
- 前置短路：`:354-356`——缓存命中直接返回失败，**不进入端点链**。
- key：`playUrlKey(song, quality)`（`:121`）= `{source}:{platform}:{networkId}:{quality}`——**不含端点维度**。
- TTL 5 分钟（`:62-64`），与成功缓存 `playUrlCache` 共享数量预算与清理（`maintainPlayUrlCache` `:151-168`）。
- `isProbedDead(song)`（`:177-178`）：供 `PlayerViewModel` 播放前自愈判断（B4 重试门，源码门禁
  `PlayerDeadProbeResolveGateTest` G1 逐字钉住调用点）。
- **只有 Meting 会写 probedDead**：百度/Jamendo 走 `NetworkMusicService` 默认实现（`NetworkMusicService.kt:96-97`），
  `probedDead` 仅产生于 Meting 的探活路径。
- 换端点/换平台整体清缓存（终审 B3）：`AppPreferences.setMetingApiBaseUrl`（`data/prefs/AppPreferences.kt:1281-1294`）
  与 `setMusicSource`（`:1318-1323`）→ `clearPlayUrlCache()`（`NasMusicApp.kt:683-684`），
  由门禁 `PlayUrlCacheInvalidationWiringGateTest` W1 逐字钉住。
- `unregisterService()`（`NetworkMusicManager.kt:534-546`）按 `startsWith("${sourceId}:")` 前缀清理两缓存——
  **缓存 key 必须保持 `source:` 开头**才能自动兼容。

### 2.5 其他相关事实

- **假取消**：`searchWithEndpoint` / `fetchPlayUrl` 都是阻塞 `execute()`（`MetingApiService.kt:337/:420`），
  协程 cancel 不中断 socket 读，输家请求会跑满 15s readTimeout。仓库在 `SearchAggregator.kt:116-120` 已为此建过 `escapeScope`。
- OkHttp 共享 dispatcher（`BackendRegistry`）：maxRequests=16 / perHost=8（oracle 核实）。
- 解析消费方循环：`CandidatePicker` 三条替换链（`resolveSameSourceReplacement` `:692-701`、
  `resolveNetworkReplacementForLocalLoss` `:719-741`、`PlaybackService.resolveLocalFileMissingOnline` `:1207+`）
  会反复 search→resolve 多个候选——解析路径的任何放大都会在链式跳歌时被乘起来。
- 洛雪增强层在端点循环之前短路（`:510-520`），命中即返回，与端点链互不干扰。

## 三、瓶颈定位

用户痛点「切端点后能播」由三个独立缺陷叠加造成：

1. **顺序固定**：选中端点永远排第一——它慢/死时预算全花在它身上。
2. **超时断裂**：单请求 15s > 外层 5s / 内层 12s 预算——一个挂起请求即可灭掉整条链。
3. **歌曲级钉死短路**：端点 A 一次假 302 ⇒ 整首歌（含健康端点 B/C）被钉 5 分钟，
   期间 `:354-356` 短路让解析**根本不进端点链**；用户手动换端点能救活，
   正是因为 B3 清缓存把这个钉死清掉了——反证钉死粒度是错的。

## 四、方案总览

三件套，各治一种故障；**本期只做 Phase 1（T + P），Phase 2（H）依赖 P 的基础设施，可选**：

| 编号 | 措施 | 治什么 | 阶段 |
|---|---|---|---|
| **T** | 解析专用 client 超时收紧（callTimeout ≈ 4s） | 「挂」：单请求吃光预算 | Phase 1 |
| **P** | 端点级死链钉死（端点×档位×歌曲粒度，移除歌曲级写入） | 「死」：假 302 连坐健康端点 5 分钟 | Phase 1 |
| **H** | Hedged 对冲解析（首选 ~1s 未响应才并发下一候选） | 「慢」：串行等待拖满预算 | Phase 2（可选） |

**明确不做**（oracle 评审否决，理由存档见 §十）：

- ❌ 搜索链全量并发竞速（3 端点同发）
- ❌ 解析链全量并发
- ❌ 退休终审 B3 清缓存

## 五、详细设计

### 5.1 T：解析专用 client 超时收紧（Phase 1）

- `resolvePlayUrlDetailed` / `fetchPlayUrl` 改用**解析专用 OkHttpClient**：
  `callTimeout(4s)`（总闸）+ `connectTimeout(2s)` + `readTimeout(3s)`。
  数值依据：外层窗口 5s（PlaybackService 路径）——单请求总闸必须小于它，否则预算形同虚设。
- **搜索 client（15s）不动**：搜索响应可能较大（8MB 上限），且有 SearchAggregator 8s 兜底。
- 跟跳逻辑（`fetchPlayUrl` 内部 while 循环、`MAX_REDIRECT_HOPS`、301 跟跳）**逐字保留**。
- callTimeout 是 OkHttp 整个调用（含跟跳全程）的总闸：4s 内最多完成 2 跳跟转，
  与探活 3s 超时、RESOLVE_BUDGET 12s 相容。

### 5.2 P：端点级死链钉死（Phase 1，核心）

#### 5.2.1 pin 粒度与 key

```
pin key = "{source}:{platform}:{networkId}:{quality}:ep:{endpoint}"
含义    = 「这首歌 · 这个档位 · 在这个端点」确认过假 302
```

- **⛔ 不钉裸端点**：一首歌拿到假 302 只说明该端点上游没有这首歌的可用直链
  （下架/VIP/区域），不说明端点坏了；裸端点 pin 会让好端点被一首死歌连坐。
- **⛔ 不丢档位**：验收 13「切档位必然重探」（`NetworkDeadProbeCacheTest` 钉住）——
  999 档的 pin 不得影响 128 档的尝试。
- key 保持 `source:` 开头 ⇒ `unregisterService` 前缀清理、`clearPlayUrlCache`、
  共享预算（`maintainPlayUrlCache`）全部自动兼容，一行不改。

#### 5.2.2 存储位置与写入路径

- **pin 存储留在 manager 的 `deadProbeCache` 同一张 map**（只换 key 构造），⛔ 不在 Meting 内自持——
  自持会逃出 manager 的预算收敛与清理路径（`clearPlayUrlCache` 清不到它）。
- 写入链路改为上报制：`ResolveResult` 新增 `deadEndpoints: List<String>` 字段
  （探活 DEAD 时由 `resolvePlayUrlDetailed` 逐个上报 `endpoint`，附当前 br）；
  manager 收到后按 key 写入，**同时不再写旧的 chain 级 key**（见 5.2.3）。

#### 5.2.3 必须同步移除 chain 级写入（否则 P 静默无效）

`NetworkMusicManager.kt:377-381` 的 chain 级写入 + `:354-356` 的前置短路必须一并改造：

- 若保留 chain 级写入，前置短路在端点循环**之前**生效——第一次全链失败后整首歌被钉，
  **端点循环里的 skip 逻辑永远执行不到**，P 等于白做，且测试可能全绿（forceRefresh/首解析路径测不出来）。
  这是本方案最阴险的失败模式。
- chain 级语义由「候选端点全钉 ⇒ 快速失败」等价承接（见 5.2.5）。

#### 5.2.4 skip 位置

skip 放在 `resolvePlayUrlDetailed` 的**内层 br 循环开头**（与今天探活 DEAD 的 `continue`（`:562`）同粒度，
只是加了跨调用记忆）：

```kotlin
for (endpoint in endpoints) {
    for (br in brChain) {
        if (isPinned(netId, br, endpoint)) continue   // 新增：跨调用记忆的 DEAD
        ...
    }
}
```

⛔ 不放在端点循环头——key 含 quality，端点头跳过整个端点会让 999 档 pin 连坐 128 档。

#### 5.2.5 `isProbedDead` 语义迁移与全钉快速失败

- `NetworkMusicService` 新增 `candidateEndpointsFor(song): List<String>`
  （默认 `emptyList()`，Meting 覆写返回 `buildEndpointFallbackOrder(baseUrl)`）。
- `isProbedDead(song)` 语义从「chain 级 key 存在」迁移为
  **「候选端点非空 且 全部被钉」**（按 song 当前生效档位逐端点查）。
  ⛔ 显式防全称量词空集坑：候选为空 ⇒ false。
- 全钉 ⇒ 快速失败，返回值必须带 `probedDead=true` 等价语义——否则 `PlayerViewModel` B4 重试门失效，重试风暴回归。
- **调用点与函数名不变** ⇒ `PlayerDeadProbeResolveGateTest` G1 源码门文本不用改，
  但 PR 说明必须显式记录语义迁移。

#### 5.2.6 与 B3 的关系

- B3（换端点/换平台清缓存）**保持原样，本期不动**。
- P 落地后，B3 防的「chain 级 DEAD 串端点」已被 pin 结构性取代（pin key 带端点，换端点只是重排候选）；
  但 B3 退休的收益≈0（低频设置动作、清的是 5 分钟内存缓存），成本是实打实的两个门禁测试重写——
  纯风险无收益，剔除。仅在文档记录「B3 的 DEAD 动机已被 pin 取代，保留作防御」。

### 5.3 H：Hedged 对冲解析（Phase 2，可选）

```
解析某首歌（netease 平台示例）：
  候选 = 3 个预设端点 − 已钉组合（按平台门控：kg/tx 只含 Qijieya）
  ① 选中端点先发
  ② ~1s 无响应 ⇒ 并发下一候选（对冲加注，clock 可注入）
  ③ 任一分支返回直链 ⇒ 探活
       PLAYABLE/UNKNOWN ⇒ 采纳
       DEAD ⇒ 记端点×档位 pin，继续等其他分支
  全部候选被钉 ⇒ 快速失败（不等预算耗尽）
```

- **稳态 1× 请求**，只有慢端点的尾部才放大——区别于被否决的全量竞速（常态 3×）。
- 档位链保持串行：同一时刻只对冲**同一档**的多个端点；整档耗尽才降下一档（复用现有 brChain 循环骨架）。
- 平台门控复用 `NETEASE_ONLY_ENDPOINTS`：kg/tx 下候选只含 Qijieya，不白发 400。
- 已知边界（接受）：协程 cancel 是假取消（§2.5），对冲输家的 socket 会跑满自身超时——
  由 T 的 4s callTimeout 封顶，单首歌对冲残留最多 3 个 4s 请求，可接受；
  不引入 `escapeScope` 类改造（那是搜索聚合器的既有先例，本期不扩散）。
- 结果非确定性可接受：同一首歌同一 br，不同端点的 302 指向同一音频文件的不同 CDN 镜像，播放无感。

## 六、验收门禁

| 编号 | 断言 |
|---|---|
| G-PIN-1 | pin key 含端点与档位维度；同 (song, quality, endpoint) 钉住后**二次解析零 HTTP 请求**（MockWebServer 请求计数） |
| G-PIN-2 | 999 档 pin 不影响同端点 128 档尝试（切档不受连坐，验收 13 在两层都保持） |
| G-PIN-3 | TTL 5 分钟过期后重探 |
| G-PIN-4 | 200-JSON 分支**不产生 pin**（判据作用域不变）；`probe=null` 不 pin |
| G-PIN-5 | UNKNOWN 绝不 pin（探活失败/超时按可播放行） |
| G-PIN-6 | 全候选被钉 ⇒ 快速失败且带 probedDead 语义（B4 重试门不失效） |
| G-PIN-7 | 候选空集 ⇒ `isProbedDead=false`（防空集全称真） |
| G-PIN-8 | pin key 保持 `{source}:` 前缀（`unregisterService` 前缀清理兼容） |
| G-PIN-9 | 不再写 chain 级 key（旧 key 构造路径移除，行为断言） |
| G-TO-1 | 解析专用 client `callTimeout ≤ 4s`；搜索 client 15s 不变 |
| G-TO-2 | `fetchPlayUrl` 的 301/303/307/308 跟跳路径逐字保留（老电视唯一可用直链来源，`:404-406`） |
| G-HED-1 | 稳态请求数 = 1：首选端点正常响应时**不并发**（请求计数护栏，防未来无意识放大） |
| G-HED-2 | 首选 ~1s 无响应才加注第二候选（注入 clock 断言时序） |
| G-HED-3 | kg/tx 平台候选只含 Qijieya（`NETEASE_ONLY_ENDPOINTS` 门控生效） |
| G-HED-4 | 赢家探活 DEAD ⇒ 记 pin 且继续等其他分支，不提前采纳 |
| G-B3 | B3 行为不变：`PlayUrlCacheInvalidationWiringGateTest` / `PlayUrlCacheInvalidateTest` 原样通过（零改动） |

## 七、测试计划

**改写**（pin 语义下沉）：

- `MetingResolveTest`：新增 pin 组（G-PIN-1/2/3/4/5/9，MockWebServer + 注入假 probe，请求计数断言）。
- `NetworkDeadProbeCacheTest`：DEAD 相关用例从 manager 级下沉到 Meting 层重钉；
  `isProbedDead` 用例按「全钉」语义重写（含 G-PIN-7 空集用例）。
- `MetingProbeWiringTest`：补「200-JSON 不产生 pin」用例。

**不动**：

- `PlayUrlCacheKeyTest`（成功缓存 key 不变）、`PlayUrlCacheInvalidateTest` +
  `PlayUrlCacheInvalidationWiringGateTest`（B3 零改动）、`PlayerDeadProbeResolveGateTest`（源码门文本不变）、
  `CacheLimitsTest`（共享预算结构不变）、`NeteasePrioritySearchTest`。

**Phase 2 hedged 确定性手段**：MockWebServer `Dispatcher` 按路径 sleep 控制完成序（每请求独立线程）；
Latch 制造同批完成验证加注时序；调度本身抽成可注入 clock 的纯函数便于单测。

**实施惯例**：改完 Kotlin 先跑 `python scripts/kotlin_comment_balance.py`（可嵌套注释检查），
再跑定向测试（本机 `--no-daemon -Pkotlin.compiler.execution.strategy=in-process`）。

## 八、交互与兼容性

| 维度 | 结论 |
|---|---|
| 洛雪增强层 | enhancer 在端点循环前短路（`:510-520`），命中时 pin 不参与；未命中走链路时正常生效。零改动 |
| `searchNativeFirst` | native 在端点层之前，与 P/H 无冲突；搜索链本期零改动 |
| API 22 老电视 | 全部为应用层逻辑；301 跟跳保留（G-TO-2）；无新系统 API |
| `unregisterService` | pin key 保持 source 前缀 ⇒ 自动兼容（G-PIN-8） |
| B3 / 门禁 | 原样保留（G-B3）；文档记一笔「DEAD 动机已被 pin 取代」 |
| 搜索链 | 本期零改动（含 `searchViaEndpoints` 串行回退原样） |

## 九、分阶段落地与回滚

- **Phase 1（本期）**：T（超时收紧）+ P（端点级钉死）。互相独立、可各自单独交付：
  T 是一行级参数改动；P 涉及 `MetingApiService`（上报 deadEndpoints + br 循环 skip）、
  `NetworkMusicManager`（pin key / 移除 chain 级写入 / `isProbedDead` 迁移）、
  `NetworkMusicService`（`candidateEndpointsFor`）。
- **Phase 2（可选）**：H（hedged）。依赖 P 的 pin 基础设施与 T 的超时收紧，不建议跳过 Phase 1 直接做。
- **回滚**：每阶段独立 commit。P 回滚 = 恢复 chain 级写入 + 移除 skip + 还原 `isProbedDead`（单文件级）；
  T 回滚 = 还原 client 参数；H 回滚 = 还原串行循环。

## 十、oracle 评审否决项存档（2026-12-05）

| 否决项 | 理由 |
|---|---|
| 搜索链全量并发竞速 | ① 对痛点贡献≈0（痛点在解析侧，搜索已有聚合器 8s 兜底）；② 常态 3× 请求放大，且 CandidatePicker 替换链恰在端点故障时触发——最易限流的时刻请求翻三倍（redcha 已有「持续回 []」实测前科）；③ cancel 是假取消；④ kg/tx 恒浪费 2 个 400 请求；⑤ 赢家非确定 ⇒ UI/歌单补全抖动。若日后搜索时延确是瓶颈，正确形态是 hedged request（首选 ~1s 未响应才加注） |
| 解析链全量并发 | probe（3s 超时 × 每候选直链）与端点压力同时放大 N 倍；解析本来就是「拿到第一个可用直链就停」；hedged 已覆盖收益 |
| 退休终审 B3 | 成功缓存 URL 内容端点无关（302 指向同一文件），不需要加端点维度；B3 真正防的 chain 级 DEAD 串端点被 P 结构性取代，但退休收益≈0、成本是两个逐字门禁测试重写——纯风险无收益 |

**主要风险排序**（评审原文）：

1. （若做全量竞速）社区端点被限流封禁 ⇒ 全体用户不可用。
2. P 若保留 chain 级写入 ⇒ skip 永不生效、静默无收益（测试可能全绿）。
3. 退休 B3 而 P 未按本方案落地 ⇒ 「换端点 5 分钟不能播」回归（B3 当初修的 bug）。
4. `isProbedDead` 迁移不彻底 ⇒ B4 重试门失真 ⇒ 重试风暴回归。

## 版本记录

## V1.0 (2026-12-05)
- **变更类型**: 新增
- **变更内容**: 初版。完整方案定稿：T（解析专用超时收紧）/ P（端点×档位死链钉死，移除 chain 级写入）/
  H（hedged 对冲解析，Phase 2 可选）；oracle 评审否决项存档；验收门禁 G-PIN-1..9 / G-TO-1..2 / G-HED-1..4 / G-B3。
