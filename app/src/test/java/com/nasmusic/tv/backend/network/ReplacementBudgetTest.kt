package com.nasmusic.tv.backend.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 单次 resolve 的成本预算单测（评估文档参数口径表 / P0-3 / P1-5）。
 *
 * 钉住三件事：
 * 1. 同一条链接（URL 指纹相同）只探一次 —— manager 层与 resolver 层共用缓存；
 * 2. 探测总数（指纹去重后）≤ 3，用尽后按「未知」放行而不是判死；
 * 3. 墙钟预算到点即 expired，供上层停止后续源与候选。
 */
class ReplacementBudgetTest {

    private val urlA = "https://cdn.example.com/a.mp3?id=1&br=320"
    private val urlASigned = "https://cdn.example.com/a.mp3?id=1&br=320&sign=zzz&t=99"
    private val urlB = "https://cdn.example.com/b.mp3?id=2&br=320"
    private val urlC = "https://cdn.example.com/c.mp3?id=3&br=320"
    private val urlD = "https://cdn.example.com/d.mp3?id=4&br=320"

    @Test
    fun `同一指纹只占一次配额且结果可复用`() {
        val b = ReplacementBudget()
        assertNull(b.cachedDuration(urlA))
        assertTrue(b.canProbe(urlA))
        b.recordProbe(urlA, 30_000L)
        // 签名段不同但指纹相同 ⇒ 命中缓存，不再消耗配额
        assertEquals(30_000L, b.cachedDuration(urlASigned))
        assertFalse(b.canProbe(urlASigned))
        assertEquals(1, b.probeCount())
    }

    @Test
    fun `探测总数上限为3_用尽后不再探测`() {
        val b = ReplacementBudget()
        listOf(urlA, urlB, urlC).forEach { b.recordProbe(it, 240_000L) }
        assertEquals(3, b.probeCount())
        assertFalse(b.canProbe(urlD))
        assertNull(b.cachedDuration(urlD))
    }

    @Test
    fun `探测失败也缓存_避免同链接反复重试`() {
        val b = ReplacementBudget()
        b.recordProbe(urlA, -1L)
        assertEquals(-1L, b.cachedDuration(urlA))
        assertFalse(b.canProbe(urlA))
    }

    @Test
    fun `墙钟到点即过期`() {
        var now = 1_000L
        val b = ReplacementBudget(nowMs = { now }, budgetMs = 20_000L)
        assertFalse(b.expired())
        assertEquals(20_000L, b.remainingMs())
        now += 19_999L
        assertFalse(b.expired())
        now += 1L
        assertTrue(b.expired())
        assertEquals(0L, b.remainingMs())
    }

    @Test
    fun `指纹不可解析的链接不占配额`() {
        val b = ReplacementBudget()
        assertTrue(b.canProbe("not a url"))
        b.recordProbe("not a url", 1000L)
        assertEquals(0, b.probeCount())
    }

    @Test
    fun `默认预算与参数口径表一致`() {
        val b = ReplacementBudget()
        assertEquals(BaiduFilenameIdentity.RESOLVE_BUDGET_MS, b.budgetMs)
        assertEquals(20_000L, b.budgetMs)
        assertEquals(3, BaiduFilenameIdentity.MAX_PROBES)
        assertEquals(3_000L, BaiduFilenameIdentity.PROBE_TIMEOUT_MS)
        assertEquals(3_000L, BaiduFilenameIdentity.SEARCH_TIMEOUT_MS)
        assertEquals(3, BaiduFilenameIdentity.MAX_IDENTITIES)
        assertEquals(20, BaiduFilenameIdentity.LOCAL_QUERY_LIMIT)
        // 上界闭合：3 源 × 3s + 3 探测 × 3s = 18s ≤ 20s
        assertTrue(3 * BaiduFilenameIdentity.SEARCH_TIMEOUT_MS +
            BaiduFilenameIdentity.MAX_PROBES * BaiduFilenameIdentity.PROBE_TIMEOUT_MS <= b.budgetMs)
    }
}