package app.cosmoscope.core.sky

import kotlin.math.*

/**
 * Smooth camera move from [from] to a target position and field of view. Pure math, no clock:
 * the UI feeds it progress t in 0..1 (elapsed / duration) every frame.
 *
 * Position follows the great circle (never swings through the wrong pole). Zoom is interpolated
 * in log space and pulls back mid-flight in proportion to the distance, so long trips show the sky
 * sliding by instead of a blurry close-up skating across it.
 */
class FlyTo(from: SkyCamera, to: SkyPoint, toFovDeg: Double) {
    private val toFov = toFovDeg.coerceIn(SkyCamera.MIN_FOV, SkyCamera.MAX_FOV)
    private val v0 = unitVector(from.raDeg, from.decDeg)
    private val v1 = unitVector(to.raDeg, to.decDeg)
    private val toRa = ((atan2(v1[1], v1[0]) / D2R) % 360.0 + 360.0) % 360.0
    private val toDec = asin(v1[2].coerceIn(-1.0, 1.0)) / D2R

    /** Angular distance of the trip, radians (0..pi). */
    val distanceRad: Double = angle(v0, v1)

    private val lnF0 = ln(from.fovDeg)
    private val lnF1 = ln(toFov)
    private val peakFov = max(max(from.fovDeg, toFov), min(distanceRad / D2R * PULL_BACK, SkyCamera.MAX_FOV))
    private val extraLn = ln(peakFov) - (lnF0 + lnF1) / 2.0

    /** Suggested duration: longer for farther trips, never sluggish. */
    val suggestedDurationMs: Long = (600.0 + 700.0 * (distanceRad / PI)).roundToLong()

    fun cameraAt(t: Double): SkyCamera {
        if (t >= 1.0) return SkyCamera(toRa, toDec, toFov)
        val e = smootherStep(t.coerceIn(0.0, 1.0))
        val fov = exp((1 - e) * lnF0 + e * lnF1 + sin(PI * e) * extraLn).coerceIn(SkyCamera.MIN_FOV, SkyCamera.MAX_FOV)
        val v = position(e)
        val dec = asin(v[2].coerceIn(-1.0, 1.0)) / D2R
        val ra = ((atan2(v[1], v[0]) / D2R) % 360.0 + 360.0) % 360.0
        return SkyCamera(ra, dec, fov)
    }

    private fun position(t: Double): DoubleArray {
        if (distanceRad < 1e-9) return v1.copyOf()
        if (sin(distanceRad) < 1e-6) {
            // Antipodal: the great circle is ambiguous. Go over the pole nearest the start.
            val pole = if (v0[2] >= 0) doubleArrayOf(0.0, 0.0, 1.0) else doubleArrayOf(0.0, 0.0, -1.0)
            return if (t < 0.5) slerp(v0, pole, t * 2) else slerp(pole, v1, (t - 0.5) * 2)
        }
        return slerp(v0, v1, t)
    }

    private companion object {
        const val D2R = PI / 180.0
        const val PULL_BACK = 1.5 // mid-flight field of view as a multiple of the trip length

        fun smootherStep(t: Double) = t * t * t * (t * (t * 6 - 15) + 10)

        fun unitVector(raDeg: Double, decDeg: Double): DoubleArray {
            val ra = raDeg * D2R
            val dec = decDeg * D2R
            return doubleArrayOf(cos(dec) * cos(ra), cos(dec) * sin(ra), sin(dec))
        }

        fun angle(a: DoubleArray, b: DoubleArray) =
            acos((a[0] * b[0] + a[1] * b[1] + a[2] * b[2]).coerceIn(-1.0, 1.0))

        fun slerp(a: DoubleArray, b: DoubleArray, t: Double): DoubleArray {
            val d = angle(a, b)
            if (d < 1e-9) return b.copyOf()
            val s = sin(d)
            val wa = sin((1 - t) * d) / s
            val wb = sin(t * d) / s
            return doubleArrayOf(wa * a[0] + wb * b[0], wa * a[1] + wb * b[1], wa * a[2] + wb * b[2])
        }
    }
}
