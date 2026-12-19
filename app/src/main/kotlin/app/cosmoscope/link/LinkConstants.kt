package app.cosmoscope.link

/** Names shared by every part of the Link API (see INTEGRATION.md). */
object LinkConstants {
    const val API = 1

    const val COSMOSCOPE_PKG = "app.cosmoscope"
    const val MUCEPHEI_PKG = "com.mucephei.app"

    const val COSMOSCOPE_AUTHORITY = "app.cosmoscope.link"
    const val MUCEPHEI_AUTHORITY = "com.mucephei.app.link"

    const val ACTION_PAIR = "app.link.v1.PAIR"
    const val ACTION_SET_WALLPAPER = "app.link.v1.SET_WALLPAPER"

    /** Bound service for answers that arrive in pieces. Values must match MuCephei's LinkConstants. */
    const val ACTION_BIND = "app.link.v1.BIND"
    const val MSG_ASK = 1        // client -> service: Bundle "request" = the ai.ask request JSON
    const val MSG_CANCEL = 2     // client -> service: Bundle "id" = the request id to stop
    const val MSG_PARTIAL = 11   // service -> client: Bundle "text" = the whole answer so far
    const val MSG_DONE = 12      // service -> client: Bundle "response" = the final response JSON

    /** meta.hello "features" entry: MuCephei can attach a picture to notes.create (image_uri, image_alt). */
    const val FEATURE_NOTES_IMAGE = "notes.image"

    const val SKY_SCHEME = "cosmoscope"
    const val SKY_HOST = "sky"

    /**
     * Where a person can get MuCephei when it is not installed: its public release page (releases are published
     * there by the project's own release process). The phone's browser downloads the APK and Android's installer
     * asks the person to confirm. Cosmoscope never installs anything itself and needs no install permission.
     */
    const val MUCEPHEI_INSTALL_URL = "https://github.com/mohammadsalih0/MuCephei/releases/latest"

    /** Only these packages can be linked in this build. */
    val PARTNERS = setOf(MUCEPHEI_PKG)

    // What MuCephei may do HERE. A closed list; there is no "do anything" scope.
    const val SCOPE_SKY_RESOLVE = "sky:resolve"
    val DEFAULT_PARTNER_SCOPES = setOf(SCOPE_SKY_RESOLVE)
    val SCOPE_WORDS = mapOf(SCOPE_SKY_RESOLVE to "look up an object name (such as M 31) in Cosmoscope's offline catalogue")
}
