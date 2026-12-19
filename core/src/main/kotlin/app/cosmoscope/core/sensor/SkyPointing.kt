package app.cosmoscope.core.sensor

import app.cosmoscope.core.sky.SkyPoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Where is the back camera of a phone pointing on the celestial sphere? Pure math, no Android imports.
 * Needs: the device rotation matrix (Android's world frame: x = East, y = North, z = Up), the true-north
 * correction (magnetic declination, added by the caller to the azimuth), the observer's latitude/longitude and the time.
 * Limits: no roll (the sky camera always keeps north up), no atmospheric refraction, no precession/nutation
 * (sidereal time is mean, equinox of date vs J2000 is ignored: error under ~0.4 deg in 2026).
 */
object SkyPointing {
    private const val D2R = PI / 180.0

    fun julianDate(epochMillis: Long): Double = epochMillis / 86_400_000.0 + 2_440_587.5

    /** Greenwich mean sidereal time in degrees (IAU 1982 polynomial), 0..360. */
    fun gmstDeg(jd: Double): Double {
        val d = jd - 2_451_545.0
        val t = d / 36_525.0
        val g = 280.46061837 + 360.98564736629 * d + 0.000387933 * t * t - t * t * t / 38_710_000.0
        return norm360(g)
    }

    fun lstDeg(jd: Double, lonEastDeg: Double): Double = norm360(gmstDeg(jd) + lonEastDeg)

    /**
     * Direction the back camera looks along, in East/North/Up, from a row-major 3x3 device-to-world rotation matrix
     * (what SensorManager.getRotationMatrixFromVector fills). The back camera looks along the device's -Z axis,
     * i.e. minus the third column of the matrix. Rolling the phone around that axis does not change it.
     */
    fun backDirection(r: DoubleArray): DoubleArray {
        require(r.size == 9) { "need 9 matrix values" }
        return doubleArrayOf(-r[2], -r[5], -r[8])
    }

    /**
     * The direction of the TOP of the screen in East/North/Up for the given display rotation (0, 90, 180, 270 as
     * Surface.ROTATION_* times 90): device +Y, -X, -Y, +X. Same matrix layout as [backDirection].
     */
    fun screenUp(r: DoubleArray, rotationDeg: Int): DoubleArray {
        require(r.size == 9) { "need 9 matrix values" }
        val x = doubleArrayOf(r[0], r[3], r[6])
        val y = doubleArrayOf(r[1], r[4], r[7])
        return when (((rotationDeg % 360) + 360) % 360) {
            0 -> y
            90 -> doubleArrayOf(-x[0], -x[1], -x[2])
            180 -> doubleArrayOf(-y[0], -y[1], -y[2])
            270 -> x
            else -> throw IllegalArgumentException("rotation must be a multiple of 90")
        }
    }

    /**
     * How far to turn the north-up sky picture so it matches a head or phone that is tilted: degrees, clockwise
     * positive (Compose's rotate), 0 when it cannot be defined (looking straight at the celestial pole, or the
     * screen's up is parallel to the view direction). [dir] and [up] are in the sensor's (magnetic) East/North/Up
     * frame; [declinationDeg] converts to true north, [latDeg] gives the pole's height.
     */
    fun rollDeg(dir: DoubleArray, up: DoubleArray, latDeg: Double, declinationDeg: Double): Double {
        val d = unit(dir) ?: return 0.0
        val dotUD = up[0] * d[0] + up[1] * d[1] + up[2] * d[2]
        val u = unit(doubleArrayOf(up[0] - dotUD * d[0], up[1] - dotUD * d[1], up[2] - dotUD * d[2])) ?: return 0.0
        val right = doubleArrayOf(d[1] * u[2] - d[2] * u[1], d[2] * u[0] - d[0] * u[2], d[0] * u[1] - d[1] * u[0])
        val lat = latDeg * D2R
        val decl = declinationDeg * D2R
        val p = doubleArrayOf(-sin(decl) * cos(lat), cos(decl) * cos(lat), sin(lat))   // true north pole, sensor frame
        val pd = p[0] * d[0] + p[1] * d[1] + p[2] * d[2]
        val n = unit(doubleArrayOf(p[0] - pd * d[0], p[1] - pd * d[1], p[2] - pd * d[2])) ?: return 0.0
        return atan2(n[0] * right[0] + n[1] * right[1] + n[2] * right[2], n[0] * u[0] + n[1] * u[1] + n[2] * u[2]) / D2R
    }

    /** Zoom factor that keeps a w x h viewport fully covered by the same picture rotated by [rollDeg] about its centre. */
    fun rotationCoverScale(rollDeg: Double, w: Double, h: Double): Double {
        require(w > 0 && h > 0) { "bad size" }
        val t = abs(rollDeg * D2R)
        return abs(cos(t)) + max(h / w, w / h) * abs(sin(t))
    }

    private fun unit(v: DoubleArray): DoubleArray? {
        val n = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
        return if (n < 1e-6) null else doubleArrayOf(v[0] / n, v[1] / n, v[2] / n)
    }

    /** Altitude (deg above horizon) and azimuth (deg from north towards east, 0..360) of an ENU direction. */
    fun altAz(dir: DoubleArray): Pair<Double, Double> {
        val n = sqrt(dir[0] * dir[0] + dir[1] * dir[1] + dir[2] * dir[2])
        require(n > 1e-9) { "zero direction" }
        val alt = asin((dir[2] / n).coerceIn(-1.0, 1.0)) / D2R
        val az = norm360(atan2(dir[0], dir[1]) / D2R)
        return alt to az
    }

    /** Horizontal (alt, az from TRUE north) to equatorial for an observer at [latDeg], [lonEastDeg] at Julian date [jd]. */
    fun toRaDec(altDeg: Double, azTrueDeg: Double, latDeg: Double, lonEastDeg: Double, jd: Double): SkyPoint {
        val a = altDeg * D2R
        val az = azTrueDeg * D2R
        val phi = latDeg * D2R
        val sinDec = sin(a) * sin(phi) + cos(a) * cos(phi) * cos(az)
        val dec = asin(sinDec.coerceIn(-1.0, 1.0))
        val y = -cos(a) * sin(az)
        val x = sin(a) * cos(phi) - cos(a) * cos(az) * sin(phi)
        val hourAngleDeg = atan2(y, x) / D2R
        return SkyPoint(norm360(lstDeg(jd, lonEastDeg) - hourAngleDeg), dec / D2R)
    }

    /** One call for the sensor loop: smoothed ENU direction + declination + place + time -> sky position. */
    fun pointing(dir: DoubleArray, declinationDeg: Double, latDeg: Double, lonEastDeg: Double, epochMillis: Long): SkyPoint {
        val (alt, azMag) = altAz(dir)
        return toRaDec(alt, norm360(azMag + declinationDeg), latDeg, lonEastDeg, julianDate(epochMillis))
    }

    private fun norm360(d: Double): Double = ((d % 360.0) + 360.0) % 360.0
}

/** Exponential smoothing of a direction vector (not of angles, so there is no jump at 0/360). */
class DirectionSmoother(private val alpha: Double = 0.2) {
    private var cur: DoubleArray? = null

    fun reset() { cur = null }

    fun update(dir: DoubleArray): DoubleArray {
        val n = sqrt(dir[0] * dir[0] + dir[1] * dir[1] + dir[2] * dir[2])
        require(n > 1e-9) { "zero direction" }
        val u = doubleArrayOf(dir[0] / n, dir[1] / n, dir[2] / n)
        val c = cur
        if (c == null) { cur = u; return u.copyOf() }
        val m = DoubleArray(3) { c[it] * (1 - alpha) + u[it] * alpha }
        val mn = sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2])
        if (mn < 1e-6) { cur = u; return u.copyOf() }    // exactly opposite directions: just jump
        for (i in 0..2) m[i] /= mn
        cur = m
        return m.copyOf()
    }
}
