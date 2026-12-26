package com.nasmusic.tv.ui.components.song

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nasmusic.tv.R
import com.nasmusic.tv.backend.download.DownloadGate
import com.nasmusic.tv.backend.download.model.DownloadState
import com.nasmusic.tv.backend.download.model.isDownloadableSong
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.sourceType
import com.nasmusic.tv.ui.components.ConfirmDialog
import com.nasmusic.tv.ui.components.common.CoverImage
import com.nasmusic.tv.ui.components.common.SourceBadge
import com.nasmusic.tv.ui.components.flatFocusBar
import com.nasmusic.tv.ui.components.focusRing
import com.nasmusic.tv.ui.components.portraitTouchTarget
import com.nasmusic.tv.ui.components.shouldShowFocusVisuals
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.LocalUiMode
import com.nasmusic.tv.ui.theme.NasMusicColors
import com.nasmusic.tv.ui.theme.UiMode
import com.nasmusic.tv.util.AudioPlaybackSupport
import com.nasmusic.tv.util.TimeUtils
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.nasmusic.tv.ui.theme.FlatIconSize
import com.nasmusic.tv.ui.theme.FlatShape
import com.nasmusic.tv.ui.theme.FlatSpace
import com.nasmusic.tv.ui.theme.FlatMotion

/**
 * 歌曲行布局模式
 */
enum class SongRowMode {
    /** 水平行：封面 + 文字 + 操作，用于列表 */
    MODE_ROW,
    /** 紧凑行：无封面，仅文字，用于队列 */
    MODE_COMPACT
}

/**
 * 导入歌单歌曲的 URL 直链状态（docs/archive/playlist-import-feature-plan.md §4.5.2）。
 * 仅 MODE_ROW 在来源标签位渲染；非导入场景保持 NONE（不渲染）。
 */
/** 竖屏歌曲行：封面尺寸。比 TV 的 92dp 小，把宽度让给歌名 / 艺术家 */
private val PORTRAIT_SONG_COVER_SIZE = 64.dp

/** 竖屏歌曲行：第一行高度（封面 64dp + 上下各 12dp 内边距） */
private val PORTRAIT_SONG_ROW_LINE1_HEIGHT = 88.dp

enum class UrlStatus {
    /** 非导入歌曲 / 无 URL 直链 */
    NONE,
    /** 已捕获 URL 直链，待后台可达性测试（导入完成瞬间的短暂状态） */
    PENDING,
    /** 不可达（24h 判定窗口内，见 AppPreferences.songReachability） */
    UNREACHABLE,
}

/**
 * 统一歌曲行组件
 *
 * 替代 HomeScreen.HomeSongCard 等重复实现。
 * 支持两种布局模式（行 / 紧凑），通过参数控制显示内容。
 *
 * @param song 歌曲数据
 * @param onClick 点击回调（播放歌曲）
 * @param mode 布局模式
 * @param index 列表序号（从 0 开始，显示为 index+1）。null 时显示播放图标
 * @param isFavorited 是否已收藏
 * @param onToggleFavorite 收藏切换回调（null 时不显示收藏按钮）
 * @param isInQueue 是否在播放队列中
 * @param onToggleQueue 队列切换回调（null 时不显示队列按钮）
 * @param onAddToPlaylist 添加到歌单回调（null 时不显示按钮）
 * @param onDelete 删除回调（null 时不显示按钮）。仅用于"可删除"上下文
 *                   （如歌单内移除歌曲），搜索/发现/曲库页不应传入
 * @param downloadState 下载状态（null 默认 None，不显示下载按钮）
 * @param onDownload 下载/删除下载回调（null 时不显示下载按钮）
 * @param onDeleteDownload 删除已下载文件回调（null 时 Completed 状态点击不响应）
 * @param focusRequester 焦点请求器
 * @param isStub 是否导入歌单的裸条目（id 以 imported_ 开头；true 时来源标签显示「待补全」）
 * @param urlStatus URL 直链可达性状态（§4.5.2；UNREACHABLE 时优先显示「URL 失效」）
 * @param possiblyUnplayable 该曲在艺人全量列表里带 `privilege.st != 0`（**仅打标、不隐藏**，Q1 的 b）。
 *                   默认 false；普通搜索分支与端点兜底分支**没有这个字段**，必须保持 false（§2 C.1）——
 *                   "没角标"不等于"能播"，UI 侧统一以缺省即不显示处理。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun UnifiedSongRow(
    song: Song,
    onClick: () -> Unit,
    mode: SongRowMode = SongRowMode.MODE_ROW,
    index: Int? = null,
    isFavorited: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    isInQueue: Boolean = false,
    onToggleQueue: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    downloadState: DownloadState = DownloadState.None,
    onDownload: (() -> Unit)? = null,
    onDeleteDownload: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    isStub: Boolean = false,
    urlStatus: UrlStatus = UrlStatus.NONE,
    possiblyUnplayable: Boolean = false,
    modifier: Modifier = Modifier,
    actionRowBelowTitle: Boolean = false
) {
    when (mode) {
        SongRowMode.MODE_ROW -> SongRowModeRow(
            song = song,
            onClick = onClick,
            index = index,
            isFavorited = isFavorited,
            onToggleFavorite = onToggleFavorite,
            isInQueue = isInQueue,
            onToggleQueue = onToggleQueue,
            onAddToPlaylist = onAddToPlaylist,
            onDelete = onDelete,
            downloadState = downloadState,
            onDownload = onDownload,
            onDeleteDownload = onDeleteDownload,
            focusRequester = focusRequester,
            isStub = isStub,
            urlStatus = urlStatus,
            possiblyUnplayable = possiblyUnplayable,
            modifier = modifier,
            actionRowBelowTitle = actionRowBelowTitle
        )
        SongRowMode.MODE_COMPACT -> SongRowModeCompact(
            song = song,
            onClick = onClick,
            index = index,
            focusRequester = focusRequester
        )
    }
}

/**
 * MODE_ROW：水平行布局（封面 + 文字 + 操作按钮）
 * 与现有 LibraryScreen.SongRow 样式一致
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SongRowModeRow(
    song: Song,
    onClick: () -> Unit,
    index: Int?,
    isFavorited: Boolean,
    onToggleFavorite: (() -> Unit)?,
    isInQueue: Boolean,
    onToggleQueue: (() -> Unit)?,
    onAddToPlaylist: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    downloadState: DownloadState,
    onDownload: (() -> Unit)?,
    onDeleteDownload: (() -> Unit)?,
    focusRequester: FocusRequester?,
    isStub: Boolean = false,
    urlStatus: UrlStatus = UrlStatus.NONE,
    possiblyUnplayable: Boolean = false,
    modifier: Modifier = Modifier,
    actionRowBelowTitle: Boolean = false
) {
    var isRowFocused by remember { mutableStateOf(false) }

    // P0-12: 未下载过的可下载歌曲 fallback 到 Idle 而非 None，使下载按钮可见
    val effectiveDownloadState = if (downloadState is DownloadState.None && isDownloadableSong(song)) {
        DownloadState.Idle
    } else {
        downloadState
    }

    // P1-16: Completed 状态点击弹出删除确认而非死按钮
    var showDeleteConfirm by remember { mutableStateOf(false) }

    // v2.36.0 竖屏体验修复：焦点视觉只在**用按键导航**的设备上生效。
    // 手机触摸会让 `clickable`/`focusable` 节点获得焦点且**焦点粘住** → 行背景永久高亮 +
    // 永久放大 2%。与 FocusableSurface 的同款处理保持一致。
    // ⚠️ 判据走 `shouldShowFocusVisuals()`（无触摸屏 / 电视 feature / 已用过方向键）。
    val tvDevice = shouldShowFocusVisuals()
    val isPortraitPhone = LocalUiMode.current == UiMode.PhonePortrait
    val activeFocus = isRowFocused && tvDevice

    // v2.36.0 竖屏体验修复：时长与操作按钮要**单独一行**，不能挤占歌名/艺术家的宽度。
    // 抽成局部 composable 由两个布局分支共用：
    // - 非竖屏（TV / 手机横屏）：仍作为行内右侧第二列，与改动前逐字等价
    // - 竖屏：放到第一行下方的独立操作行
    val actionButtons: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 下载按钮（None 不渲染；Idle ⬇ 下载 / Queued ⋯ / Downloading ⇣ / Completed ✓ 删除 / Failed ✕ 重试）
            val gatedOut = !DownloadGate.enabled &&
                (effectiveDownloadState is DownloadState.Idle || effectiveDownloadState is DownloadState.Failed)
            if (onDownload != null && effectiveDownloadState !is DownloadState.None && !gatedOut) {
                val button: Triple<ImageVector, Color, Boolean>? = when (effectiveDownloadState) {
                    DownloadState.Idle -> Triple(Icons.Filled.Download, NasMusicColors.TextPrimary, true)
                    DownloadState.Queued -> Triple(Icons.Filled.HourglassEmpty, NasMusicColors.TextSecondary, false)
                    is DownloadState.Downloading -> Triple(Icons.Filled.Download, NasMusicColors.Primary, false)
                    // Completed 可点击 → 弹出「删除已下载文件」二次确认（§8.7.1）
                    is DownloadState.Completed -> Triple(Icons.Filled.Check, NasMusicColors.Success, true)
                    is DownloadState.Failed -> Triple(Icons.Filled.Close, NasMusicColors.Warning, true)
                    DownloadState.None -> null
                }
                if (button != null) {
                    RowActionButton(
                        icon = button.first,
                        contentDescription = stringResource(
                            when (effectiveDownloadState) {
                                DownloadState.Idle -> R.string.cd_action_download
                                DownloadState.Queued -> R.string.cd_action_download_queued
                                is DownloadState.Downloading -> R.string.cd_action_downloading
                                is DownloadState.Completed -> R.string.cd_action_remove_download
                                is DownloadState.Failed -> R.string.list_retry
                                DownloadState.None -> R.string.cd_action_download
                            }
                        ),
                        color = button.second,
                        onClick = {
                            if (effectiveDownloadState is DownloadState.Completed && onDeleteDownload != null) {
                                showDeleteConfirm = true
                            } else {
                                onDownload.invoke()
                            }
                        },
                        enabled = button.third
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                }
            }
            if (onToggleFavorite != null) {
                RowActionButton(
                    icon = if (isFavorited) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = stringResource(
                        if (isFavorited) R.string.cd_action_unfavorite else R.string.cd_action_favorite
                    ),
                    color = if (isFavorited) NasMusicColors.Warning else NasMusicColors.TextPrimary,
                    onClick = onToggleFavorite
                )
            }
            if (onToggleQueue != null) {
                Spacer(modifier = Modifier.width(10.dp))
                RowActionButton(
                    icon = if (isInQueue) Icons.Filled.Check else Icons.AutoMirrored.Filled.PlaylistAdd,
                    contentDescription = stringResource(
                        if (isInQueue) R.string.cd_action_queue_added else R.string.cd_action_queue_add
                    ),
                    color = if (isInQueue) NasMusicColors.Primary else NasMusicColors.TextPrimary,
                    onClick = onToggleQueue
                )
            }
            if (onAddToPlaylist != null) {
                Spacer(modifier = Modifier.width(10.dp))
                RowActionButton(
                    icon = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.cd_action_add_to_playlist),
                    color = NasMusicColors.TextPrimary,
                    onClick = onAddToPlaylist
                )
            }
            if (onDelete != null) {
                Spacer(modifier = Modifier.width(10.dp))
                RowActionButton(
                    icon = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.cd_action_delete),
                    color = NasMusicColors.Warning,
                    onClick = onDelete
                )
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(FlatShape.xs)
            .background(Color.Transparent)
            .onFocusChanged { state -> isRowFocused = state.hasFocus }
            // v1.12 纯扁平：行默认透明；焦点只加 3dp 环 + 左侧 3dp 指示条（不缩放、不填底）
            .flatFocusBar(visible = activeFocus, color = NasMusicColors.FocusRing)
            // 焦点环挂在链尾 ⇒ 画在背景与文字之上（见 FocusIndicator.kt 的绘制顺序约定）
            .focusRing(
                shape = FlatShape.xs,
                color = NasMusicColors.FocusRing,
                visible = activeFocus,
            )
    ) {
        // v2.36.0 竖屏体验修复：外层用 Column 承载「第二行（时长 + 操作按钮）」。
        // 非竖屏下 Column 只有原 Row 一个子项 → 渲染结果与改动前逐字等价（B1）。
        Column(modifier = Modifier.fillMaxWidth()) {
        // 2026-12-26：格式能力表（[AudioPlaybackSupport] 是唯一真值源）——
        // 列表上就把「确定放不了」的格式标出来（APE / WMA / AIFF…），
        // 不让用户点到之后才发现；点播拦截由 PlayerViewModel 统一做。
        val formatUnsupported = remember(
            song.id, song.path, song.streamUrl, song.isLocalSong, song.storageType, song.networkSource
        ) { AudioPlaybackSupport.isUnsupported(song) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    // 竖屏用 `heightIn(min)` 而非固定高度：字号调节（-8 ~ +8 sp）放大后
                    // 「歌名 + 艺术家」两行可能超过 88dp，固定高度会把文字裁掉。
                    // 非竖屏仍走固定 120dp —— 与改动前逐字等价（B1）。
                    if (isPortraitPhone) Modifier.heightIn(min = PORTRAIT_SONG_ROW_LINE1_HEIGHT)
                    else Modifier.height(120.dp)
                )
                .padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s3),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 左侧：封面 + 序号/图标 + 文字（可点击播放）
            Row(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (focusRequester != null) Modifier.focusRequester(focusRequester)
                        else Modifier
                    )
                    .focusable()
                    .clickable { onClick() },
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 封面缩略图：已下载 → 内嵌封面（提取到缓存）→ 旁路 .jpg → 后端 URL
                // 本地歌曲（下载后以 LOCAL 源出现）：downloadKey 不匹配但 song.path 有效
                // 2026-09-25 审查修复（#14）：封面提取此前在组合期直接执行且无缓存 ——
                // 每次重组都重新读文件头/查盘（负结果连 EmbeddedCoverExtractor 的 LRU 都不进），
                // 并每行每次重组打 3 条 debug 日志。改为 remember 按 (song.id, downloadState,
                // coverUrl) 缓存，重组零 IO；负结果由 extractor 侧 missCache 兜底。
                val rowContext = androidx.compose.ui.platform.LocalContext.current
                // M09：⛔ 提取内嵌封面是**同步读盘 + 写缓存文件**，不能留在组合期主线程 ——
                // 列表首次渲染时每行都会走一遍，TV 上快速滚动会成片掉帧。
                // 组合期只给不碰盘的兜底值，真正的提取下放到 LaunchedEffect + IO。
                var effectiveCoverUrl by remember(song.id, downloadState, song.coverUrl) {
                    mutableStateOf(song.coverUrl)
                }
                LaunchedEffect(song.id, downloadState, song.coverUrl) {
                    effectiveCoverUrl = withContext(kotlinx.coroutines.Dispatchers.IO) {
                        when {
                            downloadState is DownloadState.Completed -> {
                                val embedded = com.nasmusic.tv.backend.local.EmbeddedCoverExtractor.extractCoverUri(
                                    downloadState.path, rowContext.cacheDir, rowContext
                                )
                                when {
                                    embedded != null -> embedded
                                    !downloadState.coverPath.isNullOrBlank() &&
                                        java.io.File(downloadState.coverPath).exists() ->
                                        "file://${downloadState.coverPath}"
                                    else -> song.coverUrl
                                }
                            }
                            song.isLocalSong && !song.path.isNullOrBlank() -> {
                                com.nasmusic.tv.backend.local.EmbeddedCoverExtractor.extractCoverUri(
                                    song.path, rowContext.cacheDir, rowContext
                                ) ?: song.coverUrl
                            }
                            else -> song.coverUrl
                        }
                    }
                }
                CoverImage(
                    coverUrl = effectiveCoverUrl,
                    contentDescription = song.title,
                    size = if (isPortraitPhone) PORTRAIT_SONG_COVER_SIZE else 92.dp,
                    cornerRadius = 4.dp
                )
                Spacer(modifier = Modifier.width(14.dp))

                // 序号或播放图标
                if (index != null) {
                        Text(
                        text = String.format("%02d", index + 1),
                        color = NasMusicColors.TextSecondary,
                        fontSize = FontSize.button(),
                        modifier = Modifier.width(36.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                } else {
                        Box(
                            modifier = Modifier.width(36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = stringResource(R.string.cd_action_play),
                                tint = NasMusicColors.Primary,
                                modifier = Modifier.size(FlatIconSize.medium)
                            )
                        }
                }
                Spacer(modifier = Modifier.width(12.dp))

                // 歌曲信息 + 来源标签
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = song.title,
                            color = NasMusicColors.TextPrimary,
                            fontSize = FontSize.button(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        // 来源标签：URL 失效（红）> 待补全（橙）> 其余走「来源徽标 + 版权存疑图标（灰）」。
                        // ⚠️ 角标只打标不过滤（Q1 b）；行仍可点播，失败走 Task 5/6/7 的替换链。
                        when {
                            urlStatus == UrlStatus.UNREACHABLE -> Text(
                                text = stringResource(com.nasmusic.tv.R.string.playlist_url_invalid),
                                color = NasMusicColors.Warning,
                                fontSize = FontSize.small()
                            )
                            isStub -> Text(
                                text = stringResource(com.nasmusic.tv.R.string.playlist_stub_badge),
                                color = NasMusicColors.Primary,
                                fontSize = FontSize.small()
                            )
                            // 「版权存疑」角标是**追加**在来源徽标之后的，不再顶替它
                            // （原先互斥的 when 让 artist 全量展开的行丢了「网络」标签）。
                            // 顺序有意为之：来源徽标在前 —— Row 里非 weight 的子项按序测量，
                            // 窄屏挤爆时先被压扁的是后面的角标，来源标签始终完整可见。
                            // ⚠️ owner 决策：角标改为**纯图标**（℗ 上画一道斜杠，不带任何文字）。
                            // 图标不会说话、也就没法像文案那样带不确定语气，所以角标仍挂
                            // `song_row_unplayable_badge`（「版权存疑」/「Rights unclear」）作读屏名 ——
                            // 图标在视觉上比文案更确定，那句带保留的文案是唯一的兜底。
                            // ⛔ `privilege.st` 只是**发行参考**，实测这类行可播率仅 15.0%(3/20)
                            // （docs/archive/network-artist-full-discography-plan.md T2），
                            // ⛔ 不得改写成「不可播 / 播不了 / 无版权」这类已证实的断言。
                            else -> {
                                SourceBadge(song = song)
                                if (possiblyUnplayable) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    CopyrightSuspectMark()
                                }
                            }
                        }
                        // 格式不支持角标：**确定放不了**才显示（UNKNOWN 一律不标——NAS 可能服务端转码）。
                        // 位置放在来源徽标 / 版权存疑之后、码率徽标之前，窄屏时先被压缩的是它。
                        if (formatUnsupported) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.song_row_format_unsupported),
                                color = NasMusicColors.Warning,
                                fontSize = FontSize.small()
                            )
                        }
                        // v2.35.0 多码率（§5.2.3）：已下载歌曲显示**实际落盘档位**徽标。
                        // 同曲多档并存时（无损 FLAC / 极高 320 / 标准 128 各一行），
                        // 靠它区分，否则用户会误以为重复下载了同一首歌。
                        // 优先取 downloadState 的档位；网络歌曲未下载但已解析过则回退 resolvedQuality。
                        val badgeQuality = when (effectiveDownloadState) {
                            is DownloadState.Completed -> effectiveDownloadState.quality
                            else -> song.resolvedQuality
                        }
                        if (badgeQuality != com.nasmusic.tv.backend.network.QualityTiers.AUTO) {
                            Spacer(modifier = Modifier.width(8.dp))
                            com.nasmusic.tv.ui.components.QualityBadge(quality = badgeQuality)
                        }
                    }
                        Text(
                        text = song.artist.ifBlank { "-" },
                        color = NasMusicColors.TextSecondary,
                        fontSize = FontSize.button(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                // 非竖屏且未启用下方操作行：时长仍在行内右侧；竖屏 / 启用下方操作行见下方独立操作行
                if (!isPortraitPhone && !actionRowBelowTitle) {
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = TimeUtils.formatDuration(song.durationMs),
                        color = NasMusicColors.TextSecondary,
                        fontSize = FontSize.button()
                    )
                }
            }

            // 非竖屏且未启用下方操作行：操作按钮仍在行内右侧
            if (!isPortraitPhone && !actionRowBelowTitle) {
                actionButtons()
            }
        }

        if (isPortraitPhone || actionRowBelowTitle) {
            // 第二行：时长 + 操作按钮（独立一行，不再挤占歌名 / 艺术家的宽度；竖屏或启用下方操作行时渲染）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = FlatSpace.s4, end = FlatSpace.s4, bottom = FlatSpace.s3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = TimeUtils.formatDuration(song.durationMs),
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.button()
                )
                Spacer(modifier = Modifier.weight(1f))
                actionButtons()
            }
        }
        }   // Column（竖屏 / 启用下方操作行时的两行布局外层容器）
    }

    // P1-16: Completed 状态点击弹出删除确认
    if (showDeleteConfirm) {
        Dialog(
            onDismissRequest = { showDeleteConfirm = false },
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false
            )
        ) {
            ConfirmDialog(
title = stringResource(R.string.download_delete_title),
                message = stringResource(R.string.download_delete_message, song.title),
                destructive = true,
                onConfirm = {
                    onDeleteDownload?.invoke()
                    showDeleteConfirm = false
                },
                onDismiss = { showDeleteConfirm = false }
            )
        }
    }
}

/**
 * 「版权存疑」角标：℗（录音制品版权符号）上加一道斜杠，**纯图标、不带任何文字**。
 *
 * ⛔ 为什么不直接 `Text("℗")`：U+2117 不在所有系统字体里。minSdk 22 的老电视
 * （如创维 5.1）缺字会渲染成豆腐块 □ —— 比原来的文案更糟，而且**只在别人设备上**暴露。
 * 所以圆环、P 的竖干与碗、斜杠一律用 `drawBehind` 画矢量，不依赖任何字形覆盖。
 * ⛔ 斜杠是真画的 45° 斜线：`TextDecoration.LineThrough` 画的是横线，不是这里要的。
 *
 * ⚠️ 图标不会说话，也没法像「版权存疑」那样带不确定语气，故仍挂
 * `R.string.song_row_unplayable_badge` 作读屏名（`clearAndSetSemantics`）。
 */
@Composable
private fun CopyrightSuspectMark(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.song_row_unplayable_badge)
    val density = LocalDensity.current
    // 图标随 caption 档走，与同一行的来源徽标 / QualityBadge 同一字号体系；
    // sp→dp 走 LocalDensity（含 fontScale），用户在设置里调大字体时图标跟着缩放。
    val markSize = with(density) { FontSize.caption().toDp() }
    // Stroke 提到组合期缓存：滚动时每帧新建 Stroke 纯属浪费（这一行会随列表反复重绘）。
    val markStroke = remember(markSize) {
        Stroke(width = with(density) { (markSize * 0.08f).toPx() })
    }
    val slashStroke = remember(markSize) {
        Stroke(width = with(density) { (markSize * 0.11f).toPx() })
    }
    // drawBehind 是纯绘制上下文：颜色必须先在组合期读出
    val markInk = NasMusicColors.TextSecondary
    val markBackground = NasMusicColors.SurfaceVariant
    Box(
        modifier = modifier
            .size(markSize + 6.dp)
            .drawBehind {
                val g = markSize.toPx()          // 图标本体边长（药丸四周各留 3.dp）
                val cx = size.width / 2f
                val cy = size.height / 2f
                val ink = markInk
                val stemX = cx - g * 0.13f
                val ringR = g / 2f - markStroke.width / 2f
                // ① 药丸底：照 VisualizerStage 的 drawBehind 圆角底写法，
                //    避开 RoundedCornerShape.clip 在 Android 5.1 的 hwui Region 段错误。
                drawRoundRect(
                    color = markBackground,
                    cornerRadius = CornerRadius(4.dp.toPx())
                )
                // ② ℗ 的圆环
                drawCircle(
                    color = ink,
                    radius = ringR,
                    center = Offset(cx, cy),
                    style = markStroke
                )
                // ③ P 的碗：右半椭圆。椭圆圆心 x 对齐竖干 ⇒ 弧的两端正好落在竖干上下端。
                val bowlTop = cy - g * 0.20f
                val bowlHalfW = g * 0.26f
                drawArc(
                    color = ink,
                    startAngle = -90f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(stemX - bowlHalfW, bowlTop),
                    size = Size(bowlHalfW * 2f, g * 0.26f),
                    style = markStroke
                )
                // ④ P 的竖干（下端比碗长出一截，形成 P 的下伸段）
                drawLine(
                    color = ink,
                    start = Offset(stemX, bowlTop),
                    end = Offset(stemX, cy + g * 0.30f),
                    strokeWidth = markStroke.width,
                    cap = StrokeCap.Round
                )
                // ⑤ 斜杠：过圆心的 45° 斜线
                drawLine(
                    color = ink,
                    start = Offset(cx - ringR * 0.68f, cy + ringR * 0.68f),
                    end = Offset(cx + ringR * 0.68f, cy - ringR * 0.68f),
                    strokeWidth = slashStroke.width,
                    cap = StrokeCap.Round
                )
            }
            .clearAndSetSemantics { contentDescription = label }
    )
}

/**
 * 行内操作小按钮（收藏 / 队列 / 歌单）— Box + focusable + clickable，
 * 触屏与遥控器（D-Pad）均可操作，带焦点放大反馈与触控目标尺寸。
 */
@Composable
private fun RowActionButton(
    text: String? = null,
    icon: ImageVector? = null,
    contentDescription: String? = null,
    color: Color,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    // v2.36.0：焦点视觉（高亮底 / 焦点环 / 1.15 缩放）只在**用按键导航**的设备上生效 ——
    // 手机触摸会让 `focusable()`/`clickable` 节点获得焦点且焦点粘住，
    // 否则点过一次的按钮会**永久放大 15% 并永久高亮**（与 FocusableSurface 同款处理）。
    // ⚠️ 判据走 `shouldShowFocusVisuals()`（无触摸屏 / 电视 feature / 已用过方向键），
    // 不再单靠 `hasSystemFeature` 嗅探 —— 嗅探在非认证电视盒子上为 false，
    // 会把焦点环整项关掉（真机反馈「遥控器导航看不到焦点」）。
    val showFocusVisuals = shouldShowFocusVisuals()
    var isFocused by remember { mutableStateOf(false) }

    val shape = FlatShape.sm
    Box(
        modifier = Modifier
            // 48 / 42 dp 在竖屏分别只有 39.4 / 34.4 物理 dp ❌ → §2.7 换算抬到 56dp
            .widthIn(min = portraitTouchTarget(48.dp))
            .heightIn(min = portraitTouchTarget(42.dp))
            .background(Color.Transparent, shape)
            .onFocusChanged { state -> isFocused = state.hasFocus && showFocusVisuals }
            .focusable(enabled = enabled)
            .clickable(enabled = enabled) { onClick() }
            // 焦点环挂在链尾 ⇒ 画在背景与文字之上（与 FocusableSurface 同款契约）
            .focusRing(
                shape = shape,
                color = NasMusicColors.FocusRing,
                visible = isFocused,
            )
            .padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s3),
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) color else color.copy(alpha = 0.4f),
                modifier = Modifier.size(FlatIconSize.medium)
            )
        } else {
            Text(
                text = text.orEmpty(),
                fontSize = FontSize.subtitle(),
                color = if (enabled) color else color.copy(alpha = 0.4f)
            )
        }
    }
}

/**
 * MODE_COMPACT：紧凑行（无封面，仅文字 + 序号）
 * 用于播放队列等空间紧张的场景
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SongRowModeCompact(
    song: Song,
    onClick: () -> Unit,
    index: Int?,
    focusRequester: FocusRequester?
) {
    var isFocused by remember { mutableStateOf(false) }
    // 审查 M15：焦点视觉只在按键导航设备上生效（触摸点按后不残留焦点环/指示条）
    val showFocusVisuals = shouldShowFocusVisuals()
    val focusVisual = isFocused && showFocusVisuals

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FlatShape.xs)
            .background(Color.Transparent)
            .onFocusChanged { state -> isFocused = state.hasFocus }
            .flatFocusBar(visible = focusVisual, color = NasMusicColors.FocusRing)
            .focusRing(
                shape = FlatShape.xs,
                color = NasMusicColors.FocusRing,
                visible = focusVisual,
            )
            .then(
                if (focusRequester != null) Modifier.focusRequester(focusRequester)
                else Modifier
            )
            // C28：本行是 MODE_COMPACT 的**唯一根节点**，必须自己可聚焦、可点击。
            // 旧实现只有 focusRing + onFocusChanged —— 这两者在不可聚焦的节点上都是死代码
            // （onFocusChanged 永远不会收到焦点事件），于是 PlaylistManagementScreen 的
            // 「移除」按钮在 TV 遥控器与手机触摸下都点不动，onClick 形参完全没接线。
            .focusable()
            .clickable { onClick() },
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 序号
            if (index != null) {
                    Text(
                    text = "${index + 1}.",
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.body(),
                    modifier = Modifier.width(30.dp)
                )
            }
            // 歌曲信息
            Column(modifier = Modifier.weight(1f)) {
                    Text(
                    text = song.title,
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.button(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = song.artist.ifBlank { "-" },
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.small(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            // 时长
            Text(
                text = TimeUtils.formatDuration(song.durationMs),
                color = NasMusicColors.TextSecondary,
                fontSize = FontSize.small()
            )
        }
    }
}
