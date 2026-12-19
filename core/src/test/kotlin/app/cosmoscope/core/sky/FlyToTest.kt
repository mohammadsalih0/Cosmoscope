package app.cosmoscope.core.sky

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FlyToTest {
    private val start = SkyCamera(83.82, -5.39, 40.0)

    @Test fun endpointsAreExact() {
        val f = FlyTo(start, SkyPoint(10.68, 41.27), 3.0)
        val a = f.cameraAt(0.0)
        val b = f.cameraAt(1.0)
        assertEquals(83.82, a.raDeg, 1e-6); assertEquals(-5.39, a.decDeg, 1e-6); assertEquals(40.0, a.fovDeg, 1e-6)
        assertEquals(10.68, b.raDeg, 1e-6); assertEquals(41.27, b.decDeg, 1e-6); assertEquals(3.0, b.fovDeg, 1e-9)
    }

    @Test fun longTripPullsBackMidFlight() {
        val mid = FlyTo(start, SkyPoint(10.68, 41.27), 3.0).cameraAt(0.5).fovDeg
        assertTrue(mid > 40.0 && mid <= SkyCamera.MAX_FOV, "mid fov $mid")
    }

    @Test fun shortTripDoesNotZoomOut() {
        val f = FlyTo(SkyCamera(10.0, 10.0, 5.0), SkyPoint(10.1, 10.0), 5.0)
        assertTrue(f.cameraAt(0.5).fovDeg < 5.1)
    }

    @Test fun staysOnTheGreatCircle() {
        val f = FlyTo(SkyCamera(0.0, 0.0, 30.0), SkyPoint(90.0, 0.0), 30.0) // equator -> equator
        for (i in 0..10) assertEquals(0.0, f.cameraAt(i / 10.0).decDeg, 1e-9)
    }

    @Test fun wrapsRaTheShortWay() {
        val mid = FlyTo(SkyCamera(350.0, 0.0, 30.0), SkyPoint(10.0, 0.0), 30.0).cameraAt(0.5).raDeg
        assertTrue(mid > 355.0 || mid < 5.0, "went the long way: $mid")
    }

    @Test fun zeroDistanceStillInterpolatesZoom() {
        val c = FlyTo(start, SkyPoint(start.raDeg, start.decDeg), 10.0).cameraAt(0.5)
        assertEquals(start.raDeg, c.raDeg, 1e-6)
        assertTrue(c.fovDeg in 10.0..40.001, "fov ${c.fovDeg}")
    }

    @Test fun antipodalDoesNotProduceNaN() {
        val f = FlyTo(SkyCamera(0.0, 0.0, 30.0), SkyPoint(180.0, 0.0), 30.0)
        for (i in 0..10) {
            val c = f.cameraAt(i / 10.0)
            assertTrue(!c.raDeg.isNaN() && !c.decDeg.isNaN() && !c.fovDeg.isNaN())
        }
    }

    @Test fun durationScalesWithDistance() {
        val near = FlyTo(start, SkyPoint(start.raDeg + 1, start.decDeg), 40.0).suggestedDurationMs
        val far = FlyTo(start, SkyPoint(start.raDeg + 180, -start.decDeg), 40.0).suggestedDurationMs
        assertTrue(near < far)
    }
}
