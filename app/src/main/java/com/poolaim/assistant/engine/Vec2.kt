package com.poolaim.assistant.engine

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Immutable 2D vector used for every table calculation.
 *
 * Coordinate system (used consistently across the whole engine):
 *  - Units are millimetres on the playing surface.
 *  - Origin (0,0) is the top-left corner of the playing surface (cushion nose lines).
 *  - +x runs across the short side of the table (0..width).
 *  - +y runs down the long side of the table (0..length), matching screen
 *    coordinates in portrait orientation.
 */
data class Vec2(val x: Double, val y: Double) {
    operator fun plus(o: Vec2) = Vec2(x + o.x, y + o.y)
    operator fun minus(o: Vec2) = Vec2(x - o.x, y - o.y)
    operator fun times(s: Double) = Vec2(x * s, y * s)
    operator fun div(s: Double) = Vec2(x / s, y / s)
    operator fun unaryMinus() = Vec2(-x, -y)

    infix fun dot(o: Vec2): Double = x * o.x + y * o.y

    /** z-component of the 3D cross product; sign tells which side `o` is on. */
    infix fun cross(o: Vec2): Double = x * o.y - y * o.x

    fun length(): Double = hypot(x, y)
    fun lengthSq(): Double = x * x + y * y
    fun distanceTo(o: Vec2): Double = hypot(x - o.x, y - o.y)

    /** Unit vector; returns [ZERO] for (near) zero-length vectors instead of NaN. */
    fun normalized(): Vec2 {
        val l = length()
        return if (l < EPS) ZERO else Vec2(x / l, y / l)
    }

    /** Unit vector or null when the direction is undefined. */
    fun normalizedOrNull(): Vec2? {
        val l = length()
        return if (l < EPS || !l.isFinite()) null else Vec2(x / l, y / l)
    }

    /** Vector rotated -90 degrees in math orientation: (y, -x). */
    fun perpendicular(): Vec2 = Vec2(y, -x)

    /** Right-hand side of the direction of travel in screen coordinates (+y down). */
    fun rightOf(): Vec2 = Vec2(-y, x)

    fun rotate(radians: Double): Vec2 {
        val c = cos(radians); val s = sin(radians)
        return Vec2(x * c - y * s, x * s + y * c)
    }

    fun angle(): Double = atan2(y, x)
    fun isFinite(): Boolean = x.isFinite() && y.isFinite()
    fun approxEquals(o: Vec2, tol: Double = 1e-6) = abs(x - o.x) <= tol && abs(y - o.y) <= tol

    companion object {
        const val EPS = 1e-9
        val ZERO = Vec2(0.0, 0.0)
    }
}

/** Unsigned angle between two vectors in radians, in [0, PI]. Returns 0 for zero vectors. */
fun angleBetween(a: Vec2, b: Vec2): Double {
    val la = a.length(); val lb = b.length()
    if (la < Vec2.EPS || lb < Vec2.EPS) return 0.0
    val c = ((a dot b) / (la * lb)).coerceIn(-1.0, 1.0)
    return acos(c)
}

fun Double.toDegrees(): Double = this * 180.0 / Math.PI
fun Double.toRadians(): Double = this * Math.PI / 180.0

internal fun sq(v: Double) = v * v
internal fun safeSqrt(v: Double) = if (v <= 0.0) 0.0 else sqrt(v)
