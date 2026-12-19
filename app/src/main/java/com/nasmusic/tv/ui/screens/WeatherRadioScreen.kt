package com.nasmusic.tv.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nasmusic.tv.R
import com.nasmusic.tv.backend.download.model.DownloadState
import com.nasmusic.tv.backend.download.model.downloadKey
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.WeatherData
import com.nasmusic.tv.data.model.WeatherMood
import com.nasmusic.tv.data.model.WeatherRadioQueue
import com.nasmusic.tv.ui.components.BackButton
import com.nasmusic.tv.ui.components.FocusableSurface
import com.nasmusic.tv.ui.components.LocalFocusableContentColor
import com.nasmusic.tv.ui.components.flatSelectedUnderline
import com.nasmusic.tv.ui.components.common.LoadingIndicator
import com.nasmusic.tv.ui.components.common.SectionHeader
import com.nasmusic.tv.ui.components.song.UnifiedSongRow
import com.nasmusic.tv.ui.components.song.SongRowMode
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.NasMusicColors
import com.nasmusic.tv.ui.theme.pagePadding
import com.nasmusic.tv.backend.download.model.stateOfSong
import com.nasmusic.tv.ui.theme.FlatIconSize
import com.nasmusic.tv.ui.theme.FlatShape
import com.nasmusic.tv.ui.theme.FlatSpace
import com.nasmusic.tv.ui.theme.FlatMotion

/**
 * 天气电台页面
 *
 * 上方：天气信息条(1/3) + 心情选择按钮(2/3) 并列
 * 下方：电台歌曲列表（占满宽度）
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WeatherRadioScreen(
    weatherRadioQueue: WeatherRadioQueue?,
    weatherData: WeatherData?,
    currentMood: WeatherMood,
    isLoading: Boolean = false,
    onPlaySong: (Song, Int) -> Unit,
    onPlayAll: () -> Unit,
    onSwitchMood: (WeatherMood) -> Unit,
    /** 审查 M11：「换一批」= 按当前 mood 重新生成（不能复用 onSwitchMood，同 mood 会早退）。 */
    onRefreshMood: () -> Unit = {},
    onBack: () -> Unit,
    downloadStates: Map<String, DownloadState> = emptyMap(),
    onDownloadSong: (Song) -> Unit = {},
    // ── v2.36.2：内嵌操作按钮与曲库 / 专辑详情等页面对齐 ──────────────────────
    // ⚠️ [UnifiedSongRow] 的按钮是**按回调是否为 null 决定是否渲染**的：
    // 此前本页只传了 `downloadState` + `onDownload`，于是每行只剩一个「⬇」下载按钮，
    // 与「曲库 → 歌曲」等页面的「⬇ ♡ ☰ +」完全不一致（真机反馈）。
    // 组件本来就是同一个，缺的是这几个回调。
    favoriteIds: Set<String> = emptySet(),
    queueSongIds: Set<String> = emptySet(),
    onToggleFavorite: (Song) -> Unit = {},
    onToggleQueue: (Song) -> Unit = {},
    onAddToPlaylist: (Song) -> Unit = {},
    onDeleteDownloadSong: ((Song) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(pagePadding())
    ) {
        // 返回 + 标题 + 主操作（播放全部 / 换一批）—— FINAL-SPEC §4.14 / prototype weather
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BackButton(onClick = onBack)
            Spacer(modifier = Modifier.width(FlatSpace.s4))
            Text(
                text = stringResource(R.string.home_weather_radio),
                color = NasMusicColors.TextPrimary,
                fontSize = FontSize.title()
            )
            Spacer(modifier = Modifier.weight(1f))
            if (weatherRadioQueue != null && weatherRadioQueue.songs.isNotEmpty()) {
                FocusableSurface(
                    onClick = onPlayAll,
                    shape = FlatShape.sm,
                    animationDurationMs = FlatMotion.STANDARD,
                    contentColor = NasMusicColors.Primary,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = NasMusicColors.Primary,
                            modifier = Modifier.size(FlatIconSize.medium)
                        )
                        Spacer(modifier = Modifier.width(FlatSpace.s1))
                        Text(
                            text = stringResource(R.string.common_play_all),
                            color = NasMusicColors.Primary,
                            fontSize = FontSize.button()
                        )
                    }
                }
                Spacer(modifier = Modifier.width(FlatSpace.s2))
                // 「换一批」= 按当前 mood 重新生成队列（审查 M11：独立回调，不再走同 mood 会早退的 onSwitchMood）
                FocusableSurface(
                    onClick = { onRefreshMood() },
                    shape = FlatShape.sm,
                    animationDurationMs = FlatMotion.STANDARD,
                    contentColor = NasMusicColors.TextPrimary,
                ) {
                    Text(
                        text = stringResource(R.string.home_smart_radio_next),
                        color = NasMusicColors.TextPrimary,
                        fontSize = FontSize.button(),
                        modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(FlatSpace.s4))

        // ===== 天气 Hero（surface1 + 1px hairline + 14dp 圆角）=====
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(NasMusicColors.Surface, FlatShape.md)
                .border(1.dp, NasMusicColors.Hairline, FlatShape.md)
                .padding(FlatSpace.s5),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (weatherData == null || weatherData.cityName.isBlank()) {
                        stringResource(R.string.weather_unknown_location)
                    } else weatherData.cityName,
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.small(),
                )
                Text(
                    text = weatherData?.let { "${it.temperature.toInt()}\u00B0" } ?: "--\u00B0",
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.displayLarge(),
                    fontWeight = FontWeight.Bold,
                )
                if (weatherData != null) {
                    Text(
                        text = stringResource(
                            R.string.weather_meta_format,
                            weatherData.description.ifBlank { "—" },
                            weatherData.humidity.toInt(),
                            weatherData.windSpeed.toInt(),
                        ),
                        color = NasMusicColors.TextSecondary,
                        fontSize = FontSize.small(),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = currentMood.icon,
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.display(),
                )
                Spacer(modifier = Modifier.height(FlatSpace.s2))
                Text(
                    text = stringResource(
                        R.string.weather_hero_fit,
                        stringResource(currentMood.displayNameRes)
                    ),
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.small(),
                )
            }
        }

        Spacer(modifier = Modifier.height(FlatSpace.s4))

        // 心情 chip（天气获取失败时 VM 仍按默认 mood 构建了歌曲队列，mood 切换按钮必须始终可用）
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(FlatSpace.s2),
            verticalArrangement = Arrangement.spacedBy(FlatSpace.s2)
        ) {
            WeatherMood.quickSwitches().forEach { mood ->
                val isSelected = currentMood == mood
                FocusableSurface(
                    onClick = { onSwitchMood(mood) },
                    modifier = Modifier.flatSelectedUnderline(
                        isSelected, NasMusicColors.Primary, horizontalInset = 12.dp
                    ),
                    shape = FlatShape.sm,
                    animationDurationMs = FlatMotion.STANDARD,
                    contentColor = if (isSelected) NasMusicColors.Primary else NasMusicColors.TextPrimary,
                    ) {
                    Text(
                        text = stringResource(mood.displayNameRes),
                        modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
                        fontSize = FontSize.small(),
                        color = if (isSelected) NasMusicColors.Primary else LocalFocusableContentColor.current
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(FlatSpace.s4))

        // ===== 电台歌曲列表（占满宽度）=====
        if (isLoading && (weatherRadioQueue == null || weatherRadioQueue.songs.isEmpty())) {
            LoadingIndicator()
        } else if (weatherRadioQueue != null && weatherRadioQueue.songs.isNotEmpty()) {
            SectionHeader(
                title = stringResource(R.string.weather_radio_songs_title),
                count = weatherRadioQueue.songs.size
            )
            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(FlatSpace.s1)
            ) {
                itemsIndexed(
                    items = weatherRadioQueue.songs,
                    // M29：同 AlbumDetailScreen —— 索引前缀防重复曲目 key 冲突
                    key = { index, song -> "${index}_${song.id}" },
                ) { index, song ->
                    UnifiedSongRow(
                        song = song,
                        onClick = { onPlaySong(song, index) },
                        mode = SongRowMode.MODE_ROW,
                        index = index,
                        // M3 修复（2026-10-06，代码审查报告 §4）：天气电台的合成 id（nas_/nasf_
                        // 前缀）不在收藏集合中，旧判定心形恒空；剥离前缀后按真实 id 匹配。
                        isFavorited = song.id.removePrefix("nasf_").removePrefix("nas_") in favoriteIds,
                        onToggleFavorite = { onToggleFavorite(song) },
                        isInQueue = song.id in queueSongIds,
                        onToggleQueue = { onToggleQueue(song) },
                        onAddToPlaylist = { onAddToPlaylist(song) },
                        downloadState = downloadStates.stateOfSong(song),
                        onDownload = { onDownloadSong(song) },
                        onDeleteDownload = onDeleteDownloadSong?.let { cb -> { cb(song) } }
                    )
                }
            }
        } else if (!isLoading) {
            // 空状态
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = currentMood.icon,
                    fontSize = FontSize.displayLarge(),
                    color = LocalFocusableContentColor.current
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.weather_radio_no_songs),
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.button()
                )
            }
        }
    }
}
