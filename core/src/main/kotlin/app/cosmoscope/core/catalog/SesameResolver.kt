package app.cosmoscope.core.catalog

import app.cosmoscope.core.hips.FetchResult
import app.cosmoscope.core.hips.HttpFetcher
import java.net.URLEncoder

/**
 * Online name lookup through CDS Sesame mirrors, tried in order. The typed text is sent to the
 * mirror, so callers should only use this after the person asks for an online search.
 *
 * A mirror that is down or returns something that is not a complete Sesame answer is skipped and
 * recorded. A complete answer with no coordinates is authoritative "not found". Only when every
 * mirror failed do we report inconclusive.
 */
class SesameResolver(
    private val fetcher: HttpFetcher,
    private val mirrors: List<String> = DEFAULT_MIRRORS,
) {
    suspend fun resolve(query: String): ResolveOutcome {
        val q = query.trim()
        if (q.isEmpty() || q.length > MAX_QUERY) return ResolveOutcome(emptyList(), emptyList())
        val suffix = "/-oI/A?" + URLEncoder.encode(q, "UTF-8").replace("+", "%20")
        val failures = mutableListOf<Pair<String, String>>()
        for (base in mirrors) {
            val host = base.substringAfter("://").substringBefore('/')
            when (val r = fetcher.get(base.trimEnd('/') + suffix)) {
                is FetchResult.Ok -> try {
                    val found = SesameParser.parse(r.bytes.toString(Charsets.UTF_8), q)
                    return ResolveOutcome(found, emptyList()) // a mirror answered: earlier failures no longer matter
                } catch (e: SesameFormatException) {
                    failures += host to (e.message ?: "bad response")
                }
                FetchResult.NotFound -> failures += host to "HTTP 404"
                is FetchResult.Error -> failures += host to r.message
            }
        }
        return ResolveOutcome(emptyList(), failures)
    }

    companion object {
        const val MAX_QUERY = 80
        /** Harvard answered correctly in a real phone test (2026-11-21); IDIA is documented by CDS but not yet tested. */
        val DEFAULT_MIRRORS = listOf(
            "https://vizier.cfa.harvard.edu/viz-bin/nph-sesame",
            "https://vizier.idia.ac.za/viz-bin/nph-sesame",
        )
    }
}
