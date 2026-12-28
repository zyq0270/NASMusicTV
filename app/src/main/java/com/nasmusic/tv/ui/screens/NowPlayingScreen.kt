package com.nasmusic.tv.ui.screens

import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.LocalLyricsTheme
import com.nasmusic.tv.ui.theme.LocalNasPalette
import com.nasmusic.tv.ui.theme.LyricsColorResolver
import com.nasmusic.tv.ui.theme.LyricsPageKind
import com.nasmusic.tv.ui.theme.resolvedLyricsThemeData
import com.nasmusic.tv.ui.components.rememberImmersiveBackdropData
import com.nasmusic.tv.ui.components.rememberAnimatedLyricColors
import com.nasmusic.tv.ui.components.rememberPhotoLyricsResolution
import com.nasmusic.tv.ui.components.common.SourceBadge

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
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
import com.nasmusic.tv.ui.components.flatSelectedUnderline
import com.nasmusic.tv.ui.theme.NasMusicBrushes
import com.nasmusic.tv.ui.theme.NasMusicColors
import com.nasmusic.tv.ui.theme.NasOverlayColors
import com.nasmusic.tv.ui.theme.PhotoAccent
import com.nasmusic.tv.data.model.PhotoQuality
import com.nasmusic.tv.ui.theme.FlatIconSize
import com.nasmusic.tv.ui.theme.FlatShape
import com.nasmusic.tv.ui.theme.FlatSpace
import com.nasmusic.tv.ui.theme.FlatMotion
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause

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
    /** 重新搜索歌词与封面（歌词来源下拉里的显式入口；v2.40.2 真机反馈） */
    onResearchLyrics: () -> Unit = {},
    onChangeHighlightMode: (LyricsHighlightMode) -> Unit = {},
    onToggleFavorite: (() -> Unit)? = null,
    /** v1.12 §4.3：收藏旁紧邻的下载图标（null = 隐藏；竖屏/横屏/TV 共用） */
    onDownloadCurrent: (() -> Unit)? = null,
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
    // v1.12 §4.3 T3：「歌词来源 ▾」单 chip → 下拉选择 4 源（当前高亮、不可用置灰不可聚焦）
    var showLyricsSourcePicker by remember { mutableStateOf(false) }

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
            onResearchLyrics = onResearchLyrics,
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
            onDownloadCurrent = onDownloadCurrent,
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

    val immersiveData = rememberImmersiveBackdropData(if (isImmersiveMode) coverCandidates.firstOrNull() else null)
    val immersivePalette = LocalNasPalette.current
    val immersiveResolution = remember(immersiveData.samples, immersivePalette) {
        LyricsColorResolver.resolveWithScrim(immersiveData.samples, immersivePalette, LyricsPageKind.IMMERSIVE)
    }
    val immersiveColors = rememberAnimatedLyricColors(currentSong?.id, immersiveResolution.colors)
    val baseLyricsTheme = LocalLyricsTheme.current
    val immersiveTheme = resolvedLyricsThemeData(baseLyricsTheme, immersiveResolution.copy(colors = immersiveColors))

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                // 沉浸模式：整屏纯黑（左半封面右缘渐黑 + 右半歌词区均落在黑底上，无缝衔接）
                // 普通模式：主题底色 surface0（v1.12 取消整页纵向渐变）
                if (isImmersiveMode) {
                    Brush.verticalGradient(listOf(Color.Black, Color.Black))
                } else {
                    SolidColor(NasMusicColors.Background)
                }
            )
    ) {
        // 沉浸态整页背景（决策 D1）：模糊封面 + 封面取色渐变 —— 让封面投影不再落在纯黑底上。
        // 普通态仍用主题渐变，故只在沉浸态挂这一层。
        if (isImmersiveMode) {
            com.nasmusic.tv.ui.components.ImmersiveCoverBackdrop(
                coverCandidates = coverCandidates,
                accent = immersiveData.accent,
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
                start = if (isPhoneLandscape) FlatSpace.s4 else FlatSpace.s5,
                end = if (isPhoneLandscape) FlatSpace.s4 else FlatSpace.s5,
                top = nowPlayingTopPadding,
                bottom = if (isPhoneLandscape) 0.dp else FlatSpace.s5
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
                            // FINAL-SPEC §4.3：左栏 380dp（TV / 手机横屏同规格；300dp 封面居中放得下）
                            .width(380.dp)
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
                            resolvingAgain = resolvingAgain,
                            onDownloadCurrent = onDownloadCurrent
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        // T1 传输五键（v1.12 §4.3）：快切 / ⏮ / ▶ / ⏭ / 循环
                        // ⚠️ T2 模式入口（频谱 / K歌 / MTV）已从本行拆出，见下方 T2 三 pill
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
                            playPauseFocusRequester = playPauseFocusRequester
                        )

                        // T2 模式三 pill（v1.12 §4.3）：频谱 / K歌 / MTV；图标主色 + 文字正文色
                        // ⚠ 竖屏不走这里（竖屏隐藏 T2，由「⋯ 更多」兜底）
                        if (currentSong != null) {
                            Spacer(modifier = Modifier.height(FlatSpace.s3))
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(FlatSpace.s2, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ModePill(
                                    icon = Icons.Filled.GraphicEq,
                                    label = stringResource(R.string.player_visualizer_short),
                                    onClick = onEnterVisualizer,
                                )
                                ModePill(
                                    icon = Icons.Filled.Mic,
                                    label = stringResource(R.string.player_karaoke),
                                    onClick = onEnterKaraoke,
                                )
                                ModePill(
                                    icon = Icons.Filled.Movie,
                                    label = "MTV",
                                    // 审查 L10：不可用时为 null ⇒ 不参与 D-Pad 焦点遍历（原为可聚焦但点了无反应）
                                    onClick = if (mvAvailable) onEnterMv else null,
                                    dimmed = !mvAvailable,
                                )
                            }
                        }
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
                        modifier = Modifier.fillMaxWidth().padding(bottom = FlatSpace.s2),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                        val currentSource = lyrics?.source
                        val sourceLabel = stringResource(
                            currentSource?.displayNameRes
                                ?: com.nasmusic.tv.data.model.LyricsSource.NETWORK.displayNameRes
                        )
                        // v1.12 §4.3：4 个来源 chip 收敛为 1 个「当前歌词源 ▾」下拉入口
                        SourceTag(
                            label = sourceLabel + " \u25BE",
                            available = true,
                            selected = true,
                            onClick = { showLyricsSourcePicker = !showLyricsSourcePicker }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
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

                    // v1.12 §4.3：T3「歌词来源 ▾」下拉（4 源全列；不可用源置灰不可聚焦）
                    if (showLyricsSourcePicker) {
                        LyricsSourcePickerDialog(
                            current = lyrics?.source,
                            lyricsAvailability = lyricsAvailability,
                            onPick = { source ->
                                showLyricsSourcePicker = false
                                onSwitchLyricsSource(source)
                            },
                            onDismiss = { showLyricsSourcePicker = false },
                            onResearch = {
                                showLyricsSourcePicker = false
                                onResearchLyrics()
                            },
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

                    // 歌词内容区域（原型 `.lyrics`：直接浮在页面底色上，不再包一层 surface 卡片）
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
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
                            CompositionLocalProvider(LocalLyricsTheme provides if (isImmersiveMode) immersiveTheme else LocalLyricsTheme.current) {
                                LyricsView(
                                    lyrics = lyrics,
                                    currentTimeMs = progressMs,
                                    highlightMode = highlightMode,
                                    // 逐字时钟用真实出声状态，缓冲期不空转
                                    isPlaying = actualPlaying,
                                    fontSizeMultiplier = lyricsFontScale,
                                    onSeekToLine = onSeek,
                                    // 与竖屏一致：长按才 seek，直接滑动只浏览歌词（2026-12-19 真机反馈）
                                    longPressSeekEnabled = true,
                                    // 沉浸态背景是整页模糊封面 ⇒ 渐隐遮罩**必须透明**，
                                    // 否则歌词上下各出现一块黑渐变（实测反馈 2026-12-12：
                                    // 「歌词后面有个渐变的背景块」）；普通态沿用主题遮罩。
                                    fadeMaskColor = if (isImmersiveMode) Color.Transparent else null,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = FlatSpace.s1, vertical = FlatSpace.s1),
                                    scrimColor = if (isImmersiveMode) immersiveResolution.scrimColor else null,
                                )
                            }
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
    ) { info ->
        val resolution = rememberPhotoLyricsResolution(info)
        val colors = rememberAnimatedLyricColors(currentSong?.id, resolution.colors)
        val photoThemeRes = resolution.copy(colors = colors)
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxWidth(0.5f)
                .fillMaxHeight()
                .padding(start = FlatSpace.s2, end = FlatSpace.s6, top = FlatSpace.s8, bottom = FlatSpace.s8),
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
                // 写真档歌词主题：按背景 6 色解析结果给 5 个角色色（含逐字已唱色）。
                PhotoLyricsTheme(
                    quality = currentPhoto?.quality ?: PhotoQuality.HIGH,
                    resolution = photoThemeRes,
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
                        scrimColor = resolution.scrimColor,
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
                    .padding(top = FlatSpace.s6, end = FlatSpace.s5, bottom = FlatSpace.s6)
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
                    horizontalArrangement = Arrangement.spacedBy(FlatSpace.s3)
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
            .padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s2)
            .height(2.dp)
    ) {
        // 轨道底色
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(FlatShape.xs)
                .background(NasMusicColors.Hairline)
        )
        // 渐变进度填充
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .fillMaxHeight()
                .clip(FlatShape.xs)
                .background(NasMusicColors.Primary)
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
    resolvingAgain: Boolean = false,
    /** v1.12 §4.3：收藏旁紧邻的下载图标（null = 隐藏） */
    onDownloadCurrent: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // 标题行（原型 `.np-title`）：歌名（flex 1、粗体、单行省略）+ 收藏 + 下载
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 歌曲名可聚焦，点击跳转到网络搜索
            val title = currentSong?.title
            if (!title.isNullOrBlank()) {
                FocusableSurface(
                    onClick = { onSearchSong(title) },
                    modifier = Modifier.weight(1f),
                    shape = FlatShape.xs,
                    animationDurationMs = FlatMotion.QUICK,
                    contentColor = NasMusicColors.TextPrimary,
                ) {
                    Text(
                        text = title,
                        color = NasMusicColors.TextPrimary,
                        fontSize = FontSize.title(),
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Start,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = FlatSpace.s1, vertical = FlatSpace.s1)
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.player_no_song_selected),
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.title(),
                    textAlign = TextAlign.Start,
                    modifier = Modifier.weight(1f)
                )
            }
            if (onToggleFavorite != null && currentSong != null) {
                FavoriteButton(
                    isFavorite = isFavorite,
                    onClick = onToggleFavorite,
                    modifier = Modifier.padding(start = FlatSpace.s2)
                )
            }
            // v1.12 §4.3：下载按钮紧邻收藏（图标无文字，语义走 contentDescription）
            if (onDownloadCurrent != null && currentSong != null) {
                FocusableSurface(
                    onClick = onDownloadCurrent,
                    shape = FlatShape.sm,
                    animationDurationMs = FlatMotion.QUICK,
                    contentColor = NasMusicColors.TextPrimary,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = stringResource(R.string.cd_action_download),
                        tint = LocalFocusableContentColor.current,
                        modifier = Modifier
                            .padding(FlatSpace.s3)
                            .size(FlatIconSize.large)
                    )
                }
            }
        }

        // 专辑名（原型 `.np-album`）：次级信息，左对齐单行
        if (!currentSong?.album.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(FlatSpace.s1))
            Text(
                text = currentSong?.album ?: "",
                color = NasMusicColors.TextSecondary,
                fontSize = FontSize.small(),
                textAlign = TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 封面 / 信息面板切换（按下"信息"后占用封面空间显示歌曲详情）
        if (showInfoPanel) {
            SongInfoPanel(
                song = currentSong,
                technicalInfo = technicalInfo,
                onDismiss = onToggleInfoPanel,
                modifier = Modifier.fillMaxWidth(),
                onLoadTechnicalInfo = onLoadTechnicalInfo,
            )
        } else {
            // 可聚焦的封面容器 — OK 键切换沉浸模式
            // FINAL-SPEC §4.3：300dp 封面 + 1px hairline。
            // 2026-12-19 电视实测反馈：焦点框右侧/下侧多出一块 —— 旧版外框 = 300+40dp
            // 且内层 Box 用 Center 居中（但 FocusableSurface 的 Box 默认 TopStart ⇒ 封面贴在左上）
            // ⇒ 环画在 340 框上，比封面大一圈。现在外框 = 封面同尺寸 300dp，
            // 3dp 焦点环画在边界之内（focusRing 内置向内描边）⇒ 正好圈住封面。
            FocusableSurface(
                onClick = onToggleImmersive,
                modifier = Modifier.size(300.dp),
                shape = FlatShape.sm,
                animationDurationMs = FlatMotion.QUICK,
                contentColor = Color.Transparent,
                pressedScale = 0.97f
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // 实际封面（使用 CoverCarousel 组件，支持多封面轮播）
                    // 注意：封面滤镜仅在全屏沉浸模式生效，不在普通播放界面应用
                    Box(
                        modifier = Modifier
                            .size(300.dp)
                            .clip(FlatShape.sm)
                            .background(NasMusicColors.Surface)
                            .border(1.dp, NasMusicColors.Hairline, FlatShape.sm)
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
                shape = FlatShape.xs,
                animationDurationMs = FlatMotion.QUICK,
                contentColor = NasMusicColors.TextPrimary,
                ) {
Text(
                    text = artist,
                    color = LocalFocusableContentColor.current,
                    fontSize = FontSize.button(),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = FlatSpace.s1, vertical = FlatSpace.s1)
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

        // 信息行（FINAL-SPEC §4.3 / 原型 `.np-info`）：ℹ / 重新解析 / 来源 / 音质
        // 图标化按钮 + 纯文字 badge + 底部 1px hairline（与竖屏信息行同款）
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            // 手机窄屏下四项（信息 / 重解析 / 来源 / 音质）可能超出 380dp，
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
                shape = FlatShape.sm,
                animationDurationMs = FlatMotion.QUICK,
                contentColor = if (showInfoPanel) NasMusicColors.Primary else NasMusicColors.TextSecondary,
            ) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = stringResource(R.string.np_song_info_cd),
                    tint = LocalFocusableContentColor.current,
                    modifier = Modifier.padding(FlatSpace.s2).size(FlatIconSize.medium),
                )
            }
            // 短曲重解析：横屏放在「信息」右侧；⛔ FocusableSurface 没有 enabled 参数，
            // 在 onClick 首行短路并改颜色/描述表达在途（v2.39.42）
            if (currentSong?.isNetworkSong == true && currentSong?.networkSource != "weather") {
                FocusableSurface(
                    onClick = { if (!resolvingAgain) onReloadCurrentSong() },
                    shape = FlatShape.sm,
                    animationDurationMs = FlatMotion.QUICK,
                    contentColor = if (resolvingAgain) NasMusicColors.TextSecondary.copy(alpha = 0.4f) else NasMusicColors.Primary,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = if (resolvingAgain) stringResource(R.string.np_resolving)
                                              else stringResource(R.string.np_resolve_again),
                        tint = LocalFocusableContentColor.current,
                        modifier = Modifier.padding(FlatSpace.s2).size(FlatIconSize.medium),
                    )
                }
            }
            // 歌曲来源标识：统一走 MusicSourceType / SourceBadge 体系（纯文字 badge）
            if (currentSong != null) {
                Spacer(modifier = Modifier.width(FlatSpace.s2))
                SourceBadge(song = currentSong)
            }
            // v2.35.0 多码率：音质标识，与「信息 + 来源」同一行（方案 §5.1）。
            // 网络歌曲可点击弹音质面板；本地 / NAS / 下载只读展示真实码率。
            // badge 纯文字（无底色无胶囊 padding）—— FINAL-SPEC §3.5
            val autoLabel = stringResource(R.string.quality_badge_auto)
            val losslessLabel = stringResource(R.string.quality_badge_lossless)
            val qualityBadgeText = com.nasmusic.tv.ui.components.qualityBadgeLabel(currentSong, qualityLabel, autoLabel, losslessLabel)
            if (qualityBadgeText != null) {
                Spacer(modifier = Modifier.width(FlatSpace.s2))
                if (currentSong?.isNetworkSong == true) {
                    FocusableSurface(
                        onClick = onOpenQuality,
                        shape = FlatShape.xs,
                        animationDurationMs = FlatMotion.QUICK,
                        contentColor = NasMusicColors.Primary,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = FlatSpace.s1, vertical = FlatSpace.s1)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = NasMusicColors.Primary,
                                modifier = Modifier.size(FlatIconSize.small)
                            )
                            Spacer(modifier = Modifier.width(FlatSpace.s1))
                            Text(
                                text = qualityBadgeText,
                                color = NasMusicColors.Primary,
                                fontSize = FontSize.caption(),
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            )
                        }
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = FlatSpace.s1, vertical = FlatSpace.s1)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MusicNote,
                            contentDescription = null,
                            tint = NasMusicColors.TextSecondary,
                            modifier = Modifier.size(FlatIconSize.small)
                        )
                        Spacer(modifier = Modifier.width(FlatSpace.s1))
                        Text(
                            text = qualityBadgeText,
                            color = NasMusicColors.TextSecondary,
                            fontSize = FontSize.caption(),
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        )
                    }
                }
            }
        }
        // 信息行与 T1 之间 1px hairline（原型 `.np-info` border-bottom）
        Spacer(modifier = Modifier.height(FlatSpace.s2))
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(NasMusicColors.Hairline))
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
        shape = FlatShape.sm,
        animationDurationMs = FlatMotion.QUICK,
        contentColor = if (isFavorite) NasMusicColors.Warning else NasMusicColors.TextPrimary,
        pressedScale = 0.95f
    ) {
        Icon(
            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            contentDescription = stringResource(
                if (isFavorite) R.string.cd_action_unfavorite else R.string.cd_action_favorite
            ),
            tint = LocalFocusableContentColor.current,
            modifier = Modifier
                .padding(FlatSpace.s3)
                .size(FlatIconSize.large)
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
    // FINAL-SPEC §3.3 / §4.3：T3 参数 chip 透明底、无框、无胶囊底色；
    // 选中 = 主色文字 + 2dp 下划线（原型 `.purebtns .chip.on::after`）。
    val tagContent = if (!available) NasMusicColors.TextSecondary.copy(alpha = 0.4f)
                     else if (selected) NasMusicColors.Primary
                     else NasMusicColors.TextPrimary

    // M25：onClick == null 的纯展示标签此前仍走 FocusableSurface，只是把回调兜底成空 lambda
    // 并把焦点框关掉 —— 按钮照样参与 D-Pad 焦点遍历，遥控器会在一个「按了没反应」的格子上
    // 停住（用户以为焦点丢了）。现在直接分叉成不可聚焦的 Box，焦点链路里彻底不出现它。
    if (onClick == null) {
        Box(
            modifier = Modifier
                .defaultMinSize(minHeight = 36.dp)
                .flatSelectedUnderline(selected, NasMusicColors.Primary, horizontalInset = 12.dp)
                .padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = label, color = tagContent, fontSize = FontSize.small())
        }
        return
    }

    FocusableSurface(
        onClick = { if (available) onClick() },
        modifier = Modifier
            .defaultMinSize(minHeight = 36.dp)
            .flatSelectedUnderline(selected, NasMusicColors.Primary, horizontalInset = 12.dp),
        shape = FlatShape.pill,
        animationDurationMs = FlatMotion.QUICK,
        contentColor = tagContent,
        showFocusBorder = available  // L11：不可用的来源不画焦点框
    ) {
        Text(
            text = label,
            color = tagContent,
            fontSize = FontSize.small(),
            modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2)
        )
    }
}

/**
 * T2 模式 pill（v1.12 §4.3）：高 44dp、pill 形、无底无框；图标主色 + 文字正文色。
 * 纯扁平：聚焦只出 3dp 主色环（FocusableSurface 统一绘制）。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ModePill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    // 审查 L10：null = 不可用（不渲染为可聚焦节点，同 SourceTag 的 onClick == null 分叉）
    onClick: (() -> Unit)?,
    dimmed: Boolean = false,
) {
    val content: @Composable () -> Unit = {
        Row(
            // 2026-12-19 电视实测反馈：焦点外框偏下 —— FocusableSurface 的内层 Box 默认
            // 左上对齐（TopStart），未填满高度的 Row 会贴在顶边 ⇒ 文字/图标不居中。
            // fillMaxHeight + verticalAlignment Center 让内容垂直居中于 44dp 胶囊内。
            modifier = Modifier.fillMaxHeight().padding(horizontal = FlatSpace.s4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = NasMusicColors.Primary,
                modifier = Modifier.size(FlatIconSize.medium),
            )
            Spacer(modifier = Modifier.width(FlatSpace.s2))
            Text(
                text = label,
                color = NasMusicColors.TextPrimary,
                fontSize = FontSize.button(),
                maxLines = 1,
            )
        }
    }
    if (onClick == null) {
        Box(
            modifier = Modifier
                .height(portraitTouchTarget(44.dp))
                .alpha(if (dimmed) 0.4f else 1f),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
        return
    }
    FocusableSurface(
        onClick = onClick,
        modifier = Modifier
            .height(portraitTouchTarget(44.dp))
            .alpha(if (dimmed) 0.4f else 1f),
        shape = FlatShape.pill,
        animationDurationMs = FlatMotion.QUICK,
        contentColor = NasMusicColors.TextPrimary,
    ) {
        content()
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
                .background(NasMusicColors.Surface, FlatShape.md)
                .padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s4),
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
                horizontalArrangement = Arrangement.spacedBy(FlatSpace.s3)
            ) {
                com.nasmusic.tv.ui.components.FocusableSurface(
                    onClick = { if (minutes > 5) minutes -= 5 },
                    shape = FlatShape.sm
                ) {
                    Text(
                        text = "-",
                        color = NasMusicColors.TextPrimary,
                        fontSize = FontSize.title(),
                        modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s1)
                    )
                }
                Text(
                    text = stringResource(R.string.np_sleep_timer_min, minutes),
                    color = NasMusicColors.Primary,
                    fontSize = FontSize.subtitle(),
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = FlatSpace.s1)
                )
                com.nasmusic.tv.ui.components.FocusableSurface(
                    onClick = { if (minutes < 300) minutes += 5 },
                    shape = FlatShape.sm
                ) {
                    Text(
                        text = "+",
                        color = NasMusicColors.TextPrimary,
                        fontSize = FontSize.title(),
                        modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s1)
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            // 快捷档：15 / 30
            Row(horizontalArrangement = Arrangement.spacedBy(FlatSpace.s2)) {
                listOf(15, 30).forEach { min ->
                    com.nasmusic.tv.ui.components.FocusableSurface(
                        onClick = {
                            minutes = min
                            onStart(min)
                        },
                        shape = FlatShape.sm
                    ) {
                        Text(
                            text = stringResource(R.string.np_sleep_timer_min, min),
                            color = NasMusicColors.TextPrimary,
                            fontSize = FontSize.body(),
                            modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            // 确认 / 取消定时
            Row(horizontalArrangement = Arrangement.spacedBy(FlatSpace.s2)) {
                com.nasmusic.tv.ui.components.FocusableSurface(
                    onClick = { onStart(minutes) },
                    shape = FlatShape.sm
                ) {
                    Text(
                        text = "OK",
                        color = NasMusicColors.Primary,
                        fontSize = FontSize.body(),
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2)
                    )
                }
                // 关闭定时（常驻，未运行时点击为 no-op 安全）
                com.nasmusic.tv.ui.components.FocusableSurface(
                    onClick = onCancel,
                    shape = FlatShape.sm
                ) {
                    Text(
                        text = stringResource(R.string.np_sleep_timer_cancel),
                        color = NasMusicColors.Warning,
                        fontSize = FontSize.body(),
                        modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2)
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
    /** 重新搜索歌词与封面（歌词来源下拉里的显式入口；v2.40.2 真机反馈） */
    onResearchLyrics: () -> Unit = {},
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
    /** v1.12 §4.3：收藏旁紧邻的下载图标（无回调时隐藏） */
    onDownloadCurrent: (() -> Unit)? = null,
) {
    var showMoreMenu by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showInfoPanel by remember { mutableStateOf(false) }
    // T3「歌词来源 ▾」下拉（4 源全列：当前主色、不可用置灰且不可聚焦）
    var showSourceMenu by remember { mutableStateOf(false) }
    // M6（第二轮）：该下拉是页内 Column 而非 Dialog，此前没有 BACK 守卫 ⇒ 返回键穿透到
    // MainActivity 分层，弹「退出播放」确认或直接切页。与 showInfoPanel/showMoreMenu 同款处理。
    // M8（复审）：沉浸模式下菜单不可见，不能再吃掉 BACK（首次返回应退出沉浸）。
    if (showSourceMenu && !isImmersiveMode) {
        RegisterDialogBackHandler { showSourceMenu = false }
    }
    LaunchedEffect(isImmersiveMode) {
        if (isImmersiveMode) showSourceMenu = false
    }

    val isRadio = currentSong?.networkSource?.isRadioSong() == true

    // ── 全屏沉浸式播放页（点击封面进入）──
    // 版式：上方封面按宽度 1:1 等比铺满、下沿虚化渐黑；下方纯黑歌词区；
    // 最底部一条细线显示播放进度（只显示、不做进度控制）。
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

    // v1.12 §4.4 竖屏播放页 = **单页**（对齐 prototype.html mode=port，取代 v2.36 的双页横滑）：
    //   ① 标题行：歌名 + 收藏 / 下载 / 更多        ② 封面 180（点击 = 写真唯一入口）
    //   ③ 艺术家（点击 = 搜索）                     ④ 信息行：ℹ / ↻ / 来源 / 音质
    //   hairline 分隔
    //   ⑤ T3：歌词来源 ▾（下拉 4 源）/ 逐字 / A+ / 定时（右对齐）
    //   ⑥ 歌词区（weight(1f) 吃满剩余高度）          ⑦ 进度条（紧贴底部五键栏上沿，tap/drag seek）
    // ⛔ T2 模式（频谱 / K 歌 / MTV）竖屏隐藏，由「⋯ 更多」兜底；
    //    播放控制走 AppRoot 渲染的底部五键栏 PortraitNowPlayingBar（本页不再画控制行）。
    Box(modifier = Modifier.fillMaxSize().background(NasMusicColors.Background)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = FlatSpace.s4),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // ① 标题行
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = FlatSpace.s1),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = currentSong?.title ?: stringResource(R.string.player_no_song_selected),
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.title(),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            currentSong?.title?.takeIf { it.isNotBlank() }?.let(onSearchSong)
                        },
                )
                if (onToggleFavorite != null && currentSong != null) {
                    FavoriteButton(isFavorite = isFavorite, onClick = onToggleFavorite)
                }
                if (currentSong != null && onDownloadCurrent != null) {
                    PortraitIconButton(
                        icon = Icons.Filled.Download,
                        contentDescription = stringResource(R.string.cd_action_download),
                        onClick = onDownloadCurrent,
                    )
                }
                PortraitIconButton(
                    icon = Icons.Filled.MoreHoriz,
                    contentDescription = stringResource(R.string.np_more),
                    onClick = { showMoreMenu = true },
                )
            }

            // ② 封面 180（点击 = 写真唯一入口）
            Spacer(modifier = Modifier.height(FlatSpace.s2))
            Box(
                modifier = Modifier
                    .size(180.dp)
                    .clip(FlatShape.md)
                    .background(NasMusicColors.SurfaceVariant),
            ) {
                key(currentSong?.id) {
                    CoverCarousel(
                        coverCandidates = coverCandidates,
                        isPlaying = isPlaying,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(onClick = onToggleImmersive)
                )
            }

            // ③ 艺术家（点击 = 搜索该艺术家）
            Spacer(modifier = Modifier.height(FlatSpace.s3))
            val artist = currentSong?.artist.orEmpty()
            Text(
                text = artist.ifBlank { "—" },
                color = NasMusicColors.TextPrimary,
                fontSize = FontSize.button(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable {
                    if (artist.isNotBlank()) onSearchArtist(artist)
                },
            )

            // ④ 信息行：ℹ / ↻ / 来源 / 音质（与 TV 同款数据源）
            Spacer(modifier = Modifier.height(FlatSpace.s2))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PortraitIconButton(
                    icon = Icons.Filled.Info,
                    contentDescription = stringResource(R.string.np_song_info_cd),
                    onClick = {
                        if (!showInfoPanel) onLoadTechnicalInfo()
                        showInfoPanel = !showInfoPanel
                    },
                )
                if (currentSong?.isNetworkSong == true && currentSong?.networkSource != "weather") {
                    PortraitIconButton(
                        icon = Icons.Filled.Refresh,
                        contentDescription = if (resolvingAgain) stringResource(R.string.np_resolving)
                                            else stringResource(R.string.np_resolve_again),
                        onClick = { if (!resolvingAgain) onReloadCurrentSong() },
                    )
                }
                if (currentSong != null) {
                    SourceBadge(
                        song = currentSong,
                        modifier = Modifier.padding(horizontal = FlatSpace.s1),
                    )
                }
                val autoLabel = stringResource(R.string.quality_badge_auto)
                val losslessLabel = stringResource(R.string.quality_badge_lossless)
                val qualityBadgeText = com.nasmusic.tv.ui.components.qualityBadgeLabel(
                    currentSong, qualityLabel, autoLabel, losslessLabel
                )
                if (qualityBadgeText != null) {
                    if (currentSong?.isNetworkSong == true) {
                        // 网络歌曲：可点击 → 音质选择面板
                        FocusableSurface(
                            onClick = { showQualityDialog = true },
                            shape = FlatShape.xs,
                            animationDurationMs = FlatMotion.QUICK,
                            contentColor = NasMusicColors.Primary,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = FlatSpace.s1, vertical = FlatSpace.s1),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MusicNote,
                                    contentDescription = null,
                                    tint = NasMusicColors.Primary,
                                    modifier = Modifier.size(FlatIconSize.small),
                                )
                                Spacer(modifier = Modifier.width(FlatSpace.s1))
                                Text(
                                    text = qualityBadgeText,
                                    color = NasMusicColors.Primary,
                                    fontSize = FontSize.caption(),
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                )
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = FlatSpace.s1, vertical = FlatSpace.s1),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = NasMusicColors.TextSecondary,
                                modifier = Modifier.size(FlatIconSize.small),
                            )
                            Spacer(modifier = Modifier.width(FlatSpace.s1))
                            Text(
                                text = qualityBadgeText,
                                color = NasMusicColors.TextSecondary,
                                fontSize = FontSize.caption(),
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            )
                        }
                    }
                }
            }

            // 分隔线（1px hairline）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = FlatSpace.s2)
                    .height(1.dp)
                    .background(NasMusicColors.Hairline)
            )

            // ⑤ T3 行：歌词来源 ▾ / 逐字 / A+ / 定时（右对齐）
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FlatSpace.s2),
                ) {
                    val currentSource = lyrics?.source
                    val sourceLabel = stringResource(
                        currentSource?.displayNameRes
                            ?: com.nasmusic.tv.data.model.LyricsSource.NETWORK.displayNameRes
                    )
                    SourceTag(
                        label = sourceLabel + " \u25BE",
                        available = true,
                        selected = true,
                        onClick = { showSourceMenu = !showSourceMenu },
                    )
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
                    val fontIdx = lyricsFontIndex(lyricsFontScale)
                    SourceTag(
                        label = listOf("A", "A+", "A++", "A+++")[fontIdx],
                        available = true,
                        selected = false,
                        onClick = {
                            onLyricsFontScaleChange(
                                LYRICS_FONT_SCALES[(fontIdx + 1) % LYRICS_FONT_SCALES.size]
                            )
                        },
                    )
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
                        onClick = { showSleepTimerDialog = true },
                    )
                }
            }

            // 歌词来源下拉：4 源全列（当前源主色；不可用源置灰 + 纯文本不可聚焦 ⇒ DPAD 跳过）
            if (showSourceMenu) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = FlatSpace.s1)
                        .clip(FlatShape.md)
                        .background(NasMusicColors.Surface)
                        .border(1.dp, NasMusicColors.Hairline, FlatShape.md)
                        .padding(FlatSpace.s1),
                ) {
                    val currentSource = lyrics?.source
                    LYRICS_SOURCE_CYCLE.forEach { source ->
                        val usable = when (source) {
                            com.nasmusic.tv.data.model.LyricsSource.EMBEDDED -> lyricsAvailability.hasBackend
                            com.nasmusic.tv.data.model.LyricsSource.CACHED -> lyricsAvailability.hasCached
                            else -> true
                        }
                        val isCurrent = source == currentSource
                        val label = stringResource(source.displayNameRes)
                        if (!usable) {
                            Text(
                                text = label,
                                color = NasMusicColors.TextSecondary.copy(alpha = 0.4f),
                                fontSize = FontSize.small(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
                            )
                        } else {
                            FocusableSurface(
                                onClick = {
                                    onSwitchLyricsSource(source)
                                    showSourceMenu = false
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = FlatShape.sm,
                                contentColor = if (isCurrent) NasMusicColors.Primary else NasMusicColors.TextPrimary,
                            ) {
                                Text(
                                    text = label,
                                    color = if (isCurrent) NasMusicColors.Primary else NasMusicColors.TextPrimary,
                                    fontSize = FontSize.small(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
                                )
                            }
                        }
                    }
                    // 显式入口：重新搜索歌词与封面（单 chip 下拉后「再点一次在线来源换候选」的替代）
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = FlatSpace.s1)
                            .height(1.dp)
                            .background(NasMusicColors.Hairline)
                    )
                    FocusableSurface(
                        onClick = {
                            showSourceMenu = false
                            onResearchLyrics()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = FlatShape.sm,
                        contentColor = NasMusicColors.TextPrimary,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                tint = NasMusicColors.TextPrimary,
                                modifier = Modifier.size(FlatIconSize.small),
                            )
                            Spacer(modifier = Modifier.width(FlatSpace.s2))
                            Text(
                                text = stringResource(R.string.lyrics_research_action),
                                color = NasMusicColors.TextPrimary,
                                fontSize = FontSize.small(),
                            )
                        }
                    }
                }
            }

            // ⑥ 歌词区：吃满剩余高度（竖屏最常见的 7 行完整可见）
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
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
                        // 手机竖屏：长按进入歌词跳转模式
                        longPressSeekEnabled = true,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = FlatSpace.s1, vertical = FlatSpace.s1),
                    )
                }
            }

            // ⑦ 进度条：紧贴底部五键栏上沿（内容区底部不再留 padding），tap / drag seek
            PortraitThinProgress(
                progressMs = progressMs,
                durationMs = durationMs,
                onSeek = onSeek,
                isLive = isRadio,
            )
        }

        // 歌曲信息底部弹层
        if (showInfoPanel) {
            PortraitInfoOverlay(
                currentSong = currentSong,
                technicalInfo = technicalInfo,
                onLoadTechnicalInfo = onLoadTechnicalInfo,
                onDismiss = { showInfoPanel = false },
            )
        }

        // ⋯ 更多菜单（低频入口兜底：队列 / 音质 / 定时 / 频谱 / K歌 / MTV）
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
        ) { info ->
            val resolution = rememberPhotoLyricsResolution(info)
            val colors = rememberAnimatedLyricColors(currentSong?.id, resolution.colors)
            val photoThemeRes = resolution.copy(colors = colors)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.4f)
                    .padding(start = FlatSpace.s4, end = FlatSpace.s4, bottom = FlatSpace.s6),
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
                    // 写真档歌词主题：与横屏同一解析口径。
                    PhotoLyricsTheme(
                        quality = currentPhoto?.quality ?: PhotoQuality.HIGH,
                        resolution = photoThemeRes,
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
                            scrimColor = resolution.scrimColor,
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

    val data = rememberImmersiveBackdropData(coverCandidates.firstOrNull())
    val portraitPalette = LocalNasPalette.current
    val resolution = remember(data.samples, portraitPalette) {
        LyricsColorResolver.resolveWithScrim(data.samples, portraitPalette, LyricsPageKind.IMMERSIVE)
    }
    val colors = rememberAnimatedLyricColors(currentSong?.id, resolution.colors)
    val theme = resolvedLyricsThemeData(LocalLyricsTheme.current, resolution.copy(colors = colors))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // 整页背景（与横屏同一块底：模糊封面 + 统一蒙层）
        com.nasmusic.tv.ui.components.ImmersiveCoverBackdrop(
            coverCandidates = coverCandidates,
            accent = data.accent,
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
                            .padding(start = FlatSpace.s5, end = FlatSpace.s5, bottom = FlatSpace.s3),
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
                    Box(modifier = Modifier.align(Alignment.TopStart).padding(FlatSpace.s1)) {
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
                    CompositionLocalProvider(LocalLyricsTheme provides theme) {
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
                            .padding(horizontal = FlatSpace.s3),
                        scrimColor = resolution.scrimColor,
                    )
                    }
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
        shape = FlatShape.sm,
        // P2-34：手机触摸没有焦点边框，按下高亮是唯一的"已响应"视觉反馈
        pressedContainerColor = NasMusicColors.Primary.copy(alpha = 0.35f),
        contentColor = NasMusicColors.TextPrimary,
        animationDurationMs = FlatMotion.QUICK,
        pressedScale = 0.94f,
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(text = label, color = LocalFocusableContentColor.current, fontSize = FontSize.subtitle())
        }
    }
}

/**
 * 竖屏进度条（FINAL-SPEC §4.4）：时间 + 细条，紧贴底部五键栏上沿；tap / drag seek。
 * 复用 [ProgressSection] 的 `compact` 档（时间字号 caption、轨道 2dp 纯色），
 * 名字保留给 `PortraitNowPlayingGateTest` 的源码门禁（"PortraitThinProgress("）。
 */
@Composable
private fun PortraitThinProgress(
    progressMs: androidx.compose.runtime.State<Long>,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    isLive: Boolean = false,
) {
    ProgressSection(
        progressMs = progressMs,
        durationMs = durationMs,
        onSeek = onSeek,
        modifier = Modifier.fillMaxWidth(),
        compact = true,
        isLive = isLive,
    )
}

/**
 * 竖屏图标按钮（标题行 / 信息行用）：56 Compose dp 热区（≈45.9 物理 dp ≥ 44），
 * 图标 24dp、`TextSecondary` 着色（v1.12 纯扁平：无底、无框、无缩放）。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PortraitIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    FocusableSurface(
        onClick = onClick,
        modifier = Modifier
            .size(PHONE_TOUCH_TARGET)
            .semantics { this.contentDescription = contentDescription },
        shape = FlatShape.pill,
        pressedContainerColor = NasMusicColors.Primary.copy(alpha = 0.30f),
        contentColor = NasMusicColors.TextSecondary,
        animationDurationMs = FlatMotion.QUICK,
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = LocalFocusableContentColor.current,
                modifier = Modifier.size(FlatIconSize.large),
            )
        }
    }
}


/**
 * v1.12 §4.3 T3：歌词来源下拉弹层（TV / 手机横屏用；竖屏走页内下拉）。
 * 4 源全列：当前来源主色、可用项可点（DPAD 可聚焦）、不可用项置灰且不可聚焦（DPAD 跳过）。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LyricsSourcePickerDialog(
    current: com.nasmusic.tv.data.model.LyricsSource?,
    lyricsAvailability: com.nasmusic.tv.data.model.LyricsAvailability,
    onPick: (com.nasmusic.tv.data.model.LyricsSource) -> Unit,
    onDismiss: () -> Unit,
    /** 下拉底部「重新搜索歌词与封面」入口（旧版再点「在线」来源的替代） */
    onResearch: () -> Unit = {},
) {
    RegisterDialogBackHandler(onDismiss)
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(min = 240.dp)
                .clip(FlatShape.md)
                .background(NasMusicColors.Surface)
                .border(1.dp, NasMusicColors.Hairline, FlatShape.md)
                .padding(FlatSpace.s2),
        ) {
            Text(
                text = stringResource(R.string.lyrics_source_title),
                color = NasMusicColors.TextSecondary,
                fontSize = FontSize.caption(),
                modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
            )
            LYRICS_SOURCE_CYCLE.forEach { source ->
                val usable = when (source) {
                    com.nasmusic.tv.data.model.LyricsSource.EMBEDDED -> lyricsAvailability.hasBackend
                    com.nasmusic.tv.data.model.LyricsSource.CACHED -> lyricsAvailability.hasCached
                    else -> true
                }
                val isCurrent = source == current
                val label = stringResource(source.displayNameRes)
                if (!usable) {
                    // 不可用：置灰纯文本（不参与焦点遍历）
                    Text(
                        text = label,
                        color = NasMusicColors.TextSecondary.copy(alpha = 0.4f),
                        fontSize = FontSize.body(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s3),
                    )
                } else {
                    FocusableSurface(
                        onClick = { onPick(source) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = FlatShape.sm,
                        contentColor = if (isCurrent) NasMusicColors.Primary else NasMusicColors.TextPrimary,
                    ) {
                        Text(
                            text = label,
                            color = if (isCurrent) NasMusicColors.Primary else NasMusicColors.TextPrimary,
                            fontSize = FontSize.body(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s3),
                        )
                    }
                }
            }
            // 显式入口：重新搜索歌词与封面（单 chip 下拉后「再点一次在线来源换候选」的替代）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = FlatSpace.s1)
                    .height(1.dp)
                    .background(NasMusicColors.Hairline)
            )
            FocusableSurface(
                onClick = { onResearch() },
                modifier = Modifier.fillMaxWidth(),
                shape = FlatShape.sm,
                contentColor = NasMusicColors.TextPrimary,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s3),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = NasMusicColors.TextPrimary,
                        modifier = Modifier.size(FlatIconSize.medium),
                    )
                    Spacer(modifier = Modifier.width(FlatSpace.s2))
                    Text(
                        text = stringResource(R.string.lyrics_research_action),
                        color = NasMusicColors.TextPrimary,
                        fontSize = FontSize.body(),
                    )
                }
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
                .clip(RoundedCornerShape(topStart = FlatSpace.s4, topEnd = FlatSpace.s4))
                .background(NasMusicColors.Surface)
                .verticalScroll(rememberScrollState())
                .padding(FlatSpace.s4),
        ) {
            SongInfoPanel(
                song = currentSong,
                technicalInfo = technicalInfo,
                onDismiss = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                onLoadTechnicalInfo = onLoadTechnicalInfo,
            )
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
                .clip(RoundedCornerShape(topStart = FlatSpace.s4, topEnd = FlatSpace.s4))
                .background(NasMusicColors.Surface)
                .padding(vertical = FlatSpace.s3),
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
        shape = FlatShape.none,
        animationDurationMs = FlatMotion.QUICK,
        contentColor = NasMusicColors.TextPrimary,
    ) {
        Text(
            text = label,
            color = LocalFocusableContentColor.current,
            fontSize = FontSize.body(),
            modifier = Modifier.fillMaxWidth().padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s4),
        )
    }
}


/**
 * 竖屏播放底栏（FINAL-SPEC §4.4 / §6.6）：队列快切 / 上一首 / 播放 / 下一首 / 循环，五键等距。
 * 高度 64dp；主播放键用主色图标 + 3dp 焦点环，无实底（v1.12 纯扁平）。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PortraitNowPlayingBar(
    /** 队列半圆快选拨盘（不再跳队列页） */
    onQuickSelect: () -> Unit,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onMode: () -> Unit,
    isPlaying: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(64.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PortraitBarButton(
            icon = Icons.Filled.QueueMusic,
            contentDescription = stringResource(R.string.qp_button_label),
            onClick = onQuickSelect,
        )
        PortraitBarButton(
            icon = Icons.Filled.SkipPrevious,
            contentDescription = stringResource(R.string.playback_previous),
            onClick = onPrev,
        )
        // 播 / 停图标跟随播放态（此前恒定 PlayArrow，播放中也显示播放三角）
        PortraitBarButton(
            icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = if (isPlaying) stringResource(R.string.miniplayer_cd_pause)
                                else stringResource(R.string.player_play),
            onClick = onPlayPause,
            primary = true,
            sizeDp = 48,
        )
        PortraitBarButton(
            icon = Icons.Filled.SkipNext,
            contentDescription = stringResource(R.string.miniplayer_cd_next),
            onClick = onNext,
        )
        PortraitBarButton(
            icon = Icons.Filled.Repeat,
            contentDescription = stringResource(R.string.notif_play_mode),
            onClick = onMode,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PortraitBarButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    primary: Boolean = false,
    sizeDp: Int = 46,
) {
    FocusableSurface(
        onClick = onClick,
        modifier = Modifier.size(sizeDp.dp),
        shape = FlatShape.pill,
        contentColor = if (primary) NasMusicColors.Primary else NasMusicColors.TextSecondary,
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = LocalFocusableContentColor.current,
                modifier = Modifier.size(if (primary) 26.dp else 22.dp),
            )
        }
    }
}
