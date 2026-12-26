package com.nasmusic.tv.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nasmusic.tv.R
import com.nasmusic.tv.data.cache.CacheEntry
import com.nasmusic.tv.data.cache.CacheGroup
import com.nasmusic.tv.data.cache.CacheInventory
import com.nasmusic.tv.data.cache.CacheLimitKind
import com.nasmusic.tv.data.cache.CacheLimits
import com.nasmusic.tv.data.cache.CacheLimitsSnapshot
import com.nasmusic.tv.data.cache.CacheSize
import com.nasmusic.tv.data.model.AppSettings
import com.nasmusic.tv.data.model.LoudnessCacheStats
import com.nasmusic.tv.data.model.OfflinePolicy
import com.nasmusic.tv.ui.theme.FlatShape
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.NasMusicColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import com.nasmusic.tv.ui.theme.FlatSpace

/** 缓存分区状态 */
data class CacheSettingsState(
    val settings: AppSettings,
    /**
     * 剩余空间（`StorageGuard.availableBytes` 的当前值）。
     * ⛔ 不要在分区里另起一个 `StatFs` —— 那会与下载队列看到的"可用空间"出现两个数。
     */
    val availableBytes: Long = 0L,
    val cacheLimits: CacheLimitsSnapshot = CacheLimits.current(),
    val offlinePolicy: OfflinePolicy = OfflinePolicy.OFF,
    /** NAS 缓存概况（syncedAt=0 = 无缓存；重建入口在「音乐来源」页，本页只读 + 清除） */
    val nasCacheInfo: com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheInfo =
        com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheInfo(0L, 0, 0),
    /** 百度网盘索引已扫描数量（卡⑤ 只读状态；重建入口在「音乐来源」页卡③） */
    val baiduIndexScanned: Int = 0,
    /** 百度网盘索引扫描进行中（扫描期间禁用卡⑤「清除索引缓存」，防清除被重建覆盖回写） */
    val baiduIndexScanning: Boolean = false,
    /** NAS 曲库缓存重建状态（Running 期间禁用卡④「清除缓存」，语义与来源页卡① 一致） */
    val nasCacheRebuild: com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheRebuildState =
        com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheRebuildState.Idle,
)

/** 缓存分区动作 */
data class CacheSettingsActions(
    val onToggleCacheLyrics: (Boolean) -> Unit,
    val onToggleCacheCover: (Boolean) -> Unit,
    val onClearLyricsCache: (() -> Unit)?,
    val onClearCoverCache: (() -> Unit)?,
    val onClearMvCache: (() -> Unit)?,
    /** T8b：伴奏/人声副本 + 分离临时残留（取代旧「清除全部缓存」，范围与返回值都已扩容） */
    val onClearSeparationArtifacts: (() -> Unit)? = null,
    /** T8b：`filesDir/cover_url_cache.json` */
    val onClearCoverUrlCache: (() -> Unit)? = null,
    /** T8b：`cacheDir/cover_cache_*` + `cacheDir/album_covers/` */
    val onClearExtractedCoverCache: (() -> Unit)? = null,
    /** 返回 false 表示非法输入未落盘；调用方负责保持弹窗并显示范围错误。 */
    val onSetCacheLimit: (suspend (CacheLimitKind, Int) -> Boolean)? = null,
    val onSetOfflinePolicy: ((OfflinePolicy) -> Unit)? = null,
    /** v2.39.45：NAS 曲库缓存「清除」（只清表，不动内存库存流；重建入口在来源页） */
    val onClearNasCache: () -> Unit = {},
    /** v2.39.45：百度网盘索引缓存「清除」（删索引文件 + 失效内存缓存） */
    val onClearBaiduIndexCache: () -> Unit = {},
    /** v2.40.7 / Q9：清除响度分析缓存（卡⑥；只删 L2 实测 map，不动 L1 标签 map） */
    val onClearLoudnessCache: () -> Unit = {},
)

/** 数量输入的纯校验：非整数/越界均失败，绝不 clamp 后悄悄保存。 */
internal fun parseCacheLimitInput(kind: CacheLimitKind, text: String): Result<Int> {
    val value = text.trim().toIntOrNull()
        ?: return Result.failure(IllegalArgumentException("not an integer"))
    val range = CacheLimits.RANGES.getValue(kind)
    return if (value in range) Result.success(value)
    else Result.failure(IllegalArgumentException("$value not in $range"))
}

/**
 * 响度分析缓存概况（卡⑥；v2.40.7 / Q9）。直采 RoadmapPreferences 的 stats Flow：
 * ⛔ 不在 SettingsBranch 里 collectAsState（主函数体逼近 64KB 线，§12.7.5 同因），也不为统计加 VM StateFlow。
 */
@Composable
private fun rememberLoudnessCacheStats(): LoudnessCacheStats {
    val app = LocalContext.current.applicationContext as? com.nasmusic.tv.NasMusicApp
    val flow = remember(app) {
        app?.roadmapPreferences?.volumeBalanceLoudnessStatsFlow() ?: flowOf(LoudnessCacheStats())
    }
    return flow.collectAsState(initial = LoudnessCacheStats()).value
}

/**
 * 缓存分区（六卡：缓存策略 / 占用与存储 / 缓存清理 / NAS 曲库缓存 / 百度网盘索引 / 响度分析缓存）。
 *
 * T8 只把原 CACHE 分支包成两张卡（形态变更）；T8b 在这里补**内容**：占用一览从
 * 「`cacheDir` 一个数字」扩成「剩余空间 + 5 组 + 19 条落盘位置」，清理按钮从 4 个补到 6 个，
 * 并且**统计口径与清除口径同源**（都走 [CacheInventory]），所以点完按钮数字一定会回落。
 *
 * ⚠️ 两条硬约束（方案 §1.14 结论 1 / 审查 #13）：
 * ① 快照只在一个 IO 协程里算一次（`LaunchedEffect(refreshKey)`），⛔ 不在 Composable 里 walk；
 * ② 数字一律来自 `CacheInventory.snapshot()` + `groupTotal()`，⛔ UI 侧不自己求和。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun CacheSettingsSection(
    state: CacheSettingsState,
    actions: CacheSettingsActions
) {
    val context = LocalContext.current
    val loudnessStats = rememberLoudnessCacheStats()
    // 占用快照：进分区算一次；任一清理按钮点过（refreshKey++）后重算。
    var snapshot by remember { mutableStateOf<Map<CacheEntry, CacheSize>>(emptyMap()) }
    // 2026-09-26 审查补修（#11 Low）：分区内清理缓存后数字不刷新。加 refreshKey 触发
    // 重算——每个清理按钮点击后 ++，LaunchedEffect(refreshKey) 重新执行。
    var refreshKey by remember { mutableStateOf(0) }
    // L26：19 条登记项的分组是**编译期常量关系**，与运行时无关。
    // 原实现在组合期对 5 个 group 各跑一次 `CacheInventory.entries.filter { ... }`
    //（5 × 19 = 95 次比较，每次重组都重来，且每次 filter 还新建一个 List）。
    // remember 一次分组结果即可。
    val entriesByGroup = remember { CacheInventory.entries.groupBy { it.group } }
    LaunchedEffect(refreshKey) {
        // 清理动作是 fire-and-forget 异步（MainViewModel 里 viewModelScope.launch），
        // 重算前留 300ms 让其落盘，否则可能量到删除中途的尺寸。
        if (refreshKey > 0) delay(300)
        // 单次 IO 协程算完 19 条（内部已 withContext(IO)），UI 只在结果回来时重组一次。
        snapshot = CacheInventory.snapshot(context)
    }
    Column {
        SectionTitle(stringResource(R.string.settings_cache))
        // v1.12：缓存页顶部 4 个统计卡（总占用 / 封面 / 歌词 / 剩余；无数据显示 —）
        val hasSnapshot = snapshot.isNotEmpty()
        val totalBytes = snapshot.values.sumOf { it.bytes }
        val coverBytes = CacheInventory.entries
            .filter { it.dir.contains("cover") || it.dir == "image_cache" || it.clearVia == "clearCoverCache" }
            .sumOf { snapshot[it]?.bytes ?: 0L }
        val lyricsBytes = CacheInventory.entries
            .filter { it.dir.contains("lyric") || it.clearVia == "clearLyricsCache" }
            .sumOf { snapshot[it]?.bytes ?: 0L }
        val dash = "—"
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = FlatSpace.s3),
            horizontalArrangement = Arrangement.spacedBy(FlatSpace.s2),
        ) {
            CacheStatCard(
                label = stringResource(R.string.settings_cache_stat_total),
                value = if (hasSnapshot) formatBytes(totalBytes) else dash,
                modifier = Modifier.weight(1f),
            )
            CacheStatCard(
                label = stringResource(R.string.settings_cache_stat_cover),
                value = if (hasSnapshot) formatBytes(coverBytes) else dash,
                modifier = Modifier.weight(1f),
            )
            CacheStatCard(
                label = stringResource(R.string.settings_cache_stat_lyrics),
                value = if (hasSnapshot) formatBytes(lyricsBytes) else dash,
                modifier = Modifier.weight(1f),
            )
            CacheStatCard(
                label = stringResource(R.string.settings_cache_stat_free),
                value = if (state.availableBytes > 0L) formatBytes(state.availableBytes) else dash,
                modifier = Modifier.weight(1f),
            )
        }
        // 卡① 缓存策略（原歌词 tab 的歌词/封面缓存开关）
        SettingsGroupCard(title = stringResource(R.string.settings_group_cache_policy)) {
            SettingSwitch(label = stringResource(R.string.settings_cache_lyrics), description = stringResource(R.string.settings_cache_lyrics_desc), checked = state.settings.cacheLyrics, onClick = { actions.onToggleCacheLyrics(!state.settings.cacheLyrics) })
            SettingSwitch(label = stringResource(R.string.settings_cache_cover), description = stringResource(R.string.settings_cache_cover_desc), checked = state.settings.cacheCover, onClick = { actions.onToggleCacheCover(!state.settings.cacheCover) })
            if (actions.onSetCacheLimit != null) {
                SettingsHint(stringResource(R.string.settings_group_cache_limits))
                CacheLimitInputRow(CacheLimitKind.LYRICS_ENTRIES, state.cacheLimits.lyricsMaxEntries, actions.onSetCacheLimit)
                CacheLimitInputRow(CacheLimitKind.COVER_URL_ENTRIES, state.cacheLimits.coverUrlMaxEntries, actions.onSetCacheLimit)
                CacheLimitInputRow(CacheLimitKind.PLAY_URL_ENTRIES, state.cacheLimits.playUrlMaxEntries, actions.onSetCacheLimit)
            }
            if (actions.onSetOfflinePolicy != null) {
                SettingSwitch(
                    label = stringResource(R.string.settings_search_offline_only),
                    description = stringResource(R.string.settings_search_offline_only_desc),
                    checked = state.offlinePolicy == OfflinePolicy.LOCAL_ONLY,
                    onClick = {
                        actions.onSetOfflinePolicy?.invoke(
                            if (state.offlinePolicy == OfflinePolicy.LOCAL_ONLY) OfflinePolicy.OFF else OfflinePolicy.LOCAL_ONLY
                        )
                    }
                )
            }
        }
        // 卡② 占用与存储（只读：剩余空间 + 5 组 + 19 条）
        SettingsGroupCard(
            title = stringResource(R.string.settings_group_cache_occupancy),
            description = stringResource(R.string.settings_cache_dir_size)
        ) {
            SettingsInfoRow(
                label = stringResource(R.string.settings_cache_free_space),
                value = formatBytes(state.availableBytes)
            )
            CacheInventory.groups.forEach { group ->
                SettingsInfoRow(
                    label = stringResource(cacheGroupLabel(group)),
                    value = CacheInventory.groupTotal(snapshot, group).toString()
                )
                entriesByGroup[group].orEmpty().forEach { entry ->
                    SettingsInfoRow(
                        label = stringResource(entry.labelRes),
                        // 「≥」前缀由 CacheSize.toString() 给（扫描上限的唯一可见证据，⛔ 不要在 UI 侧剥掉）
                        value = (snapshot[entry] ?: CacheSize(0L, false)).toString(),
                        description = entry.descRes?.let { stringResource(it) },
                        indent = true
                    )
                }
            }
        }
        // 卡③ 缓存清理（6 个入口）
        SettingsGroupCard(title = stringResource(R.string.settings_group_cache_clear)) {
            if (actions.onClearLyricsCache != null) {
                SettingActionButton(
                    label = stringResource(R.string.settings_clear_lyrics_cache),
                    description = stringResource(R.string.settings_clear_lyrics_cache_desc),
                    onClick = {
                        actions.onClearLyricsCache?.invoke()
                        refreshKey++
                    }
                )
            }
            SettingsHint(stringResource(R.string.settings_cache_cover_group_hint))
            if (actions.onClearCoverCache != null) {
                SettingActionButton(
                    label = stringResource(R.string.settings_clear_cover_cache),
                    description = stringResource(R.string.settings_clear_coil_cache),
                    onClick = {
                        actions.onClearCoverCache?.invoke()
                        refreshKey++
                    }
                )
            }
            if (actions.onClearExtractedCoverCache != null) {
                SettingActionButton(
                    label = stringResource(R.string.settings_clear_extracted_cover),
                    description = stringResource(R.string.settings_clear_extracted_cover_desc),
                    onClick = {
                        actions.onClearExtractedCoverCache?.invoke()
                        refreshKey++
                    }
                )
            }
            if (actions.onClearCoverUrlCache != null) {
                SettingActionButton(
                    label = stringResource(R.string.settings_clear_cover_url),
                    description = stringResource(R.string.settings_clear_cover_url_desc),
                    onClick = {
                        actions.onClearCoverUrlCache?.invoke()
                        refreshKey++
                    }
                )
            }
            if (actions.onClearSeparationArtifacts != null) {
                // §4.7-③ S6：这是缓存页代价最大的一颗 —— 删掉的是分离算出来的伴奏，
                // 重建要走一遍完整分离（HQ 档在电视上以分钟计），故取 Warning 色。
                SettingActionButton(
                    label = stringResource(R.string.settings_clear_separation_cache),
                    description = stringResource(R.string.settings_clear_separation_cache_desc),
                    onClick = {
                        actions.onClearSeparationArtifacts?.invoke()
                        refreshKey++
                    },
                    danger = true,
                )
            }
            if (actions.onClearMvCache != null) {
                SettingActionButton(
                    label = stringResource(R.string.settings_clear_mv_cache),
                    description = stringResource(R.string.settings_clear_mv_cache_desc),
                    onClick = {
                        actions.onClearMvCache?.invoke()
                        refreshKey++
                    }
                )
            }
        }
        // 卡④ NAS 曲库缓存（v2.39.45 定稿：重建入口在「音乐来源」页卡① 底部，
        // 本页只留只读概况 + 清除 —— 与来源页去重）
        SettingsGroupCard(
            title = stringResource(R.string.settings_nas_cache_group),
            description = stringResource(R.string.settings_nas_cache_group_desc),
        ) {
            val info = state.nasCacheInfo
            val cacheTimeText = if (info.syncedAt > 0) {
                java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                    .format(java.util.Date(info.syncedAt))
            } else ""
            val summary = if (info.syncedAt > 0) {
                stringResource(
                    R.string.settings_nas_cache_info, info.songCount, info.albumCount, cacheTimeText
                )
            } else {
                stringResource(R.string.settings_nas_cache_empty_desc)
            }
            Text(summary, color = NasMusicColors.TextSecondary, fontSize = FontSize.small())
            Spacer(modifier = Modifier.height(8.dp))
            SettingActionButton(
                label = stringResource(R.string.settings_nas_cache_clear),
                description = stringResource(R.string.settings_nas_cache_clear_desc),
                onClick = actions.onClearNasCache,
                // 重建进行中禁用（语义与来源页卡① 的重建按钮一致；Running 时清除会被重建覆盖）
                enabled = state.nasCacheRebuild !is com.nasmusic.tv.ui.viewmodel.MainViewModel.NasCacheRebuildState.Running,
                danger = true,
            )
        }
        // 卡⑤ 百度网盘索引缓存（v2.39.45 定稿：重建入口与 APIC 进度留在「音乐来源」页
        // 卡③；本页只留索引状态 + 清除索引缓存）
        SettingsGroupCard(
            title = stringResource(R.string.settings_baidu_index_group),
            description = stringResource(R.string.settings_netdisk_index_desc, state.baiduIndexScanned),
        ) {
            Text(
                text = stringResource(R.string.settings_netdisk_index_desc, state.baiduIndexScanned),
                color = NasMusicColors.TextSecondary,
                fontSize = FontSize.body(),
                modifier = Modifier.padding(start = FlatSpace.s1, bottom = FlatSpace.s2)
            )
            SettingActionButton(
                label = stringResource(R.string.settings_baidu_index_clear),
                description = stringResource(R.string.settings_baidu_index_clear_desc),
                onClick = actions.onClearBaiduIndexCache,
                // 扫描进行中禁用（VM 侧另有幂等守卫；扫描中清索引会被进度回写复活）
                enabled = !state.baiduIndexScanning,
                danger = true,
            )
        }
        // 卡⑥ 响度分析缓存（v2.40.7 / Q9：音量平衡的统计与清除统一放本页，不放音量平衡设置区）
        SettingsGroupCard(
            title = stringResource(R.string.settings_loudness_cache_group),
            description = stringResource(R.string.settings_loudness_cache_group_desc),
        ) {
            Text(
                text = if (loudnessStats.count > 0) {
                    stringResource(R.string.settings_loudness_cache_info, loudnessStats.count, formatBytes(loudnessStats.bytes))
                } else {
                    stringResource(R.string.settings_loudness_cache_empty)
                },
                color = NasMusicColors.TextSecondary,
                fontSize = FontSize.small(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            SettingActionButton(
                label = stringResource(R.string.settings_loudness_cache_clear),
                description = stringResource(R.string.settings_loudness_cache_clear_desc),
                // 🔴 `enabled = false` 只置灰视觉，FocusableSurface 仍可聚焦、遥控器 OK 仍会触发 onClick
                //     （`SettingActionButton` KDoc 明示「onClick 里必须判一次」）⇒ 必须自判，
                //     否则空缓存按 OK 会弹「已清除」toast 骗用户。
                onClick = { if (loudnessStats.count > 0) actions.onClearLoudnessCache() },
                enabled = loudnessStats.count > 0,
            )
        }
    }
}

/** 分组名 → string 资源（5 组固定，`when` 穷尽保证新增分组不会漏文案） */
private fun cacheGroupLabel(group: CacheGroup): Int = when (group) {
    CacheGroup.APP_CACHE -> R.string.settings_cache_group_app_cache
    CacheGroup.PERSISTENT -> R.string.settings_cache_group_persistent
    CacheGroup.INDEX_DB -> R.string.settings_cache_group_index_db
    CacheGroup.MEDIA_MODEL -> R.string.settings_cache_group_media_model
    CacheGroup.APP_DATA -> R.string.settings_cache_group_app_data
}


/** 缓存统计卡（容器：surface1 + 1px hairline + FlatShape.md）。 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CacheStatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(NasMusicColors.Surface, FlatShape.md)
            .border(1.dp, NasMusicColors.Hairline, FlatShape.md)
            .padding(FlatSpace.s3),
    ) {
        Text(text = label, color = NasMusicColors.TextSecondary, fontSize = FontSize.caption())
        Text(text = value, color = NasMusicColors.TextPrimary, fontSize = FontSize.subtitle())
    }
}
