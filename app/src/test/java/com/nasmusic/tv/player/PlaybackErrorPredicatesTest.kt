package com.nasmusic.tv.player

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException

/**
 * 「本地已下载音频文件丢失 ⇒ 在线回退 / 提示重下」判定的单元测试（2026-12-03）。
 *
 * 卸载重装后系统清空 Android/data/<pkg>/files/Music/（正常行为），「导入数据」只还原数据库
 * ⇒ 播放时 FileDataSource 抛 FileNotFoundException(ENOENT)。兜底靠 [isLocalFileMissing]
 * 沿 cause 链识别这一错误，再决定在线回退还是提示跳歌。
 */
class PlaybackErrorPredicatesTest {

    @Test
    fun `detects missing local file in cause chain`() {
        // 真实链：PlaybackException ← ExoPlaybackException ← FileDataSourceException ← FileNotFoundException
        val err = PlaybackException(
            "Source error",
            FileNotFoundException("open failed: ENOENT (No such file or directory)"),
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        )
        assertTrue(err.isLocalFileMissing())
    }

    @Test
    fun `detects missing local file nested deeper in cause chain`() {
        val err = PlaybackException(
            "Source error",
            RuntimeException("wrapped", FileNotFoundException("ENOENT")),
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        )
        assertTrue(err.isLocalFileMissing())
    }

    @Test
    fun `non file errors are not treated as missing local file`() {
        val err = PlaybackException("decode failed", IllegalStateException("boom"), PlaybackException.ERROR_CODE_UNSPECIFIED)
        assertFalse(err.isLocalFileMissing())
    }

    @Test
    fun `null cause is not treated as missing local file`() {
        val err = PlaybackException("generic", null, PlaybackException.ERROR_CODE_UNSPECIFIED)
        assertFalse(err.isLocalFileMissing())
    }
}
