package com.nasmusic.tv.ui.components

import com.nasmusic.tv.data.model.ArtistGroup
import com.nasmusic.tv.data.model.ArtistPhoto
import com.nasmusic.tv.data.model.ArtistPhotoSource
import com.nasmusic.tv.data.model.PhotoCarouselPolicy
import com.nasmusic.tv.data.model.PhotoCarouselState
import com.nasmusic.tv.data.model.PhotoQuality
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.buildCarouselQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * §12.9 U16–U22（方案编号）／T0-5 口径：轮播控制器的纯 JVM 单测。
 *
 * 计时用 `runTest` 虚拟时间驱动；控制器作用域由 [newController] 单独给
 * （独立 Job + 同一个 TestCoroutineScheduler）。`runTest` 默认 StandardTestDispatcher：
 * 裸 `advanceTimeBy` 只推进虚拟时间、**不派发**已排队的协程体 ⇒ 统一封装 [tick]
 * （`advanceTimeBy` + `runCurrent`），收尾统一走 [exitAndFlush]。
 *
 * ⛔ 两条踩过的坑（2026-12-14 本机实测，都会让 worker CPU 打满）：
 *   ① 计时协程是**无限自我重排**的 ⇒ 任何 `advanceUntilIdle()` 调用都是死循环（见 [tick]）；
 *   ② 直接把 TestScope 当控制器作用域 ⇒ runTest 收尾等待子协程完成，偶发等满 10s
 *      报 UncompletedCoroutinesError（见 [newController]）。
 */
class PhotoCarouselControllerTest {

    /**
     * 推进虚拟时间并派发**到期**的任务（StandardTestDispatcher 不派发排队任务）。
     *
     * ⛔ 不要用 `advanceUntilIdle()`：它是「一直推进到没有待处理事件」，而计时协程是
     *    `while(true){ delay(interval); ... }` **无限自我重排** ⇒ 必然死循环
     *    （2026-12-14 本机实测 worker CPU 打满、栈顶就是 `advanceUntilIdle`
     *    → `tryRunNextTaskUnless` 反复取未来事件）。
     *    `advanceTimeBy` 只处理 `time < target` 的事件（字节码里是 `target <= event.time` 才跳过），
     *    `TestCoroutineScheduler.runCurrent` 只处理 `time <= currentTime` 的，两者对「存活的周期协程」都安全。
     *
     * 必须是 [TestScope] 扩展函数：runTest 块内接收者即 TestScope，
     * 写成普通成员函数时 advanceTimeBy / testScheduler.runCurrent 的接收者不匹配编译不过。
     */
    private fun TestScope.tick(ms: Long) {
        advanceTimeBy(ms)
        testScheduler.runCurrent()
    }

    /**
     * 退出写真档并冲刷调度器，确保计时 Job 真正完成。
     *
     * 先 [PhotoCarouselController.onExitPhoto] / [CoroutineScope.cancel] 停掉周期协程，
     * 再用「runCurrent + 推进 1ms」多轮收尾 —— ⛔ 同样**不能**用 `advanceUntilIdle()`：
     * 只要还有活着的周期协程它就会把时钟一路推进下去（死循环，理由见 [tick]）。
     * cancel 是协作式的，TestDispatcher 下 `delay` 的取消恢复本身是一个待派发事件，
     * 所以收尾至少各派发一轮。
     */
    private fun TestScope.exitAndFlush(controller: PhotoCarouselController, scope: CoroutineScope) {
        controller.onExitPhoto()
        // 控制器作用域独立于测试 Job（见 newController）：这里显式 cancel，
        // 否则计时协程会挂到 runTest 的收尾等待上（实测偶发 UncompletedCoroutinesError）。
        scope.cancel()
        repeat(3) {
            testScheduler.runCurrent()
            advanceTimeBy(1)
            testScheduler.runCurrent()
        }
    }

    /**
     * 建控制器 + 独立作用域。
     *
     * ⛔ 不要直接把 `this`（TestScope）当控制器作用域：那样计时协程是**测试 Job 的子协程**，
     *    runTest 收尾会等它完成；而 cancel 在 StandardTestDispatcher 下的完成是待派发的，
     *    偶发等满 10s 仍 Active ⇒ UncompletedCoroutinesError（2026-12-14 本机全类跑实测）。
     *    换成「独立 Job + 同一个测试调度器」后，虚拟时间仍由 [tick] 驱动，
     *    计时协程不再挂在测试 Job 下，收尾由 [exitAndFlush] 显式 cancel。
     */
    private fun TestScope.newController(): Pair<PhotoCarouselController, CoroutineScope> {
        // 与测试共享同一个 TestCoroutineScheduler（虚拟时间仍由 [tick] 驱动），
        // 但换成独立 Job ⇒ 计时协程不再挂在测试 Job 下。
        val scope = CoroutineScope(Job() + StandardTestDispatcher(testScheduler))
        return PhotoCarouselController(scope) to scope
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
    fun u19_enterWithoutGroups_isLoading_thenGroupsArrive_showingFromZero() = runTest() {
        val (controller, ctrlScope) = newController()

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
        exitAndFlush(controller, ctrlScope)
    }

    // U19 补充：进入时 groups 已在手上 → 立即推进到 Showing（不卡在 Loading），
    // onGroupsArrived 幂等（重复到达不重置索引）
    @Test
    fun u19b_enterWithGroups_advancesImmediatelyAndIsIdempotent() = runTest() {
        val (controller, ctrlScope) = newController()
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

        exitAndFlush(controller, ctrlScope)
    }

    // U20 计时推进：过 intervalMs → index+1；走完一圈回到 0（取模）
    @Test
    fun u20_timerAdvancesIndexOneStepPerIntervalAndWrapsAround() = runTest() {
        val (controller, ctrlScope) = newController()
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
        exitAndFlush(controller, ctrlScope)
    }

    // U21 切歌 → Loading(newSongId)，计时取消；新 groups 到达后从新队列 0 开始
    @Test
    fun u21_songChange_resetsToLoadingThenRestartsFromZero() = runTest() {
        val (controller, ctrlScope) = newController()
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
        exitAndFlush(controller, ctrlScope)
    }

    // U22 退出 → Idle，计时停止（再推进虚拟时间 state 不变）
    @Test
    fun u22_exit_returnsToIdleAndStopsTimer() = runTest() {
        val (controller, ctrlScope) = newController()
        controller.onEnterPhoto(song("s1"), groups("A" to 2))
        controller.onGroupsArrived(groups("A" to 2))
        assertEquals(0, (controller.state.value as PhotoCarouselState.Showing).index)

        controller.onExitPhoto()
        assertTrue("退出应回到 Idle", controller.state.value is PhotoCarouselState.Idle)
        assertNull(controller.currentPhoto)

        // 计时已停：再多虚拟时间也不前进
        tick(PhotoCarouselPolicy.INTERVAL_MS * 3)
        assertTrue("计时已停，再多虚拟时间仍是 Idle", controller.state.value is PhotoCarouselState.Idle)

        exitAndFlush(controller, ctrlScope)
        assertTrue("冲刷后仍是 Idle", controller.state.value is PhotoCarouselState.Idle)
    }

    // ── v2.39.52 审阅 High 项回归：写真模式状态机的「空结果 / 切歌」两条集成路径 ──

    // High-1a：解析完成但确实无图 → Loading 落定 Empty（不再永久卡 Loading）；
    // 且过期 songId 的空结果不得改写当前状态。
    @Test
    fun high1a_resolvedEmpty_landsOnEmpty_andIsSongGuarded() = runTest() {
        val (controller, ctrlScope) = newController()
        controller.onEnterPhoto(song("s1"), emptyList())
        controller.onResolving("s1")

        controller.onGroupsEmpty("s1")
        val empty = controller.state.value
        assertTrue("确认无图应落定 Empty", empty is PhotoCarouselState.Empty)
        assertEquals("s1", (empty as PhotoCarouselState.Empty).songId)
        assertNull("Empty 态无前景图", controller.currentPhoto)

        // 重复收到同一首歌的空结果：幂等（仍是 Empty，不反复跳变）
        controller.onGroupsEmpty("s1")
        assertTrue(controller.state.value is PhotoCarouselState.Empty)

        // 过期结果（上一首）不得把状态从 Empty 改回别的态
        controller.onGroupsEmpty("s0")
        assertTrue("过期 songId 的空结果必须被忽略", controller.state.value is PhotoCarouselState.Empty)

        exitAndFlush(controller, ctrlScope)
    }

    // High-1b：写真档内切歌 → 先清空旧写真（Loading），新结果到达才显示新歌的图；
    // 模拟 AppRoot 的 effect 顺序：onEnterPhoto(newSong, 空) → onResolving → onGroupsArrived。
    @Test
    fun high1b_songChange_clearsStaleShowing_beforeAcceptingNewGroups() =
        runTest() {
            val (controller, ctrlScope) = newController()
            val groupA = groups("A" to 2)
            controller.onEnterPhoto(song("s1"), groupA)
            controller.onGroupsArrived(groupA, "s1")
            assertTrue(controller.state.value is PhotoCarouselState.Showing)
            assertEquals("A", controller.currentPhoto?.artistKey)

            // 切到 s2：进入 effect 只带空组（⛔ 不携带 s1 的旧组）+ VM 起始发 Resolving
            controller.onEnterPhoto(song("s2"), emptyList())
            controller.onResolving("s2")
            val loading = controller.state.value
            assertTrue("切歌后应立即回 Loading", loading is PhotoCarouselState.Loading)
            assertEquals("s2", (loading as PhotoCarouselState.Loading).songId)
            assertNull("Loading 态不得残留上一首的写真", controller.currentPhoto)

            // s2 解析完成
            val groupB = groups("B" to 3)
            controller.onGroupsArrived(groupB, "s2")
            val showing = controller.state.value as PhotoCarouselState.Showing
            assertEquals("B", showing.queue.first().artistKey)
            assertEquals("新歌队列从 0 起", 0, showing.index)
            assertEquals("B", controller.currentPhoto?.artistKey)

            exitAndFlush(controller, ctrlScope)
        }

    // High-1b 第二道防线：即便旧解析的结果迟到（expectedSongId 不匹配），也必须被丢弃。
    @Test
    fun staleResolution_isIgnored_bySongGuard() = runTest() {
        val (controller, ctrlScope) = newController()
        val groupA = groups("A" to 2)
        controller.onEnterPhoto(song("s1"), groupA)
        controller.onGroupsArrived(groupA, "s1")

        val groupB = groups("B" to 2)
        controller.onGroupsArrived(groupB, "s2") // 过期结果（s2 != 当前 s1）
        assertEquals(
            "过期 groups 不得替换当前写真",
            "A",
            (controller.state.value as PhotoCarouselState.Showing).queue.first().artistKey,
        )

        exitAndFlush(controller, ctrlScope)
    }

    // Showing 态收到同一首歌的新解析：内容相同 → 幂等（保留已推进的 index）；
    // 内容不同 → 替换队列并归零重启计时。
    @Test
    fun showing_arrivesAgain_replacesOnlyWhenQueueChanged() = runTest() {
        val (controller, ctrlScope) = newController()
        val groupA = groups("A" to 3, "B" to 2)
        controller.onEnterPhoto(song("s1"), groupA)
        controller.onGroupsArrived(groupA, "s1")
        tick(PhotoCarouselPolicy.INTERVAL_MS)
        assertEquals(1, (controller.state.value as PhotoCarouselState.Showing).index)

        // 同一批 groups 重复到达（如样式往返重新触发解析）：index 不重置
        controller.onGroupsArrived(groupA, "s1")
        assertEquals(
            "内容相同的重复到达应保持当前 index",
            1,
            (controller.state.value as PhotoCarouselState.Showing).index,
        )

        // 内容变化：替换为新队列并归零
        val groupC = groups("C" to 2)
        controller.onGroupsArrived(groupC, "s1")
        val replaced = controller.state.value as PhotoCarouselState.Showing
        assertEquals("C", replaced.queue.first().artistKey)
        assertEquals("队列变化后从 0 起", 0, replaced.index)

        exitAndFlush(controller, ctrlScope)
    }

}
