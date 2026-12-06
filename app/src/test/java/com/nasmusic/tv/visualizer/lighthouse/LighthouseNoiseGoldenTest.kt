package com.nasmusic.tv.visualizer.lighthouse

import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest

/**
 * E57 噪声体黄金对账 —— 与原型 `Jc(64)`（内部 `zi(20240917)`）**逐字节一致**。
 *
 * 参考值由 `node logs_temp/e57_sky_render/proto_noise.js <out.bin>` 再生
 * （`Jc`/`zi` 原文提取自 `docs/archive/海上灯塔 · 从黄昏到暴风雨夜.html` @537502）：
 *
 * ```
 * bytes  = 1048576
 * sha256 = 99dc574b32c8451cfb550b7e8c37d7bdb782413026d89d7782c75b5c7535698a
 * meanR  = 128.521   meanA = 127.183
 * voxel0 = (74,109,120,89)   voxel1 = (69,105,134,82)
 * voxel2 = (64,108,171,76)   voxel3 = (56,85,148,78)
 * voxel4096 = (43,80,94,59)
 * ```
 *
 * 为什么要有：E57 第三轮真机反馈「太阳没画出来」。日盘本身在天空 pass 里**先画**、
 * 之后才被云的 raymarch 遮挡——如果噪声体（云的密度/遮蔽）与原型不一致，黄昏可能
 * 被我们自己的云整片盖住。此测试钉死噪声体，把「云的形状」从怀疑链里排除。
 */
class LighthouseNoiseGoldenTest {

    @Test
    fun `noise volume matches prototype Jc byte for byte`() {
        val vol = LighthouseNoiseVolume(64)
        vol.generateAll()
        vol.applyDensityCdf()

        // 逐体素采样对账（含通道顺序：R=CDF 密度 / G、B=Worley 细节 / A=Perlin-Worley 混合）
        val expectedSamples = mapOf(
            0 to intArrayOf(74, 109, 120, 89),
            1 to intArrayOf(69, 105, 134, 82),
            2 to intArrayOf(64, 108, 171, 76),
            3 to intArrayOf(56, 85, 148, 78),
            4096 to intArrayOf(43, 80, 94, 59),
        )
        for ((voxel, expected) in expectedSamples) {
            for (ch in expected.indices) {
                val actual = vol.data[voxel * 4 + ch].toInt() and 0xFF
                assertEquals("voxel $voxel channel $ch", expected[ch], actual)
            }
        }

        // 全量 1 MB 逐字节哈希
        val hex = MessageDigest.getInstance("SHA-256").digest(vol.data)
            .joinToString("") { "%02x".format(it) }
        assertEquals(
            "99dc574b32c8451cfb550b7e8c37d7bdb782413026d89d7782c75b5c7535698a",
            hex,
        )
    }
}
