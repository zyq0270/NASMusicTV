package com.nasmusic.tv.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * §12.9 U1–U10：`buildCarouselQueue` 的纯 JVM 单测（无 Android / Robolectric 依赖）。
 *
 * 被测对象是独立纯函数，此处自行构造 [ArtistPhoto] / [ArtistGroup]，
 * 不经过 Resolver / 控制器 / Coil。
 */
class ArtistPhotoQueueTest {

    private fun photo(
        artistKey: String,
        url: String,
        quality: PhotoQuality = PhotoQuality.HIGH,
        source: ArtistPhotoSource = ArtistPhotoSource.BACKEND_PRIMARY,
    ) = ArtistPhoto(
        artistKey = artistKey,
        artistName = artistKey,
        url = url,
        source = source,
        quality = quality,
    )

    private fun group(key: String, count: Int, quality: PhotoQuality = PhotoQuality.HIGH): ArtistGroup =
        ArtistGroup(
            artistKey = key,
            artistName = key,
            photos = (1..count).map { photo(key, "https://img/$key$it", quality) },
        )

    private fun urls(queue: List<ArtistPhoto>) = queue.map { it.url }

    private fun keys(queue: List<ArtistPhoto>) = queue.map { it.artistKey }

    // U1 单人 5 张 → 前 3 张（原序）
    @Test
    fun u1_singleArtistFivePhotos_takesFirstThreeInOrder() {
        val queue = buildCarouselQueue(listOf(group("A", 5)))

        assertEquals(3, queue.size)
        assertEquals(listOf("https://img/A1", "https://img/A2", "https://img/A3"), urls(queue))
        assertTrue(queue.all { it.artistKey == "A" })
    }

    // U2 A3 + B2 → A1 B1 A2 B2 A3
    @Test
    fun u2_threePlusTwo_interleavesByArtist() {
        val queue = buildCarouselQueue(listOf(group("A", 3), group("B", 2)))

        assertEquals(listOf("A", "B", "A", "B", "A"), keys(queue))
        assertEquals(
            listOf(
                "https://img/A1",
                "https://img/B1",
                "https://img/A2",
                "https://img/B2",
                "https://img/A3",
            ),
            urls(queue),
        )
    }

    // U3 A3+B3+C3+D3 → A1 B1 C1 D1 A2 B2 C2 D2（8 截断）
    @Test
    fun u3_fourArtistsThreeEach_truncatedToPoolOfEight() {
        val queue = buildCarouselQueue(
            listOf(group("A", 3), group("B", 3), group("C", 3), group("D", 3)),
        )

        assertEquals(8, queue.size)
        assertEquals(listOf("A", "B", "C", "D", "A", "B", "C", "D"), keys(queue))
        assertEquals(
            listOf(
                "https://img/A1",
                "https://img/B1",
                "https://img/C1",
                "https://img/D1",
                "https://img/A2",
                "https://img/B2",
                "https://img/C2",
                "https://img/D2",
            ),
            urls(queue),
        )
    }

    // U4 5 位艺人 → 只取前 4 位
    @Test
    fun u4_fiveArtists_onlyFirstFourEnterThePool() {
        val queue = buildCarouselQueue(
            listOf(group("A", 3), group("B", 3), group("C", 3), group("D", 3), group("E", 3)),
        )

        assertEquals(8, queue.size)
        assertEquals(listOf("A", "B", "C", "D", "A", "B", "C", "D"), keys(queue))
        assertFalse(queue.any { it.artistKey == "E" })
        assertFalse(queue.any { it.url.contains("/E") })
    }

    // U5 A0 + B2 → A 不占位（B1 B2）
    @Test
    fun u5_artistWithoutPhotosDoesNotTakeASlot() {
        val queue = buildCarouselQueue(listOf(group("A", 0), group("B", 2)))

        assertEquals(listOf("https://img/B1", "https://img/B2"), urls(queue))
        assertEquals(listOf("B", "B"), keys(queue))
    }

    // U6 A/B 同一 URL → 去重、首位保留
    @Test
    fun u6_sameUrlAcrossArtists_keptOnceAtFirstOccurrence() {
        val sharedUrl = "https://img/shared.jpg"
        val a = ArtistGroup(
            artistKey = "A",
            artistName = "A",
            photos = listOf(
                photo("A", sharedUrl),
                photo("A", "https://img/A2"),
            ),
        )
        val b = ArtistGroup(
            artistKey = "B",
            artistName = "B",
            photos = listOf(photo("B", sharedUrl)),
        )

        val queue = buildCarouselQueue(listOf(a, b))

        assertEquals(1, queue.count { it.url == sharedUrl })
        assertEquals(sharedUrl, queue.first().url)
        assertEquals("A", queue.first().artistKey)
        assertEquals(listOf(sharedUrl, "https://img/A2"), urls(queue))
    }

    // U7 A1 + B2 → 相邻同艺人修正（向后落空 → 向前交换，交换后不相邻）
    @Test
    fun u7_adjacentSameArtistIsFixed() {
        val queue = buildCarouselQueue(listOf(group("A", 1), group("B", 2)))

        assertEquals(3, queue.size)
        assertEquals(3, queue.map { it.url }.distinct().size)
        assertEquals(
            setOf("https://img/A1", "https://img/B1", "https://img/B2"),
            queue.map { it.url }.toSet(),
        )
        // 交换后不再相邻；若两向都落空则允许相邻（本用例可交换，故必须不相邻）。
        for (i in 1 until queue.size) {
            assertFalse(
                "index $i 与前一位同为艺人 ${queue[i].artistKey}",
                queue[i].artistKey == queue[i - 1].artistKey,
            )
        }
    }

    // U8 全 LOW → 队列不变、quality 仍 LOW
    @Test
    fun u8_allLowQuality_keepsOrderAndQuality() {
        val queue = buildCarouselQueue(listOf(group("A", 3, PhotoQuality.LOW)))

        assertEquals(3, queue.size)
        assertEquals(listOf("https://img/A1", "https://img/A2", "https://img/A3"), urls(queue))
        assertTrue(queue.all { it.quality == PhotoQuality.LOW })
        assertTrue(queue.all { it.isPortrait })
    }

    // U9 1 张 → size=1
    @Test
    fun u9_singlePhoto_yieldsQueueOfOne() {
        val queue = buildCarouselQueue(listOf(group("A", 1)))

        assertEquals(1, queue.size)
        assertEquals("https://img/A1", queue.first().url)
        // 池内 < 2 张时轮播不应启动（由呈现层据此判定，这里只保证队列长度口径）。
        assertTrue(queue.size < 2)
    }

    // U10 空输入 → empty
    @Test
    fun u10_emptyInput_yieldsEmptyQueue() {
        assertTrue(buildCarouselQueue(emptyList()).isEmpty())
        assertTrue(buildCarouselQueue(listOf(group("A", 0))).isEmpty())
    }

    // 补充：ALBUM 图不进写真池（isPortrait = false 的素材保留标记，解析层负责丢弃）。
    @Test
    fun albumQualityIsNotAPortrait() {
        val queue = buildCarouselQueue(
            listOf(group("A", 1, PhotoQuality.ALBUM)),
        )

        assertEquals(1, queue.size)
        assertFalse(queue.first().isPortrait)
    }
}
