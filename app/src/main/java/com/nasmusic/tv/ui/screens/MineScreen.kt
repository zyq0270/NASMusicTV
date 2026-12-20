package com.nasmusic.tv.ui.screens

import com.nasmusic.tv.ui.theme.FontSize

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nasmusic.tv.R
import com.nasmusic.tv.backend.download.model.DownloadState
import com.nasmusic.tv.backend.download.model.downloadKey
import com.nasmusic.tv.backend.playlist.PlaylistParsers
import com.nasmusic.tv.data.model.BackupMessage
import com.nasmusic.tv.data.model.LocalPlaylist
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.UiState
import com.nasmusic.tv.data.prefs.AppPreferences
import com.nasmusic.tv.ui.components.ConfirmDialog
import com.nasmusic.tv.ui.components.FocusableSurface
import com.nasmusic.tv.ui.components.shouldShowFocusVisuals
import com.nasmusic.tv.ui.components.flatFocusBar
import com.nasmusic.tv.ui.components.flatSelectedUnderline
import com.nasmusic.tv.ui.components.focusRing
import com.nasmusic.tv.ui.components.LocalFocusableContentColor
import com.nasmusic.tv.ui.components.TransientMessageBar
import com.nasmusic.tv.ui.components.common.ActionBar
import com.nasmusic.tv.ui.components.song.SongRowMode
import com.nasmusic.tv.ui.components.song.UnifiedSongRow
import com.nasmusic.tv.ui.components.song.UrlStatus
import com.nasmusic.tv.ui.theme.LocalPhoneCompact
import com.nasmusic.tv.ui.theme.LocalUiMode
import com.nasmusic.tv.ui.theme.pagePadding
import com.nasmusic.tv.ui.theme.UiMode
import com.nasmusic.tv.ui.theme.NasMusicColors
import com.nasmusic.tv.ui.viewmodel.EnrichProgress
import kotlinx.coroutines.launch
import com.nasmusic.tv.backend.download.model.completedPathIndex
import com.nasmusic.tv.backend.download.model.stateOfSong
import com.nasmusic.tv.ui.theme.FlatIconSize
import com.nasmusic.tv.ui.theme.FlatShape
import com.nasmusic.tv.ui.theme.FlatSpace
import com.nasmusic.tv.ui.theme.FlatMotion

/**
 * 「我的」页 3 tab（FINAL-SPEC §4.5 / §6.6 / E74）。
 */
enum class MineTab { FAVORITES, PLAYLISTS, DOWNLOADS }

/**
 * 我的页面 — 双栏布局
 *
 * 左栏「收藏」：合并本地收藏（favoriteSongs）与网络收藏（networkFavoriteSongs），
 *             按 id 去重，支持播放 / 取消收藏 / 加入队列 / 加入歌单。
 * 右栏「本地歌单」：管理 DataStore 持久化的本地歌单（创建 / 播放 / 重命名 / 删除 /
 *              移除歌曲），歌单可展开查看歌曲列表。
 *
 * 说明：本地歌单可容纳 NAS 歌曲与网络歌曲混合；播放由外层按 isNetworkSong 路由。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun MineScreen(
    // 左栏：收藏数据
    favoriteSongsState: UiState<List<Song>>,
    networkFavoriteSongs: List<Song>,
    // 右栏：本地歌单数据
    localPlaylists: List<LocalPlaylist>,
    // 通用
    queueSongIds: Set<String>,
    onPlaySong: (Song) -> Unit,
    onPlayAll: (List<Song>) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    onToggleQueue: (Song) -> Unit,
    /** 批量加入队列：只增不删。行内 ☰/✓ 仍走 onToggleQueue（单曲切换语义）。 */
    onAddSongsToQueue: (List<Song>) -> Unit = {},
    onCreatePlaylist: (String) -> Unit,
    /** 打开 NAS 服务端歌单管理页（本地歌单与服务端歌单是两个独立数据源）。 */
    onOpenServerPlaylists: () -> Unit,
    onRenamePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onPlayPlaylist: (LocalPlaylist) -> Unit,
    onRemoveSongFromPlaylist: (String, String) -> Unit,
    onAddSongToPlaylist: (String, Song) -> Unit,
    // 功能入口（v1.12：队列/网盘/设置入口已收口到全局顶栏/底部导航/设置页）
    /** v1.12：歌单 tab 工具行「管理歌单」入口（跳 PlaylistManagement） */
    onOpenPlaylistManagement: () -> Unit = {},
    /** v1.12：下载 tab 数据源（DownloadRepository.getCompleted()） */
    downloadedSongs: List<Song> = emptyList(),
    /** 选择本地歌单推送到当前 NAS；后端无能力时宿主不传并给出原因。 */
    onPushLocalPlaylists: (() -> Unit)? = null,
    pushUnavailableReason: String? = null,
    // 歌曲下载状态
    downloadStates: Map<String, DownloadState> = emptyMap(),
    onDownloadSong: (Song) -> Unit = {},
    onDeleteDownloadSong: ((Song) -> Unit)? = null,
    // 歌单导入（阶段5，docs/archive/playlist-import-feature-plan.md §4.5/§5.3）
    songReachability: Map<String, AppPreferences.ReachabilityEntry> = emptyMap(),
    enrichProgress: EnrichProgress? = null,
    onEnrichPlaylist: (String) -> Unit = {},
    // 补全/导入结果消息（此前仅设置页消费，「我的」页点补全后无任何完成反馈）
    playlistImportMessage: BackupMessage? = null,
    onConsumePlaylistImportMessage: (() -> Unit)? = null
) {
    // 收藏合并（本地 + 网络，按 id 去重）
    val favoriteSongsList = favoriteSongsState.dataOrNull() ?: emptyList()
    val mergedFavorites = remember(favoriteSongsList, networkFavoriteSongs) {
        val map = LinkedHashMap<String, Song>()
        favoriteSongsList.forEach { map[it.id] = it }
        networkFavoriteSongs.forEach { map[it.id] = it }
        map.values.toList()
    }

    // 加入歌单弹窗目标歌曲
    var pickerSong by remember { mutableStateOf<Song?>(null) }
    // 歌单展开状态（null = 全部收起）
    var expandedPlaylistId by remember { mutableStateOf<String?>(null) }
    // 新建歌单输入弹窗
    var showCreateDialog by remember { mutableStateOf(false) }
    // 重命名目标歌单
    var renameTarget by remember { mutableStateOf<LocalPlaylist?>(null) }
    // 2026-09-25 审查修复（#4）：删除整个歌单此前误用「移除」文案且无确认，一键直接执行不可撤销。
    // 现改为「删除歌单」文案 + ConfirmDialog 二次确认。
    var deleteTarget by remember { mutableStateOf<LocalPlaylist?>(null) }
    // v1.12：3 tab（收藏 / 歌单 / 下载）
    var activeTab by remember { mutableStateOf(MineTab.FAVORITES) }

    // v1.12：标题「我的」+ 3 tab（收藏 / 歌单 / 下载）；头部不再渲染队列/设置/网盘快捷入口
    Column(
        modifier = Modifier.fillMaxSize().padding(pagePadding(uniform = true))
    ) {
        Text(
            text = stringResource(R.string.nav_mine),
            color = NasMusicColors.TextPrimary,
            fontSize = FontSize.display(),
            modifier = Modifier.padding(bottom = FlatSpace.s2)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FlatSpace.s3),
        ) {
            MineTabButton(
                label = stringResource(R.string.mine_favorites),
                count = mergedFavorites.size,
                selected = activeTab == MineTab.FAVORITES,
                onClick = { activeTab = MineTab.FAVORITES },
            )
            MineTabButton(
                label = stringResource(R.string.mine_tab_playlists),
                count = localPlaylists.size,
                selected = activeTab == MineTab.PLAYLISTS,
                onClick = { activeTab = MineTab.PLAYLISTS },
            )
            MineTabButton(
                label = stringResource(R.string.mine_tab_downloads),
                count = downloadedSongs.size,
                selected = activeTab == MineTab.DOWNLOADS,
                onClick = { activeTab = MineTab.DOWNLOADS },
            )
        }
        // tab 行底部 1px hairline（原型 .tabs）
        Spacer(modifier = Modifier.fillMaxWidth().height(1.dp).background(NasMusicColors.Hairline))
        Spacer(modifier = Modifier.height(FlatSpace.s3))
        // 补全/导入结果瞬态提示（4s 自动消费，与设置页同口径）
        val importMsg = playlistImportMessage
        if (importMsg != null) {
            LaunchedEffect(importMsg) {
                kotlinx.coroutines.delay(4000)
                onConsumePlaylistImportMessage?.invoke()
            }
            TransientMessageBar(
                importMsg.text,
                if (importMsg.isError) NasMusicColors.Danger.copy(alpha = 0.9f) else NasMusicColors.Surface,
            )
            Spacer(modifier = Modifier.height(FlatSpace.s2))
        }
        when (activeTab) {
            MineTab.FAVORITES -> FavoritesTabContent(
                songs = mergedFavorites,
                queueSongIds = queueSongIds,
                onPlayAll = onPlayAll,
                onAddSongsToQueue = onAddSongsToQueue,
                onPlaySong = onPlaySong,
                onToggleFavorite = onToggleFavorite,
                onToggleQueue = onToggleQueue,
                onAddToPlaylist = { pickerSong = it },
                downloadStates = downloadStates,
                onDownloadSong = onDownloadSong,
                onDeleteDownloadSong = onDeleteDownloadSong,
                modifier = Modifier.fillMaxSize(),
            )
            MineTab.PLAYLISTS -> PlaylistsTabContent(
                playlists = localPlaylists,
                expandedPlaylistId = expandedPlaylistId,
                queueSongIds = queueSongIds,
                onToggleExpand = { id ->
                    expandedPlaylistId = if (expandedPlaylistId == id) null else id
                },
                onPlayPlaylist = onPlayPlaylist,
                onRename = { renameTarget = it },
                onDelete = { id -> deleteTarget = localPlaylists.firstOrNull { pl -> pl.id == id } },
                onPlaySong = onPlaySong,
                onToggleQueue = onToggleQueue,
                onRemoveSong = { playlistId, song -> onRemoveSongFromPlaylist(playlistId, song.id) },
                onAddSongToPlaylist = { pickerSong = it },
                onCreateClick = { showCreateDialog = true },
                onOpenPlaylistManagement = onOpenPlaylistManagement,
                onPushLocalPlaylists = onPushLocalPlaylists,
                pushUnavailableReason = pushUnavailableReason,
                downloadStates = downloadStates,
                onDownloadSong = onDownloadSong,
                onDeleteDownloadSong = onDeleteDownloadSong,
                songReachability = songReachability,
                enrichProgress = enrichProgress,
                onEnrichPlaylist = onEnrichPlaylist,
                modifier = Modifier.fillMaxSize(),
            )
            MineTab.DOWNLOADS -> DownloadsTabContent(
                songs = downloadedSongs,
                favoriteIds = mergedFavorites.map { it.id }.toSet(),
                queueSongIds = queueSongIds,
                onPlayAll = onPlayAll,
                onAddSongsToQueue = onAddSongsToQueue,
                onPlaySong = onPlaySong,
                onToggleFavorite = onToggleFavorite,
                onToggleQueue = onToggleQueue,
                onAddToPlaylist = { pickerSong = it },
                downloadStates = downloadStates,
                onDownloadSong = onDownloadSong,
                onDeleteDownloadSong = onDeleteDownloadSong,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    // ===== 新建歌单输入弹窗 =====
    if (showCreateDialog) {
        TextInputDialog(
            title = stringResource(R.string.mine_create_playlist),
            hint = stringResource(R.string.mine_playlist_name_hint),
            initialValue = "",
            onConfirm = { name ->
                if (name.isNotBlank()) {
                    onCreatePlaylist(name)
                }
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
        )
    }

    // ===== 重命名歌单输入弹窗 =====
    renameTarget?.let { playlist ->
        TextInputDialog(
            title = stringResource(R.string.mine_rename_playlist_title),
            hint = stringResource(R.string.mine_playlist_name_hint),
            initialValue = playlist.name,
            onConfirm = { name ->
                if (name.isNotBlank()) {
                    onRenamePlaylist(playlist.id, name)
                }
                renameTarget = null
            },
            onDismiss = { renameTarget = null }
        )
    }

    // ===== 删除歌单确认弹窗（2026-09-25 审查修复 #4） =====
    deleteTarget?.let { playlist ->
        // ⚠️ `ConfirmDialog` 只是遮罩 Box，必须套真 `Dialog`；否则它会作为一块
        //    全屏遮罩插进本屏的 Column 里（显示在页面最下方）——与日志页同款缺陷。
        Dialog(
            onDismissRequest = { deleteTarget = null },
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
            ),
        ) {
            ConfirmDialog(
                title = stringResource(R.string.mine_delete_playlist),
                message = stringResource(R.string.mine_delete_playlist_confirm, playlist.name),
                confirmLabel = stringResource(R.string.mine_delete_playlist),
                onConfirm = {
                    onDeletePlaylist(playlist.id)
                    deleteTarget = null
                },
                onDismiss = { deleteTarget = null },
                destructive = true
            )
        }
    }

    // ===== 加入歌单选择弹窗 =====
    pickerSong?.let { song ->
        PlaylistPickerDialog(
            playlists = localPlaylists,
            onPick = { playlist ->
                onAddSongToPlaylist(playlist.id, song)
                pickerSong = null
            },
            onCreate = { name ->
                if (name.isNotBlank()) {
                    onCreatePlaylist(name)
                }
            },
            onDismiss = { pickerSong = null }
        )
    }
}

/** 「我的」tab 按钮（纯扁平：选中主色文字 + 计数）。 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MineTabButton(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FocusableSurface(
        onClick = onClick,
        modifier = Modifier.flatSelectedUnderline(selected, NasMusicColors.Primary),
        shape = FlatShape.sm,
        contentColor = if (selected) NasMusicColors.Primary else NasMusicColors.TextSecondary,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = if (selected) NasMusicColors.Primary else NasMusicColors.TextPrimary,
                fontSize = FontSize.button(),
            )
            Spacer(modifier = Modifier.width(FlatSpace.s1))
            Text(
                text = count.toString(),
                color = NasMusicColors.TextSecondary,
                fontSize = FontSize.small(),
            )
        }
    }
}

/** 收藏 tab：工具行（收藏 N 首 + 播放全部 主色）+ 歌曲行。 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FavoritesTabContent(
    songs: List<Song>,
    queueSongIds: Set<String>,
    onPlayAll: (List<Song>) -> Unit,
    onAddSongsToQueue: (List<Song>) -> Unit = {},
    onPlaySong: (Song) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    onToggleQueue: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    downloadStates: Map<String, DownloadState>,
    onDownloadSong: (Song) -> Unit,
    onDeleteDownloadSong: ((Song) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    // M3（2026-12-20 审查）：路径兜底索引只建一次，行内查询 O(1)
    val downloadPathIndex = remember(downloadStates) { downloadStates.completedPathIndex() }
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = FlatSpace.s2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.mine_favorites_count, songs.size),
                color = NasMusicColors.TextSecondary,
                fontSize = FontSize.small(),
                modifier = Modifier.weight(1f),
            )
            if (songs.isNotEmpty()) {
                FocusableSurface(
                    onClick = { onPlayAll(songs) },
                    shape = FlatShape.sm,
                    contentColor = NasMusicColors.Primary,
                ) {
                    Text(
                        text = stringResource(R.string.common_play_all),
                        color = NasMusicColors.Primary,
                        fontSize = FontSize.button(),
                        modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
                    )
                }
                Spacer(modifier = Modifier.width(FlatSpace.s2))
                FocusableSurface(
                    onClick = { onAddSongsToQueue(songs) },
                    shape = FlatShape.sm,
                    contentColor = NasMusicColors.TextPrimary,
                ) {
                    Text(
                        text = stringResource(R.string.discover_add_queue),
                        color = NasMusicColors.TextPrimary,
                        fontSize = FontSize.button(),
                        modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
                    )
                }
            }
        }
        if (songs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.mine_favorites_empty),
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.button(),
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(FlatSpace.s2),
            ) {
                itemsIndexed(songs, key = { index, song -> "fav_${index}_${song.id}" }) { _, song ->
                    UnifiedSongRow(
                        song = song,
                        mode = SongRowMode.MODE_ROW,
                        onClick = { onPlaySong(song) },
                        isFavorited = true,
                        onToggleFavorite = { onToggleFavorite(song) },
                        isInQueue = song.id in queueSongIds,
                        onToggleQueue = { onToggleQueue(song) },
                        onAddToPlaylist = { onAddToPlaylist(song) },
                        downloadState = downloadStates.stateOfSong(song, downloadPathIndex),
                        onDownload = { onDownloadSong(song) },
                        onDeleteDownload = onDeleteDownloadSong?.let { cb -> { cb(song) } },
                        actionRowBelowTitle = true,
                    )
                }
            }
        }
    }
}

/** 下载 tab：工具行（下载 N 首 + 播放全部）+ 已下载歌曲行。 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DownloadsTabContent(
    songs: List<Song>,
    favoriteIds: Set<String>,
    queueSongIds: Set<String>,
    onPlayAll: (List<Song>) -> Unit,
    onAddSongsToQueue: (List<Song>) -> Unit = {},
    onPlaySong: (Song) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    onToggleQueue: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    downloadStates: Map<String, DownloadState>,
    onDownloadSong: (Song) -> Unit,
    onDeleteDownloadSong: ((Song) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    // M3（2026-12-20 审查）：路径兜底索引只建一次，行内查询 O(1)
    val downloadPathIndex = remember(downloadStates) { downloadStates.completedPathIndex() }
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = FlatSpace.s2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.mine_downloads_count, songs.size),
                color = NasMusicColors.TextSecondary,
                fontSize = FontSize.small(),
                modifier = Modifier.weight(1f),
            )
            if (songs.isNotEmpty()) {
                FocusableSurface(
                    onClick = { onPlayAll(songs) },
                    shape = FlatShape.sm,
                    contentColor = NasMusicColors.Primary,
                ) {
                    Text(
                        text = stringResource(R.string.common_play_all),
                        color = NasMusicColors.Primary,
                        fontSize = FontSize.button(),
                        modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
                    )
                }
            }
        }
        if (songs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.mine_downloads_empty),
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.button(),
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(FlatSpace.s2),
            ) {
                itemsIndexed(songs, key = { index, song -> "dl_tab_${index}_${song.id}" }) { _, song ->
                    UnifiedSongRow(
                        song = song,
                        mode = SongRowMode.MODE_ROW,
                        onClick = { onPlaySong(song) },
                        isFavorited = song.id in favoriteIds,
                        onToggleFavorite = { onToggleFavorite(song) },
                        isInQueue = song.id in queueSongIds,
                        onToggleQueue = { onToggleQueue(song) },
                        onAddToPlaylist = { onAddToPlaylist(song) },
                        downloadState = downloadStates.stateOfSong(song, downloadPathIndex),
                        onDownload = { onDownloadSong(song) },
                        onDeleteDownload = onDeleteDownloadSong?.let { cb -> { cb(song) } },
                        actionRowBelowTitle = true,
                    )
                }
            }
        }
    }
}

/** 歌单 tab：工具行（歌单 N 个 + 管理歌单）+ 歌单卡列表（可展开歌曲）。 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlaylistsTabContent(
    playlists: List<LocalPlaylist>,
    expandedPlaylistId: String?,
    queueSongIds: Set<String>,
    onToggleExpand: (String) -> Unit,
    onPlayPlaylist: (LocalPlaylist) -> Unit,
    onRename: (LocalPlaylist) -> Unit,
    onDelete: (String) -> Unit,
    onPlaySong: (Song) -> Unit,
    onToggleQueue: (Song) -> Unit,
    onRemoveSong: (String, Song) -> Unit,
    onAddSongToPlaylist: (Song) -> Unit,
    onCreateClick: () -> Unit,
    onOpenPlaylistManagement: () -> Unit,
    onPushLocalPlaylists: (() -> Unit)? = null,
    pushUnavailableReason: String? = null,
    downloadStates: Map<String, DownloadState> = emptyMap(),
    onDownloadSong: (Song) -> Unit = {},
    onDeleteDownloadSong: ((Song) -> Unit)? = null,
    songReachability: Map<String, AppPreferences.ReachabilityEntry> = emptyMap(),
    enrichProgress: EnrichProgress? = null,
    onEnrichPlaylist: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // M3（2026-12-20 审查）：路径兜底索引只建一次，行内查询 O(1)
    val downloadPathIndex = remember(downloadStates) { downloadStates.completedPathIndex() }
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = FlatSpace.s2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.mine_playlists_count, playlists.size),
                color = NasMusicColors.TextSecondary,
                fontSize = FontSize.small(),
                modifier = Modifier.weight(1f),
            )
            // 审查 H7：恢复「推送到 NAS」入口（扁平化重写时丢失；设置页同一入口也恒禁用）。
            if (onPushLocalPlaylists != null) {
                FocusableSurface(
                    onClick = onPushLocalPlaylists,
                    shape = FlatShape.sm,
                    contentColor = NasMusicColors.Primary,
                ) {
                    Text(
                        text = stringResource(R.string.playlist_sync_push_to_nas),
                        color = NasMusicColors.Primary,
                        fontSize = FontSize.button(),
                        modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
                    )
                }
                Spacer(modifier = Modifier.width(FlatSpace.s2))
            } else if (!pushUnavailableReason.isNullOrBlank()) {
                Text(
                    text = pushUnavailableReason,
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.small(),
                    modifier = Modifier.padding(end = FlatSpace.s2),
                )
            }
            FocusableSurface(
                onClick = onOpenPlaylistManagement,
                shape = FlatShape.sm,
                contentColor = NasMusicColors.Primary,
            ) {
                Text(
                    text = stringResource(R.string.mine_manage_playlists),
                    color = NasMusicColors.Primary,
                    fontSize = FontSize.button(),
                    modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
                )
            }
            Spacer(modifier = Modifier.width(FlatSpace.s2))
            FocusableSurface(
                onClick = onCreateClick,
                shape = FlatShape.sm,
                contentColor = NasMusicColors.TextPrimary,
            ) {
                Text(
                    text = stringResource(R.string.mine_create_playlist),
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.button(),
                    modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
                )
            }
        }
        if (playlists.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.mine_playlists_empty),
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.button(),
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(FlatSpace.s2),
            ) {
                playlists.forEach { playlist ->
                    item(key = "tab_pl_${playlist.id}") {
                        val stats = importStatsOf(playlist, songReachability)
                        PlaylistCard(
                            playlist = playlist,
                            expanded = expandedPlaylistId == playlist.id,
                            onToggleExpand = { onToggleExpand(playlist.id) },
                            onPlay = { onPlayPlaylist(playlist) },
                            onRename = { onRename(playlist) },
                            onDelete = { onDelete(playlist.id) },
                            stubCount = stats.stubCount,
                            unreachableCount = stats.unreachableCount,
                            enrichProgress = enrichProgress,
                            onEnrich = { onEnrichPlaylist(playlist.id) },
                        )
                    }
                    if (expandedPlaylistId == playlist.id) {
                        if (playlist.songs.isEmpty()) {
                            item(key = "tab_pl_empty_${playlist.id}") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = FlatSpace.s4),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(R.string.mine_playlists_empty),
                                        color = NasMusicColors.TextSecondary,
                                        fontSize = FontSize.body(),
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(playlist.songs, key = { index, song -> "pl_song_${playlist.id}_${index}_${song.id}" }) { _, song ->
                                UnifiedSongRow(
                                    song = song,
                                    mode = SongRowMode.MODE_ROW,
                                    onClick = { onPlaySong(song) },
                                    isStub = song.isImportedStub(),
                                    urlStatus = urlStatusOf(song, songReachability),
                                    isInQueue = song.id in queueSongIds,
                                    onToggleQueue = { onToggleQueue(song) },
                                    onAddToPlaylist = { onAddSongToPlaylist(song) },
                                    onDelete = { onRemoveSong(playlist.id, song) },
                                    downloadState = downloadStates.stateOfSong(song, downloadPathIndex),
                                    onDownload = { onDownloadSong(song) },
                                    onDeleteDownload = onDeleteDownloadSong?.let { cb -> { cb(song) } },
                                    actionRowBelowTitle = true,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MineQuickLink(text: String, onClick: () -> Unit) {
    FocusableSurface(
        onClick = onClick,
        shape = FlatShape.md,
        contentColor = NasMusicColors.TextPrimary,
        ) {
        Text(
            text = text,
            color = LocalFocusableContentColor.current,
            fontSize = FontSize.button(),
            modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2)
        )
    }
}

/**
 * 收藏 Pane：标题行（含全部播放）+ 收藏歌曲列表（单列 SongRow）
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FavoritesPane(
    songs: List<Song>,
    queueSongIds: Set<String>,
    onPlayAll: (List<Song>) -> Unit,
    onPlaySong: (Song) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    onToggleQueue: (Song) -> Unit,
    onAddSongsToQueue: (List<Song>) -> Unit = {},
    onAddToPlaylist: (Song) -> Unit,
    downloadStates: Map<String, DownloadState> = emptyMap(),
    onDownloadSong: (Song) -> Unit = {},
    onDeleteDownloadSong: ((Song) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    // M3（2026-12-20 审查）：路径兜底索引只建一次，行内查询 O(1)
    val downloadPathIndex = remember(downloadStates) { downloadStates.completedPathIndex() }
    Column(modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.mine_favorites),
                color = NasMusicColors.TextPrimary,
                fontSize = FontSize.display(),
                modifier = Modifier.padding(bottom = FlatSpace.s1)
            )
            if (songs.isNotEmpty()) {
                ActionBar(
                    songCount = songs.size,
                    onPlayAll = { onPlayAll(songs) },
                    onAddAllToQueue = { onAddSongsToQueue(songs) }
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        if (songs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.mine_favorites_empty),
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.button()
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(FlatSpace.s2)
            ) {
                itemsIndexed(songs, key = { index, song -> "${index}_${song.id}" }) { _, song ->
                    UnifiedSongRow(
                        song = song,
                        mode = SongRowMode.MODE_ROW,
                        onClick = { onPlaySong(song) },
                        isFavorited = true,
                        onToggleFavorite = { onToggleFavorite(song) },
                        isInQueue = song.id in queueSongIds,
                        onToggleQueue = { onToggleQueue(song) },
                        onAddToPlaylist = { onAddToPlaylist(song) },
                        downloadState = downloadStates.stateOfSong(song, downloadPathIndex),
                        onDownload = { onDownloadSong(song) },
                        onDeleteDownload = onDeleteDownloadSong?.let { cb -> { cb(song) } },
                        actionRowBelowTitle = true
                    )
                }
            }
        }
    }
}

/**
 * 本地歌单 Pane：标题行（含新建歌单）+ 歌单卡片列表
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlaylistsPane(
    playlists: List<LocalPlaylist>,
    expandedPlaylistId: String?,
    queueSongIds: Set<String>,
    onToggleExpand: (String) -> Unit,
    onPlayPlaylist: (LocalPlaylist) -> Unit,
    onRename: (LocalPlaylist) -> Unit,
    onDelete: (String) -> Unit,
    onPlaySong: (Song) -> Unit,
    onToggleQueue: (Song) -> Unit,
    onRemoveSong: (String, Song) -> Unit,
    onAddSongToPlaylist: (Song) -> Unit,
    onCreateClick: () -> Unit,
    onOpenServerPlaylists: () -> Unit,
    downloadStates: Map<String, DownloadState> = emptyMap(),
    onDownloadSong: (Song) -> Unit = {},
    onDeleteDownloadSong: ((Song) -> Unit)? = null,
    // 歌单导入（阶段5）
    songReachability: Map<String, AppPreferences.ReachabilityEntry> = emptyMap(),
    enrichProgress: EnrichProgress? = null,
    onEnrichPlaylist: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    // M3（2026-12-20 审查）：路径兜底索引只建一次，行内查询 O(1)
    val downloadPathIndex = remember(downloadStates) { downloadStates.completedPathIndex() }
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.mine_playlists),
                color = NasMusicColors.TextPrimary,
                fontSize = FontSize.display(),
                modifier = Modifier.padding(end = FlatSpace.s5)
            )
            Spacer(modifier = Modifier.weight(1f))
            FocusableSurface(
                onClick = onOpenServerPlaylists,
                shape = FlatShape.md,
                animationDurationMs = FlatMotion.STANDARD,
                contentColor = NasMusicColors.TextPrimary,
                pressedScale = 0.96f
            ) {
                Text(
                    text = stringResource(R.string.mine_server_playlists),
                    color = LocalFocusableContentColor.current,
                    fontSize = FontSize.button(),
                    modifier = Modifier.padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s3)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            FocusableSurface(
                onClick = onCreateClick,
                shape = FlatShape.md,
                animationDurationMs = FlatMotion.STANDARD,
                contentColor = NasMusicColors.Primary,
                pressedScale = 0.96f
            ) {
                Text(
                    text = "+ " + stringResource(R.string.mine_create_playlist),
                    color = LocalFocusableContentColor.current,
                    fontSize = FontSize.button(),
                    modifier = Modifier.padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s3)
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        if (playlists.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.mine_playlists_empty),
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.button()
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(FlatSpace.s2)
            ) {
                playlists.forEach { playlist ->
                    item(key = "playlist_${playlist.id}") {
                        val stats = importStatsOf(playlist, songReachability)
                        PlaylistCard(
                            playlist = playlist,
                            expanded = expandedPlaylistId == playlist.id,
                            onToggleExpand = { onToggleExpand(playlist.id) },
                            onPlay = { onPlayPlaylist(playlist) },
                            onRename = { onRename(playlist) },
                            onDelete = { onDelete(playlist.id) },
                            stubCount = stats.stubCount,
                            unreachableCount = stats.unreachableCount,
                            enrichProgress = enrichProgress,
                            onEnrich = { onEnrichPlaylist(playlist.id) }
                        )
                    }
                    // 展开的歌单：歌曲作为独立 item 渲染（避免塞进单个 item 导致超高无法滚动）
                    if (expandedPlaylistId == playlist.id) {
                        if (playlist.songs.isEmpty()) {
                            item(key = "playlist_empty_${playlist.id}") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = FlatSpace.s4),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(R.string.mine_playlists_empty),
                                        color = NasMusicColors.TextSecondary,
                                        fontSize = FontSize.body()
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(playlist.songs, key = { index, song -> "playlist_song_${playlist.id}_${index}_${song.id}" }) { _, song ->
                                UnifiedSongRow(
                                    song = song,
                                    mode = SongRowMode.MODE_ROW,
                                    onClick = { onPlaySong(song) },
                                    isStub = song.isImportedStub(),
                                    urlStatus = urlStatusOf(song, songReachability),
                                    isInQueue = song.id in queueSongIds,
                                    onToggleQueue = { onToggleQueue(song) },
                                    onAddToPlaylist = { onAddSongToPlaylist(song) },
                                    // 删除歌曲（行内操作按钮，与其他按钮同行）
                                    onDelete = { onRemoveSong(playlist.id, song) },
                                    downloadState = downloadStates.stateOfSong(song, downloadPathIndex),
                                    onDownload = { onDownloadSong(song) },
                                    onDeleteDownload = onDeleteDownloadSong?.let { cb -> { cb(song) } },
                                    actionRowBelowTitle = true
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 单个本地歌单卡片
 *
 * 布局与 SongRow 一致：外层 Box 用 focusGroup()，左侧可聚焦区域（点击展开/收起），
 * 右侧为独立可聚焦操作按钮（播放 / 重命名 / 删除）。
 * 展开后的歌曲列表由外层 LazyColumn 作为独立 item 渲染（见 [PlaylistsPane]）。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlaylistCard(
    playlist: LocalPlaylist,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onPlay: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    // 歌单导入（阶段5）：stub 数 / URL 失效数 / 补全进度 / 手动补全
    stubCount: Int = 0,
    unreachableCount: Int = 0,
    enrichProgress: EnrichProgress? = null,
    onEnrich: () -> Unit = {}
) {
    var isRowFocused by remember { mutableStateOf(false) }
    val isPortraitPhone = LocalUiMode.current == UiMode.PhonePortrait
    // M4（第二轮）：歌单卡此前漏做 TV 焦点门控，触摸设备上焦点粘住后 focus bar / ring 永久残留。
    val focusVisible = isRowFocused && shouldShowFocusVisuals()

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup()
                .clip(FlatShape.sm)
                .background(Color.Transparent)
                .onFocusChanged { state -> isRowFocused = state.hasFocus }
                .flatFocusBar(visible = focusVisible, color = NasMusicColors.FocusRing)
                .focusRing(shape = FlatShape.sm, color = NasMusicColors.FocusRing, visible = focusVisible)
        ) {
            // 左侧：点击展开/收起（TV / 手机横屏 / 竖屏共用）
            val infoContent: @Composable (Modifier) -> Unit = { infoModifier ->
                Row(
                    modifier = infoModifier.clickable { onToggleExpand() },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandMore else Icons.Filled.MusicNote,
                        contentDescription = stringResource(
                            if (expanded) R.string.cd_action_collapse else R.string.cd_action_expand
                        ),
                        tint = NasMusicColors.Primary,
                        modifier = Modifier
                            .width(36.dp)
                            .size(FlatIconSize.medium)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = playlist.name,
                                color = NasMusicColors.TextPrimary,
                                fontSize = FontSize.subtitle(),
                                // 竖屏下名称独占整行宽度，允许折到第二行，长歌单名不再被截断
                                maxLines = if (isPortraitPhone) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                                // 竖屏用 weight 把宽度让给「导入」标签，名称仍可换行
                                modifier = if (isPortraitPhone) Modifier.weight(1f, fill = false) else Modifier
                            )
                            // 「导入」标签（§4.5）：含 stub 歌曲的导入歌单才显示
                            if (stubCount > 0) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.playlist_import_badge),
                                    color = NasMusicColors.Primary,
                                    fontSize = FontSize.small(),
                                    modifier = Modifier
                                        .clip(FlatShape.xs)
                                        .background(NasMusicColors.Primary.copy(alpha = 0.15f))
                                        .padding(horizontal = FlatSpace.s2, vertical = FlatSpace.s1)
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.mine_song_count, playlist.songs.size),
                                color = NasMusicColors.TextSecondary,
                                fontSize = FontSize.button()
                            )
                            // URL 失效计数（§4.5）：不可达直链未补全时的醒目提示
                            if (unreachableCount > 0) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.playlist_url_invalid_count, unreachableCount),
                                    color = NasMusicColors.Warning,
                                    fontSize = FontSize.small()
                                )
                            }
                        }
                    }
                }
            }
            // 操作按钮组（播放 / 重命名 / 补全 / 删除）
            val actionContent: @Composable RowScope.() -> Unit = {
                Spacer(modifier = Modifier.width(10.dp))
                PlaylistActionButton(
                    text = stringResource(R.string.mine_play_playlist),
                    color = NasMusicColors.Primary,
                    onClick = onPlay
                )
                Spacer(modifier = Modifier.width(10.dp))
                PlaylistActionButton(
                    text = stringResource(R.string.mine_rename_playlist),
                    color = NasMusicColors.TextPrimary,
                    onClick = onRename
                )
                // 「补全」按钮（§5.3）：stub 歌曲存在时手动触发补全；补全中改为「补全中…」并禁用重复点击
                if (stubCount > 0) {
                    Spacer(modifier = Modifier.width(10.dp))
                    val enriching = enrichProgress != null && enrichProgress.playlistId == playlist.id
                    PlaylistActionButton(
                        text = stringResource(
                            if (enriching) R.string.playlist_enrich_running else R.string.playlist_enrich_button
                        ),
                        color = NasMusicColors.Primary,
                        onClick = onEnrich,
                        enabled = !enriching,
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                PlaylistActionButton(
                    text = stringResource(R.string.mine_delete_playlist),
                    color = NasMusicColors.Warning,
                    onClick = onDelete
                )
            }

            if (isPortraitPhone) {
                // 竖屏：操作按钮独立成第二行（与 UnifiedSongRow 同款），不再与歌单名称抢宽度。
                // 超长歌单名可折行；按钮多 / 字号大时整行可横向滚动，不会被裁掉。
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s3)
                ) {
                    infoContent(Modifier.fillMaxWidth())
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(top = FlatSpace.s1),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            content = actionContent
                        )
                    }
                }
            } else {
                // TV / 手机横屏：保持原单行布局（操作按钮在行内右侧）
                Row(
                    modifier = Modifier.fillMaxWidth().height(100.dp).padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s3),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    infoContent(Modifier.weight(1f))
                    actionContent()
                }
            }
        }
        // 展开提示（歌曲列表由外层 LazyColumn 作为独立 item 渲染）
        if (expanded) {
            Spacer(modifier = Modifier.height(4.dp))
        }
        // 手动补全进度条（§5.3：进度条 + 计数文本；TV Material3 无 LinearProgressIndicator，自绘）
        val prog = enrichProgress
        if (prog != null && prog.playlistId == playlist.id && prog.total > 0) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.playlist_enrich_progress, prog.processed, prog.total, prog.enriched),
                color = NasMusicColors.Primary,
                fontSize = FontSize.small()
            )
            Spacer(modifier = Modifier.height(4.dp))
            val frac = prog.processed.toFloat() / prog.total
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(FlatShape.xs)
                    .background(NasMusicColors.TextSecondary.copy(alpha = 0.3f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(frac.coerceIn(0f, 1f))
                        .background(NasMusicColors.Primary)
                )
            }
        }
    }
}

/**
 * 歌单操作小按钮（播放 / 重命名 / 删除）— Box + focusable + clickable，
 * 与 QueueToggleButton 相同的焦点处理方式。
 */
@Composable
private fun PlaylistActionButton(
    text: String,
    color: Color,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    var isFocused by remember { mutableStateOf(false) }
    // M4（第二轮）：与同页 UnifiedSongRow 同口径，触摸设备不显示粘滞焦点。
    val focusVisible = isFocused && shouldShowFocusVisuals()

    Box(
        modifier = Modifier
            .background(Color.Transparent, FlatShape.xs)
            .focusRing(shape = FlatShape.xs, color = NasMusicColors.FocusRing, visible = focusVisible)
            .onFocusChanged { isFocused = it.isFocused }
            .focusable(enabled = enabled)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = FontSize.button(),
            color = when {
                !enabled -> color.copy(alpha = 0.45f)
                focusVisible -> color
                else -> color.copy(alpha = 0.75f)
            },
            modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s3)
        )
    }
}

// ===== 歌单导入辅助（阶段5，docs/archive/playlist-import-feature-plan.md §4.5）=====

/** 是否为导入产生的 stub 歌曲（id 以 imported_ 前缀标记，见 PlaylistParsers.IMPORTED_ID_PREFIX） */
private fun Song.isImportedStub(): Boolean = id.startsWith(PlaylistParsers.IMPORTED_ID_PREFIX)

/** 行徽标状态：URL 失效（持久化非 REACHABLE 判定存在）> 待补全（stub）> 无 */
private fun urlStatusOf(
    song: Song,
    reachability: Map<String, AppPreferences.ReachabilityEntry>
): UrlStatus {
    if (!song.isImportedStub()) return UrlStatus.NONE
    return if (reachability.containsKey(song.id)) UrlStatus.UNREACHABLE else UrlStatus.NONE
}

/** 歌单卡片统计：stub 歌曲数与其中 URL 失效数（驱动「导入」标签/失效计数/补全按钮显隐） */
private data class PlaylistImportStats(val stubCount: Int, val unreachableCount: Int)

private fun importStatsOf(
    playlist: LocalPlaylist,
    reachability: Map<String, AppPreferences.ReachabilityEntry>
): PlaylistImportStats {
    var stubs = 0
    var unreachable = 0
    playlist.songs.forEach { song ->
        if (song.isImportedStub()) {
            stubs++
            if (reachability.containsKey(song.id)) unreachable++
        }
    }
    return PlaylistImportStats(stubs, unreachable)
}
