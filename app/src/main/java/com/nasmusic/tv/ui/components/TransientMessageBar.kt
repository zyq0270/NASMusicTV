package com.nasmusic.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.NasMusicColors
import com.nasmusic.tv.ui.theme.FlatShape
import com.nasmusic.tv.ui.theme.FlatSpace

/**
 * 顶部瞬态提示条（v2.39.42）：从 `MainActivity` 抽出的既有中性样式，
 * `errorMessage` / `autoReloadMessage` / `connectMessage` 三条通道共用，⛔ 不再复制内联样式。
 *
 * 组件不参与焦点遍历（Box + Text），不抢 D-Pad。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TransientMessageBar(
    message: String,
    containerColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(containerColor, FlatShape.md)
            .padding(horizontal = FlatSpace.s6, vertical = FlatSpace.s4),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            color = NasMusicColors.TextPrimary,
            fontSize = FontSize.button(),
            fontWeight = FontWeight.Medium
        )
    }
}
