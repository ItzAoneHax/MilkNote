package com.milknote.app.ui.agent

import java.util.Locale

/**
 * `milkcards` 富卡片与 `milkderivation` 公式链。
 *
 * cards: `::: card title="..." tone="success" value="..." icon="check"` … `:::`
 * derivation: 普通行是公式;`<> 说明` 是 ⇕ 箭头;`=> 结论` 是绿色结论。
 * 解析不执行公式,公式由 MilkMarkdownView 的 KaTeX 渲染。
 */
object CardsDsl {

    fun parseCards(
        source: String,
        fallbackTitle: String? = null,
        columnsHint: Int? = null,
    ): CardsDocument {
        val issues = ArrayList<CardsIssue>()
        val cards = ArrayList<MilkCard>()
        var title: String? = fallbackTitle?.trim()?.takeIf { it.isNotEmpty() }
        var currentHeader: String? = null
        var currentLine = 0
        val body = StringBuilder()

        fun flush(closed: Boolean) {
            val header = currentHeader ?: return
            val attrs = DslAttrs.parse(header)
            val cardTitle = attrs["title"]?.trim()?.takeIf { it.isNotEmpty() } ?: "卡片"
            val value = attrs["value"]?.trim()?.takeIf { it.isNotEmpty() }
            val description = body.toString().trim()
            if (!closed) {
                issues.add(CardsIssue(currentLine, CardsSeverity.WARNING, "卡片「$cardTitle」缺少收尾 :::"))
            }
            cards.add(
                MilkCard(
                    title = cardTitle,
                    value = value,
                    description = description,
                    tone = when (attrs["tone"]?.trim()?.lowercase(Locale.ROOT)) {
                        "success", "successful", "绿" -> CardTone.SUCCESS
                        "error", "danger", "红" -> CardTone.ERROR
                        "accent", "强调" -> CardTone.ACCENT
                        else -> CardTone.NEUTRAL
                    },
                    icon = attrs["icon"]?.trim()?.takeIf { it.isNotEmpty() },
                ),
            )
            currentHeader = null
            body.setLength(0)
        }

        source.split('\n').forEachIndexed { index, raw ->
            val line = raw.trim()
            if (line.startsWith("::: card")) {
                if (currentHeader != null) flush(closed = false)
                currentHeader = line.removePrefix(":::")
                currentLine = index + 1
                return@forEachIndexed
            }
            if (line == ":::") {
                flush(closed = true)
                return@forEachIndexed
            }
            if (currentHeader != null) {
                body.appendLine(raw)
                return@forEachIndexed
            }
            if (line.startsWith("title:")) {
                title = line.removePrefix("title:").trim().takeIf { it.isNotEmpty() } ?: title
            } else if (line.isNotEmpty()) {
                issues.add(CardsIssue(index + 1, CardsSeverity.WARNING, "卡片块外的内容已忽略:$line"))
            }
        }
        if (currentHeader != null) flush(closed = false)
        if (cards.isEmpty()) {
            issues.add(CardsIssue(1, CardsSeverity.ERROR, "没有找到 ::: card 卡片"))
        }
        val columns = (columnsHint ?: 2).coerceIn(1, 3)
        return CardsDocument(
            title = title ?: "卡片",
            columns = columns,
            cards = cards,
            issues = issues,
        )
    }

    fun parseDerivation(
        source: String,
        fallbackTitle: String? = null,
    ): DerivationDocument {
        val title = fallbackTitle?.trim()?.takeIf { it.isNotEmpty() } ?: "推导链"
        val steps = ArrayList<DerivationStep>()
        val issues = ArrayList<CardsIssue>()
        source.split('\n').forEachIndexed { index, raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEachIndexed
            when {
                line.startsWith("<>") -> {
                    val label = line.removePrefix("<>").trim()
                    if (label.isEmpty()) {
                        issues.add(CardsIssue(index + 1, CardsSeverity.WARNING, "箭头说明为空"))
                    }
                    steps.add(DerivationStep.Arrow(label))
                }

                line.startsWith("=>") -> {
                    val text = line.removePrefix("=>").trim()
                    if (text.isEmpty()) {
                        issues.add(CardsIssue(index + 1, CardsSeverity.WARNING, "结论为空"))
                    }
                    steps.add(DerivationStep.Conclusion(text))
                }

                else -> steps.add(DerivationStep.Formula(line))
            }
        }
        if (steps.none { it is DerivationStep.Formula }) {
            issues.add(CardsIssue(1, CardsSeverity.ERROR, "推导链没有公式"))
        }
        return DerivationDocument(title, steps, issues)
    }
}

enum class CardsSeverity { ERROR, WARNING }

data class CardsIssue(
    val line: Int,
    val severity: CardsSeverity,
    val message: String,
) {
    override fun toString(): String = buildString {
        append("第 ").append(line.coerceAtLeast(1)).append(" 行 · ")
        append(if (severity == CardsSeverity.ERROR) "错误" else "警告")
        append(":").append(message)
    }
}

enum class CardTone { NEUTRAL, SUCCESS, ERROR, ACCENT }

data class MilkCard(
    val title: String,
    val value: String?,
    val description: String,
    val tone: CardTone,
    val icon: String?,
)

data class CardsDocument(
    val title: String,
    val columns: Int,
    val cards: List<MilkCard>,
    val issues: List<CardsIssue>,
) {
    val hasError: Boolean get() = issues.any { it.severity == CardsSeverity.ERROR }
}

sealed interface DerivationStep {
    data class Formula(val latex: String) : DerivationStep
    data class Arrow(val label: String) : DerivationStep
    data class Conclusion(val text: String) : DerivationStep
}

data class DerivationDocument(
    val title: String,
    val steps: List<DerivationStep>,
    val issues: List<CardsIssue>,
) {
    val hasError: Boolean get() = issues.any { it.severity == CardsSeverity.ERROR }
}
