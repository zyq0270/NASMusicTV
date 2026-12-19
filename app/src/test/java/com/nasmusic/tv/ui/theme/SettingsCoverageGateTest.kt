package com.nasmusic.tv.ui.theme

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 设置覆盖门禁（FINAL-SPEC §4.7 / §5.3 / §8：SettingsCoverageGateTest）。
 */
class SettingsCoverageGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private fun src(rel: String): String = File(repoRoot, "app/src/main/java/com/nasmusic/tv/$rel").readText(Charsets.UTF_8)

    @Test
    fun `设置必须有 12 分区 3 组与 48 张分组卡`() {
        val section = src("ui/screens/settings/SettingsSection.kt")
        assertTrue("缺 SettingsGroup 三组",
            Regex("""enum class SettingsGroup\([^)]*\)\s*\{[^}]*PLAYBACK_EXPERIENCE[^}]*CONTENT_SOURCES[^}]*SYSTEM_MAINTENANCE""", RegexOption.DOT_MATCHES_ALL).containsMatchIn(section))
        val enumBody = section.substringAfter("enum class SettingsSection(").substringBefore("\n}")
        val entries = Regex("""\n\s+(GENERAL|PLAYBACK|LYRICS_KARAOKE|VISUAL_EFFECTS|PHOTO_WALL|SOURCES|DOWNLOAD|CACHE|NETWORK|DATA|ABOUT|LOGS)\(""").findAll(enumBody).count()
        assertTrue("设置分区必须 12 个（当前 $entries）", entries == 12)
        val groupRefs = Regex("""SettingsGroup\.(PLAYBACK_EXPERIENCE|CONTENT_SOURCES|SYSTEM_MAINTENANCE)""").findAll(enumBody).count()
        assertTrue("12 个分区必须全部带 group（当前 $groupRefs）", groupRefs == 12)

        val dir = File(repoRoot, "app/src/main/java/com/nasmusic/tv/ui/screens/settings")
        val calls = dir.listFiles { f -> f.name.endsWith(".kt") }.orEmpty().sumOf { f ->
            val t = f.readText(Charsets.UTF_8)
            Regex("""SettingsGroupCard\(""").findAll(t).count() - Regex("""fun SettingsGroupCard\(""").findAll(t).count()
        }
        assertTrue("设置分组卡必须 48 张（当前 $calls）", calls == 48)
        assertTrue("侧栏宽度必须 264dp", src("ui/screens/SettingsScreen.kt").contains(".width(264.dp)"))
    }

    @Test
    fun `缓存 4 统计卡与来源页新入口必须存在`() {
        val cache = src("ui/screens/settings/CacheSettingsSection.kt")
        val statCalls = Regex("""CacheStatCard\(""").findAll(cache).count() - 1
        assertTrue("缓存页必须 4 个统计卡（当前 $statCalls）", statCalls == 4)
        val sources = src("ui/screens/settings/SourcesSettingsSection.kt")
        assertTrue("来源页必须新增歌单卡", sources.contains("R.string.settings_group_playlists"))
        assertTrue("来源页必须有服务端歌单入口", sources.contains("actions.onOpenServerPlaylists"))
        assertTrue("来源页必须有推送到 NAS 入口", sources.contains("actions.onPushLocalPlaylists"))
        assertTrue("百度网盘卡必须有浏览网盘入口", sources.contains("R.string.settings_browse_netdisk"))
        assertTrue("SettingsScreenParams 必须接 onOpenNetdisk", src("ui/screens/SettingsScreen.kt").contains("val onOpenNetdisk"))
        assertTrue("SettingsBranch 必须接网盘导航", src("ui/components/branches/SettingsBranch.kt").contains("Screen.Netdisk"))
    }
}
