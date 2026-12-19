package app.cosmoscope.core.hips

/**
 * When a tile that failed to load may be requested again.
 *  - "not found" (HTTP 404) is believed, but only for [missingRetryMs]: a server that answers 404 by mistake
 *    must not leave a hole in the sky until the app restarts. A tile that really does not exist costs one
 *    cheap request per minute while it is on screen.
 *  - any other failure waits [failedRetryMs].
 * Time is passed in so this can be tested without waiting.
 */
class TileRetryPolicy(
    private val missingRetryMs: Long = 60_000L,
    private val failedRetryMs: Long = 10_000L,
) {
    private val missingAt = HashMap<TileKey, Long>()
    private val failedAt = HashMap<TileKey, Long>()

    fun markMissing(key: TileKey, now: Long) { missingAt[key] = now }
    fun markFailed(key: TileKey, now: Long) { failedAt[key] = now }
    fun markLoaded(key: TileKey) { missingAt.remove(key); failedAt.remove(key) }
    fun clear() { missingAt.clear(); failedAt.clear() }

    fun mayRequest(key: TileKey, now: Long): Boolean {
        missingAt[key]?.let { if (now - it < missingRetryMs) return false }
        failedAt[key]?.let { if (now - it < failedRetryMs) return false }
        return true
    }
}
