package app.cosmoscope.link

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.content.FileProvider
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Lets any screen ask for "what the sky shows now" and "a picture of it" without passing them down by hand.
 * One stable instance; the sky screen refreshes the two functions after every composition.
 */
class ViewCapture {
    @Volatile var view: () -> ViewInfo? = { null }
    @Volatile var capture: () -> Bitmap? = { null }
}

val LocalViewCapture = staticCompositionLocalOf { ViewCapture() }

/**
 * Saves a note to MuCephei together with a picture of the sky view, if MuCephei can take one.
 * The picture travels as a file in cache/link_share with a read grant for MuCephei only. The grant is taken back and the
 * file deleted as soon as MuCephei has answered: MuCephei keeps its own copy and never holds on to our URI.
 */
object NotePicture {

    /** Long edge of the picture sent. MuCephei accepts up to 4096 px and 5 MB; this is plenty for a note. */
    private const val MAX_EDGE = 1600
    private const val MAX_BYTES = 4_900_000L

    sealed interface Picture {
        /** No picture was meant to go (nothing to capture). */
        data object None : Picture
        /** MuCephei is an older version without picture support, so the note went as text only. */
        data object Unsupported : Picture
        data object Saved : Picture
        /** The note was saved, the picture was not. [reason] is MuCephei's image_reason, or "local" for our own failure. */
        data class Failed(val reason: String) : Picture
    }

    data class Outcome(val reply: MuCepheiClient.Reply, val picture: Picture)

    /**
     * Run off the main thread. [bitmap] may be null: the note then goes as text only. [stamp] (credit and licence) is drawn
     * onto the picture's pixels, bottom left, so it stays with the picture in any viewer.
     */
    fun createNote(context: Context, bitmap: Bitmap?, alt: String, stamp: String?, id: String, title: String, text: String, tags: List<String>): Outcome {
        if (bitmap == null) return Outcome(MuCepheiClient.createNote(context, id, title, text, tags), Picture.None)
        if (!MuCepheiClient.supportsNoteImage(context)) return Outcome(MuCepheiClient.createNote(context, id, title, text, tags), Picture.Unsupported)

        val shared = share(context, bitmap, stamp)
            ?: return Outcome(MuCepheiClient.createNote(context, id, title, text, tags), Picture.Failed("local"))
        try {
            val reply = MuCepheiClient.createNote(context, id, title, text, tags, imageUri = shared.uri.toString(), imageAlt = alt)
            val picture = when (reply) {
                is MuCepheiClient.Reply.Ok ->
                    if (reply.result.optBoolean("image_saved", false)) Picture.Saved
                    else Picture.Failed(reply.result.optString("image_reason").ifEmpty { "unknown" })
                is MuCepheiClient.Reply.Fail -> Picture.None   // the note itself failed; that is what the person is told
            }
            return Outcome(reply, picture)
        } finally {
            try { context.revokeUriPermission(shared.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            shared.file.delete()
        }
    }

    private class Shared(val file: File, val uri: Uri)

    private fun share(context: Context, src: Bitmap, stamp: String?): Shared? = try {
        val dir = File(context.cacheDir, "link_share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }                       // only the latest offer is kept
        val long = max(src.width, src.height)
        val bmp = if (long > MAX_EDGE) {
            val k = MAX_EDGE.toFloat() / long
            Bitmap.createScaledBitmap(src, (src.width * k).roundToInt().coerceAtLeast(16), (src.height * k).roundToInt().coerceAtLeast(16), true)
        } else src
        val labelled = stamp?.let { drawStamp(bmp, it) } ?: bmp
        if (labelled !== bmp && bmp !== src) bmp.recycle()
        val file = File(dir, "note_${System.currentTimeMillis()}.jpg")
        var quality = 85
        do {
            file.outputStream().use { labelled.compress(Bitmap.CompressFormat.JPEG, quality, it) }
            quality -= 15
        } while (file.length() > MAX_BYTES && quality >= 40)
        if (labelled !== src) labelled.recycle()
        if (file.length() > MAX_BYTES) { file.delete(); null } else {
            // The authority must be exactly what MuCephei checks for: app.cosmoscope.linkshare.
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.linkshare", file)
            context.grantUriPermission(LinkConstants.MUCEPHEI_PKG, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            Shared(file, uri)
        }
    } catch (_: Exception) { null }

    /**
     * Draws [text] as real pixels in the bottom-left corner: white text on a dark translucent box so it reads on any sky.
     * Works on a copy; [src] is not touched. Returns [src] itself if a copy cannot be made.
     */
    private fun drawStamp(src: Bitmap, text: String): Bitmap {
        val clean = text.replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return src
        val out = src.copy(Bitmap.Config.ARGB_8888, true) ?: return src
        val px = (out.width * 0.028f).coerceIn(13f, 42f)
        val pad = px * 0.6f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = px }
        val lines = wrap(clean, paint, out.width - 2 * pad, maxLines = 3)
        val fm = paint.fontMetrics
        val lineH = fm.descent - fm.ascent + px * 0.1f
        val textW = lines.maxOf { paint.measureText(it) }
        val boxW = minOf(out.width.toFloat(), textW + 2 * pad)
        val boxH = lines.size * lineH + 2 * pad
        val top = out.height - boxH
        val c = Canvas(out)
        c.drawRect(0f, top, boxW, out.height.toFloat(), Paint().apply { color = Color.argb(160, 0, 0, 0) })
        lines.forEachIndexed { i, l -> c.drawText(l, pad, top + pad + i * lineH - fm.ascent, paint) }
        return out
    }

    /** Greedy word wrap into at most [maxLines] lines; the last line ends in an ellipsis if text was cut. */
    private fun wrap(text: String, paint: Paint, maxW: Float, maxLines: Int): List<String> {
        val lines = mutableListOf<String>()
        var cur = ""
        for (w in text.split(' ').filter { it.isNotEmpty() }) {
            val t = if (cur.isEmpty()) w else "$cur $w"
            if (cur.isEmpty() || paint.measureText(t) <= maxW) cur = t else { lines += cur; cur = w }
        }
        if (cur.isNotEmpty()) lines += cur
        if (lines.size <= maxLines) return lines
        var last = lines[maxLines - 1]
        while (last.isNotEmpty() && paint.measureText("$last\u2026") > maxW) last = last.dropLast(1)
        return lines.take(maxLines - 1) + (last.trimEnd() + "\u2026")
    }

    /** Words for the person, after "Saved". Null when there is nothing to add. */
    fun phrase(p: Picture): String? = when (p) {
        Picture.None -> null
        Picture.Saved -> "with a picture"
        Picture.Unsupported -> "without a picture (update MuCephei to attach pictures)"
        is Picture.Failed -> "without the picture: " + when (p.reason) {
            "unreadable" -> "MuCephei could not read it"
            "too_large" -> "it was too large"
            "storage_failed" -> "MuCephei could not store it"
            "local" -> "it could not be prepared"
            "bad_uri", "not_jpeg", "not_an_image", "bad_size" -> "MuCephei did not accept it"
            else -> "unknown reason"
        }
    }
}
