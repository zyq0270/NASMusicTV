# 中式庭院航拍画面 Three.js 复刻

## 任务要求

### 用户原始 QUERY
> 读图："D:\hxzhang\MyGithubSoftware\NasAudio\NASMusicTV\docs\download.jpg"
> 用html复刻，不要用svg实现，要用three.js

### 明确调整
1. 用户反馈「院子大门呢？」→ 院墙原为整块未留门洞，铁门被埋在墙体内；需开门洞使大门可见。
2. 用户反馈「两个房子的屋檐重叠了」→ 左厢房屋面与主屋屋面相互穿插；需按 L 形建筑的交接关系修正。
3. 用户要求评估 `docs/jiangnan-courtyard.html` 的可参考价值。

### 需求清单
- r1（must / content_quality）：以 `docs/download.jpg` 为参照，在视觉上复刻图中的场景构成：白墙灰瓦中式庭院（左侧厢房 + 正中主屋、木柱廊、庭院亮绿草坪、石铺甬道）、前景红砖矮墙与人字铁门、砖墙与廊下的陶盆花木（粉白月季）、墙外道路。
- r2（must / content_quality）：背景层次需复现：粉色花海（桃/樱花林）、水塘、绿树、远处白墙民居与朦胧山影、灰白雾感天空。
- r3（must / content_quality）：技术载体必须为 HTML + three.js 真实三维场景，**不得使用 SVG**（也不得以贴图/图片冒充三维），几何体需由 three.js 物体构成。
- r4（must / delivery）：交付单个可直接在浏览器打开、无需构建的 HTML 文件，打开即可看到渲染结果。
- r5（ideal / content_quality）：视角与构图贴近原图（高机位俯视、约 40° 俯角），光照与色调贴近原图（柔和日光、饱和草坪、灰蓝瓦面）。
- r6（must / content_quality）：院墙须留出门洞，铁艺大门在成图中清晰可见。
- r7（must / content_quality）：两栋房屋面不得相互穿插，交接处须符合 L 形建筑的正常构造。

## 环境理解
- 参照图：`D:\hxzhang\MyGithubSoftware\NasAudio\NASMusicTV\docs\download.jpg`（835×1050，竖幅航拍/长焦视角，无人物）。
- 画面要点：机位高、俯角大；左侧厢房沿纵深方向，主屋沿横向；屋面筒瓦竖向瓦垄清晰；前景砖墙+铁门形成画面下缘；背景大面积粉色花林横向铺开。
- 运行环境：Windows + Git Bash；浏览器离线/在线取决于 CDN 可达性（待验证）。

## 规划及进度
### 当前计划
- [x] 验证 three.js 与截图工具可用性
- [x] 编写单文件 HTML 三维场景（几何逐构件程序化生成）
- [x] 渲染截图与原图比对，迭代修正构图、光照、材质
- [x] 交付并说明

### 未解决项与下一步
- 无阻断项。已知取舍：原图属 AI 合成画面（近景陡俯视 + 远景天际线共存，单一针孔相机物理上不可兼得），故画面顶部以"花海渐隐于雾"呈现，未复现天空/山影实拍条带。

## 关键证据及证据分析
- 引擎可用性：headless Edge（`--enable-unsafe-swiftshader --headless=new`）可正常执行 WebGL 并截图，three@0.166.1 jsdelivr CDN 可加载（HTTP 200，1.29MB）。
- 渲染实测（2026-12-07，共 3 轮迭代）：
  - 第 1 轮 1000×1250：暴露草坪被石沿整块遮挡、远山半球半径过大遮没背景、砖墙贴图比例失真、屋顶瓦垄对比不足。
  - 第 2 轮：修正石沿为四边边框、远山外推、砖纹按各构件尺寸分别设 repeat、提高瓦垄粒径与明暗差、加密建筑后方花树。
  - 第 3 轮：花树花团细化（更多更小）、粉色饱和度提高、雾气加浓、水塘色调修正、台阶改石材。
- 最终两视口实测：竖幅 1000×1250 与横幅 1600×900 均完整渲染，构图在两种宽高比下均成立（竖幅贴近原图取景）。
- 载体核对：`docs/courtyard-scene.html` 单文件；全文无 `<svg` 标签，全部为 three.js 几何体（BufferGeometry 屋面曲面/瓦垄、BoxGeometry、CylinderGeometry、IcosahedronGeometry 实例化花团）。
- 渲染实测证据文件（临时）：`C:\Users\hxzha\AppData\Local\Temp\t3test\s6.png`、`land.png`。
- r6/r7 修复后复测（760×950 截图 `t3test\s7.png`）：院墙已分为门洞左右两段（`WALL_END_L/R`），门柱与压顶覆盖墙体端头，铁艺拱顶门在门洞中清晰可见，门外四级石阶与门槛石衔接正常；厢房屋面北端止于 z=-8.6 并补山墙（`gableWall`），主屋檐口抬高至 5.02（墙身 5.0、屋脊 7.62）、屋面跨度收至 21.3，主屋屋面压住厢房屋面端头，原先屋面穿插与断头正脊消失；主屋两端补山墙后屋面下三角不再透空。

## 工具使用与问题反馈
- 无头截图在本机会间歇性报 `SandboxManager protocol error` 或执行超时；核实目标文件未生成后再重跑即可，窗口改小、`--virtual-time-budget` 调低可缩短耗时。

## 他山之石：jiangnan-courtyard.html 评估
- 结论：手法层面有局部参考价值，成品基准不如当前版本，不替换。
- 可借鉴：① 全材质挂 `envMap` 增强金属/瓦面反射；② 山墙用 `ShapeGeometry` 三角形（当前用沿屋面曲线的 ribbon，更贴合凹曲屋面，无需改）；③ 水面顶点波动与 CSS 暖色 overlay 的氛围手法。
- 不采用：屋面为平面 + 重复瓦片贴图，无真实瓦垄几何；three.js r128 全局脚本 + 4 个后处理 addon 多路 CDN 加载，失败点更多；院门为木门 + 金门钉 + 铺首衔环，与参照图的黑铁艺门不符；其 L 型建筑为单一体块单屋面，未涉及两屋面交接问题，无可复用解法。
- 其围墙做法为「左右两段 + 门洞上方过梁」，与本次修正方向一致；本项目另加门柱与压顶，更贴近参照图。

## 中间产物与文档
- 交付产物：`docs/courtyard-scene.html`（已交付）
- 截图证据：`C:\Users\hxzha\AppData\Local\Temp\t3test\s6.png`（竖幅）、`land.png`（横幅）