package com.nasmusic.tv.data.model

/**
 * 写真素材的质量分级 —— [rank] 越小越清晰，跨源排序时作为第一关键字。
 *
 * [ALBUM] 是「专辑封面 / 歌曲封面」冒充的兜底图，不进写真池（只在解析链末端出现，
 * 由 `ArtistPhotoResolver` 丢弃）。
 */
enum class PhotoQuality(val rank: Int) { HIGH(0), MEDIUM(1), LOW(2), ALBUM(3) }

/** 写真素材的来源。排序时作为 `(quality.rank, sourceRank, 原顺序)` 的第二关键字。 */
enum class ArtistPhotoSource {
    BACKEND_PRIMARY,
    BACKEND_PORTRAIT,
    BACKEND_BACKDROP,
    DEEZER_ARTIST,
    NETEASE_AVATAR,
    KUGOU_AVATAR,
    ALBUM_COVER,
}

/**
 * 一位艺人的一张写真素材。
 *
 * @param artistKey `ArtistSplitter.normalizeKey` 归一化后的键（去重 / 分组的唯一依据）
 * @param artistName 合唱拆分后的展示名
 * @param url 图片地址（队列按 URL 全局去重，合影只保留首次出现）
 * @param source 素材来源
 * @param quality 素材质量分级
 */
data class ArtistPhoto(
    val artistKey: String,
    val artistName: String,
    val url: String,
    val source: ArtistPhotoSource,
    val quality: PhotoQuality,
) {
    /** 是否为「艺人本身的人像」；`false` 表示专辑封面兜底。 */
    val isPortrait: Boolean get() = quality != PhotoQuality.ALBUM
}

/**
 * 一位艺人的写真分组。
 *
 * @param photos 已按 `(quality.rank, sourceRank, 原顺序)` 排序、已按 URL 去重、
 *               数量不超过 [PhotoCarouselPolicy.MAX_PER_ARTIST]
 */
data class ArtistGroup(
    val artistKey: String,
    val artistName: String,
    val photos: List<ArtistPhoto>,
)

/** 跨层共享的艺人头像引用，替代 `MainViewModel` 里的私有 `ResolvedPortrait`。 */
data class ArtistPortraitRef(val url: String, val tier: ArtistCoverTier)

/** 后端多图端点（`getArtistPhotoUrls`）的单条返回值。 */
data class BackendArtistPhoto(val url: String, val quality: PhotoQuality)

/**
 * 写真解析结果（VM → UI 的唯一信号源）。
 *
 * 用 sealed 而非裸 `List<ArtistGroup>`，是为了让「解析中」与「解析完成但确实无图」成为
 * **可区分的 StateFlow 发射**：裸 `emptyList()` 会让两者结构相等而被去重吞掉，导致
 * 首次进入无图歌曲时「回填」effect 不触发、永久卡在 Loading（见 v2.39.51 审阅 High 项）。
 *
 * 每个节点都带 [songId]，UI 据此丢弃过期结果（切歌后旧解析不写回）。
 */
sealed interface PhotoResolution {
    val songId: String

    /** 已发起解析、结果在途。 */
    data class Resolving(override val songId: String) : PhotoResolution

    /**
     * 解析完成。[groups] 可能为空——空即「该歌确认无图」，与 [Resolving] 是不同发射。
     */
    data class Resolved(
        override val songId: String,
        val groups: List<ArtistGroup>,
    ) : PhotoResolution
}

/** 写真轮播状态机（由 `PhotoCarouselController` 驱动）。 */
sealed interface PhotoCarouselState {
    data object Idle : PhotoCarouselState
    data class Loading(val songId: String) : PhotoCarouselState
    data class Showing(val queue: List<ArtistPhoto>, val index: Int) : PhotoCarouselState
    data class Empty(val songId: String) : PhotoCarouselState
}

/** 写真轮播的工程护栏常量 —— 唯一来源，调参只改这里，不改算法。 */
object PhotoCarouselPolicy {
    const val MAX_ARTISTS = 4
    const val MAX_PER_ARTIST = 3
    const val MAX_POOL = 8
    const val INTERVAL_MS = 30_000L
    const val CROSSFADE_MS = 900
    const val PREFETCH_AHEAD = 1
    const val PREFETCH_RETRY_MS = 3_000L
    const val MAX_CONSECUTIVE_PREFETCH_FAIL = 2
    const val EXTENSION_DECODE_PX = 128
    const val FULL_DECODE_MAX_TV = 1280
    const val FULL_DECODE_MAX_PHONE = 1080
    const val FEATHER_MIN_DP = 160f
    const val FEATHER_MAX_DP = 240f
}

/**
 * 纯函数：把「按艺人分组、组内已排序」的写真素材编织成轮播队列。
 *
 * 算法：
 * 1. `groups.take(maxArtists)`（顺序 = 艺人在歌曲里的原顺序）；
 * 2. 每组取前 `maxPerArtist` 张；
 * 3. 逐轮 `round = 0,1,2…`，每轮依次向每位艺人要第 `round` 张，缺失跳过；
 *    URL 已出现过则跳过（合影去重，首次出现者保留）；
 * 4. 相邻同艺人修正：若 `a[i]` 与 `a[i-1]` 同艺人，先向后找第一个不同艺人交换，
 *    向后落空再向前找；两向都落空则保留。只做局部交换、不追求全局最优
 *    （相邻对最少的排布胜出，扫描轮数有上界；对单艺人队列不产生任何交换）；
 * 5. `take(maxPool)`。
 *
 * 队列里的 [ArtistPhoto] 原样保留（含 `quality`），不做任何质量改写。
 */
fun buildCarouselQueue(
    groups: List<ArtistGroup>,
    maxArtists: Int = PhotoCarouselPolicy.MAX_ARTISTS,
    maxPerArtist: Int = PhotoCarouselPolicy.MAX_PER_ARTIST,
    maxPool: Int = PhotoCarouselPolicy.MAX_POOL,
): List<ArtistPhoto> {
    if (groups.isEmpty() || maxArtists <= 0 || maxPerArtist <= 0 || maxPool <= 0) {
        return emptyList()
    }

    val selected: List<List<ArtistPhoto>> =
        groups.take(maxArtists).map { it.photos.take(maxPerArtist) }

    val queue = ArrayList<ArtistPhoto>()
    val seenUrls = HashSet<String>()

    for (round in 0 until maxPerArtist) {
        for (photos in selected) {
            if (round >= photos.size) continue
            val photo = photos[round]
            if (!seenUrls.add(photo.url)) continue
            queue.add(photo)
        }
    }

    fixAdjacentArtists(queue)
    return if (queue.size > maxPool) queue.subList(0, maxPool).toList() else queue.toList()
}

/** 相邻同艺人修正：向后优先、向前兜底；两向都落空则保留原样。 */
private fun fixAdjacentArtists(queue: MutableList<ArtistPhoto>) {
    if (queue.size < 3) return
    var best: List<ArtistPhoto> = queue.toList()
    var bestCost = adjacentSameArtistCount(best)
    if (bestCost == 0) return

    val maxPasses = queue.size * 2
    var pass = 0
    var swappedAny = true
    while (swappedAny && pass < maxPasses) {
        swappedAny = false
        for (i in 1 until queue.size) {
            if (queue[i].artistKey != queue[i - 1].artistKey) continue
            val swapped = swapWithNextDifferentArtist(queue, i) ||
                swapWithPreviousDifferentArtist(queue, i)
            if (swapped) swappedAny = true
        }
        val cost = adjacentSameArtistCount(queue)
        if (cost < bestCost) {
            bestCost = cost
            best = queue.toList()
        }
        if (bestCost == 0) break
        pass++
    }

    // 只保留相邻同艺人最少的排布；有并列时保留先出现者（确定性输出）。
    queue.clear()
    queue.addAll(best)
}

private fun adjacentSameArtistCount(queue: List<ArtistPhoto>): Int {
    var count = 0
    for (i in 1 until queue.size) {
        if (queue[i].artistKey == queue[i - 1].artistKey) count++
    }
    return count
}

private fun swapWithNextDifferentArtist(queue: MutableList<ArtistPhoto>, index: Int): Boolean {
    val artistKey = queue[index].artistKey
    for (j in index + 1 until queue.size) {
        if (queue[j].artistKey != artistKey) {
            val tmp = queue[index]
            queue[index] = queue[j]
            queue[j] = tmp
            return true
        }
    }
    return false
}

private fun swapWithPreviousDifferentArtist(queue: MutableList<ArtistPhoto>, index: Int): Boolean {
    val artistKey = queue[index].artistKey
    // 跳过 index - 1（必为同艺人），从 index - 2 开始向前找。
    for (j in index - 2 downTo 0) {
        if (queue[j].artistKey != artistKey) {
            val tmp = queue[index]
            queue[index] = queue[j]
            queue[j] = tmp
            return true
        }
    }
    return false
}
