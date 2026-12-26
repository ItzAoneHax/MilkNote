package com.milknote.ink.render

import kotlin.math.abs
import kotlin.math.roundToInt

/** All distances are screen pixels. 100% means the whole sheet fits this pane. */
internal class PageViewport {
    private var width = 0f
    private var height = 0f
    private var sheetWidth = 1f
    private var sheetHeight = 1f
    private var fit = 1f

    var factor = 1f
        private set
    val percent get() = (factor * 100f).roundToInt()
    val scale get() = fit * factor
    var left = 0f
        private set
    var top = 0f
        private set

    private val centerX get() = (width - sheetWidth * scale) / 2f
    private val centerY get() = (height - sheetHeight * scale) / 2f
    private val reachX get() = reach(width, sheetWidth * scale)
    private val reachY get() = reach(height, sheetHeight * scale)

    // At fit the sheet stays centered. Ease in the writing margin as the user
    // zooms in. From 125% on, any corner can be placed exactly under the center.
    private fun reach(view: Float, paper: Float): Float {
        val margin = ((factor - 1f) * 4f).coerceIn(0f, 1f)
        return ((paper - view).coerceAtLeast(0f) + minOf(view, paper) * margin) * 0.5f
    }

    fun resize(w: Float, h: Float, pageWidth: Float, pageHeight: Float) {
        if (w <= 0f || h <= 0f || pageWidth <= 0f || pageHeight <= 0f) return
        val reset = width == 0f || sheetWidth != pageWidth || sheetHeight != pageHeight
        val anchorX = (width / 2f - left) / scale
        val anchorY = (height / 2f - top) / scale
        width = w
        height = h
        sheetWidth = pageWidth
        sheetHeight = pageHeight
        fit = minOf(w / pageWidth, h / pageHeight)
        if (reset) fitPage() else place(w / 2f - scale * anchorX, h / 2f - scale * anchorY)
    }

    /** Store the point under the pane center in sheet coordinates, independent of pane size. */
    data class Position(val factor: Float, val x: Float, val y: Float)

    fun position() = Position(factor, (width / 2f - left) / scale, (height / 2f - top) / scale)

    fun enterPage(saved: Position?, initialZoom: Float) {
        factor = (saved?.factor ?: initialZoom).coerceIn(MIN_ZOOM, MAX_ZOOM)
        if (saved != null) {
            place(width / 2f - scale * saved.x, height / 2f - scale * saved.y)
        } else {
            // Start a new magnified sheet near its upper left, with room for the floating tools.
            place(if (centerX >= 0f) centerX else width * 0.08f, if (centerY >= 0f) centerY else height * 0.14f)
        }
    }

    fun fitPage() {
        factor = 1f
        left = centerX
        top = centerY
    }

    fun zoomTo(relative: Float) {
        transform(width / 2f, height / 2f, width / 2f, height / 2f, relative / factor)
    }

    /** A preset zoom also recenters the sheet. Interpolate translation from the original
     * frame so a corner reaches the center smoothly, even when returning from 800%. */
    fun centerAt(start: Position, target: Float, progress: Float) {
        val fraction = progress.coerceIn(0f, 1f)
        factor = start.factor + (target.coerceIn(MIN_ZOOM, MAX_ZOOM) - start.factor) * fraction
        val x = (width / 2f - start.x * fit * start.factor)
        val y = (height / 2f - start.y * fit * start.factor)
        place(x + (centerX - x) * fraction, y + (centerY - y) * fraction)
    }

    /** Anchor the old centroid's paper point to the new centroid, even at a zoom limit. */
    fun transform(fromX: Float, fromY: Float, toX: Float, toY: Float, multiplier: Float): Boolean {
        if (!multiplier.isFinite() || multiplier <= 0f || !fromX.isFinite() || !fromY.isFinite() ||
            !toX.isFinite() || !toY.isFinite()) return false
        val previous = factor
        factor = (factor * multiplier).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val ratio = factor / previous
        return place(toX - (fromX - left) * ratio, toY - (fromY - top) * ratio) || factor != previous
    }

    fun pan(dx: Float, dy: Float): Boolean = place(left + dx, top + dy)

    private fun place(x: Float, y: Float): Boolean {
        val rx = reachX
        val ry = reachY
        val newX = x.coerceIn(centerX - rx, centerX + rx)
        val newY = y.coerceIn(centerY - ry, centerY + ry)
        if (left == newX && top == newY) return false
        left = newX
        top = newY
        return true
    }

    // The turn gate is sampled on DOWN only. Reaching a boundary mid-pan
    // never arms a page turn, regardless of distance or speed.
    fun canStartTurn(previous: Boolean): Boolean = if (previous) {
        abs(left - (centerX + reachX)) < 0.5f
    } else {
        abs(left - (centerX - reachX)) < 0.5f
    }

    companion object {
        const val MIN_ZOOM = 0.5f
        const val MAX_ZOOM = 8f
    }
}
