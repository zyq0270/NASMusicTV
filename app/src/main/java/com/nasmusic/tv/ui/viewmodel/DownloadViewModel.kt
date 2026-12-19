package com.nasmusic.tv.ui.viewmodel

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nasmusic.tv.NasMusicApp
import com.nasmusic.tv.R
import com.nasmusic.tv.backend.download.AutoDownloadController
import com.nasmusic.tv.backend.download.DownloadStats
import com.nasmusic.tv.backend.download.QualityProbe
import com.nasmusic.tv.backend.download.SongDownloadManager
import com.nasmusic.tv.backend.download.db.DownloadStatus
import com.nasmusic.tv.backend.download.model.DownloadState
import com.nasmusic.tv.backend.download.model.downloadKey
import com.nasmusic.tv.backend.download.model.downloadKeyOf
import com.nasmusic.tv.backend.download.model.isDownloadableSong
import com.nasmusic.tv.backend.network.NetworkSongId
import com.nasmusic.tv.backend.network.QualityTiers
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.StorageType
import com.nasmusic.tv.player.ModelDownloadManager
import com.nasmusic.tv.player.PlayerManager
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.util.LocalFilePicker
import com.nasmusic.tv.util.StorageUtils
import com.nasmusic.tv.util.rethrowIfCancellation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

/**
 * 下载域 ViewModel（R-1 拆分自 MainViewModel）：
 * 歌曲下载统计/清除/删除、模型下载状态管理。
 *
 * 依赖：SongDownloadManager、ModelDownloadManager、AutoDownloadController。
 */
class DownloadViewModel(
    app: Application,
    private val songDownloadManager: SongDownloadManager,
    private val modelDownloadManager: ModelDownloadManager,
    private val autoDownloadController: AutoDownloadController
) : AndroidViewModel(app) {

    private val nasMusicApp = app as NasMusicApp
    private val prefs = nasMusicApp.appPreferences
    private val playerManager: PlayerManager = nasMusicApp.playerManager

    private companion object {
        /** Meting 源标识：唯一支持多码率的网络源（方案 §2.5）；权威值见 NetworkSongId.METING_SOURCE（F5） */
        const val METING_SOURCE = NetworkSongId.METING_SOURCE
        /** 导入模型的最小字节数：低于此值直接判「挑错了文件」，不必再去算 166MB 的 SHA-256 */
        private const val MIN_MODEL_IMPORT_BYTES = 1L * 1024 * 1024
    }

    /** 直链解析器（复用 NasMusicApp 中已注入 detailed lambda 的实例） */
    private val resolver = nasMusicApp.downloadResolver

    /** 下载库（档位维度去重查询） */
    private val repo = nasMusicApp.downloadRepository

    // ===== v2.35.0 多码率：单曲下载码率选择（方案 §5.2.1）=====

    /**
     * 单曲下载的码率选择状态。
     *
     * 探测结果决定 UI 形态：多档 → [Pick] 弹面板；单档 → 不进入本状态（直接下载）；
     * 零档 → [None] 报错。探测中显示 [Probing]。
     */
    sealed interface QualityPickerState {
        val song: Song

        /** 正在探测可用音质（≈1.2s 封顶） */
        data class Probing(override val song: Song) : QualityPickerState

        /** 多档可用，弹面板选择。@param downloaded 已下载档位（置灰不可选） */
        data class Pick(
            override val song: Song,
            val available: List<Int>,
            val downloaded: Set<Int>
        ) : QualityPickerState

        /** 零档可用 → 错误提示，不入队 */
        data class None(override val song: Song) : QualityPickerState
    }

    private val _qualityPicker = MutableStateFlow<QualityPickerState?>(null)
    val qualityPicker: StateFlow<QualityPickerState?> = _qualityPicker.asStateFlow()

    /** S07-06：质量探测在途 Job 与代数闸门，连点两首歌时旧探测不得覆盖新面板 */
    private var qualityProbeJob: Job? = null
    private var qualityProbeGeneration = 0

    /** 需要父级刷新合并数据时的回调（由 MainViewModel 注入，避免子 VM 间直连） */
    var onLocalSongsChanged: (() -> Unit)? = null

    // ===== 歌曲下载 =====

    /**
     * 歌曲下载状态表 songKey → [DownloadState]。
     * 由 [SongDownloadManager] 维护的 StateFlow，UI 列表外层 collect 一次后作为参数传入行组件。
     */
    val songDownloadStates: StateFlow<Map<String, DownloadState>>
        get() = songDownloadManager.downloadStates

    /** 下载统计信息（歌曲数/歌词数/封面数/占用空间），供设置页展示 */
    private val _downloadStats = MutableStateFlow(DownloadStats())
    val downloadStats: StateFlow<DownloadStats> = _downloadStats.asStateFlow()

    /**
     * v1.12：已下载歌曲列表（「我的 → 下载」tab 数据源）。
     * 来自既有 DownloadRepository.getCompleted()，不新建数据源（E48）。
     */
    private val _downloadedSongs = MutableStateFlow<List<Song>>(emptyList())
    val downloadedSongs: StateFlow<List<Song>> = _downloadedSongs.asStateFlow()

    fun refreshDownloadedSongs() {
        viewModelScope.launch {
            val completed = withContext(Dispatchers.IO) { repo.getCompleted() }
            _downloadedSongs.value = completed.map { e ->
                Song(
                    id = e.songId.ifBlank { e.songKey },
                    title = e.title,
                    artist = e.artist,
                    album = e.album,
                    durationMs = e.durationMs,
                    bitrate = e.bitrate,
                    resolvedQuality = e.quality,
                    isLocalSong = true,
                    path = e.audioPath,
                    coverUrl = e.coverPath,
                )
            }
        }
    }

    /** 刷新下载统计（设置页进入时 + 下载完成时调用） */
    fun refreshDownloadStats() {
        viewModelScope.launch {
            _downloadStats.value = nasMusicApp.downloadRepository.getDownloadStats()
        }
    }

    /** 手动下载单曲（歌曲行 ⬇ 按钮）。受总开关与空间限制，不受自动下载配额限制 */
    fun downloadSong(song: Song) {
        // S07-06：新请求先取消在途探测并取本地代数，写回前校验，避免旧歌结果覆盖新歌面板
        qualityProbeJob?.cancel()
        val generation = ++qualityProbeGeneration
        // 无条件清掉旧面板状态：新请求若命中总开关 / 可下载性 / 非 Meting 源的早返回，
        // 既不写 _qualityPicker 也进不了 finally；而旧 Job 的 finally 因 generation 已变
        // 会跳过清理 ⇒ 上一首的 Probing 会残留。确实要弹窗的新请求会在协程内重新写入。
        _qualityPicker.value = null
        qualityProbeJob = viewModelScope.launch {
            // P1-15: 补齐 downloadNow 中的安全检查（enqueue → executeDownload 会跳过这些）
            // 1. 总开关
            val settings = prefs.appSettings.first()
            if (!settings.downloadEnabled) {
                Toast.makeText(
                    getApplication<Application>(),
                    R.string.settings_download_disabled_toast,
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            // 2. 可下载性（本地歌曲 / 天气电台不可下载）
            if (!isDownloadableSong(song)) return@launch

            // v2.35.0 多码率（方案 §5.2.1）：非 Meting 源无码率概念 → 直接按 AUTO 入队
            if (!song.isNetworkSong || song.networkSource != METING_SOURCE) {
                enqueueManual(song, QualityTiers.AUTO)
                return@launch
            }

            // 3. 探测可用档位（决定弹窗/直下/报错）
            _qualityPicker.value = QualityPickerState.Probing(song)
            try {
                val available = QualityProbe.probeAvailableQualities(song, resolver)
                if (generation != qualityProbeGeneration) return@launch
                if (available.isEmpty()) {
                    // 零档可用 → 错误提示，不入队
                    _qualityPicker.value = QualityPickerState.None(song)
                    return@launch
                }
                if (available.size == 1) {
                    // 仅一档 → 不弹窗，直接下载；但给一条轻提示（否则用户点完看不到任何变化）
                    _qualityPicker.value = null
                    val only = available.first()
                    val started = enqueueManual(song, only)
                    val label = getApplication<Application>().getString(
                        com.nasmusic.tv.backend.network.QualityTiers.labelResOf(only)
                    )
                    showMessage(
                        getApplication<Application>().getString(
                            if (started) R.string.quality_download_started else R.string.quality_already_downloaded,
                            label
                        )
                    )
                    return@launch
                }
                // 多档 → 弹码率选择面板（默认选中最高可用档）
                val downloaded = repo.downloadedQualitiesOf(song.id)
                    .filter { it.status == DownloadStatus.COMPLETED.name }
                    .map { it.quality }
                    .toSet()
                if (generation != qualityProbeGeneration) return@launch
                _qualityPicker.value = QualityPickerState.Pick(song, available, downloaded)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e("DownloadViewModel", "downloadSong quality probe failed", e)
                if (generation != qualityProbeGeneration) return@launch
                _qualityPicker.value = QualityPickerState.None(song)
            } finally {
                // 异常 / 取消仍未落地终态时解除 Probing（仅当前代，避免覆盖新请求的状态）
                if (generation == qualityProbeGeneration &&
                    _qualityPicker.value is QualityPickerState.Probing
                ) {
                    _qualityPicker.value = QualityPickerState.None(song)
                }
            }
        }
    }

    /** 用户在码率面板选定档位后调用 */
    fun downloadWithQuality(song: Song, quality: Int) {
        _qualityPicker.value = null
        viewModelScope.launch {
            val started = enqueueManual(song, quality)
            // v2.35.0 手机端修复：确认后必须给出反馈。
            // 原实现静默 return，用户点了「下载」看不到任何变化，误以为按钮无效。
            // 复用本类既有的 showMessage 通道（与 deleteModel 等操作的反馈一致）。
            val label = getApplication<Application>().getString(
                com.nasmusic.tv.backend.network.QualityTiers.labelResOf(quality)
            )
            showMessage(
                getApplication<Application>().getString(
                    if (started) R.string.quality_download_started else R.string.quality_already_downloaded,
                    label
                )
            )
        }
    }

    /** 关闭码率面板 */
    fun dismissQualityPicker() {
        _qualityPicker.value = null
    }

    /**
     * 内部：幂等检查 + 入队。
     *
     * @return true 表示已入队；false 表示因"已下载 / 下载中 / 已入队"而跳过
     *         （调用方据此给用户反馈，而不是静默无响应）
     */
    private suspend fun enqueueManual(song: Song, quality: Int): Boolean {
        val key = song.downloadKeyOf(quality)
        val state = songDownloadStates.value[key]
        if (state is DownloadState.Completed ||
            state is DownloadState.Downloading ||
            state is DownloadState.Queued
        ) {
            return false
        }
        songDownloadManager.enqueue(song, auto = false, quality = quality)
        return true
    }

    /**
     * 清空所有已下载歌曲：删除文件 + 清空 download_songs + 刷新 local_songs
     */
    fun clearAllDownloads() {
        viewModelScope.launch {
            val app = nasMusicApp
            val repo = app.downloadRepository
            val completed = repo.getCompleted()

            // 0. 无论 DB 是否有记录，都必须清空内存状态 Map
            //    （否则搜索结果仍显示"已下载"）
            app.songDownloadManager.clearAllStates()

            if (completed.isEmpty()) {
                // DB 已空，但 local_songs 可能有残留（路径不匹配导致之前没删干净）
                app.localMusicRepository.deleteByStorageType(StorageType.DOWNLOAD.name)
                onLocalSongsChanged?.invoke()
                _downloadStats.value = DownloadStats()
                refreshDownloadedSongs()
                return@launch
            }

            // 1. 删除所有音频文件
            // C07（2026-12-12 审查）：File.exists/length/delete 是阻塞 IO，留在 Main 上会卡遥控器。
            val deletedBytes = withContext(Dispatchers.IO) {
                var bytes = 0L
                for (e in completed) {
                    e.audioPath?.let { path ->
                        val f = java.io.File(path)
                        if (f.exists()) {
                            bytes += f.length()
                            f.delete()
                        }
                    }
                    // 清理旁路文件
                    e.coverPath?.let { java.io.File(it).delete() }
                    e.lyricPath?.let { java.io.File(it).delete() }
                }
                bytes
            }

            // 2. 清空 download_songs 表
            repo.deleteAll()

            // 3. 从 local_songs 移除所有下载类歌曲
            //    用 deleteByStorageType 而非 removeByPaths（后者按 audioPath 匹配，
            //    但 LocalSongEntity.path 存的是 "file://..." URI，与 audioPath 不匹配）
            app.localMusicRepository.deleteByStorageType(StorageType.DOWNLOAD.name)

            // 4. 刷新内存
            onLocalSongsChanged?.invoke()

            // 5. 提示
            // 2026-09-14：原先把 deletedBytes(Long 裸字节数) 直接塞进 %1$s，
            // UI 会显示"已清空全部下载（1234567890）"。改用 StorageUtils.formatSize
            // 输出人类可读体积（"1.18 GB"），同时消除 StringFormatMatches 告警。
            val msg = getApplication<Application>().getString(
                R.string.download_cleared,
                StorageUtils.formatSize(deletedBytes)
            )
            showMessage(msg)

            // 刷新下载统计
            _downloadStats.value = DownloadStats()
            refreshDownloadedSongs()
        }
    }

    /**
     * 删除单首已下载歌曲：删文件 + 删 download_songs 记录 + 从 local_songs 移除
     */
    fun deleteDownload(song: Song) {
        viewModelScope.launch {
            val app = nasMusicApp
            val repo = app.downloadRepository
            // G4-01：手动下载的网络曲恒落在带档位的键（`ntwk_<src>_<id>:q<quality>`），
            // 用无档位键 `song.downloadKey` 查库恒为 null ⇒ 旧实现静默 return，
            // 用户点 ✓ → 二次确认 → 什么都没发生（文件/DB/✓/提示全不动）。
            // 改为按 songId 取该曲全部已完成档位记录，逐条删除。
            val targets = repo.downloadedQualitiesOf(song.id)
                .filter { it.status == DownloadStatus.COMPLETED.name }
                .toMutableList()
            repo.get(song.downloadKey)
                ?.takeIf { it.status == DownloadStatus.COMPLETED.name }
                ?.let { legacy -> if (targets.none { it.songKey == legacy.songKey }) targets.add(legacy) }
            if (targets.isEmpty()) {
                AppLog.w("DownloadViewModel", "deleteDownload: no completed record for ${song.title}")
                showMessage(getApplication<Application>().getString(R.string.download_delete_not_found))
                return@launch
            }

            // 1. 如果当前正在播放此歌 → 暂停
            val current = playerManager.playerState.value.currentSong
            if (current?.id == song.id) {
                playerManager.pause()
            }

            withContext(Dispatchers.IO) {
                targets.forEach { entity ->
                    // 2. 删除文件（C07：阻塞 IO 移出主线程）
                    entity.audioPath?.let { path ->
                        val f = java.io.File(path)
                        if (f.exists()) {
                            f.delete()
                        }
                    }
                    entity.coverPath?.let { java.io.File(it).delete() }
                    entity.lyricPath?.let { java.io.File(it).delete() }
                }
            }
            targets.forEach { entity ->
                // 3. 删除 download_songs 记录
                repo.delete(entity.songKey)

                // 4. 从 local_songs 移除（path 存的是 "file://..." URI，需加前缀匹配）
                entity.audioPath?.let { path ->
                    app.localMusicRepository.removeByPaths(listOf("file://$path"))
                }
            }

            // 5. 刷新内存
            onLocalSongsChanged?.invoke()

            // 6. 提示
            val msg = getApplication<Application>().getString(R.string.download_deleted, song.title)
            showMessage(msg)

            // 刷新下载统计
            _downloadStats.value = app.downloadRepository.getDownloadStats()

            // 审查 M12：删除落库后再刷新「我的 → 下载」列表（原调用方删完立刻刷新有竞态）
            refreshDownloadedSongs()
        }
    }

    /** 操作结果消息（接 MainViewModel 的 connectMessage 通道语义） */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** S07-05：保存定时器 Job，新消息到来时取消上一个，避免旧 delay 清掉仍在显示期的新消息 */
    private var messageJob: Job? = null

    private fun showMessage(msg: String) {
        messageJob?.cancel()
        _message.value = msg
        messageJob = viewModelScope.launch {
            delay(2000)
            _message.value = null
        }
    }

    // ===== 模型下载 =====

    private val _modelDownloaded = MutableStateFlow(false)
    val modelDownloaded: StateFlow<Boolean> = _modelDownloaded
    private val _modelDownloading = MutableStateFlow(false)
    val modelDownloading: StateFlow<Boolean> = _modelDownloading
    private val _modelDownloadProgress = MutableStateFlow(0f)
    val modelDownloadProgress: StateFlow<Float> = _modelDownloadProgress
    private val _modelDownloadedMB = MutableStateFlow(0L)
    val modelDownloadedMB: StateFlow<Long> = _modelDownloadedMB
    private val _modelTotalMB = MutableStateFlow(0L)
    val modelTotalMB: StateFlow<Long> = _modelTotalMB
    private val _modelDownloadError = MutableStateFlow<String?>(null)
    val modelDownloadError: StateFlow<String?> = _modelDownloadError
    private val _modelSizeMB = MutableStateFlow(0.0)
    val modelSizeMB: StateFlow<Double> = _modelSizeMB
    private val _modelPath = MutableStateFlow("")
    val modelPath: StateFlow<String> = _modelPath

    /** 刷新模型下载状态（启动时/设置页进入时调用） */
    fun refreshModelStatus() {
        val mgr = modelDownloadManager
        _modelDownloaded.value = mgr.isModelDownloaded()
        _modelSizeMB.value = mgr.getModelSizeMB()
        _modelPath.value = mgr.getModelFile().absolutePath
    }

    /** 下载高质量分离模型（带进度回调） */
    fun downloadModel() {
        if (_modelDownloading.value) return
        val mgr = modelDownloadManager
        _modelDownloading.value = true
        _modelDownloadError.value = null
        _modelDownloadProgress.value = 0f
        _modelDownloadedMB.value = 0L
        _modelTotalMB.value = mgr.getExpectedSizeMB().toLong()
        viewModelScope.launch {
            // C36：`_modelDownloading` 必须由 finally 复位。
            // `ModelDownloadManager` 把常规失败都转成 String? 返回值，所以这里真正的风险
            // 只剩「取消 / 意外异常」—— 一旦漏掉，两个入口（下载、导入）都会因为
            // `if (_modelDownloading.value) return` 永久失灵，直到进程重启。
            try {
                val error = mgr.downloadModel { downloaded, total ->
                    _modelDownloadedMB.value = downloaded / (1024 * 1024)
                    _modelTotalMB.value = total / (1024 * 1024)
                    _modelDownloadProgress.value = if (total > 0) downloaded.toFloat() / total else 0f
                }
                if (error == null) {
                    _modelDownloaded.value = true
                    _modelSizeMB.value = mgr.getModelSizeMB()
                    _modelDownloadProgress.value = 1f
                } else {
                    _modelDownloadError.value = error
                    _modelDownloaded.value = false
                }
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e("DownloadViewModel", "downloadModel failed", e)
                _modelDownloadError.value = getApplication<Application>().getString(
                    R.string.model_msg_import_failed, e.message ?: e.javaClass.simpleName
                )
                _modelDownloaded.value = false
            } finally {
                _modelDownloading.value = false
            }
        }
    }

    /**
     * 从本地文件导入分离模型（SAF 选到的 `.onnx`，v2.39.4）。
     *
     * 与「在线下载」「扫码上传」共用同一条完整性标准：先复制进 `.importing` 临时文件，
     * SHA-256 与 [ModelDownloadManager.EXPECTED_SHA256] 一致才替换正式文件 ——
     * 挑错文件/截断文件都会留下明确报错，不会装成「已安装模型」再在推理时炸。
     * 进度复用下载那组 StateFlow，所以设置页上显示的是同一个进度条。
     */
    fun importModelFromUri(uri: android.net.Uri) {
        if (_modelDownloading.value) return
        val appCtx = getApplication<Application>()
        val mgr = modelDownloadManager
        _modelDownloading.value = true
        _modelDownloadError.value = null
        _modelDownloadProgress.value = 0f
        viewModelScope.launch(Dispatchers.IO) {
            val target = mgr.getModelFile()
            val tmp = File(target.parentFile, target.name + ".importing")
            try {
                val bytes = LocalFilePicker.copyToFile(appCtx, uri, tmp)
                _modelDownloadedMB.value = bytes / (1024 * 1024)
                _modelTotalMB.value = mgr.getExpectedSizeMB().toLong()
                if (bytes < MIN_MODEL_IMPORT_BYTES) {
                    _modelDownloadError.value = appCtx.getString(
                        R.string.model_msg_file_too_small, bytes / (1024 * 1024)
                    )
                    return@launch
                }
                val actualSha = ModelDownloadManager.sha256Of(tmp)
                if (!actualSha.equals(ModelDownloadManager.EXPECTED_SHA256, ignoreCase = true)) {
                    AppLog.e(
                        "DownloadViewModel",
                        "importModelFromUri: SHA-256 mismatch, size=$bytes, actual=$actualSha"
                    )
                    _modelDownloadError.value = appCtx.getString(
                        R.string.model_msg_sha_mismatch,
                        ModelDownloadManager.EXPECTED_SHA256.take(16), actualSha.take(16)
                    )
                    return@launch
                }
                target.delete()
                if (!tmp.renameTo(target)) throw java.io.IOException("renameTo failed")
                _modelDownloaded.value = true
                _modelSizeMB.value = mgr.getModelSizeMB()
                _modelPath.value = target.absolutePath
                _modelDownloadProgress.value = 1f
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e("DownloadViewModel", "importModelFromUri failed", e)
                _modelDownloadError.value = appCtx.getString(
                    R.string.model_msg_import_failed, e.message ?: e.javaClass.simpleName
                )
            } finally {
                if (tmp.exists()) tmp.delete()
                _modelDownloading.value = false
            }
        }
    }

    /** 把「导入没能开始」的原因显示出来（本机没有可用系统文件选择器时的可见报错） */
    fun reportModelImportFailure(reason: String) {
        _modelDownloadError.value = getApplication<Application>().getString(
            R.string.model_msg_import_failed, reason.take(60)
        )
    }

    /** 删除已下载的模型文件 */
    fun deleteModel(onModeFallback: () -> Unit) {
        val mgr = modelDownloadManager
        mgr.deleteModel()
        _modelDownloaded.value = false
        _modelSizeMB.value = 0.0
        _modelDownloadProgress.value = 0f
        // 若当前处于高质量模式，回退到快速模式（由调用方 VocalSeparation 域处理）
        onModeFallback()
    }

    /** AutoDownloadController 暴露（切歌判定链由 MainViewModel 的 currentSong 收集器调用） */
    fun onSongChanged(song: Song) {
        autoDownloadController.onSongChanged(song)
    }
}
