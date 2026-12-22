package com.nasmusic.tv.lyrics

import androidx.annotation.VisibleForTesting
import com.nasmusic.tv.data.model.Lyrics

/**
 * 进程级「当前歌词」快照，供桌面小组件等非 Compose 消费者同步读取。
 *
 * 写入方是 `MainViewModel`（监听 `_currentLyrics`，切歌 / 歌词加载完成 / 切换来源时更新）；
 * 读取方只需给出当前歌曲 id 与播放位置，不触发网络或磁盘 IO。
 * 歌词本身按 `songId` 绑定，读取时校验 songId，避免切歌瞬间把上一首歌词挂到新歌上。
 */
object CurrentLyricsStore {
    @Volatile
    private var current: Lyrics? = null

    fun update(lyrics: Lyrics?) {
        current = lyrics
    }

    fun current(): Lyrics? = current

    /**
     * 返回 [songId] 在 [positionMs] 时应显示的当前歌词行。
     *
     * 无歌词、songId 不匹配、尚未到首行时间、或当前行为清屏空行（`[mm:ss.xx]` 后无文字）时返回 null，
     * 由调用方决定隐藏该行或回退。
     */
    fun lineFor(songId: String?, positionMs: Long): String? {
        val lyrics = current ?: return null
        if (songId == null || lyrics.songId != songId) return null
        val index = LrcParser.getCurrentLineIndex(lyrics, positionMs)
        if (index < 0) return null
        return lyrics.lines.getOrNull(index)?.text?.trim()?.takeIf { it.isNotEmpty() }
    }

    @VisibleForTesting
    fun resetForTest() {
        current = null
    }
}
