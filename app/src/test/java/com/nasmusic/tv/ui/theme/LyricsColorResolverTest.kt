package com.nasmusic.tv.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.abs
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class LyricsColorResolverTest {

    private val palette = NasPalettes.Dark
    private val photoAccent: Color get() = PhotoAccent

    private fun assertCommon(r: LyricResolution) {
        assertEquals(1f, r.colors.current.alpha)
        assertEquals(1f, r.colors.normal.alpha)
        assertEquals(1f, r.colors.dim.alpha)
        assertEquals(1f, r.colors.played.alpha)
        assertEquals(1f, r.colors.sung.alpha)
        assertEquals(enumValues<LyricRole>().toSet(), r.coverage.keys)
        assertEquals(enumValues<LyricRole>().toSet(), r.minContrast.keys)
        assertTrue(r.minContrast.values.all { it >= 1f })
        assertTrue(r.minContrast.values.all { it <= 21.001f })
    }

    @Test
    fun `black_background_keeps_design_colors_immersive`() {
        val r = LyricsColorResolver.resolve(BackgroundStats.singleColor(Color.Black, null), palette, LyricsPageKind.IMMERSIVE)
        assertCommon(r)
        assertEquals(palette.primary, r.colors.current)
        assertEquals(palette.textPrimary, r.colors.normal)
        assertEquals(palette.textSecondary, r.colors.dim)
        assertEquals(r.colors.dim, r.colors.played)
        assertEquals(palette.karaokeHighlight, r.colors.sung)
        assertTrue(r.coverage.values.all { it == 1f })
        assertFalse(r.needsShadow)
        assertFalse(r.needsScrim)
        assertEquals(null, r.scrimColor)
        assertFalse(r.mixedPolarity)
        assertEquals(r, LyricsColorResolver.resolveWithScrim(BackgroundStats.singleColor(Color.Black, null), palette, LyricsPageKind.IMMERSIVE))
    }

    @Test
    fun `white_background_resolves_to_high_contrast_roles`() {
        val bg = Color.White
        val r = LyricsColorResolver.resolve(BackgroundStats.singleColor(bg, null), palette, LyricsPageKind.IMMERSIVE)
        assertCommon(r)
        assertTrue(r.coverage.values.all { it == 1f })
        assertTrue(contrastRatio(r.colors.current, bg) >= LyricsConstraints.CURRENT)
        assertTrue(contrastRatio(r.colors.normal, bg) >= LyricsConstraints.NORMAL)
        assertTrue(contrastRatio(r.colors.dim, bg) >= LyricsConstraints.DIM)
        assertTrue(contrastRatio(r.colors.played, bg) >= LyricsConstraints.PLAYED)
        assertTrue(contrastRatio(r.colors.sung, bg) >= LyricsConstraints.SUNG)
        assertNotEquals(r.colors.current, r.colors.normal)
        assertNotEquals(r.colors.normal, r.colors.dim)
        assertNotEquals(r.colors.current, r.colors.sung)
        assertNotEquals(r.colors.normal, r.colors.sung)
        assertEquals(Color(0xFF1D8A7C), r.colors.current)
        assertEquals(Color(0xFF0F172A), r.colors.normal)
        assertEquals(Color(0xFF4B515F), r.colors.dim)
        assertEquals(Color(0xFF595900), r.colors.sung)
        assertEquals(r.colors.dim, r.colors.played)
        assertFalse(r.needsShadow)
        assertFalse(r.mixedPolarity)
    }

    @Test
    fun `thresholds_are_tiered`() {
        val bg1 = Color(0xFF606060)
        assertTrue(contrastRatio(palette.primary, bg1) < LyricsConstraints.CURRENT)
        assertTrue(contrastRatio(palette.primary, bg1) > 3.0f)
        val r1 = LyricsColorResolver.resolve(BackgroundStats.singleColor(bg1, null), palette, LyricsPageKind.IMMERSIVE)
        assertCommon(r1)
        assertNotEquals(palette.primary, r1.colors.current)
        assertEquals(1f, r1.coverage[LyricRole.CURRENT] ?: 0f, 1e-6f)
        assertFalse(r1.needsShadow)

        val bg2 = Color(0xFF474747)
        assertTrue(contrastRatio(palette.textSecondary, bg2) in 3.0f..4.5f)
        val r2 = LyricsColorResolver.resolve(BackgroundStats.singleColor(bg2, null), palette, LyricsPageKind.IMMERSIVE)
        assertCommon(r2)
        assertNotEquals(palette.textSecondary, r2.colors.dim)
        assertNotEquals(palette.textSecondary, r2.colors.played)
        assertTrue(contrastRatio(r2.colors.dim, bg2) >= 4.5f)
        assertEquals(1f, r2.coverage[LyricRole.DIM] ?: 0f, 1e-6f)
        assertEquals(1f, r2.coverage[LyricRole.PLAYED] ?: 0f, 1e-6f)

        val rw = LyricsColorResolver.resolve(BackgroundStats.singleColor(Color.White, null), palette, LyricsPageKind.IMMERSIVE)
        assertNotEquals(palette.textPrimary, rw.colors.normal)

        assertEquals(3.5f, LyricsConstraints.CURRENT)
        assertEquals(3.0f, LyricsConstraints.NORMAL)
        assertEquals(4.5f, LyricsConstraints.DIM)
        assertEquals(4.5f, LyricsConstraints.PLAYED)
        assertEquals(3.0f, LyricsConstraints.SUNG)
        assertEquals(3.0f, LyricsConstraints.PHOTO_WORD_DISTINCT)
        assertEquals(0.90f, LyricsConstraints.COVERAGE)
        assertEquals(0.70f, LyricsConstraints.SCRIM_BELOW)
    }

    private fun seamSamples(): ColorSamples = ColorSamples(
        List(64) { ColorSample(Color(0.1f, 0.1f, 0.1f)) } + List(64) { ColorSample(Color(0.81f, 0.81f, 0.81f)) }
    )

    @Test
    fun `seam_high_contrast_has_no_full_coverage_then_shadow_and_scrim`() {
        val samples = seamSamples()
        assertEquals(26f / 255f, Color(0.1f, 0.1f, 0.1f).red, 1f / 255f)
        val raw = LyricsColorResolver.resolve(samples, palette, LyricsPageKind.IMMERSIVE)
        assertCommon(raw)
        assertEquals(0.5f, raw.coverage[LyricRole.CURRENT] ?: 0f, 1e-6f)
        assertTrue(raw.needsShadow)
        assertTrue(raw.needsScrim)
        assertEquals(Color.Black, raw.scrimColor)

        val rawPhoto = LyricsColorResolver.resolve(samples, palette, LyricsPageKind.PHOTO)
        assertEquals(Color.Black, rawPhoto.scrimColor)

        val final = LyricsColorResolver.resolveWithScrim(samples, palette, LyricsPageKind.IMMERSIVE)
        assertCommon(final)
        assertFalse(final.needsScrim)
        assertEquals(Color.Black, final.scrimColor)
        assertTrue(final.needsShadow)
        assertTrue(final.colors.current != final.colors.normal)
        assertTrue(final.colors.normal != final.colors.dim)
        assertTrue(final.colors.current != final.colors.sung)
        assertTrue(final.colors.normal != final.colors.sung)
    }

    @Test
    fun `photo_distinct_and_karaoke_baseline`() {
        val black = LyricsColorResolver.resolve(BackgroundStats.singleColor(Color.Black, null), palette, LyricsPageKind.PHOTO)
        assertCommon(black)
        assertEquals(photoAccent, black.colors.current)
        assertEquals(photoSungColor(photoAccent), black.colors.sung)
        assertTrue(contrastRatio(black.colors.current, black.colors.sung) >= 3.0f)
        assertNotEquals(black.colors.current, black.colors.sung)
        assertFalse(black.needsShadow)
        assertTrue(black.coverage.values.all { it == 1f })

        val white = LyricsColorResolver.resolve(BackgroundStats.singleColor(Color.White, null), palette, LyricsPageKind.PHOTO)
        assertCommon(white)
        assertNotEquals(white.colors.current, white.colors.sung)
        assertTrue(contrastRatio(white.colors.current, white.colors.sung) >= 3.0f)
        assertFalse(white.needsShadow)

        val whiteThumb = SampleThumb(intArrayOf(0xFFFFFFFF.toInt()), 1, 1)
        val band = BackgroundStats.karaokeBand(whiteThumb, 16f / 9f, NormRect(0f, 0f, 1f, 1f))
        val k = LyricsColorResolver.resolve(band, palette, LyricsPageKind.KARAOKE)
        assertCommon(k)
        assertEquals(palette.textPrimary, k.colors.normal)
        assertEquals(palette.karaokeHighlight, k.colors.sung)
        assertEquals(1f, k.coverage[LyricRole.NORMAL] ?: 0f, 1e-6f)
        assertEquals(1f, k.coverage[LyricRole.SUNG] ?: 0f, 1e-6f)
        assertFalse(k.needsShadow)
        assertFalse(k.needsScrim)
        assertEquals(null, k.scrimColor)
        assertTrue(contrastRatio(k.colors.normal, k.colors.sung) < 3.0f)
    }

    @Test
    fun `karaoke_metrics_only_consume_normal_and_sung`() {
        val pal = palette.copy(
            primary = Color.White,
            textPrimary = Color(0.42f, 0.42f, 0.42f),
            karaokeHighlight = Color(0.44f, 0.44f, 0.44f),
        )
        val r = LyricsColorResolver.resolve(seamSamples(), pal, LyricsPageKind.KARAOKE)
        assertCommon(r)
        assertTrue(r.coverage[LyricRole.CURRENT]!! < 0.90f)
        assertTrue(r.coverage[LyricRole.DIM]!! < 0.90f)
        assertEquals(1f, r.coverage[LyricRole.NORMAL] ?: 0f, 1e-6f)
        assertEquals(1f, r.coverage[LyricRole.SUNG] ?: 0f, 1e-6f)
        assertFalse(r.needsShadow)
        assertFalse(r.needsScrim)
        assertEquals(null, r.scrimColor)
        assertNotEquals(r.colors.normal, r.colors.sung)
        assertFalse(r.mixedPolarity)

        fun metricsAllPass(keys: Set<LyricRole>, cov: Map<LyricRole, Float>) =
            keys.all { (cov[it] ?: 0f) >= LyricsConstraints.COVERAGE }
        assertTrue(metricsAllPass(setOf(LyricRole.NORMAL, LyricRole.SUNG), r.coverage))
        assertFalse(metricsAllPass(setOf(LyricRole.CURRENT, LyricRole.NORMAL, LyricRole.SUNG), r.coverage))
    }

    @Test
    fun `photo_fallback_does_not_pull_back_satisfied_current`() {
        val bg = Color(0xFF6B6B6B)
        assertTrue(contrastRatio(photoAccent, bg) < 3.5f)
        val r = LyricsColorResolver.resolve(BackgroundStats.singleColor(bg, null), palette, LyricsPageKind.PHOTO)
        assertCommon(r)
        assertNotEquals(photoAccent, r.colors.current)
        assertTrue(contrastRatio(r.colors.current, bg) >= 3.5f)
        assertEquals(1f, r.coverage[LyricRole.CURRENT] ?: 0f, 1e-6f)

        // 负自检：把 current 换回 PhotoAccent 后代入 coverage 公式手算，达标比例必须为 0f < 0.9f
        val accentCov = if (contrastRatio(photoAccent, bg) >= LyricsConstraints.CURRENT - 1e-4f) 1f else 0f
        assertEquals(0f, accentCov)
        assertTrue(accentCov < 0.9f)

        assertEquals(1f, r.coverage[LyricRole.SUNG] ?: 0f, 1e-6f)
        assertEquals(1f, r.coverage[LyricRole.NORMAL] ?: 0f, 1e-6f)
        assertEquals(1f, r.coverage[LyricRole.DIM] ?: 0f, 1e-6f)
        assertFalse(r.needsShadow)
        assertFalse(r.needsScrim)
    }

    @Test
    fun `photo_warm_dark_backdrop_keeps_current_and_sung_visibly_distinct`() {
        // 真机反馈：暖暗棕写真背景上 current 落到浅粉白 #F8D9D2，近白已唱色只有 1.25:1，逐字看不出来
        val warmDark = listOf(
            0xFF3A2A20.toInt(), 0xFF4A3728.toInt(), 0xFF5C4736.toInt(),
            0xFF2B1F18.toInt(), 0xFF6E5844.toInt(), 0xFF231A15.toInt(),
        )
        val samples = ColorSamples(warmDark.map { ColorSample(Color(it)) })
        val raw = LyricsColorResolver.resolve(samples, palette, LyricsPageKind.PHOTO)
        assertCommon(raw)
        assertTrue("已唱色须退到暖橙而非近白：${raw.colors.sung}", raw.colors.sung == photoAccent)
        assertTrue(
            "current/sung 须明显拉开（实测 ${contrastRatio(raw.colors.current, raw.colors.sung)}）",
            contrastRatio(raw.colors.current, raw.colors.sung) >= 2.4f,
        )
        // 负自检：旧近白已唱色与浅粉白 current 对比度不足 1.5，确实抓得住原问题
        assertTrue(contrastRatio(raw.colors.current, photoSungColor(photoAccent)) < 1.5f)

        val final = LyricsColorResolver.resolveWithScrim(samples, palette, LyricsPageKind.PHOTO)
        assertCommon(final)
        assertTrue(
            "加蒙层后仍须明显拉开（实测 ${contrastRatio(final.colors.current, final.colors.sung)}）",
            contrastRatio(final.colors.current, final.colors.sung) >= 2.4f,
        )
    }

    @Test
    fun `scrim_polarity_chosen_by_trial_score`() {
        val s = ColorSamples(List(40) { ColorSample(Color(0xFF8A8A8A)) } + List(88) { ColorSample(Color(0xFF666666)) })
        val raw = LyricsColorResolver.resolve(s, palette, LyricsPageKind.IMMERSIVE)
        assertCommon(raw)
        assertTrue(raw.needsScrim)
        assertEquals(Color.Black, raw.scrimColor)
        assertEquals(0.6875f, raw.coverage[LyricRole.DIM] ?: 0f, 1e-6f)

        // 反例对照：按 v1.5 旧极性规则（raw.current 为黑，lum < p50L）会选 White → 铺白后更差
        val p50L = s.luminancePercentile(0.5f)
        val oldRuleScrim = if (relativeLuminance(raw.colors.current) >= p50L) Color.Black else Color.White
        assertEquals(Color.White, oldRuleScrim)
        val badSecond = LyricsColorResolver.resolve(BackgroundStats.applyScrim(s, Color.White, 0.22f), palette, LyricsPageKind.IMMERSIVE)
        assertTrue(badSecond.needsShadow)

        val fin = LyricsColorResolver.resolveWithScrim(s, palette, LyricsPageKind.IMMERSIVE)
        assertCommon(fin)
        assertFalse(fin.needsShadow)
        assertTrue(fin.coverage.values.all { it == 1f })
    }

    @Test
    fun `played_is_dim_and_opaque`() {
        for (bg in listOf(Color.White, Color.Black, Color(0xFF7F7F7F), Color(0xFFFF00AA))) {
            val r = LyricsColorResolver.resolve(BackgroundStats.singleColor(bg, null), palette, LyricsPageKind.IMMERSIVE)
            assertCommon(r)
            assertEquals(r.colors.dim, r.colors.played)
            assertEquals(4.5f, LyricsConstraints.PLAYED)
            assertEquals(1f, r.colors.played.alpha)
        }
    }

    @Test
    fun `same_side_and_mixed_polarity_invariant`() {
        val lums = BackgroundStats.singleColor(Color.Black, null).lumCache
        fun checkSide(r: LyricResolution, s: ColorSamples) {
            val p50 = s.luminancePercentile(0.5f)
            val side = { c: Color -> relativeLuminance(c) >= p50 - 1e-6f }
            assertEquals(side(r.colors.current) != side(r.colors.normal), r.mixedPolarity)
        }
        val blackS = BackgroundStats.singleColor(Color.Black, null)
        checkSide(LyricsColorResolver.resolve(blackS, palette, LyricsPageKind.IMMERSIVE), blackS)
        val whiteS = BackgroundStats.singleColor(Color.White, null)
        checkSide(LyricsColorResolver.resolve(whiteS, palette, LyricsPageKind.PHOTO), whiteS)

        val grayS = BackgroundStats.singleColor(Color(0xFF808080), null)
        val rg = LyricsColorResolver.resolve(grayS, palette, LyricsPageKind.IMMERSIVE)
        assertCommon(rg)
        assertFalse(rg.mixedPolarity)
        assertEquals(relativeLuminance(rg.colors.current) >= grayS.luminancePercentile(0.5f) - 1e-6f,
            relativeLuminance(rg.colors.normal) >= grayS.luminancePercentile(0.5f) - 1e-6f)
        assertEquals(Color(0xFFFFFFFF), rg.colors.current)
        assertEquals(Color(0xFFE8EDF5), rg.colors.normal)
        assertTrue(lums.isNotEmpty())
    }

    @Test
    fun `randomized_100_cases_fixed_seed`() {
        val seed = 20261227L
        val rnd = Random(seed)
        val weightsPool = listOf(0.5f, 1.0f, 2.0f)
        val groups = mutableListOf<List<Color>>()

        // 前 5 组：5 组不同随机色各重复组成的高饱和多色样本
        repeat(5) {
            val bases = List(6) { Color(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat(), 1f) }
            val list = ArrayList<Color>(128)
            while (list.size < 128) list.add(bases[list.size % bases.size])
            groups.add(list.take(128))
        }
        // 接下来 5 组单色
        repeat(5) {
            val c = Color(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat(), 1f)
            groups.add(List(128) { c })
        }
        // 接下来 5 组 white/black 交替二分
        repeat(5) {
            val a = Color(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat(), 1f)
            val b = Color(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat(), 1f)
            groups.add(List(128) { i -> if (i % 2 == 0) a else b })
        }
        // 其余 85 组完全随机
        while (groups.size < 100) {
            groups.add(List(128) { Color(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat(), 1f) })
        }
        assertEquals(100, groups.size)

        val pages = listOf(LyricsPageKind.IMMERSIVE, LyricsPageKind.PHOTO, LyricsPageKind.KARAOKE)
        for ((gi, g) in groups.withIndex()) {
            val weights = List(128) { weightsPool[rnd.nextInt(weightsPool.size)] }
            val samples = ColorSamples(g.zip(weights) { c, w -> ColorSample(c, w) })
            for (page in pages) {
                val r = LyricsColorResolver.resolve(samples, palette, page)
                assertCommon(r)
                fun roleColor(role: LyricRole): Color = when (role) {
                    LyricRole.CURRENT -> r.colors.current
                    LyricRole.NORMAL -> r.colors.normal
                    LyricRole.DIM -> r.colors.dim
                    LyricRole.PLAYED -> r.colors.played
                    LyricRole.SUNG -> r.colors.sung
                }
                val roleThr = mapOf(
                    LyricRole.CURRENT to LyricsConstraints.CURRENT,
                    LyricRole.NORMAL to LyricsConstraints.NORMAL,
                    LyricRole.DIM to LyricsConstraints.DIM,
                    LyricRole.PLAYED to LyricsConstraints.PLAYED,
                    LyricRole.SUNG to LyricsConstraints.SUNG,
                )
                val wSum = samples.totalWeight
                for (role in LyricRole.values()) {
                    val thr = roleThr.getValue(role) - 1e-4f
                    val c = roleColor(role)
                    var hit = 0.0
                    var minC = Float.MAX_VALUE
                    for (s in samples.samples) {
                        val cr = contrastRatio(c, s.color)
                        if (cr >= thr) hit += s.weight
                        if (cr < minC) minC = cr
                    }
                    val realCov = (hit / wSum.toDouble()).toFloat()
                    assertEquals("seed=$seed group=$gi page=$page role=$role coverage", realCov, r.coverage[role]!!, 1e-4f)
                    assertEquals("seed=$seed group=$gi page=$page role=$role minContrast", minC, r.minContrast[role]!!, 1e-4f)
                }
                val metrics = if (page == LyricsPageKind.KARAOKE) {
                    setOf(LyricRole.NORMAL, LyricRole.SUNG)
                } else {
                    enumValues<LyricRole>().toSet()
                }
                val distinct = when (page) {
                    LyricsPageKind.KARAOKE -> r.colors.normal != r.colors.sung
                    LyricsPageKind.IMMERSIVE -> r.colors.current != r.colors.normal &&
                        r.colors.normal != r.colors.dim &&
                        r.colors.current != r.colors.sung &&
                        r.colors.normal != r.colors.sung
                    LyricsPageKind.PHOTO -> r.colors.current != r.colors.normal &&
                        r.colors.normal != r.colors.dim &&
                        r.colors.current != r.colors.sung &&
                        r.colors.normal != r.colors.sung &&
                        contrastRatio(r.colors.current, r.colors.sung) >= LyricsConstraints.PHOTO_WORD_DISTINCT - 1e-4f
                }
                val expectedShadow = metrics.any { (r.coverage[it] ?: 0f) < LyricsConstraints.COVERAGE - 1e-6f } || !distinct
                assertEquals("seed=$seed group=$gi page=$page needsShadow", expectedShadow, r.needsShadow)
                val expectedScrim = metrics.minOf { r.coverage[it] ?: 0f } < LyricsConstraints.SCRIM_BELOW
                assertEquals("seed=$seed group=$gi page=$page needsScrim", expectedScrim, r.needsScrim)

                val fin = LyricsColorResolver.resolveWithScrim(samples, palette, page)
                if (!r.needsScrim) {
                    assertEquals(r, fin)
                } else {
                    assertFalse(fin.needsScrim)
                    assertEquals(r.scrimColor, fin.scrimColor)
                }
                assertEquals("稳定性：同输入必须同输出", r, LyricsColorResolver.resolve(samples, palette, page))
                if (page != LyricsPageKind.KARAOKE) {
                    val p50 = samples.luminancePercentile(0.5f)
                    assertEquals(
                        (relativeLuminance(r.colors.current) >= p50 - 1e-6f) != (relativeLuminance(r.colors.normal) >= p50 - 1e-6f),
                        r.mixedPolarity,
                    )
                }
            }
        }
        assertTrue(abs(1f - 1f) < 1e-6f)
    }
}
