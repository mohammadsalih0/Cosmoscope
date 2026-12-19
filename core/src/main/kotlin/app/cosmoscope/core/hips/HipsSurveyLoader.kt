package app.cosmoscope.core.hips

import app.cosmoscope.core.cache.DiskCache

/**
 * Fetches and caches a survey's `properties`. Tries each base URL in order (primary first, then
 * mirrors that carry the same data), and falls back to a cached copy when none answer.
 */
class HipsSurveyLoader(private val fetcher: HttpFetcher, private val cache: DiskCache) {
    /** Blocking disk access inside: call from an IO dispatcher. */
    suspend fun load(baseUrls: List<String>): LoadedSurvey {
        require(baseUrls.isNotEmpty()) { "no survey URLs" }
        val bases = baseUrls.map { it.trimEnd('/') }
        val path = "properties/" + DiskCache.sanitize(bases.first())
        val attempts = mutableListOf<String>()

        for (base in bases) {
            val url = "$base/properties"
            when (val r = fetcher.get(url)) {
                is FetchResult.Ok -> {
                    cache.put(path, r.bytes)
                    val text = r.bytes.toString(Charsets.UTF_8)
                    return LoadedSurvey(HipsSurvey.fromProperties(base, HipsProperties.parse(text)), false)
                }
                is FetchResult.NotFound -> attempts += "$url -> HTTP 404"
                is FetchResult.Error -> attempts += "$url -> ${r.message}"
            }
        }

        val cached = cache.get(path)
        if (cached != null) {
            val text = cached.toString(Charsets.UTF_8)
            return LoadedSurvey(HipsSurvey.fromProperties(bases.first(), HipsProperties.parse(text)), true)
        }
        throw HipsException("Could not load survey. " + attempts.joinToString("; "))
    }
}

data class LoadedSurvey(val survey: HipsSurvey, val fromCache: Boolean)
