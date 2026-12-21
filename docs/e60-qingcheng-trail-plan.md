# E60「雨后青城山」频谱效果开发方案

> **状态**：开发方案，未实施；**已细化到可开发层次**（逐文件施工图 §7.6–§7.9、里程碑 §11、调试 §12、回滚 §13、单测附录 C）
> **日期**：2026-12-18（裁定同日）；**第三轮**（2026-12-18，附录 F）、**第四轮**（2026-12-21，附录 G）审阅修订
> ⚠️ **第三轮修订要点**：公开分支 `VisualizerStage.kt` **并没有** View 型 `onFrame` / `requestEnvSwitch` / `currentEnvLabel` / `renderFps` 接线
> （那四样只在私有覆盖层 `app/src/e51-overlay/.../VisualizerStage.kt`）⇒ **「舞台一行都不用改」不成立**，
> 新增 §7.9「舞台接线（main 必须补 3 处）」；同时订正枚举插入位置、单测计数、effects-list 口径、画质强制方式等（逐条见附录 F）。
> ⚠️ **第四轮修订要点**（2026-12-21，逐条见附录 G）：① §7.2-⑪ **漏了覆盖层那份工厂** —— 漏了本机 `lofi.city=true` 直接编译不过；
> ② §7.2-⑮ 的 7 处单测基线里 **4 处是 E59 入仓前的旧值**；③ §7.2-⑭ 的 effects-list 口径已过期（文件实测已是 33 套、ADV 21、E58/E59 都在）；
> ④ 全流程缺 **docs 两分支一致性（`check_doc_parity.py`）** 这一步；⑤ 体积数字整体过期一轮（副本 12-21 又改过），已按当前副本重测。
> **裁决**（所有者 2026-12-18，五条全部已定）：
> ① 按 E54「生态星球」模式处理（WebView 路线照做，电视端不做兼容）—— §2.4
> ② 巡航到头循环 —— §5.6
> ③ 天气按**顺序推进**，不用哈希 —— §6.2
> ④ **零交互**：只要歌词/歌名叠加，**不要「拾景」按钮**，全程只有**上下键**能切天气 —— §7.5
> ⑤ **公开效果**（内容是公开代码，无授权限制），不设编译期开关 —— §7.2
> **内容源**：`docs/mountain-climb/`（B 站 Toy `mountain_climb` 的整站离线副本，已按本方案前置改造）
> **同类先例**：`docs/archive/灯塔频谱效果开发方案.md`（E57，同样是「频谱驱动 + 时间轴」，但走原生 GLES）
> **编号**：`"60"` —— ⚠️ **`"59"` 已被同日另一份方案《E59 林溪木屋 · forest cabin》占用**
> （`docs/archive/森林溪畔小木屋-频谱效果开发方案.md`，枚举 `FOREST_CABIN`）⇒ 本效果顺延到 `"60"`，两者不可同时用 59。
> 枚举里 `50`–`58` 亦已占用（50 千里江山 / 51 像素城市 / 52 旷野公路 / 53 歌词舞台 / 54 生态地球 / 55 街机合集 / 56 磁带 / 57 灯塔 / 58 午夜窗雨）

---

## 〇、结论摘要（先看这段）

1. **效果形态**：不做新渲染管线。把 `docs/mountain-climb/` 这套已经能离线跑的三维山路场景，用 **WebView 型渲染器**（同 E41「世界」/ E54「生态地球」的路子：WebView + 虚拟资产域 + 100 ms 音频桥）挂进舞台；频谱与切歌由宿主推进去，页面只负责表现。
2. **四件事**：① 频谱驱动**自动巡航**（步速、俯仰、呼吸感）；② **切歌即换天气**（雨后 → 晴天 → 山雾 → 细雨**顺序推进**，4.5 s 渐变）；③ 频谱条不做独立 HUD，而是"长在"场景里（雨丝密度、竹叶摆动、水面涟漪）；④ **全程零交互** —— 页面里不留任何按钮，只保留上下键切天气，歌词与歌名由舞台叠加。
3. **代价**：应用侧新增 1 个渲染器类 + 1 个枚举值 + 1 个 factory 分支 + **舞台 3 处接线**（§7.9：View 型 `onFrame` 推送 / 上下键 → `requestEnvSwitch()` / 首帧前 `renderCtx.songId` 同步）；
   页面侧 3 个新文件（桥接 / 频谱 / 展演模式）+ 4 处改动（含巡航循环的淡入淡出）。
   ⚠️ **「舞台一行都不用改」是第二轮及之前的误判**：`onFrame(frame, ctx)` 这条 View 型旁路在**公开分支的 `VisualizerStage.kt` 里并不存在**（只有私有覆盖层有）—— 见 §2.2 与 §7.9。
   APK 增量 **≈ +0.78 MB（+1.4%）**，实测见 §8.5。
4. **效果不带音源**（裁决 ⑥）：音乐由 App 播放，页面只做视觉 ⇒ **7 个音频文件直接从副本删除**（`src/audio/**` + `assets/footsteps.js`），不留开关（§8.2）。
   原先的「双声叠加」风险从根上消失，**没有非技术风险了**（内容为公开代码，无授权限制，§10 注）。
5. ⛔ **设备红线（先看 §2.4）**：电视的系统 WebView 是 **Chrome 39**，页面 83 个模块里 50 个用了 `?.` / `??` ⇒ 电视上脚本根本解析不了。
   **已裁定按 E54 模式处理**：照做 WebView 效果、档位 ULTRA、电视端不额外兼容（E54 同样黑屏，先例在 `EcoGlobeRenderer.kt:55-56`），
   但必须补一条 E54 没有的**首帧兜底**，避免电视上出现纯空白。

---

## 一、目标与验收口径

### 1.1 用户明确要求

| # | 要求 | 落点 |
|---|---|---|
| R1 | 增加一个新的可视化效果 | 新增 `VisualizerTheme.QINGCHENG_TRAIL`（E60），WebView 型 |
| R2 | **用频谱内容进行自动巡航** | 频谱 → 巡航步速 / 俯仰 / 节拍呼吸，见 §5 |
| R3 | **切换歌曲时自动切换天气** | `ctx.songId` 变化 → 天气预设推进，见 §6 |
| R4 | 巡航走到头要循环（2026-12-18 追加裁定） | 淡出 → 回起点 → 淡入，见 §5.6 |
| R5 | 天气与歌的绑定按**顺序推进** | 固定轮转游标，不哈希，见 §6.2 |
| R6 | **零交互**：要歌词/歌名，不要「拾景」按钮，只有上下键切天气 | 展演模式（`?showcase=1`），见 §7.5 |
| R7 | **公开效果**，不是私有 | 不设编译期开关，见 §7.2 |
| R8 | 效果**不自带音源**（App 负责放音乐） | 音频 7 项直接删除，不留开关，见 §8.2 |

### 1.2 非目标（明确不做）

- ⛔ **不做**独立的全屏频谱柱/环形 HUD。理由：这个效果的卖点是"走在山里"，柱状图会把它拉回"频谱播放器"的观感；频谱只做**环境调制**（§5.3）。
- ⛔ **不做**整套环境切换（场景 / 地形 / skin 全换）。那是 E52 的语义，E60 只换天气这一维，避免和 E52 抢定位。
- ⛔ **不打包** `docs/mountain-climb/_source/` 与 `README.md` 进 APK（它们是参考物与说明，不是运行时资源）。
- ⛔ **不引入**新的音频分析层。频谱只读 `playerManager.spectrumRepository.frame`（既有唯一写入口）。
- ⛔ **不做**任何页面内交互（拾景、放叶、摇铃、长按行走、拖拽环顾一律停用）。这个效果是**看**的，不是**玩**的。
- ⛔ **不带音源**：`src/audio/**`（6 个）与 `assets/footsteps.js` **直接删除**，全程不建 `AudioContext`（§8.2）。

---

## 二、现状盘点（都是已核实的事实）

### 2.1 页面侧：三个钩子已经存在，缺的只是"外部可调"

| 能力 | 位置 | 现状 | 缺什么 |
|---|---|---|---|
| 天气切换 | `docs/mountain-climb/src/effects/atmosphere/weather.js:24` | `weatherMenu(access, names, select)` 回调里设 `goal=key`，`update()` 用 `Gorge.smooth` 在 4.5 s 内插值 9 个字段（`sun/sky/haze/mist/wind/rain/drip/cloud/wet`） | `select` 只对 UI 开放，**没有导出函数** |
| 天气菜单 UI | `src/ui/weather.js:38` | 点「切换天气」→ `access.check('follow', …)` | 已改为直接放行（本地副本） |
| 自动巡航 | `src/ui/touch-walk.js:119` | `gate.check('coin', tour, () => start('tour'))` → `path.move(dt, follow, true)` | 已解锁；**速度是常量** `walkSpeed=1.56`（`walker.js:81`） |
| 场景装配 | `src/effects/runtime.js:22` | `weather` / `audio` / `journal` 等都在 `TrailNature.create()` 里组装 | 没有"频谱"这一路输入 |

⛔ **关键约束**：页面是 `file://` 与虚拟 https 双模运行的。`src/platform/toy.js:14` 只在 `file:` / localhost 下跳过 B 站 SDK；
在 WebView 的虚拟域 `appassets.androidplatform.net` 下会**去拉 `s1.hdslb.com` 的 toy-sdk** ⇒ 必须把该域也加进跳过名单（§7.1-①）。

### 2.2 应用侧：View 型渲染器的契约（⚠️ 公开分支的舞台**缺**接线，见 §7.9）

| 契约 | 位置 | 说明 |
|---|---|---|
| `onFrame(frame, ctx)` | `app/src/main/java/com/nasmusic/tv/visualizer/VisualizerRenderer.kt:80-90` | 接口**已声明**（默认空实现）；语义是「舞台在同一帧推 `AudioFrame` + `RenderContext`」。⚠️ **公开分支的舞台没有调用它** —— 见下方「⚠️ 舞台缺口」 |
| `AudioFrame` | `.../visualizer/AudioFrame.kt:16-58` | `spectrum[64]`（显示通道，已 gamma）、`bass/mid/treble/energy/sectionEnergy`（线性）、`bassRaw`、`beat`、`pulse`、`bpm`、`timeMs` |
| 100 ms 音频桥 | `.../renderers/EcoGlobeRenderer.kt:331-372` | `tick()`（331）→ `sendAudio()`（365）→ `evalJs("EcoGlobe.setAudio({...})")`；`tick` 用 try/finally 保证不断链 |
| 虚拟资产域 | `.../renderers/EcoGlobeRenderer.kt:229,257-260` | `https://appassets.androidplatform.net` + `shouldInterceptRequest` 流式供 `assets/`；⛔ 未知路径必须返回 200+空 body，返回 `null` 会让 WebView 真联网 |
| 帧率自报 | `VisualizerRenderer.kt:46-56` | View 型**必须**覆写 `renderFps()`；⚠️ 但公开分支舞台目前**不读**它（徽章恒走 Choreographer 口径），见 §7.9-④ |
| 环境标签 / 手动切换 | `VisualizerRenderer.kt:58-78` | `currentEnvLabel()` / `requestEnvSwitch()` 接口已声明；⚠️ 公开分支舞台**无调用点**、也无渲染标签的 UI（`EnvLabelBadge` 只在私有覆盖层，且仅对 `HIGHWAY` 显示） |

> ⚠️ **舞台缺口（第三轮实测，main @ `524b80d`）**：
> - `VisualizerStage.kt:301` 的 `photoWall?.onFrame(frame())` 是**照片墙控制器**的专用调用（只传 `AudioFrame`），**不是** `VisualizerRenderer.onFrame(frame, ctx)`；
> - `grep -n "requestEnvSwitch\|currentEnvLabel" app/src/main/java` ⇒ 只有接口声明，**零调用点**；
> - `grep -n "renderFps" app/src/main/java/.../VisualizerStage.kt` ⇒ **零命中**；
> - 私有覆盖层 `app/src/e51-overlay/ovl/app/src/main/java/.../VisualizerStage.kt:372` 才有 `swapper.current?.takeIf { it.isViewBased }?.onFrame(fNow, renderCtx)`、`:563/586/651` 的 `requestEnvSwitch()`、`:251/346-348/1066` 的 env 标签、`:315-324` 的 `renderFps()` 优先。
> ⇒ **E60 是公开效果（裁决 ⑤）⇒ 必须在公开分支的 `VisualizerStage.kt` 补接线（§7.9），否则切歌换天气、上下键切天气、首帧标签全部静默失效。**

### 2.3 内容侧已经验证过的事

- 整站 100 个文件（入口 + 99 个资源）抓取完整，与源站 **SHA-256 97/99 逐字节一致**（2 个 JS 是本地改造）。
  当前副本实测（2026-12-21 重测，含 12-21 的三处本地改造）：100 文件 **2,361,845 B（2.25 MB）**；
  ⚠️ M1 会删掉 7 个音频文件（§8.2）⇒ 落地后 **93 个 / 2,278,767 B（2.17 MB）**。口径详见 §8.5。
- `file://` 双击可直接跑：`file:` 下自动跳过 B 站 SDK，并改用 `config/process-offline.js`（`walk.js:72`）。
- 天气 4 档、自动巡航、长按行走可用（所有者 2026-12-18 回复「可以用，没问题」）；
  画质三档只做了静态核对（`profiles` 表），**未逐档真机实测** ⇒ 见 §9 A10。

### 2.4 ⛔ 宿主能力红线：电视端 WebView 跑不了这个页面

这条决定 E60 的可用范围，比任何性能优化都重要。

| 事实 | 出处 |
|---|---|
| 电视（创维 9R54_G8S）的 System WebView = **Chrome 39**，Android 5.1.1，**不可更新** | `docs/technical-overview.md` §10.215 |
| 该 WebView 被 Compose `AndroidView` 承载时**只画第一帧**，与 WebGL 无关（2D canvas 的红方块同样不上屏） | 同上（E41 四轮隔离探针的结论） |
| 页面 83 个 JS 模块里 **50 个用了 `?.` / `??`**（ES2020），**83 个全部用箭头函数** | 本仓库 `docs/mountain-climb/src/` 实测 |

⇒ **Chrome 39 在解析阶段就抛 SyntaxError**，连「第一帧黑屏」都到不了 ——
E41/E54 是「黑屏」，E60 是「脚本根本不执行」，**更早失败**。

**裁定（所有者 2026-12-18）：按 E54「生态星球」模式处理。**

| 项 | 取值 | 依据 |
|---|---|---|
| 路线 | **WebView 型渲染器**，宿主实现照抄 E54 | `EcoGlobeRenderer.kt`（§7.4 逐条清单） |
| 档位 | `Tier.ULTRA`（仅 HIGH 可选） | 与 E41 / E54 一致 |
| 电视端 | **不做兼容，接受不可用** | `EcoGlobeRenderer.kt:55-56` 的既有先例 |
| 失败形态 | E54 是「黑屏」，E60 是「脚本不解析 ⇒ 空白页」 | 本节 |

⇒ 因此**不做** ES5 转译、**不做**原生重写。但必须补两件 E54 没有的事（§7.4 末表）：
① 首帧未就绪时显示**黑底 + 居中一行占位文字**（`正在准备山路…`，⚠️ 不是图片封面 —— 本效果不带封面位图，§7.7 的 `createView` 就是一个 `TextView`），⛔ 不允许纯空白；
② `domStorageEnabled = true`（页面要用 `localStorage`）。

---

## 三、总体架构

```
┌─ Kotlin（主线程）───────────────────────────────┐
│ VisualizerStage                                │
│   └ onFrame(frame: AudioFrame, ctx: RenderContext)  ← 同帧推送（§7.9-① 需补接线）│
│        └ QingchengTrailRenderer                │
│             ├ 100 ms tick → Qingcheng.setAudio({…})   （频谱/律动）
│             ├ songId 变化 → Qingcheng.setWeather(key) （切歌换天气）
│             ├ 500 ms 轮询 → Qingcheng.fps()/ready()/envLabel()/version
│             └ 上下键 → requestEnvSwitch() → setWeather(cursor.advance())（§7.9-③）
└───────────────────┬────────────────────────────┘
                    │ evaluateJavascript（字符串，无 JS 接口对象）
┌───────────────────▼────────────────────────────┐
│ WebView  https://appassets.androidplatform.net │
│   /qingcheng/index.html?showcase=1             │
│     window.Qingcheng  ← 新增桥接模块            │
│       ├ setAudio(p)      → TrailNature.spectrum │
│       ├ setWeather(k)    → weather.set(k)       │
│       ├ setMode(m)       → touchWalk 的 tour    │
│       ├ cycleWeather()   → 手动推进（仅浏览器直开：无宿主时页面自己听方向键）
│       ├ fps()            → 500 ms 滑窗          │
│       └ envLabel()       → '山雾'               │
│   场景：three.js 山路（既有 83 个模块，零重写）  │
└────────────────────────────────────────────────┘
```

**数据流向只有一个**：Kotlin 推 → JS 消费。页面**不回读**音频，也不自己建 `AudioContext`（§8.2）。

---

## 四、数据契约

### 4.1 下行：`Qingcheng.setAudio(p)`

每 100 ms 一次，`p` 为扁平对象（沿用 E41 `WorldGlobe.setAudio` / E54 `EcoGlobe.setAudio` 的 `{energy,bass,mid,treble,beat}` 形状，便于共用调试工具）：

| 字段 | 类型 | 来源 | 用途 |
|---|---|---|---|
| `energy` | 0..1 | `frame.energy`（EMA α=0.35） | 巡航步速主驱动 |
| `bass` | 0..1 | `frame.bass`（EMA） | 节拍下沉、脚步重音 |
| `mid` | 0..1 | `frame.mid`（EMA） | 竹叶/树叶摆动幅度 |
| `treble` | 0..1 | `frame.treble`（EMA） | 水面高光、雨丝亮度 |
| `pulse` | 0..1 | `frame.pulse` | 一次性呼吸脉冲（衰减包络） |
| `beat` | 0/1 | `frame.beat` | 单帧命中，用于脚步落点 |
| `bpm` | 0..240 | `frame.bpm` | 巡航"步频"参考（0=未稳定，退回 40） |
| `bars` | `int[16]` 0..255 | `spectrum[64]` 每 4 段取均值再 ×255（§7.7 `sendAudio`） | 细粒度频谱（v1 页面只收不用，M4 才接 §5.3） |
| `seq` | int | 帧序号 | 丢弃乱序（WebView 慢时的迟到包） |

**体积**：16 个浮点 + 8 个标量 ≈ 220 B / 100 ms ≈ 2.2 KB/s，`evaluateJavascript` 完全吃得下。
⛔ **不要**直传 `spectrum[64]`：JSON 体积翻 4 倍，而页面只用到 16 段。

**兜底（照抄 `EcoGlobeRenderer` 的 C44 教训）**：交 JS 前一律 `safeUnit()` —— `isFinite` 检查 + `coerceIn(0,1)`。
`NaN` 一旦进 `gson.toJson` 会抛 `IllegalArgumentException`，把 100 ms 链路整条打死。

### 4.2 下行：控制类

| 调用 | 参数 | 语义 |
|---|---|---|
| `Qingcheng.setWeather(k)` | `k ∈ {after, clear, fog, rain}` | 切天气；非法值忽略，保持当前 |
| `Qingcheng.cycleWeather()` | — | 页面侧推进一档；**App 内宿主实际走 `setWeather(cursor.advance())`（§7.7）**，本函数仅浏览器直开/调试用（§6.4） |
| `Qingcheng.setMode(m)` | `m ∈ {tour, walk, idle}` | `tour` 自动巡航 / `walk` 手动长按 / `idle` 停 |
| `Qingcheng.setQuality(q)` | `q ∈ {low, medium, high}` | **v1 不实现**（附录 A-1 没有这个函数，宿主也不调）。画质由页面自己在展演模式下置 `prefs.quality='high'`（§8.1）；留给 v2 的手动降档 |

### 4.3 上行：页面回报

| 调用 | 返回 | 用途 |
|---|---|---|
| `Qingcheng.fps()` | 数字（500 ms 滑窗，无帧时为 0） | `renderFps()` |
| `Qingcheng.envLabel()` | 字符串，如 `'山雾'` | `currentEnvLabel()` |
| `Qingcheng.ready()` | `true/false` | 首帧是否已出（宿主导入遮罩用） |
| `Qingcheng.state()` | `{weather, fps, ready, seq}` | 调试快照（§12.2），宿主不调用 |

### 4.4 版本与兼容

`window.Qingcheng.version = 1`（host.js 无条件创建该对象，无宿主时只是 `attach` 未调用、全空转）。宿主进页后在 500 ms 轮询里取
`(window.Qingcheng&&Qingcheng.version)||0`（§7.7 `poll()` 的 `apiVersion`）：
`version !== 1`（脚本加载失败 / 旧资源）⇒ **不推任何音频**，只显示场景（降级为"能看不能动"），并在 `AppLog.w` 记一条 —— 避免旧资源配新宿主时静默错位。
⚠️ 这个握手**只在 `poll()` 里做一次就够**（不需要在 `onPageFinished` 里单独 `evaluateJavascript`）：`poll()` 由 100 ms tick 驱动、`documentReady` 之后才跑。

---

## 五、频谱驱动的自动巡航

### 5.1 映射表

| 观感 | 驱动量 | 公式（`e` 为 0.35 s 一阶低通后的值） | 钳制 |
|---|---|---|---|
| 步速（倍率） | `energy` | `speed = 0.60 + 0.80 * e` | `[0.60, 1.40]` |
| 推进量 | `energy` | `station += walkSpeed * speed * dt`（原为 `walkSpeed*dt`） | 见 §5.2 限幅 |
| 身体下沉 | `bass` | `pitchBias = -0.045 * bass` | `[-0.05, 0]` |
| 视线抬升 | `treble` | `pitchBias += 0.10 * treble` | `[-0.05, 0.12]` |
| 呼吸脉冲 | `pulse` | `breath = pulse`（快起慢落，页面自带） | `[0,1]` |
| 雨丝亮度 | `treble`（v1；M4 换 `bars[12..15]` 均值） | `rainGain = 0.75 + 0.5 * treble` | `[0.75, 1.25]` |
| 风/叶摆 | `mid` | `windGain = 0.7 + 0.6 * mid` | `[0.7, 1.3]` |

> 基线是 `walkSpeed = 1.56`（`src/player/walker.js:3`），`e=0.5` 时 `speed=1.0`，
> 即"中等响度 = 原速 1.56"，安静时慢到 0.6×、高潮时快 1.4× —— 这是刻意的：**巡航节奏要跟音乐走**。

⚠️ **v1（M1–M3）真正被消费的只有 `speed` 与 `pitchBias`**（`walker.move` 读这两个字段）：
`windGain` / `rainGain` 在附录 A-2 里算出来但**没有任何消费者**，`pulse` 也只在宿主侧算了 EMA、页面侧没接（`breath` 未实现）。
三者都属 **M4（§5.3）** 的范围 —— 在 M4 之前它们只是"算而不用"，⛔ 不要在 M1–M3 的验收里找它们的可见效果。
同理 `bars[16]` 在 v1 只收不用（§4.1 已注明）。

### 5.2 平滑与钳制

**两级平滑，都按「包」而不是按「帧」**（宿主 100 ms 发一次 ⇒ 页面 `push()` 也是 100 ms 一次）：

```js
// ① 宿主侧（Kotlin，§7.7）：每 100 ms 一包，EMA α = 0.35
eEnergy = ema(eEnergy, frame.energy)          // ema(old,v) = old + (v-old)*0.35

// ② 页面侧（附录 A-2 push()）：再走一次一阶低通
//    α = 1 - exp(-0.1 / 0.35) ≈ 0.25（0.1 s = 宿主发包间隔）
e += (p.energy - e) * 0.25;
```

- ⛔ 页面侧**不要**写成 `e += (target - e) * (1 - Math.exp(-dt / 0.35))` 再把 `dt` 当帧间隔喂：
  那段衰减是**每包一次**、包间隔固定 0.1 s，用帧 dt 会变成"每帧衰减 0.25"⇒ 实际时间常数被缩短 6 倍（一帧一次 ≈ 60 Hz）。
- ⛔ **不要**直接用 `frame.bass` 当幅度：它是峰值跟随归一化后的值，**每个鼓点恒为 1.0**（`AudioFrame.kt:36-44` 的原话）。
  需要鼓点强弱差异时用 `bassRaw`；本方案只需要"有/没有"，用 `bass` 即可。
- ⛔ **不要**用 `spectrum`（显示通道，已 gamma）驱动律动 —— 强弱差异会被压扁（`AudioFrame.kt:11-14` 的铁律）。
- 步速再做一次**变化率限幅**：`|Δspeed| ≤ 0.9 / s`，防止切歌瞬间 `energy` 跳变把镜头甩出去（附录 A-2 已实现）。
- `pitchBias = -0.045*bass + 0.10*treble` 的值域天然落在 `[-0.045, 0.10] ⊂ [-0.05, 0.12]`（`bass/treble` 已由宿主 `safeUnit` 归一到 0..1）⇒ 页面侧**不需要**再钳一次。

### 5.3 频谱条"长在场景里"

不做 HUD，按三层分配 16 段：

| 段 | 频段 | 表现 |
|---|---|---|
| `bars[0..5]` | 低频 | 溪流水面法线扰动幅度（`world.water` 已有 `surface-optics`） |
| `bars[6..11]` | 中频 | 竹叶/阔叶摆动相位抖动（`effects/wind/foliage.js`） |
| `bars[12..15]` | 高频 | 细雨雨丝的亮度与密度（`effects/rain/drizzle.js`） |

实现上**不新增粒子系统**，只把已有 uniform 乘一个系数 —— 零新增 draw call（§8.3）。

### 5.4 没有"接管"这一层（裁决 ④）

原版是 `手动 > 自动巡航 > 频谱调制` 三层。**效果里删掉最上面那层**：

| 输入 | 行为 |
|---|---|
| 点击 / 长按 / 拖拽 / 摇杆 | ⛔ **全部无效**（不挂 `stopTour`、不挂 `touchWalk` 手势） |
| 上下键 | 切天气（§6.4） |
| 其余按键 | 无效 |
| `setMode('idle')` | 宿主切走 / 暂停 → 停巡航（渲染由宿主 detach 时自然停） |

⛔ 这不是"简化"，是**效果形态**：电视上遥控器随手一按就会落到页面上，
原版「一碰就停」在效果里等于"画面突然站住不动"，必须掐掉。

### 5.5 静音 / 暂停 / 无音频

| 状态 | 表现 |
|---|---|
| App 暂停 | 宿主不再推 `setAudio` → 页面 800 ms 无包即判定"失联"，`e` 衰减到基线 `0.5`，巡航保持常速（**不能停**，否则用户以为卡死） |
| 全曲静音（`energy≈0`） | 步速落到 0.60×，画面变慢但不静止 |
| 页面被单独打开（浏览器双击） | 无宿主 → `window.Qingcheng` 虽存在但 `attach` 未调用、全空转 → 走原逻辑（恒速 1.56、手动切天气），**行为与现在完全一致** |

⭐ 最后一条是硬要求：**同一个 `index.html` 既要能在 App 里被驱动，也要能双击单独看**。桥接模块必须在"没有宿主"时完全隐身。

### 5.6 到头循环（所有者 2026-12-18 裁定）

现行为走到 `station 260` 直接停下（`src/player/walker.js:147`）。改为**淡出 → 回起点 → 淡入**的循环：

| 阶段 | 时长 | 动作 |
|---|---|---|
| 淡出 | 0.45 s | `#trail-fade` 透明度 0→1（底色固定雾色 `#94aba3`，与 `scene.js` 的 `FogExp2(0x94aba3)` 同值） |
| 跳转 | 1 帧 | `place(0)` 复位相机 + `station=0; offset=0` + `capture.invalidate()` |
| 淡入 | 0.45 s | 透明度 1→0；⚠️ **推进仍冻结**（§7.6-D 的 `if(wrap===0)mouseWalk.move(...)` 把 `wrap=1/2` 两段都挡掉），淡入结束 `wrap=0` 才恢复巡航 |

```js
// walker.js：把 update(dt) 里的 if(station>=260)stopTour(); 换掉
const TOUR_END = 260, WRAP_FADE = 0.45;
let wrap = 0, fade = 0;                       // 0=无 1=淡出 2=淡入

// 淡出层：插在 canvas 之后、.first-person-overlay 之前 ⇒ 只压画面，不压 UI
const fadeEl = document.createElement('div');
fadeEl.id = 'trail-fade';
canvas.after(fadeEl);

function stepWrap(dt) {
  if (wrap === 1) {
    fade = Math.min(1, fade + dt / WRAP_FADE);
    if (fade >= 1) { place(0); station = 0; offset = 0; onRewind?.(); wrap = 2; }
  } else if (wrap === 2) {
    fade = Math.max(0, fade - dt / WRAP_FADE);
    if (fade <= 0) wrap = 0;
  }
  fadeEl.style.opacity = fade.toFixed(3);
}
```

```css
/* styles/walk.css 追加：#stage 已是 position:absolute inset:0 */
#trail-fade { position:absolute; inset:0; pointer-events:none; opacity:0; background:#94aba3; }
```

⚠️ 上面只是示意。**落地代码以 §7.6-C 为准**（多了 `rewind()` 与淡出期间的推进冻结）。

⚠️ `capture`（水面反射缓存）**不在 walker 里**，是 `walk.js:32` 的局部变量 ⇒ walker 只回调 `onRewind?.()`，
由 `walk.js` 接成 `() => capture?.invalidate()`，别在 walker 里直接摸 `capture`。

⛔ **不能硬跳**：起点与终点隔着整条路线，硬切就是瞬移。
⛔ **不要复用 `jumpToSection(0)`**：它内部先 `touchWalk.stop()` 再 `stopTour()`（`walker.js:153-158`），会把巡航自己关掉。
✅ 在 walker 内部新增 `rewind()`（只做 `place(0)` + 归零 `station/offset`），`touring` 保持不变。

两个副作用已经有人兜：

- **流式重建**：传送会让 `world.update()` 走一次 revision 变更，`src/effects/runtime.js:52`（`prepare()` 里 `if(syncedRevision!==world.revision)sync();`）会自动 `sync()` 新地块。
- **音频**：App 内页面音频**已删除**（§8.2），循环传送不会爆音；即便将来恢复音频，`sound.js:56` 的 `jumped`（位移² > 4）也会触发 `mixer.silence()`。

淡入淡出用的 `#trail-fade` 是新增节点（`#stage` 内、`pointer-events:none`）。每帧只写一次 `opacity` 字符串、不读布局，开销可忽略；`wrap===0` 时写的是常量 `0.000`，浏览器不会再合成。

---

## 六、切歌 → 换天气

### 6.1 检测点

⛔ **不要**在 `tick()` 里比 `frame`：`AudioFrame` 没有 `songId`。
✅ 用 `onFrame(frame, ctx)` 的 `ctx.songId`（`VisualizerRenderer.kt:79-90` 明确写了"View 路径必须走这条"）。

```kotlin
override fun onFrame(frame: AudioFrame, ctx: RenderContext) {
    val id = ctx.songId ?: return
    if (id.isEmpty() || id == lastSongId) return
    val now = SystemClock.uptimeMillis()
    if (lastSongId != null && now - lastSongAt < 3000L) return   // 防抖
    if (lastSongId != null) setWeather(cursor.advance())         // 首曲不切
    lastSongId = id; lastSongAt = now
}

/** 自动推进与手动上下键共用这一个出口 ⇒ 游标天然一致（§6.2） */
private fun setWeather(key: String) {
    envLabel = LABELS[key] ?: envLabel
    evalJs("Qingcheng.setWeather('$key')")
}
```

- `songId` 为 `null`/空串 → 保持当前天气（同 `RainScene.kt:107` 的既有约定）。
- 防抖：同一 `songId` 在 3 s 内重复出现不重复切（部分播放器会重复回调）。
- 手动上下键也走 `setWeather(advance())`，**不要**另写一个只改天气不改游标的分支。

### 6.2 选档算法：顺序推进（裁决 ③）

固定轮转，**不做哈希**：

```kotlin
// WeatherCursor.kt 的完整实现见 §7.7；这里只列调用面
private val cursor = WeatherCursor(listOf("after", "clear", "fog", "rain"))

cursor.current()   // 当前档
cursor.advance()   // 推进一档并返回新 key
cursor.setTo(k)    // 手动对齐（非法 key 忽略）
```

- 进入效果 = `after`（雨后），**第一首歌不切**，之后每换一首走下一档：
  雨后 → 晴天 → 山雾 → 细雨 → 雨后 …
- 手动上下键**走同一个游标**（§6.4）⇒「手动切一档 + 下一首歌」不会跳档，也不会原地重复。
- 代价：App 重启后游标复位到 `after`。这是顺序推进换来的确定性，**接受**。

### 6.3 过场

- 复用页面既有天气渐变：4.5 s，`Gorge.smooth` 缓动，9 个字段同步插值（`weather.js:31-50`）。
- 渐变期间 `capture.invalidate()` 每 250 ms 一次（`weather.js:49`）—— 水面折射缓存必须刷，否则雨停后水面还是湿的。
- ⛔ **v1 不做**雾白遮罩/闪白过场：4.5 s 的颜色+雾变化已经足够"看得出换了"，加遮罩反而打断"走路"的连续性。
- 边界：若切歌发生在天气渐变中途，**从当前值继续插值**（`start={...values}` 已经这么做了），不跳回。

### 6.4 标签与上下键切换

- **电视 / App 内**：舞台把上下键路由到 `requestEnvSwitch()` → 渲染器 `cursor.advance()` → `evalJs("Qingcheng.setWeather(key)")`。
  ⚠️ **公开分支舞台现在没有这条路由**（`Key.DirectionUp/Down` 只处理 磁带 / 歌词舞台 / 千里江山）⇒ 必须按 §7.9-③ 补；
  页面自己**不监听**方向键（有宿主时）—— 遥控器焦点必须留给 Compose（否则返回键/切效果全失效）。
- **浏览器直开**（`attach` 从未被调用）：页面兜底监听 `ArrowUp` / `ArrowDown` → `weather.cycle()`（附录 A-1 末尾那 4 行）。
  一旦宿主 `attach` 过就立刻停用，避免和 Compose 抢键。
- 上下键**都前进一档**（`WeatherCursor` 是单向游标，4 档循环）；方向无差别 —— 要反向就得给游标加 `retreat()`，v1 不做。
- 手动与自动**共用一个游标**（§6.2）：手动切到 `fog`，下一首歌自动走 `rain`。
- `currentEnvLabel()` 返回 `'雨后'` / `'晴天'` / `'山雾'` / `'细雨'`。⚠️ **公开分支的舞台没有渲染这个标签的 UI**
  （`EnvLabelBadge` 只在私有覆盖层、且只对 `HIGHWAY` 显示）⇒ **v1 标签不进画面**；
  `currentEnvLabel()` 只作为 logcat / 验收探针（A6 / A14 用 `Qingcheng.envLabel()` 或 `VisualizerStage` 日志核对）。
  要在画面上显示，按 §7.9-④ 在舞台加一个 `Text`（可选，非 A15 验收项）。

---

## 七、改动清单

### 7.1 页面侧（8 处，全部在 `docs/mountain-climb/`）

| # | 文件 | 改动 | 风险 |
|---|---|---|---|
| ① | `src/platform/toy.js:14` | 跳过名单加 `appassets.androidplatform.net` | 低。只多一个 host 判断 |
| ② | `src/platform/host.js`（**新增**） | `window.Qingcheng` 桥接；对象**无条件创建**（version=1），无宿主时 `attach` 未调用、全部方法空转 | 低。纯新增文件 |
| ③ | `src/effects/spectrum.js`（**新增**） | `TrailNature.spectrum(ctx)`：吃 `setAudio` 的包，输出 `{speed, pitchBias, windGain, rainGain}` | 中。需要 `Gorge.smooth` / `clamp` |
| ④ | `src/effects/atmosphere/weather.js:24-30` | 把设 `goal` 的闭包抽成 `set(key)` / `cycle()` / `label()`，并 `return {values, update, set, cycle, label}` | 中。`weatherMenu` 的 UI 回调改为调 `set` |
| ⑤ | `src/player/walker.js:80-89` | `move(dt, follow, scenic, mod)` 增加第 4 参：`station += walkSpeed*mod.speed*dt`，俯仰加 `mod.pitchBias`；另导出 `setMode`（`tour` / `walk` / `idle` 三态）与 §5.6 的 `rewind()` + `onRewind` 回调 | 中。改签名，调用点三处：`walker.js:137`（`startTour`）、`walker.js:146`（`update` 的 touring 分支）、`touch-walk.js:173`（`path.move(dt,follow,mode==='tour')`，3 参 ⇒ `mod` 缺省 `null` ⇒ 玩具模式不受影响） |
| ⑥ | `src/app/walk.js:20-22` + `:86` + `:101`；`src/effects/runtime.js:25,27-29` | ①删掉音频 7 项（§7.6-音频）；②注入 `spectrum/weather/walker`；③渲染循环加 `Qingcheng.frame()`；④展演模式不建五件套、`ctx.audio` 换成空壳 | 低。`entry.js` 的 `#models` 分支不受影响 |
| ⑦ | `src/app/showcase.js`（**新增**）+ `index.html` 挂一行 `<script>` | 读 `location.search` 的 `?showcase=1` → `<body class="trail-showcase">` + `window.TrailShowcase=true`。必须在 `TrailNature.create()` 之前执行（§7.5） | 低。纯新增文件 |
| ⑧ | `src/ui/weather.js:4` | 取不到 `#stage .trail-walk-actions` 时直接 `return`（展演模式没有操作栏） | 低。漏了启动即白屏 |

⛔ 模块加载顺序有依赖（`modules.js` 的 `scripts` 数组），新文件必须排在 `src/effects/runtime.js` 之前，
否则 `TrailNature.spectrum` 未定义 ⇒ 页面白屏。**建议挂在 `src/effects/batch.js` 之后**（同属 effects 层）。

### 7.2 应用侧（9 个文件，含 1 个单测 + 舞台 + 覆盖层工厂；⑪ 是两份）

| # | 文件 | 改动 |
|---|---|---|
| ⑨ | `app/src/main/java/com/nasmusic/tv/data/model/AppSettings.kt` | 枚举**末尾**（`FOREST_CABIN(...)` 之后、`;` 之前）加 `QINGCHENG_TRAIL(R.string.visualizer_theme_qingcheng, "雨后青城山", Tier.ULTRA, "60", needsParticleBudget = false)`。⚠️ **不是**接在 `RAIN_ON_GLASS` 之后 —— E59 `FOREST_CABIN` 已经占在 `"59"` 上，现在 `RAIN_ON_GLASS` 后面紧跟的就是它 |
| ⑩ | `app/src/main/res/values/strings.xml` + `values-en/strings.xml` | `visualizer_theme_qingcheng` |
| ⑪ | `.../visualizer/VisualizerRendererFactory.kt` **＋ 覆盖层同名那份** `app/src/e51-overlay/ovl/app/src/main/java/com/nasmusic/tv/visualizer/VisualizerRendererFactory.kt` | `when (theme)` 里**最后一个分支**（`FOREST_CABIN -> ForestCabinRenderer(context)`）之后加 `QINGCHENG_TRAIL -> QingchengTrailRenderer(context)`（单行；记得给上一行补逗号、补 import）。⛔ **两份都要加**：`lofi.city=true` 时覆盖层那份**遮蔽**仓库那份，漏了就 `when` 不穷尽 ⇒ **本机编译失败、CI 却能过**（`sync_private_overlay.py` 头部警告的正是这种分叉；main 工厂 `ECO_GLOBE` 注释也写了这条）。实测两份现在**只差 `:151` 一行注释**，且都已含 `FOREST_CABIN` ⇒ 照 E59 先例（`ForestCabinThemeWiringTest.主工厂与覆盖层工厂都有分支`）同步 |
| ⑫ | `.../visualizer/qingcheng/QingchengTrailRenderer.kt`（**新增**） | 仿 `EcoGlobeRenderer`：WebView + 虚拟资产域 + 100 ms tick + `onFrame` |
| ⑬ | `app/src/main/assets/qingcheng/**`（**新增**） | `docs/mountain-climb/` 的拷贝（**排除** `_source/`、`README.md`） |
| ⑭ | `docs/visualizer-effects-list.md` | ✅ **第四轮实测**：该文档**已经是 33 套**（`:7` `共 33 个效果`、BASIC 9 / **ADV 21** / ULTRA 3，且 **E58 在 `:53`、E59 在 `:54`**）⇒ 落地只需**给 ULTRA 段加 E60 一行**：总数 `33 → 34`、ULTRA `3 → 4`、**BASIC / ADV 不动**（E60 是 ULTRA，不进 ADV 段）。「门控的三个特殊项」`:128`「其余 **30** 套恒在列表里」按 34 重算（34 − 照片墙 − E51 − E52 ⇒ **31 套恒在**）。⚠️ 顺带修该文件**自身的旧口径矛盾**：`:59`「公开版可选 = 29 套」与 `:64`「公开版可选 = 31 套（= 33 − E51 − E52）」冲突、`:60`「31 套 / ADV 19 套」与 `:11`/`:30`「ADV 21 套」冲突（E58/E59 入仓时只更新了表头与行，没更新注）|
| ⑮ | `app/src/test/java/com/nasmusic/tv/data/model/VisualizerThemeTest.kt`（**漏掉则门禁必红**） | 7 处硬编码断言各 +1 —— ✅ **第四轮按当前源码逐行实测**（E59 已入仓；括号即测试里的行号）：`:82 entries.size` **33 → 34**；`:93 selectable.size` **30 → 31**；`:94 selectable.distinct().size` **30 → 31**；`:126 off.size` **29 → 30**；`:127 on.size` **30 → 31**；`:137 labels.distinct().size` **33 → 34**；`:145 names.distinct().size` **33 → 34**。三处 `lofiInList + highwayInList + arcadeInList` 开关补项**保持不动**。（⚠️ 第三轮写的 off **28**、on **29**、labels **32**、names **32** 是 **E59 入仓前**的旧值，照抄必红 —— 附录 G-2）|
| ⑯ | `app/src/main/java/com/nasmusic/tv/ui/components/VisualizerStage.kt` | **补舞台接线（§7.9）**：View 型 `onFrame` 推送 + `renderCtx.songId` 同步 + 上下键 → `requestEnvSwitch()`（可选：`renderFps()` 优先 / env 标签）。⚠️ 公开分支**必须改**；本机带 E51 的构建被覆盖层遮蔽（§7.9 末）。✅ 第四轮实测插入点：`photoWall?.onFrame(frame())` 在 **:303**、`key(active) {` 在 **:611**、`Key.DirectionUp` / `Key.DirectionDown` 在 **:469** / **:484** |

> **公开效果**（裁决 ⑤）：⛔ **不设** `qingcheng.enabled` 这类编译期开关 —— 效果随包发布、直接进选择器。
> 内容来源见 §10 注：**公开代码、无授权限制**，因此不需要分发开关或水印。
>
> 档位选 **ULTRA + `needsParticleBudget = false`**：
> - **ULTRA** —— 与 E41 / E54 完全一致（同为 WebView 型）。⛔ 不要再论证「三档全可选」：
>   WebView 在电视上只画首帧（§2.4），把它放进 LOW/MEDIUM 只会让用户选到一个必黑的效果。
> - **`needsParticleBudget = false`** —— 本效果一个粒子都不画（粒子数是页面自己的 `profiles[].particles`）。
>   ⚠️ 若日后 Kotlin 侧真的读 `ctx.quality.maxParticles` 去限制页面粒子，必须同步改成 `true`（语义诚实）。
>   ⚠️ 注：`ParticleBudgetGateTest` 只扫 `visualizer/renderers/` 与 `visualizer/photo/`，新类在 `visualizer/qingcheng/` ⇒ **不在扫描范围内**，不会自动对撞；别指望门禁帮你抓这个错（2026-12-18 复核）。

### 7.3 资源落位

```
app/src/main/assets/qingcheng/
├── index.html            ← 入口（已是本地化版本，无强制跳转）
├── config/               ← process.json / process-offline.js / toy.json
├── src/  styles/  vendor/  assets/   ← 共 92 个资源（音频 7 项已删，§8.2）
```

- ⛔ **不要**带 `_source/`（含 B 站壳页与原始入口，纯参考物）与 `README.md`。
- ⛔ **不要**用 `file://` 加载：`shouldInterceptRequest` 只服务虚拟域；`file://` 还会触发 Android 的
  `setAllowFileAccess` 安全告警。
- 入口路径 `$ASSET_BASE/qingcheng/index.html`，与 E41/E54 同一套 `shouldInterceptRequest` 实现（可抽公共基类，
  但**v1 先各写各的**，避免动到 E41 已验收的代码 —— 见 `EcoGlobeRenderer.kt:41-46` 的同类取舍）。

### 7.4 渲染器实现细则（照抄 E54，逐条可对账）

⛔ 以下 15 条**照抄**，不要"顺手优化"。行号全部指向 `app/src/main/java/com/nasmusic/tv/visualizer/renderers/EcoGlobeRenderer.kt`。

| # | 要点 | E54 行号 | E60 的落法 |
|---|---|---|---|
| 1 | `internal class XxxRenderer(context) : VisualizerRenderer` | 58-65 | `QingchengTrailRenderer` |
| 2 | `isViewBased = true`；`draw` 空实现 | 62-65 | 同 |
| 3 | `TICK_MS=100` / `EMA_ALPHA=0.35` / `FPS_POLL_MS=500` | 68-74 | 同 |
| 4 | WebView：黑底、`javaScriptEnabled`、`allowFileAccess=false`、`LOAD_NO_CACHE` | 107-114 | 同 |
| 5 | **禁焦三件套** + `isClickable=false` | 115-121 | 同。⛔ 少了它遥控器方向键全被 WebView 吃掉，切效果/返回键失效 |
| 6 | `shouldInterceptRequest`：按 **host** 判定 → 前缀路由 → favicon 给空 body → **越界永不返回 null** | 126-162 | 前缀换成 `/qingcheng/` |
| 7 | `shouldOverrideUrlLoading` 拦截域外导航 | 169-177 | 同。⚠️ 与 §7.1-① 联动：页面里 `s1.hdslb.com` 的 SDK 兜底必须先关掉，否则这里每天刷 warn |
| 8 | `onPageFinished → pageReady` | 179-182 | 同，另加 `Qingcheng.ready()` 轮询（§4.3） |
| 9 | `onReceivedError` 留痕（favicon 例外） | 186-203 | 同。E60 的 83 个模块比 E54 更容易报错，这条是主要诊断线索 |
| 10 | WebChromeClient 转发 console，**ERROR 恒 `AppLog.e`** | 207-228 | 同 |
| 11 | `onViewDetached` ⛔ **不用** `wv.post`（C42：已 detach 的 view 会永久泄漏），改主线程 Handler | 272-282 | 同 |
| 12 | `destroyWebView` 幂等（摘父容器 + destroy） | 295-304 | 同 |
| 13 | `renderFps() = lastFps` | 312 | 同。⛔ 不覆写 = 徽章显示 59 fps 但画面很卡。⚠️ 公开分支舞台目前**不读** `renderFps()`（§2.2 舞台缺口）⇒ 覆写了也只是"准备好了"，徽章要真实还得按 §7.9-④ 加 6 行 |
| 14 | `tick` 用 try/finally 重排程（N10：一次异常就永久停摆） | 316-329 | 同 |
| 15 | `ema()` / `safeUnit()` NaN 免疫（C44：NaN 进 gson 会抛异常打死整条链） | 356-363 | 同 |

**两处必须偏离 E54**（照抄会坏）：

> ⚠️ 第四轮：§10.5 代码块（`:1069`）还多写了一行 `mediaPlaybackRequiresUserGesture = false` —— E54 / E41 / E59 **都没有**这条，
> 且 M1 已把页面音源删光（`<audio>` 也没有）⇒ **无必要**，建议删掉；要保留就得把本表改成「三处偏离」。

| 偏离 | E54 的做法 | E60 必须改成 | 原因 |
|---|---|---|---|
| DOM Storage | `domStorageEnabled = false`（:113） | **`true`** | 页面有 **10+ 处** `localStorage`：画质档（`src/app/quality.js:54` 读 / `:63` 写，key 在 `:25`）、竖屏偏好（`src/app/entry.js:13` / `:69`，`orientationKey` 在 `:6`）、特效设置（`src/ui/effects-settings.js:40/81`）、帧率勾选（`src/ui/fps-display.js:54/60`）、拾景进度（`src/ui/trail-journal.js:201/237`）。⚠️ 第四轮订正：**这些调用全在 `try/catch` 里 ⇒ 关掉不会崩、不会白屏**，真实代价是「画质档 / 竖屏偏好 / 拾景进度每次进效果都复位」—— 理由仍然成立，但别写成抛异常 |
| 首帧兜底 | 无（黑屏就算了） | **加**：占位层（黑底 + `正在准备山路…`，⚠️ 不是图片封面）从 `createView` 起就盖在 WebView 上，`Qingcheng.ready()` 首次 `true` 才 `GONE`；3 s 仍未撤 ⇒ `AppLog.w` 告警（§7.7 `onPageFinished`） | 页面在旧 WebView 上是**空白**而不是黑屏，用户会以为 App 挂了；E54 的黑屏至少还能看出"是个效果" |

### 7.5 展演模式：零交互（裁决 ④）

宿主用 **`?showcase=1`** 打开页面 ⇒ 页面切到"展演模式"。**同一份资源、两种形态**：

| | 玩具模式（双击直开） | 展演模式（`?showcase=1`） |
|---|---|---|
| 巡航 | 手动点「自动游览」 | **进入即自动巡航** |
| 点击 / 长按 / 拖拽 / 摇杆 | 有效（原版玩法） | ⛔ 全部无效 |
| 上下键 | 有效 | 有效 —— **唯一允许的操作**（§6.4） |
| 拾景册 | 有 | ⛔ 不创建 |
| 右下操作栏 / 设置 / 画质 / 竖屏按钮 | 有 | **不显示** —— 它们仍会建进 `#tools`（`entry.js` 的竖屏按钮、`quality.js` 的 `#trail-quality`），由 `body.trail-showcase #tools{display:none}` 整体隐藏（⛔ 不用逐个删 DOM） |
| 长按提示、准星、摇杆 | 有 | **不显示** —— vendor 的 `.first-person-overlay` 子节点（`pad` / `crosshair` / `help`）照建，由 `.touring` 规则 + §7.5 的 CSS 隐藏 |

**要停用的五组东西**（都在 `TrailNature.create` 里组装，`src/effects/runtime.js:27-28`）：

| 模块 | 位置 | 为什么必须停 |
|---|---|---|
| `trailJournal` | `runtime.js:27` | 就是「拾景」按钮本体 |
| `mountainLetters` | `:27` | 会弹「轻触木牌，读一封山信」——在教用户去点 |
| `creekLeaf` | `:27` | 「轻点溪面，放一叶随水」同上 |
| `trailGuide` | `:28` | 引导提示文字同上 |
| `trailMoments` | `:28` | 触摸交互点，同上 |

做法：`const showcase = window.TrailShowcase === true;` 时**不创建**这五个，
并把 `prepare()` 里的三处调用改成可选链（`runtime.js:58-60` → `letters?.update(t)` 等）。
⛔ **不要"创建了但隐藏"** —— 它们会继续跑 `update()` 并在屏幕角落弹提示，等于白做。

**CSS 收口**（`styles/walk.css` 追加，比逐个删 DOM 更稳）：

```css
body.trail-showcase #tools,
body.trail-showcase .trail-walk-actions,
body.trail-showcase #trail-journal,
body.trail-showcase .first-person-pad,
body.trail-showcase .first-person-crosshair,
body.trail-showcase .first-person-help,
body.trail-showcase #trail-walk-hint,
body.trail-showcase.touring #stage::after { display:none !important; }
```

> `.first-person-help` 是**额外兜底**：`.touring .first-person-help{display:none}`（`styles/walk.css:71`）本来够用，
> 但 `walk.css:73` 那条 `.controls-used #view.first-person-looking + .first-person-overlay .first-person-help{display:block}` 权重更高 ⇒
> 显式列进 `body.trail-showcase` 名单更稳。

最后一条是原版的「正在连走 · 轻触停止」提示（`styles/walk.css:72`）——
展演模式里"轻触停止"已经不成立，必须关掉。

**自动巡航怎么起**：`walk.js` 在 `TrailNature.create()` 之后调 `walker.startTour()`（与 §7.1-⑥ 注入引用同一处）。
⛔ 不要等用户点「自动游览」——那个按钮在展演模式下不存在。

**两个"不创建就崩"的地方**（必须先处理，否则启动即白屏）：

| 位置 | 现状 | 展演模式要改成 |
|---|---|---|
| `src/ui/weather.js:4` | `document.querySelector('#stage .trail-walk-actions')` 直接 `dock.append(...)` | 取不到 `dock` 就 **直接 return**（只保留 `set/cycle/label` 的导出） |
| `src/player/walker.js:141-142` | `document.addEventListener('pointerdown', stopTour, true)` / `keydown` 无条件注册 | 展演模式下**不注册**这两行 |

**巡航驱动**：展演模式下**不创建** `createTrailTouchWalk`（它只负责手势与操作栏 UI），
`update(dt)` 直接走 `mouseWalk.move(dt, 1, false, mod)`。
`createTrailAccess` 保留（它只是个隐藏的空壳，`walker.access` 还要往外传）。
这比"注册了事件再判断"彻底 —— 遥控器怎么按都不会落进页面。

**歌词与歌名**：由舞台叠加（`EffectFurniture` 默认 `lyricTopBar = true` + `songInfo = true`），
E60 **不覆写 `furniture`**。页面侧不再画左下角「拾景」按钮，两者不会打架（这正是删它的第二个理由）。

**上下键谁管**：展演模式下遥控器方向键由**舞台**接管 → `requestEnvSwitch()`（§6.4），
⚠️ 这条路由**在公开分支舞台上还不存在**，必须按 **§7.9-③** 补 `Key.DirectionUp/Down` 两个分支；
页面**不监听**方向键（有宿主时），否则会与 Compose 抢焦点。
只有玩具模式（双击直开、没有舞台 —— 判据是 `Qingcheng.attach` 从未被调用）才由页面自己听 `ArrowUp` / `ArrowDown`（附录 A-1 末尾）。

---

### 7.6 页面侧施工图（逐文件 before / after）

> 行号基于当前 `docs/mountain-climb/` 副本。改完**先双击 `index.html` 自测**（§9 A1–A3）再接宿主，
> 页面坏着去调宿主，排查成本翻倍。

#### `src/platform/toy.js:14` —— 虚拟资产域也要跳过 B 站 SDK

**before**
```js
if(location.protocol==='file:'||/^(localhost|127\.0\.0\.1|\[::1\])$/.test(location.hostname))return Promise.resolve(null);
```
**after**
```js
if(location.protocol==='file:'||/^(localhost|127\.0\.0\.1|\[::1\]|appassets\.androidplatform\.net)$/.test(location.hostname))return Promise.resolve(null);
```
⛔ 漏了这条，页面会真的去拉 `s1.hdslb.com/toy-sdk.js`（§7.4-⑦ 的 warn 就是它）。

#### `src/app/showcase.js`（新增）

```js
// 展演模式开关：?showcase=1
(() => {
  'use strict';
  const on = /(?:^|[?&])showcase=1(?:&|$)/.test(location.search);
  window.TrailShowcase = on;
  if (on) document.body.classList.add('trail-showcase');
})();
```
必须在 `TrailNature.create()` 之前执行 —— `index.html` 里挂在 `modules.js` 之后（§7.6-⑩）。

#### `src/platform/host.js`（新增）

完整代码见 **附录 A-1**。三个要点：

- 没有宿主时对象照样存在、但全部空转 ⇒ 双击直开的行为**不变**。
- `setAudio` 用 `seq` 丢乱序包（WebView 慢时会有迟到包）。
- `frame()` 同时承担"首帧已出"标记（`ready`），供宿主的 3 s 兜底用。
- `attach()` 被调用过 ⇒ `attached=true` ⇒ 页面**不再监听** `ArrowUp`/`ArrowDown`（方向键归 Compose）；只有从没 `attach` 过的浏览器直开才由页面自己切天气（§6.4）。

#### `src/effects/spectrum.js`（新增）

完整代码见 **附录 A-2**。三个要点：

- `TrailNature.spectrum(ctx)` 返回单例：`push(p)` 收宿主包，`update()` 就地算 `{speed,pitchBias,windGain,rainGain}`。
- 宿主失联 800 ms 后 `e` 衰减回 0.5（常速）—— ⛔ 不能停，否则用户以为卡死。
- **挂载位置**：`walk.js` 的 `loadLocalScripts([...])` 里、`'src/effects/runtime.js'` **之前**。

#### `src/effects/atmosphere/weather.js:20-30` —— 导出 set / cycle / label

**before**
```js
let start,goal='after',elapsed=duration,last=0,refresh=0;
TrailNature.weatherMenu(access,names,key=>{
  if(key===goal)return;
  goal=key;start={...values};elapsed=0;
  fromFog.copy(fog.color);fromLight.copy(sun.color);
  if(key==='after'){toFog.copy(baseFog);toLight.copy(baseLight);}
  else{toFog.setHex(presets[key].tint);toLight.setHex(presets[key].light);}
});
```
**after**
```js
const ORDER=['after','clear','fog','rain'];
let start,goal='after',elapsed=duration,last=0,refresh=0;
function set(key){
  if(!Object.prototype.hasOwnProperty.call(presets,key)||key===goal)return;
  goal=key;start={...values};elapsed=0;
  fromFog.copy(fog.color);fromLight.copy(sun.color);
  if(key==='after'){toFog.copy(baseFog);toLight.copy(baseLight);}
  else{toFog.setHex(presets[key].tint);toLight.setHex(presets[key].light);}
}
function cycle(){set(ORDER[(ORDER.indexOf(goal)+1)%ORDER.length]);}
function label(){return names[goal];}
TrailNature.weatherMenu(access,names,set);
```
并把结尾的 `return {values,update};` 改成：
```js
return {values,update,set,cycle,label};
```
⚠️ `set` 里那句 `key===goal` 是**幂等保护**：宿主每 500 ms 轮询可能重复下发同一档，不能重置渐变。

#### `src/ui/weather.js:4` —— 没有操作栏就不建菜单

**before**
```js
const dock=document.querySelector('#stage .trail-walk-actions');
const toggle=document.createElement('button'),options=document.createElement('div');
```
**after**
```js
const dock=document.querySelector('#stage .trail-walk-actions');
if(!dock)return;            // 展演模式：没有操作栏 ⇒ 不建菜单（§7.5）
const toggle=document.createElement('button'),options=document.createElement('div');
```
⛔ 少了这行，展演模式启动即 `TypeError: Cannot read properties of null (reading 'append')` ⇒ 白屏。

#### `src/effects/runtime.js:27-29` —— 展演模式不建五件套 + 暴露 spectrum

**before**
```js
const book=N.trailJournal(ctx),letters=N.mountainLetters(ctx,root,book),drift=N.creekLeaf(ctx,book);
const guide=N.trailGuide(ctx,book,drift),moments=N.trailMoments(ctx,root,book);
world.interact=point=>!document.body.classList.contains('journal-open')&&
  (moments.touch(point)||letters.read(point)||drift.release(point));
```
**after**
```js
const showcase=window.TrailShowcase===true;
const book=showcase?null:N.trailJournal(ctx);
const letters=showcase?null:N.mountainLetters(ctx,root,book);
const drift=showcase?null:N.creekLeaf(ctx,book);
const guide=showcase?null:N.trailGuide(ctx,book,drift);
const moments=showcase?null:N.trailMoments(ctx,root,book);
if(!showcase)world.interact=point=>!document.body.classList.contains('journal-open')&&
  (moments.touch(point)||letters.read(point)||drift.release(point));
const spectrum=N.spectrum(ctx);
```
另外四处必须同步加 `?.`（否则 null 直接崩）：

| 位置 | before | after |
|---|---|---|
| `prepare()` 58-60 | `letters.update(t); moments.update(t); guide.update(t,letters.near(),moments.near());` | `letters?.update(t); moments?.update(t); guide?.update(t,letters?.near(),moments?.near());` |
| `draw()` 78 | `drift.draw(t);` | `drift?.draw(t);` |
| `dispose()` 92 | `letters.dispose();moments.dispose();book.dispose();` | `letters?.dispose();moments?.dispose();book?.dispose();` |
| 结尾 return（101） | `return {prepare,draw};` | `return {prepare,draw,spectrum,weather};` |

⛔ **不要"创建了但隐藏"**：这五个模块会继续 `update()` 并在屏幕角落弹「轻触木牌…」，等于白做（§7.5）。

#### 音频：整段删除（裁决 ⑥）

效果只做视觉、音乐由 App 播放 ⇒ **7 个音频文件直接从副本删掉**，不留开关、不留条件分支。

**1. 删文件**

```bash
cd docs/mountain-climb
rm -rf src/audio assets/footsteps.js
```
`src/audio/` 6 个（`sound` / `mixer` / `forest` / `stride` / `instruments` / `score`）+ `assets/footsteps.js`（base64 脚步录音）。

**2. `src/app/walk.js:20-22` —— 加载列表少 3 行**

```js
// before（数组最后三行）
      'src/audio/spatial/mixer.js','src/audio/ambient/forest.js',
      'src/audio/music/instruments.js','src/audio/music/score.js',
      'assets/footsteps.js','src/audio/footsteps/stride.js','src/audio/sound.js','src/effects/runtime.js'
    ]);
// after
      'src/effects/runtime.js'
    ]);
```

**3. `src/effects/runtime.js:25` —— 留一个空壳（不是音频）**

```js
// before
ctx.audio=N.sound(ctx,status);
// after
// 音频已删（§8.2）；下面三处仍会调用，用空壳顶住，不是音频实现
ctx.audio={update(){},drop(){},chime(){},dispose(){}};
```

⛔ **不能**把这行整个删掉。`ctx.audio` 有 3 处外部调用：
`rain/showers.js:35`（雨滴落物，**每帧跑**）、`creek-leaf.js:66`（放叶）、`trail-moments.js:133`（风铃）。
少了它，下雨时 `audio.drop` 每帧抛 `TypeError`，整个渲染循环会挂。

**4. `src/app/showcase.js` —— 不再需要 `TrailNoAudio`**

```js
  window.TrailShowcase = on;
  if (on) document.body.classList.add('trail-showcase');
  // 音频已物理删除，不需要额外开关
```

**5. 玩具模式会变静音（已知代价）**

`docs/mountain-climb/` 与打包副本是**同一份**，删了就没有声音 —— 双击直开是"静音漫步"。
要听声音只能从源站重抓：
`https://www.bilibilitoy.com/toy/mountain_climb/64537919239168-v101783/src/audio/…`。

⛔ `assets/trail-lettering.js` **不是音频**（是题字字形数据），别跟着删 —— 它占压缩总量的 51%。

#### `src/player/walker.js` —— 速度/俯仰调制、循环、setMode

七处锚点，逐个改。

**A. `move` 签名与步速（原 80-82 行）**
```js
// before
move(dt,follow=1,scenic=false){
  station+=walkSpeed*dt;
  if(touring)station=Math.min(station,260);
  offset*=Math.exp(-7*dt);
// after
move(dt,follow=1,scenic=false,mod=null){
  station+=walkSpeed*(mod?mod.speed:1)*dt;
  offset*=Math.exp(-7*dt);
```
`Math.min(station,260)` 删掉 —— 到头交给 wrap 处理（§5.6），留着会让 `station` 永远停在 260、`wrap` 触发后回不去。

**B. 俯仰偏置（原 116-117 行）**
```js
// before
camera.rotation.set(pitch+pitchStep,
  yaw+yawStep,0,'YXZ');
// after
camera.rotation.set(pitch+pitchStep+(mod?mod.pitchBias:0),
  yaw+yawStep,0,'YXZ');
```

**C. 新增块（放在 `startTour()` 之后、`update()` 之前）**
```js
const TOUR_END=260, WRAP_FADE=0.45;
let wrap=0, fade=0, onRewind=null, mod=null;
const fadeEl=document.createElement('div');
fadeEl.id='trail-fade';
canvas.after(fadeEl);              // 只压画面，不压 .first-person-overlay

function rewind(){
  place(0);
  station=0;offset=0;
  onRewind?.();                    // 水面反射缓存由 walk.js 接（§5.6）
}
function stepWrap(dt){
  if(wrap===1){
    fade=Math.min(1,fade+dt/WRAP_FADE);
    if(fade>=1){rewind();wrap=2;}
  }else if(wrap===2){
    fade=Math.max(0,fade-dt/WRAP_FADE);
    if(fade<=0)wrap=0;
  }
  fadeEl.style.opacity=fade.toFixed(3);
}
function setMode(mode){
  if(mode==='tour'){if(!touring)startTour();return;}
  stopTour();                      // 'walk' / 'idle' 都只停巡航（效果里没有手动行走）
}
```

⚠️ 三处配套，漏一个就出 Visual bug：
- **CSS**：`#trail-fade{…}` 要加进 `styles/walk.css`（原文在 §5.6）—— 不加则没有淡入淡出，wrap 变成硬切。
- **`stopTour()` 里补一句** `wrap=0;fade=0;fadeEl.style.opacity='0';` —— 中途 `setMode('idle')` 会把半透明淡出层留在画面上。
- **`controls.setEnabled(false)`** 见下面 F 块 —— 否则 vendor 自己的 `pointerdown` 仍会拖拽转视角（§7.5 A13 不过）。

**D. `update` 改写（原 145-151 行）**
```js
// before
if(touring){
  mouseWalk.move(Math.min(maxDelta,dt));
  if(station>=260)stopTour();
}else if(!touchWalk.update(Math.min(maxDelta,dt)))controls.update(dt);
// after
const step=Math.min(maxDelta,dt);
if(touring){
  if(wrap===0)mouseWalk.move(step,1,false,mod);   // 淡出/淡入期间冻结（否则 station 会越过 260）
  if(station>=TOUR_END&&wrap===0)wrap=1;
  stepWrap(step);
}else if(!touchWalk.update(step))controls.update(dt);
```

**E. `stopTour` 注册（原 141-142 行）**
```js
// before
document.addEventListener('pointerdown',stopTour,true);
document.addEventListener('keydown',stopTour,true);
// after
if(!window.TrailShowcase){
  document.addEventListener('pointerdown',stopTour,true);
  document.addEventListener('keydown',stopTour,true);
}
```

**F. `touchWalk` 空对象（原 124 行；`controls` 在 121-122、`access` 在 123）**
```js
// before
const touchWalk=createTrailTouchWalk(canvas,controls,mouseWalk,access,point=>world.interact?.(point));
// after
const touchWalk=window.TrailShowcase
  ?{stop(){},interact(){return false},update(){return false}}
  :createTrailTouchWalk(canvas,controls,mouseWalk,access,point=>world.interact?.(point));
if(window.TrailShowcase)controls.setEnabled(false);   // ⛔ vendor 的 pointerdown 仍会拖拽转视角
```
用空对象而不是 `null`，是因为 `touchWalk.stop()/update()` 在 `startTour`、`jumpToSection`、`update` 里都有调用点 —— 逐个判空会漏。

**G. `return`（原 159 行）**
```js
return {controls,access,floor,update,currentSection,jumpToSection,startTour,
  setMode,rewind,setMod(m){mod=m;},setOnRewind(fn){onRewind=fn;}};
```

#### `src/app/walk.js` —— 注入引用、帧计数、自动起巡航

**a. 模块数组（原 22 行）**：在 `'src/effects/runtime.js'` 之前插一行
```js
'src/effects/spectrum.js',
```

**b. `TrailNature.create(...)` 之后（原 86 行）**
```js
const nature=TrailNature.create({T,scene,world,camera,prefs,capture,access:walker.access});
walker.setMod(nature.spectrum);          // 同一对象引用，每帧就地更新
walker.setOnRewind(()=>capture?.invalidate());
window.Qingcheng?.attach({audio:nature.spectrum,weather:nature.weather,walker});
if(window.TrailShowcase)walker.startTour();
```

**c. 渲染循环（原 101 行 `walker.update(dt);` 之前）**
```js
window.Qingcheng?.frame(timestamp);       // fps 计数 + 首帧标记（§4.3）
nature.spectrum.update();                 // 先算频谱，再推进相机（否则差一帧）
walker.update(dt);
```

**d. 画质起手（原 39 行 `const prefs=TrailQuality.read();` 之后）** —— 展演模式起手 `high`（§8.1）
```js
const prefs=TrailQuality.read();
if(window.TrailShowcase)prefs.quality='high';   // ⛔ 只改 quality，别动 mode（'auto' 才保留自适应降档）
```

#### `index.html` —— 两个 `<script>`

在 `<script src="src/app/modules.js"></script>` 之后插两行：
```html
<script src="src/app/showcase.js"></script>
<script src="src/platform/host.js"></script>
```
顺序硬要求：`showcase.js` 必须在 `entry.js` 之前（它决定 `window.TrailShowcase`），
`host.js` 必须在 `walk.js` 跑起来之前（否则 `Qingcheng.attach` 无处可调）。

#### ⑪ 页面侧完工自检

```bash
cd docs/mountain-climb
# ⚠️ node --check 只检查第一个文件，其余当参数忽略 ⇒ 必须逐个查
for f in src/app/showcase.js src/platform/host.js src/effects/spectrum.js \
  src/effects/runtime.js src/player/walker.js src/app/walk.js; do node --check "$f" || exit 1; done
```
然后**双击 `index.html`**：应 3 s 内出画、自动开始走、页面里没有任何按钮（A1 / A13 / A15）。
再手动加 `?showcase=1` 打开，确认行为一致 —— 展演模式不依赖宿主。

### 7.7 宿主施工图（Kotlin）

#### `AppSettings.kt` —— 枚举项

接在 **`FOREST_CABIN(...)`（E59，枚举当前最后一个成员）之后**、枚举结尾的 `;` 之前 ——
⚠️ 不是接在 `RAIN_ON_GLASS` 之后（它后面紧跟的就是 E59）：

```kotlin
    /**
     * E60「雨后青城山」：B 站 Toy 山路的 WebView 移植（频谱驱动巡航 + 切歌换天气）。
     * 方案：`docs/e60-qingcheng-trail-plan.md`
     *
     * ⛔ 电视端不可用：WebView = Chrome 39 解析不了 `?.`/`??`，且被 Compose 承载时只画首帧
     * （`docs/technical-overview.md` §10.215）—— 与 E41/E54 同病，按所有者 2026-12-18 裁决
     * **不额外兼容**。
     */
    QINGCHENG_TRAIL(R.string.visualizer_theme_qingcheng, "雨后青城山", Tier.ULTRA, "60", needsParticleBudget = false),
```

#### `strings.xml`

```xml
<!-- values/strings.xml -->
<string name="visualizer_theme_qingcheng">雨后青城山</string>
<!-- values-en/strings.xml -->
<string name="visualizer_theme_qingcheng">Qingcheng Trail</string>
```

#### `VisualizerRendererFactory.kt`

`when (theme)` 里 **`FOREST_CABIN` 那行之后**加一条（记得给 `FOREST_CABIN` 那行补逗号，并 `import com.nasmusic.tv.visualizer.qingcheng.QingchengTrailRenderer`）：

```kotlin
        // E60「雨后青城山」：WebView 型（虚拟资产域 + 100 ms 音频桥），⛔ 无编译期开关。
        VisualizerTheme.QINGCHENG_TRAIL -> QingchengTrailRenderer(context)
```

⛔ 必须是**单行** `-> QingchengTrailRenderer(context)`：`ParticleBudgetGateTest` 按字面形态扫工厂映射。

#### `visualizer/qingcheng/` 两个新文件

**`WeatherCursor.kt`**（纯逻辑，可 JVM 单测，见附录 C）：

```kotlin
package com.nasmusic.tv.visualizer.qingcheng

/** 天气顺序推进游标：自动换歌与手动上下键共用同一个实例（§6.2）。 */
internal class WeatherCursor(private val keys: List<String>) {
    var index: Int = 0
        private set

    fun current(): String = keys[index]

    /** 推进一档并返回新键；越界回卷。 */
    fun advance(): String {
        index = (index + 1) % keys.size
        return keys[index]
    }

    /** 手动指定（页面回报后对齐用）；非法键忽略。 */
    fun setTo(key: String) {
        val i = keys.indexOf(key)
        if (i >= 0) index = i
    }
}
```

**`QingchengTrailRenderer.kt`** —— 字段与常量（方法体见下）。需要的 import：
`android.annotation.SuppressLint` / `android.content.Context` / `android.graphics.Color` / `android.net.Uri` /
`android.os.Build` / `android.os.Handler` / `android.os.Looper` / `android.os.SystemClock` / `android.view.Gravity` / `android.view.View` /
`android.view.ViewGroup` / `android.webkit.*` / `android.widget.FrameLayout` / `android.widget.TextView` /
`androidx.annotation.RequiresApi` / `androidx.compose.ui.graphics.drawscope.DrawScope` / `com.google.gson.Gson` / `com.nasmusic.tv.NasMusicApp` /
`com.nasmusic.tv.data.model.VisualizerTheme` / `com.nasmusic.tv.util.AppLog` /
`com.nasmusic.tv.visualizer.AudioFrame` / `RenderContext` / `VisualizerRenderer`

```kotlin
package com.nasmusic.tv.visualizer.qingcheng

internal class QingchengTrailRenderer(context: Context) : VisualizerRenderer {
    override val theme = VisualizerTheme.QINGCHENG_TRAIL
    override val isViewBased get() = true
    override fun DrawScope.draw(frame: AudioFrame, ctx: RenderContext) {}

    private val appContext = context.applicationContext
    private val gson = Gson()
    private val handler = Handler(Looper.getMainLooper())
    private val cursor = WeatherCursor(KEYS)

    private var webView: WebView? = null
    private var root: View? = null            // createView 返回的外层 FrameLayout（封面叠在上面）
    private var cover: View? = null
    private var attached = false
    private var documentReady = false
    private var firstFrame = false
    private var apiVersion = 0                // 页面 Qingcheng.version（§4.4 握手）
    private var versionWarned = false
    private var lastSongId: String? = null
    private var lastSongAt = 0L

    @Volatile private var lastFps = 0f
    private var lastPollMs = 0L
    private var envLabel = "雨后"

    private var eEnergy = 0f; private var eBass = 0f; private var eMid = 0f
    private var eTreble = 0f; private var eBeat = 0f; private var eBpm = 0f
    private var ePulse = 0f
    private var seq = 0                       // 音频包序号（单调递增；页面靠它丢乱序包）
    private var lastBars = IntArray(16)

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!attached || webView == null) return
            try { tick() } catch (e: Exception) { AppLog.e(TAG, "tick failed", e) }
            finally { if (attached) handler.postDelayed(this, TICK_MS) }
        }
    }

    companion object {
        private const val TAG = "Qingcheng"
        private const val TICK_MS = 100L
        private const val EMA_ALPHA = 0.35f
        private const val POLL_MS = 500L
        private const val READY_TIMEOUT_MS = 3000L
        private const val ASSET_HOST = "appassets.androidplatform.net"
        private const val ASSET_BASE = "https://appassets.androidplatform.net"
        private val KEYS = listOf("after", "clear", "fog", "rain")
        private val LABELS = mapOf("after" to "雨后", "clear" to "晴天", "fog" to "山雾", "rain" to "细雨")
    }
}
```

⛔ `KEYS` 必须放在 `companion object` 里且 `cursor` 是实例字段 —— companion 先于实例初始化，安全。
⛔ 不要给 `draw` 加任何实现：View 旁路下它永不被调用（`VisualizerRenderer.kt:35`）。

**`createView` —— WebView + 占位层（黑底 + 文字；`ready()` 撤，3 s 未撤打告警）**

```kotlin
    @SuppressLint("SetJavaScriptEnabled")
    override fun createView(context: Context): View {
        val placeholder = TextView(context).apply {
            text = "正在准备山路…"
            gravity = Gravity.CENTER
            setTextColor(0xFFE8E2D0.toInt())
            setBackgroundColor(Color.BLACK)
        }
        val frame = FrameLayout(context).apply { setBackgroundColor(Color.BLACK) }

        val wv = WebView(context).apply {
            setBackgroundColor(Color.BLACK)
            settings.apply {
                javaScriptEnabled = true
                allowFileAccess = false
                domStorageEnabled = true                 // ⚠️ 唯一偏离 E54（§7.4）
                cacheMode = WebSettings.LOAD_NO_CACHE
                mediaPlaybackRequiresUserGesture = false
            }
            // 禁焦三件套 + 不可点（E54:115-121）
            isFocusable = false
            isFocusableInTouchMode = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            isClickable = false
            isLongClickable = false

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?, req: WebResourceRequest?
                ): WebResourceResponse? {
                    val url = req?.url?.toString() ?: return null
                    if (Uri.parse(url).host != ASSET_HOST) return null
                    val path = Uri.parse(url).path ?: "/"
                    if (path == "/favicon.ico" || path.endsWith("/favicon.ico"))
                        return emptyBody("image/x-icon")
                    if (!path.startsWith("/qingcheng/")) return emptyBody("text/plain")
                    val name = path.removePrefix("/qingcheng/")
                    return try {
                        WebResourceResponse(
                            mimeOf(name), "UTF-8", appContext.assets.open("qingcheng/$name")
                        )
                    } catch (e: Exception) {
                        AppLog.e(TAG, "asset not found: $name", e)
                        emptyBody("text/plain")          // ⛔ 永不返回 null
                    }
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?, req: WebResourceRequest?
                ): Boolean {
                    val u = req?.url ?: return true
                    if (u.host == ASSET_HOST) return false
                    AppLog.w(TAG, "blocked outbound: ${u.scheme}://${u.host}${u.path}")
                    return true
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    documentReady = true
                    handler.postDelayed({
                        if (!firstFrame) AppLog.w(TAG, "first frame >3s (ready timeout)")
                    }, READY_TIMEOUT_MS)
                }

                @RequiresApi(Build.VERSION_CODES.M)      // minSdk 22 ⇒ 必须标注（同 E54:185）
                override fun onReceivedError(
                    view: WebView?, req: WebResourceRequest?, err: WebResourceError?
                ) {
                    val u = req?.url?.toString() ?: ""
                    if (u.endsWith("/favicon.ico")) return
                    AppLog.e(TAG, "page/resource error ${err?.errorCode} ${err?.description} $u")
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                    val t = "JS[${m.messageLevel()}] ${m.message()} @${m.sourceId()}:${m.lineNumber()}"
                    if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) AppLog.e(TAG, t)
                    else AppLog.i(TAG, t)
                    return true
                }
            }
            loadUrl("$ASSET_BASE/qingcheng/index.html?showcase=1")
        }

        val match = FrameLayout.LayoutParams.MATCH_PARENT
        frame.addView(wv, FrameLayout.LayoutParams(match, match))
        frame.addView(placeholder, FrameLayout.LayoutParams(match, match))
        webView = wv
        cover = placeholder
        root = frame
        return frame
    }

    private fun mimeOf(name: String): String = when {
        name.endsWith(".html") -> "text/html"
        name.endsWith(".js") -> "application/javascript"
        name.endsWith(".css") -> "text/css"
        name.endsWith(".json") -> "application/json"
        name.endsWith(".png") -> "image/png"
        name.endsWith(".jpg") || name.endsWith(".jpeg") -> "image/jpeg"
        name.endsWith(".svg") -> "image/svg+xml"
        name.endsWith(".woff2") -> "font/woff2"
        name.endsWith(".mp3") -> "audio/mpeg"
        else -> "application/octet-stream"
    }

    private fun emptyBody(mime: String) = WebResourceResponse(
        mime, "UTF-8", java.io.ByteArrayInputStream(ByteArray(0))
    )
```

⚠️ 返回的是 `FrameLayout` 而不是 `WebView`（封面要叠在上面）—— 与 E54 不同，但 `createView` 的契约只要求 `View`。
⛔ `destroyWebView` 里必须摘**外层 `FrameLayout` 的父**，不是 WebView 的父。

**生命周期（照抄 E54，含 C42 的销毁姿势）**

```kotlin
    override fun onViewAttached() {
        if (attached) return
        attached = true
        handler.postDelayed(tickRunnable, TICK_MS)
    }

    override fun onViewDetached() {
        attached = false
        handler.removeCallbacks(tickRunnable)
        val wv = webView; webView = null
        if (wv != null) handler.post { destroyWebView(wv) }   // ⛔ 不用 wv.post（C42）
    }

    override fun onExit() {
        attached = false
        handler.removeCallbacks(tickRunnable)
        val wv = webView; webView = null
        if (wv != null) handler.post { destroyWebView(wv) }
    }

    /** 幂等：摘掉外层 FrameLayout + destroy。⛔ wv 必须由调用方传进来 —— 字段 webView 已置空 */
    private fun destroyWebView(wv: WebView) {
        try { (root?.parent as? ViewGroup)?.removeView(root) } catch (_: Exception) {}
        try { wv.destroy() } catch (_: Exception) {}
        root = null; cover = null
    }

    override fun renderFps(): Float = lastFps
    override fun currentEnvLabel(): String = envLabel
```

⛔ `destroyWebView` 摘的是 **`root`（FrameLayout）**，不是 WebView —— 摘错会留下一个黑屏容器。
⛔ `onViewDetached` / `onExit` 都调一次，`destroyWebView` 必须幂等（`root=null` 之后再调是空操作）。

**100 ms tick：先音频、再轮询**

```kotlin
    private fun tick() {
        if (webView == null || !documentReady) return
        spectrumFrame()?.let { f ->
            eEnergy = ema(eEnergy, f.energy)
            eBass = ema(eBass, f.bass)
            eMid = ema(eMid, f.mid)
            eTreble = ema(eTreble, f.treble)
            ePulse = ema(ePulse, f.pulse)
            eBeat = if (f.beat) 1f else eBeat * 0.80f
            eBpm = if (f.bpm.isFinite()) f.bpm.coerceIn(0f, 240f) else 0f
            for (i in 0 until 16) {
                var s = 0f
                for (k in 0 until 4) s += safeUnit(f.spectrum[i * 4 + k])
                lastBars[i] = ((s / 4f) * 255f).toInt()
            }
            sendAudio()
        }
        poll()
    }

    private fun spectrumFrame(): AudioFrame? = try {
        (appContext as NasMusicApp).playerManager.spectrumRepository.frame
    } catch (t: Throwable) { null }

    private fun sendAudio() {
        if (apiVersion != 1) return              // §4.4 握手没过 ⇒ 不推音频（旧资源 / 脚本没起来）
        val p = mapOf(
            "energy" to safeUnit(eEnergy), "bass" to safeUnit(eBass),
            "mid" to safeUnit(eMid), "treble" to safeUnit(eTreble),
            "beat" to safeUnit(eBeat), "pulse" to safeUnit(ePulse),
            "bpm" to eBpm, "bars" to lastBars.toList(), "seq" to ++seq
        )
        evalJs("Qingcheng.setAudio(${gson.toJson(p)})")
    }

    /** C44：NaN/Inf 一旦进 gson 会抛异常打死整条 100 ms 链 */
    private fun ema(old: Float, v: Float): Float {
        val i = if (v.isFinite()) v else 0f
        val o = if (old.isFinite()) old else 0f
        return o + (i - o) * EMA_ALPHA
    }

    private fun safeUnit(v: Float) = if (v.isFinite()) v.coerceIn(0f, 1f) else 0f

    private fun evalJs(script: String) {
        try { webView?.evaluateJavascript(script, null) } catch (_: Throwable) {}
    }
```

⛔ `bars` 传 `IntArray.toList()`（0..255）：JSON 比 float 短，且页面 `bars[i]/255` 还原即可。
⛔ `seq` 必须是**单调递增**（页面靠它丢乱序包）；不要用 `SystemClock` 当 seq。

**切歌检测 + 轮询 + 常量表**

```kotlin
    override fun onFrame(frame: AudioFrame, ctx: RenderContext) {
        if (webView == null || !documentReady) return               // 页面还没就绪 ⇒ 不推进游标
        val id = ctx.songId ?: return
        if (id.isEmpty() || id == lastSongId) return
        val now = SystemClock.uptimeMillis()
        if (lastSongId != null && now - lastSongAt < 3000L) return   // 防抖：重复回调
        if (lastSongId != null) {                                    // 首曲不切
            val next = cursor.advance()
            envLabel = LABELS[next] ?: envLabel
            evalJs("Qingcheng.setWeather('$next')")
        }
        lastSongId = id
        lastSongAt = now
    }

    /** 上下键：与自动推进共用 cursor（§6.2 / §6.4）。⚠️ 舞台侧路由见 §7.9-③ */
    override fun requestEnvSwitch() {
        if (webView == null || !documentReady) return
        val next = cursor.advance()
        envLabel = LABELS[next] ?: envLabel
        evalJs("Qingcheng.setWeather('$next')")
    }

    private fun poll() {
        val now = SystemClock.uptimeMillis()
        if (now - lastPollMs < POLL_MS) return
        lastPollMs = now
        val wv = webView ?: return
        try {
            // §4.4 握手：只在 poll 里问一次版本（documentReady 之后才会走到这里）
            wv.evaluateJavascript("(window.Qingcheng&&Qingcheng.version)||0") { v ->
                val ver = v?.trim()?.trim('"')?.toIntOrNull() ?: 0
                if (ver != apiVersion) {
                    apiVersion = ver
                    if (ver != 1 && !versionWarned) {
                        versionWarned = true
                        AppLog.w(TAG, "Qingcheng.version=$ver (expect 1): audio push disabled")
                    }
                }
            }
            wv.evaluateJavascript("Qingcheng.fps()") { v ->
                val f = v?.trim()?.trim('"')?.toFloatOrNull() ?: 0f
                lastFps = if (f.isFinite() && f > 0f) f else 0f
            }
            wv.evaluateJavascript("Qingcheng.ready()") { v ->
                if (v?.trim()?.trim('"') == "true" && !firstFrame) {
                    firstFrame = true
                    cover?.visibility = View.GONE          // 首帧已出，撤占位层
                }
            }
            wv.evaluateJavascript("Qingcheng.envLabel()") { v ->
                val s = v?.trim()?.trim('"') ?: ""
                // ⛔ 只认白名单值：Qingcheng 不存在时 evaluateJavascript 回 "null"，直接赋值会把标签刷成 "null"
                if (s in LABELS.values()) envLabel = s
            }
        } catch (_: Throwable) {}
    }
```

> `LABELS` 与 `KEYS` 一样放在 `companion object` 里（上面常量块最后一行）；`envLabel` 的白名单校验 `s in LABELS.values()` 依赖它。

⚠️ `requestEnvSwitch()` 与 `onFrame` 都调 `cursor.advance()` —— 这是**故意的**：手动切一档后，
下一首歌继续往下走，不会原地重复（§6.2 最后一条）。
⚠️ `envLabel` 先在本地乐观更新、再由 500 ms 轮询对齐页面真值 —— 页面是唯一真值来源。

### 7.8 资源打包

```bash
mkdir -p app/src/main/assets/qingcheng
# Git Bash / MSYS：
rsync -a --exclude '_source' --exclude 'README.md' \
  docs/mountain-climb/ app/src/main/assets/qingcheng/
# 或 Windows 原生：
# robocopy docs\mountain-climb app\src\main\assets\qingcheng /E /XD _source /XF README.md
```

打包后校验（第四轮实测应为 **93 个文件 / 2,278,767 B ≈ 2.17 MB**）：

```bash
find app/src/main/assets/qingcheng -type f | wc -l
du -sh app/src/main/assets/qingcheng
```

| 检查 | 期望 |
|---|---|
| 文件数 | 93（入口 + 92 资源；音频 7 项已排除） |
| 体积 | **2,278,767 B（2.17 MB）** 原始 / 进 APK ≈ **0.76 MB**（zipfile 实打包 795,766 B，见 §8.5） |
| 入口路径 | `qingcheng/index.html` |
| 不含 | `_source/`、`README.md` |

⛔ `loadUrl` 拼的是 `$ASSET_BASE/qingcheng/index.html?showcase=1` —— 少一层目录就是 404 白屏，
`onReceivedError` 会打 `page/resource error ... url=...`，照着 URL 反推即可。

⚠️ **第四轮补：两份副本会漂移**。`assets/qingcheng/` 是 `docs/mountain-climb/` 的第二份拷贝，
而附录 A-1 / A-2 的页面代码在 M1 之后还会继续在 `docs/mountain-climb/` 里改（真机调试也在那边改）
⇒ 落地时加一条 E59 同款断言（`ForestCabinThemeWiringTest.原型 HTML 原样内置且渲染器走 WebView` 的先例）：
比对 `docs/mountain-climb/index.html` 与 `assets/qingcheng/index.html` 逐字节一致；
⛔ 不要出现「只改了 assets 那份」的单向漂移。
`onReceivedError` 会打 `page/resource error ... url=...`，照着 URL 反推即可。

---

### 7.9 舞台接线（公开分支 `VisualizerStage.kt` 必须补 3 处）

> **为什么必须改**：§2.2 已核实 —— 公开分支（`main`）的舞台**没有** View 型 `onFrame` 推送、没有 `requestEnvSwitch` 路由、没有 env 标签 UI、也不读 `renderFps()`；
> 那四样只在私有覆盖层（`app/src/e51-overlay/.../VisualizerStage.kt`）。E60 是公开效果 ⇒ 不补这几处，R3（切歌换天气）与 R4（上下键）会**静默失效**（不报错、不崩）。
> 改动都很小、只影响 `QINGCHENG_TRAIL`，其余主题行为不变。

#### ① 每帧把 `onFrame(frame, ctx)` 推给 View 型渲染器（`VisualizerStage.kt:300-303`，实测 `photoWall?.onFrame(frame())` 在 :303）

**before**
```kotlin
                // 照片墙：与 draw 同帧、同线程（主线程）。
                // ⛔ 必须在下面 Canvas 的 `renderCtx.update(...)` **之前**跑完，
                //    这样 `applyTo` 写进 `RenderContext` 的值与本次 draw 看到的是同一帧。
                photoWall?.onFrame(frame())
```
**after**
```kotlin
                // 照片墙：与 draw 同帧、同线程（主线程）。
                // ⛔ 必须在下面 Canvas 的 `renderCtx.update(...)` **之前**跑完，
                //    这样 `applyTo` 写进 `RenderContext` 的值与本次 draw 看到的是同一帧。
                val fNow = frame()
                photoWall?.onFrame(fNow)
                // E60：View 型旁路下 `renderCtx.update(...)` 不执行（它在 Canvas 的 draw 块里）
                // ⇒ 每帧把**同一帧**的 AudioFrame + ctx 推给 View 型渲染器（切歌检测读 ctx.songId）。
                // 其余 View 型渲染器的 onFrame 是默认空实现 ⇒ 零影响。
                swapper.current?.takeIf { it.isViewBased }?.onFrame(fNow, renderCtx)
```
⚠️ 必须复用同一个 `fNow`，⛔ 不要再调一次 `frame()`（否则与 Canvas 路径不是同一帧，覆盖层 `:372` 同款写法与注释）。

#### ② View 分支同步 `songId`（`VisualizerStage.kt:609` 附近，`key(active) {` 之后、`AndroidView(` 之前）

```kotlin
                // E60：View 型路径下 `renderCtx.songId` 永远是旧值（update 只在 Canvas 块里）
                // ⇒ song 变化时同步一次（与 Canvas 路径 update() 写入同源同值）。
                LaunchedEffect(song?.id) { renderCtx.songId = song?.id }
```

#### ③ 上下键 → `requestEnvSwitch()`（`VisualizerStage.kt:469` / `:484`，实测 `Key.DirectionUp` 在 :469、`Key.DirectionDown` 在 :484）

**上键**（`Key.DirectionUp`，原 467-479）—— 在 `else` 分支里加两行（**必须在** `cassette` / `applyLyricsStageMode` 之后）：
```kotlin
                            } else if (applyLyricsStageMode(+1)) true
                            else {
                                // E60「雨后青城山」：上键 = 下一档天气（与自动换歌共游标）
                                if (theme == VisualizerTheme.QINGCHENG_TRAIL) {
                                    (activeRenderer.value?.renderer ?: swapper.current)?.requestEnvSwitch()
                                }
                                applyQianliColorVersion(+1)
                                true
                            }
```
**下键**（`Key.DirectionDown`，原 482-489）—— 插在 `applyQianliColorVersion(-1)` 之后、`else false` 之前：
```kotlin
                            } else if (applyQianliColorVersion(-1)) true
                            else if (theme == VisualizerTheme.QINGCHENG_TRAIL) {
                                (activeRenderer.value?.renderer ?: swapper.current)?.requestEnvSwitch()
                                true
                            } else false
```
- 上下键**都前进一档**（`WeatherCursor` 单向，4 档循环）；方向无差别 —— 见 §6.4。
- ⚠️ `Key.DirectionUp` 对其它主题本来恒 `true`（消费），`DirectionDown` 本来 `false`（不消费）—— 上面的写法保持这两个语义不变。
- 手机竖滑（原 538/542 的 `else if (!applyLyricsStageMode(±1)) …`）**可选**同样加一条，不属 A15 验收。

#### ④ 可选（非阻塞）：`renderFps()` 优先 + 右下角 env 标签

- **帧率徽章**：原 :292 行 `if (showFps && fpsMeter.onFrame(ns)) fpsValue.floatValue = fpsMeter.fps` 换成
  ```kotlin
                if (showFps) {
                    val rf = (activeRenderer.value?.renderer ?: swapper.current)?.renderFps() ?: 0f
                    if (rf > 0f) fpsValue.floatValue = rf
                    else if (fpsMeter.onFrame(ns)) fpsValue.floatValue = fpsMeter.fps
                }
  ```
  （照抄覆盖层 :313-322 的优先口径；不改的话 `renderFps()` 只是"覆写了但没人读"，A4 的"徽章真实帧率"不成立。）
- **env 标签**：公开分支没有 `EnvLabelBadge`。要显示就在 `Box` 里加一个 500 ms 轮询的 `Text`
  （`envLabelState` 同覆盖层 :249-250 / :341-346 的写法，`if (theme == QINGCHENG_TRAIL)` 显示）。
  ⛔ 不属 A15 验收项；v1 可以不做，A6/A14 用 logcat 的 `envLabel` 核对。

#### ⚠️ 本机带 E51 的构建会被覆盖层遮蔽

`lofi.city=true` 时 `app/src/e51-overlay/ovl/app/src/main/java/.../VisualizerStage.kt` 会**遮蔽仓库同名文件**（gitignored，属私有分支产物）。
覆盖层里 **① ② 已就绪**（`:372` 的 `onFrame` 推送、`:727-730` 的 `songId` 同步），**④ 的 `renderFps` 优先也已就绪**（`:315-324`）；
缺的是 **③ 的 E60 分支**（那里 `requestEnvSwitch()` 在 `:563` / `:586` / `:651`，且只对 `HIGHWAY` 开）以及 **④ 的 env 标签显示条件**（`:251` `envLabelState`、`:346-348` 取值、`:1066` `EnvLabelBadge` 只对 `HIGHWAY`）。
（⚠️ 覆盖层那份 2026-12-21 被扁平化改动重生成过，行号整体比第三轮记的 +2 —— 以上为当前实测值。）
缺的是 **③ 的 E60 分支**（那里 `requestEnvSwitch()` 只对 `HIGHWAY` 开）以及 **④ 的 env 标签显示条件**（`:1065` 只对 `HIGHWAY`）。
⇒ 要在**本机带 E51 的包**里验 E60 的上下键：在覆盖层同样加一段（仅本机、不入仓）；
或者用 `--Plofi.city=false` 做一次公开形态构建来验（`assembleRelease` 默认值见 AGENTS.md）。
⛔ 别把 main 的改动当作 `sync_private_overlay.py` 的同步任务 —— 那个脚本只管 E51/E52 源（私有 → 覆盖层）。

---

## 八、性能与降级

### 8.1 画质映射

> 档位是 ULTRA（§7.2）⇒ App 里只会在 `HIGH` 画质档出现；`MEDIUM` / `LOW` 仅用于浏览器直开与 A10 回归。
> ⚠️ **宿主并不调 `Qingcheng.setQuality()`**（附录 A-1 没有这个函数，§4.2 已改口）——
> 画质是页面**自己**在展演模式下起手置 `high` 的：

```js
// src/app/walk.js:39 之后（prefs 读出来、mount 之前）
const prefs=TrailQuality.read();
if(window.TrailShowcase)prefs.quality='high';   // 展演模式起手高画质；mode 仍为 'auto' ⇒ 自适应降档照常工作
```

| `VisualQuality` | 页面 `profiles` | 说明 |
|---|---|---|
| HIGH | `high` | `pixelRatio 1.55`，`samples 4`，水面 1/30 s |
| MEDIUM | `medium` | `pixelRatio 1.2`，`samples 2` |
| LOW | `low` | `pixelRatio .86`，`samples 0`（关 MSAA），水面 1/15 s，粒子 40% |

- ⛔ 别让 `prefs.mode` 变成 `'high'`：`TrailQuality.mount` 的 `sample()` 只在 `mode === 'auto'` 时跑（`quality.js:95`）⇒ 把 mode 也钉死就**没有**自适应降档了。只改 `prefs.quality`。
- 页面自己的自适应降档（`TrailQuality.mount`，`walk.js:40`）保留 —— 起手 `high`、跑不动就自己往下调（`quality.js:110-120` 的 slowWindows / fastWindows 窗口）。

### 8.2 音频：整段删除（裁决 ⑥）

- **物理删除**：`src/audio/**`（6 个）+ `assets/footsteps.js`，副本 100 → **93 文件**（§7.6-音频）。
- **零 `AudioContext`**：`runtime.js:25` 只留一个 `{update,drop,chime,dispose}` 空壳顶住 3 处调用，
  不建音频节点、不占音频焦点、不与 ExoPlayer 抢设备。
- **省下**：**83,078 B** 原始 / zlib **48,946 B** 进 APK（≈ 压缩总量 6.2%，§8.5）；其中 61,637 B 是那段脚步录音。（✅ 第四轮按 2026-12-21 副本重测：`src/audio/**` 6 个 JS = 21,441 B + `assets/footsteps.js` 61,637 B = 83,078 B。第三轮写的 83,269 B 与同行 61,637 B 不自洽，是 12-21 改造前的旧值）
- ⛔ **代价**：`docs/mountain-climb/` 双击直开变成**静音**（同一份副本）。要听声音得从源站重抓音频目录。
- ⭐ 将来要做「纯场景模式」：把 6 个模块与音源放回、`runtime.js` 换回 `N.sound(...)`、`walk.js` 列表加回 7 项。

### 8.3 每帧成本

- 新增开销：1 次 `evaluateJavascript`/100 ms（≈220 B）+ 每帧 1 次数组读取 + 若干 uniform 赋值。
- ⛔ **零新增 draw call**：所有频谱表现都挂在既有材质 uniform 上（§5.3）。
- WebView 侧：与 E54 一样**只**设 `setBackgroundColor(BLACK)` + `javaScriptEnabled` + `allowFileAccess=false` + `LOAD_NO_CACHE` + 禁焦三件套 + `isLongClickable=false`（§7.7 `createView`）。
  ⚠️ E54 **没有** `setLayerType(LAYER_TYPE_HARDWARE)`、也没关缩放/滚动条 —— ⛔ 不要凭印象加；`docs/technical-overview.md` §10.215 已证伪过「换 layerType 能让电视上屏」。

### 8.4 内存与冷启动

| 项 | 预估 | 备注 |
|---|---|---|
| 资源体积 | 2.17 MB 原始 / **≈0.76 MB 进 APK** | 音频已删；实测口径见 §8.5（第四轮重测） |
| WebView 常驻 | +120–200 MB | 与 E41/E54 同量级；⛔ 切效果必须 `destroy()`（幂等） |
| 首帧 | 1.5–3 s | 待真机实测；超过 4 s 必须挂导入遮罩 |

---

### 8.5 APK 体积增量（实测，2026-12-18）

**口径**：`assets/` 不进 `res/`、也不参与资源压缩；AGP 默认 `noCompress` 名单**不含** `js/html/css/json`
⇒ 这 **93** 个文件（音频已删，§8.2）全部以 deflate 打进 APK。用 `zlib.compress(data, 6)` 逐文件实测（与 aapt2 默认档位同量级）：

| 项 | 原始 | 进 APK（deflate） | 压缩率 |
|---|---|---|---|
| **93 个资源合计** | **2,278,767 B（2.17 MB）** | **784,250 B（0.75 MB）** | **34.4%** |

占比最大的三个文件（其余 90 个合计约 177 KB）：

| 文件 | 原始 | 进 APK |
|---|---|---|
| `assets/trail-lettering.js`（山路题字字形数据） | 1,019,242 | 403,967 |
| `vendor/three.min.js` | 747,318 | 185,367 |
| `vendor/generic/post-processing/post-processing.js` | 45,380 | 14,211 |

**总增量**：

| 组成 | 估算 | 说明 |
|---|---|---|
| assets | **0.75 MB** | 实测（上表） |
| zip 条目头 | ≈ 8 KB | 93 个条目 × ~90 B |
| Kotlin 新类（`QingchengTrailRenderer` + `WeatherCursor`，≈450 行） | ≈ 20 KB | 按 E54（403 行）量级估，未编译 |
| `strings` 2 条 | < 1 KB | |
| **合计** | **≈ 0.78 MB** | 相对现网 release（57 MB）约 **+1.4%** |

> ⚠️ **第四轮重测说明**：上表是**逐文件 `zlib.compress(data, 6)`** 的和；按 `zipfile`（ZIP_DEFLATED）把 93 个文件实打包得 **795,766 B（0.76 MB）**，差额 ≈11.5 KB 即下面的 zip 条目头开销 ⇒ 两个口径都对，对外报**增量取 ≈0.76–0.78 MB** 更稳。旧版数字（2,285,191 / 784,753 / 83,269）是 2026-12-18 抓的副本，副本在 12-21（`0ffdb2d`）又改过 3 个文件，故整体差 6.4 KB。

对照既有 WebView 型效果（同口径 deflate 6 实测）：

| 效果 | assets 原始 | 进 APK |
|---|---|---|
| E54「生态地球」`assets/eco-globe/` | 6.61 MB | 3.36 MB |
| E41「世界」`assets/globe/` | 3.93 MB | 1.55 MB |
| **E60「雨后青城山」** | **2.20 MB** | **0.75 MB** |

⇒ E60 是三者里最轻的：原始约为 E54 的 1/3，压缩后**不足其 1/4**。

**安装体积**：assets 由 `AssetManager` 直接从 APK 读，**安装时不落盘** ⇒
设备占用只增加「APK 变大的那 0.78 MB」+ ART 编译产物（dex ≈ ×1.5–2，即再 +10–40 KB）。

**如果要再压**（非必需，v1 不做）：

| 手段 | 可省 | 代价 |
|---|---|---|
| `trail-lettering.js` 按需分包 | ≈ 350 KB | 题字拆成 2 个 chunk，首屏多一次请求 |
| `three.min.js` 换精简构建 | ≈ 100 KB | 需重测兼容性，收益不如上一条 |
| ⛔ 给 assets 加 `noCompress` | **反而更大** | 已压缩文本不该再存 |
| ⛔ 开 R8 / `shrinkResources` | 0 | 两者都不动 assets；且 release 已裁决不 minify（`app/build.gradle.kts:313-316`） |

> 结论：**+0.78 MB / +1.4%**，与 E41/E54 同级或更小，不构成发版阻碍。
> 值得记一笔：`trail-lettering.js` 独占压缩后的 **51%** —— 若将来要为体积做优化，从它下手。

---

## 九、验收标准（可测）

| # | 用例 | 通过条件 |
|---|---|---|
| A1 | 双击 `docs/mountain-climb/index.html`（断网） | 3 s 内出画；不跳转；无外部请求 |
| A2 | 浏览器直开：切 4 档天气 | 每档 4.5 s 内完成，无闪断 |
| A3 | 浏览器直开：自动游览 | 走完全程 260，无穿模、无卡死 |
| A4 | App 内进入 E60 | ≤ 4 s 出画；`Qingcheng.fps()`（页面自报）> 0；`renderFps()` 同值（⚠️ 徽章要显示真值得按 §7.9-④ 接上，否则徽章仍是 Choreographer 口径） |
| A5 | 播放一首歌 | 步速随 `energy` 变化（±30% 以上可感知） |
| A6 | 切歌 3 次 | 每次天气都变；`currentEnvLabel()` 与 `Qingcheng.envLabel()` 一致（logcat / 调试核对 —— 公开分支没有画面标签，§6.4） |
| A7 | 同一首歌切走再切回 | 按裁决③的**顺序游标**再推进一档（A→B→A 得 after→clear→fog）；⛔ **不会**回到原档——"确定性"指相同切换序列得相同档位（§6.2），不是同一首歌绑定同一档 |
| A8 | 暂停 30 s 再播 | 巡航不停、不抽搐；`energy` 恢复后步速回升 |
| A9 | 切到别的效果再切回 | WebView 已销毁重建；无内存泄漏（`dumpsys meminfo` 前后差 < 30 MB） |
| A10 | 页面直开：手动选 `low` 档 | 帧率 ≥ 24；不触发 WebGL context lost（效果内不可选 LOW，见 §7.2） |
| A11 | 电视（WebView = Chrome 39）进入 E60 | 按 §2.4 已裁定**不额外兼容**（与 E54 一致，预期空白/黑屏）；⛔ 但未出画时必须显示**黑底 + `正在准备山路…` 占位文字**（§7.7 `cover`，从 `createView` 起常驻、`ready()` 才撤，不是图片封面），**不允许纯空白** |
| A12 | 巡航走到终点 260 | 0.45 s 淡出 → 回起点 → 0.45 s 淡入；无瞬移、无黑帧、无爆音；连续循环 3 圈画面正常 |
| A13 | 展演模式：点击画面 / 长按 / 拖拽 / 摇杆 | 巡航与视角都不变（⛔ 不允许「站住不动」） |
| A14 | 展演模式：上下键 | 切到下一档天气，4.5 s 渐变；与自动推进共游标（手动切到 `fog` 后换歌应到 `rain`） |
| A15 | 展演模式：叠加层 | 歌名 + 歌词条可见；⛔ 页面里不存在「拾景」按钮、右下操作栏、设置与画质按钮 |

---

## 十、风险与回退

| 风险 | 影响 | 处置 |
|---|---|---|
| **电视端根本跑不起来** | §2.4：Chrome 39 解析不了 `?.` / `??`；即便解析成功也只画首帧（§10.215，E41 实测） | 已裁定按 E54 模式**接受不可用**（§2.4），不做 UA 嗅探、不改 `setLayerType`（§10.215 已证伪）。唯一兜底：占位层（黑底 + `正在准备山路…`，§7.7 `cover`）常驻到 `ready()` 为 true —— 电视上就是这块占位文字（§12.3 同） |
| `songId` 抖动 | 天气乱切 | §6.1 的 3 s 去重 + `lastSongId` 空值保护 |
| 页面更新破坏契约 | 宿主静默失效 | §4.4 的 `Qingcheng.version` 握手 |
| 帧率虚高 | 验收误判 | 必须覆写 `renderFps()`（`VisualizerRenderer.kt:44-56`） |

> **内容来源**：B 站 Toy `mountain_climb`（作者 mid `1871503616`，`config/toy.json` 里可查）。
> **已确认属公开代码、无授权限制**（所有者 2026-12-18）⇒ **不是风险项**：不设分发开关、不加限制、不做授权处理。

**回退**：删枚举值 + factory 分支即可（`VisualizerRendererFactory` 的 `when` 有 `else` 兜底），
页面资源留在 `assets/` 不影响其它效果，代价只是 APK 大 ≈0.78 MB（§8.5）。

---

---

## 十一、实施顺序（4 个里程碑）

> 顺序不能换：**页面侧先于宿主**。页面没跑通就接 WebView，报错会在两层之间来回跳。

| 里程碑 | 内容 | 完成判据（DoD） | 验收 |
|---|---|---|---|
| **M0 资源** | 打包 `assets/qingcheng/`（§7.8） | **93 文件 / 2,278,767 B（2.17 MB）**；与副本逐字节一致 | — |
| **M1 页面** | §7.6 全部（toy / showcase / host / spectrum / weather / ui-weather / runtime / 音频删除 / walker / walk / index.html） | `node --check` 全过；双击 3 s 出画、自动走、无按钮；`?showcase=1` 行为一致；⚠️ 改完**必须同步 `docs/mountain-climb/README.md`**（附录 G-10） | A1 A2 A3 A10 A12 A13 |
| **M2 宿主骨架** | ⑨–⑫（enum / strings / **⑪ 两份工厂：main + 覆盖层** / renderer）、**⑯（舞台接线 §7.9-①② —— 缺了 M3 整段静默失效）**、⑮（`VisualizerThemeTest` 计数，基线见 ⑮ 实测值） | 效果出现在 ULTRA 档；进效果 4 s 出画；`Qingcheng.fps()` 非零（徽章真实帧率需 §7.9-④，可选）；`testDebugUnitTest` 全绿；**`--Plofi.city=true` 也能编过**（验证覆盖层工厂分支没漏） | A4 A11 A15 |
| **M3 联动** | 频谱→巡航、`songId`→天气、上下键 | 步速随能量变化；切歌必换天气；手动与自动共游标 | A5 A6 A7 A8 A14 |
| **M4 收尾** | §5.3 的 bars→uniform、日志清理、内存回归、**⑭（effects-list 名册）+ 文档同步私有分支过 parity** | 三次进出无泄漏；连播 30 min 无掉帧；`check_doc_parity.py` 绿 | A9 |

验证命令：

```bash
# M1（docs/mountain-climb 下）
for f in src/app/showcase.js src/platform/host.js src/effects/spectrum.js; do node --check "$f" || exit 1; done

# M2/M3/M4
./gradlew.bat assembleDebug testDebugUnitTest lintDebug --no-daemon \
  -Pkotlin.compiler.execution.strategy=in-process

# M4（文档改完，本机必跑 —— DocParityGateTest 会调它）
python scripts/check_doc_parity.py            # 退出码 1 = 两分支 docs 不一致
python scripts/sync_private_overlay.py --check # 覆盖层漂移门禁（PrivateOverlayDriftGateTest 同款）
```

⛔ 本机必须 `--no-daemon` + Kotlin in-process（AGENTS.md 有记，守护进程会 `AccessDeniedException`）。

### 11.1 M1 的浏览器自测清单（不装 App 也能验）

| # | 操作 | 期望 |
|---|---|---|
| 1 | 双击 `index.html` | 3 s 出画；不跳转；DevTools 无外域请求 |
| 2 | 点右下「自动游览」 | 开始走；点画面**停住**（玩具模式保留原玩法） |
| 3 | 走到终点 | 淡出 → 回起点 → 淡入，连 3 圈正常 |
| 4 | 加 `?showcase=1` | 无任何按钮；**进入即走**；点击/拖拽都不停 |
| 5 | `?showcase=1` 下按 ↑ / ↓ | 4 档轮转，每档 4.5 s 渐变 |
| 6 | Console | 无 `Uncaught`；`Qingcheng.version === 1` |

> 第 4 条是 M1 最容易翻车处：`weatherMenu` 取不到 dock、`stopTour` 已注册 —— 两处都白屏（§7.5）。

---

## 十二、调试与日志

### 12.1 日志锚点

| 位置 | Tag | 你会看到 |
|---|---|---|
| `shouldInterceptRequest` 缺资源 | `Qingcheng` | `asset not found: src/app/walk.js` |
| 域外导航被拦 | `Qingcheng` | `blocked outbound: https://s1.hdslb.com/...` ← 说明 §7.6-① 漏改 |
| 页面 JS 报错 | `Qingcheng` | `JS[ERROR] Uncaught SyntaxError ...` ← 电视端就是这条 |
| 资源/页面错误 | `Qingcheng` | `page/resource error -10 ... url=...` |
| 首帧超时 | `Qingcheng` | `first frame >3s (ready timeout)` |

```bash
adb -s 192.168.0.114:5555 logcat -s Qingcheng:* AndroidRuntime:E chromium:*
```

### 12.2 页面自检接口

宿主每 500 ms 轮询三个 JS 方法，等价于一个**常驻探针**：

| 调用 | 用来判断 |
|---|---|
| `Qingcheng.ready()` | 首帧是否已出（`false` 超过 3 s ⇒ 空白） |
| `Qingcheng.fps()` | `0` = 没在渲染（`setAnimationLoop` 停了 / WebGL context lost） |
| `Qingcheng.envLabel()` | 与右下角标签是否一致（不一致 = 手动切档没走到页面） |

浏览器里直接敲 `Qingcheng.state()` 可拿到 `{weather, fps, ready, seq}` 一行快照。

### 12.3 常见故障对照

| 现象 | 最可能的原因 | 先查 |
|---|---|---|
| 纯黑 | WebView 没起来 | `onReceivedError` 有无 404 |
| 纯白/空白 | 页面 JS 语法错误（旧 WebView） | `JS[ERROR] Uncaught SyntaxError` |
| **一直停在「正在准备山路…」** | 页面没起来（电视 Chrome 39 / 资源 404 / version≠1） | `Qingcheng.ready()` 是否恒 false；`JS[ERROR]`；`asset not found` |
| 有画面但不动 | `startTour()` 没调 / `touring=false` | `Qingcheng.state()` 无 `mode` 字段时看 `body.touring` 类 |
| 动但速度不变 | `setAudio` 没到 / `seq` 卡住 / version 握手没过 | logcat 里 `bars` 是否全 0；`Qingcheng.version=$ver` 告警 |
| **切歌不换天气** | ① `ctx.songId` 为空；② **舞台没接 §7.9-①（公开分支默认如此）** | 先 grep `VisualizerStage.kt` 有没有 `onFrame(fNow, renderCtx)`；再在 `onFrame` 里 `AppLog.d` |
| **上下键无反应** | 舞台没接 §7.9-③；或本机带 E51 的构建被覆盖层舞台遮蔽（覆盖层只对 `HIGHWAY` 开） | grep `Key.DirectionUp` 里有没有 `QINGCHENG_TRAIL` |
| 天气换了但画面没变 | 页面 `set()` 被 `key===goal` 挡掉 | 手动 `Qingcheng.setWeather('rain')` 试一次 |
| 徽章 59 fps 但很卡 | ① `renderFps()` 没覆写；② **舞台不读 `renderFps()`（公开分支默认如此，§7.9-④）** | 看 `lastFps` 是否 0；看舞台有没有 `renderFps()` 优先分支 |
| 右下角没有天气标签 | 公开分支没有 `EnvLabelBadge`（§6.4） | 属已知，看 logcat 的 `envLabel` |

---

## 十三、回滚

| 层级 | 操作 | 影响面 |
|---|---|---|
| 只撤效果入口 | 删枚举项 + **两份** factory 分支（main + `app/src/e51-overlay/ovl/…`）+ 中英 strings + 名册行 + ⑮ 计数还原 | 用户看不到 E60，资源仍占 0.76 MB |
| 撤资源 | 删 `app/src/main/assets/qingcheng/` | APK 减 ≈0.76 MB |
| 撤页面改造 | `git checkout docs/mountain-climb/src/...` | 只影响离线副本，不影响已发版 |
| 全撤 | 上面三条 + 撤文档 + 删 `visualizer/qingcheng/` | 回到 E60 之前 |
| 撤文档 | 还原 `docs/visualizer-effects-list.md` / `docs/technical-overview.md` / 本方案，**并覆盖到 `feat/e51-private`** | 漏同步 ⇒ 本机 `DocParityGateTest` 判红 |

⛔ 回滚**不要**动 `docs/mountain-climb/` 的其余文件：它是独立副本，App 只是拷贝了一份。

---

## 附录 A：页面侧最小骨架

### A-1 `src/platform/host.js`

```js
// src/platform/host.js —— 没有宿主时整段不生效
(() => {
  'use strict';
  const q = window.Qingcheng = { version: 1 };
  let audio = null, weather = null, walker = null, ready = false;
  let frames = 0, fps = 0, fpsAt = 0;              // 自带计数器：页面既有的 FPS 读数只在勾选时才更新

  q.attach = (refs) => { audio = refs.audio; weather = refs.weather; walker = refs.walker; };

  q.setAudio = (p) => {
    if (!p || p.seq <= (audio?.seq ?? -1)) return;      // 丢乱序
    audio?.push(p);
  };
  q.setWeather = (k) => weather?.set(k);
  q.cycleWeather = () => weather?.cycle();
  q.setMode = (m) => walker?.setMode(m);
  q.state = () => ({ weather: q.envLabel(), fps: q.fps(), ready, seq: audio?.seq ?? -1 });
  q.frame = (now) => {                             // 由 walk.js 的 render() 每帧调用
    ready = true;                                  // 第一帧即"已出画"
    frames++;
    if (now - fpsAt < 500) return;
    fps = frames * 1000 / (now - fpsAt); frames = 0; fpsAt = now;
  };
  q.fps = () => (fpsAt ? fps : 0);                 // 0 = 还没跑够 500 ms，宿主退回旧口径
  q.envLabel = () => weather?.label() ?? '';
  q.ready = () => ready;
})();
```

### A-2 `src/effects/spectrum.js`

```js
// src/effects/spectrum.js —— 宿主不推数据时退化为恒速
(() => {
  'use strict';
  TrailNature.spectrum = function () {
    const s = { speed: 1, pitchBias: 0, windGain: 1, rainGain: 1 };
    let e = 0.5, bass = 0, treble = 0, mid = 0, at = 0, seq = -1, last = performance.now();

    function push(p) {
      if (!Number.isFinite(p.energy)) return;
      seq = p.seq;
      e += (p.energy - e) * 0.25;             // 宿主已是 EMA(0.35)；这里按 0.1 s 包间隔再走一阶 ≈ 1-exp(-0.1/0.35)（§5.2）
      bass = p.bass ?? bass; mid = p.mid ?? mid; treble = p.treble ?? treble;
      at = performance.now();
    }
    function update() {
      const now = performance.now(), dt = Math.min(0.1, (now - last) / 1000);
      last = now;
      if (now - at > 800) { e += (0.5 - e) * (1 - Math.exp(-dt / 1.2)); }   // 失联 → 回基线
      const target = Math.min(1.4, Math.max(0.6, 0.6 + 0.8 * e));
      const step = Math.max(-0.9 * dt, Math.min(0.9 * dt, target - s.speed));
      s.speed += step;
      s.pitchBias = -0.045 * bass + 0.10 * treble;
      s.windGain = 0.7 + 0.6 * mid;
      s.rainGain = 0.75 + 0.5 * treble;
      return s;
    }
    return { push, update, get seq() { return seq; } };
  };
})();
```

> ⚠️ **v1 消费面**：`walker.move` 只读 `s.speed` 与 `s.pitchBias`；`s.windGain` / `s.rainGain` 要等 **M4（§5.3）** 才接进材质 uniform（现在算出来没人用）。
> `push()` 的 `e` 只认 `p.energy`（不认 `pulse` / `bars`）—— `pulse` 的 EMA 在宿主侧算，但页面侧 v1 没接（§5.1 的注）。

## 附录 B：裁决记录（五条全部已定）

| # | 议题 | 裁定 | 落点 |
|---|---|---|---|
| 1 | 效果路线 | 按 E54「生态星球」模式（WebView 照做，电视端不兼容） | §2.4 |
| 2 | 巡航到头 | 循环：淡出 → 回起点 → 淡入 | §5.6 |
| 3 | 天气与歌的绑定 | **顺序推进**（固定轮转，不哈希） | §6.2 |
| 4 | 叠加与交互 | 要歌词/歌名；**不要「拾景」按钮**；只有上下键切天气 | §7.5 |
| 5 | 发布形态 | **公开效果**，不设编译期开关 | §7.2 / §10 |

⛔ 没有待确认项。剩下的只有实施与真机验收（§9）。

## 附录 C：单元测试（`WeatherCursor`）

`app/src/test/java/com/nasmusic/tv/visualizer/qingcheng/WeatherCursorTest.kt`

```kotlin
package com.nasmusic.tv.visualizer.qingcheng

import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherCursorTest {
    private val keys = listOf("after", "clear", "fog", "rain")

    @Test fun `starts at after`() {
        assertEquals("after", WeatherCursor(keys).current())
    }

    @Test fun `advances in fixed order`() {
        val c = WeatherCursor(keys)
        assertEquals("clear", c.advance())
        assertEquals("fog", c.advance())
        assertEquals("rain", c.advance())
    }

    @Test fun `wraps back to after`() {
        val c = WeatherCursor(keys)
        repeat(4) { c.advance() }
        assertEquals("after", c.current())
    }

    @Test fun `setTo aligns without advancing`() {
        val c = WeatherCursor(keys)
        c.setTo("fog")
        assertEquals("fog", c.current())
        assertEquals("rain", c.advance())   // 手动切一档后，下一首歌继续往下走
    }

    @Test fun `setTo ignores unknown key`() {
        val c = WeatherCursor(keys)
        c.setTo("snow")
        assertEquals("after", c.current())
    }
}
```

```bash
./gradlew.bat testDebugUnitTest --tests "*WeatherCursorTest" --no-daemon
```

> 这 5 条覆盖 §6.2 的**全部**分支：起始档、顺序推进、回卷、手动与自动共游标、非法键。
> 渲染器本身不进单测（WebView 无法在 JVM 里跑），靠 §9 的 A4/A6/A7/A14 真机验收。

---

## 附录 D：审阅记录（2026-12-18）

对全文做了一遍「文档 ↔ 源码 ↔ 可实施性」三方核对，改了 10 处：

| # | 级别 | 问题 | 处置 |
|---|---|---|---|
| 1 | 🔴 | 附录 A-1 没有 `Qingcheng.state()`，但 §12.2 / §12.3 两处引用它 | A-1 补 `q.state`；§4.3 表补一行 |
| 2 | 🔴 | `destroyWebView()` 里写 `webView?.destroy()`，而调用前 `webView` 已置 null ⇒ 永远不执行，WebView 泄漏 | 改成 `destroyWebView(wv)` 传参（与 E54 一致） |
| 3 | 🔴 | 展演模式没关 vendor 控件：`first-person.js:331` 的 `pointerdown` 只在 `enabled=false` 时短路 ⇒ 拖拽仍会转视角（A13 不过） | 补 `if(window.TrailShowcase)controls.setEnabled(false);` |
| 4 | 🟠 | §6.1 / §6.2 用内联 `cursor:Int + advance()`，§7.7 用 `WeatherCursor` 类 ⇒ 两套写法 | 统一到 `WeatherCursor` |
| 5 | 🟠 | §4.1 `bars` 写 `number[16]`，§7.7 发的是 0..255 的 Int | 改成 `int[16]` 0..255 |
| 6 | 🟠 | 淡出 0.45 s 里 `station` 仍前进 ~0.7（越过 260，靠 `sample()` 自动扩段才没崩） | `if(wrap===0)mouseWalk.move(...)` 冻结推进 |
| 7 | 🟠 | `stopTour()` 若落在淡出中途，`#trail-fade` 会停在半透明 | 补 `wrap=0;fade=0;fadeEl.style.opacity='0'` |
| 8 | 🟡 | §7.6-C 建了 `fadeEl` 却没提 CSS（CSS 只写在 §5.6） | 加提示 |
| 9 | 🟡 | §11-M1 还写「①–⑪」，这些编号已删 | 改为「§7.6 全部」并列全文件 |
| 10 | 🟡 | 附录 A-1 的 `setQuality` 调 `TrailQuality.force` —— 该函数不存在，且 §4.2 已说 v1 不用 | 删掉 |

**核对过、确认没问题的**：

- `.first-person-help` 不必另加 CSS —— `styles/walk.css:71` 的 `.touring .first-person-help{display:none}` 已覆盖（`startTour()` 会加 `touring` 类）。
- `route.sample()` 越界会自动 `while(next<=i)append()` 补段，不会抛异常（仍用 #6 的冻结避免「走过终点」）。
- `ctx.audio` 的 3 处外部调用（`rain/showers.js:35`、`creek-leaf.js:66`、`trail-moments.js:133`）与空壳清单一致。
- 体积口径自洽：93 文件 / 2.18 MB 原始 / 0.75 MB 进 APK / 合计 ≈0.78 MB（原始值本轮实测订正，见附录 E）。

---

## 附录 E：第二轮审阅记录（2026-12-18）

对方案全文做第二轮「文档 ↔ 原型源码 ↔ 宿主源码/门禁」三方核对。本轮改了 16 处（含附录 D 遗留未改净的编号）。

| # | 级别 | 问题 | 处置 |
|---|---|---|---|
| 1 | 🔴 | §7.2 应用侧只列 6 个文件，**漏 `VisualizerThemeTest.kt`**。实测该文件 7 处硬编码断言（entries 32 / selectable 29 / off 28 / on 29 / labels 32 / names 32），新增公开无开关枚举后全部 +1；照原方案施工 `testDebugUnitTest` 必红 | §7.2 标题改「7 个文件」，新增 ⑮ 行逐条列出 7 处改法；§11 M2 DoD 加「测试全绿」 |
| 2 | 🔴 | §11 M2 仍写「⑫–⑮」，而 §7.2 编号已改为 ⑨–⑭（附录 D 第 9 条只修了 M1 的「①–⑪」，漏改 M2） | 改为「⑨–⑫、⑮」 |
| 3 | 🟠 | A7「同一首歌切走再切回回到同一档」是**哈希语义**，与裁决③「顺序推进、不哈希」直接冲突（A→B→A 实得 after→clear→fog） | 改写 A7，明确「确定性」= 相同切换序列得相同档位，不是同曲绑定同档 |
| 4 | 🟠 | 体积口径陈旧：方案写 93 文件 2,306,631 B / 音频 61,829 B / 其中 40 KB 脚步录音。实测 93 文件 **2,285,191 B**、音频 **83,269 B**（footsteps.js 61,637 B）；压缩后 784,753 / 48,959 B 均正确 | 订正 §7.8 / §8.2 / §8.5 / §11-M0 的原始字节与体积；压缩率 34.0%→34.3% |
| 5 | 🟠 | `window.Qingcheng` 三处描述互斥：§7.1-②「无宿主时对象不存在」、§7.6「对象照样存在但空转」、附录 A-1 无条件 `window.Qingcheng={version:1}` | 统一为「无条件创建、无宿主时空转」；§4.4 握手改述为「version!==1 ⇒ 不推音频」；§5.5 同步 |
| 6 | 🟠 | `node --check a.js b.js c.js` 只检查第一个文件（实测：首文件缺失即 Cannot find module，其余当参数忽略）⇒ 自检形同虚设 | §7.6 / §11 均改为逐个 `node --check "$f"` 的循环 |
| 7 | 🟡 | `cycleWeather()` 在 §3 / §4.2 被写成上下键入口，但 §7.7 宿主实际走 `setWeather(cursor.advance())`，页面又不监听方向键（§6.4）⇒ A-1 的 `cycleWeather` 无调用者 | §4.2 注明仅浏览器直开/调试用；保留函数无害 |
| 8 | 🟡 | §7.2 警告「日后读 maxParticles 会与 ParticleBudgetGateTest 对撞」不成立：该测试只扫 `renderers/` 与 `photo/`，新类在 `visualizer/qingcheng/` 不在扫描范围 | 改为「语义诚实要求，不会自动对撞」 |
| 9 | 🟡 | 附录 D 末行仍写「2.20 MB 原始」 | 属历史记录不改写；以本轮 §8.5 的 2.18 MB 为准 |

**本轮核对过、确认无误的**：

- 原型 before 代码逐字对得上：`toy.js:14`、`weather.js:23-30`、`ui/weather.js:4`、`runtime.js:27-30/58-60/66/91`、`walker.js:80-82/116-117/141-142/123/145-151/159`、`walk.js:20-22/86/101`、`index.html:243`、`walk.css:72`、`scene.js:10`（`FogExp2(0x94aba3)` 与 §5.6 淡出底色同值）。
- 删音频 7 项（6 JS + footsteps.js）后恰好 93 文件；`ctx.audio` 3 处外部调用（showers.js:35 / creek-leaf.js:66 / trail-moments.js:133）+ runtime 自身 update/dispose 与空壳清单一致。
- 宿主门禁：工厂单行映射满足 ParticleBudgetGateTest 的 `parseFactoryMapping`（`entries.size == mapping.size`）；新类不在预算扫描目录、不误标；不覆写 `furniture` 满足 EffectFurnitureGateTest ③ 默认家具断言。
- E59 文档确实存在（`docs/archive/森林溪畔小木屋-频谱效果开发方案.md`），E60 取号 "60" 无冲突；当前 `VisualizerTheme` 最大占用号为 "58"，"59"/"60" 均空。
- `WeatherCursor` 的 JVM 单测（附录 C）5 条覆盖全部分支，可原样落地。

**仍需注意（未改，属设计取舍）**：

- §6.1 防抖：3 s 内的真实切歌会被 `return` 且 `lastSongId` 不更新，导致该次切换延迟到 3 s 后才发生；若真机出现「快速切歌漏档」，改防抖为「先记 lastSongId 再延迟推进」，不要动游标。
- `WeatherCursor.setTo()` 定义了但宿主链路无调用者（仅附录 C 单测覆盖）——预留 API，可留可删。
- 首帧封面兜底：JS 语法错误时（电视 Chrome 39）`Qingcheng.ready()` 永不 true，封面会一直显示「正在准备山路…」；这与 §12.3「纯白/空白」的描述不符，实际是「封面常驻」，按 §2.4「不允许纯空白」口径可接受。


## 附录 F：第三轮审阅记录（2026-12-18）

第三轮按「**公开分支（`main`）源码**」逐条复核 —— 前两轮有几处是照着私有覆盖层 / 旧基线写的，公开构建里并不成立。本轮改了 17 处。

| # | 级别 | 问题 | 处置 |
|---|---|---|---|
| 1 | 🔴 | **「舞台一行都不用改」是误判**。实测 `main @ 524b80d`：`VisualizerStage.kt:301` 的 `photoWall?.onFrame(frame())` 是照片墙专用调用（只传 `AudioFrame`），**不是** `VisualizerRenderer.onFrame(frame, ctx)`；`requestEnvSwitch` / `currentEnvLabel` 在 `app/src/main/java` 里**零调用点**；`renderFps()` 在舞台里**零命中**。四样只在私有覆盖层（`:366-370` / `:561,584,649` / `:249,341-346,1065` / `:320-322`）。E60 是公开效果 ⇒ 不补接线则 R3/R4 静默失效 | 新增 **§7.9「舞台接线」**（①②③ 必做 + ④ 可选，含 before/after 与覆盖层遮蔽提醒）；§0-3、§2.2、§6.4、§7.5、§11-M2、§12.3 同步；§7.2 新增 ⑯ 行（文件数 7 → 8） |
| 2 | 🔴 | `VisualizerThemeTest.kt` 计数基线**已过期**（E59 已入仓）：实测 `entries.size` = **33**、`selectable` 基线 = **30**，不是方案写的 32 / 29。照抄会直接把断言改错 | §7.2 ⑮ 改为「当前实测基线」：entries 33→34、selectable 30→31、off 28→29、on 29→30、labels/names 32→33 |
| 3 | 🟠 | 枚举插入点写「`RAIN_ON_GLASS` 之后、枚举结尾 `;` 之前」—— 实际 `RAIN_ON_GLASS` 后面紧跟 **E59 `FOREST_CABIN`**（枚举最后一个成员），照写会插到 E59 前面且文案与位置不符 | §7.2 ⑨、§7.7 均改为「`FOREST_CABIN(...)` 之后、`;` 之前」；factory 分支同理改「`FOREST_CABIN` 那行之后」 |
| 4 | 🟠 | `docs/visualizer-effects-list.md` **只写到 31 套**（缺 E58「午夜窗雨」/ E59「林溪木屋」两行，枚举已是 33）⇒ 按原方案「31 → 32」改完仍然对不上 | §7.2 ⑭ 改为「一次补齐 E58/E59/E60 三行：总数 31 → 34、ADV 19 → 21、ULTRA 3 → 4；『其余 28 套』重算为 30 套」 |
| 5 | 🟠 | §8.1 写「宿主通过 `setQuality()` 强制」，但 §4.2 说 v1 不用、附录 A-1 也没有这个函数 —— 两处互斥，且实际没有任何地方把画质钉到 high | §8.1 改写：**页面自己**在 `walk.js` 的 `TrailQuality.read()` 之后置 `prefs.quality='high'`（新增 §7.6-d），`mode` 保持 `'auto'` 以保留自适应降档；§4.2 标「v1 不实现」 |
| 6 | 🟠 | §4.4 规定的 `version` 握手在 §7.7 代码里**根本没实现**（`sendAudio` 无条件推） | §7.7 增 `apiVersion` / `versionWarned` 字段，`poll()` 里取 `(window.Qingcheng&&Qingcheng.version)||0`，`sendAudio()` 加 `if (apiVersion != 1) return`；§4.4 注明「只在 poll 里问一次」 |
| 7 | 🟠 | `poll()` 里 `envLabel` 直接赋值：`Qingcheng` 不存在时 `evaluateJavascript` 回 `"null"` ⇒ 标签被刷成字符串 `"null"` | 改为白名单 `if (s in LABELS.values()) envLabel = s`；§12.3 补对应行 |
| 8 | 🟡 | 三处写「静态封面」，但 §7.7 的 `createView` 只放了一个 `TextView("正在准备山路…")`（没有封面位图） | 统一改为「**黑底 + 占位文字**（不是图片封面）」：§7.4、§7.4 末、§9-A11、§10 风险表 |
| 9 | 🟡 | §8.3 写「`setLayerType(LAYER_TYPE_HARDWARE)`、禁用滚动条/长按选择/缩放（同 E54）」—— E54 并没有这些；且 §10 自己说 `setLayerType` 已被证伪 | 改为如实列 §7.7 实际设的六项，并注明 ⛔ 不要凭印象加 |
| 10 | 🟡 | §6.4 写「浏览器直开时页面兜底监听 `ArrowUp/ArrowDown`」，但附录 A-1 **没有这段代码**（⇒ 该承诺落空） | A-1 增 `attached` 标志 + `keydown` 监听（`attached` 后立即让位给 Compose）；§7.6 host.js 要点、§3 图同步 |
| 11 | 🟡 | §5.1 雨丝亮度写 `bars[12..15]`，附录 A-2 实际用 `treble`；且 `windGain` / `rainGain` / `breath` 在 v1 **没有任何消费者**（walker 只读 `speed` / `pitchBias`） | §5.1 行改 `treble（v1；M4 换 bars）`，并加「v1 消费面」注；A-2 末尾同注 |
| 12 | 🟡 | §5.2 的平滑公式是 **dt 化**（`1-exp(-dt/0.35)`），A-2 却是**每包** `0.4` —— 两者不等价（0.1 s 包间隔对应 ≈0.25） | §5.2 改写为「两级平滑、都按包」，A-2 系数 `0.4 → 0.25`；补「⛔ 别用帧 dt 喂」的理由 |
| 13 | 🟡 | §5.6 表「淡入：透明度 1→0，巡航继续」与 §7.6-D 的 `if(wrap===0)mouseWalk.move(...)`（**淡入期间也冻结**）不符 | 表改为「淡入期间推进仍冻结，`wrap=0` 才恢复」 |
| 14 | 🟡 | 行号偏差：`runtime.js:45`（实为 :52）、`draw()` 66（实为 78）、`dispose()` 91（实为 92）、`walker.js` touchWalk 123（实为 124）、§7.1-⑤ 调用点漏 `walker.js:146`、`entry.js:6`（localStorage 在 :13）、`trail-journal.js:198`（实为 201） | 逐处订正 |
| 15 | 🟡 | §7.5 表写操作栏/摇杆等「⛔ 不创建」—— 实际它们**照建**（`entry.js` 的竖屏按钮、`quality.js` 的 `#trail-quality`、vendor 的 pad/crosshair），只是被 CSS 隐藏 | 表改「不显示（建了但隐藏）」；CSS 名单补 `.first-person-help`（`:73` 那条权重更高，显式列更稳） |
| 16 | 🟡 | A-1 的 `frame()` 首帧就参与 fps 计算：`now - 0` 被当成一个 500 ms 窗口 ⇒ 首个读数恒被拉低（≈0.8 fps） | 首帧只立锚点（`if (!fpsAt) { fpsAt = now; frames = 0; return; }`） |
| 17 | 🟡 | `onFrame` / `requestEnvSwitch` 在页面**未就绪**时也会 `cursor.advance()` + 改 `envLabel`，但 `evalJs` 是空操作 ⇒ 标签与页面错位 | 两处加 `if (webView == null || !documentReady) return` 门控；`onFrame` 同样门控 |

**本轮核对过、确认无误的**：

- 原型文件面：100 文件 / 2,368,460 B；去音频 7 项后 **93 文件 / 2,285,191 B**、deflate **784,753 B**、音频 83,269 B（footsteps 61,637 B）—— 与 §7.8 / §8.5 逐字一致；93 文件构成为 83 js + 7 css + 1 html + 2 json（`mimeOf` 覆盖齐）。
- 原型源码行号：`toy.js:14`、`weather.js:23-30`、`ui/weather.js:4,38`、`runtime.js:5,22,25,27-29,52,58-60,78,92,101`、`walker.js:3,80-89,116-117,137,141-142,146,147,153-158,159`、`walk.js:20-22,39,86,101`、`touch-walk.js:119,173`、`quality.js:25,95,110-120`、`scene.js:10`、`walk.css:71-73`、`landscape.css:69`、`index.html:243`。
- 音频外部调用点仍是 3 处（`showers.js:35` / `creek-leaf.js:66` / `trail-moments.js:133`）+ runtime 自身 `update`/`dispose`，与空壳四方法一一对应；`TrailNature.settings` 定义在 `ui/effects-settings.js:18`（不随音频删除），无 `#settings` 时走默认值分支 —— 离线副本里 `window.TrailSettings` 未定义 ⇒ 永远走默认分支。
- 门禁面：`ParticleBudgetGateTest.parseFactoryMapping` 的正则要求每个主题恰好一条 `VisualizerTheme.X -> …Renderer(` 分支（`mapping.size == entries.size`）⇒ ⑪ 的单行写法成立；新类在 `visualizer/qingcheng/`，**不在** `renderers/`+`photo/` 扫描范围 ⇒ `needsParticleBudget=false` 不会对撞；`EffectFurnitureGateTest ③` 会对每个主题 `create(theme, fakeContext())` —— `QingchengTrailRenderer` 构造只做 `Handler(Looper.getMainLooper())` + `Gson()`（`unitTests.isReturnDefaultValues = true` ⇒ 可过），不覆写 `furniture` 满足「默认家具」断言。
- `AppLog.e/w/i/d` 均带 `throwable: Throwable? = null` 默认参 ⇒ 两参调用合法。
- 单测命令与门禁基线口径（`testDebugUnitTest` / `lintDebug`）与 AGENTS.md 一致。

**仍需注意（未改，属设计取舍）**：

- §7.9 的 ③ 让上下键**都前进**一档（游标单向）；要反向得给 `WeatherCursor` 加 `retreat()`（附录 C 也要补一例）。
- 覆盖层遮蔽是**本机事实**：带 E51 的包要用 §7.9-③ 得在覆盖层手工加一段（不入仓），或做一次 `--Plofi.city=false` 的公开形态构建验证。
- 公开分支舞台的 `renderFps()` / env 标签属「可选 ④」—— 不做的话 A4 的「徽章真实帧率」与 §6.4 的「右下角标签」都只是 logcat 级证据。
- 单测基线会随下一次新增效果再次 +1 —— 落地前先 `grep -n "entries.size" VisualizerThemeTest.kt` 现看现值，⛔ 别照抄本附录的数字。

---

## 附录 G：第四轮审阅记录（2026-12-21）

第四轮按「**当前工作树的副本 + 当前 `main` 源码（`31e47b1`）+ 当前覆盖层文件**」三方重核 ——
第三轮之后副本在 12-21 又被改过（`0ffdb2d` 才把 `docs/mountain-climb/` 整体入仓），
且扁平化改版（`082e2be`）重生成过覆盖层，所以这一轮主要抓**数字与行号的时效性**、以及**漏掉的第二处文件**。
本轮改了 14 处。

| # | 级别 | 问题（实测依据） | 处置 |
|---|---|---|---|
| 1 | 🔴 | **§7.2-⑪ 只改了一份工厂**。`app/src/e51-overlay/ovl/app/src/main/java/com/nasmusic/tv/visualizer/VisualizerRendererFactory.kt` 与 main 那份**同名遮蔽**（`diff` 实测现在只差 `:151` 一行注释，两边都已含 `FOREST_CABIN` 分支）⇒ 漏了覆盖层那份，`lofi.city=true` 的本机构建 `when` 不穷尽、**直接编译失败**，而 CI（无覆盖层）能过 —— 正是 `sync_private_overlay.py` 头部与 main 工厂 `ECO_GLOBE` 注释警告过的分叉 | ⑪ 改为「两份都加」；§7.2 标题 8 → **9 个文件**；M2 内容/DoD 加「`--Plofi.city=true` 也能编过」；§13 回滚首行加「两份工厂」 |
| 2 | 🔴 | **§7.2-⑮ 的 7 项基线有 4 项是 E59 入仓前的旧值**。实测 `VisualizerThemeTest.kt`：`:82 = 33`✓ / `:93 = 30`✓ / `:94 = 30`✓ / `:126 off = 29`（原写 28）/ `:127 on = 30`（原写 29）/ `:137 labels = 33`（原写 32）/ `:145 names = 33`（原写 32）⇒ 照抄这四项会**改错常量、门禁必红** | ⑮ 逐项给出「源码行号 + 实测现值 → 目标值」；附录 F 的历史数字按惯例不改写 |
| 3 | 🔴 | **§7.2-⑭ 的名册口径已过期**：实测 `docs/visualizer-effects-list.md` 已是 `共 33 个效果`、BASIC 9 / **ADV 21** / ULTRA 3，**E58（`:53`）/ E59（`:54`）两行都在**（第三轮写「只到 31 套、缺 E58/E59 两行、ADV 19→21」已不成立）；且 E60 选的是 **ULTRA**，不该动 ADV | ⑭ 重写：只给 ULTRA 段加一行，`33 → 34`、ULTRA `3 → 4`、BASIC/ADV 不动、恒在 `30 → 31`；并列出该文件自身的旧注矛盾（`:59` 29 套 vs `:64` 31 套、`:60` ADV 19 vs `:11/30` ADV 21）一并修 |
| 4 | 🟠 | **全流程缺 docs 两分支一致性这一步**。`scripts/check_doc_parity.py` 逐字节比对 `main` ↔ `feat/e51-private` 的整个 `docs/` 树（实测当前 ✅ 零差异，白名单只有 7 项 E51/E52 上游衍生件），而本方案、`visualizer-effects-list.md`、`technical-overview.md` 全在 `docs/` 下 ⇒ 只在 main 改就会**本机判红**（`DocParityGateTest`） | M4 内容加「文档同步私有分支过 parity」、DoD 加「`check_doc_parity.py` 绿」、§11 验证命令补两条脚本、§13 新增「撤文档」一行 |
| 5 | 🟠 | **两份副本无一致性门禁**：§7.8 用 rsync 把 `docs/mountain-climb/` 拷成 `app/src/main/assets/qingcheng/`，而附录 A-1/A-2 的页面代码 M1 后还会继续在副本里改 ⇒ 真机调试很容易只改一边，形成静默漂移（E59 为此留了「原型 HTML 与 assets 逐字节一致」的单测先例） | §7.8 末尾加「两份副本会漂移」注与门禁建议；M0 DoD 加「与副本逐字节一致」 |
| 6 | 🟡 | §7.4 写「**两处**必须偏离 E54」，但 §10.5 代码块（`:1069`）多写了一行 `mediaPlaybackRequiresUserGesture = false` —— 实测 E54 / E41（`WorldGlobeRenderer`）/ E59（`ForestCabinWebView`）**都没有**这条，且 M1 已删光页面音源 ⇒ 无必要，且与本表自相矛盾 | §7.4 加 ⚠️ 注：建议删该行，否则偏离表要记成三处 |
| 7 | 🟡 | §7.4 DOM Storage 的理由是「关掉后**写入抛异常**」—— 实测副本 10+ 处 `localStorage`（`quality.js:54/63`、`entry.js:13/69`、`effects-settings.js:40/81`、`fps-display.js:54/60`、`trail-journal.js:201/237`）**全部包在 `try/catch` 里** ⇒ 不会抛给上层、不会白屏；真实代价是画质档 / 竖屏偏好 / 拾景进度每次复位 | 该行按实测改写（结论不变，理由修正），并把 key 位置 `:25`、`entry.js:6` 补进去 |
| 8 | 🟡 | **体积数字整体过期一轮**（副本 12-21 又改过）：实测 100 文件 **2,361,845 B**、音频 7 项 **83,078 B**、去音频 **2,278,767 B**、逐文件 deflate **784,250 B**、zipfile 实打包 **795,766 B**、`trail-lettering.js` **1,019,242 / 403,967**。且第三轮的「音频 83,269 B（footsteps 61,637 B）」与另 6 个 JS 实测 21,441 B **不自洽**（61,637 + 21,441 = 83,078）。§8.4 的「2.20 MB」还与 §8.5 的「2.18 MB」互斥（附录 E-9 只修了附录 D 那行） | §2.2 / §7.8 / §8.2 / §8.4 / §8.5 / M0 六处按实测更新，并注明测量时间与差异来源；`three.min.js 747,318 / 185,367`、`post-processing 45,380 / 14,211` 两行新旧一致，未动 |
| 9 | 🟢 | 引用行号漂移（结论不变）：main 舞台 `photoWall?.onFrame(frame())` 实测 **:303**（原写 298-302）、`fpsMeter.onFrame` **:292**（原写 290）、View 分支 `key(active) {` 在 **:611**、`Key.DirectionUp/Down` 在 **:469 / :484**；覆盖层舞台被扁平化重生成后整体 +2：`:366-370`→**:372**、`:561,584,649`→**:563,586,651**、`:249,341-346,1065`→**:251,346-348,1066**、`:320-322`→**:315-324**、`:727-729`→**:727-730** | §7.9 与 §2.2 就地订正；附录 F 的历史记录保留原值 |
| 10 | 🟡 | **副本 README 会被 M1 改成过期文档**：`docs/mountain-climb/README.md:81` 现在明写「自动游览走到终点**会停下，不会循环**，这是原版行为」，而 §5.6 / §11.1 第 3 条要把它改成**淡出 → 回起点 → 淡入、连圈**（玩具模式与展演模式同一条代码路径）；`:46` 起的「本副本的改造 = 3 个文件」与 `:93` 的「99/99 一致、改造后仅 2 个 JS 不同」也会随 §7.1 的 8 处改动全部失效 | M1 行的 DoD 加「同步 README」；落地时把改造清单从 3 条续写到实际条数 |

### 第四轮复核通过（**原样可落地，不用再改**）

- **页面侧锚点全中**：`toy.js:14`（正是 `location.protocol==='file:'||/^(localhost|127\.0\.0\.1|\[::1\])$/` 那行，① 加 `appassets.androidplatform.net` 就改这里）、
  `weather.js:22`（`duration=4.5` 与 §6.2 的「每档 4.5 s」一致）/ `:24-30`（`weatherMenu` 回调即 `set/cycle/label` 的抽取点）、`ui/weather.js:4,38`、
  `walk.js:20-22`（**正好**是音频 7 项所在的清单行）、`:39 TrailQuality.read()`、`:86 TrailNature.create`、`:101 walker.update(dt)`、
  `runtime.js:25 ctx.audio` / `:27-29` 五件套、`walker.js:145-147`（`if(touring)` / `mouseWalk.move(...)` / `station>=260`）与 `:159` 返回 `{controls,access,…}` ⇒ §5.6 循环改写拿得到 `controls`。
- **§7.5-A13 成立**：`vendor/generic/first-person/first-person.js` 确有 `setEnabled(active, { keepPointerLock = false })`，且 `:331` 的 `pointerdown` 首句就是 `if (!enabled || event.button !== 0 || drag) return;` ⇒ `controls.setEnabled(false)` 确实能禁掉拖拽转视角。
- **副本是好的**：90 个 JS（不含 `_source/`）逐个 `node --check` **0 失败**；93 文件构成为 83 js + 7 css + 1 html + 2 json，与 §7.8 / `mimeOf` 口径一致。
- **E54 抄写面全中**：`internal class :58`、`isViewBased :62`、`TICK_MS :68`、`EMA_ALPHA :71`、`FPS_POLL_MS :74`、WebView 段 `:107-114`、禁焦 `:115-121`、`spectrumFrame()` `:333`；`SpectrumContract.BAR_COUNT = 64` ⇒ §10.5 的 16×4 折叠合法。
- **§7.9 三条接线的必要性复核通过**：main 舞台 `renderCtx.update(...)` 只在两个 Canvas 块（`:658` / `:716`，`song?.id` 作为末参在 `:662` / `:720`），**View 分支（`:605-622`）一次都不更新 ctx** ⇒ ①② 必需；
  `requestEnvSwitch` / `currentEnvLabel` / `renderFps` / `EnvLabelBadge` 在 main 舞台 **0 命中** ⇒ ③ 必需、④ 确为可选。
  ⚠️ 顺带确认：`onFrame` 里只做切歌判定、音频仍走 100 ms tick ⇒ **不存在 60 fps 双推 `evaluateJavascript`**。
- **枚举与门禁**：`FOREST_CABIN` 是最后一个枚举项、`"60"` 未被占用 ✓；`ParticleBudgetGateTest.parseFactoryMapping` 要求「每主题恰好一条 `VisualizerTheme.X -> …Renderer(`」⇒ ⑪ 的单行写法合法 ✓；`EffectFurnitureGateTest` 用假 Context 逐主题建渲染器 ⇒ 渲染器**构造里别碰 WebView**（E54 先例：都在 `createView` 里建）✓。
- **构建命令**：`--no-daemon` + `in-process` 与 AGENTS.md 一致（AGENTS.md 7 处 `--no-daemon`）✓。

### 仍需所有者拍板（本轮**没动**，属设计取舍）

1. **E60 = `Tier.ULTRA`** ⇒ `supports()` 要求 `allowFramebuffer`，只有 HIGH 档为真 —— 中低端（MEDIUM / LOW）**在选择器里根本看不到这套**，与 E41 / E54 / E57 同病。
   而 §8.1 又是「页面内部恒置 `prefs.quality='high'`」（与 App 档位脱钩）⇒ 若想「手机 / 中档也能选」，得降到 ADV 并让页面按 App 档位降档。**当前方案是自洽的，只是覆盖面窄**。
2. **§7.9-④（画面上的天气标签）与 `renderFps()` 优先仍标「可选」** —— 不做的后果：A4「徽章真实帧率」与 A6「切天气有反馈」只剩 logcat 证据，真机上「按了上下键但画面没变化」会很难判断是没生效还是渐变没看出来。建议 M3 顺手做掉。
3. **上下键单向**（`WeatherCursor` 无 `retreat()`）、`setTo()` 无调用者 —— 附录 F 已记，v1 保持。
