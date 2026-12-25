package com.nasmusic.tv.backend.download

import android.content.Context
import com.nasmusic.tv.backend.download.db.DownloadSongEntity
import com.nasmusic.tv.backend.download.db.DownloadStatus
import com.nasmusic.tv.backend.download.model.DownloadState
import com.nasmusic.tv.backend.download.model.DownloadSettings
import com.nasmusic.tv.backend.download.model.dedupeKey
import com.nasmusic.tv.backend.download.model.downloadKey
import com.nasmusic.tv.backend.download.model.downloadKeyOf
import com.nasmusic.tv.backend.network.QualityTiers
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * 下载编排器（见方案 §5）
 *
 * - 串行队列 1 个消费者（手动优先），避免抢占播放带宽
 * - 手动 / 自动双通道入队，重复入队幂等拦截
 * - 每 512KB 更新进度 + 空间复检
 * - 失败重试 ≤3 次（2s / 8s / 30s），404 不重试
 * - 崩溃恢复：清理 .tmp/.part + 重置未完成任务
 *
 * 生命周期由 NasMusicApp 持有（applicationScope），与 UI 通过 [downloadStates] StateFlow 通信。
 */
class SongDownloadManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val repo: DownloadRepository,
    private val storage: StorageGuard,
    private val paths: DownloadPathBuilder,
    /**
     * §10.411：当前写入根。必须与 [paths] 的 rootProvider 是同一个来源，
     * 否则 CUSTOM 下写文件去外置、清理/恢复却去看内置目录。
     */
    private val rootProvider: () -> File = { DownloadRootResolver.internalRoot(context) },
    /** 清理与崩溃恢复要看的门路：CUSTOM 生效时包含内置旧根 + 外置新根 */
    private val allRootsProvider: () -> List<File> = { listOf(DownloadRootResolver.internalRoot(context)) },
    private val resolver: StreamUrlResolver,
    private val tagWriter: MediaTagWriter,
    private val coverWriter: CoverFileWriter,
    private val lyricsProvider: suspend (Song) -> String?,
    private val settings: suspend () -> DownloadSettings,
    private val onNotify: (String) -> Unit,
    /** 下载完成即时入库回调（§7.5.5）：NasMusicApp 接管 → localMusicRepository.upsertDownloaded + 刷新 */
    private val onCompleted: (suspend (entity: DownloadSongEntity) -> Unit)? = null,
    /**
     * M1 修复（2026-12-20 复审）：取消落在 onCompleted 之后时，回滚 local_songs 中刚写入的条目。
     * 默认空实现，保证既有调用方和测试构造不变。
     */
    private val onReverted: (suspend (entity: DownloadSongEntity) -> Unit)? = null,
    /**
     * P0-1 修复（2026-09-16）：下载链路与播放链路共用同一套后端认证头注入。
     * 飞牛（fnOS）的 track/stream 端点要求 `Authorization: <userToken>` 请求头，
     * 播放链路经 BaiduHttpDataSourceFactory 拦截器注入，而下载此前用独立裸 client → 401。
     * 此处复用 BackendAuthHeaders.forHost（host 精确匹配，令牌不随 302 泄漏到第三方域）。
     */
    private val client: OkHttpClient = com.nasmusic.tv.util.LegacyTlsTrust.newBuilder()
        .addInterceptor { chain ->
            val req = chain.request()
            val headers = com.nasmusic.tv.backend.BackendAuthHeaders.forHost(req.url.host)
            if (headers.isEmpty()) chain.proceed(req)
            else {
                val b = req.newBuilder()
                headers.forEach { (k, v) -> b.header(k, v) }
                chain.proceed(b.build())
            }
        }
        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .build()
) {
    companion object {
        private const val TAG = "SongDownloadManager"
        /** G4-04：内嵌进行中标记后缀（崩溃恢复据此丢弃可能被截断的文件）。 */
        private const val INCOMPLETE_SUFFIX = ".incomplete"
        private const val PROGRESS_STEP = 512 * 1024          // 每 512KB 更新进度
        private const val MAX_RETRY = 3
        private val RETRY_DELAYS = longArrayOf(2000, 8000, 30_000)  // 2s / 8s / 30s
        private val NO_RETRY_CODES = setOf(404, 403)          // 404/403 不重试
        private const val MAX_FILE_SIZE_FALLBACK = 8L * 1024 * 1024  // 8MB 预估兜底
    }

    private val _downloadStates = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, DownloadState>> = _downloadStates.asStateFlow()

    /**
     * 队列元素：歌曲 + 是否自动下载 + 请求档位。
     *
     * v2.35.0 多码率：档位随任务一起入队，避免"入队时读全局档位、执行时已变化"的竞态。
     */
    private data class DownloadRequest(
        val song: Song,
        val auto: Boolean,
        val quality: Int,
        /** M2：入队瞬间领号；cancelAll 只递增世代号，消费者据此丢弃旧世代任务。 */
        val enqueueGeneration: Long
    )

    private val manualQueue = Channel<DownloadRequest>(Channel.UNLIMITED)
    private val autoQueue = Channel<DownloadRequest>(Channel.UNLIMITED)

    /**
     * P1-5 修复（2026-09-16）：cancelAll 改为「cancel 当前 Call + 置位 cancelRequested +
     * drain 排队任务」，不再 cancel/restart loop 协程。
     * 原实现 cancel loop 后立即 startLoop()，旧 loop 协程（阻塞在 socket 读上）尚未退出，
     * 新 loop 已开始消费 → 两个 executeDownload 并发，破坏「串行队列 1 个消费者」保证。
     * 现在 loop 常驻唯一实例；进行中的下载由 call.cancel() 触发 IO 异常，
     * executeDownload 的重试判定看到 cancelRequested=true 后不再重试、直接落 FAILED。
     */
    @Volatile
    private var cancelGeneration: Long = 0L

    /**
     * 当前任务的世代号（C08）。
     *
     * 原先是一个全局布尔 `cancelRequested`：`executeDownload` 开头把它复位成 false，
     * 而 `cancelAll()` 随时可能置 true ⇒ 存在两个方向的竞态：
     * ① 复位动作落在一个**已被取消、还没退出**的上一个任务的判定之前（它于是继续重试）；
     * ② 取消落在「复位之后、任务真正开始」之间（新任务一出生就带着取消状态）。
     *
     * 改成单调递增的世代号后，任务只在启动瞬间领号，判定退化为「我的号还是不是最新的」：
     * 复位动作彻底消失，两个方向的窗口都不存在。
     * ⚠️ 只有 loop() 这一个消费者，同一时刻只有一个 executeDownload ⇒ 单字段足够。
     */
    @Volatile
    private var activeTaskGeneration: Long = 0L

    /**
     * M4 修复（2026-10-06）：下载后置段（封面/歌词/rename/embed/落库）的取消检查点。
     * 该窗口内 currentCall 已置 null、cancelAll 的 call.cancel() 空操作，
     * 若不主动检查，cancelAll 标记的 FAILED 会被随后的 upsert(COMPLETED) 无条件覆盖。
     */
    private fun checkCancelled() {
        if (isCancelRequested()) throw DownloadCancelledException()
    }

    /** C08：本任务是否已被取消 —— 只比较世代号，不看任何复位过的布尔。 */
    private fun isCancelRequested(): Boolean = activeTaskGeneration != cancelGeneration

    /** M4 修复：取消专用异常——executeDownload 的重试判定看到后不重试、直接落 FAILED */
    private class DownloadCancelledException : java.io.IOException("download cancelled by user")

    /**
     * 当前进行中的下载 Call。
     * 仅 cancel 协程不会中断 OkHttp 的阻塞 socket 读，必须显式 call.cancel()，
     * 否则 cancelAll() 后旧下载仍会继续写盘（覆盖窗口）。
     */
    @Volatile
    private var currentCall: okhttp3.Call? = null

    init {
        // loop 常驻唯一消费者（P1-5 修复后 cancelAll 不再重启 loop）
        scope.launch(Dispatchers.IO) { loop() }
    }

    /**
     * 手动 / 自动入队（手动优先：手动队列非空时自动任务不抢占）
     *
     * @param quality v2.35.0 多码率：音质档位；仅 Meting 网络歌曲生效。
     *        默认 [QualityTiers.AUTO]（跟随端点默认，等价于改造前行为）。
     *        静默降级由执行阶段决定 —— 此处传的是**请求**档位，
     *        落库时用的是**实际命中**档位（见 [singleAttempt]）。
     */
    fun enqueue(song: Song, auto: Boolean, quality: Int = QualityTiers.AUTO) {
        // M2：generation 必须在**调用线程**领取，不能等异步 send 协程执行时再取。
        // cancelAll 递增 cancelGeneration 后，旧世代请求即使晚投递也会被消费者丢弃。
        val req = DownloadRequest(song, auto, quality, cancelGeneration)
        scope.launch(Dispatchers.IO) {
            (if (auto) autoQueue else manualQueue).send(req)
        }
    }

    private suspend fun loop() {
        while (true) {
            // 手动优先：先非阻塞检查手动队列
            val task = manualQueue.tryReceive().getOrNull()
            if (task != null) {
                executeDownload(task)
                continue
            }
            // 两队列都空时阻塞等待，select 按 clause 顺序优先（手动优先）
            val polled = select<DownloadRequest> {
                manualQueue.onReceive { it }
                autoQueue.onReceive { it }
            }
            executeDownload(polled)
        }
    }

    /**
     * 实际执行一次下载。
     * 带重试：失败在 [MAX_RETRY] 内按退避重试。
     *
     * 幂等：入口处检查 DB 状态，已 COMPLETED / DOWNLOADING 直接返回，避免重复下载。
     */
    private suspend fun executeDownload(req: DownloadRequest): DownloadResult {
        val song = req.song
        val auto = req.auto
        // 占位 key：解析完成前用"请求档位"标记状态，解析后若降级会迁移到实际档位 key
        var key = song.downloadKeyOf(req.quality)
        // M2：异步投递的请求必须校验入队世代。cancelAll 排空的是当时的队列快照，
        // 尚未 send 的任务可能绕过排空；这里丢弃旧世代，避免它领到取消后的新世代继续下载。
        if (req.enqueueGeneration != cancelGeneration) {
            AppLog.w(TAG, "drop stale queued task: ${song.title}, enqueueGen=${req.enqueueGeneration}, currentGen=$cancelGeneration")
            return DownloadResult.Cancelled
        }
        // C08：领的是**入队世代**，不是执行瞬间的最新世代；
        // 若 cancelAll 落在校验之后，isCancelRequested() 会立即失配并按取消处理。
        activeTaskGeneration = req.enqueueGeneration

        // 幂等检查：已在下载队列中或已完成 → 不重复下载
        val current = repo.get(key)
        if (current?.status == DownloadStatus.COMPLETED.name) {
            _downloadStates.update {
                it + (key to DownloadState.Completed(
                    current.audioPath ?: "",
                    coverPath = current.coverPath,
                    lyricPath = current.lyricPath,
                    embedded = current.embedded,
                    quality = current.quality
                ))
            }
            return DownloadResult.Already
        }
        if (current?.status == DownloadStatus.DOWNLOADING.name) {
            return DownloadResult.Duplicated
        }

        var attempt = 0
        while (true) {
            attempt++
            _downloadStates.update { it + (key to DownloadState.Downloading(0)) }
            val result = try {
                singleAttempt(req, attempt) { actualKey ->
                    // 解析后发现实际档位与占位 key 不同 → 迁移内存状态条目，避免残留孤儿
                    if (actualKey != key) {
                        _downloadStates.update { states ->
                            states - key + (actualKey to DownloadState.Downloading(0))
                        }
                        key = actualKey
                    }
                }
            } catch (e: StorageFullException) {
                onNotify(context.getString(R.string.download_storage_full))
                DownloadResult.StorageFull
            } catch (e: DownloadCancelledException) {
                // S4：取消专用异常 → Cancelled（不进重试、不计失败）
                DownloadResult.Cancelled
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "download failed: ${song.title} - ${e.message}", e)
                DownloadResult.Failure(e.message)
            }

            if (result is DownloadResult.Success || result is DownloadResult.Already) {
                if (result is DownloadResult.Already) {
                    // C07：入口幂等的 Already 分支已经写过 Completed，但 `singleAttempt` 里
                    // 「降级后二次去重」返回的 Already 没有 —— 那时 `_downloadStates[key]`
                    // 还停在 `Downloading(0)`（条目已被 onQualityResolved 迁到实际档位 key）
                    // ⇒ UI 永久卡在 0%，任务其实早就完成了。
                    // 按 DB 实际记录回填 Completed；库中若查不到就移除条目（不要留幽灵行）。
                    val record = repo.get(key)
                    _downloadStates.update { states ->
                        if (record != null && record.status == DownloadStatus.COMPLETED.name) {
                            states + (key to DownloadState.Completed(
                                record.audioPath ?: "",
                                coverPath = record.coverPath,
                                lyricPath = record.lyricPath,
                                embedded = record.embedded,
                                quality = record.quality
                            ))
                        } else {
                            states - key
                        }
                    }
                }
                return result
            }
            // G4-02：终态早返回必须清理内存状态 —— 循环开头已写入 Downloading(0)，
            // 直接 return 会让该曲永久停在 ⇣（且 enqueueManual 判成「已下载」）。
            // StorageFull 在建 DB 行之前返回，cancelAll 按 getUnfinished() 也清不到它。
            if (result is DownloadResult.QuotaExceeded || result is DownloadResult.Disabled) {
                _downloadStates.update { it - key }
                return result
            }
            if (result is DownloadResult.StorageFull || result is DownloadResult.NotDownloadable) {
                val reason = if (result is DownloadResult.StorageFull) {
                    context.getString(R.string.download_storage_full)
                } else {
                    "不可下载"
                }
                repo.updateStatus(key, DownloadStatus.FAILED, 0, reason)
                _downloadStates.update { it + (key to DownloadState.Failed(reason)) }
                return result
            }

            // P1-5：cancelAll 已置位 → 不再重试，直接落 FAILED
            if (result is DownloadResult.Cancelled || isCancelRequested()) {
                repo.updateStatus(key, DownloadStatus.FAILED, 0, "已取消")
                _downloadStates.update { it - key }
                // S4：无论取消在解析前、下载中还是落库后被认出，对外统一返回 Cancelled
                return DownloadResult.Cancelled
            }

            // 可重试失败：从 reason 中提取 HTTP 状态码，404/403 等不重试
            val reason = (result as? DownloadResult.Failure)?.reason
            val httpCode = reason?.removePrefix("HTTP ")?.toIntOrNull()
            val shouldNotRetry = httpCode != null && httpCode in NO_RETRY_CODES
            if (attempt <= MAX_RETRY && !shouldNotRetry && !isCancelRequested()) {
                val delayMs = RETRY_DELAYS.getOrElse(attempt - 1) { RETRY_DELAYS.last() }
                AppLog.d(TAG, "retry $attempt/$MAX_RETRY for ${song.title} in ${delayMs}ms")
                _downloadStates.update { it + (key to DownloadState.Queued) }
                delay(delayMs)
                continue
            }
            // 重试耗尽 → FAILED（key 为最后一次解析命中的档位，无降级信息时即请求档位）
            repo.updateStatus(key, DownloadStatus.FAILED, 0, reason ?: "下载失败")
            _downloadStates.update { it + (key to DownloadState.Failed(reason)) }
            onNotify(context.getString(R.string.download_failed_format, song.title))
            return result
        }
    }

    /**
     * 实际执行一次下载（多码率方案 §4.4.2：**解析在前、定 key 在后**）。
     *
     * 顺序调整的原因：档位要等解析直链之后才知道（静默降级），
     * 若沿用改造前"先按请求档建行、再解析"的顺序，降级时会残留一条
     * 永不完成的孤儿 DOWNLOADING 行（songKey 用请求档、实际文件落实际档）。
     *
     * @param onQualityResolved 解析完成后回调实际命中的 key（用于迁移内存状态条目）
     */
    private suspend fun singleAttempt(
        req: DownloadRequest,
        attempt: Int,
        onQualityResolved: suspend (String) -> Unit = {}
    ): DownloadResult {
        val song = req.song

        // 1. 解析直链（带降级信号）—— 必须在建行之前
        val result = resolver.resolveDetailed(song, req.quality)
        val url = result.url
            ?: return DownloadResult.Failure("无法获取下载链接")
        // 实际命中档位：降级后为降级到的档位，任务仍视为成功（§2.6 静默降级）
        val actual = result.actualQuality
        val key = song.downloadKeyOf(actual)
        if (result.isDowngradedFrom(req.quality)) {
            AppLog.i(TAG, "downgrade: requested=${req.quality} actual=$actual song=${song.title}")
        }
        // 通知编排层：key 已确定（可能与占位 key 不同）
        onQualityResolved(key)

        // 1.5 二次去重：降级后可能与"已下载的实际档位"重合（§4.5 必踩坑）
        if (repo.isDownloaded(song, actual)) {
            AppLog.i(TAG, "singleAttempt: already downloaded at actual=$actual, skip")
            return DownloadResult.Already
        }

        // 2. 预估大小 + 空间校验
        val estimated = headContentLength(url) ?: estimateFromSong(song)
        if (!storage.hasRoomFor(estimated)) {
            storage.notifyFullOnce(onNotify)
            return DownloadResult.StorageFull
        }

        // 3. 构造路径（扩展名与基名后缀均取**实际档位**）
        val ext = paths.extOf(url, song, actual)
        val p = paths.build(song, ext, actual)
        p.artistDir.mkdirs(); p.albumDir.mkdirs(); p.tmpFile.parentFile?.mkdirs()

        // 4. 建 DOWNLOADING 记录（songKey 与 quality 列均用实际档位）
        val entity = repo.newDownloadingEntity(
            song, resolver.sourceTypeOf(song), p.tmpFile.absolutePath, req.auto, actual
        )
        repo.upsert(entity)

        // 5. 下载到临时文件（内部做 Content-Length 完整性校验，失败即抛异常触发重试）
        // P2-1 修复（2026-09-16）：进度回调按 PROGRESS_STEP(512KB) 节流。
        // 原实现每个 8KB 块都做一次全 Map 拷贝 + StateFlow 发布 + DB 写，
        // 与「每 512KB 更新」注释不符，大 Map 时 UI 列表每 8KB 重组一次。
        var lastProgressStep = -1L
        downloadFile(url, p.tmpFile, estimated) { progress, written ->
            val step = written / PROGRESS_STEP
            if (step != lastProgressStep) {
                lastProgressStep = step
                _downloadStates.update { it + (key to DownloadState.Downloading(progress)) }
                repo.updateProgress(key, progress)
            }
            // 空间复查保持原有近似节奏（每 512KB 边界附近查一次）
            if (written % PROGRESS_STEP < 8192 && !storage.hasRoomFor(0)) {
                throw StorageFullException()
            }
        }

        // 6. 封面 + 歌词
        // M4 修复（2026-10-06，代码审查报告 §4）：downloadFile 返回后 currentCall 已在
        // finally 置 null，此后 cancelAll 的 call.cancel() 一律空操作——而 cancelAll 会把
        // 未完成任务标 FAILED，随后下方无条件 upsert(COMPLETED) 覆盖 FAILED，取消被静默
        // 吞掉、通知仍弹「已下载」。修复：每个 IO 边界（封面/歌词/rename/embed）检查
        // cancelRequested，已取消则走 CancelledException（executeDownload 的重试判定
        // 看到后不再重试、直接落 FAILED——与 call.cancel() 中断下载的路径同语义）。
        checkCancelled()
        coverWriter.writeArtistCover(p.artistDir, song)
        val coverBytes = coverWriter.writeAlbumCover(p.albumDir, song)
        val lrc = runCatching { lyricsProvider(song) }.getOrNull()

        // 7. 原子 rename 到最终路径（必须在 embed 之前，否则 .part 扩展名
        //    不在 EMBEDDABLE 集合中，supportsEmbedding() 返回 false 导致永远不内嵌）
        checkCancelled()
        // G4-04：embed 是**原地改写同一文件**。标记必须在 rename 到最终路径之前创建；
        // 若创建失败仍继续，后续 embed 会失去崩溃保护，且失败路径可能把坏文件标为 COMPLETED。
        val incompleteMarker = File(p.albumDir, p.finalFile.name + INCOMPLETE_SUFFIX)
        try {
            incompleteMarker.writeText("embedding", Charsets.UTF_8)
        } catch (e: Exception) {
            AppLog.w(TAG, "cannot create incomplete marker before rename: ${incompleteMarker.name}", e)
            runCatching { incompleteMarker.delete() }
            p.tmpFile.delete()
            return DownloadResult.NotDownloadable
        }
        if (!p.tmpFile.renameTo(p.finalFile)) {
            // 跨目录 rename 失败（极少数情况）：先把完整 tmp 复制到最终目录的 .part，
            // 再 rename 原子替换。S04-01：绝不 copyTo(finalFile, overwrite=true) 非原子直写
            // 最终目标，避免中途失败 / 崩溃在最终路径留下半截文件（见 V3-N02 反推护栏）。
            val part = File(p.finalFile.parentFile, "${p.finalFile.name}.part")
            val saved = runCatching {
                p.tmpFile.copyTo(part, overwrite = true)
                part.renameTo(p.finalFile)
            }.getOrDefault(false)
            runCatching { part.delete() }
            if (!saved) {
                p.tmpFile.delete()
                runCatching { incompleteMarker.delete() }
                return DownloadResult.Failure("文件保存失败")
            }
            p.tmpFile.delete()
        }

        // 8~9. 内嵌 + 落库
        //   ⚠️ rename 之后、DB 提交之前的任何异常都会把 finalFile 变成「孤儿」
        //   （recoverAfterCrash 只清 .part/.tmp），故在此统一 try/catch 主动清理。
        var completed: DownloadSongEntity? = null
        var coverPath: String? = null
        var lyricPath: String? = null
        var embedded = false

        /**
         * M1（2026-12-20 复审）：落库段的统一回滚。
         * 取消校验必须覆盖 repo.upsert(COMPLETED) 之后与 onCompleted 之后两个挂起点；
         * 只靠 rename 后的单次校验无法阻止「清空下载后歌曲复活」。
         */
        suspend fun dropCancelledCompletion(
            stage: String,
            record: DownloadSongEntity,
            undoLocalSongs: Boolean
        ) {
            AppLog.w(TAG, "cancel requested $stage, dropping completion: ${p.finalFile.absolutePath}")
            runCatching { p.finalFile.delete() }
            runCatching { File(p.albumDir, "${p.baseName}.lrc").delete() }
            runCatching { File(p.albumDir, "${p.baseName}.jpg").delete() }
            coverPath?.let { path -> runCatching { File(path).delete() } }
            lyricPath?.let { path -> runCatching { File(path).delete() } }
            runCatching { repo.delete(key) }
            if (undoLocalSongs) {
                runCatching { onReverted?.invoke(record) }
                    .onFailure { AppLog.w(TAG, "onReverted hook failed: ${it.message}", it) }
            }
            _downloadStates.update { it - key }
            // S3（2026-12-21 复审）：与 delete()/clearAll() 同口径回收空目录。
            // 旧实现只删文件 ⇒ 「清空下载」后磁盘上会留一批空的 歌手/专辑 目录。
            runCatching {
                val albumDir = p.finalFile.parentFile
                val artistDir = albumDir?.parentFile
                if (albumDir != null && albumDir.exists() && albumDir.listFiles()?.isEmpty() == true) albumDir.delete()
                if (artistDir != null && artistDir.exists() && artistDir.listFiles()?.isEmpty() == true) artistDir.delete()
            }
        }

        try {
            // M4 修复：embed 前终检（这是 upsert(COMPLETED) 前的最后取消机会）
            checkCancelled()
            // 8. 元数据内嵌（失败走旁路）
            val fileExt = p.finalFile.extension.lowercase()
            AppLog.d(TAG, "embed: file=${p.finalFile.name}, ext=$fileExt, supportsEmbed=${MediaTagWriter.supportsEmbedding(p.finalFile)}, coverBytes=${coverBytes?.size}, lrc=${lrc?.take(50)}")
            // G4-04：标记已在 rename 前创建；正常路径（含 embed 抛异常）一定在 finally 删标记。
            embedded = try {
                tagWriter.embed(p.finalFile, song, coverBytes, lrc)
            } finally {
                runCatching { incompleteMarker.delete() }
            }
            AppLog.d(TAG, "embed: result=$embedded, coverPath will be=${if (!embedded) "sidecar" else "null"}")
            if (!embedded) {
                // 内嵌失败才写 sidecar
                lrc?.let {
                    val lrcFile = File(p.albumDir, "${p.baseName}.lrc")
                    runCatching { lrcFile.writeText(it, Charsets.UTF_8) }.onSuccess { lyricPath = lrcFile.absolutePath }
                }
                coverBytes?.let {
                    val jpgFile = File(p.albumDir, "${p.baseName}.jpg")
                    runCatching { jpgFile.writeBytes(it) }.onSuccess { coverPath = jpgFile.absolutePath }
                }
            }
            AppLog.d(TAG, "embed: final coverPath=$coverPath, lyricPath=$lyricPath, embedded=$embedded")

            // 9. 更新 COMPLETED 记录
            val record = entity.copy(
                status = DownloadStatus.COMPLETED.name,
                progress = 100,
                audioPath = p.finalFile.absolutePath,
                coverPath = coverPath,
                lyricPath = lyricPath,
                embedded = embedded,
                fileSize = p.finalFile.length(),
                completedAt = System.currentTimeMillis()
            )
            // H2/M1：rename 之后、下载库落库之前的取消校验。
            // `cancelAll()` 只能中断下载流（currentCall）与重试判定；取消若发生在
            // 落库段之后，clearAll() 只做一次 getCompleted() 快照，无法覆盖后续写入。
            if (isCancelRequested()) {
                dropCancelledCompletion("after rename", record, undoLocalSongs = false)
                return DownloadResult.Cancelled
            }
            repo.upsert(record)
            // M1：repo.upsert 走 Dispatchers.IO，是与 cancelAll 的物理并行窗口。
            if (isCancelRequested()) {
                dropCancelledCompletion("after download db upsert", record, undoLocalSongs = false)
                return DownloadResult.Cancelled
            }
            completed = record
        } catch (e: Exception) {
            // 孤儿清理：删除已 rename 的最终音频 + 可能已写出的旁路文件，
            // 避免磁盘残留与 DB 计数不一致
            AppLog.w(TAG, "post-rename failure, cleaning orphan: ${p.finalFile.absolutePath}", e)
            runCatching { p.finalFile.delete() }
            runCatching { File(p.albumDir, "${p.baseName}.lrc").delete() }
            runCatching { File(p.albumDir, "${p.baseName}.jpg").delete() }
            throw e
        }
        val done = completed ?: return DownloadResult.Failure("文件保存失败")

        // 11. 即时入库 local_songs（§7.5.5）—— ⚠️ 必须在发 Completed 信号**之前**执行。
        // 竞态根因（真机 app.log 实测，2026-12-03）：MainViewModel 监听 songDownloadStates 的
        // Completed 计数，计数一变就立刻 loadAllRaw() 重读 local_songs 库 + updateMergedData()。
        // 若先发 Completed 再写库，reload 读到的仍是旧库（新歌未落库）⇒ 专辑/艺术家详情
        // 短暂列不出刚下载的歌，直到下一轮事件（进程重建 / 再下一首）偶然读到新值 ——
        // 表现为「点专辑时好时坏」。把写库提到前面，保证 reload 时库已含新歌。
        runCatching { onCompleted?.invoke(done) }
            .onFailure { AppLog.w(TAG, "onCompleted hook failed: ${it.message}", it) }

        // M1：onCompleted 本身是 suspend，取消可能在写 local_songs 期间插入。
        // 此时不仅要删文件/下载库/内存状态，还要回滚刚写入的 local_songs 条目。
        if (isCancelRequested()) {
            dropCancelledCompletion("after local_songs upsert", done, undoLocalSongs = true)
            return DownloadResult.Cancelled
        }

        _downloadStates.update {
            it + (key to DownloadState.Completed(
                p.finalFile.absolutePath,
                coverPath = coverPath,
                lyricPath = lyricPath,
                embedded = embedded,
                quality = actual
            ))
        }

        // 10. 触发媒体扫描（best-effort）
        triggerMediaScan(p.finalFile)
        onNotify(context.getString(R.string.download_completed_format, song.title))
        AppLog.i(TAG, "downloaded: ${p.finalFile.absolutePath}")
        return DownloadResult.Success(p.finalFile, actual)
    }

    /**
     * 下载流式写入临时文件，返回总字节数。
     *
     * 完整性校验：服务器声明的 Content-Length 是权威长度。若读到的字节数与声明不符
     * （服务器中途断流、代理截断），抛出 [IOException] 触发上层重试，避免半截文件
     * 被 rename + 内嵌 + 标记 COMPLETED。**0 字节同样算失败**（C16：`Content-Length: 0`
     * 的空响应 + `repo.isDownloaded` 的幂等检查会让用户永久留着一首空文件）。
     * 任何失败都会清理半成品，防止磁盘残留。
     */
    private suspend fun downloadFile(
        url: String,
        target: File,
        expected: Long,
        onProgress: suspend (Int, Long) -> Unit
    ): Long {
        val req = Request.Builder().url(url).build()
        val call = client.newCall(req)
        currentCall = call
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code}")
                }
                val body = resp.body ?: throw IllegalStateException("empty body")
                val declaredLength = body.contentLength() // -1 表示服务器未声明
                val total = if (expected > 0) expected else declaredLength.takeIf { it > 0 } ?: 0L
                var written = 0L
                val buf = ByteArray(8192)
                body.byteStream().use { input ->
                    FileOutputStream(target).use { output ->
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            written += n
                            val progress = if (total > 0) ((written * 100) / total).toInt().coerceIn(0, 99) else 0
                            onProgress(progress, written)
                        }
                    }
                }
                // 完整性校验：
                // ① 0 字节一律算失败（C16）—— `Content-Length: 0` 的空响应原先能一路走到
                //    rename + 内嵌 + 标 COMPLETED，而 `repo.isDownloaded` 的幂等检查
                //    又拦住后续自动重下 ⇒ 用户永久得到一首 0 字节的"已完成"歌曲。
                // ② 声明长度已知时要求严格相等（截断/代理断流 ⇒ 抛错触发重试）。
                // ③ 声明长度为 -1（chunked）时无法核对总量：截断通常由 IOException 暴露
                //    （见 catch），这里只兜住「一个字节都没读到」的退化情况。
                if (written <= 0L) {
                    throw IOException("empty download: written=$written, declared=$declaredLength")
                }
                if (declaredLength > 0 && written != declaredLength) {
                    throw IOException("incomplete download: $written/$declaredLength bytes")
                }
                return written
            }
        } catch (e: Exception) {
            // 失败/取消时清理半成品：避免截断文件残留，也避免被后续逻辑误判为完整文件
            runCatching { if (target.exists()) target.delete() }
            throw e
        } finally {
            if (currentCall === call) currentCall = null
        }
    }

    /** HTTP HEAD 获取 Content-Length（失败返回 null → 走预估） */
    private fun headContentLength(url: String): Long? = runCatching {
        val req = Request.Builder().url(url).head().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            resp.header("Content-Length")?.toLongOrNull()
        }
    }.getOrNull()

    /**
     * 按时长+码率预估大小；再回退 8MB。
     * P1-4 修复（2026-09-16）：Song.bitrate 单位是 kbps（Jellyfin 已 ÷1000、Navidrome/Subsonic 直接 kbps），
     * `durationMs/1000 * bitrate / 8` 结果单位是 **KB**，原实现直接按字节比较 → 差 1000 倍，
     * 预检形同虚设。现乘 1024L 对齐到字节。
     */
    private fun estimateFromSong(song: Song): Long {
        if (song.durationMs > 0 && song.bitrate > 0) {
            return song.durationMs / 1000 * song.bitrate / 8 * 1024L
        }
        return MAX_FILE_SIZE_FALLBACK
    }

    private fun triggerMediaScan(file: File) {
        runCatching {
            val mime = when (file.extension.lowercase()) {
                "mp3" -> "audio/mpeg"
                "flac" -> "audio/flac"
                "m4a", "mp4" -> "audio/mp4"
                "ogg" -> "audio/ogg"
                "wav" -> "audio/wav"
                else -> "audio/*"
            }
            android.media.MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mime), null)
        }.onFailure { AppLog.w(TAG, "media scan failed: ${it.message}") }
    }

    // ── 清除与删除（见方案 §8.7）──

    /** 取消所有进行中任务 + 删除 .part 临时文件 */
    suspend fun cancelAll() {
        // P1-5 修复（2026-09-16）：不再 cancel/restart loop（消除双 loop 并发窗口）。
        // ① 递增世代号 → 进行中任务（世代号已过期）在异常/重试判定处直接落 FAILED，不再重试
        cancelGeneration++
        // ② drain 排队未开始的任务（含手动与自动两条队列）
        while (manualQueue.tryReceive().getOrNull() != null) { /* drain */ }
        while (autoQueue.tryReceive().getOrNull() != null) { /* drain */ }
        // ③ cancel 进行中的 Call（中断阻塞 socket 读）
        runCatching { currentCall?.cancel() }
        currentCall = null
        // ④ 落库清理：未完成任务标记 FAILED + 删 .part 临时文件
        repo.getUnfinished().forEach { entity ->
            entity.tmpPath?.let {
                runCatching { File(it).delete() }
            }
            repo.updateStatus(entity.songKey, DownloadStatus.FAILED, 0, "已取消")
            _downloadStates.update { it - entity.songKey }
        }
    }

    /**
     * 清空全部已下载：删文件 + 清 downloads.db + 回收空目录。
     * @return (删除的歌曲数, 释放的字节数)
     */
    suspend fun clearAll(): Pair<Int, Long> = withContext(Dispatchers.IO) {
        cancelAll()
        val completed = repo.getCompleted()
        var freed = 0L
        var count = 0
        completed.forEach { entity ->
            val audio = entity.audioPath?.let { File(it) }
            if (audio != null && audio.exists()) {
                freed += audio.length()
                audio.delete()
                count++
            }
            entity.coverPath?.let { File(it).delete() }
            entity.lyricPath?.let { File(it).delete() }
            repo.delete(entity.songKey)
            _downloadStates.update { it - entity.songKey }
        }
        // 回收空目录（从每个下载根目录向上遍历删除空目录，保留根）
        runCatching {
            for (root in allRootsProvider()) {
                if (!root.exists()) continue
                root.walkTopDown().filter { it.isDirectory && it != root }
                    .sortedByDescending { it.absolutePath.length }
                    .forEach { dir -> if (dir.listFiles()?.isEmpty() == true) dir.delete() }
            }
        }
        AppLog.i(TAG, "clearAll: $count songs, $freed bytes freed")
        count to freed
    }

    /** 删除单首已下载歌曲（文件 + downloads.db + 回收空目录） */
    suspend fun delete(key: String): Boolean = withContext(Dispatchers.IO) {
        val entity = repo.get(key) ?: return@withContext false
        val audio = entity.audioPath?.let { File(it) }
        // L6（2026-12-20 审查）：audioPath 为空（只剩元数据的记录）不算「删除失败」，
        // 否则调用方会把「已经删干净」误报成部分失败。
        val ok = audio == null || audio.delete() || !audio.exists()
        entity.coverPath?.let { File(it).delete() }
        entity.lyricPath?.let { File(it).delete() }
        repo.delete(key)
        _downloadStates.update { it - key }
        // 回收空目录
        audio?.parentFile?.let { dir ->
            runCatching {
                val albumDir = dir
                val artistDir = albumDir.parentFile
                if (albumDir.exists() && albumDir.listFiles()?.isEmpty() == true) albumDir.delete()
                if (artistDir != null && artistDir.exists() && artistDir.listFiles()?.isEmpty() == true) artistDir.delete()
            }
        }
        ok
    }

    /** 查询某 songKey 的完成路径（供删除判定） */
    suspend fun pathOf(key: String): String? = repo.get(key)?.audioPath

    /**
     * 崩溃恢复（NasMusicApp.onCreate 调用）：
     * 1. 清理 .tmp/.part
     * 2. 重置 PENDING/DOWNLOADING → 检查最终文件是否已存在：存在 → COMPLETED，否则 → FAILED
     * 3. 校验 COMPLETED 记录文件是否存在，缺失 → FAILED
     */
    /**
     * P0-2 修复（2026-09-16）：为 DOWNLOADING/PENDING 记录反推最终文件路径。
     *
     * DOWNLOADING 记录创建时 audioPath 恒为 null（只有 tmpPath），崩溃发生在
     * 「rename 之后、COMPLETED 提交之前」时磁盘上已有最终文件但 DB 无从知晓。
     * 按 DownloadPathBuilder 的命名规则（artist/album/「NN - 」title.ext）在下载根目录
     * 反推；同时检查「title.ext」「title (2..10).ext」命中任一即视为孤儿完成文件。
     * 反推失败（如手动改过目录结构）则维持原 FAILED 行为，无害。
     */
    private fun recoverFinalPathOrNull(entity: com.nasmusic.tv.backend.download.db.DownloadSongEntity): String? {
        return runCatching {
            // G4-03：必须与写入侧共用同一规则（多艺术家取首位）。旧实现用整串 sanitize，
            // 对 "古天乐/萱萱" 这类会算出不同目录名 ⇒ 恢复恒 miss、完整文件成孤儿。
            val artist = paths.artistDirName(entity.artist)
            val album = DownloadPathBuilder.sanitize(entity.album.ifBlank { DownloadPathBuilder.DEFAULT_ALBUM }).ifBlank { DownloadPathBuilder.DEFAULT_ALBUM }
            if (entity.title.isBlank()) return null
            // §10.411：切换过下载位置后，旧文件可能仍在另一个根 —— 两个根都找。
            val relativeAlbumDir = "$artist/$album"
            val root = allRootsProvider().firstOrNull { File(it, relativeAlbumDir).exists() } ?: return null
            val albumDir = File(root, relativeAlbumDir)
            // G4-04：清理「内嵌中被杀」留下的坏文件 —— 带 .incomplete 标记说明该文件
            // 可能被 embed 截断，不能认领为完成，直接删除让用户重下。
            albumDir.listFiles { f -> f.isFile && f.name.endsWith(INCOMPLETE_SUFFIX) }?.forEach { marker ->
                val target = File(marker.parentFile, marker.name.removeSuffix(INCOMPLETE_SUFFIX))
                AppLog.w(TAG, "recover: discard file left mid-embed: ${target.name}")
                runCatching { target.delete() }
                runCatching { marker.delete() }
            }
            // P2 修复（2026-09-22 审查）：原候选名只拼 "title.ext"，与实际命名规则
            // baseNameWithQuality（"%02d - "曲号前缀 + " (128/192/320)"档位后缀）+
            // uniqueFile（" (2)"去重序号）不符——曲号>0 或非 AUTO 档的孤儿文件恢复
            // 大面积 miss → DB 落 FAILED 后反复重下，磁盘累积 "(2)" 副本。
            // 改为目录扫描 + 正则匹配完整命名规则（曲号前缀 / 档位后缀 / 去重序号
            // 全部可选段），同多命中取修改时间最新；ext 优先 DB containerExt。
            val safeTitle = Regex.escape(DownloadPathBuilder.sanitize(entity.title))
            val exts = if (entity.containerExt.isNotBlank()) listOf(entity.containerExt.lowercase())
                       else DownloadPathBuilder.AUDIO_EXTS.toList()
            for (ext in exts) {
                val pattern = Regex(
                    "^(?:\\d{2,3} - )?$safeTitle" +
                        "(?: \\((?:128|192|320)\\))?" +
                        "(?: \\(\\d{1,3}\\))?\\." + Regex.escape(ext) + "$",
                    RegexOption.IGNORE_CASE
                )
                val hit = albumDir.listFiles { f -> f.isFile && pattern.matches(f.name) }
                    // M08：⛔ 只按文件名正则匹配不够 —— 崩溃/断电可能在最终路径上留下**半截文件**，
                    // 被误标 COMPLETED 后 playableLocalUri 指向坏文件且永不重下。
                    // 追加两道校验：非空；DB 有 fileSize 记录时必须一致。
                    ?.filter { it.length() > 0L }
                    // V3-N02 修正：本函数只处理未完成任务（fileSize<=0，调用链见 recoverAfterCrash）。
                    // 该类最终文件是 .part + rename 原子替换（S04-01）落地的完整文件，不存在 copyTo
                    // 半截文件；此时没有权威 fileSize，仅凭「命名正则匹配 + length>0」认领，
                    // 否则函数对任何入参恒 null、完整文件成孤儿。仅当 DB 带有效 fileSize(>0) 时要求磁盘长度精确一致。
                    ?.filter { entity.fileSize <= 0L || it.length() == entity.fileSize }
                    ?.maxByOrNull { it.lastModified() }
                if (hit != null) return hit.absolutePath
            }
            null
        }.getOrNull()
    }

    suspend fun recoverAfterCrash() {
        withContext(Dispatchers.IO) {
            // 1. 清理每个下载根的 .tmp 下所有 .part（含切换位置前的旧根）
            for (root in allRootsProvider()) {
                val tmpDir = File(root, DownloadPathBuilder.TMP_DIR)
                if (tmpDir.exists()) {
                    tmpDir.listFiles()?.filter { it.extension == "part" }?.forEach { it.delete() }
                }
            }
            // 2. 逐条恢复未完成任务：最终文件已存在 → COMPLETED，否则清理残留 + FAILED
            // P0-2 修复（2026-09-16）：原实现读 entity.audioPath，但 DOWNLOADING 记录创建时
            // audioPath 恒为 null（只有 tmpPath），孤儿恢复分支永不命中（上次审查 P1-5 修复无效）。
            // 现在：优先用 DB 里已提交的 audioPath；没有则按 downloadRoot/artist/album/title
            // 反推最终路径（与 DownloadPathBuilder.build 的命名规则一致，含 " (2)" 去重序号排除）。
            repo.getUnfinished().forEach { entity ->
                val finalPath = entity.audioPath ?: recoverFinalPathOrNull(entity)
                if (finalPath != null && File(finalPath).exists()) {
                    // 下载已完成但 DB 未更新（崩溃在 rename 后、upsert 前）。
                    // 2026-09-25 审查修复（#5 僵尸完成记录）：原 updateStatus 只更新
                    // status/progress/errorMsg 三列，audioPath 仍为 null → playableLocalUri 恒 miss、
                    // executeDownload 幂等检查返回 Already 导致永远无法重下。改为整体 upsert，
                    // 回写 audioPath/fileSize/completedAt，与正常完成路径一致。
                    val finalFile = File(finalPath)
                    repo.upsert(
                        entity.copy(
                            status = DownloadStatus.COMPLETED.name,
                            progress = 100,
                            errorMsg = null,
                            audioPath = finalPath,
                            fileSize = finalFile.length(),
                            completedAt = System.currentTimeMillis()
                        )
                    )
                    _downloadStates.update {
                        it + (entity.songKey to DownloadState.Completed(
                            finalPath,
                            coverPath = entity.coverPath,
                            lyricPath = entity.lyricPath,
                            embedded = entity.embedded,
                            quality = entity.quality
                        ))
                    }
                } else {
                    // 清理残留 .part 临时文件
                    entity.tmpPath?.let { runCatching { File(it).delete() } }
                    repo.updateStatus(entity.songKey, DownloadStatus.FAILED, 0, "已中断")
                    _downloadStates.update { it - entity.songKey }
                }
            }
            // 3. 校验 COMPLETED 文件
            val completed = repo.getCompleted()
            completed.forEach { entity ->
                val f = entity.audioPath?.let { File(it) }
                if (f != null && !f.exists()) {
                    repo.updateStatus(entity.songKey, DownloadStatus.FAILED, 0, "文件缺失")
                    _downloadStates.update { it - entity.songKey }
                } else if (f != null) {
                    _downloadStates.update {
                        it + (entity.songKey to DownloadState.Completed(
                            f.absolutePath,
                            coverPath = entity.coverPath,
                            lyricPath = entity.lyricPath,
                            embedded = entity.embedded,
                            quality = entity.quality
                        ))
                    }
                }
            }
        }
    }

    /** 获取已下载状态 Map（供 UI 列表 collect） */
    fun snapshotStates(): Map<String, DownloadState> = _downloadStates.value

    /** 清空所有下载状态（供 MainViewModel.clearAllDownloads() 调用，同步内存 Map） */
    fun clearAllStates() {
        _downloadStates.update { emptyMap() }
    }
}

/** 下载结果枚举 */
sealed interface DownloadResult {
    data class Success(val file: java.io.File, val quality: Int = 0) : DownloadResult
    data object Already : DownloadResult
    data object Duplicated : DownloadResult
    data object QuotaExceeded : DownloadResult
    data object StorageFull : DownloadResult
    data object Disabled : DownloadResult
    data object NotDownloadable : DownloadResult
    /**
     * S4（2026-12-21 复审）：用户取消是**独立结论**，不是失败。
     *
     * 旧实现用 `Failure("已取消")` 返回：调用侧无法区分「网络断了」与「用户清了下载」，
     * 且与循环内「取消落 FAILED + 清内存态」的口径也不一致。
     */
    data object Cancelled : DownloadResult
    data class Failure(val reason: String?) : DownloadResult
}
