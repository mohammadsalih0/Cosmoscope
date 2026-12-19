package app.cosmoscope.sky

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.cosmoscope.core.cache.DiskCache
import app.cosmoscope.core.hips.AllskyLayout
import app.cosmoscope.core.hips.FetchResult
import app.cosmoscope.core.hips.HipsSurvey
import app.cosmoscope.core.hips.HttpFetcher
import app.cosmoscope.core.hips.TileDiskKeys
import app.cosmoscope.core.hips.TileKey
import app.cosmoscope.core.packs.PackIndex
import app.cosmoscope.core.packs.PackRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Offline areas (7.3): tiles saved for good, in app storage, apart from the size-limited cache. Each area keeps the survey's
 * own credit and licence text. NOT compiled or run by the assistant.
 * Layout: `files/packs/tiles/` (same file names as the cache, shared between areas), `files/packs/index.tsv` (records),
 * `files/packs/<id>.keys` (which tile files an area uses, so deleting one area keeps tiles another still needs).
 */
class OfflinePacks(context: Context, private val fetcher: HttpFetcher) {
    private val dir = File(context.filesDir, "packs")
    /** Read by the tile loader. Never evicts by size: the user deletes areas. */
    val store = DiskCache(File(dir, "tiles"), Long.MAX_VALUE / 4)
    private val indexFile = File(dir, "index.tsv")

    var packs: List<PackRecord> by mutableStateOf(readIndex())
        private set

    private fun readIndex(): List<PackRecord> = try { if (indexFile.isFile) PackIndex.parse(indexFile.readText()) else emptyList() } catch (e: java.io.IOException) { emptyList() }
    private fun writeIndex(list: List<PackRecord>) {
        dir.mkdirs()
        val tmp = File(dir, "index.tsv.tmp")
        tmp.writeText(PackIndex.serialize(list))
        if (!tmp.renameTo(indexFile)) { indexFile.delete(); tmp.renameTo(indexFile) }
        packs = list
    }
    private fun keysFile(id: String) = File(dir, "$id.keys")
    private fun keysOf(id: String): Set<String> = try { keysFile(id).takeIf { it.isFile }?.readLines()?.toSet() ?: emptySet() } catch (e: java.io.IOException) { emptySet() }

    fun totalMb(): Int = (packs.sumOf { it.bytes } / (1024 * 1024)).toInt()

    /** Returns null when saved, otherwise a short reason (shown to the user). [onProgress] gets (done, total). */
    suspend fun save(survey: HipsSurvey, tiles: List<TileKey>, name: String, onProgress: (Int, Int) -> Unit): app.cosmoscope.errors.FriendlyError? = withContext(Dispatchers.IO) {
        if (!survey.credit.isComplete) return@withContext app.cosmoscope.errors.FriendlyError("This survey states no credit, so it is not saved offline.")
        if (tiles.isEmpty()) return@withContext app.cosmoscope.errors.FriendlyError("Nothing to save here.")
        val ext = survey.tileFormat.extension
        val wanted = ArrayList<Pair<String, String>>(tiles.size + 1)
        wanted += TileDiskKeys.allsky(survey) to "${survey.baseUrl}/Norder${AllskyLayout.ORDER}/Allsky.$ext"
        tiles.forEach { wanted += TileDiskKeys.tile(survey, it) to survey.tileUrl(it) }

        val have = java.util.Collections.synchronizedList(ArrayList<String>())
        val done = AtomicInteger(); val bytes = AtomicLong(); val errors = AtomicInteger()
        val firstError = java.util.concurrent.atomic.AtomicReference<String?>(null)
        val gate = Semaphore(4)
        try {
            coroutineScope {
                wanted.map { (diskKey, url) ->
                    async {
                        gate.withPermit {
                            val existing = store.get(diskKey)
                            val r = if (existing != null) FetchResult.Ok(existing) else fetcher.get(url)
                            when (r) {
                                is FetchResult.Ok -> { if (existing == null) store.put(diskKey, r.bytes); have += diskKey; bytes.addAndGet(r.bytes.size.toLong()) }
                                FetchResult.NotFound -> {}                     // outside the survey's coverage: nothing to save
                                is FetchResult.Error -> { errors.incrementAndGet(); firstError.compareAndSet(null, r.message) }
                            }
                            onProgress(done.incrementAndGet(), wanted.size)
                        }
                    }
                }.awaitAll()
            }
        } catch (e: CancellationException) {
            discard(have.toList(), null); throw e
        }
        if (errors.get() > 0) {
            discard(have.toList(), null)
            val f = app.cosmoscope.errors.Friendly.explain(firstError.get() ?: "network problem", "Not saved: ${errors.get()} of ${wanted.size} tiles couldn't be downloaded.")
            return@withContext f.copy(details = "${errors.get()} of ${wanted.size} tiles failed. First error: ${firstError.get() ?: "none recorded"}")
        }
        val id = UUID.randomUUID().toString().replace("-", "").take(12)
        dir.mkdirs()
        keysFile(id).writeText(have.joinToString("\n"))
        val record = PackRecord(
            id, name, survey.id, survey.title, survey.credit.creditLine(), survey.credit.hipsLicense ?: "not stated",
            System.currentTimeMillis(), have.size, bytes.get(),
        )
        writeIndex(packs + record)
        null
    }

    fun delete(id: String) {
        val mine = keysOf(id)
        writeIndex(packs.filterNot { it.id == id })
        keysFile(id).delete()
        discard(mine.toList(), id)
    }

    /** Removes tile files that no remaining area (other than [exceptPack]) lists. */
    private fun discard(keys: List<String>, exceptPack: String?) {
        val stillUsed = packs.filter { it.id != exceptPack }.flatMapTo(HashSet()) { keysOf(it.id) }
        keys.filter { it !in stillUsed }.forEach { store.remove(it) }
    }
}
