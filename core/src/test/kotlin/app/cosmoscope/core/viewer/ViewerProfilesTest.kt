package app.cosmoscope.core.viewer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ViewerProfilesTest {
    @Test fun roundTrip() {
        val l = listOf(ViewerProfile("Cardboard", 1.2f, 0.03f), ViewerProfile("Plastic", 0.8f, -0.02f))
        assertEquals(l, ViewerProfiles.decode(ViewerProfiles.encode(l)))
    }
    @Test fun badLinesSkippedAndClamped() {
        val d = ViewerProfiles.decode("junk\nA\t9\t5\nB\tx\t0\n\t1\t0\nC\tNaN\t0")
        assertEquals(listOf(ViewerProfile("A", 2f, 0.1f)), d)
        assertTrue(ViewerProfiles.decode(null).isEmpty())
    }
    @Test fun upsertReplacesAndCaps() {
        var l = emptyList<ViewerProfile>()
        for (n in listOf("a", "b", "c")) l = ViewerProfiles.upsert(l, ViewerProfile(n, 1f, 0f))
        l = ViewerProfiles.upsert(l, ViewerProfile("b", 0.5f, 0f))
        assertEquals(0.5f, l.first { it.name == "b" }.lensStrength); assertEquals(3, l.size)
        l = ViewerProfiles.upsert(l, ViewerProfile("d", 1f, 0f))
        assertEquals(listOf("b", "c", "d"), l.map { it.name })
    }
}
