package app.cosmoscope.gallery

import app.cosmoscope.data.NetworkGate
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

sealed interface DownloadResult {
    class Ok(val file: File) : DownloadResult
    class TooLarge(val bytes: Long) : DownloadResult
    class Failed(val message: String) : DownloadResult
}

/**
 * Keeps full-resolution originals in the app's cache folder (the system may clear it) so they can be
 * viewed region by region without holding a whole file in memory. Streams to a .part file, renames when
 * complete, refuses files over [MAX_FILE_BYTES], and keeps the folder under [MAX_TOTAL_BYTES].
 */
class OriginalStore(private val dir: File) {

    suspend fun obtain(url: String, name: String, onProgress: (done: Long, total: Long) -> Unit): DownloadResult =
        withContext(Dispatchers.IO) { download(url, name, onProgress) { isActive } }

    private fun download(url: String, name: String, onProgress: (Long, Long) -> Unit, stillActive: () -> Boolean): DownloadResult {
        if (!url.startsWith("https://")) return DownloadResult.Failed("Refusing a non-https download.")
        val target = File(dir, name)
        if (target.length() > 0) {
            target.setLastModified(System.currentTimeMillis())
            return DownloadResult.Ok(target)
        }
        NetworkGate.blockedReason()?.let { return DownloadResult.Failed(it) }
        dir.mkdirs()
        val part = File(dir, "$name.part")
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "Cosmoscope")
            }
            val code = conn.responseCode
            if (code != 200) return DownloadResult.Failed("HTTP $code from the image server.")
            val total = conn.contentLengthLong                   // -1 when the server does not say
            if (total > MAX_FILE_BYTES) return DownloadResult.TooLarge(total)
            var done = 0L
            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (!stillActive()) { part.delete(); return DownloadResult.Failed("Cancelled.") }
                        val n = input.read(buf)
                        if (n < 0) break
                        done += n
                        if (done > MAX_FILE_BYTES) { part.delete(); return DownloadResult.TooLarge(done) }
                        out.write(buf, 0, n)
                        onProgress(done, total)
                    }
                }
            }
            if (done == 0L) { part.delete(); return DownloadResult.Failed("The server sent an empty file.") }
            if (!part.renameTo(target)) { part.delete(); return DownloadResult.Failed("Could not save the downloaded file.") }
            trim(keep = target)
            return DownloadResult.Ok(target)
        } catch (e: IOException) {
            part.delete()
            return DownloadResult.Failed(app.cosmoscope.errors.Friendly.raw(e))
        } finally {
            conn?.disconnect()
        }
    }

    private fun trim(keep: File) {
        val files = dir.listFiles { f -> f.isFile && f.extension != "part" }?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= MAX_TOTAL_BYTES) break
            if (f == keep) continue
            total -= f.length()
            f.delete()
        }
    }

    companion object {
        const val MAX_FILE_BYTES = 150L * 1024 * 1024
        const val MAX_TOTAL_BYTES = 400L * 1024 * 1024

        /** Safe file name for a record id plus its extension. */
        fun fileName(nasaId: String, extension: String): String =
            nasaId.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100) + "." + extension
    }
}
