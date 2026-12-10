package com.milknote.app.ui.agent

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milknote.app.agent.LearningAttempt
import com.milknote.app.agent.LearningScore
import com.milknote.app.agent.LearningStore
import com.milknote.app.agent.QuizAnswerStore
import com.milknote.app.di.ServiceLocator
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkInlineAction
import com.milknote.app.ui.common.MilkInlineTone
import com.milknote.app.ui.common.MilkStatusBadge
import com.milknote.app.ui.common.MilkStatusTone
import com.milknote.app.ui.common.MilkTextField
import com.milknote.app.ui.theme.LocalMilkWarning
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 交互测验卡:作答、提交判题、得分/解析、重做与跨会话恢复。
 * 答案只存在 AI 面板(QuizAnswerStore),不写入页面;坏题降级为文本但保留内容。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuizCard(
    block: MarkdownLite.Block.Quiz,
    blockIndex: Int,
    sessionId: String?,
    notebookId: String?,
    store: QuizAnswerStore = ServiceLocator.quizAnswerStore,
    learningStore: LearningStore? = null,
    onSubmitSummary: ((String) -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(MilkRadius.lg)
    val doc = remember(block.source, block.title, block.total, block.mode, block.pass, block.course, block.quizId, block.module) {
        QuizDsl.parse(
            source = block.source,
            fallbackTitle = block.title,
            declaredTotal = block.total,
            modeHint = block.mode,
            passHint = block.pass,
            courseHint = block.course,
            quizIdHint = block.quizId,
            moduleHint = block.module,
        )
    }
    val key = remember(sessionId, blockIndex, block.source) {
        store.keyFor(sessionId, blockIndex, block.source)
    }
    val scope = rememberCoroutineScope()

    var loaded by remember(key) { mutableStateOf(false) }
    var answers by remember(key) { mutableStateOf<Map<Int, QuizAnswer>>(emptyMap()) }
    var submitted by remember(key) { mutableStateOf(false) }
    var score by remember(key) { mutableIntStateOf(0) }
    var persistError by remember(key) { mutableStateOf<String?>(null) }

    LaunchedEffect(key, notebookId) {
        loaded = false
        val saved = withContext(Dispatchers.IO) { store.load(notebookId, key) }
        if (saved != null) {
            answers = saved.answers
            submitted = saved.submitted
            score = saved.score
        } else {
            answers = emptyMap()
            submitted = false
            score = 0
        }
        loaded = true
    }

    fun persistNow(
        nextAnswers: Map<Int, QuizAnswer> = answers,
        nextSubmitted: Boolean = submitted,
        nextScore: Int = score,
    ) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                store.save(notebookId, key, nextAnswers, nextSubmitted, nextScore, doc.maxScore)
            }
            persistError = if (ok) null else "答题记录未保存(存储不可用)"
        }
    }

    // 选择/输入先留在内存;500ms 静止后落盘,避免输入每个字都写文件。
    LaunchedEffect(loaded, answers, submitted, notebookId) {
        if (!loaded) return@LaunchedEffect
        delay(500)
        val ok = withContext(Dispatchers.IO) {
            store.save(notebookId, key, answers, submitted, score, doc.maxScore)
        }
        if (!ok) persistError = "答题记录未保存(存储不可用)"
    }

    val validQuestions = doc.validQuestions
    val answeredCount = validQuestions.count { answers[it.number]?.isAnswered == true }
    val maxScore = doc.maxScore

    fun submit() {
        if (submitted || validQuestions.isEmpty()) return
        val result = QuizDsl.grade(doc, answers)
        submitted = true
        score = result.score
        persistNow(nextSubmitted = true, nextScore = result.score)
        val modules = LinkedHashMap<String, LearningScore>()
        val types = LinkedHashMap<String, LearningScore>()
        validQuestions.forEach { question ->
            val correct = QuizDsl.isCorrect(question, answers[question.number])
            val moduleKey = doc.moduleOf(question)
            val module = modules[moduleKey] ?: LearningScore(0, 0)
            modules[moduleKey] = LearningScore(
                correct = module.correct + if (correct) 1 else 0,
                total = module.total + 1,
            )
            val typeKey = question.kind.label
            val type = types[typeKey] ?: LearningScore(0, 0)
            types[typeKey] = LearningScore(
                correct = type.correct + if (correct) 1 else 0,
                total = type.total + 1,
            )
        }
        val attempt = LearningAttempt(
            quizId = doc.quizId.ifBlank { key.take(12) },
            score = result.score,
            maxScore = result.maxScore,
            questionCount = validQuestions.size,
            wrong = result.wrong,
            unanswered = result.unanswered,
            modules = modules,
            types = types,
            at = System.currentTimeMillis(),
        )
        learningStore?.let { store ->
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    store.recordAttempt(doc.courseId, attempt, notebookId)
                }
                if (saved == null) persistError = "学情记录未保存(存储不可用)"
            }
        }
        val summary = buildString {
            append("上次测验 ").append(result.score).append("/").append(result.maxScore)
            if (doc.mode == QuizMode.EXAM) {
                append(if (doc.passed(result.score)) ",已通过" else ",未通过")
                append("(通过线 ").append(doc.passScoreValue).append("%)")
            }
            if (result.wrong.isNotEmpty()) append(",错题 ").append(result.wrong.joinToString("、"))
            if (result.unanswered.isNotEmpty()) append(",未答 ").append(result.unanswered.joinToString("、"))
            if (result.wrong.isEmpty() && result.unanswered.isEmpty()) append(",全部答对")
        }
        onSubmitSummary?.invoke(summary)
    }

    fun redo() {
        answers = emptyMap()
        submitted = false
        score = 0
        persistNow(nextAnswers = emptyMap(), nextSubmitted = false, nextScore = 0)
    }

    fun select(question: QuizQuestion, label: String) {
        if (submitted || question.error != null) return
        val current = answers[question.number]
        val next = when (question.kind) {
            QuizKind.SINGLE, QuizKind.TRUE_FALSE -> QuizAnswer.Choice(setOf(label))
            QuizKind.MULTIPLE -> {
                val labels = (current as? QuizAnswer.Choice)?.labels.orEmpty().toMutableSet()
                if (!labels.add(label)) labels.remove(label)
                QuizAnswer.Choice(labels)
            }

            QuizKind.FILL -> return
        }
        answers = answers + (question.number to next)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, cs.outline.copy(alpha = 0.75f), shape)
            .background(cs.surface)
            .padding(MilkSpace.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = MilkIcons.CheckBoxChecked,
                contentDescription = null,
                tint = cs.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(MilkSpace.sm))
            Text(
                text = doc.title,
                style = MilkText.rowTitle,
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(MilkSpace.xs))
            MilkStatusBadge(
                text = if (submitted) "得分 $score/$maxScore" else "满分 $maxScore",
                tone = when {
                    !submitted -> MilkStatusTone.ACCENT
                    score == maxScore -> MilkStatusTone.SUCCESS
                    score > 0 -> MilkStatusTone.WARNING
                    else -> MilkStatusTone.DANGER
                },
                mono = true,
            )
            if (doc.mode == QuizMode.EXAM) {
                Spacer(Modifier.width(MilkSpace.xxs))
                MilkStatusBadge(
                    text = if (submitted) {
                        if (doc.passed(score)) "已通过" else "未通过"
                    } else {
                        "通过 ${doc.passScoreValue}%"
                    },
                    tone = when {
                        !submitted -> MilkStatusTone.NEUTRAL
                        doc.passed(score) -> MilkStatusTone.SUCCESS
                        else -> MilkStatusTone.DANGER
                    },
                    mono = true,
                )
            }
        }

        Spacer(Modifier.height(MilkSpace.xs))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "已答 $answeredCount/${validQuestions.size}",
                style = MilkText.monoMeta,
                color = cs.onSurfaceVariant,
            )
            if (doc.invalidCount > 0) {
                Spacer(Modifier.width(MilkSpace.sm))
                Text(
                    text = "${doc.invalidCount} 题格式有误",
                    style = MilkText.monoMeta,
                    color = LocalMilkWarning.current,
                )
            }
            if (doc.declaredTotal != null && doc.declaredTotal != maxScore) {
                Spacer(Modifier.width(MilkSpace.sm))
                Text(
                    text = "标注总分 ${doc.declaredTotal}",
                    style = MilkText.monoMeta,
                    color = cs.onSurfaceVariant,
                )
            }
        }

        val visibleIssues = doc.issues.take(4)
        if (visibleIssues.isNotEmpty()) {
            Spacer(Modifier.height(MilkSpace.xs))
            visibleIssues.forEach { issue ->
                val error = issue.severity == QuizSeverity.ERROR
                Row(
                    Modifier.padding(top = 2.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = if (error) MilkIcons.ErrorCircle else MilkIcons.WarningTriangle,
                        contentDescription = null,
                        tint = if (error) cs.error else LocalMilkWarning.current,
                        modifier = Modifier.size(14.dp).padding(top = 1.dp),
                    )
                    Spacer(Modifier.width(MilkSpace.xxs))
                    Text(
                        text = issue.toString(),
                        style = MilkText.monoMicro,
                        color = if (error) cs.error else cs.onSurfaceVariant,
                    )
                }
            }
        }

        persistError?.let { message ->
            Spacer(Modifier.height(MilkSpace.xxs))
            Text(message, style = MilkText.monoMicro, color = LocalMilkWarning.current)
        }

        if (!loaded) {
            Spacer(Modifier.height(MilkSpace.sm))
            Text("正在载入答题记录…", style = MilkText.caption, color = cs.onSurfaceVariant)
        } else {
            doc.questions.forEach { question ->
                Spacer(Modifier.height(MilkSpace.sm))
                HorizontalDivider(color = cs.outline.copy(alpha = 0.35f))
                Spacer(Modifier.height(MilkSpace.sm))
                QuizQuestionBlock(
                    question = question,
                    answer = answers[question.number],
                    submitted = submitted,
                    onSelect = { label -> select(question, label) },
                    onFill = { value ->
                        if (!submitted) {
                            answers = answers + (
                                question.number to QuizAnswer.Text(value)
                                )
                        }
                    },
                )
            }
        }

        Spacer(Modifier.height(MilkSpace.sm))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs),
            verticalArrangement = Arrangement.spacedBy(MilkSpace.xs),
        ) {
            if (!submitted) {
                MilkInlineAction(
                    label = "提交本卷",
                    onClick = ::submit,
                    icon = MilkIcons.Check,
                    tone = MilkInlineTone.ACCENT,
                    enabled = loaded && validQuestions.isNotEmpty() && answeredCount > 0,
                )
            }
            if (submitted || answers.isNotEmpty()) {
                MilkInlineAction(
                    label = if (doc.mode == QuizMode.EXAM) "重测" else "重做",
                    onClick = ::redo,
                    icon = MilkIcons.Refresh,
                    tone = MilkInlineTone.NEUTRAL,
                )
            }
        }
        if (!submitted && loaded && validQuestions.isNotEmpty() && answeredCount < validQuestions.size) {
            Spacer(Modifier.height(MilkSpace.xs))
            Text(
                text = "未作答按错处理",
                style = MilkText.monoMicro,
                color = cs.onSurfaceVariant,
            )
        }

        if (submitted && score < maxScore) {
            val wrong = doc.questions.filter {
                it.error == null && answers[it.number]?.isAnswered == true &&
                    !QuizDsl.isCorrect(it, answers[it.number])
            }
            val unanswered = doc.questions.filter {
                it.error == null && answers[it.number]?.isAnswered != true
            }
            Spacer(Modifier.height(MilkSpace.xs))
            Text(
                text = buildString {
                    if (wrong.isNotEmpty()) append("错题:").append(wrong.joinToString("、") { it.number.toString() })
                    if (unanswered.isNotEmpty()) {
                        if (isNotEmpty()) append(" · ")
                        append("未答:").append(unanswered.joinToString("、") { it.number.toString() })
                    }
                },
                style = MilkText.caption,
                color = cs.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuizQuestionBlock(
    question: QuizQuestion,
    answer: QuizAnswer?,
    submitted: Boolean,
    onSelect: (String) -> Unit,
    onFill: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val correct = submitted && QuizDsl.isCorrect(question, answer)
    val invalid = question.error != null

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "${question.number}.",
            style = MilkText.bodyMedium,
            color = cs.onSurface,
        )
        Spacer(Modifier.width(MilkSpace.xs))
        MilkStatusBadge(text = question.kind.label, tone = MilkStatusTone.NEUTRAL, mono = true)
        Spacer(Modifier.width(MilkSpace.xxs))
        MilkStatusBadge(text = "${question.score} 分", tone = MilkStatusTone.ACCENT, mono = true)
        if (submitted && !invalid) {
            Spacer(Modifier.width(MilkSpace.xs))
            Icon(
                imageVector = if (correct) MilkIcons.CheckCircle else MilkIcons.ErrorCircle,
                contentDescription = if (correct) "正确" else "错误",
                tint = if (correct) cs.primary else cs.error,
                modifier = Modifier.size(16.dp),
            )
        }
    }

    if (question.stem.isNotBlank()) {
        Spacer(Modifier.height(MilkSpace.xxs))
        MilkMarkdownView(text = question.stem)
    }

    if (invalid) {
        Spacer(Modifier.height(MilkSpace.xxs))
        Text(
            text = "本题未计分:${question.error}",
            style = MilkText.caption,
            color = LocalMilkWarning.current,
        )
        return
    }

    when (question.kind) {
        QuizKind.SINGLE, QuizKind.MULTIPLE, QuizKind.TRUE_FALSE -> {
            Spacer(Modifier.height(MilkSpace.xs))
            val selected = (answer as? QuizAnswer.Choice)?.labels.orEmpty()
            question.options.forEach { option ->
                val isSelected = option.label in selected
                val isCorrectOption = submitted && isCorrectOption(question, option.label)
                val isWrongPick = submitted && isSelected && !isCorrectOption
                val border = when {
                    isCorrectOption -> cs.primary
                    isWrongPick -> cs.error
                    isSelected -> cs.primary
                    else -> cs.outline.copy(alpha = 0.55f)
                }
                val background = when {
                    isCorrectOption -> cs.primary.copy(alpha = 0.08f)
                    isWrongPick -> cs.error.copy(alpha = 0.08f)
                    isSelected -> cs.primary.copy(alpha = 0.06f)
                    else -> Color.Transparent
                }
                val shape = RoundedCornerShape(MilkRadius.md)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .clip(shape)
                        .background(background)
                        .border(1.dp, border, shape)
                        .clickable(enabled = !submitted) { onSelect(option.label) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        Modifier
                            .padding(top = 2.dp)
                            .size(17.dp)
                            .clip(if (question.kind == QuizKind.MULTIPLE) RoundedCornerShape(4.dp) else CircleShape)
                            .border(1.5.dp, border, if (question.kind == QuizKind.MULTIPLE) RoundedCornerShape(4.dp) else CircleShape)
                            .background(if (isSelected) border.copy(alpha = 0.18f) else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .clip(if (question.kind == QuizKind.MULTIPLE) RoundedCornerShape(2.dp) else CircleShape)
                                    .background(border),
                            )
                        }
                    }
                    Spacer(Modifier.width(MilkSpace.xs))
                    val rich = option.text.contains('$') ||
                        option.text.contains("\\(") ||
                        option.text.contains("\\[") ||
                        option.text.contains("**") ||
                        option.text.contains('`')
                    if (rich) {
                        Row(
                            Modifier.weight(1f),
                            verticalAlignment = Alignment.Top,
                        ) {
                            if (question.kind != QuizKind.TRUE_FALSE) {
                                Text(
                                    text = "${option.label}.",
                                    style = MilkText.body,
                                    color = cs.onSurface,
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            MilkMarkdownView(
                                text = option.text,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Text(
                            text = if (question.kind == QuizKind.TRUE_FALSE) {
                                option.text
                            } else {
                                "${option.label}. ${option.text}"
                            },
                            style = MilkText.body,
                            color = cs.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        QuizKind.FILL -> {
            Spacer(Modifier.height(MilkSpace.xs))
            MilkTextField(
                value = (answer as? QuizAnswer.Text)?.value.orEmpty(),
                onValueChange = onFill,
                placeholder = "填写答案",
                enabled = !submitted,
                singleLine = true,
            )
        }
    }

    if (submitted) {
        Spacer(Modifier.height(MilkSpace.xs))
        Text(
            text = "正确答案:${question.answerDisplay()}",
            style = MilkText.caption,
            color = cs.onSurface,
        )
        question.analysis?.takeIf { it.isNotBlank() }?.let { analysis ->
            Spacer(Modifier.height(MilkSpace.xxs))
            MilkMarkdownView(text = "解析:$analysis")
        }
        if (question.knowledge.isNotEmpty()) {
            Spacer(Modifier.height(MilkSpace.xxs))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(MilkSpace.xxs),
                verticalArrangement = Arrangement.spacedBy(MilkSpace.xxs),
            ) {
                question.knowledge.take(6).forEach { tag ->
                    MilkStatusBadge(text = tag, tone = MilkStatusTone.ACCENT, mono = true)
                }
            }
        }
    }
}

private fun isCorrectOption(question: QuizQuestion, label: String): Boolean = when (question.kind) {
    QuizKind.SINGLE, QuizKind.MULTIPLE -> label in question.answerLabels
    QuizKind.TRUE_FALSE -> label == question.answer
    QuizKind.FILL -> false
}
