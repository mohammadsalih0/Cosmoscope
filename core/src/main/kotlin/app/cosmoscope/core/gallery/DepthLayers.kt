package app.cosmoscope.core.gallery

/**
 * Artistic depth for the theater screen: the picture is split into layers by brightness (the dimmest is the full picture and
 * stays at the screen; brighter bands sit nearer). This is NOT real distance data: the bright parts of a nebula are not
 * necessarily nearer. The app says "artistic" next to the switch.
 */
object DepthLayers {
    /** Brightness bands (low edge, high edge) of the two nearer layers; the back layer is the whole picture. */
    val BANDS: List<Pair<Float, Float>> = listOf(0.15f to 0.35f, 0.50f to 0.75f)

    /** Opacity (0..1) of a pixel with brightness [lum] (0..1) in the band [lo]..[hi]: smooth ramp, 0 below lo, 1 above hi. */
    fun bandAlpha(lum: Float, lo: Float, hi: Float): Float {
        require(hi > lo) { "band must have width" }
        val t = ((lum - lo) / (hi - lo)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Brightness 0..1 of an 8-bit RGB pixel (Rec. 601 weights). */
    fun brightness(r: Int, g: Int, b: Int): Float = (0.299f * r + 0.587f * g + 0.114f * b) / 255f

    /** Horizontal shift in pixels of [layer] (0 = back) for [eye] (0 left, 1 right): nearer layers move further, in opposite directions per eye. */
    fun shiftPx(layer: Int, eye: Int, disparityPx: Float): Float = layer * disparityPx * (if (eye == 0) 1f else -1f)
}
