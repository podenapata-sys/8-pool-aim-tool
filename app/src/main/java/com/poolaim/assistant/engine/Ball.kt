package com.poolaim.assistant.engine

import java.util.Locale

enum class BallGroup { CUE, SOLID, EIGHT, STRIPE }

data class Ball(val id: Int, val position: Vec2) {
    val isCue get() = id == CUE_ID
    val group: BallGroup get() = groupOf(id)

    companion object {
        const val CUE_ID = 0
        const val EIGHT_ID = 8
        fun groupOf(id: Int): BallGroup = when (id) {
            0 -> BallGroup.CUE
            8 -> BallGroup.EIGHT
            in 1..7 -> BallGroup.SOLID
            else -> BallGroup.STRIPE
        }
        fun label(id: Int) = if (id == CUE_ID) "Cue ball" else "Ball $id"
    }
}

/**
 * Immutable set of balls on the table. Ball ids: 0 = cue, 1-7 solids, 8 = black, 9-15 stripes.
 */
data class TableLayout(val balls: List<Ball>) {

    val cueBall: Ball? get() = balls.firstOrNull { it.isCue }
    val objectBalls: List<Ball> get() = balls.filter { !it.isCue }

    fun ball(id: Int): Ball? = balls.firstOrNull { it.id == id }
    fun contains(id: Int) = balls.any { it.id == id }
    fun others(vararg excluded: Int) = balls.filter { it.id !in excluded }

    /** Ball whose centre is within `touchRadius` of p (closest wins). */
    fun ballAt(p: Vec2, touchRadius: Double): Ball? =
        balls.filter { it.position.distanceTo(p) <= touchRadius }.minByOrNull { it.position.distanceTo(p) }

    fun withBall(ball: Ball): TableLayout = TableLayout(balls.filter { it.id != ball.id } + ball)
    fun without(id: Int): TableLayout = TableLayout(balls.filter { it.id != id })

    /** Pairs of balls that overlap (invalid geometry). */
    fun overlappingPairs(radius: Double): List<Pair<Int, Int>> {
        val out = mutableListOf<Pair<Int, Int>>()
        for (i in balls.indices) for (j in i + 1 until balls.size) {
            if (Geometry.circlesOverlap(balls[i].position, radius, balls[j].position, radius, 0.5)) {
                out += balls[i].id to balls[j].id
            }
        }
        return out
    }

    /**
     * Moves a ball while respecting the table bounds and preventing overlap. If the
     * requested position overlaps another ball, the ball is slid to the nearest touching
     * position. If no legal position is found the original layout is returned.
     */
    fun moveBall(spec: TableSpec, id: Int, requested: Vec2): TableLayout {
        val current = ball(id) ?: return this
        if (!requested.isFinite()) return this
        val r = spec.ballRadius
        var p = spec.clampToTable(requested)
        repeat(4) {
            var adjusted = false
            for (other in balls) {
                if (other.id == id) continue
                val d = p.distanceTo(other.position)
                if (d < 2 * r) {
                    val dir = (p - other.position).normalizedOrNull()
                        ?: (current.position - other.position).normalizedOrNull()
                        ?: Vec2(1.0, 0.0)
                    p = spec.clampToTable(other.position + dir * (2 * r + 0.01))
                    adjusted = true
                }
            }
            if (!adjusted) return withBall(Ball(id, p))
        }
        val stillOverlaps = balls.any { it.id != id && it.position.distanceTo(p) < 2 * r - 0.01 }
        return if (stillOverlaps) this else withBall(Ball(id, p))
    }

    /** Finds a free spot near `preferred` for a new ball (spiral search). */
    fun findFreeSpot(spec: TableSpec, preferred: Vec2): Vec2? {
        val r = spec.ballRadius
        fun free(p: Vec2) = balls.none { it.position.distanceTo(p) < 2 * r + 0.5 }
        val start = spec.clampToTable(preferred)
        if (free(start)) return start
        var radius = 2 * r
        while (radius < spec.length) {
            val steps = (radius / r).toInt().coerceAtLeast(8)
            for (k in 0 until steps) {
                val a = 2 * Math.PI * k / steps
                val p = spec.clampToTable(start + Vec2(Math.cos(a), Math.sin(a)) * radius)
                if (free(p)) return p
            }
            radius += r
        }
        return null
    }

    /** Compact text encoding "id:x:y;id:x:y" used for local storage and cloud backup. */
    fun encode(): String = balls.sortedBy { it.id }.joinToString(";") {
        String.format(Locale.US, "%d:%.2f:%.2f", it.id, it.position.x, it.position.y)
    }

    companion object {
        val EMPTY = TableLayout(emptyList())

        fun decode(text: String?): TableLayout {
            if (text.isNullOrBlank()) return EMPTY
            val balls = text.split(";").mapNotNull { part ->
                val f = part.split(":")
                if (f.size != 3) return@mapNotNull null
                val id = f[0].toIntOrNull() ?: return@mapNotNull null
                val x = f[1].toDoubleOrNull() ?: return@mapNotNull null
                val y = f[2].toDoubleOrNull() ?: return@mapNotNull null
                if (id !in 0..15 || !x.isFinite() || !y.isFinite()) null else Ball(id, Vec2(x, y))
            }.distinctBy { it.id }
            return TableLayout(balls)
        }

        /** Standard 8-ball rack on the foot spot with the cue ball behind the head string. */
        fun standardRack(spec: TableSpec): TableLayout {
            val r = spec.ballRadius + 0.3
            val rowDy = r * Math.sqrt(3.0)
            // Row-by-row ids: 8 ball in the centre of row 3, a solid and a stripe in back corners.
            val order = listOf(
                listOf(1),
                listOf(9, 2),
                listOf(10, 8, 3),
                listOf(11, 4, 12, 5),
                listOf(6, 13, 14, 7, 15),
            )
            val apex = spec.footSpot
            val balls = mutableListOf<Ball>()
            order.forEachIndexed { row, ids ->
                ids.forEachIndexed { k, id ->
                    val x = apex.x + (k - (ids.size - 1) / 2.0) * 2 * r
                    val y = apex.y - row * rowDy
                    balls += Ball(id, Vec2(x, y))
                }
            }
            balls += Ball(Ball.CUE_ID, spec.headSpot)
            return TableLayout(balls)
        }

        /** A simple open layout used as the default practice table. */
        fun practiceDefault(spec: TableSpec): TableLayout = TableLayout(
            listOf(
                Ball(Ball.CUE_ID, spec.fromFraction(0.5, 0.72)),
                Ball(1, spec.fromFraction(0.32, 0.30)),
                Ball(3, spec.fromFraction(0.70, 0.45)),
                Ball(9, spec.fromFraction(0.55, 0.15)),
                Ball(8, spec.fromFraction(0.22, 0.58)),
            ),
        )
    }
}
