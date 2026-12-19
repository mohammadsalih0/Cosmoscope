package app.cosmoscope.data

import app.cosmoscope.core.hips.FetchResult
import android.util.Log
import app.cosmoscope.core.hips.HttpFetcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume

/**
 * Plain HttpURLConnection (not deprecated; gzip handled transparently). Cancelling the calling
 * coroutine disconnects the socket immediately, so fast panning doesn't queue stale tile requests.
 * Swap for OkHttp/Ktor behind [HttpFetcher] later if HTTP/2 multiplexing is needed.
 */
class AndroidHttpFetcher : HttpFetcher {
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override suspend fun get(url: String): FetchResult = suspendCancellableCoroutine { cont ->
        NetworkGate.blockedReason()?.let { reason ->
            cont.resume(FetchResult.Error(reason)); return@suspendCancellableCoroutine
        }
        val conn = try {
            URL(url).openConnection() as HttpURLConnection
        } catch (e: Exception) {
            cont.resume(FetchResult.Error(e.message ?: "bad url")); return@suspendCancellableCoroutine
        }
        val job = ioScope.launch {
            val result: FetchResult = try {
                conn.connectTimeout = 10_000
                conn.readTimeout = 20_000
                conn.setRequestProperty("User-Agent", USER_AGENT)
                val code = conn.responseCode
                Log.d(TAG, "GET $url -> $code (final ${conn.url})")
                when (code) {
                    200 -> FetchResult.Ok(conn.inputStream.use { it.readBytes() })
                    404 -> FetchResult.NotFound        // partial surveys answer 404 outside coverage
                    else -> FetchResult.Error("HTTP $code")
                }
            } catch (e: Exception) {
                Log.w(TAG, "GET $url failed", e).let { FetchResult.Error(e.javaClass.simpleName + ": " + (e.message ?: "")) }
            } finally {
                conn.disconnect()
            }
            if (cont.isActive) cont.resume(result)
        }
        cont.invokeOnCancellation { conn.disconnect(); job.cancel() }
    }

    private companion object {
        const val TAG = "CosmoscopeHttp"
        const val USER_AGENT = "Cosmoscope/0.1 (Android; HiPS viewer)"
    }
}
