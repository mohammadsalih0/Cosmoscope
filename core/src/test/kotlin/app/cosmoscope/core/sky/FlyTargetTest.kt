package app.cosmoscope.core.sky

import kotlin.test.Test
import kotlin.test.assertEquals

class FlyTargetTest {
    @Test fun unknownSizeUsesDefault() {
        assertEquals(FlyTarget.DEFAULT_FOV_DEG, FlyTarget.fovForSizeArcmin(null))
        assertEquals(FlyTarget.DEFAULT_FOV_DEG, FlyTarget.fovForSizeArcmin(0.0))
    }
    @Test fun scalesAndClamps() {
        assertEquals(7.4, FlyTarget.fovForSizeArcmin(177.83), 0.05) // M31-sized
        assertEquals(0.25, FlyTarget.fovForSizeArcmin(0.3), 1e-9)   // tiny -> floor
        assertEquals(30.0, FlyTarget.fovForSizeArcmin(2000.0), 1e-9) // huge -> cap
    }
}
