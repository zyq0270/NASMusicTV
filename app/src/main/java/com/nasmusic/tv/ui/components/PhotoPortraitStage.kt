package com.nasmusic.tv.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.nasmusic.tv.data.model.ArtistPhoto
import com.nasmusic.tv.data.model.PhotoCarouselPolicy
import com.nasmusic.tv.data.model.PhotoCarouselState
import com.nasmusic.tv.data.model.PhotoQuality
import com.nasmusic.tv.ui.theme.LocalLyricsTheme
import com.nasmusic.tv.ui.theme.LyricResolution
import com.nasmusic.tv.ui.theme.LocalUiMode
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

// 接缝与延展底由 [PhotoEdgeBackdrop] 生成（方案 §5.8）：
// 8dp 边缘列拉伸保无缝 + 40dp 过渡 + 1/16 重糊；清晰层不再做 alpha 羽化。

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
internal val STAGE_FALLBACK = Color(0xFF14141A)

/**
 * 写真舞台的「底 + 前景槽」：**整页一张合成图（左清晰写真 + 右同源泛化底）** + 歌词 scrim。
 *
 * 层级（自下而上）：
 *  0. 兜底色（[STAGE_FALLBACK]）：合成图未就绪 / URL 为空时可见。
 *  1. 合成图（[PhotoEdgeBackdrop]）：由同一 URL 的 1280/1080 解码位图在 IO 线程合成
 *     （左段原图、右段多色噪声云 + 锚点列/行 32dp 渐变接缝、末端 0.60 暗化），
 *     按 `url|方向|尺寸` 缓存 2 份；换 URL 自动换底。
 *  2. 前景槽 [content]：落在舞台上（歌词等覆盖内容），底与手势仍由本组件负责。
 *
 * ⛔ 空白区没有任何「硬裁剪」或卡片边界：接缝过渡已在合成图内部完成（方案 §5.8），
 *    肉眼看到的是一块连续的底。
 *
 * @param photo 当前写真（可为空；空时只铺兜底色，纯黑底分支由 [PhotoPortraitStage] 处理）
 * @param orientation 横屏 / 竖屏（决定清晰段在左还是在上）
 * @param edgeFraction 清晰段占据舞台宽度（横屏）或高度（竖屏）的比例，当前 0.5 / 0.6
 */
@Composable
fun PhotoEdgeExtension(
    photo: ArtistPhoto?,
    orientation: PhotoOrientation,
    edgeFraction: Float,
    modifier: Modifier = Modifier,
    edge: EdgeBackdrop? = null,
) {
    Box(modifier = modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(STAGE_FALLBACK))
        if (edge != null) {
            Image(
                bitmap = edge.composite,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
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

/** 写真舞台向外暴露的背景信息（供 overlay 内的歌词选色统计）。 */
data class PhotoBackdropInfo(
    val hasPhoto: Boolean,
    val fieldColors: List<Color>?,
    val orientation: PhotoOrientation,
    val screenWidthPx: Int,
    val screenHeightPx: Int,
    val cleanWidthPx: Int,
    val cleanHeightPx: Int,
    val fallbackColor: Color,
)

/**
 * 写真档的歌词主题覆盖：直接消费背景解析结果 [LyricResolution] 的 5 个角色色。
 *
 * 保留写真既有三档文字阴影（由 [photoLyricsThemeData] 提供）；
 * 已删除早期为 `LyricsView` 直读 `NasMusicColors.Primary` 而做的调色板兼容覆盖（`LyricsView` 现读 [LocalLyricsTheme]）。
 */
@Composable
fun PhotoLyricsTheme(
    quality: PhotoQuality,
    resolution: LyricResolution,
    content: @Composable () -> Unit,
) {
    val base = photoLyricsThemeData(
        accent = PhotoAccent,
        lowQualityBackdrop = quality == PhotoQuality.LOW,
    )
    val theme = base.copy(
        currentLine = base.currentLine.copy(color = resolution.colors.current),
        normalLine = base.normalLine.copy(color = resolution.colors.normal),
        dimLine = base.dimLine.copy(color = resolution.colors.dim),
        playedLine = base.playedLine.copy(color = resolution.colors.played),
        sungLine = base.sungLine.copy(color = resolution.colors.sung),
    )
    CompositionLocalProvider(LocalLyricsTheme provides theme) {
        content()
    }
}

/**
 * 沉浸页写真舞台（方案 §12.6）。
 *
 * 全部质量档（含 LOW 头像）都铺满清晰层、右侧是同源扩展底（真机反馈 2026-12-13：
 * 「头像降级显示成小图太难看」⇒ 卡片档已废弃）；
 *  - 无图（Loading 解析在途 / Empty 确认无图 / 解析失败）⇒ **纯黑底**（真机反馈
 *    2026-12-13 21:33：先把歌词显示出来，等写真就绪再切合成图 + scrim）；
 *  - Empty 稳态通常一闪而过：确认无图后 AppRoot 会自动回落 COVER 并记录
 *    songsWithoutPhotos（见下方「原决策已被覆盖」段）。
 *
 * 焦点条款（方案 I1）：进场即请求焦点，带回退重试（[RequestFocusOnLaunchWithRetry]）。
 * 单次 `requestFocus()` 在首帧（尤其从持久化恢复 PHOTO 档的首次组合）会抛异常被吞 ⇒
 * 焦点落空 ⇒ D-Pad ↑/↓ 落到别的节点上，样式切换失效（真机反馈 2026-12-19）。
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
 * @param photoCarousel 轮播状态（仅用于日志行；展示内容以 [photo] 为准）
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
    /** 歌词层等覆盖内容：由页面放在模糊底之上，底与手势仍由本组件负责 */
    overlay: @Composable BoxScope.(PhotoBackdropInfo) -> Unit = {},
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

    var stageFocused by remember { mutableStateOf(false) }

    // 焦点（I1）：节点首帧可能尚未 attach / 布局 ⇒ 逐帧重试直到真正拿到焦点，之后不抢回
    RequestFocusOnLaunchWithRetry(
        focusRequester = focusRequester,
        isFocused = { stageFocused },
    )

    // 日志（方案 §12.8 tag = PhotoStage）：真机排查「有图 / 占位 / 第几张 / 是否在播」靠这一行
    LaunchedEffect(visiblePhoto?.url, photoCarousel, isPlaying) {
        AppLog.d(
            "PhotoStage",
            "url=${visiblePhoto?.url} quality=${visiblePhoto?.quality} " +
                "playing=$isPlaying state=$photoCarousel",
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .onFocusChanged { stageFocused = it.isFocused }
            // ⛔ **不得**在这里再叠 `.focusable()`（电视 D-Pad 上下键切不回封面/黑胶，真机 2026-12-22）：
            //    `clickable` 在**非触控模式**（电视 / 遥控器）自带一个焦点目标
            //    （`focusableInNonTouchMode`）和自带 KeyInput（确认键）；再显式 `.focusable()` 就成
            //    **两个焦点目标**。`focusRequester` 取链上第一个（那个 `.focusable()`），而
            //    `onPreviewKeyEvent` 落在 `clickable` 的焦点目标里（不属于前者的 local KeyInput）
            //    ⇒ 电视上方向键收不到、手机（触控模式 clickable 无焦点目标）却能滑。
            //    与 `VinylCoverStage` 一致：只留 `clickable` 这一个焦点目标。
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
        val widthPx = with(density) { maxWidth.toPx() }.toInt().coerceAtLeast(1)
        val heightPx = with(density) { maxHeight.toPx() }.toInt().coerceAtLeast(1)
        val isTv = LocalUiMode.current == UiMode.TV
        val edge = rememberEdgeBackdrop(
            url = visiblePhoto?.url,
            screenWpx = widthPx,
            screenHpx = heightPx,
            orientation = orientation,
            edgeFraction = edgeFraction,
            isTv = isTv,
            pxPerDp = density.density,
        )
        val horizontalFallbackW = (widthPx * edgeFraction).toInt().coerceAtLeast(1)
        val verticalFallbackH = (heightPx * edgeFraction).toInt().coerceAtLeast(1)
        val info = PhotoBackdropInfo(
            hasPhoto = visiblePhoto != null,
            fieldColors = edge?.fieldColors,
            orientation = orientation,
            screenWidthPx = widthPx,
            screenHeightPx = heightPx,
            cleanWidthPx = edge?.cleanWidthPx ?: if (horizontal) horizontalFallbackW else widthPx,
            cleanHeightPx = edge?.cleanHeightPx ?: if (horizontal) heightPx else verticalFallbackH,
            fallbackColor = if (visiblePhoto == null) Color.Black else STAGE_FALLBACK,
        )
        when {
            // 无图（加载中 / 解析失败 / 空）：先用纯黑底把歌词显示出来，
            // 等写真加载完成后再切换到合成图 + scrim（真机反馈 2026-12-13 21:33）。
            visiblePhoto == null ->
                Box(Modifier.fillMaxSize().background(Color.Black))

            else -> {
                PhotoEdgeExtension(
                    photo = visiblePhoto,
                    orientation = orientation,
                    edgeFraction = edgeFraction,
                    modifier = Modifier.fillMaxSize(),
                    edge = edge,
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

        // 歌词等覆盖内容：无论有没有写真都显示；无图时背景是黑色，不再等背景算完。
        overlay(info)
    }
}

// ── 内部实现 ──────────────────────────────────────────────────────────────

// ⛔ 这里曾有三个未接线函数（Loading 中性占位 / Empty 渐变占位 / 接缝蒙版刷），
// 2026-12-14 v2.39.52 审阅后删除：当前 when 只有「纯黑底 / 合成图」两分支，
// 三者全项目无调用点；「暂无写真」字符串资源保留（strings 门禁按名计数，且语义仍有效）。



