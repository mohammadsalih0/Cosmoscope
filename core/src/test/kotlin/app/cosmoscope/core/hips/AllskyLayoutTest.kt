package app.cosmoscope.core.hips

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AllskyLayoutTest {
    @Test fun order3GridIs27By29() {
        assertEquals(27, AllskyLayout.columns())
        assertEquals(29, AllskyLayout.rows())
    }

    @Test fun cellsRunLeftToRightThenDown() {
        assertEquals(0 to 0, AllskyLayout.cellOf(0))
        assertEquals(26 to 0, AllskyLayout.cellOf(26))
        assertEquals(0 to 1, AllskyLayout.cellOf(27))
        assertEquals(11 to 28, AllskyLayout.cellOf(767))
    }

    @Test fun tileSizeFollowsImageWidth() {
        assertEquals(64, AllskyLayout.tileSize(27 * 64, 29 * 64))
        assertEquals(32, AllskyLayout.tileSize(27 * 32, 29 * 32))
        assertNull(AllskyLayout.tileSize(1700, 1856))       // width not a multiple of 27
        assertNull(AllskyLayout.tileSize(27 * 64, 1000))    // too few rows
    }
}
