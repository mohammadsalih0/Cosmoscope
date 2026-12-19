package app.cosmoscope.desktop

import java.awt.geom.Point2D
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TriangleMathTest {
    @Test fun mapsTheThreeCornersExactly() {
        val t = triangleTransform(0.0, 0.0, 512.0, 0.0, 0.0, 512.0, 100.0, 50.0, 300.0, 80.0, 90.0, 260.0)!!
        fun map(x: Double, y: Double) = t.transform(Point2D.Double(x, y), null)
        assertEquals(100.0, map(0.0, 0.0).x, 1e-9); assertEquals(50.0, map(0.0, 0.0).y, 1e-9)
        assertEquals(300.0, map(512.0, 0.0).x, 1e-9); assertEquals(80.0, map(512.0, 0.0).y, 1e-9)
        assertEquals(90.0, map(0.0, 512.0).x, 1e-9); assertEquals(260.0, map(0.0, 512.0).y, 1e-9)
    }
    @Test fun degenerateIsNull() { assertNull(triangleTransform(0.0, 0.0, 1.0, 1.0, 2.0, 2.0, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0)) }
}
