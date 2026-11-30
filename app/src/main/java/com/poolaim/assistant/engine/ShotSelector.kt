package com.poolaim.assistant.engine

import kotlin.math.roundToInt

enum class GroupFilter(val label: String) { ANY("Any ball"), SOLIDS("Solids 1-7"), STRIPES("Stripes 9-15"), EIGHT("8-ball only") }

enum class ShotRank(val label: String) { RECOMMENDED("Recommended"), ALTERNATIVE("Alternative"), RISKY("Risky") }

data class CandidateShot(
    val geometry: ShotGeometry,
    val difficulty: DifficultyResult,
    val simulation: SimResult,
    val cueFinal: Vec2?,
    val nextShot: PositionScore?,
    val nextBallId: Int?,
    val pots: Boolean,
    val scratch: Boolean,
    val risk: Int,
    val riskReasons: List<String>,
    val total: Int,
    val rank: ShotRank,
)

data class ShotSelection(val candidates: List<CandidateShot>, val explanation: String?)

/**
 * Deterministic shot comparison. For each legal ball × pocket the engine computes ghost-ball
 * geometry, difficulty, simulates the shot at the chosen power/spin, and scores the leave.
 *
 * total = 60% makeability score + 40% next-shot position score − risk penalty.
 */
object ShotSelector {
    fun legalBalls(layout: TableLayout, filter: GroupFilter): List<Ball> = layout.objectBalls.filter {
        when (filter) {
            GroupFilter.ANY -> true
            GroupFilter.SOLIDS -> it.group == BallGroup.SOLID
            GroupFilter.STRIPES -> it.group == BallGroup.STRIPE
            GroupFilter.EIGHT -> it.id == Ball.EIGHT_ID
        }
    }

    fun analyze(spec: TableSpec, layout: TableLayout, filter: GroupFilter, power: Double, spin: Spin): ShotSelection {
        val cue = layout.cueBall ?: return ShotSelection(emptyList(), "Place the cue ball on the table first.")
        val legal = legalBalls(layout, filter)
        if (legal.isEmpty()) return ShotSelection(emptyList(), "No balls of the selected group are on the table.")
        val sim = PhysicsSimulator(spec, PhysicsConfig(frameDt = 0.1))
        val objectBalls = layout.balls.filter { !it.isCue }

        val raw = mutableListOf<CandidateShot>()
        var blockedCount = 0
        for (ball in legal) for (pocket in spec.pockets) {
            val g = AimEngine.analyze(spec, cue.position, ball.position, ball.id, pocket, objectBalls) ?: continue
            if (!g.isPossible) { blockedCount++; continue }
            val diff = Difficulty.evaluate(g, spec.ballRadius)
            val res = sim.simulate(layout, ShotParams(g.aimDirection, PowerScale.speedFor(power), spin))
            val pots = res.pocketed.containsKey(ball.id) && res.firstBallHitByCue == ball.id
            val scratch = res.cueScratched
            val cueFinal = res.cueFinal
            val remaining = legalBalls(res.finalLayout, if (filter == GroupFilter.EIGHT) GroupFilter.ANY else filter)
                .filter { it.id != ball.id }
                .ifEmpty { res.finalLayout.ball(Ball.EIGHT_ID)?.let { listOf(it) } ?: emptyList() }
            val next = if (cueFinal != null) remaining.map { it.id to PositionPlay.score(spec, res.finalLayout, cueFinal, it.id) }
                .maxByOrNull { it.second.total } else null

            val reasons = mutableListOf<String>()
            var risk = 0
            if (scratch) { risk += 60; reasons += "Cue ball scratches at this power/spin" }
            if (!pots) { risk += 25; reasons += "Simulation does not pocket the ball at this power" }
            if (diff.level == DifficultyLevel.HARD) { risk += 20; reasons += "Small margin for error" }
            if (cueFinal != null && spec.pockets.any { it.aimPoint.distanceTo(cueFinal) < 3 * spec.ballDiameter }) {
                risk += 10; reasons += "Cue ball finishes near a pocket"
            }
            if (g.cutAngleDeg > 65) { risk += 10; reasons += "Very thin cut" }
            val nextScore = next?.second?.total ?: 0
            val total = (0.6 * diff.score + 0.4 * nextScore - risk * 0.5).roundToInt().coerceIn(0, 100)
            raw += CandidateShot(g, diff, res, cueFinal, next?.second, next?.first, pots, scratch, risk.coerceAtMost(100), reasons, total, ShotRank.RISKY)
        }

        if (raw.isEmpty()) {
            val msg = if (blockedCount > 0) {
                "No direct shot is available: every ball/pocket combination is blocked, too thin, or the ghost ball does not fit. " +
                    "Consider a bank shot (Bank Shot Calculator) or a safety."
            } else "No reliable shot could be determined from this layout."
            return ShotSelection(emptyList(), msg)
        }
        val sorted = raw.sortedByDescending { it.total }
        var alternatives = 0
        val ranked = sorted.mapIndexed { i, c ->
            val rank = when {
                c.risk >= 40 || c.difficulty.level == DifficultyLevel.HARD && c.total < 30 -> ShotRank.RISKY
                i == 0 -> ShotRank.RECOMMENDED
                alternatives < 2 -> { alternatives++; ShotRank.ALTERNATIVE }
                else -> ShotRank.RISKY
            }
            c.copy(rank = rank)
        }
        val explanation = if (ranked.none { it.rank == ShotRank.RECOMMENDED }) {
            "Every available shot carries significant risk at the current power/spin. Try adjusting power or spin, or play safe."
        } else null
        return ShotSelection(ranked, explanation)
    }
}
