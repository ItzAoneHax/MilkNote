package com.milknote.app.ui.agent

import com.milknote.app.agent.LearningState
import kotlin.math.roundToInt

/**
 * `milklesson` 课程页 DSL:
 * - 讲次行 `- [x] 1.1 标题 | 状态`;完成状态与 LearningStore 合并,store 优先;
 * - `::: gate quiz="set-exam-2" pass="80"` 门控块,正文是按钮文案;
 * - 进度由完成数/总数推导,显式 progress 只作为没有讲次状态时的初始值。
 *
 * 解析不抛异常;坏行降级为 warning,内容尽量保留。
 */
object LessonDsl {

    fun parse(
        source: String,
        fallbackTitle: String? = null,
        courseHint: String? = null,
        progressHint: Int? = null,
    ): LessonDocument {
        val title = fallbackTitle?.trim()?.takeIf { it.isNotEmpty() } ?: "课程"
        val issues = ArrayList<LessonIssue>()
        val items = ArrayList<LessonItem>()
        var courseId = courseHint?.trim()?.takeIf { it.isNotEmpty() } ?: "default"
        var declaredProgress = progressHint?.coerceIn(0, 100)
        var gate: LessonGate? = null
        var gateLine = 0
        var inGate = false
        val gateBody = StringBuilder()

        source.split('\n').forEachIndexed { index, raw ->
            val lineNo = index + 1
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return@forEachIndexed

            if (trimmed.startsWith("::: gate")) {
                if (gate != null) {
                    issues.add(LessonIssue(lineNo, LessonSeverity.WARNING, "重复的 gate 块已忽略"))
                    return@forEachIndexed
                }
                val attrs = DslAttrs.parse(trimmed.removePrefix("::: gate"))
                val quizId = attrs["quiz"]?.trim().orEmpty()
                if (quizId.isEmpty()) {
                    issues.add(LessonIssue(lineNo, LessonSeverity.ERROR, "gate 缺少 quiz 属性"))
                }
                val pass = attrs["pass"]?.toIntOrNull()?.coerceIn(0, 100) ?: 80
                gate = LessonGate(quizId = quizId, passScore = pass, label = "")
                gateLine = lineNo
                inGate = true
                return@forEachIndexed
            }
            if (inGate) {
                if (trimmed == ":::") {
                    inGate = false
                    val current = gate
                    if (current != null) {
                        gate = current.copy(
                            label = gateBody.toString().trim().ifEmpty { "开始下一讲" },
                        )
                    }
                } else {
                    gateBody.appendLine(raw)
                }
                return@forEachIndexed
            }

            if (trimmed.startsWith("course:")) {
                val value = trimmed.removePrefix("course:").trim()
                if (value.isNotEmpty()) courseId = value
                return@forEachIndexed
            }
            if (trimmed.startsWith("progress:")) {
                val value = trimmed.removePrefix("progress:").trim().removeSuffix("%").trim()
                val parsed = value.toIntOrNull()
                if (parsed != null) {
                    declaredProgress = parsed.coerceIn(0, 100)
                } else {
                    issues.add(LessonIssue(lineNo, LessonSeverity.WARNING, "progress 不是整数:$value"))
                }
                return@forEachIndexed
            }

            val match = lessonPattern.matchEntire(raw)
            if (match != null) {
                val done = match.groupValues[1].equals("x", ignoreCase = true)
                val id = match.groupValues[2].trim()
                val rest = match.groupValues[3].trim()
                val titlePart = rest.substringBefore('|').trim()
                val statusPart = rest.substringAfter('|', "").trim()
                val minutes = minutesPattern.find("$titlePart $statusPart")
                    ?.groupValues?.getOrNull(1)?.toIntOrNull()
                items.add(
                    LessonItem(
                        id = id,
                        title = titlePart.ifEmpty { id },
                        done = done,
                        status = statusPart,
                        minutes = minutes?.coerceIn(0, 600),
                        line = lineNo,
                    ),
                )
                return@forEachIndexed
            }

            issues.add(
                LessonIssue(
                    lineNo,
                    LessonSeverity.WARNING,
                    "未识别的课程行,已忽略:${trimmed.take(48)}",
                ),
            )
        }

        if (inGate) {
            issues.add(LessonIssue(gateLine, LessonSeverity.WARNING, "gate 块缺少收尾 :::"))
            gate?.let { current ->
                gate = current.copy(label = gateBody.toString().trim().ifEmpty { "开始下一讲" })
            }
        }
        if (items.isEmpty()) {
            issues.add(LessonIssue(1, LessonSeverity.WARNING, "课程页没有讲次"))
        }
        val seen = HashSet<String>()
        items.forEach { item ->
            if (!seen.add(item.id)) {
                issues.add(LessonIssue(item.line, LessonSeverity.WARNING, "讲次 ${item.id} 重复"))
            }
        }

        return LessonDocument(
            title = title,
            courseId = courseId,
            declaredProgress = declaredProgress,
            items = items,
            gate = gate,
            issues = issues,
        )
    }

    /**
     * DSL + LearningStore → 页面模型。store 中同 id 讲次的完成状态/备注优先;
     * store 里多出的讲次追加到末尾,避免模型换稿后丢历史。
     */
    fun merge(document: LessonDocument, state: LearningState?): LessonView {
        val stored = state?.lessons.orEmpty().associateBy { it.id }
        val merged = document.items.map { item ->
            val saved = stored[item.id]
            if (saved == null) item else item.copy(
                done = saved.done,
                status = saved.status.ifBlank { item.status },
                minutes = saved.minutes ?: item.minutes,
            )
        }.toMutableList()
        val known = merged.map { it.id }.toSet()
        state?.lessons.orEmpty()
            .filter { it.id !in known }
            .forEach { saved ->
                merged.add(
                    LessonItem(
                        id = saved.id,
                        title = saved.title.ifBlank { saved.id },
                        done = saved.done,
                        status = saved.status,
                        minutes = saved.minutes,
                        line = 0,
                    ),
                )
            }
        val progress = if (merged.isNotEmpty()) {
            (merged.count { it.done } * 100.0 / merged.size).roundToInt().coerceIn(0, 100)
        } else {
            (state?.progress ?: document.declaredProgress ?: 0).coerceIn(0, 100)
        }
        val gate = document.gate?.let { spec ->
            val latest = state?.attempts
                ?.lastOrNull { it.quizId == spec.quizId }
            val unlocked = latest != null &&
                latest.maxScore > 0 &&
                latest.score * 100 >= spec.passScore * latest.maxScore
            LessonGateView(
                quizId = spec.quizId,
                passScore = spec.passScore,
                label = spec.label,
                unlocked = unlocked,
                latestScore = latest?.score,
                latestMaxScore = latest?.maxScore,
                reason = when {
                    latest == null -> "完成「${spec.quizId}」并达到 ${spec.passScore}% 后解锁"
                    unlocked -> "已通过：${latest.score}/${latest.maxScore}"
                    else -> "最近 ${latest.score}/${latest.maxScore}，未达到 ${spec.passScore}%"
                },
            )
        }
        return LessonView(
            title = document.title,
            courseId = document.courseId,
            items = merged,
            progress = progress,
            declaredProgress = document.declaredProgress,
            gate = gate,
            issues = document.issues,
        )
    }

    private val lessonPattern =
        Regex("^\\s*[-*+]\\s*\\[([ xX])]\\s+(\\S+)\\s*(.*)$")
    private val minutesPattern = Regex("(\\d{1,3})\\s*分钟")
}

enum class LessonSeverity { ERROR, WARNING }

data class LessonIssue(
    val line: Int,
    val severity: LessonSeverity,
    val message: String,
) {
    override fun toString(): String = buildString {
        append("第 ").append(line.coerceAtLeast(1)).append(" 行 · ")
        append(if (severity == LessonSeverity.ERROR) "错误" else "警告")
        append(":").append(message)
    }
}

data class LessonItem(
    val id: String,
    val title: String,
    val done: Boolean,
    val status: String = "",
    val minutes: Int? = null,
    val line: Int = 0,
)

data class LessonGate(
    val quizId: String,
    val passScore: Int,
    val label: String,
)

data class LessonDocument(
    val title: String,
    val courseId: String,
    val declaredProgress: Int?,
    val items: List<LessonItem>,
    val gate: LessonGate?,
    val issues: List<LessonIssue>,
)

data class LessonView(
    val title: String,
    val courseId: String,
    val items: List<LessonItem>,
    val progress: Int,
    val declaredProgress: Int?,
    val gate: LessonGateView?,
    val issues: List<LessonIssue>,
)

data class LessonGateView(
    val quizId: String,
    val passScore: Int,
    val label: String,
    val unlocked: Boolean,
    val latestScore: Int?,
    val latestMaxScore: Int?,
    val reason: String,
)
