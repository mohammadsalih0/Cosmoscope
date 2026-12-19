package app.cosmoscope.ui.gallery

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cosmoscope.core.gallery.CreditAssessment
import app.cosmoscope.core.gallery.DeepZoomSupport
import app.cosmoscope.core.gallery.GalleryItem
import app.cosmoscope.core.gallery.GalleryCredit
import app.cosmoscope.core.gallery.GallerySource
import app.cosmoscope.core.gallery.ImageSkyMapper
import app.cosmoscope.gallery.AssetState
import app.cosmoscope.gallery.GalleryController
import app.cosmoscope.gallery.GalleryImages
import app.cosmoscope.gallery.GalleryState
import app.cosmoscope.ui.glass.GlassSurface
import app.cosmoscope.ui.glass.ErrorNote
import app.cosmoscope.errors.Friendly
import app.cosmoscope.ui.theme.CosmosColors
import dev.chrisbanes.haze.HazeState

private fun sourceName(s: GallerySource) = when (s) { GallerySource.ESO -> "ESO"; GallerySource.NOIRLAB -> "NOIRLab"; else -> "NASA" }

private const val THUMB_PX = 360
internal const val DETAIL_PX = 1600
private val Warn = Color(0xFFFFD27A)
private val SUGGESTIONS = listOf("Pillars of Creation", "Orion Nebula", "Andromeda Galaxy", "Webb deep field")

/** NASA Image and Video Library: search, a grid of results, and a detail card with the credit/licence section. */
@Composable
internal fun GalleryPanel(hazeState: HazeState, gallery: GalleryController, onShowOnSky: (ImageSkyMapper) -> Unit) {
    GlassSurface(
        hazeState,
        // Swallows taps on empty panel areas so they don't reach the dimmed backdrop behind and close the panel.
        Modifier.widthIn(max = 480.dp).fillMaxWidth().pointerInput(Unit) { detectTapGestures { } },
    ) {
        val item = gallery.selected
        if (item == null) Browse(gallery) else Detail(item, gallery, onShowOnSky)
    }
}

@Composable
private fun Browse(g: GalleryController) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.padding(vertical = 8.dp)) {
        Row(Modifier.padding(horizontal = 12.dp)) {
            for ((src, label) in listOf(GallerySource.NASA to "NASA", GallerySource.ESO to "ESO", GallerySource.NOIRLAB to "NOIRLab")) {
                Text(
                    label,
                    Modifier.padding(horizontal = 4.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (g.searchSource == src) CosmosColors.Accent.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.08f))
                        .clickable(role = Role.Button, onClickLabel = "Search $label images") { g.chooseSource(src) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    color = Color.White, fontSize = 13.sp,
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            BasicTextField(
                state = g.query,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = TextStyle(color = Color.White, fontSize = 18.sp),
                cursorBrush = SolidColor(CosmosColors.Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                onKeyboardAction = KeyboardActionHandler { g.search() },
                decorator = { inner ->
                    Box {
                        if (g.query.text.isEmpty()) {
                            Text("Search ${sourceName(g.searchSource)} images", color = Color.White.copy(alpha = 0.5f), fontSize = 18.sp)
                        }
                        inner()
                    }
                },
            )
        }
        when (val s = g.state) {
            GalleryState.Idle -> if (g.searchSource != GallerySource.NASA) {
                Hint("Reads the ${sourceName(g.searchSource)} public image pages. Your search text is sent to ${if (g.searchSource == GallerySource.ESO) "eso.org" else "noirlab.edu"} only when you search. These pictures cannot be placed on the sky.")
            } else {
                Hint("Searches NASA's image library. Your search text is sent to images-api.nasa.gov only when you search.")
                Label("Or browse ESA", Modifier.padding(horizontal = 20.dp))
                Row(Modifier.padding(horizontal = 12.dp)) {
                    Suggestion("Webb Picture of the Month") { g.browseWebb() }
                }
                Row(Modifier.padding(horizontal = 12.dp)) {
                    Suggestion("Hubble: Tapestry of Blazing Starbirth") { g.showHubble("heic2007a") }
                }
                Label("Try", Modifier.padding(horizontal = 20.dp))
                Row(Modifier.padding(horizontal = 12.dp)) {
                    for (t in SUGGESTIONS.take(2)) Suggestion(t) { g.searchFor(t) }
                }
                Row(Modifier.padding(horizontal = 12.dp)) {
                    for (t in SUGGESTIONS.drop(2)) Suggestion(t) { g.searchFor(t) }
                }
            }
            is GalleryState.Searching -> Hint("Searching ${sourceName(g.searchSource)}…")
            is GalleryState.Failed -> {
                ErrorNote(Friendly.explain(s.message, "Couldn't get results from ${sourceName(g.searchSource)}."), Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
                Action("Try again", onClick = g::retry)
            }
            is GalleryState.Results -> {
                val list = s.page.items
                if (list.isEmpty()) {
                    Hint("No images found for “${s.query}”.")
                } else {
                    val total = s.page.totalHits
                    Hint(if (total != null && total > list.size) "Showing ${list.size} of $total results" else "${list.size} results")
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.heightIn(max = 380.dp).padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(list, key = { it.nasaId }) { item ->
                            Box(
                                Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .clickable(role = Role.Button, onClickLabel = "Open ${item.title}") { g.open(item) },
                            ) {
                                RemoteImage(item.previewUrl, g.images, THUMB_PX, Modifier.fillMaxSize(), ContentScale.Crop, item.title)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Detail(item: GalleryItem, g: GalleryController, onShowOnSky: (ImageSkyMapper) -> Unit) {
    val uri = LocalUriHandler.current
    val credit = remember(item) { GalleryCredit.assess(item) }
    val asset = (g.asset as? AssetState.Ready)?.asset
    val isNasa = item.source == GallerySource.NASA
    val best = if (isNasa) (asset?.large ?: asset?.medium ?: asset?.small ?: item.previewUrl) else (item.fullImageUrl ?: item.previewUrl)
    val originalUrl = if (isNasa) asset?.original else item.deepZoomUrl
    val canZoom = originalUrl != null && DeepZoomSupport.extension(originalUrl) != null
    Column(
        Modifier.heightIn(max = 600.dp).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "‹ Results",
            Modifier.clickable(role = Role.Button, onClickLabel = "Back to results", onClick = g::close).padding(vertical = 4.dp),
            color = CosmosColors.Accent, fontSize = 14.sp,
        )
        RemoteImage(
            best, g.images, DETAIL_PX,
            Modifier.fillMaxWidth().heightIn(min = 140.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.06f)),
            ContentScale.FillWidth, item.title,
            imageModifier = Modifier.fillMaxWidth(), placeholderUrl = item.previewUrl,
        )
        when (val a = g.asset) {
            AssetState.Loading -> Text("Loading the larger image…", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            is AssetState.Failed -> ErrorNote(Friendly.explain(a.message, "Couldn't load the larger image, showing the preview."), fontSize = 12.sp)
            else -> Unit
        }
        Text(item.title, color = Color.White, fontSize = 20.sp)
        val facts = listOfNotNull(item.dateCreated?.take(10), item.center, item.location).joinToString("  ·  ")
        if (facts.isNotEmpty()) Text(facts, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
        g.detailNote?.let { ErrorNote(it, color = if (g.detailFailed) Warn else Color.White.copy(alpha = 0.6f), fontSize = 12.sp) }
        if (item.placement != null) {
            if (item.fullImageUrl != null) {
                if (g.isSavedOffline(item)) Action("Remove offline copy") { g.removeOffline(item) }
                else Action("Save for offline") { g.saveOffline(item) }
            }
            Action("Show on the sky") { g.showOnSky(item, onShowOnSky) }
            if (g.skyImage != null) {
                Action("Compare with the picture on the sky") { g.compareWithSkyImage(item) }
                Text("Splits the screen with a movable divider. Only works for pictures of the same part of the sky.", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
            }
            g.skyStatus?.let { Text(it, color = if (it.startsWith("Loading")) Color.White.copy(alpha = 0.6f) else Warn, fontSize = 12.sp) }
        }
        // Linked MuCephei: offer this picture as its wallpaper, with its credit. Never for credit marked as needing review,
        // and never when the record states no credit (the credit travels with the picture and is shown behind a small "i").
        run {
            val bmp = best?.let { g.images.peek(it, DETAIL_PX)?.asAndroidBitmap() }
            val offer = credit.creditLine?.takeIf { credit.status != CreditAssessment.Status.NEEDS_REVIEW }?.let { line ->
                app.cosmoscope.link.MuCepheiSender.Credit(
                    title = item.title, credit = line,
                    licence = credit.licence ?: if (credit.status == CreditAssessment.Status.NASA_CREDIT_ONLY) "NASA media usage guidelines apply" else null,
                    url = item.detailsUrl, status = "stated", modified = true, modificationNote = "Resized by Cosmoscope",
                )
            }
            app.cosmoscope.link.GalleryWallpaperAction(item.title, bmp, offer)
        }
        if (canZoom && originalUrl != null) {
            Action("Zoom in at full resolution") { g.openZoom(item, originalUrl, best) }
            Text("Downloads the original file (can be tens of MB) only when you tap.", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
        }

        // Credit & licence: shown for every image, exactly as the record states it.
        Label("Credit as recorded by the source")
        Text(credit.creditLine ?: "None in the record", color = Color.White, fontSize = 14.sp)
        when (credit.status) {
            CreditAssessment.Status.NASA_CREDIT_ONLY -> Text(
                "The credit names only NASA/JPL. NASA's media usage guidelines still apply; this is not a legal clearance.",
                color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp,
            )
            CreditAssessment.Status.LICENSED_ATTRIBUTION -> Text(
                "Licence stated by the record: ${credit.licence}. Show the credit above with the image.",
                color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp,
            )
            CreditAssessment.Status.NEEDS_REVIEW -> {
                Text("Third-party or incomplete credit. Treat this image as NOT cleared for reuse or export.", color = Warn, fontSize = 12.sp)
                for (r in credit.reasons) Text(r, color = Warn.copy(alpha = 0.85f), fontSize = 12.sp)
            }
        }

        if (item.description.isNotBlank()) {
            Label("Description")
            Text(item.description.let { if (it.length > 700) it.take(700).trimEnd() + "…" else it }, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
        }
        Text("Source: " + (when (item.source) { GallerySource.NASA -> "NASA Image and Video Library"; GallerySource.ESA_HUBBLE -> "ESA/Hubble"; GallerySource.ESA_WEBB -> "ESA/Webb"; GallerySource.ESO -> "ESO"; GallerySource.NOIRLAB -> "NOIRLab" }) + " (${item.nasaId})", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
        Column {
            Action("Open on images.nasa.gov") { uri.openUri(item.detailsUrl) }
            Action("Close", onClick = g::close)
        }
    }
}

/** Loads [url] through the gallery's cache. While it loads, shows [placeholderUrl] if that is already cached. */
@Composable
private fun RemoteImage(
    url: String?, images: GalleryImages, maxPx: Int, modifier: Modifier, scale: ContentScale, description: String?,
    imageModifier: Modifier = Modifier.fillMaxSize(), placeholderUrl: String? = null,
) {
    var bitmap by remember(url, maxPx) { mutableStateOf(url?.let { images.peek(it, maxPx) }) }
    var failed by remember(url, maxPx) { mutableStateOf(false) }
    LaunchedEffect(url, maxPx) {
        if (url == null || bitmap != null) return@LaunchedEffect
        val loaded = images.load(url, maxPx)
        if (loaded != null) bitmap = loaded else failed = true
    }
    val shown = bitmap ?: placeholderUrl?.let { images.peek(it, THUMB_PX) }
    Box(modifier, contentAlignment = Alignment.Center) {
        if (shown != null) {
            Image(bitmap = shown, contentDescription = description, contentScale = scale, modifier = imageModifier)
        } else if (failed || url == null) {
            Text("No preview", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
        }
    }
}

@Composable
private fun Suggestion(text: String, onClick: () -> Unit) =
    Text(
        text,
        Modifier.clickable(role = Role.Button, onClickLabel = "Search for $text", onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp),
        color = CosmosColors.Accent, fontSize = 14.sp,
    )

@Composable
private fun Action(text: String, onClick: () -> Unit) =
    Text(
        text,
        Modifier.clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        color = CosmosColors.Accent, fontSize = 14.sp,
    )

@Composable
private fun Label(text: String, modifier: Modifier = Modifier.padding(vertical = 2.dp)) =
    Text(text, modifier, color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)

@Composable
private fun Hint(text: String, warn: Boolean = false) =
    Text(text, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), color = if (warn) Warn else Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
