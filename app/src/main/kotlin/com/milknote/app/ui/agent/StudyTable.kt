package com.milknote.app.ui.agent

import com.milknote.agent.DataAnalysis
import com.milknote.agent.SampleStats
import java.math.BigDecimal
import java.math.MathContext

internal data class TableOrder(val column: Int, val ascending: Boolean = true) {
    fun toggle(index: Int) = when {
        column != index -> TableOrder(index)
        ascending -> TableOrder(index, false)
        else -> null
    }
}

internal data class TableRows(
    val headers: List<String>,
    val rows: List<List<String>>,
) {
    /** 仅对整列可比较的数据按数值排序，空行固定排末尾，同值维持原次序。 */
    fun indices(order: TableOrder?): List<Int> {
        if (order == null || order.column !in headers.indices) return rows.indices.toList()
        val cells = rows.map { it.getOrNull(order.column)?.trim().orEmpty() }
        val numbers = cells.map { it.tableNumber() }
        val numeric = cells.indices.all { cells[it].isBlank() || numbers[it] != null }
        return cells.indices.sortedWith { i, j ->
            when {
                cells[i].isEmpty() -> if (cells[j].isEmpty()) 0 else 1
                cells[j].isEmpty() -> -1
                else -> {
                    val cmp = if (numeric) numbers[i]!!.compareTo(numbers[j]!!)
                    else cells[i].compareTo(cells[j], ignoreCase = true)
                    if (order.ascending) cmp else -cmp
                }
            }
        }
    }

    fun stats(column: Int): SampleStats? {
        if (rows.size !in 2..DataAnalysis.MAX_SAMPLES) return null
        val values = rows.map { it.getOrNull(column)?.tableNumber() ?: return null }
        return runCatching { DataAnalysis.of(values).x }.getOrNull()
    }

    fun delimited(indices: List<Int>, separator: Char): String {
        fun line(cells: List<String>) = headers.indices.joinToString(separator.toString()) { index ->
            val raw = cells.getOrNull(index).orEmpty()
            // 表格来自模型或附件，电子表格打开时不能把文本作为公式执行。
            val trimmed = raw.trimStart { it.isWhitespace() || it == '\uFEFF' || it.isISOControl() }
            val value = if (trimmed.firstOrNull() in formulaLeaders && trimmed.tableNumber() == null) "'$raw" else raw
            if (value.any { it == separator || it == '"' || it == '\r' || it == '\n' }) {
                "\"" + value.replace("\"", "\"\"") + "\""
            } else value
        }
        return buildString {
            append(line(headers))
            indices.forEach { append("\r\n"); append(line(rows[it])) }
        }
    }

    companion object {
        private val formulaLeaders = setOf('=', '@', '+', '-', '＝', '＠', '＋', '－')
        private val number = Regex("""[+\-]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+\-]?\d+)?%?""")

        private fun String.tableNumber(): Double? {
            val trimmed = trim()
            if (!number.matches(trimmed)) return null
            val d = trimmed.removeSuffix("%").toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
            return if (trimmed.endsWith('%')) d / 100 else d
        }

        fun from(table: MarkdownLite.Block.Table): TableRows {
            fun cell(spans: List<MarkdownLite.Span>) = spans.joinToString("") { it.plainText() }
            return TableRows(table.headers.map(::cell), table.rows.map { it.map(::cell) })
        }
    }
}

internal fun ChartDocument.toTable(): MarkdownLite.Block.Table {
    val columns = points.maxOfOrNull { it.values.size } ?: 1
    val headers = listOf("项目") + List(columns) { i ->
        series.getOrNull(i)?.takeIf { it.isNotBlank() } ?: if (columns == 1) "数值" else "系列 ${i + 1}"
    }
    val rows = points.map { p ->
        listOf(p.label) + p.values.map { n ->
            val decimal = n.toString().toBigDecimal()
            if (valueFormat == ChartValueFormat.PERCENT) decimal.movePointRight(2).stripTrailingZeros().toPlainString() + "%"
            else decimal.stripTrailingZeros().toPlainString()
        }
    }
    return plainTable(headers, rows)
}

internal fun plainTable(headers: List<String>, rows: List<List<String>>): MarkdownLite.Block.Table {
    fun cell(text: String) = listOf(MarkdownLite.Span.Plain(text))
    return MarkdownLite.Block.Table(
        headers.map(::cell),
        headers.indices.map { if (it == 0) MarkdownLite.TableAlign.LEFT else MarkdownLite.TableAlign.RIGHT },
        rows.map { it.map(::cell) },
    )
}

/** 读数保留有效位，避免把接近零的非零量显示为 0。 */
internal fun studyNumber(value: Double?, significant: Int = 7): String {
    if (value == null || !value.isFinite()) return "—"
    val decimal = BigDecimal.valueOf(value).round(MathContext(significant)).stripTrailingZeros()
    return if (kotlin.math.abs(value) in 1e-5..1e8) decimal.toPlainString() else decimal.toString()
}
