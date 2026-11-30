package com.nasmusic.tv.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import com.nasmusic.tv.R
import com.nasmusic.tv.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerQueueUriTest {

    private fun newManager(): PlayerManager {
        val context = Mockito.mock(Context::class.java)
        Mockito.`when`(context.applicationContext).thenReturn(context)
        Mockito.`when`(context.packageName).thenReturn("com.nasmusic.tv")
        return PlayerManager(context)
    }

    private var capturedQueue: List<MediaItem>? = null

    private fun newPlayer(): ExoPlayer {
        val player = Mockito.mock(ExoPlayer::class.java)
        Mockito.doAnswer { invocation ->
            capturedQueue = invocation.getArgument(0)
            null
        }.`when`(player).setMediaItems(Mockito.anyList<MediaItem>(), Mockito.anyInt(), Mockito.anyLong())
        return player
    }

    @Test
    fun `未解析的后续曲目使用静音占位而不是空 URI`() {
        val manager = newManager()
        val player = newPlayer()
        manager.setPlayer(player)

        manager.playQueue(
            listOf(
                Song(id = "ready", title = "ready", streamUrl = "https://example.test/ready.mp3"),
                Song(id = "pending", title = "pending", isNetworkSong = true, networkSource = "meting"),
            ),
        )

        val queue = capturedQueue!!
        assertEquals("android.resource://com.nasmusic.tv/${R.raw.player_pending}", queue[1].localConfiguration!!.uri.toString())
        assertNotEquals("", queue[1].localConfiguration!!.uri.toString())
        Mockito.verify(player).prepare()
        Mockito.verify(player).play()
    }

    @Test
    fun `起始曲未解析时装载队列后只请求解析不启动播放器`() {
        val manager = newManager()
        val player = newPlayer()
        manager.setPlayer(player)
        var resolvedIndex = -1
        manager.onNeedResolveStreamUrl = { resolvedIndex = it }

        manager.playQueue(
            listOf(Song(id = "pending", title = "pending", isNetworkSong = true, networkSource = "meting")),
        )

        val queue = capturedQueue!!
        assertEquals("android.resource://com.nasmusic.tv/${R.raw.player_pending}", queue.single().localConfiguration!!.uri.toString())
        assertEquals(0, resolvedIndex)
        Mockito.verify(player, Mockito.never()).prepare()
        Mockito.verify(player, Mockito.never()).play()
    }
}
