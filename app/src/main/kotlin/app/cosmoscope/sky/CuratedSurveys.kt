package app.cosmoscope.sky

/**
 * Hand-picked starting surveys. [baseUrls] are tried in order: mirrors of the same data first,
 * CDS's own server last (it is the master copy but was offline after a cybersecurity incident
 * in Nov 2026, so trying it first would only add a failing request at every start).
 * Only mirrors reported/seen to serve the same survey are listed.
 */
data class CuratedSurvey(val label: String, val baseUrls: List<String>, val blurb: String)

object CuratedSurveys {
    val all = listOf(
        CuratedSurvey(
            "DSS2 colour",
            listOf(
                "https://skies.esac.esa.int/DSSColor",                                          // ESA
                "https://stpubdata.s3.us-east-1.amazonaws.com/mast/skybackgrounds/DSSColor",    // MAST (STScI)
                "https://casda.csiro.au/hips/DSS2/color",                                       // CSIRO
                "https://hips.china-vo.org/m/CDS_P_DSS2_color",                                 // China-VO
                "https://cdn.skies.esac.esa.int/DSSColor",                                      // ESA CDN
                "https://alasky.cds.unistra.fr/DSS/DSSColor",                                   // CDS master
            ),
            "Whole sky, optical, ~0.8\" detail",
        ),
        CuratedSurvey(
            "DESI Legacy Surveys DR10",
            listOf(
                "https://alasky.cds.unistra.fr/DESI-legacy-surveys/DR10/CDS_P_DESI-Legacy-Surveys_DR10_color",
                // CDS's second server, listed as `hips_service_url_1` in CDS's own record for this survey.
                "https://alaskybis.cds.unistra.fr/DESI-legacy-surveys/DR10/CDS_P_DESI-Legacy-Surveys_DR10_color",
            ),
            "Deeper optical imaging over much of the sky",
        ),
        CuratedSurvey(
            "DECaPS DR1",
            listOf(
                "https://alasky.cds.unistra.fr/DECaPS/DR1/color",
                "https://alaskybis.cds.unistra.fr/DECaPS/DR1/color", // path inferred from the DESI pattern; not verified
            ),
            "Southern Milky Way plane, deep optical/near-IR",
        ),
    )
    val default = all.first()

    /**
     * The survey a link asks for. Accepts the short keys used in cosmoscope:// links (dss2, desi, decaps) or the full label,
     * ignoring case. Null for anything else, so a bad link never silently picks another survey.
     */
    fun byLink(key: String): CuratedSurvey? {
        val k = key.trim().lowercase()
        if (k.isEmpty()) return null
        return all.firstOrNull { it.label.lowercase() == k } ?: when (k) {
            "dss2", "dss", "dss2 colour", "dss2 color" -> all.firstOrNull { it.label.startsWith("DSS2") }
            "desi", "legacy", "desi legacy surveys" -> all.firstOrNull { it.label.startsWith("DESI") }
            "decaps" -> all.firstOrNull { it.label.startsWith("DECaPS") }
            else -> null
        }
    }
}
