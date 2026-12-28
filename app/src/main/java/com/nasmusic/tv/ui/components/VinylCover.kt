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
import androidx.compose.foundation.border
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
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nasmusic.tv.data.prefs.ImmersiveCoverStyleContract
import com.nasmusic.tv.ui.theme.NasMusicColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.nasmusic.tv.ui.theme.FlatMotion

/**
 * 沉浸式播放页左侧封面样式（决策 D5：只服务沉浸页，普通页 [CoverCarousel] 列不动）。
 *
 * 三种样式由遥控器 D-Pad ↑/↓ 或手指在封面上/下滑按 [next] / [previous] 循环切换
 * （决策 D2：不加点击按钮）。
 * 状态由 `MainActivity` 持有、经 Branch 透传；**用户显式切换会写入 prefs**
 * （写真方案 §6.2 对黑胶方案 D3「不持久化」的定向覆盖；默认值不写盘）。
 *
 * ⛔ **新增样式必须追加在末尾**：`AppPreferences` 存的是 `ordinal`
 * （`immersive_cover_style_ordinal`），插在中间会让旧版本存下的值串档
 * （例如旧 `1` = VINYL 会被读成新样式）。
 */
enum class ImmersiveCoverStyle {
    COVER,
    VINYL,

    /** 写真（人像满屏 + 扩展底 + 多图轮播；舞台见写真方案 §7.1 的 `PhotoPortraitStage`）。 */
    PHOTO;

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

    companion object {
        /**
         * 序号 → 样式（越界回落 [COVER]；合法范围真源 = [ImmersiveCoverStyleContract.RANGE]）。
         *
         * 偏好值可能来自旧版本（枚举项更少时）或手改的 prefs 文件 ⇒ 绝不把越界序号
         * 喂给 `when (style)`（那会走到 `else` 分支或崩溃）。默认值也由它兜住。
         */
        fun fromOrdinal(ordinal: Int): ImmersiveCoverStyle =
            ImmersiveCoverStyle.entries[normalizeOrdinal(ordinal)]

        /**
         * 序号归一化到本枚举的合法取值 —— **委托** `data/prefs` 的
         * [ImmersiveCoverStyleContract]（ui → data 是正向依赖）。
         *
         * 合法范围的**唯一真源**是 `ImmersiveCoverStyleContract.RANGE`：prefs 的读写两侧
         * 与这里用的是同一个契约，UI 层不再自己数枚举项。
         * ⚠️ 枚举增项时**必须同步** `ImmersiveCoverStyleContract.COUNT`，
         * 否则新样式会被归一化掉（`ImmersiveCoverStyleContractTest` 会判红）。
         */
        fun normalizeOrdinal(ordinal: Int): Int = ImmersiveCoverStyleContract.normalize(ordinal)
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
 *    ⛔ 2026-12-19 电视实测反馈：电视上看到的就是**未模糊的清晰封面**，干扰歌词阅读
 *    ⇒ API < 31 改走 [rememberBlurredCoverBitmap]（小图解码 + 软件盒式模糊 + 拉伸铺满）；
 *    API ≥ 31 仍用 `Modifier.blur`。
 */
@Composable
fun ImmersiveCoverBackdrop(
    coverCandidates: List<String>,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    // 背景固定用第一张候选（⛔ 不再起第二套轮播计时器；模糊后轮播也看不出来）
    val backdropUrl = coverCandidates.firstOrNull()

    Box(modifier = modifier.fillMaxSize().background(accent)) {
        if (backdropUrl != null) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                AsyncImage(
                    model = backdropUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(40.dp)
                        .graphicsLayer { alpha = 0.92f },
                )
            } else {
                // 软件模糊回退：API 22 电视也要真模糊
                val blurred = rememberBlurredCoverBitmap(backdropUrl)
                if (blurred != null) {
                    androidx.compose.foundation.Image(
                        bitmap = blurred,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = 0.92f },
                    )
                }
            }
        }
        // 统一蒙层：整屏同一个 alpha，⛔ 不要再按左/右、上/下做梯度
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = BACKDROP_SCRIM_ALPHA)),
        )
    }
}

/** 沉浸封面背景解析产物：提取的主色 accent + 全屏 128 点有效底色样本。 */
internal data class ImmersiveBackdropData(val accent: Color, val samples: com.nasmusic.tv.ui.theme.ColorSamples)

@Composable
internal fun rememberImmersiveBackdropData(url: String?): ImmersiveBackdropData {
    val context = LocalContext.current
    val cfg = LocalConfiguration.current
    val aspect = cfg.screenWidthDp.toFloat() / cfg.screenHeightDp.toFloat().coerceAtLeast(1f)
    val initial = remember {
        ImmersiveBackdropData(
            BACKDROP_FALLBACK,
            com.nasmusic.tv.ui.theme.BackgroundStats.singleColor(BACKDROP_FALLBACK, profile = null),
        )
    }
    var data by remember(url, aspect) { mutableStateOf(initial) }
    LaunchedEffect(url, aspect) {
        if (url.isNullOrBlank()) {
            data = initial
            return@LaunchedEffect
        }
        data = loadImmersiveBackdropData(context, url, aspect)
    }
    return data
}

private suspend fun loadImmersiveBackdropData(
    context: Context,
    url: String,
    aspect: Float,
): ImmersiveBackdropData = withContext(Dispatchers.IO) {
    val fallbackData = ImmersiveBackdropData(
        BACKDROP_FALLBACK,
        com.nasmusic.tv.ui.theme.BackgroundStats.singleColor(BACKDROP_FALLBACK, profile = null),
    )
    runCatching {
        val request = ImageRequest.Builder(context)
            .data(url)
            .allowHardware(false)
            .size(64, 64)
            .crossfade(false)
            .apply { scale(coil.size.Scale.FIT) }
            .build()
        val drawable = coil.Coil.imageLoader(context).execute(request).drawable ?: return@runCatching fallbackData
        val ownedCopy: android.graphics.Bitmap? = if (drawable is BitmapDrawable) null else drawable.toBitmap(64, 64)
        try {
            val bmp = (drawable as? BitmapDrawable)?.bitmap ?: ownedCopy ?: return@runCatching fallbackData
            val thumb = com.nasmusic.tv.ui.theme.SampleThumb.fromBitmap(bmp)
            val palette = Palette.from(bmp).maximumColorCount(12).generate()
            val rgbInt = palette.darkMutedSwatch?.rgb ?: palette.mutedSwatch?.rgb ?: palette.dominantSwatch?.rgb
            val accent = if (rgbInt != null) Color(0xFF000000.toInt() or (rgbInt and 0x00FFFFFF)) else BACKDROP_FALLBACK
            val samples = com.nasmusic.tv.ui.theme.BackgroundStats.immersiveFull(thumb, accent, aspect)
            ImmersiveBackdropData(accent = accent, samples = samples)
        } finally {
            if (ownedCopy != null && drawable !is BitmapDrawable) ownedCopy.recycle()
        }
    }.getOrDefault(fallbackData)
}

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

    // ── 层级（自下而上）──
    //  ① 旋转层：盘面 + 细密沟槽 + 中心标签（标签是贴在盘上的 ⇒ 跟着转）
    //  ② 不旋转层：环境反射光（固定角度，像房间里的光落在盘面上，**不跟盘转**）
    //  ③ 中心孔（在正中心，转与不转视觉无差别）
    Box(modifier = modifier) {
        // ① 旋转层
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = rotation.value },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = size.minDimension / 2f
                // 盘面：纯黑。⛔ 不再做「中心亮」的径向渐变 —— 那是假光，会与第②层的
                //    环境反射叠成两处发亮；真实黑胶盘面本身就近乎全黑。
                drawCircle(color = VINYL_BODY, radius = radius, center = center)
                // 外圈金属边
                drawCircle(
                    color = VINYL_EDGE,
                    radius = radius,
                    center = center,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = radius * 0.012f),
                )
                drawVinylGrooves(radius)
            }

            // 中心标签（贴片贴在盘上 ⇒ 随盘旋转）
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
        }

        // ② 环境反射光（**旋转层之外** ⇒ 不随唱片转）
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawVinylSheen(size.minDimension / 2f)
        }

        // ③ 中心孔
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
 * 黑胶盘面的细密沟槽（画在**旋转层内**，随盘转）。
 *
 * 手机实测反馈（2026-12-13）「条纹更细更密，有疏有密」：
 *  - **细密**：主音轨区步长 `0.0072r`（半径 150dp 时约 1.1dp 一条，总共约 65 条），
 *    线宽 `0.0026r`、`White α0.04` —— 靠密度出质感，单条几乎不可见。
 *  - **有疏有密**：步长按半径分三段（最外侧引子段疏 `0.0175r` / 主音轨区极密 `0.0072r`
 *    / 靠标签的收尾段略疏 `0.0115r`），再在 `0.545r / 0.665r / 0.800r` 处各留一条
 *    ±`0.008r` 的**无沟槽平滑间隙**（模拟曲目之间的无纹带）。
 *  - ⚠️ 沟槽必须画在旋转层内：疏密带随盘转，转动才看得出来。若沟槽是完全均匀的同心圆，
 *    转起来视觉上是静止的（只有标签在动）。
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawVinylGrooves(radius: Float) {
    val inner = radius * 0.40f
    val outer = radius * 0.96f
    // 曲目之间的平滑间隙（相对半径位置）；容差 0.008r ⇒ 每个间隙约 2~3 条沟槽的宽度
    val gaps = floatArrayOf(0.545f, 0.665f, 0.800f)
    var groove = outer
    while (groove > inner) {
        val rel = groove / radius
        val step = radius * when {
            rel > 0.90f -> 0.0175f      // 最外侧引子段：疏
            rel > 0.52f -> 0.0072f      // 主音轨区：极密
            else -> 0.0115f             // 靠标签的收尾段：略疏
        }
        val inGap = gaps.any { kotlin.math.abs(rel - it) < 0.008f }
        if (!inGap) {
            drawCircle(
                color = Color.White.copy(alpha = 0.040f),
                radius = groove,
                center = center,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = radius * 0.0026f),
            )
        }
        groove -= step
    }
}

/**
 * 黑胶盘面的环境反射光（画在**旋转层之外** ⇒ 不随唱片旋转）。
 *
 * 手机实测反馈（2026-12-13）「原来在唱片上的光还应该保留，但光不应该随着唱片旋转而旋转，
 * 而且光影不应该突兀地变化到有光和没光」：
 *  - **保留光**：一条固定角度的高光带，峰值在 `0.875`（sweep 角度 0 = 3 点钟、顺时针 ⇒
 *    0.875 ≈ **右上 1~2 点钟**，与封面阴影的「光从右上来」同一个光源）。
 *  - **不随盘转**：本函数画在不带 `graphicsLayer(rotationZ)` 的独立 Canvas 上，盘面沟槽在它
 *    下面转，光原地不动 —— 这才是「房间里的光照在盘上」的物理关系。
 *  - **不突兀**：用 `sweepGradient` + 多档 stops 让 alpha 从 0 平滑升起再平滑落回 0（端点都是
 *    全透明 ⇒ 首尾无缝）。⛔ 不要退回 `drawArc(useCenter = true)`：扇形的两条直线切口就是
 *    用户说的「突兀地变化到有光和没光」。
 *  - 左下 `0.345` 处留一点极淡的对侧反光，避免盘面另一半死黑。
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawVinylSheen(radius: Float) {
    drawCircle(
        brush = Brush.sweepGradient(
            0.000f to Color.Transparent,
            0.300f to Color.Transparent,
            0.345f to Color.White.copy(alpha = 0.022f),   // 左下：环境对侧微弱反光
            0.400f to Color.Transparent,
            0.780f to Color.Transparent,
            0.825f to Color.White.copy(alpha = 0.045f),   // 主光带边缘
            0.875f to Color.White.copy(alpha = 0.095f),   // 主光带峰值（右上）
            0.925f to Color.White.copy(alpha = 0.045f),   // 主光带边缘
            0.970f to Color.Transparent,
            1.000f to Color.Transparent,
            center = center,
        ),
        radius = radius,
        center = center,
    )
}

/**
 * 沉浸页封面舞台：承载阴影、两种样式、上下键与上下滑切换、点击退出。
 *
 * @param style 当前样式（由 Activity 持有）
 * @param songKey 歌曲 id，用于切歌重置黑胶角度
 * @param onSwitchStyle 切换回调（调用方写回 Activity 状态）
 * @param onExit 点击退出沉浸
 * @param focusRequester 外部焦点请求器；进入沉浸页时由调用方 request
 * @param requestFocusOnLaunch 是否在进入组合时主动请求焦点（逐帧重试，直到真的拿到焦点）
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
    var stageFocused by remember { mutableStateOf(false) }

    // 进场焦点（I1）：单次 requestFocus() 在首帧会抛异常被吞 ⇒ 逐帧重试直到拿到焦点
    RequestFocusOnLaunchWithRetry(
        focusRequester = activeFocusRequester,
        isFocused = { stageFocused },
        enabled = requestFocusOnLaunch,
    )

    BoxWithConstraints(
        modifier = modifier
            .focusRequester(activeFocusRequester)
            .onFocusChanged { stageFocused = it.isFocused }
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
            animationSpec = tween(FlatMotion.STANDARD),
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
                ImmersiveCoverStyle.PHOTO -> {
                    // ℹ️ 不可达占位：真实现在 NowPlayingScreen 的沉浸分派里 ——
                    // 两处（横屏 `PhotoImmersiveScreen` / 竖屏沉浸分支）都先
                    // `if (coverStyle == PHOTO) { PhotoPortraitStage(...); return }`，
                    // 能走到 `VinylCoverStage` 的只有 COVER / VINYL。
                    // 保留本分支仅为 `when` 穷尽（新增样式要在这里落实现，不要留 else）。
                    // ⛔ 不要把它当成「写真档的第二条渲染路径」去改。
                    CoverSquare(
                        side = coverSide,
                        songKey = songKey,
                        coverCandidates = coverCandidates,
                        isPlaying = isPlaying,
                    )
                }
            }
        }
    }
}

/** 带 1px hairline 边界的方形封面（两种样式共用；v1.12 取消自绘阴影）。 */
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
            .clip(IMMERSIVE_COVER_SHAPE)
            .background(Color.Black)
            .border(1.dp, NasMusicColors.Hairline, IMMERSIVE_COVER_SHAPE),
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
