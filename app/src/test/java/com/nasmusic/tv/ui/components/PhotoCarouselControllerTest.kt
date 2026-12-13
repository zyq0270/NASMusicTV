package com.nasmusic.tv.ui.components

import com.nasmusic.tv.data.model.ArtistGroup
import com.nasmusic.tv.data.model.ArtistPhoto
import com.nasmusic.tv.data.model.ArtistPhotoSource
import com.nasmusic.tv.data.model.PhotoCarouselPolicy
import com.nasmusic.tv.data.model.PhotoCarouselState
import com.nasmusic.tv.data.model.PhotoQuality
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.buildCarouselQueue
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * §12.9 U16–U22（方案编号）／T0-5 口径：轮播控制器的纯 JVM 单测。
 *
 * 计时用 `runTest` 虚拟时间驱动（[PhotoCarouselController] 的 tick 协程跑在
 * TestScope 上）。`runTest` 默认 StandardTestDispatcher：裸 `advanceTimeBy` 只推进
 * 虚拟时间、**不派发**已排队的协程体（delay 还没排上）⇒ 必须 `advanceUntilIdle()`
 * 一并派发，故统一封装 [tick]。
 */
class PhotoCarouselControllerTest {

    /**
     * 推进虚拟时间并派发已排队的协程（StandardTestDispatcher 不派发排队任务）。
     *
     * 必须是 [TestScope] 扩展函数：runTest 块内接收者即 TestScope，
     * 写成普通成员函数时 advanceTimeBy / advanceUntilIdle 的接收者不匹配编译不过。
     */
    private fun TestScope.tick(ms: Long) {
        advanceTimeBy(ms)
        advanceUntilIdle()
    }

    private fun song(id: String) = Song(id = id, title = "歌$id")

    private fun photo(key: String, seq: Int): ArtistPhoto = ArtistPhoto(
        artistKey = key,
        artistName = key,
        url = "https://img/$key$seq",
        source = ArtistPhotoSource.BACKEND_PRIMARY,
        quality = PhotoQuality.HIGH,
    )

    private fun group(key: String, count: Int): ArtistGroup = ArtistGroup(
        artistKey = key,
        artistName = key,
        photos = (1..count).map { photo(key, it) },
    )

    private fun groups(vararg pairs: Pair<String, Int>) = pairs.map { group(it.first, it.second) }

    // U19 进入时（解析在途）恒 Loading；groups 到达 → Showing(queue, index=0)
    @Test
    fun u19_enterWithoutGroups_isLoading_thenGroupsArrive_showingFromZero() = runTest(UnconfinedTestDispatcher()) {
        val controller = PhotoCarouselController(this)

        controller.onEnterPhoto(song("s1"), emptyList())
        val loading = controller.state.value
        assertTrue("进入写真档恒为 Loading（解析在途）", loading is PhotoCarouselState.Loading)
        assertEquals("s1", (loading as PhotoCarouselState.Loading).songId)
        assertNull("Loading 态无前景图", controller.currentPhoto)

        val arrived = groups("A" to 3, "B" to 2)
        controller.onGroupsArrived(arrived)
        val showing = controller.state.value
        assertTrue("groups 到达应推进到 Showing", showing is PhotoCarouselState.Showing)
        assertEquals("索引从 0 起", 0, (showing as PhotoCarouselState.Showing).index)
        assertEquals(
            "队列应与 buildCarouselQueue 一致",
            buildCarouselQueue(arrived),
            showing.queue,
        )
        assertNotNull("Showing 态应有前景图", controller.currentPhoto)

        // 收尾：取消计时 Job 并派发取消处理（cancel 是协作式的，
        // 不派发一次协程体不会真正结束），避免 UncompletedCoroutinesError
        controller.onExitPhoto()
        tick(0)
    }

    // U19 补充：进入时 groups 已在手上 → 立即推进到 Showing（不卡在 Loading），
    // onGroupsArrived 幂等（重复到达不重置索引）
    @Test
    fun u19b_enterWithGroups_advancesImmediatelyAndIsIdempotent() = runTest(UnconfinedTestDispatcher()) {
        val controller = PhotoCarouselController(this)
        val arrived = groups("A" to 2)

        controller.onEnterPhoto(song("s1"), arrived)
        val showing = controller.state.value
        assertTrue("进入即有组应立即推进到 Showing", showing is PhotoCarouselState.Showing)
        assertEquals("A", (showing as PhotoCarouselState.Showing).queue.first().artistKey)
        assertEquals(0, showing.index)

        // 重复到达同一批 groups：幂等，索引不重置
        controller.onGroupsArrived(arrived)
        val again = controller.state.value as PhotoCarouselState.Showing
        assertEquals(0, again.index)

        // 退出写真档：计时 Job 结束，避免 UncompletedCoroutinesError
        controller.onExitPhoto()
    }

    // U20 计时推进：过 intervalMs → index+1；走完一圈回到 0（取模）
    @Test
    fun u20_timerAdvancesIndexOneStepPerIntervalAndWrapsAround() = runTest(UnconfinedTestDispatcher()) {
        val controller = PhotoCarouselController(this)
        val arrived = groups("A" to 3, "B" to 2)
        controller.onEnterPhoto(song("s1"), arrived)
        controller.onGroupsArrived(arrived)

        fun index() = (controller.state.value as PhotoCarouselState.Showing).index
        assertEquals(0, index())

        // 未到点：不动
        tick(PhotoCarouselPolicy.INTERVAL_MS - 1)
        assertEquals(0, index())

        tick(1)
        assertEquals(1, index())

        tick(PhotoCarouselPolicy.INTERVAL_MS)
        assertEquals(2, index())

        // 再走一档取模回绕到 0，且 currentPhoto 跟着回到首位
        tick(PhotoCarouselPolicy.INTERVAL_MS)
        assertEquals(0, index())
        val showing = controller.state.value as PhotoCarouselState.Showing
        assertEquals(showing.queue.first(), controller.currentPhoto)

        // 收尾：取消计时 Job 并派发取消处理（cancel 是协作式的，
        // 不派发一次协程体不会真正结束），避免 UncompletedCoroutinesError
        controller.onExitPhoto()
        tick(0)
    }

    // U21 切歌 → Loading(newSongId)，计时取消；新 groups 到达后从新队列 0 开始
    @Test
    fun u21_songChange_resetsToLoadingThenRestartsFromZero() = runTest(UnconfinedTestDispatcher()) {
        val controller = PhotoCarouselController(this)
        controller.onEnterPhoto(song("s1"), groups("A" to 3))
        controller.onGroupsArrived(groups("A" to 3))
        tick(PhotoCarouselPolicy.INTERVAL_MS)
        assertEquals(1, (controller.state.value as PhotoCarouselState.Showing).index)

        controller.onSongChanged(song("s2"))
        val loading = controller.state.value
        assertTrue("切歌应回到 Loading", loading is PhotoCarouselState.Loading)
        assertEquals("s2", (loading as PhotoCarouselState.Loading).songId)
        assertNull("Loading 态无前景图", controller.currentPhoto)

        // 旧计时已取消：再多虚拟时间也不前进
        tick(PhotoCarouselPolicy.INTERVAL_MS * 5)
        assertTrue(controller.state.value is PhotoCarouselState.Loading)

        controller.onGroupsArrived(groups("B" to 2))
        val showing = controller.state.value as PhotoCarouselState.Showing
        assertEquals("新队列从 0 起", 0, showing.index)
        assertEquals("B", showing.queue.first().artistKey)

        // 新计时已启动：过 intervalMs 前进一档
        tick(PhotoCarouselPolicy.INTERVAL_MS)
        assertEquals(1, (controller.state.value as PhotoCarouselState.Showing).index)

        // 收尾：取消计时 Job 并派发取消处理（cancel 是协作式的，
        // 不派发一次协程体不会真正结束），避免 UncompletedCoroutinesError
        controller.onExitPhoto()
        tick(0)
    }

    // U22 退出 → Idle，计时停止（再推进虚拟时间 state 不变）
    @Test
    fun u22_exit_returnsToIdleAndStopsTimer() = runTest(UnconfinedTestDispatcher()) {
        val controller = PhotoCarouselController(this)
        controller.onEnterPhoto(song("s1"), groups("A" to 2))
        controller.onGroupsArrived(groups("A" to 2))
        assertEquals(0, (controller.state.value as PhotoCarouselState.Showing).index)

        controller.onExitPhoto()
        assertTrue("退出应回到 Idle", controller.state.value is PhotoCarouselState.Idle)
        assertNull(controller.currentPhoto)

        tick(PhotoCarouselPolicy.INTERVAL_MS * 3)
        assertTrue("计时已停，再多虚拟时间仍是 Idle", controller.state.value is PhotoCarouselState.Idle)
    }
}
