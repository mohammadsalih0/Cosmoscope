package app.cosmoscope.core.color

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LabAlignTest {
    private fun wcs(crpix1: Double, crpix2: Double = 50.5) = TanWcs(180.0, 0.0, crpix1, crpix2, -0.001, 0.0, 0.0, 0.001)

    private fun image(starX: Int, starY: Int, w: Int = 100, h: Int = 100): FloatArray =
        FloatArray(w * h) { 10f }.also { it[starY * w + starX] = 1000f }

    private fun ch(name: String, nm: Double, data: FloatArray, w: Int, h: Int, wcs: TanWcs?) = LabChannel(name, nm, w, h, data, null, wcs)

    @Test fun shiftedFileLandsOnTheSameStar() {
        // B's reference pixel is 10 px further right, so a star at A(60,40) sits at B(70,40).
        val a = ch("A", 500.0, image(60, 40), 100, 100, wcs(50.5))
        val b = ch("B", 650.0, image(70, 40), 100, 100, wcs(60.5))
        val r = LabAlign.align(listOf(a, b)) as AlignResult.Ok
        val out = r.channels[1]
        assertTrue(out.resampled)
        assertTrue(abs(out.data[40 * 100 + 60] - 1000f) < 1f)
        assertEquals(0f, out.data[40 * 100 + 95])          // outside B's coverage: no data
        assertSame(a, r.channels[0])
    }

    @Test fun differentSizeIsResampledOntoTheFirstGrid() {
        // B is a 50 x 50 crop of A's grid (its pixel 0 is A's pixel 25); star at A(60,40) is B(35,15).
        val a = ch("A", 500.0, image(60, 40), 100, 100, wcs(50.5))
        val b = ch("B", 650.0, image(35, 15, 50, 50), 50, 50, wcs(25.5, 25.5))
        val r = LabAlign.align(listOf(a, b)) as AlignResult.Ok
        val out = r.channels[1]
        assertEquals(100, out.width); assertEquals(100, out.height)
        assertTrue(abs(out.data[40 * 100 + 60] - 1000f) < 1f)
        assertEquals(0f, out.data[5 * 100 + 5])
    }

    @Test fun identicalGridsAreLeftAlone() {
        val a = ch("A", 500.0, image(60, 40), 100, 100, wcs(50.5))
        val b = ch("B", 650.0, image(60, 40), 100, 100, wcs(50.5))
        val r = LabAlign.align(listOf(a, b)) as AlignResult.Ok
        assertSame(b, r.channels[1])
    }

    @Test fun noCoordinatesSameSizeIsKeptAsBefore() {
        val a = ch("A", 500.0, image(60, 40), 100, 100, null)
        val b = ch("B", 650.0, image(60, 40), 100, 100, null)
        assertTrue(LabAlign.align(listOf(a, b)) is AlignResult.Ok)
    }

    @Test fun noCoordinatesDifferentSizeIsRefused() {
        val a = ch("A", 500.0, image(60, 40), 100, 100, wcs(50.5))
        val b = ch("B", 650.0, image(35, 15, 50, 50), 50, 50, null)
        assertTrue(LabAlign.align(listOf(a, b)) is AlignResult.Failed)
    }

    @Test fun nonOverlappingFilesAreRefused() {
        val a = ch("A", 500.0, image(60, 40), 100, 100, wcs(50.5))
        val far = TanWcs(190.0, 0.0, 50.5, 50.5, -0.001, 0.0, 0.0, 0.001)
        val b = ch("B", 650.0, image(60, 40), 100, 100, far)
        assertTrue(LabAlign.align(listOf(a, b)) is AlignResult.Failed)
    }
}
