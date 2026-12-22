package com.nasmusic.tv.appwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 小组件布局与资源的静态门禁（纯资源解析，不需要 Android 运行时）。
 *
 * 口径来源：docs/archive/phone-widget-plan.md §7.10 / 附录 D。
 */
class WidgetLayoutGateTest {
    private val layouts = listOf(
        "widget_music_2x2.xml",
        "widget_remote_4x2.xml",
        "widget_music_4x4.xml",
    )

    private fun repoFile(path: String): File =
        File(path).let { if (it.isFile) it else File("../$path") }

    private fun text(path: String): String {
        val file = repoFile(path)
        assertTrue("missing ${file.path}", file.isFile)
        return file.readText()
    }

    private fun rootTag(xml: String): String {
        val body = if (xml.trimStart().startsWith("<?xml")) xml.substringAfter("?>") else xml
        return body.substringBefore(">")
    }

    private fun colors(resDir: String): Map<String, String> {
        val xml = text("app/src/main/res/$resDir/colors_widget.xml")
        return Regex("<color\\s+name=\"([^\"]+)\"\\s*>([^<]+)</color>")
            .findAll(xml)
            .associate { it.groupValues[1] to it.groupValues[2].trim() }
    }

    private fun dimens(path: String): Map<String, String> {
        val xml = text(path)
        return Regex("<dimen\\s+name=\"([^\"]+)\"\\s*>([^<]+)</dimen>")
            .findAll(xml)
            .associate { it.groupValues[1] to it.groupValues[2].trim() }
    }

    @Test
    fun `widget layouts use framework background id and match parent root`() {
        for (name in layouts) {
            val xml = text("app/src/main/res/layout/$name")
            val root = rootTag(xml)

            assertTrue("$name root missing @android:id/background", root.contains("android:id=\"@android:id/background\""))
            assertTrue("$name root width", root.contains("android:layout_width=\"match_parent\""))
            assertTrue("$name root height", root.contains("android:layout_height=\"match_parent\""))
            assertTrue("$name missing clipToOutline", xml.contains("android:clipToOutline=\"true\""))
            assertTrue(
                "$name missing app_widget_background",
                xml.contains("android:background=\"@drawable/app_widget_background\""),
            )
        }
    }

    @Test
    fun `widget layouts contain no hardcoded colors and no platform media icons`() {
        for (name in layouts) {
            val xml = text("app/src/main/res/layout/$name")

            assertFalse("$name has a literal hex color", Regex("#[0-9A-Fa-f]{3,8}").containsMatchIn(xml))
            assertFalse("$name uses @android:drawable/ic_media", xml.contains("@android:drawable/ic_media"))
            assertFalse("$name uses btn_star_big", xml.contains("btn_star_big"))
        }
    }

    @Test
    fun `2x2 layout exposes the collapsible cover area`() {
        val xml = text("app/src/main/res/layout/widget_music_2x2.xml")

        assertTrue("2x2 missing widget22_cover_area", xml.contains("@+id/widget22_cover_area"))
    }

    @Test
    fun `widget background drawables reference dimen and color resources`() {
        val background = text("app/src/main/res/drawable/app_widget_background.xml")
        assertTrue("app_widget_background missing widget_radius", background.contains("@dimen/widget_radius"))
        assertTrue("app_widget_background missing widget_surface1", background.contains("@color/widget_surface1"))

        val cover = text("app/src/main/res/drawable/bg_widget_cover.xml")
        assertTrue("bg_widget_cover missing widget_inner_radius", cover.contains("@dimen/widget_inner_radius"))
        assertTrue("bg_widget_cover missing widget_surface2", cover.contains("@color/widget_surface2"))
        assertTrue("bg_widget_cover missing widget_hairline", cover.contains("@color/widget_hairline"))
        assertTrue("bg_widget_cover missing 1dp stroke", cover.contains("android:width=\"1dp\""))
    }

    @Test
    fun `day and night widget color tables expose the same widget prefixed keys`() {
        val light = colors("values")
        val dark = colors("values-night")

        assertTrue("values colors_widget has no colors", light.isNotEmpty())
        assertEquals("day and night color keys diverge", light.keys, dark.keys)
        (light.keys + dark.keys).forEach {
            assertTrue("color $it is not widget_ prefixed", it.startsWith("widget_"))
        }
        assertNotEquals(
            "widget_surface1 must differ between day and night",
            light["widget_surface1"],
            dark["widget_surface1"],
        )
        assertEquals("#FFFFFF", light["widget_surface1"])
    }

    @Test
    fun `progress bars use explicit framework style and static drawable`() {
        val layoutPaths = listOf(
            "app/src/main/res/layout/widget_remote_4x2.xml",
            "app/src/main/res/layout/widget_music_4x4.xml",
        )
        for (path in layoutPaths) {
            val xml = text(path)
            assertFalse(
                "$path must not resolve ProgressBar style through a theme attribute",
                xml.contains("?android:attr/progressBarStyleHorizontal"),
            )
            assertTrue(
                "$path missing explicit horizontal ProgressBar style",
                xml.contains("style=\"@android:style/Widget.ProgressBar.Horizontal\""),
            )
            assertTrue(
                "$path missing static widget_progress drawable",
                xml.contains("android:progressDrawable=\"@drawable/widget_progress\""),
            )
            assertFalse("$path must not use progressTint", xml.contains("android:progressTint"))
            assertFalse("$path must not use progressBackgroundTint", xml.contains("android:progressBackgroundTint"))
        }

        val progress = text("app/src/main/res/drawable/widget_progress.xml")
        assertFalse("widget_progress must not reference framework theme attributes", progress.contains("?android:"))
        assertFalse("widget_progress must not reference app theme attributes", progress.contains("?attr/"))
        assertTrue("widget_progress missing widget_hairline", progress.contains("@color/widget_hairline"))
        assertTrue("widget_progress missing widget_primary", progress.contains("@color/widget_primary"))
    }

    @Test
    fun `widget vector drawables keep arc parameters separated for PathParser`() {
        // Android PathParser 按 7 个 float 一组解析 a/A；`a9 9 0 000 18` 这类压缩 flag 写法在桌面会抛
        // Resources$NotFoundException（2026-12-22 手机实测 ic_widget_timer 触发 4x2/4x4 加载失败）。
        val dir = repoFile("app/src/main/res/drawable")
        val vectors = dir.listFiles { file -> file.name.startsWith("ic_widget_") && file.name.endsWith(".xml") }
            ?: error("missing ${dir.path}")
        assertTrue("no widget vector drawables found", vectors.isNotEmpty())
        val number = Regex("-?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")
        val command = Regex("[A-Za-z]")
        for (file in vectors) {
            val xml = file.readText()
            for (match in Regex("android:pathData=\"([^\"]*)\"").findAll(xml)) {
                val path = match.groupValues[1]
                val commands = command.findAll(path).toList()
                for (i in commands.indices) {
                    val cmd = commands[i].value[0]
                    if (cmd != 'a' && cmd != 'A') continue
                    val start = commands[i].range.last + 1
                    val end = if (i + 1 < commands.size) commands[i + 1].range.first else path.length
                    val count = number.findAll(path.substring(start, end)).count()
                    assertTrue(
                        "${file.name} arc '$cmd' has $count numbers (must be a positive multiple of 7): $path",
                        count > 0 && count % 7 == 0,
                    )
                }
            }
        }
    }

    @Test
    fun `widget radius dimens fall back to fixed dp before API 31`() {
        val base = dimens("app/src/main/res/values/dimens_widget.xml")
        assertEquals("16dp", base["widget_radius"])
        assertEquals("8dp", base["widget_inner_radius"])

        val v31 = dimens("app/src/main/res/values-v31/dimens_widget.xml")
        assertEquals("@android:dimen/system_app_widget_background_radius", v31["widget_radius"])
        assertEquals("@android:dimen/system_app_widget_inner_radius", v31["widget_inner_radius"])
    }

    private fun viewAttrs(xml: String, id: String): Map<String, String> {
        val marker = "@+id/$id"
        val idx = xml.indexOf(marker)
        assertTrue("missing $marker", idx >= 0)
        val open = xml.lastIndexOf('<', idx)
        val close = xml.indexOf('>', idx)
        return attrs(xml.substring(open, close))
    }

    private fun attrs(tag: String): Map<String, String> =
        Regex("android:([A-Za-z_]+)=\"([^\"]*)\"")
            .findAll(tag)
            .associate { it.groupValues[1] to it.groupValues[2] }

    private fun coverContainerAttrs(xml: String, coverId: String): Map<String, String> {
        val marker = "@+id/$coverId"
        val idx = xml.indexOf(marker)
        assertTrue("missing $marker", idx >= 0)
        val frameOpen = xml.lastIndexOf("<FrameLayout", idx)
        assertTrue("missing cover FrameLayout around $coverId", frameOpen >= 0)
        val close = xml.indexOf('>', frameOpen)
        return attrs(xml.substring(frameOpen, close))
    }

    @Test
    fun `4x2 and 4x4 cover containers are fixed squares`() {
        val cover42 = coverContainerAttrs(text("app/src/main/res/layout/widget_remote_4x2.xml"), "widget42_cover")
        assertEquals("56dp", cover42["layout_width"])
        assertEquals("56dp", cover42["layout_height"])

        val cover44 = coverContainerAttrs(text("app/src/main/res/layout/widget_music_4x4.xml"), "widget44_cover")
        assertEquals("112dp", cover44["layout_width"])
        assertEquals("112dp", cover44["layout_height"])
    }

    @Test
    fun `4x4 layout exposes a single line lyric row between subtitle and progress`() {
        val xml = text("app/src/main/res/layout/widget_music_4x4.xml")
        val attrs = viewAttrs(xml, "widget44_lyric")

        assertEquals("match_parent", attrs["layout_width"])
        assertEquals("wrap_content", attrs["layout_height"])
        assertEquals("1", attrs["maxLines"])
        assertEquals("end", attrs["ellipsize"])
        assertEquals("gone", attrs["visibility"])
        assertEquals("13sp", attrs["textSize"])
        assertEquals("@color/widget_text_primary", attrs["textColor"])

        val subtitleIdx = xml.indexOf("@+id/widget44_subtitle")
        val lyricIdx = xml.indexOf("@+id/widget44_lyric")
        val progressIdx = xml.indexOf("@+id/widget44_progress")
        assertTrue("lyric row must sit after subtitle", lyricIdx > subtitleIdx)
        assertTrue("lyric row must sit before progress", lyricIdx < progressIdx)
    }
}
