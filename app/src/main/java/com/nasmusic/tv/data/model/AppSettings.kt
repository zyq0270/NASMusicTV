package com.nasmusic.tv.data.model

import com.nasmusic.tv.backend.photo.PhotoScaleMode
import com.nasmusic.tv.BuildConfig
import com.nasmusic.tv.R
import androidx.annotation.StringRes
import com.nasmusic.tv.visualizer.photo.PhotoTransitionId

/**
 * 应用通用设置
 *
 * ⚠️ Gson 前向兼容约束（适用于本类及 data.model 包内所有 Gson 持久化 data class）：
 * 这些实例会经 Gson 序列化进 DataStore / 备份 JSON。新增字段**必须带默认值**，
 * 且不要使用「非空类型 + 无默认值」——Gson 基于反射构造，不会为 Kotlin 非空参数
 * 自动补默认值：用旧数据反序列化新代码会抛异常/置 null，用新数据反序列化旧代码
 * 同样失败。若确需新增无默认字段，必须同时提供 @JsonAdapter 或自定义
 * InstanceCreator / 迁移逻辑。
 */
data class AppSettings(
    /**
     * 旧布尔字段（备份 JSON 字段名不可变）。
     *
     * - 备份导出：写「当前模式 != LIGHT」（SYSTEM 落 true），保证降级安装旧 APK 不突变
     * - 备份导入：仅在 [themeMode] 为 null（老备份没有该字段）时作为迁移依据
     */
    val darkTheme: Boolean = true,
    /**
     * 三态主题模式。
     *
     * ⚠️ **必须可空**：Gson 反序列化老备份时字段缺失 → no-arg 构造器把这里留成 null，
     * 这是「老备份只有 darkTheme」与「新备份显式选了 SYSTEM」的唯一区分手段。
     * 若声明为非空 + 默认 SYSTEM，老备份会被误判成 SYSTEM，用户选过的浅色丢失。
     * 生产链路（`AppPreferences.appSettings`）永远填非空值。
     */
    val themeMode: ThemeMode? = null,
    val autoPlayNext: Boolean = true,
    /** 短曲自动替换开关（v2.39.42，默认关）。 */
    val autoReplaceShortTrack: Boolean = false,
    /** 扩展重解析范围开关（v2.39.42，默认关）：找不到新可播版本时再按歌名搜歌手未标注的同名曲与现场版等变体。 */
    val extendedReloadScope: Boolean = false,
    val defaultPlayMode: PlayMode = PlayMode.SEQUENTIAL,
    val cacheLyrics: Boolean = true,
    val cacheCover: Boolean = true,
    /**
     * 网络音乐默认源，值为 `NetworkMusicManager.services` 的 key（`"meting"` / `"baidu"` /
     * `"jamendo"`），**不再是 `NetworkSource` 枚举**（该枚举已于 v2.39.8 删除：
     * 它只含 `meting`/`alapi`/`jiosaavn`，后两者从来没有实现，而真正实现着的 baidu /
     * jamendo 不在枚举里）。
     *
     * ⚠️ 持久化值可能是已删除源的旧 key（`"alapi"` / `"jiosaavn"`）——
     * 有效性校验在 `NetworkMusicManager.defaultSource` 的 getter（运行期才知道注册了哪些源），
     * ⛔ 不要在这里或 `AppPreferences` 里判。
     */
    val defaultNetworkSource: String = "meting",
    /**
     * Meting 源总开关（默认 true ⇒ 升级后行为不变）。
     *
     * 关 ⇒ 构造期**不注册** `meting` service ⇒ 搜索 / 取链 / 歌单 / 艺人全部不可用；
     * 洛雪取链通道插在 Meting 内部，随之失效（方案 §7.5）。
     */
    val metingEnabled: Boolean = true,
    /**
     * NAS 服务器作为音乐源的开关（v2.39.8，默认 true ⇒ 升级后行为不变）。
     *
     * ⚠️ 与「NAS 是否已连接」是**两件事**：本开关只决定 NAS 参不参与搜索 / 浏览；
     * 没连服务器时开关开着也搜不到任何东西（`backendRegistry.getAdapter()` 为 null）。
     * 关掉它不清连接、也不清凭据，重新打开即恢复。
     */
    val nasMusicEnabled: Boolean = true,
    /**
     * Jamendo 源总开关（默认 true）。
     * ⚠️ **生效 = 本开关 且 Client ID 非空**（未配置 Client ID 时本来就不注册）。
     */
    val jamendoEnabled: Boolean = true,
    /** 【HTTP API】独立源开关（三轮订正，默认关；2026-12-09 更名，持久化键见 AppPreferences） */
    val httpApiEnabled: Boolean = false,
    /**
     * 洛雪取链通道总开关（方案 §8，**默认 false**）。
     *
     * 不是「源」，是 Meting 的第二条取链通道 ⇒ 只影响取链，不影响搜索；
     * Meting 关掉时它必然失效（enhancer 就插在 `MetingApiService` 内部）。
     */
    val lxEnabled: Boolean = false,
    // Meting-API 端点 URL（由 AppPreferences.getMetingApiBaseUrlSync() 提供默认值）
    val metingApiBaseUrl: String = "",
    // MTV 视频搜索端点 URL（由 AppPreferences.getMvApiBaseUrlSync() 提供默认值）
    val mvApiBaseUrl: String = "",
    // 网络歌词酷狗端点 URL（由 AppPreferences.getLyricsKugouBaseUrlSync() 提供默认值）
    val lyricsKugouBaseUrl: String = "",
    // 网络歌词网易云端点 URL（由 AppPreferences.getLyricsNeteaseBaseUrlSync() 提供默认值）
    val lyricsNeteaseBaseUrl: String = "",
    // 可视化频谱主题（18 套效果 + 自动导演模式）
    val visualizerTheme: VisualizerTheme = VisualizerTheme.Default,
    // 可视化画质档位（HIGH / MEDIUM / LOW）
    val visualizerQuality: VisualQuality = VisualQuality.Default,
    // 全局字体字号调整（sp，在当前Theme档位基础上增减，默认0）
    val fontAdjustment: Int = 0,
    // 高质量分离模型自定义下载 URL（空=用默认镜像；国内网络AWS CDN被墙时，可指向自建镜像/NAS）
    val modelDownloadUrl: String = "",
    // 语言设置："system"=跟随系统, "zh"=中文, "en"=English
    val language: String = "system",
    // ── 离线下载（需求 6/7/8/9）──
    val downloadEnabled: Boolean = true,       // 本地下载总开关（关=禁止一切下载，已下载仍可播放）
    val autoDownloadOnPlay: Boolean = false,   // 播放时自动下载
    val autoDownloadLimit: Int = 50,           // 自动下载数量上限（1-5000）
    val downloadLocation: String = "INTERNAL",  // 下载位置（当前仅 INTERNAL，CUSTOM 为 P1 预留）

    // ── 本地音乐（§五，权限瘦身方案）──
    /**
     * 本地音乐总开关（默认 true = 零回归，与历史行为一致）。
     *
     * ⚠️ **只 gate 扫描行为（启动加载缓存 / 增量扫描 / USB 监听）、搜索源（LOCAL）
     * 与 UI 展示**；`_localSongs` 的内容 = Room 全表（含已下载曲目）不受影响
     * （已下载歌曲走应用专属目录，与 `READ_MEDIA_AUDIO` 无关，§5.1-D3）。
     * ⛔ **打开（关→开）是申请音乐权限的唯一触发点** —— 启动时不申请任何权限。
     */
    val localMusicEnabled: Boolean = true,

    // ── 照片墙（§7.3，17 个字段，全部带默认值）─────────────────────────────
    //
    // ⛔ **每个字段都必须有默认值**，这不是风格问题而是**正确性要求**：
    //   本类所有参数都有默认值 ⇒ Kotlin 会额外生成一个**无参构造器**，
    //   Gson 反序列化旧备份（缺这些字段）时走的就是它 ⇒ 缺的字段保持默认值。
    //   一旦有任一参数没有默认值，该无参构造器消失，Gson 会退回 `UnsafeAllocator`
    //   （不调构造器）⇒ **所有字段变成 JVM 默认值**（对象类型为 `null`）
    //   ⇒ 声明为非空的 `visualizerTheme` / `photoWallFixedTransition` 变 `null`
    //   ⇒ 备份导入时 `.name` 抛 NPE。详见 `data/prefs/BackupGson.kt` 的 KDoc。
    //
    // ⚠️ 「外接存储」的**平台相关默认值**（电视 `true` / 手机 `false`，§6.8）不在这里，
    //   而是在 `AppPreferences` 的读取处 —— 数据类的默认值只服务「Gson 构造」这一条路。

    /** 手机端「图库」（原总开关降级而来，§7.4）；**打开才申请照片权限** */
    val photoWallGalleryEnabled: Boolean = false,
    /** 外接存储（USB / SD 卡 / SAF 目录）；⚠️ 实际默认值按平台在 `AppPreferences` 决定 */
    val photoWallExternalEnabled: Boolean = false,
    /** Jellyfin 照片库；需 NAS 在线**且已建照片库** */
    val photoWallJellyfinEnabled: Boolean = false,
    /** 来源均衡：关 = 自然混合（按数量加权）；开 = 每次等概率选来源 */
    val photoWallSourceBalance: Boolean = false,
    /** 外接存储的目录（SAF URI，已 `takePersistableUriPermission`）；空 = 未选 */
    val photoWallDirUri: String = "",
    /** 仅扫常见目录（`DCIM` / `Pictures`）—— **仅电视自动探测时生效** */
    val photoWallCommonDirsOnly: Boolean = true,
    /** 仅显示含人像的照片（需先完成人脸检测） */
    val photoWallFacesOnly: Boolean = false,
    /** 人脸检测是否已完成（进度文案见阶段 11） */
    val photoWallFaceScanDone: Boolean = false,
    /** 随机切换转场（打开 = 每次切换重新抽；关 = 用 [photoWallFixedTransition]） */
    val photoWallRandomTransition: Boolean = true,
    /** 指定转场效果（仅随机关闭时生效）；⚠️ 其**流程模型映射仍生效**（选串行项就走串行） */
    val photoWallFixedTransition: PhotoTransitionId = PhotoTransitionId.CROSSFADE,
    /** 转场时长（300–2000 ms） */
    val photoWallTransitionMs: Int = 700,
    /** 停留时长（3000–30000 ms）；✅ 默认 8.0s（2026-09-23 用户确认） */
    val photoWallHoldMs: Int = 8000,
    /** 画面适配：`CROP` 满屏（裁切）/ `FIT` 完整（留黑边）；**四端均暴露** */
    val photoWallScaleMode: PhotoScaleMode = PhotoScaleMode.Default,
    /** 停留期 Ken Burns 缓慢推近 */
    val photoWallKenBurns: Boolean = true,
    /** 音频反应（默认**关** —— 见 §5.5「不卡节拍」决策） */
    val photoWallAudioReactive: Boolean = false,
    /** 随节拍缩放（受 [photoWallAudioReactive] 控制） */
    val photoWallPulseZoom: Boolean = true,
    /** 随低频呼吸（受 [photoWallAudioReactive] 控制） */
    val photoWallBreathe: Boolean = true
)

/**
 * 可视化效果主题（32 套手动效果，无自动导演档）。
 *
 * ⚠️ 计数口径：[VisualizerTheme.entries] 恒在册（32 项，与 lofi.city / highway.enabled
 * 两个编译期开关无关）；三个开关都关着时**可选**的是 29 套（`selectable()` 的过滤结果）。
 *
 * ⚠️ 其中 [LOFI_CITY] 受编译期开关 `BuildConfig.LOFI_CITY_ENABLED` 控制，
 * **枚举项恒在册**（`entries.size` 与本机/CI 无关），只有 [selectable] 出的列表会过滤它。
 * 方案见 `docs/archive/e51-lofi-city-plan.md` §2.5。
 *
 * [tier] 决定该效果在各画质档位下的可用性，见 [VisualQuality.supports]。
 *
 * @param needsParticleBudget 本效果的渲染器**是否真的读取 `ctx.quality.maxParticles`**。
 *   ⚠️ 它不是"看起来像不像粒子效果"的观感分类，而是一条可核对的事实：
 *   全仓库只有 `BeatFireworkRenderer` / `WorldGlobeRenderer` 两处读该预算，其余效果的
 *   开销与它无关（2026-10-05 删掉 9 个效果后重数；原名单里的 `ParticleTextRenderer` /
 *   `PlasmaFlowRenderer` 随其效果一同删除）。
 *   门控只消费 ADV 档上的该值（ULTRA 档由 [VisualQuality.allowFramebuffer] 决定），
 *   ULTRA 的粒子效果照实标注是为了让该字段本身可读。
 *   背景见 `docs/technical-overview.md`。
 */
enum class VisualizerTheme(
    /** 显示名资源 ID（本地化展示用） */
    @StringRes val displayNameRes: Int,
    /** 中文显示名（数据用途，如搜索词/持久化；UI 展示走 [displayNameRes]） */
    val displayName: String,
    val tier: Tier,
    val ordinalLabel: String,
    val needsParticleBudget: Boolean = false
) {
    CIRCULAR_RING(R.string.visualizer_theme_circular_ring, "圆形频谱环", Tier.BASIC, "05"),
    LIQUID_GRID(R.string.visualizer_theme_liquid_grid, "液态网格", Tier.ADV, "13"),
    BEAT_FIREWORK(R.string.visualizer_theme_beat_firework, "节拍烟花", Tier.ADV, "14", needsParticleBudget = true),
    LIQUID_RIPPLE(R.string.visualizer_theme_liquid_ripple, "液态涟漪", Tier.ADV, "15"),
    MATRIX_RAIN(R.string.visualizer_theme_matrix_rain, "数字雨", Tier.ADV, "16"),
    CONSTELLATION(R.string.visualizer_theme_constellation, "星座", Tier.ADV, "17"),
    // ⛔ E23「歌词点阵」（`"23"`）已于 2026-11-07 下线为**独立主题**：它的画面就是
    //    E53「歌词舞台」的**子模式 0**（`DotMatrixSubRenderer` 委托同一个渲染器）⇒
    //    保留两个入口只会让用户看到两份一模一样的东西。
    //    渲染器**不删**（仍是子模式 0 的实现），只把主题入口收进 E53；
    //    老用户存过的 `"LYRICS_DOT_MATRIX"` 见 [LEGACY_MAP] ⇒ 回落到 E53。
    HYPNOTIC_FUNCTION(R.string.visualizer_theme_hypnotic_function, "催眠", Tier.BASIC, "25"),
    ORBITAL_RINGS(R.string.visualizer_theme_orbital_rings, "太阳系", Tier.ADV, "29"),
    RADAR_GRID(R.string.visualizer_theme_radar_grid, "雷达", Tier.BASIC, "30"),
    CONCENTRIC_GEARS(R.string.visualizer_theme_concentric_gears, "齿轮", Tier.BASIC, "33"),
    LIGHT_BEAMS(R.string.visualizer_theme_light_beams, "光轴", Tier.BASIC, "35"),
    MOLECULE(R.string.visualizer_theme_molecule, "分子", Tier.BASIC, "37"),
    /**
     * 千里江山（第 50 个效果，E50）
     *
     * 视觉：移植自 [LingDong-/shan-shui-inf](https://github.com/LingDong-/shan-shui-inf)（MIT）
     * 的无限滚动水墨山水。分块流生成（mountplanner + chunkloader），每块唯一、永不重复。
     * 8 层合成：L0 绢底 / L1 远雾 / L2 中景山 / L2′ 轮廓光 / L3 近景山 / L4 江水 / L5 尘 / L6 印章。
     * 音乐驱动：整体能量→滚动速度，频谱→各层透明度调制。
     *
     * ## 归 [Tier.ADV] + `needsParticleBudget = false`（方案 `docs/archive/e50-qianli-jiangshan-plan.md` §二 209–215 行）
     * 档位上如实标注「比 BASIC 重」（6 层平铺 blit + 8 类烘焙位图），但本效果一个粒子都不画、
     * ⛔ 不读 `ctx.quality.maxParticles`（数量只按 `fx.level` 三档表调）⇒ 第 4 参是可核对的事实。
     * [VisualQuality.supports] 的 `ADV -> !needsParticleBudget || maxParticles > 0` 因此恒为真，
     * 三档全部可选（含 LOW）。
     * ⚠️ 别误标 `true`：那会让 LOW 档「能渲染却不可选，切走即永久回不来」（2026-10-01 用户裁决修掉的那类缺陷）；
     * ⚠️ 也别改挂 ULTRA —— 本效果不用帧缓冲，与 `allowFramebuffer` 无关。
     *
     * ⚠️ 若日后渲染器真的读取 `ctx.quality.maxParticles`（例如改用预算控光尘数量），
     * `ParticleBudgetGateTest` 的源码扫描会与本标注对撞 ⇒ 必须同步改成 `true`。
     *
     * 编号取 `"50"`：E51 像素城市占 `"51"`、E52 旷野公路占 `"52"`，`"50"` 正是空出来的那个号
     * （`docs/archive/e51-lofi-city-plan.md` §2.5 早已把 50 预留给千里江山）。
     *
     * 致谢：核心视觉算法移植自 LingDong Huang 的开源项目，感谢作者。
     */
    QIANLI_SCROLL(R.string.visualizer_theme_qianli_scroll, "千里江山", Tier.ADV, "50", needsParticleBudget = false),

    VINTAGE_TV(R.string.visualizer_theme_vintage_tv, "怀旧", Tier.BASIC, "38"),

    /**
     * 照片墙（第 39 个效果，§7.5）
     *
     * ⚠️ 归 [Tier.ADV]：照片双缓冲 + 转场叠加在老设备上风险高。
     * 但本效果**没有粒子** ⇒ [needsParticleBudget] 为 false，故 `VisualQuality.LOW` **提供**它
     * （2026-09-23 用户裁决，内存由解码降级兜住：LOW = RGB_565 + 长边 1280）。
     *
     * ⚠️ 本效果**不一定出现在 [selectable] 里** —— 三来源开关全关时被过滤掉（§7.4）。
     */
    PHOTO_WALL(R.string.visualizer_theme_photo_wall, "照片墙", Tier.ADV, "39"),

    /**
     * DNA 双螺旋（第 40 个效果）
     *
     * 视觉：一条自由弯曲的 DNA 双螺旋缎带蜿蜒于画面中央 —— 青/紫双骨架绕中心
     * Catmull-Rom 样条反相螺旋、4 色碱基对横档连接，深空星野底（同「太阳系」风格）。
     *
     * 归 [Tier.ADV]，但**不**标注 [needsParticleBudget]（渲染器不读 `maxParticles`，
     * 骨架 / 碱基对 / 星野的规模都是常量）⇒ 三档均可选，与数字雨同理。
     * 无照片墙式特殊门控 —— [selectable] 恒含本项，三来源开关不影响。
     */
    DNA(R.string.visualizer_theme_dna, "DNA 双螺旋", Tier.ADV, "40"),

    /**
     * 世界（第 41 个效果）
     *
     * 视觉：一颗缓慢呼吸的星球 —— Robinson 投影的世界陆地轮廓（预抽取内嵌，按画质分 3 档
     * 精度）+ 32 座城市光点（大小/亮度按机场年旅客吞吐量 Tier 1–4 分级）+ 按真实航空客流
     * 规模生成的动态大圆航线（主干 + 支线层次）。叠加真实 UTC 晨昏线、极淡星野、径向渐变
     * 与暗角。音乐分频段驱动：整体能量→轻微缩放、低频→轮廓呼吸、中频→航线密度/弧高、
     * 高频→尾迹与光晕；拍点分层（弱/中/强）分别驱动 Tier4 闪烁 / Tier3 支线 / Tier1 主干
     * + 涟漪。⛔ 不渲染任何文字、标签、数据面板，也不响应任何触摸。
     *
     * **归 [Tier.ULTRA] ⇒ 只有最高画质档（[VisualQuality.HIGH]）提供本效果**（2026-10-07
     * 所有者裁决）。`supports()` 对 ULTRA 的门槛是 `allowFramebuffer`，该字段只有 HIGH 为
     * `true` ⇒ MEDIUM / LOW 一律不提供。
     *
     * ⚠️ **为什么从 ADV 提到 ULTRA**（这是一次真实故障后的取舍，不是分级调高）：
     * 本效果是全 App **唯一**走 WebView + WebGL 的渲染器。2026-10-06 在创维 9R54_G8S
     * （Android 5.1.1 / 系统 WebView = Chrome 39）上精确定位到：该 WebView 被 Compose
     * `AndroidView` 承载时**只画出第一帧，之后永不更新**——普通 2D canvas 同样不上屏，
     * 而 JS 侧一切正常（frames 持续增长、画布回读有真实像素、`screencap` 却是精确
     * (0,0,0)）。已排除 `preserveDrawingBuffer` / `LAYER_TYPE_SOFTWARE`（后者直接
     * `Error creating WebGL context`）/ `onResume` 三条路。详见
     * `docs/archive/e41-tv-blackscreen-fix-plan.md`。
     *   ⇒ 观感最好的一版**保留**（手机上完美显示），老旧设备上则**黑屏**；
     *     把本效果限定在最高档，是让「能显示它的设备」与「该用最高档的设备」尽量重合，
     *     而不是让用户在低档设备上切到一个黑屏效果。
     * ⛔ 由 ULTRA 门控带来的取舍：MEDIUM 用户不再能在列表里看到 E41（`needsParticleBudget`
     *   标注**照实保留**，渲染器确实读 `maxParticles`，`ParticleBudgetGateTest` 的源码扫描
     *   仍要求它为 true）。
     *
     * **音频源复用既有分析层**（[com.nasmusic.tv.visualizer.AudioFrame]），
     * ⛔ 不新增 `RECORD_AUDIO` 权限、不用 `AudioRecord`/`Visualizer` ——
     * 与其余 40 套效果同源，零新增权限、零新增依赖。
     */
    WORLD(R.string.visualizer_theme_world, "世界", Tier.ULTRA, "41", needsParticleBudget = true),

    /**
     * 星空星轨（第 42 个效果）
     *
     * 视觉：长曝光星轨照片的母题 —— 深蓝天幕（5 段垂直渐变）+ 绕**天极**自转的同心弧星轨
     * + 真实的**时间曝光拖尾**（自有 ping-pong 累积缓冲 + 指数衰减）+ 近黑地景剪影
     * （起伏山脊 + 一棵枯树，地面占底部 1/4）。⛔ **画面中不出现任何人物剪影**。
     *
     * 频率 → 环绕天极的**弧半径**（低音贴天极、高音外扩，半径指数 `t^0.72` 向极聚密）；
     * 幅值 → 弧的**扫掠角 / 线宽 / 亮度**；鼓点（`bassRaw` + `beat`）→ 极点闪光 + 沿同心圆弧
     * 抛射的切向流星；段落响度（`sectionEnergy`）→ 天色向亮蓝紫偏移；`pulse` → 静音时的
     * 辉光呼吸（⛔ 静音**不全黑**，仍可见缓慢自转的星场与残迹）。
     *
     * 归 [Tier.ADV]（双缓冲像素回绘与照片墙同风险档）但**刻意标注
     * [needsParticleBudget] = false** —— 这是该字段唯一被消费的可核对事实：本效果
     * [com.nasmusic.tv.visualizer.renderers.StarrySkyRenderer] **一个粒子都不画**，
     * 拖尾是两张**固定尺寸**的 `ImageBitmap`（按 `fx.level` 三档 1280 / 960 / 640 降分辨率），
     * 规模与 `ctx.quality.maxParticles` 毫无关系；柱数恒读 `frame.spectrum.size`。
     * ⇒ [VisualQuality.supports] 的 ADV 分支恒为 true，**三档画质全部可选**（含 LOW：
     * LOW 只把缓冲宽降到 640 并把弧线隔柱取样，视觉效果保留）。
     *
     * **不**门控 [VisualQuality.allowFramebuffer]（同照片墙的取舍）：门控后默认 MEDIUM
     * 档恒无拖尾，效果就退化成一块星空衬底、失去「长曝光」本体。
     */
    STAR_TRAILS(R.string.visualizer_theme_star_trails, "星空星轨", Tier.ADV, "42", needsParticleBudget = false),

    /**
     * 海边（第 43 个效果）
     *
     * 视觉：俯拍一条俯冲的海岸线 —— 上半屏是**离岸渐远**的深水（底色竖向渐变 + 低分辨率
     * 水体场 + 粼光/焦散网），下半屏是**烘焙好的干沙**；一条**离散浪队列**（`WAVE_POOL`
     * 个槽位）自外海向岸推进，把白浪带一路推上滩，抵滩后**与退水并行**地淡出（泡沫原地
     * 淡出、水线在自适应时长里回退），露出**逐列记忆的湿沙**与退水残沫，再按逐列干燥
     * 时间常数收干。另有沙滩小螃蟹横穿（纯装饰、不参与任何模拟量）。
     *
     * ## ⛔ 归 [Tier.BASIC] 的理由（§3.4）
     * - [VisualQuality.supports] 的现行规则（2026-10-01 用户裁决）是
     *   `ADV -> !needsParticleBudget || maxParticles > 0`。本效果**一个粒子都不画**、
     *   ⛔ **不读** `ctx.quality.maxParticles` ⇒ 即便标 `false` 也是三档全可见；
     *   而 `BASIC -> true` 是**无条件**分支，语义上也更准确 —— 它真的「什么都不消耗」。
     * - ⛔ **不要**由此推断 `allowFramebuffer`：`ULTRA -> allowFramebuffer`，而本效果
     *   **不用帧缓冲**（全部是矢量绘制 + 尺寸变化时烘焙的位图），故与该字段无关。
     *
     * ## ⛔ 第 4 参 `needsParticleBudget = false` 是**可核对的事实**，不是观感分类
     * 全仓库只有 `BeatFireworkRenderer` / `WorldGlobeRenderer` 两处真读该预算（见本枚举
     * KDoc；2026-10-05 删掉 9 个效果后重数）。本效果所有「数量」都是**编译期
     * 常量**（浪槽位 [com.nasmusic.tv.visualizer.renderers.SeasideWaves.WAVE_POOL] = 6、
     * 飞沫 180 点、残沫 52 点、浪花手指 30 根、水洼 16 个），逐帧按 `fx.level` 分档而
     * **不按粒子预算分档**；频谱柱数亦恒读 `frame.spectrum.size`。
     * ⚠️ 因为 [tier] 是 BASIC，[VisualQuality.supports] 的 BASIC 分支**根本不看**这一项 ——
     * 写成 `true` 也不会有任何行为差异。仍显式写 `false`：它是关于渲染器的真话，
     * 且一旦日后有人把它改挂 ADV，这一项必须已经是对的。
     *
     * **不**门控 [VisualQuality.allowFramebuffer]（§3.4 末条）。
     */
    SEASIDE(R.string.visualizer_theme_seaside, "海边", Tier.BASIC, "43", needsParticleBudget = false),

    /**
     * 明月（第 44 个效果，方案 `docs/archive/moonlit-visualizer-plan.md`）
     *
     * 视觉：俯临一片静海的月夜 —— 分界线固定在画面 0.64 高度（⛔ 不同于 E43 那条"浪能冲上来"
     * 的岸线），上方是**真实月相**的圆盘（月面贴图 + 三层嵌套相位阴影，相位由天文算法按系统
     * 日期算出，⛔ 不是随机的阴晴圆缺），外围 1~3 层月晕；烟缕状云场横渡，⛔ **只有近层参与
     * 遮挡记账**；下方海面是一条月**光柱**与逐条粼光浪脊，云遮月时水面亮度与盘体同源地压暗。
     *
     * ## 归 [Tier.ADV] + `needsParticleBudget = false`（§2.2）
     * 档位上如实标注"比 BASIC 重"（7 层绘制 + 一次位图烘焙），但本效果**一个粒子都不画**、
     * 粼光划与云的**数量**逐帧按 `fx.level` 分档而非按 `maxParticles` ⇒ 第 4 参是**可核对的事实**。
     * [VisualQuality.supports] 的 `ADV -> !needsParticleBudget || maxParticles > 0` 因此恒为真，
     * **三档全部可选**（含 LOW）。⚠️ 别误标 `true`：那会让 LOW 档「能渲染却不可选，切走即永久
     * 回不来」；也别改挂 ULTRA —— 本效果**不用帧缓冲**，与 `allowFramebuffer` 无关。
     *
     * ⚠️ 若日后渲染器真的读取 `ctx.quality.maxParticles`，`ParticleBudgetGateTest` 的源码扫描
     * 会与本标注对撞 ⇒ 必须同步改成 `true`。
     *
     * `"44"` 是空闲编号（E41 的旧 2D 版已删，编号留空位不回收）。
     */
    MOONLIT(R.string.visualizer_theme_moonlit, "明月", Tier.ADV, "44", needsParticleBudget = false),

    /**
     * 迷雾之战 · 雾中三脚巨影（第 46 个效果，方案 `docs/archive/e46-tripod-fog-plan.md`）
     *
     * 视觉：低机位贴地视角，浓雾里一台**三脚巨影**从远处走来 —— 三条弓形渐变腿按**距离**驱动步态
     * （⛔ 按时间 ⇒ 滑步），机身是甲壳 + 顶罩 + 前下腺囊的一体轮廓（R28：腺囊是甲壳自身的一道鼓包，
     * ⛔ 不是吊在腹缘外的独立球），腹下悬垂缆须在抓取段拎起地面的人（R18，⭐ 复用同一束当抓取器官）。
     * 雾是**逐图元距离混合**（`fogOf`，⛔ 不是一层全屏雾片），人被雾"吞"进去而不是叠在雾上。
     * 三套手写剧本按纪元轮转（R29）：V0 贴身掠过（两次穿越相机平面）/ V1 正面逼近 / V2 侧向横穿。
     *
     * ## 归 [Tier.ADV] + `needsParticleBudget = false`（§2.2）
     * 档位上如实标注"比 BASIC 重"（11 层绘制 + 4 类位图烘焙），但本效果**一个粒子都不画**：
     * 火星短划、人群剪影、建筑、雾条全部是**编译期常量表 + 固定容量缓冲**（R12：⛔ 每帧 `sort`），
     * 逐帧按 `fx.level` 分档而非按 `maxParticles` ⇒ 第 4 参是**可核对的事实**。
     * [VisualQuality.supports] 的 `ADV -> !needsParticleBudget || maxParticles > 0` 因此恒为真，
     * **三档全部可选**（含 LOW）。⚠️ 别误标 `true`：那会让 LOW 档「能渲染却不可选，切走即永久
     * 回不来」；也别改挂 ULTRA —— 本效果**不用帧缓冲**（全部矢量 + 尺寸变化时烘焙的位图）。
     *
     * ⚠️ 若日后渲染器真的读取 `ctx.quality.maxParticles`，`ParticleBudgetGateTest` 的源码扫描
     * 会与本标注对撞 ⇒ 必须同步改成 `true`。
     *
     * `"46"` 是空闲编号（E45 留空不占位，E41 的旧 2D 版已删）。
     */
    TRIPOD_FOG(R.string.visualizer_theme_tripod_fog, "迷雾之战", Tier.ADV, "46", needsParticleBudget = false),
    /**
     * E47「雪松」：漫天大雪 + 中右侧落雪大树 + 树下有人（完全静止、雪落肩）+ 阴天模糊太阳。
     * 纯 Canvas 2D，⛔ WebView/three.js（TV 上死）。分帧烘焙预算 [SnowCedarBakes.BAKE_BUDGET_MS] ms。
     */
    SNOW_CEDAR(R.string.visualizer_theme_snow_cedar, "雪松", Tier.ADV, "47", needsParticleBudget = false),

    /**
     * E49「鸟群 · 掠过荒野」（方案 `docs/archive/e49-birds-flock-plan.md`，原型
     * `docs/archive/e49-birds-flock-preview.html` 已过视觉闭环 + harness 三档全绿）。
     *
     * 视觉：**天空压倒性**（鸟群是主体，画面本体在 3/4 画幅以上）、地面只占底部 1/5、
     * **地平线固定**（只读锚点，⛔ 不受鸟群包围盒影响）+ 底部带**极缓慢横向视差**
     * （树带 ≈6 px/s，"盯着看十秒才确认它在动"）。运动由 **Boids 模型**产生（Reynolds 1987）：
     * 拓扑 top-7 邻居（Ballerini 2008，⛔ 不是半径判据）+ 三规则间接式 steering +
     * curl 风场（无散度 ⇒ 读作风）+ 侧倾波（滚入:滚出 = 2:1，StarDisplay）；
     * 鸟用**动态剪影**（4 个飞行深度层 + 1 个停栖层，同层同 α 同色），**部分鸟停树后再起飞**
     *（停栖状态机：进近寻的 → 落栖 → 停够时长错峰起飞）。
     *
     * ## 归 [Tier.ADV] + `needsParticleBudget = false`（§十二）
     * 档位上如实标注"比 BASIC 重"（11 层绘制 + 6 张程序化烘焙位图），但本效果**一个粒子都不画**、
     * 鸟数只按档位表（LOW 200 / MEDIUM 400 / HIGH 600）调数量、⛔ 不读 `maxParticles` ⇒ 第 4 参是
     * **可核对的事实**。[VisualQuality.supports] 的 `ADV -> !needsParticleBudget || maxParticles > 0`
     * 因此恒为真，**三档全部可选**（含 LOW）。⚠️ 别误标 `true`；也别改挂 ULTRA —— 本效果**不用帧缓冲**。
     *
     * ⚠️ 若日后渲染器真的读取 `ctx.quality.maxParticles`（例如改用预算控数量），
     * `ParticleBudgetGateTest` 的源码扫描会与本标注对撞 ⇒ 必须同步改成 `true`。
     *
     * `"48"` 已由 E48「大漠 · 孤烟」占用（见 [DESERT_SMOKE]）；
     * `"45"` 空置（E45 留空不占位）。合批：每深度层一条 Path 一次 fill，op 数与鸟数**无关**（§5.1）。
     */
    BIRDS_FLOCK(R.string.visualizer_theme_birds_flock, "鸟群", Tier.ADV, "49", needsParticleBudget = false),

    /**
     * E48「大漠 · 孤烟」（方案 `docs/archive/e48-desert-smoke-plan.md`，原型
     * `docs/archive/e48-desert-smoke-preview.html` 已过视觉闭环）。
     *
     * 视觉：暖红天幕（⭐ 天顶不是最亮）+ 一枚被最远一道沙脊切掉的落日 + **很多沙丘重叠**
     * （5/7/9 张画布按 `fx.level` 分档，组内遮挡发生在**烘焙期** ⇒ 逐帧每组 1 次 blit）
     * + 一柱**直上**的孤烟（`puffR`/`smokeAlpha` 是 `u` 的纯函数 ⇒ T4/T5 判据可直调）
     * + 一队**从右到左横穿**的骆驼（脚线压在中景沙丘脊线之下 ⇒ 后画的沙丘把腿吃掉，
     * 遮挡**只**由图层顺序产生，⛔ 没有专门的裁切/遮罩代码）。
     *
     * ## 归 [Tier.ADV] + `needsParticleBudget = false`（§2.2）
     * 档位上如实标注"比 BASIC 重"（14 类一次性位图 + 全屏逐像素 `grade`），但本效果
     * **一个粒子都不画**：烟丝是 12 张贴图的 blit、驼队是 1 张贴图的 blit、浮沙带是
     * `ImageShader(Repeat)` 的 1 op/带，数量只按档位表调、⛔ 不读 `maxParticles`
     * ⇒ 第 4 参是**可核对的事实**。[VisualQuality.supports] 的
     * `ADV -> !needsParticleBudget || maxParticles > 0` 因此恒为真，**三档全部可选**（含 LOW）。
     * ⚠️ 别误标 `true`；也别改挂 ULTRA —— 本效果**不用帧缓冲**（`grade` 是普通位图，
     * 不是 `RenderNode`/离屏层）。
     *
     * ⚠️ 若日后渲染器真的读取 `ctx.quality.maxParticles`，`ParticleBudgetGateTest` 的源码扫描
     * 会与本标注对撞 ⇒ 必须同步改成 `true`。
     *
     * `"48"` 是 E48 的预留编号（自 E49 立项起即为它留着）；`"45"` 空置（E45 留空不占位）。
     * 分帧烘焙预算 [DesertSmokeBakes.BAKE_BUDGET_MS] ms，`grade` **最后**烘（覆盖层，缺失画面仍完整）。
     */
    DESERT_SMOKE(R.string.visualizer_theme_desert_smoke, "大漠孤烟", Tier.ADV, "48", needsParticleBudget = false),

    /**
     * E51「像素城市」（方案 `docs/archive/e51-lofi-city-plan.md`）
     *
     * 逐场景移植 loficities.com 的像素城市动画，跑在自建的低分辨率像素引擎上
     * （480×270 离屏画布 → 最近邻放大满屏，⛔ 不用 WebView/WebGL —— 电视上已证实不可用）。
     *
     * ## 归 [Tier.ADV] + `needsParticleBudget = false`（方案 D-c）
     * 每帧一次全屏 blit + 若干光晕贴图，工作量与 [MOONLIT] / [DESERT_SMOKE] 同构，故标 ADV；
     * 但**一个粒子都不画**、⛔ 不读 `ctx.quality.maxParticles` ⇒ LOW 档**照常提供**本效果
     * （场景自己按 [VisualizerTheme] 之外的 `MOTION_FPS` 降帧，⛔ 不按档位摘掉效果）。
     *
     * ## ⚠️ 编译期双变体：在册但可能不可选
     * 本效果只在**本机 release**（`local.properties` 里 `lofi.city=true`）出现；
     * GitHub Actions 的公开 release 缺省 `false`，此时 [selectable] 过滤掉它、
     * [com.nasmusic.tv.visualizer.VisualizerRendererFactory.create] 也会回落默认效果。
     * ⛔ 枚举项本身**必须照常声明**（`entries.size`、双语字符串门禁、预算门禁都按声明计数）。
     */
    LOFI_CITY(R.string.visualizer_theme_lofi_city, "像素城市", Tier.ADV, "51", needsParticleBudget = false),

    /**
     * E52「阔野公路」（方案 `docs/archive/e52-highway-opengl-plan.md`）
     *
     * 把 Slow Roads 的观感搬进频谱效果：CPU 核逐行移植（已逐位对账），
     * 渲染走**原生 OpenGL ES**（自写 GL 管线 + 上游 GLSL 原样编译），
     * ⛔ 不用 WebView / WebGL / AGSL。换歌即换环境（三阶段雾白过场）。
     *
     * ## 归 [Tier.ADV] + `needsParticleBudget = false`
     * 场景自己按 renderScale / LOD 档降级，⛔ 不读 `ctx.quality.maxParticles`
     * ⇒ LOW 档**照常提供**本效果（与 [LOFI_CITY] / [DESERT_SMOKE] 同构）。
     *
     * ## ⛔ 编译期双变体：与 [LOFI_CITY] 同规矩
     * 受 `BuildConfig.HIGHWAY_ENABLED` 控制（`local.properties` 的 `highway.enabled=true`）。
     * 枚举项本身**必须照常声明**（`entries.size`、双语字符串门禁、
     * 预算门禁都按声明计数）。
     */
    HIGHWAY(R.string.visualizer_theme_highway, "旷野公路", Tier.ADV, "52", needsParticleBudget = false),

    /**
     * E53「歌词舞台」
     *
     * 一个主题内含 5 个**手动切换**的歌词子模式：
     *  0 歌词点阵（NASMusicTV E23 原创，复用现有 `LyricsDotMatrixRenderer`）
     *    —— ⛔ E23 已于 2026-11-07 作为**独立主题**下线（被本主题吸收 ⇒ 见 [LEGACY_MAP]）
     *  1 逐字行光（移植自 Folia `classic`）
     *  2 全屏纵览（移植自 Folia `fume` —— 整曲版面 + 相机变换）
     *  3 倾斜律动（移植自 Folia `tilt`）
     *  4 分栏引导（移植自 Folia `partita`）
     *
     * 上下键 / 手势上下滑动切换子模式；
     * ⛔ **仅手动切换** —— 不自动定时切换、不随歌曲切换、不随段落/副歌切换。
     * 子模式序号持久化在 `AppPreferences.lyricsStageModeOrdinal`。
     *
     * ## 归 [Tier.ADV] + `needsParticleBudget = false`
     * 子模式 0 的粒子数按效果自己的档位表（E23 的 `capacityForTier`），
     * ⛔ 不读 `ctx.quality.maxParticles` ⇒ LOW 档**照常提供**本效果。
     * 子模式 2（全屏纵览）需要整曲版面 + 相机变换 ⇒ 只在 HIGH 档提供；
     * LOW/MEDIUM 档由子渲染器自行降级到「逐字行光」。
     */
    LYRICS_STAGE(R.string.visualizer_theme_lyrics_stage, "歌词舞台", Tier.ADV, "53", needsParticleBudget = false),

    /**
     * E54「生态地球」——移植自 `docs/archive/globe-present.html`（150 棵树 / 19 只动物 / 山脉 /
     * 龙卷风 / 三层云 / 极光 / 流星 / 四季），与 E41「世界」**并列**的两个独立场景。
     *
     * 实现走 WebView + WebGL（three.js r160），宿主 = `EcoGlobeRenderer`；
     * 页面与资产在 `assets/eco-globe/`，三份 ES5 库**直接复用** E41 的 `assets/globe/`。
     * 方案与改造清单见 `docs/archive/eco-globe-webview-plan.md`。
     *
     * ## 归 [Tier.ULTRA] + `needsParticleBudget = false`
     * - **ULTRA**：与 E41 同档（`ULTRA -> allowFramebuffer`，而 `allowFramebuffer` 只有
     *   HIGH 画质档为 true）⇒ 本效果**只在 HIGH 档提供**，与 E41 完全一致。
     *   ⚠️ 电视若把画质设成 HIGH，本主题仍会被选中且仍然黑屏 —— 这是 WebView 宿主的
     *   **既有问题**（§10.215），⛔ 本主题不做设备门控（与 E41 现状保持一致）。
     * - **false**：数量（150 树 / 19 动物 / 40 鸟 / 150 微尘 …）全部写死在 JS 侧的
     *   `CONFIG` 里，渲染器**不读** `ctx.quality.maxParticles` ⇒ 按
     *   `ParticleBudgetGateTest` 的判据必须标 `false`。
     *
     * ⚠️ 序号 `"54"` 是落地时按 `entries` 现场核对的（当时最大占用是 `"53"`），
     * 新增效果请往后顺延，⛔ 不要复用空号。
     */
    ECO_GLOBE(R.string.visualizer_theme_eco_globe, "生态地球", Tier.ULTRA, "54", needsParticleBudget = false),

    /**
     * 「街机合集」—— 一个**自动演示**的街机效果（无需任何按键即可持续运行）。
     *
     * 内含**魂斗罗全 8 关**（`ContraBot` 是验收硬条件，方案 §4.5 / §4.10 D3）。
     * 渲染走**原生 OpenGL ES**（GLSurfaceView + 单张运行时图集 + 一次 draw call），
     * ⛔ 不用 WebView / WebGL（与 C1/C2 一致）。
     *
     * ⭐ 2026-11-10 所有者裁定「魂斗罗应当是公开的、在 main 分支下的」⇒ **本效果已整体公开**：
     * 渲染器源码（`visualizer/arcade/`）、图集（`assets/e54_arcade/contra_atlas.png`）、关卡内容
     * 与 6 个测试都在 `main` 上 ⇒ 公开构建**默认带**该效果（编译期开关 `BuildConfig.ARCADE_ENABLED`
     * 由 Gradle 属性 `arcade.enabled` 控制，**缺省 true**；显式写 `arcade.enabled=false` 才裁掉）。
     * ⚠️ 与 E51「像素城市」/ E52「旷野公路」方向相反 —— 那两个的实现 ⛔ 不随仓库外发，故缺省 false。
     * 枚举项本身**必须照常声明**（`entries.size`、双语字符串门禁、预算门禁都按声明计数）。
     * 素材出处与许可事实见 `docs/archive/e54-sprite-attribution.md`。
     *
     * ## 归 [Tier.ADV] + `needsParticleBudget = false`
     * - **ADV**：与 E51/E52 同档（两者同样标 `false` ⇒ 三档全可用）。
     * - **false**：渲染器**不读** `ctx.quality.maxParticles` ⇒ 按
     *   `ParticleBudgetGateTest` 的判据必须标 `false`。
     *   ⚠️ 渲染器在 `visualizer/arcade/`（不在 `ParticleBudgetGateTest` 的扫描目录里，
     *   方案 §4.2 G7b）⇒ 若日后真的读取预算，必须把 arcade 目录纳入扫描并改标注为 `true`。
     *
     * ## 编号 `"55"` = **E55 街机合集**（✅ 2026-11-10 所有者裁定「按已开发完成代码中既有的现实来确认」）
     * 调研文档曾把「自动玩街机游戏合集」自编号为 E54，而 `"54"` 已被 `ECO_GLOBE`「生态地球」
     * 占用并随 v2.39.14 发布（改号会让老用户看到编号跳变）⇒ 本效果取自然空号 `"55"`，
     * ⛔ 不改回 `"54"`（方案 §0.0）。
     *
     * ⚠️ **移植件 / 自建件的区分**（方案 §0.1）：sim 层的状态机形状参照上游
     * `MikeWuPing/UEFI_Contra`（仓库内无 LICENSE 文件，README 自称 MIT）；
     * **渲染层、全部 8 关地形、敌人布点、boss、bot 决策均为本项目原创**（GPL v3）。
     *
     * 方案与落点分工见 `docs/archive/e54-contra-porting-plan.md`。
     */
    ARCADE_GAMES(R.string.visualizer_theme_arcade_games, "街机合集", Tier.ADV, "55", needsParticleBudget = false),

    /**
     * E56「磁带」：复古卡带录音机频谱。
     *
     * 视觉参照 `docs/archive/cassette-tape.html`；VU 由 `AudioFrame` 三频段真值驱动（含机械惯性），
     * 走带按键可经遥控器上/下 + 确认键聚焦操作（`CassetteTransport` 由舞台识别）。
     *
     * 归 `Tier.BASIC` + `needsParticleBudget = false`：纯 Canvas 绘制，
     * ⛔ 不读 `ctx.quality.maxParticles`，三档画质均可选。
     */
    CASSETTE_TAPE(R.string.visualizer_theme_cassette, "磁带", Tier.BASIC, "56"),

    /**
     * E57「灯塔」：海上灯塔，从黄昏到暴风雨夜，**180 s（3 分钟）一循环**（所有者 2026-12-04 裁定；
     * 原型是 30 s，本效果把**叙事时间** ×6，动态元素仍按实时走 —— 见方案 §2.9）。
     *
     * 视觉参照 `docs/archive/灯塔频谱效果开发方案.md`（原型：`docs/archive/海上灯塔 · 从黄昏到暴风雨夜.html`）。
     * 原生 OpenGL ES 3.0 逐行移植：14 段着色器字符串（4 段公共头 + 10 段编译单元）拼成 **8 个 program**、
     * 7 个 pass、6 个帧缓冲（含 1 个深度纹理）、64³ 3D 噪声纹理。
     *
     * ## 归 [Tier.ULTRA] 的理由（⛔ 与 E41/E54 的 WebView 理由不同）
     * 本效果是全 App 唯一的 **3D 体积渲染**：体积云 44 步 raymarch × 4 步次表面散射、
     * Ocean 8 波 Gerstner、光束锥 24 步内散射、深度重建。目标机（PowerVR G6110）
     * 必须靠 `L ≤ 1.0` 的 4 档阶梯（1.000 / 0.851 / 0.694 / 0.538，§9.2）+ 低分辨率 sky/refl 才可能跑到可接受帧率 ⇒ MEDIUM / LOW 上提供它
     * 等于提供一块幻灯片。`supports()` 的 ULTRA 分支 = `allowFramebuffer`，
     * 只有 HIGH 为 true ⇒ 三档里只有 HIGH 能选到它。
     *
     * ## `needsParticleBudget = false`（可核对的事实）
     * 渲染器**不读** `ctx.quality.maxParticles`：雨/云/雾的采样数与渲染分辨率由
     * 自有 `LighthouseQuality`（4 档，按像素量）决定，与粒子预算无关。
     * ⚠️ 若日后改为「用 maxParticles 控雨量」，`ParticleBudgetGateTest` 的源码扫描会与
     * 本标注对撞 ⇒ 必须同步改成 true。
     */
    LIGHTHOUSE(R.string.visualizer_theme_lighthouse, "灯塔", Tier.ULTRA, "57", needsParticleBudget = false),

    /**
     * E58「午夜窗雨」：雾玻璃上的雨滴 + 窗外失焦的城市 / 森林光斑（夜雨）。
     *
     * 视觉参照 `docs/archive/Midnight Window — rain on glass.html`（原型为 2D canvas + 离屏合成，
     * 无 WebGL / 第三方库）。本效果用原生 Canvas 2D 逐层重写：
     * 静态底图（1/7 降采样放大）+ bokeh 光斑（`ADD`）+ 雾面（`DST_OUT` 挖洞 / `DST_IN` 合成）
     * + 水珠层 + 雨滴折射（`BitmapShader` 翻转缩小副本）。
     *
     * 频谱映射（M1–M5，全在 `RainAudioMap` 的纯函数里）：
     * 段落能量 → 雨强；`beat && bassRaw > 0.35` → 额外闪电；频谱空间桶 → 光斑亮度；
     * `pulse` → 自动擦玻璃周期；`treble` → 水珠率。**静音时全部回到原型基线**（雨强 0.55、
     * 亮度 1.0、无音频闪电 / 加速），场景由 `songId` 的稳定哈希决定且不受音频影响。
     *
     * ## 归 [Tier.ADV] + `needsParticleBudget = false`
     * 900 滴是**常量对象池**，渲染器⛔ 不读 `ctx.quality.maxParticles`；开销来自 5 类离屏位图的
     * 像素量，由自有 `RainQuality`（三档 DPR / 池上限 / sweep 周期）承担 ⇒ 三档画质全部可选。
     * ⚠️ 若日后改成「用 `maxParticles` 控雨滴数」，`ParticleBudgetGateTest` 的源码扫描会与本标注
     * 对撞 ⇒ 必须同步改 `true`（该测试的扫描根是 `renderers` / `photo`，本效果在独立包 `rain/`
     * 不在扫描范围，标注仍按事实写 `false`）。
     *
     * ⚠️ 与 E52/E55/E57 不同：本效果**不是 View 型**，没有编译期开关（D1=A），
     * 公开包默认带它。
     */
    RAIN_ON_GLASS(R.string.visualizer_theme_rain_on_glass, "午夜窗雨", Tier.ADV, "58", needsParticleBudget = false),

    /**
     * E59「林溪木屋」：胡桃木圆底座上的微缩溪畔木屋（三维微缩立体模型）。
     *
     * 视觉：溪流 / 池塘、水车、板岩屋顶、石烟囱、森林、睡莲、栈桥、划艇、炊烟、花粉。
     * 全部贴图运行时程序化烘焙，零外部资产；**WebView 承载原型 three.js 页面**（View 型，
     * `ForestCabinRenderer`；`forest/` 下的 GLSurfaceView + OpenGL ES 3.0 栈是早期手写实现，
     * 当前未接线、仅单测引用）。
     *
     * 频谱映射（12 条，全在 `forest/ForestCabinAudioMap` 的纯 Kotlin 里）：低频→波幅/窗光，
     * 中频→流速/树摆，高频→波光/花粉，节拍→窗光脉冲 + 涟漪环，`sectionEnergy`→炊烟/天光；
     * 频谱 64 柱→溪面顺流漂移的光纹（本效果的「频谱本体」）。静音时 12 条全部归零 ⇒ 原型基线。
     *
     * ## 归 [Tier.ADV] + `needsParticleBudget = false`
     * 花粉 150 / 炊烟 18 / 涟漪 4 环都是固定池，⛔ 不读 `ctx.quality.maxParticles`；
     * 负担来自几何与填充率。WebView 路线按 `VisualQuality` 调 three.js 像素比（HIGH 默认 DPR /
     * MEDIUM 封顶 1 / LOW 0.75）；`ForestCabinQuality` 的 5 档阶梯属于未接线的 GLES 栈 ⇒ 三档画质全部可选。
     *
     * 编号 `"59"`：E58「午夜窗雨」占 `"58"`。
     */
    FOREST_CABIN(R.string.visualizer_theme_forest_cabin, "林溪木屋", Tier.ADV, "59", needsParticleBudget = false),

    /**
     * E60「雨后青城山」：B 站 Toy 山路的 WebView 移植（频谱驱动巡航 + 切歌换天气）。
     * 方案：`docs/archive/e60-qingcheng-trail-plan.md`
     *
     * ⛔ 电视端不可用：WebView = Chrome 39 解析不了 `?.`/`??`，且被 Compose 承载时只画首帧
     * （`docs/technical-overview.md` §10.215）—— 与 E41/E54 同病，按所有者 2026-12-18 裁决
     * **不额外兼容**。
     */
    QINGCHENG_TRAIL(R.string.visualizer_theme_qingcheng, "雨后青城山", Tier.ULTRA, "60", needsParticleBudget = false),
    ;

    /** 效果分级：决定画质档位可用性 */
    enum class Tier { BASIC, ADV, ULTRA }

    companion object {
        val Default: VisualizerTheme = CIRCULAR_RING

        /** 历史枚举名 → 新主题。老用户 DataStore 存的是旧名，需平滑迁移 */
private val LEGACY_MAP = mapOf(
        "COLOR_FLOW" to CIRCULAR_RING,
        "NEON_PULSE" to CIRCULAR_RING,
        "SONIC_TERRAIN" to CIRCULAR_RING,
        "CIRCULAR_NEBULA" to CIRCULAR_RING,
        "CLASSICAL_WAVE" to CIRCULAR_RING,
        // AUTO_DIRECTOR 档已删除：老用户存过该值时回落到默认效果。
        // 与 fromKey 末尾 fallback 行为一致，显式写出是为了固化该迁移意图。
        "AUTO_DIRECTOR" to CIRCULAR_RING,
        // 以下 11 个效果已从效果库移除：老用户存过的值回落到默认 CIRCULAR_RING
        "IMMERSIVE_BLOOM" to CIRCULAR_RING,
        "RADIAL_BURST" to CIRCULAR_RING,
        "PARTICLE_STORM" to CIRCULAR_RING,
        "PARTICLE_GALAXY" to CIRCULAR_RING,
        "MIRROR_KALEIDO" to CIRCULAR_RING,
        "PRISM_HOLO" to CIRCULAR_RING,
        "AURORA" to CIRCULAR_RING,
        "VECTOR_WAVES" to CIRCULAR_RING,
        "PULSING_POLYGONS" to CIRCULAR_RING,
        "BAUHAUS_SHAPES" to CIRCULAR_RING,
        "FERMAT_SPIRAL" to CIRCULAR_RING,
        // 以下 9 个效果已于 v2.38.2 从效果库移除（30 → 21）：同样回落到默认
        // CIRCULAR_RING。⛔ `fromKey` 末位 fallback 本就等价，补进来是为了
        // 与上一批 11 个保持同一份「迁移意图」清单，并让
        // `docs/visualizer-effects-list.md` 的说明继续成立。
        "TUNNEL_FLY" to CIRCULAR_RING,
        "FREQUENCY_MOUNTAIN" to CIRCULAR_RING,
        "GALAXY_SPIRAL" to CIRCULAR_RING,
        "SPECTRO_WATERFALL" to CIRCULAR_RING,
        "PARTICLE_TEXT" to CIRCULAR_RING,
        "PLASMA_FLOW" to CIRCULAR_RING,
        "ORIGAMI_POLY" to CIRCULAR_RING,
        "STAIRCASE_WAVE" to CIRCULAR_RING,
        "FRACTAL_TREE" to CIRCULAR_RING,
        // ⛔ 以下 2 个效果已于 2026-11-07 从效果库移除（所有者裁决）：同样回落到默认
        // CIRCULAR_RING。⛔ 主题持久化**按枚举名**（不是 ordinal）⇒ 删除枚举项不会
        // 挪动任何存活主题的 `ordinalLabel`，但老用户存过这两个名字时仍要能解析出
        // 一个**能画出来**的效果 ⇒ 必须登记在这里（否则 `fromKey` 的末位 fallback
        // 虽然也回落到 Default，但那是「碰巧等价」；显式登记 = 固化迁移意图）。
        "ECG_WAVE" to CIRCULAR_RING,
        "MILKDROP_FEEDBACK" to CIRCULAR_RING,
        // E23「歌词点阵」于 2026-11-07 被 E53「歌词舞台」**吸收**（E53 的**子模式 0**
        // 就是点阵本身）⇒ 老用户存过的 `"LYRICS_DOT_MATRIX"` 回落到 **E53**（不是默认效果）：
        // 画面不变（同一个渲染器），只是入口从「一个独立主题」变成「歌词舞台的第 0 个子模式」。
        // ⛔ 与上面两条不同：它们没有更贴近的后继者 ⇒ 只能回落到默认 CIRCULAR_RING。
        "LYRICS_DOT_MATRIX" to LYRICS_STAGE,
    )

        fun fromKey(key: String?): VisualizerTheme =
            entries.find { it.name == key }
                ?: LEGACY_MAP[key?.uppercase()]
                ?: Default

        /**
         * 可手动选择的效果（无自动档；用户选了哪个就恒定显示哪个）。
         *
         * @param photoWallAvailable 三来源开关之「或」（[com.nasmusic.tv.visualizer.photo.PhotoWallAvailability]）。
         *   三个全关 ⇒ [PHOTO_WALL] **不出现在列表里**：指示器上没有它，
         *   左右键也切不到它（`VisualizerViewModel.step()` 用的是同一份列表）。
         *
         * ⛔ **刻意不给默认值** —— 三个调用点必须显式表态，避免日后漏传导致
         * 「三开关全关时左右键切到一个画不出东西的空效果上」。
         *
         * ⚠️ [LOFI_CITY] 另受编译期开关过滤，见 [publishable]（方案 §2.5-A）。
         */
        fun selectable(photoWallAvailable: Boolean): List<VisualizerTheme> =
            if (photoWallAvailable) ALL else WITHOUT_PHOTO_WALL

        /**
         * 双变体收口 A：公开版（`BuildConfig.LOFI_CITY_ENABLED == false`，即 CI 缺省）里
         * [LOFI_CITY] 从**所有可选列表**中消失。
         *
         * 这是「没有这个效果」而不是「有但坏了」：工厂的 `availableThemes()` 完全委托本列表，
         * 指示器、左右键、`VisualizerViewModel.step()` 共用同一份 ⇒ 公开版根本切不到它。
         * ⚠️ 光堵这一处不够 —— 备份 JSON 里存过 `"visualizerTheme": "LOFI_CITY"` 的话
         * [fromKey] 仍会按枚举名解析成功（开关不影响声明），所以
         * [com.nasmusic.tv.visualizer.VisualizerRendererFactory.create] 还有第二道回落。
         */
        private fun publishable(list: List<VisualizerTheme>): List<VisualizerTheme> {
            val base = if (BuildConfig.LOFI_CITY_ENABLED) list else list.filterNot { it == LOFI_CITY }
            val withHighway = if (BuildConfig.HIGHWAY_ENABLED) base else base.filterNot { it == HIGHWAY }
            // 「街机合集」（E55）：实现已公开入仓 ⇒ 缺省 true 时它在公开版里**可选**；
            // 只有显式把 arcade.enabled 设为 false 才把它整个过滤掉（逃生阀，不是常态）。
            return if (BuildConfig.ARCADE_ENABLED) withHighway else withHighway.filterNot { it == ARCADE_GAMES }
        }

        /** 全部效果（含 [PHOTO_WALL]）—— 预生成，避免每次调用重新 `filter` 分配 */
        private val ALL: List<VisualizerTheme> = publishable(entries)

        /** 三来源全关时的列表 —— 预生成，同上 */
        private val WITHOUT_PHOTO_WALL: List<VisualizerTheme> =
            publishable(entries.filter { it != PHOTO_WALL })
    }
}

/**
 * 可视化画质档位。
 *
 * @param barCount         渲染柱数
 * @param glowLayers       辉光层数
 * @param trail            是否启用拖尾残影
 * @param maxParticles     粒子上限（0 = 禁用粒子效果）
 * @param gridCols/gridRows 液态网格密度
 * @param allowFramebuffer 是否允许帧缓冲回绘（MilkDrop 类效果需要）
 */
enum class VisualQuality(
    val barCount: Int,
    val glowLayers: Int,
    val trail: Boolean,
    val maxParticles: Int,
    val gridCols: Int,
    val gridRows: Int,
    val allowFramebuffer: Boolean
) {
    HIGH(64, 3, true, 350, 32, 18, true),
    MEDIUM(64, 2, true, 150, 24, 14, false),
    LOW(32, 1, false, 0, 16, 10, false),
    ;

    fun supports(theme: VisualizerTheme): Boolean = when (theme.tier) {
        VisualizerTheme.Tier.BASIC -> true
        // （2026-10-01 用户裁决，取"方案 C"）ADV 的门槛是**该效果是否真消耗粒子预算**，
        // 不再是"它是不是 ADV"。原先用 `maxParticles > 0` 当 ADV 代理条件是语义错配：
        // 数字雨 / 星座 / DNA / 照片墙…一颗粒子都不画，却被代理条件挡在 LOW 档之外
        // （表现为"能渲染却不可选"，切走即永久回不来）。
        // 照片墙（2026-09-23 用户裁决）没有粒子、内存由解码降级兜住（LOW = RGB_565 + 长边 1280），
        // ⇒ 该裁决现在由同一条规则自然成立，不再需要特例分支。
        VisualizerTheme.Tier.ADV -> !theme.needsParticleBudget || maxParticles > 0
        VisualizerTheme.Tier.ULTRA -> allowFramebuffer
    }

    companion object {
        val Default: VisualQuality = MEDIUM

        fun fromKey(key: String?): VisualQuality =
            entries.find { it.name.equals(key, ignoreCase = true) } ?: Default
    }
}
