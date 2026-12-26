package com.milknote.app.ui.agent

import com.milknote.agent.FunctionGraph
import com.milknote.agent.FunctionGraphCurve
import com.milknote.agent.FunctionGraphSampler
import com.milknote.agent.FunctionGraphSpec
import com.milknote.agent.GraphSamplePoint
import com.milknote.agent.GraphViewport
import java.util.Locale
import kotlin.math.exp

/**
 * `milkplot` 函数绘图 DSL。
 *
 * 契约:先声明视口,再用 `expr:` / `shade:` / `hline:` / `vline:` / `point:` / `slider:`
 * 描述曲线、区域、参考线与参数。表达式只走 FunctionGraph 白名单,不执行任意代码。
 * 参数滑块只影响采样,不重建整张卡。
 */
object PlotDsl {

    fun parse(
        source: String,
        titleHint: String? = null,
        typeHint: String? = null,
        xMinHint: String? = null,
        xMaxHint: String? = null,
        yMinHint: String? = null,
        yMaxHint: String? = null,
        headerParams: Map<String, String> = emptyMap(),
    ): PlotDocument {
        val issues = ArrayList<PlotIssue>()
        val type = when (typeHint?.trim()?.lowercase(Locale.ROOT)) {
            null, "", "function", "函数" -> PlotType.FUNCTION
            "density", "密度", "heatmap" -> PlotType.DENSITY
            else -> {
                issues.add(PlotIssue(1, PlotSeverity.ERROR, "不支持的绘图类型「$typeHint」"))
                PlotType.FUNCTION
            }
        }
        val xMin = parseDouble(xMinHint, -6.0, "xMin", issues)
        val xMax = parseDouble(xMaxHint, 6.0, "xMax", issues)
        val yMin = parseDouble(yMinHint, if (type == PlotType.DENSITY) -3.0 else 0.0, "yMin", issues)
        val yMax = parseDouble(yMaxHint, if (type == PlotType.DENSITY) 3.0 else 1.0, "yMax", issues)
        if (xMin >= xMax || !(xMax - xMin).isFinite()) issues.add(PlotIssue(1, PlotSeverity.ERROR, "xMin 必须小于 xMax"))
        if (yMin >= yMax || !(yMax - yMin).isFinite()) issues.add(PlotIssue(1, PlotSeverity.ERROR, "yMin 必须小于 yMax"))

        val sliderLines = ArrayList<Pair<Int, List<String>>>()
        val contentLines = ArrayList<Pair<Int, List<String>>>()
        source.split('\n').forEachIndexed { index, raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val segments = DslAttrs.segments(line)
            val first = segments.firstOrNull() ?: return@forEachIndexed
            val pair = DslAttrs.keyValue(first)
            if (pair == null) {
                issues.add(PlotIssue(index + 1, PlotSeverity.WARNING, "未识别的行:$line"))
                return@forEachIndexed
            }
            val key = pair.first
            if (key == "slider" || key == "sliderparam" || key == "param") {
                sliderLines.add(index + 1 to segments)
            } else {
                contentLines.add(index + 1 to segments)
            }
        }

        val sliders = ArrayList<PlotSlider>()
        sliderLines.forEach { (line, segments) ->
            val first = DslAttrs.keyValue(segments.first()) ?: return@forEach
            val head = first.second
            val parts = head.split('=', limit = 2)
            if (parts.size != 2) {
                issues.add(PlotIssue(line, PlotSeverity.ERROR, "slider 需要「名称=默认值」"))
                return@forEach
            }
            val name = parts[0].trim()
            if (!name.matches(Regex("[A-Za-z_][A-Za-z0-9_]*"))) {
                issues.add(PlotIssue(line, PlotSeverity.ERROR, "参数名不合法:$name"))
                return@forEach
            }
            val value = parts[1].trim().toDoubleOrNull()
            if (value == null || !value.isFinite()) {
                issues.add(PlotIssue(line, PlotSeverity.ERROR, "参数 $name 默认值必须是有限数值"))
                return@forEach
            }
            val attrs = HashMap<String, String>()
            segments.drop(1).forEach { segment ->
                DslAttrs.assignment(segment)?.let { attrs[it.first] = it.second }
            }
            fun option(key: String, default: Double) =
                attrs[key]?.let { it.toDoubleOrNull() ?: Double.NaN } ?: default
            val min = option("min", value - 5.0)
            val max = option("max", value + 5.0)
            val step = option("step", (max - min) / 20.0)
            if (!min.isFinite() || !max.isFinite() || min >= max || !(max - min).isFinite()) {
                issues.add(PlotIssue(line, PlotSeverity.ERROR, "slider $name 需要有限范围且 min 必须小于 max"))
                return@forEach
            }
            if (!step.isFinite() || step <= 0.0 || !((max - min) / step).isFinite()) {
                issues.add(PlotIssue(line, PlotSeverity.ERROR, "slider $name 步长必须是正数"))
                return@forEach
            }
            sliders.add(
                PlotSlider(
                    name = name,
                    min = min,
                    max = max,
                    value = value.coerceIn(min, max),
                    step = step,
                    label = attrs["label"] ?: "参数 $name",
                ),
            )
        }
        val sliderNames = sliders.map { it.name }.toSet()
        if (sliders.map { it.name }.distinct().size != sliders.size) {
            issues.add(PlotIssue(1, PlotSeverity.ERROR, "slider 参数名重复"))
        }

        val curves = ArrayList<PlotCurve>()
        val shades = ArrayList<PlotShade>()
        val hlines = ArrayList<PlotHLine>()
        val vlines = ArrayList<PlotVLine>()
        val points = ArrayList<PlotPoint>()

        contentLines.forEach { (line, segments) ->
            val first = DslAttrs.keyValue(segments.first()) ?: return@forEach
            val attrs = HashMap<String, String>()
            segments.drop(1).forEach { segment ->
                DslAttrs.assignment(segment)?.let { attrs[it.first] = it.second }
            }
            when (first.first) {
                "expr", "curve" -> {
                    val expression = first.second.trim()
                    val normalized = normalizeOrIssue(expression, sliderNames, line, issues)
                    if (normalized != null) {
                        curves.add(
                            PlotCurve(
                                expression = expression,
                                normalized = normalized,
                                color = parseColor(attrs["color"], PlotColorToken.ACCENT),
                                label = attrs["label"]?.takeIf { it.isNotBlank() },
                            ),
                        )
                    }
                }

                "shade" -> {
                    val range = parseRange(first.second)
                    if (range == null) {
                        issues.add(PlotIssue(line, PlotSeverity.ERROR, "shade 需要「x=a..b」"))
                        return@forEach
                    }
                    val under = attrs["under"]?.trim().orEmpty()
                    shades.add(
                        PlotShade(
                            fromX = range.first,
                            toX = range.second,
                            under = under,
                            underNormalized = if (under.isEmpty()) null else {
                                normalizeOrIssue(under, sliderNames, line, issues)
                            },
                            color = parseColor(attrs["color"], PlotColorToken.ACCENT_SOFT),
                        ),
                    )
                }

                "hline" -> {
                    val y = first.second.removePrefix("y=").trim().toDoubleOrNull()
                    if (y == null || !y.isFinite()) {
                        issues.add(PlotIssue(line, PlotSeverity.ERROR, "hline 需要「y=数值」"))
                    } else {
                        hlines.add(PlotHLine(y, attrs["label"]))
                    }
                }

                "vline" -> {
                    val x = first.second.removePrefix("x=").trim().toDoubleOrNull()
                    if (x == null || !x.isFinite()) {
                        issues.add(PlotIssue(line, PlotSeverity.ERROR, "vline 需要「x=数值」"))
                    } else {
                        vlines.add(PlotVLine(x, attrs["label"]))
                    }
                }

                "point" -> {
                    val x = first.second.removePrefix("x=").trim().toDoubleOrNull()
                        ?: parsePair(first.second)?.first
                    val y = attrs["y"]?.toDoubleOrNull() ?: parsePair(first.second)?.second
                    if (x == null || y == null || !x.isFinite() || !y.isFinite()) {
                        issues.add(PlotIssue(line, PlotSeverity.ERROR, "point 需要 x/y 数值"))
                    } else {
                        points.add(PlotPoint(x, y, attrs["label"]))
                    }
                }

                else -> issues.add(
                    PlotIssue(line, PlotSeverity.WARNING, "未知绘图指令 ${first.first},已忽略"),
                )
            }
        }

        if (type == PlotType.FUNCTION && curves.isEmpty()) {
            issues.add(PlotIssue(1, PlotSeverity.ERROR, "函数图至少需要一条 expr"))
        }
        val density = if (type == PlotType.DENSITY) {
            DensityParams(
                muX = parseDouble(headerParams["mux"], 0.0, "muX", issues),
                muY = parseDouble(headerParams["muy"], 0.0, "muY", issues),
                sigmaX = parseDouble(headerParams["sigmax"], 1.0, "sigmaX", issues)
                    .takeIf { it > 0 } ?: 1.0,
                sigmaY = parseDouble(headerParams["sigmay"], 1.0, "sigmaY", issues)
                    .takeIf { it > 0 } ?: 1.0,
                rho = parseDouble(headerParams["rho"], 0.0, "rho", issues).coerceIn(-0.95, 0.95),
            )
        } else {
            null
        }

        return PlotDocument(
            title = titleHint?.trim()?.takeIf { it.isNotEmpty() } ?: "函数图像",
            type = type,
            xMin = xMin,
            xMax = xMax,
            yMin = yMin,
            yMax = yMax,
            curves = curves,
            shades = shades,
            hlines = hlines,
            vlines = vlines,
            points = points,
            sliders = sliders,
            density = density,
            issues = issues,
        )
    }

    private fun normalizeOrIssue(
        expression: String,
        variables: Set<String>,
        line: Int,
        issues: MutableList<PlotIssue>,
    ): String? {
        if (expression.isEmpty()) {
            issues.add(PlotIssue(line, PlotSeverity.ERROR, "表达式为空"))
            return null
        }
        return runCatching { FunctionGraph.normalizeExpression(expression, variables) }
            .getOrElse {
                issues.add(PlotIssue(line, PlotSeverity.ERROR, it.message ?: "表达式不合法"))
                null
            }
    }

    private fun parseDouble(
        raw: String?,
        fallback: Double,
        name: String,
        issues: MutableList<PlotIssue>,
    ): Double {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return fallback
        val value = text.toDoubleOrNull()
        if (value == null || !value.isFinite()) {
            issues.add(PlotIssue(1, PlotSeverity.WARNING, "$name「$text」不是有限数值,已用 $fallback"))
            return fallback
        }
        return value
    }

    private fun parseRange(raw: String): Pair<Double, Double>? {
        val body = raw.removePrefix("x=").trim()
        val parts = body.split("..")
        if (parts.size != 2) return null
        val from = parts[0].trim().toDoubleOrNull() ?: return null
        val to = parts[1].trim().toDoubleOrNull() ?: return null
        if (!from.isFinite() || !to.isFinite()) return null
        return minOf(from, to) to maxOf(from, to)
    }

    private fun parsePair(raw: String): Pair<Double, Double>? {
        val body = raw.trim().removePrefix("(").removeSuffix(")")
        val parts = body.split(',')
        if (parts.size != 2) return null
        val x = parts[0].trim().toDoubleOrNull() ?: return null
        val y = parts[1].trim().toDoubleOrNull() ?: return null
        return x to y
    }

    private fun parseColor(raw: String?, fallback: PlotColorToken): PlotColorToken =
        when (raw?.trim()?.lowercase(Locale.ROOT)) {
            "accent" -> PlotColorToken.ACCENT
            "accentsoft", "accent-soft", "soft" -> PlotColorToken.ACCENT_SOFT
            "ink" -> PlotColorToken.INK
            "red", "error", "danger" -> PlotColorToken.RED
            "green", "success" -> PlotColorToken.GREEN
            "muted", "gray", "grey" -> PlotColorToken.MUTED
            else -> fallback
        }
}

enum class PlotType { FUNCTION, DENSITY }

enum class PlotSeverity { ERROR, WARNING }

enum class PlotColorToken { ACCENT, ACCENT_SOFT, INK, RED, GREEN, MUTED }

data class PlotIssue(
    val line: Int,
    val severity: PlotSeverity,
    val message: String,
) {
    override fun toString(): String = buildString {
        append("第 ").append(line.coerceAtLeast(1)).append(" 行 · ")
        append(if (severity == PlotSeverity.ERROR) "错误" else "警告")
        append(":").append(message)
    }
}

data class PlotCurve(
    val expression: String,
    val normalized: String,
    val color: PlotColorToken,
    val label: String?,
)

data class PlotShade(
    val fromX: Double,
    val toX: Double,
    val under: String,
    val underNormalized: String?,
    val color: PlotColorToken,
)

data class PlotHLine(val y: Double, val label: String?)
data class PlotVLine(val x: Double, val label: String?)
data class PlotPoint(val x: Double, val y: Double, val label: String?) {
    fun inView(viewport: GraphViewport) = x in viewport.xMin..viewport.xMax && y in viewport.yMin..viewport.yMax
}

data class PlotSlider(
    val name: String,
    val min: Double,
    val max: Double,
    val value: Double,
    val step: Double,
    val label: String,
) {
    fun snap(fraction: Float): Double {
        if (fraction <= 0f) return min
        if (fraction >= 1f) return max
        val ticks = kotlin.math.round((max - min) * fraction / step)
        return (min + ticks * step).coerceIn(min, max)
    }
}

data class DensityParams(
    val muX: Double,
    val muY: Double,
    val sigmaX: Double,
    val sigmaY: Double,
    val rho: Double,
)

data class PlotDocument(
    val title: String,
    val type: PlotType,
    val xMin: Double,
    val xMax: Double,
    val yMin: Double,
    val yMax: Double,
    val curves: List<PlotCurve>,
    val shades: List<PlotShade>,
    val hlines: List<PlotHLine>,
    val vlines: List<PlotVLine>,
    val points: List<PlotPoint>,
    val sliders: List<PlotSlider>,
    val density: DensityParams?,
    val issues: List<PlotIssue>,
) {
    val hasError: Boolean get() = issues.any { it.severity == PlotSeverity.ERROR }
}

data class PlotCurveModel(
    val curve: PlotCurve,
    val segments: List<List<GraphSamplePoint>>,
)

data class PlotShadeModel(
    val shade: PlotShade,
    val segments: List<List<GraphSamplePoint>>,
)

data class PlotModel(
    val title: String,
    val type: PlotType,
    val viewport: GraphViewport,
    val curves: List<PlotCurveModel>,
    val shades: List<PlotShadeModel>,
    val hlines: List<PlotHLine>,
    val vlines: List<PlotVLine>,
    val points: List<PlotPoint>,
    val sliders: List<PlotSlider>,
    val density: DensityModel? = null,
    val issues: List<PlotIssue> = emptyList(),
) {
    /** 采样值保留给读数和阴影计算。显示时按交点裁切，防止视口外的曲线被压成水平线。 */
    val visibleCurves: List<PlotCurveModel> = curves.map { model ->
        model.copy(segments = model.segments.flatMap { clipCurve(it, viewport) })
    }

    /** 按公式和当前参数重新求值，不在采样点间猜测，也不跨越断点连线。 */
    fun read(fraction: Float): PlotReading {
        val x = viewport.xMin + (viewport.xMax - viewport.xMin) * fraction.coerceIn(0f, 1f)
        val params = sliders.associate { it.name to it.value }
        return PlotReading(x, curves.map {
            PlotEvaluator.sampleValue(it.curve.normalized, x, params)?.takeIf { y -> y.isFinite() }
        })
    }
}

data class PlotReading(val x: Double, val values: List<Double?>)

/** 预览、插入和交互图共用五个刻度，十进制等分避免零刻度变成极小数。 */
internal fun plotTickLabels(from: Double, to: Double): List<String> {
    val a = from.toBigDecimal()
    val step = (to.toBigDecimal() - a).divide(4.toBigDecimal())
    val ticks = List(5) { (a + step * it.toBigDecimal()).stripTrailingZeros() }
    for (precision in 4..17) {
        val labels = ticks.map { value ->
            val rounded = value.round(java.math.MathContext(precision)).stripTrailingZeros()
            val plain = rounded.toPlainString()
            if (plain.length <= 7) plain else rounded.toString().replace("E+", "E")
        }
        if (labels.distinct().size == ticks.size) return labels
    }
    return ticks.map { it.toString() }
}

private fun clipCurve(points: List<GraphSamplePoint>, view: GraphViewport): List<List<GraphSamplePoint>> {
    val range = view.yMin..view.yMax
    if (points.all { it.y in range }) return listOf(points)
    val segments = mutableListOf<List<GraphSamplePoint>>()
    var current = mutableListOf<GraphSamplePoint>()
    fun edge(from: GraphSamplePoint, to: GraphSamplePoint): GraphSamplePoint {
        if (from.y in range) return from
        val y = from.y.coerceIn(view.yMin, view.yMax)
        val x = from.x + (to.x - from.x) * ((y - from.y) / (to.y - from.y))
        return GraphSamplePoint(x, y)
    }
    fun finish() {
        if (current.size >= 2) segments.add(current)
        current = mutableListOf()
    }
    for (i in 1 until points.size) {
        val a = points[i - 1]
        val b = points[i]
        if (a.y < view.yMin && b.y < view.yMin || a.y > view.yMax && b.y > view.yMax) continue
        if (current.isEmpty()) current.add(edge(a, b))
        current.add(edge(b, a))
        if (b.y !in range) finish()
    }
    finish()
    return segments
}

data class DensityModel(
    val params: DensityParams,
    val columns: Int,
    val rows: Int,
    val minValue: Double,
    val maxValue: Double,
    /** row-major;0=低密度,1=高密度 */
    val values: List<Float>,
)

object PlotEvaluator {

    fun build(
        document: PlotDocument,
        sliderValues: Map<String, Double> = emptyMap(),
        samples: Int = 600,
    ): PlotModel {
        if (document.hasError) {
            return PlotModel(
                title = document.title,
                type = document.type,
                viewport = document.viewport(),
                curves = emptyList(),
                shades = emptyList(),
                hlines = document.hlines,
                vlines = document.vlines,
                points = document.points,
                sliders = document.sliders,
                density = null,
                issues = document.issues,
            )
        }
        val values = LinkedHashMap<String, Double>()
        document.sliders.forEach { slider ->
            values[slider.name] = (sliderValues[slider.name] ?: slider.value)
                .coerceIn(slider.min, slider.max)
        }
        val resolvedSliders = document.sliders.map { slider ->
            slider.copy(value = values.getValue(slider.name))
        }
        val curves = document.curves.map { curve ->
            val segments = runCatching {
                val spec = FunctionGraphSpec(
                    curves = listOf(
                        FunctionGraphCurve(
                            source = curve.expression,
                            expression = curve.normalized,
                            color = FunctionGraph.colorAt(0),
                        ),
                    ),
                    viewport = document.viewport(),
                )
                FunctionGraphSampler.segments(
                    spec = spec,
                    curveIndex = 0,
                    samples = samples,
                    parameters = values,
                )
            }.getOrDefault(emptyList())
            PlotCurveModel(curve, segments)
        }
        val firstCurve = curves.firstOrNull()
        val shades = document.shades.map { shade ->
            val segments = if (shade.underNormalized.isNullOrBlank()) {
                firstCurve?.segments.orEmpty()
            } else {
                runCatching {
                    val spec = FunctionGraphSpec(
                        curves = listOf(
                            FunctionGraphCurve(
                                source = shade.under,
                                expression = shade.underNormalized.orEmpty(),
                                color = FunctionGraph.colorAt(0),
                            ),
                        ),
                        viewport = document.viewport(),
                    )
                    FunctionGraphSampler.segments(
                        spec = spec,
                        curveIndex = 0,
                        samples = samples,
                        parameters = values,
                    )
                }.getOrDefault(emptyList())
            }.map { segment ->
                segment.filter { it.x in shade.fromX..shade.toX }
            }.filter { it.size >= 2 }
            PlotShadeModel(shade, segments)
        }
        val density = if (document.type == PlotType.DENSITY && document.density != null) {
            buildDensity(document, document.density)
        } else {
            null
        }
        return PlotModel(
            title = document.title,
            type = document.type,
            viewport = document.viewport(),
            curves = curves,
            shades = shades,
            hlines = document.hlines.filter { it.y in document.yMin..document.yMax },
            vlines = document.vlines.filter { it.x in document.xMin..document.xMax },
            points = document.points,
            sliders = resolvedSliders,
            density = density,
            issues = document.issues,
        )
    }

    private fun buildDensity(document: PlotDocument, params: DensityParams): DensityModel {
        val columns = 36
        val rows = 28
        val values = ArrayList<Double>(columns * rows)
        var minValue = Double.POSITIVE_INFINITY
        var maxValue = Double.NEGATIVE_INFINITY
        val norm = 1.0 / (2.0 * Math.PI * params.sigmaX * params.sigmaY *
            kotlin.math.sqrt(1.0 - params.rho * params.rho))
        for (row in 0 until rows) {
            val y = document.yMin + (document.yMax - document.yMin) * (row + 0.5) / rows
            for (column in 0 until columns) {
                val x = document.xMin + (document.xMax - document.xMin) * (column + 0.5) / columns
                val dx = (x - params.muX) / params.sigmaX
                val dy = (y - params.muY) / params.sigmaY
                val exponent = -(dx * dx - 2 * params.rho * dx * dy + dy * dy) /
                    (2 * (1 - params.rho * params.rho))
                val value = (norm * exp(exponent)).takeIf { it.isFinite() } ?: 0.0
                values.add(value)
                if (value < minValue) minValue = value
                if (value > maxValue) maxValue = value
            }
        }
        val range = (maxValue - minValue).takeIf { it > 1e-12 } ?: 1.0
        return DensityModel(
            params = params,
            columns = columns,
            rows = rows,
            minValue = minValue,
            maxValue = maxValue,
            values = values.map { ((it - minValue) / range).coerceIn(0.0, 1.0).toFloat() },
        )
    }

    /** 解析/测试用:表达式在当前参数下是否可采样。 */
    fun sampleValue(expression: String, x: Double, parameters: Map<String, Double>): Double? =
        FunctionGraphSampler.valueAt(expression, x, parameters)

    private fun PlotDocument.viewport(): GraphViewport = GraphViewport(xMin, xMax, yMin, yMax)
}
