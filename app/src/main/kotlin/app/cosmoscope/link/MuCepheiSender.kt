package app.cosmoscope.link

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import java.io.File

/**
 * Offers a picture to MuCephei as its wallpaper. Nothing is installed or changed by Cosmoscope: MuCephei receives the
 * picture and its credit, shows a confirmation, and only then uses it. The picture is shared as a one-time read grant on a
 * file in Cosmoscope's cache, addressed to MuCephei only.
 */
object MuCepheiSender {

    /** Credit that travels with the picture and is shown behind the small "i" in MuCephei. */
    data class Credit(
        val title: String?,
        val credit: String?,
        val licence: String?,
        val url: String?,
        /** "stated", "missing" or "needs_review". */
        val status: String,
        val modified: Boolean,
        val modificationNote: String?
    )

    fun sendWallpaper(context: Context, bitmap: Bitmap, c: Credit): Boolean = try {
        val dir = File(context.cacheDir, "link_share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }                       // only the latest offer is kept
        val file = File(dir, "wallpaper_${System.currentTimeMillis()}.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.linkshare", file)
        val intent = Intent(LinkConstants.ACTION_SET_WALLPAPER)
            .setPackage(LinkConstants.MUCEPHEI_PKG)
            .setDataAndType(uri, "image/jpeg")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("title", c.title).putExtra("credit", c.credit).putExtra("licence", c.licence).putExtra("url", c.url)
            .putExtra("credit_status", c.status).putExtra("modified", c.modified).putExtra("modification_note", c.modificationNote)
        context.startActivity(intent)
        true
    } catch (_: Exception) { false }
}
