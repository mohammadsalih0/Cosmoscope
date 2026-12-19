package app.cosmoscope.sky

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import app.cosmoscope.core.gallery.DepthLayers
import app.cosmoscope.core.gallery.ImageSkyMapper
import app.cosmoscope.core.sky.SkyCamera

/**
 * One gallery picture drawn at its true place on the sky. The bitmap is warped over a 12 x 12 mesh whose
 * vertices are the picture's grid points (mapped to RA/Dec by [mapper]) projected through the camera,
 * the same technique [HipsRenderer] uses for survey tiles. Main thread only.
 */
class SkyImageOverlay(
    val title: String, private val bitmap: Bitmap, val mapper: ImageSkyMapper,
    /** The credit line the source recorded for this picture, or null when it has none. */
    val credit: String? = null,
) {
    /** 1 = fully covers the survey underneath. */
    var alpha: Float by mutableFloatStateOf(1f)

    private val paint = Paint().apply { isFilterBitmap = true }
    private val grid = mapper.gridRaDec(MESH)
    private val verts = FloatArray(grid.size)
    private val tmp = DoubleArray(2)

    fun draw(scope: DrawScope, camera: SkyCamera) {
        val w = scope.size.width.toDouble()
        val h = scope.size.height.toDouble()
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        var i = 0
        while (i < grid.size) {
            if (!camera.projectInto(grid[i], grid[i + 1], w, h, tmp)) return     // part of it is behind the camera
            val x = tmp[0].toFloat(); val y = tmp[1].toFloat()
            verts[i] = x; verts[i + 1] = y
            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
            i += 2
        }
        if (maxX < 0f || minX > w || maxY < 0f || minY > h) return                // fully off-screen
        paint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        scope.drawContext.canvas.nativeCanvas.drawBitmapMesh(bitmap, MESH, MESH, verts, 0, null, 0, paint)
    }

    /** Theater mode: the whole picture as a flat screen in the middle of [scope], fitted to [widthFraction] of its width (and 90% of its height). */
    fun drawFlat(scope: DrawScope, widthFraction: Float) {
        val sw = scope.size.width; val sh = scope.size.height
        if (bitmap.width <= 0 || bitmap.height <= 0) return
        val aspect = bitmap.width.toFloat() / bitmap.height
        var w = sw * widthFraction
        var h = w / aspect
        if (h > sh * 0.9f) { h = sh * 0.9f; w = h * aspect }
        val l = (sw - w) / 2f; val t = (sh - h) / 2f
        paint.alpha = 255
        scope.drawContext.canvas.nativeCanvas.drawBitmap(bitmap, null, RectF(l, t, l + w, t + h), paint)
    }

    private var layers: List<Bitmap>? = null

    /** Back layer (the whole picture, at most 1024 px) and the brightness bands from [DepthLayers.BANDS]. Built once, on first use. */
    private fun depthLayers(): List<Bitmap> = layers ?: run {
        val scale = minOf(1f, 1024f / maxOf(bitmap.width, bitmap.height))
        val w = maxOf(1, (bitmap.width * scale).toInt()); val h = maxOf(1, (bitmap.height * scale).toInt())
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val px = IntArray(w * h); small.getPixels(px, 0, w, 0, 0, w, h)
        val bands = DepthLayers.BANDS.map { (lo, hi) ->
            val out = IntArray(px.size)
            for (i in px.indices) {
                val c = px[i]
                val lum = DepthLayers.brightness((c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF)
                out[i] = (c and 0x00FFFFFF) or ((DepthLayers.bandAlpha(lum, lo, hi) * 255f).toInt() shl 24)
            }
            Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
        }
        (listOf(small) + bands).also { layers = it }
    }

    /** Theater mode with the artistic depth effect: like [drawFlat], but brighter layers are shifted sideways, opposite for each [eye]. */
    fun drawFlatDepth(scope: DrawScope, widthFraction: Float, eye: Int, disparityPx: Float) {
        val sw = scope.size.width; val sh = scope.size.height
        if (bitmap.width <= 0 || bitmap.height <= 0) return
        val aspect = bitmap.width.toFloat() / bitmap.height
        var w = sw * widthFraction
        var h = w / aspect
        if (h > sh * 0.9f) { h = sh * 0.9f; w = h * aspect }
        val l = (sw - w) / 2f; val t = (sh - h) / 2f
        paint.alpha = 255
        depthLayers().forEachIndexed { index, layer ->
            val dx = DepthLayers.shiftPx(index, eye, disparityPx)
            scope.drawContext.canvas.nativeCanvas.drawBitmap(layer, null, RectF(l + dx, t, l + w + dx, t + h), paint)
        }
    }

    private companion object {
        const val MESH = 12
    }
}
