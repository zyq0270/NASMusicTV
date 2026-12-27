package com.nasmusic.tv.ui.theme

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ColorScheme
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.ShapeDefaults
import androidx.tv.material3.Shapes
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import androidx.tv.material3.lightColorScheme

/**
 * 主题调色板 —— 深浅两套 token 的唯一真源。
 *
 * 业务界面**不要**直接引用 [NasPalettes.Dark] / [NasPalettes.Light]：
 * 一律走 [NasMusicColors] 的 composable getter。允许直接引用的只有三类：
 * `ui/theme/` 内部、`ForceDarkPalette` 强制深色区（频谱舞台）、
 * 以及由调用方注入颜色的纯绘制类。
 */
@Immutable
data class NasPalette(
    val isLight: Boolean,
    // 背景
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    // 主色
    val primary: Color,
    val onPrimary: Color,
    val secondary: Color,
    /** 主按钮聚焦强调（原 PrimaryBright） */
    val primaryEmphasis: Color,
    // 文字
    val textPrimary: Color,
    val textSecondary: Color,
    // 歌词
    /** 逐字歌词的「已唱」高亮：深色保持纯黄，浅色用品牌次色的深阶藏蓝（与青绿同属冷色系） */
    val karaokeHighlight: Color,
    // 边框
    val border: Color,
    /** 扁平化描边：对 surface1 ≥1.8 / 对 surface2 ≥1.6（深/浅各自都要过，E40） */
    val hairline: Color,
    val hairlineStrong: Color,
    // 状态
    val danger: Color,
    val onDanger: Color,
    val warning: Color,
    val onWarning: Color,
    val success: Color,
    // 焦点
    val focusRing: Color,
    // glow / accent
    val accentGlow: Color,
    val accentGlowStrong: Color,
)

/**
 * 深色 = 现有线上值（**冻结**）；浅色 = 品牌青绿派生（对比度由 `ThemeContrastTest` 断言）。
 *
 * ⚠️ 深色 hex 除 `onPrimary` / `onDanger` / `onWarning`（新增的语义容器前景）外，
 * 一律不得改动 —— 深色回归是本次改造的硬约束。
 */
object NasPalettes {

    val Dark = NasPalette(
        isLight = false,
        background = Color(0xFF0C1222),
        surface = Color(0xFF162032),
        surfaceVariant = Color(0xFF1E2D42),
        primary = Color(0xFF2DD4BF),
        onPrimary = Color(0xFF0C1222),
        secondary = Color(0xFF60A5FA),
        primaryEmphasis = Color(0xFF5EEAD4),
        textPrimary = Color(0xFFE8EDF5),
        textSecondary = Color(0xFF8899B0),
        karaokeHighlight = Color(0xFFFFFF00),
        border = Color(0xFF2A3A52),
        hairline = Color(0xFF3A4F6B),
        hairlineStrong = Color(0xFF4A5A72),
        danger = Color(0xFFF87171),
        onDanger = Color(0xFF0C1222),
        warning = Color(0xFFFBBF24),
        onWarning = Color(0xFF0C1222),
        success = Color(0xFF34D399),
        focusRing = Color(0xFF2DD4BF),
        accentGlow = Color(0x262DD4BF),
        accentGlowStrong = Color(0x4D2DD4BF),
    )

    val Light = NasPalette(
        isLight = true,
        background = Color(0xFFF3F5F9),
        surface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFE7ECF3),
        primary = Color(0xFF0F766E),
        onPrimary = Color(0xFFFFFFFF),
        secondary = Color(0xFF1D4ED8),
        primaryEmphasis = Color(0xFF115E59),
        textPrimary = Color(0xFF0F172A),
        textSecondary = Color(0xFF475569),
        karaokeHighlight = Color(0xFF1E3A8A),
        border = Color(0xFFCBD5E1),
        hairline = Color(0xFFAAB9CC),
        hairlineStrong = Color(0xFF94A3B8),
        danger = Color(0xFFB91C1C),
        onDanger = Color(0xFFFFFFFF),
        warning = Color(0xFFB45309),
        onWarning = Color(0xFFFFFFFF),
        success = Color(0xFF047857),
        focusRing = Color(0xFF0F766E),
        accentGlow = Color(0x1F0F766E),
        accentGlowStrong = Color(0x330F766E),
    )
}

/** 当前调色板（默认深色，保证未包裹主题的预览/测试不会崩） */
val LocalNasPalette = staticCompositionLocalOf { NasPalettes.Dark }

/**
 * 系统栏（状态栏 / 底部导航栏）底色：与顶栏、底部导航的 `surface` 同色，
 * 让系统栏区域和前后条连成一片（`themes.xml` 继承的 Material 默认是纯黑，不写就永远黑）。
 *
 * ⚠️ 浅色底的前提是系统能把图标刷成深色：`FLAG_LIGHT_STATUS_BAR` 需 API 23、
 * `FLAG_LIGHT_NAVIGATION_BARS` 需 API 26。够不到门槛时**退回深色底** ——
 * 本项目 minSdk 22，白图标压白底等于看不见。
 */
fun systemBarSurfaceColor(darkTheme: Boolean, lightIconsSupported: Boolean): Color =
    if (darkTheme || !lightIconsSupported) NasPalettes.Dark.surface else NasPalettes.Light.surface

/** 状态栏底色（图标可否刷深由 API 等级决定） */
fun statusBarSurfaceColor(darkTheme: Boolean): Color =
    systemBarSurfaceColor(darkTheme, Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)

/** 底部导航栏底色（图标可否刷深由 API 等级决定） */
fun navigationBarSurfaceColor(darkTheme: Boolean): Color =
    systemBarSurfaceColor(darkTheme, Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)

/**
 * 项目级别的颜色系统（与 HTML index.html 中的 CSS 变量一一对应）。
 *
 * 全部属性为 **composable getter**：1228 处 `NasMusicColors.X` 调用点零改动，
 * 在组合期自动读当前调色板。代价是非组合上下文（`remember` / `DrawScope` /
 * 顶层 `val`）会**编译失败**，必须把读取上提到 `@Composable` 作用域 —— 这是特性，
 * 不是缺陷（见 `docs/archive/light-theme-plan.md` §2.3）。
 */
object NasMusicColors {
    // 背景
    val Background: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.background
    val Surface: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.surface
    val SurfaceVariant: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.surfaceVariant

    // 全屏弹窗（Quick Dial 拨盘等）
    /**
     * 模态遮罩：深色 = 70% 黑（`0xB3000000`）；浅色 = **70% 白（`0xB3FFFFFF`）**。
     * 两档 alpha 故意取同一个 `0xB3`：同一套观感，只是底色反相。
     *
     * ⛔ 浅色下不能沿用黑色遮罩 —— 会把整页压成灰色蒙版、深色正文对比度骤降
     * （2026-11-24 第一轮反馈：「整个背景发灰，不应该有灰色，应该在白色窗口下变半透明」）。
     * ⛔ 也不要往白遮罩上加 alpha（第 10 轮曾用 90% 白）—— 透光只剩 10%，
     * 下层页面被遮得一干二净（2026-11-24 第二轮反馈：「背景透明度不够，下层内容看不到」）。
     */
    val DialogScrim: Color
        @Composable @ReadOnlyComposable get() =
            if (LocalNasPalette.current.isLight) Color(0xB3FFFFFF) else NasOverlayColors.DialogScrim

    /**
     * 弹窗底衬：深色沿用 Background 28%（在遮罩之上再压暗一层，拨盘文字更「贴」）；
     * **浅色 = 透明**。
     *
     * ⛔ 浅色下底衬不能有任何 alpha：这一层写在 `padding(horizontal = 20.dp)` 之内，
     * 比全屏遮罩窄 40dp ⇒ 中间一块 + 两侧各一条，两种白叠出「背景不是一体」的错位色块
     * （2026-11-24 第二轮反馈：「中间有个浅灰块，两侧都有浅灰条」）。
     */
    val DialogPanel: Color
        @Composable @ReadOnlyComposable get() =
            if (LocalNasPalette.current.isLight) {
                Color.Transparent
            } else {
                LocalNasPalette.current.background.copy(alpha = 0.28f)
            }
    // 主色
    val Primary: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.primary
    /** 主色实底上的前景（⛔ 不要再用 TextPrimary / 纯黑纯白） */
    val OnPrimary: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.onPrimary
    val Secondary: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.secondary
    /** 主按钮聚焦强调（原 PrimaryBright） */
    val PrimaryBright: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.primaryEmphasis
    // 文字
    val TextPrimary: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.textPrimary
    val TextSecondary: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.textSecondary
    // 歌词
    /** 逐字歌词的「已唱」高亮（⛔ 不要再用 Color.Yellow，浅色白底不可读） */
    val KaraokeHighlight: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.karaokeHighlight
    // 边框
    val Border: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.border
    /** 描边：卡片边界、分组线（⛔ 装饰，不设 3:1 门槛，只要求 ≥1.8，见 ThemeContrastTest） */
    val Hairline: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.hairline
    /** 强描边：分隔线、选中未聚焦描边 */
    val HairlineStrong: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.hairlineStrong
    // 状态
    val Danger: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.danger
    /** 危险色实底上的前景 */
    val OnDanger: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.onDanger
    val Warning: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.warning
    /** 警告色实底上的前景 */
    val OnWarning: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.onWarning
    val Success: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.success
    // 焦点
    val FocusRing: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.focusRing
    // glow / accent
    val AccentGlow: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.accentGlow
    val AccentGlowStrong: Color
        @Composable @ReadOnlyComposable get() = LocalNasPalette.current.accentGlowStrong
}

/**
 * 常用渐变 — 例如进度条、背景遮罩、渐隐 mask。
 *
 * 颜色全部从**当前**调色板派生，浅色主题自动跟随。
 */
object NasMusicBrushes {
    val topFadeMask: Brush
        @Composable @ReadOnlyComposable get() = Brush.verticalGradient(
            colors = listOf(NasMusicColors.Background.copy(alpha = 0.8f), Color.Transparent)
        )
    val bottomFadeMask: Brush
        @Composable @ReadOnlyComposable get() = Brush.verticalGradient(
            colors = listOf(Color.Transparent, NasMusicColors.Background.copy(alpha = 0.8f))
        )
    val overlayGradient: Brush
        @Composable @ReadOnlyComposable get() = Brush.verticalGradient(
            colors = listOf(
                NasMusicColors.Background.copy(alpha = 0.85f),
                NasMusicColors.Background
            )
        )
}

/**
 * 内容遮罩色（**不随主题变**）。
 *
 * 封面 / 视频上的黑纱与白字必须恒为这套值：若跟随主题，浅色模式会把
 * 「白字压作品图」变成深字压图或白底白字，两向都不可读。
 * §6 光学走查时，业务文件里的 `Color.Black/White` 要么归类到这里，要么换成主题 token。
 */
object NasOverlayColors {
    /** 作品图上的强遮罩（底部文字区） */
    val ArtworkScrimStrong = Color(0xCC000000)
    /** 作品图上的弱遮罩（渐变起始） */
    val ArtworkScrimSoft = Color(0x66000000)
    /** 作品图上的主文字 */
    val OnArtwork = Color(0xFFFFFFFF)
    /** 作品图上的次要文字 */
    val OnArtworkSecondary = Color(0xB3FFFFFF)
    /** 模态弹窗遮罩（Dialog 系统窗口层，不随主题变） */
    val DialogScrim = Color(0xB3000000)
}

/**
 * 写真模式高亮色：暖橙（目标稿目测 `#E4684C`，实机取色待回填）。
 *
 * ⛔ 刻意**不进 [NasPalette]**：写真模式的当前行 / 强调色恒为暖橙（决策 Q3：默认固定暖橙，
 * 不跟随写真主色）。塞进调色板会变成「深浅两套主题各出一个橙」，也会让 P2 的
 * 「跟随写真主色」开关无处落脚 —— 那时只需把该开关读到的颜色传进
 * [photoLyricsThemeData] / `PhotoLyricsTheme` 的 `accent` 参数即可。
 */
val PhotoAccent: Color = Color(0xFFE4684C)

/**
 * 写真档逐字「已唱」色：把当前行色向白提亮的比例。
 *
 * 审查 M13：0.45 时 #E4684C → #F0AC9C 对比度仅约 1.74:1（低于 3:1）；
 * 提到 0.95 后约 3.1:1，电视远距离也能分辨逐字推进。
 */
private const val PHOTO_SUNG_LIGHTEN = 0.95f

/**
 * 写真档逐字模式「已唱」字的高亮色（2026-12-19 真机反馈修复）。
 *
 * 逐字模式下 `LyricsView` 的当前行底色 = 调色板 `primary`，已唱覆盖层 = `karaokeHighlight`。
 * `PhotoLyricsTheme` 此前把两者都换成 [PhotoAccent] ⇒ 两色相同，逐字推进完全看不见、
 * 看起来就是逐行高亮（真机反馈：「写真模式歌词总是逐行显示」）。
 * 现在已唱色取当前行色向白提亮 95%（#E4684C → 约 #FEF7F6），与未唱底色可区分且对比度 ≥ 3:1。
 *
 * @param accent 当前行色（默认 [PhotoAccent]；若将来跟写真主色取色，传入同一个 accent 即可）
 */
fun photoSungColor(accent: Color = PhotoAccent): Color = Color(
    red = accent.red + (1f - accent.red) * PHOTO_SUNG_LIGHTEN,
    green = accent.green + (1f - accent.green) * PHOTO_SUNG_LIGHTEN,
    blue = accent.blue + (1f - accent.blue) * PHOTO_SUNG_LIGHTEN,
    alpha = accent.alpha,
)

/** WCAG 2.x 相对亮度（sRGB 分量）。 */
internal fun relativeLuminance(c: Color): Float {
    fun lin(v: Float): Float =
        if (v <= 0.03928f) v / 12.92f
        else Math.pow(((v + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
    return 0.2126f * lin(c.red) + 0.7152f * lin(c.green) + 0.0722f * lin(c.blue)
}

/** WCAG 对比度（1..21）：前景/背景两色，审查 M13 的护栏判据。 */
internal fun contrastRatio(a: Color, b: Color): Float {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    val hi = maxOf(la, lb)
    val lo = minOf(la, lb)
    return (hi + 0.05f) / (lo + 0.05f)
}

/** 在指定调色板下强制渲染子树（频谱舞台 / 照片墙专用） */
@Composable
fun ForceDarkPalette(content: @Composable () -> Unit) {
    val scheme = remember { colorSchemeFor(NasPalettes.Dark) }
    val lyrics = remember { lyricsThemeData(NasPalettes.Dark) }
    CompositionLocalProvider(
        LocalNasPalette provides NasPalettes.Dark,
        LocalLyricsTheme provides lyrics
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes,
            content = content
        )
    }
}

object NasMusicDimens {
    val PaddingSmall = 8.dp
    val PaddingMedium = 16.dp
    val PaddingLarge = 24.dp
    val PaddingXLarge = 40.dp
    val CornerRadius = 12.dp
    val CoverSize = 200.dp
    val CoverSizeLarge = 360.dp
}

/**
 * 字号分级系统
 *
 * 所有字号统一归入 8 个档位，每个档位对应手机/TV 两套数值：
 * - 手机端保持设计稿原始值
 * - TV 端统一 +12sp（比手机端大 12 号，适配大屏）
 *
 * 使用方式：直接引用 FontSize.XX，例如 Text(fontSize = FontSize.Body)
 * 或通过 Composable 函数获取设备适配值：FontSize.body()
 */
/** 全局字体字号调整量（sp）。用户在设置中增减，正值放大、负值缩小。 */
val LocalFontAdjustment = androidx.compose.runtime.staticCompositionLocalOf { 0 }

object FontSize {
    // 档位 1: Caption（注释、徽章、最小文字）
    val Caption = 12.sp        // 手机
    val CaptionTv = 18.sp      // TV = 12 + 6

    // 档位 2: Small（次要文字、设置值、按钮小字）
    val Small = 14.sp
    val SmallTv = 20.sp        // TV = 14 + 6

    // 档位 3: Body（正文、列表项、主要文字）
    val Body = 17.sp
    val BodyTv = 23.sp         // TV = 17 + 6

    // 档位 4: Button（按钮文字、标签）
    val Button = 19.sp
    val ButtonTv = 25.sp       // TV = 19 + 6

    // 档位 5: Subtitle（副标题、卡片标题、对话框标题）
    val Subtitle = 23.sp
    val SubtitleTv = 29.sp     // TV = 23 + 6

    // 档位 6: Title（大标题、歌词普通行）
    val Title = 27.sp
    val TitleTv = 33.sp        // TV = 27 + 6

    // 档位 7: Display（展示文字、歌词当前行、大数字）
    val Display = 33.sp
    val DisplayTv = 39.sp      // TV = 33 + 6

    // 档位 8: DisplayLarge（超大展示）
    val DisplayLarge = 41.sp
    val DisplayLargeTv = 47.sp // TV = 41 + 6

    /** 根据当前设备返回对应档位的字号（含用户全局字体调整） */
    @Composable
    fun caption(): TextUnit = adjustedSize(Caption, CaptionTv)
    @Composable
    fun small(): TextUnit = adjustedSize(Small, SmallTv)
    @Composable
    fun body(): TextUnit = adjustedSize(Body, BodyTv)
    @Composable
    fun button(): TextUnit = adjustedSize(Button, ButtonTv)
    @Composable
    fun subtitle(): TextUnit = adjustedSize(Subtitle, SubtitleTv)
    @Composable
    fun title(): TextUnit = adjustedSize(Title, TitleTv)
    @Composable
    fun display(): TextUnit = adjustedSize(Display, DisplayTv)
    @Composable
    fun displayLarge(): TextUnit = adjustedSize(DisplayLarge, DisplayLargeTv)
}

/** 根据设备与用户全局字体调整量，计算最终字号 */
@Composable
private fun adjustedSize(phone: TextUnit, tv: TextUnit): TextUnit {
    val adjustment = LocalFontAdjustment.current
    val base = if (LocalPhoneCompact.current) phone else tv
    return if (adjustment == 0) base else (base.value + adjustment).sp
}

/**
 * 扁平化排版角色层（FINAL-SPEC §2.4 / §3.5）。
 *
 * 包装 [FontSize] 的 `*()`（已含 TV/手机差分与 [LocalFontAdjustment] 用户缩放），
 * 业务页面优先用 [Display] / [Title] / [Body] / [Meta] / [Label] 表达层级，
 * 而不是散写 `fontSize = FontSize.xxx()`。
 * 数字（时长 / 码率 / 统计）用 `.withTnum()` 加等宽数字特性。
 */
object FlatType {
    val Display: TextStyle
        @Composable get() = AppTextStyle(FontSize.displayLarge(), FontWeight.Bold, NasMusicColors.TextPrimary)

    val Title: TextStyle
        @Composable get() = AppTextStyle(FontSize.subtitle(), FontWeight.SemiBold, NasMusicColors.TextPrimary)

    val Body: TextStyle
        @Composable get() = AppTextStyle(FontSize.body(), FontWeight.Normal, NasMusicColors.TextPrimary)

    val Meta: TextStyle
        @Composable get() = AppTextStyle(FontSize.small(), FontWeight.Normal, NasMusicColors.TextSecondary)

    val Label: TextStyle
        @Composable get() = AppTextStyle(
            FontSize.caption(),
            FontWeight.Medium,
            NasMusicColors.TextSecondary,
            letterSpacing = 0.6.sp,
        )
}

@Composable
private fun AppTextStyle(
    size: TextUnit,
    weight: FontWeight,
    color: Color,
    letterSpacing: TextUnit = 0.sp,
): TextStyle = TextStyle(
    fontSize = size,
    fontWeight = weight,
    color = color,
    letterSpacing = letterSpacing,
)

/** 等宽数字（时长 / 码率 / 统计数字不抖动）—— FINAL-SPEC §2.4。 */
fun TextStyle.withTnum(): TextStyle = copy(fontFeatureSettings = "tnum")

/**
 * 按钮文字颜色系统
 *
 * 统一管理按钮在不同状态下的文字颜色：
 * - 默认（未选中）：TextPrimary，确保可读性
 * - 聚焦：Primary，视觉反馈
 * - 按下：Primary，与聚焦一致
 * - 禁用：TextSecondary，降低视觉权重
 */
object ButtonColors {
    /** 默认（未选中）文字颜色 */
    val DefaultContent: Color
        @Composable @ReadOnlyComposable get() = NasMusicColors.TextPrimary

    /** 聚焦时文字颜色 */
    val FocusedContent: Color
        @Composable @ReadOnlyComposable get() = NasMusicColors.Primary

    /** 按下时文字颜色 */
    val PressedContent: Color
        @Composable @ReadOnlyComposable get() = NasMusicColors.Primary

    /** 禁用时文字颜色 */
    val DisabledContent: Color
        @Composable @ReadOnlyComposable get() = NasMusicColors.TextSecondary
}

/**
 * 类型系统
 */
private val AppTypography = Typography(
    displayLarge = TextStyle(
        fontSize = FontSize.DisplayLarge,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.sp
    ),
    displayMedium = TextStyle(
        fontSize = FontSize.DisplayLarge,
        fontWeight = FontWeight.Bold
    ),
    headlineLarge = TextStyle(
        fontSize = FontSize.Display,
        fontWeight = FontWeight.SemiBold
    ),
    headlineMedium = TextStyle(
        fontSize = FontSize.Title,
        fontWeight = FontWeight.SemiBold
    ),
    titleLarge = TextStyle(
        fontSize = FontSize.Subtitle,
        fontWeight = FontWeight.Medium
    ),
    titleMedium = TextStyle(
        fontSize = FontSize.Subtitle,
        fontWeight = FontWeight.Medium
    ),
    bodyLarge = TextStyle(
        fontSize = FontSize.Button,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = FontSize.Body,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = FontSize.Button,
        fontWeight = FontWeight.Medium
    ),
    labelMedium = TextStyle(
        fontSize = FontSize.Body,
        fontWeight = FontWeight.Normal
    )
)

private val AppShapes = Shapes(
    extraSmall = ShapeDefaults.ExtraSmall,
    small = ShapeDefaults.Small,
    medium = ShapeDefaults.Medium,
    large = ShapeDefaults.Large,
    extraLarge = ShapeDefaults.ExtraLarge
)

/**
 * 调色板 → TV M3 ColorScheme。
 *
 * 业务代码不读 `MaterialTheme.colorScheme`（自定义 token 才是唯一真源），
 * 这里只为 TV M3 组件（Dialog / Surface 等）提供一套与 palette 一致的角色色。
 */
private fun colorSchemeFor(palette: NasPalette): ColorScheme {
    val scheme = if (palette.isLight) lightColorScheme() else darkColorScheme()
    return scheme.copy(
        primary = palette.primary,
        onPrimary = palette.onPrimary,
        secondary = palette.secondary,
        onSecondary = palette.onPrimary,
        background = palette.background,
        onBackground = palette.textPrimary,
        surface = palette.surface,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.surfaceVariant,
        onSurfaceVariant = palette.textSecondary,
        error = palette.danger,
        onError = palette.onDanger,
    )
}

@Composable
fun NASMusicTVTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) NasPalettes.Dark else NasPalettes.Light
    val colorScheme = remember(palette) { colorSchemeFor(palette) }
    val lyricsTheme = remember(palette) { lyricsThemeData(palette) }
    // Task 12: 检测系统高对比度模式
    // L15 修复（2026-10-06，代码审查报告 §5）：旧实现用 `uiMode and 0x20000` 掩码判断，
    // 但 0x20000 不是任何 Android 高对比度标志位（UI_MODE_NIGHT_MASK=0x30）⇒ 恒为 false，
    // 4 个消费分支（AlbumGrid/ArtistList）整条从未生效；且 remember 包裹不随配置变化重组。
    // 修复：读 Settings.Secure 的 high_text_contrast_enabled（API 21+，minSdk 22 兼容；
    // AccessibilityManager.isHighTextContrastTextEnabled 是 API 36+ 不可用），
    // 并注册 ContentObserver 监听系统开关变化 ⇒ 状态变化时自动重组。
    val context = androidx.compose.ui.platform.LocalContext.current
    var isHighContrast by remember { mutableStateOf(false) }
    DisposableEffect(context) {
        fun readFlag(): Boolean = android.provider.Settings.Secure.getInt(
            context.contentResolver,
            "high_text_contrast_enabled", 0
        ) == 1
        isHighContrast = readFlag()
        val observer = object : android.database.ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                isHighContrast = readFlag()
            }
        }
        context.contentResolver.registerContentObserver(
            android.provider.Settings.Secure.getUriFor("high_text_contrast_enabled"),
            false, observer
        )
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    CompositionLocalProvider(
        LocalNasPalette provides palette,
        LocalLyricsTheme provides lyricsTheme,
        LocalHighContrast provides isHighContrast
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}

/**
 * 歌词相关主题（composable getter，跟随当前调色板）。
 *
 * 实际消费走 [LocalLyricsTheme]（由主题在组合期构造）；本对象保留给
 * 需要「按当前主题取单个样式」的调用点。
 */
object LyricsTheme {
    val currentLine: TextStyle
        @Composable @ReadOnlyComposable get() = lyricsThemeData(LocalNasPalette.current).currentLine
    val normalLine: TextStyle
        @Composable @ReadOnlyComposable get() = lyricsThemeData(LocalNasPalette.current).normalLine
    val dimLine: TextStyle
        @Composable @ReadOnlyComposable get() = lyricsThemeData(LocalNasPalette.current).dimLine
}

/** 歌词主题容器（TV/手机自动切换） */
data class LyricsThemeData(
    val currentLine: TextStyle,
    val normalLine: TextStyle,
    val dimLine: TextStyle,
    val playedLine: TextStyle = dimLine,
    val sungLine: TextStyle = currentLine,
)

/** 由调色板构造歌词样式（纯函数，可供 CompositionLocal 默认值使用） */
private fun lyricsThemeData(palette: NasPalette): LyricsThemeData {
    val currentLine = TextStyle(
        fontSize = FontSize.DisplayLarge,
        fontWeight = FontWeight.SemiBold,
        color = palette.primary
    )
    val normalLine = TextStyle(
        fontSize = FontSize.Display,
        fontWeight = FontWeight.Normal,
        color = palette.textPrimary
    )
    val dimLine = TextStyle(
        fontSize = FontSize.Title,
        fontWeight = FontWeight.Normal,
        color = palette.textSecondary
    )
    return LyricsThemeData(
        currentLine = currentLine,
        normalLine = normalLine,
        dimLine = dimLine,
        playedLine = dimLine.copy(color = palette.textSecondary.copy(alpha = 0.45f)),
        sungLine = currentLine.copy(color = palette.karaokeHighlight),
    )
}

/** CompositionLocal：提供当前设备对应的歌词主题 */
val LocalLyricsTheme = staticCompositionLocalOf { lyricsThemeData(NasPalettes.Dark) }

/**
 * 写真模式歌词主题（暖橙当前行 + 文字阴影），供 `PhotoLyricsTheme` 局部覆盖用。
 *
 * 方案 §7.1 里记作 `PhotoLyricsThemeData`；因为它返回的是 `LyricsThemeData` **值**、
 * 不是 Composable 内容，按 Compose 命名约定用小驼峰（与大驼峰 [LocalLyricsTheme] 区分）。
 *
 * ⛔ 不改全局 [lyricsThemeData]：普通播放页 / 沉浸页封面·黑胶档的当前行仍是主题主色（青色），
 * 暖橙只在写真档的歌词子树里生效（方案 §5.4）。
 *
 * 规格（方案 §5.4）：
 *  - 当前行 `DisplayLarge` SemiBold + [PhotoAccent]，阴影黑 0.55 / 偏移 0、2dp / 模糊 14dp；
 *  - 普通行 `Display` Normal + 白 92%，阴影黑 0.40 / 模糊 10dp；
 *  - 次要行 `Title` Normal + 白 70%，阴影黑 0.30 / 模糊 8dp。
 *
 * ⚠️ `TextStyle.shadow` 的 `blurRadius` / `offset` 单位是 **px**，所以这里按当前 density
 * 从 dp 换算。直接写 `blurRadius = 14f` 在 2x 屏上只有一半的柔和度，电视与手机会长得不一样。
 *
 * @param accent 当前行颜色（默认 [PhotoAccent]；P2「跟随写真主色」时由调用方传入取色结果）
 * @param lowQualityBackdrop 低清卡片档（LOW）的扩展底是放大的小头像，色块更碎 ⇒ 阴影略加重
 */
@Composable
fun photoLyricsThemeData(
    accent: Color = PhotoAccent,
    lowQualityBackdrop: Boolean = false,
): LyricsThemeData {
    val density = LocalDensity.current
    val boost = if (lowQualityBackdrop) PHOTO_LOW_QUALITY_SHADOW_BOOST else 1f
    val currentLine = TextStyle(
        fontSize = FontSize.displayLarge(),
        fontWeight = FontWeight.SemiBold,
        color = accent,
        shadow = photoTextShadow(density, 0.55f * boost, offsetYDp = 2.dp, blurDp = 14.dp),
    )
    val normalLine = TextStyle(
        fontSize = FontSize.display(),
        fontWeight = FontWeight.Normal,
        color = NasOverlayColors.OnArtwork,
        shadow = photoTextShadow(density, 0.40f * boost, offsetYDp = 0.dp, blurDp = 10.dp),
    )
    val dimLine = TextStyle(
        fontSize = FontSize.title(),
        fontWeight = FontWeight.Normal,
        color = NasOverlayColors.OnArtworkSecondary,
        shadow = photoTextShadow(density, 0.30f * boost, offsetYDp = 0.dp, blurDp = 8.dp),
    )
    return LyricsThemeData(
        currentLine = currentLine,
        normalLine = normalLine,
        dimLine = dimLine,
        playedLine = dimLine,
        sungLine = currentLine,
    )
}

/** 低清档的阴影加重系数（详见 [photoLyricsThemeData] 的 `lowQualityBackdrop`） */
private const val PHOTO_LOW_QUALITY_SHADOW_BOOST = 1.15f

/** 写真歌词阴影（dp → px 换算，clamp 到 0.85 以免纯黑糊字） */
internal fun photoTextShadow(
    density: Density,
    alpha: Float,
    offsetYDp: Dp,
    blurDp: Dp,
): Shadow = Shadow(
    color = Color.Black.copy(alpha = alpha.coerceIn(0f, 0.85f)),
    offset = Offset(0f, with(density) { offsetYDp.toPx() }),
    blurRadius = with(density) { blurDp.toPx() },
)

/** 按背景解析结果覆盖 5 个歌词角色色；needsShadow 时附加统一阴影，否则保留 base 自带阴影。 */
@Composable
internal fun resolvedLyricsThemeData(base: LyricsThemeData, r: LyricResolution): LyricsThemeData {
    val density = LocalDensity.current
    val s = if (r.needsShadow) photoTextShadow(density, 0.50f, offsetYDp = 2.dp, blurDp = 12.dp) else null
    return base.copy(
        currentLine = base.currentLine.copy(color = r.colors.current, shadow = s ?: base.currentLine.shadow),
        normalLine = base.normalLine.copy(color = r.colors.normal, shadow = s ?: base.normalLine.shadow),
        dimLine = base.dimLine.copy(color = r.colors.dim, shadow = s ?: base.dimLine.shadow),
        playedLine = base.playedLine.copy(color = r.colors.played, shadow = s ?: base.playedLine.shadow),
        sungLine = base.sungLine.copy(color = r.colors.sung, shadow = s ?: base.sungLine.shadow),
    )
}

/**
 * 手机端紧凑 UI 尺度
 *
 * 1080p 手机横屏下整体字号/组件占位过大。通过全局 LocalDensity 缩放实现"一键紧凑"，
 * TV（大屏）不应用。
 *
 * - [PHONE_UI_SCALE]：手机端密度缩放系数（字号 sp 与尺寸 dp 同步缩小）
 * - [LocalPhoneCompact]：标记当前是否为"手机紧凑模式"，供歌词等例外组件恢复原始密度
 */
object CompactSizes {
    const val PHONE_UI_SCALE = 0.82f

    /** 歌词恢复系数 = 1 / PHONE_UI_SCALE */
    const val LYRICS_RECOVER_SCALE = 1.0f / PHONE_UI_SCALE
}

/** 当前是否处于手机紧凑模式（MainActivity 按设备类型提供） */
val LocalPhoneCompact = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * 页面级内边距（**唯一口径**，`docs/conventions-adaptive-ui.md` §3.1）。
 *
 * ⛔ 新增/改造页面**一律**走本函数，不要在自己文件里再抄一遍
 * `if (isPhoneLandscape) 16.dp else if (isPhonePortrait) 16.dp else 32.dp`
 * —— 这个三元表达式在 v2.39.18 前被手抄了 6 遍，Play 页与首页各漏改一次，
 * 是「同一页面在不同形态下边距不一致」的机制性来源。
 *
 * | 形态 | 横向 | 纵向 | 依据 |
 * |---|---|---|---|
 * | [UiMode.TV] | 32dp | 20dp | 大屏留白，1080p 下占屏高 ~4% |
 * | [UiMode.PhoneLandscape] | 16dp | 0dp | 可用高仅约 338 Compose dp，纵向不再吃 |
 * | [UiMode.PhonePortrait] | 16dp | 12dp | 窄屏 439 Compose dp，竖向靠滚动 |
 *
 * ⚠️ 纵向 0dp 是**刻意**的（2026-09-22 `d0d732b` 两轮真机反馈的结论：12dp 无感，
 * 要求干脆去掉），不是漏写。播放页是唯一例外（纵向 4/8dp），见 `NowPlayingScreen`。
 *
 * ⚠️ 返回 [PaddingValues] 而非 `Modifier`：调用方需要能对单边再叠加（如 `Row`
 * 里左卡片自己再 `.padding(end = FlatSpace.s5)`），包成 Modifier 会挡住后续 `.padding(...)`。
 *
 * @param horizontalScale 横向缩放（默认 1）；需要「比页面基线更宽/更窄」的页面传入
 * @param vertical 纵向覆盖（`null` = 按形态表取默认）；播放页那种定制纵向的页面用
 * @param uniform `true` = 纵向跟横向取同一个值（四边等距）。用于**整页就是一个带背景卡片行**
 *        的页面（队列 / 设置 / 我的）—— 它们的设计本就是四边等距，套用上下不同值的
 *        基线会让卡片贴顶。⛔ 只为兼容既有观感而留，新页面不要用。
 */
@Composable
fun pagePadding(
    horizontalScale: Float = 1f,
    vertical: androidx.compose.ui.unit.Dp? = null,
    uniform: Boolean = false,
): androidx.compose.foundation.layout.PaddingValues {
    val mode = LocalUiMode.current
    val base = when (mode) {
        UiMode.TV -> 32.dp
        UiMode.PhoneLandscape -> 16.dp
        UiMode.PhonePortrait -> 16.dp
    }
    val v = vertical ?: when {
        uniform -> base
        mode == UiMode.TV -> 20.dp
        mode == UiMode.PhoneLandscape -> 0.dp
        else -> 12.dp
    }
    return androidx.compose.foundation.layout.PaddingValues(
        start = base * horizontalScale,
        end = base * horizontalScale,
        top = v,
        bottom = v,
    )
}

/**
 * Task 12: 高对比度模式
 *
 * 读取 Settings.Secure.high_text_contrast_enabled（L15 修复，2026-10-06：
 * 旧注释引用的 `UI_MODE_MASK_HIGH_CONTRAST` 常量并不存在，原掩码实现恒为 false），
 * 提供 CompositionLocal 供组件使用。
 * 高对比度模式下：分割线加粗、焦点边框加宽、文字对比增强。
 */
// L18：用 `compositionLocalOf` 而不是 `staticCompositionLocalOf` ——
// 后者不跟踪读取者，值一变就要**整棵子树**重组（这里是整个主题 content）；
// 高对比度开关会随设置页切换，代价直接体现为「打开开关整屏闪一下」。
// 本值变化频率极低、读取者也不多，动态版本的下沉失效范围更划算。
val LocalHighContrast = androidx.compose.runtime.compositionLocalOf { false }

/**
 * 高对比度模式下的颜色增强（composable getter，随当前调色板）。
 */
object HighContrastColors {
    /** 加强的主色 — 取 primaryEmphasis */
    val PrimaryBright: Color
        @Composable @ReadOnlyComposable get() = NasMusicColors.PrimaryBright
    /** 加强的文字色 — 深色下纯白，浅色下纯黑 */
    val TextPrimary: Color
        @Composable @ReadOnlyComposable get() =
            if (LocalNasPalette.current.isLight) Color(0xFF000000) else Color(0xFFFFFFFF)
    /** 加强的分割线色 — 比 Border 深一档 */
    val BorderStrong: Color
        @Composable @ReadOnlyComposable get() =
            if (LocalNasPalette.current.isLight) Color(0xFF94A3B8) else Color(0xFF4A5A72)
}
