package app.cosmoscope.core.catalog

/**
 * Turns "M 31", "m031", "Messier 31", "NGC 0224", "ngc-224" into comparable keys ("m31", "ngc224").
 * Non-designation names ("Andromeda Galaxy") just lose case, spaces and punctuation.
 */
object NameNormalizer {
    private val designation = Regex("^([a-z]+)0*([0-9]+)([a-z]*)$")
    private val messier = Regex("^messier\\b")
    private val caldwell = Regex("^caldwell\\b")
    private val nonAlnum = Regex("[^a-z0-9]")

    fun normalize(raw: String): String {
        var s = raw.lowercase().trim()
        s = s.replace(messier, "m").replace(caldwell, "c").replace(nonAlnum, "")
        val m = designation.matchEntire(s) ?: return s
        val (prefix, number, suffix) = m.destructured
        return prefix + number + suffix
    }
}
