package app.cosmoscope.core.packs

/**
 * One saved offline area. [creditLine] and [licence] are copied from the survey's own properties at the time of saving
 * (nothing invented), so the credit still travels with the saved tiles.
 */
data class PackRecord(
    val id: String,
    val name: String,
    val surveyId: String,
    val surveyTitle: String,
    val creditLine: String,
    val licence: String,
    val createdMs: Long,
    val tileCount: Int,
    val bytes: Long,
)

/** Tab-separated file, one record per line. Tabs and line breaks inside a field are replaced by spaces. Bad lines are skipped. */
object PackIndex {
    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    fun serialize(records: List<PackRecord>): String = records.joinToString("") { r ->
        listOf(r.id, r.name, r.surveyId, r.surveyTitle, r.creditLine, r.licence, r.createdMs.toString(), r.tileCount.toString(), r.bytes.toString())
            .joinToString("\t") { clean(it) } + "\n"
    }

    fun parse(text: String): List<PackRecord> = text.lineSequence().mapNotNull { line ->
        val f = line.split('\t')
        if (f.size != 9) return@mapNotNull null
        val created = f[6].toLongOrNull() ?: return@mapNotNull null
        val tiles = f[7].toIntOrNull() ?: return@mapNotNull null
        val bytes = f[8].toLongOrNull() ?: return@mapNotNull null
        if (f[0].isBlank() || !f[0].all { it.isLetterOrDigit() || it == '-' || it == '_' }) return@mapNotNull null
        PackRecord(f[0], f[1], f[2], f[3], f[4], f[5], created, tiles, bytes)
    }.toList()
}
