package app.cosmoscope.core.input

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sign

/** Pure maths for gamepad input (no Android imports). */
object GamepadMath {
    const val DEAD_ZONE = 0.15f
    /** Stick fully pushed turns the view by this many fields of view per second. */
    const val LOOK_FOVS_PER_SECOND = 0.8
    /** Trigger fully pressed changes the zoom by this factor per second (as a natural-log rate). */
    const val ZOOM_RATE = 1.2

    /** 0 inside the dead zone, then rescaled so the output still reaches +-1. Result is clamped to -1..1. */
    fun deadZone(v: Float, dz: Float = DEAD_ZONE): Float {
        if (!v.isFinite()) return 0f
        val a = abs(v)
        if (a <= dz) return 0f
        return sign(v) * ((a - dz) / (1f - dz)).coerceAtMost(1f)
    }

    /**
     * How fast to turn the view for a stick position, in degrees per second as (dRa, dDec).
     * Stick right = look right on a north-up screen = RA decreases; stick up (Android reports up as negative Y) = Dec increases.
     * A gentle curve (power 1.5) gives fine control near the centre. RA speed is divided by cos(dec) (floored) so the
     * on-screen speed stays even near the poles.
     */
    fun lookRates(stickX: Float, stickY: Float, fovDeg: Double, decDeg: Double): Pair<Double, Double> {
        fun curve(v: Float) = sign(v).toDouble() * abs(v).toDouble().pow(1.5)
        val speed = fovDeg * LOOK_FOVS_PER_SECOND
        val cosDec = cos(Math.toRadians(decDeg)).coerceAtLeast(0.05)
        return (-curve(stickX) * speed / cosDec) to (-curve(stickY) * speed)
    }

    /** Zoom factor for [dtSeconds] at a zoom axis of -1..1 (positive = zoom in). Always > 0; opposite axes cancel exactly. */
    fun zoomFactor(axis: Float, dtSeconds: Double): Double = exp(ZOOM_RATE * axis.coerceIn(-1f, 1f) * dtSeconds)

    /** Combines the zoom inputs into one axis: right trigger in, left trigger out, right stick up (negative Y) in. */
    fun zoomAxis(rightTrigger: Float, leftTrigger: Float, rightStickY: Float): Float =
        (rightTrigger.coerceIn(0f, 1f) - leftTrigger.coerceIn(0f, 1f) - deadZone(rightStickY)).coerceIn(-1f, 1f)

    /**
     * Turns a stick push (screen frame: x right, y down) into the north-up frame when the picture is turned
     * clockwise by [rollDeg] (headset mode), so "stick right" means "toward the right of what I see".
     */
    fun rotateStick(x: Float, y: Float, rollDeg: Float): Pair<Float, Float> {
        val r = Math.toRadians(rollDeg.toDouble())
        val c = kotlin.math.cos(r); val s = kotlin.math.sin(r)
        return (x * c + y * s).toFloat() to (-x * s + y * c).toFloat()
    }
}
