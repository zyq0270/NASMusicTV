package com.nasmusic.tv.ui.screens.settings

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import com.nasmusic.tv.ui.theme.FlatShape
import com.nasmusic.tv.ui.theme.FlatSpace
import com.nasmusic.tv.ui.theme.FlatMotion

/**
 * 设置区尺寸与动效令牌（方案 §4.7）。
 *
 * 存在理由：同一语义此前各有 2–6 套取值（圆角 8 种、内边距 4 套、focusedScale 6 种、
 * 动画 4 种）。改任何一处只动这里，⛔ 不要在分区文件里写字面量。
 * 卡片外壳（`SettingsGroupCard`）用 `cardShape`，行用 `rowShape`，两级圆角不可互换 ——
 * 圆角一致 = 层级只靠明度与缩进区分，这正是 §4.1 的三阶明度阶梯成立的前提。
 *
 * 本文件**只放令牌定义**，⛔ 不放任何 composable（G7-A 的判据就是"分区文件里不再出现
 * 这些字面量"，令牌自身是唯一例外，靠这份点名清单豁免）。
 */
internal object SettingsTokens {
    val cardShape = FlatShape.md
    val rowShape = FlatShape.sm
    val chipShape = FlatShape.sm
    // 开关（§5.2，用户 2026-10-18 选定参考图中间那款）：轨道与滑块都是**完全圆端**，
    // 故半径 = 各自高度的一半；改高度必须同时改半径，否则不再是 stadium。
    val switchTrackShape = RoundedCornerShape(percent = 50)
    val switchThumbShape = RoundedCornerShape(percent = 50)

    val rowHPadding = FlatSpace.s5
    val rowVPadding = FlatSpace.s4
    val chipHPadding = FlatSpace.s4
    val chipVPadding = FlatSpace.s3

    val rowGap = 8.dp            // 卡内行间距
    val chipGap = FlatSpace.s3   // 同一行芯片之间（SettingsChipRow 用，§4.8）
    val cardGap = FlatSpace.s4   // 卡与卡间距（= SettingsGroupCard 的 bottom padding）
    val cardInnerHPadding = FlatSpace.s3

    // ↓ 开关几何：结构比例照抄参考图（滑块宽 = 轨道 50%、高 = 67%、描边 = 高的 3%），
    //   绝对尺寸由 TV 字号地板反推，推导过程与偏离记录见 §5.2
    val switchTrackWidth = 128.dp
    val switchTrackHeight = 36.dp
    val switchStroke = 1.dp
    val switchThumbInset = 6.dp          // 36 × 16.4% ≈ 5.9（参考图滑块上下各内缩 11px / 轨道高 67px）
    val switchThumbWidth = 58.dp         // 内宽 116 的 50%（参考图 49.7%）
    val switchThumbHeight = 24.dp        // 36 - 2×6
    val switchThumbTravel = 58.dp        // 内宽 116 - 滑块 58（= 滑块宽，行程恰好等于半宽）
    val chipMinWidth = 88.dp             // 芯片 wrap 后的下限，防同排宽度跳变（§4.8 A3）
    // ⛔ 这里**不再**有「值列固定宽」令牌（2026-11-12 真机反馈后删除）：
    //   旧 `infoValueWidth = 180.dp` 把长句压在窄条里折成三行（用户反馈「文字都堆在最后面…前面
    //   其实有很大的空间」）。⇒ 值列改**按比例分配**（标签 1 : 值 1.5 ＝ 40% / 60%），
    //   唯一实现在 `SettingsComponents.kt` 的 `SettingsLabelValueRow`，
    //   门禁见 `app/src/test/java/com/nasmusic/tv/ui/SettingsValueWidthGateTest.kt`。

    val focusScaleRow = 1.03f    // 整行瓦片
    val focusScaleChip = 1.06f   // 小尺寸可选项（芯片 / ± 按钮）
    val focusScaleDisabled = 1f  // 置灰不放大（有这条才不需要 Style-exempt，见 G7-A 判据）
    val pressScaleRow = 0.98f
    val pressScaleChip = 0.96f
    const val animMs = FlatMotion.STANDARD
}
