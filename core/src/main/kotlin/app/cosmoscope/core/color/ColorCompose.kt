package app.cosmoscope.core.color

import kotlin.math.abs
import kotlin.math.asinh
import kotlin.math.max

/** Linear RGB triple, each 0..1. */
data class Rgb(val r: Float, val g: Float, val b: Float)

object ColorCompose {

    /**
     * One display colour per channel, in chromatic order: the shortest wavelength is blue (hue 240),
     * the longest red (hue 0), the others spread evenly by RANK (not by value) in between.
     * This is "representative colour": a naming convention, not what an eye would see.
     * Returns colours in the SAME order as the input list. Needs at least 2 channels.
     */
    fun chromaticColors(wavelengthsNm: List<Double>): List<Rgb> {
        require(wavelengthsNm.size >= 2) { "need at least 2 channels" }
        require(wavelengthsNm.all { it.isFinite() && it > 0 }) { "wavelengths must be positive" }
        val order = wavelengthsNm.indices.sortedBy { wavelengthsNm[it] }
        val out = arrayOfNulls<Rgb>(wavelengthsNm.size)
        order.forEachIndexed { rank, idx ->
            val hue = 240.0 * (1.0 - rank.toDouble() / (wavelengthsNm.size - 1))
            out[idx] = hueToRgb(hue)
        }
        return out.map { it!! }
    }

    /** 0xRRGGBB (alpha ignored) to [Rgb]. */
    fun fromRgbInt(v: Int): Rgb = Rgb(((v shr 16) and 0xFF) / 255f, ((v shr 8) and 0xFF) / 255f, (v and 0xFF) / 255f)

    /** [Rgb] (0..1) to 0xRRGGBB. */
    fun toRgbInt(c: Rgb): Int {
        fun b(v: Float) = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        return (b(c.r) shl 16) or (b(c.g) shl 8) or b(c.b)
    }

    /** Full-saturation, full-value colour for a hue in degrees (0 red, 120 green, 240 blue). */
    fun hueToRgb(hueDeg: Double): Rgb {
        val h = ((hueDeg % 360.0) + 360.0) % 360.0 / 60.0
        val x = (1.0 - abs(h % 2.0 - 1.0)).toFloat()
        return when (h.toInt()) {
            0 -> Rgb(1f, x, 0f)
            1 -> Rgb(x, 1f, 0f)
            2 -> Rgb(0f, 1f, x)
            3 -> Rgb(0f, x, 1f)
            4 -> Rgb(x, 0f, 1f)
            else -> Rgb(1f, 0f, x)
        }
    }

    /**
     * Adds already-stretched (0..1) channels, each tinted by its colour, for one pixel.
     * If a colour component sums above 1 everything is scaled down together, which keeps the hue.
     */
    fun additive(values: FloatArray, colors: List<Rgb>): Rgb {
        require(values.size == colors.size) { "one colour per channel" }
        var r = 0f; var g = 0f; var b = 0f
        for (i in values.indices) {
            val v = values[i].coerceIn(0f, 1f)
            r += v * colors[i].r; g += v * colors[i].g; b += v * colors[i].b
        }
        val m = max(r, max(g, b))
        return if (m > 1f) Rgb(r / m, g / m, b / m) else Rgb(r, g, b)
    }

    /**
     * Lupton et al. (2004) asinh colour composite for one pixel from three LINEAR channels
     * (red, green, blue; already background-subtracted, so 0 = sky). The same asinh scaling is applied
     * to the mean intensity and the three channels are scaled by that ratio, so colour ratios survive
     * the stretch. [softening] sets where linear turns logarithmic; [q] sets the strength.
     * Pixels whose brightest channel would exceed 1 are scaled down together (hue kept).
     */
    fun lupton(r: Float, g: Float, b: Float, softening: Float, q: Float = 8f): Rgb {
        require(softening > 0f && q > 0f) { "softening and q must be positive" }
        val i = (r + g + b) / 3f
        if (!(i > 0f) || !i.isFinite()) return Rgb(0f, 0f, 0f)
        val f = (asinh((q * i / softening).toDouble()) / q).toFloat() / i
        var rr = (r * f).coerceAtLeast(0f)
        var gg = (g * f).coerceAtLeast(0f)
        var bb = (b * f).coerceAtLeast(0f)
        val m = max(rr, max(gg, bb))
        if (m > 1f) { rr /= m; gg /= m; bb /= m }
        return Rgb(rr, gg, bb)
    }
}
