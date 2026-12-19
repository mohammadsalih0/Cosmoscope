package app.cosmoscope.core.color

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// Real data: 200x200 crops of the HST WFPC2 M17 mosaics (F502N, F656N, F673N). Expected numbers computed in Python.
class M17CompositeTest {
    private fun load(w: String) = FitsReader.read(M17CompositeTest::class.java.getResourceAsStream("/fits/m17_${w}_crop.fits")!!.readBytes())
    private val blue = load("502"); private val green = load("656"); private val red = load("673")

    @Test fun readsFilterAndWavelength() {
        assertEquals("F673N", red.header.string("FILTNAM1"))
        assertEquals(673.2239, red.pivotWavelengthNm!!, 1e-3)
        assertEquals(219.37108f, blue.pixel(0, 100, 100), 1e-3f)
    }

    @Test fun chromaticMappingGivesRedGreenBlue() {
        val cs = ColorCompose.chromaticColors(listOf(blue, green, red).map { it.pivotWavelengthNm!! })
        assertEquals(listOf(Rgb(0f, 0f, 1f), Rgb(0f, 1f, 0f), Rgb(1f, 0f, 0f)), cs)
    }

    @Test fun compositePixelMatchesPython() {
        val imgs = listOf(blue, green, red)
        val cs = ColorCompose.chromaticColors(imgs.map { it.pivotWavelengthNm!! })
        val stretched = imgs.map { im ->
            val clip = Stretch.percentileClip(im.planes[0], 0.5, 99.5)!!
            Stretch.apply(im.planes[0], clip, StretchMode.ASINH)
        }
        fun at(x: Int, y: Int) = ColorCompose.additive(FloatArray(3) { stretched[it][y * 200 + x] }, cs)
        val a = at(100, 100)
        assertTrue(abs(a.r - 0.5609f) < 2e-3f && abs(a.g - 0.6854f) < 2e-3f && abs(a.b - 0.8282f) < 2e-3f, "$a")
        val b = at(30, 150)
        assertTrue(abs(b.r - 0.9740f) < 2e-3f && abs(b.g - 0.5865f) < 2e-3f && abs(b.b - 0.5875f) < 2e-3f, "$b")
    }

    @Test fun ignoreValueKeepsEmptyAreaOutOfTheClip() {
        val d = FloatArray(1000) { if (it < 400) 0f else (it - 400).toFloat() }   // 40% exact zeros
        val withZeros = Stretch.percentileClip(d, 1.0, 99.0)!!
        val without = Stretch.percentileClip(d, 1.0, 99.0, ignoreValue = 0f)!!
        assertEquals(0f, withZeros.lo)
        assertTrue(without.lo > 3f, "lo ${without.lo}")
    }
}
