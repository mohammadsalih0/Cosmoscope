package app.cosmoscope.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.cosmoscope.settings.SettingsStore

/**
 * One place that decides whether the app may use the network right now. With "Wi-Fi only" on, downloads are refused
 * while the active connection is metered (this is the system's own notion of a connection that may cost money;
 * ordinary Wi-Fi is unmetered). A refused download is reported as a network ERROR with the reason, never as "not found".
 * Installed once by the screen; until then everything is allowed.
 */
object NetworkGate {
    @Volatile private var check: () -> String? = { null }

    fun install(context: Context, settings: SettingsStore) {
        val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java)
        check = {
            if (!settings.wifiOnly) null
            else {
                val caps = cm?.let { m -> m.activeNetwork?.let { net -> m.getNetworkCapabilities(net) } }
                // No network, or unknown: let the request run and fail with its own honest error.
                if (caps == null || caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) null
                else "Wi-Fi only is on and this connection is metered."
            }
        }
    }

    /** Null when downloading is allowed; otherwise the reason to show. */
    fun blockedReason(): String? = check()
}
