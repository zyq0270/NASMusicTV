package com.nasmusic.tv.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.nasmusic.tv.NasMusicApp
import com.nasmusic.tv.backend.local.LocalMusicRepository
import com.nasmusic.tv.backend.local.SongReadModel
import com.nasmusic.tv.data.prefs.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * v2.39.30 崩溃回归（生产栈：`Attempt to invoke virtual method
 * 'java.lang.Object yh3.getValue()' on a null object reference`，
 * `yh3` = `StateFlowImpl`，崩在 `PlayStatsViewModel.kt:46` 的 `_monthlyBundle.value`）。
 *
 * 机理：Kotlin 按**声明顺序**初始化字段与 init 块；`viewModelScope` 用
 * `Dispatchers.Main.immediate` ⇒ 主线程构造 ViewModel 时 init 块里的 `launch`
 * **同步**执行 ⇒ `snapshots.collect` 立刻收到 `loaded=true` 的快照 ⇒ 求值
 * `_monthlyBundle.value`，而该字段此刻尚未初始化（null）⇒ NPE。
 *
 * 本测试用 `Dispatchers.setMain(UnconfinedTestDispatcher)` 复刻 `Main.immediate`
 * 的「同线程立即执行」语义，并用 `testScheduler.runCurrent()` 把排队的 collect
 * 真正跑起来 —— 否则「没崩」只是因为那段代码压根还没执行。
 *
 * 反向验证（已实测）：把 `init` 块放回字段声明之前，本用例会以生产同款 NPE 变红：
 * `Cannot invoke "kotlinx.coroutines.flow.MutableStateFlow.getValue()" because the
 * return value of "...access$get_monthlyBundle$p(...)" is null`。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayStatsViewModelInitOrderTest {

    private val uncaught = mutableListOf<Throwable>()
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    @Before
    fun setUp() {
        uncaught.clear()
        previousHandler = Thread.currentThread().uncaughtExceptionHandler
        Thread.currentThread().uncaughtExceptionHandler = Thread.UncaughtExceptionHandler { _, e -> uncaught += e }
    }

    @After
    fun tearDown() {
        Thread.currentThread().uncaughtExceptionHandler = previousHandler
        Dispatchers.resetMain()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `构造统计 ViewModel 不得抛出未捕获异常`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))

        val readModelScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val readModel = SongReadModel(
            overrides = flowOf(emptyMap()),
            resolutions = flowOf(emptyMap()),
            scope = readModelScope,
        )
        // 快照先加载完 ⇒ 收集时立刻命中「snapshot.loaded == true」分支（崩溃触发条件）
        readModel.awaitLoaded()
        assertTrue("前置条件：快照应已加载", readModel.snapshots.value.loaded)

        val app = mock(NasMusicApp::class.java)
        val prefs = mock(AppPreferences::class.java)
        val repo = mock(LocalMusicRepository::class.java)
        doReturn(prefs).`when`(app).appPreferences
        doReturn(repo).`when`(app).localMusicRepository
        doReturn(readModel).`when`(repo).readModel

        val vm = PlayStatsViewModel(app)
        try {
            // init 块里的 collect 会被调度器排队 ⇒ 必须先把队列跑空，
            // 否则「没有未捕获异常」只是因为那段代码压根还没执行。
            testScheduler.runCurrent()

            // 非空跑证明：init 块里的 collect 协程确实已启动（不是「压根没跑」的空过）
            val scopeJob = vm.viewModelScope.coroutineContext[Job]
            assertTrue(
                "init 块里的 collect 协程应当已启动",
                scopeJob != null && scopeJob.children.any { it.isActive },
            )
            assertNull("首帧统计应为空", vm.monthlyBundle.value)
        } finally {
            vm.viewModelScope.cancel()
            readModelScope.cancel()
        }

        assertTrue(
            "构造统计 ViewModel 不得有未捕获异常：${uncaught.joinToString { it.toString() }}",
            uncaught.isEmpty(),
        )
    }
}
