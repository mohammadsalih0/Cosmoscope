package app.cosmoscope.core.color

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WcsTest {
    private val sky = DoubleArray(2)
    private val px = DoubleArray(2)

    // Header of the real WFPC2 sample (hst-wfpc-II-800-800-4.fits). Expected sky values were computed in Python with two
    // independent formulations (tangent-plane and the FITS "native spherical" rotation); they agreed to 1e-14 degrees.
    private val hst = TanWcs(182.6311886308, 39.39633673411, 420.0, 424.5, -1.067040E-6, -1.259580E-5, -1.260160E-5, 1.066550E-6)

    @Test fun referencePixelIsTheReferencePosition() {
        hst.pixelToSky(419.0, 423.5, sky)   // CRPIX is 1-based, so the 0-based index is one less
        assertEquals(182.6311886308, sky[0], 1e-9)
        assertEquals(39.39633673411, sky[1], 1e-9)
    }

    @Test fun cornersMatchIndependentCalculation() {
        hst.pixelToSky(0.0, 0.0, sky)
        assertEquals(182.63867052077813, sky[0], 1e-7); assertEquals(39.40116488097034, sky[1], 1e-7)
        hst.pixelToSky(199.0, 199.0, sky)
        assertEquals(182.63515177718108, sky[0], 1e-7); assertEquals(39.398869578406405, sky[1], 1e-7)
    }

    @Test fun roundTripReturnsTheSamePixel() {
        for ((x, y) in listOf(0.0 to 0.0, 199.0 to 0.0, 37.5 to 120.25, 3000.0 to -2000.0)) {
            hst.pixelToSky(x, y, sky)
            assertTrue(hst.skyToPixel(sky[0], sky[1], px))
            assertEquals(x, px[0], 1e-5); assertEquals(y, px[1], 1e-5)
        }
    }

    @Test fun binnedGridMatchesTheBlockCentres() {
        val b = hst.binned(4)
        b.pixelToSky(10.0, 7.0, sky)
        assertEquals(182.63813229774988, sky[0], 1e-7); assertEquals(39.40067341103183, sky[1], 1e-7)
        hst.pixelToSky(4 * 10 + 1.5, 4 * 7 + 1.5, sky)   // centre of old pixels 40..43 and 28..31
        assertEquals(182.63813229774988, sky[0], 1e-7)
    }

    @Test fun otherSideOfTheSkyIsRejected() {
        assertFalse(hst.skyToPixel(2.6311886308, -39.39633673411, px))
    }

    @Test fun headerMustBePlainTanWithCd() {
        val real = FitsReader.read(javaClass.getResourceAsStream("/fits/hst-wfpc-II-800-800-4.fits")!!.readBytes())
        assertNotNull(real.wcs)
        val noWcs = FitsReader.read(javaClass.getResourceAsStream("/fits/m17_502_crop.fits")!!.readBytes())
        assertNull(noWcs.wcs)
        assertNull(TanWcs.fromHeader(FitsHeader(mapOf("CTYPE1" to "RA---TAN-SIP", "CTYPE2" to "DEC--TAN-SIP"))))
    }

    @Test fun realHeaderGivesAboutTheKnownPixelScale() {
        val real = FitsReader.read(javaClass.getResourceAsStream("/fits/hst-wfpc-II-800-800-4.fits")!!.readBytes()).wcs!!
        real.pixelToSky(0.0, 0.0, sky); val a0 = sky[0]; val d0 = sky[1]
        real.pixelToSky(1.0, 0.0, sky)
        val dRa = (sky[0] - a0) * Math.cos(Math.toRadians(d0)) * 3600.0
        val dDec = (sky[1] - d0) * 3600.0
        assertTrue(abs(Math.hypot(dRa, dDec) - 0.0455) < 0.001)   // ~0.0455 arcsec per pixel (computed in Python)
    }
}
