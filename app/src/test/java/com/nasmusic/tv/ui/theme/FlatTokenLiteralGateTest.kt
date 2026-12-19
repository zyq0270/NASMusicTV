package com.nasmusic.tv.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * token 裸字面量门禁（方案 §10 / E58；docs/ui-flat-redesign/FINAL-SPEC.md §8 第一行）。
 *
 * 扫 `app/src/main/java/com/nasmusic/tv/ui` 下全部 `.kt` 的**单行**命中：
 *  - `rounded`：`RoundedCornerShape(<n>.dp)`
 *  - `padding`：`.padding(<n>.dp`（括号内首个实参就是 dp 字面量）
 *  - `spacedBy`：`spacedBy(<n>.dp`，且 `<n>` 不属于栅格 4/8/12/16/24/32/48/64
 *  - `focusedScale`：`focusedScale = <n>`
 *  - `focusedContainerColor` / `focusedContentColor`：`focusedContainerColor=` / `focusedContentColor=`
 *  - `RoundedCornerShape(percent = 50)` 所在行整行跳过（百分比圆角不是 token 漂移）
 * 口径与 `scripts/audit_ui_token_drift.py` 的 `PATTERNS` 同源 —— 改一处必须同改另一处。
 *
 * 白名单 [WHITELIST_REL]（每行一条，`#` 注释行 / 空行忽略）：
 *   `<仓库根相对路径（正斜杠）>|<key>|<该行 trim 后全文>`（固定 3 段，第 3 段可含 `|`）
 *   - 键**不含行号**（内容稳定型）⇒ Phase 1/2 减少 / 移动行不会让条目失效；
 *     代价：同一文件里两行文本完全相同时一条条目覆盖两行。
 *   - ⛔ 这是**待办清单**不是永久豁免：改掉一处就删一条。
 *   - 重生成：`python scripts/audit_ui_token_drift.py --emit-whitelist app/src/test/resources`
 *     （⚠️ 覆盖写，先人工合并手写条目）。
 *
 * 已知局限（E58，与审计脚本同一口径）：纯单行正则，漏多行调用与具名角参数；补覆盖靠白名单兜住。
 */
class FlatTokenLiteralGateTest {

    private val uiRel = "app/src/main/java/com/nasmusic/tv/ui"
    private val whitelistRel = "app/src/test/resources/flat_token_whitelist.txt"

    /** 测试 CWD 可能是仓库根，也可能是 `app/` 模块目录（仿 LibrarySearchConsistencyGateTest）。 */
    private val repoRoot: File = run {
        val cwd = File("").absoluteFile
        if (File(cwd, "app/src/main/java").isDirectory) cwd
        else cwd.parentFile?.takeIf { File(it, "app").isDirectory } ?: cwd
    }

    private val uiDir = File(repoRoot, uiRel)
    private val whitelistFile = File(repoRoot, whitelistRel)

    private data class Hit(val file: String, val line: Int, val key: String, val text: String) {
        /** 内容稳定型白名单键：路径 | key | 该行 trim 后全文（不含行号）。 */
        val id: String get() = "$file|$key|$text"
    }

    private fun rel(f: File): String =
        repoRoot.toPath().relativize(f.absoluteFile.toPath()).toString().replace('\\', '/')

    // ────────────────── 判据（单行） ──────────────────

    private companion object {
        const val PERCENT_50 = "RoundedCornerShape(percent = 50)"

        val RULES: List<Pair<String, Regex>> = listOf(
            "rounded" to Regex("RoundedCornerShape\\(\\s*\\d+\\.dp"),
            "padding" to Regex("\\.padding\\(\\s*\\d+\\.dp"),
            "spacedBy" to Regex("spacedBy\\(\\s*(?!4|8|12|16|24|32|48|64)\\d+\\.dp"),
            "focusedScale" to Regex("focusedScale\\s*=\\s*[\\d.]+f?"),
            "focusedContainerColor" to Regex("focusedContainerColor\\s*="),
            "focusedContentColor" to Regex("focusedContentColor\\s*="),
        )
    }

    // ────────────────── 白名单 ──────────────────

    /** 白名单解析内核（纯函数）：返回（合法键集合, 格式错误行列表）。 */
    private fun parseWhitelist(text: String): Pair<Set<String>, List<String>> {
        val known = RULES.map { it.first }.toSet()
        val malformed = mutableListOf<String>()
        val out = mutableSetOf<String>()
        text.lines().forEachIndexed { i, raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val parts = line.split("|", limit = 3)
            if (parts.size != 3 || parts[0].isBlank() || parts[2].isBlank()) {
                malformed += "$whitelistRel:${i + 1}: 缺段或空段：${line.take(100)}"
            } else if (parts[1] !in known) {
                malformed += "$whitelistRel:${i + 1}: 未知 key「${parts[1]}」"
            } else {
                out += line
            }
        }
        return out to malformed
    }

    /** 读白名单文件并校验格式（固定 3 段、key 合法）；返回键集合。 */
    private fun loadWhitelist(): Set<String> {
        if (!whitelistFile.isFile) {
            throw AssertionError("白名单文件缺失：$whitelistRel（应为表头 + 条目，可用 --emit-whitelist 生成）")
        }
        val (out, malformed) = parseWhitelist(whitelistFile.readText(Charsets.UTF_8))
        assertTrue(
            "白名单格式错误（应为 <相对路径>|<key>|<行 trim 全文>，key ∈ ${RULES.map { it.first }}）：\n" +
                malformed.take(20).joinToString("\n") + "\n共 ${malformed.size} 条",
            malformed.isEmpty()
        )
        return out
    }

    // ────────────────── 扫描 ──────────────────

    /** 纯函数内核：对一份源码行做判据 + 白名单过滤（注入回归自检直接喂它）。 */
    private fun scanLines(file: String, lines: List<String>, whitelist: Set<String>): List<Hit> {
        val out = mutableListOf<Hit>()
        lines.forEachIndexed { i, line ->
            if (line.contains(PERCENT_50)) return@forEachIndexed
            val text = line.trim()
            for ((key, rx) in RULES) {
                if (!rx.containsMatchIn(line)) continue
                val hit = Hit(file, i + 1, key, text)
                if (hit.id !in whitelist) out += hit
            }
        }
        return out
    }

    private fun scan(): List<Hit> {
        assertTrue("扫描根不存在：$uiRel", uiDir.isDirectory)
        val whitelist = loadWhitelist()
        val hits = mutableListOf<Hit>()
        uiDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { rel(it) }
            .forEach { f -> hits += scanLines(rel(f), f.readLines(Charsets.UTF_8), whitelist) }
        return hits
    }

    // ────────────────── 测试 ──────────────────

    @Test
    fun `ui 目录不得残留 token 裸字面量`() {
        val hits = scan()
        assertTrue(
            "仍有 ${hits.size} 处裸字面量（详见 SITES.md；未入白名单的先登记再改，或直接换成 FlatToken）：\n" +
                hits.take(20).joinToString("\n") { "${it.file}:${it.line} [${it.key}] ${it.text.take(120)}" } +
                if (hits.size > 20) "\n… 其余 ${hits.size - 20} 处略（共 ${hits.size} 处）" else "",
            hits.isEmpty()
        )
    }

    @Test
    fun `判据必须对注入回归生效`() {
        // 反向（正例）：带裸字面量的源码行，每个 key 都必须命中
        val regressed = "Box(Modifier.padding(14.dp).padding(horizontal = 4.dp).clip(RoundedCornerShape(6.dp)))"
        val hits = scanLines("x.kt", listOf(regressed), emptySet())
        assertEquals(
            "判据失效：注入行应同时命中 padding / rounded",
            setOf("padding", "rounded"),
            hits.map { it.key }.toSet()
        )
        assertTrue(
            "判据失效：focusedScale = 1.08f 未命中",
            RULES.first { it.first == "focusedScale" }.second.containsMatchIn("focusedScale = 1.08f")
        )
        assertTrue(
            "判据失效：focusedContainerColor = 未命中",
            RULES.first { it.first == "focusedContainerColor" }.second.containsMatchIn("focusedContainerColor = c,")
        )
        assertTrue(
            "判据失效：focusedContentColor = 未命中",
            RULES.first { it.first == "focusedContentColor" }.second.containsMatchIn("focusedContentColor = c,")
        )
        // 栅格 spacedBy 不命中；非栅格必须命中
        val spaced = RULES.first { it.first == "spacedBy" }.second
        assertFalse("误报：spacedBy(16.dp) 是栅格值", spaced.containsMatchIn("Arrangement.spacedBy(16.dp)"))
        assertTrue("判据失效：spacedBy(20.dp) 非栅格值未命中", spaced.containsMatchIn("Arrangement.spacedBy(20.dp)"))
        // 正向（负例）：token 引用不得命中
        val fixed = "Box(Modifier.padding(FlatSpace.s3).clip(FlatShape.xs))"
        assertTrue(
            "误报：token 引用被命中 $fixed",
            scanLines("x.kt", listOf(fixed), emptySet()).isEmpty()
        )
        // 白名单语义：内容稳定型键（不含行号）命中即豁免；改一字必须重新报红
        val one = listOf("Box(Modifier.padding(14.dp))")
        val hit = scanLines("x.kt", one, emptySet()).single()
        assertEquals("x.kt|padding|Box(Modifier.padding(14.dp))", hit.id)
        assertTrue(
            "白名单失效：键完全匹配后仍报红",
            scanLines("x.kt", one, setOf("x.kt|padding|Box(Modifier.padding(14.dp))")).isEmpty()
        )
        assertEquals(
            "白名单过宽：行文本变了不该被旧条目豁免",
            1,
            scanLines("x.kt", listOf("Box(Modifier.padding(18.dp))"), setOf(hit.id)).size
        )
        assertEquals(
            "白名单过宽：key 不同不该被豁免（rounded 条目不该豁免 padding 命中）",
            1,
            scanLines("x.kt", one, setOf("x.kt|rounded|Box(Modifier.padding(14.dp))")).size
        )
        assertEquals(
            "白名单过宽：路径不同不该被豁免",
            1,
            scanLines("y.kt", one, setOf(hit.id)).size
        )
        // 行号变化不影响豁免（内容稳定型）
        val shifted = listOf(
            "// 新增一行把原命中行下移",
            "Box(Modifier.padding(14.dp))",
        )
        assertTrue(
            "白名单键不该含行号：下移一行后旧键就失效了",
            scanLines("x.kt", shifted, setOf(hit.id)).isEmpty()
        )
    }

    @Test
    fun `白名单文件必须存在且每条键格式合法`() {
        // loadWhitelist 内部对格式做断言；这里显式跑一遍并打印条目数便于审阅
        val wl = loadWhitelist()
        assertTrue("白名单条目过多（${wl.size} 条）：延长待办清单不会让门禁变绿，应逐条收敛", wl.size < 5000)

        // 反向自检：格式校验本身不得空转 —— 缺段 / 未知 key 必须被判为非法，合法行必须被接收
        val sample = listOf(
            "# 注释行忽略",
            "",
            "app/src/main/java/com/nasmusic/tv/ui/A.kt|padding|Box(Modifier.padding(14.dp))",
            "app/src/main/java/com/nasmusic/tv/ui/A.kt|padding", // 缺第 3 段
            "app/src/main/java/com/nasmusic/tv/ui/A.kt|notakey|Box(Modifier.padding(14.dp))",
        ).joinToString("\n")
        val (ok, bad) = parseWhitelist(sample)
        assertEquals("合法行应被接收 1 条", 1, ok.size)
        assertEquals("应判出 2 条格式错误（缺段 + 未知 key）", 2, bad.size)
    }
}
