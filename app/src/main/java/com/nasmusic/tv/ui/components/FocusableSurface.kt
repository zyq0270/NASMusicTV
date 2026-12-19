package com.nasmusic.tv.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.LocalContentColor
import com.nasmusic.tv.ui.theme.ButtonColors
import com.nasmusic.tv.ui.theme.FlatFocus
import com.nasmusic.tv.ui.theme.FlatMotion
import com.nasmusic.tv.ui.theme.FlatShape
import com.nasmusic.tv.ui.theme.LocalNasPalette
import com.nasmusic.tv.ui.theme.NasMusicColors
import com.nasmusic.tv.ui.theme.NasPalettes
import com.nasmusic.tv.util.AppLog

/**
 * 供 FocusableSurface 子组件读取的当前内容颜色
 */
// 默认值在非组合上下文求值 ⇒ 只能用固定深色常量（实际值由 FocusableSurface 在组合期提供）
val LocalFocusableContentColor = staticCompositionLocalOf { NasPalettes.Dark.textPrimary }

/**
 * 当前设备是否按 **TV** 处理。
 *
 * v2.36.0（方案 §0.3 / P2-39）：仅判 `android.software.leanback` 会漏掉部分电视盒子
 * （它们只声明 `android.hardware.type.television`）→ 两个 feature **任一命中**即视为 TV。
 *
 * 用途：把「焦点相关视觉」（缩放 / 边框 / 容器色 / 内容色）限制在真的有 D-Pad 的设备上。
 * 手机触摸会让 `Modifier.clickable` / `focusable()` 的节点获得焦点且**焦点会粘住**，
 * 若不区分设备，就会出现"点一下按钮永久放大 / 永久高亮"这类没有原因的视觉残留。
 *
 * ⚠️ 用 `remember` 缓存：`PackageManager.hasSystemFeature` 在低版本（本项目电视是
 * Android 5.1.1 / API 22）可能是一次 binder 调用，而本函数被 143 处 `FocusableSurface`
 * 以及 `UnifiedSongRow` / `RowActionButton`（**每个按钮一次**）在组合期调用 ——
 * 不缓存就是"每次重组每个按钮两次 IPC"。设备类型在进程生命周期内不会变，
 * 按 `Context` 缓存即可（Activity 重建 → 新 Context → 重新求值）。
 */
@Composable
fun isTVDevice(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        context.packageManager.run {
            hasSystemFeature("android.software.leanback") ||
                hasSystemFeature("android.hardware.type.television")
        }
    }
}

/**
 * 公共可点击 Surface 组件（TV / 手机双兼容）
 *
 * 扁平化后（FINAL-SPEC §6.3 / v1.12 E70/E71）默认就是**纯扁平控件**：
 * - 默认透明底、无边框、焦点不变色（[focusedContentColor] 默认回退 [contentColor]）
 * - 焦点固定 3dp 描边（`FocusIndicator.focusRing`，不含柔光带）
 * - **无缩放**：`focusedScale` / `pressedScale` 保留参数只为兼容调用点，固定 1f
 *
 * 统一管理：
 * - 焦点状态追踪（isFocused）
 * - 焦点边框（3dp FocusRing，仅按键导航显示）
 * - 可选的 FocusRequester 与启动时自动请求焦点
 * - 可选的焦点变化回调
 *
 * 触摸与遥控器双支持：
 * - 手机：`Modifier.clickable` 直接响应触摸点击 / 按下
 * - TV：D-Pad 聚焦（onFocusChanged 驱动焦点环），OK 键触发 clickable 的键盘点击
 *
 * @param onClick 点击回调
 * @param modifier 额外 Modifier（会附加在内部 Modifier 之前）
 * @param shape Surface 形状，默认 FlatShape.sm
 * @param focusedScale 获得焦点时的缩放比例（保留参数；固定 1f，不缩放）
 * @param animationDurationMs 过渡时长（保留参数；默认 FlatMotion.QUICK）
 * @param containerColor 默认容器颜色（默认透明）
 * @param focusedContainerColor 获得焦点时的容器颜色（默认透明，不填底）
 * @param contentColor 默认内容颜色
 * @param focusedContentColor 获得焦点时的内容颜色（默认不变色）
 * @param pressedScale 按下时的缩放比例（保留参数；固定 1f，不缩放）
 * @param pressedContainerColor 按下时的容器颜色（默认回退 containerColor）
 * @param pressedContentColor 按下时的内容颜色（默认回退 contentColor）
 * @param focusRequester 可选的 FocusRequester，用于外部主动请求焦点
 * @param requestFocusOnLaunch 是否在组件首次进入组合时自动请求焦点，默认 false
 * @param showFocusBorder 是否显示焦点边框，默认 true
 * @param focusBorderColor 焦点边框颜色，默认 NasMusicColors.FocusRing
 * @param focusBorderWidth 焦点环描边宽度，默认 FlatFocus.ringWidth（3dp）
 * @param onFocusChanged 焦点变化回调，参数为当前是否获得焦点
 * @param content 内容 Composable
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FocusableSurface(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    shape: Shape = FlatShape.sm,
    focusedScale: Float = 1f,
    animationDurationMs: Int = FlatMotion.QUICK,
    containerColor: Color = Color.Transparent,
    focusedContainerColor: Color = Color.Transparent,
    contentColor: Color = ButtonColors.DefaultContent,
    focusedContentColor: Color = contentColor,
    pressedScale: Float = 1f,
    pressedContainerColor: Color? = null,
    pressedContentColor: Color? = null,
    focusRequester: FocusRequester? = null,
    requestFocusOnLaunch: Boolean = false,
    showFocusBorder: Boolean = true,
    focusBorderColor: Color = NasMusicColors.FocusRing,
    focusBorderWidth: Dp = FlatFocus.ringWidth,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    content: @Composable () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val palette = LocalNasPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    // 是否应当显示焦点视觉（无触摸屏 / 电视 feature / 已用过方向键 —— 见 FocusIndicator.kt）
    val tvDevice = shouldShowFocusVisuals()

    if (requestFocusOnLaunch && focusRequester != null) {
        LaunchedEffect(Unit) {
            try {
                focusRequester.requestFocus()
            } catch (e: Exception) {
                AppLog.w("FocusableSurface", "requestFocus failed", e)
            }
        }
    }

    // ⚠️ v2.36.0（P2-34 + 竖屏体验修复）：**焦点态只在 TV 上成立**。
    // `Modifier.clickable` 的节点本身是可聚焦的，手指点一下就会让它获得焦点，且**焦点会粘住**
    // （直到点别处才移走）。手机上并没有 D-Pad，用户看不到也不理解"焦点"——
    // 若照搬 TV 的聚焦视觉，会得到三个莫名其妙的现象：
    //   ① 按钮被点过一次后**永久放大 8%**（P2-34 已修）；
    //   ② 点过的那一项**永久保持高亮容器色**（如底栏/顶栏图标）；
    //   ③ 点过的那一项**永久保持聚焦文字色**。
    // 因此把"焦点相关视觉"（缩放 / 焦点环 / 容器色 / 内容色）统一收敛到 [activeFocus]：
    // 只靠触摸的设备恒为 false，手机只保留 `pressed*`（按下瞬时反馈）。
    //
    // ⚠️ 判据用 [shouldShowFocusVisuals] 而**不是** `isTVDevice()`：后者纯靠
    // `hasSystemFeature(leanback / type.television)` 嗅探，在非 Google 认证的电视盒子上
    // 经常双双 false —— 那样会把缩放/焦点环/容器色/内容色**一次性全关掉**，
    // 用户就只能靠按确认键反推焦点在哪（真机反馈的原始现象）。
    val activeFocus = isFocused && tvDevice

    // v1.12 / E71：焦点与按压缩放全部取消（focusedScale / pressedScale 保留参数仅为兼容，
    // 固定 1f；不做 graphicsLayer 缩放；按压反馈走内容色/透明度）。
    // 容器色状态：按下 > 聚焦 > 默认
    val targetContainerColor = when {
        isPressed && pressedContainerColor != null -> pressedContainerColor
        activeFocus -> focusedContainerColor
        else -> containerColor
    }
    // 内容色状态：按下 > 聚焦 > 默认
    val targetContentColor = when {
        isPressed && pressedContentColor != null -> pressedContentColor
        activeFocus -> focusedContentColor
        else -> contentColor
    }
    // 浅色下 Surface(#FFFFFF) 与 Background(#F3F5F9) 仅 1.06:1，白卡贴浅底发平 ⇒ 描边补层级。
    // 深色下 Border 已由各页面自行使用，这里只在浅色且容器恰为 Surface 时加线。
    val showSurfaceOutline = palette.isLight && targetContainerColor == palette.surface

    Box(
        modifier = modifier
            .then(
                if (focusRequester != null) Modifier.focusRequester(focusRequester)
                else Modifier
            )
            .onFocusChanged {
                isFocused = it.isFocused
                onFocusChanged?.invoke(it.isFocused)
            }
            .background(targetContainerColor, shape)
            .then(
                if (showSurfaceOutline) Modifier.border(1.dp, palette.hairline, shape)
                else Modifier
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
            // ⛔⛔ 焦点环**必须放在链尾**（真机反馈「遥控器导航看不到焦点」的根因）：
            // Compose 绘制顺序 = 修饰符链顺序，越靠前越靠下。此前的写法是
            // `border(...)` → `background(...)`，于是**不透明容器色把焦点环整个盖住** ——
            // 只有容器色为 Color.Transparent 的少数组件侥幸可见，所有卡片/列表行
            // （containerColor = NasMusicColors.Surface）全部不可见。
            // 改用 focusRing()（固定 3dp 单层描边，落在边界之内 ⇒ 不遮挡卡片内文字；无柔光带）。
            .focusRing(
                shape = shape,
                color = focusBorderColor,
                visible = showFocusBorder && activeFocus,
                ringWidth = focusBorderWidth,
            )
    ) {
        // ⚠️ v2.36.0（竖屏「按钮看不清」根因修复）：
        // `androidx.tv.material3.LocalContentColor` 的默认值是 **`Color.Black`**
        // （`ContentColor.kt`：`compositionLocalOf { Color.Black }`），而
        // `Icon(tint = LocalContentColor.current)` 与 `Text(color = ... → LocalContentColor.current)`
        // 都会回退到它。本组件此前**只**提供自定义的 [LocalFocusableContentColor]，
        // 于是内部凡是没显式写 `tint =` / `color =` 的 `Icon` / `Text` 都画成了**黑色** ——
        // 在深色底（`Surface #162032`）上就是"看不清"，且这一现象**在 TV 上同样存在**
        // （黑字压在 `SurfaceVariant #1E2D42` 上几乎不可见）。
        // 这里按 Material `Surface` 的语义补上 `LocalContentColor`，让子组件能正确继承内容色。
        // 排查命令（新增组件后建议复跑）：
        //   grep -rn "Icon(" app/src/main/java | grep -v "tint"
        CompositionLocalProvider(
            LocalFocusableContentColor provides targetContentColor,
            LocalContentColor provides targetContentColor,
        ) {
            content()
        }
    }
}