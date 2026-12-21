# 可视化效果列表

> **版本**：v2.40.4（versionCode 244）
> **更新日期**：2026-12-21
> **来源**：`app/src/main/java/com/nasmusic/tv/data/model/AppSettings.kt` — `VisualizerTheme` 枚举

> 共 **34** 个效果，分三档。档位只决定「在哪种画质下可选」：

- **BASIC** —— 三档画质全可用。
- **ADV** —— 逐项门控：看该效果**是否真的读取** `ctx.quality.maxParticles`（枚举第 4 参 `needsParticleBudget`），
  不按 tier 一刀切 ⇒ 21 套里 20 套三档全可用，仅 `E14 节拍烟花` 在 LOW 档被挡。
- **ULTRA** —— `supports()` 要求 `allowFramebuffer`，该字段只有 `HIGH` 为 `true` ⇒ MEDIUM / LOW 一律不提供。

增删历史、实现细节、真机验收记录见 `docs/technical-overview.md` §10。

## BASIC 档（9 套）

| 序号 | 枚举键 | 显示名 |
|---|---|---|
| E56 | CASSETTE_TAPE | 磁带 |
| E05 | CIRCULAR_RING | 圆形频谱环 |
| E25 | HYPNOTIC_FUNCTION | 催眠 |
| E30 | RADAR_GRID | 雷达 |
| E33 | CONCENTRIC_GEARS | 齿轮 |
| E35 | LIGHT_BEAMS | 光轴 |
| E37 | MOLECULE | 分子 |
| E38 | VINTAGE_TV | 怀旧 |
| E43 | SEASIDE | 海边 |

## ADV 档（21 套）

| 序号 | 枚举键 | 显示名 |
|---|---|---|
| E13 | LIQUID_GRID | 液态网格 |
| E14 | BEAT_FIREWORK | 节拍烟花 |
| E15 | LIQUID_RIPPLE | 液态涟漪 |
| E16 | MATRIX_RAIN | 数字雨 |
| E17 | CONSTELLATION | 星座 |
| E29 | ORBITAL_RINGS | 太阳系 |
| E39 | PHOTO_WALL | 照片墙 |
| E40 | DNA | DNA 双螺旋 |
| E42 | STAR_TRAILS | 星空星轨 |
| E44 | MOONLIT | 明月 |
| E46 | TRIPOD_FOG | 迷雾之战 |
| E47 | SNOW_CEDAR | 雪松 |
| E48 | DESERT_SMOKE | 大漠孤烟 |
| E49 | BIRDS_FLOCK | 鸟群 |
| E50 | QIANLI_SCROLL | 千里江山 |
| E51 | LOFI_CITY | 像素城市 ⚠️ |
| E52 | HIGHWAY | 旷野公路 ⚠️ |
| E53 | LYRICS_STAGE | 歌词舞台 |
| E55 | ARCADE_GAMES | 街机合集 |
| E58 | RAIN_ON_GLASS | 午夜窗雨 |
| E59 | FOREST_CABIN | 林溪木屋 |

> ⚠️ **`E51 像素城市` / `E52 旷野公路` 只存在于带变体开关的构建**：受编译期开关
> `BuildConfig.LOFI_CITY_ENABLED`（Gradle 属性 `lofi.city`）/ `BuildConfig.HIGHWAY_ENABLED`
> （`highway.enabled`）控制，**公开版与 CI 缺省关闭**
> ⇒ 这两套在公开包里**不出现在效果选择器里**（公开版可选 = 32 套）。
> 上面的 **34 套 / ADV 21 套**是**含这两套**的口径。
>
> ⭐ **`E55 街机合集` 已在 v2.39.18 起公开**：所有者 2026-11-10 裁定「魂斗罗应当是公开的、在 main 分支下的」
> ⇒ 实现、图集与测试全部入 `main`，编译期开关 `BuildConfig.ARCADE_ENABLED`（`arcade.enabled`）**缺省 true**
> ⇒ 公开版**可选 = 32 套**（= 34 − E51 − E52）。要裁掉它就把 `arcade.enabled` 显式写成 `false`。
>
> `E55 街机合集`：唯一**单文件运行时整合**的效果（`visualizer/arcade/`），256×240 逻辑分辨率、
> 一次 `glDrawArrays` 画完全场景，绘制路径零分配；自动玩 bot 驱动、无需遥控操作即可自行推进。
> 渲染器 ⛔ **不读** `ctx.quality.maxParticles` ⇒ `needsParticleBudget = false` ⇒ **三档画质全部可选（含 LOW）**。
> 实现已公开入仓（`visualizer/arcade/` + `app/src/main/assets/e54_arcade/contra_atlas.png`），
> 素材出处与许可事实见 `docs/archive/e54-sprite-attribution.md`。
> 编号为 **`"55"`**（✅ 2026-11-10 所有者裁定「按已开发完成代码中既有的现实来确认」= 枚举 `ARCADE_GAMES` 的
> `ordinalLabel`）：`"54"` 已被 `E54 生态地球` 占用并随 v2.39.14 发布（改号会让老用户看到编号跳变）⇒ ⛔ 不改回 `"54"`。
> ⚠️ 脚本与历史文件名仍带 `e54_` 前缀（`scripts/e54_*.py`、标记区 `E54-POOL10`、`app/src/e54-upstream/`）——
> 那是脚本 ↔ 文档的契约与历史文件名，**效果编号是 E55，文件名不动**。
>
> `E50 千里江山` 归 ADV：分块运行时生成（默认走**忠于上游**路径 = 绢白纸底 + 单块场景位图；
> 设色路径 = 8 层位图合成），确实「比 BASIC 重」，但渲染器
> ⛔ **不读** `ctx.quality.maxParticles`（数量只按 `fx.level` 三档表调）⇒ `needsParticleBudget = false`
> ⇒ **三档画质全部可选（含 LOW）**。编号取 `"50"`（E51 像素城市占 `"51"`、E52 旷野公路占 `"52"`），
> 与 BASIC 档的 `E43 海边` 不重号（§10.281）。
>
> ⭐ **2026-11-06 定稿**（上游 `shan-shui-inf`，MIT）：默认路径 = 上游**绢白纸底 + 线描 + 单一世界空间 +
> 恒速 + 整幅 multiply**；远山按所有者裁定改成**半透明墨晕**（不再是白）；
> 画面**无限连续**（只裁不重置）。方案与验收细节已归档 ⇒ `docs/archive/shan-shui-inf-porting-plan.md`。

> `E58 午夜窗雨` 是原生 Canvas 2D 效果（5 类离屏位图合成），零外部资产；
> 渲染器不读 `ctx.quality.maxParticles` ⇒ `needsParticleBudget = false` ⇒ 三档画质全部可选。
> 编号 `"58"`。
>
> `E59 林溪木屋` 是原型 HTML 的 WebView 完整移植（`assets/forest_cabin/index.html`，与原型逐字节相同）：
> 胡桃木圆底座上的溪畔木屋 —— 溪流 / 池塘 / 水车 / 板岩屋顶 / 石烟囱 / 森林 / 睡莲 / 栈桥 / 划艇 / 炊烟 / 花粉，
> 全部贴图运行时程序化烘焙，零外部资产。频谱 12 条增量调制：低频→波幅/窗光，中频→流速/树摆，
> 高频→波光/花粉，节拍→窗光脉冲 + 涟漪环，`sectionEnergy`→炊烟/天光；64 柱频谱→溪面顺流漂移的光纹。
> 花粉 150 / 炊烟 18 / 涟漪 4 环为固定池，不读 `ctx.quality.maxParticles` ⇒ `needsParticleBudget = false`；
> 音频经 JS 桥驱动时间流速 / 灯光 / 天光，场景本体一行未改；按所有者裁决「先完全移植、不考虑电视」。
> 编号 `"59"`。

## ULTRA 档（4 套）

| 序号 | 枚举键 | 显示名 |
|---|---|---|
| E41 | WORLD | 世界 |
| E54 | ECO_GLOBE | 生态地球 |
| E57 | LIGHTHOUSE | 灯塔 |
| E60 | QINGCHENG_TRAIL | 雨后青城山 |

> `E41 世界` 是 WebView + WebGL 的 3D 地球（完全离线）。归 ULTRA 的理由：2026-10-06 真机故障
> ——**电视端 WebView 只画首帧**，MEDIUM / LOW 用户会看到一块静止的地球，所有者裁决改为仅最高画质档提供（§10.215）。
> ⛔ 2026-11-07 下线 E18「反馈残像」后，ULTRA 档只剩 E41；2026-11-08 新增 E54 后为两项（均为 WebView 宿主）。
>
> `E54 生态地球` 是**第二套 WebView 效果**（与 E41 **并列**的独立场景，不是 E41 的子模式）：
> 150 棵树 / 19 只动物 / 山脉 / 龙卷风 / 三层云 / 极光 / 流星 / 四季循环，
> 页面与 16 个模型、6 张贴图全部离线内置，三份 three.js 库**复用** E41 的 `assets/globe/`。
> 归 ULTRA 的理由与 E41 **完全相同**（WebView 宿主的设备上限，见 §10.215）⇒ 电视端同样会黑屏。
> 实现：`docs/archive/eco-globe-webview-plan.md`。
>
> `E57 灯塔` 是本档**唯一非 WebView 宿主**的效果（`GLSurfaceView` + GLES 3.0，7 pass / 8 program）。
> 归 ULTRA 的理由是**算力**而非宿主：44 步/像素的云层 raymarch + 150,528 顶点海面 + 4 趟高斯模糊 + bloom。
> 运行时按原型口径**自动降画质**：设备像素按 `min(dpr, 2)` 封顶、主画布按档位像素预算缩小
> （原型 4 档，最高档 2.3 MP），平均帧时 > 22 ms 自动降档；原型 4 档仍不够快的弱 GPU 再走 5 个追加档
> （最低档主画布 10 万像素、海面网格抽稀 4×、天空隔帧重算；其中后 4 档同时把云层、反射探针与光束的
> 主步进次数降到原型的一半以下（光照步数不动）——只换着色器的 `#define`，原型着色器文本不动）。
> ⇒ 只有 `allowFramebuffer` 的 `HIGH` 档才提供，MEDIUM / LOW 一律不出现在列表里。
> 编号 `"57"`；`needsParticleBudget = false`（不读 `ctx.quality.maxParticles`）。
>
> `E60 雨后青城山` 是 WebView 承载的 Toy 山路移植（`assets/qingcheng/`，公开效果、无编译期开关）：
> 第一人称自动巡航（恒速）+ 频谱驱动雨丝 / 涟漪 / 风摆；切歌自动换天气（`雨后 → 晴天 → 山雾 → 细雨` 单向循环），上下键 / 手机竖滑手动切一档；
> 右下角显示当前天气标签，帧率取页面自报。归 ULTRA 的理由与 E41/E54 相同（WebView 宿主的设备上限，
> 见 §10.215；电视端 Chrome 39 不支持）⇒ 仅 `HIGH` 画质档提供。`needsParticleBudget = false`；编号 `"60"`。

## 门控的三个特殊项（容易漏）

1. **E39 照片墙是唯一有「列表级」门控的效果**：`VisualizerTheme.selectable(photoWallAvailable)` 在三个照片来源
   开关全关时把 `PHOTO_WALL` 从列表里过滤掉（指示器不显示、左右键也切不到）。其余 31 套恒在列表里（受画质档约束）。
   （E51/E52 的过滤是**编译期**决定的 `publishable()`，不是运行时 `selectable()`，不属本节口径。
   E55 自 v2.39.18 起**默认在列表里**，只有显式 `arcade.enabled=false` 才被编译期过滤掉。）
2. **E14 节拍烟花**：ADV 档里唯一 `needsParticleBudget = true` 且非 ULTRA 的效果 ⇒ `LOW.maxParticles = 0` 时被
   `supports()` 挡下。
3. **E41**：见上「ULTRA」口径。⛔ 没有任何「按设备能力隐藏效果」的过滤逻辑（`availableThemes()` 只看画质档 +
   照片来源）⇒ E41 在不支持 WebView 上屏的设备上仍会出现于 HIGH 档。

## 已移除效果（v2.37.6 移除 11 个；v2.38.2 再移除 9 个；v2.39.13 再移除 3 个）

| 序号 | 枚举键 | 显示名 |
|---|---|---|
| E01 | IMMERSIVE_BLOOM | 沉浸辉光 |
| E06 | RADIAL_BURST | 径向星芒 |
| E08 | PARTICLE_STORM | 粒子风暴 |
| E09 | PARTICLE_GALAXY | 粒子银河 |
| E10 | MIRROR_KALEIDO | 万花筒 |
| E21 | PRISM_HOLO | 棱镜彩虹 |
| E22 | AURORA | 极光 |
| E26 | VECTOR_WAVES | 声弦 |
| E27 | PULSING_POLYGONS | 几何环 |
| E28 | BAUHAUS_SHAPES | 构成 |
| E36 | FERMAT_SPIRAL | 螺旋 |
| E03 | TUNNEL_FLY | 隧道穿越 |
| E07 | FREQUENCY_MOUNTAIN | 频率山峦 |
| E11 | GALAXY_SPIRAL | 星系螺旋 |
| E12 | SPECTRO_WATERFALL | 频谱瀑布 |
| E19 | PARTICLE_TEXT | 粒子文字 |
| E20 | PLASMA_FLOW | 等离子流场 |
| E31 | ORIGAMI_POLY | 折纸 |
| E32 | STAIRCASE_WAVE | 阶梯 |
| E34 | FRACTAL_TREE | 分形 |
| E18 | MILKDROP_FEEDBACK | 反馈残像 |
| E24 | ECG_WAVE | 心跳 |
| E23 | LYRICS_DOT_MATRIX | 歌词点阵 |

> **2026-11-07 下线的 2 个**（所有者裁决）：E18「反馈残像」= 全仓库唯一的真帧缓冲反馈（1280×720 乒乓回绘，
> 电视端填充率杀手，且长时间播放会糊成灰白）；E24「心跳」= 心电图式滚动波形。两者连同各自渲染器一并移除。
>
> **2026-11-07 下线的第 3 个**：E23「歌词点阵」被 E53「歌词舞台」的**子模式 0** 吸收
> ⇒ 老用户存的值自动回落到 **E53**（画面不变，只是入口从「独立主题」变成「歌词舞台的第 0 个子模式」）。
>
> 老用户存过的已移除主题键经 `AppSettings.kt` 的 `LEGACY_MAP` 自动回落到默认 `CIRCULAR_RING`（圆形频谱环）
> —— E23 除外：它回落到 E53「歌词舞台」。
> ⚠️ 清单靠人工维护：`VisualizerThemeTest` 不核对已删名册是否全部进表 ⇒ **删效果时必须手工补 `LEGACY_MAP`**。
> 已移除序号位保留空号，`ordinalLabel` 唯一性不受影响。
