package app.cosmoscope.link

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/** Cosmoscope's side of talking to MuCephei. All calls block: run them off the main thread. */
object MuCepheiClient {

    sealed interface Reply {
        data class Ok(val result: JSONObject) : Reply
        /** [code] is one of the Link API error codes: not_found and unavailable are different answers on purpose. */
        data class Fail(val code: String, val message: String, val detail: String?) : Reply
    }

    enum class State { NOT_INSTALLED, NOT_LINKED, LINKED }

    fun isInstalled(context: Context) = LinkSecurity.isInstalled(context, LinkConstants.MUCEPHEI_PKG)

    @Volatile private var cached: Pair<Long, State>? = null

    /** Forget the remembered link state (after linking or unlinking). */
    fun invalidate() { cached = null }

    /** [state], remembered for 20 seconds: the object card asks several times and each ask is a call to MuCephei. */
    fun stateCached(context: Context): State {
        cached?.let { (at, st) -> if (System.currentTimeMillis() - at < 20_000L) return st }
        return state(context).also { cached = System.currentTimeMillis() to it }
    }

    /** Linked means both directions: we have granted MuCephei, and MuCephei says it has granted us. */
    fun state(context: Context): State {
        if (!isInstalled(context)) return State.NOT_INSTALLED
        if (LinkGrants.valid(context, LinkConstants.MUCEPHEI_PKG) == null) return State.NOT_LINKED
        val hello = call(context, "meta.hello", JSONObject()) as? Reply.Ok ?: return State.NOT_LINKED
        return if (hello.result.optBoolean("linked", false)) State.LINKED else State.NOT_LINKED
    }

    fun call(context: Context, op: String, args: JSONObject): Reply = try {
        val req = JSONObject().put("link", LinkConstants.API).put("id", UUID.randomUUID().toString()).put("args", args)
        val b = context.contentResolver.call(Uri.parse("content://${LinkConstants.MUCEPHEI_AUTHORITY}"), op, req.toString(), null)
        val resp = b?.getString("response")?.let { JSONObject(it) }
        when {
            resp == null -> Reply.Fail("unavailable", "MuCephei did not answer.", "no_response")
            resp.optBoolean("ok") -> Reply.Ok(resp.optJSONObject("result") ?: JSONObject())
            else -> resp.optJSONObject("error").let { e -> Reply.Fail(e?.optString("code") ?: "failed", e?.optString("message").orEmpty(), e?.optString("detail")?.ifEmpty { null }) }
        }
    } catch (e: Exception) {
        Reply.Fail("unavailable", "MuCephei could not be reached.", "exception")
    }

    /** Saves an observation as a private note in MuCephei's Observing log. */
    fun createNote(
        context: Context, id: String, title: String, text: String, tags: List<String>,
        /** content:// URI of a JPEG in our link_share folder, with a read grant already given to MuCephei. */
        imageUri: String? = null, imageAlt: String? = null,
    ): Reply =
        call(context, "notes.create", JSONObject().put("id", id).put("title", title).put("text", text).put("tags", JSONArray(tags)).apply {
            if (imageUri != null) {
                put("image_uri", imageUri)
                put("image_mime", "image/jpeg")
                imageAlt?.let { put("image_alt", it) }
            }
        })

    /** True when this MuCephei lists notes.image in meta.hello. An older one has no features at all. Blocks like [call]. */
    fun supportsNoteImage(context: Context): Boolean {
        val hello = call(context, "meta.hello", JSONObject()) as? Reply.Ok ?: return false
        val f = hello.result.optJSONArray("features") ?: return false
        return (0 until f.length()).any { f.optString(it) == LinkConstants.FEATURE_NOTES_IMAGE }
    }

    /** Asks MuCephei's AI about [facts]. Blocks until the answer (up to about 90 seconds). */
    fun ask(context: Context, task: String, facts: String, question: String? = null): Reply =
        call(context, "ai.ask", JSONObject().put("task", task).put("facts", facts).apply { question?.let { put("question", it) } })

    /** Lets the caller stop a running [askStreaming]. */
    class AskHandle internal constructor(private val stop: () -> Unit) { fun cancel() = stop() }

    /**
     * Asks MuCephei's AI and receives the answer as it is written, over MuCephei's bound service.
     * [onPartial] gets the WHOLE answer so far each time (so a rewrite of earlier text is shown correctly); [onDone] gets
     * the final [Reply] exactly once (unless cancelled). Both run on the main thread. Safe to call from the main thread.
     */
    fun askStreaming(context: Context, task: String, facts: String, question: String?, onPartial: (String) -> Unit, onDone: (Reply) -> Unit): AskHandle {
        val appCtx = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        val requestId = UUID.randomUUID().toString()
        val request = JSONObject().put("link", LinkConstants.API).put("id", requestId).put("args",
            JSONObject().put("task", task).put("facts", facts).apply { question?.let { put("question", it) } }).toString()

        var finished = false
        var service: Messenger? = null
        var conn: ServiceConnection? = null

        fun end(reply: Reply?) {
            if (finished) return
            finished = true
            main.removeCallbacksAndMessages(null)
            conn?.let { try { appCtx.unbindService(it) } catch (_: Exception) {} }
            if (reply != null) onDone(reply)
        }
        fun fail(code: String, message: String, detail: String) = end(Reply.Fail(code, message, detail))

        val replyHandler = object : Handler(Looper.getMainLooper()) {
            override fun handleMessage(msg: Message) {
                if (finished) return
                when (msg.what) {
                    LinkConstants.MSG_PARTIAL -> msg.data?.getString("text")?.let(onPartial)
                    LinkConstants.MSG_DONE -> {
                        val resp = try { JSONObject(msg.data?.getString("response").orEmpty()) } catch (_: Exception) { null }
                        end(when {
                            resp == null -> Reply.Fail("failed", "MuCephei sent an answer that could not be read.", "bad_response")
                            resp.optBoolean("ok") -> Reply.Ok(resp.optJSONObject("result") ?: JSONObject())
                            else -> resp.optJSONObject("error").let { e -> Reply.Fail(e?.optString("code") ?: "failed", e?.optString("message").orEmpty(), e?.optString("detail")?.ifEmpty { null }) }
                        })
                    }
                }
            }
        }
        val replyTo = Messenger(replyHandler)

        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (finished) return
                val m = Messenger(binder)
                service = m
                try {
                    m.send(Message.obtain(null, LinkConstants.MSG_ASK).apply {
                        data = Bundle().apply { putString("request", request) }
                        this.replyTo = replyTo
                    })
                } catch (_: RemoteException) { fail("unavailable", "MuCephei could not be reached.", "send_failed") }
            }
            override fun onServiceDisconnected(name: ComponentName?) = fail("unavailable", "MuCephei stopped before it answered.", "disconnected")
            override fun onBindingDied(name: ComponentName?) = fail("unavailable", "MuCephei stopped before it answered.", "binding_died")
            override fun onNullBinding(name: ComponentName?) = fail("unavailable", "This version of MuCephei cannot stream answers yet.", "null_binding")
        }
        conn = connection

        val intent = Intent(LinkConstants.ACTION_BIND).setPackage(LinkConstants.MUCEPHEI_PKG)
        val bound = try { appCtx.bindService(intent, connection, Context.BIND_AUTO_CREATE) } catch (_: SecurityException) { false }
        if (!bound) {
            main.post { fail("unavailable", "MuCephei could not be reached. Is it installed and up to date?", "bind_failed") }
        } else {
            // The model may need a while, but not forever: MuCephei itself gives up after 90 s.
            main.postDelayed({ fail("unavailable", "MuCephei took too long to answer.", "timeout") }, 100_000L)
        }
        return AskHandle {
            if (!finished) {
                try { service?.send(Message.obtain(null, LinkConstants.MSG_CANCEL).apply { data = Bundle().apply { putString("id", requestId) } }) } catch (_: RemoteException) {}
                end(null)   // no DONE for a cancelled ask
            }
        }
    }

    /** Opens MuCephei's download page when it is not installed. */
    fun offerInstall(context: Context) {
        try {
            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(LinkConstants.MUCEPHEI_INSTALL_URL)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            android.widget.Toast.makeText(context, "Could not open the download page.", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    /** A "show on sky" link for a note, in the format Cosmoscope itself opens. Locale-safe numbers. */
    fun skyLink(raDeg: Double, decDeg: Double, fovDeg: Double?, name: String?): String {
        val b = StringBuilder("cosmoscope://sky?ra=").append(String.format(Locale.ROOT, "%.5f", raDeg)).append("&dec=").append(String.format(Locale.ROOT, "%.5f", decDeg))
        fovDeg?.let { b.append("&fov=").append(String.format(Locale.ROOT, "%.3f", it)) }
        name?.takeIf { it.isNotBlank() }?.let { b.append("&name=").append(Uri.encode(it.take(80))) }
        b.append("&vis=pin_only")
        return b.toString()
    }
}
