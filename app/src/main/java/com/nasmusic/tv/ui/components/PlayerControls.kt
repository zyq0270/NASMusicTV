package com.nasmusic.tv.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import com.nasmusic.tv.R

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nasmusic.tv.data.model.PlayMode
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.NasMusicBrushes
import com.nasmusic.tv.ui.theme.NasMusicColors
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.util.TimeUtils
import kotlinx.coroutines.launch
import com.nasmusic.tv.ui.theme.FlatShape
import com.nasmusic.tv.ui.theme.FlatMotion
import com.nasmusic.tv.ui.theme.FlatIconSize

// ─── Progress Section (standalone) ────────────────────────────────────────────

/**
 * 独立进度条组件，包含进度轨道、滑块和时间标签。
 * 用于 NowPlayingScreen 底部全宽显示，也可复用至其他页面。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ProgressSection(
    /**
     * M26：进度收 `State<Long>` —— 每秒 tick 只重组本小节（时长文本 / 进度填充），
     * ⛔ 不要改回裸 `Long`：那会让整张播放页跟着每秒重组。
     */
    progressMs: androidx.compose.runtime.State<Long>,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    onProgressFocusChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    isLive: Boolean = false
) {
    var progressBarSize by remember { mutableStateOf(IntSize.Zero) }
    var isProgressFocused by remember { mutableStateOf(false) }
    val progressSpacer = if (compact) 8.dp else 16.dp
    val timeFont = if (compact) FontSize.caption() else FontSize.small()
    val timeFontFocused = if (compact) FontSize.small() else FontSize.body()
    val progressFocusRequester = remember { FocusRequester() }

    // 手势处理器读取最新值（progressMs 每秒更新，不能作为 pointerInput key 否则手势每秒重启）
    // progressMs 本身就是 State（稳定引用）⇒ 闭包里直接读 `.value` 即可取最新进度，
    // 不需要再套 rememberUpdatedState。
    val latestDurationMs by rememberUpdatedState(durationMs)
    val latestIsLive by rememberUpdatedState(isLive)
    val latestOnSeek by rememberUpdatedState(onSeek)
    // 2026-11-22：tap 与 drag 分处两个 pointerInput 节点，理论上快速轻扫可能同时触发。
    // 用标志做互斥：drag 消费手势后置位，tap 回调读到即跳过，避免一次手势两次 onSeek。
    var dragConsumedGesture by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (isLive) "\u25CF " + stringResource(R.string.network_radio_live)
                   else TimeUtils.formatDuration(progressMs.value),
            color = if (isLive) NasMusicColors.Primary
                    else if (isProgressFocused) NasMusicColors.TextPrimary else NasMusicColors.TextSecondary,
            fontSize = if (isProgressFocused) timeFontFocused else timeFont
        )
        Spacer(modifier = Modifier.width(progressSpacer))
// 进度条（外层 Row 处理 weight 缩放，内层 Box 渲染）
        Row(
            modifier = Modifier
                .weight(1f)
                .height(36.dp)
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(progressFocusRequester)
                .focusable()
                .onFocusChanged {
                    isProgressFocused = it.isFocused
                    onProgressFocusChanged(it.isFocused)
                }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                        when (event.key) {
                            Key.DirectionUp, Key.DirectionDown -> {
                                isProgressFocused = false
                                false
                            }
                            Key.DirectionLeft, Key.DirectionRight -> {
                                if (durationMs > 0 && !isLive) {
                                    isProgressFocused = true
                                    val delta = if (event.key == Key.DirectionLeft) -15000L else 15000L
                                    val newPosition = (progressMs.value + delta).coerceIn(0, durationMs)
                                    onSeek(newPosition)
                                }
                                true
                            }
                            Key.DirectionCenter, Key.Enter -> {
                                isProgressFocused = true
                                false
                            }
                            else -> {
                                isProgressFocused = true
                                false
                            }
                        }
                    } else false
                }
                .pointerInput(Unit) {
                    // key 用 Unit：progressMs 每秒更新，作为 key 会导致手势每秒重启（手机触摸拖动失效）
                    // 2026-09-25 审查修复（#14）：不得把 latest* 委托的当前值冻结进局部 val ——
                    // pointerInput(Unit) 终身只执行一次，首组合时 durationMs=0 会让手势 seek 永久失效。
                    // 必须在手势回调内直接读委托（动态取最新值）。
                    detectTapGestures { offset ->
                        if (dragConsumedGesture) {
                            dragConsumedGesture = false
                            return@detectTapGestures
                        }
                        val duration = latestDurationMs
                        val live = latestIsLive
                        if (duration > 0 && !live) {
                            val seekTo = (offset.x / size.width * duration).toLong().coerceIn(0, duration)
                            latestOnSeek(seekTo)
                        }
                    }
                }
                // 手机触摸：拖动 seek（直播态禁用）
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            dragConsumedGesture = true
                            val duration = latestDurationMs
                            if (duration > 0 && !latestIsLive) {
                                latestOnSeek((offset.x / size.width * duration).toLong().coerceIn(0, duration))
                            }
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val duration = latestDurationMs
                            if (duration > 0 && !latestIsLive) {
                                latestOnSeek((change.position.x / size.width * duration).toLong().coerceIn(0, duration))
                            }
                        },
                        // G1-02：拖动已 consume，tap 回调不会触发，标志必须在这里复位；
                        // 否则它会永久停在 true，把拖动后的第一次点击吞掉（要点两次才能定位）。
                        onDragEnd = { dragConsumedGesture = false },
                        onDragCancel = { dragConsumedGesture = false }
                    )
                }
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { progressBarSize = it }
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // 直播态：进度填充置 0、不显示圆球
                val progress = if (isLive) 0f
                               else if (durationMs > 0) progressMs.value.toFloat() / durationMs else 0f
                // FINAL-SPEC §3.7 / §4.3：轨道 4dp（聚焦 6dp）、轨道 `hairline`、已播 `primary`；
                // 圆球（12dp 主色）只在聚焦时出现，常态无圆球（原型 `.bar.focusable:focus .ball`）。
                val trackHeight = if (isProgressFocused) 6.dp else 4.dp
                val ballDiameter = 12.dp

                // 背景轨道
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(trackHeight)
                        .align(Alignment.CenterStart)
                        .clip(FlatShape.pill)
                        .background(NasMusicColors.Hairline)
                )
                // 进度填充
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .height(trackHeight)
                        .align(Alignment.CenterStart)
                        .clip(FlatShape.pill)
                        .background(NasMusicColors.Primary)
                )
                // 滑块圆球（仅聚焦出现；直播态不显示）
                if (isProgressFocused && !isLive) {
                    Box(
                        modifier = Modifier
                            .offset {
                                val trackW = progressBarSize.width.toFloat()
                                val ballR = ballDiameter.toPx() / 2f
                                val pos = trackW * progress.coerceIn(0f, 1f)
                                IntOffset(
                                    x = (pos - ballR).roundToInt()
                                        .coerceIn(0, (trackW - ballDiameter.toPx()).toInt().coerceAtLeast(0)),
                                    y = ((progressBarSize.height - ballDiameter.toPx()) / 2f).roundToInt()
                                )
                            }
                            .size(ballDiameter)
                            .clip(CircleShape)
                            .background(NasMusicColors.Primary)
                    )
                }
            }
        }
        }
        }
        Spacer(modifier = Modifier.width(progressSpacer))
        Text(
            text = if (isLive) "\u25CF LIVE" else TimeUtils.formatDuration(durationMs),
            color = if (isProgressFocused) NasMusicColors.TextPrimary else NasMusicColors.TextSecondary,
            fontSize = if (isProgressFocused) timeFontFocused else timeFont
        )
    }
}

// ─── Control Buttons Row (standalone) ────────────────────────────────────────

/**
 * 独立播放控制按钮行：上一首、播放/暂停、下一首、播放模式。
 * 供 NowPlayingScreen 在封面下方使用，也可在其他页面复用。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ControlButtonsRow(
    isPlaying: Boolean,
    playMode: PlayMode,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayMode: () -> Unit,
    showVocalButton: Boolean = false,
    onEnterKaraoke: () -> Unit = {},
    showVisualizerButton: Boolean = false,
    onEnterVisualizer: () -> Unit = {},
    showMvButton: Boolean = false,
    mvAvailable: Boolean = false,
    onEnterMv: () -> Unit = {},
    /** 队列快速切歌按钮（最左，带默认值避免改动全部调用点） */
    showQuickSwitchButton: Boolean = false,
    onOpenQuickSwitch: () -> Unit = {},
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    playPauseFocusRequester: FocusRequester? = null
) {
    // v2.35.0 手机端修复：按钮行改为**可横向滚动**。
    //
    // 背景：本行在 NowPlayingScreen 里被放在固定 `width(380.dp)` 的 Column 内。
    // compact 模式下已有 上一首/播放/下一首/播放模式/频谱/K歌/MTV 共 7 个控件，
    // 新增「音质」后总宽超出 380dp —— 且原实现无横向滚动，超出的按钮直接被裁掉，
    // 用户看不到音质入口（"NowPlaying 没有音质按钮"）。
    // 滚动后所有按钮均可横向滑动到达；TV 端按钮数少，通常无需滚动，行为不变。
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 按钮间距 14dp（原型 `.t1{gap:14px}`）
        val btnGap = 14.dp
        if (showQuickSwitchButton) {
            IconButton(onClick = onOpenQuickSwitch, compact = compact, icon = {
                Icon(imageVector = Icons.Filled.QueueMusic, contentDescription = "Queue",
                    tint = NasMusicColors.TextSecondary,
                    modifier = Modifier.size(FlatIconSize.medium))
            })
            Spacer(modifier = Modifier.width(btnGap))
        }
        IconButton(onClick = onPrevious, compact = compact, icon = {
            Icon(imageVector = Icons.Filled.SkipPrevious, contentDescription = "Previous",
                tint = NasMusicColors.TextSecondary,
                modifier = Modifier.size(FlatIconSize.large))
        })
        Spacer(modifier = Modifier.width(btnGap))
        IconButton(onClick = onPlayPause, primary = true, compact = compact,
            focusRequester = playPauseFocusRequester, icon = {
            Icon(imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = "Play/Pause",
                // 主播放键：主色图标（FINAL-SPEC §4.3），由 FocusableSurface 注入 contentColor
                modifier = Modifier.size(FlatIconSize.large + 4.dp))
        })
        Spacer(modifier = Modifier.width(btnGap))
        IconButton(onClick = onNext, compact = compact, icon = {
            Icon(imageVector = Icons.Filled.SkipNext, contentDescription = "Next",
                tint = NasMusicColors.TextSecondary,
                modifier = Modifier.size(FlatIconSize.large))
        })
        Spacer(modifier = Modifier.width(btnGap))
        IconButton(onClick = onTogglePlayMode, compact = compact, icon = {
            val icon = when (playMode) {
                PlayMode.SHUFFLE -> Icons.Filled.Shuffle
                PlayMode.REPEAT_ONE -> Icons.Filled.RepeatOne
                else -> Icons.Filled.Repeat
            }
            Icon(imageVector = icon, contentDescription = stringResource(playMode.displayNameRes),
                tint = NasMusicColors.TextSecondary,
                modifier = Modifier.size(FlatIconSize.medium))
        })
        // 频谱（全屏可视化舞台）入口按钮 —— 位于播放模式与 K 歌之间
        if (showVisualizerButton) {
            Spacer(modifier = Modifier.width(btnGap))
            VocalToggleButton(
                label = stringResource(R.string.player_visualizer_short),
                onClick = onEnterVisualizer,
                compact = compact,
                // 两字标签需与「K歌」同宽（52dp），否则 compact 下被截断
                width = if (compact) 52.dp else null
            )
        }
        // K 歌入口按钮
        if (showVocalButton) {
            Spacer(modifier = Modifier.width(btnGap))
            VocalToggleButton(
                label = stringResource(R.string.player_karaoke),
                onClick = onEnterKaraoke,
                compact = compact,
                width = if (compact) 52.dp else null
            )
        }
        // MTV 入口按钮（有 MV 时可点击，无 MV 时半透明禁用）
        if (showMvButton) {            Spacer(modifier = Modifier.width(btnGap))
            VocalToggleButton(
                label = "MTV",
                onClick = { if (mvAvailable) onEnterMv() },
                compact = compact,
                dimmed = !mvAvailable,
                // MTV 三个字母需更宽才能单行显示；同时收紧保证整行落进 380dp
                width = if (compact) 64.dp else 100.dp
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun IconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    compact: Boolean = false,
    focusRequester: FocusRequester? = null,
    icon: @Composable () -> Unit
) {
    // FINAL-SPEC §4.3 T1：主播放键 56dp、其余 44dp；**全部纯扁平**——无实底、无发光边框，
    // 主播放键主色图标 + 焦点环，其余图标 textSecondary（原型 `.t1 .play/.ib` + `.purebtns`）。
    val buttonSize = if (primary) 56.dp else 44.dp
    FocusableSurface(
        onClick = onClick,
        modifier = modifier
            .size(buttonSize)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        shape = CircleShape,
        animationDurationMs = FlatMotion.STANDARD,
        contentColor = if (primary) NasMusicColors.Primary else NasMusicColors.TextSecondary,
        pressedContainerColor = NasMusicColors.SurfaceVariant,
        pressedContentColor = NasMusicColors.TextPrimary,
        pressedScale = 0.90f,
        focusBorderColor = NasMusicColors.FocusRing
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            icon()
        }
    }
}
