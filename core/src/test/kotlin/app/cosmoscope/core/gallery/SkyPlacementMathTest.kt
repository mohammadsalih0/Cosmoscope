package app.cosmoscope.core.gallery

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun placementFixture(name: String): String =
    SkyPlacementMathTest::class.java.getResourceAsStream("/esa/$name")!!.readBytes().toString(Charsets.UTF_8)

class SkyPlacementMathTest {
    private val tol = 1e-6

    /** 1000 x 500 picture, 0.001 deg/pixel, reference value (100, 0) at the picture centre. */
    private fun synthetic(rotation: Double = 0.0, dec: Double = 0.0) =
        SkyPlacement(100.0, dec, 500.5, 250.5, -1e-3, 1e-3, rotation, 1000, 500)

    private fun mapper(p: SkyPlacement, w: Int = p.widthPx, h: Int = p.heightPx) = assertNotNull(ImageSkyMapper.create(p, w, h))

    @Test fun referencePixelMapsToReferenceValue() {
        val c = mapper(synthetic()).center
        assertEquals(100.0, c.raDeg, tol)
        assertEquals(0.0, c.decDeg, tol)
    }

    @Test fun eastIsLeftAndNorthIsUp() {
        val m = mapper(synthetic())
        assertTrue(m.skyAt(0.0, 0.5).raDeg > 100.4)          // left edge: larger RA (east)
        assertTrue(m.skyAt(1.0, 0.5).raDeg < 99.6)           // right edge: smaller RA
        assertTrue(m.skyAt(0.5, 0.0).decDeg > 0.24)          // top edge: north
        assertTrue(m.skyAt(0.5, 1.0).decDeg < -0.24)
    }

    @Test fun scaleIsDegreesPerPixel() {
        val p = m100px().skyAt(0.6, 0.5)                     // 100 pixels to the right of centre
        assertEquals(99.9, p.raDeg, 1e-6)
        assertEquals(0.0, p.decDeg, 1e-9)
    }
    private fun m100px() = mapper(synthetic())

    @Test fun positiveRotationTurnsNorthCounterClockwiseInThePicture() {
        // rotation +90: celestial north appears pointing LEFT in the picture
        val m = mapper(synthetic(rotation = 90.0))
        val left = m.skyAt(0.0, 0.5)
        assertEquals(0.5, left.decDeg, 1e-3)
        assertEquals(100.0, left.raDeg, 1e-3)
        // and the top of the picture points west (smaller RA)
        assertEquals(99.75, m.skyAt(0.5, 0.0).raDeg, 1e-3)
    }

    @Test fun realHubbleRecordKeepsItsReferencePointAndSize() {
        val rec = EsaHubbleParser.parseList(placementFixture("hubble_list_4.json")).first { it.nasaId == "heic2007a" }
        val p = assertNotNull(rec.placement)
        val m = mapper(p, 1280, 880)                           // the 1280 px "screen" jpg
        val fx = (p.refPixelX - 0.5) / p.widthPx
        val fy = 1.0 - (p.refPixelY - 0.5) / p.heightPx
        val at = m.skyAt(fx, fy)
        assertEquals(p.raDeg, at.raDeg, 1e-9)
        assertEquals(p.decDeg, at.decDeg, 1e-9)
        assertEquals(17043 * 1.1118347203e-05, m.widthDeg, 1e-4)     // 0.1895 degrees wide
        assertEquals(11710 * 1.1118347203e-05, m.heightDeg, 1e-4)
    }

    @Test fun bitmapOfADifferentShapeIsRejected() {
        val p = assertNotNull(EsaHubbleParser.parseList(placementFixture("hubble_list_4.json")).first { it.nasaId == "heic2007a" }.placement)
        assertNull(ImageSkyMapper.create(p, 1280, 700))
        assertNull(ImageSkyMapper.create(p, 0, 880))
        assertNull(ImageSkyMapper.create(p.copy(scaleXDegPerPx = 0.0), 1280, 880))
    }

    @Test fun gridHasTheRightSizeAndCorners() {
        val m = mapper(synthetic())
        val g = m.gridRaDec(4)
        assertEquals(5 * 5 * 2, g.size)
        val tl = m.skyAt(0.0, 0.0)
        assertEquals(tl.raDeg, g[0], 1e-12)
        assertEquals(tl.decDeg, g[1], 1e-12)
        val br = m.skyAt(1.0, 1.0)
        assertEquals(br.raDeg, g[g.size - 2], 1e-12)
        assertEquals(br.decDeg, g[g.size - 1], 1e-12)
    }

    @Test fun raWrapsAroundZero() {
        val p = SkyPlacement(0.05, 0.0, 500.5, 250.5, -1e-3, 1e-3, 0.0, 1000, 500)
        val m = mapper(p)
        val left = m.skyAt(0.0, 0.5).raDeg
        assertTrue(left in 0.0..360.0 && left < 1.0)           // 0.55
        val right = m.skyAt(1.0, 0.5).raDeg
        assertTrue(right > 359.0 && right < 360.0)             // -0.45 wraps to 359.55
    }

    @Test fun pictureOverlapTestIsGenerousButNotBlind() {
        val a = mapper(synthetic())                                   // 1.0 x 0.5 deg around (100, 0)
        val near = mapper(SkyPlacement(100.3, 0.1, 500.5, 250.5, -1e-3, 1e-3, 0.0, 1000, 500))
        val far = mapper(SkyPlacement(130.0, 0.0, 500.5, 250.5, -1e-3, 1e-3, 0.0, 1000, 500))
        assertTrue(a.mayOverlap(near))
        assertTrue(!a.mayOverlap(far))
    }
}
