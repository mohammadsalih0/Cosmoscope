package app.cosmoscope.sensor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import java.util.concurrent.Executor
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.max

/**
 * Live back-camera picture behind the sky (Settings: "Camera behind sky"). Written with the platform Camera2 API (no extra
 * library) from memory of its documented use; NOT compiled or run by the assistant. Frames are only drawn on screen: never
 * saved, never sent anywhere. Works in portrait (display rotation 0 or 180); other rotations show nothing.
 *
 * [onFovDeg] reports the field of view along the screen's vertical axis, computed from the lens and sensor data the phone
 * reports, so the sky can be drawn at the same scale. It assumes a 4:3 sensor stream filling the screen height; phones that
 * crop the stream differently will be off by a few percent.
 */
@Composable
fun CameraBackdrop(modifier: Modifier = Modifier, onFovDeg: (Double) -> Unit, onProblem: (app.cosmoscope.errors.FriendlyError) -> Unit) {
    val context = LocalContext.current
    val view = remember { TextureView(context) }
    DisposableEffect(Unit) {
        val session = CameraSession(context, view, onFovDeg, onProblem)
        session.start()
        onDispose { session.stop() }
    }
    AndroidView({ view }, modifier)
}

private class CameraSession(
    private val context: Context, private val view: TextureView,
    private val onFovDeg: (Double) -> Unit, private val onProblem: (app.cosmoscope.errors.FriendlyError) -> Unit,
) {
    private val manager = context.getSystemService(CameraManager::class.java)
    private val thread = HandlerThread("cosmoscope-camera").also { it.start() }
    private val handler = Handler(thread.looper)
    private val executor = Executor { handler.post(it) }
    private val main = Handler(context.mainLooper)
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    @Volatile private var stopped = false

    fun start() {
        view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) = open()
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean = true
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
        if (view.isAvailable) open()
    }

    fun stop() {
        stopped = true
        try { session?.close() } catch (_: Exception) {}
        try { device?.close() } catch (_: Exception) {}
        session = null; device = null
        thread.quitSafely()
    }

    private fun problem(msg: String, details: String? = null) { main.post { if (!stopped) onProblem(app.cosmoscope.errors.FriendlyError(msg, details)) } }

    @SuppressLint("MissingPermission") // the caller asks for CAMERA before showing this view
    private fun open() {
        try {
            val id = manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: return problem("This phone has no back camera Cosmoscope can use.")
            val ch = manager.getCameraCharacteristics(id)
            val map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return problem("The camera didn't report any picture sizes, so it can't be shown.", "SCALER_STREAM_CONFIGURATION_MAP is null")
            val sizes = map.getOutputSizes(SurfaceTexture::class.java)?.toList().orEmpty()
            val size = pickSize(sizes) ?: return problem("The camera has no preview size Cosmoscope can use.", "No suitable size for SurfaceTexture output")

            // Field of view along the sensor's long side, which is the screen's vertical axis in portrait.
            val phys = ch.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
            val focal = ch.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
            if (phys != null && focal != null && focal > 0f) {
                val longSide = max(phys.width, phys.height)
                val fov = Math.toDegrees(2.0 * atan(longSide / (2.0 * focal)))
                main.post { if (!stopped) onFovDeg(fov) }
            } else problem("The camera doesn't report its field of view, so the sky keeps its own zoom.")

            val sensorOrientation = ch.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
            main.post { if (!stopped) applyTransform(size, sensorOrientation) }

            val st = view.surfaceTexture ?: return
            st.setDefaultBufferSize(size.width, size.height)
            val surface = Surface(st)
            manager.openCamera(id, executor, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (stopped) { camera.close(); return }
                    device = camera
                    val config = SessionConfiguration(
                        SessionConfiguration.SESSION_REGULAR, listOf(OutputConfiguration(surface)), executor,
                        object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(s: CameraCaptureSession) {
                                if (stopped) { s.close(); return }
                                session = s
                                val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                                req.addTarget(surface)
                                req.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                                s.setRepeatingRequest(req.build(), null, handler)
                            }
                            override fun onConfigureFailed(s: CameraCaptureSession) = problem("The camera couldn't start. Close other apps that use the camera and try again.", "CameraCaptureSession.onConfigureFailed")
                        },
                    )
                    camera.createCaptureSession(config)
                }
                override fun onDisconnected(camera: CameraDevice) { camera.close(); problem("The camera was disconnected. It may have been taken by another app.", "CameraDevice.StateCallback.onDisconnected") }
                override fun onError(camera: CameraDevice, error: Int) { camera.close(); problem(cameraErrorSentence(error), "CameraDevice.StateCallback.onError, error code $error") }
            })
        } catch (e: SecurityException) {
            problem("Cosmoscope doesn't have permission to use the camera. Allow it in the phone's app settings.", app.cosmoscope.errors.Friendly.raw(e))
        } catch (e: Exception) {
            problem("The camera couldn't start.", app.cosmoscope.errors.Friendly.raw(e))
        }
    }

    /** A 4:3 stream no wider than 1920 px, the largest such. Falls back to the closest aspect. */
    private fun pickSize(sizes: List<Size>): Size? =
        sizes.filter { it.width <= 1920 }.minWithOrNull(
            compareBy<Size> { abs(it.width.toDouble() / it.height - 4.0 / 3.0) > 0.05 }.thenByDescending { it.width.toLong() * it.height },
        )

    /** The preview is shown upright but stretched to the view; scale it back to its true shape and crop (fill the screen). */
    private fun applyTransform(size: Size, sensorOrientation: Int) {
        val vw = view.width.toFloat(); val vh = view.height.toFloat()
        if (vw <= 0f || vh <= 0f) return
        val upright = sensorOrientation % 180 == 90               // sensor is landscape, the phone upright in portrait
        val cw = (if (upright) size.height else size.width).toFloat()
        val ch = (if (upright) size.width else size.height).toFloat()
        val content = cw / ch
        val screen = vw / vh
        val m = Matrix()
        if (content < screen) m.setScale(1f, (vw / content) / vh, vw / 2f, vh / 2f)
        else m.setScale((vh * content) / vw, 1f, vw / 2f, vh / 2f)
        if (view.display?.rotation == Surface.ROTATION_180) m.postRotate(180f, vw / 2f, vh / 2f)
        view.setTransform(m)
    }
}

/** What CameraDevice.StateCallback.onError's numeric code means, in plain words. */
private fun cameraErrorSentence(code: Int): String = when (code) {
    1 -> "The camera is being used by another app. Close it and try again."
    2 -> "Too many cameras are open. Close other camera apps and try again."
    3 -> "The camera is turned off by a device policy."
    4, 5 -> "The camera hit a hardware or system problem. Try again, or restart the phone if it keeps happening."
    else -> "The camera stopped working."
}
