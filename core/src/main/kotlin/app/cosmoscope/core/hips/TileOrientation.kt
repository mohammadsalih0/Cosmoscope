package app.cosmoscope.core.hips

/**
 * How a tile IMAGE maps onto its HEALPix diamond. The HiPS spec text does not state the pixel
 * layout inside a tile, so all 8 possibilities (the symmetries of a square) are modelled.
 *
 * Inputs: a = image column fraction (0 = left .. 1 = right), b = image row fraction (0 = top .. 1 = bottom).
 * Outputs: u, v = fraction along the HEALPix face axes ix and iy (ix points toward the east vertex,
 * iy toward the west vertex; origin = south vertex).
 *
 *  L1  u=a    v=1-b   S bottom-left,  E bottom-right  (first guess; shown WRONG on device)
 *  L2  u=a    v=b     S top-left,     E top-right
 *  L3  u=1-b  v=a     S bottom-left,  E top-left      (second guess; shown WRONG on device)
 *  L4  u=b    v=a     S top-left,     E bottom-left   (CONFIRMED on device, DSS2 colour via the ESA mirror: the star Aludra
 *                                                       landed exactly on its catalogue position, no tile seams)
 *  L5  u=1-a  v=1-b   S bottom-right, E bottom-left
 *  L6  u=1-a  v=b     S top-right,    E top-left
 *  L7  u=1-b  v=1-a   S bottom-right, E top-right
 *  L8  u=b    v=1-a   S top-right,    E bottom-right
 *
 * L4 was identified by cycling all 8 on a real device (2026-11-20). In image terms: column = iy, row from the top = ix.
 * The other seven are kept only as documentation and for tests; delete them if you want to simplify.
 */
enum class TileOrientation {
    L1, L2, L3, L4, L5, L6, L7, L8;

    /** Writes (u, v) for image position (a, b) into out[0], out[1]. */
    fun map(a: Double, b: Double, out: DoubleArray) {
        when (this) {
            L1 -> { out[0] = a; out[1] = 1.0 - b }
            L2 -> { out[0] = a; out[1] = b }
            L3 -> { out[0] = 1.0 - b; out[1] = a }
            L4 -> { out[0] = b; out[1] = a }
            L5 -> { out[0] = 1.0 - a; out[1] = 1.0 - b }
            L6 -> { out[0] = 1.0 - a; out[1] = b }
            L7 -> { out[0] = 1.0 - b; out[1] = 1.0 - a }
            L8 -> { out[0] = b; out[1] = 1.0 - a }
        }
    }

    fun next(): TileOrientation = entries[(ordinal + 1) % entries.size]

    companion object {
        val DEFAULT = L4
    }
}
