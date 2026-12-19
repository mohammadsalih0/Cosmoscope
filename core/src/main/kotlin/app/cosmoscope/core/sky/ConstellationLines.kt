package app.cosmoscope.core.sky

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One constellation's stick figure: each polyline is [ra0, dec0, ra1, dec1, ...] in degrees (J2000). */
class Constellation(val id: String, val name: String, val polylines: List<DoubleArray>)

/**
 * Reads the constellation-lines GeoJSON bundled with the app (celestial_data by dieghernan, derived from d3-celestial by Olaf Frohn, BSD-3-Clause).
 * Checked against the real file: MultiLineString per constellation, coordinates [longitude, latitude] where longitude is
 * right ascension in degrees wrapped to -180..180 (Almach is [30.9748, 42.3297]; Apus alpha has a negative longitude) and latitude is declination.
 * Anything that does not look like that is skipped rather than guessed.
 */
object ConstellationLines {
    fun parse(text: String): List<Constellation> {
        val root = try { Json.parseToJsonElement(text).jsonObject } catch (e: Exception) { return emptyList() }
        val features = root["features"] as? JsonArray ?: return emptyList()
        val out = ArrayList<Constellation>()
        for (f in features) {
            try {
                val o = f.jsonObject
                val props = o["properties"]?.jsonObject ?: continue
                val geo = o["geometry"]?.jsonObject ?: continue
                if (geo["type"]?.jsonPrimitive?.content != "MultiLineString") continue
                val lines = ArrayList<DoubleArray>()
                for (line in geo["coordinates"]!!.jsonArray) {
                    val pts = line.jsonArray
                    if (pts.size < 2) continue
                    val a = DoubleArray(pts.size * 2)
                    var ok = true
                    for ((i, p) in pts.withIndex()) {
                        val pair = p.jsonArray
                        val lon = pair[0].jsonPrimitive.double
                        val lat = pair[1].jsonPrimitive.double
                        if (!lon.isFinite() || !lat.isFinite() || lat < -90.0 || lat > 90.0) { ok = false; break }
                        a[2 * i] = ((lon % 360.0) + 360.0) % 360.0
                        a[2 * i + 1] = lat
                    }
                    if (ok) lines += a
                }
                val id = props["id"]?.jsonPrimitive?.content ?: continue
                val name = props["name"]?.jsonPrimitive?.content ?: id
                if (lines.isNotEmpty()) out += Constellation(id, name, lines)
            } catch (e: Exception) { /* skip one bad feature */ }
        }
        return out
    }

    /** Points along the shorter way between two sky positions, at most [maxStepDeg] apart (straight in RA/Dec: fine for short figure lines). */
    fun interpolate(ra0: Double, dec0: Double, ra1: Double, dec1: Double, maxStepDeg: Double, out: (Double, Double) -> Unit) {
        val dRa = ((ra1 - ra0 + 540.0) % 360.0) - 180.0
        val dDec = dec1 - dec0
        val n = kotlin.math.ceil(kotlin.math.hypot(dRa * kotlin.math.cos(Math.toRadians((dec0 + dec1) / 2)), dDec) / maxStepDeg).toInt().coerceAtLeast(1)
        for (i in 0..n) {
            val t = i.toDouble() / n
            out((((ra0 + dRa * t) % 360.0) + 360.0) % 360.0, dec0 + dDec * t)
        }
    }
}
