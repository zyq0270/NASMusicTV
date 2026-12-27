package com.nasmusic.tv.player

import android.content.Context
import android.os.SystemClock
import androidx.media3.exoplayer.ExoPlayer
import com.nasmusic.tv.backend.local.AudioHeaderRequest
import com.nasmusic.tv.backend.local.AudioHeaderSource
import com.nasmusic.tv.backend.local.LoudnessAnalyzer
import com.nasmusic.tv.backend.local.Media3AudioHeaderSource
import com.nasmusic.tv.backend.local.ReplayGainTagReader
import com.nasmusic.tv.data.model.LoudnessEntry
import com.nasmusic.tv.data.model.ReplayGainInfo
import com.nasmusic.tv.data.model.ReplayGainSource
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.SongSourceIdentity
import com.nasmusic.tv.data.model.VolumeBalance
import com.nasmusic.tv.data.prefs.AppPreferences
import com.nasmusic.tv.data.prefs.RoadmapPreferences
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.util.SongKeys
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.WeakHashMap

/**
 * Sole ExoPlayer volume writer and volume-balance coordinator (v2.40.7, see
 * docs/archive/volume-balance-dev-plan.md §12.6).
 *
 * - `player.volume` carries only appVolume × fadeFactor (from 0 to 1).
 * - Loudness balance gain (cut and boost) is pushed to [BalanceGainProcessor] through the
 *   [GainTarget] registered for each player (main player + crossfade player, per instance).
 * - Loudness source priority: L1 embedded ReplayGain/R128 tags → L2 on-play sampling
 *   (LoudnessAnalyzer, IO single-thread queue) → unity (original sound) when unmeasurable.
 * - Default OFF; OFF writes gain 1.0 and limiter disabled (bit-exact passthrough).
 */
class ReplayGainController private constructor(
    private val prefs: RoadmapPreferences?,
    private val appPrefs: AppPreferences?,
    private val headerSource: AudioHeaderSource?,
    private val appContext: Context?,
) {
    constructor(
        context: Context,
        prefs: RoadmapPreferences = RoadmapPreferences.getInstance(context),
        appPrefs: AppPreferences? = AppPreferences.getInstance(context),
        headerSource: AudioHeaderSource = Media3AudioHeaderSource(context),
    ) : this(
        prefs as RoadmapPreferences?,
        appPrefs as AppPreferences?,
        headerSource as AudioHeaderSource?,
        context.applicationContext as Context?,
    )

    /** Legacy fallback (CrossfadeController): no DataStore, no IO, gain always 1.0. */
    internal constructor() : this(null, null, null, null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Any()
    private val gains = mutableMapOf<String, ReplayGainInfo>()
    private val reading = mutableSetOf<String>()
    private val assignments = WeakHashMap<ExoPlayer, Assignment>()

    @Volatile
    private var balanceEnabled = false

    @Volatile
    private var targetLufs = VolumeBalance.TARGET_DEFAULT_LUFS

    @Volatile
    private var maxBoostDb = VolumeBalance.MAX_BOOST_LIMIT

    /** key → L2 measured entry (FAILED markers included). Guarded by [lock]. */
    private val loudness = mutableMapOf<String, LoudnessEntry>()

    /** player → processor handle (main player and each crossfade player instance). Guarded by [lock]. */
    private val processors = WeakHashMap<ExoPlayer, GainTarget>()

    /** LRU 64: key → 可读源（本地路径 / file:// / content:// / http(s) 流）。Access-order map: both read and write need [lock]. */
    private val localSources = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 64
    }

    /** Queued / in-flight sampling keys (dedupe). Guarded by [lock]. */
    private val sampling = mutableSetOf<String>()

    /** Transient failure counters. Guarded by [lock]. */
    private val transientFailures = mutableMapOf<String, Int>()

    /** key → uptimeMillis of last transient failure (retry cooldown). Guarded by [lock]. */
    private val transientFailureAt = mutableMapOf<String, Long>()

    /** Per-song L1 decision log dedupe (probe). Guarded by [lock]. */
    private val decisionLogged = mutableSetOf<String>()

    /** Concurrency 1 (Q4): sampling decodes run one at a time off the main thread. */
    private val samplingDispatcher = Dispatchers.IO.limitedParallelism(1)

    data class Assignment(
        val songKey: String,
        val generation: Long,
        val appVolume: Float,
        val fadeFactor: Float = 1f,
    )

    init {
        prefs?.let { prefs ->
            // ① L1: ReplayGain tag map (persisted).
            scope.launch {
                prefs.replayGainMapFlow().distinctUntilChanged().collect { persisted ->
                    synchronized(lock) {
                        persisted.forEach { (key, value) -> if (!gains.containsKey(key)) gains[key] = value }
                        assignments.forEach { (player, assignment) ->
                            if (persisted.containsKey(assignment.songKey)) {
                                writeLocked(player, assignment.appVolume, assignment.songKey, assignment.fadeFactor)
                            }
                        }
                    }
                }
            }
            // ② L2: measured loudness map. Whole-map replacement (clear + putAll) so a cache
            //    clear (empty emission) returns the current song to unity gain.
            scope.launch {
                prefs.volumeBalanceLoudnessFlow().distinctUntilChanged().collect { persisted ->
                    synchronized(lock) {
                        if (loudness != persisted) {
                            val changedKeys = (loudness.keys + persisted.keys)
                                .filter { loudness[it] != persisted[it] }
                            // Only clear transient failure counters on real content change (never on
                            // identical re-emissions), otherwise "3 transient fails → FAILED" never fires.
                            transientFailures.clear()
                            transientFailureAt.clear()
                            decisionLogged.clear()
                            loudness.clear()
                            loudness.putAll(persisted)
                            assignments.forEach { (player, a) ->
                                if (a.songKey in changedKeys) {
                                    writeLocked(player, a.appVolume, a.songKey, a.fadeFactor)
                                }
                            }
                        }
                    }
                }
            }
        }
        // ③ AppPreferences volume-balance settings (collect bodies stay on Main).
        appPrefs?.let { ap ->
            scope.launch {
                ap.volumeBalanceEnabled.distinctUntilChanged().collect { value ->
                    synchronized(lock) {
                        balanceEnabled = value
                        refreshAssignmentsLocked()
                    }
                    if (value) {
                        val keys = synchronized(lock) { assignments.values.map { it.songKey }.distinct() }
                        keys.forEach { maybeScheduleSampling(it) }
                    }
                }
            }
            scope.launch {
                ap.volumeBalanceTargetLufs.distinctUntilChanged().collect { value ->
                    synchronized(lock) {
                        targetLufs = VolumeBalance.clampTarget(value)
                        refreshAssignmentsLocked()
                    }
                }
            }
            scope.launch {
                ap.volumeBalanceMaxBoostDb.distinctUntilChanged().collect { value ->
                    synchronized(lock) {
                        maxBoostDb = value.coerceIn(0, VolumeBalance.MAX_BOOST_LIMIT)
                        refreshAssignmentsLocked()
                    }
                }
            }
        }
    }

    fun registerProcessor(player: ExoPlayer, target: GainTarget) {
        synchronized(lock) { processors[player] = target }
    }

    fun unregisterProcessor(player: ExoPlayer) {
        synchronized(lock) { processors.remove(player) }
    }

    /** Read-ahead only: never commits a current-song key or writes any player volume. */
    fun prepareFor(song: Song, source: SongSourceIdentity?) {
        val bound = SongKeys.bindSource(song, source)
        if (bound == null) {
            AppLog.d(TAG, "prepareFor: bindSource failed for ${song.title}")
            return
        }
        val headerSource = headerSource
        if (headerSource == null) {
            AppLog.d(TAG, "prepareFor: headerSource not bound for ${song.title}")
            return
        }
        val key = runCatching { SongKeys.stableKey(song, bound) }.getOrNull() ?: run {
            AppLog.d(TAG, "prepareFor: stableKey failed for ${song.title}")
            return
        }
        rememberLocalSource(key, song)
        synchronized(lock) { if (gains.containsKey(key) || !reading.add(key)) return }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    ReplayGainTagReader.read(headerSource, AudioHeaderRequest(song, bound, song.streamUrl.orEmpty(), mimeOf(song.streamUrl)))
                }.getOrElse { if (it is CancellationException) throw it; ReplayGainInfo.NONE }
            }
            synchronized(lock) {
                reading.remove(key)
                gains[key] = result
                // Only the key already committed to a player may be refreshed. Preparing the
                // next song still cannot alter the current player's key or gain.
                assignments.forEach { (p, a) ->
                    if (a.songKey == key) writeLocked(p, a.appVolume, key, a.fadeFactor)
                }
            }
            if (result.source != ReplayGainSource.NONE) {
                prefs?.let {
                    runCatching { it.putReplayGain(key, result) }
                        .onFailure { AppLog.w(TAG, "gain persist failed: ${result.source}") }
                }
            } else if (isAssigned(key)) {
                // L1 finished with no tag: now L2 sampling may be queued (Q4).
                maybeScheduleSampling(key)
            }
        }
    }

    /** Commit only after the media item really becomes current (or is explicitly sought). */
    fun commit(songKey: String, player: ExoPlayer, appVolume: Float) {
        val prevKey: String
        val limitDepth: Float
        synchronized(lock) {
            val old = assignments[player]
            prevKey = old?.songKey.orEmpty()
            val next = Assignment(songKey, (old?.generation ?: 0L) + 1, appVolume.coerceIn(0f, 1f))
            assignments[player] = next
            writeLocked(player, appVolume, songKey, 1f)
            limitDepth = processors[player]?.takeLimitDepthDb() ?: 0f
        }
        if (limitDepth > 0.1f) {
            val rounded = kotlin.math.round(limitDepth * 10f) / 10f
            AppLog.w(TAG, "VolumeBalance: key=$prevKey limiter depth=${rounded}dB")
        }
        maybeScheduleSampling(songKey)
    }

    fun writeVolume(player: ExoPlayer, appVolume: Float, songKey: String? = null, fadeFactor: Float = 1f) {
        synchronized(lock) {
            val assigned = assignments[player]
            if (songKey == null) {
                // Non-fade call (appVolume change): only update appVolume, never reset an active fade.
                if (assigned != null) assignments[player] = assigned.copy(appVolume = appVolume.coerceIn(0f, 1f))
            } else if (assigned != null && assigned.songKey == songKey) {
                // Fade call: remember the current fade factor for late-measurement recalculation.
                assignments[player] = assigned.copy(appVolume = appVolume.coerceIn(0f, 1f), fadeFactor = fadeFactor)
            }
            val key = songKey ?: assigned?.songKey.orEmpty()
            writeLocked(player, appVolume, key, fadeFactor)
        }
    }

    fun detach() {
        synchronized(lock) {
            assignments.clear()
            processors.clear()
        }
    }

    fun release() {
        scope.cancel()
        detach()
        synchronized(lock) {
            gains.clear()
            reading.clear()
            loudness.clear()
            sampling.clear()
            transientFailures.clear()
            transientFailureAt.clear()
            decisionLogged.clear()
            localSources.clear()
        }
    }

    private fun writeLocked(player: ExoPlayer, appVolume: Float, songKey: String, fadeFactor: Float) {
        val raw = appVolume * fadeFactor
        player.volume = raw.coerceIn(0f, 1f)
        processors[player]?.setTargetGain(balanceLinearLocked(songKey))
        processors[player]?.setLimiterEnabled(balanceEnabled)
        logTagDecisionLocked(songKey)
    }

    private fun balanceLinearLocked(songKey: String): Float {
        if (!balanceEnabled || songKey.isEmpty()) return 1f
        val lufs = tagLufsLocked(songKey) ?: measuredLufsLocked(songKey) ?: return 1f
        return VolumeBalance.linearFor(lufs, targetLufs, maxBoostDb)
    }

    private fun tagLufsLocked(key: String): Float? {
        val info = gains[key] ?: return null
        if (info.source == ReplayGainSource.NONE) return null
        return VolumeBalance.trackLufsFromReplayGainDb(info.dB)
    }

    private fun measuredLufsLocked(key: String): Float? {
        val e = loudness[key] ?: return null
        if (e.failed || e.algoVer != LoudnessAnalyzer.ALGO_VER || !e.lufs.isFinite()) return null
        return e.lufs
    }

    /** Per-song L1 decision log (only logs, no IO). Called under [lock]. */
    private fun logTagDecisionLocked(songKey: String) {
        if (!balanceEnabled || songKey.isEmpty()) return
        val info = gains[songKey] ?: return
        if (info.source == ReplayGainSource.NONE) return
        if (decisionLogged.size > 512) decisionLogged.clear()
        if (!decisionLogged.add(songKey)) return
        val lufs = VolumeBalance.trackLufsFromReplayGainDb(info.dB) ?: return
        val gainDb = VolumeBalance.balanceGainDb(lufs, targetLufs, maxBoostDb)
        AppLog.i(TAG, "VolumeBalance: key=$songKey lufs=$lufs src=TAG → gain=${gainDb}dB (target=$targetLufs LUFS)")
    }

    private fun rememberLocalSource(key: String, song: Song) {
        if (key.isEmpty()) return
        // v2.40.7 修订（所有者 2026-12-26 裁决）：网络/NAS HTTP 流也纳入 L2 抽样范围——
        // 「读不到标签就在播放时取数据计算」对网络曲同样适用；抽样走 MediaExtractor 网络 URL 重载。
        // 源选择口径见 [samplingSourceFor]：streamUrl 优先；网络曲的 path 是来源平台虚拟路径，
        // 不是本机可读文件，不能当抽样源（否则 MediaExtractor 报 Failed to instantiate extractor）。
        val src = samplingSourceFor(song) ?: return
        synchronized(lock) { localSources[key] = src }
    }

    private fun isAssigned(key: String): Boolean = synchronized(lock) {
        assignments.values.any { it.songKey == key }
    }

    /** Rewrites every assigned player with the current balance settings. Called under [lock]. */
    private fun refreshAssignmentsLocked() {
        assignments.forEach { (p, a) -> writeLocked(p, a.appVolume, a.songKey, a.fadeFactor) }
    }

    /**
     * Q4 on-play sampling entry point. Order of guards = priority:
     * OFF → L1 tag → L1 read in flight (wait for prepareFor) → cache hit (same algoVer, incl.
     * FAILED) → no local readable source → already queued.
     */
    private fun maybeScheduleSampling(key: String) {
        if (key.isEmpty()) return
        val src = synchronized(lock) {
            if (!balanceEnabled) {
                AppLog.d(TAG, "sampling skipped: balance OFF (key=$key)")
                return
            }
            if (prefs == null || appContext == null) {
                AppLog.d(TAG, "sampling skipped: prefs/ctx null (key=$key)")
                return
            }
            if (tagLufsLocked(key) != null) {
                AppLog.d(TAG, "sampling skipped: L1 tag hit (key=$key)")
                return
            }
            if (reading.contains(key)) {
                AppLog.d(TAG, "sampling skipped: L1 read in flight (key=$key)")
                return
            }
            val e = loudness[key]
            if (e != null && e.algoVer == LoudnessAnalyzer.ALGO_VER) {
                AppLog.d(TAG, "sampling skipped: cache hit (key=$key, failed=${e.failed})")
                return
            }
            val lastFail = transientFailureAt[key]
            if (lastFail != null && SystemClock.uptimeMillis() - lastFail < TRANSIENT_RETRY_COOLDOWN_MS) {
                AppLog.d(TAG, "sampling skipped: retry cooldown (key=$key)")
                return
            }
            val path = localSources[key] ?: run {
                AppLog.d(TAG, "sampling skipped: no readable source (key=$key)")
                return
            }
            if (!sampling.add(key)) {
                AppLog.d(TAG, "sampling skipped: already queued (key=$key)")
                return
            }
            path
        }
        val ctx = appContext ?: run {
            synchronized(lock) { sampling.remove(key) }
            return
        }
        scope.launch {
            try {
                val t0 = SystemClock.uptimeMillis()
                val r = try {
                    withContext(samplingDispatcher) {
                        runCatching { LoudnessAnalyzer.measure(ctx, src) }
                            .getOrElse {
                                if (it is CancellationException) throw it
                                LoudnessAnalyzer.Result.Failed(
                                    transient = true,
                                    reason = "outer: ${it.javaClass.simpleName}: ${it.message?.take(80)}",
                                )
                            }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                }
                var applied = false
                var logLine = ""
                when (r) {
                    is LoudnessAnalyzer.Result.Measured -> {
                        val entry = LoudnessEntry(
                            r.lufs, r.peakDb, LoudnessAnalyzer.ALGO_VER,
                            System.currentTimeMillis()
                        )
                        synchronized(lock) {
                            loudness[key] = entry
                            transientFailures.remove(key)
                            transientFailureAt.remove(key)
                            assignments.forEach { (p, a) ->
                                if (a.songKey == key) {
                                    writeLocked(p, a.appVolume, key, a.fadeFactor)
                                    applied = true
                                }
                            }
                            val gainDb = VolumeBalance.balanceGainDb(r.lufs, targetLufs, maxBoostDb)
                            val partialTag = if (r.partial) " partial=true analyzedMs=${r.analyzedMs}" else ""
                            logLine = "VolumeBalance: key=$key measured ${SystemClock.uptimeMillis() - t0}ms " +
                                "lufs=${r.lufs} → gain=${gainDb}dB (target=$targetLufs) applied=$applied$partialTag"
                        }
                        putLoudnessCatching(key, entry)
                        AppLog.i(TAG, logLine)
                    }
                    is LoudnessAnalyzer.Result.Failed -> {
                        val n = synchronized(lock) {
                            if (r.transient) {
                                val c = (transientFailures[key] ?: 0) + 1
                                transientFailures[key] = c
                                transientFailureAt[key] = SystemClock.uptimeMillis()
                                if (transientFailures.size > 512) transientFailures.clear()
                                c
                            } else TRANSIENT_FAILS_BEFORE_MARK
                        }
                        if (r.transient) {
                            AppLog.d(TAG, "sampling transient fail (key=$key, n=$n) reason=${r.reason}")
                        }
                        if (!r.transient || n >= TRANSIENT_FAILS_BEFORE_MARK) {
                            val mark = LoudnessEntry(
                                algoVer = LoudnessAnalyzer.ALGO_VER,
                                addedAt = System.currentTimeMillis(),
                                failed = true,
                            )
                            synchronized(lock) {
                                loudness[key] = mark
                                transientFailures.remove(key)
                                transientFailureAt.remove(key)
                            }
                            putLoudnessCatching(key, mark)
                            AppLog.w(
                                TAG,
                                "VolumeBalance: key=$key unmeasurable" +
                                    (if (r.transient) " ($n attempts)" else "") +
                                    " reason=${r.reason} → 原声"
                            )
                        }
                    }
                }
            } finally {
                synchronized(lock) { sampling.remove(key) }
            }
        }
    }

    private suspend fun putLoudnessCatching(key: String, entry: LoudnessEntry) {
        try {
            prefs?.putLoudness(key, entry)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            AppLog.w(TAG, "loudness persist failed: $key")
        }
    }

    companion object {
        private const val TAG = "ReplayGain"
        private const val TRANSIENT_FAILS_BEFORE_MARK = 3
        private const val TRANSIENT_RETRY_COOLDOWN_MS = 10_000L

        fun replayGainLinear(db: Float): Float {
            if (!db.isFinite() || db !in -24f..24f) return 1f
            if (db > 0f) return 1f
            return Math.pow(10.0, db / 20.0).toFloat()
        }

        fun volume(appVolume: Float, linearGain: Float, fadeFactor: Float): Float =
            (appVolume * linearGain * fadeFactor).coerceIn(0f, 1f)

        private fun mimeOf(url: String?): String? =
            url?.substringBefore('?')?.substringAfterLast('.')?.lowercase()
    }
}

/**
 * L2 抽样源选择（纯函数）：
 * - `streamUrl`（播放时解析出的真实地址）优先：http(s) / file / content / 绝对路径。
 * - 否则回退 `path`，且仅限非网络曲（本地/下载曲：content URI 或真实文件路径）。
 *   网络曲（`isNetworkSong=true`，如百度网盘）的 `path` 只是来源平台虚拟路径（如 `/apps/...`），
 *   不是本机可读文件——优先取它会让 MediaExtractor 打不开文件（Failed to instantiate extractor）。
 */
internal fun samplingSourceFor(song: Song): String? {
    val url = song.streamUrl?.takeIf { it.isNotBlank() }
    if (url != null && isReadableSamplingSource(url)) return url
    val path = song.path?.takeIf { it.isNotBlank() }
    if (path != null && !song.isNetworkSong && isReadableSamplingSource(path)) return path
    return null
}

private fun isReadableSamplingSource(source: String): Boolean =
    source.startsWith("http://") || source.startsWith("https://") ||
        source.startsWith("content://") || source.startsWith("file://") ||
        source.startsWith("/")
