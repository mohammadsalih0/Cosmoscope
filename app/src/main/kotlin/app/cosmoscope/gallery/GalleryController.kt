package app.cosmoscope.gallery

import android.content.Context
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.cosmoscope.core.gallery.DeepZoomSupport
import app.cosmoscope.core.gallery.EsaClient
import app.cosmoscope.core.gallery.GalleryItem
import app.cosmoscope.core.gallery.GallerySource
import app.cosmoscope.core.gallery.ImageSkyMapper
import app.cosmoscope.core.gallery.NasaAsset
import app.cosmoscope.core.gallery.NasaLibraryClient
import app.cosmoscope.core.gallery.NasaResult
import app.cosmoscope.core.gallery.NasaSearchPage
import app.cosmoscope.data.AndroidHttpFetcher
import app.cosmoscope.sky.SkyImageOverlay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface GalleryState {
    data object Idle : GalleryState
    data class Searching(val query: String) : GalleryState
    data class Results(val query: String, val page: NasaSearchPage) : GalleryState
    /** Anything that is not a valid answer from NASA. Never shown as "no results". */
    data class Failed(val message: String) : GalleryState
}

sealed interface AssetState {
    data object Loading : AssetState
    data class Ready(val asset: NasaAsset) : AssetState
    data class Failed(val message: String) : AssetState
}

/** State of the full-resolution viewer for one record. */
sealed interface ZoomState {
    data class Downloading(val done: Long, val total: Long) : ZoomState
    data class Ready(val file: File) : ZoomState
    data class TooLarge(val bytes: Long) : ZoomState
    data class Failed(val message: String) : ZoomState
}

/**
 * Searches NASA's image library only when the person asks (search key, tapping a suggestion, or Retry),
 * because that sends their text to images-api.nasa.gov. State lives here so closing the panel keeps results.
 */
class GalleryController(context: Context, private val scope: CoroutineScope) {
    private val fetcher = AndroidHttpFetcher()
    private val client = NasaLibraryClient(fetcher)
    private val esa = EsaClient(fetcher)
    private val eso = app.cosmoscope.core.gallery.DjangoplicityClient(fetcher, GallerySource.ESO)
    private val noirlab = app.cosmoscope.core.gallery.DjangoplicityClient(fetcher, GallerySource.NOIRLAB)
    private var lastAction: (() -> Unit)? = null
    private val savedImages = SavedImages(context.applicationContext)
    val images = GalleryImages(fetcher, savedImages)
    /** Changes whenever a picture is saved or removed, so the screen re-reads [isSavedOffline]. */
    var savedTick: Int by mutableStateOf(0)
        private set
    private val originals = OriginalStore(File(context.cacheDir, "gallery-orig"))

    val query = TextFieldState()
    /** Where the search box searches: NASA's library, or the ESO / NOIRLab public image pages. */
    var searchSource: GallerySource by mutableStateOf(GallerySource.NASA)
        private set
    fun chooseSource(source: GallerySource) {
        if (source == searchSource) return
        searchSource = source
        searchJob?.cancel()
        state = GalleryState.Idle
    }
    var state: GalleryState by mutableStateOf(GalleryState.Idle)
        private set
    var selected: GalleryItem? by mutableStateOf(null)
        private set
    var asset: AssetState? by mutableStateOf(null)
        private set

    /** The record open in the full-screen viewer, if any. */
    var viewing: GalleryItem? by mutableStateOf(null)
        private set
    var zoom: ZoomState? by mutableStateOf(null)
        private set
    /** An already-loaded medium image shown under the full-resolution tiles. */
    var zoomBaseUrl: String? by mutableStateOf(null)
        private set

    /** A picture currently drawn on the sky, if any (drawn by SkyScreen). */
    var skyImage: SkyImageOverlay? by mutableStateOf(null)
        private set
    /** A second picture drawn on the right of a movable divider, to compare with [skyImage]. Null when not comparing. */
    var compareImage: SkyImageOverlay? by mutableStateOf(null)
        private set
    /** Where the divider sits, as a fraction of the screen width (the first picture is on its left). */
    var compareSplit: Float by mutableFloatStateOf(0.5f)
    /** Progress or problem text for "Show on the sky"; null when idle. */
    var skyStatus: String? by mutableStateOf(null)
        private set
    /** Note while the full ESA/Webb record loads or if it could not load. */
    var detailNote: app.cosmoscope.errors.FriendlyError? by mutableStateOf(null)
        private set
    var detailFailed: Boolean by mutableStateOf(false)
        private set

    private var skyJob: Job? = null
    private var detailJob: Job? = null
    private var zoomJob: Job? = null
    private var searchJob: Job? = null
    private var assetJob: Job? = null

    fun search() {
        val q = query.text.toString().trim()
        if (q.isEmpty()) return
        lastAction = { search() }
        searchJob?.cancel()
        state = GalleryState.Searching(q)
        if (searchSource != GallerySource.NASA) {
            val client = if (searchSource == GallerySource.ESO) eso else noirlab
            searchJob = scope.launch {
                state = when (val r = client.search(q)) {
                    is NasaResult.Ok -> { val items = r.value.distinctBy { it.nasaId }; GalleryState.Results(q, NasaSearchPage(items, items.size, 0)) }
                    is NasaResult.Failure -> GalleryState.Failed(r.message)
                }
            }
            return
        }
        searchJob = scope.launch {
            state = when (val r = client.search(q)) {
                is NasaResult.Ok -> GalleryState.Results(q, r.value.copy(items = r.value.items.distinctBy { it.nasaId }))
                is NasaResult.Failure -> GalleryState.Failed(r.message)
            }
        }
    }

    fun searchFor(text: String) {
        query.setTextAndPlaceCursorAtEnd(text)
        search()
    }

    /** Repeats whatever was last requested (NASA search, Webb list or Hubble record). */
    fun retry() {
        lastAction?.invoke() ?: search()
    }

    /** ESA/Webb Picture of the Month list (20 recent pictures). Runs only when tapped. */
    fun browseWebb() = showEsa("Webb Picture of the Month") { esa.webbPictureOfTheMonth() }

    /** One ESA/Hubble record by id, e.g. "heic2007a". Runs only when tapped. */
    fun showHubble(id: String) = showEsa("ESA/Hubble $id") {
        when (val r = esa.hubbleImage(id)) {
            is NasaResult.Ok -> NasaResult.Ok(listOf(r.value))
            is NasaResult.Failure -> r
        }
    }

    private fun showEsa(label: String, load: suspend () -> NasaResult<List<GalleryItem>>) {
        lastAction = { showEsa(label, load) }
        searchJob?.cancel()
        state = GalleryState.Searching(label)
        searchJob = scope.launch {
            state = when (val r = load()) {
                is NasaResult.Ok -> {
                    val items = r.value.distinctBy { it.nasaId }
                    GalleryState.Results(label, NasaSearchPage(items, items.size, 0))
                }
                is NasaResult.Failure -> GalleryState.Failed(r.message)
            }
        }
    }

    fun open(item: GalleryItem) {
        selected = item
        assetJob?.cancel()
        detailJob?.cancel()
        detailNote = null
        detailFailed = false
        skyStatus = null
        if (item.source == GallerySource.ESO || item.source == GallerySource.NOIRLAB) {
            asset = null                                                   // list pages carry no credit: read the image page
            loadPageDetails(item)
            return
        }
        if (item.source != GallerySource.NASA) {                          // ESA records carry their own image links
            asset = null
            // Webb list entries have no credit, licence or position: fetch the full record for this image.
            if (item.source == GallerySource.ESA_WEBB && item.licence == null) loadWebbDetails(item)
            return
        }
        asset = AssetState.Loading
        assetJob = scope.launch {
            asset = when (val r = client.asset(item.nasaId)) {
                is NasaResult.Ok -> AssetState.Ready(r.value)
                is NasaResult.Failure -> AssetState.Failed(r.message)
            }
        }
    }

    /** Downloads the original (only because the person tapped Zoom) and opens the viewer. */
    fun openZoom(item: GalleryItem, originalUrl: String, baseUrl: String?) {
        val ext = DeepZoomSupport.extension(originalUrl)
        viewing = item
        zoomBaseUrl = baseUrl
        if (ext == null) {
            zoom = ZoomState.Failed("This original is not in a format the viewer can open.")
            return
        }
        zoom = ZoomState.Downloading(0, -1)
        zoomJob?.cancel()
        zoomJob = scope.launch {
            zoom = when (val r = originals.obtain(originalUrl, OriginalStore.fileName(item.nasaId, ext)) { done, total ->
                zoom = ZoomState.Downloading(done, total)
            }) {
                is DownloadResult.Ok -> ZoomState.Ready(r.file)
                is DownloadResult.TooLarge -> ZoomState.TooLarge(r.bytes)
                is DownloadResult.Failed -> ZoomState.Failed(r.message)
            }
        }
    }

    fun closeZoom() {
        zoomJob?.cancel()
        viewing = null
        zoom = null
        zoomBaseUrl = null
    }

    private fun loadPageDetails(item: GalleryItem) {
        detailNote = app.cosmoscope.errors.FriendlyError("Loading credit from the image page…")
        val client = if (item.source == GallerySource.ESO) eso else noirlab
        detailJob = scope.launch {
            when (val r = client.image(item.nasaId)) {
                is NasaResult.Ok -> { if (selected?.nasaId == item.nasaId) selected = r.value; detailNote = null }
                is NasaResult.Failure -> { detailNote = app.cosmoscope.errors.Friendly.explain(r.message, "Couldn't load the image page, so the credit is missing."); detailFailed = true }
            }
        }
    }

    private fun loadWebbDetails(item: GalleryItem) {
        detailNote = app.cosmoscope.errors.FriendlyError("Loading credit and position from ESA…")
        detailJob = scope.launch {
            when (val r = esa.webbImage(item.nasaId)) {
                is NasaResult.Ok -> {
                    if (selected?.nasaId == item.nasaId) selected = r.value
                    detailNote = null
                }
                is NasaResult.Failure -> {
                    detailNote = app.cosmoscope.errors.Friendly.explain(r.message, "Couldn't load the full ESA record, so credit and position are missing.")
                    detailFailed = true
                }
            }
        }
    }

    /**
     * Loads the picture and, if its position data and shape allow, shows it on the sky. [onReady] is
     * called with the mapper so the screen can fly there. Runs only when the person taps.
     */
    fun showOnSky(item: GalleryItem, onReady: (ImageSkyMapper) -> Unit) {
        val placement = item.placement
        val url = item.fullImageUrl
        if (placement == null || url == null) { skyStatus = "This picture has no sky position."; return }
        skyJob?.cancel()
        skyStatus = "Loading the picture for the sky…"
        skyJob = scope.launch {
            val bitmap = images.load(url, 2048)
            if (bitmap == null) { skyStatus = "Couldn't load the picture."; return@launch }
            val mapper = ImageSkyMapper.create(placement, bitmap.width, bitmap.height)
            if (mapper == null) { skyStatus = "This picture's shape doesn't match its position data, so it can't be placed."; return@launch }
            compareImage = null
            skyImage = SkyImageOverlay(item.title, bitmap.asAndroidBitmap(), mapper, item.creditText?.takeIf { it.isNotBlank() })
            skyStatus = null
            onReady(mapper)
        }
    }

    /**
     * Loads [item] as the second picture of a comparison with the one already on the sky. Both must be able to cover
     * the same part of the sky, otherwise nothing is added and the reason is shown. Runs only when the person taps.
     */
    fun compareWithSkyImage(item: GalleryItem) {
        val first = skyImage
        val placement = item.placement
        val url = item.fullImageUrl
        if (first == null) { skyStatus = "Show a picture on the sky first, then pick the one to compare."; return }
        if (placement == null || url == null) { skyStatus = "This picture has no sky position."; return }
        skyJob?.cancel()
        skyStatus = "Loading the picture to compare…"
        skyJob = scope.launch {
            val bitmap = images.load(url, 2048)
            if (bitmap == null) { skyStatus = "Couldn't load the picture."; return@launch }
            val mapper = ImageSkyMapper.create(placement, bitmap.width, bitmap.height)
            if (mapper == null) { skyStatus = "This picture's shape doesn't match its position data, so it can't be placed."; return@launch }
            if (!first.mapper.mayOverlap(mapper)) { skyStatus = "These two pictures show different parts of the sky, so there is nothing to compare."; return@launch }
            compareImage = SkyImageOverlay(item.title, bitmap.asAndroidBitmap(), mapper, item.creditText?.takeIf { it.isNotBlank() })
            compareSplit = 0.5f
            skyStatus = null
        }
    }

    fun isSavedOffline(item: GalleryItem): Boolean { savedTick; return item.fullImageUrl?.let { savedImages.has(it) } == true }

    /** Downloads the picture shown for [item] and keeps it for offline use. Runs only when the person taps. */
    fun saveOffline(item: GalleryItem) {
        val url = item.fullImageUrl ?: run { skyStatus = "This picture has no image address to save."; return }
        skyStatus = "Saving the picture for offline use…"
        scope.launch {
            val bytes = withContext(kotlinx.coroutines.Dispatchers.IO) {
                (fetcher.get(url) as? app.cosmoscope.core.hips.FetchResult.Ok)?.bytes
            }
            skyStatus = when {
                bytes == null -> "Couldn't download the picture."
                !withContext(kotlinx.coroutines.Dispatchers.IO) { savedImages.save(url, item.title, item.creditText?.takeIf { it.isNotBlank() }, bytes) } -> "Couldn't save the picture on this phone."
                else -> { savedTick++; null }
            }
        }
    }

    fun removeOffline(item: GalleryItem) { item.fullImageUrl?.let { savedImages.delete(it); savedTick++ } }

    fun stopComparing() { compareImage = null }

    fun hideSkyImage() {
        skyJob?.cancel()
        compareImage = null
        skyImage = null
        skyStatus = null
    }

    fun close() {
        detailJob?.cancel()
        detailNote = null
        detailFailed = false
        skyStatus = null
        assetJob?.cancel()
        selected = null
        asset = null
    }
}
