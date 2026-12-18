package com.nasmusic.tv.visualizer.forest

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** 4×4 矩阵工具（列主序，OpenGL 约定）。 */
internal object Mat4 {
    fun identity(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 0f, 0f, 1f,
    )

    fun multiply(a: FloatArray, b: FloatArray): FloatArray {
        val out = FloatArray(16)
        for (c in 0 until 4) {
            for (r in 0 until 4) {
                var s = 0f
                for (k in 0 until 4) s += a[k * 4 + r] * b[c * 4 + k]
                out[c * 4 + r] = s
            }
        }
        return out
    }

    fun perspective(fovYDeg: Float, aspect: Float, near: Float, far: Float): FloatArray {
        val f = 1f / kotlin.math.tan(Math.toRadians(fovYDeg.toDouble() / 2.0)).toFloat()
        val a = if (aspect > 1e-4f) aspect else 1f
        val nf = 1f / (near - far)
        return floatArrayOf(
            f / a, 0f, 0f, 0f,
            0f, f, 0f, 0f,
            0f, 0f, (far + near) * nf, -1f,
            0f, 0f, 2f * far * near * nf, 0f,
        )
    }

    fun ortho(l: Float, r: Float, b: Float, t: Float, n: Float, f: Float): FloatArray {
        val rl = 1f / (r - l)
        val tb = 1f / (t - b)
        val fn = 1f / (f - n)
        return floatArrayOf(
            2f * rl, 0f, 0f, 0f,
            0f, 2f * tb, 0f, 0f,
            0f, 0f, -2f * fn, 0f,
            -(r + l) * rl, -(t + b) * tb, -(f + n) * fn, 1f,
        )
    }

    fun lookAt(eye: ForestCabinParams.V3, target: ForestCabinParams.V3, up: ForestCabinParams.V3): FloatArray {
        val zx = eye.x - target.x
        val zy = eye.y - target.y
        val zz = eye.z - target.z
        var len = sqrt(zx * zx + zy * zy + zz * zz)
        val z = if (len < 1e-6f) floatArrayOf(0f, 0f, 1f) else floatArrayOf(zx / len, zy / len, zz / len)
        var xx = up.y * z[2] - up.z * z[1]
        var xy = up.z * z[0] - up.x * z[2]
        var xz = up.x * z[1] - up.y * z[0]
        len = sqrt(xx * xx + xy * xy + xz * xz)
        val x = if (len < 1e-6f) floatArrayOf(1f, 0f, 0f) else floatArrayOf(xx / len, xy / len, xz / len)
        val y = floatArrayOf(
            z[1] * x[2] - z[2] * x[1],
            z[2] * x[0] - z[0] * x[2],
            z[0] * x[1] - z[1] * x[0],
        )
        return floatArrayOf(
            x[0], y[0], z[0], 0f,
            x[1], y[1], z[1], 0f,
            x[2], y[2], z[2], 0f,
            -(x[0] * eye.x + x[1] * eye.y + x[2] * eye.z),
            -(y[0] * eye.x + y[1] * eye.y + y[2] * eye.z),
            -(z[0] * eye.x + z[1] * eye.y + z[2] * eye.z),
            1f,
        )
    }

    fun translate(x: Float, y: Float, z: Float): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        x, y, z, 1f,
    )

    fun rotateX(a: Float): FloatArray {
        val c = cos(a); val s = sin(a)
        return floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, c, s, 0f,
            0f, -s, c, 0f,
            0f, 0f, 0f, 1f,
        )
    }

    fun rotateY(a: Float): FloatArray {
        val c = cos(a); val s = sin(a)
        return floatArrayOf(
            c, 0f, -s, 0f,
            0f, 1f, 0f, 0f,
            s, 0f, c, 0f,
            0f, 0f, 0f, 1f,
        )
    }

    fun rotateZ(a: Float): FloatArray {
        val c = cos(a); val s = sin(a)
        return floatArrayOf(
            c, s, 0f, 0f,
            -s, c, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f,
        )
    }

    fun scale(x: Float, y: Float, z: Float): FloatArray = floatArrayOf(
        x, 0f, 0f, 0f,
        0f, y, 0f, 0f,
        0f, 0f, z, 0f,
        0f, 0f, 0f, 1f,
    )
}

/**
 * 静态网格构建器：顶点交错布局 **12 float**（pos3 + normal3 + uv2 + color3 + sway1）。
 * 颜色在写入时由 sRGB 转线性（`pow(c, 2.2)` 近似，§5.4）。
 */
private class BoxFace(val p: Array<FloatArray>, val n: FloatArray, val w: Float, val h: Float)

internal class MeshBuilder {
    private val verts = ArrayList<Float>()
    private val idx = ArrayList<Int>()

    val vertexCount: Int get() = verts.size / STRIDE

    private fun lin(c: Float): Float = Math.pow(c.coerceIn(0f, 1f).toDouble(), 2.2).toFloat()

    fun addVertex(
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        u: Float, v: Float,
        color: ForestCabinParams.Rgb, sway: Float = 0f,
    ): Int {
        val base = verts.size / STRIDE
        verts.add(x); verts.add(y); verts.add(z)
        verts.add(nx); verts.add(ny); verts.add(nz)
        verts.add(u); verts.add(v)
        verts.add(lin(color.r)); verts.add(lin(color.g)); verts.add(lin(color.b))
        verts.add(sway)
        return base
    }

    fun tri(a: Int, b: Int, c: Int) {
        idx.add(a); idx.add(b); idx.add(c)
    }

    fun quad(a: Int, b: Int, c: Int, d: Int) {
        idx.add(a); idx.add(b); idx.add(c)
        idx.add(a); idx.add(c); idx.add(d)
    }

    /** 任意平面四边形（逆时针），自动求法线。 */
    fun addQuad(p0: FloatArray, p1: FloatArray, p2: FloatArray, p3: FloatArray, color: ForestCabinParams.Rgb) {
        val ux = p1[0] - p0[0]; val uy = p1[1] - p0[1]; val uz = p1[2] - p0[2]
        val vx = p2[0] - p0[0]; val vy = p2[1] - p0[1]; val vz = p2[2] - p0[2]
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val l = sqrt(nx * nx + ny * ny + nz * nz)
        if (l > 1e-6f) { nx /= l; ny /= l; nz /= l } else { ny = 1f }
        val a = addVertex(p0[0], p0[1], p0[2], nx, ny, nz, 0f, 0f, color)
        val b = addVertex(p1[0], p1[1], p1[2], nx, ny, nz, 1f, 0f, color)
        val c = addVertex(p2[0], p2[1], p2[2], nx, ny, nz, 1f, 1f, color)
        val d = addVertex(p3[0], p3[1], p3[2], nx, ny, nz, 0f, 1f, color)
        quad(a, b, c, d)
    }

    /** 带欧拉旋转（Ry·Rx·Rz）的盒子。 */
    fun addBox(
        cx: Float, cy: Float, cz: Float,
        sx: Float, sy: Float, sz: Float,
        yaw: Float = 0f, pitch: Float = 0f, roll: Float = 0f,
        color: ForestCabinParams.Rgb,
        uvScaleU: Float = 1f, uvScaleV: Float = 1f,
        uvOffU: Float = 0f, uvOffV: Float = 0f,
    ) {
        val m = Mat4.multiply(Mat4.multiply(Mat4.rotateY(yaw), Mat4.rotateX(pitch)), Mat4.rotateZ(roll))
        fun tx(x: Float, y: Float, z: Float): FloatArray = floatArrayOf(
            m[0] * x + m[4] * y + m[8] * z + cx,
            m[1] * x + m[5] * y + m[9] * z + cy,
            m[2] * x + m[6] * y + m[10] * z + cz,
        )
        fun nx(x: Float, y: Float, z: Float): FloatArray = floatArrayOf(
            m[0] * x + m[4] * y + m[8] * z,
            m[1] * x + m[5] * y + m[9] * z,
            m[2] * x + m[6] * y + m[10] * z,
        )
        val hx = sx / 2f; val hy = sy / 2f; val hz = sz / 2f
        // 6 个面：角点（逆时针，从外侧看）
        val faces = listOf(
            // +Z
            BoxFace(arrayOf(floatArrayOf(-hx, -hy, hz), floatArrayOf(hx, -hy, hz), floatArrayOf(hx, hy, hz), floatArrayOf(-hx, hy, hz)), floatArrayOf(0f, 0f, 1f), sx, sy),
            // -Z
            BoxFace(arrayOf(floatArrayOf(hx, -hy, -hz), floatArrayOf(-hx, -hy, -hz), floatArrayOf(-hx, hy, -hz), floatArrayOf(hx, hy, -hz)), floatArrayOf(0f, 0f, -1f), sx, sy),
            // +X
            BoxFace(arrayOf(floatArrayOf(hx, -hy, hz), floatArrayOf(hx, -hy, -hz), floatArrayOf(hx, hy, -hz), floatArrayOf(hx, hy, hz)), floatArrayOf(1f, 0f, 0f), sz, sy),
            // -X
            BoxFace(arrayOf(floatArrayOf(-hx, -hy, -hz), floatArrayOf(-hx, -hy, hz), floatArrayOf(-hx, hy, hz), floatArrayOf(-hx, hy, -hz)), floatArrayOf(-1f, 0f, 0f), sz, sy),
            // +Y
            BoxFace(arrayOf(floatArrayOf(-hx, hy, hz), floatArrayOf(hx, hy, hz), floatArrayOf(hx, hy, -hz), floatArrayOf(-hx, hy, -hz)), floatArrayOf(0f, 1f, 0f), sx, sz),
            // -Y
            BoxFace(arrayOf(floatArrayOf(-hx, -hy, -hz), floatArrayOf(hx, -hy, -hz), floatArrayOf(hx, -hy, hz), floatArrayOf(-hx, -hy, hz)), floatArrayOf(0f, -1f, 0f), sx, sz),
        )
        for (f in faces) {
            val n = nx(f.n[0], f.n[1], f.n[2])
            val w = f.w
            val h = f.h
            val pts = arrayOf(
                tx(f.p[0][0], f.p[0][1], f.p[0][2]),
                tx(f.p[1][0], f.p[1][1], f.p[1][2]),
                tx(f.p[2][0], f.p[2][1], f.p[2][2]),
                tx(f.p[3][0], f.p[3][1], f.p[3][2]),
            )
            val u0 = uvOffU; val u1 = uvOffU + w * uvScaleU
            val v0 = uvOffV; val v1 = uvOffV + h * uvScaleV
            val a = addVertex(pts[0][0], pts[0][1], pts[0][2], n[0], n[1], n[2], u0, v0, color)
            val b = addVertex(pts[1][0], pts[1][1], pts[1][2], n[0], n[1], n[2], u1, v0, color)
            val c = addVertex(pts[2][0], pts[2][1], pts[2][2], n[0], n[1], n[2], u1, v1, color)
            val d = addVertex(pts[3][0], pts[3][1], pts[3][2], n[0], n[1], n[2], u0, v1, color)
            quad(a, b, c, d)
        }
    }

    /** 竖直圆柱 / 圆台（rTop=0 即圆锥）。 */
    fun addCylinder(
        cx: Float, baseY: Float, cz: Float,
        rBottom: Float, rTop: Float, height: Float,
        segments: Int, color: ForestCabinParams.Rgb,
        tiltX: Float = 0f, tiltZ: Float = 0f,
    ) {
        val seg = segments.coerceAtLeast(3)
        val ringB = ArrayList<Int>()
        val ringT = ArrayList<Int>()
        for (i in 0..seg) {
            val a = i.toFloat() / seg * Math.PI.toFloat() * 2f
            val ca = cos(a); val sa = sin(a)
            val nx = ca; val nz = sa
            ringB.add(addVertex(cx + ca * rBottom, baseY, cz + sa * rBottom, nx, 0f, nz, i.toFloat() / seg, 0f, color))
            ringT.add(addVertex(cx + ca * rTop, baseY + height, cz + sa * rTop, nx, 0f, nz, i.toFloat() / seg, 1f, color))
        }
        for (i in 0 until seg) {
            val a = ringB[i]; val b = ringB[i + 1]
            val c = ringT[i + 1]; val d = ringT[i]
            quad(a, b, c, d)
        }
        if (rTop > 1e-4f) {
            val center = addVertex(cx, baseY + height, cz, 0f, 1f, 0f, 0.5f, 0.5f, color)
            val topRing = ArrayList<Int>()
            for (i in 0..seg) {
                val a = i.toFloat() / seg * Math.PI.toFloat() * 2f
                topRing.add(addVertex(cx + cos(a) * rTop, baseY + height, cz + sin(a) * rTop, 0f, 1f, 0f, 0.5f + cos(a) * 0.5f, 0.5f + sin(a) * 0.5f, color))
            }
            for (i in 0 until seg) tri(center, topRing[i + 1], topRing[i])
        }
        // tilt 参数保留给调用方以旋转模型矩阵实现；此处不烘焙倾斜（树保持竖直）
        if (tiltX != 0f || tiltZ != 0f) {
            // 为保持接口简单，倾斜由调用方在调用前用局部变换处理（当前场景未使用）
        }
    }

    /** 旋转体（剖面 [r, y] 从下到上）。 */
    fun addLathe(profile: Array<FloatArray>, segments: Int, color: ForestCabinParams.Rgb, uRepeat: Float = 2f) {
        val rings = profile.size
        val grid = Array(rings) { IntArray(segments + 1) }
        for (r in 0 until rings) {
            val pr = profile[r][0]
            val py = profile[r][1]
            // 剖面切线 → 法线
            val r0 = profile[max(0, r - 1)][0]; val y0 = profile[max(0, r - 1)][1]
            val r1 = profile[min(rings - 1, r + 1)][0]; val y1 = profile[min(rings - 1, r + 1)][1]
            val dr = r1 - r0; val dy = y1 - y0
            var nr = dy; var ny = -dr
            val l = sqrt(nr * nr + ny * ny)
            if (l > 1e-6f) { nr /= l; ny /= l } else { nr = 1f; ny = 0f }
            for (s in 0..segments) {
                val a = s.toFloat() / segments * Math.PI.toFloat() * 2f
                val ca = cos(a); val sa = sin(a)
                grid[r][s] = addVertex(pr * ca, py, pr * sa, nr * ca, ny, nr * sa, s.toFloat() / segments * uRepeat, r.toFloat() / rings, color)
            }
        }
        for (r in 0 until rings - 1) {
            for (s in 0 until segments) {
                val a = grid[r][s]; val b = grid[r][s + 1]
                val c = grid[r + 1][s + 1]; val d = grid[r + 1][s]
                quad(a, b, c, d)
            }
        }
    }

    /** 水平圆盘（朝上），用于睡莲叶 / 踏石。 */
    fun addDisc(cx: Float, y: Float, cz: Float, rx: Float, rz: Float, rot: Float, segments: Int, color: ForestCabinParams.Rgb) {
        val c = addVertex(cx, y, cz, 0f, 1f, 0f, 0.5f, 0.5f, color)
        val ring = ArrayList<Int>()
        val cr = cos(rot); val sr = sin(rot)
        for (i in 0..segments) {
            val a = i.toFloat() / segments * Math.PI.toFloat() * 2f
            val lx = cos(a) * rx; val lz = sin(a) * rz
            val x = cx + lx * cr + lz * sr
            val z = cz - lx * sr + lz * cr
            ring.add(addVertex(x, y, z, 0f, 1f, 0f, 0.5f + cos(a) * 0.5f, 0.5f + sin(a) * 0.5f, color))
        }
        for (i in 0 until segments) tri(c, ring[i + 1], ring[i])
    }

    /** 草叶 / 叶片（双面四边形，带 sway 属性）。 */
    fun addBlade(
        x: Float, y: Float, z: Float,
        height: Float, width: Float, yaw: Float,
        color: ForestCabinParams.Rgb, sway: Float = 1f,
        leanX: Float = 0f, leanZ: Float = 0f,
    ) {
        val c = cos(yaw); val s = sin(yaw)
        val hw = width / 2f
        // 局部横向 (c, 0, -s) 与法线 (s, 0, c)
        val px = c * hw; val pz = -s * hw
        val nx = s; val nz = c
        val topX = x + leanX; val topZ = z + leanZ
        val a = addVertex(x - px, y, z - pz, nx, 0.3f, nz, 0f, 0f, color, 0f)
        val b = addVertex(x + px, y, z + pz, nx, 0.3f, nz, 1f, 0f, color, 0f)
        val d = addVertex(topX - px * 0.35f, y + height, topZ - pz * 0.35f, nx, 0.3f, nz, 1f, 1f, color, sway)
        val e = addVertex(topX + px * 0.35f, y + height, topZ + pz * 0.35f, nx, 0.3f, nz, 0f, 1f, color, sway)
        quad(a, b, d, e)
        // 背面（双面）
        quad(b, a, e, d)
    }

    fun build(): ForestCabinGeometry.MeshData {
        val v = FloatArray(verts.size)
        for (i in verts.indices) v[i] = verts[i]
        val ix = IntArray(idx.size)
        for (i in idx.indices) ix[i] = idx[i]
        return ForestCabinGeometry.MeshData(v, ix)
    }

    companion object {
        const val STRIDE = 12
    }
}

/**
 * 场景几何生成（地形 / 底座 / 木屋 / 树 / 道具 / 水岸 / 草）。
 * 所有网格在世界空间合并（除水车以局部坐标 + 模型矩阵单独绘制）。
 */
internal object ForestCabinGeometry {

    const val STRIDE = MeshBuilder.STRIDE

    class MeshData(val vertices: FloatArray, val indices: IntArray) {
        val vertexCount: Int get() = vertices.size / STRIDE
        val triangleCount: Int get() = indices.size / 3
    }

    /** 水面网格：pos3 + uv2 + depth1 + edge1 = 7 float/顶点。 */
    class WaterData(val vertices: FloatArray, val indices: IntArray) {
        val vertexCount: Int get() = vertices.size / WATER_STRIDE
        val triangleCount: Int get() = indices.size / 3
        companion object { const val WATER_STRIDE = 7 }
    }

    // ── 噪声 / 工具 ────────────────────────────────────────────────────────

    fun clamp01(v: Float): Float = min(1f, max(0f, v))

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        if (e1 == e0) return if (x >= e1) 1f else 0f
        val t = clamp01((x - e0) / (e1 - e0))
        return t * t * (3f - 2f * t)
    }

    private fun hash2(ix: Int, iz: Int): Float {
        val s = sin(ix * 127.1 + iz * 311.7 + 17.13) * 43758.5453123
        return (s - kotlin.math.floor(s)).toFloat()
    }

    fun valueNoise(x: Float, z: Float): Float {
        val ix = kotlin.math.floor(x).toInt()
        val iz = kotlin.math.floor(z).toInt()
        val fx = x - ix
        val fz = z - iz
        val a = hash2(ix, iz)
        val b = hash2(ix + 1, iz)
        val c = hash2(ix, iz + 1)
        val d = hash2(ix + 1, iz + 1)
        return lerp(lerp(a, b, fx), lerp(c, d, fx), fz)
    }

    fun fbm2(x: Float, z: Float, octaves: Int = 4): Float {
        var v = 0f
        var amp = 0.5f
        var px = x; var pz = z
        for (i in 0 until octaves) {
            v += amp * valueNoise(px, pz)
            px = px * 2.03f + 17.1f
            pz = pz * 2.01f - 9.7f
            amp *= 0.5f
        }
        return v
    }

    // ── 溪流中心线 / 宽度 / 池塘 ───────────────────────────────────────────

    /** 溪流中心线采样数（原型 180 段 + 1）。 */
    const val CREEK_SAMPLES = 181

    private val creekCache: FloatArray by lazy { buildCreekSamples() }

    /** 返回 [x, z, tx, tz, t] × 181。 */
    fun creekSamples(): FloatArray = creekCache

    private fun buildCreekSamples(): FloatArray {
        val pts = ForestCabinParams.CREEK_PATH
        val n = pts.size
        // Catmull-Rom（均匀参数化，足够平滑；原型用 centripetal 差异极小）
        fun cr(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
            val t2 = t * t; val t3 = t2 * t
            return 0.5f * ((2f * p1) + (-p0 + p2) * t + (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 + (-p0 + 3f * p1 - 3f * p2 + p3) * t3)
        }
        val out = FloatArray(CREEK_SAMPLES * 5)
        for (i in 0 until CREEK_SAMPLES) {
            val u = i.toFloat() / (CREEK_SAMPLES - 1)
            val f = u * (n - 1)
            val seg = min(n - 2, kotlin.math.floor(f).toInt())
            val lt = f - seg
            val p0 = pts[max(0, seg - 1)]
            val p1 = pts[seg]
            val p2 = pts[seg + 1]
            val p3 = pts[min(n - 1, seg + 2)]
            val x = cr(p0[0], p1[0], p2[0], p3[0], lt)
            val z = cr(p0[1], p1[1], p2[1], p3[1], lt)
            // 切向用相邻差分
            val u2 = min(1f, u + 0.01f)
            val f2 = u2 * (n - 1)
            val seg2 = min(n - 2, kotlin.math.floor(f2).toInt())
            val lt2 = f2 - seg2
            val q0 = pts[max(0, seg2 - 1)]
            val q1 = pts[seg2]
            val q2 = pts[seg2 + 1]
            val q3 = pts[min(n - 1, seg2 + 2)]
            var tx = cr(q0[0], q1[0], q2[0], q3[0], lt2) - x
            var tz = cr(q0[1], q1[1], q2[1], q3[1], lt2) - z
            val tl = hypot(tx, tz)
            if (tl > 1e-5f) { tx /= tl; tz /= tl } else { tx = 0f; tz = 1f }
            val b = i * 5
            out[b] = x; out[b + 1] = z; out[b + 2] = tx; out[b + 3] = tz; out[b + 4] = u
        }
        return out
    }

    fun creekWidth(t: Float): Float =
        0.6f + 0.2f * t + 0.065f * sin(t * 21f + 0.7f) + 0.035f * sin(t * 43f + 1.9f)

    fun creekSurfaceY(t: Float): Float = lerp(1.15f, ForestCabinParams.POND_Y - 0.018f, clamp01(t))

    data class CreekHit(val dist: Float, val t: Float, val tx: Float, val tz: Float)

    fun nearestCreek(x: Float, z: Float): CreekHit {
        val s = creekSamples()
        var best = Float.MAX_VALUE
        var bestI = 0
        for (i in 0 until CREEK_SAMPLES) {
            val dx = x - s[i * 5]
            val dz = z - s[i * 5 + 1]
            val d = dx * dx + dz * dz
            if (d < best) { best = d; bestI = i }
        }
        val b = bestI * 5
        return CreekHit(sqrt(best), s[b + 4], s[b + 2], s[b + 3])
    }

    fun pondNorm(x: Float, z: Float): Float {
        val dx = x - ForestCabinParams.POND_CX
        val dz = z - ForestCabinParams.POND_CZ
        val c = cos(ForestCabinParams.POND_ROT)
        val s = sin(ForestCabinParams.POND_ROT)
        val ex = (dx * c + dz * s) / ForestCabinParams.POND_RX
        val ez = (-dx * s + dz * c) / ForestCabinParams.POND_RZ
        return hypot(ex, ez)
    }

    fun terrainRadiusAt(theta: Float): Float =
        ForestCabinParams.TERRAIN_RADIUS * (1f + 0.012f * sin(5f * theta + 0.4f) + 0.008f * sin(8f * theta - 1.1f) + 0.004f * sin(13f * theta + 0.3f))

    /** 地形高度（原型 `g_` 的简化：基础台地 + 池塘下凹 + 溪槽）。 */
    fun terrainHeight(x: Float, z: Float): Float {
        val r = hypot(x, z)
        val theta = atan2(z, x)
        val inner = 0.515f + 0.045f * sin(3f * theta + 0.7f) + 0.025f * sin(7f * theta - 0.4f)
        var outer = 0.95f + 0.075f * cos(r * 0.38f) + 0.035f * (fbm2(x * 0.45f, z * 0.45f, 3) * 2f - 1f)
        outer += 0.5f * exp(-((x - ForestCabinParams.CABIN_X) * (x - ForestCabinParams.CABIN_X) / 19f + (z - ForestCabinParams.CABIN_Z) * (z - ForestCabinParams.CABIN_Z) / 17f))
        outer += 0.5f * exp(-((x - 5.7f) * (x - 5.7f) + (z + 3.72f) * (z + 3.72f)) / 2.1f)
        outer += 0.16f * exp(-((x + 6.6f) * (x + 6.6f) + (z + 1.6f) * (z + 1.6f)) / 6f)
        outer += 0.11f * exp(-((x - 4.1f) * (x - 4.1f) + (z + 3.6f) * (z + 3.6f)) / 10f)
        var h = lerp(outer, inner, smoothstep(7.35f, 9.78f, r))

        // 池塘下凹
        val pr = pondNorm(x, z)
        if (pr < 1.24f) {
            val bottom = ForestCabinParams.POND_Y - 0.45f + 0.055f * (fbm2(x * 1.25f + 5f, z * 1.25f - 3f, 2) * 2f - 1f)
            h = lerp(h, bottom, 1f - smoothstep(0.75f, 1.17f, pr))
        }
        // 溪槽
        val hit = nearestCreek(x, z)
        val w = creekWidth(hit.t)
        if (hit.dist < w + 0.72f) {
            val bed = creekSurfaceY(hit.t) - 0.35f + 0.035f * (fbm2(x * 1.1f, z * 1.1f, 2) * 2f - 1f)
            h = lerp(bed, h, smoothstep(w * 0.5f, w + 0.5f, hit.dist))
        }
        return h
    }

    // ── 地形 ────────────────────────────────────────────────────────────────

    const val TERRAIN_SEGMENTS = 224

    fun buildTerrain(rings: Int = 80): MeshData {
        val segs = TERRAIN_SEGMENTS
        val ringCount = rings.coerceAtLeast(4)
        val b = MeshBuilder()
        val base = ForestCabinParams.Rgb(1f, 1f, 1f)
        for (i in 0..segs) {
            val theta = i.toFloat() / segs * Math.PI.toFloat() * 2f
            val ct = cos(theta); val st = sin(theta)
            val rad = terrainRadiusAt(theta)
            for (j in 0..ringCount) {
                val c = j.toFloat() / ringCount
                val l = rad * c
                val x = l * ct
                val z = l * st
                val y = terrainHeight(x, z)
                // 法线：有限差分
                val e = 0.08f
                val hx = terrainHeight(x + e, z) - terrainHeight(x - e, z)
                val hz = terrainHeight(x, z + e) - terrainHeight(x, z - e)
                var nx = -hx / (2f * e); var ny = 1f; var nz = -hz / (2f * e)
                val nl = sqrt(nx * nx + ny * ny + nz * nz)
                nx /= nl; ny /= nl; nz /= nl
                val u = x / (2f * ForestCabinParams.UV_HALF) + 0.5f
                val v = z / (2f * ForestCabinParams.UV_HALF) + 0.5f
                val shade = clamp01(0.86f + 0.17f * (fbm2(x * 0.65f + 10f, z * 0.65f - 4f, 3) * 2f - 1f) * 0.5f + 0.08f)
                val col = ForestCabinParams.Rgb(shade, shade, shade)
                b.addVertex(x, y, z, nx, ny, nz, u, v, col)
            }
        }
        val stride = ringCount + 1
        for (i in 0 until segs) {
            for (j in 0 until ringCount) {
                val n = i * stride + j
                val r = (i + 1) * stride + j
                val a = n + 1
                val c = r + 1
                b.tri(n, r, a)
                b.tri(r, c, a)
            }
        }
        return b.build()
    }

    // ── 底座（胡桃木车削 + 黄铜环）─────────────────────────────────────────

    private val PLINTH_PROFILE = arrayOf(
        floatArrayOf(0f, -0.98f), floatArrayOf(8.9f, -0.98f), floatArrayOf(9.5f, -0.965f),
        floatArrayOf(10.08f, -0.915f), floatArrayOf(10.46f, -0.81f), floatArrayOf(10.69f, -0.68f),
        floatArrayOf(10.82f, -0.51f), floatArrayOf(10.835f, -0.36f), floatArrayOf(10.78f, -0.21f),
        floatArrayOf(10.66f, -0.08f), floatArrayOf(10.52f, 0.025f), floatArrayOf(10.41f, 0.075f),
        floatArrayOf(10.3f, 0.088f), floatArrayOf(10.17f, 0.088f), floatArrayOf(10.1f, 0.062f),
        floatArrayOf(9.97f, 0.06f), floatArrayOf(0f, 0.06f),
    )

    fun buildPlinth(): MeshData {
        val b = MeshBuilder()
        b.addLathe(PLINTH_PROFILE, 180, ForestCabinParams.WALNUT, uRepeat = 4f)
        return b.build()
    }

    fun buildBrassRings(): MeshData {
        val b = MeshBuilder()
        val ringProfile = { r: Float, y0: Float, y1: Float ->
            arrayOf(
                floatArrayOf(r, y0), floatArrayOf(r, y1),
            )
        }
        b.addLathe(ringProfile(10.115f, 0.068f, 0.132f), 180, ForestCabinParams.BRASS, uRepeat = 6f)
        b.addLathe(ringProfile(10.845f, -0.384f, -0.336f), 180, ForestCabinParams.BRASS, uRepeat = 6f)
        b.addLathe(ringProfile(10.71f, -0.235f, -0.165f), 180, ForestCabinParams.BRASS_DARK, uRepeat = 6f)
        return b.build()
    }

    // ── 木屋 ────────────────────────────────────────────────────────────────

    fun cabinToWorld(lx: Float, ly: Float, lz: Float): ForestCabinParams.V3 {
        val c = cos(ForestCabinParams.CABIN_ROT)
        val s = sin(ForestCabinParams.CABIN_ROT)
        return ForestCabinParams.V3(
            ForestCabinParams.CABIN_X + lx * c + lz * s,
            ly,
            ForestCabinParams.CABIN_Z - lx * s + lz * c,
        )
    }

    /** 木屋地台中心的世界 y。 */
    fun cabinBaseY(): Float = terrainHeight(ForestCabinParams.CABIN_X, ForestCabinParams.CABIN_Z) + ForestCabinParams.CABIN_FLOOR_Y

    fun buildCabinWood(): MeshData {
        val b = MeshBuilder()
        val yaw = ForestCabinParams.CABIN_ROT
        val baseY = cabinBaseY()
        val w = ForestCabinParams.CABIN_W
        val d = ForestCabinParams.CABIN_D
        val log = ForestCabinParams.LOG_BASE
        val logDark = ForestCabinParams.LOG_DARK
        val wallH = 1.55f
        val wallMid = baseY + 0.16f + wallH / 2f
        // 地板
        b.addBox(cabinToWorld(0f, baseY - 0.11f, 0f).let { it.x }, baseY - 0.11f, cabinToWorld(0f, 0f, 0f).z, w + 0.35f, 0.22f, d + 0.35f, yaw, 0f, 0f, logDark, 0.4f, 0.4f)
        // 四壁
        val front = cabinToWorld(0f, 0f, d / 2f)
        val back = cabinToWorld(0f, 0f, -d / 2f)
        val left = cabinToWorld(-w / 2f, 0f, 0f)
        val right = cabinToWorld(w / 2f, 0f, 0f)
        b.addBox(front.x, wallMid, front.z, w, wallH, 0.14f, yaw, 0f, 0f, log, 0.35f, 0.5f)
        b.addBox(back.x, wallMid, back.z, w, wallH, 0.14f, yaw, 0f, 0f, log, 0.35f, 0.5f)
        b.addBox(left.x, wallMid, left.z, 0.14f, wallH, d, yaw, 0f, 0f, log, 0.35f, 0.5f)
        b.addBox(right.x, wallMid, right.z, 0.14f, wallH, d, yaw, 0f, 0f, log, 0.35f, 0.5f)
        // 山墙（三角近似：两块斜置薄板）
        val gableY = baseY + 0.16f + wallH + 0.30f
        for (side in listOf(-1f, 1f)) {
            val gz = side * d / 2f
            val g = cabinToWorld(0f, 0f, gz)
            b.addBox(g.x, gableY, g.z, w * 0.62f, 0.62f, 0.12f, yaw, 0f, 0f, logDark, 0.35f, 0.35f)
        }
        // 屋顶两坡（板岩）
        val roofY = baseY + 0.16f + wallH + 0.58f
        val pitch = 0.58f
        for (side in listOf(-1f, 1f)) {
            val rz = side * (d * 0.27f)
            val r = cabinToWorld(0f, 0f, rz)
            b.addBox(r.x, roofY, r.z, w + 0.62f, 0.13f, d * 0.68f, yaw, side * pitch, 0f, ForestCabinParams.SLATE, 0.4f, 0.4f)
        }
        // 屋脊梁
        val ridge = cabinToWorld(0f, 0f, 0f)
        b.addBox(ridge.x, roofY + 0.48f, ridge.z, w + 0.7f, 0.12f, 0.16f, yaw, 0f, 0f, ForestCabinParams.LOG_LIGHT, 0.4f, 0.2f)
        // 门（前墙）
        val door = cabinToWorld(ForestCabinParams.CABIN_DOOR_X, 0f, d / 2f + 0.085f)
        val doorH = 1.55f
        b.addBox(door.x, baseY + 0.16f + doorH / 2f, door.z, ForestCabinParams.CABIN_DOOR_W, doorH, 0.06f, yaw, 0f, 0f, ForestCabinParams.LOG_DARK, 0.4f, 0.6f)
        // 门廊
        val porch = cabinToWorld(0f, 0f, d / 2f + 0.55f)
        b.addBox(porch.x, baseY + 0.04f, porch.z, w * 0.9f, 0.10f, 1.1f, yaw, 0f, 0f, ForestCabinParams.LOG_LIGHT, 0.4f, 0.4f)
        for (sx in listOf(-w * 0.38f, w * 0.38f)) {
            val p = cabinToWorld(sx, 0f, d / 2f + 1.02f)
            b.addCylinder(p.x, baseY + 0.05f, p.z, 0.075f, 0.07f, 1.55f, 8, ForestCabinParams.LOG_DARK)
        }
        // 花箱
        val fb = cabinToWorld(-0.95f, 0f, d / 2f + 0.22f)
        b.addBox(fb.x, baseY + 1.12f, fb.z, 0.62f, 0.18f, 0.22f, yaw, 0f, 0f, ForestCabinParams.CORAL_PAINT)
        return b.build()
    }

    fun buildCabinStone(): MeshData {
        val b = MeshBuilder()
        val yaw = ForestCabinParams.CABIN_ROT
        val baseY = cabinBaseY()
        // 石烟囱
        val ch = cabinToWorld(-0.95f, 0f, -0.5f)
        b.addBox(ch.x, baseY + 1.75f, ch.z, 0.56f, 2.6f, 0.56f, yaw, 0f, 0f, ForestCabinParams.Rgb(0.62f, 0.60f, 0.56f), 0.8f, 0.8f)
        b.addBox(ch.x, baseY + 3.08f, ch.z, 0.68f, 0.12f, 0.68f, yaw, 0f, 0f, ForestCabinParams.SLATE)
        // 地基石
        for (i in -2..2) {
            val s = cabinToWorld(i * 0.72f, 0f, 0f)
            b.addBox(s.x, baseY - 0.05f, s.z, 0.66f, 0.3f, ForestCabinParams.CABIN_D + 0.4f, yaw, 0f, 0f, ForestCabinParams.Rgb(0.56f, 0.54f, 0.50f), 0.6f, 0.6f)
        }
        return b.build()
    }

    /** 窗光 / 门内自发光面（wood program，uEmissive 高亮）。 */
    fun buildCabinEmissive(): MeshData {
        val b = MeshBuilder()
        val yaw = ForestCabinParams.CABIN_ROT
        val baseY = cabinBaseY()
        val d = ForestCabinParams.CABIN_D
        val warm = ForestCabinParams.Rgb(1f, 0.92f, 0.72f)
        val y = baseY + (ForestCabinParams.CABIN_WINDOW_SILL + ForestCabinParams.CABIN_WINDOW_TOP) / 2f
        val h = ForestCabinParams.CABIN_WINDOW_TOP - ForestCabinParams.CABIN_WINDOW_SILL
        for (wx in listOf(-1.0f, 0.62f)) {
            val p = cabinToWorld(wx, 0f, d / 2f + 0.09f)
            b.addBox(p.x, y, p.z, 0.58f, h, 0.05f, yaw, 0f, 0f, warm)
        }
        // 门内暖光
        val door = cabinToWorld(ForestCabinParams.CABIN_DOOR_X, 0f, d / 2f + 0.12f)
        b.addBox(door.x, baseY + 0.95f, door.z, ForestCabinParams.CABIN_DOOR_W * 0.8f, 1.25f, 0.04f, yaw, 0f, 0f, warm)
        // 悬挂灯笼玻璃
        val lan = cabinToWorld(0.55f, 0f, d / 2f + 0.72f)
        b.addBox(lan.x, baseY + 2.25f, lan.z, 0.16f, 0.22f, 0.16f, yaw, 0f, 0f, ForestCabinParams.Rgb(1f, 0.85f, 0.55f))
        return b.build()
    }

    /** 水车（局部坐标，轴沿 X；用模型矩阵旋转）。 */
    fun buildWheel(): MeshData {
        val b = MeshBuilder()
        val wood = ForestCabinParams.LOG_LIGHT
        val brass = ForestCabinParams.BRASS
        // 轮辋（两个环，用圆柱沿 X 轴：以 addCylinder 后手工变换？简化：用 8 段盒子围成环）
        val r = ForestCabinParams.WHEEL_RADIUS
        val segs = 16
        for (side in listOf(-0.13f, 0.13f)) {
            for (i in 0 until segs) {
                val a = i.toFloat() / segs * Math.PI.toFloat() * 2f
                val x = 0f
                val y = cos(a) * r
                val z = sin(a) * r
                b.addBox(x + side, y, z, 0.10f, 0.16f, 0.16f, 0f, 0f, 0f, wood)
            }
        }
        // 辐条
        for (i in 0 until 8) {
            val a = i.toFloat() / 8f * Math.PI.toFloat() * 2f
            val y = cos(a) * r * 0.5f
            val z = sin(a) * r * 0.5f
            b.addBox(0f, y, z, 0.08f, 0.10f, r * 0.98f, a, 0f, 0f, wood)
        }
        // 轴
        b.addBox(0f, 0f, 0f, 0.46f, 0.16f, 0.16f, 0f, 0f, 0f, brass)
        // 叶片
        for (i in 0 until 8) {
            val a = i.toFloat() / 8f * Math.PI.toFloat() * 2f
            val y = cos(a) * r * 0.86f
            val z = sin(a) * r * 0.86f
            b.addBox(0f, y, z, 0.34f, 0.34f, 0.06f, a + 1.57f, 0f, 0f, ForestCabinParams.LOG_BASE)
        }
        return b.build()
    }

    fun wheelWorld(): ForestCabinParams.V3 {
        val baseY = cabinBaseY()
        return cabinToWorld(ForestCabinParams.WHEEL_LOCAL_X, baseY + 0.55f, ForestCabinParams.WHEEL_LOCAL_Z)
    }

    fun chimneyTop(): ForestCabinParams.V3 {
        val baseY = cabinBaseY()
        return cabinToWorld(-0.95f, baseY + 3.25f, -0.5f)
    }

    // ── 树 ──────────────────────────────────────────────────────────────────

    fun buildTrees(): MeshData {
        val b = MeshBuilder()
        val pineDark = ForestCabinParams.Rgb(0.19f, 0.35f, 0.24f)
        val pineMid = ForestCabinParams.Rgb(0.23f, 0.42f, 0.27f)
        val birchLeaf = ForestCabinParams.Rgb(0.44f, 0.61f, 0.33f)
        val firLeaf = ForestCabinParams.Rgb(0.15f, 0.31f, 0.24f)
        val trunk = ForestCabinParams.Rgb(0.42f, 0.29f, 0.21f)
        for (t in ForestCabinParams.TREES) {
            val baseY = terrainHeight(t.x, t.z)
            val isBirch = t.type == "birch"
            val trunkH = t.h * 0.45f
            val trunkColor = if (isBirch) ForestCabinParams.BIRCH else trunk
            b.addCylinder(t.x, baseY - 0.05f, t.z, t.r * 0.10f + 0.06f, t.r * 0.07f + 0.04f, trunkH, 7, trunkColor)
            val leaf = when (t.type) {
                "birch" -> birchLeaf
                "fir" -> firLeaf
                else -> pineDark
            }
            val layers = if (t.type == "fir") 4 else 3
            for (i in 0 until layers) {
                val frac = i.toFloat() / layers
                val cy = baseY + t.h * (0.32f + 0.56f * frac)
                val radius = t.r * (1f - 0.24f * i)
                val height = t.h * (0.34f - 0.04f * i)
                val col = if (i % 2 == 0) leaf else if (t.type == "birch") birchLeaf else pineMid
                b.addCylinder(t.x + t.leanX * frac * 0.5f, cy, t.z + t.leanZ * frac * 0.5f, radius, 0f, height, 8, col)
            }
        }
        return b.build()
    }

    // ── 道具 / 水岸 ─────────────────────────────────────────────────────────

    fun buildProps(): MeshData {
        val b = MeshBuilder()
        val rnd = ForestCabinRandom(5150)
        // 巨石
        for (i in 0 until 6) {
            val ang = i * 1.07f
            val rad = 4.2f + i * 0.75f
            val x = cos(ang) * rad
            val z = sin(ang) * rad
            if (pondNorm(x, z) < 1.3f) continue
            val y = terrainHeight(x, z)
            val s = rnd.range(0.5f, 1.05f)
            b.addBox(x, y + s * 0.25f, z, s * 1.3f, s * 0.75f, s, rnd.range(0f, 3f), rnd.range(-0.2f, 0.2f), rnd.range(-0.2f, 0.2f), ForestCabinParams.Rgb(0.54f, 0.55f, 0.52f))
        }
        // 倒木 ×2
        val logs = arrayOf(floatArrayOf(-4.55f, 0.15f, 0.32f, 2.35f), floatArrayOf(4.75f, 3.55f, -0.55f, 1.95f))
        for (l in logs) {
            val y = terrainHeight(l[0], l[1])
            b.addBox(l[0], y + 0.24f, l[1], l[3], 0.46f, 0.46f, l[2], 0f, 0f, ForestCabinParams.LOG_DARK, 0.5f, 0.5f)
        }
        // 路径灯笼 ×2
        for (p in arrayOf(floatArrayOf(0.12f, 1.98f), floatArrayOf(0.26f, 5.56f))) {
            val y = terrainHeight(p[0], p[1])
            b.addCylinder(p[0], y, p[1], 0.06f, 0.05f, 1.55f, 6, ForestCabinParams.Rgb(0.2f, 0.22f, 0.24f))
            b.addBox(p[0], y + 1.68f, p[1], 0.22f, 0.26f, 0.22f, 0f, 0f, 0f, ForestCabinParams.Rgb(1f, 0.82f, 0.52f))
        }
        // 睡莲叶 ×12
        val lilyRnd = ForestCabinRandom(808)
        for (i in 0 until ForestCabinParams.LILY_PAD_COUNT) {
            val a = lilyRnd.nextFloat() * Math.PI * 2
            val rr = sqrt(lilyRnd.nextFloat().toFloat()) * 0.78f
            val lx = cos(a).toFloat() * rr
            val lz = sin(a).toFloat() * rr
            val c = cos(ForestCabinParams.POND_ROT); val s = sin(ForestCabinParams.POND_ROT)
            val x = ForestCabinParams.POND_CX + lx * ForestCabinParams.POND_RX * c - lz * ForestCabinParams.POND_RZ * s
            val z = ForestCabinParams.POND_CZ + lx * ForestCabinParams.POND_RX * s + lz * ForestCabinParams.POND_RZ * c
            val rad = lilyRnd.range(0.18f, 0.30f)
            b.addDisc(x, ForestCabinParams.POND_Y + 0.012f, z, rad, rad * 0.85f, lilyRnd.range(0f, 3f), 12, ForestCabinParams.Rgb(0.31f, 0.54f, 0.34f))
        }
        // 荷花 ×3
        for (i in 0 until ForestCabinParams.LOTUS_COUNT) {
            val a = 0.7f + i * 2.1f
            val x = ForestCabinParams.POND_CX + cos(a) * 0.8f
            val z = ForestCabinParams.POND_CZ + sin(a) * 0.45f
            b.addCylinder(x, ForestCabinParams.POND_Y, z, 0.11f, 0.02f, 0.22f, 8, ForestCabinParams.Rgb(0.95f, 0.62f, 0.70f))
        }
        // 栈桥 7 板
        for (i in 0 until ForestCabinParams.JETTY_PLANKS) {
            val x = 0.12f + (-1.05f - 0.12f) * i / (ForestCabinParams.JETTY_PLANKS - 1)
            b.addBox(x, 0.66f, 5.3f, 0.15f, 0.06f, 0.62f, 0.05f * i, 0f, 0f, ForestCabinParams.LOG_LIGHT)
        }
        // 划艇
        b.addBox(4.66f, 0.62f, 5.42f, 1.35f, 0.30f, 0.56f, -1.52f, 0f, 0f, ForestCabinParams.Rgb(0.12f, 0.41f, 0.54f))
        // 踏石 ×5
        for (i in 0 until ForestCabinParams.STEPPING_STONES) {
            val t = 0.18f + i * 0.14f
            val x = lerp(5.62f, -1.13f, t)
            val z = lerp(-3.68f, 4.08f, t)
            b.addBox(x + 0.25f, 0.58f, z + 0.1f, 0.42f, 0.12f, 0.36f, i * 0.6f, 0f, 0f, ForestCabinParams.Rgb(0.55f, 0.56f, 0.53f))
        }
        // 芦苇 ×6 丛
        val reedRnd = ForestCabinRandom(909)
        for (i in 0 until ForestCabinParams.REED_CLUSTERS) {
            val a = i * 1.05f + 0.3f
            val cx = ForestCabinParams.POND_CX + cos(a) * 2.75f
            val cz = ForestCabinParams.POND_CZ + sin(a) * 1.8f
            for (j in 0 until 5) {
                val x = cx + reedRnd.range(-0.18f, 0.18f)
                val z = cz + reedRnd.range(-0.18f, 0.18f)
                b.addCylinder(x, ForestCabinParams.POND_Y - 0.1f, z, 0.025f, 0.012f, reedRnd.range(0.55f, 0.95f), 5, ForestCabinParams.Rgb(0.34f, 0.48f, 0.28f))
            }
        }
        // 野花簇（≤48）
        val flowerRnd = ForestCabinRandom(1212)
        val petals = listOf(
            ForestCabinParams.Rgb(0.96f, 0.86f, 0.62f),
            ForestCabinParams.Rgb(0.95f, 0.70f, 0.74f),
            ForestCabinParams.Rgb(0.92f, 0.92f, 0.86f),
            ForestCabinParams.Rgb(0.98f, 0.78f, 0.42f),
        )
        for (i in 0 until ForestCabinParams.FLOWER_CLUSTER_MAX) {
            val a = flowerRnd.nextFloat() * Math.PI * 2
            val rad = sqrt(flowerRnd.nextFloat().toFloat()) * 8.6f
            val x = cos(a).toFloat() * rad
            val z = sin(a).toFloat() * rad
            if (pondNorm(x, z) < 1.35f) continue
            val hit = nearestCreek(x, z)
            if (hit.dist < creekWidth(hit.t) + 0.4f) continue
            val y = terrainHeight(x, z)
            val col = petals[i % petals.size]
            b.addBox(x, y + 0.16f, z, 0.10f, 0.10f, 0.10f, i * 0.7f, 0f, 0f, col)
        }
        return b.build()
    }

    // ── 草（foliage 批次，带 sway）──────────────────────────────────────────

    fun buildGrass(count: Int): MeshData {
        val b = MeshBuilder()
        val rnd = ForestCabinRandom(2300)
        val greens = listOf(
            ForestCabinParams.Rgb(0.42f, 0.60f, 0.32f),
            ForestCabinParams.Rgb(0.36f, 0.53f, 0.29f),
            ForestCabinParams.Rgb(0.52f, 0.66f, 0.37f),
            ForestCabinParams.Rgb(0.30f, 0.48f, 0.30f),
        )
        var made = 0
        var guard = 0
        while (made < count && guard < count * 6) {
            guard++
            val a = rnd.nextFloat() * Math.PI * 2
            val rad = sqrt(rnd.nextFloat().toFloat()) * 9.3f
            val x = cos(a).toFloat() * rad
            val z = sin(a).toFloat() * rad
            if (pondNorm(x, z) < 1.18f) continue
            val hit = nearestCreek(x, z)
            if (hit.dist < creekWidth(hit.t) + 0.16f) continue
            // 木屋脚印
            val dx = x - ForestCabinParams.CABIN_X
            val dz = z - ForestCabinParams.CABIN_Z
            val c = cos(-ForestCabinParams.CABIN_ROT); val s = sin(-ForestCabinParams.CABIN_ROT)
            val lx = dx * c + dz * s
            val lz = -dx * s + dz * c
            if (abs(lx) < ForestCabinParams.CABIN_W / 2f + 0.5f && lz > -ForestCabinParams.CABIN_D / 2f - 0.5f && lz < 2.6f) continue
            val y = terrainHeight(x, z)
            val h = rnd.range(0.22f, 0.52f)
            val col = greens[made % greens.size]
            b.addBlade(
                x, y, z, h, rnd.range(0.035f, 0.07f), rnd.range(0f, 3.14f), col, 1f,
                leanX = rnd.range(-0.06f, 0.06f), leanZ = rnd.range(-0.06f, 0.06f),
            )
            made++
        }
        return b.build()
    }

    // ── 水面网格 ────────────────────────────────────────────────────────────

    fun buildCreek(cols: Int, rows: Int): WaterData {
        val stations = cols.coerceAtLeast(4)
        val across = rows.coerceAtLeast(2)
        val s = creekSamples()
        val v = ArrayList<Float>()
        val idx = ArrayList<Int>()
        val length = 11.2f // 原型 o_（路径长度近似）
        for (i in 0..stations) {
            val u = i.toFloat() / stations
            val fi = u * (CREEK_SAMPLES - 1)
            val i0 = min(CREEK_SAMPLES - 2, kotlin.math.floor(fi).toInt())
            val fr = fi - i0
            val x = lerp(s[i0 * 5], s[(i0 + 1) * 5], fr)
            val z = lerp(s[i0 * 5 + 1], s[(i0 + 1) * 5 + 1], fr)
            val tx = lerp(s[i0 * 5 + 2], s[(i0 + 1) * 5 + 2], fr)
            val tz = lerp(s[i0 * 5 + 3], s[(i0 + 1) * 5 + 3], fr)
            val w = creekWidth(u) + 0.055f
            val y = creekSurfaceY(u)
            // 左法向 = (tz, -tx)
            val nx = tz; val nz = -tx
            val p = smoothstep(0.905f, 0.995f, u)
            val m = 1f - smoothstep(0f, 0.035f, u)
            for (j in 0..across) {
                val ss = j.toFloat() / across * 2f - 1f
                val px = x + nx * ss * w
                val pz = z + nz * ss * w
                val depth = 1f - ss * ss * 0.96f
                val edge = max(abs(ss), max(p, m))
                v.add(px); v.add(y); v.add(pz)
                v.add(j.toFloat() / across); v.add(u * length)
                v.add(depth); v.add(edge)
            }
        }
        val stride = across + 1
        for (i in 0 until stations) {
            for (j in 0 until across) {
                val n = i * stride + j
                val r = (i + 1) * stride + j
                val a = n + 1
                val c = r + 1
                idx.add(n); idx.add(r); idx.add(a)
                idx.add(r); idx.add(c); idx.add(a)
            }
        }
        return WaterData(v.toFloatArray(), idx.toIntArray())
    }

    fun buildPond(cols: Int, rows: Int): WaterData {
        val segs = cols.coerceAtLeast(6)
        val rings = rows.coerceAtLeast(3)
        val v = ArrayList<Float>()
        val idx = ArrayList<Int>()
        val c = cos(ForestCabinParams.POND_ROT)
        val s = sin(ForestCabinParams.POND_ROT)
        for (i in 0..segs) {
            val ang = i.toFloat() / segs * Math.PI.toFloat() * 2f
            for (j in 0..rings) {
                val o = j.toFloat() / rings * 1.05f
                val l = o * cos(ang)
                val u = o * sin(ang)
                val dx = ForestCabinParams.POND_RX * l * s - ForestCabinParams.POND_RZ * u * c
                val dz = ForestCabinParams.POND_RX * l * c + ForestCabinParams.POND_RZ * u * s
                v.add(ForestCabinParams.POND_CX + dx); v.add(ForestCabinParams.POND_Y); v.add(ForestCabinParams.POND_CZ + dz)
                v.add(o * 0.5f + 0.5f); v.add(i.toFloat() / segs)
                v.add(1f - o * o * 0.94f); v.add(o / 1.05f)
            }
        }
        val stride = rings + 1
        for (i in 0 until segs) {
            for (j in 0 until rings) {
                val n = i * stride + j
                val r = (i + 1) * stride + j
                val a = n + 1
                val c2 = r + 1
                idx.add(n); idx.add(r); idx.add(a)
                idx.add(r); idx.add(c2); idx.add(a)
            }
        }
        return WaterData(v.toFloatArray(), idx.toIntArray())
    }

    /** 天空球（r=180，48×28）。 */
    fun buildSkySphere(radius: Float = 180f, segs: Int = 48, rings: Int = 28): MeshData {
        val b = MeshBuilder()
        val white = ForestCabinParams.Rgb(1f, 1f, 1f)
        val stride = segs + 1
        for (i in 0..segs) {
            val u = i.toFloat() / segs
            val phi = u * Math.PI.toFloat() * 2f
            for (j in 0..rings) {
                val v = j.toFloat() / rings
                val theta = v * Math.PI.toFloat()
                val x = sin(theta) * cos(phi) * radius
                val y = cos(theta) * radius
                val z = sin(theta) * sin(phi) * radius
                b.addVertex(x, y, z, x / radius, y / radius, z / radius, u, v, white)
            }
        }
        for (i in 0 until segs) {
            for (j in 0 until rings) {
                val n = i * stride + j
                val r = (i + 1) * stride + j
                b.tri(n, r, n + 1)
                b.tri(r, r + 1, n + 1)
            }
        }
        return b.build()
    }
}
