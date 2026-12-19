package app.cosmoscope.core.solar

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Mercury to Neptune from the JPL "Approximate Positions of the Planets" Keplerian elements, Table 1 (valid 1800 AD to 2050 AD,
 * mean ecliptic and equinox of J2000; E.M. Standish and J.G. Williams). Numbers copied from the page the user saved
 * (ssd.jpl.nasa.gov/planets/approx_pos.html). Stated errors in heliocentric longitude: 15" (Mercury) to 600" (Saturn).
 * The Earth is taken as the Earth-Moon barycentre (a few thousand km off). No light-time or aberration correction (a few hundredths of a degree at most).
 * Outside 1800 to 2050 the elements are not valid, so no planets are returned there.
 */
object Planets {
    private const val D2R = PI / 180.0
    private const val EPS = 23.43928 * D2R

    /** a, e, I, L, long.peri, long.node, then their rates per Julian century. Units: au, -, deg, deg, deg, deg. */
    private class Elements(val v: DoubleArray, val rate: DoubleArray)

    private val table: Map<String, Elements> = linkedMapOf(
        "Mercury" to Elements(
            doubleArrayOf(0.38709927, 0.20563593, 7.00497902, 252.25032350, 77.45779628, 48.33076593),
            doubleArrayOf(0.00000037, 0.00001906, -0.00594749, 149472.67411175, 0.16047689, -0.12534081)),
        "Venus" to Elements(
            doubleArrayOf(0.72333566, 0.00677672, 3.39467605, 181.97909950, 131.60246718, 76.67984255),
            doubleArrayOf(0.00000390, -0.00004107, -0.00078890, 58517.81538729, 0.00268329, -0.27769418)),
        "Earth" to Elements(
            doubleArrayOf(1.00000261, 0.01671123, -0.00001531, 100.46457166, 102.93768193, 0.0),
            doubleArrayOf(0.00000562, -0.00004392, -0.01294668, 35999.37244981, 0.32327364, 0.0)),
        "Mars" to Elements(
            doubleArrayOf(1.52371034, 0.09339410, 1.84969142, -4.55343205, -23.94362959, 49.55953891),
            doubleArrayOf(0.00001847, 0.00007882, -0.00813131, 19140.30268499, 0.44441088, -0.29257343)),
        "Jupiter" to Elements(
            doubleArrayOf(5.20288700, 0.04838624, 1.30439695, 34.39644051, 14.72847983, 100.47390909),
            doubleArrayOf(-0.00011607, -0.00013253, -0.00183714, 3034.74612775, 0.21252668, 0.20469106)),
        "Saturn" to Elements(
            doubleArrayOf(9.53667594, 0.05386179, 2.48599187, 49.95424423, 92.59887831, 113.66242448),
            doubleArrayOf(-0.00125060, -0.00050991, 0.00193609, 1222.49362201, -0.41897216, -0.28867794)),
        "Uranus" to Elements(
            doubleArrayOf(19.18916464, 0.04725744, 0.77263783, 313.23810451, 170.95427630, 74.01692503),
            doubleArrayOf(-0.00196176, -0.00004397, -0.00242939, 428.48202785, 0.40805281, 0.04240589)),
        "Neptune" to Elements(
            doubleArrayOf(30.06992276, 0.00859048, 1.77004347, -55.12002969, 44.96476227, 131.78422574),
            doubleArrayOf(0.00026291, 0.00005105, 0.00035372, 218.45945325, -0.32241464, -0.00508664)),
    )

    val names: List<String> = table.keys.filter { it != "Earth" }

    private const val JD_1800 = 2_378_496.5     // 1800-01-01
    private const val JD_2050 = 2_469_807.5     // 2050-01-01

    /** The seven planets (Earth excluded) in the sky at [epochMillis], or an empty list outside the valid years. */
    fun at(epochMillis: Long): List<SkyBody> {
        val jd = SunMoon.julianDate(epochMillis)
        if (jd < JD_1800 || jd > JD_2050) return emptyList()
        return names.map { n ->
            val (ra, dec, d) = geocentric(n, jd)
            SkyBody(n, ra, dec, litFraction = illuminatedFraction(n, jd), distanceAu = d)
        }
    }

    /** Lit part of the disc as seen from Earth, 0..1: (1 + cos i) / 2 with i the Sun-planet-Earth angle (checked against Meeus ch. 41, Venus 1992-12-20: 0.647). */
    internal fun illuminatedFraction(name: String, jd: Double): Double {
        val p = heliocentric(name, jd); val e = heliocentric("Earth", jd)
        val r = sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2])
        val rE = sqrt(e[0] * e[0] + e[1] * e[1] + e[2] * e[2])
        val dx = p[0] - e[0]; val dy = p[1] - e[1]; val dz = p[2] - e[2]
        val d = sqrt(dx * dx + dy * dy + dz * dz)
        val c = ((r * r + d * d - rE * rE) / (2.0 * r * d)).coerceIn(-1.0, 1.0)
        return (1.0 + c) / 2.0
    }

    /** Geocentric equatorial J2000: RA degrees, Dec degrees, distance au. */
    internal fun geocentric(name: String, jd: Double): Triple<Double, Double, Double> {
        val p = heliocentric(name, jd)
        val e = heliocentric("Earth", jd)
        val x = p[0] - e[0]; val y = p[1] - e[1]; val z = p[2] - e[2]
        val ye = cos(EPS) * y - sin(EPS) * z
        val ze = sin(EPS) * y + cos(EPS) * z
        val ra = ((Math.toDegrees(atan2(ye, x)) % 360.0) + 360.0) % 360.0
        val dec = Math.toDegrees(atan2(ze, hypot(x, ye)))
        return Triple(ra, dec, sqrt(x * x + y * y + z * z))
    }

    /** Heliocentric ecliptic J2000 position, au. */
    internal fun heliocentric(name: String, jd: Double): DoubleArray {
        val el = table.getValue(name)
        val t = (jd - 2_451_545.0) / 36_525.0
        val a = el.v[0] + el.rate[0] * t
        val e = el.v[1] + el.rate[1] * t
        val inc = (el.v[2] + el.rate[2] * t) * D2R
        val l = el.v[3] + el.rate[3] * t
        val peri = el.v[4] + el.rate[4] * t
        val node = el.v[5] + el.rate[5] * t
        val w = (peri - node) * D2R
        val om = node * D2R
        val m = (((l - peri) + 180.0) % 360.0 + 360.0) % 360.0 - 180.0          // mean anomaly, -180..180 deg
        val eStar = 180.0 / PI * e
        var ea = m + eStar * sin(m * D2R)                                         // eccentric anomaly, degrees
        for (i in 0 until 50) {
            val dM = m - (ea - eStar * sin(ea * D2R))
            val dE = dM / (1.0 - e * cos(ea * D2R))
            ea += dE
            if (abs(dE) < 1e-9) break
        }
        val er = ea * D2R
        val xp = a * (cos(er) - e)
        val yp = a * sqrt(1.0 - e * e) * sin(er)
        val cw = cos(w); val sw = sin(w); val co = cos(om); val so = sin(om); val ci = cos(inc); val si = sin(inc)
        return doubleArrayOf(
            (cw * co - sw * so * ci) * xp + (-sw * co - cw * so * ci) * yp,
            (cw * so + sw * co * ci) * xp + (-sw * so + cw * co * ci) * yp,
            (sw * si) * xp + (cw * si) * yp,
        )
    }
}
