package com.milknote.app.ui.agent

import java.util.Locale

/**
 * `milkchart` 数据图表 DSL:每行 `标签 | 数值`,标签可含中文/空格,最后一段必须是数值。
 * 解析只产出数据与 issue;受控 SVG 由 [MiniChartSvgBuilder] 生成,再走统一校验/渲染链路。
 */
object ChartDsl {

    fun parse(
        source: String,
        fallbackTitle: String? = null,
        typeHint: String? = null,
        yMinHint: String? = null,
        yMaxHint: String? = null,
    ): ChartDocument {
        val title = fallbackTitle?.trim()?.takeIf { it.isNotEmpty() } ?: "数据图表"
        val issues = ArrayList<ChartIssue>()
        val type = when (typeHint?.trim()?.lowercase(Locale.ROOT)) {
            null, "", "bar", "column" -> ChartType.BAR
            "line", "折线" -> ChartType.LINE
            else -> {
                issues.add(
                    ChartIssue(1, ChartSeverity.ERROR, "不支持的图表类型「${typeHint.trim()}」,仅支持 bar/line"),
                )
                ChartType.BAR
            }
        }
        val yMin = parseBound(yMinHint, "yMin", issues)
        val yMax = parseBound(yMaxHint, "yMax", issues)
        if (yMin != null && yMax != null && yMin >= yMax) {
            issues.add(ChartIssue(1, ChartSeverity.ERROR, "yMin($yMin)必须小于 yMax($yMax)"))
        }

        val points = ArrayList<ChartPoint>()
        source.split('\n').forEachIndexed { index, raw ->
            val lineNo = index + 1
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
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
            points.add(ChartPoint(label.ifEmpty { "第 ${points.size + 1} 项" }, value))
        }

        if (points.isEmpty()) {
            issues.add(ChartIssue(1, ChartSeverity.ERROR, "图表没有可用数据"))
        }

        return ChartDocument(
            title = title,
            type = type,
            yMin = yMin,
            yMax = yMax,
            points = points,
            issues = issues.toList(),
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
}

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

data class ChartPoint(val label: String, val value: Float)

data class ChartDocument(
    val title: String,
    val type: ChartType,
    val yMin: Float?,
    val yMax: Float?,
    val points: List<ChartPoint>,
    val issues: List<ChartIssue>,
) {
    val hasError: Boolean get() = issues.any { it.severity == ChartSeverity.ERROR }
    val minValue: Float get() = points.minOfOrNull { it.value } ?: 0f
    val maxValue: Float get() = points.maxOfOrNull { it.value } ?: 0f
}
