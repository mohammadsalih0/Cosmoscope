package app.cosmoscope.core.hips

/** Platform-provided HTTP. Android and Linux each supply an implementation. */
interface HttpFetcher {
    suspend fun get(url: String): FetchResult
}

sealed interface FetchResult {
    class Ok(val bytes: ByteArray) : FetchResult
    data object NotFound : FetchResult
    class Error(val message: String) : FetchResult
}
