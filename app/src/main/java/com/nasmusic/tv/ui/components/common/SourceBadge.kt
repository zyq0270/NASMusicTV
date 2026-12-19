package com.nasmusic.tv.ui.components.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nasmusic.tv.data.model.MusicSourceType
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.sourceType
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.NasMusicColors

/**
 * 统一来源标签组件（v1.12 E77：纯文字 badge，无底色、无边框、无 padding 胶囊）。
 *
 * @param source 来源类型（null 时隐藏标签）
 * @param modifier 额外 Modifier
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SourceBadge(
    source: MusicSourceType?,
    modifier: Modifier = Modifier
) {
    if (source == null) return

    Text(
        text = stringResource(source.displayNameRes),
        color = NasMusicColors.TextSecondary,
        fontSize = FontSize.caption(),
        fontFamily = FontFamily.Monospace,
        modifier = modifier,
    )
}

/** 便捷扩展：从 Song 直接创建 SourceBadge */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SourceBadge(
    song: Song,
    modifier: Modifier = Modifier
) {
    SourceBadge(source = song.sourceType, modifier = modifier)
}
