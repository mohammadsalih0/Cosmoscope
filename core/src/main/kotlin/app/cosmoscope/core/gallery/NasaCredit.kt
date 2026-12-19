package app.cosmoscope.core.gallery

data class CreditAssessment(
    val status: Status,
    /** Credit text as the record gives it (photographer, secondary creator, "Credit:" lines), for display. */
    val creditLine: String?,
    /** Credit parts that are not plain NASA / JPL-Caltech. */
    val otherParties: List<String>,
    val reasons: List<String>,
    /** Licence text when the record states one. */
    val licence: String? = null,
) {
    enum class Status {
        /** Credit names only NASA/JPL. A heuristic, NOT a legal clearance: NASA media guidelines still apply. */
        NASA_CREDIT_ONLY,
        /** Third-party or missing credit: needs a human decision before the image is shown as freely usable. */
        NEEDS_REVIEW,
        /** The record states a Creative Commons Attribution licence and a credit: show the credit with the image. */
        LICENSED_ATTRIBUTION,
    }
}

/**
 * The library has no licence field, so this reads the credit text. Deliberately conservative:
 * anything that is not exactly "NASA", "JPL-Caltech" or "JPL" is reported as another party
 * (so NASA centre names and STScI are flagged too). Over-flagging is the safe direction.
 * Checked against the 11 real records in the test fixture only.
 */
object NasaCredit {
    private val CREDIT = Regex("""\bcredits?:\s*(.+?)(?=\s{2,}|\n|$)""", RegexOption.IGNORE_CASE)
    private val SPLIT = Regex("""[,;/()&\n]|\band\b""", RegexOption.IGNORE_CASE)
    private val NASA_ONLY = setOf("nasa", "jpl-caltech", "jpl")

    /** Text following "Credit:" labels in a description (HTML allowed). */
    fun creditsFromDescription(descriptionHtml: String): List<String> =
        CREDIT.findAll(NasaText.stripTags(descriptionHtml))
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .toList()

    internal fun tokens(source: String): List<String> =
        SPLIT.split(source).mapNotNull { raw ->
            var s = raw.trim()
            val colon = s.indexOf(':')
            if (colon in 0..30) s = s.substring(colon + 1)      // drop labels such as "Visible Light Image:"
            s.trim().trimEnd('.').trim().ifEmpty { null }
        }

    fun assess(item: GalleryItem): CreditAssessment {
        val sources = listOfNotNull(item.photographer, item.secondaryCreator) + item.descriptionCredit
        val others = sources.flatMap(::tokens)
            .filter { it.lowercase() !in NASA_ONLY }
            .distinctBy { it.lowercase() }
        val reasons = buildList {
            if (sources.isEmpty()) add("The record has no credit information.")
            if (others.isNotEmpty()) add("Credit names parties other than NASA/JPL: " + others.joinToString(", ") + ".")
        }
        return CreditAssessment(
            status = if (reasons.isEmpty()) CreditAssessment.Status.NASA_CREDIT_ONLY else CreditAssessment.Status.NEEDS_REVIEW,
            creditLine = sources.distinct().joinToString("; ").ifEmpty { null },
            otherParties = others,
            reasons = reasons,
        )
    }
}

/** Picks the right credit rules for a record's source. */
object GalleryCredit {
    private val CC_BY = Regex("""creative commons attribution""", RegexOption.IGNORE_CASE)

    fun assess(item: GalleryItem): CreditAssessment = when (item.source) {
        GallerySource.NASA -> NasaCredit.assess(item)
        GallerySource.ESA_HUBBLE, GallerySource.ESA_WEBB, GallerySource.ESO, GallerySource.NOIRLAB -> assessEsa(item)
    }

    private fun assessEsa(item: GalleryItem): CreditAssessment {
        val credit = item.creditText?.takeIf { it.isNotBlank() }
        val licence = item.licence?.takeIf { it.isNotBlank() }
        val reasons = buildList {
            if (credit == null) add("The record has no credit information.")
            if (licence == null) add("The record states no licence.")
            else if (!CC_BY.containsMatchIn(licence)) add("Licence is not a Creative Commons Attribution licence: $licence.")
        }
        return CreditAssessment(
            status = if (reasons.isEmpty()) CreditAssessment.Status.LICENSED_ATTRIBUTION else CreditAssessment.Status.NEEDS_REVIEW,
            creditLine = credit,
            otherParties = emptyList(),
            reasons = reasons,
            licence = licence,
        )
    }
}
