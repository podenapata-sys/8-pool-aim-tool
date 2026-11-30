package com.poolaim.assistant.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AimEngineTest {
    private val spec = TableSpec(TableSize.NINE_FT)
    private val r = spec.ballRadius

    private fun layout(vararg b: Pair<Int, Vec2>) = TableLayout(b.map { Ball(it.first, it.second) })

    @Test fun ghostBallIsTwoRadiiBehindObjectBall() {
        val obj = Vec2(400.0, 400.0)
        val ghost = AimEngine.ghostBallPosition(obj, Vec2(0.0, 0.0), r)!!
        assertEquals(2 * r, ghost.distanceTo(obj), 1e-9)
        // Ghost, object ball and pocket are collinear, ghost on the far side from the pocket.
        val toPocket = (Vec2(0.0, 0.0) - obj).normalized()
        assertTrue(((obj - ghost).normalized()).approxEquals(toPocket, 1e-9))
        assertNull(AimEngine.ghostBallPosition(obj, obj, r))
    }

    @Test fun straightShotHasZeroCut() {
        val obj = Vec2(400.0, 400.0)
        val cue = Vec2(800.0, 800.0)
        val g = AimEngine.analyze(spec, layout(0 to cue, 1 to obj), 1, PocketId.TOP_LEFT)!!
        assertEquals(0.0, g.cutAngleDeg, 1e-6)
        assertTrue(g.isPossible)
        assertEquals(1.0, g.ballFullness, 1e-9)
        assertEquals(Vec2.ZERO, g.tangentDirection)
        // Contact point is on the object ball surface facing away from the pocket.
        assertEquals(r, g.contactPoint.distanceTo(obj), 1e-9)
    }

    @Test fun cutAngleMatchesConstruction() {
        for (cut in listOf(10.0, 30.0, 45.0, 60.0)) {
            val obj = Vec2(500.0, 600.0)
            val cue = Scenarios.cutSetup(spec, obj, PocketId.TOP_LEFT, cut, 0.2)
            val g = AimEngine.analyze(spec, layout(0 to cue, 1 to obj), 1, PocketId.TOP_LEFT)!!
            assertEquals(cut, g.cutAngleDeg, 1e-6)
            // Half-ball hit at 30°: aim offset equals one ball radius.
            if (cut == 30.0) assertEquals(r, g.aimOffsetMm, 1e-6)
            // Tangent line (stun) is perpendicular to the object-ball path.
            assertEquals(0.0, g.tangentDirection dot g.objectDirection, 1e-9)
            assertTrue((g.tangentDirection dot g.aimDirection) > 0)
        }
    }

    @Test fun blockedPathsAreDetected() {
        val obj = Vec2(400.0, 400.0)
        val cue = Vec2(800.0, 800.0)
        val blocker = Vec2(200.0, 200.0) // on the object → pocket line
        val g = AimEngine.analyze(spec, layout(0 to cue, 1 to obj, 2 to blocker), 1, PocketId.TOP_LEFT)!!
        assertTrue(ShotIssue.OBJECT_PATH_BLOCKED in g.issues)
        assertEquals(listOf(2), g.objectBlockers)
        val g2 = AimEngine.analyze(spec, layout(0 to cue, 1 to obj, 3 to Vec2(600.0, 600.0)), 1, PocketId.TOP_LEFT)!!
        assertTrue(ShotIssue.CUE_PATH_BLOCKED in g2.issues)
        assertFalse(g2.isPossible)
    }

    @Test fun impossibleGeometryAndEdgeCases() {
        // Cue ball on the far side of the object ball relative to the cut: > 90°.
        val obj = Vec2(400.0, 400.0)
        val g = AimEngine.analyze(spec, layout(0 to Vec2(200.0, 150.0), 1 to obj), 1, PocketId.TOP_LEFT)!!
        assertTrue(ShotIssue.CUT_TOO_THIN in g.issues)
        // Overlapping balls.
        val g2 = AimEngine.analyze(spec, layout(0 to Vec2(400.0, 420.0), 1 to obj), 1, PocketId.BOTTOM_RIGHT)!!
        assertTrue(ShotIssue.BALLS_OVERLAPPING in g2.issues)
        // Invalid coordinates.
        val g3 = AimEngine.analyze(spec, Vec2(-50.0, 100.0), obj, 1, spec.pocket(PocketId.TOP_LEFT), emptyList())!!
        assertTrue(ShotIssue.INVALID_COORDINATES in g3.issues)
        // Missing balls.
        assertNull(AimEngine.analyze(spec, layout(1 to obj), 1, PocketId.TOP_LEFT))
        assertNull(AimEngine.analyze(spec, layout(0 to obj), 0, PocketId.TOP_LEFT))
    }

    @Test fun ballFrozenOnCushionGhostOffTable() {
        // Object ball frozen on the top rail, aiming at the bottom-left pocket: ghost ball would sit in the cushion.
        val obj = Vec2(600.0, spec.minY)
        val g = AimEngine.analyze(spec, layout(0 to Vec2(600.0, 900.0), 1 to obj), 1, PocketId.TOP_RIGHT)!!
        // Shooting along the rail toward the corner is fine (ghost stays on table).
        assertFalse(ShotIssue.GHOST_OFF_TABLE in g.issues)
        val g2 = AimEngine.analyze(spec, layout(0 to Vec2(600.0, 900.0), 1 to Vec2(600.0, spec.minY + 5)), 1, PocketId.BOTTOM_LEFT)!!
        assertTrue(ShotIssue.GHOST_OFF_TABLE in g2.issues)
    }

    @Test fun steepSidePocketApproachRejected() {
        val obj = Vec2(300.0, spec.length / 2 - 900) // approach ≈ 71° from the pocket axis
        val g = AimEngine.analyze(spec, layout(0 to Vec2(600.0, 200.0), 1 to obj), 1, PocketId.MIDDLE_LEFT)!!
        assertTrue(g.pocketApproachDeg > AimEngine.SIDE_POCKET_MAX_APPROACH_DEG)
        assertTrue(ShotIssue.POCKET_ANGLE_TOO_STEEP in g.issues)
    }

    @Test fun manualAimTraceFindsFirstBallAndPocket() {
        val obj = Vec2(400.0, 400.0)
        val cue = Vec2(800.0, 800.0)
        val l = layout(0 to cue, 1 to obj)
        val trace = AimEngine.traceAim(spec, l, obj - cue)!!
        assertEquals(1, trace.hitBallId)
        assertEquals(0.0, trace.cutAngleDeg!!, 1e-6)
        assertEquals(PocketId.TOP_LEFT, trace.pottedInto)
        // Aim away from all balls: no hit, contact on cushion line.
        val miss = AimEngine.traceAim(spec, l, Vec2(1.0, 0.0))!!
        assertNull(miss.hitBallId)
        assertEquals(spec.maxX, miss.cueContact.x, 1e-6)
        assertNull(AimEngine.traceAim(spec, l, Vec2.ZERO))
    }

    @Test fun layoutMoveBallPreventsOverlapAndClamps() {
        val l = layout(0 to Vec2(500.0, 500.0), 1 to Vec2(600.0, 500.0))
        val moved = l.moveBall(spec, 0, Vec2(590.0, 500.0))
        assertTrue(moved.ball(0)!!.position.distanceTo(Vec2(600.0, 500.0)) >= 2 * r - 0.01)
        val clamped = l.moveBall(spec, 0, Vec2(-100.0, 99999.0))
        assertTrue(spec.isValidCoordinate(clamped.ball(0)!!.position))
        val unchanged = l.moveBall(spec, 0, Vec2(Double.NaN, 1.0))
        assertEquals(l, unchanged)
    }

    @Test fun layoutEncodingRoundTrip() {
        val l = TableLayout.standardRack(spec)
        assertEquals(16, l.balls.size)
        assertTrue(l.overlappingPairs(r).isEmpty())
        val decoded = TableLayout.decode(l.encode())
        assertEquals(16, decoded.balls.size)
        for (b in l.balls) assertTrue(decoded.ball(b.id)!!.position.approxEquals(b.position, 0.01))
        assertEquals(TableLayout.EMPTY, TableLayout.decode("garbage"))
        assertEquals(1, TableLayout.decode("0:1:2;0:3:4;x:1:1;99:1:1").balls.size)
    }

    @Test fun findFreeSpotAvoidsBalls() {
        val l = TableLayout.standardRack(spec)
        val p = l.findFreeSpot(spec, spec.footSpot)
        assertNotNull(p)
        assertTrue(l.balls.all { it.position.distanceTo(p!!) >= 2 * r })
    }
}
