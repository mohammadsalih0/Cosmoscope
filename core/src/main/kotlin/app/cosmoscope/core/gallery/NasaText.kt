package app.cosmoscope.core.gallery

internal object NasaText {
    private val BR = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
    private val TAG = Regex("<[^>]*>")
    private val AROUND_NEWLINE = Regex("[ \\t]*\\n[ \\t]*")
    private val SPACES = Regex("[ \\t]{2,}")

    /** Removes tags (`<br>` becomes a newline) and decodes the common entities. Spacing is kept as is. */
    fun stripTags(html: String): String {
        var s = TAG.replace(BR.replace(html, "\n"), "")
        s = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
            .replace("&#39;", "'").replace("&nbsp;", " ").replace("&amp;", "&")
        return s
    }

    /** For display: tags removed and whitespace tidied. */
    fun plain(html: String): String =
        stripTags(html).replace(AROUND_NEWLINE, "\n").replace(SPACES, " ").trim()
}

/** Upgrades http to https for NASA's own hosts (the asset endpoint answers with http links; Android blocks cleartext by default). */
object NasaUrls {
    private val NASA_HOSTS = setOf("images-api.nasa.gov", "images-assets.nasa.gov")

    fun secure(url: String): String {
        if (!url.startsWith("http://")) return url
        val rest = url.removePrefix("http://")
        return if (rest.substringBefore('/') in NASA_HOSTS) "https://$rest" else url
    }
}
