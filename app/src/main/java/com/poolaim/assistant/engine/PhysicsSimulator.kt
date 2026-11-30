package com.poolaim.assistant.engine

import kotlin.math.abs
import kotlin.math.sign

/**
 * Cue tip offset as a fraction of the maximum safe offset (half a ball radius).
 * side: -1 = full left English, +1 = full right English.
 * vertical: -1 = maximum draw (backspin), +1 = maximum follow (top spin), 0 = centre.
 */
data class Spin(val side: Double = 0.0, val vertical: Double = 0.0) {
    fun clamped() = Spin(side.coerceIn(-1.0, 1.0), vertical.coerceIn(-1.0, 1.0))
    val label: String get() {
        val v = when {
            vertical > 0.65 -> "Top spin"
            vertical > 0.15 -> "Follow"
            vertical < -0.65 -> "Backspin"
            vertical < -0.15 -> "Draw"
            else -> "Centre"
        }
        val s = when {
            side > 0.15 -> " + right English"
            side < -0.15 -> " + left English"
            else -> ""
        }
        return v + s
    }
    companion object {
        val CENTER = Spin()
        val FOLLOW = Spin(0.0, 0.5)
        val TOP = Spin(0.0, 1.0)
        val DRAW = Spin(0.0, -0.6)
        val BACK = Spin(0.0, -1.0)
        val LEFT = Spin(-0.8, 0.0)
        val RIGHT = Spin(0.8, 0.0)
    }
}

data class ShotParams(val direction: Vec2, val speed: Double, val spin: Spin = Spin.CENTER)

/**
 * Maps a 0..1 power slider to cue-ball speed (mm/s). The curve is quadratic so that the
 * lower half of the slider covers the 0.3–2 m/s range where most positional shots live,
 * while full power reaches a break-like 7 m/s.
 */
object PowerScale {
    const val MIN_SPEED = 300.0
    const val MAX_SPEED = 7000.0
    fun speedFor(power: Double): Double {
        val p = power.coerceIn(0.0, 1.0)
        return MIN_SPEED + p * p * (MAX_SPEED - MIN_SPEED)
    }
    fun powerFor(speed: Double): Double =
        kotlin.math.sqrt(((speed - MIN_SPEED) / (MAX_SPEED - MIN_SPEED)).coerceIn(0.0, 1.0))
}

/**
 * Simplified, documented physical constants. These are typical published values for
 * cloth/ball friction; they are NOT calibrated to any particular table or game.
 */
data class PhysicsConfig(
    val gravity: Double = 9810.0,          // mm/s²
    val slidingFriction: Double = 0.2,     // ball–cloth while slipping
    val rollingFriction: Double = 0.012,   // ball–cloth while rolling
    val sideSpinDecay: Double = 12.0,      // rad/s² decay of English
    val ballRestitution: Double = 0.95,
    val cushionRestitution: Double = 0.75,
    val englishCushionFactor: Double = 0.35,
    val dt: Double = 0.001,                // s
    val maxTime: Double = 12.0,            // s
    val frameDt: Double = 1.0 / 60.0,      // sampling for drawing/animation
)

enum class SimEventType { BALL_COLLISION, CUSHION, POCKETED, STOPPED }

data class SimEvent(val type: SimEventType, val time: Double, val ballId: Int, val position: Vec2, val otherId: Int? = null, val pocket: PocketId? = null)

data class SimResult(
    /** Per-ball path sampled every frameDt; null entries after the ball is pocketed. */
    val frames: List<Map<Int, Vec2>>,
    val frameDt: Double,
    /** Simplified polyline of each ball's centre path (only balls that moved). */
    val paths: Map<Int, List<Vec2>>,
    val finalLayout: TableLayout,
    val pocketed: Map<Int, PocketId>,
    val events: List<SimEvent>,
    val firstBallHitByCue: Int?,
    val cueCushionsBeforeStop: Int,
    val duration: Double,
) {
    val cueScratched get() = pocketed.containsKey(Ball.CUE_ID)
    val cueFinal: Vec2? get() = finalLayout.cueBall?.position
    fun cueCollisionPoint(): Vec2? =
        events.firstOrNull { it.type == SimEventType.BALL_COLLISION && it.ballId == Ball.CUE_ID }?.position
}

/**
 * Deterministic time-step simulator (no randomness).
 *
 * Model per ball: position p, velocity v, and "spin surface velocity" w = R·ω (the horizontal
 * spin expressed as the speed the ball would roll at). The ball is rolling when v == w.
 *  - Sliding (|v − w| > 0): kinetic friction μs·g acts against the slip u = v − w:
 *        dv/dt = −μs·g·û,   dw/dt = +(5/2)·μs·g·û     (solid sphere, I = 2/5 mR²)
 *    When slip vanishes the ball rolls at (5v + 2w)/7.
 *  - Rolling: speed decreases by μr·g.
 *  - Ball–ball: equal masses, frictionless impulse along the line of centres with restitution e.
 *    Spin is unaffected, which is what produces follow/draw curves after contact.
 *  - Cushion: normal velocity reversed and scaled by e_c; side spin (English) adds a tangential
 *    component; the ball then rolls. This is an estimate – real cushions also depend on height,
 *    speed and cloth.
 *  - Pockets: a ball crossing a cushion line inside a pocket opening falls in.
 *
 * Squirt, swerve, throw and jump are not modelled; results are labelled as estimates in the UI.
 */
class PhysicsSimulator(private val spec: TableSpec, private val config: PhysicsConfig = PhysicsConfig()) {

    private class BallState(
        val id: Int,
        var p: Vec2,
        var v: Vec2 = Vec2.ZERO,
        var w: Vec2 = Vec2.ZERO,
        var wz: Double = 0.0,
        var moving: Boolean = false,
        var pocketed: PocketId? = null,
        var inGap: Boolean = false,
        val path: MutableList<Vec2> = mutableListOf(),
    )

    fun simulate(layout: TableLayout, shot: ShotParams, cueId: Int = Ball.CUE_ID): SimResult {
        val r = spec.ballRadius
        val g = config.gravity
        val states = layout.balls.map { BallState(it.id, it.position) }
        val cue = states.firstOrNull { it.id == cueId }
        val events = mutableListOf<SimEvent>()
        val frames = mutableListOf<Map<Int, Vec2>>()
        var firstHit: Int? = null
        var cueCushions = 0

        if (cue != null) {
            val dir = shot.direction.normalizedOrNull()
            if (dir != null && shot.speed > 0 && shot.speed.isFinite()) {
                val spin = shot.spin.clamped()
                // Tip offset b = vertical * R/2. Cue impulse gives Rω/v = 5b/(2R) = 1.25*vertical.
                cue.v = dir * shot.speed
                cue.w = dir * (shot.speed * 1.25 * spin.vertical)
                cue.wz = 1.25 * spin.side * shot.speed / r // rad/s (sign: + = right English)
                cue.moving = true
                cue.path += cue.p
            }
        }

        val dt = config.dt
        var t = 0.0
        var nextFrame = 0.0
        val slipEps = 2.0 // mm/s
        val stopSpeed = 3.0 // mm/s

        fun snapshot() {
            frames += states.filter { it.pocketed == null }.associate { it.id to it.p }
        }
        snapshot(); nextFrame += config.frameDt

        while (t < config.maxTime && states.any { it.moving }) {
            for (b in states) {
                if (!b.moving) continue
                val u = b.v - b.w
                val slip = u.length()
                if (slip > slipEps) {
                    val uHat = u / slip
                    val dvMag = config.slidingFriction * g * dt
                    // Slip shrinks at 3.5·μs·g; finish sliding exactly if we would overshoot.
                    if (slip <= 3.5 * dvMag) {
                        val roll = (b.v * 5.0 + b.w * 2.0) / 7.0
                        b.v = roll; b.w = roll
                    } else {
                        b.v = b.v - uHat * dvMag
                        b.w = b.w + uHat * (2.5 * dvMag)
                    }
                } else {
                    val speed = b.v.length()
                    val ns = speed - config.rollingFriction * g * dt
                    if (ns <= stopSpeed) {
                        b.v = Vec2.ZERO; b.w = Vec2.ZERO; b.moving = false
                        events += SimEvent(SimEventType.STOPPED, t, b.id, b.p)
                    } else {
                        b.v = b.v * (ns / speed); b.w = b.v
                    }
                }
                if (b.wz != 0.0) {
                    val d = config.sideSpinDecay * dt
                    b.wz = if (abs(b.wz) <= d) 0.0 else b.wz - d * sign(b.wz)
                }
                b.p = b.p + b.v * dt
            }

            // Cushions and pockets
            for (b in states) {
                if (!b.moving || b.pocketed != null) continue
                val hitRail = cushionCheck(b)
                if (hitRail == RailResult.POCKETED) {
                    val pocket = spec.nearestPocket(b.p).id
                    b.pocketed = pocket; b.moving = false; b.v = Vec2.ZERO; b.w = Vec2.ZERO
                    b.path += b.p
                    events += SimEvent(SimEventType.POCKETED, t, b.id, b.p, pocket = pocket)
                } else if (hitRail == RailResult.BOUNCED) {
                    events += SimEvent(SimEventType.CUSHION, t, b.id, b.p)
                    b.path += b.p
                    if (b.id == cueId) cueCushions++
                }
            }

            // Ball–ball collisions (only pairs involving a moving ball)
            for (i in states.indices) {
                val a = states[i]
                if (a.pocketed != null) continue
                for (j in i + 1 until states.size) {
                    val c = states[j]
                    if (c.pocketed != null || (!a.moving && !c.moving)) continue
                    val delta = c.p - a.p
                    val dist = delta.length()
                    if (dist >= 2 * r || dist < 1e-9) continue
                    val n = delta / dist
                    val rel = (a.v - c.v) dot n
                    if (rel <= 0) continue
                    val j2 = rel * (1 + config.ballRestitution) / 2
                    a.v = a.v - n * j2
                    c.v = c.v + n * j2
                    // Separate overlapping balls symmetrically.
                    val push = (2 * r - dist) / 2
                    a.p = a.p - n * push; c.p = c.p + n * push
                    a.moving = true; c.moving = true
                    a.path += a.p; c.path += c.p
                    events += SimEvent(SimEventType.BALL_COLLISION, t, a.id, a.p, c.id)
                    events += SimEvent(SimEventType.BALL_COLLISION, t, c.id, c.p, a.id)
                    if (firstHit == null) {
                        if (a.id == cueId) firstHit = c.id else if (c.id == cueId) firstHit = a.id
                    }
                }
            }

            t += dt
            if (t >= nextFrame) {
                snapshot(); nextFrame += config.frameDt
                // Keep the drawn path light: one point per frame.
                for (b in states) if (b.moving) b.path += b.p
            }
        }
        for (b in states) if (b.path.isNotEmpty() && b.pocketed == null) b.path += b.p
        snapshot()

        val final = TableLayout(states.filter { it.pocketed == null }.map { Ball(it.id, it.p) })
        return SimResult(
            frames = frames,
            frameDt = config.frameDt,
            paths = states.filter { it.path.size >= 2 }.associate { it.id to it.path.toList() },
            finalLayout = final,
            pocketed = states.filter { it.pocketed != null }.associate { it.id to it.pocketed!! },
            events = events,
            firstBallHitByCue = firstHit,
            cueCushionsBeforeStop = cueCushions,
            duration = t,
        )
    }

    private enum class RailResult { NONE, BOUNCED, POCKETED }

    private fun cushionCheck(b: BallState): RailResult {
        val p = b.p
        if (p.x >= spec.minX && p.x <= spec.maxX && p.y >= spec.minY && p.y <= spec.maxY) {
            b.inGap = false
            return RailResult.NONE
        }
        var result = RailResult.NONE
        val checks = listOf(
            Triple(Rail.LEFT, p.x < spec.minX, p.y),
            Triple(Rail.RIGHT, p.x > spec.maxX, p.y),
            Triple(Rail.TOP, p.y < spec.minY, p.x),
            Triple(Rail.BOTTOM, p.y > spec.maxY, p.x),
        )
        for ((rail, beyond, along) in checks) {
            if (!beyond) continue
            val cushion = spec.isCushionAt(rail, along) && !b.inGap
            val sidePocketTooSteep = !cushion && !rail.isEnd() && kotlin.math.abs(along - spec.length / 2) < spec.sideHalfGap + 1 &&
                angleBetween(b.v, -spec.railNormal(rail)).toDegrees() > AimEngine.SIDE_POCKET_MAX_APPROACH_DEG && !b.inGap
            if (cushion || sidePocketTooSteep) {
                bounce(b, rail)
                result = RailResult.BOUNCED
            } else {
                b.inGap = true
                // The ball falls once its centre passes the cushion nose line.
                val line = when (rail) { Rail.LEFT -> 0.0; Rail.RIGHT -> spec.width; Rail.TOP -> 0.0; Rail.BOTTOM -> spec.length }
                val past = when (rail) { Rail.LEFT -> p.x <= line + 4; Rail.RIGHT -> p.x >= line - 4; Rail.TOP -> p.y <= line + 4; Rail.BOTTOM -> p.y >= line - 4 }
                if (past) return RailResult.POCKETED
            }
        }
        return result
    }

    private fun Rail.isEnd() = this == Rail.TOP || this == Rail.BOTTOM

    private fun bounce(b: BallState, rail: Rail) {
        val n = spec.railNormal(rail)
        val vn = b.v dot n
        if (vn < 0) {
            val incoming = b.v
            val tangent = Vec2(-n.y, n.x)
            var vt = b.v dot tangent
            val newVn = -vn * config.cushionRestitution
            // English: right English pushes the rebound toward the shooter's right of travel.
            if (b.wz != 0.0) {
                val right = incoming.normalized().rightOf()
                val englishSpeed = config.englishCushionFactor * b.wz * spec.ballRadius
                vt += englishSpeed.coerceIn(-abs(vn), abs(vn)) * (right dot tangent).sign
                b.wz *= 0.5
            }
            b.v = n * newVn + tangent * vt
            b.w = b.v
        }
        b.p = when (rail) {
            Rail.LEFT -> Vec2(spec.minX, b.p.y)
            Rail.RIGHT -> Vec2(spec.maxX, b.p.y)
            Rail.TOP -> Vec2(b.p.x, spec.minY)
            Rail.BOTTOM -> Vec2(b.p.x, spec.maxY)
        }
    }

    companion object {
        /**
         * Vertical spin (−1..0) that makes the cue ball arrive at `distance` with zero spin,
         * i.e. a stop shot for a straight-in ball. Solved by bisection on the sliding equations.
         * Returns null if even maximum draw cannot hold spin that far at this speed (ball will roll).
         */
        fun stopShotVertical(distance: Double, speed: Double, config: PhysicsConfig = PhysicsConfig()): Double? {
            if (distance <= 0 || speed <= 0) return 0.0
            val mu = config.slidingFriction * config.gravity
            // With w0 = -c·v0 (c = 1.25·|vertical|), w reaches 0 after t0 = c·v0 / (2.5·μg),
            // provided the ball is still sliding. Distance covered: v0·t0 − ½·μg·t0².
            fun distanceToZeroSpin(vertical: Double): Double {
                val c = 1.25 * -vertical
                val t0 = c * speed / (2.5 * mu)
                val tStop = speed / mu
                val tt = minOf(t0, tStop)
                return speed * tt - 0.5 * mu * tt * tt
            }
            if (distanceToZeroSpin(-1.0) < distance) return null
            var lo = -1.0; var hi = 0.0
            repeat(40) {
                val mid = (lo + hi) / 2
                if (distanceToZeroSpin(mid) > distance) lo = mid else hi = mid
            }
            return (lo + hi) / 2
        }
    }
}
