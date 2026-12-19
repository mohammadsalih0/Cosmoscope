package app.cosmoscope.core.gallery

/** One record from the NASA Image and Video Library search. Optional fields are genuinely optional in real data. */
data class GalleryItem(
    val nasaId: String,
    val title: String,
    /** Description with HTML removed. */
    val description: String,
    /** Text after "Credit:" labels found inside the description (the library has no structured credit field). */
    val descriptionCredit: List<String>,
    val center: String?,
    val dateCreated: String?,
    val location: String?,
    val keywords: List<String>,
    val photographer: String?,
    val secondaryCreator: String?,
    val mediaType: String,
    /** `rel=preview` link (a thumbnail). */
    val previewUrl: String?,
    /** `rel=canonical` link (the original file). */
    val fullImageUrl: String?,
    /** The item's own `collection.json` (asset manifest location). */
    val collectionUrl: String?,
    // ---- fields below were added for the ESA sources; NASA records leave the defaults ----
    val source: GallerySource = GallerySource.NASA,
    /** Credit text as a single field (ESA records have one; NASA uses photographer/secondaryCreator/description). */
    val creditText: String? = null,
    /** Licence as stated by the record itself, e.g. "Creative Commons Attribution 4.0 International License". */
    val licence: String? = null,
    /** A JPEG/PNG of the full-resolution image the viewer may download (already size-checked), if any. */
    val deepZoomUrl: String? = null,
    /** Where the image sits on the sky, when the record carries that. */
    val placement: SkyPlacement? = null,
) {
    /** Public page for this record on its source site. (ESA/Webb page address is unverified.) */
    val detailsUrl: String
        get() = when (source) {
            GallerySource.NASA -> "https://images.nasa.gov/details/$nasaId"
            GallerySource.ESA_HUBBLE -> "https://esahubble.org/images/$nasaId/"
            GallerySource.ESA_WEBB -> "https://esawebb.org/images/$nasaId/"
            GallerySource.ESO -> "https://www.eso.org/public/images/$nasaId/"
            GallerySource.NOIRLAB -> "https://noirlab.edu/public/images/$nasaId/"
        }
}

enum class GallerySource { NASA, ESA_HUBBLE, ESA_WEBB, ESO, NOIRLAB }

/**
 * Sky position of an image, copied as-is from the record's AVM `Spatial.*` tags (ICRS, TAN projection only).
 * Conventions (pixel origin, rotation direction, scale signs) are documented on [ImageSkyMapper], from the AVM 1.1 spec.
 */
data class SkyPlacement(
    val raDeg: Double,
    val decDeg: Double,
    val refPixelX: Double,
    val refPixelY: Double,
    val scaleXDegPerPx: Double,
    val scaleYDegPerPx: Double,
    val rotationDeg: Double,
    val widthPx: Int,
    val heightPx: Int,
)

/** [totalHits] comes from `collection.metadata.total_hits`; [skipped] counts records without a usable nasa_id. */
data class NasaSearchPage(val items: List<GalleryItem>, val totalHits: Int?, val skipped: Int)

/** File URLs for one asset, from `/asset/{nasa_id}`. Files that match no known variant stay in [otherFiles]. */
data class NasaAsset(
    val nasaId: String?,
    val original: String?,
    val large: String?,
    val medium: String?,
    val small: String?,
    val thumb: String?,
    val metadataUrl: String?,
    val otherFiles: List<String>,
)

class NasaFormatException(message: String) : RuntimeException(message)

/** A complete, valid answer is [Ok]. Anything else (network, HTTP status, unreadable body) is [Failure], never "empty". */
sealed interface NasaResult<out T> {
    class Ok<out T>(val value: T) : NasaResult<T>
    class Failure(val message: String) : NasaResult<Nothing>
}
