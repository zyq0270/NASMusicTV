# NASMusicTV 手机桌面小组件开发方案（2×2 / 4×2 / 4×4）

> **状态**：设计定稿 + **已完成一轮全文复审（附录 G）**，**已按本方案实施落地（v2.40.5 / versionCode 245，实施记录见 `docs/technical-overview.md` §10.480）**；真机回归项见 §9.5。**2026-12-23 所有者定稿，本方案与配套原型归档至 `docs/archive/`。**
> **目标版本**：**v2.40.5 / versionCode 245**（本轮为新增功能，落地**必须**升版本号；对齐方式见 §8.5；基线 v2.40.4 / 244）
> **日期**：2026-12-22　·　**三轮同日修订**：① 风格对齐 v2.40 扁平化 FINAL-SPEC；② 补到可开发级（§4.6 图标表 / §8.5 版本号 / 附录 D・E）；③ **全文复审（订正 14 项，逐条见附录 G）**
> **代码基线**：`main` @ `75f4fed`（v2.40.4）
> **配套原型**：`docs/archive/phone-widgets/index.html`（浏览器直接打开，可切换规格 / 状态 / 主题 / 品牌 / 热区）
> **范围**：Android **手机桌面**（`widgetCategory="home_screen"`）的标准 AppWidget（`RemoteViews`）；不含锁屏组件、负一屏专属卡片、平板专属布局、车机、电视。
> **既有实现**：`app/src/main/java/com/nasmusic/tv/appwidget/`（现有一个 4×2 远程播放小组件）。

---

## 〇、结论摘要（先看这段）

1. **做三种规格**：`2×2`、`4×2`、`4×4`。需求里的「2×4」按厂商常用写法有两种记法——荣耀卡片规范把 4 列宽 × 2 行高记作「2×4」（截图尺寸 1280×608px），本文统一按 **列 × 行** 记作 **4×2**，与现有 4×2 小组件是同一规格。
2. **品牌差异「有，但可控」**：底座都是 Android AppWidget，差别在六处——入口、尺寸栅格、`targetCell` 解析、圆角/安全区、深色资源、刷新与后台限制。方案用「一套标准 AppWidget + 兼容写法」覆盖，**不做**小米小部件 / vivo 原子组件 / 荣耀快卡 / 华为服务卡片这些厂商专属卡片（另一套分发与审核体系，见 §2.4）。
3. **华为 HarmonyOS NEXT 不在支持范围**：它从 5.x 起移除 AOSP / APK 兼容，NASMusicTV 本身装不上；EMUI / HarmonyOS 2–4 仍按标准 AppWidget 兼容。
4. **定位是「桌面遥控器 + 状态卡」**，不是缩小版 App：不做滚动列表、不做文字输入、不做歌词、不做长按/滑动（长按会被桌面拦截去拖动/删除；`RemoteViews` 也没有手势）。
5. **操作矩阵**（详见 §5.2）：
   - `2×2`：播放/暂停、下一首、收藏、点卡片打开 App；
   - `4×2`：再加 上一首、播放模式、定时关闭、进度细条；
   - `4×4`：再加 大封面、已播/总时长、下一首预告、队列入口。
6. **视觉严格对齐 v2.40 扁平化（FINAL-SPEC §2.7 / E70）**：控件透明无底无框；主操作只用**主色图标**（24dp，不填实底；热区 56/58dp），次级图标 `textSecondary`；容器 `surface1 + 1px hairline`，无阴影/渐变；收藏用 ♡/♥，模式用 Repeat / RepeatOne / Shuffle 图标；按压透明度 150ms、不缩放；禁用 40%；颜色走 `values/` 与 `values-night/` 静态资源（小米新桌面切深色不回调 options，代码切色会拿到旧 Views）。
7. **技术落点**：复用 `ExternalPlaybackController`、`PlaybackService`、`WidgetUpdateThrottle`（800ms）；把单一 provider 拆成三个 provider（**沿用现有 `RemotePlaybackWidgetProvider` 作为 4×2 入口**，已放在桌面上的老卡片不失效）；`WidgetState` 扩展进度/时长/收藏/模式/定时/下一首/加载与错误；新增封面位图缓存与「播放中且亮屏」的进度节流。
8. **最小尺寸组合**：`minWidth/minHeight` 同时落在小米（110×110 / 300×110 / 300×250）与 vivo（120×120 / 280×120 / 280×280）的推荐区间 → 实取 **120×120 / 300×120 / 300×280dp**；`resizeMode="none"`，不开放自由缩放。
9. **所有品牌结论在真机回归前都只写「待真机验证」**，不预填通过（真机口径见 §9.5）。当前可取证设备：小米 22081212C（所有者手机，adb `91846823`）；ColorOS / OriginOS / MagicOS 需借用或云真机。
10. **落地量级与版本号**：3 个里程碑、约 3.5 人日（不含等真机）；改动集中在 `appwidget/`、`res/{layout,xml,values,drawable}`、`AndroidManifest.xml`、`MainActivity` 的跳转入口与 `app/src/test/` 门禁；**本轮为新增功能，落地必须把 `versionName` 2.40.4 → 2.40.5、`versionCode` 244 → 245（§8.5）**。图标全部取 App 在用的 Material Icons Filled（对照表 §4.6）；文档附录 D/E 给出可粘贴的矢量/XML/资源与 Kotlin 骨架。

---

## 一、需求与口径

### 1.1 用户要求对照

| # | 用户原话 | 落点 |
|---|---|---|
| R1 | 在手机桌面上支持小部件功能 | 3 规格标准 AppWidget；§5 布局、§6 交互、§7 实现 |
| R2 | 先调研分析各种品牌手机系统是否有区别 | §2 品牌对照表 + 六类差异 + 统一对策 + 真机核验清单 |
| R3 | 只做 3 种：2×2、2×4、4×4 | §5.1 规格表；需求中的「2×4」= 4 列 × 2 行横卡，本文记 4×2 |
| R4 | 设计都支持哪些操作功能、界面如何排布 | §5.2 操作矩阵、§5.3–5.5 三种布局分区与理由 |
| R5 | 输出界面原型与交互说明 | `docs/archive/phone-widgets/index.html` + §6 交互说明 + §10 原型说明 |

### 1.2 尺寸写法裁决

- 本文**统一按「列 × 行」**（横向格数 × 纵向格数）记：`2×2`、`4×2`、`4×4`。
- 依据：小米 HyperOS 小部件规范只列 2×2、4×2、4×4 三种尺寸；vivo 原子组件规范同样列 2×2、4×2、4×4；荣耀快应用卡片列 1×2、2×2、**2×4**、4×4，其「2×4」截图尺寸 1280×608px（宽:高 ≈ 2:1），实际就是 **4 列 × 2 行**。因此用户说的「2×4」与本文的「4×2」、与现有小组件「4×2」是同一规格。
- 尺寸属性 `targetCellWidth` / `targetCellHeight` 分别对应横向 / 纵向占用格数（API 31+，`AppWidgetProviderInfo` 官方定义）。

### 1.3 范围与非目标

| 做 | 不做 |
|---|---|
| 手机桌面 `home_screen` 三种固定规格 | 锁屏组件、负一屏专属卡片（厂商各有体系） |
| 标准 AppWidget（RemoteViews），一套代码全 Android 厂商 | 小米小部件增强能力 / vivo 原子组件 / 荣耀快服务卡片 / 华为服务卡片 |
| 系统深浅色（静态资源） | 小组件内拖动进度条、滚动列表、歌词行、文字输入 |
| 现有 4×2 老卡片的无缝升级 | 自由缩放 / 拉伸成任意格数（明确只做三种） |
| 点卡片跳转 App 的正在播放页 / 队列页 | 小组件内直接选歌、切歌单、设置完整定时档位 |

---

## 二、调研：品牌系统到底差在哪

> 说明：本节是**公开资料调研**，不是本机实测结论。每条差异都标了「我们怎么办」；实测项在 §2.5 单列，未验证前一律记「待真机验证」。

### 2.1 统一底座：标准 AppWidget 的能力边界

| 能做的 | 限制 / 不能做的 |
|---|---|
| `RemoteViews` 渲染 `LinearLayout` / `FrameLayout` / `RelativeLayout` / `TextView` / `ImageView` / `ProgressBar` 等平台控件 | 不能放自定义 View、Compose、`WebView`、`EditText`；不能 `requestLayout` |
| 每个控件用 `setOnClickPendingIntent` 派发一次点击（广播或 Activity） | 一个控件只有一个点击目标；**没有长按回调**（长按被桌面拿去拖动/调整/删除） |
| `setProgressBar`、`setTextViewText`、`setImageViewBitmap`、`setInt` 改属性 | 没有动画（`ViewFlipper` 除外）；不能做列表滚动（集合类 `RemoteViews` 在各家 `ListView` 偶发不刷新，本方案不用） |
| API 31+：`targetCellWidth/Height`、`maxResizeWidth/Height`、`previewLayout`、响应式布局 `RemoteViews(Map<SizeF, RemoteViews>)` | 上述属性在 API 30 及以下不认；老系统只能用 `minWidth/minHeight` 推算占格 |
| `requestPinAppWidget`（API 26+）请求桌面一键添加 | 不少国产 ROM 不支持或返回 false（需先 `isRequestPinAppWidgetSupported()`） |
| 系统周期更新 `updatePeriodMillis` | **最小 30 分钟**且非准点；广播接收 10 秒上限（别在 `onReceive` 里做网络/耗时） |
| Android 12+ 由系统/规范裁圆角：`system_app_widget_background_radius`（≤ 28dp）、`system_app_widget_inner_radius`（比外半径小 8dp） | 内容太贴边会被圆角裁切，必须留安全边距 |
| 前台播放时由 `PlaybackService` 保活、在 App 进程内主动 `updateAppWidget` | Android 15：用户「强制停止」App 后，系统取消 PendingIntent、**小组件被置灰且不可点**，下次打开 App 才恢复 |

### 2.2 品牌对照表

| 系统 / 桌面 | 规格与网格 | 添加入口（版本/地区会有差异） | 圆角 / 深色 | 刷新与后台 | 对这次方案的影响 |
|---|---|---|---|---|---|
| **原生 Android（Pixel / AOSP）** | 标准 AppWidget；`targetCell*`（31+）优先，低版本 `minWidth/Height`；5×4、5×5 等网格 | 长按桌面 → 小部件；支持 Pin | Android 12+ 自动裁圆角，半径取系统 dimen；`values-night` 生效 | 周期 ≥30 分钟；可 App 主动刷；A15 强停置灰 | **基准实现**：三属性都写，静态深色，不靠周期刷新 |
| **三星 One UI** | 5×6 网格；标准 AppWidget，可缩放 | 长按桌面 → 小组件；支持 Pin | 系统标准圆角 / 深色 | 后台较宽松；强停同 A15 | 低风险，按标准实现即可 |
| **小米 HyperOS / MIUI** | 官方规范只列 **2×2 / 4×2 / 4×4**；4×6、5×6 布局；1080p / 2K | 双指捏合 → 小部件中心；**安卓原生组件在「小部件中心 → 搜索 → 安卓小部件」**；Pin 部分支持（社区归纳） | 1080p 圆角 55px（≈18dp）/ 2K 73px；安全区 1080p ≥42px（≈15dp）；**根布局必须有 `@android:id/background` 且背景不透明**；新桌面切深色**不回调 options**、缓存 RemoteViews ⇒ 只能静态 `values-night` | 系统按类别智能限频；后台严格（需自启动/后台运行） | 三规格与其规范完全一致；根布局加 ID、内容 12dp 边距、深色静态；引导文案写清「安卓小部件」入口 |
| **OPPO ColorOS / 一加 / realme** | 4×6 与 5×6 网格；社区实证 5×6 下 `targetCell*` 被错误解析会把 4×2 压缩 | 长按桌面 → 插件 / 卡片；Pin 多不支持 | 各家自绘圆角；`values-night` 生效（个别版本可能强反色） | 后台严格；强停后冻结 | **同时**写 `targetCell*` 与准确 `minWidth/Height`（300×120dp）；布局 `match_parent` + weight；背景不用图片 |
| **vivo OriginOS** | 原子组件规范 **2×2 / 4×2 / 4×4**；建议 min 120×120 / 280×120 / 280×280；**要求 `resizeMode="none"`**；刷新间隔 ≥12 小时 | 长按桌面 → 原子组件 / 插件；原子组件平台一键添加需审核 | 根布局建议 `match_parent`、不写固定尺寸；背景不要用一张图（会拉伸） | 后台严格；周期要求 ≥12h | minWidth/Height 落在其推荐区间；`resizeMode=none`；`updatePeriodMillis=43,200,000`；v1 **不**加原子组件 meta-data |
| **荣耀 MagicOS** | 快应用卡片 1×2 / 2×2 / **2×4** / 4×4；「经典小工具」走标准 AppWidget；`com.hihonor.widget.type=honorcard` 是快服务标记；把 `android.appwidget.provider` 换成 `android.appwidget.honor.provider` 会只在 MagicUI 6+ 展示 | 双指捏合 → 桌面卡片（快服务）/ 经典小工具（原生） | 荣耀宿主裁 16dp 圆角；快应用卡片底部强制带字，原生小工具不带字 | 后台较严格 | **保留通用 provider**（不替换 honor provider）；说明写「经典小工具」入口；圆角系统半径 + 16dp 回退 |
| **华为 EMUI / HarmonyOS 2–4** | 可装 APK；标准 AppWidget 可用；另有 ArkUI 服务卡片（自有体系） | 长按桌面 → 窗口小工具；Pin 多不支持 | 自绘圆角；深色跟随系统 | 后台严格 | 按标准 AppWidget 兼容；不做服务卡片 |
| **华为 HarmonyOS NEXT（5.x）** | 移除 AOSP / APK 兼容，只运行 HAP | — | — | — | **不在支持范围**（App 本身装不上）；将来若做鸿蒙版需另做服务卡片 |

### 2.3 差异归纳：六类差异 → 统一做法

| # | 差异 | 表现 | 我们的做法 | 设计理由 |
|---|---|---|---|---|
| D1 | 发现入口不统一 | 各家组件库入口不同；小米主列表只收「小米小部件」，标准组件在「安卓小部件」；荣耀分「卡片 / 经典小工具」；vivo 分「原子组件 / 插件」 | 设置页「添加到桌面」写清 4 档图文路径（原生 / 小米 / vivo / 荣耀）；`requestPinAppWidget` 只当可选加速，先判 `isRequestPinAppWidgetSupported()`，false 就只展示图文 | 不能把「一键添加」当唯一入口——国产 ROM 多数返回 false；用户找不到组件等于没做 |
| D2 | 尺寸栅格不同 | 4×6 / 5×6 / 5×7 网格、1080p/2K 屏，同「4×2」实际 dp 不同；vivo 要求禁缩放 | 只做 3 种固定规格，`resizeMode="none"`；minWidth/Height 取同时满足小米与 vivo 推荐区间的值；根布局 `match_parent` + weight、不写死像素；内容留 12dp 安全边距 | 三种规格是用户明确要求的边界；固定规格 + 自适应排版才能一套布局跨网格 |
| D3 | `targetCell*` 解析不一 | ColorOS 5×6 网格上有社区实证的压缩问题；低版本系统不认该属性 | `targetCellWidth/Height` 与 `minWidth/minHeight` **都写且数值自洽**；不写「只有 targetCell」的配置 | 只靠 31+ 属性会在旧系统 / 解析异常 ROM 上失准；两套数值互为回退 |
| D4 | 圆角 / 安全区 | 系统 12+ 自动裁圆角（≤28dp）；小米 1080p 55px、安全区 42px；荣耀宿主裁 16dp；各家半径不同 | 根布局 `@android:id/background` + 不透明圆角背景 + `clipToOutline="true"`；半径 API 31+ 用 `@android:dimen/system_app_widget_background_radius`，低版本 16dp；内容统一 12dp 内边距 | 让宿主裁切与自绘圆角贴合，避免「圆角外套圆角」或内容被切；Xiaomi 根 ID 是硬规范 |
| D5 | 深色资源 | 小米新桌面切深色不回调 options、复用旧 RemoteViews；部分 ROM 会强制反色 | 所有颜色放 `values/` 与 `values-night/`，**不在 RemoteViews 里按开关切色** | 代码切色在小米上拿到的是旧 Views → 会出现「深色下白底」等破版 |
| D6 | 刷新 / 后台 | 系统周期 ≥30 分钟且不保证准点；国产 ROM 省电更严；vivo 要求 ≥12h；A15 强停置灰 | 实时状态走 **App 进程内事件驱动** + 800ms 节流；`updatePeriodMillis=43,200,000`（12h）只作兜底；进度只在「播放中且屏幕亮」时刷新 | 小组件最怕「点了不更新 / 一晚上掉电」；事件驱动是唯一可靠的实时路径 |

补充两条非六类但必须写进文档的事实：

- **字体放大**：系统字体调到 200% 时，固定行高的小组件容易截断。方案：全部文本 `maxLines=1` + `ellipsize=end`；渲染时把有效字号上限钳到基础值的 1.25×（详见 §4.3）。
- **强制停止**：Android 15 起用户强停 App，PendingIntent 全部取消、组件置灰不可点，需重新打开 App 才恢复。小组件无法自救 ⇒ 写进 App 的「添加到桌面」说明与 FAQ，不做额外代码。

### 2.4 为什么不做厂商专属卡片

- 小米「小部件」、vivo「原子组件」、荣耀「快服务卡片」、华为「服务卡片」都是**在标准 AppWidget 之上的厂商扩展 / 另一套运行形态**，往往要接入厂商开发者平台、配置专属 meta-data 并通过审核；一旦按厂商规范做，小米会把它从安卓原生组件池里摘出去，等于**绑死单一厂商**。
- 本项目是 GPL v3 公开仓库、CI 构建不分厂商渠道，老设备兼容优先；三套厂商卡片的最少维护量远超收益。
- 因此 v1 结论：**标准 AppWidget 一套**。代价是小米主列表需走「搜索 → 安卓小部件」、vivo 不在原子组件主列表、荣耀在「经典小工具」——这些写进引导文案；若后续用户量需要，再单独立项做厂商卡片（届时它属于「新增分发能力」，不是本方案的补丁）。
- ⚠️ 现有门禁 `WidgetSecurityGateTest` 要求 receiver 内除 `android.appwidget.provider` 与 `APPWIDGET_UPDATE` 外**不得出现其他 android:name**（vivo 的 `vivo_widget` 等 meta-data 会判红）。做厂商卡片前要先改门禁白名单——本轮不碰。

### 2.5 真机核验清单（**待真机验证**）

| # | 核验项 | 判定口径 | 当前状态 |
|---|---|---|---|
| V1 | 三规格在各品牌桌面添加后实际占几格 | 与 `targetCell*` 一致；`OPTION_APPWIDGET_MIN_WIDTH/HEIGHT` 与预期相符 | 待真机验证 |
| V2 | ColorOS 5×6 下 4×2 是否被压缩 | 加了准确 `minWidth=300dp` 后应占 4 列 × 2 行，不出现内部裁切 | 待真机验证 |
| V3 | 小米「小部件中心 → 搜索 → 安卓小部件」能搜到 3 个规格；圆角/安全区正常 | 不出现内容被宿主圆角切掉；根 ID 生效 | 待真机验证 |
| V4 | 深浅色切换后卡片换色 | 静态 `values-night` 生效（小米新桌面尤其要看） | 待真机验证 |
| V5 | 冷启动（进程不在）点「播放/暂停」能否起播 | 能起播，或按设计兜底到「打开 App」；不能出现点击无反应 | 待真机验证 |
| V6 | Android 15 强停置灰后重新打开 App 恢复 | 行为符合系统口径 | 待真机验证 |
| V7 | 系统字体 200% 下不截断、不溢出 | 3 个规格、5 种状态逐一目视 | 待真机验证 |
| V8 | 4×6 / 5×6、有/无搜索框、有/无虚拟键场景 | 无裁切、无重叠 | 待真机验证 |
| V9 | 各品牌 `updatePeriodMillis` 与省电策略下的表现（息屏后是否延迟） | 只记录现象，不判通过 | 待真机验证 |
| V10 | 折叠屏 / 平板缩放显示 | 不要求专门适配，但不能破版；记录实际占格 | 待真机验证（非本轮硬指标） |

### 2.6 调研来源（均为公开资料，非本机实测）

- Android Developers · Provide flexible widget layouts（`targetCell` / `minResize` / 响应式布局 / 单元格 dp 估算表）：<https://developer.android.com/develop/ui/views/appwidgets/layouts>
- Android Developers · Create an app widget with Glance（尺寸属性说明、圆角 `system_app_widget_background_radius` / `inner_radius`）：<https://developer.android.google.cn/develop/ui/compose/glance/create-app-widget>
- Android Developers · Create an advanced widget（`updatePeriodMillis` 最小 30 分钟、广播 10 秒）：<https://developer.android.google.cn/develop/ui/views/appwidgets/advanced>
- Android Developers · Behavior changes: all apps（Android 15 强停禁用小组件）：<https://developer.android.google.cn/about/versions/15/behavior-changes-all>
- 小米澎湃OS开发者平台 · 小部件设计规范（2×2/4×2/4×4、圆角 55px/73px、安全区 42px/55px、深色必须适配、不要放 App 图标）：<https://dev.mi.com/xiaomihyperos/documentation/detail?pId=1664>
- 小米澎湃OS开发者平台 · 小部件技术规范与系统能力说明（minWidth 建议 110/110、300/110、300/250；根布局 `@android:id/background`；系统裁圆角）：<https://dev.mi.com/xiaomihyperos/documentation/detail?pId=1584>
- 小米澎湃OS开发者平台 · 小部件适配常见问题 Q&A（小部件中心的安卓小部件入口；新桌面切深色不回调 options 而缓存 RemoteViews）：<https://dev.mi.com/xiaomihyperos/documentation/detail?pId=1591>
- 小米澎湃OS开发者平台 · 小部件审核规范（不上下/左右滑动、无输入、空态占位、点击不得无反应、大字体不截断）：<https://dev.mi.com/xiaomihyperos/documentation/detail?pId=1586>
- vivo 开放平台 · 原子组件适配（2×2/4×2/4×4、minWidth 建议与范围、刷新≥12h、`resizeMode` 失效）：<https://dev.vivo.com.cn/documentCenter/doc/845>
- 荣耀开发者服务平台 · 智慧服务 / 安卓卡片（卡片规格 1×2、2×2、2×4、4×4 与截图尺寸）：<https://developer.honor.com/doc/guides/100172>
- 社区横评与 ColorOS `targetCell` 兼容问题（**次级来源**，需真机核验）：<https://juejin.cn/post/7709537202938937382>、<https://github.com/TNT-Likely/BeeCount/pull/307>
- HarmonyOS NEXT 不再支持 Android 应用：<https://www.theregister.com/software/2024/10/23/huaweis-harmonyos-next-launch-marks-a-divorce-from-android/1510175>

---

## 三、现状盘点：现在已有的 4×2 小组件

### 3.1 现有资产（已读源码，2026-12-22）

| 文件 | 现状 |
|---|---|
| `app/src/main/java/com/nasmusic/tv/appwidget/RemotePlaybackWidget.kt` | 只有 4×2：动作常量 6 个（`TOGGLE_PLAY / PREVIOUS / NEXT / TOGGLE_MODE / CYCLE_SLEEP_TIMER / TOGGLE_FAVORITE`）；`WidgetUpdateThrottle`（800ms，`@Synchronized`，最多一个在飞）；`updateAll()` 只认 `RemotePlaybackWidgetProvider` 的 ids |
| `RemotePlaybackWidgetProvider.kt` | 唯一 receiver；`onReceive` 经 `ExternalPlaybackController.handleExternalAction` 后 `requestWidgetUpdate()`；manifest 中 `exported="false"`，只注册 `APPWIDGET_UPDATE` |
| `WidgetState.kt` | `WidgetSnapshot(title, subtitle, isPlaying, isFavorite, playMode, hasQueue)`；纯函数 `snapshot(...)` |
| `app/src/main/res/layout/widget_remote_4x2.xml` | 黑底（`@android:color/black`）`LinearLayout`，根 padding 12dp：标题（16sp 粗）、副标题（`#B3FFFFFF`）、一行 6 个控件（上一首/播放/下一首/模式文字/定时/收藏，全 `layout_weight`，行高 48dp）；图标用系统资源 `@android:drawable/ic_media_previous/play/next`、`ic_lock_idle_alarm`（定时）、`btn_star_big_off`（收藏，**星形**）；文案色全是硬编码，没有 `values-night` |
| `app/src/main/res/xml/remote_playback_widget_info.xml` | `minWidth=250dp, minHeight=110dp, targetCell 4×2, resizeMode=horizontal\|vertical, previewLayout, updatePeriodMillis=1800000` |
| `ExternalPlaybackController`（187 行） | 外部控制的单一状态源：`togglePlay:82 / next:87 / previous:92 / togglePlayMode:74 / cycleSleepTimer:98 / toggleFavorite:127 / handleExternalAction:170 / requestWidgetUpdate:184`；`init` 里收集网络收藏（:43–48）并在变更时 `requestWidgetUpdate()`；`favoriteChanges: SharedFlow<Pair<Song,Boolean>>`（:34–35，`MainViewModel:1774` 订阅）是收藏的**单一真源**广播；收藏判定是 `isFavoriteSync(song)`（:120）——网络/本地歌走 `_networkFavoriteIds`、NAS 歌走 `_nasFavoriteIds`，**不能只看 NAS 一个集合** |
| `PlayerManager` | `playerState`（queue / currentIndex / currentSong）:371、`isPlaying`:374、`progress`:388、`duration`:412、`buffering`:415、`playerError`:418、`sleepTimer`（`SleepTimerController`，`isRunning()` / `state`）:69；`progress` 由主线程 1s Handler 轮询驱动（:260–270，seek 期间不推）——新快照全部有现成来源 |
| 测试（4 个） | `WidgetStateTest`、`WidgetUpdateThrottleTest`、`WidgetApi22Test`（Robolectric sdk=22 加载 4×2 布局）、`WidgetSecurityGateTest`（manifest + PendingIntent flags + throttle 接线 + 布局不含 EditText/WebView） |

### 3.2 问题清单（现状 → 影响 → 新方案怎么改）

| # | 现状 | 影响 | 新方案 |
|---|---|---|---|
| P1 | 只有 4×2 一种规格 | 需求的三规格缺失；桌面空间小/大都没得选 | 新增 2×2、4×4 两个 provider；4×2 沿用现有 provider |
| P2 | 布局写死 `@android:color/black`，没有浅色资源 | 浅色系统下与桌面割裂；小米深色缓存场景下也不被系统换色 | 颜色走 `values/`（浅色兜底）+ `values-night/`（深色）；布局只引 `@color/widget_*` 与 shape drawable（不用 `?attr`，§7.3） |
| P3 | 用系统图标（`ic_media_previous` 等），圆角/封面全无 | 不像 NASMusicTV；信息只有标题+副标题，没有封面 | 自带矢量图标（`drawable`），封面位图 + 浅色/深色统一 token |
| P4 | 6 个控件挤在一行 48dp 里，其中「模式」是长名文字（「顺序播放」等）权重 1.4 | 在 4×6 / 5×6 网格、不同宽度下容易挤压/截断；触摸目标未按 44dp 约束 | 4×2 改三行分层：信息 / 进度 / 操作行；模式改图标（Repeat / RepeatOne / Shuffle，与播放页同款）；全面 44dp 起 |
| P5 | 空态下按钮语义不一致：`setEnabled(false)` 只加在 `widget_play/previous/next/favorite`，而 `widget_mode`（TextView）与 `widget_sleep` 照旧挂了 PendingIntent | 空态点「模式」会**静默改掉播放模式并写进默认偏好**；空态点「定时」会给「没在播」的状态**开一个 15 分钟定时**；而被 disable 的四个键点了完全无反馈 | 三规格统一：IDLE 不 disable、不隐藏，按钮照常显示（40% 透明）**全部路由到打开 App**（§5.6 / §6.2）；模式与定时的 PendingIntent 由渲染层按 `idle` 换成 `openIntent` |
| P6 | 整张卡片点了没反应（只有 6 个控件可点） | 用户无法从桌面进 App 的播放页 / 队列页 | 整卡（按钮外）根 `@android:id/background` → 打开正在播放页；4×4 加队列入口 |
| P7 | `resizeMode="horizontal\|vertical"`，可被用户拉伸成任意大小 | 三规格设计会被拉成 4×1、2×1 之类破版；vivo 要求禁缩放 | 三个 info 统一 `resizeMode="none"`，只保留三规格 |
| P8 | `updatePeriodMillis=1800000`（30 分钟） | 对音乐组件没实际意义（状态靠事件更新），反而增加系统唤醒；vivo 要求 ≥12h | 改为 `43,200,000`（12h），只作兜底 |
| P9 | 无「添加到桌面」引导 | 用户找不到组件（尤其小米主列表入口不同） | 设置页加入口说明（§2.3 D1），本方案不新增一键添加依赖 |
| P10 | 无进度/时长/下一首预告/队列入口，也没有封面图与加载态 | 4×4 与普通通知栏没有信息差异；用户看不出「播到哪了」 | `WidgetSnapshot` 扩展 + 封面缓存 + 进度节流（§7.4–§7.6） |
| P11 | `playerError` 是**只写不读**的状态流（源码注释明写「全仓没有任何 UI 消费」；`clearError()` 在 :2031 定义但**无任何调用者**） | 小组件不能直接拿它当「错误态」，否则一次失败后文案会长期挂在桌面上 | v1 **不渲染错误文案**（§5.6）；要真做错误态需先给 `PlayerManager` 加 `errorSongId` 或成功起播时 `clearError()`（U6） |

---

## 四、设计原则与视觉语言

### 4.1 三条设计原则

1. **一眼可读**：每个规格第一眼都是「封面 / 歌名」，其它信息按层级降级；不靠小字塞信息。
2. **一手可达**：所有可点元素 ≥ 44dp，主键 56/58dp；一屏之内不出现互相重叠的热区；不出现「点了没反应」的按钮（空态也指向打开 App）。
3. **三态一致**：播放中 / 已暂停 / 未播放三种状态在三个规格上使用同一套文案与降级规则（§5.6），同一用户在不同规格看到一致的行为。

补充原则：**桌面不是 App**。不复制 App 的导航、搜索、列表；小组件只承担「看一眼 + 按一下」——所有需要多步操作的事都回到 App。

### 4.2 色彩与容器令牌（与 v2.40 扁平化 FINAL-SPEC §2.1 / §2.7 一致）

| 语义 | 深色 | 浅色 | 用在哪 |
|---|---|---|---|
| 卡片底 `surface1` | `#162032` | `#FFFFFF` | 4×2、4×4 容器；2×2 底部信息带（94% 覆盖在封面上） |
| `hairline` | `#3A4F6B` | `#AAB9CC` | 卡片 1px 描边、封面 1px 描边、进度条轨道 |
| `primary` | `#2DD4BF` | `#0F766E` | 主播放键图标（唯一主色动作）、进度填充、已收藏 / 定时生效 |
| `textPrimary` | `#E8EDF5` | `#0F172A` | 歌名、标题 |
| `textSecondary` | `#8899B0` | `#475569` | 歌手·专辑、时间、次级图标、下一首预告 |
| 卡片内块 `surface2` | `#1E2D42` | `#E7ECF3` | 无封面占位底（只给容器，不给控件当底） |
| 2×2 信息带 | `surface1` 94%（`rgba(22,32,50,.94)`） | `surface1` 94%（`rgba(255,255,255,.94)`） | 2×2 底部信息带（`wrap_content`，约 96dp）的**纯色**容器，随主题切换 |
| 2×2 封面上图标 | 收藏 `#E8EDF5` / 已收藏 `#2DD4BF` | 同左 | 浮在封面上的收藏心形，加 2px 深色投影保证可读 |

**扁平化约束（按 FINAL-SPEC §2.7 十条逐条落地）**：

- **控件透明**：所有按钮 `background = 透明`、无描边；主播放键是**主色图标**（24dp），不填实底、不做圆形底 —— 对应 E70 / §2.7 第 3 条「主操作：primary 文字/图标；不加实底；每页最多一个主色动作」。
- **容器保留 hairline**：4×2 / 4×4 卡片 `surface1 + 1px hairline`，封面 1px hairline、圆角 8dp（`FlatShape.sm`）；**无阴影、无发光、无渐变**（§2.7 第 7 条）。
- **选中态**：收藏已选 = 主色实心心形（♥）；定时生效 = 主色计时图标；不用底色或描边框表达（§2.7 第 4 条）。
- **禁用**：内容 40% 透明度；不加底/框（§2.7 第 6 条）。
- **按压**：内容色/透明度 150ms（`FlatMotion.QUICK`），**不缩放**（§2.5「按压不做缩放：用内容色/透明度 150ms 反馈」）；小组件没有 Compose 动画 → RemoteViews 端用系统 ripple 作等价按压反馈，原型里用 opacity 过渡演示。
- **图标**：只用 20 / 24dp 两档（`FlatIconSize.medium` / `large`）：主播放键 24（large），其余 20（medium）。
- **封面卡**：平铺封面（`centerCrop`）+ 信息带；2×2 的底部信息带是 **surface1 94% 纯色**（不是渐变），遮住封面底部保证文字可读 —— 封面本身仍是艺术图（允许它自带渐变）。
- **圆角例外**：小组件最外层轮廓由宿主裁切（Android 12+ 取 `system_app_widget_background_radius`，低版本回退 16dp），所以外轮廓不强行套 `FlatShape.md = 14dp`；卡片内元素按 8dp（封面 / 按钮容器）。

**调整与理由**：

- 深/浅都从 App 的 `NasPalette` 取同一组语义色（`Theme.kt` 89–134 行；`hairline` / `hairlineStrong` 是扁平化追加的两枚举），**不新增色值** —— 用户从桌面点进 App 时色彩连续。
- 浅色主色用 `#0F766E`（深青）而不是亮青：白底上亮青对比不足（`#2DD4BF` on `#FFFFFF` 约 1.7:1），`#0F766E` on 白 ≈ 5.2:1，能过正文对比度。
- 2×2 信息带**随主题**用 surface1 94% 纯色（不是黑底渐变）：这样浅色系统下仍用浅色 token（深色文字 + `#0F766E` 主色），深色系统下用 `#E8EDF5` + `#2DD4BF`；同一条带同时满足两种主题对比度，也符合「容器不用渐变」。

### 4.3 字体层级与截断

| 位置 | 字号 / 字重 | 行数 | 说明 |
|---|---|---|---|
| 4×4 歌名 | 17sp / SemiBold 600（`FontSize.Body`） | 1 | 居中，`textPrimary` |
| 4×2 歌名 | 17sp / SemiBold 600（`FontSize.Body`） | 1 | 左对齐，`textPrimary` |
| 2×2 歌名 | 14sp / SemiBold 600（`FontSize.Small`） | 1 | 左对齐，`textPrimary`（压在信息带上） |
| 4×4 歌手·专辑 | 12sp / 400（`FontSize.Caption`） | 1 | 居中，`textSecondary` |
| 4×2 / 2×2 歌手 | 12sp / 400（`FontSize.Caption`） | 1 | `textSecondary`，超长省略 |
| 时间（4×4） | 12sp / 400 + `tnum` | 1 | `m:ss`，左右两端，`textSecondary` |
| 下一首预告（4×4） | 12sp / 400（`FontSize.Caption`） | 1 | `下一首：xxx`，歌名截 8 字 + `…`（§4.3 截断规则），再超长走省略，`textSecondary` |
| 当前歌词（4×4） | 13sp / 400 | 1 | 居中，`textPrimary`；无歌词 / 清屏空行 / 切歌瞬间整行 `GONE` |
| 模式 | 无文字（图标） | — | Repeat / RepeatOne / Shuffle（与播放页 T1 同款）；完整模式名只走 `contentDescription` |

- **字号档数**：一屏最多 3 个字号档 17 / 14 / 12（FINAL-SPEC §2.4）；2×2 只用 14 / 12 两档。层级优先用字重 / 颜色，其次字号。
- **截断（与既有裁决对齐）**：主界面顶栏播放胶囊已有用户裁决——超长歌名**只取前 6 个字符 + `…`**（按 code point，不截半 emoji），实现是 `util/ShortTitleForCapsule.shortTitleForCapsule()`。小组件的歌名属于同类「单行标题位」，因此**复用同一实现**（落地时给它加一个 `maxChars` 重载，默认值仍是 6，⛔ 不改顶栏现有行为）：
  - `2×2`：`shortTitleForCapsule(title, 6)`（可用宽最窄，与顶栏同值）；
  - `4×2` / `4×4`：`shortTitleForCapsule(title, 12)`（可用宽 ~180/210dp，12sp/17sp 下约能容 10–13 个汉字）；
  - `TextView` 仍保留 `maxLines=1 + ellipsize=end` 作为字体放大后的第二道保险（先截字，再省略）；歌手·专辑、下一首预告同规则（副标题 12 字）。
  - 放宽到 12 字是对「5–6 字」裁决的**外推**（裁决原文只针对顶栏胶囊），已列 §9.5 U7 待所有者确认；不确认则三规格统一回到 6 字。
- **大字体保护**：RemoteViews 的 TextView 会跟随宿主 `Configuration.fontScale`。整行高度固定，200% 时会裁切 → 渲染时读宿主 `resources.configuration.fontScale`，用 `setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, sp × min(fontScale, 1.25f) × density)` 钳住上限（`setTextViewTextSize` 是 API 31+；API ≤30 无法逐视图改字号，只能靠单行省略兑底）。取舍：保证三个规格在字体 200% 下不溢出，符合小米审核规范「调整字体大小后正常显示」；钳制系数与截断长度都集中在 `WidgetType.kt`（附录 E.10），实现时用 Robolectric + 真机各确认一次（V7）。
- 不直接把布局字号写成 `dp`（那会彻底失去系统字体缩放，不符合可访问性方向；上限钳制是折中）。

### 4.4 尺寸、圆角与触摸目标

- **单位口径**：小组件是**物理 dp**（`RemoteViews` 直接按 Android dp 排），**不参与** App 内 Compose 的 `PHONE_UI_SCALE = 0.82`。因此 44dp 就是真 44dp，不需要像 Compose 竖屏那样抬到 56dp（见 `docs/conventions-adaptive-ui.md` §6）。
- **内边距**：4×2 根 padding `10/9/10/7`（左/上/右/下）、4×4 根 padding `12/12/12/9`、**2×2 不设根 padding**（封面区贴边、信息带自 padding）。小米 1080p 的 42px 安全区按 3x / 2.75x 密度换算约 14–15dp，比 10–12dp 大 2–5dp；落地时以真机 V3 的目视结果为准，需要时只改这几个 padding 值（结构不用动：4×2 操作行 5×46 + 4×6 间距 = 254dp，仍小于 300 − 2×14 = 272dp）。
- **容器与圆角**：根背景是一个 shape（`surface1` + 1px hairline + `@dimen/widget_radius`），根布局 `clipToOutline="true"` 让封面也被裁进圆角。半径**用 dimen 资源分层**，不用 `?attr`：`values/dimens_widget.xml` = `16dp`，`values-v31/dimens_widget.xml` = `@android:dimen/system_app_widget_background_radius`（系统值 ≤28dp）——因为 `RemoteViews` 是用**宿主（桌面）的 Context** inflate 的，`?attr/appWidgetRadius` 只有在布局根挂了 `android:theme="@style/Theme.NasWidget"` 时才解析得到，否则宿主主题里查不到该属性 ⇒ 半径拿不到（见 §7.3 说明与两种写法对比）。卡片内封面/按钮容器圆角 8dp（`FlatShape.sm`，同样走 `@dimen/widget_inner_radius`）。**卡片不加阴影、发光、渐变**（`Theme.kt` 里没有 shadow token —— 扁平化 §2.7 第 7 条）。小米 1080p 55px≈18dp、荣耀宿主裁 16dp 都落在系统半径与 16dp 回退附近，不会出现「圆角套圆角」的错位。
- **触摸目标**：主键 56dp（2×2）/ 46dp（4×2，底部行高 46）/ 58dp（4×4）；次级 44–46dp；4×4 底部三件也统一 44dp 高。按钮一律透明底、无框（控件纯扁平）；按压反馈为内容色/透明度 150ms、**不缩放**；RemoteViews 端没有 150ms 动画，用 `selectableItemBackground` 的系统 ripple 作为等价按压反馈（只作按压态，不是默认底色）；禁用 40% 透明。
- **封面圆角**：封面容器用圆角 8dp drawable + `clipToOutline="true"`（API 21+ 可用）+ 1px `hairline`；不把圆角烤进位图 —— 圆角随尺寸/主题统一，且省一次像素处理。

### 4.5 调整清单（界面 / 交互 / 风格）与理由

| 类别 | 调整 | 理由 |
|---|---|---|
| 界面 | 2×2 做成「封面区铺满宽度（`weight=1`）+ 底部信息带」，而不是「封面缩略图 + 文字块」 | 两格宽只有约 120–160dp，缩略图 + 文字会把歌名压到 4–5 个字；封面铺宽是 2×2 唯一能同时保住「封面 + 歌名 + 两个键」的排法（短高时按 §5.3 降级） |
| 界面 | 4×2 从「标题 + 副标题 + 一行 6 键」改三行（信息 / 进度 / 操作）；封面 1px hairline | 现有 6 键一行是挤压型布局；分成三层后每个热区 ≥44dp，模式/收藏各有位置 |
| 界面 | 4×2/4×4 收藏移到信息区右上角 | 底部操作行有 5 个元素，收藏再挤进去会超宽；收藏是「对当前歌」的动作，放右上与歌名同一视觉块更合理 |
| 界面 | 模式从长名（「顺序播放」）改为**图标**（Repeat / RepeatOne / Shuffle，与播放页 T1 同款） | 扁平化「操作按钮图标化」（v1.5 裁决）；各语言文案长度不一，图标不挑长度；完整模式名由 `contentDescription` 播报；4×2 操作行五个热区等宽 46dp 更整齐 |
| 界面 | 4×4 增加下一首预告与队列入口，底部单列一行 | 4×4 的差异化在「完整」；把低频入口放下方，减少误触 |
| 交互 | 空态所有按钮 → 打开 App，次级按钮降透明度 40% | 小米审核规范要求「不得出现按钮或链接点击无反应」；空态没有可播的队列，让按钮统一做「去选歌」比置灰不可点更有用；40% 是扁平化禁用值（§2.7 第 6 条） |
| 交互 | 整卡（按钮外）→ 打开正在播放页；4×4 队列按钮 → 队列页 | 现有卡片点了没反应；用户从桌面进来就是要看播放页 |
| 交互 | 进度只在「播放中且屏幕亮」时刷新（1s），暂停/息屏立即停 | 小组件不可见时不发 RemoteViews；省电、省 launcher 重排/重绘 |
| 交互 | `resizeMode` 从 `horizontal\|vertical` 改 `none` | 只做三种规格；自由缩放会把三套布局拉破（vivo 原子组件也明确禁缩放） |
| 交互 | 定时关闭保持现有「开 15 分钟 / 再点取消」语义 | 与 `ExternalPlaybackController.cycleSleepTimer()` 完全一致，不引入新偏好；完整档位仍在 App |
| 风格 | 全部颜色走 `values` / `values-night` 静态资源 | 小米新桌面切深色不回调 options、缓存旧 Views；代码切色会失效 |
| 风格 | 主播放键从「实心主色圆」→ **主色纯图标**（无底、无框）；次级图标 `textSecondary` | FINAL-SPEC §2.7 第 3 条 / E70：主操作 primary 文字/图标、不加实底；控件纯扁平（扁平化改版的最终裁决） |
| 风格 | 去掉卡片阴影、封面阴影与 2×2 渐变蒙层：改 `surface1 + 1px hairline`、2×2 用 surface1 94% 纯色信息带 | §2.7 第 7 条：容器 `surface1 + 1px hairline`，不加阴影/发光/渐变；信息带用容器色保证两主题对比度 |
| 风格 | 收藏 ☆/★ → **心形 ♡/♥**；主色只表达主操作 / 已选 / 定时生效 | 与 App 播放页收藏图标（`FavoriteBorder` / `Favorite`）一致；选中态用主色图标（§2.7 第 4 条），不再用实底/边框 |
| 风格 | 图标统一 20 / 24dp 两档 | `FlatIconSize.medium / large`：主播放键 24（large），其余 20（medium） |
| 风格 | 按压从缩放 → 透明度 / 内容色 150ms；禁用 34% → 40% | FINAL-SPEC §2.5「按压不做缩放」、§2.7 第 6 条禁用 40% |
| 风格 | 圆角交系统（31+ `system_app_widget_background_radius`，低版本 16dp）；内封面 8dp + hairline | 宿主本来就会裁圆角；贴合系统半径才不被裁出「白边/双圆角」；内元素仍走 `FlatShape.sm=8dp` |
| 界面 | 4×2 / 4×4 封面容器改为固定正方形（56×56dp / 112×112dp）并在行内居中 | 原先 `match_parent` 随行高拉伸成竖长矩形；封面位图本身按正方形解码（192px / 384px） |
| 界面 | 4×4 在副标题与进度条之间增加单行当前歌词 | 桌面即可看到当前唱到哪句；无歌词 / 空行 / 切歌瞬间整行 `GONE`，不影响原布局 |

### 4.6 图标一致性（与当前软件同一套图标）

App 的播放控制 / 收藏 / 队列都是 Compose Material Icons Filled（`androidx.compose.material:material-icons-extended`，源码引用见下表）；小组件不能直接用 Compose `ImageVector`，必须用 drawable 矢量，但**路径必须逐个取自 App 在用的同一图标**，不另画、不换风格。

| 动作 / 元素 | App 源码用到的图标（Compose） | 小组件 drawable（新建 `res/drawable/`） | 原型 symbol（`docs/archive/phone-widgets/index.html`） | 尺寸 |
|---|---|---|---|---|
| 播放 | `Icons.Filled.PlayArrow`（`PlayerControls.kt:339`） | `ic_widget_play.xml` | `#ic-play` | 24dp |
| 暂停 | `Icons.Filled.Pause`（同处） | `ic_widget_pause.xml` | `#ic-pause` | 24dp |
| 上一首 | `Icons.Filled.SkipPrevious`（`PlayerControls.kt:332`） | `ic_widget_prev.xml` | `#ic-prev` | 20dp |
| 下一首 | `Icons.Filled.SkipNext`（`PlayerControls.kt:346`） | `ic_widget_next.xml` | `#ic-next` | 20dp |
| 收藏（未选 / 已选） | `Icons.Filled.FavoriteBorder` / `Favorite`（`NowPlayingScreen.kt:1386`） | `ic_widget_heart.xml` / `ic_widget_heart_on.xml` | `#ic-heart-line` / `#ic-heart` | 20dp |
| 2×2 封面上的收藏 | 同上（在媒体上用高对比色） | `ic_widget_heart_media.xml` / `ic_widget_heart_media_on.xml` | `#ic-heart-line` / `#ic-heart`（CSS 用 on-media 色） | 20dp |
| 播放模式 | `Icons.Filled.Repeat` / `RepeatOne` / `Shuffle`（`PlayerControls.kt:353–355`；`SEQUENTIAL` 与 `REPEAT_ALL` 都用 Repeat） | `ic_widget_repeat.xml` / `ic_widget_repeat_one.xml` / `ic_widget_shuffle.xml` | `#ic-repeat` / `#ic-repeat-one` / `#ic-shuffle` | 20dp |
| 播放队列 | `Icons.Filled.QueueMusic`（`PlayerControls.kt:325`、`NowPlayingScreen.kt:2780`） | `ic_widget_queue.xml` | `#ic-queue` | 20dp |
| 定时关闭 | App 播放页是文字 chip「定时 - / 定时 15′」；通知动作用系统 `android.R.drawable.ic_lock_idle_alarm`（`PlaybackService.kt:242`） | `ic_widget_timer.xml` / `ic_widget_timer_on.xml`（Material **Alarm** 闹钟图形，与 `ic_lock_idle_alarm` 同形；用矢量避免各 Android 版本 bitmap 的尺寸/粗细不一） | `#ic-timer` | 20dp |
| 无封面占位 | `Icons.Filled.MusicNote`（`NowPlayingScreen.kt:1327` 等） | `ic_widget_note.xml`（24dp；封面 FrameLayout 里另放一个居中占位 ImageView，`scaleType=fitCenter` 按 20/44/32dp 缩放；见附录 D.5） | `#ic-note`（CSS ♪ 仅示意） | 20 / 32 / 44dp |

- **路径来源**：原型 `<symbol>` 的 SVG `path` 与 Material Icons Filled 的 24dp 官方路径一致；widget 的 vector drawable 用同一 `pathData`（`viewportWidth=24, viewportHeight=24`，`android:width/height` 按上表 20 / 24dp 填）。新增 `ic_widget_*` **只从这张表来**，不引入其他图标库（不用 `@android:drawable/ic_media_*`，不用星形 / 自定义心形 / 自定义时钟）。
- **状态换图，不靠代码算色**：vector 的 `android:fillColor` 引用 `@color/widget_*` 资源（`values` / `values-night` 静态切换）；收藏选中换 `heart_on`、定时生效换 `timer_on`、播放/暂停换 `play`/`pause`、模式换四个图标。**不用** `setInt(id, "setColorFilter", 字面量)` —— 字面量颜色在小米缓存 RemoteViews 的场景下切深色不会变（§2.2 D5）。
- **`ImageButton` 背景**：必须写 `android:background="@android:attr/selectableItemBackgroundBorderless"`（仅按压 ripple、非常驻底色），`android:scaleType="centerInside"` 或 `center`；否则会带上系统按钮底/边框（违反控件纯扁平）。
- **无障碍文案复用**：收藏 / 取消收藏用既有 `cd_action_favorite` / `cd_action_unfavorite`；模式用 `play_mode_sequential / repeat_one / repeat_all / shuffle` 完整名；与本表一起落地时同步改 `WidgetApi22Test` 的图标/按钮断言。

---

## 五、三规格定义、操作与布局

### 5.1 规格参数

| 规格 | `targetCellWidth×Height`（API 31+） | `minWidth×minHeight`（回退） | `resizeMode` | `updatePeriodMillis` | `previewLayout` / `previewImage` | 定位 |
|---|---|---|---|---|---|---|
| **2×2** | 2 × 2 | 120 × 120dp | none | 43,200,000（12h） | `widget_music_2x2` / `widget_preview_2x2` | 封面卡 |
| **4×2** | 4 × 2 | 300 × 120dp | none | 43,200,000 | `widget_remote_4x2` / `widget_preview_4x2` | 遥控横卡 |
| **4×4** | 4 × 4 | 300 × 280dp | none | 43,200,000 | `widget_music_4x4` / `widget_preview_4x4` | 完整播放卡 |

**取值依据**：
- 小米技术规范建议：2×2 → 110×110、4×2 → 300×110、4×4 → 300×250；vivo 建议 2×2 → 120×120、4×2 → 280×120、4×4 → 280×280（范围分别是 >80 且 ≤160、>240 且 ≤320）。取 **120×120 / 300×120 / 300×280**，两边都落在推荐区间内。
- 小米的格算法是 `ceil(minHeight / 格高)`：120/80 = 2 格、280/80 = 4 格，不会因为比建议值大一点而多占一格。
- 官方文档也提示：`minWidth/minHeight` 只是「默认占几格」的下界，**不是实际渲染尺寸**；不同桌面的格子比例不同（Pixel 4 估算：2 格宽 × 2 格高 ≈ 130×220dp，4×2 ≈ 276×220dp，4×4 ≈ 276×455dp）。所以布局必须 `match_parent` + weight 自适应，**不要按设计稿绝对像素画**。
- `previewImage` 用直角图（小米规范要求「预览图必须为直角，系统裁 55px」）；建议 1080p 基准 2×2 608×608、4×2 1280×608、4×4 1280×1344 像素左右（与荣耀卡片截图标尺相近），并各出一张 `drawable-night` —— 预览图本身就是静态资源，不用代码切。

### 5.2 操作能力矩阵

| 操作 | 2×2 | 4×2 | 4×4 | 说明 |
|---|---|---|---|---|
| 播放 / 暂停 | ✓ | ✓ | ✓ | 每个规格的主操作：主色图标（无实底） |
| 下一首 | ✓ | ✓ | ✓ | 无队列时 → 打开 App |
| 上一首 | — | ✓ | ✓ | 2×2 操作行只有 100–140dp 宽：两个键（56+4+44）已到极限，第三个 44dp 会挤掉文案区 |
| 收藏 / 取消收藏 | ✓ | ✓ | ✓ | 心形（♡ / ♥）；乐观更新 + 失败回滚（§6.6） |
| 播放模式（顺序 → 单曲 → 循环 → 随机） | — | ✓ | ✓ | 沿用 `PlayMode.entries` 循环顺序；图标（Repeat / RepeatOne / Shuffle），完整模式名走 `contentDescription` |
| 定时关闭（开 15 分钟 / 再点取消） | — | ✓ | ✓ | 与 `cycleSleepTimer()` 同语义 |
| 进度条 | — | ✓（4dp 细条，无时间） | ✓（+ 已播 / 总时长） | 只读，不可拖 |
| 下一首预告 | — | — | ✓ | 只读文本，点击落在整卡（打开播放页） |
| 当前歌词 | — | — | ✓ | 单行居中，随进度 1Hz 更新；无歌词 / 空行 / 切歌瞬间整行隐藏；只读 |
| 队列入口 | — | — | ✓ | 打开 App 的播放队列页 |
| 点整卡（按钮外）→ 打开正在播放页 | ✓ | ✓ | ✓ | 无歌曲时打开首页 |
| 内容 | 封面区 + 信息带（歌名 / 歌手 + 两键） | 封面 56 + 歌名 + 歌手·专辑 + 进度 | 大封面 + 歌名 + 歌手·专辑 + 进度 + 时间 + 下一首 + 队列 | |

### 5.3 2×2 · 封面卡

**目标**：桌面两格里做「一眼认出在放什么」。只保留最高频的三个动作。

```
┌──────────────────────┐
│ 封面区（weight=1，弹性高度）            [♡ 44] │  ← 收藏浮在封面右上（offset 4dp）
│  无封面 → surface2 + ♪                       │
├──────────────────────┤
│ 歌名（14sp SemiBold，1 行，省略）             │
│ 歌手（12sp Meta，1 行，省略）                   │
│            [▶ 56]  [⏭ 44]                    │  ← 操作行 56dp，主键+下一首居中并排
└──────────────────────┘
```

| 分区 | 尺寸 / 规则 | 行为 |
|---|---|---|
| 封面区 | 纵向 `LinearLayout` 的 `weight=1` 区（高度 = 卡高 − 信息带），背景 `surface2`；内部 ImageView 铺满、`scaleType=centerCrop`（无封面时 GONE）；居中占位 `widget22_cover_note`（`ic_widget_note`，44dp，`fitCenter`） | 装饰，不单独响应（点击归整卡） |
| 信息带 | 高 `wrap_content`（文字块 + 56dp 操作行 + padding，约 96dp），**`surface1` 94% 纯色**（不是渐变）；浅色主题 `rgba(255,255,255,.94)`，深色 `rgba(22,32,50,.94)`；`paddingLeft=10 / right=6 / top=2 / bottom=4` | 装饰 |
| 收藏 | 44×44，相对封面区右上 4dp（FrameLayout 顶层 overlay）；未收藏 = 空心心形（`#E8EDF5` + 2px 深色投影），已收藏 = 实心心形 + `#2DD4BF`；图片换资源不靠代码算色 | A4 |
| 文案块 | 信息带内上方：歌名 14sp SemiBold（`textPrimary`）+ 歌手 12sp Meta（`textSecondary`），各自 1 行省略；不再与按钮同排，因此无需给下一首让位 | 点它 → A7 |
| 操作行 | 信息带内下方，高 56dp、横向居中：播放/暂停 56×56 + 下一首 44×44（间距 4dp）；**透明底、主色图标 24dp**（无实底圆、无描边） | A1 / A2 |
| 下一首 | 44×44（在操作行内，播放键右侧）；次级图标 20dp（`textSecondary`） | A2 |

**为什么这么排**：根布局是纵向 `LinearLayout`（封面 `weight=1` + 信息带 `wrap_content`），实现时不需要任何百分比高度或绝对定位；三个热区天然不重叠，120dp 最窄宽度下 `56 + 4 + 44 = 104` 也放得下。信息带用 `surface1` 94% 的纯色而不是渐变：与容器 token 一致，且浅色主题可以用深色文字 + 深青主色，不用在浅色系统里硬压黑底。

**高度预算（为什么必须预留降级开关）**：`minHeight` 只是占格下界，真实卡高由桌面格高决定，信息带固定吃掉 ≈ 96dp（文字 2 行 ≈ 38dp + 操作行 56dp + padding 2dp）：

| 桌面 | 2×2 预估实高 | 封面区剩下 |
|---|---|---|
| 小米 1080p（格高 80dp） | ≈ 160dp | ≈ 64dp ✓ |
| 小米 2K | ≈ 180–200dp | ≈ 84–104dp ✓ |
| Pixel Launcher（官方估算） | ≈ 220dp | ≈ 124dp ✓ |
| 最小合规卡片（vivo 推荐 120dp） | ≈ 120dp | **≈ 24dp ✗** |

⇒ **硬规则（已写进附录 D.5 / E.5）**：渲染 2×2 时读该 `appWidgetId` 的 `OPTION_APPWIDGET_MAX_HEIGHT`（按 dp 解读，越出可信区间才按 px ÷ density 兜底，并做宽高比例校验；见 §10.481）；**< 130dp 时 `coverCompact=true`**，把封面区 `GONE`，整卡变成「信息带顶到底」（文字 + 两键，信息带 `paddingTop=12dp`，底部 spacer 撑满），保证不出现 24dp 的封面碎片。该开关只影响 2×2，不破布局结构；真机 V1 记录各家实际高度（非把 `minHeight` 抬到 140dp——那会在格高 ≈ 60dp 的桌面上算成 3 行，反而错占格）。

### 5.4 4×2 · 遥控横卡

**目标**：桌面默认的「遥控 + 进度」卡，信息量与操作完整度平衡。

```
┌──────────────────────────────────────────────────────┐
│ [封面 56]  歌名（17sp SemiBold，1 行，省略）        [♡ 44] │
│            歌手 · 专辑（12sp Meta，1 行，省略）             │
│ ─────────── 进度条 4dp（轨道 hairline，填充 primary）─────── │
│ [模式 46]  [⏮ 46]  [▶ 46]  [⏭ 46]  [⏱ 46]                │
└──────────────────────────────────────────────────────┘
```

| 分区 | 尺寸 / 规则 | 行为 |
|---|---|---|
| 顶部信息行 | 高「剩余高度」弹性（`weight=1`）；封面容器 56×match_parent（内部 ImageView `centerCrop`，1px hairline、圆角 8dp、无阴影）；文案块 flex；收藏 44×44 贴右（20dp 次级图标，已选变主色） | 封面/文案 → A7；收藏 → A4 |
| 进度条 | 4dp 高，左右 2dp 内缩，轨道 `hairline`、填充 `primary`；无时间文字、无圆球 | 只读 |
| 操作行 | 高 46dp，五等分（各 46dp）：模式图标 / 上一首 / 播放（透明底主色图标 24dp）/ 下一首 / 定时 | A5 / A3 / A1 / A2 / A6 |
| 模式 | 20dp 图标（Repeat / RepeatOne / Shuffle）；无文字；`contentDescription` = 完整模式名 | A5（循环切换） |
| 定时 | 20dp 图标；生效时变主色（不加圆点、不加底） | A6（开/关 15 分钟） |

**为什么这么排**：4×2 是该规格最常用的「长条」，横向空间足够平铺 5 个操作（每格 46dp），纵向三层高度相加约 `9+36+10+4+46+7=112dp`，在 minHeight 120dp 下留有余量；若个别桌面压到 110dp，顶栏弹性区会自动压缩（封面 56dp 宽不变、按高度 centerCrop）。收藏从底部行挪到右上后，操作行只剩 5 个元素，不需要缩小热区；模式改图标后五个热区等宽，也符合扁平化的「操作按钮图标化」。封面宽度固定 56dp 是为了在不同高度下保持可预测，用 `centerCrop` 防止变形。

### 5.5 4×4 · 完整播放卡

**目标**：桌面最大规格，能「看完整状态」，几乎不用进 App 就能操作。

```
┌────────────────────────────┐
│          大封面（弹性区，宽 112dp，高随剩余；1px hairline）│
│        歌名（17sp SemiBold，居中，1 行）      │
│      歌手 · 专辑（12sp Meta，居中，1 行）      │
│ ─────── 进度条 ───── 0:12          3:26   │
│ [♡46] [⏮46] [▶58] [⏭46] [⏱46]              │
│ [模式 44]  下一首：xxx（12sp，1 行）    [队列 44] │
└────────────────────────────┘
```

| 分区 | 尺寸 / 规则 | 行为 |
|---|---|---|
| 封面区 | 弹性高度（`weight=1`）；封面容器固定 112×112dp、`centerCrop`、在弹性区居中；1px hairline、圆角 8dp、无阴影；无封面 `surface2` + ♪ | 装饰 / 点它 → A7 |
| 标题区 | 歌名 17sp SemiBold 居中 1 行；歌手·专辑 12sp Meta 居中 1 行；当前歌词 13sp 居中 1 行（`GONE` 时不占位） | A7 |
| 进度区 | 4dp 进度条（轨道 `hairline` / 填充 `primary`）+ 下方 12sp 时间（左已播 / 右总时长）；`tabular-nums` | 只读 |
| 主操作行 | 高 58dp 居中：收藏 46 / 上一首 46 / 播放 58（透明底主色图标 24dp）/ 下一首 46 / 定时 46，间距 6dp，共 250dp；次级图标 20dp | A4/A3/A1/A2/A6 |
| 底部次行 | 高 44dp：模式 44（图标）/ 下一首预告（flex，12sp，1 行）/ 队列 44 | A5 / A7 / A8 |
| 下一首预告 | `下一首：<歌名>`（12sp）；队列只有 1 首或无队列时显示 `下一首：—` | 只读（点透到整卡 → A7） |

**为什么这么排**：垂直层级从「最想看的封面」到「身份」到「进度」到「操作」到「低频入口」逐级降低注意力；主键热区放大到 58dp 是 4×4 的视觉焦点（但只画 24dp 主色图标，不加实底）；底部行故意放 `队列` 与 `下一首预告` 这类「打开别的页面」的入口，避免和中间的主操作误触混在一起。250dp 最矮时封面弹性区缩到约 56dp，不换行、不裁切（固定行之和 ≈ 22+16+22+58+44+间距 ≈ 190dp）。

### 5.6 状态规则（三规格通用）

| 状态 | 触发 | 显示 |
|---|---|---|
| **IDLE（未播放）** | 冷启动、队列清空、停止播放 | 占位封面（`surface2` + ♪）；标题「还没有在播放的歌」；副标题「打开 NASMusicTV 选一首歌吧」；进度 0、时间 0:00；下一首「—」；**所有按钮仍显示、仍可点**（不 `setEnabled(false)`、不隐藏，避免热区跳动）→ 统一打开 App；次级图标 40% 透明，主键显示 ▶（`textSecondary` 而非主色，因为此时不可播） |
| **PLAYING** | 正在播放 | 主键显示暂停图标（主色）；进度每秒推进；4×4 已播时间推进；定时生效时定时图标变主色 |
| **PAUSED** | 暂停 | 主键显示播放图标（主色）；进度停止；其余不变 |
| **LOADING（加载中）** | 网络歌曲取链 / 缓冲 / 断网冻结（`PlayerManager.buffering`，:926 会置 true） | 标题正常；副标题「正在加载…」；主键保持可点（可暂停）；进度不变 |
| **ERROR** | ⛔ **v1 不渲染**（见下） | 不新增错误文案；一次播放失败后，`PlayerManager` 会自动降级 / 跳下一首，小组件随之刷成新歌曲；只有 LOADING 态会被看到。原因与接入条件见下方与 P11 / U6 |

- 文案统一走字符串资源（中 / 英，见附录 B）；`WidgetState` 输出 null 时由渲染层填占位串，沿用现有「blank artist/album → null subtitle」口径。
- **为什么 v1 不用 `playerError` 做错误态**（2026-12-22 读码结论，别再当现成信号用）：`PlayerManager._playerError` 只在 :766 / :780 / :828 置值，清值只在断网冻结分支（:926）；`clearError()`（:2031）**全仓无调用者**；源码注释（:784 附近）明写「`playerError` 这个 StateFlow 全仓没有任何 UI 消费」。⇒ 它是一个**粘滞、不带歌曲归属**的流，直接当错误态会让桌面长期挂在「播放失败」上。快照仍保留 `hasError` 字段（不参与副标题判定），接入条件记入 U6。
- 未连接 NAS / 未登录：小组件不区分——没有当前歌就是 IDLE；有当前歌（本地/缓存）照常显示。

### 5.7 深色 / 浅色差异

- 底色、文本、描边、进度轨、主色按 §4.2 两套静态资源切换；2×2 的**信息带**随主题在 `surface1` 94% 之间切（不是不随主题的黑底蒙层）。
- 深色下 2×2 卡片与桌面同色系，靠 1dp `hairline` 描边和封面跳出来；浅色下 4×2/4×4 用白底 + `#AAB9CC` `hairline` 描边，主色换深青。
- 深色/浅色由 `values-night` 自动切换，**不在代码里读 `uiMode` 改颜色**（小米新桌面缓存 RemoteViews，代码切色会失效）。

---

## 六、交互说明

### 6.1 动作总表

| 编号 | 动作 | 规格 | 触发 | 系统行为 | 反馈 | 边界 / 失败 |
|---|---|---|---|---|---|---|
| A1 | 播放 / 暂停 | 全部 | 主键（2×2 56 / 4×2 46 / 4×4 58） | `ExternalPlaybackController.togglePlay()` → `PlayerManager.playPause()` | 图标即时切换（800ms 节流内落盘）；进度开始/停止 | IDLE → 打开 App；无队列 → 打开 App；解析中可暂停（状态回 LOADING） |
| A2 | 下一首 | 全部 | ⏭ | `next(playMode)` | 歌名 / 封面 / 收藏 / 进度 / 下一首预告整体刷新 | IDLE → 打开 App；队列 1 首按模式循环；网络歌曲取链失败 → ERROR 态 |
| A3 | 上一首 | 4×2、4×4 | ⏮ | `previous(playMode)` | 同上 | IDLE → 打开 App；首曲按模式循环或不动（沿用 `PlayerManager.previous` 行为） |
| A4 | 收藏 / 取消收藏 | 全部 | ♡ / ♥（心形） | `ExternalPlaybackController.toggleFavorite(song)`（`suspend`，在应用 scope 执行） | 心形乐观切换；结果回来确认；失败回滚 | IDLE → 打开 App；NAS 未连接 / 接口失败 → 回滚，不弹 Toast，记 `AppLog` |
| A5 | 播放模式 | 4×2、4×4 | 模式图标（Repeat / RepeatOne / Shuffle） | `togglePlayMode()`（`PlayMode.entries` 顺序：顺序 → 单曲 → 循环 → 随机） | 图标立即换；无文字；TalkBack 读完整模式名 | IDLE → 打开 App；模式持久化沿用 `setDefaultPlayMode` |
| A6 | 定时关闭 | 4×2、4×4 | ⏱ 图标 | `cycleSleepTimer()`：未运行 → `start(15)`；运行中 → `cancel()` | 生效时图标变主色（不加圆点、不加底）；取消恢复 | IDLE → 打开 App；剩余分钟数不在小组件展示（4×4 也只显示图标状态，完整档位在 App） |
| A7 | 打开正在播放页 | 全部 | 整卡（按钮以外任何区域） | `PendingIntent.getActivity` → `MainActivity`，extra：`widget_open=now_playing` | 进入 App 正在播放页 | IDLE / 无歌曲 → 打开首页；App 未启动 → 冷启动后按 extra 落页（§7.7） |
| A8 | 打开播放队列 | 4×4 | 队列图标 44 | 同上，extra：`widget_open=queue` | 进入 App 队列页 | 队列为空 → 打开首页（或队列空态页，按 App 既有行为） |

**循环顺序说明**：`PlayMode` 的枚举顺序是 `SEQUENTIAL → REPEAT_ONE → REPEAT_ALL → SHUFFLE`；界面不显示文字，图标与播放页 T1 完全同款：`SEQUENTIAL` / `REPEAT_ALL` → Repeat，`REPEAT_ONE` → RepeatOne，`SHUFFLE` → Shuffle；`contentDescription` 用现有 `play_mode_sequential / repeat_one / repeat_all / shuffle` 的完整名（顺序播放 / 单曲循环 / 列表循环 / 随机播放）；切换逻辑复用现有 `togglePlayMode()`，不新造枚举。

### 6.2 点击路由与热区

| 规格 | 热区 | 尺寸（dp） | 行为 |
|---|---|---|---|
| 2×2 | 主键（操作行居中） | 56×56 | A1 |
| 2×2 | 下一首（操作行、主键右侧） | 44×44 | A2 |
| 2×2 | 收藏（封面区右上） | 44×44 | A4 |
| 2×2 | 其余（封面 / 文案 / 空白） | 整卡 | A7 |
| 4×2 | 播放（操作行中） | 46×46 | A1 |
| 4×2 | 上一首 / 下一首 / 定时 | 46×44 | A3 / A2 / A6 |
| 4×2 | 模式 | 46×44 | A5 |
| 4×2 | 收藏（信息行右） | 44×44 | A4 |
| 4×2 | 封面 / 文案 / 进度条 | 其余整卡 | A7 |
| 4×4 | 播放（主操作行中） | 58×58 | A1 |
| 4×4 | 收藏 / 上一首 / 下一首 / 定时 | 46×44 | A4 / A3 / A2 / A6 |
| 4×4 | 模式 / 队列（底部行） | 44×44 | A5 / A8 |
| 4×4 | 封面 / 标题 / 副标题 / 进度 / 时间 / 下一首预告 | 其余整卡 | A7 |

- **Android 实现**：整卡 root 设 `setOnClickPendingIntent(root, 打开 App)`；每个按钮各自 `setOnClickPendingIntent` 覆盖 root（子控件点击优先），与原型里「按钮优先、其他落 root」的模型一致。
- 「点封面 / 歌名」与「点整卡」是同一个动作（A7），不单独拆 PendingIntent —— `RemoteViews` 的点击目标是「一个 View 一个 PendingIntent」，拆了反而多份广播/多份数据。
- **禁止重叠热区**：所有按钮的矩形不得相交；按钮不压文字（2×2 的主键与下一首同排、文案自成一行；4×2 文案右侧留 44dp 给收藏；4×4 底部行三件各 44dp）。
- **空态（IDLE）不变热区形状**：上表每个按钮在 IDLE 下仍在原位、仍可点，只是行为从 A1–A6 换成 A7（打开 App）；不 `GONE`、不 `setEnabled(false)`（避免热区跳动与「点了没反应」，见 P5）。
- 原型里的「显示点击热区」开关就是按本表叠加的虚线框与 `data-hz` 标注，可直接核对。

### 6.3 状态流转

```
                    ┌──────────── 队列清空 / 停止播放 ────────────┐
                    ▼                                           │
                ┌────────┐   点任意按钮 / 点卡片（打开 App 选歌）    │
   冷启动 ─────► │  IDLE  │ ──────────────────────────────────────┘
                └────────┘
                    │ App 开始播放（或小组件点击 → 进 App）
                    ▼
   ┌─────────┐  播放/暂停   ┌─────────┐
   │ PLAYING │ ◄──────────► │ PAUSED  │
   └─────────┘              └─────────┘
        │ 网络歌曲取链 / 缓冲
        ▼
   ┌─────────┐  成功   ┌─────────┐
   │ LOADING │ ──────► │ PLAYING │
   └─────────┘         └─────────┘
        │ 失败
        ▼
   ┌─────────┐  点卡片 → 打开 App 重试
   │  ERROR  │ ────────────────────────► （回到 PLAYING / IDLE）
   └─────────┘
```

- 状态是 `WidgetState.snapshot` 的纯函数输出：同一份 `PlayerManager` 状态在三个规格上推导出一致的 `isIdle / isPlaying / loading / error`。
- 预览与收藏不参与状态机（收藏只有 `isFavorite` 一个布尔值；加载失败回滚为原值）。

### 6.4 明确不支持的交互（及原因）

| 交互 | 原因 |
|---|---|
| 长按组件 / 长按按钮 | 长按会被桌面拦截用于拖动、调整大小、删除；`RemoteViews` 没有长按回调 |
| 上下 / 左右滑动、滚动列表 | 小米审核规范明确「不支持在小部件内上下滑动或左右滑动」；集合滚动在不同 ROM 上刷新不稳定 |
| 小组件内文字输入 | 小米规范明确不支持；`RemoteViews` 也不该放 `EditText`（现有门禁已禁止） |
| 拖动进度条 / 点进度条跳转 | `RemoteViews` 的 `ProgressBar` 不接收触摸拖动；只做只读进度；点进度条落在整卡 → 进 App |
| 歌词行 / 频谱 / 封面动效 | 频谱与动效在 `RemoteViews` 里没有可靠实现，且耗电；v1 不做。**歌词**：仅 4×4 做单行当前歌词（`CurrentLyricsStore` 进程级快照，由 `MainViewModel` 写入，读取不触发 IO），多行滚动 / 逐字高亮仍不做 |
| 小组件内选歌 / 切歌单 / 设置睡眠档位 | 属于多步操作，回 App 完成 |

### 6.5 刷新节奏与实时性

| 时机 | 触发 | 频率上限 | 说明 |
|---|---|---|---|
| 播放 / 暂停 / 切歌 / 收藏 / 模式 / 定时 / 队列变化 | `ExternalPlaybackController.requestWidgetUpdate()`（现有 800ms 节流） | ≤ 1 次 / 800ms | 复用现有 `WidgetUpdateThrottle` |
| 进度推进 | `PlayerManager.progress` 变化；仅当 `isPlaying && PowerManager.isInteractive` | 1 次 / 秒（实际受 800ms 节流约束约 1 次 / 秒） | 只更新 4×2 / 4×4（2×2 无进度，不参与进度 tick 的 id 列表）；暂停 / 息屏 / 锁屏立即停止 |
| 调色 / 系统主题切换 | 不靠 `onUpdate`；由 Launcher 用缓存的 `RemoteViews` + `values-night` 重绘 | — | 小米新桌面不回调 options，所以不能依赖代码切色 |
| 系统周期兜底 | `updatePeriodMillis = 43,200,000` | 每 12h 至多一次 | 不保证准点；只用于设备重启 / 长时无事件后的兜底 |
| 添加组件 / 恢复备份 / 桌面重建 | `onUpdate`（系统回调） | 事件驱动 | `onUpdate` 立即全量渲染（含封面异步加载） |
| 尺寸 / 选项变化 | `onAppWidgetOptionsChanged` | 事件驱动 | 重渲染该 id（保证网格变化后仍按当前实际宽高选内部排版） |

**测量与降级**：若真机测得 1Hz 进度更新对 launcher 或耗电影响明显，第一档降级是把进度更新降到 **5 秒**、第二档是降低封面位图边长（§7.5）；这两条都只改常量，不改交互语义。

### 6.6 边界与失败兜底

| 场景 | 行为 | 备注 |
|---|---|---|
| 冷启动（进程不在）点 A1 | 目标：正常起播；若受 Android 12+ 后台启动 FGS 限制失败 → 兜底打开 App（正在播放页） | 这是全方案**最高风险项**，必须真机验证 V5；兜底不让用户看到「点了没反应」 |
| 进程不在时点 A2–A6 | 同上：先尝试 `handleExternalAction`；失败则打开 App | 不能只发广播后什么都不发生 |
| 网络歌曲需要解析 `streamUrl` | 进入 LOADING，显示「正在加载…」；由现有 `onNeedResolveStreamUrl` 链路解析后回 PLAYING | 解析失败 → ERROR 文案；点卡片进 App 重试 |
| 收藏接口失败 / 未连接 NAS | 收藏心形回滚到操作前状态；不弹 Toast | 桌面无法可靠弹 Toast；`AppLog` 记录；回 App 可见 |
| 无队列（冷启动 / 清空） | IDLE 态；所有按钮 → 打开 App | 不留下不可点的按钮 |
| 收藏操作与切歌并发 | 现有 `favoriteMutex` 串行化；快照按当前 `currentSong` 重新计算 | 沿用 `ExternalPlaybackController.toggleFavorite()` 现有并发保护 |
| 强制停止（Android 15）/ ROM 清理 | 组件置灰不可点（系统行为）；重新打开 App 恢复 | 写入 App 内说明/FAQ；小组件不做自救 |
| 用户改系统字体 / 深色 / 网格布局 | 由资源与上限钳制自动适配；不需要用户重加组件 | 小米新桌面深色靠静态资源，改网格靠 `match_parent + weight` |
| 删除组件 | `onDeleted` 无需清理；应用侧缓存按 LRU 自然淘汰（≤ 4 个 bitmap） | 不持有组件 id 持久化 |

### 6.7 无障碍（TalkBack）

- 每个按钮 `contentDescription` 明确：`播放 / 暂停`（随状态变化）、`上一首`、`下一首`、`收藏`（`取消收藏`）、`播放模式：<完整模式名>`（顺序播放 / 单曲循环 / 列表循环 / 随机播放）、`定时关闭（点按开启 15 分钟）` / `定时关闭已开启（点按取消）`（即 `widget_sleep_off` / `widget_sleep_on`）、`打开播放队列`；整卡 `contentDescription = widget_cd_open_now`（「打开 NASMusicTV 正在播放：<歌名> – <歌手>」；IDLE 时用 `widget_open_playing`）。
- TalkBack 的播报粒度：**每个交互单独播报**（信息展示 + 操作按钮型，小米设计规范示例的推荐口径）；装饰性封面/信息带/进度条不设可聚焦语义（`importantForAccessibility=no` / 不设置 contentDescription）。
- 字号上限保护见 §4.3；颜色对比：深色文本 `#E8EDF5` on `#162032` ≈ 14:1，次文本 `#8899B0` on `#162032` ≈ 4.6:1；浅色 `#0F172A` on `#FFFFFF` ≈ 17:1，`#475569` on `#FFFFFF` ≈ 7:1；主色 on 卡片按所选浅色 `#0F766E` ≈ 5.2:1。全部 ≥ 4.5:1（正文）。2×2 信息带是 `surface1` 94%（浅色 = 白 94%，深色 = `#162032` 94%）：文字 / 图标直接复用对应主题的 `textPrimary / textSecondary / primary`，不再有「黑底白字」一套；封面为纯白时信息带内文字对比仍由 94% 容器色兑底（真机目视确认）。

### 6.8 反馈与动效

- 按压：内容色/透明度 150ms（`FlatMotion.QUICK`），**不缩放**（FINAL-SPEC §2.5）。RemoteViews 端没有 150ms 动画 → 用 `?android:attr/selectableItemBackground` 的系统 ripple 作等价按压态（只在按压时出现，不是常驻底色/边框）；不自定义缩放动画（小组件没有可靠动画，加 `ViewAnimator` 只会增加刷新成本）。
- 状态切换：图标/文字/进度在同一个 `RemoteViews` 更新里一起变，不做「先变图标再变文字」的两段式刷新。
- 收藏乐观更新：点击时立即换心形，接口结果回来再以最终值覆盖；失败回滚。不做 Toast。

---

## 七、技术实现方案

### 7.1 架构与文件清单

```
PlayerManager (state / isPlaying / progress / duration / buffering / playerError / sleepTimer)
        │  现有 StateFlow
        ▼
ExternalPlaybackController ──► WidgetUpdateThrottle(800ms) ──► MusicWidgetRenderer.updateAll(context)
        │                                                              │
        │  动作 A1–A8（现有 handleExternalAction + 新增 open 路由）        ├─► RemotePlaybackWidgetProvider（4×2）
        ▼                                                              ├─► MusicWidget2x2Provider（2×2）
ExternalPlaybackController.toggleFavorite() / setPlayMode() ...        └─► MusicWidget4x4Provider（4×4）
```

| 文件 | 动作 | 内容 |
|---|---|---|
| `appwidget/WidgetSizeSpec.kt` | 新增 | `enum WidgetSize { S2x2, S4x2, S4x4 }` + 布局 id / provider class / 是否含进度 / 是否含下一首 / 封面目标边长（完整代码附录 E.1） |
| `appwidget/MusicWidgetRenderer.kt` | 新增 | `updateAll(context, progressOnly=false)` / `updateWidgets(context, size)`；取快照 → 按规格生成 `RemoteViews`（`bind2x2` / `bind4x2` / `bind4x4`）→ 按各自 ids 分别 `updateAppWidget`；`actionIntent` / `openIntent`；纯函数（进度百分比、模式图标映射）可 JVM 单测（附录 E.5） |
| `appwidget/WidgetState.kt` | 改 | `WidgetSnapshot` 扩展（见 §7.4 / 附录 E.2）；新增 `progressPermille()`、`nextTitle()`、`modeIconKey()`、`formatTime()`、`coverKey()` |
| `appwidget/WidgetCoverLoader.kt` | 新增 | 按 `coverKey` + 目标边长从全局 Coil `ImageLoader`（`NasMusicApp.newImageLoader()`，含后端请求头/UA）解码 `RGB_565` 位图，LRU 8；IO 线程，不阻塞 `onReceive`（附录 E.3） |
| `appwidget/RemotePlaybackWidget.kt` | 改 | 保留动作常量名与 `WidgetUpdateThrottle`（构造函数追加 `progressUpdater`，旧测试不变）；`updateAll` 委托 `MusicWidgetRenderer`；新增 `updateProgressOnly()` |
| `appwidget/RemotePlaybackWidgetProvider.kt` | 改 | **4×2 入口保持不变**；继承 `BaseMusicWidgetProvider`；`onReceive` 走 `handleExternalAction` + `requestWidgetUpdate()`（**不**直接 `updateAll`，门禁要求） |
| `appwidget/BaseMusicWidgetProvider.kt` | 新增 | 三个 provider 的共同基类：`onUpdate` / `onReceive` / `onAppWidgetOptionsChanged`（附录 E.4） |
| `appwidget/MusicWidget2x2Provider.kt`、`MusicWidget4x4Provider.kt` | 新增 | 仅声明各自 `size`，逻辑在基类/渲染器 |
| `appwidget/WidgetIntents.kt` | 新增 | `EXTRA_WIDGET_OPEN`、`WIDGET_OPEN_NOW_PLAYING`、`WIDGET_OPEN_QUEUE` 常量 |
| `player/ExternalPlaybackController.kt` | 改 | 现有 6 个动作不变；`throttle` 加 `progressUpdater`；新增 `progress.collect`（仅 `isPlaying && isInteractive`）调 `requestWidgetProgressUpdate()`（附录 E.8） |
| `ui/MainActivity.kt`（+ 现有 `NavigationViewModel`） | 改 | 新增 `onNewIntent` + `consumeWidgetOpenIntent()`（`onCreate` 也在首帧前调用）：读 `EXTRA_WIDGET_OPEN` → `navVM.navigateTo(Screen.NowPlaying / Screen.Queue / Screen.Home)`；**现有源码没有 intent-extra 入口**（附录 E.7） |
| `res/layout/widget_music_2x2.xml`、`widget_remote_4x2.xml`（重做）、`widget_music_4x4.xml` | 新增 / 改 | 三个布局（完整 XML 附录 D.5）：根 `@android:id/background`、`clipToOutline="true"`、`match_parent` + weight；不出现 `EditText` / `WebView` |
| `res/xml/music_widget_2x2_info.xml`、`remote_playback_widget_info.xml`（改）、`music_widget_4x4_info.xml` | 新增 / 改 | 见 §7.3 属性；4×2 沿用既有文件名，只改属性 |
| `res/values/dimens_widget.xml`、`values-v31/dimens_widget.xml`、`drawable/app_widget_background.xml`、`drawable/bg_widget_cover.xml` | 新增 | 圆角半径（16dp / 系统值分层）+ 卡片/封面底衬；完整内容附录 D.2。进度条不另做 layer-list：用 `style=?android:attr/progressBarStyleHorizontal` + `progressTint / progressBackgroundTint`（API 21+，minSdk 22 可用） |
| `res/values/colors_widget.xml`、`values-night/colors_widget.xml` | 新增 | 小组件颜色语义（§4.2），静态切换（附录 D.1） |
| `res/drawable/widget_preview_{2x2,4x2,4x4}.png`（+ `drawable-night`） | 新增 | 直角预览图；`previewLayout` 可用时优先它，旧系统用 `previewImage` |
| `res/drawable/ic_widget_{play,pause,prev,next,heart,heart_on,heart_media,heart_media_on,repeat,repeat_one,shuffle,timer,timer_on,queue,note}.xml` | 新增 | §4.6 / 附录 D.3 的 15 个矢量（路径与 App 当前图标一致；`fillColor` 引用 `@color/widget_*`；20dp / 24dp / 48dp） |
| `AndroidManifest.xml` | 改 | 3 个 receiver：各自只有一个 `APPWIDGET_UPDATE` intent-filter + 各自 `android.appwidget.provider` meta-data，`exported="false"`；**不**加厂商 meta-data（附录 D.6） |
| `res/values/strings.xml`、`values-en/strings.xml` | 改 | 新增文案（附录 B），中英同步 |
| `app/src/test/java/com/nasmusic/tv/appwidget/*` | 改 / 新增 | 见 §7.10 / 附录 E.9 |
| `app/src/main/java/com/nasmusic/tv/util/ShortTitleForCapsule.kt` | 改 | 加 `maxChars` 重载（默认值 6，**不改顶栏现有行为**），小组件按 §4.3 复用；电视/手机顶栏回归一次（§7.12） |
| `app/src/main/java/com/nasmusic/tv/appwidget/WidgetType.kt` | 新增 | 字号/截断/钳制集中处（`sp()` / `clampTitle()` / `applyFontScale()`，附录 E.10）；避免字号散写到三个 bind 函数 |

### 7.2 Provider 拆分与老 4×2 的兼容迁移

- **必须保留** `RemotePlaybackWidgetProvider` 这个组件名作为 4×2 的入口（它的 `remote_playback_widget_info.xml` 可原地改属性）：桌面上的小组件绑定的是**组件名 + appWidgetId**，改名 = 老卡片全部失效，用户要重新添加。保留组件名后，已放置的 4×2 会在下次更新时自动用上新布局。
- 新增的两个规格拆成两个 provider：`AppWidgetProvider` 的 `meta-data`（`initialLayout / targetCell / minWidth / previewLayout`）是**每个 provider 一份**，一个 provider 只能描述一种默认规格，无法「一个 receiver 出三种规格」。
- 三个 provider 共用一个 `BaseMusicWidgetProvider`：`onUpdate` 按 `spec` 调渲染器；`onReceive` 统一把 `ACTION_PENDING_INTENT` 里的动作交给 `ExternalPlaybackController`，然后 `requestWidgetUpdate()`；`onAppWidgetOptionsChanged` 重新渲染该 id。
- **迁移影响面**：现有 4×2 的布局 id（`widget_title / widget_subtitle / widget_play / ...`）不再被新布局沿用（新布局用 `widget42_*` 等新 id）——旧卡片的 RemoteViews 会随下一次 `updateAll` 整体替换，无需数据迁移。`WidgetApi22Test` 里的 id 引用需同步改。
- 现有 `WidgetSecurityGateTest` 会扫 `RemotePlaybackWidgetProvider` 的 receiver 块；拆分后**扩展为三个 receiver 逐个断言**（同样是 `exported=false`、只有 `APPWIDGET_UPDATE` + `android.appwidget.provider`、不含 `MY_PACKAGE_REPLACED` 等），不能为了过门禁放宽。

### 7.3 资源与兼容写法

**Provider info（以 4×2 为例；2×2 / 4×4 只换数值与布局名）**

```xml
<appwidget-provider xmlns:android="http://schemas.android.com/apk/res/android"
    android:description="@string/widget_4x2_description"
    android:initialLayout="@layout/widget_remote_4x2"
    android:previewLayout="@layout/widget_remote_4x2"
    android:previewImage="@drawable/widget_preview_4x2"
    android:minWidth="300dp"
    android:minHeight="120dp"
    android:targetCellWidth="4"
    android:targetCellHeight="2"
    android:resizeMode="none"
    android:updatePeriodMillis="43200000"
    android:widgetCategory="home_screen" />
```

**圆角背景：用 dimen 分层，不用 `?attr`**

```xml
<!-- values/dimens_widget.xml -->
<resources>
    <dimen name="widget_radius">16dp</dimen>
    <dimen name="widget_inner_radius">8dp</dimen>
</resources>
```

```xml
<!-- values-v31/dimens_widget.xml（仅 API 31+ 生效） -->
<resources>
    <dimen name="widget_radius">@android:dimen/system_app_widget_background_radius</dimen>
    <dimen name="widget_inner_radius">@android:dimen/system_app_widget_inner_radius</dimen>
</resources>
```

```xml
<!-- drawable/app_widget_background.xml -->
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <corners android:radius="@dimen/widget_radius" />
    <solid android:color="@color/widget_surface1" />
</shape>
```

> ⚠️ **为什么不用官方 Glance 文档里的 `?attr/appWidgetRadius`**：`RemoteViews` 是用宿主（桌面）的 Context inflate 的。若走 `?attr`，必须在每个 layout 根手动挂上 `android:theme="@style/Theme.NasWidget"`，并在 `values` / `values-v31` 里定义该主题与 attr；漏挂（或宿主主题链不含该 attr）就造成半径解析失败 → 卡片变直角 / 圆角处露白底。dimen 分层不依赖主题，minSdk 22 与 API 31+ 各取一份值，是最小风险写法。两种写法的实际差异记入真机 V3（小米 / 荣耀宿主圆角目视）。

根布局（每个 layout 都）：`android:id="@android:id/background"`、`android:background="@drawable/app_widget_background"`、`android:clipToOutline="true"`、`layout_width/height="match_parent"`。`@android:id/background` 同时满足小米小部件技术规范的硬要求（系统靠它找根布局裁圆角）。根 padding 写在各 layout（4×2 = `10/9/10/7`，4×4 = `12/12/12/9`，2×2 不设根 padding）；**不用 `?attr/appWidgetPadding`**（同理：宿主主题里查不到该 attr，且它会把内容往里推、干扰安全区估算）。完整 3 个 layout XML 与内容尺寸见附录 D.5。

- **API 22 兼容**：`targetCellWidth/Height`、`previewLayout`、`maxResize*` 是 API 31 属性，放在基础 `res/xml/` 里低版本只是忽略（与现有做法一致）；`clipToOutline`、`system_app_widget_*` dimen 只出现在 v21/v31 路径；`@dimen/widget_radius` 在 `values-v31` 才引用系统 dimen（否则 API ≤30 编译期就找不到）。`RemoteViews.setImageViewBitmap`、`setProgressBar`、`setContentDescription`（API 15+）、`setInt("setImageAlpha")`（API 16+）均可用；`setTextViewTextSize` 是 **API 31+**（附录 E.10 已做版本门）。现有 `WidgetApi22Test` 用 Robolectric `sdk=22` 加载布局，扩展为三个布局各跑一次。
- **不写死像素 / 不写固定宽高**：除了封面宽（4×2 56dp / 4×4 112dp）、固定按钮热区（44/46/56/58）与文字行高外，文案、间距用 weight / match_parent；根固定 `match_parent`（vivo 规范也要求）。逐项尺寸以附录 D.5 为准。
- **背景不用整张图片**：纯色 shape + 圆角（vivo 规范要求，避免拉伸失真）；封面本身是 `ImageView` 的位图，不是背景。

### 7.4 状态快照扩展

```kotlin
data class WidgetSnapshot(
    val title: String?, val subtitle: String?,          // 现有
    val isPlaying: Boolean, val isFavorite: Boolean,     // 现有
    val playMode: PlayMode, val hasQueue: Boolean,       // 现有
    val positionMs: Long, val durationMs: Long,          // 新增：playerManager.progress / duration
    val isLoading: Boolean,                              // 新增：buffering / 网络歌曲待解析
    val hasError: Boolean,                               // 新增：playerError != null（4×4/4×2 展示错误副标题）
    val nextTitle: String?,                              // 新增：queue[(currentIndex+1) % queue.size]
    val sleepTimerActive: Boolean,                       // 新增：sleepTimer.state is Running
    val coverKey: String?,                               // 新增：封面缓存键（song 的身份键）
)
```

- `WidgetState.snapshot(...)` 改为接收这些来源的新参数；**纯函数**，全部是 `Long / Boolean / String / PlayMode`，不碰 Android 类，便于 JVM 单测（与现有 `WidgetStateTest` 一致）。
- 新增派生纯函数：`progressPermille(pos, dur): Int`（0..1000，`dur<=0` 返回 0、越界钳制）、`nextTitle(queue, index): String?`、`modeIconKey(PlayMode): String`（SEQUENTIAL / REPEAT_ALL → repeat，REPEAT_ONE → repeat_one，SHUFFLE → shuffle；与播放页 T1 映射一致）。放在 `WidgetState`，由渲染器调用；这一层不依赖 `RemoteViews`。
- 占位文案不在这里拼：`null` 留给渲染层（`widget_no_song` 等现有字符串），与「长元数据原样保留、交给 TextView 省略」的既有测试口径一致。

### 7.5 封面位图

- **来源**：`Song.coverUrl`（NAS 封面 URL 或网络歌曲封面）；复用 `NasMusicApp` 的 Coil `ImageLoader`（它已挂 `BaiduHttpDataSourceFactory` 注入后端请求头），不要用裸 `OkHttpClient` 另起一套。
- **尺寸**：2×2 铺满需要约 384px（宽 160dp×3 密度 ≈ 480px，取 384 折中）；4×2 封面 56dp×3 ≈ 168px → 192px；4×4 封面宽 112dp×3 = 336px（密度 2.75 时 308px）→ 取 288px，轻微放大可接受。解码用 `Bitmap.Config.RGB_565`（无需 alpha，圆角由 `clipToOutline` 做），内存分别约 295 KiB / 74 KiB / 166 KiB。
- **Binder 限制**：单次 `RemoteViews` 走 Binder（1MB 上限），4×4 的 288px RGB_565 ≈ 166KB，一次更新一个 id 是安全的；**绝不对每个规格下发原始大图**，也不在进度 tick 里重新解码。
- **缓存**：`WidgetCoverLoader` 持有最近 4 个 `coverKey → Bitmap`（LRU）；换歌时只解码一次，进度 tick 复用同一张（但每次 `RemoteViews` 仍需带上 bitmap 字段，见下）。
- **每次更新都带 bitmap 的现实**：宿主每次 `updateAppWidget` 会重新 inflate/applied 整份 `RemoteViews`，没被 set 的 ImageView 会回到 XML 占位图 —— 所以进度更新也必须把当前封面 set 进去。这就是为什么 4×2/4×4 的封面位图压到 192 / 288px + RGB_565：1Hz 更新下每帧约 74 / 166 KB。若真机测量偏高，先降进度频率到 5s（封面大小不动）。
- **加载失败 / 无封面**：保留占位（`surface2` + ♪）；不覆盖成空 ImageView；后续有封面时按 song 变化触发重刷。
- **线程**：解码在应用 scope 的 `Dispatchers.IO`，完成后 `requestWidgetUpdate()`（走 800ms 节流）；`onReceive` 只做「触发加载」不等待，避免 10 秒广播超时。
- **权限**：封面 URL 在覆盖层只走应用自己的 ImageLoader（后端请求头由现有 host 匹配注入，不把令牌拼进 URL）。

### 7.6 更新链路与进度

1. **事件更新**（沿用现有）：`ExternalPlaybackController.togglePlay / next / previous / togglePlayMode / cycleSleepTimer / toggleFavorite`（及收藏流、模式初始化）都调 `requestWidgetUpdate()` → `WidgetUpdateThrottle(800ms)` → `MusicWidgetRenderer.updateAll(context)`：
   - 取一次 `playerManager.playerState` / `isPlaying` / `progress` / `duration` / `buffering` / `playerError` / `sleepTimer.state`；
   - 生成 `WidgetSnapshot`；
   - 取 3 个 provider 各自的 ids（`AppWidgetManager.getAppWidgetIds(ComponentName(...))`），**只对已放置的规格构造 RemoteViews**（未放置的规格跳过，省 IPC）；
   - 对每个 id `updateAppWidget`。
2. **进度更新**（新增）：在 `ExternalPlaybackController.init` 的 `scope` 里收集 `playerManager.progress`：
   ```kotlin
   scope.launch {
       if (!MusicWidgetRenderer.hasAnyWidget(app)) return@launch   // 没放组件 ⇒ 不建收集器（§7.12，TV 零开销）
       app.playerManager.progress.collect {
           val playing = app.playerManager.isPlaying.value
           if (playing && isScreenInteractive(app)) requestWidgetProgressUpdate()
       }
   }
   ```
   `progressOnly` 让渲染器只更新 `S4x2` / `S4x4`（2×2 无进度字段，实现见附录 E.8）；`hasAnyWidget` 见附录 E.5。`isScreenInteractive` 用 `PowerManager.isInteractive`（API 20+，无需权限；minSdk 22 安全）。
   - 暂停 / 播完时 `isPlaying` 变 false，之后的 progress 不再触发；`togglePlay` 本身会触发一次全量更新把暂停图标刷下去。
3. **onUpdate / onAppWidgetOptionsChanged**：`BaseMusicWidgetProvider.onUpdate` 直接调用渲染器（不经过 800ms 节流—— 首次添加/系统恢复应当立即显示）；`onAppWidgetOptionsChanged` 只重渲染当前 id。
4. **节流器**：`WidgetUpdateThrottle` 现有实现（`@Synchronized`、最多一个在飞、完成后清位、并发 20 次合并为 1 次）继续使用；**不要**为进度另起第二个定时器（会绕过节流）。
5. **唤醒成本**：`updatePeriodMillis` 12h 且只在 `onUpdate` 里做渲染（不做网络等待）；播放中的实时更新依托前台 `PlaybackService`，不额外申请精确闹钟 / JobScheduler。

### 7.7 动作接线与 PendingIntent

- **动作常量不变**：`ACTION_TOGGLE_PLAY` 等 6 个继续由 `RemotePlaybackWidget` 定义并保留原名（`ExternalPlaybackController.handleExternalAction(action)` 现在就是按这些常量分派；外部路径引用它们）。三个 provider 的按钮共用这些常量，**不新增重复动作**。
- **PendingIntent 工厂**（抽到 `MusicWidgetRenderer.action(context, action)`）：
  ```kotlin
  val intent = Intent(context, size.providerClass).apply { this.action = action }  // 每个规格指向自己的 provider
  var flags = PendingIntent.FLAG_UPDATE_CURRENT
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
  PendingIntent.getBroadcast(context, action.hashCode(), intent, flags)
  ```
  注意：`Intent(context, ...)` 的组件必须是**当前规格的 provider class**（广播只会送到哪个 receiver 的组件名就调它的 `onReceive`；三个 provider 都继承基类且只做转发，所以可以用各自 class；若统一指向 `RemotePlaybackWidgetProvider`，则由它分发所有动作，但 2×2/4×4 的 `onReceive` 也会被调——设计为基类里的静态动作处理，谁收到都一样）。**实现时二选一写清楚**：推荐每个 provider 的 PendingIntent 指向自己的 class，基类 `onReceive` 走同一个 `handleWidgetAction(context, action)`。
  - `requestCode` 用 `action.hashCode()`（现有做法）；同 action 跨规格共用 requestCode 在各自不同 component 下是不同 PendingIntent，安全。
- **打开 App（A7/A8）**：`PendingIntent.getActivity`：
  ```kotlin
  Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
      putExtra(EXTRA_WIDGET_OPEN, "now_playing" /* or "queue" */)
  }
  ```
  `flags` 里的 `SINGLE_TOP` 让已在前台的 MainActivity 走 `onNewIntent`；`NEW_TASK` 是 `PendingIntent.getActivity` 的惯例。`MainActivity` 在 `onCreate` 和 `onNewIntent` 都读 `EXTRA_WIDGET_OPEN` 并消费（消费后清 extra，防止旋转后重复跳转）。`launchMode` 保持现状（不改成 singleInstance 之类，会影响现有返回栈）。
  - **现有源码里没有任何 intent-extra 导航入口**（`MainActivity` 无 `getIntent()` 调用）：这是本轮必须新增的接线，且要遵守 `MainActivity` 现有的五级 BACK 层级（`docs/conventions-adaptive-ui.md` §7 的 BACK 状态提升约定）。
  - 没有歌曲时目标页：`now_playing` 没有当前歌 → 落到首页（或 App 现有的「空播放页」）；`queue` 队列为空 → 队列空态页 / 首页。文案与实现细节在 M2 里跟 `NavigationViewModel` 对齐。
- **安全性**：receiver 全部 `exported="false"`；PendingIntent 用 `FLAG_IMMUTABLE`（API 23+；API 22 只 `FLAG_UPDATE_CURRENT`，沿用现有代码分支）；`requestCode` 固定；不接受外部包发来的动作（`exported=false` 已挡住，`WidgetSecurityGateTest` 现行断言保留）。
- **发送广播全为显式 Intent**（组件写死在 `Intent(context, XxxProvider::class.java)`），不注册隐式 action 过滤器。

### 7.8 冷启动与后台启动限制（风险）

- 现象：用户点小组件按钮时 App 进程可能不在（被清理/重启后没开过）。`onReceive` 广播会拉起 `NasMusicApp`（`Application.onCreate` 会做初始化），`PlayerManager` 可能拿到 `PlaybackService` 的 ExoPlayer 也可能没拿（服务未启动）。
- 设计：
  1. 优先走现有 `handleExternalAction`；如果 `PlayerManager` 有可用的 player（已存在会话），它就能直接 pause/next/prev。
  2. **播放（从暂停/停止起播）** 可能需要启动前台服务（`PlaybackService`）。Android 12+ 对「后台启动前台服务」有限制；小组件点击是否能作为豁免、以及各家 ROM 是否放行，**未验证**。
  3. 兜底（**不用 `startActivity` 从后台拉界面**）：`RemoteViews` 一个 View 只能挂一个 click PendingIntent，所以上面不能做「先试播放、不行再打开」。实现口径：① 按钮照旧挂动作广播；② `handleExternalAction` 里发现无可播会话（`player == null` 且起播需启动 `PlaybackService` 而 `ForegroundServiceStartNotAllowedException` 抛出）时，**捕获后发一条系统通知**（沿用现有通知渠道），内容「点按继续播放」+ `PendingIntent.getActivity` 打开正在播放页；③ 通知本身不受后台启动限制。小组件不依赖 `startActivity` 从后台拉起（Android 10+ 普遍禁止，小组件点击不等于应用在前台）。
- 这条**必须在 V5 真机核验**：小米手机（含 MIUI 省电限制）、ColorOS 各测「杀进程 → 桌面点播放 / 下一首 / 收藏」。核验前文档与实现都不宣称「能起播」。
- 不引入 `WorkManager` 常驻任务；不请求 `SCHEDULE_EXACT_ALARM` / `USE_EXACT_ALARM` 等权限；不申请新的 manifest 权限。

### 7.9 文案（新增，中英同步）

见附录 B。要点：模式按钮**不再有文字**（无需短名文案），图标映射与播放页 T1 一致（Repeat / RepeatOne / Shuffle），`contentDescription` 直接复用既有 `play_mode_sequential / repeat_one / repeat_all / shuffle`（顺序播放 / 单曲循环 / 列表循环 / 随机播放）；收藏 / 取消收藏的 `contentDescription` 复用既有 `cd_action_favorite` / `cd_action_unfavorite`；空态与错误态的新文案与现有 `widget_no_song` / `widget_idle` 区分；三个规格的 `widget_description` 各自写清（小组件可发现性与无障碍描述）。

### 7.10 测试与门禁

| 测试 | 动作 | 断言 |
|---|---|---|
| `WidgetStateTest` | 扩展 | 新增字段的纯函数用例：`progressPermille` 边界（0 / 50% / 满 / dur=0 / pos 越界）、`nextTitle`（单曲队列、循环取首、空队列 null）、`modeIconKey` 四个枚举（SEQUENTIAL / REPEAT_ALL 同 `repeat`，REPEAT_ONE、SHUFFLE 各归其位）、`isLoading/hasError/sleepTimerActive` 独立组合；保留现有 5 条（空态、长元数据原样、blank subtitle、部分 metadata、播放/收藏独立） |
| `WidgetUpdateThrottleTest` | 不改 | 仍保证 800ms 内并发只发 1 次 |
| `WidgetApi22Test` | 扩展 | Robolectric `sdk=22` 分别 inflate `widget_music_2x2 / widget_remote_4x2 / widget_music_4x4`；逐个断言**空态不隐藏 / 不 disable 按钮**（统一 `openIntent`）、文字占位与图标映射（idle → `ic_widget_play`）；`WidgetType.clampTitle` 在 6 / 12 字上限下的截断结果；**不出现崩溃**即视为 API 22 布局兼容底线 |
| `WidgetSecurityGateTest` | 扩展 | 三个 receiver 逐个断言：`exported=false`、只含 `APPWIDGET_UPDATE` 与 `android.appwidget.provider`、不含 `MY_PACKAGE_REPLACED` / 厂商 meta-data；PendingIntent flags 双路径保留；`onReceive` 仍走 `requestWidgetUpdate()`；三个 layout 均不含 `EditText` / `WebView` |
| `WidgetLayoutGateTest`（新） | 新增 | 解析三个 layout XML：根有 `@android:id/background` 且 `layout_width/height=match_parent`；含 `clipToOutline="true"`；不含固定 `android:layout_width="NNNdp"` 的根；按钮热区的最小尺寸常量 ≥44dp（可在 XML 里用 `@dimen/widget_touch_target` 统一）；`previewImage` 资源在 `res/drawable` 存在 |
| `WidgetSeriesGateTest`（新，纯资源） | 新增 | 三个 `*_info.xml` 的 `targetCellWidth/Height` × `minWidth/minHeight` 与 §5.1 表一致（防止日后只改一个忘记同步）；`resizeMode=none`；`updatePeriodMillis=43200000` |
| `WidgetIconConsistencyTest`（新，纯资源） | 新增 | 扫三个 layout + 15 个矢量 drawable：① 不再出现 `@android:drawable/ic_media_*` / `btn_star_big_*`；② 矢量 `android:fillColor` 只允许 `@color/widget_*`（禁字面色）；③ `ic_widget_favorite*` 是心形、`ic_widget_timer*` 是闹钟形（与 App 现状 `ic_lock_idle_alarm` 同族），且每个 drawable 在 §4.6 表里有一条对应源；④ `widget_*` 的 `pathData` 与表内基准路径逐字一致 |
| `WidgetCoverLoaderTest`（新） | 新增 | 目标边长映射（2×2→384 / 4×2→192 / 4×4→288）、LRU 容量、同一 `coverKey` 不重复解码（用 mock `ImageLoader` 或纯函数）；不依赖网络 |
| 现有 `WidgetStateTest` 的旧断言 | 保持 | 不要为了让新字段通过而改旧字段语义 |
| lint | 必须 | `lintDebug` 0 Error（新布局/资源 id 必须被 `setImageViewBitmap` 等实时引用；`RemoteViews` 只允许白名单控件的 lint 规则 `RemoteViewLayout` 要过） |

**验证命令**（沿用 AGENTS.md）：

```bash
JAVA_HOME="C:/Program Files/Android/Android Studio/jbr" \
  ./gradlew.bat testDebugUnitTest --no-daemon \
  -Pkotlin.compiler.execution.strategy=in-process \
  --tests "*Widget*"

JAVA_HOME="C:/Program Files/Android/Android Studio/jbr" \
  ./gradlew.bat lintDebug --no-daemon \
  -Pkotlin.compiler.execution.strategy=in-process
```

编译期门禁按项目惯例跑 `python scripts/kotlin_comment_balance.py`（改 Kotlin 后先跑）；不要为了布局改动去动 `FOCUSED`/`UiMode` 相关的测试（小组件不参与 Compose 的 UiMode 分支，也不受 `PHONE_UI_SCALE` 缩放）。

### 7.11 风险与未决项

| 风险 | 概率 | 影响 | 缓解 | 验证 |
|---|---|---|---|---|
| 冷启动点播放不能起播 / ROM 拦 FGS | 中 | 桌面主操作失效 | 失败 → 打开 App 兜底；不做只发广播的实现 | V5 真机 |
| ColorOS 5×6 下 4×2 被压缩 | 中 | 布局裁切 | 同时给 minWidth/Height（300×120）；真机看是否 4×2 占格正确；必要时对 ColorOS 降低 `minWidth` 到 280–300 之间调 | V2 真机 |
| 1Hz 进度更新的耗电 / launcher 压力 | 中 | 耗电、桌面卡顿 | 仅播放中且亮屏；只刷 4×2/4×4；第一档降级 5s，第二档缩位图 | 真机 `dumpsys gfxinfo` + 待机耗电粗测 |
| 小米小部件中心搜不到「安卓小部件」入口 | 低 | 可发现性差 | 引导图文写清路径；设置页「添加到桌面」加「搜索『安卓小部件』」字样 | V3 真机 |
| 字体 200% 下截断 | 中 | 审核/体验问题 | `fontScale` 上限 1.25× + 单行省略 + 真机逐档目视 | V7 真机 |
| 2×2 浅色封面上信息带对比不足 | 低 | 可读性 | 信息带用 `surface1` 94% 纯色（随主题）；文字 / 图标用对应主题的 textPrimary / textSecondary / primary；真机用纯白 / 纯黑封面试 | 真机目视 |
| 封面位图导致 `TransactionTooLargeException` | 低 | 组件更新失败 | 288px RGB_565（≤166KB）；单 id 更新；不一次更新多个大图 | 单测尺寸映射 + 真机 logcat |
| 老 4×2 卡片 id 改名后旧测试/逻辑引用 | 低 | 单测红 | 旧布局 id 统一替换；`WidgetApi22Test` 同步改；`WidgetState` 旧断言不动 | 单测 |

未决（需所有者拍板 / 真机后再定）：

1. **设置页的「添加到桌面」入口**放在哪个分区（通用 / 外观 / 关于）？本方案默认放「设置 → 通用」并给 4 个品牌路径；具体位置留 M3 时跟现有设置页结构对齐。
2. **是否需要在小组件内显示睡眠倒计时分钟数**？当前只显示「是否生效」的图标状态（避免 4×4 底部信息过载）；若用户要求数字，4×4 底部可加 15′/30′ 文本。
3. **其他品牌真机来源**：ColorOS / OriginOS / MagicOS 各至少 1 台（借用 / 云真机 / 所有者提供）。当前可用：小米 22081212C。

---

### 7.12 共用代码的影响面（电视端 / 手机遥控 / 老设备——必须同轮核查）

小组件只在手机桌面出现（TV launcher 不列 `home_screen` 组件），但它**依赖的文件是 TV 与手机共用的**。项目约定：共用代码改动必须同时核 TV 端（遥控器 / 非触控），不能只按手机验证。

| 改动 | 共用方 | 影响 | 必须做的回归 |
|---|---|---|---|
| `ExternalPlaybackController`（新增进度收集 / `requestWidgetUpdate(progressOnly)`） | TV 遥控、手机遥控、MediaSession 都走此类 | 新增的 1s `progress` 收集器在 TV 上也会跑 ⇒ 必须先 `hasAnyWidget()` 短路（无组件就不建流），否则给老电视白加一个常驻协程 | TV 遥控播放/暂停/切歌一轮；无额外日志刷屏与 CPU 变化 |
| `WidgetUpdateThrottle`（新增 `pendingProgress`） | 同上（由 EPC 持有） | 仍是「800ms 最多一发」；TV 上 `updater` 对空 ids 直接 return（现有行为） | 旧三条单测不改也必须绿 + 新增 progress 路径单测 |
| `RemotePlaybackWidgetProvider` 改继承 `BaseMusicWidgetProvider` | 手机遥控通知与 TV 共用 `handleExternalAction` | 动作常量、`requestCode` 口径与**组件名**都不变 ⇒ 已放卡片不失效、遥控链路不受影响 | 手机遥控页发一轮控制，确认小组件与通知栏同步 |
| `MainActivity` 新增 `onNewIntent` + extra 路由 | TV 启动入口 / leanback / 手机图标共用同一 Activity | `consumeWidgetOpenIntent` 第一步判空即 return；**不改 `launchMode`**（会动现有返回栈与五级 BACK 约定） | 电视开机进首页 + 遥控器 BACK 退出；手机冷/热启动各一次 |
| `util/ShortTitleForCapsule`（加 `maxChars` 重载） | TV 顶栏播放胶囊在用旧函数 | 默认值 6 不变 ⇒ TV 行为逐字不变（只新增重载） | 顶栏长歌名显示不变；单测补一条默认 6 字回归 |
| 老设备底线（minSdk 22 / ARMv7） | 全端 | 只用 `RemoteViews` 旧 API；`setTextViewTextSize` 有 API 31 门；`ImageDecoder` 分支有 SDK 判定；不新增依赖/权限/精确闹钟 | `WidgetApi22Test` 三布局；老电视装包后现有功能不劣化 |

⇒ 里程碑归属：M1 只新增 provider/资源，TV 零风险；M2 动了上表前五项 ⇒ **M2 出口条件包含本表四条回归全绿**。

---

## 八、实施步骤与落地计划

### 8.1 里程碑

> 人日为**预估**，用于排期不是承诺；不含等待真机/借用设备。

| 阶段 | 范围 | 交付物 | 验收标准 | 预估 |
|---|---|---|---|---|
| **M1 骨架 + 三规格静态呈现** | `WidgetSizeSpec`、`MusicWidgetRenderer`、`BaseMusicWidgetProvider`、2 个新 provider + 3 个 info XML；三个布局（按附录 D.5 直接落地）；manifest；圆角主题/颜色资源/图标矢量（附录 D）；`preview` 图；中英字符串；4×2 保留旧 provider | 三个小组件可在桌面添加；`WidgetApi22Test`（三布局）、`WidgetSecurityGateTest`（三 receiver）、`WidgetLayoutGateTest` / `WidgetSeriesGateTest` 通过 | 小米手机上三规格可添加、占格符合预期（V1 记录）；三布局 Robolectric sdk=22 可 inflate；lint 0 Error | 0.5–1 人日 |
| **M2 数据联动** | `WidgetState` 扩展与纯函数（附录 E.2）、`WidgetCoverLoader`（E.3）、进度节流（E.8）、`MusicWidgetRenderer` 全量渲染（E.5）、`ShortTitleForCapsule` 重载（§4.3）、整卡与队列打开路由（MainActivity extra，E.7） | 三规格在播放/暂停/切歌/收藏/模式/定时下全联动；点卡片落到正在播放页 / 队列页 | 单测（WidgetState + CoverLoader + Throttle）通过；手工操作清单（§9.1）全绿；**§7.12 的共用代码四条回归全绿**；冷启动场景有通知兜底 | 1–1.5 人日 |
| **M3 品牌适配 + 真机 + 版本号 + 文档收口** | 品牌路径文案（设置页）、字体上限钳制、无障碍 contentDescription；真机矩阵（V1–V10）记录；**升版本号 `2.40.4 → 2.40.5`、`versionCode 244 → 245`（§8.5）**；更新 `CHANGELOG.md`、`README.md`（如需要）、`docs/technical-overview.md` §10.N、`docs/archive/README.md`（若需要）；同步私有分支 & `check_doc_parity` | 真机核验记录（只写观察到的，未观察记「待验证」）；版本号已升；文档收口 | 真机矩阵每条有状态与实测值；`versionName`/`versionCode` 已改；门禁全绿；docs 两分支零差异 | 1–1.5 人日 + 真机等待 |

### 8.2 顺序与依赖

1. M1 先合并（可独立编译、可独立回滚）：三个 provider 只是「静态卡片」，即便 M1 与 M2 之间有间隔也不会影响现有 4×2 的动作。
2. M2 在 M1 之上接线；**动作路径先复用现有 `ExternalPlaybackController.handleExternalAction`**，只新增「整卡 / 队列 → MainActivity」路由与进度收集。
3. M3 真机反馈可能回改布局/常量（只改资源与 `WidgetSizeSpec`/`WidgetState` 常量，不改协议）；文档同步。
4. 每完成一个阶段：本地提交（Conventional Commits + 中文描述，如 `feat(widget): 新增 2×2 与 4×4 桌面小组件`），不 push；需要推送时另行确认；私有分支按既有流程同步 docs（`check_doc_parity.py` 跑到 0 差异）。

### 8.3 改动文件清单（实施时勾）

- [ ] `app/src/main/java/com/nasmusic/tv/appwidget/WidgetSizeSpec.kt`（新）
- [ ] `app/src/main/java/com/nasmusic/tv/appwidget/MusicWidgetRenderer.kt`（新）
- [ ] `app/src/main/java/com/nasmusic/tv/appwidget/BaseMusicWidgetProvider.kt`（新）
- [ ] `app/src/main/java/com/nasmusic/tv/appwidget/MusicWidget2x2Provider.kt`（新）
- [ ] `app/src/main/java/com/nasmusic/tv/appwidget/MusicWidget4x4Provider.kt`（新）
- [ ] `app/src/main/java/com/nasmusic/tv/appwidget/WidgetCoverLoader.kt`（新）
- [ ] `app/src/main/java/com/nasmusic/tv/appwidget/WidgetState.kt`（改）
- [ ] `app/src/main/java/com/nasmusic/tv/appwidget/RemotePlaybackWidget.kt`（改）
- [ ] `app/src/main/java/com/nasmusic/tv/appwidget/RemotePlaybackWidgetProvider.kt`（改，保留组件名）
- [ ] `app/src/main/java/com/nasmusic/tv/player/ExternalPlaybackController.kt`（改）
- [ ] `app/src/main/java/com/nasmusic/tv/appwidget/WidgetIntents.kt`（新）
- [ ] `app/src/main/java/com/nasmusic/tv/ui/MainActivity.kt`（+ 现有 `NavigationViewModel`，`onNewIntent` + `consumeWidgetOpenIntent`）
- [ ] `app/src/main/res/layout/widget_music_2x2.xml`、`widget_remote_4x2.xml`、`widget_music_4x4.xml`（完整 XML 附录 D.5）
- [ ] `app/src/main/res/xml/{music_widget_2x2_info,remote_playback_widget_info,music_widget_4x4_info}.xml`
- [ ] `app/src/main/res/values/dimens_widget.xml`、`values-v31/dimens_widget.xml`、`res/drawable/{app_widget_background,bg_widget_cover}.xml`（半径走 dimen 分层，不走 attrs/styles 主题 —— 原因见 §7.3）
- [ ] `app/src/main/res/values/colors_widget.xml`、`values-night/colors_widget.xml`
- [ ] `app/src/main/res/drawable/widget_preview_{2x2,4x2,4x4}.png`（+ `drawable-night/`）
- [ ] `app/src/main/res/drawable/ic_widget_{play,pause,prev,next,heart,heart_on,heart_media,heart_media_on,repeat,repeat_one,shuffle,timer,timer_on,queue,note}.xml`
- [ ] `app/src/main/res/values/strings.xml`、`values-en/strings.xml`（附录 B；`widget_error` 只加 key，v1 不接入渲染）
- [ ] `app/src/main/java/com/nasmusic/tv/util/ShortTitleForCapsule.kt`（加 `maxChars` 重载，默认值 6 不变）
- [ ] `app/src/main/java/com/nasmusic/tv/appwidget/WidgetType.kt`（新：字号 / 截断 / 短高降级，附录 E.10）
- [ ] `app/src/main/AndroidManifest.xml`（三 receiver）
- [ ] `app/src/test/java/com/nasmusic/tv/appwidget/*`（扩展 + 新增 3 个门禁）
- [ ] `app/build.gradle.kts`：`versionName "2.40.4" → "2.40.5"`、`versionCode 244 → 245` + 版本注释一行
- [ ] `CHANGELOG.md`：顶部新增 `## [v2.40.5] - <日期>` 的 `### Added`
- [ ] `docs/technical-overview.md` §10.N、`README.md`（如需要）、`docs/archive/phone-widget-plan.md`（本文件状态改「已实施」时）
- [ ] 私有分支同步：`git -C ../.wt-e51-merge checkout` 同轮覆盖 docs，并跑 `python scripts/check_doc_parity.py` 到 0 差异

### 8.4 构建与验证

```bash
# 编译（Windows 本机必须带 --no-daemon + Kotlin in-process）
JAVA_HOME="C:/Program Files/Android/Android Studio/jbr" \
  ./gradlew.bat :app:compileDebugKotlin --no-daemon \
  -Pkotlin.compiler.execution.strategy=in-process

# 单测（小组件相关）
JAVA_HOME="C:/Program Files/Android/Android Studio/jbr" \
  ./gradlew.bat testDebugUnitTest --no-daemon \
  -Pkotlin.compiler.execution.strategy=in-process --tests "*Widget*"

# lint（0 Error 才允许提交）
JAVA_HOME="C:/Program Files/Android/Android Studio/jbr" \
  ./gradlew.bat lintDebug --no-daemon \
  -Pkotlin.compiler.execution.strategy=in-process
```

- 真机安装按所有者既有口径：release 包由所有者在外层终端自行编译；装包命令只给可粘贴的 gradle / adb 命令，不复制、不备份 APK。小米手机有 `INSTALL_FAILED_USER_RESTRICTED` 拦截，需所有者本人解锁一次。
- 电视不涉及本方案（手机桌面小组件）。

### 8.5 版本号提升（必做）、发版与回滚

- **本轮是新增功能 → 必须升版本号**（不是修复，不适用「小修改并入当前版本」）。落地合并时一起改两处（`app/build.gradle.kts:282-283`）：

| 项 | 当前（基线） | 目标 |
|---|---|---|
| `versionCode` | `244` | **`245`** |
| `versionName` | `"2.40.4"` | **`"2.40.5"`** |

- `app/build.gradle.kts` 的版本注释块追加一行：`// ⭐ v2.40.5：手机桌面小组件三规格（2×2 / 4×2 / 4×4，方案 docs/archive/phone-widget-plan.md）。`
- `CHANGELOG.md` 在顶部新增一节 `## [v2.40.5] - <实施日期>`，`### Added` 写一条「新增手机桌面小组件（2×2 / 4×2 / 4×4）：…」；只写做了什么，不写根因 / 行号（按 AGENTS.md 的 CHANGELOG 口径），不动历史版本节；**不写「版本号变更」行**。
- `README.md`：若确实属于用户可见功能，在功能列表加一行（仅用户语言）。
- `docs/technical-overview.md` §10.N：记实施事实（文件、验证结果、未验证项），验证前不写「已验证」。
- **收口判断**：落地提交里 `versionName` / `versionCode` 与小组件代码同一次提交；若只有代码没升号，视为未完成。本方案文档轮次本身不改 `app/build.gradle.kts`（原型顶栏已标「目标版本 v2.40.5」）。
- **文档收口**：`docs/archive/phone-widget-plan.md` 头部状态从「未实施」改为「已实施（日期 / 版本 / commit）」；`docs/archive/phone-widgets/index.html` 保留为原始交互原型（后续交互改了同步改原型）。
- **docs 两分支**：本文件与 `docs/archive/phone-widgets/` 在 `main` 与 `feat/e51-private` 必须逐字节一致，落完跑：
  ```bash
  python scripts/check_doc_parity.py   # 期望退出码 0
  ```
- **回滚**：M1 只新增两个 provider（老 4×2 组件名不变）；若出问题，可以只移除新增的两个 receiver + 还原 4×2 布局，不影响已放置的 4×2 卡片；M2 的 `ExternalPlaybackController` 改动可单独回退而不动 provider 注册。回滚不降回版本号（发布过的版本号不回退）。

---

## 九、验收清单

### 9.1 功能验收（最终版手工清单）

- [ ] 桌面可看到 3 个「NASMusicTV」小组件（2×2 / 4×2 / 4×4），2×2 与 4×4 不抢 4×2 的位置；添加后名称/图标正确。
- [ ] 播放中：主键显示暂停；下一首/上一首切换歌、封面、歌名、收藏、进度同步；模式点击顺序为 顺序→单曲→循环→随机；定时点击开启/取消且图标亮灭。
- [ ] 已暂停：主键显示播放；进度停止；点主键恢复。
- [ ] 未播放（清队列后 / 冷启动）：三规格显示占位封面与文案；所有按钮**仍在位且可点**（不隐藏、不 disable）→ 都打开 App（无一个「点了没反应」）；4×4 下一首显示「—」；2×2 上不会出现只有 24dp 的封面碎片（否则说明 `coverCompact` 阈值需要调，记 U5）。
- [ ] 播放失败（断网 / 取链失败）：小组件**不长期挂错误文案**（v1 不渲染错误态）；自动跳下一首后信息跟着变；断网冻结期间副标题显示「正在加载…」（§5.6 / P11）。
- [ ] 点整卡（按钮外）：打开 App 正在播放页；IDLE 时打开首页或空态；4×4 队列按钮打开队列页；返回后小组件仍同步。
- [ ] 进度：播放中每秒动，暂停/息屏不再动；切歌从 0 开始；时间格式 `m:ss`。
- [ ] 收藏：点击即时变心形；NAS 断开时点收藏 → 回滚（心形复原）；重新连上后正常。
- [ ] 4×4 下一首预告与队列一致；队列只有 1 首时显示「—」。
- [ ] 深浅切换、系统字体 200%、4×6 / 5×6 网格切换后不裁切、不重叠。
- [ ] 图标一致性：三规格用到的每个图标都能在 §4.6 表上找到 App 源（PlayArrow / Pause / SkipPrevious / SkipNext / Favorite / FavoriteBorder / Repeat / RepeatOne / Shuffle / QueueMusic / MusicNote / Alarm 闹钟）；没有星形、自定义图标；源矢量 `fillColor` 全部是 `@color/widget_*` 资源。
- [ ] 版本号：`app/build.gradle.kts` 的 `versionName = "2.40.5"`、`versionCode = 245`；`CHANGELOG.md` 顶部有 `## [v2.40.5] - <日期>` 的 `### Added` 且无「版本号变更」行。

### 9.2 真机矩阵（**状态全部待真机验证**）

| 场景 | 小米 HyperOS | ColorOS | OriginOS | MagicOS | 原生 / 其他 |
|---|---|---|---|---|---|
| 三规格可添加、占格正确 | 待验证 | 待验证 | 待验证 | 待验证 | 待验证 |
| 4×6 / 5×6 布局不裁切 | 待验证 | 待验证 | 待验证 | 待验证 | 待验证 |
| 深浅色静态切换 | 待验证 | 待验证 | 待验证 | 待验证 | 待验证 |
| 冷启动点按钮（播放 / 切歌 / 收藏） | 待验证 | 待验证 | 待验证 | 待验证 | 待验证 |
| 进度 1Hz 的耗电 / 卡顿 | 待验证 | 待验证 | 待验证 | 待验证 | 待验证 |
| 强制停止后置灰 / 恢复 | 待验证 | 待验证 | 待验证 | 待验证 | 待验证 |
| 字体 200% | 待验证 | 待验证 | 待验证 | 待验证 | 待验证 |

> 记录口径：每条写「实测现象 + 设备型号/系统版本/桌面版本」；没观察到的问题写「未观察到，待进一步观察」，不写成「通过」。

### 9.3 无障碍 / 大字体 / 明暗

- [ ] 三规格 5 种状态（IDLE / PLAYING / PAUSED / LOADING / ERROR）逐档检查：单行省略、不换行、不溢出。
- [ ] 系统字体 200%：无隐藏文字、无被裁断的按钮标签。
- [ ] TalkBack：每个按钮单独播报且文案有意义；整卡播报包含歌名与歌手。
- [ ] 颜色对比：正文 ≥4.5:1（§6.7 估算值）；2×2 信息带用纯白 / 纯深封面试一次。
- [ ] 系统深色 / 浅色切换不重启 App 即可换色（静态资源）。
- [ ] 扁平化风格自检（对应 FINAL-SPEC §2.7 / E70）：三规格所有控件透明无底色/无边框（主播放键无实底圆）；卡片无阴影/发光/渐变；封面 1px hairline + 8dp 圆角；收藏为心形、模式为 Repeat/RepeatOne/Shuffle 图标；图标 20/24dp；禁用 40%；按压不缩放。

### 9.4 性能 / 耗电 / 包体

- [ ] 进度刷新只在播放中且亮屏时发生；息屏 5 分钟无 RemoteViews 更新（logcat / `dumpsys` 粗验）。
- [ ] 封面只在换歌时解码；进度更新不新增解码（单测/日志计数）。
- [ ] 4×4 封面位图 ≤288px / `RGB_565`；无 `TransactionTooLargeException`（logcat）。
- [ ] 包体增量：新资源（图标/预览 PNG）与代码预计 < 0.5 MiB（以实际构建为准，M3 记录）。
- [ ] 三个 provider 的 `updateAll` 只对已放置的规格调用 `updateAppWidget`。

### 9.5 待验证事项登记

| 编号 | 事项 | 归属 | 状态 |
|---|---|---|---|
| V1–V10 | 见 §2.5 | 真机（小米 / ColorOS / OriginOS / MagicOS / 原生） | 待真机验证 |
| U1 | 设置页「添加到桌面」入口的具体分区与文案 | 所有者拍板 / M3 | 未决 |
| U2 | 小组件是否显示睡眠倒计时分钟 | 所有者拍板 | 未决 |
| U3 | 其他品牌真机来源 | 所有者提供 / 借用 / 云真机 | 未决 |
| U4 | 冷启动放歌的 FGS 行为（V5 失败时是否只走打开 App 兜底） | 真机后定 | 待真机验证 |
| U5 | 2×2 各家实际卡片高度（决定 `coverCompact` 是否命中）；现规：`maxHeight < 130dp` 自动隐藏封面区（§5.3 / D.5 / E.5） | 真机 V1 后定阈值 | 待真机验证 |
| U6 | 是否真的要小组件**错误态**：需先改 `PlayerManager`（新增 `errorSongId` 或在成功起播处调现有 `clearError()`）；v1 不做（P11 / §5.6） | 所有者拍板 | 未决 |
| U7 | 小组件歌名截断字数：现规沿用顶栏胶囊裁决的 6 字用于 2×2，4×2 / 4×4 外推到 12 字（§4.3）；若要三规格统一 6 字请裁决 | 所有者拍板 | 未决 |
| U8 | 共用代码（`ExternalPlaybackController` / `WidgetUpdateThrottle` / `ShortTitleForCapsule` / `MainActivity`）改动后的**电视端与手机遥控回归**（§7.12） | 随 M2/M3 | 未决（必须做） |

---

## 十、原型说明（`docs/archive/phone-widgets/index.html`）

- **怎么打开**：浏览器直接双击 / `file://` 打开，纯静态单文件，无外链、无 CDN、无字体/图片外部资源。
- **能做什么**：
  1. 「规格」切 同屏 / 2×2 / 4×2 / 4×4 — 看三种布局在 4 列桌面网格上的占用与相对比例；
  2. 「播放状态」切 播放中 / 已暂停 / 未播放 — 看主键图标、进度、空态占位与按钮降级；
  3. 「系统主题」切 深色 / 浅色 — 看静态资源两套配色；
  4. 「桌面品牌」切 原生 Android / 小米 HyperOS / 荣耀 MagicOS / vivo OriginOS / OPPO ColorOS — 近似演示圆角与添加入口文案差异（**格内比例与半径是示意，不做规范依据**，一律以 §2.6 来源和真机实测为准）；
  5. 「显示点击热区」叠加虚线框 + 尺寸标签（`data-hz`），对照 §6.2 表；
  5b. 「2×2 按短高降级（<150dp）」开关演示 §5.3 的 `coverCompact` 降级（封面区整块消失、信息带顶到底；原型演示阈值 150dp，实现阈值 130dp 见 §10.481）；
  6. 按钮交互真实生效：播放/暂停、上一首/下一首、收藏、模式、定时、队列；点卡片（按钮外）打开 App 的「正在播放」/「队列」示意覆盖层（带「← 桌面」返回）。
  7. 「未播放」状态下三个规格的按钮**全部保留在原位**（透明 40%），点任意一个都演示「打开 App」——与 §5.6 / §6.2 的 IDLE 规则一致。
  7. 顶栏「规格与热区」「品牌差异」两个分区把 §5 规格与 §2 调研表做成了可读版本。
- **交互边界**：原型是设计示意，不模拟真实 Launcher 的拖动/长按/移除；不模拟系统状态栏下拉；网格比例用 4 列 × 约 73dp 格（手机 360px 宽）近似；封面用 CSS 渐变模拟专辑图（无外部素材）。
- **原型与实现的对应**：原型里的每个 `data-act` 对应 §6.1 的 A1–A8；每个 `data-hz` 对应 §6.2 的尺寸；`operations matrix` 对应 §5.2；空态映射规则与 §5.6 一致。
- **风格口径**：原型的小组件 UI 按 v2.40 扁平化 FINAL-SPEC §2.7 / E70 制作 —— 按钮透明无底无框、主操作主色图标（无实底圆）、容器 `surface1 + 1px hairline`、无阴影/无渐变、收藏心形 ♡/♥、模式 Repeat / RepeatOne / Shuffle 图标、图标 20/24dp；原型里控件按 150ms 透明度过渡演示按压，不用缩放；封面渐变仅用于模拟专辑封面图。

---

## 附录 A · 与现有 4×2 的差异对照

| 维度 | 现有（2026-12-22 前） | 本方案 |
|---|---|---|
| 规格 | 4×2 一种 | 2×2 / 4×2 / 4×4 |
| 背景 / 主题 | 纯黑；无浅色 | 深/浅两套静态资源 + 圆角系统 dimen + 根 `@android:id/background` |
| 封面 | 无 | 2×2 上部封面区（`maxHeight<130dp` 自动 GONE）/ 4×2 56dp / 4×4 112dp；预解码缓存 |
| 标题/副标题 | 有；副标题 = 歌手 · 专辑 | 同，且 4×2 歌名 17sp（Body）、显示规则一致 |
| 进度 | 无 | 4×2 4dp 细条；4×4 细条 + 已播/总时长；仅播放中亮屏刷新 |
| 上一首 | 有 | 4×2、4×4 有；2×2 无 |
| 收藏 | 有（底部行） | 三规格均有；4×2/4×4 移到信息区右上 |
| 模式 | 有，文字长名（顺序播放…） | 4×2/4×4；图标（Repeat / RepeatOne / Shuffle），无文字，无障碍播报完整模式名；2×2 无 |
| 定时 | 有 | 4×2/4×4；图标 + 生效主色；2×2 无 |
| 队列 / 下一首预告 | 无 | 仅 4×4 |
| 打开 App | 无（整卡无点击） | 整卡 + 4×4 队列入口；IDLE 所有控件 → 打开 App |
| resizeMode | horizontal \| vertical | none |
| updatePeriodMillis | 30 分钟 | 12 小时（vivo 要求 ≥12h；实时靠事件） |
| 布局 id | `widget_title` 等 | 全新 `widget22_* / widget42_* / widget44_*`（老卡片由整份 RemoteViews 替换，无需迁移） |
| Provider | `RemotePlaybackWidgetProvider` 一个 | 三个，其中 `RemotePlaybackWidgetProvider` **仍是 4×2 入口**（老卡片不失效） |

---

## 附录 B · 新增文案清单（中 / 英，落地时同步 `values/strings.xml` 与 `values-en/strings.xml`）

| key | 中文 | 英文（参考） |
|---|---|---|
| `widget_2x2_description` | 2×2 封面卡：当前播放封面、歌名，支持播放/暂停、下一首、收藏 | 2x2 card: now-playing artwork with play/pause, next, favorite |
| `widget_4x2_description` | 4×2 遥控卡：当前歌曲、进度与播放控制 | 4x2 remote card: current track, progress and playback controls |
| `widget_4x4_description` | 4×4 播放卡：大封面、进度时间、完整控制与播放队列 | 4x4 card: large artwork, progress time, full controls and queue |
| `widget_2x2_label` | NASMusicTV · 封面 | NASMusicTV · Artwork |
| `widget_4x2_label` | NASMusicTV · 遥控 | NASMusicTV · Remote |
| `widget_4x4_label` | NASMusicTV · 播放 | NASMusicTV · Player |
| `widget_loading` | 正在加载… | Loading… |
| `widget_error` | 播放失败 · 轻触打开 App 重试 | Playback failed · Tap to open app and retry |
| `widget_idle_title` | 还没有在播放的歌 | Nothing is playing |
| `widget_idle_subtitle` | 打开 NASMusicTV 选一首歌吧 | Open NASMusicTV and pick a song |
| `widget_no_next` | — | — |
| `widget_next_up` | 下一首：%1$s | Next up: %1$s |
| `widget_open_playing` | 打开 NASMusicTV 正在播放 | Open NASMusicTV now playing |
| `widget_cd_open_now` | 打开 NASMusicTV 正在播放：%1$s – %2$s | Open NASMusicTV now playing: %1$s – %2$s |
| `widget_open_queue` | 打开播放队列 | Open play queue |
| `widget_cd_play` | 播放 | Play |
| `widget_cd_pause` | 暂停 | Pause |
| `widget_cd_prev` | 上一首 | Previous |
| `widget_cd_next` | 下一首 | Next |
| `widget_sleep_on` | 定时关闭已开启（点按取消） | Sleep timer on (tap to cancel) |
| `widget_sleep_off` | 定时关闭（点按开启 15 分钟） | Sleep timer (tap to start 15 min) |
| `widget_add_guide_title` | 添加到桌面 | Add to home screen |
| `widget_add_guide_body` | 长按桌面空白处 → 小部件 / 小组件 → NASMusicTV；小米手机请在「小部件中心 → 搜索 → 安卓小部件」中查找；vivo 在「插件」中，荣耀在「经典小工具」中 | Long-press home → Widgets → NASMusicTV; on Xiaomi find it under Widgets center → Search → Android widgets; on vivo under Plugins; on Honor under Classic widgets |

> ⚠️ 表格顺序即建议的 `strings.xml` 顺序；`widget_error` 是 **v1 预留 key，不接入渲染**（原因见 P11 / §5.6 / U6）——先把中英加好，渲染层不引用，日后接错误态不用再改一轮资源。

（现有 `widget_no_song` / `widget_description` / `widget_idle` 保留但改为兼容旧占位语义，不删除；`widget_description` 拆成三条规格描述。**不新增模式短名 key**：模式按钮无文字，`contentDescription` 复用既有 `play_mode_sequential` / `play_mode_repeat_one` / `play_mode_repeat_all` / `play_mode_shuffle`；收藏的 `contentDescription` 复用既有 `cd_action_favorite` / `cd_action_unfavorite`。）

---

## 附录 C · 文档维护

- 本文件与 `docs/archive/phone-widgets/index.html` 配对（方案 ↔ 原型）；改动交互或布局时必须同步改两处，改完跑 `python scripts/check_doc_parity.py` 到 0 差异（私有分支同轮覆盖）。
- 实施完成后把本文件的状态行从「设计定稿，未实施」改为「已实施（日期 / 版本 / commit）」，并把 §9.5 的待验证项逐条填入观察结果；没验证的保持「待真机验证」，不写成「通过」。
- 新增/删除操作时同步更新 §5.2 操作矩阵、§6.1 动作表、§6.2 热区表、原型里的操作矩阵与按钮。

---

## 附录 D · 可直接落地的资源（颜色 / 矢量 / 布局 / 清单）

> 本附录与 §4.6、§5.3–5.5、§7.3 一一对应；可直接拷贝到 `app/src/main/res/`。文件命名与 §7.1 / §8.3 的文件清单一致。

### D.1 颜色资源（静态深浅切换，供所有 drawable / layout 引用）

> ⚠️ **目录约定按平台惯例：`values/` = 浅色（默认兜底），`values-night/` = 深色。** Android 的 `night` 限定符就是深色模式；反过来写会造成「深色系统拿到白底」。App 的 Compose 主题以深色为基线，但小组件走资源选择器，方必须按平台约定。两边 **key 必须逐一对齐**。

`res/values/colors_widget.xml`（浅色兜底）

```xml
<resources>
    <color name="widget_surface1">#FFFFFF</color>
    <color name="widget_surface2">#E7ECF3</color>
    <color name="widget_hairline">#AAB9CC</color>
    <color name="widget_text_primary">#0F172A</color>
    <color name="widget_text_secondary">#475569</color>
    <color name="widget_primary">#0F766E</color>
    <!-- 94% alpha（0xF0）：2×2 信息带 -->
    <color name="widget_band">#F0FFFFFF</color>
    <!-- on-media 固定色（2×2 封面图上的收藏；不随主题） -->
    <color name="widget_on_media_icon">#E8EDF5</color>
    <color name="widget_primary_on_media">#2DD4BF</color>
</resources>
```

`res/values-night/colors_widget.xml`（深色）

```xml
<resources>
    <color name="widget_surface1">#162032</color>
    <color name="widget_surface2">#1E2D42</color>
    <color name="widget_hairline">#3A4F6B</color>
    <color name="widget_text_primary">#E8EDF5</color>
    <color name="widget_text_secondary">#8899B0</color>
    <color name="widget_primary">#2DD4BF</color>
    <color name="widget_band">#F0162032</color>
    <color name="widget_on_media_icon">#E8EDF5</color>
    <color name="widget_primary_on_media">#2DD4BF</color>
</resources>
```

### D.2 容器 / 封面底衬 drawable 与半径 dimen

`res/values/dimens_widget.xml` 与 `res/values-v31/dimens_widget.xml`（半径分层，不走 `?attr`，原因见 §7.3）

```xml
<!-- values/dimens_widget.xml -->
<resources>
    <dimen name="widget_radius">16dp</dimen>
    <dimen name="widget_inner_radius">8dp</dimen>
</resources>
```

```xml
<!-- values-v31/dimens_widget.xml -->
<resources>
    <dimen name="widget_radius">@android:dimen/system_app_widget_background_radius</dimen>
    <dimen name="widget_inner_radius">@android:dimen/system_app_widget_inner_radius</dimen>
</resources>
```

`res/drawable/app_widget_background.xml`（根背景；小米规范要求背景不透明）

```xml
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <corners android:radius="@dimen/widget_radius" />
    <solid android:color="@color/widget_surface1" />
</shape>
```

`res/drawable/bg_widget_cover.xml`（4×2 / 4×4 的封面框：1px hairline + `@dimen/widget_inner_radius`；外层 `clipToOutline=true` + `padding=1dp`；无封面时它同时充当占位底）

```xml
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <corners android:radius="@dimen/widget_inner_radius" />
    <solid android:color="@color/widget_surface2" />
    <stroke android:width="1dp" android:color="@color/widget_hairline" />
</shape>
```

> 占位不用 layer-list：`<item android:gravity>` 在 API 23 才支持（minSdk 22 不能靠它居中）。每个 layout 的封面区改放两个叠放的 ImageView：底层 `widgetXX_cover`（`centerCrop`，无图时 `GONE`）+ 居中占位 `widgetXX_cover_note`（`ic_widget_note`，`fitCenter`）——渲染器按有无 bitmap 切 visibility（附录 E.5）。

### D.3 矢量 drawable 清单（路径与 App 在用的 Material Icons Filled 一致）

统一模板（以 `ic_widget_play.xml` 为例；其余只换 `android:width/height`、`fillColor` 与 `pathData`）：

```xml
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp"
    android:viewportWidth="24" android:viewportHeight="24">
    <path android:fillColor="@color/widget_primary" android:pathData="M8 5v14l11-7z" />
</vector>
```

| 文件 | 尺寸 | `fillColor` | `pathData`（Material Icons Filled 24dp 原路径） |
|---|---|---|---|
| `ic_widget_play.xml` | 24dp | `@color/widget_primary` | `M8 5v14l11-7z` |
| `ic_widget_pause.xml` | 24dp | `@color/widget_primary` | `M6 19h4V5H6v14zm8-14v14h4V5h-4z` |
| `ic_widget_prev.xml` | 20dp | `@color/widget_text_secondary` | `M6 6h2v12H6zm3.5 6l8.5 6V6z` |
| `ic_widget_next.xml` | 20dp | `@color/widget_text_secondary` | `M6 18l8.5-6L6 6v12zM16 6v12h2V6h-2z` |
| `ic_widget_heart.xml`（FavoriteBorder） | 20dp | `@color/widget_text_secondary` | `M16.5 3c-1.74 0-3.41.81-4.5 2.09C10.91 3.81 9.24 3 7.5 3 4.42 3 2 5.42 2 8.5c0 3.78 3.4 6.86 8.55 11.54L12 21.35l1.45-1.32C18.6 15.36 22 12.28 22 8.5 22 5.42 19.58 3 16.5 3zm-4.4 15.55l-.1.1-.1-.1C7.14 14.24 4 11.39 4 8.5 4 6.5 5.5 5 7.5 5c1.54 0 3.04.99 3.57 2.36h1.87C13.46 5.99 14.96 5 16.5 5c2 0 3.5 1.5 3.5 3.5 0 2.89-3.14 5.74-7.9 10.05z` |
| `ic_widget_heart_on.xml`（Favorite） | 20dp | `@color/widget_primary` | `M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z` |
| `ic_widget_heart_media.xml` | 20dp | `@color/widget_on_media_icon` | 同 `ic_widget_heart.xml` |
| `ic_widget_heart_media_on.xml` | 20dp | `@color/widget_primary_on_media` | 同 `ic_widget_heart_on.xml` |
| `ic_widget_repeat.xml` | 20dp | `@color/widget_text_secondary` | `M7 7h10v3l4-4-4-4v3H5v6h2V7zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2v4z` |
| `ic_widget_repeat_one.xml` | 20dp | `@color/widget_text_secondary` | `M7 7h10v3l4-4-4-4v3H5v6h2V7zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2v4zm-4-2V9h-1l-2 1v1h1.5v4H13z` |
| `ic_widget_shuffle.xml` | 20dp | `@color/widget_text_secondary` | `M10.59 9.17L5.41 4 4 5.41l5.17 5.17 1.42-1.41zM14.5 4l2.04 2.04L4 18.59 5.41 20 17.96 7.46 20 9.5V4h-5.5zm.33 9.41l-1.41 1.41 3.13 3.13L14.5 20H20v-5.5l-2.04 2.04-3.13-3.13z` |
| `ic_widget_timer.xml`（Alarm 闹钟） | 20dp | `@color/widget_text_secondary` | `M22 5.72l-4.6-3.86-1.29 1.53 4.6 3.86L22 5.72zM7.88 3.39L6.6 1.86 2 5.71l1.29 1.53 4.59-3.85zM12.5 8v4.75l4.25 2.52.75-1.24-3.5-2.08V8h-1.5zM12 4a9 9 0 000 18 9 9 0 000-18zm0 16c-3.87 0-7-3.13-7-7s3.13-7 7-7 7 3.13 7 7-3.13 7-7 7z` |
| `ic_widget_timer_on.xml` | 20dp | `@color/widget_primary` | 同上 |
| `ic_widget_queue.xml`（QueueMusic） | 20dp | `@color/widget_text_secondary` | `M15 6H3v2h12V6zm0 4H3v2h12v-2zM3 16h8v-2H3v2zM17 6v8.18c-.31-.11-.65-.18-1-.18-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3V8h3V6h-5z` |
| `ic_widget_note.xml`（MusicNote，占位） | 24dp | `@color/widget_text_secondary`（`android:fillAlpha="0.5"`） | `M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z` |

- `pathData` 与 §4.6 的 App 源图标逐字一致（原型 `<symbol>` 同）。
- `fillColor` 全部是 `@color/widget_*` 资源引用（`values` / `values-night` 自动切）；**不改用代码里算的字面量颜色**。
- 不新增 `AndroidManifest` 权限、不引入第三方图标库；图标不从 GitHub / 网络下载。

### D.4 组件 ID 表（代码与测试的唯一 ID 口径）

| 规格 | 根 | 文本 | 图片 / 图标 / 进度 |
|---|---|---|---|
| 2×2 | `@android:id/background` | `widget22_title`、`widget22_subtitle` | `widget22_cover_area`（可整块 GONE 的容器）、`widget22_cover`、`widget22_cover_note`、`widget22_favorite`、`widget22_play`、`widget22_next` |
| 4×2 | 同上 | `widget42_title`、`widget42_subtitle` | `widget42_cover`、`widget42_cover_note`、`widget42_favorite`、`widget42_progress`、`widget42_mode`、`widget42_prev`、`widget42_play`、`widget42_next`、`widget42_sleep` |
| 4×4 | 同上 | `widget44_title`、`widget44_subtitle`、`widget44_time_cur`、`widget44_time_total`、`widget44_nextup` | `widget44_cover`、`widget44_cover_note`、`widget44_progress`、`widget44_favorite`、`widget44_prev`、`widget44_play`、`widget44_next`、`widget44_sleep`、`widget44_mode`、`widget44_queue` |

### D.5 三个 layout XML（可粘贴；只用 RemoteViews 白名单控件）

`res/layout/widget_music_2x2.xml`

```xml
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:id="@android:id/background"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:orientation="vertical"
    android:background="@drawable/app_widget_background"
    android:clipToOutline="true">

    <FrameLayout
        android:id="@+id/widget22_cover_area"
        android:layout_width="match_parent"
        android:layout_height="0dp"
        android:layout_weight="1"
        android:background="@color/widget_surface2">

        <ImageView
            android:id="@+id/widget22_cover"
            android:layout_width="match_parent"
            android:layout_height="match_parent"
            android:scaleType="centerCrop"
            android:visibility="gone"
            android:contentDescription="@null"
            android:importantForAccessibility="no" />

        <ImageView
            android:id="@+id/widget22_cover_note"
            android:layout_width="44dp"
            android:layout_height="44dp"
            android:layout_gravity="center"
            android:scaleType="fitCenter"
            android:src="@drawable/ic_widget_note"
            android:contentDescription="@null"
            android:importantForAccessibility="no" />

        <ImageButton
            android:id="@+id/widget22_favorite"
            android:layout_width="44dp"
            android:layout_height="44dp"
            android:layout_gravity="top|end"
            android:layout_margin="4dp"
            android:background="?android:attr/selectableItemBackgroundBorderless"
            android:scaleType="center"
            android:padding="0dp"
            android:src="@drawable/ic_widget_heart_media"
            android:contentDescription="@string/cd_action_favorite" />
    </FrameLayout>

    <LinearLayout
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:background="@color/widget_band"
        android:orientation="vertical"
        android:paddingLeft="10dp"
        android:paddingTop="2dp"
        android:paddingRight="6dp"
        android:paddingBottom="4dp">

        <TextView
            android:id="@+id/widget22_title"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:maxLines="1"
            android:ellipsize="end"
            android:textSize="14sp"
            android:textStyle="bold"
            android:textColor="@color/widget_text_primary"
            android:text="@string/widget_idle_title" />

        <TextView
            android:id="@+id/widget22_subtitle"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:layout_marginTop="2dp"
            android:maxLines="1"
            android:ellipsize="end"
            android:textSize="12sp"
            android:textColor="@color/widget_text_secondary"
            android:text="@string/widget_idle_subtitle" />

        <LinearLayout
            android:layout_width="match_parent"
            android:layout_height="56dp"
            android:orientation="horizontal"
            android:gravity="center">

            <ImageButton
                android:id="@+id/widget22_play"
                android:layout_width="56dp"
                android:layout_height="56dp"
                android:background="?android:attr/selectableItemBackgroundBorderless"
                android:scaleType="center"
                android:padding="0dp"
                android:src="@drawable/ic_widget_play"
                android:contentDescription="@string/miniplayer_cd_play" />

            <ImageButton
                android:id="@+id/widget22_next"
                android:layout_width="44dp"
                android:layout_height="44dp"
                android:layout_marginStart="4dp"
                android:background="?android:attr/selectableItemBackgroundBorderless"
                android:scaleType="center"
                android:padding="0dp"
                android:src="@drawable/ic_widget_next"
                android:contentDescription="@string/playback_next" />
        </LinearLayout>
    </LinearLayout>
</LinearLayout>
```

> 渲染规则：该 layout 本身不做百分比定位；`coverCompact=true`（附录 E.10 `WidgetMetrics`）时，渲染器把**封面区那个 FrameLayout 及其三个子 View** 一起 `setViewVisibility(GONE)`。⚠️ 该 FrameLayout 需要一个自己的 id（`@+id/widget22_cover_area`）才能被 GONE ⇒ 上面 XML 里请补上这个 id（与附录 D.4 的 ID 表一致）。信息带在封面消失后自然顶到底，不会出现碎片。

`res/layout/widget_remote_4x2.xml`（重做现有同名文件）

```xml
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:id="@android:id/background"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:orientation="vertical"
    android:background="@drawable/app_widget_background"
    android:clipToOutline="true"
    android:paddingLeft="10dp"
    android:paddingTop="9dp"
    android:paddingRight="10dp"
    android:paddingBottom="7dp">

    <LinearLayout
        android:layout_width="match_parent"
        android:layout_height="0dp"
        android:layout_weight="1"
        android:layout_marginBottom="5dp"
        android:orientation="horizontal"
        android:gravity="center_vertical">

        <FrameLayout
            android:layout_width="56dp"
            android:layout_height="match_parent"
            android:background="@drawable/bg_widget_cover"
            android:clipToOutline="true"
            android:padding="1dp">

            <ImageView
                android:id="@+id/widget42_cover"
                android:layout_width="match_parent"
                android:layout_height="match_parent"
                android:scaleType="centerCrop"
                android:visibility="gone"
                android:contentDescription="@null"
                android:importantForAccessibility="no" />

            <ImageView
                android:id="@+id/widget42_cover_note"
                android:layout_width="20dp"
                android:layout_height="20dp"
                android:layout_gravity="center"
                android:scaleType="fitCenter"
                android:src="@drawable/ic_widget_note"
                android:contentDescription="@null"
                android:importantForAccessibility="no" />
        </FrameLayout>

        <LinearLayout
            android:layout_width="0dp"
            android:layout_height="wrap_content"
            android:layout_weight="1"
            android:layout_marginStart="9dp"
            android:orientation="vertical">

            <TextView
                android:id="@+id/widget42_title"
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:maxLines="1"
                android:ellipsize="end"
                android:textSize="17sp"
                android:textStyle="bold"
                android:textColor="@color/widget_text_primary"
                android:text="@string/widget_idle_title" />

            <TextView
                android:id="@+id/widget42_subtitle"
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:layout_marginTop="2dp"
                android:maxLines="1"
                android:ellipsize="end"
                android:textSize="12sp"
                android:textColor="@color/widget_text_secondary"
                android:text="@string/widget_idle_subtitle" />
        </LinearLayout>

        <ImageButton
            android:id="@+id/widget42_favorite"
            android:layout_width="44dp"
            android:layout_height="44dp"
            android:background="?android:attr/selectableItemBackgroundBorderless"
            android:scaleType="center"
            android:padding="0dp"
            android:src="@drawable/ic_widget_heart"
            android:contentDescription="@string/cd_action_favorite" />
    </LinearLayout>

    <ProgressBar
        android:id="@+id/widget42_progress"
        style="?android:attr/progressBarStyleHorizontal"
        android:layout_width="match_parent"
        android:layout_height="4dp"
        android:layout_marginLeft="2dp"
        android:layout_marginRight="2dp"
        android:layout_marginBottom="5dp"
        android:max="1000"
        android:progress="0"
        android:progressTint="@color/widget_primary"
        android:progressBackgroundTint="@color/widget_hairline" />

    <LinearLayout
        android:layout_width="match_parent"
        android:layout_height="46dp"
        android:orientation="horizontal"
        android:gravity="center_vertical">

        <ImageButton
            android:id="@+id/widget42_mode"
            android:layout_width="0dp"
            android:layout_height="44dp"
            android:layout_weight="1"
            android:background="?android:attr/selectableItemBackgroundBorderless"
            android:scaleType="center"
            android:padding="0dp"
            android:src="@drawable/ic_widget_repeat"
            android:contentDescription="@string/play_mode_sequential" />

        <ImageButton
            android:id="@+id/widget42_prev"
            android:layout_width="0dp"
            android:layout_height="44dp"
            android:layout_weight="1"
            android:background="?android:attr/selectableItemBackgroundBorderless"
            android:scaleType="center"
            android:padding="0dp"
            android:src="@drawable/ic_widget_prev"
            android:contentDescription="@string/playback_previous" />

        <ImageButton
            android:id="@+id/widget42_play"
            android:layout_width="0dp"
            android:layout_height="44dp"
            android:layout_weight="1"
            android:background="?android:attr/selectableItemBackgroundBorderless"
            android:scaleType="center"
            android:padding="0dp"
            android:src="@drawable/ic_widget_play"
            android:contentDescription="@string/miniplayer_cd_play" />

        <ImageButton
            android:id="@+id/widget42_next"
            android:layout_width="0dp"
            android:layout_height="44dp"
            android:layout_weight="1"
            android:background="?android:attr/selectableItemBackgroundBorderless"
            android:scaleType="center"
            android:padding="0dp"
            android:src="@drawable/ic_widget_next"
            android:contentDescription="@string/playback_next" />

        <ImageButton
            android:id="@+id/widget42_sleep"
            android:layout_width="0dp"
            android:layout_height="44dp"
            android:layout_weight="1"
            android:background="?android:attr/selectableItemBackgroundBorderless"
            android:scaleType="center"
            android:padding="0dp"
            android:src="@drawable/ic_widget_timer"
            android:contentDescription="@string/notif_sleep_timer_start" />
    </LinearLayout>
</LinearLayout>
```

`res/layout/widget_music_4x4.xml`

```xml
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:id="@android:id/background"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:orientation="vertical"
    android:background="@drawable/app_widget_background"
    android:clipToOutline="true"
    android:paddingLeft="12dp"
    android:paddingTop="12dp"
    android:paddingRight="12dp"
    android:paddingBottom="9dp">

    <FrameLayout
        android:layout_width="match_parent"
        android:layout_height="0dp"
        android:layout_weight="1">

        <FrameLayout
            android:layout_width="112dp"
            android:layout_height="match_parent"
            android:layout_gravity="center"
            android:background="@drawable/bg_widget_cover"
            android:clipToOutline="true"
            android:padding="1dp">

            <ImageView
                android:id="@+id/widget44_cover"
                android:layout_width="match_parent"
                android:layout_height="match_parent"
                android:scaleType="centerCrop"
                android:visibility="gone"
                android:contentDescription="@null"
                android:importantForAccessibility="no" />

            <ImageView
                android:id="@+id/widget44_cover_note"
                android:layout_width="32dp"
                android:layout_height="32dp"
                android:layout_gravity="center"
                android:scaleType="fitCenter"
                android:src="@drawable/ic_widget_note"
                android:contentDescription="@null"
                android:importantForAccessibility="no" />
        </FrameLayout>
    </FrameLayout>

    <TextView
        android:id="@+id/widget44_title"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:layout_marginTop="4dp"
        android:gravity="center"
        android:maxLines="1"
        android:ellipsize="end"
        android:textSize="17sp"
        android:textStyle="bold"
        android:textColor="@color/widget_text_primary"
        android:text="@string/widget_idle_title" />

    <TextView
        android:id="@+id/widget44_subtitle"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:layout_marginTop="1dp"
        android:gravity="center"
        android:maxLines="1"
        android:ellipsize="end"
        android:textSize="12sp"
        android:textColor="@color/widget_text_secondary"
        android:text="@string/widget_idle_subtitle" />

    <ProgressBar
        android:id="@+id/widget44_progress"
        style="?android:attr/progressBarStyleHorizontal"
        android:layout_width="match_parent"
        android:layout_height="4dp"
        android:layout_marginLeft="2dp"
        android:layout_marginTop="6dp"
        android:layout_marginRight="2dp"
        android:max="1000"
        android:progress="0"
        android:progressTint="@color/widget_primary"
        android:progressBackgroundTint="@color/widget_hairline" />

    <LinearLayout
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:layout_marginTop="2dp"
        android:orientation="horizontal">

        <TextView
            android:id="@+id/widget44_time_cur"
            android:layout_width="0dp"
            android:layout_height="wrap_content"
            android:layout_weight="1"
            android:fontFeatureSettings="tnum"
            android:textSize="12sp"
            android:textColor="@color/widget_text_secondary"
            android:text="0:00" />

        <TextView
            android:id="@+id/widget44_time_total"
            android:layout_width="0dp"
            android:layout_height="wrap_content"
            android:layout_weight="1"
            android:gravity="end"
            android:fontFeatureSettings="tnum"
            android:textSize="12sp"
            android:textColor="@color/widget_text_secondary"
            android:text="0:00" />
    </LinearLayout>

    <LinearLayout
        android:layout_width="match_parent"
        android:layout_height="58dp"
        android:layout_marginTop="2dp"
        android:orientation="horizontal"
        android:gravity="center">

        <ImageButton
            android:id="@+id/widget44_favorite"
            android:layout_width="46dp"
            android:layout_height="44dp"
            android:background="?android:attr/selectableItemBackgroundBorderless"
            android:scaleType="center"
            android:padding="0dp"
            android:src="@drawable/ic_widget_heart"
            android:contentDescription="@string/cd_action_favorite" />

        <ImageButton
            android:id="@+id/widget44_prev"
            android:layout_width="46dp"
            android:layout_height="44dp"
            android:layout_marginStart="6dp"
            android:background="?android:attr/selectableItemBackgroundBorderless"
            android:scaleType="center"
            android:padding="0dp"
            android:src="@drawable/ic_widget_prev"
            android:contentDescription="@string/playback_previous" />

        <ImageButton
            android:id="@+id/widget44_play"
            android:layout_width="58dp"
            android:layout_height="58dp"
            android:layout_marginStart="6dp"
            android:background="?android:attr/selectableItemBackgroundBorderless"
            android:scaleType="center"
            android:padding="0dp"
            android:src="@drawable/ic_widget_play"
            android:contentDescription="@string/miniplayer_cd_play" />

        <ImageButton
            android:id="@+id/widget44_next"
            android:layout_width="46dp"
            android:layout_height="44dp"
            android:layout_marginStart="6dp"
            android:background="?android:attr/selectableItemBackgroundBorderless"
            android:scaleType="center"
            android:padding="0dp"
            android:src="@drawable/ic_widget_next"
            android:contentDescription="@string/playback_next" />

        <ImageButton
            android:id="@+id/widget44_sleep"
            android:layout_width="46dp"
            android:layout_height="44dp"
            android:layout_marginStart="6dp"
            android:background="?android:attr/selectableItemBackgroundBorderless"
            android:scaleType="center"
            android:padding="0dp"
            android:src="@drawable/ic_widget_timer"
            android:contentDescription="@string/notif_sleep_timer_start" />
    </LinearLayout>

    <LinearLayout
        android:layout_width="match_parent"
        android:layout_height="44dp"
        android:layout_marginTop="2dp"
        android:orientation="horizontal"
        android:gravity="center_vertical">

        <ImageButton
            android:id="@+id/widget44_mode"
            android:layout_width="44dp"
            android:layout_height="44dp"
            android:background="?android:attr/selectableItemBackgroundBorderless"
            android:scaleType="center"
            android:padding="0dp"
            android:src="@drawable/ic_widget_repeat"
            android:contentDescription="@string/play_mode_sequential" />

        <TextView
            android:id="@+id/widget44_nextup"
            android:layout_width="0dp"
            android:layout_height="match_parent"
            android:layout_weight="1"
            android:layout_marginLeft="4dp"
            android:layout_marginRight="4dp"
            android:gravity="center_vertical"
            android:maxLines="1"
            android:ellipsize="end"
            android:textSize="12sp"
            android:textColor="@color/widget_text_secondary"
            android:text="@string/widget_no_next" />

        <ImageButton
            android:id="@+id/widget44_queue"
            android:layout_width="44dp"
            android:layout_height="44dp"
            android:background="?android:attr/selectableItemBackgroundBorderless"
            android:scaleType="center"
            android:padding="0dp"
            android:src="@drawable/ic_widget_queue"
            android:contentDescription="@string/widget_open_queue" />
    </LinearLayout>
</LinearLayout>
```

> 说明：`?android:attr/progressBarStyleHorizontal`、`progressTint`（API 21+）、`selectableItemBackgroundBorderless`（API 21+）、`clipToOutline`（API 21+）、`fontFeatureSettings`（API 21+）均在 minSdk 22 以内；`marginStart` 需 API 17+。`textStyle="bold"` 是对 Compose `SemiBold` 的系统字体近似（不引自定义字体，避免包体）；如要求字重 600 完全一致，在 `values/styles.xml` 里用 `android:fontFamily="sans-serif-medium"` 再试机（待 V7 记录）。

### D.6 Manifest receiver（三个；`exported=false`、只 `APPWIDGET_UPDATE`、不加厂商 meta-data）

```xml
<receiver android:name=".appwidget.RemotePlaybackWidgetProvider" android:exported="false">
    <intent-filter>
        <action android:name="android.appwidget.action.APPWIDGET_UPDATE" />
    </intent-filter>
    <meta-data android:name="android.appwidget.provider" android:resource="@xml/remote_playback_widget_info" />
</receiver>

<receiver android:name=".appwidget.MusicWidget2x2Provider" android:exported="false">
    <intent-filter>
        <action android:name="android.appwidget.action.APPWIDGET_UPDATE" />
    </intent-filter>
    <meta-data android:name="android.appwidget.provider" android:resource="@xml/music_widget_2x2_info" />
</receiver>

<receiver android:name=".appwidget.MusicWidget4x4Provider" android:exported="false">
    <intent-filter>
        <action android:name="android.appwidget.action.APPWIDGET_UPDATE" />
    </intent-filter>
    <meta-data android:name="android.appwidget.provider" android:resource="@xml/music_widget_4x4_info" />
</receiver>
```

`res/xml/music_widget_2x2_info.xml` / `music_widget_4x4_info.xml` 按 §7.3 的模板只改：`description`、`initialLayout`、`previewLayout`、`previewImage`、`minWidth/minHeight`、`targetCellWidth/Height`（数值见 §5.1）。`remote_playback_widget_info.xml` 原地改属性（`minWidth 300dp`、`minHeight 120dp`、`resizeMode none`、`updatePeriodMillis 43200000`、`previewLayout` 仍指 `widget_remote_4x2`）。三个 info 都只写 `widgetCategory="home_screen"`：不申请锁屏、不写 `initialKeyguardLayout`、不加厂商 meta-data。

---

## 附录 E · Kotlin 实现骨架（可直接照着写）

> 包名 `com.nasmusic.tv.appwidget`；下面只给关键文件/关键函数。未列的回调（如 `onDeleted`）不需要额外处理。

### E.1 `WidgetSizeSpec.kt`

```kotlin
package com.nasmusic.tv.appwidget

import androidx.annotation.LayoutRes
import com.nasmusic.tv.R

/** 三种规格的唯一数据源：布局 / provider / 是否含进度 / 是否含下一首预告 / 封面目标边长。 */
enum class WidgetSize(
    @LayoutRes val layoutRes: Int,
    val providerClass: Class<out BaseMusicWidgetProvider>,
    val hasProgress: Boolean,
    val hasNextUp: Boolean,
    val coverPx: Int,
) {
    S2x2(R.layout.widget_music_2x2, MusicWidget2x2Provider::class.java, hasProgress = false, hasNextUp = false, coverPx = 384),
    S4x2(R.layout.widget_remote_4x2, RemotePlaybackWidgetProvider::class.java, hasProgress = true, hasNextUp = false, coverPx = 192),
    S4x4(R.layout.widget_music_4x4, MusicWidget4x4Provider::class.java, hasProgress = true, hasNextUp = true, coverPx = 288),
}
```

### E.2 `WidgetState.kt`（在现有文件上扩展，保持纯函数）

```kotlin
data class WidgetSnapshot(
    val title: String?,
    val subtitle: String?,
    val isPlaying: Boolean,
    val isFavorite: Boolean,
    val playMode: PlayMode,
    val hasQueue: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val isLoading: Boolean,
    val hasError: Boolean,
    val nextTitle: String?,
    val sleepTimerActive: Boolean,
    val coverKey: String?,
) {
    val isIdle: Boolean get() = title.isNullOrBlank()
}

object WidgetState {
    fun snapshot(
        song: Song?, isPlaying: Boolean, isFavorite: Boolean, playMode: PlayMode, hasQueue: Boolean,
        positionMs: Long, durationMs: Long, isLoading: Boolean, hasError: Boolean,
        nextTitle: String?, sleepTimerActive: Boolean, coverKey: String?,
    ): WidgetSnapshot = WidgetSnapshot(
        title = song?.title,
        subtitle = song?.let { listOfNotNull(it.artist, it.album).filter(String::isNotBlank).joinToString(" · ") }
            .takeIf { !it.isNullOrBlank() },
        isPlaying = isPlaying, isFavorite = isFavorite, playMode = playMode, hasQueue = hasQueue,
        positionMs = positionMs, durationMs = durationMs, isLoading = isLoading, hasError = hasError,
        nextTitle = nextTitle, sleepTimerActive = sleepTimerActive, coverKey = coverKey,
    )

    /** 0..1000；dur<=0 返回 0；pos 越界钳制 */
    fun progressPermille(posMs: Long, durMs: Long): Int =
        if (durMs <= 0L) 0 else ((posMs.coerceIn(0L, durMs) * 1000L) / durMs).toInt()

    /** 单曲/空队列返回 null（4×4 显示「下一首：—」） */
    fun nextTitle(queue: List<Song>, currentIndex: Int): String? =
        if (queue.size <= 1) null else queue[(currentIndex + 1) % queue.size].title

    /** 与播放页 T1 一致：SEQUENTIAL/REPEAT_ALL -> repeat，REPEAT_ONE -> repeat_one，SHUFFLE -> shuffle */
    fun modeIconKey(playMode: PlayMode): String = when (playMode) {
        PlayMode.SHUFFLE -> "shuffle"
        PlayMode.REPEAT_ONE -> "repeat_one"
        else -> "repeat"
    }

    fun formatTime(ms: Long): String {
        val s = (ms.coerceAtLeast(0L) / 1000L).toInt()
        return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
    }

    fun coverKey(song: Song): String = song.id + "|" + (song.coverUrl ?: "")
}
```

> 原有「长元数据原样保留、交给 TextView 省略」「blank artist/album → null subtitle」语义保留；`WidgetStateTest` 的旧 5 条不动。

> `isIdle` 用 `isNullOrBlank()` 而不是 `== null`（标题为空串的本地元数据也应进空态，避免卡片一片空白）。截断**不在这里做**：`title / subtitle / nextTitle` 输出原文，截断在渲染层走 `WidgetType.clampTitle()`（附录 E.10，复用 `ShortTitleForCapsule`），保持 `WidgetStateTest` 旧断言不破。

### E.3 `WidgetCoverLoader.kt`

```kotlin
object WidgetCoverLoader {
    private const val MAX_ENTRIES = 8
    private val cache = object : LinkedHashMap<String, Bitmap>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?) = size > MAX_ENTRIES
    }
    private val loading = Collections.synchronizedSet(mutableSetOf<String>())
    private val failed = Collections.synchronizedSet(mutableSetOf<String>())

    private fun cacheKey(coverKey: String, px: Int) = "$coverKey@$px"

    @Synchronized fun cached(coverKey: String, px: Int): Bitmap? = cache[cacheKey(coverKey, px)]

    /** 首次/换歌时调用；解码完成（或失败）后 onReady；同一 key 不重复发起 */
    fun request(app: NasMusicApp, coverKey: String, url: String?, px: Int, onReady: () -> Unit) {
        if (url.isNullOrBlank()) return
        val key = cacheKey(coverKey, px)
        if (cache[key] != null || key in loading || key in failed) return
        loading += key
        app.applicationScope.launch(Dispatchers.IO) {
            val bmp = runCatching { decode(app, url, px) }.getOrNull()
            loading -= key
            if (bmp != null) {
                synchronized(this@WidgetCoverLoader) {
                    cache[key] = bmp
                    // 同歌只保留当前 px；其余交给 LRU
                }
            } else {
                failed += key
            }
            onReady() // 调 ExternalPlaybackController.requestWidgetUpdate()（可跨线程，内部走 scope）
        }
    }

    private suspend fun decode(context: Context, url: String, px: Int): Bitmap? {
        val req = ImageRequest.Builder(context)
            .data(url)
            .size(px)
            .allowHardware(false)                 // 需要可读的软件位图
            .bitmapConfig(Bitmap.Config.RGB_565)  // 无须 alpha（圆角由 clipToOutline 做）
            .build()
        val result = Coil.imageLoader(context).execute(req) // 全局单例：NasMusicApp.newImageLoader() 注了请求头/UA
        val drawable = (result as? coil.request.SuccessResult)?.drawable ?: return null
        return drawable.toBitmap(px, px, Bitmap.Config.RGB_565)
    }
}
```

- 换歌后旧 `failed` 不阻塞同一歌：`coverKey` 含 `song.id + coverUrl`，新歌自然是新 key。
- `onReady()` 可能从 IO 线程来：外部用 `app.externalPlaybackController.requestWidgetUpdate()`（它的 `WidgetUpdateThrottle` 是线程安全的）。
- 失败不回写占位以外的状态；下次换歌/下次 App 进程重建（failed 清空）会重试。

### E.4 Provider 基类与三个子类

```kotlin
abstract class BaseMusicWidgetProvider : AppWidgetProvider() {
    protected abstract val size: WidgetSize

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        MusicWidgetRenderer.updateWidgets(context, size)   // 首次添加/系统恢复：立即全量
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        MusicWidgetRenderer.updateWidgets(context, size)   // 网格/选项变化后重渲染
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action in WIDGET_PLAYBACK_ACTIONS) {
            val app = context.applicationContext as NasMusicApp
            app.externalPlaybackController.handleExternalAction(action)
            app.externalPlaybackController.requestWidgetUpdate()
        }
    }

    companion object {
        val WIDGET_PLAYBACK_ACTIONS: Set<String> = setOf(
            RemotePlaybackWidget.ACTION_TOGGLE_PLAY,
            RemotePlaybackWidget.ACTION_PREVIOUS,
            RemotePlaybackWidget.ACTION_NEXT,
            RemotePlaybackWidget.ACTION_TOGGLE_MODE,
            RemotePlaybackWidget.ACTION_CYCLE_SLEEP_TIMER,
            RemotePlaybackWidget.ACTION_TOGGLE_FAVORITE,
        )
    }
}

class RemotePlaybackWidgetProvider : BaseMusicWidgetProvider() { override val size = WidgetSize.S4x2 }
class MusicWidget2x2Provider : BaseMusicWidgetProvider() { override val size = WidgetSize.S2x2 }
class MusicWidget4x4Provider : BaseMusicWidgetProvider() { override val size = WidgetSize.S4x4 }
```

> `RemotePlaybackWidgetProvider.kt` 里保留类名与现有注释；门禁 `WidgetSecurityGateTest` 的 `onReceive` 断言改为扫描 `BaseMusicWidgetProvider.kt`（组件层），三个 receiver 逐个断言。

### E.5 `MusicWidgetRenderer.kt`

```kotlin
object MusicWidgetRenderer {
    /** 任何规格被放置过吗？（EPC 的进度收集器用它短路，避免 TV / 未放组件用户白跑 1s 轮询） */
    fun hasAnyWidget(context: Context): Boolean {
        val m = AppWidgetManager.getInstance(context)
        return WidgetSize.values().any {
            m.getAppWidgetIds(ComponentName(context, it.providerClass)).isNotEmpty()
        }
    }

    // ⚠️ 必须**逐 id** 生成 RemoteViews：2×2 的 coverCompact 来自该 id 的 options（E.10），
    //    共用一份 views 会把 A 机的短卡规则套到 B 机的高卡上。
    fun updateWidgets(context: Context, size: WidgetSize) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, size.providerClass))
        ids.forEach { id -> manager.updateAppWidget(id, build(context, size, manager, id)) }
    }

    /** progressOnly=true：只刷 4×2 / 4×4（2×2 无进度，不参与 1Hz 进度更新） */
    fun updateAll(context: Context, progressOnly: Boolean = false) {
        val manager = AppWidgetManager.getInstance(context)
        WidgetSize.values().forEach { size ->
            if (progressOnly && !size.hasProgress) return@forEach
            val ids = manager.getAppWidgetIds(ComponentName(context, size.providerClass))
            ids.forEach { id ->
                runCatching { manager.updateAppWidget(id, build(context, size, manager, id)) }
                    .onFailure { AppLog.w("Widget", "updateAppWidget failed size=$size id=$id", it) } // TransactionTooLarge 等不能弄挂进程
            }
        }
    }

    private fun build(context: Context, size: WidgetSize, manager: AppWidgetManager, widgetId: Int): RemoteViews {
        val app = context.applicationContext as NasMusicApp
        val s = snapshotFrom(app)
        val views = RemoteViews(context.packageName, size.layoutRes)
        val cover = s.coverKey?.let { WidgetCoverLoader.cached(it, size.coverPx) }
        if (!s.isIdle && cover == null && s.coverKey != null) {
            val song = app.playerManager.playerState.value.currentSong
            WidgetCoverLoader.request(app, s.coverKey, song?.coverUrl, size.coverPx) {
                app.externalPlaybackController.requestWidgetUpdate()
            }
        }
        when (size) {
            WidgetSize.S2x2 -> bind2x2(context, views, s, cover,
                compact = WidgetMetrics.compactCover2x2(manager, widgetId, context.resources.displayMetrics.density))
            WidgetSize.S4x2 -> bind4x2(context, views, s, cover)
            WidgetSize.S4x4 -> bind4x4(context, views, s, cover)
        }
        WidgetType.applyFontScale(context, views, fontTargets(size))   // 附录 E.10（截断已在上游 clampTitle 完成）
        return views
    }

    private fun snapshotFrom(app: NasMusicApp): WidgetSnapshot {
        val st = app.playerManager.playerState.value
        val song = st.currentSong
        val pm = app.playerManager
        return WidgetState.snapshot(
            song = song,
            isPlaying = pm.isPlaying.value,
            isFavorite = song != null && app.externalPlaybackController.isFavoriteSync(song),
            playMode = app.externalPlaybackController.playMode.value,
            hasQueue = st.queue.isNotEmpty(),
            positionMs = pm.progress.value,
            durationMs = pm.duration.value,
            isLoading = pm.buffering.value,
            hasError = pm.playerError.value != null,
            nextTitle = WidgetState.nextTitle(st.queue, st.currentIndex),
            sleepTimerActive = pm.sleepTimer.isRunning(),
            coverKey = song?.let { WidgetState.coverKey(it) },
        )
    }

    private fun subText(ctx: Context, s: WidgetSnapshot): String = when {
        s.isIdle -> ctx.getString(R.string.widget_idle_subtitle)
        s.isLoading -> ctx.getString(R.string.widget_loading)   // ⚠️ 不用 hasError：§5.6 / P11
        else -> s.subtitle ?: ""
    }

    // bind2x2(ctx, v, s, cover, compact) 内：
    //   if (compact) v.setViewVisibility(R.id.widget22_cover_area, View.GONE)
    //   其余字段与 bind4x2 同构（标题 clamp 6 字、收藏用 *_media 资源）

    private fun bind4x2(ctx: Context, v: RemoteViews, s: WidgetSnapshot, cover: Bitmap?) {
        val idle = s.isIdle
        v.setTextViewText(R.id.widget42_title, s.title ?: ctx.getString(R.string.widget_idle_title))
        v.setTextViewText(R.id.widget42_subtitle, subText(ctx, s))
        if (cover != null) {
            v.setImageViewBitmap(R.id.widget42_cover, cover)
            v.setViewVisibility(R.id.widget42_cover, View.VISIBLE)
            v.setViewVisibility(R.id.widget42_cover_note, View.GONE)
        } else {
            v.setViewVisibility(R.id.widget42_cover, View.GONE)
            v.setViewVisibility(R.id.widget42_cover_note, View.VISIBLE)
        }
        v.setImageViewResource(R.id.widget42_favorite, if (!idle && s.isFavorite) R.drawable.ic_widget_heart_on else R.drawable.ic_widget_heart)
        v.setInt(R.id.widget42_favorite, "setImageAlpha", if (idle) 102 else 255)
        v.setProgressBar(R.id.widget42_progress, 1000, if (idle) 0 else WidgetState.progressPermille(s.positionMs, s.durationMs), false)
        v.setImageViewResource(R.id.widget42_play, if (s.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
        v.setImageViewResource(R.id.widget42_mode, modeDrawable(s.playMode))
        v.setImageViewResource(R.id.widget42_sleep, if (s.sleepTimerActive) R.drawable.ic_widget_timer_on else R.drawable.ic_widget_timer)
        v.setInt(R.id.widget42_mode, "setImageAlpha", if (idle) 102 else 255)
        v.setInt(R.id.widget42_prev, "setImageAlpha", if (idle) 102 else 255)
        v.setInt(R.id.widget42_next, "setImageAlpha", if (idle) 102 else 255)
        v.setInt(R.id.widget42_sleep, "setImageAlpha", if (idle) 102 else 255)
        v.setContentDescription(R.id.widget42_play, ctx.getString(if (s.isPlaying) R.string.widget_cd_pause else R.string.widget_cd_play))
        v.setContentDescription(R.id.widget42_mode, ctx.getString(s.playMode.displayNameRes))
        v.setContentDescription(R.id.widget42_sleep, ctx.getString(if (s.sleepTimerActive) R.string.widget_sleep_on else R.string.widget_sleep_off))
        bindClicks(ctx, v, WidgetSize.S4x2, s)
    }

    // bind2x2 / bind4x4 与 bind4x2 同构，差异只在字段集：
    //  - 2×2：widget22_title/subtitle（都过 WidgetType.clampTitle(_, 6)）+ widget22_cover_area（整块容器，coverCompact=true 时 GONE，连带 cover / cover_note）
    //         + widget22_favorite（ic_widget_heart_media / _media_on，封面上固定色）+ play/next；
    //         ⚠️ **IDLE 不隐藏任何按钮**（只把 alpha 降到 102、图标换成 play），与 §5.6 / §6.2 一致；
    //         主键在 IDLE 用 `widget_text_secondary` 色（不可播语义），不用主色。
    //  - 4×4：上面的公共字段（clampTitle 用 12）+ widget44_progress/time_cur(WidgetState.formatTime(positionMs))/time_total
    //         /nextup(text = nextTitle?.let { getString(R.string.widget_next_up, WidgetType.clampTitle(it, 8)) } ?: getString(R.string.widget_no_next))
    //         + 收藏/上一首/播放/下一首/定时/模式/队列 7 个点击；队列按钮 idle → openNow，非 idle → openQueue。

    private fun bindClicks(ctx: Context, v: RemoteViews, size: WidgetSize, s: WidgetSnapshot) {
        val idle = s.isIdle
        val openNow = openIntent(ctx, WIDGET_OPEN_NOW_PLAYING, 1001)
        val openQueue = openIntent(ctx, WIDGET_OPEN_QUEUE, 1002)
        // 整卡：contentDescription 要说清「会打开哪里」，TalkBack 才能读出可操作意图（§6.7）
        v.setContentDescription(android.R.id.background,
            if (idle) ctx.getString(R.string.widget_open_playing)
            else ctx.getString(R.string.widget_cd_open_now, s.title ?: "", s.subtitle ?: ""))
        v.setOnClickPendingIntent(android.R.id.background, openNow)
        // 空态：所有按钮（包括 4×4 队列）都落到 openNow；非空态：动作广播 / 打开队列
        fun bindAction(id: Int, action: String) {
            v.setOnClickPendingIntent(id, if (idle) openNow else actionIntent(ctx, size, action))
        }
        when (size) {
            WidgetSize.S2x2 -> {
                bindAction(R.id.widget22_play, RemotePlaybackWidget.ACTION_TOGGLE_PLAY)
                // IDLE 不隐藏、不 disable：三键仍在原位，行为统一换成 openNow（alpha 由 bind2x2 降到 102）
                bindAction(R.id.widget22_favorite, RemotePlaybackWidget.ACTION_TOGGLE_FAVORITE)
                bindAction(R.id.widget22_next, RemotePlaybackWidget.ACTION_NEXT)
            }
            WidgetSize.S4x2 -> {
                bindAction(R.id.widget42_mode, RemotePlaybackWidget.ACTION_TOGGLE_MODE)
                bindAction(R.id.widget42_prev, RemotePlaybackWidget.ACTION_PREVIOUS)
                bindAction(R.id.widget42_play, RemotePlaybackWidget.ACTION_TOGGLE_PLAY)
                bindAction(R.id.widget42_next, RemotePlaybackWidget.ACTION_NEXT)
                bindAction(R.id.widget42_sleep, RemotePlaybackWidget.ACTION_CYCLE_SLEEP_TIMER)
                bindAction(R.id.widget42_favorite, RemotePlaybackWidget.ACTION_TOGGLE_FAVORITE)
            }
            WidgetSize.S4x4 -> {
                bindAction(R.id.widget44_favorite, RemotePlaybackWidget.ACTION_TOGGLE_FAVORITE)
                bindAction(R.id.widget44_prev, RemotePlaybackWidget.ACTION_PREVIOUS)
                bindAction(R.id.widget44_play, RemotePlaybackWidget.ACTION_TOGGLE_PLAY)
                bindAction(R.id.widget44_next, RemotePlaybackWidget.ACTION_NEXT)
                bindAction(R.id.widget44_sleep, RemotePlaybackWidget.ACTION_CYCLE_SLEEP_TIMER)
                bindAction(R.id.widget44_mode, RemotePlaybackWidget.ACTION_TOGGLE_MODE)
                v.setOnClickPendingIntent(R.id.widget44_queue, if (idle) openNow else openQueue)
            }
        }
    }
}
```

> `bind2x2` / `bind4x4` 的逐项对应按 §6.2 热区表与 §5.3–5.5 分区表；ID 见附录 D.4；图标映射见附录 D.3。`setImageAlpha` 走 `setInt(id, "setImageAlpha", 102)`（ImageView API 16+）；`setContentDescription` 为 `RemoteViews.setContentDescription`（API 15+）。

### E.6 动作 PendingIntent 与打开 App

```kotlin
// appwidget/WidgetIntents.kt（新增）
const val EXTRA_WIDGET_OPEN = "com.nasmusic.tv.widget.EXTRA_OPEN"
const val WIDGET_OPEN_NOW_PLAYING = "now_playing"
const val WIDGET_OPEN_QUEUE = "queue"

private fun actionIntent(ctx: Context, size: WidgetSize, action: String): PendingIntent {
    val intent = Intent(ctx, size.providerClass).apply { this.action = action }
    var flags = PendingIntent.FLAG_UPDATE_CURRENT
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
    return PendingIntent.getBroadcast(ctx, action.hashCode(), intent, flags)
}

private fun openIntent(ctx: Context, target: String, requestCode: Int): PendingIntent {
    val intent = Intent(ctx, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(EXTRA_WIDGET_OPEN, target)
    }
    var flags = PendingIntent.FLAG_UPDATE_CURRENT
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
    return PendingIntent.getActivity(ctx, requestCode, intent, flags)
}
```

- **保留现有门禁口径**：`FLAG_UPDATE_CURRENT` + API 23+ 追加 `FLAG_IMMUTABLE`；广播 Intent 显式指向 provider；receiver `exported=false`。
- `actionIntent` 的 `requestCode` 用 action 的 `hashCode()`（现有做法）；`openIntent` 的 `requestCode`：now_playing=1001、queue=1002（不同 PendingIntent，不能共用 requestCode）。
- 四个按钮分别 `setOnClickPendingIntent` 到各自 view id；**整卡 root 的 `openNow` 由 `@android:id/background` 承载**，子按钮点击会优先命中自己的 PendingIntent。

### E.7 `MainActivity` 新增 extra 路由（参考实现）

```kotlin
// MainActivity.kt 新增（onCreate 在 super.onCreate 后、setContent 前调用；onNewIntent 同步调用）
override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    consumeWidgetOpenIntent(intent)
}

private fun consumeWidgetOpenIntent(intent: Intent?) {
    val target = intent?.getStringExtra(EXTRA_WIDGET_OPEN) ?: return
    intent.removeExtra(EXTRA_WIDGET_OPEN)   // 消费掉，旋转/重建不重复跳
    val app = application as NasMusicApp
    val state = app.playerManager.playerState.value
    val screen = when (target) {
        WIDGET_OPEN_QUEUE -> if (state.queue.isNotEmpty()) Screen.Queue else Screen.Home
        else -> if (state.currentSong != null) Screen.NowPlaying else Screen.Home
    }
    viewModel.navVM.navigateTo(screen)
}
```

- 当前源码**没有**任何 intent-extra 导航入口（`grep getIntent` 为空）：这是本轮必须新增的接线；`NavigationViewModel.currentScreen` 已是 `StateFlow`，`navigateTo(Screen.Queue)` 内部会记录 `queueOrigin`（从桌面进队列时 origin=当前屏，BACK 行为沿用现有导航）。
- 不需要改 `MainActivity.launchMode`（用 Intent 的 `SINGLE_TOP|CLEAR_TOP` 已能让已在前台的实例走 `onNewIntent`）。
- 冷启动（进程不在）时 `onCreate` 读 extra → `navigateTo` 在首帧前改变 `currentScreen`，首帧直接落在目标页；`onCreate` 现有的主题/方向/权限初始化不受影响。

### E.8 `ExternalPlaybackController` 接线（增量）

```kotlin
// 1) 构造 throttle 时加 progressUpdater（默认 updater 不变，仍走 RemotePlaybackWidget.updateAll）
private val widgetThrottle = com.nasmusic.tv.appwidget.WidgetUpdateThrottle(
    app, scope,
    progressUpdater = { com.nasmusic.tv.appwidget.RemotePlaybackWidget.updateProgressOnly(app) },
)

// 2) init 里新增进度收集（只在「确实放了小组件 + 播放中 + 屏幕亮」时跑，TV / 未放组件用户零额外开销）
scope.launch {
    if (!com.nasmusic.tv.appwidget.MusicWidgetRenderer.hasAnyWidget(app)) return@launch   // 没放组件 ⇒ 根本不建收集器
    app.playerManager.progress.collect {
        if (app.playerManager.isPlaying.value && isScreenInteractive()) requestWidgetProgressUpdate()
    }
}

fun requestWidgetProgressUpdate() = widgetThrottle.requestProgressUpdate()

private fun isScreenInteractive(): Boolean {
    val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isInteractive
}
```

`WidgetUpdateThrottle` 的最小改动（保留旧测试的构造形式：`updater` 仍是最后一个参数）：

```kotlin
class WidgetUpdateThrottle(
    context: Context?,
    private val scope: CoroutineScope,
    private val intervalMs: Long = 800L,
    private val progressUpdater: (() -> Unit)? = null,
    private val updater: () -> Unit = { context?.let { RemotePlaybackWidget.updateAll(it) } },
) {
    @Volatile private var pendingFull = false
    @Volatile private var pendingProgress = false
    @Volatile private var pendingJob: Job? = null

    @Synchronized fun requestUpdate() { pendingFull = true; scheduleLocked() }
    @Synchronized fun requestProgressUpdate() { if (!pendingFull) pendingProgress = true; scheduleLocked() }

    private fun scheduleLocked() {
        if (pendingJob?.isActive == true) return
        val job = scope.launch {
            delay(intervalMs)
            val full = pendingFull
            val progress = pendingProgress
            pendingFull = false
            pendingProgress = false
            if (full) updater() else if (progress && progressUpdater != null) progressUpdater()
        }
        pendingJob = job
        job.invokeOnCompletion { clearPending(job) }
    }

    @Synchronized private fun clearPending(job: Job) { if (pendingJob === job) pendingJob = null }
}
```

- 现有 `WidgetUpdateThrottleTest` 三条（合并、最小间隔、并发）**不改**也应通过（`updater` 仍是最后一个参数）。
- `RemotePlaybackWidget` 保留动作常量与 `updateAll(context)`（委托 `MusicWidgetRenderer.updateAll(context)`），新增 `updateProgressOnly(context) = MusicWidgetRenderer.updateAll(context, progressOnly = true)`。
- 冷启动的 `handleExternalAction` 行为保持不变（见 §7.8 / V5）；不在这里加新的 FGS/权限。

### E.9 测试改动点（与 §7.10 表配合）

| 文件 | 要做的事 |
|---|---|
| `WidgetStateTest.kt` | 旧 5 条保留；新增 `progressPermille` / `nextTitle` / `modeIconKey` / `formatTime` / `coverKey` 的边界用例（`dur=0`、pos>dur、单曲队列、索引越界） |
| `WidgetApi22Test.kt` | 三布局分别 inflate（Robolectric sdk=22）；断言 `widget22_*` / `widget42_*` / `widget44_*` 关键 id 存在；**idle 下三规格按钮都不隐藏 / 不 disable**（只 `setImageAlpha(102)`）且统一 `openIntent`；4×2/4×4 全按钮可点；`coverCompact=true` 时 2×2 封面区 GONE 仍能 inflate |
| `WidgetSecurityGateTest.kt` | 三个 receiver 逐个断言（exported=false、只有 `APPWIDGET_UPDATE` + `android.appwidget.provider`、无厂商 meta-data）；`onReceive` 断言改扫 `BaseMusicWidgetProvider.kt`（`app.externalPlaybackController.requestWidgetUpdate()` 存在、`RemotePlaybackWidget.updateAll(context)` 不存在于 onReceive）；PendingIntent flags 双路径保留；三 layout 无 `EditText`/`WebView`；新增断言：每个 `ImageButton` 都有 `android:background="?android:attr/selectableItemBackgroundBorderless"`、没有 `android:tint` 字面量颜色 |
| `WidgetSeriesGateTest.kt`（新） | 三个 `*_info.xml` 的 `targetCellWidth/Height`、`minWidth/minHeight`、`resizeMode=none`、`updatePeriodMillis=43200000` 与 §5.1 表一致 |
| `WidgetLayoutGateTest.kt`（新） | 三 layout 根 `@android:id/background`、`match_parent`、`clipToOutline=true`；根 `background=@drawable/app_widget_background`；封面框 `bg_widget_cover`；三 layout 不得出现硬编码 `#` 颜色（只能用 `@color/widget_*`），不得用 `android.R.drawable.ic_media_*` |
| `WidgetCoverLoaderTest.kt`（新） | `cacheKey(coverKey, px)` 的尺寸映射（384/192/288）、LRU 容量 8、同一 key 不重复 loading |
| `WidgetUpdateThrottleTest.kt` | 旧 3 条保留（**构造调用不能破 ⇒ `updater` 仍是最后一个参数**）；新增 `requestProgressUpdate` 走 `progressUpdater`、与 `requestUpdate` 共用 800ms 窗口 |
| `ShortTitleForCapsuleTest`（已有则扩，无则新建） | 新增重载后断言：默认调用 = 6 字（顶栏行为逐字不变）、`maxChars=12` 不截 ≤12 字、emoji / 代理对不被截半、null/blank 原样 |

### E.10 `WidgetType.kt`（字号 / 截断 / 短高降级的集中处）

> 目标：字号、截断长度、封面降级阈值不散写到三个 bind 函数里（现有 4×2 就是因为散写才好改不回去）。

```kotlin
object WidgetType {
    /** 字号档：与 FINAL-SPEC §2.4 的 Body / Small / Caption 一致（phone 档） */
    const val TITLE_BODY_SP = 17f      // 4×2 / 4×4 歌名
    const val TITLE_SMALL_SP = 14f     // 2×2 歌名
    const val META_SP = 12f            // 副标题 / 时间 / 预告

    /** 截断上限（§4.3）：2×2 = 6（顶栏胶囊同值），4×2 / 4×4 = 12，预告 = 8 */
    fun clampTitle(raw: String?, maxChars: Int): String? =
        raw?.takeIf { it.isNotBlank() }?.let { shortTitleForCapsule(it, maxChars) }

    /** 大字体钳制：只读宿主 fontScale，超 1.25 不再放大（API 31+ 才有逐视图字号 API） */
    fun applyFontScale(ctx: Context, v: RemoteViews, targets: List<Pair<Int, Float>>) {
        if (Build.VERSION.SDK_INT < 31) return   // ≤30 靠单行省略 + 固定行高兜底（V7 记录）
        val scale = minOf(ctx.resources.configuration.fontScale, 1.25f)
        val density = ctx.resources.displayMetrics.density
        targets.forEach { (id, sp) ->
            v.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, sp * scale * density)
        }
    }
}

/** 每个规格要钳制的 TextView（渲染器侧；与附录 D.5 的字号一一对应） */
private fun fontTargets(size: WidgetSize): List<Pair<Int, Float>> = when (size) {
    WidgetSize.S2x2 -> listOf(
        R.id.widget22_title to WidgetType.TITLE_SMALL_SP,
        R.id.widget22_subtitle to WidgetType.META_SP,
    )
    WidgetSize.S4x2 -> listOf(
        R.id.widget42_title to WidgetType.TITLE_BODY_SP,
        R.id.widget42_subtitle to WidgetType.META_SP,
    )
    WidgetSize.S4x4 -> listOf(
        R.id.widget44_title to WidgetType.TITLE_BODY_SP,
        R.id.widget44_subtitle to WidgetType.META_SP,
        R.id.widget44_time_cur to WidgetType.META_SP,
        R.id.widget44_time_total to WidgetType.META_SP,
        R.id.widget44_nextup to WidgetType.META_SP,
    )
}

/**
 * 2×2 短卡降级（§5.3）：宿主给的实际高度 < 130dp 时不展封面区。
 * 选项按 dp 解读（Android 文档单位），越出 80–300dp 可信区间才按 px ÷ density 兜底；
 * 缺失 / 0 / 异常 / 高度不到宽度一半时一律不降级（保持默认布局，见 §10.481）。
 */
object WidgetMetrics {
    private const val COVER_MIN_HEIGHT_DP = 130f
    private const val MIN_PLAUSIBLE_DP = 80f
    private const val MAX_PLAUSIBLE_DP = 300f

    fun compactCover2x2(manager: AppWidgetManager, id: Int, density: Float): Boolean {
        if (!density.isFinite() || density <= 0f) return false
        val options = manager.getAppWidgetOptions(id) ?: return false
        val rawHeight = maxOf(
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0),
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0),
        )
        val heightDp = toPlausibleDp(rawHeight, density) ?: return false
        val rawWidth = maxOf(
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0),
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0),
        )
        val widthDp = toPlausibleDp(rawWidth, density)
        if (widthDp != null && heightDp * 2f < widthDp) return false
        return heightDp < COVER_MIN_HEIGHT_DP
    }

    private fun toPlausibleDp(raw: Int, density: Float): Float? {
        if (raw <= 0) return null
        val asDp = raw.toFloat()
        if (asDp in MIN_PLAUSIBLE_DP..MAX_PLAUSIBLE_DP) return asDp
        val asPx = raw / density
        if (asPx in MIN_PLAUSIBLE_DP..MAX_PLAUSIBLE_DP) return asPx
        return null
    }
}
```

- ⚠️ `applyFontScale` 会**覆盖** XML 里的 `textSize`：只对传入的 id 生效，没传的 id 维持 XML 值；三个 bind 函数统一从 `WidgetType` 取 sp 常量，不在 bind 里写字面数。`COMPLEX_UNIT_PX` 是故意：避开宿主 `fontScale` 二次放大。真机 V7 逐档（100% / 150% / 200%）目视确认。
- `clampTitle` 里的 `shortTitleForCapsule(text, maxChars)` 是 §7.1 要给现有 util 新增的重载（默认值 6，电视顶栏行为不变）。
- `getAppWidgetOptions` 是 API 16+；返回 `Bundle?` 在某些 ROM 可能为空 ⇒ 默认不降级。

---

## 附录 G · 复审订正记录（2026-12-22，逐条对照源码）

> 本轮只改 `docs/`。每一项都是「先读源码事实 → 再回头改方案」，不是措辞润色。

| # | 审阅发现 | 源码依据 | 处置 |
|---|---|---|---|
| R1 | **附录 D.1 的 `values` / `values-night` 内容写反**（默认目录放深色、`-night` 放白底）⇒ 深色系统会拿到白底卡片 | Android `night` 限定符就是深色模式 | 改为 `values/` = 浅色兜底、`values-night/` = 深色，并补目录约定提醒 |
| R2 | 圆角方案用 `?attr/appWidgetRadius` + 自定义 style，但根布局**从未挂该 theme**；`RemoteViews` 是用宿主（桌面）Context inflate 的 ⇒ 属性拿不到，卡片会变直角 / 圆角处露白底 | 官方 Glance 写法依赖主题链接 | 改为 `@dimen/widget_radius` 分层（`values` 16dp / `values-v31` 系统 dimen）；§7.3 写明两种写法差异与弃用原因 |
| R3 | §5.6 直接把 `playerError` 当错误态：该流**只写不读**（源码注释自述“全仓没有任何 UI 消费”），`clearError()` **无调用者**，且不携带歌曲归属 ⇒ 一次失败后桌面会长期挂“播放失败” | `PlayerManager.kt:766 / 780 / 828 / 926 / 2031` | v1 **不渲染错误文案**；`hasError` 字段保留不用；接入条件记 U6；§9.1 换成不会误判的验收口径 |
| R4 | §7.8 兜底写成「失败就 `context.startActivity`」——后台启动 Activity 在 Android 10+ 普遍受限，会抛异常 | 平台限制 + 项目 FGS 口径 | 改为**发通知 + 通知里挂打开 App 的 PendingIntent**，并显式 `try/catch` |
| R5 | §7.7 的 PendingIntent 片段指向 `BaseMusicWidgetProvider`（抽象类，未在 manifest 注册）⇒ 广播送不到 | manifest 只注册三个具体 provider | 改为指向**各自规格的 provider class**（与附录 E.6 一致） |
| R6 | 2×2 在文档里还是「封面铺满 + 绝对居中主键」，与可粘贴 XML（`weight` 分层）不一致；而且没处理“120dp 短卡时封面区只剩 ≈24dp”这个必然问题 | 逐家格高换算（§5.3 新增预算表） | 统一为「封面区 `weight=1` + 信息带」；新增 `<150dp` 自动 GONE 封面区的 `coverCompact` 规则（§5.3 / D.5 / E.5 / E.10），原型加同名开关可演示 |
| R7 | 现状盘点不准：称 `updatePeriodMillis` 当前为 0 | 实为 `1800000`（30 分钟） | §3.1 / P8 改为 30 分钟 → 12h |
| R8 | 漏了两个**真实存在的现状 bug**：`widget_mode`（TextView）与 `widget_sleep` 在空态照旧挂着 PendingIntent | `RemotePlaybackWidget.updateAll()` 只对 4 个 ImageButton `setEnabled` | 新增 P5：空态点模式会静默改播放模式并写默认偏好、点定时会凭空开 15 分钟定时；新方案统一“IDLE 不隐藏、不 disable、全部路由打开 App”（§5.6 / §6.2 / E.5） |
| R9 | 附录引用的字段/行号有误：`favoriteFlow`、`app.sleepTimer.isActive` 并不存在；EPC 只有 187 行，旧稿标的 271–483 行不存在 | `isFavoriteSync:120`（网络/本地/NAS 三套 id 集合）、`favoriteChanges:34`、`playerManager.sleepTimer.isRunning()` | 快照源全部改用真实 API，并把 §3.1 / §7.6 的行号换成逐个核过的值 |
| R10 | 顶栏播放胶囊已有“超长歌名截 6 字 + …”的既有裁决，方案完全没提 | `util/ShortTitleForCapsule`（v2.40.3 已落地） | §4.3 明确复用该实现（新增 `maxChars` 重载，默认 6 不变）：2×2 = 6、4×2 / 4×4 = 12（外推值记 U7 待裁决） |
| R11 | 共用代码改动没写 TV / 遥控回归：进度收集器、throttle、MainActivity、ShortTitle 都是 TV 与手机共用 | `ExternalPlaybackController` / `PlayerManager` / `MainActivity` 同时服务 TV、手机遥控、MediaSession | 新增 §7.12（含“进度收集器先 `hasAnyWidget()` 短路，不给老电视白加常驻协程”）、U8，并列入 M2 出口条件 |
| R12 | 重写 `WidgetUpdateThrottle` 时把 `progressUpdater` 插在 `updater` **之前** ⇒ 尾随 lambda 调用破裂 | `WidgetUpdateThrottleTest` 三条都是 `WidgetUpdateThrottle(null, scope, intervalMs = 800L) { … }` | `updater` 保持最后一个参数；E.9 写明“旧三条不改也必须绿” |
| R13 | 渲染器对多个 widget id 下发**同一份** `RemoteViews`，既拿不到逐 id 的 options，也没挡住 `TransactionTooLargeException` | `AppWidgetManager.updateAppWidget(id, views)` 语义 | 改为逐 id 构建 + `runCatching` 包裹并记 `AppLog`；新增 `hasAnyWidget()` |
| R14 | 字号 / 截断 / `setTextViewTextSize` 的版本门没集中出口（该 API 是 API 31+） | `RemoteViews.setTextViewTextSize` 新增于 31 | 新增附录 E.10 `WidgetType`（sp 常量 / `clampTitle` / 带 SDK 门的 `applyFontScale`）+ `WidgetMetrics.compactCover2x2`，并进 §7.1 / §8.3 清单 |

**复核过、无需改的项**（免得下轮重复审）：`updatePeriodMillis` 下限 30 分钟与 12h 兜底、`@android:id/background`（framework `ids.xml` 公开可用，且是小米规范硬要求）、§4.6 图标行号（`PlayerControls.kt:325/332/339/346/353-355`、`NowPlayingScreen.kt:1327/1386/2780`、`PlaybackService.kt:242`）、`progress` 由 1s 主线程 Handler 驱动、`NavigationViewModel.navigateTo` 会记 `queueOrigin`、`MainActivity` 确实没有任何 `getIntent` 接线、三 layout 只用 RemoteViews 白名单控件、`resizeMode=none` 同时落在小米/vivo 推荐尺寸区间。

---
