package app.cosmoscope.link

import android.content.Context
import app.cosmoscope.core.catalog.CatalogEntry
import app.cosmoscope.core.catalog.CatalogIndex
import app.cosmoscope.core.catalog.OpenNgcCsv

/**
 * The bundled catalogue for Link API name lookups, loaded once per process on first use. It is a second, independent
 * load of the same two asset files the search box uses (the search box's copy lives inside the screen and cannot be
 * reached from a provider call). Offline only.
 */
internal object LinkCatalog {
    private val files = listOf("NGC.csv", "addendum.csv")
    @Volatile private var index: CatalogIndex? = null

    @Synchronized
    fun get(context: Context): CatalogIndex? {
        index?.let { return it }
        val entries = ArrayList<CatalogEntry>()
        for (f in files) {
            val stream = try { context.applicationContext.assets.open("catalog/$f") } catch (_: java.io.FileNotFoundException) { continue }
            stream.bufferedReader().useLines { entries += OpenNgcCsv.parse(it).entries }
        }
        if (entries.isEmpty()) return null
        return CatalogIndex(entries).also { index = it }
    }
}
