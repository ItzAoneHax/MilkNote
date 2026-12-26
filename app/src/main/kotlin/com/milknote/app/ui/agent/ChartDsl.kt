package com.milknote.app.ui.agent

import java.util.Locale

/**
 * `milkchart` 数据图表 DSL:每行 `标签 | 数值`。
 * stacked 用 `标签 | v1 | v2 …`,series 给出系列名;ref/note 行提供参考线与标注。
 * 解析只产出数据与 issue;受控 SVG 由 [MiniChartSvgBuilder] 生成。
 */
object ChartDsl {

    fun parse(
        source: String,
        fallbackTitle: String? = null,
        typeHint: String? = null,
        yMinHint: String? = null,
        yMaxHint: String? = null,
        seriesHint: String? = null,
        referenceHint: String? = null,
        referenceLabelHint: String? = null,
        formatHint: String? = null,
        sourceHint: String? = null,
        courseHint: String? = null,
    ): ChartDocument {
        val title = fallbackTitle?.trim()?.takeIf { it.isNotEmpty() } ?: "数据图表"
        val issues = ArrayList<ChartIssue>()
        val type = when (typeHint?.trim()?.lowercase(Locale.ROOT)) {
            null, "", "bar", "column", "柱状", "柱状图" -> ChartType.BAR
            "line", "折线", "折线图" -> ChartType.LINE
            "pie", "饼图" -> ChartType.PIE
            "area", "面积", "面积图" -> ChartType.AREA
            "stacked", "stack", "堆叠", "堆叠图" -> ChartType.STACKED
            else -> {
                issues.add(
                    ChartIssue(
                        1,
                        ChartSeverity.ERROR,
                        "不支持的图表类型「${typeHint.trim()}」,仅支持 bar/line/pie/area/stacked",
                    ),
                )
                ChartType.BAR
            }
        }
        val yMin = parseBound(yMinHint, "yMin", issues)
        val yMax = parseBound(yMaxHint, "yMax", issues)
        if (yMin != null && yMax != null && yMin >= yMax) {
            issues.add(ChartIssue(1, ChartSeverity.ERROR, "yMin($yMin)必须小于 yMax($yMax)"))
        }
        val series = seriesHint?.split(',', '，')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        val valueFormat = when (formatHint?.trim()?.lowercase(Locale.ROOT)) {
            "percent", "百分比", "%" -> ChartValueFormat.PERCENT
            else -> ChartValueFormat.NUMBER
        }
        var reference = parseBound(referenceHint, "reference", issues)
        var referenceLabel = referenceLabelHint?.trim()?.takeIf { it.isNotEmpty() }
        val annotations = ArrayList<ChartAnnotation>()
        val points = ArrayList<ChartPoint>()

        source.split('\n').forEachIndexed { index, raw ->
            val lineNo = index + 1
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val first = line.substringBefore('|').trim()
            val head = DslAttrs.keyValue(first)
            if (head != null && head.first == "ref") {
                val value = head.second.toFloatOrNull()?.takeIf { it.isFinite() }
                if (value == null || !value.isFinite()) {
                    issues.add(ChartIssue(lineNo, ChartSeverity.WARNING, "参考线数值「${head.second}」无效"))
                } else {
                    reference = value
                    DslAttrs.segments(line).drop(1).firstOrNull()?.let { label ->
                        val pair = DslAttrs.keyValue(label)
                        referenceLabel = if (pair?.first == "label") pair.second else label.ifBlank { null }
                    }
                }
                return@forEachIndexed
            }
            if (head != null && head.first == "note") {
                val parts = DslAttrs.segments(line)
                val x = head.second.toFloatOrNull()
                val y = parts.getOrNull(1)?.toFloatOrNull()
                val text = parts.getOrNull(2)?.substringAfter(':', "").orEmpty().ifEmpty {
                    parts.getOrNull(2).orEmpty()
                }
                if (x == null || y == null || !x.isFinite() || !y.isFinite()) {
                    issues.add(ChartIssue(lineNo, ChartSeverity.WARNING, "note 需要「索引 | y | 文本」"))
                } else {
                    annotations.add(ChartAnnotation(x, y, text.ifBlank { "标注" }))
                }
                return@forEachIndexed
            }

            if (type == ChartType.STACKED) {
                val parts = DslAttrs.segments(line)
                if (parts.size < 2) {
                    issues.add(ChartIssue(lineNo, ChartSeverity.WARNING, "堆叠行需要「标签 | 数值 | 数值…」"))
                    return@forEachIndexed
                }
                val label = parts.first().ifEmpty { "第 ${points.size + 1} 项" }
                val values = parts.drop(1).mapNotNull { it.toFloatOrNull() }
                if (values.isEmpty() || values.size != parts.size - 1 || !values.sum().isFinite()) {
                    issues.add(ChartIssue(lineNo, ChartSeverity.WARNING, "堆叠行含无效数值,已忽略"))
                    return@forEachIndexed
                }
                points.add(ChartPoint(label, values.sum(), values))
                return@forEachIndexed
            }

            val separator = line.lastIndexOf('|')
            if (separator <= 0 || separator >= line.lastIndex) {
                issues.add(ChartIssue(lineNo, ChartSeverity.WARNING, "缺少「标签 | 数值」格式,已忽略:$line"))
                return@forEachIndexed
            }
            val label = line.substring(0, separator).trim()
            val valueText = line.substring(separator + 1).trim()
            val value = valueText.toFloatOrNull()
            if (value == null || !value.isFinite()) {
                issues.add(ChartIssue(lineNo, ChartSeverity.WARNING, "数值「$valueText」不是有效数字,已忽略"))
                return@forEachIndexed
            }
            if (label.isEmpty()) {
                issues.add(ChartIssue(lineNo, ChartSeverity.WARNING, "标签为空,已用「第 ${points.size + 1} 项」代替"))
            }
            points.add(ChartPoint(label.ifEmpty { "第 ${points.size + 1} 项" }, value, listOf(value)))
        }

        if (points.isEmpty() && sourceHint.isNullOrBlank()) {
            issues.add(ChartIssue(1, ChartSeverity.ERROR, "图表没有可用数据"))
        }
        if (type == ChartType.STACKED && points.isNotEmpty()) {
            val count = points.first().values.size
            if (points.any { it.values.size != count }) {
                issues.add(ChartIssue(1, ChartSeverity.ERROR, "堆叠行的系列数量不一致"))
            }
            if (series.isNotEmpty() && series.size != count) {
                issues.add(ChartIssue(1, ChartSeverity.WARNING, "series 数量与堆叠列数不一致"))
            }
        }
        if (type == ChartType.PIE && points.any { it.value < 0 }) {
            issues.add(ChartIssue(1, ChartSeverity.ERROR, "饼图不支持负值"))
        }

        return ChartDocument(
            title = title,
            type = type,
            yMin = yMin,
            yMax = yMax,
            points = points,
            issues = issues.toList(),
            series = series,
            reference = reference,
            referenceLabel = referenceLabel,
            annotations = annotations,
            valueFormat = valueFormat,
            source = sourceHint?.trim()?.takeIf { it.isNotEmpty() },
            courseId = courseHint?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    private fun parseBound(raw: String?, name: String, issues: MutableList<ChartIssue>): Float? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val value = text.toFloatOrNull()
        if (value == null || !value.isFinite()) {
            issues.add(ChartIssue(1, ChartSeverity.WARNING, "$name「$text」不是有效数字,已按数据自动计算"))
            return null
        }
        return value
    }
}

enum class ChartType(val label: String) {
    BAR("柱状图"),
    LINE("折线图"),
    PIE("饼图"),
    AREA("面积图"),
    STACKED("堆叠图"),
}

enum class ChartValueFormat { NUMBER, PERCENT }

enum class ChartSeverity { ERROR, WARNING }

data class ChartIssue(
    val line: Int,
    val severity: ChartSeverity,
    val message: String,
) {
    override fun toString(): String = buildString {
        append("第 ").append(line.coerceAtLeast(1)).append(" 行 · ")
        append(if (severity == ChartSeverity.ERROR) "错误" else "警告")
        append(":").append(message)
    }
}

data class ChartPoint(
    val label: String,
    val value: Float,
    val values: List<Float> = listOf(value),
)

data class ChartAnnotation(
    val x: Float,
    val y: Float,
    val text: String,
)

data class ChartDocument(
    val title: String,
    val type: ChartType,
    val yMin: Float?,
    val yMax: Float?,
    val points: List<ChartPoint>,
    val issues: List<ChartIssue>,
    val series: List<String> = emptyList(),
    val reference: Float? = null,
    val referenceLabel: String? = null,
    val annotations: List<ChartAnnotation> = emptyList(),
    val valueFormat: ChartValueFormat = ChartValueFormat.NUMBER,
    val source: String? = null,
    val courseId: String? = null,
) {
    val hasError: Boolean get() = issues.any { it.severity == ChartSeverity.ERROR }
    val minValue: Float get() = points.minOfOrNull { it.value } ?: 0f
    val maxValue: Float get() = points.maxOfOrNull { it.value } ?: 0f
}
