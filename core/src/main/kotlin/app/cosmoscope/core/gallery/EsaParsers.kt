package app.cosmoscope.core.gallery

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Upgrades http to https for ESA hosts (ESA's `ResourceURL` fields are http). */
object EsaUrls {
    private val HOSTS = setOf("esahubble.org", "esawebb.org", "cdn.esahubble.org", "cdn.esawebb.org")
    fun secure(url: String): String {
        if (!url.startsWith("http://")) return url
        val rest = url.removePrefix("http://")
        return if (rest.substringBefore('/') in HOSTS) "https://$rest" else url
    }
}

private fun parseJsonArray(body: String): JsonArray {
    val el: JsonElement = try {
        Json.parseToJsonElement(body)
    } catch (e: IllegalArgumentException) {
        throw NasaFormatException("not JSON: ${e.message?.take(80)}")
    }
    return el as? JsonArray ?: throw NasaFormatException("top-level JSON is not a list")
}

private fun JsonObject.long(key: String): Long? {
    val p = this[key] as? JsonPrimitive ?: return null
    return if (p.isString) null else p.longOrNull
}

private fun JsonObject.strings(key: String): List<String> =
    arr(key)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content } ?: emptyList()

private fun JsonObject.decoded(key: String): String? =
    str(key)?.let(PyBytesRepr::decode)?.trim()?.takeIf { it.isNotEmpty() }

/**
 * Maps one Djangoplicity image record (the same JSON layout is used by esahubble.org and esawebb.org) to a
 * [GalleryItem]. Written from real records (Hubble: heic2017a, heic2007a, heic1509a, heic1501a; Webb: potm2610a).
 * Text fields arrive as Python bytes representations (see [PyBytesRepr]). Records for solar-system
 * objects have empty `Spatial.*` lists (so no placement).
 */
internal object EsaRecordMapper {
    fun toItem(o: JsonObject, source: GallerySource): GalleryItem? {
        val id = o.str("ID")?.takeIf { it.isNotBlank() } ?: return null
        val fmts = o.obj("formats_url")
        fun fmt(key: String): String? = fmts?.str(key)?.let(EsaUrls::secure)
        val large = o.arr("Resources")?.mapNotNull { it as? JsonObject }
            ?.firstOrNull { it.str("ResourceType") == "Large" && it.str("MediaType") == "Image" }
        val largeUrl = large?.str("URL")?.let(EsaUrls::secure)
        val largeSize = large?.long("FileSize")
        val deepZoom = largeUrl?.takeIf {
            DeepZoomSupport.extension(it) != null && largeSize != null && largeSize in 1..DeepZoomSupport.MAX_BYTES
        }
        return GalleryItem(
            nasaId = id,
            title = o.decoded("Title") ?: id,
            description = o.decoded("Description")?.let(NasaText::plain).orEmpty(),
            descriptionCredit = emptyList(),
            center = o.str("Publisher"),
            dateCreated = o.str("Date"),
            location = null,
            keywords = o.strings("Subject.Name"),
            photographer = null,
            secondaryCreator = null,
            mediaType = "image",
            previewUrl = fmt("thumb300y") ?: fmt("thumb350x") ?: fmt("screen640"),
            fullImageUrl = fmt("screen") ?: fmt("screen640"),
            collectionUrl = null,
            source = source,
            creditText = o.decoded("Credit"),
            licence = o.decoded("Rights"),
            deepZoomUrl = deepZoom,
            placement = placement(o),
        )
    }

    /** Only complete solutions: ICRS + TAN + Spatial.Quality "Full" + every number present. Anything else gives null (never a guess). */
    private fun placement(o: JsonObject): SkyPlacement? {
        if (o.str("Spatial.CoordinateFrame") != "ICRS" || o.str("Spatial.CoordsystemProjection") != "TAN") return null
        if (o.str("Spatial.Quality") != "Full") return null
        fun nums(key: String): List<Double>? =
            o.strings(key).map { it.toDoubleOrNull() ?: return null }.takeIf { it.size == 2 }
        val value = nums("Spatial.ReferenceValue") ?: return null
        val pixel = nums("Spatial.ReferencePixel") ?: return null
        val scale = nums("Spatial.Scale") ?: return null
        val dim = nums("Spatial.ReferenceDimension") ?: return null
        val rotation = o.str("Spatial.Rotation")?.toDoubleOrNull() ?: return null
        return SkyPlacement(value[0], value[1], pixel[0], pixel[1], scale[0], scale[1], rotation, dim[0].toInt(), dim[1].toInt())
    }
}

/** ESA/Hubble image records: `https://esahubble.org/images/{id}/api/json/` and the entries of `https://esahubble.org/images/json/`. */
object EsaHubbleParser {
    /** One record (a JSON object). */
    fun parseRecord(body: String): GalleryItem =
        EsaRecordMapper.toItem(parseJsonObject(body), GallerySource.ESA_HUBBLE) ?: throw NasaFormatException("record has no ID")

    /** A list of records (a JSON array); entries without an ID are skipped. */
    fun parseList(body: String): List<GalleryItem> =
        parseJsonArray(body).mapNotNull { (it as? JsonObject)?.let { o -> EsaRecordMapper.toItem(o, GallerySource.ESA_HUBBLE) } }
}

/**
 * ESA/Webb Picture of the Month list (`https://esawebb.org/images/potm/json/`). Written from a real response.
 * List entries have NO credit, licence or position fields. Entries with a null `image` (seen: potm2504) are skipped.
 */
object EsaWebbParser {
    fun parsePotmList(body: String): List<GalleryItem> = parseJsonArray(body).mapNotNull { (it as? JsonObject)?.let(::toItem) }

    /** One full per-image record (`https://esawebb.org/images/{id}/api/json/`): has credit, licence and sky position, unlike the list entries. */
    fun parseRecord(body: String): GalleryItem =
        EsaRecordMapper.toItem(parseJsonObject(body), GallerySource.ESA_WEBB) ?: throw NasaFormatException("record has no ID")

    private fun toItem(o: JsonObject): GalleryItem? {
        val id = o.str("image")?.takeIf { it.isNotBlank() } ?: return null
        val fmts = o.obj("formats_url")
        fun fmt(key: String): String? = fmts?.str(key)?.let(EsaUrls::secure)
        return GalleryItem(
            nasaId = id,
            title = o.str("title")?.let(NasaText::plain)?.takeIf { it.isNotEmpty() } ?: id,
            description = o.str("description")?.let(NasaText::plain).orEmpty(),
            descriptionCredit = emptyList(),
            center = "ESA/Webb",
            dateCreated = o.str("release_date"),
            location = null,
            keywords = emptyList(),
            photographer = null,
            secondaryCreator = null,
            mediaType = "image",
            previewUrl = fmt("thumb300y") ?: fmt("thumb350x") ?: fmt("screen640"),
            fullImageUrl = fmt("screen") ?: fmt("screen640"),
            collectionUrl = null,
            source = GallerySource.ESA_WEBB,
        )
    }
}
