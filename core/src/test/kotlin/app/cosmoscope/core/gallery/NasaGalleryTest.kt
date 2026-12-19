package app.cosmoscope.core.gallery

import app.cosmoscope.core.hips.FetchResult
import app.cosmoscope.core.hips.HttpFetcher
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Fixtures in src/test/resources/nasa/ are REAL responses saved with curl on 2026-11-21.

private fun fixture(name: String): String =
    NasaGalleryTest::class.java.getResourceAsStream("/nasa/$name")!!.readBytes().toString(Charsets.UTF_8)

private class RecordingFetcher(private val answer: (String) -> FetchResult) : HttpFetcher {
    val requested = mutableListOf<String>()
    override suspend fun get(url: String): FetchResult { requested += url; return answer(url) }
}

private fun <T> runNow(block: suspend () -> T): T {
    var result: Result<T>? = null
    block.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
    return result!!.getOrThrow()
}

class NasaGalleryTest {
    private val page = NasaSearchParser.parse(fixture("nasa_search.json"))
    private fun item(id: String) = page.items.first { it.nasaId == id }

    // ---- search parsing ----

    @Test fun parsesAllElevenRealRecords() {
        assertEquals(11, page.items.size)
        assertEquals(11, page.totalHits)
        assertEquals(0, page.skipped)
        assertTrue(page.items.all { it.mediaType == "image" })
    }

    @Test fun readsLinksAndSecuresNothingThatIsAlreadyHttps() {
        val first = page.items[0]
        assertEquals("GSFC_20171208_Archive_e000732", first.nasaId)
        assertEquals("Pillars of Creation Revealed in 3-D", first.title)
        assertEquals("https://images-assets.nasa.gov/image/GSFC_20171208_Archive_e000732/GSFC_20171208_Archive_e000732~thumb.jpg", first.previewUrl)
        assertEquals("https://images-assets.nasa.gov/image/GSFC_20171208_Archive_e000732/GSFC_20171208_Archive_e000732~orig.jpg", first.fullImageUrl)
        assertEquals("https://images-assets.nasa.gov/image/GSFC_20171208_Archive_e000732/collection.json", first.collectionUrl)
        assertEquals("https://images.nasa.gov/details/GSFC_20171208_Archive_e000732", first.detailsUrl)
    }

    @Test fun optionalFieldsAreNullWhenAbsent() {
        val gsfc = item("GSFC_20171208_Archive_e000732")
        assertEquals("Greenbelt, MD", gsfc.location)
        assertNull(gsfc.photographer)
        assertNull(gsfc.secondaryCreator)
        assertNull(item("PIA25433").photographer)
        assertEquals("NASA/JPL-Caltech", item("PIA25433").secondaryCreator)
        assertEquals("Arizona State University/Charlie Leight", item("jsc2025e042500").photographer)
    }

    @Test fun descriptionsHaveNoHtmlAndCreditsAreExtracted() {
        val d = page.items[0]
        assertFalse(d.description.contains("<a "))
        assertFalse(d.description.contains("</b>"))
        assertEquals(listOf("ESO/M. Kornmesser"), d.descriptionCredit)
        assertEquals(listOf("NASA, ESA, and the Hubble Heritage Team (STScI/AURA)"), item("GSFC_20171208_Archive_e000842").descriptionCredit)
    }

    @Test fun lineBreakInCreatorBecomesNewline() {
        val sc = assertNotNull(item("PIA03096").secondaryCreator)
        assertTrue(sc.contains("\n"))
        assertFalse(sc.contains("<br"))
    }

    // ---- format errors ----

    @Test fun rejectsNonJsonAndWrongShapes() {
        for (bad in listOf("", "<html>CDS-style outage page</html>", "[]", "{}", """{"collection":{}}""")) {
            assertFailsNasa(bad)
        }
    }

    @Test fun realApodErrorBodyIsNotSearchData() = assertFailsNasa(fixture("apod.json"))

    @Test fun missingItemsIsEmptyOnlyWhenServerSaysZeroHits() {
        val empty = NasaSearchParser.parse("""{"collection":{"version":"1.1","metadata":{"total_hits":0}}}""")
        assertEquals(0, empty.items.size)
        assertFailsNasa("""{"collection":{"version":"1.1","metadata":{"total_hits":5}}}""")
    }

    @Test fun recordsWithoutNasaIdAreSkippedAndCounted() {
        val p = NasaSearchParser.parse("""{"collection":{"items":[{"data":[{"title":"x"}]},{"data":[{"nasa_id":"A1","title":"ok"}]}],"metadata":{"total_hits":2}}}""")
        assertEquals(listOf("A1"), p.items.map { it.nasaId })
        assertEquals(1, p.skipped)
    }

    private fun assertFailsNasa(body: String) {
        try { NasaSearchParser.parse(body) } catch (e: NasaFormatException) { return }
        throw AssertionError("expected NasaFormatException for: ${body.take(40)}")
    }

    // ---- asset parsing ----

    @Test fun parsesRealAssetManifestAndUpgradesToHttps() {
        val a = NasaAssetParser.parse(fixture("nasa_asset.json"))
        assertEquals("PIA03096", a.nasaId)
        assertEquals("https://images-assets.nasa.gov/image/PIA03096/PIA03096~orig.jpg", a.original)
        assertEquals("https://images-assets.nasa.gov/image/PIA03096/PIA03096~large.jpg", a.large)
        assertEquals("https://images-assets.nasa.gov/image/PIA03096/PIA03096~medium.jpg", a.medium)
        assertEquals("https://images-assets.nasa.gov/image/PIA03096/PIA03096~small.jpg", a.small)
        assertEquals("https://images-assets.nasa.gov/image/PIA03096/PIA03096~thumb.jpg", a.thumb)
        assertEquals("https://images-assets.nasa.gov/image/PIA03096/metadata.json", a.metadataUrl)
        assertTrue(a.otherFiles.isEmpty())
    }

    @Test fun unknownAssetFilesAreKeptNotDropped() {
        val a = NasaAssetParser.parse("""{"collection":{"href":"http://images-api.nasa.gov/asset/V1","items":[{"href":"http://images-assets.nasa.gov/video/V1/V1~orig.mp4"},{"href":"http://example.org/x.bin"}]}}""")
        assertEquals("https://images-assets.nasa.gov/video/V1/V1~orig.mp4", a.original)
        assertEquals(listOf("http://example.org/x.bin"), a.otherFiles)   // non-NASA host is left alone
    }

    // ---- credit assessment (real records) ----

    @Test fun jplOnlyCreditsAreNasaCreditOnly() {
        for (id in listOf("PIA25433", "PIA24577")) {
            val a = NasaCredit.assess(item(id))
            assertEquals(CreditAssessment.Status.NASA_CREDIT_ONLY, a.status, id)
            assertEquals("NASA/JPL-Caltech", a.creditLine, id)
            assertTrue(a.otherParties.isEmpty(), id)
        }
    }

    @Test fun thirdPartyCreditsNeedReview() {
        val expectedOthers = mapOf(
            "GSFC_20171208_Archive_e000732" to listOf("ESO", "M. Kornmesser"),
            "GSFC_20171208_Archive_e000842" to listOf("ESA", "the Hubble Heritage Team", "STScI", "AURA"),
            "jsc2025e042500" to listOf("Arizona State University", "Charlie Leight"),
        )
        for ((id, others) in expectedOthers) {
            val a = NasaCredit.assess(item(id))
            assertEquals(CreditAssessment.Status.NEEDS_REVIEW, a.status, id)
            assertEquals(others, a.otherParties, id)
            assertTrue(a.reasons.isNotEmpty(), id)
        }
        val mixed = NasaCredit.assess(item("PIA03096"))      // IRAC + visible-light credits across two lines
        assertEquals(CreditAssessment.Status.NEEDS_REVIEW, mixed.status)
        assertEquals(listOf("Harvard-Smithsonian CfA", "ESA", "STScI", "DSS"), mixed.otherParties)
    }

    @Test fun exactlyTwoOfElevenRealRecordsPassTheNasaOnlyCheck() {
        val clean = page.items.filter { NasaCredit.assess(it).status == CreditAssessment.Status.NASA_CREDIT_ONLY }
        assertEquals(setOf("PIA25433", "PIA24577"), clean.map { it.nasaId }.toSet())
    }

    @Test fun missingCreditIsNeverClearedSilently() {
        val bare = GalleryItem("X", "t", "d", emptyList(), null, null, null, emptyList(), null, null, "image", null, null, null)
        val a = NasaCredit.assess(bare)
        assertEquals(CreditAssessment.Status.NEEDS_REVIEW, a.status)
        assertNull(a.creditLine)
    }

    // ---- client ----

    @Test fun searchBuildsEncodedUrlAndParsesRealBody() {
        val f = RecordingFetcher { FetchResult.Ok(fixture("nasa_search.json").toByteArray()) }
        val r = runNow { NasaLibraryClient(f).search("pillars of creation") }
        assertEquals("https://images-api.nasa.gov/search?q=pillars%20of%20creation&media_type=image", f.requested.single())
        assertEquals(11, assertIs<NasaResult.Ok<NasaSearchPage>>(r).value.items.size)
    }

    @Test fun pageParameterOnlyFromPageTwo() {
        val f = RecordingFetcher { FetchResult.Ok(fixture("nasa_search.json").toByteArray()) }
        runNow { NasaLibraryClient(f).search("m31", page = 2) }
        assertEquals("https://images-api.nasa.gov/search?q=m31&media_type=image&page=2", f.requested.single())
    }

    @Test fun blankQueryMakesNoRequest() {
        val f = RecordingFetcher { error("must not be called") }
        val r = runNow { NasaLibraryClient(f).search("   ") }
        assertTrue(f.requested.isEmpty())
        assertEquals(0, assertIs<NasaResult.Ok<NasaSearchPage>>(r).value.items.size)
    }

    @Test fun serviceProblemsAreFailuresNeverEmptyResults() {
        for (answer in listOf(FetchResult.NotFound, FetchResult.Error("timeout"), FetchResult.Ok("<html>unavailable</html>".toByteArray()), FetchResult.Ok(fixture("apod.json").toByteArray()))) {
            val r = runNow { NasaLibraryClient(RecordingFetcher { answer }).search("orion") }
            assertIs<NasaResult.Failure>(r)
        }
    }

    @Test fun assetCallEncodesIdAndParses() {
        val f = RecordingFetcher { FetchResult.Ok(fixture("nasa_asset.json").toByteArray()) }
        val r = runNow { NasaLibraryClient(f).asset("PIA03096") }
        assertEquals("https://images-api.nasa.gov/asset/PIA03096", f.requested.single())
        assertEquals("PIA03096", assertIs<NasaResult.Ok<NasaAsset>>(r).value.nasaId)
        assertIs<NasaResult.Failure>(runNow { NasaLibraryClient(f).asset(" ") })
    }
}
