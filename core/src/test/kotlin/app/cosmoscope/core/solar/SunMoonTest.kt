package app.cosmoscope.core.solar

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SunMoonTest {
    // Meeus example 25.a: 1992-10-13 0h TD (JD 2448908.5): apparent RA 198.38083, Dec -7.78507. Expected values from the book.
    @Test fun sunMatchesMeeusExample() {
        val (lam, eps) = SunMoon.sunApparentOfDate(2_448_908.5)
        val (ra, dec) = SunMoon.equatorial(lam, 0.0, eps)
        assertEquals(198.38083, ra, 2e-4); assertEquals(-7.78507, dec, 2e-4)
    }
    // Meeus example 47.a: 1992-04-12 0h TD (JD 2448724.5): lon 133.167265, lat -3.229126. The low-precision series is only good to ~0.3 deg.
    @Test fun moonNearMeeusExample() {
        val (lon, lat) = SunMoon.moonEclipticOfDate(2_448_724.5)
        assertTrue(abs(lon - 133.167265) < 0.3, "lon $lon"); assertTrue(abs(lat + 3.229126) < 0.3, "lat $lat")
    }
    @Test fun sunAtJ2000() {                    // 2000-01-01 12:00: RA about 281.29 deg, Dec about -23.03 deg
        val (ra, dec) = SunMoon.sunEquatorial(2_451_545.0)
        assertEquals(281.287, ra, 0.02); assertEquals(-23.034, dec, 0.02)
    }
    @Test fun moonPhases() {                    // new moon 2000-01-06 18:14 UTC, first quarter 01-14 13:34, full 01-21 04:40
        fun lit(y: Long) = SunMoon.at(y)[1].litFraction!!
        assertTrue(lit(947_182_440_000L) < 0.01)                       // 2000-01-06T18:14Z
        assertEquals(0.5, lit(947_856_840_000L), 0.03)                 // 2000-01-14T13:34Z
        assertTrue(lit(948_429_600_000L) > 0.99)                       // 2000-01-21T04:40Z
    }
    @Test fun returnsSunThenMoon() {
        val l = SunMoon.at(0L)
        assertEquals(listOf("Sun", "Moon"), l.map { it.name })
        assertTrue(l[0].litFraction == null && l[1].litFraction != null)
    }
}
