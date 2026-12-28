# 《歌词文字配色对比度自适应方案》v1.2 复审报告

> **审阅对象**：`docs/archive/lyrics-contrast-plan.md` v1.2（2026-12-27，281 行）
> **审阅基准**：`main` `61cd5ec`（2026-12-27）；源码路径均相对 `app/src/main/java/com/nasmusic/tv/`
> **审阅方法**：① 把 v1.2 的每条引用回源码核对（行号 / 符号 / 行为 / 可见性 / 现有门禁）；② 用 `Theme.kt:337-351` 同一套 WCAG 算法复算文档的对比度与候选边界；③ 按 `PhotoEdgeBackdrop` / `PhotoPortraitStage` / `KaraokePlaybackScreen` 的实际绘制公式核对位置剖面；④ 核对与现有源码扫描门禁的兼容性。
> **总体结论**：v1.2 已把首轮 H1–H9 / M1–M12 的机械订正基本收全，方向、注入点、竖屏接点、K 歌收益写实均成立。但仍有 **5 项会直接改变实现或效果**的必改问题（写真 6 色样本的覆盖率、写真当前行候选链、层级约束、22sp 的 WCAG 口径、写真加载期/锚点剖面），另有 4 项应改与若干行号/事实校正。**建议出 v1.3 后再动工**。本报告不改动方案文档。
> **处理状态**：**2026-12-27 已按本报告订正为 v1.3**（`docs/archive/lyrics-contrast-plan.md`，见其 V1.3 变更记录：H-01~H-05、M-01~M-04、N-01~N-11 全部落改）。

---

## 0. 结论速览

| 编号 | 级别 | 位置 | 一句话问题 |
|---|---|---|---|
| H-01 | 必改 | §3.2 / §3.3 | 6 个等权样本下「覆盖率 ≥ 90%」等价于「6 色全过」（5/6=83.3%），覆盖率判据在写真档失效 |
| H-02 | 必改 | §3.0 ③ / §3.3-2 | 写真当前行第二候选 `photoSungColor` 是近白，且正是「已唱」首选 ⇒ 互异冲突 + 逐字推进不可辨 |
| H-03 | 必改 | §3.3-3 | `contrast(current) ≥ contrast(normal)` 与现有配色冲突，且「下调普通行」没有候选与公式 |
| H-04 | 必改 | §2.2 / §3.3-1 / §6 | 「歌词全部是 22/28/40sp 的大字」不成立（22sp 常规字重不是 WCAG 大字），且与同段「<24px 用 4.5」自相矛盾 |
| H-05 | 必改 | §3.2 / §3.5 | 写真加载中/无图没有 `fieldColors` 降级；dim 剖面把锚点恒当 0.5/0.6（实际由 `min(...)` 决定） |
| M-01 | 应改 | §3.4 / §4-1 / §4-2 | `resolve` 返回值缺 `coverage / needsShadow`；`photoTextShadow` 是 private；非写真阴影参数未定 |
| M-02 | 应改 | §3.5 / §4-2 | 删除 `LocalNasPalette` 覆盖会打红 `PhotoLyricsWordGateTest`（:80-87 正则要求它存在）——「保持不变」不成立；删后指示器等多处回退主题色 |
| M-03 | 应改 | §3.5 K 歌 | 「进度细线补轨道」基于过时注释：现有 `KaraokeProgressLine` 已有 `Hairline` 轨道，填充是纯色 `Primary` 而非青→蓝渐变 |
| M-04 | 应改 | §3.2 / §3.3 | `sample_i/w_i`、`effectiveMid`、极性阈值、混色空间、6 色如何套位置剖面都未定义；K 歌叠层不是纯黑，`keep` 乘式不适用 |
| N-01…N-11 | 事实/行号 | §1.2 / §1.3 / §3.0 / §3.3 | 见 §4 核对表（`BACKDROP_SCRIM_ALPHA` 行号、`extractAccent` 范围、`:131` 语义等） |

---

## 1. v1.2 首轮订正核对

**已落实且回源码核对通过（18 项）**：
- **H1** 判据改覆盖率 ≥ 90%（§3.3-1）、**H2** K 歌收益写实（§3.0②、§6）、**H4** `played` 提升为独立角色（§3.3-2）、**H5** 注入点定为扩 `LyricsThemeData` + 删 `LocalNasPalette`（§3.1、§4-2）、**H6** 5 态角色表与层级条目（§3.3-3）、**H7** 位置 alpha 剖面（§3.2）、**H8** 竖屏写真 0.72（§3.2、§3.0⑥）、**H9** 沉浸竖屏接点 `:2445`（§1.2、§3.5）。
- **M1** 28 条 `PairSpec` 已改；**M2** 「歌词色不读」限定已改；**M3** 写真当前行首位 `PhotoAccent` 已写；**M4** 解码复用/K 歌 LRU 已写；**M7** MV「有意不一致」已写明；**M8** 固定种子 + 5 类用例已写；**M9** §6 补「① 选方案二」；**M10** `photoSungColor(accent)` 签名已改；**M11** `KaraokeLineText` 新增 shadow/style 已进 §4-2；**M12** 验收样本 + 调试开关已写。
- 首轮 H3 / M5 / M6 有残留：H3 → 见 **H-02**；M5 对写真缺项 → 见 **H-05**；M6 基于过时注释 → 见 **M-03**。

**逐条引用核对**（准确项，抽查→全量均对齐）：
`NowPlayingScreen.kt:423-434 / 757 / 877 / 2155 / 2327 / 2445 / 852-857`、`LyricsView.kt:74 / 349-353 / 375-387 / 427`、`VinylCover.kt:223 / 231 / 295`、`PhotoPortraitStage.kt:73 / 77 / 81 / 158-190 / 214-233`、`PhotoEdgeBackdrop.kt:204-218 / 279-287 / 330-334`、`Theme.kt:98 / 123 / 294 / 296 / 329 / 337-351 / 670-674 / 696 / 719-745 / 751-760`、`KaraokePlaybackScreen.kt:316-335 / 352-364 / 399-420 / 618-650`、`MvPlaybackScreen.kt:514-532`、`CoverBackdropBlurImage.kt:28`、`CoverPaletteProvider.kt:36`、`ThemeContrastTest.kt:36-69`（28 条）。需校正的见 §4。

---

## 2. 必改项

### H-01｜6 色等权样本下「覆盖率 ≥ 90%」退化为「6 色全过」

**文档写法**：§3.2「直接取 `PhotoEdgeBackdrop.kt:330-334` 的 6 个代表色，等权重…对 6 色样本退化为 min/median/max」；§3.3-1 `score(c) = Σ w_i·[contrastRatio(c, sample_i) ≥ 门槛] / Σ w_i`，要求 ≥ 0.90。

**问题**：
1. **粒度**：6 个等权样本的 `score` 只有 0/6、1/6、…、6/6 六档；`5/6 = 83.3% < 90%` ⇒ 判据等价于**6 个颜色全部达标**，不能容忍「最不利 10% 交给阴影」——与覆盖率口径的立论（H1 的修正）直接矛盾。
2. **不代表真实场**：`buildColorField`（`PhotoEdgeBackdrop.kt:341-363`）不是 6 个等权色块——6 色按「距离权重 × fbm 噪声」混合，锚点由 `seed` 伪随机；`palette` 来自整张原图 8×8 采样（`:330-334`），与歌词区位置没有对应关系；接缝 32dp 用的是**原图像素**锚点列/行（`:155-171`），完全不在这 6 色里。
3. **说法冲突**：§3.2 同时写「16 bin 亮度直方图 + p10/p50/p90」与「6 色退化为 min/median/max」，`score` 到底按直方图 bin 权、128 网格点权还是 6 色等权没有定义。

**建议**：把 6 色展开为「6 色 × 16×8 剖面网格」的加权样本（或按 `buildColorField` 的实际权重生成样本），明确每个网格点取哪个 alpha（或保守取歌词矩形内最小 keep）；接缝列（原图像素）是否纳入样本要写死，否则长行首字仍会踩 §3.4 的坑。若坚持 6 个等权样本，就改写判据（如允许 5/6）并明确它已不是 90% 口径。

### H-02｜写真当前行第二候选 `photoSungColor` 是近白，且与「已唱」同色

**文档写法**：§3.0③ / §3.3-2 当前行候选 `PhotoAccent → photoSungColor(首色) → mix(首色, Color.Black, 0.35) → 白 → 近黑`；§3.3-2 已唱候选 `palette.karaokeHighlight → 写真档 photoSungColor(accent) → 同族压暗 → 白/近黑`。§3.0③ 声称这样「避免换成近白后与普通行白同档、层级坍塌」。

**复算**（sRGB，`Theme.kt` 同一算法）：
- `PhotoAccent #E4684C`：L = **0.269**；`photoSungColor(accent)`（`PHOTO_SUNG_LIGHTEN = 0.95`，`Theme.kt:317/329-334`）= `#FEF7F6`，L = **0.945**；`photoSungColor` 与 `PhotoAccent` 对比 3.12（门禁 OK）。
- 写真有效底（dim+列 scrim，x≈0.75）L 约 0.004–0.163。`PhotoAccent` 要过 3.5 需 L ≤ **0.0412**；`photoSungColor` 直到 L ≤ **0.234** 仍能过 3.5 ⇒ **只要暖橙被换掉，第二候选几乎必然命中近白**，「同族压暗」基本到不了。
- 普通行在沉浸写真下是 `palette.textPrimary` `#E8EDF5`（L = 0.843，因 `ForceDarkPalette`，`AppRoot.kt:460`）。近白 vs `#E8EDF5` 的对比只有 **1.11:1**，视觉上同档 → H3 的层级坍塌没有消失。
- 更直接：**`已唱` 在写真档的第一候选就是同一个 `photoSungColor(accent)`**（现行 `PhotoLyricsTheme` 正是把 `karaokeHighlight` 换成它，`PhotoPortraitStage.kt:224-226`）⇒ 当前行第二候选与已唱同色，§3.3-3 的 `current ≠ sung` 会冲突；「冲突时按候选顺序取下一位重算」没写谁让位。若当前行让到白，白 vs `#FEF7F6` 对比仅 **1.06:1** —— 逐字推进不可见。现有 `PhotoLyricsWordGateTest.kt:22-76` 的判据是 `contrastRatio(accent, sung) ≥ 3`，不是 `≠`。另外该箭头把 `palette.karaokeHighlight` 与「写真档 `photoSungColor(accent)`」串在一起，没写清写真档是否跳过前者；照字面实现写真的已唱会变成黄色（`ForceDarkPalette` 下 `karaokeHighlight=#FFFF00`）。

**建议**：
1. 当前行候选**移除** `photoSungColor`（它是 sung 角色专用）；按「PhotoAccent → 同族压暗（给出 mix 比例）→ 其他饱和暖色 → 白 → 近黑」排序；
2. 把「互异」升级为可辨门槛：resolver 对 `current`/`sung` 增加 `contrastRatio(current, sung) ≥ 3.0`（或等效色差判据），并写死冲突时哪一方让位、按什么顺序让；
3. 对「亮/中亮写真暖橙必被换」给出不坍层级的方案（提高阴影 / 当前行局部 scrim / 靠 40sp 字号承担层级），不要再用 `photoSungColor` 充当暖系候选。

### H-03｜层级约束「current ≥ normal ≥ dim」与现有配色冲突且不可执行

**文档写法**：§3.3-3「断言 `contrast(current) ≥ contrast(normal) ≥ contrast(dim)`；不满足时按候选链下调普通行/次要行的『亮度偏离量』，而不是让当前行变暗」。

**复算**（0.46 黑蒙层覆盖 sRGB 0.20–0.80，`Theme.kt` 同一算法）：

| 有效底 L | 白 | `palette.primary #2DD4BF` | `textPrimary #E8EDF5` |
|---|---|---|---|
| 0.156（最亮） | 5.09 | **2.73** | 4.33 |
| 0.05（典型暗底） | 10.5 | 5.64 | 8.93 |

- 暗底上 `normal`（`textPrimary`，L=0.843）几乎总是比 `current`（设计主色，L=0.514）对比更高；若断言按字面执行，**几乎所有暗底封面都会判 primary 违反层级** ⇒ 要么把当前行换成近白（品牌青被系统性换掉），要么「下调普通行」。
- 但普通行候选只有 `textPrimary → 白 → #0F172A`，**没有任何介于两者之间的候选**；`#0F172A` 在暗底上对比 < 3.0 ⇒ 无解，按 §3.3-3 又会落到「保留设计主色 + 阴影」——常态路径变兜底，和设计意图相反。
- 另外「亮底 / 暗底」按 `p50` 切分的**阈值没给**（p50 > 0.3？0.4？），`contrast(...)` 比较的是 `minContrast`、中位数还是覆盖率也没写；两条都直接决定测试断言。

**建议**：不要对「品牌色当前行 vs 白普通行」做裸对比度排序。改为：① 每个角色各自过门槛（current 3.5、其余 3.0）；② 层级用「角色得分（覆盖率）`current ≥ normal ≥ dim`」或明确的可接受配置；③ 若仍要按对比度排序，候选生成要补 `mix(品牌色, 白/黑, t)` 的中间亮度梯度，并写清比较量和 `p50` 阈值。

### H-04｜22sp 不是 WCAG 大字；门槛表与下一句自相矛盾

**文档写法**：§2.2 优点 1「歌词全部是 22/28/40sp 的**大字**，≥ 3:1」；§3.3-1 门槛表「次要行 22sp 3.0 / 已播放行 22sp 3.0」；紧接着写「仅当将来出现 **< 24px** 的正文小字时才用 4.5」。

**问题**：
- WCAG 2.x 大字线 = 常规字重 ≥ 18pt（24px）或粗体 ≥ 14pt（18.66px）。`LyricsView.kt:355-359` 的 22sp 当前为**常规字重**（`Text` 仅传 `fontSize`，`:389-400` 未设 `fontWeight`）⇒ 22sp 属于正文小字，**AA 要 4.5:1**；不是大字。28 / 40 / K 歌 50（紧凑 34sp，Bold）才是大字。这份文档一边说「全部大字」，一边说「<24px 用 4.5」，两句话互相打脸。
- 表格还有两处与源码不符：「当前行 40sp **SemiBold**」——`LyricsView` 没传 fontWeight，实际是默认 Normal（SemiBold 只在 `photoLyricsThemeData` 的 TextStyle 里，而 `LyricsView` 目前不消费）；「已播放行 **22sp**」——`played` 只看颜色，字号走 `near` 分支（`:355-359`），紧邻当前行的上一行是 **28sp**。

**建议**：二选一写进 §6 拍板：① 按 WCAG 把 22sp 角色（次要行、已播放非近行）门槛改为 **4.5**，并先用真实分布复算覆盖率/兜底率；② 明确写「3m 电视观看距离下的产品折中，非 WCAG AA 合规」，删掉「全部是大字」的说法。同时按源码改准字重/字号描述。

### H-05｜写真加载期/无图没有降级色；dim 剖面的锚点被当成恒定 0.5 / 0.6

**问题 (a)：没有 `fieldColors` 的时机**
- `PhotoPortraitStage.kt:358-359`：`visiblePhoto == null` 时只画 `Color.Black`；`rememberEdgeBackdrop` 的 `produceState` 初始为 `null`（`PhotoEdgeBackdrop.kt:240-248`），换图时也会先空一帧。
- §3.2「无样本降级」只列了「沉浸封面 accent 单色」与「K 歌 `bgUrl == null`」，**写真档没有对应规则**：`fieldColors == null` 时 `LyricColors` 从哪来？换图加载中是保留旧色、还是用单色？不写死会闪或空值。
- 建议：`fieldColors == null` ⇒ 单色样本 `STAGE_FALLBACK #14141A` / `Color.Black`（或沿用上一组有效 colors，待新 `EdgeBackdrop` 到达后 200–300ms 过渡），并加单测。

**问题 (b)：锚点不是恒为 0.5 / 0.6**
- `PhotoEdgeBackdrop.kt:279-287`：`cleanWidthPx = min(screenWpx * 0.5, screenHpx * aspect)`，`cleanHeightPx = min(screenHpx * 0.6, screenWpx / aspect)`；`buildEdgeBackdrop` 的 dim 从 `anchor = cleanExtentPx` 起（`:203-218`），不是从 x=0.5 / y=0.6 起。
- 例：1920×1080 横屏 + 3:4 写真（aspect=0.75）⇒ `cleanWidthPx = min(960, 810) = 810`（0.422W）；x=0.5 处 dim 已 ≈ `0.6 × (0.5−0.4219)/(1−0.4219)` = **0.081**，不是 0。竖屏同理，当写真偏方/横时 `cleanHeightPx < 0.6H`。
- 建议：剖面一律用 `EdgeBackdrop.cleanWidthPx / cleanHeightPx`（`:70-73` 已返回）当锚点；`LyricsScrim` 的 column 起点 0.5 与 dim 锚点分开算。并注意 `fieldColors` 必须在 `src.recycle()`（`:304-308`）前取出。

---

## 3. 应改项

### M-01｜`resolve` 的返回类型缺覆盖率/阴影标志；阴影依赖 private 且没有参数

- `LyricColors(current, normal, dim, played, sung)` 没有 `coverage` / `needsShadow` 字段，但 §3.4 触发条件是「覆盖率 < 0.90」「层级不可满足」，§4-3 测试要求「覆盖率如实返回」⇒ 需要结果类型（如 `LyricResolution(colors, coverageByRole, needsShadow, scrim)`）。
- `photoTextShadow` 是 `private`（`Theme.kt:751-760`），`PHOTO_LOW_QUALITY_SHADOW_BOOST` 是 private（`:748`）——「复用」需要先改可见性或抽成 `internal` 的 `ShadowSpec` builder。
- 非写真页「触发才加阴影」没有给 **alpha / blur / offset** 数值（写真现有 0.55/14dp/2dp、0.40/10dp、0.30/8dp）。不写死则无法验收、无法单测。
- 「阴影 + 选色后覆盖率仍 < 0.70」按 `score(c)` 的定义算不出来（阴影不改变背景样本）；要么改为「加局部 scrim 后按新样本重新算 coverage」，要么删掉「阴影后」的措辞。
- 还需写死兜底优先级：是「coverage 最大的颜色」还是「第 1 步保留设计主色 + 阴影」，与 §4-3 的「无解 → 保留设计色 + 阴影」对齐。

### M-02｜删 `LocalNasPalette` 覆盖与 `PhotoLyricsWordGateTest` 冲突；`LyricsView` 还有多处直读

- `PhotoLyricsWordGateTest.kt:80-87` 用正则 `palette.copy(primary = accent, karaokeHighlight = photoSungColor(...))`（`:42-46`）**强制要求** `PhotoPortraitStage.kt:224-230` 的调色板覆盖存在。按 §3.5 / §4-2 删除它，这条门禁必红；文档写「PhotoLyricsWordGateTest 的互异门禁**保持不变**并扩展为互异 + 层级」自相矛盾。必须改成断言新契约（`PhotoLyricsTheme` 消费 `LyricColors`；`current` 与 `sung` 可辨且对比 ≥ 3）。
- 删除 `LocalNasPalette` 覆盖后，`LyricsView` 内仍有直读主题色：空歌词提示（`:126/132`）、拖拽指示线 `seekLineColor`（`:293`）、指示时间文字（`:426` 的 `Primary`、`:427` 的 style、`:431` 的 `Surface`）。这些在写真档会从暖橙**回退成主题青色**——方案只说改「歌词色（:349-353）」，要么把指示器一起切到 `LocalLyricsTheme`，要么在文档里写明这是有意变化。
- 基础 `lyricsThemeData()`（`Theme.kt:677-693`）新增 `playedLine` / `sungLine` 的取值也必须写清：`playedLine` 若要保留普通播放页现状应是 `textSecondary.copy(alpha = 0.45f)`，`sungLine` 应是 `palette.karaokeHighlight`；否则 §3.3-2「已播放行必须不透明」会把**普通播放页也改掉**，与 §3.5「普通播放页保持现状」矛盾。`isSeekTarget` 映射到哪个角色（现在用 `Primary`＝当前行色）也应列进 5 态映射表。

### M-03｜K 歌进度线已自带轨道，填充不是「青→蓝渐变」

- `KaraokeProgressLine`（`KaraokePlaybackScreen.kt:618-650`）：`Box.height(2.dp)` 里已有**轨道** `background(NasMusicColors.Hairline)`（`:634-640`）和**纯色**填充 `background(NasMusicColors.Primary)`（`:642-648`）；`ForceDarkPalette` 下分别是 `#2A3A52` 与 `#2DD4BF`。
- 「青色→蓝色渐变」只来自源码里的过时注释（`:399`），不是实现。按文档去「补一条自身轨道」会重复绘制。应改成「复核现有 `Hairline` 轨道在任意压图上的可见性（必要时按极性换半透明黑/白）」，顺带把过时注释改正。

### M-04｜合成公式与变量未定义

- §3.2「叠加方式按绘制顺序乘性叠：`keep = (1-a1)(1-a2)…`」**只对纯黑叠层成立**；K 歌叠层色是 `#0C1222`（`0xCC`=0.8 / `0x99`=0.6，`KaraokePlaybackScreen.kt:358-360`），必须按 §3.1 的 src-over 用真实叠层色算。注：§3.3-1 表里的 K 歌数字（L 0.005–0.134，白 5.70–11.00）与真实 `#0C1222` 合成一致（复算 0.0069–0.1345；白 5.69@bg0.9/α0.6 ~ 10.97@bg0.9/α0.8），数字没毛病，**是公式文字写错了**。
- 未定义：`sample_i` / `w_i`（16 bin 直方图 bin 权重？16×8=128 网格点等权？6 色等权？）；16 bin 直方图用 bin 中点算 `contrastRatio` 的近似误差；`effectiveMid` 是什么；`mix` 在 sRGB 还是线性空间；`p50` 极性阈值；6 色如何套到 16×8 网格；全屏采样是否按 `ContentScale.Crop` 映射（`ImmersiveCoverBackdrop` 还有 `graphicsLayer alpha=0.92` 压在 accent 上，忽略与否要写明）。

---

## 4. 事实与行号核对

| 编号 | 文档位置 | 文档写法 | 实际（`main 61cd5ec`） | 判定 |
|---|---|---|---|---|
| N-01 | §1.2 表 | `BACKDROP_SCRIM_ALPHA` `VinylCover.kt:156` | `VinylCover.kt:155` | ⚠️ 差 1 行 |
| N-02 | §1.3 | `extractAccent` `VinylCover.kt:288-305` | `:287-301` | ⚠️ 范围偏 |
| N-03 | §1.3 | 「只有**拖拽指示器**读 `LocalLyricsTheme.current.normalLine`（`:131`、`:427`）」 | `:131` 是**空歌词提示**的样式；拖拽指示器是 `:427`（颜色 `:426`） | ⚠️ 语义不准 |
| N-04 | §1.2 表 | 写真「白/白 70% 普通行」 | 普通行 `OnArtwork` = 纯白（`Theme.kt:294/735`）；次要行 `OnArtworkSecondary` = 70% 白（`:296/741`） | ⚠️ 写混 |
| N-05 | §3.3-1 表 | 「当前行 40sp **SemiBold**」 | `LyricsView` 的 `Text` 只传 `fontSize`（`:389-400`），未设 `fontWeight`（默认 Normal）；SemiBold 只在 `photoLyricsThemeData` 的 TextStyle 中且不被 `LyricsView` 消费 | ⚠️ 不准 |
| N-06 | §3.3-1 表 | 「已播放行 **22sp**」 | `played` 走颜色、字号走 `near`（`:355-359`）：紧邻当前行的上一行是 **28sp** | ⚠️ 不全 |
| N-07 | §3.0 ② | 「见 §6 待确认」 | §6 标题是「已拍板项（全部关闭）与订正后的实现取舍」，无「待确认」条目 | ⚠️ 指向不存在 |
| N-08 | §3.3-1 表 | 已唱「同当前行 / 3.0」 | 当前行门槛是 **3.5**，「同当前行」与 3.0 不自洽 | ⚠️ 自相矛盾 |
| N-09 | §3.3 / §4-3 | K 歌「白/黄恒定」回归 | 实际未唱候选首位是 `palette.textPrimary` `#E8EDF5`（不是纯白），已唱 `#FFFF00`；K 歌被 `NowPlayingScreen.kt:307` 的 `ForceDarkPalette` 包住恒深色 | ⚠️ 期望值要按实际写 |
| N-10 | §1.2 表 | `DECODE_MAX_PX = 72`、`RADIUS_DIVISOR = 10`（挂在 `CoverBackdropBlurImage.kt:28` 后） | 常量在 `CoverBackdropBlur.kt:16/18`；`CoverBackdropBlurImage.kt` 只是调用 | ⚠️ 文件归属 |
| N-11 | §1.3 | `ThemeContrastTest.kt:36-71` | 28 条 `PairSpec` 在 `:36-69`（计数无误） | ✅ 计数 / ±2 行 |

**已确认正确的重要断言**：`ThemeContrastTest` 28 条 `PairSpec`；`NowPlayingScreen.kt` 5 处 `LyricsView` 行号（757/877/2155/2327/2445）；`PhotoEdgeBackdrop` 6 色位置 `:330-334`；`KaraokePlaybackScreen` 渐变 `0xCC/0x99/0xCC` 与删框位置；`MvPlaybackScreen` 黑框保留；`PhotoPortraitStage.kt` `LyricsScrim` 0.60/0.55/0.72 三个峰值；`AppRoot.kt:460` 沉浸页强制深色（所以沉浸页 `palette.textPrimary=#E8EDF5`、`primary=#2DD4BF`）。

---

## 5. 复算记录（`Theme.kt:337-351` 同一算法）

假设：灰度 sRGB 背景，黑色蒙层按 sRGB 源覆盖合成；有效亮度为 WCAG 相对亮度。

| 场景 | 有效 L | 白字最低对比 | `primary` 最低 | `textPrimary` 最低 |
|---|---|---|---|---|
| 沉浸 0.46 蒙层，背景 0.20–0.80 | 0.0113–0.1564 | 5.09 | 2.73（低于 3.5） | 4.33 |
| 沉浸 0.46 蒙层，背景 0.10–0.90 | 0.0043–0.2013 | 4.18 | 2.24 | 3.55 |
| 沉浸 0.46 蒙层，背景 0.05–0.95 | 0.0021–0.2263 | 3.80 | 2.04 | 3.23 |
| 典型暗底 L=0.05 | 0.05 | 10.5 | 5.64 | 8.93 |
| 写真有效底 L=0.10 | 0.10 | 7.0 | PhotoAccent 2.13 | 5.95 |

- 临界有效底：`PhotoAccent` 过 3.5 需 L ≤ **0.0412**（过 3.0 需 ≤ 0.0564）；`photoSungColor` 过 3.5 可到 L ≤ **0.234**（过 3.0 到 ≤ 0.282）；`#E8EDF5` 过 3.0 可到 L ≤ 0.248。
- `photoSungColor(accent)` = `(0.9947, 0.9704, 0.9649)` ≈ `#FEF7F6`，L=0.9446；与 `#E8EDF5` 对比 **1.11**，与纯白对比 **1.06**。
- 6 色等权样本：`5/6 = 83.33% < 90%` ⇒ `score ≥ 0.90` 只能 6/6。
- 3:4 写真横向（1920×1080，aspect=0.75）：`cleanWidthPx = 810`（0.422W），x=0.5 处 dim ≈ **0.081**（文档假设 0）。
- K 歌 `#0C1222` 叠加复算：bg 0.10 / α0.6 → L 0.0076、白 18.24、黑 1.15；bg 0.90 / α0.6 → L 0.1345、白 5.69；bg 0.90 / α0.8 → L 0.0457、白 10.97。与文档表格数字一致（仅「keep 乘式」措辞错）。
- WCAG 大字线：≥18pt（24px）常规或 ≥14pt（18.66px）粗体；**22sp 常规字重不满足**，属正文 4.5:1 档。

---

## 6. 建议的 v1.3 修订顺序

1. **§3.2**：定义 `ColorSamples` 的样本集合与权重（6 色 × 16×8 网格或按 `buildColorField` 实际权重）；补写真 `fieldColors == null` / 加载期降级；剖面改用 `EdgeBackdrop.cleanWidthPx / cleanHeightPx` 锚点；K 歌叠层改 src-over 真实色；补 Crop 映射口径。
2. **§3.3-2 / §3.3-3**：写真当前行候选去掉 `photoSungColor`，重排「暖系」候选；把 `current`/`sung` 可辨判据从 `≠` 升级为 `contrast ≥ 3`，写死冲突让位规则；定义层级比较量、`p50` 极性阈值与「下调普通行」的可生成候选；`mix` 的空间写清。
3. **§3.3-1 / §6**：修正 22sp 的 WCAG 口径（改 4.5 或明示产品折中）；改准 SemiBold / 28sp 已播放行描述；对齐「同当前行 3.0」。
4. **§3.4 / §4-1 / §4-2**：把 `resolve` 返回类型补 `coverage / needsShadow`；`photoTextShadow` 改可见性或抽公共 builder；给出非写真阴影数值；把「阴影后覆盖率」改成「加 scrim 后重算 coverage」；写死无解兜底优先级。
5. **§3.5 / §4-2**：把 `PhotoLyricsWordGateTest` 改为断言新契约；列全 `LyricsView` 内 5 处直读主题色的去向与基础 `lyricsThemeData()` 的 `playedLine/sungLine` 值；修正 K 歌进度线描述（已有 Hairline 轨道、纯色 Primary）。
6. **§1.2 / §1.3 / §3.0**：按 §4 表逐条校正 N-01…N-11，并更新「变更记录」。
7. 重新跑 `python scripts/kotlin_comment_balance.py`、`./gradlew.bat testDebugUnitTest`（含新增 resolver/BackgroundStats/门禁）、`lintDebug`；提交文档后按共享文档规则同步 `feat/e51-private` 并跑 `python scripts/check_doc_parity.py`。

---

## 7. 覆盖范围与局限

- **已做**：逐条回源码核对 v1.2 全部文件:行号引用；用源码同一 WCAG 函数复算 5 类场景与候选边界；核对位置剖面的实际几何/叠层；核对与 `PhotoLyricsWordGateTest` 的兼容性；核对 `LyricsView` 全部取色点。
- **未做**：未修改任何源码、未跑单测 / lint / 构建、未在真机验收；未抽样真实封面分布（本文档的分布数字是边界推演，不是统计抽样）；未重新评审方案一（结论沿用 v1.2 的否决理由，已核对与源码一致）。
- **工作区提示**：审阅时 `docs/archive/lyrics-contrast-plan.md` 与首轮审阅报告均为**未跟踪文件**（`??`，main 领先 origin 50 个提交）；如需提交，请按所有者约定同步到 `feat/e51-private` 后用 `check_doc_parity.py` 校验。

---

## 变更记录

### v1.0（2026-12-27）
- 对 `lyrics-contrast-plan.md` v1.2 做第二轮完整审阅：核对全部引用与首轮 21 项订正；复算 6 类对比度/边界；提出 5 项必改、4 项应改、11 项事实/行号校正。
