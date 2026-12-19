package app.cosmoscope.ui.sky

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.fillMaxWidth as fillWidth
import androidx.compose.ui.Alignment
import app.cosmoscope.core.viewer.ViewerProfile
import app.cosmoscope.core.viewer.ViewerProfiles
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cosmoscope.ui.glass.GlassSurface
import dev.chrisbanes.haze.HazeState
import kotlin.math.roundToInt

/** Settings for the phone headset (viewer) and a reminder of the controller buttons. */
@Composable
internal fun ViewerPanel(
    hazeState: HazeState,
    lensStrength: Float, eyeShift: Float,
    onLens: (Float) -> Unit, onEye: (Float) -> Unit,
    profiles: List<ViewerProfile>, onSaveProfile: (String) -> Unit, onUseProfile: (ViewerProfile) -> Unit,
    gazeSelect: Boolean, onGaze: (Boolean) -> Unit,
    comfort: Boolean, onComfort: (Boolean) -> Unit,
    pictureOpen: Boolean, theater: Boolean, onTheater: (Boolean) -> Unit,
    depth: Boolean, onDepth: (Boolean) -> Unit,
) {
    GlassSurface(hazeState, Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = 720.dp)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 16.dp, horizontal = 20.dp)) {
            Text("Headset viewer", color = Color.White, fontSize = 18.sp)
            if (!lensCorrectionSupported) {
                Text("Lens correction needs Android 13 or newer; this phone shows the two views without it.", Modifier.padding(top = 8.dp), color = Color(0xFFFFD27A), fontSize = 13.sp)
            }
            Row(Modifier.padding(top = 12.dp)) {
                Text("Lens correction", Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
                Text(if (lensStrength <= 0.01f) "Off" else "${(lensStrength * 100).roundToInt()}%", color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
            }
            Slider(
                lensStrength, onLens, Modifier.semantics { contentDescription = "Lens correction"; stateDescription = if (lensStrength <= 0.01f) "Off" else "${(lensStrength * 100).roundToInt()} percent" },
                valueRange = 0f..2f, enabled = lensCorrectionSupported,
            )
            Text("100% is an approximate starting point for a Cardboard-style lens. Adjust until straight lines look straight at the edge of your view.", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            Row(Modifier.padding(top = 12.dp)) {
                Text("Eye distance", Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
                Text("${(eyeShift * 100).roundToInt()}%", color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
            }
            Slider(
                eyeShift, onEye, Modifier.semantics { contentDescription = "Eye distance"; stateDescription = "${(eyeShift * 100).roundToInt()} percent" },
                valueRange = -0.1f..0.1f,
            )
            Text("Moves the two views apart (+) or together (-) to match your eyes and the lenses.", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            Row(Modifier.padding(top = 16.dp).fillWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Look to select (about 2 seconds)", Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
                Switch(gazeSelect, onGaze, Modifier.semantics { contentDescription = "Look to select an object in the headset" })
            }
            Text("Keep an object at the centre of the view and it opens, with a progress ring.", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            Row(Modifier.padding(top = 16.dp).fillWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Comfort aids", Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
                Switch(comfort, onComfort, Modifier.semantics { contentDescription = "Headset comfort aids" })
            }
            Text("Dark soft edges, a small centre dot, slower stick turning and a break reminder every 20 minutes.", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            Row(Modifier.padding(top = 16.dp).fillWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Theater", Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
                Switch(theater && pictureOpen, onTheater, Modifier.semantics { contentDescription = "Theater: show the open picture as a flat screen" }, enabled = pictureOpen)
            }
            Text(
                if (pictureOpen) "Shows the picture you put on the sky as a big flat screen in front of you, with the sky dimmed behind it."
                else "First put a gallery picture on the sky (Gallery, then Show on the sky), then switch this on.",
                color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp,
            )
            Row(Modifier.padding(top = 10.dp).fillWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Depth (artistic)", Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
                Switch(depth && theater && pictureOpen, onDepth, Modifier.semantics { contentDescription = "Depth effect, artistic: not real distances" }, enabled = theater && pictureOpen)
            }
            Text("Brighter parts float nearer, to give a 3D look. Not real distances.", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            Text("Saved viewer profiles", Modifier.padding(top = 16.dp), color = Color.White, fontSize = 14.sp)
            for (i in 1..ViewerProfiles.MAX) {
                val name = "Profile $i"
                val p = profiles.firstOrNull { it.name == name }
                Row(Modifier.fillWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (p == null) "$name · empty" else "$name · lens ${(p.lensStrength * 100).roundToInt()}%, eyes ${(p.eyeShift * 100).roundToInt()}%",
                        Modifier.weight(1f), color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp,
                    )
                    TextButton(onClick = { p?.let(onUseProfile) }, enabled = p != null) { Text("Use", fontSize = 13.sp) }
                    TextButton(onClick = { onSaveProfile(name) }) { Text("Save here", fontSize = 13.sp) }
                }
            }
            Text("Controller (Xbox-style pads such as the Memo S3)", Modifier.padding(top = 16.dp), color = Color.White, fontSize = 14.sp)
            Text(
                "Left stick: look around\nR2 / L2 or right stick up/down: zoom in / out\nR1 / L1 or D-pad up/down: zoom step (normal view)\n" +
                    "A: select the object nearest the centre\nY: recentre after stick movement\nStart: headset mode on/off\nB: back\n" +
                    "In headset mode: D-pad left/right = eye distance, up/down = lens strength; phone volume keys zoom.",
                Modifier.padding(top = 4.dp), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp,
            )
        }
    }
}
