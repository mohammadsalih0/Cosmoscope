package app.cosmoscope.core.gallery

import java.net.URLEncoder

/**
 * ESO and NOIRLab image pages (same Djangoplicity site software as ESA/Hubble, but these two sites answered with HTML only in
 * our samples: `/public/images/?search=...` and `/public/images/<id>/`). Written from real pages saved 2026-12-09
 * (ESO eso1912a, NOIRLab noirlab2007a, and each site's first list page). Page layout can change without notice, so every
 * parse failure is a [NasaFormatException] and never "no results".
 * The pages state NO licence (only a link to a usage-terms page), so these records always need review.
 * The pages carry no sky position (no AVM tags): these pictures cannot be laid on the sky.
 */
object DjangoplicityPages {
    private val LIST_ENTRY = Regex("""\{\s*id:\s*'([^']*)',\s*title:\s*'((?:[^'\\]|\\.)*)',\s*width:\s*(\d+),\s*height:\s*(\d+),\s*src:\s*'([^']*)',\s*url:\s*'([^']*)'""")
    private val H1 = Regex("""<h1[^>]*>(.*?)</h1>""", RegexOption.DOT_MATCHES_ALL)
    private val ID = Regex("""Id:</td><td>([A-Za-z0-9_-]+)</td>""")
    private val CREDIT = Regex("""<div class="credit">(.*?)</div>""", RegexOption.DOT_MATCHES_ALL)
    private val RELEASE = Regex("""Release date:</td><td>([^<]+)</td>""")
    private val FORMAT_LINK = Regex("""href="(https://[^"]+/images/(large|screen|original)/[^"]+)"""")
    private val OG_IMAGE = Regex("""<meta property="og:image:secure_url" content="([^"]+)"""")

    fun baseUrl(source: GallerySource): String = when (source) {
        GallerySource.ESO -> "https://www.eso.org"
        GallerySource.NOIRLAB -> "https://noirlab.edu"
        else -> throw IllegalArgumentException("not an ESO/NOIRLab source: $source")
    }

    /** The items on a list page (a script variable `images`, 50 per page in the samples). */
    fun parseList(html: String, source: GallerySource): List<GalleryItem> {
        if (!html.contains("var images")) throw NasaFormatException("no image list in the page")
        val base = baseUrl(source)
        return LIST_ENTRY.findAll(html).map { m ->
            val (id, title, _, _, src, _) = m.destructured
            GalleryItem(
                nasaId = id, title = decode(unescapeJs(title)).ifBlank { id }, description = "", descriptionCredit = emptyList(),
                center = null, dateCreated = null, location = null, keywords = emptyList(), photographer = null, secondaryCreator = null,
                mediaType = "image", previewUrl = src, fullImageUrl = null, collectionUrl = null, source = source,
                // credit is only on the detail page; the list page has none
            )
        }.toList().also { if (it.isEmpty()) throw NasaFormatException("image list present but no entries understood") }
    }

    /** One image page. Credit, release date, formats. No licence and no sky position are on these pages. */
    fun parseDetail(html: String, source: GallerySource): GalleryItem {
        val id = ID.find(html)?.groupValues?.get(1) ?: throw NasaFormatException("no image id on the page")
        val title = H1.find(html)?.groupValues?.get(1)?.let { decode(stripTags(it)) }?.takeIf { it.isNotBlank() } ?: id
        val credit = CREDIT.find(html)?.groupValues?.get(1)?.let { decode(stripTags(it)) }?.takeIf { it.isNotBlank() }
        val links = FORMAT_LINK.findAll(html).associate { it.groupValues[2] to it.groupValues[1] }
        val screen = links["screen"] ?: OG_IMAGE.find(html)?.groupValues?.get(1)?.replace("http://", "https://")
        val large = links["large"]
        val largeKb = sizeOf(html, "Large JPEG")
        return GalleryItem(
            nasaId = id, title = title, description = "", descriptionCredit = emptyList(),
            center = null, dateCreated = RELEASE.find(html)?.groupValues?.get(1)?.trim(), location = null, keywords = emptyList(),
            photographer = null, secondaryCreator = null, mediaType = "image",
            previewUrl = screen, fullImageUrl = screen, collectionUrl = null, source = source,
            creditText = credit, licence = null,
            deepZoomUrl = large?.takeIf { largeKb != null && largeKb <= DeepZoomSupport.MAX_BYTES },
            placement = null,
        )
    }

    /** Size in bytes written after a download label, e.g. "Large JPEG ... 2.4 MB". Null when not found. */
    private fun sizeOf(html: String, label: String): Long? {
        val i = html.indexOf(label); if (i < 0) return null
        // The pages put a non-breaking space between number and unit ("2.4\u00A0MB"); Java's \s does not match it.
        val m = Regex("""([\d.,]+)(?:[\s\u00A0]|&nbsp;)*(KB|MB|GB)""").find(html.substring(i, minOf(html.length, i + 400))) ?: return null
        val v = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
        val unit = when (m.groupValues[2]) { "KB" -> 1_000.0; "MB" -> 1_000_000.0; else -> 1_000_000_000.0 }
        return (v * unit).toLong()
    }

    fun searchUrl(source: GallerySource, query: String): String =
        baseUrl(source) + "/public/images/?search=" + URLEncoder.encode(query.trim(), "UTF-8")
    fun detailUrl(source: GallerySource, id: String): String =
        baseUrl(source) + "/public/images/" + URLEncoder.encode(id.trim(), "UTF-8") + "/"

    private fun stripTags(s: String) = s.replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim()
    private fun unescapeJs(s: String) = s.replace("\\'", "'").replace("\\\\", "\\")

    internal fun decode(s: String): String {
        var out = Regex("&#x([0-9a-fA-F]+);").replace(s) { it.groupValues[1].toInt(16).toChar().toString() }
        out = Regex("&#(\\d+);").replace(out) { it.groupValues[1].toInt().toChar().toString() }
        return out.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&nbsp;", " ").replace("&amp;", "&").trim()
    }
}

/** Client for ESO / NOIRLab image pages. Same rule as the other clients: only a valid answer is Ok; anything else is Failure. */
class DjangoplicityClient(private val fetcher: app.cosmoscope.core.hips.HttpFetcher, private val source: GallerySource) {
    suspend fun search(query: String): NasaResult<List<GalleryItem>> {
        if (query.isBlank()) return NasaResult.Failure("empty search")
        return get(DjangoplicityPages.searchUrl(source, query)) { DjangoplicityPages.parseList(it, source) }
    }
    suspend fun image(id: String): NasaResult<GalleryItem> {
        if (id.isBlank()) return NasaResult.Failure("empty image id")
        return get(DjangoplicityPages.detailUrl(source, id)) { DjangoplicityPages.parseDetail(it, source) }
    }
    private suspend fun <T> get(url: String, parse: (String) -> T): NasaResult<T> =
        when (val r = fetcher.get(url)) {
            is app.cosmoscope.core.hips.FetchResult.Ok -> try { NasaResult.Ok(parse(r.bytes.toString(Charsets.UTF_8))) }
                catch (e: NasaFormatException) { NasaResult.Failure("Unexpected page from ${source.name}: ${e.message}") }
            app.cosmoscope.core.hips.FetchResult.NotFound -> NasaResult.Failure("HTTP 404 (unknown id or service problem; cannot tell which)")
            is app.cosmoscope.core.hips.FetchResult.Error -> NasaResult.Failure(r.message)
        }
}
