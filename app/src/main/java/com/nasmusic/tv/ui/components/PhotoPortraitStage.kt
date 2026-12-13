package com.nasmusic.tv.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nasmusic.tv.R
import com.nasmusic.tv.data.model.ArtistPhoto
import com.nasmusic.tv.data.model.PhotoCarouselPolicy
import com.nasmusic.tv.data.model.PhotoCarouselState
import com.nasmusic.tv.data.model.PhotoQuality
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.LocalLyricsTheme
import com.nasmusic.tv.ui.theme.LocalNasPalette
import com.nasmusic.tv.ui.theme.LocalUiMode
import com.nasmusic.tv.ui.theme.NasOverlayColors
import com.nasmusic.tv.ui.theme.PhotoAccent
import com.nasmusic.tv.ui.theme.UiMode
import com.nasmusic.tv.ui.theme.photoLyricsThemeData
import com.nasmusic.tv.util.AppLog

/**
 * 写真舞台的方向（方案 §12.6）：横屏「左清晰 + 右扩展」，竖屏「上清晰 + 下扩展」。
 *
 * ⛔ 不要合并成一个 `isVertical: Boolean`：羽化方向、暗化梯度、卡片落位全都要按档位分叉，
 * 布尔参数会让每个分支读起来都要先反一次逻辑。
 */
enum class PhotoOrientation { Horizontal, Vertical }

// ── 版式常量（P0 取值；亮图/暗图/低清三类素材实机验收后回填，见方案 §5.2 / §13.3）────

/** 横屏清晰层占舞台宽度的比例（真机反馈 2026-12-13：与封面/唱片档一致改 0.5，左右各半） */
private const val HORIZONTAL_EDGE_FRACTION = 0.5f

/** 竖屏清晰层占舞台高度的比例（与封面档 PORTRAIT_IMMERSIVE_COVER_MAX_RATIO 一致改 0.6） */
private const val VERTICAL_EDGE_FRACTION = 0.6f

/**
 * 接缝羽化长度：取策略区间（160–240dp）的中值 ⇒ 200dp。
 *
 * ⚠️ 这是本组件**唯一**的「柔化宽度」真源：清晰层在最后这么长的一段里 alpha 由 1 淡到 0，
 * 扩展层从下面接管。实机若仍能看出缝，先加长度（上限 240dp），再考虑加深色带 ——
 * 长度不够时任何颜色处理都救不回「两块底」的观感。
 */
private val FEATHER = ((PhotoCarouselPolicy.FEATHER_MIN_DP + PhotoCarouselPolicy.FEATHER_MAX_DP) / 2f).dp

/** 扩展区基础暗化（P0 固定值；P1 改为按扩展层平均亮度自适应的 clamp 公式） */
private const val EXTENSION_DIM_ALPHA = 0.35f

/** 歌词列左缘：横向 scrim 从这里 0 起坡到右缘峰值（横屏与清晰层右缘同一条线） */
private const val LYRICS_COLUMN_START = 0.5f

/** 横向 scrim 峰值（P0 固定 0.60） */
private const val LYRICS_COLUMN_PEAK = 0.60f

/** 底部纵向 scrim：0.60 处仍是 0，到底部 0.55（承接歌名 / 进度线） */
private const val HORIZONTAL_BOTTOM_SCRIM_START = 0.60f
private const val HORIZONTAL_BOTTOM_SCRIM_PEAK = 0.55f

/** 竖屏：歌词区在下半屏，scrim 从 0.6 起坡、底部 0.72（与清晰层下缘同一条线） */
private const val VERTICAL_BOTTOM_SCRIM_START = 0.6f
private const val VERTICAL_BOTTOM_SCRIM_PEAK = 0.72f

/** 兜底色：图片未就绪 / 空态基色（与沉浸页背板同值，避免出现纯黑死区） */
private val STAGE_FALLBACK = Color(0xFF14141A)

/**
 * 写真舞台的「底 + 前景槽」：**左侧清晰写真 + 同源低分辨率扩展底 + 接缝羽化**。
 *
 * 层级（自下而上，对应方案 §5.1 的 L0–L4）：
 *  0. 兜底色（[STAGE_FALLBACK]）
 *  1. 扩展底：**同一 URL 另发一个 128px 请求**，`ContentScale.Crop` 铺满整个舞台。
 *     放大插值本身就是柔化（API 22 也生效）；API 31+ 再叠一层 `blur(20dp)` 提升质感。
 *  2. 扩展区基础暗化：横向/纵向渐变，从「清晰层边缘 − 羽化」起坡、到清晰层边缘到满 ⇒
 *     不会在清晰图消失的地方留下一条亮度突变。
 *  3. 清晰层：`size(1280/1080)` 解码、`ContentScale.Crop`、`alignment = TopCenter`（人像安全），
 *     右缘/下缘用 **alpha 蒙版**（`BlendMode.DstIn`）淡出到 0。
 *  4. 前景槽 [content]：落在清晰层区域（同尺寸 Box）里，LOW 档在这里放 [PhotoCard]。
 *
 * ⛔ 空白区没有任何「硬裁剪」或卡片边界：清晰层与扩展底的重叠靠第 3 步的 alpha 渐隐
 *    完成，肉眼看到的是一块连续的底（方案 §5.3）。
 *
 * ⚠️ 为什么羽化用 alpha 蒙版而不是「叠一层同色渐变」：叠色只能给接缝**染色**，
 *    并不能让下面的扩展底透出来 —— 那样缝还在，只是缝上多了一条色带。
 *
 * @param photo 当前写真（可为空；空时只铺兜底色，由调用方负责空态文案）
 * @param orientation 横屏 / 竖屏（决定清晰层位置与羽化方向）
 * @param edgeFraction 清晰层占据舞台宽度（横屏）或高度（竖屏）的比例，约 0.55–0.58
 * @param feather 羽化长度（dp），建议 160–240
 */
@Composable
fun PhotoEdgeExtension(
    photo: ArtistPhoto?,
    orientation: PhotoOrientation,
    edgeFraction: Float,
    feather: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val url = photo?.url?.takeIf { it.isNotBlank() }
    val horizontal = orientation == PhotoOrientation.Horizontal
    val isTv = LocalUiMode.current == UiMode.TV

    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val heightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val featherPx = with(density) { feather.toPx() }
        val cleanExtent = if (horizontal) maxWidth * edgeFraction else maxHeight * edgeFraction
        val cleanExtentPx = if (horizontal) widthPx * edgeFraction else heightPx * edgeFraction

        // ⚠️ 同一个 URL 发两次请求是**有意**的：清晰层按清晰区实际像素解码（上限 1080/1280），
        //    扩展层只要 128 宽。两次请求命中同一个网络/磁盘缓存，只多付一次小解码；
        //    换来的是「右半屏永远不糊成块、左半屏永远清晰」。若合成一张大图再模糊，低端 TV 会掉帧。
        // ⚠️ 解码宽度必须按**清晰区实际像素**算（真机反馈 2026-12-13）：曾按 min(屏宽, 1080) 封顶，
        //    手机 density 3 下清晰区实际渲染 ~1470px、1080 的解码被放大 1.36 倍 ⇒ 整层发糊。
        val cleanDecodeWidth = remember(horizontal, widthPx, heightPx, edgeFraction) {
            minOf(
                if (horizontal) cleanExtentPx else widthPx,
                if (horizontal) widthPx else cleanExtentPx,
            ).toInt().coerceIn(
                1,
                if (isTv) PhotoCarouselPolicy.FULL_DECODE_MAX_TV
                else PhotoCarouselPolicy.FULL_DECODE_MAX_PHONE,
            )
        }
        val cleanRequest = remember(url, cleanDecodeWidth) {
            url?.let {
                ImageRequest.Builder(context)
                    .data(it)
                    .size(cleanDecodeWidth)
                    .crossfade(false)
                    .build()
            }
        }
        val extensionRequest = remember(url) {
            url?.let {
                ImageRequest.Builder(context)
                    .data(it)
                    .size(PhotoCarouselPolicy.EXTENSION_DECODE_PX)
                    .crossfade(false)
                    .build()
            }
        }

        // 全部质量档（含 LOW 头像）都铺满清晰层：真机反馈 2026-12-13「头像降级显示成小图太难看」，
        // 卡片档（0.38 宽小图）已废弃；低清素材靠扩展底柔化过渡，观感可接受。
        val showCleanLayer = cleanRequest != null

        val dimBrush = remember(horizontal, widthPx, heightPx, featherPx) {
            extensionDimBrush(horizontal, edgeFraction, featherPx, widthPx, heightPx)
        }
        val featherMask = remember(horizontal, cleanExtentPx, featherPx) {
            featherMaskBrush(horizontal, cleanExtentPx, featherPx)
        }

        // L0 兜底色
        Box(Modifier.fillMaxSize().background(STAGE_FALLBACK))

        // L1 扩展底（低分辨率 + 放大即柔化）
        if (extensionRequest != null) {
            AsyncImage(
                model = extensionRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .then(extensionBlur()),
            )
        }

        // L2 扩展区基础暗化（渐变起坡，避免与清晰层交界处出现亮度台阶）
        Box(Modifier.fillMaxSize().background(dimBrush))

        // L3 清晰层 + 接缝羽化
        if (showCleanLayer && cleanRequest != null) {
            Box(
                modifier = if (horizontal) {
                    Modifier.width(cleanExtent).fillMaxHeight()
                } else {
                    Modifier.fillMaxWidth().height(cleanExtent)
                },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // ⚠️ 必须先离屏合成，`DstIn` 才只作用于本层内容；否则会把
                        //    整窗外内容都按渐变「挖掉」（那是整块舞台消失，不是羽化）。
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(brush = featherMask, blendMode = BlendMode.DstIn)
                        },
                ) {
                    AsyncImage(
                        model = cleanRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        // 人像安全：竖构图裁到本区时优先保留上三分之一（脸）
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

    }
}

/**
 * 歌词可读性 scrim（静态 Brush，⛔ 不做每帧绘制、⛔ 不加毛玻璃）。
 *
 * 两层叠加，对应方案 §5.1 的 L5 / L6：
 *  - **横向**（仅横屏）：歌词列左缘 0 → 右缘 [columnPeakAlpha]，
 *    把右半屏压暗、左侧写真保持清晰；渐变从 0 起，所以不会在 0.58 处留下竖线。
 *  - **纵向**：歌词区下沿之前 0 → 底部峰值，承接左下歌名/歌手与细进度线。
 *
 * @param orientation 横屏叠两层；竖屏只叠纵向（歌词在下半屏、通栏）
 */
@Composable
fun LyricsScrim(
    orientation: PhotoOrientation,
    modifier: Modifier = Modifier,
    columnStart: Float = LYRICS_COLUMN_START,
    columnPeakAlpha: Float = LYRICS_COLUMN_PEAK,
    bottomStart: Float = HORIZONTAL_BOTTOM_SCRIM_START,
    bottomPeakAlpha: Float = HORIZONTAL_BOTTOM_SCRIM_PEAK,
) {
    val columnBrush = remember(columnStart, columnPeakAlpha) {
        Brush.horizontalGradient(
            0f to Color.Transparent,
            columnStart.coerceIn(0f, 1f) to Color.Transparent,
            1f to Color.Black.copy(alpha = columnPeakAlpha.coerceIn(0f, 1f)),
        )
    }
    val bottomBrush = remember(bottomStart, bottomPeakAlpha) {
        Brush.verticalGradient(
            0f to Color.Transparent,
            bottomStart.coerceIn(0f, 1f) to Color.Transparent,
            1f to Color.Black.copy(alpha = bottomPeakAlpha.coerceIn(0f, 1f)),
        )
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (orientation == PhotoOrientation.Horizontal) {
                    Modifier.background(columnBrush)
                } else {
                    Modifier
                },
            )
            .background(bottomBrush),
    )
}

/**
 * 写真档的歌词主题覆盖（方案 §5.4 / §12.6）：只影响传给它的子树。
 *
 * ① 把 [LocalLyricsTheme] 换成暖橙当前行版本（[photoLyricsThemeData]）；
 * ② ⚠️ **P0 兼容层**：`LyricsView` 目前画当前行 / 逐字高亮时直接读 `NasMusicColors.Primary`
 *    与 `NasMusicColors.KaraokeHighlight`，**不读** `LocalLyricsTheme` ⇒ 只覆盖歌词主题
 *    是看不见暖橙的。这里把子树内的调色板 `primary` / `karaokeHighlight` 一并换成 [accent]，
 *    视觉才落到目标稿；封面/黑胶档不在该子树内，颜色不受影响。
 *    等 `LyricsView` 改为消费 `LocalLyricsTheme.currentLine`（P1）后，这层调色板覆盖即可删除。
 *
 * @param quality 当前图片质量（LOW 的底更花 ⇒ 阴影略加重）
 * @param accent 当前行颜色（P0 恒为 [PhotoAccent]）
 */
@Composable
fun PhotoLyricsTheme(
    quality: PhotoQuality,
    accent: Color,
    content: @Composable () -> Unit,
) {
    val lyricsTheme = photoLyricsThemeData(
        accent = accent,
        lowQualityBackdrop = quality == PhotoQuality.LOW,
    )
    val palette = LocalNasPalette.current
    val lyricsPalette = remember(palette, accent) {
        palette.copy(primary = accent, karaokeHighlight = accent)
    }
    CompositionLocalProvider(
        LocalLyricsTheme provides lyricsTheme,
        LocalNasPalette provides lyricsPalette,
    ) {
        content()
    }
}

/**
 * 沉浸页写真舞台（方案 §12.6）。
 *
 * 全部质量档（含 LOW 头像）都铺满清晰层、右侧是同源扩展底（真机反馈 2026-12-13：
 * 「头像降级显示成小图太难看」⇒ 卡片档已废弃）；
 *  - Loading（解析在途）⇒ 中性占位（⛔ 不提前显示「暂无写真」文案）；
 *  - Empty（解析完成且无图）⇒ accent 渐变 + 「暂无写真」小字。
 *
 * 焦点条款（方案 I1）：进场即 `requestFocus()`。没有它，PHOTO 档的 D-Pad ↑/↓
 * 会落到别的节点上 ⇒ 样式切换失效（相对 COVER/VINYL 是行为回退）。
 *
 * 切样式手势（与 VinylCoverStage 同款链，真机反馈 2026-12-13 补）：
 * D-Pad ↑/↓ 与上下滑动都切样式（上滑→next、下滑→previous，阈值复用
 * [IMMERSIVE_COVER_SWIPE_THRESHOLD_DP] 与 [styleAfterVerticalSwipe]，⛔ 不复制第二份阈值）。
 *
 * ⚠️ 原「无图不自动跳样式」决策已被真机反馈覆盖（2026-12-13）：确认无图后
 * AppRoot 会**自动回落 COVER** 并记录 songsWithoutPhotos，切样式入口据此跳过 PHOTO；
 * 本舞台的 Empty 分支只是回落完成前的一帧防御。
 *
 * @param photo 当前写真（由 `PhotoCarouselController.currentPhoto` 提供，舞台不二次推导）
 * @param photoCarousel 轮播状态（Loading 占位 / Empty 空态分支据此分流；展示内容以 [photo] 为准）
 * @param isPlaying 播放中（P0 只记录日志；Ken Burns 缩放留给 P1，默认关闭）
 * @param onPhotoClick 点击 / OK 键：沿用「点击退出沉浸」
 * @param currentStyle 当前沉浸样式（previous/next 与滑动方向判定用）
 * @param onSwitchStyle 切样式回调（与 [currentStyle] 一起判定目标样式）
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PhotoPortraitStage(
    photo: ArtistPhoto?,
    orientation: PhotoOrientation,
    isPlaying: Boolean,
    photoCarousel: PhotoCarouselState,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    onPhotoClick: () -> Unit,
    currentStyle: ImmersiveCoverStyle = ImmersiveCoverStyle.COVER,
    onSwitchStyle: (ImmersiveCoverStyle) -> Unit = {},
) {
    val horizontal = orientation == PhotoOrientation.Horizontal
    val edgeFraction = if (horizontal) HORIZONTAL_EDGE_FRACTION else VERTICAL_EDGE_FRACTION
    val interaction = remember { MutableInteractionSource() }
    val visiblePhoto = photo?.takeIf { it.url.isNotBlank() }

    // pointerInput(Unit) 不随重组重启 ⇒ 样式与回调都要经 rememberUpdatedState 取最新值，
    // 否则闭包会捕获首帧的旧样式 / 旧回调（照抄 VinylCoverStage 的做法）
    val currentStyle by rememberUpdatedState(currentStyle)
    val onSwitchStyle by rememberUpdatedState(onSwitchStyle)
    val density = LocalDensity.current
    var dragAccum by remember { mutableFloatStateOf(0f) }

    // 焦点（I1）：节点可能尚未布局 ⇒ 包一层 try；下一帧由布局完成后的重组兜住
    LaunchedEffect(Unit) {
        try {
            focusRequester.requestFocus()
        } catch (_: Exception) {
            // 忽略：尚未 attach 到窗口时会抛，进入下一帧再来
        }
    }

    // 日志（方案 §12.8 tag = PhotoStage）：真机排查「有图 / 占位 / 第几张 / 是否在播」靠这一行
    LaunchedEffect(visiblePhoto?.url, photoCarousel, isPlaying) {
        AppLog.d(
            "PhotoStage",
            "url=${visiblePhoto?.url} quality=${visiblePhoto?.quality} " +
                "playing=$isPlaying state=$photoCarousel",
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .focusable()
            .clickable(
                interactionSource = interaction,
                // ⛔ 不加 ripple：整块写真上的水波纹观感差（与黑屏舞台同口径）
                indication = null,
                onClick = onPhotoClick,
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
    ) {
        when {
            // Loading（解析在途）：中性占位 —— ⛔ 不提前显示「暂无写真」黑框
            visiblePhoto == null && photoCarousel is PhotoCarouselState.Loading ->
                PhotoLoadingPlaceholder(
                    orientation = orientation,
                    accent = PhotoAccent,
                    modifier = Modifier.fillMaxSize(),
                )

            // Empty（解析完成且无图）：accent 渐变 + 小字（回落 COVER 前一帧的防御）
            visiblePhoto == null ->
                PhotoEmptyStage(
                    orientation = orientation,
                    accent = PhotoAccent,
                    modifier = Modifier.fillMaxSize(),
                )

            else -> {
                PhotoEdgeExtension(
                    photo = visiblePhoto,
                    orientation = orientation,
                    edgeFraction = edgeFraction,
                    feather = FEATHER,
                    modifier = Modifier.fillMaxSize(),
                )
                LyricsScrim(
                    orientation = orientation,
                    modifier = Modifier.fillMaxSize(),
                    bottomStart = if (horizontal) {
                        HORIZONTAL_BOTTOM_SCRIM_START
                    } else {
                        VERTICAL_BOTTOM_SCRIM_START
                    },
                    bottomPeakAlpha = if (horizontal) {
                        HORIZONTAL_BOTTOM_SCRIM_PEAK
                    } else {
                        VERTICAL_BOTTOM_SCRIM_PEAK
                    },
                )
            }
        }
    }
}

// ── 内部实现 ──────────────────────────────────────────────────────────────

/**
 * Loading 占位（解析在途）：中性 accent 渐变底，⛔ 不显示「暂无写真」文案、⛔ 不用
 * [STAGE_FALLBACK] 深黑底 —— 解析完成前提前出现「暂无写真」黑框是真机反馈
 * （2026-12-13）的观感问题；这一态只给一个「正在来」的轻底色。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PhotoLoadingPlaceholder(
    orientation: PhotoOrientation,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val horizontal = orientation == PhotoOrientation.Horizontal
    // 基色比 STAGE_FALLBACK 略亮一档 + accent 光晕：解析在途时舞台不是一块死黑
    val base = Color(0xFF1C1C24)
    val brush = remember(accent) {
        Brush.linearGradient(
            listOf(accent.copy(alpha = 0.10f), Color.Transparent),
        )
    }
    Box(
        modifier
            .fillMaxSize()
            .background(base)
            .background(brush),
    ) {
        Box(
            modifier = if (horizontal) {
                Modifier.fillMaxWidth(HORIZONTAL_EDGE_FRACTION).fillMaxHeight()
            } else {
                Modifier.fillMaxWidth().fillMaxHeight(VERTICAL_EDGE_FRACTION)
            },
        )
    }
}

/**
 * 无图占位（方案 §5.1「无图」）：accent 渐变 + 小字。
 *
 * ⚠️ 真机反馈（2026-12-13）已把「不自动跳样式」改为「确认无图 → AppRoot 自动回落 COVER
 * 并记录 songsWithoutPhotos」—— 本分支只是回落完成前的一帧防御，稳态下不再常驻。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PhotoEmptyStage(
    orientation: PhotoOrientation,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val horizontal = orientation == PhotoOrientation.Horizontal
    val brush = remember(accent) {
        // 先铺基色再叠 accent 光晕：只用「accent → 透明」的渐变会让中间一段透出
        // 舞台背后的东西（空态不该看到下层内容）
        Brush.linearGradient(
            listOf(accent.copy(alpha = 0.32f), Color.Transparent),
        )
    }
    Box(modifier = modifier.background(STAGE_FALLBACK).background(brush)) {
        Box(
            modifier = if (horizontal) {
                Modifier.fillMaxWidth(HORIZONTAL_EDGE_FRACTION).fillMaxHeight()
            } else {
                Modifier.fillMaxWidth().fillMaxHeight(VERTICAL_EDGE_FRACTION)
            },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.photo_empty),
                color = NasOverlayColors.OnArtworkSecondary,
                fontSize = FontSize.small(),
            )
        }
    }
}

/**
 * 扩展层柔化：API 31+ 叠 `blur(20dp)`；更低版本**只靠 128px 解码后的放大插值**。
 *
 * ⛔ 核心柔化绝不能依赖 `Modifier.blur`：API < 31 是 no-op，而本项目的主力设备
 *    （创维 5.1.1 / API 22）正好在门槛之下 —— 那样扩展底会退化成「一张放大的硬边图」。
 */
private fun extensionBlur(): Modifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(20.dp) else Modifier

/**
 * 扩展区基础暗化渐变：从「清晰层边缘 − 羽化」起坡、到清晰层边缘达到满 alpha。
 *
 * ⚠️ 不能做成「从清晰层边缘起、直接满 alpha」的一块矩形：清晰图在边缘已淡到 0，
 *    紧邻的扩展底若突然从 0 跳到 0.35，就在同一条竖线上出现亮度台阶 —— 缝又回来了。
 */
private fun extensionDimBrush(
    horizontal: Boolean,
    edgeFraction: Float,
    featherPx: Float,
    widthPx: Float,
    heightPx: Float,
): Brush {
    val full = Color.Black.copy(alpha = EXTENSION_DIM_ALPHA)
    return if (horizontal) {
        val edge = widthPx * edgeFraction
        val rampStart = ((edge - featherPx) / widthPx).coerceIn(0f, 1f)
        val edgeStop = (edge / widthPx).coerceIn(0f, 1f)
        Brush.horizontalGradient(
            0f to Color.Transparent,
            rampStart to Color.Transparent,
            edgeStop to full,
            1f to full,
        )
    } else {
        val edge = heightPx * edgeFraction
        val rampStart = ((edge - featherPx) / heightPx).coerceIn(0f, 1f)
        val edgeStop = (edge / heightPx).coerceIn(0f, 1f)
        Brush.verticalGradient(
            0f to Color.Transparent,
            rampStart to Color.Transparent,
            edgeStop to full,
            1f to full,
        )
    }
}

/**
 * 羽化蒙版：白色不透明到全透明，作为 `DstIn` 的源 —— 清晰层保留到此 α 的乘积。
 *
 * 白 = 保留原样、透明 = 完全让给下面的扩展底 ⇒ 两者在羽化段内做真正的交叉淡化。
 */
private fun featherMaskBrush(horizontal: Boolean, cleanExtentPx: Float, featherPx: Float): Brush {
    val extent = cleanExtentPx.coerceAtLeast(1f)
    val solidStop = ((extent - featherPx) / extent).coerceIn(0f, 1f)
    return if (horizontal) {
        Brush.horizontalGradient(0f to Color.White, solidStop to Color.White, 1f to Color.Transparent)
    } else {
        Brush.verticalGradient(0f to Color.White, solidStop to Color.White, 1f to Color.Transparent)
    }
}

