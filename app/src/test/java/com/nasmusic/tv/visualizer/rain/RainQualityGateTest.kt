package com.nasmusic.tv.visualizer.rain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 门禁 **G-6**（方案 §10.2）：E58 的档位与常量自证。
 *
 * 两个判据都是**可核对的事实**，不是观感分类：
 * 1. `RainConst` 里的六个关键常量必须以**语句级字面量**存在（测试扫源码，⛔ 不重写公式）；
 * 2. 渲染器**不读** `ctx.quality.maxParticles`，与枚举上的 `needsParticleBudget = false` 一致。
 *
 * ⚠️ 为什么这条要在**源码层**断言：900 滴是常量池，一旦有人「顺手」改成读粒子预算，
 * 枚举标注就成了错的 —— 而 `ParticleBudgetGateTest` 的扫描根只覆盖 `renderers` / `photo`，
 * 扫不到独立包 `rain/`（方案 §九 #8 的落点选择），⇒ 由本用例补上这段盲区。
 */
class RainQualityGateTest {

    private fun mainSrc(rel: String): File {
        var dir = File(System.getProperty("user.dir"))
        repeat(6) {
            val cand = File(dir, "app/src/main/$rel")
            if (cand.isFile) return cand
            val cand2 = File(dir, "src/main/$rel")
            if (cand2.isFile) return cand2
            dir = dir.parentFile ?: return@repeat
        }
        error("找不到源码：$rel（user.dir=${System.getProperty("user.dir")}）")
    }

    private val requiredConstants = listOf(
        "const val MAXD = 900",
        "const val RSLIDE = 8.4",
        "const val RMAX = 22.0",
        "const val K = 0.62",
        "const val BGS = 2",
        "const val FOGS = 4",
    )

    private fun missing(text: String): List<String> = requiredConstants.filter { !text.contains(it) }

    /**
     * 剥掉 Kotlin 注释：`//` 之后截断、`*` 开头的续行整行丢弃。
     * 口径与 `ParticleBudgetGateTest.codeLine` 一致（KDoc 里的说明不算「读取」）。
     */
    private fun stripComments(text: String): String = text.lines().mapNotNull { line ->
        val t = line.trimStart()
        if (t.startsWith("*") || t.startsWith("//")) return@mapNotNull null
        val cut = line.indexOf("//")
        val code = if (cut >= 0) line.substring(0, cut) else line
        if (code.isBlank()) null else code
    }.joinToString("\n")

    @Test
    fun `六个关键常量以语句级字面量存在`() {
        val text = mainSrc("java/com/nasmusic/tv/visualizer/rain/RainConst.kt").readText()
        assertEquals("RainConst 缺常量：${missing(text)}", emptyList<String>(), missing(text))
        // 三个易被「顺手规整」的点单独钉住：RSLIDE 不是整数、RMAX / K 是小数
        assertTrue("RSLIDE 必须是 8.4（规整成 8 会改滑落时机）", text.contains("RSLIDE = 8.4"))
        assertTrue("RMAX 必须是 22", text.contains("RMAX = 22.0"))
        assertTrue("K 必须是 0.62", text.contains("K = 0.62"))
    }

    @Test
    fun `渲染器不读取粒子预算，与枚举标注一致`() {
        val renderer = mainSrc("java/com/nasmusic/tv/visualizer/rain/RainOnGlassRenderer.kt").readText()
        val physics = mainSrc("java/com/nasmusic/tv/visualizer/rain/RainPhysics.kt").readText()
        val drops = mainSrc("java/com/nasmusic/tv/visualizer/rain/RainDrops.kt").readText()
        for ((name, text) in listOf(
            "RainOnGlassRenderer" to renderer,
            "RainPhysics" to physics,
            "RainDrops" to drops,
        )) {
            // ⚠️ 必须先剥掉注释：KDoc 里写着「⛔ 不读 `ctx.quality.maxParticles`」，
            // 直接全文扫描会把**那句说明**当成读取（ParticleBudgetGateTest 同款处理）。
            assertFalse(
                "$name 读取了 maxParticles ⇒ 枚举必须改 needsParticleBudget = true（本效果是常量池）",
                Regex("""(?<![A-Za-z0-9_])maxParticles\b""").containsMatchIn(stripComments(text)),
            )
        }

        // 枚举标注：Tier.ADV + needsParticleBudget = false + 编号 "58"
        val settings = mainSrc("java/com/nasmusic/tv/data/model/AppSettings.kt").readText()
        val decl = settings.lineSequence().firstOrNull { it.contains("RAIN_ON_GLASS(") }
            ?: error("AppSettings.kt 里找不到 RAIN_ON_GLASS 枚举声明")
        assertTrue("必须是 Tier.ADV：$decl", decl.contains("Tier.ADV"))
        assertTrue("needsParticleBudget 必须是 false：$decl", decl.contains("needsParticleBudget = false"))
        assertTrue("占位编号必须是 58：$decl", decl.contains("\"58\""))
    }

    @Test
    fun `三档画质参数互不相同且 DPR 不超原型口径`() {
        val high = RainQuality.of(com.nasmusic.tv.data.model.VisualQuality.HIGH)
        val medium = RainQuality.of(com.nasmusic.tv.data.model.VisualQuality.MEDIUM)
        val low = RainQuality.of(com.nasmusic.tv.data.model.VisualQuality.LOW)
        assertEquals("HIGH 的 DPR 上限照抄原型的 min(2, devicePixelRatio)", 2f, high.dprCap, 0f)
        assertEquals("HIGH 池上限 = 原型 MAXD", 900, high.poolLimit)
        assertTrue(medium.dprCap < high.dprCap)
        assertTrue(medium.poolLimit < high.poolLimit)
        assertTrue(low.dprCap < medium.dprCap)
        assertTrue(low.poolLimit < medium.poolLimit)
        assertTrue("sweep 周期随档位变长", low.sweepMin > high.sweepMin && low.sweepMax > high.sweepMax)
        assertFalse("LOW 跳过噪点层", low.noise)
        assertTrue(high.noise)
    }

    /**
     * **负向自证**：把 `MAXD` 改成别的值 ⇒ 常量判据必须挂。
     *
     * ⚠️ 没有这一条，「六个常量都在」可能只是「两边都空」的空转（方案 §八 的负向自证规矩）。
     */
    @Test
    fun `负向自证：改掉常量后判据必须报缺`() {
        val text = mainSrc("java/com/nasmusic/tv/visualizer/rain/RainConst.kt").readText()
        val broken = text.replace("const val MAXD = 900", "const val MAXD = 300")
        assertEquals(
            "改掉 MAXD 后应当恰好缺这一条",
            listOf("const val MAXD = 900"),
            missing(broken),
        )
    }
}