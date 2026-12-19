package app.cosmoscope.core.places

import app.cosmoscope.core.catalog.ResolvedObject
import kotlin.math.roundToLong

/** Pure list operations for favourites and recent history (newest first). */
object Places {
    fun key(o: ResolvedObject) = "${o.name.lowercase()}|${(o.raDeg * 1e4).roundToLong()}|${(o.decDeg * 1e4).roundToLong()}"

    fun contains(list: List<ResolvedObject>, o: ResolvedObject) = list.any { key(it) == key(o) }

    /** Puts [o] first, removing any earlier copy, and trims to [max]. */
    fun addFront(list: List<ResolvedObject>, o: ResolvedObject, max: Int): List<ResolvedObject> =
        (listOf(o) + list.filterNot { key(it) == key(o) }).take(max)

    /** Adds when absent, removes when present. */
    fun toggle(list: List<ResolvedObject>, o: ResolvedObject, max: Int): List<ResolvedObject> =
        if (contains(list, o)) list.filterNot { key(it) == key(o) } else addFront(list, o, max)

    /** Current items first, then anything loaded from disk that is not already there. */
    fun merge(current: List<ResolvedObject>, loaded: List<ResolvedObject>, max: Int): List<ResolvedObject> =
        (current + loaded).distinctBy { key(it) }.take(max)
}

/** Tab-separated, one place per line: name, ra, dec, type, size, source. Lenient on read. */
object PlaceCodec {
    fun encode(items: List<ResolvedObject>): String = items.joinToString("\n") { o ->
        listOf(o.name, o.raDeg.toString(), o.decDeg.toString(), o.type.orEmpty(), o.sizeArcmin?.toString().orEmpty(), o.source)
            .joinToString("\t") { f -> f.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ') }
    }

    fun decode(text: String): List<ResolvedObject> = text.lineSequence().mapNotNull { line ->
        val f = line.split('\t')
        if (f.size < 6) return@mapNotNull null
        val ra = f[1].toDoubleOrNull() ?: return@mapNotNull null
        val dec = f[2].toDoubleOrNull() ?: return@mapNotNull null
        if (f[0].isBlank() || ra !in 0.0..360.0 || dec !in -90.0..90.0) return@mapNotNull null
        ResolvedObject(f[0], ra, dec, f[3].ifEmpty { null }, f[4].toDoubleOrNull(), f[5])
    }.toList()
}
