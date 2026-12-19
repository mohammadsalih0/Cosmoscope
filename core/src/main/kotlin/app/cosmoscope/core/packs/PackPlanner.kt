package app.cosmoscope.core.packs

import app.cosmoscope.core.hips.HipsSurvey
import app.cosmoscope.core.hips.TileKey
import app.cosmoscope.core.hips.TileSelector
import app.cosmoscope.core.sky.SkyCamera
import kotlin.math.max
import kotlin.math.min

/** Which tiles an "offline area" holds: the current view at every level the viewer would use, from the coarsest up to the sharpness the screen needs now. */
object PackPlanner {
    const val MAX_TILES = 600

    /** Coarse levels first; when the total is over [maxTiles] the sharpest level is cut (farthest from the centre first). */
    fun plan(camera: SkyCamera, survey: HipsSurvey, widthPx: Double, heightPx: Double, maxTiles: Int = MAX_TILES): List<TileKey> {
        require(maxTiles > 0) { "maxTiles must be positive" }
        val target = TileSelector.targetOrder(survey, camera, heightPx)
        val lower = max(survey.minOrder, min(TileSelector.MIN_RENDER_ORDER, survey.maxOrder))
        val levels = (lower..target).map { TileSelector.visibleTiles(camera, widthPx, heightPx, it) }
        if (levels.isEmpty()) return emptyList()
        val coarse = levels.dropLast(1).flatten()
        val room = (maxTiles - coarse.size).coerceAtLeast(0)
        return (coarse + levels.last().take(room)).take(maxTiles)
    }
}
