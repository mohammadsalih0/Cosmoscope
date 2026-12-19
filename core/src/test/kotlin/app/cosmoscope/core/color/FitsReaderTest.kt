package app.cosmoscope.core.color

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// Real file: HST WFPC2 NGC 4151, filter FR533P15, 200x200x4 float32 (4 chips). Expected values read with Python.
class FitsReaderTest {
    private val bytes = FitsReaderTest::class.java.getResourceAsStream("/fits/hst-wfpc-II-800-800-4.fits")!!.readBytes()
    private val img = FitsReader.read(bytes)

    @Test fun shapeAndHeader() {
        assertEquals(200, img.width); assertEquals(200, img.height); assertEquals(4, img.planes.size)
        assertEquals("HST", img.header.string("TELESCOP"))
        assertEquals("FR533P15", img.header.string("FILTNAM1"))
        assertEquals(182.6311886308, img.header.double("CRVAL1")!!, 1e-9)
    }
    @Test fun firstValueWinsForRepeatedKeys() {
        assertEquals("STScI-STSDAS", img.header.string("ORIGIN"))
    }
    @Test fun pixelsMatchPythonReading() {
        assertEquals(-1.5442986f, img.pixel(0, 0, 0), 1e-6f)
        assertEquals(0.5044581f, img.pixel(1, 0, 0), 1e-6f)
        assertEquals(0.24158627f, img.pixel(2, 10, 3), 1e-6f)
        assertEquals(0.78165907f, img.pixel(3, 199, 199), 1e-6f)
        assertEquals(3740.5129f, img.planes[1].max(), 1e-3f)
        assertEquals(-5.1234851f, img.planes.minOf { it.min() }, 1e-5f)
    }
    @Test fun pivotWavelengthIsNanometres() {
        assertEquals(488.4258, img.pivotWavelengthNm!!, 1e-3)
    }
    @Test fun clipOnRealPlane() {
        val c = Stretch.percentileClip(img.planes[0], 0.5, 99.5)!!
        assertEquals(-2.1595156f, c.lo, 1e-4f); assertEquals(4.9574938f, c.hi, 1e-4f)
    }
    @Test fun extensionIsNotAnImage() {
        assertFailsWith<FitsFormatException> { FitsReader.read(bytes, 1) }
        assertFailsWith<FitsFormatException> { FitsReader.read(bytes, 2) }
    }
    @Test fun truncatedFileFails() {
        assertFailsWith<FitsFormatException> { FitsReader.read(bytes.copyOf(30000)) }
        assertFailsWith<FitsFormatException> { FitsReader.read(ByteArray(100)) }
    }
}
