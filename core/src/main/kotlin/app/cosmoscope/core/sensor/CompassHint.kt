package app.cosmoscope.core.sensor

/** Compass accuracy levels as Android reports them (SensorManager.SENSOR_STATUS_*), kept here so the text logic stays pure. */
object CompassHint {
    const val UNRELIABLE = 0
    const val LOW = 1
    const val MEDIUM = 2
    const val HIGH = 3

    /** True when the person should be asked to wave the phone in a figure 8. [accuracy] null = no report yet. */
    fun needsCalibration(accuracy: Int?): Boolean = accuracy != null && accuracy <= LOW

    /** One short line for the "Point at the sky" strip. */
    fun line(accuracy: Int?): String = when {
        accuracy == null -> "Pointing at the sky · drag to stop."
        accuracy <= UNRELIABLE -> "Compass unreliable: move the phone in a figure 8, away from metal and magnets."
        accuracy == LOW -> "Compass is rough: move the phone in a figure 8 to improve it."
        accuracy == MEDIUM -> "Pointing at the sky · compass fair · drag to stop."
        else -> "Pointing at the sky · compass good · drag to stop."
    }
}
