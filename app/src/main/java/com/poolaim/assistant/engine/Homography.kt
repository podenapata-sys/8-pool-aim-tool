package com.poolaim.assistant.engine

import kotlin.math.abs

/**
 * Planar perspective transform estimated from four point correspondences. Used to map a
 * screenshot/photo of a table (with user-adjusted corners) onto table coordinates.
 */
class Homography private constructor(private val h: DoubleArray) {

    fun map(p: Vec2): Vec2? {
        val w = h[6] * p.x + h[7] * p.y + 1.0
        if (abs(w) < 1e-12) return null
        return Vec2((h[0] * p.x + h[1] * p.y + h[2]) / w, (h[3] * p.x + h[4] * p.y + h[5]) / w)
    }

    companion object {
        /** Solves for H such that H·src[i] ≈ dst[i]. Returns null for degenerate input. */
        fun fromPoints(src: List<Vec2>, dst: List<Vec2>): Homography? {
            if (src.size != 4 || dst.size != 4) return null
            val a = Array(8) { DoubleArray(9) }
            for (i in 0 until 4) {
                val (x, y) = src[i]; val (u, v) = dst[i]
                a[2 * i] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u)
                a[2 * i + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v)
            }
            val sol = solve(a) ?: return null
            if (sol.any { !it.isFinite() }) return null
            return Homography(sol)
        }

        /** Gaussian elimination with partial pivoting on an 8x9 augmented matrix. */
        private fun solve(m: Array<DoubleArray>): DoubleArray? {
            val n = 8
            for (col in 0 until n) {
                var pivot = col
                for (r in col + 1 until n) if (abs(m[r][col]) > abs(m[pivot][col])) pivot = r
                if (abs(m[pivot][col]) < 1e-10) return null
                val tmp = m[col]; m[col] = m[pivot]; m[pivot] = tmp
                for (r in 0 until n) {
                    if (r == col) continue
                    val f = m[r][col] / m[col][col]
                    for (c in col until n + 1) m[r][c] -= f * m[col][c]
                }
            }
            return DoubleArray(n) { m[it][n] / m[it][it] }
        }
    }
}
