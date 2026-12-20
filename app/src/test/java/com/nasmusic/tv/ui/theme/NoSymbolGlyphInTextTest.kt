package com.nasmusic.tv.ui.theme

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 图标位符号门禁（方案 §4.5 / E52；docs/archive/ui-flat-redesign/FINAL-SPEC.md §8 最后一行）。
 *
 * 判据（与 `scripts/audit_ui_token_drift.py` 的 `SYMBOLS` 同源 —— 改一处必须同改另一处）：
 *  - `.kt`（`app/src/main/java/com/nasmusic/tv/ui` 下全部）：**先剥注释**（行注释 / 块注释），
 *    再只看双引号字符串字面量内的内容（注释 / KDoc 里的符号不是用户可见文案；
 *    与审计脚本 `symbols` 口径一致）。ASCII 符号（`Aa`）按词边界匹配，`Aac` 不误报（审查 M8）。
 *  - `values/strings.xml` 与 `values-en/strings.xml`：**整行**扫描（XML 注释行同样算，先登记再改）。
 *
 * ⛔ 不追求"所有符号清零"——文案排版符 `→ ⇒ ① ② − ·` 留在 `LAYOUT_CHARS`，**不在**图标位集合里，
 * 永远不命中（面包屑箭头、步骤号、减号必须保留）。
 *
 * 白名单 [WHITELIST_REL]（每行一条，`#` 注释行 / 空行忽略）：
 *   `<仓库根相对路径（正斜杠）>|<图标位符号>|<该行 trim 后全文>`（固定 3 段，第 3 段可含 `|`）
 *   - 键**不含行号**（内容稳定型）⇒ 减少 / 移动行不会让条目失效；
 *   - ⛔ 待办清单，不是永久豁免：改成矢量图标 / 去掉符号后删条目；
 *   - 重生成：`python scripts/audit_ui_token_drift.py --emit-whitelist app/src/test/resources`
 *     （⚠️ 覆盖写，先人工合并手写条目）。
 */
class NoSymbolGlyphInTextTest {

    private val whitelistRel = "app/src/test/resources/flat_symbol_whitelist.txt"

    /** 图标位符号（应换矢量图标）。逐条字符串字面量 —— 含非 BMP 字符，⛔ 不要用 "…".map { } 拆。 */
    private val iconGlyphs: List<String> = listOf(
        "♪", "♫", "▶", "⏮", "⏭", "⏸", "⏹", "♥", "♡", "☰", "⚠",
        "✓", "✗", "✕", "✅", "❌", "⬇", "⇣", "⏳",
        "🔒", "📭", "🧠", "⚡", "🎤", "🎬", "🖼", "🔊", "🔁", "↻", "●",
        "📂", "🔍", "🔃",
        "Aa",
    )

    /** 文案排版符（可审阅）：允许出现在文案里，**不是**判据。 */
    private val layoutChars: List<String> = listOf("→", "⇒", "①", "②", "−", "·")

    private val ktRootRel = "app/src/main/java/com/nasmusic/tv/ui"
    private val xmlRel = listOf(
        "app/src/main/res/values/strings.xml",
        "app/src/main/res/values-en/strings.xml",
    )

    /** 测试 CWD 可能是仓库根，也可能是 `app/` 模块目录（仿 LibrarySearchConsistencyGateTest）。 */
    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private val whitelistFile = File(repoRoot, whitelistRel)

    private data class Hit(val file: String, val line: Int, val glyph: String, val text: String) {
        /** 内容稳定型白名单键：路径 | 图标位符号 | 该行 trim 后全文（不含行号）。 */
        val id: String get() = "$file|$glyph|$text"
    }

    private fun rel(f: File): String =
        repoRoot.toPath().relativize(f.absoluteFile.toPath()).toString().replace('\\', '/')

    // ────────────────── 白名单 ──────────────────

    /** 白名单解析内核（纯函数）：返回（合法键集合, 格式错误行列表）。 */
    private fun parseWhitelist(text: String): Pair<Set<String>, List<String>> {
        val known = iconGlyphs.toSet()
        val malformed = mutableListOf<String>()
        val out = mutableSetOf<String>()
        text.lines().forEachIndexed { i, raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val parts = line.split("|", limit = 3)
            if (parts.size != 3 || parts[0].isBlank() || parts[2].isBlank()) {
                malformed += "$whitelistRel:${i + 1}: 缺段或空段：${line.take(100)}"
            } else if (parts[1] !in known) {
                malformed += "$whitelistRel:${i + 1}: 符号「${parts[1]}」不在图标位集合内"
            } else {
                out += line
            }
        }
        return out to malformed
    }

    private fun loadWhitelist(): Set<String> {
        if (!whitelistFile.isFile) {
            throw AssertionError("白名单文件缺失：$whitelistRel（应为表头 + 条目，可用 --emit-whitelist 生成）")
        }
        val (out, malformed) = parseWhitelist(whitelistFile.readText(Charsets.UTF_8))
        assertTrue(
            "白名单格式错误（应为 <相对路径>|<图标位符号>|<行 trim 全文>）：\n" +
                malformed.take(20).joinToString("\n") + "\n共 ${malformed.size} 条",
            malformed.isEmpty()
        )
        return out
    }

    // ────────────────── 扫描内核（纯函数，注入自检直接喂它） ──────────────────

    /**
     * 单条符号在字符串内容里是否出现。
     * ASCII 符号按词边界匹配（`Aa` 不得命中 `Aac`）；非 ASCII 符号直接包含匹配。
     */
    private fun glyphIn(content: String, glyph: String): Boolean =
        if (glyph.all { it.code < 128 }) {
            Regex("(?<![A-Za-z0-9])" + Regex.escape(glyph) + "(?![A-Za-z0-9])").containsMatchIn(content)
        } else {
            content.contains(glyph)
        }

    /** `.kt` 行：先剥注释，再看双引号字符串字面量内的内容（与审计脚本 `symbols` 口径一致）。 */
    private fun scanKtLine(
        file: String,
        lineNo: Int,
        line: String,
        whitelist: Set<String>,
        rawText: String = line,
    ): List<Hit> {
        val code = SourceText.stripComments(line)
        val glyphsInLine = linkedSetOf<String>()
        for (m in STRING_LITERAL.findAll(code)) {
            val content = m.groupValues[1]
            for (g in iconGlyphs) if (glyphIn(content, g)) glyphsInLine += g
        }
        return glyphsInLine.map { g -> Hit(file, lineNo, g, rawText.trim()) }.filter { it.id !in whitelist }
    }

    /** `strings.xml` 行：整行扫（XML 注释里的符号同样记一条，先登记再改）。 */
    private fun scanXmlLine(file: String, lineNo: Int, line: String, whitelist: Set<String>): List<Hit> =
        iconGlyphs.filter { glyphIn(line, it) }
            .map { g -> Hit(file, lineNo, g, line.trim()) }
            .filter { it.id !in whitelist }

    private fun scan(whitelist: Set<String>): List<Hit> {
        val hits = mutableListOf<Hit>()
        val ktRoot = File(repoRoot, ktRootRel)
        assertTrue("扫描根不存在：$ktRootRel", ktRoot.isDirectory)
        ktRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { rel(it) }
            .forEach { f ->
                val r = rel(f)
                val rawLines = f.readLines(Charsets.UTF_8)
                val codeLines = SourceText.stripComments(rawLines.joinToString("\n")).split("\n")
                rawLines.forEachIndexed { i, raw ->
                    hits += scanKtLine(r, i + 1, codeLines.getOrElse(i) { "" }, whitelist, rawText = raw)
                }
            }
        for (xr in xmlRel) {
            val f = File(repoRoot, xr)
            if (!f.isFile) continue
            f.readLines(Charsets.UTF_8).forEachIndexed { i, line ->
                hits += scanXmlLine(xr, i + 1, line, whitelist)
            }
        }
        return hits
    }

    // ────────────────── 测试 ──────────────────

    @Test
    fun `图标位符号必须清零`() {
        val hits = scan(loadWhitelist())
        assertTrue(
            "仍有 ${hits.size} 处图标位符号（应改矢量图标；未入白名单的先登记）：\n" +
                hits.take(20).joinToString("\n") {
                    "${it.file}:${it.line} [${it.glyph}] ${it.text.take(120)}"
                } +
                if (hits.size > 20) "\n… 其余 ${hits.size - 20} 处略（共 ${hits.size} 处）" else "",
            hits.isEmpty()
        )
    }

    @Test
    fun `判据必须对注入回归生效`() {
        val none = emptySet<String>()
        // 正例：Kotlin 字符串里的图标位符号必须命中
        assertEquals(
            listOf("♪"),
            scanKtLine("x.kt", 1, """Text("♪ 随机播放")""", none).map { it.glyph }
        )
        // 非 BMP 符号（🎤 / 🎬）必须命中：Kotlin Char 是 UTF-16 码元，按字符迭代会拆坏
        assertEquals(
            listOf("🎤"),
            scanKtLine("x.kt", 1, """label = "🎤 唱" """, none).map { it.glyph }
        )
        assertEquals(
            listOf("🎬"),
            scanKtLine("x.kt", 1, """label = "🎬 MTV" """, none).map { it.glyph }
        )
        assertEquals(
            listOf("Aa"),
            scanKtLine("x.kt", 1, """label = "Aa 字号" """, none).map { it.glyph }
        )
        // 审查 M9：⏳ 必须纳入判据
        assertEquals(
            listOf("⏳"),
            scanKtLine("x.kt", 1, "val token = \"⏳\"", none).map { it.glyph }
        )
        // 审查 M8：ASCII 符号按词边界匹配，词内子串不误报
        assertTrue(
            "误报：Aac 被当成 Aa 图标位符号",
            scanKtLine("x.kt", 1, """val s = "Aac 编码" """, none).isEmpty()
        )
        // 负例：符号只在注释里（不是用户可见文案）不命中 —— 与审计脚本 symbols 口径一致
        assertTrue(
            "误报：注释里的符号不该命中",
            scanKtLine("x.kt", 1, "// ♪ 随机播放 · ▶ 播放", none).isEmpty()
        )
        // 审查 L7：注释里的带引号字符串同样不得命中
        assertTrue(
            "误报：行注释里的字符串字面量被命中",
            scanKtLine("x.kt", 1, "// \"♪ 旧文案\"", none).isEmpty()
        )
        // 负例：纯文案不命中
        assertTrue(
            "误报：无符号文案被命中",
            scanKtLine("x.kt", 1, """Text(stringResource(R.string.play_all))""", none).isEmpty()
        )
        // 负例：排版符 → ⇒ ① ② − · 不是判据（面包屑 / 步骤号 / 减号必须保留）
        assertTrue(
            "误报：排版符被当成图标位符号",
            scanKtLine("x.kt", 1, """Text("曲库 → 专辑  |  步骤 ① − ②")""", none).isEmpty()
        )
        assertTrue("排版符集合不该与图标位集合相交", layoutChars.none { it in iconGlyphs })
        // strings.xml：整行扫描，图标位命中
        assertEquals(
            listOf("▶"),
            scanXmlLine("res/values/strings.xml", 1, """    <string name="x">全部播放 ▶</string>""", none)
                .map { it.glyph }
        )
        // 白名单语义：键 = 路径 | 符号 | 行 trim 全文（不含行号）
        val ktLine = """Text("♪ 随机播放")"""
        val hit = scanKtLine("x.kt", 7, ktLine, none).single()
        assertEquals("x.kt|♪|$ktLine", hit.id)
        assertTrue("白名单失效：键匹配后仍报红", scanKtLine("x.kt", 7, ktLine, setOf(hit.id)).isEmpty())
        assertTrue(
            "白名单键不该含行号：换行号后旧键就失效了",
            scanKtLine("x.kt", 99, ktLine, setOf(hit.id)).isEmpty()
        )
        assertEquals(
            "白名单过宽：行文本改了不该被旧条目豁免",
            1,
            scanKtLine("x.kt", 7, """Text("♪ 单曲循环")""", setOf(hit.id)).size
        )
        assertEquals(
            "白名单过宽：符号不同不该被旧条目豁免",
            1,
            scanKtLine("x.kt", 7, """Text("▶ 随机播放")""", setOf(hit.id)).size
        )
        assertFalse(
            "白名单过宽：路径不同不该被旧条目豁免",
            scanKtLine("y.kt", 7, ktLine, setOf(hit.id)).isEmpty()
        )
    }

    @Test
    fun `白名单文件必须存在且每条键格式合法`() {
        val wl = loadWhitelist()
        assertTrue("白名单条目过多（${wl.size} 条）：这是待办清单，应逐条收敛", wl.size < 5000)

        // 反向自检：格式校验不得空转 —— 缺段 / 未知符号必须判非法，合法行必须被接收
        val sample = listOf(
            "# 注释行忽略",
            "",
            "app/src/main/java/com/nasmusic/tv/ui/A.kt|♪|Text(\"♪ 随机播放\")",
            "app/src/main/java/com/nasmusic/tv/ui/A.kt|♪", // 缺第 3 段
            "app/src/main/java/com/nasmusic/tv/ui/A.kt|→|Text(\"曲库 → 专辑\")", // → 是排版符，不该登记
        ).joinToString("\n")
        val (ok, bad) = parseWhitelist(sample)
        assertEquals("合法行应被接收 1 条", 1, ok.size)
        assertEquals("应判出 2 条格式错误（缺段 + 排版符误登记）", 2, bad.size)
    }

    private companion object {
        val STRING_LITERAL = Regex("\"([^\"]*)\"")
    }
}
