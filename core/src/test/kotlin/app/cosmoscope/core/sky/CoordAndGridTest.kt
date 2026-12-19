package app.cosmoscope.core.sky

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CoordAndGridTest {
    @Test fun formatsM31() {
        assertEquals("00h 42m 44.3s", CoordFormat.ra(10.68470833))
        assertEquals("+41° 16′ 07.5″", CoordFormat.dec(41.26875))
    }
    @Test fun roundingNeverShowsSixtySeconds() {
        assertEquals("01h 00m 00.0s", CoordFormat.ra(14.9999999))
        assertEquals("+10° 00′ 00.0″", CoordFormat.dec(9.99999999))
        assertEquals("00h 00m 00.0s", CoordFormat.ra(359.9999999)) // wraps
    }
    @Test fun negativeDecAndTinyNegative() {
        assertEquals("-05° 23′ 22.8″", CoordFormat.dec(-5.38966667))
        assertEquals("+00° 00′ 00.0″", CoordFormat.dec(-0.0000001))
    }
    @Test fun stepsFollowZoom() {
        assertEquals(10.0, SkyGrid.stepFor(40.0)); assertEquals(0.5, SkyGrid.stepFor(2.0)); assertEquals(30.0, SkyGrid.stepFor(160.0))
    }
    @Test fun gridIsBoundedEverywhere() {
        for (dec in listOf(-90.0, -89.5, -45.0, 0.0, 60.0, 89.9, 90.0)) for (fov in listOf(0.01, 0.5, 2.0, 40.0, 160.0)) {
            val lines = SkyGrid.lines(SkyCamera(123.0, dec, fov))
            assertTrue(lines.size in 1..80, "dec=$dec fov=$fov lines=${lines.size}")
            assertTrue(lines.all { l -> l.points.none { it.isNaN() } })
        }
    }
    @Test fun equatorLineExistsAndIsFlat() {
        val eq = SkyGrid.lines(SkyCamera(10.0, 0.0, 40.0)).first { !it.isRa && it.valueDeg == 0.0 }
        assertTrue((1 until eq.points.size step 2).all { eq.points[it] == 0.0 })
    }
}
