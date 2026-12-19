package app.cosmoscope.core.viewer

/** Headset settings saved under a short name (one per phone/viewer combination). */
data class ViewerProfile(val name: String, val lensStrength: Float, val eyeShift: Float)

/** Text form of the saved profiles: one line each, "name<TAB>lens<TAB>eye". Bad lines are skipped, values clamped. */
object ViewerProfiles {
    const val MAX = 3
    val default = ViewerProfile("Default", 1f, 0f)

    fun encode(list: List<ViewerProfile>): String =
        list.take(MAX).joinToString("\n") { "${clean(it.name)}\t${it.lensStrength}\t${it.eyeShift}" }

    fun decode(text: String?): List<ViewerProfile> {
        if (text.isNullOrBlank()) return emptyList()
        val out = ArrayList<ViewerProfile>()
        for (line in text.lines()) {
            val p = line.split('\t')
            if (p.size != 3) continue
            val lens = p[1].toFloatOrNull()?.takeIf { it.isFinite() } ?: continue
            val eye = p[2].toFloatOrNull()?.takeIf { it.isFinite() } ?: continue
            val name = clean(p[0]).ifBlank { continue }
            out += ViewerProfile(name, lens.coerceIn(0f, 2f), eye.coerceIn(-0.1f, 0.1f))
            if (out.size == MAX) break
        }
        return out
    }

    /** Replaces the profile with the same name, or appends; when full, the oldest is dropped. */
    fun upsert(list: List<ViewerProfile>, p: ViewerProfile): List<ViewerProfile> {
        val i = list.indexOfFirst { it.name == p.name }
        val next = if (i >= 0) list.toMutableList().also { it[i] = p } else list + p
        return next.takeLast(MAX)
    }

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').trim().take(24)
}
