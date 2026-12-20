package com.nasmusic.tv.ui.theme

import com.nasmusic.tv.testutil.SourceText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * token 裸字面量门禁（方案 §10 / E58；docs/archive/ui-flat-redesign/FINAL-SPEC.md §8 第一行）。
 *
 * 扫 `app/src/main/java/com/nasmusic/tv/ui` 下全部 `.kt` 的**单行**命中
 * （先剥注释——行注释与块注释都不参与匹配，字符串字面量保留）：
 *  - `rounded`：`RoundedCornerShape(<n>.dp)`、具名角参数里的 `.dp` 字面量（`topStart = 16.dp`）、
 *    以及变量入参（`RoundedCornerShape(cornerRadius)`）；
 *    `RoundedCornerShape(percent = 50)` 与整数百分比重载 `RoundedCornerShape(50)` 跳过（圆形不是 token 漂移）。
 *  - `padding`：`.padding(<n>.dp`（括号内首个实参就是 dp 字面量）
 *  - `spacedBy`：`spacedBy(<n>.dp`，**先捕获数值再判集合**，`<n>` 不属于栅格 4/8/12/16/24/32/48/64
 *    （⛔ 不用负向前瞻按前缀判：`40.dp`/`120.dp` 会被前缀 4/12 放行 —— 审查 H9）
 *  - `focusedScale`：`focusedScale = <n>`
 *  - `focusedContainerColor` / `focusedContentColor`：`focusedContainerColor=` / `focusedContentColor=`
 * 口径与 `scripts/audit_ui_token_drift.py` 的 `GATE_PATTERNS` / `gate_hit` 同源 —— 改一处必须同改另一处。
 *
 * 白名单 [WHITELIST_REL]（每行一条，`#` 注释行 / 空行忽略）：
 *   `<仓库根相对路径（正斜杠）>|<key>|<该行 trim 后全文>`（固定 3 段，第 3 段可含 `|`）
 *   - 键**不含行号**（内容稳定型）⇒ Phase 1/2 减少 / 移动行不会让条目失效；
 *     代价：同一文件里两行文本完全相同时一条条目覆盖两行。
 *   - ⛔ 这是**待办清单**不是永久豁免：改掉一处就删一条。
 *   - 过期条目（白名单里有、但当前扫描已无对应命中）同样判红，防止白名单无限膨胀（审查 L11）。
 *   - 重生成：`python scripts/audit_ui_token_drift.py --emit-whitelist app/src/test/resources`
 *     （⚠️ 覆盖写，先人工合并手写条目）。
 *
 * 已知局限（E58，与审计脚本同一口径）：纯单行正则，漏多行调用（跨行参数列表）；补覆盖靠白名单兜住。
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
        /** 8dp 间距栅格（FINAL-SPEC §2）。 */
        val GRID: Set<Int> = setOf(4, 8, 12, 16, 24, 32, 48, 64)

        val DP_LITERAL = Regex("""\d+(?:\.\d+)?\.dp""")
        val PURE_INT = Regex("""\d+""")
        val BARE_IDENT = Regex("""[A-Za-z_][A-Za-z0-9_.]*""")

        /** key 顺序即白名单 key 枚举顺序；正则只负责定位，数值/参数判定在 [matchesRule]。 */
        val RULES: Map<String, Regex> = linkedMapOf(
            "rounded" to Regex("""RoundedCornerShape\(([^)]*)\)"""),
            "padding" to Regex("""\.padding\(\s*\d+\.dp"""),
            "spacedBy" to Regex("""spacedBy\(\s*(\d+)\.dp"""),
            "focusedScale" to Regex("""focusedScale\s*=\s*[\d.]+f?"""),
            "focusedContainerColor" to Regex("""focusedContainerColor\s*="""),
            "focusedContentColor" to Regex("""focusedContentColor\s*="""),
        )

        val RULE_KEYS: List<String> = RULES.keys.toList()

        /**
         * `RoundedCornerShape(<arg>)` 的参数是否属于裸字面量 / 变量入参漂移。
         *  - `percent = 50` / 整数 `50`（百分比重载）⇒ 圆形，不是漂移
         *  - 含 `.dp` 字面量（位置参数或具名角参数 `topStart = 16.dp`）⇒ 漂移
         *  - 纯标识符（变量入参 `RoundedCornerShape(cornerRadius)`）⇒ 漂移
         *  - 具名参数但右侧是 token（`topStart = FlatSpace.s4`）⇒ 合规
         */
        fun isRoundedDriftArg(rawArg: String): Boolean {
            val arg = rawArg.trim()
            if (arg.isEmpty()) return false
            if (arg.startsWith("percent")) return false
            if (PURE_INT.matches(arg)) return false
            if (DP_LITERAL.containsMatchIn(arg)) return true
            return BARE_IDENT.matches(arg)
        }

        /**
         * 单行判据（输入为**已剥注释**的代码行）。
         * 正向扫描与注入回归的负向自检必须喂**同一份谓词**（审查 M8 / M14）。
         */
        fun matchesRule(key: String, code: String): Boolean {
            val rx = RULES.getValue(key)
            return when (key) {
                "rounded" -> rx.findAll(code).any { m -> isRoundedDriftArg(m.groupValues[1]) }
                "spacedBy" -> rx.findAll(code).any { m ->
                    val n = m.groupValues[1].toIntOrNull()
                    n != null && n !in GRID
                }
                else -> rx.containsMatchIn(code)
            }
        }
    }

    // ────────────────── 白名单 ──────────────────

    /** 白名单解析内核（纯函数）：返回（合法键集合, 格式错误行列表）。 */
    private fun parseWhitelist(text: String): Pair<Set<String>, List<String>> {
        val known = RULE_KEYS.toSet()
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
            "白名单格式错误（应为 <相对路径>|<key>|<行 trim 全文>，key ∈ $RULE_KEYS）：\n" +
                malformed.take(20).joinToString("\n") + "\n共 ${malformed.size} 条",
            malformed.isEmpty()
        )
        return out
    }

    // ────────────────── 扫描 ──────────────────

    /** 纯函数内核：对一份源码做「剥注释 → 判据 → 白名单过滤」（注入回归自检直接喂它）。 */
    private fun scanLines(file: String, lines: List<String>, whitelist: Set<String>): List<Hit> {
        val raw = lines.toList()
        val code = SourceText.stripComments(raw.joinToString("\n")).split("\n")
        val out = mutableListOf<Hit>()
        raw.forEachIndexed { i, line ->
            val codeLine = code.getOrElse(i) { "" }
            val text = line.trim()
            for (key in RULE_KEYS) {
                if (!matchesRule(key, codeLine)) continue
                val hit = Hit(file, i + 1, key, text)
                if (hit.id !in whitelist) out += hit
            }
        }
        return out
    }

    private fun scanWith(whitelist: Set<String>): List<Hit> {
        assertTrue("扫描根不存在：$uiRel", uiDir.isDirectory)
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
        val hits = scanWith(loadWhitelist())
        assertTrue(
            "仍有 ${hits.size} 处裸字面量（详见 SITES.md；未入白名单的先登记再改，或直接换成 FlatToken）：\n" +
                hits.take(20).joinToString("\n") { "${it.file}:${it.line} [${it.key}] ${it.text.take(120)}" } +
                if (hits.size > 20) "\n… 其余 ${hits.size - 20} 处略（共 ${hits.size} 处）" else "",
            hits.isEmpty()
        )
    }

    @Test
    fun `白名单不得包含过期条目`() {
        val whitelist = loadWhitelist()
        val currentIds = scanWith(emptySet()).map { it.id }.toSet()
        val stale = whitelist - currentIds
        assertTrue(
            "白名单有 ${stale.size} 条过期条目（当前扫描已无对应命中，应删除）：\n" +
                stale.take(20).joinToString("\n") { it.take(160) },
            stale.isEmpty()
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
        // 同一份谓词做负向自检（审查 M8 / M14：负向不得另写一套判据）
        assertTrue("判据失效：focusedScale = 1.08f 未命中", matchesRule("focusedScale", "focusedScale = 1.08f"))
        assertTrue("判据失效：focusedContainerColor = 未命中", matchesRule("focusedContainerColor", "focusedContainerColor = c,"))
        assertTrue("判据失效：focusedContentColor = 未命中", matchesRule("focusedContentColor", "focusedContentColor = c,"))
        // 栅格 spacedBy 不命中；非栅格必须命中（含前缀与栅格数字相同的 40/80/120/128/480 —— 审查 H9）
        assertFalse("误报：spacedBy(16.dp) 是栅格值", matchesRule("spacedBy", "Arrangement.spacedBy(16.dp)"))
        assertTrue("判据失效：spacedBy(20.dp) 非栅格值未命中", matchesRule("spacedBy", "Arrangement.spacedBy(20.dp)"))
        for (v in listOf(40, 80, 120, 128, 240, 320, 480, 640)) {
            assertTrue(
                "判据失效：spacedBy($v.dp) 被前缀栅格值放行",
                matchesRule("spacedBy", "Arrangement.spacedBy($v.dp)")
            )
        }
        // 具名角参数 / 变量入参必须命中；token 具名参数与百分比重载不得误报（审查 L11）
        assertTrue(
            "判据失效：具名角参数字面量未命中",
            matchesRule("rounded", ".clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))")
        )
        assertTrue(
            "判据失效：变量入参未命中",
            matchesRule("rounded", "val shape = RoundedCornerShape(cornerRadius)")
        )
        assertFalse(
            "误报：具名角参数传 token 被命中",
            matchesRule("rounded", "RoundedCornerShape(topStart = FlatSpace.s4, topEnd = FlatSpace.s4)")
        )
        assertFalse("误报：percent = 50 被命中", matchesRule("rounded", "RoundedCornerShape(percent = 50)"))
        assertFalse("误报：整数百分比重载被命中", matchesRule("rounded", "shape = RoundedCornerShape(50),"))
        // 剥注释（审查 M8）：行注释 / 块注释里的示例不得命中
        assertTrue(
            "误报：行注释里的示例被命中",
            scanLines("x.kt", listOf("// Box(Modifier.padding(14.dp))"), emptySet()).isEmpty()
        )
        assertTrue(
            "误报：块注释里的示例被命中",
            scanLines("x.kt", listOf("/*", "Box(Modifier.padding(14.dp))", "*/"), emptySet()).isEmpty()
        )
        // 字符串里的 // 不是注释（URL 不被截断）
        assertTrue(
            "误报：字符串里的 URL 被当注释截断",
            scanLines("x.kt", listOf("""val u = "http://x" + "♪" """.trim()), emptySet()).isEmpty()
        )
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
