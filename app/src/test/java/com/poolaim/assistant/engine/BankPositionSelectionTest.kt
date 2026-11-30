package com.poolaim.assistant.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BankPositionSelectionTest {
    private val spec = TableSpec()
    private fun layout(vararg b: Pair<Int, Vec2>) = TableLayout(b.map { Ball(it.first, it.second) })

    @Test fun railSequencesHaveNoRepeats() {
        assertEquals(4, BankShotCalculator.railSequences(1).size)
        assertEquals(12, BankShotCalculator.railSequences(2).size)
        assertEquals(36, BankShotCalculator.railSequences(3).size)
        assertTrue(BankShotCalculator.railSequences(3).all { s -> s.zipWithNext().none { it.first == it.second } })
    }

    @Test fun oneCushionBankObeysEqualAngles() {
        val start = Vec2(900.0, 900.0)
        val target = spec.pocket(PocketId.TOP_RIGHT).aimPoint
        val route = BankShotCalculator.route(spec, start, target, listOf(Rail.LEFT))!!
        val c = route.cushionContacts.single()
        assertEquals(spec.minX, c.x, 1e-6)
        val inDir = (c - start).normalized()
        val outDir = (target - c).normalized()
        // Equal angle in/out relative to the rail normal (mirror law).
        val n = spec.railNormal(Rail.LEFT)
        assertEquals(angleBetween(-inDir, n), angleBetween(outDir, n), 1e-9)
        assertEquals(Geometry.reflect(inDir, n).x, outDir.x, 1e-9)
        assertEquals(start.distanceTo(c) + c.distanceTo(target), route.totalLength, 1e-6)
        assertEquals(1, route.reflectionAnglesDeg.size)
    }

    @Test fun twoAndThreeCushionRoutesAreValid() {
        val l = layout(0 to Vec2(600.0, 2000.0), 5 to Vec2(400.0, 1200.0))
        for (n in 1..3) {
            val routes = BankShotCalculator.objectBallBanks(spec, l, 5, PocketId.TOP_RIGHT, n)
            assertTrue("routes for $n cushions", routes.isNotEmpty())
            for (rt in routes) {
                assertEquals(n, rt.cushions)
                for ((i, c) in rt.cushionContacts.withIndex()) {
                    val rail = rt.rails[i]
                    assertEquals(spec.railLine(rail), if (rail == Rail.LEFT || rail == Rail.RIGHT) c.x else c.y, 1e-6)
                    assertTrue(spec.isCushionAt(rail, if (rail == Rail.LEFT || rail == Rail.RIGHT) c.y else c.x))
                }
            }
        }
    }

    @Test fun bankRouteRejectsPocketOpeningContact() {
        // Mirror path that would strike exactly at the side pocket opening is rejected.
        val start = Vec2(600.0, spec.length / 2)
        val route = BankShotCalculator.route(spec, start, Vec2(600.0, spec.length / 2 - 1.0), listOf(Rail.LEFT))
        assertNull(route)
    }

    @Test fun kickRoutesEndAtGhostBall() {
        val l = layout(0 to Vec2(300.0, 2200.0), 1 to Vec2(700.0, 500.0), 9 to Vec2(500.0, 1300.0))
        val routes = BankShotCalculator.kickRoutes(spec, l, 1, PocketId.TOP_LEFT, 1)
        assertTrue(routes.isNotEmpty())
        val ghost = AimEngine.ghostBallPosition(Vec2(700.0, 500.0), Vec2(0.0, 0.0), spec.ballRadius)!!
        assertTrue(routes.first().points.last().approxEquals(ghost))
    }

    @Test fun positionScoreRewardsGoodLeave() {
        val l = layout(0 to Vec2(600.0, 2000.0), 3 to Vec2(300.0, 300.0), 8 to Vec2(1000.0, 2300.0))
        val good = PositionPlay.score(spec, l, Vec2(560.0, 700.0), 3)
        val far = PositionPlay.score(spec, l, Vec2(1200.0, 2450.0), 3)
        assertTrue("good ${good.total} vs far ${far.total}", good.total > far.total)
        assertTrue(good.total in 0..100 && far.total in 0..100)
        assertEquals(5, good.components.size)
        assertNotNull(good.bestShot)
    }

    @Test fun positionScoreZeroWhenNoShot() {
        // Next ball completely surrounded – blocked from all pockets.
        val target = Vec2(635.0, 1270.0)
        val d = 2 * spec.ballRadius + 0.5
        val ring = (0 until 6).map { k -> Vec2(Math.cos(k * Math.PI / 3), Math.sin(k * Math.PI / 3)) }
        val balls = mutableListOf(Ball(0, Vec2(635.0, 2100.0)), Ball(3, target))
        ring.forEachIndexed { i, dir -> balls += Ball(9 + i, target + dir * d) }
        val score = PositionPlay.score(spec, TableLayout(balls), Vec2(635.0, 2100.0), 3)
        assertTrue(score.total <= 20)
        assertNull(score.bestShot)
        assertEquals(0, PositionPlay.score(spec, TableLayout(balls), target, 3).total)
    }

    @Test fun shotSelectorRanksCandidates() {
        val l = layout(0 to Vec2(635.0, 1700.0), 1 to Vec2(300.0, 400.0), 2 to Vec2(900.0, 900.0), 12 to Vec2(600.0, 300.0))
        val sel = ShotSelector.analyze(spec, l, GroupFilter.SOLIDS, 0.35, Spin.CENTER)
        assertTrue(sel.candidates.isNotEmpty())
        assertTrue(sel.candidates.all { it.geometry.objectBallId in 1..7 })
        val totals = sel.candidates.map { it.total }
        assertEquals(totals.sortedDescending(), totals)
        assertTrue(sel.candidates.count { it.rank == ShotRank.RECOMMENDED } <= 1)
        // Deterministic
        val again = ShotSelector.analyze(spec, l, GroupFilter.SOLIDS, 0.35, Spin.CENTER)
        assertEquals(totals, again.candidates.map { it.total })
    }

    @Test fun shotSelectorExplainsWhenNothingAvailable() {
        val sel = ShotSelector.analyze(spec, layout(1 to Vec2(300.0, 400.0)), GroupFilter.ANY, 0.3, Spin.CENTER)
        assertTrue(sel.candidates.isEmpty())
        assertNotNull(sel.explanation)
        val sel2 = ShotSelector.analyze(spec, layout(0 to Vec2(300.0, 400.0), 9 to Vec2(600.0, 600.0)), GroupFilter.SOLIDS, 0.3, Spin.CENTER)
        assertTrue(sel2.candidates.isEmpty())
        assertNotNull(sel2.explanation)
    }

    @Test fun safetyDetectsSnooker() {
        val obj = Vec2(635.0, 700.0)
        val blocker = Vec2(635.0, 1100.0)
        val hidden = layout(0 to Vec2(635.0, 1100.0 + 2 * spec.ballRadius + 1), 3 to obj, 8 to blocker)
        val open = layout(0 to Vec2(300.0, 1500.0), 3 to obj, 8 to blocker)
        val evHidden = SafetyAnalyzer.evaluate(spec, hidden, listOf(3))
        val evOpen = SafetyAnalyzer.evaluate(spec, open, listOf(3))
        assertTrue(evHidden.safetyScore > evOpen.safetyScore)
        assertFalse(evHidden.lines.isEmpty() && evOpen.lines.isEmpty())
    }

    @Test fun allScenariosAreValidOnEveryTableSize() {
        for (size in TableSize.values()) {
            val s = TableSpec(size)
            val beginner = Scenarios.beginner(s)
            assertTrue(beginner.size >= 10)
            for (sc in beginner) {
                assertTrue("${sc.id} overlaps", sc.layout.overlappingPairs(s.ballRadius).isEmpty())
                assertTrue("${sc.id} off table", sc.layout.balls.all { s.isValidCoordinate(it.position) })
                val g = AimEngine.analyze(s, sc.layout, sc.targetBallId, sc.pocketId)!!
                assertTrue("${sc.id} on $size: ${g.issues}", g.isPossible)
                // Ghost-ball aim at the suggested power pockets the ball in the simulator.
                val res = PhysicsSimulator(s).simulate(sc.layout, ShotParams(g.aimDirection, PowerScale.speedFor(sc.suggestedPower), Spin.CENTER))
                assertEquals("${sc.id} on $size", sc.pocketId, res.pocketed[sc.targetBallId])
            }
            val safety = Scenarios.safety(s)
            assertTrue(safety.size >= 5)
            for (sc in safety) {
                assertTrue("${sc.id} overlaps", sc.layout.overlappingPairs(s.ballRadius).isEmpty())
                assertNotNull(sc.layout.cueBall)
            }
        }
    }

    @Test fun scenarioEvaluationGoals() {
        val sc = Scenarios.beginner(spec).first { it.goal == ScenarioGoal.POT_AND_STOP }
        val g = AimEngine.analyze(spec, sc.layout, sc.targetBallId, sc.pocketId)!!
        val speed = PowerScale.speedFor(sc.suggestedPower)
        val vert = PhysicsSimulator.stopShotVertical(g.cueTravel, speed)!!
        val res = PhysicsSimulator(spec).simulate(sc.layout, ShotParams(g.aimDirection, speed, Spin(0.0, vert)))
        val outcome = Scenarios.evaluate(spec, sc, res)
        assertTrue(outcome.message, outcome.success)
        val follow = PhysicsSimulator(spec).simulate(sc.layout, ShotParams(g.aimDirection, speed, Spin.TOP))
        assertFalse(Scenarios.evaluate(spec, sc, follow).success)
        val miss = PhysicsSimulator(spec).simulate(sc.layout, ShotParams(AimEngine.rotateDeg(g.aimDirection, 8.0), speed))
        assertFalse(Scenarios.evaluate(spec, sc, miss).success)
    }
}
