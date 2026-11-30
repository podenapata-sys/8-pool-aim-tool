package com.poolaim.assistant.engine

import kotlin.math.abs

/** Reusable geometric primitives. All functions are pure and allocation-light. */
object Geometry {

    /** Intersection of two infinite lines (p1→p2) and (p3→p4); null when parallel. */
    fun lineIntersection(p1: Vec2, p2: Vec2, p3: Vec2, p4: Vec2): Vec2? {
        val d1 = p2 - p1
        val d2 = p4 - p3
        val denom = d1 cross d2
        if (abs(denom) < 1e-12) return null
        val t = ((p3 - p1) cross d2) / denom
        return p1 + d1 * t
    }

    /** Intersection of two finite segments; null if they do not cross. */
    fun segmentIntersection(p1: Vec2, p2: Vec2, p3: Vec2, p4: Vec2): Vec2? {
        val d1 = p2 - p1
        val d2 = p4 - p3
        val denom = d1 cross d2
        if (abs(denom) < 1e-12) return null
        val t = ((p3 - p1) cross d2) / denom
        val u = ((p3 - p1) cross d1) / denom
        if (t < -1e-9 || t > 1 + 1e-9 || u < -1e-9 || u > 1 + 1e-9) return null
        return p1 + d1 * t
    }

    /**
     * Distance along a ray (origin + t*dir, t >= 0) to the first intersection with a
     * circle. `dir` need not be normalised; returned t is in units of `dir` length.
     * Returns null when the ray misses or the circle is behind the origin.
     */
    fun rayCircleIntersection(origin: Vec2, dir: Vec2, center: Vec2, radius: Double): Double? {
        val a = dir dot dir
        if (a < Vec2.EPS) return null
        val oc = origin - center
        val b = 2.0 * (oc dot dir)
        val c = (oc dot oc) - radius * radius
        val disc = b * b - 4 * a * c
        if (disc < 0) return null
        val sqrtD = safeSqrt(disc)
        val t1 = (-b - sqrtD) / (2 * a)
        val t2 = (-b + sqrtD) / (2 * a)
        return when {
            t1 >= 0 -> t1
            t2 >= 0 && c <= 0 -> 0.0 // origin already inside the circle
            else -> null
        }
    }

    /** Shortest distance from point p to the segment a→b. */
    fun pointSegmentDistance(p: Vec2, a: Vec2, b: Vec2): Double {
        val ab = b - a
        val len2 = ab.lengthSq()
        if (len2 < Vec2.EPS) return p.distanceTo(a)
        val t = ((p - a) dot ab / len2).coerceIn(0.0, 1.0)
        return p.distanceTo(a + ab * t)
    }

    /** Parameter t in [0,1] of the closest point on segment a→b to p. */
    fun closestT(p: Vec2, a: Vec2, b: Vec2): Double {
        val ab = b - a
        val len2 = ab.lengthSq()
        if (len2 < Vec2.EPS) return 0.0
        return ((p - a) dot ab / len2).coerceIn(0.0, 1.0)
    }

    /** True if two circles overlap (touching within tolerance is not overlap). */
    fun circlesOverlap(c1: Vec2, r1: Double, c2: Vec2, r2: Double, tolerance: Double = 1e-6): Boolean =
        c1.distanceTo(c2) < r1 + r2 - tolerance

    /** Reflect velocity v about a surface with (unit) normal n: v - 2(v·n)n. */
    fun reflect(v: Vec2, normal: Vec2): Vec2 {
        val n = normal.normalized()
        return v - n * (2.0 * (v dot n))
    }

    /** Mirror a point across the vertical line x = lineX. */
    fun mirrorX(p: Vec2, lineX: Double) = Vec2(2 * lineX - p.x, p.y)

    /** Mirror a point across the horizontal line y = lineY. */
    fun mirrorY(p: Vec2, lineY: Double) = Vec2(p.x, 2 * lineY - p.y)

    /**
     * Does a ball travelling from `from` to `to` (centre path) pass within
     * `clearance` of `center`? Used for obstruction checks: a moving ball of radius R
     * is blocked by a stationary ball of radius R when the centre path comes within 2R.
     */
    fun pathBlockedBy(from: Vec2, to: Vec2, center: Vec2, clearance: Double): Boolean =
        pointSegmentDistance(center, from, to) < clearance - 1e-6
}
