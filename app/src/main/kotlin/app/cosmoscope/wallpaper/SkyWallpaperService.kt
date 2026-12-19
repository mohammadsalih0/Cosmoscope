package app.cosmoscope.wallpaper

import android.graphics.Color as AColor
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.text.TextPaint
import android.text.TextUtils
import android.view.SurfaceHolder
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.cosmoscope.core.hips.TilePlan
import app.cosmoscope.core.hips.TileSelector
import app.cosmoscope.core.sky.SkyCamera
import app.cosmoscope.data.NetworkGate
import app.cosmoscope.settings.SettingsStore
import app.cosmoscope.sky.CuratedSurveys
import app.cosmoscope.sky.HipsRenderer
import app.cosmoscope.sky.SkyController
import app.cosmoscope.sky.SurveyState
import app.cosmoscope.ui.theme.CosmosColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Live wallpaper (7.4): the view chosen under Wallpaper in the \u25BE menu, drifting slowly across the sky, dimmed. Uses the same survey
 * loader, tile cache and offline areas as the app. The survey credit line is drawn at the bottom, always (house rule).
 * Draws about 12 times a second while visible and nothing while hidden. Written from memory of the WallpaperService API and
 * NOT compiled or run by the assistant.
 */
class SkyWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = SkyEngine()

    private inner class SkyEngine : Engine() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val handler = Handler(Looper.getMainLooper())
        private val settings = SettingsStore(applicationContext)
        private val controller = SkyController(applicationContext, scope)
        private val renderer = HipsRenderer()
        private val drawScope = CanvasDrawScope()
        private val creditPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb(190, 255, 255, 255); textSize = 28f }

        private var width = 0
        private var height = 0
        private var visible = false
        private var plan: TilePlan? = null
        private var planAt = 0L
        private var startedAt = System.nanoTime()

        private val tick = object : Runnable {
            override fun run() {
                if (!visible) return
                drawFrame()
                handler.postDelayed(this, FRAME_MS)
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            NetworkGate.install(applicationContext, settings)
            val chosen = CuratedSurveys.all.firstOrNull { it.label == settings.wallpaperSurvey } ?: CuratedSurveys.default
            controller.select(chosen)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
            super.onSurfaceChanged(holder, format, w, h)
            width = w; height = h
            plan = null
        }

        override fun onVisibilityChanged(isVisible: Boolean) {
            visible = isVisible
            handler.removeCallbacks(tick)
            if (isVisible) handler.post(tick)
        }

        override fun onDestroy() {
            visible = false
            handler.removeCallbacks(tick)
            scope.cancel()
            super.onDestroy()
        }

        private fun drawFrame() {
            if (width <= 0 || height <= 0) return
            val holder = surfaceHolder
            val canvas = holder.lockCanvas() ?: return
            try {
                val ready = controller.state as? SurveyState.Ready
                val elapsedSec = (System.nanoTime() - startedAt) / 1e9
                val camera = SkyCamera(
                    raDeg = ((settings.wallpaperRa + elapsedSec * DRIFT_DEG_PER_SEC) % 360.0 + 360.0) % 360.0,
                    decDeg = settings.wallpaperDec,
                    fovDeg = settings.wallpaperFov,
                )
                val nowMs = System.currentTimeMillis()
                if (ready != null && (plan == null || nowMs - planAt > PLAN_EVERY_MS)) {
                    val p = TileSelector.plan(camera, ready.survey, width.toDouble(), height.toDouble())
                    plan = p; planAt = nowMs
                    controller.request(p)
                }
                drawScope.draw(Density(1f), LayoutDirection.Ltr, Canvas(canvas), Size(width.toFloat(), height.toFloat())) {
                    drawRect(CosmosColors.Void)
                    plan?.let { renderer.draw(this, camera, it, controller.memory, controller.allsky) }
                    drawRect(Color.Black.copy(alpha = 0.35f))                    // dimmed so icons stay readable
                }
                val credit = ready?.survey?.credit?.creditLine()
                if (credit != null) {
                    val text = TextUtils.ellipsize(credit, creditPaint, width - 48f, TextUtils.TruncateAt.END).toString()
                    canvas.drawText(text, 24f, height - 56f, creditPaint)
                }
            } finally {
                holder.unlockCanvasAndPost(canvas)
            }
        }
    }

    private companion object {
        const val FRAME_MS = 80L                  // about 12 frames a second
        const val PLAN_EVERY_MS = 700L
        const val DRIFT_DEG_PER_SEC = 0.05        // 3 degrees a minute
    }
}
