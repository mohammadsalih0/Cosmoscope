package app.cosmoscope.core.catalog

/**
 * Parser for OpenNGC's NGC.csv / addendum.csv (CC BY-SA 4.0, https://github.com/mattiaverga/OpenNGC).
 *
 * Format as documented in the project's NGC_guide.txt: ';'-separated, a header row naming the
 * columns (Name, Type, RA, Dec, Const, MajAx, ..., B-Mag, V-Mag, ..., M, NGC, IC, Identifiers,
 * Common names, ...), RA as HH:MM:SS.SS and Dec as +/-DD:MM:SS.S. Columns are looked up BY NAME,
 * so extra or reordered columns do not break us; missing Name/Type/RA/Dec columns fail loudly.
 */
object OpenNgcCsv {
    data class ParseResult(val entries: List<CatalogEntry>, val skippedRows: Int)

    private val skipTypes = setOf("nonex", "dup")

    fun parse(lines: Sequence<String>, source: String = "openngc"): ParseResult {
        val it = lines.iterator()
        require(it.hasNext()) { "OpenNGC file is empty" }
        val header = it.next().trimStart('\uFEFF').split(';').map { h -> h.trim() }
        val col = header.withIndex().associate { (i, h) -> h.lowercase() to i }
        fun need(n: String) = col[n.lowercase()] ?: throw IllegalArgumentException("OpenNGC header missing column '$n': $header")
        val iName = need("Name"); val iType = need("Type"); val iRa = need("RA"); val iDec = need("Dec")
        val iMaj = col["majax"]; val iB = col["b-mag"]; val iV = col["v-mag"]
        val iM = col["m"]; val iNgc = col["ngc"]; val iIc = col["ic"]
        val iIdent = col["identifiers"]; val iCommon = col["common names"]

        val entries = ArrayList<CatalogEntry>()
        var skipped = 0
        while (it.hasNext()) {
            val line = it.next()
            if (line.isBlank()) continue
            val f = line.split(';')
            fun get(i: Int?) = if (i == null) "" else f.getOrNull(i)?.trim().orEmpty()

            val id = get(iName)
            val type = get(iType)
            val ra = parseSexagesimal(get(iRa))?.times(15.0)
            val dec = parseSexagesimal(get(iDec))
            if (id.isEmpty() || type.lowercase() in skipTypes || ra == null || dec == null ||
                ra !in 0.0..360.0 || dec !in -90.0..90.0
            ) { skipped++; continue }

            val common = get(iCommon).split(',').map { s -> s.trim() }.filter { s -> s.isNotEmpty() }
            val messier = get(iM).toIntOrNull()?.let { n -> "M$n" }
            val aliases = LinkedHashSet<String>()
            aliases += id
            messier?.let { m -> aliases += m }
            crossRef(get(iNgc), "NGC")?.let { r -> aliases += r }
            crossRef(get(iIc), "IC")?.let { r -> aliases += r }
            aliases += common
            aliases += get(iIdent).split(',').map { s -> s.trim() }.filter { s -> s.isNotEmpty() }

            val display = common.firstOrNull() ?: messier ?: prettyName(id)
            aliases.remove(display)
            entries += CatalogEntry(
                id = id,
                name = display,
                aliases = aliases.toList(),
                type = type,
                raDeg = ra,
                decDeg = dec,
                magnitude = get(iV).toDoubleOrNull() ?: get(iB).toDoubleOrNull(),
                sizeArcmin = get(iMaj).toDoubleOrNull(),
                source = source,
            )
        }
        return ParseResult(entries, skipped)
    }

    /** "NGC0224" -> "NGC 224". Leaves anything else alone. */
    internal fun prettyName(id: String): String {
        val m = Regex("^([A-Za-z]+)0*([0-9]+)(.*)$").matchEntire(id) ?: return id
        val (p, n, s) = m.destructured
        return "$p $n$s"
    }

    private fun crossRef(v: String, catalog: String): String? = when {
        v.isEmpty() -> null
        v.all { c -> c.isDigit() } -> "$catalog ${v.trimStart('0').ifEmpty { "0" }}"
        else -> v
    }

    /**
     * "00:42:44.33" -> 0.7123..., "-05:23:28" -> -5.39..., also "00h42m44s" / "+41d16m07s".
     * Returns the value in hours-or-degrees (caller multiplies RA by 15). Null if unparseable.
     */
    fun parseSexagesimal(raw: String): Double? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        val negative = s.startsWith("-")
        val parts = s.trimStart('+', '-')
            .replace(Regex("[hdms°'\"]"), ":")
            .split(':').map { p -> p.trim() }.filter { p -> p.isNotEmpty() }
        if (parts.isEmpty() || parts.size > 3) return null
        val nums = parts.map { p -> p.toDoubleOrNull() ?: return null }
        val v = nums[0] + (nums.getOrNull(1) ?: 0.0) / 60.0 + (nums.getOrNull(2) ?: 0.0) / 3600.0
        return if (negative) -v else v
    }
}
