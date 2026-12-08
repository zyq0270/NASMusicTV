package com.nasmusic.tv.backend.network

import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.util.ArtistSplitter
import com.nasmusic.tv.util.BaiduFilenameParser

/**
 * 网盘文件名的**变体身份**解释（纯函数，可单测；短曲重解析扩展，v2.39.42 同版本内第 4 轮修订）。
 *
 * 背景：网盘按文件名存储，[BaiduFilenameParser] 固定「先歌手后歌名」，于是
 * - `周杰伦-晴天.mp3`（两侧无空格的裸 `-` 不在 SEPARATORS 里）→ artist=""、title="周杰伦-晴天"；
 * - `晴天 - 周杰伦.mp3`（歌名在前）→ artist="晴天"、title="周杰伦"，身份整个是反的。
 * 两者都搜不到完整版。本对象只负责「枚举可能的身份 + 排序」，⛔ 不做任何网络调用。
 *
 * ⛔ 与显示契约的边界（评估文档 D1）：不改 [BaiduFilenameParser]、不改 `Song.title/artist`、
 * 不重扫索引；裸半角 `-` 的切分**只在本对象内**发生（显示名仍是 `周杰伦-晴天`）。
 *
 * ⛔ 刻意不复用解析器的两个清洗函数（评估文档订正 6 / 9，均已实测）：
 * - `stripTrackNo` 的 `\d{1,3}` 没有强制分隔符 ⇒ `2002年的第一场雪`→`2年的第一场雪`、
 *   `7 rings`→`rings`、`24K Magic`→`K Magic`。本对象只认「数字 + 显式分隔符 + 空白」；
 * - `clean()` 把 `.` 换成空格 ⇒ `G.E.M.`→`G E M`。本对象保留点号，`_` 只当弱分隔符。
 */
object BaiduFilenameIdentity {

    /** 变体身份上限（全局，去重后）——参数口径表统一值。 */
    const val MAX_IDENTITIES = 3

    /** 本地 token-AND 查询的候选上界（评估文档 D3 / 订正 11）。 */
    const val LOCAL_QUERY_LIMIT = 20

    /** 单源搜索超时（毫秒）：超时按该源无候选处理，保证单次 resolve 预算闭合。 */
    const val SEARCH_TIMEOUT_MS = 3_000L

    /** 时长探测单次超时（毫秒）：本功能注入时覆盖 [com.nasmusic.tv.player.PlayerManager.probeDuration] 的 5s 默认。 */
    const val PROBE_TIMEOUT_MS = 3_000L

    /** 单次 resolve 内时长探测总数上限（URL 指纹去重后）。 */
    const val MAX_PROBES = 3

    /** 单次 resolve 的墙钟预算（毫秒）。 */
    const val RESOLVE_BUDGET_MS = 20_000L

    /**
     * 一个候选身份。两种顺序都会产出（`title=左,artist=右` 与 `title=右,artist=左`），
     * ⛔ 不预设哪侧是歌手。
     *
     * @param strong 来自强分隔符（连字符类）；false = 空格/下划线等弱分隔
     * @param dirEvidence 原曲所在父目录名佐证了其中一侧
     * @param preferred 弱分隔下更像「歌手在左」的读法（左侧 2–10 字且非纯数字）
     */
    data class Identity(
        val title: String,
        val artist: String,
        val strong: Boolean = false,
        val dirEvidence: Boolean = false,
        val preferred: Boolean = false
    ) {
        /** 归一化去重键（与 [RejectedPlayUrlStore.logicalKey] 同口径）。 */
        val key: String get() = keyOf(title, artist)

        /** 查询串：精确模式「歌名 歌手」，扩展模式只用歌名（与搜索层现状一致）。 */
        fun query(extended: Boolean): String =
            if (extended) title.trim()
            else listOf(title, artist).filter { it.isNotBlank() }.joinToString(" ").trim()
    }

    private val BRACKETS_RE = Regex("""[\(\[（【][^\)\]）】]*[\)\]）】]""")
    private val TRAILING_TAGS_RE = Regex(
        """\s*[-–—]\s*(official|mv|hd|hq|lossless|live|remix|cover|伴奏|纯音乐|高清|无损|完整版|live现场)\s*$""",
        RegexOption.IGNORE_CASE
    )

    /** 轨道号前缀：**必须**带显式分隔符（订正 6）。`2002年的第一场雪` / `7 rings` 不受影响。 */
    private val TRACK_NO_RE = Regex("""^\s*(?:cd\s*\d+\s*)?\d{1,3}\s*[-–—.)、]\s+""", RegexOption.IGNORE_CASE)

    /** 弱分隔符：半角/全角空格、Tab、下划线（评估文档 D2 附注）。 */
    private val WEAK_SEP_RE = Regex("""[\s\u3000_]+""")

    /** 强分隔符（含两侧无空格的裸 `-`）。`_-_` 先归一成 `-` 再统一枚举。 */
    private val STRONG_SEP_CHARS = charArrayOf('-', '－', '–', '—')

    private val WHITESPACE_RUN = Regex("""[ \t\u3000]+""")

    fun keyOf(title: String, artist: String): String =
        ArtistSplitter.normalizeKey(title) + "|" + ArtistSplitter.normalizeKey(artist)

    /**
     * 触发谓词（评估文档订正 3）：只有**身份可疑**的网盘歌曲才生成变体。
     *
     * `networkSource=="baidu"` && `path` 非空 && （文件名含强/弱分隔符 || 重解析结果与当前 title/artist 不一致）。
     * ⛔ 不能只按「artist 为空」判：`晴天 - 周杰伦` 两侧均非空，恰恰是最需要修的反向命名。
     */
    fun isSuspicious(song: Song): Boolean {
        if (song.networkSource != "baidu") return false
        val path = song.path ?: return false
        val base = baseName(path) ?: return false
        if (hasStrongSeparator(base) || WEAK_SEP_RE.containsMatchIn(base)) return true
        val (artist, title) = BaiduFilenameParser.parse(path.replace('\\', '/').substringAfterLast('/'))
        return keyOf(title, artist) != keyOf(song.title, song.artist)
    }

    /** 从网盘绝对路径取去扩展名的 basename；无 path / 无文件名返回 null。 */
    fun baseName(path: String?): String? {
        if (path.isNullOrBlank()) return null
        val name = path.replace('\\', '/').substringAfterLast('/').substringBeforeLast('.')
        return name.ifBlank { null }
    }

    /**
     * 原始文件名的**分隔段**（候选侧剥离用，评估文档订正 5）。
     * 先按强分隔符切，无强分隔符再按弱分隔符切；每段做与 [identities] 相同的轻清洗。
     * ⛔ 不对 `parse()` 后的 title 做剥离——那已经丢了另一侧。
     */
    fun segments(rawFilename: String?): List<String> {
        val raw = rawFilename ?: return emptyList()
        // 传入可能是带扩展名的文件名（候选侧兜底用 candidate.title 时通常已无扩展名）
        val base = sanitize(if (raw.contains('.')) raw.substringBeforeLast('.') else raw)
        if (base.isEmpty()) return emptyList()
        val strong = base.split(*STRONG_SEP_CHARS).map { it.trim() }.filter { it.isNotEmpty() }
        if (strong.size >= 2) return strong
        return base.split(WEAK_SEP_RE).map { it.trim() }.filter { it.isNotEmpty() }
    }

    /**
     * 枚举变体身份并按证据排序，去重后取前 [MAX_IDENTITIES] 个。
     *
     * 排序（评估文档 D2）：目录名佐证 > 强分隔（连字符）> 弱分隔（空格）；
     * ⛔ 同级内**不设「歌手在前 > 歌名在前」**——解析器默认就是歌手在前，
     * 把它排第一等于把已知可能错的身份排首位（订正 2）。同级按枚举顺序，
     * 弱分隔内再按「左侧 2–10 字且非纯数字」加权（[Identity.preferred]）。
     *
     * @param path 原曲 `Song.path`（提供 basename 与父目录名佐证）
     */
    fun identities(path: String?): List<Identity> {
        val normalizedPath = path?.replace('\\', '/') ?: return emptyList()
        val base = sanitize(baseName(normalizedPath) ?: return emptyList())
        if (base.isEmpty()) return emptyList()
        val parentDir = normalizedPath.substringBeforeLast('/', "").substringAfterLast('/')

        val out = mutableListOf<Identity>()

        // ── 强分隔：枚举全部连字符位置（订正 7）──
        for (i in base.indices) {
            if (base[i] !in STRONG_SEP_CHARS) continue
            val left = base.substring(0, i).trim()
            val right = base.substring(i + 1).trim()
            // 段内不得再含分隔符：`01 - 周杰伦 - 晴天` 在第一个 `-` 处切会留下「- 晴天」这种脏段。
            // 多分隔符文件名的**完整**分段由 [segments] 负责（候选侧核对用）。
            if (left.any { it in STRONG_SEP_CHARS } || right.any { it in STRONG_SEP_CHARS }) continue
            if (!isPlausibleSegment(left) || !isPlausibleSegment(right)) continue
            // 硬闸门：两侧均 ASCII 且无空格 ⇒ 艺名内的连字符（Jay-Z / T-Pain / AC-DC），不切
            if (isAsciiWord(left) && isAsciiWord(right)) continue
            out += pairOf(left, right, strong = true, dir = parentDir, preferred = false)
        }

        // ── 弱分隔：空格 / `_` / 全角空格 / Tab（r5）──
        val words = base.split(WEAK_SEP_RE).map { it.trim() }.filter { it.isNotEmpty() }
        if (words.size >= 2) {
            for (k in 1 until words.size) {
                // 切分点必须落在「两侧都是 ≥2 字的词」之间：
                // `Jay Chou 晴天` 只允许 Jay Chou | 晴天，不允许 Jay | Chou 晴天（订正 8 单字符过滤）
                if (words[k - 1].length < 2 || words[k].length < 2) continue
                val left = words.subList(0, k).joinToString(" ")
                val right = words.subList(k, words.size).joinToString(" ")
                // 订正 8：切分后过滤单字符段——合并后的整侧也要判，
                // 否则 `Jay Chou 晴天` 会产出 artist="Jay" 这种单字符噪声身份
                if (left.length < 2 || right.length < 2) continue
                // ⛔ 不切开拉丁艺名：`Jay | Chou 晴天` / `邓紫棋 | G.E.M. 光年之外` 这种
                // 「一侧纯拉丁、另一侧拉丁+中文混排」的切分点，是把艺名劈成两半，直接丢弃。
                // 只留 `Jay Chou | 晴天` 这类干净切分（否则噪声身份会挤掉正确身份）。
                if (isMixedScript(left) && isPureLatin(right)) continue
                if (isMixedScript(right) && isPureLatin(left)) continue
                if (!isPlausibleSegment(left) || !isPlausibleSegment(right)) continue
                val dirHit = dirMatches(parentDir, left) || dirMatches(parentDir, right)
                // 闸门（订正 8）：至少一侧含 CJK，或目录名佐证。
                // `Jay Chou` 不切；`Jay Chou 晴天` 可切；`Taylor Swift Love Story` 无佐证不切。
                if (!hasCjk(left) && !hasCjk(right) && !dirHit) continue
                val preferred = left.length in 2..10 && !left.all { it.isDigit() }
                out += weakPairOf(left, right, parentDir, preferred)
            }
        }

        // 稳定排序：目录佐证 > 强分隔 > 弱分隔；同级内「有证据支持的读法」优先
        // （preferred = 该读法的 artist 侧被目录名/拉丁侧/长度启发式佐证），
        // 再同则保持枚举顺序 —— ⛔ 不无条件把「歌手在前」排第一（订正 2）。
        return out.distinctBy { it.key }
            .sortedWith(
                compareByDescending<Identity> { rank(it) }
                    .thenByDescending { it.preferred || it.dirEvidence }
            )
            .take(MAX_IDENTITIES)
    }

    /**
     * 候选侧「剥离并核对」（评估文档订正 5）：候选标题本身也是脏文件名时，
     * 在**原始文件名的分隔段**上去掉一侧，看剩下的是否恰好等于身份的歌名、
     * 被剥离部分是否恰好等于/包含身份的歌手。两种顺序都试。
     *
     * ⛔ 不无条件拆候选标题：`告白气球` 不能因为「拆出来像晴天」就被收成晴天。
     *
     * @return 核对通过的身份；都不通过返回 null（调用方再走原样判等）
     */
    fun stripMatch(
        candidateTitle: String?,
        candidateArtist: String?,
        candidatePath: String?,
        identities: List<Identity>
    ): Identity? {
        if (identities.isEmpty()) return null
        val segs = segments(baseName(candidatePath) ?: candidateTitle)
        if (segs.size < 2) return null
        val cArtist = ArtistSplitter.normalizeKey(candidateArtist.orEmpty())
        for (id in identities) {
            val t = ArtistSplitter.normalizeKey(id.title)
            val a = ArtistSplitter.normalizeKey(id.artist)
            if (t.isEmpty()) continue
            for (i in segs.indices) {
                if (ArtistSplitter.normalizeKey(segs[i]) != t) continue
                val rest = segs.filterIndexed { idx, _ -> idx != i }.joinToString(" ")
                val r = ArtistSplitter.normalizeKey(rest)
                // 被剥离部分须佐证歌手：等于/包含身份歌手，或候选自带的 artist 佐证
                val artistOk = a.isEmpty() || r == a || (a.length >= 2 && r.contains(a)) ||
                    (a.length >= 2 && cArtist.contains(a)) || cArtist == a
                if (artistOk) return id
            }
        }
        return null
    }

    /**
     * 弱分隔的读法选择：**每个切分点只产出证据支持的那个读法**。
     *
     * 为什么不像强分隔那样两种都留：`Jay Chou 晴天` 有 2 个切分点，两种读法都留会产出
     * 4 个身份，上限 3 会把唯一正确的 `晴天 / Jay Chou` 挤掉（多词弱分隔的召回事故）。
     * 强分隔的位置本身就是强证据，两种读法都值得留；弱分隔必须靠证据择一。
     *
     * 证据优先级：目录名 > 纯拉丁侧更像歌手 > 左侧 2–10 字且非纯数字。
     */
    private fun weakPairOf(left: String, right: String, dir: String, preferred: Boolean): List<Identity> {
        val dirLeft = dirMatches(dir, left)
        val dirRight = dirMatches(dir, right)
        val leftCjk = hasCjk(left)
        val rightCjk = hasCjk(right)
        val rightFirst = when {
            dirLeft && !dirRight -> true
            dirRight && !dirLeft -> false
            !leftCjk && rightCjk -> true
            leftCjk && !rightCjk -> false
            else -> preferred
        }
        val dirHit = dirLeft || dirRight
        return if (rightFirst) listOf(Identity(right, left, false, dirHit, true))
        else listOf(Identity(left, right, false, dirHit, true))
    }

    /**
     * 强分隔的两种读法（歌名在前 / 歌手在前都保留），按证据决定谁排前面。
     * ⛔ 无证据时不预设「歌手在前」——解析器默认就是歌手在前（订正 2）。
     */
    private fun pairOf(
        left: String,
        right: String,
        strong: Boolean,
        dir: String,
        preferred: Boolean
    ): List<Identity> {
        val dirLeft = dirMatches(dir, left)
        val dirRight = dirMatches(dir, right)
        val dirHit = dirLeft || dirRight
        val leftCjk = hasCjk(left)
        val rightCjk = hasCjk(right)
        val latinArtistHint = when {
            !leftCjk && rightCjk -> true   // 左纯拉丁 ⇒ 左是歌手 ⇒ title=右
            leftCjk && !rightCjk -> false  // 右纯拉丁 ⇒ 右是歌手 ⇒ title=左
            else -> null
        }
        val rightFirst = when {
            dirLeft && !dirRight -> true
            dirRight && !dirLeft -> false
            latinArtistHint != null -> latinArtistHint
            else -> preferred
        }
        // preferred 标记「这个读法的 artist 侧有证据支持」，用于同级排序
        val rightSupported = dirLeft || latinArtistHint == true || (!dirHit && latinArtistHint == null && preferred)
        val leftSupported = dirRight || latinArtistHint == false
        val rightAsTitle = Identity(right, left, strong, dirHit, rightSupported)
        val leftAsTitle = Identity(left, right, strong, dirHit, leftSupported)
        return if (rightFirst) listOf(rightAsTitle, leftAsTitle) else listOf(leftAsTitle, rightAsTitle)
    }

    /** 排序权重：目录佐证最高，其次强分隔；同权重保持枚举顺序。 */
    private fun rank(id: Identity): Int = when {
        id.dirEvidence -> 3
        id.strong -> 2
        else -> 1
    }

    private fun dirMatches(dir: String, side: String): Boolean {
        if (dir.isBlank() || side.isBlank()) return false
        return ArtistSplitter.normalizeKey(dir) == ArtistSplitter.normalizeKey(side)
    }

    /**
     * 轻清洗（订正 9）：去括号注释与尾部标签、去轨道号前缀、`_`→空格、折叠空白。
     * ⛔ 不把 `.` 换成空格（`G.E.M.` 必须保持原样）。
     */
    private fun sanitize(raw: String): String {
        val noBrackets = raw.replace(BRACKETS_RE, " ").replace(TRAILING_TAGS_RE, " ")
        val noTrack = noBrackets.replace(TRACK_NO_RE, "")
        return noTrack.replace('_', ' ').replace(WHITESPACE_RUN, " ").trim()
    }

    private fun hasStrongSeparator(base: String): Boolean = base.any { it in STRONG_SEP_CHARS }

    private fun isAsciiWord(s: String): Boolean = s.isNotEmpty() && s.all { it.code < 128 && !it.isWhitespace() }

    private fun hasCjk(s: String): Boolean = s.any { it.code in 0x4E00..0x9FFF }

    /** 含至少一个 ASCII 字母且不含 CJK（`Jay` / `Chou` / `G.E.M.`）。 */
    private fun isPureLatin(s: String): Boolean = !hasCjk(s) && s.any { it.isLetter() && it.code < 128 }

    /** 同时含 CJK 与 ASCII 字母（`Chou 晴天` / `G.E.M. 光年之外`）——艺名被劈开的特征。 */
    private fun isMixedScript(s: String): Boolean = hasCjk(s) && s.any { it.isLetter() && it.code < 128 }

    /**
     * 段是否可用：非空、长度 ≥2（过滤单字符噪声，订正 8）、不是纯数字、不是版本词。
     * 版本词复用 [ExtendedCandidateMatcher] 白名单口径（P1-1：`晴天 钢琴版` 的「钢琴版」不是歌手）。
     */
    private fun isPlausibleSegment(s: String): Boolean {
        val t = s.trim()
        if (t.length < 2) return false
        if (t.all { it.isDigit() }) return false
        return !ExtendedCandidateMatcher.isVersionToken(ArtistSplitter.normalizeKey(t))
    }
}