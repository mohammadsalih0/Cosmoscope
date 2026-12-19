package app.cosmoscope.link

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** What each linked app may do here. Stored on this phone only. */
data class LinkGrant(val pkg: String, val certs: Set<String>, val scopes: Set<String>, val since: Long, val lastUsed: Long = 0L)

object LinkGrants {
    private const val PREFS = "link_grants"
    private const val KEY = "grants"

    @Synchronized
    fun all(context: Context): List<LinkGrant> = try {
        val arr = JSONArray(prefs(context).getString(KEY, null) ?: "[]")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            LinkGrant(o.getString("pkg"), strings(o.getJSONArray("certs")), strings(o.getJSONArray("scopes")), o.optLong("since"), o.optLong("lastUsed"))
        }
    } catch (_: Exception) { emptyList() }

    /** The grant for [pkg], only while the app is still signed with the key it was linked with. */
    fun valid(context: Context, pkg: String): LinkGrant? {
        val g = all(context).firstOrNull { it.pkg == pkg } ?: return null
        val now = LinkSecurity.certDigests(context, pkg)
        return g.takeIf { now.isNotEmpty() && now == it.certs }
    }

    @Synchronized
    fun link(context: Context, pkg: String, scopes: Set<String>) {
        val certs = LinkSecurity.certDigests(context, pkg)
        if (certs.isEmpty()) return
        save(context, all(context).filter { it.pkg != pkg } + LinkGrant(pkg, certs, scopes, System.currentTimeMillis()))
    }

    @Synchronized
    fun revoke(context: Context, pkg: String) = save(context, all(context).filter { it.pkg != pkg })

    @Synchronized
    fun touch(context: Context, pkg: String) =
        save(context, all(context).map { if (it.pkg == pkg) it.copy(lastUsed = System.currentTimeMillis()) else it })

    private fun strings(a: JSONArray) = (0 until a.length()).map { a.getString(it) }.toSet()

    private fun save(context: Context, list: List<LinkGrant>) {
        val arr = JSONArray()
        list.forEach { g ->
            arr.put(JSONObject().put("pkg", g.pkg).put("certs", JSONArray(g.certs.toList())).put("scopes", JSONArray(g.scopes.toList()))
                .put("since", g.since).put("lastUsed", g.lastUsed))
        }
        prefs(context).edit().putString(KEY, arr.toString()).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
