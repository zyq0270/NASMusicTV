package com.nasmusic.tv.ui.components

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nasmusic.tv.ui.theme.NasMusicColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 沉浸式播放页左侧封面样式（决策 D5：只服务沉浸页，普通页 [CoverCarousel] 列不动）。
 *
 * 两种样式由遥控器 D-Pad ↑/↓ 或手指在封面上/下滑切换（决策 D2：不加点击按钮）。
 * 状态由 `MainActivity` 持有、经 Branch 透传，**不持久化**（决策 D3）。
 */
enum class ImmersiveCoverStyle {
    COVER,
    VINYL;

    /** 循环取下一个（下键 / 上滑） */
    fun next(): ImmersiveCoverStyle {
        val all = values()
        return all[(ordinal + 1) % all.size]
    }

    /** 循环取上一个（上键 / 下滑） */
    fun previous(): ImmersiveCoverStyle {
        val all = values()
        return all[(ordinal + all.size - 1) % all.size]
    }
}

/**
 * 黑胶旋转一圈的时长（毫秒）。
 *
 * 手机实测反馈（2026-12-12）「转得偏快」⇒ 8s/圈 放缓到 20s/圈：10 秒只走半圈，
 * 观感是「缓慢飘动」而不是「明显在转」，久看也不晕。
 */
internal const val VINYL_ROTATION_PERIOD_MS = 20_000

/** 上下滑切换样式的触发阈值（与 `VisualizerStage` 同口径 80dp）。 */
internal const val IMMERSIVE_COVER_SWIPE_THRESHOLD_DP = 80f

/** 黑胶直径相对封面边长的比例（露出右半 ⇒ 封面遮住左半）。 */
private const val VINYL_DIAMETER_RATIO = 0.88f

/** 黑胶露在封面右侧的宽度比例（0.44 = 半个唱片直径）。 */
private const val VINYL_EXPOSED_RATIO = 0.44f

/** COVER+VINYL 组合总宽相对封面边长的倍数（封面 1 + 露出 0.44）。 */
private const val VINYL_GROUP_WIDTH_RATIO = 1f + VINYL_EXPOSED_RATIO

/**
 * 封面形状：**直角**（手机实测反馈 2026-12-12「封面不要圆角，直角即可」）。
 * 投影与裁剪共用同一 shape。
 */
private val IMMERSIVE_COVER_SHAPE: Shape = RectangleShape

/**
 * 封面投影的扩散半径与下沉量（自绘，见 [immersiveCoverShadow]）。
 *
 * 实测两轮反馈（2026-12-12）：第一轮 `Modifier.shadow(26dp)` 看不见，第二轮加到 34dp +
 * 纯黑、并把背景蒙层放宽到 0.46 之后**仍然**看不见 ⇒ 说明问题不在参数，而是平台 elevation
 * 阴影在这个组合下压根没画出来 ⇒ 改为自己绘制，与背景亮度解耦。
 */
private val IMMERSIVE_COVER_SHADOW_DP = 22.dp

/**
 * 投影偏移：**光从右上角来 ⇒ 影子落向左下**（实测反馈 2026-12-13）。
 *
 * ⚠️ 这两个值决定「四面都有」还是「只有背光侧有」：阴影向外露出的距离 = 扩散半径
 *    减去该方向的偏移量 ⇒ 偏移越接近扩散半径，迎光侧露出的边越窄。
 *    当前 22dp 扩散 / 偏左下 (10, 13) ⇒ 左露 32dp、下露 35dp，而右只露 12dp、上只露 9dp，
 *    视觉上就是「右上迎光、左下投影」。
 *    ⛔ 不要把 DX 改成正数或把两个值都改小 —— 那会退回「四面均匀」，也就是本轮的病。
 */
internal val IMMERSIVE_COVER_SHADOW_DX = (-10).dp
internal val IMMERSIVE_COVER_SHADOW_DY = 13.dp

/** 自绘投影的叠加层数（层数越多边缘越柔和）。 */
private const val COVER_SHADOW_LAYERS = 20

/** 每一层的黑色 alpha（叠加后最贴身一圈 ≈ 1-(1-a)^n ≈ 0.45）。 */
private const val COVER_SHADOW_LAYER_ALPHA = 0.03f

/**
 * 整页背景统一蒙层的黑色 alpha（决策 D1 修订，2026-12-12 实测）。
 *
 * 一个数同时决定两件事：
 *  - 越大 ⇒ 歌词白字越可读，但封面投影越看不见（投影是黑色）；
 *  - 越小 ⇒ 投影越清晰，但歌词发灰。
 * 0.46 是实测下的折中值。
 */
internal const val BACKDROP_SCRIM_ALPHA = 0.46f

/** 背板兜底色：取色未就绪 / 失败时用它，等价于现状纯黑底的观感。 */
private val BACKDROP_FALLBACK = Color(0xFF14141A)

/**
 * 平台占据宽度的上限比例。
 *
 * 原为 0.98 —— 几乎顶满可用宽度 ⇒ 投影画到屏幕外被直接裁掉（手机竖屏尤其明显，
 * 用户实测「没有阴影」有这个成分）。方向光之后投影**左侧最厚**（≈32dp）⇒ 收到 0.86
 * 留出约 7% 每侧，竖屏 1080px 宽下约 25dp，投影基本不被切。
 */
private const val STAGE_FILL_RATIO = 0.86f

/** 平台占据高度的上限比例（同理收到 0.84，给上下投影留白）。 */
private const val STAGE_HEIGHT_RATIO = 0.84f

/** COVER 样式：方形封面边长。 */
internal fun coverSquareSide(maxWidth: Dp, maxHeight: Dp): Dp =
    minOf(maxWidth * STAGE_FILL_RATIO, maxHeight * STAGE_HEIGHT_RATIO)

/** VINYL 样式：封面边长（组合含右侧露出的半唱片，须整体塞进舞台宽度）。 */
internal fun vinylCoverSide(maxWidth: Dp, maxHeight: Dp): Dp =
    minOf(maxWidth * STAGE_FILL_RATIO / VINYL_GROUP_WIDTH_RATIO, maxHeight * STAGE_HEIGHT_RATIO)

/** VINYL 样式：封面 + 半黑胶的组合总宽。 */
internal fun vinylGroupWidth(coverSide: Dp): Dp = coverSide * VINYL_GROUP_WIDTH_RATIO

/**
 * 上下滑方向判定（纯函数，便于单测）。
 *
 * @return 需要切换到的样式；`null` = 位移未过阈值，不切换。
 */
internal fun styleAfterVerticalSwipe(
    totalDragPx: Float,
    thresholdPx: Float,
    current: ImmersiveCoverStyle,
): ImmersiveCoverStyle? = when {
    totalDragPx < -thresholdPx -> current.next()      // 上滑 ⇒ 下一样式
    totalDragPx > thresholdPx -> current.previous()   // 下滑 ⇒ 上一样式
    else -> null
}

/** 盘面主色 / 边缘高光（黑胶自绘常量，不参与主题）。 */
private val VINYL_BODY = Color(0xFF0B0B0D)
/** 盘面中心区（略亮一档：径向渐变的圆心色，制造轻微立体感）。 */
private val VINYL_CENTER = Color(0xFF191920)
private val VINYL_EDGE = Color(0xFF3A3A3E)

/**
 * 沉浸页整页背景（决策 D1）：**整页一块 —— 模糊封面 + 统一暗化蒙层**。
 *
 * 层级（自下而上）：
 *  1. 封面主色兜底（图片未就绪 / 取色失败时仍是有色的底，不是死黑）
 *  2. 整页封面 `ContentScale.Crop` + `blur(40.dp)`，alpha 0.92
 *  3. 全屏**恒定**黑色蒙层（[BACKDROP_SCRIM_ALPHA]）
 *
 * ⭐ 第 3 层刻意**不分分区、不做方向梯度**：旧版横屏按左右、竖屏按上下把亮度拉到
 *    近黑，结果封面侧与歌词侧看起来是两块不同的底。手机实测反馈（2026-12-12）
 *    「封面侧和歌词侧应该用同样的模糊背景，用一个整个的背景」⇒ 改成恒定 alpha
 *    全屏一层，任何区域都是同一个值。
 *    代价是歌词区不再单独压暗，可读性由这个统一值兜（见该常量注释里的取舍）。
 *
 * ⚠️ `Modifier.blur` 在 API < 31 是 no-op（minSdk 22，电视 SDK 22 即如此）⇒ 退化为
 *    「不模糊的原图 + 蒙层」，蒙层已把亮度压住，不会出现满屏高饱和。
 */
@Composable
fun ImmersiveCoverBackdrop(
    coverCandidates: List<String>,
    modifier: Modifier = Modifier,
) {
    // 背景固定用第一张候选（⛔ 不再起第二套轮播计时器；模糊后轮播也看不出来）
    val backdropUrl = coverCandidates.firstOrNull()
    val accent = rememberCoverAccent(backdropUrl)

    Box(modifier = modifier.fillMaxSize().background(accent)) {
        if (backdropUrl != null) {
            AsyncImage(
                model = backdropUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(40.dp)
                    .graphicsLayer { alpha = 0.92f },
            )
        }
        // 统一蒙层：整屏同一个 alpha，⛔ 不要再按左/右、上/下做梯度
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = BACKDROP_SCRIM_ALPHA)),
        )
    }
}

/**
 * 封面取主色（异步、失败回落到 [BACKDROP_FALLBACK]）。
 *
 * 复用项目已引的 `androidx.palette:palette-ktx`；Coil 走全局单例
 * （`NasMusicApp.newImageLoader()` 注入了百度 dlink UA 拦截器，自建实例会 403），
 * `allowHardware(false)` 关闭硬件位图（否则无法取色），`size(64)` 只解码缩略图。
 * 与 `CoverCarousel` 的图片请求命中 Coil 内存缓存，不会产生第二次网络往返。
 */
@Composable
private fun rememberCoverAccent(url: String?): Color {
    val context = LocalContext.current
    var accent by remember(url) { mutableStateOf<Color?>(null) }
    LaunchedEffect(url) {
        accent = null
        if (url.isNullOrBlank()) return@LaunchedEffect
        accent = withContext(Dispatchers.IO) { extractAccent(context, url) }
    }
    return accent ?: BACKDROP_FALLBACK
}

private suspend fun extractAccent(context: Context, url: String): Color? = runCatching {
    val request = ImageRequest.Builder(context)
        .data(url)
        .allowHardware(false)
        .size(64)
        .build()
    val drawable = coil.Coil.imageLoader(context).execute(request).drawable
    val bitmap = (drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
    val palette = Palette.from(bitmap).maximumColorCount(12).generate()
    val rgb = palette.darkMutedSwatch?.rgb
        ?: palette.mutedSwatch?.rgb
        ?: palette.dominantSwatch?.rgb
        ?: return@runCatching null
    Color(rgb)
}.getOrNull()

/**
 * 黑胶唱片（纯 Compose Canvas 自绘，⛔ 不引入图片资源）。
 *
 * - 盘面 + 同心沟槽 + 一条旋转高光扇形
 * - 中心标签用当前封面（圆形裁剪），无封面时用主题主色兜底
 * - 旋转由 [isPlaying] 驱动：播放匀速慢转、暂停 `stop()` **停在当前角度不清零**，恢复续转
 *   （决策 D4：用用户意图口径 `isPlaying`，与 `CoverCarousel` 轮播一致）
 * - 切歌重置由调用方 `key(songKey)` 保证
 *
 * ⚠️ `rotation.value` 只在 `graphicsLayer{}` 内读取 ⇒ 每帧只更新一个标量，
 *    不触发播放页重组（项目「State 下沉叶子」硬规则）。
 */
@Composable
fun VinylDisc(
    coverUrl: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            rotation.animateTo(
                targetValue = rotation.value + 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(VINYL_ROTATION_PERIOD_MS, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            )
        } else {
            // 停在当前角度，恢复播放时从该角度续转
            rotation.stop()
        }
    }

    Box(
        modifier = modifier.graphicsLayer { rotationZ = rotation.value },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            // 盘面：中心略亮的**径向对称**渐变。
            // ⚠️ 手机实测反馈（2026-12-12）：原先那道 `sweepGradient` 白色扇形高光被
            //    看成「有一块发白、和其它音轨不一样」⇒ 已删除。径向渐变环绕对称，
            //    转动时不会出现块状色差。
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(VINYL_CENTER, VINYL_BODY),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
            // 外圈金属高光
            drawCircle(
                color = VINYL_EDGE,
                radius = radius,
                center = center,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = radius * 0.012f),
            )
            // 同心沟槽（细线，低 alpha 灰白）
            var groove = radius * 0.94f
            while (groove > radius * 0.42f) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.05f),
                    radius = groove,
                    center = center,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = radius * 0.004f),
                )
                groove -= radius * 0.062f
            }
        }

        // 中心标签（随盘旋转：放在旋转层内）
        if (!coverUrl.isNullOrBlank()) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxSize(0.58f)
                    .clip(CircleShape),
            )
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxSize(0.58f)
                    .clip(CircleShape)
                    .background(NasMusicColors.Primary.copy(alpha = 0.85f)),
            )
        }

        // 中心孔
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxSize(0.07f)
                .clip(CircleShape)
                .background(Color.Black),
        )
    }
}

/**
 * 沉浸页封面舞台：承载阴影、两种样式、上下键与上下滑切换、点击退出。
 *
 * @param style 当前样式（由 Activity 持有）
 * @param songKey 歌曲 id，用于切歌重置黑胶角度
 * @param onSwitchStyle 切换回调（调用方写回 Activity 状态）
 * @param onExit 点击退出沉浸
 * @param focusRequester 外部焦点请求器；进入沉浸页时由调用方 request
 * @param requestFocusOnLaunch 是否在进入组合时主动请求焦点
 */
@Composable
fun VinylCoverStage(
    style: ImmersiveCoverStyle,
    songKey: String?,
    coverCandidates: List<String>,
    isPlaying: Boolean,
    onSwitchStyle: (ImmersiveCoverStyle) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    requestFocusOnLaunch: Boolean = false,
) {
    val density = LocalDensity.current
    // pointerInput(Unit) 不随重组重启 ⇒ 用最新值读取当前样式，避免闭包捕获旧值
    val currentStyle by rememberUpdatedState(style)
    val interaction = remember { MutableInteractionSource() }
    val internalFocusRequester = remember { FocusRequester() }
    val activeFocusRequester = focusRequester ?: internalFocusRequester
    var dragAccum by remember { mutableFloatStateOf(0f) }

    if (requestFocusOnLaunch) {
        LaunchedEffect(Unit) {
            try {
                activeFocusRequester.requestFocus()
            } catch (_: Exception) {
                // 节点可能尚未布局，下一帧会重试
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .focusRequester(activeFocusRequester)
            .clickable(
                interactionSource = interaction,
                // ⛔ 不加 ripple：整块封面上的水波纹观感差（与 FocusableSurface 同口径）
                indication = null,
                onClick = onExit,
            )
            // ⚠️ onPreviewKeyEvent：预览阶段先于子节点派发；必须消费，否则 D-Pad 会触发焦点移动
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> {
                        onSwitchStyle(currentStyle.previous())
                        true
                    }
                    Key.DirectionDown -> {
                        onSwitchStyle(currentStyle.next())
                        true
                    }
                    else -> false
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragAccum = 0f },
                    onVerticalDrag = { _, amount -> dragAccum += amount },
                    onDragCancel = { dragAccum = 0f },
                    onDragEnd = {
                        val threshold = with(density) { IMMERSIVE_COVER_SWIPE_THRESHOLD_DP.dp.toPx() }
                        styleAfterVerticalSwipe(dragAccum, threshold, currentStyle)
                            ?.let(onSwitchStyle)
                        dragAccum = 0f
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val coverSide = coverSquareSide(maxWidth, maxHeight)
        val vinylSide = vinylCoverSide(maxWidth, maxHeight)

        Crossfade(
            targetState = style,
            animationSpec = tween(220),
        ) { target ->
            when (target) {
                ImmersiveCoverStyle.COVER -> {
                    CoverSquare(
                        side = coverSide,
                        songKey = songKey,
                        coverCandidates = coverCandidates,
                        isPlaying = isPlaying,
                    )
                }
                ImmersiveCoverStyle.VINYL -> {
                    // 组合区：封面在左（边长 vinylSide），黑胶中心对齐封面右边缘
                    Box(
                        modifier = Modifier.size(
                            width = vinylGroupWidth(vinylSide),
                            height = vinylSide,
                        ),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        key(songKey) {
                            VinylDisc(
                                coverUrl = coverCandidates.firstOrNull(),
                                isPlaying = isPlaying,
                                modifier = Modifier
                                    .size(vinylSide * VINYL_DIAMETER_RATIO)
                                    .align(Alignment.CenterStart)
                                    // 唱片中心对齐封面右边缘 ⇒ 封面遮住左半、右侧露出半个圆
                                    .offset(x = vinylSide * (1f - VINYL_DIAMETER_RATIO / 2f)),
                            )
                        }
                        CoverSquare(
                            side = vinylSide,
                            songKey = songKey,
                            coverCandidates = coverCandidates,
                            isPlaying = isPlaying,
                            modifier = Modifier.align(Alignment.CenterStart),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 自绘封面投影（直角、**方向光**）。
 *
 * 光源默认在**右上角**（详见 [IMMERSIVE_COVER_SHADOW_DX]）：阴影 = 同一矩形整体平移到
 * 左下，再叠 [COVER_SHADOW_LAYERS] 层**同 alpha** 的黑色矩形做软化，每层按 `spread × t`
 * 外扩。平移量固定、外扩随层 ⇒ 迎光侧（右上）只露出很窄的淡边，背光侧（左下）厚度足；
 * 贴身区域被所有层覆盖（最暗），越往外只剩外层（最淡）。
 *
 * ⚠️ 不用 `Modifier.shadow` 的原因见 [IMMERSIVE_COVER_SHADOW_DP] 注释：平台 elevation
 * 阴影在该组合（`Crossfade` + 直角 shape + 无背景的舞台父节点）下没有渲染出来，
 * 且不随 elevation / 颜色 / 背景亮度变化 ⇒ 自绘是唯一可控做法（API 22 同样生效）。
 */
private fun Modifier.immersiveCoverShadow(): Modifier = drawBehind {
    val spread = IMMERSIVE_COVER_SHADOW_DP.toPx()
    // 方向偏移**不随层缩放**：整体平移同一距离，才是一束平行光下的投影轮廓；
    // 若跟着层放大，外层会被推向四面八方，又变回「四面都有」。
    val dx = IMMERSIVE_COVER_SHADOW_DX.toPx()
    val dy = IMMERSIVE_COVER_SHADOW_DY.toPx()
    for (layer in COVER_SHADOW_LAYERS downTo 1) {
        val t = layer / COVER_SHADOW_LAYERS.toFloat()
        val grow = spread * t
        drawRect(
            color = Color.Black.copy(alpha = COVER_SHADOW_LAYER_ALPHA),
            topLeft = Offset(-grow + dx, -grow + dy),
            size = Size(size.width + grow * 2f, size.height + grow * 2f),
        )
    }
}

/** 带投影的方形封面（两种样式共用）。 */
@Composable
private fun CoverSquare(
    side: Dp,
    songKey: String?,
    coverCandidates: List<String>,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(side)
            // ⚠️ 投影必须画在 clip 之前（drawBehind 在外层，不受后面 clip 裁剪）
            .immersiveCoverShadow()
            .clip(IMMERSIVE_COVER_SHAPE)
            .background(Color.Black),
    ) {
        key(songKey) {
            CoverCarousel(
                coverCandidates = coverCandidates,
                isPlaying = isPlaying,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
