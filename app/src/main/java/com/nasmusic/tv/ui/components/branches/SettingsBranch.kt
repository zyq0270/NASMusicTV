package com.nasmusic.tv.ui.components.branches

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.tv.material3.ExperimentalTvMaterial3Api
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.result.ActivityResult
import androidx.lifecycle.viewmodel.compose.viewModel
import android.widget.Toast
import com.nasmusic.tv.R
import com.nasmusic.tv.backend.photo.PhotoSourceKind
import com.nasmusic.tv.util.LocalFilePicker
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.data.model.Screen
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.ServerConfig
import com.nasmusic.tv.ui.viewmodel.MainViewModel
import com.nasmusic.tv.data.model.*
import com.nasmusic.tv.ui.screens.*
import com.nasmusic.tv.ui.screens.library.*
import com.nasmusic.tv.ui.screens.settings.*
import com.nasmusic.tv.ui.screens.netdisk.*
import com.nasmusic.tv.ui.screens.stats.*
import com.nasmusic.tv.ui.viewmodel.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * v2.39.44：NAS 曲库缓存状态收集（重建进度 + 概况）。
 *
 * ⚠️ 抽成独立 composable 的原因：`SettingsBranch` 主函数体已逼近 JVM 方法 64KB 上限
 * （MethodTooLargeException），两行 collectAsState 的字节码把它推过线 ⇒ 必须下沉。
 */
@Composable
internal fun rememberNasCacheState(
    viewModel: MainViewModel,
): Pair<com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheRebuildState, com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheInfo> {
    val rebuild by viewModel.nasCacheRebuild.collectAsState(
        initial = com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheRebuildState.Idle
    )
    val info by viewModel.nasCacheInfo.collectAsState(
        initial = com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheInfo(0L, 0, 0)
    )
    return rebuild to info
}

/**
 * v2.39.45：洛雪子块状态收集（从 SettingsBranchContent 下沉，MethodTooLarge 根治）。
 * 引擎可用性 / 脚本视图 / 验证态全部在本函数内收集。
 */
@Composable
internal fun rememberLxSubBlockState(
    viewModel: MainViewModel,
    settings: com.nasmusic.tv.data.model.AppSettings,
    networkPlatformKey: String,
): LxSubBlockState {
    val lxScriptViews by viewModel.lxScriptViews.collectAsState()
    val lxEngineAvailable by viewModel.lxEngineAvailable.collectAsState()
    val lxEngineUnavailableReason by viewModel.lxEngineUnavailableReason.collectAsState()
    val lxVerifyAll by viewModel.lxVerifyAll.collectAsState()
    return remember(
        lxScriptViews, lxEngineAvailable, lxEngineUnavailableReason, lxVerifyAll,
        settings.metingEnabled, settings.lxEnabled,
        networkPlatformKey, settings.metingApiBaseUrl,
    ) {
        val now = System.currentTimeMillis()
        LxSubBlockState(
            engineAvailable = lxEngineAvailable,
            engineReason = lxEngineUnavailableReason,
            metingEnabled = settings.metingEnabled,
            lxEnabled = settings.lxEnabled,
            scripts = lxScriptViews,
            verifyAll = lxVerifyAll,
            platformHint = lxPlatformHintOf(lxScriptViews, networkPlatformKey, now),
            neteaseOnlyEndpoint = com.nasmusic.tv.backend.network.MetingApiService
                .isNeteaseOnlyEndpoint(settings.metingApiBaseUrl),
            now = now,
        )
    }
}

/**
 * v2.39.45：模型下载态收集（从 SettingsBranchContent 下沉，MethodTooLarge 根治）。
 * 含「进入设置页刷新模型状态」副作用（LaunchedEffect）。
 */
@Composable
internal fun rememberModelDownloadState(
    viewModel: MainViewModel,
): ModelDownloadState {
    val settingsSection by viewModel.navVM.settingsSection.collectAsState(initial = null)
    val karaokeSectionOpen = settingsSection == SettingsSection.LYRICS_KARAOKE
    val modelDownloading: Flow<Boolean> = remember(karaokeSectionOpen) {
        if (karaokeSectionOpen) viewModel.downloadVM.modelDownloading else flowOf(false)
    }
    val modelDownloadProgressFlow: Flow<Float> = remember(karaokeSectionOpen) {
        if (karaokeSectionOpen) viewModel.downloadVM.modelDownloadProgress else flowOf(0f)
    }
    val modelDownloadedMBFlow: Flow<Long> = remember(karaokeSectionOpen) {
        if (karaokeSectionOpen) viewModel.downloadVM.modelDownloadedMB else flowOf(0L)
    }
    val modelTotalMBFlow: Flow<Long> = remember(karaokeSectionOpen) {
        if (karaokeSectionOpen) viewModel.downloadVM.modelTotalMB else flowOf(0L)
    }
    val modelDownloadingVal by modelDownloading.collectAsState(initial = false)
    val modelDownloadProgress by modelDownloadProgressFlow.collectAsState(initial = 0f)
    val modelDownloadedMB by modelDownloadedMBFlow.collectAsState(initial = 0L)
    val modelTotalMB by modelTotalMBFlow.collectAsState(initial = 0L)
    val modelSizeMB by viewModel.downloadVM.modelSizeMB.collectAsState()
    val modelDownloadError by viewModel.downloadVM.modelDownloadError.collectAsState()
    val modelPath by viewModel.downloadVM.modelPath.collectAsState()
    val modelDownloaded by viewModel.downloadVM.modelDownloaded.collectAsState()
    // 进入设置页时刷新模型状态（检查文件是否已下载）和下载统计
    LaunchedEffect(Unit) {
        viewModel.downloadVM.refreshModelStatus()
        viewModel.downloadVM.refreshDownloadStats()
    }
    return ModelDownloadState(
        settingsSection = settingsSection,
        modelDownloaded = modelDownloaded,
        modelDownloadingVal = modelDownloadingVal,
        modelDownloadProgress = modelDownloadProgress,
        modelDownloadedMB = modelDownloadedMB,
        modelTotalMB = modelTotalMB,
        modelSizeMB = modelSizeMB,
        modelDownloadError = modelDownloadError,
        modelPath = modelPath,
    )
}

/** 模型下载态快照（settingsSection 供分区门控，其余供歌词/K 歌分区与参数构造）。 */
internal data class ModelDownloadState(
    val settingsSection: com.nasmusic.tv.ui.screens.settings.SettingsSection?,
    val modelDownloaded: Boolean,
    val modelDownloadingVal: Boolean,
    val modelDownloadProgress: Float,
    val modelDownloadedMB: Long,
    val modelTotalMB: Long,
    val modelSizeMB: Double,
    val modelDownloadError: String?,
    val modelPath: String?,
)

/**
 * v2.39.45：照片墙运行态 + 动作构造（从 SettingsBranchContent 下沉，MethodTooLarge 根治）。
 * 权限/目录拒绝/各来源计数/扫描标志/人脸态全部在本函数内收集。
 */
@Composable
internal fun rememberPhotoWallState(
    viewModel: MainViewModel,
    coroutineScope: kotlinx.coroutines.CoroutineScope,
): Pair<PhotoWallRuntimeState, PhotoWallSettingsActions> {
    val photoWallPermissionState by viewModel.visualizerVM.photoPermissionState.collectAsState()
    val photoWallDirectoryReject by viewModel.visualizerVM.photoDirectoryReject.collectAsState()
    val photoWallPerSource by viewModel.visualizerVM.photoWall.perSourceCount.collectAsState()
    val photoWallMerged by viewModel.visualizerVM.photoWall.mergedCount.collectAsState()
    val photoWallStatuses by viewModel.visualizerVM.photoWall.statuses.collectAsState()
    val photoWallScanning by viewModel.visualizerVM.photoWall.scanning.collectAsState()
    val photoWallDisplay by viewModel.visualizerVM.photoWall.displayCount.collectAsState()
    val photoWallFaceScan by viewModel.visualizerVM.faceScanState.collectAsState()
    val faceScanSupported by viewModel.visualizerVM.faceScanSupported.collectAsState()
    val runtime = PhotoWallRuntimeState(
        permissionState = photoWallPermissionState,
        directoryReject = photoWallDirectoryReject,
        galleryCount = photoWallPerSource[PhotoSourceKind.GALLERY] ?: 0,
        externalCount = photoWallPerSource[PhotoSourceKind.EXTERNAL] ?: 0,
        jellyfinCount = photoWallPerSource[PhotoSourceKind.JELLYFIN] ?: 0,
        jellyfinStatus = photoWallStatuses[PhotoSourceKind.JELLYFIN],
        scanning = photoWallScanning,
        mergedCount = photoWallMerged,
        displayCount = photoWallDisplay,
        faceScanDone = photoWallFaceScan.done,
        faceScanTotal = photoWallFaceScan.total,
        faceScanPhase = photoWallFaceScan.phase,
        faceScanSupported = faceScanSupported,
    )
    val actions = PhotoWallSettingsActions(
        onToggleGallery = { v -> viewModel.visualizerVM.setGallerySourceEnabled(v) },
        onReselectPhotos = { viewModel.visualizerVM.requestGalleryPermission() },
        onPickDirectory = { viewModel.visualizerVM.requestPhotoDirectoryPick() },
        onRescan = { viewModel.visualizerVM.photoWall.rescan() },
        onToggleExternal = { v -> coroutineScope.launch { viewModel.prefs.photoWall.setExternalEnabled(v) } },
        onToggleJellyfin = { v -> coroutineScope.launch { viewModel.prefs.photoWall.setJellyfinEnabled(v) } },
        onToggleSourceBalance = { v -> coroutineScope.launch { viewModel.prefs.photoWall.setSourceBalance(v) } },
        onToggleCommonDirsOnly = { v -> coroutineScope.launch { viewModel.prefs.photoWall.setCommonDirsOnly(v) } },
        onToggleFacesOnly = { v -> coroutineScope.launch { viewModel.prefs.photoWall.setFacesOnly(v) } },
        onStartFaceScan = { viewModel.visualizerVM.startFaceScan() },
        onStopFaceScan = { viewModel.visualizerVM.stopFaceScan() },
        onClearFaceScan = { viewModel.visualizerVM.clearFaceScan() },
        onToggleRandomTransition = { v -> coroutineScope.launch { viewModel.prefs.photoWall.setRandomTransition(v) } },
        onChangeFixedTransition = { id -> coroutineScope.launch { viewModel.prefs.photoWall.setFixedTransition(id) } },
        onChangeTransitionMs = { ms -> coroutineScope.launch { viewModel.prefs.photoWall.setTransitionMs(ms) } },
        onChangeHoldMs = { ms -> coroutineScope.launch { viewModel.prefs.photoWall.setHoldMs(ms) } },
        onChangeScaleMode = { mode -> coroutineScope.launch { viewModel.prefs.photoWall.setScaleMode(mode) } },
        onToggleKenBurns = { v -> coroutineScope.launch { viewModel.prefs.photoWall.setKenBurns(v) } },
        onToggleAudioReactive = { v -> coroutineScope.launch { viewModel.prefs.photoWall.setAudioReactive(v) } },
        onTogglePulseZoom = { v -> coroutineScope.launch { viewModel.prefs.photoWall.setPulseZoom(v) } },
        onToggleBreathe = { v -> coroutineScope.launch { viewModel.prefs.photoWall.setBreathe(v) } }
    )
    return runtime to actions
}

/**
 * Settings 分支提取自 AppRoot（Method too large 根治：分支下沉 branches/）。
 * 分支体逐行搬迁，外层共享状态经参数注入。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SettingsBranch(
    viewModel: MainViewModel,
    settings: com.nasmusic.tv.data.model.AppSettings,
    isLoading: Boolean,
    isConnected: Boolean,
    serverDisplayName: String,
    serverConfig: ServerConfig,
    coverFilterEnabled: Boolean,
    coverFilterBlurRadius: Float,
    coverFilterDarkOverlay: Float,
    context: android.content.Context,
    coroutineScope: kotlinx.coroutines.CoroutineScope,
    onConnect: (ServerConfig) -> Unit,
) {
    SettingsBranchContent(
        viewModel = viewModel,
        settings = settings,
        isLoading = isLoading,
        isConnected = isConnected,
        serverDisplayName = serverDisplayName,
        serverConfig = serverConfig,
        coverFilterEnabled = coverFilterEnabled,
        coverFilterBlurRadius = coverFilterBlurRadius,
        coverFilterDarkOverlay = coverFilterDarkOverlay,
        context = context,
        coroutineScope = coroutineScope,
        onConnect = onConnect,
    )
}

/**
 * v2.39.45：SettingsBranch 的函数体下沉（MethodTooLarge 根治：主函数贴 JVM 64KB
 * 上限 ⇒ 整体搬进本 composable，SettingsBranch 只留薄包装）。
 * 参数与状态所有权逐字保留 —— 纯机械搬迁。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SettingsBranchContent(
    viewModel: MainViewModel,
    settings: com.nasmusic.tv.data.model.AppSettings,
    isLoading: Boolean,
    isConnected: Boolean,
    serverDisplayName: String,
    serverConfig: ServerConfig,
    coverFilterEnabled: Boolean,
    coverFilterBlurRadius: Float,
    coverFilterDarkOverlay: Float,
    context: android.content.Context,
    coroutineScope: kotlinx.coroutines.CoroutineScope,
    onConnect: (ServerConfig) -> Unit,
) {
                    val backendApiVersion by viewModel.serverVM.backendApiVersion.collectAsState(initial = "Unknown")
                    val apiVersions by viewModel.serverVM.apiVersions.collectAsState(initial = emptyList())
                    // F2-5：crossfade 设置状态
                    val crossfadeEnabled by viewModel.prefs.player.crossfadeEnabled.collectAsState(initial = false)
                    val crossfadeDurationSec by viewModel.prefs.player.crossfadeDurationSec.collectAsState(initial = 4)
                    val seamlessMode by viewModel.seamlessMode.collectAsState()
                    val replayGainEnabled by viewModel.replayGainEnabled.collectAsState()
                    // F2-7：应用内音量（PlayerViewModel 状态，独立于系统音量）
                    val appVolume by viewModel.playerVM.appVolume.collectAsState(initial = 1f)
                    // F2-6：音质档位
                    val qualityTier by viewModel.prefs.player.qualityTier.collectAsState(initial = 0)
                    // §10.411：下载位置真实状态。懒计算 + 按设置值 remember，避免每次重组都做外置卷探测。
                    val downloadRootInfo = remember(settings.downloadLocation) { viewModel.downloadRootInfo() }
                    val weatherApiKey by viewModel.prefs.weather.weatherApiKey.collectAsState(initial = "")
                    val tencentMapKey by viewModel.prefs.weather.tencentMapKey.collectAsState(initial = "")
                    val baiduConnectionState by viewModel.netVM.baiduConnectionState.collectAsState(initial = com.nasmusic.tv.ui.viewmodel.NetworkMusicViewModel.BaiduConnectionState.Off)
                    val baiduDeviceCode by viewModel.baiduDeviceCode.collectAsState(initial = null)
                    val baiduIndexScanned by viewModel.baiduIndexScanned.collectAsState(initial = 0)
                    val baiduIndexScanning by viewModel.baiduIndexScanning.collectAsState(initial = false)
                    val baiduApicExtracting by viewModel.baiduApicExtracting.collectAsState(initial = false)
                    val baiduApicExtracted by viewModel.baiduApicExtracted.collectAsState(initial = 0)
                    val baiduApicTotal by viewModel.baiduApicTotal.collectAsState(initial = 0)
                    var showBackupTransferDialog by remember { mutableStateOf(false) }
                    var showModelTransferDialog by remember { mutableStateOf(false) }
                    var showPlaylistImportDialog by remember { mutableStateOf(false) }
                    val branchContext = androidx.compose.ui.platform.LocalContext.current
                    val app = branchContext.applicationContext as com.nasmusic.tv.NasMusicApp
                    val playlistSyncVM: PlaylistSyncViewModel = viewModel(
                        factory = PlaylistSyncViewModel.factory(branchContext)
                    )
                    val playlistSyncState by playlistSyncVM.state.collectAsState()
                    val localPlaylists by viewModel.playlistVM.localPlaylists.collectAsState(initial = emptyList())
                    var playlistSyncMode by remember { mutableStateOf<PlaylistSyncDialogMode?>(null) }
                    // 审查 H7：设置→来源 歌单卡「推送到 NAS」入口（此前宿主固定传 null ⇒ 恒禁用）
                    var showPlaylistPush by remember { mutableStateOf(false) }
                    var pendingPlaylistExport by remember {
                        mutableStateOf<Pair<com.nasmusic.tv.data.model.LocalPlaylist, PlaylistExportFormat>?>(null)
                    }
                    fun exportPickedPlaylist(uri: android.net.Uri?) {
                        val pending = pendingPlaylistExport
                        pendingPlaylistExport = null
                        if (uri == null || pending == null) return
                        val resolver: (Song) -> com.nasmusic.tv.data.model.PlaylistSongRef? = {
                            com.nasmusic.tv.data.model.PlaylistSongRef.fromSong(it)
                        }
                        if (pending.second == PlaylistExportFormat.JSON) {
                            playlistSyncVM.exportJson(uri, pending.first.name, pending.first.songs, resolver)
                        } else {
                            playlistSyncVM.exportM3u(uri, pending.first.name, pending.first.songs, resolver)
                        }
                    }
                    val exportJsonLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.CreateDocument("application/json"), ::exportPickedPlaylist
                    )
                    val exportM3uLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.CreateDocument("audio/x-mpegurl"), ::exportPickedPlaylist
                    )
                    val activeConnection = app.backendRegistry.getActiveConnection()
                    val canPullPlaylists = activeConnection?.first?.capabilities?.playlistRead == true
                    val canPushPlaylists = activeConnection?.first?.capabilities
                        ?.let { it.playlistCreate && it.playlistAdd } == true
                    val pullUnavailableReason = if (isConnected && !canPullPlaylists) {
                        stringResource(R.string.playlist_sync_pull_unsupported)
                    } else null
                    val playlistSyncTerminalMessage = when {
                        playlistSyncState.busy -> null
                        playlistSyncState.completed -> playlistSyncSuccessMessage(playlistSyncState)
                        playlistSyncState.error != null -> playlistSyncErrorMessage(playlistSyncState)
                        else -> null
                    }
                    LaunchedEffect(playlistSyncTerminalMessage, playlistSyncMode) {
                        if (playlistSyncMode == null) {
                            playlistSyncTerminalMessage?.let {
                                Toast.makeText(branchContext, it, Toast.LENGTH_LONG).show()
                                playlistSyncVM.consumeTerminalEvent()
                            }
                        }
                    }
                    // 「从本地文件导入」三枚入口（备份 json / 歌单 / 分离模型）：文件已在这台设备上时
                    // 不必绕扫码 —— 扫码要求本 app 活着当服务端，手机一开浏览器就进后台被冻结。
                    // ⛔ 一律显示，不做「本机有没有选择器」的能力探测（v2.39.3 就是这样误判把行藏掉的）；
                    // 起不来由 launchDocumentPicker 把原因显示到对应区块顶部。
                    val backupFileLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.StartActivityForResult()
                    ) { result ->
                        val picked = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
                        if (picked != null) {
                            // 必须**在结果回调里同步**转持久授权（协程里补做会被系统当成授权已过期），
                            // 有了它这份文件才能在重启后继续留在备份列表里 —— 见 ImportedBackupRecord。
                            LocalFilePicker.persistRead(branchContext, picked)
                            viewModel.backupVM.importBackup(picked, fromLocalFile = true)
                        }
                    }
                    val playlistFileLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.OpenDocument()
                    ) { picked ->
                        if (picked != null) viewModel.playlistImportVM.importPlaylist(picked)
                    }
                    val modelFileLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.StartActivityForResult()
                    ) { result ->
                        val picked = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
                        if (picked != null) viewModel.downloadVM.importModelFromUri(picked)
                    }
                    // 修复（H-3）：组合内 runBlocking 同步读改为 Flow 订阅
                    val baiduConfig by viewModel.prefs.baidu.baiduConfigFlow.collectAsState(
                        initial = com.nasmusic.tv.data.model.CloudDriveConfig(com.nasmusic.tv.data.model.CloudDriveType.BAIDU)
                    )
                    val jamendoClientId by viewModel.prefs.network.jamendoClientIdFlow.collectAsState(initial = "")
                    val importedBackups by viewModel.prefs.importedBackups.collectAsState(initial = emptyList())
                    // v2.39.8：卡④ Meting 行的「当前平台」（与搜索结果页同一份 StateFlow）
                    val networkPlatformKey by viewModel.searchNetworkPlatform.collectAsState()
                    // v2.39.8：洛雪子块（方案 §7.1）—— 会话态在 MainViewModel，这里只做投影 + 接线
                    // v2.39.45：洛雪子块收集下沉（MethodTooLarge 根治）
                    val lxSubBlockState = rememberLxSubBlockState(viewModel, settings, networkPlatformKey)
                    val lxSubBlockActions = remember(viewModel) {
                        LxSubBlockActions(
                            onToggleEnabled = viewModel::setLxEnabled,
                            onToggleScript = { id, enabled -> viewModel.setLxScriptEnabled(id, enabled) },
                            onVerify = { id -> viewModel.verifyLxScript(id) },
                            onVerifyAll = viewModel::verifyAllLxScripts,
                            onStop = viewModel::stopLxVerify,
                            onRefreshAll = viewModel::refreshLxScripts,
                            onImportUrl = viewModel::importLxSource,
                            // onImport（打开输入框）由 SettingsScreen 覆盖 —— 对话框宿主在那边
                        )
                    }
                    val separationMode by viewModel.vocalVM.separationMode.collectAsState()
                    // K 歌页面默认模式（true=进入K歌默认伴唱，false=默认原唱）
                    val karaokeDefaultVocalRemoval by
                        viewModel.vocalVM.karaokeDefaultVocalRemoval.collectAsState()
                    // T10：歌词字号 / 高亮（与播放页 NowPlayingBranch 读的是同一份持久化 key）
                    val lyricsFontScale by viewModel.prefs.lyrics.lyricsFontScale.collectAsState(initial = 1.0f)
                    val lyricsHighlightMode by viewModel.lyricsHighlightMode.collectAsState()
                    // v2.36.0 竖屏设置两级页：当前进入的分区（null = 一级列表）。
                    // 状态归 NavigationViewModel —— AppRoot 的 BACK handler 需要读它（方案 §6.2 / K2）
                    //
                    // M39：这条从下面提前到这里，是因为紧接着的下载进度要按「当前分区」决定是否订阅。
                    val settingsSection by viewModel.navVM.settingsSection.collectAsState(initial = null)
                    // === F2-2b 睡眠定时器（常驻按钮状态，本页内收集） ===
                    val sleepTimerSt by viewModel.playerVM.sleepTimerState.collectAsState()
                    // v2.39.45：模型下载态（含分区门控的下载流订阅 + 进页刷新副作用）下沉
                    val modelState = rememberModelDownloadState(viewModel)
                    val hqErrorDetail by viewModel.vocalVM.hqErrorDetail.collectAsState()
                    // 歌单导入：最近导入记录 + 导入结果消息
                    val playlistImportHistory by viewModel.playlistImportVM.importHistory.collectAsState(initial = emptyList())
                    val playlistImportMessage by viewModel.playlistImportVM.importMessage.collectAsState(initial = null)
                    // 本地音乐（§5.6）：Room 已入库曲目数 —— 含已下载曲，不受总开关影响（D2）
                    val localMusicSongs by viewModel.localSongs.collectAsState(initial = emptyList())
                    // v2.39.0：当前均衡器预设（PLAYBACK 卡④只读呈现，改预要在 EqualizerScreen）
                    val equalizerPreset by viewModel.equalizerPreset.collectAsState(initial = com.nasmusic.tv.data.model.EqualizerPreset.NORMAL)
                    // v2.36.0 屏幕方向（L1 全局策略）
                    val screenOrientation by viewModel.prefs.display.screenOrientation.collectAsState(initial = "auto")
                    // v2.39.45：照片墙运行态 + 动作构造下沉（MethodTooLarge 根治）
                    val (photoWallRuntime, photoWallActions) = rememberPhotoWallState(viewModel, coroutineScope)
                    // T8b：剩余空间（CACHE「占用与存储」首行）
                    val storageAvailableBytes by viewModel.storageAvailableBytes.collectAsState()
                    val cacheLimits by viewModel.cacheLimits.collectAsState()
                    val offlinePolicy by viewModel.offlinePolicy.collectAsState()
                    // T16（§5.4）：网络探针状态（MainViewModel 持有，UI 只渲染 + 发意图）
                    val networkProbeRunning by viewModel.networkProbeRunning.collectAsState(initial = false)
                    val networkProbeStatus by viewModel.networkProbeStatus.collectAsState(initial = "")
                    // v2.39.4：运行日志快照（LOGS 分区；进页/刷新时由 VM 读 LogStore）
                    val logs by viewModel.logs.collectAsState()
                    val logsMinLevel by viewModel.logsMinLevel.collectAsState()
                    // v2.39.44：NAS 曲库缓存（重建进度 + 概况）—— 抽到 helper 防主函数超 64KB
                    val (nasCacheRebuild, nasCacheInfo) = rememberNasCacheState(viewModel)
SettingsScreenGeneral(
                        params =
SettingsScreenParams(
                        selectedSection = settingsSection,
                        onOpenSection = { viewModel.navVM.openSettingsSection(it) },
                        onCloseSection = { viewModel.navVM.closeSettingsSection() },
                        screenOrientation = screenOrientation,
                        onChangeScreenOrientation = { value ->
                        coroutineScope.launch { viewModel.prefs.display.setScreenOrientation(value) }
                        },
                        settings = settings,
                        onChangeThemeMode = { viewModel.updateThemeMode(it) },
                        onToggleAutoPlayNext = { viewModel.updateAutoPlayNext(it) },
                        onChangePlayMode = { viewModel.updateDefaultPlayMode(it) },
                        onToggleCacheLyrics = { viewModel.updateCacheLyrics(it) },
                        onToggleCacheCover = { viewModel.updateCacheCover(it) },
                        onClearLyricsCache = { viewModel.clearLyricsCache() },
                        onClearCoverCache = { viewModel.clearCoverCache() },
                        onClearMvCache = { viewModel.clearMvPersistentCache() },
                        onClearSeparationArtifacts = { viewModel.clearSeparationArtifacts() },
                        onClearCoverUrlCache = { viewModel.clearCoverUrlCache() },
                        onClearExtractedCoverCache = { viewModel.clearExtractedCoverCache() },
                        nasCacheRebuild = nasCacheRebuild,
                        nasCacheInfo = nasCacheInfo,
                        onRebuildNasCache = { viewModel.rebuildNasCache() },
                        onClearNasCache = { viewModel.clearNasCache() },
                        onClearBaiduIndexCache = { viewModel.clearBaiduIndexCache() },
                        storageAvailableBytes = storageAvailableBytes,
                        cacheLimits = cacheLimits,
                        offlinePolicy = offlinePolicy,
                        onSetCacheLimit = viewModel::setRoadmapCacheLimit,
                        onSetOfflinePolicy = { viewModel.setOfflinePolicy(it) },
                        onOpenEqualizer = { viewModel.navVM.navigateTo(Screen.Equalizer) },
                        onOpenNetdisk = { viewModel.navVM.navigateTo(Screen.Netdisk) },
                        onOpenServerPlaylists = { viewModel.navVM.navigateTo(Screen.PlaylistManagement) },
                        // 审查 H7：与 MineBranch 同口径接线（后端支持 playlistCreate + playlistAdd 时可用）
                        onPushLocalPlaylists = if (canPushPlaylists) ({
                            if (!playlistSyncState.busy) {
                                playlistSyncVM.prepare()
                                showPlaylistPush = true
                            }
                        }) else null,
                        onOpenPlayStats = { viewModel.navVM.navigateTo(Screen.PlayStats) },
                        quickPickStats = viewModel.quickPickStats.collectAsState(initial = emptyList()).value,
                        quickPickCategories = viewModel.quickPickCategories,
                        onOpenQuickPickStats = { category -> viewModel.openQuickPickStats(category) },
                        crossfadeEnabled = crossfadeEnabled,
                        crossfadeDurationSec = crossfadeDurationSec,
                        onToggleCrossfade = { viewModel.setCrossfadeEnabled(it) },
                        onChangeCrossfadeDuration = { viewModel.setCrossfadeDurationSec(it) },
                        seamlessMode = seamlessMode,
                        onChangeSeamlessMode = { viewModel.setSeamlessMode(it) },
                        replayGainEnabled = replayGainEnabled,
                        onToggleReplayGain = { viewModel.setReplayGainEnabled(it) },
                        appVolume = appVolume,
                        onChangeAppVolume = { viewModel.playerVM.setAppVolume(it) },
                        qualityTier = qualityTier,
                        onChangeQualityTier = { viewModel.setQualityTier(it) },
                        equalizerPresetName = stringResource(equalizerPreset.displayNameRes),
                        onClearQualityOverrides = { viewModel.clearAllQualityOverrides() },
                        onChangeMetingApiBaseUrl = { viewModel.updateMetingApiBaseUrl(it) },
                        mvApiBaseUrl = settings.mvApiBaseUrl,
                        onChangeMvApiBaseUrl = { viewModel.updateMvApiBaseUrl(it) },
                        lyricsKugouBaseUrl = settings.lyricsKugouBaseUrl,
                        onChangeLyricsKugouBaseUrl = { viewModel.updateLyricsKugouBaseUrl(it) },
                        lyricsNeteaseBaseUrl = settings.lyricsNeteaseBaseUrl,
                        onChangeLyricsNeteaseBaseUrl = { viewModel.updateLyricsNeteaseBaseUrl(it) },
                        jamendoClientId = jamendoClientId,
                        onChangeJamendoClientId = { viewModel.updateJamendoClientId(it) },
                        weatherApiKey = weatherApiKey,
                        onChangeWeatherApiKey = { viewModel.updateWeatherApiKey(it) },
                        tencentMapKey = tencentMapKey,
                        onChangeTencentMapKey = { viewModel.updateTencentMapKey(it) },
                        isNetworkTesting = networkProbeRunning,
                        networkTestStatus = networkProbeStatus,
                        onRunNetworkProbe = { viewModel.runNetworkProbe() },
                        visualizerQuality = settings.visualizerQuality,
                        onChangeVisualizerQuality = { viewModel.visualizerVM.setQuality(it) },
                        fontAdjustment = settings.fontAdjustment,
                        onChangeFontAdjustment = { viewModel.updateFontAdjustment(it) },
                        language = settings.language,
                        onChangeLanguage = { lang ->
                        coroutineScope.launch {
                        viewModel.updateLanguage(lang)
                        val activity = context as? android.app.Activity
                        if (activity != null) {
                        val pkg = activity.packageName
                        val mgr = activity.packageManager
                        val intent = mgr.getLaunchIntentForPackage(pkg)
                        intent?.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        if (intent != null) activity.startActivity(intent)
                        activity.finish()
                        }
                        }
                        },
                        backupFiles = viewModel.backupVM.backupFiles.collectAsState(initial = emptyList()).value,
                        backupMessage = viewModel.backupVM.backupMessage.collectAsState(initial = null).value,
                        onRefreshBackupFiles = { viewModel.backupVM.refreshBackupFiles() },
                        onExportBackup = { viewModel.backupVM.exportBackup() },
                        onImportBackup = { uri -> viewModel.backupVM.importBackup(uri) },
                        onDeleteBackup = { uri -> viewModel.backupVM.deleteBackup(uri) },
                        onConsumeBackupMessage = { viewModel.backupVM.consumeBackupMessage() },
                        onScanTransferBackup = { showBackupTransferDialog = true },
                        onImportBackupFile = {
                        launchDocumentPicker(backupFileLauncher, LocalFilePicker.BACKUP_MIME_TYPES) {
                        viewModel.backupVM.reportBackupFailure(it)
                        }
                        },
                        playlistImportHistory = playlistImportHistory,
                        playlistImportMessage = playlistImportMessage,
                        onImportPlaylistFile = { showPlaylistImportDialog = true },
                        onImportPlaylistLocalFile = {
                        launchOpenDocument(playlistFileLauncher, LocalFilePicker.PLAYLIST_MIME_TYPES) {
                        viewModel.playlistImportVM.reportImportFailure(it)
                        }
                        },
                        onExportPlaylist = {
                        if (!playlistSyncState.busy) {
                        playlistSyncVM.prepare()
                        playlistSyncMode = PlaylistSyncDialogMode.EXPORT
                        }
                        },
                        onPullPlaylist = if (isConnected) ({
                        if (canPullPlaylists && !playlistSyncState.busy) {
                        playlistSyncVM.prepare()
                        playlistSyncMode = PlaylistSyncDialogMode.PULL
                        playlistSyncVM.loadRemotePlaylists()
                        }
                        }) else null,
                        playlistPullEnabled = canPullPlaylists,
                        playlistPullUnavailableReason = pullUnavailableReason,
                        onOpenImportedPlaylist = { _ -> viewModel.navVM.navigateTo(Screen.Mine) },
                        onConsumePlaylistImportMessage = { viewModel.playlistImportVM.consumeImportMessage() },
                        baiduEnabled = baiduConfig.enabled,
                        baiduLoggedIn = baiduConnectionState is com.nasmusic.tv.ui.viewmodel.NetworkMusicViewModel.BaiduConnectionState.LoggedIn
                        || baiduConnectionState is com.nasmusic.tv.ui.viewmodel.NetworkMusicViewModel.BaiduConnectionState.DirMissing,
                        baiduConnecting = baiduConnectionState is com.nasmusic.tv.ui.viewmodel.NetworkMusicViewModel.BaiduConnectionState.Connecting,
                        baiduConnectionState = baiduConnectionState,
                        // —— 尾部运行时值并入（原 SettingsScreen 的 viewModel/照片墙等参数） ——
                        baiduDeviceCode = baiduDeviceCode,
                        baiduMusicRootDir = baiduConfig.musicRootDir,
                        baiduMvDir = baiduConfig.mvDir,
                        baiduIndexScanned = baiduIndexScanned,
                        baiduIndexScanning = baiduIndexScanning,
                        baiduApicExtracting = baiduApicExtracting,
                        baiduApicExtracted = baiduApicExtracted,
                        baiduApicTotal = baiduApicTotal,
                        onToggleBaiduEnabled = { viewModel.setSourceEnabled(com.nasmusic.tv.data.prefs.AppPreferences.SOURCE_BAIDU, it) },
                        onStartBaiduDeviceCode = { viewModel.netVM.startBaiduDeviceCodeFlow() },
                        onCancelBaiduDeviceCode = { viewModel.netVM.cancelBaiduDeviceCode() },
                        onLogoutBaidu = { viewModel.netVM.logoutBaidu() },
                        onChangeBaiduMusicRootDir = { viewModel.netVM.setBaiduMusicRootDir(it) },
                        onChangeBaiduMvDir = { viewModel.netVM.setBaiduMvDir(it) },
                        onListBaiduDirs = { viewModel.listBaiduDirs(it) },
                        onRebuildBaiduIndex = { viewModel.netVM.rebuildBaiduIndex() },
                        onNavigateToServerConnect = { viewModel.navVM.navigateTo(Screen.ServerConnect) },
                        onChangeDefaultNetworkSource = { viewModel.updateDefaultNetworkSource(it) },
                        onToggleSourceEnabled = { key, enabled -> viewModel.setSourceEnabled(key, enabled) },
                        networkPlatformKey = networkPlatformKey,
                        lxSubBlock = lxSubBlockState,
                        lxActions = lxSubBlockActions,
                        serverConfig = serverConfig,
                        isConnected = isConnected,
                        serverDisplayName = serverDisplayName,
                        backendApiVersion = backendApiVersion,
                        apiVersions = apiVersions,
                        isConnecting = isLoading,
                        onConnect = onConnect,
                        onDisconnect = { viewModel.serverVM.disconnect() },
                        coverFilterEnabled = coverFilterEnabled,
                        coverFilterBlurRadius = coverFilterBlurRadius,
                        coverFilterDarkOverlay = coverFilterDarkOverlay,
                        onToggleCoverFilter = { viewModel.updateCoverFilterEnabled(it) },
                        onChangeCoverBlurRadius = { viewModel.updateCoverFilterBlurRadius(it) },
                        onChangeCoverDarkOverlay = { viewModel.updateCoverFilterDarkOverlay(it) },
                        separationMode = separationMode,
                        onChangeSeparationMode = { viewModel.vocalVM.setSeparationMode(it) },
                        karaokeDefaultVocalRemoval = karaokeDefaultVocalRemoval,
                        onChangeKaraokeDefaultVocalRemoval = { viewModel.vocalVM.setKaraokeDefaultVocalRemoval(it) },
                        modelDownloaded = modelState.modelDownloaded,
                        modelDownloading = modelState.modelDownloadingVal,
                        modelDownloadProgress = modelState.modelDownloadProgress,
                        modelDownloadedMB = modelState.modelDownloadedMB,
                        modelTotalMB = modelState.modelTotalMB,
                        modelSizeMB = modelState.modelSizeMB,
                        modelDownloadError = modelState.modelDownloadError,
                        modelPath = modelState.modelPath ?: "",
                        hqErrorDetail = hqErrorDetail,
                        onDownloadModel = { viewModel.downloadVM.downloadModel() },
                        onDeleteModel = { viewModel.deleteModel() },
                        onRefreshModelStatus = { viewModel.downloadVM.refreshModelStatus() },
                        onScanTransferModel = { showModelTransferDialog = true },
                        onImportModelFile = {
                            launchDocumentPicker(modelFileLauncher, LocalFilePicker.ANY_MIME_TYPES) {
                                viewModel.downloadVM.reportModelImportFailure(it)
                            }
                        },
                        lyricsFontScale = lyricsFontScale,
                        lyricsHighlightMode = lyricsHighlightMode,
                        onChangeLyricsFontScale = { viewModel.updateLyricsFontScale(it) },
                        onChangeLyricsHighlightMode = { viewModel.setLyricsHighlightMode(it) },
                        customModelUrl = settings.modelDownloadUrl,
                        onChangeCustomModelUrl = { viewModel.saveCustomModelUrl(it) },
                        onResetCustomModelUrl = { viewModel.saveCustomModelUrl("") },
                        downloadEnabled = settings.downloadEnabled,
                        autoDownloadOnPlay = settings.autoDownloadOnPlay,
                        autoDownloadLimit = settings.autoDownloadLimit,
                        downloadLocation = settings.downloadLocation,
                        downloadCustomAvailable = downloadRootInfo.first,
                        downloadResolvedRootPath = downloadRootInfo.second,
                        onToggleDownloadEnabled = { viewModel.updateDownloadEnabled(it) },
                        onToggleAutoDownloadOnPlay = { viewModel.updateAutoDownloadOnPlay(it) },
                        onChangeAutoDownloadLimit = { viewModel.updateAutoDownloadLimit(it) },
                        onChangeDownloadLocation = { viewModel.updateDownloadLocation(it) },
                        onClearAllDownloads = { viewModel.downloadVM.clearAllDownloads() },
                        downloadStats = viewModel.downloadVM.downloadStats.collectAsState().value,
                        exportState = viewModel.exportState.collectAsState().value,
                        onExportToDevice = { viewModel.showExportDeviceDialog() },
                        onCancelExport = { viewModel.cancelExport() },
                        onResetExportState = { viewModel.resetExportState() },
                        photoWallRuntime = photoWallRuntime,
                        photoWallActions = photoWallActions,
                        localMusicLibraryCount = localMusicSongs.size,
                        onSetLocalMusicEnabled = { v -> viewModel.setLocalMusicEnabled(v) },
                        onRescanLocalMusic = { viewModel.refreshLocalMusic() },
                        logs = logs,
                        onRefreshLogs = { viewModel.refreshLogs() },
                        onClearLogs = { viewModel.clearLogs() },
                        logsMinLevel = logsMinLevel,
                        onSelectLogsMinLevel = { viewModel.setLogsMinLevel(it) },
                    )
                )
                // v2.39.45：对话框块下沉到 SettingsBranchDialogs（MethodTooLarge 根治：
                // 本函数贴 JVM 64KB 上限，对话框块含最重的 lambda，必须移出主函数）
                SettingsBranchDialogs(
                    viewModel = viewModel,
                    playlistSyncVM = playlistSyncVM,
                    playlistSyncState = playlistSyncState,
                    localPlaylists = localPlaylists,
                    playlistSyncMode = playlistSyncMode,
                    onModeChange = { playlistSyncMode = it },
                    showPlaylistPush = showPlaylistPush,
                    onDismissPlaylistPush = {
                        if (!playlistSyncState.busy) {
                            showPlaylistPush = false
                            playlistSyncVM.consumeTerminalEvent()
                        }
                    },
                    showBackupTransferDialog = showBackupTransferDialog,
                    showPlaylistImportDialog = showPlaylistImportDialog,
                    showModelTransferDialog = showModelTransferDialog,
                    onDismissBackupTransfer = { showBackupTransferDialog = false },
                    onDismissModelTransfer = { showModelTransferDialog = false },
                    onDismissPlaylistImport = { showPlaylistImportDialog = false },
                    modelPath = modelState.modelPath ?: "",
                    modelSizeMB = modelState.modelSizeMB,
                    importedBackups = importedBackups,
                    pendingPlaylistExport = pendingPlaylistExport,
                    onConsumePendingExport = { pendingPlaylistExport = null },
                    onSetPendingExport = { pendingPlaylistExport = it },
                    exportJsonLauncher = exportJsonLauncher,
                    exportM3uLauncher = exportM3uLauncher,
                    branchContext = branchContext,
                )
            }

/**
 * v2.39.45：设置页对话框块（从 [SettingsBranch] 下沉，MethodTooLarge 根治）。
 *
 * 状态所有权留在父 composable（`showXxxDialog` / `playlistSyncMode` / `pendingPlaylistExport`
 * 都是父函数的 remember 状态），本函数只负责渲染 + 经回调改状态 —— 与参数注入的
 * 分支下沉口径一致（§10.411 时代同型下沉）。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SettingsBranchDialogs(
    viewModel: MainViewModel,
    playlistSyncVM: PlaylistSyncViewModel,
    playlistSyncState: com.nasmusic.tv.ui.viewmodel.PlaylistSyncUiState,
    localPlaylists: List<com.nasmusic.tv.data.model.LocalPlaylist>,
    playlistSyncMode: PlaylistSyncDialogMode?,
    onModeChange: (PlaylistSyncDialogMode?) -> Unit,
    showPlaylistPush: Boolean = false,
    onDismissPlaylistPush: () -> Unit = {},
    showBackupTransferDialog: Boolean,
    showPlaylistImportDialog: Boolean,
    showModelTransferDialog: Boolean,
    onDismissBackupTransfer: () -> Unit,
    onDismissModelTransfer: () -> Unit,
    onDismissPlaylistImport: () -> Unit,
    modelPath: String?,
    modelSizeMB: Double,
    importedBackups: List<com.nasmusic.tv.data.model.ImportedBackupRecord>,
    pendingPlaylistExport: Pair<com.nasmusic.tv.data.model.LocalPlaylist, PlaylistExportFormat>?,
    onConsumePendingExport: () -> Unit,
    onSetPendingExport: (Pair<com.nasmusic.tv.data.model.LocalPlaylist, PlaylistExportFormat>) -> Unit,
    exportJsonLauncher: ManagedActivityResultLauncher<String, android.net.Uri?>,
    exportM3uLauncher: ManagedActivityResultLauncher<String, android.net.Uri?>,
    branchContext: android.content.Context,
) {
    // 扫码传输备份弹窗
    if (showBackupTransferDialog) {
        BackupTransferDialog(
            onRestore = { json -> viewModel.backupVM.restoreBackupFromJsonBlocking(json) },
            onBackupChanged = { viewModel.backupVM.refreshBackupFiles() },
            importedBackups = importedBackups,
            onDismiss = onDismissBackupTransfer
        )
    }
    // 扫码传输模型弹窗
    if (showModelTransferDialog) {
        ModelTransferDialog(
            modelPath = modelPath ?: "",
            modelSizeMB = modelSizeMB,
            onModelUploaded = { viewModel.downloadVM.refreshModelStatus() },
            onDismiss = onDismissModelTransfer
        )
    }
    // 歌单扫码上传导入弹窗（阶段5.5：TV 无 DocumentsUI，扫码是电视上的唯一入口；
    // 本机有文件选择器的设备另走「从本地文件导入」，见 playlistFileLauncher）
    if (showPlaylistImportDialog) {
        PlaylistImportUploadDialog(
            onFileReceived = { name, bytes ->
                viewModel.playlistImportVM.importRemoteFileBlocking(name, bytes)
            },
            onDismiss = onDismissPlaylistImport
        )
    }
    playlistSyncMode?.let { mode ->
        PlaylistSyncDialog(
            mode = mode,
            state = playlistSyncState,
            localPlaylists = localPlaylists,
            onExport = { playlist, format ->
                onSetPendingExport(playlist to format)
                onModeChange(null)
                val extension = if (format == PlaylistExportFormat.JSON) "json" else "m3u"
                val documentName = safePlaylistDocumentName(playlist.name) + "." + extension
                try {
                    if (format == PlaylistExportFormat.JSON) {
                        exportJsonLauncher.launch(documentName)
                    } else {
                        exportM3uLauncher.launch(documentName)
                    }
                } catch (e: ActivityNotFoundException) {
                    onConsumePendingExport()
                    AppLog.e("SettingsBranch", "CreateDocument unavailable", e)
                    Toast.makeText(
                        branchContext,
                        R.string.playlist_sync_selector_unavailable,
                        Toast.LENGTH_LONG,
                    ).show()
                }
            },
            onPull = { remote -> playlistSyncVM.pull(remote.id, remote.name) },
            onPush = { _, _ -> },
            onResume = { _, _ -> },
            onPrepareForPush = playlistSyncVM::prepareForPush,
            refForSong = playlistSyncVM::refForSong,
            onRefreshRemote = { playlistSyncVM.loadRemotePlaylists() },
            onDismiss = {
                if (!playlistSyncState.busy) {
                    onModeChange(null)
                    playlistSyncVM.consumeTerminalEvent()
                }
            },
        )
    }
    if (playlistSyncMode == null && playlistSyncState.busy) {
        PlaylistSyncProgressDialog(playlistSyncState)
    }
    // 审查 H7：设置→来源 的「推送到 NAS」对话框（与 MineBranch 同款 PUSH 模式）
    if (showPlaylistPush) {
        PlaylistSyncDialog(
            mode = PlaylistSyncDialogMode.PUSH,
            state = playlistSyncState,
            localPlaylists = localPlaylists,
            onExport = { _, _ -> },
            onPull = {},
            onPush = playlistSyncVM::push,
            onResume = playlistSyncVM::resumePush,
            onPrepareForPush = playlistSyncVM::prepareForPush,
            refForSong = playlistSyncVM::refForSong,
            onRefreshRemote = {},
            onDismiss = onDismissPlaylistPush,
        )
    }
}

/**
 * 洛雪平台提示（方案 §2.4.1 两级表）。
 *
 * ⛔ 判据只能是「**声明**里有没有该 source」和「**验证结果**是什么」，
 * 把「当前平台 = 网易」写死成条件会把这批源当下的能力固化成代码里的平台判断（§7.9）。
 *
 * @return null = 不提示（无验证结果 / 该平台有任一 ✅ / 声明尚未可知）
 */
private fun lxPlatformHintOf(
    scripts: List<LxScriptView>,
    platformKey: String,
    now: Long,
): LxPlatformHint? {
    val source = com.nasmusic.tv.backend.network.lx.LxPlatformMap.toLxSource(platformKey) ?: return null
    val enabled = scripts.filter { it.entry.enabled }
    if (enabled.isEmpty()) return null

    fun declaredOf(view: LxScriptView): Set<String> =
        (view.l1 as? com.nasmusic.tv.backend.network.lx.LxL1.Loaded)?.sources?.toSet()
            ?: view.result?.platforms?.keys
            ?: emptySet()

    // 声明只在脚本被加载（L1）后才知道：还没加载过的源不能拿来断言「无可用源」
    if (enabled.any { (it.l1 as? com.nasmusic.tv.backend.network.lx.LxL1.Loaded) == null && it.result == null }) {
        return null
    }

    val declaring = enabled.filter { source in declaredOf(it) }
    if (declaring.isEmpty()) return LxPlatformHint.NoDeclaredSource

    // 「全部 ❌」必须建立在「每一份声明都有结果」上 —— 缺结果 ≠ 死
    val statuses = declaring.map { it.platformOf(source) }
    if (statuses.any { it == null }) return null
    val present = statuses.filterNotNull()
    if (present.any { it.verdict != com.nasmusic.tv.backend.network.lx.LxPlatformVerdict.DEAD }) return null

    val newest = declaring.mapNotNull { it.result?.ts }.maxOrNull() ?: return null
    return LxPlatformHint.AllFailed(hoursAgo = (now - newest).coerceAtLeast(0L) / 3_600_000L)
}

private fun launchOpenDocument(
    launcher: ManagedActivityResultLauncher<Array<String>, android.net.Uri?>,
    mimeTypes: List<String>,
    onUnavailable: (String) -> Unit,
) {
    try {
        launcher.launch(mimeTypes.toTypedArray())
    } catch (e: ActivityNotFoundException) {
        AppLog.e("SettingsBranch", "OpenDocument unavailable", e)
        onUnavailable(e.message ?: "ActivityNotFoundException")
    }
}

private fun safePlaylistDocumentName(name: String): String =
    name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "playlist" }

/**
 * 打开系统文件选择器（三枚「从本地文件导入」入口共用）。
 *
 * ⛔ 起不来时必须把原因经 [onUnavailable] 显示到对应区块顶部：入口一律渲染、不做能力探测，
 * 静默失败在用户眼里就等于「没有这个功能」—— v2.39.3 用 `resolveActivity()` 探测，
 * 因 `<queries>` 没镜像目标 filter 的 mimeType 而在 MIUI 上误判成「本机没有选择器」，
 * 整行直接消失了。
 */
private fun launchDocumentPicker(
    launcher: ManagedActivityResultLauncher<Intent, ActivityResult>,
    mimeTypes: List<String>,
    onUnavailable: (String) -> Unit
) {
    try {
        launcher.launch(LocalFilePicker.openIntent(mimeTypes))
    } catch (e: ActivityNotFoundException) {
        AppLog.e("SettingsBranch", "系统文件选择器不可用", e)
        onUnavailable(e.message ?: "ActivityNotFoundException")
    }
}
