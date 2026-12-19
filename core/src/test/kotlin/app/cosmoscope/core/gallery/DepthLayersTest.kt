package app.cosmoscope.core.gallery

import kotlin.test.Test
import kotlin.test.assertEquals

class DepthLayersTest {
    @Test fun bandAlphaRamp() {
        assertEquals(0f, DepthLayers.bandAlpha(0.1f, 0.5f, 0.75f))
        assertEquals(1f, DepthLayers.bandAlpha(0.9f, 0.5f, 0.75f))
        assertEquals(0.5f, DepthLayers.bandAlpha(0.625f, 0.5f, 0.75f), 1e-6f)     // smoothstep(0.5) = 0.5
    }
    @Test fun brightnessWeights() {
        assertEquals(1f, DepthLayers.brightness(255, 255, 255), 1e-6f)
        assertEquals(0f, DepthLayers.brightness(0, 0, 0))
        assertEquals(0.299f, DepthLayers.brightness(255, 0, 0), 1e-6f)
    }
    @Test fun shiftsAreOppositePerEye() {
        assertEquals(0f, DepthLayers.shiftPx(0, 0, 5f))
        assertEquals(10f, DepthLayers.shiftPx(2, 0, 5f))
        assertEquals(-10f, DepthLayers.shiftPx(2, 1, 5f))
    }
}
