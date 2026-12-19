package app.cosmoscope.core.gallery

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ZoomMathTest {
    private val tol = 1e-3f
    private fun square() = ZoomGeometry(4000, 4000, 1000f, 1000f)

    @Test fun fitCentresTheShortAxis() {
        val g = ZoomGeometry(4000, 2000, 1000f, 2000f)
        assertEquals(0.25f, g.fitScale, tol)
        val v = g.fit()
        assertEquals(0f, v.offsetX, tol)
        assertEquals(750f, v.offsetY, tol)          // (2000 - 500) / 2
    }

    @Test fun panCannotLeaveTheImage() {
        val g = square()
        val at1 = ZoomView(1f, 0f, 0f)
        assertEquals(0f, g.clamp(at1.copy(offsetX = 100f)).offsetX, tol)
        assertEquals(-3000f, g.clamp(at1.copy(offsetX = -5000f)).offsetX, tol)   // 1000 - 4000
    }

    @Test fun zoomKeepsTheFocusPointFixed() {
        val g = square()
        val before = g.fit()                          // scale 0.25, offset 0
        val after = g.zoomAround(before, 500f, 500f, 2f)
        assertEquals(0.5f, after.scale, tol)
        val imgXBefore = (500f - before.offsetX) / before.scale
        val imgXAfter = (500f - after.offsetX) / after.scale
        assertEquals(imgXBefore, imgXAfter, tol)      // 2000 either way
    }

    @Test fun scaleStaysBetweenFitAndMax() {
        val g = square()
        assertEquals(4f, g.zoomAround(g.fit(), 0f, 0f, 100f).scale, tol)
        assertEquals(g.fitScale, g.zoomAround(g.fit(), 0f, 0f, 0.01f).scale, tol)
    }

    @Test fun smallImageNeverZoomsBelowItsFitAndMaxIsAtLeastFit() {
        val g = ZoomGeometry(100, 100, 1000f, 1000f)          // fit = 10 > default max 4
        assertEquals(10f, g.fitScale, tol)
        assertEquals(10f, g.maxScale, tol)
    }

    @Test fun sampleSizeIsAPowerOfTwoNotCoarserThanTheScreen() {
        val g = square()
        assertEquals(4, g.sampleSize(0.25f))
        assertEquals(2, g.sampleSize(0.3f))
        assertEquals(1, g.sampleSize(1f))
        assertEquals(1, g.sampleSize(2f))
        assertEquals(8, g.sampleSize(0.1f))
    }

    @Test fun visibleRegionAtFitIsTheWholeImageAndWhenZoomedIsTheMiddle() {
        val g = square()
        assertEquals(ImageRegion(0, 0, 4000, 4000), g.visibleRegion(g.fit()))
        val r = g.visibleRegion(ZoomView(1f, -1500f, -1500f))
        assertEquals(ImageRegion(1500, 1500, 2500, 2500), r)
        assertEquals(1000, r.width)
    }

    @Test fun doubleTapTogglesBetweenFitAndOnePixelPerPixel() {
        val g = square()
        val zoomed = g.toggle(g.fit(), 500f, 500f)
        assertEquals(1f, zoomed.scale, tol)
        assertEquals(g.fit(), g.toggle(zoomed, 500f, 500f))
    }

    @Test fun rejectsEmptyImageOrView() {
        assertFailsWith<IllegalArgumentException> { ZoomGeometry(0, 10, 100f, 100f) }
        assertFailsWith<IllegalArgumentException> { ZoomGeometry(10, 10, 0f, 100f) }
    }

    @Test fun deepZoomOnlyForRegionDecodableFormats() {
        assertEquals("jpg", DeepZoomSupport.extension("https://images-assets.nasa.gov/image/PIA03096/PIA03096~orig.jpg"))
        assertEquals("png", DeepZoomSupport.extension("https://x.org/a~orig.PNG"))
        assertNull(DeepZoomSupport.extension("https://x.org/a~orig.tif"))
        assertNull(DeepZoomSupport.extension("https://x.org/noextension"))
        assertNull(DeepZoomSupport.extension(null))
    }
}
