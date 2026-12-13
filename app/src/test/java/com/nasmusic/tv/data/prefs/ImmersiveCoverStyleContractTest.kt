package com.nasmusic.tv.data.prefs

import com.nasmusic.tv.ui.components.ImmersiveCoverStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 沉浸页封面样式序号取值契约的门禁测试（照 `LyricsStageModeContractTest` 范式）。
 *
 * 守两件事：
 *  1. `data` 层的 [ImmersiveCoverStyleContract.COUNT] 与 UI 枚举**项数 / 声明顺序**一致 ——
 *     枚举增项时忘了同步 COUNT，新样式会被 `normalize` 静默归一化掉（界面能选、但记不住）。
 *  2. [ImmersiveCoverStyle.PHOTO] 必须在**末尾** —— 持久化存的是 `ordinal`，
 *     插在中间会让旧版本存下的值串档（旧 `1` = 黑胶会被读成写真）。
 */
class ImmersiveCoverStyleContractTest {

    @Test
    fun `the contract count matches the enum entries`() {
        assertEquals(ImmersiveCoverStyle.entries.size, ImmersiveCoverStyleContract.COUNT)
        assertEquals(
            ImmersiveCoverStyle.entries.size,
            ImmersiveCoverStyleContract.RANGE.count(),
        )
    }

    @Test
    fun `declaration order defines the persisted ordinal`() {
        for (i in 0 until ImmersiveCoverStyleContract.COUNT) {
            assertEquals(i, ImmersiveCoverStyle.entries[i].ordinal)
        }
    }

    @Test
    fun `photo is appended last to keep old ordinals valid`() {
        assertEquals(ImmersiveCoverStyle.PHOTO, ImmersiveCoverStyle.entries.last())
        assertEquals(ImmersiveCoverStyle.PHOTO.ordinal, ImmersiveCoverStyleContract.COUNT - 1)
        // 旧版本只可能存过 0 / 1 ⇒ 这两个下标必须仍是封面 / 黑胶（串档防线）
        assertEquals(ImmersiveCoverStyle.COVER, ImmersiveCoverStyle.entries[0])
        assertEquals(ImmersiveCoverStyle.VINYL, ImmersiveCoverStyle.entries[1])
    }

    @Test
    fun `the default is the cover style`() {
        assertEquals(0, ImmersiveCoverStyleContract.DEFAULT)
        assertEquals(ImmersiveCoverStyle.COVER.ordinal, ImmersiveCoverStyleContract.DEFAULT)
        assertTrue(ImmersiveCoverStyleContract.DEFAULT in ImmersiveCoverStyleContract.RANGE)
    }

    @Test
    fun `legal values pass through unchanged`() {
        for (v in ImmersiveCoverStyleContract.RANGE) {
            assertEquals(v, ImmersiveCoverStyleContract.normalize(v))
        }
        assertEquals(
            ImmersiveCoverStyleContract.COUNT - 1,
            ImmersiveCoverStyleContract.normalize(ImmersiveCoverStyleContract.COUNT - 1),
        )
    }

    @Test
    fun `illegal values fall back to the default`() {
        assertEquals(ImmersiveCoverStyleContract.DEFAULT, ImmersiveCoverStyleContract.normalize(-1))
        assertEquals(
            ImmersiveCoverStyleContract.DEFAULT,
            ImmersiveCoverStyleContract.normalize(ImmersiveCoverStyleContract.COUNT),
        )
        assertEquals(ImmersiveCoverStyleContract.DEFAULT, ImmersiveCoverStyleContract.normalize(999))
        assertEquals(
            ImmersiveCoverStyleContract.DEFAULT,
            ImmersiveCoverStyleContract.normalize(Int.MIN_VALUE),
        )
        assertEquals(
            ImmersiveCoverStyleContract.DEFAULT,
            ImmersiveCoverStyleContract.normalize(Int.MAX_VALUE),
        )
    }
}
