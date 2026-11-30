package com.poolaim.assistant.engine

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

data class ScoreComponent(val name: String, val value: Double, val weight: Double, val explanation: String) {
    val points: Double get() = value * weight
}

/**
 * Position quality (0..100) of a cue-ball location for shooting at `nextBallId`. This is a
 * heuristic estimate built from transparent components; it is not a guarantee.
 */
data class PositionScore(
    val total: Int,
    val components: List<ScoreComponent>,
    val bestShot: ShotGeometry?,
    val bestDifficulty: DifficultyResult?,
    val clearPockets: Int,
) {
    val rating: String get() = when {
        total >= 75 -> "Excellent"
        total >= 55 -> "Good"
        total >= 35 -> "Playable"
        total > 0 -> "Poor"
        else -> "No shot"
    }
}

object PositionPlay {
    const val W_MAKE = 35.0
    const val W_DISTANCE = 20.0
    const val W_ANGLE = 15.0
    const val W_POCKETS = 15.0
    const val W_CUSHION = 15.0

    /** Best (easiest) makeable shot on `ballId` from cue position `cue` across all pockets. */
    fun bestShot(spec: TableSpec, layout: TableLayout, cue: Vec2, ballId: Int): Pair<ShotGeometry, DifficultyResult>? {
        val ball = layout.ball(ballId) ?: return null
        val others = layout.balls.filter { !it.isCue }
        return spec.pockets.mapNotNull { pocket ->
            val g = AimEngine.analyze(spec, cue, ball.position, ballId, pocket, others) ?: return@mapNotNull null
            if (!g.isPossible) null else g to Difficulty.evaluate(g, spec.ballRadius)
        }.maxByOrNull { it.second.aimToleranceDeg }
    }

    fun score(spec: TableSpec, layout: TableLayout, cue: Vec2, nextBallId: Int): PositionScore {
        val ball = layout.ball(nextBallId)
        if (ball == null || !spec.isValidCoordinate(cue) || cue.distanceTo(ball.position) < 2 * spec.ballRadius - 0.5) {
            return PositionScore(0, emptyList(), null, null, 0)
        }
        val others = layout.balls.filter { !it.isCue }
        val shots = spec.pockets.mapNotNull { pocket ->
            AimEngine.analyze(spec, cue, ball.position, nextBallId, pocket, others)
        }.filter { it.isPossible }
        val evaluated = shots.map { it to Difficulty.evaluate(it, spec.ballRadius) }
        val best = evaluated.maxByOrNull { it.second.aimToleranceDeg }
        val clearPockets = evaluated.count { it.second.level != DifficultyLevel.IMPOSSIBLE && it.first.cutAngleDeg < 70 }

        val make = best?.let { (it.second.aimToleranceDeg / 0.6).coerceIn(0.0, 1.0) } ?: 0.0
        val dist = cue.distanceTo(ball.position)
        val distValue = when {
            dist < 120 -> 0.35
            dist < 250 -> 0.35 + 0.65 * (dist - 120) / 130
            dist <= 750 -> 1.0
            else -> (1.0 - (dist - 750) / 1500).coerceIn(0.1, 1.0)
        }
        val cut = best?.first?.cutAngleDeg ?: 90.0
        // Slight angle (10-30°) is ideal for moving the cue ball; straight-in and thin cuts score lower.
        val angleValue = when {
            cut < 5 -> 0.75
            cut <= 35 -> 1.0
            else -> cos(((cut - 35) / 55 * 90).toRadians()).coerceIn(0.0, 1.0)
        }
        val pocketValue = (clearPockets / 2.0).coerceAtMost(1.0)
        val cushionDist = spec.distanceToCushion(cue)
        val cushionValue = (cushionDist / (2 * spec.ballDiameter)).coerceIn(0.0, 1.0).let { 0.3 + 0.7 * it }

        val comps = listOf(
            ScoreComponent("Makeability", make, W_MAKE,
                best?.let { "Best pocket: ${it.first.pocket.id.label}, aim tolerance ±${Difficulty.fmt2(it.second.aimToleranceDeg)}°" } ?: "No clear pocket from here"),
            ScoreComponent("Distance", distValue, W_DISTANCE, "Cue to ball ${Difficulty.fmtMm(dist)} (ideal 25–75 cm)"),
            ScoreComponent("Shot angle", angleValue, W_ANGLE, "Cut ${Difficulty.fmt(cut)}° (10–35° leaves room to move the cue ball)"),
            ScoreComponent("Pocket access", pocketValue, W_POCKETS, "$clearPockets clear pocket(s) for this ball"),
            ScoreComponent("Cushion clearance", cushionValue, W_CUSHION,
                if (cushionDist < spec.ballRadius) "Frozen/near the cushion – awkward bridge" else "${Difficulty.fmtMm(cushionDist)} from the cushion"),
        )
        var total = comps.sumOf { it.points }
        if (best == null) total = minOf(total, 20.0)
        return PositionScore(total.roundToInt().coerceIn(0, 100), comps, best?.first, best?.second, clearPockets)
    }

    /**
     * Deterministic landing region: simulates the shot with small power and spin variations
     * (±10% speed, ±0.15 vertical spin) to show how sensitive the leave is.
     */
    fun landingRegion(spec: TableSpec, layout: TableLayout, shot: ShotParams): List<Vec2> {
        val sim = PhysicsSimulator(spec, PhysicsConfig(frameDt = 0.25))
        val out = mutableListOf<Vec2>()
        for (sf in listOf(0.9, 1.0, 1.1)) for (dv in listOf(-0.15, 0.0, 0.15)) {
            val s = shot.copy(speed = shot.speed * sf, spin = shot.spin.copy(vertical = (shot.spin.vertical + dv).coerceIn(-1.0, 1.0)))
            sim.simulate(layout, s).cueFinal?.let { out += it }
        }
        return out
    }

    data class PositionSuggestion(val power: Double, val spin: Spin, val score: PositionScore, val cueFinal: Vec2, val pots: Boolean)

    /**
     * Searches a fixed grid of power and spin settings and returns the one with the best
     * position score that still pockets the target ball and does not scratch.
     */
    fun suggest(spec: TableSpec, layout: TableLayout, aim: Vec2, targetBallId: Int, nextBallId: Int): PositionSuggestion? {
        val sim = PhysicsSimulator(spec, PhysicsConfig(frameDt = 0.5))
        var best: PositionSuggestion? = null
        for (power in listOf(0.15, 0.25, 0.35, 0.5, 0.65, 0.8)) for (vert in listOf(-1.0, -0.6, -0.3, 0.0, 0.3, 0.6, 1.0)) for (side in listOf(-0.6, 0.0, 0.6)) {
            val spin = Spin(side, vert)
            val res = sim.simulate(layout, ShotParams(aim, PowerScale.speedFor(power), spin))
            if (!res.pocketed.containsKey(targetBallId) || res.cueScratched || res.firstBallHitByCue != targetBallId) continue
            val cue = res.cueFinal ?: continue
            if (!res.finalLayout.contains(nextBallId)) continue
            val sc = score(spec, res.finalLayout, cue, nextBallId)
            if (best == null || sc.total > best.score.total ||
                (sc.total == best.score.total && abs(power - 0.35) < abs(best.power - 0.35))) {
                best = PositionSuggestion(power, spin, sc, cue, true)
            }
        }
        return best
    }

    /** Coarse grid of position scores (for a heat-map of good leave areas). */
    fun heatGrid(spec: TableSpec, layout: TableLayout, nextBallId: Int, cols: Int = 10, rows: Int = 20): List<Pair<Vec2, Int>> {
        val out = ArrayList<Pair<Vec2, Int>>(cols * rows)
        val layoutNoCue = layout.balls.filter { !it.isCue }
        val base = TableLayout(layoutNoCue)
        for (i in 0 until cols) for (j in 0 until rows) {
            val p = Vec2(spec.minX + (i + 0.5) * (spec.maxX - spec.minX) / cols, spec.minY + (j + 0.5) * (spec.maxY - spec.minY) / rows)
            if (layoutNoCue.any { it.position.distanceTo(p) < 2 * spec.ballRadius }) continue
            out += p to score(spec, base, p, nextBallId).total
        }
        return out
    }
}
