package app.cosmoscope.core.color

import kotlin.math.ceil
import kotlin.math.max

/** One filter image prepared for the Lab. [data] is FITS order (row 0 = bottom). */
class LabChannel(
    val name: String, val wavelengthNm: Double, val width: Int, val height: Int, val data: FloatArray,
    /** Telescope/instrument text from the file header, when present. NOT a credit line. */
    val source: String? = null,
    /** Sky coordinates of THIS grid (already adjusted for any shrinking), or null when the file has none. */
    val wcs: TanWcs? = null,
    /** True when the pixels were moved onto another file's grid ([LabAlign]). */
    val resampled: Boolean = false,
)

/**
 * Everything the Lab sliders control. [gains] is one multiplier per channel, in the order the channels were given.
 * [lupton] is used only with exactly 3 channels (otherwise the additive mix is used).
 * [ignoreZeros]: exact 0 means "no data" when choosing black/white points (see Stretch.percentileClip).
 */
data class LabSettings(
    val mode: StretchMode = StretchMode.ASINH,
    val loPct: Double = 0.5,
    val hiPct: Double = 99.5,
    val gains: List<Float> = emptyList(),
    val lupton: Boolean = false,
    val luptonSoftening: Float = 0.15f,
    val luptonQ: Float = 8f,
    val ignoreZeros: Boolean = true,
    /** One 0xRRGGBB colour per channel chosen by the person, or null for colours by wavelength. Turns Lupton off. */
    val colors: List<Int>? = null,
)

data class LabPreset(val name: String, val note: String, val settings: LabSettings)

object LabPresets {
    /** Only settings we can state plainly; no claim about how an object "really" looks. */
    val all: List<LabPreset> = listOf(
        LabPreset("Balanced", "asinh stretch, chromatic colours", LabSettings()),
        LabPreset("Soft", "gentler square-root stretch", LabSettings(mode = StretchMode.SQRT)),
        LabPreset("Punchy", "log stretch, tighter white point", LabSettings(mode = StretchMode.LOG, hiPct = 99.0)),
        LabPreset("Lupton", "colour-preserving asinh (3 channels)", LabSettings(lupton = true)),
    )
}

/** Colours the person can give a channel. Names are for screen readers and the settings text, not claims about the sky. */
object LabSwatches {
    val all: List<Pair<String, Int>> = listOf(
        "Red" to 0xFF2A2A, "Orange" to 0xFF8A1E, "Yellow" to 0xFFE83A, "Green" to 0x32F05A,
        "Cyan" to 0x30E8F0, "Blue" to 0x3A6BFF, "Magenta" to 0xF03AF0, "White" to 0xFFFFFF,
    )
}

object LabPipeline {

    /**
     * Shrinks an image so its longer side is at most [maxSide], by averaging blocks. Exact zeros count as
     * "no data": a block's value is the mean of its non-zero pixels (0 if all are zero). Non-finite values are skipped.
     */
    /** The block size [downsample] uses to bring the longer side down to [maxSide]. */
    fun downsampleFactor(width: Int, height: Int, maxSide: Int): Int {
        require(maxSide > 0) { "maxSide must be positive" }
        return max(1, ceil(max(width, height).toDouble() / maxSide).toInt())
    }

    fun downsample(data: FloatArray, width: Int, height: Int, maxSide: Int): Triple<FloatArray, Int, Int> {
        require(width > 0 && height > 0 && data.size == width * height) { "bad image shape" }
        require(maxSide > 0) { "maxSide must be positive" }
        val f = downsampleFactor(width, height, maxSide)
        if (f == 1) return Triple(data.copyOf(), width, height)
        val w = width / f
        val h = height / f
        require(w > 0 && h > 0) { "image too small for this factor" }
        val out = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var sum = 0.0
            var n = 0
            for (dy in 0 until f) for (dx in 0 until f) {
                val v = data[(y * f + dy) * width + (x * f + dx)]
                if (v.isFinite() && v != 0f) { sum += v; n++ }
            }
            out[y * w + x] = if (n > 0) (sum / n).toFloat() else 0f
        }
        return Triple(out, w, h)
    }

    /**
     * Mixes the channels into ARGB pixels, top row first (FITS rows are flipped so north-up images stay upright).
     * All channels must have the same size. Channels whose clip cannot be found (flat/empty) show as black.
     */
    fun render(channels: List<LabChannel>, s: LabSettings): IntArray {
        require(channels.size >= 2) { "need at least 2 channels" }
        val w = channels[0].width
        val h = channels[0].height
        require(channels.all { it.width == w && it.height == h }) { "channels differ in size" }
        val n = channels.size
        val gains = if (s.gains.size == n) s.gains else List(n) { 1f }
        val custom = s.colors?.takeIf { it.size == n }
        val colors = custom?.map { ColorCompose.fromRgbInt(it) } ?: ColorCompose.chromaticColors(channels.map { it.wavelengthNm })
        val ignore = if (s.ignoreZeros) 0f else null
        val clips = channels.map { Stretch.percentileClip(it.data, s.loPct, s.hiPct, ignoreValue = ignore) }
        val useLupton = s.lupton && n == 3 && custom == null
        val order = channels.indices.sortedBy { channels[it].wavelengthNm }   // for Lupton: shortest = blue, longest = red
        val out = IntArray(w * h)
        val vals = FloatArray(n)
        for (y in 0 until h) {
            val srcRow = (h - 1 - y) * w
            for (x in 0 until w) {
                val rgb = if (useLupton) {
                    for (c in 0 until n) {
                        val clip = clips[c]
                        val raw = channels[c].data[srcRow + x]
                        vals[c] = if (clip == null || !raw.isFinite() || (ignore != null && raw == 0f)) 0f
                        else max(0f, (raw - clip.lo) / (clip.hi - clip.lo)) * gains[c]
                    }
                    ColorCompose.lupton(vals[order[2]], vals[order[1]], vals[order[0]], s.luptonSoftening, s.luptonQ)
                } else {
                    for (c in 0 until n) {
                        val clip = clips[c]
                        vals[c] = if (clip == null) 0f else Stretch.apply(channels[c].data[srcRow + x], clip, s.mode) * gains[c]
                    }
                    ColorCompose.additive(vals, colors)
                }
                out[y * w + x] = pack(rgb)
            }
        }
        return out
    }

    private fun pack(c: Rgb): Int {
        fun b(v: Float) = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        return (0xFF shl 24) or (b(c.r) shl 16) or (b(c.g) shl 8) or b(c.b)
    }
}
