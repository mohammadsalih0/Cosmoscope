package app.cosmoscope.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import app.cosmoscope.errors.Friendly
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Update checking and installing.
 *
 *  - Checking is cheap: the version file is fetched at most every six hours (or on request), with an ETag so an
 *    unchanged file costs almost nothing, and the last answer is kept for offline use.
 *  - Downloading resumes after an interruption, checks free space, verifies the SHA-256 when the file gives one,
 *    and reuses an APK that is already downloaded.
 *  - Before installing, the APK is opened and checked to be this app at exactly the announced version code. That
 *    stops a mistyped version.json from putting people in an endless "update available" loop.
 */
object UpdateManager {
    private const val TAG = "UpdateManager"
    private const val VERSION_JSON_URL = "https://raw.githubusercontent.com/mohammadsalih0/Cosmoscope/main/version.json"
    private const val UPDATES_DIR = "updates"
    private const val PREFS = "update_state"
    private const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
    private const val SNOOZE_MS = 24 * 60 * 60 * 1000L

    fun currentVersionCode(context: Context): Int {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) info.longVersionCode.toInt()
        else @Suppress("DEPRECATION") info.versionCode
    }

    /** True when the update cannot be skipped: marked forced, or this install is older than the oldest still supported. */
    fun isForced(context: Context, info: UpdateInfo): Boolean =
        info.forceUpdate || (info.minSupportedVersionCode > 0 && currentVersionCode(context) < info.minSupportedVersionCode)

    fun cleanupOldApks(context: Context) {
        try {
            File(context.cacheDir, UPDATES_DIR).listFiles()?.forEach { f ->
                if (f.name.endsWith(".apk")) {
                    // Keep an APK that is the version we are about to offer (it may be reused); remove the rest.
                    val offered = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("offered_code", -1)
                    if (!f.name.contains("-$offered.apk") || currentVersionCode(context) >= offered) f.delete()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error cleaning up old APKs", e)
        }
    }

    /** A JSON primitive (string, number, boolean) as text; null for missing, null or nested values. */
    private fun JSONObject.prim(name: String): String? = when (val v = opt(name)) {
        is String, is Number, is Boolean -> v.toString()
        else -> null
    }

    private fun JSONObject.int(name: String): Int? = prim(name)?.trim()?.toDoubleOrNull()?.toInt()

    private fun JSONObject.str(name: String): String? = prim(name)

    private fun parse(json: String): UpdateInfo? = try {
        val o = JSONObject(json)
        val code = o.int("versionCode")
        val name = o.str("versionName")
        val url = o.str("downloadUrl")
        if (code == null || name.isNullOrBlank() || url.isNullOrBlank()) null
        else UpdateInfo(
            versionCode = code,
            versionName = name,
            downloadUrl = url,
            releaseUrl = o.str("releaseUrl") ?: url,
            sha256 = o.str("sha256")?.takeIf { it.isNotBlank() },
            changelog = o.str("changelog").orEmpty(),
            forceUpdate = o.str("forceUpdate")?.toBoolean() ?: false,
            minSupportedVersionCode = o.int("minSupportedVersionCode") ?: 0
        )
    } catch (e: Exception) {
        null
    }

    /** The newer version, if there is one. [force] skips the six-hour wait. Offline, the last known answer is used. */
    suspend fun checkForUpdates(context: Context, force: Boolean = false): UpdateInfo? = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var json = prefs.getString("cached_json", null)
        val due = force || json == null || System.currentTimeMillis() - prefs.getLong("last_check", 0L) > CHECK_INTERVAL_MS
        if (due) {
            try {
                val conn = (URL(VERSION_JSON_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    setRequestProperty("User-Agent", "Cosmoscope-Android-App")
                    setRequestProperty("Cache-Control", "no-cache")
                    prefs.getString("etag", null)?.let { if (json != null) setRequestProperty("If-None-Match", it) }
                }
                try {
                    when (conn.responseCode) {
                        HttpURLConnection.HTTP_OK -> {
                            json = conn.inputStream.bufferedReader().use { it.readText() }
                            prefs.edit().putString("cached_json", json).putString("etag", conn.getHeaderField("ETag"))
                                .putLong("last_check", System.currentTimeMillis()).apply()
                        }
                        HttpURLConnection.HTTP_NOT_MODIFIED -> prefs.edit().putLong("last_check", System.currentTimeMillis()).apply()
                        else -> Log.w(TAG, "Version file answered HTTP ${conn.responseCode}")
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not check for updates (offline?)", e)
            }
        }
        val info = json?.let { parse(it) } ?: return@withContext null
        val current = currentVersionCode(context)
        if (info.versionCode > current) {
            prefs.edit().putInt("offered_code", info.versionCode).apply()
            info
        } else null
    }

    /** "Later" hides the prompt for a day (not for forced updates). */
    fun snooze(context: Context, info: UpdateInfo) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("snoozed_${info.versionCode}", System.currentTimeMillis()).apply()
    }

    fun shouldPrompt(context: Context, info: UpdateInfo): Boolean {
        if (isForced(context, info)) return true
        val at = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("snoozed_${info.versionCode}", 0L)
        return System.currentTimeMillis() - at > SNOOZE_MS
    }

    suspend fun downloadAndVerifyApk(
        context: Context,
        updateInfo: UpdateInfo,
        onStateChanged: (DownloadState) -> Unit,
    ): File? = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            onStateChanged(DownloadState.Downloading(0f))
            val dir = File(context.cacheDir, UPDATES_DIR).apply { mkdirs() }
            val apk = File(dir, "Cosmoscope-${updateInfo.versionName}-${updateInfo.versionCode}.apk")
            val part = File(dir, apk.name + ".part")

            // Already downloaded and still good: no need to fetch it again.
            if (apk.exists()) {
                val problem = verify(context, apk, updateInfo)
                if (problem == null) { onStateChanged(DownloadState.ReadyToInstall(apk)); return@withContext apk }
                apk.delete()
            }
            dir.listFiles()?.filter { it.name.endsWith(".apk") || (it.name.endsWith(".part") && it != part) }?.forEach { it.delete() }

            var resumeFrom = if (part.exists()) part.length() else 0L
            var attempt = 0
            while (true) {
                attempt++
                conn = (URL(updateInfo.downloadUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "Cosmoscope-Android-App")
                    if (resumeFrom > 0) setRequestProperty("Range", "bytes=$resumeFrom-")
                }
                val code = conn.responseCode
                if (code == 416 && attempt == 1) { part.delete(); resumeFrom = 0; conn.disconnect(); continue }
                if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                    val f = Friendly.explain("HTTP $code from the download server", "The update couldn't be downloaded.")
                    onStateChanged(DownloadState.Error(f.message, f.details))
                    return@withContext null
                }
                val append = code == HttpURLConnection.HTTP_PARTIAL
                if (!append) resumeFrom = 0
                val remaining = conn.contentLengthLong
                val total = if (remaining > 0) remaining + resumeFrom else -1L
                if (total > 0 && dir.usableSpace < (total - resumeFrom) + 8L * 1024 * 1024) {
                    onStateChanged(DownloadState.Error("There isn't enough free space for the update. It needs about ${total / 1_048_576 + 8} MB."))
                    return@withContext null
                }
                conn.inputStream.use { input ->
                    FileOutputStream(part, append).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = resumeFrom
                        var lastPercent = -1
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            done += n
                            currentCoroutineContext().ensureActive()
                            if (total > 0) {
                                val pct = (done * 100 / total).toInt()
                                if (pct != lastPercent) { lastPercent = pct; onStateChanged(DownloadState.Downloading(done.toFloat() / total)) }
                            }
                        }
                    }
                }
                break
            }
            if (apk.exists()) apk.delete()
            if (!part.renameTo(apk)) { part.copyTo(apk, overwrite = true); part.delete() }

            onStateChanged(DownloadState.Verifying)
            val problem = verify(context, apk, updateInfo)
            if (problem != null) {
                apk.delete()
                onStateChanged(if (problem == "hash") DownloadState.CorruptHashMismatch else DownloadState.Error(problem))
                return@withContext null
            }
            onStateChanged(DownloadState.ReadyToInstall(apk))
            apk
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error downloading or verifying APK", e)
            // The partial file stays, so the next try resumes instead of starting over.
            val f = Friendly.explain(e, "The update couldn't be downloaded.")
            onStateChanged(DownloadState.Error(f.message, f.details))
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** Null when the file is fine; "hash" for a checksum mismatch; otherwise a sentence for the user. */
    private fun verify(context: Context, apk: File, info: UpdateInfo): String? {
        if (!info.sha256.isNullOrBlank() && !computeSha256(apk).equals(info.sha256, ignoreCase = true)) return "hash"
        val pkg = context.packageManager.getPackageArchiveInfo(apk.path, 0)
            ?: return "The downloaded file is not a valid app package."
        if (pkg.packageName != context.packageName) return "The downloaded file belongs to a different app."
        val code = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) pkg.longVersionCode.toInt()
        else @Suppress("DEPRECATION") pkg.versionCode
        if (code != info.versionCode) {
            return "The file's version ($code) does not match the announced one (${info.versionCode}). Installing it could make the update prompt repeat, so it was not installed."
        }
        if (code <= currentVersionCode(context)) return "The file is not newer than the version already installed."
        return null
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { fis ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = fis.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun installApk(context: Context, file: File) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                // First time: Android needs the user to allow installs from this app.
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                return
            }
            val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.linkshare", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to install APK", e)
            android.widget.Toast.makeText(context, "The update couldn't be opened for installing. Try the release page instead.", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    fun openReleasePage(context: Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open release page", e)
        }
    }
}
