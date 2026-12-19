package app.cosmoscope

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.cosmoscope.input.GamepadInput
import app.cosmoscope.link.LinkInbox
import app.cosmoscope.ui.sky.SkyScreen
import app.cosmoscope.ui.theme.CosmosTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A link that started the app (only on a fresh start; a rotation must not replay it).
        if (savedInstanceState == null) handleLink(intent)
        setContent { CosmosTheme { SkyScreen() } }
    }

    // singleTask: a link while the app is already open arrives here instead of starting a second copy.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLink(intent)
    }

    /** cosmoscope://sky?... links. A link that is not understood says so instead of silently opening the default view. */
    private fun handleLink(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW && intent.data?.scheme == "cosmoscope") {
            if (!LinkInbox.fromIntent(intent)) Toast.makeText(this, "Cosmoscope did not understand that link.", Toast.LENGTH_LONG).show()
        }
    }

    // Coming back to the front: ask MuCephei again where the person's notes point (only if that layer is on).
    override fun onResume() {
        super.onResume()
        app.cosmoscope.link.NotePins.refresh(applicationContext)
    }

    // Gamepad and volume keys are offered to the sky first. B acts as Back (some pads do not send BACK themselves).
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_B) {
            if (event.action == KeyEvent.ACTION_UP) onBackPressedDispatcher.onBackPressed()
            return true
        }
        if (GamepadInput.onKey(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (GamepadInput.onMotion(event)) return true
        return super.dispatchGenericMotionEvent(event)
    }
}