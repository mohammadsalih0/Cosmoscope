package app.cosmoscope.core.catalog

import app.cosmoscope.core.hips.FetchResult
import app.cosmoscope.core.hips.HttpFetcher
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SesameTest {
    /** REAL response (CfA mirror, 2026-11-21), identifier list shortened. */
    private val m31 = """
# M31   #Q074839
#=Sca=Simbad (CfA, via client/server):    1     0ms (from cache)
%@ @1575544
%C.0 AGN
%J 10.68470833 +41.26875000 = 00 42 44.330  +41 16 07.50
%J.E [~ ~ ] C 2006AJ....131.1163S
%I.0 M  31
%I M 31
%I NAME Andromeda
%I NAME Andromeda Galaxy
%I NGC 224
#B 13836


#=N=NED:    1   572ms
%C G
%J 10.684793 +41.269065 = 00:42:44.350301 +41:16:8.634000
%I Messier 031
%I.0 MESSIER 031
#!Vl=VizieR (local): No table found for: M31

#====Done (2026-Nov-21,03:34:54z)====
"""

    /** SYNTHETIC: Simbad found nothing, NED did. Layout inferred from the real one. */
    private val nedOnly = """
# X
#=Sca=Simbad (CfA, via client/server):    0     5ms
#!Simbad: no match
#=N=NED:    1   300ms
%C G
%J 150.5 -20.25 = 10:02:00 -20:15:00
%I.0 SOMETHING 12

#====Done (x)====
"""

    /** SYNTHETIC: every resolver found nothing. */
    private val none = "# zzzz\n#!Vl=VizieR (local): No table found for: zzzz\n\n#====Done (x)====\n"

    @Test fun parsesRealM31() {
        val r = SesameParser.parse(m31, "M31").single()
        assertEquals("M 31", r.name)
        assertEquals(10.68470833, r.raDeg, 1e-9)
        assertEquals(41.26875, r.decDeg, 1e-9)
        assertEquals("AGN", r.type)
        assertEquals("Simbad via CDS Sesame", r.source)
    }

    @Test fun fallsThroughToLaterResolverBlock() {
        val r = SesameParser.parse(nedOnly, "x").single()
        assertEquals("NED via CDS Sesame", r.source)
        assertEquals(150.5, r.raDeg, 1e-9); assertEquals(-20.25, r.decDeg, 1e-9)
    }

    @Test fun completeAnswerWithNoCoordinatesIsEmpty() {
        assertTrue(SesameParser.parse(none, "zzzz").isEmpty())
    }

    @Test fun missingEndMarkerOrHtmlIsAFormatError() {
        assertFailsWith<SesameFormatException> { SesameParser.parse(m31.replace("#====Done", "#"), "M31") }
        assertFailsWith<SesameFormatException> { SesameParser.parse("<html><body>503</body></html>", "M31") }
    }

    // ---- resolver: fake HTTP, never suspends, so a tiny runner is enough ----
    private fun <T> run(block: suspend () -> T): T {
        var out: Result<T>? = null
        block.startCoroutine(Continuation(EmptyCoroutineContext) { out = it })
        return out!!.getOrThrow()
    }

    private class Fake(val answers: List<FetchResult>) : HttpFetcher {
        val urls = mutableListOf<String>()
        override suspend fun get(url: String): FetchResult { urls += url; return answers[urls.size - 1] }
    }
    private fun ok(s: String) = FetchResult.Ok(s.toByteArray())

    @Test fun usesFirstMirrorAndEncodesTheName() {
        val f = Fake(listOf(ok(m31)))
        val out = run { SesameResolver(f, listOf("https://a.example/viz-bin/nph-sesame")).resolve("M 31") }
        assertEquals(1, out.results.size)
        assertEquals(listOf("https://a.example/viz-bin/nph-sesame/-oI/A?M%2031"), f.urls)
    }

    @Test fun skipsDeadMirrorThenAnswers() {
        val f = Fake(listOf(FetchResult.Error("timeout"), ok(m31)))
        val out = run { SesameResolver(f, listOf("https://a/x", "https://b/x")).resolve("M31") }
        assertEquals(1, out.results.size); assertTrue(!out.inconclusive); assertEquals(2, f.urls.size)
    }

    @Test fun genuineNoMatchIsNotInconclusiveEvenAfterAFailure() {
        val f = Fake(listOf(FetchResult.Error("timeout"), ok(none)))
        val out = run { SesameResolver(f, listOf("https://a/x", "https://b/x")).resolve("zzzz") }
        assertTrue(out.results.isEmpty()); assertTrue(!out.inconclusive)
    }

    @Test fun allMirrorsDownIsInconclusive() {
        val f = Fake(listOf(FetchResult.Error("timeout"), ok("<html>"), ))
        val out = run { SesameResolver(f, listOf("https://a/x", "https://b/x")).resolve("M31") }
        assertTrue(out.inconclusive); assertEquals(listOf("a", "b"), out.failures.map { it.first })
    }
}
