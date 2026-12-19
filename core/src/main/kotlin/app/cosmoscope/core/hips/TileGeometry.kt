package app.cosmoscope.core.hips

import app.cosmoscope.core.healpix.Healpix

data class TileKey(val order: Int, val ipix: Long) {
    fun parent(): TileKey? = if (order == 0) null else TileKey(order - 1, ipix shr 2)
}

object TileGeometry {
    const val MESH = 8

    /**
     * Sky positions (RA, Dec degrees, interleaved) of an (n+1)x(n+1) vertex grid covering a tile.
     * Row-major, row 0 = TOP of the image, column 0 = LEFT. How image positions map onto the
     * HEALPix diamond is [orientation]; see [TileOrientation] (unverified against the spec text).
     */
    fun gridRaDec(key: TileKey, n: Int = MESH, orientation: TileOrientation = TileOrientation.DEFAULT): DoubleArray {
        val xyf = Healpix.nestedToXyf(key.order, key.ipix)
        val nside = (1L shl key.order).toDouble()
        val out = DoubleArray((n + 1) * (n + 1) * 2)
        val sky = DoubleArray(2)
        val uv = DoubleArray(2)
        var k = 0
        for (j in 0..n) {
            val b = j.toDouble() / n
            for (i in 0..n) {
                val a = i.toDouble() / n
                orientation.map(a, b, uv)
                Healpix.faceFractionToRaDec(xyf.face, (xyf.ix + uv[0]) / nside, (xyf.iy + uv[1]) / nside, sky)
                out[k++] = sky[0]
                out[k++] = sky[1]
            }
        }
        return out
    }
}
