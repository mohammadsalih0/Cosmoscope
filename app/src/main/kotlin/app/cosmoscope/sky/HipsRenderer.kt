package app.cosmoscope.sky

import android.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import app.cosmoscope.core.hips.TileGeometry
import app.cosmoscope.core.hips.TileKey
import app.cosmoscope.core.hips.TilePlan
import app.cosmoscope.core.sky.SkyCamera
import kotlin.math.pow

/**
 * Draws HiPS tiles by warping each decoded tile over a vertex mesh whose vertices are the tile's
 * HEALPix grid points projected through the camera (the spec's "more control points than the 4
 * corners" improvement). Levels are drawn coarse to fine, so coarser tiles show through while
 * finer ones load. Tiles come from the memory cache, or for order 3 from the Allsky preview.
 * Small on-screen tiles use a 4x4 mesh instead of 8x8 to keep whole-sky views cheap.
 * Allocation-free per frame once grids are cached. Main thread only.
 */
class HipsRenderer {
    private val paint = Paint().apply { isFilterBitmap = true }
    private val grids8 = HashMap<TileKey, DoubleArray>()
    private val grids4 = HashMap<TileKey, DoubleArray>()
    private val verts = FloatArray((TileGeometry.MESH + 1) * (TileGeometry.MESH + 1) * 2)
    private val tmp = DoubleArray(2)

    fun draw(scope: DrawScope, camera: SkyCamera, plan: TilePlan, memory: TileMemoryCache, allsky: AllskyStore?) {
        val w = scope.size.width.toDouble()
        val h = scope.size.height.toDouble()
        val canvas = scope.drawContext.canvas.nativeCanvas
        if (grids8.size > 800) grids8.clear()
        if (grids4.size > 1200) grids4.clear()
        for (level in plan.levels) {
            val tilePx = plan.order3TilePx * 2.0.pow(3 - level.order)
            val n = if (tilePx < 160.0) 4 else TileGeometry.MESH
            val cache = if (n == 4) grids4 else grids8
            for (key in level.tiles) {
                val bitmap = memory.get(key) ?: allsky?.get(key) ?: continue
                val grid = cache.getOrPut(key) { TileGeometry.gridRaDec(key, n) }
                if (!projectGrid(grid, camera, w, h)) continue
                canvas.drawBitmapMesh(bitmap, n, n, verts, 0, null, 0, paint)
            }
        }
    }

    /** Fills [verts]; false if any vertex is behind the camera or the tile is fully off-screen. */
    private fun projectGrid(grid: DoubleArray, camera: SkyCamera, w: Double, h: Double): Boolean {
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        var i = 0
        while (i < grid.size) {
            if (!camera.projectInto(grid[i], grid[i + 1], w, h, tmp)) return false
            val x = tmp[0].toFloat(); val y = tmp[1].toFloat()
            verts[i] = x; verts[i + 1] = y
            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
            i += 2
        }
        return !(maxX < 0f || minX > w || maxY < 0f || minY > h)
    }
}
