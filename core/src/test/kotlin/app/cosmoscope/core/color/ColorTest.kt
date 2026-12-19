package app.cosmoscope.core.color

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ColorTest {
    private fun near(a: Float, b: Float, eps: Float = 1e-4f) = assertTrue(abs(a - b) <= eps, "$a vs $b")

    @Test fun percentileClipIgnoresNanAndOutliers() {
        val d = FloatArray(1001) { it.toFloat() }
        d[5] = Float.NaN; d[6] = Float.POSITIVE_INFINITY
        val c = Stretch.percentileClip(d, 1.0, 99.0)!!
        assertTrue(c.lo in 8f..12f, "lo ${c.lo}")
        assertTrue(c.hi in 985f..995f, "hi ${c.hi}")
    }
    @Test fun percentileClipNullWhenFlatOrEmpty() {
        assertNull(Stretch.percentileClip(FloatArray(10) { 3f }))
        assertNull(Stretch.percentileClip(floatArrayOf(Float.NaN, 1f)))
    }
    @Test fun stretchEndpointsAndMonotone() {
        val c = ClipRange(0f, 100f)
        for (m in StretchMode.values()) {
            near(Stretch.apply(0f, c, m), 0f); near(Stretch.apply(100f, c, m), 1f)
            near(Stretch.apply(-50f, c, m), 0f); near(Stretch.apply(500f, c, m), 1f)
            var prev = -1f
            for (i in 0..100) { val v = Stretch.apply(i.toFloat(), c, m); assertTrue(v >= prev); prev = v }
        }
    }
    @Test fun stretchKnownValues() {
        val c = ClipRange(0f, 1f)
        near(Stretch.apply(0.25f, c, StretchMode.SQRT), 0.5f)
        near(Stretch.apply(0.5f, c, StretchMode.LINEAR), 0.5f)
        near(Stretch.apply(0.5f, c, StretchMode.LOG), 0.8998f, 1e-3f)     // ln(501)/ln(1001), checked in Python
        near(Stretch.apply(0.5f, c, StretchMode.ASINH), 0.7713f, 1e-3f)   // asinh(5)/asinh(10), checked in Python
        near(Stretch.apply(Float.NaN, c, StretchMode.LOG), 0f)
    }
    @Test fun chromaticOrderByRankNotInputOrder() {
        val cs = ColorCompose.chromaticColors(listOf(2000.0, 450.0, 900.0))   // red, blue, green
        assertEquals(Rgb(1f, 0f, 0f), cs[0]); assertEquals(Rgb(0f, 0f, 1f), cs[1]); assertEquals(Rgb(0f, 1f, 0f), cs[2])
    }
    @Test fun twoChannelsAreBlueAndRed() {
        assertEquals(listOf(Rgb(0f, 0f, 1f), Rgb(1f, 0f, 0f)), ColorCompose.chromaticColors(listOf(500.0, 700.0)))
    }
    @Test fun fourChannelsSpreadBlueToRed() {
        val cs = ColorCompose.chromaticColors(listOf(1.0, 2.0, 3.0, 4.0))
        assertEquals(Rgb(0f, 0f, 1f), cs[0]); assertEquals(Rgb(1f, 0f, 0f), cs[3])
        near(cs[1].g, 1f)   // hue 160: green-cyan, green at full
    }
    @Test fun additiveKeepsHueWhenOverrange() {
        val o = ColorCompose.additive(floatArrayOf(1f, 1f), listOf(Rgb(1f, 0f, 0f), Rgb(1f, 1f, 0f)))
        near(o.r, 1f); near(o.g, 0.5f); near(o.b, 0f)
    }
    @Test fun luptonBlackWhiteAndRatios() {
        assertEquals(Rgb(0f, 0f, 0f), ColorCompose.lupton(0f, 0f, 0f, 0.1f))
        val o = ColorCompose.lupton(0.02f, 0.01f, 0.005f, 0.1f)
        near(o.r / o.g, 2f, 1e-3f); near(o.g / o.b, 2f, 1e-3f)           // colour ratios preserved
        val bright = ColorCompose.lupton(50f, 25f, 10f, 0.1f)
        near(maxOf(bright.r, bright.g, bright.b), 1f); near(bright.r / bright.g, 2f, 1e-3f)
    }
}
