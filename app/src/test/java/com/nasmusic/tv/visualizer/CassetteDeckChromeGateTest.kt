package com.nasmusic.tv.visualizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * E56 第三轮对照原型（`docs/archive/cassette-tape.html`）的**画面细节**门禁（V8–V13）。
 *
 * 口径与 `CassetteVuGateTest` 一致：源码文本扫描 + **语句级断言**（⛔ 不用全文否定，
 * 否则 KDoc 里解释「原先少了什么」的那几句会把自己判红）。
 *
 * 为什么要源码门禁而不是截图：这些细节全是「画与不画」的差别（螺丝 / 水印 / 三角指针 /
 * 字族 / 反光层次），渲染器没有可断言的中间状态；而它们一旦被后续改动吞掉，
 * 画面上只表现为「变平了」，肉眼极难在电视上一次看出回归。
 */
class CassetteDeckChromeGateTest {

    private fun source(): String {
        var dir: File? = File(System.getProperty("user.dir"))
        var found: File? = null
        repeat(6) {
            val candidate = File(dir, "app/src/main/java/com/nasmusic/tv/visualizer/renderers")
            if (candidate.isDirectory) {
                found = candidate
                return@repeat
            }
            dir = dir?.parentFile ?: return@repeat
        }
        val file = File(found ?: error("找不到 visualizer/renderers 源码目录"), "CassetteTapeRenderer.kt")
        assertTrue("找不到渲染器源码：${file.absolutePath}", file.isFile)
        val text = file.readText(Charsets.UTF_8)
        assertTrue("源码为空", text.isNotBlank())
        return text
    }

    /** 取出一个函数的函数体（从 `private fun 名字` 到下一个 `private fun `）。 */
    private fun block(src: String, name: String): String {
        val start = src.indexOf("private fun $name")
        assertTrue("找不到函数 $name", start >= 0)
        val next = src.indexOf("private fun ", start + 1)
        return src.substring(start, if (next > 0) next else src.length)
    }

    @Test
    fun `V8 外壳四角螺丝齐全 且舱盖有倒角与斜向高光面`() {
        val s = source()
        // 原型在 (70,58) (930,58) (70,562) (930,562) 四角各一颗，缺一不可。
        val calls = Regex("""bakeScrew\(c, """).findAll(s).count()
        assertEquals("磁带外壳必须有 4 颗螺丝", 4, calls)
        for (pos in listOf("70f, 58f", "930f, 58f", "70f, 562f", "930f, 562f")) {
            assertTrue("缺少螺丝 $pos", s.contains("bakeScrew(c, $pos)"))
        }
        // 螺丝本体必须有径向金属高光与十字槽，⛔ 不是纯色圆点。
        val screw = block(s, "bakeScrew")
        assertTrue("螺丝缺金属径向高光", screw.contains("metalFillPaint"))
        assertTrue("螺丝缺十字槽横线", screw.contains("c.drawLine(-6f, 0f, 6f, 0f, cross)"))
        assertTrue("螺丝缺十字槽竖线", screw.contains("c.drawLine(0f, -6f, 0f, 6f, cross)"))

        // 舱盖层次：外缘暗描边（0xFF08080A / 4f）、内层倒角亮线（0x12FFFFFF）、斜向高光面。
        val shell = block(s, "bakeCassetteShell")
        assertTrue("舱盖缺外缘暗描边", shell.contains("0xFF08080A.toInt()"))
        assertTrue("舱盖缺内层倒角亮线", shell.contains("0x12FFFFFF.toInt()"))
        assertTrue("舱盖缺斜向高光面", shell.contains("shellSheen"))
        assertTrue("高光面必须带渐变而不是纯白", s.contains("0x29FFFFFF.toInt()"))
    }

    @Test
    fun `V9 标签右侧有淡淡的 A 面水印`() {
        val s = source()
        val rows = block(s, "drawLabelRows")
        assertTrue("缺少 A 面水印（原型 fill #c0392b opacity 0.10）",
            s.contains("0x1AC0392B.toInt()"))
        assertTrue("A 面水印必须是 42 号字", s.contains("textSize = 42f"))
        assertTrue("A 面水印必须右对齐到 868、基线 160",
            rows.contains("c.drawText(\"A\", 868f, 160f, sideWatermarkPaint)"))
        // 原型把它排在标签组最后（行字之后）⇒ 必须留在动态层、盖在歌名与艺术家之上。
        assertTrue("A 面水印必须在歌名行之后绘制",
            rows.indexOf("sideWatermarkPaint)") > rows.indexOf("c.drawText(artist"))
        assertFalse("⛔ 水印不得烘焙进底图（会被歌名/艺术家压住）",
            block(s, "bakeCassetteShell").contains("sideWatermarkPaint"))
    }

    @Test
    fun `V10 VU 指针是三角刀片 而不是一条线`() {
        val needle = block(source(), "drawNeedle")
        assertTrue("指针必须是 path 三角刀片（根部左点）", needle.contains("needlePath.moveTo(cx - 3.2f, cy)"))
        assertTrue("指针必须是 path 三角刀片（尖端在 r-12）",
            needle.contains("needlePath.lineTo(cx, cy - r + 12f)"))
        assertTrue("指针必须是 path 三角刀片（闭合）", needle.contains("needlePath.close()"))
        assertFalse("⛔ 指针不得再画成一条直线",
            needle.contains("c.drawLine(cx, cy, cx, cy - r + 10f, needlePaint)"))
        // 轴帽要有描边（原型 circle r=7 fill #c9c4b6 stroke #6b665c）
        assertTrue("轴帽缺描边", needle.contains("pivotRingPaint"))
    }

    @Test
    fun `V11 标签字族是手写斜体 cursive`() {
        val s = source()
        assertTrue("缺少 cursive 手写斜体字族",
            s.contains("Typeface.create(\"cursive\", Typeface.ITALIC)"))
        // 歌名 / 当前曲 / 灰行 / 艺术家当前 / 艺术家灰行 —— 五枚画笔都要套用，
        // 漏一枚就会出现「同一行两种字体」。
        val applied = Regex("""typeface = labelTypeface""").findAll(s).count()
        assertEquals("五枚标签画笔都要套用 labelTypeface", 5, applied)
        // ⚠️ `Typeface.create` 是 Java 平台类型，实测会返回 null（Robolectric 图形桩必现）
        // ⇒ 必须有回落链，否则构造期 NPE、整个效果连兜底画面都出不来。
        assertTrue("字族必须带回退链（Typeface.create 可能返回 null）",
            s.contains("?: Typeface.DEFAULT"))
        assertFalse("⛔ 不得再直接赋给非空属性（会 NPE）",
            Regex("""private val labelTypeface: Typeface = Typeface\.create\(""")
                .containsMatchIn(s))
    }

    @Test
    fun `V12 玻璃反光压在图元之上 且背景是暖色径向底`() {
        val s = source()
        // 窗口高光必须画在卷轴之后（原型在 clip 组内、卷轴之后绘制）
        val reelRight = s.indexOf("drawReel(c, 650f, 335f, 78f, phaseRight, rightTapePaint)")
        val windowGlare = s.indexOf("c.drawPath(windowGlarePath, windowGlarePaint)")
        assertTrue("找不到右卷轴绘制", reelRight > 0)
        assertTrue("找不到窗口高光绘制", windowGlare > 0)
        assertTrue("窗口玻璃高光必须在卷轴之后绘制（否则被卷轴盖住、画面变平）", windowGlare > reelRight)

        // 仓门整体反光必须在磁带局部坐标 restore 之后（= 压住标签与卷轴）
        val restoreAfterLabel = s.indexOf("drawLabelRows(c)")
        val doorGlare = s.indexOf("c.drawPath(doorGlarePath, doorGlarePaint)")
        assertTrue("仓门反光必须在标签之后绘制", doorGlare > restoreAfterLabel)

        // 反光强度按原型：外层 0.18×0.5 ⇒ 0x17；内层窗口 0x2E。⛔ 不得回到烘焙底图里。
        assertTrue("仓门反光强度不对（应为 0x17FFFFFF）", s.contains("0x17FFFFFF.toInt()"))
        assertTrue("窗口反光强度不对（应为 0x2EFFFFFF）", s.contains("0x2EFFFFFF.toInt()"))
        val bake = s.substring(s.indexOf("private fun bakeBase"), s.indexOf("private fun bakeVuDial"))
        assertFalse("反光不得烘焙进底图（会被卷轴盖住）", bake.contains("doorGlarePath"))
        assertFalse("窗口反光不得烘焙进底图", bake.contains("windowGlarePath"))

        // 背景：暖色径向底 + 顶部暖光（原型 body 的两层 radial-gradient）
        assertTrue("背景缺暖色径向底", bake.contains("0xFF413630.toInt()"))
        assertTrue("背景缺顶部暖光", bake.contains("0x21FFD0A0.toInt()"))
        // 表盘底部暖色内透光（原型 #vuGlow）
        val dial = block(s, "bakeVuDial")
        assertTrue("表盘缺暖色内透光", dial.contains("0x4DFFCF7A.toInt()"))
    }

    @Test
    fun `V13 走带是二次曲线双层带体 轴芯细节齐全`() {
        val s = source()
        val tape = block(s, "drawTapePath")
        assertTrue("走带必须是二次曲线", s.contains("quadTo(500f, 476f, 650f, 411f)"))
        assertTrue("走带必须有 15px 暗底", tape.contains("tapeBedPaint"))
        assertTrue("走带必须有 11px 带体", tape.contains("tapeRibbonPaint"))
        assertTrue("15px 暗底宽度丢失", s.contains("strokeWidth = 15f"))
        assertTrue("11px 带体宽度丢失", s.contains("strokeWidth = 11f"))

        val reel = block(s, "drawReel")
        assertTrue("轴芯缺径向高光", reel.contains("hubFillPaint"))
        assertTrue("轴芯缺六组定位爪", reel.contains("hubFeaturePaint") && reel.contains("hubFeatureShadowPaint"))
        assertTrue("轴芯缺四爪", reel.contains("hubClawPaint"))
        assertTrue("轴芯缺高光点", reel.contains("specularPaint"))

        // 按键图标改成 path（⛔ Unicode 字形在电视字库上会缺字或比例失真）
        assertTrue("按键图标必须是 path", s.contains("private fun bakeKeyGlyph"))
        assertFalse("⛔ 不得再用 Unicode 字形当图标", s.contains("\"|◀\""))
        assertFalse("⛔ 不得再用 Unicode 字形当图标", s.contains("\"▶|\""))
    }

    @Test
    fun `负自检 去掉螺丝必须被判红`() {
        val original = source()
        val poisoned = original.replace("bakeScrew(c, 930f, 562f)", "")
        val calls = Regex("""bakeScrew\(c, """).findAll(poisoned).count()
        assertTrue("护栏失效：删掉一颗螺丝后仍被判为 4 颗", calls < 4)
    }
}
