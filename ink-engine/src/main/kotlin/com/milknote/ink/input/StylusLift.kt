package com.milknote.ink.input

import com.milknote.ink.model.InkPoint
import com.milknote.ink.model.StrokeGeom
import kotlin.math.hypot

/** Resolves the release coordinate against the last confirmed movement, in page coordinates. */
internal object StylusLift {
    private const val RECENT_MS = 32L
    private const val JITTER = StrokeGeom.MM_TO_PX * 0.08f
    fun keepRelease(confirmed: List<InkPoint>, history: List<InkPoint>, release: InkPoint): Boolean {
        val count = confirmed.size + history.size
        fun sample(index: Int) = if (index < confirmed.size) confirmed[index] else history[index - confirmed.size]
        val last = sample(count - 1)
        val elapsed = release.timeMs - last.timeMs
        if (elapsed !in 0L..RECENT_MS) return false

        var previous: InkPoint? = null
        var travel = 0f
        for (i in count - 2 downTo 0) {
            val candidate = sample(i)
            if (last.timeMs - candidate.timeMs > RECENT_MS) break
            travel = hypot(last.x - candidate.x, last.y - candidate.y)
            if (travel > JITTER) {
                previous = candidate
                break
            }
        }
        val dx = release.x - last.x
        val dy = release.y - last.y
        val distance = hypot(dx, dy)
        val liftPressure = (last.pressure * 0.5f).coerceIn(PressureCurve.DEAD_ZONE, 0.06f)
        val lifting = release.pressure <= liftPressure
        val speed = if (previous == null) 0f else travel / (last.timeMs - previous.timeMs).coerceAtLeast(1L)
        val allowance = StrokeGeom.MM_TO_PX * if (lifting) 1.4f else 3.5f
        // An almost unloaded release can move off-axis as the tip leaves the surface.
        if (lifting && previous != null) {
            val along = dx * (last.x - previous.x) + dy * (last.y - previous.y)
            if (along < distance * travel * 0.5f) return false
        }
        val maxDistance = (allowance + speed * elapsed * 1.6f).coerceAtMost(StrokeGeom.MM_TO_PX * 12f)
        val minDistance = if (previous == null && lifting) StrokeGeom.MM_TO_PX * 0.25f else JITTER
        return distance > minDistance && distance <= maxDistance
    }
}
