package com.milknote.app.ui.agent

import com.milknote.agent.MiniSvgSanitizer
import java.util.Locale
import kotlin.math.abs

/**
 * PlotModel → 受控 SVG(预览/插入当前页共用)。
 * 只生成白名单元素:坐标轴、折线、区域填充、参考线、点与文字。
 */
internal object PlotSvgBuilder {

    private const val W = 640f
    private const val H = 400f
    private const val LEFT = 56f
    private const val RIGHT = 620f
    private const val TOP = 28f
    private const val BOTTOM = 356f
    private const val INK = "#1F2328"
    private const val MUTED = "#5A5F68"
    private const val GRID = "#D8D5CC"

    fun build(model: PlotModel): PlotSvgResult {
        if (model.issues.any { it.severity == PlotSeverity.ERROR }) {
            return PlotSvgResult(
                null,
                model.issues.first { it.severity == PlotSeverity.ERROR }.message,
                emptyList(),
            )
        }
        val out = StringBuilder()
        out.append("<svg viewBox=\"0 0 ${fmt(W)} ${fmt(H)}\" xmlns=\"http://www.w3.org/2000/svg\">")
        appendText(out, 320f, 20f, 16f, INK, "middle", model.title)
        if (model.density != null) {
            appendDensity(out, model)
        } else {
            appendAxes(out, model)
            appendShades(out, model)
            appendCurves(out, model)
            appendLines(out, model)
            appendPoints(out, model)
        }
        out.append("</svg>")
        val svg = out.toString()
        val validation = MiniSvgSanitizer.sanitize(svg)
        if (!validation.ok) {
            return PlotSvgResult(
                null,
                "函数图 SVG 校验失败:" + (validation.errors.firstOrNull()?.toString() ?: "结构不合法"),
                validation.warnings,
            )
        }
        return PlotSvgResult(validation.normalizedSvg ?: svg, null, validation.warnings)
    }

    private fun appendAxes(out: StringBuilder, model: PlotModel) {
        val viewport = model.viewport
        val xLabels = plotTickLabels(viewport.xMin, viewport.xMax)
        val yLabels = plotTickLabels(viewport.yMax, viewport.yMin)
        for (i in 0..4) {
            val y = TOP + (BOTTOM - TOP) * i / 4f
            val x = LEFT + (RIGHT - LEFT) * i / 4f
            out.append("<line x1=\"${fmt(LEFT)}\" y1=\"${fmt(y)}\" x2=\"${fmt(RIGHT)}\" y2=\"${fmt(y)}\"")
            out.append(" stroke=\"$GRID\" stroke-width=\"1\" stroke-dasharray=\"4,4\"/>")
            out.append("<line x1=\"${fmt(x)}\" y1=\"${fmt(TOP)}\" x2=\"${fmt(x)}\" y2=\"${fmt(BOTTOM)}\"")
            out.append(" stroke=\"$GRID\" stroke-width=\"1\" stroke-dasharray=\"4,4\"/>")
            appendText(out, LEFT - 8f, y + 4f, 11f, MUTED, "end", yLabels[i])
            appendText(out, x, BOTTOM + 18f, 11f, MUTED, if (i == 4) "end" else "middle", xLabels[i])
        }
        val zeroY = py(0.0, model)
        val zeroX = px(0.0, model)
        if (0.0 in viewport.yMin..viewport.yMax) {
            out.append("<line x1=\"${fmt(LEFT)}\" y1=\"${fmt(zeroY)}\" x2=\"${fmt(RIGHT)}\" y2=\"${fmt(zeroY)}\"")
            out.append(" stroke=\"$MUTED\" stroke-width=\"1.6\"/>")
        }
        if (0.0 in viewport.xMin..viewport.xMax) {
            out.append("<line x1=\"${fmt(zeroX)}\" y1=\"${fmt(TOP)}\" x2=\"${fmt(zeroX)}\" y2=\"${fmt(BOTTOM)}\"")
            out.append(" stroke=\"$MUTED\" stroke-width=\"1.6\"/>")
        }
        appendText(out, (LEFT + RIGHT) / 2f, BOTTOM + 35f, 12f, MUTED, "middle", "x")
        appendText(out, LEFT + 6f, TOP + 12f, 12f, MUTED, "start", "y")
    }

    private fun appendShades(out: StringBuilder, model: PlotModel) {
        model.shades.forEach { shade ->
            shade.segments.forEach { segment ->
                if (segment.size < 2) return@forEach
                val baseline = py(0.0, model).coerceIn(TOP, BOTTOM)
                val points = buildString {
                    append(segment.joinToString(" ") { "${fmt(px(it.x, model))},${fmt(py(it.y, model))}" })
                    append(' ').append(fmt(px(segment.last().x, model))).append(',').append(fmt(baseline))
                    append(' ').append(fmt(px(segment.first().x, model))).append(',').append(fmt(baseline))
                }
                out.append("<polygon points=\"$points\" fill=\"${color(shade.shade.color)}\" fill-opacity=\"0.22\"/>")
            }
        }
    }

    private fun appendCurves(out: StringBuilder, model: PlotModel) {
        model.visibleCurves.forEach { curveModel ->
            curveModel.segments.forEach { segment ->
                if (segment.size < 2) return@forEach
                val points = segment.joinToString(" ") {
                    "${fmt(px(it.x, model))},${fmt(py(it.y, model))}"
                }
                out.append("<polyline points=\"$points\" fill=\"none\" stroke=\"${color(curveModel.curve.color)}\"")
                out.append(" stroke-width=\"2.4\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/>")
            }
            curveModel.curve.label?.let { label ->
                val first = curveModel.segments.firstOrNull()?.firstOrNull() ?: return@let
                appendText(
                    out,
                    (px(first.x, model) + 6f).coerceIn(LEFT, RIGHT - 40f),
                    (py(first.y, model) - 6f).coerceIn(TOP + 10f, BOTTOM - 4f),
                    12f,
                    color(curveModel.curve.color),
                    "start",
                    label,
                )
            }
        }
    }

    private fun appendLines(out: StringBuilder, model: PlotModel) {
        model.hlines.forEach { line ->
            val y = py(line.y, model).coerceIn(TOP, BOTTOM)
            out.append("<line x1=\"${fmt(LEFT)}\" y1=\"${fmt(y)}\" x2=\"${fmt(RIGHT)}\" y2=\"${fmt(y)}\"")
            out.append(" stroke=\"#D2483C\" stroke-width=\"1.4\" stroke-dasharray=\"6,4\"/>")
            line.label?.let {
                appendText(out, RIGHT - 4f, y - 5f, 11f, "#D2483C", "end", it)
            }
        }
        model.vlines.forEach { line ->
            val x = px(line.x, model).coerceIn(LEFT, RIGHT)
            out.append("<line x1=\"${fmt(x)}\" y1=\"${fmt(TOP)}\" x2=\"${fmt(x)}\" y2=\"${fmt(BOTTOM)}\"")
            out.append(" stroke=\"#D2483C\" stroke-width=\"1.4\" stroke-dasharray=\"6,4\"/>")
            line.label?.let {
                appendText(out, x + 4f, TOP + 12f, 11f, "#D2483C", "start", it)
            }
        }
    }

    private fun appendPoints(out: StringBuilder, model: PlotModel) {
        model.points.forEach { point ->
            val x = px(point.x, model)
            val y = py(point.y, model)
            val visible = point.inView(model.viewport)
            val style = if (visible) "fill=\"#2563EB\"" else "fill=\"none\" stroke=\"#2563EB\" stroke-width=\"2\""
            out.append("<circle cx=\"${fmt(x)}\" cy=\"${fmt(y)}\" r=\"5\" $style/>")
            val label = if (visible) point.label else listOfNotNull(point.label, "(${studyNumber(point.x)}, ${studyNumber(point.y)})").joinToString(" ")
            label?.let {
                appendText(
                    out,
                    (x + 8f).coerceIn(LEFT, RIGHT - 30f),
                    (y - 8f).coerceIn(TOP + 10f, BOTTOM - 4f),
                    12f,
                    INK,
                    "start",
                    it,
                )
            }
        }
    }

    private fun appendDensity(out: StringBuilder, model: PlotModel) {
        val density = model.density ?: return
        val cellW = (RIGHT - LEFT) / density.columns
        val cellH = (BOTTOM - TOP) / density.rows
        repeat(density.rows) { row ->
            repeat(density.columns) { column ->
                val value = density.values.getOrElse(row * density.columns + column) { 0f }
                val x = LEFT + column * cellW
                val y = TOP + row * cellH
                out.append("<rect x=\"${fmt(x)}\" y=\"${fmt(y)}\" width=\"${fmt(cellW + 0.4f)}\"")
                out.append(" height=\"${fmt(cellH + 0.4f)}\" fill=\"#2563EB\"")
                out.append(" fill-opacity=\"${fmt(0.04f + value * 0.9f)}\"/>")
            }
        }
        appendText(out, LEFT + 6f, BOTTOM + 18f, 12f, MUTED, "start", "x")
        appendText(out, LEFT + 6f, TOP + 12f, 12f, MUTED, "start", "y")
        appendText(
            out,
            RIGHT - 4f,
            BOTTOM + 18f,
            11f,
            MUTED,
            "end",
            "μ=(${fmt(density.params.muX)}, ${fmt(density.params.muY)})",
        )
    }

    // 曲线/点/区域严格夹在绘图区内:越界值贴边而不是画到标题或刻度上。
    private fun px(x: Double, model: PlotModel): Float =
        (LEFT + ((x - model.viewport.xMin) / (model.viewport.xMax - model.viewport.xMin) *
            (RIGHT - LEFT)).toFloat()).coerceIn(LEFT, RIGHT)

    private fun py(y: Double, model: PlotModel): Float =
        (BOTTOM - ((y - model.viewport.yMin) / (model.viewport.yMax - model.viewport.yMin) *
            (BOTTOM - TOP)).toFloat()).coerceIn(TOP, BOTTOM)

    private fun color(token: PlotColorToken): String = when (token) {
        PlotColorToken.ACCENT -> "#2563EB"
        PlotColorToken.ACCENT_SOFT -> "#7FA5F5"
        PlotColorToken.INK -> "#1F2328"
        PlotColorToken.RED -> "#D2483C"
        PlotColorToken.GREEN -> "#1F9D6B"
        PlotColorToken.MUTED -> "#5A5F68"
    }

    private fun appendText(
        out: StringBuilder,
        x: Float,
        y: Float,
        size: Float,
        color: String,
        anchor: String,
        value: String,
    ) {
        out.append("<text x=\"${fmt(x)}\" y=\"${fmt(y)}\" font-size=\"${fmt(size)}\"")
        out.append(" fill=\"$color\" text-anchor=\"$anchor\">${escape(value)}</text>")
    }

    private fun fmt(value: Float): String = fmt(value.toDouble())

    private fun fmt(value: Double): String {
        if (!value.isFinite()) return "0"
        if (abs(value) < 0.0005) return "0"
        val rounded = if (abs(value) >= 100) {
            String.format(Locale.US, "%.1f", value)
        } else {
            String.format(Locale.US, "%.3f", value)
        }
        return if (rounded.contains('.')) rounded.trimEnd('0').trimEnd('.') else rounded
    }

    private fun escape(raw: String): String = buildString(raw.length + 8) {
        raw.forEach { c ->
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                else -> append(c)
            }
        }
    }
}

internal data class PlotSvgResult(
    val svg: String?,
    val error: String?,
    val warnings: List<String>,
)
