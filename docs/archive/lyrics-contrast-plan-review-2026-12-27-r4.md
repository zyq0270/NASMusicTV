# 歌词对比度自适应方案 第四轮独立复审报告（r4）

- **审阅日期**：2026-12-27
- **审阅对象**：`docs/archive/lyrics-contrast-plan.md`（审阅前版本 **v1.5**，751 行；审阅订正后版本 **v1.6**，917 行）
- **代码基准**：分支 `main`，`HEAD = 61cd5ec`（经 `git -c safe.directory="D:/hxzhang/MyGithubSoftware/NasAudio/NASMusicTV" rev-parse --short HEAD` 核对；未改全局 git config）
- **审阅方式**：对 v1.5 全文做**新一轮独立通读**（不是只复查第三轮 r3 的修改点），对照源码、单元测试门禁、Gradle 缓存中的 AAR/JAR **字节码反编译**与 Python 复算/算法模拟逐项核验；发现问题**直接订正文档**至 v1.6，历史审阅报告 r1–r3 原文不改（对 r3 的勘误集中记在本报告 §5）。
- **范围边界**：本轮只改 Markdown 文档；**未改任何 Kotlin / Gradle / 测试源码**，未运行 Gradle 构建/单测/lint，未操作电视或手机设备，未执行 `git commit` / `push` / `tag` / `checkout`。

---

## 0. 总结论

v1.5 在第三轮后框架已成型，但按「可交给开发者直接照写并通过编译 + 既有/新增门禁」的标准做第四次独立复审，仍查出 **7 类会导致编译失败或运行期崩溃/假绿的硬伤**、**多处 API/返回类型联动遗漏**，以及 **§7.4 源码门禁大面积切片/计数口径与源码实际不符** 的问题。

上述问题**全部已在 v1.6 直接订正**：
- 算法与候选兜底逻辑已写成单义、确定性的 6 步规格，并用 Python 模拟器对 §7.3 全部 11 个固定用例和 300 次随机用例跑通（不变量 0 失败）；
- §7.4 门禁谓词已按真实源码函数顺序、`flat`（`SourceText.stripComments` + 压单空格）后的真实字符串、以及调用处局部区间重写，不再引用剥注释后根本不存在的注释文本作切片终点；
- 未改动的部分（核心目标「方案二：背景统计 + WCAG 对比度择优，不用反色/BlendMode.Difference」、5 档门槛数值、128/768 点采样口径、K 歌只消费 `NORMAL`/`SUNG`、整屏暗色渐变保留等）经复核继续成立。

---

## 1. 高危问题（按 v1.5 实施会编译失败、运行崩溃或抓错对象）

### H1 `PhotoEdgeBackdrop` 返回类型链改了半截：v1.5 只写「`buildColorField` 改返回 `ColorField`」，漏掉全部上下游联动（编译必败）
- **v1.5 问题**：`buildColorField` 由 `Bitmap` 改为 `ColorField` 后，`buildEdgeBackdrop` 里横屏 `:152-154`、竖屏 `:182-184` 仍有 `canvas.drawBitmap(field, …)`（参数要求 `Bitmap`）与 `field.recycle()`（`ColorField` 无 `recycle()`），末尾 `:220` 仍 `return out`（`Bitmap`），而 `buildEdgeBackdrop` 返回类型被改为 `BuiltEdgeBackdrop`；`rememberEdgeBackdrop` 在 `:289` 接收返回值后仍直接 `composite = …asImageBitmap()`，且 `EdgeBackdrop` 新字段 `fieldColors` 未在构造处填充（`EdgeBackdrop` 是无默认值的 `data class`）。`buildColorField` 原函数体末尾 `return field` 也未同步改成 `return ColorField(field, palette)`。
- **类型别名冲突**：`PhotoEdgeBackdrop.kt:8` 已有 `import android.graphics.Color`（绘图常量用），v1.5 部分段落让写 `List<Color>`（未注明别名），若直接照写会解析成 `List<android.graphics.Color>`，与 Compose `Color` 的 `ColorSample.color` 类型不匹配。
- **v1.6 订正**（§3.5、§3.6 API 表、§3.7 B-1）：
  - 统一新增 `import androidx.compose.ui.graphics.Color as ComposeColor`，`EdgeBackdrop.fieldColors` 与 `BuiltEdgeBackdrop.fieldColors` 一律声明为 `List<ComposeColor>`（§3.6/§3.5 数据类定义也已同步成 `ComposeColor`，消除与 §7.4 门禁的不一致）。
  - `buildColorField` 返回 `private data class ColorField(val bitmap: Bitmap, val palette: IntArray)`，末尾 `return ColorField(field, palette)`；`palette` 是 `:333` 已有的 `IntArray(6)`（横屏 6 色、竖屏同样 6 色，逻辑在分支外公共代码，两条分支都会执行一次 `buildColorField`）。
  - `buildEdgeBackdrop` 开头声明 `var palette: IntArray? = null`，横/竖分支各自 `palette = field.palette`、`canvas.drawBitmap(field.bitmap, …)`、`field.bitmap.recycle()`；末尾 `return BuiltEdgeBackdrop(bitmap = out, fieldColors = requireNotNull(palette).map { ComposeColor(0xFF000000.toInt() or (it and 0x00FFFFFF)) })`（强制 `alpha=1`，并用 `requireNotNull` 替代会产生 0 元素列表的 `IntArray(0)` 兜底——0 元素会让 `photoField` 的 `fieldColors.size == 6` require 崩溃）。
  - `rememberEdgeBackdrop` 在 `try` 块内把 `built = buildEdgeBackdrop(...)` 解包为 `composite = built.bitmap.asImageBitmap()`、`fieldColors = built.fieldColors` 构造 `EdgeBackdrop` 放入 `edgeBackdropCache`，位于 `finally { if (!src.isRecycled) src.recycle() }` 之前；`rememberEdgeBackdrop` 本身已设 `.memoryCachePolicy(CachePolicy.DISABLED)`（`:263`），`src` 归本函数独占，`src.recycle()` 保留安全（与 Coil 缓存共享位图不同，已在文档中区分清楚）。 另补可见性硬约束：`buildEdgeBackdrop` 目前是公开 `fun`，故其返回类型 `BuiltEdgeBackdrop` 也必须保持公开（不能写 `internal`，否则 Kotlin 报 `exposes its internal return type` 编译错误；v1.6 前一轮草稿写的「公开或 internal 均可」已在 v1.6 最终版收敛为公开）；`ColorField` 仅由 `private fun buildColorField` 返回，保持 `private` 合法。

### H2 沉浸采样把 `drawable.bitmap` 直接 recycle 的风险 + Coil `Scale.FILL` 论证与字节码相反
- **v1.5 问题与本轮深查**：
  1. Coil 2.5.0 默认开启内存缓存，`drawable.bitmap` 是缓存共享引用，**绝不能 `recycle()`**。仓库原 `extractAccent`（`VinylCover.kt:287-301`）和 `rememberBlurredCoverBitmap` 都刻意不 recycle 共享位图。v1.5 在部分段落没有明确禁止回收沉浸缩略位图，开发者若按「解码完释放位图」的习惯写 `bitmap.recycle()`，下次 Coil 缓存命中同一张图绘制时就会抛 `Canvas: trying to use a recycled bitmap`。
  2. v1.5（本轮前段草稿中）一度写「必须加 `.scale(Scale.FILL)`，因为 `size(64)` 默认 `Scale.FIT` 且需要 64×64 方形缩略图保证 Crop 几何一致」，暗示 FIT 会拉伸或 FILL 才保比例。**本轮反编译 `coil-base-2.5.0-runtime.jar`（`coil.decode.BitmapFactoryDecoder.configureScale`、`coil.decode.DecodeUtils`、`coil.util.-Utils.toPx`）核实**：
     - `size(Int)` 字节码就是调用 `size(int, int)` → `Size(Pixels(64), Pixels(64))`；
     - `DecodeUtils.computeSizeMultiplier(srcW, srcH, dstW, dstH, scale)`：`Scale.FILL` 取 `max(dstW/srcW, dstH/srcH)`，`Scale.FIT` 取 `min(dstW/srcW, dstH/srcH)`，然后只设置 `inSampleSize` + `inDensity`/`inTargetDensity` **等比缩放**，两者输出的 `Bitmap` **都保持源图宽高比，没有任何一个会把非方图拉伸成 64×64 正方形**；
     - 对 16:9 横图，`Scale.FIT` 解码输出约 `64×36`（像素更少），`Scale.FILL` 解码输出约 `113×64`；由于 `mapThumb` 本身已经按 `srcAspect = thumb.width/thumb.height` 做了一次精确的 CenterCrop 源矩形映射（`srcAspect > dstAspect` 裁左右、否则裁上下），FIT 得到的 `64×36` 做 CenterCrop 与 FILL 得到的 `113×64` 做 CenterCrop **采样的是同一个源图中心区域**，完全等价，FIT 还省像素；
     - 最关键是：显式 `.size(64, 64).scale(coil.size.Scale.FIT)` 与 `extractAccent` 原来的 `.size(64)`（内部就是 `size(64,64)` + 默认 `Scale.FIT`）**`Size` 与 `Scale` 完全相同，Coil 内存缓存 key 完全一致**——不会触发 v1.5 草稿担心的「换 key 首次多解一次小图」，可直接复用内存缓存。
- **v1.6 订正**（§1.3、§3.0、§3.2、§3.7 A、§3.7 C、§3.8、§7.4、V1.6 日志）：
  - 沉浸与 K 歌 Coil 请求统一写 `.size(64, 64).scale(coil.size.Scale.FIT)`，并在 §7.4 锁死 `Scale.FIT`；写明「位图保持宽高比、Crop 由 `mapThumb` 完成」的正确原理（不传播「FILL 才能保比例/方形」的错误认知）。
  - 明确 **⛔ 绝不 `recycle()` Coil 返回的缓存位图**：`SampleThumb.fromBitmap` 只做 `bitmap.getPixels(...)` 拷贝到新 `IntArray`（`fromBitmap` 内部不 recycle 入参）；只有非 `BitmapDrawable` 走 `drawable.toBitmap(...)` 产生的**自有副本**才在使用后回收。`§8` 验收清单新增「切换轮播/返回封面无 `trying to use a recycled bitmap` 异常」检查项。

### H3 `LyricsThemeData` 工厂函数在命名实参里直接写 `dimLine`/`currentLine` —— Kotlin `Unresolved reference` 编译失败
- **v1.5 问题**：v1.5 在 §3.5 表格与 §3.7 D 写：`lyricsThemeData` 增加 `playedLine = dimLine.copy(color = palette.textSecondary.copy(alpha = 0.45f))`、`sungLine = currentLine.copy(color = palette.karaokeHighlight)`，`photoLyricsThemeData` 写 `playedLine = dimLine, sungLine = currentLine`。
  - Kotlin 的 `LyricsThemeData(currentLine = TextStyle(...), dimLine = TextStyle(...), playedLine = dimLine)` 中，**命名实参名不会成为函数作用域内的局部变量**。原 `Theme.kt:677-693` 的 `lyricsThemeData` 函数体内只有 `return LyricsThemeData(...)` 一个表达式，没有名为 `dimLine`/`currentLine` 的局部变量——开发者若直接把原函数体的 `TextStyle(...)` 保留在内联实参里并在后面写 `playedLine = dimLine`，Kotlin 编译器直接报 `Unresolved reference: dimLine`。（只有 `data class` 主构造器形参默认值里引用前面的形参才是合法的。）
- **v1.6 订正**（§3.6 API 表、§3.7 D、§4 步骤 2）：
  - `data class LyricsThemeData` 新增字段写成带默认值的 `val playedLine: TextStyle = dimLine, val sungLine: TextStyle = currentLine`（合法，且兜底任何未改到的三参构造点；已 grep 全仓确认构造点只有 `Theme.kt` 内 `lyricsThemeData` 与 `photoLyricsThemeData` 两处）。
  - 明确写出 `lyricsThemeData` 与 `photoLyricsThemeData` **必须先在函数开头声明局部 `val currentLine = TextStyle(...)`、`val normalLine = TextStyle(...)`、`val dimLine = TextStyle(...)`，再 `return LyricsThemeData(currentLine = currentLine, …, playedLine = …, sungLine = …)`** 的完整结构。

### H4 阴影 `style` 污染 `LocalTextStyle`、K 歌双层阴影与 K 歌 scrim 叠两层
- **v1.5 问题**（r3 修改时引入或遗留）：
  1. r3 曾要求 `KaraokeLineText` 两层 `Text` 都写 `style = LocalTextStyle.current.copy(shadow = shadow)`，且 §3.7 D 的 `LyricsView` 阴影也用 `LocalTextStyle.current.copy`。
  2. `KaraokeLineText` 本身是 `Box` 里叠放两层完全重叠的 `Text`（底层 `baseColor` 全量绘制，顶层 `sungColor` 按裁剪区域揭示）：若**两层都带阴影**，已唱覆盖区的阴影会被画两遍，比未唱区黑一圈。
  3. v1.5 一处说 K 歌 scrim 在 `KaraokeLyricsView` 内铺，另一处又让页面层在歌词容器铺 `style?.scrimColor`——若两边都铺，`0.22 + 0.22` 叠成 `1 - 0.78² = 0.3916`（远超设定的 0.22），且进度线若不在蒙层上方/同层内还会漏保护。
- **本轮反编译证据**（`androidx.tv:tv-material:1.0.0-alpha10`）：
  - `MaterialTheme` 只提供 `LocalColorScheme` / `LocalShapes` / `LocalTextSelectionColors` / `LocalTypography`，**不提供** `LocalTextStyle`；因此 `LocalTextStyle.current` 是全局默认的 `TypographyTokens.defaultTextStyle`（带 `PlatformTextStyle(includeFontPadding = false)`），并不是当前字号/字重的样式。
  - `androidx.tv.material3.Text` 内部调用 `LocalTextStyle.current.merge(style, …)` 且显式 `fontSize`/`color`/`textAlign`/`fontWeight` 参数传给 merge（`shadow` 默认参数掩码位取接收者的 shadow）⇒ **传 `style = TextStyle(shadow = s)` 时 `style` 里除 `shadow` 外全是默认空值，merge 后只改阴影，不污染 `fontSize`/`fontWeight`/`fontFamily`/`includeFontPadding`**；反之若传 `LocalTextStyle.current.copy(shadow = s)`，会把 `TypographyTokens.defaultTextStyle` 的非空 `fontSize`/`letterSpacing`/`platformStyle` 等字段作为「调用方显式指定的 style 字段」覆盖进去（虽然 `Text` 显式 `fontSize`/`color` 参数优先级更高，但 `includeFontPadding` 等平台样式与 `letterSpacing` 可能被意外改变，行为不如 `TextStyle(shadow = s)` 干净确定）。
- **v1.6 订正**（§1.3、§3.4、§3.7 通用、C-3~5、D、§7.4）：
  - 所有文字阴影一律写 `style = TextStyle(shadow = …)`（`LyricsView` 用 `TextStyle(shadow = roleStyle.shadow)`，`KaraokeLineText` 用 `TextStyle(shadow = shadow)`）。
  - `KaraokeLineText` **只在底层 `color = baseColor` 的 `Text` 上加 `style = TextStyle(shadow = shadow)`**，顶层 `color = sungColor` 的覆盖 `Text` 不加 `style`；§7.4 断言 `occurrences(lineText, "TextStyle(shadow = shadow)") == 1` 且位置在 `"color = sungColor"` 之前。
  - 普通 `LyricsView` 逐字分支同理：阴影由底层 `LyricsView` 传入的 `shadow = roleStyle.shadow` 在底层画一份，覆盖层复用同一个 `KaraokeLineText` 也只画底层阴影。
  - K 歌局部 scrim **只铺一层**：在 `KaraokePlaybackScreen` 的 `:401` 歌词容器 Box 内，作为**第一个子节点**铺 `Box(Modifier.matchParentSize().background(scrim.copy(alpha = 0.22f)))`，然后是 `KaraokeLyricsView`、`KaraokeProgressLine`（歌词与进度线都在 scrim 之上）；传给 `KaraokeLyricsView` 的参数恒为 `scrimColor = null`（§7.4 在 `kvCall` 区间断言含 `scrimColor = null`）。

### H5 `band` 坐标系错误：`boundsInParent()` 不是屏幕坐标；K 歌采样与 scrim 区域不重合
- **v1.5 问题**：`band` 用于在 64 缩略图上按全屏 CenterCrop 映射后取屏幕归一化矩形，必须用相对根布局（全屏根 Box）左上角的坐标；若用 `boundsInParent()`，原点是父 Column（含前景 Column 的 padding/偏移），分子分母相减后与全屏背景图 `ContentScale.Crop` 映射错位。同时 v1.5 在 `:401` 容器 Box 与 `KaraokeLyricsView` 内边距矩形之间表述摇摆。
- **v1.6 订正**（§3.2、§3.7 C-1）：
  - 写死用 `coords.boundsInRoot()`（`import androidx.compose.ui.layout.boundsInRoot`、`onGloballyPositioned`），根 Box 与 `:401` 歌词容器 Box 各取 `boundsInRoot()` 后做差再除以根宽高归一化到 `0..1`（`coerceIn(0f,1f)`，`left < right && top < bottom` 才算已测量），`rootSize` 用 `IntSize(rootRect.width.toInt(), rootRect.height.toInt())`。
  - 写死 `band` = **`:401` 容器 Box 整体**，与局部 scrim 铺设矩形（同一个 `:401` Box）**100% 重合**；格点落在 `band` 内，而渐变 alpha 按**全局 y** 取 `karaokeOverlays(globalY)`（§7.2 第 7 条专门断言 `band = NormRect(0f, 0.25f, 1f, 0.75f)` 时首点 `y = 0.28125` 用全局 y 取 alpha，防实现成带内局部比例）。

### H6 `LyricsView` 改色漏改逐字高亮色与分支优先级，普通页 `played` 会错色
- **v1.5 问题**：
  - v1.5 若只把 `:348-354` 的 `textColor` 改为 `roleStyle.color`，却漏掉逐字分支 `:375` `KaraokeLineText` 默认 `highlightColor = null`（内部回退 `NasMusicColors.KaraokeHighlight`）：在沉浸 `ForceDarkPalette` 下恰好等于 `palette.karaokeHighlight` 侥幸一致，但一旦某个页面对 `LocalLyricsTheme` 覆盖了自定义 `sungLine`（例如写真档 `resolution.colors.sung`），逐字已唱层就会仍然用 `palette.karaokeHighlight`，与 `resolution.colors.sung` 不一致（可能撞色导致逐字看不出推进）。
  - 分支顺序若写成 `isCurrent` 后先判 `near` 再判 `played`，因为相邻行定义 `near = abs(index - currentIndex) <= 1` 包含了 `index = currentIndex ± 1` 中的已播放行（`index = currentIndex - 1` 既是 `played` 又是 `near`），把它误判为 `near` 的亮色。
- **v1.6 订正**（§3.7 D、§7.4）：
  - 固定 `val roleStyle = when { isSeekTarget || isCurrent -> LocalLyricsTheme.current.currentLine; played -> LocalLyricsTheme.current.playedLine; near -> LocalLyricsTheme.current.normalLine; else -> LocalLyricsTheme.current.dimLine }`（`played` 严格在 `near` 之前；§7.4 在 `region(flatLy, "val roleStyle = when {", "val fontSize = when {")` 内断言 `indexOf("played ->") < indexOf("near ->")`）。
  - 逐字分支显式传 `highlightColor = LocalLyricsTheme.current.sungLine.color` 与 `shadow = roleStyle.shadow`（并核实 `NasMusicColors.KaraokeHighlight` 的 getter 本身就是 `LocalNasPalette.current.karaokeHighlight`（`Theme.kt:224-225`），所以普通页不传时读的值与 `sungLine.color` 完全相等，普通页表现逐项不变）。
  - `:293` `seekLineColor` 与 `:426` 拖拽指示器文字色改为 `LocalLyricsTheme.current.currentLine.color`（保留 `:427` 指示器背景样式原样不动），消除 `LyricsView.kt` 全部 4 处 `NasMusicColors.Primary`（`:126/:132` 的 `TextSecondary` 保留）。

### H7 PHOTO 无解兜底回拉已达标 `current`；scrim 按单一角色比 p50 选极性会选反
- **v1.5 问题 A（兜底回拉）**：v1.5 规定「PHOTO 若无满足 `current`/`sung` ≥3 对比且各自过门槛的配对，回退设计色对 `(photoAccent, photoSungColor(photoAccent))`」。
  - **实测反例**（Python 模拟器按 v1.5 规则复算 + v1.6 规则对照）：背景 `#6B6B6B`（RGB 107，L≈0.147）下，`PhotoAccent #E4684C` 对比度只有 2.26（过不了 CURRENT 3.5），而 `current` 候选链提亮色 `mix(PhotoAccent, White, 0.75) = #F8D9D2` 对背景对比度 4.02（**过 3.5，coverage = 1.0**）。但在 `sung` 链里找不到同时满足 SUNG 3.0 且与 `#F8D9D2` 对比 ≥3.0 的组合时（或配对查找失败时），v1.5 无条件回退 `(photoAccent, photoSungColor(photoAccent))`，**把本来已达标的 `current` 拉回 `PhotoAccent`，使其 `coverage[CURRENT]` 从 1.0 掉到 0.0**，然后被迫靠阴影硬撑。
- **v1.5 问题 B（scrim 极性猜反）**：v1.5 按 `lum(current) >= p50Lum` 选 Black 否则 White。`current` 只是 5 个角色之一，`current` 暗、`normal`/`dim` 亮（或反过来）时，按 `current` 猜极性会与大多数角色需求相反。
  - **实测反例**（v1.6 新增 §7.3 第 8 条）：样本 `#8A8A8A`×40 + `#666666`×88（权重相等，128 点）。`raw = resolve(..., IMMERSIVE)` 得到 `current = #000000`（L=0 < p50L=0.1329），而 `dim`/`played` 选了 `#FFFFFF`，覆盖率仅 `88/128 = 0.6875 < 0.70` 触发 `needsScrim = true`。按 v1.5 旧规则会因 `lum(current)=0 < p50L` 错选 **`Color.White`**；铺白 0.22 后 `normal` 覆盖率掉到 0.6875，`needsShadow` 仍为 `true`。而按 v1.6 **对 Black/White 分别试算 `metrics` 角色覆盖率总和**择优选 **`Color.Black`**，二次求解 `coverage` 全为 1.0、`needsShadow = false`。
- **v1.6 订正**（§3.4、§3.6 步骤 4–6、§7.3）：
  - 步骤 4-1..2：`IMMERSIVE`/`PHOTO` 先按链序找第一个同时满足 `score(c, CURRENT) ≥ 0.9` 且 `chain.sung` 中存在 `okPair(c, s)` 的配对；找不到时固定 `current = best(chain.current, CURRENT, ∅)`，`sung` 走独立的 **`sungFallback(current)`**（先在 `s != current` 里找过 SUNG 且满足 PHOTO 对比要求的；找不到再按 `score(SUNG)` → 与 `current` 对比度 → 链序取优）。**任何分支都绝不回改已选定的 `current`，也绝不整对回退设计色**。新增 §7.3 第 7 条锁死该回归。
  - 步骤 5：`scrimColor` 改为分别用 `Black`/`White` 对样本施加 0.22 `srcOver` 得到试算样本 `s2`，在**保持本轮已选角色颜色不变**的前提下计算 `metrics` 各角色覆盖率之和 `sumCov` 与最小值 `minCov`：`sumCov` 大者胜（差 >1e-6）→ `minCov` 大者胜 → 仍平取 `Black`。新增 §7.3 第 8 条锁死该试算择优。

---

## 2. 源码门禁与测试规格问题（照 v1.5 写测试会必红、编译不过或假绿）

本轮逐行对照了相关源码文件的真实函数顺序与字符串，发现 v1.5 的 §7.4 门禁有多处**照抄即红**或**永远抓不到违规**的问题，已在 v1.6 §7.4 全部重写：

### M1 `flat` 里拿注释文本当 `region` 切片终点 → `indexOf` 返回 -1 直接 `assertTrue` 失败
- v1.5 写 `region(flatStage, "fun PhotoPortraitStage(", "// ── 内部实现")`。但门禁统一预处理是 `SourceText.stripComments`（`SourceText` 会删掉 `//` 行注释与 `/* */` 块注释），`// ── 内部实现` 在 `flat` 中**根本不存在**。`TvNowPlayingFeedbackGateTest` 的 `region` 辅助函数对找不到终点直接 `assertTrue("找不到结束签名…", to > from)` 失败。
- 同理 v1.5 用 `region(flatLy, "val roleStyle = when {", "}")`（第一个 `}` 可能在分支内部）、`region(flat, "resolvedLyricsThemeData(", "下一个顶层 @Composable")`（非确定字符串）等模糊区间。
- **订正**：§7.4 明确「`flat` 的区间终点只准用剥注释后仍存在的稳定代码标识符」。已核实文件内真实函数顺序并逐一写死：
  - `Theme.kt`：`data class LyricsThemeData(` → `private fun lyricsThemeData(` → `val LocalLyricsTheme =`；`resolvedLyricsThemeData` 指定放在 `photoTextShadow` 之后、文件末尾 `object CompactSizes {`（`:769`）之前，区间终点用 `"object CompactSizes {"`（不依赖 `photoLyricsThemeData` 在其之前还是之后）。
  - `VinylCover.kt`：`ImmersiveCoverBackdrop` → `rememberImmersiveBackdropData` → `loadImmersiveBackdropData` → `VinylDisc`（已核 `:316` `fun VinylDisc(` 紧跟原 `extractAccent` 之后），`loadBody` 区间终点用 `"fun VinylDisc("`。
  - `PhotoPortraitStage.kt`：真实顺序 `PhotoEdgeExtension`（`:104`）→ `LyricsScrim`（`:158`）→ `PhotoLyricsTheme`（`:214`）→ `PhotoPortraitStage`（`:266`，**文件最后一个函数**）。各段区间分别用 `"fun LyricsScrim("` / `"fun PhotoPortraitStage("` 作终点，`PhotoPortraitStage` 用 `flatStage.substringAfter("fun PhotoPortraitStage(")` 截到文件末尾。
  - `KaraokeLyricsView.kt`：真实顺序 `KaraokeLyricsView`（`:57`）→ `KaraokeLyricsViewInner`（`:81`）→ `internal fun karaokePacingFraction(`（`:201`）→ `internal fun KaraokeLineText(`（`:308`，**文件最后一个函数**）。v1.5 误用 `…文件尾` 占位写法或含糊终点，现全部写死为 `"private fun KaraokeLyricsViewInner("` / `"internal fun karaokePacingFraction("` / `substringAfter("internal fun KaraokeLineText(")`。
  - `LyricsView.kt`：`roleStyle` 区间终点写死 `"val fontSize = when {"`（原 `:355` 紧随其后）。

### M2 `indexOf("fieldColors")` 在全文找首次出现位置，恒命中 `data class` 字段声明 → 假绿
- v1.5 写「断言 `indexOf("fieldColors")` 早于 `indexOf("src.recycle()")`，以证明 `rememberEdgeBackdrop` 构造 `EdgeBackdrop` 时传了 `fieldColors`」。
  - 错误原因：全 `flatEdge` 里第一次出现 `fieldColors` 的地方是文件顶部 `data class EdgeBackdrop` 的字段声明（`:66-73`），它**永远**在 `:300` 的 `src.recycle()` 之前！即使实现者完全忘了在 `rememberEdgeBackdrop` 里写 `fieldColors = built.fieldColors`（且若 `fieldColors` 有默认值 `emptyList()` 编译也能过），这条断言依然为真（假绿）。
- **订正**：把比较范围收窄到 `rememberBody = region(flatEdge, "fun rememberEdgeBackdrop(", "private fun buildColorField(")` 内：断言 `rememberBody.contains("built.fieldColors")`，且在该 `rememberBody` 内 `indexOf("EdgeBackdrop(")` ≥ 0 且 `< indexOf("src.recycle()")`；补对应负自检（把 `rememberBody` 内的 `built.fieldColors` 替换为 `emptyList()` 拼回全文后 `photoEdgeOk` 必须返回 false）。

### M3 参数透传漏查与门禁表达歧义 → 只改了一个 compact 分支也会通过测试
- 本项目多处组件有 `LocalPhoneCompact` 两个分支调用 Inner（`LyricsView` 的 `:94`/`:97`、`KaraokeLyricsView` 的 `:72`/`:75`）。v1.5 只检查「存在 `scrimColor`」或写了含糊的正则 `LyricsViewInner\([^)]*scrimColor` 与多个备选写法让实施者自己选。
- **v1.6 订正**：在 §3.7 C/D 把目标写法收敛成唯一确定形式（参数列表末尾写 `, scrimColor = scrimColor` 与 `, colors = colors, shadow = shadow, scrimColor = scrimColor`），门禁只做简单、无歧义的计数断言：
  - `LyricsView.kt`：`occurrences(flatLy, "scrimColor = scrimColor") == 2`，且 `paramListOf`（圆括号深度配对提取参数列表，不受函数体首行写法影响）对 `LyricsView` 与 `LyricsViewInner` 签名均含 `scrimColor: Color? = null`。
  - `KaraokeLyricsView.kt`：`outerBody`（`KaraokeLyricsView` 函数体）内 `occurrences(..., "scrimColor = scrimColor") == 2`；`innerBody` 内 `occurrences(..., "KaraokeLineText(") == 2` 且 `highlightColor = colors?.sung`、`baseColor = colors?.normal ?: Color.White`、`shadow = shadow` 各出现 **2** 次（防漏改顶部/底部槽位之一，也防漏传 `baseColor` 导致解析出的 `normal` 色不生效——`KaraokeLineText` 默认 `baseColor = Color.White`）。

### M4 `SourceText` 跨包未写 import；`region` 断言在负自检中直接抛 `AssertionError`；`flat` 与 `raw` 混用
- `SourceText` 位于 `app/src/test/java/com/nasmusic/tv/testutil/SourceText.kt`，包名 `com.nasmusic.tv.testutil`。v1.5 新门禁放在 `app/src/test/java/com/nasmusic/tv/ui/theme/`，不写 `import com.nasmusic.tv.testutil.SourceText` **直接编译不过**（同包的 `ThemeContrastTest` 不用它所以没事）。
- v1.5 写 `region` 复用 `TvNowPlayingFeedbackGateTest` 的带 `assertTrue` 版本，同时要求负自检把「删掉终点签名的字符串」喂给 `nowPlayingOk` 返回 false——实际执行会直接在 `region` 里抛 `AssertionError`，测试报 **Error 而不是断言通过**。
- **订正**：§7 开头与 §7.4 明确 `import com.nasmusic.tv.testutil.SourceText` 和 `repoRoot` 解析写法；同时提供断言版 `region`（正向测试先调用以给出清晰错误信息）与非断言版 `safeRegion`（找不到返回 `""`），规定所有布尔谓词 `xxxOk(...)` 内部用 `safeRegion`（或只删非签名内部片段），保证负自检干净地返回 `false`。
- 对 `NowPlayingLandscapeGateTest` 的核对：已读源码确认 `NowPlayingLandscapeGateTest.src()` **不剥注释**（`File(...).readText(Charsets.UTF_8)` 原样读入），`region(np, "// 歌词内容区域", "if (currentSong?.networkSource?.isRadioSong() == true)")` 依赖未剥注释的 `// 歌词内容区域` 文本和 `.weight(1f)`，且断言区间内不含 `NasMusicColors.Surface`。v1.6 §7.4 第 6 条把该检查原样放进 `nowPlayingOk(raw, flat)`（用未剥注释的 `raw` 切这一段），并保留 `NowPlayingGestureQuickSelectGateTest` 的 `substringAfter("onSeekToLine = onSeek,").substringBefore("fadeMaskColor = if (isImmersiveMode)")` 含 `longPressSeekEnabled = true` 判据。

### M5 §7.2 像素测试断言抓不到「整图拉伸替代 CenterCrop」；随机权重浮点抖动
- v1.5 §7.2 用 `[红, 红, 蓝, 蓝]` `[4×1]` 验证 CenterCrop：中心裁剪后 16 列落在像素索引 `[1..2]`，首列红末列蓝；但**错误地整图拉伸**时 `sx = x`，首列 `0.03125*4=0` 取像素 0 仍是红、末列 `0.96875*4=3` 取像素 3 仍是蓝——**该测试在错误实现下照样全绿**！
- **订正**：§7.2 第 3 条补充 `[red, green, blue, yellow]` 四色像素：正确 CenterCrop（`aspect=1f` 对 `[4×1]`，保留 `sx∈[0.375,0.625]`）首列 `px=1` 为绿系、末列 `px=2` 为蓝系；整图拉伸首列 `px=0` 红、末列 `px=3` 黄，立刻判负。第 7 条 K 歌 Crop 补充 `1×4` 纵排 `[红,绿,蓝,黄]` + `screenAspect=16/9` 算例（`sy∈[0.4297,0.5703]`，只落 `[1,2]` 绿蓝行，整图拉伸顶行会落到像素 0 红）。
- v1.5 §7.3 随机用例权重写连续随机 `weight ∈ [0.2f, 3.0f]`，当达标权重占比恰好落在 `0.90` 附近时，resolver 顺序累加与测试分组累加会产生 ulp 级差异导致偶发红。
  - **订正**：§7.3 第 11 条权重统一从离散精确二进制集合 `setOf(0.5f, 1.0f, 2.0f)` 取（总权重为精确的 0.5 整数倍），实现与测试共用步骤 3 的 `1e-4f` 门槛容差与 `COVERAGE - 1e-6f` 覆盖率容差，100 组 × 3 页面共 300 次模拟 0 失败。

---

## 3. 数值与文档一致性订正汇总

### N1 §3.3 亮度表漏乘照片层 `alpha=0.92`
- **发现**：v1.5 §3.3 沉浸亮度区间按「白图/灰阶 → 0.46 黑」两步算，漏了 `VinylCover.kt:244` 绘制 `AsyncImage` 时的 `.graphicsLayer { alpha = 0.92f }`（照片叠在 `accent` 上再叠 0.46 黑，正确公式为 `L_eff = L(srcOver(srcOver(accent, photo, 0.92), Black, 0.46))`）。
- **订正后实测复算值**（已用 Python 逐通道 sRGB 精确公式重算）：
  - 灰阶 0.20–0.80（叠 accent 极端取黑 accent 或同灰 accent 上下界）：`L ≈ 0.010–0.133`，白字最低 **5.74**、`textPrimary` 最低 **4.88**、`textSecondary` 最低 **1.98**。
  - 灰阶 0.10–0.90：`L ≈ 0.004–0.168`，白字最低 **4.81**（v1.5 写 4.18，4.18 实为未考虑 0.92 层或其它参数的旧值，正文引用已清除，仅历史 V1.5 变更记录保留）、`textPrimary` 最低 **4.09**、`textSecondary` 最低 **1.66**。
  - 灰阶 0.05–0.95：`L ≈ 0.002–0.188`，白字最低 **4.42**、`textPrimary` 最低 **3.76**、`textSecondary` 最低 **1.52**。
  - 写真列中心 `(0.75, 0.3)`（横屏 `anchorFraction = 0.421875`）白图最不利列叠层下 `L ≈ 0.181`、白字对比 **4.54**（`ax=0.5` 边界时 4.12）；纯白 128 格点全歌词区 `L ∈ [0.009, 0.761]`，白字最低 **1.30**、黑字对最暗点 **1.18**。
  - K 歌白图叠 `#0C1222`（α 0.6 最亮处）：RGB8 `(109,113,122)`，`L = 0.16467`，白字对比 **4.89**、`textPrimary` **4.16**、`karaokeHighlight` 黄 **4.555**（正文统一写 **4.55**，不再一处 4.55 一处 4.56），`textPrimary` 与黄互对比 **1.09**。黑图 α=0.6 处 `L ≈ 0.0034`。v1.5 写「L≈0.005~0.164」下限把背景亮度维度混在了一起：精确复算为——**纯白背景图**在 α=0.8 处叠层后 RGB8 `(61,65,78)`、`L=0.05323`（白字 10.17），在 α=0.6 处 RGB8 `(109,113,122)`、`L=0.16467`（白字 4.89）；**纯黑背景图**在 α=0.8 处 RGB8 `(10,14,27)`、`L=0.00458`、α=0.6 处 `L=0.00335` ⇒ 全亮度范围 L 区间为 **[0.0033, 0.1647]**，0.053 只是白底 α=0.8 的值而非全范围下限。v1.6 正文（§3.0/§6）已把这一区分写明。

### N2 `karaokeOverlays` 常量精确相等（原写「误差 <0.16%」算错）
- `0xCC = 204`，`204 / 255 = 0.8` **精确相等**；`0x99 = 153`，`153 / 255 = 0.6` **精确相等**。v1.5 写 `0x99/255 ≈ 0.6，直接取 0.8f/0.6f 误差 <0.16%` 是把 0.99 与 0.60 的差误算了。v1.6 改为直接引用常量 `KARAOKE_ALPHA_TOP`（0.8f）与 `KARAOKE_ALPHA_MID`（0.6f），零近似。

### N3 Compose `Color` 算术运算符与量化、分位/缓存/不变量
- Compose `androidx.compose.ui.graphics.Color` **没有 `*` / `+` 运算符**，`mix`/`srcOver` 必须写 `Color(r1*(1-t)+r2*t, g1*(1-t)+g2*t, b1*(1-t)+b2*t, 1f)`（v1.6 §3.6 `srcOver` 已给出逐通道精确式，并说明 `Color(Float,Float,Float,Float)` 构造按 `floor(v*255+0.5)` 量化到 8bit 且输出 `alpha=1f`——已反编译核对 ui-graphics）。
- `ColorSamples` 的 `lumCache` 声明为**类体内** `val lumCache: FloatArray by lazy(LazyThreadSafetyMode.NONE) { ... }`（不在主构造函数参数中），因此不参与 `data class` 自动生成的 `equals`/`hashCode`——避免 `FloatArray` 引用相等导致 §7.2 第 9 条「同一输入两次结果 `==`」在缓存未触发/已触发时误判不等。
- `SampleThumb`/`ColorSample` 补 `init { require(...) }`：尺寸与数组长度匹配、`color.alpha == 1f`、`weight > 0f`、`samples` 非空；`luminancePercentile` 写明浮点容差 `-1e-5f` 与 `p <= 0f` 取最小亮度，保证 `0.90` nearest-rank 边界（§7.2 第 8 条 0.9f/0.1f 权重）稳定落在 `Black`/`White` 预期侧。

### N4 交叉引用与残留旧表述清理
- §7.3 从 9 条扩为 **11 条**（新增第 7 条 `photo_fallback_does_not_pull_back_satisfied_current`、第 8 条 `scrim_polarity_chosen_by_trial_score`），已全文 grep 确认正文没有任何地方还引用旧编号「7.3 第 9 条」指代随机用例。
- 删去 L143 残留的「把 `extractAccent` 改成…」（该函数在 §3.7 A 明确删除，统一由 `loadImmersiveBackdropData` 一次解码同时出 swatch 与像素样本）。
- 修正 L155 循环兜底表述（沉浸加载/解码失败兜底是 `BACKDROP_FALLBACK = #14141A` 单色样本，不能反过来引用依赖采样结果的 `ImmersiveCoverBackdrop.accent`）。
- `PhotoBackdropInfo.fallbackColor` 在 `hasPhoto && edge == null` 时恒为 `STAGE_FALLBACK`（`#14141A`），为此 `STAGE_FALLBACK` 从 `private val` 改 `internal val`（`PhotoPortraitStage.kt:84`），§3.7 B、§3.8 失败表、§7.4 门禁三处口径统一。
- `LyricResolution.scrimColor` 字段注释从过时的「Black（主文字亮字）/White（暗字）」改为「黑/白试算择优结果」。
- `karaoke_contract` 门禁注明 `KaraokePlaybackScreen.kt` 位于 **`ui/components/`**（不是 `ui/screens/`），且已 grep 核实该文件只有 `:404` 一处 `0x66000000`（MV 的在别的文件，不会误伤），`KaraokeProgressLine(` 标识符全文精确计数为 **2**（声明 1 + 调用 1），函数内 `Box(` 为 **3**（已核对 `:631/:638/:645`）。本期**不改** `KaraokeProgressLine` 的参数签名/颜色（原 v1.5 草稿留了一段「可选加 `trackColor` 参数」的摇摆表述，已收敛为「本期不改，列入 §8 真机目视复核」）。

---

## 4. 本轮核验通过、维持不变的设计决策（确认无需改动）

以下经源码与字节码/数值复核**正确且无需变更**，实施时照做即可：
1. **总体方案（方案二）**：背景统计 + WCAG 分档对比度择优（当前行 3.5、普通行 3.0、次要/已播放 4.5、已唱 3.0、PHOTO 逐字 `current`/`sung` ≥3.0），不引入 `BlendMode.Difference` 反色、不加设置开关。
2. **写真 6 色 × 16×8 = 768 点模型**：`EdgeBackdrop` 的 6 个 `fieldColors` 来自 `buildColorField` 的 8×8 固定 12 偏移像素（`pts = intArrayOf(0,2,7,1,6,5,1,6,7,7,3,4)` 共 6 组坐标）——横/竖两分支共用这段 `buildColorField`，`palette` 恒为 6 个 Int。用纯白 1×8bit 图复算首格点 `(0.515625,0.0625)` 亮度 0.7605、末格点 `(0.984375,0.9375)` 亮度 0.0091，§7.2 第 4 条「`samples[0]` 亮度明显高于 `samples[767]`」成立。
3. **KARAOKE `metrics` 只含 `NORMAL`/`SUNG`**：§7.3 第 5 条（白图 K 歌底 RGB `(109,113,122)` 上 `textPrimary` 4.16、黄 4.55，`coverage[NORMAL]=coverage[SUNG]=1.0`）与第 6 条（自定义调色板 `textPrimary=0.42→107/255`、`karaokeHighlight=0.44→112/255` 在 26/255 与 207/255 接缝样本上对比度分别为 **3.27/3.42** 与 **3.51/3.18**，均 ≥3.0 ⇒ `NORMAL`/`SUNG` 覆盖 1.0，`CURRENT`/`DIM` 覆盖 0.5，但 `needsShadow=false`、`needsScrim=false`）经模拟器复算**完全吻合**。
4. **§7.3 其余固定用例全部经模拟器复算命中**：黑底保留设计色（`#2DD4BF`/`#E8EDF5`/`#8899B0`/`#FFFF00`）、白底解析为 `#1D8A7C`/`#0F172A`/`#4B515F`/`#595900`、门槛分档（`#606060` 上 primary 对比 3.378<3.5 ⇒ 换 `#CBF4EF`；`#474747` 上 `textSecondary` 对比 3.199<4.5 ⇒ 换 `#C0C4CA`）、接缝样本（26/255 与 207/255 各 64 点：`raw` IMMERSIVE `current=#1D8A7C` 黑试算 sumCov 2.5 > 白 1.0 选 Black；PHOTO 同输入黑 sumCov 2.0 > 白 1.5 也选 Black；二次 `resolveWithScrim` 后 `needsScrim=false`、`scrimColor=Black`、`needsShadow` 保持 true 且 IMMERSIVE 四项互异满足——已核对 `final` 输出 `current=#FFFFFF`/`normal=#E8EDF5`/`dim=#898B90`/`sung=#000000` 满足全部四项不等式）、PHOTO 黑底 `#E4684C`/`#FEF7F6`（互对比 3.1096 ≈ 3.11）、白底 `#944431`/`#000000`、灰底 `#808080` 同侧（`#FFFFFF`/`#E8EDF5`，`mixedPolarity=false`）。
5. **tv-material `Text` 字号优先级**：显式参数 `fontSize` 传给 `merge`，覆盖 `style`（`LyricsThemeData`）里的 `fontSize` ⇒ `LyricsView` 原有的 `40.sp/28.sp/22.sp × fontSizeMultiplier` 字号在加 `style = TextStyle(shadow = …)` 或 `LocalLyricsTheme` 覆盖后保持不变。
6. **`rememberAnimatedLyricColors` 与换歌语义**：`key(resetKey)` 包裹 5 个 `animateColorAsState` + `remember { tween<Color>(250) }`，换歌当帧重建不插值跨歌颜色；K 歌 `samples`/`last` 用 `remember(songKey)` 清零，同歌换 `bgUrl` 保留旧样本到新样本算出；Coil 内存缓存位图绝不 recycle。
7. **既有测试保护**：
   - `PhotoLyricsWordGateTest` 保留 `photoSungColor` 对 `accent.copy(alpha = 0.5f)` 的 alpha 保留断言（该函数 `Theme.kt:329-334` 确实 `alpha = accent.alpha`，成立）与 `highlightMode = highlightMode` ≥2 断言（`:880`/`:2331` 保留），仅删除依赖 `palette.copy` 的旧契约。
   - `TvNowPlayingFeedbackGateTest.kt:83` region 终点改为 `"internal fun rememberImmersiveBackdropData("`，要求源码函数顺序 `ImmersiveCoverBackdrop` → `rememberImmersiveBackdropData` → `loadImmersiveBackdropData`（该文件 `src()` 已 `.replace(Regex("\\s+"), " ")` 压成单空格，`@Composable` 换行不影响匹配；并已确认全仓只有 `TvNowPlayingFeedbackGateTest.kt:83` 和 `VinylCover.kt` 内部引用 `rememberCoverAccent`/`extractAccent`，删除后不会有其它测试或源码引用悬空）。
   - `ThemeContrastTest` 现有 `PairSpec` 共 28 条、普通页 `lyricsThemeData` 色彩数值不变 ⇒ 不受影响。
   - `check_doc_parity.py` 已读脚本确认内部用 `git ls-tree` 比较已提交 ref、且自带 `-c safe.directory=…`，故本轮不 commit 时它看不到未提交改动（文档 §4 步骤 7 与 §3.8 已如实写明，不把「未跑/未同步」说成已完成）。

---

## 5. 对第三轮报告（r3）记录的勘误与复核说明

为保持历史审阅报告原貌，`docs/archive/lyrics-contrast-plan-review-2026-12-27-r3.md` **未做修改**；阅读时以本节勘误为准：

| r3 中的位置/说法 | 本轮复核结论与正确值 |
|---|---|
| r3 M1 等处写「K 歌黄对比最低 **4.56**」 | 精确复算为 `4.55498`，v1.6 全文统一写 **4.55**（两位小数四舍五入是 4.55，精确值 4.555 临界，避免四舍五入到 4.56 引起争议） |
| r3 第 68 行写「K 歌两层 Text 都套 `LocalTextStyle.current.copy`」 | **已推翻并删除**。两层都加阴影会让覆盖区阴影画两遍；且 `LocalTextStyle.current.copy` 会把 `TypographyTokens.defaultTextStyle` 字段混入。v1.6 改为只在底层 `Text` 加 `style = TextStyle(shadow = shadow)`（见 H4） |
| r3 第 91/93 行写写真某处对比度 3.12 等 | 实测 `PhotoAccent` 对 `photoSungColor(PhotoAccent)` 为 **3.1096**（文档统一写 **3.11**）；其它对比度以 v1.6 §3.3 与 §7.3 的本轮实测表为准 |
| r3 写接缝样本 `L≈0.009/0.621`、白 1.57、黑 1.17 | 按 v1.6 §7.3 精确测试输入 `Color(0.1f)` 与 `Color(0.81f)`（8bit 量化为 26/255、207/255）计算，相对亮度精确为 **0.0103 / 0.6240**，白字对亮半 **1.56**、黑字对暗半 **1.21**（已写入 v1.6 §7.3 第 4 条） |
| r3 认可 `LyricsView` 拖拽指示器等保留 `NasMusicColors.Primary` 或局部替换 | v1.6 统一把 `:293` 与 `:426` 改为 `LocalLyricsTheme.current.currentLine.color`，使 `LyricsView.kt` 全文不含 `NasMusicColors.Primary`（门禁更干净，且 `:427` 指示器 `style` 保留原样） |
| r3 未指出 `buildColorField` 返回类型联动与 §7.4 `flat` 区间终点问题 | 属 r3 漏审项，本轮已全部定位并写入 v1.6（见本报告 H1、M1–M5） |

---

## 6. 验证方式与未做事项

### 本轮已实际执行的验证（有真实输出）
1. **源码与测试核对**：用 `grep`/`sed`/Python 读取并核对了 `VinylCover.kt`、`PhotoEdgeBackdrop.kt`、`PhotoPortraitStage.kt`、`LyricsView.kt`、`KaraokeLyricsView.kt`、`KaraokePlaybackScreen.kt`（`ui/components/`）、`NowPlayingScreen.kt`、`Theme.kt`，以及测试 `TvNowPlayingFeedbackGateTest.kt`、`NowPlayingLandscapeGateTest.kt`、`NowPlayingGestureQuickSelectGateTest.kt`、`SourceText.kt`、`scripts/check_doc_parity.py`（存在性与行为说明）与 `scripts/kotlin_comment_balance.py`（存在）。全仓 grep 确认 `LyricsThemeData(` 构造点只有 `Theme.kt` 两处、`buildEdgeBackdrop` 外部调用点只有 `rememberEdgeBackdrop` 一处、`rememberCoverAccent`/`extractAccent` 外部引用只有 `TvNowPlayingFeedbackGateTest.kt:83` 一处、`ImmersiveCoverBackdrop(` 调用点只有 `NowPlayingScreen.kt:439` 和 `:2354` 两处。
2. **字节码反编译核对**（用 Android Studio JBR 自带 `javap.exe` 直接读 `~/.gradle/caches` 中的 jar，未改任何工程文件）：
   - `coil-base-2.5.0-runtime.jar`：`ImageRequest$Builder.size(int)` 调 `size(II)`；`BitmapFactoryDecoder.configureScale` 与 `DecodeUtils.computeSizeMultiplier` / `calculateInSampleSize`（`WhenMappings` 中 `Scale.FILL` → 分支 1 `max`，`Scale.FIT` → 分支 2 `min`）与 `toPx`（未指定维度 `Pixels` 时 FILL→`Int.MAX_VALUE`、FIT→`Int.MIN_VALUE`）证实 `FIT`/`FILL` 均等比缩放、不拉伸位图。
   - `foundation-layout` 1.6.1：`BoxWithConstraintsScope extends BoxScope`（故 `BoxWithConstraints` 内可直接调 `BoxScope.(PhotoBackdropInfo) -> Unit` 类型的 `overlay(info)`）。
   - `androidx.compose.ui.layout.LayoutCoordinatesKt`：`boundsInRoot()`/`positionInRoot()` 为顶层扩展函数，需显式 import。
   - `androidx.compose.ui.graphics.Color`：无 `*`/`+` 运算符，4 参构造按 `floor(v*255+0.5)` 量化。
   - tv-material `1.0.0-alpha10`：`MaterialTheme` 不提供 `LocalTextStyle`；`Text` 内部 `LocalTextStyle.current.merge(...)` 合并规则。
3. **数值复算与算法模拟**（Python 脚本，scratch 目录 `lyrics_review_r4/sim.py`）：实现与 v1.6 §3.6 完全一致的 6 步 `resolve`/`resolveWithScrim`（含 `sungFallback`、黑/白试算 `sumCov`/`minCov` 择优），复算了 §3.3 亮度表、§7.2 白底首末点亮度、§7.3 全部 11 个用例（含 PHOTO/IMMERSIVE 两组 scrim 试算明细）与 300 次随机用例（离散权重 `0.5/1.0/2.0`），全部不变量断言通过。
4. **文档终检**：代码围栏成对闭合（18 个围栏标记，偶数且全部闭合）、文件末尾换行正常、头部版本为 `v1.6` 且含 `### V1.6 (2026-12-27)` 变更记录、交叉引用条号与旧数值/旧路径残留已扫描清理。

### 本轮未做（按约束有意不做或当前阶段不可做）
- **未修改任何 Kotlin/测试/Gradle 源码**：§3.7/§7 写的是实施规格与目标代码结构，尚未落入 `app/src/`；因此本轮**没有运行** `./gradlew.bat testDebugUnitTest`、`lintDebug` 或 `assembleDebug`。文档中引用的算法数值来自 Python 等价模拟器而非 Kotlin 单测实跑——开发落地第 3 步时须按 §4 顺序实际运行 Gradle 单测与 lint 确认（尤其 Compose `Color` 浮点转 8bit 与 Python `round` 在 `.5` 临界值上的舍入一致性：测试断言中已统一用容差比较或避开 `.5` 临界，不应出现因 1/255 舍入差异导致的假红；若个别精确 `==` 断言在 Kotlin 下差 1 个 LSB，应按 §7.2 说明用 `±1/255` 容差）。
- **未做真机视觉验收**（未操作电视 `192.168.0.113:5555`，也未操作手机）：K 歌 `Hairline` 轨道在浅色 scrim 下的可见度、沉浸/写真/K 歌各背景下的实际观感均列入 §8 验收矩阵，需实施完成后由所有者真机验收。
- **未执行 git 写操作**：当前 `docs/archive/lyrics-contrast-plan.md`（修改）与本报告（新增）均在工作区，未 `git add` / `commit` / `push` / `checkout` 到 `feat/e51-private`（`check_doc_parity.py` 需先 commit 到当前分支并在所有者授权后同步到另一分支）。
