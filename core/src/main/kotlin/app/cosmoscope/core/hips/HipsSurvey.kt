package app.cosmoscope.core.hips

class HipsException(message: String) : Exception(message)

enum class TileFormat(val extension: String) {
    JPEG("jpg"), PNG("png");

    companion object {
        /** FITS tiles are valid HiPS but not displayable yet (Phase 4 handles FITS). */
        fun fromName(name: String): TileFormat? = when (name.lowercase()) {
            "jpeg", "jpg" -> JPEG
            "png" -> PNG
            else -> null
        }
    }
}

/**
 * Everything a viewer must show to credit a survey. Fields come straight from the survey's own
 * `properties` file; nothing is invented. [isComplete] is false when the survey states no
 * copyright of its own, in which case the UI should say so rather than imply it is cleared.
 */
data class HipsCredit(
    val title: String,
    val obsCopyright: String?,
    val obsCopyrightUrl: String?,
    val hipsCopyright: String?,
    val hipsLicense: String?,
    val acknowledgement: String?,
    val creator: String?,
) {
    val isComplete: Boolean get() = obsCopyright != null || hipsCopyright != null

    fun creditLine(): String {
        val parts = mutableListOf(title)
        obsCopyright?.let { parts += it }
        hipsCopyright?.let { parts += "HiPS: $it" + (hipsLicense?.let { l -> " ($l)" } ?: "") }
        if (obsCopyright == null && hipsCopyright == null) parts += "No credit stated by survey"
        return parts.joinToString(" · ")
    }
}

data class HipsSurvey(
    val id: String,
    val baseUrl: String,
    val title: String,
    val minOrder: Int,
    val maxOrder: Int,
    val tileWidth: Int,
    val tileFormat: TileFormat,
    val skyFraction: Double?,
    val initialRa: Double?,
    val initialDec: Double?,
    val initialFov: Double?,
    val credit: HipsCredit,
) {
    fun tileUrl(key: TileKey): String =
        "$baseUrl/Norder${key.order}/Dir${(key.ipix / 10000L) * 10000L}/Npix${key.ipix}.${tileFormat.extension}"

    companion object {
        fun fromProperties(baseUrl: String, p: HipsProperties): HipsSurvey {
            fun req(k: String) = p.first(k) ?: throw HipsException("Survey is missing required '$k'")
            val frame = req("hips_frame").lowercase()
            if (frame != "equatorial") {
                throw HipsException("Unsupported coordinate frame '$frame' (only equatorial for now)")
            }
            val formatNames = req("hips_tile_format").split(Regex("\\s+"))
            val format = formatNames.firstNotNullOfOrNull { TileFormat.fromName(it) }
                ?: throw HipsException("No displayable tile format in '${formatNames.joinToString(" ")}' (need jpeg or png)")
            val maxOrder = req("hips_order").toIntOrNull()
                ?: throw HipsException("Invalid hips_order")
            val tileWidth = p.int("hips_tile_width") ?: 512
            if (tileWidth <= 0) throw HipsException("Invalid hips_tile_width")
            val id = p.first("creator_did") ?: baseUrl
            val title = p.first("obs_title") ?: id
            return HipsSurvey(
                id = id,
                baseUrl = baseUrl.trimEnd('/'),
                title = title,
                minOrder = p.int("hips_order_min") ?: 0,
                maxOrder = maxOrder,
                tileWidth = tileWidth,
                tileFormat = format,
                skyFraction = p.double("moc_sky_fraction"),
                initialRa = p.double("hips_initial_ra"),
                initialDec = p.double("hips_initial_dec"),
                initialFov = p.double("hips_initial_fov"),
                credit = HipsCredit(
                    title = title,
                    obsCopyright = p.first("obs_copyright"),
                    obsCopyrightUrl = p.first("obs_copyright_url"),
                    hipsCopyright = p.first("hips_copyright"),
                    hipsLicense = p.first("hips_license"),
                    acknowledgement = p.first("obs_ack"),
                    creator = p.first("hips_creator"),
                ),
            )
        }
    }
}
