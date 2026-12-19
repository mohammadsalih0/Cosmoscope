package app.cosmoscope.link

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest
import java.util.Locale

/** Who is calling, and do two apps belong together. Identity comes from Android, never from request text. */
object LinkSecurity {

    fun isInstalled(context: Context, pkg: String): Boolean =
        try { context.packageManager.getPackageInfo(pkg, 0); true } catch (_: Exception) { false }

    @Suppress("DEPRECATION")
    fun certDigests(context: Context, pkg: String): Set<String> = try {
        val pm = context.packageManager
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
        } else {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures
        }
        (sigs ?: emptyArray()).map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.toSet()
    } catch (_: Exception) { emptySet() }

    fun sameSigner(context: Context, a: String, b: String): Boolean = try {
        context.packageManager.checkSignatures(a, b) == PackageManager.SIGNATURE_MATCH
    } catch (_: Exception) { false }

    /** Same code in both apps (computed from both certificates). Must stay identical to MuCephei's LinkSecurity.pairingCode. */
    fun pairingCode(context: Context, a: String, b: String): String {
        val data = listOf(a, b).sorted().joinToString("|") { p -> p + ":" + certDigests(context, p).sorted().joinToString(",") }
        val d = MessageDigest.getInstance("SHA-256").digest(data.toByteArray(Charsets.UTF_8))
        val n = ((d[0].toLong() and 0xFF) shl 24) or ((d[1].toLong() and 0xFF) shl 16) or ((d[2].toLong() and 0xFF) shl 8) or (d[3].toLong() and 0xFF)
        val six = (n % 1_000_000L).toInt()
        return String.format(Locale.ROOT, "%03d %03d", six / 1000, six % 1000)
    }

    fun shortFingerprint(context: Context, pkg: String): String =
        certDigests(context, pkg).sorted().firstOrNull()?.take(8)?.chunked(4)?.joinToString(" ")?.uppercase(Locale.ROOT) ?: "unknown"

    fun packagesForUid(context: Context, uid: Int): List<String> =
        context.packageManager.getPackagesForUid(uid)?.toList().orEmpty()

    private fun hex(b: ByteArray): String = b.joinToString("") { String.format(Locale.ROOT, "%02x", it) }
}
