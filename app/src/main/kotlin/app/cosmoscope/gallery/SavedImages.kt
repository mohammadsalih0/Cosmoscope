package app.cosmoscope.gallery

import android.content.Context
import java.io.File
import java.security.MessageDigest

/**
 * Gallery pictures saved for offline use (7.3): the picture file kept in app storage until the person removes it, with a small
 * text record beside it (title, credit as the source recorded it, address) so the credit is never separated from the file.
 * NOT compiled or run by the assistant.
 */
class SavedImages(context: Context) {
    private val dir = File(context.filesDir, "offline-images")

    private fun name(url: String) = MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun file(url: String) = File(dir, name(url) + ".img")
    private fun note(url: String) = File(dir, name(url) + ".txt")

    fun has(url: String): Boolean = file(url).isFile
    fun read(url: String): ByteArray? = try { file(url).takeIf { it.isFile }?.readBytes() } catch (e: java.io.IOException) { null }

    /** False if the file could not be written. */
    fun save(url: String, title: String, credit: String?, bytes: ByteArray): Boolean = try {
        dir.mkdirs()
        val tmp = File(dir, name(url) + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file(url))) { file(url).delete(); tmp.renameTo(file(url)) }
        note(url).writeText("$title\n${credit ?: "Credit not recorded"}\n$url\n")
        true
    } catch (e: java.io.IOException) { false }

    fun delete(url: String) { file(url).delete(); note(url).delete() }
}
