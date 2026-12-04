package com.milknote.ink.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint

/** Vector paper templates in page coordinates, shared by the editor, previews, and exports. */
object PaperRenderer {
    private const val GRID_SPACING = 26f
    private const val RULE_SPACING = 42f
    private const val PAGE_MARGIN = 22f
    private const val CORNELL_CUE_FRACTION = 2.5f / 8.5f
    private const val CORNELL_SUMMARY_FRACTION = 2f / 11f

    fun draw(
        canvas: Canvas,
        paper: String,
        width: Float,
        height: Float,
        paperColor: Int,
        minimumStrokeWidth: Float = 0f,
    ) {
        if (paper == "blank" || width <= 0f || height <= 0f) return

        val dark = Color.luminance(paperColor) < 0.35f
        val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (dark) 0x559BB2C9 else 0x50394C66
            strokeWidth = maxOf(1.2f, minimumStrokeWidth)
            style = Paint.Style.STROKE
        }
        when (paper) {
            "dot" -> drawDots(canvas, width, height, rule)
            "line" -> drawRuled(canvas, width, height, rule)
            "grid" -> drawGrid(canvas, width, height, rule)
            "cornell" -> drawCornell(canvas, width, height, rule, dark)
            "english" -> drawEnglish(canvas, width, height, rule)
            "tian" -> drawTian(canvas, width, height, rule)
        }
    }

    private fun drawDots(canvas: Canvas, width: Float, height: Float, rule: Paint) {
        val radius = maxOf(1.25f, rule.strokeWidth * 0.7f)
        rule.style = Paint.Style.FILL
        var y = GRID_SPACING
        while (y <= height - PAGE_MARGIN) {
            var x = GRID_SPACING
            while (x <= width - PAGE_MARGIN) {
                canvas.drawCircle(x, y, radius, rule)
                x += GRID_SPACING
            }
            y += GRID_SPACING
        }
    }

    private fun drawRuled(canvas: Canvas, width: Float, height: Float, rule: Paint) {
        if (width <= 2f * PAGE_MARGIN) return
        horizontalRules(canvas, PAGE_MARGIN, 0f, width - PAGE_MARGIN, height - PAGE_MARGIN, RULE_SPACING, rule)
    }

    private fun drawGrid(canvas: Canvas, width: Float, height: Float, rule: Paint) {
        val columns = ((width - 2f * PAGE_MARGIN) / GRID_SPACING).toInt()
        val rows = ((height - 2f * PAGE_MARGIN) / GRID_SPACING).toInt()
        if (columns < 1 || rows < 1) return

        val right = PAGE_MARGIN + columns * GRID_SPACING
        val bottom = PAGE_MARGIN + rows * GRID_SPACING
        canvas.drawRect(PAGE_MARGIN, PAGE_MARGIN, right, bottom, rule)
        horizontalRules(canvas, PAGE_MARGIN, PAGE_MARGIN, right, bottom, GRID_SPACING, rule)
        for (column in 1 until columns) {
            val x = PAGE_MARGIN + column * GRID_SPACING
            canvas.drawLine(x, PAGE_MARGIN, x, bottom, rule)
        }
    }

    private fun drawCornell(canvas: Canvas, width: Float, height: Float, rule: Paint, dark: Boolean) {
        // Cornell LSC uses a 2½″ cue column beside 6″ of notes and a 2″ summary on US Letter.
        val margin = minOf(width, height) * 0.045f
        val right = width - margin
        val bottom = height - margin
        val cue = margin + (right - margin) * CORNELL_CUE_FRACTION
        val summary = bottom - height * CORNELL_SUMMARY_FRACTION

        val ruleInset = minOf(GRID_SPACING / 3f, margin)
        val ruling = Paint(rule).apply { alpha = (alpha * 0.76f).toInt() }
        horizontalRules(canvas, cue + ruleInset, margin, right - ruleInset, summary - ruleInset, GRID_SPACING * 1.5f, ruling)

        val divider = Paint(rule).apply {
            color = if (dark) 0xA29BB2C9.toInt() else 0x9C394C66.toInt()
            strokeWidth = rule.strokeWidth * 1.55f
        }
        canvas.drawRect(margin, margin, right, bottom, divider)
        canvas.drawLine(margin, summary, right, summary, divider)
        canvas.drawLine(cue, margin, cue, summary, divider)
    }

    private fun drawEnglish(canvas: Canvas, width: Float, height: Float, rule: Paint) {
        val margin = GRID_SPACING / 2f
        val guideGap = GRID_SPACING * 0.6f
        val baseline = Paint(rule).apply { alpha = (alpha * 1.4f).toInt() }
        val guide = dashedGuide(rule)
        var top = GRID_SPACING
        while (top + guideGap * 3f <= height - margin) {
            canvas.drawLine(margin, top, width - margin, top, rule)
            canvas.drawLine(margin, top + guideGap, width - margin, top + guideGap, guide)
            canvas.drawLine(margin, top + guideGap * 2f, width - margin, top + guideGap * 2f, baseline)
            canvas.drawLine(margin, top + guideGap * 3f, width - margin, top + guideGap * 3f, rule)
            top += guideGap * 5f
        }
    }

    private fun drawTian(canvas: Canvas, width: Float, height: Float, rule: Paint) {
        val cell = GRID_SPACING * 2.5f
        val minMargin = GRID_SPACING / 2f
        val columns = ((width - 2f * minMargin) / cell).toInt()
        val rows = ((height - 2f * minMargin) / cell).toInt()
        if (columns < 1 || rows < 1) return

        val left = (width - columns * cell) / 2f
        val top = (height - rows * cell) / 2f
        val right = width - left
        val bottom = height - top
        val guide = dashedGuide(rule)
        canvas.drawRect(left, top, right, bottom, rule)
        horizontalRules(canvas, left, top, right, bottom, cell, rule)
        for (column in 1 until columns) {
            val x = left + column * cell
            canvas.drawLine(x, top, x, bottom, rule)
        }
        for (column in 0 until columns) {
            val x = left + (column + 0.5f) * cell
            canvas.drawLine(x, top, x, bottom, guide)
        }
        for (row in 0 until rows) {
            val y = top + (row + 0.5f) * cell
            canvas.drawLine(left, y, right, y, guide)
        }
    }

    private fun dashedGuide(rule: Paint) = Paint(rule).apply {
        alpha = (alpha * 0.8f).toInt()
        val dash = maxOf(4f, strokeWidth * 2f)
        pathEffect = DashPathEffect(floatArrayOf(dash, dash), 0f)
    }

    private fun horizontalRules(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        step: Float,
        rule: Paint,
    ) {
        var y = top + step
        while (y < bottom - rule.strokeWidth / 2f) {
            canvas.drawLine(left, y, right, y, rule)
            y += step
        }
    }
}
