package com.nasmusic.tv.appwidget

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.nasmusic.tv.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 三个规格的 RemoteViews 布局在 API 22 上可 inflate、可套用更新（附录 D.4 的 ID 口径）。
 *
 * ⚠️ 空态（IDLE）不隐藏、不 disable 任何按钮：只把播放键换 `ic_widget_play_idle` 并
 *    用 `setInt(..., "setImageAlpha", 102)` 降透明（§5.6）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [22])
class WidgetApi22Test {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext<Context>()

    private data class LayoutCase(
        val layout: Int,
        val textIds: List<Int>,
        val buttonIds: List<Int>,
        val progressId: Int?,
    )

    private val cases = listOf(
        LayoutCase(
            layout = R.layout.widget_music_2x2,
            textIds = listOf(R.id.widget22_title, R.id.widget22_subtitle),
            buttonIds = listOf(R.id.widget22_favorite, R.id.widget22_play, R.id.widget22_next),
            progressId = null,
        ),
        LayoutCase(
            layout = R.layout.widget_remote_4x2,
            textIds = listOf(R.id.widget42_title, R.id.widget42_subtitle),
            buttonIds = listOf(
                R.id.widget42_favorite,
                R.id.widget42_mode,
                R.id.widget42_prev,
                R.id.widget42_play,
                R.id.widget42_next,
                R.id.widget42_sleep,
            ),
            progressId = R.id.widget42_progress,
        ),
        LayoutCase(
            layout = R.layout.widget_music_4x4,
            textIds = listOf(
                R.id.widget44_title,
                R.id.widget44_subtitle,
                R.id.widget44_lyric,
                R.id.widget44_time_cur,
                R.id.widget44_time_total,
                R.id.widget44_nextup,
            ),
            buttonIds = listOf(
                R.id.widget44_favorite,
                R.id.widget44_prev,
                R.id.widget44_play,
                R.id.widget44_next,
                R.id.widget44_sleep,
                R.id.widget44_mode,
                R.id.widget44_queue,
            ),
            progressId = R.id.widget44_progress,
        ),
    )

    @Test
    fun `idle state keeps every widget button enabled and visible on API 22`() {
        for (case in cases) {
            val views = RemoteViews(context.packageName, case.layout)
            case.textIds.forEach { views.setTextViewText(it, "文本-$it") }
            case.buttonIds.forEach {
                views.setImageViewResource(it, idleIcon(it))
                views.setInt(it, "setImageAlpha", 102)
            }
            case.progressId?.let { views.setProgressBar(it, 1000, 0, false) }

            val root = views.apply(context, FrameLayout(context))
            assertNotNull("root null for layout ${case.layout}", root)

            case.textIds.forEach {
                assertNotNull("missing text view $it", root.findViewById<TextView>(it))
                assertEquals("文本-$it", root.findViewById<TextView>(it).text.toString())
            }

            case.buttonIds.forEach {
                val button = root.findViewById<View>(it)
                assertNotNull("missing button $it", button)

                val image = root.findViewById<ImageView>(it)
                assertNotNull("button $it is not an ImageView", image)
                assertEquals("alpha of $it", 102, image!!.imageAlpha)
                assertEquals("visibility of $it", View.VISIBLE, image.visibility)
            }

            val buttons = collectImageButtons(root)
            assertTrue("no ImageButton in layout ${case.layout}", buttons.isNotEmpty())
            assertEquals("ImageButton count in layout ${case.layout}", case.buttonIds.size, buttons.size)
            buttons.forEach {
                assertTrue("idle ImageButton disabled: ${it.id}", it.isEnabled)
                assertEquals("idle ImageButton hidden: ${it.id}", View.VISIBLE, it.visibility)
            }

            case.progressId?.let { assertNotNull(root.findViewById<View>(it)) }
        }
    }

    @Test
    fun `2x2 cover area can be hidden when the card is compact`() {
        val views = RemoteViews(context.packageName, R.layout.widget_music_2x2).apply {
            setTextViewText(R.id.widget22_title, "歌曲")
            setTextViewText(R.id.widget22_subtitle, "歌手 · 专辑")
            setImageViewResource(R.id.widget22_play, R.drawable.ic_widget_play_idle)
            setViewVisibility(R.id.widget22_cover_area, View.GONE)
        }

        val root = views.apply(context, FrameLayout(context))
        val coverArea = root.findViewById<View>(R.id.widget22_cover_area)

        assertTrue(coverArea is FrameLayout)
        assertEquals(View.GONE, root.findViewById<View>(R.id.widget22_cover_area).visibility)
        assertNotNull(root.findViewById<View>(R.id.widget22_cover_note))
        assertEquals(
            "歌曲",
            root.findViewById<TextView>(R.id.widget22_title).text.toString(),
        )
        collectImageButtons(root).forEach { assertTrue(it.isEnabled) }
    }

    @Test
    fun `2x2 layout exposes every expected id`() {
        val root = RemoteViews(context.packageName, R.layout.widget_music_2x2)
            .apply(context, FrameLayout(context))

        listOf(
            R.id.widget22_cover_area,
            R.id.widget22_title,
            R.id.widget22_subtitle,
            R.id.widget22_cover,
            R.id.widget22_cover_note,
            R.id.widget22_favorite,
            R.id.widget22_play,
            R.id.widget22_next,
        ).forEach { assertNotNull("missing 2x2 id $it", root.findViewById<View>(it)) }
    }

    @Test
    fun `clampTitle truncates by grapheme clusters at 6 and 12 chars`() {
        assertEquals("难舍难分分手", WidgetType.clampTitle("难舍难分分手", 6))
        assertEquals("说好的幸福呢…", WidgetType.clampTitle("说好的幸福呢-周杰伦", 6))
        assertEquals("说好的幸福呢-周杰伦", WidgetType.clampTitle("说好的幸福呢-周杰伦", 12))
        assertNull(WidgetType.clampTitle(null, 6))
        assertNull(WidgetType.clampTitle("   ", 6))
    }

    @Test
    fun `clampTitle keeps emoji clusters intact at the 12 char limit`() {
        val mixed = "晴天" + "\uD83C\uDFB5" + "周杰伦的歌单很长很长的"
        val out = WidgetType.clampTitle(mixed, 12)

        assertEquals("晴天\uD83C\uDFB5周杰伦的歌单很长很…", out)
        assertEquals(14, out!!.length) // 12 个字素簇（emoji 占 2 char）后再加省略号
    }

    @Test
    fun `all widget vector drawables resolve as resources`() {
        val ids = intArrayOf(
            R.drawable.ic_widget_play,
            R.drawable.ic_widget_play_idle,
            R.drawable.ic_widget_pause,
            R.drawable.ic_widget_prev,
            R.drawable.ic_widget_next,
            R.drawable.ic_widget_heart,
            R.drawable.ic_widget_heart_on,
            R.drawable.ic_widget_heart_media,
            R.drawable.ic_widget_heart_media_on,
            R.drawable.ic_widget_repeat,
            R.drawable.ic_widget_repeat_one,
            R.drawable.ic_widget_shuffle,
            R.drawable.ic_widget_timer,
            R.drawable.ic_widget_timer_on,
            R.drawable.ic_widget_queue,
            R.drawable.ic_widget_note,
        )

        assertEquals(16, ids.size)
        ids.forEach { id ->
            assertTrue("resource id $id not registered", id != 0)
            val name = context.resources.getResourceEntryName(id)
            assertTrue("unexpected resource name $name", name.startsWith("ic_widget_"))
        }
    }

    private fun idleIcon(id: Int): Int = when (id) {
        R.id.widget22_play, R.id.widget42_play, R.id.widget44_play -> R.drawable.ic_widget_play_idle
        R.id.widget22_favorite, R.id.widget42_favorite, R.id.widget44_favorite -> R.drawable.ic_widget_heart
        R.id.widget22_next, R.id.widget42_next, R.id.widget44_next -> R.drawable.ic_widget_next
        R.id.widget42_prev, R.id.widget44_prev -> R.drawable.ic_widget_prev
        R.id.widget42_mode, R.id.widget44_mode -> R.drawable.ic_widget_repeat
        R.id.widget42_sleep, R.id.widget44_sleep -> R.drawable.ic_widget_timer
        R.id.widget44_queue -> R.drawable.ic_widget_queue
        else -> R.drawable.ic_widget_note
    }

    private fun collectImageButtons(view: View): List<ImageButton> {
        val out = mutableListOf<ImageButton>()
        if (view is ImageButton) out.add(view)
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                out += collectImageButtons(view.getChildAt(index))
            }
        }
        return out
    }
}
