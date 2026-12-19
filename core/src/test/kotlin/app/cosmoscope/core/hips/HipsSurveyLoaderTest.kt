package app.cosmoscope.core.hips

import app.cosmoscope.core.cache.DiskCache
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private const val PROPS = """
creator_did = ivo://CDS/P/DSS2/color
obs_title = DSS colored
hips_order = 9
hips_frame = equatorial
hips_tile_format = jpeg
"""

private class FakeFetcher(val responses: Map<String, FetchResult>) : HttpFetcher {
    val requested = mutableListOf<String>()
    override suspend fun get(url: String): FetchResult {
        requested += url
        return responses[url] ?: FetchResult.NotFound
    }
}

/** Runs a suspend block that never really suspends (the fake fetcher answers immediately). */
private fun <T> runNow(block: suspend () -> T): T {
    var result: Result<T>? = null
    block.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
    return result!!.getOrThrow()
}

class HipsSurveyLoaderTest {
    private fun cache() = DiskCache(createTempDirectory("cosmos-loader").toFile(), 1_000_000)

    @Test fun fallsBackToMirrorWhenPrimaryAnswers404() {
        val f = FakeFetcher(mapOf("https://mirror.example/dss/properties" to FetchResult.Ok(PROPS.toByteArray())))
        val loaded = runNow { HipsSurveyLoader(f, cache()).load(listOf("https://primary.example/dss/", "https://mirror.example/dss")) }
        assertEquals("https://mirror.example/dss", loaded.survey.baseUrl)   // tiles will be fetched from the mirror
        assertEquals(listOf("https://primary.example/dss/properties", "https://mirror.example/dss/properties"), f.requested)
    }

    @Test fun usesCachedPropertiesWhenEveryHostFails() {
        val c = cache()
        val ok = FakeFetcher(mapOf("https://a.example/s/properties" to FetchResult.Ok(PROPS.toByteArray())))
        runNow { HipsSurveyLoader(ok, c).load(listOf("https://a.example/s")) }
        val down = FakeFetcher(mapOf("https://a.example/s/properties" to FetchResult.Error("timeout")))
        val loaded = runNow { HipsSurveyLoader(down, c).load(listOf("https://a.example/s")) }
        assertTrue(loaded.fromCache)
    }

    @Test fun errorNamesEveryUrlTried() {
        val f = FakeFetcher(emptyMap())
        val e = assertFailsWith<HipsException> {
            runNow { HipsSurveyLoader(f, cache()).load(listOf("https://a.example/s", "https://b.example/s")) }
        }
        assertTrue(e.message!!.contains("https://a.example/s/properties") && e.message!!.contains("https://b.example/s/properties"))
    }
}
