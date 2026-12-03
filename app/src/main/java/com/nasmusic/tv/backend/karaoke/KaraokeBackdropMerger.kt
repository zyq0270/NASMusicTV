package com.nasmusic.tv.backend.karaoke

/**
 * 多艺人背景图的交错合并（纯函数，单测直打）。
 *
 * 合唱场景若简单拼接，第一位艺人会把后面几位完全挤掉；这里按轮次 round-robin：
 * A1,B1,C1,A2,B2,C2...，并给当前歌曲封面留固定的第一、二位。
 */
internal object KaraokeBackdropMerger {

    /**
     * @param songCovers 当前歌曲的候选封面（最多取前 2 张）
     * @param byArtist   key=normalizeKey(艺人名)，value=该艺人的候选图（按优先级排好）
     */
    fun merge(
        songCovers: List<KaraokeBackdrop>,
        byArtist: LinkedHashMap<String, List<KaraokeBackdrop>>,
        maxPerArtist: Int = 4,
        totalMax: Int = 12,
    ): List<KaraokeBackdrop> {
        val result = mutableListOf<KaraokeBackdrop>()
        val seen = HashSet<String>()

        fun add(item: KaraokeBackdrop) {
            // 忽略 query：Jellyfin 的 tag / 各 CDN 的尺寸参数变化属于同一张图
            val key = item.url.substringBefore('?').trim()
            if (key.isEmpty() || !seen.add(key)) return
            if (result.size < totalMax) result.add(item)
        }

        songCovers.take(2).forEach(::add)

        val keys = byArtist.keys.toList()
        val lists = keys.map { byArtist[it].orEmpty().take(maxPerArtist) }
        var round = 0
        while (result.size < totalMax && round < maxPerArtist) {
            var addedThisRound = false
            for (i in keys.indices) {
                val list = lists[i]
                if (round < list.size) {
                    add(list[round])
                    addedThisRound = true
                }
                if (result.size >= totalMax) break
            }
            if (!addedThisRound) break
            round++
        }
        return result
    }
}
