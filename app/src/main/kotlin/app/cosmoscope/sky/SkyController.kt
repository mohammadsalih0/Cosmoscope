package app.cosmoscope.sky

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.cosmoscope.core.cache.DiskCache
import app.cosmoscope.core.hips.HipsSurvey
import app.cosmoscope.core.hips.HipsSurveyLoader
import app.cosmoscope.core.hips.TilePlan
import app.cosmoscope.data.AndroidHttpFetcher
import app.cosmoscope.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface SurveyState {
    data object Loading : SurveyState
    data class Ready(val survey: HipsSurvey, val usingCachedProperties: Boolean) : SurveyState
    data class Failed(val message: String) : SurveyState
}

/**
 * Owns the active survey, its tile loader and caches. Lives as long as the composition
 * (TODO Phase 7: move into a ViewModel so it survives configuration changes).
 */
class SkyController(context: Context, private val scope: CoroutineScope) {
    private val fetcher = AndroidHttpFetcher()
    private val disk = DiskCache(File(context.cacheDir, "hips"), SettingsStore(context.applicationContext).cacheMb * 1024L * 1024L)
    val packs = OfflinePacks(context.applicationContext, fetcher)
    private val surveyLoader = HipsSurveyLoader(fetcher, disk)
    private var loadJob: Job? = null
    private var loader: TileLoader? = null

    /** Each survey gets its own memory cache so a late tile from the old survey can't leak in. */
    var memory: TileMemoryCache = TileMemoryCache()
        private set
    var state: SurveyState by mutableStateOf(SurveyState.Loading)
        private set
    var current: CuratedSurvey by mutableStateOf(CuratedSurveys.default)
        private set
    /** Read this inside a draw block to redraw when new tiles arrive. */
    var tileVersion: Int by mutableIntStateOf(0)
        private set
    var networkTrouble: Boolean by mutableStateOf(false)
        private set
    /** Whole-sky preview (order-3 tiles), or null when the survey has none / not loaded yet. */
    var allsky: AllskyStore? by mutableStateOf(null)
        private set

    fun select(entry: CuratedSurvey) {
        loadJob?.cancel()
        loader?.close()
        loader = null
        memory = TileMemoryCache()
        current = entry
        state = SurveyState.Loading
        networkTrouble = false
        allsky = null
        loadJob = scope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) { surveyLoader.load(entry.baseUrls) }
                val newLoader = TileLoader(
                    scope = scope, survey = loaded.survey, fetcher = fetcher, disk = disk, packs = packs.store,
                    memory = memory,
                    onChanged = { tileVersion++ },
                    onNetworkTrouble = { networkTrouble = it },
                )
                loader = newLoader
                state = SurveyState.Ready(loaded.survey, loaded.fromCache)
                // Whole-sky preview: one small file instead of hundreds of tiles when zoomed far out.
                val preview = try {
                    newLoader.loadAllsky()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null // a missing/broken preview must never fail an otherwise working survey
                }
                if (loader === newLoader) allsky = preview
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state = SurveyState.Failed(app.cosmoscope.errors.Friendly.raw(e))
            }
        }
    }

    /**
     * Asks the loader for the tiles a plan needs. When zoomed so far out that a 64 px Allsky tile is
     * at most ~3x magnified, the preview alone is enough and no individual tiles are fetched.
     * Without a preview the request is capped (nearest to the centre first) so a whole-sky view
     * cannot queue hundreds of downloads.
     */
    fun request(plan: TilePlan) {
        val l = loader ?: return
        val preview = allsky
        val finest = plan.levels.last()
        val previewIsEnough = preview != null &&
            finest.order <= app.cosmoscope.core.hips.AllskyLayout.ORDER &&
            plan.order3TilePx <= ALLSKY_MAX_MAGNIFICATION * preview.tileSize
        l.request(if (previewIsEnough) emptyList() else plan.requestsWithin(MAX_TILE_REQUESTS))
    }

    private companion object {
        const val ALLSKY_MAX_MAGNIFICATION = 3.0
        const val MAX_TILE_REQUESTS = 80
    }
    fun retry() = select(current)

    /** Saves the current view for offline use. Returns null when saved, else a short reason. */
    suspend fun savePack(camera: app.cosmoscope.core.sky.SkyCamera, widthPx: Double, heightPx: Double, onProgress: (Int, Int) -> Unit): app.cosmoscope.errors.FriendlyError? {
        val survey = (state as? SurveyState.Ready)?.survey ?: return app.cosmoscope.errors.FriendlyError("The sky is not loaded yet.")
        if (widthPx <= 0 || heightPx <= 0) return app.cosmoscope.errors.FriendlyError("No view to save.")
        val tiles = withContext(Dispatchers.Default) { app.cosmoscope.core.packs.PackPlanner.plan(camera, survey, widthPx, heightPx) }
        val name = "%s · RA %.1f Dec %.1f · %.0f°".format(survey.title, camera.raDeg, camera.decDeg, camera.fovDeg)
        return packs.save(survey, tiles, name, onProgress)
    }

    /** Applies a new size limit to the saved tiles at once. */
    fun setCacheLimitMb(mb: Int) = disk.resize(mb * 1024L * 1024L)

    /** Saved tiles currently on disk, in whole megabytes (rounded up so a few files never read as 0). */
    fun cacheUsedMb(): Int = ((disk.sizeBytes() + 1024L * 1024L - 1) / (1024L * 1024L)).toInt()

    /** Deletes all saved tiles. What is on screen stays until the view moves. */
    fun clearCache() = disk.clear()
}
