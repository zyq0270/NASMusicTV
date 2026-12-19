package com.nasmusic.tv.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 网络封面检索关键词变体（2026-12-19 真机反馈：张惠妹的歌搜不到封面）。
 *
 * 纯函数 [networkCoverQueryVariants] 单测：原样 → 主艺人 → 去括号标题（去重保序）。
 */
class NetworkCoverQueryTest {

    @Test
    fun `单艺人普通标题只有原样一组`() {
        assertEquals(
            listOf("听海" to "张惠妹"),
            networkCoverQueryVariants("听海", "张惠妹"),
        )
    }

    @Test
    fun `多艺人取主艺人再试`() {
        assertEquals(
            listOf("听海" to "张惠妹 / 某人", "听海" to "张惠妹"),
            networkCoverQueryVariants("听海", "张惠妹 / 某人"),
        )
    }

    @Test
    fun `标题带括号备注去掉后再试（含主艺人组合）`() {
        val out = networkCoverQueryVariants("听海 (Live)", "张惠妹 / 某人")
        assertTrue("原样组必须在最前", out.first() == ("听海 (Live)" to "张惠妹 / 某人"))
        assertTrue("须有去括号 + 原歌手变体", out.contains("听海" to "张惠妹 / 某人"))
        assertTrue("须有去括号 + 主艺人变体", out.contains("听海" to "张惠妹"))
        assertEquals("去重后不应有重复查询", out.size, out.toSet().size)
    }

    @Test
    fun `全角括号备注同样剥离`() {
        val out = networkCoverQueryVariants("也许明天（现场版）", "张惠妹")
        assertTrue(out.contains("也许明天" to "张惠妹"))
    }

    @Test
    fun `两者都空返回空表`() {
        assertTrue(networkCoverQueryVariants("", "").isEmpty())
        assertTrue(networkCoverQueryVariants("  ", " ").isEmpty())
    }

    @Test
    fun `只有歌手时保留该查询`() {
        assertEquals(listOf("" to "张惠妹"), networkCoverQueryVariants("", "张惠妹"))
    }
}