package app.cosmoscope.link

import android.content.Intent
import app.cosmoscope.sky.CuratedSurveys
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Receives cosmoscope://sky links. The sky lives inside the screen, so the activity parks the request here and the screen
 * collects it. `replay = 1` keeps a link that started the app until the screen exists.
 *
 *   cosmoscope://sky?ra=<deg>&dec=<deg>[&fov=<deg>][&survey=dss2|desi|decaps][&name=<label>]
 * ra 0..360, dec -90..90, fov 0.01..160 (vertical field, as SkyCamera). Anything else is rejected, not guessed.
 */
object LinkInbox {
    data class Show(val raDeg: Double, val decDeg: Double, val fovDeg: Double?, val surveyKey: String?, val name: String?)

    val commands = MutableSharedFlow<Show>(replay = 1, extraBufferCapacity = 4)

    /** Returns true if [intent] was a valid sky link (and queues it), false if it was a link we do not understand. */
    fun fromIntent(intent: Intent?): Boolean {
        val u = intent?.data ?: return false
        if (intent.action != Intent.ACTION_VIEW || u.scheme != LinkConstants.SKY_SCHEME || u.host != LinkConstants.SKY_HOST) return false
        val ra = u.getQueryParameter("ra")?.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..360.0 } ?: return false
        val dec = u.getQueryParameter("dec")?.toDoubleOrNull()?.takeIf { it.isFinite() && it in -90.0..90.0 } ?: return false
        val fov = u.getQueryParameter("fov")?.toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceIn(0.01, 160.0)
        val survey = u.getQueryParameter("survey")?.take(40)?.takeIf { CuratedSurveys.byLink(it) != null }
        val name = u.getQueryParameter("name")?.filter { it.code >= 0x20 }?.trim()?.take(80)?.ifEmpty { null }
        commands.tryEmit(Show(ra, dec, fov, survey, name))
        return true
    }
}
