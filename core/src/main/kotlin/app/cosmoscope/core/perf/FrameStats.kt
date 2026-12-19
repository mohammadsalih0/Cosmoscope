package app.cosmoscope.core.perf

/**
 * Rolling frame-time statistics for the "Show performance" readout (7.5). Gaps longer than [idleMs] are ignored: the screen
 * only redraws when something changes, so a long gap means "nothing was moving", not "a slow frame".
 */
class FrameStats(private val capacity: Int = 120, private val idleMs: Double = 250.0) {
    private val times = DoubleArray(capacity)
    private var count = 0
    private var next = 0

    fun add(frameMs: Double) {
        if (frameMs <= 0.0 || frameMs > idleMs) return
        times[next] = frameMs
        next = (next + 1) % capacity
        if (count < capacity) count++
    }

    val samples: Int get() = count
    val averageMs: Double get() = if (count == 0) 0.0 else (0 until count).sumOf { times[it] } / count
    val worstMs: Double get() = if (count == 0) 0.0 else (0 until count).maxOf { times[it] }
    val fps: Double get() = averageMs.let { if (it <= 0.0) 0.0 else 1000.0 / it }
    /** Share (0..1) of frames slower than [thresholdMs] (default: a 60 Hz frame plus a little). */
    fun slowShare(thresholdMs: Double = 20.0): Double = if (count == 0) 0.0 else (0 until count).count { times[it] > thresholdMs }.toDouble() / count
    fun clear() { count = 0; next = 0 }
}
