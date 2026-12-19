package app.cosmoscope.core.hips

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TilePlanRequestTest {
    private fun level(order: Int, n: Int) = LevelTiles(order, List(n) { TileKey(order, it.toLong()) })
    private fun plan(vararg l: LevelTiles) = TilePlan(l.last().order, l.toList(), 100.0)

    @Test fun smallPlanIsRequestedWhole_coarseFirst() {
        val p = plan(level(3, 4), level(6, 6), level(7, 10))
        val r = p.requestsWithin(80)
        assertEquals(20, r.size)
        assertEquals(3, r.first().order)
        assertEquals(7, r.last().order)
    }

    @Test fun wideViewDoesNotStarveTheFinestLevel() {
        // The old "first 80 of coarse-to-fine" would have been 80 order-3 tiles and no order-5 tile at all.
        val p = plan(level(3, 120), level(4, 120), level(5, 200))
        val r = p.requestsWithin(80)
        assertEquals(80, r.size)
        assertTrue(r.count { it.order == 5 } >= 40)
        assertTrue(r.count { it.order == 3 } <= 20)
    }

    @Test fun nearestTilesAreKeptWhenCutting() {
        val p = plan(level(3, 100), level(5, 100))
        val r = p.requestsWithin(10)
        assertEquals((0 until 5).map { TileKey(3, it.toLong()) } + (0 until 5).map { TileKey(5, it.toLong()) }, r)
    }

    @Test fun singleLevelUsesWholeBudget() {
        assertEquals(10, plan(level(4, 50)).requestsWithin(10).size)
    }
}
