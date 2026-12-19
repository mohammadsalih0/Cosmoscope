package app.cosmoscope.ui.lab

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cosmoscope.core.color.ColorCompose
import app.cosmoscope.core.color.LabPresets
import app.cosmoscope.core.color.LabSwatches
import app.cosmoscope.core.color.StretchMode
import app.cosmoscope.lab.LabController
import app.cosmoscope.ui.glass.GlassSurface
import app.cosmoscope.ui.glass.ErrorNote
import app.cosmoscope.errors.FriendlyError
import app.cosmoscope.ui.theme.CosmosColors
import dev.chrisbanes.haze.HazeState
import kotlin.math.roundToInt

private val Warn = Color(0xFFFFD27A)

/** Colorizer Lab: pick one FITS file per filter, see a representative-colour composite, adjust it. */
@Composable
internal fun LabPanel(hazeState: HazeState, lab: LabController, onClose: () -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) lab.load(uris)
    }
    val context = LocalContext.current
    LaunchedEffect(lab.pendingShare) {
        val req = lab.pendingShare ?: return@LaunchedEffect
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, req.uri)
            putExtra(Intent.EXTRA_TEXT, req.text)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Share colour composite"))
        lab.consumeShare()
    }
    GlassSurface(hazeState, Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = 720.dp)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Colorizer Lab", Modifier.weight(1f), color = Color.White, fontSize = 18.sp)
                Text("Close", Modifier.clickable(role = Role.Button, onClick = onClose).padding(8.dp), color = CosmosColors.Accent, fontSize = 15.sp)
            }
            Text(
                if (lab.channels.isEmpty()) "Choose FITS files" else "Choose different FITS files",
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Pick FITS files from this device") { picker.launch(arrayOf("*/*")) }
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                color = CosmosColors.Accent, fontSize = 15.sp,
            )
            if (lab.busy) Note("Working…")
            lab.status?.let { ErrorNote(FriendlyError(it, lab.statusDetails), Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) }

            if (lab.channels.isEmpty()) {
                Note("Pick 2 or more FITS images of the same object, one per filter (for example the three M17 files from ESA/Hubble). Files of different size are lined up using the sky coordinates inside them. They stay on this device.")
                return@Column
            }

            lab.preview?.let {
                Image(
                    it, "Colour composite preview",
                    Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().aspectRatio(it.width.toFloat() / it.height).clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Fit,
                )
            }
            Note(
                if (lab.settings.colors?.size == lab.channels.size) "Representative colour: you chose the colour of each filter. This is not what an eye would see."
                else "Representative colour: each filter is given a colour by its wavelength (shortest = blue, longest = red). This is not what an eye would see.",
                Color.White.copy(alpha = 0.7f),
            )

            val s = lab.settings
            val custom = s.colors?.takeIf { it.size == lab.channels.size }
            val colors = custom?.map { ColorCompose.fromRgbInt(it) } ?: ColorCompose.chromaticColors(lab.channels.map { it.wavelengthNm })
            val gains = if (s.gains.size == lab.channels.size) s.gains else List(lab.channels.size) { 1f }

            Label("Presets")
            ChipRow(LabPresets.all.map { it.name }, lab.presetName) { name -> LabPresets.all.first { it.name == name }.let(lab::applyPreset) }
            Label("Stretch")
            ChipRow(listOf("Linear", "Square root", "Log", "Asinh"), when (s.mode) {
                StretchMode.LINEAR -> "Linear"; StretchMode.SQRT -> "Square root"; StretchMode.LOG -> "Log"; StretchMode.ASINH -> "Asinh"
            }.takeIf { !s.lupton }) { n ->
                val m = when (n) { "Linear" -> StretchMode.LINEAR; "Square root" -> StretchMode.SQRT; "Log" -> StretchMode.LOG; else -> StretchMode.ASINH }
                lab.update { it.copy(mode = m, lupton = false) }
            }
            SliderRow("Black point", "${s.loPct.format1()}%", s.loPct.toFloat(), 0f..20f) { v -> lab.update { it.copy(loPct = v.toDouble().coerceAtMost(it.hiPct - 1.0)) } }
            SliderRow("White point", "${s.hiPct.format1()}%", s.hiPct.toFloat(), 80f..100f) { v -> lab.update { it.copy(hiPct = v.toDouble().coerceAtLeast(it.loPct + 1.0)) } }

            Label("Channels")
            lab.channels.forEachIndexed { i, c ->
                val col = colors[i]
                Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(14.dp).clip(RoundedCornerShape(7.dp)).background(Color(col.r, col.g, col.b)))
                    Text("  ${c.name} · ${c.wavelengthNm.roundToInt()} nm", color = Color.White, fontSize = 14.sp)
                }
                Text(
                    (c.source?.let { "Telescope/instrument in file: $it" } ?: "Source not recorded in this file") +
                        if (c.resampled) " · lined up on the sky" else "",
                    Modifier.padding(horizontal = 20.dp), color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp,
                )
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LabSwatches.all.forEach { (swatchName, rgb) ->
                        val chosen = custom?.get(i) == rgb
                        Box(
                            Modifier.size(28.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF000000.toInt() or rgb))
                                .clickable(role = Role.Button, onClickLabel = "Colour ${c.name} $swatchName") { lab.setChannelColor(i, rgb) },
                        ) {
                            if (chosen) Box(Modifier.align(Alignment.Center).size(8.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.7f)))
                        }
                    }
                }
                SliderRow("Brightness", "${(gains[i] * 100).roundToInt()}%", gains[i], 0f..2f) { v ->
                    lab.update { st -> st.copy(gains = gains.toMutableList().also { it[i] = v }) }
                }
            }
            if (custom != null) {
                Text(
                    "Use wavelength colours again",
                    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = lab::useWavelengthColors).padding(horizontal = 20.dp, vertical = 10.dp),
                    color = CosmosColors.Accent, fontSize = 14.sp,
                )
            }
            Text(
                "Save and share (up to 2048 px)",
                Modifier.fillMaxWidth().clickable(role = Role.Button, enabled = !lab.busy, onClickLabel = "Save the picture and share it") { lab.exportAndShare() }
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                color = CosmosColors.Accent, fontSize = 15.sp,
            )
            Note("The saved picture carries a text strip: made with Cosmoscope, modified, which filters, and the source if the files name one.", Color.White.copy(alpha = 0.55f))
            Note("Preview is shrunk to about 640 px. Empty (exactly 0) pixels are ignored when picking black and white points.", Color.White.copy(alpha = 0.55f))
        }
    }
}

private fun Double.format1(): String = ((this * 10).roundToInt() / 10.0).toString()

@Composable
private fun Note(text: String, color: Color = Color.White) {
    Text(text, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), color = color, fontSize = 13.sp)
}

@Composable
private fun Label(text: String) {
    Text(text, Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
}

@Composable
private fun ChipRow(options: List<String>, selected: String?, onPick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o ->
            val on = o == selected
            Text(
                o,
                Modifier.clip(RoundedCornerShape(16.dp))
                    .background(if (on) CosmosColors.Accent.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.08f))
                    .clickable(role = Role.Button, onClickLabel = o) { onPick(o) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                color = Color.White, fontSize = 13.sp, maxLines = 1, softWrap = false,
            )
        }
    }
}

@Composable
private fun SliderRow(title: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        Row { Text(title, Modifier.weight(1f), color = Color.White, fontSize = 13.sp); Text(value, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp) }
        Slider(
            v.coerceIn(range), onChange,
            Modifier.semantics { contentDescription = title; stateDescription = value },
            valueRange = range,
        )
    }
}
