package app.cosmoscope.core.cache

import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiskCacheTest {
    private fun dir() = createTempDirectory("cosmos-cache").toFile().also { it.deleteOnExit() }

    @Test fun storesAndReads() {
        val c = DiskCache(dir(), 10_000)
        c.put("a/b.bin", byteArrayOf(1, 2, 3))
        assertContentEquals(byteArrayOf(1, 2, 3), c.get("a/b.bin"))
        assertNull(c.get("missing"))
    }

    @Test fun evictsLeastRecentlyUsedWhenOverCap() {
        val c = DiskCache(dir(), 100)
        c.put("old", ByteArray(40)); c.put("mid", ByteArray(40))
        c.get("old")                       // touch: "mid" is now least recently used
        c.put("new", ByteArray(40))        // 120 > 100 -> evict down to <= 90
        assertNull(c.get("mid")); assertNotNull(c.get("old")); assertNotNull(c.get("new"))
        assertTrue(c.sizeBytes() <= 100)
    }

    @Test fun survivesRestartAndRejectsTraversal() {
        val d = dir()
        DiskCache(d, 1000).put("x/y", byteArrayOf(9))
        assertContentEquals(byteArrayOf(9), DiskCache(d, 1000).get("x/y"))
        var threw = false
        try { DiskCache(d, 1000).get("../evil") } catch (e: IllegalArgumentException) { threw = true }
        assertTrue(threw)
    }

    @Test fun shrinkingTheLimitEvictsAtOnce() {
        val c = DiskCache(dir(), 1000)
        c.put("a", ByteArray(300)); c.put("b", ByteArray(300)); c.put("c", ByteArray(300))
        c.resize(400)
        assertTrue(c.sizeBytes() <= 400)
        assertNotNull(c.get("c"))          // most recent stays
        assertNull(c.get("a"))
    }

    @Test fun clearEmptiesTheCache() {
        val d = dir()
        val c = DiskCache(d, 1000)
        c.put("a/x", ByteArray(10)); c.put("b", ByteArray(10))
        c.clear()
        assertNull(c.get("a/x")); assertNull(c.get("b"))
        assertTrue(c.sizeBytes() == 0L)
        c.put("again", ByteArray(5))       // still usable
        assertNotNull(c.get("again"))
    }
}
