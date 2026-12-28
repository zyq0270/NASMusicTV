package com.nasmusic.tv.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.abs

enum class LyricsPageKind { IMMERSIVE, KARAOKE, PHOTO }

enum class LyricRole { CURRENT, NORMAL, DIM, PLAYED, SUNG }

data class LyricColors(
    val current: Color,
    val normal: Color,
    val dim: Color,
    val played: Color,
    val sung: Color,
)

data class LyricResolution(
    val colors: LyricColors,
    val coverage: Map<LyricRole, Float>,
    val minContrast: Map<LyricRole, Float>,
    val mixedPolarity: Boolean,
    val needsShadow: Boolean,
    val needsScrim: Boolean,
    val scrimColor: Color?,
)

object LyricsConstraints {
    const val COVERAGE = 0.90f
    const val SCRIM_BELOW = 0.70f
    const val CURRENT = 3.5f
    const val NORMAL = 3.0f
    const val DIM = 4.5f
    const val PLAYED = 4.5f
    const val SUNG = 3.0f
    const val PHOTO_WORD_DISTINCT = 3.0f
}

/**
 * 歌词配色解析器（方案二：背景统计 + WCAG 分档覆盖率择优）。
 * 纯函数、无状态；UI 统一走 [resolveWithScrim]。
 */
object LyricsColorResolver {
    private val NEAR = Color(0xFF0F172A)
    private const val COV_EPS = 1e-6f
    private const val THR_EPS = 1e-4f

    private fun mix(a: Color, b: Color, t: Float): Color = Color(
        a.red * (1f - t) + b.red * t,
        a.green * (1f - t) + b.green * t,
        a.blue * (1f - t) + b.blue * t,
        1f,
    )

    private fun opaque(c: Color): Color = Color(c.red, c.green, c.blue, 1f)

    private fun dedup(list: List<Color>): List<Color> = list.distinct()

    private fun thresholdOf(role: LyricRole): Float = when (role) {
        LyricRole.CURRENT -> LyricsConstraints.CURRENT
        LyricRole.NORMAL -> LyricsConstraints.NORMAL
        LyricRole.DIM -> LyricsConstraints.DIM
        LyricRole.PLAYED -> LyricsConstraints.PLAYED
        LyricRole.SUNG -> LyricsConstraints.SUNG
    }

    fun resolve(
        samples: ColorSamples,
        palette: NasPalette,
        page: LyricsPageKind,
        photoAccent: Color = PhotoAccent,
    ): LyricResolution {
        val lums = samples.lumCache
        val lumsByIndex = lums
        val sampleCount = samples.samples.size

        fun scoreWith(color: Color, threshold: Float, s: ColorSamples, sLums: FloatArray): Float {
            val cr = threshold - THR_EPS
            var hit = 0.0
            val candLum = relativeLuminance(color)
            for (i in 0 until s.samples.size) {
                val sl = sLums[i]
                val hi = maxOf(candLum, sl)
                val lo = minOf(candLum, sl)
                val ratio = (hi + 0.05f) / (lo + 0.05f)
                if (ratio >= cr) hit += s.samples[i].weight.toDouble()
            }
            return (hit / s.totalWeight.toDouble()).toFloat()
        }

        fun score(c: Color, threshold: Float): Float = scoreWith(c, threshold, samples, lumsByIndex)
        fun minC(c: Color): Float {
            val candLum = relativeLuminance(c)
            var m = Float.MAX_VALUE
            for (i in 0 until sampleCount) {
                val sl = lumsByIndex[i]
                val hi = maxOf(candLum, sl)
                val lo = minOf(candLum, sl)
                val ratio = (hi + 0.05f) / (lo + 0.05f)
                if (ratio < m) m = ratio
            }
            return m
        }

        val p50Lum = samples.luminancePercentile(0.50f)
        val p50Color = samples.colorAtLuminancePercentile(0.50f)
        fun lum(c: Color) = relativeLuminance(c)
        fun side(c: Color): Boolean = lum(c) >= p50Lum - 1e-6f

        val cur0: Color
        val chainSung: List<Color>
        if (page == LyricsPageKind.PHOTO) {
            cur0 = photoAccent
            chainSung = dedup(
                listOf(
                    photoSungColor(photoAccent),
                    // 近白已唱色与浅色 current（如暖暗背景下的 #F8D9D2）对比度仅 1.25:1，
                    // 逐字推进看不出来；保留原暖橙作中间档，兼顾可读性与色相/亮度差异。
                    photoAccent,
                    mix(photoAccent, Color.Black, 0.35f),
                    mix(photoAccent, Color.Black, 0.65f),
                    Color.White,
                    NEAR,
                    Color.Black,
                )
            )
        } else {
            cur0 = palette.primary
            chainSung = dedup(
                listOf(
                    palette.karaokeHighlight,
                    mix(palette.karaokeHighlight, Color.Black, 0.35f),
                    mix(palette.karaokeHighlight, Color.Black, 0.65f),
                    Color.White,
                    NEAR,
                    Color.Black,
                )
            )
        }
        val chainCurrent = dedup(
            listOf(cur0, mix(cur0, Color.Black, 0.35f), mix(cur0, Color.White, 0.75f), Color.White, NEAR, Color.Black)
        )
        val chainNormal = dedup(listOf(palette.textPrimary, Color.White, NEAR, Color.Black))

        val scoreCache = HashMap<Pair<Color, Float>, Float>()
        fun cachedScore(c: Color, thr: Float): Float = scoreCache.getOrPut(c to thr) { score(c, thr) }

        fun best(chain: List<Color>, thr: Float, exclude: Set<Color>): Color {
            val filtered = chain.filter { it !in exclude }
            val avail = filtered.ifEmpty { chain }
            for (c in avail) {
                if (cachedScore(c, thr) >= LyricsConstraints.COVERAGE - COV_EPS) return c
            }
            var bestC = avail[0]
            var bestS = cachedScore(bestC, thr)
            var bestM = minC(bestC)
            for (c in avail.drop(1)) {
                val s = cachedScore(c, thr)
                val m = minC(c)
                val better = when {
                    s > bestS + 1e-6f -> true
                    abs(s - bestS) <= 1e-6f && m > bestM + 1e-6f -> true
                    else -> false
                }
                if (better) {
                    bestC = c
                    bestS = s
                    bestM = m
                }
            }
            return bestC
        }

        fun okPair(c: Color, s: Color): Boolean =
            s != c &&
                cachedScore(s, LyricsConstraints.SUNG) >= LyricsConstraints.COVERAGE - COV_EPS &&
                (page != LyricsPageKind.PHOTO ||
                    contrastRatio(c, s) >= LyricsConstraints.PHOTO_WORD_DISTINCT - THR_EPS)

        fun sungFallback(current: Color): Color {
            val filtered = chainSung.filter { it != current }
            val cands = filtered.ifEmpty { chainSung }
            for (s in cands) {
                if (cachedScore(s, LyricsConstraints.SUNG) >= LyricsConstraints.COVERAGE - COV_EPS &&
                    (page != LyricsPageKind.PHOTO ||
                        contrastRatio(current, s) >= LyricsConstraints.PHOTO_WORD_DISTINCT - THR_EPS)
                ) {
                    return s
                }
            }
            // 写真档没有同时满足「覆盖率 ≥90%」与「互差 ≥3.0」的配对时，
            // 不能按覆盖率绝对优先挑近白（会与浅色 current 只有 1.2:1，逐字不可辨）：
            // 先在保底可读覆盖率（≥0.60）中尽量拉开 current/sung 差异。
            if (page == LyricsPageKind.PHOTO) {
                val readable = cands.filter { cachedScore(it, LyricsConstraints.SUNG) >= 0.60f }
                if (readable.isNotEmpty()) {
                    return readable.maxWith(
                        compareBy<Color> { contrastRatio(current, it) }
                            .thenBy { cachedScore(it, LyricsConstraints.SUNG) },
                    )
                }
            }
            var pick = cands[0]
            var pickSc = cachedScore(pick, LyricsConstraints.SUNG)
            var pickCr = if (page == LyricsPageKind.PHOTO) contrastRatio(current, pick) else 0f
            for (s in cands.drop(1)) {
                val sc = cachedScore(s, LyricsConstraints.SUNG)
                val cross = if (page == LyricsPageKind.PHOTO) contrastRatio(current, s) else 0f
                val better = sc > pickSc + 1e-6f ||
                    (abs(sc - pickSc) <= 1e-6f && cross > pickCr + 1e-6f)
                if (better) {
                    pick = s
                    pickSc = sc
                    pickCr = cross
                }
            }
            return pick
        }

        val current: Color
        val normal: Color
        val dim: Color
        val sung: Color
        val mixedPolarity: Boolean

        if (page == LyricsPageKind.IMMERSIVE || page == LyricsPageKind.PHOTO) {
            var pair: Pair<Color, Color>? = null
            outer@ for (c in chainCurrent) {
                if (cachedScore(c, LyricsConstraints.CURRENT) < LyricsConstraints.COVERAGE - COV_EPS) continue
                for (s in chainSung) {
                    if (okPair(c, s)) {
                        pair = c to s
                        break@outer
                    }
                }
            }
            if (pair != null) {
                current = pair.first
                sung = pair.second
            } else {
                current = best(chainCurrent, LyricsConstraints.CURRENT, emptySet())
                sung = sungFallback(current)
            }

            var n = best(chainNormal, LyricsConstraints.NORMAL, setOf(current, sung))
            if (side(n) != side(current)) {
                val replacement = chainNormal.firstOrNull {
                    it != current && it != sung &&
                        side(it) == side(current) &&
                        cachedScore(it, LyricsConstraints.NORMAL) >= LyricsConstraints.COVERAGE - COV_EPS
                }
                if (replacement != null) n = replacement
            }
            normal = n

            val chainDim = dedup(
                listOf(
                    palette.textSecondary,
                    mix(normal, p50Color, 0.25f),
                    mix(normal, p50Color, 0.45f),
                    Color.White,
                    NEAR,
                    Color.Black,
                )
            )
            val sameSideDim = chainDim.firstOrNull {
                it != current && it != normal &&
                    side(it) == side(current) &&
                    cachedScore(it, LyricsConstraints.DIM) >= LyricsConstraints.COVERAGE - COV_EPS
            }
            dim = sameSideDim ?: best(chainDim, LyricsConstraints.DIM, setOf(current, normal))
            mixedPolarity = side(current) != side(normal)
        } else {
            // KARAOKE：只消费 normal / sung
            normal = best(chainNormal, LyricsConstraints.NORMAL, emptySet())
            sung = best(chainSung, LyricsConstraints.SUNG, setOf(normal))
            current = best(chainCurrent, LyricsConstraints.CURRENT, setOf(normal, sung))
            val chainDim = dedup(
                listOf(
                    palette.textSecondary,
                    mix(normal, p50Color, 0.25f),
                    mix(normal, p50Color, 0.45f),
                    Color.White,
                    NEAR,
                    Color.Black,
                )
            )
            dim = best(chainDim, LyricsConstraints.DIM, setOf(normal, sung))
            mixedPolarity = false
        }

        val played = dim
        val colors = LyricColors(
            current = opaque(current),
            normal = opaque(normal),
            dim = opaque(dim),
            played = opaque(played),
            sung = opaque(sung),
        )
        val coverage = mapOf(
            LyricRole.CURRENT to score(colors.current, LyricsConstraints.CURRENT),
            LyricRole.NORMAL to score(colors.normal, LyricsConstraints.NORMAL),
            LyricRole.DIM to score(colors.dim, LyricsConstraints.DIM),
            LyricRole.PLAYED to score(colors.played, LyricsConstraints.PLAYED),
            LyricRole.SUNG to score(colors.sung, LyricsConstraints.SUNG),
        )
        val minContrast = mapOf(
            LyricRole.CURRENT to minC(colors.current),
            LyricRole.NORMAL to minC(colors.normal),
            LyricRole.DIM to minC(colors.dim),
            LyricRole.PLAYED to minC(colors.played),
            LyricRole.SUNG to minC(colors.sung),
        )
        val metrics: Set<LyricRole> = if (page == LyricsPageKind.KARAOKE) {
            setOf(LyricRole.NORMAL, LyricRole.SUNG)
        } else {
            setOf(LyricRole.CURRENT, LyricRole.NORMAL, LyricRole.DIM, LyricRole.PLAYED, LyricRole.SUNG)
        }
        val distinctSatisfied: Boolean = when (page) {
            LyricsPageKind.IMMERSIVE ->
                colors.current != colors.normal &&
                    colors.normal != colors.dim &&
                    colors.current != colors.sung &&
                    colors.normal != colors.sung
            LyricsPageKind.PHOTO ->
                colors.current != colors.normal &&
                    colors.normal != colors.dim &&
                    colors.current != colors.sung &&
                    colors.normal != colors.sung &&
                    contrastRatio(colors.current, colors.sung) >=
                    LyricsConstraints.PHOTO_WORD_DISTINCT - THR_EPS
            LyricsPageKind.KARAOKE -> colors.normal != colors.sung
        }
        val needsShadow = metrics.any { (coverage[it] ?: 0f) < LyricsConstraints.COVERAGE - COV_EPS } || !distinctSatisfied
        val needsScrim = metrics.minOf { coverage[it] ?: 0f } < LyricsConstraints.SCRIM_BELOW

        val scrimColor: Color? = if (!needsScrim) {
            null
        } else {
            val roleColorOf: (LyricRole) -> Color = { r ->
                when (r) {
                    LyricRole.CURRENT -> colors.current
                    LyricRole.NORMAL -> colors.normal
                    LyricRole.DIM -> colors.dim
                    LyricRole.PLAYED -> colors.played
                    LyricRole.SUNG -> colors.sung
                }
            }
            val trials = listOf(Color.Black, Color.White).associateWith { sc ->
                val s2 = BackgroundStats.applyScrim(samples, sc, 0.22f)
                val covs = metrics.map { r -> scoreWith(roleColorOf(r), thresholdOf(r), s2, s2.lumCache) }
                Pair(covs.sum(), covs.minOrNull() ?: 0f)
            }
            val blackKey = trials[Color.Black] ?: (0f to 0f)
            val whiteKey = trials[Color.White] ?: (0f to 0f)
            when {
                whiteKey.first > blackKey.first + 1e-6f -> Color.White
                abs(whiteKey.first - blackKey.first) <= 1e-6f && whiteKey.second > blackKey.second + 1e-6f -> Color.White
                else -> Color.Black
            }
        }

        return LyricResolution(
            colors = colors,
            coverage = coverage,
            minContrast = minContrast,
            mixedPolarity = mixedPolarity,
            needsShadow = needsShadow,
            needsScrim = needsScrim,
            scrimColor = scrimColor,
        )
    }

    fun resolveWithScrim(
        samples: ColorSamples,
        palette: NasPalette,
        page: LyricsPageKind,
        photoAccent: Color = PhotoAccent,
    ): LyricResolution {
        val raw = resolve(samples, palette, page, photoAccent)
        if (!raw.needsScrim) return raw
        val sc = raw.scrimColor ?: return raw.copy(needsScrim = false)
        val s2 = BackgroundStats.applyScrim(samples, sc, 0.22f)
        val second = resolve(s2, palette, page, photoAccent)
        return second.copy(needsScrim = false, scrimColor = raw.scrimColor)
    }

}
