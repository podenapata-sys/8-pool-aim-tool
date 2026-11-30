package com.poolaim.assistant.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DifficultyAndPhysicsTest {
    private val spec = TableSpec()
    private fun layout(vararg b: Pair<Int, Vec2>) = TableLayout(b.map { Ball(it.first, it.second) })

    private fun shot(obj: Vec2, pocket: PocketId, cut: Double, dist: Double): ShotGeometry {
        val cue = Scenarios.cutSetup(spec, obj, pocket, cut, dist)
        return AimEngine.analyze(spec, layout(0 to cue, 1 to obj), 1, pocket)!!
    }

    @Test fun shortStraightShotIsEasy() {
        val d = Difficulty.evaluate(shot(Vec2(250.0, 250.0), PocketId.TOP_LEFT, 0.0, 0.1))
        assertEquals(DifficultyLevel.EASY, d.level)
        assertTrue(d.reasons.isNotEmpty())
    }

    @Test fun longThinCutIsHard() {
        val d = Difficulty.evaluate(shot(Vec2(800.0, 1200.0), PocketId.TOP_LEFT, 60.0, 0.4))
        assertEquals(DifficultyLevel.HARD, d.level)
    }

    @Test fun difficultyIsMonotonicInCutAndDistance() {
        val obj = Vec2(500.0, 700.0)
        var last = Double.MAX_VALUE
        for (cut in listOf(0.0, 15.0, 30.0, 45.0, 60.0, 75.0)) {
            val a = Difficulty.evaluate(shot(obj, PocketId.TOP_LEFT, cut, 0.15)).aimToleranceDeg
            assertTrue("tolerance should shrink as cut grows", a < last)
            last = a
        }
        last = Double.MAX_VALUE
        for (dist in listOf(0.05, 0.1, 0.2, 0.3)) {
            val a = Difficulty.evaluate(shot(obj, PocketId.TOP_LEFT, 20.0, dist)).aimToleranceDeg
            assertTrue(a < last); last = a
        }
    }

    @Test fun blockedShotIsImpossible() {
        val g = AimEngine.analyze(spec, layout(0 to Vec2(800.0, 800.0), 1 to Vec2(400.0, 400.0), 2 to Vec2(200.0, 200.0)), 1, PocketId.TOP_LEFT)!!
        val d = Difficulty.evaluate(g)
        assertEquals(DifficultyLevel.IMPOSSIBLE, d.level)
        assertEquals(0, d.score)
    }

    @Test fun straightShotIsPocketedBySimulation() {
        val obj = Vec2(400.0, 400.0)
        val l = layout(0 to Vec2(800.0, 800.0), 1 to obj)
        val g = AimEngine.analyze(spec, l, 1, PocketId.TOP_LEFT)!!
        val res = PhysicsSimulator(spec).simulate(l, ShotParams(g.aimDirection, PowerScale.speedFor(0.35)))
        assertEquals(PocketId.TOP_LEFT, res.pocketed[1])
        assertEquals(1, res.firstBallHitByCue)
        assertFalse(res.cueScratched)
    }

    @Test fun cutShotsArePocketedByGhostBallAim() {
        for (cut in listOf(15.0, 30.0, 45.0)) {
            val obj = Vec2(500.0, 700.0)
            val cue = Scenarios.cutSetup(spec, obj, PocketId.TOP_LEFT, cut, 0.15)
            val l = layout(0 to cue, 1 to obj)
            val g = AimEngine.analyze(spec, l, 1, PocketId.TOP_LEFT)!!
            val res = PhysicsSimulator(spec).simulate(l, ShotParams(g.aimDirection, PowerScale.speedFor(0.45)))
            assertEquals("cut $cut", PocketId.TOP_LEFT, res.pocketed[1])
        }
    }

    @Test fun stunCueBallFollowsTangentLine() {
        // Stop-shot spin at contact → cue ball departs along the tangent line (90° rule).
        val obj = Vec2(600.0, 900.0)
        val cue = Scenarios.cutSetup(spec, obj, PocketId.TOP_LEFT, 30.0, 0.08)
        val l = layout(0 to cue, 1 to obj)
        val g = AimEngine.analyze(spec, l, 1, PocketId.TOP_LEFT)!!
        val speed = PowerScale.speedFor(0.5)
        val vert = PhysicsSimulator.stopShotVertical(g.cueTravel, speed)!!
        val res = PhysicsSimulator(spec).simulate(l, ShotParams(g.aimDirection, speed, Spin(0.0, vert)))
        val cuePath = res.paths[0]!!
        val contact = res.cueCollisionPoint()!!
        val idx = cuePath.indexOfFirst { it.distanceTo(contact) > 60 && cuePath.indexOf(it) > cuePath.indexOfFirst { p -> p.distanceTo(contact) < 1.0 } }
        val after = cuePath.first { it.distanceTo(contact) > 80 && ((it - contact) dot g.tangentDirection) > 0 }
        val dir = (after - contact).normalized()
        assertTrue("angle to tangent ${angleBetween(dir, g.tangentDirection).toDegrees()}", angleBetween(dir, g.tangentDirection).toDegrees() < 6.0)
        assertTrue(idx >= -1)
    }

    @Test fun followAndDrawOnStraightShot() {
        // Straight shot into the left side pocket; the cue ball travels along −x.
        val obj = Vec2(700.0, spec.length / 2)
        val cue = Vec2(1100.0, spec.length / 2)
        val l = layout(0 to cue, 2 to obj)
        val dir = Vec2(-1.0, 0.0)
        val sim = PhysicsSimulator(spec)
        val contactX = 700.0 + 2 * spec.ballRadius
        val follow = sim.simulate(l, ShotParams(dir, 1000.0, Spin.TOP))
        val draw = sim.simulate(l, ShotParams(dir, 1700.0, Spin.BACK))
        val stopVert = PhysicsSimulator.stopShotVertical(cue.x - contactX, 1600.0)!!
        val stop = sim.simulate(l, ShotParams(dir, 1600.0, Spin(0.0, stopVert)))
        for (r in listOf(follow, draw, stop)) {
            assertEquals("pocketed ${r.pocketed} final ${r.cueFinal}", PocketId.MIDDLE_LEFT, r.pocketed[2])
            assertFalse("scratch", r.cueScratched)
        }
        assertTrue("follow goes forward ${follow.cueFinal}", follow.cueFinal!!.x < contactX - 100)
        assertTrue("draw comes back ${draw.cueFinal}", draw.cueFinal!!.x > contactX + 100)
        assertTrue("stop stays near contact ${stop.cueFinal}", abs(stop.cueFinal!!.x - contactX) < 60)
        for (r in listOf(follow, draw, stop)) assertEquals(spec.length / 2, r.cueFinal!!.y, 1.0)
    }

    @Test fun cushionReflectionInSimulation() {
        // Cue ball sent at 45° into the right rail; rebound obeys the restitution model:
        // normal speed × e, tangential speed unchanged.
        val start = Vec2(600.0, 1300.0)
        val res = PhysicsSimulator(spec).simulate(layout(0 to start), ShotParams(Vec2(1.0, -1.0), 2000.0))
        val cushions = res.events.filter { it.type == SimEventType.CUSHION && it.ballId == 0 }
        assertTrue(cushions.size >= 2)
        val first = cushions[0].position
        assertEquals(spec.maxX, first.x, 1e-6)
        assertEquals(start.y - (spec.maxX - start.x), first.y, 2.0)
        val second = cushions[1].position
        assertEquals(spec.minY, second.y, 1e-6)
        val e = PhysicsConfig().cushionRestitution
        assertEquals(spec.maxX - e * (first.y - spec.minY), second.x, 3.0)
    }

    @Test fun simulationIsDeterministic() {
        val l = TableLayout.standardRack(spec)
        val s = ShotParams(Vec2(0.01, -1.0), PowerScale.speedFor(1.0), Spin(0.2, 0.1))
        val a = PhysicsSimulator(spec).simulate(l, s)
        val b = PhysicsSimulator(spec).simulate(l, s)
        assertEquals(a.finalLayout, b.finalLayout)
        assertEquals(a.pocketed, b.pocketed)
        assertTrue(a.finalLayout.overlappingPairs(spec.ballRadius).isEmpty())
    }

    @Test fun zeroAndInvalidShotDoNothing() {
        val l = layout(0 to Vec2(600.0, 1300.0), 1 to Vec2(600.0, 800.0))
        val res = PhysicsSimulator(spec).simulate(l, ShotParams(Vec2.ZERO, 2000.0))
        assertEquals(l.ball(0)!!.position, res.cueFinal)
        val res2 = PhysicsSimulator(spec).simulate(l, ShotParams(Vec2(0.0, -1.0), Double.NaN))
        assertEquals(l.ball(0)!!.position, res2.cueFinal)
    }

    @Test fun stopShotSolverEdgeCases() {
        assertEquals(0.0, PhysicsSimulator.stopShotVertical(0.0, 1000.0)!!, 1e-12)
        assertNull(PhysicsSimulator.stopShotVertical(2400.0, 500.0))
        val v = PhysicsSimulator.stopShotVertical(500.0, 3000.0)
        assertNotNull(v); assertTrue(v!! < 0 && v >= -1)
    }
}
