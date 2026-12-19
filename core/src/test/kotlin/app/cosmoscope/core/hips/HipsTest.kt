package app.cosmoscope.core.hips

import app.cosmoscope.core.healpix.Healpix
import app.cosmoscope.core.sky.SkyCamera
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Sample reconstructed from an excerpt of the live CDS DSS2 colour properties file.
private val DSS_PROPS = """
    hips_doi = 10.26093/cds/aladin/ht9n-7r
    creator_did = ivo://CDS/P/DSS2/color
    obs_title = DSS colored
    obs_copyright = Digitized Sky Survey - STScI/NASA, Colored & Healpixed by CDS
    obs_copyright_url = http://archive.stsci.edu/dss/copyright.html
    hips_version = 1.4
    hips_order = 9
    hips_frame = equatorial
    hips_tile_width = 512
    hips_tile_format = jpeg
    dataproduct_type = image
    hips_status = public master clonableOnce
    hips_rgb_red = DSS2Merged [1488.0 8488.8125 14666.0 Linear]
    #hips_service_url = ex: http://yourHipsServer/DSS2 color
    hips_copyright = CNRS/Unistra
    hips_license = ODbL-1.0
    hips_initial_ra = 085.30251
    hips_initial_dec = -02.25468
    hips_initial_fov = 2
    moc_sky_fraction = 1
""".trimIndent()

class HipsTest {
    private val survey = HipsSurvey.fromProperties("https://example.org/dss/", HipsProperties.parse(DSS_PROPS))

    @Test fun parsesPropertiesIncludingValuesWithEqualsAndComments() {
        val p = HipsProperties.parse(DSS_PROPS)
        assertEquals("ODbL-1.0", p.first("hips_license"))
        assertNull(p.first("hips_service_url"))                 // commented out
        assertTrue(p.first("hips_rgb_red")!!.startsWith("DSS2Merged"))
    }

    @Test fun buildsSurveyAndCredit() {
        assertEquals(9, survey.maxOrder); assertEquals(512, survey.tileWidth)
        assertEquals(TileFormat.JPEG, survey.tileFormat)
        assertEquals("https://example.org/dss", survey.baseUrl)
        assertEquals(85.30251, survey.initialRa!!, 1e-9)
        assertTrue(survey.credit.isComplete)
        assertTrue(survey.credit.creditLine().contains("ODbL-1.0"))
    }

    @Test fun tileUrlFollowsSpecExample() {
        // IVOA HiPS 1.0: order 6, index 10302 -> Norder6/Dir10000/Npix10302.<ext>
        assertEquals("https://example.org/dss/Norder6/Dir10000/Npix10302.jpg", survey.tileUrl(TileKey(6, 10302)))
        assertEquals("https://example.org/dss/Norder3/Dir0/Npix5.jpg", survey.tileUrl(TileKey(3, 5)))
    }

    @Test fun rejectsUnsupportedFrameAndFitsOnly() {
        assertFailsWith<HipsException> {
            HipsSurvey.fromProperties("x", HipsProperties.parse(DSS_PROPS.replace("equatorial", "galactic")))
        }
        assertFailsWith<HipsException> {
            HipsSurvey.fromProperties("x", HipsProperties.parse(DSS_PROPS.replace("= jpeg", "= fits")))
        }
    }

    @Test fun picksFirstDisplayableFormat() {
        val s = HipsSurvey.fromProperties("x", HipsProperties.parse(DSS_PROPS.replace("= jpeg", "= fits png jpeg")))
        assertEquals(TileFormat.PNG, s.tileFormat)
    }

    @Test fun missingCreditIsReportedNotInvented() {
        val bare = DSS_PROPS.lines().filterNot { it.startsWith("obs_copyright") || it.startsWith("hips_copyright") }.joinToString("\n")
        val s = HipsSurvey.fromProperties("x", HipsProperties.parse(bare))
        assertEquals(false, s.credit.isComplete)
        assertTrue(s.credit.creditLine().contains("No credit stated"))
    }

    @Test fun targetOrderGrowsWithZoomAndRespectsBounds() {
        fun order(fov: Double) = TileSelector.targetOrder(survey, SkyCamera(0.0, 0.0, fov), 2400.0)
        assertEquals(3, order(120.0)); assertEquals(3, order(40.0))
        assertTrue(order(2.0) in 6..8)
        assertEquals(9, order(0.05))                             // capped at survey max order
    }

    @Test fun visibleTilesContainCentreTileAndStayBounded() {
        val cam = SkyCamera(83.82, -5.39, 2.0)
        val plan = TileSelector.plan(cam, survey, 1080.0, 2400.0)
        val top = plan.levels.last()
        assertEquals(plan.targetOrder, top.order)
        assertEquals(Healpix.angToNested(top.order, cam.raDeg, cam.decDeg), top.tiles.first().ipix) // centre first
        assertTrue(top.tiles.size in 1..60)
        assertEquals(3, plan.levels.first().order)               // coarse base level always present
    }

    @Test fun confirmedLayoutPutsSouthTopLeftAndNorthBottomRight() {
        // Layout confirmed on a device. Tile 0 lies in base face 0: its south vertex is (RA 45, Dec 0)
        // and its north vertex is the pole. L4: south = image top-left, north = image bottom-right.
        assertEquals(TileOrientation.L4, TileOrientation.DEFAULT)
        val n = 4
        val g = TileGeometry.gridRaDec(TileKey(0, 0), n)
        fun at(i: Int, j: Int) = doubleArrayOf(g[(j * (n + 1) + i) * 2], g[(j * (n + 1) + i) * 2 + 1])
        val topLeft = at(0, 0); val bottomRight = at(n, n)
        assertEquals(45.0, topLeft[0], 1e-9); assertEquals(0.0, topLeft[1], 1e-9)
        assertEquals(90.0, bottomRight[1], 1e-9)
    }

    @Test fun everyLayoutIsADistinctSquareSymmetry() {
        val seen = HashSet<List<Int>>()
        val uv = DoubleArray(2)
        for (o in TileOrientation.entries) {
            val corners = listOf(0.0 to 0.0, 1.0 to 0.0, 0.0 to 1.0, 1.0 to 1.0).flatMap { (a, b) ->
                o.map(a, b, uv); listOf(uv[0].toInt(), uv[1].toInt())
            }
            assertEquals(4, corners.chunked(2).toSet().size, "$o must map the 4 image corners to 4 distinct corners")
            seen += corners
        }
        assertEquals(8, seen.size)
    }

    @Test fun orientationCycleVisitsAllEight() {
        var o = TileOrientation.L1
        val visited = mutableSetOf<TileOrientation>()
        repeat(8) { visited += o; o = o.next() }
        assertEquals(8, visited.size); assertEquals(TileOrientation.L1, o)
    }

    @Test fun wholeSkyViewNeedsManyOrder3TilesButTheyAreSmallOnScreen() {
        val plan = TileSelector.plan(SkyCamera(95.0, 89.89, 120.0), survey, 1080.0, 2400.0)
        assertEquals(3, plan.targetOrder)
        assertTrue(plan.levels.last().tiles.size in 100..300, "got ${plan.levels.last().tiles.size}")
        assertTrue(plan.order3TilePx < 200.0, "tile px ${plan.order3TilePx}")   // so a 64 px Allsky tile is enough
    }
}
