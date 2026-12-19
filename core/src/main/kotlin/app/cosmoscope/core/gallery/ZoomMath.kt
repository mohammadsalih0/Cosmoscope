package app.cosmoscope.core.gallery

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Screen position = offset + imagePixel * scale (scale = screen pixels per image pixel). */
data class ZoomView(val scale: Float, val offsetX: Float, val offsetY: Float)

/** Half-open pixel rectangle in image coordinates. */
data class ImageRegion(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * Pan/zoom rules for viewing one image of [imageW] x [imageH] pixels in a [viewW] x [viewH] view.
 * The image always stays inside the view (centred on an axis where it is smaller than the view);
 * zoom ranges from "fit whole image" up to [maxScale] screen pixels per image pixel.
 */
class ZoomGeometry(
    val imageW: Int,
    val imageH: Int,
    val viewW: Float,
    val viewH: Float,
    maxScale: Float = 4f,
) {
    init {
        require(imageW > 0 && imageH > 0) { "image size must be positive" }
        require(viewW > 0f && viewH > 0f) { "view size must be positive" }
    }

    val fitScale: Float = min(viewW / imageW, viewH / imageH)
    val maxScale: Float = max(maxScale, fitScale)

    fun fit(): ZoomView = clamp(ZoomView(fitScale, 0f, 0f))

    fun clamp(v: ZoomView): ZoomView {
        val s = v.scale.coerceIn(fitScale, maxScale)
        return ZoomView(s, clampAxis(v.offsetX, imageW * s, viewW), clampAxis(v.offsetY, imageH * s, viewH))
    }

    private fun clampAxis(offset: Float, content: Float, view: Float): Float =
        if (content <= view) (view - content) / 2f else offset.coerceIn(view - content, 0f)

    /** Pinch/pan step: multiplies the scale by [factor] keeping the image point under (focusX, focusY) fixed, then pans. */
    fun zoomAround(v: ZoomView, focusX: Float, focusY: Float, factor: Float, panX: Float = 0f, panY: Float = 0f): ZoomView {
        val s = (v.scale * factor).coerceIn(fitScale, maxScale)
        val k = s / v.scale
        return clamp(ZoomView(s, focusX - (focusX - v.offsetX) * k + panX, focusY - (focusY - v.offsetY) * k + panY))
    }

    /** Double tap: back to fit if already zoomed in, otherwise to 1 screen pixel per image pixel (or 3x fit if larger). */
    fun toggle(v: ZoomView, focusX: Float, focusY: Float): ZoomView =
        if (v.scale > fitScale * 1.5f) fit()
        else zoomAround(v, focusX, focusY, max(fitScale * 3f, 1f) / v.scale)

    /** The part of the image currently on screen, in image pixels. */
    fun visibleRegion(v: ZoomView): ImageRegion {
        val left = floor(-v.offsetX / v.scale).toInt().coerceIn(0, imageW - 1)
        val top = floor(-v.offsetY / v.scale).toInt().coerceIn(0, imageH - 1)
        val right = ceil((viewW - v.offsetX) / v.scale).toInt().coerceIn(left + 1, imageW)
        val bottom = ceil((viewH - v.offsetY) / v.scale).toInt().coerceIn(top + 1, imageH)
        return ImageRegion(left, top, right, bottom)
    }

    /** Largest power-of-two decode reduction that still gives at least one decoded pixel per screen pixel. */
    fun sampleSize(scale: Float): Int {
        var s = 1
        while (s * 2 <= 1f / scale) s *= 2
        return s
    }
}

/** Which original files the app can decode region by region (Android's BitmapRegionDecoder: JPEG, PNG, WebP, HEIF; HEIF is not offered here). */
object DeepZoomSupport {
    private val SUPPORTED = setOf("jpg", "jpeg", "png", "webp")

    /** Largest original the viewer will download (same limit as the app's OriginalStore). */
    const val MAX_BYTES = 150L * 1024 * 1024

    /** Lower-case extension of [url] when it is a supported format, else null (for example a .tif original). */
    fun extension(url: String?): String? {
        val ext = url?.substringBefore('?')?.substringAfterLast('.', "")?.lowercase()
        return ext?.takeIf { it in SUPPORTED }
    }
}
