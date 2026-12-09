package com.nasmusic.tv.backend.network.lx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 清死换活门禁（方案 §6 步骤 4）：
 * - 历史出厂的旧内置源被剔除；
 * - 用户自定义源永不自动删除；
 * - 当前内置清单缺失的条目补回；
 * - 用户的启停 / 验证状态在保留项上不丢。
 *
 * ⚠️ 直接测迁移纯函数 `withNewDefaults(List)`，不经过 DataStore 的 org.json 往返：
 *    Robolectric 单测环境下 `org.json.JSONArray(json)` 构造即失败、`parseList` 会整体
 *    fallback 到 DEFAULT ⇒ 用 JSON 字符串喂测试会得到「全部是内置源」的假阳性。
 *    迁移判据本身与序列化无关，直接传对象列表才是确定性门禁。
 */
class LxSourceRetirementTest {

    private fun entry(id: String, name: String, url: String, enabled: Boolean = true) =
        LxSourceEntry(id = id, name = name, url = url, enabled = enabled, version = null, installedAt = 1L)

    private fun migrate(entries: List<LxSourceEntry>) = LxSourceEntry.withNewDefaults(entries)

    @Test
    fun retiredBuiltinRemovedAndCurrentDefaultsFilled() {
        val oldBuiltin = entry(LxSourceEntry.idOf(OLD_URL), "墨澜 Molan", OLD_URL, enabled = false)
        val result = migrate(listOf(oldBuiltin))

        assertFalse("旧出厂源必须被剔除", result.any { it.id == oldBuiltin.id })
        assertEquals("当前内置 5 源必须补齐", 5, result.size)
        assertEquals("补回的是新 URL", 5, result.count { it.url in LxSourceEntry.DEFAULT.map { d -> d.url } })
    }

    @Test
    fun userImportedSourceNeverAutoRemoved() {
        val custom = entry("lx_custom", "我的自定义源", "https://example.com/my.js", enabled = false)
        val result = migrate(listOf(custom))

        assertTrue("用户自定义源必须保留", result.any { it.id == "lx_custom" && !it.enabled })
        assertEquals("5 内置 + 1 自定义", 6, result.size)
    }

    @Test
    fun mixedOldBuiltinAndCustomKeepsOnlyCustom() {
        val old = entry(LxSourceEntry.idOf(OLD_URL), "星海 XingHai", OLD_URL)
        val custom = entry("lx_custom", "自定义", "https://example.com/a.js")
        val result = migrate(listOf(old, custom))

        assertFalse(result.any { it.id == old.id })
        assertTrue(result.any { it.id == custom.id })
        assertEquals(6, result.size)
    }

    @Test
    fun keptEntryPreservesEnabledAndStatus() {
        val kept = LxSourceEntry.DEFAULT[0].copy(enabled = false, installedAt = 123L, lastStatus = "OK")
        val result = migrate(listOf(kept))

        val found = result.first { it.id == kept.id }
        assertFalse("启停状态必须保留", found.enabled)
        assertEquals(123L, found.installedAt)
        assertEquals("OK", found.lastStatus)
    }

    private companion object {
        const val OLD_URL = "https://raw.githubusercontent.com/shiliu6924/lx-music-source/main/墨澜2.3.4.js"
    }
}
