package com.nasmusic.tv.visualizer.forest

import com.nasmusic.tv.data.model.VisualizerTheme
import com.nasmusic.tv.visualizer.VisualizerRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * E59 接线门禁：枚举 / 工厂（主源 + 覆盖层）/ 中英字符串 / 效果名册 四处一致（方案 §10.2–§10.5）。
 */
class ForestCabinThemeWiringTest {

    private fun findFile(rel: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            val d = dir ?: return@repeat
            val a = File(d, rel)
            if (a.isFile) return a
            val b = File(d, "app/$rel")
            if (b.isFile) return b
            dir = d.parentFile
        }
        error("找不到 $rel")
    }

    @Test
    fun `枚举字段符合方案`() {
        val t = VisualizerTheme.FOREST_CABIN
        assertEquals("林溪木屋", t.displayName)
        assertEquals(VisualizerTheme.Tier.ADV, t.tier)
        assertEquals("59", t.ordinalLabel)
        assertFalse(t.needsParticleBudget)
        // ordinalLabel 全枚举唯一
        val dup = VisualizerTheme.entries.groupBy { it.ordinalLabel }.filter { it.value.size > 1 }
        assertTrue("ordinalLabel 重复: ${dup.keys}", dup.isEmpty())
    }

    @Test
    fun `渲染器实现接口并覆盖 renderFps`() {
        assertTrue(VisualizerRenderer::class.java.isAssignableFrom(ForestCabinRenderer::class.java))
        val m = ForestCabinRenderer::class.java.getDeclaredMethod("renderFps")
        assertNotNull(m)
        assertEquals(Float::class.javaPrimitiveType, m.returnType)
    }

    @Test
    fun `中英字符串同时存在`() {
        val zh = findFile("src/main/res/values/strings.xml").readText()
        val en = findFile("src/main/res/values-en/strings.xml").readText()
        assertTrue(zh.contains("<string name=\"visualizer_theme_forest_cabin\">林溪木屋</string>"))
        assertTrue(en.contains("<string name=\"visualizer_theme_forest_cabin\">Creekside Cabin</string>"))
    }

    @Test
    fun `主工厂与覆盖层工厂都有分支`() {
        val main = findFile("src/main/java/com/nasmusic/tv/visualizer/VisualizerRendererFactory.kt").readText()
        assertTrue(main.contains("VisualizerTheme.FOREST_CABIN -> ForestCabinRenderer(context)"))
        assertTrue(main.contains("import com.nasmusic.tv.visualizer.forest.ForestCabinRenderer"))
        val overlay = findFile("src/e51-overlay/ovl/app/src/main/java/com/nasmusic/tv/visualizer/VisualizerRendererFactory.kt")
        if (overlay.isFile) {
            val o = overlay.readText()
            assertTrue("覆盖层工厂缺 FOREST_CABIN 分支", o.contains("VisualizerTheme.FOREST_CABIN -> ForestCabinRenderer(context)"))
            assertTrue("覆盖层工厂缺 import", o.contains("import com.nasmusic.tv.visualizer.forest.ForestCabinRenderer"))
        }
    }

    @Test
    fun `原型 HTML 原样内置且渲染器走 WebView`() {
        val doc = findFile("docs/archive/森林溪畔小木屋-threejs.html")
        val asset = findFile("src/main/assets/forest_cabin/index.html")
        assertTrue("assets 缺少原型页面", asset.isFile)
        assertTrue("原型页面与 assets 必须逐字节一致", doc.readBytes().contentEquals(asset.readBytes()))
        val src = findFile("src/main/java/com/nasmusic/tv/visualizer/forest/ForestCabinRenderer.kt").readText()
        assertTrue("渲染器必须走 WebView 完整移植", src.contains("ForestCabinWebView(context, appContext)"))
    }

    @Test
    fun `首帧淡入消黑屏且背景色不透明`() {
        val src = findFile("src/main/java/com/nasmusic/tv/visualizer/forest/ForestCabinWebView.kt").readText()
        // 背景必须是 8 位 ARGB（⛔ 6 位 0xRRGGBB = alpha 0 全透明 ⇒ 首帧前露黑底）。
        assertTrue("背景色必须带不透明 alpha 通道", src.contains("setBackgroundColor(0xFF88B4C5.toInt())"))
        assertTrue("首帧前须隐藏 WebView", src.contains("alpha = 0f"))
        assertTrue("就绪后须淡入", src.contains("animate().alpha(1f)"))
        assertTrue("须有 READY 超时兜底防永久黑屏", src.contains("READY_FALLBACK_MS"))
    }

    @Test
    fun `桥接层实现方案3-2极慢镜头环绕且不额外触发渲染`() {
        val src = findFile("src/main/java/com/nasmusic/tv/visualizer/forest/ForestCabinWebView.kt").readText()
        // 审查 H6：⛔ 不再调 D.setView（原型 setView 内部自带 C1.render，叠页面 e0 与 setTime 会 3 次渲染）
        assertFalse("不得调 D.setView 驱动环绕", src.contains("D.setView("))
        assertTrue("须直接改相机位置", src.contains("cam.position.set(px, py, pz)"))
        assertTrue("须直接改 controls 目标", src.contains("ctl.target.set(tx, ty, tz)"))
        assertTrue("setTime 期间须屏蔽 render 保证整帧只渲染一次", src.contains("setTimeNoRender"))
        assertTrue("方位旋转周期须为 180 s", src.contains("azT:180"))
        assertTrue("仰角周期须为 67 s", src.contains("elT:67"))
        assertTrue("仰角振幅须为 0.015", src.contains("elAmp:0.015"))
        // 2026-12-20 所有者反馈：去掉能量呼吸缩放，方位改连续慢旋转（⛔ 不再是正弦来回摆）
        assertFalse("不得再有能量呼吸缩放 energyPush", src.contains("energyPush"))
        assertFalse("方位不得再用正弦摆动", src.contains("CAM.azAmp"))
        assertTrue("方位须连续旋转", src.contains("CAM.az0 + 2*Math.PI*t/CAM.azT"))
        assertTrue("距离须与能量无关（固定 pre.dist）", src.contains("var dist = pre.dist;"))
        assertTrue("须逐帧调用 orbit", src.contains("orbit(S.t)"))
        // 审查 M2：竖屏/窄画幅三档预设（与 ForestCabinParams.PORTRAIT_PRESETS 逐值一致）
        assertTrue("须有竖屏镜头预设",
            src.contains("aspect < 0.75") && src.contains("aspect < 1.05") && src.contains("aspect < 1.32"))
    }

    @Test
    fun `WebView 安全焦点生命周期与画质门禁`() {
        val web = findFile("src/main/java/com/nasmusic/tv/visualizer/forest/ForestCabinWebView.kt").readText()
        assertTrue("审查 M1：须关掉 file 访问", web.contains("allowFileAccess = false"))
        assertTrue("审查 M1：须关掉 content 访问", web.contains("allowContentAccess = false"))
        assertTrue("审查 M1：须拦截离开资产页的导航", web.contains("shouldOverrideUrlLoading"))
        assertTrue("审查 H5：须禁焦三件套",
            web.contains("isFocusable = false") && web.contains("descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS"))
        assertTrue("审查 M3：须按画质档位调像素比", web.contains("setPixelRatio"))
        assertTrue("审查 L1：rAF 链须 try-finally 兜底", web.contains("finally {") && web.contains("requestAnimationFrame(tick)"))
        assertTrue("审查 L1：lastFps 须 volatile", web.contains("@Volatile"))
        val renderer = findFile("src/main/java/com/nasmusic/tv/visualizer/forest/ForestCabinRenderer.kt").readText()
        assertTrue("审查 H4：detach/exit 须延后 destroy WebView",
            renderer.contains("destroyWebView(") && renderer.contains("handler.post"))
        assertTrue("审查 M3：onEnter 须应用画质档位", renderer.contains("web?.setQuality(quality)"))
    }

    @Test
    fun `效果名册收录 E59`() {
        val list = findFile("docs/visualizer-effects-list.md").readText()
        assertTrue(list.contains("| E59 | FOREST_CABIN | 林溪木屋 |"))
        assertTrue(list.contains("| E58 | RAIN_ON_GLASS | 午夜窗雨 |"))
        assertTrue(list.contains("共 **34** 个效果"))
    }
}
