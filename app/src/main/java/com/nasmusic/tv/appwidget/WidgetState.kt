package com.nasmusic.tv.appwidget

import com.nasmusic.tv.data.model.PlayMode
import com.nasmusic.tv.data.model.Song

data class WidgetSnapshot(
    val title: String?,
    val subtitle: String?,
    val isPlaying: Boolean,
    val isFavorite: Boolean,
    val playMode: PlayMode,
    val hasQueue: Boolean,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isLoading: Boolean = false,
    val hasError: Boolean = false,
    val nextTitle: String? = null,
    val sleepTimerActive: Boolean = false,
    val coverKey: String? = null,
    /** 4×4 当前歌词行；无歌词 / 空行 / 切歌瞬间为 null */
    val lyricLine: String? = null,
) {
    val isIdle: Boolean get() = title.isNullOrBlank()
}

object WidgetState {
    fun snapshot(
        song: Song?,
        isPlaying: Boolean,
        isFavorite: Boolean,
        playMode: PlayMode,
        hasQueue: Boolean,
        positionMs: Long = 0L,
        durationMs: Long = 0L,
        isLoading: Boolean = false,
        hasError: Boolean = false,
        nextTitle: String? = null,
        sleepTimerActive: Boolean = false,
        coverKey: String? = null,
        lyricLine: String? = null,
    ): WidgetSnapshot = WidgetSnapshot(
        title = song?.title,
        subtitle = song?.let { listOfNotNull(it.artist, it.album).filter(String::isNotBlank).joinToString(" · ") }
            .takeIf { !it.isNullOrBlank() },
        isPlaying = isPlaying,
        isFavorite = isFavorite,
        playMode = playMode,
        hasQueue = hasQueue,
        positionMs = positionMs,
        durationMs = durationMs,
        isLoading = isLoading,
        hasError = hasError,
        nextTitle = nextTitle,
        sleepTimerActive = sleepTimerActive,
        coverKey = coverKey,
        lyricLine = lyricLine,
    )

    /** 0..1000；dur<=0 返回 0；pos 越界钳制 */
    fun progressPermille(posMs: Long, durMs: Long): Int =
        if (durMs <= 0L) 0 else ((posMs.coerceIn(0L, durMs) * 1000L) / durMs).toInt()

    /** 单曲 / 空队列返回 null（4×4 显示「下一首：—」）；负索引也安全取模 */
    fun nextTitle(queue: List<Song>, currentIndex: Int): String? {
        if (queue.size <= 1) return null
        val nextIndex = Math.floorMod(currentIndex + 1, queue.size)
        return queue[nextIndex].title
    }

    /** 与播放页 T1 一致：SEQUENTIAL/REPEAT_ALL -> repeat，REPEAT_ONE -> repeat_one，SHUFFLE -> shuffle */
    fun modeIconKey(playMode: PlayMode): String = when (playMode) {
        PlayMode.SHUFFLE -> "shuffle"
        PlayMode.REPEAT_ONE -> "repeat_one"
        else -> "repeat"
    }

    fun formatTime(ms: Long): String {
        val s = (ms.coerceAtLeast(0L) / 1000L).toInt()
        return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
    }

    fun coverKey(song: Song): String = song.id + "|" + (song.coverUrl ?: "")
}
