package app.cosmoscope.desktop

import app.cosmoscope.core.cache.DiskCache
import app.cosmoscope.core.hips.FetchResult
import app.cosmoscope.core.hips.HipsSurvey
import app.cosmoscope.core.hips.HipsSurveyLoader
import app.cosmoscope.core.hips.HttpFetcher
import app.cosmoscope.core.hips.TileDiskKeys
import app.cosmoscope.core.hips.TileGeometry
import app.cosmoscope.core.hips.TileKey
import app.cosmoscope.core.hips.TilePlan
import app.cosmoscope.core.hips.TileSelector
import app.cosmoscope.core.sky.SkyCamera
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Dimension
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.imageio.ImageIO
import javax.swing.JFrame
import javax.swing.JPanel
import javax.swing.SwingUtilities
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.math.pow

/**
 * Linux/desktop sky viewer (phase 8): drag to pan, wheel to zoom, same HiPS tiles and credit line as the phone app.
 * Swing + Java2D, blocking HTTP on worker threads (no coroutine library needed). Written from memory of the JDK APIs and
 * NOT compiled or run by the assistant. Not included: search, gallery, Lab, offline areas, settings.
 */
private val SURVEY_URLS = listOf(                      // the same mirrors the phone app tries first for "DSS2 colour"
    "https://skies.esac.esa.int/DSSColor",
    "https://stpubdata.s3.us-east-1.amazonaws.com/mast/skybackgrounds/DSSColor",
    "https://casda.csiro.au/hips/DSS2/color",
    "https://cdn.skies.esac.esa.int/DSSColor",
    "https://alasky.cds.unistra.fr/DSS/DSSColor",
)

private class JdkFetcher : HttpFetcher {
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build()
    override suspend fun get(url: String): FetchResult = try {
        val req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).header("User-Agent", "Cosmoscope-desktop/0.1").GET().build()
        val r = client.send(req, HttpResponse.BodyHandlers.ofByteArray())
        when (r.statusCode()) {
            200 -> FetchResult.Ok(r.body())
            404 -> FetchResult.NotFound
            else -> FetchResult.Error("HTTP ${r.statusCode()}")
        }
    } catch (e: Exception) { FetchResult.Error(e.javaClass.simpleName + ": " + (e.message ?: "")) }
}

/** Runs a suspend block that never actually suspends (our fetcher blocks) on the current thread. */
private fun <T> runNow(block: suspend () -> T): T {
    var result: Result<T>? = null
    block.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
    return result!!.getOrThrow()
}

private class SkyPanel : JPanel() {
    private val fetcher = JdkFetcher()
    private val disk = DiskCache(File(System.getProperty("user.home"), ".cache/cosmoscope/hips"), 1024L * 1024 * 1024)
    private val pool = Executors.newFixedThreadPool(4) { r -> Thread(r, "tiles").also { it.isDaemon = true } }
    private val tiles = ConcurrentHashMap<TileKey, BufferedImage>()
    private val inFlight = ConcurrentHashMap.newKeySet<TileKey>()
    private val failedAt = ConcurrentHashMap<TileKey, Long>()
    @Volatile private var survey: HipsSurvey? = null
    @Volatile private var status = "Loading the survey…"
    private var camera = SkyCamera()
    private var lastX = 0; private var lastY = 0

    init {
        preferredSize = Dimension(1100, 720)
        background = Color.BLACK
        val mouse = object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) { lastX = e.x; lastY = e.y }
            override fun mouseDragged(e: MouseEvent) {
                camera = camera.panByPixels((e.x - lastX).toDouble(), (e.y - lastY).toDouble(), height.toDouble())
                lastX = e.x; lastY = e.y; repaint()
            }
            override fun mouseWheelMoved(e: MouseWheelEvent) { camera = camera.zoomBy(1.15.pow(-e.preciseWheelRotation)); repaint() }
        }
        addMouseListener(mouse); addMouseMotionListener(mouse); addMouseWheelListener(mouse)
        pool.execute {
            try {
                survey = runNow { HipsSurveyLoader(fetcher, disk).load(SURVEY_URLS) }.survey
                status = ""
            } catch (e: Exception) { status = "Could not load the survey: ${e.message}" }
            SwingUtilities.invokeLater { repaint() }
        }
    }

    private fun request(plan: TilePlan, s: HipsSurvey) {
        val now = System.currentTimeMillis()
        for (key in plan.requestsWithin(80)) {
            if (tiles.containsKey(key) || (failedAt[key]?.let { now - it < 15_000 } == true) || !inFlight.add(key)) continue
            pool.execute {
                try {
                    val diskKey = TileDiskKeys.tile(s, key)
                    val bytes = disk.get(diskKey) ?: when (val r = runNow { fetcher.get(s.tileUrl(key)) }) {
                        is FetchResult.Ok -> r.bytes.also { disk.put(diskKey, it) }
                        else -> null
                    }
                    val img = bytes?.let { ImageIO.read(ByteArrayInputStream(it)) }
                    if (img != null) tiles[key] = img else failedAt[key] = System.currentTimeMillis()
                } catch (e: Exception) { failedAt[key] = System.currentTimeMillis() }
                finally { inFlight.remove(key); SwingUtilities.invokeLater { repaint() } }
            }
        }
    }

    override fun paintComponent(g0: Graphics) {
        super.paintComponent(g0)
        val g = g0 as Graphics2D
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        val w = width.toDouble(); val h = height.toDouble()
        val s = survey
        if (s == null || w <= 0 || h <= 0) { drawText(g, status.ifEmpty { "Loading…" }, 12, 24); return }
        val plan = TileSelector.plan(camera, s, w, h)
        request(plan, s)
        val tmp = DoubleArray(2)
        for (level in plan.levels) {
            val n = if (plan.order3TilePx * 2.0.pow(3 - level.order) < 160.0) 4 else TileGeometry.MESH
            for (key in level.tiles) {
                val img = tiles[key] ?: continue
                val grid = TileGeometry.gridRaDec(key, n)
                val sx = DoubleArray((n + 1) * (n + 1)); val sy = DoubleArray((n + 1) * (n + 1))
                var ok = true
                for (v in 0..(n + 1) * (n + 1) - 1) {
                    if (!camera.projectInto(grid[2 * v], grid[2 * v + 1], w, h, tmp)) { ok = false; break }
                    sx[v] = tmp[0]; sy[v] = tmp[1]
                }
                if (!ok || sx.max() < 0 || sx.min() > w || sy.max() < 0 || sy.min() > h) continue
                val iw = img.width.toDouble(); val ih = img.height.toDouble()
                fun tri(a: Int, b: Int, c: Int) {
                    val t = triangleTransform(
                        (a % (n + 1)) * iw / n, (a / (n + 1)) * ih / n, (b % (n + 1)) * iw / n, (b / (n + 1)) * ih / n,
                        (c % (n + 1)) * iw / n, (c / (n + 1)) * ih / n, sx[a], sy[a], sx[b], sy[b], sx[c], sy[c],
                    ) ?: return
                    val clip = Path2D.Double().apply { moveTo(sx[a], sy[a]); lineTo(sx[b], sy[b]); lineTo(sx[c], sy[c]); closePath() }
                    val saved = g.clip
                    g.clip(clip)
                    g.drawImage(img, t, null)
                    g.clip = saved
                }
                for (j in 0 until n) for (i in 0 until n) {
                    val p00 = j * (n + 1) + i; val p10 = p00 + 1; val p01 = p00 + n + 1; val p11 = p01 + 1
                    tri(p00, p10, p01); tri(p10, p11, p01)
                }
            }
        }
        drawText(g, "RA %.2f  Dec %.2f  FOV %.2f°".format(camera.raDeg, camera.decDeg, camera.fovDeg), 12, 24)
        drawText(g, s.credit.creditLine(), 12, height - 12)                  // the credit line is always visible
    }

    private fun drawText(g: Graphics2D, text: String, x: Int, y: Int) {
        g.font = Font(Font.SANS_SERIF, Font.PLAIN, 12)
        g.color = Color(0, 0, 0, 150); g.fillRect(x - 4, y - 14, g.fontMetrics.stringWidth(text) + 8, 20)
        g.color = Color(255, 255, 255, 220); g.stroke = BasicStroke(1f); g.drawString(text, x, y)
    }
}

fun main() {
    SwingUtilities.invokeLater {
        JFrame("Cosmoscope").apply {
            defaultCloseOperation = JFrame.EXIT_ON_CLOSE
            contentPane.add(SkyPanel())
            pack(); setLocationRelativeTo(null); isVisible = true
        }
    }
}
