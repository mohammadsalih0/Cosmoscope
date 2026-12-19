package app.cosmoscope.core.sensor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GazeAndCompassTest {
    @Test fun dwellFiresOnceAfterTime() {
        val g = GazeDwell(1000)
        assertNull(g.update("a", 0)); assertNull(g.update("a", 500))
        assertEquals(0.5f, g.progress, 1e-6f)
        assertEquals("a", g.update("a", 1000))
        assertNull(g.update("a", 1500))                  // no repeat while still looking
    }
    @Test fun lookingAwayRestarts() {
        val g = GazeDwell(1000)
        g.update("a", 0); g.update("a", 900)
        assertNull(g.update("b", 950)); assertNull(g.update("b", 1900))
        assertEquals("b", g.update("b", 1950))
        assertNull(g.update(null, 2000)); assertEquals(0f, g.progress)
        assertNull(g.update("b", 2100))                  // fresh start after leaving
        assertEquals("b", g.update("b", 3100))
    }
    @Test fun compassHints() {
        assertFalse(CompassHint.needsCalibration(null)); assertTrue(CompassHint.needsCalibration(0))
        assertTrue(CompassHint.needsCalibration(1)); assertFalse(CompassHint.needsCalibration(2))
        assertTrue(CompassHint.line(1).contains("figure 8")); assertTrue(CompassHint.line(0).contains("figure 8"))
        assertFalse(CompassHint.line(3).contains("figure 8")); assertFalse(CompassHint.line(null).contains("figure 8"))
    }
}
