package com.nasmusic.tv.ui.components

/**
 * 沉浸页虚化背景的**软件模糊**（API < 31 回退，2026-12-19 电视实测反馈）。
 *
 * 背景：`Modifier.blur` 在 API < 31 是 no-op（项目主力电视 = Android 5.1 / API 22），
 * 真机上沉浸页背景就退化成「未模糊的清晰封面」→ 影响看歌词。
 * 这里不依赖 `RenderEffect`（API 31+）也不引入 GL/RS：把封面在 Coil 里**解码成小图**
 * （≈72px），在 IntArray 上做可分离盒式模糊（滑动窗口，O(n)），再以 `ContentScale.Crop`
 * 拉伸铺满全屏 —— 小图放大本身已是强平滑，叠加 3 遍盒式模糊后接近高斯观感。
 *
 * 纯函数 [CoverBackdropBlur.boxBlurArgb] 不依赖 Android 类 ⇒ JVM 单测可直接跑。
 */
internal object CoverBackdropBlur {
    /** 解码后的背景小图最大边长（px）。越大越清晰、越小越糊且越省 CPU。 */
    const val DECODE_MAX_PX = 72
    /** 模糊半径（以解码小图 px 计）：min(边) / 10 → 72px 图约 7px。 */
    const val RADIUS_DIVISOR = 10
    /** 盒式模糊遍数（3 遍近似高斯）。 */
    const val PASSES = 3

    /**
     * 可分离盒式模糊（ARGB_8888 像素数组，含 alpha 通道）。
     *
     * 越界索引按边缘像素夹取（clamp-to-edge），避免画面四周出现变暗。
     * ⛔ 不修改 [src]；返回新数组。
     */
    fun boxBlurArgb(
        src: IntArray,
        width: Int,
        height: Int,
        radius: Int,
        passes: Int = PASSES,
    ): IntArray {
        if (width <= 0 || height <= 0 || src.size < width * height) return src.copyOf()
        if (radius <= 0 || passes <= 0) return src.copyOf()
        var cur = src.copyOf()
        val tmp = IntArray(width * height)
        repeat(passes) {
            blurH(cur, tmp, width, height, radius)
            blurV(tmp, cur, width, height, radius)
        }
        return cur
    }

    /** 水平方向滑动窗口盒式模糊。 */
    private fun blurH(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        for (y in 0 until h) {
            val base = y * w
            var sa = 0; var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                val p = src[base + i.coerceIn(0, w - 1)]
                sa += (p ushr 24) and 0xFF
                sr += (p ushr 16) and 0xFF
                sg += (p ushr 8) and 0xFF
                sb += p and 0xFF
            }
            for (x in 0 until w) {
                dst[base + x] = ((sa / div) shl 24) or ((sr / div) shl 16) or
                    ((sg / div) shl 8) or (sb / div)
                val remove = src[base + (x - r).coerceIn(0, w - 1)]
                val add = src[base + (x + r + 1).coerceIn(0, w - 1)]
                sa += ((add ushr 24) and 0xFF) - ((remove ushr 24) and 0xFF)
                sr += ((add ushr 16) and 0xFF) - ((remove ushr 16) and 0xFF)
                sg += ((add ushr 8) and 0xFF) - ((remove ushr 8) and 0xFF)
                sb += (add and 0xFF) - (remove and 0xFF)
            }
        }
    }

    /** 垂直方向滑动窗口盒式模糊。 */
    private fun blurV(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        for (x in 0 until w) {
            var sa = 0; var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                val p = src[i.coerceIn(0, h - 1) * w + x]
                sa += (p ushr 24) and 0xFF
                sr += (p ushr 16) and 0xFF
                sg += (p ushr 8) and 0xFF
                sb += p and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = ((sa / div) shl 24) or ((sr / div) shl 16) or
                    ((sg / div) shl 8) or (sb / div)
                val remove = src[(y - r).coerceIn(0, h - 1) * w + x]
                val add = src[(y + r + 1).coerceIn(0, h - 1) * w + x]
                sa += ((add ushr 24) and 0xFF) - ((remove ushr 24) and 0xFF)
                sr += ((add ushr 16) and 0xFF) - ((remove ushr 16) and 0xFF)
                sg += ((add ushr 8) and 0xFF) - ((remove ushr 8) and 0xFF)
                sb += (add and 0xFF) - (remove and 0xFF)
            }
        }
    }
}