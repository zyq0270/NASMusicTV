package com.nasmusic.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nasmusic.tv.R
import com.nasmusic.tv.data.model.MusicSourceType
import com.nasmusic.tv.data.model.SearchHistoryItem
import com.nasmusic.tv.ui.screens.TextInputDialog
import com.nasmusic.tv.ui.theme.FlatIconSize
import com.nasmusic.tv.ui.theme.FlatShape
import com.nasmusic.tv.ui.theme.FlatSpace
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.NasMusicColors

/**
 * 全局搜索弹层（FINAL-SPEC §4.18 / §6.4 / E73）。
 *
 * ⛔ 弹层只做输入 / 来源过滤 / 最近搜索 / 关闭 —— **不显示结果、不带批量动作**。
 * 提交后由调用方切曲库 SONGS tab 并按 query 过滤（[MainViewModel.submitGlobalSearch]）。
 *
 * TV 端（[isTV]）：输入行改为可点击按钮，按 OK 打开 [TextInputDialog] ——
 * 复用其右侧二维码扫码输入（[com.nasmusic.tv.net.LocalInputServer]）、自制 D-pad 键盘与
 * 搜索历史建议（改版前曲库搜索弹窗即该组件；v2.40 扁平化改版改用 BasicTextField 后
 * 扫码输入入口丢失，此处恢复）。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun GlobalSearchDialog(
    open: Boolean,
    initialQuery: String,
    sources: Set<MusicSourceType>,
    history: List<SearchHistoryItem>,
    onToggleSource: (MusicSourceType) -> Unit,
    onEnableAllSources: () -> Unit,
    onSubmit: (query: String) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit,
    isTV: Boolean = false,
) {
    if (!open) return
    var query by remember(open, initialQuery) { mutableStateOf(initialQuery) }
    val focusRequester = remember { FocusRequester() }
    val tvInputFocusRequester = remember { FocusRequester() }
    // TV 端：按 OK 打开 TextInputDialog（二维码扫码 / 自制键盘 / 历史）；与 GlobalSearchDialog 互斥渲染，
    // 避免双 Dialog 叠加的焦点回归问题（LocalInputServer 同一时刻也只会有一个实例）。
    var showTvInput by remember(open) { mutableStateOf(false) }

    LaunchedEffect(open, showTvInput) {
        if (open && !showTvInput) {
            runCatching {
                if (isTV) tvInputFocusRequester.requestFocus()
                else focusRequester.requestFocus()
            }
        }
    }

    val submit = {
        val q = query.trim()
        if (q.isNotEmpty()) onSubmit(q)
    }

    if (isTV && showTvInput) {
        TextInputDialog(
            title = stringResource(R.string.common_search),
            hint = stringResource(R.string.library_search_placeholder),
            initialValue = query,
            onConfirm = { q ->
                showTvInput = false
                val trimmed = q.trim()
                if (trimmed.isNotEmpty()) {
                    query = trimmed
                    onSubmit(trimmed)
                }
            },
            onDismiss = { showTvInput = false },
            showQrCode = true,
            showHistory = true,
            historyItems = history,
            onHistorySelect = { q ->
                showTvInput = false
                // P5（2026-12-21 复审）：与 onConfirm 同口径写回 query。
                // 旧实现只 onSubmit(q) ⇒ 退回搜索弹层后输入行还是空的/旧词，
                // 用户以为没选上，再按一次 OK 又走一轮空提交。
                val picked = q.trim()
                if (picked.isNotEmpty()) {
                    query = picked
                    onSubmit(picked)
                }
            },
        )
        return
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(FlatSpace.s5),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .background(NasMusicColors.Surface, FlatShape.md)
                    .border(1.dp, NasMusicColors.Hairline, FlatShape.md)
                    .verticalScroll(rememberScrollState())
                    .padding(FlatSpace.s5),
                verticalArrangement = Arrangement.spacedBy(FlatSpace.s4),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.common_search),
                        color = NasMusicColors.TextPrimary,
                        fontSize = FontSize.subtitle(),
                        modifier = Modifier.weight(1f),
                    )
                    FocusableSurface(
                        onClick = onDismiss,
                        shape = FlatShape.sm,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.common_close),
                            tint = NasMusicColors.TextSecondary,
                            modifier = Modifier.padding(FlatSpace.s2).size(FlatIconSize.medium),
                        )
                    }
                }

                // 输入框：surface1 + 1px hairline；自动聚焦、Enter 提交
                if (isTV) {
                    // TV：整行是可点击输入行（按 OK 打开扫码 / 自制键盘输入弹窗）
                    FocusableSurface(
                        onClick = { showTvInput = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = FlatShape.sm,
                        contentColor = NasMusicColors.TextPrimary,
                        focusRequester = tvInputFocusRequester,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(NasMusicColors.Surface, FlatShape.sm)
                                .border(1.dp, NasMusicColors.Hairline, FlatShape.sm)
                                .padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s3),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = null,
                                tint = NasMusicColors.TextSecondary,
                                modifier = Modifier.size(FlatIconSize.medium),
                            )
                            Spacer(modifier = Modifier.width(FlatSpace.s2))
                            Text(
                                text = if (query.isEmpty()) {
                                    stringResource(R.string.library_search_placeholder)
                                } else {
                                    query
                                },
                                color = if (query.isEmpty()) NasMusicColors.TextSecondary else NasMusicColors.TextPrimary,
                                fontSize = FontSize.body(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(FlatSpace.s2))
                            Text(
                                text = stringResource(R.string.text_input_scan_code),
                                color = NasMusicColors.Primary,
                                fontSize = FontSize.small(),
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(NasMusicColors.Surface, FlatShape.sm)
                            .border(1.dp, NasMusicColors.Hairline, FlatShape.sm)
                            .padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s3),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = NasMusicColors.TextSecondary,
                            modifier = Modifier.size(FlatIconSize.medium),
                        )
                        Spacer(modifier = Modifier.width(FlatSpace.s2))
                        Box(modifier = Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.library_search_placeholder),
                                    color = NasMusicColors.TextSecondary,
                                    fontSize = FontSize.body(),
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = NasMusicColors.TextPrimary,
                                    fontSize = FontSize.body(),
                                ),
                                cursorBrush = SolidColor(NasMusicColors.Primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { submit() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester),
                            )
                        }
                    }
                }

                // 来源过滤 chip（5 源多选 + 全部一键点亮）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FlatSpace.s2),
                ) {
                    MusicSourceType.DEFAULT_SEARCH_SOURCES.forEach { source ->
                        val selected = source in sources
                        FocusableSurface(
                            onClick = { onToggleSource(source) },
                            modifier = Modifier.flatSelectedUnderline(
                                selected, NasMusicColors.Primary, horizontalInset = 12.dp
                            ),
                            shape = FlatShape.pill,
                            contentColor = if (selected) NasMusicColors.Primary else NasMusicColors.TextSecondary,
                        ) {
                            Text(
                                text = stringResource(source.displayNameRes),
                                color = if (selected) NasMusicColors.Primary else NasMusicColors.TextSecondary,
                                fontSize = FontSize.small(),
                                modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
                            )
                        }
                    }
                    FocusableSurface(
                        onClick = onEnableAllSources,
                        shape = FlatShape.pill,
                        contentColor = NasMusicColors.Primary,
                    ) {
                        Text(
                            text = stringResource(R.string.search_all_sources),
                            color = NasMusicColors.Primary,
                            fontSize = FontSize.small(),
                            modifier = Modifier.padding(horizontal = FlatSpace.s3, vertical = FlatSpace.s2),
                        )
                    }
                }

                // 最近搜索（最多 5 条）
                if (history.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.text_input_history_recent),
                            color = NasMusicColors.TextSecondary,
                            fontSize = FontSize.caption(),
                            modifier = Modifier.weight(1f),
                        )
                        FocusableSurface(onClick = onClearHistory, shape = FlatShape.sm) {
                            Text(
                                text = stringResource(R.string.common_clear),
                                color = NasMusicColors.TextSecondary,
                                fontSize = FontSize.caption(),
                                modifier = Modifier.padding(FlatSpace.s2),
                            )
                        }
                    }
                    history.take(5).forEach { item ->
                        FocusableSurface(
                            onClick = { onSubmit(item.query) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = FlatShape.sm,
                            contentColor = NasMusicColors.TextPrimary,
                        ) {
                            Text(
                                text = item.query,
                                color = NasMusicColors.TextPrimary,
                                fontSize = FontSize.body(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().padding(FlatSpace.s3),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    FocusableSurface(
                        onClick = { submit() },
                        shape = FlatShape.sm,
                        contentColor = NasMusicColors.Primary,
                    ) {
                        Text(
                            text = stringResource(R.string.common_search),
                            color = NasMusicColors.Primary,
                            fontSize = FontSize.button(),
                            modifier = Modifier.padding(horizontal = FlatSpace.s4, vertical = FlatSpace.s2),
                        )
                    }
                }
            }
        }
    }
}
