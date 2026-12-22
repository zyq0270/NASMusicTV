package com.nasmusic.tv.appwidget

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WidgetSecurityGateTest {
    private val providers = listOf(
        "RemotePlaybackWidgetProvider" to "remote_playback_widget_info",
        "MusicWidget2x2Provider" to "music_widget_2x2_info",
        "MusicWidget4x4Provider" to "music_widget_4x4_info",
    )

    private val layouts = listOf(
        "widget_music_2x2.xml",
        "widget_remote_4x2.xml",
        "widget_music_4x4.xml",
    )

    private fun repoFile(path: String): File =
        File(path).let { if (it.isFile) it else File("../$path") }

    private fun manifest(): String {
        val manifest = repoFile("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.isFile)
        return manifest.readText()
    }

    private fun source(path: String): String {
        val file = repoFile(path)
        assertTrue("missing source ${file.path}", file.isFile)
        return file.readText()
    }

    private fun layout(name: String): String = source("app/src/main/res/layout/$name")

    private fun receiverBlock(source: String, provider: String): String =
        source.substringAfter("android:name=\".appwidget.$provider\"").substringBefore("</receiver>")

    @Test
    fun `manifest exposes only widget update and receivers are not exported`() {
        val source = manifest()
        for ((provider, info) in providers) {
            val receiver = receiverBlock(source, provider)
            assertTrue("$provider receiver not found", receiver.isNotEmpty())

            assertTrue("$provider exported", receiver.contains("android:exported=\"false\""))
            assertTrue(
                "$provider missing APPWIDGET_UPDATE",
                receiver.contains("android.appwidget.action.APPWIDGET_UPDATE"),
            )
            assertFalse("$provider listens to MY_PACKAGE_REPLACED", receiver.contains("android.intent.action.MY_PACKAGE_REPLACED"))
            assertTrue(
                "$provider info resource mismatch",
                receiver.contains("android:resource=\"@xml/$info\""),
            )
            assertFalse(
                "$provider declares an extra android:name=",
                Regex("android:name=\"(?!android\\.appwidget\\.provider\"|android\\.appwidget\\.action\\.APPWIDGET_UPDATE\")[^\"]+\"")
                    .containsMatchIn(receiver),
            )
        }
    }

    @Test
    fun `pending intent flags preserve API 22 compatibility`() {
        val source = source("app/src/main/java/com/nasmusic/tv/appwidget/WidgetIntents.kt")

        assertTrue(source.contains("PendingIntent.FLAG_UPDATE_CURRENT"))
        assertTrue(source.contains("Build.VERSION.SDK_INT >= Build.VERSION_CODES.M"))
        assertTrue(source.contains("PendingIntent.FLAG_IMMUTABLE"))
        assertTrue(source.contains("Intent(context, size.providerClass)"))
        assertTrue(source.contains("Intent(context, MainActivity::class.java)"))
    }

    @Test
    fun `provider uses the shared widget throttle for action updates`() {
        val base = source("app/src/main/java/com/nasmusic/tv/appwidget/BaseMusicWidgetProvider.kt")
        val onReceive = base.substringAfter("override fun onReceive")

        assertTrue("handleExternalAction missing in onReceive", onReceive.contains("handleExternalAction"))
        assertTrue("app.externalPlaybackController.requestWidgetUpdate()" in onReceive)
        assertFalse("RemotePlaybackWidget.updateAll(context)" in onReceive)

        val provider = source("app/src/main/java/com/nasmusic/tv/appwidget/RemotePlaybackWidgetProvider.kt")
        assertTrue(provider.contains("class RemotePlaybackWidgetProvider"))
        assertTrue(provider.contains("WidgetSize.S4x2"))
    }

    @Test
    fun `layouts exclude editable and web views`() {
        for (name in layouts) {
            val layout = layout(name)

            assertFalse("$name contains EditText", layout.contains("EditText"))
            assertFalse("$name contains WebView", layout.contains("WebView"))
            assertTrue("$name is not an android layout", layout.contains("LinearLayout"))
        }
    }

    @Test
    fun `widget image buttons use borderless ripple and no literal tint`() {
        val block = Regex("<ImageButton[\\s\\S]*?(?:/>|</ImageButton>)")
        for (name in layouts) {
            val layout = layout(name)
            val buttons = block.findAll(layout).map { it.value }.toList()
            assertTrue("$name has no ImageButton", buttons.isNotEmpty())

            buttons.forEachIndexed { index, button ->
                assertTrue(
                    "$name ImageButton #$index missing selectableItemBackgroundBorderless",
                    button.contains("android:background=\"?android:attr/selectableItemBackgroundBorderless\""),
                )
                assertFalse(
                    "$name ImageButton #$index uses a literal tint color",
                    Regex("android:tint=\"#").containsMatchIn(button),
                )
            }
        }
    }
}
