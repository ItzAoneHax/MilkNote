package com.milknote.app.ui.agent

import java.util.Locale

/**
 * `milkquiz` 测验 DSL(交互式测验卡)。
 *
 * 契约:题型 → 分值 → 题干 → 选项 → `::: answer`(必填)→ `::: analysis` / `::: knowledge`(可选)。
 * 解析器不抛异常:坏题降级为普通文本 + issue,内容不丢;只有可作答的题参与计分。
 * 判题口径固定在这里,卡片与持久化层共用同一套答案归一化,避免「看起来一样却判错」。
 */
object QuizDsl {

    fun parse(
        source: String,
        fallbackTitle: String? = null,
        declaredTotal: Int? = null,
        modeHint: String? = null,
        passHint: Int? = null,
        courseHint: String? = null,
        quizIdHint: String? = null,
        moduleHint: String? = null,
    ): QuizDocument {
        val title = fallbackTitle?.trim()?.takeIf { it.isNotEmpty() } ?: "随堂测验"
        val issues = ArrayList<QuizIssue>()
        val mode = when (modeHint?.trim()?.lowercase(Locale.ROOT)) {
            null, "", "practice", "练习", "随堂" -> QuizMode.PRACTICE
            "exam", "考试", "整卷" -> QuizMode.EXAM
            else -> {
                issues.add(QuizIssue(1, QuizSeverity.WARNING, "未知 mode「$modeHint」,已按 practice 处理"))
                QuizMode.PRACTICE
            }
        }
        val passScore = passHint?.coerceIn(0, 100)
        val courseId = courseHint?.trim()?.takeIf { it.isNotEmpty() } ?: "default"
        val quizId = quizIdHint?.trim().orEmpty()
        val module = moduleHint?.trim()?.takeIf { it.isNotEmpty() }
        if (mode == QuizMode.EXAM && quizId.isEmpty()) {
            issues.add(QuizIssue(1, QuizSeverity.WARNING, "整卷缺少 id,学情记录将无法与 milkstats 关联"))
        }
        val lines = source.split('\n')
        val builders = ArrayList<QuestionBuilder>()
        var current: QuestionBuilder? = null
        var block: String? = null
        var i = 0

        fun flush() {
            current?.let(builders::add)
            current = null
            block = null
        }

        while (i < lines.size) {
            val raw = lines[i]
            val trimmed = raw.trim()
            val lineNo = i + 1

            if (block != null) {
                if (trimmed == ":::") {
                    block = null
                    i++
                    continue
                }
                current?.let { b ->
                    when (block) {
                        "answer" -> b.answer.appendLine(raw)
                        "analysis" -> b.analysis.appendLine(raw)
                        "knowledge" -> b.knowledge.appendLine(raw)
                    }
                }
                i++
                continue
            }

            if (trimmed == ":::") {
                i++
                continue
            }
            if (trimmed.startsWith(":::")) {
                val opening = trimmed.removePrefix(":::").trim()
                val key = opening.substringBefore(' ').lowercase(Locale.ROOT)
                val inline = opening.substringAfter(' ', "").trim()
                if (key == "answer" || key == "analysis" || key == "knowledge") {
                    block = key
                    current?.let { b ->
                        if (inline.isNotEmpty()) {
                            when (key) {
                                "answer" -> b.answer.appendLine(inline)
                                "analysis" -> b.analysis.appendLine(inline)
                                "knowledge" -> b.knowledge.appendLine(inline)
                            }
                        }
                    }
                    i++
                    continue
                }
                current?.let { b -> if (trimmed.isNotEmpty()) b.stem.appendLine(raw) }
                issues.add(
                    QuizIssue(lineNo, QuizSeverity.WARNING, "未识别的块标记「$trimmed」,已按题干保留"),
                )
                i++
                continue
            }

            val header = questionPattern.matchEntire(raw)
            if (header != null) {
                flush()
                val builder = QuestionBuilder(
                    initialNumber = header.groupValues[1].toIntOrNull() ?: (builders.size + 1),
                    line = lineNo,
                )
                parseHeader(header.groupValues[2], builder, issues, lineNo)
                current = builder
                i++
                continue
            }

            val b = current
            if (b == null) {
                if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                    issues.add(
                        QuizIssue(lineNo, QuizSeverity.WARNING, "题目外的内容已忽略:$trimmed"),
                    )
                }
                i++
                continue
            }

            if (trimmed.isEmpty()) {
                i++
                continue
            }

            val option = optionPattern.matchEntire(raw)
            if (option != null && b.answer.isBlank() && b.analysis.isBlank()) {
                b.options.add(
                    QuizOption(
                        label = option.groupValues[1].uppercase(Locale.ROOT),
                        text = option.groupValues[2].trim(),
                    ),
                )
                i++
                continue
            }

            if (b.options.isEmpty()) {
                b.stem.appendLine(raw)
            } else {
                val last = b.options.last()
                b.options[b.options.lastIndex] = last.copy(text = "${last.text} ${trimmed}".trim())
            }
            i++
        }
        flush()

        val usedNumbers = HashSet<Int>()
        builders.forEach { builder ->
            var number = builder.number.coerceAtLeast(1)
            while (!usedNumbers.add(number)) number++
            if (number != builder.number) {
                issues.add(
                    QuizIssue(
                        builder.line,
                        QuizSeverity.WARNING,
                        "题号 ${builder.number} 重复,已改为 $number",
                    ),
                )
                builder.number = number
            }
        }

        val explicitSum = builders.sumOf { it.score ?: 0 }
        val missing = builders.count { it.score == null }
        val baseScore = if (declaredTotal != null && missing > 0) {
            ((declaredTotal - explicitSum).coerceAtLeast(0)) / missing
        } else {
            1
        }
        var extra = if (declaredTotal != null && missing > 0) {
            ((declaredTotal - explicitSum).coerceAtLeast(0)) % missing
        } else {
            0
        }
        val defaultScores = HashMap<Int, Int>()
        builders.forEachIndexed { index, builder ->
            if (builder.score == null) {
                defaultScores[index] = baseScore + if (extra > 0) {
                    extra--
                    1
                } else {
                    0
                }
            }
        }

        val questions = builders.mapIndexed { index, builder ->
            buildQuestion(builder, defaultScores[index] ?: builder.score ?: 1, issues)
        }

        if (questions.isEmpty()) {
            issues.add(QuizIssue(1, QuizSeverity.ERROR, "测验没有题目"))
        } else if (questions.none { it.error == null }) {
            issues.add(QuizIssue(1, QuizSeverity.ERROR, "没有可作答的题目"))
        }

        if (declaredTotal != null && questions.isNotEmpty()) {
            val actual = questions.sumOf { it.score }
            if (actual != declaredTotal) {
                issues.add(
                    QuizIssue(
                        1,
                        QuizSeverity.WARNING,
                        "标注总分 $declaredTotal 与题目分值合计 $actual 不一致",
                    ),
                )
            }
        }

        return QuizDocument(
            title = title,
            declaredTotal = declaredTotal,
            questions = questions,
            issues = issues.toList(),
            mode = mode,
            passScore = passScore,
            courseId = courseId,
            quizId = quizId,
            module = module,
        )
    }

    // ==================== 题干 / 标签 ====================

    private val questionPattern = Regex("^\\s*(?:#{1,6}\\s*)?(\\d{1,3})\\s*[.、)]\\s*(.*)$")
    private val optionPattern = Regex("^\\s*([A-Ha-h])\\s*[.、)]\\s*(.*)$")
    private val typeTag = Regex("[\\[【]\\s*(单选|多选|判断|填空|选择)\\s*[\\]】]")
    private val scoreTag = Regex("[\\[【]\\s*(\\d{1,3})\\s*分\\s*[\\]】]")

    private class QuestionBuilder(initialNumber: Int, val line: Int) {
        var number: Int = initialNumber
        var kind: QuizKind? = null
        var score: Int? = null
        val stem = StringBuilder()
        val options = ArrayList<QuizOption>()
        val answer = StringBuilder()
        val analysis = StringBuilder()
        val knowledge = StringBuilder()
    }

    private fun parseHeader(
        header: String,
        builder: QuestionBuilder,
        issues: MutableList<QuizIssue>,
        line: Int,
    ) {
        typeTag.find(header)?.let { match ->
            builder.kind = when (match.groupValues[1]) {
                "多选" -> QuizKind.MULTIPLE
                "判断" -> QuizKind.TRUE_FALSE
                "填空" -> QuizKind.FILL
                else -> QuizKind.SINGLE
            }
        }
        scoreTag.find(header)?.let { builder.score = it.groupValues[1].toIntOrNull() }
        val stem = header.replace(typeTag, "").replace(scoreTag, "").trim()
        if (stem.isNotEmpty()) builder.stem.append(stem)
        if (builder.kind == null) {
            issues.add(
                QuizIssue(line, QuizSeverity.WARNING, "缺少题型标签,提交时按选项/答案推断"),
            )
        }
    }

    // ==================== 判题 ====================

    private fun buildQuestion(
        builder: QuestionBuilder,
        score: Int,
        issues: MutableList<QuizIssue>,
    ): QuizQuestion {
        val rawAnswer = builder.answer.toString().trim()
        val rawAnalysis = builder.analysis.toString().trim().takeIf { it.isNotEmpty() }
        val knowledge = builder.knowledge.toString()
            .split(Regex("[,，、;；\\s]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val kind = builder.kind ?: inferKind(builder, rawAnswer)
        var options = builder.options.toList()
        var error: String? = null
        var answerLabels: Set<String> = emptySet()
        var answerAlternatives: List<String> = emptyList()
        var displayAnswer = rawAnswer

        when (kind) {
            QuizKind.SINGLE, QuizKind.MULTIPLE -> {
                if (options.size < 2) {
                    error = "选择题至少需要 2 个选项"
                } else {
                    answerLabels = parseChoiceLabels(rawAnswer, options)
                    if (answerLabels.isEmpty()) {
                        error = "答案缺失或与选项不匹配"
                    } else if (kind == QuizKind.SINGLE && answerLabels.size > 1) {
                        error = "单选题答案只能有一个选项"
                    } else {
                        displayAnswer = answerLabels.sorted().joinToString(",")
                    }
                }
            }

            QuizKind.TRUE_FALSE -> {
                // 判断题统一用「正确 / 错误」两项;模型即使写了 A/B 也按语义判题
                options = listOf(
                    QuizOption("正确", "正确"),
                    QuizOption("错误", "错误"),
                )
                val label = normalizeChoiceLabel(rawAnswer)
                val byLabel = builder.options.firstOrNull { it.label == label }?.text
                val normalized = normalizeTrueFalse(byLabel ?: rawAnswer)
                if (normalized == null) {
                    error = "判断题答案必须是「正确」或「错误」"
                } else {
                    displayAnswer = normalized
                }
            }

            QuizKind.FILL -> {
                val rawAlternatives = rawAnswer.split('|')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                answerAlternatives = rawAlternatives
                    .map(::normalizeFillAnswer)
                    .filter { it.isNotEmpty() }
                    .distinct()
                if (answerAlternatives.isEmpty()) {
                    error = "填空题缺少可接受答案"
                } else {
                    displayAnswer = rawAlternatives
                        .distinctBy(::normalizeFillAnswer)
                        .joinToString(" | ")
                }
            }
        }

        if (builder.stem.isBlank()) {
            error = error ?: "题干为空"
        }
        if (error != null) {
            issues.add(QuizIssue(builder.line, QuizSeverity.ERROR, "第 ${builder.number} 题:$error"))
        }

        return QuizQuestion(
            number = builder.number,
            kind = kind,
            score = score,
            stem = builder.stem.toString().trim(),
            options = options,
            answer = displayAnswer,
            answerLabels = answerLabels,
            answerAlternatives = answerAlternatives,
            analysis = rawAnalysis,
            knowledge = knowledge,
            error = error,
            line = builder.line,
        )
    }

    private fun inferKind(builder: QuestionBuilder, rawAnswer: String): QuizKind = when {
        builder.options.size >= 2 -> QuizKind.SINGLE
        normalizeTrueFalse(rawAnswer) != null -> QuizKind.TRUE_FALSE
        else -> QuizKind.FILL
    }

    private fun parseChoiceLabels(rawAnswer: String, options: List<QuizOption>): Set<String> {
        val cleaned = rawAnswer.trim()
            .removePrefix("答案:")
            .removePrefix("答案：")
            .trim()
        if (cleaned.isEmpty()) return emptySet()
        val tokens = cleaned.split(Regex("[,，、;；\\s]+")).filter { it.isNotEmpty() }
        val labels = linkedSetOf<String>()
        options.forEach { option ->
            val optionText = normalizeFillAnswer(option.text)
            val matched = tokens.any { token ->
                normalizeChoiceLabel(token) == option.label ||
                    normalizeFillAnswer(token) == optionText ||
                    normalizeFillAnswer(token).let { value ->
                        value.endsWith(optionText) && optionText.length >= 4
                    }
            }
            if (matched) labels.add(option.label)
        }
        if (labels.isNotEmpty()) return labels
        tokens.forEach { token -> normalizeChoiceLabel(token)?.let { labels.add(it) } }
        return labels.filterTo(linkedSetOf()) { label -> options.any { it.label == label } }
    }

    /** 填空比较口径:全角/半角空白归一、压缩空白、忽略大小写。 */
    fun normalizeFillAnswer(raw: String): String {
        val sb = StringBuilder(raw.length)
        raw.forEach { c ->
            when {
                c == '\u3000' -> sb.append(' ')
                c.code in 0xFF01..0xFF5E -> sb.append((c.code - 0xFEE0).toChar())
                else -> sb.append(c)
            }
        }
        return sb.toString()
            .trim()
            .replace(Regex("\\s+"), " ")
            .lowercase(Locale.ROOT)
    }

    private fun normalizeChoiceLabel(raw: String): String? {
        val normalized = normalizeFillAnswer(raw).trim('(', ')', '[', ']', '.', '。', '、', ',')
        if (normalized.isEmpty()) return null
        val c = normalized.first()
        val upper = c.uppercaseChar()
        return upper.takeIf { it in 'A'..'H' }?.toString()
    }

    private fun normalizeTrueFalse(raw: String): String? {
        val value = normalizeFillAnswer(raw).trim('。', '.', '，', ',', '、', '(', ')', '（', '）')
        return when (value) {
            "正确", "对", "是", "true", "t", "√", "yes", "y" -> "正确"
            "错误", "错", "否", "false", "f", "×", "x", "no", "n" -> "错误"
            else -> null
        }
    }

    fun isCorrect(question: QuizQuestion, answer: QuizAnswer?): Boolean {
        if (question.error != null || answer == null) return false
        return when (question.kind) {
            QuizKind.SINGLE, QuizKind.MULTIPLE ->
                answer is QuizAnswer.Choice && answer.labels == question.answerLabels

            QuizKind.TRUE_FALSE ->
                answer is QuizAnswer.Choice &&
                    answer.labels.size == 1 &&
                    answer.labels.first() == question.answer

            QuizKind.FILL ->
                answer is QuizAnswer.Text &&
                    question.answerAlternatives.any { it == normalizeFillAnswer(answer.value) }
        }
    }

    fun grade(document: QuizDocument, answers: Map<Int, QuizAnswer>): QuizResult {
        val correct = ArrayList<Int>()
        val wrong = ArrayList<Int>()
        val unanswered = ArrayList<Int>()
        var score = 0
        document.questions.filter { it.error == null }.forEach { question ->
            val answer = answers[question.number]
            when {
                answer == null || !answer.isAnswered -> unanswered.add(question.number)
                isCorrect(question, answer) -> {
                    correct.add(question.number)
                    score += question.score
                }

                else -> wrong.add(question.number)
            }
        }
        return QuizResult(
            score = score,
            maxScore = document.maxScore,
            correct = correct,
            wrong = wrong,
            unanswered = unanswered,
        )
    }
}

enum class QuizKind(val label: String) {
    SINGLE("单选"),
    MULTIPLE("多选"),
    TRUE_FALSE("判断"),
    FILL("填空"),
}

enum class QuizSeverity { ERROR, WARNING }

data class QuizIssue(
    val line: Int,
    val severity: QuizSeverity,
    val message: String,
) {
    override fun toString(): String = buildString {
        append("第 ").append(line.coerceAtLeast(1)).append(" 行 · ")
        append(if (severity == QuizSeverity.ERROR) "错误" else "警告")
        append(":").append(message)
    }
}

data class QuizOption(val label: String, val text: String)

data class QuizQuestion(
    val number: Int,
    val kind: QuizKind,
    val score: Int,
    val stem: String,
    val options: List<QuizOption>,
    val answer: String,
    val answerLabels: Set<String> = emptySet(),
    val answerAlternatives: List<String> = emptyList(),
    val analysis: String? = null,
    val knowledge: List<String> = emptyList(),
    val error: String? = null,
    val line: Int = 0,
)

data class QuizDocument(
    val title: String,
    val declaredTotal: Int?,
    val questions: List<QuizQuestion>,
    val issues: List<QuizIssue>,
    val mode: QuizMode = QuizMode.PRACTICE,
    val passScore: Int? = null,
    val courseId: String = "default",
    val quizId: String = "",
    val module: String? = null,
) {
    val validQuestions: List<QuizQuestion> get() = questions.filter { it.error == null }
    val invalidCount: Int get() = questions.count { it.error != null }
    val maxScore: Int get() = validQuestions.sumOf { it.score }
    val errorCount: Int get() = issues.count { it.severity == QuizSeverity.ERROR }
    val hasError: Boolean get() = errorCount > 0
    val passScoreValue: Int get() = (passScore ?: DEFAULT_PASS).coerceIn(0, 100)

    fun scorePercent(score: Int): Int =
        if (maxScore <= 0) 0 else (score * 100 / maxScore)

    fun passed(score: Int): Boolean =
        maxScore > 0 && scorePercent(score) >= passScoreValue

    fun moduleOf(question: QuizQuestion): String =
        question.knowledge.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: module
            ?: "未分类"

    companion object { const val DEFAULT_PASS = 60 }
}

enum class QuizMode(val label: String) {
    PRACTICE("随堂"),
    EXAM("整卷"),
}

sealed interface QuizAnswer {
    val isAnswered: Boolean

    data class Choice(val labels: Set<String>) : QuizAnswer {
        override val isAnswered: Boolean get() = labels.isNotEmpty()
    }

    data class Text(val value: String) : QuizAnswer {
        override val isAnswered: Boolean get() = value.isNotBlank()
    }
}

data class QuizResult(
    val score: Int,
    val maxScore: Int,
    val correct: List<Int>,
    val wrong: List<Int>,
    val unanswered: List<Int> = emptyList(),
)

/** 正确答案的展示文本:选择题带选项内容,填空列出全部可接受答案。 */
fun QuizQuestion.answerDisplay(): String = when (kind) {
    QuizKind.SINGLE, QuizKind.MULTIPLE -> answerLabels.sorted().joinToString("、") { label ->
        options.firstOrNull { it.label == label }?.let { "$label. ${it.text}" } ?: label
    }

    QuizKind.TRUE_FALSE -> answer
    QuizKind.FILL -> answerAlternatives.joinToString(" / ")
}
