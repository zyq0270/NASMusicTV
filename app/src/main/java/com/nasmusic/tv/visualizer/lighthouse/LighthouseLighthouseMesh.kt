package com.nasmusic.tv.visualizer.lighthouse

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 移植自 `docs/archive/海上灯塔 · 从黄昏到暴风雨夜.html` 的自有场景代码（该页面的着色器为其作者原创；本项目未使用页内内联的 three.js）。
 *
 * ## 移植范围（方案 §6.4「几何生成器」）
 *
 * - `eh()` —— 灯塔 4 组：`white`（塔身）/ `stone`（基座）/ `dark`（12 个构件）/ `glass`（灯室）
 * - `Qc()` / `jc()` —— 礁石（中央大块 + 3 块卫星礁；原型用 `$c` 参数化曲面，方案 §6.4 未单列，移植必需）
 * - `th()` —— 悬崖（171×181 网格 + 9 块岩石）
 * - 共用三原语：`$c`（参数化曲面拼装）/ `Ms`（网格合并）/ `ga`（Perlin 2D fbm）
 *
 * ## 法线两步（⛔ 逐字复刻，方案 §6.4）
 *
 * 1. `$c()` 内部 `computeVertexNormals()`：**逐三角形、零平滑**（面法线直接累加进三个顶点，
 *    末尾统一归一化）。⛔ 不是 area-weighted、不是 angle-weighted。
 * 2. `$c()` 末尾对**接缝处首尾两圈顶点**做法线平均（每行第 0 列与第 segs 列相加后归一化回写两处）。
 *    不做 ⇒ 参数化曲面（礁石）侧面会出现一条竖的暗缝。
 *
 * ## uKind（pass 4 的 meshProg 材质分支）
 *
 * 原型接线（场景段逐字）：`white→1`、`stone→0`、`dark→2`、`glass→3`、悬崖 `→4`、礁石 `→0`。
 *
 * ⚠️ **与方案 §6.3.1 的一处口径差异**：方案把「基座」写作 uKind=1（基座+塔身同组），
 * 原型实际给基座（`stone`）用的是 **0**（礁石岩石材质：深灰、带浪花线），塔身才是 1（白漆）。
 * 按任务纪律「以原型代码为准」⇒ 本文件 **stone = 0**，与原型一致。
 *
 * ## 移植纪律
 *
 * 系数逐字照抄原型，⛔ 不"优化"。位置在原型里存 Float32Array（three.js `BufferAttribute`），
 * 故本文件全部位置/法线都先按 Double 计算、**落盘时舍入到 Float**（与 three.js 的
 * 「double 计算 → float32 存储 → 法线计算再读回 float32」逐位同口径）。
 */
internal class LighthouseLighthouseMesh private constructor(val parts: List<Part>) {

    /** 一组几何 = 一次 `glDrawElements`。`kind` = 传给 `uKind` 的材质分支号。 */
    class Part(
        val kind: Int,
        /** 0 = 礁石容器 D（随视差平移）；1 = 灯塔节点 N（y=5.5）；2 = 世界系（悬崖）。 */
        val group: Int,
        val positions: FloatArray,
        val normals: FloatArray,
        val indices: IntArray,
        val vao: Int,
        val vboPosition: Int,
        val vboNormal: Int,
        val ibo: Int,
    ) {
        val vertexCount: Int get() = positions.size / 3
        val indexCount: Int get() = indices.size
    }

    companion object {

        private const val PI2 = PI * 2.0

        /** §2.1 礁石数据（原型 `_h`）：x / z / r / h。 */
        private val REEF_ROCKS = listOf(
            ReefRock(-38.0, 13.0, 6.0, 3.2),
            ReefRock(31.0, 21.0, 4.5, 2.6),
            ReefRock(-17.0, 35.0, 3.6, 2.0),
        )

        /** uKind：礁石岩石 / 白漆塔身 / 深色金属构件 / 灯室玻璃 / 悬崖。 */
        private const val KIND_REEF = 0
        private const val KIND_WHITE = 1
        private const val KIND_DARK = 2
        private const val KIND_GLASS = 3
        private const val KIND_CLIFF = 4

        /**
         * 构建全部几何并上传 GL（VAO/VBO/IBO）。由场景在 `onSurfaceChanged` 阶段调用
         * （此时 GL context 当前）。返回的实例持有 GL 句柄，退出时调 [release]。
         */
        fun build(): LighthouseLighthouseMesh {
            // (kind, group, mesh)。group：0 = 礁石容器 D、1 = 灯塔节点 N（世界 = D·N）、2 = 世界系
            val raw = mutableListOf<Triple<Int, Int, MeshData>>()

            // ── 礁石：中央大块（原型 `Qc(_a)`，`_a = 5.5`）─────────────────────────
            raw += Triple(KIND_REEF, 0, centralReef())
            // ── 礁石：3 块卫星礁（原型 `_h.forEach` → `jc(40 + j*13, re.r, re.h)` 后平移）──
            REEF_ROCKS.forEachIndexed { j, rock ->
                raw += Triple(KIND_REEF, 0, satelliteReef(40 + j * 13, rock.r, rock.h, rock.x, rock.z))
            }

            // ── 灯塔（原型 `eh()`）：white / stone / dark / glass **全部**在 y=5.5 的节点 N 里，
            //    N 又挂在礁石容器 D 下面（`D.add(N)`）⇒ 四组的 group 都是 1。
            //    ⛔ 基座（stone）虽然与礁石同为 `uKind=0`，但它的**父节点是 N 不是 D**
            //    ⇒ 不能跟着 kind 一起归到 group 0（那样会低 5.5）。
            raw += Triple(KIND_WHITE, 1, translate(cylinder(2.15, 3.3, 19.5, 32, openEnded = true), 0.0, 10.95, 0.0))
            raw += Triple(KIND_REEF, 1, translate(cylinder(4.0, 4.3, 2.0, 32, openEnded = false), 0.0, 0.2, 0.0))
            raw += Triple(KIND_DARK, 1, darkParts())
            raw += Triple(KIND_GLASS, 1, translate(cylinder(1.7, 1.7, 2.5, 24, openEnded = true), 0.0, 22.25, 0.0))

            // ── 悬崖（原型 `th()`，直接在世界系）────────────────────────────────────
            raw += Triple(KIND_CLIFF, 2, cliff())

            val parts = raw.map { (kind, group, mesh) ->
                val handles = upload(mesh)
                Part(
                    group = group, kind = kind,
                    positions = mesh.positions, normals = mesh.normals, indices = mesh.indices,
                    vao = handles[0], vboPosition = handles[1], vboNormal = handles[2], ibo = handles[3],
                )
            }
            return LighthouseLighthouseMesh(parts)
        }

        /** 释放全部 GL 资源（场景 `onExit` 时调用）。 */
        fun release(mesh: LighthouseLighthouseMesh) {
            for (p in mesh.parts) {
                if (p.vao != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(p.vao), 0)
                if (p.vboPosition != 0) GLES30.glDeleteBuffers(1, intArrayOf(p.vboPosition), 0)
                if (p.vboNormal != 0) GLES30.glDeleteBuffers(1, intArrayOf(p.vboNormal), 0)
                if (p.ibo != 0) GLES30.glDeleteBuffers(1, intArrayOf(p.ibo), 0)
            }
        }

        // ── 上传 ──────────────────────────────────────────────────────────────

        /** 返回 (vao, vboPos, vboNorm, ibo)。 */
        private fun upload(mesh: MeshData): IntArray {
            val vao = IntArray(1)
            GLES30.glGenVertexArrays(1, vao, 0)
            val bufs = IntArray(3)
            GLES30.glGenBuffers(3, bufs, 0)
            val vboPos = bufs[0]
            val vboNorm = bufs[1]
            val ibo = bufs[2]

            GLES30.glBindVertexArray(vao[0])

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboPos)
            GLES30.glBufferData(
                GLES30.GL_ARRAY_BUFFER, mesh.positions.size * 4,
                floatBuffer(mesh.positions), GLES30.GL_STATIC_DRAW,
            )
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 12, 0)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboNorm)
            GLES30.glBufferData(
                GLES30.GL_ARRAY_BUFFER, mesh.normals.size * 4,
                floatBuffer(mesh.normals), GLES30.GL_STATIC_DRAW,
            )
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 12, 0)

            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
            GLES30.glBufferData(
                GLES30.GL_ELEMENT_ARRAY_BUFFER, mesh.indices.size * 4,
                intBuffer(mesh.indices), GLES30.GL_STATIC_DRAW,
            )

            GLES30.glBindVertexArray(0)
            return intArrayOf(vao[0], vboPos, vboNorm, ibo)
        }

        private fun floatBuffer(values: FloatArray) =
            ByteBuffer.allocateDirect(values.size * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(values); position(0) }

        private fun intBuffer(values: IntArray) =
            ByteBuffer.allocateDirect(values.size * 4)
                .order(ByteOrder.nativeOrder()).asIntBuffer().apply { put(values); position(0) }

        // ── 礁石（`Qc` / `jc`，都是 `$c` 参数化曲面）──────────────────────────────

        /** 原型 `Qc(_a)`：中央礁石，`_a = 5.5`（§2.1 灯塔底座高度）。 */
        private fun centralReef(): MeshData {
            val noise = ga(77)
            return ParametricSurface(60, 144) { t, n ->
                val s = e0(n)
                val r = t * 1.4
                val o = cos(n) * (s * r)
                val c = sin(n) * (s * r)
                var l = if (r < 1) 5.5 * Math.pow(1.0 - ma(0.42, 1.0, r), 0.85) else -(r - 1.0) * 7.0
                val h = ma(0.12, 0.45, r) * (1.0 - 0.6 * ma(0.85, 1.15, r))
                val m = noise(o * 0.11 + 7.3, c * 0.11 + 2.1, 4) - 0.5
                val d = 1.0 - abs(noise(o * 0.27 + 1.7, c * 0.27 + 9.2, 3) * 2.0 - 1.0)
                l += h * (m * 3.4 + (d - 0.5) * 1.7)
                doubleArrayOf(o, l, c)
            }.toMeshData()
        }

        /** 原型 `jc(seed, e, t)` 后 `.translate(x, 0, z)`：卫星礁石。 */
        private fun satelliteReef(seed: Int, radius: Double, height: Double, x: Double, z: Double): MeshData {
            val noise = ga(seed)
            val mesh = ParametricSurface(20, 48) { s, r ->
                val a = s * 1.5
                val c = cos(r) * (radius * a)
                val l = sin(r) * (radius * a)
                var h = if (a < 1) height * Math.pow(1.0 - a * a, 0.7) else -(a - 1.0) * 5.0
                val m = noise(c * 0.35 + 3.3, l * 0.35 + 8.1, 3) - 0.5
                val d = 1.0 - abs(noise(c * 0.8 + 1.2, l * 0.8 + 4.4, 2) * 2.0 - 1.0)
                h += ma(0.05, 0.4, a) * (m * height * 1.1 + (d - 0.5) * height * 0.5)
                doubleArrayOf(c, h, l)
            }.toMeshData()
            return translate(mesh, x, 0.0, z)
        }

        // ── 灯塔（`eh()`）──────────────────────────────────────────────────────

        /** 原型 `dark` 组：12 个构件合并成一个网格（`Ms(n)`）。 */
        private fun darkParts(): MeshData {
            val list = mutableListOf<MeshData>()

            // cn(i(3.05, 2.6, .3, 32), 0, 20.85, 0) / (3, 3, .55, 32) @21.275 / (1.9, 1.9, .25, 24) @21.125
            list += translate(cylinder(3.05, 2.6, 0.3, 32, openEnded = false), 0.0, 20.85, 0.0)
            list += translate(cylinder(3.0, 3.0, 0.55, 32, openEnded = false), 0.0, 21.275, 0.0)
            list += translate(cylinder(1.9, 1.9, 0.25, 24, openEnded = false), 0.0, 21.125, 0.0)
            // cn(new rs(2.25, 1.5, 24), 0, 24.25, 0) —— 圆锥（openEnded 缺省 false）
            list += translate(cone(2.25, 1.5, 24), 0.0, 24.25, 0.0)
            // cn(new Pi(.28, 12, 8), 0, 25, 0) —— 顶球
            list += translate(sphere(0.28, 12, 8), 0.0, 25.0, 0.0)
            // cn(new mn(1.1, 2.2, .5), 0, 2.3, 3.15) —— 窗
            list += translate(box(1.1, 2.2, 0.5), 0.0, 2.3, 3.15)

            // 8 根栏杆：r/8*2π 圆周、半径 1.74、灯室高度 22.25
            for (r in 0 until 8) {
                val a = r / 8.0 * PI2
                list += translate(box(0.16, 2.5, 0.16), cos(a) * 1.74, 22.25, sin(a) * 1.74)
            }
            // 2 道环：高度 8 / 14，半径随塔身轮廓 3.3 - 1.15*(r-1.2)/19.5
            for (r in intArrayOf(8, 14)) {
                val a = 3.3 - 1.15 * (r - 1.2) / 19.5
                list += translate(box(0.7, 1.1, 0.4), 0.0, r.toDouble(), a - 0.05)
            }
            return merge(list)
        }

        // ── 悬崖（`th()`）─────────────────────────────────────────────────────

        private fun cliff(): MeshData {
            val noise = ga(311)

            // 海面高度（随 x）：-3.9 + .7*S + 两层 Perlin
            fun seaLevel(s: Double): Double = -3.9 + 0.7 * s +
                (noise(s * 0.55 + 3.1, 0.5, 3) - 0.5) * 2.2 +
                (noise(s * 2.3 + 9.7, 4.2, 2) - 0.5) * 0.7

            // 崖面高度：27.6 基准 + 两层 Perlin；距海面 f<0.7 时平台钳制
            fun cliffHeight(s: Double, p: Double): Double {
                val f = p - seaLevel(s)
                var m = 27.6 +
                    (noise(s * 0.35 + 1.1, p * 0.35 + 5.5, 4) - 0.5) * 1.1 +
                    (noise(s * 1.7, p * 1.7, 3) - 0.5) * 0.25
                if (f < 0.7) {
                    val w = 0.7 - f
                    m -= w * w * 3.2 + w * 0.6
                }
                return m
            }

            val nx = 170
            val nz = 180
            val x0 = -11.0
            val x1 = 4.5
            val z0 = -13.0
            val z1 = 3.5
            val positions = FloatArray((nx + 1) * (nz + 1) * 3)
            val indices = IntArray(nx * nz * 6)
            var h = 0
            for (s in 0..nz) {
                val p = z0 + (z1 - z0) * s / nz
                for (f in 0..nx) {
                    val m = x0 + (x1 - x0) * f / nx
                    positions[h++] = m.toFloat()
                    positions[h++] = cliffHeight(m, p).toFloat()
                    positions[h++] = p.toFloat()
                }
            }
            var t = 0
            for (s in 0 until nz) {
                for (q in 0 until nx) {
                    val a = s * (nx + 1) + q
                    val b = a + 1
                    val c = a + nx + 1
                    val d = c + 1
                    indices[t++] = a; indices[t++] = c; indices[t++] = b
                    indices[t++] = b; indices[t++] = c; indices[t++] = d
                }
            }
            val grid = MeshData(positions, FloatArray(positions.size), indices)
            computeVertexNormals(grid)

            // 9 块岩石（球体顶点扰动后压扁 + 平移）
            val rand = LighthouseRandom(909)
            val list = ArrayList<MeshData>(10)
            list += toNonIndexed(grid)
            for (s in 0 until 9) {
                val px = -6.2 + s * 0.68 + (rand.nextFloat() - 0.5) * 0.5
                val f = 0.22 + rand.nextFloat() * 0.45
                val m = seaLevel(px) + 0.25 + rand.nextFloat() * 1.1
                val rock = sphere(f, 18, 12)
                val rockNoise = ga(500 + s)
                for (e in 0 until rock.positions.size / 3) {
                    val u = rock.positions[e * 3].toDouble()
                    val y = rock.positions[e * 3 + 1].toDouble()
                    val d = rock.positions[e * 3 + 2].toDouble()
                    val r = 0.7 + 0.65 * rockNoise(u / f * 1.6 + 5, d / f * 1.6 + y / f * 1.3 + 9, 3)
                    rock.positions[e * 3] = (u * r).toFloat()
                    rock.positions[e * 3 + 1] = (y * r * 0.72).toFloat()
                    rock.positions[e * 3 + 2] = (d * r).toFloat()
                }
                computeVertexNormals(rock)
                translate(rock, px, cliffHeight(px, m) + f * 0.15, m)
                list += toNonIndexed(rock)
            }
            return merge(list)
        }

        // ── 三原语 ────────────────────────────────────────────────────────────

        /** 原型 `ga(seed)`：65536 值查找表 + 5 倍频（频率 ×2.03、幅度 ×0.5，末尾除以幅度和）。 */
        private fun ga(seed: Int): LighthousePerlin {
            val rand = LighthouseRandom(seed)
            val table = FloatArray(65536) { rand.nextFloat().toFloat() }
            return LighthousePerlin(table)
        }

        /** 原型 `ma(a, b, x)`：smoothstep。 */
        private fun ma(a: Double, b: Double, x: Double): Double {
            val n = ((x - a) / (b - a)).coerceIn(0.0, 1.0)
            return n * n * (3.0 - 2.0 * n)
        }

        /** 原型 `e0(i)`：礁石半径轮廓（中央礁石用）。 */
        private fun e0(i: Double): Double =
            22.0 + 5.0 * sin(2.0 * i + 0.5) + 3.0 * sin(3.0 * i + 1.7) + 2.0 * sin(5.0 * i)

        /** 原型 `Ms(list)`：摊平成 (position, normal) 两个大数组，索引丢弃。 */
        private fun merge(list: List<MeshData>): MeshData {
            var count = 0
            for (m in list) count += m.positions.size / 3
            val positions = FloatArray(count * 3)
            val normals = FloatArray(count * 3)
            var r = 0
            for (m in list) {
                System.arraycopy(m.positions, 0, positions, r * 3, m.positions.size)
                System.arraycopy(m.normals, 0, normals, r * 3, m.normals.size)
                r += m.positions.size / 3
            }
            // 原型 `Ms` 丢弃索引 ⇒ three.js 走 drawArrays；本仓统一 glDrawElements，
            // 故补一份顺序索引（0..n-1），绘制结果与 drawArrays 完全等价。
            val sequential = IntArray(count)
            for (i in sequential.indices) sequential[i] = i
            return MeshData(positions, normals, sequential)
        }

        /** 原型 `toNonIndexed()`：索引网格 → 每三角形顶点独立复制（法线不变）。 */
        private fun toNonIndexed(mesh: MeshData): MeshData {
            val src = mesh.indices
            val triCount = src.size / 3
            val positions = FloatArray(triCount * 9)
            val normals = FloatArray(triCount * 9)
            var w = 0
            var o = 0
            for (d in 0 until src.size step 3) {
                for (k in 0 until 3) {
                    val v = src[d + k] * 3
                    positions[w++] = mesh.positions[v]
                    positions[w++] = mesh.positions[v + 1]
                    positions[w++] = mesh.positions[v + 2]
                    normals[o++] = mesh.normals[v]
                    normals[o++] = mesh.normals[v + 1]
                    normals[o++] = mesh.normals[v + 2]
                }
            }
            val indices = IntArray(triCount * 3)
            for (i in indices.indices) indices[i] = i
            return MeshData(positions, normals, indices)
        }

        /** 原型 `translate(x, y, z)`：全部顶点位置加平移（BufferGeometry.translate）。 */
        private fun translate(mesh: MeshData, x: Double, y: Double, z: Double): MeshData {
            for (v in 0 until mesh.positions.size / 3) {
                mesh.positions[v * 3] = (mesh.positions[v * 3].toDouble() + x).toFloat()
                mesh.positions[v * 3 + 1] = (mesh.positions[v * 3 + 1].toDouble() + y).toFloat()
                mesh.positions[v * 3 + 2] = (mesh.positions[v * 3 + 2].toDouble() + z).toFloat()
            }
            return mesh
        }

        /** 原型 `computeVertexNormals()`（索引版）：逐三角形累加面法线，零平滑，末尾归一化。 */
        private fun computeVertexNormals(mesh: MeshData) {
            val pos = mesh.positions
            val nrm = mesh.normals
            for (d in 0 until mesh.indices.size step 3) {
                val i0 = mesh.indices[d]
                val i1 = mesh.indices[d + 1]
                val i2 = mesh.indices[d + 2]
                // h = (a - r) × (s - r)
                val ax = pos[i2 * 3].toDouble() - pos[i1 * 3].toDouble()
                val ay = pos[i2 * 3 + 1].toDouble() - pos[i1 * 3 + 1].toDouble()
                val az = pos[i2 * 3 + 2].toDouble() - pos[i1 * 3 + 2].toDouble()
                val mx = pos[i0 * 3].toDouble() - pos[i1 * 3].toDouble()
                val my = pos[i0 * 3 + 1].toDouble() - pos[i1 * 3 + 1].toDouble()
                val mz = pos[i0 * 3 + 2].toDouble() - pos[i1 * 3 + 2].toDouble()
                val hx = ay * mz - az * my
                val hy = az * mx - ax * mz
                val hz = ax * my - ay * mx
                nrm[i0 * 3] = (nrm[i0 * 3].toDouble() + hx).toFloat()
                nrm[i0 * 3 + 1] = (nrm[i0 * 3 + 1].toDouble() + hy).toFloat()
                nrm[i0 * 3 + 2] = (nrm[i0 * 3 + 2].toDouble() + hz).toFloat()
                nrm[i1 * 3] = (nrm[i1 * 3].toDouble() + hx).toFloat()
                nrm[i1 * 3 + 1] = (nrm[i1 * 3 + 1].toDouble() + hy).toFloat()
                nrm[i1 * 3 + 2] = (nrm[i1 * 3 + 2].toDouble() + hz).toFloat()
                nrm[i2 * 3] = (nrm[i2 * 3].toDouble() + hx).toFloat()
                nrm[i2 * 3 + 1] = (nrm[i2 * 3 + 1].toDouble() + hy).toFloat()
                nrm[i2 * 3 + 2] = (nrm[i2 * 3 + 2].toDouble() + hz).toFloat()
            }
            for (v in 0 until nrm.size / 3) {
                val nx = nrm[v * 3].toDouble()
                val ny = nrm[v * 3 + 1].toDouble()
                val nz = nrm[v * 3 + 2].toDouble()
                val len = sqrt(nx * nx + ny * ny + nz * nz)
                val k = if (len == 0.0) 1.0 else len
                nrm[v * 3] = (nx / k).toFloat()
                nrm[v * 3 + 1] = (ny / k).toFloat()
                nrm[v * 3 + 2] = (nz / k).toFloat()
            }
        }
    }
}

/** 原型 `_h` 一项：卫星礁石坐标。 */
private data class ReefRock(val x: Double, val z: Double, val r: Double, val h: Double)

/** 位置 / 法线 / 索引（原型 `BufferGeometry` 的 position + normal + index 三件套）。 */
private class MeshData(
    val positions: FloatArray,
    val normals: FloatArray,
    val indices: IntArray,
)

/** 原型 `ga(seed)` 返回的函数：2D Perlin + fbm。 */
private class LighthousePerlin(private val table: FloatArray) {

    /** 原型 `n(r, a)`：查表（256×256 打包，float32 值读回 double）。 */
    private fun n(r: Double, a: Double): Double =
        table[(((a.toLong() and 255L) shl 8) or (r.toLong() and 255L)).toInt()].toDouble()

    /** 原型 `s(r, a)`：双线性 Perlin 插值（smoothstep 权重）。 */
    private fun s(r: Double, a: Double): Double {
        val o = floor(r)
        val c = floor(a)
        val l = r - o
        val h = a - c
        val m = l * l * (3.0 - 2.0 * l)
        val d = h * h * (3.0 - 2.0 * h)
        val g = n(o, c)
        val u = n(o + 1.0, c)
        val S = n(o, c + 1.0)
        val p = n(o + 1.0, c + 1.0)
        return g + (u - g) * m + (S - g) * d + (g - u - S + p) * m * d
    }

    /** 原型 `ga` 返回值：`(r, a, octaves = 4)`，默认 4 倍频。 */
    operator fun invoke(r: Double, a: Double, octaves: Int = 4): Double {
        var c = 0.0
        var l = 0.5
        var h = 1.0
        var m = 0.0
        for (d in 0 until octaves) {
            c += l * s(r * h, a * h)
            m += l
            l *= 0.5
            h *= 2.03
        }
        return c / m
    }
}

/**
 * 原型 `$c(rings, segs, fn)`：参数化曲面拼装 —— 位置网格 + 索引，
 * `computeVertexNormals`（零平滑）+ **接缝处首尾两圈顶点法线平均**（不做 ⇒ 竖暗缝）。
 */
private class ParametricSurface(
    private val rings: Int,
    private val segs: Int,
    private val fn: (Double, Double) -> DoubleArray,
) {
    val positions = FloatArray((rings + 1) * (segs + 1) * 3)
    val normals = FloatArray(positions.size)
    val indices = IntArray(rings * segs * 6)

    init {
        var s = 0
        for (c in 0..rings) {
            for (l in 0..segs) {
                val h = fn(c.toDouble() / rings, l.toDouble() / segs * PI * 2.0)
                positions[s++] = h[0].toFloat()
                positions[s++] = h[1].toFloat()
                positions[s++] = h[2].toFloat()
            }
        }
        var t = 0
        for (c in 0 until rings) {
            for (l in 0 until segs) {
                val h = c * (segs + 1) + l
                val m = h + 1
                val d = h + segs + 1
                val g = d + 1
                indices[t++] = h; indices[t++] = m; indices[t++] = d
                indices[t++] = m; indices[t++] = g; indices[t++] = d
            }
        }
        computeVertexNormals()
        averageSeamNormals()
    }

    /** `$c` 末尾那几行：接缝首尾两圈法线平均。 */
    private fun averageSeamNormals() {
        for (c in 0..rings) {
            val l = c * (segs + 1)
            val h = l + segs
            val mx = normals[l * 3].toDouble() + normals[h * 3].toDouble()
            val my = normals[l * 3 + 1].toDouble() + normals[h * 3 + 1].toDouble()
            val mz = normals[l * 3 + 2].toDouble() + normals[h * 3 + 2].toDouble()
            val len = sqrt(mx * mx + my * my + mz * mz)
            val k = if (len == 0.0) 1.0 else len
            normals[l * 3] = (mx / k).toFloat()
            normals[l * 3 + 1] = (my / k).toFloat()
            normals[l * 3 + 2] = (mz / k).toFloat()
            normals[h * 3] = (mx / k).toFloat()
            normals[h * 3 + 1] = (my / k).toFloat()
            normals[h * 3 + 2] = (mz / k).toFloat()
        }
    }

    private fun computeVertexNormals() {
        val pos = positions
        val nrm = normals
        for (d in 0 until indices.size step 3) {
            val i0 = indices[d]
            val i1 = indices[d + 1]
            val i2 = indices[d + 2]
            val ax = pos[i2 * 3].toDouble() - pos[i1 * 3].toDouble()
            val ay = pos[i2 * 3 + 1].toDouble() - pos[i1 * 3 + 1].toDouble()
            val az = pos[i2 * 3 + 2].toDouble() - pos[i1 * 3 + 2].toDouble()
            val mx = pos[i0 * 3].toDouble() - pos[i1 * 3].toDouble()
            val my = pos[i0 * 3 + 1].toDouble() - pos[i1 * 3 + 1].toDouble()
            val mz = pos[i0 * 3 + 2].toDouble() - pos[i1 * 3 + 2].toDouble()
            val hx = ay * mz - az * my
            val hy = az * mx - ax * mz
            val hz = ax * my - ay * mx
            nrm[i0 * 3] = (nrm[i0 * 3].toDouble() + hx).toFloat()
            nrm[i0 * 3 + 1] = (nrm[i0 * 3 + 1].toDouble() + hy).toFloat()
            nrm[i0 * 3 + 2] = (nrm[i0 * 3 + 2].toDouble() + hz).toFloat()
            nrm[i1 * 3] = (nrm[i1 * 3].toDouble() + hx).toFloat()
            nrm[i1 * 3 + 1] = (nrm[i1 * 3 + 1].toDouble() + hy).toFloat()
            nrm[i1 * 3 + 2] = (nrm[i1 * 3 + 2].toDouble() + hz).toFloat()
            nrm[i2 * 3] = (nrm[i2 * 3].toDouble() + hx).toFloat()
            nrm[i2 * 3 + 1] = (nrm[i2 * 3 + 1].toDouble() + hy).toFloat()
            nrm[i2 * 3 + 2] = (nrm[i2 * 3 + 2].toDouble() + hz).toFloat()
        }
        for (v in 0 until nrm.size / 3) {
            val nx = nrm[v * 3].toDouble()
            val ny = nrm[v * 3 + 1].toDouble()
            val nz = nrm[v * 3 + 2].toDouble()
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            val k = if (len == 0.0) 1.0 else len
            nrm[v * 3] = (nx / k).toFloat()
            nrm[v * 3 + 1] = (ny / k).toFloat()
            nrm[v * 3 + 2] = (nz / k).toFloat()
        }
    }

    fun toMeshData(): MeshData = MeshData(positions, normals, indices)
}

/**
 * 原型 `Ci`（`CylinderGeometry`）：radiusTop / radiusBottom / height / radialSegments /
 * heightSegments=1 / openEnded。**解析法线**（侧面 (sinθ, u, cosθ) 归一化、端盖 (0,±1,0)）。
 */
private fun cylinder(
    radiusTop: Double,
    radiusBottom: Double,
    height: Double,
    radialSegments: Int,
    openEnded: Boolean,
): MeshData {
    val s = radialSegments
    val r = 1 // heightSegments 恒 1（原型 `i()` 传 1）
    val half = height / 2.0
    val u = (radiusBottom - radiusTop) / height

    val sideCount = (s + 1) * (r + 1)
    val capCount = if (openEnded) 0 else {
        var n = 0
        if (radiusTop > 0) n += s + (s + 1)
        if (radiusBottom > 0) n += s + (s + 1)
        n
    }
    val positions = FloatArray((sideCount + capCount) * 3)
    val normals = FloatArray(positions.size)
    val indices = ArrayList<Int>()
    val rowStart = IntArray(r + 1)

    // 侧面
    var idx = 0
    for (y in 0..r) {
        rowStart[y] = idx
        val rad = y.toDouble() / r * (radiusBottom - radiusTop) + radiusTop
        for (f in 0..s) {
            val theta = f.toDouble() / s * PI * 2.0
            val sinT = sin(theta)
            val cosT = cos(theta)
            positions[idx * 3] = (rad * sinT).toFloat()
            positions[idx * 3 + 1] = (-y.toDouble() / r * height + half).toFloat()
            positions[idx * 3 + 2] = (rad * cosT).toFloat()
            val nLen = sqrt(sinT * sinT + u * u + cosT * cosT)
            val k = if (nLen == 0.0) 1.0 else nLen
            normals[idx * 3] = (sinT / k).toFloat()
            normals[idx * 3 + 1] = (u / k).toFloat()
            normals[idx * 3 + 2] = (cosT / k).toFloat()
            idx++
        }
    }
    for (f in 0 until s) {
        for (d in 0 until r) {
            val v00 = rowStart[d] + f
            val v10 = rowStart[d + 1] + f
            val v11 = rowStart[d + 1] + f + 1
            val v01 = rowStart[d] + f + 1
            if (radiusTop > 0 || d != 0) { indices += v00; indices += v10; indices += v01 }
            if (radiusBottom > 0 || d != r - 1) { indices += v10; indices += v11; indices += v01 }
        }
    }

    // 端盖（原型 `w(b)`：顶盖 b=true 先、底盖 b=false 后）
    if (!openEnded) {
        if (radiusTop > 0) idx = addCap(positions, normals, indices, idx, radiusTop, half, 1, s)
        if (radiusBottom > 0) idx = addCap(positions, normals, indices, idx, radiusBottom, half, -1, s)
    }
    return MeshData(positions, normals, indices.toIntArray())
}

/** 原型 `Ci` 的端盖 `w(b)`：中心点（复制 s 份）+ 环 + 扇形三角。返回新的顶点计数起点。 */
private fun addCap(
    positions: FloatArray,
    normals: FloatArray,
    indices: ArrayList<Int>,
    start: Int,
    radius: Double,
    half: Double,
    sign: Int,
    s: Int,
): Int {
    val center = start
    for (f in 1..s) {
        positions[center * 3] = 0.0f
        positions[(center + f - 1) * 3 + 1] = (half * sign).toFloat()
        normals[(center + f - 1) * 3 + 1] = sign.toFloat()
    }
    // 注意：原型把中心点复制 s 份（每份一个顶点），法线相同
    val ringStart = center + s
    for (f in 0..s) {
        val theta = f.toDouble() / s * PI * 2.0
        val v = ringStart + f
        positions[v * 3] = (radius * sin(theta)).toFloat()
        positions[v * 3 + 1] = (half * sign).toFloat()
        positions[v * 3 + 2] = (radius * cos(theta)).toFloat()
        normals[v * 3 + 1] = sign.toFloat()
    }
    for (f in 0 until s) {
        val o = center + f
        val c = ringStart + f
        if (sign > 0) {
            indices += c; indices += c + 1; indices += o
        } else {
            indices += c + 1; indices += c; indices += o
        }
    }
    return ringStart + s + 1
}

/**
 * 原型 `rs`（`ConeGeometry`）：CylinderGeometry(radiusTop=0, radiusBottom=radius, height)。
 * 顶盖因 radiusTop=0 被跳过，只有侧面 + 底盖。
 */
private fun cone(radius: Double, height: Double, radialSegments: Int): MeshData =
    cylinder(0.0, radius, height, radialSegments, openEnded = false)

/**
 * 原型 `Pi`（`SphereGeometry`）：radius / widthSegments / heightSegments（phiStart=0、
 * phiLength=2π、thetaStart=0、thetaLength=π）。解析法线（球面点即法线）。
 */
private fun sphere(radius: Double, widthSegments: Int, heightSegments: Int): MeshData {
    val t = widthSegments.coerceAtLeast(3)
    val n = heightSegments.coerceAtLeast(2)
    val thetaEnd = PI // min(thetaStart + thetaLength, PI)
    val positions = FloatArray((t + 1) * (n + 1) * 3)
    val normals = FloatArray(positions.size)
    val indices = ArrayList<Int>()
    val rowStart = IntArray(n + 1)

    var idx = 0
    for (f in 0..n) {
        rowStart[f] = idx
        val w = f.toDouble() / n
        val theta = w * PI
        val y = radius * cos(theta)
        val e = sqrt(radius * radius - y * y)
        var u = 0.0
        if (f == 0) u = 0.5 / t
        if (f == n && thetaEnd == PI) u = -0.5 / t
        for (y2 in 0..t) {
            val d = y2.toDouble() / t
            val phi = d * PI * 2.0
            val x = -e * cos(phi)
            val z = e * sin(phi)
            val v = idx
            positions[v * 3] = x.toFloat()
            positions[v * 3 + 1] = y.toFloat()
            positions[v * 3 + 2] = z.toFloat()
            val len = sqrt(x * x + y * y + z * z)
            val k = if (len == 0.0) 1.0 else len
            normals[v * 3] = (x / k).toFloat()
            normals[v * 3 + 1] = (y / k).toFloat()
            normals[v * 3 + 2] = (z / k).toFloat()
            idx++
        }
    }
    for (f in 0 until n) {
        for (m in 0 until t) {
            val v01 = rowStart[f] + m + 1
            val v00 = rowStart[f] + m
            val v10 = rowStart[f + 1] + m
            val v11 = rowStart[f + 1] + m + 1
            // 原型：push(w, b, E) = (v01, v00, v11)；push(b, A, E) = (v00, v10, v11)
            if (f != 0) { indices += v01; indices += v00; indices += v11 }
            if (f != n - 1 || thetaEnd < PI) { indices += v00; indices += v10; indices += v11 }
        }
    }
    return MeshData(positions, normals, indices.toIntArray())
}

/**
 * 原型 `mn`（`BoxGeometry`）：width / height / depth（段数恒 1）。六面各 4 顶点、解析法线。
 * 面构造逐字照 three.js：major/minor 轴槽位 + 符号缩放，minor 轴法线朝外。
 */
private fun box(width: Double, height: Double, depth: Double): MeshData {
    val positions = FloatArray(24 * 3)
    val normals = FloatArray(24 * 3)
    val indices = IntArray(36)
    var vi = 0
    var ii = 0

    // major/mid/minor = 0/1/2 对应 x/y/z 槽位
    fun face(major: Int, mid: Int, minor: Int, majorSign: Double, midSign: Double, sizeMajor: Double, sizeMid: Double, sizeMinor: Double) {
        val minorSign = if (sizeMinor > 0) 1.0 else -1.0
        for (k in 0..1) {
            val ee = k * sizeMid - sizeMid / 2.0
            for (ye in 0..1) {
                val ae = ye * sizeMajor - sizeMajor / 2.0
                val slot = DoubleArray(3)
                slot[major] = ae * majorSign
                slot[mid] = ee * midSign
                slot[minor] = sizeMinor / 2.0
                positions[vi * 3] = slot[0].toFloat()
                positions[vi * 3 + 1] = slot[1].toFloat()
                positions[vi * 3 + 2] = slot[2].toFloat()
                val nrm = DoubleArray(3)
                nrm[minor] = minorSign
                normals[vi * 3] = nrm[0].toFloat()
                normals[vi * 3 + 1] = nrm[1].toFloat()
                normals[vi * 3 + 2] = nrm[2].toFloat()
                vi++
            }
        }
        val base = vi - 4
        indices[ii++] = base; indices[ii++] = base + 1; indices[ii++] = base + 2
        indices[ii++] = base + 1; indices[ii++] = base + 3; indices[ii++] = base + 2
    }

    // 原型六面调用（sizeMajor/sizeMid/sizeMinor 按轴）
    face(2, 1, 0, -1.0, -1.0, depth, height, width) // z,y,x
    face(2, 1, 0, 1.0, -1.0, depth, height, -width) // z,y,x
    face(0, 2, 1, 1.0, 1.0, width, depth, height) // x,z,y
    face(0, 2, 1, 1.0, -1.0, width, depth, -height) // x,z,y
    face(0, 1, 2, 1.0, -1.0, width, height, depth) // x,y,z
    face(0, 1, 2, -1.0, -1.0, width, height, -depth) // x,y,z
    return MeshData(positions, normals, indices)
}
