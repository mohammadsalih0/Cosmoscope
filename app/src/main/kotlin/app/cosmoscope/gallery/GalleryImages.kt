package app.cosmoscope.gallery

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.cosmoscope.core.hips.FetchResult
import app.cosmoscope.core.hips.HttpFetcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Downloads and decodes gallery images, keeping them in a size-limited memory cache.
 * Images are decoded at the smallest power-of-two reduction that is still at least [maxPx] on the
 * longest side, so a big original never becomes a big bitmap. No disk cache yet (not in this slice).
 * Returns null on any failure; callers show their own message.
 */
class GalleryImages(private val fetcher: HttpFetcher, private val saved: SavedImages? = null) {
    private val cache = object : LruCache<String, Bitmap>(cacheBytes()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private fun key(url: String, maxPx: Int) = "$maxPx|$url"

    fun peek(url: String, maxPx: Int): ImageBitmap? = cache.get(key(url, maxPx))?.asImageBitmap()

    suspend fun load(url: String, maxPx: Int): ImageBitmap? {
        peek(url, maxPx)?.let { return it }
        val bytes = saved?.read(url) ?: when (val r = fetcher.get(url)) {      // a copy saved for offline use wins over the network
            is FetchResult.Ok -> r.bytes
            else -> return null
        }
        val bitmap = withContext(Dispatchers.Default) { decode(bytes, maxPx) } ?: return null
        cache.put(key(url, maxPx), bitmap)
        return bitmap.asImageBitmap()
    }

    private fun decode(bytes: ByteArray, maxPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return null                       // not an image (an error page, for example)
        var sample = 1
        while (longest / (sample * 2) >= maxPx) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private companion object {
        /** A tenth of the app's heap, at least 8 MB. */
        fun cacheBytes(): Int = (Runtime.getRuntime().maxMemory() / 10).toInt().coerceAtLeast(8 shl 20)
    }
}
