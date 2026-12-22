package com.nasmusic.tv.appwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 三个 `appwidget-provider` 描述文件的静态门禁（纯资源）：格数 / 最小尺寸 / resizeMode /
 * updatePeriodMillis / previewLayout / previewImage 与 §5.1 规格表一致。
 */
class WidgetSeriesGateTest {
    private data class Spec(
        val info: String,
        val minWidth: String,
        val minHeight: String,
        val targetCellWidth: String,
        val targetCellHeight: String,
        val layout: String,
        val description: String,
        val preview: String,
    )

    private val specs = listOf(
        Spec(
            info = "remote_playback_widget_info",
            minWidth = "300dp",
            minHeight = "120dp",
            targetCellWidth = "4",
            targetCellHeight = "2",
            layout = "widget_remote_4x2",
            description = "@string/widget_4x2_description",
            preview = "@drawable/widget_preview_4x2",
        ),
        Spec(
            info = "music_widget_2x2_info",
            minWidth = "120dp",
            minHeight = "120dp",
            targetCellWidth = "2",
            targetCellHeight = "2",
            layout = "widget_music_2x2",
            description = "@string/widget_2x2_description",
            preview = "@drawable/widget_preview_2x2",
        ),
        Spec(
            info = "music_widget_4x4_info",
            minWidth = "300dp",
            minHeight = "280dp",
            targetCellWidth = "4",
            targetCellHeight = "4",
            layout = "widget_music_4x4",
            description = "@string/widget_4x4_description",
            preview = "@drawable/widget_preview_4x4",
        ),
    )

    private fun repoFile(path: String): File =
        File(path).let { if (it.isFile) it else File("../$path") }

    private fun text(path: String): String {
        val file = repoFile(path)
        assertTrue("missing ${file.path}", file.isFile)
        return file.readText()
    }

    private fun attributes(xml: String): Map<String, String> =
        Regex("android:([A-Za-z]+)=\"([^\"]*)\"")
            .findAll(xml)
            .associate { it.groupValues[1] to it.groupValues[2] }

    @Test
    fun `widget info files match the spec table`() {
        for (spec in specs) {
            val attrs = attributes(text("app/src/main/res/xml/${spec.info}.xml"))
            val label = spec.info

            assertEquals("$label minWidth", spec.minWidth, attrs["minWidth"])
            assertEquals("$label minHeight", spec.minHeight, attrs["minHeight"])
            assertEquals("$label targetCellWidth", spec.targetCellWidth, attrs["targetCellWidth"])
            assertEquals("$label targetCellHeight", spec.targetCellHeight, attrs["targetCellHeight"])
            assertEquals("$label initialLayout", "@layout/${spec.layout}", attrs["initialLayout"])
            assertEquals("$label previewLayout", "@layout/${spec.layout}", attrs["previewLayout"])
            assertEquals("$label description", spec.description, attrs["description"])
            assertEquals("$label previewImage", spec.preview, attrs["previewImage"])
            assertEquals("$label resizeMode", "none", attrs["resizeMode"])
            assertEquals("$label updatePeriodMillis", "43200000", attrs["updatePeriodMillis"])
            assertEquals("$label widgetCategory", "home_screen", attrs["widgetCategory"])
        }
    }

    @Test
    fun `widget preview png files exist with a png signature`() {
        for (name in listOf("widget_preview_2x2.png", "widget_preview_4x2.png", "widget_preview_4x4.png")) {
            val file = repoFile("app/src/main/res/drawable/$name")
            assertTrue("missing drawable/$name", file.isFile)

            val bytes = ByteArray(4)
            val read = file.inputStream().use { it.read(bytes) }
            assertEquals("$name shorter than 4 bytes", 4, read)
            assertEquals("$name is not a png", listOf(0x89, 0x50, 0x4E, 0x47), bytes.map { it.toInt() and 0xFF })
        }
        assertTrue(
            "missing drawable-night/widget_preview_2x2.png",
            repoFile("app/src/main/res/drawable-night/widget_preview_2x2.png").isFile,
        )
    }

    @Test
    fun `widget size enum keeps its cover pixel and capability matrix`() {
        assertEquals(3, WidgetSize.entries.size)

        assertEquals(384, WidgetSize.S2x2.coverPx)
        assertEquals(192, WidgetSize.S4x2.coverPx)
        assertEquals(288, WidgetSize.S4x4.coverPx)

        assertFalse(WidgetSize.S2x2.hasProgress)
        assertTrue(WidgetSize.S4x2.hasProgress)
        assertTrue(WidgetSize.S4x4.hasProgress)

        assertFalse(WidgetSize.S2x2.hasNextUp)
        assertFalse(WidgetSize.S4x2.hasNextUp)
        assertTrue(WidgetSize.S4x4.hasNextUp)
    }
}
