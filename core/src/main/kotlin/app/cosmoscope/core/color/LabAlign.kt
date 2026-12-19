package app.cosmoscope.core.color

sealed interface AlignResult {
    class Ok(val channels: List<LabChannel>) : AlignResult
    class Failed(val message: String) : AlignResult
}

/** Puts all Lab channels on the first channel's pixel grid, using the sky coordinates stored in the files. */
object LabAlign {
    /** Below this share of covered pixels two files are treated as not overlapping. */
    const val MIN_OVERLAP = 0.05
    private const val SAME_GRID_PIXELS = 0.05

    fun align(channels: List<LabChannel>): AlignResult {
        require(channels.size >= 2) { "need at least 2 channels" }
        val ref = channels[0]
        val sameSize = channels.all { it.width == ref.width && it.height == ref.height }
        if (channels.any { it.wcs == null }) {
            // Without coordinates the only safe case is the old one: same size, assumed to be the same view.
            return if (sameSize) AlignResult.Ok(channels)
            else AlignResult.Failed(
                "The files have different sizes and not all of them carry usable sky coordinates (plain RA---TAN with a CD matrix), " +
                    "so I can't line them up. Not guessing.",
            )
        }
        val refWcs = ref.wcs!!
        val out = ArrayList<LabChannel>(channels.size)
        out += ref
        for (i in 1 until channels.size) {
            val c = channels[i]
            if (c.width == ref.width && c.height == ref.height && sameGrid(refWcs, c.wcs!!, ref.width, ref.height)) {
                out += c
                continue
            }
            val data = Reproject.toGrid(c.data, c.width, c.height, c.wcs!!, refWcs, ref.width, ref.height)
            var covered = 0
            for (v in data) if (v != 0f) covered++
            if (covered.toDouble() / data.size < MIN_OVERLAP)
                return AlignResult.Failed("${c.name} and ${ref.name} barely overlap on the sky, so they can't be combined.")
            out += LabChannel(c.name, c.wavelengthNm, ref.width, ref.height, data, c.source, refWcs, resampled = true)
        }
        return AlignResult.Ok(out)
    }

    /** True when [b] maps the corners and centre of [a]'s grid to the same pixels (within a small fraction of one pixel). */
    internal fun sameGrid(a: TanWcs, b: TanWcs, w: Int, h: Int): Boolean {
        val sky = DoubleArray(2)
        val px = DoubleArray(2)
        val pts = listOf(0.0 to 0.0, (w - 1.0) to 0.0, 0.0 to (h - 1.0), (w - 1.0) to (h - 1.0), (w - 1) / 2.0 to (h - 1) / 2.0)
        for ((x, y) in pts) {
            a.pixelToSky(x, y, sky)
            if (!b.skyToPixel(sky[0], sky[1], px)) return false
            if (Math.abs(px[0] - x) > SAME_GRID_PIXELS || Math.abs(px[1] - y) > SAME_GRID_PIXELS) return false
        }
        return true
    }
}
