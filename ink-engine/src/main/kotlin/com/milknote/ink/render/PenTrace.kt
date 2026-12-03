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
    private var unscaledRadius = 0f
    private var radius = 0f
    private var tangentX = 0f
    private var tangentY = 0f

    fun fork() = PenTrace(tool, baseWidth, gamma, filter.fork()).also {
        it.previous = previous
        it.unscaledRadius = unscaledRadius
        it.radius = radius
        it.tangentX = tangentX
        it.tangentY = tangentY
    }

    fun append(path: Path, point: InkPoint, radiusScale: Float = 1f, taperStart: Float = 0f) {
        val last = previous
        val width = baseWidth * PressureCurve.widthRatio(tool, point.pressure, gamma)
        val nextUnscaled = filter.next(width, (point.timeMs - (last?.timeMs ?: point.timeMs)).toFloat()) / 2f
        val nextRadius = nextUnscaled * radiusScale
        // Matching winding keeps overlaps filled, including stationary taps and 180° turns.
        path.addCircle(point.x, point.y, nextRadius, Path.Direction.CCW)
        if (last != null) {
            if (taperStart > 0f && taperStart < 1f) {
                // Sparse input can place the start of the taper between two hardware samples.
                val x = last.x + (point.x - last.x) * taperStart
                val y = last.y + (point.y - last.y) * taperStart
                val startRadius = unscaledRadius + (nextUnscaled - unscaledRadius) * taperStart
                path.addCircle(x, y, startRadius, Path.Direction.CCW)
                appendSegment(path, last.x, last.y, radius, x, y, startRadius)
                appendSegment(path, x, y, startRadius, point.x, point.y, nextRadius)
            } else {
                appendSegment(path, last.x, last.y, radius, point.x, point.y, nextRadius)
            }
        }
        unscaledRadius = nextUnscaled
        radius = nextRadius
        previous = point
    }

    private fun appendSegment(
        path: Path,
        x: Float, y: Float, startRadius: Float,
        endX: Float, endY: Float, endRadius: Float,
    ) {
        val dx = endX - x
        val dy = endY - y
        val length = hypot(dx, dy)
        if (!(length > 0f)) return
        val tx = dx / length
        val ty = dy / length
        // Ease into the new direction within one nib radius. Preserve sharp reversals.
        val forward = tangentX * tx + tangentY * ty > 0f
        val sx = if (forward) tangentX else tx
        val sy = if (forward) tangentY else ty
        val handle = minOf(length / 3f, startRadius)
        val leftX = x - sy * startRadius
        val leftY = y + sx * startRadius
        val rightX = x + sy * startRadius
        val rightY = y - sx * startRadius
        val endLeftX = endX - ty * endRadius
        val endLeftY = endY + tx * endRadius
        val endRightX = endX + ty * endRadius
        val endRightY = endY - tx * endRadius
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
