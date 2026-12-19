package com.nasmusic.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nasmusic.tv.backend.network.QualityTiers
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.NasMusicColors

/**
 * 音质档位徽标（v1.12 E77：纯文字，无边框/无底色/无胶囊 padding）。
 *
 * 显示的是**实际**档位（`Song.resolvedQuality` 或 `DownloadSongEntity.quality`），
 * 不是用户请求的档位 —— 静默降级后徽标应与文件名后缀、音频内容三者一致。
 *
 * @param quality 档位值；[QualityTiers.AUTO] 时返回空（不渲染徽标）
 * @param downgraded 是否标记为"降级结果"
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun QualityBadge(
    quality: Int,
    modifier: Modifier = Modifier,
    downgraded: Boolean = false
) {
    if (quality == QualityTiers.AUTO) return
    val label = stringResource(QualityTiers.labelResOf(quality))
    val text = if (downgraded) "$label ↓" else label
    Text(
        text = text,
        color = NasMusicColors.TextSecondary,
        fontSize = FontSize.caption(),
        fontFamily = FontFamily.Monospace,
        modifier = modifier,
    )
}
