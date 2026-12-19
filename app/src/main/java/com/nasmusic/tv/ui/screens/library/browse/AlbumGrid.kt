package com.nasmusic.tv.ui.screens.library.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.nasmusic.tv.R
import com.nasmusic.tv.data.model.Album
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.ui.LocalListBackHandler
import com.nasmusic.tv.ui.components.LocalFocusableContentColor
import com.nasmusic.tv.ui.components.adaptiveColumns
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.NasMusicColors
import com.nasmusic.tv.util.PinyinUtils
import kotlinx.coroutines.launch
import com.nasmusic.tv.ui.theme.FlatSpace

/** 专辑网格 Tab（原 LibraryScreen AlbumsTab，逻辑逐行搬迁） */
@Composable
internal fun AlbumsTab(
    albums: List<Album>,
    onPlayAlbum: (Album) -> Unit,
    onOpenAlbumDetail: ((Album) -> Unit)? = null,
    listState: LazyGridState = rememberLazyGridState(),
    /** 搜索结果歌行：非空时在专辑卡片之后追加（曲库共享搜索框的歌名命中不能只出现在搜索页） */
    searchResults: List<Song> = emptyList(),
    onPlaySong: ((Song) -> Unit)? = null
) {
    val firstItemFocusRequester = remember { FocusRequester() }
    val letterFocusRequester = remember { FocusRequester() }
    var focusedGridIndex by remember { mutableStateOf(-1) }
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

    // A-Z 分组：按首字母分组，保留组内排序
    val groupedItems = remember(albums) {
        val items = mutableListOf<Pair<Char?, Album>>() // null = header
        albums.groupBy { PinyinUtils.getGroupLetter(it.name) }
            .toSortedMap(compareBy { if (it == '#') '{' else it })
            .forEach { (letter, groupAlbums) ->
                items.add(letter to groupAlbums.first()) // header 标记：用第一个 album 的 letter
                groupAlbums.forEach { album ->
                    items.add(null to album) // null key = 数据行
                }
            }
        items
    }

    // 分组 header 的 index 映射（letter → grid index），供侧边索引用
    val groupHeaderIndices = remember(groupedItems) {
        val map = mutableMapOf<Char, Int>()
        var gridIndex = 0
        groupedItems.forEach { (letter, album) ->
            if (letter != null) {
                map[letter] = gridIndex
            }
            gridIndex++
        }
        map
    }

    Column {
        Text(
            text = stringResource(R.string.library_albums_count, albums.size),
            color = NasMusicColors.TextPrimary,
            fontSize = FontSize.subtitle(),
            modifier = Modifier.padding(bottom = BrowseTokens.headerCountGap)
        )
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
                            val items = listState.layoutInfo.visibleItemsInfo
                            val info = items.firstOrNull { it.index == focusedGridIndex }
                            val lastColumn = items.maxOfOrNull { it.column } ?: 0
                            if (info != null && info.column == lastColumn) {
                                letterFocusRequester.requestFocus()
                                true
                            } else false
                        } else false
                    }
            ) {
                LazyVerticalGrid(
                    state = listState,
                    columns = GridCells.Fixed(adaptiveColumns(6, 3, 6)),
                    modifier = Modifier.fillMaxSize().padding(end = FlatSpace.s5),
                    horizontalArrangement = Arrangement.spacedBy(BrowseTokens.gridGap),
                    verticalArrangement = Arrangement.spacedBy(BrowseTokens.gridGap)
                ) {
                    groupedItems.forEachIndexed { index, (letter, album) ->
                        if (letter != null) {
                            // 分组 header：横跨整行
                            item(key = "header_$letter", span = { GridItemSpan(maxLineSpan) }) {
                                LetterGroupHeader(letter)
                            }
                        } else {
                            // 数据行（key 加 index 防重名：同名专辑可来自多个源）
                            item(key = "album_${index}_${album.id}", span = { GridItemSpan(1) }) {
                                Box(Modifier.onFocusChanged { if (it.isFocused) focusedGridIndex = index }) {
                                    AlbumCard(
                                        album = album,
                                        onClick = { onOpenAlbumDetail?.invoke(album) ?: onPlayAlbum(album) },
                                        onPlay = { onPlayAlbum(album) },
                                        focusRequester = if (index == 1) firstItemFocusRequester else null
                                    )
                                }
                            }
                        }
                    }
                    // 搜索结果歌行（顶部共享搜索框有词时由 LibraryScreen 传入）：
                    // 同一套卡片样式追加在专辑卡之后 —— 歌名命中的歌在这里也必须看得到
                    if (searchResults.isNotEmpty()) {
                        item(key = "search_header", span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                text = stringResource(
                                    R.string.library_search_results_count,
                                    searchResults.size
                                ),
                                color = NasMusicColors.TextPrimary,
                                fontSize = FontSize.subtitle(),
                                modifier = Modifier.padding(top = FlatSpace.s3, bottom = FlatSpace.s1)
                            )
                        }
                        itemsIndexed(searchResults, key = { idx, song -> "s_${idx}_${song.id}" }) { _, song ->
                            MediaCardShell(onClick = { onPlaySong?.invoke(song) }) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(FlatSpace.s3),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = song.title,
                                        color = NasMusicColors.TextPrimary,
                                        fontSize = FontSize.button(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = song.artist,
                                        color = LocalFocusableContentColor.current,
                                        fontSize = FontSize.body(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // 侧边 A-Z 索引条
            val activeLetters = remember(groupedItems) {
                groupedItems.mapNotNull { (letter, _) -> letter }.toSet()
            }
            val currentLetter by remember {
                derivedStateOf {
                    listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key?.let { key ->
                        if (key is String && key.startsWith("header_")) key.removePrefix("header_").firstOrNull() else null
                    }
                }
            }
            // v1.12：搜索词存在时 A-Z 索引隐藏（只保留筛选结果）
            if (searchResults.isEmpty()) SideLetterIndex(
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = FlatSpace.s1),
                currentLetter = currentLetter,
                activeLetters = activeLetters,
                contentFocusRequester = firstItemFocusRequester,
                letterFocusRequester = letterFocusRequester,
                onLetterSelect = { letter ->
                    groupHeaderIndices[letter]?.let { idx ->
                        scope.launch { listState.scrollToItem(idx) }
                    }
                }
            )
        }
    }
}
