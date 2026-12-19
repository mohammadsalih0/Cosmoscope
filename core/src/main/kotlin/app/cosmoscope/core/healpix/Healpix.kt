package app.cosmoscope.core.healpix

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.sin
import kotlin.math.sqrt

/** Face index and in-face grid coordinates of a NESTED HEALPix pixel. */
data class Xyf(val face: Int, val ix: Long, val iy: Long)

/**
 * HEALPix (NESTED scheme) math needed by HiPS. The algorithm was validated against known
 * values, nesting invariants and the HiPS spec's size table using a Python mirror (see docs).
 * Angles: RA/Dec in degrees at the API boundary.
 */
object Healpix {
    private val JRLL = intArrayOf(2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4)
    private val JPLL = intArrayOf(1, 3, 5, 7, 0, 2, 4, 6, 1, 3, 5, 7)
    private const val TWO_PI = 2.0 * PI
    private const val HALF_PI = 0.5 * PI

    fun pixelCount(order: Int): Long = 12L shl (2 * order)

    fun nestedToXyf(order: Int, ipix: Long): Xyf {
        val perFace = 1L shl (2 * order)
        val face = (ipix / perFace).toInt()
        val s = ipix and (perFace - 1)
        return Xyf(face, compressBits(s), compressBits(s shr 1))
    }

    fun xyfToNested(order: Int, face: Int, ix: Long, iy: Long): Long =
        (face.toLong() shl (2 * order)) or spreadBits(ix) or (spreadBits(iy) shl 1)

    /**
     * Position inside a face. [x] and [y] are fractions (0..1) of the face along the ix and iy
     * axes. Writes RA and Dec (degrees) into out[0], out[1].
     */
    fun faceFractionToRaDec(face: Int, x: Double, y: Double, out: DoubleArray) {
        val jr = JRLL[face] - x - y
        val nr: Double
        val z: Double
        if (jr < 1.0) {
            nr = jr
            z = 1.0 - nr * nr / 3.0
        } else if (jr > 3.0) {
            nr = 4.0 - jr
            z = nr * nr / 3.0 - 1.0
        } else {
            nr = 1.0
            z = (2.0 - jr) * 2.0 / 3.0
        }
        var tmp = JPLL[face] * nr + x - y
        if (tmp < 0.0) tmp += 8.0
        if (tmp >= 8.0) tmp -= 8.0
        val phi = if (nr < 1e-15) 0.0 else (0.25 * PI * tmp) / nr
        out[0] = Math.toDegrees(phi)
        out[1] = Math.toDegrees(asin(z.coerceIn(-1.0, 1.0)))
    }

    /** NESTED index of the pixel containing (raDeg, decDeg) at [order]. */
    fun angToNested(order: Int, raDeg: Double, decDeg: Double): Long {
        val nside = 1L shl order
        val z = sin(Math.toRadians(decDeg))
        var phi = Math.toRadians(raDeg) % TWO_PI
        if (phi < 0.0) phi += TWO_PI
        val za = kotlin.math.abs(z)
        val tt = phi / HALF_PI // 0 <= tt < 4
        val face: Int
        val ix: Long
        val iy: Long
        if (za <= 2.0 / 3.0) {
            val t1 = nside * (0.5 + tt)
            val t2 = nside * z * 0.75
            val jp = (t1 - t2).toLong()
            val jm = (t1 + t2).toLong()
            val ifp = jp / nside
            val ifm = jm / nside
            face = when {
                ifp == ifm -> (ifp or 4L).toInt()
                ifp < ifm -> ifp.toInt()
                else -> (ifm + 8L).toInt()
            }
            ix = jm and (nside - 1)
            iy = nside - (jp and (nside - 1)) - 1
        } else {
            val ntt = minOf(tt.toInt(), 3)
            val tp = tt - ntt
            val tmp = nside * sqrt(3.0 * (1.0 - za))
            val jp = minOf((tp * tmp).toLong(), nside - 1)
            val jm = minOf(((1.0 - tp) * tmp).toLong(), nside - 1)
            if (z >= 0.0) {
                face = ntt
                ix = nside - jm - 1
                iy = nside - jp - 1
            } else {
                face = ntt + 8
                ix = jp
                iy = jm
            }
        }
        return xyfToNested(order, face, ix, iy)
    }

    internal fun spreadBits(v: Long): Long {
        var x = v and 0xFFFFFFFFL
        x = (x or (x shl 16)) and 0x0000FFFF0000FFFFL
        x = (x or (x shl 8)) and 0x00FF00FF00FF00FFL
        x = (x or (x shl 4)) and 0x0F0F0F0F0F0F0F0FL
        x = (x or (x shl 2)) and 0x3333333333333333L
        x = (x or (x shl 1)) and 0x5555555555555555L
        return x
    }

    internal fun compressBits(v: Long): Long {
        var x = v and 0x5555555555555555L
        x = (x or (x shr 1)) and 0x3333333333333333L
        x = (x or (x shr 2)) and 0x0F0F0F0F0F0F0F0FL
        x = (x or (x shr 4)) and 0x00FF00FF00FF00FFL
        x = (x or (x shr 8)) and 0x0000FFFF0000FFFFL
        x = (x or (x shr 16)) and 0x00000000FFFFFFFFL
        return x
    }
}
