package app.cosmoscope.core.color

import kotlin.math.asinh
import kotlin.math.ln
import kotlin.math.sqrt

enum class StretchMode { LINEAR, SQRT, LOG, ASINH }

/** Black and white points of an image channel (raw data units). */
data class ClipRange(val lo: Float, val hi: Float) {
    init { require(hi > lo) { "hi must be above lo" } }
}

/**
 * Turns raw science values into 0..1 display values: percentile clip, then a non-linear stretch.
 * Pure CPU reference implementation (a GPU version later must match these results).
 */
object Stretch {
    const val LOG_A = 1000.0
    const val ASINH_A = 10.0

    /**
     * Black/white points from percentiles (0..100) of the finite values. NaN/Inf are ignored.
     * Large arrays are sampled (every step-th value, at most [maxSamples]) to stay fast.
     * [ignoreValue] (e.g. 0f for mosaics whose uncovered area is filled with exact zeros, as in the M17 sample) is
     * left out of the percentiles; the caller must decide that, since FITS headers did not flag it in the sample.
     * Null when there are fewer than 2 finite values or all are equal (nothing to display).
     */
    fun percentileClip(data: FloatArray, loPct: Double = 0.5, hiPct: Double = 99.5, maxSamples: Int = 1_000_000, ignoreValue: Float? = null): ClipRange? {
        require(loPct in 0.0..100.0 && hiPct in 0.0..100.0 && loPct < hiPct) { "bad percentiles" }
        val step = maxOf(1, data.size / maxSamples)
        val vals = ArrayList<Float>(minOf(data.size, maxSamples + 1))
        var i = 0
        while (i < data.size) {
            val v = data[i]
            if (v.isFinite() && v != ignoreValue) vals.add(v)
            i += step
        }
        if (vals.size < 2) return null
        vals.sort()
        val lo = vals[((vals.size - 1) * loPct / 100.0).toInt()]
        val hi = vals[((vals.size - 1) * hiPct / 100.0).toInt()]
        return if (hi > lo) ClipRange(lo, hi) else null
    }

    /** Raw value -> 0..1. NaN/Inf -> 0 (shown black, never crashes). */
    fun apply(v: Float, clip: ClipRange, mode: StretchMode): Float {
        if (!v.isFinite()) return 0f
        val x = ((v - clip.lo) / (clip.hi - clip.lo)).toDouble().coerceIn(0.0, 1.0)
        val y = when (mode) {
            StretchMode.LINEAR -> x
            StretchMode.SQRT -> sqrt(x)
            StretchMode.LOG -> ln(1.0 + LOG_A * x) / ln(1.0 + LOG_A)
            StretchMode.ASINH -> asinh(ASINH_A * x) / asinh(ASINH_A)
        }
        return y.toFloat()
    }

    fun apply(data: FloatArray, clip: ClipRange, mode: StretchMode): FloatArray =
        FloatArray(data.size) { apply(data[it], clip, mode) }
}
