package com.nasmusic.tv.backend.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Meting 端点健康统计门禁（方案 §4B）：单级 3 次失败 / 5 分钟冷却，用户选中项恒第一。 */
class MetingEndpointHealthTest {

    private var now = 0L
    private val health = MetingEndpointHealth { now }

    @Test
    fun threeFailuresCooldownOnlyThatEndpoint() {
        repeat(2) { health.markFailure("a") }
        assertTrue(health.isHealthy("a"))
        health.markFailure("a")
        assertFalse(health.isHealthy("a"))
        assertTrue("其它端点不受影响", health.isHealthy("b"))

        now += MetingEndpointHealth.COOLDOWN_MS + 1
        assertTrue("冷却到期自动恢复", health.isHealthy("a"))
    }

    @Test
    fun successClearsStreak() {
        health.markFailure("a")
        health.markFailure("a")
        health.markSuccess("a")
        health.markFailure("a")
        assertTrue(health.isHealthy("a"))
    }

    @Test
    fun statusOfReflectsThreeTiers() {
        assertEquals(MetingEndpointHealth.Status.HEALTHY, health.statusOf("n"))
        health.markFailure("d")
        assertEquals(MetingEndpointHealth.Status.DEGRADED, health.statusOf("d"))
        health.markFailure("c")
        health.markFailure("c")
        health.markFailure("c")
        assertEquals(MetingEndpointHealth.Status.COOLDOWN, health.statusOf("c"))
        now += MetingEndpointHealth.COOLDOWN_MS + 1
        assertEquals(MetingEndpointHealth.Status.HEALTHY, health.statusOf("c"))
    }

    @Test
    fun currentAlwaysFirstThenHealthyFirst() {
        health.markFailure("b")
        health.markFailure("b")
        health.markFailure("b") // b 降级
        val order = health.sortByHealth("c", listOf("a", "b", "c"))
        assertEquals("用户选中的 c 必须第一", "c", order.first())
        assertEquals(listOf("c", "a", "b"), order)
    }
}
