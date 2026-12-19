package app.cosmoscope.core.places

import app.cosmoscope.core.catalog.CatalogEntry
import app.cosmoscope.core.catalog.CatalogIndex
import app.cosmoscope.core.catalog.ResolvedObject
import app.cosmoscope.core.sky.SkyCamera
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlacesTest {
    private fun o(n: String, ra: Double = 10.0, dec: Double = 20.0) = ResolvedObject(n, ra, dec, "G", 5.0, "t")

    @Test fun addFrontDedupesTrimsAndOrders() {
        var l = emptyList<ResolvedObject>()
        for (n in listOf("a", "b", "c", "a")) l = Places.addFront(l, o(n, ra = n[0].code.toDouble()), 3)
        assertEquals(listOf("a", "c", "b"), l.map { it.name })
        assertEquals(2, Places.addFront(l, o("d", 1.0), 2).size)
    }
    @Test fun toggleAddsThenRemoves() {
        val a = Places.toggle(emptyList(), o("x"), 10); assertTrue(Places.contains(a, o("x")))
        assertTrue(Places.toggle(a, o("x"), 10).isEmpty())
    }
    @Test fun mergeKeepsCurrentFirst() {
        assertEquals(listOf("new", "old"), Places.merge(listOf(o("new", 1.0)), listOf(o("new", 1.0), o("old", 2.0)), 10).map { it.name })
    }
    @Test fun codecRoundTripsAndSurvivesJunk() {
        val items = listOf(o("Andromeda\tGalaxy", 10.68, 41.27), ResolvedObject("Star", 1.5, -2.5, null, null, "s"))
        val back = PlaceCodec.decode(PlaceCodec.encode(items))
        assertEquals(listOf("Andromeda Galaxy", "Star"), back.map { it.name })
        assertEquals(41.27, back[0].decDeg); assertEquals(null, back[1].type); assertEquals(null, back[1].sizeArcmin)
        assertTrue(PlaceCodec.decode("garbage\nx\ty\tz\n\n").isEmpty())
        assertTrue(PlaceCodec.decode("n\t999\t0\t\t\ts").isEmpty()) // out-of-range RA rejected
    }

    private fun e(id: String, ra: Double, dec: Double, mag: Double?) = CatalogEntry(id, id, emptyList(), "G", ra, dec, mag, null, "t")
    @Test fun inViewFiltersByMagnitudeZoomAndVisibility() {
        val idx = CatalogIndex(listOf(e("bright", 10.0, 0.0, 5.0), e("faint", 10.1, 0.1, 8.0), e("behind", 190.0, 0.0, 1.0)))
        val cam40 = SkyCamera(10.0, 0.0, 40.0)
        assertEquals(listOf("bright"), idx.inView(cam40, 1000.0, 2000.0, 10).map { it.id })       // mag <= 6 at 40 deg
        assertEquals(listOf("bright", "faint"), idx.inView(SkyCamera(10.0, 0.0, 10.0), 1000.0, 2000.0, 10).map { it.id })
        assertTrue(idx.inView(SkyCamera(10.0, 0.0, 90.0), 1000.0, 2000.0, 10).isEmpty())
        assertEquals(1, idx.inView(SkyCamera(10.0, 0.0, 10.0), 1000.0, 2000.0, 1).size)
    }
}
