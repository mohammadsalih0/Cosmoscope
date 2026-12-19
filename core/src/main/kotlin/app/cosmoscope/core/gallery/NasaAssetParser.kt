package app.cosmoscope.core.gallery

import kotlinx.serialization.json.JsonObject

/**
 * Parses `GET https://images-api.nasa.gov/asset/{nasa_id}`. Written from a real response
 * (PIA03096): `collection.items[].href`, six file URLs (`~orig`, `~large`, `~medium`, `~small`,
 * `~thumb` jpg plus `metadata.json`), all with http:// (upgraded here for NASA hosts).
 * NOT seen yet: video or audio assets (their file variants will land in [NasaAsset.otherFiles]).
 */
object NasaAssetParser {
    private val VARIANT = Regex("~(orig|large|medium|small|thumb)\\.[A-Za-z0-9]+$")

    fun parse(body: String): NasaAsset {
        val collection = parseJsonObject(body).obj("collection") ?: throw NasaFormatException("no \"collection\" object")
        val items = collection.arr("items") ?: throw NasaFormatException("no \"items\" array")
        val hrefs = items.mapNotNull { (it as? JsonObject)?.str("href") }.map(NasaUrls::secure)
        val byVariant = mutableMapOf<String, String>()
        var metadata: String? = null
        val other = mutableListOf<String>()
        for (url in hrefs) {
            val variant = VARIANT.find(url)?.groupValues?.get(1)
            when {
                variant != null && variant !in byVariant -> byVariant[variant] = url
                metadata == null && url.endsWith("/metadata.json") -> metadata = url
                else -> other += url
            }
        }
        return NasaAsset(
            nasaId = collection.str("href")?.substringAfterLast('/')?.takeIf { it.isNotBlank() },
            original = byVariant["orig"], large = byVariant["large"], medium = byVariant["medium"],
            small = byVariant["small"], thumb = byVariant["thumb"],
            metadataUrl = metadata, otherFiles = other,
        )
    }
}
