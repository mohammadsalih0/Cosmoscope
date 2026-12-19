package app.cosmoscope.core.packs

import app.cosmoscope.core.hips.HipsCredit
import app.cosmoscope.core.hips.HipsSurvey
import app.cosmoscope.core.hips.TileDiskKeys
import app.cosmoscope.core.hips.TileFormat
import app.cosmoscope.core.hips.TileKey
import app.cosmoscope.core.sky.SkyCamera
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private fun survey() = HipsSurvey(
    id = "ivo://CDS/P/DSS2/color", baseUrl = "https://example.org/hips", title = "DSS2", minOrder = 0, maxOrder = 9, tileWidth = 512,
    tileFormat = TileFormat.JPEG, skyFraction = null, initialRa = null, initialDec = null, initialFov = null,
    credit = HipsCredit("DSS2", "STScI", null, "CDS", "CC0", null, null),
)

class PacksTest {
    @Test fun diskKeysKeepTheOldNaming() {
        assertEquals("ivo___CDS_P_DSS2_color/5_1234.jpg", TileDiskKeys.tile(survey(), TileKey(5, 1234)))
        assertEquals("ivo___CDS_P_DSS2_color/Allsky_3.jpg", TileDiskKeys.allsky(survey()))
    }

    @Test fun planCoversTheCentreAndRespectsTheCap() {
        val cam = SkyCamera(raDeg = 83.8, decDeg = -5.4, fovDeg = 2.0)
        val all = PackPlanner.plan(cam, survey(), 1080.0, 2400.0, maxTiles = 100_000)
        assertTrue(all.isNotEmpty())
        val capped = PackPlanner.plan(cam, survey(), 1080.0, 2400.0, maxTiles = 20)
        assertEquals(20.coerceAtMost(all.size), capped.size)
        assertTrue(capped.zip(all).take(5).all { (a, b) -> a == b })     // same coarse-first order
        assertEquals(all.map { it.order }.toSet().min(), 3)              // starts at the render floor
    }

    @Test fun indexRoundTripAndBadLines() {
        val r = PackRecord("p1", "Orion\tarea", "ivo://x", "DSS2", "DSS2 · STScI", "CC0", 1_700_000_000_000, 120, 5_000_000)
        val back = PackIndex.parse(PackIndex.serialize(listOf(r)) + "garbage line\nbad\tfields\n")
        assertEquals(listOf(r.copy(name = "Orion area")), back)
    }
}
