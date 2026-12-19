package app.cosmoscope.core.color

import java.nio.ByteBuffer
import java.nio.ByteOrder

class FitsFormatException(message: String) : RuntimeException(message)

/** Header cards of one HDU. When a keyword repeats, the FIRST value wins. Values are raw text (strings unquoted). */
class FitsHeader(private val values: Map<String, String>) {
    fun string(key: String): String? = values[key]
    fun int(key: String): Int? = values[key]?.toIntOrNull()
    fun double(key: String): Double? = values[key]?.replace('D', 'E')?.toDoubleOrNull()
}

/**
 * Image planes of one HDU, in FITS order: x grows to the right, y grows UP (row 0 is the bottom row).
 * A 2-D image has one plane; a 3-D cube has NAXIS3 planes (the third axis is NOT assumed to be wavelength:
 * the sample WFPC2 cube holds the 4 detector chips of one filter).
 */
class FitsImage(val width: Int, val height: Int, val planes: List<FloatArray>, val header: FitsHeader) {
    fun pixel(plane: Int, x: Int, y: Int): Float = planes[plane][y * width + x]

    /** Filter pivot wavelength in nm from PHOTPLAM (Angstrom in HST headers). Null when absent: never guessed. */
    val pivotWavelengthNm: Double? get() = header.double("PHOTPLAM")?.takeIf { it > 0 }?.div(10.0)

    /** Sky coordinates when the header has a plain TAN projection with a CD matrix; otherwise null (never guessed). */
    val wcs: TanWcs? get() = TanWcs.fromHeader(header)
}

/** Reads FITS image HDUs from memory (big-endian data, BITPIX 8/16/32/-32/-64, BSCALE/BZERO/BLANK applied). */
object FitsReader {
    private const val BLOCK = 2880
    private const val CARD = 80

    /** Reads HDU number [hduIndex] (0 = primary). Anything that is not a readable image throws [FitsFormatException]. */
    fun read(bytes: ByteArray, hduIndex: Int = 0): FitsImage {
        var pos = 0
        var index = 0
        while (true) {
            if (pos + BLOCK > bytes.size) throw FitsFormatException("HDU $hduIndex not found (file ends after $index HDUs)")
            val (header, dataStart) = parseHeader(bytes, pos)
            val bitpix = header.int("BITPIX") ?: throw FitsFormatException("no BITPIX")
            val naxis = header.int("NAXIS") ?: throw FitsFormatException("no NAXIS")
            val dims = (1..naxis).map { header.int("NAXIS$it") ?: throw FitsFormatException("no NAXIS$it") }
            val count = if (naxis == 0) 0L else dims.fold(1L) { a, b -> a * b }
            val dataBytes = count * (kotlin.math.abs(bitpix) / 8) +
                (header.int("PCOUNT") ?: 0).toLong().let { if (index == 0) 0L else it }
            if (index == hduIndex) {
                val type = header.string(if (index == 0) "SIMPLE" else "XTENSION")
                if (index > 0 && type != "IMAGE") throw FitsFormatException("HDU $index is a '$type', not an image")
                if (naxis !in 2..3) throw FitsFormatException("need 2 or 3 axes, found $naxis")
                if (count * 4 > Int.MAX_VALUE) throw FitsFormatException("image too large for memory")
                if (dataStart + dataBytes > bytes.size) throw FitsFormatException("file is truncated")
                return decode(bytes, dataStart, header, bitpix, dims)
            }
            pos = dataStart + (((dataBytes + BLOCK - 1) / BLOCK) * BLOCK).toInt()
            index++
        }
    }

    private fun parseHeader(bytes: ByteArray, start: Int): Pair<FitsHeader, Int> {
        val map = LinkedHashMap<String, String>()
        var p = start
        var ended = false
        while (!ended) {
            if (p + BLOCK > bytes.size) throw FitsFormatException("header has no END card")
            for (i in 0 until BLOCK / CARD) {
                val card = String(bytes, p + i * CARD, CARD, Charsets.ISO_8859_1)
                val key = card.substring(0, 8).trim()
                if (key == "END") { ended = true; break }
                if (card[8] != '=' || key.isEmpty()) continue
                map.putIfAbsent(key, cardValue(card.substring(10)))
            }
            p += BLOCK
        }
        return FitsHeader(map) to p
    }

    private fun cardValue(raw: String): String {
        val s = raw.trim()
        if (s.startsWith("'")) {                      // string: '' is an escaped quote; comment follows the closing quote
            val sb = StringBuilder()
            var i = 1
            while (i < s.length) {
                if (s[i] == '\'') {
                    if (i + 1 < s.length && s[i + 1] == '\'') { sb.append('\''); i += 2; continue }
                    break
                }
                sb.append(s[i]); i++
            }
            return sb.toString().trimEnd()
        }
        return s.substringBefore('/').trim()
    }

    private fun decode(bytes: ByteArray, start: Int, h: FitsHeader, bitpix: Int, dims: List<Int>): FitsImage {
        val w = dims[0]; val ht = dims[1]; val nPlanes = if (dims.size == 3) dims[2] else 1
        if (w <= 0 || ht <= 0 || nPlanes <= 0) throw FitsFormatException("bad axis length")
        val bscale = h.double("BSCALE") ?: 1.0
        val bzero = h.double("BZERO") ?: 0.0
        val blank = if (bitpix > 0) h.double("BLANK") else null
        val buf = ByteBuffer.wrap(bytes, start, bytes.size - start).order(ByteOrder.BIG_ENDIAN)
        val n = w * ht
        val planes = List(nPlanes) {
            FloatArray(n) {
                val raw: Double = when (bitpix) {
                    8 -> (buf.get().toInt() and 0xFF).toDouble()
                    16 -> buf.short.toDouble()
                    32 -> buf.int.toDouble()
                    -32 -> buf.float.toDouble()
                    -64 -> buf.double
                    else -> throw FitsFormatException("unsupported BITPIX $bitpix")
                }
                if (blank != null && raw == blank) Float.NaN else (raw * bscale + bzero).toFloat()
            }
        }
        return FitsImage(w, ht, planes, h)
    }
}
