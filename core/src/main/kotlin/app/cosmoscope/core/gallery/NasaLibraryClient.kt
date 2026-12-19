package app.cosmoscope.core.gallery

import app.cosmoscope.core.hips.FetchResult
import app.cosmoscope.core.hips.HttpFetcher
import java.net.URLEncoder

/**
 * Client for the keyless NASA Image and Video Library (images-api.nasa.gov).
 * Any non-200 answer, transport error or unreadable body is a [NasaResult.Failure]: a down service
 * (or an outage page served with a 404, as CDS did) must never look like "no results".
 * Only a valid envelope with zero items is an empty result.
 */
class NasaLibraryClient(
    private val fetcher: HttpFetcher,
    private val baseUrl: String = DEFAULT_BASE,
) {
    suspend fun search(query: String, page: Int = 1, mediaType: String = "image"): NasaResult<NasaSearchPage> {
        val q = query.trim()
        if (q.isEmpty()) return NasaResult.Ok(NasaSearchPage(emptyList(), 0, 0))
        val url = buildString {
            append(baseUrl.trimEnd('/')).append("/search?q=").append(enc(q.take(MAX_QUERY)))
            append("&media_type=").append(enc(mediaType))
            if (page > 1) append("&page=").append(page)         // the verified sample URL has no page parameter
        }
        return fetch(url, NasaSearchParser::parse)
    }

    suspend fun asset(nasaId: String): NasaResult<NasaAsset> {
        val id = nasaId.trim()
        if (id.isEmpty()) return NasaResult.Failure("empty nasa_id")
        return fetch(baseUrl.trimEnd('/') + "/asset/" + enc(id), NasaAssetParser::parse)
    }

    private suspend fun <T> fetch(url: String, parse: (String) -> T): NasaResult<T> =
        when (val r = fetcher.get(url)) {
            is FetchResult.Ok -> try {
                NasaResult.Ok(parse(r.bytes.toString(Charsets.UTF_8)))
            } catch (e: NasaFormatException) {
                NasaResult.Failure("Unexpected response from the NASA library: ${e.message}")
            }
            FetchResult.NotFound -> NasaResult.Failure("HTTP 404 from the NASA library (service problem or unknown id; cannot tell which)")
            is FetchResult.Error -> NasaResult.Failure(r.message)
        }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    companion object {
        const val DEFAULT_BASE = "https://images-api.nasa.gov"
        const val MAX_QUERY = 120
    }
}
