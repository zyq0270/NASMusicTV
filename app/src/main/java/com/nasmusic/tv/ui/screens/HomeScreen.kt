package com.nasmusic.tv.ui.screens

import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.LocalUiMode
import com.nasmusic.tv.ui.theme.pagePadding
import com.nasmusic.tv.ui.theme.UiMode

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import androidx.compose.foundation.Image
import coil.compose.AsyncImage
import coil.compose.rememberAsyncImagePainter
import com.nasmusic.tv.R
import com.nasmusic.tv.data.model.Album
import com.nasmusic.tv.data.model.HomeDashboardData
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.WeatherData
import com.nasmusic.tv.data.model.WeatherMood
import com.nasmusic.tv.ui.LocalListBackHandler
import com.nasmusic.tv.ui.components.FocusableSurface
import com.nasmusic.tv.ui.components.common.CoverImage
import com.nasmusic.tv.ui.components.LocalFocusableContentColor
import com.nasmusic.tv.ui.components.portraitTouchTarget
import com.nasmusic.tv.ui.theme.NasMusicColors
import kotlinx.coroutines.launch
import com.nasmusic.tv.ui.theme.FlatIconSize
import com.nasmusic.tv.ui.theme.FlatShape
import com.nasmusic.tv.ui.theme.FlatSpace
import com.nasmusic.tv.ui.theme.FlatMotion

/**
 * 首页仪表盘
 *
 * 连接 NAS 后展示音乐库概览，提供快捷入口和推荐内容。
 * 结构（从上到下）：
 * 1. 欢迎区域（服务器名称 + 统计卡片）
 * 2. 最新添加专辑（横向滚动）
 * 3. 推荐/热门歌曲
 * 4. 天气信息入口
 * 5. 快捷操作（搜索、网络音乐等）
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HomeScreen(
    isConnected: Boolean,
    isLibraryLoading: Boolean,
    serverDisplayName: String,
    dashboardData: HomeDashboardData,
    weatherData: WeatherData?,
    weatherLoading: Boolean = false,
    weatherError: String? = null,
    recentSongs: List<Song>,
    currentSong: Song? = null,
    coverCandidates: List<String> = emptyList(),
    /** v1.12 §4.1 Hero 进度：当前播放进度（State 形式下传，只在叶子读取，避免 1Hz 重组整页） */
    progressMs: androidx.compose.runtime.State<Long>? = null,
    durationMs: Long = 0L,
    onPlaySong: (Song) -> Unit,
    onPlayAlbum: (Album) -> Unit,
    onOpenAlbumDetail: (Album) -> Unit,
    onNavigateToLibrary: () -> Unit = {},
    onNavigateToSearch: () -> Unit = {},
    onNavigateToQueue: () -> Unit = {},
    onNavigateToNowPlaying: () -> Unit = {},
    onPlayAllRecent: () -> Unit = {},
    onNavigateToWeatherRadio: () -> Unit = {},
    randomSongs: List<Song> = emptyList(),
    onPlayRandomSongs: (List<Song>, Int) -> Unit = { _, _ -> },
    /** 随心听「换一批」（null = 不显示按钮） */
    onRefreshRandomSongs: (() -> Unit)? = null,
    /** F2-3 首页列表化：智能电台浏览批次（随心听式），onLoadSmartRadio = null 隐藏区块 */
    smartRadioBatch: List<Song> = emptyList(),
    /** 播放批次中第 index 首 */
    onPlaySmartRadioAt: (Int) -> Unit = {},
    /** 生成/换一批（只生成不播放；首次进入自动触发） */
    onLoadSmartRadio: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val listBackHandler = LocalListBackHandler.current
    val uiMode = LocalUiMode.current
    val isPhonePortrait = uiMode == UiMode.PhonePortrait

    LaunchedEffect(Unit) { onLoadSmartRadio?.invoke() }

    DisposableEffect(Unit) {
        val handler: () -> Boolean = {
            val atTop = listState.firstVisibleItemIndex == 0 &&
                    listState.firstVisibleItemScrollOffset == 0
            if (!atTop) {
                scope.launch { listState.scrollToItem(0) }
                true
            } else false
        }
        listBackHandler.value = handler
        onDispose { if (listBackHandler.value === handler) listBackHandler.value = null }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .padding(pagePadding(vertical = 0.dp)),
        verticalArrangement = Arrangement.spacedBy(FlatSpace.s4)
    ) {
        item(key = "status_line") {
            HomeStatusLine(isConnected, isLibraryLoading, serverDisplayName)
        }
        item(key = "hero") {
            HomeHeroSection(
                currentSong = currentSong,
                coverCandidates = coverCandidates,
                weatherData = weatherData,
                weatherLoading = weatherLoading,
                weatherError = weatherError,
                progressMs = progressMs,
                durationMs = durationMs,
                onPlay = { if (currentSong != null) onPlaySong(currentSong) else onNavigateToNowPlaying() },
                onQueue = onNavigateToQueue,
                onWeatherRadio = onNavigateToWeatherRadio,
            )
        }
        if (recentSongs.isNotEmpty()) {
            item(key = "recent_played_header") {
                SectionHeader(
                    title = stringResource(R.string.library_recent),
                    count = recentSongs.size,
                    onViewAll = { onPlayAllRecent() }
                )
            }
            item(key = "recent_played") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(FlatSpace.s3)) {
                    itemsIndexed(recentSongs.take(20), key = { index, song -> "${index}_${song.id}" }) { _, song ->
                        HomeSongCard(song = song, onClick = { onPlaySong(song) })
                    }
                }
            }
        }
        val recentAlbums = dashboardData.recentlyAddedAlbums
        if (recentAlbums.isNotEmpty()) {
            item(key = "recent_albums_header") {
                SectionHeader(
                    title = stringResource(R.string.library_recently_added),
                    count = recentAlbums.size
                )
            }
            item(key = "recent_albums") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(FlatSpace.s3)) {
                    items(recentAlbums, key = { it.id }) { album ->
                        HomeAlbumCard(
                            album = album,
                            onClick = { onOpenAlbumDetail(album) },
                            onPlay = { onPlayAlbum(album) }
                        )
                    }
                }
            }
        }
        val favoriteSongs = dashboardData.favoriteSongs
        if (favoriteSongs.isNotEmpty()) {
            item(key = "favorites_header") {
                SectionHeader(
                    title = stringResource(R.string.library_favorites),
                    count = favoriteSongs.size
                )
            }
            item(key = "favorites") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(FlatSpace.s3)) {
                    items(favoriteSongs.take(20), key = { it.id }) { song ->
                        HomeSongCard(song = song, onClick = { onPlaySong(song) })
                    }
                }
            }
        }
        // 为你推荐（随心听 / 智能电台两子行，D2 保留不合并）
        if (randomSongs.isNotEmpty() || (onLoadSmartRadio != null && smartRadioBatch.isNotEmpty())) {
            item(key = "for_you_header") {
                SectionHeader(
                    title = stringResource(R.string.home_for_you),
                    count = randomSongs.size + smartRadioBatch.size
                )
            }
            if (randomSongs.isNotEmpty()) {
                item(key = "shuffle_play_header") {
                    SectionHeader(
                        title = stringResource(R.string.home_shuffle_play),
                        count = randomSongs.size,
                        actionLabel = stringResource(R.string.home_smart_radio_next),
                        onAction = onRefreshRandomSongs,
                    )
                }
                item(key = "shuffle_play") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(FlatSpace.s3)) {
                        items(randomSongs, key = { it.id }) { song ->
                            HomeSongCard(
                                song = song,
                                onClick = { onPlayRandomSongs(randomSongs, randomSongs.indexOf(song)) }
                            )
                        }
                    }
                }
            }
            if (onLoadSmartRadio != null && smartRadioBatch.isNotEmpty()) {
                item(key = "smart_radio_header") {
                    SectionHeader(
                        title = stringResource(R.string.home_smart_radio),
                        count = smartRadioBatch.size,
                        actionLabel = stringResource(R.string.home_smart_radio_next),
                        onAction = onLoadSmartRadio
                    )
                }
                item(key = "smart_radio") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(FlatSpace.s3)) {
                        itemsIndexed(smartRadioBatch, key = { _, s -> s.id }) { index, song ->
                            HomeSongCard(song = song, onClick = { onPlaySmartRadioAt(index) })
                        }
                    }
                }
            }
        }
        item(key = "stats_line") {
            HomeStatsLine(
                totalAlbums = dashboardData.totalAlbums,
                totalArtists = dashboardData.totalArtists,
                totalSongs = dashboardData.totalSongs,
                favoriteCount = favoriteSongs.size,
            )
        }
        item(key = "bottom_spacer") { Spacer(modifier = Modifier.height(FlatSpace.s4)) }
    }
}

/** 顶栏下一行状态：`已连接 · 服务器名`（FINAL-SPEC §4.1）。 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HomeStatusLine(
    isConnected: Boolean,
    isLibraryLoading: Boolean,
    serverDisplayName: String,
) {
    val name = serverDisplayName.ifBlank { stringResource(R.string.app_name) }
    val text = when {
        isLibraryLoading -> stringResource(R.string.common_loading)
        isConnected -> stringResource(R.string.home_connected_format, name)
        else -> stringResource(R.string.common_not_connected)
    }
    Text(
        text = text,
        color = if (isConnected) NasMusicColors.Success else NasMusicColors.TextSecondary,
        fontSize = FontSize.small(),
        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
    )
}

/** Hero：120dp 封面 + 歌名/艺术家 + 播放/队列 + 右侧天气与天气电台。 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HomeHeroSection(
    currentSong: Song?,
    coverCandidates: List<String>,
    weatherData: WeatherData?,
    weatherLoading: Boolean,
    weatherError: String?,
    progressMs: androidx.compose.runtime.State<Long>? = null,
    durationMs: Long = 0L,
    onPlay: () -> Unit,
    onQueue: () -> Unit,
    onWeatherRadio: () -> Unit,
) {
    // 竖屏英雄区：播放 / 队列 只留图标（文字会折行，2026-12-19 真机反馈）；其它形态保持图标+文字
    val isPhonePortrait = LocalUiMode.current == UiMode.PhonePortrait
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(NasMusicColors.Surface, FlatShape.md)
            .border(1.dp, NasMusicColors.Hairline, FlatShape.md)
            .padding(FlatSpace.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(
            coverUrl = currentSong?.let { song -> coverCandidates.firstOrNull() ?: song.coverUrl },
            contentDescription = currentSong?.title,
            size = 120.dp,
            cornerRadius = 8.dp,
        )
        Spacer(modifier = Modifier.width(FlatSpace.s4))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FlatSpace.s1)) {
            Text(
                text = currentSong?.title ?: stringResource(R.string.player_no_song_selected),
                color = NasMusicColors.TextPrimary,
                fontSize = FontSize.display(),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = currentSong?.artist ?: stringResource(R.string.home_ready),
                color = NasMusicColors.TextSecondary,
                fontSize = FontSize.small(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Hero 进度条（FINAL-SPEC §4.1：4dp 轨道 + 当前/总时长）：只在叶子读 progress State
            if (progressMs != null && durationMs > 0) {
                HomeHeroProgress(progressMs = progressMs, durationMs = durationMs)
            }
            Row(
                modifier = Modifier.padding(top = FlatSpace.s2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlatSpace.s2),
            ) {
                if (isPhonePortrait) {
                    HeroIconAction(
                        icon = Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.player_play),
                        tint = NasMusicColors.Primary,
                        onClick = onPlay,
                    )
                    HeroIconAction(
                        icon = Icons.Filled.QueueMusic,
                        contentDescription = stringResource(R.string.nav_queue),
                        tint = NasMusicColors.TextSecondary,
                        onClick = onQueue,
                    )
                } else {
                FocusableSurface(onClick = onPlay, shape = FlatShape.sm, contentColor = NasMusicColors.Primary) {
                    Row(
                        modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = NasMusicColors.Primary,
                            modifier = Modifier.size(FlatIconSize.medium),
                        )
                        Spacer(modifier = Modifier.width(FlatSpace.s1))
                        Text(
                            text = stringResource(R.string.player_play),
                            color = NasMusicColors.Primary,
                            fontSize = FontSize.body(),
                        )
                    }
                }
                FocusableSurface(onClick = onQueue, shape = FlatShape.sm, contentColor = NasMusicColors.TextSecondary) {
                    Row(
                        modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.QueueMusic,
                            contentDescription = null,
                            tint = NasMusicColors.TextSecondary,
                            modifier = Modifier.size(FlatIconSize.medium),
                        )
                        Spacer(modifier = Modifier.width(FlatSpace.s1))
                        Text(
                            text = stringResource(R.string.nav_queue),
                            color = NasMusicColors.TextSecondary,
                            fontSize = FontSize.body(),
                        )
                    }
                }
                }
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(FlatSpace.s1)) {
            when {
                weatherData != null -> {
                    val mood = WeatherMood.fromWeather(weatherData)
                    Text(
                        text = "${mood.icon} ${weatherData.temperature.toInt()}°",
                        color = NasMusicColors.TextPrimary,
                        fontSize = FontSize.subtitle(),
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = weatherData.description.ifBlank {
                            if (weatherData.cityName.isBlank()) stringResource(R.string.weather_unknown_location) else weatherData.cityName
                        },
                        color = NasMusicColors.TextSecondary,
                        fontSize = FontSize.small(),
                    )
                }
                weatherLoading -> Text(
                    text = stringResource(R.string.common_loading),
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.small(),
                )
                else -> Text(
                    text = weatherError ?: stringResource(R.string.home_weather_radio),
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.small(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FocusableSurface(onClick = onWeatherRadio, shape = FlatShape.sm, contentColor = NasMusicColors.Primary) {
                Text(
                    text = stringResource(R.string.home_weather_radio),
                    color = NasMusicColors.Primary,
                    fontSize = FontSize.small(),
                    modifier = Modifier.padding(horizontal = FlatSpace.s2, vertical = FlatSpace.s1),
                )
            }
        }
    }
}

/**
 * 竖屏 Hero 的图标按钮（只留图标、无文字）：语义走 `contentDescription`，
 * 触摸目标按 §2.7 走 [portraitTouchTarget]（竖屏 56 Compose dp ≈ 45.9 物理 dp）。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HeroIconAction(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
) {
    FocusableSurface(
        onClick = onClick,
        modifier = Modifier.size(portraitTouchTarget(40.dp)),
        shape = FlatShape.sm,
        contentColor = tint,
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(FlatIconSize.medium),
            )
        }
    }
}

/**
 * Hero 进度条（FINAL-SPEC §4.1）：轨道 4dp `Hairline` + 已播 `Primary`，左右各一枚时长。
 * ⚠️ progress 以 State 形式下传，**只在本叶子读 `.value`** —— 1Hz tick 不会驱动首页整页重组。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HomeHeroProgress(
    progressMs: androidx.compose.runtime.State<Long>,
    durationMs: Long,
) {
    val ms = progressMs.value.coerceIn(0L, durationMs)
    val fraction = (ms.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = FlatSpace.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = com.nasmusic.tv.util.TimeUtils.formatDuration(ms),
            color = NasMusicColors.TextSecondary,
            fontSize = FontSize.caption(),
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = FlatSpace.s2)
                .height(4.dp)
                .clip(FlatShape.pill)
                .background(NasMusicColors.Hairline),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .background(NasMusicColors.Primary),
            )
        }
        Text(
            text = com.nasmusic.tv.util.TimeUtils.formatDuration(durationMs),
            color = NasMusicColors.TextSecondary,
            fontSize = FontSize.caption(),
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
        )
    }
}

/** 底部统计行：专辑 / 艺术家 / 歌曲 / 收藏（数据行，不是提示文案）。 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HomeStatsLine(
    totalAlbums: Int,
    totalArtists: Int,
    totalSongs: Int,
    favoriteCount: Int,
) {
    Text(
        text = stringResource(
            R.string.home_stats_summary,
            stringResource(R.string.home_album_count), totalAlbums,
            stringResource(R.string.home_artist_count), totalArtists,
            stringResource(R.string.home_song_count), totalSongs,
            stringResource(R.string.library_favorites), favoriteCount,
        ),
        color = NasMusicColors.TextSecondary,
        fontSize = FontSize.small(),
        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
    )
}

/**
 * 欢迎区域 + 统计卡片
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun WelcomeSection(
    isConnected: Boolean,
    isLibraryLoading: Boolean,
    serverDisplayName: String,
    dashboardData: HomeDashboardData,
    weatherData: WeatherData?
) {
    Column {
        // 标题
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(NasMusicColors.Primary, FlatShape.md),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "\u266A", color = NasMusicColors.OnPrimary, fontSize = FontSize.title())
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column {
                Text(
                    text = if (isConnected) serverDisplayName.ifBlank { stringResource(R.string.app_name) }
                           else stringResource(R.string.app_name),
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.display(),
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isLibraryLoading) stringResource(R.string.common_loading)
                           else if (!isConnected) stringResource(R.string.common_not_connected)
                           else stringResource(R.string.home_ready),
                    color = if (isConnected) NasMusicColors.Success else NasMusicColors.TextSecondary,
                    fontSize = FontSize.body()
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 统计卡片：v2.36.0 竖屏改 2×2 网格（4 张横排竖屏必溢出，方案 §4.1）
        if (isConnected) {
            val stats = listOf(
                stringResource(R.string.home_album_count) to "${dashboardData.totalAlbums}",
                stringResource(R.string.home_song_count) to "${dashboardData.totalSongs}",
                stringResource(R.string.home_artist_count) to "${dashboardData.totalArtists}",
                stringResource(R.string.home_playlist_count) to "${dashboardData.totalPlaylists}",
            )
            if (LocalUiMode.current == UiMode.PhonePortrait) {
                Column(verticalArrangement = Arrangement.spacedBy(FlatSpace.s3)) {
                    stats.chunked(2).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(FlatSpace.s3)
                        ) {
                            rowItems.forEach { (label, value) ->
                                Box(modifier = Modifier.weight(1f)) {
                                    StatCard(label = label, value = value)
                                }
                            }
                            // 奇数个时补一个占位，保持等宽
                            if (rowItems.size == 1) {
                                Box(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FlatSpace.s3)
                ) {
                    stats.forEach { (label, value) ->
                        Box(modifier = Modifier.weight(1f)) {
                            StatCard(label = label, value = value)
                        }
                    }
                }
            }
        }
    }
}

/**
 * 统计小卡片
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun StatCard(
    label: String,
    value: String
) {
    // L11 修复（2026-10-06，代码审查报告 §5）：StatCard 是纯展示卡片——原实现借
    // FocusableSurface 的 clickable 获得焦点（D-Pad 会停在一个无行为的可聚焦节点上）；
    // 改为普通 Box 容器，视觉不变、不再参与焦点搜索。
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(NasMusicColors.Surface, FlatShape.md)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = FlatSpace.s4),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                fontSize = FontSize.display(),
                fontWeight = FontWeight.Bold,
                color = NasMusicColors.Primary
            )
            Text(
                text = label,
                fontSize = FontSize.body(),
                color = NasMusicColors.TextSecondary
            )
        }
    }
}

/**
 * 快捷操作行
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun QuickActionRow(
    onNavigateToLibrary: () -> Unit,
    onNavigateToSearch: () -> Unit,
    onNavigateToQueue: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(FlatSpace.s3)
    ) {
        Box(modifier = Modifier.weight(1f)) {
            QuickActionButton(
                label = stringResource(R.string.nav_library),
                emoji = "\uD83D\uDCC2",
                onClick = onNavigateToLibrary
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            QuickActionButton(
                label = stringResource(R.string.common_search),
                emoji = "\uD83D\uDD0D",
                onClick = onNavigateToSearch
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            QuickActionButton(
                label = stringResource(R.string.nav_queue),
                emoji = "\uD83D\uDD00",
                onClick = onNavigateToQueue
            )
        }
    }
}

/**
 * 快捷操作按钮
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun QuickActionButton(
    label: String,
    emoji: String,
    onClick: () -> Unit
) {
    FocusableSurface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = FlatShape.md,
        animationDurationMs = FlatMotion.STANDARD,
        contentColor = NasMusicColors.TextPrimary,
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s4),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = emoji, fontSize = FontSize.title(), color = LocalFocusableContentColor.current)
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = label,
                color = LocalFocusableContentColor.current,
                fontSize = FontSize.button(),
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/**
 * 节标题
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SectionHeader(
    title: String,
    count: Int,
    onViewAll: (() -> Unit)? = null,
    /** 自定义右侧操作按钮文案（如"换一批"）；设置后优先于 onViewAll 渲染 */
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = NasMusicColors.TextPrimary,
            fontSize = FontSize.subtitle(),
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = " ($count)",
            color = NasMusicColors.TextSecondary,
            fontSize = FontSize.button()
        )
        Spacer(modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) {
            FocusableSurface(
                onClick = onAction,
                shape = FlatShape.xs,
                animationDurationMs = FlatMotion.QUICK,
                contentColor = NasMusicColors.Primary,
                ) {
                    Text(
                        text = actionLabel,
                        color = NasMusicColors.Primary,
                        fontSize = FontSize.body(),
                    modifier = Modifier.padding(horizontal = FlatSpace.s2, vertical = FlatSpace.s1)
                )
            }
        } else if (onViewAll != null) {
            FocusableSurface(
                onClick = onViewAll,
                shape = FlatShape.xs,
                animationDurationMs = FlatMotion.QUICK,
                contentColor = NasMusicColors.Primary,
                ) {
                    Text(
                        text = stringResource(R.string.home_view_all) + " >",
                        color = NasMusicColors.Primary,
                        fontSize = FontSize.body(),
                    modifier = Modifier.padding(horizontal = FlatSpace.s2, vertical = FlatSpace.s1)
                )
            }
        }
    }
}

/**
 * 首页专辑卡片（方形封面）
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HomeAlbumCard(
    album: Album,
    onClick: () -> Unit,
    onPlay: (() -> Unit)? = null
) {
    FocusableSurface(
        onClick = onClick,
        // v2.36.0 竖屏收窄到 140dp（方案 §3.4：横向 LazyRow 内一屏能露出更多张）
        modifier = Modifier.width(if (LocalUiMode.current == UiMode.PhonePortrait) 140.dp else 160.dp),
        shape = FlatShape.md,
        animationDurationMs = FlatMotion.STANDARD,
        contentColor = NasMusicColors.TextPrimary,
        ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(FlatSpace.s2)
        ) {
            // 正方形封面
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(FlatShape.sm)
                    .background(NasMusicColors.SurfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (!album.coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = album.coverUrl,
                        contentDescription = album.name,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(text = "\u266A", color = LocalFocusableContentColor.current, fontSize = FontSize.display())
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = album.name,
                color = NasMusicColors.TextPrimary,
                fontSize = FontSize.body(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = album.artist.ifBlank { "\u2014" },
                color = LocalFocusableContentColor.current,
                fontSize = FontSize.small(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * 首页歌曲卡片（竖版）
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HomeSongCard(
    song: Song,
    onClick: () -> Unit
) {
    FocusableSurface(
        onClick = onClick,
        // v2.36.0 竖屏收窄到 140dp（方案 §3.4）
        modifier = Modifier.width(if (LocalUiMode.current == UiMode.PhonePortrait) 140.dp else 160.dp),
        shape = FlatShape.md,
        animationDurationMs = FlatMotion.STANDARD,
        contentColor = NasMusicColors.TextPrimary,
        ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(FlatSpace.s2)
        ) {
            // 封面
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(FlatShape.sm)
                    .background(NasMusicColors.SurfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (!song.coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = song.coverUrl,
                        contentDescription = song.title,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(text = "\u266A", color = LocalFocusableContentColor.current, fontSize = FontSize.display())
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = song.title,
                color = NasMusicColors.TextPrimary,
                fontSize = FontSize.body(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist.ifBlank { "\u2014" },
                color = LocalFocusableContentColor.current,
                fontSize = FontSize.small(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * 当前播放小卡片（首页嵌入）
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun NowPlayingCard(
    song: Song,
    coverCandidates: List<String> = emptyList(),
    onClick: () -> Unit
) {
    // 优先使用 coverCandidates（含后端封面候选+回退），与原 coverUrl 兼容
    val effectiveCoverUrl = coverCandidates.firstOrNull() ?: song.coverUrl

    FocusableSurface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = FlatShape.md,
        animationDurationMs = FlatMotion.STANDARD,
        contentColor = NasMusicColors.TextPrimary,
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s3),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 封面缩略图
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(FlatShape.sm)
                    .background(NasMusicColors.SurfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (!effectiveCoverUrl.isNullOrBlank()) {
                    Image(
                        painter = rememberAsyncImagePainter(
                            model = effectiveCoverUrl,
                            contentScale = ContentScale.Crop
                        ),
                        contentDescription = song.title,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(text = "\u266A", color = LocalFocusableContentColor.current, fontSize = FontSize.title())
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.button(),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!song.artist.isNullOrBlank()) {
                    Text(
                        text = song.artist,
                        color = LocalFocusableContentColor.current,
                        fontSize = FontSize.body(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.nav_now_playing) + " \u25B6",
                color = NasMusicColors.Primary,
                fontSize = FontSize.body()
            )
        }
    }
}

/**
 * 天气小卡片（首页嵌入，与网络音乐页面 WeatherInfoCard 统一的状态处理）
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HomeWeatherCard(
    weatherData: WeatherData?,
    isLoading: Boolean = false,
    errorMessage: String? = null,
    onClick: () -> Unit = {}
) {
    val bgColor = if (weatherData != null) {
        NasMusicColors.Primary.copy(alpha = 0.2f)
    } else {
        NasMusicColors.Surface
    }

    FocusableSurface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = FlatShape.md,
        animationDurationMs = FlatMotion.STANDARD,
        contentColor = NasMusicColors.TextPrimary,
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(bgColor, FlatShape.md)
                .padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s4),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isLoading && weatherData == null) {
                Text(
                    text = stringResource(R.string.common_loading),
                    color = LocalFocusableContentColor.current,
                    fontSize = FontSize.button()
                )
            } else if (weatherData != null) {
                val mood = WeatherMood.fromWeather(weatherData)
                Text(text = mood.icon, fontSize = FontSize.displayLarge(), color = LocalFocusableContentColor.current)
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = "${weatherData.temperature.toInt()}\u00B0C",
                        fontSize = FontSize.title(),
                        fontWeight = FontWeight.Bold,
                        color = NasMusicColors.TextPrimary
                    )
                    Text(
                        text = if (weatherData.cityName.isBlank()) stringResource(R.string.weather_unknown_location) else "${weatherData.cityName}  \u00B7  ${weatherData.description}",
                        fontSize = FontSize.body(),
                        color = LocalFocusableContentColor.current
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "\uD83C\uDFB2 " + stringResource(R.string.home_weather_radio),
                    fontSize = FontSize.body(),
                    color = NasMusicColors.Primary
                )
            } else if (errorMessage != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = NasMusicColors.Warning,
                        modifier = Modifier.size(FlatIconSize.medium)
                    )
                    Spacer(modifier = Modifier.width(FlatSpace.s1))
                    Text(
                        text = errorMessage,
                        color = NasMusicColors.Warning,
                        fontSize = FontSize.body()
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.common_loading),
                    color = LocalFocusableContentColor.current,
                    fontSize = FontSize.button()
                )
            }
        }
    }
}
