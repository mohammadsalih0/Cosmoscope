package app.cosmoscope.link

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cosmoscope.core.catalog.ResolvedObject
import app.cosmoscope.core.sky.CoordFormat
import app.cosmoscope.search.typeLabel
import app.cosmoscope.ui.theme.CosmosColors
import java.util.Locale

/**
 * "Ask AI" on the object card. The question goes to MuCephei, which answers with the AI the person set up there (an
 * online provider if they allowed that, otherwise a model on the phone). The answer streams in as it is written, is shown in its
 * own panel marked as AI-written, and is never drawn on the sky or treated as catalogue data.
 *
 * What leaves Cosmoscope: the short fact sheet below (name, position, size, brightness, catalogue). Nothing about the person.
 */
@Composable
fun AskAiPanel(o: ResolvedObject) {
    val context = LocalContext.current
    val state = rememberLinkState(0)
    if (state != MuCepheiClient.State.LINKED) return

    var running by remember(o.name) { mutableStateOf(false) }
    var text by remember(o.name) { mutableStateOf("") }
    var caption by remember(o.name) { mutableStateOf<String?>(null) }
    var problem by remember(o.name) { mutableStateOf<app.cosmoscope.errors.FriendlyError?>(null) }
    var handle by remember(o.name) { mutableStateOf<MuCepheiClient.AskHandle?>(null) }
    // Leaving the card (another object, closing it) stops the answer instead of leaving the model working.
    DisposableEffect(o.name) { onDispose { handle?.cancel() } }

    Column(Modifier.fillMaxWidth()) {
        Text(
            if (running) "Stop" else "Ask AI about this",
            Modifier.clickable(role = Role.Button, onClickLabel = if (running) "Stop the answer" else "Ask the AI in MuCephei about ${o.name}") {
                if (running) {
                    handle?.cancel(); running = false; caption = "Stopped."
                } else {
                    text = ""; problem = null; caption = null; running = true
                    handle = MuCepheiClient.askStreaming(
                        context, "explain", objectFacts(o), null,
                        onPartial = { text = it },
                        onDone = { r ->
                            running = false
                            when (r) {
                                is MuCepheiClient.Reply.Ok -> {
                                    text = r.result.optString("text", text)
                                    val how = if (r.result.optString("engine") == "remote") "answered by an online AI, through MuCephei" else "answered on this phone, through MuCephei"
                                    caption = "AI-written, may contain errors \u00b7 $how"
                                }
                                is MuCepheiClient.Reply.Fail -> problem = linkProblem(r)
                            }
                        },
                    )
                }
            }.padding(vertical = 8.dp, horizontal = 4.dp),
            color = CosmosColors.Accent, fontSize = 14.sp,
        )
        if (text.isNotEmpty() || running || problem != null) {
            Column(Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(10.dp)).padding(10.dp)) {
                when {
                    problem != null -> app.cosmoscope.ui.glass.ErrorNote(problem!!)
                    text.isEmpty() -> Text("Asking\u2026", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                    else -> Text(text, color = Color.White.copy(alpha = 0.92f), fontSize = 13.sp)
                }
                val cap = if (running && text.isNotEmpty()) "Writing\u2026 AI-written, may contain errors" else caption
                if (cap != null && problem == null) Text(cap, Modifier.padding(top = 6.dp), color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
            }
        }
    }
}

/** A short, factual sheet about the object. Kept small on purpose: this is everything that leaves Cosmoscope. */
internal fun objectFacts(o: ResolvedObject): String = buildString {
    appendLine("Name: ${o.name}")
    o.aliases.filter { it != o.name }.take(5).takeIf { it.isNotEmpty() }?.let { appendLine("Also known as: ${it.joinToString(", ")}") }
    o.type?.let { appendLine("Type: ${typeLabel(it)}") }
    appendLine("Position (ICRS J2000): RA ${CoordFormat.ra(o.raDeg)}, Dec ${CoordFormat.dec(o.decDeg)}")
    o.sizeArcmin?.let { appendLine("Apparent size: " + String.format(Locale.ROOT, "%.1f", it) + " arcminutes") }
    o.magnitude?.let { appendLine("Visual magnitude: " + String.format(Locale.ROOT, "%.1f", it)) }
    appendLine("Catalogue: ${o.source}")
}.take(1000)
