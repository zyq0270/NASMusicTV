package com.nasmusic.tv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Architecture gate for volume balance v2.40.7 (docs/archive/volume-balance-dev-plan.md §12.8):
 * 1. Main player's AudioSink chain appends BalanceGainProcessor after the existing processors.
 * 2. Crossfade player builds its own DefaultAudioSink with a per-instance BalanceGainProcessor
 *    and registers/unregisters it via the controller callbacks.
 * 3. Nobody outside BalanceGainProcessor.kt writes targetGain directly; only it defines it,
 *    and only ReplayGainController drives gains through setTargetGain.
 * 4. balanceGainDb has exactly one implementation (VolumeBalance.kt).
 */
class VolumeBalanceGateTest {

    private fun repoRoot(): File =
        generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/java").isDirectory }
            ?: error("repository root not found")

    private fun mainSources(): List<File> =
        File(repoRoot(), "app/src/main/java").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()

    private fun source(path: String): String = File(repoRoot(), path).readText()

    private fun playbackService(): String =
        source("app/src/main/java/com/nasmusic/tv/player/PlaybackService.kt")

    private fun crossfadeController(): String =
        source("app/src/main/java/com/nasmusic/tv/player/CrossfadeController.kt")

    private fun replayGainController(): String =
        source("app/src/main/java/com/nasmusic/tv/player/ReplayGainController.kt")

    // --- Gate 1: main player processor chain ordering -------------------------------------

    private fun processorChainOrderErrors(text: String): List<String> {
        val line = text.lines().firstOrNull { it.contains("setAudioProcessors(") }
            ?: return listOf("setAudioProcessors( not found")
        val balance = line.indexOf("balanceGainProcessor")
        val spectral = line.indexOf("spectralMaskProcessor")
        val errors = mutableListOf<String>()
        if (balance < 0) errors += "setAudioProcessors line missing balanceGainProcessor: ${line.trim()}"
        if (spectral < 0) errors += "setAudioProcessors line missing spectralMaskProcessor: ${line.trim()}"
        if (balance >= 0 && spectral >= 0 && balance <= spectral) {
            errors += "balanceGainProcessor must come after spectralMaskProcessor: ${line.trim()}"
        }
        return errors
    }

    @Test fun `playback service appends balance processor after spectral mask`() {
        val errors = processorChainOrderErrors(playbackService())
        assertTrue(errors.toString(), errors.isEmpty())
    }

    @Test fun `negative self check detects wrong or missing processor order`() {
        assertTrue(
            processorChainOrderErrors(
                ".setAudioProcessors(arrayOf(pcmFallback.processor, balanceGainProcessor, spectralMaskProcessor))"
            ).isNotEmpty()
        )
        assertTrue(
            processorChainOrderErrors(
                ".setAudioProcessors(arrayOf(pcmFallback.processor, spectralMaskProcessor))"
            ).isNotEmpty()
        )
    }

    // --- Gate 2: crossfade player sink + processor wiring ---------------------------------

    private fun crossfadeProcessorErrors(text: String): List<String> {
        val errors = mutableListOf<String>()
        if (!text.contains("buildAudioSink")) errors += "CrossfadeController missing buildAudioSink"
        if (!text.contains("DefaultAudioSink.Builder")) errors += "CrossfadeController missing DefaultAudioSink.Builder"
        if (!text.contains("BalanceGainProcessor()")) errors += "CrossfadeController missing per-instance BalanceGainProcessor()"
        if (!text.contains("onProcessorAttach(")) errors += "CrossfadeController missing onProcessorAttach("
        if (!text.contains("onProcessorDetach(")) errors += "CrossfadeController missing onProcessorDetach("
        return errors
    }

    @Test fun `crossfade player installs its own balance processor`() {
        val errors = crossfadeProcessorErrors(crossfadeController())
        assertTrue(errors.toString(), errors.isEmpty())
    }

    @Test fun `negative self check detects crossfade player without processor`() {
        assertTrue(crossfadeProcessorErrors("ExoPlayer.Builder(context)").isNotEmpty())
    }

    // --- Gate 3: no direct targetGain writes outside BalanceGainProcessor -----------------

    private fun directTargetGainWrites(fileName: String, text: String): List<String> {
        if (fileName == "BalanceGainProcessor.kt") return emptyList()
        return text.lines().mapIndexedNotNull { index, raw ->
            val line = raw.substringBefore("//")
            if (Regex("""\btargetGain\s*=""").containsMatchIn(line)) "${fileName}:${index + 1}:${raw.trim()}" else null
        }
    }

    @Test fun `only processor implementation writes targetGain directly`() {
        val violations = mainSources().flatMap { directTargetGainWrites(it.name, it.readText()) }
        assertTrue(violations.toString(), violations.isEmpty())
    }

    @Test fun `negative self check detects direct targetGain write`() {
        assertTrue(directTargetGainWrites("Foo.kt", "targetGain = 0.5f").isNotEmpty())
        assertTrue(directTargetGainWrites("BalanceGainProcessor.kt", "targetGain = 0.5f").isEmpty())
    }

    private fun setTargetGainCallers(fileName: String, text: String): List<String> {
        if (fileName == "BalanceGainProcessor.kt") return emptyList()
        return text.lines().mapIndexedNotNull { index, raw ->
            val line = raw.substringBefore("//")
            if (Regex("""\.setTargetGain\s*\(""").containsMatchIn(line)) "${fileName}:${index + 1}:${raw.trim()}" else null
        }
    }

    @Test fun `only the controller drives processor gains via setTargetGain`() {
        val callers = mainSources().flatMap { setTargetGainCallers(it.name, it.readText()) }
        assertTrue(callers.toString(), callers.isNotEmpty())
        assertTrue(callers.toString(), callers.all { it.startsWith("ReplayGainController.kt:") })
        assertTrue(replayGainController().contains("setTargetGain("))
    }

    // --- Gate 4: single balanceGainDb implementation ----------------------------------------

    private fun balanceGainDbDefinitions(fileName: String, text: String): List<String> =
        text.lines().mapIndexedNotNull { index, line ->
            if (Regex("""fun\s+balanceGainDb\s*\(""").containsMatchIn(line)) "${fileName}:${index + 1}:${line.trim()}" else null
        }

    @Test fun `balanceGainDb has exactly one implementation in VolumeBalance`() {
        val definitions = mainSources().flatMap { balanceGainDbDefinitions(it.name, it.readText()) }
        assertEquals(definitions.toString(), 1, definitions.size)
        assertTrue(definitions[0], definitions[0].startsWith("VolumeBalance.kt:"))
    }

    @Test fun `negative self check detects a second balanceGainDb implementation`() {
        assertTrue(
            balanceGainDbDefinitions("Other.kt", "fun balanceGainDb(trackLufs: Float): Float = 0f").isNotEmpty()
        )
        val fake = listOf(
            balanceGainDbDefinitions("VolumeBalance.kt", "fun balanceGainDb(a: Float, b: Int, c: Int): Float = 0f"),
            balanceGainDbDefinitions("Other.kt", "fun balanceGainDb(a: Float, b: Int, c: Int): Float = 0f"),
        ).flatten()
        assertTrue(fake.toString(), fake.size > 1)
    }
}
