package app.cosmoscope.core.sky

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class SkyCameraTest {
    @Test fun projectUnprojectRoundTrip() {
        val cams = listOf(SkyCamera(10.0, 80.0, 20.0), SkyCamera(359.5, -40.0, 0.05), SkyCamera(83.8, -5.4, 100.0), SkyCamera(95.0, 89.89, 150.0))
        for (cam in cams) for ((px, py) in listOf(0.0 to 0.0, 540.0 to 1200.0, 1079.0 to 2399.0, 100.0 to 2000.0)) {
            val s = cam.unproject(px, py, 1080.0, 2400.0)
            val back = assertNotNull(cam.project(s.raDeg, s.decDeg, 1080.0, 2400.0))
            assertEquals(px, back.x, 1e-4); assertEquals(py, back.y, 1e-4)
        }
    }

    @Test fun centreProjectsToScreenCentre() {
        val cam = SkyCamera(120.0, 30.0, 10.0)
        val p = assertNotNull(cam.project(120.0, 30.0, 1000.0, 800.0))
        assertEquals(500.0, p.x, 1e-9); assertEquals(400.0, p.y, 1e-9)
    }

    @Test fun eastIsLeftAndNorthIsUp() {
        val cam = SkyCamera(100.0, 0.0, 10.0)
        assertEquals(true, cam.project(101.0, 0.0, 1000.0, 1000.0)!!.x < 500.0)
        assertEquals(true, cam.project(100.0, 1.0, 1000.0, 1000.0)!!.y < 500.0)
    }

    @Test fun panWrapsRaAndClampsDec() {
        val a = SkyCamera(359.9, 0.0, 10.0).panByPixels(500.0, 0.0, 1000.0)
        assertEquals(true, a.raDeg in 0.0..360.0)
        val b = SkyCamera(0.0, 89.0, 100.0).panByPixels(0.0, 5000.0, 1000.0)
        assertEquals(89.9, b.decDeg, 1e-9)
    }

    @Test fun zoomIsClamped() {
        assertEquals(SkyCamera.MIN_FOV, SkyCamera(0.0, 0.0, 1.0).zoomBy(1e9).fovDeg, 1e-12)
        assertEquals(SkyCamera.MAX_FOV, SkyCamera(0.0, 0.0, 100.0).zoomBy(1e-9).fovDeg, 1e-12)
    }

    @Test fun smallFieldMatchesPlainAngularScale() {
        // At a 2 degree field one pixel should be ~ fov/height (the tangent-plane value).
        val px = SkyCamera(10.0, 10.0, 2.0).pixelAngleRad(2000.0)
        assertEquals(Math.toRadians(2.0) / 2000.0, px, Math.toRadians(2.0) / 2000.0 * 1e-3)
    }

    @Test fun veryWideFieldStaysFiniteAndInsideBounds() {
        val cam = SkyCamera(0.0, 0.0, SkyCamera.MAX_FOV)
        // A point 80 degrees from the centre must project to a finite spot near the screen edge, not far outside.
        val p = assertNotNull(cam.project(80.0, 0.0, 1080.0, 2400.0))
        assertEquals(true, kotlin.math.abs(p.x - 540.0) < 2000.0)
    }

    @Test fun antipodeIsNotProjected() {
        assertEquals(null, SkyCamera(0.0, 0.0, 120.0).project(180.0, 0.0, 1000.0, 1000.0))
    }
}
