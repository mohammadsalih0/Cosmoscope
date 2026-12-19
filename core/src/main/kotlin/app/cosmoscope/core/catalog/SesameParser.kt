package app.cosmoscope.core.catalog

/** The response was not a complete Sesame answer (HTML error page, truncated, wrong service). */
class SesameFormatException(message: String) : Exception(message)

/**
 * Parses the plain-text answer of `.../nph-sesame/-oI/A?<name>` (all resolvers), as returned by the
 * CDS mirrors. Layout, from a real response for "M31":
 *
 *   # M31   #Q074839
 *   #=Sca=Simbad (CfA, via client/server):    1     0ms (from cache)     <- one block per resolver
 *   %C.0 AGN                                                              <- object type
 *   %J 10.68470833 +41.26875000 = 00 42 44.330  +41 16 07.50             <- ICRS degrees first
 *   %I.0 M  31                                                            <- primary identifier
 *   %I NAME Andromeda Galaxy                                              <- other identifiers
 *   #=N=NED:    1   572ms                                                 <- next resolver block
 *   #!Vl=VizieR (local): No table found for: M31                          <- resolver that found nothing
 *   #====Done (2026-Nov-21,03:34:54z)====                                 <- end marker
 *
 * Returns at most ONE object: the first resolver block (in the order the service lists them) that
 * has coordinates. A response without the Done marker is treated as broken, not as "no match",
 * so a half-delivered page can never make a real object look like it does not exist.
 */
object SesameParser {
    private val blockHeader = Regex("^#=([A-Za-z]+)=\\s*([^:]+?)\\s*:")
    private val coords = Regex("^%J\\s+([-+]?\\d+(?:\\.\\d+)?)\\s+([-+]?\\d+(?:\\.\\d+)?)")
    private val typeLine = Regex("^%C(?:\\.\\w+)?\\s+(\\S.*)$")
    private val primaryId = Regex("^%I\\.0\\s+(\\S.*)$")
    private val spaces = Regex("\\s+")

    private class Block(val label: String) {
        var type: String? = null
        var ra: Double? = null
        var dec: Double? = null
        var primary: String? = null
    }

    fun parse(text: String, query: String): List<ResolvedObject> {
        val lines = text.lineSequence().map { it.trimEnd() }.toList()
        if (lines.none { it.startsWith("#====Done") }) {
            throw SesameFormatException("incomplete Sesame response (no end marker)")
        }
        val blocks = ArrayList<Block>()
        var cur: Block? = null
        for (line in lines) {
            val h = blockHeader.find(line)
            if (h != null) {
                cur = Block(h.groupValues[2].substringBefore(" (").trim()).also { blocks += it }
                continue
            }
            val b = cur ?: continue
            when {
                line.startsWith("%J") && b.ra == null ->
                    coords.find(line)?.let { m ->
                        b.ra = m.groupValues[1].toDoubleOrNull()
                        b.dec = m.groupValues[2].toDoubleOrNull()
                    }
                line.startsWith("%C") && b.type == null -> typeLine.find(line)?.let { b.type = it.groupValues[1].trim() }
                line.startsWith("%I.0") && b.primary == null -> primaryId.find(line)?.let { b.primary = it.groupValues[1] }
            }
        }
        val hit = blocks.firstOrNull { b ->
            val ra = b.ra; val dec = b.dec
            ra != null && dec != null && ra in 0.0..360.0 && dec in -90.0..90.0
        } ?: return emptyList()
        val name = hit.primary?.removePrefix("NAME ")?.replace(spaces, " ")?.trim()?.ifEmpty { null } ?: query.trim()
        return listOf(ResolvedObject(name, hit.ra!!, hit.dec!!, hit.type, null, "${hit.label} via CDS Sesame"))
    }
}
