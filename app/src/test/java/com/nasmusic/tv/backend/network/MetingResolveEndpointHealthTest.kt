package com.nasmusic.tv.backend.network

import com.nasmusic.tv.data.model.Song
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 取链链（播放直链 / 歌词）端点健康统计门禁（方案 §4B 收尾）。
 *
 * 搜索链（`searchViaEndpoints`）早已有 `endpointHealth.markSuccess/markFailure`；
 * 本类验证**取链链**同样按「端点维度、每个端点尝试完标记一次」的口径记录：
 * - 端点整条档位链都没拿到直链 ⇒ 记一次 `markFailure`（streak+1 ⇒ DEGRADED）；
 * - 端点任一档拿到直链并返回 ⇒ 记一次 `markSuccess`（清 streak ⇒ HEALTHY）；
 * - 歌词链同口径：正文非空 ⇒ 成功；空 / 异常 ⇒ 失败。
 *
 * ⚠️ **本类不打真实公网**：首选端点 [PRIMARY_PATH] 与 fallback 端点 [FALLBACK_PATH]
 * 是同一台 MockWebServer 的两个路径，端点 fallback 链的两级结构与生产一致，但两端都是本地桩。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MetingResolveEndpointHealthTest {

    private companion object {
        /** 首选端点路径（兼作 baseUrl） */
        const val PRIMARY_PATH = "/api"

        /** fallback 端点路径（兼作 presetEndpoints 唯一元素） */
        const val FALLBACK_PATH = "/api-fallback"
    }

    private lateinit var server: MockWebServer

    /** 每个端点（按路径 key）的 br → 直链；未配置的档位视为不可用（回 `{}`） */
    private var playUrlByEndpoint: Map<String, Map<Int?, String>> = emptyMap()

    /** 每个端点（按路径 key）的歌词正文；空串 ⇒ 视为空结果（失败） */
    private var lyricsByEndpoint: Map<String, String> = emptyMap()

    @Before
    fun setup() {
        playUrlByEndpoint = emptyMap()
        lyricsByEndpoint = emptyMap()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.path ?: ""
                // ⚠️ 先判 fallback：`/api-fallback` 也以 `/api` 开头，判定顺序不能反
                val key = if (url.startsWith(FALLBACK_PATH)) FALLBACK_PATH else PRIMARY_PATH
                val type = Regex("[?&]type=([a-z]+)").find(url)?.groupValues?.get(1)
                return when (type) {
                    "url" -> {
                        val br = Regex("[?&]br=(\\d+)").find(url)?.groupValues?.get(1)?.toIntOrNull()
                        val target = playUrlByEndpoint[key]?.get(br)
                        if (target != null) {
                            MockResponse().setResponseCode(200).setBody("""{"url":"$target"}""")
                        } else {
                            MockResponse().setResponseCode(200).setBody("{}")
                        }
                    }
                    "lrc" -> {
                        val text = lyricsByEndpoint[key]
                        if (!text.isNullOrBlank()) {
                            MockResponse().setResponseCode(200).setBody(text)
                        } else {
                            MockResponse().setResponseCode(200).setBody("")
                        }
                    }
                    else -> MockResponse().setResponseCode(200).setBody("{}")
                }
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private val primaryEndpointBase: String get() = server.url(PRIMARY_PATH).toString().trimEnd('/')
    private val fallbackEndpointBase: String get() = server.url(FALLBACK_PATH).toString().trimEnd('/')

    private fun service() = MetingApiService(
        baseUrlProvider = { primaryEndpointBase },
        serverProvider = { "netease" },
        presetEndpoints = listOf(0 to fallbackEndpointBase)
    )

    private fun song(id: String = "1001") = Song(
        id = "ntwk_meting_$id",
        title = "南方姑娘",
        artist = "赵雷",
        isNetworkSong = true,
        networkSource = "meting",
        networkId = id
    )

    @Test
    fun `取链链全端点失败时两个端点都记失败`() = runBlocking {
        val svc = service()
        val r = svc.resolvePlayUrlDetailed(song(), 320)
        assertNull(r.url)
        assertEquals(
            "首选端点整条档位链失败应记 markFailure（DEGRADED）",
            MetingEndpointHealth.Status.DEGRADED,
            svc.endpointStatus(primaryEndpointBase)
        )
        assertEquals(
            "fallback 端点整条档位链失败应记 markFailure（DEGRADED）",
            MetingEndpointHealth.Status.DEGRADED,
            svc.endpointStatus(fallbackEndpointBase)
        )
    }

    @Test
    fun `取链链命中端点后记成功并清除连败`() = runBlocking {
        val svc = service()
        // 先让两个端点各失败一次（各记一次 markFailure ⇒ DEGRADED）
        svc.resolvePlayUrlDetailed(song(), 320)
        assertEquals(MetingEndpointHealth.Status.DEGRADED, svc.endpointStatus(primaryEndpointBase))
        assertEquals(MetingEndpointHealth.Status.DEGRADED, svc.endpointStatus(fallbackEndpointBase))

        // fallback 端点在 320 档给出直链 ⇒ 取链链应记 markSuccess、清 streak
        playUrlByEndpoint = mapOf(FALLBACK_PATH to mapOf(320 to "https://cdn/fallback-320.mp3"))
        val r = svc.resolvePlayUrlDetailed(song(), 320)
        assertEquals("https://cdn/fallback-320.mp3", r.url)
        assertEquals(
            "命中端点必须记 markSuccess（清 streak ⇒ HEALTHY）",
            MetingEndpointHealth.Status.HEALTHY,
            svc.endpointStatus(fallbackEndpointBase)
        )
        assertEquals(
            "未命中的端点仍保持连败态（DEGRADED）",
            MetingEndpointHealth.Status.DEGRADED,
            svc.endpointStatus(primaryEndpointBase)
        )
    }

    @Test
    fun `歌词链成功与失败都记入健康统计`() = runBlocking {
        val svc = service()
        // 两个端点都回空歌词 ⇒ 各记一次失败
        assertNull(svc.resolveLyrics(song()))
        assertEquals(MetingEndpointHealth.Status.DEGRADED, svc.endpointStatus(primaryEndpointBase))
        assertEquals(MetingEndpointHealth.Status.DEGRADED, svc.endpointStatus(fallbackEndpointBase))

        // fallback 端点给出歌词 ⇒ 记成功、清 streak
        lyricsByEndpoint = mapOf(FALLBACK_PATH to "[00:00.00]南方姑娘 - 赵雷")
        val text = svc.resolveLyrics(song())
        assertEquals("[00:00.00]南方姑娘 - 赵雷", text)
        assertEquals(
            "歌词命中的端点必须记 markSuccess（HEALTHY）",
            MetingEndpointHealth.Status.HEALTHY,
            svc.endpointStatus(fallbackEndpointBase)
        )
        assertEquals(
            "歌词未命中的端点保持连败态（DEGRADED）",
            MetingEndpointHealth.Status.DEGRADED,
            svc.endpointStatus(primaryEndpointBase)
        )
    }
}
