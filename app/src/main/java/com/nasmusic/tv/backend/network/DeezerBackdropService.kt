package com.nasmusic.tv.backend.network

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.nasmusic.tv.util.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Deezer 公开目录接口（免密钥）的艺人图片解析。
 *
 * 只取图片，不碰播放/歌词；任何失败一律返回 null（K歌背景是锦上添花，
 * ⛔ 不许把第三方故障抛到 UI）。解析写成 internal 纯函数以便单测用 fixture 覆盖。
 */
class DeezerBackdropService(
    private val client: OkHttpClient = defaultClient()
) {
    companion object {
        private const val TAG = "DeezerBackdrop"
        private const val BASE_URL = "https://api.deezer.com"

        fun defaultClient(): OkHttpClient = com.nasmusic.tv.util.LegacyTlsTrust.newBuilder()
            .connectTimeout(2_500L, TimeUnit.MILLISECONDS)
            .readTimeout(2_500L, TimeUnit.MILLISECONDS)
            .build()
    }

    data class Result(
        val artistImageUrl: String?,
        val albumCovers: List<String>,
    )

    suspend fun resolve(artistName: String): Result? = withContext(Dispatchers.IO) {
        if (artistName.isBlank()) return@withContext null
        try {
            val query = URLEncoder.encode(artistName.trim(), "UTF-8")
            val id = get("$BASE_URL/search/artist?q=$query&limit=1")
                ?.let { parseFirstArtistId(it) }
                ?: return@withContext null
            val image = get("$BASE_URL/artist/$id")?.let { parseArtistImage(it) }
            val covers = get("$BASE_URL/artist/$id/albums?limit=8")
                ?.let { parseAlbumCovers(it) }.orEmpty()
            if (image == null && covers.isEmpty()) null else Result(image, covers)
        } catch (e: Exception) {
            AppLog.w(TAG, "resolve failed for '$artistName': ${e.message?.take(60)}")
            null
        }
    }

    /**
     * 写真链精简路径：只 search→artist，不拉 albums（§12.3 S2 / §13.2 A26）。
     *
     * 原 [resolve] 是 3 次串行 HTTP，写真链把它包在 2.5s 里容易夭折；写真只需要一张艺人图，
     * 专辑封面属于 ALBUM 档、会被丢弃。⛔ 不改 [resolve]：K 歌背景仍需要 albums 分支。
     */
    suspend fun artistImageUrl(artistName: String): String? = withContext(Dispatchers.IO) {
        if (artistName.isBlank()) return@withContext null
        try {
            val query = URLEncoder.encode(artistName.trim(), "UTF-8")
            val id = get("$BASE_URL/search/artist?q=$query&limit=1")
                ?.let { parseFirstArtistId(it) }
                ?: return@withContext null
            get("$BASE_URL/artist/$id")?.let { parseArtistImage(it) }
        } catch (e: Exception) {
            AppLog.w(TAG, "artistImageUrl failed for '$artistName': ${e.message?.take(60)}")
            null
        }
    }

    private fun get(url: String): String? = try {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "NASMusicTV/1.0")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (response.isSuccessful) response.body?.string() else null
        }
    } catch (e: Exception) {
        AppLog.w(TAG, "request failed: ${e.message?.take(60)}")
        null
    }

    internal fun parseFirstArtistId(body: String): String? {
        val root = asObject(body) ?: return null
        val first = root.get("data")?.takeIf { it.isJsonArray }?.asJsonArray
            ?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return null
        return first.takeIf { it.has("id") && !it.get("id").isJsonNull }
            ?.get("id")?.asString?.takeIf { it.isNotBlank() }
    }

    internal fun parseArtistImage(body: String): String? {
        val root = asObject(body) ?: return null
        // picture_xl 1000×1000；低档只是兜底，K歌背景优先大图
        return str(root, "picture_xl") ?: str(root, "picture_big") ?: str(root, "picture_medium")
    }

    internal fun parseAlbumCovers(body: String): List<String> {
        val root = asObject(body) ?: return emptyList()
        val arr = root.get("data")?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        return arr.mapNotNull { element ->
            val obj = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            str(obj, "cover_xl") ?: str(obj, "cover_big") ?: str(obj, "cover_medium")
        }.distinct()
    }

    private fun asObject(body: String): JsonObject? = runCatching {
        JsonParser.parseString(body).takeIf { it.isJsonObject }?.asJsonObject
    }.getOrNull()

    private fun str(obj: JsonObject, key: String): String? =
        if (obj.has(key) && !obj.get(key).isJsonNull) obj.get(key).asString.takeIf { it.isNotBlank() } else null
}
