package app.cosmoscope.core.perf

import kotlin.test.Test
import kotlin.test.assertEquals

class FrameStatsTest {
    @Test fun averageWorstAndSlowShare() {
        val s = FrameStats(capacity = 4)
        listOf(10.0, 10.0, 30.0, 10.0).forEach(s::add)
        assertEquals(15.0, s.averageMs, 1e-9)
        assertEquals(30.0, s.worstMs)
        assertEquals(0.25, s.slowShare())
        assertEquals(1000.0 / 15.0, s.fps, 1e-9)
    }
    @Test fun ringKeepsTheLatestAndIdleGapsAreIgnored() {
        val s = FrameStats(capacity = 2)
        listOf(100.0, 10.0, 20.0, 5000.0, 0.0, -1.0).forEach(s::add)
        assertEquals(2, s.samples)
        assertEquals(15.0, s.averageMs, 1e-9)
    }
    @Test fun emptyIsZero() { assertEquals(0.0, FrameStats().averageMs); assertEquals(0.0, FrameStats().fps) }
}
