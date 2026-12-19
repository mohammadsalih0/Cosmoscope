package app.cosmoscope.link

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cosmoscope.core.sky.SkyCamera
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.hypot

/**
 * "My notes" on the sky: a small marker wherever one of the person's MuCephei notes points (a note holds a
 * `cosmoscope://sky?...` link). Cosmoscope learns only the name and position of each marker, and the note's title if the
 * person chose to share it. Never the note text. Tapping a marker opens that note IN MuCephei.
 *
 * The list lives in memory only and is asked for again when the app comes back to the front. Off by default; the switch is
 * in Layers on the sky.
 */
object NotePins {
    data class Pin(val noteId: String, val name: String, val raDeg: Double, val decDeg: Double, val title: String?)

    private const val PREFS = "link_ui"
    private const val KEY_ENABLED = "pins_enabled"

    var enabled by mutableStateOf(false)
        private set
    var pins by mutableStateOf<List<Pin>>(emptyList())
        private set
    /** One line for the layer row: how many, or why there are none. */
    var status by mutableStateOf<String?>(null)
    /** Technical text behind [status] when it reports a problem; shown on request. */
    var statusDetails by mutableStateOf<String?>(null)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    fun init(context: Context) {
        enabled = prefs(context).getBoolean(KEY_ENABLED, false)
        if (enabled) refresh(context)
    }

    fun setEnabled(context: Context, on: Boolean) {
        enabled = on
        prefs(context).edit().putBoolean(KEY_ENABLED, on).apply()
        if (on) refresh(context) else clear()
    }

    fun clear() { job?.cancel(); pins = emptyList(); status = null; statusDetails = null }

    /** Asks MuCephei for the current markers. Does nothing while the layer is off. */
    fun refresh(context: Context) {
        if (!enabled) return
        val app = context.applicationContext
        job?.cancel()
        job = scope.launch {
            if (!MuCepheiClient.isInstalled(app)) { pins = emptyList(); status = "MuCephei is not installed."; statusDetails = null; return@launch }
            when (val r = MuCepheiClient.call(app, "notes.anchors.list", JSONObject().put("limit", 200))) {
                is MuCepheiClient.Reply.Ok -> {
                    val list = parse(r.result)
                    pins = list
                    status = if (list.isEmpty()) "No notes point at the sky yet." else "${list.size} on the sky"
                    statusDetails = null
                }
                is MuCepheiClient.Reply.Fail -> {
                    // Keep what is shown on a temporary failure; clear it when the link itself is gone.
                    if (r.code == "needs_user" || r.code == "denied") pins = emptyList()
                    val p = linkProblem(r)
                    status = if (r.code == "needs_user" || r.code == "denied" || r.code == "unavailable") p.message else "Couldn't load your notes right now."
                    statusDetails = p.details
                }
            }
        }
    }

    /** MuCephei's answer is data, not instructions: every number is range-checked and every string is capped. */
    private fun parse(result: JSONObject): List<Pin> {
        val out = ArrayList<Pin>()
        val notes = result.optJSONArray("notes") ?: return out
        for (i in 0 until notes.length()) {
            val n = notes.optJSONObject(i) ?: continue
            val id = n.optString("note_id").takeIf { it.length in 8..64 } ?: continue
            val title = n.optString("title").filter { it.code >= 0x20 }.take(120).ifEmpty { null }
            val anchors = n.optJSONArray("anchors") ?: continue
            for (j in 0 until anchors.length()) {
                val a = anchors.optJSONObject(j) ?: continue
                val ra = a.optDouble("ra_deg", Double.NaN).takeIf { it.isFinite() && it in 0.0..360.0 } ?: continue
                val dec = a.optDouble("dec_deg", Double.NaN).takeIf { it.isFinite() && it in -90.0..90.0 } ?: continue
                out += Pin(id, a.optString("name").filter { it.code >= 0x20 }.take(80), ra, dec, title)
                if (out.size >= 400) return out
            }
        }
        return out
    }

    /** The nearest marker within [radiusPx] of a tap, or null. */
    fun hit(camera: SkyCamera, w: Double, h: Double, x: Float, y: Float, radiusPx: Float): Pin? {
        val out = DoubleArray(2)
        var best: Pin? = null
        var bestDist = radiusPx.toDouble()
        for (p in pins) {
            if (!camera.projectInto(p.raDeg, p.decDeg, w, h, out)) continue
            val d = hypot(out[0] - x, out[1] - y)
            if (d < bestDist) { bestDist = d; best = p }
        }
        return best
    }

    /** Opens the note in MuCephei (addressed to it alone). */
    fun open(context: Context, pin: Pin) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("mucephei://note/${pin.noteId}")).setPackage(LinkConstants.MUCEPHEI_PKG).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(context, "This version of MuCephei cannot open note links yet. Please update it.", Toast.LENGTH_LONG).show()
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

private val PinColor = Color(0xFFFF8F6B)

/** Filled diamonds (catalogue objects are open rings), with the note's name when zoomed in enough. */
internal fun DrawScope.drawNotePins(camera: SkyCamera, pins: List<NotePins.Pin>, measurer: TextMeasurer) {
    if (pins.isEmpty()) return
    val w = size.width.toDouble()
    val h = size.height.toDouble()
    val out = DoubleArray(2)
    val r = 7.dp.toPx()
    val style = TextStyle(color = PinColor, fontSize = 11.sp)
    var labels = 0
    for (p in pins) {
        if (!camera.projectInto(p.raDeg, p.decDeg, w, h, out)) continue
        val x = out[0].toFloat()
        val y = out[1].toFloat()
        val diamond = Path().apply { moveTo(x, y - r); lineTo(x + r, y); lineTo(x, y + r); lineTo(x - r, y); close() }
        drawPath(diamond, PinColor.copy(alpha = 0.9f))
        drawPath(diamond, Color.Black.copy(alpha = 0.55f), style = Stroke(width = 1.2f))
        if (labels < 12 && camera.fovDeg < 40.0) {
            val label = p.title ?: p.name.ifBlank { "Note" }
            drawText(measurer, label, topLeft = Offset(x + r + 4f, y - 8f), style = style)
            labels++
        }
    }
}
