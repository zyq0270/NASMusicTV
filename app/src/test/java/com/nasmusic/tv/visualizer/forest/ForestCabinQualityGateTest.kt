package com.nasmusic.tv.visualizer.forest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.sqrt

/** 5 档画质阶梯、像素预算公式、以及「forest/ 不读 maxParticles」的源码门禁（方案 §九）。 */
class ForestCabinQualityGateTest {

    @Test
    fun `五档阶梯逐项单调递减`() {
        val l = ForestCabinQuality.LADDER
        assertEquals(5, l.size)
        assertEquals(1.00f, l[0].renderScale, 0f)
        assertEquals(0.85f, l[1].renderScale, 0f)
        assertEquals(0.70f, l[2].renderScale, 0f)
        assertEquals(0.55f, l[3].renderScale, 0f)
        assertEquals(0.42f, l[4].renderScale, 0f)
        assertEquals(2_300_000.0, l[0].maxPix, 0.0)
        assertEquals(1_500_000.0, l[1].maxPix, 0.0)
        assertEquals(1_000_000.0, l[2].maxPix, 0.0)
        assertEquals(630_000.0, l[3].maxPix, 0.0)
        assertEquals(370_000.0, l[4].maxPix, 0.0)
        for (i in 1 until l.size) {
            assertTrue("maxPix 必须递减 @$i", l[i].maxPix < l[i - 1].maxPix)
            assertTrue("草实例必须递减 @$i", l[i].grass <= l[i - 1].grass)
            assertTrue("花粉必须递减 @$i", l[i].pollen <= l[i - 1].pollen)
            assertTrue("阴影不得变大 @$i", l[i].shadowSize <= l[i - 1].shadowSize)
            assertTrue("地形环必须递减 @$i", l[i].terrainRings <= l[i - 1].terrainRings)
            assertTrue("水 fbm 不得增加 @$i", l[i].waterFbm <= l[i - 1].waterFbm)
            assertTrue("天空 fbm 不得增加 @$i", l[i].skyFbm <= l[i - 1].skyFbm)
            assertTrue("频谱条数不得增加 @$i", l[i].barCount <= l[i - 1].barCount)
            assertTrue("涟漪环不得增加 @$i", l[i].rippleRings <= l[i - 1].rippleRings)
        }
        assertEquals(2300, l[0].grass)
        assertEquals(500, l[4].grass)
        assertEquals(150, l[0].pollen)
        assertEquals(40, l[4].pollen)
        assertEquals(64, l[0].barCount)
        assertEquals(32, l[4].barCount)
        assertEquals(4, l[0].rippleRings)
        assertEquals(2, l[4].rippleRings)
        assertEquals(80, l[0].terrainRings)
        assertEquals(48, l[4].terrainRings)
    }

    @Test
    fun `renderSize 遵循像素预算公式`() {
        // 1920x1080 dpr=1 ⇒ 2.07M < 2.3M ⇒ 不缩
        val (w0, h0) = ForestCabinQuality.renderSize(1920, 1080, 1f, 0)
        assertEquals(1920, w0); assertEquals(1080, h0)
        // dpr 封顶 2 ⇒ 3840x2160 = 8.29M，L = sqrt(2.3M/8.29M) = 0.5268
        val (w1, h1) = ForestCabinQuality.renderSize(1920, 1080, 3f, 0)
        val expectL = sqrt(2_300_000.0 / (3840.0 * 2160.0))
        assertEquals(Math.round(3840 * expectL).toInt(), w1)
        assertEquals(Math.round(2160 * expectL).toInt(), h1)
        // 下限 16
        val (w2, h2) = ForestCabinQuality.renderSize(1, 1, 1f, 4)
        assertEquals(16, w2); assertEquals(16, h2)
    }

    @Test
    fun `自适应阈值互不重叠`() {
        assertTrue(ForestCabinQuality.DOWN_FRAME_MS > ForestCabinQuality.UP_FRAME_MS)
        assertFalse(ForestCabinQuality.shouldDowngrade(20.0, 0.0))
        assertTrue(ForestCabinQuality.shouldDowngrade(31.0, 0.0))
        assertFalse("冷却期内不降档", ForestCabinQuality.shouldDowngrade(31.0, 100.0))
        assertFalse(ForestCabinQuality.shouldUpgrade(20.0, 179))
        assertTrue(ForestCabinQuality.shouldUpgrade(20.0, 180))
        assertFalse(ForestCabinQuality.shouldUpgrade(25.0, 200))
    }

    @Test
    fun `forest 包不读取 maxParticles 与枚举标注一致`() {
        val dir = findForestDir()
        val files = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("forest/ 应有源码", files.size >= 12)
        val re = Regex("""(?<![A-Za-z0-9_])maxParticles\b""")
        for (f in files) {
            val code = f.readText().lines().mapNotNull { line ->
                val t = line.trimStart()
                if (t.startsWith("*") || t.startsWith("//")) return@mapNotNull null
                val cut = line.indexOf("//")
                val c = if (cut >= 0) line.substring(0, cut) else line
                if (c.isBlank()) null else c
            }.joinToString("\n")
            assertFalse("${f.name} 读取了 maxParticles ⇒ 枚举必须改 needsParticleBudget = true", re.containsMatchIn(code))
        }
        val settings = findMainFile("java/com/nasmusic/tv/data/model/AppSettings.kt").readText()
        val decl = settings.lineSequence().firstOrNull { it.contains("FOREST_CABIN(") }
            ?: error("AppSettings.kt 找不到 FOREST_CABIN 声明")
        assertTrue("必须 Tier.ADV: $decl", decl.contains("Tier.ADV"))
        assertTrue("needsParticleBudget 必须 false: $decl", decl.contains("needsParticleBudget = false"))
        assertTrue("编号必须 59: $decl", decl.contains("\"59\""))
        assertTrue("中文名必须 林溪木屋: $decl", decl.contains("\"林溪木屋\""))
    }

    private fun findForestDir(): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        repeat(6) {
            val a = File(dir, "app/src/main/java/com/nasmusic/tv/visualizer/forest")
            if (a.isDirectory) return a
            val b = File(dir, "src/main/java/com/nasmusic/tv/visualizer/forest")
            if (b.isDirectory) return b
            dir = dir.parentFile ?: return@repeat
        }
        error("找不到 forest 源码目录")
    }

    private fun findMainFile(rel: String): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        repeat(6) {
            val a = File(dir, "app/src/main/$rel")
            if (a.isFile) return a
            val b = File(dir, "src/main/$rel")
            if (b.isFile) return b
            dir = dir.parentFile ?: return@repeat
        }
        error("找不到 $rel")
    }
}
