package app.cosmoscope.core.color

import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Sky coordinates of an image, for the plain gnomonic ("TAN") projection with a CD matrix.
 * Nothing else is accepted (no distortion terms, no other projection): [fromHeader] returns null instead.
 * Pixel arguments are 0-based array indices (x to the right, y up, as in [FitsImage]); [crpix1]/[crpix2] stay
 * 1-based as written in FITS. Sky positions are RA/Dec in degrees.
 */
class TanWcs(
    val crval1: Double, val crval2: Double,
    val crpix1: Double, val crpix2: Double,
    val cd11: Double, val cd12: Double, val cd21: Double, val cd22: Double,
) {
    private val ra0 = Math.toRadians(crval1)
    private val dec0 = Math.toRadians(crval2)
    private val sinDec0 = sin(dec0)
    private val cosDec0 = cos(dec0)
    private val det = cd11 * cd22 - cd12 * cd21

    init {
        require(listOf(crval1, crval2, crpix1, crpix2, cd11, cd12, cd21, cd22).all { it.isFinite() }) { "WCS values must be finite" }
        require(det != 0.0) { "WCS matrix is singular" }
        require(crval2 in -90.0..90.0) { "reference declination out of range" }
    }

    /** Pixel -> sky. Writes RA (0..360) and Dec into [out]. */
    fun pixelToSky(x: Double, y: Double, out: DoubleArray) {
        val dx = x + 1.0 - crpix1
        val dy = y + 1.0 - crpix2
        val xi = Math.toRadians(cd11 * dx + cd12 * dy)
        val eta = Math.toRadians(cd21 * dx + cd22 * dy)
        val rho = hypot(xi, eta)
        if (rho == 0.0) { out[0] = ((crval1 % 360.0) + 360.0) % 360.0; out[1] = crval2; return }
        val c = atan(rho)
        val sc = sin(c)
        val cc = cos(c)
        val dec = asin((cc * sinDec0 + eta * sc * cosDec0 / rho).coerceIn(-1.0, 1.0))
        val ra = ra0 + atan2(xi * sc, rho * cosDec0 * cc - eta * sinDec0 * sc)
        out[0] = ((Math.toDegrees(ra) % 360.0) + 360.0) % 360.0
        out[1] = Math.toDegrees(dec)
    }

    /** Sky -> pixel. False (and [out] untouched) for a point on the far side of the sky from the image centre. */
    fun skyToPixel(raDeg: Double, decDeg: Double, out: DoubleArray): Boolean {
        val r = Math.toRadians(raDeg)
        val d = Math.toRadians(decDeg)
        val da = r - ra0
        val cosc = sinDec0 * sin(d) + cosDec0 * cos(d) * cos(da)
        if (cosc <= 1e-6) return false
        val xi = Math.toDegrees(cos(d) * sin(da) / cosc)
        val eta = Math.toDegrees((cosDec0 * sin(d) - sinDec0 * cos(d) * cos(da)) / cosc)
        val dx = (cd22 * xi - cd12 * eta) / det
        val dy = (-cd21 * xi + cd11 * eta) / det
        out[0] = dx + crpix1 - 1.0
        out[1] = dy + crpix2 - 1.0
        return true
    }

    /**
     * The same sky mapping for the image after [LabPipeline.downsample] shrank it by [factor] (block averaging):
     * new pixel i is the centre of old pixels factor*i .. factor*i + factor - 1.
     */
    fun binned(factor: Int): TanWcs {
        require(factor >= 1) { "factor must be at least 1" }
        if (factor == 1) return this
        val f = factor.toDouble()
        return TanWcs(
            crval1, crval2,
            1.0 + (crpix1 - (f + 1.0) / 2.0) / f, 1.0 + (crpix2 - (f + 1.0) / 2.0) / f,
            cd11 * f, cd12 * f, cd21 * f, cd22 * f,
        )
    }

    companion object {
        /** Null unless the header has RA---TAN / DEC--TAN (exactly), CRVAL, CRPIX and all four CD terms. Never guesses. */
        fun fromHeader(h: FitsHeader): TanWcs? {
            if (h.string("CTYPE1")?.trim() != "RA---TAN" || h.string("CTYPE2")?.trim() != "DEC--TAN") return null
            return try {
                TanWcs(
                    h.double("CRVAL1") ?: return null, h.double("CRVAL2") ?: return null,
                    h.double("CRPIX1") ?: return null, h.double("CRPIX2") ?: return null,
                    h.double("CD1_1") ?: return null, h.double("CD1_2") ?: return null,
                    h.double("CD2_1") ?: return null, h.double("CD2_2") ?: return null,
                )
            } catch (e: IllegalArgumentException) { null }
        }
    }
}
