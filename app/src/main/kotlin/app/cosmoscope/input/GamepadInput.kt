package app.cosmoscope.input

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.math.abs

enum class GamepadAction { Pick, Recenter, ToggleHeadset, ZoomInStep, ZoomOutStep, EyeApart, EyeTogether, LensStronger, LensWeaker }

/**
 * Standard Android gamepads (Xbox-style, as the Memo S3 presents itself) and volume keys.
 * MainActivity forwards key and joystick events here BEFORE Compose sees them. Held state (sticks, triggers) is read
 * every frame; one-shot buttons arrive as [actions].
 *
 * Mapping: left stick look, right trigger/left trigger or right stick up/down zoom, Y recentre, A pick the object
 * nearest the centre, Start headset mode, B back. D-pad: normal view = zoom in/out; headset = left/right eye distance,
 * up/down lens strength. Volume keys zoom while in headset mode.
 */
object GamepadInput {
    class Snapshot(val lx: Float, val ly: Float, val ry: Float, val rt: Float, val lt: Float)

    val actions = MutableSharedFlow<GamepadAction>(extraBufferCapacity = 32)

    /** True once any joystick event has been seen. */
    @Volatile var connected = false
        private set
    /** Set by the screen: no panel or full-screen viewer is open, so the D-pad/A/Y buttons belong to the sky. */
    @Volatile var sceneActive = false
    @Volatile var headset = false

    @Volatile private var lx = 0f
    @Volatile private var ly = 0f
    @Volatile private var ry = 0f
    @Volatile private var rt = 0f
    @Volatile private var lt = 0f
    @Volatile private var keyRt = 0f   // digital triggers that arrive as keys
    @Volatile private var keyLt = 0f
    private var hatX = 0f
    private var hatY = 0f

    fun snapshot() = Snapshot(lx, ly, ry, maxOf(rt, keyRt), maxOf(lt, keyLt))

    /** Returns true when the event was a gamepad joystick event and has been used. */
    fun onMotion(ev: MotionEvent): Boolean {
        if (ev.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK || ev.action != MotionEvent.ACTION_MOVE) return false
        connected = true
        lx = ev.getAxisValue(MotionEvent.AXIS_X)
        ly = ev.getAxisValue(MotionEvent.AXIS_Y)
        // Right stick Y is AXIS_RZ on Xbox-style pads and AXIS_RY on others: take whichever moved more.
        val rz = ev.getAxisValue(MotionEvent.AXIS_RZ)
        val ryAxis = ev.getAxisValue(MotionEvent.AXIS_RY)
        ry = if (abs(rz) >= abs(ryAxis)) rz else ryAxis
        rt = maxOf(ev.getAxisValue(MotionEvent.AXIS_RTRIGGER), ev.getAxisValue(MotionEvent.AXIS_GAS))
        lt = maxOf(ev.getAxisValue(MotionEvent.AXIS_LTRIGGER), ev.getAxisValue(MotionEvent.AXIS_BRAKE))
        // D-pad reported as a hat: one action each time it is pushed (edge), not while held.
        val hx = ev.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hy = ev.getAxisValue(MotionEvent.AXIS_HAT_Y)
        if (sceneActive) {
            if (hx != hatX && hx != 0f) dpad(if (hx > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT)
            if (hy != hatY && hy != 0f) dpad(if (hy > 0) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP)
        }
        hatX = hx; hatY = hy
        return true
    }

    /** Returns true when the key was used here (the activity then does not pass it on). Back is handled by the activity. */
    fun onKey(ev: KeyEvent): Boolean {
        val down = ev.action == KeyEvent.ACTION_DOWN
        val first = down && ev.repeatCount == 0
        when (ev.keyCode) {
            KeyEvent.KEYCODE_BUTTON_R2 -> { keyRt = if (down) 1f else 0f; connected = true; return sceneActive }
            KeyEvent.KEYCODE_BUTTON_L2 -> { keyLt = if (down) 1f else 0f; connected = true; return sceneActive }
            KeyEvent.KEYCODE_BUTTON_START -> { if (first && (sceneActive || headset)) actions.tryEmit(GamepadAction.ToggleHeadset); return sceneActive || headset }
            KeyEvent.KEYCODE_VOLUME_UP -> { if (!headset) return false; if (down) actions.tryEmit(GamepadAction.ZoomInStep); return true }
            KeyEvent.KEYCODE_VOLUME_DOWN -> { if (!headset) return false; if (down) actions.tryEmit(GamepadAction.ZoomOutStep); return true }
        }
        if (!sceneActive) return false
        when (ev.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> { if (first) actions.tryEmit(GamepadAction.Pick); return true }
            KeyEvent.KEYCODE_BUTTON_Y -> { if (first) actions.tryEmit(GamepadAction.Recenter); return true }
            KeyEvent.KEYCODE_BUTTON_R1 -> { if (down) actions.tryEmit(GamepadAction.ZoomInStep); return true }
            KeyEvent.KEYCODE_BUTTON_L1 -> { if (down) actions.tryEmit(GamepadAction.ZoomOutStep); return true }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (first) dpad(ev.keyCode); return true
            }
        }
        return false
    }

    private fun dpad(keyCode: Int) {
        val a = if (headset) when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> GamepadAction.EyeTogether
            KeyEvent.KEYCODE_DPAD_RIGHT -> GamepadAction.EyeApart
            KeyEvent.KEYCODE_DPAD_UP -> GamepadAction.LensStronger
            else -> GamepadAction.LensWeaker
        } else when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> GamepadAction.ZoomInStep
            KeyEvent.KEYCODE_DPAD_DOWN -> GamepadAction.ZoomOutStep
            else -> return
        }
        actions.tryEmit(a)
    }
}
