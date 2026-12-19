package com.nasmusic.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nasmusic.tv.R
import com.nasmusic.tv.util.ArtistSplitter
import com.nasmusic.tv.backend.download.model.DownloadState
import com.nasmusic.tv.backend.download.model.downloadKey
import com.nasmusic.tv.data.model.Album
import com.nasmusic.tv.data.model.Artist
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.ui.LocalListBackHandler
import com.nasmusic.tv.ui.viewmodel.MainViewModel
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.LocalUiMode
import com.nasmusic.tv.ui.theme.pagePadding
import com.nasmusic.tv.ui.theme.NasMusicColors
import com.nasmusic.tv.ui.theme.UiMode
import com.nasmusic.tv.ui.components.BackButton
import com.nasmusic.tv.ui.components.FocusableSurface
import com.nasmusic.tv.ui.components.flatSelectedUnderline
import com.nasmusic.tv.ui.components.song.UnifiedSongRow
import com.nasmusic.tv.ui.components.song.SongRowMode
import com.nasmusic.tv.ui.components.common.CoverImage
import com.nasmusic.tv.ui.components.common.EmptyState
import com.nasmusic.tv.ui.components.common.ErrorDisplay
import com.nasmusic.tv.ui.components.common.LoadingIndicator
import kotlinx.coroutines.launch
import com.nasmusic.tv.backend.download.model.stateOfSong
import com.nasmusic.tv.ui.theme.FlatShape
import com.nasmusic.tv.ui.theme.FlatSpace
import com.nasmusic.tv.ui.theme.FlatMotion

/**
 * 艺术家详情内容区 tab（FINAL-SPEC §4.10 / §6.6）。
 */
enum class ArtistDetailTab { ALBUMS, SONGS }

/**
 * 歌手详情屏幕
 * 顶部：歌手头像 + 名称
 * 下方：歌手所有歌曲列表
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ArtistDetailScreen(
    artist: com.nasmusic.tv.data.model.Artist? = null,
    artistName: String,
    songs: List<Song>,
    viewModel: MainViewModel? = null,
    onPlaySong: (Song) -> Unit,
    onPlayAll: (List<Song>) -> Unit,
    onBack: () -> Unit,
    queueSongIds: Set<String> = emptySet(),
    onToggleQueue: (Song) -> Unit = {},
    /** 批量加入队列：只增不删。行内 ☰/✓ 仍走 onToggleQueue（单曲切换语义）。 */
    onAddSongsToQueue: (List<Song>) -> Unit = {},
    favoriteIds: Set<String> = emptySet(),
    onToggleFavorite: (Song) -> Unit = {},
    onAddToPlaylist: (Song) -> Unit = {},
    downloadStates: Map<String, DownloadState> = emptyMap(),
    onDownloadSong: (Song) -> Unit = {},
    onDeleteDownloadSong: ((Song) -> Unit)? = null,
    isLoading: Boolean = false,
    errorMessage: String? = null,
    onRetry: (() -> Unit)? = null,
    /** v1.12：仅该艺术家的专辑（专辑 tab） */
    albums: List<Album> = emptyList(),
    onOpenAlbumDetail: (Album) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val firstItemFocusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val listBackHandler = LocalListBackHandler.current

    // Level 1.5: 曲目列表已滚动时按 BACK 先回顶并聚焦第一个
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

    // v2.36.0 竖屏（方案 §4.7 / P0-16、P0-24）：头部拆两行（标题行 / 操作行）+ 圆形头像置顶 + 歌曲单列
    val isPhonePortrait = LocalUiMode.current == UiMode.PhonePortrait
    // v1.12：内容区 专辑 / 歌曲 两个 tab，默认专辑
    var selectedTab by remember { mutableStateOf(ArtistDetailTab.ALBUMS) }

    Column(
        modifier = modifier.fillMaxSize().padding(pagePadding())
    ) {
        // 返回 + 标题行 + 操作按钮 + 歌曲数
        // ⚠️ 竖屏下「返回+标题+播放全部+加入队列+歌曲数」同一行必被裁切（方案 §2.4）→ 拆两行
        val playAllButton: @Composable () -> Unit = {
            FocusableSurface(
                onClick = { if (songs.isNotEmpty()) onPlayAll(songs) },
                shape = FlatShape.sm,
                animationDurationMs = FlatMotion.QUICK,
                contentColor = NasMusicColors.Primary,
                ) {
                Text(
                    text = stringResource(R.string.action_play_all),
                    color = NasMusicColors.Primary,
                    fontSize = FontSize.button(),
                    modifier = Modifier.padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s2)
                )
            }
        }
        val addQueueButton: @Composable () -> Unit = {
            FocusableSurface(
                onClick = { onAddSongsToQueue(songs) },
                shape = FlatShape.sm,
                animationDurationMs = FlatMotion.QUICK,
                contentColor = NasMusicColors.TextPrimary,
                ) {
                Text(
                    text = stringResource(R.string.action_add_queue),
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.button(),
                    modifier = Modifier.padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s2)
                )
            }
        }
        val songCountText: @Composable () -> Unit = {
            Text(
                text = stringResource(R.string.action_song_count, songs.size),
                color = NasMusicColors.TextSecondary,
                fontSize = FontSize.body()
            )
        }

        if (isPhonePortrait) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BackButton(onClick = onBack)
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = artistName,
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.title(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                playAllButton()
                Spacer(modifier = Modifier.width(10.dp))
                addQueueButton()
                Spacer(modifier = Modifier.width(10.dp))
                songCountText()
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BackButton(onClick = onBack)
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = artistName,
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.title(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(12.dp))
                playAllButton()
                Spacer(modifier = Modifier.width(12.dp))
                addQueueButton()
                Spacer(modifier = Modifier.width(12.dp))
                songCountText()
            }
        }

        Spacer(modifier = Modifier.height(if (isPhonePortrait) 12.dp else 20.dp))

        // 歌曲列表（两种形态共用同一份实现）
        val songList: @Composable (Modifier) -> Unit = { m ->
            when {
                // ⛔ 三态：原先详情页首次进入或失败时都是空白列表，无从判断是慢还是坏了。
                // 已有旧缓存（songs 非空）时继续显示旧数据，不用 loading/error 覆盖 ——
                // 与 loadArtistSongs 故意不清空缓存的策略配套。
                isLoading && songs.isEmpty() -> LoadingIndicator(modifier = m)
                errorMessage != null && songs.isEmpty() -> ErrorDisplay(
                    message = errorMessage,
                    onRetry = onRetry,
                    modifier = m
                )
                // ⛔ 空态必须给显式重试入口：网络艺人详情首屏取数失败/零命中时走 EmptyState
                //    （不是 error，不写 error 态），此前没有 onAction ⇒ 用户只能反复进出详情页，
                //    而每次重进都重发五源（含 10-15s Meting）。重试仍走 forceReload=true。
                songs.isEmpty() -> EmptyState(
                    message = stringResource(R.string.library_no_songs),
                    actionText = stringResource(R.string.list_retry),
                    onAction = onRetry,
                    modifier = m
                )
                else -> LazyColumn(
                    modifier = m,
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(FlatSpace.s1)
                ) {
                    // M29：歌单/专辑/电台里同一首歌完全可能重复出现，只用 song.id 做 key 会撞
                    // 「Key was already used」直接崩溃 ⇒ 索引前缀保证唯一。
                    itemsIndexed(songs, key = { index, song -> "${index}_${song.id}" }) { index, song ->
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
                }
            }
        }

        // v1.12：内容区 tab（专辑 / 歌曲，并排计数；默认专辑）
        val tabRow: @Composable () -> Unit = {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FlatSpace.s3),
                ) {
                    ArtistDetailTabButton(
                        label = stringResource(R.string.library_albums),
                        count = albums.size,
                        selected = selectedTab == ArtistDetailTab.ALBUMS,
                        onClick = { selectedTab = ArtistDetailTab.ALBUMS },
                    )
                    ArtistDetailTabButton(
                        label = stringResource(R.string.library_songs),
                        count = songs.size,
                        selected = selectedTab == ArtistDetailTab.SONGS,
                        onClick = { selectedTab = ArtistDetailTab.SONGS },
                    )
                }
                // tab 行底部 1px hairline（原型 .tabs）
                Spacer(modifier = Modifier.fillMaxWidth().height(1.dp).background(NasMusicColors.Hairline))
                Spacer(modifier = Modifier.height(FlatSpace.s2))
            }
        }
        val albumGrid: @Composable (Modifier) -> Unit = { m ->
            if (albums.isEmpty()) {
                EmptyState(
                    message = stringResource(R.string.library_empty_albums),
                    actionText = stringResource(R.string.list_retry),
                    onAction = onRetry,
                    modifier = m,
                )
            } else {
                val cols = if (isPhonePortrait) 3 else 6
                LazyColumn(modifier = m, verticalArrangement = Arrangement.spacedBy(FlatSpace.s2)) {
                    itemsIndexed(albums.chunked(cols), key = { i, _ -> "album_row_$i" }) { _, rowAlbums ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(FlatSpace.s2),
                        ) {
                            rowAlbums.forEach { album ->
                                ArtistAlbumCard(
                                    album = album,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onOpenAlbumDetail(album) },
                                )
                            }
                            repeat(cols - rowAlbums.size) { Spacer(modifier = Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }

        // 头像：本地可信缓存 → NAS 后端 → 网易云（都收敛进 resolvedArtistCover）；
        // 三者都没有时，才借「该艺人第一首有封面的歌」兜底（网络艺人详情页要靠这一步）。
        val resolvedArtistCover = rememberDetailPortrait(viewModel, artist, artistName)
        val detailCoverUrl = resolvedArtistCover
            ?: songs.firstOrNull { !it.coverUrl.isNullOrBlank() }?.coverUrl
        val avatarSize = if (isPhonePortrait) 120.dp else 160.dp

        if (isPhonePortrait) {
            Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
                CoverImage(
                    coverUrl = detailCoverUrl,
                    contentDescription = artistName,
                    size = avatarSize,
                    cornerRadius = 80.dp
                )
                Spacer(modifier = Modifier.height(FlatSpace.s2))
                tabRow()
                when (selectedTab) {
                    ArtistDetailTab.ALBUMS -> albumGrid(Modifier.fillMaxWidth().weight(1f))
                    ArtistDetailTab.SONGS -> songList(Modifier.fillMaxWidth().weight(1f))
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                CoverImage(
                    coverUrl = detailCoverUrl,
                    contentDescription = artistName,
                    size = avatarSize,
                    cornerRadius = 80.dp
                )
                Spacer(modifier = Modifier.width(FlatSpace.s5))
                Column(modifier = Modifier.weight(1f)) {
                    Spacer(modifier = Modifier.height(FlatSpace.s2))
                    tabRow()
                    when (selectedTab) {
                        ArtistDetailTab.ALBUMS -> albumGrid(Modifier.fillMaxWidth().weight(1f))
                        ArtistDetailTab.SONGS -> songList(Modifier.fillMaxWidth().weight(1f))
                    }
                }
            }
        }
    }
}

/** 艺术家详情内容 tab 按钮（纯扁平：选中主色文字 + 计数）。 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ArtistDetailTabButton(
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

/** 艺术家详情专辑卡（封面 1:1 + 1px hairline + 标题）。 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ArtistAlbumCard(
    album: Album,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    FocusableSurface(
        onClick = onClick,
        modifier = modifier,
        shape = FlatShape.md,
        contentColor = NasMusicColors.TextPrimary,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(FlatSpace.s1)) {
            CoverImage(
                coverUrl = album.coverUrl,
                contentDescription = album.name,
                size = 160.dp,
                cornerRadius = 8.dp,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            )
            Spacer(modifier = Modifier.height(FlatSpace.s1))
            Text(
                text = album.name,
                color = NasMusicColors.TextPrimary,
                fontSize = FontSize.small(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 艺术家详情页头像（**不含**歌曲封面兜底 —— 兜底由调用方就地做）。
 *
 * 优先级（所有者 2026-12-03 指定）：
 *   本地可信缓存 → NAS 后端头像 → 网易云头像
 * 三者都体现在 [artist.coverUrl]（列表页已解析）与 ViewModel 的按名解析结果里。
 *
 * 库里没有该艺人（网络艺人）时 `artist` 为 null，仍需按名字补取头像，
 * 否则详情页头像恒为 ♫ 占位符。
 */
@Composable
private fun rememberDetailPortrait(
    viewModel: MainViewModel?,
    artist: com.nasmusic.tv.data.model.Artist?,
    artistName: String
): String? {
    // ⛔ 兜底 flow 必须 remember：写在参数位置会每次重组都新建一个 StateFlow
    val empty = remember { kotlinx.coroutines.flow.MutableStateFlow(emptyMap<String, String>()) }
    val byName by (viewModel?.artistPortraits ?: empty).collectAsState()

    LaunchedEffect(artistName, artist?.coverUrl, viewModel) {
        // ⭐ 两页统一：不再拿 artist.coverUrl 是否为空当门槛 —— 兜底歌曲封面也是非空，
        //    会把该艺人永久挡在在线解析之外（「有的能出头像、有的不能」的根因）。
        //    一律交给唯一入口判断（短路只认真头像），列表与详情逐字同一条链。
        if (viewModel != null) {
            viewModel.ensureArtistPortrait(artistName, artist?.id.orEmpty())
        }
    }

    // 与曲库艺术家卡片同一套取图顺序：实时头像流（原始名 → 归一化名）→ artist.coverUrl
    return byName[artistName]
        ?: byName[ArtistSplitter.normalizeKey(artistName)]
        ?: artist?.coverUrl
}
