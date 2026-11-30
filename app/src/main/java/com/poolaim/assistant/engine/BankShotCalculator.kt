package com.poolaim.assistant.engine

/**
 * Bank / kick routes using the mirror (image) method.
 *
 * For an ideal cushion (angle in = angle out, no speed or spin effects), a ball path that
 * reflects off rails r1..rn and ends at target P is a straight line to the image of P
 * reflected across rn, then r(n-1), ... r1. Rail lines are the lines a ball *centre*
 * touches (cushion nose offset by one ball radius).
 *
 * Real cushions are not ideal: speed, spin, cushion height and cloth shorten or lengthen
 * the rebound. Routes are therefore labelled "ideal reflection" in the UI.
 */
data class BankRoute(
    val rails: List<Rail>,
    /** start, cushion contacts..., target */
    val points: List<Vec2>,
    val cushionContacts: List<Vec2>,
    /** Angle of incidence (= reflection, ideal) at each cushion, degrees from the rail normal. */
    val reflectionAnglesDeg: List<Double>,
    val totalLength: Double,
    val blockedBy: List<Int>,
) {
    val isClear get() = blockedBy.isEmpty()
    val cushions get() = rails.size
    val firstDirection: Vec2 get() = (points[1] - points[0]).normalized()
    val description: String get() = rails.joinToString(" → ") { it.label } + " rail"
}

object BankShotCalculator {

    /** All rail sequences of length n without the same rail twice in a row. */
    fun railSequences(n: Int): List<List<Rail>> {
        if (n <= 0) return listOf(emptyList())
        val out = mutableListOf<List<Rail>>()
        for (prev in railSequences(n - 1)) for (r in Rail.values()) {
            if (prev.isNotEmpty() && prev.last() == r) continue
            out += prev + r
        }
        return out
    }

    fun mirror(spec: TableSpec, p: Vec2, rail: Rail): Vec2 = when (rail) {
        Rail.LEFT, Rail.RIGHT -> Geometry.mirrorX(p, spec.railLine(rail))
        Rail.TOP, Rail.BOTTOM -> Geometry.mirrorY(p, spec.railLine(rail))
    }

    /**
     * Computes the route for a specific rail sequence, or null if the geometry is invalid
     * (cushion contact lands in a pocket opening, off the rail, or behind the ball).
     */
    fun route(
        spec: TableSpec,
        start: Vec2,
        target: Vec2,
        rails: List<Rail>,
        obstacles: List<Ball> = emptyList(),
        clearance: Double = 2 * spec.ballRadius,
    ): BankRoute? {
        if (rails.isEmpty() || !start.isFinite() || !target.isFinite()) return null
        // images[k] = target mirrored across rails[n-1], ..., rails[k]
        val n = rails.size
        val images = arrayOfNulls<Vec2>(n + 1)
        images[n] = target
        for (k in n - 1 downTo 0) images[k] = mirror(spec, images[k + 1]!!, rails[k])

        val points = mutableListOf(start)
        val contacts = mutableListOf<Vec2>()
        val angles = mutableListOf<Double>()
        var current = start
        for (k in 0 until n) {
            val rail = rails[k]
            val aimAt = images[k]!!
            val dir = aimAt - current
            val line = spec.railLine(rail)
            val t = when (rail) {
                Rail.LEFT, Rail.RIGHT -> if (kotlin.math.abs(dir.x) < 1e-9) return null else (line - current.x) / dir.x
                Rail.TOP, Rail.BOTTOM -> if (kotlin.math.abs(dir.y) < 1e-9) return null else (line - current.y) / dir.y
            }
            if (t <= 1e-6 || t > 1.0 + 1e-9) return null
            val c = current + dir * t
            // Contact must be on real cushion (not in a pocket opening) and inside the table.
            val along = if (rail == Rail.LEFT || rail == Rail.RIGHT) c.y else c.x
            if (!spec.isCushionAt(rail, along)) return null
            if (c.x < spec.minX - 0.5 || c.x > spec.maxX + 0.5 || c.y < spec.minY - 0.5 || c.y > spec.maxY + 0.5) return null
            // Segment must not cross another rail line before reaching this one.
            if (!segmentInside(spec, current, c)) return null
            angles += angleBetween(-(dir.normalized()), spec.railNormal(rail)).toDegrees()
            contacts += c
            points += c
            current = c
        }
        if (!segmentInside(spec, current, target, allowTargetOutside = true)) return null
        points += target

        var length = 0.0
        for (i in 0 until points.size - 1) length += points[i].distanceTo(points[i + 1])
        val blocked = obstacles.filter { ob ->
            (0 until points.size - 1).any { i -> Geometry.pathBlockedBy(points[i], points[i + 1], ob.position, clearance) }
        }.map { it.id }
        return BankRoute(rails, points, contacts, angles, length, blocked)
    }

    private fun segmentInside(spec: TableSpec, a: Vec2, b: Vec2, allowTargetOutside: Boolean = false): Boolean {
        val tol = 0.6
        fun inside(p: Vec2) = p.x >= spec.minX - tol && p.x <= spec.maxX + tol && p.y >= spec.minY - tol && p.y <= spec.maxY + tol
        if (!inside(a)) return false
        if (allowTargetOutside) {
            // Final leg goes to a pocket point beyond the cushion line; check the midpoint only.
            return inside((a + b) / 2.0) || inside(a + (b - a) * 0.25)
        }
        return inside(b)
    }

    /**
     * Object-ball bank: object ball to pocket via `cushions` rails. Obstacles exclude the
     * object ball and the cue ball (the cue ball is behind the object ball).
     */
    fun objectBallBanks(spec: TableSpec, layout: TableLayout, objectBallId: Int, pocketId: PocketId, cushions: Int): List<BankRoute> {
        val obj = layout.ball(objectBallId) ?: return emptyList()
        val target = spec.pocket(pocketId).aimPoint
        val obstacles = layout.balls.filter { it.id != objectBallId && !it.isCue }
        return railSequences(cushions).mapNotNull { route(spec, obj.position, target, it, obstacles) }
            .sortedWith(compareBy({ !it.isClear }, { it.totalLength }))
    }

    /** Kick shot: cue ball via `cushions` rails to the ghost position that pots the object ball. */
    fun kickRoutes(spec: TableSpec, layout: TableLayout, objectBallId: Int, pocketId: PocketId, cushions: Int): List<BankRoute> {
        val cue = layout.cueBall ?: return emptyList()
        val obj = layout.ball(objectBallId) ?: return emptyList()
        val ghost = AimEngine.ghostBallPosition(obj.position, spec.pocket(pocketId).aimPoint, spec.ballRadius) ?: return emptyList()
        if (!spec.isValidCoordinate(ghost)) return emptyList()
        val obstacles = layout.balls.filter { !it.isCue && it.id != objectBallId }
        return railSequences(cushions).mapNotNull { route(spec, cue.position, ghost, it, obstacles) }
            .sortedWith(compareBy({ !it.isClear }, { it.totalLength }))
    }
}
