package com.nasmusic.tv.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BackgroundStatsTest {

    private fun assertColorClose(expected: Color, actual: Color, tolChannels: Int = 1) {
        val tol = tolChannels / 255f
        assertEquals("red", expected.red, actual.red, tol)
        assertEquals("green", expected.green, actual.green, tol)
        assertEquals("blue", expected.blue, actual.blue, tol)
        assertEquals("alpha", 1f, actual.alpha, 0f)
    }

    @Test
    fun `grid_points_are_128_and_centered_within_rect`() {
        val pts = BackgroundStats.gridPoints(NormRect(0f, 0f, 1f, 1f))
        assertEquals(128, pts.size)
        assertEquals(0.5f / 16f, pts.first().first, 1e-4f)
        assertEquals(0.5f / 8f, pts.first().second, 1e-4f)
        val last = pts.last()
        assertEquals(0.96875f, last.first, 1e-4f)
        assertEquals(0.9375f, last.second, 1e-4f)

        assertEquals(NormRect(0.5f, 0f, 1f, 1f), BackgroundStats.photoLyricRect(horizontal = true))
        assertEquals(NormRect(0f, 0.6f, 1f, 1f), BackgroundStats.photoLyricRect(horizontal = false))
        assertTrue(BackgroundStats.gridPoints(BackgroundStats.photoLyricRect(true)).all { it.first >= 0.5f })
        assertTrue(BackgroundStats.gridPoints(BackgroundStats.photoLyricRect(false)).all { it.second >= 0.6f })
    }

    @Test
    fun `src_over_is_srgb_src_over_and_opaque`() {
        val c1 = BackgroundStats.srcOver(Color.White, Color.Black, 0.46f)
        val expected = (0.54f * 255f).toInt().toFloat()
        assertEquals(expected, c1.red * 255f, 1f)
        assertEquals(expected, c1.green * 255f, 1f)
        assertEquals(expected, c1.blue * 255f, 1f)
        assertEquals(1f, c1.alpha)

        val c2 = BackgroundStats.srcOver(Color.White, Color(0xFF0C1222), 0.6f)
        assertEquals(109f, c2.red * 255f, 1f)
        assertEquals(113f, c2.green * 255f, 1f)
        assertEquals(122f, c2.blue * 255f, 1f)
        assertTrue("B 必须大于 R（叠 #0C1222 而非纯黑）", c2.blue > c2.red)
        assertEquals(1f, c2.alpha)

        assertEquals(Color.White, BackgroundStats.srcOver(Color.White, Color.Black, 0f))
        assertEquals(Color.Black, BackgroundStats.srcOver(Color.White, Color.Black, 1f))
        val dst = Color(0xFF204060)
        val src = Color(0xFFE03050)
        assertEquals(dst, BackgroundStats.srcOver(dst, src, 0f))
        assertEquals(src, BackgroundStats.srcOver(dst, src, 1f))
    }

    @Test
    fun `immersive_full_uses_crop_and_92_46_alpha`() {
        val red = 0xFFFF0000.toInt()
        val green = 0xFF00FF00.toInt()
        val blue = 0xFF0000FF.toInt()
        val yellow = 0xFFFFFF00.toInt()

        val thumbRB = SampleThumb(intArrayOf(red, red, blue, blue), width = 4, height = 1)
        val s1 = BackgroundStats.immersiveFull(thumbRB, accent = Color.Black, screenAspect = 1f)
        assertEquals(128, s1.samples.size)
        val pts1 = BackgroundStats.gridPoints(NormRect(0f, 0f, 1f, 1f))
        val minX = pts1.minOf { it.first }
        val maxX = pts1.maxOf { it.first }
        pts1.forEachIndexed { i, p ->
            val c = s1.samples[i].color
            if (p.first == minX) assertTrue(c.red > c.blue)
            if (p.first == maxX) assertTrue(c.blue > c.red)
        }

        val thumb4 = SampleThumb(intArrayOf(red, green, blue, yellow), width = 4, height = 1)
        val s2 = BackgroundStats.immersiveFull(thumb4, accent = Color.Black, screenAspect = 1f)
        val firstC = s2.samples.first().color
        val lastC = s2.samples.last().color
        assertTrue("首列必须取中心裁剪后的绿像素", firstC.green > firstC.red && firstC.green > firstC.blue)
        assertTrue("末列必须取中心裁剪后的蓝像素", lastC.blue > lastC.red && lastC.blue > lastC.green)

        val whiteThumb = SampleThumb(intArrayOf(0xFFFFFFFF.toInt()), width = 1, height = 1)
        val s3 = BackgroundStats.immersiveFull(whiteThumb, accent = Color.Black, screenAspect = 1f)
        assertTrue(s3.samples.all { chAbs(it.color.red * 255f - 126.7f) <= 1f })
    }

    private fun chAbs(v: Float): Float = kotlin.math.abs(v)

    @Test
    fun `photo_field_has_768_samples_in_lyric_rect`() {
        val fieldColors = List(6) { Color.White }
        val profile = PhotoProfile(horizontal = true, anchorFraction = 0.421875f)
        val samples = BackgroundStats.photoField(fieldColors, profile)
        assertEquals(768, samples.samples.size)
        assertTrue(samples.samples.all { it.color.alpha == 1f })

        val firstPt = BackgroundStats.gridPoints(BackgroundStats.photoLyricRect(true)).first()
        assertEquals(0.515625f, firstPt.first, 1e-4f)
        assertEquals(0.0625f, firstPt.second, 1e-4f)
        var manual = Color.White
        for (ov in BackgroundStats.photoOverlays(profile, firstPt.first, firstPt.second)) {
            manual = BackgroundStats.srcOver(manual, ov.color, ov.alpha)
        }
        assertColorClose(manual, samples.samples.first().color, 1)

        // 首列底部比首点暗得多的末端点：亮度首 > 末
        assertTrue(relativeLuminance(samples.samples[0].color) > relativeLuminance(samples.samples[767].color))

        val six = listOf(Color.Red, Color.Green, Color.Blue, Color.White, Color.Black, Color.Yellow)
        val ordered = BackgroundStats.photoField(six, profile)
        for (k in six.indices) {
            var expected = Color(six[k].red, six[k].green, six[k].blue, 1f)
            for (ov in BackgroundStats.photoOverlays(profile, firstPt.first, firstPt.second)) {
                expected = BackgroundStats.srcOver(expected, ov.color, ov.alpha)
            }
            assertColorClose(expected, ordered.samples[k].color, 1)
        }

        val vSamples = BackgroundStats.photoField(fieldColors, PhotoProfile(false, 0.6f))
        assertEquals(768, vSamples.samples.size)
        val vFirst = BackgroundStats.gridPoints(BackgroundStats.photoLyricRect(false)).first()
        assertEquals(0.03125f, vFirst.first, 1e-4f)
        assertEquals(0.625f, vFirst.second, 1e-4f)

        assertTrue(runCatching { BackgroundStats.photoField(List(5) { Color.White }, profile) }.isFailure)
        assertTrue(runCatching { BackgroundStats.photoField(List(7) { Color.White }, profile) }.isFailure)
    }

    @Test
    fun `photo_single_color_uses_same_profile_and_rect`() {
        val profile = PhotoProfile(true, 0.421875f)
        val sc = BackgroundStats.singleColor(Color.White, profile)
        assertEquals(128, sc.samples.size)
        val firstPt = BackgroundStats.gridPoints(BackgroundStats.photoLyricRect(true)).first()
        var expected = Color.White
        for (ov in BackgroundStats.photoOverlays(profile, firstPt.first, firstPt.second)) {
            expected = BackgroundStats.srcOver(expected, ov.color, ov.alpha)
        }
        assertColorClose(expected, sc.samples.first().color, 1)
        assertTrue(relativeLuminance(sc.samples[0].color) > relativeLuminance(sc.samples[127].color))
        val plain = BackgroundStats.singleColor(Color.Black, null)
        assertEquals(128, plain.samples.size)
        assertTrue(plain.samples.all { it.color == Color.Black && it.color.alpha == 1f })
    }

    @Test
    fun `overlay_profiles_match_design_constants`() {
        val h = BackgroundStats.photoOverlays(PhotoProfile(true, 0.421875f), x = 1f, y = 1f)
        assertEquals(3, h.size)
        assertEquals(0.60f, h[0].alpha, 1e-5f)
        assertEquals(0.60f, h[1].alpha, 1e-5f)
        assertEquals(0.55f, h[2].alpha, 1e-5f)
        assertTrue(h.all { it.color == Color.Black })

        assertEquals(0f, BackgroundStats.photoOverlays(PhotoProfile(true, 0.5f), x = 0.5f, y = 0.5f)[0].alpha, 0f)
        assertEquals(0f, BackgroundStats.photoOverlays(PhotoProfile(true, 0.5f), x = 0.5f, y = 0.5f)[1].alpha, 0f)
        assertEquals(0f, BackgroundStats.photoOverlays(PhotoProfile(true, 0.5f), x = 0.5f, y = 0.6f)[2].alpha, 0f)

        val v = BackgroundStats.photoOverlays(PhotoProfile(false, 0.6f), 1f, 1f)
        assertEquals(2, v.size)
        assertEquals(0.60f, v[0].alpha, 1e-5f)
        assertEquals(0.72f, v[1].alpha, 1e-5f)
        val vZero = BackgroundStats.photoOverlays(PhotoProfile(false, 0.6f), 1f, 0.6f)
        assertEquals(0f, vZero[0].alpha, 0f)
        assertEquals(0f, vZero[1].alpha, 0f)

        assertEquals(0.8f, BackgroundStats.karaokeOverlays(0f).single().alpha, 1f / 255f)
        assertEquals(0.7f, BackgroundStats.karaokeOverlays(0.25f).single().alpha, 1f / 255f)
        assertEquals(0.6f, BackgroundStats.karaokeOverlays(0.5f).single().alpha, 1f / 255f)
        assertEquals(0.8f, BackgroundStats.karaokeOverlays(1f).single().alpha, 1f / 255f)
        val kColor = BackgroundStats.karaokeOverlays(0f).single().color
        assertEquals(0x0C / 255f, kColor.red, 1f / 255f)
        assertEquals(0x12 / 255f, kColor.green, 1f / 255f)
        assertEquals(0x22 / 255f, kColor.blue, 1f / 255f)
    }

    @Test
    fun `karaoke_band_samples_use_global_y_and_crop`() {
        val whiteThumb = SampleThumb(intArrayOf(0xFFFFFFFF.toInt()), width = 1, height = 1)
        val full = BackgroundStats.karaokeBand(whiteThumb, 16f / 9f, NormRect(0f, 0f, 1f, 1f))
        assertEquals(128, full.samples.size)
        val expected0 = BackgroundStats.srcOver(
            Color.White,
            Color(0xFF0C1222),
            BackgroundStats.karaokeOverlays(0.0625f).single().alpha,
        )
        assertColorClose(expected0, full.samples[0].color, 1)

        val band = NormRect(0f, 0.25f, 1f, 0.75f)
        val partial = BackgroundStats.karaokeBand(whiteThumb, 16f / 9f, band)
        assertEquals(128, partial.samples.size)
        val globalY = 0.25f + 0.5f / 8f * 0.5f
        assertEquals(0.28125f, globalY, 1e-5f)
        val expectedBand0 = BackgroundStats.srcOver(
            Color.White,
            Color(0xFF0C1222),
            BackgroundStats.karaokeOverlays(globalY).single().alpha,
        )
        assertColorClose(expectedBand0, partial.samples[0].color, 1)

        // 1×4 竖图 CenterCrop：srcAspect=0.25，dstAspect=16/9 ⇒ sy∈[0.4297, 0.5703]，只落 py∈{1,2}
        val tall = SampleThumb(
            intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFFFFFF00.toInt()),
            width = 1,
            height = 4,
        )
        val ks = BackgroundStats.karaokeBand(tall, 16f / 9f, NormRect(0f, 0f, 1f, 1f))
        for (s in ks.samples) {
            val r = (s.color.red * 255f).toInt()
            val g = (s.color.green * 255f).toInt()
            val b = (s.color.blue * 255f).toInt()
            val isRedDominant = r > g && r > b
            val isYellowDominant = r > b && g > b && b < 40f
            assertTrue("不应取到第 0 行红：rgb=($r,$g,$b)", !isRedDominant)
            assertTrue("不应取到第 3 行黄：rgb=($r,$g,$b)", !isYellowDominant)
        }
    }

    @Test
    fun `percentile_is_weighted_nearest_rank`() {
        val s = ColorSamples(listOf(ColorSample(Color.Black, 0.9f), ColorSample(Color.White, 0.1f)))
        assertEquals(relativeLuminance(Color.Black), s.luminancePercentile(0.90f), 1e-5f)
        assertEquals(relativeLuminance(Color.White), s.luminancePercentile(0.91f), 1e-5f)
        assertEquals(Color.Black, s.colorAtLuminancePercentile(0.90f))
        assertEquals(Color.White, s.colorAtLuminancePercentile(0.91f))
        assertEquals(relativeLuminance(Color.Black), s.luminancePercentile(0f), 1e-5f)

        assertTrue(runCatching { ColorSamples(emptyList()) }.isFailure)
        assertTrue(runCatching { ColorSample(Color.White.copy(alpha = 0.5f)) }.isFailure)
        assertTrue(runCatching { ColorSample(Color.White, 0f) }.isFailure)
        assertTrue(runCatching { ColorSample(Color.White, -1f) }.isFailure)
    }

    @Test
    fun `same_input_same_output`() {
        val thumb = SampleThumb(IntArray(64 * 36) { (it * 2654435761L).toInt() or 0xFF000000.toInt() }, 64, 36)
        val a = BackgroundStats.immersiveFull(thumb, Color(0xFF123456), 16f / 9f)
        val b = BackgroundStats.immersiveFull(thumb, Color(0xFF123456), 16f / 9f)
        assertEquals(a, b)
        val profile = PhotoProfile(true, 0.421875f)
        assertEquals(
            BackgroundStats.photoField(List(6) { Color(0xFF224466) }, profile),
            BackgroundStats.photoField(List(6) { Color(0xFF224466) }, profile),
        )
    }
}
