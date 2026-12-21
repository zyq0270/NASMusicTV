package com.nasmusic.tv.data.model

import java.util.concurrent.atomic.AtomicLong

/**
 * 备份/恢复操作的状态消息。
 *
 * @property text 用户可见的消息文本（已本地化）。
 * @property isError 是否为错误/警告类消息。
 *   - true：失败/错误（红色 Warning）
 *   - false：成功/确认（绿色 Primary）
 * @property id 消息序号（S5，2026-12-21 复审）。
 *
 *   消费方都用 `LaunchedEffect(message)` 做 4s 自动收起；本类是 data class，
 *   **同文案 + 同级别的连续两条消息会 `equals` 相等** ⇒ key 不变 ⇒ 计时器不重启，
 *   第二条消息会沿用第一条的剩余时间（甚至立刻消失）。加入单调 id 后每条都是新 key。
 *
 *   ⚠️ id 参与 data class 的 equals/hashCode：消费方**不得**用 `message == BackupMessage(...)`
 *   比内容，要比 `text` / `isError`（现有代码无此类比较）。
 *
 * 用 isError 布尔标志替代原先基于字符串前缀/子串的颜色判断逻辑
 * （`startsWith("恢复")` / `startsWith("备份失败")` / `contains("失败")`），
 * 消除消息文本与 UI 颜色逻辑的耦合。
 */
data class BackupMessage(
    val text: String,
    val isError: Boolean = false,
    val id: Long = nextMessageId(),
) {
    private companion object {
        val ID_SEQUENCE = AtomicLong(0L)
        fun nextMessageId(): Long = ID_SEQUENCE.incrementAndGet()
    }
}
