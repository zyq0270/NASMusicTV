# E60「雨后青城山」频谱效果开发方案

> **状态**：已实施落地（v2.40.4 / 2026-12-21，实施记录见 `docs/technical-overview.md` §10.476–§10.478），**2026-12-23 归档**（原文「未实施」为方案期状态标记，已过期）；**已细化到可开发层次**（逐文件施工图 §7.6–§7.9、里程碑 §11、调试 §12、回滚 §13、单测附录 C）
> **日期**：2026-12-18（裁定同日）；**第三轮**（2026-12-18，附录 F）、**第四轮**（2026-12-21，附录 G）审阅修订
> ⚠️ **第三轮修订要点**：公开分支 `VisualizerStage.kt` **并没有** View 型 `onFrame` / `requestEnvSwitch` / `currentEnvLabel` / `renderFps` 接线
> （那四样只在私有覆盖层 `app/src/e51-overlay/.../VisualizerStage.kt`）⇒ **「舞台一行都不用改」不成立**，
> 新增 §7.9「舞台接线（main 必须补 3 处）」；同时订正枚举插入位置、单测计数、effects-list 口径、画质强制方式等（逐条见附录 F）。
> ⛔ **第五轮（2026-12-21，所有者 7 条裁决落地，逐条见附录 H）**：档位保持 ULTRA ⑥；§7.9-④ 天气标签 + `renderFps()` **转必做** ⑦；> 巡航**改由原型恒速、不再被频谱驱动** ⑧；频谱改驱**雨丝/涟漪/风摆** ⑨；到头循环**去掉淡入淡出、改一行** ⑩；> **APK 内不含玩具模式、不支持浏览器直开** ⑪⑫；⭐ **`docs/archive/mountain-climb/` 完全冻结作对照，改造只落在 `assets/qingcheng/`** ⑬。（连带：§4.1 契约瘦身为 4 个标量、`bars`/`pulse`/`beat`/`bpm` 删除、§7.5 双形态作废、§1.2 与 §9 多条作废或改写。）
> ⭐ **2026-12-22 性能追补（手机 30fps，所有者裁定「直接做激进低档」）**：宿主改注入 `{"quality":"auto","scale":1}` 恢复自动适配；触屏设备起手 `low`（约 72 万像素 / 关 MSAA / 关 Bloom / 阴影 768·1024 / 水面反射 0.25@10Hz / 帧率上限 30），之后按实测帧率自适应升降档（平滑保持当前档上限即试探升一档；升档后掉帧则降回并记住该档失败，不再反复重试）；默认帧缓冲 `antialias:false`。详见 §8.1 与附录 I。
> ⚠️ **第四轮修订要点**（2026-12-21，逐条见附录 G）：① §7.2-⑪ **漏了覆盖层那份工厂** —— 漏了本机 `lofi.city=true` 直接编译不过；
> ② §7.2-⑮ 的 7 处单测基线里 **4 处是 E59 入仓前的旧值**；③ §7.2-⑭ 的 effects-list 口径已过期（文件实测已是 33 套、ADV 21、E58/E59 都在）；
> ④ 全流程缺 **docs 两分支一致性（`check_doc_parity.py`）** 这一步；⑤ 体积数字整体过期一轮（副本 12-21 又改过），已按当前副本重测。
> **裁决**（所有者 2026-12-18 五条 + **2026-12-21 第五轮 ⑥–⑬**，共八条已定）：
> ① 按 E54「生态星球」模式处理（WebView 路线照做，电视端不做兼容）—— §2.4
> ② 巡航到头循环 —— §5.6
> ③ 天气按**顺序推进**，不用哈希 —— §6.2
> ④ **页内无鼠标/触摸操作**：不要「拾景」按钮，歌名/歌词由舞台叠加；**按键交互与 E51「像素城市」/ E52「旷野公路」同款** —— 上下键切天气（不是"零交互"，第五轮 ⑭ 订正措辞）—— §7.5 / §6.4
> ⑤ **公开效果**（内容是公开代码，无授权限制），不设编译期开关 —— §7.2
> **第五轮追加裁决（2026-12-21，所有者拍板）**：
> ⑥ 档位**保持 `Tier.ULTRA`，不降到 ADV** —— §2.4 / §7.2-⑨
> ⑦ §7.9-④ 的**天气标签 + `renderFps()` 优先转为必做**（原「可选」作废）—— §6.4 / §7.9-④ / M3
> ⑧ **自动巡航不由频谱驱动**，按原型恒速巡航（`walkSpeed=1.56`）—— §5.1 废止，见 §5.2
> ⑨ 频谱改驱**雨丝 / 涟漪 / 风摆**等场景元素（原 §5.3 升为频谱唯一落点）—— §5.3
> ⑩ 到头**无感循环**：去掉淡出→复位→淡入整套遮罩，改 `stopTour()`→`startTour()` **一行**—— §5.6
> ⑪ **APK 内不含玩具模式**：打包即展演形态，不做 `?showcase=1` 双形态开关 —— §7.5
> ⑫ **不需要浏览器直开**：不写 `file://` 兜底与页面方向键监听 —— §6.4 / §7.6
> ⑬ ⭐ **`docs/archive/mountain-climb/` 完全冻结**，只作对照基准；所有页面改造落在
>    `app/src/main/assets/qingcheng/` 那份拷贝上（可改造后使用）—— §7.1 / §7.8 / 附录 H
> ⑭ 天气标签放**右下**，与 E51「像素城市」/ E52「旷野公路」同款（`EnvLabelBadge`）；**歌名左下、歌词上方** —— §6.4 / §7.9-④
> ⑮ ⚠️ 措辞订正：本效果**不是「零交互」** —— 触摸/拖拽无效，但**上下键与手机竖滑都能切天气**，
>    交互模型与 E51/E52 **完全同款**（上键下一档、下键同向前进、确认键无动作）—— §6.4 / §7.5 / §9-A13·A15·A17
>    ⇒ 连带：手机竖滑由「可选」升为 **A17 必测**；且 §7.9 的接线需先登记舞台主题常量白名单（见 §7.9-⓪ 与 §7.2-⑱）
> **内容源**：`docs/archive/mountain-climb/`（B 站 Toy `mountain_climb` 的整站离线副本）—— 裁决 ⑬：
> **本轮起它是对照基准，⛔ 不再改动**；运行时改造只在 `assets/qingcheng/` 的拷贝上做（§7.8）。
> **同类先例**：`docs/archive/灯塔频谱效果开发方案.md`（E57，同样是「频谱驱动 + 时间轴」，但走原生 GLES）
> **编号**：`"60"` —— ⚠️ **`"59"` 已被同日另一份方案《E59 林溪木屋 · forest cabin》占用**
> （`docs/archive/森林溪畔小木屋-频谱效果开发方案.md`，枚举 `FOREST_CABIN`）⇒ 本效果顺延到 `"60"`，两者不可同时用 59。
> 枚举里 `50`–`58` 亦已占用（50 千里江山 / 51 像素城市 / 52 旷野公路 / 53 歌词舞台 / 54 生态地球 / 55 街机合集 / 56 磁带 / 57 灯塔 / 58 午夜窗雨）

---

## 〇、结论摘要（先看这段）

1. **效果形态**：不做新渲染管线。把 `docs/archive/mountain-climb/` 这套已能离线跑的三维山路场景**拷进 `assets/qingcheng/` 后改造**
   （裁决 ⑬：副本冻结、改动只落在 APK 那份），用 **WebView 型渲染器**（同 E41「世界」/ E54「生态地球」：WebView + 虚拟资产域 + 100 ms 音频桥）
   挂进舞台；频谱与切歌由宿主推进去，页面只负责表现。
2. **四件事**（第五轮按裁决 ⑧⑨ 重排）：① **自动巡航按原型原样**——恒定 `walkSpeed=1.56`、`lookDown` 俯仰、`glance` 远眺，
   ⛔ **不再被频谱调制**（原「频谱→步速/俯仰/节拍呼吸」已废止）；② **切歌即换天气**（雨后 → 晴天 → 山雾 → 细雨顺序推进，4.5 s 渐变）；
   ③ 频谱只做**环境调制**——雨丝密度（`drizzle`）、落水涟漪（`showers` 的 rings）、风摆（`wind`），⛔ 不做独立 HUD；
   ④ **页内无鼠标/触摸操作** —— 页面里不留任何按钮，**按键交互与 E51/E52 同款**（上下键 / 手机竖滑切天气，确认键无动作），歌名在左下、歌词在上方、天气标签在右下（§6.4）；裁决 ⑪：APK 里根本不存在玩具模式。
3. **代价**：应用侧新增 1 个渲染器类 + 1 个枚举值 + **两份** factory 分支（main + 覆盖层，见附录 G-1）+ **舞台 4 处接线**
   （§7.9：View 型 `onFrame` 推送 / 上下键 → `requestEnvSwitch()` / 首帧前 `renderCtx.songId` 同步 / **④ 天气标签 + `renderFps()`（裁决 ⑦ 已转必做）**）；
   页面侧改造集中在 **`assets/qingcheng/` 那一份**：2 个新文件（桥接 / 频谱）+ 5 处小改（循环 1 行、音频守卫 1 行、去玩具模式与直开兜底）。
   ⚠️ **「舞台一行都不用改」是第二轮及之前的误判**：`onFrame(frame, ctx)` 这条 View 型旁路在**公开分支的 `VisualizerStage.kt` 里并不存在**（只有私有覆盖层有）—— 见 §2.2 与 §7.9。
   APK 增量 **≈ +0.78 MB（+1.4%）**，实测见 §8.5。
4. **效果不带音源**（裁决 ⑥ + 第五轮落实方式改为 ⑬ 配套）：音乐由 App 播放，页面只做视觉 ⇒ 打包时**排除** `src/audio/**`（6 个）
   与 `assets/footsteps.js`，并在 `src/effects/runtime.js:25` 给 `N.sound(...)` 加**一行守卫**（实测无守卫必崩，见 §8.2）。
   原先的「双声叠加」风险从根上消失，**没有非技术风险了**（内容为公开代码，无授权限制，§10 注）。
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
| R2 | ~~用频谱内容进行自动巡航~~ **第五轮改为**：巡航按原型恒速，频谱只调制场景元素 | 巡航见 §5.1（已废止调制）；频谱落点见 §5.3 |
| R3 | **切换歌曲时自动切换天气** | `ctx.songId` 变化 → 天气预设推进，见 §6 |
| R4 | 巡航走到头**无感循环**（第五轮：去掉淡入淡出） | `stopTour()` → `startTour()` 一行，见 §5.6 |
| R5 | 天气与歌的绑定按**顺序推进** | 固定轮转游标，不哈希，见 §6.2 |
| R6 | 页内**不放任何按钮**（不要「拾景」），要歌词/歌名叠加；**按键交互与 E51/E52 一致**（上下键切天气）；APK 内不含玩具模式 | 打包即展演形态，见 §7.5 / §6.4 |
| R7 | **公开效果**，不是私有 | 不设编译期开关，见 §7.2 |
| R8 | 效果**不自带音源**（App 负责放音乐） | 打包排除 7 项 + `runtime.js:25` 一行守卫，见 §8.2 |
| R9 | ⭐ **`docs/archive/mountain-climb/` 冻结作对照**，改造只落在 APK 那份 | 见 §7.8 / §7.1 / 附录 H |

### 1.2 非目标（明确不做）

- ⛔ **不做**独立的全屏频谱柱/环形 HUD。理由：卖点是"走在山里"，柱状图会把它拉回"频谱播放器"的观感；频谱只做**环境调制**（§5.3）。
- ⛔ **不做**整套环境切换（场景 / 地形 / skin 全换）。那是 E52 的语义，E60 只换天气这一维，避免和 E52 抢定位。
- ⛔ **不打包** `_source/` 与 `README.md`（参考物与说明）。⛔ 第五轮追加：**不改 `docs/archive/mountain-climb/` 任何文件**（裁决 ⑬）
  ⇒ 该目录恒等于对照基准，运行时差异只存在于 `assets/qingcheng/`（差异清单见 §7.1）。
- ⛔ **不引入**新的音频分析层。频谱只读 `playerManager.spectrumRepository.frame`（既有唯一写入口）。
- ⛔ **不做**任何页面内交互（拾景、放叶、摇铃、长按行走、拖拽环顾一律停用）。这个效果是**看**的，不是**玩**的。
- ⛔ **不支持浏览器直开**（裁决 ⑫）：不写 `file://` 分支、不写页面自身的 `ArrowUp/ArrowDown` 监听；
  遥控器按键一律由 Compose 舞台路由（§6.4）。同理 ⛔ **APK 内不含玩具模式**（裁决 ⑪）：不做 `?showcase=1` 双形态开关。
- ⛔ **不带音源**：`src/audio/**`（6 个）与 `assets/footsteps.js` **直接删除**，全程不建 `AudioContext`（§8.2）。

---

## 二、现状盘点（都是已核实的事实）

### 2.1 页面侧：三个钩子已经存在，缺的只是"外部可调"

| 能力 | 位置 | 现状 | 缺什么 |
|---|---|---|---|
| 天气切换 | `docs/archive/mountain-climb/src/effects/atmosphere/weather.js:24` | `weatherMenu(access, names, select)` 回调里设 `goal=key`，`update()` 用 `Gorge.smooth` 在 4.5 s 内插值 9 个字段（`sun/sky/haze/mist/wind/rain/drip/cloud/wet`） | `select` 只对 UI 开放，**没有导出函数** |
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
| 页面 83 个 JS 模块里 **50 个用了 `?.` / `??`**（ES2020），**83 个全部用箭头函数** | 本仓库 `docs/archive/mountain-climb/src/` 实测 |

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
│             ├ 100 ms tick → Qingcheng.setAudio({…})   （频谱 → 雨丝/涟漪/风，§5.2）│
│             ├ songId 变化 → Qingcheng.setWeather(key) （切歌换天气）│
│             ├ 500 ms 轮询 → Qingcheng.fps()/ready()/envLabel()/version│
│             └ 上下键 → requestEnvSwitch() → setWeather(cursor.advance())（§7.9-③）│
└───────────────────┬────────────────────────────┘
                    │ evaluateJavascript（字符串，无 JS 接口对象）
┌───────────────────▼────────────────────────────┐
│ WebView  https://appassets.androidplatform.net │
│   /qingcheng/index.html      ← 无参数（裁决⑪） │
│     window.Qingcheng  ← 新增桥接模块            │
│       ├ setAudio(p)      → TrailNature.spectrum │
│       ├ setWeather(k)    → 点 #weather-options 按钮（§7.6-③）│
│       ├ setTour(on)      → 点「自动游览」/ stopTour │
│       ├ fps()            → 500 ms 滑窗          │
│       └ envLabel()       → '山雾'               │
│   场景：three.js 山路（既有 83 个模块，零重写）  │
│   ⛔ 无 cycleWeather / setMode / state（裁决 ⑧⑪⑫）│
└────────────────────────────────────────────────┘
```

**数据流向只有一个**：Kotlin 推 → JS 消费。页面**不回读**音频，也不自己建 `AudioContext`（§8.2）。

---

## 四、数据契约

### 4.1 下行：`Qingcheng.setAudio(p)`

每 100 ms 一次，`p` 为扁平对象（沿用 E41 / E54 的 `{energy,bass,mid,treble}` 形状，便于共用调试工具）。⚠️ **第五轮按裁决 ⑧⑨ 瘦身为 4 个标量**：`pulse` / `beat` / `bpm` / `bars` 已无消费者，整列删除（附录 G-9 的"只收不用"至此彻底清掉）。

| 字段 | 类型 | 来源 | 用途 |
|---|---|---|---|
| `energy` | 0..1 | `frame.energy`（EMA α=0.35） | 雨丝下落速度 `rainSpeed`（§5.2） |
| `bass` | 0..1 | `frame.bass`（EMA） | 落水涟漪强度 `ringGain`（§5.2） |
| `mid` | 0..1 | `frame.mid`（EMA） | 竹叶 / 阔叶风摆 `windGain`（§5.2） |
| `treble` | 0..1 | `frame.treble`（EMA） | 雨丝密度与亮度 `rainGain`（§5.2） |
| `seq` | int | 帧序号 | 丢弃乱序（WebView 慢时的迟到包） |

**体积**：5 个标量 ≈ 90 B / 100 ms ≈ 0.9 KB/s（原 16 浮点 + 8 标量 ≈ 220 B 已随 `bars` 删除而省掉）。⛔ 不要直传 `spectrum[64]`：JSON 体积翻数倍，而裁决 ⑨ 之后页面一个频段都不用。
⛔ **不要**直传 `spectrum[64]`：JSON 体积翻 4 倍，而页面只用到 16 段。

**兜底（照抄 `EcoGlobeRenderer` 的 C44 教训）**：交 JS 前一律 `safeUnit()` —— `isFinite` 检查 + `coerceIn(0,1)`。
`NaN` 一旦进 `gson.toJson` 会抛 `IllegalArgumentException`，把 100 ms 链路整条打死。

### 4.2 下行：控制类

| 调用 | 参数 | 语义 |
|---|---|---|
| `Qingcheng.setWeather(k)` | `k ∈ {after, clear, fog, rain}` | 切天气；非法值忽略，保持当前 |
| `Qingcheng.setTour(on)` | `true` / `false` | 启停自动巡航。APK 里 `onEnter` 后即 `true` 且全程恒 `true`（裁决 ⑧⑪：无手动模式）；保留 `false` 只为 §10 失联降级用 |
| ~~`Qingcheng.cycleWeather()`~~ | — | ⛔ **裁决 ⑫ 删除**：原本只服务"浏览器直开"，App 内宿主走 `setWeather(cursor.advance())` |
| ~~`Qingcheng.setMode(m)`~~ / ~~`setQuality(q)`~~ | — | ⛔ **删除**：无 `walk`/`idle` 手动语义（裁决 ⑧⑪）；画质改由宿主在 `onPageStarted` 写 `localStorage["qingcheng-quality-v1"]`（`{"quality":"auto","scale":1}`，2026-12-22 性能追补后已由 `high` 改为 `auto`，见 §8.1 / 附录 I） |

### 4.3 上行：页面回报

| 调用 | 返回 | 用途 |
|---|---|---|
| `Qingcheng.fps()` | 数字（500 ms 滑窗，无帧时为 0） | `renderFps()` |
| `Qingcheng.envLabel()` | 字符串，如 `'山雾'` | `currentEnvLabel()` |
| ~~`Qingcheng.state()`~~ | — | ⛔ 裁决 ⑫ 删除（原本给浏览器 Console 手测用）；调试改看 logcat（§12.1） |

### 4.4 版本与兼容

`window.Qingcheng.version = 1`（host.js 无条件创建 —— 虽然裁决 ⑫ 不再支持浏览器直开，但桥接模块仍独立成文件，便于 §7.6 与场景代码隔离）。宿主进页后在 500 ms 轮询里取
`(window.Qingcheng&&Qingcheng.version)||0`（§7.7 `poll()` 的 `apiVersion`）：
`version !== 1`（脚本加载失败 / 旧资源）⇒ **不推任何音频**，只显示场景（降级为"能看不能动"），并在 `AppLog.w` 记一条 —— 避免旧资源配新宿主时静默错位。
⚠️ 这个握手**只在 `poll()` 里做一次就够**（不需要在 `onPageFinished` 里单独 `evaluateJavascript`）：`poll()` 由 100 ms tick 驱动、`documentReady` 之后才跑。

---

## 五、巡航与频谱的作用边界（第五轮重写）

> **裁决 ⑧**：自动巡航**不由频谱驱动**，按原型原样跑。
> **裁决 ⑨**：频谱改驱**雨丝 / 落水涟漪 / 风摆**——原 §5.3「频谱条长在场景里」升为唯一落点。
> **裁决 ⑩**：到头**无感循环**，⛔ 去掉淡出→复位→淡入整套遮罩，改**一行**。
> 三条合起来，本章比第四轮**减掉约一半代码**：无 `mod` 参数、无 fade 层、无 wrap 状态机。

### 5.1 巡航按原型原样（⛔ 不再被频谱调制）

| 量 | 原型真值 | 依据（副本行号 = APK 那份行号，改动前一致） |
|---|---|---|
| 步速 | 恒 `walkSpeed = 1.56`（station/s） | `src/player/walker.js:3` |
| 推进 | `station += walkSpeed * dt`，⛔ 不乘任何系数 | `walker.js:81` |
| 上限钳位 | `station = Math.min(station, 260)` | `walker.js:82` |
| 俯仰 / 远眺 | `incline − lookDown − .21*log − touring?.31*cataract` | `walker.js:100-103` |
| 终点语义 | `station 260` = **正好 10 段**（每段 `length=26`） | `walker.js:147`、`src/world/route/spline.js:3` |

⛔ **随裁决 ⑧ 一并作废**（照旧方案写就是多余代码）：

- `mouseWalk.move(step, 1, false, mod)` 的第 4 参 `mod` —— 签名不动，保持 `move(Math.min(maxDelta,dt))`（§7.6-D 作废）
- `speed` 的变化率限幅 `|Δspeed| ≤ 0.9/s`、`pitchBias` 的钳制区间 —— 都随 §5.1 废止
- 附录 A-2 的 `speed()` / `pitch()` 两个出口 —— 删掉，只留 `gains()`
- `bpm` 退回 40 的"步频"逻辑、`pulse` 呼吸脉冲 —— 无消费者，从契约删除（§4.1）

⚠️ 顺带订正一个**本轮被反复误述的事实**：原型自己**不会**循环。`walker.js:147` 是 `if(station>=260)stopTour()`，
无参调用使 `stopTour` 里 `event?.target?.closest?.(...)` 短路为假 ⇒ 走到头 `touring=false` **停住**；
副本 `README.md:81` 也是同口径（"走到终点会停下，不会循环，这是原版行为"）。
⇒ 循环是**本效果新增的行为**（裁决 ⑩），落地见 §5.6；"按原型巡航"与"到头循环"并不冲突，但别把它当成原型自带。

### 5.2 频谱落点：雨丝 / 涟漪 / 风摆

四个落点全是**每帧重算的现成表达式**，乘一个系数即可，零新增粒子系统、零新增 draw call（§8.3）：

| 元素 | 文件:行 | 原型表达式 | 改为 | 驱动源 |
|---|---|---|---|---|
| 细雨密度与亮度 | `src/effects/rain/drizzle.js:48` | `strength.value=weather.rain*weather.exposure*settings.rainfall` | `… * g.rain`，`[0.75,1.25]` | `treble` |
| 雨丝下落速度 | `src/effects/rain/drizzle.js:51` | `clock.value=time` | **累计相位**：`phase+=dt*g.rainSpeed; clock.value=phase`，`[0.9,1.3]` | `energy` |
| 落水涟漪强度 | `src/effects/rain/showers.js:33` | `const fade=visibility(p,15)*ctx.weather.drip` | `… * g.ring`，`[0.7,1.4]` | `bass` |
| 风摆（竹叶/阔叶） | `src/effects/runtime.js:55` | `wind.update(t,settings.wind*ctx.weather.wind)` | `… * g.wind`，`[0.7,1.3]` | `mid` |

> 雨丝本就有开关兜底：`drizzle.js:49` 的 `mesh.visible = strength.value > .003` ⇒ 乘完系数后**不需要**额外判空。
> 涟漪另有两个上游开关：`showers.js:28` 的 `v.rings` / `v.drips && v.volume`（来自 `effects-settings.js:6`），
> 关掉时乘任何系数都无意义 —— 属正常降级，不是 bug。

> ⛔ **雨速只能乘 `dt` 累计相位，不能乘绝对时间 `time`**（2026-12-22 复审 P2）：`time` 是只增不减的
> `totalTime`，写成 `time*g.rainSpeed` 后瞬时速度变成 `gain + t·dg/dt` —— 会话越久，同样幅度的增益抖动
> 造成的相位跳越大（60 s 时一次 0.05 的抖动 ≈ 3 个单位相位，正常一帧才 0.16），雨丝会乱跳/闪烁。
> 正确写法（已落地）：`dt=time-last; phase+=dt*g.rainSpeed; clock.value=phase`（`dt` 封顶 0.1 s，
> 与 `walk.js` 的 `totalTime` 累加口径一致）。其余三处（`rain` / `ring` / `wind`）乘的是振幅，不是时间，不受影响。

⛔ **覆盖顺序是这里最容易静默失效的地方**：`weather.values.{rain,drip,wind}` 每帧都会被 `weather.update()`
（`runtime.js:54`）用天气插值结果**整体重写**（`weather.js:38-40` 的 `for(const k of fields)values[k]=Gorge.mix(...)`）。
⇒ 四个 gain 必须在 `weather.update(t)` **之后**、`wind.update` / `drizzle.draw` / `showers` **之前**读取；
`runtime.js:54` 之后（`prepare()` 内）取一次 `N.spectrum.gains()` 存进局部 `g` 是唯一正确落点。
⛔ **绝不能**在 `Qingcheng.setAudio()` 回调里直接写 `weather.values.rain *= …` ——
那样写进去的值下一帧就被覆盖，表现为「频谱毫无反应」而**不报任何错**，是最难查的一类哑 bug。

✅ 因此职责切分是：`TrailNature.spectrum`（新增）只在 `push(p)` 里做 EMA + 钳制并**只暴露 `gains()`**，
页面自身从不写 `weather.values`；`runtime.js` 每帧读一次。这样天气系统与频谱调制**互不拥有状态**。

（原 §5.3「按 16 段分配 bars」的方案随 `bars` 删除一并作废：裁决 ⑨ 只要雨丝 / 涟漪 / 风摆三类，不需要细粒度频谱。）

### 5.3 平滑与钳制

两级平滑的口径不变（宿主每 100 ms 一包 EMA α=0.35，页面 `push()` 再走一次一阶低通 α≈0.25），
三条禁令仍然有效：

- ⛔ 页面侧不要写成按**帧 dt** 衰减（`e += (t-e)*(1-Math.exp(-dt/0.35))`）：那段衰减是**每包一次**、包间隔固定 0.1 s，
  按帧算等于把时间常数缩短约 6 倍（一帧一次 ≈ 60 Hz）。
- ⛔ 不要直接用 `frame.bass` 当幅度：它是峰值跟随归一化值，**每个鼓点恒为 1.0**（`AudioFrame.kt:36-44`）。
  本方案只需要"有 / 没有"强弱，用 `bass` 即可；要强弱层次再引 `bassRaw`。
- ⛔ 不要用 `spectrum`（显示通道，已 gamma）驱动调制：强弱差异会被压扁（`AudioFrame.kt:11-14`）。

钳制：四个 gain 全部在**页面侧** `push()` 内钳到各自区间（宿主 `safeUnit()` 只保证入参 0..1），
`gains()` 返回前再兜一次 `Math.max`，避免 `weather.exposure`（`weather.js:52` 的屋檐遮蔽衰减）把雨丝压到 0 时整片消失。

### 5.4 没有"接管"这一层（裁决 ④⑪）

原版是 `手动 > 自动巡航 > 频谱` 三层。APK 那份**只有自动巡航**：

| 输入 | 行为 |
|---|---|
| 点击 / 长按 / 拖拽 / 摇杆 | ⛔ 全部无效（宿主 `setOnTouchListener` 吞触摸，见 §7.4） |
| 上下键 | 切天气（§6.4，经 Compose 舞台路由） |
| 其余按键 | 无效 |
| `setTour(false)` | 仅 §5.5 失联降级时用 |

⛔ 这不是"简化"，是**效果形态**：电视上遥控器随手一按就会落到页面，原版"一碰就停"等于"画面突然站住不动"。

### 5.5 失联 / 暂停降级

| 状态 | 表现 |
|---|---|
| App 暂停 / 宿主不再推包 | 页面 800 ms 无包判定失联 ⇒ 四个 gain 平滑回落到 1.0（雨丝/涟漪/风摆回到原值），**巡航照常推进**（⛔ 不能停，否则用户以为卡死） |
| 全曲静音（`energy≈0`） | 四个 gain 落在各自区间下端（雨丝变稀、涟漪变弱），画面变安静但不停 |
| `setAudio` 抛错 / `version` 不匹配 | 不推音频（§4.4），只剩"巡航 + 切歌换天气"，画面仍是完整效果 |

⛔ 原「页面被单独双击打开也照常工作」这一行**已删除**（裁决 ⑫）：APK 外的浏览器直开不再是支持范围，
对照验收请直接用 `docs/archive/mountain-climb/` 那份冻结副本（§7.8）。

### 5.6 到头无感循环（裁决 ⑩：一行）

改在 **`app/src/main/assets/qingcheng/src/player/walker.js`**（⛔ 不改 `docs/archive/mountain-climb/`，裁决 ⑬）：

```js
// before（原型 :147）
if(station>=260)stopTour();
// after（无感循环）
if(station>=260)startTour();
```

`startTour()`（`:133-140`）本身已完成复位 —— `touchWalk.stop()` → `place(0)` → `station=0;offset=0` →
`touring=true` → `mouseWalk.move(0)` → `controls.syncFromCamera()` → `classList.add('touring')`。
⇒ **`touring` 全程不被关闭**，下一帧照常推进，不需要任何额外状态机。

随之**整块作废**（第四轮 §5.6 / §7.6-C、D 里这些都不要再写）：

- `#trail-fade` DOM 节点、`canvas.after(fadeEl)`
- `styles/walk.css` 追加的 `#trail-fade{…}` 规则（⇒ **§7.1 少一个 CSS 改动**）
- `wrap` / `fade` / `WRAP_FADE` 三态与 `stepWrap(dt)` 整段
- `update()` 里 `if(wrap===0)` 的推进冻结、`stopTour()` 里的 fade 复位
- `rewind()` 新函数（`place(0)` + 归零 `station/offset`）—— `startTour()` 已经全做了

✅ **仍要确认的一件事**（原方案靠 `onRewind` 回调处理，现在回调没了）：传送后水面反射缓存 `capture` 的陈旧帧。
`capture` 是 `walk.js:32` 的局部变量，walker 摸不到。流式重建由 `world.revision` 变更自动触发
（`runtime.js:52` 的 `if(syncedRevision!==world.revision)sync()`，第四轮已核实），**反射缓存不在**这条链上。
⇒ M1 自测时盯一次「绕回起点的第一帧水面」；若有一帧陈旧反射，最小改法是
`if(station>=260){startTour();onRewind?.();}` 并只保留 `onRewind` 这一个回调（仍**不需要** fade 层）。

⚠️ 观感如实记录（别写进对外宣传）：起点与终点隔着整条路线，硬跳是**一次可见瞬移**。
裁决 ⑩ 用「零 DOM / 零 CSS / 零状态机 / 少一个文件改动」换掉它。若真机上太刺眼，回退路径就是第四轮的淡入淡出（在 git 历史里，`31e47b1`）。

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

### 6.4 标签与按键交互（第五轮按裁决 ⑦⑫⑭ 重写）

#### 按键交互口径 —— **与 E51「像素城市」/ E52「旷野公路」完全同款**（裁决 ⑭）

⛔ 本效果**不叫"零交互"**：触摸/拖拽零操作，但**按键是有效果的**，交互模型直接对齐既有两套：

| 输入 | E51 像素城市 | E52 旷野公路 | **E60 雨后青城山** |
|---|---|---|---|
| 遥控器**上键** | `lofiCityCursor.requestSwitch()`（切城） | `requestEnvSwitch()`（切景色） | `requestEnvSwitch()` → **下一档天气** |
| 遥控器**下键** | 同上（也前进） | 同上（也前进） | **同向、都前进一档**（单向游标，4 档循环） |
| 手机**竖滑** | 同块内 `lofiCityCursor.requestSwitch()` | 同块内 `…requestEnvSwitch()` | 同块内加一条（⛔ 不许新开第二个 detector，见 §7.9-③） |
| 确认键（Enter/Center） | 无动作 | 无动作 | **无动作**（E56 磁带走带除外） |
| 触摸 / 拖拽 / 摇杆 | 原生 GLES 自管 | 原生 GLES 自管 | ⛔ 全部无效（宿主吞触摸 + 页面不注册） |

- 唯一通路：舞台路由 → 渲染器 `requestEnvSwitch()` → `cursor.advance()` → `evalJs("Qingcheng.setWeather(key)")`。
  ⚠️ 公开分支舞台**没有**这条路由（`Key.DirectionUp/Down` 只处理 磁带 / 歌词舞台 / 千里江山）⇒ 按 §7.9-③ 补。
- 页面自己**绝不监听**方向键 —— 遥控器焦点必须留给 Compose（否则返回键 / 切效果全失效）。
- ⛔ **浏览器直开的兜底监听已删除**（裁决 ⑫）：不写 `ArrowUp`/`ArrowDown` → `weather.cycle()`，
  也不要"attach 过就停用"的判断；`Qingcheng.cycleWeather()` 同步从契约删除（§4.2）。
- 上下键都前进一档：要反向需给 `WeatherCursor` 加 `retreat()`，v1 不做（E52 同样是单向）。
- 手动与自动**共用一个游标**（§6.2）：手动切到 `fog`，下一首歌自动走 `rain`。

#### 画面叠加层布局（裁决 ⑦⑭：与 E51/E52 同位）

| 元素 | 位置 | 出处 | E60 怎么办 |
|---|---|---|---|
| **歌词** | **上方** | 舞台 `LyricTopBar`（`furniture.lyricTopBar != false`，`VisualizerStage.kt:783`） | 默认即开，⛔ 不覆写 `furniture` |
| **歌名 + 艺术家** | **左下** | 舞台 `SongInfo`（`:873`，`furniture.songInfo != false`） | 默认即开，⛔ 不覆写 |
| **天气标签** | **右下** | E52 的 `EnvLabelBadge`（覆盖层 `:1321-1337`，`theme == HIGHWAY` 时 `:1066` 渲染） | ⭐ **复用同一个 composable**，把显示条件扩成 `HIGHWAY \|\| QINGCHENG_TRAIL`（§7.9-④） |

⚠️ **别照 E51 的 `LofiCityCard` 做**：那是独立文件（`ui/components/LofiCityCard.kt:53`）的**多行卡片**，
自带 `CityRegistry`、250 ms 轮询 `cursor.cityId` 与过场显隐 —— E60 只是**一个档名**（雨后/晴天/山雾/细雨），
用 E52 的单行 `EnvLabelBadge` 才是同款；两者的**共性**是方位（`Alignment.BottomEnd`）、
只在对应主题显示、低频轮询、空串不渲染。E60 按这套来。

- 样式参数**一律沿用 E52，不要自创**：`12.sp` / `Color(0xFFE8E8E8)` / `maxLines=1` /
  底色 `Color.Black.copy(alpha = 0.45f)` / `CornerRadius(6.dp)` / `padding(horizontal = 8.dp, vertical = 3.dp)`；
  外边距 `align(BottomEnd)` + TV `bottom=12.dp, end=20.dp`，手机 `bottom = bottomStripPx + 12.dp, end = 20.dp`。
- 标签值来源（推荐 a）：渲染器自己维护 —— `setWeather(key)` 时写 `envLabel`，`currentEnvLabel()` 直接返回。
  这正是 E52 的做法（`HighwayRenderer.kt:120 override fun currentEnvLabel() = HighwayGlHolder.lastEnvLabel`），
  舞台用**现成的 2 Hz 轮询**取（覆盖层 `:343-354`），⛔ 不需要额外 evalJs。
  - b（仅排障）：轮询 `Qingcheng.envLabel()`，页面从 `#trail-weather` 的 `title`「当前天气 · 雨后」读（`weather.js:22`）
    —— 多一次 evalJs 且首帧前有空窗，只在怀疑 Kotlin/JS 游标不同步时用。
- ⭐ **`renderFps()` 同样必做**（裁决 ⑦）：舞台优先采用渲染器上报的真实帧率。
  依据 `VisualizerRenderer.kt:46-56` —— View 型有独立渲染循环，Choreographer 口径会显示「59 fps 但画面很卡」的假数。

---


## 七、改动清单

### 7.1 页面侧（10 处，**全部落在 `app/src/main/assets/qingcheng/`**；⑩ 为 2026-12-22 性能追补）

> ⭐ **裁决 ⑬（第五轮）**：`docs/archive/mountain-climb/` **完全冻结**，只作对照基准；下表所有"文件"路径都相对
> `app/src/main/assets/qingcheng/`。改造方式 = 先原样拷贝（§7.8），再在那份拷贝上改。
> 好处：对照物永在、diff 即改造清单；代价：⚠️ 两份**必然不一致** ⇒ 第四轮附录 G-9 提的"逐字节一致断言"
> **作废**，改为**差异清单断言**（§7.2-⑰）。

| # | 文件 | 改动 | 风险 |
|---|---|---|---|
| ① | `src/platform/toy.js:14` | 跳过名单加 `appassets.androidplatform.net`（与既有 `file:`/`localhost` 并列） | 低。多一个 host 判断 |
| ② | `src/platform/host.js`（**新增**） | `window.Qingcheng` 桥接：`setAudio` / `setWeather` / `setTour` / `ready` / `fps` / `envLabel` / `version=1`。⛔ 无 `cycleWeather`/`setMode`/`state`（§4.2–4.3） | 低。纯新增 |
| ③ | `src/effects/spectrum.js`（**新增**） | `TrailNature.spectrum(ctx)`：EMA + 钳制，⛔ **只导出 `gains()`**（返回 `{rain, rainSpeed, ring, wind}`）—— `speed`/`pitchBias` 随裁决 ⑧ 删除 | 中 |
| ④ | `src/effects/atmosphere/weather.js:24-30` | 把设 `goal` 的闭包抽成 `set(key)`（+ `label()`），`return {values, update, set, label}`。⛔ 不需要 `cycle()`（裁决 ⑫） | 中。**必须同时保留 `values` 字段名** |
| ⑤ | `src/player/walker.js:147` | ⭐ **仅一行**：`stopTour()` → `startTour()`（§5.6）。⛔ **不改** `move()` 签名、不加 `mod` 参数（裁决 ⑧） | 低 |
| ⑥ | `src/effects/runtime.js:25` + `:54` | `:25` 加**音频守卫** `ctx.audio=N.sound?N.sound(ctx,status):null;`（配合 §8.2 排除音源）；`:54` 之后取 `const g=N.spectrum?N.spectrum.gains():ONE`；把 4 个 gain 乘进 §5.2 的 `wind.update` / `drizzle` / `showers` 表达式 | 中。顺序见 §5.2 警告 |
| ⑦ | `src/app/walk.js:20-22` + `:86` + `:101` | ①删掉音频 7 项模块名（§8.2）；②`TrailNature.create` 前注入 `spectrum`；③首帧后**无条件** `walker.startTour()`（裁决 ⑪：无 `?showcase=1` 判定） | 中。漏 ① 会 404 噪声 |
| ⑧ | `src/ui/weather.js:4` | 取不到 `#stage .trail-walk-actions` 时直接 `return`（展演形态没有操作栏） | 低。**漏了启动即白屏** |
| ⑨ | `index.html` + `styles/showcase.css`（**新增**） | `index.html`：加 1 个 `<script>`（host.js，排在 `src/app/quality.js` 之后、`walker.js` 之前）+ 1 个 `<link>`（showcase.css）。⚠️ 2026-12-22 复审：`spectrum.js` 的 `<script>` **只留在 `walk.js:20` 的 `loadLocalScripts` 里**（`walk.js:9` 的 `window.TrailNature={}` 会清掉 `index.html` 那份 ⇒ 多写一行等于白载）。`showcase.css`：隐藏 `#tools` / `.trail-walk-actions` / `#trail-journal` / `#trail-walk-hint` / `#trail-follow` | 低 |
| ⑩ | `src/app/quality.js` + `src/app/walk.js`（**2026-12-22 性能追补**） | `quality.js`：`startingLevel()` 触屏起手 `low`；`low` 档 720000 px / `samples 0` / `bloom:false` / `maxFps:30` / 水面 `.25@1/10`；`medium`/`high` 加 `maxFps:30`/`60`；`ultra` 不锁帧（`maxFps:0`）；帧限速器按当前档位取 `maxFps`；触屏同样自适应升降档（headroom 按当前档 `maxFps` 判定：30→≥27、60→≥55；降档后 `ceiling` 记住该档失败，不再反复重试）。`walk.js`：`antialias:false`、按档位开关 post Bloom、启动日志打印 GPU/档位/缓冲尺寸 | 低。仅配置与限速；改动文件已加入 `QingchengAssetDiffGateTest` 的 `ALLOWED_MODIFIED` |

⛔ **模块加载顺序有硬依赖**（`src/app/modules.js` 的 `scripts` 数组）：`spectrum.js` 必须排在
`src/effects/runtime.js` 之前，否则 `TrailNature.spectrum` 未定义 ⇒ 页面白屏。
真正按序加载由 `walk.js:20` 的 `loadLocalScripts` 数组决定 —— ⚠️ **只加这一处**（2026-12-22 订正：
`walk.js:9` 的 `window.TrailNature={}` 会清掉 `index.html` 先载的那份 ⇒ 在那里再写一条 `<script>` 是白载，
已从 `index.html` 删掉）。（`walk.js:85` 的 `loadLocalScripts(['src/app/walk.js'])` 是另一条链。）

⛔ **随裁决 ⑧⑩⑫ 作废的原页面改动**（第四轮 §7.6 里这些不要再实现）：
`walker.move()` 的 `mod` 第 4 参、`#trail-fade` DOM 与 `walk.css` 追加规则、`wrap`/`fade`/`stepWrap` 状态机、
`rewind()` 新函数、`showcase.js` 整个文件（改 ⑨ 的 CSS + 无条件 startTour）、
`host.js` 里的 `ArrowUp/ArrowDown` 兜底、`weather.cycle()`。


### 7.2 应用侧（**11 处**，含 2 个单测 + 舞台 + 覆盖层工厂 + assets 拷贝；⑪ 是两份）

| # | 文件 | 改动 |
|---|---|---|
| ⑨ | `app/src/main/java/com/nasmusic/tv/data/model/AppSettings.kt` | 枚举**末尾**（`FOREST_CABIN(...)` 之后、`;` 之前）加 `QINGCHENG_TRAIL(R.string.visualizer_theme_qingcheng, "雨后青城山", Tier.ULTRA, "60", needsParticleBudget = false)`。⚠️ **不是**接在 `RAIN_ON_GLASS` 之后 —— E59 `FOREST_CABIN` 已经占在 `"59"` 上，现在 `RAIN_ON_GLASS` 后面紧跟的就是它 |
| ⑩ | `app/src/main/res/values/strings.xml` + `values-en/strings.xml` | `visualizer_theme_qingcheng` |
| ⑪ | `.../visualizer/VisualizerRendererFactory.kt` **＋ 覆盖层同名那份** `app/src/e51-overlay/ovl/app/src/main/java/com/nasmusic/tv/visualizer/VisualizerRendererFactory.kt` | `when (theme)` 里**最后一个分支**（`FOREST_CABIN -> ForestCabinRenderer(context)`）之后加 `QINGCHENG_TRAIL -> QingchengTrailRenderer(context)`（单行；记得给上一行补逗号、补 import）。⛔ **两份都要加**：`lofi.city=true` 时覆盖层那份**遮蔽**仓库那份，漏了就 `when` 不穷尽 ⇒ **本机编译失败、CI 却能过**（`sync_private_overlay.py` 头部警告的正是这种分叉；main 工厂 `ECO_GLOBE` 注释也写了这条）。实测两份现在**只差 `:151` 一行注释**，且都已含 `FOREST_CABIN` ⇒ 照 E59 先例（`ForestCabinThemeWiringTest.主工厂与覆盖层工厂都有分支`）同步 |
| ⑫ | `.../visualizer/qingcheng/QingchengTrailRenderer.kt`（**新增**） | 仿 `EcoGlobeRenderer`：WebView + 虚拟资产域 + 100 ms tick + `onFrame` |
| ⑬ | `app/src/main/assets/qingcheng/**`（**新增**） | `docs/archive/mountain-climb/` 的**原样拷贝**（排除 `_source/`、`README.md`），然后**只在这份拷贝上**实施 §7.1 的 9 处改造（裁决 ⑬）⇒ 两目录**有意不一致**，差异清单见 ⑰ |
| ⑭ | `docs/visualizer-effects-list.md` | ✅ **第四轮实测**：该文档**已经是 33 套**（`:7` `共 33 个效果`、BASIC 9 / **ADV 21** / ULTRA 3，且 **E58 在 `:53`、E59 在 `:54`**）⇒ 落地只需**给 ULTRA 段加 E60 一行**：总数 `33 → 34`、ULTRA `3 → 4`、**BASIC / ADV 不动**（E60 是 ULTRA，不进 ADV 段）。「门控的三个特殊项」`:128`「其余 **30** 套恒在列表里」按 34 重算（34 − 照片墙 − E51 − E52 ⇒ **31 套恒在**）。⚠️ 顺带修该文件**自身的旧口径矛盾**：`:59`「公开版可选 = 29 套」与 `:64`「公开版可选 = 31 套（= 33 − E51 − E52）」冲突、`:60`「31 套 / ADV 19 套」与 `:11`/`:30`「ADV 21 套」冲突（E58/E59 入仓时只更新了表头与行，没更新注）|
| ⑮ | `app/src/test/java/com/nasmusic/tv/data/model/VisualizerThemeTest.kt`（**漏掉则门禁必红**） | 7 处硬编码断言各 +1 —— ✅ **第四轮按当前源码逐行实测**（E59 已入仓；括号即测试里的行号）：`:82 entries.size` **33 → 34**；`:93 selectable.size` **30 → 31**；`:94 selectable.distinct().size` **30 → 31**；`:126 off.size` **29 → 30**；`:127 on.size` **30 → 31**；`:137 labels.distinct().size` **33 → 34**；`:145 names.distinct().size` **33 → 34**。三处 `lofiInList + highwayInList + arcadeInList` 开关补项**保持不动**。（⚠️ 第三轮写的 off **28**、on **29**、labels **32**、names **32** 是 **E59 入仓前**的旧值，照抄必红 —— 附录 G-2）|
| ⑯ | `app/src/main/java/com/nasmusic/tv/ui/components/VisualizerStage.kt` | **补舞台接线（§7.9）**：View 型 `onFrame` 推送 + `renderCtx.songId` 同步 + 上下键 → `requestEnvSwitch()`（可选：`renderFps()` 优先 / env 标签）。⚠️ 公开分支**必须改**；本机带 E51 的构建被覆盖层遮蔽（§7.9 末）。✅ 第四轮实测插入点：`photoWall?.onFrame(frame())` 在 **:303**、`key(active) {` 在 **:611**、`Key.DirectionUp` / `Key.DirectionDown` 在 **:469** / **:484**（§7.9 已按裁决 ⑦ 扩为 **4 处**） |
| ⑰ | `app/src/test/java/.../QingchengAssetDiffGateTest.kt`（**新增，第五轮**） | 断言 `assets/qingcheng/` 相对 `docs/archive/mountain-climb/` 的差异 ⊆ **§7.1 的 10 处 + 3 个新增文件 + 7 个排除项**（`src/app/quality.js` 于 2026-12-22 加入 `ALLOWED_MODIFIED`）；并断言 `docs/archive/mountain-climb/` 未被改动（裁决 ⑬ 的冻结契约）。⛔ 取代第四轮 G-9 的"逐字节一致"建议（那条已作废） |
| ⑱ | `app/src/test/java/com/nasmusic/tv/visualizer/VisualizerStageThemeAgnosticGateTest.kt`（**第五轮新增，漏则必红**） | 把 `QINGCHENG_TRAIL` 加进 `ALLOWED_THEME_CONSTANTS`（`:46-54`）并登记理由 —— §7.9 的 ③④ 要在舞台源码里写这个常量，而该门禁要求"舞台里的主题常量 ⊆ 白名单"；测试树不被覆盖层遮蔽 ⇒ **两分支共用同一份**，要同步。详见 §7.9-⓪ |

> **落地补充（2026-12-21，全量单测与无覆盖层编译发现的 4 处漏项，方案未列）**：
> - `StarrySkyTest` `⑥ 注册链 枚举 工厂 计数三处一致` 硬计数 `33 → 34`（与 `VisualizerThemeTest` 同类的第二处硬编码总数）；
> - `ForestCabinThemeWiringTest` `效果名册收录 E59` 断言 `共 **33** 个效果` ⇒ `34`；
> - `UpstreamOriginalsHygieneTest` 白名单加 `assets/qingcheng/`（所有者 2026-12-18 已确认该页为公开代码、无授权限制，见 §十 内容来源注）；
> - `main` 的 `VisualizerRendererFactory.kt` 自 916ab2b 起 import 了只存在于私有分支/覆盖层的 `LofiCityRenderer` / `HighwayRenderer` ⇒ **无覆盖层编译必红**（公开构建编不过）。已把 `LOFI_CITY` / `HIGHWAY` 两条分支恢复为公开兜底 `CircularRingRenderer()` 并删掉两条私有 import（覆盖层那份工厂保持真实现 + E60 分支不变）。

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
app/src/main/assets/qingcheng/     ← 运行时真身（可改造，§7.1）
├── index.html            ← 加了 2 个 <script> + 1 个 <link>（§7.1-⑨）
├── config/               ← process.json / process-offline.js / toy.json
├── src/  styles/  vendor/  assets/   ← 92 个资源（音频 7 项已排除，§8.2）
│   └── platform/host.js  effects/spectrum.js  （新增）
│   └── styles/showcase.css                    （新增）

docs/archive/mountain-climb/               ← ⛔ 冻结对照基准（裁决 ⑬，git 已跟踪，一个文件都不动）
```

- ⛔ **不要**带 `_source/`（含 B 站壳页与原始入口，纯参考物）与 `README.md` 进 assets。
- ⛔ **不要用 `file://` 加载**：`shouldInterceptRequest` 只服务虚拟域；`file://` 还会触发 `setAllowFileAccess` 安全告警。
  ⚠️ 连带结论（裁决 ⑫）：既然 APK 不走 `file://`，§7.1-① 的 `toy.js:14` 跳过名单里**虚拟资产域是必需项**，
  原来那句 `file:` 判断只是"顺带复用"，⛔ 不要为它写任何新逻辑。
- 入口路径 `$ASSET_BASE/qingcheng/index.html`（**无查询参数** —— 裁决 ⑪ 已废 `?showcase=1`），
  与 E41/E54 同一套 `shouldInterceptRequest` 实现。v1 先各写各的，不动 E41 已验收代码（`EcoGlobeRenderer.kt:41-46` 同类取舍）。
- ⭐ **两份不一致是设计意图**：任何"assets 与 docs 副本应当逐字节相同"的断言都是错的（附录 G-9 的该建议已作废）。
  正确做法是 §7.2-⑰ 的**差异清单**：`diff -rq` 出来的差异必须 ⊆ §7.1 的 10 处 + §8.2 的 7 个排除项。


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
| 13 | `renderFps() = lastFps` | 312 | ⭐ **必做**（裁决 ⑦）：覆写 + 按 §7.9-④ 让舞台优先采用它。⛔ 不覆写 = 徽章显示 59 fps 但画面很卡（`VisualizerRenderer.kt:46-56` 记的 E52 真机教训） |
| 14 | `tick` 用 try/finally 重排程（N10：一次异常就永久停摆） | 316-329 | 同 |
| 15 | `ema()` / `safeUnit()` NaN 免疫（C44：NaN 进 gson 会抛异常打死整条链） | 356-363 | 同 |

**三处必须偏离 E54**（照抄会坏）：

> ✅ 第四轮那条「代码块里多写了 `mediaPlaybackRequiresUserGesture = false`」的疑问，> 第五轮按裁决 ⑥⑬ 一并定案：**删掉这行**（E54 / E41 / E59 都没有，且音源已排除、页面无 `<audio>`），> 第三处偏离改用下面这条 `setVolume`。
> 且 M1 已把页面音源删光（`<audio>` 也没有）⇒ **无必要**，建议删掉；要保留就得把本表改成「三处偏离」。

| 偏离 | E54 的做法 | E60 必须改成 | 原因 |
|---|---|---|---|
| 首帧兜底 | 无（黑屏就算了） | **加**：占位层（黑底 + `正在准备山路…`）从 `createView` 起盖在 WebView 上，`Qingcheng.ready()` 首次 `true` 才 `GONE`；3 s 未撤 ⇒ `AppLog.w`（裁决 ① 要求，电视端不留纯空白） | 裁决 ① 要求补一条 E54 没有的首帧兜底（§2.4：电视端不留纯空白） |
| 触摸拦截 | 无（E54 靠 `isClickable=false`） | **加** `setOnTouchListener { _, _ -> true }`（或在 FrameLayout 层吞） | 裁决 ④⑪ 的「触摸/拖拽零操作」由此实现；⛔ 改页面事件注册不可行 —— `controls` 实例不在 window 上，注入拿不到（§7.5 N1）。注意 ⛔ 挡不住 `keydown`，见同节 |

### 7.5 展演形态：APK 里的唯一形态（裁决 ④⑪⑫ 重写）

⛔ **不再有"两种形态"**。原方案的 `?showcase=1` + `showcase.js` + `window.TrailShowcase` 判定链**整体作废**：
APK 内的页面**天生就是展演形态**（裁决 ⑪「apk 中不要玩具模式」），玩具形态只存在于冻结副本 `docs/archive/mountain-climb/`（裁决 ⑬）。

| | 冻结副本（`docs/archive/mountain-climb/`，仅对照） | APK 内（`assets/qingcheng/`） |
|---|---|---|
| 用途 | 人工比对观感、回归参照 | 实际运行 |
| 巡航 | 手动点「自动游览」 | **首帧后无条件 `startTour()`** |
| 点击 / 长按 / 拖拽 / 摇杆 | 有效（原版玩法） | ⛔ 无效（宿主吞触摸，§7.4 偏离 3） |
| 上下键 | 页面自己听 | **只有舞台路由**（§6.4） |
| UI（操作栏 / 设置 / 画质 / 拾景 / 准星 / 摇杆 / 提示） | 全显示 | ⛔ 全部不显示（`showcase.css`） |
| 音源 | 保留（对照用） | ⛔ 排除 7 项 + 守卫（§8.2） |

**要停用的五组东西**（都在 `src/effects/runtime.js:27-28` 组装）：

| 模块 | 位置 | 为什么必须停 |
|---|---|---|
| `trailJournal` | `runtime.js:27` | 就是「拾景」按钮本体（裁决 ④ 明确不要） |
| `mountainLetters` | `:27` | 会弹「轻触木牌，读一封山信」——在教用户去点 |
| `creekLeaf` | `:27` | 「轻点溪面，放一叶随水」同上 |
| `trailGuide` | `:28` | 引导提示文字同上 |
| `trailMoments` | `:28` | 触摸交互点，同上 |

✅ **第五轮的停法是「不创建」**（⛔ 不要"创建了但隐藏"—— 它们会继续跑 `update()` 并在角落弹提示，等于白做）：
`runtime.js:27-28` 那五个 `N.xxx(ctx,...)` 调用直接删掉，并把 `prepare()` 里的三处消费改成可选链
（`letters?.update(t)` / `moments?.update(t)` / `guide?.update(...)`，`:58-60`）—— 这是 §7.1-⑥ 的一部分。
⚠️ `drift` 被 `guide` 与 `world.interact`（`:30`）双重引用 ⇒ 删 `drift` 时**必须同时删** `:29-30` 的 `world.interact` 赋值，
否则 `world.interact?.()` 调到已销毁对象。

**CSS 收口**（⭐ 新增 `styles/showcase.css`，⛔ 不要写进 `walk.css` —— 那会让 diff 多出无关改动）：

```css
#tools, .trail-walk-actions, #trail-journal,
.first-person-pad, .first-person-crosshair, .first-person-help,
#trail-walk-hint, #trail-follow, #trail-follow-note, #trail-orientation,
#stage::after { display:none !important; }
```

- 不再需要 `body.trail-showcase` 前缀（无第二种形态）⇒ 选择器更简单，也不会因 body class 未挂上而失效。
- ⚠️ `.first-person-help` 必须显式列出：`walk.css:73` 那条 `.controls-used …  .first-person-help{display:block}` 权重更高。
- `#stage::after` 是「正在连走 · 轻触停止」提示（`walk.css:72` 同源）—— "轻触停止"在效果里不成立，必须关。

**两个"不处理就白屏"的地方**（⛔ 漏一个启动即黑，第五轮实测仍在）：

| 位置 | 现状 | 要改成 |
|---|---|---|
| `src/ui/weather.js:4` | `document.querySelector('#stage .trail-walk-actions')` 后**无条件** `dock.append(...)` | 取不到 `dock` 就 `return`（§7.1-⑧） |
| `src/player/walker.js:141-142` | `document.addEventListener('pointerdown', stopTour, true)` / `keydown` 无条件注册 | ⛔ **不必改** —— 宿主 `setOnTouchListener` 已吞掉触摸，事件根本进不来；<br>但**键盘**事件不受 touch 拦截影响 ⇒ 仍建议删掉 `keydown` 那行（遥控器按键会以 keydown 落到页面，一按就停巡航） |

> ⚠️ 第二行是本轮新发现的**漏洞**：`setOnTouchListener` 只挡触摸，**挡不住 `keydown`**。
> 电视遥控器方向键确认键（DPad center）会同时产生 key 事件 ⇒ `walker.js:142` 的 `keydown → stopTour` 会把巡航打断。
> ✅ 处置二选一：(a) 在 assets 那份删 `:142` 那行；(b) 保留 §7.9-③ 的路由并在删行后回归验证。
> ⛔ 不要指望 `controls.setEnabled(false)` —— 那是 vendor 的 API，`controls` 实例不在 `window` 上（§2.1 只暴露工厂），注入拿不到。

**自动巡航怎么起**：`walk.js` 在 `TrailNature.create()` 之后无条件 `walker.startTour()`（§7.1-⑦）。
`createTrailTouchWalk`（`walker.js:124`）在 APK 那份里**不再创建** —— 它只负责手势与操作栏；
`walker.js:148` 的 `else if(!touchWalk.update(...))controls.update(dt)` 分支要改成 `else controls.update(dt)`。
`createTrailAccess` 保留（`walker.access` 还要往外传，且 `weather.js` 的 `toggle.onclick` 用到它）。

**歌词与歌名**：由舞台叠加（`EffectFurniture` 默认 `lyricTopBar = true` + `songInfo = true`），
E60 **不覆写 `furniture`**。页面不再画左下角「拾景」，两者不打架。


### 7.6 页面侧施工图（逐文件 before / after）—— ⚠️ 读前必看下面的速查表

> ⛔ **第五轮已改判的施工图（2026-12-21）** —— 下面这些子块**保留原文只为可追溯**，实际落地以 §5 / §7.1 / §7.5 为准：
>
> | 子块 | 第五轮结论 |
> |---|---|
> | `src/app/showcase.js`（新增） | ⛔ **整块作废**（裁决 ⑪⑫）—— 无 `?showcase=1`、无 `window.TrailShowcase`；改 `styles/showcase.css` + 无条件 `startTour()` |
> | `walker.js` 的 `move(dt, follow, scenic, mod)` 第 4 参 | ⛔ **作废**（裁决 ⑧）—— 巡航恒速，签名不动 |
> | `walker.js` 的 `wrap` / `fade` / `stepWrap` / `rewind()` / `#trail-fade` / `walk.css` 追加 | ⛔ **整块作废**（裁决 ⑩）—— 改 `stopTour()`→`startTour()` **一行**（§5.6） |
> | `host.js` 末尾的 `ArrowUp`/`ArrowDown` 兜底 4 行 | ⛔ **作废**（裁决 ⑫） |
> | `Qingcheng.cycleWeather()` / `setMode()` / `state()` / `setQuality()` | ⛔ **从契约删除**（§4.2–4.3） |
> | `spectrum.js` 的 `speed()` / `pitch()` | ⛔ **删除**，只留 `gains()`（§5.2） |
> | `weather.js` 的 `cycle()` | ⛔ 不需要，只抽 `set()` / `label()`（§7.1-④） |
> | `sendAudio` 的 16 段 `bars` 聚合 | ⛔ **删除**（§4.1 已瘦身） |
> | 音频「整段删除」 | ✅ 保留，但落实方式改为**打包排除 + `runtime.js:25` 一行守卫**（§8.2） |
> | 所有"改 `docs/archive/mountain-climb/`"的路径 | ⚠️ 一律改成改 `app/src/main/assets/qingcheng/`（裁决 ⑬） |


> 行号基于当前 `docs/archive/mountain-climb/` 副本。改完**先双击 `index.html` 自测**（§9 A1–A3）再接宿主，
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

#### `src/app/showcase.js`（新增）  —— ⛔ **第五轮整块作废**（裁决 ⑪⑫，见上方速查表）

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

#### `src/effects/spectrum.js`（新增）  —— ⚠️ 第五轮：只留 `gains()`，`speed()`/`pitch()` 作废（裁决 ⑧）

完整代码见 **附录 A-2**。三个要点：

- `TrailNature.spectrum(ctx)` 返回单例：`push(p)` 收宿主包，`update()` 就地算 `{speed,pitchBias,windGain,rainGain}`。
- 宿主失联 800 ms 后 `e` 衰减回 0.5（常速）—— ⛔ 不能停，否则用户以为卡死。
- **挂载位置**：`walk.js` 的 `loadLocalScripts([...])` 里、`'src/effects/runtime.js'` **之前**。

#### `src/effects/atmosphere/weather.js:20-30` —— 导出 set / cycle / label  —— ⚠️ 第五轮：只抽 `set()`/`label()`，`cycle()` 作废（裁决 ⑫）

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

#### 音频：整段删除（裁决 ⑥）  —— ✅ 仍删，但加 `runtime.js:25` 守卫（§8.2）

效果只做视觉、音乐由 App 播放 ⇒ **7 个音频文件直接从副本删掉**，不留开关、不留条件分支。

**1. 删文件**

```bash
cd docs/archive/mountain-climb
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

`docs/archive/mountain-climb/` 与打包副本是**同一份**，删了就没有声音 —— 双击直开是"静音漫步"。
要听声音只能从源站重抓：
`https://www.bilibilitoy.com/toy/mountain_climb/64537919239168-v101783/src/audio/…`。

⛔ `assets/trail-lettering.js` **不是音频**（是题字字形数据），别跟着删 —— 它占压缩总量的 51%。

#### `src/player/walker.js` —— 速度/俯仰调制、循环、setMode  —— ⛔ 第五轮：调制与 fade 全废，只留 `:147` 一行（§5.6）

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

#### `index.html` —— 两个 `<script>`  —— ⚠️ 第五轮：2 个 `<script>` + 1 个 `<link>`（§7.1-⑨）

在 `<script src="src/app/modules.js"></script>` 之后插两行：
```html
<script src="src/app/showcase.js"></script>
<script src="src/platform/host.js"></script>
```
顺序硬要求：`showcase.js` 必须在 `entry.js` 之前（它决定 `window.TrailShowcase`），
`host.js` 必须在 `walk.js` 跑起来之前（否则 `Qingcheng.attach` 无处可调）。

#### ⑪ 页面侧完工自检  —— ⚠️ 第五轮判据见 §11.1

```bash
cd docs/archive/mountain-climb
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
     * 方案：`docs/archive/e60-qingcheng-trail-plan.md`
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
    private var eTreble = 0f            // ⛔ 第五轮（裁决 ⑧⑨）：eBeat / eBpm / ePulse 全删，无消费者
    // （原 eBeat / eBpm / ePulse 三个字段随 §4.1 契约瘦身一并删除）
    private var seq = 0                       // 音频包序号（单调递增；页面靠它丢乱序包）
    // ⛔ 第五轮删除 lastBars：§4.1 已不含 bars（裁决 ⑨ 只要 4 个标量 gain）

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
            // ⛔ 第五轮删除（裁决 ⑧⑨）：ePulse / eBeat / eBpm 已无消费者
            // ⛔ 16 段 bars 聚合一并删除（§4.1 契约已不含 bars）⇒ lastBars 字段也删
            // 原实现（勿再写）：ePulse=ema(ePulse,f.pulse); eBeat=if(f.beat)1f else eBeat*0.80f;
            //   eBpm=if(f.bpm.isFinite()) f.bpm.coerceIn(0f,240f) else 0f;
            //   for (i in 0 until 16) { var s = 0f
            //     for (k in 0 until 4) s += safeUnit(f.spectrum[i * 4 + k])
            //     lastBars[i] = ((s / 4f) * 255f).toInt() }
            // 保留的只有 energy / bass / mid / treble 四个 EMA（§5.2 的四个 gain 各用一个）
            sendAudio()   // ⚠️ 上一段全是注释，这一行才是真正调用（勿随 bars 一起删掉）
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
            "seq" to ++seq            // ⛔ 第五轮：beat / pulse / bpm / bars 已随 §4.1 契约瘦身删除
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

⛔ 第五轮（裁决 ⑧⑨）：原「传 bars 数组」的口径作废 —— 页面只用 4 个标量 gain，⛔ 不要再发 beat / pulse / bpm / bars。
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

### 7.8 资源打包（第五轮按裁决 ⑬ 反转流程）

⛔ **顺序反过来了**：第四轮是"先改 `docs/archive/mountain-climb/`，再拷进 assets"；第五轮是
**"先原样拷贝 → 冻结副本 → 只在 assets 那份上改"**。这样副本永远是原始对照物，diff 就是改造清单。

```bash
# ① 原样拷贝（先建目录；_source 与 README 不进包）
mkdir -p app/src/main/assets/qingcheng
rsync -a --exclude '_source' --exclude 'README.md' \
  docs/archive/mountain-climb/ app/src/main/assets/qingcheng/
# 或 Windows 原生：
# robocopy docs\mountain-climb app\src\main\assets\qingcheng /E /XD _source /XF README.md

# ② 排除音源 7 项（§8.2）—— 在 assets 那份里删，⛔ 不碰副本
cd app/src/main/assets/qingcheng && rm -rf src/audio assets/footsteps.js

# ③ 此后所有页面改动（§7.1 的 9 处）只落在 app/src/main/assets/qingcheng/
#    docs/archive/mountain-climb/ 从此只读；若有人改了它 ⇒ 视为对照基准被污染，需回滚
```

打包后校验：

| 检查 | 期望（第五轮实测口径） |
|---|---|
| 文件数 | **96**：副本 `docs/archive/mountain-climb/` 共 103 个文件 ⇒ 排除 `_source/`(2) + `README.md`(1) = 100，再排除音源 7 = 93，加新增 3（host.js / spectrum.js / showcase.css）= **96** |
| 原始体积 | **93 个拷贝件 2,278,767 B（2.17 MB）** + 新增 3 文件 ≈ 5 KB（§8.5） |
| 入口路径 | `qingcheng/index.html`（⛔ 无 `?showcase=1`，裁决 ⑪） |
| 不含 | `_source/`、`README.md`、`src/audio/**`、`assets/footsteps.js` |
| 与副本差异 | 必须 ⊆ §7.1 的 9 处 + 3 个新增文件 + 7 个排除项（§7.2-⑰ 断言） |

```bash
# 差异清单（人读）：副本 vs APK 那份
diff -rq docs/archive/mountain-climb app/src/main/assets/qingcheng \
  | grep -v '^Only in docs/archive/mountain-climb: \(_source\|README.md\)$'
```

⛔ `loadUrl` 拼的是 `$ASSET_BASE/qingcheng/index.html` —— 少一层目录就是 404 白屏，
`onReceivedError` 会打 `page/resource error ... url=...`，照着 URL 反推即可。


### 7.9 舞台接线（公开分支 `VisualizerStage.kt` 必须补 **4 处**，裁决 ⑦ 后 ④ 不再是可选）

> **为什么必须改**：§2.2 已核实 —— 公开分支（`main`）的舞台**没有** View 型 `onFrame` 推送、没有 `requestEnvSwitch` 路由、没有 env 标签 UI、也不读 `renderFps()`；
> 那四样只在私有覆盖层（`app/src/e51-overlay/.../VisualizerStage.kt`）。E60 是公开效果 ⇒ 不补这几处，R3（切歌换天气）与 R4（上下键）会**静默失效**（不报错、不崩）。
> 改动都很小、只影响 `QINGCHENG_TRAIL`，其余主题行为不变。⚠️ 第五轮按裁决 ⑦ 把 ④ 从"可选"升为必做 ⇒ 本节按 **4 处**施工；⛔ 并且**先做下面的 ⓪**，否则 ③④ 一落地单测就红。
#### ⓪ ⛔ **前置门禁**：把 `QINGCHENG_TRAIL` 登记进「舞台主题无关」白名单（第五轮新发现，**漏了必红**）

`app/src/test/java/com/nasmusic/tv/visualizer/VisualizerStageThemeAgnosticGateTest.kt` 判据 2 规定：
舞台源码里出现的**主题枚举常量**必须 ⊆ `ALLOWED_THEME_CONSTANTS`（`:46-54`，当前只有
`PHOTO_WALL` / `LYRICS_STAGE` / `QIANLI_SCROLL` 三个）。抽取式是 `\bVisualizerTheme\.([A-Z][A-Z0-9_]*)`，
**只对去注释后的代码生效**（`stripComments`）⇒

- ⛔ ③④ 要在舞台写 `theme == VisualizerTheme.QINGCHENG_TRAIL`（代码，不是注释）⇒ **该门禁立刻判红**；
- ✅ 因此**必须先把 `QINGCHENG_TRAIL` 加进白名单**并登记理由，形态照现有三条：

```kotlin
        // E60「雨后青城山」的天气切换（上下键 / 竖滑）与右下 env 标签显示条件 —— 与叠加层家具无关。
        "QINGCHENG_TRAIL",
```

- ⚠️ 这个测试在**测试树**里，而测试树**不被覆盖层遮蔽** ⇒ main 与私有分支**共用同一份**，改一处两分支都要同步。
- 🔎 顺带说明为什么 E51/E52 不受这条约束：它们的舞台接线写在**覆盖层那份** `VisualizerStage.kt`，
  而该门禁读的是 `app/src/main/java/.../VisualizerStage.kt`（`:66-79` 的 `mainSourceRoot()`）⇒ 扫不到。
  **E60 是公开效果，接线必须进 main 树，所以必须登记白名单** —— 这是 E60 相对 E51/E52 独有的第 5 个改动文件。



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
- ⭐ **手机竖滑也要加**（裁决 ⑭：与 E51/E52 同款，不再是"可选"）。实测 main 的竖向 detector 在 `:530`，
  块体是 `when { totalDrag < -threshold -> …; totalDrag > threshold -> … }`（`:537-546`），
  插入点是两行 `else if (!applyLyricsStageMode(±1)) …` 的**右侧表达式**：

```kotlin
                        when {
                            totalDrag < -threshold -> {
                                if (cassette != null) cassette.moveFocus(-1)
                                else if (!applyLyricsStageMode(+1)) {
                                    applyQianliColorVersion(+1)
                                    // E60：上滑 = 下一档天气（与 E52 同形态）
                                    if (theme == VisualizerTheme.QINGCHENG_TRAIL) {
                                        (activeRenderer.value?.renderer ?: swapper.current)?.requestEnvSwitch()
                                    }
                                }
                            }
                            totalDrag > threshold -> { /* 同构，下滑同样 advance（单向游标，§6.4） */ }
                        }
```

⛔ **三条窗口硬约束**（实测数字，越界就把既有门禁改红）：

| 约束 | 实测 | 结论 |
|---|---|---|
| `LyricsStageManualSwitchTest:120` 正则 `detectVerticalDragGestures\([\s\S]{0,1200}?applyLyricsStageMode` | main 当前距离 **615**，余量 **585** | E60 代码**必须插在 `applyLyricsStageMode` 之后**（上面形态即如此）⇒ 距离不变，安全 |
| `LyricsStageManualSwitchTest` 上/下键断言 `Key.DirectionUp[\s\S]{0,400}?applyLyricsStageMode` | 上键当前 **359**，⚠️ **余量仅 41 字符**；下键 287，余量 113 | ⛔ **绝不可**在上键分支的 `applyLyricsStageMode(+1)` **之前**插任何东西（哪怕一句注释都会顶破 400）⇒ 只能像 §7.9-③ 那样插在 `else {` 块内 |
| 私有分支 `HighwayEnvManualSwitchGateTest:255` 断言全文 `detectVerticalDragGestures(` **出现次数 = 1**；`LofiCityManualSwitchGateTest:104` 用 `lastIndexOf` 定位 | main 现在也只有 1 处（`:530`） | ⛔ **不许新开第二个竖向 detector**，必须复用 `:530` 这块（覆盖层 `:640-641` 的注释也钉死了这条） |

- ⚠️ 顺带：`QianliColorVersionSwitchTest:216-236` 也读同一份舞台源码，但它对竖滑只断言 `contains`（无窗口）⇒ 不受影响。

#### ④ ⭐ **必做**（裁决 ⑦⑭）：`renderFps()` 优先 + 右下 env 天气标签（照 E52 抄，4 个锚点）

⛔ 第四轮本节写着「不属 A15 验收项；v1 可以不做」—— **该结论已作废**（裁决 ⑦），正文一并重写。
公开分支的 `VisualizerStage.kt` 这**四样全都没有**（只在私有覆盖层）， ⇒ 是**在 main 新增**，不是改覆盖层。

**(1) 帧率优先用渲染器上报值**（把 `:292` 那行换掉）

```kotlin
                if (showFps) {
                    val rf = (activeRenderer.value?.renderer ?: swapper.current)?.renderFps() ?: 0f
                    if (rf > 0f) fpsValue.floatValue = rf
                    else if (fpsMeter.onFrame(ns)) fpsValue.floatValue = fpsMeter.fps
                }
```

照抄覆盖层 `:315-324` 的口径。⛔ 不接就等于"覆写了 `renderFps()` 但没人读"，A4 的"徽章显示真实帧率"不成立。

**(2) 标签状态容器**（新增，对应覆盖层 `:251`）

```kotlin
    val envLabelState = remember { mutableStateOf("") }
    val envLabelNs = remember { longArrayOf(0L) }
```

**(3) 2 Hz 轮询写回**（放进 `withFrameNanos` 里，对应覆盖层 `:341-354`）

```kotlin
                // env 标签 —— 2 Hz 刷新（换歌/按键才变，每帧读会白重组）；与 showFps 无关，是常驻信息
                if (ns - envLabelNs[0] >= 500_000_000L) {
                    envLabelNs[0] = ns
                    val lbl = (activeRenderer.value?.renderer ?: swapper.current)
                        ?.currentEnvLabel().orEmpty()
                    if (lbl != envLabelState.value) {
                        envLabelState.value = lbl
                        android.util.Log.i("VisualizerStage", "env label badge = \"" + lbl + "\"")
                    }
                }
```

**(4) 渲染 + 显示条件**（对应覆盖层 `:1063-1080`）

```kotlin
        if (theme == VisualizerTheme.HIGHWAY || theme == VisualizerTheme.QINGCHENG_TRAIL) {
            EnvLabelBadge(
                label = envLabelState.value,
                modifier = Modifier
                    .align(Alignment.BottomEnd)                     // ⭐ 右下（裁决 ⑭：与 E51/E52 同位）
                    .padding(
                        bottom = if (isTV) 12.dp
                                 else with(density) { (bottomStripPx + 12.dp.toPx()).toDp() },
                        end = 20.dp
                    )
            )
        }
```

**(5) composable 本体**——直接从覆盖层 `:1321-1337` 搬，**一个参数都不要改**：
`Text(12.sp, Color(0xFFE8E8E8), maxLines=1)` + `drawBehind { drawRoundRect(Color.Black.copy(alpha=.45f), CornerRadius(6.dp.toPx())) }`
+ `padding(horizontal=8.dp, vertical=3.dp)`，首行 `if (label.isEmpty()) return`（⇒ 空串自动不占位）。

**布局总账**（进画面后右下不能和别的东西叠）：

| 元素 | 位置 | 来源 |
|---|---|---|
| 歌词 | **上方** | `LyricTopBar`（`:783`，`furniture.lyricTopBar != false`） |
| 歌名 + 艺术家 | **左下** | `SongInfo`（`:873`，`furniture.songInfo != false`） |
| 天气档名 | **右下** | `EnvLabelBadge`（本小节） |
| 帧率（默认关） | 右上 | `FpsBadge`（`:292` 那块，`showFps` 控制） |

⇒ E60 **不覆写 `furniture`**（歌词/歌名用舞台默认），右下这个位置本来也空着（只有 E52 用），互不打架。

⚠️ 前提：**先做 ⓪ 的白名单登记**，否则 (4) 里的 `VisualizerTheme.QINGCHENG_TRAIL` 会让 `VisualizerStageThemeAgnosticGateTest` 判红。


#### ⚠️ 本机带 E51 的构建会被覆盖层遮蔽

`lofi.city=true` 时 `app/src/e51-overlay/ovl/app/src/main/java/.../VisualizerStage.kt` 会**遮蔽仓库同名文件**（gitignored，属私有分支产物）。
覆盖层里 **① ② 已就绪**（`:372` 的 `onFrame` 推送、`:727-730` 的 `songId` 同步），**④ 的 `renderFps` 优先也已就绪**（`:315-324`）；
缺的是 **③ 的 E60 分支**（那里 `requestEnvSwitch()` 只对 `HIGHWAY` 开）与 **④ 的 env 标签显示条件**（`:1066` 只对 `HIGHWAY`）—— ⚠️ 第五轮 ④ 转必做后，覆盖层那两处也要一并改，否则本机带 E51 的包看不到天气标签。
（⚠️ 覆盖层那份 2026-12-21 被扁平化改动重生成过，行号整体比第三轮记的 +2 —— 以上为当前实测值。）
缺的是 **③ 的 E60 分支**（那里 `requestEnvSwitch()` 只对 `HIGHWAY` 开）以及 **④ 的 env 标签显示条件**（`:1065` 只对 `HIGHWAY`）。
⇒ 要在**本机带 E51 的包**里验 E60 的上下键：在覆盖层同样加一段（仅本机、不入仓）；
或者用 `--Plofi.city=false` 做一次公开形态构建来验（`assembleRelease` 默认值见 AGENTS.md）。⚠️ 第五轮 ④ 转必做 ⇒ 覆盖层 `:1065` 的显示条件也要同样放开成 `HIGHWAY || QINGCHENG_TRAIL`，否则本机包看不到天气标签。
⛔ 别把 main 的改动当作 `sync_private_overlay.py` 的同步任务 —— 那个脚本只管 E51/E52 源（私有 → 覆盖层）。

---

## 八、性能与降级

### 8.1 画质映射（第五轮：改 `localStorage` 强制，裁决 ⑫；2026-12-22：改注入 `auto` + 触屏激进低档）

> 档位是 ULTRA（裁决 ⑥）⇒ App 里只在 `HIGH` 画质档出现。⚠️ MEDIUM/LOW 下选择器**看不到**本效果，
> 这是所有者 2026-12-21 明确保留的现状（"不要降到 ADV"），⛔ 别再当缺陷提。

⛔ 原方案靠 `if(window.TrailShowcase) prefs.quality='high'` —— 第五轮该全局已废（裁决 ⑪⑫，无 showcase 判定链）。
✅ 改成**宿主导入 `localStorage`**（⚠️ 2026-12-22 订正：注入值必须是 `"auto"`，不是 `"high"`）：

```kotlin
// QingchengTrailRenderer：onPageStarted 里、页面 quality.js 执行之前
override fun onPageStarted(view: WebView, url: String, art: Bitmap?) {
    super.onPageStarted(view, url, art)
    // quality.js:25 的 key、:58-63 的读取格式（JSON {quality, scale}）
    view.evaluateJavascript(
        """localStorage.setItem('qingcheng-quality-v1','{"quality":"auto","scale":1}');""", null)
}
```

- ⛔ **写 `"auto"`**：`quality.js` 的 `read()` 把保存的 `quality` **当作模式** ——
  `levels.includes(saved?.quality) ? saved.quality : 'auto'`。写 `"high"` 会让 `mode='high'`，
  而自适应降档只在 `mode === 'auto'` 时运行 ⇒ **自动降档完全失效**（2026-12-22 实测确认，手机因此被钉在 high）。
  写 `"auto"` 后 `mode='auto'`、`quality=startingLevel()`，自适应照常运行。
- ⚠️ 必须在 `onPageStarted`（⛔ 不是 `onPageFinished`）：`walk.js` 的 `TrailQuality.read()` 在页面加载早期就跑，
  晚了这轮就不生效。且依赖 §7.4 的偏离项 `domStorageEnabled = true`（否则setItem 静默失败）。
- ⚠️ 时序兜底：`onPageStarted` 早于脚本执行是 Android WebView 的既有行为，但**跨大版本不完全保证** ⇒
  M1 用 logcat 打一次 `quality.js` 实际读到的档位来确认（§12.1），别只看画面。
  （2026-12-22 已在 `walk.js` 加启动日志 `Qingcheng gpu=…` 与每次换档的 `Qingcheng profile=… mode=… buffer=WxH`。）

| `VisualQuality` | 页面 `profiles` | 说明 |
|---|---|---|
| HIGH | 自动适配（`auto`） | 手机等触屏设备 `startingLevel()` 起手为 `low`（约 72 万像素 / 关 MSAA / 关 Bloom / 30fps 上限）；电视等非触屏设备按核心数/内存取 `low`/`medium`/`high`；**手机与电视同款自适应升降档** —— 平滑保持当前档上限（30→≥27、60→≥55）持续 6 个 2 s 窗则升一档，掉到 <28fps 两窗（或 <18fps 一窗）则降一档并把失败档记入 `ceiling`（本次会话不再反复重试该档）。⚠️ 当前测试电视（WebView = Chrome 39）按裁决 ① 预期黑屏占位，这是该电视无法运行 E60 的兼容问题；其他可运行 E60 的高性能电视同样会按实测帧率自动升档 |
| MEDIUM / LOW | 不出现 | ULTRA 档已把它们挡在选择器外（§7.2） |

**触屏激进低档（2026-12-22，所有者裁定）**：

| 参数 | `low`（触屏起手） | `medium` | `high` |
|---|---|---|---|
| `pixelRatio` / `maxPixels` | .86 / 720,000 | 1.2 / 1,440,000 | 1.55 / 3,686,400 |
| `samples`（离屏 MSAA） | 0 | 2 | 4 |
| `nearShadow` / `farShadow` | 768 / 1024 | 1536 / 1536 | 2048 / 2048 |
| 水面反射 `waterScale` / `waterInterval` | .25 / 0.1 s | .48 / 1/30 s | .65 / 1/30 s |
| `groundCover` / `particles` | .37 / .40 | .70 / .72 | 1 / 1 |
| `maxFps` | 30 | 30 | 60 |
| `bloom` | 关 | 开 | 开 |

- `ultra` = `high` + `maxPixels: Infinity`、`waterInterval: 0`、`maxFps: 0`（不锁帧）。
- 帧限速器 `createFrameLimiter()` 每次调用按当前档位 `maxFps` 取间隔；`maxFps <= 0` 不锁帧。
- 默认帧缓冲改 `antialias:false`（离屏 MSAA 由 `samples` 独立控制，默认帧缓冲只收全屏调色）。
- post Bloom 由 `walk.js` 按当前档位 `profiles[...].bloom` 经 `post.getSettings()/setSettings()` 开关，
  ⛔ 不改 vendor 与 `config/process.json`。


### 8.2 音频：打包排除 + 一行守卫（裁决 ⑥ + 第五轮落实方式）

- **排除范围**：`src/audio/**`（6 个）+ `assets/footsteps.js` = **7 个文件 / 83,078 B**，只在
  `app/src/main/assets/qingcheng/` 里删（§7.8 第 ② 步）。
- ⛔ **第五轮实测的硬约束**：`src/effects/runtime.js:25` 是 `ctx.audio=N.sound(ctx,status);` ——
  **无条件调用、无可选链**。7 个音频模块只往 `TrailNature.*` 挂函数（`sound`/`mixer`/`forestSound`/
  `instruments`/`music`/`stride`/`footstepsMp3`，实测**不定义任何 window 全局、也无别处引用**）。
  ⇒ 直接删文件而不加守卫 ⇒ `N.sound` 是 `undefined` ⇒ `TypeError` ⇒ `TrailNature.create()` 抛出 ⇒
  **整棵特效树不建、页面白屏**。（第四轮 G-6 提的"10+ 处 localStorage 都有 try/catch"是另一回事，这条是真崩。）
- ✅ **必须同时加守卫**（§7.1-⑥，这是 APK 那份唯一必需的"删除配套"改动）：

```js
// assets/qingcheng/src/effects/runtime.js:25
ctx.audio = N.sound ? N.sound(ctx, status) : null;
// 并把它 3 处消费改可选链：:74 ctx.audio?.update(local,t)、:93 ctx.audio?.dispose()
//                showers.js:35 audio.drop(...) → audio?.drop(...)
```

  ⛔ `shouldInterceptRequest` 对缺失路径返回 **200 + 空 body**（不是 null），所以"模块没加载"表现为
  **静默无定义**而非 404 报错 —— 这正是上面那条守卫存在的理由：没有它，故障是白屏而不是可读的错误。
- **省下**：83,078 B 原始 / zlib **48,946 B** 进 APK（≈ 压缩总量 6.2%，§8.5）；其中 61,637 B 是那段脚步录音。
- ⭐ **第五轮反而多了一个好处**（裁决 ⑬ 的副产品）：`docs/archive/mountain-climb/` 冻结 ⇒ **音源在副本里完好保留**，
  对照时双击副本仍能听到原版脚步与配乐。⛔ 第四轮那条"代价：副本双击变静音"**已不成立**，特此订正。
- 零 `AudioContext`：APK 内页面不建音频节点、不占音频焦点、不与 ExoPlayer 抢设备（App 负责放音乐）。
  双保险：`WebView.setVolume(0f)` 可作为 §10 的降级开关（非 v1 必需，守卫到位后用不到）。


### 8.3 每帧成本

- 新增开销：1 次 `evaluateJavascript`/100 ms（**≈90 B**，§4.1 瘦身后；原 ≈220 B）+ 每帧 4 次乘法 + 既有 uniform 赋值。
- ⛔ **零新增 draw call**：四个 gain 全部乘在既有表达式上（§5.2 的 drizzle / showers / wind 三处），不新增粒子系统、不加 pass。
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
⇒ 这 **96** 个文件（100 − 音源 7 + 新增 3：`platform/host.js`、`effects/spectrum.js`、`styles/showcase.css`）全部以 deflate 打进 APK。用 `zlib.compress(data, 6)` 逐文件实测（与 aapt2 默认档位同量级）：

| 项 | 原始 | 进 APK（deflate） | 压缩率 |
|---|---|---|---|
| **96 个资源合计** | 2,278,767 B + 新增 3 文件 ≈ **2.28 MB** | **784,250 B + ≈2 KB ≈ 0.75 MB** | **34.4%** |

占比最大的三个文件（其余 93 个合计约 182 KB）：

| 文件 | 原始 | 进 APK |
|---|---|---|
| `assets/trail-lettering.js`（山路题字字形数据） | 1,019,242 | 403,967 |
| `vendor/three.min.js` | 747,318 | 185,367 |
| `vendor/generic/post-processing/post-processing.js` | 45,380 | 14,211 |

**总增量**：

| 组成 | 估算 | 说明 |
|---|---|---|
| assets | **0.75 MB** | 实测（上表） |
| zip 条目头 | ≈ 8 KB | 96 个条目 × ~90 B |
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
| # | 用例 | 通过条件 |
|---|---|---|
| **对照基准**（裁决 ⑫⑬：以下 A1–A3 是**冻结副本**的行为基准，不是 APK 验收项） | | |
| A1 | 双击 `docs/archive/mountain-climb/index.html`（断网） | 3 s 内出画；不跳转；无外部请求 —— 作为"APK 观感应当一致"的参照 |
| A2 | 副本：切 4 档天气 | 每档 4.5 s 内完成，无闪断 |
| A3 | 副本：自动游览 | 走到 260 **停下**（原型行为，README:81 同口径）⇒ 与 A12 的"循环"是**本效果新增**，别误当原型自带 |
| **APK 内** | | |
| A4 | App 内进入 E60 | ≤ 4 s 出画；`Qingcheng.fps()` > 0；⭐ **徽章显示的就是这个值**（裁决 ⑦ ⇒ §7.9-④ 必做，⛔ 不再是 Choreographer 假数） |
| A5 | 播放一首歌 | ⛔ ~~步速随 energy 变化~~（裁决 ⑧ 已废止）⇒ 改测：**雨丝密度随 `treble`、涟漪强度随 `bass`、风摆随 `mid`、雨速随 `energy`** 有可感知变化（±20% 以上），而**巡航速度恒定不变** |
| A6 | 切歌 3 次 | 每次天气都变；⭐ **画面右下角显示中文档名**（雨后/晴天/山雾/细雨，裁决 ⑦），且与 `currentEnvLabel()` 一致 |
| A7 | 同一首歌切走再切回 | 按裁决③**顺序游标**再推进一档（after→clear→fog）；"确定性"指相同切换序列得相同档位，不是同曲绑同档 |
| A8 | 暂停 30 s 再播 | ⛔ 不再测"步速回升"（裁决 ⑧）⇒ 改测：失联 800 ms 后四个 gain **平滑回落到 1.0**（§5.5），巡航**不停**、不抽搐 |
| A9 | 切到别的效果再切回 | WebView 已销毁重建；无内存泄漏（`dumpmem` 前后差 < 30 MB） |
| A10 | 画质起手档 | logcat 确认 `Qingcheng profile=low mode=auto`（§8.1 的 localStorage 注入生效，触屏起手低档）；自动适配启用（`mode` 为 auto）：高配机巡航约 12 s 后升 `medium`、再约 12 s 升 `high`；升档后掉帧则降回并不再反复重试；手机巡航 ≥30 s 真实帧率 ≥30（⛔ 待真机观察） |
| A11 | 电视（WebView = Chrome 39）进入 E60 | 按裁决 ① **不额外兼容**（与 E54 一致，预期黑屏）；⛔ 但未出画时必须显示**黑底 + `正在准备山路…` 占位层**（§7.4 偏离 2） |
| A12 | 巡航走到 260 | ⛔ 原「0.45 s 淡出 → 回起点 → 0.45 s 淡入」**作废**（裁决 ⑩）⇒ 改测：**无 `#trail-fade` 节点、无 CSS 遮罩**，到头后**继续从起点行进**（`touring` 类不消失）、连续循环 3 圈不卡死；⚠️ 瞬移本身**允许存在**，但需记录观感（§5.6） |
| A13 | 点击画面 / 长按 / 拖拽 | 巡航与视角都不变（宿主 `setOnTouchListener` 吞触摸，§7.4 偏离 3）。⭐ 必须**同时测遥控器确认键（Enter/Center）与返回键**：确认键不得因 `walker.js:142` 的 `keydown → stopTour` 打断巡航（§7.5 N1）；返回键仍要能退出（焦点须留给 Compose，禁焦三件套） |
| A14 | 上下键 | 切到下一档天气，4.5 s 渐变；与自动推进共游标（手动切 `fog` 后换歌应到 `rain`）；页面不监听方向键（§6.4） |
| A15 | 叠加层 | ⭐ **必做**（裁决 ⑦）：歌名 + 歌词条 + **右下角天气标签**三者可见；⛔ 页面里不存在拾景按钮、右下操作栏、设置与画质按钮 |
| A17 | 手机竖滑（上滑 / 下滑） | ⭐ **第五轮转必测**（裁决 ⑭：与 E51/E52 同款）：上滑 = 下一档天气，下滑同样前进一档（单向游标）；⛔ 必须复用 `:530` 那个竖向 detector（私有分支 `HighwayEnvManualSwitchGateTest:255` 钉死数量=1）；并确认三条窗口约束未越界（§7.9-③ 实测余量表） |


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

## 十一、实施顺序（4 个里程碑，第五轮重排）

> 顺序仍是**页面侧先于宿主**，但 ⭐ 第五轮 M0 变成"拷贝并冻结"、M1 的落点从副本改到 `assets/qingcheng/`（裁决 ⑬）。

| 里程碑 | 内容 | 完成判据（DoD） | 验收 |
|---|---|---|---|
| **M0 资源** | 原样拷贝 → 排除音源 7 项 → **冻结副本**（§7.8 三步） | `assets/qingcheng/` = **93 文件 / 2,278,767 B**；`docs/archive/mountain-climb/` 仍 103 文件未动（`git status` 干净） | — |
| **M1 页面** | §7.1 的 9 处，全在 `assets/qingcheng/`（toy / host / spectrum / weather / runtime / walker 一行 / walk / ui-weather / index.html+css） | `node --check` 全过；⛔ 不再有 `showcase.js`、`fade`、`mod` 参数；循环靠 `startTour()`；守卫防 `N.sound` 崩 | A1 A2 A3 A10 A12 A16 |
| **M2 宿主骨架** | ⑨–⑬（enum / strings / **⑪ 两份工厂** / renderer / assets）、**⑯（舞台接线 §7.9-①②③）**、⑮（单测计数）、⑰（差异清单断言） | 效果出现在 **ULTRA 档**（裁决 ⑥）；进效果 4 s 出画；`Qingcheng.fps()` 非零；`testDebugUnitTest` 全绿 | A4 A11 A15 |
| **M3 联动** | `songId`→天气、上下键、频谱→**雨丝/涟漪/风摆**（⛔ 不是巡航）、**§7.9-④ 天气标签 + `renderFps()` 必做**（裁决 ⑦） | 切歌必换天气且**右下角有中文标签**；徽章显示页面自报帧率；雨丝/涟漪随频谱变化而**步速恒定**；手动与自动共游标 | A5 A6 A7 A8 A14 |
| **M4 收尾** | 日志清理、内存回归、⑭（effects-list 名册）、文档同步私有分支过 parity | 三次进出无泄漏；连播 30 min 无掉帧；`check_doc_parity.py` 与 `sync_private_overlay.py --check` 双绿 | A9 A13 |

验证命令：

```bash
# M1（注意目录是 assets，不是 docs/archive/mountain-climb！裁决 ⑬）
cd app/src/main/assets/qingcheng
for f in src/platform/host.js src/effects/spectrum.js src/player/walker.js src/effects/runtime.js; do
  node --check "$f" || exit 1
done
# 副本必须保持未被改动（应为空输出）
git status --porcelain docs/archive/mountain-climb

# M2/M3/M4
./gradlew.bat assembleDebug testDebugUnitTest lintDebug --no-daemon \
  "-Pkotlin.compiler.execution.strategy=in-process"

# M4（文档改完，本机必跑 —— DocParityGateTest 会调它）
python scripts/check_doc_parity.py
python scripts/sync_private_overlay.py --check
```

⛔ 本机必须 `--no-daemon` + Kotlin in-process（AGENTS.md 有记，守护进程会 `AccessDeniedException`）。
⚠️ `-P` 参数在 PowerShell 下需加引号（上面的写法已加），cmd 下可不加。

### 11.1 M1 自测清单（第五轮：改在 assets 那份上验）

⛔ **不能用双击 `index.html` 自测了**（裁决 ⑫⑬）：`assets/qingcheng/index.html` 依赖虚拟资产域，
`file://` 下 §7.1-① 的跳过名单不覆盖它、且展演 CSS 与无条件 `startTour()` 都要跑起来才像样。
✅ 两条可行路径：

| 方式 | 命令 / 操作 | 说明 |
|---|---|---|
| a（推荐） | 直接在 App 里进 E60 看 | 最真实；`adb logcat -s Qingcheng:*` 同步看报错（§12.1） |
| b | `python -m http.server 8000 --directory app/src/main/assets/qingcheng` 然后开 `http://127.0.0.1:8000/` | ⚠️ 只能验「语法 + 渲染 + 循环」；`toy.js:14` 的跳过名单**不含 localhost 之外的 127 判定细节**，且**展演 UI 是无条件的**所以能一并看到 |

| # | 操作 | 期望 |
|---|---|---|
| 1 | 进效果（或方式 b 打开） | 3 s 出画；画面里**没有任何按钮**（§7.1-⑨ 的 CSS 生效） |
| 2 | **进入即自动行走**，无需任何点击 | 首帧后 `body` 上有 `touring` 类（`walker.js:139`） |
| 3 | 点击 / 拖拽画面 | 不停、不转视角（App 内靠宿主吞触摸；方式 b 下**允许**被拖，不作为判据） |
| 4 | 走到 260 | ⛔ 无淡入淡出、无 `#trail-fade` 节点；直接回起点继续走（`touring` 不消失）；连 3 圈正常 |
| 5 | DevTools Console | 无 `Uncaught`；`Qingcheng.version === 1`；⛔ 无 `N.sound is not a function`（§8.2 守卫生效） |
| 6 | 推频谱包（App 内播放音乐） | 雨丝 / 涟漪 / 风摆有起伏，**步速恒定 1.56** |

> 第 4、5 条是 M1 最容易翻车处：漏 `startTour()` 改写 → 到头就站住；漏守卫 → 白屏且只有一条 TypeError。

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
| `Qingcheng.version` | 只在**每次页面加载后的第一次 poll** 问一次（拿到即停，不再每 500 ms 问）；重载时 `onPageStarted` 复位 `documentReady/firstFrame/apiVersion/versionAsked` 并把占位层恢复可见 |

❌ 没有 `Qingcheng.state()`（裁决 ⑫ 删除）；页面内调试只能看 logcat 的 `JS[...]` 行与宿主打印的 `Qingcheng …` 行。

### 12.3 常见故障对照

| 现象 | 最可能的原因 | 先查 |
|---|---|---|
| 纯黑 | WebView 没起来 | `onReceivedError` 有无 404 |
| 纯白/空白 | 页面 JS 语法错误（旧 WebView） | `JS[ERROR] Uncaught SyntaxError` |
| **一直停在「正在准备山路…」** | 页面没起来（电视 Chrome 39 / 资源 404 / version≠1） | `Qingcheng.ready()` 是否恒 false；`JS[ERROR]`；`asset not found` |
| 有画面但不动 | `startTour()` 没调 / 页面 `setAnimationLoop` 停了 | `renderFps()` 徽章 / logcat `Qingcheng fps` 是否为 0；页面 `JS[ERROR]` 行 |
| 动但速度不变 | `setAudio` 没到 / `seq` 卡住 / version 握手没过 | logcat 有 `Qingcheng.version=$ver (expect 1): audio push disabled` ⇒ 握手没过；否则看 `seq` 是否在涨（宿主 `sendAudio()`） |
| **切歌不换天气** | ① `ctx.songId` 为空；② 舞台没接 `LaunchedEffect(song?.id) { renderCtx.songId = … }`；③ 3 s 去重挡掉（`lastSongAt`） | grep `VisualizerStage.kt` 有没有 `onFrame(fNow, renderCtx)` 与 `songId` 同步；在 `onFrame` 里 `AppLog.d` 打 songId |
| **上下键无反应** | 舞台上下键分支被别的前置分支吃掉（`applyLyricsStageMode` 等 `if/else if` 链） | grep `Key.DirectionUp` 里有没有 `QINGCHENG_TRAIL` |
| 天气换了但画面没变 | 页面 `set()` 被 `key===goal` 挡掉 | 看 `currentEnvLabel()` / 右下标签的 `envLabel` 是否变了 |
| 徽章读数与体感不符 | `renderFps()` 没覆写 / 舞台不读它（走的是 `fpsValue` 兜底） | 看 `lastFps` 是否 0；看舞台有没有 `renderFps()` 优先分支 |
| 右下角没有天气标签 | 舞台没接 `EnvLabelBadge` 的 2 Hz 轮询（§6.4） | grep `EnvLabelBadge` 与 `currentEnvLabel()` |

---

## 十三、回滚

| 层级 | 操作 | 影响面 |
|---|---|---|
| 只撤效果入口 | 删枚举项 + **两份** factory 分支（main + `app/src/e51-overlay/ovl/…`）+ 中英 strings + 名册行 + ⑮ 计数还原 | 用户看不到 E60，资源仍占 0.76 MB |
| 撤资源 | 删 `app/src/main/assets/qingcheng/` | APK 减 ≈0.76 MB |
| 撤页面改造 | `git checkout docs/archive/mountain-climb/src/...` | 只影响离线副本，不影响已发版 |
| 全撤 | 上面三条 + 撤文档 + 删 `visualizer/qingcheng/` | 回到 E60 之前 |
| 撤文档 | 还原 `docs/visualizer-effects-list.md` / `docs/technical-overview.md` / 本方案，**并覆盖到 `feat/e51-private`** | 漏同步 ⇒ 本机 `DocParityGateTest` 判红 |

⛔ 回滚**不要**动 `docs/archive/mountain-climb/` 的其余文件：它是独立副本，App 只是拷贝了一份。

---

## 附录 A：页面侧最小骨架 —— ⚠️ 第五轮部分作废，读前先看下面的口径

> ⛔ **第五轮（裁决 ⑧⑩⑫）对本附录的改判**，落地时以 §5 / §7.1 / §7.6 速查表为准：
> - **A-1 `host.js`**：⛔ 删除末尾的 `ArrowUp`/`ArrowDown` 兜底监听与 `cycleWeather()`（裁决 ⑫）；
>   `setMode` / `state` 一并从契约去掉（§4.2–4.3）。
> - **A-2 `spectrum.js`**：⛔ `speed()` / `pitch()` 两个出口作废（裁决 ⑧）⇒ **只保留 `gains()`**，
>   返回 `{rain, rainSpeed, ring, wind}`（§5.2），且必须在 `runtime.js` 的 `weather.update()` **之后**读（覆盖顺序警告见 §5.2）。
> - 步速变化率限幅 `|Δspeed| ≤ 0.9/s` 那段随 `speed()` 一起删。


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

## 附录 B：裁决记录（①–⑤ 2026-12-18；⑥–⑬ 2026-12-21 第五轮）

> ⚠️ 本附录正文原先只列 ①–⑤，第五轮已把 ⑥–⑬ 补在顶部裁决段（第 11–26 行）；两处若有出入，**以顶部裁决段为准**。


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
| 6 | 🟠 | §4.4 规定的 `version` 握手在 §7.7 代码里**根本没实现**（`sendAudio` 无条件推） | §7.7 增 `apiVersion` / `versionWarned` 字段，`poll()` 里取 `(window.Qingcheng&&Qingcheng.version)\|\|0`，`sendAudio()` 加 `if (apiVersion != 1) return`；§4.4 注明「只在 poll 里问一次」 |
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
| 17 | 🟡 | `onFrame` / `requestEnvSwitch` 在页面**未就绪**时也会 `cursor.advance()` + 改 `envLabel`，但 `evalJs` 是空操作 ⇒ 标签与页面错位 | 两处加 `if (webView == null \|\| !documentReady) return` 门控；`onFrame` 同样门控 |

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
第三轮之后副本在 12-21 又被改过（`0ffdb2d` 才把 `docs/archive/mountain-climb/` 整体入仓），
且扁平化改版（`082e2be`）重生成过覆盖层，所以这一轮主要抓**数字与行号的时效性**、以及**漏掉的第二处文件**。
本轮改了 14 处。

| # | 级别 | 问题（实测依据） | 处置 |
|---|---|---|---|
| 1 | 🔴 | **§7.2-⑪ 只改了一份工厂**。`app/src/e51-overlay/ovl/app/src/main/java/com/nasmusic/tv/visualizer/VisualizerRendererFactory.kt` 与 main 那份**同名遮蔽**（`diff` 实测现在只差 `:151` 一行注释，两边都已含 `FOREST_CABIN` 分支）⇒ 漏了覆盖层那份，`lofi.city=true` 的本机构建 `when` 不穷尽、**直接编译失败**，而 CI（无覆盖层）能过 —— 正是 `sync_private_overlay.py` 头部与 main 工厂 `ECO_GLOBE` 注释警告过的分叉 | ⑪ 改为「两份都加」；§7.2 标题 8 → **9 个文件**；M2 内容/DoD 加「`--Plofi.city=true` 也能编过」；§13 回滚首行加「两份工厂」 |
| 2 | 🔴 | **§7.2-⑮ 的 7 项基线有 4 项是 E59 入仓前的旧值**。实测 `VisualizerThemeTest.kt`：`:82 = 33`✓ / `:93 = 30`✓ / `:94 = 30`✓ / `:126 off = 29`（原写 28）/ `:127 on = 30`（原写 29）/ `:137 labels = 33`（原写 32）/ `:145 names = 33`（原写 32）⇒ 照抄这四项会**改错常量、门禁必红** | ⑮ 逐项给出「源码行号 + 实测现值 → 目标值」；附录 F 的历史数字按惯例不改写 |
| 3 | 🔴 | **§7.2-⑭ 的名册口径已过期**：实测 `docs/visualizer-effects-list.md` 已是 `共 33 个效果`、BASIC 9 / **ADV 21** / ULTRA 3，**E58（`:53`）/ E59（`:54`）两行都在**（第三轮写「只到 31 套、缺 E58/E59 两行、ADV 19→21」已不成立）；且 E60 选的是 **ULTRA**，不该动 ADV | ⑭ 重写：只给 ULTRA 段加一行，`33 → 34`、ULTRA `3 → 4`、BASIC/ADV 不动、恒在 `30 → 31`；并列出该文件自身的旧注矛盾（`:59` 29 套 vs `:64` 31 套、`:60` ADV 19 vs `:11/30` ADV 21）一并修 |
| 4 | 🟠 | **全流程缺 docs 两分支一致性这一步**。`scripts/check_doc_parity.py` 逐字节比对 `main` ↔ `feat/e51-private` 的整个 `docs/` 树（实测当前 ✅ 零差异，白名单只有 7 项 E51/E52 上游衍生件），而本方案、`visualizer-effects-list.md`、`technical-overview.md` 全在 `docs/` 下 ⇒ 只在 main 改就会**本机判红**（`DocParityGateTest`） | M4 内容加「文档同步私有分支过 parity」、DoD 加「`check_doc_parity.py` 绿」、§11 验证命令补两条脚本、§13 新增「撤文档」一行 |
| 5 | 🟠 | **两份副本无一致性门禁**：§7.8 用 rsync 把 `docs/archive/mountain-climb/` 拷成 `app/src/main/assets/qingcheng/`，而附录 A-1/A-2 的页面代码 M1 后还会继续在副本里改 ⇒ 真机调试很容易只改一边，形成静默漂移（E59 为此留了「原型 HTML 与 assets 逐字节一致」的单测先例） | §7.8 末尾加「两份副本会漂移」注与门禁建议；M0 DoD 加「与副本逐字节一致」 |
| 6 | 🟡 | §7.4 写「**两处**必须偏离 E54」，但 §10.5 代码块（`:1069`）多写了一行 `mediaPlaybackRequiresUserGesture = false` —— 实测 E54 / E41（`WorldGlobeRenderer`）/ E59（`ForestCabinWebView`）**都没有**这条，且 M1 已删光页面音源 ⇒ 无必要，且与本表自相矛盾 | §7.4 加 ⚠️ 注：建议删该行，否则偏离表要记成三处 |
| 7 | 🟡 | §7.4 DOM Storage 的理由是「关掉后**写入抛异常**」—— 实测副本 10+ 处 `localStorage`（`quality.js:54/63`、`entry.js:13/69`、`effects-settings.js:40/81`、`fps-display.js:54/60`、`trail-journal.js:201/237`）**全部包在 `try/catch` 里** ⇒ 不会抛给上层、不会白屏；真实代价是画质档 / 竖屏偏好 / 拾景进度每次复位 | 该行按实测改写（结论不变，理由修正），并把 key 位置 `:25`、`entry.js:6` 补进去 |
| 8 | 🟡 | **体积数字整体过期一轮**（副本 12-21 又改过）：实测 100 文件 **2,361,845 B**、音频 7 项 **83,078 B**、去音频 **2,278,767 B**、逐文件 deflate **784,250 B**、zipfile 实打包 **795,766 B**、`trail-lettering.js` **1,019,242 / 403,967**。且第三轮的「音频 83,269 B（footsteps 61,637 B）」与另 6 个 JS 实测 21,441 B **不自洽**（61,637 + 21,441 = 83,078）。§8.4 的「2.20 MB」还与 §8.5 的「2.18 MB」互斥（附录 E-9 只修了附录 D 那行） | §2.2 / §7.8 / §8.2 / §8.4 / §8.5 / M0 六处按实测更新，并注明测量时间与差异来源；`three.min.js 747,318 / 185,367`、`post-processing 45,380 / 14,211` 两行新旧一致，未动 |
| 9 | 🟢 | 引用行号漂移（结论不变）：main 舞台 `photoWall?.onFrame(frame())` 实测 **:303**（原写 298-302）、`fpsMeter.onFrame` **:292**（原写 290）、View 分支 `key(active) {` 在 **:611**、`Key.DirectionUp/Down` 在 **:469 / :484**；覆盖层舞台被扁平化重生成后整体 +2：`:366-370`→**:372**、`:561,584,649`→**:563,586,651**、`:249,341-346,1065`→**:251,346-348,1066**、`:320-322`→**:315-324**、`:727-729`→**:727-730** | §7.9 与 §2.2 就地订正；附录 F 的历史记录保留原值 |
| 10 | 🟡 | **副本 README 会被 M1 改成过期文档**：`docs/archive/mountain-climb/README.md:81` 现在明写「自动游览走到终点**会停下，不会循环**，这是原版行为」，而 §5.6 / §11.1 第 3 条要把它改成**淡出 → 回起点 → 淡入、连圈**（玩具模式与展演模式同一条代码路径）；`:46` 起的「本副本的改造 = 3 个文件」与 `:93` 的「99/99 一致、改造后仅 2 个 JS 不同」也会随 §7.1 的 8 处改动全部失效 | M1 行的 DoD 加「同步 README」；落地时把改造清单从 3 条续写到实际条数 |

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

---

## 附录 H：第五轮裁决落地记录（2026-12-21）

所有者给出 7 条裁决，本轮全部落进正文。与前四轮不同，**这一轮主要是"删需求、减代码"** ——
净效果是页面侧改动从 8 处收敛到 9 处但每处更小、频谱链路砍掉一半、循环从三态状态机缩成一行。

| # | 所有者裁决 | 编号 | 落点 | 连带作废 / 实测依据 |
|---|---|---|---|---|
| 1 | 不要降到 ADV | ⑥ | §7.2 档位注、§9-A10 前言 | 保持 `Tier.ULTRA` ⇒ MEDIUM/LOW 画质下选择器**看不到**本效果（与 E41/E54/E57 同现状），本轮起记为**明确保留**而非缺陷 |
| 2 | 天气标签 + `renderFps()` 要做，不是可选 | ⑦ | §6.4 重写、§7.9 标题与 ④ 小节、§11-M3、A4/A6/A15 | 原「v1 标签不进画面」作废。⚠️ 公开分支舞台**没有** `EnvLabelBadge`（只在私有覆盖层且只对 `HIGHWAY`）⇒ 是**在 main 新增**，不是改覆盖层 |
| 3 | 自动巡航不用频谱驱动，按原型巡航 | ⑧ | §5.1 重写、§3 架构图、§4.1/§4.2、附录 A-2 | 废止：`move(dt,follow,scenic,mod)` 第 4 参、`speed`/`pitchBias` 映射、`\|Δspeed\|≤0.9/s` 限幅、`bpm` 步频、`pulse` 呼吸。巡航恒 `walkSpeed=1.56`（`walker.js:3`） |
| 4 | 频谱改驱雨丝、涟漪等 | ⑨ | §5.2（新写，4 个落点全带 `文件:行` 实测依据） | 落点：`drizzle.js:48/51`（雨丝密度/速度）、`showers.js:33`（涟漪）、`runtime.js:55`（风摆）。⭐ 关键警告：`weather.values.*` 每帧被 `weather.update()` 重写（`weather.js:38-40`）⇒ gain 只能在 `runtime.js:54` **之后**读，写在 `setAudio` 里会**静默失效** |
| 5 | 到头无感循环，不需要淡入淡出，按原型来 | ⑩ | §5.6 重写为**一行** | `if(station>=260)stopTour()` → `startTour()`（`startTour` 已含 `place(0)`+归零，`walker.js:133-140`）。整块作废：`#trail-fade`、`walk.css` 追加、`wrap`/`fade`/`stepWrap`、`rewind()`。**并订正一个事实**：原型本身不循环（`walker.js:82/147`、副本 `README.md:81`）⇒ 循环是新增行为 |
| 6 | APK 中不要玩具模式 | ⑪ | §7.5 重写为"唯一形态" | 废止 `?showcase=1` + `showcase.js` + `window.TrailShowcase` 判定链；改 `styles/showcase.css`（无 body class 前缀）+ `walk.js` 无条件 `startTour()` |
| 7 | APK 代码中不需要浏览器直开 | ⑫ | §1.2、§5.5、§6.4、§4.2/§4.3、§11.1 | 废止页面方向键兜底、`cycleWeather()`、`state()`；⛔ M1 自测**不再**用双击 `index.html`（改为 App 内或 localhost 静态服务） |
| 8 | 不需要修改现有 html 原型，只作对照 | ⑬ | 顶部裁决、§7.1 表头、§7.3、§7.8 流程反转 | ⭐ **改造落点从 `docs/archive/mountain-climb/` 迁到 `app/src/main/assets/qingcheng/`**；打包顺序改为"原样拷贝 → 排除音源 → 只改 assets 那份"。⇒ 附录 G-9 提的"两副本逐字节一致断言"**作废**，改为 §7.2-⑰ 的**差异清单断言** |

### 本轮新发现（三个此前未记录的坑）

| # | 发现 | 依据 |
|---|---|---|
| N1 | 🟠 **`setOnTouchListener` 挡不住 `keydown`** —— 遥控器确认键会以 key 事件落到页面，`walker.js:142` 的 `keydown → stopTour` 会打断巡航 | 原方案靠 `controls.setEnabled(false)`，但实测 `controls` 实例**不在 `window` 上**（页面只暴露工厂：`createTrailWalker` / `TrailNature` 等），注入拿不到 ⇒ 改为删该行或在 assets 那份处理（§7.5） |
| N2 | 🟠 **画质强制方式随裁决 ⑫ 失效** —— `window.TrailShowcase` 已废 ⇒ §8.1 改为宿主在 `onPageStarted` 写 `localStorage['qingcheng-quality-v1']`，页面 `quality.js:54` 自己读，零页面改动 | `quality.js:25`（key）/ `:54`（读）/ `:95`（`mode==='auto'` 才自适应） |
| N3 | 🟡 **排除音源必须配守卫，否则白屏** —— `runtime.js:25` 无条件 `N.sound(...)`；7 个音频模块只挂 `TrailNature.*`、不定义任何 window 全局、无别处引用 ⇒ 缺文件表现为**静默无定义**（`shouldInterceptRequest` 返 200 空 body），不是 404 | 逐文件静态扫描实测；落实见 §8.2 + §7.1-⑥ |

### 口径变化一览

| 项 | 第四轮 | **第五轮** |
|---|---|---|
| 页面侧改动落点 | `docs/archive/mountain-climb/`（8 处） | `app/src/main/assets/qingcheng/`（9 处），副本**冻结** |
| 频谱消费方 | 巡航步速 + 俯仰（v1）＋ 场景（M4） | **只有**雨丝 / 涟漪 / 风摆 |
| `setAudio` 契约 | 16 浮点 + 8 标量（含 `bars`） | **4 个 EMA 标量 + `seq`**（≈90 B/包） |
| 到头循环 | 0.45 s 淡出 → `rewind()` → 0.45 s 淡入 | `startTour()` **一行**，无遮罩 |
| 舞台接线 | 3 处必做 + 1 处可选 | **4 处全部必做** |
| 音源 | 从副本删除（副本会变静音） | 只在 assets 那份排除 ⇒ **副本仍有声** |
| 打包文件数 | 93 | **96**（93 + 新增 host.js / spectrum.js / showcase.css） |
| 自测方式 | 双击 `index.html` + `?showcase=1` | App 内进入，或 `http.server` 指向 assets（§11.1） |

### 第五轮复核通过（**照做即可，不用再动**）

- §5.2 四个 gain 落点的**文件:行全部实测命中**；`drizzle.js:49` 的 `mesh.visible` 与 `showers.js:28` 的 `v.rings/v.drips` 开关链也确认存在。
- 冻结副本完好：90 个 JS 逐个 `node --check` **0 失败**；对外只有 `s1.hdslb.com`（SDK，§7.1-① 处理）与 2 个视频链接文本。
- 页面侧 DOM 出口经实测确认可用于对照排查：`#weather-options button[value=…]`（`weather.js:25-33` 真走 `select`）、
  `#trail-weather` 的 `title`（`:22`）、`body.classList` 的 `touring`（`walker.js:131/139`）——
  ⚠️ 但 v1 **不用**这套注入点击（我们改的是 assets 那份，直接抽 `set()` 更干净）；此处仅记录为排障手段。
- §7.9 四条接线的必要性不变（View 分支 `:605-622` 一次都不更新 `renderCtx`），裁决 ⑦ 只是把第 ④ 条从可选提为必做。
- `check_doc_parity.py` 白名单仍只 7 项上游衍生件 ⇒ `assets/` 在 `app/` 下，不受 docs parity 影响。

### 所有者随后追答（2026-12-21 本轮内，已落地为裁决 ⑭⑮）

| # | 所有者答复 | 编号 | 落地 |
|---|---|---|---|
| 1 | A12 瞬移「**先实现再看**」 | — | §5.6 保持裁决 ⑩ 的一行实现；A12 只验「无遮罩节点 + 继续行进 + 3 圈不卡死」，瞬移观感**列为真机待观察**（⛔ 不写成"已验收无问题"） |
| 2 | 天气标签**右下**，与 E51 像素城市 / E52 旷野公路一致；**歌名左下、歌词上方** | ⑭ | §6.4 新增「画面叠加层布局」表 + §7.9-④ 给出 5 个施工锚点：复用 `EnvLabelBadge`（覆盖层 `:1321-1337` 原样搬，参数一个不改）、`align(BottomEnd)`、TV `bottom=12/end=20`、手机 `bottomStripPx+12/end=20`、2 Hz 轮询仅变化时更新 |
| 3 | **不算"零交互"** —— 上下键还能切天气，方式与 E51/E52 一致 | ⑭⑮ | 全文措辞订正（§0/§1.1-R6/§7.4/§7.5/附录 H）；§6.4 新增「按键交互口径」对照表：上键=下一档、下键**同向前进**、竖滑同款、确认键无动作、触摸拖拽无效；A17 竖滑由"可选"升为**必测** |

⚠️ 答复 2 有一处要分清的细节（已写进 §6.4）：**E51 用的不是 `EnvLabelBadge`**，它是独立的
`ui/components/LofiCityCard.kt:53` 多行卡片（自带 `CityRegistry`、250 ms 轮询、过场显隐）。
E60 只有一个档名，所以对齐 **E52 的单行 `EnvLabelBadge`**；"与 E51 一致"体现在**方位与模式**
（右下 `BottomEnd`、只在对应主题显示、低频轮询、空串不渲染），⛔ 不是照搬那个卡片组件。

### 本轮再核出的三个实施级硬约束（第五轮追答后新发现）

| # | 发现 | 依据 | 影响 |
|---|---|---|---|
| N4 | 🔴 **§7.9 的接线会让 `VisualizerStageThemeAgnosticGateTest` 判红** —— 该门禁要求舞台主题常量 ⊆ `ALLOWED_THEME_CONSTANTS`（现仅 3 个），而 ③④ 必须写 `VisualizerTheme.QINGCHENG_TRAIL` | `VisualizerStageThemeAgnosticGateTest.kt:26-28 / :46-54 / :84-89`（抽取式 `\|去注释后\|`，代码里算、注释里不算） | 新增 §7.9-⓪ 前置步骤与 §7.2-⑱；⚠️ 测试树不被覆盖层遮蔽 ⇒ **两分支同一份，必须同步**；这也使 E60 比 E51/E52 **多一个改动文件**（那两套的接线在覆盖层，扫不到） |
| N5 | 🟠 **上键分支的窗口余量只有 41 字符** | `LyricsStageManualSwitchTest` 正则 `Key\.DirectionUp[\s\S]{0,400}?applyLyricsStageMode`，main 实测距离 **359**/400 | ⛔ 上键新代码只能插在 `applyLyricsStageMode(+1)` **之后**（`else {` 块内），前面连一行注释都加不下 |
| N6 | 🟠 **竖滑不许开第二个 detector** | 私有分支 `HighwayEnvManualSwitchGateTest:255` 断言 `detectVerticalDragGestures(` 计数 = 1；`LofiCityManualSwitchGateTest:104` 用 `lastIndexOf` 定位；main 现仅 `:530` 一处 | E60 竖滑必须复用 `:530` 块；竖滑→`applyLyricsStageMode` 距离实测 615（窗口 1200，余量 585），按 §7.9-③ 形态插入后不变 |

| # | 真机待观察（⛔ 未观察到问题也记为「待观察」，不写「已验收」） | 判据 / 回退 |
|---|---|---|
| 1 | A12 瞬移观感：跳到起点那一下是否刺眼 | 先按裁决 ⑩ 实现并实测记录；不可接受则回退第四轮淡入淡出（代码在 `31e47b1`，代价是加回 `#trail-fade` + `walk.css` 一处 + 三态状态机） |
| 2 | 传送瞬间水面反射有无一帧陈旧画面 | `capture` 缓存链不在 `world.revision` 上（§5.6）；有则补一个 `onRewind?.()` 回调即可，仍不需要 fade 层 |
| 3 | 电视端（Chrome 39）实际表现 | 按裁决 ① 不额外兼容，但占位层必须常驻、不得纯空白（A11） |
| 4 | 首帧耗时是否落在 1.5–3 s | 超 4 s 需挂导入遮罩；看 logcat `first frame` 与 `Qingcheng.ready()`（§8.4 / A4） |
| 5 | 触摸被吞后手机端返回/切效果是否仍正常 | 禁焦三件套 + Compose 焦点；`setOnTouchListener` 只作用于 WebView（§7.4 偏离 3） |

---

## 附录 I：2026-12-22 手机 30fps 性能追补（所有者裁定「直接做激进低档」）

**起因**：所有者真机反馈 E60 在手机上约 15fps，要求优化到 30fps；先出方案，所有者选定「直接做激进低档」。

**根因**：宿主 `onPageStarted` 注入的是 `{"quality":"high","scale":1}`，而 `quality.js` 的 `read()` 把保存的 `quality`
当成模式（`levels.includes(saved?.quality) ? saved.quality : 'auto'`）⇒ `mode='high'`，自适应降档（仅在 `mode==='auto'` 时运行）
**从未生效**，手机被钉在 `high` 档（主目标约 369 万像素 / 4× MSAA / 6 级 Bloom / 水面反射 .65@30Hz / 阴影 2048）。

**改动**（4 个文件）：

| 文件 | 改动 |
|---|---|
| `QingchengTrailRenderer.kt` | `localStorage` 注入改 `{"quality":"auto","scale":1}` |
| `src/app/quality.js` | 触屏 `startingLevel()` 起手 `low`；`low` 档调为激进低档（`waterScale .25` / `waterInterval 1/10` / `maxFps 30` / `bloom:false`）；四档加 `maxFps`（low/medium 30、high 60、ultra 0 不锁帧）与 `bloom`；帧限速器按当前档位取 `maxFps`；自适应升档不再排除触屏，headroom 按当前档上限判定（30→≥27、60→≥55），降档后 `ceiling` 记住失败档不再反复重试（高配硬件会升到更清晰档位） |
| `src/app/walk.js` | `antialias:false`；按档位经 `post.getSettings()/setSettings()` 开关 Bloom；启动打印 `Qingcheng gpu=…` 与换档 `Qingcheng profile=… mode=… buffer=WxH` |
| `QingchengAssetDiffGateTest.kt` | `ALLOWED_MODIFIED` 加 `src/app/quality.js` |

**未改**：`vendor/`、`config/process.json`、`stream.js`、`docs/archive/mountain-climb/`（冻结）、效果注册表与交互（巡航、天气循环/手动切档、频谱增益、右下天气标签均保持）。

**真机待观察**：手机巡航 ≥30 s 的真实帧率（`renderFps()` 徽章 / logcat `Qingcheng gpu=…`、`profile=low`）、高配机是否在平滑保持上限后自动升到 `medium`/`high`、升档失败后是否稳定回退且不再反复重试；电视与手机同款自适应，当前测试电视（Chrome 39）按裁决 ① 仍预期黑屏占位，其他可运行 E60 的电视同样按实测帧率升档；是否仍不足 30fps 需进一步降档（关闭 HDR 等）；⛔ 代理未操作设备。


---

## 附录 J：2026-12-22 代码复审（E60 落地后首审）与修复

**范围**：`66e2de5..3c3dbcf`（E60 落地 `1d4774e` + 手机性能追补 `3c3dbcf` + 三笔方案文档）。基线：`:app:testDebugUnitTest --offline` **4115 例 / 0 失败 / 1 跳过**；10 个改动 JS `node --check` 过；`check_doc_parity` / `sync_private_overlay --check` 退出 0。

**本轮落地（不升版本号，沿用 v2.40.4）**：

| # | 落点 | 改动 |
|---|---|---|
| P2 | `src/effects/rain/drizzle.js` | 雨速改**累计相位**（`dt=time-last; phase+=dt*g.rainSpeed; clock.value=phase`，`dt` 封顶 0.1 s）—— 原来 `time*g.rainSpeed` 把绝对时间乘时变增益，会话越久雨丝越抖（见 §5.2 的 ⛔ 注） |
| P3 | `src/app/quality.js` | `select.onchange` 手动切档时 `ceiling = levels.length - 1`（否则降过档后切回「自动适配」再也不会探升） |
| P3 | `QingchengTrailRenderer.kt` | `onPageStarted` 复位 `documentReady / firstFrame / apiVersion / versionAsked` 并把占位层恢复 `VISIBLE`（`webglcontextrestored` → `location.reload()` 后状态归零）；握手只在重载后第一次 poll 问版本（`versionAsked`）；注释行号 `:54` → `:58-63` |
| P3 | `index.html` | 删掉 `<script src="src/effects/spectrum.js">`（`walk.js:9` 的 `window.TrailNature={}` 会清掉它，白载；只留 `walk.js:20` 那条） |
| P3 | `QingchengAssetDiffGateTest.kt` | `repoRoot() ?: return` → `error(...)`（找不到仓库根不再静默通过） |
| 文档 | 本方案 §4.2 / §4.3 / §5.2 / §7.1-⑨ / §12.2 / §12.3 + `docs/technical-overview.md` §10.477 数字订正 + §10.478 + `CHANGELOG.md` | 清掉实现前残留口径（`bars` 全 0、`Qingcheng.state()`、「公开分支默认如此」「强制 high」） |

**真机复验（所有者手机，2026-12-22）**：

| 项 | 结果 |
|---|---|
| ① E60 内竖滑切天气 / 横滑切效果 | ✅ **实测正常** —— 复审里「`setOnTouchListener{_,_->true}` 会让 Compose `pointerInteropFilter` 消费指针、外层横竖滑 detector 被取消」的静态推断**撤回**，真机为准，`setOnTouchListener` 原样保留 |
| ② 手机巡航流畅度 | ✅ **达到预期，比较流畅**（`3c3dbcf` 性能追补生效） |
| ③ 细雨天气下音乐起伏时雨丝是否抖 | 待观察（对应 P2，已修） |
| ④ 电视端黑屏占位 | 待确认（裁决 ① 预期） |
