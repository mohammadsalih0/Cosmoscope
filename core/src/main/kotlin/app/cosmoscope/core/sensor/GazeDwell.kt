package app.cosmoscope.core.sensor

/**
 * "Look at it to pick it": if the same candidate stays at the centre of the view for [dwellMs], it fires once.
 * Looking away (null or another candidate) restarts the timer. After firing, the same candidate must leave the
 * centre before it can fire again. Pure logic: the caller supplies the clock and the candidate id.
 */
class GazeDwell(private val dwellMs: Long = 2000L) {
    private var current: String? = null
    private var since = 0L
    private var fired = false

    /** Fraction 0..1 of the dwell time reached for the current candidate (0 when none). */
    var progress: Float = 0f
        private set

    /** Returns the id when the dwell completes on this call, otherwise null. */
    fun update(candidateId: String?, nowMs: Long): String? {
        if (candidateId == null) { reset(); return null }
        if (candidateId != current) { current = candidateId; since = nowMs; fired = false; progress = 0f; return null }
        if (fired) return null
        val t = (nowMs - since).coerceAtLeast(0L)
        progress = (t.toFloat() / dwellMs).coerceIn(0f, 1f)
        if (t >= dwellMs) { fired = true; progress = 1f; return candidateId }
        return null
    }

    fun reset() { current = null; fired = false; progress = 0f }
}
