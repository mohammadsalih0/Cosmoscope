package app.cosmoscope.core.gallery

import app.cosmoscope.core.hips.FetchResult
import app.cosmoscope.core.hips.HttpFetcher
import java.net.URLEncoder

/**
 * Client for ESA/Hubble and ESA/Webb image JSON. Like the NASA client, only a valid answer is
 * [NasaResult.Ok]; any HTTP problem or unreadable body is a [NasaResult.Failure].
 */
class EsaClient(
    private val fetcher: HttpFetcher,
    private val hubbleBase: String = "https://esahubble.org",
    private val webbBase: String = "https://esawebb.org",
) {
    suspend fun hubbleImage(id: String): NasaResult<GalleryItem> {
        val clean = id.trim()
        if (clean.isEmpty()) return NasaResult.Failure("empty image id")
        return fetch("${hubbleBase.trimEnd('/')}/images/${enc(clean)}/api/json/", EsaHubbleParser::parseRecord)
    }

    /** The full record for one Webb image id (credit, licence, sky position). */
    suspend fun webbImage(id: String): NasaResult<GalleryItem> {
        val clean = id.trim()
        if (clean.isEmpty()) return NasaResult.Failure("empty image id")
        return fetch("${webbBase.trimEnd('/')}/images/${enc(clean)}/api/json/", EsaWebbParser::parseRecord)
    }

    suspend fun webbPictureOfTheMonth(): NasaResult<List<GalleryItem>> =
        fetch("${webbBase.trimEnd('/')}/images/potm/json/", EsaWebbParser::parsePotmList)

    private suspend fun <T> fetch(url: String, parse: (String) -> T): NasaResult<T> =
        when (val r = fetcher.get(url)) {
            is FetchResult.Ok -> try {
                NasaResult.Ok(parse(r.bytes.toString(Charsets.UTF_8)))
            } catch (e: NasaFormatException) {
                NasaResult.Failure("Unexpected response from ESA: ${e.message}")
            }
            FetchResult.NotFound -> NasaResult.Failure("HTTP 404 from ESA (service problem or unknown id; cannot tell which)")
            is FetchResult.Error -> NasaResult.Failure(r.message)
        }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}
