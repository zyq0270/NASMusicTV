package com.nasmusic.tv.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 艺术家详情专辑/歌曲 tab 门禁（FINAL-SPEC §4.10 / §6.6 / §8：ArtistTabsGateTest）。
 */
class ArtistTabsGateTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private fun src(rel: String): String = File(repoRoot, "app/src/main/java/com/nasmusic/tv/$rel").readText(Charsets.UTF_8)

    @Test
    fun `艺术家详情必须有专辑与歌曲两个 tab 且默认专辑`() {
        val screen = src("ui/screens/ArtistDetailScreen.kt")
        assertTrue("缺 ArtistDetailTab 枚举",
            Regex("""enum class ArtistDetailTab\s*\{\s*ALBUMS,\s*SONGS\s*}""").containsMatchIn(screen))
        assertTrue("默认 tab 必须是 ALBUMS", screen.contains("mutableStateOf(ArtistDetailTab.ALBUMS)"))
        assertTrue("必须渲染专辑 tab 内容", screen.contains("ArtistDetailTab.ALBUMS -> albumGrid"))
        assertTrue("必须渲染歌曲 tab 内容", screen.contains("ArtistDetailTab.SONGS -> songList"))
        assertTrue("专辑 tab 按钮必须显示专辑文案", screen.contains("R.string.library_albums"))
        assertTrue("歌曲 tab 按钮必须显示歌曲文案", screen.contains("R.string.library_songs"))
    }

    @Test
    fun `专辑 tab 只列该艺术家专辑`() {
        val branch = src("ui/components/branches/ArtistDetailBranch.kt")
        assertTrue("Branch 必须按艺术家过滤专辑（normalizeKey(it.artist)）", branch.contains("normalizeKey(it.artist) == key"))
        assertTrue("Branch 必须把 albums 传给 ArtistDetailScreen", branch.contains("albums = artistAlbums"))
        assertTrue("Branch 必须接专辑详情点击", branch.contains("onOpenAlbumDetail"))
    }

    @Test
    fun `负向自证 缺歌曲 tab 必须判负`() {
        val broken = "enum class ArtistDetailTab { ALBUMS }"
        assertFalse("护栏空转：单 tab 样本未被检出",
            Regex("""enum class ArtistDetailTab\s*\{\s*ALBUMS,\s*SONGS\s*}""").containsMatchIn(broken))
    }
}
