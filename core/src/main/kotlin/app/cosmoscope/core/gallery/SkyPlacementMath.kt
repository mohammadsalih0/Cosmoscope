package app.cosmoscope.core.gallery

import app.cosmoscope.core.sky.SkyPoint
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Maps positions in a picture to RA/Dec using the record's AVM tags (TAN projection, ICRS).
 * Conventions follow the AVM 1.1 specification (section 6.2.1 and 6.3.2):
 *  - AVM pixel (1,1) is the centre of the lower-left pixel and Y points up, so an image-edge
 *    position (u, v measured from the top-left corner) is x = u + 0.5, y = height - v + 0.5;
 *  - Spatial.Scale is degrees per pixel, the first value negative (east is to the left);
 *  - Spatial.Rotation is FITS CROTA2: for +rotation, celestial north appears rotated counter-clockwise
 *    from "up" in the picture (rotating the picture clockwise by that angle puts north up);
 *  - the solution refers to the ReferenceDimension size; a proportionally rescaled picture (same
 *    shape) uses the same fractional positions, so this mapper takes positions as fractions 0..1.
 * Not verified visually against stars yet; check the overlay against the survey on a real image.
 */
class ImageSkyMapper private constructor(private val p: SkyPlacement) {
    private val ra0 = Math.toRadians(p.raDeg)
    private val dec0 = Math.toRadians(p.decDeg)
    private val sinDec0 = sin(dec0)
    private val cosDec0 = cos(dec0)
    private val rot = Math.toRadians(p.rotationDeg)
    private val cosR = cos(rot)
    private val sinR = sin(rot)

    /** Sky position of the picture point at fraction (fx from the left, fy from the top), both 0..1. */
    fun skyAt(fx: Double, fy: Double): SkyPoint {
        val out = DoubleArray(2)
        skyInto(fx, fy, out)
        return SkyPoint(out[0], out[1])
    }

    /** Allocation-free [skyAt]: writes RA, Dec (degrees) into out[0], out[1]. */
    fun skyInto(fx: Double, fy: Double, out: DoubleArray) {
        val x = fx * p.widthPx + 0.5
        val y = (1.0 - fy) * p.heightPx + 0.5
        val dx = (x - p.refPixelX) * p.scaleXDegPerPx
        val dy = (y - p.refPixelY) * p.scaleYDegPerPx
        val xi = Math.toRadians(dx * cosR - dy * sinR)      // towards east
        val eta = Math.toRadians(dx * sinR + dy * cosR)     // towards north
        val rho = hypot(xi, eta)
        if (rho < 1e-15) {
            out[0] = p.raDeg
            out[1] = p.decDeg
            return
        }
        val c = atan(rho)                                   // TAN (gnomonic) deprojection
        val sinC = sin(c)
        val cosC = cos(c)
        val dec = asin((cosC * sinDec0 + eta * sinC * cosDec0 / rho).coerceIn(-1.0, 1.0))
        val ra = ra0 + atan2(xi * sinC, rho * cosDec0 * cosC - eta * sinDec0 * sinC)
        out[0] = ((Math.toDegrees(ra) % 360.0) + 360.0) % 360.0
        out[1] = Math.toDegrees(dec)
    }

    /** (n+1) x (n+1) grid points, row by row from the top-left, as RA, Dec pairs (for a bitmap mesh). */
    fun gridRaDec(n: Int): DoubleArray {
        val out = DoubleArray(2)
        val grid = DoubleArray((n + 1) * (n + 1) * 2)
        var i = 0
        for (row in 0..n) for (col in 0..n) {
            skyInto(col.toDouble() / n, row.toDouble() / n, out)
            grid[i++] = out[0]
            grid[i++] = out[1]
        }
        return grid
    }

    val center: SkyPoint get() = skyAt(0.5, 0.5)

    /** Angular width/height along the picture's middle lines, in degrees. */
    val widthDeg: Double get() = separationDeg(skyAt(0.0, 0.5), skyAt(1.0, 0.5))
    val heightDeg: Double get() = separationDeg(skyAt(0.5, 0.0), skyAt(0.5, 1.0))

    /**
     * True when the two pictures' areas can overlap: their centres are closer than the sum of their half-diagonals.
     * A generous test (rotation is ignored on purpose), meant to stop a comparison of two unrelated places.
     */
    fun mayOverlap(other: ImageSkyMapper): Boolean {
        val half = { m: ImageSkyMapper -> Math.hypot(m.widthDeg, m.heightDeg) / 2.0 }
        return separationDeg(center, other.center) <= half(this) + half(other)
    }

    private fun separationDeg(a: SkyPoint, b: SkyPoint): Double {
        val d1 = Math.toRadians(a.decDeg)
        val d2 = Math.toRadians(b.decDeg)
        val dRa = Math.toRadians(b.raDeg - a.raDeg)
        val h = sin((d2 - d1) / 2).let { it * it } + cos(d1) * cos(d2) * sin(dRa / 2).let { it * it }
        return Math.toDegrees(2 * asin(sqrt(h).coerceAtMost(1.0)))
    }

    companion object {
        /** Largest difference in shape (as a fraction) between the bitmap and the record's reference size. */
        const val MAX_ASPECT_MISMATCH = 0.02

        /** Null when the bitmap is not a proportional rescale of the image the position refers to (the spec says reject then). */
        fun create(p: SkyPlacement, bitmapW: Int, bitmapH: Int): ImageSkyMapper? {
            if (bitmapW <= 0 || bitmapH <= 0 || p.widthPx <= 0 || p.heightPx <= 0) return null
            if (p.scaleXDegPerPx == 0.0 || p.scaleYDegPerPx == 0.0) return null
            val ratioX = bitmapW.toDouble() / p.widthPx
            val ratioY = bitmapH.toDouble() / p.heightPx
            if (abs(ratioX / ratioY - 1.0) > MAX_ASPECT_MISMATCH) return null
            return ImageSkyMapper(p)
        }
    }
}
