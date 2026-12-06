package com.nasmusic.tv.backend.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortTrackPolicyTest {

    private fun judge(
        actual: Long,
        metadata: Long = 0L,
        enabled: Boolean = true,
        network: Boolean = true,
        source: String? = "meting",
        wantsPlay: Boolean = true,
        transition: Boolean = false
    ) = ShortTrackPolicy.shouldReplace(
        enabled = enabled,
        isNetworkSong = network,
        networkSource = source,
        actualDurationMs = actual,
        metadataDurationMs = metadata,
        wantsToPlay = wantsPlay,
        inTransition = transition
    )

    @Test
    fun `60秒阈值边界`() {
        assertTrue(judge(60_000))
        assertFalse(judge(60_001))
        assertFalse(judge(0))
        assertFalse(judge(-1))
        assertFalse(judge(Long.MIN_VALUE))
    }

    @Test
    fun `元数据短时长不再阻断自动替换`() {
        // 试听版的元数据本身可能就是 30s，用户开启开关后仍应尝试替换
        assertTrue(judge(40_000, metadata = 30_000))
        assertTrue(judge(40_000, metadata = 0))
        assertTrue(judge(40_000, metadata = 200_000))
        assertTrue(judge(60_000, metadata = 60_000))
    }

    @Test
    fun `开关暂停电台本地与过渡态一律不触发`() {
        assertFalse(judge(40_000, enabled = false))
        assertFalse(judge(40_000, wantsPlay = false))
        assertFalse(judge(40_000, source = "weather"))
        assertFalse(judge(40_000, network = false))
        assertFalse(judge(40_000, transition = true))
    }
}
