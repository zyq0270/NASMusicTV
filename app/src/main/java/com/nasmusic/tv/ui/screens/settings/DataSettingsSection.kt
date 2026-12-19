package com.nasmusic.tv.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nasmusic.tv.R
import com.nasmusic.tv.data.model.BackupMessage
import com.nasmusic.tv.ui.screens.LibraryTab
import com.nasmusic.tv.data.model.QuickPickStat
import com.nasmusic.tv.util.BackupFileUtils
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.NasMusicColors
import com.nasmusic.tv.ui.theme.FlatSpace

/** 数据管理分区状态 */
data class DataSettingsState(
    val backupFiles: List<BackupFileUtils.BackupFile>,
    val backupMessage: BackupMessage?,
    /** 歌单导入（§4.4.2）：最近导入记录 + 导入结果消息 */
    val playlistImportHistory: List<com.nasmusic.tv.data.model.PlaylistImportHistoryItem> = emptyList(),
    val playlistImportMessage: BackupMessage? = null,
    /** 快捷选择统计（按类别分桶），用于设置页按类别分别展示 */
    val quickPickStats: List<QuickPickStat> = emptyList(),
    val quickPickCategories: List<String> = emptyList(),
)

/** 数据管理分区动作（删除确认弹窗由宿主持有，经 onDeleteRequested 上抛） */
data class DataSettingsActions(
    val onExportBackup: (() -> Unit)?,
    val onImportBackup: ((android.net.Uri) -> Unit)?,
    val onScanTransferBackup: (() -> Unit)?,
    /** 本地文件导入备份（SAF 选择器，所有设备都显示 —— 见 `LocalFilePicker` 的「不做能力探测」说明） */
    val onImportBackupFile: (() -> Unit)? = null,
    /** F2-1：打开播放统计面板 */
    val onOpenPlayStats: (() -> Unit)? = null,
    /** 歌单导入入口（扫码上传，launcher 由宿主持有；Android TV 无 DocumentsUI 时这是唯一入口） */
    val onImportPlaylistFile: (() -> Unit)? = null,
    /** 从本地文件导入歌单（SAF 选择器，与备份同一条「不做能力探测、一律显示」口径） */
    val onImportPlaylistLocalFile: (() -> Unit)? = null,
    /** 歌单同步：导出本地歌单到 SAF（JSON/M3U 由调用方选择） */
    val onExportPlaylist: (() -> Unit)? = null,
    /** 歌单同步：把当前 NAS 歌单显式拉取到本地 */
    val onPullPlaylist: (() -> Unit)? = null,
    /** 当前后端无读取能力时置灰，并显示具体原因。 */
    val playlistPullEnabled: Boolean = true,
    val playlistPullUnavailableReason: String? = null,
    /** 打开最近导入的歌单（跳「我的」页） */
    val onOpenImportedPlaylist: ((String) -> Unit)? = null,
    /** 消费导入结果消息（4s 自动） */
    val onConsumePlaylistImportMessage: (() -> Unit)? = null,
    /** 打开某类别的快捷选择统计明细 */
    val onOpenQuickPickStats: ((String) -> Unit)? = null,
)

/**
 * 数据管理分区（原 SettingsScreen DATA 分支，逻辑逐行搬迁；三卡构成见方案 §3.2 / Task 8）。
 *
 * ⚠️ Task 8 只做「裸 `Text` / `SubSectionTitle` 标题 → `SettingsGroupCard` 卡片头」。
 * ⚠️ 播放统计入口按方案 §3.2 从原第三位上移到分区**末尾独立成卡**（①备份与恢复
 * ②歌单导入 ③播放统计），其余行级排布与条件渲染逐行未动。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun DataSettingsSection(
    state: DataSettingsState,
    actions: DataSettingsActions,
    onDeleteRequested: (BackupFileUtils.BackupFile) -> Unit
) {
    Column {
        SectionTitle(stringResource(R.string.settings_data))
        Text(
            text = stringResource(R.string.settings_data_desc),
            color = NasMusicColors.TextSecondary,
            fontSize = FontSize.button(),
            modifier = Modifier.padding(bottom = FlatSpace.s4, start = FlatSpace.s1)
        )
        // 备份结果消息（导出 / 恢复）
        //
        // ⚠️ v2.36.2 从「备份文件列表**下方**」移到分区**最上方**（真机反馈「点恢复静默失败无提示」）：
        // 恢复入口在下方列表的每一行里，消息渲染在列表下方时会被挤到屏幕外
        // —— 加上 4s 自动消费，用户根本看不到（见 SettingsScreen 的 LaunchedEffect）。
        // 现在放在分区第一个元素，并配合 SettingsScreen 的「有新消息就滚到分区顶部」。
        if (state.backupMessage != null) {
            Text(
                text = state.backupMessage.text,
                color = if (state.backupMessage.isError)
                    NasMusicColors.Warning else NasMusicColors.Primary,
                fontSize = FontSize.button(),
                modifier = Modifier.padding(start = FlatSpace.s1, bottom = FlatSpace.s3)
            )
        }
        // 卡① 备份与恢复：导出、扫码传输、备份文件列表（方案 §3.2）
        SettingsGroupCard(title = stringResource(R.string.settings_group_backup)) {
            // 导出备份
            if (actions.onExportBackup != null) {
                SettingActionButton(
                    label = stringResource(R.string.settings_export_backup),
                    description = stringResource(R.string.settings_export_backup_desc),
                    onClick = { actions.onExportBackup?.invoke() },
                    trailing = Trail.Arrow,
                )
            }
            // 扫码传输（手机下载/上传备份）
            if (actions.onScanTransferBackup != null) {
                SettingActionButton(
                    label = stringResource(R.string.settings_scan_transfer),
                    description = stringResource(R.string.settings_scan_transfer_desc),
                    onClick = { actions.onScanTransferBackup?.invoke() },
                    trailing = Trail.Arrow,
                )
            }
            // 从本地文件导入：备份 json 已经在这台设备上（导出后拷回 / 别的设备传的）时，
            // 不必绕一圈扫码 —— 扫码页要求服务端进程一直活着，手机上一开浏览器 app 就进后台，
            // 会被系统冻结导致上传必然失败（v2.39.3 真机定位）。所有设备一律显示。
            if (actions.onImportBackupFile != null) {
                SettingActionButton(
                    label = stringResource(R.string.settings_import_backup_file),
                    description = stringResource(R.string.settings_import_backup_file_desc),
                    onClick = { actions.onImportBackupFile?.invoke() },
                    trailing = Trail.Arrow,
                )
            }
            // 备份文件列表
            Text(
                text = stringResource(R.string.settings_backup_list),
                color = NasMusicColors.Primary,
                fontSize = FontSize.subtitle(),
                modifier = Modifier.padding(bottom = FlatSpace.s2, start = FlatSpace.s1)
            )
            if (state.backupFiles.isEmpty()) {
                Text(
                    text = stringResource(R.string.settings_backup_empty),
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.body(),
                    modifier = Modifier.padding(start = FlatSpace.s1)
                )
            } else {
                state.backupFiles.forEach { file ->
                    BackupFileRow(
                        file = file,
                        onRestore = { actions.onImportBackup?.invoke(file.uri) },
                        onDelete = { onDeleteRequested(file) }
                    )
                }
            }
            // 从备份列表恢复（电视无系统文件选择器，恢复入口即上方备份文件列表）
            // ⚠️ 备份结果消息已上移到分区顶部，见上文 —— 不要在这里再加一份。
        }
        // 卡② 歌单导入：导入入口（方案 §3.2；2026-09-18 新增：§4.4.2）
        SettingsGroupCard(title = stringResource(R.string.settings_group_playlist_import)) {
            if (actions.onImportPlaylistFile != null) {
                SettingActionButton(
                    label = stringResource(R.string.settings_import_playlist),
                    description = stringResource(R.string.settings_import_playlist_desc),
                    onClick = { actions.onImportPlaylistFile?.invoke() },
                    trailing = Trail.Arrow,
                )
            }
            // 从本地文件导入歌单：与备份同理，扫码上传在本机上会被系统冻结进程而必然失败
            if (actions.onImportPlaylistLocalFile != null) {
                SettingActionButton(
                    label = stringResource(R.string.settings_import_playlist_local),
                    description = stringResource(R.string.settings_import_playlist_local_desc),
                    onClick = { actions.onImportPlaylistLocalFile?.invoke() },
                    trailing = Trail.Arrow,
                )
            }
            if (actions.onExportPlaylist != null) {
                SettingActionButton(
                    label = stringResource(R.string.settings_export_playlist),
                    description = stringResource(R.string.settings_export_playlist_desc),
                    onClick = { actions.onExportPlaylist?.invoke() },
                    trailing = Trail.Arrow,
                )
            }
            if (actions.onPullPlaylist != null) {
                SettingActionButton(
                    label = stringResource(R.string.settings_pull_playlist),
                    description = actions.playlistPullUnavailableReason
                        ?: stringResource(R.string.settings_pull_playlist_desc),
                    onClick = { actions.onPullPlaylist?.invoke() },
                    enabled = actions.playlistPullEnabled,
                    trailing = Trail.Arrow,
                )
            }
            // 导入结果消息
            if (state.playlistImportMessage != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = state.playlistImportMessage.text,
                    color = if (state.playlistImportMessage.isError)
                        NasMusicColors.Warning else NasMusicColors.Primary,
                    fontSize = FontSize.button(),
                    modifier = Modifier.padding(start = FlatSpace.s1)
                )
            }
        }
        // 卡②b 最近导入记录：**独立成卡**（无删除操作；点击打开 → 「我的」，2026-09-18 用户决策）。
        // 原来是卡②里一枚 `SubSectionTitle` + 列表 —— 卡中卡既破坏卡片边界，又是
        // `SubSectionTitle` 全仓最后一个调用点（T15 因此得以删除该组件）。
        if (state.playlistImportHistory.isNotEmpty()) {
            SettingsGroupCard(title = stringResource(R.string.settings_playlist_import_history)) {
                state.playlistImportHistory.forEach { item ->
                    ImportedPlaylistRow(
                        item = item,
                        onOpen = { actions.onOpenImportedPlaylist?.invoke(item.playlistId) }
                    )
                }
            }
        }
        // 卡③ 统计：播放统计入口 + 按类别分别统计的快捷选择入口
        SettingsGroupCard(title = stringResource(R.string.settings_group_stats)) {
            if (actions.onOpenPlayStats != null) {
                SettingActionButton(
                    label = stringResource(R.string.pstats_title),
                    description = stringResource(R.string.pstats_entry_desc),
                    onClick = { actions.onOpenPlayStats?.invoke() },
                    trailing = Trail.Arrow,
                )
            }
            // 快捷选择统计：与曲库各搜索 tab 一一对应，每类独立一行
            state.quickPickCategories.forEach { category ->
                val categoryStats = state.quickPickStats.filter { it.category == category }
                val itemCount = categoryStats.size
                val pickCount = categoryStats.sumOf { it.count }
                val label = runCatching { LibraryTab.valueOf(category).titleRes }
                    .getOrNull()?.let { stringResource(it) } ?: category
                val desc = if (itemCount == 0) {
                    stringResource(R.string.settings_qp_stats_empty)
                } else {
                    stringResource(R.string.settings_qp_stats_desc, itemCount, pickCount)
                }
                // ⛔ 不再在此处放「清除本类记录」按钮——明细页内已有同功能按钮，避免重复
                SettingActionButton(
                    label = label,
                    description = desc,
                    onClick = { actions.onOpenQuickPickStats?.invoke(category) },
                    trailing = Trail.Arrow,
                )
            }
            SettingsHint(text = stringResource(R.string.settings_quick_pick_hint))
        }
    }
}
