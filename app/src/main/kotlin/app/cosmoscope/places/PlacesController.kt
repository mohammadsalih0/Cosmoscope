package app.cosmoscope.places

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.cosmoscope.core.catalog.ResolvedObject
import app.cosmoscope.core.places.PlaceCodec
import app.cosmoscope.core.places.Places
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Favourites and recent places, stored as small text files in the app's private storage (never uploaded). */
class PlacesController(context: Context, private val scope: CoroutineScope) {
    private val favFile = File(context.filesDir, "favorites.tsv")
    private val recentFile = File(context.filesDir, "recent.tsv")
    private val writeLock = Mutex() // keeps writes in the order they were requested

    var favorites: List<ResolvedObject> by mutableStateOf(emptyList())
        private set
    var recent: List<ResolvedObject> by mutableStateOf(emptyList())
        private set

    init {
        scope.launch {
            val (f, r) = withContext(Dispatchers.IO) { read(favFile) to read(recentFile) }
            favorites = Places.merge(favorites, f, MAX_FAVORITES) // keep anything saved before the load finished
            recent = Places.merge(recent, r, MAX_RECENT)
        }
    }

    fun isFavorite(o: ResolvedObject) = Places.contains(favorites, o)

    fun visit(o: ResolvedObject) {
        recent = Places.addFront(recent, o, MAX_RECENT)
        save(recentFile, recent)
    }

    fun toggleFavorite(o: ResolvedObject) {
        favorites = Places.toggle(favorites, o, MAX_FAVORITES)
        save(favFile, favorites)
    }

    fun clearRecent() {
        recent = emptyList()
        save(recentFile, recent)
    }

    private fun read(f: File): List<ResolvedObject> =
        try { if (f.exists()) PlaceCodec.decode(f.readText()) else emptyList() } catch (e: Exception) { emptyList() }

    private fun save(f: File, items: List<ResolvedObject>) {
        val text = PlaceCodec.encode(items)
        scope.launch {
            writeLock.withLock {
                withContext(Dispatchers.IO) {
                    try {
                        val tmp = File(f.parentFile, f.name + ".tmp")
                        tmp.writeText(text)
                        if (!tmp.renameTo(f)) f.writeText(text)
                    } catch (e: Exception) { /* saving is best-effort; the in-memory list stays correct */ }
                }
            }
        }
    }

    private companion object {
        const val MAX_FAVORITES = 500
        const val MAX_RECENT = 30
    }
}
