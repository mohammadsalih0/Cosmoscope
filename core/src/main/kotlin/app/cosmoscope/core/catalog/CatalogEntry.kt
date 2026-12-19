package app.cosmoscope.core.catalog

/** One searchable sky object. Positions are ICRS/J2000 degrees. */
data class CatalogEntry(
    val id: String,                 // stable key, e.g. "NGC0224"
    val name: String,               // display name, e.g. "Andromeda Galaxy"
    val aliases: List<String>,      // every other designation, e.g. "M31", "NGC 224"
    val type: String,               // free text from the source; mapped to a friendly label later
    val raDeg: Double,
    val decDeg: Double,
    val magnitude: Double? = null,  // used only to rank results
    val sizeArcmin: Double? = null, // major axis; used to pick a sensible fly-to field of view
    val source: String,             // dataset id, so attribution can be built per result
)

/** Result from any resolver (offline catalogue or online). */
data class ResolvedObject(
    val name: String,
    val raDeg: Double,
    val decDeg: Double,
    val type: String?,
    val sizeArcmin: Double?,
    val source: String,
    val aliases: List<String> = emptyList(),
    val magnitude: Double? = null,
)
