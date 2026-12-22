package com.nasmusic.tv.appwidget

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class WidgetUpdateThrottleTest {
    @Test
    fun burstsAreCoalescedAndTrailingStateIsPublished() = runTest {
        var updates = 0
        val throttle = WidgetUpdateThrottle(null, backgroundScope, intervalMs = 800L) { updates++ }

        repeat(20) { throttle.requestUpdate() }
        advanceTimeBy(800L)
        runCurrent()

        assertEquals(1, updates)
    }

    @Test
    fun updatesRespectMinimumInterval() = runTest {
        var updates = 0
        val throttle = WidgetUpdateThrottle(null, backgroundScope, intervalMs = 800L) { updates++ }

        throttle.requestUpdate()
        advanceTimeBy(800L)
        runCurrent()
        throttle.requestUpdate()
        advanceTimeBy(799L)
        runCurrent()
        assertEquals(1, updates)

        advanceTimeBy(1L)
        runCurrent()
        assertEquals(2, updates)
    }

    @Test
    fun concurrentRequestsScheduleOnlyOneUpdate() = runTest {
        val updates = AtomicInteger(0)
        val throttle = WidgetUpdateThrottle(null, backgroundScope, intervalMs = 800L) {
            updates.incrementAndGet()
        }
        val threads = (1..8).map {
            Thread { repeat(25) { throttle.requestUpdate() } }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }

        advanceTimeBy(800L)
        runCurrent()
        assertEquals(1, updates.get())
    }

    // ---- progress-only 路径（附录 E.8 / E.9 新增） ----

    @Test
    fun progressOnlyRequestRunsProgressUpdaterNotFullUpdater() = runTest {
        var full = 0
        var progress = 0
        val throttle = WidgetUpdateThrottle(
            null,
            backgroundScope,
            intervalMs = 800L,
            progressUpdater = { progress++ },
        ) { full++ }

        throttle.requestProgressUpdate()
        advanceTimeBy(800L)
        runCurrent()

        assertEquals(1, progress)
        assertEquals(0, full)
    }

    @Test
    fun fullRequestInTheSameWindowWinsOverProgress() = runTest {
        var full = 0
        var progress = 0
        val throttle = WidgetUpdateThrottle(
            null,
            backgroundScope,
            intervalMs = 800L,
            progressUpdater = { progress++ },
        ) { full++ }

        throttle.requestProgressUpdate()
        throttle.requestUpdate()
        advanceTimeBy(800L)
        runCurrent()

        assertEquals(1, full)
        assertEquals(0, progress)
    }

    @Test
    fun fullRequestFirstAlsoWinsOverLaterProgressRequest() = runTest {
        var full = 0
        var progress = 0
        val throttle = WidgetUpdateThrottle(
            null,
            backgroundScope,
            intervalMs = 800L,
            progressUpdater = { progress++ },
        ) { full++ }

        throttle.requestUpdate()
        throttle.requestProgressUpdate()
        advanceTimeBy(800L)
        runCurrent()

        assertEquals(1, full)
        assertEquals(0, progress)
    }

    @Test
    fun progressRequestWithoutProgressUpdaterIsANoOp() = runTest {
        var full = 0
        val throttle = WidgetUpdateThrottle(null, backgroundScope, intervalMs = 800L) { full++ }

        throttle.requestProgressUpdate()
        advanceTimeBy(800L)
        runCurrent()

        assertEquals(0, full)
    }
}
