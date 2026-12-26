package com.nasmusic.tv.data.model

/**
 * 响度缓存条目（L2 实测；Gson 序列化为 DataStore JSON map 的值）。
 * - lufs / peakDb：集成响度（LUFS）与样本峰值（dBFS）。
 * - algoVer：`LoudnessAnalyzer.ALGO_VER`；不一致 ⇒ 视为失效（重测并覆盖）。
 * - addedAt：写入毫秒时间戳，**FIFO 淘汰**按它取最旧（重播不刷新，非 LRU）。
 * - failed = true：NEG 标记（连续 3 次临时失败后写入）——该曲不再抽样、保持原声。
 */
data class LoudnessEntry(
    val lufs: Float = 0f,
    val peakDb: Float? = null,
    val algoVer: Int = 0,
    val addedAt: Long = 0L,
    val failed: Boolean = false,
)

/**
 * 响度分析缓存概况（缓存管理页 卡⑥ 只读统计；v1.9 / Q9）。
 * bytes = 该键 JSON 字符串的 UTF-8 字节数（≈0.1 KB/首，`songKey` 长度决定）—— 只作「约」显示；
 * 不并入缓存页顶部「总占用」（那份来自 CacheInventory 文件扫描；响度 map 已含在 datastore「设置存储」项内，避免双计）。
 */
data class LoudnessCacheStats(
    val count: Int = 0,
    val bytes: Long = 0L,
)
