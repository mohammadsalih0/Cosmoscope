package app.cosmoscope.settings

import android.content.Context

/** Small on-device settings (SharedPreferences, private to the app). */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var reduceTransparency: Boolean
        get() = prefs.getBoolean(KEY_REDUCE_TRANSPARENCY, false)
        set(value) { prefs.edit().putBoolean(KEY_REDUCE_TRANSPARENCY, value).apply() }

    /** Hide the toolbar and info card after a few idle seconds (tap empty sky to bring them back). The credit line is never hidden. */
    var autoHideChrome: Boolean
        get() = prefs.getBoolean(KEY_AUTOHIDE, true)
        set(value) { prefs.edit().putBoolean(KEY_AUTOHIDE, value).apply() }

    /** Refuse downloads on a metered connection (see NetworkGate). Imagery already saved on the phone still shows. */
    var wifiOnly: Boolean
        get() = prefs.getBoolean(KEY_WIFI_ONLY, false)
        set(value) { prefs.edit().putBoolean(KEY_WIFI_ONLY, value).apply() }

    /** Size limit of the saved sky tiles on this phone, in megabytes (a preset from [CACHE_CHOICES_MB] or a custom size between [CACHE_MIN_CUSTOM_MB] and [CACHE_MAX_CUSTOM_MB]). */
    var cacheMb: Int
        get() = prefs.getInt(KEY_CACHE_MB, DEFAULT_CACHE_MB).let { if (it in CACHE_MIN_CUSTOM_MB..CACHE_MAX_CUSTOM_MB) it else DEFAULT_CACHE_MB }
        set(value) { prefs.edit().putInt(KEY_CACHE_MB, if (value in CACHE_MIN_CUSTOM_MB..CACHE_MAX_CUSTOM_MB) value else DEFAULT_CACHE_MB).apply() }

    /** The view the live wallpaper shows (set from Wallpaper in the \u25BE menu). Defaults to the Orion region. */
    var wallpaperRa: Double
        get() = prefs.getFloat("wallpaper_ra", 83.82f).toDouble()
        set(value) { prefs.edit().putFloat("wallpaper_ra", value.toFloat()).apply() }
    var wallpaperDec: Double
        get() = prefs.getFloat("wallpaper_dec", -5.39f).toDouble()
        set(value) { prefs.edit().putFloat("wallpaper_dec", value.toFloat()).apply() }
    var wallpaperFov: Double
        get() = prefs.getFloat("wallpaper_fov", 40f).toDouble().coerceIn(1.0, 160.0)
        set(value) { prefs.edit().putFloat("wallpaper_fov", value.toFloat()).apply() }
    /** Label of the survey (see CuratedSurveys) the wallpaper uses; null = the default survey. */
    var wallpaperSurvey: String?
        get() = prefs.getString("wallpaper_survey", null)
        set(value) { prefs.edit().putString("wallpaper_survey", value).apply() }

    /** Headset lens correction: 0 = off, 1 = default strength, up to 2. */
    var lensStrength: Float
        get() = prefs.getFloat(KEY_LENS, 1f)
        set(value) { prefs.edit().putFloat(KEY_LENS, value.coerceIn(0f, 2f)).apply() }

    /** Headset eye distance: -0.1..0.1 of an eye's width; positive moves the two views apart. */
    var eyeShift: Float
        get() = prefs.getFloat(KEY_EYE, 0f)
        set(value) { prefs.edit().putFloat(KEY_EYE, value.coerceIn(-0.1f, 0.1f)).apply() }

    /** Saved headset profiles (up to [app.cosmoscope.core.viewer.ViewerProfiles.MAX]). */
    var viewerProfiles: List<app.cosmoscope.core.viewer.ViewerProfile>
        get() = app.cosmoscope.core.viewer.ViewerProfiles.decode(prefs.getString(KEY_PROFILES, null))
        set(value) { prefs.edit().putString(KEY_PROFILES, app.cosmoscope.core.viewer.ViewerProfiles.encode(value)).apply() }

    /** Look at an object in the headset for about 2 seconds to select it. */
    var gazeSelect: Boolean
        get() = prefs.getBoolean(KEY_GAZE, true)
        set(value) { prefs.edit().putBoolean(KEY_GAZE, value).apply() }

    /** Draw the Sun and Moon on the sky (computed on the phone from the clock; no network). */
    var showSunMoon: Boolean
        get() = prefs.getBoolean(KEY_SUNMOON, false)
        set(value) { prefs.edit().putBoolean(KEY_SUNMOON, value).apply() }

    /** Headset comfort aids: soft edge vignette, centre dot, slower stick turning, break reminder every 20 minutes. */
    var headsetComfort: Boolean
        get() = prefs.getBoolean(KEY_COMFORT, true)
        set(value) { prefs.edit().putBoolean(KEY_COMFORT, value).apply() }

    /** Draw constellation stick figures. */
    var showConstellations: Boolean
        get() = prefs.getBoolean(KEY_CONST, false)
        set(value) { prefs.edit().putBoolean(KEY_CONST, value).apply() }

    private companion object {
        const val KEY_CONST = "show_constellations"
        const val KEY_COMFORT = "headset_comfort"
        const val KEY_SUNMOON = "show_sun_moon"
        const val KEY_PROFILES = "viewer_profiles"
        const val KEY_GAZE = "gaze_select"
        const val KEY_WIFI_ONLY = "wifi_only"
        const val KEY_CACHE_MB = "tile_cache_mb"
        const val KEY_AUTOHIDE = "auto_hide_chrome"
        const val KEY_LENS = "headset_lens_strength"
        const val KEY_EYE = "headset_eye_shift"
 const val KEY_REDUCE_TRANSPARENCY = "reduce_transparency"
    }
}

/** Cache size presets offered in the \u25BE menu, in megabytes. */
val CACHE_CHOICES_MB: List<Int> = listOf(512, 1024, 2048, 4096, 8192)
/** Allowed range for a typed-in size. */
const val CACHE_MIN_CUSTOM_MB: Int = 128
const val CACHE_MAX_CUSTOM_MB: Int = 65_536
const val DEFAULT_CACHE_MB: Int = 512
