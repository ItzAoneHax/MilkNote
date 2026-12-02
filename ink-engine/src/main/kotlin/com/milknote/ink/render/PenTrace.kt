package com.milknote.ink.render

import android.graphics.Path
import com.milknote.ink.input.DisplayWidthFilter
import com.milknote.ink.input.PressureCurve
import com.milknote.ink.model.InkPoint
import com.milknote.ink.model.InkTool
import com.milknote.ink.model.PressureGamma
import kotlin.math.hypot

/** Append-only pen outline in page coordinates. A prediction forks just the last sample's state. */
internal class PenTrace(
    private val tool: InkTool,
    private val baseWidth: Float,
    private val gamma: PressureGamma,
    private val filter: DisplayWidthFilter = DisplayWidthFilter(),
) {
    private var previous: InkPoint? = null
    private var radius = 0f
    private var tangentX = 0f
    private var tangentY = 0f

    fun fork() = PenTrace(tool, baseWidth, gamma, filter.fork()).also {
        it.previous = previous
        it.radius = radius
        it.tangentX = tangentX
        it.tangentY = tangentY
    }

    fun append(path: Path, point: InkPoint) {
        val last = previous
        val width = baseWidth * PressureCurve.widthRatio(tool, point.pressure, gamma)
        val nextRadius = filter.next(width, (point.timeMs - (last?.timeMs ?: point.timeMs)).toFloat()) / 2f
        // Matching winding keeps overlaps filled, including stationary taps and 180° turns.
        path.addCircle(point.x, point.y, nextRadius, Path.Direction.CCW)
        if (last != null) {
            val dx = point.x - last.x
            val dy = point.y - last.y
            val length = hypot(dx, dy)
            if (length > 0f) {
                val tx = dx / length
                val ty = dy / length
                // Ease into the new direction within one nib radius. Preserve sharp reversals.
                val forward = tangentX * tx + tangentY * ty > 0f
                val sx = if (forward) tangentX else tx
                val sy = if (forward) tangentY else ty
                val handle = minOf(length / 3f, radius)
                val leftX = last.x - sy * radius
                val leftY = last.y + sx * radius
                val rightX = last.x + sy * radius
                val rightY = last.y - sx * radius
                val endLeftX = point.x - ty * nextRadius
                val endLeftY = point.y + tx * nextRadius
                val endRightX = point.x + ty * nextRadius
                val endRightY = point.y - tx * nextRadius
                path.moveTo(leftX, leftY)
                path.cubicTo(leftX + sx * handle, leftY + sy * handle,
                    endLeftX - tx * handle, endLeftY - ty * handle, endLeftX, endLeftY)
                path.lineTo(endRightX, endRightY)
                path.cubicTo(endRightX - tx * handle, endRightY - ty * handle,
                    rightX + sx * handle, rightY + sy * handle, rightX, rightY)
                path.close()
                tangentX = tx
                tangentY = ty
            }
        }
        radius = nextRadius
        previous = point
    }
}
