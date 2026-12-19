package app.cosmoscope.core.sky

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConstellationLinesTest {
    // Two features copied from the real constellations.lines.min.geojson (Andromeda, Apus).
    private val sample = """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{"id":"And","rank":1,"name":"Andromeda"},"geometry":{"type":"MultiLineString","coordinates":[[[14.3017,23.4176],[11.8347,24.2672],[9.6389,29.3118],[9.832,30.861],[9.2202,33.7193],[-5.4658,43.2681],[-14.5197,42.326]],[[-5.4658,43.2681],[-4.8979,44.3339],[-5.609,46.4582]],[[-4.8979,44.3339],[-3.4915,46.4203]],[[30.9748,42.3297],[17.433,35.6206],[9.832,30.861],[2.0969,29.0904]],[[17.433,35.6206],[14.1884,38.4993],[12.4535,41.0789],[17.3755,47.2418],[24.4982,48.6282]]]}},{"type":"Feature","properties":{"id":"Aps","rank":3,"name":"Apus"},"geometry":{"type":"MultiLineString","coordinates":[[[-138.0345,-79.0448],[-114.9133,-78.6957],[-109.2306,-77.5174],[-111.6372,-78.8971]]]}}]}"""

    @Test fun parsesRealSample() {
        val c = ConstellationLines.parse(sample)
        assertEquals(listOf("And", "Aps"), c.map { it.id })
        assertEquals("Andromeda", c[0].name)
        assertEquals(5, c[0].polylines.size)
    }
    @Test fun longitudeBecomesRightAscension() {
        val c = ConstellationLines.parse(sample)
        val andFirst = c[0].polylines[0]
        assertEquals(14.3017, andFirst[0], 1e-9); assertEquals(23.4176, andFirst[1], 1e-9)
        val apus = c[1].polylines[0]
        assertEquals(360.0 - 138.0345, apus[0], 1e-9)          // negative longitude wraps to 221.97 deg
        assertEquals(-79.0448, apus[1], 1e-9)
        for (cn in c) for (p in cn.polylines) for (i in p.indices step 2) assertTrue(p[i] in 0.0..360.0)
    }
    @Test fun badInputGivesEmpty() {
        assertTrue(ConstellationLines.parse("not json").isEmpty())
        assertTrue(ConstellationLines.parse("{}").isEmpty())
    }
    @Test fun interpolateTakesShortWayRoundZero() {
        val pts = ArrayList<Pair<Double, Double>>()
        ConstellationLines.interpolate(358.0, 0.0, 4.0, 0.0, 2.0) { r, d -> pts += r to d }
        assertEquals(358.0, pts.first().first, 1e-9); assertEquals(4.0, pts.last().first, 1e-9)
        assertTrue(pts.size >= 4)
        for (i in 1 until pts.size) assertTrue(abs(((pts[i].first - pts[i - 1].first + 540) % 360) - 180) <= 2.0 + 1e-9)
    }
}
