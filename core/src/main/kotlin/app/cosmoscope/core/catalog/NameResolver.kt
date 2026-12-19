package app.cosmoscope.core.catalog

/**
 * Anything that can turn a typed name into positions. Blocking by design (core has no coroutine
 * dependency); the app calls it from Dispatchers.IO.
 */
interface NameResolver {
    val id: String
    fun resolve(query: String): List<ResolvedObject>
}

data class ResolveOutcome(
    val results: List<ResolvedObject>,
    /** (resolver id, message) for every resolver that threw before one answered. */
    val failures: List<Pair<String, String>>,
) {
    /** Nothing found AND a resolver failed: "not found" would be a guess, so say "couldn't check". */
    val inconclusive: Boolean get() = results.isEmpty() && failures.isNotEmpty()
}

/**
 * Tries resolvers in order, stopping at the first that returns results. A resolver that throws
 * (network down, CDS incident) is recorded and skipped, never treated as "no such object".
 */
class ChainResolver(private val resolvers: List<NameResolver>) {
    fun resolve(query: String): ResolveOutcome {
        val failures = mutableListOf<Pair<String, String>>()
        for (r in resolvers) {
            try {
                val found = r.resolve(query)
                if (found.isNotEmpty()) return ResolveOutcome(found, failures)
            } catch (e: Exception) {
                failures += r.id to (e.message ?: e::class.simpleName.orEmpty())
            }
        }
        return ResolveOutcome(emptyList(), failures)
    }
}

/** Offline resolver over the bundled catalogue. */
class BundledResolver(private val index: CatalogIndex, override val id: String = "bundled") : NameResolver {
    override fun resolve(query: String): List<ResolvedObject> =
        index.search(query).map { it.toResolved() }
}

fun CatalogEntry.toResolved() = ResolvedObject(
    name, raDeg, decDeg, type, sizeArcmin, source, aliases = aliases.take(8), magnitude = magnitude,
)
