package app.cosmoscope.core.catalog

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CatalogTest {
    private fun e(id: String, name: String, aliases: List<String>, mag: Double? = null) =
        CatalogEntry(id, name, aliases, "Galaxy", 1.0, 2.0, mag, null, "test")

    private val m31 = e("NGC0224", "Andromeda Galaxy", listOf("M31", "NGC 224", "NGC0224"), 3.4)
    private val m32 = e("NGC0221", "M32", listOf("NGC 221"), 8.1)
    private val m42 = e("NGC1976", "Orion Nebula", listOf("M42", "NGC 1976"), 4.0)
    private val index = CatalogIndex(listOf(m31, m32, m42))

    @Test fun normalizesDesignations() {
        assertEquals("m31", NameNormalizer.normalize("M 31"))
        assertEquals("m31", NameNormalizer.normalize("m031"))
        assertEquals("m31", NameNormalizer.normalize("Messier 31"))
        assertEquals("ngc224", NameNormalizer.normalize("NGC 0224"))
        assertEquals("ngc224", NameNormalizer.normalize("ngc-224"))
        assertEquals("ngc224a", NameNormalizer.normalize("NGC 224A"))
        assertEquals("andromedagalaxy", NameNormalizer.normalize("Andromeda  Galaxy"))
    }

    @Test fun exactMatchByAnyAlias() {
        assertEquals(listOf("NGC0224"), index.search("m31").map { it.id })
        assertEquals(listOf("NGC0224"), index.search("NGC 224").map { it.id })
        assertEquals(listOf("NGC0224"), index.search("andromeda galaxy").map { it.id })
    }

    @Test fun prefixAndSubstring() {
        assertEquals("NGC1976", index.search("orion").first().id)
        assertEquals("NGC1976", index.search("nebula").first().id)
    }

    @Test fun prefixResultsRankedBrighterFirst() {
        assertEquals(listOf("NGC0224", "NGC0221"), index.search("m3").map { it.id }) // 3.4 before 8.1
    }

    @Test fun noDuplicatesAndLimit() {
        assertEquals(1, index.search("ngc224").count { it.id == "NGC0224" })
        assertEquals(1, index.search("n", 1).size)
    }

    @Test fun emptyAndJunkQueries() {
        assertTrue(index.search("").isEmpty())
        assertTrue(index.search("   ").isEmpty())
        assertTrue(index.search("zzzz").isEmpty())
    }

    @Test fun chainFallsThroughFailuresAndFlagsInconclusive() {
        val boom = object : NameResolver {
            override val id = "online"
            override fun resolve(query: String): List<ResolvedObject> = error("timeout")
        }
        val chain = ChainResolver(listOf(BundledResolver(index), boom))
        assertEquals(1, chain.resolve("m42").results.size)
        val miss = chain.resolve("zzzz")
        assertTrue(miss.inconclusive)
        assertEquals("online", miss.failures.single().first)
    }
}
