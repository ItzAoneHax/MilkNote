package com.milknote.ink.render

import com.milknote.ink.input.PressureCurve
import com.milknote.ink.model.InkTool
import com.milknote.ink.model.Stroke
import kotlin.math.hypot

/** Applies release styling over a short distance measured along the recorded centerline. */
internal class PenTaper private constructor(
    val firstIndex: Int,
    val startFraction: Float,
    private val scales: List<Float>,
) {
    fun scaleAt(index: Int): Float = if (index < firstIndex) 1f else scales[index - firstIndex]

    companion object {
        fun forStroke(stroke: Stroke, baseWidth: Float): PenTaper? {
            val strength = stroke.endTaper.coerceIn(0f, 1f)
            if (!(strength > 0f && baseWidth > 0f) || stroke.points.size < 2) return null
            val reduction = when (stroke.tool) {
                InkTool.PEN -> 0.92f * strength
                InkTool.BALL -> 0.55f * strength
                else -> return null
            }
            val targetLength = baseWidth * (1.25f + strength)
            val points = stroke.points
            val distances = mutableListOf(0f)
            var distance = 0f
            for (i in points.lastIndex downTo 1) {
                val a = points[i - 1]
                val b = points[i]
                distance += hypot(b.x - a.x, b.y - a.y)
                distances.add(distance)
                if (distance >= targetLength * 3f) break
            }
            // Reserve the body of short strokes, including brief hooks and dashes.
            val length = minOf(targetLength, distance / 3f)
            if (!(length > 0f)) return null
            val precedingIndex = distances.indexOfFirst { it >= length }
            val after = distances[precedingIndex - 1]
            val before = distances[precedingIndex]
            val startFraction = (before - length) / (before - after)
            val scales = (precedingIndex - 1 downTo 0).map { index ->
                val progress = 1f - distances[index] / length
                1f - reduction * PressureCurve.smoothstep(progress)
            }
            return PenTaper(points.size - precedingIndex, startFraction, scales)
        }
    }
}
