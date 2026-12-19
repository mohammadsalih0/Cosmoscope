package app.cosmoscope.search

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.cosmoscope.core.catalog.BundledResolver
import app.cosmoscope.core.catalog.CatalogEntry
import app.cosmoscope.core.catalog.CatalogIndex
import app.cosmoscope.core.catalog.ChainResolver
import app.cosmoscope.core.catalog.OpenNgcCsv
import app.cosmoscope.core.catalog.ResolveOutcome
import app.cosmoscope.core.catalog.ResolvedObject
import app.cosmoscope.core.sky.SkyCamera
import app.cosmoscope.core.catalog.SesameResolver
import app.cosmoscope.data.AndroidHttpFetcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface CatalogState {
    data object Loading : CatalogState
    data class Ready(val objects: Int, val skippedRows: Int, val missingFiles: List<String>) : CatalogState
    data class Unavailable(val reason: String) : CatalogState
}

sealed interface OnlineState {
    data object Idle : OnlineState
    data object Searching : OnlineState
    data class Done(val outcome: ResolveOutcome) : OnlineState
}

/** Loads the bundled OpenNGC files once and answers typed searches (offline only for now). */
class SearchController(private val context: Context, private val scope: CoroutineScope) {
    var catalog: CatalogState by mutableStateOf(CatalogState.Loading)
        private set
    var query: String by mutableStateOf("")
        private set
    var outcome: ResolveOutcome? by mutableStateOf(null)
        private set

    /** Online lookup runs only when the person taps for it, because it sends their text to CDS mirrors. */
    var online: OnlineState by mutableStateOf(OnlineState.Idle)
        private set

    private val sesame = SesameResolver(AndroidHttpFetcher())
    private var onlineJob: Job? = null
    private var chain: ChainResolver? = null
    @Volatile private var index: CatalogIndex? = null
    private var searchJob: Job? = null

    init {
        scope.launch {
            catalog = try {
                withContext(Dispatchers.IO) { load() }
            } catch (e: Exception) {
                CatalogState.Unavailable(app.cosmoscope.errors.Friendly.raw(e))
            }
        }
    }

    private fun load(): CatalogState {
        val entries = ArrayList<app.cosmoscope.core.catalog.CatalogEntry>()
        var skipped = 0
        val missing = mutableListOf<String>()
        for (file in FILES) {
            val stream = try { context.assets.open("catalog/$file") } catch (e: java.io.FileNotFoundException) {
                missing += file; continue
            }
            stream.bufferedReader().useLines { lines ->
                val r = OpenNgcCsv.parse(lines)
                entries += r.entries; skipped += r.skippedRows
            }
        }
        if (entries.isEmpty()) return CatalogState.Unavailable("Catalogue files not found in the app (${missing.joinToString()})")
        val built = CatalogIndex(entries)
        index = built
        chain = ChainResolver(listOf(BundledResolver(built)))
        return CatalogState.Ready(entries.size, skipped, missing)
    }

    fun onQuery(text: String) {
        query = text
        searchJob?.cancel()
        onlineJob?.cancel()
        online = OnlineState.Idle
        if (text.isBlank()) { outcome = null; return }
        searchJob = scope.launch {
            delay(120) // debounce typing
            val c = chain ?: return@launch
            outcome = withContext(Dispatchers.Default) { c.resolve(text) }
        }
    }

    fun searchOnline() {
        val q = query.trim()
        if (q.isEmpty() || online == OnlineState.Searching) return
        onlineJob?.cancel()
        online = OnlineState.Searching
        onlineJob = scope.launch { online = OnlineState.Done(sesame.resolve(q)) }
    }

    /** Catalogue objects worth marking in this view (empty until the catalogue has loaded). */
    fun markersIn(cam: SkyCamera, widthPx: Double, heightPx: Double): List<CatalogEntry> =
        index?.inView(cam, widthPx, heightPx, 60).orEmpty()

    fun reset() { searchJob?.cancel(); onlineJob?.cancel(); query = ""; outcome = null; online = OnlineState.Idle }

    private companion object {
        val FILES = listOf("NGC.csv", "addendum.csv")
    }
}

internal fun ResolvedObject.subtitle(): String =
    listOfNotNull(type?.let { typeLabel(it) }, source.takeIf { it.isNotBlank() }).joinToString(" · ")

/** OpenNGC type codes (from NGC_guide.txt) as readable text. Unknown codes pass through. */
internal fun typeLabel(code: String): String = when (code) {
    "*" -> "Star"; "**" -> "Double star"; "*Ass" -> "Star association"
    "OCl" -> "Open cluster"; "GCl" -> "Globular cluster"; "Cl+N" -> "Cluster + nebula"
    "G" -> "Galaxy"; "GPair" -> "Galaxy pair"; "GTrpl" -> "Galaxy triplet"; "GGroup" -> "Galaxy group"
    "PN" -> "Planetary nebula"; "HII" -> "HII region"; "DrkN" -> "Dark nebula"
    "EmN" -> "Emission nebula"; "Neb" -> "Nebula"; "RfN" -> "Reflection nebula"
    "SNR" -> "Supernova remnant"; "Nova" -> "Nova"; "Other" -> "Other"
    else -> code
}
