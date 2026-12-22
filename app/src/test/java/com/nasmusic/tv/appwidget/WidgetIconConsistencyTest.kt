package com.nasmusic.tv.appwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 小组件图标 / 预览图的静态一致性门禁（纯资源）。
 *
 * 基准 pathData 取自 docs/archive/phone-widget-plan.md 附录 D.3（Material Icons Filled 24dp）；
 * 小数已按 lint `InvalidVectorPath` 要求补前导 0（如 `-.1` → `-0.1`、`.81` → `0.81`），几何形状不变。
 */
class WidgetIconConsistencyTest {
    private val layouts = listOf(
        "widget_music_2x2.xml",
        "widget_remote_4x2.xml",
        "widget_music_4x4.xml",
    )

    private val expectedIconNames = setOf(
        "ic_widget_play",
        "ic_widget_play_idle",
        "ic_widget_pause",
        "ic_widget_prev",
        "ic_widget_next",
        "ic_widget_heart",
        "ic_widget_heart_on",
        "ic_widget_heart_media",
        "ic_widget_heart_media_on",
        "ic_widget_repeat",
        "ic_widget_repeat_one",
        "ic_widget_shuffle",
        "ic_widget_timer",
        "ic_widget_timer_on",
        "ic_widget_queue",
        "ic_widget_note",
    )

    private val playPath = "M8 5v14l11-7z"
    private val pausePath = "M6 19h4V5H6v14zm8-14v14h4V5h-4z"
    private val prevPath = "M6 6h2v12H6zm3.5 6l8.5 6V6z"
    private val nextPath = "M6 18l8.5-6L6 6v12zM16 6v12h2V6h-2z"
    private val heartPath = "M16.5 3c-1.74 0-3.41 0.81-4.5 2.09C10.91 3.81 9.24 3 7.5 3 4.42 3 2 5.42 2 8.5c0 3.78 3.4 6.86 8.55 11.54L12 21.35l1.45-1.32C18.6 15.36 22 12.28 22 8.5 22 5.42 19.58 3 16.5 3zm-4.4 15.55l-0.1 0.1-0.1-0.1C7.14 14.24 4 11.39 4 8.5 4 6.5 5.5 5 7.5 5c1.54 0 3.04 0.99 3.57 2.36h1.87C13.46 5.99 14.96 5 16.5 5c2 0 3.5 1.5 3.5 3.5 0 2.89-3.14 5.74-7.9 10.05z"
    private val heartOnPath = "M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41 0.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z"
    private val repeatPath = "M7 7h10v3l4-4-4-4v3H5v6h2V7zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2v4z"
    private val repeatOnePath = "M7 7h10v3l4-4-4-4v3H5v6h2V7zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2v4zm-4-2V9h-1l-2 1v1h1.5v4H13z"
    private val shufflePath = "M10.59 9.17L5.41 4 4 5.41l5.17 5.17 1.42-1.41zM14.5 4l2.04 2.04L4 18.59 5.41 20 17.96 7.46 20 9.5V4h-5.5zm0.33 9.41l-1.41 1.41 3.13 3.13L14.5 20H20v-5.5l-2.04 2.04-3.13-3.13z"
    private val timerPath = "M22 5.72l-4.6-3.86-1.29 1.53 4.6 3.86L22 5.72zM7.88 3.39L6.6 1.86 2 5.71l1.29 1.53 4.59-3.85zM12.5 8v4.75l4.25 2.52 0.75-1.24-3.5-2.08V8h-1.5zM12 4a9 9 0 0 0 0 18 9 9 0 0 0 0-18zm0 16c-3.87 0-7-3.13-7-7s3.13-7 7-7 7 3.13 7 7-3.13 7-7 7z"
    private val queuePath = "M15 6H3v2h12V6zm0 4H3v2h12v-2zM3 16h8v-2H3v2zM17 6v8.18c-0.31-0.11-0.65-0.18-1-0.18-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3V8h3V6h-5z"
    private val notePath = "M12 3v10.55c-0.59-0.34-1.27-0.55-2-0.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z"

    private fun repoFile(path: String): File =
        File(path).let { if (it.exists()) it else File("../$path") }

    private fun text(path: String): String {
        val file = repoFile(path)
        assertTrue("missing ${file.path}", file.isFile)
        return file.readText()
    }

    private fun drawableDir(): File {
        val dir = repoFile("app/src/main/res/drawable")
        assertTrue("missing ${dir.path}", dir.isDirectory)
        return dir
    }

    @Test
    fun `layouts never reference platform media or star drawables`() {
        for (name in layouts) {
            val xml = text("app/src/main/res/layout/$name")

            assertFalse("$name uses @android:drawable/ic_media", xml.contains("@android:drawable/ic_media"))
            assertFalse("$name uses btn_star_big", xml.contains("btn_star_big"))
        }
    }

    @Test
    fun `widget vector drawables are complete and use viewport 24`() {
        val names = drawableDir().listFiles()
            ?.map { it.name }
            ?.filter { it.startsWith("ic_widget_") && it.endsWith(".xml") }
            ?.map { it.removeSuffix(".xml") }
            ?.toSet()
            ?: emptySet()
        assertEquals("unexpected set of ic_widget_ vector drawables", expectedIconNames, names)

        for (name in expectedIconNames) {
            val xml = text("app/src/main/res/drawable/$name.xml")

            assertTrue("$name viewportWidth", xml.contains("android:viewportWidth=\"24\""))
            assertTrue("$name viewportHeight", xml.contains("android:viewportHeight=\"24\""))
        }
    }

    @Test
    fun `widget vector drawables only use widget color resources as fillColor`() {
        for (name in expectedIconNames) {
            val xml = text("app/src/main/res/drawable/$name.xml")
            val fills = Regex("android:fillColor=\"([^\"]*)\"").findAll(xml).map { it.groupValues[1] }.toList()

            assertTrue("$name has no fillColor", fills.isNotEmpty())
            fills.forEach { fill ->
                assertFalse("$name uses literal fillColor $fill", fill.startsWith("#"))
                assertTrue(
                    "$name fillColor $fill is not a @color/widget_ resource",
                    Regex("^@color/widget_[a-z0-9_]+$").matches(fill),
                )
            }
        }
    }

    @Test
    fun `music note placeholder is half transparent`() {
        val xml = text("app/src/main/res/drawable/ic_widget_note.xml")

        assertTrue("ic_widget_note missing fillAlpha 0.5", xml.contains("android:fillAlpha=\"0.5\""))
    }

    @Test
    fun `widget vector pathData matches the Appendix D3 baseline`() {
        val expected = listOf(
            "ic_widget_play" to playPath,
            "ic_widget_play_idle" to playPath,
            "ic_widget_pause" to pausePath,
            "ic_widget_prev" to prevPath,
            "ic_widget_next" to nextPath,
            "ic_widget_heart" to heartPath,
            "ic_widget_heart_on" to heartOnPath,
            "ic_widget_heart_media" to heartPath,
            "ic_widget_heart_media_on" to heartOnPath,
            "ic_widget_repeat" to repeatPath,
            "ic_widget_repeat_one" to repeatOnePath,
            "ic_widget_shuffle" to shufflePath,
            "ic_widget_timer" to timerPath,
            "ic_widget_timer_on" to timerPath,
            "ic_widget_queue" to queuePath,
            "ic_widget_note" to notePath,
        )

        for ((name, path) in expected) {
            val xml = text("app/src/main/res/drawable/$name.xml")
            val paths = Regex("android:pathData=\"([^\"]*)\"").findAll(xml).map { it.groupValues[1] }.toList()

            assertEquals("$name pathData count", 1, paths.size)
            assertEquals("$name pathData drift", path, paths[0])
        }
    }

    @Test
    fun `widget preview png files decode with the expected pixel sizes`() {
        val expected = listOf(
            "app/src/main/res/drawable/widget_preview_2x2.png" to (608 to 608),
            "app/src/main/res/drawable/widget_preview_4x2.png" to (1216 to 608),
            "app/src/main/res/drawable/widget_preview_4x4.png" to (1216 to 1216),
            "app/src/main/res/drawable-night/widget_preview_2x2.png" to (608 to 608),
        )

        for ((path, size) in expected) {
            val file = repoFile(path)
            assertTrue("missing $path", file.isFile)
            val bytes = file.readBytes()
            // PNG 头 + IHDR：8 字节签名 + 4 字节长度 + 4 字节 "IHDR"，随后 width / height 各 4 字节大端。
            assertTrue("$path png signature", bytes.size >= 24 && bytes[0].toInt() == 0x89.toByte().toInt() &&
                bytes[1].toInt() == 0x50 && bytes[2].toInt() == 0x4E && bytes[3].toInt() == 0x47)
            val width = pngInt(bytes, 16)
            val height = pngInt(bytes, 20)
            assertEquals("$path width", size.first, width)
            assertEquals("$path height", size.second, height)
        }
    }

    private fun pngInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
}
