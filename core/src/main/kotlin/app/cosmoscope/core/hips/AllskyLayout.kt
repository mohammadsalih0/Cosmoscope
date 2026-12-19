package app.cosmoscope.core.hips

import app.cosmoscope.core.healpix.Healpix
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Layout of a HiPS `NorderK/Allsky.<ext>` preview (IVOA HiPS 1.0, section 4.3.2): the tiles of one
 * low order packed side by side, left to right then top to bottom, in a grid whose width is
 * (int) sqrt(number of tiles) (27 columns at order 3). Each tile is downscaled to a power of two
 * (typically 64x64) and keeps the regular tile layout.
 */
object AllskyLayout {
    const val ORDER = 3

    fun columns(order: Int = ORDER): Int = floor(sqrt(Healpix.pixelCount(order).toDouble())).toInt()

    fun rows(order: Int = ORDER): Int {
        val n = Healpix.pixelCount(order)
        val c = columns(order)
        return ((n + c - 1) / c).toInt()
    }

    /** Column and row (0-based, from the top-left) of a tile inside the Allsky image. */
    fun cellOf(ipix: Long, order: Int = ORDER): Pair<Int, Int> {
        val c = columns(order)
        return Pair((ipix % c).toInt(), (ipix / c).toInt())
    }

    /** Pixel size of one tile, or null when the image does not fit the layout. */
    fun tileSize(imageWidth: Int, imageHeight: Int, order: Int = ORDER): Int? {
        val c = columns(order)
        if (imageWidth <= 0 || imageWidth % c != 0) return null
        val t = imageWidth / c
        return if (imageHeight >= t * rows(order)) t else null
    }
}
