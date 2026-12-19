package app.cosmoscope.ui.sky

import android.Manifest
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Constraints
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import app.cosmoscope.input.GamepadInput
import app.cosmoscope.link.drawNotePins
import app.cosmoscope.input.GamepadAction
import app.cosmoscope.core.input.GamepadMath
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.SideEffect
import app.cosmoscope.core.sensor.SkyPointing
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalView
import android.content.pm.ActivityInfo
import android.app.Activity
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import app.cosmoscope.settings.CACHE_CHOICES_MB
import app.cosmoscope.settings.CACHE_MAX_CUSTOM_MB
import app.cosmoscope.settings.CACHE_MIN_CUSTOM_MB
import app.cosmoscope.data.NetworkGate
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import app.cosmoscope.sensor.CameraBackdrop
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import app.cosmoscope.core.hips.HipsSurvey
import app.cosmoscope.core.hips.TilePlan
import app.cosmoscope.core.hips.TileSelector
import app.cosmoscope.core.sky.FlyTarget
import app.cosmoscope.core.sky.FlyTo
import app.cosmoscope.core.sky.SkyCamera
import app.cosmoscope.core.sky.SkyPoint
import app.cosmoscope.gallery.GalleryController
import app.cosmoscope.lab.LabController
import app.cosmoscope.sensor.SkyPointingController
import app.cosmoscope.settings.SettingsStore
import app.cosmoscope.ui.glass.LocalReduceTransparency
import androidx.compose.runtime.CompositionLocalProvider
import app.cosmoscope.ui.lab.LabPanel
import app.cosmoscope.search.SearchController
import app.cosmoscope.ui.gallery.GalleryPanel
import app.cosmoscope.ui.gallery.ZoomHost
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.text.rememberTextMeasurer
import app.cosmoscope.core.catalog.CatalogEntry
import app.cosmoscope.core.catalog.ResolvedObject
import app.cosmoscope.core.catalog.toResolved
import app.cosmoscope.core.sky.CoordFormat
import app.cosmoscope.places.PlacesController
import app.cosmoscope.search.CatalogState
import app.cosmoscope.search.subtitle
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import app.cosmoscope.sky.CuratedSurveys
import app.cosmoscope.sky.HipsRenderer
import app.cosmoscope.sky.SkyController
import app.cosmoscope.sky.SurveyState
import app.cosmoscope.ui.glass.GlassSurface
import app.cosmoscope.ui.glass.ErrorNote
import app.cosmoscope.ui.dialogs.UpdateAvailableDialog
import app.cosmoscope.update.UpdateInfo
import app.cosmoscope.update.UpdateManager
import app.cosmoscope.errors.Friendly
import app.cosmoscope.errors.FriendlyError
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import app.cosmoscope.ui.theme.CosmosColors
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import app.cosmoscope.core.sensor.CompassHint
import app.cosmoscope.core.sky.Constellation
import app.cosmoscope.core.sky.ConstellationLines
import app.cosmoscope.core.solar.Planets
import app.cosmoscope.core.solar.SkyBody
import app.cosmoscope.core.solar.SunMoon
import app.cosmoscope.core.solar.toResolved
import app.cosmoscope.core.sensor.GazeDwell
import app.cosmoscope.core.viewer.ViewerProfile
import app.cosmoscope.core.viewer.ViewerProfiles

private enum class Overlay { None, Surveys, Credits, Search, Layers, Gallery, Lab, Viewer, Settings }

@Composable
fun SkyScreen() {
    val hazeState = rememberHazeState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val controller = remember { SkyController(context.applicationContext, scope) }
    val renderer = remember { HipsRenderer() }
    val search = remember { SearchController(context.applicationContext, scope) }
    val places = remember { PlacesController(context.applicationContext, scope) }
    val gallery = remember { GalleryController(context.applicationContext, scope) }
    val lab = remember { LabController(context.contentResolver, scope) }
    val pointing = remember { SkyPointingController(context.applicationContext) }
    val settings = remember { SettingsStore(context.applicationContext) }
    var reduceTransparency by remember { mutableStateOf(settings.reduceTransparency) }
    var lensStrength by remember { mutableStateOf(settings.lensStrength) }
    var autoHide by remember { mutableStateOf(settings.autoHideChrome) }
    var chromeVisible by remember { mutableStateOf(true) }
    var eyeShift by remember { mutableStateOf(settings.eyeShift) }
    var viewerProfiles by remember { mutableStateOf(settings.viewerProfiles) }
    var gazeSelect by remember { mutableStateOf(settings.gazeSelect) }
    var comfort by remember { mutableStateOf(settings.headsetComfort) }
    var depth by remember { mutableStateOf(false) }            // theater: artistic depth layers (not saved between runs)
    var theater by remember { mutableStateOf(false) }          // headset: show the open gallery picture as a flat screen (not saved between runs)
    val gaze = remember { GazeDwell() }
    var gazeProgress by remember { mutableStateOf(0f) }
    var wifiOnly by remember { mutableStateOf(settings.wifiOnly) }
    var cacheMb by remember { mutableStateOf(settings.cacheMb) }
    var cacheUsedMb by remember { mutableStateOf(0) }
    // Camera behind the sky (5.3): not saved between runs; the camera is only used while this is on.
    var cameraOn by remember { mutableStateOf(false) }
    var cameraFov by remember { mutableStateOf<Double?>(null) }
    var cameraStatus by remember { mutableStateOf<FriendlyError?>(null) }
    var skyAlpha by remember { mutableStateOf(0.6f) }
    // Performance readout (7.5): frame gaps while something is moving. Not saved between runs.
    var perfOn by remember { mutableStateOf(false) }
    var perfText by remember { mutableStateOf("") }
    LaunchedEffect(perfOn) {
        if (!perfOn) return@LaunchedEffect
        val stats = app.cosmoscope.core.perf.FrameStats()
        var last = 0L; var shownAt = 0L
        while (true) {
            val now = androidx.compose.runtime.withFrameNanos { it }
            if (last != 0L) stats.add((now - last) / 1_000_000.0)
            last = now
            if (now - shownAt > 500_000_000L && stats.samples > 0) {
                shownAt = now
                perfText = "%.0f fps · avg %.1f ms · worst %.0f ms · slow %.0f%% (%d frames)".format(stats.fps, stats.averageMs, stats.worstMs, stats.slowShare() * 100, stats.samples)
                android.util.Log.d("CosmoscopePerf", perfText)
            }
        }
    }
    // Offline areas (7.3)
    var packBusy by remember { mutableStateOf<String?>(null) }
    var packMessage by remember { mutableStateOf<FriendlyError?>(null) }
    var packJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    remember { NetworkGate.install(context.applicationContext, settings); true }   // runs once; the value is unused (remember must not return Unit)
    DisposableEffect(Unit) { onDispose { pointing.stop() } }
    val textMeasurer = rememberTextMeasurer()

    var camera by remember { mutableStateOf(SkyCamera()) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var overlay by remember { mutableStateOf(Overlay.None) }
    var selected by remember { mutableStateOf<ResolvedObject?>(null) }
    var showGrid by remember { mutableStateOf(false) }
    var showObjects by remember { mutableStateOf(false) }
    // Sun/Moon/planets layer switched off for now (session 16): the switch is hidden and the layer never draws. To bring it back,
    // restore the line below, the LayerRow in LayersPanel, and the onSunMoon/sunMoon arguments (all marked "SUNMOON").
    // var showSunMoon by remember { mutableStateOf(settings.showSunMoon) }   // SUNMOON
    val showSunMoon = false
    var showConstellations by remember { mutableStateOf(settings.showConstellations) }
    var constellations by remember { mutableStateOf<List<Constellation>>(emptyList()) }
    LaunchedEffect(showConstellations) {
        if (!showConstellations || constellations.isNotEmpty()) return@LaunchedEffect
        constellations = withContext(Dispatchers.IO) {
            try { ConstellationLines.parse(context.assets.open("constellations/constellations.lines.min.geojson").bufferedReader().use { it.readText() }) }
            catch (e: java.io.IOException) { emptyList() }
        }
    }
    var sunMoon by remember { mutableStateOf<List<SkyBody>>(emptyList()) }
    // Sun and Moon come from the phone's clock; recomputed every 30 seconds (the Moon moves about 0.25 degrees in that time).
    LaunchedEffect(showSunMoon) {
        if (!showSunMoon) { sunMoon = emptyList(); return@LaunchedEffect }
        while (true) { val now = System.currentTimeMillis(); sunMoon = SunMoon.at(now) + Planets.at(now); delay(30_000) }
    }
    var markers by remember { mutableStateOf<List<CatalogEntry>>(emptyList()) }

    LaunchedEffect(Unit) { controller.select(CuratedSurveys.default) }

    // Fly-to: drives the camera from the display's frame clock. Any user gesture cancels it.
    var flight by remember { mutableStateOf<FlyTo?>(null) }
    LaunchedEffect(flight) {
        val f = flight ?: return@LaunchedEffect
        val durationNs = f.suggestedDurationMs * 1_000_000L
        var start = -1L
        while (true) {
            val now = withFrameNanos { it }
            if (start < 0) start = now
            val t = (now - start).toDouble() / durationNs
            camera = f.cameraAt(t)
            if (t >= 1.0) break
        }
        flight = null
    }

    // Extra look-around from the controller stick while the phone itself is steering (RA, Dec in degrees).
    val lookOffset = remember { doubleArrayOf(0.0, 0.0) }
    fun startPointing() {
        flight = null
        pointing.start { p ->
            camera = camera.copy(
                raDeg = ((p.raDeg + lookOffset[0]) % 360.0 + 360.0) % 360.0,
                decDeg = (p.decDeg + lookOffset[1]).coerceIn(-89.9, 89.9),
                fovDeg = if (cameraOn) cameraFov ?: camera.fovDeg else camera.fovDeg,   // locked to the real camera's view while it is on
            )
        }
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startPointing()
    }
    val onTogglePointing: (Boolean) -> Unit = { on ->
        if (!on) { pointing.stop(); cameraOn = false; cameraFov = null }
        else if (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) startPointing()
        else locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    fun savePack() {
        if (packBusy != null) return
        packBusy = "Starting\u2026"; packMessage = null
        packJob = scope.launch {
            try {
                val problem = controller.savePack(camera, viewSize.width.toDouble(), viewSize.height.toDouble()) { d, t -> packBusy = "Saving $d of $t tiles" }
                packMessage = problem ?: FriendlyError("Saved.")
            } catch (e: kotlinx.coroutines.CancellationException) {
                packMessage = FriendlyError("Cancelled."); throw e
            } finally { packBusy = null }
        }
    }
    fun setWallpaper() {
        settings.wallpaperRa = camera.raDeg; settings.wallpaperDec = camera.decDeg; settings.wallpaperFov = camera.fovDeg
        settings.wallpaperSurvey = controller.current.label
        val intent = android.content.Intent(android.app.WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
            android.app.WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
            android.content.ComponentName(context, app.cosmoscope.wallpaper.SkyWallpaperService::class.java),
        )
        try { context.startActivity(intent) } catch (e: android.content.ActivityNotFoundException) { packMessage = FriendlyError("This phone has no live wallpaper picker.") }
    }
    fun enableCamera() { cameraStatus = null; cameraOn = true; if (!pointing.active) onTogglePointing(true) }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) enableCamera() else cameraStatus = FriendlyError("Camera permission was refused. Allow it in the phone's app settings to use this.")
    }
    val onToggleCamera: (Boolean) -> Unit = { on ->
        if (!on) { cameraOn = false; cameraFov = null; cameraStatus = null }
        else if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) enableCamera()
        else cameraPermission.launch(Manifest.permission.CAMERA)
    }

    // Headset mode: two copies of the sky side by side for a phone viewer. Landscape, screen kept on, panels hidden.
    // No lens-distortion correction yet. Back leaves the mode.
    var headset by remember { mutableStateOf(false) }
    val view = LocalView.current
    val activity = context as? Activity
    fun setHeadset(on: Boolean) {
        headset = on
        pointing.trackRoll = on
        pointing.screenRotationDeg = { (view.display?.rotation ?: 0) * 90 }
        activity?.requestedOrientation =
            if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        view.keepScreenOn = on
        val bars = activity?.window?.insetsController
        if (on) bars?.hide(android.view.WindowInsets.Type.systemBars()) else bars?.show(android.view.WindowInsets.Type.systemBars())
        if (on) { overlay = Overlay.None; onTogglePointing(true) } else pointing.stop()
    }

    // Short message shown inside the headset (and nowhere else); also used for controller feedback.
    var hud by remember { mutableStateOf<String?>(null) }
    var hudStamp by remember { mutableStateOf(0) }
    fun showHud(text: String) { hud = text; hudStamp++ }
    LaunchedEffect(hudStamp) { if (hudStamp > 0) { delay(1800); hud = null } }

    SideEffect {
        GamepadInput.headset = headset
        GamepadInput.sceneActive = overlay == Overlay.None && gallery.viewing == null
    }

    // Controller: held sticks and triggers are applied once per frame; buttons arrive as one-shot actions.
    LaunchedEffect(Unit) {
        var last = -1L
        while (true) {
            // Idle (no pad, a panel open, or sticks centred): poll slowly instead of waking every frame.
            if (!GamepadInput.connected || !GamepadInput.sceneActive) { delay(100); last = -1L; continue }
            val g = GamepadInput.snapshot()
            val rawX = GamepadMath.deadZone(g.lx)
            val rawY = GamepadMath.deadZone(g.ly)
            // In the headset the picture is turned with the head, so the stick follows what is seen on screen.
            val (sx, sy) = if (headset && pointing.active) GamepadMath.rotateStick(rawX, rawY, pointing.rollDeg) else rawX to rawY
            val zoom = GamepadMath.zoomAxis(g.rt, g.lt, g.ry)
            if (sx == 0f && sy == 0f && zoom == 0f) { delay(30); last = -1L; continue }
            val now = withFrameNanos { it }
            val dt = if (last < 0) 0.0 else ((now - last) / 1e9).coerceAtMost(0.1)
            last = now
            flight = null
            if (sx != 0f || sy != 0f) {
                val (dRa, dDec) = GamepadMath.lookRates(sx, sy, camera.fovDeg * (if (headset && comfort) 0.5 else 1.0), camera.decDeg)
                if (pointing.active) {
                    lookOffset[0] += dRa * dt; lookOffset[1] += dDec * dt
                } else {
                    camera = camera.copy(
                        raDeg = ((camera.raDeg + dRa * dt) % 360.0 + 360.0) % 360.0,
                        decDeg = (camera.decDeg + dDec * dt).coerceIn(-89.9, 89.9),
                    )
                }
            }
            if (zoom != 0f) camera = camera.zoomBy(GamepadMath.zoomFactor(zoom, dt))
        }
    }
    // Comfort: a reminder to rest the eyes every 20 minutes in the headset.
    LaunchedEffect(headset, comfort) {
        if (!headset || !comfort) return@LaunchedEffect
        while (true) { delay(20 * 60_000L); showHud("Time for a short break: take the phone away from your eyes") }
    }
    // Look to select (headset only): the catalogue object nearest the centre, kept there for about 2 seconds, opens.
    LaunchedEffect(headset, gazeSelect) {
        gaze.reset(); gazeProgress = 0f
        if (!headset || !gazeSelect) return@LaunchedEffect
        while (true) {
            delay(100)
            val w = viewSize.width / 2.0; val h = viewSize.height.toDouble()
            var best: CatalogEntry? = null
            if (w > 0 && h > 0 && pointing.active) {
                val out = DoubleArray(2)
                var bestDist = 0.08 * h                       // must be within 8% of the screen height from the centre
                for (e in markers) {
                    if (!camera.projectInto(e.raDeg, e.decDeg, w, h, out)) continue
                    val d = hypot(out[0] - w / 2, out[1] - h / 2)
                    if (d < bestDist) { bestDist = d; best = e }
                }
            }
            val hit = gaze.update(best?.id, System.currentTimeMillis())
            gazeProgress = if (best == null) 0f else gaze.progress
            if (hit != null && best != null) {
                val r = best.toResolved(); selected = r; places.visit(r); showHud(r.name)
            }
        }
    }
    LaunchedEffect(Unit) {
        GamepadInput.actions.collect { a ->
            when (a) {
                GamepadAction.ZoomInStep -> { flight = null; camera = camera.zoomBy(1.25) }
                GamepadAction.ZoomOutStep -> { flight = null; camera = camera.zoomBy(0.8) }
                GamepadAction.Recenter -> { lookOffset[0] = 0.0; lookOffset[1] = 0.0; showHud("Centred") }
                GamepadAction.ToggleHeadset -> setHeadset(!headset)
                GamepadAction.EyeApart, GamepadAction.EyeTogether -> {
                    eyeShift = (eyeShift + if (a == GamepadAction.EyeApart) 0.01f else -0.01f).coerceIn(-0.1f, 0.1f)
                    settings.eyeShift = eyeShift
                    showHud("Eye distance ${(eyeShift * 100).roundToInt()}%")
                }
                GamepadAction.LensStronger, GamepadAction.LensWeaker -> {
                    lensStrength = (lensStrength + if (a == GamepadAction.LensStronger) 0.1f else -0.1f).coerceIn(0f, 2f)
                    settings.lensStrength = lensStrength
                    showHud(if (lensStrength <= 0.01f) "Lens correction off" else "Lens correction ${(lensStrength * 100).roundToInt()}%")
                }
                GamepadAction.Pick -> {
                    val w = viewSize.width.toDouble(); val h = viewSize.height.toDouble()
                    if (w > 0 && showObjects) {
                        val out = DoubleArray(2)
                        var best: CatalogEntry? = null
                        var bestDist = Double.MAX_VALUE
                        for (e in markers) {
                            if (!camera.projectInto(e.raDeg, e.decDeg, w, h, out)) continue
                            val d = hypot(out[0] - w / 2, out[1] - h / 2)
                            if (d < bestDist) { bestDist = d; best = e }
                        }
                        best?.let { e -> val r = e.toResolved(); selected = r; places.visit(r) }
                    }
                }
            }
        }
    }

    val state = controller.state
    val ready = state as? SurveyState.Ready
    val creditText = ready?.survey?.credit?.creditLine()

    // Calm view: the toolbar and info card fade out after a few idle seconds. They stay up while a panel is open, an object is
    // selected, or the survey is loading/failed. The credit line is NOT part of this and is always shown.
    LaunchedEffect(chromeVisible, autoHide, overlay, selected, state) {
        if (!autoHide || overlay != Overlay.None || selected != null || state !is SurveyState.Ready) {
            chromeVisible = true
            return@LaunchedEffect
        }
        if (chromeVisible) { delay(5000); chromeVisible = false }
    }
    fun toggleChrome() { if (autoHide) chromeVisible = !chromeVisible }

    // Partial-sky surveys would show nothing at the current position, so jump to the survey's
    // own suggested start view when it provides one.
    LaunchedEffect(ready?.survey?.id) {
        val s = ready?.survey ?: return@LaunchedEffect
        val partial = (s.skyFraction ?: 1.0) < 0.9
        if (partial && s.initialRa != null && s.initialDec != null) {
            camera = SkyCamera(s.initialRa!!, s.initialDec!!, (s.initialFov ?: 2.0).coerceAtLeast(SkyCamera.MIN_FOV))
        }
    }

    // The tile plan is computed on a background thread from the latest camera, so panning never waits
    // for it. Drawing uses the newest finished plan with the CURRENT camera; the plan covers a margin
    // beyond the screen so a one-frame lag shows no gaps.
    var plan by remember { mutableStateOf<TilePlan?>(null) }
    LaunchedEffect(ready?.survey?.id, viewSize) {
        val survey = ready?.survey
        if (survey == null || viewSize.width == 0 || viewSize.height == 0) {
            plan = null
            return@LaunchedEffect
        }
        val w = viewSize.width.toDouble()
        val h = viewSize.height.toDouble()
        snapshotFlow { camera }.collectLatest { cam ->
            plan = withContext(Dispatchers.Default) { TileSelector.plan(cam, survey, w, h) }
        }
    }
    // Ask again every few seconds while the view is still, so a tile that failed or was refused earlier is retried
    // without the person having to move the view. Cheap: tiles already in memory are skipped.
    LaunchedEffect(plan) {
        val p = plan ?: return@LaunchedEffect
        controller.request(p)
        while (true) { delay(5_000); controller.request(p) }
    }
    LaunchedEffect(overlay) { if (overlay == Overlay.Settings) cacheUsedMb = withContext(Dispatchers.IO) { controller.cacheUsedMb() } }

    // Catalogue markers are chosen on a background thread from the latest camera, like the tile plan.
    val catalogReady = search.catalog is CatalogState.Ready
    val wantMarkers = showObjects || pointing.active          // pointing also needs them, for plain name labels
    LaunchedEffect(wantMarkers, catalogReady, viewSize) {
        if (!wantMarkers || !catalogReady || viewSize.width == 0 || viewSize.height == 0) {
            markers = emptyList()
            return@LaunchedEffect
        }
        val w = viewSize.width.toDouble()
        val h = viewSize.height.toDouble()
        snapshotFlow { camera }.collectLatest { cam ->
            markers = withContext(Dispatchers.Default) { search.markersIn(cam, w, h) }
        }
    }

    fun goTo(o: ResolvedObject) {
        selected = o
        places.visit(o)
        flight = FlyTo(camera, SkyPoint(o.raDeg, o.decDeg), FlyTarget.fovForSizeArcmin(o.sizeArcmin))
    }

    // A cosmoscope://sky link (for example from a MuCephei note): close what is open, switch survey if one was asked for
    // (by short key, never guessed), then fly there the same way a tapped search result does.
    LaunchedEffect(Unit) {
        app.cosmoscope.link.LinkInbox.commands.collect { c ->
            app.cosmoscope.link.LinkInbox.commands.resetReplayCache()    // consume it, so a rotation does not replay it
            overlay = Overlay.None
            c.surveyKey?.let { key -> app.cosmoscope.sky.CuratedSurveys.byLink(key)?.let { controller.select(it) } }
            flight = FlyTo(camera, SkyPoint(c.raDeg, c.decDeg), c.fovDeg ?: FlyTarget.DEFAULT_FOV_DEG)
        }
    }

    // "My notes" markers: restore the saved switch and load them if it is on.
    LaunchedEffect(Unit) { app.cosmoscope.link.NotePins.init(context.applicationContext) }

    // Updates: look at start-up (at most every six hours, and offline it reuses the last answer), then offer the update.
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var showUpdate by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        UpdateManager.cleanupOldApks(context)
        val info = UpdateManager.checkForUpdates(context)
        if (info != null) {
            updateInfo = info
            if (UpdateManager.shouldPrompt(context, info)) showUpdate = true
        }
    }

    // For the Link API: what the sky shows right now, and a picture of it. Both read the same state the screen draws from.
    fun linkViewInfo(): app.cosmoscope.link.ViewInfo? {
        val c = ready?.survey?.credit ?: return null
        return app.cosmoscope.link.ViewInfo(
            raDeg = camera.raDeg, decDeg = camera.decDeg, fovDeg = camera.fovDeg,
            surveyTitle = c.title, creditLine = c.creditLine(), creditStated = c.isComplete,
            licence = c.hipsLicense, creditUrl = c.obsCopyrightUrl,
        )
    }
    fun captureView(): android.graphics.Bitmap? {
        val p = plan ?: return null
        if (viewSize.width <= 0 || viewSize.height <= 0) return null
        return try {
            val bmp = android.graphics.Bitmap.createBitmap(viewSize.width, viewSize.height, android.graphics.Bitmap.Config.ARGB_8888)
            androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
                androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr,
                androidx.compose.ui.graphics.Canvas(android.graphics.Canvas(bmp)),
                androidx.compose.ui.geometry.Size(viewSize.width.toFloat(), viewSize.height.toFloat()),
            ) {
                drawRect(CosmosColors.Void)
                renderer.draw(this, camera, p, controller.memory, controller.allsky)
            }
            bmp
        } catch (e: Exception) { null }
    }

    // Lets the object card's "Save to notebook" attach a picture of the current view as well.
    val viewCapture = remember { app.cosmoscope.link.ViewCapture() }
    SideEffect { viewCapture.view = ::linkViewInfo; viewCapture.capture = ::captureView }

    BackHandler(enabled = overlay != Overlay.None || gallery.viewing != null) {
        // Back peels one layer: full-screen viewer, then an open gallery image, then the panel.
        when {
            gallery.viewing != null -> gallery.closeZoom()
            overlay == Overlay.Gallery && gallery.selected != null -> gallery.close()
            else -> overlay = Overlay.None
        }
    }

    BackHandler(enabled = headset) { setHeadset(false) }

    CompositionLocalProvider(
        LocalReduceTransparency provides reduceTransparency,
        app.cosmoscope.link.LocalViewCapture provides viewCapture,
    ) {
        Box(Modifier.fillMaxSize()) {
            if (cameraOn && !headset) CameraBackdrop(
                Modifier.fillMaxSize(),
                onFovDeg = { cameraFov = it },
                onProblem = { cameraStatus = it },
            )
            Canvas(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (cameraOn && !headset) skyAlpha else 1f }
                    .onSizeChanged { viewSize = it }
                    .semantics {
                        contentDescription = "Sky view, centre right ascension ${camera.raDeg.roundToInt()} degrees, declination ${camera.decDeg.roundToInt()} degrees, field of view ${camera.fovDeg.roundToInt()} degrees. Drag to move, pinch to zoom, or use the actions menu."
                        // Gestures cannot be done with a screen reader, so the same moves are offered as actions.
                        fun nudge(dRaFovs: Double, dDecFovs: Double): Boolean {
                            flight = null
                            val step = camera.fovDeg * 0.3
                            camera = camera.copy(
                                raDeg = ((camera.raDeg + dRaFovs * step / cos(Math.toRadians(camera.decDeg)).coerceAtLeast(0.05)) % 360.0 + 360.0) % 360.0,
                                decDeg = (camera.decDeg + dDecFovs * step).coerceIn(-89.9, 89.9),
                            )
                            return true
                        }
                        customActions = listOf(
                            CustomAccessibilityAction("Zoom in") { flight = null; camera = camera.zoomBy(1.5); true },
                            CustomAccessibilityAction("Zoom out") { flight = null; camera = camera.zoomBy(1 / 1.5); true },
                            CustomAccessibilityAction("Move north") { nudge(0.0, 1.0) },
                            CustomAccessibilityAction("Move south") { nudge(0.0, -1.0) },
                            CustomAccessibilityAction("Move east") { nudge(-1.0, 0.0) },
                            CustomAccessibilityAction("Move west") { nudge(1.0, 0.0) },
                        )
                    }
                    .lensCorrection(headset, lensStrength, eyeShift)
                    .hazeSource(hazeState)               // glass panels blur THIS layer
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            if (headset) return@detectTransformGestures   // stray touches must not stop the headset view
                            flight = null // the user took over
                            pointing.stop()
                            camera = camera
                                .panByPixels(pan.x.toDouble(), pan.y.toDouble(), size.height.toDouble())
                                .zoomBy(zoom.toDouble())
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { tap ->
                            val w = size.width.toDouble()
                            val h = size.height.toDouble()
                            val out = DoubleArray(2)
                            // A tap on one of the person's note markers opens that note in MuCephei.
                            if (app.cosmoscope.link.NotePins.enabled) {
                                val pin = app.cosmoscope.link.NotePins.hit(camera, w, h, tap.x, tap.y, 28.dp.toPx())
                                if (pin != null) { app.cosmoscope.link.NotePins.open(context, pin); return@detectTapGestures }
                            }
                            if (showSunMoon) {
                                var body: SkyBody? = null
                                var bodyDist = 32.dp.toPx().toDouble()
                                for (b in sunMoon) {
                                    if (!camera.projectInto(b.raDeg, b.decDeg, w, h, out)) continue
                                    val d = hypot(out[0] - tap.x, out[1] - tap.y)
                                    if (d < bodyDist) { bodyDist = d; body = b }
                                }
                                if (body != null) { selected = body.toResolved(); return@detectTapGestures }
                            }
                            if (!showObjects) { toggleChrome(); return@detectTapGestures }
                            var best: CatalogEntry? = null
                            var bestDist = 28.dp.toPx().toDouble()
                            for (e in markers) {
                                if (!camera.projectInto(e.raDeg, e.decDeg, w, h, out)) continue
                                val d = hypot(out[0] - tap.x, out[1] - tap.y)
                                if (d < bestDist) { bestDist = d; best = e }
                            }
                            best?.let { e ->
                                val r = e.toResolved()
                                selected = r
                                places.visit(r)
                            }
                            if (best == null) toggleChrome()
                        }
                    }
            ) {
                controller.tileVersion // read so a finished tile download triggers a redraw
                fun DrawScope.drawSky() {
                    if (!(cameraOn && !headset)) drawRect(CosmosColors.Void)   // see-through while the camera is behind the sky
                    val currentPlan = plan
                    if (currentPlan != null) renderer.draw(this, camera, currentPlan, controller.memory, controller.allsky)
                    val first = gallery.skyImage
                    val second = gallery.compareImage
                    if (first != null && second != null) {
                        // Comparison: first picture left of the divider, second picture right of it.
                        val x = size.width * gallery.compareSplit
                        clipRect(left = 0f, right = x) { first.draw(this, camera) }
                        clipRect(left = x, right = size.width) { second.draw(this, camera) }
                        drawLine(Color.White.copy(alpha = 0.85f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 2f)
                    } else first?.draw(this, camera)
                    if (showGrid) drawSkyGrid(camera)
                    if (showObjects) drawMarkers(camera, markers, textMeasurer)
                    else if (pointing.active) drawSkyLabels(camera, markers, textMeasurer)
                    if (app.cosmoscope.link.NotePins.enabled) drawNotePins(camera, app.cosmoscope.link.NotePins.pins, textMeasurer)
                    if (showConstellations) drawConstellations(camera, constellations)
                    if (showSunMoon) drawSkyBodies(camera, sunMoon, textMeasurer)
                }
                if (headset) {
                    val half = size.width / 2f
                    val roll = pointing.rollDeg
                    val cover = SkyPointing.rotationCoverScale(roll.toDouble(), half.toDouble(), size.height.toDouble()).toFloat()
                    for (eye in 0..1) {
                        inset(left = eye * half, top = 0f, right = (1 - eye) * half, bottom = 0f) {
                            clipRect {
                                rotate(roll, center) { scale(cover, center) { drawSky() } }
                                val theaterPic = gallery.skyImage
                                if (theater && theaterPic != null) {
                                    drawRect(Color.Black.copy(alpha = 0.7f))          // the sky stays faintly visible behind the screen
                                    if (depth) theaterPic.drawFlatDepth(this, 0.7f, eye, size.width * 0.006f) else theaterPic.drawFlat(this, 0.7f)
                                }
                                val msg = hud ?: pointing.status ?: if (!pointing.active) "Waiting for location permission and compass…" else null
                                if (msg != null) {
                                    val layout = textMeasurer.measure(msg, TextStyle(color = Color.White, fontSize = 18.sp))
                                    drawText(layout, topLeft = Offset((size.width - layout.size.width) / 2f, size.height * 0.66f))
                                }
                                if (comfort) {
                                    drawRect(androidx.compose.ui.graphics.Brush.radialGradient(
                                        0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.6f),
                                        center = center, radius = hypot(size.width, size.height) / 2f,
                                    ))
                                    drawCircle(Color.White.copy(alpha = 0.7f), 3.dp.toPx(), center)
                                }
                                if (gazeProgress > 0f) {
                                    val r = size.height * 0.05f
                                    drawArc(
                                        Color.White.copy(alpha = 0.9f), -90f, 360f * gazeProgress, false,
                                        topLeft = Offset(size.width / 2f - r, size.height / 2f - r),
                                        size = androidx.compose.ui.geometry.Size(2 * r, 2 * r),
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f),
                                    )
                                }
                                creditText?.let { c ->
                                    val cl = textMeasurer.measure(
                                        c, TextStyle(color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp),
                                        constraints = Constraints(maxWidth = (size.width * 0.55f).toInt()), maxLines = 3,
                                    )
                                    drawText(cl, topLeft = Offset((size.width - cl.size.width) / 2f, size.height * 0.84f))
                                }
                            }
                        }
                    }
                } else drawSky()
            }

            if (!headset) {
                AnimatedVisibility(chromeVisible, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
                    TopBar(hazeState, controller, onSearch = { overlay = Overlay.Search }, onSurveys = { overlay = Overlay.Surveys }, onLayers = { overlay = Overlay.Layers }, onGallery = { overlay = Overlay.Gallery }, onMore = { overlay = Overlay.Settings }, updateAvailable = updateInfo != null)
                }
                AnimatedVisibility(chromeVisible, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
                    BottomPanel(
                        hazeState, camera, state, controller, onCredits = { overlay = Overlay.Credits },
                        selected = selected, isFavorite = selected?.let { places.isFavorite(it) } == true,
                        onToggleFavorite = { selected?.let(places::toggleFavorite) }, onCloseInfo = { selected = null },
                    )
                }
                CreditStrip(state) { overlay = Overlay.Credits }
                if (perfOn && perfText.isNotEmpty()) Text(
                    perfText,
                    Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(start = 8.dp, top = 76.dp)
                        .background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 6.dp, vertical = 2.dp),
                    color = Color(0xFF9CFF9C), fontSize = 11.sp,
                )

                when (overlay) {
                    Overlay.Surveys -> Scrim(onDismiss = { overlay = Overlay.None }, dropDown = true) {
                        SurveyPicker(hazeState, controller) { picked ->
                            overlay = Overlay.None
                            controller.select(picked)
                        }
                    }
                    Overlay.Credits -> Scrim(onDismiss = { overlay = Overlay.None }, dropDown = true) {
                        CreditsPanel(hazeState, ready?.survey)
                    }
                    Overlay.Search -> Scrim(onDismiss = { overlay = Overlay.None }, dropDown = true) {
                        SearchPanel(hazeState, search, places) { picked ->
                            overlay = Overlay.None
                            search.reset()
                            goTo(picked)
                        }
                    }
                    Overlay.Layers -> Scrim(onDismiss = { overlay = Overlay.None }, dropDown = true) {
                        LayersPanel(
                            hazeState, showGrid, showObjects,
                            onGrid = { showGrid = it }, onObjects = { showObjects = it },
                            objectsAvailable = catalogReady,
                            // sunMoon = showSunMoon, onSunMoon = { showSunMoon = it; settings.showSunMoon = it },   // SUNMOON
                            constellations = showConstellations, onConstellations = { showConstellations = it; settings.showConstellations = it },
                            // The person's MuCephei notes, as markers where each note points. Needs MuCephei linked.
                            extra = {
                                val pinProblem = app.cosmoscope.link.NotePins.statusDetails
                                LayerRow(
                                    "My notes (MuCephei)",
                                    if (pinProblem != null) null else app.cosmoscope.link.NotePins.status ?: "Markers where your notes point. Tap one to open the note.",
                                    app.cosmoscope.link.NotePins.enabled, true,
                                ) { app.cosmoscope.link.NotePins.setEnabled(context, it) }
                                if (pinProblem != null) ErrorNote(FriendlyError(app.cosmoscope.link.NotePins.status.orEmpty(), pinProblem), Modifier.padding(horizontal = 20.dp, vertical = 2.dp))
                            },
                        )
                    }
                    Overlay.Settings -> Scrim(onDismiss = { overlay = Overlay.None }, dropDown = true) {
                        MoreSettingsPanel(
                            hazeState,
                            onCredits = { overlay = Overlay.Credits },
                            onLab = { overlay = Overlay.Lab },
                            update = updateInfo, onUpdate = { overlay = Overlay.None; showUpdate = true },
                            pointing = pointing.active, onPointing = onTogglePointing,
                            packs = controller.packs.packs, packBusy = packBusy, packMessage = packMessage,
                            onSavePack = ::savePack, onCancelPack = { packJob?.cancel() }, onDeletePack = { controller.packs.delete(it) },
                            onWallpaper = ::setWallpaper,
                            perfOn = perfOn, onPerf = { perfOn = it; perfText = "" },
                            cameraOn = cameraOn, cameraStatus = cameraStatus, onCamera = onToggleCamera, skyAlpha = skyAlpha, onSkyAlpha = { skyAlpha = it },
                            headset = headset, onHeadset = ::setHeadset,
                            onViewer = { overlay = Overlay.Viewer },
                            autoHide = autoHide, onAutoHide = { autoHide = it; settings.autoHideChrome = it },
                            reduceTransparency = reduceTransparency,
                            onReduceTransparency = { reduceTransparency = it; settings.reduceTransparency = it },
                            wifiOnly = wifiOnly, onWifiOnly = { wifiOnly = it; settings.wifiOnly = it },
                            cacheMb = cacheMb,
                            onCacheMb = { cacheMb = it; settings.cacheMb = it; controller.setCacheLimitMb(it); scope.launch { cacheUsedMb = withContext(Dispatchers.IO) { controller.cacheUsedMb() } } },
                            cacheUsedMb = cacheUsedMb,
                            onClearCache = { scope.launch { withContext(Dispatchers.IO) { controller.clearCache() }; cacheUsedMb = 0 } },
                            linkContent = { app.cosmoscope.link.LinkedAppsSection(view = ::linkViewInfo, captureView = ::captureView) },
                        )
                    }
                    Overlay.Viewer -> Scrim(onDismiss = { overlay = Overlay.None }, dropDown = true) {
                        ViewerPanel(
                            hazeState, lensStrength, eyeShift,
                            onLens = { lensStrength = it; settings.lensStrength = it },
                            onEye = { eyeShift = it; settings.eyeShift = it },
                            profiles = viewerProfiles,
                            onSaveProfile = { name ->
                                viewerProfiles = ViewerProfiles.upsert(viewerProfiles, ViewerProfile(name, lensStrength, eyeShift))
                                settings.viewerProfiles = viewerProfiles
                            },
                            onUseProfile = { p ->
                                lensStrength = p.lensStrength; settings.lensStrength = p.lensStrength
                                eyeShift = p.eyeShift; settings.eyeShift = p.eyeShift
                            },
                            gazeSelect = gazeSelect,
                            onGaze = { gazeSelect = it; settings.gazeSelect = it },
                            comfort = comfort, onComfort = { comfort = it; settings.headsetComfort = it },
                            pictureOpen = gallery.skyImage != null, theater = theater, onTheater = { theater = it }, depth = depth, onDepth = { depth = it },
                        )
                    }
                    Overlay.Lab -> Scrim(onDismiss = { overlay = Overlay.None }, dropDown = true) {
                        LabPanel(hazeState, lab) { overlay = Overlay.None }
                    }
                    Overlay.Gallery -> Scrim(onDismiss = { overlay = Overlay.None }, dropDown = true) {
                        GalleryPanel(hazeState, gallery) { mapper ->
                            overlay = Overlay.None
                            val aspect = if (viewSize.width > 0) viewSize.height.toDouble() / viewSize.width else 1.8
                            val fov = max(mapper.heightDeg, mapper.widthDeg * aspect) * 1.25
                            flight = FlyTo(camera, mapper.center, fov)
                        }
                    }
                    Overlay.None -> Unit
                }
                val chipTop = if (chromeVisible) 72.dp else 16.dp
                PointingChip(
                    hazeState, pointing,
                    top = chipTop + if (gallery.skyImage == null) 12.dp else if (gallery.compareImage != null) 232.dp else 132.dp,
                )
                gallery.skyImage?.let { SkyImageChip(hazeState, it, gallery.compareImage, gallery, chipTop, onHide = gallery::hideSkyImage) }
                ZoomHost(gallery)
                val offered = updateInfo
                if (showUpdate && offered != null && !headset) {
                    UpdateAvailableDialog(
                        updateInfo = offered,
                        forced = UpdateManager.isForced(context, offered),
                        onDismiss = { UpdateManager.snooze(context, offered); showUpdate = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun Scrim(onDismiss: () -> Unit, dropDown: Boolean = true, content: @Composable () -> Unit) {
    // dropDown: the panel hangs under the toolbar and stops above the bottom info card, so it covers neither.
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { onDismiss() } }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(start = 16.dp, end = 16.dp, top = if (dropDown) 80.dp else 16.dp, bottom = if (dropDown) 120.dp else 16.dp),
        contentAlignment = if (dropDown) Alignment.TopCenter else Alignment.Center,
    ) {
        // Taps on empty parts of the panel are absorbed here so they do not reach the dismiss handler above.
        Box(Modifier.pointerInput(Unit) { detectTapGestures { } }) { content() }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.TopBar(
    hazeState: HazeState, controller: SkyController, onSearch: () -> Unit, onSurveys: () -> Unit, onLayers: () -> Unit, onGallery: () -> Unit,
    onMore: () -> Unit, updateAvailable: Boolean,
) {
    Row(
        Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GlassSurface(hazeState, Modifier.weight(1f, fill = false)) {
            Row(
                Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 8.dp),   // large font sizes: scrolls instead of clipping
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    "Search",
                    Modifier.clickable(role = Role.Button, onClickLabel = "Search for an object", onClick = onSearch)
                        .padding(horizontal = 6.dp, vertical = 12.dp),
                    color = CosmosColors.Accent, fontSize = 15.sp, maxLines = 1, softWrap = false,
                )
                Text(
                    "${controller.current.label}  ▾",
                    Modifier.widthIn(max = 140.dp).clickable(role = Role.Button, onClickLabel = "Choose survey", onClick = onSurveys)
                        .padding(horizontal = 6.dp, vertical = 12.dp),
                    color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "Layers",
                    Modifier.clickable(role = Role.Button, onClickLabel = "Choose what is drawn on the sky", onClick = onLayers)
                        .padding(horizontal = 6.dp, vertical = 12.dp),
                    color = CosmosColors.Accent, fontSize = 15.sp, maxLines = 1, softWrap = false,
                )
                Text(
                    "Gallery",
                    Modifier.clickable(role = Role.Button, onClickLabel = "Browse NASA and ESA images", onClick = onGallery)
                        .padding(horizontal = 6.dp, vertical = 12.dp),
                    color = CosmosColors.Accent, fontSize = 15.sp, maxLines = 1, softWrap = false,
                )
            }
        }
        // Only the words above scroll. This arrow sits outside them, so it is always on screen, however narrow the phone or large the text.
        GlassSurface(hazeState, Modifier.size(48.dp), shape = CircleShape) {
            Box(
                Modifier.fillMaxSize().clickable(
                    role = Role.Button,
                    onClickLabel = if (updateAvailable) "More: tools, view modes, settings and credits. An update is available." else "More: tools, view modes, settings and credits",
                    onClick = onMore,
                ),
            ) {
                ChevronDown(CosmosColors.Accent, Modifier.align(Alignment.Center))
                if (updateAvailable) {
                    Box(Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 9.dp).size(9.dp).clip(CircleShape).background(CosmosColors.Accent))
                }
            }
        }
    }
}

/** A small downward arrowhead, drawn rather than typed, so it never depends on a font. */
@Composable
private fun ChevronDown(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(width = 16.dp, height = 10.dp)) {
        val sw = 2.4.dp.toPx()
        val path = Path().apply {
            moveTo(sw / 2f, sw / 2f)
            lineTo(size.width / 2f, size.height - sw / 2f)
            lineTo(size.width - sw / 2f, sw / 2f)
        }
        drawPath(path, color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.BottomPanel(
    hazeState: HazeState, camera: SkyCamera, state: SurveyState, controller: SkyController, onCredits: () -> Unit,
    selected: ResolvedObject?, isFavorite: Boolean, onToggleFavorite: () -> Unit, onCloseInfo: () -> Unit,
) {
    GlassSurface(
        hazeState,
        Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 56.dp)
            .widthIn(max = 560.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            if (selected != null) InfoSection(selected, isFavorite, onToggleFavorite, onCloseInfo)
            Text("RA %.2f°  Dec %.2f°  ·  FOV %.2f°".format(camera.raDeg, camera.decDeg, camera.fovDeg), color = Color.White, fontSize = 13.sp, maxLines = 1)
            when (state) {
                SurveyState.Loading -> Status("Loading survey…")
                is SurveyState.Failed -> {
                    ErrorNote(Friendly.explain(state.message, "Couldn't load this survey."), Modifier.padding(top = 4.dp), fontSize = 12.sp)
                    Text("Retry", Modifier.clickable(role = Role.Button, onClick = controller::retry).padding(vertical = 8.dp),
                        color = CosmosColors.Accent, fontSize = 13.sp)
                }
                is SurveyState.Ready -> {
                    if (state.usingCachedProperties) Status("Offline: using saved survey info")
                    if (controller.networkTrouble) Status(NetworkGate.blockedReason()?.let { Friendly.explain(it).message + " Showing saved imagery." } ?: "Network trouble: showing saved imagery")
                }
            }
        }
    }
}

@Composable
private fun Status(text: String) =
    Text(text, color = Color(0xFFFFD27A), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))

@Composable
private fun SurveyPicker(hazeState: HazeState, controller: SkyController, onPick: (app.cosmoscope.sky.CuratedSurvey) -> Unit) {
    GlassSurface(hazeState, Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            Text("Imagery survey", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
            for (s in CuratedSurveys.all) {
                Column(
                    Modifier.fillMaxWidth()
                        .clickable(role = Role.Button, onClickLabel = "Use ${s.label}") { onPick(s) }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    Text(s.label + if (s == controller.current) "  ✓" else "", color = Color.White, fontSize = 16.sp)
                    Text(s.blurb, color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun CreditsPanel(hazeState: HazeState, survey: HipsSurvey?) {
    GlassSurface(hazeState, Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
        Column(
            Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Credits & license", color = Color.White, fontSize = 18.sp)
            if (survey == null) {
                Text("No survey loaded yet.", color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
            } else {
                val c = survey.credit
                Field("Survey", c.title)
                Field("Original data", c.obsCopyright)
                Field("Copyright page", c.obsCopyrightUrl)
                Field("HiPS tiles", c.hipsCopyright)
                Field("HiPS license", c.hipsLicense)
                Field("Acknowledgement", c.acknowledgement)
                Field("Built by", c.creator)
                Field("Identifier", survey.id)
                Text(
                    if (c.isComplete) "Shown exactly as stated by the survey. Review the terms before any reuse or export."
                    else "This survey states no credit of its own. Treat it as NOT cleared for reuse or export.",
                    color = Color(0xFFFFD27A), fontSize = 12.sp,
                )
            }
            Field(
                "Cosmoscope",
                "Copyright 2026 Mohammad Salih. Licensed under the Apache License, Version 2.0 (apache.org/licenses/LICENSE-2.0). " +
                        "Source code: github.com/mohammadsalih0/Cosmoscope. The licence covers the app's code only; the data and imagery below keep their own licences.",
            )
            Field(
                "Object catalogue",
                "Contains OpenNGC by Mattia Verga, licensed CC BY-SA 4.0 (creativecommons.org/licenses/by-sa/4.0). " +
                        "Source: github.com/mattiaverga/OpenNGC. Converted only for in-app search; the data stays under the same licence.",
            )
            Field(
                "Constellation lines",
                "From the celestial_data project (github.com/dieghernan/celestial_data), Copyright (c) 2023, Olaf Frohn & Diego Hernangómez, " +
                        "derived from d3-celestial by Olaf Frohn. Licensed under the BSD 3-Clause licence (full text below). Sun, Moon and planet positions are computed on the phone (Meeus; Astronomical Almanac low-precision series; JPL approximate Keplerian elements, E.M. Standish and J.G. Williams).",
            )
            LicenseText("Constellation data licence (BSD-3-Clause)", "licenses/celestial_data-BSD-3-Clause.txt")
            Field(
                "OpenNGC data sources",
                "This research has made use of the NASA/IPAC Extragalactic Database (NED), which is operated by the Jet Propulsion " +
                        "Laboratory, California Institute of Technology, under contract with the National Aeronautics and Space Administration. " +
                        "We acknowledge the usage of the HyperLeda database (http://leda.univ-lyon1.fr). " +
                        "This research has made use of the SIMBAD database, operated at CDS, Strasbourg, France.",
            )
            Field(
                "NASA Image and Video Library",
                "Gallery images come from NASA's image library (images.nasa.gov) and the ESA/Webb and ESA/Hubble archives (esawebb.org, esahubble.org). Credit lines are shown as the " +
                        "sources record them; images with third-party or missing credit are flagged and are not cleared for reuse or export. " +
                        "What you search for is sent to NASA, and ESA lists are fetched from ESA, only when you tap.",
            )
            Field(
                "Online name lookup",
                "Optional online searches use the CDS Sesame name resolver (SIMBAD, NED) through public mirrors at CfA Harvard and IDIA. " +
                        "The text you search for is sent to them only when you ask.",
            )
        }
    }
}

@Composable
private fun Field(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Column {
        Text(label, color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
        Text(value, color = Color.White, fontSize = 14.sp)
    }
}

/** A licence text shipped as an app asset, shown in full (small type) under a label. Shows nothing if the asset cannot be read. */
@Composable
private fun LicenseText(label: String, assetPath: String) {
    val context = LocalContext.current
    val text = remember(assetPath) {
        try { context.assets.open(assetPath).bufferedReader().use { it.readText() } } catch (e: java.io.IOException) { null }
    } ?: return
    Column {
        Text(label, color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
        Text(text, color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
    }
}

@Composable
private fun InfoSection(o: ResolvedObject, isFavorite: Boolean, onToggleFavorite: () -> Unit, onClose: () -> Unit) {
    Column(Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(o.name, color = Color.White, fontSize = 20.sp)
        Text(o.subtitle(), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
        Text("RA ${CoordFormat.ra(o.raDeg)}   Dec ${CoordFormat.dec(o.decDeg)}", color = Color.White, fontSize = 13.sp)
        val facts = listOfNotNull(
            o.sizeArcmin?.let { "Size %.1f\u2032".format(it) },
            o.magnitude?.let { "Magnitude %.1f".format(it) },
        ).joinToString("  ·  ")
        if (facts.isNotEmpty()) Text(facts, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
        val also = o.aliases.filter { it != o.name }.take(5).joinToString(", ")
        if (also.isNotEmpty()) Text("Also known as: $also", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (isFavorite) "★ Saved" else "☆ Save",
                Modifier.clickable(role = Role.Button, onClickLabel = if (isFavorite) "Remove from favourites" else "Add to favourites", onClick = onToggleFavorite)
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                color = CosmosColors.Accent, fontSize = 14.sp,
            )
            app.cosmoscope.link.SaveToNotebookAction(o)
            Text(
                "Close",
                Modifier.clickable(role = Role.Button, onClickLabel = "Close object info", onClick = onClose)
                    .padding(vertical = 8.dp, horizontal = 12.dp),
                color = CosmosColors.Accent, fontSize = 14.sp,
            )
        }
        // Ask MuCephei's AI about the object; the answer streams into its own labelled panel (only when MuCephei is linked).
        app.cosmoscope.link.AskAiPanel(o)
    }
}

/** What is drawn on the sky: only things that appear in the picture. Settings and view modes live in [MoreSettingsPanel]. */
@Composable
private fun LayersPanel(
    hazeState: HazeState, grid: Boolean, objects: Boolean,
    onGrid: (Boolean) -> Unit, onObjects: (Boolean) -> Unit, objectsAvailable: Boolean,
    // sunMoon: Boolean, onSunMoon: (Boolean) -> Unit,   // SUNMOON
    constellations: Boolean, onConstellations: (Boolean) -> Unit,
    extra: @Composable () -> Unit = {},
) {
    GlassSurface(hazeState, Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
            SectionHeader("Layers on the sky")
            LayerRow("Coordinate grid", null, grid, true, onGrid)
            LayerRow("Catalogue objects", if (objectsAvailable) null else "Loading the catalogue\u2026", objects, objectsAvailable, onObjects)
            LayerRow("Constellation lines", null, constellations, true, onConstellations)
            extra()
            // SUNMOON
            // LayerRow(
            // "Sun, Moon and planets",
            // "Where they are now, from your phone's clock (Moon up to about 1\u00b0 off from the ground; planets within about 0.1\u00b0). Never look at the Sun through a phone or headset.",
            // sunMoon, true, onSunMoon,
            // )
        }
    }
}

/** View modes, display and data settings, and credits. */
@Composable
private fun MoreSettingsPanel(
    hazeState: HazeState, onCredits: () -> Unit, onLab: () -> Unit,
    update: UpdateInfo?, onUpdate: () -> Unit,
    pointing: Boolean, onPointing: (Boolean) -> Unit,
    packs: List<app.cosmoscope.core.packs.PackRecord>, packBusy: String?, packMessage: FriendlyError?,
    onSavePack: () -> Unit, onCancelPack: () -> Unit, onDeletePack: (String) -> Unit,
    onWallpaper: () -> Unit,
    perfOn: Boolean, onPerf: (Boolean) -> Unit,
    cameraOn: Boolean, cameraStatus: FriendlyError?, onCamera: (Boolean) -> Unit, skyAlpha: Float, onSkyAlpha: (Float) -> Unit,
    headset: Boolean, onHeadset: (Boolean) -> Unit, onViewer: () -> Unit,
    autoHide: Boolean, onAutoHide: (Boolean) -> Unit,
    reduceTransparency: Boolean, onReduceTransparency: (Boolean) -> Unit,
    wifiOnly: Boolean, onWifiOnly: (Boolean) -> Unit,
    cacheMb: Int, onCacheMb: (Int) -> Unit, cacheUsedMb: Int, onClearCache: () -> Unit,
    linkContent: @Composable () -> Unit = {},
) {
    GlassSurface(hazeState, Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
            if (update != null) {
                SectionHeader("Update")
                Text("Version ${update.versionName} is available.", Modifier.padding(horizontal = 20.dp), color = Color.White, fontSize = 14.sp)
                Text(
                    "See what's new",
                    Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Show the available update", onClick = onUpdate)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    color = CosmosColors.Accent, fontSize = 15.sp,
                )
            }
            SectionHeader("Tools")
            Text(
                "Colorizer Lab",
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open the colorizer lab", onClick = onLab).padding(horizontal = 20.dp, vertical = 14.dp),
                color = CosmosColors.Accent, fontSize = 15.sp,
            )
            SectionHeader("View modes")
            LayerRow("Point at the sky", null, pointing, true, onPointing)
            LayerRow("Camera behind sky", if (cameraStatus == null && cameraOn) "Portrait only. Picture is not saved." else null, cameraOn, true, onCamera)
            cameraStatus?.let { ErrorNote(it, Modifier.padding(horizontal = 20.dp, vertical = 2.dp)) }
            if (cameraOn) androidx.compose.material3.Slider(
                skyAlpha, onSkyAlpha, valueRange = 0.15f..1f,
                modifier = Modifier.padding(horizontal = 20.dp).semantics { contentDescription = "Sky opacity" },
            )
            LayerRow("Headset mode", "Press Back to leave.", headset, true, onHeadset)
            Text(
                "Headset settings",
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open headset viewer settings", onClick = onViewer).padding(horizontal = 20.dp, vertical = 10.dp),
                color = CosmosColors.Accent, fontSize = 14.sp,
            )
            SectionHeader("Display")
            LayerRow("Auto-hide toolbar", "Tap empty sky to show or hide.", autoHide, true, onAutoHide)
            LayerRow("Reduce transparency", null, reduceTransparency, true, onReduceTransparency)
            LayerRow("Show performance", "Frame times while the sky moves.", perfOn, true, onPerf)
            SectionHeader("Data")
            LayerRow("Wi-Fi only", null, wifiOnly, true, onWifiOnly)
            CacheSizePicker(cacheMb, cacheUsedMb, onCacheMb)
            Text(
                "Delete saved tiles",
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Delete all saved sky tiles", onClick = onClearCache).padding(horizontal = 20.dp, vertical = 10.dp),
                color = CosmosColors.Accent, fontSize = 14.sp,
            )
            SectionHeader("Offline areas")
            Text(
                packBusy ?: "Save this view",
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = if (packBusy == null) "Save this part of the sky for offline use" else "Cancel saving", onClick = if (packBusy == null) onSavePack else onCancelPack)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                color = CosmosColors.Accent, fontSize = 14.sp,
            )
            if (packBusy != null) Text("Tap to cancel", Modifier.padding(horizontal = 20.dp), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            packMessage?.let {
                // "Saved." and "Cancelled." are results, not problems.
                val ok = it.message == "Saved." || it.message == "Cancelled."
                ErrorNote(it, Modifier.padding(horizontal = 20.dp, vertical = 2.dp), color = if (ok) Color.White.copy(alpha = 0.8f) else CosmosColors.Warn)
            }
            packs.forEach { p ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                    Text(p.name, color = Color.White, fontSize = 14.sp)
                    Text("${p.tileCount} tiles, ${(p.bytes / 1_000_000).coerceAtLeast(1)} MB \u00b7 ${p.creditLine} \u00b7 licence: ${p.licence}", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                    Text(
                        "Delete",
                        Modifier.clickable(role = Role.Button, onClickLabel = "Delete saved area ${p.name}") { onDeletePack(p.id) }.padding(vertical = 6.dp),
                        color = CosmosColors.Accent, fontSize = 13.sp,
                    )
                }
            }
            SectionHeader("Wallpaper")
            Text(
                "Use this view as live wallpaper",
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Set the current sky view as a live wallpaper", onClick = onWallpaper).padding(horizontal = 20.dp, vertical = 10.dp),
                color = CosmosColors.Accent, fontSize = 14.sp,
            )
            linkContent()
            AboutSection()
            SectionHeader("Credits & licenses")
            Text(
                "Survey, catalogue and image credits",
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Show credits and licenses", onClick = onCredits).padding(horizontal = 20.dp, vertical = 14.dp),
                color = CosmosColors.Accent, fontSize = 15.sp,
            )
        }
    }
}

/** Repository shown in the About section. */
private const val REPO_URL = "https://github.com/mohammadsalih0/Cosmoscope"

/** What the app is, which version is installed (read from the system's package information), and where the code lives. */
@Composable
private fun AboutSection() {
    val context = LocalContext.current
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val version = remember {
        try { context.packageManager.getPackageInfo(context.packageName, 0).versionName } catch (e: Exception) { null } ?: "unknown"
    }
    SectionHeader("About")
    Text(
        "Cosmoscope is a sky viewer: fly across real survey imagery of the whole sky, find objects by name, and look at NASA and ESA pictures placed where they belong.",
        Modifier.padding(horizontal = 20.dp, vertical = 4.dp), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp,
    )
    Text("Version $version", Modifier.padding(horizontal = 20.dp, vertical = 2.dp), color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
    Text(
        REPO_URL,
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = "Open the Cosmoscope repository in the browser") {
                try { uriHandler.openUri(REPO_URL) } catch (e: Exception) { /* no browser installed: nothing to open */ }
            }
            .padding(horizontal = 20.dp, vertical = 8.dp),
        color = CosmosColors.Accent, fontSize = 13.sp,
    )
}

/** Saved-tile size: presets that wrap onto several lines (never cut off) plus a typed-in size. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CacheSizePicker(cacheMb: Int, usedMb: Int, onCacheMb: (Int) -> Unit) {
    val isCustom = cacheMb !in CACHE_CHOICES_MB
    var editing by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    fun sizeLabel(mb: Int) = if (mb >= 1024 && mb % 1024 == 0) "${mb / 1024} GB" else "$mb MB"
    Text("Saved tiles: $usedMb MB used, limit ${sizeLabel(cacheMb)}", Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 6.dp), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
    androidx.compose.foundation.layout.FlowRow(
        Modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        @Composable fun chip(label: String, selected: Boolean, description: String, onClick: () -> Unit) = Text(
            label,
            Modifier.clip(RoundedCornerShape(16.dp))
                .background(if (selected) CosmosColors.Accent.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.08f))
                .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            color = Color.White, fontSize = 13.sp, maxLines = 1, softWrap = false,
        )
        CACHE_CHOICES_MB.forEach { mb -> chip(sizeLabel(mb), mb == cacheMb, "Limit saved tiles to ${sizeLabel(mb)}") { editing = false; onCacheMb(mb) } }
        chip(if (isCustom) "Custom: ${sizeLabel(cacheMb)}" else "Custom", isCustom || editing, "Type a custom limit") { editing = !editing; if (editing) text = cacheMb.toString() }
    }
    if (editing) {
        val value = text.toIntOrNull()
        val valid = value != null && value in CACHE_MIN_CUSTOM_MB..CACHE_MAX_CUSTOM_MB
        Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.OutlinedTextField(
                text, { t -> text = t.filter { it.isDigit() }.take(6) },
                Modifier.weight(1f),
                singleLine = true,
                label = { Text("Limit in MB ($CACHE_MIN_CUSTOM_MB\u2013$CACHE_MAX_CUSTOM_MB)") },
                isError = text.isNotEmpty() && !valid,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
            )
            Text(
                "Set",
                Modifier.clickable(enabled = valid, role = Role.Button, onClickLabel = "Apply the custom limit") { onCacheMb(value!!); editing = false }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                color = if (valid) CosmosColors.Accent else Color.White.copy(alpha = 0.3f), fontSize = 15.sp,
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text.uppercase(),
        Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp).semantics { heading() },
        color = CosmosColors.Accent.copy(alpha = 0.9f), fontSize = 12.sp, letterSpacing = 1.sp,
    )
}

@Composable
private fun LayerRow(title: String, subtitle: String?, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 16.sp)
            if (subtitle != null) Text(subtitle, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
        }
        Switch(
            checked = checked, onCheckedChange = onChange, enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = CosmosColors.Accent),
        )
    }
}

/** Glass strip under the top bar while a gallery picture is shown on the sky: title, Hide, and an opacity slider. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.SkyImageChip(
    hazeState: HazeState, image: app.cosmoscope.sky.SkyImageOverlay, other: app.cosmoscope.sky.SkyImageOverlay?,
    gallery: app.cosmoscope.gallery.GalleryController, top: androidx.compose.ui.unit.Dp, onHide: () -> Unit,
) {
    GlassSurface(
        hazeState,
        Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(top = top, start = 16.dp, end = 16.dp).fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(image.title, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(
                    "Hide",
                    Modifier.clickable(role = Role.Button, onClickLabel = "Hide the picture", onClick = onHide).padding(horizontal = 10.dp, vertical = 10.dp),
                    color = CosmosColors.Accent, fontSize = 13.sp, maxLines = 1, softWrap = false,
                )
            }
            Text(
                (if (other != null) "Left: " else "") + (image.credit?.let { "Credit: $it" } ?: "Credit not recorded for this picture. Check the source before reuse."),
                color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (other != null) {
                Text("Right: ${other.title}", color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    other.credit?.let { "Credit: $it" } ?: "Credit not recorded for this picture. Check the source before reuse.",
                    color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Divider", Modifier.widthIn(min = 96.dp), color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, maxLines = 1, softWrap = false)
                    Slider(
                        gallery.compareSplit, { gallery.compareSplit = it },
                        Modifier.weight(1f).semantics { contentDescription = "Comparison divider"; stateDescription = "${(gallery.compareSplit * 100).roundToInt()} percent" },
                        valueRange = 0f..1f,
                    )
                }
                Text(
                    "Stop comparing",
                    Modifier.clickable(role = Role.Button, onClickLabel = "Stop comparing and keep the first picture", onClick = gallery::stopComparing).padding(vertical = 8.dp),
                    color = CosmosColors.Accent, fontSize = 13.sp,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Opacity ${(image.alpha * 100).roundToInt()}%", Modifier.widthIn(min = 96.dp), color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, maxLines = 1, softWrap = false)
                Slider(
                    image.alpha.coerceIn(0.05f, 1f), { image.alpha = it; other?.alpha = it },
                    Modifier.weight(1f).semantics { contentDescription = "Picture opacity"; stateDescription = "${(image.alpha * 100).roundToInt()} percent" },
                    valueRange = 0.05f..1f,
                )
            }
        }
    }
}

/** Small glass strip while "Point at the sky" is on, or when it could not start. Dragging the sky also turns it off. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.PointingChip(hazeState: HazeState, pointing: SkyPointingController, top: androidx.compose.ui.unit.Dp) {
    val text = pointing.status ?: if (pointing.active) CompassHint.line(pointing.accuracy) else return
    GlassSurface(
        hazeState,
        Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(top = top, start = 16.dp, end = 16.dp),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.padding(vertical = 10.dp), color = Color.White, fontSize = 13.sp)
            if (pointing.status != null) {
                Text(
                    "  OK",
                    Modifier.clickable(role = Role.Button, onClickLabel = "Dismiss message", onClick = pointing::clearStatus).padding(8.dp),
                    color = CosmosColors.Accent, fontSize = 13.sp,
                )
            }
        }
    }
}

/** The survey's credit line: always on screen (not part of the auto-hide), small, bottom-left, tap for the full Credits panel. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.CreditStrip(state: SurveyState, onCredits: () -> Unit) {
    val ready = state as? SurveyState.Ready ?: return
    Text(
        ready.survey.credit.creditLine(),
        Modifier.align(Alignment.BottomStart).windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(start = 12.dp, bottom = 8.dp).widthIn(max = 300.dp)
            .clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.35f))
            .clickable(role = Role.Button, onClickLabel = "Show credits", onClick = onCredits)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        color = Color.White.copy(alpha = 0.8f), fontSize = 10.sp, lineHeight = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
    )
}