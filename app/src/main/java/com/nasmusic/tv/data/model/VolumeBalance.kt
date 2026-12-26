package com.nasmusic.tv.data.model

import kotlin.math.pow

/**
 * 音量平衡（目标响度归一）纯函数口径 —— 不碰 Android / DataStore。
 * 所有非有限 / 越界输入一律回落中性值（0 dB / 1.0），不猜。
 */
object VolumeBalance {
    const val TARGET_MIN_LUFS = -23
    const val TARGET_MAX_LUFS = -12
    const val TARGET_DEFAULT_LUFS = -16
    const val STEP_LUFS = 1
    const val MAX_CUT_DB = 24f
    const val MAX_BOOST_DB = 24f
    const val MAX_BOOST_LIMIT = 24          // volume_balance_max_boost_db 的合法上限（Int）
    /** ReplayGain 参考口径：REPLAYGAIN_*_GAIN 的语义 = 把该曲调到 -18 dBFS 参考（R128 已 +5 dB 对齐）。 */
    const val RG_REF_LUFS = -18f
    /** 末端前视限幅器 ceiling（dBFS）。 */
    const val CEIL_DB = -1f
    /** 预设档位（设置页芯片，此顺序即展示顺序）。 */
    val PRESETS: List<Int> = listOf(-23, -18, -16, -14, -12)

    fun clampTarget(lufs: Int): Int = lufs.coerceIn(TARGET_MIN_LUFS, TARGET_MAX_LUFS)

    /** 派生副显示 / 旧口径换算：pct = (lufs + 24) / 15 × 100（-18 ⇔ 40%、-16 ≈ 53.33%）。
     *  v1.15：**有 UI 调用方** —— 设置页拉杆行右侧的「≈ 53%」小字（§12.7.4 / §12.7.5）。 */
    fun pctFromLufs(lufs: Int): Float = (clampTarget(lufs) + 24) * 100f / 15f

    /** 旧百分比口径 → LUFS（lufs = -24 + 15 × pct / 100）。
     *  ⚠️ **防御性 helper，当前无实际调用方**：旧 `volume_balance_target_pct` 键从未发布（Q2 起即改 LUFS 档），
     *  §12.3.5 的迁移走 `RG_REF_LUFS.toInt()` 直写 -18、不经本函数。保留仅为口径完整，勿误读为迁移必用；
     *  若确认无外部依赖可删，删后不影响任何生产路径。 */
    fun lufsFromLegacyPct(pct: Int): Int =
        clampTarget((-24.0 + 15.0 * pct.coerceIn(0, 100) / 100.0).toInt())

    /** 标签 dB → 曲目响度：trackLufs = RG_REF_LUFS − gainDb；非有限 → null。 */
    fun trackLufsFromReplayGainDb(gainDb: Float): Float? =
        if (!gainDb.isFinite()) null else RG_REF_LUFS - gainDb

    /** 目标增益 = target − track；夹在 [−24, min(24, maxBoost)]。**不按峰值截断**（Q3）。 */
    fun balanceGainDb(trackLufs: Float, targetLufs: Int, maxBoostDb: Int = MAX_BOOST_LIMIT): Float {
        if (!trackLufs.isFinite()) return 0f
        val db = clampTarget(targetLufs).toFloat() - trackLufs
        if (!db.isFinite()) return 0f
        val boost = maxBoostDb.coerceIn(0, MAX_BOOST_LIMIT).toFloat()
        return db.coerceIn(-MAX_CUT_DB, minOf(MAX_BOOST_DB, boost))
    }

    /** dB → 线性倍数；非有限或超出 ±24 → 1.0。 */
    fun linearFromDb(db: Float): Float =
        if (!db.isFinite() || db !in -MAX_CUT_DB..MAX_BOOST_DB) 1f else 10.0.pow(db / 20.0).toFloat()

    /** 限幅深度预估（只有 L2 实测曲有峰值）：max(0, peakDb + gainDb − CEIL_DB)。 */
    fun estLimitDb(peakDb: Float?, gainDb: Float): Float {
        if (peakDb == null || !peakDb.isFinite() || !gainDb.isFinite()) return 0f
        return maxOf(0f, peakDb + gainDb - CEIL_DB)
    }

    /** 缺响度数据（未测得 / 标签 NONE）→ 原声 1.0。 */
    fun linearFor(trackLufs: Float?, targetLufs: Int, maxBoostDb: Int = MAX_BOOST_LIMIT): Float =
        if (trackLufs == null) 1f else linearFromDb(balanceGainDb(trackLufs, targetLufs, maxBoostDb))
}
