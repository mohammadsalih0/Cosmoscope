package app.cosmoscope.core.gallery

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonArray

/**
 * Parses `GET https://images-api.nasa.gov/search?...`. Written from a real response (2026-11-21,
 * q="pillars of creation", 11 hits). Seen in that sample: every record has one `data` object;
 * `location`, `album`, `photographer`, `secondary_creator`, `description_508` are each missing on
 * some records; `links` hold `preview` and `canonical` (plus `alternate` renditions).
 * NOT seen yet: a response with more than one page (pagination links) and a zero-hit response.
 */
object NasaSearchParser {
    fun parse(body: String): NasaSearchPage {
        val root = parseJsonObject(body)
        val collection = root.obj("collection") ?: throw NasaFormatException("no \"collection\" object")
        val totalHits = collection.obj("metadata")?.int("total_hits")
        // A missing "items" is accepted only when the server itself says there are zero hits.
        val rawItems: JsonArray = collection.arr("items")
            ?: if (totalHits == 0) JsonArray(emptyList()) else throw NasaFormatException("no \"items\" array")
        val items = rawItems.mapNotNull(::parseItem)
        return NasaSearchPage(items, totalHits, skipped = rawItems.size - items.size)
    }

    private fun parseItem(element: JsonElement): GalleryItem? {
        val item = element as? JsonObject ?: return null
        val data = item.arr("data")?.firstOrNull() as? JsonObject ?: return null
        val nasaId = data.str("nasa_id")?.takeIf { it.isNotBlank() } ?: return null
        val links = item.arr("links")?.mapNotNull { it as? JsonObject } ?: emptyList()
        fun link(rel: String): String? = links.firstOrNull { it.str("rel") == rel }?.str("href")?.let(NasaUrls::secure)
        val rawDescription = data.str("description").orEmpty()
        return GalleryItem(
            nasaId = nasaId,
            title = data.str("title")?.takeIf { it.isNotBlank() } ?: nasaId,
            description = NasaText.plain(rawDescription),
            descriptionCredit = NasaCredit.creditsFromDescription(rawDescription),
            center = data.str("center"),
            dateCreated = data.str("date_created"),
            location = data.str("location"),
            keywords = data.arr("keywords")?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content } ?: emptyList(),
            photographer = data.str("photographer")?.let(NasaText::plain)?.takeIf { it.isNotEmpty() },
            secondaryCreator = data.str("secondary_creator")?.let(NasaText::plain)?.takeIf { it.isNotEmpty() },
            mediaType = data.str("media_type") ?: "unknown",
            previewUrl = link("preview"),
            fullImageUrl = link("canonical"),
            collectionUrl = item.str("href")?.let(NasaUrls::secure),
        )
    }
}
