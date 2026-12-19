package com.nasmusic.tv.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 中英 strings 键集对齐门禁（FINAL-SPEC §8 字符串行 / IMPLEMENTATION §10.4）。
 *
 * 缺一侧是**运行期** `getString` 抛 `IllegalArgumentException`（编译不报错），
 * 所以新增文案 / `contentDescription` 必须同步 `values/strings.xml` 与 `values-en/strings.xml`。
 */
class StringsKeyParityTest {

    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/res").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private fun keys(path: String): Set<String> {
        val f = File(repoRoot, path)
        assertTrue("找不到资源文件：${f.absolutePath}", f.isFile)
        return Regex("<string\\s+name=\"([^\"]+)\"")
            .findAll(f.readText(Charsets.UTF_8))
            .map { it.groupValues[1] }
            .toSet()
    }

    @Test
    fun `中英 strings 键集必须一致`() {
        val zh = keys("app/src/main/res/values/strings.xml")
        val en = keys("app/src/main/res/values-en/strings.xml")
        assertTrue("zh strings 为空，扫描口径失效", zh.size > 1000)
        assertEquals("zh-only: ${zh - en}", emptySet<String>(), zh - en)
        assertEquals("en-only: ${en - zh}", emptySet<String>(), en - zh)
    }
}
