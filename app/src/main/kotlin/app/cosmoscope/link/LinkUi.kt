package app.cosmoscope.link

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cosmoscope.core.catalog.ResolvedObject
import app.cosmoscope.core.sky.CoordFormat
import app.cosmoscope.core.sky.FlyTarget
import app.cosmoscope.search.typeLabel
import app.cosmoscope.ui.theme.CosmosColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** What the sky is showing right now, as far as a note or a wallpaper needs to know. */
data class ViewInfo(
    val raDeg: Double, val decDeg: Double, val fovDeg: Double,
    val surveyTitle: String, val creditLine: String, val creditStated: Boolean, val licence: String?, val creditUrl: String?,
)

private val Dim = Color.White.copy(alpha = 0.6f)

/** Link state, refreshed whenever [refresh] changes. Null while it is being checked. */
@Composable
internal fun rememberLinkState(refresh: Int): MuCepheiClient.State? {
    val context = LocalContext.current
    var state by remember { mutableStateOf<MuCepheiClient.State?>(null) }
    LaunchedEffect(refresh) { state = withContext(Dispatchers.IO) { MuCepheiClient.stateCached(context) } }
    return state
}

/**
 * The "MuCephei notebook" block in the \u25BE menu. Always offers Link an app; once linked, also saving the current view
 * to the notebook and using it as MuCephei's wallpaper.
 */
@Composable
fun LinkedAppsSection(view: () -> ViewInfo?, captureView: () -> Bitmap?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<app.cosmoscope.errors.FriendlyError?>(null) }
    val state = rememberLinkState(refresh)

    Text(
        "NOTEBOOK",
        Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp).semantics { heading() },
        color = CosmosColors.Accent.copy(alpha = 0.9f), fontSize = 12.sp, letterSpacing = 1.sp,
    )
    Text(
        "Link an app" + when (state) { MuCepheiClient.State.LINKED -> "  \u00b7  MuCephei linked"; else -> "" },
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Link Cosmoscope with another app") { dialog = true }.padding(horizontal = 20.dp, vertical = 10.dp),
        color = CosmosColors.Accent, fontSize = 14.sp,
    )
    if (state == MuCepheiClient.State.LINKED) {
        Text(
            "Save this view to MuCephei",
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Save this view as a private note in MuCephei") {
                val v = view() ?: run { message = app.cosmoscope.errors.FriendlyError("The sky is not ready yet."); return@clickable }
                val bmp = captureView()   // taken here, on the main thread, like the wallpaper picture
                message = app.cosmoscope.errors.FriendlyError("Saving\u2026")
                scope.launch {
                    val o = withContext(Dispatchers.IO) { saveViewNote(context, v, bmp) }
                    message = describeOutcome(o, "Saved to MuCephei (Observing log, private)", end = ".")
                }
            }.padding(horizontal = 20.dp, vertical = 10.dp),
            color = CosmosColors.Accent, fontSize = 14.sp,
        )
        val v = view()
        val canWallpaper = v?.creditStated == true
        Text(
            "Use this view as MuCephei's wallpaper",
            Modifier.fillMaxWidth().clickable(role = Role.Button, enabled = canWallpaper, onClickLabel = "Send this view to MuCephei as its wallpaper") {
                val vi = view() ?: return@clickable
                val bmp = captureView()
                message = if (bmp == null) app.cosmoscope.errors.FriendlyError("The sky is not ready yet.")
                else if (MuCepheiSender.sendWallpaper(context, bmp, MuCepheiSender.Credit(
                        title = "${vi.surveyTitle}, field ${String.format(Locale.ROOT, "%.1f", vi.fovDeg)}\u00b0 at ${CoordFormat.ra(vi.raDeg)} ${CoordFormat.dec(vi.decDeg)}",
                        credit = vi.creditLine, licence = vi.licence, url = vi.creditUrl, status = "stated",
                        modified = true, modificationNote = "Cropped to the view on screen",
                    ))) null else app.cosmoscope.errors.FriendlyError("MuCephei couldn't be opened. Check that it is installed.")
            }.padding(horizontal = 20.dp, vertical = 10.dp),
            color = if (canWallpaper) CosmosColors.Accent else Dim, fontSize = 14.sp,
        )
        if (!canWallpaper) Text("This survey states no credit, so its pictures are not offered as a wallpaper.", Modifier.padding(horizontal = 20.dp), color = Dim, fontSize = 12.sp)
    }
    message?.let { app.cosmoscope.ui.glass.ErrorNote(it, Modifier.padding(horizontal = 20.dp, vertical = 2.dp), color = if (it.details != null) CosmosColors.Warn else Color.White.copy(alpha = 0.8f)) }

    if (dialog) LinkAnAppDialog(onDismiss = { dialog = false; refresh++ })
}

/** Run off the main thread. Returns the reply from MuCephei. */
private fun saveViewNote(context: android.content.Context, v: ViewInfo, picture: Bitmap?): NotePicture.Outcome {
    val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date())
    val text = buildString {
        appendLine("${v.surveyTitle}, field ${String.format(Locale.ROOT, "%.2f", v.fovDeg)}\u00b0")
        appendLine("RA ${CoordFormat.ra(v.raDeg)}   Dec ${CoordFormat.dec(v.decDeg)}  (ICRS J2000)")
        appendLine(v.creditLine)
        appendLine("Saved from Cosmoscope on $stamp")
        appendLine()
        append("[Show on sky](${MuCepheiClient.skyLink(v.raDeg, v.decDeg, v.fovDeg, null)})")
    }
    return NotePicture.createNote(context, picture, viewAlt(v), viewStamp(v), UUID.randomUUID().toString(), "Sky view $stamp", text, listOf("observing"))
}

/** What a screen reader says for the picture of the sky that goes with a note. MuCephei trims it to 300 characters. */
private fun viewAlt(v: ViewInfo?): String =
    if (v == null) "Picture of the sky as it was shown in Cosmoscope"
    else "Sky view: ${v.surveyTitle}, field ${String.format(Locale.ROOT, "%.1f", v.fovDeg)}\u00b0 at RA ${CoordFormat.ra(v.raDeg)}, Dec ${CoordFormat.dec(v.decDeg)}"

/** The credit and licence printed onto the picture itself. Null when the survey gives neither. */
private fun viewStamp(v: ViewInfo?): String? {
    if (v == null) return null
    val credit = v.creditLine.trim()
    val licence = v.licence?.trim()?.takeIf { it.isNotEmpty() && !credit.contains(it, ignoreCase = true) }?.let { "Licence: $it" }
    return listOfNotNull(credit.takeIf { it.isNotEmpty() }, licence).joinToString(" \u00b7 ").ifEmpty { null }
}

/** [okText] plus, when a picture was involved, whether it went along. [end] is added after the whole sentence. A failure comes back in plain words. */
private fun describeOutcome(o: NotePicture.Outcome, okText: String, end: String = ""): app.cosmoscope.errors.FriendlyError = when (val r = o.reply) {
    is MuCepheiClient.Reply.Ok -> app.cosmoscope.errors.FriendlyError(okText + (NotePicture.phrase(o.picture)?.let { ", $it" } ?: "") + end)
    is MuCepheiClient.Reply.Fail -> linkProblem(r)
}

/** "Save to notebook" for the object info card. Shows nothing unless MuCephei is linked. */
@Composable
fun SaveToNotebookAction(o: ResolvedObject) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = rememberLinkState(0)
    if (state != MuCepheiClient.State.LINKED) return
    val viewCapture = LocalViewCapture.current
    var label by remember(o.name) { mutableStateOf("Save to notebook") }
    var problem by remember(o.name) { mutableStateOf<app.cosmoscope.errors.FriendlyError?>(null) }
    Column {
        Text(
            label,
            Modifier.clickable(role = Role.Button, onClickLabel = "Save ${o.name} as a private note in MuCephei") {
                // The picture is the sky as it is on screen now, taken here on the main thread.
                val vi = viewCapture.view()
                val bmp = viewCapture.capture()
                label = "Saving\u2026"; problem = null
                scope.launch {
                    val r = withContext(Dispatchers.IO) {
                        NotePicture.createNote(context, bmp, viewAlt(vi), viewStamp(vi), UUID.randomUUID().toString(), o.name, objectNote(o), listOf("observing", o.name.replace(' ', '-')))
                    }
                    val d = describeOutcome(r, "Saved to notebook \u2713")
                    if (r.reply is MuCepheiClient.Reply.Ok) label = d.message else { label = "Save to notebook"; problem = d }
                }
            }.padding(vertical = 8.dp, horizontal = 12.dp),
            color = CosmosColors.Accent, fontSize = 14.sp,
        )
        problem?.let { app.cosmoscope.ui.glass.ErrorNote(it, Modifier.padding(horizontal = 12.dp)) }
    }
}

private fun objectNote(o: ResolvedObject): String {
    val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date())
    return buildString {
        appendLine(listOfNotNull(o.name, o.type?.let { "(${typeLabel(it)})" }).joinToString(" "))
        o.aliases.filter { it != o.name }.take(5).takeIf { it.isNotEmpty() }?.let { appendLine("Also known as: ${it.joinToString(", ")}") }
        appendLine("RA ${CoordFormat.ra(o.raDeg)}   Dec ${CoordFormat.dec(o.decDeg)}  (ICRS J2000)")
        val facts = listOfNotNull(o.sizeArcmin?.let { "Size " + String.format(Locale.ROOT, "%.1f", it) + "\u2032" }, o.magnitude?.let { "Magnitude " + String.format(Locale.ROOT, "%.1f", it) }).joinToString("  \u00b7  ")
        if (facts.isNotEmpty()) appendLine(facts)
        appendLine("Catalogue: ${o.source} (CC BY-SA 4.0)")
        appendLine("Saved from Cosmoscope on $stamp")
        appendLine()
        append("[Show on sky](${MuCepheiClient.skyLink(o.raDeg, o.decDeg, FlyTarget.fovForSizeArcmin(o.sizeArcmin), o.name)})")
    }
}

/** "Use as MuCephei wallpaper" for a gallery picture. Only for pictures whose credit is not marked as needing review. */
@Composable
fun GalleryWallpaperAction(title: String, bitmap: Bitmap?, credit: MuCepheiSender.Credit?) {
    val context = LocalContext.current
    val state = rememberLinkState(0)
    if (state != MuCepheiClient.State.LINKED || credit == null || bitmap == null) return
    var message by remember(title) { mutableStateOf<app.cosmoscope.errors.FriendlyError?>(null) }
    Text(
        "Use as MuCephei wallpaper",
        Modifier.clickable(role = Role.Button, onClickLabel = "Send this picture to MuCephei as its wallpaper") {
            message = if (MuCepheiSender.sendWallpaper(context, bitmap, credit)) null else app.cosmoscope.errors.FriendlyError("MuCephei couldn't be opened. Check that it is installed.")
        }.padding(horizontal = 12.dp, vertical = 10.dp),
        color = CosmosColors.Accent, fontSize = 14.sp,
    )
    message?.let { app.cosmoscope.ui.glass.ErrorNote(it, Modifier.padding(horizontal = 12.dp), color = Dim, fontSize = 12.sp) }
}

/** Link an app: shows the state and does the pairing. Today the only partner is MuCephei. */
@Composable
fun LinkAnAppDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val pkg = LinkConstants.MUCEPHEI_PKG
    var tick by remember { mutableIntStateOf(0) }
    val installed = remember(tick) { LinkSecurity.isInstalled(context, pkg) }
    val state = rememberLinkState(tick)
    val sameKey = remember(tick) { installed && LinkSecurity.sameSigner(context, context.packageName, pkg) }
    val code = remember(tick) { if (installed && !sameKey) LinkSecurity.pairingCode(context, context.packageName, pkg) else null }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        // The person confirmed in MuCephei: record the other direction here.
        if (res.resultCode == Activity.RESULT_OK) LinkGrants.link(context, pkg, LinkConstants.DEFAULT_PARTNER_SCOPES)
        MuCepheiClient.invalidate()
        tick++
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0B1020),
        title = { Text("Link an app", color = Color.White) },
        text = {
            Column {
                Text("MuCephei \u00b7 notebook", color = Dim, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                when {
                    !installed -> {
                        Text("MuCephei is not installed on this phone.", color = Color.White, fontSize = 14.sp)
                        Text("Save what you see in the sky into notes, and use your pictures as its wallpaper.", color = Dim, fontSize = 12.sp)
                    }
                    state == MuCepheiClient.State.LINKED -> {
                        Text("Linked with MuCephei.", color = Color.White, fontSize = 14.sp)
                        Spacer(Modifier.height(4.dp))
                        Text("MuCephei may:", color = Dim, fontSize = 12.sp)
                        LinkConstants.DEFAULT_PARTNER_SCOPES.forEach { Text("\u2022 " + (LinkConstants.SCOPE_WORDS[it] ?: it), color = Dim, fontSize = 12.sp) }
                        Spacer(Modifier.height(4.dp))
                        Text("It cannot change anything in Cosmoscope or open screens here.", color = Dim, fontSize = 12.sp)
                    }
                    state == null -> Text("Checking\u2026", color = Dim, fontSize = 13.sp)
                    else -> {
                        Text("MuCephei is installed but not linked.", color = Color.White, fontSize = 14.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (sameKey) "Both apps are signed by the same key, so this takes one tap."
                            else "The apps are signed by different keys, so you will compare this code once: $code",
                            color = Dim, fontSize = 12.sp,
                        )
                    }
                }
            }
        },
        confirmButton = {
            when {
                !installed -> TextButton(onClick = { MuCepheiClient.offerInstall(context) }) { Text("Get MuCephei") }
                state == MuCepheiClient.State.NOT_LINKED -> TextButton(onClick = {
                    try { launcher.launch(Intent(LinkConstants.ACTION_PAIR).setPackage(pkg)) }
                    catch (_: Exception) { android.widget.Toast.makeText(context, "This version of MuCephei cannot link yet. Please update it.", android.widget.Toast.LENGTH_LONG).show() }
                }) { Text("Link MuCephei") }
                state == MuCepheiClient.State.LINKED -> TextButton(onClick = { LinkGrants.revoke(context, pkg); MuCepheiClient.invalidate(); NotePins.clear(); tick++ }) { Text("Unlink") }
                else -> {}
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
