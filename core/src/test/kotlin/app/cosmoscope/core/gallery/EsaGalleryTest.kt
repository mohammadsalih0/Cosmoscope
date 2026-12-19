package app.cosmoscope.core.gallery

import app.cosmoscope.core.hips.FetchResult
import app.cosmoscope.core.hips.HttpFetcher
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Fixtures in src/test/resources/esa/ are REAL records saved with curl on 2026-11-22
// (the Webb list is the first 5 of 20 entries; the Hubble list is 4 whole records cut from the start of the full list).

private fun esaFixture(name: String): String =
    EsaGalleryTest::class.java.getResourceAsStream("/esa/$name")!!.readBytes().toString(Charsets.UTF_8)

private class EsaFakeFetcher(private val answer: (String) -> FetchResult) : HttpFetcher {
    val requested = mutableListOf<String>()
    override suspend fun get(url: String): FetchResult { requested += url; return answer(url) }
}

private fun <T> esaRunNow(block: suspend () -> T): T {
    var result: Result<T>? = null
    block.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
    return result!!.getOrThrow()
}

class EsaGalleryTest {
    private val jupiter = EsaHubbleParser.parseRecord(esaFixture("hubble_heic2017a.json"))
    private val hubble = EsaHubbleParser.parseList(esaFixture("hubble_list_4.json"))
    private val webb = EsaWebbParser.parsePotmList(esaFixture("webb_potm_5.json"))
    private fun h(id: String) = hubble.first { it.nasaId == id }

    // ---- Python bytes text ----

    @Test fun decodesWrappedTextAndLeavesOtherTextAlone() {
        assertEquals("NASA, ESA, and STScI", PyBytesRepr.decode("b'NASA, ESA, and STScI'"))
        assertEquals("Hubble's View", PyBytesRepr.decode("b\"Hubble's View\""))
        assertEquals("", PyBytesRepr.decode("b''"))
        for (plain in listOf("plain text", "bunch", "b'", "b'unclosed", "")) assertEquals(plain, PyBytesRepr.decode(plain))
    }

    @Test fun decodesEscapes() {
        assertEquals("Hubble\u2019s sharp", PyBytesRepr.decode("b'Hubble\\xe2\\x80\\x99s sharp'"))     // UTF-8 bytes as \x escapes
        assertEquals("\u00a0 This", PyBytesRepr.decode("b'\\xc2\\xa0 This'"))
        assertEquals("a\r\nb", PyBytesRepr.decode("b'a\\r\\nb'"))
        assertEquals("it's", PyBytesRepr.decode("b'it\\'s'"))
        assertEquals("a\\b", PyBytesRepr.decode("b'a\\\\b'"))
        assertEquals("a\\xZZb", PyBytesRepr.decode("b'a\\xZZb'"))                                     // not a valid escape: kept
    }

    // ---- Hubble records (real) ----

    @Test fun jupiterRecordFieldsAreDecoded() {
        assertEquals("heic2017a", jupiter.nasaId)
        assertEquals("Hubble's View of Jupiter and Europa in August 2020", jupiter.title)
        assertEquals("NASA, ESA, A. Simon (Goddard Space Flight Center), and M. H. Wong (University of California, Berkeley) and the OPAL team.", jupiter.creditText)
        assertEquals("Creative Commons Attribution 4.0 International License", jupiter.licence)
        assertEquals(GallerySource.ESA_HUBBLE, jupiter.source)
        assertTrue(jupiter.description.contains("Hubble\u2019s"))
        assertTrue(!jupiter.description.contains("\\x"))
        assertNull(jupiter.placement)                                                                // planets have no sky position
        assertEquals("https://esahubble.org/images/heic2017a/", jupiter.detailsUrl)
    }

    @Test fun imageLinksAreHttpsAndPickTheRightSizes() {
        assertEquals("https://cdn.esahubble.org/archives/images/thumb300y/heic2017a.jpg", jupiter.previewUrl)
        assertEquals("https://cdn.esahubble.org/archives/images/screen/heic2017a.jpg", jupiter.fullImageUrl)
        assertEquals("https://cdn.esahubble.org/archives/images/large/heic2017a.jpg", jupiter.deepZoomUrl)
        assertEquals("https://cdn.esahubble.org/archives/images/large/heic2007a.jpg", h("heic2007a").deepZoomUrl)   // 101 MB, under the 150 MB cap
    }

    @Test fun deepSkyRecordsCarryASkyPlacement() {
        val p = assertNotNull(h("heic2007a").placement)
        assertEquals(83.0972941061, p.raDeg, 1e-9)
        assertEquals(-67.7011740592, p.decDeg, 1e-9)
        assertEquals(8521.5, p.refPixelX, 1e-9)
        assertEquals(5855.0, p.refPixelY, 1e-9)
        assertEquals(-1.1118347203e-05, p.scaleXDegPerPx, 1e-15)
        assertEquals(1.1118347203e-05, p.scaleYDegPerPx, 1e-15)
        assertEquals(23.98, p.rotationDeg, 1e-9)
        assertEquals(17043, p.widthPx)
        assertEquals(11710, p.heightPx)
        assertEquals(listOf("NGC 2014", "NGC 2020"), h("heic2007a").keywords)
        assertEquals("Tapestry of Blazing Starbirth", h("heic2007a").title)
        assertEquals("NASA, ESA, and STScI", h("heic2007a").creditText)
    }

    @Test fun listHasFourRecordsAndThreeHavePlacements() {
        assertEquals(listOf("heic2017a", "heic2007a", "heic1509a", "heic1501a"), hubble.map { it.nasaId })
        assertEquals(listOf(false, true, true, true), hubble.map { it.placement != null })
    }

    @Test fun placementNeedsEveryNumberAndIcrsTan() {
        fun rec(extra: String) = """{"ID":"x","Spatial.CoordinateFrame":"ICRS","Spatial.CoordsystemProjection":"TAN","Spatial.Quality":"Full",
            "Spatial.ReferenceValue":["1","2"],"Spatial.ReferencePixel":["3","4"],"Spatial.Scale":["-0.1","0.1"],
            "Spatial.ReferenceDimension":["100.0","50.0"]$extra}"""
        assertNull(EsaHubbleParser.parseRecord(rec(""","Spatial.Rotation":null""")).placement)               // no rotation: not guessed
        assertEquals(100, EsaHubbleParser.parseRecord(rec(""","Spatial.Rotation":"10"""")).placement?.widthPx)
        assertNull(EsaHubbleParser.parseRecord(rec(""","Spatial.Rotation":"10"""").replace("ICRS", "FK5")).placement)
        assertNull(EsaHubbleParser.parseRecord(rec(""","Spatial.Rotation":"10"""").replace("TAN", "SIN")).placement)
        assertNull(EsaHubbleParser.parseRecord(rec(""","Spatial.Rotation":"10"""").replace("\"Full\"", "\"Position\"")).placement)   // only complete solutions
    }

    @Test fun hubbleBadInputsFail() {
        assertFailsWith<NasaFormatException> { EsaHubbleParser.parseRecord("{}") }
        assertFailsWith<NasaFormatException> { EsaHubbleParser.parseRecord("<html>down</html>") }
        assertFailsWith<NasaFormatException> { EsaHubbleParser.parseList("{}") }
        assertEquals(0, EsaHubbleParser.parseList("[]").size)
        assertEquals(1, EsaHubbleParser.parseList("""[{}, {"ID":"a"}]""").size)
    }

    // ---- Webb list (real) ----

    @Test fun parsesWebbPictureOfTheMonth() {
        assertEquals(listOf("potm2610a", "potm2609a", "potm2608a", "potm2607a", "potm2606a"), webb.map { it.nasaId })
        val first = webb[0]
        assertEquals("Stars brewing in a nebulous cauldron", first.title)
        assertTrue(first.description.startsWith("In this Picture of the Month"))
        assertTrue(!first.description.contains("<p>"))
        assertEquals("2026-10-22T10:00:00", first.dateCreated)
        assertEquals("https://cdn.esawebb.org/archives/images/thumb300y/potm2610a.jpg", first.previewUrl)
        assertEquals("https://cdn.esawebb.org/archives/images/screen/potm2610a.jpg", first.fullImageUrl)
        assertEquals(GallerySource.ESA_WEBB, first.source)
        assertNull(first.deepZoomUrl)
    }

    @Test fun webbEntryWithoutImageIsSkipped() {
        val items = EsaWebbParser.parsePotmList("""[{"id":"potm2504","image":null,"title":"x"},{"image":"potm1","title":"y","description":"<p>d</p>","formats_url":{}}]""")
        assertEquals(listOf("potm1"), items.map { it.nasaId })
        assertNull(items[0].previewUrl)
    }

    // ---- Webb per-image record (real) ----

    private val webbRecord = EsaWebbParser.parseRecord(esaFixture("webb_potm2610a.json"))

    @Test fun webbRecordHasCreditLicenceAndPosition() {
        assertEquals("potm2610a", webbRecord.nasaId)
        assertEquals(GallerySource.ESA_WEBB, webbRecord.source)
        assertEquals("Stars brewing in a nebulous cauldron", webbRecord.title)
        assertEquals("Creative Commons Attribution 4.0 International License", webbRecord.licence)
        assertEquals("ESA/Webb, NASA & CSA, E. Sabbi, M. Zamani (ESA/Webb)Acknowledgement: M. H. \u00d6zsara\u00e7", webbRecord.creditText)
        assertTrue(webbRecord.description.contains("LHA\u00a0120-N\u00a0159"))
        assertEquals("https://cdn.esawebb.org/archives/images/large/potm2610a.jpg", webbRecord.deepZoomUrl)   // 19.8 MB jpg; the original is a 376 MB tif
        val p = assertNotNull(webbRecord.placement)
        assertEquals(84.9705853420664, p.raDeg, 1e-9)
        assertEquals(-69.75456869585868, p.decDeg, 1e-9)
        assertEquals(24.36, p.rotationDeg, 1e-6)
        assertEquals(9694, p.widthPx)
        assertEquals(6463, p.heightPx)
        assertEquals(CreditAssessment.Status.LICENSED_ATTRIBUTION, GalleryCredit.assess(webbRecord).status)
    }

    @Test fun webbImageCallUsesThePerImageUrl() {
        val f = EsaFakeFetcher { FetchResult.Ok(esaFixture("webb_potm2610a.json").toByteArray()) }
        val r = esaRunNow { EsaClient(f).webbImage("potm2610a") }
        assertEquals("https://esawebb.org/images/potm2610a/api/json/", f.requested.single())
        assertEquals("potm2610a", assertIs<NasaResult.Ok<GalleryItem>>(r).value.nasaId)
        assertIs<NasaResult.Failure>(esaRunNow { EsaClient(EsaFakeFetcher { FetchResult.Error("x") }).webbImage("potm2610a") })
    }

    // ---- credit rules ----

    @Test fun ccByRecordsWithCreditAreLicensedAttribution() {
        for (item in listOf(jupiter, h("heic2007a"))) {
            val a = GalleryCredit.assess(item)
            assertEquals(CreditAssessment.Status.LICENSED_ATTRIBUTION, a.status)
            assertEquals(item.creditText, a.creditLine)
            assertEquals("Creative Commons Attribution 4.0 International License", a.licence)
        }
    }

    @Test fun webbListEntriesStateNoCreditOrLicenceSoNeedReview() {
        for (item in webb) {
            val a = GalleryCredit.assess(item)
            assertEquals(CreditAssessment.Status.NEEDS_REVIEW, a.status)
            assertEquals(2, a.reasons.size)
        }
    }

    @Test fun otherLicencesNeedReviewAndNasaRecordsStillUseNasaRules() {
        val odd = jupiter.copy(licence = "All rights reserved")
        assertEquals(CreditAssessment.Status.NEEDS_REVIEW, GalleryCredit.assess(odd).status)
        val nasa = GalleryItem("X", "t", "d", emptyList(), null, null, null, emptyList(), null, "NASA/JPL-Caltech", "image", null, null, null)
        assertEquals(CreditAssessment.Status.NASA_CREDIT_ONLY, GalleryCredit.assess(nasa).status)
    }

    // ---- client ----

    @Test fun hubbleImageCallUsesTheRecordUrl() {
        val f = EsaFakeFetcher { FetchResult.Ok(esaFixture("hubble_heic2017a.json").toByteArray()) }
        val r = esaRunNow { EsaClient(f).hubbleImage(" heic2017a ") }
        assertEquals("https://esahubble.org/images/heic2017a/api/json/", f.requested.single())
        assertEquals("heic2017a", assertIs<NasaResult.Ok<GalleryItem>>(r).value.nasaId)
        assertIs<NasaResult.Failure>(esaRunNow { EsaClient(f).hubbleImage("  ") })
    }

    @Test fun webbListCallUsesThePotmUrl() {
        val f = EsaFakeFetcher { FetchResult.Ok(esaFixture("webb_potm_5.json").toByteArray()) }
        val r = esaRunNow { EsaClient(f).webbPictureOfTheMonth() }
        assertEquals("https://esawebb.org/images/potm/json/", f.requested.single())
        assertEquals(5, assertIs<NasaResult.Ok<List<GalleryItem>>>(r).value.size)
    }

    @Test fun serviceProblemsAreFailuresNeverEmptyLists() {
        for (answer in listOf(FetchResult.NotFound, FetchResult.Error("timeout"), FetchResult.Ok("<html>unavailable</html>".toByteArray()), FetchResult.Ok("{}".toByteArray()))) {
            assertIs<NasaResult.Failure>(esaRunNow { EsaClient(EsaFakeFetcher { answer }).webbPictureOfTheMonth() })
            assertIs<NasaResult.Failure>(esaRunNow { EsaClient(EsaFakeFetcher { answer }).hubbleImage("heic2017a") })
        }
    }
}
