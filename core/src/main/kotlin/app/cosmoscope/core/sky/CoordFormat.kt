package app.cosmoscope.core.sky

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** Readable sky coordinates: "00h 42m 44.3s" and "+41° 16′ 07.5″". Rounds to 0.1 s without 60-second glitches. */
object CoordFormat {
    fun ra(raDeg: Double): String {
        val tenths = (((raDeg % 360.0) + 360.0) % 360.0 / 15.0 * 36000.0).roundToLong() % 864000L
        return String.format(Locale.ROOT, "%02dh %02dm %04.1fs", tenths / 36000, tenths % 36000 / 600, (tenths % 600) / 10.0)
    }

    fun dec(decDeg: Double): String {
        val t = (abs(decDeg) * 36000.0).roundToLong()
        val sign = if (decDeg < 0 && t > 0) "-" else "+"
        return String.format(Locale.ROOT, "%s%02d° %02d′ %04.1f″", sign, t / 36000, t % 36000 / 600, (t % 600) / 10.0)
    }
}
