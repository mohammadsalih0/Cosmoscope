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
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Fixtures in src/test/resources/djp/ are REAL pages saved on 2026-12-09 (eso1912a, noirlab2007a, and each site's first list page).

private fun djpFixture(name: String): String =
    DjangoplicityPagesTest::class.java.getResourceAsStream("/djp/$name")!!.readBytes().toString(Charsets.UTF_8)

private class DjpFakeFetcher(private val answer: (String) -> FetchResult) : HttpFetcher {
    val requested = mutableListOf<String>()
    override suspend fun get(url: String): FetchResult { requested += url; return answer(url) }
}

private fun <T> djpRunNow(block: suspend () -> T): T {
    var result: Result<T>? = null
    block.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
    return result!!.getOrThrow()
}

class DjangoplicityPagesTest {
    @Test fun esoDetail() {
        val i = DjangoplicityPages.parseDetail(djpFixture("eso_eso1912a.html"), GallerySource.ESO)
        assertEquals("eso1912a", i.nasaId)
        assertEquals("Total solar eclipse, La Silla Observatory, 2019", i.title)
        assertEquals("ESO/R. Lucchesi", i.creditText)
        assertEquals("3 July 2019, 02:00", i.dateCreated)
        assertEquals("https://cdn.eso.org/images/screen/eso1912a.jpg", i.fullImageUrl)
        assertEquals("https://cdn.eso.org/images/large/eso1912a.jpg", i.deepZoomUrl)       // 2.4 MB, within the limit
        assertNull(i.licence); assertNull(i.placement)
    }

    @Test fun noirlabDetail() {
        val i = DjangoplicityPages.parseDetail(djpFixture("noirlab_noirlab2007a.html"), GallerySource.NOIRLAB)
        assertEquals("noirlab2007a", i.nasaId)
        assertEquals("Minimoon 2020 CD3 in Color", i.title)
        assertEquals("International Gemini Observatory/NOIRLab/NSF/AURA/G. Fedorets", i.creditText)
        assertEquals("Feb. 27, 2020, 3 a.m.", i.dateCreated)
        assertEquals("https://storage.noirlab.edu/media/archives/images/large/noirlab2007a.jpg", i.deepZoomUrl)
    }

    @Test fun noLicenceMeansNeedsReview() {
        val i = DjangoplicityPages.parseDetail(djpFixture("eso_eso1912a.html"), GallerySource.ESO)
        val a = GalleryCredit.assess(i)
        assertEquals(CreditAssessment.Status.NEEDS_REVIEW, a.status)
        assertEquals("ESO/R. Lucchesi", a.creditLine)
    }

    @Test fun lists() {
        val eso = DjangoplicityPages.parseList(djpFixture("eso_list.html"), GallerySource.ESO)
        assertEquals(50, eso.size)
        assertEquals("eso2208-eht-mwa", eso[0].nasaId); assertEquals("First image of our black hole", eso[0].title)
        assertTrue(eso.any { it.title == "ALMA's world at night" })                             // &#39; decoded
        assertTrue(eso.any { it.title.startsWith("ESO’s VLT reveals") && it.title.contains("Nebula's hidden") })
        val noir = DjangoplicityPages.parseList(djpFixture("noirlab_list.html"), GallerySource.NOIRLAB)
        assertEquals(50, noir.size)
        assertEquals("noirlab2424a", noir[0].nasaId); assertEquals("Rosette Nebula Captured with DECam", noir[0].title)
        assertTrue(noir.all { it.previewUrl!!.startsWith("https://") })
    }

    @Test fun pageWithoutListIsFormatErrorNotEmpty() {
        assertFailsWith<NasaFormatException> { DjangoplicityPages.parseList("<html>maintenance</html>", GallerySource.ESO) }
        assertFailsWith<NasaFormatException> { DjangoplicityPages.parseDetail("<html>maintenance</html>", GallerySource.ESO) }
    }

    @Test fun clientMapsFailuresAndBuildsUrls() {
        val f = DjpFakeFetcher { FetchResult.Error("offline") }
        val c = DjangoplicityClient(f, GallerySource.ESO)
        assertIs<NasaResult.Failure>(djpRunNow { c.search("carina nebula") })
        assertEquals("https://www.eso.org/public/images/?search=carina+nebula", f.requested.single())
        assertIs<NasaResult.Failure>(djpRunNow { DjangoplicityClient(DjpFakeFetcher { FetchResult.NotFound }, GallerySource.NOIRLAB).image("noirlab2007a") })
        val ok = djpRunNow { DjangoplicityClient(DjpFakeFetcher { FetchResult.Ok(djpFixture("noirlab_noirlab2007a.html").toByteArray()) }, GallerySource.NOIRLAB).image("noirlab2007a") }
        assertIs<NasaResult.Ok<GalleryItem>>(ok)
    }
}
