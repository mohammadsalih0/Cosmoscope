package app.cosmoscope.ui.sky

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cosmoscope.core.catalog.CatalogEntry
import app.cosmoscope.core.sky.SkyCamera
import app.cosmoscope.core.sky.Constellation
import app.cosmoscope.core.sky.ConstellationLines
import app.cosmoscope.core.sky.SkyGrid
import app.cosmoscope.core.solar.SkyBody
import kotlin.math.roundToInt

private val GridColor = Color(0x55A8C7FF)
private val MarkerColor = Color(0xCCFFD27A)

/** Equatorial RA/Dec grid. Lines break wherever a point cannot be projected. */
internal fun DrawScope.drawSkyGrid(camera: SkyCamera) {
    val w = size.width.toDouble()
    val h = size.height.toDouble()
    val out = DoubleArray(2)
    for (line in SkyGrid.lines(camera)) {
        val path = Path()
        var pen = false
        var i = 0
        val pts = line.points
        while (i < pts.size) {
            if (camera.projectInto(pts[i], pts[i + 1], w, h, out)) {
                val x = out[0].toFloat()
                val y = out[1].toFloat()
                if (pen) path.lineTo(x, y) else { path.moveTo(x, y); pen = true }
            } else {
                pen = false
            }
            i += 2
        }
        drawPath(path, color = GridColor, style = Stroke(width = 1.2f))
    }
}

/** Rings around catalogue objects; the brightest few also get a name. [entries] is brightest first. */
internal fun DrawScope.drawMarkers(camera: SkyCamera, entries: List<CatalogEntry>, measurer: TextMeasurer) {
    val w = size.width.toDouble()
    val h = size.height.toDouble()
    val out = DoubleArray(2)
    val radius = (8.dp).toPx()
    val labelStyle = TextStyle(color = Color.White, fontSize = 11.sp)
    var labels = 0
    for (e in entries) {
        if (!camera.projectInto(e.raDeg, e.decDeg, w, h, out)) continue
        val x = out[0].toFloat()
        val y = out[1].toFloat()
        drawCircle(MarkerColor, radius, Offset(x, y), style = Stroke(width = 1.5f))
        if (labels < MAX_LABELS && camera.fovDeg < 25.0) {
            drawText(measurer, e.name, topLeft = Offset(x + radius + 4f, y - 8f), style = labelStyle)
            labels++
        }
    }
}

/**
 * Names of bright catalogue objects as plain labels with a small dot (no rings), for "Point at the sky" and the headset.
 * [entries] is brightest first; a label that would overlap one already drawn is skipped, so the view stays readable.
 */
internal fun DrawScope.drawSkyLabels(camera: SkyCamera, entries: List<CatalogEntry>, measurer: TextMeasurer) {
    val w = size.width.toDouble()
    val h = size.height.toDouble()
    val out = DoubleArray(2)
    val dot = (3.dp).toPx()
    val gap = (6.dp).toPx()
    val style = TextStyle(color = Color.White.copy(alpha = 0.92f), fontSize = 13.sp)
    val placed = ArrayList<Rect>()
    for (e in entries) {
        if (placed.size >= MAX_SKY_LABELS) break
        if (!camera.projectInto(e.raDeg, e.decDeg, w, h, out)) continue
        val x = out[0].toFloat()
        val y = out[1].toFloat()
        if (x < 0f || x > size.width || y < 0f || y > size.height) continue
        val layout = measurer.measure(e.name, style)
        val rect = Rect(x + gap, y - layout.size.height / 2f, x + gap + layout.size.width, y + layout.size.height / 2f)
        if (placed.any { it.overlaps(rect) }) continue
        drawCircle(MarkerColor, dot, Offset(x, y))
        drawText(layout, topLeft = Offset(rect.left, rect.top))
        placed += rect
    }
}

/** Constellation stick figures as thin lines; each segment is cut into steps of at most 4 degrees so it bends the way the sky does. */
internal fun DrawScope.drawConstellations(camera: SkyCamera, figures: List<Constellation>) {
    val w = size.width.toDouble()
    val h = size.height.toDouble()
    val color = Color(0xFF8FB8FF).copy(alpha = 0.55f)
    val stroke = 1.2.dp.toPx()
    val a = DoubleArray(2)
    val b = DoubleArray(2)
    for (c in figures) for (line in c.polylines) {
        var i = 0
        while (i + 3 < line.size) {
            var prevOk = false
            ConstellationLines.interpolate(line[i], line[i + 1], line[i + 2], line[i + 3], 4.0) { ra, dec ->
                val ok = camera.projectInto(ra, dec, w, h, b)
                if (ok && prevOk) drawLine(color, Offset(a[0].toFloat(), a[1].toFloat()), Offset(b[0].toFloat(), b[1].toFloat()), stroke)
                a[0] = b[0]; a[1] = b[1]; prevOk = ok
            }
            i += 2
        }
    }
}

/** The Sun (yellow), Moon (pale, with the lit part in the label) and planets, as discs of about real size for the Sun and Moon but never smaller than a dot. */
internal fun DrawScope.drawSkyBodies(camera: SkyCamera, bodies: List<SkyBody>, measurer: TextMeasurer) {
    val w = size.width.toDouble()
    val h = size.height.toDouble()
    val out = DoubleArray(2)
    val minR = (5.dp).toPx()
    val pxPerDeg = (size.height / camera.fovDeg).toFloat()
    val style = TextStyle(color = Color.White, fontSize = 13.sp)
    for (b in bodies) {
        if (!camera.projectInto(b.raDeg, b.decDeg, w, h, out)) continue
        val x = out[0].toFloat(); val y = out[1].toFloat()
        if (x < -50f || x > size.width + 50f || y < -50f || y > size.height + 50f) continue
        val isSun = b.name == "Sun"
        val isMoon = b.name == "Moon"
        val planet = !isSun && !isMoon
        val r = if (planet) minR * 0.7f else (0.26f * pxPerDeg).coerceIn(minR, 160f)           // Sun and Moon are about 0.5 degrees wide; planets are dots
        val color = when (b.name) {
            "Sun" -> Color(0xFFFFD84A); "Moon" -> Color(0xFFE6E6F0)
            "Mercury" -> Color(0xFFB8B8B8); "Venus" -> Color(0xFFFFF1B0); "Mars" -> Color(0xFFFF7A4D)
            "Jupiter" -> Color(0xFFE8C89A); "Saturn" -> Color(0xFFE6CF7A); "Uranus" -> Color(0xFF8FE8F0); else -> Color(0xFF6C8CFF)
        }
        drawCircle(color, r, Offset(x, y))
        val label = if (isMoon) "${b.name} · ${((b.litFraction ?: 0.0) * 100).roundToInt()}% lit" else b.name
        drawText(measurer, label, topLeft = Offset(x + r + 6f, y - 9f), style = style)
    }
}

private const val MAX_LABELS = 10
private const val MAX_SKY_LABELS = 14
