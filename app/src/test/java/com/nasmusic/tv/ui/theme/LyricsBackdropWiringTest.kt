package com.nasmusic.tv.ui.theme

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class LyricsBackdropWiringTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private fun strip(rel: String): String =
        SourceText.stripComments(
            File(repoRoot, "app/src/main/java/com/nasmusic/tv/$rel").readText(Charsets.UTF_8),
        )

    private fun raw(rel: String): String =
        File(repoRoot, "app/src/main/java/com/nasmusic/tv/$rel").readText(Charsets.UTF_8)

    private fun flat(rel: String): String = strip(rel).replace(Regex("\\s+"), " ")

    private fun region(source: String, start: String, end: String): String {
        val from = source.indexOf(start)
        assertTrue("找不到起始签名：$start", from >= 0)
        val to = source.indexOf(end, from + start.length)
        assertTrue("找不到结束签名：$end (from=$from)", to > from)
        return source.substring(from, to)
    }

    private fun safeRegion(s: String, a: String, b: String): String {
        val i = s.indexOf(a)
        if (i < 0) return ""
        val j = s.indexOf(b, i + a.length)
        return if (j > i) s.substring(i, j) else ""
    }

    private fun occurrences(source: String, needle: String): Int =
        Regex(Regex.escape(needle)).findAll(source).count()

    private fun paramListOf(flat: String, sig: String): String {
        val sigIdx = flat.indexOf(sig)
        assertTrue("找不到签名：$sig", sigIdx >= 0)
        val open = flat.indexOf('(', sigIdx + sig.length - 1)
        var depth = 0
        for (i in open until flat.length) {
            if (flat[i] == '(') depth++
            else if (flat[i] == ')') {
                depth--
                if (depth == 0) return flat.substring(open, i + 1)
            }
        }
        throw AssertionError("参数括号未闭合：$sig")
    }

    private fun themeOk(flat: String): Boolean {
        val dataCls = safeRegion(flat, "data class LyricsThemeData(", "private fun lyricsThemeData(")
        val baseFn = safeRegion(flat, "private fun lyricsThemeData(", "val LocalLyricsTheme =")
        val resolvedFn = safeRegion(flat, "internal fun resolvedLyricsThemeData(", "object CompactSizes {")
        return dataCls.contains("playedLine") &&
            dataCls.contains("sungLine") &&
            baseFn.contains("alpha = 0.45f") &&
            baseFn.contains("karaokeHighlight") &&
            flat.contains("internal fun photoTextShadow(") &&
            flat.contains("internal fun resolvedLyricsThemeData(") &&
            occurrences(resolvedFn, "color = r.colors.current") == 1 &&
            occurrences(resolvedFn, "color = r.colors.normal") == 1 &&
            occurrences(resolvedFn, "color = r.colors.dim") == 1 &&
            occurrences(resolvedFn, "color = r.colors.played") == 1 &&
            occurrences(resolvedFn, "color = r.colors.sung") == 1
    }

    private fun vinylOk(flat: String): Boolean {
        val backdrop = safeRegion(flat, "fun ImmersiveCoverBackdrop(", "internal fun rememberImmersiveBackdropData(")
        val loadBody = safeRegion(flat, "private suspend fun loadImmersiveBackdropData(", "fun VinylDisc(")
        return flat.contains("class ImmersiveBackdropData") &&
            flat.contains("internal fun rememberImmersiveBackdropData(") &&
            backdrop.contains("accent: Color") &&
            backdrop.contains("Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S") &&
            backdrop.contains("rememberBlurredCoverBitmap(") &&
            !flat.contains("rememberCoverAccent") &&
            !flat.contains("extractAccent") &&
            loadBody.contains(".size(64, 64)") &&
            loadBody.contains("scale(coil.size.Scale.FIT)") &&
            !loadBody.contains(".scale(") &&
            loadBody.contains(".maximumColorCount(12)") &&
            !loadBody.contains("bitmap.recycle()")
    }

    private fun photoStageOk(flatStage: String): Boolean {
        val themeBody = safeRegion(flatStage, "fun PhotoLyricsTheme(", "fun PhotoPortraitStage(")
        val extBody = safeRegion(flatStage, "fun PhotoEdgeExtension(", "fun LyricsScrim(")
        val stageBody = flatStage.substringAfter("fun PhotoPortraitStage(")
        return paramListOfOrEmpty(flatStage, "fun PhotoLyricsTheme(").contains("resolution: LyricResolution") &&
            !themeBody.contains("palette.copy(") &&
            !themeBody.contains("LocalNasPalette provides") &&
            themeBody.contains("resolution.colors.current") &&
            themeBody.contains("resolution.colors.sung") &&
            paramListOfOrEmpty(flatStage, "fun PhotoEdgeExtension(").contains("edge: EdgeBackdrop?") &&
            occurrences(extBody, "rememberEdgeBackdrop(") == 0 &&
            occurrences(stageBody, "rememberEdgeBackdrop(") == 1 &&
            occurrences(stageBody, "overlay(info)") == 1 &&
            stageBody.indexOf("rememberEdgeBackdrop(") < stageBody.indexOf("overlay(info)") &&
            stageBody.contains("STAGE_FALLBACK")
    }

    private fun paramListOfOrEmpty(flat: String, sig: String): String {
        val sigIdx = flat.indexOf(sig)
        if (sigIdx < 0) return ""
        val open = flat.indexOf('(', sigIdx + sig.length - 1)
        if (open < 0) return ""
        var depth = 0
        for (i in open until flat.length) {
            if (flat[i] == '(') depth++
            else if (flat[i] == ')') {
                depth--
                if (depth == 0) return flat.substring(open, i + 1)
            }
        }
        return ""
    }

    private fun photoEdgeOk(flatEdge: String): Boolean {
        val edgeCls = safeRegion(flatEdge, "data class EdgeBackdrop(", "fun buildEdgeBackdrop(")
        val buildBody = safeRegion(flatEdge, "fun buildEdgeBackdrop(", "fun rememberEdgeBackdrop(")
        val rememberBody = safeRegion(flatEdge, "fun rememberEdgeBackdrop(", "private fun buildColorField(")
        val ctorIdx = rememberBody.indexOf("EdgeBackdrop(")
        val recycleIdx = rememberBody.indexOf("src.recycle()")
        return edgeCls.contains("fieldColors: List<ComposeColor>") &&
            flatEdge.contains("class BuiltEdgeBackdrop") &&
            flatEdge.contains("class ColorField") &&
            occurrences(buildBody, "field.bitmap.recycle()") == 2 &&
            occurrences(buildBody, "canvas.drawBitmap(field.bitmap") == 2 &&
            buildBody.contains("BuiltEdgeBackdrop(") &&
            !buildBody.contains("canvas.drawBitmap(field,") &&
            rememberBody.contains("built.fieldColors") &&
            ctorIdx >= 0 &&
            recycleIdx > ctorIdx
    }

    private fun samplerOk(flatSampler: String): Boolean =
        flatSampler.contains("fun rememberPhotoLyricsResolution(info: PhotoBackdropInfo): LyricResolution") &&
            flatSampler.contains("resolveWithScrim(") &&
            flatSampler.contains("fun rememberKaraokeLyricsStyle(")

    private fun photoOk(flatStage: String, flatEdge: String, flatSampler: String): Boolean =
        photoStageOk(flatStage) && photoEdgeOk(flatEdge) && samplerOk(flatSampler)

    private fun karaokeScreenOk(flatKp: String): Boolean {
        val kvCall = safeRegion(flatKp, "KaraokeLyricsView(", "KaraokeProgressLine(")
        val kpBody = safeRegion(flatKp, "private fun KaraokeProgressLine(", "private fun MiniIconButton(")
        val kpCount = Regex("""(?<![A-Za-z0-9_])KaraokeProgressLine\(""").findAll(flatKp).count()
        return flatKp.contains("rememberKaraokeLyricsStyle(") &&
            !flatKp.contains("0x66000000") &&
            flatKp.contains("boundsInRoot()") &&
            kvCall.contains("colors =") &&
            kvCall.contains("scrimColor = null") &&
            kpCount == 2 &&
            occurrences(kpBody, "Box(") == 3
    }

    private fun karaokeLyricsOk(flatKlv: String): Boolean {
        val outerBody = safeRegion(flatKlv, "fun KaraokeLyricsView(", "private fun KaraokeLyricsViewInner(")
        val innerBody = safeRegion(flatKlv, "private fun KaraokeLyricsViewInner(", "internal fun karaokePacingFraction(")
        val lineText = flatKlv.substringAfter("internal fun KaraokeLineText(")
        val pOuter = paramListOfOrEmpty(flatKlv, "fun KaraokeLyricsView(")
        val pInner = paramListOfOrEmpty(flatKlv, "private fun KaraokeLyricsViewInner(")
        val pLine = paramListOfOrEmpty(flatKlv, "internal fun KaraokeLineText(")
        val paramsOk = { p: String ->
            p.contains("colors: LyricColors? = null") &&
                p.contains("shadow: Shadow? = null") &&
                p.contains("scrimColor: Color? = null")
        }
        val shadowIdx = lineText.indexOf("TextStyle(shadow = shadow)")
        val sungIdx = lineText.indexOf("color = sungColor")
        return paramsOk(pOuter) &&
            occurrences(outerBody, "scrimColor = scrimColor") == 2 &&
            paramsOk(pInner) &&
            occurrences(innerBody, "KaraokeLineText(") == 2 &&
            occurrences(innerBody, "highlightColor = colors?.sung") == 2 &&
            occurrences(innerBody, "baseColor = colors?.normal ?: Color.White") == 2 &&
            occurrences(innerBody, "shadow = shadow") == 2 &&
            pLine.contains("shadow: Shadow? = null") &&
            occurrences(lineText, "TextStyle(shadow = shadow)") == 1 &&
            shadowIdx >= 0 &&
            sungIdx > shadowIdx
    }

    private fun karaokeAllOk(flatKp: String, flatKlv: String): Boolean =
        karaokeScreenOk(flatKp) && karaokeLyricsOk(flatKlv)

    private fun lyricsViewOk(flatLy: String): Boolean {
        val roleBlock = safeRegion(flatLy, "val roleStyle = when {", "val fontSize = when {")
        val ktCallWindow = flatLy.substringAfter("KaraokeLineText(").take(900)
        return paramListOfOrEmpty(flatLy, "fun LyricsView(").contains("scrimColor: Color? = null") &&
            paramListOfOrEmpty(flatLy, "private fun LyricsViewInner(").contains("scrimColor: Color? = null") &&
            occurrences(flatLy, "scrimColor = scrimColor") == 2 &&
            roleBlock.contains("played ->") &&
            roleBlock.contains("near ->") &&
            roleBlock.indexOf("played ->") < roleBlock.indexOf("near ->") &&
            roleBlock.contains("LocalLyricsTheme.current.currentLine") &&
            roleBlock.contains("LocalLyricsTheme.current.playedLine") &&
            roleBlock.contains("LocalLyricsTheme.current.normalLine") &&
            roleBlock.contains("LocalLyricsTheme.current.dimLine") &&
            flatLy.contains("val textColor = roleStyle.color") &&
            flatLy.contains("style = TextStyle(shadow = roleStyle.shadow)") &&
            flatLy.contains("fontSize = fontSize") &&
            occurrences(flatLy, "LocalLyricsTheme.current.currentLine.color") == 2 &&
            occurrences(flatLy, "KaraokeLineText(") == 1 &&
            ktCallWindow.contains("highlightColor = LocalLyricsTheme.current.sungLine.color") &&
            ktCallWindow.contains("shadow = roleStyle.shadow") &&
            !flatLy.contains("NasMusicColors.Primary")
    }

    private fun nowPlayingOk(raw: String, flat: String): Boolean {
        val ptMatches = Regex(Regex.escape("PhotoLyricsTheme(")).findAll(flat).toList()
        val windowsOk = ptMatches.size == 2 && ptMatches.all { m ->
            val w = flat.substring(m.range.first, minOf(flat.length, m.range.first + 200))
            w.contains("resolution =") && !w.contains("accent =")
        }
        val landscapeBlock = safeRegion(raw, "// 歌词内容区域", "if (currentSong?.networkSource?.isRadioSong() == true)")
        val longPressSlice = flat.substringAfter("onSeekToLine = onSeek,").substringBefore("fadeMaskColor = if (isImmersiveMode)")
        return occurrences(flat, "rememberImmersiveBackdropData(") >= 2 &&
            occurrences(flat, "LyricsPageKind.IMMERSIVE") >= 2 &&
            occurrences(flat, "resolveWithScrim(") >= 2 &&
            occurrences(flat, "rememberPhotoLyricsResolution(info)") == 2 &&
            windowsOk &&
            occurrences(flat, "highlightMode = highlightMode") >= 2 &&
            landscapeBlock.contains(".weight(1f)") &&
            !landscapeBlock.contains("NasMusicColors.Surface") &&
            longPressSlice.isNotEmpty() &&
            longPressSlice.contains("longPressSeekEnabled = true")
    }

    @Test
    fun `theme_contract`() {
        val f = flat("ui/theme/Theme.kt")
        region(f, "data class LyricsThemeData(", "private fun lyricsThemeData(")
        region(f, "private fun lyricsThemeData(", "val LocalLyricsTheme =")
        region(f, "internal fun resolvedLyricsThemeData(", "object CompactSizes {")
        assertTrue("Theme.kt 歌词主题契约不满足", themeOk(f))
        assertFalse(themeOk(f.replace("internal fun photoTextShadow(", "private fun photoTextShadow(")))
        val resolvedFn = region(f, "internal fun resolvedLyricsThemeData(", "object CompactSizes {")
        assertFalse(themeOk(f.replace(resolvedFn, resolvedFn.replace("color = r.colors.sung", "color = base.sungLine.color"))))
    }

    @Test
    fun `vinyl_immersive_contract`() {
        val f = flat("ui/components/VinylCover.kt")
        region(f, "fun ImmersiveCoverBackdrop(", "internal fun rememberImmersiveBackdropData(")
        region(f, "private suspend fun loadImmersiveBackdropData(", "fun VinylDisc(")
        assertTrue("VinylCover.kt 沉浸背板契约不满足", vinylOk(f))
        assertFalse(vinylOk(f.replace("scale(coil.size.Scale.FIT)", "")))
        val loadBody = region(f, "private suspend fun loadImmersiveBackdropData(", "fun VinylDisc(")
        assertFalse(vinylOk(f.replace(loadBody, loadBody + " bitmap.recycle() ")))
    }

    @Test
    fun `photo_stage_contract`() {
        val stage = flat("ui/components/PhotoPortraitStage.kt")
        val edge = flat("ui/components/PhotoEdgeBackdrop.kt")
        val sampler = flat("ui/components/LyricsBackdropSampler.kt")
        region(stage, "fun PhotoLyricsTheme(", "fun PhotoPortraitStage(")
        region(stage, "fun PhotoEdgeExtension(", "fun LyricsScrim(")
        region(edge, "data class EdgeBackdrop(", "fun buildEdgeBackdrop(")
        region(edge, "fun buildEdgeBackdrop(", "fun rememberEdgeBackdrop(")
        region(edge, "fun rememberEdgeBackdrop(", "private fun buildColorField(")

        assertTrue("PhotoPortraitStage.kt 契约不满足", photoStageOk(stage))
        assertTrue("PhotoEdgeBackdrop.kt 契约不满足", photoEdgeOk(edge))
        assertTrue("LyricsBackdropSampler.kt 契约不满足", samplerOk(sampler))
        assertTrue(photoOk(stage, edge, sampler))

        assertFalse(photoEdgeOk(edge.replace("field.bitmap.recycle()", "field.recycle()")))
        val rememberBody = region(edge, "fun rememberEdgeBackdrop(", "private fun buildColorField(")
        val edge2 = edge.replace(rememberBody, rememberBody.replace("built.fieldColors", "emptyList()"))
        assertFalse(photoEdgeOk(edge2))
        val stage2 = stage.replace(
            "CompositionLocalProvider(LocalLyricsTheme",
            "CompositionLocalProvider(LocalNasPalette provides palette.copy(primary = PhotoAccent), LocalLyricsTheme",
        )
        assertFalse(photoStageOk(stage2))
    }

    @Test
    fun `karaoke_contract`() {
        val kp = flat("ui/components/KaraokePlaybackScreen.kt")
        val klv = flat("ui/components/KaraokeLyricsView.kt")
        region(kp, "KaraokeLyricsView(", "KaraokeProgressLine(")
        region(kp, "private fun KaraokeProgressLine(", "private fun MiniIconButton(")
        region(klv, "fun KaraokeLyricsView(", "private fun KaraokeLyricsViewInner(")
        region(klv, "private fun KaraokeLyricsViewInner(", "internal fun karaokePacingFraction(")
        assertEquals(2, Regex("""(?<![A-Za-z0-9_])KaraokeProgressLine\(""").findAll(kp).count())

        assertTrue("KaraokePlaybackScreen.kt 契约不满足", karaokeScreenOk(kp))
        assertTrue("KaraokeLyricsView.kt 契约不满足", karaokeLyricsOk(klv))
        assertTrue(karaokeAllOk(kp, klv))

        val innerBody = region(klv, "private fun KaraokeLyricsViewInner(", "internal fun karaokePacingFraction(")
        val klv2 = klv.replace(
            innerBody,
            innerBody.replaceFirst("baseColor = colors?.normal ?: Color.White, ", ""),
        )
        assertFalse(karaokeLyricsOk(klv2))

        val lineText = klv.substringAfter("internal fun KaraokeLineText(")
        val klv3 = klv.replace(lineText, lineText + " TextStyle(shadow = shadow)")
        assertFalse(karaokeLyricsOk(klv3))

        val outerBody = region(klv, "fun KaraokeLyricsView(", "private fun KaraokeLyricsViewInner(")
        val klv4 = klv.replace(outerBody, outerBody.replaceFirst("scrimColor = scrimColor", "scrimColor = null"))
        assertFalse(karaokeLyricsOk(klv4))
    }

    @Test
    fun `lyrics_view_contract`() {
        val f = flat("ui/components/LyricsView.kt")
        region(f, "val roleStyle = when {", "val fontSize = when {")
        paramListOf(f, "fun LyricsView(")
        paramListOf(f, "private fun LyricsViewInner(")
        assertTrue("LyricsView.kt 契约不满足", lyricsViewOk(f))

        val roleBlock = region(f, "val roleStyle = when {", "val fontSize = when {")
        val iPlayed = roleBlock.indexOf("played ->")
        val iNear = roleBlock.indexOf("near ->")
        assertTrue(iPlayed >= 0 && iNear > iPlayed)
        val swapped = roleBlock.substring(0, iPlayed) + "near ->" +
            roleBlock.substring(iPlayed + "played ->".length, iNear) + "played ->" +
            roleBlock.substring(iNear + "near ->".length)
        val f2 = f.replace(roleBlock, swapped)
        assertFalse(lyricsViewOk(f2))

        assertFalse(lyricsViewOk(f.replace("style = TextStyle(shadow = roleStyle.shadow)", "")))
    }

    @Test
    fun `now_playing_wiring_contract`() {
        val r = raw("ui/screens/NowPlayingScreen.kt")
        val f = flat("ui/screens/NowPlayingScreen.kt")
        region(r, "// 歌词内容区域", "if (currentSong?.networkSource?.isRadioSong() == true)")
        assertTrue("NowPlayingScreen.kt 接线契约不满足", nowPlayingOk(r, f))

        val r2 = r.replace("// 歌词内容区域", "")
        assertFalse(nowPlayingOk(r2, f))

        val f2 = f.replace("longPressSeekEnabled = true", "longPressSeekEnabled = false")
        assertFalse(nowPlayingOk(r, f2))
    }
}
