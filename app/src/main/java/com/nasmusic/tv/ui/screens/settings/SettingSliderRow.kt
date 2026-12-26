package com.nasmusic.tv.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.nasmusic.tv.data.model.VolumeBalance
import com.nasmusic.tv.ui.components.LocalFocusableContentColor
import com.nasmusic.tv.ui.components.isTVDevice
import com.nasmusic.tv.ui.theme.FlatShape
import com.nasmusic.tv.ui.theme.FlatSpace
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.NasMusicColors

/**
 * 设置页拉杆行（音量平衡目标响度；方案 §12.7.4）。
 *
 * TV：整行单一焦点，D-Pad 左右 ±1；手机：−/+ 触控按钮步进（AdjustButton 自带 48dp 触控热区）。
 * 轨道为细条（4dp）：底条 SurfaceVariant + 填充条 Primary；数值文本由调用方给出。
 */
@Composable
internal fun SettingSliderRow(
    label: String,
    hint: String,
    value: Int,
    range: IntRange = VolumeBalance.TARGET_MIN_LUFS..VolumeBalance.TARGET_MAX_LUFS,
    enabled: Boolean,
    valueText: String,
    valueSubText: String = "",
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tv = isTVDevice()
    fun step(delta: Int): Boolean {
        val next = (value + delta)
        if (next !in range || !enabled) return false
        onChange(next); return true
    }
    if (tv) {
        // 整行单一焦点：D-Pad 左右 ±1 LUFS；边界返回 false（不消费 ⇒ 焦点自然外移，同 VolumeControl.kt:94-124）
        // ⚠️ 委托 SettingsTile（G7-B 受检名单是 `*Section.kt` + `ImportedPlaylistRow.kt`
        //     ——本文件名 SettingSliderRow.kt 不在名单内，但口径上仍统一走 SettingsTile）；写入 modifier 的
        //     onPreviewKeyEvent 位于 FocusableSurface 内部 combinedClickable 之前 ⇒ 先收到按键
        //     （同 VolumeControl TV 形态的写法）
        SettingsTile(
            onClick = { },                 // TV OK 无操作（左右键才是主交互）
            enabled = enabled,
            modifier = modifier.fillMaxWidth().onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown) when (e.key) {
                    Key.DirectionLeft -> step(-1)
                    Key.DirectionRight -> step(+1)
                    else -> false
                } else false
            },
        ) {
            SliderBody(label, hint, value, range, valueText, valueSubText, enabled)
        }
    } else {
        Column(modifier.fillMaxWidth()) {
            Text(label, color = NasMusicColors.TextPrimary, fontSize = FontSize.button(),
                modifier = Modifier.padding(start = FlatSpace.s1))
            SettingsHint(hint)
            Row(Modifier.fillMaxWidth().padding(horizontal = FlatSpace.s1),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FlatSpace.s3)) {
                AdjustButton("-", onClick = { onChange(value - 1) }, enabled = enabled && value > range.first)
                Column(Modifier.weight(1f)) {
                    SliderTrack(value, range, enabled)
                    Text(valueText, color = NasMusicColors.Primary, fontSize = FontSize.small(),
                        modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)
                    // v1.15：派生副显示（百分比）——需求 R1「可用百分比」的 UI 落点
                    if (valueSubText.isNotEmpty()) {
                        Text(valueSubText, color = NasMusicColors.TextSecondary, fontSize = FontSize.small(),
                            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)
                    }
                }
                AdjustButton("+", onClick = { onChange(value + 1) }, enabled = enabled && value < range.last)
            }
        }
    }
}

/** TV 形态的行内容（与 SettingsTileBody 同排版）：标签 + 说明（左，权重 1）+ 轨道 + 右侧主色数值（+ 副行百分比）。 */
@Composable
private fun SliderBody(
    label: String,
    hint: String,
    value: Int,
    range: IntRange,
    valueText: String,
    valueSubText: String,
    enabled: Boolean,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = SettingsTokens.rowHPadding, vertical = SettingsTokens.rowVPadding)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, color = LocalFocusableContentColor.current, fontSize = FontSize.button())
                Text(hint, color = NasMusicColors.TextSecondary, fontSize = FontSize.small())
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(valueText, color = NasMusicColors.Primary, fontSize = FontSize.title())
                // v1.15：派生副显示（百分比）——需求 R1「可用百分比」的 UI 落点
                if (valueSubText.isNotEmpty()) {
                    Text(valueSubText, color = NasMusicColors.TextSecondary, fontSize = FontSize.small())
                }
            }
        }
        SliderTrack(value, range, enabled)
    }
}

/** 细轨道：底条（SurfaceVariant）+ 填充条（Primary），fill = (value − first) / (last − first)；禁用 alpha 0.4。数值文本由调用方显示，本组件不收 valueText。 */
@Composable
private fun SliderTrack(value: Int, range: IntRange, enabled: Boolean) {
    val frac = (value - range.first).toFloat() / (range.last - range.first)   // -23…-12 → 0…1
    Box(
        Modifier.fillMaxWidth()
            .height(4.dp)
            .clip(FlatShape.xs)
            .background(if (enabled) NasMusicColors.SurfaceVariant else NasMusicColors.SurfaceVariant.copy(alpha = 0.4f))
    ) {
        Box(
            Modifier.fillMaxWidth(frac.coerceIn(0f, 1f))
                .height(4.dp)
                .background(NasMusicColors.Primary, FlatShape.xs)
        )
    }
}
