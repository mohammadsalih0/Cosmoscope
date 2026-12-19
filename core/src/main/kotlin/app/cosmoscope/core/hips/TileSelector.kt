package app.cosmoscope.core.hips

import app.cosmoscope.core.healpix.Healpix
import app.cosmoscope.core.sky.SkyCamera
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class LevelTiles(val order: Int, val tiles: List<TileKey>)

/** Levels are ordered coarse to fine: draw in this order; request in this order. */
data class TilePlan(
    val targetOrder: Int,
    val levels: List<LevelTiles>,
    /** Approximate on-screen size (pixels) of one order-3 tile at the view centre. */
    val order3TilePx: Double,
) {
    val requestOrder: List<TileKey> get() = levels.flatMap { it.tiles }

    /**
     * At most [max] tiles to request, coarse levels first so something shows quickly, but the finest level is
     * never starved: coarse levels together get at most half of [max] (nearest the centre first), the finest
     * level gets everything that is left. Taking the first [max] of [requestOrder] instead would let a wide view's
     * coarse tiles use the whole budget and the sharp tiles would never be asked for.
     */
    fun requestsWithin(max: Int): List<TileKey> {
        require(max > 0) { "max must be positive" }
        if (levels.isEmpty()) return emptyList()
        val coarse = levels.dropLast(1)
        val perCoarse = if (coarse.isEmpty()) 0 else (max / 2) / coarse.size
        val first = coarse.flatMap { it.tiles.take(perCoarse) }
        return first + levels.last().tiles.take(max - first.size)
    }
}

object TileSelector {
    const val MIN_RENDER_ORDER = 3      // orders 0-2 may be omitted by surveys and are very distorted
    const val EXTRA_COARSE_LEVELS = 2   // keep this many coarser levels as fallback while loading
    const val DEFAULT_PIXEL_RATIO = 1.5 // tile pixels may be up to 1.5x a screen pixel (saves data)

    fun targetOrder(survey: HipsSurvey, camera: SkyCamera, viewHeightPx: Double,
                    pixelRatio: Double = DEFAULT_PIXEL_RATIO): Int {
        val pxRad = camera.pixelAngleRad(viewHeightPx) * pixelRatio
        val k = ceil(ln(sqrt(PI / 3.0) / (survey.tileWidth * pxRad)) / ln(2.0)).toInt()
        val lower = max(survey.minOrder, min(MIN_RENDER_ORDER, survey.maxOrder))
        return max(lower, min(k, survey.maxOrder))
    }

    fun plan(camera: SkyCamera, survey: HipsSurvey, widthPx: Double, heightPx: Double): TilePlan {
        val target = targetOrder(survey, camera, heightPx)
        val lower = max(survey.minOrder, min(MIN_RENDER_ORDER, survey.maxOrder))
        val orders = sortedSetOf(lower)
        for (o in (target - EXTRA_COARSE_LEVELS)..target) if (o >= lower) orders.add(o)
        val order3TileAngle = sqrt(4.0 * PI / Healpix.pixelCount(3).toDouble())
        return TilePlan(
            target,
            orders.map { LevelTiles(it, visibleTiles(camera, widthPx, heightPx, it)) },
            order3TileAngle / camera.pixelAngleRad(heightPx),
        )
    }

    /** Tiles covering the screen at [order], nearest to the screen centre first. */
    fun visibleTiles(camera: SkyCamera, widthPx: Double, heightPx: Double, order: Int): List<TileKey> {
        val tileAngle = sqrt(4.0 * PI / Healpix.pixelCount(order).toDouble())
        val tilePx = tileAngle / camera.pixelAngleRad(heightPx)
        var step = (tilePx * 0.4).coerceIn(24.0, 160.0)
        while ((widthPx / step + 5) * (heightPx / step + 5) > 4000) step *= 1.25

        val nearest = HashMap<Long, Double>()
        val p = DoubleArray(2)
        fun sample(x: Double, y: Double) {
            camera.unprojectInto(x, y, widthPx, heightPx, p)
            val ipix = Healpix.angToNested(order, p[0], p[1])
            val d = hypot(x - widthPx / 2, y - heightPx / 2)
            val prev = nearest[ipix]
            if (prev == null || d < prev) nearest[ipix] = d
        }
        sample(widthPx / 2, heightPx / 2) // the exact centre tile is always first
        // Two steps of margin beyond the screen: the plan is computed off the main thread, so the
        // camera may move a little before it is applied.
        val margin = 2 * step
        var y = -margin
        while (y <= heightPx + margin) {
            var x = -margin
            while (x <= widthPx + margin) {
                sample(x, y)
                x += step
            }
            y += step
        }
        return nearest.entries.sortedBy { it.value }.map { TileKey(order, it.key) }
    }
}
