package com.poolaim.assistant.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VectorGeometryTest {
    private val eps = 1e-9

    @Test fun addSubtractScale() {
        val a = Vec2(1.0, 2.0); val b = Vec2(3.0, -4.0)
        assertEquals(Vec2(4.0, -2.0), a + b)
        assertEquals(Vec2(-2.0, 6.0), a - b)
        assertEquals(Vec2(2.0, 4.0), a * 2.0)
        assertEquals(Vec2(-1.0, -2.0), -a)
    }

    @Test fun dotCrossLength() {
        assertEquals(-5.0, Vec2(1.0, 2.0) dot Vec2(3.0, -4.0), eps)
        assertEquals(1.0, Vec2(1.0, 0.0) cross Vec2(0.0, 1.0), eps)
        assertEquals(5.0, Vec2(3.0, 4.0).length(), eps)
        assertEquals(5.0, Vec2(0.0, 0.0).distanceTo(Vec2(3.0, 4.0)), eps)
    }

    @Test fun normalizeHandlesZeroVector() {
        val n = Vec2(3.0, 4.0).normalized()
        assertEquals(1.0, n.length(), eps)
        assertEquals(Vec2.ZERO, Vec2.ZERO.normalized())
        assertNull(Vec2(1e-12, 0.0).normalizedOrNull())
        assertNull(Vec2(Double.NaN, 1.0).normalizedOrNull())
    }

    @Test fun angles() {
        assertEquals(90.0, angleBetween(Vec2(1.0, 0.0), Vec2(0.0, 5.0)).toDegrees(), 1e-9)
        assertEquals(180.0, angleBetween(Vec2(1.0, 0.0), Vec2(-2.0, 0.0)).toDegrees(), 1e-9)
        assertEquals(0.0, angleBetween(Vec2.ZERO, Vec2(1.0, 0.0)), eps)
        assertEquals(45.0, angleBetween(Vec2(1.0, 0.0), Vec2(1.0, 1.0)).toDegrees(), 1e-9)
    }

    @Test fun rightOfInScreenCoordinates() {
        // Heading up the screen (−y), the right-hand side is +x.
        assertEquals(Vec2(1.0, 0.0), Vec2(0.0, -1.0).rightOf())
        assertEquals(Vec2(-0.0, 1.0), Vec2(1.0, 0.0).rightOf())
    }

    @Test fun lineIntersection() {
        val p = Geometry.lineIntersection(Vec2(0.0, 0.0), Vec2(2.0, 2.0), Vec2(0.0, 2.0), Vec2(2.0, 0.0))
        assertNotNull(p); assertTrue(p!!.approxEquals(Vec2(1.0, 1.0)))
        assertNull(Geometry.lineIntersection(Vec2(0.0, 0.0), Vec2(1.0, 0.0), Vec2(0.0, 1.0), Vec2(1.0, 1.0)))
        assertNull(Geometry.segmentIntersection(Vec2(0.0, 0.0), Vec2(1.0, 0.0), Vec2(2.0, -1.0), Vec2(2.0, 1.0)))
    }

    @Test fun rayCircle() {
        val t = Geometry.rayCircleIntersection(Vec2(0.0, 0.0), Vec2(1.0, 0.0), Vec2(10.0, 0.0), 2.0)
        assertEquals(8.0, t!!, eps)
        assertNull(Geometry.rayCircleIntersection(Vec2(0.0, 0.0), Vec2(-1.0, 0.0), Vec2(10.0, 0.0), 2.0))
        assertNull(Geometry.rayCircleIntersection(Vec2(0.0, 0.0), Vec2(1.0, 0.0), Vec2(10.0, 5.0), 2.0))
        assertEquals(0.0, Geometry.rayCircleIntersection(Vec2(10.0, 0.5), Vec2(1.0, 0.0), Vec2(10.0, 0.0), 2.0)!!, eps)
        assertNull(Geometry.rayCircleIntersection(Vec2(0.0, 0.0), Vec2.ZERO, Vec2(10.0, 0.0), 2.0))
    }

    @Test fun circleCollisionAndSegmentDistance() {
        assertTrue(Geometry.circlesOverlap(Vec2(0.0, 0.0), 1.0, Vec2(1.5, 0.0), 1.0))
        assertFalse(Geometry.circlesOverlap(Vec2(0.0, 0.0), 1.0, Vec2(2.0, 0.0), 1.0))
        assertEquals(1.0, Geometry.pointSegmentDistance(Vec2(5.0, 1.0), Vec2(0.0, 0.0), Vec2(10.0, 0.0)), eps)
        assertEquals(5.0, Geometry.pointSegmentDistance(Vec2(-3.0, 4.0), Vec2(0.0, 0.0), Vec2(10.0, 0.0)), eps)
        assertTrue(Geometry.pathBlockedBy(Vec2(0.0, 0.0), Vec2(100.0, 0.0), Vec2(50.0, 30.0), 57.15))
        assertFalse(Geometry.pathBlockedBy(Vec2(0.0, 0.0), Vec2(100.0, 0.0), Vec2(50.0, 60.0), 57.15))
    }

    @Test fun cushionReflection() {
        val v = Geometry.reflect(Vec2(1.0, -1.0), Vec2(0.0, 1.0))
        assertTrue(v.approxEquals(Vec2(1.0, 1.0)))
        // Reflection preserves speed and the angle to the normal.
        val inV = Vec2(3.0, -4.0)
        val out = Geometry.reflect(inV, Vec2(0.0, 2.0))
        assertEquals(inV.length(), out.length(), eps)
        assertEquals(Vec2(1.0, 1.0), Geometry.mirrorX(Vec2(-1.0, 1.0), 0.0))
        assertEquals(Vec2(1.0, 4.0), Geometry.mirrorY(Vec2(1.0, -2.0), 1.0))
    }

    @Test fun homographyMapsCornersAndInterior() {
        val src = listOf(Vec2(100.0, 50.0), Vec2(900.0, 80.0), Vec2(950.0, 1900.0), Vec2(60.0, 1850.0))
        val dst = listOf(Vec2(0.0, 0.0), Vec2(1270.0, 0.0), Vec2(1270.0, 2540.0), Vec2(0.0, 2540.0))
        val h = Homography.fromPoints(src, dst)!!
        for (i in 0 until 4) assertTrue(h.map(src[i])!!.approxEquals(dst[i], 1e-4))
        val identity = Homography.fromPoints(dst, dst)!!
        assertTrue(identity.map(Vec2(500.0, 700.0))!!.approxEquals(Vec2(500.0, 700.0), 1e-6))
        // Degenerate: all points collinear
        assertNull(Homography.fromPoints(List(4) { Vec2(it.toDouble(), it.toDouble()) }, dst))
    }
}
