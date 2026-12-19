package com.nasmusic.tv.ui.screens.library.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.nasmusic.tv.R
import com.nasmusic.tv.backend.download.model.DownloadState
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.SongsPagingState
import com.nasmusic.tv.ui.LocalListBackHandler
import com.nasmusic.tv.ui.components.song.SongRowMode
import com.nasmusic.tv.ui.components.song.UnifiedSongRow
import com.nasmusic.tv.ui.components.songGridColumns
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.NasMusicColors
import kotlinx.coroutines.launch
import com.nasmusic.tv.backend.download.model.stateOfSong
import com.nasmusic.tv.ui.theme.FlatSpace

/** 歌曲列表 Tab（原 LibraryScreen SongsTab，含分页加载，逻辑逐行搬迁） */
@Composable
internal fun SongsTab(
    songs: List<Song>,
    favoriteIds: Set<String> = emptySet(),
    songsPaging: SongsPagingState = SongsPagingState(),
    isSearching: Boolean = false,
    /**
     * 标题是否展示 NAS 分页的 `totalCount`（"共 N / M 首"）。
     * 搜索结果模式下 `songs` 来自多源搜索、`songsPaging` 仍是 NAS 分页状态，
     * 两者总数不同源，若展示会把「搜索结果数 / NAS 全库数」拼成误导性文案 ⇒ 传 false。
     */
    showTotalCount: Boolean = true,
    onLoadMore: () -> Unit = {},
    onPlaySong: (Song) -> Unit,
    queueSongIds: Set<String> = emptySet(),
    onToggleQueue: (Song) -> Unit = {},
    onToggleFavorite: (Song) -> Unit = {},
    onAddToPlaylist: (Song) -> Unit = {},
    downloadStates: Map<String, DownloadState> = emptyMap(),
    onDownloadSong: (Song) -> Unit = {},
    onDeleteDownloadSong: ((Song) -> Unit)? = null,
    /** 由 LibraryScreen 注入并持有，用于跨 Tab 切换保留歌曲列表滚动位置（同 AlbumsTab/ArtistsTab） */
    listState: LazyGridState = rememberLazyGridState()
) {
    val firstItemFocusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val listBackHandler = LocalListBackHandler.current

    // Level 1.5: 列表已滚动时按 BACK 先回顶并聚焦第一个
    DisposableEffect(Unit) {
        val handler: () -> Boolean = {
            val atTop = listState.firstVisibleItemIndex == 0 &&
                    listState.firstVisibleItemScrollOffset == 0
            if (!atTop) {
                scope.launch {
                    listState.scrollToItem(0)
                    runCatching { firstItemFocusRequester.requestFocus() }
                }
                true
            } else {
                false
            }
        }
        listBackHandler.value = handler
        onDispose { if (listBackHandler.value === handler) listBackHandler.value = null }
    }

    // 检测是否滚动接近底部，触发加载更多
    // 2026-09-25 审查修复（#16）：remember 无 key 时 derivedStateOf 捕获首次组合的参数快照，
    // 分页触发条件永远用冻结的旧列表长度/旧分页标志。加 key 使 lambda 跟随最新参数重建。
    val shouldLoadMore by remember(songs, songsPaging, isSearching) {
        derivedStateOf {
            val lastVisibleIndex = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val totalItems = songs.size
            // 提前 20 项加载下一页
            totalItems > 0 && lastVisibleIndex >= totalItems - 20 &&
                    songsPaging.hasMore && !songsPaging.isLoading && !isSearching
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    Column {
        // 标题显示加载进度
        val titleText = if (isSearching) {
            stringResource(R.string.library_searching)
        } else if (showTotalCount && songsPaging.totalCount > 0) {
            stringResource(R.string.library_songs_count_with_total, songs.size, songsPaging.totalCount)
        } else if (songsPaging.isLoading) {
            stringResource(R.string.library_songs_loading)
        } else {
            stringResource(R.string.library_songs_count, songs.size)
        }
        Text(
            text = titleText,
            color = NasMusicColors.TextPrimary,
            fontSize = FontSize.subtitle(),
            modifier = Modifier.padding(bottom = FlatSpace.s3)
        )
        if (songs.isEmpty() && !songsPaging.isLoading && !isSearching) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(top = FlatSpace.s6),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.library_no_songs),
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.button()
                )
            }
        } else {
            LazyVerticalGrid(
                state = listState,
                columns = songGridColumns(),
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FlatSpace.s2),
                verticalArrangement = Arrangement.spacedBy(FlatSpace.s2)
            ) {
                itemsIndexed(songs, key = { index, it -> "${index}_${it.id}" }) { index, song ->
                    UnifiedSongRow(
                        song = song,
                        onClick = { onPlaySong(song) },
                        mode = SongRowMode.MODE_ROW,
                        index = index,
                        isFavorited = song.id in favoriteIds,
                        onToggleFavorite = { onToggleFavorite(song) },
                        isInQueue = song.id in queueSongIds,
                        onToggleQueue = { onToggleQueue(song) },
                        onAddToPlaylist = { onAddToPlaylist(song) },
                        downloadState = downloadStates.stateOfSong(song),
                        onDownload = { onDownloadSong(song) },
                        onDeleteDownload = onDeleteDownloadSong?.let { cb -> { cb(song) } },
                        focusRequester = if (index == 0) firstItemFocusRequester else null
                    )
                }
                // 底部加载指示器
                if (songsPaging.isLoading) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(FlatSpace.s4),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.library_load_more),
                                color = NasMusicColors.TextSecondary,
                                fontSize = FontSize.button()
                            )
                        }
                    }
                }
            }
        }
    }
}
