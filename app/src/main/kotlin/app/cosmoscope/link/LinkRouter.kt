package app.cosmoscope.link

import android.content.Context
import app.cosmoscope.core.catalog.toResolved
import org.json.JSONArray
import org.json.JSONObject

/**
 * The whole Link API as Cosmoscope serves it: two operations, both read-only.
 *   meta.hello   who am I, and is the caller linked
 *   sky.resolve  offline catalogue lookup (never goes online, never touches the screen)
 * Nothing here can change Cosmoscope's state, show or save anything, or reach the network.
 */
internal object LinkRouter {
    private const val MAX_JSON = 16 * 1024

    private val windows = ArrayDeque<Long>()
    private fun allowed(): Boolean = synchronized(windows) {
        val now = System.currentTimeMillis()
        while (windows.isNotEmpty() && now - windows.first() > 60_000L) windows.removeFirst()
        if (windows.size >= 60) false else { windows.addLast(now); true }
    }

    fun handle(context: Context, callerPkgs: List<String>, op: String, arg: String): JSONObject {
        var id: String? = null
        try {
            if (arg.length > MAX_JSON) return err(null, "too_large", "The request is too large.")
            val req = try { JSONObject(arg.ifBlank { "{}" }) } catch (_: Exception) { return err(null, "bad_request", "The request is not valid JSON.") }
            id = req.optString("id").takeIf { it.isNotEmpty() }?.take(64)
            if (req.has("link") && req.optInt("link", -1) != LinkConstants.API) return err(id, "unsupported_version", "Only Link API version ${LinkConstants.API} is supported.")
            val args = req.optJSONObject("args") ?: JSONObject()

            val grant = callerPkgs.firstNotNullOfOrNull { LinkGrants.valid(context, it) }
            if (op == "meta.hello") return ok(id, hello(context, grant))
            if (op != "sky.resolve") return err(id, "unknown_op", "Unknown operation.")
            if (grant == null) return err(id, "needs_user", "Link this app first (in Cosmoscope, open the \u25BE menu, then Link an app).", "not_linked")
            if (LinkConstants.SCOPE_SKY_RESOLVE !in grant.scopes) return err(id, "denied", "This app is not allowed to do that.", "scope")
            if (!allowed()) return err(id, "rate_limited", "Too many requests. Try again in a minute.")
            LinkGrants.touch(context, grant.pkg)
            return resolve(context, id, args)
        } catch (e: Throwable) {
            return err(id, "failed", "Cosmoscope could not complete that.")
        }
    }

    private fun hello(context: Context, grant: LinkGrant?): JSONObject = JSONObject().apply {
        put("app", LinkConstants.COSMOSCOPE_PKG)
        put("version", runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "")
        put("link", JSONArray().put(LinkConstants.API))
        put("linked", grant != null)
        put("granted", JSONArray((grant?.scopes ?: emptySet()).sorted()))
        put("ops", JSONArray(if (grant != null) listOf("sky.resolve") else emptyList<String>()))
    }

    private fun resolve(context: Context, id: String?, args: JSONObject): JSONObject {
        if (args.optBoolean("online", false)) return err(id, "bad_request", "Online lookups are not available through the Link API.")
        val q = args.optString("query").filter { it.code >= 0x20 }.trim().take(100)
        if (q.isEmpty()) return err(id, "bad_request", "query is required.")
        val limit = args.optInt("limit", 5).coerceIn(1, 10)
        val index = LinkCatalog.get(context) ?: return err(id, "unavailable", "The catalogue is not available.", "no_catalogue")
        val matches = index.search(q).take(limit).map { it.toResolved() }
        val arr = JSONArray()
        matches.forEach { o ->
            arr.put(JSONObject().apply {
                put("name", o.name); put("aliases", JSONArray(o.aliases)); put("ra_deg", o.raDeg); put("dec_deg", o.decDeg)
                o.type?.let { put("type", it) }; o.sizeArcmin?.let { put("size_arcmin", it) }; o.magnitude?.let { put("magnitude", it) }
                put("source", o.source); put("source_licence", "CC BY-SA 4.0")
            })
        }
        // An empty list is a definite "not found", which is a different answer from "could not reach".
        return if (arr.length() == 0) err(id, "not_found", "No object by that name in the offline catalogue.") else ok(id, JSONObject().put("matches", arr))
    }

    fun ok(id: String?, result: JSONObject): JSONObject = JSONObject().put("link", LinkConstants.API).apply { id?.let { put("id", it) } }.put("ok", true).put("result", result)

    fun err(id: String?, code: String, message: String, detail: String? = null): JSONObject =
        JSONObject().put("link", LinkConstants.API).apply { id?.let { put("id", it) } }.put("ok", false)
            .put("error", JSONObject().put("code", code).put("message", message).apply { detail?.let { put("detail", it) } })
}
