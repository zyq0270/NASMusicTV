package com.nasmusic.tv.backend.network

import com.nasmusic.tv.data.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * N6（code review 二轮）：协程取消不得被吞成端点健康失败。
 *
 * 快速切歌会取消在途的取链协程；取消异常若被取链 catch 吞掉，会被记成
 * `endpointHealth.markFailure`（单端点连败 3 次 ⇒ 冷却 5 分钟），几轮快切
 * 就能把所有端点误标 DISABLED。判据：
 * - 取消异常必须原样向上传播；
 * - 端点健康统计不得因取消记失败（取消后 status 仍是 HEALTHY）。
 *
 * 注入点用 [PlayabilityProbe]（§3.8 约定「单测全部用假探测、不打网络」）：
 * 探测发生在 302 跟链判据处，取链 catch 的内容正是该端点的失败统计来源。
 * 同一注入点回放 DEAD 判定作**负向自证**——证明 HEALTHY 不是注入点根本没被走到。
 *
 * ⚠️ 本类不打真实公网：MockWebServer 对所有请求回 302 + 公网形状的 Location。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MetingCancellationHealthTest {

    private lateinit var server: MockWebServer

    private val endpointBase: String
        get() = server.url("/api").toString().trimEnd('/')

    @Before
    fun setup() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                // 302 + Location ⇒ fromRedirect=true ⇒ 会调用注入的 probe（在那里抛取消）
                return MockResponse().setResponseCode(302)
                    .addHeader("Location", "https://cdn.example.com/track.mp3")
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun service(probe: PlayabilityProbe) = MetingApiService(
        baseUrlProvider = { endpointBase },
        serverProvider = { "netease" },
        probe = probe,
        presetEndpoints = emptyList(),
    )

    private fun song(id: String = "1001") = Song(
        id = "ntwk_meting_$id",
        title = "南方姑娘",
        artist = "赵雷",
        isNetworkSong = true,
        networkSource = NetworkSongId.METING_SOURCE,
        networkId = id,
    )

    @Test
    fun `取消异常原样传播且不记端点失败`() {
        val svc = service(probe = object : PlayabilityProbe {
            override fun probe(url: String): Playability = throw CancellationException("快速切歌")
        })
        val outcome = runCatching {
            runBlocking { svc.resolvePlayUrlDetailed(song(), 320) }
        }
        assertTrue(
            "取消必须向上传播，实际异常=${outcome.exceptionOrNull()}",
            outcome.exceptionOrNull() is CancellationException
        )
        assertEquals(
            "取消不得记成端点失败（否则几轮快切就把端点误标 DISABLED）",
            MetingEndpointHealth.Status.HEALTHY,
            svc.endpointStatus(endpointBase)
        )
    }

    @Test
    fun `同一注入点回放 DEAD 仍按既有口径记失败`() {
        // 负向自证：上一条断言的 HEALTHY 必须依赖「取消被重抛」这个新行为，
        // 而不是 probe 注入点根本没被走到——换成 DEAD 判定，端点必须真的 DEGRADED。
        val svc = service(probe = object : PlayabilityProbe {
            override fun probe(url: String): Playability = Playability.DEAD
        })
        runBlocking { svc.resolvePlayUrlDetailed(song(), 320) }
        assertEquals(
            MetingEndpointHealth.Status.DEGRADED,
            svc.endpointStatus(endpointBase)
        )
    }
}
