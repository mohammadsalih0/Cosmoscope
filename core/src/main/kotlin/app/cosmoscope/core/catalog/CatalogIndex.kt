package app.cosmoscope.core.catalog

import app.cosmoscope.core.sky.SkyCamera
import java.util.TreeMap

/** In-memory search over bundled entries. Built once at startup. */
class CatalogIndex(entries: List<CatalogEntry>) {
    private val byKey = TreeMap<String, MutableList<CatalogEntry>>()
    private val byBrightness = entries.sortedWith(compareBy({ it.magnitude ?: 98.0 }, { it.id }))

    init {
        for (e in entries) {
            for (label in listOf(e.name) + e.aliases) {
                val key = NameNormalizer.normalize(label)
                if (key.isEmpty()) continue
                val bucket = byKey.getOrPut(key) { mutableListOf() }
                if (bucket.none { it.id == e.id }) bucket += e
            }
        }
    }

    /**
     * Ranked results: exact key, then prefix, then (3+ characters) substring. Within a rank,
     * brighter objects first. Each entry appears once.
     */
    fun search(query: String, limit: Int = 8): List<CatalogEntry> {
        val q = NameNormalizer.normalize(query)
        if (q.isEmpty() || limit <= 0) return emptyList()
        val out = LinkedHashMap<String, CatalogEntry>()

        fun add(list: Collection<CatalogEntry>) {
            for (e in list.sortedWith(compareBy({ it.magnitude ?: 99.0 }, { it.name }))) {
                if (out.size >= limit) return
                out.putIfAbsent(e.id, e)
            }
        }

        byKey[q]?.let { add(it) }
        if (out.size < limit) {
            val upper = q.dropLast(1) + (q.last() + 1)
            add(byKey.subMap(q, true, upper, false).filterKeys { it != q }.values.flatten())
        }
        if (out.size < limit && q.length >= 3) {
            add(byKey.filterKeys { it.contains(q) && !it.startsWith(q) }.values.flatten())
        }
        return out.values.toList()
    }

    /**
     * Objects to mark on screen: brightest first, at most [limit]. The faintest magnitude shown
     * depends on zoom so a wide view is not buried in markers; beyond 60 degrees nothing is marked.
     */
    fun inView(cam: SkyCamera, widthPx: Double, heightPx: Double, limit: Int): List<CatalogEntry> {
        val maxMag = when {
            cam.fovDeg > 60.0 -> return emptyList()
            cam.fovDeg > 25.0 -> 6.0
            cam.fovDeg > 8.0 -> 9.0
            cam.fovDeg > 2.0 -> 12.0
            else -> 99.0
        }
        val out = DoubleArray(2)
        val res = ArrayList<CatalogEntry>()
        for (e in byBrightness) {
            if ((e.magnitude ?: 98.0) > maxMag) break // sorted ascending: nothing fainter can qualify
            if (cam.projectInto(e.raDeg, e.decDeg, widthPx, heightPx, out) &&
                out[0] in -20.0..(widthPx + 20.0) && out[1] in -20.0..(heightPx + 20.0)
            ) {
                res += e
                if (res.size >= limit) break
            }
        }
        return res
    }
}
