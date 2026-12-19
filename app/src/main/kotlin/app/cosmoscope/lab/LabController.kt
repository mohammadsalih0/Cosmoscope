package app.cosmoscope.lab

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.cosmoscope.core.color.AlignResult
import app.cosmoscope.core.color.ColorCompose
import app.cosmoscope.core.color.FitsFormatException
import app.cosmoscope.core.color.LabAlign
import app.cosmoscope.core.color.FitsReader
import app.cosmoscope.core.color.LabChannel
import app.cosmoscope.core.color.LabExport
import app.cosmoscope.core.color.LabPipeline
import app.cosmoscope.core.color.LabPreset
import app.cosmoscope.core.color.LabPresets
import app.cosmoscope.core.color.LabSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_FILE_BYTES = 120L * 1024 * 1024   // the reader holds a whole file in memory
private const val PREVIEW_SIDE = 640
private const val EXPORT_SIDE = 2048

/** A saved picture waiting to be offered to the share sheet. */
class ShareRequest(val uri: Uri, val text: String)

/**
 * Colorizer Lab state. The person picks FITS files (one per filter) on their own device; nothing is uploaded.
 * Every failure is shown as a message naming the file; nothing is guessed (no wavelength in the header = rejected).
 */
class LabController(private val resolver: ContentResolver, private val scope: CoroutineScope) {
    var channels: List<LabChannel> by mutableStateOf(emptyList())
        private set
    var settings: LabSettings by mutableStateOf(LabSettings())
        private set
    var preview: ImageBitmap? by mutableStateOf(null)
        private set
    var status: String? by mutableStateOf(null)
        private set
    /** Technical text behind [status] when it reports a problem; shown on request. */
    var statusDetails: String? by mutableStateOf(null)
        private set
    var busy: Boolean by mutableStateOf(false)
        private set
    var presetName: String? by mutableStateOf(LabPresets.all.first().name)
        private set

    var pendingShare: ShareRequest? by mutableStateOf(null)
        private set
    private var lastUris: List<Uri> = emptyList()
    /** The aligned full-size (up to 2048 px) channels from the first export, so later exports with other settings skip re-reading the files. */
    @Volatile private var exportChannels: List<LabChannel>? = null
    private var renderJob: Job? = null
    private var loadJob: Job? = null

    fun load(uris: List<Uri>) {
        if (uris.size < 2) { status = "Pick at least 2 FITS files (one per filter)."; return }
        loadJob?.cancel()
        busy = true
        status = "Reading ${uris.size} files…"; statusDetails = null
        loadJob = scope.launch {
            val result = withContext(Dispatchers.IO) { readAll(uris, PREVIEW_SIDE) }
            busy = false
            when (result) {
                is Loaded.Failed -> { status = result.message; statusDetails = result.details }
                is Loaded.Ok -> {
                    lastUris = uris
                    exportChannels = null
                    channels = result.channels
                    settings = LabPresets.all.first().settings.copy(gains = List(result.channels.size) { 1f })
                    presetName = LabPresets.all.first().name
                    status = null; statusDetails = null
                    render()
                }
            }
        }
    }

    private sealed interface Loaded {
        class Ok(val channels: List<LabChannel>) : Loaded
        class Failed(val message: String, val details: String? = null) : Loaded
    }

    private fun readAll(uris: List<Uri>, side: Int): Loaded {
        val out = ArrayList<LabChannel>()
        for (uri in uris) {
            val file = displayName(uri)
            val bytes = try {
                resolver.openInputStream(uri)?.use { input ->
                    val buf = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(chunk)
                        if (n < 0) break
                        buf.write(chunk, 0, n)
                        if (buf.size() > MAX_FILE_BYTES) return Loaded.Failed("$file is larger than 120 MB; not supported yet.")
                    }
                    buf.toByteArray()
                } ?: return Loaded.Failed("Couldn't open $file.")
            } catch (e: java.io.IOException) {
                return Loaded.Failed("Couldn't read $file. The file may have moved, or it can't be opened.", app.cosmoscope.errors.Friendly.raw(e))
            }
            val img = try { FitsReader.read(bytes) } catch (e: FitsFormatException) {
                val f = app.cosmoscope.errors.Friendly.explain(e, "$file:")
                return Loaded.Failed(f.message, f.details)
            }
            val nm = img.pivotWavelengthNm
                ?: return Loaded.Failed("$file has no PHOTPLAM wavelength in its header, so I can't order the colours. Not guessing.")
            if (img.planes.size != 1) return Loaded.Failed("$file has ${img.planes.size} image planes; the Lab needs one image per file.")
            val shrink = LabPipeline.downsampleFactor(img.width, img.height, side)
            val (data, w, h) = LabPipeline.downsample(img.planes[0], img.width, img.height, side)
            val name = img.header.string("FILTNAM1")?.takeIf { it.isNotBlank() } ?: file
            val source = listOfNotNull(img.header.string("TELESCOP"), img.header.string("INSTRUME")).joinToString(" ").ifBlank { null }
            out += LabChannel(name, nm, w, h, data, source, img.wcs?.binned(shrink))
        }
        // Files of different size or position are lined up on the first file's grid using their own sky coordinates.
        return when (val a = LabAlign.align(out)) {
            is AlignResult.Ok -> Loaded.Ok(a.channels)
            is AlignResult.Failed -> Loaded.Failed(a.message)
        }
    }

    private fun displayName(uri: Uri): String =
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (e: RuntimeException) { null } ?: "a file"

    fun update(block: (LabSettings) -> LabSettings) {
        settings = block(settings)
        presetName = null
        render()
    }

    /** Gives channel [index] a colour of the person's choosing (0xRRGGBB). Starts from the current wavelength colours. */
    fun setChannelColor(index: Int, rgb: Int) {
        val n = channels.size
        if (index !in 0 until n) return
        val current = settings.colors?.takeIf { it.size == n }
            ?: ColorCompose.chromaticColors(channels.map { it.wavelengthNm }).map(ColorCompose::toRgbInt)
        update { it.copy(colors = current.toMutableList().also { l -> l[index] = rgb }, lupton = false) }
    }

    fun useWavelengthColors() = update { it.copy(colors = null) }

    fun applyPreset(p: LabPreset) {
        settings = p.settings.copy(gains = List(channels.size) { 1f })
        presetName = p.name
        render()
    }

    /** Re-reads the files at up to 2048 px, applies the current settings, saves a PNG with the attribution strip, then offers sharing. */
    fun exportAndShare() {
        val uris = lastUris
        if (uris.size < 2 || busy) return
        val s = settings
        busy = true
        status = "Saving…"; statusDetails = null
        scope.launch {
            val outcome = withContext<Pair<app.cosmoscope.errors.FriendlyError?, ShareRequest?>>(Dispatchers.IO) {
                val cached = exportChannels
                val loaded = if (cached != null) Loaded.Ok(cached) else readAll(uris, EXPORT_SIDE)
                when (val r = loaded) {
                    is Loaded.Failed -> app.cosmoscope.errors.FriendlyError(r.message, r.details) to null
                    is Loaded.Ok -> try {
                        exportChannels = r.channels
                        val px = LabPipeline.render(r.channels, s)
                        val lines = LabExport.attributionLines(r.channels, s)
                        val name = "cosmoscope-" + System.currentTimeMillis()
                        val uri = LabExporter.save(resolver, px, r.channels[0].width, r.channels[0].height, lines, name)
                        null to ShareRequest(uri, lines.joinToString("\n"))
                    } catch (e: java.io.IOException) {
                        app.cosmoscope.errors.Friendly.explain(e, "Couldn't save the picture.") to null
                    } catch (e: OutOfMemoryError) {
                        exportChannels = null
                        app.cosmoscope.errors.FriendlyError("There isn't enough memory to export this image. Close other apps and try again.") to null
                    }
                }
            }
            busy = false
            status = outcome.first?.message ?: "Saved to Pictures/Cosmoscope."
            statusDetails = outcome.first?.details
            pendingShare = outcome.second
        }
    }

    fun consumeShare() { pendingShare = null }

    private fun render() {
        val ch = channels
        if (ch.size < 2) return
        val s = settings
        renderJob?.cancel()
        renderJob = scope.launch {
            val pixels = withContext(Dispatchers.Default) { LabPipeline.render(ch, s) }
            val bmp = Bitmap.createBitmap(pixels, ch[0].width, ch[0].height, Bitmap.Config.ARGB_8888)
            preview = bmp.asImageBitmap()
        }
    }
}
