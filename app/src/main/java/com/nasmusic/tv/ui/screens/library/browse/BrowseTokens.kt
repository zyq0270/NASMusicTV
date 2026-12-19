package com.nasmusic.tv.ui.screens.library.browse

import androidx.compose.ui.unit.dp
import com.nasmusic.tv.ui.theme.FlatShape
import com.nasmusic.tv.ui.theme.FlatSpace
import com.nasmusic.tv.ui.theme.FlatMotion

/**
 * 曲库浏览卡片的尺寸与动效令牌（专辑 / 艺术家 / 流派 / 年代 共用）。
 *
 * 存在理由：专辑块与艺术家块原本是两份手抄参数 —— 卡片内边距 8/12dp、网格间距 12/10dp、
 * 文字左对齐/居中、歌曲数量的位置（封面右上角徽标 vs 名字下方正文行）各不相同，
 * 同一个页面里两种块看起来像来自两个 App。改任何一处只动这里，⛔ 不要在卡片文件里写字面量。
 *
 * 两级委托点：
 * - `MediaCardShell` —— 外壳参数块（形状 / 聚焦缩放 / 时长 / 三态配色）只写在那一个 composable 里
 * - `CoverCountBadge` —— 封面右上角数量徽标只写在那一个 composable 里
 *
 * 徽标有两种形状且不可互换：`countBadgeShape` 是**度量胶囊**（数字），
 * 来源标签走公共组件 `SourceBadge` 的 4dp 方角**标签**（文字），语义不同、不是漂移。
 */
internal object BrowseTokens {
    val cardShape = FlatShape.md
    val coverShape = FlatShape.sm
    val countBadgeShape = FlatShape.pill

    val cardPadding = FlatSpace.s2
    val coverTextGap = FlatSpace.s1
    val badgeInset = FlatSpace.s1
    val badgeHPadding = FlatSpace.s2
    val badgeVPadding = FlatSpace.s1
    val inlineGap = FlatSpace.s1

    val gridGap = FlatSpace.s3
    val headerCountGap = FlatSpace.s3
    val headerLetterStart = FlatSpace.s1
    val headerLetterTop = FlatSpace.s2
    val headerLetterBottom = FlatSpace.s1

    val focusScale = 1.06f
    const val animMs = FlatMotion.STANDARD
    const val focusedContainerAlpha = 0.2f
    const val badgeFillAlpha = 0.95f
}
