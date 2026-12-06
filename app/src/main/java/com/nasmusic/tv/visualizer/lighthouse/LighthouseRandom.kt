package com.nasmusic.tv.visualizer.lighthouse

/**
 * 原型 PRNG 的**逐位复刻**（方案 §6.5 / P-2 的 `LighthouseRandomTest`）。
 *
 * 原型原文（`docs/archive/海上灯塔 · 从黄昏到暴风雨夜.html`）：
 *
 * ```js
 * function zi(i) {
 *   return function () {
 *     i |= 0, i = i + 1831565813 | 0;
 *     let e = Math.imul(i ^ i >>> 15, 1 | i);
 *     return e = e + Math.imul(e ^ e >>> 7, 61 | e) ^ e, ((e ^ e >>> 14) >>> 0) / 4294967296;
 *   };
 * }
 * ```
 *
 * ## 三条不可省的语义（⛔ 别"优化"）
 *
 * 1. `i |= 0` 与 `+ 1831565813 | 0` 都是**32 位有符号回绕** ⇒ Kotlin `Int` 的溢出行为与之等价。
 * 2. `Math.imul(a, b)` 是 **32 位截断乘法**（结果 mod 2³²），不是浮点乘法 ⇒ Kotlin `Int` 的 `*` 同语义。
 * 3. 逗号表达式 `e = (e + imul(...)) ^ e` 的**右值是旧的 `e`**（不是刚赋的值）⇒ 第三行必须
 *    先用局部变量接住 `(e + ...)`，再与旧 `e` 异或。⛔ 写成 `e += ...; e = e xor e` 会恒等于 0。
 *
 * 返回值用 [Double]（不是 Float）：`(u >>> 0) / 2^32` 在 Double 下是**精确**的，
 * 而在 Float 下会被舍入到 2⁻²⁵ 网格（P-2 要断言"逐位相等"，用 Float 会假红/假绿）。
 */
internal class LighthouseRandom(seed: Int) {

    private var state: Int = seed

    /** 下一个 `[0, 1)` 随机数。原型 `zi(seed)()`。 */
    fun nextFloat(): Double {
        state += 1831565813
        var e = (state xor (state ushr 15)) * (state or 1)
        e = (e + (e xor (e ushr 7)) * (e or 61)) xor e
        val u = (e xor (e ushr 14)).toLong() and 0xFFFF_FFFFL
        return u.toDouble() / 4294967296.0
    }

    /** 原型里到处出现的 `(rand*2-1)` 形式；单独提供只是为了可读，语义与手写一致。 */
    fun nextSigned(): Double = nextFloat() * 2.0 - 1.0

    companion object {
        /** 闪电种子（⛔ 固定值：P-1b 的击发时刻 125.86 / 149.95 / 171.64 依赖它）。 */
        const val LIGHTNING_SEED = 7919

        /** 原型 `ye(cycle)` 的圈号步长：`seed = 7919 + cycle * 104729`。 */
        const val CYCLE_SEED_STRIDE = 104729

        /** 3D 噪声体的种子（原型 `Jc(64)` 内部 `zi(20240917)`）。 */
        const val NOISE_SEED = 20240917

        /** 按圈号播种的闪电随机源。 */
        fun forCycle(cycle: Int): LighthouseRandom =
            LighthouseRandom(LIGHTNING_SEED + cycle * CYCLE_SEED_STRIDE)
    }
}