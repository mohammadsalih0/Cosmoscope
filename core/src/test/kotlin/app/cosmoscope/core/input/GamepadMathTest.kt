package app.cosmoscope.core.input

import kotlin.test.Test
import kotlin.test.assertEquals

class GamepadMathTest {
    @Test fun deadZoneRescales() {
        assertEquals(0f, GamepadMath.deadZone(0.1f)); assertEquals(0f, GamepadMath.deadZone(-0.15f))
        assertEquals(0.5f, GamepadMath.deadZone(0.575f), 1e-6f); assertEquals(-0.5f, GamepadMath.deadZone(-0.575f), 1e-6f)
        assertEquals(1f, GamepadMath.deadZone(1f), 1e-6f); assertEquals(1f, GamepadMath.deadZone(1.3f), 1e-6f)
        assertEquals(0f, GamepadMath.deadZone(Float.NaN))
    }
    @Test fun lookRatesDirections() {
        val (ra, dec) = GamepadMath.lookRates(1f, 0f, 10.0, 0.0)
        assertEquals(-8.0, ra, 1e-9); assertEquals(0.0, dec, 1e-9)                   // right -> RA down
        val (ra2, dec2) = GamepadMath.lookRates(0f, -1f, 10.0, 0.0)
        assertEquals(0.0, ra2, 1e-9); assertEquals(8.0, dec2, 1e-9)                  // up -> Dec up
    }
    @Test fun lookRatesScaleWithFovAndLatitude() {
        assertEquals(-16.0, GamepadMath.lookRates(1f, 0f, 20.0, 0.0).first, 1e-9)
        assertEquals(-16.0, GamepadMath.lookRates(1f, 0f, 10.0, 60.0).first, 1e-9)   // 8 / cos 60
        assertEquals(-8.0 * Math.pow(0.5, 1.5), GamepadMath.lookRates(0.5f, 0f, 10.0, 0.0).first, 1e-9)   // curve: 0.5^1.5
    }
    @Test fun zoomFactor() {
        assertEquals(Math.exp(1.2), GamepadMath.zoomFactor(1f, 1.0), 1e-12)
        assertEquals(1.0, GamepadMath.zoomFactor(1f, 0.5) * GamepadMath.zoomFactor(-1f, 0.5), 1e-12)
        assertEquals(1.0, GamepadMath.zoomFactor(0f, 5.0), 1e-12)
    }
    @Test fun zoomAxisCombination() {
        assertEquals(1f, GamepadMath.zoomAxis(1f, 0f, 0f)); assertEquals(-1f, GamepadMath.zoomAxis(0f, 1f, 0f))
        assertEquals(1f, GamepadMath.zoomAxis(0f, 0f, -1f), 1e-6f)                  // right stick up = in
        assertEquals(0f, GamepadMath.zoomAxis(0.5f, 0.5f, 0.05f), 1e-6f)
    }
    @Test fun rotateStickFollowsRoll() {
        val (x0, y0) = GamepadMath.rotateStick(1f, 0f, 0f)
        assertEquals(1f, x0, 1e-6f); assertEquals(0f, y0, 1e-6f)
        val (x1, y1) = GamepadMath.rotateStick(1f, 0f, 90f)            // picture turned 90 deg clockwise: right = north-up "up"
        assertEquals(0f, x1, 1e-6f); assertEquals(-1f, y1, 1e-6f)
        val (x2, y2) = GamepadMath.rotateStick(0f, -1f, 180f)
        assertEquals(0f, x2, 1e-6f); assertEquals(1f, y2, 1e-6f)
    }
}
