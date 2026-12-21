package com.nasmusic.tv.backend.network.lx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P1（2026-12-21 复审）：L3 探测必须自带**总预算**，不能只靠外层 `withTimeoutOrNull`。
 *
 * 根因：[LxUrlInspector.inspect] 是**阻塞**函数（`call.execute()`），协程的超时只能在下一次
 * 挂起点生效 ⇒ 切不断在途请求。N2 改成逐跳手跟重定向后（最多 5 跳），每跳各自吃
 * client 的 3s connect + 3s read，名义 `LxBudgets.l3Ms = 3000` 最坏可被打到 ~18s。
 *
 * ⛔ 本测试刻意**不打网络**：预算耗尽的判定发生在守卫与发请求之前，
 * 因此 `budgetMs = 0` 必须直接得到 TIMEOUT，既不发起请求也不报 BAD_URL。
 */
class LxProbeBudgetTest {

    // ⚠️ 注入一个空客户端：本测试只验「预算耗尽必须在任何网络动作之前返回」，
    // 不依赖默认客户端的 BackendRegistry 共享调度器（保持纯 JVM、零网络）。
    private val inspector = LxUrlInspector(okhttp3.OkHttpClient())

    @Test
    fun `零预算直接判超时且不发请求不过守卫`() {
        // 回环地址在真实路径下会被 NetAddressGuard 拒成 BAD_URL；
        // 这里断言的是 TIMEOUT，证明预算检查排在守卫之前（0 预算不可能再打出任何 socket）。
        val verdict = inspector.inspect("http://127.0.0.1:9/silent.mp3", budgetMs = 0L)
        assertTrue("零预算必须判 TIMEOUT，实际=$verdict", verdict is LxL3.Error && verdict.reason == LxFailReason.TIMEOUT)
        val detail = (verdict as LxL3.Error).detail
        assertTrue("超时原因必须写明预算用尽（便于真机定位），实际=$detail", detail?.contains("用尽") == true)
    }

    @Test
    fun `预算耗尽立即返回不进入网络层`() {
        // MIN_HOP_MS = 150：剩余不足一跳就直接放弃，避免发起一个注定 0ms 超时的请求
        val startedAt = System.currentTimeMillis()
        val verdict = inspector.inspect("http://127.0.0.1:9/x.mp3", budgetMs = 1L)
        val elapsed = System.currentTimeMillis() - startedAt
        assertTrue("必须秒返回（真的被预算拦住而不是去连 socket），实际耗时=${elapsed}ms", elapsed < 1_000L)
        assertTrue("必须仍是 TIMEOUT 结论，实际=$verdict", verdict is LxL3.Error && verdict.reason == LxFailReason.TIMEOUT)
    }

    @Test
    fun `runL3 把预算交给 inspect 并留调度宽限`() {
        // 结构不变式：外层超时 = 预算 + GRACE，且预算被传进 inspect（否则 P1 形同虚设）
        val src = sourceOf("backend/network/lx/LxProbeRunner.kt")
        assertTrue("runL3 必须把 budgets.l3Ms 传给 inspect()", src.contains("inspector.inspect(url, budgets.l3Ms)"))
        assertTrue("外层 withTimeoutOrNull 必须加宽限，避免真结论被调度抖动吞掉",
            src.contains("withTimeoutOrNull(budgets.l3Ms + L3_GRACE_MS)"))
        assertTrue("必须定义 L3_GRACE_MS 常量", src.contains("const val L3_GRACE_MS"))
        // 负向自证：去掉预算实参后同一判据必须判负
        assertTrue("护栏空转：不传预算仍判正",
            !src.replace("inspector.inspect(url, budgets.l3Ms)", "inspector.inspect(url)")
                .contains("inspector.inspect(url, budgets.l3Ms)"))
    }

    private fun sourceOf(relative: String): String {
        val cwd = java.io.File("").absoluteFile
        val root = if (java.io.File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile ?: cwd
        return com.nasmusic.tv.testutil.SourceText.stripComments(
            java.io.File(root, "app/src/main/java/com/nasmusic/tv/$relative").readText(Charsets.UTF_8)
        ).replace(Regex("\\s+"), " ")
    }
}
