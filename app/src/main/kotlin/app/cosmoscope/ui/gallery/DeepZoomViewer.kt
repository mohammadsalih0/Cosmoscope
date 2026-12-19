package app.cosmoscope.ui.gallery

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cosmoscope.core.gallery.CreditAssessment
import app.cosmoscope.core.gallery.GalleryItem
import app.cosmoscope.core.gallery.ImageRegion
import app.cosmoscope.core.gallery.GalleryCredit
import app.cosmoscope.core.gallery.ZoomGeometry
import app.cosmoscope.gallery.GalleryController
import app.cosmoscope.gallery.GalleryImages
import app.cosmoscope.gallery.ZoomState
import app.cosmoscope.ui.theme.CosmosColors
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

import app.cosmoscope.errors.Friendly
import app.cosmoscope.errors.FriendlyError
import app.cosmoscope.ui.glass.ErrorNote

private val Warn = Color(0xFFFFD27A)

/** Full-screen layer for one gallery record: download progress, errors, then the pan/zoom viewer. */
@Composable
internal fun ZoomHost(g: GalleryController) {
    val item = g.viewing ?: return
    val uri = LocalUriHandler.current
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { } }) {
        when (val z = g.zoom) {
            is ZoomState.Ready -> DeepZoomViewer(item, z.file, g.zoomBaseUrl, g.images, g::closeZoom)
            is ZoomState.Downloading -> Message(
                if (z.total > 0) "Downloading the original… ${mb(z.done)} of ${mb(z.total)} MB" else "Downloading the original… ${mb(z.done)} MB",
                "Cancel", g::closeZoom,
            )
            is ZoomState.TooLarge -> Message(
                "The original is ${mb(z.bytes)} MB, more than the 150 MB the viewer accepts. You can view it on images.nasa.gov.",
                "Close", g::closeZoom, "Open on images.nasa.gov" to { uri.openUri(item.detailsUrl) },
            )
            is ZoomState.Failed -> Message(Friendly.explain(z.message, "Couldn't get the original."), "Close", g::closeZoom)
            null -> Unit
        }
    }
}

private fun mb(bytes: Long) = "%.1f".format(bytes / (1024.0 * 1024.0))

@Composable
private fun Message(text: String, closeLabel: String, onClose: () -> Unit, extra: Pair<String, () -> Unit>? = null) {
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, color = Color.White, fontSize = 15.sp)
        if (extra != null) LinkText(extra.first, extra.second)
        LinkText(closeLabel, onClose)
    }
}

@Composable
private fun Message(error: FriendlyError, closeLabel: String, onClose: () -> Unit) {
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ErrorNote(error, color = Color.White, fontSize = 15.sp)
        LinkText(closeLabel, onClose)
    }
}

@Composable
private fun LinkText(text: String, onClick: () -> Unit) =
    Text(
        text,
        Modifier.clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        color = CosmosColors.Accent, fontSize = 15.sp,
    )

/** Reads regions of one big image file. The platform decoder is not thread-safe, so access is serialised. */
private class RegionSource private constructor(private val decoder: BitmapRegionDecoder) {
    val width: Int = decoder.width
    val height: Int = decoder.height

    @Synchronized
    fun decode(region: ImageRegion, sample: Int): Bitmap? {
        if (decoder.isRecycled) return null
        return try {
            decoder.decodeRegion(
                Rect(region.left, region.top, region.right, region.bottom),
                BitmapFactory.Options().apply { inSampleSize = sample },
            )
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    @Synchronized
    fun close() {
        if (!decoder.isRecycled) decoder.recycle()
    }

    companion object {
        fun open(path: String): RegionSource? = try {
            RegionSource(BitmapRegionDecoder.newInstance(path))
        } catch (e: IOException) {
            null
        }
    }
}

private class Tile(val bitmap: ImageBitmap, val region: ImageRegion)

/**
 * Pinch and drag to zoom, double-tap to toggle. The already-loaded medium image is drawn first;
 * once the gesture settles, the visible region is decoded from the original at the right
 * resolution and drawn on top, so zooming in reveals real detail.
 */
@Composable
private fun DeepZoomViewer(item: GalleryItem, file: File, baseUrl: String?, images: GalleryImages, onClose: () -> Unit) {
    val credit = remember(item) { GalleryCredit.assess(item) }

    var source by remember(file) { mutableStateOf<RegionSource?>(null) }
    var openFailed by remember(file) { mutableStateOf(false) }
    LaunchedEffect(file) {
        val s = withContext(Dispatchers.IO) { RegionSource.open(file.absolutePath) }
        if (!isActive) { s?.close(); return@LaunchedEffect }
        if (s == null) openFailed = true else source = s
    }
    DisposableEffect(file) { onDispose { source?.close() } }

    var base by remember(baseUrl) { mutableStateOf(baseUrl?.let { images.peek(it, DETAIL_PX) }) }
    LaunchedEffect(baseUrl) { if (baseUrl != null && base == null) base = images.load(baseUrl, DETAIL_PX) }

    var size by remember { mutableStateOf(IntSize.Zero) }
    val src = source
    val geometry = remember(src, size) {
        if (src != null && src.width > 0 && src.height > 0 && size.width > 0 && size.height > 0) {
            ZoomGeometry(src.width, src.height, size.width.toFloat(), size.height.toFloat())
        } else null
    }
    var view by remember(geometry) { mutableStateOf(geometry?.fit()) }
    var tile by remember(geometry) { mutableStateOf<Tile?>(null) }

    LaunchedEffect(geometry, base) {
        val geo = geometry ?: return@LaunchedEffect
        val rs = source ?: return@LaunchedEffect
        val baseRatio = (base?.width ?: 0).toFloat() / geo.imageW      // screen px per image px the base image can serve
        snapshotFlow { view }.collectLatest { v ->
            if (v == null) return@collectLatest
            delay(120)                                                  // wait for the gesture to settle; collectLatest cancels this on movement
            if (v.scale <= baseRatio) { tile = null; return@collectLatest }
            val region = geo.visibleRegion(v)
            val bmp = withContext(Dispatchers.Default) { rs.decode(region, geo.sampleSize(v.scale)) } ?: return@collectLatest
            tile = Tile(bmp.asImageBitmap(), region)
        }
    }

    Box(
        Modifier.fillMaxSize().clipToBounds().onSizeChanged { size = it }
            .semantics {
                contentDescription = "Full-resolution picture. Drag to move, pinch to zoom, or use the actions menu."
                // Same moves as the gestures, for screen readers.
                fun move(zoom: Float, dx: Float, dy: Float): Boolean {
                    val geo = geometry ?: return false
                    view = view?.let { geo.zoomAround(it, size.width / 2f, size.height / 2f, zoom, dx, dy) }
                    return true
                }
                customActions = listOf(
                    CustomAccessibilityAction("Zoom in") { move(1.5f, 0f, 0f) },
                    CustomAccessibilityAction("Zoom out") { move(1f / 1.5f, 0f, 0f) },
                    CustomAccessibilityAction("Move picture left") { move(1f, -size.width * 0.25f, 0f) },
                    CustomAccessibilityAction("Move picture right") { move(1f, size.width * 0.25f, 0f) },
                    CustomAccessibilityAction("Move picture up") { move(1f, 0f, -size.height * 0.25f) },
                    CustomAccessibilityAction("Move picture down") { move(1f, 0f, size.height * 0.25f) },
                )
            }
            .pointerInput(geometry) {
                val geo = geometry ?: return@pointerInput
                detectTransformGestures { centroid, pan, zoom, _ ->
                    view = view?.let { geo.zoomAround(it, centroid.x, centroid.y, zoom, pan.x, pan.y) }
                }
            }
            .pointerInput(geometry) {
                val geo = geometry ?: return@pointerInput
                detectTapGestures(onDoubleTap = { p -> view = view?.let { geo.toggle(it, p.x, p.y) } })
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val v = view ?: return@Canvas
            val rs = src ?: return@Canvas
            val w = rs.width
            val h = rs.height
            base?.let {
                drawImage(
                    it, srcSize = IntSize(it.width, it.height),
                    dstOffset = IntOffset(v.offsetX.roundToInt(), v.offsetY.roundToInt()),
                    dstSize = IntSize((w * v.scale).roundToInt(), (h * v.scale).roundToInt()),
                    filterQuality = FilterQuality.Medium,
                )
            }
            tile?.let { t ->
                drawImage(
                    t.bitmap, srcSize = IntSize(t.bitmap.width, t.bitmap.height),
                    dstOffset = IntOffset((v.offsetX + t.region.left * v.scale).roundToInt(), (v.offsetY + t.region.top * v.scale).roundToInt()),
                    dstSize = IntSize((t.region.width * v.scale).roundToInt(), (t.region.height * v.scale).roundToInt()),
                    filterQuality = FilterQuality.Medium,
                )
            }
        }

        if (openFailed) Text("This file couldn't be opened for zooming.", Modifier.align(Alignment.Center).padding(32.dp), color = Warn, fontSize = 15.sp)
        else if (geometry == null) Text("Opening…", Modifier.align(Alignment.Center), color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)

        Column(Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp)) {
            LinkText("‹ Close", onClose)
        }
        Column(
            Modifier.align(Alignment.BottomStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(12.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(item.title, color = Color.White, fontSize = 13.sp)
            Text("Credit: " + (credit.creditLine ?: "none in the record"), color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp)
            if (credit.status == CreditAssessment.Status.NEEDS_REVIEW) {
                Text("Third-party or incomplete credit: not cleared for reuse or export.", color = Warn, fontSize = 11.sp)
            }
            Text("Pinch or drag to explore, double-tap to zoom.", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
        }
    }
}
