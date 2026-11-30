package com.poolaim.assistant.engine

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class ShotIssue(val message: String) {
    INVALID_COORDINATES("A ball is off the table or has an invalid position."),
    BALLS_OVERLAPPING("Two balls overlap. Move them apart."),
    MISSING_BALL("Select a cue ball and an object ball."),
    CUT_TOO_THIN("The cut is 90° or more – the cue ball cannot reach the required contact point."),
    CUE_PATH_BLOCKED("Another ball is in the cue ball's path to the ghost ball."),
    OBJECT_PATH_BLOCKED("Another ball blocks the object ball's path to the pocket."),
    GHOST_OFF_TABLE("The ghost-ball position is inside the cushion – the shot is not physically available."),
    POCKET_ANGLE_TOO_STEEP("The approach angle into this side pocket is too steep; the ball will hit the jaw."),
}

/**
 * Pure geometric description of a cut shot (ghost-ball method). Everything here is
 * exact geometry – no physics estimates.
 */
data class ShotGeometry(
    val cue: Vec2,
    val objectBall: Vec2,
    val objectBallId: Int,
    val pocket: Pocket,
    /** Where the cue-ball centre must be at the moment of contact. */
    val ghostBall: Vec2,
    /** Point on the object ball's surface that must be struck. */
    val contactPoint: Vec2,
    /** Unit vector of cue-ball travel (cue -> ghost). */
    val aimDirection: Vec2,
    /** Unit vector of object-ball travel (object -> pocket). */
    val objectDirection: Vec2,
    /** Cut angle in degrees: angle between cue travel and object-ball travel. */
    val cutAngleDeg: Double,
    val cueTravel: Double,
    val objectTravel: Double,
    /** Stun-shot cue-ball departure direction along the tangent line (unit). Zero for a straight shot. */
    val tangentDirection: Vec2,
    /** Angle between the object ball path and the pocket axis (0 = dead centre of the pocket). */
    val pocketApproachDeg: Double,
    val cueBlockers: List<Int>,
    val objectBlockers: List<Int>,
    val issues: List<ShotIssue>,
) {
    val isPossible: Boolean get() = issues.isEmpty()

    /** Fraction of the object ball covered by the cue ball as seen by the shooter (1 = full ball). */
    val ballFullness: Double get() = (1.0 - sin(cutAngleDeg.toRadians())).coerceIn(0.0, 1.0)

    /** Perpendicular offset between the cue line and the object-ball centre (mm). */
    val aimOffsetMm: Double get() = 2 * BALL_R * sin(cutAngleDeg.toRadians())

    companion object { private const val BALL_R = TableSpec.BALL_DIAMETER / 2 }
}

/** Result of shooting the cue ball in an arbitrary (manual) direction. */
data class AimTrace(
    val direction: Vec2,
    val hitBallId: Int?,
    /** Cue-ball centre at first contact (with a ball) or at the first cushion. */
    val cueContact: Vec2,
    /** Object-ball direction after an ideal collision (unit), null if no ball hit. */
    val objectDirection: Vec2?,
    val cutAngleDeg: Double?,
    /** Where the object ball path would meet a cushion line / pocket line. */
    val objectPathEnd: Vec2?,
    /** Pocket the object ball path leads into (ideal, no throw), if any. */
    val pottedInto: PocketId?,
)

object AimEngine {

    /** Maximum approach angle (from the pocket axis) that a side pocket accepts. */
    const val SIDE_POCKET_MAX_APPROACH_DEG = 65.0

    fun ghostBallPosition(objectBall: Vec2, target: Vec2, radius: Double): Vec2? {
        val dir = (target - objectBall).normalizedOrNull() ?: return null
        return objectBall - dir * (2 * radius)
    }

    /** Cut angle (degrees) for a cue ball travelling along `cueDir` that sends the object ball along `objDir`. */
    fun cutAngle(cueDir: Vec2, objDir: Vec2): Double = angleBetween(cueDir, objDir).toDegrees()

    fun analyze(spec: TableSpec, layout: TableLayout, objectBallId: Int, pocketId: PocketId): ShotGeometry? {
        val cueBall = layout.cueBall ?: return null
        val obj = layout.ball(objectBallId) ?: return null
        if (obj.isCue) return null
        return analyze(spec, cueBall.position, obj.position, objectBallId, spec.pocket(pocketId), layout.balls)
    }

    fun analyze(
        spec: TableSpec,
        cue: Vec2,
        objectBall: Vec2,
        objectBallId: Int,
        pocket: Pocket,
        allBalls: List<Ball>,
    ): ShotGeometry? {
        val r = spec.ballRadius
        val issues = mutableListOf<ShotIssue>()
        if (!spec.isValidCoordinate(cue) || !spec.isValidCoordinate(objectBall)) issues += ShotIssue.INVALID_COORDINATES
        if (cue.distanceTo(objectBall) < 2 * r - 0.5) issues += ShotIssue.BALLS_OVERLAPPING

        val objDir = (pocket.aimPoint - objectBall).normalizedOrNull() ?: return null
        val ghost = objectBall - objDir * (2 * r)
        val toGhost = ghost - cue
        val aimDir = toGhost.normalizedOrNull() ?: objDir // cue already at ghost position: straight shot
        val cut = cutAngle(aimDir, objDir)
        if (cut >= 89.5) issues += ShotIssue.CUT_TOO_THIN

        // Ghost ball must fit on the table (cannot sit inside a cushion).
        if (ghost.x < spec.minX - 0.5 || ghost.x > spec.maxX + 0.5 || ghost.y < spec.minY - 0.5 || ghost.y > spec.maxY + 0.5) {
            issues += ShotIssue.GHOST_OFF_TABLE
        }

        val cueBlockers = allBalls.filter {
            it.id != objectBallId && !it.isCue && it.position.distanceTo(cue) > 0.5 &&
                Geometry.pathBlockedBy(cue, ghost, it.position, 2 * r)
        }.map { it.id }
        val objectBlockers = allBalls.filter {
            it.id != objectBallId && !it.isCue && Geometry.pathBlockedBy(objectBall, pocket.aimPoint, it.position, 2 * r)
        }.map { it.id }
        if (cueBlockers.isNotEmpty()) issues += ShotIssue.CUE_PATH_BLOCKED
        if (objectBlockers.isNotEmpty()) issues += ShotIssue.OBJECT_PATH_BLOCKED

        val approach = angleBetween(-objDir, pocket.opening).toDegrees()
        if (!pocket.id.isCorner && approach > SIDE_POCKET_MAX_APPROACH_DEG) issues += ShotIssue.POCKET_ANGLE_TOO_STEEP

        // Stun cue ball leaves along the tangent line, perpendicular to the object path,
        // on the side the cue ball was travelling toward.
        val tangent = if (cut < 0.05) Vec2.ZERO else {
            val perp = Vec2(-objDir.y, objDir.x)
            if ((perp dot aimDir) >= 0) perp else -perp
        }

        return ShotGeometry(
            cue = cue,
            objectBall = objectBall,
            objectBallId = objectBallId,
            pocket = pocket,
            ghostBall = ghost,
            contactPoint = objectBall - objDir * r,
            aimDirection = aimDir,
            objectDirection = objDir,
            cutAngleDeg = cut,
            cueTravel = toGhost.length(),
            objectTravel = objectBall.distanceTo(pocket.aimPoint),
            tangentDirection = tangent,
            pocketApproachDeg = approach,
            cueBlockers = cueBlockers,
            objectBlockers = objectBlockers,
            issues = issues.distinct(),
        )
    }

    /**
     * Traces a manual aim: casts the cue ball along `direction` and reports the first ball it
     * strikes (ray vs circle of radius 2R) and where an ideally struck object ball would go.
     */
    fun traceAim(spec: TableSpec, layout: TableLayout, direction: Vec2): AimTrace? {
        val cue = layout.cueBall ?: return null
        val dir = direction.normalizedOrNull() ?: return null
        val r = spec.ballRadius
        var bestT = Double.MAX_VALUE
        var hit: Ball? = null
        for (b in layout.objectBalls) {
            val t = Geometry.rayCircleIntersection(cue.position, dir, b.position, 2 * r) ?: continue
            if (t < bestT) { bestT = t; hit = b }
        }
        val railT = distanceToCushionLine(spec, cue.position, dir)
        if (hit == null || bestT > railT) {
            return AimTrace(dir, null, cue.position + dir * railT, null, null, null, null)
        }
        val contact = cue.position + dir * bestT
        val objDir = (hit.position - contact).normalized()
        val cut = cutAngle(dir, objDir)
        val endT = distanceToCushionLine(spec, hit.position, objDir)
        val end = hit.position + objDir * endT
        // Ideal potting check: object path reaches a pocket opening without other balls in the way.
        val blocked = layout.balls.any {
            it.id != hit.id && !it.isCue && Geometry.pathBlockedBy(hit.position, end, it.position, 2 * r)
        }
        val pocketHit = if (blocked) null else pocketAtCushionPoint(spec, end, objDir)
        return AimTrace(dir, hit.id, contact, objDir, cut, end, pocketHit)
    }

    /** Distance along a ray until the ball centre reaches a cushion contact line. */
    fun distanceToCushionLine(spec: TableSpec, origin: Vec2, dir: Vec2): Double {
        var t = Double.MAX_VALUE
        if (dir.x > 1e-12) t = minOf(t, (spec.maxX - origin.x) / dir.x)
        if (dir.x < -1e-12) t = minOf(t, (spec.minX - origin.x) / dir.x)
        if (dir.y > 1e-12) t = minOf(t, (spec.maxY - origin.y) / dir.y)
        if (dir.y < -1e-12) t = minOf(t, (spec.minY - origin.y) / dir.y)
        return if (t == Double.MAX_VALUE) 0.0 else t.coerceAtLeast(0.0)
    }

    /** If a ball centre reaches the cushion line at `p` inside a pocket opening, return that pocket. */
    fun pocketAtCushionPoint(spec: TableSpec, p: Vec2, travel: Vec2): PocketId? {
        val tol = 1.0
        val rail = when {
            abs(p.x - spec.minX) < tol -> Rail.LEFT
            abs(p.x - spec.maxX) < tol -> Rail.RIGHT
            abs(p.y - spec.minY) < tol -> Rail.TOP
            abs(p.y - spec.maxY) < tol -> Rail.BOTTOM
            else -> return null
        }
        val along = if (rail == Rail.LEFT || rail == Rail.RIGHT) p.y else p.x
        if (spec.isCushionAt(rail, along)) return null
        val pocket = spec.nearestPocket(p)
        if (!pocket.id.isCorner) {
            val approach = angleBetween(travel, -pocket.opening).toDegrees()
            if (approach > SIDE_POCKET_MAX_APPROACH_DEG) return null
        }
        return pocket.id
    }

    /** Point on a direction from origin at a fixed length – used for drawing guide lines. */
    fun guideEnd(origin: Vec2, dir: Vec2, length: Double) = origin + dir.normalized() * length

    /** Rotates a direction by degrees (used by fine aim adjustment). */
    fun rotateDeg(dir: Vec2, deg: Double): Vec2 {
        val a = deg.toRadians()
        return Vec2(dir.x * cos(a) - dir.y * sin(a), dir.x * sin(a) + dir.y * cos(a))
    }
}
