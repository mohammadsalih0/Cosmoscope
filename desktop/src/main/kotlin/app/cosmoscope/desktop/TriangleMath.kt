package app.cosmoscope.desktop

import java.awt.geom.AffineTransform

/** Affine map taking the three source points to the three destination points; null when the source triangle is degenerate. */
fun triangleTransform(
    sx0: Double, sy0: Double, sx1: Double, sy1: Double, sx2: Double, sy2: Double,
    dx0: Double, dy0: Double, dx1: Double, dy1: Double, dx2: Double, dy2: Double,
): AffineTransform? {
    val det = (sx1 - sx0) * (sy2 - sy0) - (sx2 - sx0) * (sy1 - sy0)
    if (kotlin.math.abs(det) < 1e-12) return null
    // Solve [a c e; b d f] from  x' = a x + c y + e,  y' = b x + d y + f.
    val a = ((dx1 - dx0) * (sy2 - sy0) - (dx2 - dx0) * (sy1 - sy0)) / det
    val c = ((dx2 - dx0) * (sx1 - sx0) - (dx1 - dx0) * (sx2 - sx0)) / det
    val b = ((dy1 - dy0) * (sy2 - sy0) - (dy2 - dy0) * (sy1 - sy0)) / det
    val d = ((dy2 - dy0) * (sx1 - sx0) - (dy1 - dy0) * (sx2 - sx0)) / det
    val e = dx0 - a * sx0 - c * sy0
    val f = dy0 - b * sx0 - d * sy0
    return AffineTransform(a, b, c, d, e, f)
}
