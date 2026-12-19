package app.cosmoscope.core.healpix

import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HealpixTest {
    private fun center(order: Int, ipix: Long): DoubleArray {
        val xyf = Healpix.nestedToXyf(order, ipix)
        val n = (1L shl order).toDouble()
        val out = DoubleArray(2)
        Healpix.faceFractionToRaDec(xyf.face, (xyf.ix + 0.5) / n, (xyf.iy + 0.5) / n, out)
        return out
    }

    @Test fun baseFaceCentresMatchKnownValues() {
        // Order 0: (z, phi) from the HEALPix definition. dec = asin(z).
        val c0 = center(0, 0); assertEquals(45.0, c0[0], 1e-9); assertEquals(Math.toDegrees(kotlin.math.asin(2.0 / 3.0)), c0[1], 1e-9)
        val c4 = center(0, 4); assertEquals(0.0, c4[0], 1e-9); assertEquals(0.0, c4[1], 1e-9)
        val c8 = center(0, 8); assertEquals(45.0, c8[0], 1e-9); assertEquals(-Math.toDegrees(kotlin.math.asin(2.0 / 3.0)), c8[1], 1e-9)
    }

    @Test fun face0CornersAreSouthAtEquatorAndNorthAtPole() {
        val out = DoubleArray(2)
        Healpix.faceFractionToRaDec(0, 0.0, 0.0, out)
        assertEquals(45.0, out[0], 1e-9); assertEquals(0.0, out[1], 1e-9)
        Healpix.faceFractionToRaDec(0, 1.0, 1.0, out)
        assertEquals(90.0, out[1], 1e-9)
    }

    @Test fun centreRoundTripAndNesting() {
        for (order in 0..5) {
            for (ipix in 0 until Healpix.pixelCount(order)) {
                val c = center(order, ipix)
                assertEquals(ipix, Healpix.angToNested(order, c[0], c[1]), "order=$order ipix=$ipix")
                if (order > 0) assertEquals(ipix shr 2, Healpix.angToNested(order - 1, c[0], c[1]))
            }
        }
    }

    @Test fun xyfRoundTrip() {
        for (order in listOf(1, 7, 13)) {
            for (ipix in listOf(0L, 1L, 77L, Healpix.pixelCount(order) - 1)) {
                val x = Healpix.nestedToXyf(order, ipix)
                assertEquals(ipix, Healpix.xyfToNested(order, x.face, x.ix, x.iy))
            }
        }
    }

    @Test fun averagePixelSizeMatchesHipsSpecTable() {
        // IVOA HiPS 1.0 table: order 3 tile angular size ~ 7.329 deg
        val deg = Math.toDegrees(kotlin.math.sqrt(4 * PI / Healpix.pixelCount(3)))
        assertTrue(abs(deg - 7.329) < 0.001)
    }
}
