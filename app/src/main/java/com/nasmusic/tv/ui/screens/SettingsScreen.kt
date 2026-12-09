package com.nasmusic.tv.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nasmusic.tv.R
import com.nasmusic.tv.data.model.AppSettings
import com.nasmusic.tv.data.model.BaiduFile
import com.nasmusic.tv.data.model.PlayMode
import com.nasmusic.tv.data.model.ThemeMode
import com.nasmusic.tv.data.model.VisualQuality
import com.nasmusic.tv.ui.components.BaiduDirPickerDialog
import com.nasmusic.tv.ui.components.ConfirmDialog
import com.nasmusic.tv.ui.components.FocusableSurface
import com.nasmusic.tv.ui.components.portraitTouchTarget
import com.nasmusic.tv.ui.components.responsiveDialogSize
import com.nasmusic.tv.ui.screens.netdisk.BaiduAuthDialog
import com.nasmusic.tv.ui.screens.settings.AboutSettingsSection
import com.nasmusic.tv.ui.screens.settings.AboutSettingsState
import com.nasmusic.tv.ui.screens.settings.CacheSettingsActions
import com.nasmusic.tv.ui.screens.settings.CacheSettingsSection
import com.nasmusic.tv.ui.screens.settings.CacheSettingsState
import com.nasmusic.tv.ui.screens.settings.DataSettingsActions
import com.nasmusic.tv.ui.screens.settings.DataSettingsSection
import com.nasmusic.tv.ui.screens.settings.DataSettingsState
import com.nasmusic.tv.ui.screens.settings.DownloadSettingsActions
import com.nasmusic.tv.ui.screens.settings.DownloadSettingsSection
import com.nasmusic.tv.ui.screens.settings.DownloadSettingsState
import com.nasmusic.tv.ui.screens.settings.GeneralSettingsActions
import com.nasmusic.tv.ui.screens.settings.GeneralSettingsSection
import com.nasmusic.tv.ui.screens.settings.GeneralSettingsState
import com.nasmusic.tv.ui.screens.settings.LyricsKaraokeActions
import com.nasmusic.tv.ui.screens.settings.LyricsKaraokeSettingsSection
import com.nasmusic.tv.ui.screens.settings.LyricsKaraokeSettingsState
import com.nasmusic.tv.ui.screens.settings.LogsSettingsActions
import com.nasmusic.tv.ui.screens.settings.LogsSettingsSection
import com.nasmusic.tv.ui.screens.settings.LogsSettingsState
import com.nasmusic.tv.ui.screens.settings.LxSubBlockActions
import com.nasmusic.tv.ui.screens.settings.LxSubBlockState
import com.nasmusic.tv.util.LogSnapshot
import com.nasmusic.tv.util.LogStore
import com.nasmusic.tv.ui.screens.settings.NetworkMusicDialogActions
import com.nasmusic.tv.ui.screens.settings.NetworkMusicSection
import com.nasmusic.tv.ui.screens.settings.NetworkMusicSettingsActions
import com.nasmusic.tv.ui.screens.settings.NetworkMusicSettingsState
import com.nasmusic.tv.ui.screens.settings.PlayerSettingsActions
import com.nasmusic.tv.ui.screens.settings.PlayerSettingsSection
import com.nasmusic.tv.ui.screens.settings.PlayerSettingsState
import com.nasmusic.tv.ui.screens.settings.PhotoWallRuntimeState
import com.nasmusic.tv.ui.screens.settings.PhotoWallSettingsActions
import com.nasmusic.tv.ui.screens.settings.PhotoWallSettingsSection
import com.nasmusic.tv.ui.screens.settings.PhotoWallSettingsState
import com.nasmusic.tv.ui.screens.settings.MusicSourceRow
import com.nasmusic.tv.ui.screens.settings.SourcesActions
import com.nasmusic.tv.ui.screens.settings.SourcesDialogActions
import com.nasmusic.tv.ui.screens.settings.SourcesSettingsSection
import com.nasmusic.tv.ui.screens.settings.SourcesSettingsState
import com.nasmusic.tv.ui.screens.settings.SettingsSection
import com.nasmusic.tv.ui.screens.settings.SettingsSectionBackHeader
import com.nasmusic.tv.ui.screens.settings.SettingsSectionList
import com.nasmusic.tv.ui.screens.settings.VisualEffectsActions
import com.nasmusic.tv.ui.screens.settings.VisualEffectsSettingsSection
import com.nasmusic.tv.ui.screens.settings.VisualEffectsSettingsState
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.LocalUiMode
import com.nasmusic.tv.ui.theme.pagePadding
import com.nasmusic.tv.ui.theme.NasMusicColors
import com.nasmusic.tv.ui.theme.UiMode

/**
 * 设置屏幕 — 左侧为导航侧边栏（settings-sidebar），右侧为具体选项（settings-content）
 *
 * R-2 拆分：各分区内容已迁至 ui/screens/settings/ 下的 Section Composable
 * （State/Actions data class 分组签名，W0 冻结版）；本文件仅保留侧栏导航、
 * 分区路由、对话框宿主与对外参数签名（AppRoot 引用不变）。
 *
 * v2.36.0：竖屏（`UiMode.PhonePortrait`）改为**两级页** —— 一级为分区列表、
 * 二级为分区内容全屏 + 返回头；`selectedSection` 状态由 `NavigationViewModel` 持有
 * （`AppRoot` 的 BACK handler 需要读它，方案 §6.2 / §8.7 / K2）。
 * TV 与手机横屏**保持现状左右分栏，零改动**（方案 §3.1 B1 硬规则）。
 */

// 全部 176 个原参数收敛进一个 data class（ dex 实测：指令数随参数数平方增长，
// 单方法带 176 参 = 450+ 寄存器 x 15000+ 指令必爆；收敛后 General/Router 只持 5 参）。
internal data class SettingsScreenParams(
    val settings: AppSettings,
    val onChangeThemeMode: (ThemeMode) -> Unit,
    val onToggleAutoPlayNext: (Boolean) -> Unit,
    val onChangePlayMode: (PlayMode) -> Unit,
    val onToggleCacheLyrics: (Boolean) -> Unit,
    val onToggleCacheCover: (Boolean) -> Unit,
    val onClearLyricsCache: (() -> Unit)? = null,
    val onClearCoverCache: (() -> Unit)? = null,
    val onClearMvCache: (() -> Unit)? = null,
    val onClearSeparationArtifacts: (() -> Unit)? = null,
    val onClearCoverUrlCache: (() -> Unit)? = null,
    val onClearExtractedCoverCache: (() -> Unit)? = null,
    /** v2.39.44：NAS 曲库缓存（重建进度 + 概况 + 两个动作） */
    val nasCacheRebuild: com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheRebuildState =
        com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheRebuildState.Idle,
    val nasCacheInfo: com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheInfo =
        com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheInfo(0L, 0, 0),
    val onRebuildNasCache: () -> Unit = {},
    val onClearNasCache: () -> Unit = {},
    val storageAvailableBytes: Long = 0L,
    val cacheLimits: com.nasmusic.tv.data.cache.CacheLimitsSnapshot = com.nasmusic.tv.data.cache.CacheLimits.current(),
    val offlinePolicy: com.nasmusic.tv.data.model.OfflinePolicy = com.nasmusic.tv.data.model.OfflinePolicy.OFF,
    val onSetCacheLimit: (suspend (com.nasmusic.tv.data.cache.CacheLimitKind, Int) -> Boolean)? = null,
    val onSetOfflinePolicy: ((com.nasmusic.tv.data.model.OfflinePolicy) -> Unit)? = null,
    val onOpenEqualizer: (() -> Unit)? = null,
    val onOpenPlayStats: (() -> Unit)? = null,
    val quickPickStats: List<com.nasmusic.tv.data.model.QuickPickStat> = emptyList(),
    val quickPickCategories: List<String> = emptyList(),
    val onOpenQuickPickStats: ((String) -> Unit)? = null,
    val crossfadeEnabled: Boolean = false,
    val crossfadeDurationSec: Int = 4,
    val onToggleCrossfade: (Boolean) -> Unit = {},
    val onChangeCrossfadeDuration: (Int) -> Unit = {},
    val seamlessMode: com.nasmusic.tv.data.model.SeamlessMode = com.nasmusic.tv.data.model.SeamlessMode.OFF,
    val onChangeSeamlessMode: (com.nasmusic.tv.data.model.SeamlessMode) -> Unit = {},
    val replayGainEnabled: Boolean = false,
    val onToggleReplayGain: (Boolean) -> Unit = {},
    val appVolume: Float = 1f,
    val onChangeAppVolume: (Float) -> Unit = {},
    val qualityTier: Int = 0,
    val onChangeQualityTier: (Int) -> Unit = {},
    val onClearQualityOverrides: (() -> Unit)? = null,
    val onChangeMetingApiBaseUrl: ((String) -> Unit)? = null,
    val mvApiBaseUrl: String = "",
    val onChangeMvApiBaseUrl: ((String) -> Unit)? = null,
    val lyricsKugouBaseUrl: String = "",
    val onChangeLyricsKugouBaseUrl: ((String) -> Unit)? = null,
    val lyricsNeteaseBaseUrl: String = "",
    val onChangeLyricsNeteaseBaseUrl: ((String) -> Unit)? = null,
    val jamendoClientId: String = "",
    val onChangeJamendoClientId: ((String) -> Unit)? = null,
    val coverFilterEnabled: Boolean = false,
    val coverFilterBlurRadius: Float = 8f,
    val coverFilterDarkOverlay: Float = 0.3f,
    val onToggleCoverFilter: (Boolean) -> Unit = {},
    val onChangeCoverBlurRadius: (Float) -> Unit = {},
    val onChangeCoverDarkOverlay: (Float) -> Unit = {},
    val weatherApiKey: String = "",
    val onChangeWeatherApiKey: ((String) -> Unit)? = null,
    val tencentMapKey: String = "",
    val onChangeTencentMapKey: ((String) -> Unit)? = null,
    val isNetworkTesting: Boolean = false,
    val networkTestStatus: String = "",
    val onRunNetworkProbe: () -> Unit = {},
    val fontAdjustment: Int = 0,
    val onChangeFontAdjustment: (Int) -> Unit = {},
    val language: String = "system",
    val onChangeLanguage: ((String) -> Unit)? = null,
    val separationMode: com.nasmusic.tv.player.SeparationMode = com.nasmusic.tv.player.SeparationMode.FAST,
    val onChangeSeparationMode: ((com.nasmusic.tv.player.SeparationMode) -> Unit)? = null,
    val karaokeDefaultVocalRemoval: Boolean = true,
    val onChangeKaraokeDefaultVocalRemoval: (Boolean) -> Unit = {},
    val downloadEnabled: Boolean = true,
    val autoDownloadOnPlay: Boolean = false,
    val autoDownloadLimit: Int = 50,
    val downloadLocation: String = "INTERNAL",
    val onToggleDownloadEnabled: ((Boolean) -> Unit)? = null,
    val onToggleAutoDownloadOnPlay: ((Boolean) -> Unit)? = null,
    val onChangeAutoDownloadLimit: ((Int) -> Unit)? = null,
    val onChangeDownloadLocation: ((String) -> Unit)? = null,
    val downloadCustomAvailable: Boolean = true,
    val downloadResolvedRootPath: String = "",
    val onClearAllDownloads: (() -> Unit)? = null,
    val downloadStats: com.nasmusic.tv.backend.download.DownloadStats = com.nasmusic.tv.backend.download.DownloadStats(),
    val exportState: com.nasmusic.tv.backend.export.ExportState = com.nasmusic.tv.backend.export.ExportState.Idle,
    val onExportToDevice: (() -> Unit)? = null,
    val onCancelExport: (() -> Unit)? = null,
    val onResetExportState: (() -> Unit)? = null,
    val modelDownloaded: Boolean = false,
    val modelDownloading: Boolean = false,
    val modelDownloadProgress: Float = 0f,
    val modelDownloadedMB: Long = 0L,
    val modelTotalMB: Long = 0L,
    val modelSizeMB: Double = 0.0,
    val modelDownloadError: String? = null,
    val modelPath: String = "",
    val hqErrorDetail: String? = null,
    val onDownloadModel: (() -> Unit)? = null,
    val onDeleteModel: (() -> Unit)? = null,
    val onRefreshModelStatus: (() -> Unit)? = null,
    val onScanTransferModel: (() -> Unit)? = null,
    val onImportModelFile: (() -> Unit)? = null,
    val lyricsFontScale: Float = 1f,
    val lyricsHighlightMode: com.nasmusic.tv.data.model.LyricsHighlightMode =
        com.nasmusic.tv.data.model.LyricsHighlightMode.LINE_BY_LINE,
    val onChangeLyricsFontScale: (Float) -> Unit = {},
    val onChangeLyricsHighlightMode: (com.nasmusic.tv.data.model.LyricsHighlightMode) -> Unit = {},
    val customModelUrl: String = "",
    val onChangeCustomModelUrl: ((String) -> Unit)? = null,
    val onResetCustomModelUrl: (() -> Unit)? = null,
    val visualizerQuality: VisualQuality = VisualQuality.Default,
    val onChangeVisualizerQuality: (VisualQuality) -> Unit = {},
    val equalizerPresetName: String = "",
    val backupFiles: List<com.nasmusic.tv.util.BackupFileUtils.BackupFile> = emptyList(),
    val backupMessage: com.nasmusic.tv.data.model.BackupMessage? = null,
    val onRefreshBackupFiles: (() -> Unit)? = null,
    val onExportBackup: (() -> Unit)? = null,
    val onImportBackup: ((Uri) -> Unit)? = null,
    val onDeleteBackup: ((Uri) -> Unit)? = null,
    val onConsumeBackupMessage: (() -> Unit)? = null,
    val onScanTransferBackup: (() -> Unit)? = null,
    val onImportBackupFile: (() -> Unit)? = null,
    val playlistImportHistory: List<com.nasmusic.tv.data.model.PlaylistImportHistoryItem> = emptyList(),
    val playlistImportMessage: com.nasmusic.tv.data.model.BackupMessage? = null,
    val onImportPlaylistFile: (() -> Unit)? = null,
    val onImportPlaylistLocalFile: (() -> Unit)? = null,
    val onExportPlaylist: (() -> Unit)? = null,
    val onPullPlaylist: (() -> Unit)? = null,
    val playlistPullEnabled: Boolean = true,
    val playlistPullUnavailableReason: String? = null,
    val onOpenImportedPlaylist: ((String) -> Unit)? = null,
    val onConsumePlaylistImportMessage: (() -> Unit)? = null,
    val serverConfig: com.nasmusic.tv.data.model.ServerConfig = com.nasmusic.tv.data.model.ServerConfig.Empty,
    val isConnected: Boolean = false,
    val serverDisplayName: String = "",
    val backendApiVersion: String = "Unknown",
    val apiVersions: List<com.nasmusic.tv.data.model.VersionInfo> = emptyList(),
    val isConnecting: Boolean = false,
    val onConnect: ((com.nasmusic.tv.data.model.ServerConfig) -> Unit)? = null,
    val onDisconnect: (() -> Unit)? = null,
    val baiduEnabled: Boolean = false,
    val baiduLoggedIn: Boolean = false,
    val baiduConnecting: Boolean = false,
    val baiduConnectionState: com.nasmusic.tv.ui.viewmodel.NetworkMusicViewModel.BaiduConnectionState = com.nasmusic.tv.ui.viewmodel.NetworkMusicViewModel.BaiduConnectionState.Off,
    val baiduDeviceCode: com.nasmusic.tv.backend.network.baidu.BaiduOAuthClient.DeviceCodeResult? = null,
    val baiduMusicRootDir: String = com.nasmusic.tv.backend.network.baidu.BaiduNetdiskConfig.APP_DIR,
    val baiduMvDir: String? = null,
    val baiduIndexScanned: Int = 0,
    val baiduIndexScanning: Boolean = false,
    val baiduApicExtracting: Boolean = false,
    val baiduApicExtracted: Int = 0,
    val baiduApicTotal: Int = 0,
    val onToggleBaiduEnabled: ((Boolean) -> Unit)? = null,
    val onStartBaiduDeviceCode: (() -> Unit)? = null,
    val onCancelBaiduDeviceCode: (() -> Unit)? = null,
    val onLogoutBaidu: (() -> Unit)? = null,
    val onChangeBaiduMusicRootDir: ((String) -> Unit)? = null,
    val onChangeBaiduMvDir: ((String?) -> Unit)? = null,
    val onListBaiduDirs: (suspend (String) -> List<BaiduFile>)? = null,
    val onRebuildBaiduIndex: (() -> Unit)? = null,
    val onNavigateToServerConnect: (() -> Unit)? = null,
    val onChangeDefaultNetworkSource: (String) -> Unit = {},
    val onToggleSourceEnabled: (String, Boolean) -> Unit = { _, _ -> },
    val networkPlatformKey: String = com.nasmusic.tv.data.model.MusicSource.DEFAULT_API_KEY,
    val lxSubBlock: LxSubBlockState = LxSubBlockState(),
    val lxActions: LxSubBlockActions = LxSubBlockActions(),
    val selectedSection: SettingsSection? = null,
    val onOpenSection: (SettingsSection) -> Unit = {},
    val onCloseSection: () -> Unit = {},
    val screenOrientation: String = "auto",
    val onChangeScreenOrientation: ((String) -> Unit)? = null,
    val focusHighlightEnabled: Boolean = true,
    val onChangeFocusHighlight: ((Boolean) -> Unit)? = null,
    val photoWallActions: PhotoWallSettingsActions = PhotoWallSettingsActions(),
    val photoWallRuntime: PhotoWallRuntimeState = PhotoWallRuntimeState(),
    val localMusicLibraryCount: Int = 0,
    val onSetLocalMusicEnabled: (Boolean) -> Unit = {},
    val onRescanLocalMusic: () -> Unit = {},
    val logs: LogSnapshot = LogSnapshot(),
    val onRefreshLogs: () -> Unit = {},
    val onClearLogs: () -> Unit = {},
    val logsMinLevel: String = LogStore.LEVEL_DEBUG,
    val onSelectLogsMinLevel: (String) -> Unit = {},
    val modifier: Modifier = Modifier
)

// 老 ART（Android 5.1）VerifyError 拆分（2026-12-02）：原单一 SettingsScreen
// 439 寄存器 x 17636 指令超旧验证器上限（dexdump 实测，进设置页即崩）
// => 176 参收敛进 SettingsScreenParams；SettingsScreenGeneral 只持状态与 Row 骨架；
// 五个头部分区搬进 SettingsXxxSection、七个尾部分区搬进 SettingsScreenNetworkTail /
// SettingsScreenDataTail、侧栏搬进 SettingsSidebar、右栏 when 搬进 SettingsSectionRouter，
// 布局顺序与取值零改动。
@OptIn(
    ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)
@Composable
internal fun SettingsScreenGeneral(
    params: SettingsScreenParams,
) {
var activeSection by remember { mutableStateOf(SettingsSection.GENERAL) }
    // 结果消息的屏幕级落点：分区内那一行会被列表滚动甩出视野（真机上「导入成功却毫无提示」
    // 就是这么来的），同一条消息还必须进 Toast —— 见 BackupResultVisibilityGateTest
    val toastContext = LocalContext.current.applicationContext
    // 竖屏只认 PhonePortrait；TV 与手机横屏走现状两栏（B1 硬规则）
    val isPortraitPhone = LocalUiMode.current == UiMode.PhonePortrait
    // 分区路由主体：竖屏用 navVM 的 params.selectedSection（非空时才会渲染内容），否则用两栏的 activeSection
    val displaySection: SettingsSection = if (isPortraitPhone) {
        params.selectedSection ?: SettingsSection.GENERAL
    } else {
        activeSection
    }
    // 双形态状态统一（2026-10-06）：竖屏选中分区（navVM 持久）后，横屏/TV 的局部
    // activeSection 跟随同步 ⇒ 竖屏二级页 → 旋转/切横屏时侧栏高亮与内容不丢分区。
    // ⛔ 反向不行：activeSection 是两栏局部状态，**不写回 navVM.settingsSection**——
    //    TV 端 settingsSection 恒为 null（AppRoot BACK 语义约束，见 AppRoot.kt:229 注释）。
    //    params.selectedSection 为 null（一级列表）时不覆盖，保留横屏上次停留分区。
    LaunchedEffect(params.selectedSection) {
        if (params.selectedSection != null) activeSection = params.selectedSection
    }

    // D-Pad 焦点修复：内容区按左键移回左侧导航栏
    // 根因：右侧内容区（LazyColumn）与左侧导航栏（verticalScroll Column）是两个独立滚动容器，
    // 播放设置等内容超长（整段为单个 LazyColumn item，含多组横排按钮）时，
    // 系统几何查找无法从内容区内部"走出"到左栏——表现为按左键焦点卡住或原地不动。
    // 方案：内容区声明为 focusGroup，向左越界（exit）时强制聚焦左侧导航栏当前分区项。
    // 每个分区项持有自己的 FocusRequester；activeSection 变化时重新解析目标项。
    val navFocusRequesters = remember { mutableMapOf<SettingsSection, FocusRequester>() }
    // ⚠️ G3 接线门禁（SettingsSectionWiringGateTest）要求每个分区在 SettingsScreen 里
    //    以 `SettingsSection.X` 字面出现 ≥2 次（when 分支 + 这里）。上面的泛型
    //    `entries.forEach` 不产字面 ⇒ 这里显式列举，新增枚举值漏登记会被门禁抓住。
    //    ⛔ 不要改回 entries.forEach：那会让门禁对每个新分区退化成「只剩 when 一处」。
    listOf(
        SettingsSection.GENERAL,
        SettingsSection.PLAYBACK,
        SettingsSection.LYRICS_KARAOKE,
        SettingsSection.VISUAL_EFFECTS,
        SettingsSection.PHOTO_WALL,
        SettingsSection.SOURCES,
        SettingsSection.DOWNLOAD,
        SettingsSection.CACHE,
        SettingsSection.NETWORK,
        SettingsSection.DATA,
        SettingsSection.ABOUT,
        SettingsSection.LOGS,
    ).forEach { section ->
        navFocusRequesters.getOrPut(section) { remember { FocusRequester() } }
    }

    // T16（方案 §5.3）：端点/文本编辑对话框的**唯一**运行状态。
    // 原 7 个端点/Key `show*Dialog` 布尔（Meting/MV/天气/歌词×2/Jamendo/自定义模型源）
    // 与 3 个 error 幽灵状态（metingUrlError / mvUrlError / lyricsUrlError —— 只写不读，
    // 校验失败的真实反馈只有「对话框不关」）随收敛删除；打开对话框 = 构造一个
    // [EndpointEditor]，确认/取消逻辑整体搬进它的 onConfirm。
    // 百度目录的文本回退分支同样走本宿主（目录树形态仍由 showBaidu*Dialog 布尔承载）。
    val sectionListState = rememberLazyListState()

    Row(
        modifier = params.modifier.fillMaxSize().padding(pagePadding(uniform = true))
    ) {
            SettingsSidebar(
                activeSection = activeSection,
                onSelectSection = { activeSection = it },
                navFocusRequesters = navFocusRequesters,
            )

        // --- 右侧：具体设置项（R-2：各分区已迁至 settings/ 子包，按域组装 State/Actions）---
        // v2.36.0 竖屏两级页（方案 §4.6）：
        //   一级（params.selectedSection == null）→ 分区列表
        //   二级（非 null）→ 返回头 + 单列分区内容（复用下方同一份 when 实现）
        if (isPortraitPhone && params.selectedSection == null) {
            SettingsSectionList(onPick = params.onOpenSection)
        } else {
            SettingsSectionRouter(
                params = params,
                displaySection = displaySection,
                sectionListState = sectionListState,
                navFocusRequesters = navFocusRequesters,
                activeSection = activeSection,
            )
        }
    }
}

@OptIn(
    ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)
@Composable
internal fun SettingsSidebar(
    activeSection: SettingsSection,
    onSelectSection: (SettingsSection) -> Unit,
    navFocusRequesters: Map<SettingsSection, FocusRequester>,
) {
    val isPortraitPhone = LocalUiMode.current == UiMode.PhonePortrait
// --- 左侧：侧边导航栏（bg2 Surface 背景）---
// v2.36.0：竖屏两级页不显示侧栏（改为分区列表 → 二级全屏内容）
if (!isPortraitPhone) {
Column(
    modifier = Modifier
        .width(240.dp)
        .fillMaxHeight()
        .clip(RoundedCornerShape(20.dp))
        .background(NasMusicColors.Surface)
        .padding(20.dp)
        .verticalScroll(rememberScrollState())
) {
    // 头部
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 16.dp)) {
        Box(
            modifier = Modifier.size(32.dp).background(
                NasMusicColors.Primary,
                shape = RoundedCornerShape(8.dp)
            ),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = Icons.Default.Settings, contentDescription = null, tint = NasMusicColors.TextPrimary, modifier = Modifier.size(18.dp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(text = stringResource(R.string.nav_settings), color = NasMusicColors.TextPrimary, fontSize = FontSize.title())
    }

    Spacer(modifier = Modifier.height(12.dp))

    SettingsSection.entries.forEach { section ->
        val selected = section == activeSection
        FocusableSurface(
            onClick = { onSelectSection(section) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .focusRequester(navFocusRequesters.getValue(section)),
            shape = RoundedCornerShape(12.dp),
            focusedScale = 1.08f,
            animationDurationMs = 250,
            containerColor = if (selected) NasMusicColors.Primary.copy(alpha = 0.18f) else Color.Transparent,
            contentColor = if (selected) NasMusicColors.Primary else NasMusicColors.TextPrimary,
            focusedContainerColor = if (selected) NasMusicColors.Primary.copy(alpha = 0.3f) else NasMusicColors.SurfaceVariant,
            focusedContentColor = if (selected) NasMusicColors.Primary else NasMusicColors.TextPrimary,
            pressedScale = 0.97f
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(imageVector = section.icon, contentDescription = null, tint = if (selected) NasMusicColors.Primary else NasMusicColors.TextPrimary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Text(text = stringResource(section.titleRes), color = if (selected) NasMusicColors.Primary else NasMusicColors.TextPrimary, fontSize = FontSize.button())
            }
        }
    }
}
} // if (!isPortraitPhone) 侧栏结束
}

@OptIn(
    ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)
@Composable
internal fun SettingsSectionRouter(
    params: SettingsScreenParams,
    displaySection: SettingsSection,
    sectionListState: LazyListState,
    navFocusRequesters: Map<SettingsSection, FocusRequester>,
    activeSection: SettingsSection,
) {
    val isPortraitPhone = LocalUiMode.current == UiMode.PhonePortrait
    var endpointEditor by remember { mutableStateOf<EndpointEditor?>(null) }
    Row(Modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
    if (isPortraitPhone) {
        SettingsSectionBackHeader(section = displaySection, onBack = params.onCloseSection)
    }
    // focusGroup + 左向 exit 重定向：任何分区内容按左键无法继续左移时，焦点回到导航栏当前分区项
    LazyColumn(
        // v2.36.2：备份结果消息出现在分区顶部时滚回顶部（见上方 LaunchedEffect）
        state = sectionListState,
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .padding(start = if (isPortraitPhone) 0.dp else 24.dp)
            .focusGroup()
            .focusProperties {
                exit = {
                    if (it == FocusDirection.Left) {
                        if (!isPortraitPhone) navFocusRequesters.getValue(activeSection).requestFocus()
                        FocusRequester.Default
                    } else {
                        FocusRequester.Default
                    }
                }
            }
    ) {
        when (displaySection) {
                SettingsSection.GENERAL -> item {
            SettingsGeneralSection(
                settings = params.settings,
                onChangeThemeMode = params.onChangeThemeMode,
                fontAdjustment = params.fontAdjustment,
                onChangeFontAdjustment = params.onChangeFontAdjustment,
                language = params.language,
                onChangeLanguage = params.onChangeLanguage,
                screenOrientation = params.screenOrientation,
                onChangeScreenOrientation = params.onChangeScreenOrientation,
                focusHighlightEnabled = params.focusHighlightEnabled,
                onChangeFocusHighlight = params.onChangeFocusHighlight,
            )
                }
                SettingsSection.PLAYBACK -> item {
            SettingsPlaybackSection(
                settings = params.settings,
                onToggleAutoPlayNext = params.onToggleAutoPlayNext,
                onChangePlayMode = params.onChangePlayMode,
                onOpenEqualizer = params.onOpenEqualizer,
                crossfadeEnabled = params.crossfadeEnabled,
                crossfadeDurationSec = params.crossfadeDurationSec,
                onToggleCrossfade = params.onToggleCrossfade,
                onChangeCrossfadeDuration = params.onChangeCrossfadeDuration,
                seamlessMode = params.seamlessMode,
                onChangeSeamlessMode = params.onChangeSeamlessMode,
                replayGainEnabled = params.replayGainEnabled,
                onToggleReplayGain = params.onToggleReplayGain,
                appVolume = params.appVolume,
                onChangeAppVolume = params.onChangeAppVolume,
                qualityTier = params.qualityTier,
                onChangeQualityTier = params.onChangeQualityTier,
                onClearQualityOverrides = params.onClearQualityOverrides,
                equalizerPresetName = params.equalizerPresetName,
            )
                }
                SettingsSection.PHOTO_WALL -> item {
            SettingsPhotoWallSection(
                settings = params.settings,
                isConnected = params.isConnected,
                photoWallActions = params.photoWallActions,
                photoWallRuntime = params.photoWallRuntime,
            )
                }
                SettingsSection.LYRICS_KARAOKE -> item {
            SettingsLyricsKaraokeSection(
                settings = params.settings,
                separationMode = params.separationMode,
                onChangeSeparationMode = params.onChangeSeparationMode,
                karaokeDefaultVocalRemoval = params.karaokeDefaultVocalRemoval,
                onChangeKaraokeDefaultVocalRemoval = params.onChangeKaraokeDefaultVocalRemoval,
                modelDownloaded = params.modelDownloaded,
                modelDownloading = params.modelDownloading,
                modelDownloadProgress = params.modelDownloadProgress,
                modelDownloadedMB = params.modelDownloadedMB,
                modelTotalMB = params.modelTotalMB,
                modelSizeMB = params.modelSizeMB,
                modelDownloadError = params.modelDownloadError,
                modelPath = params.modelPath,
                hqErrorDetail = params.hqErrorDetail,
                onDownloadModel = params.onDownloadModel,
                onDeleteModel = params.onDeleteModel,
                onScanTransferModel = params.onScanTransferModel,
                onImportModelFile = params.onImportModelFile,
                lyricsFontScale = params.lyricsFontScale,
                lyricsHighlightMode = params.lyricsHighlightMode,
                onChangeLyricsFontScale = params.onChangeLyricsFontScale,
                onChangeLyricsHighlightMode = params.onChangeLyricsHighlightMode,
                customModelUrl = params.customModelUrl,
                onChangeCustomModelUrl = params.onChangeCustomModelUrl,
                onResetCustomModelUrl = params.onResetCustomModelUrl,
                endpointEditor = endpointEditor,
                onEndpointEditorChange = { endpointEditor = it },
            )
                }
                SettingsSection.VISUAL_EFFECTS -> item {
            SettingsVisualEffectsSection(
                settings = params.settings,
                coverFilterEnabled = params.coverFilterEnabled,
                coverFilterBlurRadius = params.coverFilterBlurRadius,
                coverFilterDarkOverlay = params.coverFilterDarkOverlay,
                onToggleCoverFilter = params.onToggleCoverFilter,
                onChangeCoverBlurRadius = params.onChangeCoverBlurRadius,
                onChangeCoverDarkOverlay = params.onChangeCoverDarkOverlay,
                visualizerQuality = params.visualizerQuality,
                onChangeVisualizerQuality = params.onChangeVisualizerQuality,
            )
                }
                SettingsSection.SOURCES -> item {
            SettingsScreenNetworkTail(
                settings = params.settings,
                onChangeMetingApiBaseUrl = params.onChangeMetingApiBaseUrl,
                mvApiBaseUrl = params.mvApiBaseUrl,
                onChangeMvApiBaseUrl = params.onChangeMvApiBaseUrl,
                lyricsKugouBaseUrl = params.lyricsKugouBaseUrl,
                onChangeLyricsKugouBaseUrl = params.onChangeLyricsKugouBaseUrl,
                lyricsNeteaseBaseUrl = params.lyricsNeteaseBaseUrl,
                onChangeLyricsNeteaseBaseUrl = params.onChangeLyricsNeteaseBaseUrl,
                jamendoClientId = params.jamendoClientId,
                onChangeJamendoClientId = params.onChangeJamendoClientId,
                weatherApiKey = params.weatherApiKey,
                onChangeWeatherApiKey = params.onChangeWeatherApiKey,
                tencentMapKey = params.tencentMapKey,
                onChangeTencentMapKey = params.onChangeTencentMapKey,
                isNetworkTesting = params.isNetworkTesting,
                networkTestStatus = params.networkTestStatus,
                onRunNetworkProbe = params.onRunNetworkProbe,
                isConnected = params.isConnected,
                serverDisplayName = params.serverDisplayName,
                backendApiVersion = params.backendApiVersion,
                apiVersions = params.apiVersions,
                onDisconnect = params.onDisconnect,
                baiduEnabled = params.baiduEnabled,
                baiduLoggedIn = params.baiduLoggedIn,
                baiduConnectionState = params.baiduConnectionState,
                baiduDeviceCode = params.baiduDeviceCode,
                baiduMusicRootDir = params.baiduMusicRootDir,
                baiduMvDir = params.baiduMvDir,
                baiduIndexScanned = params.baiduIndexScanned,
                baiduIndexScanning = params.baiduIndexScanning,
                baiduApicExtracting = params.baiduApicExtracting,
                baiduApicExtracted = params.baiduApicExtracted,
                baiduApicTotal = params.baiduApicTotal,
                onToggleBaiduEnabled = params.onToggleBaiduEnabled,
                onStartBaiduDeviceCode = params.onStartBaiduDeviceCode,
                onCancelBaiduDeviceCode = params.onCancelBaiduDeviceCode,
                onLogoutBaidu = params.onLogoutBaidu,
                onChangeBaiduMusicRootDir = params.onChangeBaiduMusicRootDir,
                onChangeBaiduMvDir = params.onChangeBaiduMvDir,
                onListBaiduDirs = params.onListBaiduDirs,
                onRebuildBaiduIndex = params.onRebuildBaiduIndex,
                onNavigateToServerConnect = params.onNavigateToServerConnect,
                onChangeDefaultNetworkSource = params.onChangeDefaultNetworkSource,
                onToggleSourceEnabled = params.onToggleSourceEnabled,
                networkPlatformKey = params.networkPlatformKey,
                lxSubBlock = params.lxSubBlock,
                lxActions = params.lxActions,
                localMusicLibraryCount = params.localMusicLibraryCount,
                onSetLocalMusicEnabled = params.onSetLocalMusicEnabled,
                onRescanLocalMusic = params.onRescanLocalMusic,
                nasCacheRebuild = params.nasCacheRebuild,
                nasCacheInfo = params.nasCacheInfo,
                onRebuildNasCache = params.onRebuildNasCache,
                onClearNasCache = params.onClearNasCache,
                displaySection = displaySection,
                endpointEditor = endpointEditor,
                onEndpointEditorChange = { endpointEditor = it },
            )
                }
                SettingsSection.DOWNLOAD -> item {
            SettingsScreenDataTail(
                settings = params.settings,
                onToggleCacheLyrics = params.onToggleCacheLyrics,
                onToggleCacheCover = params.onToggleCacheCover,
                onClearLyricsCache = params.onClearLyricsCache,
                onClearCoverCache = params.onClearCoverCache,
                onClearMvCache = params.onClearMvCache,
                onClearSeparationArtifacts = params.onClearSeparationArtifacts,
                onClearCoverUrlCache = params.onClearCoverUrlCache,
                onClearExtractedCoverCache = params.onClearExtractedCoverCache,
                storageAvailableBytes = params.storageAvailableBytes,
                cacheLimits = params.cacheLimits,
                offlinePolicy = params.offlinePolicy,
                onSetCacheLimit = params.onSetCacheLimit,
                onSetOfflinePolicy = params.onSetOfflinePolicy,
                onOpenPlayStats = params.onOpenPlayStats,
                quickPickStats = params.quickPickStats,
                quickPickCategories = params.quickPickCategories,
                onOpenQuickPickStats = params.onOpenQuickPickStats,
                downloadEnabled = params.downloadEnabled,
                autoDownloadOnPlay = params.autoDownloadOnPlay,
                autoDownloadLimit = params.autoDownloadLimit,
                downloadLocation = params.downloadLocation,
                onToggleDownloadEnabled = params.onToggleDownloadEnabled,
                onToggleAutoDownloadOnPlay = params.onToggleAutoDownloadOnPlay,
                onChangeAutoDownloadLimit = params.onChangeAutoDownloadLimit,
                onChangeDownloadLocation = params.onChangeDownloadLocation,
                downloadCustomAvailable = params.downloadCustomAvailable,
                downloadResolvedRootPath = params.downloadResolvedRootPath,
                onClearAllDownloads = params.onClearAllDownloads,
                downloadStats = params.downloadStats,
                exportState = params.exportState,
                onExportToDevice = params.onExportToDevice,
                onCancelExport = params.onCancelExport,
                onResetExportState = params.onResetExportState,
                backupFiles = params.backupFiles,
                backupMessage = params.backupMessage,
                onRefreshBackupFiles = params.onRefreshBackupFiles,
                onExportBackup = params.onExportBackup,
                onImportBackup = params.onImportBackup,
                onDeleteBackup = params.onDeleteBackup,
                onConsumeBackupMessage = params.onConsumeBackupMessage,
                onScanTransferBackup = params.onScanTransferBackup,
                onImportBackupFile = params.onImportBackupFile,
                playlistImportHistory = params.playlistImportHistory,
                playlistImportMessage = params.playlistImportMessage,
                onImportPlaylistFile = params.onImportPlaylistFile,
                onImportPlaylistLocalFile = params.onImportPlaylistLocalFile,
                onExportPlaylist = params.onExportPlaylist,
                onPullPlaylist = params.onPullPlaylist,
                playlistPullEnabled = params.playlistPullEnabled,
                playlistPullUnavailableReason = params.playlistPullUnavailableReason,
                onOpenImportedPlaylist = params.onOpenImportedPlaylist,
                onConsumePlaylistImportMessage = params.onConsumePlaylistImportMessage,
                selectedSection = params.selectedSection,
                logs = params.logs,
                onRefreshLogs = params.onRefreshLogs,
                onClearLogs = params.onClearLogs,
                logsMinLevel = params.logsMinLevel,
                onSelectLogsMinLevel = params.onSelectLogsMinLevel,
                displaySection = displaySection,
                sectionListState = sectionListState,
                // v2.39.45：缓存管理页 —— NAS 曲库缓存 + 百度网盘索引缓存（自「音乐来源」页迁入）
                nasCacheRebuild = params.nasCacheRebuild,
                nasCacheInfo = params.nasCacheInfo,
                baiduEnabled = params.baiduEnabled,
                baiduLoggedIn = params.baiduLoggedIn,
                baiduIndexScanned = params.baiduIndexScanned,
                baiduIndexScanning = params.baiduIndexScanning,
                baiduApicExtracting = params.baiduApicExtracting,
                baiduApicExtracted = params.baiduApicExtracted,
                baiduApicTotal = params.baiduApicTotal,
                onRebuildNasCache = params.onRebuildNasCache,
                onClearNasCache = params.onClearNasCache,
                onRebuildBaiduIndex = params.onRebuildBaiduIndex,
            )
                }
                SettingsSection.ABOUT -> item {
            SettingsScreenNetworkTail(
                settings = params.settings,
                onChangeMetingApiBaseUrl = params.onChangeMetingApiBaseUrl,
                mvApiBaseUrl = params.mvApiBaseUrl,
                onChangeMvApiBaseUrl = params.onChangeMvApiBaseUrl,
                lyricsKugouBaseUrl = params.lyricsKugouBaseUrl,
                onChangeLyricsKugouBaseUrl = params.onChangeLyricsKugouBaseUrl,
                lyricsNeteaseBaseUrl = params.lyricsNeteaseBaseUrl,
                onChangeLyricsNeteaseBaseUrl = params.onChangeLyricsNeteaseBaseUrl,
                jamendoClientId = params.jamendoClientId,
                onChangeJamendoClientId = params.onChangeJamendoClientId,
                weatherApiKey = params.weatherApiKey,
                onChangeWeatherApiKey = params.onChangeWeatherApiKey,
                tencentMapKey = params.tencentMapKey,
                onChangeTencentMapKey = params.onChangeTencentMapKey,
                isNetworkTesting = params.isNetworkTesting,
                networkTestStatus = params.networkTestStatus,
                onRunNetworkProbe = params.onRunNetworkProbe,
                isConnected = params.isConnected,
                serverDisplayName = params.serverDisplayName,
                backendApiVersion = params.backendApiVersion,
                apiVersions = params.apiVersions,
                onDisconnect = params.onDisconnect,
                baiduEnabled = params.baiduEnabled,
                baiduLoggedIn = params.baiduLoggedIn,
                baiduConnectionState = params.baiduConnectionState,
                baiduDeviceCode = params.baiduDeviceCode,
                baiduMusicRootDir = params.baiduMusicRootDir,
                baiduMvDir = params.baiduMvDir,
                baiduIndexScanned = params.baiduIndexScanned,
                baiduIndexScanning = params.baiduIndexScanning,
                baiduApicExtracting = params.baiduApicExtracting,
                baiduApicExtracted = params.baiduApicExtracted,
                baiduApicTotal = params.baiduApicTotal,
                onToggleBaiduEnabled = params.onToggleBaiduEnabled,
                onStartBaiduDeviceCode = params.onStartBaiduDeviceCode,
                onCancelBaiduDeviceCode = params.onCancelBaiduDeviceCode,
                onLogoutBaidu = params.onLogoutBaidu,
                onChangeBaiduMusicRootDir = params.onChangeBaiduMusicRootDir,
                onChangeBaiduMvDir = params.onChangeBaiduMvDir,
                onListBaiduDirs = params.onListBaiduDirs,
                onRebuildBaiduIndex = params.onRebuildBaiduIndex,
                onNavigateToServerConnect = params.onNavigateToServerConnect,
                onChangeDefaultNetworkSource = params.onChangeDefaultNetworkSource,
                onToggleSourceEnabled = params.onToggleSourceEnabled,
                networkPlatformKey = params.networkPlatformKey,
                lxSubBlock = params.lxSubBlock,
                lxActions = params.lxActions,
                localMusicLibraryCount = params.localMusicLibraryCount,
                onSetLocalMusicEnabled = params.onSetLocalMusicEnabled,
                onRescanLocalMusic = params.onRescanLocalMusic,
                nasCacheRebuild = params.nasCacheRebuild,
                nasCacheInfo = params.nasCacheInfo,
                onRebuildNasCache = params.onRebuildNasCache,
                onClearNasCache = params.onClearNasCache,
                displaySection = displaySection,
                endpointEditor = endpointEditor,
                onEndpointEditorChange = { endpointEditor = it },
            )
                }
                SettingsSection.CACHE -> item {
            SettingsScreenDataTail(
                settings = params.settings,
                onToggleCacheLyrics = params.onToggleCacheLyrics,
                onToggleCacheCover = params.onToggleCacheCover,
                onClearLyricsCache = params.onClearLyricsCache,
                onClearCoverCache = params.onClearCoverCache,
                onClearMvCache = params.onClearMvCache,
                onClearSeparationArtifacts = params.onClearSeparationArtifacts,
                onClearCoverUrlCache = params.onClearCoverUrlCache,
                onClearExtractedCoverCache = params.onClearExtractedCoverCache,
                storageAvailableBytes = params.storageAvailableBytes,
                cacheLimits = params.cacheLimits,
                offlinePolicy = params.offlinePolicy,
                onSetCacheLimit = params.onSetCacheLimit,
                onSetOfflinePolicy = params.onSetOfflinePolicy,
                onOpenPlayStats = params.onOpenPlayStats,
                quickPickStats = params.quickPickStats,
                quickPickCategories = params.quickPickCategories,
                onOpenQuickPickStats = params.onOpenQuickPickStats,
                downloadEnabled = params.downloadEnabled,
                autoDownloadOnPlay = params.autoDownloadOnPlay,
                autoDownloadLimit = params.autoDownloadLimit,
                downloadLocation = params.downloadLocation,
                onToggleDownloadEnabled = params.onToggleDownloadEnabled,
                onToggleAutoDownloadOnPlay = params.onToggleAutoDownloadOnPlay,
                onChangeAutoDownloadLimit = params.onChangeAutoDownloadLimit,
                onChangeDownloadLocation = params.onChangeDownloadLocation,
                downloadCustomAvailable = params.downloadCustomAvailable,
                downloadResolvedRootPath = params.downloadResolvedRootPath,
                onClearAllDownloads = params.onClearAllDownloads,
                downloadStats = params.downloadStats,
                exportState = params.exportState,
                onExportToDevice = params.onExportToDevice,
                onCancelExport = params.onCancelExport,
                onResetExportState = params.onResetExportState,
                backupFiles = params.backupFiles,
                backupMessage = params.backupMessage,
                onRefreshBackupFiles = params.onRefreshBackupFiles,
                onExportBackup = params.onExportBackup,
                onImportBackup = params.onImportBackup,
                onDeleteBackup = params.onDeleteBackup,
                onConsumeBackupMessage = params.onConsumeBackupMessage,
                onScanTransferBackup = params.onScanTransferBackup,
                onImportBackupFile = params.onImportBackupFile,
                playlistImportHistory = params.playlistImportHistory,
                playlistImportMessage = params.playlistImportMessage,
                onImportPlaylistFile = params.onImportPlaylistFile,
                onImportPlaylistLocalFile = params.onImportPlaylistLocalFile,
                onExportPlaylist = params.onExportPlaylist,
                onPullPlaylist = params.onPullPlaylist,
                playlistPullEnabled = params.playlistPullEnabled,
                playlistPullUnavailableReason = params.playlistPullUnavailableReason,
                onOpenImportedPlaylist = params.onOpenImportedPlaylist,
                onConsumePlaylistImportMessage = params.onConsumePlaylistImportMessage,
                selectedSection = params.selectedSection,
                logs = params.logs,
                onRefreshLogs = params.onRefreshLogs,
                onClearLogs = params.onClearLogs,
                logsMinLevel = params.logsMinLevel,
                onSelectLogsMinLevel = params.onSelectLogsMinLevel,
                displaySection = displaySection,
                sectionListState = sectionListState,
                // v2.39.45：缓存管理页 —— NAS 曲库缓存 + 百度网盘索引缓存（自「音乐来源」页迁入）
                nasCacheRebuild = params.nasCacheRebuild,
                nasCacheInfo = params.nasCacheInfo,
                baiduEnabled = params.baiduEnabled,
                baiduLoggedIn = params.baiduLoggedIn,
                baiduIndexScanned = params.baiduIndexScanned,
                baiduIndexScanning = params.baiduIndexScanning,
                baiduApicExtracting = params.baiduApicExtracting,
                baiduApicExtracted = params.baiduApicExtracted,
                baiduApicTotal = params.baiduApicTotal,
                onRebuildNasCache = params.onRebuildNasCache,
                onClearNasCache = params.onClearNasCache,
                onRebuildBaiduIndex = params.onRebuildBaiduIndex,
            )
                }
                SettingsSection.NETWORK -> item {
            SettingsScreenNetworkTail(
                settings = params.settings,
                onChangeMetingApiBaseUrl = params.onChangeMetingApiBaseUrl,
                mvApiBaseUrl = params.mvApiBaseUrl,
                onChangeMvApiBaseUrl = params.onChangeMvApiBaseUrl,
                lyricsKugouBaseUrl = params.lyricsKugouBaseUrl,
                onChangeLyricsKugouBaseUrl = params.onChangeLyricsKugouBaseUrl,
                lyricsNeteaseBaseUrl = params.lyricsNeteaseBaseUrl,
                onChangeLyricsNeteaseBaseUrl = params.onChangeLyricsNeteaseBaseUrl,
                jamendoClientId = params.jamendoClientId,
                onChangeJamendoClientId = params.onChangeJamendoClientId,
                weatherApiKey = params.weatherApiKey,
                onChangeWeatherApiKey = params.onChangeWeatherApiKey,
                tencentMapKey = params.tencentMapKey,
                onChangeTencentMapKey = params.onChangeTencentMapKey,
                isNetworkTesting = params.isNetworkTesting,
                networkTestStatus = params.networkTestStatus,
                onRunNetworkProbe = params.onRunNetworkProbe,
                isConnected = params.isConnected,
                serverDisplayName = params.serverDisplayName,
                backendApiVersion = params.backendApiVersion,
                apiVersions = params.apiVersions,
                onDisconnect = params.onDisconnect,
                baiduEnabled = params.baiduEnabled,
                baiduLoggedIn = params.baiduLoggedIn,
                baiduConnectionState = params.baiduConnectionState,
                baiduDeviceCode = params.baiduDeviceCode,
                baiduMusicRootDir = params.baiduMusicRootDir,
                baiduMvDir = params.baiduMvDir,
                baiduIndexScanned = params.baiduIndexScanned,
                baiduIndexScanning = params.baiduIndexScanning,
                baiduApicExtracting = params.baiduApicExtracting,
                baiduApicExtracted = params.baiduApicExtracted,
                baiduApicTotal = params.baiduApicTotal,
                onToggleBaiduEnabled = params.onToggleBaiduEnabled,
                onStartBaiduDeviceCode = params.onStartBaiduDeviceCode,
                onCancelBaiduDeviceCode = params.onCancelBaiduDeviceCode,
                onLogoutBaidu = params.onLogoutBaidu,
                onChangeBaiduMusicRootDir = params.onChangeBaiduMusicRootDir,
                onChangeBaiduMvDir = params.onChangeBaiduMvDir,
                onListBaiduDirs = params.onListBaiduDirs,
                onRebuildBaiduIndex = params.onRebuildBaiduIndex,
                onNavigateToServerConnect = params.onNavigateToServerConnect,
                onChangeDefaultNetworkSource = params.onChangeDefaultNetworkSource,
                onToggleSourceEnabled = params.onToggleSourceEnabled,
                networkPlatformKey = params.networkPlatformKey,
                lxSubBlock = params.lxSubBlock,
                lxActions = params.lxActions,
                localMusicLibraryCount = params.localMusicLibraryCount,
                onSetLocalMusicEnabled = params.onSetLocalMusicEnabled,
                onRescanLocalMusic = params.onRescanLocalMusic,
                nasCacheRebuild = params.nasCacheRebuild,
                nasCacheInfo = params.nasCacheInfo,
                onRebuildNasCache = params.onRebuildNasCache,
                onClearNasCache = params.onClearNasCache,
                displaySection = displaySection,
                endpointEditor = endpointEditor,
                onEndpointEditorChange = { endpointEditor = it },
            )
                }
                SettingsSection.DATA -> item {
            SettingsScreenDataTail(
                settings = params.settings,
                onToggleCacheLyrics = params.onToggleCacheLyrics,
                onToggleCacheCover = params.onToggleCacheCover,
                onClearLyricsCache = params.onClearLyricsCache,
                onClearCoverCache = params.onClearCoverCache,
                onClearMvCache = params.onClearMvCache,
                onClearSeparationArtifacts = params.onClearSeparationArtifacts,
                onClearCoverUrlCache = params.onClearCoverUrlCache,
                onClearExtractedCoverCache = params.onClearExtractedCoverCache,
                storageAvailableBytes = params.storageAvailableBytes,
                cacheLimits = params.cacheLimits,
                offlinePolicy = params.offlinePolicy,
                onSetCacheLimit = params.onSetCacheLimit,
                onSetOfflinePolicy = params.onSetOfflinePolicy,
                onOpenPlayStats = params.onOpenPlayStats,
                quickPickStats = params.quickPickStats,
                quickPickCategories = params.quickPickCategories,
                onOpenQuickPickStats = params.onOpenQuickPickStats,
                downloadEnabled = params.downloadEnabled,
                autoDownloadOnPlay = params.autoDownloadOnPlay,
                autoDownloadLimit = params.autoDownloadLimit,
                downloadLocation = params.downloadLocation,
                onToggleDownloadEnabled = params.onToggleDownloadEnabled,
                onToggleAutoDownloadOnPlay = params.onToggleAutoDownloadOnPlay,
                onChangeAutoDownloadLimit = params.onChangeAutoDownloadLimit,
                onChangeDownloadLocation = params.onChangeDownloadLocation,
                downloadCustomAvailable = params.downloadCustomAvailable,
                downloadResolvedRootPath = params.downloadResolvedRootPath,
                onClearAllDownloads = params.onClearAllDownloads,
                downloadStats = params.downloadStats,
                exportState = params.exportState,
                onExportToDevice = params.onExportToDevice,
                onCancelExport = params.onCancelExport,
                onResetExportState = params.onResetExportState,
                backupFiles = params.backupFiles,
                backupMessage = params.backupMessage,
                onRefreshBackupFiles = params.onRefreshBackupFiles,
                onExportBackup = params.onExportBackup,
                onImportBackup = params.onImportBackup,
                onDeleteBackup = params.onDeleteBackup,
                onConsumeBackupMessage = params.onConsumeBackupMessage,
                onScanTransferBackup = params.onScanTransferBackup,
                onImportBackupFile = params.onImportBackupFile,
                playlistImportHistory = params.playlistImportHistory,
                playlistImportMessage = params.playlistImportMessage,
                onImportPlaylistFile = params.onImportPlaylistFile,
                onImportPlaylistLocalFile = params.onImportPlaylistLocalFile,
                onExportPlaylist = params.onExportPlaylist,
                onPullPlaylist = params.onPullPlaylist,
                playlistPullEnabled = params.playlistPullEnabled,
                playlistPullUnavailableReason = params.playlistPullUnavailableReason,
                onOpenImportedPlaylist = params.onOpenImportedPlaylist,
                onConsumePlaylistImportMessage = params.onConsumePlaylistImportMessage,
                selectedSection = params.selectedSection,
                logs = params.logs,
                onRefreshLogs = params.onRefreshLogs,
                onClearLogs = params.onClearLogs,
                logsMinLevel = params.logsMinLevel,
                onSelectLogsMinLevel = params.onSelectLogsMinLevel,
                displaySection = displaySection,
                sectionListState = sectionListState,
                // v2.39.45：缓存管理页 —— NAS 曲库缓存 + 百度网盘索引缓存（自「音乐来源」页迁入）
                nasCacheRebuild = params.nasCacheRebuild,
                nasCacheInfo = params.nasCacheInfo,
                baiduEnabled = params.baiduEnabled,
                baiduLoggedIn = params.baiduLoggedIn,
                baiduIndexScanned = params.baiduIndexScanned,
                baiduIndexScanning = params.baiduIndexScanning,
                baiduApicExtracting = params.baiduApicExtracting,
                baiduApicExtracted = params.baiduApicExtracted,
                baiduApicTotal = params.baiduApicTotal,
                onRebuildNasCache = params.onRebuildNasCache,
                onClearNasCache = params.onClearNasCache,
                onRebuildBaiduIndex = params.onRebuildBaiduIndex,
            )
                }
                SettingsSection.LOGS -> item {
            SettingsScreenDataTail(
                settings = params.settings,
                onToggleCacheLyrics = params.onToggleCacheLyrics,
                onToggleCacheCover = params.onToggleCacheCover,
                onClearLyricsCache = params.onClearLyricsCache,
                onClearCoverCache = params.onClearCoverCache,
                onClearMvCache = params.onClearMvCache,
                onClearSeparationArtifacts = params.onClearSeparationArtifacts,
                onClearCoverUrlCache = params.onClearCoverUrlCache,
                onClearExtractedCoverCache = params.onClearExtractedCoverCache,
                storageAvailableBytes = params.storageAvailableBytes,
                cacheLimits = params.cacheLimits,
                offlinePolicy = params.offlinePolicy,
                onSetCacheLimit = params.onSetCacheLimit,
                onSetOfflinePolicy = params.onSetOfflinePolicy,
                onOpenPlayStats = params.onOpenPlayStats,
                quickPickStats = params.quickPickStats,
                quickPickCategories = params.quickPickCategories,
                onOpenQuickPickStats = params.onOpenQuickPickStats,
                downloadEnabled = params.downloadEnabled,
                autoDownloadOnPlay = params.autoDownloadOnPlay,
                autoDownloadLimit = params.autoDownloadLimit,
                downloadLocation = params.downloadLocation,
                onToggleDownloadEnabled = params.onToggleDownloadEnabled,
                onToggleAutoDownloadOnPlay = params.onToggleAutoDownloadOnPlay,
                onChangeAutoDownloadLimit = params.onChangeAutoDownloadLimit,
                onChangeDownloadLocation = params.onChangeDownloadLocation,
                downloadCustomAvailable = params.downloadCustomAvailable,
                downloadResolvedRootPath = params.downloadResolvedRootPath,
                onClearAllDownloads = params.onClearAllDownloads,
                downloadStats = params.downloadStats,
                exportState = params.exportState,
                onExportToDevice = params.onExportToDevice,
                onCancelExport = params.onCancelExport,
                onResetExportState = params.onResetExportState,
                backupFiles = params.backupFiles,
                backupMessage = params.backupMessage,
                onRefreshBackupFiles = params.onRefreshBackupFiles,
                onExportBackup = params.onExportBackup,
                onImportBackup = params.onImportBackup,
                onDeleteBackup = params.onDeleteBackup,
                onConsumeBackupMessage = params.onConsumeBackupMessage,
                onScanTransferBackup = params.onScanTransferBackup,
                onImportBackupFile = params.onImportBackupFile,
                playlistImportHistory = params.playlistImportHistory,
                playlistImportMessage = params.playlistImportMessage,
                onImportPlaylistFile = params.onImportPlaylistFile,
                onImportPlaylistLocalFile = params.onImportPlaylistLocalFile,
                onExportPlaylist = params.onExportPlaylist,
                onPullPlaylist = params.onPullPlaylist,
                playlistPullEnabled = params.playlistPullEnabled,
                playlistPullUnavailableReason = params.playlistPullUnavailableReason,
                onOpenImportedPlaylist = params.onOpenImportedPlaylist,
                onConsumePlaylistImportMessage = params.onConsumePlaylistImportMessage,
                selectedSection = params.selectedSection,
                logs = params.logs,
                onRefreshLogs = params.onRefreshLogs,
                onClearLogs = params.onClearLogs,
                logsMinLevel = params.logsMinLevel,
                onSelectLogsMinLevel = params.onSelectLogsMinLevel,
                displaySection = displaySection,
                sectionListState = sectionListState,
                // v2.39.45：缓存管理页 —— NAS 曲库缓存 + 百度网盘索引缓存（自「音乐来源」页迁入）
                nasCacheRebuild = params.nasCacheRebuild,
                nasCacheInfo = params.nasCacheInfo,
                baiduEnabled = params.baiduEnabled,
                baiduLoggedIn = params.baiduLoggedIn,
                baiduIndexScanned = params.baiduIndexScanned,
                baiduIndexScanning = params.baiduIndexScanning,
                baiduApicExtracting = params.baiduApicExtracting,
                baiduApicExtracted = params.baiduApicExtracted,
                baiduApicTotal = params.baiduApicTotal,
                onRebuildNasCache = params.onRebuildNasCache,
                onClearNasCache = params.onClearNasCache,
                onRebuildBaiduIndex = params.onRebuildBaiduIndex,
            )
                }
        }
        }
        } // Column（竖屏二级 / 横屏右栏）

    }
    // ===================== T16（§5.3）：端点/文本编辑通用宿主（唯一） =====================
    // 所有「点行 → 弹输入框 → 确认回调」形态的对话框都从这里走：百度目录文本回退、
    // 天气 Key（masked）、Meting / MV / 酷狗 / 网易云端点、Jamendo Client ID、分离模型自定义源。
    // 确认与否由 [EndpointEditor.onConfirm] 自己决定（校验失败不置 null = 对话框保持打开）。
    endpointEditor?.let { editor ->
        TextInputDialog(
            title = stringResource(editor.titleRes),
            hint = stringResource(editor.hintRes),
            initialValue = editor.value,
            masked = editor.masked,
            onConfirm = editor.onConfirm,
            onDismiss = { endpointEditor = null }
        )
    }
    // 删除备份文件确认弹窗
}

@OptIn(
    ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)
@Composable
internal fun SettingsGeneralSection(
    settings: AppSettings,
    onChangeThemeMode: (ThemeMode) -> Unit,
    fontAdjustment: Int = 0,
    onChangeFontAdjustment: (Int) -> Unit = {},
    language: String = "system",
    onChangeLanguage: ((String) -> Unit)? = null,
    screenOrientation: String = "auto",
    onChangeScreenOrientation: ((String) -> Unit)? = null,
    focusHighlightEnabled: Boolean = true,
    onChangeFocusHighlight: ((Boolean) -> Unit)? = null,
) {
            GeneralSettingsSection(
                state = GeneralSettingsState(
                    settings = settings,
                    language = language,
                    fontAdjustment = fontAdjustment,
                    screenOrientation = screenOrientation,
                    focusHighlightEnabled = focusHighlightEnabled,
                ),
                actions = GeneralSettingsActions(
                    onChangeLanguage = onChangeLanguage,
                    onChangeThemeMode = onChangeThemeMode,
                    onChangeFontAdjustment = onChangeFontAdjustment,
                    onChangeScreenOrientation = onChangeScreenOrientation,
                    onChangeFocusHighlight = onChangeFocusHighlight,
                )
            )
}

@OptIn(
    ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)
@Composable
internal fun SettingsPlaybackSection(
    settings: AppSettings,
    onToggleAutoPlayNext: (Boolean) -> Unit,
    onChangePlayMode: (PlayMode) -> Unit,
    onOpenEqualizer: (() -> Unit)? = null,
    crossfadeEnabled: Boolean = false,
    crossfadeDurationSec: Int = 4,
    onToggleCrossfade: (Boolean) -> Unit = {},
    onChangeCrossfadeDuration: (Int) -> Unit = {},
    seamlessMode: com.nasmusic.tv.data.model.SeamlessMode = com.nasmusic.tv.data.model.SeamlessMode.OFF,
    onChangeSeamlessMode: (com.nasmusic.tv.data.model.SeamlessMode) -> Unit = {},
    replayGainEnabled: Boolean = false,
    onToggleReplayGain: (Boolean) -> Unit = {},
    appVolume: Float = 1f,
    onChangeAppVolume: (Float) -> Unit = {},
    qualityTier: Int = 0,
    onChangeQualityTier: (Int) -> Unit = {},
    onClearQualityOverrides: (() -> Unit)? = null,
    equalizerPresetName: String = "",
) {
            PlayerSettingsSection(
                state = PlayerSettingsState(
                    settings = settings,
                    // F2-5：crossfade
                    crossfadeEnabled = crossfadeEnabled,
                    crossfadeDurationSec = crossfadeDurationSec,
                    seamlessMode = seamlessMode,
                    replayGainEnabled = replayGainEnabled,
                    // F2-7：应用内音量
                    appVolume = appVolume,
                    // F2-6：音质档位
                    qualityTier = qualityTier,
                    equalizerPresetName = equalizerPresetName,
                ),
                actions = PlayerSettingsActions(
                    onToggleAutoPlayNext = onToggleAutoPlayNext,
                    onChangePlayMode = onChangePlayMode,
                    onOpenEqualizer = onOpenEqualizer,
                    onToggleCrossfade = onToggleCrossfade,
                    onChangeCrossfadeDuration = onChangeCrossfadeDuration,
                    onChangeSeamlessMode = onChangeSeamlessMode,
                    onToggleReplayGain = onToggleReplayGain,
                    onChangeAppVolume = onChangeAppVolume,
                    onChangeQualityTier = onChangeQualityTier,
                    onClearQualityOverrides = onClearQualityOverrides,
                )
            )
}

@OptIn(
    ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)
@Composable
internal fun SettingsPhotoWallSection(
    settings: AppSettings,
    isConnected: Boolean = false,
    photoWallActions: PhotoWallSettingsActions = PhotoWallSettingsActions(),
    photoWallRuntime: PhotoWallRuntimeState = PhotoWallRuntimeState(),
) {
            PhotoWallSettingsSection(
                state = PhotoWallSettingsState(
                    settings = settings,
                    // ⚠️ 直接用 isTVDevice()（@Composable，进程内缓存），
                    //   不新增签名参数：设备类型不是「设置状态」，加参数只会
                    //   让本来就很长的签名再长一行，且所有调用点都要跟着改。
                    isTV = com.nasmusic.tv.ui.components.isTVDevice(),
                    nasConnected = isConnected,
                    runtime = photoWallRuntime,
                ),
                actions = photoWallActions,
            )
}

@OptIn(
    ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)
@Composable
internal fun SettingsLyricsKaraokeSection(
    settings: AppSettings,
    separationMode: com.nasmusic.tv.player.SeparationMode = com.nasmusic.tv.player.SeparationMode.FAST,
    onChangeSeparationMode: ((com.nasmusic.tv.player.SeparationMode) -> Unit)? = null,
    karaokeDefaultVocalRemoval: Boolean = true,
    onChangeKaraokeDefaultVocalRemoval: (Boolean) -> Unit = {},
    modelDownloaded: Boolean = false,
    modelDownloading: Boolean = false,
    modelDownloadProgress: Float = 0f,
    modelDownloadedMB: Long = 0L,
    modelTotalMB: Long = 0L,
    modelSizeMB: Double = 0.0,
    modelDownloadError: String? = null,
    modelPath: String = "",
    hqErrorDetail: String? = null,
    onDownloadModel: (() -> Unit)? = null,
    onDeleteModel: (() -> Unit)? = null,
    onScanTransferModel: (() -> Unit)? = null,
    onImportModelFile: (() -> Unit)? = null,
    lyricsFontScale: Float = 1f,
    lyricsHighlightMode: com.nasmusic.tv.data.model.LyricsHighlightMode =
        com.nasmusic.tv.data.model.LyricsHighlightMode.LINE_BY_LINE,
    onChangeLyricsFontScale: (Float) -> Unit = {},
    onChangeLyricsHighlightMode: (com.nasmusic.tv.data.model.LyricsHighlightMode) -> Unit = {},
    customModelUrl: String = "",
    onChangeCustomModelUrl: ((String) -> Unit)? = null,
    onResetCustomModelUrl: (() -> Unit)? = null,
    endpointEditor: EndpointEditor?,
    onEndpointEditorChange: (EndpointEditor?) -> Unit,
) {
            LyricsKaraokeSettingsSection(
                state = LyricsKaraokeSettingsState(
                    settings = settings,
                    separationMode = separationMode,
                    modelDownloaded = modelDownloaded,
                    modelDownloading = modelDownloading,
                    modelDownloadProgress = modelDownloadProgress,
                    modelDownloadedMB = modelDownloadedMB,
                    modelTotalMB = modelTotalMB,
                    modelSizeMB = modelSizeMB,
                    modelDownloadError = modelDownloadError,
                    modelPath = modelPath,
                    hqErrorDetail = hqErrorDetail,
                    lyricsFontScale = lyricsFontScale,
                    lyricsHighlightMode = lyricsHighlightMode,
                    customModelUrl = customModelUrl,
                    karaokeDefaultVocalRemoval = karaokeDefaultVocalRemoval,
                ),
                actions = LyricsKaraokeActions(
                    onChangeSeparationMode = onChangeSeparationMode,
                    onChangeKaraokeDefaultVocalRemoval = onChangeKaraokeDefaultVocalRemoval,
                    onDownloadModel = onDownloadModel,
                    onDeleteModel = onDeleteModel,
                    onScanTransferModel = onScanTransferModel,
                    onImportModelFile = onImportModelFile,
                    onChangeLyricsFontScale = onChangeLyricsFontScale,
                    onChangeLyricsHighlightMode = onChangeLyricsHighlightMode,
                    // T16：自定义源编辑并入通用宿主（原 showCustomModelUrlDialog）
                    onEditCustomModelUrl = {
                        onEndpointEditorChange(EndpointEditor(
                            titleRes = R.string.settings_model_custom_url,
                            hintRes = R.string.settings_model_custom_url_desc,
                            value = customModelUrl,
                        ) { input ->
                            val trimmed = input.trim()
                            // scheme 不合法时**不关闭对话框**（用户可继续改）；真正的取值校验仍在
                            // `AppPreferences.setModelDownloadUrl` → `normalizeEndpointUrl`，这里只是提前挡一下。
                            // 空串 = 恢复内置默认源（与「恢复默认源」按钮同一条路径）
                            if (trimmed.isEmpty() || trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                                onChangeCustomModelUrl?.invoke(trimmed)
                                onEndpointEditorChange(null)
                            }
                        }
)                    },
                    onResetCustomModelUrl = onResetCustomModelUrl,
                )
            )
}

@OptIn(
    ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)
@Composable
internal fun SettingsVisualEffectsSection(
    settings: AppSettings,
    coverFilterEnabled: Boolean = false,
    coverFilterBlurRadius: Float = 8f,
    coverFilterDarkOverlay: Float = 0.3f,
    onToggleCoverFilter: (Boolean) -> Unit = {},
    onChangeCoverBlurRadius: (Float) -> Unit = {},
    onChangeCoverDarkOverlay: (Float) -> Unit = {},
    visualizerQuality: VisualQuality = VisualQuality.Default,
    onChangeVisualizerQuality: (VisualQuality) -> Unit = {},
) {
            VisualEffectsSettingsSection(
                state = VisualEffectsSettingsState(
                    settings = settings,
                    visualizerQuality = visualizerQuality,
                    coverFilterEnabled = coverFilterEnabled,
                    coverFilterBlurRadius = coverFilterBlurRadius,
                    coverFilterDarkOverlay = coverFilterDarkOverlay,
                ),
                actions = VisualEffectsActions(
                    onChangeVisualizerQuality = onChangeVisualizerQuality,
                    onToggleCoverFilter = onToggleCoverFilter,
                    onChangeCoverBlurRadius = onChangeCoverBlurRadius,
                    onChangeCoverDarkOverlay = onChangeCoverDarkOverlay,
                )
            )
}

@OptIn(
    ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)
@Composable
internal fun SettingsScreenNetworkTail(
    settings: AppSettings,
    onChangeMetingApiBaseUrl: ((String) -> Unit)? = null,
    mvApiBaseUrl: String = "",
    onChangeMvApiBaseUrl: ((String) -> Unit)? = null,
    lyricsKugouBaseUrl: String = "",
    onChangeLyricsKugouBaseUrl: ((String) -> Unit)? = null,
    lyricsNeteaseBaseUrl: String = "",
    onChangeLyricsNeteaseBaseUrl: ((String) -> Unit)? = null,
    jamendoClientId: String = "",
    onChangeJamendoClientId: ((String) -> Unit)? = null,
    weatherApiKey: String = "",
    onChangeWeatherApiKey: ((String) -> Unit)? = null,
    tencentMapKey: String = "",
    onChangeTencentMapKey: ((String) -> Unit)? = null,
    isNetworkTesting: Boolean = false,
    networkTestStatus: String = "",
    onRunNetworkProbe: () -> Unit = {},
    isConnected: Boolean = false,
    serverDisplayName: String = "",
    backendApiVersion: String = "Unknown",
    apiVersions: List<com.nasmusic.tv.data.model.VersionInfo> = emptyList(),
    onDisconnect: (() -> Unit)? = null,
    baiduEnabled: Boolean = false,
    baiduLoggedIn: Boolean = false,
    baiduConnectionState: com.nasmusic.tv.ui.viewmodel.NetworkMusicViewModel.BaiduConnectionState = com.nasmusic.tv.ui.viewmodel.NetworkMusicViewModel.BaiduConnectionState.Off,
    baiduDeviceCode: com.nasmusic.tv.backend.network.baidu.BaiduOAuthClient.DeviceCodeResult? = null,
    baiduMusicRootDir: String = com.nasmusic.tv.backend.network.baidu.BaiduNetdiskConfig.APP_DIR,
    baiduMvDir: String? = null,
    baiduIndexScanned: Int = 0,
    baiduIndexScanning: Boolean = false,
    baiduApicExtracting: Boolean = false,
    baiduApicExtracted: Int = 0,
    baiduApicTotal: Int = 0,
    onToggleBaiduEnabled: ((Boolean) -> Unit)? = null,
    onStartBaiduDeviceCode: (() -> Unit)? = null,
    onCancelBaiduDeviceCode: (() -> Unit)? = null,
    onLogoutBaidu: (() -> Unit)? = null,
    onChangeBaiduMusicRootDir: ((String) -> Unit)? = null,
    onChangeBaiduMvDir: ((String?) -> Unit)? = null,
    onListBaiduDirs: (suspend (String) -> List<BaiduFile>)? = null,
    onRebuildBaiduIndex: (() -> Unit)? = null,
    onNavigateToServerConnect: (() -> Unit)? = null,
    onChangeDefaultNetworkSource: (String) -> Unit = {},
    onToggleSourceEnabled: (String, Boolean) -> Unit = { _, _ -> },
    networkPlatformKey: String = com.nasmusic.tv.data.model.MusicSource.DEFAULT_API_KEY,
    lxSubBlock: LxSubBlockState = LxSubBlockState(),
    lxActions: LxSubBlockActions = LxSubBlockActions(),
    localMusicLibraryCount: Int = 0,
    onSetLocalMusicEnabled: (Boolean) -> Unit = {},
    onRescanLocalMusic: () -> Unit = {},
    /** v2.39.44：NAS 曲库缓存（重建进度 + 概况 + 动作） */
    nasCacheRebuild: com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheRebuildState =
        com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheRebuildState.Idle,
    nasCacheInfo: com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheInfo =
        com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheInfo(0L, 0, 0),
    onRebuildNasCache: () -> Unit = {},
    onClearNasCache: () -> Unit = {},
    displaySection: SettingsSection,
    endpointEditor: EndpointEditor?,
    onEndpointEditorChange: (EndpointEditor?) -> Unit,
) {
    var showBaiduAuthDialog by remember { mutableStateOf(false) }

    // 百度目录**树选择**对话框显隐（T16 后只承载 BaiduDirPickerDialog 形态；
    // 无目录树回调时的文本回退由 endpointEditor 承载，onShow 回调里分流）
    var showBaiduMusicRootDialog by remember { mutableStateOf(false) }
    var showBaiduMvDirDialog by remember { mutableStateOf(false) }

    // 百度网盘本地编辑值（参数仅作初始值；编辑后本地立即生效，回调负责持久化）
    var baiduMusicRootLocal by remember { mutableStateOf(baiduMusicRootDir) }
    var baiduMvDirLocal by remember { mutableStateOf(baiduMvDir) }

    when (displaySection) {
        SettingsSection.SOURCES -> {
            // 卡④ 源行（方案 §7.5）：顺序固定 Meting → 百度网盘 → Jamendo；
            // 洛雪子块由 Phase 3 插在 Meting 与「百度网盘」之间。
            val endpointLabel = run {
                val current = settings.metingApiBaseUrl.trim().trimEnd('/')
                com.nasmusic.tv.backend.network.MetingApiService.PRESET_ENDPOINTS
                    .firstOrNull { it.second.trimEnd('/') == current }
                    ?.let { stringResource(it.first) }
                    ?: stringResource(R.string.settings_meting_custom_endpoint)
            }
            // v2.39.8（用户 2026-10-28）：卡④ **只留 Meting 一行**。
            // 百度网盘（卡③）与 Jamendo（卡⑤）各有自己的卡与开关，
            // ⛔ 不要再出现在这里 —— 那正是「百度网盘开关重复」的来源。
            val defaultSuffix = " · " + stringResource(R.string.settings_source_is_default)
            val metingDefault = settings.defaultNetworkSource == com.nasmusic.tv.backend.network.NetworkSongId.METING_SOURCE
            val musicSources = listOf(
                MusicSourceRow(
                    key = com.nasmusic.tv.backend.network.NetworkSongId.METING_SOURCE,
                    title = stringResource(R.string.settings_source_meting),
                    status = stringResource(
                        R.string.settings_source_meting_status,
                        com.nasmusic.tv.data.model.MusicSource.fromApiKey(networkPlatformKey).displayName,
                        endpointLabel,
                    ) + if (metingDefault) defaultSuffix else "",
                    enabled = settings.metingEnabled,
                    // 歌单 / 艺人 / 封面目录：当前只有 Meting 真实现了这三个接口
                    // （BaiduNetdiskService / JamendoService 的 getPlaylist 直接返回空）。
                    providesCatalog = true,
                ),
                // 三轮订正：【LX HTTP API】独立源行（不提供目录能力 ⇒ providesCatalog=false）
                MusicSourceRow(
                    key = com.nasmusic.tv.backend.network.NetworkSongId.LX_HTTP_SOURCE,
                    title = stringResource(R.string.settings_source_lx_http),
                    status = stringResource(R.string.settings_source_lx_http_status),
                    enabled = settings.lxHttpEnabled,
                    providesCatalog = false,
                ),
            )
            SourcesSettingsSection(
                state = SourcesSettingsState(
                    isConnected = isConnected,
                    serverDisplayName = serverDisplayName,
                    settings = settings,
                    libraryCount = localMusicLibraryCount,
                    baiduEnabled = baiduEnabled,
                    baiduLoggedIn = baiduLoggedIn,
                    baiduConnectionState = baiduConnectionState,
                    baiduMusicRootDirLocal = baiduMusicRootLocal,
                    baiduMvDirLocal = baiduMvDirLocal,
                    defaultNetworkSource = settings.defaultNetworkSource,
                    musicSources = musicSources,
                    jamendoClientId = jamendoClientId,
                    nasCacheRebuild = nasCacheRebuild,
                ),
                actions = SourcesActions(
                    onNavigateToServerConnect = onNavigateToServerConnect,
                    onDisconnect = onDisconnect,
                    onSetEnabled = onSetLocalMusicEnabled,
                    onRescan = onRescanLocalMusic,
                    onToggleBaiduEnabled = onToggleBaiduEnabled,
                    onStartBaiduDeviceCode = onStartBaiduDeviceCode,
                    onLogoutBaidu = onLogoutBaidu,
                    onChangeDefaultNetworkSource = onChangeDefaultNetworkSource,
                    onToggleSourceEnabled = onToggleSourceEnabled,
                    // 卡⑤ Jamendo 的 Client ID 编辑：复用本页唯一的 endpointEditor 对话框宿主。
                    // ⚠️ NODE 前提：`jamendoClientId` 是经 `remember` 逐字段保存的局部值，只能在首次取值。
                    onEditJamendoClientId = if (onChangeJamendoClientId != null) {
                        {
                            onEndpointEditorChange(EndpointEditor(
                                titleRes = R.string.settings_jamendo_client_id,
                                hintRes = R.string.settings_jamendo_client_id,
                                value = jamendoClientId,
                            ) { input ->
                                onChangeJamendoClientId.invoke(input.trim())
                                onEndpointEditorChange(null)
                            }
)                        }
                    } else null,
                ),
                lxState = lxSubBlock,
                // 洛雪脚本订阅地址的输入框复用本页唯一对话框宿主（§7.1：无嵌套弹窗）
                lxActions = lxActions.copy(
                    onImport = {
                        onEndpointEditorChange(EndpointEditor(
                            titleRes = R.string.lx_import_dialog_title,
                            hintRes = R.string.lx_import_dialog_hint,
                            value = "",
                        ) { input ->
                            val trimmed = input.trim()
                            // scheme 不合法时不关闭对话框（用户可继续改）
                            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                                lxActions.onImportUrl(trimmed)
                                onEndpointEditorChange(null)
                            }
                        }
)                    }
                ),
                dialogs = SourcesDialogActions(
                    onShowBaiduAuthDialog = { showBaiduAuthDialog = true },
                    // T16：有目录树回调 → 目录树形态；否则回退通用端点宿主（文本输入），
                    // 原 else 分支的独立 TextInputDialog 已删除（§5.3）
                    onShowMusicRootDialog = {
                        if (onListBaiduDirs != null) {
                            showBaiduMusicRootDialog = true
                        } else if (onChangeBaiduMusicRootDir != null) {
                            // 与原对话框外层条件 `&& onChangeBaiduMusicRootDir != null` 等价：
                            // 回退为 null 时点击无反应，不弹输入框
                            onEndpointEditorChange(EndpointEditor(
                                titleRes = R.string.settings_netdisk_music_root,
                                hintRes = R.string.settings_netdisk_hint_dir,
                                value = baiduMusicRootLocal,
                            ) { input ->
                                val trimmed = input.trim()
                                if (trimmed.isNotEmpty()) {
                                    baiduMusicRootLocal = trimmed
                                    onChangeBaiduMusicRootDir?.invoke(trimmed)
                                }
                                onEndpointEditorChange(null)
                            }
)                        }
                    },
                    onShowMvDirDialog = {
                        if (onListBaiduDirs != null) {
                            showBaiduMvDirDialog = true
                        } else if (onChangeBaiduMvDir != null) {
                            onEndpointEditorChange(EndpointEditor(
                                titleRes = R.string.settings_netdisk_mv_dir,
                                hintRes = R.string.settings_netdisk_hint_dir,
                                value = baiduMvDirLocal.orEmpty(),
                            ) { input ->
                                val trimmed = input.trim()
                                baiduMvDirLocal = trimmed.ifEmpty { null }
                                onChangeBaiduMvDir?.invoke(baiduMvDirLocal)
                                onEndpointEditorChange(null)
                            }
)                        }
                    },
                )
            )

        }
        SettingsSection.ABOUT -> {
            AboutSettingsSection(
                state = AboutSettingsState(
                    isConnected = isConnected,
                    serverDisplayName = serverDisplayName,
                    backendApiVersion = backendApiVersion,
                    apiVersions = apiVersions,
                )
            )

        }
        SettingsSection.NETWORK -> {
            NetworkMusicSection(
                state = NetworkMusicSettingsState(
                    metingApiBaseUrl = settings.metingApiBaseUrl,
                    mvApiBaseUrl = mvApiBaseUrl,
                    lyricsKugouBaseUrl = lyricsKugouBaseUrl,
                    lyricsNeteaseBaseUrl = lyricsNeteaseBaseUrl,
                    weatherApiKey = weatherApiKey,
                    tencentMapKey = tencentMapKey,
                    isNetworkTesting = isNetworkTesting,
                    networkTestStatus = networkTestStatus,
                ),
                actions = NetworkMusicSettingsActions(
                    onChangeMetingApiBaseUrl = onChangeMetingApiBaseUrl,
                    onChangeMvApiBaseUrl = onChangeMvApiBaseUrl,
                    onChangeLyricsKugouBaseUrl = onChangeLyricsKugouBaseUrl,
                    onChangeLyricsNeteaseBaseUrl = onChangeLyricsNeteaseBaseUrl,
                    onChangeWeatherApiKey = onChangeWeatherApiKey,
                    onChangeTencentMapKey = onChangeTencentMapKey,
                    // T16：探针 I/O 已下沉 MainViewModel.runNetworkProbe()（§5.4），UI 只发意图
                    onRunNetworkTest = onRunNetworkProbe,
                ),
                dialogs = NetworkMusicDialogActions(
                    // T16（§5.3）：6 个端点/Key 编辑入口全部构造通用宿主。
                    // scheme 校验失败的反馈 = 对话框不关（用户可改）——原 3 个 error
                    // 状态只写不读（幽灵），随收敛删除，用户可感知行为不变。
                    onShowMetingUrlDialog = {
                        onEndpointEditorChange(EndpointEditor(
                            titleRes = R.string.settings_meting_api_url,
                            hintRes = R.string.settings_meting_api_url_hint,
                            value = settings.metingApiBaseUrl,
                        ) { input ->
                            val trimmed = input.trim()
                            if (trimmed.isEmpty()) {
                                onChangeMetingApiBaseUrl?.invoke(
                                    com.nasmusic.tv.backend.network.MetingApiService.DEFAULT_BASE_URL
                                )
                                onEndpointEditorChange(null)
                            } else if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
                                // 校验失败：保持对话框打开
                            } else {
                                onChangeMetingApiBaseUrl?.invoke(trimmed)
                                onEndpointEditorChange(null)
                            }
                        }
)                    },
                    onShowMvUrlDialog = {
                        onEndpointEditorChange(EndpointEditor(
                            titleRes = R.string.settings_mv_api_url,
                            hintRes = R.string.settings_mv_api_url_hint,
                            value = mvApiBaseUrl,
                        ) { input ->
                            val trimmed = input.trim()
                            if (trimmed.isEmpty()) {
                                onChangeMvApiBaseUrl?.invoke(
                                    com.nasmusic.tv.backend.network.mv.BilibiliMvService.DEFAULT_BASE_URL
                                )
                                onEndpointEditorChange(null)
                            } else if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
                                // 校验失败：保持对话框打开
                            } else {
                                onChangeMvApiBaseUrl?.invoke(trimmed)
                                onEndpointEditorChange(null)
                            }
                        }
)                    },
                    onShowLyricsKugouDialog = {
                        onEndpointEditorChange(EndpointEditor(
                            titleRes = R.string.settings_lyrics_kugou_url,
                            hintRes = R.string.settings_lyrics_url_hint,
                            value = lyricsKugouBaseUrl,
                        ) { input ->
                            val trimmed = input.trim()
                            if (trimmed.isEmpty()) {
                                onChangeLyricsKugouBaseUrl?.invoke(
                                    com.nasmusic.tv.lyrics.LyricsNetworkProvider.DEFAULT_KUGOU_BASE_URL
                                )
                                onEndpointEditorChange(null)
                            } else if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
                                // 校验失败：保持对话框打开
                            } else {
                                onChangeLyricsKugouBaseUrl?.invoke(trimmed)
                                onEndpointEditorChange(null)
                            }
                        }
)                    },
                    onShowLyricsNeteaseDialog = {
                        onEndpointEditorChange(EndpointEditor(
                            titleRes = R.string.settings_lyrics_netease_url,
                            hintRes = R.string.settings_lyrics_url_hint,
                            value = lyricsNeteaseBaseUrl,
                        ) { input ->
                            val trimmed = input.trim()
                            if (trimmed.isEmpty()) {
                                onChangeLyricsNeteaseBaseUrl?.invoke(
                                    com.nasmusic.tv.lyrics.LyricsNetworkProvider.DEFAULT_NETEASE_BASE_URL
                                )
                                onEndpointEditorChange(null)
                            } else if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
                                // 校验失败：保持对话框打开
                            } else {
                                onChangeLyricsNeteaseBaseUrl?.invoke(trimmed)
                                onEndpointEditorChange(null)
                            }
                        }
)                    },
                    onShowWeatherApiKeyDialog = {
                        onEndpointEditorChange(EndpointEditor(
                            titleRes = R.string.settings_weather_api_key,
                            hintRes = R.string.settings_weather_api_key_hint,
                            value = weatherApiKey,
                            masked = true,
                        ) { input ->
                            onChangeWeatherApiKey?.invoke(input.trim())
                            onEndpointEditorChange(null)
                        }
)                    },
                    onShowTencentMapKeyDialog = {
                        onEndpointEditorChange(EndpointEditor(
                            titleRes = R.string.settings_tencent_map_key,
                            hintRes = R.string.settings_tencent_map_key_hint,
                            value = tencentMapKey,
                            masked = true,
                        ) { input ->
                            onChangeTencentMapKey?.invoke(input.trim())
                            onEndpointEditorChange(null)
                        }
)                    },
                )
            )

        }
        else -> {}
    }
    if (showBaiduAuthDialog && onStartBaiduDeviceCode != null) {
        BaiduAuthDialog(
            deviceCode = baiduDeviceCode,
            connectionState = baiduConnectionState,
            onCancel = {
                onCancelBaiduDeviceCode?.invoke()
                showBaiduAuthDialog = false
            },
            onDismiss = {
                showBaiduAuthDialog = false
            }
        )
    }

    // 百度网盘音乐根目录选择对话框（目录树形态；无目录树回调时 onShow 已改走
    // 通用端点宿主 endpointEditor —— 文本回退不再是独立的 TextInputDialog）
    if (showBaiduMusicRootDialog && onListBaiduDirs != null && onChangeBaiduMusicRootDir != null) {
        BaiduDirPickerDialog(
            initialPath = baiduMusicRootLocal.ifBlank { com.nasmusic.tv.backend.network.baidu.BaiduNetdiskConfig.APP_DIR },
            onListDirs = onListBaiduDirs,
            onConfirm = { path ->
                baiduMusicRootLocal = path
                onChangeBaiduMusicRootDir(path)
                showBaiduMusicRootDialog = false
            },
            onDismiss = { showBaiduMusicRootDialog = false }
        )
    }

    // 百度网盘 MV 目录选择对话框（目录树形态；文本回退同上走 endpointEditor）
    if (showBaiduMvDirDialog && onListBaiduDirs != null && onChangeBaiduMvDir != null) {
        BaiduDirPickerDialog(
            initialPath = baiduMvDirLocal?.takeIf { it.isNotBlank() }
                ?: baiduMusicRootLocal.ifBlank { com.nasmusic.tv.backend.network.baidu.BaiduNetdiskConfig.APP_DIR },
            onListDirs = onListBaiduDirs,
            onConfirm = { path ->
                baiduMvDirLocal = path
                onChangeBaiduMvDir(path)
                showBaiduMvDirDialog = false
            },
            onDismiss = { showBaiduMvDirDialog = false }
        )
    }

}

@OptIn(
    ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)
@Composable
internal fun SettingsScreenDataTail(
    settings: AppSettings,
    onToggleCacheLyrics: (Boolean) -> Unit,
    onToggleCacheCover: (Boolean) -> Unit,
    onClearLyricsCache: (() -> Unit)? = null,
    onClearCoverCache: (() -> Unit)? = null,
    onClearMvCache: (() -> Unit)? = null,
    onClearSeparationArtifacts: (() -> Unit)? = null,
    onClearCoverUrlCache: (() -> Unit)? = null,
    onClearExtractedCoverCache: (() -> Unit)? = null,
    storageAvailableBytes: Long = 0L,
    cacheLimits: com.nasmusic.tv.data.cache.CacheLimitsSnapshot = com.nasmusic.tv.data.cache.CacheLimits.current(),
    offlinePolicy: com.nasmusic.tv.data.model.OfflinePolicy = com.nasmusic.tv.data.model.OfflinePolicy.OFF,
    onSetCacheLimit: (suspend (com.nasmusic.tv.data.cache.CacheLimitKind, Int) -> Boolean)? = null,
    onSetOfflinePolicy: ((com.nasmusic.tv.data.model.OfflinePolicy) -> Unit)? = null,
    onOpenPlayStats: (() -> Unit)? = null,
    quickPickStats: List<com.nasmusic.tv.data.model.QuickPickStat> = emptyList(),
    quickPickCategories: List<String> = emptyList(),
    onOpenQuickPickStats: ((String) -> Unit)? = null,
    downloadEnabled: Boolean = true,
    autoDownloadOnPlay: Boolean = false,
    autoDownloadLimit: Int = 50,
    downloadLocation: String = "INTERNAL",
    onToggleDownloadEnabled: ((Boolean) -> Unit)? = null,
    onToggleAutoDownloadOnPlay: ((Boolean) -> Unit)? = null,
    onChangeAutoDownloadLimit: ((Int) -> Unit)? = null,
    onChangeDownloadLocation: ((String) -> Unit)? = null,
    downloadCustomAvailable: Boolean = true,
    downloadResolvedRootPath: String = "",
    onClearAllDownloads: (() -> Unit)? = null,
    downloadStats: com.nasmusic.tv.backend.download.DownloadStats = com.nasmusic.tv.backend.download.DownloadStats(),
    exportState: com.nasmusic.tv.backend.export.ExportState = com.nasmusic.tv.backend.export.ExportState.Idle,
    onExportToDevice: (() -> Unit)? = null,
    onCancelExport: (() -> Unit)? = null,
    onResetExportState: (() -> Unit)? = null,
    backupFiles: List<com.nasmusic.tv.util.BackupFileUtils.BackupFile> = emptyList(),
    backupMessage: com.nasmusic.tv.data.model.BackupMessage? = null,
    onRefreshBackupFiles: (() -> Unit)? = null,
    onExportBackup: (() -> Unit)? = null,
    onImportBackup: ((Uri) -> Unit)? = null,
    onDeleteBackup: ((Uri) -> Unit)? = null,
    onConsumeBackupMessage: (() -> Unit)? = null,
    onScanTransferBackup: (() -> Unit)? = null,
    onImportBackupFile: (() -> Unit)? = null,
    playlistImportHistory: List<com.nasmusic.tv.data.model.PlaylistImportHistoryItem> = emptyList(),
    playlistImportMessage: com.nasmusic.tv.data.model.BackupMessage? = null,
    onImportPlaylistFile: (() -> Unit)? = null,
    onImportPlaylistLocalFile: (() -> Unit)? = null,
    onExportPlaylist: (() -> Unit)? = null,
    onPullPlaylist: (() -> Unit)? = null,
    playlistPullEnabled: Boolean = true,
    playlistPullUnavailableReason: String? = null,
    onOpenImportedPlaylist: ((String) -> Unit)? = null,
    onConsumePlaylistImportMessage: (() -> Unit)? = null,
    selectedSection: SettingsSection? = null,
    logs: LogSnapshot = LogSnapshot(),
    onRefreshLogs: () -> Unit = {},
    onClearLogs: () -> Unit = {},
    logsMinLevel: String = LogStore.LEVEL_DEBUG,
    onSelectLogsMinLevel: (String) -> Unit = {},
    /** v2.39.45（用户指定）：缓存管理页 —— NAS 曲库缓存（重建进度 + 概况） */
    nasCacheRebuild: com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheRebuildState =
        com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheRebuildState.Idle,
    nasCacheInfo: com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheInfo =
        com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheInfo(0L, 0, 0),
    /** v2.39.45：缓存管理页 —— 百度网盘索引缓存状态（迁自来源页卡③） */
    baiduEnabled: Boolean = false,
    baiduLoggedIn: Boolean = false,
    baiduIndexScanned: Int = 0,
    baiduIndexScanning: Boolean = false,
    baiduApicExtracting: Boolean = false,
    baiduApicExtracted: Int = 0,
    baiduApicTotal: Int = 0,
    /** v2.39.45：缓存管理页动作（NAS 重建/清除 + 百度重建） */
    onRebuildNasCache: () -> Unit = {},
    onClearNasCache: () -> Unit = {},
    onRebuildBaiduIndex: (() -> Unit)? = null,
    displaySection: SettingsSection,
    sectionListState: LazyListState,
) {
    val toastContext = LocalContext.current.applicationContext
    var showClearDownloadsConfirm by remember { mutableStateOf(false) }

    // 待删除的备份文件（非空时显示确认弹窗）
    var backupToDelete by remember {
        mutableStateOf<com.nasmusic.tv.util.BackupFileUtils.BackupFile?>(null)
    }


    // 进入"数据管理"分区时刷新备份文件列表
    // 2026-09-25 审查修复（8-2）：竖屏两级页下 activeSection 恒为 GENERAL（侧栏不渲染），
    // key 用 activeSection 会让手机进 DATA 分区永不刷新。displaySection 横屏==activeSection、
    // 竖屏==selectedSection，两端语义统一。
    LaunchedEffect(displaySection) {
        if (displaySection == SettingsSection.DATA) onRefreshBackupFiles?.invoke()
    }

    // v2.39.4：进入「日志」分区时刷新一次 —— 日志是外部（AppLog / 崩溃处理器）随时
    // 追加的，不在进页时读一次，页面会一直停在进页前的旧快照上。
    LaunchedEffect(displaySection) {
        if (displaySection == SettingsSection.LOGS) onRefreshLogs()
    }

    // 备份操作结果消息显示后自动消费
    //
    // ⚠️ v2.36.2：**失败消息不自动消费**（真机反馈「点恢复静默失败无提示」）。
    // 恢复入口在备份文件列表的每一行里，用户点完仍停在列表位置；若消息 4s 就消失，
    // 等于什么提示都没有。失败信息保留到用户离开该分区 / 下一次操作覆盖它为止，
    // 配合下方「有新消息就滚到分区顶部」保证一定看得见。成功提示仍 4s 自动消失。
    LaunchedEffect(backupMessage) {
        val msg = backupMessage
        if (msg != null) {
            // 屏幕级落点：分区内那一行在列表顶部，SAF 返回时列表还在惯性滚动、
            // `animateScrollToItem` 会被取消并被 runCatching 吞掉 ⇒ 只靠那一行等于没提示。
            Toast.makeText(toastContext, msg.text, Toast.LENGTH_LONG).show()
            if (!msg.isError) {
                kotlinx.coroutines.delay(4000)
                onConsumeBackupMessage?.invoke()
            }
        }
    }

    // 备份结果消息出现在分区**顶部** → 把分区列表滚回顶部，否则用户在列表下方看不到它
    // （备份文件列表可能很长；DATA 分区整体是一个 item，故下标 0 即分区顶部）
    LaunchedEffect(backupMessage) {
        if (backupMessage != null) {
            runCatching { sectionListState.animateScrollToItem(0) }
        }
    }

    // 歌单导入结果消息：与 backupMessage 同口径（v2.36.2）——
    // 失败消息不自动消费，避免「导入失败静默无提示」；成功消息 4s 自动消失。
    LaunchedEffect(playlistImportMessage) {
        val msg = playlistImportMessage
        if (msg != null) {
            // 同 backupMessage：结果必须有一处不随列表滚动的落点
            Toast.makeText(toastContext, msg.text, Toast.LENGTH_LONG).show()
            if (!msg.isError) {
                kotlinx.coroutines.delay(4000)
                onConsumePlaylistImportMessage?.invoke()
            }
        }
    }

    // 歌单导入结果消息出现在分区顶部 → 滚回顶部（对齐 backupMessage）
    LaunchedEffect(playlistImportMessage) {
        if (playlistImportMessage != null) {
            runCatching { sectionListState.animateScrollToItem(0) }
        }
    }

    // T16：预解析字符串区已清空 —— 端点对话框的 title/hint 一律存 resId，
    // 由通用宿主在 Composable 作用域内 stringResource 解析（onShow 回调是非
    // Composable 上下文，不能调 stringResource）


    when (displaySection) {
        SettingsSection.DOWNLOAD -> {
            DownloadSettingsSection(
                state = DownloadSettingsState(
                    downloadStats = downloadStats,
                    downloadEnabled = downloadEnabled,
                    autoDownloadOnPlay = autoDownloadOnPlay,
                    autoDownloadLimit = autoDownloadLimit,
                    downloadLocation = downloadLocation,
                    exportState = exportState,
                    customAvailable = downloadCustomAvailable,
                    resolvedRootPath = downloadResolvedRootPath,
                ),
                actions = DownloadSettingsActions(
                    onToggleDownloadEnabled = onToggleDownloadEnabled,
                    onToggleAutoDownloadOnPlay = onToggleAutoDownloadOnPlay,
                    onChangeAutoDownloadLimit = onChangeAutoDownloadLimit,
                    onChangeDownloadLocation = onChangeDownloadLocation,
                    onClearAllDownloads = onClearAllDownloads,
                    onExportToDevice = onExportToDevice,
                    onCancelExport = onCancelExport,
                    onResetExportState = onResetExportState,
                ),
                onClearAllDownloadsRequested = { showClearDownloadsConfirm = true }
            )

        }
        SettingsSection.CACHE -> {
            CacheSettingsSection(
                state = CacheSettingsState(
                    settings = settings,
                    availableBytes = storageAvailableBytes,
                    cacheLimits = cacheLimits,
                    offlinePolicy = offlinePolicy,
                    // v2.39.45：NAS 曲库缓存（从「音乐来源」页迁入）
                    nasCacheRebuild = nasCacheRebuild,
                    nasCacheInfo = nasCacheInfo,
                    // v2.39.45：百度网盘索引缓存（从「音乐来源」页迁入）
                    baiduEnabled = baiduEnabled,
                    baiduLoggedIn = baiduLoggedIn,
                    baiduIndexScanned = baiduIndexScanned,
                    baiduIndexScanning = baiduIndexScanning,
                    baiduApicExtracting = baiduApicExtracting,
                    baiduApicExtracted = baiduApicExtracted,
                    baiduApicTotal = baiduApicTotal,
                ),
                actions = CacheSettingsActions(
                    onToggleCacheLyrics = onToggleCacheLyrics,
                    onToggleCacheCover = onToggleCacheCover,
                    onClearLyricsCache = onClearLyricsCache,
                    onClearCoverCache = onClearCoverCache,
                    onClearMvCache = onClearMvCache,
                    onClearSeparationArtifacts = onClearSeparationArtifacts,
                    onClearCoverUrlCache = onClearCoverUrlCache,
                    onClearExtractedCoverCache = onClearExtractedCoverCache,
                    onSetCacheLimit = onSetCacheLimit,
                    onSetOfflinePolicy = onSetOfflinePolicy,
                    // v2.39.45：NAS 缓存重建/清除 + 百度索引重建
                    onRebuildNasCache = onRebuildNasCache,
                    onClearNasCache = onClearNasCache,
                    onRebuildBaiduIndex = onRebuildBaiduIndex,
                )
            )

        }
        SettingsSection.DATA -> {
            DataSettingsSection(
                state = DataSettingsState(
                    backupFiles = backupFiles,
                    backupMessage = backupMessage,
                    playlistImportHistory = playlistImportHistory,
                    playlistImportMessage = playlistImportMessage,
                    quickPickStats = quickPickStats,
                    quickPickCategories = quickPickCategories,
                ),
                actions = DataSettingsActions(
                    onExportBackup = onExportBackup,
                    onImportBackup = onImportBackup,
                    onScanTransferBackup = onScanTransferBackup,
                    onImportBackupFile = onImportBackupFile,
                    onOpenPlayStats = onOpenPlayStats,
                    onImportPlaylistFile = onImportPlaylistFile,
                    onImportPlaylistLocalFile = onImportPlaylistLocalFile,
                    onExportPlaylist = onExportPlaylist,
                    onPullPlaylist = onPullPlaylist,
                    playlistPullEnabled = playlistPullEnabled,
                    playlistPullUnavailableReason = playlistPullUnavailableReason,
                    onOpenImportedPlaylist = onOpenImportedPlaylist,
                    onConsumePlaylistImportMessage = onConsumePlaylistImportMessage,
                    onOpenQuickPickStats = onOpenQuickPickStats,
                ),
                onDeleteRequested = { file -> backupToDelete = file }
            )

        }
        SettingsSection.LOGS -> {
            LogsSettingsSection(
                state = LogsSettingsState(
                    entries = logs.entries,
                    fileSizeBytes = logs.fileSizeBytes,
                    minLevel = logsMinLevel,
                ),
                actions = LogsSettingsActions(
                    onRefresh = onRefreshLogs,
                    onClear = onClearLogs,
                    onSelectMinLevel = onSelectLogsMinLevel,
                ),
            )

        }
        else -> {}
    }
    backupToDelete?.let { file ->
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { backupToDelete = null },
            properties = androidx.compose.ui.window.DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            )
        ) {
            BackHandler { backupToDelete = null }
            Column(
                modifier = Modifier
                    // 520dp 在竖屏（Compose 口径 ≈439dp）会被对话框窗口裁掉 ❌ → §2.4 对话框族
                    // 统一响应式尺寸（TV/横屏仍返回 `width(520.dp)`，逐字等价，B1）
                    .then(responsiveDialogSize(520.dp, scrollable = true))
                    .background(NasMusicColors.Surface, RoundedCornerShape(16.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.settings_delete_backup_confirm_title),
                    color = NasMusicColors.Warning,
                    fontSize = FontSize.subtitle()
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.settings_delete_backup_confirm_message, file.displayName),
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.button(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(modifier = Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)
                ) {
                    FocusableSurface(
                        onClick = { backupToDelete = null },
                        // 44dp 在竖屏只有 36.1 物理 dp ❌ → §2.7 换算抬到 56dp
                        modifier = Modifier.width(140.dp).height(portraitTouchTarget(44.dp)),
                        shape = RoundedCornerShape(10.dp),
                        focusedScale = 1.08f,
                        animationDurationMs = 150,
                        containerColor = NasMusicColors.SurfaceVariant,
                        contentColor = NasMusicColors.TextPrimary,
                        focusedContainerColor = NasMusicColors.Primary.copy(alpha = 0.25f),
                        focusedContentColor = NasMusicColors.TextPrimary
                    ) {
                        Text(
                            text = stringResource(R.string.common_cancel),
                            color = NasMusicColors.TextPrimary,
                            fontSize = FontSize.button(),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.fillMaxSize().padding(vertical = 12.dp)
                        )
                    }
                    FocusableSurface(
                        onClick = {
                            onDeleteBackup?.invoke(file.uri)
                            backupToDelete = null
                        },
                        // 44dp 在竖屏只有 36.1 物理 dp ❌ → §2.7 换算抬到 56dp
                        modifier = Modifier.width(140.dp).height(portraitTouchTarget(44.dp)),
                        shape = RoundedCornerShape(10.dp),
                        focusedScale = 1.08f,
                        animationDurationMs = 150,
                        containerColor = NasMusicColors.Warning,
                        contentColor = NasMusicColors.OnWarning,
                        focusedContainerColor = NasMusicColors.Warning.copy(alpha = 0.85f),
                        focusedContentColor = NasMusicColors.OnWarning,
                        requestFocusOnLaunch = true
                    ) {
                        Text(
                            text = stringResource(R.string.settings_delete_backup),
                            color = NasMusicColors.OnWarning,
                            fontSize = FontSize.button(),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.fillMaxSize().padding(vertical = 12.dp)
                        )
                    }
                }
            }
        }
    }

    // P1-17: 清空所有下载确认弹窗

    if (showClearDownloadsConfirm) {
        Dialog(
            onDismissRequest = { showClearDownloadsConfirm = false },
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false
            )
        ) {
            ConfirmDialog(
title = stringResource(R.string.settings_clear_downloads_title),
                message = stringResource(R.string.settings_clear_downloads_message),
                destructive = true,
                onConfirm = {
                    onClearAllDownloads?.invoke()
                    showClearDownloadsConfirm = false
                },
                onDismiss = { showClearDownloadsConfirm = false }
            )
        }
    }
}

/**
 * T16（方案 §5.3）：端点/文本编辑对话框的通用宿主描述。
 *
 * 「点行 → 弹 [TextInputDialog] → 确认回调」形态的对话框全部收敛到这一个 data class 上，
 * `SettingsScreen` 只持有一个 `endpointEditor: EndpointEditor?`；打开对话框 = 构造一个实例，
 * 关闭对话框 = 把它置回 null（**由 [onConfirm] 自己决定**——校验失败不置 null，
 * 对话框就保持打开，用户可继续改；这正是原 9 个宿主的关闭语义，行为不变）。
 *
 * @param titleRes 对话框标题资源（通用宿主在 Composable 作用域内 `stringResource` 解析，
 *   故 onShow 回调——非 Composable 上下文——里只能存 resId，不能存已解析字符串）
 * @param hintRes 输入框空态占位文字资源
 * @param value 打开对话框时的初始值（构造时快照；对话框打开期间设置值不变，语义与原实现一致）
 * @param masked 密码态（天气 API Key 用；输入框显示圆点，与原 `masked = true` 一致）
 * @param onConfirm 确认回调，入参为输入框当前文本；内部自行完成 trim / 校验 / 应用并决定是否关闭
 *
 * ⚠️ 与方案 §5.3 原文的 `(titleRes, descRes, value, onConfirm)` 有一处命名偏离：
 * `descRes` → [hintRes]（贴 [TextInputDialog] 的实参名，它本来就是输入框占位文字），
 * 并新增 [masked]。方案未覆盖的两个百度目录回退分支也并入了本宿主（目录树形态
 * 仍由 `showBaidu*Dialog` 布尔 + `BaiduDirPickerDialog` 承载，不同构不硬并）。
 */
internal data class EndpointEditor(
    val titleRes: Int,
    val hintRes: Int,
    val value: String,
    val masked: Boolean = false,
    val onConfirm: (String) -> Unit,
)
