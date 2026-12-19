package app.cosmoscope.sensor

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.cosmoscope.core.sensor.DirectionSmoother
import app.cosmoscope.core.sensor.SkyPointing
import app.cosmoscope.core.sky.SkyPoint

/**
 * "Point at the sky" mode: the view follows where the back camera points. Uses the rotation-vector sensor
 * (already fused by Android), the last known COARSE location (never requests updates, never leaves the device)
 * and the system clock. Roll is ignored: north stays up on screen.
 */
class SkyPointingController(private val context: Context) : SensorEventListener {
    var active: Boolean by mutableStateOf(false)
        private set
    var status: String? by mutableStateOf(null)
        private set
    /** Latest compass accuracy reported by Android (SensorManager.SENSOR_STATUS_*), or null before the first report. */
    var accuracy: Int? by mutableStateOf(null)
        private set

    /** Clockwise degrees to turn the north-up picture (headset mode). Stays 0 unless [trackRoll] is on. */
    var rollDeg: Float by mutableStateOf(0f)
        private set
    var trackRoll: Boolean = false
    /** Display rotation in degrees (0/90/180/270); the screen decides, so the caller supplies it. */
    var screenRotationDeg: () -> Int = { 0 }

    private val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val smoother = DirectionSmoother(0.2)
    private val upSmoother = DirectionSmoother(0.2)
    private val matrix = FloatArray(9)
    private var lat = 0.0
    private var lon = 0.0
    private var altM = 0.0
    private var declination = 0.0
    private var declinationAt = 0L
    private var onPoint: ((SkyPoint) -> Unit)? = null

    /** The caller must already hold ACCESS_COARSE_LOCATION. [onPoint] is called on the main thread for each sensor event. */
    @SuppressLint("MissingPermission")
    fun start(onPoint: (SkyPoint) -> Unit) {
        if (active) return
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (sensor == null) { status = "This phone has no rotation sensor."; return }
        val loc = lastKnown()
        if (loc == null) {
            status = "No location yet. Open a maps app once to get a fix, then try again."
            return
        }
        lat = loc.latitude; lon = loc.longitude; altM = if (loc.hasAltitude()) loc.altitude else 0.0
        declinationAt = 0L
        accuracy = null
        smoother.reset()
        upSmoother.reset()
        this.onPoint = onPoint
        if (!sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)) {
            status = "Couldn't start the rotation sensor."
            return
        }
        active = true
        status = null
    }

    fun stop() {
        if (!active) return
        sensors.unregisterListener(this)
        active = false
        onPoint = null
        accuracy = null
        rollDeg = 0f
    }

    fun clearStatus() { status = null }

    @SuppressLint("MissingPermission")
    private fun lastKnown(): Location? {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        // Only providers allowed by the COARSE permission (GPS would need the fine one).
        return listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { p -> try { lm.getLastKnownLocation(p) } catch (e: RuntimeException) { null } }
            .maxByOrNull { it.time }
    }

    override fun onSensorChanged(e: SensorEvent) {
        val cb = onPoint ?: return
        SensorManager.getRotationMatrixFromVector(matrix, e.values)
        val m = DoubleArray(9) { matrix[it].toDouble() }
        val dir = smoother.update(SkyPointing.backDirection(m))
        val now = System.currentTimeMillis()
        if (now - declinationAt > 10 * 60_000L) {           // declination changes very slowly
            declination = GeomagneticField(lat.toFloat(), lon.toFloat(), altM.toFloat(), now).declination.toDouble()
            declinationAt = now
        }
        if (trackRoll) {
            val up = upSmoother.update(SkyPointing.screenUp(m, screenRotationDeg()))
            rollDeg = SkyPointing.rollDeg(dir, up, lat, declination).toFloat()
        } else if (rollDeg != 0f) rollDeg = 0f
        cb(SkyPointing.pointing(dir, declination, lat, lon, now))
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (active) this.accuracy = accuracy
    }
}
