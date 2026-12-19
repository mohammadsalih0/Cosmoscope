package app.cosmoscope.core.color

import kotlin.math.floor

/** Moves one image onto another image's pixel grid using their sky coordinates. */
object Reproject {

    /**
     * Resamples [src] (FITS order, [sw] x [sh]) onto the grid of [dstWcs] ([dw] x [dh]) with bilinear interpolation.
     * Output pixels the source does not cover are exactly 0, which the Lab treats as "no data".
     * Source pixels that are 0 or not finite are left out of the average, so empty edges do not darken stars.
     */
    fun toGrid(src: FloatArray, sw: Int, sh: Int, srcWcs: TanWcs, dstWcs: TanWcs, dw: Int, dh: Int): FloatArray {
        require(sw > 0 && sh > 0 && src.size == sw * sh) { "bad source shape" }
        require(dw > 0 && dh > 0) { "bad target shape" }
        val out = FloatArray(dw * dh)
        val sky = DoubleArray(2)
        val px = DoubleArray(2)
        for (y in 0 until dh) for (x in 0 until dw) {
            dstWcs.pixelToSky(x.toDouble(), y.toDouble(), sky)
            if (!srcWcs.skyToPixel(sky[0], sky[1], px)) continue
            out[y * dw + x] = sample(src, sw, sh, px[0], px[1])
        }
        return out
    }

    /** Bilinear value at pixel-centre coordinates ([fx], [fy]); 0 outside the image or when no neighbour has data. */
    internal fun sample(src: FloatArray, sw: Int, sh: Int, fx: Double, fy: Double): Float {
        if (fx < -0.5 || fy < -0.5 || fx > sw - 0.5 || fy > sh - 0.5) return 0f
        val x0 = floor(fx).toInt()
        val y0 = floor(fy).toInt()
        val tx = fx - x0
        val ty = fy - y0
        var sum = 0.0
        var wsum = 0.0
        for (j in 0..1) for (i in 0..1) {
            val xx = x0 + i
            val yy = y0 + j
            if (xx < 0 || yy < 0 || xx >= sw || yy >= sh) continue
            val v = src[yy * sw + xx]
            if (!v.isFinite() || v == 0f) continue
            val wgt = (if (i == 0) 1.0 - tx else tx) * (if (j == 0) 1.0 - ty else ty)
            sum += v * wgt
            wsum += wgt
        }
        return if (wsum > 1e-9) (sum / wsum).toFloat() else 0f
    }
}
