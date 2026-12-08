package com.nasmusic.tv.backend.network

import com.nasmusic.tv.util.ArtistSplitter

/**
 * 短曲重解析的候选判据（纯函数，可单测；v2.39.42 同版本内第 3 轮修订）。
 *
 * 同源层优先，同源没有才扩展多源；两层各自按「扩展重解析范围」开关二选一：
 * - 关：关键词「歌名 + 歌手」，只收**同名同歌手**（[isSameNameSameArtist]）；
 * - 开：**仅按歌名**搜——网盘里歌手记成空或「-」的同名曲用「歌名 + 歌手」根本搜不出来——
 *   再用 [isAcceptable] 收窄：歌手未标注或与原歌手一致，标题全等或
 *   「原标题 + 白名单版本后缀」（live / 现场版 / 完整版 …）。
 *
 * ⛔ live / 歌手「-」/ 同歌手同名**不做优先级排序**：先找到可用者即用。
 * ⛔ 另一位**具名**歌手的同名曲（翻唱）不收——那不是「同一首歌的另一个版本」。
 */
object ExtendedCandidateMatcher {

    /** 未标注歌手的常见写法（归一化后比较）。 */
    private val UNKNOWN_ARTISTS = setOf(
        "", "-", "—", "–", "--", "－", "未知", "未知歌手", "未知艺人", "未知艺术家",
        "佚名", "unknown", "无"
    )

    /** 版本后缀白名单（归一化后做包含判断）。 */
    private val VERSION_TOKENS = listOf(
        "live", "现场", "dj", "remix", "伴奏", "纯音乐", "instrumental", "acoustic",
        "清唱", "完整版", "加长版", "钢琴版", "吉他版", "粤语版", "国语版"
    )

    /**
     * 是否是白名单版本词（`live` / `钢琴版` / `伴奏` …）。
     *
     * 给文件名变体解析用：`晴天 钢琴版` 按空格切分时，「钢琴版」不是歌手，必须挡掉
     * （短曲重解析扩展 P1-1）。入参需先归一化（[ArtistSplitter.normalizeKey]）。
     *
     * ⚠️ 与 [isVersionVariant] 的「后缀 contains」不同：这里判的是**整段是不是版本词**，
     * 只认全等或「版本词 + 最多 2 字」（`live版` / `现场版`）。
     * ⛔ 不能用裸 contains——那会把歌名 `Alive` 当成 `live` 版本词整段丢掉。
     */
    fun isVersionToken(normalized: String): Boolean =
        normalized.isNotEmpty() && VERSION_TOKENS.any {
            normalized == it || (normalized.length <= it.length + 2 && normalized.startsWith(it))
        }

    fun isUnknownArtist(artist: String?): Boolean {
        val a = ArtistSplitter.normalizeKey(artist.orEmpty())
        return a in UNKNOWN_ARTISTS
    }

    /** 与原歌手一致：全等，或任一方把另一方并列在内（「周杰伦/费玉清」）。 */
    fun isSameArtist(candidate: String?, original: String?): Boolean {
        val c = ArtistSplitter.normalizeKey(candidate.orEmpty())
        val o = ArtistSplitter.normalizeKey(original.orEmpty())
        if (c.isEmpty() || o.isEmpty()) return false
        if (c == o) return true
        // 包含判断要求被包含方至少 2 个字符，避免单字歌手名误伤
        if (c.length >= 2 && o.contains(c)) return true
        if (o.length >= 2 && c.contains(o)) return true
        return false
    }

    fun isExactTitle(candidateTitle: String?, originalTitle: String?): Boolean {
        val c = ArtistSplitter.normalizeKey(candidateTitle.orEmpty())
        val o = ArtistSplitter.normalizeKey(originalTitle.orEmpty())
        return c.isNotEmpty() && c == o
    }

    /** 「原标题 + 白名单版本后缀」：`晴天 live` / `晴天（现场版）` / `晴天完整版`。 */
    fun isVersionVariant(candidateTitle: String?, originalTitle: String?): Boolean {
        val c = ArtistSplitter.normalizeKey(candidateTitle.orEmpty())
        val o = ArtistSplitter.normalizeKey(originalTitle.orEmpty())
        if (c.length <= o.length || o.isEmpty() || !c.startsWith(o)) return false
        val rest = c.substring(o.length)
        return VERSION_TOKENS.any { rest.contains(it) }
    }

    /** 开关关闭时的判据：歌名全等且歌手一致；原歌手为空时无从判歌手，只按歌名全等收。 */
    fun isSameNameSameArtist(
        candidateTitle: String?,
        candidateArtist: String?,
        originalTitle: String?,
        originalArtist: String?
    ): Boolean {
        if (!isExactTitle(candidateTitle, originalTitle)) return false
        val o = ArtistSplitter.normalizeKey(originalArtist.orEmpty())
        return o.isEmpty() || isSameArtist(candidateArtist, originalArtist)
    }

    /**
     * 开关打开时的判据：标题全等或版本变体，且歌手未标注或与原歌手一致。
     * 只给「收 / 不收」，不给优先级——调用方按搜索结果顺序取先找到的可用者。
     */
    fun isAcceptable(
        candidateTitle: String?,
        candidateArtist: String?,
        originalTitle: String?,
        originalArtist: String?
    ): Boolean {
        if (!isExactTitle(candidateTitle, originalTitle) &&
            !isVersionVariant(candidateTitle, originalTitle)
        ) {
            return false
        }
        return isUnknownArtist(candidateArtist) || isSameArtist(candidateArtist, originalArtist)
    }
}
