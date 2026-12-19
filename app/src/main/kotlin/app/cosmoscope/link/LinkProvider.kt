package app.cosmoscope.link

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle

/** `ContentResolver.call(content://app.cosmoscope.link, "<op>", "<request json>", null)`. Only call() is served. */
class LinkProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val ctx = context ?: return null
        val reply = try {
            LinkRouter.handle(ctx, LinkSecurity.packagesForUid(ctx, Binder.getCallingUid()), method, arg.orEmpty())
        } catch (e: Throwable) {
            LinkRouter.err(null, "failed", "Cosmoscope could not complete that.")
        }
        return Bundle().apply { putString("response", reply.toString()) }
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0
}
