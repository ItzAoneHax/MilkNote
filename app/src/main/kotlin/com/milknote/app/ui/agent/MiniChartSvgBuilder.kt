package com.milknote.app.ui.agent

import com.milknote.agent.MiniSvgSanitizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * 数据图表 → 受控 SVG(AGENT-VISUAL §5.8 的 `milkchart` 占位实现)。
 *
 * 只生成白名单元素/属性:坐标轴、刻度、网格、标签、图例与柱/折线。
 * 输出先过 [MiniSvgSanitizer],再复用示意图的预览/资产/插入链路;
 * 任何数据问题在 [ChartDsl] 阶段已变成 issue,这里只负责几何与可读性。
 */
object MiniChartSvgBuilder {

    const val VIEW_WIDTH = 640f
    const val VIEW_HEIGHT = 400f

    private const val INK = "#1F2328"
    private const val MUTED = "#5A5F68"
    private const val GRID = "#D8D5CC"
    private const val ACCENT = "#2563EB"

    private const val PLOT_LEFT = 72f
    private const val PLOT_RIGHT = 616f
    private const val PLOT_TOP = 72f
    private const val PLOT_BOTTOM = 340f

    fun build(chart: ChartDocument): ChartSvgResult {
        if (chart.points.isEmpty()) {
            return ChartSvgResult(svg = null, error = "图表没有可用数据", warnings = emptyList())
        }
        if (chart.hasError) {
            return ChartSvgResult(
                svg = null,
                error = chart.issues.firstOrNull { it.severity == ChartSeverity.ERROR }?.message
                    ?: "图表数据不完整",
                warnings = chart.issues.filter { it.severity == ChartSeverity.WARNING }.map { it.message },
            )
        }

        val (lo, hi) = resolveBounds(chart)
        if (!(hi - lo).isFinite() || hi <= lo) {
            return ChartSvgResult(svg = null, error = "图表数值范围无效", warnings = emptyList())
        }
        val plotWidth = PLOT_RIGHT - PLOT_LEFT
        val slot = plotWidth / chart.points.size
        val ticks = niceTicks(lo, hi)
        val warnings = ArrayList<String>()
        if (chart.points.any { it.value < lo || it.value > hi }) {
            warnings.add("有数据超出 yMin/yMax,已按轴范围裁剪")
        }

        fun yOf(value: Float): Float =
            PLOT_BOTTOM - (value - lo) / (hi - lo) * (PLOT_BOTTOM - PLOT_TOP)

        val baseline = yOf(0f.coerceIn(lo, hi))
        val text = StringBuilder()
        fun append(value: String) {
            text.append(value)
        }

        append("<svg viewBox=\"0 0 ${fmt(VIEW_WIDTH)} ${fmt(VIEW_HEIGHT)}\" xmlns=\"http://www.w3.org/2000/svg\">")
        appendText(text, 320f, 30f, 20f, INK, "middle", fitText(chart.title, 24))
        appendLegend(text, chart.type)

        // 网格与刻度
        ticks.forEach { tick ->
            val y = yOf(tick.toFloat())
            if (abs(tick) > 1e-6) {
                append("<line x1=\"${fmt(PLOT_LEFT)}\" y1=\"${fmt(y)}\" x2=\"${fmt(PLOT_RIGHT)}\" y2=\"${fmt(y)}\"")
                append(" stroke=\"$GRID\" stroke-width=\"1\" stroke-dasharray=\"4,4\"/>")
            }
            appendText(
                text,
                PLOT_LEFT - 10f,
                (y + 4f).coerceIn(14f, VIEW_HEIGHT - 8f),
                13f,
                MUTED,
                "end",
                axisLabel(tick),
            )
        }

        // 坐标轴
        append("<line x1=\"${fmt(PLOT_LEFT)}\" y1=\"${fmt(PLOT_TOP)}\" x2=\"${fmt(PLOT_LEFT)}\" y2=\"${fmt(PLOT_BOTTOM)}\" stroke=\"$MUTED\" stroke-width=\"2\"/>")
        append("<line x1=\"${fmt(PLOT_LEFT)}\" y1=\"${fmt(baseline)}\" x2=\"${fmt(PLOT_RIGHT)}\" y2=\"${fmt(baseline)}\" stroke=\"$MUTED\" stroke-width=\"2\"/>")

        when (chart.type) {
            ChartType.BAR -> drawBars(chart, slot, baseline, lo, hi, warnings, text, ::yOf)
            ChartType.LINE -> drawLine(chart, slot, lo, hi, warnings, text, ::yOf)
        }

        // X 轴标签:按槽宽截断,点太多时隔项显示,避免 360dp 下糊成一片
        val labelStride = if (chart.points.size > 14) {
            ceil(chart.points.size / 12f).toInt().coerceAtLeast(1)
        } else {
            1
        }
        val maxChars = (slot / 13f).toInt().coerceIn(3, 12)
        chart.points.forEachIndexed { index, point ->
            if (index % labelStride != 0 && index != chart.points.lastIndex) return@forEachIndexed
            val x = PLOT_LEFT + slot * (index + 0.5f)
            appendText(
                text,
                x.coerceIn(24f, VIEW_WIDTH - 24f),
                368f,
                13f,
                MUTED,
                "middle",
                fitText(point.label, maxChars),
            )
        }

        append("</svg>")
        val svg = text.toString()
        val validation = MiniSvgSanitizer.sanitize(svg)
        if (!validation.ok) {
            return ChartSvgResult(
                svg = null,
                error = "图表 SVG 校验失败:" + (validation.errors.firstOrNull()?.toString() ?: "结构不合法"),
                warnings = warnings + validation.warnings,
            )
        }
        return ChartSvgResult(
            svg = validation.normalizedSvg ?: svg,
            error = null,
            warnings = warnings + validation.warnings,
        )
    }

    // ==================== 绘图 ====================

    private fun drawBars(
        chart: ChartDocument,
        slot: Float,
        baseline: Float,
        lo: Float,
        hi: Float,
        warnings: MutableList<String>,
        out: StringBuilder,
        yOf: (Float) -> Float,
    ) {
        val barWidth = min(slot * 0.58f, 64f).coerceAtLeast(3f)
        val showValues = chart.points.size <= 12
        chart.points.forEachIndexed { index, point ->
            val value = point.value.coerceIn(lo, hi)
            val cx = PLOT_LEFT + slot * (index + 0.5f)
            val valueY = yOf(value)
            val top = min(valueY, baseline)
            val bottom = max(valueY, baseline)
            val height = bottom - top
            if (abs(value) > 1e-6f && height >= 0.5f) {
                out.append("<rect x=\"${fmt(cx - barWidth / 2f)}\" y=\"${fmt(top)}\"")
                out.append(" width=\"${fmt(barWidth)}\" height=\"${fmt(height)}\" rx=\"2\"")
                out.append(" fill=\"$ACCENT\" fill-opacity=\"0.82\"/>")
            }
            if (showValues) {
                val labelY = if (value >= 0f) top - 8f else bottom + 16f
                appendText(
                    out,
                    cx.coerceIn(24f, VIEW_WIDTH - 24f),
                    labelY.coerceIn(14f, VIEW_HEIGHT - 8f),
                    13f,
                    ACCENT,
                    "middle",
                    fmt(point.value),
                )
            }
        }
        if (chart.points.size > 12) warnings.add("数据点较多,已省略柱顶数值标签")
    }

    private fun drawLine(
        chart: ChartDocument,
        slot: Float,
        lo: Float,
        hi: Float,
        warnings: MutableList<String>,
        out: StringBuilder,
        yOf: (Float) -> Float,
    ) {
        val points = chart.points.mapIndexed { index, point ->
            (PLOT_LEFT + slot * (index + 0.5f)) to yOf(point.value.coerceIn(lo, hi))
        }
        if (points.size >= 2) {
            val pointText = points.joinToString(" ") { (x, y) -> "${fmt(x)},${fmt(y)}" }
            out.append("<polyline points=\"$pointText\" fill=\"none\" stroke=\"$ACCENT\"")
            out.append(" stroke-width=\"2.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/>")
        }
        val showValues = chart.points.size <= 10
        chart.points.forEachIndexed { index, point ->
            val (x, y) = points[index]
            out.append("<circle cx=\"${fmt(x)}\" cy=\"${fmt(y)}\" r=\"4\" fill=\"$ACCENT\"/>")
            if (showValues) {
                appendText(
                    out,
                    x.coerceIn(24f, VIEW_WIDTH - 24f),
                    (y - 10f).coerceIn(14f, VIEW_HEIGHT - 8f),
                    13f,
                    ACCENT,
                    "middle",
                    fmt(point.value),
                )
            }
        }
        if (chart.points.size > 10) warnings.add("数据点较多,已省略点值标签")
    }

    private fun appendLegend(out: StringBuilder, type: ChartType) {
        when (type) {
            ChartType.BAR -> {
                out.append("<rect x=\"${fmt(PLOT_LEFT)}\" y=\"43\" width=\"16\" height=\"10\" rx=\"2\"")
                out.append(" fill=\"$ACCENT\" fill-opacity=\"0.82\"/>")
            }

            ChartType.LINE -> {
                out.append("<line x1=\"${fmt(PLOT_LEFT)}\" y1=\"48\" x2=\"${fmt(PLOT_LEFT + 16f)}\" y2=\"48\"")
                out.append(" stroke=\"$ACCENT\" stroke-width=\"2.5\"/>")
                out.append("<circle cx=\"${fmt(PLOT_LEFT + 8f)}\" cy=\"48\" r=\"3\" fill=\"$ACCENT\"/>")
            }
        }
        appendText(out, PLOT_LEFT + 22f, 52f, 13f, MUTED, "start", "数据")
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

    // ==================== 坐标与刻度 ====================

    private fun resolveBounds(chart: ChartDocument): Pair<Float, Float> {
        val dataMin = chart.points.minOf { it.value }
        val dataMax = chart.points.maxOf { it.value }
        var lo = chart.yMin ?: min(dataMin, 0f)
        var hi = chart.yMax ?: max(dataMax, 0f)
        if (chart.yMin == null || chart.yMax == null) {
            if (hi <= lo) hi = lo + 1f
            val pad = (hi - lo) * 0.12f
            if (chart.yMin == null && lo < 0f) lo -= pad
            if (chart.yMax == null && hi > 0f) hi += pad
        }
        if (hi <= lo) hi = lo + 1f
        return lo to hi
    }

    private fun niceTicks(lo: Float, hi: Float): List<Double> {
        val range = (hi - lo).toDouble()
        if (!range.isFinite() || range <= 0.0) return listOf(lo.toDouble(), hi.toDouble())
        val step = niceStep(range / 5.0)
        val start = ceil(lo / step).toLong()
        val end = floor(hi / step).toLong()
        val ticks = ArrayList<Double>()
        if (end - start <= 24) {
            for (index in start..end) ticks.add(index.toDouble() * step)
        }
        if (ticks.isEmpty()) {
            ticks.add(lo.toDouble())
            ticks.add(hi.toDouble())
        }
        return ticks
    }

    private fun niceStep(raw: Double): Double {
        if (!raw.isFinite() || raw <= 0.0) return 1.0
        val exponent = floor(log10(raw))
        val base = 10.0.pow(exponent)
        val fraction = raw / base
        val nice = when {
            fraction <= 1.0 -> 1.0
            fraction <= 2.0 -> 2.0
            fraction <= 5.0 -> 5.0
            else -> 10.0
        }
        return nice * base
    }

    private fun axisLabel(value: Double): String {
        val magnitude = abs(value)
        return when {
            magnitude >= 1_000_000 -> fmt((value / 1_000_000).toFloat()) + "M"
            magnitude >= 10_000 -> fmt((value / 1_000).toFloat()) + "k"
            else -> fmt(value.toFloat())
        }
    }

    /** 卡片摘要/刻度共用的数值格式(去掉无意义的小数尾零)。 */
    fun formatValue(value: Float): String = fmt(value)

    private fun fmt(value: Float): String {
        if (!value.isFinite()) return "0"
        if (abs(value) < 0.0005f) return "0"
        val rounded = if (abs(value) >= 100f) {
            String.format(Locale.US, "%.0f", value)
        } else {
            String.format(Locale.US, "%.2f", value)
        }
        return if (rounded.contains('.')) rounded.trimEnd('0').trimEnd('.') else rounded
    }

    private fun fitText(raw: String, maxChars: Int): String {
        val value = raw.trim()
        if (value.length <= maxChars) return value
        return value.take(maxChars.coerceAtLeast(1) - 1) + "…"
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

data class ChartSvgResult(
    val svg: String?,
    val error: String?,
    val warnings: List<String>,
)
