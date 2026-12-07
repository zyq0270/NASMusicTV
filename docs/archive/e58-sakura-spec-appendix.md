# E58「樱花幻境」规格附录 —— 上游逐项提取（移植直读数据）

> **版本**：v1.0（2026-12-07，自 sakura-fantasy-main 源码逐项提取）
> **主文档**：[e58-sakura-fantasy-port-plan.md](e58-sakura-fantasy-port-plan.md)（v3.3，⛔ 已放弃归档）
> **状态**：⛔ 已放弃（随主方案，2026-12-07 所有者裁决）—— 数据表保留作未来同类 3D 场景移植的调研底稿。
> **性质**：本文是**上游技术事实的数据表**（不含上游代码文件本体；GLSL 片段为移植对账用的最小引用）⇒ 公开文档，两分支一致。
> ⛔ 表中数值是**移植对账基线**：实现必须与这里逐值一致（门禁/黄金向量的真值来源）。

---

## 附录 A：共享 uniform 集 `U`（31 项，`shared.js:17-53`）

| # | 名称 | GLSL 类型 | 语义 | 每帧写入方 |
|---|---|---|---|---|
| 1 | `uTime` | float | 全局时钟（秒） | main.js:347 |
| 2 | `uSunDir` | vec3 | 主光方向（白天=太阳，夜=月亮，交叉淡化） | environment.js:142-148 |
| 3 | `uTrueSun` | vec3 | 真实太阳方向（从不换月亮；雾/天空光学用） | environment.js:102 |
| 4 | `uMoonDir` | vec3 | 月亮方向 = `sunDirAt(h+12.6)`，y 钳 ≥0.12 | environment.js:100-103 |
| 5 | `uSunCol` | vec3 | 主光颜色 HDR（夜=月色 (0.13,0.17,0.28)）× 淡化 | environment.js:138-148 |
| 6 | `uFogSun` | vec3 | 朝日雾内散射 (1,.7,.4) | environment.js:155 |
| 7 | `uFogAway` | vec3 | 背日雾内散射 | environment.js:156 |
| 8 | `uFogParams` | vec4 | x=霾/m，y=高度雾 k，z=高度衰减 | environment.js:161 |
| 9 | `uMist` | float | 贴水漂雾强度 | environment.js:164 |
| 10 | `uWind` | vec4 | xy=风向 xz（静态），z=强度 0..~1.15，w=阵风相位（未用） | `.z` ← environment.js:167 |
| 11 | `uSeason` | vec4 | 春/夏/秋/冬权重 | environment.js:90 |
| 12 | `uSnow` | float | 地面积雪（积/融缓动） | environment.js:95 |
| 13 | `uWet` | float | 多孔表面濡湿变暗 | environment.js:166 |
| 14 | `uRain` | float | 雨强（涟漪/雨痕） | environment.js:165 |
| 15 | `uNight` | float | 0 昼 → 1 夜（`smoothstep(0.02,-0.16, sun.y)`） | environment.js:137 |
| 16 | `uFlash` | float | 闪电 0..~2.2，三脉冲衰减 | environment.js:174-191 |
| 17 | `uFlashDir` | vec3 | 闪电方向 (0,.6,-.8) | 静态，从不写 |
| 18 | `uFwCol` | vec3 | 烟花闪光合成色（对场景打光） | fx.js:571-585 |
| 19 | `uFwDir` | vec3 | 烟花闪光方向（归一化和） | fx.js:585 |
| 20 | `uFwL[3]` | vec4[3] | 最亮 3 个爆点：xyz + 强度 w | fx.js:588-596 |
| 21 | `uFwC[3]` | vec4[3] | 爆点颜色 rgb + 星云半径 w (m) | fx.js:588-596 |
| 22 | `uSkyZen` | vec3 | 天顶色（线性 HDR） | environment.js:153 |
| 23 | `uSkyHor` | vec3 | 地平色 | environment.js:154 |
| 24 | `uAmbUp` | vec3 | 半球环境光天侧 | environment.js:157 |
| 25 | `uAmbDown` | vec3 | 半球环境光地侧 | environment.js:158 |
| 26 | `uLampPos[10]` | vec4[10] | 灯 xyz + 半径 w；备用位 `y=-999`（MAX_LAMPS=10） | main.js:290-293（最近 10 盏排序） |
| 27 | `uLampCol[10]` | vec3[10] | 灯色 × lampOn | main.js:290-293 |
| 28 | `uBoat` | vec4 | x, z, 航向(rad), 速度/4 | boat.js:274 |
| 29 | `uSpirit` | float | 夜幻层（鬼火/灯笼） | main.js:366 |
| 30 | `uLampOn` | float | 灯笼/窗火黄昏→黎明点亮 | main.js:391 ← env.js:151 |
| 31 | `uViewPos` | vec3 | 观察相机位（视图/阴影两 pass 距离效应一致） | main.js:402 |

`UNIFORMS_GLSL`（shared.js:83-89）经 `patch()` 拼进每个材质；每个被 patch 材质还带世界坐标 varying `vSfWP`、积雪/濡湿、`sfLamps()` 灯光循环、`sfAtmos()` 雾。

**水面专用额外 uniform**：`uBoatInv`（main.js:356）、`uOar`（:357）、`uEddy[8]`（:358）、`uWake[16]`（:359）、`uRes/uNearFar`（pipeline.js:216-217）。

## 附录 B：Pass / 程序清单（帧序：shadow → mirror → opaque(MSAA) → copy → water+FX → bloom → shafts → composite）

| Pass | 着色器来源 | 输入 | 输出目标 + 分辨率 | MSAA | 绘制内容 |
|---|---|---|---|---|---|
| 阴影 | three PCFShadowMap 内置 GLSL | — | shadow map **2048²** | 无 | 平行光正交 **±70, near 1, far 600**，bias `-0.0004`、normalBias `0.04`；`autoUpdate=false` 每帧重画（shadowEvery=1）；光随相机 `cam + sunDir*300` |
| 镜面反射 | 场景材质（同程序） | — | Reflection.rt HalfFloat+深度，**W/2 × H/2**，mipmap + aniso 8 | 无 | 仅 layer `0\|LAYER_FXREFL(4)`；镜像相机 + 斜裁近面 `y = planeY-0.06`；LOD 替身几何按 mesh 换入 |
| 不透明世界 | 全部 patched PBR 材质 + **天空程序**（sky.js，renderOrder 1000，远平面 trick `gl_Position.zw`） | — | `rtOpaque` HalfFloat RGBA + depthTexture(UnsignedInt)，全分辨率 | **samples = dpr≥1.5 ? 2 : 4** | layer `0\|LAYER_NOREFL(3)` |
| 拷贝（解析） | `copyMat`（pipeline.js:34-42）：`gl_FragColor=tex(tColor)`、`gl_FragDepth=tex(tDepth)`、depthFunc Always | rtOpaque.color+depth | `rtMain` HalfFloat+深度，全分辨率 | 无 | 全屏三角形；**回注深度**供水面深度测试 |
| 水面 | water.js:160-603（单 ShaderMaterial） | rtOpaque.tex(tScene)、rtOpaque.depth(tDepth)、反射 rt(tReflect) | rtMain，全分辨率 | 无 | 单平面 1400×3900；反射 `textureGrad` 解析 footprint、折射偏移、泡沫、尾流、花瓣 |
| FX | **7 个程序**（fx.js）：落瓣 / 萤火虫 / 鬼火 / 流灯 / 天灯 / 烟花 / 鸟群 | rtMain 深度 | rtMain，全分辨率 | 无 | layer `1\|2` 一次绘制；FXREFL 子集在镜面 pass 重画 |
| bloom 下采 ×6 | `down`（post.js:39-63）：**13 tap** — 9 @ `(±2,±2)/(0,±2)/(±2,0)` 网格 + 4 对角 `(±1,±1)`；level 0 = 五个 2×2 象限 Karis 平均（权重 .125×4+.5），其余 `e*0.125 + diag*0.03125 + axis*0.0625 + 内对角*0.125` | 上一级 | `mips[0..5]`，**起 H/2 逐级减半 → H/64** | 无 | 亮度加权回退 `lw=1/(1+lum*0.25)` |
| bloom 上采 ×5 | `up`（post.js:64-79）：9-tap tent（`center*4 + cross*2 + diag*1)/16`，`uRadius=1` texel，加法混合 | `mips[i]` | `mips[i-1]` | 无 | 产出 `mips[0]`（半分辨率 bloom） |
| 日光 shaft | `shaftMask`（深度天空掩码 `step(0.99999,d)`，径向衰减 `smoothstep(0.55,0,r)`，`/(1+lum*0.15)`）+ `shaftBlur` 12-tap 径向，w×=0.93，抖动起点 | rtMain 色+深度 | `shaftA/shaftB`，**¼ 分辨率**，两次模糊 hop uStep `0.055` → `0.018` | 无 | 门 `facing && shaftK>0.01`；shaftK = `sunVis*(1-night)*0.55` |
| 合成 | `composite`（post.js:116-219）：5-tap Catmull-Rom 放大、色差 `uChroma`、锐化 `uSharpen`(0.12+0.4·(1−scale))、bloom 混合 `uBloom≈0.045+0.05·night`、shaft 叠加、日冕 `exp(-r*4)*0.12`、曝光×白平衡、**夜视蓝移（scotopic）**、**ACES**（拟合 mat3）、分离色调（阴影偏青 (0.94,1,1.04) / 高光偏琥珀 (1.04,1,0.93)）、饱和 1.06、阴影抬底 ×0.86、lift (0.01,0.012,0.016)、暗角 0.55、淡入、sRGB、双 hash 颗粒 `0.018+0.012·night` | rtMain + bloom + shaft | **画布（null RT）**，cssW×cssH × dpr | — | renderer.setPixelRatio(1) |

上游治理器（pipeline.js:98-184，本项目**替换**，见主文档 §9.2）：p90>19.5ms → ×0.88，misses>3% → ×0.95；探针 ×1.1 上行 + 倍增回退；scale 0.5..1.0 × dpr(≤2)；锐化随 scale。

## 附录 C：文字层字符串清单（翻译真值来源）

### C.1 标题卡 / 装载页（ui.js:208 等）
- 大字 `桜幻想`；小字 a `一舟　四季　千灯`；小字 b `Sakura Fantasy`
- 装载页：`桜`/`幻`/`想` 三字、副题 `Sakura Fantasy`、铭 `一舟　四季　千灯`、印 `出舟`、按钮 `舟を出す`/`Set sail`

### C.2 歌人（haiku.js:3-11）
芭蕉/Bashō · 蕪村/Buson · 一茶/Issa · 子規/Shiki · 凡兆/Bonchō · 良寛/Ryōkan · 千代女/Chiyo-ni（各带印章单字：芭/蕪/茶/規/兆/寛/千）

### C.3 全部 28 首俳句（地点 × 季；日文原文 + **上游自带英文译文** + 歌人）
> ⭐ **英文版直接复用上游译文**（零翻译成本）；中文版为本项目新增翻译。ZH 列为待译槽位。

| 地点 | 季 | 日文（3 行） | 英文（上游自带） | 歌人 | 中文（待译） |
|---|---|---|---|---|---|
| asagiri | 春 | 春なれや / 名もなき山の / 薄霞 | Spring, it seems — / on a hill without a name / a thin veil of haze | 芭蕉 | ▢ |
| asagiri | 夏 | 朝顔に / 釣瓶とられて / もらひ水 | The morning glory / has taken my well bucket — / I ask for water | 千代女 | ▢ |
| asagiri | 秋 | 霧しぐれ / 富士をみぬ日ぞ / 面白き | Misty drizzle — / a day that hides Mount Fuji / has its own delight | 芭蕉 | ▢ |
| asagiri | 冬 | ながながと / 川一筋や / 雪の原 | Long, so long — / a single line of river / across the snowfield | 凡兆 | ▢ |
| sakura | 春 | さまざまの / 事おもひ出す / 桜かな | So many things / they call back to mind — / cherry blossoms | 芭蕉 | ▢ |
| sakura | 夏 | 夏草や / 兵どもが / 夢の跡 | Summer grasses — / all that is left / of warriors' dreams | 芭蕉 | ▢ |
| sakura | 秋 | 山は暮れて / 野は黄昏の / 薄かな | The hills have darkened; / the fields still hold the dusk / in silver grass | 蕪村 | ▢ |
| sakura | 冬 | いくたびも / 雪の深さを / 尋ねけり | Again and again / I ask how deep / the snow has grown | 子規 | ▢ |
| bridge | 春 | 散る桜 / 残る桜も / 散る桜 | Falling blossoms — / the blossoms that remain / are falling blossoms too | 良寛 | ▢ |
| bridge | 夏 | 五月雨を / あつめて早し / 最上川 | Gathering the rains / of early summer, how swift / the river runs | 芭蕉 | ▢ |
| bridge | 秋 | この道や / 行く人なしに / 秋の暮 | Along this road / no one else is going — / autumn dusk | 芭蕉 | ▢ |
| bridge | 冬 | いざさらば / 雪見にころぶ / 所まで | Well then, let us go / snow-viewing, until / we tumble down | 芭蕉 | ▢ |
| village | 春 | 花の雲 / 鐘は上野か / 浅草か | A cloud of blossoms — / is that bell from Ueno, / or Asakusa? | 芭蕉 | ▢ |
| village | 夏 | さみだれや / 大河を前に / 家二軒 | Summer rains — / facing the swollen river, / two houses | 蕪村 | ▢ |
| village | 秋 | 柿くへば / 鐘が鳴るなり / 法隆寺 | I bite a persimmon — / and a bell is ringing / at Hōryū-ji | 子規 | ▢ |
| village | 冬 | これがまあ / つひの栖か / 雪五尺 | So this, then, / is my last home — / five feet of snow | 一茶 | ▢ |
| gorge | 春 | 山路来て / 何やらゆかし / すみれ草 | Down the mountain path, / something tender here — / a wild violet | 芭蕉 | ▢ |
| gorge | 夏 | 閑さや / 岩にしみ入る / 蝉の声 | Such stillness — / the cicada's cry / sinks into the rock | 芭蕉 | ▢ |
| gorge | 秋 | 枯朶に / 烏のとまりけり / 秋の暮 | On a withered branch / a crow has settled — / autumn evening | 芭蕉 | ▢ |
| gorge | 冬 | 初しぐれ / 猿も小蓑を / ほしげなり | First winter rain — / even the monkey seems to want / a little straw coat | 芭蕉 | ▢ |
| torii | 春 | 菜の花や / 月は東に / 日は西に | Rape blossoms — / the moon in the east, / the sun in the west | 蕪村 | ▢ |
| torii | 夏 | 大蛍 / ゆらりゆらりと / 通りけり | A great firefly / drifting, drifting / passes by | 一茶 | ▢ |
| torii | 秋 | 物いへば / 唇寒し / 秋の風 | When I speak / my lips grow cold — / the autumn wind | 芭蕉 | ▢ |
| torii | 冬 | 冬の日や / 馬上に氷る / 影法師 | Winter sun — / frozen on horseback, / my own shadow | 芭蕉 | ▢ |
| lake | 春 | 古池や / 蛙飛びこむ / 水の音 | The old pond — / a frog leaps in, / the sound of water | 芭蕉 | ▢ |
| lake | 夏 | おもしろうて / やがてかなしき / 鵜舟かな | Delightful, and then / so sad — / the cormorant boats | 芭蕉 | ▢ |
| lake | 秋 | 名月や / 池をめぐりて / 夜もすがら | The harvest moon — / I circle the pond / all night long | 芭蕉 | ▢ |
| lake | 冬 | 旅に病んで / 夢は枯野を / かけ廻る | Ill on a journey — / my dreams go wandering / over withered fields | 芭蕉 | ▢ |

### C.4 地点字幕（layout.js:168-176，jp / kana / en）
| key | z | 日文 | kana | 英文（直接复用） | 中文（待译） |
|---|---|---|---|---|---|
| asagiri | +10 | 朝霧の瀬 | あさぎりのせ | Shallows of Morning Mist | 朝雾之濑 |
| sakura | -300 | 桜並木 | さくらなみき | The Cherry Avenue | 樱并木 |
| bridge | -640 | 朱の太鼓橋 | あけのたいこばし | The Vermilion Drum Bridge | 朱红太鼓桥 |
| village | -820 | 五重塔の里 | ごじゅうのとうのさと | Village of the Five-Storey Pagoda | 五重塔之里 |
| gorge | -1230 | 竹林峡 | ちくりんきょう | The Bamboo Gorge | 竹林峡 |
| torii | -1640 | 千本鳥居 | せんぼんとりい | A Thousand Gates | 千本鸟居 |
| lake | -2080 | 御神木の湖 | ごしんぼくのみずうみ | Lake of the Sacred Tree | 御神木之湖 |

### C.5 季卡 / 按钮 / 时钟
- 季卡（haiku.js:58-63）：春/はる/The Spring Scroll · 夏/なつ/The Summer Scroll · 秋/あき/The Autumn Scroll · 冬/ふゆ/The Winter Scroll
- 季按钮：春 Spring / 夏 Summer / 秋 Autumn / 冬 Winter
- **天气按钮（ui.js:22）**：clear 晴 Clear · mist 霧 Mist · rain 雨 Rain · storm 嵐 Storm · snow 雪 Snow
- 相机按钮：follow 随 Follow / seat 座 Passenger / cinema 映 Cinematic
- 地点印章字：asagiri朝 sakura桜 bridge橋 village塔 gorge竹 torii鳥 lake湖
- 章节序数：NUM 一二三四五六七；BRANCH 子丑寅卯辰巳午未申酉戌亥
- **时钟（ui.js:531-532）**：汉字行 = `{BRANCH[floor(((h+1)%24)/2)]}の刻`（双时辰），数字行 = `HH:MM` 补零
- 提示键位（ui.js:367）：`W S`速さ · `A D`舵 · `Drag`見回す · `Wheel`寄る · `C`視点 · `Space`止まる（TV 版按键映射另定）
- 章节卡（ui.js:234-240）：地点 jp（墨字）/kana/`第{NUM}景`/3 行俳句/歌人+印；英文栏：地点 en/3 行诗/`— {poet.en}`；lake 独有 `☆The river is open source — GitHub`
- 停泊按钮：`止`↔`行`，tip `Moor`↔`Set off`；dock 组标签 `季``時``天``視`；杂项 `自``止``音``写``伝``記`
- 章成 toast（ui.js:492）：`この地　この季　この刻` / `This place, this season, this hour — the link is copied`
- 照片戳（ui.js:449-474）：红印 `桜` + 斜体 `sakura.billpwchan.art`（⛔ 域名不入 App；换成本地水印文案）
- 关于页（ui.js:401-406）：两段介绍 + 按键表 + 版权栏（Poly Haven CC0、ffish.asia CC0、Komainu by Zgon CC BY 4.0、Jizo by MTSU CC BY 4.0、Freesound CC BY 4.0、VCSL koto）⇒ **与本仓 About 署名（主文档 §八）合并**

## 附录 D：场景数据 schema（移植真值）

### D.1 天空关键帧表 `KF`（environment.js:7-15；按太阳高度正弦 `e` 分 7 行，全线性 HDR）

| e | zen | hor | sun | fs | fa | up | dn | exp |
|---|---|---|---|---|---|---|---|---|
| -0.40 | .0035,.0065,.016 | .010,.016,.030 | 0,0,0 | .016,.022,.040 | .010,.016,.030 | .020,.030,.055 | .004,.005,.008 | 3.4 |
| -0.14 | .012,.020,.055 | .070,.060,.100 | 0,0,0 | .14,.08,.10 | .035,.045,.080 | .035,.045,.080 | .008,.008,.012 | 2.6 |
| -0.03 | .045,.070,.170 | .62,.30,.20 | 1.2,.4,.15 | .75,.36,.20 | .13,.15,.22 | .10,.12,.20 | .030,.025,.030 | 1.7 |
| +0.06 | .085,.15,.33 | 1.05,.56,.27 | 5.4,2.7,1.1 | 1.3,.72,.34 | .30,.33,.42 | .26,.29,.40 | .12,.08,.05 | 1.15 |
| +0.20 | .09,.20,.46 | .85,.70,.55 | 6.2,4.5,2.8 | 1.15,.86,.56 | .38,.46,.58 | .36,.44,.60 | .16,.13,.09 | 0.95 |
| +0.50 | .08,.24,.60 | .62,.74,.88 | 6.6,6.0,5.3 | .90,.90,.86 | .50,.62,.78 | .45,.56,.75 | .17,.15,.11 | 0.85 |
| +1.01 | .07,.22,.58 | .60,.73,.88 | 6.8,6.3,5.7 | .90,.92,.90 | .50,.62,.80 | .46,.58,.78 | .18,.16,.12 | 0.82 |

插值：找括号区间，逐通道 `smoothstep(a.e,b.e,e)`；再做天气去饱和/压暗；冬季 `fa` 朝 (×0.92, ×1.0, ×1.1) 染色；曝光 ×(1+dark·0.35)。

**太阳路径** `sunDirAt(h)`：角 `a=(h-6)/12·π`；dir = E·cos(a) + S·sin(a)·0.5，y=sin(a)·0.86；E=(-0.62,0,0.78)n，S=(0.78,0,0.62)n。

### D.2 天气预设 `WEATHERS`（environment.js:17-23）

| preset | cloud | dark | fog | mist | rain | wet | snow | sun | flash | wind |
|---|---|---|---|---|---|---|---|---|---|---|
| clear | 0.42 | 0 | 1.0 | 0.55 | 0 | 0 | 0 | 1.00 | 0 | 0.45 |
| mist | 0.50 | 0.12 | 3.2 | 1.80 | 0 | 0.25 | 0 | 0.55 | 0 | 0.20 |
| rain | 0.86 | 0.42 | 2.1 | 1.00 | 0.6 | 1 | 0 | 0.22 | 0 | 0.70 |
| **storm** | 1.00 | 0.70 | 2.6 | 1.20 | 1.0 | 1 | 0 | 0.06 | **1** | 1.15 |
| snow | 0.86 | 0.28 | 2.6 | 0.60 | 0 | 0 | 1 | 0.35 | 0 | 0.35 |

缓动：天气 k=`1-e^(-0.45dt)`，季节 k=`1-e^(-0.9dt)`；雾 uniform `set(0.00007·fogMul, 0.001·fogMul, 0.011, 0)`；mist 低日 +0.8、夜 +0.6；闪电每 3+9r 秒一次，3 脉冲 @ 0 / +0.09-0.17 / +0.25-0.45，衰减 ×14，峰值 2.2×flash。

### D.3 旅程进度（journey.js）
- `DAY` 表：进度→小时 (0,5.75)(0.06,6.6)(0.16,8.4)(0.3,11.2)(0.44,13.6)(0.56,15.6)(0.66,17.2)(0.74,18.0)(0.8,18.7)(0.86,19.6)(0.92,21)(1.0,22.0)
- `weatherAt(z,season)`：z>-150 → 冬?雪:雾；gorge（-1560<z<-1180）→ 雪 / 秋?雾:雨；-1700<z<-1560 → 雾；冬 → z<-2000 晴 否则雪；否则晴
- 航线：平滑河道中心线（窗口 ±8）z=40→-2165 步 2m，贝塞尔入湖，湖内 160 段环岛 r=80；巡航 4.6 m/s；横向限制：湖 30 / 桥 ±2.2 / 其余 `w*0.55-2.5`
- layout 常量：`LAKE{x:0,z:-2330,r:188}`、`ISLAND{x:6,z:-2345,r:34}`、`Z_START=40`、`Z_LAKE=-2110`；河道控制点 `CP[z, x, w(半宽), v(谷半宽), d(深), cliff]` 26 行（z 700→-2900）；地形 = 岸/床/山高 fbm + pads；森林密度 `forestAt`

## 附录 E：FX 粒子系统（fx.js）

| 系统 | 实例数 | 逐实例属性 | 关键 uniform | 季节/地点门控 | 运动摘要 |
|---|---|---|---|---|---|
| 落瓣/叶/雪/雨 | **7000** | `aSeed` vec4 | `uCam`,`uPetal`,`uLeaf`,`uSnowFall`,`uRainFall`,`uGlow` + U | `uPetal = 春·(0.12 + 樱并木带(z -160..-700)·0.75 + 岛(z -2050..-2200)·0.6) + 岛·0.35·uSpirit`；`uLeaf = 秋·(0.15 + 峡谷窗 0.5)`；雪/雨=env | id 带：瓣/叶 0..0.3（2.1k）、雪 0.3..0.62、雨 0.62..1；slot>k 剔除（ warp 屏外）；环绕盒 瓣 70×26×70 / 雪 60×30×60 / 雨 40×22×40（`mod()` 绕相机）；落速 0.75-1.25 / 1.0-1.6 / 9-12 m/s；瓣飘摆+翻滚（rotAxis），雪相机面向 sprite 0.045-0.095，雨条痕 0.3-0.5 面向相机；近镜淡出 `smoothstep(0.6,1.8,d)`；瓣在岛区夜发亮（`uGlow`） |
| 萤火虫 | **5200** | `aA`(锚 xyz+相位), `aB` | `uK` | `夏·smoothstep(0.35,0.8,night)` | 锚沿河（离岸 1-22m，y+0.3-2.2）；Lissajous 游移 ±1.4m；闪 `pow(max(sin),4)`；可视距 1.5-180m 淡出；尺寸 0.55；加法绿 (0.65,1.0,0.32) 核心+晕 |
| 鬼火 wisps | ~**210**（鸟居隧道 70 + 湖环 90 + 岛 50） | aA/aB vec4 | `uSpirit` | `uSpirit·pulse`，黄昏→1 | 游移 ±4m，脉动 0.55±0.45；尺寸 1.3+0.8；苍焰：白核 ×4 + 蓝晕 (0.35,0.65,1.0) |
| 流灯（灯流し） | **150** | aA(r 46-150,角,rand), aB | `uSpirit` | `smoothstep(0.45,0.8,uSpirit)` | 环岛 `ang += t·1.4/r`，浮沉 y=0.22±0.03；尺寸 0.5；橙 (1,0.55,0.2) 纸盒+光晕 |
| 天灯 | **220** | aA(岛附近 xz,相位), aB | `uStart`,`uSpirit` | `smoothstep(0.7,0.95,uSpirit)` | 上升周期 T=160s，速 0.9-1.5 m/s + 风漂移；尺寸 0.9；长纸灯+底焰 |
| 烟花 | 6 槽 × **420 = 2520** | aA(方向 xyz+槽), aB | `uBurst[6]`(xyz+发射时 w), `uBurstCol[6]`(rgb+类 w) | 夏(`sw.y>0.6`) & 夜>0.6 & z<-1980；每 1.6-4.2s | 类 0 牡丹 v0=60 阻力1.45 g5；1 柳 v0=44 阻力0.9 g9 拖尾≤9；2 环（dir.y×0.08 压扁）；弹爬升 t∈[-1.6,0] 火花 3.5%；星形四边形沿速度拖条，宽 `0.3+d*0.0032`；色出 6 色板；CPU 逐爆强度 `exp(-age·(0.75\|1.3))·(1+1.8e^{-9age})` → uFwL/uFwC/uFwCol |
| 鸟群 | 3 群 × **16 = 48** | aA(偏移+槽), aB(rand,尺寸 0.8-1.15) | `uFlock[3]`,`uFlockDir[3]` | 仅昼：`(1-night)·(1-rain·0.9)·(1-snow·0.7)·(1-winter·0.5)` | 相机前方 ±45-100m 进入，y+14-40；速 8-12；扑翼爆发后滑翔；SDF 翼形（无贴图），暗色 0.045 |

共用管线：全部 = 单位四边形 `InstancedBufferGeometry`；`glowMat()` = 相机面向 sprite + 加法 + `sfTrans` 雾透射；强度 <0.002 屏外剔除。

## 附录 F：水面参数（water.js 片元着色器真值）

| 组 | 参数 | 值 |
|---|---|---|
| 流速 | 河速 | `mix(0.85, 0.06, lake)` m/s，× `(1-0.55·across²)`（岸边滞缓） |
| 平流 | 两相 | `T=uTime·0.22`，混合 `bw=\|fract(T)-0.5\|·2`，uv `(wp - flow·p·4.5)/7.5`；第二倍频 `ROT(0.8,-0.6,0.6,0.8)·uvA·2.3`，权重 0.6 |
| 涟漪 | 程序纹 | 256² RGBA8 程序纹理，56 个整波矢 k∈1..23 幅 `k^-1.25`，波峰锐化 `p-0.35p³`，aniso 8，mipmap |
| 风纹 | 两层 | `wp.xz/2.6 + wdir·t·0.35`，幅 `0.25+0.6·uWind.z`；第二 `×2.7` 幅 0.35 |
| 阵风（猫爪） | 单元 | `wp.xz/mix(30,52,lake)`，gustK `mix(0.45,0.15,lake)→mix(1.35,1.6,lake)` over `smoothstep(0.32,0.72,gust)`；currentK `0.55→1.15` 向中心 |
| 长涌 | — | `wp.xz/31` 幅 0.2 |
| 坡度幅 | calm | `0.42·calm`，calm `mix(1, 0.55, lake·(1-0.5·wind))`；未解析坡度粗糙度 sig `(0.003+0.011·(1-res))·rough` |
| 雨环 | 2 层 | 单元 2.2 / 3.1，环 `sin((r-ph·0.45)·60)`，相位速 `0.9+h·0.5`，增益 ×1.4·uRain |
| Kelvin 尾流 | 16 点航迹 | `WAKE_STEP=4.5m`（boat.js），年龄上限 45s，平流 `flow·age·1.2`；`Uv=1.2+1.2·clamp(speed,0,1.5)`，`k0=9.81/Uv²`；横向幅 `0.05·x^-1/2`，发散 `0.12·x^-1/3·(1+1.4·rc³)`；包络 `exp(-(past)²)`，层 `smoothstep(0.4,2.5,wSpd)·exp(-age/28)·smoothstep(80,50,wx)` |
| 镜面带 | 中心线平滑 | 宽 `0.6+0.3·√along`，破碎噪声 ±0.45，n ×(1−0.6·slick)，年龄衰减 /40 |
| 尾流泡沫蕾丝 | voronoi | 边 `d2-d1` 单元拉伸（横 2.8 / 纵 1.1），两尺度（0.8/0.45），珠 mask，净 ×0.45 + 搅动 0.3 ×fresh² ×`min(bspd·0.6,1)`；近场（<22m）换气泡（wq·26 / 41） |
| 船体环 | 椭圆 | `bp.x/0.78,(bp.z+0.68)/3.5`，环半径 1.05，`sin(26·d-4t)·0.35`；艏卷泡沫 ×0.6；**船体内剔除**：36 项 `HULL_WL[36]` 半宽 LUT 每 0.237m 采样（0.558→0.0） |
| 橹 Ro | 领圈/沸沫/涡 | 领圈 `exp(-dc²·600)` 涟漪 `sin(75d-11t)·0.6`；叶沸沫 `exp(-d²·450)·0.45`；镜面 `n×(1-0.6·exp(-bd²·1.8))`；8 涡：r=`0.32+0.13·age`，寿命 7s，螺旋 `(q + perp·spin·0.9)/r·k·1.3`，沿泡沫 0.035 |
| 岸泡沫 | 阈值 | `smoothstep(0.45,0,thick·V.y)·(0.4+0.6·noise)·0.55·(1-lake·0.6)`，船体/橹下排除；急流气泡线 `speed>0.45` 增益 0.22；终值 `mix(col, foamCol, foam·0.78)` |
| 反射 | 光线 | `tHit = 10+0.45·dist`，ray.y 下限 `0.25·V.y`；footprint = `J·sig·3.5 + texel·0.7`，上限 `0.08`，**NaN 回退平面投影查找**（⛔ 照搬）；反射钳 `min(refl, 64)` |
| 折射 | 偏移 | `N.xz·0.045·clamp(thick/2,0,1)`；吸收路径 `thick·1.6 + vDepth·2.0`，`exp(-path·(0.95,0.36,0.42))`；水体 (0.012,0.042,0.036)·(amb·1.3+sun·0.04)·2，冬 ×(0.8,1.05,1.15) |
| Fresnel | F | `0.02 + 0.98·(1-NdV)⁵` |
| 日耀闪烁 | 指数 | `eS=clamp(1/(sig²+0.0016),60,600)`，`pow(nh,eS)·eS·0.03·tw·2.8 + pow(nh,90)·0.6`，闪烁噪声 7/15Hz 缩放 |
| 灯笼闪点 | 10 灯 | 距离 60m，`eL=clamp(1/(sig²+0.0024),60,420)`，增益 `0.0095/(1+d²·0.008)` |
| 烟花闪点 | 3 爆 | 球代表点瓣，`eB=clamp(1/(sig²+0.003),40,330)`，沿软化 0.75 |
| 花筏（花瓣筏） | 春 | 带 z -200..-780，`sfPetals(dens=0.06+raft·0.9)`，mat 筏叠加，色 (0.8,0.46,0.55) |
| 几何 | 平面 | 1400×3900m @y=0，`riverTexture()` 2048×1 RGBA32F 查找（x, 半宽, 坡度, lake 权重） |

## 附录 G：蒙皮人物 + 船（figures.js / boat.js）

| 人物 | 文件 | 蒙皮 | 骨骼 | 材质 |
|---|---|---|---|---|
| 乘客 | figures/passenger.glb (4.79MB) | **是**（bind 量化 — `uDeq` 矩阵从 `boneInverses[0]` 恢复，figures.js:760） | `neck_01`,`head`（headLook 共享 0.4） | pas_skin, kimono（手绘振袖： bokashi 渐变 + 花瓣 + 金彩 + 绉布 bump）, kimono_lining（红红叶）, cloth（id 0.05 半襟 / 0.15 伊达襟 / 0.25+0.45 绞 / 0.35 带缔 / 0.55 足袋 / 0.65 座布团锦）, obi（龟甲纹锦）, hair, kanzashi |
| 船夫 | figures/boatman.glb (2.64MB) | **是**（米制） | `pelvis`,`spine_01..03`,`thigh_l/r`,`calf_l/r`,`foot_l/r`,`upperarm_r/l`,`lowerarm_r/l`,`hand_r/l` —— 2 腿 + 2 臂 = **4 条双骨 IK 链**（余弦定理 `twoBone()`，世界空间 pole） | man_skin（SSS wrap 光）, man_cloth（作务衣+草鞋+扣 id）, man_straw（蓑系）, man_hair（鬓灰） |
| 和伞 | figures/wagasa.glb (585KB) | 否（刚体，手持旋转） | — | wagasa_paper（红环）, wagasa_wood（骨架）, wagasa_thread（贯糸） |

**动画状态**（boat.js:201-281，逐帧驱动）：
- 船夫 `pose(o)`：`shift` 髋 ±0.05·sw，`dip` 0.015·|sw|，`lean` clamp((ahead-0.49)·0.9, -0.12, 0.35)，`turn` 0.1·sw，`grips` = 橙握 + 柄世界点，`hands` = 橙四元数，`look` pitch `-lean·0.8+…`，yaw `-0.95+0.25·sin(t·0.13)`；摇橹相位 `stroke = 0.65+min(speed,8)·0.12`；`phase += dt·stroke·2.2`；橹欧拉 `(0.04·sin2φ, 0.3·sw, 0.28·cosφ)`
- 乘客：头 look `0.06·sin(0.23t)` pitch / `0.42·sin(0.11t)+0.14·sin(0.37t)` yaw；伞慢旋（0.5·sin(0.35t)），持于 HAND `V(0.14,0.42,0.24)`，伞轴 SHAFT `V(0.04,0.927,-0.374)`，握点距端 12cm
- 蓑衣（手绘 3 层 46/54/62 茎 + 环带）挂 `spine_03`，`uRain>0.25 \|\| uSnow>0.25` 时可见
- `seatView`：座位相机下乘客头缩 1e-4
- boat.js：船体/篷/货节点 + 橙 + 艏灯出自 boat.glb；縄（单位圆柱拉伸 foot↔grip，ROPE_FOOT `V(0.4,-0.04,-2.86)`）；座位组 z=1.8；船夫位 `(-0.03,-0.0355,-3.12)` yaw 1.25；橹枢轴 `(0.42,0.62,-3.85)`；灯世界锚 `(0,1.82,4.18)` 半径 7 色 (2.2,1.1,0.4) → 灯表；**wake[16]** 环形缓冲（艏 z 2.6，4.5m 里程步，时间+里程存 w）、**eddies[8]** 转向符号翻转时发射；`uBoat` 写入；2K 纹理流 `upgrade(hi, aniso)` 换 map/normal/rough/metal/ao 槽位保 UV 变换（**hi 层不移植 ⇒ upgrade 桩直接空操作**）

## 附录 H：资产清单（字节精确）

**models/*.glb（lo 层，根）**：boat 5,993,196 · dead_tree_trunk 570,868 · fern_02 231,120 · jizo 445,880 · komainu_moss 1,215,896 · komainu_stone 1,280,368 · rock_moss_set_01 499,668 · rock_moss_set_02 613,936 · tree_stump_01 781,020（≈11.6MB）
**models/figures/*.glb**：boatman 2,642,260 · passenger 4,793,252 · wagasa 585,388（≈8.0MB）—— 均含 KTX2 压缩纹理 + meshopt（⛔ 离线预解码）
**models/hi/*.glb（2K 升级层，首帧后流式）**：boat 26,564,440 · dead_tree_trunk 7,204,596 · fern_02 3,109,960 · jizo 4,005,632 · komainu_moss 16,884,260 · komainu_stone 16,897,564 · rock_moss_set_01 4,862,636 · rock_moss_set_02 5,582,752 · tree_stump_01 7,101,416（≈92.2MB，**不移植**）
**tex/ 平铺 PBR 对 `TEX_LIST`**（assets.js:5-8；`*_c` 色 sRGB repeat、`*_n` 法线 linear repeat；mipmap + aniso 8）：forrest_ground_01 (321,312/596,128) · leafy_grass (354,036/604,416) · rock_face (105,868/425,196) · lichen_rock (313,218/489,270) · ganges_river_pebbles (199,658/443,704) · snow_02 (83,732/437,272) · forest_leaves_02 (389,122/633,568) · weathered_planks (70,102/155,626) · hinoki_planks (68,490/47,684) · sakura_bark (247,220/438,930) · pine_bark (164,814/443,398) · japanese_cedar_bark (118,694/373,538) · jolcham_oak_bark_01 (529,258/759,876) · trident_maple_bark (140,160/404,482) · japanese_stone_wall (343,472/393,186) · grey_roof_tiles (204,050/167,596) · reed_roof_04 (343,060/537,094) · painted_plaster_wall (155,324/320,182) · turf (1,716,314/2,827,560)
**tex/ 植被图集 `ATLAS_LIST`**（clamp；色 sRGB、`_n` 法线 linear）：sakura_blossom (671,212/767,632) · sakura_leaf (398,776/309,874) · ground_flora (884,050/592,908) · tall_flora (979,790/595,678) · azalea_atlas (393,478/355,700) · bamboo_atlas (257,340/407,606) · broad_atlas (227,372/225,316) · conifer_atlas (486,392/397,604) · maple_atlas (507,964/323,052)。（37 个 webp ≈ 20.6MB）
**程序数据纹理（非文件，须后台线程移植生成）**：水面涟漪法线 256² RGBA8；河道查找 2048×1 RGBA32F；天空云噪声 256² RGBA8（R perlin-worley 积云、G 细节、B worley 高积云、A 卷云纤维）
**audio/index.json**：koto 28 项 `{file, midi, layer:mf\|f}`（midi 51-83）；sho 3 × `{file, pcs, cents:-35}`；shakuhachi `{file, midi:69}`；one-shot/loop 串表 `bonsho[2] suzu[3] furin[2] uguisu[4]` + 标量 `keisu, mokugyo, shishiodoshi, suikinkutsu, cicadas, insects, suzumushi, bamboo, gagaku, chant, festival, frogs`（⛔ 音频层不移植）

## 附录 I：E57 NaN 硬化模板（照抄机制，`lighthouse/glsl/LighthouseShaders.kt`）

**补丁机制**：
- `Patch(name, from, to)` —— **字面**字符串替换（非正则）；`applyPatches(src, patches)` 对每个补丁要求 `countOccurrences(out, p.from)` **恰好 1**，否则 `IllegalStateException("着色器补丁「name」必须恰好命中 1 次，实际命中 N 次…")` —— 0 命中 = 生成器漂移丢修复，≥2 = 不再唯一，都响亮失败
- `sanitiseOutput(name, src)`：包住**唯一**输出写；断言 (a) `SANE_DECL = "vec3 lhSane(vec3 c)"` 恰一次（helper 先拼接），(b) 正则 `^([ \t]*)outColor = vec4\((.+), 1\.0\);[ \t]*$`（多行）恰命中一行，重写为 `outColor = vec4(lhSane(X), 1.0);`

**`lhSane()` helper**（逐字拼接进 defines 槽）：
```glsl
vec3 lhSane(vec3 c) {
  return vec3(
    isnan(c.r) ? 0.0 : clamp(c.r, 0.0, 60000.0),
    isnan(c.g) ? 0.0 : clamp(c.g, 0.0, 60000.0),
    isnan(c.b) ? 0.0 : clamp(c.b, 0.0, 60000.0));
}
```
⛔ 必须 **isnan 三元**：`min/max/clamp` 单独用 NaN 语义实现定义（PowerVR 放行 NaN —— 夜间黑块根因）；上限 60000 < RGBA16F max 65504，钳过的 +Inf 不会在浮点 RT 复活。

**GGX `d2` 下限补丁**（对**整体组装后**的海面 FS 施加，防前缀段静默重复）：`d2h *= d2h;` → `d2h = max(d2h * d2h, 1e-6);`（d2l/d2f 同式）。（`1e-6` = 连续延拓；钳底处真瓣值为 0，视觉全同。）

**消毒的 HDR 产出点（E57 = 4 处）**：sky / skyHemi（反射 RT 变体）/ sea（先 GGX 补丁再输出包）/ mesh（`SKY_COMMON + uNoise + MESH_FS`）。纯 pass 程序（skyBlit/bright/blur/post）**刻意不消毒**（那里不产 HDR）。

**逐字节对账**：
- `LighthouseShaderHardeningGateTest`（纯 JVM）：① 生成物 `SEA_FS` 仍各含原始 `d2n *= d2n;` 恰一次而组装版含全部替换式且零原始式；② 4 个 HDR 程序各经 `lhSane` 输出恰一次 + helper 恰一次 + helper 文本逐字节匹配；纯 pass 程序无 `lhSane`；③ 档位差异只在 `STEPS/LSTEPS/BEAM_STEPS` defines；④ 0/≥2 命中必须抛
- `LighthouseTimeline180Test:193-244`「生成器与提交 GLSL 对账契约」：钉住 4 条契约使提交文件恒等生成物
- 支撑：`LighthouseShaderDumpTest` 导出全部组装程序到 `app/build/lighthouse-shaders/`（+ manifest.json）供离线无头 SwiftShader NaN 探测；`tools/lighthouse/check_glsl.mjs` 任一程序无编译/链接结果即失败

---

*本文数值全部来自上游源码逐项提取（2026-12-07）；若上游更新，重跑提取脚本并重新对账。*
