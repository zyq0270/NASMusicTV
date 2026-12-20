package com.nasmusic.tv.ui.components.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nasmusic.tv.ui.theme.NasMusicColors

/**
 * 统一专辑封面组件
 *
 * 封装 Coil 异步加载 + 加载失败时显示音乐符号 fallback + 加载中骨架占位。
 * 支持自定义尺寸和圆角，供 UnifiedSongRow 等组件复用。
 *
 * @param coverUrl 封面 URL（null 或空白时直接显示 fallback）
 * @param contentDescription 无障碍描述
 * @param size 封面尺寸（正方形）
 * @param cornerRadius 圆角半径
 * @param modifier 额外 Modifier
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun CoverImage(
    coverUrl: String?,
    contentDescription: String? = null,
    size: Dp = 92.dp,
    cornerRadius: Dp = 8.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(cornerRadius)
    // L2（第二轮）：URL 非空但加载失败时也要显示音乐符号。
    // 源码级核实（coil-compose 2.5.0 / AsyncImageKt 的 MethodParameters）：
    // - `error` 形参是 Painter?，⛔ 不是 @Composable lambda；
    // - `onLoading/onSuccess/onError` 是**非 composable** 回调，只能翻状态；
    // - `onState` 重载同样不是 composable 上下文，不能在其中调 CoverFallbackGlyph。
    // 因此由回调翻状态，真正的 ♪ 交给下面独立的 Box 覆盖层绘制。
    var loadFailed by remember(coverUrl) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(NasMusicColors.SurfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (!coverUrl.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(coverUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                // L4（2026-12-20 审查）：⛔ 不在 onLoading 里复位 —— crossfade / 重组期间
                // onLoading 会让已显示的 ♪ 先撤掉再重画（灰块闪一下）。只在成功时清失败态。
                onSuccess = { _ -> loadFailed = false },
                onError = { _ -> loadFailed = true },
            )
            if (loadFailed) {
                CoverFallbackGlyph(size)
            }
        } else {
            CoverFallbackGlyph(size)
        }
    }
}

/** 封面缺失/加载失败的统一音乐符号占位。 */
@Composable
private fun CoverFallbackGlyph(size: Dp) {
    Text(
        text = "\u266A",
        color = NasMusicColors.TextSecondary,
        fontSize = (size.value * 0.4f).sp
    )
}
