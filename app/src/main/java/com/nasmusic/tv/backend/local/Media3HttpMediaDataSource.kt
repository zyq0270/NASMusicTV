package com.nasmusic.tv.backend.local

import android.media.MediaDataSource
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.IOException

/**
 * 把 Media3 的 [DataSource.Factory]（播放同一条 OkHttp 链路：请求头注入 + LegacyTlsTrust 补根）
 * 适配成 [MediaDataSource]，供平台 `MediaExtractor` 通过 HTTP 读取流。
 *
 * 为什么需要：`MediaExtractor.setDataSource(String)` 走平台 HTTP 栈，不会带播放注入的请求头
 * （百度 dlink 需要 `User-Agent: pan.baidu.com` + `Referer`，飞牛等后端需要 `Authorization`）。
 * 用本适配器后，抽样与播放走同一条 HTTP 链路。
 *
 * [MediaDataSource] 自 API 23 才有，因此本类标注 [RequiresApi]（调用方按 SDK 版本分支）。
 */
// UnstableApi 属 androidx @RequiresOptIn 机制，须用 androidx.annotation.OptIn。
@androidx.annotation.OptIn(UnstableApi::class)
@RequiresApi(Build.VERSION_CODES.M)
internal class Media3HttpMediaDataSource(
    private val factory: DataSource.Factory,
    private val uri: Uri,
) : MediaDataSource() {

    private var dataSource: DataSource? = null
    private var opened = false
    private var eof = false
    private var currentPosition = 0L
    private var totalSize = C.LENGTH_UNSET.toLong()

    @Synchronized
    override fun getSize(): Long {
        if (!opened) openAt(0L)
        return totalSize
    }

    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (size == 0) return 0
        if (!opened || eof || position != currentPosition) openAt(position)
        val ds = dataSource ?: throw IOException("Media3HttpMediaDataSource not open")
        val read = ds.read(buffer, offset, size)
        if (read < 0) {
            eof = true
            return -1
        }
        currentPosition += read
        return read
    }

    @Synchronized
    override fun close() {
        closeSource()
        opened = false
        eof = false
        currentPosition = 0L
        totalSize = C.LENGTH_UNSET.toLong()
    }

    /** 关闭当前 DataSource 并在 [position] 处重新打开（Range 由 DataSource 自己发）。 */
    private fun openAt(position: Long) {
        closeSource()
        val ds = factory.createDataSource()
        try {
            val length = ds.open(
                DataSpec.Builder()
                    .setUri(uri)
                    .setPosition(position)
                    .setLength(C.LENGTH_UNSET.toLong())
                    .build()
            )
            dataSource = ds
            opened = true
            eof = false
            currentPosition = position
            totalSize = if (length >= 0L) position + length else C.LENGTH_UNSET.toLong()
        } catch (e: IOException) {
            runCatching { ds.close() }
            throw e
        } catch (e: RuntimeException) {
            runCatching { ds.close() }
            throw e
        }
    }

    private fun closeSource() {
        val ds = dataSource
        dataSource = null
        if (ds != null) runCatching { ds.close() }
    }
}
