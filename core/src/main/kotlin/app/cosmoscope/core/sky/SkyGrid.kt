package app.cosmoscope.core.sky

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** One grid line as (ra, dec) pairs in degrees: points[2i] = RA, points[2i+1] = Dec. */
class GridLine(val isRa: Boolean, val valueDeg: Double, val points: DoubleArray)

/** Equatorial coordinate grid for the current view. Pure geometry, no data files. */
object SkyGrid {
    private const val D2R = Math.PI / 180.0
    private val STEPS = doubleArrayOf(30.0, 15.0, 10.0, 5.0, 2.0, 1.0, 0.5, 0.25, 0.1, 0.05)
    private const val MAX_RA_LINES = 48
    private const val SAMPLES = 64

    /** Spacing so that roughly four lines cross the view. */
    fun stepFor(fovDeg: Double): Double = STEPS.firstOrNull { it <= fovDeg / 4.0 } ?: STEPS.last()

    fun lines(cam: SkyCamera): List<GridLine> {
        val step = stepFor(cam.fovDeg)
        val radius = min(180.0, cam.fovDeg * 1.2) // generous: covers width on wide screens
        val decLo = max(-90.0, cam.decDeg - radius)
        val decHi = min(90.0, cam.decDeg + radius)
        val out = ArrayList<GridLine>()

        // Declination circles
        for (i in ceil(decLo / step).toInt()..floor(decHi / step).toInt()) {
            val dec = i * step
            if (abs(dec) >= 90.0) continue
            val span = min(180.0, radius / max(0.02, cos(dec * D2R)))
            val pts = DoubleArray(SAMPLES * 2)
            for (j in 0 until SAMPLES) {
                pts[2 * j] = norm(cam.raDeg - span + 2 * span * j / (SAMPLES - 1))
                pts[2 * j + 1] = dec
            }
            out += GridLine(false, dec, pts)
        }

        // Right-ascension meridians (every RA is in view near a pole)
        val nearPole = abs(cam.decDeg) + radius >= 89.0
        val raSpan = if (nearPole) 180.0 else min(180.0, radius / max(0.02, cos(cam.decDeg * D2R)))
        var raStep = step
        while (2 * raSpan / raStep > MAX_RA_LINES) raStep *= 2 // stays a multiple of step
        for (i in floor((cam.raDeg - raSpan) / raStep).toInt()..ceil((cam.raDeg + raSpan) / raStep).toInt()) {
            val pts = DoubleArray(SAMPLES * 2)
            val ra = norm(i * raStep)
            for (j in 0 until SAMPLES) {
                pts[2 * j] = ra
                pts[2 * j + 1] = decLo + (decHi - decLo) * j / (SAMPLES - 1)
            }
            out += GridLine(true, ra, pts)
        }
        return out
    }

    private fun norm(ra: Double) = ((ra % 360.0) + 360.0) % 360.0
}
