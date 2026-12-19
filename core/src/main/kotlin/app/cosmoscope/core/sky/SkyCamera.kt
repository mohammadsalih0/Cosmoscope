package app.cosmoscope.core.sky

import kotlin.math.*

/** Pure math, no Android imports. */
data class ScreenPoint(val x: Double, val y: Double)
data class SkyPoint(val raDeg: Double, val decDeg: Double)

/**
 * Virtual camera over the sky using a STEREOGRAPHIC projection. Near the view centre it behaves
 * like the tangent-plane projection (they differ by under 0.01% at a 2 degree field), but unlike
 * tangent-plane it stays well behaved at very wide fields: tangent-plane stretches without limit
 * toward 90 degrees from the centre, which tore the zoomed-out view apart.
 */
data class SkyCamera(
    val raDeg: Double = 83.82,   // starts at the Orion Nebula region
    val decDeg: Double = -5.39,
    val fovDeg: Double = 40.0,   // vertical field of view
) {
    private val ra0 = raDeg * D2R
    private val sinDec0 = sin(decDeg * D2R)
    private val cosDec0 = cos(decDeg * D2R)

    fun zoomBy(scale: Double) = copy(fovDeg = (fovDeg / scale).coerceIn(MIN_FOV, MAX_FOV))

    fun panByPixels(dx: Double, dy: Double, viewHeightPx: Double): SkyCamera {
        val degPerPx = fovDeg / viewHeightPx
        val cosDec = cos(decDeg * D2R).coerceAtLeast(0.05)
        // Dragging content right reveals the east (larger RA); dragging down reveals north.
        val ra = ((raDeg + dx * degPerPx / cosDec) % 360.0 + 360.0) % 360.0
        val dec = (decDeg + dy * degPerPx).coerceIn(-89.9, 89.9)
        return copy(raDeg = ra, decDeg = dec)
    }

    /** Pixels per unit of stereographic radius r = 2*tan(c/2); the vertical edge is c = fov/2. */
    private fun unitScale(heightPx: Double): Double = (heightPx / 2.0) / (2.0 * tan(fovDeg * D2R / 4.0))

    /** Projects a sky position; null if it is too far behind the camera (>~154 degrees away). */
    fun project(raDeg: Double, decDeg: Double, widthPx: Double, heightPx: Double): ScreenPoint? {
        val out = DoubleArray(2)
        return if (projectInto(raDeg, decDeg, widthPx, heightPx, out)) ScreenPoint(out[0], out[1]) else null
    }

    /** Allocation-free [project]: writes x, y into out[0], out[1]; returns false if not visible. */
    fun projectInto(raDeg: Double, decDeg: Double, widthPx: Double, heightPx: Double, out: DoubleArray): Boolean {
        val ra = raDeg * D2R
        val dec = decDeg * D2R
        val dRa = ra - ra0
        val sinDec = sin(dec)
        val cosDec = cos(dec)
        val cosDRa = cos(dRa)
        val cosC = sinDec0 * sinDec + cosDec0 * cosDec * cosDRa
        if (cosC <= MIN_COS_C) return false
        val k = 2.0 / (1.0 + cosC)
        val x = k * cosDec * sin(dRa)
        val y = k * (cosDec0 * sinDec - sinDec0 * cosDec * cosDRa)
        val s = unitScale(heightPx)
        out[0] = widthPx / 2.0 - x * s // east is left
        out[1] = heightPx / 2.0 - y * s
        return true
    }

    /** Inverse of [project]: the sky position under a screen pixel. */
    fun unproject(px: Double, py: Double, widthPx: Double, heightPx: Double): SkyPoint {
        val out = DoubleArray(2)
        unprojectInto(px, py, widthPx, heightPx, out)
        return SkyPoint(out[0], out[1])
    }

    /** Allocation-free [unproject]: writes RA, Dec (degrees) into out[0], out[1]. */
    fun unprojectInto(px: Double, py: Double, widthPx: Double, heightPx: Double, out: DoubleArray) {
        val s = unitScale(heightPx)
        val xi = (widthPx / 2.0 - px) / s
        val eta = (heightPx / 2.0 - py) / s
        val rho = hypot(xi, eta)
        if (rho < 1e-12) {
            out[0] = raDeg
            out[1] = decDeg
            return
        }
        val c = 2.0 * atan(rho / 2.0)
        val sinC = sin(c)
        val cosC = cos(c)
        val dec = asin((cosC * sinDec0 + eta * sinC * cosDec0 / rho).coerceIn(-1.0, 1.0))
        val ra = ra0 + atan2(xi * sinC, rho * cosDec0 * cosC - eta * sinDec0 * sinC)
        out[0] = ((ra / D2R) % 360.0 + 360.0) % 360.0
        out[1] = dec / D2R
    }

    /** Angular size of one screen pixel at the view centre, in radians. */
    fun pixelAngleRad(heightPx: Double): Double = 1.0 / unitScale(heightPx)

    companion object {
        const val MIN_FOV = 0.01   // ~36 arcsec
        const val MAX_FOV = 160.0
        private const val MIN_COS_C = -0.9
        private const val D2R = PI / 180.0
    }
}
