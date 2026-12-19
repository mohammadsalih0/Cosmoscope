package app.cosmoscope.core.solar

import app.cosmoscope.core.catalog.ResolvedObject
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** A solar-system body on the sky (equatorial J2000, degrees). [litFraction] is set for the Moon and the planets; [distanceAu] (from Earth) only for planets. */
data class SkyBody(val name: String, val raDeg: Double, val decDeg: Double, val litFraction: Double? = null, val distanceAu: Double? = null)

/**
 * Sun and Moon positions, pure maths. Sun: Meeus, "Astronomical Algorithms" ch. 25 (low accuracy, ~0.01 deg).
 * Moon: the Astronomical Almanac low-precision series (~0.1-0.3 deg). The Moon is GEOCENTRIC: seen from the ground it
 * can sit up to about 1 degree away (parallax); this is not corrected. Time scale: UTC is used as if it were TT (error ~1 minute of motion).
 * Results are turned from the equinox of date to J2000 by subtracting the general precession in longitude, so they match
 * the J2000 coordinates used by the sky imagery.
 */
object SunMoon {
    private const val D2R = PI / 180.0
    private const val EPS_J2000 = 23.4392911

    fun julianDate(epochMillis: Long): Double = epochMillis / 86_400_000.0 + 2_440_587.5

    fun at(epochMillis: Long): List<SkyBody> {
        val jd = julianDate(epochMillis)
        val sun = sunEquatorial(jd)
        val moon = moonEquatorial(jd)
        val elongation = angularSeparation(sun.first, sun.second, moon.first, moon.second)
        val lit = (1.0 - cos(elongation)) / 2.0
        return listOf(SkyBody("Sun", sun.first, sun.second), SkyBody("Moon", moon.first, moon.second, lit))
    }

    /** Sun's apparent ecliptic longitude of date and obliquity of date, as in Meeus 25 (used by tests). */
    internal fun sunApparentOfDate(jd: Double): Pair<Double, Double> {
        val t = (jd - 2_451_545.0) / 36_525.0
        val om = (125.04 - 1934.136 * t) * D2R
        return (sunTrueLongitude(t) - 0.00569 - 0.00478 * sin(om)) to (EPS_J2000 - 0.0130042 * t + 0.00256 * cos(om))
    }

    private fun sunTrueLongitude(t: Double): Double {
        val l0 = 280.46646 + 36000.76983 * t + 0.0003032 * t * t
        val m = (357.52911 + 35999.05029 * t - 0.0001537 * t * t) * D2R
        val c = (1.914602 - 0.004817 * t - 0.000014 * t * t) * sin(m) +
            (0.019993 - 0.000101 * t) * sin(2 * m) + 0.000289 * sin(3 * m)
        return l0 + c
    }

    internal fun sunEquatorial(jd: Double): Pair<Double, Double> {
        val t = (jd - 2_451_545.0) / 36_525.0
        return toJ2000(sunTrueLongitude(t) - 0.00569, 0.0, t)
    }

    /** Moon's ecliptic longitude (0 to 360) and latitude of date, degrees (low precision). */
    internal fun moonEclipticOfDate(jd: Double): Pair<Double, Double> {
        val t = (jd - 2_451_545.0) / 36_525.0
        fun s(a: Double, b: Double) = sin((a + b * t) * D2R)
        val lon = 218.32 + 481267.881 * t + 6.29 * s(135.0, 477198.87) - 1.27 * s(259.3, -413335.36) +
            0.66 * s(235.7, 890534.22) + 0.21 * s(269.9, 954397.74) - 0.19 * s(357.5, 35999.05) - 0.11 * s(186.5, 966404.03)
        val lat = 5.13 * s(93.3, 483202.02) + 0.28 * s(228.2, 960400.89) - 0.28 * s(318.3, 6003.15) - 0.17 * s(217.6, -407332.21)
        return (((lon % 360.0) + 360.0) % 360.0) to lat
    }

    internal fun moonEquatorial(jd: Double): Pair<Double, Double> {
        val t = (jd - 2_451_545.0) / 36_525.0
        val (lon, lat) = moonEclipticOfDate(jd)
        return toJ2000(lon, lat, t)
    }

    /** Ecliptic (longitude of date) to equatorial J2000: remove precession in longitude, then rotate by the J2000 obliquity. */
    internal fun toJ2000(lonOfDateDeg: Double, latDeg: Double, t: Double): Pair<Double, Double> {
        val precession = (5028.796195 * t + 1.1054348 * t * t) / 3600.0
        return equatorial(lonOfDateDeg - precession, latDeg, EPS_J2000)
    }

    internal fun equatorial(lonDeg: Double, latDeg: Double, epsDeg: Double): Pair<Double, Double> {
        val l = lonDeg * D2R; val e = epsDeg * D2R; val b = latDeg * D2R
        val ra = atan2(sin(l) * cos(e) - tan(b) * sin(e), cos(l))
        val dec = asin(sin(b) * cos(e) + cos(b) * sin(e) * sin(l))
        return (((ra / D2R) % 360.0) + 360.0) % 360.0 to dec / D2R
    }

    /** Angle between two directions, radians. */
    fun angularSeparation(ra1: Double, dec1: Double, ra2: Double, dec2: Double): Double {
        val a = ra1 * D2R; val b = dec1 * D2R; val c = ra2 * D2R; val d = dec2 * D2R
        return acos((sin(b) * sin(d) + cos(b) * cos(d) * cos(a - c)).coerceIn(-1.0, 1.0))
    }
}

/** The info-card form of a Sun, Moon or planet position. The Sun and Moon are about half a degree wide; the position is only right for the moment it was computed. */
fun SkyBody.toResolved(): ResolvedObject = ResolvedObject(
    name = name, raDeg = raDeg, decDeg = decDeg,
    type = if (name == "Sun" || name == "Moon") name else "Planet",
    sizeArcmin = when (name) { "Sun" -> 32.0; "Moon" -> 31.0; else -> null },
    source = buildString {
        append("Computed on this phone from the clock")
        if (name != "Sun" && name != "Moon") {
            litFraction?.let { append(" · %.0f%% lit".format(it * 100)) }
            distanceAu?.let { append(" · %.2f au from Earth".format(it)) }
        }
    },
    magnitude = if (name == "Sun") -26.7 else null,
)
