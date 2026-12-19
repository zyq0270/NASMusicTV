package com.nasmusic.tv.ui.screens

import com.nasmusic.tv.ui.theme.FontSize

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nasmusic.tv.R
import com.nasmusic.tv.data.model.EqualizerPreset
import com.nasmusic.tv.ui.theme.LocalUiMode
import com.nasmusic.tv.ui.theme.pagePadding
import com.nasmusic.tv.ui.theme.NasMusicColors
import com.nasmusic.tv.ui.theme.UiMode
import com.nasmusic.tv.ui.components.BackButton
import com.nasmusic.tv.data.model.VisualizerTheme
import com.nasmusic.tv.ui.components.FocusableSurface
import com.nasmusic.tv.ui.components.flatFocusBar
import com.nasmusic.tv.ui.components.LocalFocusableContentColor
import com.nasmusic.tv.ui.components.VisualEqualizer
import kotlinx.coroutines.launch
import com.nasmusic.tv.ui.theme.FlatIconSize
import com.nasmusic.tv.ui.theme.FlatShape
import com.nasmusic.tv.ui.theme.FlatSpace
import com.nasmusic.tv.ui.theme.FlatMotion

/**
 * 均衡器屏幕
 * 预设选择 + 各频段增益调节（数字显示）
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun EqualizerScreen(
    presets: List<EqualizerPreset>,
    currentPreset: EqualizerPreset,
    currentBands: List<Float>,
    onSelectPreset: (EqualizerPreset) -> Unit,
    onAdjustBand: (Int, Float) -> Unit,
    onBack: () -> Unit,
    visualizerTheme: VisualizerTheme = VisualizerTheme.Default,
    modifier: Modifier = Modifier
) {
    // v2.36.0 竖屏：页 padding 32→16（v2.39.18 起统一由 pagePadding() 给出）
    Column(
        modifier = modifier.fillMaxSize().padding(pagePadding())
    ) {
        // 返回 + 标题
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BackButton(onClick = onBack)
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = stringResource(R.string.equalizer_title),
                color = NasMusicColors.TextPrimary,
                fontSize = FontSize.title()
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(FlatSpace.s1)
        ) {
            // 频谱可视化预览
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.home_spectrum_preview),
                        color = NasMusicColors.TextSecondary,
                        fontSize = FontSize.body(),
                        modifier = Modifier.padding(bottom = FlatSpace.s2)
                    )
                    VisualEqualizer(
                        isPlaying = true,
                        theme = visualizerTheme,
                        barCount = 24,
                        modifier = Modifier.fillMaxWidth().height(64.dp)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // 预设列表
            item {
                Text(
                    text = stringResource(R.string.equalizer_preset),
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.button(),
                    modifier = Modifier.padding(bottom = FlatSpace.s2)
                )
            }
items(presets, key = { it.name }) { preset ->
                val isSelected = currentPreset?.name == preset.name
                FocusableSurface(
                    onClick = { onSelectPreset(preset) },
                    // 选中 = 主色文字 + 左 3dp 指示条（无边框、无底色、无图标 —— FINAL-SPEC §4.12）
                    modifier = Modifier
                        .fillMaxWidth()
                        .flatFocusBar(visible = isSelected, color = NasMusicColors.Primary),
                    shape = FlatShape.sm,
                    animationDurationMs = FlatMotion.STANDARD,
                    contentColor = if (isSelected) NasMusicColors.Primary else NasMusicColors.TextPrimary,
                    pressedContainerColor = NasMusicColors.SurfaceVariant,
                    pressedContentColor = NasMusicColors.TextPrimary,
                    pressedScale = 0.96f,
                    focusBorderColor = NasMusicColors.FocusRing,
                    showFocusBorder = true,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s3),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(preset.displayNameRes),
                            color = LocalFocusableContentColor.current,
                            fontSize = FontSize.button(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            // 频段调节（仅在自定义预设时显示）
            if (currentBands.size >= 5) {
                item {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.equalizer_bands),
                        color = NasMusicColors.TextPrimary,
                        fontSize = FontSize.button(),
                        modifier = Modifier.padding(bottom = FlatSpace.s2)
                    )
                }
                // bandLabels 在 LazyListScope 中不可使用 remember，提前在 Composable 作用域中定义
                val bandLabels = listOf("31Hz", "63Hz", "125Hz", "250Hz", "500Hz", "1kHz", "2kHz", "4kHz", "8kHz", "16kHz")
                items(bandLabels.size) { index ->
                    val band = currentBands.getOrElse(index) { 0f }

                    // S05（2026-12-12 审查）：原来单一热区只能 +1dB 并环绕到 -10，
                    // 减增益要连按 17 次。拆成 −/+ 两个热区，coerceIn 不环绕。
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s2),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = bandLabels[index],
                            color = NasMusicColors.TextPrimary,
                            fontSize = FontSize.body(),
                            modifier = Modifier.width(60.dp)
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        FocusableSurface(onClick = { onAdjustBand(index, (band - 1f).coerceAtLeast(-10f)) }) {
                            Text(text = "−", color = NasMusicColors.Primary,
                                fontSize = FontSize.button(),
                                modifier = Modifier.padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s3))
                        }
                        val dbText = if (band > 0) "+${"%.1f".format(band)} dB"
                                     else "${"%.1f".format(band)} dB"
                        Text(
                            text = dbText,
                            color = if (band != 0f) NasMusicColors.Primary
                                    else NasMusicColors.TextSecondary,
                            fontSize = FontSize.button(),
                            modifier = Modifier.width(72.dp)
                        )
                        FocusableSurface(onClick = { onAdjustBand(index, (band + 1f).coerceAtMost(10f)) }) {
                            Text(text = "+", color = NasMusicColors.Primary,
                                fontSize = FontSize.button(),
                                modifier = Modifier.padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s3))
                        }
                    }
                }
            }
        }
    }
}
