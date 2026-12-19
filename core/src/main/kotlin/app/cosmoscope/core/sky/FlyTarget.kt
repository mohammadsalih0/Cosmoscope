package app.cosmoscope.core.sky

/** Picks how far to zoom when flying to an object. */
object FlyTarget {
    const val DEFAULT_FOV_DEG = 2.0

    /** Frame the object with roughly 2.5x its size around it; unknown size gets a sensible default. */
    fun fovForSizeArcmin(sizeArcmin: Double?): Double =
        if (sizeArcmin == null || sizeArcmin <= 0.0) DEFAULT_FOV_DEG
        else (sizeArcmin / 60.0 * 2.5).coerceIn(0.25, 30.0)
}
