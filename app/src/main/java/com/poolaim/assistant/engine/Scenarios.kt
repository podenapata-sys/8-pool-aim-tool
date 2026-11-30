package com.poolaim.assistant.engine

enum class ScenarioGoal(val label: String) {
    POT("Pocket the ball"),
    POT_AND_STOP("Pocket it and stop the cue ball"),
    POT_AND_ZONE("Pocket it and land in the target zone"),
    POT_AND_POSITION("Pocket it and leave a good next shot"),
}

data class TargetZone(val center: Vec2, val radius: Double)

data class PracticeScenario(
    val id: String,
    val title: String,
    val category: String,
    val description: String,
    val tips: List<String>,
    val layout: TableLayout,
    val targetBallId: Int,
    val pocketId: PocketId,
    val goal: ScenarioGoal,
    val zone: TargetZone? = null,
    val nextBallId: Int? = null,
    val minPositionScore: Int = 50,
    val suggestedPower: Double = 0.45,
    val suggestedSpin: Spin = Spin.CENTER,
)

data class ScenarioOutcome(val success: Boolean, val potted: Boolean, val message: String, val score: Int)

object Scenarios {

    /**
     * Places the cue ball so that the shot on `obj` into `pocketId` has exactly `cutDeg` cut,
     * with the cue ball `cueDist` (fraction of table length) back from the ghost ball.
     */
    fun cutSetup(spec: TableSpec, obj: Vec2, pocketId: PocketId, cutDeg: Double, cueDistFrac: Double, side: Int = 1): Vec2 {
        val objDir = (spec.pocket(pocketId).aimPoint - obj).normalized()
        val ghost = obj - objDir * (2 * spec.ballRadius)
        val cueDir = AimEngine.rotateDeg(objDir, cutDeg * side)
        return spec.clampToTable(ghost - cueDir * (cueDistFrac * spec.length))
    }

    private fun ghostOf(spec: TableSpec, obj: Vec2, pocketId: PocketId): Pair<Vec2, Vec2> {
        val dir = (spec.pocket(pocketId).aimPoint - obj).normalized()
        return (obj - dir * (2 * spec.ballRadius)) to dir
    }

    fun beginner(spec: TableSpec): List<PracticeScenario> {
        fun f(x: Double, y: Double) = spec.fromFraction(x, y)
        fun layout(cue: Vec2, vararg balls: Pair<Int, Vec2>) = TableLayout(listOf(Ball(Ball.CUE_ID, cue)) + balls.map { Ball(it.first, it.second) })
        val list = mutableListOf<PracticeScenario>()

        run {
            val obj = f(0.25, 0.12)
            list += PracticeScenario("b01", "Straight shot – corner", "Straight shots",
                "The cue ball, object ball and pocket are on one line. Hit the object ball full in the face.",
                listOf("Aim the centre of the cue ball at the centre of the object ball.", "Use smooth, medium-soft power."),
                layout(cutSetup(spec, obj, PocketId.TOP_LEFT, 0.0, 0.15), 1 to obj), 1, PocketId.TOP_LEFT, ScenarioGoal.POT)
        }
        run {
            val obj = f(0.15, 0.5)
            list += PracticeScenario("b02", "Straight shot – side pocket", "Straight shots",
                "Side pockets are narrower at an angle, but a straight-in shot is easy.",
                listOf("Keep the cue level and follow straight through."),
                layout(cutSetup(spec, obj, PocketId.MIDDLE_LEFT, 0.0, 0.2), 2 to obj, 10 to f(0.8, 0.2)), 2, PocketId.MIDDLE_LEFT, ScenarioGoal.POT)
        }
        run {
            val obj = f(0.2, 0.15)
            list += PracticeScenario("b03", "Long straight shot", "Straight shots",
                "Distance multiplies any aiming error. Same aim, more care.",
                listOf("Stay down on the shot.", "A little more power is needed for the long roll."),
                layout(cutSetup(spec, obj, PocketId.TOP_LEFT, 0.0, 0.45), 3 to obj), 3, PocketId.TOP_LEFT, ScenarioGoal.POT, suggestedPower = 0.6)
        }
        run {
            val obj = f(0.3, 0.2)
            list += PracticeScenario("b04", "Gentle cut (15°)", "Cut shots",
                "A small cut: aim the cue ball slightly to the side of the object ball's centre.",
                listOf("Find the ghost ball: the spot where the cue ball must be at contact.", "Aim at the ghost ball centre, not at the object ball."),
                layout(cutSetup(spec, obj, PocketId.TOP_LEFT, 15.0, 0.2), 4 to obj), 4, PocketId.TOP_LEFT, ScenarioGoal.POT)
        }
        run {
            val obj = f(0.45, 0.14)
            list += PracticeScenario("b05", "Half-ball cut (30°)", "Cut shots",
                "At 30° the edge of the cue ball points at the centre of the object ball.",
                listOf("Half-ball hit: aim the cue ball's edge at the object ball's centre."),
                layout(cutSetup(spec, obj, PocketId.TOP_LEFT, 30.0, 0.2, -1), 5 to obj, 13 to f(0.75, 0.6)), 5, PocketId.TOP_LEFT, ScenarioGoal.POT)
        }
        run {
            val obj = f(0.2, 0.3)
            list += PracticeScenario("b06", "Thinner cut (45°)", "Cut shots",
                "A thinner contact sends the object ball wider. The margin for error shrinks.",
                listOf("Use a thinner contact.", "Slow down – thin cuts punish speed."),
                layout(cutSetup(spec, obj, PocketId.TOP_LEFT, 45.0, 0.15), 6 to obj), 6, PocketId.TOP_LEFT, ScenarioGoal.POT, suggestedPower = 0.5)
        }
        run {
            val obj = f(0.07, 0.05)
            list += PracticeScenario("b07", "Easy pocketing – the hanger", "Easy pockets",
                "A ball sitting in the jaws. Almost any contact on the correct side drops it.",
                listOf("Even at an angle, close balls are forgiving.", "Use gentle power."),
                layout(cutSetup(spec, obj, PocketId.TOP_LEFT, 25.0, 0.25), 7 to obj, 11 to f(0.6, 0.4)), 7, PocketId.TOP_LEFT, ScenarioGoal.POT, suggestedPower = 0.35)
        }
        run {
            val obj = f(0.8, 0.5)
            val cue = cutSetup(spec, obj, PocketId.MIDDLE_RIGHT, 0.0, 0.15)
            val (ghost, _) = ghostOf(spec, obj, PocketId.MIDDLE_RIGHT)
            list += PracticeScenario("b08", "Cue-ball stop shot", "Cue ball control",
                "Pocket the ball and make the cue ball stop dead where it hit.",
                listOf("Hit slightly below centre so the cue ball arrives with no spin.", "Try the Stop preset in the spin control."),
                layout(cue, 2 to obj), 2, PocketId.MIDDLE_RIGHT, ScenarioGoal.POT_AND_STOP,
                zone = TargetZone(ghost, spec.ballDiameter * 1.2), suggestedPower = 0.5, suggestedSpin = Spin(0.0, -0.3))
        }
        run {
            val obj = f(0.3, 0.25)
            val (ghost, dir) = ghostOf(spec, obj, PocketId.TOP_LEFT)
            list += PracticeScenario("b09", "Follow through", "Cue ball control",
                "Pocket the ball and let the cue ball roll forward into the zone.",
                listOf("Hit above centre for follow.", "Softer power keeps the cue ball in the zone."),
                layout(cutSetup(spec, obj, PocketId.TOP_LEFT, 0.0, 0.18), 1 to obj),
                1, PocketId.TOP_LEFT, ScenarioGoal.POT_AND_ZONE,
                zone = TargetZone(spec.clampToTable(ghost + dir * (0.12 * spec.length)), 0.06 * spec.length), suggestedSpin = Spin.FOLLOW)
        }
        run {
            val obj = f(0.5, 0.2)
            val (ghost, dir) = ghostOf(spec, obj, PocketId.TOP_RIGHT)
            list += PracticeScenario("b10", "Draw back", "Cue ball control",
                "Pocket the ball and pull the cue ball back toward you into the zone.",
                listOf("Hit below centre for draw.", "Draw needs a firmer, accelerating stroke."),
                layout(cutSetup(spec, obj, PocketId.TOP_RIGHT, 0.0, 0.2), 3 to obj, 12 to f(0.2, 0.7)),
                3, PocketId.TOP_RIGHT, ScenarioGoal.POT_AND_ZONE,
                zone = TargetZone(spec.clampToTable(ghost - dir * (0.14 * spec.length)), 0.06 * spec.length),
                suggestedPower = 0.6, suggestedSpin = Spin.DRAW)
        }
        run {
            val obj = f(0.3, 0.2)
            list += PracticeScenario("b11", "Simple position control", "Position",
                "Pocket the 4 and leave the cue ball where the 6 is easy to pot next.",
                listOf("Think about where the cue ball goes before you shoot.", "Change power first; then try follow or draw."),
                layout(cutSetup(spec, obj, PocketId.TOP_LEFT, 30.0, 0.2), 4 to obj, 6 to f(0.7, 0.55)),
                4, PocketId.TOP_LEFT, ScenarioGoal.POT_AND_POSITION, nextBallId = 6, minPositionScore = 55)
        }
        return list
    }

    fun evaluate(spec: TableSpec, scenario: PracticeScenario, result: SimResult): ScenarioOutcome {
        val potted = result.pocketed.containsKey(scenario.targetBallId)
        val rightPocket = result.pocketed[scenario.targetBallId] == scenario.pocketId
        val legalHit = result.firstBallHitByCue == scenario.targetBallId
        if (result.cueScratched) return ScenarioOutcome(false, potted, "Scratch! The cue ball went into a pocket. Use less power or change spin.", 0)
        if (!legalHit) return ScenarioOutcome(false, false, "The cue ball did not hit the target ball first.", 0)
        if (!potted) return ScenarioOutcome(false, false, "Missed. Check the ghost ball and the contact point, then try again.", 10)
        if (!rightPocket) return ScenarioOutcome(false, true, "Pocketed, but in the wrong pocket (${result.pocketed[scenario.targetBallId]?.label}).", 30)
        val cue = result.cueFinal ?: return ScenarioOutcome(false, true, "Cue ball left the table.", 0)
        return when (scenario.goal) {
            ScenarioGoal.POT -> ScenarioOutcome(true, true, "Pocketed! Well aimed.", 100)
            ScenarioGoal.POT_AND_STOP, ScenarioGoal.POT_AND_ZONE -> {
                val zone = scenario.zone!!
                val d = cue.distanceTo(zone.center)
                if (d <= zone.radius) ScenarioOutcome(true, true, "Pocketed and the cue ball finished in the zone!", 100)
                else {
                    val score = (60 * (1 - (d - zone.radius) / (4 * zone.radius))).toInt().coerceIn(20, 60)
                    val hint = if (scenario.goal == ScenarioGoal.POT_AND_STOP) "The cue ball travelled ${d.toInt()} mm from the contact point – adjust the vertical spin."
                    else "Pocketed, but the cue ball finished ${(d - zone.radius).toInt()} mm outside the zone. Adjust power or spin."
                    ScenarioOutcome(false, true, hint, score)
                }
            }
            ScenarioGoal.POT_AND_POSITION -> {
                val next = scenario.nextBallId ?: return ScenarioOutcome(true, true, "Pocketed!", 100)
                val ps = PositionPlay.score(spec, result.finalLayout, cue, next)
                if (ps.total >= scenario.minPositionScore) ScenarioOutcome(true, true, "Pocketed with ${ps.rating.lowercase()} position (${ps.total}/100) on the $next.", ps.total)
                else ScenarioOutcome(false, true, "Pocketed, but position on the $next is ${ps.rating.lowercase()} (${ps.total}/100, need ${scenario.minPositionScore}).", ps.total / 2)
            }
        }
    }

    // ---------------------------------------------------------------- Safety scenarios

    enum class SafetyMode(val label: String) { PLACEMENT("Ball in hand: place the cue ball"), SHOT("Play a safety shot") }

    data class SafetyScenario(
        val id: String,
        val title: String,
        val description: String,
        val tips: List<String>,
        val layout: TableLayout,
        val mode: SafetyMode,
        val myBalls: List<Int>,
        val opponentBalls: List<Int>,
        val passScore: Int = 70,
    )

    fun safety(spec: TableSpec): List<SafetyScenario> {
        fun f(x: Double, y: Double) = spec.fromFraction(x, y)
        fun lay(vararg b: Pair<Int, Vec2>) = TableLayout(b.map { Ball(it.first, it.second) })
        return listOf(
            SafetyScenario("s01", "Hide behind the 8-ball",
                "You have ball in hand. The opponent needs the 3. Put the cue ball where the 8 blocks every path to the 3.",
                listOf("Find the straight line from the 3 through the 8 and place the cue ball on it, close to the 8.", "Blue lines show the opponent's clear shots."),
                lay(0 to f(0.5, 0.8), 3 to f(0.5, 0.3), 8 to f(0.5, 0.45), 12 to f(0.2, 0.7)),
                SafetyMode.PLACEMENT, listOf(12), listOf(3)),
            SafetyScenario("s02", "Long-distance leave",
                "Ball in hand. Leave the opponent as far as possible from their two balls, ideally on a rail.",
                listOf("Distance and a cushion behind the cue ball both make shots harder."),
                lay(0 to f(0.5, 0.5), 2 to f(0.15, 0.1), 5 to f(0.85, 0.12), 9 to f(0.4, 0.6), 14 to f(0.6, 0.75)),
                SafetyMode.PLACEMENT, listOf(9, 14), listOf(2, 5), passScore = 65),
            SafetyScenario("s03", "Cluster defence",
                "Ball in hand. The opponent's balls are spread out but one of your balls is near them. Use it as a blocker.",
                listOf("A blocker ball can hide several balls at once."),
                lay(0 to f(0.3, 0.8), 1 to f(0.25, 0.2), 4 to f(0.7, 0.25), 10 to f(0.48, 0.38), 8 to f(0.6, 0.6)),
                SafetyMode.PLACEMENT, listOf(10), listOf(1, 4), passScore = 60),
            SafetyScenario("s04", "Thin safety to the rail",
                "Play a shot: hit your 11 first, avoid scratching, and leave the opponent (solids) with no easy pot.",
                listOf("Use soft power so the cue ball stops behind a blocker.", "A thin hit sends the cue ball further than the object ball."),
                lay(0 to f(0.5, 0.75), 11 to f(0.35, 0.3), 13 to f(0.55, 0.28), 2 to f(0.2, 0.12), 6 to f(0.85, 0.2), 8 to f(0.7, 0.55)),
                SafetyMode.SHOT, listOf(11, 13), listOf(2, 6), passScore = 60),
            SafetyScenario("s05", "Defensive roll-up",
                "Play a shot: touch your 7 softly and hide the cue ball behind it so the opponent's 15 is blocked.",
                listOf("Very soft power: roll up to the 7 and stop behind it.", "Watch the estimated cue ball path."),
                lay(0 to f(0.5, 0.85), 7 to f(0.5, 0.5), 15 to f(0.5, 0.2), 12 to f(0.15, 0.4), 8 to f(0.85, 0.7)),
                SafetyMode.SHOT, listOf(7), listOf(15, 12), passScore = 60),
        )
    }

    fun evaluateSafety(spec: TableSpec, scenario: SafetyScenario, layoutAfter: TableLayout, shot: SimResult?): Pair<ScenarioOutcome, SafetyEvaluation> {
        val eval = SafetyAnalyzer.evaluate(spec, layoutAfter, scenario.opponentBalls)
        if (shot != null) {
            if (shot.cueScratched) return ScenarioOutcome(false, false, "Scratch – the opponent gets ball in hand.", 0) to eval
            val first = shot.firstBallHitByCue
            if (first == null || first !in scenario.myBalls) {
                return ScenarioOutcome(false, false, "Foul: you must hit one of your own balls (${scenario.myBalls.joinToString()}) first.", 0) to eval
            }
        }
        val pass = eval.safetyScore >= scenario.passScore
        return ScenarioOutcome(pass, false, eval.verdict + if (pass) " Safety achieved." else " Try again.", eval.safetyScore) to eval
    }
}
