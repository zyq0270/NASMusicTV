package com.nasmusic.tv.ui.components.playlist

import androidx.compose.ui.res.stringResource
import com.nasmusic.tv.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nasmusic.tv.data.model.Playlist
import com.nasmusic.tv.ui.components.CoverCarousel
import com.nasmusic.tv.ui.components.FocusableSurface
import com.nasmusic.tv.ui.components.LocalFocusableContentColor
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.NasMusicColors
import com.nasmusic.tv.ui.theme.FlatShape
import com.nasmusic.tv.ui.theme.FlatSpace
import com.nasmusic.tv.ui.theme.FlatMotion

/**
 * 统一歌单卡片组件
 *
 * 展示歌单封面（多张轮播）、歌单名、歌曲数量。
 * 焦点态放大 + 高亮边框。
 *
 * @param playlist 歌单数据
 * @param onClick 点击回调
 * @param modifier 额外 Modifier
 * @param width 卡片宽度，默认 180.dp
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun UnifiedPlaylistCard(
    playlist: Playlist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Int = 180
) {
    FocusableSurface(
        onClick = onClick,
        modifier = modifier.width(width.dp),
        shape = FlatShape.md,
        animationDurationMs = FlatMotion.STANDARD,
        contentColor = NasMusicColors.TextPrimary,
        ) {
        Column(modifier = Modifier.fillMaxWidth().padding(FlatSpace.s2)) {
            // 封面区域
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(FlatShape.sm)
                    .background(NasMusicColors.SurfaceVariant)
            ) {
                CoverCarousel(
                    coverCandidates = playlist.coverUrls,
                    isPlaying = false,
                    autoCycle = true,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                )
                // 歌曲数量角标
                if (playlist.songCount > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(FlatSpace.s1)
                            .background(
                                NasMusicColors.Primary.copy(alpha = 0.95f),
                                shape = FlatShape.md
                            )
                            .padding(horizontal = FlatSpace.s2, vertical = FlatSpace.s1),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.library_song_count_short, playlist.songCount),
                            color = NasMusicColors.OnPrimary,
                            fontSize = FontSize.small()
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = playlist.name,
                color = NasMusicColors.TextPrimary,
                fontSize = FontSize.body(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(R.string.library_song_count_short, playlist.songCount),
                color = LocalFocusableContentColor.current,
                fontSize = FontSize.small()
            )
        }
    }
}
