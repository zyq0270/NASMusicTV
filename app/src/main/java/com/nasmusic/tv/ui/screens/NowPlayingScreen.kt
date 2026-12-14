package com.nasmusic.tv.ui.screens

import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.components.common.SourceBadge

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.key
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import com.nasmusic.tv.R
import com.nasmusic.tv.data.model.Lyrics
import com.nasmusic.tv.data.model.LyricsHighlightMode
import com.nasmusic.tv.data.model.PlayMode
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.ArtistPhoto
import com.nasmusic.tv.data.model.PhotoCarouselState
import com.nasmusic.tv.player.SleepTimerController
import com.nasmusic.tv.player.remainingMinutesDisplay
import com.nasmusic.tv.data.model.isRadioSong
import com.nasmusic.tv.ui.RegisterDialogBackHandler
import com.nasmusic.tv.ui.components.LyricsView
import com.nasmusic.tv.ui.components.CoverCarousel
import com.nasmusic.tv.ui.components.ControlButtonsRow
import com.nasmusic.tv.ui.components.FocusableSurface
import com.nasmusic.tv.ui.components.LocalFocusableContentColor
import com.nasmusic.tv.ui.components.KaraokePlaybackScreen
import com.nasmusic.tv.ui.components.ProgressSection
import com.nasmusic.tv.ui.components.PhotoPortraitStage
import com.nasmusic.tv.ui.components.PhotoLyricsTheme
import com.nasmusic.tv.ui.components.PhotoOrientation
import com.nasmusic.tv.ui.components.SongInfoPanel
import com.nasmusic.tv.ui.components.VolumeControl
import com.nasmusic.tv.ui.components.PHONE_TOUCH_TARGET
import com.nasmusic.tv.ui.components.portraitTouchTarget
import com.nasmusic.tv.ui.theme.NasMusicBrushes
import com.nasmusic.tv.ui.theme.NasMusicColors
import com.nasmusic.tv.ui.theme.NasOverlayColors
import com.nasmusic.tv.ui.theme.PhotoAccent
import com.nasmusic.tv.data.model.PhotoQuality

/**
 * 正在播放屏幕（主界面）
 * 左侧：专辑封面 + 歌曲信息（可聚焦）
 * 右侧：滚动歌词（可聚焦）
 * 底部：播放控制（可聚焦）
 * 使用 TV 标准 Surface 焦点管理模式
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    currentSong: Song?,
    /** 播放按钮图标真相源（用户意图，BUFFERING 时仍 true） */
    isPlaying: Boolean,
    /** 真实出声状态；仅传给逐字歌词插值时钟，默认与 isPlaying 一致以兼容其它调用点 */
    actualPlaying: Boolean = isPlaying,
    playMode: PlayMode,
    // M26：进度以 **State** 形式传入，本函数自身**不读值** ⇒ 1Hz 进度 tick 不会让
    // 这个 2300 行的播放页整体重组；只有真正读 `.value` 的叶子（时间标签 / 进度细线）会。
    progressMs: androidx.compose.runtime.State<Long>,
    durationMs: Long,
    lyrics: Lyrics?,
    lyricsAvailability: com.nasmusic.tv.data.model.LyricsAvailability,
    coverCandidates: List<String> = emptyList(),
    /** K歌背景轮播候选（艺人图 + 同艺人其他封面） */
    karaokeBackdropUrls: List<String> = emptyList(),
    /** 写真轮播状态（控制器驱动；P0 只透传给写真舞台） */
    photoCarousel: PhotoCarouselState = PhotoCarouselState.Idle,
    /** 写真当前前景图（控制器 currentPhoto，舞台不再二次推导） */
    currentPhoto: ArtistPhoto? = null,
    /** 写真点击：退出沉浸（沿用现有入口） */
    onPhotoClick: () -> Unit = {},
    highlightMode: LyricsHighlightMode = LyricsHighlightMode.LINE_BY_LINE,
    isFavorite: Boolean = false,
    isImmersiveMode: Boolean = false,
    /** 沉浸页左侧封面样式（决策 D3：仅内存态，由 Activity 持有） */
    immersiveCoverStyle: com.nasmusic.tv.ui.components.ImmersiveCoverStyle =
        com.nasmusic.tv.ui.components.ImmersiveCoverStyle.COVER,
    onSwitchImmersiveCoverStyle: (com.nasmusic.tv.ui.components.ImmersiveCoverStyle) -> Unit = {},
    onToggleImmersive: () -> Unit = {},
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayMode: () -> Unit,
    /** 队列快速切歌按钮（最左），由 Branch 控制显隐与弹窗 */
    showQuickSwitchButton: Boolean = false,
    onOpenQuickSwitch: () -> Unit = {},
    onSeek: (Long) -> Unit,
    onSwitchLyricsSource: (com.nasmusic.tv.data.model.LyricsSource) -> Unit,
    onChangeHighlightMode: (LyricsHighlightMode) -> Unit = {},
    onToggleFavorite: (() -> Unit)? = null,
    lyricsFontScale: Float = 1.0f,
    onLyricsFontScaleChange: (Float) -> Unit = {},
    coverFilterEnabled: Boolean = false,
    coverFilterBlurRadius: Float = 8f,
    coverFilterDarkOverlay: Float = 0.3f,
    // 歌曲详情信息
    technicalInfo: com.nasmusic.tv.data.model.SongTechnicalInfo? = null,
    onLoadTechnicalInfo: () -> Unit = {},
    // === K 歌页面状态（由 ViewModel 管理，切 Tab 时保持） ===
    showKaraoke: Boolean = false,
    onEnterKaraoke: () -> Unit = {},
    onEnterVisualizer: () -> Unit = {},
    onExitKaraoke: () -> Unit = {},
    // === KARAOKE 人声消除 ===
    vocalRemovalEnabled: Boolean = false,
    onToggleVocalRemoval: () -> Unit = {},
    // === MTV 音乐视频 ===
    mvAvailable: Boolean = false,
    onEnterMv: () -> Unit = {},
    remoteControlUrl: String? = null,
    /** 点击歌手名跳转到网络搜索 */
    onSearchArtist: (String) -> Unit = {},
    /** 点击歌曲名跳转到网络搜索 */
    onSearchSong: (String) -> Unit = {},
    // === v2.35.0 多码率：音质档位（方案 §5.1） ===
    /** 当前生效档位（单曲覆盖 ?: 全局默认） */
    qualityTier: Int = 0,
    /** 用户确认档位 + 生效范围 */
    onChangeQuality: (tier: Int, scope: com.nasmusic.tv.backend.network.QualityScope) -> Unit = { _, _ -> },
    // === K 歌页面：升降调 / 变速（全局记忆） ===
    pitchSemitones: Int = 0,
    playbackSpeed: Double = 1.0,
    onPreviewPitch: (Int) -> Unit = {},
    onCommitPitch: () -> Unit = {},
    onPreviewSpeed: (Double) -> Unit = {},
    onCommitSpeed: () -> Unit = {},
    onResetPitch: () -> Unit = {},
    onResetSpeed: () -> Unit = {},
    // === 分离模式（快速/高质量） ===
    isHighQualityMode: Boolean = false,
    isSeparating: Boolean = false,
    separationProgress: Pair<Float, String> = 0f to "",
    /** 高质量分离错误信息（非空时 UI 应显示错误提示） */
    hqError: String? = null,
    onToggleSeparationMode: () -> Unit = {},
    /** 清除高质量分离错误 */
    onClearHqError: () -> Unit = {},
    /** 高质量分离成功信息（非空时 UI 应显示成功提示） */
    hqSuccess: String? = null,
    /** 清除高质量分离成功信息 */
    onClearHqSuccess: () -> Unit = {},
    /** 高质量分离模型是否已下载（未下载时禁用高质量切换） */
    modelDownloaded: Boolean = false,
    // === F2-2 睡眠定时器 ===
    /** 睡眠定时器状态（null = 未启用） */
    sleepTimerState: com.nasmusic.tv.player.SleepTimerController.State? = null,
    /** 选择档位后启动定时 */
    onSleepTimerStart: (Int) -> Unit = {},
    /** 取消定时 */
    onSleepTimerCancel: () -> Unit = {},
    // === v2.36.0 竖屏（方案 §4.2）===
    /** 竖屏顶栏「收起」：回到首页（播放继续，由 MiniPlayer 承载） */
    onCollapse: () -> Unit = {},
    /** 竖屏「队列」入口 */
    onOpenQueue: () -> Unit = {},
    // === 应用内音量（应用级增益 0.0–1.0，独立于系统音量；播放页 OSD / 控制条）===
    appVolume: Float = 1f,
    onChangeAppVolume: (Float) -> Unit = {},
    /** 短曲重解析（v2.39.42） */
    onReloadCurrentSong: () -> Unit = {},
    resolvingAgain: Boolean = false,
    modifier: Modifier = Modifier
) {
    var showInfoPanel by remember { mutableStateOf(false) }
    // v2.35.0 多码率：音质选择面板显隐
    var showQualityDialog by remember { mutableStateOf(false) }
    val qualityLabel = if (currentSong?.isNetworkSong == true) {
        stringResource(com.nasmusic.tv.backend.network.QualityTiers.labelResOf(qualityTier))
    } else ""
    // F2-2b：睡眠定时弹窗显隐（按钮在歌词来源行 A+ 右侧）
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    val playPauseFocusRequester = remember { FocusRequester() }

    // ── 全屏 KARAOKE 页面 ──
    if (showKaraoke) {
        val karaoke: @Composable () -> Unit = {
            KaraokePlaybackScreen(
                currentSong = currentSong,
                isPlaying = isPlaying,
                actualPlaying = actualPlaying,
                lyrics = lyrics,
                coverCandidates = coverCandidates,
                karaokeBackdropUrls = karaokeBackdropUrls,
                coverFilterEnabled = coverFilterEnabled,
                coverFilterBlurRadius = coverFilterBlurRadius,
                progressMs = progressMs,
                durationMs = durationMs,
                vocalRemovalEnabled = vocalRemovalEnabled,
                onToggleVocalRemoval = onToggleVocalRemoval,
                onExitKaraoke = { onExitKaraoke() },
                onPlayPause = onPlayPause,
                onNext = onNext,
                onPrevious = onPrevious,
                pitchSemitones = pitchSemitones,
                playbackSpeed = playbackSpeed,
                onPreviewPitch = onPreviewPitch,
                onCommitPitch = onCommitPitch,
                onPreviewSpeed = onPreviewSpeed,
                onCommitSpeed = onCommitSpeed,
                onResetPitch = onResetPitch,
                onResetSpeed = onResetSpeed,
                isHighQualityMode = isHighQualityMode,
                isSeparating = isSeparating,
                separationProgress = separationProgress,
                hqError = hqError,
                onToggleSeparationMode = onToggleSeparationMode,
                onClearHqError = onClearHqError,
                hqSuccess = hqSuccess,
                onClearHqSuccess = onClearHqSuccess,
                modelDownloaded = modelDownloaded,
                playPauseFocusRequester = playPauseFocusRequester,
                remoteControlUrl = remoteControlUrl
            )
        }
        // K 歌画布 = 封面图 + 固定暗纱（0xCC0C1222），恒为暗底 ⇒ 强制深色调色板
        com.nasmusic.tv.ui.theme.ForceDarkPalette(karaoke)
        return
    }

    // ── 手机竖屏：双模式（封面 / 歌词）+ 左右滑切换（v2.36.0，方案 §4.2） ──
    // ⚠️ 只在 PhonePortrait 生效；TV 与手机横屏走下方现状布局（B1 硬规则）
    if (com.nasmusic.tv.ui.theme.LocalUiMode.current == com.nasmusic.tv.ui.theme.UiMode.PhonePortrait) {
        NowPlayingPortrait(
            currentSong = currentSong,
            isPlaying = isPlaying,
            actualPlaying = actualPlaying,
            playMode = playMode,
            progressMs = progressMs,
            durationMs = durationMs,
            lyrics = lyrics,
            lyricsAvailability = lyricsAvailability,
            coverCandidates = coverCandidates,
            photoCarousel = photoCarousel,
            currentPhoto = currentPhoto,
            onPhotoClick = onPhotoClick,
            highlightMode = highlightMode,
            isFavorite = isFavorite,
            onPlayPause = onPlayPause,
            onNext = onNext,
            onPrevious = onPrevious,
            onTogglePlayMode = onTogglePlayMode,
            showQuickSwitchButton = showQuickSwitchButton,
            onOpenQuickSwitch = onOpenQuickSwitch,
            onSeek = onSeek,
            onSwitchLyricsSource = onSwitchLyricsSource,
            onChangeHighlightMode = onChangeHighlightMode,
            onToggleFavorite = onToggleFavorite,
            lyricsFontScale = lyricsFontScale,
            onLyricsFontScaleChange = onLyricsFontScaleChange,
            technicalInfo = technicalInfo,
            onLoadTechnicalInfo = onLoadTechnicalInfo,
            onEnterKaraoke = onEnterKaraoke,
            onEnterVisualizer = onEnterVisualizer,
            mvAvailable = mvAvailable,
            onEnterMv = onEnterMv,
            qualityTier = qualityTier,
            qualityLabel = qualityLabel,
            onChangeQuality = onChangeQuality,
            sleepTimerState = sleepTimerState,
            onSleepTimerStart = onSleepTimerStart,
            onSleepTimerCancel = onSleepTimerCancel,
            onSearchSong = onSearchSong,
            onSearchArtist = onSearchArtist,
            coverFilterEnabled = coverFilterEnabled,
            coverFilterBlurRadius = coverFilterBlurRadius,
            coverFilterDarkOverlay = coverFilterDarkOverlay,
            isImmersiveMode = isImmersiveMode,
            immersiveCoverStyle = immersiveCoverStyle,
            onSwitchImmersiveCoverStyle = onSwitchImmersiveCoverStyle,
            onToggleImmersive = onToggleImmersive,
            onCollapse = onCollapse,
            onOpenQueue = onOpenQueue,
            appVolume = appVolume,
            onChangeAppVolume = onChangeAppVolume,
            onReloadCurrentSong = onReloadCurrentSong,
            resolvingAgain = resolvingAgain,
            playPauseFocusRequester = playPauseFocusRequester,
        )
        return
    }

    // 进入 NowPlaying 页面时自动聚焦播放/暂停按钮
    LaunchedEffect(Unit) {
        try {
              withFrameNanos { }
              playPauseFocusRequester.requestFocus()
          } catch (_: Exception) {
              // 焦点请求失败时忽略
          }
    }

    // 代码审阅 2026-12-06 D1：退出沉浸态时，沉浸封面是唯一焦点节点且被移出组合
    // ⇒ 必须把焦点显式还给普通态的播放/暂停按钮，否则 D-Pad 无高亮、方向键无响应。
    // 用 isImmersiveMode 作 key，首次组合（false）也走一次，与上面的 LaunchedEffect(Unit) 幂等。
    LaunchedEffect(isImmersiveMode) {
        if (!isImmersiveMode) {
            try {
                playPauseFocusRequester.requestFocus()
            } catch (_: Exception) {
                // 焦点请求失败时忽略（节点尚未进入组合，下一帧会重试）
            }
        }
    }

    // 写真档（真机反馈 2026-12-13 第三轮）：整页底 = 当前写真的模糊版；
    // 清晰写真单层从左上角起、纵向占满；歌词直接浮在右半屏的模糊底上。
    // ⛔ 不走 COVER/VINYL 的 24/40dp 内边距与模糊封面底：写真档必须满幅。
    if (isImmersiveMode &&
        immersiveCoverStyle == com.nasmusic.tv.ui.components.ImmersiveCoverStyle.PHOTO
    ) {
        PhotoImmersiveScreen(
            currentSong = currentSong,
            isPlaying = isPlaying,
            actualPlaying = actualPlaying,
            progressMs = progressMs,
            durationMs = durationMs,
            lyrics = lyrics,
            highlightMode = highlightMode,
            lyricsFontScale = lyricsFontScale,
            currentPhoto = currentPhoto,
            photoCarousel = photoCarousel,
            onSeek = onSeek,
            onPhotoClick = onPhotoClick,
            coverStyle = immersiveCoverStyle,
            onSwitchCoverStyle = onSwitchImmersiveCoverStyle,
        )
        return
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                // 沉浸模式：整屏纯黑（左半封面右缘渐黑 + 右半歌词区均落在黑底上，无缝衔接）
                // 普通模式：主题纵向渐变（深色与历史逐字节一致）
                if (isImmersiveMode) {
                    Brush.verticalGradient(listOf(Color.Black, Color.Black))
                } else {
                    NasMusicBrushes.pageBackground
                }
            )
    ) {
        // 沉浸态整页背景（决策 D1）：模糊封面 + 封面取色渐变 —— 让封面投影不再落在纯黑底上。
        // 普通态仍用主题渐变，故只在沉浸态挂这一层。
        if (isImmersiveMode) {
            com.nasmusic.tv.ui.components.ImmersiveCoverBackdrop(
                coverCandidates = coverCandidates,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // 空白带修复二轮（2026-09-22 用户反馈 12dp 仍无感，要求干脆去掉）：
        // 手机横屏 padding 全部归零（TV 保持 40/24 不变）。
        //
        // 空白带修复三轮（2026-11-13 用户真机反馈）：**「首页 / 正在播放…」菜单行与
        // 「歌曲名 + 内嵌 / 本地 / 在线」按钮行之间的空挡在电视上特别大**，这些空间本应留给歌词。
        //
        // 空挡由**三段**内边距叠成（详见 `AppRoot.TvTopNavBar` 的「顶部空挡」表）：
        //   ① 顶栏下内边距：播放页 4dp（其余页 16dp，在 AppRoot 里按页面收）
        //   ② `NavItem` 自身内容内边距：12dp（D-Pad 热区，不动）
        //   ③ 本页 top padding
        //
        //             ①+②   ③     合计
        //   手机横屏   16     0     16dp（改前 28dp）
        //   TV 改前    28    40     68dp ≈ 1080p 屏高 12.6%  ← 用户说的「电视上更大」
        //   TV 改后    16     8     24dp
        //
        // TV 保留的 8dp 只够 [SourceTag] 聚焦放大（1.1x）的呼吸位。省下的 44dp 全部
        // 加给右侧歌词区（`weight(1f)` 自动吃满）⇒ 歌词视口高 44dp，按普通行
        // （22sp×1.15 + 28dp ≈ 53dp）算约多露 **0.8 行**，足够让下一句提前进入视野。
        // ⛔ 沉浸模式不在此列：`AppRoot` 在该模式下隐藏顶栏，40dp 是**唯一**的顶部留白，保持原值。
        val isPhoneLandscape = com.nasmusic.tv.ui.theme.LocalUiMode.current ==
            com.nasmusic.tv.ui.theme.UiMode.PhoneLandscape
        val nowPlayingTopPadding = when {
            // 手机横屏：顶栏下内边距已收到 4dp，这里补 4dp 让 [SourceTag] 的
            // 1.1x 聚焦放大不被上一行裁掉（原 0dp 时该行贴得死死的）
            isPhoneLandscape -> 4.dp
            isImmersiveMode -> 40.dp    // 沉浸：无顶栏，保留原留白
            else -> 8.dp                // TV 普通：40 → 8，空挡还给歌词
        }
        Column(
            modifier = Modifier.fillMaxSize().padding(
                start = if (isPhoneLandscape) 16.dp else 24.dp,
                end = if (isPhoneLandscape) 16.dp else 24.dp,
                top = nowPlayingTopPadding,
                bottom = if (isPhoneLandscape) 0.dp else 24.dp
            )
        ) {
            // 中部：专辑封面(1/3) + 歌词(2/3)
            // ⚠️ 写真档已在函数入口整页分流（PhotoImmersiveScreen），这里只处理 COVER/VINYL/普通。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(
                    when {
                        isImmersiveMode -> 24.dp
                        isPhoneLandscape -> 16.dp
                        else -> 48.dp
                    }
                ),
                // 横屏：顶部对齐（CenterVertically 会在短视口里把内容挤成中间一团、
                // 上下各留一条缝——正是用户指出的空带来源之一）
                verticalAlignment = if (isPhoneLandscape) Alignment.Top else Alignment.CenterVertically
            ) {
                // 左侧：
                // - 沉浸模式（封面 / 黑胶）= 占满左半屏的大封面，图片右缘虚化并渐变到黑
                // - 普通模式 = 封面 + 歌曲信息（原布局）
                if (isImmersiveMode) {
                    ImmersiveCoverHalf(
                        currentSong = currentSong,
                        coverCandidates = coverCandidates,
                        isPlaying = isPlaying,
                        coverStyle = immersiveCoverStyle,
                        onSwitchCoverStyle = onSwitchImmersiveCoverStyle,
                        onExitImmersive = onToggleImmersive,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .width(if (isPhoneLandscape) 300.dp else 380.dp)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // 封面内容直接平铺（不可用 weight：verticalScroll 容器内 weight 无效）
                        CoverColumn(
                            currentSong = currentSong,
                            onToggleImmersive = onToggleImmersive,
                            isFavorite = isFavorite,
                            onToggleFavorite = onToggleFavorite,
                            coverCandidates = coverCandidates,
                            isPlaying = isPlaying,
                            coverFilterEnabled = coverFilterEnabled,
                            coverFilterBlurRadius = coverFilterBlurRadius,
                            coverFilterDarkOverlay = coverFilterDarkOverlay,
                            technicalInfo = technicalInfo,
                            onLoadTechnicalInfo = onLoadTechnicalInfo,
                            showInfoPanel = showInfoPanel,
                            onToggleInfoPanel = { showInfoPanel = !showInfoPanel },
                            onSearchSong = onSearchSong,
                            onSearchArtist = onSearchArtist,
                            // v2.35.0 多码率：音质入口放在「信息 + 来源」行
                            qualityLabel = qualityLabel,
                            onOpenQuality = { showQualityDialog = true },
                            onReloadCurrentSong = onReloadCurrentSong,
                            resolvingAgain = resolvingAgain
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        // 播放控制按钮（置于封面图下方，歌词框不变）
                        ControlButtonsRow(
                            isPlaying = isPlaying,
                            playMode = playMode,
                            onPlayPause = onPlayPause,
                            onNext = onNext,
                            onPrevious = onPrevious,
                            onTogglePlayMode = onTogglePlayMode,
                            showQuickSwitchButton = showQuickSwitchButton,
                            onOpenQuickSwitch = onOpenQuickSwitch,
                            showVisualizerButton = currentSong != null,
                            onEnterVisualizer = onEnterVisualizer,
                            showVocalButton = currentSong != null,
                            onEnterKaraoke = onEnterKaraoke,
                            showMvButton = true,
                            mvAvailable = mvAvailable,
                            onEnterMv = onEnterMv,
                            compact = true,
                            playPauseFocusRequester = playPauseFocusRequester
                        )
                    }
                }

                // 右侧：歌词（沉浸模式下占右半屏）
                // 沉浸态背景是**整页一块**（模糊封面 + 统一蒙层）⇒ 歌词列不再单独压暗，
                // 否则左右两侧会出现可见的亮度分界（手机实测反馈 2026-12-12）。
                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    // 歌词来源标签和高亮模式切换（可聚焦 — 保留 Surface）
                    //
                    // ⚠️ 应用内音量 chip 加入本行后，手机横屏（窄右栏）整行可能放不下 →
                    // 复用竖屏歌词工具条既定的「Box(CenterEnd) + horizontalScroll」包裹：
                    // 内容窄于行宽时整体贴右（等价于原 Arrangement.End），溢出时可横向滚动
                    // 而非截断。TV 上内容恒不溢出，行为与改动前一致（B1）。
                    //
                    // ⚠️ 沉浸模式隐藏此行（仅保留封面 + 歌词）
                    if (!isImmersiveMode) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                        val currentSource = lyrics?.source
                        SourceTag(
                            label = stringResource(com.nasmusic.tv.data.model.LyricsSource.EMBEDDED.displayNameRes),
                            available = lyricsAvailability.hasBackend,
                            selected = currentSource == com.nasmusic.tv.data.model.LyricsSource.EMBEDDED,
                            onClick = { onSwitchLyricsSource(com.nasmusic.tv.data.model.LyricsSource.EMBEDDED) }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        SourceTag(
                            label = stringResource(com.nasmusic.tv.data.model.LyricsSource.LOCAL_FILE.displayNameRes),
                            // 2026-11-22：本地歌词可由用户主动切换（LyricsManager.getLyricsFromSource
                            // 的 LOCAL_FILE 分支会读同目录 .lrc；无文件时按既有逻辑回退）。
                            // 原 available 仅当前来源为本地才 true + onClick=null ⇒ 用户永远切不到。
                            available = true,
                            selected = currentSource == com.nasmusic.tv.data.model.LyricsSource.LOCAL_FILE,
                            onClick = { onSwitchLyricsSource(com.nasmusic.tv.data.model.LyricsSource.LOCAL_FILE) }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        SourceTag(
                            label = stringResource(com.nasmusic.tv.data.model.LyricsSource.NETWORK.displayNameRes),
                            available = true,
                            selected = currentSource == com.nasmusic.tv.data.model.LyricsSource.NETWORK,
                            onClick = { onSwitchLyricsSource(com.nasmusic.tv.data.model.LyricsSource.NETWORK) }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        SourceTag(
                            label = stringResource(com.nasmusic.tv.data.model.LyricsSource.CACHED.displayNameRes),
                            available = lyricsAvailability.hasCached,
                            selected = currentSource == com.nasmusic.tv.data.model.LyricsSource.CACHED,
                            onClick = { onSwitchLyricsSource(com.nasmusic.tv.data.model.LyricsSource.CACHED) }
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        // 高亮模式切换按钮
                        SourceTag(
                            label = if (highlightMode == LyricsHighlightMode.WORD_BY_WORD) stringResource(R.string.player_highlight_word) else stringResource(R.string.player_highlight_line),
                            available = true,
                            selected = highlightMode == LyricsHighlightMode.WORD_BY_WORD,
                            onClick = {
                                val newMode = if (highlightMode == LyricsHighlightMode.WORD_BY_WORD) {
                                    LyricsHighlightMode.LINE_BY_LINE
                                } else {
                                    LyricsHighlightMode.WORD_BY_WORD
                                }
                                onChangeHighlightMode(newMode)
                            }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        // 歌词字体大小切换
                        val fontLabels = listOf("A", "A+", "A++", "A+++")
                        // 2026-11-22：与竖屏共用容差归档函数，避免非精确浮点静默回退到默认档
                        val fontScaleIdx = lyricsFontIndex(lyricsFontScale)
                        SourceTag(
                            label = fontLabels[fontScaleIdx],
                            available = true,
                            selected = false,
                            onClick = {
                                val scales = listOf(0.7f, 1.0f, 1.3f, 1.6f)
                                val next = (fontScaleIdx + 1) % scales.size
                                onLyricsFontScaleChange(scales[next])
                            }
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        // F2-2b：睡眠定时按钮（A+ 右侧同排；未启动"定时 -"、运行中橙色剩余分钟）
                        SourceTag(
                            label = when (val st = sleepTimerState) {
                                is com.nasmusic.tv.player.SleepTimerController.State.Running ->
                                    stringResource(
                                        R.string.np_sleep_timer_on,
                                        st.remainingMinutesDisplay()  // L11：公式收敛到 SleepTimerController.State
                                    )
                                else -> stringResource(R.string.np_sleep_timer_off)
                            },
                            available = true,
                            selected = sleepTimerState is com.nasmusic.tv.player.SleepTimerController.State.Running,
                            onClick = { showSleepTimerDialog = true }
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        // F2-7：应用内音量（OSD：TV 聚焦后左右键 ±5%，失焦自动收起；手机点按展开）
                        VolumeControl(
                            volume = appVolume,
                            onChangeVolume = onChangeAppVolume,
                        )
                        }
                    }

                    // F2-2b：睡眠定时弹窗（输入框 -/+ 步进 + 15/30 快捷档 + 取消）
                    if (showSleepTimerDialog) {
                        SleepTimerPickerDialog(
                            initialMinutes = (sleepTimerState as? com.nasmusic.tv.player.SleepTimerController.State.Running)?.remainingMinutesDisplay() ?: 30,
                            onStart = { min ->
                                showSleepTimerDialog = false
                                onSleepTimerStart(min)
                            },
                            onCancel = {
                                showSleepTimerDialog = false
                                onSleepTimerCancel()
                            },
                            onDismiss = { showSleepTimerDialog = false }
                        )
                    }

                    // v2.35.0 多码率：音质选择面板（方案 §5.1）
                    if (showQualityDialog) {
                        com.nasmusic.tv.ui.components.QualityPickerDialog(
                            currentTier = qualityTier,
                            onConfirm = { tier, scope ->
                                showQualityDialog = false
                                onChangeQuality(tier, scope)
                            },
                            onDismiss = { showQualityDialog = false }
                        )
                    }
                    } // end if (!isImmersiveMode) — 歌词上方按钮行 + 弹窗

                    // 歌词内容区域（沉浸模式移除半透明背景，避免与封面遮罩叠加）
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(
                                if (isImmersiveMode) Color.Transparent
                                else NasMusicColors.Surface.copy(alpha = 0.3f),
                                RoundedCornerShape(8.dp)
                            )
                    ) {
                        if (currentSong?.networkSource?.isRadioSong() == true) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.player_radio_live),
                                    fontSize = FontSize.title(),
                                    fontWeight = FontWeight.Bold,
                                    color = NasMusicColors.Primary,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        } else {
                            LyricsView(
                                lyrics = lyrics,
                                currentTimeMs = progressMs,
                                highlightMode = highlightMode,
                                // 逐字时钟用真实出声状态，缓冲期不空转
                                isPlaying = actualPlaying,
                                fontSizeMultiplier = lyricsFontScale,
                                onSeekToLine = onSeek,
                                // 沉浸态背景是整页模糊封面 ⇒ 渐隐遮罩**必须透明**，
                                // 否则歌词上下各出现一块黑渐变（实测反馈 2026-12-12：
                                // 「歌词后面有个渐变的背景块」）；普通态沿用主题遮罩。
                                fadeMaskColor = if (isImmersiveMode) Color.Transparent else null,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 4.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // ⚠️ 沉浸模式用细进度线（只显示、不可 seek、无时间标签）
            if (!isImmersiveMode) {
                Spacer(modifier = Modifier.height(4.dp))

                // 注：原 48dp 小频谱条已移除——入口改为播放控件上的「频谱」按钮，
                // 进入独立全屏舞台（VisualizerStage），20 套效果更震撼。

                // 进度条（全宽，底部对齐）— Task 2；直播态（电台）禁用 seek
                ProgressSection(
                    progressMs = progressMs,
                    durationMs = durationMs,
                    onSeek = onSeek,
                    compact = true,
                    isLive = currentSong?.networkSource?.isRadioSong() == true
                )
            } else {
                Spacer(modifier = Modifier.height(4.dp))
                ImmersiveThinProgress(progressMs = progressMs, durationMs = durationMs)
            }
        }
    }
}

/**
 * 沉浸模式左半屏封面舞台（占左侧一半空间）。
 *
 * - **三种样式**（[ImmersiveCoverStyle]）：纯封面 / 封面 + 右侧半露黑胶 / 写真轮播；由遥控器 ↑/↓
 *   或手指在封面上/下滑切换（决策 D2：不加点击按钮）。
 * - **投影**：方向光 —— 光从**右上角**来、影子落**左下**（不是四面均匀）。
 *   整页背景是模糊封面 + 0.46 蒙层（决策 D1，见 [ImmersiveCoverBackdrop]）。
 * - **背景**：沉浸页整页一块（[ImmersiveCoverBackdrop]），本半屏**不再单独压暗** ——
 *   左右两侧必须是同一个底（手机实测反馈 2026-12-12）。竖排文字仍用亮色，
 *   可读性由整页统一蒙层兜。
 * - 点击（TV OK 键 / 手机触摸）退出沉浸模式，回到普通播放页。
 */
/**
 * 写真档整页版式（真机反馈 2026-12-13 第三轮）：
 * - 底：`PhotoPortraitStage` 内的「当前写真模糊版」，铺满整页，随轮播换图；
 * - 左：单层清晰写真，从 (0,0) 起、纵向占满，无边框/内边距；
 * - 右：歌词透明底叠在模糊底上，底部细进度线。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PhotoImmersiveScreen(
    currentSong: Song?,
    isPlaying: Boolean,
    actualPlaying: Boolean,
    progressMs: androidx.compose.runtime.State<Long>,
    durationMs: Long,
    lyrics: Lyrics?,
    highlightMode: LyricsHighlightMode,
    lyricsFontScale: Float,
    currentPhoto: ArtistPhoto?,
    photoCarousel: PhotoCarouselState,
    onSeek: (Long) -> Unit,
    onPhotoClick: () -> Unit,
    coverStyle: com.nasmusic.tv.ui.components.ImmersiveCoverStyle,
    onSwitchCoverStyle: (com.nasmusic.tv.ui.components.ImmersiveCoverStyle) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val isRadio = currentSong?.networkSource?.isRadioSong() == true
    com.nasmusic.tv.ui.components.PhotoPortraitStage(
        photo = currentPhoto,
        orientation = com.nasmusic.tv.ui.components.PhotoOrientation.Horizontal,
        isPlaying = isPlaying,
        photoCarousel = photoCarousel,
        focusRequester = focusRequester,
        modifier = Modifier.fillMaxSize(),
        onPhotoClick = onPhotoClick,
        currentStyle = coverStyle,
        onSwitchStyle = onSwitchCoverStyle,
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxWidth(0.5f)
                .fillMaxHeight()
                .padding(start = 8.dp, end = 28.dp, top = 56.dp, bottom = 56.dp),
        ) {
            if (isRadio) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.player_radio_live),
                        fontSize = FontSize.title(),
                        fontWeight = FontWeight.Bold,
                        color = NasMusicColors.Primary,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                // 写真档歌词主题（方案 §5.4）：暖橙当前行 + 文字阴影。
                // ⛔ 必须包在 LyricsView 子树外：`NasMusicColors.Primary` 是 composable
                // getter（读 LocalNasPalette），只有被本层覆盖的子树才拿到 PhotoAccent。
                PhotoLyricsTheme(
                    quality = currentPhoto?.quality ?: PhotoQuality.HIGH,
                    accent = PhotoAccent,
                ) {
                    LyricsView(
                        lyrics = lyrics,
                        currentTimeMs = progressMs,
                        highlightMode = highlightMode,
                        isPlaying = actualPlaying,
                        fontSizeMultiplier = lyricsFontScale,
                        onSeekToLine = onSeek,
                        fadeMaskColor = Color.Transparent,
                        longPressSeekEnabled = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            ImmersiveThinProgress(progressMs = progressMs, durationMs = durationMs)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ImmersiveCoverHalf(
    currentSong: Song?,
    coverCandidates: List<String>,
    isPlaying: Boolean,
    coverStyle: com.nasmusic.tv.ui.components.ImmersiveCoverStyle,
    onSwitchCoverStyle: (com.nasmusic.tv.ui.components.ImmersiveCoverStyle) -> Unit,
    onExitImmersive: () -> Unit,
    modifier: Modifier = Modifier
) {
    // 竖排歌曲信息区宽度：给封面舞台让位（否则 VINYL 样式的黑胶右缘会压到竖排文字）
    val verticalInfoReserve = 96.dp

    Box(modifier = modifier.fillMaxSize()) {
        com.nasmusic.tv.ui.components.VinylCoverStage(
            style = coverStyle,
            songKey = currentSong?.id,
            coverCandidates = coverCandidates,
            isPlaying = isPlaying,
            onSwitchStyle = onSwitchCoverStyle,
            onExit = onExitImmersive,
            // 沉浸态唯一焦点节点 ⇒ 进入即请求焦点，保证 D-Pad 上下键可用
            requestFocusOnLaunch = true,
            modifier = Modifier
                .fillMaxSize()
                .padding(end = verticalInfoReserve),
        )

        // 竖排歌曲信息：最右一列 = 歌曲名，其左侧一列 = 艺术家，均上对齐。
        // 文字固定用亮色（白 / Primary）：底色是整页统一的模糊封面 + 0.46 蒙层。
        val songTitle = currentSong?.title?.takeIf { it.isNotBlank() }
        val songArtist = currentSong?.artist?.takeIf { it.isNotBlank() }
        if (songTitle != null || songArtist != null) {
            BoxWithConstraints(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .fillMaxHeight()
                    .padding(top = 36.dp, end = 26.dp, bottom = 36.dp)
            ) {
                val titleSize = FontSize.title()
                val artistSize = FontSize.body()
                val density = LocalDensity.current
                // 单字行高 = 字号 × 1.15（Compose 1.6 起 includeFontPadding 默认 false，
                // 无需 PlatformTextStyle）；按可用高度反推最多能放几个字，超出补「…」
                val titleCharH = with(density) { titleSize.toDp() } * VERTICAL_LINE_HEIGHT_RATIO
                val artistCharH = with(density) { artistSize.toDp() } * VERTICAL_LINE_HEIGHT_RATIO
                val maxTitleChars = (maxHeight / titleCharH).toInt().coerceIn(2, 18)
                val maxArtistChars = (maxHeight / artistCharH).toInt().coerceIn(2, 18)
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 左列：艺术家
                    if (songArtist != null) {
                        VerticalText(
                            text = songArtist,
                            color = NasMusicColors.Primary,
                            fontSize = artistSize,
                            maxChars = maxArtistChars
                        )
                    }
                    // 右列（最右）：歌曲名
                    if (songTitle != null) {
                        VerticalText(
                            text = songTitle,
                            color = NasOverlayColors.OnArtwork,
                            fontSize = titleSize,
                            fontWeight = FontWeight.Bold,
                            maxChars = maxTitleChars
                        )
                    }
                }
            }
        }
    }
}


/** 沉浸页底部细进度线：只显示播放进度，不可 seek、无时间标签、无焦点（参考 K 歌页 KaraokeProgressLine）。 */
@Composable
private fun ImmersiveThinProgress(
    progressMs: androidx.compose.runtime.State<Long>,
    durationMs: Long,
) {
    val fraction = if (durationMs > 0L) {
        (progressMs.value.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .height(2.dp)
    ) {
        // 轨道底色
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(1.dp))
                .background(NasMusicColors.SurfaceVariant.copy(alpha = 0.6f))
        )
        // 渐变进度填充
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .fillMaxHeight()
                .clip(RoundedCornerShape(1.dp))
                .background(NasMusicBrushes.progressBar)
        )
    }
}

/** 竖排文字的单字行高倍数（见 [VerticalText]：把行高固定下来，竖列才不松散）。 */
private const val VERTICAL_LINE_HEIGHT_RATIO = 1.15f

/**
 * 竖排文字（CJK 习惯：单字自上而下成列，列自右向左排）。
 *
 * Compose **没有原生竖排能力**（`TextStyle` 没有 writing-mode），这里按 **码点** 拆字后逐字
 * 堆一列 `Text`。两个实现要点：
 * - 按码点而不是按 `Char` 拆：`String.toList()` 会把 emoji / 生僻字的**代理对拆成两个乱码**。
 *   用 `Character.codePointAt` + `charCount` 步进（`java.lang.Character` 是 API 1 就有，
 *   minSdk 22 无压力；**不能用 `String.codePoints()`**——它返回 `IntStream`，
 *   `java.util.stream` 是 API 24+）。
 * - 显式设 `lineHeight = 字号 × [VERTICAL_LINE_HEIGHT_RATIO]`：Compose 1.6 起
 *   `includeFontPadding` 默认已是 false（见 ui-text 1.6.1 的 `DefaultIncludeFontPadding`），
 *   所以**不需要** `PlatformTextStyle` 那套实验性 API 就能得到紧凑的竖列。
 *
 * [maxChars] 由调用方按可用高度算出，超出时末字替换为「…」，保证永不溢出封面。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun VerticalText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    maxChars: Int,
    fontWeight: FontWeight? = null,
    modifier: Modifier = Modifier
) {
    val chars = remember(text, maxChars) { splitToCodePoints(text, maxChars) }
    val lineHeight = fontSize * VERTICAL_LINE_HEIGHT_RATIO
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        chars.forEach { ch ->
            Text(
                text = ch,
                color = color,
                fontSize = fontSize,
                fontWeight = fontWeight,
                lineHeight = lineHeight,
                maxLines = 1
            )
        }
    }
}

/** 按 Unicode 码点切分 [text]，最多 [maxChars] 个；被截断时最后一个替换为「…」。 */
internal fun splitToCodePoints(text: String, maxChars: Int): List<String> {
    val out = ArrayList<String>(maxChars)
    var i = 0
    while (i < text.length && out.size < maxChars) {
        val cp = Character.codePointAt(text, i)
        out.add(StringBuilder().append(Character.toChars(cp)).toString())
        i += Character.charCount(cp)
    }
    if (i < text.length && out.isNotEmpty()) {
        out[out.size - 1] = "…"
    }
    return out
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CoverColumn(
    currentSong: Song?,
    onToggleImmersive: () -> Unit,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    coverCandidates: List<String> = emptyList(),
    isPlaying: Boolean = false,
    coverFilterEnabled: Boolean = false,
    coverFilterBlurRadius: Float = 8f,
    coverFilterDarkOverlay: Float = 0.3f,
    technicalInfo: com.nasmusic.tv.data.model.SongTechnicalInfo? = null,
    onLoadTechnicalInfo: () -> Unit = {},
    showInfoPanel: Boolean = false,
    onToggleInfoPanel: () -> Unit = {},
    onSearchSong: (String) -> Unit = {},
    onSearchArtist: (String) -> Unit = {},
    // v2.35.0 多码率：音质入口（放在「信息 + 来源」同一行，方案 §5.1）
    qualityLabel: String = "",
    onOpenQuality: () -> Unit = {},
    onReloadCurrentSong: () -> Unit = {},
    resolvingAgain: Boolean = false
) {
    Column(
        modifier = Modifier.width(300.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // 歌曲标题 + 收藏按钮
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 歌曲名可聚焦，点击跳转到网络搜索
            val title = currentSong?.title
            if (!title.isNullOrBlank()) {
                FocusableSurface(
                    onClick = { onSearchSong(title) },
                    shape = RoundedCornerShape(6.dp),
                    focusedScale = 1.05f,
                    animationDurationMs = 150,
                    containerColor = Color.Transparent,
                    focusedContainerColor = NasMusicColors.Primary.copy(alpha = 0.15f),
                    contentColor = NasMusicColors.TextPrimary,
                    focusedContentColor = NasMusicColors.Primary
                ) {
Text(
                        text = title,
                        color = NasMusicColors.TextPrimary,
                        fontSize = FontSize.title(),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.player_no_song_selected),
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.title(),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
            if (onToggleFavorite != null && currentSong != null) {
                FavoriteButton(
                    isFavorite = isFavorite,
                    onClick = onToggleFavorite,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }

        // 任务 3: 专辑名移至封面图上方
        if (!currentSong?.album.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = currentSong?.album ?: "",
                color = NasMusicColors.TextSecondary.copy(alpha = 0.7f),
                fontSize = FontSize.button(),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 封面 / 信息面板切换（按下"信息"后占用封面空间显示歌曲详情）
        if (showInfoPanel) {
            SongInfoPanel(
                song = currentSong,
                technicalInfo = technicalInfo,
                onDismiss = onToggleInfoPanel,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            // 可聚焦的封面容器 — OK 键切换沉浸模式
            FocusableSurface(
                onClick = onToggleImmersive,
                modifier = Modifier.size(240.dp + 40.dp),
                shape = RoundedCornerShape(20.dp),
                focusedScale = 1.05f,
                animationDurationMs = 150,
                containerColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                contentColor = Color.Transparent,
                pressedScale = 0.97f
            ) {
                Box(contentAlignment = Alignment.Center) {
                    // 发光光晕
                    Box(
                        modifier = Modifier
                            .size(240.dp + 20.dp)
                            .background(NasMusicColors.AccentGlow, shape = RoundedCornerShape(50.dp))
                    )
                    // 实际封面（使用 CoverCarousel 组件，支持多封面轮播）
                    // 注意：封面滤镜仅在全屏沉浸模式生效，不在普通播放界面应用
                    Box(
                        modifier = Modifier
                            .size(240.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(NasMusicColors.Surface)
                    ) {
                        key(currentSong?.id) {
                            CoverCarousel(
                                coverCandidates = coverCandidates,
                                isPlaying = isPlaying,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 艺术家（Task 3: 专辑名已移至封面图上方，此处只显示艺术家）
        // 可聚焦，点击跳转到网络搜索
        val artist = currentSong?.artist?.takeIf { it.isNotBlank() }
        if (artist != null) {
            FocusableSurface(
                onClick = { onSearchArtist(artist) },
                shape = RoundedCornerShape(6.dp),
                focusedScale = 1.05f,
                animationDurationMs = 150,
                containerColor = Color.Transparent,
                focusedContainerColor = NasMusicColors.Primary.copy(alpha = 0.12f),
                contentColor = NasMusicColors.TextPrimary,
                focusedContentColor = NasMusicColors.Primary
            ) {
Text(
                    text = artist,
                    color = LocalFocusableContentColor.current,
                    fontSize = FontSize.button(),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        } else {
            Text(
                text = "—",
                color = NasMusicColors.TextSecondary,
                fontSize = FontSize.button(),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 信息按钮（封面/信息切换）+ 歌曲来源 + 音质入口
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            // 手机窄屏下三者（信息 / 来源 / 音质）可能超出 380dp，
            // 加横向滚动保证音质入口始终可达（与 ControlButtonsRow 同样的处理）
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FocusableSurface(
                onClick = {
                    if (!showInfoPanel) onLoadTechnicalInfo()
                    onToggleInfoPanel()
                },
                shape = RoundedCornerShape(6.dp),
                focusedScale = 1.08f,
                animationDurationMs = 150,
                containerColor = if (showInfoPanel) NasMusicColors.Primary.copy(alpha = 0.2f)
                                 else NasMusicColors.Surface.copy(alpha = 0.3f),
                focusedContainerColor = NasMusicColors.Primary.copy(alpha = 0.3f),
                contentColor = if (showInfoPanel) NasMusicColors.Primary else NasMusicColors.TextPrimary,
                focusedContentColor = NasMusicColors.Primary
            ) {
                Text(
                    text = if (showInfoPanel) stringResource(R.string.player_cover) else stringResource(R.string.player_info),
                    color = if (showInfoPanel) NasMusicColors.Primary else NasMusicColors.TextPrimary,
                    fontSize = FontSize.small(),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            // 短曲重解析：横屏放在「信息」右侧；⛔ FocusableSurface 没有 enabled 参数，
            // 在 onClick 首行短路并改文案/颜色表达在途（v2.39.42）
            if (currentSong?.isNetworkSong == true && currentSong?.networkSource != "weather") {
                Spacer(modifier = Modifier.width(8.dp))
                FocusableSurface(
                    onClick = { if (!resolvingAgain) onReloadCurrentSong() },
                    shape = RoundedCornerShape(6.dp),
                    focusedScale = 1.08f,
                    animationDurationMs = 150,
                    containerColor = NasMusicColors.Surface.copy(alpha = if (resolvingAgain) 0.15f else 0.3f),
                    focusedContainerColor = NasMusicColors.Primary.copy(alpha = 0.3f),
                    contentColor = if (resolvingAgain) NasMusicColors.TextSecondary else NasMusicColors.Primary,
                    focusedContentColor = NasMusicColors.Primary
                ) {
                    Text(
                        text = if (resolvingAgain) stringResource(R.string.np_resolving)
                               else stringResource(R.string.np_resolve_again),
                        color = if (resolvingAgain) NasMusicColors.TextSecondary else NasMusicColors.Primary,
                        fontSize = FontSize.small(),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            // 歌曲来源标识：统一走 MusicSourceType / SourceBadge 体系
            // （修复：原为硬编码 "NET"，百度网盘 / Jamendo / 电台等一律显示 NET）
            if (currentSong != null) {
                Spacer(modifier = Modifier.width(8.dp))
                SourceBadge(song = currentSong)
            }
            // v2.35.0 多码率：音质标识，与「信息 + 来源」同一行（方案 §5.1）。
            //
            // 两种形态：
            // - **网络歌曲**：可点击 → 弹出音质选择面板（显示当前档位标签，如「无损」/「320k」）
            // - **本地 / NAS / 下载歌曲**：只读展示**真实码率**（如「♪ 320k」/「♪ FLAC」），
            //   不可点击 —— 这类歌曲的码率由文件本身决定，无法切换，但用户理应看得到。
            //   数据来自 `Song.bitrate`（NAS 适配器解析时填充；飞牛为 0=未知，不显示）
            //   与 `Song.resolvedQuality`（已下载歌曲的实际落盘档位）。
            //
            // 放在这一行而不是底部控制按钮行：底部行在 380dp 宽度下已容纳 7 个控件，
            // 第 8 个会被裁掉（手机端实测看不到入口）。
            val autoLabel = stringResource(R.string.quality_badge_auto)
            val losslessLabel = stringResource(R.string.quality_badge_lossless)
            val qualityBadgeText = com.nasmusic.tv.ui.components.qualityBadgeLabel(currentSong, qualityLabel, autoLabel, losslessLabel)
            if (qualityBadgeText != null) {
                Spacer(modifier = Modifier.width(8.dp))
                if (currentSong?.isNetworkSong == true) {
                    // 可点击：网络歌曲支持切换档位
                    FocusableSurface(
                        onClick = onOpenQuality,
                        shape = RoundedCornerShape(6.dp),
                        focusedScale = 1.08f,
                        animationDurationMs = 150,
                        containerColor = NasMusicColors.Surface.copy(alpha = 0.3f),
                        focusedContainerColor = NasMusicColors.Primary.copy(alpha = 0.3f),
                        contentColor = NasMusicColors.Primary,
                        focusedContentColor = NasMusicColors.Primary
                    ) {
                        Text(
                            text = qualityBadgeText,
                            color = NasMusicColors.Primary,
                            fontSize = FontSize.small(),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                } else {
                    // 只读：本地/NAS 歌曲码率固定，展示但不可点击
                    Text(
                        text = qualityBadgeText,
                        color = NasMusicColors.TextSecondary,
                        fontSize = FontSize.small(),
                        modifier = Modifier
                            .background(
                                NasMusicColors.Surface.copy(alpha = 0.3f),
                                RoundedCornerShape(6.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}


@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FavoriteButton(
    isFavorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FocusableSurface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        focusedScale = 1.12f,
        animationDurationMs = 150,
        containerColor = if (isFavorite) NasMusicColors.Warning.copy(alpha = 0.2f) else Color.Transparent,
        focusedContainerColor = NasMusicColors.Warning.copy(alpha = 0.3f),
        contentColor = if (isFavorite) NasMusicColors.Warning else NasMusicColors.TextPrimary,
        focusedContentColor = NasMusicColors.Warning,
        pressedScale = 0.95f
    ) {
        Text(
            text = if (isFavorite) "♥" else "♡",
            color = LocalFocusableContentColor.current,
            fontSize = FontSize.subtitle(),
            modifier = Modifier.padding(10.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SourceTag(
    label: String,
    available: Boolean,
    selected: Boolean,
    // L11 修复：onClick 允许 null —— 纯展示标签（如 LOCAL_FILE 来源标记）不应可聚焦
    onClick: (() -> Unit)?
) {
    val tagContainer = if (!available) NasMusicColors.Surface.copy(alpha = 0.3f)
                       else if (selected) NasMusicColors.Primary
                       else NasMusicColors.Surface.copy(alpha = 0.8f)
    val tagContent = if (!available) NasMusicColors.TextSecondary.copy(alpha = 0.4f)
                     else if (selected) NasMusicColors.OnPrimary
                     else NasMusicColors.TextPrimary

    // M25：onClick == null 的纯展示标签此前仍走 FocusableSurface，只是把回调兜底成空 lambda
    // 并把焦点框关掉 —— 按钮照样参与 D-Pad 焦点遍历，遥控器会在一个「按了没反应」的格子上
    // 停住（用户以为焦点丢了）。现在直接分叉成不可聚焦的 Box，焦点链路里彻底不出现它。
    if (onClick == null) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(tagContainer)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(text = label, color = tagContent, fontSize = FontSize.small())
        }
        return
    }

    FocusableSurface(
        onClick = { if (available) onClick() },
        modifier = Modifier,
        shape = RoundedCornerShape(6.dp),
        focusedScale = 1.1f,
        animationDurationMs = 150,
        containerColor = tagContainer,
        focusedContainerColor = if (selected) NasMusicColors.Primary
                                else NasMusicColors.Primary.copy(alpha = 0.3f),
        contentColor = tagContent,
        focusedContentColor = if (selected) NasMusicColors.OnPrimary else NasMusicColors.Primary,
        pressedScale = 0.95f,
        showFocusBorder = available  // L11：不可用的来源不画焦点框
    ) {
        Text(
            text = label,
            color = tagContent,
            fontSize = FontSize.small(),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

/**
 * F2-2b：睡眠定时设置弹窗（紧凑布局，TV D-Pad / 手机点选通用）。
 * 标题"定时关闭"；中间 - [N 分钟] + 步进；下方 15 / 30 / OK / 取消 一行四个紧凑按钮。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SleepTimerPickerDialog(
    initialMinutes: Int = 30,
    onStart: (Int) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    // 2026-11-22：初次进入用当前剩余分钟（定时运行中重开弹窗不再重置为 30）。
    var minutes by remember { mutableIntStateOf(initialMinutes.coerceIn(5, 300)) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .background(NasMusicColors.Surface, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.notif_sleep_timer_start),
                color = NasMusicColors.TextPrimary,
                fontSize = FontSize.subtitle(),
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(12.dp))
            // - / N 分钟 / +
            Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                com.nasmusic.tv.ui.components.FocusableSurface(
                    onClick = { if (minutes > 5) minutes -= 5 },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "-",
                        color = NasMusicColors.TextPrimary,
                        fontSize = FontSize.title(),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.np_sleep_timer_min, minutes),
                    color = NasMusicColors.Primary,
                    fontSize = FontSize.subtitle(),
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                com.nasmusic.tv.ui.components.FocusableSurface(
                    onClick = { if (minutes < 300) minutes += 5 },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "+",
                        color = NasMusicColors.TextPrimary,
                        fontSize = FontSize.title(),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            // 快捷档：15 / 30
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 30).forEach { min ->
                    com.nasmusic.tv.ui.components.FocusableSurface(
                        onClick = {
                            minutes = min
                            onStart(min)
                        },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.np_sleep_timer_min, min),
                            color = NasMusicColors.TextPrimary,
                            fontSize = FontSize.body(),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            // 确认 / 取消定时
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.nasmusic.tv.ui.components.FocusableSurface(
                    onClick = { onStart(minutes) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "OK",
                        color = NasMusicColors.Primary,
                        fontSize = FontSize.body(),
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
                // 关闭定时（常驻，未运行时点击为 no-op 安全）
                com.nasmusic.tv.ui.components.FocusableSurface(
                    onClick = onCancel,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.np_sleep_timer_cancel),
                        color = NasMusicColors.Warning,
                        fontSize = FontSize.body(),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

// =====================================================================================
// v2.36.0 手机竖屏播放页（方案 §4.2）
//
// 竖屏下 380dp 封面列 + 歌词列的横排结构不成立 → 改为「双模式 + 左右滑切换」：
//   模式 A 封面（默认）：顶栏 / 封面 1:1 / 歌名信息 / 进度条 / 控制行 / 次级操作 Chip / 模式指示
//   模式 B 歌词：顶栏 / 歌词区 weight(1f) / 工具条 3 Chip / 细进度条 2dp / 精简控制行 / 模式指示
//
// D2 决策：7 个歌词 Chip 收敛为 —— 来源循环 Chip + 字号循环 Chip + 睡眠定时（保留独立）
//          + 高亮模式移入「次级操作 Chip 横排」（高频切换，保留一键入口，不进"更多"菜单）。
// =====================================================================================

/** 竖屏播放页的两种模式（方案 §4.2） */
internal enum class PortraitNowPlayingMode { COVER, LYRICS }

/**
 * 横滑方向：LEFT = 手指向左滑（内容向左移动）；RIGHT = 手指向右滑；NONE = 非手势切换。
 * v2.36.3 起竖屏播放页改为跟手 pager（不再按方向播横推动画），本枚举现服务于
 * 曲库子 TAB 的 `libraryTabSwipe` 方向判定（决定 AnimatedContent 的推入方向）。
 */
internal enum class SwipeDirection { LEFT, RIGHT, NONE }

/** 歌词字号档位（与现状 A/A+/A++/A+++ 一致） */
private val LYRICS_FONT_SCALES = listOf(0.7f, 1.0f, 1.3f, 1.6f)

/**
 * 字号档位索引（2026-11-22 修复）：用「取最近档」代替精确 `when` 浮点比较。
 * DataStore JSON 反序列化 / 浮点累加可能得到 0.6999999f 之类的非精确值，
 * 精确比较会静默回退到默认档位 1；这里按最小差值归档，容差内即命中。
 */
private fun lyricsFontIndex(scale: Float): Int {
    var best = 1
    var bestDiff = Float.MAX_VALUE
    LYRICS_FONT_SCALES.forEachIndexed { index, candidate ->
        val diff = kotlin.math.abs(candidate - scale)
        if (diff < bestDiff) {
            bestDiff = diff
            best = index
        }
    }
    return best
}

/** 歌词来源循环顺序（D2：4 个来源标签合并为 1 个循环 Chip） */
private val LYRICS_SOURCE_CYCLE = listOf(
    com.nasmusic.tv.data.model.LyricsSource.EMBEDDED,
    com.nasmusic.tv.data.model.LyricsSource.NETWORK,
    com.nasmusic.tv.data.model.LyricsSource.CACHED,
    com.nasmusic.tv.data.model.LyricsSource.LOCAL_FILE,
)

/**
 * 竖屏封面模式：歌名区行高倍数（字号 → 单行高度）。
 *
 * Compose 未显式设 `lineHeight` 时行高由字体度量决定，实测约 1.2~1.4× 字号，取 1.3 折中。
 */
private const val PORTRAIT_TITLE_LINE_RATIO = 1.3f

/** 竖屏封面模式：歌名区额外余量 = 封面与歌名之间的 12dp 间距 + 8dp 缓冲。 */
private val PORTRAIT_TITLE_SPACING = 20.dp

/** 竖屏左右滑切换模式的吸附动画时长（ms）：拖动松手后从当前位置吸附到目标页。 */
private const val PORTRAIT_SWIPE_SETTLE_MS = 220

/**
 * 竖屏播放页跟手滑动（v2.36.3）。
 *
 * v2.36.2 的实现是「拖动只累积位移、松手过阈值才触发 AnimatedContent 横推」——
 * 拖动过程内容纹丝不动，用户反馈要求「跟手」。现改为真正的双页 pager：
 *
 * - 页面位置由 [pageFraction]（0 = 封面页完全可见，1 = 歌词页完全可见）唯一决定；
 * - **拖动期间**：`dragAccumPx` 实时累积位移，`graphicsLayer` 按
 *   `(基准分数 − dragAccumPx / 页宽)` 直接平移两页 —— 手指在哪内容在哪；
 * - **松手后**：`snapTo` 把 Animatable 对齐到当前跟手位置（无跳变），再
 *   `animateTo` 吸附到过半判定出的目标页；首末边界 `coerceIn(0,1)` 直接停住。
 *
 * ⚠️ `pointerInput(Unit)` 不随重组重启。`mode` / `dragging` / `dragAccumPx` 均为
 * `by remember` 委托状态，闭包捕获同一实例，读到/写入的永远是当前值。
 * ⚠️ 只识别水平拖拽：竖直滚动（歌词区）不受影响；封面页内横向滚动 Chip 行位于
 * 更深层节点、会先消费事件，与 v2.36.2 行为一致。
 */

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun NowPlayingPortrait(
    currentSong: Song?,
    isPlaying: Boolean,
    /** 真实出声状态；仅供逐字歌词插值时钟使用 */
    actualPlaying: Boolean = isPlaying,
    playMode: PlayMode,
    progressMs: androidx.compose.runtime.State<Long>,
    durationMs: Long,
    lyrics: Lyrics?,
    lyricsAvailability: com.nasmusic.tv.data.model.LyricsAvailability,
    coverCandidates: List<String>,
    /** 写真轮播状态与前景图（写真竖屏分支用） */
    photoCarousel: PhotoCarouselState = PhotoCarouselState.Idle,
    currentPhoto: ArtistPhoto? = null,
    /** 写真点击：退出沉浸（沿用现有入口） */
    onPhotoClick: () -> Unit = {},
    highlightMode: LyricsHighlightMode,
    isFavorite: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayMode: () -> Unit,
    showQuickSwitchButton: Boolean = false,
    onOpenQuickSwitch: () -> Unit = {},
    onSeek: (Long) -> Unit,
    onSwitchLyricsSource: (com.nasmusic.tv.data.model.LyricsSource) -> Unit,
    onChangeHighlightMode: (LyricsHighlightMode) -> Unit,
    onToggleFavorite: (() -> Unit)?,
    lyricsFontScale: Float,
    onLyricsFontScaleChange: (Float) -> Unit,
    technicalInfo: com.nasmusic.tv.data.model.SongTechnicalInfo?,
    onLoadTechnicalInfo: () -> Unit,
    onEnterKaraoke: () -> Unit,
    onEnterVisualizer: () -> Unit,
    mvAvailable: Boolean,
    onEnterMv: () -> Unit,
    qualityTier: Int,
    qualityLabel: String,
    onChangeQuality: (Int, com.nasmusic.tv.backend.network.QualityScope) -> Unit,
    sleepTimerState: com.nasmusic.tv.player.SleepTimerController.State?,
    onSleepTimerStart: (Int) -> Unit,
    onSleepTimerCancel: () -> Unit,
    onSearchSong: (String) -> Unit,
    onSearchArtist: (String) -> Unit,
    coverFilterEnabled: Boolean,
    coverFilterBlurRadius: Float,
    coverFilterDarkOverlay: Float,
    isImmersiveMode: Boolean,
    immersiveCoverStyle: com.nasmusic.tv.ui.components.ImmersiveCoverStyle,
    onSwitchImmersiveCoverStyle: (com.nasmusic.tv.ui.components.ImmersiveCoverStyle) -> Unit,
    onToggleImmersive: () -> Unit,
    onCollapse: () -> Unit,
    onOpenQueue: () -> Unit,
    appVolume: Float,
    onChangeAppVolume: (Float) -> Unit,
    onReloadCurrentSong: () -> Unit = {},
    resolvingAgain: Boolean = false,
    playPauseFocusRequester: FocusRequester,
) {
    var mode by remember { mutableStateOf(PortraitNowPlayingMode.COVER) }
    // v2.36.3 跟手滑动 pager：pageFraction ∈ [0,1]，0 = 封面页，1 = 歌词页。
    // 拖动期间由 dragAccumPx 驱动 graphicsLayer 实时平移；松手后 snapTo 对齐当前
    // 跟手位置（无跳变），再 animateTo 吸附到目标页（见上方跟手滑动说明）。
    val pagerScope = rememberCoroutineScope()
    val pagerWidthPx = remember { mutableIntStateOf(0) }
    val pageFraction = remember { Animatable(0f) }
    var dragging by remember { mutableStateOf(false) }
    var dragAccumPx by remember { mutableFloatStateOf(0f) }
    // 松手 / 取消的统一出口：按「过半」判定目标页并吸附。
    val settlePager: () -> Unit = {
        val w = pagerWidthPx.intValue.coerceAtLeast(1).toFloat()
        val base = if (mode == PortraitNowPlayingMode.LYRICS) 1f else 0f
        val current = (base - dragAccumPx / w).coerceIn(0f, 1f)
        val target = if (current > 0.5f) PortraitNowPlayingMode.LYRICS
        else PortraitNowPlayingMode.COVER
        pagerScope.launch {
            pageFraction.snapTo(current)
            mode = target
            pageFraction.animateTo(
                if (target == PortraitNowPlayingMode.LYRICS) 1f else 0f,
                tween(PORTRAIT_SWIPE_SETTLE_MS),
            )
        }
    }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showInfoPanel by remember { mutableStateOf(false) }

    val isRadio = currentSong?.networkSource?.isRadioSong() == true

    // ── 全屏沉浸式播放页（v2.36.7：点击封面进入）──
    // 版式：上方封面按宽度 1:1 等比铺满、下沿虚化渐黑；下方纯黑歌词区；
    // 最底部一条细线显示播放进度（只显示、不做进度控制）。
    // ⚠️ 必须放在**所有 remember 之后**：进出沉浸态时 mode / pageFraction 等状态不能丢，
    //    否则退出沉浸会回到封面页（早期写在 remember 之前会踩这个坑）。
    if (isImmersiveMode) {
        PortraitImmersiveLyrics(
            currentSong = currentSong,
            isPlaying = isPlaying,
            actualPlaying = actualPlaying,
            isRadio = isRadio,
            progressMs = progressMs,
            durationMs = durationMs,
            lyrics = lyrics,
            highlightMode = highlightMode,
            lyricsFontScale = lyricsFontScale,
            coverCandidates = coverCandidates,
            photoCarousel = photoCarousel,
            currentPhoto = currentPhoto,
            onPhotoClick = onPhotoClick,
            coverStyle = immersiveCoverStyle,
            onSwitchCoverStyle = onSwitchImmersiveCoverStyle,
            onSeek = onSeek,
            onExit = onToggleImmersive,
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                // 沉浸态已在上方提前返回，这里只剩普通态背景
                NasMusicBrushes.pageBackground
            )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ── ① 顶栏 56dp：收起 / 标题 / 更多 ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PortraitTopBarButton(
                    label = "\u2304",
                    contentDescription = stringResource(R.string.common_back),
                    onClick = onCollapse,
                )
                Text(
                    text = currentSong?.title ?: stringResource(R.string.player_no_song_selected),
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.button(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                PortraitTopBarButton(
                    label = "\u22EF",
                    contentDescription = stringResource(R.string.np_more),
                    onClick = { showMoreMenu = true },
                )
            }

            // v2.36.3：跟手滑动 pager（原 AnimatedContent 横推改为实时跟手）。
            // ⚠️ 两页**常驻组合**（原 AnimatedContent 仅过渡期 ~260ms 双树）：两个模式页均无
            // 组合期副作用（无 LaunchedEffect / 无一次性加载），常驻双树安全；
            // 若日后往模式页里加 `LaunchedEffect(Unit)` 一次性加载，需确认其幂等性。
            // ⚠️ 手势挂在 pager 容器上：歌词页竖直滚动（更深层节点先消费竖直事件）、
            // 封面页 Chip 横向滚动（更深层节点先消费水平事件）均不受影响。
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .onSizeChanged { pagerWidthPx.intValue = it.width }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                dragging = true
                                dragAccumPx = 0f
                            },
                            onDragEnd = {
                                dragging = false
                                settlePager()
                            },
                            onDragCancel = {
                                dragging = false
                                settlePager()
                            },
                        ) { _, dragAmount ->
                            dragAccumPx += dragAmount
                        }
                    },
            ) {
                // ── 模式 A：封面 ──（translationX = −fraction × 页宽；拖动中按跟手分数实时平移）
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val w = size.width.coerceAtLeast(1f)
                            val frac = if (dragging) {
                                val base = if (mode == PortraitNowPlayingMode.LYRICS) 1f else 0f
                                (base - dragAccumPx / w).coerceIn(0f, 1f)
                            } else {
                                pageFraction.value
                            }
                            translationX = -frac * w
                        },
                ) {
                // 竖屏体验修复：进度条 + 控制按钮要「贴屏幕底部」，上方空间全留给封面。
                // 原实现整列 `verticalScroll` → 控制区紧跟封面，屏幕下方空一大片。
                // 现拆为「弹性区（封面 + 歌名，居中）+ 固定贴底区（进度 / 控制 / Chip）」。
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // ② 弹性区：封面 + 歌名，在剩余高度内居中
                    BoxWithConstraints(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        // 封面边长 = min(可用宽, 弹性区高 − 歌名区预留, 320dp)。
                        // 必须显式扣掉歌名高度：`aspectRatio` 的高度回退只看**自身**约束，
                        // 不知道下面还有歌名 —— 否则封面按高度收缩后仍会把歌名挤出弹性区。
                        //
                        // ⚠️ 预留量按**实际字号**算，不能写死常量：
                        // `FontSize.title()` / `small()` 会被用户在设置里的全局字号调节
                        // （-8 ~ +8 sp，见 `GeneralSettingsSection`）放大 —— 写死 96dp 在 +8 档下
                        // 歌名两行 + 艺术家一行约需 115dp，会溢出弹性区**压到下方进度条上**。
                        // 标题 `maxLines = 2`、艺术家/专辑 `maxLines = 1`。
                        val density = LocalDensity.current
                        val titleReserve = with(density) {
                            FontSize.title().toDp() * PORTRAIT_TITLE_LINE_RATIO * 2 +
                                FontSize.small().toDp() * PORTRAIT_TITLE_LINE_RATIO
                        } + PORTRAIT_TITLE_SPACING
                        val coverSide = minOf(
                            maxWidth,
                            // 不设下限：宁可封面缩小，也不要歌名溢出压住控制区（极窄屏 + 超大字号时）
                            (maxHeight - titleReserve).coerceAtLeast(0.dp),
                            320.dp,
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(coverSide)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(NasMusicColors.SurfaceVariant),
                            ) {
                        key(currentSong?.id) {
                            CoverCarousel(
                                coverCandidates = coverCandidates,
                                isPlaying = isPlaying,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        // 点击封面 → 沉浸模式
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(onClick = onToggleImmersive)
                        )
                        // D8：封面右上角 ⓘ 图标按钮 → 歌曲信息（不用长按）
                        // M28：本层必须声明在上面的全屏 clickable **之后**。Compose 的命中测试按
                        // 声明顺序倒序进行，后声明者先拿到事件；此前 ⓘ 声明在前，被全屏 clickable
                        // 完全盖住 —— 点 ⓘ 只会进沉浸模式，歌曲信息面板永远打不开。
                        Box(modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                            PortraitTopBarButton(
                                label = "\u24D8",
                                contentDescription = stringResource(R.string.np_song_info_cd),
                                onClick = { showInfoPanel = !showInfoPanel },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // ③ 歌名 / 艺术家 / 专辑 + 收藏
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentSong?.title ?: stringResource(R.string.player_no_song_selected),
                                color = NasMusicColors.TextPrimary,
                                fontSize = FontSize.title(),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable {
                                    currentSong?.title?.takeIf { it.isNotBlank() }?.let(onSearchSong)
                                },
                            )
                            val artist = currentSong?.artist.orEmpty()
                            Text(
                                text = buildString {
                                    append(artist.ifBlank { "—" })
                                    val album = currentSong?.album.orEmpty()
                                    if (album.isNotBlank()) append(" · ").append(album)
                                },
                                color = NasMusicColors.TextSecondary,
                                fontSize = FontSize.small(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable {
                                    if (artist.isNotBlank()) onSearchArtist(artist)
                                },
                            )
                        }
                        if (onToggleFavorite != null && currentSong != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            FavoriteButton(isFavorite = isFavorite, onClick = onToggleFavorite)
                        }
                    }
                        }   // 内层 Column（封面 + 歌名）
                    }       // BoxWithConstraints（弹性区）

                    // ④ 进度条（触摸 tap/drag seek 已支持）—— 以下为「固定贴底区」
                    ProgressSection(
                        progressMs = progressMs,
                        durationMs = durationMs,
                        onSeek = onSeek,
                        compact = true,
                        isLive = isRadio,
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // ⑤ 控制行（播放键 64dp）
                    ControlButtonsRow(
                        isPlaying = isPlaying,
                        playMode = playMode,
                        onPlayPause = onPlayPause,
                        onNext = onNext,
                        onPrevious = onPrevious,
                        onTogglePlayMode = onTogglePlayMode,
                        showQuickSwitchButton = showQuickSwitchButton,
                        onOpenQuickSwitch = onOpenQuickSwitch,
                        showVisualizerButton = false,
                        onEnterVisualizer = onEnterVisualizer,
                        showVocalButton = false,
                        onEnterKaraoke = onEnterKaraoke,
                        showMvButton = false,
                        mvAvailable = mvAvailable,
                        onEnterMv = onEnterMv,
                        compact = true,
                        playPauseFocusRequester = playPauseFocusRequester,
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // ⑥ 次级操作 Chip 横排可滚动（音质 / 定时 / 频谱 / K 歌 / MTV / 音量）
                    PortraitSecondaryChips(
                        qualityLabel = qualityLabel,
                        onOpenQuality = { showQualityDialog = true },
                        reloadAvailable = currentSong?.isNetworkSong == true && currentSong?.networkSource != "weather",
                        resolvingAgain = resolvingAgain,
                        onReloadCurrentSong = onReloadCurrentSong,
                        sleepTimerState = sleepTimerState,
                        onOpenSleepTimer = { showSleepTimerDialog = true },
                        onEnterVisualizer = onEnterVisualizer,
                        onEnterKaraoke = onEnterKaraoke,
                        mvAvailable = mvAvailable,
                        onEnterMv = onEnterMv,
                        appVolume = appVolume,
                        onChangeAppVolume = onChangeAppVolume,
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                }
                }   // 封面页 graphicsLayer Box
                // ── 模式 B：歌词 ──（translationX = (1 − fraction) × 页宽）
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val w = size.width.coerceAtLeast(1f)
                            val frac = if (dragging) {
                                val base = if (mode == PortraitNowPlayingMode.LYRICS) 1f else 0f
                                (base - dragAccumPx / w).coerceIn(0f, 1f)
                            } else {
                                pageFraction.value
                            }
                            translationX = (1f - frac) * w
                        },
                ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                ) {
                    // ③ 歌词工具条：来源循环 / 高亮模式 / 字号循环 / 睡眠定时（右对齐）
                    //
                    // 竖屏体验修复（v2.36.1）：本行原先位于歌词框**下方**，现上移到歌词框**右上方**，
                    // 与横屏 TV 端歌词工具条的位置一致（对照 `NowPlayingScreen.kt` 的 TV 分支：
                    // `Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.End)`）。
                    // 同时接收从封面页移来的「逐行/逐字」高亮 Chip —— 该 Chip 属于歌词阅读设置，
                    // 放在封面页属于错位（封面页已移除）。
                    //
                    // ⚠️ 外层必须再套一层 `Box(fillMaxWidth, contentAlignment = CenterEnd)`：
                    // 直接给带 `horizontalScroll` 的 Row 加 `Arrangement.End` 是**无效**的 ——
                    // `horizontalScroll` 会用 `Constraints(maxWidth = Infinity)` 测量内容，
                    // Row 宽度恒等于内容宽度，没有「多余空间」可供 End 分配。
                    // 套 Box 后：Row 先被约束到父宽并右靠，内容窄于父宽时整体贴右；
                    // 内容溢出（超大字号 + 4 个 Chip）时仍可横向滚动，不会截断。
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            // 来源循环 Chip
                            val currentSource = lyrics?.source
                            val sourceIdx = LYRICS_SOURCE_CYCLE.indexOf(currentSource).let { if (it < 0) 1 else it }
                            SourceTag(
                                label = stringResource(currentSource?.displayNameRes
                                    ?: com.nasmusic.tv.data.model.LyricsSource.NETWORK.displayNameRes),
                                available = true,
                                selected = true,
                                onClick = {
                                    // 循环到下一个可用来源
                                    for (step in 1..LYRICS_SOURCE_CYCLE.size) {
                                        val next = LYRICS_SOURCE_CYCLE[(sourceIdx + step) % LYRICS_SOURCE_CYCLE.size]
                                        val usable = when (next) {
                                            com.nasmusic.tv.data.model.LyricsSource.EMBEDDED -> lyricsAvailability.hasBackend
                                            com.nasmusic.tv.data.model.LyricsSource.CACHED -> lyricsAvailability.hasCached
                                            // 2026-11-22：本地歌词纳入循环（VM 与 LyricsManager 均已支持）
                                            com.nasmusic.tv.data.model.LyricsSource.LOCAL_FILE -> true
                                            else -> true
                                        }
                                        if (usable) {
                                            onSwitchLyricsSource(next)
                                            break
                                        }
                                    }
                                },
                            )
                            // 高亮模式 Chip（逐行 / 逐字，与 TV 端同款：逐字态选中高亮）
                            SourceTag(
                                label = if (highlightMode == LyricsHighlightMode.WORD_BY_WORD) {
                                    stringResource(R.string.player_highlight_word)
                                } else {
                                    stringResource(R.string.player_highlight_line)
                                },
                                available = true,
                                selected = highlightMode == LyricsHighlightMode.WORD_BY_WORD,
                                onClick = {
                                    onChangeHighlightMode(
                                        if (highlightMode == LyricsHighlightMode.WORD_BY_WORD) {
                                            LyricsHighlightMode.LINE_BY_LINE
                                        } else {
                                            LyricsHighlightMode.WORD_BY_WORD
                                        }
                                    )
                                },
                            )
                            // 字号循环 Chip（4 档循环）
                            val fontIdx = lyricsFontIndex(lyricsFontScale)
                            SourceTag(
                                label = listOf("A", "A+", "A++", "A+++")[fontIdx],
                                available = true,
                                selected = false,
                                onClick = {
                                    onLyricsFontScaleChange(LYRICS_FONT_SCALES[(fontIdx + 1) % LYRICS_FONT_SCALES.size])
                                },
                            )
                            // 睡眠定时（保留独立状态指示）
                            SourceTag(
                                label = when (val st = sleepTimerState) {
                                    is com.nasmusic.tv.player.SleepTimerController.State.Running ->
                                        stringResource(
                                            R.string.np_sleep_timer_on,
                                            st.remainingMinutesDisplay()  // L11：公式收敛到 SleepTimerController.State
                                        )
                                    else -> stringResource(R.string.np_sleep_timer_off)
                                },
                                available = true,
                                selected = sleepTimerState is com.nasmusic.tv.player.SleepTimerController.State.Running,
                                onClick = { showSleepTimerDialog = true },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(NasMusicColors.Surface.copy(alpha = 0.3f), RoundedCornerShape(8.dp)),
                    ) {
                        if (isRadio) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = stringResource(R.string.player_radio_live),
                                    fontSize = FontSize.title(),
                                    fontWeight = FontWeight.Bold,
                                    color = NasMusicColors.Primary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        } else {
                            LyricsView(
                                lyrics = lyrics,
                                currentTimeMs = progressMs,
                                highlightMode = highlightMode,
                                isPlaying = actualPlaying,
                                fontSizeMultiplier = lyricsFontScale,
                                onSeekToLine = onSeek,
                                // 手机竖屏：长按进入歌词跳转模式（规避与横滑切页的轴向手势冲突）
                                longPressSeekEnabled = true,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // ④ 细进度条 2dp
                    PortraitThinProgress(progressMs = progressMs, durationMs = durationMs)

                    Spacer(modifier = Modifier.height(6.dp))

                    // ⑤ 精简控制行
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ControlButtonsRow(
                            isPlaying = isPlaying,
                            playMode = playMode,
                            onPlayPause = onPlayPause,
                            onNext = onNext,
                            onPrevious = onPrevious,
                            onTogglePlayMode = onTogglePlayMode,
                            showQuickSwitchButton = showQuickSwitchButton,
                            onOpenQuickSwitch = onOpenQuickSwitch,
                            showVisualizerButton = false,
                            onEnterVisualizer = onEnterVisualizer,
                            showVocalButton = false,
                            onEnterKaraoke = onEnterKaraoke,
                            showMvButton = false,
                            mvAvailable = mvAvailable,
                            onEnterMv = onEnterMv,
                            compact = true,
                            playPauseFocusRequester = playPauseFocusRequester,
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                }
                }   // 歌词页 graphicsLayer Box
            }   // 跟手滑动 pager Box

            // ⑦ 模式指示器（点击切换；左右滑由 pager 容器手势处理）
            PortraitModeIndicator(
                mode = mode,
                onSwitch = { target ->
                    // 点击指示器：与手势松手同一条动画路径，平滑吸附到目标页
                    mode = target
                    pagerScope.launch {
                        pageFraction.animateTo(
                            if (target == PortraitNowPlayingMode.LYRICS) 1f else 0f,
                            tween(PORTRAIT_SWIPE_SETTLE_MS),
                        )
                    }
                },
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        // 歌曲信息底部弹层（D8：由封面右上角 ⓘ 触发）
        if (showInfoPanel) {
            PortraitInfoOverlay(
                currentSong = currentSong,
                technicalInfo = technicalInfo,
                onLoadTechnicalInfo = onLoadTechnicalInfo,
                onDismiss = { showInfoPanel = false },
            )
        }

        // ⋯ 更多菜单
        if (showMoreMenu) {
            PortraitMoreMenu(
                qualityLabel = qualityLabel,
                mvAvailable = mvAvailable,
                onOpenQuality = { showMoreMenu = false; showQualityDialog = true },
                onOpenQueue = { showMoreMenu = false; onOpenQueue() },
                onOpenSleepTimer = { showMoreMenu = false; showSleepTimerDialog = true },
                onEnterVisualizer = { showMoreMenu = false; onEnterVisualizer() },
                onEnterKaraoke = { showMoreMenu = false; onEnterKaraoke() },
                onEnterMv = { showMoreMenu = false; onEnterMv() },
                onDismiss = { showMoreMenu = false },
            )
        }

        if (showSleepTimerDialog) {
            SleepTimerPickerDialog(
                initialMinutes = (sleepTimerState as? com.nasmusic.tv.player.SleepTimerController.State.Running)?.remainingMinutesDisplay() ?: 30,
                onStart = { min ->
                    showSleepTimerDialog = false
                    onSleepTimerStart(min)
                },
                onCancel = {
                    showSleepTimerDialog = false
                    onSleepTimerCancel()
                },
                onDismiss = { showSleepTimerDialog = false },
            )
        }

        if (showQualityDialog) {
            com.nasmusic.tv.ui.components.QualityPickerDialog(
                currentTier = qualityTier,
                onConfirm = { tier, scope ->
                    showQualityDialog = false
                    onChangeQuality(tier, scope)
                },
                onDismiss = { showQualityDialog = false },
            )
        }
    }
}

// =====================================================================================
// v2.36.7 手机竖屏「全屏沉浸式播放页」
//
// 入口：竖屏封面页点击封面（`onToggleImmersive`）。出口：点击封面 / 左上角 ⌄ / 系统 BACK
//      （BACK 由 `MainActivity` Level 0 处理，系统栏在该状态下被隐藏）。
//
// 版式（自上而下三段；整页背景 = 模糊封面 + 统一蒙层，见 `ImmersiveCoverBackdrop`）：
//   ① 封面舞台：方形封面 + 四周投影，两种样式（纯封面 / 封面 + 右侧半露黑胶），
//      遥控器 ↑/↓ 或手指上/下滑切换；舞台下部**左对齐**显示歌曲名（白粗）/ 艺术家（主题色）。
//   ② 歌词：占据剩余全部高度，叠半透明黑保证亮色歌词可读，
//      **长按激活跳转**（与歌词页同款：长按 → 虚线指示 + 拖动选行 + 松手跳转）。
//   ③ 底部一条 2dp 细线显示播放进度：**只显示、不做进度控制**（seek 交给歌词长按跳转）。
// =====================================================================================

/** 竖屏沉浸页：封面高度上限（占整页高度比例）——极矮屏上给歌词留出空间。 */
private const val PORTRAIT_IMMERSIVE_COVER_MAX_RATIO = 0.6f

/** 竖屏沉浸页：封面区底部留给「歌名 / 艺术家」的高度。 */
private val PORTRAIT_IMMERSIVE_TITLE_RESERVE = 64.dp

/**
 * 竖屏全屏沉浸式播放页（v2.36.7 起）。
 *
 * 版式：上方封面舞台（两种样式，含投影）+ 歌名区；下方歌词区；最底部细进度线。
 * 整页背景为模糊封面 + 统一蒙层（决策 D1，[ImmersiveCoverBackdrop]）。
 *
 * @param onSeek 歌词长按跳转的回调（跳到目标行起始时间播放）
 * @param onExit 退出沉浸（点击封面 / 左上角 ⌄）
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PortraitImmersiveLyrics(
    currentSong: Song?,
    isPlaying: Boolean,
    /** 真实出声状态；仅供逐字歌词插值时钟使用 */
    actualPlaying: Boolean = isPlaying,
    isRadio: Boolean,
    progressMs: androidx.compose.runtime.State<Long>,
    durationMs: Long,
    lyrics: Lyrics?,
    highlightMode: LyricsHighlightMode,
    lyricsFontScale: Float,
    coverCandidates: List<String>,
    /** 写真轮播状态与前景图（写真竖屏分支用） */
    photoCarousel: PhotoCarouselState = PhotoCarouselState.Idle,
    currentPhoto: ArtistPhoto? = null,
    /** 写真点击：退出沉浸（沿用现有入口） */
    onPhotoClick: () -> Unit = {},
    coverStyle: com.nasmusic.tv.ui.components.ImmersiveCoverStyle,
    onSwitchCoverStyle: (com.nasmusic.tv.ui.components.ImmersiveCoverStyle) -> Unit,
    onSeek: (Long) -> Unit,
    onExit: () -> Unit,
) {
    // 沉浸页只有封面舞台一个可聚焦元素 ⇒ 进入后主动请求焦点，保证 D-Pad 上下键可用。
    val immersiveCoverFocusRequester = remember { FocusRequester() }

    // 写真档（真机反馈 2026-12-13 第三轮）：整页底 = 当前写真的模糊版；
    // 清晰写真单层从顶部起、横向占满；歌词直接浮在模糊底上（不再另铺黑底）。
    if (coverStyle == com.nasmusic.tv.ui.components.ImmersiveCoverStyle.PHOTO) {
        val photoFocusRequester = remember { FocusRequester() }
        PhotoPortraitStage(
            photo = currentPhoto,
            orientation = PhotoOrientation.Vertical,
            isPlaying = isPlaying,
            photoCarousel = photoCarousel,
            focusRequester = photoFocusRequester,
            modifier = Modifier.fillMaxSize(),
            onPhotoClick = onExit,
            currentStyle = coverStyle,
            onSwitchStyle = onSwitchCoverStyle,
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.4f)
                    .padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            ) {
                if (isRadio) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.player_radio_live),
                            fontSize = FontSize.title(),
                            fontWeight = FontWeight.Bold,
                            color = NasMusicColors.Primary,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    // 写真档歌词主题（方案 §5.4）：与横屏同一层，暖橙当前行 + 文字阴影。
                    PhotoLyricsTheme(
                        quality = currentPhoto?.quality ?: PhotoQuality.HIGH,
                        accent = PhotoAccent,
                    ) {
                        LyricsView(
                            lyrics = lyrics,
                            currentTimeMs = progressMs,
                            highlightMode = highlightMode,
                            isPlaying = actualPlaying,
                            fontSizeMultiplier = lyricsFontScale,
                            fadeMaskColor = Color.Transparent,
                            onSeekToLine = onSeek,
                            longPressSeekEnabled = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                ImmersiveThinProgress(progressMs = progressMs, durationMs = durationMs)
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // 整页背景（与横屏同一块底：模糊封面 + 统一蒙层）
        com.nasmusic.tv.ui.components.ImmersiveCoverBackdrop(
            coverCandidates = coverCandidates,
            modifier = Modifier.fillMaxSize(),
        )

        Column(modifier = Modifier.fillMaxSize()) {
            // ── ① 封面舞台：三种样式（纯封面 / 封面 + 半黑胶 / 写真），上下键与上下滑切换 ──
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val coverAreaHeight = minOf(maxWidth, maxHeight * PORTRAIT_IMMERSIVE_COVER_MAX_RATIO)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(coverAreaHeight),
                ) {
                    com.nasmusic.tv.ui.components.VinylCoverStage(
                        style = coverStyle,
                        songKey = currentSong?.id,
                        coverCandidates = coverCandidates,
                        isPlaying = isPlaying,
                        onSwitchStyle = onSwitchCoverStyle,
                        onExit = onExit,
                        focusRequester = immersiveCoverFocusRequester,
                        requestFocusOnLaunch = true,
                        // 下部留出歌名 / 艺术家区
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = PORTRAIT_IMMERSIVE_TITLE_RESERVE),
                    )

                    // 封面区底部：左对齐歌曲名 / 艺术家（背景已压暗，文字继续用亮色）
                    val songTitle = currentSong?.title?.takeIf { it.isNotBlank() }
                    val songArtist = currentSong?.artist?.takeIf { it.isNotBlank() }
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
                    ) {
                        if (songTitle != null) {
                            Text(
                                text = songTitle,
                                color = NasOverlayColors.OnArtwork,
                                fontSize = FontSize.title(),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Start,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (songArtist != null) {
                            Text(
                                text = songArtist,
                                color = NasMusicColors.Primary,
                                fontSize = FontSize.small(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Start,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    // 左上角退出按钮（⌄，与竖屏顶栏「收起」同款图标语义）
                    Box(modifier = Modifier.align(Alignment.TopStart).padding(4.dp)) {
                        PortraitTopBarButton(
                            label = "\u2304",
                            contentDescription = stringResource(R.string.common_back),
                            onClick = onExit,
                        )
                    }
                }
            }

            // ── ② 歌词区：不再单独压暗（整页一块底，下方与上方亮度一致） ──
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                if (isRadio) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.player_radio_live),
                            fontSize = FontSize.title(),
                            fontWeight = FontWeight.Bold,
                            color = NasMusicColors.Primary,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    LyricsView(
                        lyrics = lyrics,
                        currentTimeMs = progressMs,
                        highlightMode = highlightMode,
                        isPlaying = actualPlaying,
                        fontSizeMultiplier = lyricsFontScale,
                        // 直接浮在模糊封面上 ⇒ 渐隐遮罩透明（不要那块黑渐变）
                        fadeMaskColor = Color.Transparent,
                        onSeekToLine = onSeek,
                        // 手机竖屏：长按进入歌词跳转模式（规避与纵向浏览的手势冲突）
                        longPressSeekEnabled = true,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                    )
                }
            }

            // ── 底部细进度线 ──
            ImmersiveThinProgress(progressMs = progressMs, durationMs = durationMs)
        }
    }
}


/**
 * 竖屏顶栏图标按钮：**[PHONE_TOUCH_TARGET]（56 Compose dp ≈ 45.9 物理 dp ≥ 44）**。
 *
 * ⚠️ 早期写成 48dp 并注释「44dp+ 触摸目标」——那是**物理 dp 口径的误用**：
 * 48 Compose dp 在竖屏只有 39.4 物理 dp ❌（方案 §2.7 第 1 条 / P0-26）。
 * 56dp 恰好填满 56dp 顶栏（容器即热区，不加垂直 padding）。
 */
@Composable
private fun PortraitTopBarButton(
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
) {
    FocusableSurface(
        onClick = onClick,
        modifier = Modifier
            .size(PHONE_TOUCH_TARGET)
            .semantics { this.contentDescription = contentDescription },
        shape = RoundedCornerShape(8.dp),
        containerColor = Color.Transparent,
        focusedContainerColor = NasMusicColors.Primary.copy(alpha = 0.2f),
        // P2-34：手机触摸没有焦点边框，按下高亮是唯一的"已响应"视觉反馈
        pressedContainerColor = NasMusicColors.Primary.copy(alpha = 0.35f),
        contentColor = NasMusicColors.TextPrimary,
        focusedContentColor = NasMusicColors.Primary,
        focusedScale = 1.06f,
        animationDurationMs = 150,
        pressedScale = 0.94f,
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(text = label, color = LocalFocusableContentColor.current, fontSize = FontSize.subtitle())
        }
    }
}

/**
 * 次级操作 Chip 横排（可滚动）—— 封面模式的次级操作。
 *
 * 2026-09-20 竖屏真机反馈调整（**只影响竖屏**）：
 * - **移出**高亮模式（逐行 / 逐字）→ 归入歌词页工具条（它只对歌词有意义）；
 * - **删除**收藏 → 歌曲名旁已有心形图标，重复；
 * - **删除**播放队列 → 底部主按钮（`PhoneNavBar`）已有直达入口；
 * - 「封面」文案 → **「频谱」**：该 Chip 的 `onClick` 本就是 `onEnterVisualizer`，
 *   文案与行为不符。现复用 [R.string.player_visualizer_short]（TV / 横屏同款文案）。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PortraitSecondaryChips(
    qualityLabel: String,
    onOpenQuality: () -> Unit,
    reloadAvailable: Boolean = false,
    resolvingAgain: Boolean = false,
    onReloadCurrentSong: () -> Unit = {},
    sleepTimerState: com.nasmusic.tv.player.SleepTimerController.State?,
    onOpenSleepTimer: () -> Unit,
    onEnterVisualizer: () -> Unit,
    onEnterKaraoke: () -> Unit,
    mvAvailable: Boolean,
    onEnterMv: () -> Unit,
    appVolume: Float,
    onChangeAppVolume: (Float) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (qualityLabel.isNotBlank()) {
            SourceTag(label = qualityLabel, available = true, selected = false, onClick = onOpenQuality)
        }
        if (reloadAvailable) {
            SourceTag(
                label = if (resolvingAgain) stringResource(R.string.np_resolving)
                        else stringResource(R.string.np_resolve_again),
                available = !resolvingAgain,
                selected = false,
                onClick = onReloadCurrentSong,
            )
        }
        SourceTag(
            label = when (val st = sleepTimerState) {
                is com.nasmusic.tv.player.SleepTimerController.State.Running ->
                    stringResource(
                        R.string.np_sleep_timer_on,
                        st.remainingMinutesDisplay()
                    )
                else -> stringResource(R.string.np_sleep_timer_off)
            },
            available = true,
            selected = sleepTimerState is com.nasmusic.tv.player.SleepTimerController.State.Running,
            onClick = onOpenSleepTimer,
        )
        SourceTag(
            label = stringResource(R.string.player_visualizer_short),
            available = true,
            selected = false,
            onClick = onEnterVisualizer,
        )
        SourceTag(
            label = stringResource(R.string.player_karaoke),
            available = true,
            selected = false,
            onClick = onEnterKaraoke,
        )
        if (mvAvailable) {
            SourceTag(label = "MTV", available = true, selected = false, onClick = onEnterMv)
        }
        // 应用内音量（手机分支：点 chip 展开成 − / +，3s 无操作自动收起）
        VolumeControl(
            volume = appVolume,
            onChangeVolume = onChangeAppVolume,
        )
    }
}

/** 歌词模式的 2dp 细进度条（不可 seek；seek 在封面模式的完整进度条上做） */
@Composable
private fun PortraitThinProgress(progressMs: androidx.compose.runtime.State<Long>, durationMs: Long) {
    // M26：进度读点在这个叶子里 —— 1Hz 的 tick 只让这条细线重组，不再驱动整页
    val fraction = if (durationMs > 0L) (progressMs.value.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(2.dp)
            .background(NasMusicColors.SurfaceVariant, RoundedCornerShape(1.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(2.dp)
                .background(NasMusicColors.Primary, RoundedCornerShape(1.dp))
        )
    }
}

/**
 * ⑦ 模式指示器（两圆点，点击切换）。
 *
 * ⚠️ v2.36.0 竖屏体验修复：此前把「左右滑」手势挂在这条 28dp 的指示器上，且不分方向只做 toggle
 * —— 用户发现不了，体验上等于"不支持左右滑"。现手势上移到整块内容区（[portraitModeSwipe]），
 * 这里只保留点击 + 状态指示。
 *
 * ⚠️ P0-26 触摸目标：圆点视觉只有 6~8dp，此前**直接把 `clickable` 挂在圆点上**，
 * 热区仅 6~8dp（物理 4.9~6.6dp），远低于 44dp 无障碍下限 —— 而且 P0-26 的静态自查 grep
 * 只覆盖 40~53dp 区间，**漏掉了这种"小尺寸 + clickable"的写法**。
 * 现改为「外层 `size(portraitTouchTarget(44.dp))` 承担热区（竖屏 56dp ≈ 45.9 物理 dp）
 * + 内层小圆点只做视觉」，两个热区相邻排布，圆点间距随之变为 56dp。
 */
@Composable
private fun PortraitModeIndicator(
    mode: PortraitNowPlayingMode,
    onSwitch: (PortraitNowPlayingMode) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(PortraitNowPlayingMode.COVER, PortraitNowPlayingMode.LYRICS).forEach { m ->
            val active = m == mode
            Box(
                modifier = Modifier
                    .size(portraitTouchTarget(44.dp))
                    .clickable { onSwitch(m) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(if (active) 8.dp else 6.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(
                            if (active) NasMusicColors.Primary
                            else NasMusicColors.TextSecondary.copy(alpha = 0.5f)
                        )
                )
            }
        }
    }
}

/** 歌曲信息底部弹层（自建，走 `RegisterDialogBackHandler` 语义的 Box 覆盖层） */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PortraitInfoOverlay(
    currentSong: Song?,
    technicalInfo: com.nasmusic.tv.data.model.SongTechnicalInfo?,
    onLoadTechnicalInfo: () -> Unit,
    onDismiss: () -> Unit,
) {
    // 2026-09-25 审查修复（8-3）：自建 Box 覆盖层必须注册 BACK 处理（同文件 PortraitMoreMenu
    // :2342 的既定约定），否则手机竖屏按返回键穿透到下层状态机而非关闭信息面板。
    RegisterDialogBackHandler(onDismiss)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(NasMusicColors.Surface)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            SongInfoPanel(
                song = currentSong,
                technicalInfo = technicalInfo,
                onDismiss = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
            LaunchedEffect(currentSong?.id) { onLoadTechnicalInfo() }
        }
    }
}

/** ⋯ 更多菜单（底部弹层；只放低频入口，高频项仍在次级 Chip 行） */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PortraitMoreMenu(
    qualityLabel: String,
    mvAvailable: Boolean,
    onOpenQuality: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onEnterVisualizer: () -> Unit,
    onEnterKaraoke: () -> Unit,
    onEnterMv: () -> Unit,
    onDismiss: () -> Unit,
) {
    // 方案 §6.3：自建 Box 覆盖层必须走 RegisterDialogBackHandler
    RegisterDialogBackHandler(onDismiss)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(NasMusicColors.Surface)
                .padding(vertical = 12.dp),
        ) {
            PortraitMenuItem(stringResource(R.string.nav_queue), onOpenQueue)
            if (qualityLabel.isNotBlank()) {
                PortraitMenuItem(qualityLabel, onOpenQuality)
            }
            PortraitMenuItem(stringResource(R.string.notif_sleep_timer_start), onOpenSleepTimer)
            // 文案修正（v2.36.1，仅竖屏）：原用 `np_mode_cover`（"封面"）但 `onClick` 是 `onEnterVisualizer`
            // → 文案与行为不符。改用 TV / 横屏同款 `player_visualizer_short`（"频谱"）。
            PortraitMenuItem(stringResource(R.string.player_visualizer_short), onEnterVisualizer)
            PortraitMenuItem(stringResource(R.string.player_karaoke), onEnterKaraoke)
            if (mvAvailable) PortraitMenuItem("MTV", onEnterMv)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PortraitMenuItem(label: String, onClick: () -> Unit) {
    FocusableSurface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(0.dp),
        focusedScale = 1.0f,
        animationDurationMs = 120,
        containerColor = Color.Transparent,
        focusedContainerColor = NasMusicColors.Primary.copy(alpha = 0.18f),
        contentColor = NasMusicColors.TextPrimary,
        focusedContentColor = NasMusicColors.Primary,
    ) {
        Text(
            text = label,
            color = LocalFocusableContentColor.current,
            fontSize = FontSize.body(),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
        )
    }
}
