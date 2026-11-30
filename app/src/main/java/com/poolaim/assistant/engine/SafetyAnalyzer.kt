package com.poolaim.assistant.engine

/** Line from the cue ball to an opponent ball's ghost position, with its status. */
data class SafetyLine(val ballId: Int, val pocket: PocketId, val from: Vec2, val ghost: Vec2, val objectToPocketEnd: Vec2, val clear: Boolean)

data class SafetyEvaluation(
    /** Best (easiest) opponent shot; null when the opponent has no direct shot (snookered). */
    val opponentBest: Pair<ShotGeometry, DifficultyResult>?,
    val clearShots: Int,
    val lines: List<SafetyLine>,
    /** 0..100, higher = better safety for the player who just shot. */
    val safetyScore: Int,
    val verdict: String,
)

object SafetyAnalyzer {
    fun evaluate(spec: TableSpec, layout: TableLayout, opponentBalls: List<Int>): SafetyEvaluation {
        val cue = layout.cueBall ?: return SafetyEvaluation(null, 0, emptyList(), 0, "No cue ball on the table.")
        val objectBalls = layout.balls.filter { !it.isCue }
        val lines = mutableListOf<SafetyLine>()
        val makeable = mutableListOf<Pair<ShotGeometry, DifficultyResult>>()
        for (id in opponentBalls) {
            val ball = layout.ball(id) ?: continue
            for (pocket in spec.pockets) {
                val g = AimEngine.analyze(spec, cue.position, ball.position, id, pocket, objectBalls) ?: continue
                if (g.issues.contains(ShotIssue.CUT_TOO_THIN) || g.issues.contains(ShotIssue.GHOST_OFF_TABLE)) continue
                lines += SafetyLine(id, pocket.id, cue.position, g.ghostBall, pocket.aimPoint, g.isPossible)
                if (g.isPossible) makeable += g to Difficulty.evaluate(g, spec.ballRadius)
            }
        }
        val best = makeable.maxByOrNull { it.second.aimToleranceDeg }
        val score = when {
            best == null -> 100
            else -> (100 - best.second.score).coerceIn(0, 95)
        }
        val verdict = when {
            opponentBalls.none { layout.contains(it) } -> "Opponent has no balls on the table."
            best == null -> "Excellent safety: the opponent has no direct pot (they are snookered on every pocket)."
            best.second.level == DifficultyLevel.HARD -> "Good safety: the opponent's best pot is hard (${best.first.pocket.id.label})."
            best.second.level == DifficultyLevel.MEDIUM -> "Partial safety: the opponent still has a medium shot."
            else -> "Weak safety: the opponent has an easy shot on ball ${best.first.objectBallId}."
        }
        return SafetyEvaluation(best, makeable.size, lines, score, verdict)
    }
}
