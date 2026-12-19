package app.cosmoscope.lab

import android.content.ContentResolver
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.provider.MediaStore
import android.text.StaticLayout
import android.text.TextPaint

/** Saves a Lab image as a PNG in Pictures/Cosmoscope with the attribution text printed in a strip under it. */
object LabExporter {
    fun save(resolver: ContentResolver, pixels: IntArray, w: Int, h: Int, lines: List<String>, name: String): Uri {
        val base = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        val pad = (w / 40).coerceAtLeast(10)
        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (w / 46f).coerceAtLeast(13f)
        }
        val text = lines.joinToString("\n")
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, w - 2 * pad).build()
        val out = Bitmap.createBitmap(w, h + layout.height + 2 * pad, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.BLACK)
        canvas.drawBitmap(base, 0f, 0f, null)
        canvas.translate(pad.toFloat(), (h + pad).toFloat())
        layout.draw(canvas)

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Cosmoscope")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw java.io.IOException("Couldn't create the picture file")
        try {
            resolver.openOutputStream(uri)?.use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
                ?: throw java.io.IOException("Couldn't open the picture file")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (e: java.io.IOException) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }
}
