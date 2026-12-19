package app.cosmoscope.core.hips

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TileRetryPolicyTest {
    private val k = TileKey(8, 1234L)

    @Test fun unknownTileMayBeRequested() = assertTrue(TileRetryPolicy().mayRequest(k, 0L))

    @Test fun failedTileWaitsThenRetries() {
        val p = TileRetryPolicy(missingRetryMs = 60_000, failedRetryMs = 10_000)
        p.markFailed(k, 1_000L)
        assertFalse(p.mayRequest(k, 5_000L))
        assertTrue(p.mayRequest(k, 11_000L))
    }

    @Test fun notFoundIsBelievedForAWhileButNotForever() {
        val p = TileRetryPolicy(missingRetryMs = 60_000, failedRetryMs = 10_000)
        p.markMissing(k, 0L)
        assertFalse(p.mayRequest(k, 59_999L))
        assertTrue(p.mayRequest(k, 60_000L))   // a wrong 404 no longer leaves a hole until restart
    }

    @Test fun loadedClearsBothKinds() {
        val p = TileRetryPolicy()
        p.markMissing(k, 0L); p.markFailed(k, 0L)
        p.markLoaded(k)
        assertTrue(p.mayRequest(k, 1L))
    }
}
