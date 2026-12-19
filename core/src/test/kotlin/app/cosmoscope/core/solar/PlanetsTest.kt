package app.cosmoscope.core.solar

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlanetsTest {
    private val jd = 2_461_383.0          // 2026-12-08 12:00 UTC = epoch millis 1796731200000

    // Reference values from an independent Python port of the JPL formulae (checked there against Meeus's Venus example and against the Sun from SunMoon).
    @Test fun matchesPythonReference() {
        val ref = mapOf(
            "Mercury" to Triple(240.96732145, -20.09028935, 1.32909449),
            "Venus" to Triple(211.05304353, -10.15649685, 0.47861580),
            "Mars" to Triple(156.98388676, 12.33095557, 1.11191862),
            "Jupiter" to Triple(149.16070553, 13.41593284, 4.91787547),
            "Saturn" to Triple(8.02041078, 0.68047009, 9.00745786),
            "Uranus" to Triple(60.74440260, 20.56724311, 18.46359248),
            "Neptune" to Triple(1.68337633, -0.78930557, 29.60279251),
        )
        for ((n, r) in ref) {
            val (ra, dec, d) = Planets.geocentric(n, jd)
            assertEquals(r.first, ra, 1e-6, n); assertEquals(r.second, dec, 1e-6, n); assertEquals(r.third, d, 1e-6, n)
        }
    }
    // Meeus example 33.a, Venus 1992-12-20 0h TD: apparent RA 21h04m41.454s, Dec -18 53' 16.84", distance 0.910845 au.
    // Ours is mean J2000, Meeus's is of date (7 years of precession: about 0.10 deg in RA, 0.03 deg in Dec), so compare loosely.
    @Test fun venusNearMeeusExample() {
        val (ra, dec, d) = Planets.geocentric("Venus", 2_448_976.5)
        assertTrue(abs(ra - 316.1727) < 0.15, "ra $ra"); assertTrue(abs(dec + 18.8880) < 0.05, "dec $dec"); assertEquals(0.910845, d, 0.001)
    }
    @Test fun sunFromEarthAgreesWithSunFormula() {
        val e = Planets.heliocentric("Earth", jd)
        val eps = Math.toRadians(23.43928)
        val x = -e[0]; val y = -e[1]; val z = -e[2]
        val ra = (Math.toDegrees(kotlin.math.atan2(kotlin.math.cos(eps) * y - kotlin.math.sin(eps) * z, x)) + 360) % 360
        val s = SunMoon.sunEquatorial(jd)
        assertTrue(abs(ra - s.first) < 0.02)
    }
    @Test fun sevenPlanetsInRangeNoneOutside() {
        assertEquals(listOf("Mercury", "Venus", "Mars", "Jupiter", "Saturn", "Uranus", "Neptune"), Planets.at(1_796_731_200_000L).map { it.name })
        assertTrue(Planets.at(-8_000_000_000_000L).isEmpty())          // year ~1716: outside 1800-2050
        assertTrue(Planets.at(3_000_000_000_000L).isEmpty())           // year ~2065
    }
    // Python port: Venus 1992-12-20 0.64656 (Meeus 41.a gives 0.647); 2026-12-08 Mercury 0.92755, Venus 0.33705, Mars 0.90316.
    @Test fun litFraction() {
        assertEquals(0.64656, Planets.illuminatedFraction("Venus", 2_448_976.5), 1e-4)
        assertEquals(0.92755, Planets.illuminatedFraction("Mercury", jd), 1e-4)
        assertEquals(0.33705, Planets.illuminatedFraction("Venus", jd), 1e-4)
        assertEquals(0.90316, Planets.illuminatedFraction("Mars", jd), 1e-4)
    }
}
