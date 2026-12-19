package app.cosmoscope.sky

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import app.cosmoscope.core.cache.DiskCache
import app.cosmoscope.core.hips.AllskyLayout
import app.cosmoscope.core.hips.FetchResult
import app.cosmoscope.core.hips.HipsSurvey
import app.cosmoscope.core.hips.HttpFetcher
import app.cosmoscope.core.hips.TileDiskKeys
import app.cosmoscope.core.hips.TileKey
import app.cosmoscope.core.hips.TileRetryPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Decoded-tile memory cache, sized as a fraction of the app's heap. */
class TileMemoryCache : LruCache<TileKey, Bitmap>(
    (Runtime.getRuntime().maxMemory() / 1024 / 6).toInt()
) {
    override fun sizeOf(key: TileKey, value: Bitmap): Int = value.allocationByteCount / 1024
}

/**
 * Loads tiles for the current view. All state is touched on the main thread only; network/disk/
 * decode run on IO. [request] cancels loads that are no longer wanted, so fast panning/zooming
 * doesn't build a backlog. [request] is called again every few seconds while the view is still (see the screen),
 * and [TileRetryPolicy] decides when a failed tile may be tried again (404: after a minute, other errors: 10 s).
 */
class TileLoader(
    private val scope: CoroutineScope,
    private val survey: HipsSurvey,
    private val fetcher: HttpFetcher,
    private val disk: DiskCache,
    /** Tiles saved in offline areas (read only here); checked before the network. */
    private val packs: DiskCache?,
    val memory: TileMemoryCache,
    private val onChanged: () -> Unit,
    private val onNetworkTrouble: (Boolean) -> Unit,
) {
    private val inFlight = HashMap<TileKey, Job>()
    private val retry = TileRetryPolicy()
    private val gate = Semaphore(6)

    fun request(wanted: List<TileKey>) {
        val wantedSet = wanted.toHashSet()
        val it = inFlight.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (e.key !in wantedSet) { e.value.cancel(); it.remove() }
        }
        val now = System.currentTimeMillis()
        for (key in wanted) {
            if (key in inFlight || memory.get(key) != null || !retry.mayRequest(key, now)) continue
            inFlight[key] = scope.launch { load(key) }
        }
    }

    /**
     * Loads the survey's Allsky preview (one file with all order-3 tiles) from disk or network.
     * Returns null when the survey has none or it can't be read. Cached on disk, so it also works offline.
     */
    suspend fun loadAllsky(): AllskyStore? = withContext(Dispatchers.IO) {
        val ext = survey.tileFormat.extension
        val diskKey = TileDiskKeys.allsky(survey)
        disk.get(diskKey)?.let { cached ->
            decode(cached)?.let { img -> AllskyStore.fromImage(img)?.let { return@withContext it } }
            disk.remove(diskKey)
        }
        packs?.get(diskKey)?.let { saved -> decode(saved)?.let { img -> AllskyStore.fromImage(img)?.let { return@withContext it } } }
        val r = fetcher.get("${survey.baseUrl}/Norder${AllskyLayout.ORDER}/Allsky.$ext")
        if (r is FetchResult.Ok) {
            val store = decode(r.bytes)?.let { AllskyStore.fromImage(it) }
            if (store != null) disk.put(diskKey, r.bytes)
            store
        } else null
    }

    /** Stop everything; call when the survey is switched. */
    fun close() {
        inFlight.values.forEach { it.cancel() }
        inFlight.clear()
    }

    private sealed interface Outcome {
        class Loaded(val bitmap: Bitmap) : Outcome
        data object Missing : Outcome
        data object Trouble : Outcome
    }

    private suspend fun load(key: TileKey) {
        val diskKey = TileDiskKeys.tile(survey, key)
        val me = currentCoroutineContext()[Job]
        try {
            // IO block returns an outcome only; every state change below happens on the main thread.
            val outcome: Outcome = try {
                gate.withPermit { withContext(Dispatchers.IO) { fetchAndDecode(key, diskKey) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "tile $key failed", e); Outcome.Trouble
            } catch (e: OutOfMemoryError) {
                Log.w(TAG, "tile $key: out of memory, trimming the tile cache", e)
                memory.trimToSize(memory.size() / 2); Outcome.Trouble
            }
            val now = System.currentTimeMillis()
            when (outcome) {
                is Outcome.Loaded -> {
                    memory.put(key, outcome.bitmap)
                    retry.markLoaded(key)
                    onNetworkTrouble(false)
                    onChanged()
                }
                Outcome.Missing -> retry.markMissing(key, now)
                Outcome.Trouble -> { retry.markFailed(key, now); onNetworkTrouble(true) }
            }
        } finally {
            // Only remove our own entry: a newer load of the same tile must stay registered.
            if (inFlight[key] === me) inFlight.remove(key)
        }
    }

    private suspend fun fetchAndDecode(key: TileKey, diskKey: String): Outcome {
        disk.get(diskKey)?.let { cached ->
            decode(cached)?.let { return Outcome.Loaded(it) }
            disk.remove(diskKey) // corrupt entry
        }
        packs?.get(diskKey)?.let { saved -> decode(saved)?.let { return Outcome.Loaded(it) } }
        return when (val r = fetcher.get(survey.tileUrl(key))) {
            is FetchResult.Ok -> {
                val bmp = decode(r.bytes)
                if (bmp != null) { disk.put(diskKey, r.bytes); Outcome.Loaded(bmp) } else Outcome.Trouble
            }
            is FetchResult.NotFound -> Outcome.Missing
            is FetchResult.Error -> Outcome.Trouble
        }
    }

    private fun decode(bytes: ByteArray): Bitmap? =
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)

    private companion object { const val TAG = "CosmoscopeTiles" }
}
