package app.cosmoscope.sky

import android.graphics.Bitmap
import app.cosmoscope.core.healpix.Healpix
import app.cosmoscope.core.hips.AllskyLayout
import app.cosmoscope.core.hips.TileKey

/** The 768 order-3 tiles cut out of a survey's Allsky preview image. */
class AllskyStore private constructor(private val tiles: Array<Bitmap?>, val tileSize: Int) {
    fun get(key: TileKey): Bitmap? =
        if (key.order == AllskyLayout.ORDER) tiles.getOrNull(key.ipix.toInt()) else null

    companion object {
        /** Splits the preview image into tiles; null if it does not match the Allsky layout. */
        fun fromImage(image: Bitmap): AllskyStore? {
            val t = AllskyLayout.tileSize(image.width, image.height) ?: return null
            val n = Healpix.pixelCount(AllskyLayout.ORDER).toInt()
            val tiles = arrayOfNulls<Bitmap>(n)
            for (i in 0 until n) {
                val (col, row) = AllskyLayout.cellOf(i.toLong())
                tiles[i] = Bitmap.createBitmap(image, col * t, row * t, t, t)
            }
            return AllskyStore(tiles, t)
        }
    }
}
