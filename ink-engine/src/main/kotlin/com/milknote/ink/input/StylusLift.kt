package com.milknote.ink.input

import com.milknote.ink.model.InkPoint
import com.milknote.ink.model.StrokeGeom
import kotlin.math.hypot

/** Resolves the release coordinate against the last confirmed movement, in page coordinates. */
internal object StylusLift {
    private const val RECENT_MS = 32L
    private const val JITTER = StrokeGeom.MM_TO_PX * 0.08f
    private const val FULL_TAPER_SPEED = StrokeGeom.MM_TO_PX * 0.16f // page px/ms

    data class Result(val keepRelease: Boolean, val taper: Float)

    fun resolve(confirmed: List<InkPoint>, history: List<InkPoint>, release: InkPoint): Result {
        val count = confirmed.size + history.size
        fun sample(index: Int) = if (index < confirmed.size) confirmed[index] else history[index - confirmed.size]
        val last = sample(count - 1)
        val elapsed = release.timeMs - last.timeMs
        if (elapsed !in 0L..RECENT_MS) return Result(false, 0f)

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
        val lifting = release.pressure <= PressureCurve.DEAD_ZONE
        val speed = if (previous == null) 0f else travel / (last.timeMs - previous.timeMs).coerceAtLeast(1L)
        val reverses = previous != null && dx * (last.x - previous.x) + dy * (last.y - previous.y) < 0f
        val allowance = StrokeGeom.MM_TO_PX * if (lifting) 1.4f else 3.5f
        // Zero pressure is common on UP. Use the last movement to reject rebound and large jumps.
        val maxDistance = (allowance + speed * elapsed * 1.6f).coerceAtMost(StrokeGeom.MM_TO_PX * 12f)
        val minDistance = if (previous == null && lifting) StrokeGeom.MM_TO_PX * 0.25f else JITTER
        val keep = distance > minDistance && distance <= maxDistance && !(lifting && reverses)

        val motionSpeed = if (keep) maxOf(speed, distance / elapsed.coerceAtLeast(1L)) else speed
        val unloading = ((maxOf(last.pressure, previous?.pressure ?: 0f) - release.pressure) * 2f)
            .coerceIn(0f, 1f)
        val movement = (motionSpeed / FULL_TAPER_SPEED).coerceIn(0f, 1f)
        val taper = movement * (if (lifting) 1f else 0.35f + 0.65f * unloading) * (1f - elapsed.toFloat() / RECENT_MS)
        return Result(keep, taper)
    }
}
