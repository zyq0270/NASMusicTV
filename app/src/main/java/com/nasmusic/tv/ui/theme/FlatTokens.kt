// app/src/main/java/com/nasmusic/tv/ui/theme/FlatTokens.kt
package com.nasmusic.tv.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * 扁平化风格令牌（唯一真源）—— FINAL-SPEC §2。
 *
 * ⛔ 业务文件不得再写圆角 / 间距 / 时长 / 焦点缩放的裸字面量。
 * ⛔ 本文件不新增颜色值：颜色来自 NasPalette（hairline / hairlineStrong；不新增 surface3）。
 * ⛔ 焦点固定描边：3dp 环 + 行左 3dp 条；无 halo、无缩放（v1.12 / E71）。
 */
object FlatShape {
    val none = RoundedCornerShape(0.dp)              // 通栏条、分隔
    val xs   = RoundedCornerShape(4.dp)              // 徽标、角标
    val sm   = RoundedCornerShape(8.dp)              // 按钮、输入、封面
    val md   = RoundedCornerShape(14.dp)             // 卡片、弹层（半径档，不属 4dp 栅格）
    val lg   = RoundedCornerShape(20.dp)             // 大容器（设置侧栏、对话框）
    val pill = RoundedCornerShape(percent = 50)      // 开关、chip、圆形头像
}

object FlatSpace {
    val s1 = 4.dp;  val s2 = 8.dp;  val s3 = 12.dp; val s4 = 16.dp
    val s5 = 24.dp; val s6 = 32.dp; val s7 = 48.dp; val s8 = 64.dp
}

object FlatMotion {
    const val INSTANT  = 90    // 按压反馈
    const val QUICK    = 150   // 焦点态切换
    const val STANDARD = 220   // tab 滑动、卡片展开
}

object FlatFocus {
    val ringWidth = 3.dp       // ⛔ 不降到 2dp（FocusIndicator.kt:78 实测结论）
    val barWidth  = 3.dp       // 列表行左指示条
    // ⛔ 不设 haloWidth / emphasisScale：固定描边、无柔光带、无缩放（v1.12 / E71）
}

object FlatIconSize {
    val small  = 16.dp
    val medium = 20.dp
    val large  = 24.dp
    val smallTv  = 20.dp
    val mediumTv = 25.dp
    val largeTv  = 30.dp
}

// ⛔ 不新增焦点强调分档枚举 / CompositionLocal / 运行时偏好（v1.12 / E71/E72）。
