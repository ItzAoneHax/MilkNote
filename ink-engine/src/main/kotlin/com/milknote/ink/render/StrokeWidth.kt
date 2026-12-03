package com.milknote.ink.render

import com.milknote.ink.input.DisplayWidthFilter
import com.milknote.ink.input.PressureCurve
import com.milknote.ink.model.InkPoint
import com.milknote.ink.model.InkTool
import com.milknote.ink.model.PressureGamma
import com.milknote.ink.model.StrokeGeom
import kotlin.math.hypot

/** Each radius depends only on samples seen so far, so appending a release never redraws the tail. */
internal class StrokeWidth(
    private val tool: InkTool,
    baseWidthMm: Float,
    mmToPx: Float,
    private val gamma: PressureGamma,
    contactTaper: Boolean,
) {
    private val baseRadius = baseWidthMm * mmToPx / 2f
    private val pageWidth = (baseWidthMm * StrokeGeom.MM_TO_PX).coerceAtLeast(0.1f)
    private val maxReduction = when {
        !contactTaper -> 0f
        tool == InkTool.PEN -> 0.92f
        tool == InkTool.BALL -> 0.55f
        else -> 0f
    }
    private val filter = DisplayWidthFilter()
    private var previous: InkPoint? = null
    private var recentPressure = 0f
    private var moving = 0f

    fun radius(point: InkPoint): Float {
        val last = previous
        previous = point
        val dt = (point.timeMs - (last?.timeMs ?: point.timeMs)).toFloat()
        val pressure = point.pressure
        val radius = filter.next(baseRadius * PressureCurve.widthRatio(tool, pressure, gamma), dt)
        if (maxReduction == 0f) return radius
        if (last == null) {
            recentPressure = pressure
            return radius
        }
        val travel = hypot(point.x - last.x, point.y - last.y)
        if (travel > 0f) {
            // Measure speed in nib widths/ms so a resized stroke keeps the same contour.
            val speed = travel / (pageWidth * dt.coerceAtLeast(1f))
            moving = PressureCurve.smoothstep(((speed - 0.025f) / 0.13f).coerceIn(0f, 1f))
        }
        val release = ((recentPressure - pressure - 0.04f) / (recentPressure - 0.04f).coerceAtLeast(0.16f))
            .coerceIn(0f, 1f)
        val lightness = 1f - PressureCurve.smoothstep((pressure / 0.44f).coerceIn(0f, 1f))
        val reduction = maxReduction * moving * lightness * PressureCurve.smoothstep(release)
        recentPressure = maxOf(pressure, recentPressure + (pressure - recentPressure) * PressureCurve.emaAlpha(dt.coerceAtLeast(0f), 44f))
        return radius * (1f - reduction)
    }
}
