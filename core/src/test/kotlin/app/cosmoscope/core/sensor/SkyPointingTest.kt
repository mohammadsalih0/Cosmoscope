package app.cosmoscope.core.sensor

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SkyPointingTest {
    private val j2000 = 2_451_545.0
    private fun angDiff(a: Double, b: Double): Double { val d = ((a - b) % 360.0 + 540.0) % 360.0 - 180.0; return abs(d) }

    @Test fun julianDateOfUnixEpochAndJ2000() {
        assertEquals(2_440_587.5, SkyPointing.julianDate(0), 1e-9)
        assertEquals(j2000, SkyPointing.julianDate(946_728_000_000L), 1e-6)   // 2000-01-01 12:00 UTC
    }
    @Test fun gmstAtJ2000() {
        assertEquals(280.46061837, SkyPointing.gmstDeg(j2000), 1e-6)
    }
    @Test fun zenithIsLstAndLatitude() {
        val p = SkyPointing.toRaDec(90.0, 0.0, 50.0, 10.0, j2000)
        assertTrue(angDiff(p.raDeg, 290.46061837) < 1e-6, "ra ${p.raDeg}")
        assertEquals(50.0, p.decDeg, 1e-9)
    }
    @Test fun northHorizonAndEastHorizon() {
        val n = SkyPointing.toRaDec(0.0, 0.0, 50.0, 10.0, j2000)
        assertEquals(40.0, n.decDeg, 1e-9); assertTrue(angDiff(n.raDeg, 110.46061837) < 1e-6, "ra ${n.raDeg}")
        val e = SkyPointing.toRaDec(0.0, 90.0, 50.0, 10.0, j2000)
        assertEquals(0.0, e.decDeg, 1e-9); assertTrue(angDiff(e.raDeg, 20.46061837) < 1e-6, "ra ${e.raDeg}")
    }
    @Test fun celestialPoleHeightEqualsLatitude() {
        val p = SkyPointing.toRaDec(35.0, 0.0, 35.0, 0.0, j2000)       // looking north at altitude = latitude
        assertEquals(90.0, p.decDeg, 1e-6)
    }
    @Test fun uprightPhoneFacingNorthPointsNorthOnHorizon() {
        val r = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0, -1.0, 0.0, 1.0, 0.0)   // x->East, y->Up, z->South
        val (alt, az) = SkyPointing.altAz(SkyPointing.backDirection(r))
        assertEquals(0.0, alt, 1e-9); assertEquals(0.0, az, 1e-9)
    }
    @Test fun phoneLyingFlatFacesDown() {
        val id = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)
        assertEquals(-90.0, SkyPointing.altAz(SkyPointing.backDirection(id)).first, 1e-9)
    }
    @Test fun declinationShiftsAzimuth() {
        val dir = doubleArrayOf(0.0, 1.0, 0.0)                         // magnetic north, horizon
        val a = SkyPointing.pointing(dir, 0.0, 50.0, 0.0, 946_728_000_000L)
        val b = SkyPointing.pointing(dir, 90.0, 50.0, 0.0, 946_728_000_000L)   // true az = 90 (east)
        assertEquals(40.0, a.decDeg, 1e-9); assertEquals(0.0, b.decDeg, 1e-9)
    }
    @Test fun smootherConvergesAndHasNoWrapJump() {
        val s = DirectionSmoother(0.5)
        s.update(doubleArrayOf(0.0, 1.0, 0.0))
        var d = doubleArrayOf(0.0, 1.0, 0.0)
        repeat(30) { d = s.update(doubleArrayOf(1.0, 0.0, 0.0)) }
        assertEquals(1.0, d[0], 1e-6)
        val s2 = DirectionSmoother(0.5)
        s2.update(doubleArrayOf(-0.01, 1.0, 0.0))                       // az ~359.4
        val m = s2.update(doubleArrayOf(0.01, 1.0, 0.0))                // az ~0.6
        assertTrue(abs(SkyPointing.altAz(m).second.let { if (it > 180) it - 360 else it }) < 0.1)
    }

    // Expected values computed in Python with the same geometry (north pole direction projected on the view plane).
    @Test fun rollIsZeroFacingNorthUpright() {
        assertEquals(0.0, SkyPointing.rollDeg(doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0), 50.0, 0.0), 1e-9)
    }
    @Test fun rollFacingEastIsMinus90PlusLatitude() {
        assertEquals(-40.0, SkyPointing.rollDeg(doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0), 50.0, 0.0), 1e-9)
    }
    @Test fun rollWhenPhoneTurnedClockwise90() {
        assertEquals(-90.0, SkyPointing.rollDeg(doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(1.0, 0.0, 0.0), 50.0, 0.0), 1e-9)
    }
    @Test fun rollIncludesDeclination() {
        assertEquals(-8.290120, SkyPointing.rollDeg(doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0), 50.0, 10.0), 1e-5)
    }
    @Test fun rollUndefinedAtThePoleReturnsZero() {
        // looking straight at the north pole from latitude 50 (alt 50, az 0)
        val d = doubleArrayOf(0.0, Math.cos(Math.toRadians(50.0)), Math.sin(Math.toRadians(50.0)))
        assertEquals(0.0, SkyPointing.rollDeg(d, doubleArrayOf(0.0, 0.0, 1.0), 50.0, 0.0), 1e-9)
    }
    @Test fun screenUpFollowsDisplayRotation() {
        val r = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0, -1.0, 0.0, 1.0, 0.0)   // x->East, y->Up, z->South
        assertEquals(listOf(0.0, 0.0, 1.0), SkyPointing.screenUp(r, 0).toList())
        assertEquals(listOf(-1.0, 0.0, 0.0), SkyPointing.screenUp(r, 90).map { if (it == 0.0) 0.0 else it })
        assertEquals(listOf(0.0, 0.0, -1.0), SkyPointing.screenUp(r, 180).map { if (it == 0.0) 0.0 else it })
        assertEquals(listOf(1.0, 0.0, 0.0), SkyPointing.screenUp(r, 270).toList())
    }
    @Test fun coverScale() {
        assertEquals(1.0, SkyPointing.rotationCoverScale(0.0, 2.0, 1.0), 1e-12)
        assertEquals(2.0, SkyPointing.rotationCoverScale(90.0, 2.0, 1.0), 1e-12)
        assertEquals(1.0, SkyPointing.rotationCoverScale(90.0, 1.0, 1.0), 1e-12)
        assertEquals(1.49278, SkyPointing.rotationCoverScale(45.0, 1200.0, 1080.0), 1e-4)
    }
}
